#!/usr/bin/env python3
"""Compare completed install cohorts using AppMetrica Logs API CSV exports."""
import argparse
from collections import Counter, defaultdict
import csv
from datetime import date, datetime, time, timezone
from decimal import Decimal
import json
from urllib.parse import parse_qs, unquote

CAMPAIGN_ID = "717131701"
SEGMENTS = ("organic", f"yandex_direct_{CAMPAIGN_ID}")
GOOGLE_PLAY_TRACKER = "1038929808093879441"
WINDOW_SECONDS = 7 * 24 * 60 * 60


def acquisition_source(row):
    if row["publisher_id"] == "0":
        return SEGMENTS[0]
    if row["publisher_name"] != "Yandex.Direct" or row["tracking_id"] != GOOGLE_PLAY_TRACKER:
        return None
    raw = row["click_url_parameters"].strip().lstrip("?")
    params = parse_qs(raw if "=" in raw else unquote(raw))
    if params.get("campaign_id") == [CAMPAIGN_ID]:
        return SEGMENTS[1]
    return None


def ratio(numerator, denominator):
    return round(numerator / denominator, 4) if denominator else None


def summarize(installs, events, revenue, cohort_start, cohort_end, cutoff, spend=None):
    if not cohort_start < cohort_end <= cutoff - WINDOW_SECONDS:
        raise ValueError("The entire cohort must have completed its first 7 days before the export cutoff")
    cohort = {}
    for row in installs:
        source = acquisition_source(row)
        install_id = row["installation_id"]
        ts = int(row["install_timestamp"])
        if source and install_id and row["is_reattribution"].lower() == "false" and cohort_start <= ts < cohort_end:
            old = cohort.setdefault(install_id, (source, ts))
            if old != (source, ts):
                raise ValueError("Conflicting attribution for one installation; check the install export")

    def in_window(install_id, ts):
        return install_id in cohort and 0 <= ts - cohort[install_id][1] < WINDOW_SECONDS

    timeline = defaultdict(list)
    initial_handoffs = defaultdict(set)
    for row in events:
        name = row["event_name"]
        if name not in ("paywall_shown", "purchase_screen_shown", "purchase_clicked", "checkout_opened"):
            continue
        install_id, ts = row["installation_id"], int(row["event_timestamp"])
        params = json.loads(row["event_json"] or "{}")
        if in_window(install_id, ts):
            timeline[install_id].append((ts, name, params))
        if name == "checkout_opened" and params.get("action") == "new" and params.get("order_id") and install_id:
            initial_handoffs[str(params["order_id"])].add(install_id)

    purchases = defaultdict(dict)
    seen = set()
    duplicates = no_install_id = 0
    for row in sorted(revenue, key=lambda row: int(row["event_timestamp"])):
        if row["revenue_product_id"] != "remove_ads" or Decimal(row["revenue_price"]) <= 0:
            continue
        order = row["revenue_order_id"]
        if not order:
            raise ValueError("Revenue export must contain the order ID")
        if order in seen:
            duplicates += 1
            continue
        seen.add(order)
        sources = initial_handoffs[order]
        install_id = next(iter(sources)) if len(sources) == 1 else row["installation_id"]
        if not install_id:
            no_install_id += 1
        ts = int(row["event_timestamp"])
        if in_window(install_id, ts):
            purchases[install_id][order] = (ts, row["revenue_currency"], Decimal(row["revenue_price"]) * int(row["revenue_quantity"]))

    totals = {source: Counter() for source in SEGMENTS}
    currencies = {source: defaultdict(Decimal) for source in SEGMENTS}
    steps = {source: {"A": Counter(), "B": Counter()} for source in SEGMENTS}
    # Logs API timestamps have second precision. Allow causal steps in the same second.
    order_of_step = {"paywall_shown": 0, "purchase_screen_shown": 0, "purchase_clicked": 1, "checkout_opened": 2}
    for install_id, (source, _) in cohort.items():
        flags = {"A": [False] * 4, "B": [False] * 4}
        paywall_placements = set()
        eligible_clicks = set()
        had_click = had_handoff = False
        paid = purchases[install_id]
        for ts, name, params in sorted(timeline[install_id], key=lambda row: (row[0], order_of_step[row[1]])):
            placement = params.get("placement")
            screen = params.get("screen")
            funnel = {"paywall": "A", "purchase_screen": "B"}.get(screen)
            if name == "paywall_shown":
                paywall_placements.add(placement)
                flags["A"][0] = True
            elif name == "purchase_screen_shown" and params.get("reason") == "settings" and params.get("state") == "available":
                flags["B"][0] = True
            elif name == "purchase_clicked":
                had_click = True
                eligible = (funnel == "A" and placement in paywall_placements) or (funnel == "B" and flags["B"][0])
                if eligible and params.get("action") == "new":
                    flags[funnel][1] = True
                    eligible_clicks.add((funnel, placement))
            elif name == "checkout_opened":
                had_handoff = True
                if (funnel, placement) in eligible_clicks:
                    flags[funnel][2] = True
                    payment = paid.get(str(params.get("order_id")))
                    flags[funnel][3] |= payment is not None and ts <= payment[0]
        totals[source].update({
            "installs": 1, "paywall_users": int(flags["A"][0]), "purchase_click_users": int(had_click),
            "checkout_users": int(had_handoff), "paying_users": int(bool(paid)),
        })
        for _, currency, amount in paid.values():
            currencies[source][currency] += amount
        for funnel, values in flags.items():
            for index, value in enumerate(values):
                steps[source][funnel][index] += int(value)

    result = {"revenue_rows_without_install_id": no_install_id, "duplicate_revenue_rows": duplicates, "segments": {}}
    for source in SEGMENTS:
        counts = totals[source]
        row = {key: counts[key] for key in ("installs", "paywall_users", "purchase_click_users", "checkout_users", "paying_users")}
        row["paying_share_of_installs"] = ratio(counts["paying_users"], counts["installs"])
        row["gross_revenue"] = {currency: str(total) for currency, total in currencies[source].items()}
        row["funnels"] = {}
        for funnel, counts_by_step in steps[source].items():
            names = ("paywall_shown" if funnel == "A" else "eligible_purchase_screen_shown", "buy_clicked", "checkout_opened", "paid")
            row["funnels"][funnel] = {
                name: {"users": counts_by_step[i], "share_of_previous": ratio(counts_by_step[i], counts_by_step[i - 1]) if i else None}
                for i, name in enumerate(names)
            }
        if source == SEGMENTS[1] and spend is not None:
            row["campaign_spend"] = str(spend)
            row["cost_per_buyer"] = str(round(spend / counts["paying_users"], 2)) if counts["paying_users"] else None
        result["segments"][source] = row
    return result


