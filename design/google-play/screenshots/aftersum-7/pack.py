#!/usr/bin/env python3
"""Проверить галереи Aftersum и собрать отдельный ZIP для каждого устройства и рынка."""
import argparse
import hashlib
import json
import struct
import zlib
from pathlib import Path
from zipfile import ZipFile, ZipInfo


ROOT = Path(__file__).resolve().parent
OUTPUT = ROOT.parents[3] / "build" / "aftersum-7"
PROFILES = {"phone": (1080, 1920), "tablet-7": (1224, 2176), "tablet-10": (1440, 2560)}
FRAMES = ("01-month.png", "02-chart.png", "03-debts.png", "04-goal.png", "05-dates.png", "06-year.png")


def png_digest(file, width, height):
    """Check the non-interlaced RGB export and ignore metadata and compression in comparisons."""
    data = file.read_bytes()
    header = b"\x89PNG\r\n\x1a\n" + struct.pack(">I4sII5B", 13, b"IHDR", width, height, 8, 2, 0, 0, 0)
    if not data.startswith(header) or len(data) > 8_000_000:
        raise ValueError(f"{file}: expected {width}×{height} RGB8 PNG, max 8 MB")

    payload = bytearray()
    offset = 8
    while offset + 12 <= len(data):
        size, kind = struct.unpack_from(">I4s", data, offset)
        end = offset + 8 + size
        if end + 4 > len(data) or zlib.crc32(data[offset + 4:end]) != struct.unpack_from(">I", data, end)[0]:
            raise ValueError(f"{file}: invalid PNG chunk {kind!r}")
        if kind == b"tRNS":
            raise ValueError(f"{file}: unexpected transparency")
        if kind == b"IDAT":
            payload.extend(data[offset + 8:end])
        offset = end + 4
        if kind == b"IEND" and not size and offset == len(data):
            break
    else:
        raise ValueError(f"{file}: missing PNG end marker")

    try:
        rows = zlib.decompress(payload)
    except zlib.error as exc:
        raise ValueError(f"{file}: {exc}") from exc
    stride = 1 + width * 3
    if len(rows) != stride * height or max(rows[::stride]) > 4:
        raise ValueError(f"{file}: invalid scanlines")
    return hashlib.sha256(rows).digest()


def check_series(folder, dimensions, seen):
    files = sorted(p.name for p in folder.glob("*.png"))
    if files != list(FRAMES):
        raise ValueError(f"{folder}: unexpected or missing frames {sorted(set(files) ^ set(FRAMES))}")
    preview = folder / "gallery.jpg"
    if not preview.read_bytes().startswith(b"\xff\xd8\xff"):
        raise ValueError(f"{preview}: expected JPEG")
    for name in FRAMES:
        file = folder / name
        digest = png_digest(file, *dimensions)
        if digest in seen:
            raise ValueError(f"{file}: duplicate of {seen[digest]}")
        seen[digest] = file


def main():
    markets = json.loads((ROOT / "markets.json").read_text(encoding="utf-8"))
    if not isinstance(markets, dict) or not markets:
        raise ValueError("markets.json: expected a non-empty object")
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("market", nargs="?", choices=markets, help="По умолчанию все рынки")
    parser.add_argument("--check", action="store_true", help="Только проверка без записи ZIP")
    parser.add_argument("--out", type=Path, default=OUTPUT, help="Каталог архивов")
    args = parser.parse_args()

    seen, archives = {}, {}
    for market in [args.market] if args.market else markets:
        for profile, dimensions in PROFILES.items():
            folder = ROOT / market if profile == "phone" else ROOT / profile / market
            check_series(folder, dimensions, seen)
            archives[f"aftersum-{profile}-{market}.zip"] = folder
    print(f"Проверено серий — {len(archives)}, кадров — {len(seen)}")
    if args.check:
        return
    args.out.mkdir(parents=True, exist_ok=True)
    for filename, folder in archives.items():
        with ZipFile(args.out / filename, "w") as archive:
            for name in FRAMES:
                archive.writestr(ZipInfo(name), (folder / name).read_bytes())
    print(f"Собрано {len(archives)} ZIP в {args.out}")


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError) as error:
        raise SystemExit(str(error))
