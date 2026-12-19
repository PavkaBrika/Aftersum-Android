#!/usr/bin/env python3
"""Measure Plus offers and subsequent paid orders without exposing installation or order IDs."""
import argparse
from collections import Counter, defaultdict
import csv
from decimal import Decimal
import json

from paywall_report import WINDOW_SECONDS, epoch, ratio

STEPS = ("plus_offer_shown", "action_pressed", "plus_checkout_requested",
         "plus_checkout_opened", "plus_checkout_error")
SOURCES = ("settings", "checks", "comparison", "weekly", "purchase", "limits", "orders", "split", "overview")
PRODUCTS = {"plus_month", "plus_year"}


def summarize(events, revenue, start, end, cutoff):
    """First new offer per placement in [start, end). Follow that installation for seven full days."""
    if not start < end <= cutoff - WINDOW_SECONDS:
        raise ValueError("Provide seven complete days after the last offer day")
    by_install = defaultdict(list)
    totals = Counter()
    for row in events:
        event = row["event_name"]
        if event not in STEPS:
            continue
        ts = int(row["event_timestamp"])
        if not start <= ts < end + WINDOW_SECONDS:
            continue
        params = json.loads(row["event_json"] or "{}")
        screen = params.get("screen")
        if screen not in ("plus", "plus_example") or params.get("placement") not in SOURCES:
            continue
        # Only the parent paywall owns offer visibility. Its example can initiate checkout.
        if screen == "plus_example" and event == "plus_offer_shown":
            continue
        if not row["installation_id"]:
            totals["events_without_installation"] += 1
            continue
        by_install[row["installation_id"]].append((ts, STEPS.index(event), params))

    orders = {}
    gross = Decimal(0)
    for row in revenue:
        product, ts = row["revenue_product_id"], int(row["event_timestamp"])
        if product not in PRODUCTS or not start <= ts < end + WINDOW_SECONDS:
            continue
        order = row["revenue_order_id"]
        amount = Decimal(row["revenue_price"]) * int(row["revenue_quantity"])
        if not amount.is_finite() or not order or row["revenue_currency"] != "RUB":
            raise ValueError("Expected finite Plus revenue in RUB with an order ID")
        if amount <= 0:
            totals["nonpositive_rows"] += 1
            continue
        if order in orders:
            if orders[order] != (product, ts, amount):
                raise ValueError("Conflicting records for a Plus order. Reconcile with the merchant first.")
            totals["duplicate_revenue_rows"] += 1
            continue
        orders[order] = (product, ts, amount)
        gross += amount

    cohort = defaultdict(Counter)
    matches = {}
    buyers = set()
    eligible = set()
    for install, rows in by_install.items():
        first = {}
        actions = {}
        requests = {}
        seen = defaultdict(set)
        for ts, step, params in sorted(rows, key=lambda item: item[:2]):
            source, event = params["placement"], STEPS[step]
            action = params.get("action")
            if event == "plus_offer_shown" and ts < end:
                if action == "continue":
                    cohort[source]["pending_views"] += 1
                elif action == "buy":
                    cohort[source]["offers"] += 1
                    first.setdefault(source, ts)
                    seen[source].add("viewers")
                    eligible.add(install)
            if source not in first or ts >= first[source] + WINDOW_SECONDS:
                continue
            if event == "action_pressed" and action in ("buy", "continue"):
                actions[source] = action
            elif event == "plus_checkout_requested" and actions.pop(source, None) == "buy":
                seen[source].add("requested")
                requests[source] = params["plan"], params["renewal"]
            elif event in ("plus_checkout_opened", "plus_checkout_error"):
                request = requests.pop(source, None)
                if request is None or request != (params["plan"], params["renewal"]):
                    continue
                if event == "plus_checkout_error":
                    seen[source].add("errors")
                    continue
                seen[source].add("opened")
                order = str(params.get("order_id") or "")
                if order not in orders:
                    continue
                product, paid, amount = orders[order]
                if not ts <= paid < first[source] + WINDOW_SECONDS or product != "plus_" + request[0]:
                    continue
                if order in matches:
                    if matches[order] != (install, source):
                        raise ValueError("A paid order belongs to multiple checkouts. Reconcile first.")
                    continue
                matches[order] = (install, source)
                buyers.add(install)
                seen[source].add("buyers")
                cohort[source][product] += 1
                cohort[source]["matched_rub"] += amount
        for source, steps in seen.items():
            cohort[source].update(steps)

    placements = {}
    for source, counts in sorted(cohort.items()):
        row = {key: counts[key] for key in ("offers", "pending_views", "viewers", "requested", "opened",
                                           "buyers", "errors", "plus_month", "plus_year")}
        row["matched_rub"] = str(counts["matched_rub"])
        row["offers_per_viewer"] = ratio(row["offers"], row["viewers"])
        row["paid_share"] = ratio(row["buyers"], row["viewers"])
        placements[source] = row
    return {
        "viewers": len(eligible), "buyers": len(buyers), "paid_share": ratio(len(buyers), len(eligible)),
        "placements": placements, "plus_orders_in_export_window": len(orders),
        "gross_rub_in_export_window": str(gross), "unmatched_orders": len(orders) - len(matches),
        "warnings": dict(totals),
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("events")
    parser.add_argument("revenue")
    parser.add_argument("--start", type=epoch, required=True, help="First offer day (YYYY-MM-DD UTC)")
    parser.add_argument("--end", type=epoch, required=True, help="First day outside the offer interval (UTC)")
    parser.add_argument("--cutoff", type=epoch, required=True, help="First day outside the complete export (UTC)")
    args = parser.parse_args()
    with open(args.events, encoding="utf-8-sig", newline="") as events, \
            open(args.revenue, encoding="utf-8-sig", newline="") as revenue:
        result = summarize(csv.DictReader(events), csv.DictReader(revenue), args.start, args.end, args.cutoff)
    print(json.dumps(result, indent=2, ensure_ascii=False))


if __name__ == "__main__":
    main()
