"""Calendar entitlements. Only a verified Robokassa ResultURL grants a period."""
import calendar
from datetime import datetime, timezone
from hashlib import sha256
from itertools import groupby
import json
import os
import re
import secrets
import time

import click
from flask import abort, jsonify, request

import device_access
from appmetrica import checkout_context

PLANS = {
    "month": (1, 9_900, "Aftersum Plus на 1 месяц"),
    "year": (12, 79_000, "Aftersum Plus на 1 год"),
}
TERMS = "plus-1"
CHECKOUT_SECONDS = 30 * 60
SOURCES = {"settings", "limits", "purchase", "comparison", "weekly", "orders", "checks", "split", "overview"}
KEY = re.compile(r"[0-9a-f]{32}")


def install_schema(connection):
    # Keep ad removal and subscriptions on one invoice sequence and revenue outbox.
    # A prefixed code_hash is outside the SHA-256 namespace of older ad-only servers.
    connection.executescript("""
        CREATE TABLE IF NOT EXISTS plus_accounts (
            id INTEGER PRIMARY KEY,
            valid_until INTEGER NOT NULL DEFAULT 0,
            anchor_day INTEGER,
            last_paid INTEGER REFERENCES robokassa_orders(invoice_id),
            parent INTEGER REFERENCES robokassa_orders(invoice_id),
            pending INTEGER REFERENCES robokassa_orders(invoice_id)
        );
        CREATE INDEX IF NOT EXISTS plus_due ON plus_accounts(valid_until) WHERE parent IS NOT NULL;
        CREATE TABLE IF NOT EXISTS plus_keys (
            code_hash TEXT PRIMARY KEY NOT NULL,
            account INTEGER NOT NULL REFERENCES plus_accounts(id)
        );
        CREATE TABLE IF NOT EXISTS plus_revoked_keys (
            code_hash TEXT PRIMARY KEY NOT NULL
        );
        CREATE TABLE IF NOT EXISTS plus_orders (
            invoice_id INTEGER PRIMARY KEY REFERENCES robokassa_orders(invoice_id),
            account INTEGER NOT NULL REFERENCES plus_accounts(id),
            request_id TEXT NOT NULL,
            plan TEXT NOT NULL CHECK (plan IN ('month','year')),
            created INTEGER NOT NULL,
            consent_version TEXT,
            cancelled INTEGER,
            parent INTEGER REFERENCES robokassa_orders(invoice_id),
            renewal INTEGER NOT NULL DEFAULT 0,
            dispatch TEXT CHECK (dispatch IN ('submitted','accepted','uncertain','unpaid')),
            UNIQUE(account, request_id)
        );
        CREATE TABLE IF NOT EXISTS plus_grants (
            id INTEGER PRIMARY KEY,
            invoice_id INTEGER NOT NULL UNIQUE REFERENCES plus_orders(invoice_id),
            confirmed INTEGER NOT NULL
        );
    """)


def sales_mode():
    value = os.environ.get("AFTERSUM_PLUS_SALES", "off")
    if value not in ("off", "prepaid", "recurring"):
        raise ValueError("AFTERSUM_PLUS_SALES must be off, prepaid or recurring")
    return value


def now():
    return int(time.time())


def add_months(start, months, anchor):
    # Billing dates are defined in UTC. Jan 31 -> Feb 28 -> Mar 31.
    date = datetime.fromtimestamp(start, timezone.utc)
    year, month = divmod(date.year * 12 + date.month - 1 + months, 12)
    day = min(anchor, calendar.monthrange(year, month + 1)[1])
    return int(date.replace(year=year, month=month + 1, day=day).timestamp())


def order_for(db, invoice):
    return db.execute("""
        SELECT p.*, o.amount, o.paid_at, o.refunded_amount FROM plus_orders p
        JOIN robokassa_orders o USING (invoice_id) WHERE invoice_id = ?
    """, (invoice,)).fetchone()


def account_for(db, code_hash):
    return db.execute("""
        SELECT a.* FROM plus_accounts a JOIN plus_keys k ON k.account = a.id WHERE k.code_hash = ?
    """, (code_hash,)).fetchone()


# SuccessURL is shared by the test and live shops. Their SQLite files
# are separate, so the public redirect cannot rely on a local order lookup.
INVOICE_START = 2 * 10**15
INVOICE_COUNT = 10**15


def is_plus_number(invoice):
    return INVOICE_START <= invoice < INVOICE_START + INVOICE_COUNT


