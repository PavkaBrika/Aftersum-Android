from concurrent.futures import ThreadPoolExecutor
from contextlib import closing
from datetime import datetime
import hashlib
import json
import os
from pathlib import Path
import sqlite3
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch
from urllib.parse import parse_qs, unquote, urlsplit

import click
import appmetrica
from robokassa import Robokassa
from service import create_app
import subscriptions as plus

CODE = "d0123456789abcfe" * 2
HEADERS = {"Authorization": f"Bearer {CODE}"}
PHONE = {"hash": "1" * 64, "model": "Test phone"}


def epoch(day):
    return int(datetime.fromisoformat(day + "T12:30:15+00:00").timestamp())


class PlusTest(unittest.TestCase):
    def setUp(self):
        directory = TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.database = Path(directory.name, "test.sqlite3")
        self.gateway = Robokassa("test-shop", "test", "fixture", "result-pass")
        self.build("recurring")
        self.clock = patch("subscriptions.now", return_value=epoch("2028-01-31"))
        self.now = self.clock.start()
        self.addCleanup(self.clock.stop)

    def build(self, mode):
        with patch.dict(os.environ, AFTERSUM_PLUS_SALES=mode):
            self.app = create_app(self.database, self.gateway)
        self.client = self.app.test_client()

    def status(self, headers=HEADERS, device=PHONE, action="status", **fields):
        response = self.client.post("/v1/plus", headers=headers, json={
            "device": device, "action": action, **fields,
        })
        self.assertEqual(200, response.status_code)
        self.assertEqual("no-store", response.headers["Cache-Control"])
        return response.json

    def buy(self, recurring=True, plan="month", key="a", client=None, **extra):
        data = {"plan": plan, "priceKopecks": plus.PLANS[plan][1], "terms": plus.TERMS, "device": PHONE,
                "requestId": key * 32, "recurring": recurring, "consent": plus.TERMS,
                "analytics": {"screen": "plus", "placement": "limits", "appMetricaDeviceId": "123456789"}}
        return (client or self.client).post("/v1/plus/checkout", headers=HEADERS, json={**data, **extra})

    def notify(self, invoice, amount="99.000000", password="result-pass", client=None):
        signature = hashlib.sha256(f"{amount}:{invoice}:{password}".encode()).hexdigest()
        return (client or self.client).post("/webhooks/robokassa/result", data={
            "InvId": invoice, "OutSum": amount, "SignatureValue": signature,
        })

    def pay(self, **args):
        invoice = self.buy(**args).json["pending"]["number"]
        amount = "790.00" if args.get("plan") == "year" else "99.00"
        self.assertEqual(self.notify(invoice, amount).text, f"OK{invoice}")
        return invoice

    def cancel(self):
        return self.client.post("/v1/plus/cancel", headers=HEADERS, json={"device": PHONE}).json

    def cli(self, *args, ok=True):
        result = self.app.test_cli_runner().invoke(args=list(args))
        self.assertEqual(result.exit_code == 0, ok, (result.exception, result.output))
        return result.output.strip()

    def test_summary_waits_for_a_full_calendar_term_and_counts_confirmed_charges_only(self):
        parent = self.pay()
        report = json.loads(self.cli("plus-summary"))
        self.assertEqual(report["accounts"], dict(active=1, active_recurring=1, due=0, unresolved_renewals=0))
        self.assertEqual(report["first_terms"]["2028-01"]["month"]["mature"], 0)
        self.now.return_value = epoch("2028-02-29")
        self.assertEqual(json.loads(self.cli("plus-summary"))["accounts"]["due"], 1)
        with patch.object(self.gateway, "renew", return_value=True):
            self.cli("renew-plus")
        pending = self.status()["pending"]["number"]
        self.now.return_value = epoch("2028-03-01")
        report = json.loads(self.cli("plus-summary"))
        self.assertEqual(report["accounts"]["unresolved_renewals"], 1)
        self.assertEqual(report["first_terms"]["2028-01"]["month"]["automatic"], 0)
        self.assertEqual(self.notify(pending).status_code, 200)
        self.notify(pending)
        output = self.cli("plus-summary")
        for private in [parent, pending, "123456789", "fixture", HEADERS["Authorization"]]:
            self.assertNotIn(private, output)
        report = json.loads(output)
        self.assertEqual(report["first_terms"]["2028-01"]["month"],
                         dict(starts=1, mature=1, manual=0, automatic=1, refunded_starts=0))
        self.assertEqual(report["receipts"]["2028-03"]["confirmed"], 1)
        self.assertEqual(report["accounts"]["unresolved_renewals"], 0)

    def test_summary_handles_early_payments_and_refunds_without_double_counting(self):
        self.assertEqual(json.loads(self.cli("plus-summary"))["first_terms"], {})
        first = self.pay(recurring=False)
        second = self.pay(recurring=False, key="b")
        self.pay(recurring=False, key="c", plan="year")
        self.cli("record-confirmed-refund", second, "--total-kopecks", "200", "--reference", "partial")
        report = json.loads(self.cli("plus-summary"))
        self.assertEqual(report["receipts"]["2028-01"], dict(confirmed=3, gross_kopecks=98800,
                                                            refunded_kopecks=200, net_kopecks=98600))
        self.assertEqual(report["first_terms"]["2028-01"]["month"]["manual"], 0)
        self.now.return_value = epoch("2028-03-01")
        self.assertEqual(json.loads(self.cli("plus-summary"))["first_terms"]["2028-01"]["month"]["manual"], 1)
        self.cli("record-confirmed-refund", first, "--total-kopecks", "9900", "--reference", "full")
        report = json.loads(self.cli("plus-summary"))
        self.assertEqual(report["first_terms"]["2028-01"]["month"],
                         dict(starts=1, mature=1, manual=0, automatic=0, refunded_starts=1))
        self.assertEqual(report["receipts"]["2028-01"]["net_kopecks"], 88700)

    def test_summary_separates_late_reactivation_from_first_renewal(self):
        self.pay(plan="year", recurring=False)
        self.now.return_value = epoch("2029-02-02")
        self.pay(recurring=False, key="b")
        report = json.loads(self.cli("plus-summary"))
        self.assertEqual(report["first_terms"]["2028-01"]["year"],
                         dict(starts=1, mature=1, manual=0, automatic=0, refunded_starts=0))
        self.assertEqual(report["accounts"]["active"], 1)

    def test_shared_redirect_chooses_plus_without_reading_or_crediting_the_other_shop(self):
        invoice = self.buy().json["pending"]["number"]
        other = create_app(self.database.with_name("other.sqlite3"), self.gateway).test_client()
        for outcome in ("success", "fail"):
            page = other.get(f"/payment-return/{outcome}", query_string={"InvId": invoice})
            self.assertIn("intent://plus-return#Intent", page.text)
            for value in ("1000000000000001", "3000000000000000", "", "2x"):
                page = other.get(f"/payment-return/{outcome}", query_string={"InvId": value})
                self.assertIn("intent://payment-return#Intent", page.text)
        self.assertEqual("available", self.status()["state"])

    def test_calendar_boundaries(self):
        self.assertEqual(plus.add_months(epoch("2028-02-29"), 12, 29), epoch("2029-02-28"))
        self.assertEqual(plus.add_months(epoch("2027-12-31"), 1, 31), epoch("2028-01-31"))
        self.assertEqual(plus.add_months(epoch("2027-01-31"), 1, 31), epoch("2027-02-28"))

    def test_price_terms_opt_in_and_release_switches(self):
        self.assertEqual(self.client.get("/v1/plus").status_code, 401)
        self.assertEqual(self.client.post("/v1/plus/cancel").status_code, 401)
        self.assertEqual(self.buy(consent=None).status_code, 400)
        self.assertEqual(self.buy(priceKopecks=True).status_code, 400)
        self.assertEqual(self.buy(requestId="1").status_code, 400)
        self.assertEqual(self.buy(recurring="true").status_code, 400)
        self.assertEqual(self.buy(terms="old").json["problem"], "changed")
        self.assertEqual(self.buy(priceKopecks=9901).json["problem"], "changed")
        self.assertNotIn("pending", self.status())
        self.build("off")
        self.assertEqual(self.status()["prices"], {})
        self.assertEqual(self.buy().json["problem"], "unavailable")
        self.cli("renew-plus", ok=False)
        self.build("prepaid")
        self.assertEqual(self.buy().json["problem"], "unavailable")
        data = self.buy(recurring=False, plan="year", consent=None).json
        params = parse_qs(urlsplit(data["checkoutUrl"]).query)
        self.assertNotIn("Recurring", params)
        self.assertEqual(params["OutSum"], ["790.00"])
        self.assertEqual(params["IsTest"], ["1"])
        self.assertNotIn(CODE, data["checkoutUrl"])
        self.assertIn("Plus", json.loads(unquote(params["Receipt"][0]))["items"][0]["name"])
        self.assertEqual(params["SignatureValue"], [hashlib.sha256(
            f'test-shop:790.00:{params["InvId"][0]}:{params["Receipt"][0]}:fixture'.encode()).hexdigest()])

    def test_signed_notification_and_concurrent_idempotency(self):
        with ThreadPoolExecutor(max_workers=5) as pool:
            responses = list(pool.map(lambda i: self.buy(client=self.app.test_client()).json, range(8)))
        self.assertEqual(len({r["checkoutUrl"] for r in responses}), 1)
        self.assertIn("Recurring=true", responses[0]["checkoutUrl"])
        invoice = responses[0]["pending"]["number"]
        self.assertEqual(self.buy(plan="year", key="b").json["problem"], "pending")
        page = self.client.get("/payment-return/success", query_string={"InvId": invoice})
        self.assertIn("intent://plus-return#Intent", page.text)
        self.assertNotIn(invoice, page.text)
        self.assertEqual(self.notify(invoice, password="wrong").status_code, 403)
        self.assertEqual(self.notify(invoice, amount="299.00").status_code, 400)
        self.assertEqual(self.status()["state"], "available")
        with ThreadPoolExecutor(max_workers=5) as pool:
            responses = list(pool.map(lambda _: self.notify(invoice, client=self.app.test_client()), range(8)))
        self.assertEqual({r.text for r in responses}, {f"OK{invoice}"})
        self.assertEqual(self.status()["validUntil"], epoch("2028-02-29"))
        self.assertEqual(self.buy().json["problem"], "already_used")
        self.assertEqual(self.buy(key="b").json["problem"], "managed")
        self.assertTrue(self.status()["renewing"])
        self.assertEqual(self.client.get("/v1/remove-ads", headers=HEADERS).json["state"], "available")
        self.cli("issue-recovery-code", invoice, ok=False)
        self.assertEqual(self.status()["state"], "active")

    def test_early_payment_adds_to_remainder_and_expired_starts_today(self):
        self.pay(recurring=False)
        self.now.return_value = epoch("2028-02-08")
        self.pay(recurring=False, key="b")
        self.assertEqual(self.status()["validUntil"], epoch("2028-03-31"))
        self.now.return_value = epoch("2028-04-04")
        self.assertEqual(self.status()["state"], "expired")
        self.pay(recurring=False, key="c", plan="year")
        self.assertEqual(self.status()["validUntil"], epoch("2029-04-04"))

    def test_cancel_before_and_after_first_payment_is_idempotent(self):
        invoice = self.buy().json["pending"]["number"]
        self.cancel()
        self.notify(invoice)
        self.assertFalse(self.status()["renewing"])
        self.assertEqual(self.status()["state"], "active")
        self.pay(key="b")
        self.build("off")
        self.assertFalse(self.cancel()["renewing"])
        self.assertEqual(self.cancel()["validUntil"], epoch("2028-03-31"))
        self.build("recurring")
        self.now.return_value = epoch("2028-03-31")
        with patch.object(self.gateway, "renew") as renew:
            self.cli("renew-plus")
            renew.assert_not_called()
        self.assertEqual(self.status()["state"], "expired")

    def test_expired_checkout_cannot_resurrect_a_mandate(self):
        invoice = self.buy().json["pending"]["number"]
        self.now.return_value += plus.CHECKOUT_SECONDS
        self.assertNotIn("pending", self.status())
        self.notify(invoice)
        self.assertFalse(self.status()["renewing"])
        self.assertEqual(self.status()["state"], "active")

    def test_single_child_even_if_two_workers_race_and_callback_repeats(self):
        parent = self.pay()
        self.now.return_value = epoch("2028-02-29")
        with patch.object(self.gateway, "renew", return_value=True) as renew:
            # Invoke Flask's command under separate request-local connections.
            def invoke(_):
                command = self.app.cli.commands["renew-plus"]
                with self.app.app_context(), click.Context(command) as ctx:
                    ctx.invoke(command, limit=10)
            with ThreadPoolExecutor(max_workers=2) as pool:
                list(pool.map(invoke, range(2)))
        self.assertEqual(renew.call_count, 1)
        child = self.status()["pending"]["number"]
        self.assertTrue(self.status()["pending"]["automatic"])
        self.assertEqual(self.status()["state"], "expired")
        self.assertEqual(renew.call_args.args[:3], (int(child), int(parent), 9900))
        self.assertNotEqual(parent, child)
        self.assertIn(child, self.cli("plus-pending"))
        self.assertEqual(self.notify(child).status_code, 200)
        self.notify(child)
        self.assertEqual(self.status()["validUntil"], epoch("2028-03-31"))
        self.assertTrue(self.status()["renewing"])
        self.assertEqual(self.cli("plus-pending"), "")
        with closing(sqlite3.connect(self.database)) as db:
            db.row_factory = sqlite3.Row
            events = [appmetrica.revenue_fields(appmetrica.claim_revenue(db), "123") for _ in range(2)]
            self.assertIsNone(appmetrica.claim_revenue(db))
            self.assertEqual({e["revenue_event_type"] for e in events}, {"subscription_started", "subscription_renewed"})
            self.assertEqual({e["product_id"] for e in events}, {"plus_month"})
            self.assertEqual({str(e["order_id"]) for e in events}, {child, parent})
            self.assertEqual({e["price"] for e in events}, {"99.00"})

    def test_timeout_blocks_new_debits_cancel_does_not_restore_after_late_callback(self):
        self.pay()
        self.now.return_value = epoch("2028-02-29")
        with patch.object(self.gateway, "renew", return_value=False) as renew:
            self.cli("renew-plus", ok=False)
            self.cli("renew-plus")
            renew.assert_called_once()
        child = self.status()["pending"]["number"]
        self.cancel()
        self.assertEqual(self.buy(key="c").json["problem"], "managed")
        self.notify(child)
        self.assertFalse(self.status()["renewing"])
        self.assertEqual(self.status()["validUntil"], epoch("2028-03-31"))
        self.cli("plus-confirm-unpaid", child, "--verified", ok=False)

    def test_confirmed_decline_releases_manual_checkout(self):
        self.pay()
        self.now.return_value = epoch("2028-02-29")
        with patch.object(self.gateway, "renew", return_value=True):
            self.cli("renew-plus")
        child = self.status()["pending"]["number"]
        self.cli("plus-confirm-unpaid", child, ok=False)
        self.cli("plus-confirm-unpaid", child, "--verified")
        self.assertFalse(self.status()["renewing"])
        self.assertNotIn("pending", self.status())
        self.pay(key="b", recurring=False)

    def test_full_refund_rebuilds_remaining_grants_and_stops_auto_renewal(self):
        first = self.pay(recurring=False)
        self.now.return_value = epoch("2028-02-02")
        second = self.pay(key="b")
        self.cli("record-confirmed-refund", first, "--total-kopecks", "200", "--reference", "partial")
        self.assertTrue(self.status()["renewing"])
        self.cli("record-confirmed-refund", first, "--total-kopecks", "9900", "--reference", "full")
        self.assertFalse(self.status()["renewing"])
        self.assertEqual(self.status()["validUntil"], epoch("2028-03-02"))
        self.cli("record-confirmed-refund", second, "--total-kopecks", "9900", "--reference", "full")
        self.assertEqual(self.status()["state"], "refunded")
        self.notify(second)
        self.assertEqual(self.status()["state"], "refunded")

    def test_recovery_rotates_hash_without_issuing_another_order(self):
        invoice = self.pay()
        code = self.cli("issue-plus-code", invoice).replace("-", "")
        self.assertEqual(len(code), 32)
        self.assertEqual(self.status()["state"], "available")
        headers = {"Authorization": f"Bearer {code}"}
        self.assertEqual(self.status(headers)["orderNumber"], invoice)
        self.assertEqual(self.client.get("/v1/remove-ads", headers=headers).json["state"], "available")
        self.assertFalse(self.client.post("/v1/plus/cancel", headers=headers).json["renewing"])

    def test_lost_key_cannot_resubscribe_or_claim_it_cancelled_a_live_mandate(self):
        self.assertEqual("unknown", self.cancel()["problem"])
        invoice = self.pay()
        new_code = self.cli("issue-plus-code", invoice).replace("-", "")
        headers = {"Authorization": f"Bearer {new_code}"}
        self.build("recurring")
        for denied in (self.status(), self.status(action="restore"), self.cancel(), self.buy(key="b").json):
            self.assertEqual("code_replaced", denied["problem"])
            self.assertEqual({}, denied["prices"])
            self.assertNotIn("checkoutUrl", denied)
            self.assertNotIn("orderNumber", denied)
        self.assertTrue(self.status(headers)["renewing"])
        with closing(sqlite3.connect(self.database)) as connection:
            self.assertEqual(1, connection.execute("SELECT count(*) FROM plus_accounts").fetchone()[0])
            self.assertEqual(1, connection.execute("SELECT count(*) FROM plus_orders").fetchone()[0])
        cancellation = self.client.post("/v1/plus/cancel", headers=headers, json={"device": PHONE}).json
        self.assertNotIn("problem", cancellation)
        self.assertFalse(cancellation["renewing"])
        self.assertEqual("active", cancellation["state"])

    def test_price_change_or_outage_cannot_charge(self):
        self.pay()
        self.now.return_value = epoch("2028-02-29")
        with patch.dict(plus.PLANS, month=(1, 12900, "new")), patch.object(self.gateway, "renew") as renew:
            self.cli("renew-plus")
            renew.assert_not_called()
        self.assertFalse(self.status()["renewing"])
        self.pay(key="b")
        self.now.return_value = epoch("2028-04-05")
        with patch.object(self.gateway, "renew") as renew:
            self.cli("renew-plus")
            renew.assert_not_called()
        self.assertFalse(self.status()["renewing"])

    def test_gateway_posts_signed_child_and_never_redirects_or_retries(self):
        with patch("robokassa.http.client.HTTPSConnection") as connector:
            conn = connector.return_value
            conn.getresponse.return_value.status = 200
            conn.getresponse.return_value.read.return_value = b"OK22"
            self.assertTrue(self.gateway.renew(22, 11, 9900, "Aftersum Plus"))
            self.assertEqual(conn.request.call_args.args, ("POST", "/Merchant/Recurring"))
            params = parse_qs(conn.request.call_args.kwargs["body"])
            self.assertEqual(params["InvoiceID"], ["22"])
            self.assertEqual(params["PreviousInvoiceID"], ["11"])
            self.assertNotIn("Recurring", params)
            self.assertEqual(params["SignatureValue"], [hashlib.sha256(
                f'test-shop:99.00:22:{params["Receipt"][0]}:fixture'.encode()).hexdigest()])
            conn.getresponse.return_value.status = 302
            self.assertFalse(self.gateway.renew(23, 11, 9900, "Plus"))
            conn.request.side_effect = TimeoutError()
            self.assertFalse(self.gateway.renew(24, 11, 9900, "Plus"))
            self.assertEqual(conn.request.call_count, 3)

    def test_support_can_cancel_a_mandate_without_exposing_or_rotating_the_key(self):
        invoice = self.pay()
        self.cli("stop-plus-renewal", invoice, ok=False)
        self.cli("stop-plus-renewal", "1", "--verified", ok=False)
        self.assertTrue(self.status()["renewing"])
        self.cli("stop-plus-renewal", invoice, "--verified")
        self.cli("stop-plus-renewal", invoice, "--verified")
        self.assertFalse(self.status()["renewing"])
        self.assertEqual(self.status()["validUntil"], epoch("2028-02-29"))

    def test_a_delayed_child_preserves_the_anchor_after_february(self):
        self.pay()
        self.now.return_value = epoch("2028-02-29") + 120
        with patch.object(self.gateway, "renew", return_value=True):
            self.cli("renew-plus")
        self.notify(self.status()["pending"]["number"])
        self.assertEqual(self.status()["validUntil"], epoch("2028-03-31") + 120)

    def test_reconciliation_checks_only_live_mature_invoices_and_never_grants_access(self):
        self.pay()
        self.now.return_value = epoch("2028-02-29")
        with patch.object(self.gateway, "renew", return_value=False):
            self.cli("renew-plus", ok=False)
        child = self.status()["pending"]["number"]
        with patch.object(self.gateway, "operation_state") as state:
            self.cli("reconcile-plus", ok=False)
            with patch.object(self.gateway, "mode", "live"):
                self.cli("reconcile-plus")
                state.assert_not_called()
                self.now.return_value += 300
                for status in (None, "5", "20", "50", "80", "100"):
                    state.return_value = status
                    self.cli("reconcile-plus", ok=status != "100")
                    self.assertEqual(self.status()["pending"]["number"], child)
                    self.assertEqual(self.status()["state"], "expired")
                state.return_value = "10"
                self.cli("reconcile-plus")
                state.assert_called_with(int(child))
            self.assertNotIn("pending", self.status())
            self.assertFalse(self.status()["renewing"])
            self.notify(child)
            self.assertEqual(self.status()["state"], "active")
            self.assertFalse(self.status()["renewing"])

    def test_reconciliation_does_not_override_a_concurrent_success(self):
        self.pay()
        self.now.return_value = epoch("2028-02-29")
        with patch.object(self.gateway, "renew", return_value=True):
            self.cli("renew-plus")
        child = self.status()["pending"]["number"]
        self.now.return_value += 600

        def late_result(invoice):
            self.assertEqual(str(invoice), child)
            self.assertEqual(200, self.notify(child).status_code)
            return "60"

        with patch.object(self.gateway, "mode", "live"), patch.object(self.gateway, "operation_state", late_result):
            self.cli("reconcile-plus")
        self.assertEqual(self.status()["state"], "active")
        self.assertTrue(self.status()["renewing"])

    def test_operation_state_checks_signature_namespace_and_ambiguous_responses(self):
        gateway = Robokassa("test-shop", "live", "fixture", "result-pass")
        with patch("robokassa.http.client.HTTPSConnection") as connector:
            with self.assertRaises(ValueError):
                self.gateway.operation_state(123)
            connector.assert_not_called()
            conn = connector.return_value
            response = conn.getresponse.return_value
            response.status = 200
            valid = (b'<OperationStateResponse xmlns="http://merchant.roboxchange.com/WebService/">'
                     b'<Result><Code>0</Code></Result><State><Code>60</Code></State></OperationStateResponse>')
            for raw in (b"oops", valid.replace(b">0<", b">3<"), valid.replace(b"merchant.", b"other."),
                        b"<!DOCTYPE test>" + valid, valid.replace(b"</State>", b"<Code>10</Code></State>")):
                response.read.return_value = raw
                self.assertIsNone(gateway.operation_state(123))
            response.read.return_value = valid
            self.assertEqual("60", gateway.operation_state(123))
            method, url = conn.request.call_args.args
            self.assertEqual("GET", method)
            query = parse_qs(urlsplit(url).query)
            self.assertEqual(query["InvoiceID"], ["123"])
            self.assertEqual(query["Signature"], [hashlib.sha256(b"test-shop:123:result-pass").hexdigest()])
            response.status = 302
            self.assertIsNone(gateway.operation_state(123))
            conn.request.side_effect = TimeoutError()
            self.assertIsNone(gateway.operation_state(123))

    def test_device_limit_transfer_and_billing_rights_are_independent(self):
        second = {"hash": "2" * 64, "model": "Tablet"}
        third = {"hash": "3" * 64, "model": "Replacement"}
        self.assertEqual(self.buy(device=None).status_code, 400)
        invoice = self.pay()
        self.assertEqual("available", self.client.get("/v1/plus", headers=HEADERS).json["state"])
        self.assertEqual("allowed", self.status(device=second, action="restore")["deviceAccess"]["state"])
        self.assertEqual("moved", self.status(device=third)["deviceAccess"]["state"])
        limited = self.status(device=third, action="restore")["deviceAccess"]
        self.assertEqual("device_limit", limited["state"])
        self.assertEqual(0, limited["retryAt"])
        self.assertEqual(2, len(limited["devices"]))
        self.assertNotIn(second["hash"], str(limited))
        former = next(d for d in limited["devices"] if d["model"] == second["model"])
        transferred = self.status(device=third, action="transfer", replace=former["slot"])
        self.assertEqual("allowed", transferred["deviceAccess"]["state"])
        self.assertEqual(transferred, self.status(device=third, action="transfer", replace=former["slot"]))
        self.assertEqual("moved", self.status(device=second)["deviceAccess"]["state"])
        self.assertGreater(self.status(device=second, action="restore")["deviceAccess"]["retryAt"], 0)
        self.assertTrue(self.status()["renewing"])
        cancelled = self.client.post("/v1/plus/cancel", headers=HEADERS, json={"device": second}).json
        self.assertFalse(cancelled["renewing"])
        self.assertEqual("moved", cancelled["deviceAccess"]["state"])
        self.assertEqual("device", self.buy(device=second, recurring=False, key="b").json["problem"])
        self.assertEqual(invoice, self.status()["orderNumber"])
        self.assertEqual("allowed", self.status()["deviceAccess"]["state"])
        self.assertEqual("active", self.status()["state"])

    def test_missing_device_id_allows_cancellation_but_not_activation(self):
        invoice = self.pay()
        review = self.client.post("/v1/plus", headers=HEADERS, json={"action": "status"}).json
        self.assertEqual("moved", review["deviceAccess"]["state"])
        self.assertEqual("no_device", review["problem"])
        self.assertEqual(invoice, review["orderNumber"])
        self.assertTrue(review["renewing"])
        self.assertEqual(400, self.client.post("/v1/plus", headers=HEADERS, json={"action": "restore"}).status_code)
        cancelled = self.client.post("/v1/plus/cancel", headers=HEADERS, json={}).json
        self.assertFalse(cancelled["renewing"])
        self.assertEqual("moved", cancelled["deviceAccess"]["state"])
        self.assertEqual("allowed", self.status()["deviceAccess"]["state"])
        self.assertEqual("active", self.status()["state"])

    def test_revoking_the_key_resets_device_slots_and_denies_the_old_code(self):
        invoice = self.pay()
        self.status(device={"hash": "2" * 64, "model": "Tablet"}, action="restore")
        new_code = self.cli("issue-plus-code", invoice).replace("-", "")
        self.assertEqual("available", self.status()["state"])
        new_headers = {"Authorization": f"Bearer {new_code}"}
        access = self.status(headers=new_headers, action="restore", device={"hash": "3" * 64, "model": "New"})
        self.assertEqual("allowed", access["deviceAccess"]["state"])
        self.assertTrue(access["renewing"])
        self.assertFalse(self.client.post("/v1/plus/cancel", headers=new_headers).json["renewing"])
        self.assertEqual("active", self.status(new_headers)["state"])
