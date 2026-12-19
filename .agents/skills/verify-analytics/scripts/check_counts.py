"""Compare a complete aggregate of test events from stdin, never raw event data."""
import argparse
import json
import re
import sys


def unique(pairs):
    result = dict(pairs)
    if len(result) != len(pairs):
        raise ValueError("Duplicate key")
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("expected", nargs="+", metavar="event=count")
    parser.add_argument("--installations", type=int)
    args = parser.parse_args()
    expected = {}
    for item in args.expected:
        name, _, count = item.partition("=")
        if not name or name in expected or not re.fullmatch("[0-9]+", count):
            parser.error("Use unique event=count pairs with non-negative counts")
        expected[name] = int(count)
    if args.installations is not None and args.installations < 0:
        parser.error("Expected non-negative installation count")
    try:
        data = json.load(sys.stdin, object_pairs_hook=unique)
        counts = data["counts"]
        installs = data["installations"]
        if not isinstance(counts, dict) or counts.keys() != expected.keys():
            raise ValueError
        if any(type(x) is not int or x < 0 for x in [installs, *counts.values()]):
            raise ValueError
        if installs > sum(counts.values()) or bool(installs) != any(counts.values()):
            raise ValueError
    except (ValueError, KeyError, TypeError):
        parser.error("Unverified: expected complete counts and installations for the requested events")
    for name, count in expected.items():
        print(f"{name}: expected={count} observed={counts[name]}")
    print(f"installations: expected={args.installations} observed={installs}")
    return int(expected != counts or args.installations not in (None, installs))


if __name__ == "__main__":
    sys.exit(main())
