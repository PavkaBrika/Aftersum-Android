from contextlib import closing
from decimal import Decimal
from hashlib import sha256
import os
import re
import secrets
import sqlite3

import click
from flask import Flask, Response, abort, g, jsonify, render_template, request

import device_access
from appmetrica import appmetrica_credentials, checkout_context, claim_revenue, post_revenue, revenue_fields
from robokassa import Robokassa
import subscriptions

PRICE_KOPECKS = 29_900
PAID_DEVICES = 2
GIFT_DEVICES = 1
RECOVERY_CODE = re.compile(r"[0-9a-f]{32}")
INVOICE = re.compile(r"[1-9][0-9]{0,15}")
AMOUNT = re.compile(r"[0-9]{1,10}(?:\.[0-9]{1,6})?")


def create_app(database_path=None, gateway=None):
    app = Flask(__name__)
    app.config["MAX_CONTENT_LENGTH"] = 16 * 1024
    gateway = gateway if gateway is not None else Robokassa.from_env()
    database_path = database_path or os.environ["PAYMENTS_DB_PATH"]

    def connect():
        connection = sqlite3.connect(database_path, timeout=5)
        connection.row_factory = sqlite3.Row
        connection.execute("PRAGMA foreign_keys = ON")
        return connection

    with closing(connect()) as connection, connection:
        connection.executescript("""
            PRAGMA journal_mode = WAL;
            CREATE TABLE IF NOT EXISTS robokassa_merchant (
                singleton INTEGER PRIMARY KEY CHECK (singleton = 1),
                shop_id TEXT NOT NULL,
                mode TEXT NOT NULL
            );
            CREATE TABLE IF NOT EXISTS robokassa_orders (
                id INTEGER PRIMARY KEY,
                invoice_id INTEGER NOT NULL UNIQUE,
                code_hash TEXT NOT NULL,
                amount INTEGER NOT NULL CHECK (amount > 0),
                created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
                paid_at TEXT,
                refunded_amount INTEGER NOT NULL DEFAULT 0 CHECK (refunded_amount BETWEEN 0 AND amount)
            );
            CREATE INDEX IF NOT EXISTS robokassa_orders_by_code ON robokassa_orders(code_hash, id);
            CREATE TABLE IF NOT EXISTS robokassa_recovery_codes (
                code_hash TEXT NOT NULL PRIMARY KEY,
                invoice_id INTEGER NOT NULL REFERENCES robokassa_orders(invoice_id),
                issued_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
            );
            CREATE TABLE IF NOT EXISTS remove_ads_gifts (
                code_hash TEXT NOT NULL PRIMARY KEY,
                issued_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
            );
            CREATE TABLE IF NOT EXISTS robokassa_refund_confirmations (
                invoice_id INTEGER NOT NULL REFERENCES robokassa_orders(invoice_id),
                reference TEXT NOT NULL,
                total_kopecks INTEGER NOT NULL,
                confirmed_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
                PRIMARY KEY (invoice_id, reference)
            );
            CREATE TABLE IF NOT EXISTS appmetrica_order_context (
                invoice_id INTEGER PRIMARY KEY REFERENCES robokassa_orders(invoice_id),
                screen TEXT NOT NULL,
                placement TEXT,
                device_id TEXT
            );
            CREATE TABLE IF NOT EXISTS appmetrica_revenue_outbox (
                invoice_id INTEGER PRIMARY KEY REFERENCES appmetrica_order_context(invoice_id),
                state TEXT NOT NULL DEFAULT 'pending'
                    CHECK (state IN ('pending', 'sending', 'sent', 'rejected', 'uncertain')),
                updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
            );
            CREATE INDEX IF NOT EXISTS appmetrica_revenue_by_state ON appmetrica_revenue_outbox(state);
        """)
        subscriptions.install_schema(connection)
        connection.executescript(device_access.SCHEMA)
        connection.execute("INSERT OR IGNORE INTO robokassa_merchant VALUES (1, ?, ?)",
                           (gateway.shop_id, gateway.mode))
        merchant = connection.execute("SELECT shop_id, mode FROM robokassa_merchant").fetchone()
        if tuple(merchant) != (gateway.shop_id, gateway.mode):
            raise ValueError("The database belongs to a different Robokassa shop or mode")

    def db():
        if "db" not in g:
            g.db = connect()
        return g.db

    @app.teardown_appcontext
    def close_db(_error):
        connection = g.pop("db", None)
        if connection is not None:
            connection.close()

    @app.after_request
    def prevent_caching(response):
        response.headers["Cache-Control"] = "no-store"
        response.headers["Referrer-Policy"] = "no-referrer"
        return response

    def incoming_code_hash():
        header = request.headers.get("Authorization", "")
        if not header.startswith("Bearer ") or not RECOVERY_CODE.fullmatch(header[7:]):
            abort(401)
        return sha256(header[7:].encode("ascii")).hexdigest()

    subscriptions.register(app, db, gateway, incoming_code_hash)

    def latest_order(code_hash):
        return db().execute(
            "SELECT * FROM robokassa_orders WHERE code_hash = ? OR invoice_id = "
            "(SELECT invoice_id FROM robokassa_recovery_codes WHERE code_hash = ?) "
            "ORDER BY id DESC LIMIT 1", (code_hash, code_hash),
        ).fetchone()

    def is_gift(code_hash):
        return db().execute(
            "SELECT 1 FROM remove_ads_gifts WHERE code_hash = ?", (code_hash,),
        ).fetchone() is not None

    def order_by_invoice(invoice):
        return db().execute("SELECT * FROM robokassa_orders WHERE invoice_id = ?", (invoice,)).fetchone()

    def status_response(order, include_checkout=False):
        price = PRICE_KOPECKS
        if order is None:
            state = "available"
        elif order["paid_at"] is None:
            state, price = "pending", order["amount"]
        elif order["refunded_amount"] == order["amount"]:
            state = "refunded"
        else:
            state = "owned"
        response = {"state": state, "priceKopecks": price, "mode": gateway.mode}
        if order is not None:
            response["orderNumber"] = str(order["invoice_id"])
            response["orderAmountKopecks"] = order["amount"]
            source = db().execute(
                "SELECT screen, placement FROM appmetrica_order_context WHERE invoice_id = ?",
                (order["invoice_id"],),
            ).fetchone()
            if source is not None:
                response["purchaseSource"] = {key: source[key] for key in source.keys() if source[key] is not None}
        if include_checkout and state == "pending":
            response["checkoutUrl"] = gateway.checkout_url(order["invoice_id"], price)
        return jsonify(response)

    def access_response(code_hash, order, device, action, replace=None, include_checkout=False):
        if order is not None:
            if order["paid_at"] is None or order["refunded_amount"] == order["amount"]:
                return status_response(order, include_checkout)
            # Recovery codes share the original purchase's slots and cooldown.
            denied = device_access.check_access(db(), order["code_hash"], PAID_DEVICES, device, action, replace)
            if denied is None:
                return status_response(order)
        elif is_gift(code_hash):
            denied = device_access.check_access(db(), code_hash, GIFT_DEVICES, device, action, replace)
        else:
            return status_response(None)
        return jsonify(priceKopecks=PRICE_KOPECKS, mode=gateway.mode, **(denied or {"state": "owned"}))

    @app.get("/v1/remove-ads")
    def status():
        code_hash = incoming_code_hash()
        return access_response(code_hash, latest_order(code_hash), None, "status")

    @app.post("/v1/remove-ads")
    def activate():
        code_hash = incoming_code_hash()
        body = request.get_json(silent=True)
        if not isinstance(body, dict) or body.get("action") not in ("status", "restore", "transfer"):
            abort(400)
        device = device_access.read_device(body)
        replace = body.get("replace")
        if body["action"] == "transfer" and (
            not isinstance(replace, str) or not RECOVERY_CODE.fullmatch(replace)
        ):
            abort(400)
        with db() as connection:
            connection.execute("BEGIN IMMEDIATE")
            return access_response(code_hash, latest_order(code_hash), device, body["action"], replace)

    @app.post("/v1/remove-ads/checkout")
    def checkout():
        code_hash = incoming_code_hash()
        body = request.get_json(silent=True)
        expected_price = body.get("priceKopecks") if isinstance(body, dict) else None
        if type(expected_price) is not int or expected_price <= 0:
            abort(400)
        device = device_access.read_device(body) if "device" in body else None
        connection = db()
        with connection:
            connection.execute("BEGIN IMMEDIATE")
            if is_gift(code_hash):
                return access_response(code_hash, None, device, "checkout")
            order = latest_order(code_hash)
            if order is None:
                if expected_price != PRICE_KOPECKS:
                    return status_response(order)
                # A random numeric invoice also avoids reusing an ID after restoring a database backup.
                while True:
                    invoice = 10**15 + secrets.randbelow(10**15)
                    if order_by_invoice(invoice) is None:
                        break
                connection.execute(
                    "INSERT INTO robokassa_orders (invoice_id, code_hash, amount) VALUES (?, ?, ?)",
                    (invoice, code_hash, PRICE_KOPECKS),
                )
                context = checkout_context(body)
                if context is not None:
                    connection.execute(
                        "INSERT INTO appmetrica_order_context (invoice_id, screen, placement, device_id) VALUES (?, ?, ?, ?)",
                        (invoice, *context),
                    )
                order = order_by_invoice(invoice)
            matches_price = expected_price == order["amount"]
            if device is not None and order["paid_at"] is None and matches_price:
                # Reserve only the first checkout phone, including a pending order from a legacy app.
                if device_access.require_device(connection, order["code_hash"]):
                    device_access.check_access(connection, order["code_hash"], PAID_DEVICES, device, "checkout")
            return access_response(code_hash, order, device, "checkout", include_checkout=matches_price)

    @app.post("/webhooks/robokassa/result")
    def result():
        fields = request.form
        required = ("OutSum", "InvId", "SignatureValue")
        if any(len(fields.getlist(key)) != 1 for key in required):
            abort(400)
        if any(key.lower().startswith("shp_") for key in fields):
            abort(400)
        amount, invoice, signature = (fields[key] for key in required)
        if not AMOUNT.fullmatch(amount) or not INVOICE.fullmatch(invoice):
            abort(400)
        if not gateway.verify_result(amount, invoice, signature):
            abort(403)
        connection = db()
        with connection:
            connection.execute("BEGIN IMMEDIATE")
            order = order_by_invoice(int(invoice))
            if order is None:
                abort(404)
            if Decimal(amount) * 100 != order["amount"]:
                abort(400)
            updated = connection.execute(
                "UPDATE robokassa_orders SET paid_at = CURRENT_TIMESTAMP "
                "WHERE invoice_id = ? AND paid_at IS NULL", (order["invoice_id"],),
            )
            if updated.rowcount:
                subscriptions.paid(connection, order["invoice_id"])
                connection.execute(
                    "INSERT INTO appmetrica_revenue_outbox (invoice_id) "
                    "SELECT invoice_id FROM appmetrica_order_context WHERE invoice_id = ? AND device_id IS NOT NULL",
                    (order["invoice_id"],),
                )
        return Response(f"OK{invoice}", mimetype="text/plain")

    @app.route("/payment-return", methods=["GET", "POST"], defaults={"outcome": "return"})
    @app.route("/payment-return/<any(success,fail):outcome>", methods=["GET", "POST"])
    def payment_return(outcome):
        # Browser fields can select the landing page only. Access is still
        # exclusively granted by the signed webhook above.
        invoice = request.values.get("InvId", "")
        plus = bool(INVOICE.fullmatch(invoice) and subscriptions.order_for(db(), int(invoice)))
        return render_template("payment_return.html", outcome=outcome, plus=plus)

    @app.cli.command("send-appmetrica-revenue")
    @click.option("--limit", type=click.IntRange(1, 1000), default=100, show_default=True)
    def send_appmetrica_revenue(limit):
        """Deliver paid orders from the durable outbox, independently of the payment webhook."""
        credentials = appmetrica_credentials(gateway.mode)
        if credentials is None:
            raise click.ClickException("Configure the AppMetrica Post API key and App ID for this payment mode")
        key, app_id = credentials
        connection = db()
        for _ in range(limit):
            order = claim_revenue(connection)
            if order is None:
                break
            code = post_revenue(key, revenue_fields(order, app_id))
            state = "sent" if code == 200 else "rejected" if code in (400, 403) else "uncertain"
            with connection:
                connection.execute(
                    "UPDATE appmetrica_revenue_outbox SET state = ?, updated_at = CURRENT_TIMESTAMP WHERE invoice_id = ?",
                    (state, order["invoice_id"]),
                )
            if state != "sent":
                raise click.ClickException(f"AppMetrica delivery {state} (HTTP {code or 'no response'}); see the outbox")

    def unused_code():
        # Both issuers hold a write lock until the hash is stored.
        while True:
            code = secrets.token_hex(16)
            code_hash = sha256(code.encode("ascii")).hexdigest()
            if latest_order(code_hash) is None and not is_gift(code_hash):
                return code, code_hash

    def print_code(code):
        click.echo("-".join(code[offset:offset + 8] for offset in range(0, len(code), 8)))

    @app.cli.command("issue-gift-code")
    def issue_gift_code():
        """Grant ad removal without a payment or invoice."""
        connection = db()
        with connection:
            connection.execute("BEGIN IMMEDIATE")
            code, code_hash = unused_code()
            connection.execute("INSERT INTO remove_ads_gifts (code_hash) VALUES (?)", (code_hash,))
            device_access.require_device(connection, code_hash)
        print_code(code)

    @app.cli.command("issue-recovery-code")
    @click.argument("invoice_id", type=click.IntRange(1, 10**16 - 1))
    def issue_recovery_code(invoice_id):
        """Issue a new code for an existing paid invoice after verifying it in Robokassa."""
        connection = db()
        with connection:
            connection.execute("BEGIN IMMEDIATE")
            order = order_by_invoice(invoice_id)
            if order is None or order["paid_at"] is None:
                raise click.ClickException("Invoice has no confirmed payment")
            if subscriptions.order_for(connection, invoice_id):
                raise click.ClickException("Use issue-plus-code for a Plus invoice")
            if order["refunded_amount"] == order["amount"]:
                raise click.ClickException("Invoice has been fully refunded")
            code, code_hash = unused_code()
            connection.execute(
                "INSERT INTO robokassa_recovery_codes (code_hash, invoice_id) VALUES (?, ?)",
                (code_hash, invoice_id),
            )
        print_code(code)

    @app.cli.command("record-confirmed-refund")
    @click.argument("invoice_id", type=click.IntRange(1, 2**63 - 1))
    @click.option("--total-kopecks", type=click.IntRange(1), required=True)
    @click.option("--reference", required=True, help="Stable reference of the confirmed cabinet evidence.")
    def record_confirmed_refund(invoice_id, total_kopecks, reference):
        """Record the cumulative amount already refunded for an invoice in the cabinet."""
        reference = reference.strip()
        if not reference or len(reference) > 120:
            raise click.BadParameter("Use a reference with 1–120 characters", param_hint="--reference")
        connection = db()
        with connection:
            connection.execute("BEGIN IMMEDIATE")
            order = order_by_invoice(invoice_id)
            if order is None or order["paid_at"] is None:
                raise click.ClickException("Invoice has no confirmed payment")
            previous = connection.execute(
                "SELECT total_kopecks FROM robokassa_refund_confirmations "
                "WHERE invoice_id = ? AND reference = ?", (invoice_id, reference),
            ).fetchone()
            if previous is not None:
                if previous["total_kopecks"] != total_kopecks:
                    raise click.ClickException("This reference was recorded with a different amount")
                click.echo("Refund already recorded")
                return
            if not order["refunded_amount"] < total_kopecks <= order["amount"]:
                raise click.ClickException("Confirmed total must increase and cannot exceed the paid amount")
            connection.execute(
                "INSERT INTO robokassa_refund_confirmations (invoice_id, reference, total_kopecks) "
                "VALUES (?, ?, ?)", (invoice_id, reference, total_kopecks),
            )
            connection.execute(
                "UPDATE robokassa_orders SET refunded_amount = ? WHERE invoice_id = ?",
                (total_kopecks, invoice_id),
            )
            if total_kopecks == order["amount"]:
                subscriptions.refunded(connection, invoice_id)
        click.echo("Purchase revoked" if total_kopecks == order["amount"] else "Partial refund recorded")

    return app
