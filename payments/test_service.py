from concurrent.futures import ThreadPoolExecutor
from contextlib import closing
import hashlib
import json
import os
from pathlib import Path
import sqlite3
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch
from urllib.parse import parse_qs, unquote, urlsplit

from robokassa import Robokassa
from service import PRICE_KOPECKS, create_app

CODE = "0123456789abcdef" * 2
OTHER_CODE = "fedcba9876543210" * 2
SHOP = "test-shop"
PASSWORD1 = "fixture-pay"
PASSWORD2 = "fixture-callback"
HEADERS = {"Authorization": f"Bearer {CODE}"}


class PaymentsTest(unittest.TestCase):
    def setUp(self):
        directory = TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.database = Path(directory.name, "test.sqlite3")
        self.gateway = Robokassa(SHOP, "test", PASSWORD1, PASSWORD2)
        self.app = create_app(self.database, self.gateway)
        self.client = self.app.test_client()

    def status(self, code=CODE):
        response = self.client.get("/v1/remove-ads", headers={"Authorization": f"Bearer {code}"})
        self.assertEqual(response.status_code, 200)
        return response.get_json()["state"]

    def checkout(self, price=PRICE_KOPECKS, client=None):
        return (client or self.client).post(
            "/v1/remove-ads/checkout", headers=HEADERS, json={"priceKopecks": price},
        ).get_json()

    def start_order(self):
        url = self.checkout()["checkoutUrl"]
        return parse_qs(urlsplit(url).query)["InvId"][0]

    def notify(self, invoice, amount="299.000000", password=PASSWORD2, **extra):
        signature = hashlib.sha256(f"{amount}:{invoice}:{password}".encode()).hexdigest().upper()
        return self.client.post("/webhooks/robokassa/result", data={
            "InvId": invoice, "OutSum": amount, "SignatureValue": signature, **extra,
        })

    def refund(self, invoice, total, reference):
        return self.app.test_cli_runner().invoke(args=[
            "record-confirmed-refund", invoice, "--total-kopecks", str(total), "--reference", reference,
        ])

    def issue_recovery_code(self, invoice):
        return self.app.test_cli_runner().invoke(args=["issue-recovery-code", invoice])

    def checkout_with_source(self, screen="paywall", placement="automatic", device="1757762239877245682"):
        response = self.client.post("/v1/remove-ads/checkout", headers=HEADERS, json={
            "priceKopecks": PRICE_KOPECKS,
            "analytics": {"screen": screen, "placement": placement, "appMetricaDeviceId": device},
        })
        self.assertEqual(response.status_code, 200)
        return response.get_json()

    def outbox(self):
        with closing(sqlite3.connect(self.database)) as db, db:
            return db.execute("SELECT invoice_id, state FROM appmetrica_revenue_outbox").fetchall()

    def send_revenue(self, app=None):
        with patch.dict(os.environ, {"APPMETRICA_TEST_APP_ID": "123", "APPMETRICA_TEST_POST_API_KEY": "fixture"}):
            return (app or self.app).test_cli_runner().invoke(args=["send-appmetrica-revenue"])

    @patch("service.post_revenue", return_value=200)
    def test_revenue_after_app_is_gone_uses_first_install_and_is_sent_once(self, post):
        first = self.checkout_with_source()
        invoice = first["orderNumber"]
        again = self.checkout_with_source("purchase_screen", "settings", "1757762239877245683")
        self.assertEqual(again["orderNumber"], invoice)
        self.assertEqual(again["purchaseSource"], {"screen": "paywall", "placement": "automatic"})
        self.assertNotIn("appMetricaDeviceId", json.dumps(again))
        self.assertEqual(self.outbox(), [])
        self.assertEqual(self.notify(invoice, amount="298.00").status_code, 400)
        self.assertEqual(self.notify(invoice, password="wrong").status_code, 403)
        self.assertEqual(self.outbox(), [])
        self.assertEqual(self.notify(invoice).data, f"OK{invoice}".encode())
        self.assertEqual(self.notify(invoice).data, f"OK{invoice}".encode())
        post.assert_not_called()
        self.assertEqual(self.outbox(), [(int(invoice), "pending")])
        restarted = create_app(self.database, self.gateway)
        result = self.send_revenue(restarted)
        self.assertEqual(result.exit_code, 0, result.output)
        post.assert_called_once()
        key, payload = post.call_args.args
        self.assertEqual(key, "fixture")
        self.assertEqual(payload["application_id"], "123")
        self.assertEqual(payload["appmetrica_device_id"], "1757762239877245682")
        self.assertEqual(payload["revenue_event_type"], "one_time_purchase")
        self.assertEqual(payload["price"], "299.00")
        self.assertEqual(payload["currency"], "RUB")
        self.assertEqual(payload["transaction_id"], int(invoice))
        self.assertEqual(payload["order_id"], int(invoice))
        self.assertEqual(json.loads(payload["payload"]), {"screen": "paywall", "placement": "automatic"})
        with closing(sqlite3.connect(self.database)) as db, db:
            paid_epoch = db.execute("SELECT strftime('%s', paid_at) FROM robokassa_orders").fetchone()[0]
        self.assertEqual(payload["event_timestamp"], int(paid_epoch))
        self.assertEqual(self.status(), "owned")
        restored = self.issue_recovery_code(invoice)
        self.assertEqual(restored.exit_code, 0, restored.output)
        self.assertEqual(self.status(restored.output.strip().replace("-", "")), "owned")
        self.assertEqual(self.notify(invoice).status_code, 200)
        self.assertEqual(self.send_revenue().exit_code, 0)
        self.assertEqual(self.outbox(), [(int(invoice), "sent")])
        post.assert_called_once()

    @patch("service.post_revenue", return_value=None)
    def test_ambiguous_delivery_is_not_resent_by_another_worker(self, post):
        invoice = self.checkout_with_source("purchase_screen", "settings")["orderNumber"]
        self.assertEqual(self.notify(invoice).status_code, 200)
        result = self.send_revenue()
        self.assertIn("uncertain", result.output)
        self.assertNotEqual(result.exit_code, 0)
        self.assertEqual(self.status(), "owned")
        self.assertEqual(self.outbox(), [(int(invoice), "uncertain")])
        self.assertEqual(self.send_revenue().exit_code, 0)
        post.assert_called_once()

    def test_legacy_or_invalid_analytics_does_not_block_purchase_or_rewrite_source(self):
        first = self.checkout_with_source(device={"invalid": CODE})
        again = self.checkout_with_source(screen="purchase_screen", placement="settings")
        self.assertEqual(again["purchaseSource"], {"screen": "paywall", "placement": "automatic"})
        self.assertEqual(again["orderNumber"], first["orderNumber"])
        self.assertEqual(self.notify(first["orderNumber"]).status_code, 200)
        self.assertEqual(self.outbox(), [])

    def test_checkout_price_signature_and_retries(self):
        self.assertEqual(self.status(), "available")
        self.assertEqual(self.checkout(1), {"state": "available", "priceKopecks": 29900, "mode": "test"})
        first = self.checkout()
        self.assertEqual(first["state"], "pending")
        url = urlsplit(first["checkoutUrl"])
        self.assertEqual((url.scheme, url.netloc, url.path),
                         ("https", "auth.robokassa.ru", "/Merchant/Index.aspx"))
        query = parse_qs(url.query)
        invoice = query["InvId"][0]
        self.assertEqual(first["orderNumber"], invoice)
        self.assertEqual(first["orderAmountKopecks"], PRICE_KOPECKS)
        receipt = query["Receipt"][0]
        self.assertIn("Receipt=%257B", url.query)
        self.assertEqual(json.loads(unquote(receipt)), {
            "items": [{
                "name": "Отключение рекламы в Aftersum",
                "quantity": 1,
                "sum": 299,
                "payment_method": "full_payment",
                "payment_object": "intellectual_activity",
                "tax": "none",
            }],
        })
        expected = hashlib.sha256(f"{SHOP}:299.00:{invoice}:{receipt}:{PASSWORD1}".encode()).hexdigest()
        self.assertEqual(query["SignatureValue"], [expected])
        self.assertEqual(query["Description"], ["Отключение рекламы в Aftersum"])
        self.assertEqual(query["IsTest"], ["1"])
        self.assertNotIn("Email", query)
        self.assertNotIn(CODE, first["checkoutUrl"])
        self.assertEqual(self.checkout(), first)
        self.assertNotIn("checkoutUrl", self.checkout(1))
        self.assertEqual(self.status(OTHER_CODE), "available")
        reopened = create_app(self.database, self.gateway).test_client()
        self.assertEqual(self.checkout(client=reopened), first)

    def test_concurrent_checkout_creates_one_invoice(self):
        with ThreadPoolExecutor(max_workers=6) as executor:
            results = list(executor.map(lambda _: self.checkout(client=self.app.test_client()), range(12)))
        self.assertEqual(len({result["checkoutUrl"] for result in results}), 1)
        with closing(sqlite3.connect(self.database)) as connection, connection:
            count, stored_code = connection.execute(
                "SELECT COUNT(*), code_hash FROM robokassa_orders",
            ).fetchone()
        self.assertEqual(count, 1)
        self.assertEqual(stored_code, hashlib.sha256(CODE.encode()).hexdigest())

    def test_browser_return_and_invalid_notifications_cannot_grant_ownership(self):
        invoice = self.start_order()
        icon_url = "/static/aftersum-icon.png"
        with self.client.get(icon_url) as icon:
            self.assertEqual(icon.status_code, 200)
            self.assertEqual(icon.mimetype, "image/png")
        font_url = "/static/roboto-regular.woff2"
        with self.client.get(font_url) as font:
            self.assertEqual(font.status_code, 200)
            self.assertEqual(font.mimetype, "font/woff2")
            self.assertTrue(font.data.startswith(b"wOF2"))
        pages = {
            "/payment-return": "Вернитесь в Aftersum",
            "/payment-return/success": "Проверьте статус покупки",
            "/payment-return/fail": "Оплата не завершена",
        }
        for path, heading in pages.items():
            for method in ("GET", "POST"):
                response = self.client.open(path, method=method, query_string={"InvId": invoice})
                self.assertEqual(response.status_code, 200)
                self.assertIn(f"<h1>{heading}</h1>", response.text)
                self.assertIn(f'src="{icon_url}"', response.text)
                self.assertIn(f'url("{font_url}")', response.text)
                self.assertIn("<span>Aftersum</span>", response.text)
                self.assertEqual(
                    '<span class="success-mark" aria-hidden="true">✓</span>' in response.text,
                    path == "/payment-return/success",
                )
                self.assertIn('href="intent://payment-return#Intent;scheme=aftersum;'
                              'package=com.breckneck.debtbook;end"', response.text)
        self.assertEqual(self.notify(invoice, password=PASSWORD1).status_code, 403)
        self.assertEqual(self.notify(invoice, password="live-callback").status_code, 403)
        self.assertEqual(self.notify("42").status_code, 404)
        self.assertEqual(self.notify(invoice, amount="298.99").status_code, 400)
        self.assertEqual(self.notify(invoice, amount="299.000001").status_code, 400)
        self.assertEqual(self.notify(invoice, amount="NaN").status_code, 400)
        self.assertEqual(self.notify(invoice, Shp_order="unexpected").status_code, 400)
        self.assertEqual(self.notify(invoice, SignatureValue="на").status_code, 403)
        self.assertEqual(self.notify(invoice, InvId=[invoice, "42"]).status_code, 400)
        self.assertEqual(self.status(), "pending")

    def test_signed_payment_is_idempotent_and_restorable(self):
        invoice = self.start_order()
        for amount in ("299.00", "299.000000"):
            response = self.notify(invoice, amount=amount, EMail="discarded@example.test")
            self.assertEqual(response.status_code, 200)
            self.assertEqual(response.text, f"OK{invoice}")
        self.assertEqual(self.status(), "owned")
        self.assertEqual(self.status(OTHER_CODE), "available")
        self.assertNotIn("checkoutUrl", self.checkout())
        self.assertEqual(self.client.get("/v1/remove-ads").status_code, 401)

    def test_issued_codes_restore_existing_order_and_follow_refunds(self):
        invoice = self.start_order()
        self.assertEqual(self.notify(invoice).status_code, 200)
        self.assertEqual(self.refund(invoice, 10000, "partial").exit_code, 0)

        # Simulate opening a database that existed before the recovery-code table was added.
        with closing(sqlite3.connect(self.database)) as connection, connection:
            connection.execute("DROP TABLE robokassa_recovery_codes")
        self.app = create_app(self.database, self.gateway)
        self.client = self.app.test_client()

        codes = []
        for _ in range(2):
            result = self.issue_recovery_code(invoice)
            self.assertEqual(result.exit_code, 0, result.output)
            formatted = result.output.strip()
            self.assertRegex(formatted, r"\A[0-9a-f]{8}(?:-[0-9a-f]{8}){3}\Z")
            codes.append(formatted.replace("-", ""))
        self.assertEqual(len(set([CODE, *codes])), 3)

        self.app = create_app(self.database, self.gateway)
        self.client = self.app.test_client()
        for code in (CODE, *codes):
            self.assertEqual(self.status(code), "owned")
        checkout = self.client.post("/v1/remove-ads/checkout", headers={"Authorization": f"Bearer {codes[0]}"},
                                    json={"priceKopecks": PRICE_KOPECKS})
        self.assertEqual(checkout.get_json(), {
            "state": "owned", "priceKopecks": 29900, "mode": "test",
            "orderNumber": invoice, "orderAmountKopecks": 29900,
        })
        with closing(sqlite3.connect(self.database)) as connection, connection:
            orders = connection.execute("SELECT invoice_id, code_hash FROM robokassa_orders").fetchall()
            stored = connection.execute("SELECT code_hash, invoice_id FROM robokassa_recovery_codes").fetchall()
        self.assertEqual(orders, [(int(invoice), hashlib.sha256(CODE.encode()).hexdigest())])
        self.assertCountEqual(stored, [(hashlib.sha256(code.encode()).hexdigest(), int(invoice)) for code in codes])

        self.assertEqual(self.refund(invoice, PRICE_KOPECKS, "completed").exit_code, 0)
        self.assertEqual(self.notify(invoice).status_code, 200)
        for code in (CODE, *codes):
            self.assertEqual(self.status(code), "refunded")

    def test_gift_survives_restart_without_order_or_revenue(self):
        with closing(sqlite3.connect(self.database)) as db:
            db.execute("DROP TABLE remove_ads_gifts")
        app = create_app(self.database, self.gateway)
        with patch("service.secrets.token_hex", return_value=CODE) as token:
            result = app.test_cli_runner().invoke(args=["issue-gift-code"])
        self.assertEqual(result.exit_code, 0)
        token.assert_called_once_with(16)
        self.assertEqual(result.output.strip(), "01234567-89abcdef-01234567-89abcdef")
        self.assertEqual(self.status(OTHER_CODE), "available")
        client = create_app(self.database, self.gateway).test_client()
        expected = {"state": "owned", "priceKopecks": PRICE_KOPECKS, "mode": "test"}
        self.assertEqual(client.get("/v1/remove-ads", headers=HEADERS).get_json(), expected)
        self.assertEqual(self.checkout_with_source(), expected)
        self.assertEqual(self.status(), "owned")
        with closing(sqlite3.connect(self.database)) as db:
            self.assertEqual(db.execute("SELECT code_hash FROM remove_ads_gifts").fetchall(),
                             [(hashlib.sha256(CODE.encode()).hexdigest(),)])
            for table in ("robokassa_orders", "robokassa_recovery_codes", "appmetrica_order_context"):
                self.assertEqual(db.execute(f"SELECT COUNT(*) FROM {table}").fetchone(), (0,))
        self.assertEqual(self.outbox(), [])

    def test_gifts_and_paid_codes_cannot_shadow_each_other(self):
        invoice = self.start_order()
        self.assertEqual(self.notify(invoice).status_code, 200)
        recovery, gift = "a" * 32, "b" * 32
        with patch("service.secrets.token_hex", side_effect=[recovery, CODE, recovery, gift, gift, OTHER_CODE]):
            self.assertEqual(self.issue_recovery_code(invoice).exit_code, 0)
            result = self.app.test_cli_runner().invoke(args=["issue-gift-code"])
            self.assertEqual(result.output.strip().replace("-", ""), gift)
            result = self.issue_recovery_code(invoice)
            self.assertEqual(result.output.strip().replace("-", ""), OTHER_CODE)
        self.assertEqual(self.refund(invoice, PRICE_KOPECKS, "fixture").exit_code, 0)
        for code in (CODE, recovery, OTHER_CODE):
            self.assertEqual(self.status(code), "refunded")
        self.assertEqual(self.status(gift), "owned")

    def test_issue_recovery_code_requires_confirmed_payment_with_remaining_amount(self):
        invoice = self.start_order()
        for invalid_invoice in ("42", invoice):
            result = self.issue_recovery_code(invalid_invoice)
            self.assertEqual(result.exit_code, 1)
            self.assertIn("no confirmed payment", result.output)
        self.assertEqual(self.notify(invoice).status_code, 200)
        self.assertEqual(self.refund(invoice, PRICE_KOPECKS, "completed").exit_code, 0)
        result = self.issue_recovery_code(invoice)
        self.assertEqual(result.exit_code, 1)
        self.assertIn("fully refunded", result.output)
        with closing(sqlite3.connect(self.database)) as connection, connection:
            self.assertEqual(connection.execute("SELECT COUNT(*) FROM robokassa_recovery_codes").fetchone(), (0,))

    def test_cabinet_refund_is_partial_then_terminal(self):
        invoice = self.start_order()
        self.assertNotEqual(self.refund(invoice, PRICE_KOPECKS, "not-paid").exit_code, 0)
        self.assertEqual(self.notify(invoice).status_code, 200)
        self.assertEqual(self.refund(invoice, 10000, "partial").exit_code, 0)
        self.assertEqual(self.status(), "owned")
        self.assertEqual(self.refund(invoice, 10000, "partial").exit_code, 0)
        self.assertNotEqual(self.refund(invoice, 20000, "partial").exit_code, 0)
        self.assertNotEqual(self.refund(invoice, 29901, "overpayment").exit_code, 0)
        self.assertEqual(self.refund(invoice, 29900, "completed").exit_code, 0)
        self.assertEqual(self.refund(invoice, 29900, "completed").exit_code, 0)
        self.assertEqual(self.status(), "refunded")
        self.assertEqual(self.notify(invoice).text, f"OK{invoice}")
        self.assertEqual(self.checkout(), {
            "state": "refunded", "priceKopecks": 29900, "mode": "test",
            "orderNumber": invoice, "orderAmountKopecks": 29900,
        })
        self.assertEqual(self.status(), "refunded")

    def test_live_has_no_test_flag_and_cannot_reuse_test_database(self):
        live = Robokassa(SHOP, "live", "live-first", "live-second")
        with self.assertRaisesRegex(ValueError, "different Robokassa shop or mode"):
            create_app(self.database, live)
        client = create_app(self.database.with_name("live.sqlite3"), live).test_client()
        result = self.checkout(client=client)
        self.assertEqual(result["mode"], "live")
        self.assertNotIn("IsTest", parse_qs(urlsplit(result["checkoutUrl"]).query))


if __name__ == "__main__":
    unittest.main()
