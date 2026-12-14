from decimal import Decimal
import json
import unittest

from paywall_report import GOOGLE_PLAY_TRACKER, SEGMENTS, WINDOW_SECONDS, summarize


class PaywallReportTest(unittest.TestCase):
    def test_cohort_denominator_order_matching_and_browser_return_exclusion(self):
        def install(key, publisher="0", params=""):
            return {
                "installation_id": key, "install_timestamp": 10, "is_reattribution": "false",
                "publisher_id": publisher, "publisher_name": "Yandex.Direct" if publisher != "0" else "",
                "tracking_id": GOOGLE_PLAY_TRACKER if publisher != "0" else "", "click_url_parameters": params,
            }

        def event(key, ts, name, **params):
            return {"installation_id": key, "event_timestamp": ts, "event_name": name, "event_json": json.dumps(params)}

        def payment(key, order, ts=30):
            return {
                "installation_id": key, "event_timestamp": ts, "revenue_order_id": order,
                "revenue_product_id": "remove_ads", "revenue_price": "299.00", "revenue_quantity": "1",
                "revenue_currency": "RUB",
            }

        installs = [install("a"), install("idle"), install("b", "7", "campaign_id=717131701"),
                    install("return", "7", "campaign_id=717131701"), install("test_link", "7")]
        events = [
            event("a", 11, "paywall_shown", placement="banner"),
            event("a", 12, "purchase_clicked", placement="banner", screen="paywall", action="new"),
            event("a", 12, "checkout_opened", placement="banner", screen="paywall", action="new", order_id="1"),
            event("b", 13, "purchase_screen_shown", reason="settings", state="available", placement="settings"),
            event("b", 14, "purchase_clicked", placement="settings", screen="purchase_screen", action="new"),
            event("b", 15, "checkout_opened", placement="settings", screen="purchase_screen", action="new", order_id="2"),
            event("return", 12, "purchase_screen_shown", reason="browser_return", state="available"),
            event("return", 14, "purchase_clicked", screen="purchase_screen", action="new"),
            event("return", 15, "checkout_opened", screen="purchase_screen", action="new", order_id="3"),
        ]
        revenue = [payment("", "1"), payment("a", "1"), payment("b", "4"), payment("return", "3"),
                   payment("b", "2", ts=10 + WINDOW_SECONDS)]
        report = summarize(installs, events, revenue, 0, 20, 20 + WINDOW_SECONDS, Decimal("1200"))
        organic, direct = [report["segments"][key] for key in SEGMENTS]
        self.assertEqual(organic["installs"], 2)
        self.assertEqual(organic["paying_share_of_installs"], 0.5)
        self.assertEqual(organic["gross_revenue"], {"RUB": "299.00"})
        self.assertEqual(organic["funnels"]["A"]["paid"], {"users": 1, "share_of_previous": 1.0})
        self.assertEqual(direct["installs"], 2)
        self.assertEqual(direct["paying_users"], 2)
        self.assertEqual(direct["funnels"]["B"]["checkout_opened"]["users"], 1)
        self.assertEqual(direct["funnels"]["B"]["paid"]["users"], 0)
        self.assertEqual(direct["cost_per_buyer"], "600.00")
        self.assertEqual(report["duplicate_revenue_rows"], 1)

    def test_rejects_incomplete_cohort(self):
        with self.assertRaisesRegex(ValueError, "completed"):
            summarize([], [], [], 0, 20, 19 + WINDOW_SECONDS)


if __name__ == "__main__":
    unittest.main()
