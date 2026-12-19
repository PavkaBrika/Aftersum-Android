"""Compare named invariant columns in two offline SQLite test snapshots."""
import argparse
from collections import Counter
from contextlib import closing
from pathlib import Path
import re
import sqlite3
import sys


def snapshot(path, selections):
    if not path.is_file() or any(Path(str(path) + ext).exists() for ext in ("-wal", "-journal")):
        raise ValueError("Use a standalone database snapshot without a WAL or journal")
    with closing(sqlite3.connect(path.as_uri() + "?mode=ro&immutable=1", uri=True)) as db:
        db.execute("PRAGMA trusted_schema=OFF")
        if db.execute("PRAGMA integrity_check").fetchone() != ("ok",):
            raise ValueError("Integrity check failed")
        if db.execute("PRAGMA foreign_key_check").fetchone():
            raise ValueError("Broken foreign keys")
        result = {}
        for table, columns in selections.items():
            if not db.execute("SELECT 1 FROM sqlite_master WHERE type='table' AND name=?",
                              (table,)).fetchone():
                raise ValueError(f"Missing table: {table}")
            # All identifiers are restricted to simple names by main().
            existing = {row[1] for row in db.execute(f'PRAGMA table_info("{table}")')}
            if not set(columns) <= existing:
                raise ValueError(f"Missing column in {table}")
            fields = ", ".join(f'"{name}"' for name in columns)
            rows = db.execute(f'SELECT {fields} FROM "{table}"')
            result[table] = Counter(tuple((type(v), v) for v in row) for row in rows)
        return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("before", type=Path)
    parser.add_argument("after", type=Path)
    parser.add_argument("columns", nargs="+", metavar="Table:key,column,...")
    args = parser.parse_args()
    selections = {}
    for item in args.columns:
        table, _, names = item.partition(":")
        columns = names.split(",")
        if (table in selections or len(set(columns)) != len(columns)
                or not all(re.fullmatch("[a-zA-Z_][a-zA-Z_0-9]*", n) for n in [table, *columns])):
            parser.error("Specify each table once with unique simple column names")
        selections[table] = columns
    try:
        if args.before.samefile(args.after):
            parser.error("Supply two independent snapshots")
        before = snapshot(args.before.resolve(), selections)
        after = snapshot(args.after.resolve(), selections)
    except ValueError as error:
        parser.error(str(error))
    except (OSError, sqlite3.Error):
        parser.error("Unable to read both snapshots as SQLite databases")
    for table in selections:
        a, b = before[table], after[table]
        print(f"{table}: before={sum(a.values())} after={sum(b.values())} "
              f"only_before={sum((a-b).values())} only_after={sum((b-a).values())}")
    return int(before != after)


if __name__ == "__main__":
    sys.exit(main())