def generate_invoice(db):
    while True:
        invoice = INVOICE_START + secrets.randbelow(INVOICE_COUNT)
        if db.execute("SELECT 1 FROM robokassa_orders WHERE invoice_id = ?", (invoice,)).fetchone() is None:
            return invoice


def reserve(db, account, plan, request_id, when, recurring, parent=None):
    invoice = generate_invoice(db)
    db.execute("INSERT INTO robokassa_orders (invoice_id, code_hash, amount) VALUES (?, ?, ?)",
               (invoice, f"plus:{account}", PLANS[plan][1]))
    db.execute("""
        INSERT INTO plus_orders(invoice_id, account, request_id, plan, created, consent_version, parent, dispatch)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?)
    """, (invoice, account, request_id, plan, when, TERMS if recurring else None,
          parent, "submitted" if parent else None))
    db.execute("UPDATE plus_accounts SET pending = ? WHERE id = ?", (invoice, account))
    return invoice


def extend(until, anchor, confirmed, plan, *, automatic=False):
    start = max(until, confirmed)
    # A worker or the signed result may arrive a few minutes after midnight UTC.
    # Preserve the billing day across a short February for a same-day renewal.
    same_day = automatic and confirmed // 86_400 == until // 86_400
    if not anchor or (confirmed > until and not same_day):
        anchor = datetime.fromtimestamp(start, timezone.utc).day
    return add_months(start, PLANS[plan][0], anchor), anchor


def paid(db, invoice):
    """Called under the webhook's transaction exactly once for each paid order."""
    order = order_for(db, invoice)
    if order is None:
        return
    account = db.execute("SELECT * FROM plus_accounts WHERE id = ?", (order["account"],)).fetchone()
    confirmed = now()
    until, anchor = extend(account["valid_until"], account["anchor_day"], confirmed, order["plan"],
                           automatic=order["parent"] is not None)
    db.execute("INSERT INTO plus_grants(invoice_id, confirmed) VALUES (?, ?)", (invoice, confirmed))
    db.execute("UPDATE plus_orders SET renewal = ? WHERE invoice_id = ?",
               (bool(order["parent"]) or account["valid_until"] > confirmed, invoice))
    parent = account["parent"]
    # A late callback still buys time. Never use an abandoned or cancelled
    # checkout, or a child callback, to reinstate a mandate.
    if (account["pending"] == invoice and not order["parent"] and order["consent_version"]
            and order["cancelled"] is None and confirmed < order["created"] + CHECKOUT_SECONDS):
        parent = invoice
    db.execute("""
        UPDATE plus_accounts SET valid_until = ?, anchor_day = ?, last_paid = ?, parent = ?,
            pending = CASE WHEN pending = ? THEN NULL ELSE pending END WHERE id = ?
    """, (until, anchor, invoice, parent, invoice, account["id"]))


def stop_renewal(db, account, when):
    # Applies to both a paid mandate and an initial checkout awaiting confirmation.
    db.execute("""
        UPDATE plus_orders SET cancelled = ? WHERE account = ? AND consent_version IS NOT NULL
          AND cancelled IS NULL
    """, (when, account))
    db.execute("UPDATE plus_accounts SET parent = NULL WHERE id = ?", (account,))


def refunded(db, invoice):
    order = order_for(db, invoice)
    if order is None:
        return
    account = order["account"]
    stop_renewal(db, account, now())
    # Rebuild from confirmed grants, not by subtracting 30/365 days. Refunds
    # can arrive out of order and must not remove a later separately paid term.
    until, anchor, last = 0, None, None
    for grant in db.execute("""
        SELECT p.plan, p.parent, g.confirmed, g.invoice_id FROM plus_grants g
          JOIN plus_orders p USING(invoice_id) JOIN robokassa_orders o USING(invoice_id)
        WHERE p.account = ? AND o.refunded_amount < o.amount ORDER BY g.id
    """, (account,)):
        until, anchor = extend(until, anchor, grant["confirmed"], grant["plan"],
                               automatic=grant["parent"] is not None)
        last = grant["invoice_id"]
    db.execute("UPDATE plus_accounts SET valid_until = ?, anchor_day = ?, last_paid = ? WHERE id = ?",
               (until, anchor, last, account))


def pending_order(db, account, when):
    if account is None or account["pending"] is None:
        return None
    order = order_for(db, account["pending"])
    if order["parent"] or when < order["created"] + CHECKOUT_SECONDS:
        return order
    return None


