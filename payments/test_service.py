from concurrent.futures import ThreadPoolExecutor
import hashlib
import json
from pathlib import Path
import sqlite3
from tempfile import TemporaryDirectory
import unittest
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
        with sqlite3.connect(self.database) as connection:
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
        self.assertEqual(self.checkout(), {"state": "refunded", "priceKopecks": 29900, "mode": "test"})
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