def epoch(day):
    return int(datetime.combine(date.fromisoformat(day), time(), timezone.utc).timestamp())


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("installs")
    parser.add_argument("events")
    parser.add_argument("revenue")
    parser.add_argument("--cohort-start", required=True, type=epoch, help="First cohort day (YYYY-MM-DD UTC)")
    parser.add_argument("--cohort-end", required=True, type=epoch, help="First day outside cohort (YYYY-MM-DD UTC)")
    parser.add_argument("--cutoff", required=True, type=epoch, help="First day outside complete export (YYYY-MM-DD UTC)")
    parser.add_argument("--direct-spend", type=Decimal, help="Spend for the Direct campaign in the matching acquisition period")
    args = parser.parse_args()
    if args.direct_spend is not None and (not args.direct_spend.is_finite() or args.direct_spend < 0):
        parser.error("--direct-spend must be a finite, non-negative amount")
    with open(args.installs, encoding="utf-8-sig", newline="") as installs, \
            open(args.events, encoding="utf-8-sig", newline="") as events, \
            open(args.revenue, encoding="utf-8-sig", newline="") as revenue:
        rows = map(csv.DictReader, (installs, events, revenue))
        try:
            result = summarize(*rows, args.cohort_start, args.cohort_end, args.cutoff, args.direct_spend)
        except (ValueError, KeyError) as error:
            parser.error(str(error))
    print(json.dumps(result, indent=2, ensure_ascii=False))


if __name__ == "__main__":
    main()