def cancel_account(db, account, when):
    stop_renewal(db, account["id"], when)
    pending = pending_order(db, account, when)
    if pending and not pending["parent"]:
        db.execute("UPDATE plus_accounts SET pending = NULL WHERE id = ?", (account["id"],))


def close_unpaid(connection, invoice):
    """Recheck under a write lock in case ResultURL won the race."""
    with connection:
        connection.execute("BEGIN IMMEDIATE")
        order = order_for(connection, invoice)
        if not order or not order["parent"] or order["paid_at"]:
            return False
        changed = connection.execute("UPDATE plus_accounts SET pending = NULL WHERE id = ? AND pending = ?",
                                     (order["account"], invoice))
        if not changed.rowcount:
            return False
        stop_renewal(connection, order["account"], now())
        connection.execute("UPDATE plus_orders SET dispatch = 'unpaid' WHERE invoice_id = ?", (invoice,))
        return True


def clear_devices(db, account):
    license_hash = f"plus:{account}"
    db.execute("DELETE FROM remove_ads_devices WHERE license_hash = ?", (license_hash,))
    db.execute("DELETE FROM remove_ads_access WHERE license_hash = ?", (license_hash,))


def device_access_for(db, account, when, device, action, replace=None):
    if account is None or not (account["valid_until"] > when or account["parent"] or
                               pending_order(db, account, when)):
        return None
    if device is None:
        # Even without a usable Android ID the subscription holder can stop debits.
        return {"state": "moved"}
    return device_access.check_access(db, f'plus:{account["id"]}', 2, device, action, replace)


def billing_summary(connection, when):
    """Only aggregates. Count grants in ledger order, including devices without analytics."""
    accounts = connection.execute("""
        SELECT COUNT(*) FILTER (WHERE valid_until > ?) AS active,
               COUNT(*) FILTER (WHERE valid_until > ? AND parent IS NOT NULL) AS active_recurring,
               COUNT(*) FILTER (WHERE valid_until <= ? AND parent IS NOT NULL AND pending IS NULL) AS due,
               COUNT(*) FILTER (WHERE pending IS NOT NULL AND EXISTS (
                   SELECT 1 FROM plus_orders p WHERE p.invoice_id = a.pending AND p.parent IS NOT NULL
               )) AS unresolved_renewals
        FROM plus_accounts a
    """, (when, when, when)).fetchone()
    grants = connection.execute("""
        SELECT p.account, p.plan, p.parent IS NOT NULL AS automatic, g.confirmed, o.amount, o.refunded_amount
        FROM plus_grants g JOIN plus_orders p USING (invoice_id) JOIN robokassa_orders o USING (invoice_id)
        ORDER BY p.account, g.id
    """)
    cohorts, receipts = {}, {}
    for _, rows in groupby(grants, key=lambda r: r["account"]):
        for index, grant in enumerate(rows):
            timestamp = grant["confirmed"]
            date = datetime.fromtimestamp(timestamp, timezone.utc)
            month = date.strftime("%Y-%m")
            refunded = grant["refunded_amount"] == grant["amount"]
            totals = receipts.setdefault(month, dict(confirmed=0, gross_kopecks=0, refunded_kopecks=0, net_kopecks=0))
            totals["confirmed"] += 1
            totals["gross_kopecks"] += grant["amount"]
            totals["refunded_kopecks"] += grant["refunded_amount"]
            totals["net_kopecks"] += grant["amount"] - grant["refunded_amount"]
            if index == 0:
                plan = grant["plan"]
                cohort = cohorts.setdefault(month, {}).setdefault(plan, dict(
                    starts=0, refunded_starts=0, mature=0, manual=0, automatic=0,
                ))
                cohort["starts"] += 1
                cohort["refunded_starts"] += int(refunded)
                # Only measure a full first term plus the 24-hour dispatch window.
                # Refunded starts remain in the denominator to avoid survivorship bias.
                deadline = add_months(timestamp, PLANS[plan][0], date.day) + 86400
                mature = deadline <= when
                cohort["mature"] += int(mature)
                eligible = mature and not refunded
            elif eligible and not refunded and timestamp <= deadline:
                cohort["automatic" if grant["automatic"] else "manual"] += 1
                eligible = False
    return {"as_of_utc": datetime.fromtimestamp(when, timezone.utc).isoformat(), "accounts": dict(accounts),
            "first_terms": cohorts, "receipts": receipts}


