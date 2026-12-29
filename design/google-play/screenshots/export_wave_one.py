"""Prepare Wave 1 phone galleries from real 1080x2400 captures. Never write to approved/."""
import argparse
from functools import lru_cache
from pathlib import Path
from tempfile import TemporaryDirectory

from PIL import ImageFont, features

from export_localized import export_titled, pixel, posters, reserve_camera_space

ROOT = Path(__file__).resolve().parents[3]
WAVE = ROOT / "docs/localization/wave-1"


def split_caption(caption):
    words = caption.split()
    def width(line):
        return pixel.face(132).getlength(line)

    lines = [(" ".join(words[:i]), " ".join(words[i:])) for i in range(1, len(words))]
    if not lines:
        raise ValueError(f"Expected a two-line title: {caption}")
    result = min(lines, key=lambda pair: max(map(width, pair)))
    size = 132
    while max(pixel.face(size).getlength(line) for line in result) > 911:
        size -= 1
    if size < 72:
        raise ValueError(f"Shorten the caption: {caption}")
    return result


def compose_posters(raw):
    """Use the project backgrounds with intact Compose screens, without synthetic system bars."""
    from motifs import backdrop, year_columns
    from PIL import Image
    pair = pixel.chart_arc(pixel.field(2160, "#0E302A", "#255841", "#0A3129", "#55965C", (.5, .53)),
                           (60, 28, 12))
    year = pixel.field(1080, "#10302D", "#245346", "#12362F", "#589578", (.76, .45))
    year_columns(year, 250, 100)
    scenes = [
        pair.crop((0, 0, 1080, 1920)), pair.crop((1080, 0, 2160, 1920)),
        backdrop("03-goal", pixel.field(1080, "#163D31", "#315F46", "#14392F", "#78A563", (.78, .48))),
        backdrop("04-debt", pixel.field(1080, "#412C2A", "#71453D", "#422D2C", "#B76955", (.26, .61))),
        year,
    ]
    for name, scene in zip(pixel.NAMES, scenes, strict=True):
        with Image.open(raw / (name + ".png")) as capture:
            screen = capture.convert("RGB")
        screen.thumbnail((900, 1440), pixel.RESAMPLE)
        mask = pixel.mask(screen.size, 44)
        pos = (540 - screen.width // 2, 416)
        pixel.paste_shadow(scene, mask, pos, blur=30, offset=(4, 20), opacity=.45)
        scene.paste(screen, pos, mask)
    return scenes


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("locale", choices=sorted(p.parent.name for p in WAVE.glob("*/captions.txt")))
    parser.add_argument("--devanagari", type=Path, help="Noto Sans Devanagari Bold TTF")
    parser.add_argument("--compose", action="store_true", help="Use raw Compose captures without system bars")
    parser.add_argument("--titles-only", action="store_true")
    parser.add_argument("--tall", nargs="*", choices=pixel.NAMES, default=[], help="Screens with a 126px inset")
    args = parser.parse_args()
    folder = ROOT / "build/wave-1" / args.locale
    if args.locale == "hi-IN":
        if not args.devanagari or not features.check("raqm"):
            parser.error("Hindi requires --devanagari and Pillow with libraqm")
        pixel.face = lru_cache(maxsize=80)(lambda size: ImageFont.truetype(str(args.devanagari), size))
    titles = (WAVE / args.locale / "captions.txt").read_text(encoding="utf-8").splitlines()
    headlines = dict(zip(pixel.NAMES, map(split_caption, titles), strict=True))
    for name, lines in headlines.items():
        print(name, *lines, sep=" | ")
    if args.titles_only:
        return
    if args.compose:
        scenes = compose_posters(folder / "raw")
        export_titled(scenes, headlines, folder / "screenshots", f"aftersum-{args.locale}.zip")
        return
    with TemporaryDirectory() as workspace:
        prepared = Path(workspace)
        for name in pixel.NAMES:
            file = name + ".png"
            reserve_camera_space(folder / "raw" / file, prepared / file, 126 if name in args.tall else 63)
        # The background motifs use the ratios in the capture guide.
        scenes = posters(
            prepared, expenses=(60, 28, 12), year_totals=(250, 100),
            goal_box=(44, 345, 1037, 873), goal_width=734,
            repayment_box=(87, 1768, 1033, 1919),
            year_detail=((38, 1200, 1042, 1766), 820, 130, 58, 64),
        )
    export_titled(scenes, headlines, folder / "screenshots", f"aftersum-{args.locale}.zip")


if __name__ == "__main__":
    main()
