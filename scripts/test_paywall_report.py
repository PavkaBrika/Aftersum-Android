from decimal import Decimal
import json
import unittest

from paywall_report import GOOGLE_PLAY_TRACKER, SEGMENTS, WINDOW_SECONDS, summarize
from plus_report import summarize as summarize_plus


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


def plus_path(source="checks", install="uid", order="inv", ts=5, action="buy", screen="plus"):
    context = {"screen": screen, "placement": source}
    plan = {"plan": "month", "renewal": "manual"}

    def event(name, **fields):
        return dict(event_name=name, event_timestamp=ts, installation_id=install,
                    event_json=json.dumps({**context, **fields}))
    return [
        event("plus_offer_shown", action=action), event("action_pressed", action=action),
        event("plus_checkout_requested", **plan), event("plus_checkout_opened", order_id=order, **plan),
    ]


def plus_sale(order="inv", ts=6, product="plus_month", amount="99.00"):
    return dict(revenue_order_id=order, event_timestamp=ts, revenue_product_id=product,
                revenue_price=amount, revenue_quantity="1", revenue_currency="RUB")


class PlusReportTest(unittest.TestCase):
    def measure(self, events, sales):
        return summarize_plus(events, sales, 0, 100, WINDOW_SECONDS + 100)

    def test_same_second_order_matching_dedup_and_disjoint_products(self):
        report = self.measure(reversed(plus_path()), [plus_sale(), plus_sale(), plus_sale("other", product="remove_ads"),
                                                plus_sale("automatic"), plus_sale("refund", amount="-2")])
        self.assertEqual(1, report["viewers"])
        self.assertEqual(1, report["buyers"])
        self.assertEqual(1, report["unmatched_orders"])
        self.assertEqual("198.00", report["gross_rub_in_export_window"])
        self.assertEqual({"duplicate_revenue_rows": 1, "nonpositive_rows": 1}, report["warnings"])
        self.assertEqual("99.00", report["placements"]["checks"]["matched_rub"])
        self.assertNotIn("uid", json.dumps(report))
        self.assertNotIn("inv", json.dumps(report))

    def test_resume_preview_and_other_screen_do_not_count_as_new_sales(self):
        events = plus_path(action="continue") + plus_path(screen="plus_preview") + plus_path(screen="purchase_screen")
        report = self.measure(events, [plus_sale()])
        self.assertEqual(0, report["viewers"])
        self.assertEqual(0, report["buyers"])
        self.assertEqual(1, report["placements"]["checks"]["pending_views"])
        self.assertIsNone(report["paid_share"])

    def test_example_checkout_belongs_to_one_parent_offer(self):
        events = plus_path()[:1] + plus_path(screen="plus_example", ts=6)
        report = self.measure(events, [plus_sale(ts=7)])
        self.assertEqual(1, report["buyers"])
        self.assertEqual(1, report["placements"]["checks"]["offers"])
        self.assertEqual(0, self.measure(events[1:], [plus_sale(ts=7)])["viewers"])

    def test_source_frequency_and_unique_viewers(self):
        events = plus_path() + plus_path(ts=9, action="continue") + plus_path(ts=12)[:1] + plus_path(source="orders", order="missing")
        report = self.measure(events, [plus_sale()])
        self.assertEqual(1, report["viewers"])
        self.assertEqual(2.0, report["placements"]["checks"]["offers_per_viewer"])
        self.assertEqual(1, report["placements"]["checks"]["buyers"])
        self.assertEqual(0, report["placements"]["orders"]["buyers"])

    def test_complete_ordered_window_is_required(self):
        with self.assertRaises(ValueError):
            summarize_plus([], [], 0, 100, WINDOW_SECONDS + 99)
        for events, revenue in [
            (plus_path(), [plus_sale(ts=4)]), (plus_path(), [plus_sale(ts=WINDOW_SECONDS + 5)]),
            (plus_path(), [plus_sale(product="plus_year")]), (plus_path()[1:], [plus_sale()]),
            (plus_path(ts=100), [plus_sale(ts=101)]), (plus_path(install=""), [plus_sale()]),
            (plus_path()[:2] + plus_path()[3:], [plus_sale()]), (plus_path()[:1] + plus_path()[2:], [plus_sale()]),
        ]:
            self.assertEqual(0, self.measure(events, revenue)["buyers"])
        self.assertEqual(1, self.measure(plus_path(), [plus_sale(ts=WINDOW_SECONDS + 4)])["buyers"])

    def test_browser_failure_is_not_an_open_and_duplicate_orders_must_agree(self):
        events = plus_path()
        events[-1]["event_name"] = "plus_checkout_error"
        row = self.measure(events, [plus_sale()])["placements"]["checks"]
        self.assertEqual((1, 0, 0), (row["errors"], row["opened"], row["buyers"]))
        with self.assertRaises(ValueError):
            self.measure(plus_path(), [plus_sale(), plus_sale(amount="1.00")])
        with self.assertRaises(ValueError):
            self.measure(plus_path() + plus_path(source="weekly", install="other"), [plus_sale()])


if __name__ == "__main__":
    unittest.main()
