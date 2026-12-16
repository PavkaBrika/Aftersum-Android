"""Count events in the Aftersum test project without printing raw AppMetrica data."""

import argparse
from datetime import datetime, timedelta
import http.client
import json
import os
import subprocess
import sys
import time
from urllib.parse import urlencode
from zoneinfo import ZoneInfo


APP_ID = "6394279"
APP_ZONE = ZoneInfo("Asia/Bangkok")
FORMAT = "%Y-%m-%d %H:%M:%S"


def read_token():
    token = os.environ.get("APPMETRICA_OAUTH_TOKEN", "").strip()
    if not token and sys.platform == "darwin":
        entry = subprocess.run(
            ["/usr/bin/security", "find-generic-password", "-a", APP_ID,
             "-s", "appmetrica-oauth-read", "-w"],
            capture_output=True, timeout=20,
        )
        if entry.returncode == 0:
            token = entry.stdout.decode().strip()
    if not token or not token.isascii() or not token.isprintable():
        raise RuntimeError("No readable OAuth token. Check appmetrica-oauth-read or APPMETRICA_OAUTH_TOKEN.")
    return token


def fetch_events(since, until, refresh):
    query = urlencode({
        "application_id": APP_ID, "date_since": since, "date_until": until,
        "date_dimension": "default", "fields": "event_name,event_json,installation_id",
    })
    headers = {"Authorization": "OAuth " + read_token()}
    if refresh:
        headers["Cache-Control"] = "no-cache"
    deadline = time.monotonic() + 120
    while True:
        # Send the token only to this host. Do not follow redirects.
        connection = http.client.HTTPSConnection("api.appmetrica.yandex.ru", timeout=20)
        try:
            connection.request("GET", "/logs/v1/export/events.json?" + query, headers=headers)
            response = connection.getresponse()
            if response.status == 200:
                if float(response.getheader("Shards-Unavailable", "0")) != 0:
                    raise RuntimeError("Incomplete Logs API export. Retry later with --refresh.")
                rows = json.load(response)["data"]
                if not isinstance(rows, list):
                    raise ValueError("Invalid export")
                return rows
            if response.status != 202:
                raise RuntimeError(f"Logs API returned HTTP {response.status}. Delivery unverified.")
            headers.pop("Cache-Control", None)
            pending = "Logs API still preparing export (HTTP 202)"
        except (TimeoutError, http.client.RemoteDisconnected):
            pending = "Logs API connection timed out or closed"
        finally:
            connection.close()
        if time.monotonic() >= deadline:
            raise RuntimeError(f"{pending}. Retry the same interval later.")
        time.sleep(5)


def count_events(rows, names, filters):
    counts = dict.fromkeys(names, 0)
    installations = set()
    for row in rows:
        name = row["event_name"]
        if name not in counts:
            continue
        params = json.loads(row["event_json"] or "{}") or {}
        if not isinstance(params, dict):
            raise ValueError("Invalid event parameters")
        if all(params.get(key) == value for key, value in filters.items()):
            counts[name] += 1
            installations.add(row["installation_id"])
    return {"counts": counts, "installations": len(installations)}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("events", nargs="+", help="Event names to count")
    parser.add_argument("--since", help="YYYY-MM-DD HH:MM:SS in Asia/Bangkok (default: last 15 minutes)")
    parser.add_argument("--until", help="YYYY-MM-DD HH:MM:SS in Asia/Bangkok (default: now)")
    parser.add_argument("--param", action="append", default=[], help="Require a string key=value on each event")
    parser.add_argument("--refresh", action="store_true", help="Rebuild a cached export after late delivery")
    args = parser.parse_args()
    try:
        now = datetime.now(APP_ZONE).replace(tzinfo=None, microsecond=0)
        until = datetime.strptime(args.until, FORMAT) if args.until else now
        since = datetime.strptime(args.since, FORMAT) if args.since else until - timedelta(minutes=15)
        filters = dict(item.split("=", 1) for item in args.param)
    except ValueError:
        parser.error("Use YYYY-MM-DD HH:MM:SS and --param key=value.")
    if not timedelta(0) < until - since <= timedelta(days=1):
        parser.error("Choose a test interval of at most 24 hours with since < until.")
    if len(filters) != len(args.param) or "" in filters:
        parser.error("Each parameter needs a unique, nonempty key.")
    start, end = since.strftime(FORMAT), until.strftime(FORMAT)
    print(f"AppMetrica {APP_ID} · {start} — {end} ({APP_ZONE})", file=sys.stderr, flush=True)
    try:
        rows = fetch_events(start, end, args.refresh)
        print(json.dumps(count_events(rows, args.events, filters)))
    except RuntimeError as error:
        sys.exit(str(error))
    except (OSError, http.client.HTTPException, subprocess.SubprocessError, ValueError, KeyError, TypeError) as error:
        sys.exit(f"Could not verify delivery ({type(error).__name__}).")


if __name__ == "__main__":
    main()
