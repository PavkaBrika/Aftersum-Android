"""AppMetrica purchase context and server-to-server revenue delivery."""
from datetime import datetime, timezone
from decimal import Decimal
import csv
import io
import json
import os
import re
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode
from urllib.request import HTTPRedirectHandler, Request, build_opener

SCREENS = {"paywall", "purchase_screen"}
PLACEMENTS = {"banner", "settings", "automatic"}
REVENUE_URL = "https://api.appmetrica.yandex.com/logs/v1/import/revenue.csv"


def checkout_context(body, *, screens=SCREENS, placements=PLACEMENTS):
    context = body.get("analytics")
    if not isinstance(context, dict):
        return None
    screen, placement, device = (context.get(key) for key in ("screen", "placement", "appMetricaDeviceId"))
    if not isinstance(screen, str) or screen not in screens:
        return None
    if not isinstance(placement, str) or placement not in placements:
        placement = None
    # The SDK exposes the unsigned numeric hash as a string. Do not store the raw device ID.
    if not isinstance(device, str) or not re.fullmatch(r"[1-9][0-9]{0,19}", device) or int(device) >= 2**64:
        device = None
    return screen, placement, device


def claim_revenue(connection):
    with connection:
        connection.execute("BEGIN IMMEDIATE")
        row = connection.execute("""
            SELECT o.invoice_id, o.amount, o.paid_at, c.screen, c.placement, c.device_id, p.plan, p.renewal
            FROM appmetrica_revenue_outbox AS r
            JOIN robokassa_orders AS o USING (invoice_id)
            JOIN appmetrica_order_context AS c USING (invoice_id)
            LEFT JOIN plus_orders p USING (invoice_id)
            WHERE r.state = 'pending'
            ORDER BY o.paid_at, o.invoice_id LIMIT 1
        """).fetchone()
        if row is not None:
            # Commit before the HTTP call. Another worker cannot deliver the same order, even
            # if this process exits before getting a response from AppMetrica.
            connection.execute("""
                UPDATE appmetrica_revenue_outbox SET state = 'sending', updated_at = CURRENT_TIMESTAMP
                WHERE invoice_id = ?
            """, (row["invoice_id"],))
        return row


def revenue_fields(order, app_id):
    invoice = order["invoice_id"]
    plan = order["plan"] if "plan" in order.keys() else None
    event = "one_time_purchase"
    if plan:
        event = "subscription_renewed" if order["renewal"] else "subscription_started"
    context = {"screen": order["screen"]}
    if order["placement"] is not None:
        context["placement"] = order["placement"]
    paid_at = datetime.fromisoformat(order["paid_at"]).replace(tzinfo=timezone.utc)
    return {
        "application_id": app_id,
        "appmetrica_device_id": order["device_id"],
        "revenue_event_type": event,
        "event_timestamp": int(paid_at.timestamp()),
        "price": f'{Decimal(order["amount"]) / 100:.2f}',
        "currency": "RUB",
        "product_id": f"plus_{plan}" if plan else "remove_ads",
        "quantity": 1,
        "transaction_id": invoice,
        "order_id": invoice,
        "payload": json.dumps(context, separators=(",", ":")),
        "os_name": "android",
        "app_package_name": "com.breckneck.debtbook",
        "session_type": "foreground",  # Count users, even though the server is the sender.
    }


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def post_revenue(key, fields):
    data = io.StringIO(newline="")
    writer = csv.DictWriter(data, fieldnames=list(fields))
    writer.writeheader()
    writer.writerow(fields)
    req = Request(
        REVENUE_URL + "?" + urlencode({"post_api_key": key}),
        data=data.getvalue().encode("utf-8"),
        headers={"Content-Type": "text/csv; charset=utf-8"},
        method="POST",
    )
    try:
        with build_opener(NoRedirect()).open(req, timeout=10) as response:
            return response.status
    except HTTPError as error:
        error.close()
        return error.code
    except (URLError, OSError):
        # No response does not establish that the server failed to write the event.
        return None


def appmetrica_credentials(mode):
    prefix = f"APPMETRICA_{mode.upper()}_"
    key = os.getenv(prefix + "POST_API_KEY", "").strip()
    app_id = os.getenv(prefix + "APP_ID", "").strip()
    if not key or not re.fullmatch(r"[1-9][0-9]*", app_id):
        return None
    return key, app_id