def register(app, db, gateway, incoming_code_hash):
    mode = sales_mode()

    def status(account, when, checkout=None, problem=None, blocked=None):
        data = {
            "mode": gateway.mode, "now": when, "sales": mode, "terms": TERMS,
            "prices": {plan: item[1] for plan, item in PLANS.items()} if mode != "off" else {},
            "validUntil": 0, "renewing": False, "state": "available",
            "deviceAccess": blocked or {"state": "allowed"},
        }
        if problem:
            data["problem"] = problem
        if problem == "code_replaced":
            # Never sell a second plan, disclose details or confirm a cancellation
            # to a client that is presenting an invalidated key.
            data.update(sales="off", prices={})
        if account:
            current = order_for(db(), account["last_paid"])
            if current:
                data.update(state="active" if account["valid_until"] > when else "expired",
                            validUntil=account["valid_until"], plan=current["plan"],
                            orderNumber=str(current["invoice_id"]))
            elif db().execute("SELECT 1 FROM plus_grants g JOIN plus_orders p USING(invoice_id) "
                              "WHERE p.account = ?", (account["id"],)).fetchone():
                data.update(state="refunded")
            if account["parent"]:
                parent = order_for(db(), account["parent"])
                data.update(renewing=True, renewalPrice=parent["amount"], renewalPlan=parent["plan"])
            pending = pending_order(db(), account, when)
            if pending:
                invoice = pending["invoice_id"]
                recurring = pending["consent_version"] is not None and pending["cancelled"] is None
                data["pending"] = {
                    "number": str(invoice), "plan": pending["plan"], "price": pending["amount"],
                    "automatic": pending["parent"] is not None, "recurring": recurring,
                }
                if checkout == invoice:
                    data["checkoutUrl"] = gateway.checkout_url(
                        invoice, pending["amount"], product=PLANS[pending["plan"]][2], recurring=recurring,
                        expires=pending["created"] + CHECKOUT_SECONDS,
                    )
        return jsonify(data)

    def key_replaced(connection, code):
        return connection.execute("SELECT 1 FROM plus_revoked_keys WHERE code_hash = ?", (code,)).fetchone() is not None

    @app.get("/v1/plus")
    def plus_catalog():
        # No Android ID or installation record needed to see the offers.
        incoming_code_hash()
        return status(None, now())

    @app.post("/v1/plus")
    def plus_status():
        code = incoming_code_hash()
        body = request.get_json(silent=True)
        if not isinstance(body, dict) or body.get("action") not in ("status", "restore", "transfer"):
            abort(400)
        action = body["action"]
        slot = body.get("replace")
        if action == "transfer" and (not isinstance(slot, str) or not KEY.fullmatch(slot)):
            abort(400)
        # No device ID is necessary for reviewing and stopping a mandate.
        # Missing identification must never grant a seat, transfer or checkout.
        device = device_access.read_device(body) if "device" in body or action != "status" else None
        connection = db()
        with connection:
            connection.execute("BEGIN IMMEDIATE")
            account = account_for(connection, code)
            when = now()
            if account is None and key_replaced(connection, code):
                return status(None, when, problem="code_replaced")
            blocked = device_access_for(connection, account, when, device, action, slot)
            return status(account, when, blocked=blocked,
                          problem="no_device" if device is None else None)

    @app.post("/v1/plus/checkout")
    def plus_checkout():
        code = incoming_code_hash()
        body = request.get_json(silent=True)
        if not isinstance(body, dict):
            abort(400)
        device = device_access.read_device(body)
        plan, expected = body.get("plan"), body.get("priceKopecks")
        recurring, key = body.get("recurring"), body.get("requestId")
        if (not isinstance(plan, str) or plan not in PLANS or type(expected) is not int
                or type(recurring) is not bool or not isinstance(key, str) or not KEY.fullmatch(key)):
            abort(400)
        connection = db()
        with connection:
            connection.execute("BEGIN IMMEDIATE")
            account = account_for(connection, code)
            when = now()
            if account is None and key_replaced(connection, code):
                return status(None, when, problem="code_replaced")
            blocked = device_access_for(connection, account, when, device, "status")
            if blocked:
                return status(account, when, problem="device", blocked=blocked)
            if mode == "off" or (recurring and mode != "recurring"):
                return status(account, when, problem="unavailable")
            if expected != PLANS[plan][1] or body.get("terms") != TERMS:
                return status(account, when, problem="changed")
            if recurring and body.get("consent") != TERMS:
                abort(400)
            if account is None:
                number = connection.execute("INSERT INTO plus_accounts DEFAULT VALUES").lastrowid
                connection.execute("INSERT INTO plus_keys VALUES (?, ?)", (code, number))
                account = account_for(connection, code)
            number = account["id"]
            pending = pending_order(connection, account, when)
            existing = connection.execute("SELECT invoice_id FROM plus_orders WHERE account = ? AND request_id = ?",
                                          (number, key)).fetchone()
            if existing and (not pending or pending["invoice_id"] != existing["invoice_id"]):
                return status(account, when, problem="already_used")
            if account["parent"] or (pending and pending["parent"]):
                return status(account, when, problem="managed")
            if pending:
                # A second tap or a concurrent restore may only continue the
                # same offer. Replacing it requires a separate, explicit action.
                if (pending["plan"] != plan or pending["amount"] != expected
                        or recurring != bool(pending["consent_version"])
                        or pending["cancelled"] is not None):
                    return status(account, when, problem="pending")
                return status(account, when, checkout=pending["invoice_id"])
            invoice = reserve(connection, number, plan, key, when, recurring)
            context = checkout_context(body, screens={"plus"}, placements=SOURCES)
            if context:
                connection.execute("INSERT INTO appmetrica_order_context VALUES (?, ?, ?, ?)", (invoice, *context))
            account = account_for(connection, code)
            if device_access_for(connection, account, when, device, "status"):
                # The last term ended. Start a new pair of slots for a new paying period.
                clear_devices(connection, number)
                device_access_for(connection, account, when, device, "status")
            return status(account, when, checkout=invoice)

    @app.post("/v1/plus/cancel")
    def plus_cancel():
        # This remains available even when new sales are switched off.
        code = incoming_code_hash()
        connection = db()
        with connection:
            connection.execute("BEGIN IMMEDIATE")
            account = account_for(connection, code)
            when = now()
            if account is None:
                return status(None, when, problem="code_replaced" if key_replaced(connection, code) else "unknown")
            cancel_account(connection, account, when)
            updated = account_for(connection, code)
            body = request.get_json(silent=True)
            device = device_access.read_device(body) if isinstance(body, dict) and "device" in body else None
            blocked = device_access_for(connection, updated, when, device, "status")
            return status(updated, when, blocked=blocked,
                          problem="no_device" if device is None else None)

    @app.cli.command("stop-plus-renewal")
    @click.argument("invoice", type=click.IntRange(1, 10**16 - 1))
    @click.option("--verified", is_flag=True, required=True)
    def stop_plus_renewal(invoice, verified):
        """Honor a verified request when the customer no longer has the app or code."""
        connection = db()
        with connection:
            connection.execute("BEGIN IMMEDIATE")
            account = connection.execute("""
                SELECT a.* FROM plus_accounts a JOIN plus_orders p ON p.account = a.id
                    JOIN plus_grants g ON g.invoice_id = p.invoice_id
                WHERE p.invoice_id = ?
            """, (invoice,)).fetchone()
            if not account:
                raise click.ClickException("No paid Plus invoice")
            cancel_account(connection, account, now())
            click.echo("Renewal disabled. Check plus-pending for an already submitted payment.")

    @app.cli.command("issue-plus-code")
    @click.argument("invoice", type=click.IntRange(1, 10**16 - 1))
    def issue_plus_code(invoice):
        """Recover all periods of a verified Plus purchase and invalidate the lost key."""
        connection = db()
        with connection:
            connection.execute("BEGIN IMMEDIATE")
            order = order_for(connection, invoice)
            if order is None or not order["paid_at"] or order["amount"] == order["refunded_amount"]:
                raise click.ClickException("No paid, non-refunded Plus invoice")
            code = secrets.token_hex(16)
            digest = sha256(code.encode("ascii")).hexdigest()
            connection.execute("INSERT INTO plus_revoked_keys SELECT code_hash FROM plus_keys WHERE account = ?",
                               (order["account"],))
            connection.execute("UPDATE plus_keys SET code_hash = ? WHERE account = ?", (digest, order["account"]))
            clear_devices(connection, order["account"])
        click.echo("-".join(code[i:i + 8] for i in range(0, 32, 8)))

    @app.cli.command("renew-plus")
    @click.option("--limit", type=click.IntRange(1, 1000), default=100)
    def renew_plus(limit):
        """Claim each due renewal once. An HTTP response never grants access."""
        if mode != "recurring":
            raise click.ClickException("Recurring payments are disabled")
        connection = db()
        uncertain = 0
        for _ in range(limit):
            with connection:
                connection.execute("BEGIN IMMEDIATE")
                when = now()
                account = connection.execute("""
                    SELECT * FROM plus_accounts WHERE parent IS NOT NULL AND pending IS NULL
                      AND valid_until <= ? ORDER BY valid_until, id LIMIT 1
                """, (when,)).fetchone()
                if not account:
                    break
                parent = order_for(connection, account["parent"])
                plan = parent["plan"]
                # No surprise catch-up debits after an outage or price change.
                if (when - account["valid_until"] > 86400 or parent["amount"] != PLANS[plan][1]
                        or parent["cancelled"] or parent["consent_version"] != TERMS):
                    stop_renewal(connection, account["id"], when)
                    continue
                invoice = reserve(connection, account["id"], plan, secrets.token_hex(16), when,
                                  False, parent=parent["invoice_id"])
                connection.execute("""
                    INSERT INTO appmetrica_order_context
                    SELECT ?, screen, placement, device_id FROM appmetrica_order_context WHERE invoice_id = ?
                """, (invoice, parent["invoice_id"]))
            # A committed reservation is the point of submission. Neither a
            # second worker nor a timeout may resubmit an ambiguous debit.
            accepted = gateway.renew(invoice, parent["invoice_id"], parent["amount"], PLANS[plan][2])
            with connection:
                connection.execute("UPDATE plus_orders SET dispatch = ? WHERE invoice_id = ? AND dispatch = 'submitted'",
                                   ("accepted" if accepted else "uncertain", invoice))
            if not accepted:
                uncertain += 1
        if uncertain:
            raise click.ClickException(f"{uncertain} renewal(s) need reconciliation. Do not retry the debit.")

    @app.cli.command("plus-summary")
    def plus_summary():
        """Print confirmed receipts, current access and mature first terms. Never call the gateway."""
        connection = db()
        with connection:
            connection.execute("BEGIN")
            result = billing_summary(connection, now())
        click.echo(json.dumps(dict(result, mode=gateway.mode, sales=mode), sort_keys=True, indent=2))

    @app.cli.command("plus-pending")
    def plus_pending():
        """List child invoices whose result is still unknown. No user keys or card data."""
        for row in db().execute("""
            SELECT p.invoice_id, p.dispatch, o.created_at FROM plus_orders p
            JOIN robokassa_orders o USING(invoice_id)
            WHERE p.parent IS NOT NULL AND o.paid_at IS NULL AND p.dispatch != 'unpaid'
        """):
            click.echo(f'{row["invoice_id"]} {row["dispatch"]} {row["created_at"]}')

    @app.cli.command("plus-confirm-unpaid")
    @click.argument("invoice", type=int)
    @click.option("--verified", is_flag=True, required=True)
    def plus_confirm_unpaid(invoice, verified):
        """Only after a final failure in the merchant cabinet. Do not reattempt a charge."""
        if not close_unpaid(db(), invoice):
            raise click.ClickException("No unresolved renewal")

    @app.cli.command("reconcile-plus")
    @click.option("--limit", type=click.IntRange(1, 1000), default=100)
    def reconcile_plus(limit):
        """Resolve declined renewals. Only a signed ResultURL may credit a payment."""
        if gateway.mode != "live":
            raise click.ClickException("OpStateExt is available only in live mode")
        connection = db()
        unresolved = 0
        # Rotate through old invoices so that a prolonged outage cannot starve later failures.
        rows = connection.execute("""
            SELECT p.invoice_id, p.created FROM plus_accounts a JOIN plus_orders p ON a.pending = p.invoice_id
            WHERE p.parent IS NOT NULL AND p.created <= ? ORDER BY p.created, p.invoice_id
        """, (now() - 300,)).fetchall()
        if not rows:
            return
        start = ((now() // 300) * limit) % len(rows)
        for row in (rows[start:] + rows[:start])[:limit]:
            invoice = row["invoice_id"]
            state = gateway.operation_state(invoice)
            if state in ("10", "60"):
                if close_unpaid(connection, invoice):
                    click.echo(f"{invoice} declined, renewal disabled")
            elif state == "100" or now() - row["created"] >= 3600:
                click.echo(f"{invoice} missing signed result, check the merchant cabinet")
                unresolved += 1
        if unresolved:
            raise click.ClickException(f"{unresolved} invoice(s) to check. Do not retry a debit.")
