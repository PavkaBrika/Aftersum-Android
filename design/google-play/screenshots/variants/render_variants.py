#!/usr/bin/env python3
"""Render three Russian Google Play galleries from the same five Android captures."""

import argparse
import base64
import html
from io import BytesIO
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile

from PIL import Image, ImageDraw, ImageFilter, ImageFont, ImageOps


SIZE = (1080, 1920)
ROOT = Path(__file__).resolve().parent
DEFAULT_SOURCE = ROOT.parent
SCENES = {
    "month": ("01-month", "Ноябрь, 14 800 ₽ расходов и разбивка по категориям"),
    "expense": ("02-expense", "Форма новой покупки на 850 ₽"),
    "goal": ("03-goal", "На поездку накоплено 32 000 из 80 000 ₽"),
    "debt": ("04-debt", "Анна вернула 2 400 ₽, осталось получить 10 000 ₽"),
    "year": ("05-year", "Итог за 2026 год, доходы и расходы"),
}
VARIANTS = {
    "month-first": (
        "Месячный обзор",
        (
            ("month", ("Куда уходят", "деньги")),
            ("expense", ("Записывайте", "покупки")),
            ("goal", ("Копите", "на поездку")),
            ("debt", ("Помните, кто", "вам должен")),
            ("year", ("Сравните доходы", "и расходы")),
        ),
    ),
    "debt-first": (
        "Личные долги",
        (
            ("debt", ("Кто и сколько вам должен",)),
            ("month", ("Расходы за месяц",)),
            ("expense", ("Запись покупки",)),
            ("goal", ("Прогресс накоплений",)),
            ("year", ("Итоги года",)),
        ),
    ),
    "purchase-first": (
        "Ежедневная запись",
        (
            ("expense", ("Запишите", "покупку")),
            ("month", ("Посмотрите, куда", "ушли деньги")),
            ("goal", ("Узнайте, сколько", "уже накопили")),
            ("debt", ("Отметьте возврат", "части долга")),
            ("year", ("Проверьте", "итоги года")),
        ),
    ),
}
CLOSEUP_BOTTOM = {"month": 1665, "expense": 1982, "goal": 1982, "debt": 1685, "year": 1538}
SECTION_COLOR = {
    "month": "#CBE4B7",
    "expense": "#F0CABC",
    "goal": "#D9EAB9",
    "debt": "#EACDA9",
    "year": "#C7E1D0",
}


def title(canvas, lines, font_path, *, size, position, max_width, color, centered=False):
    draw = ImageDraw.Draw(canvas)
    for points in range(size, 62, -1):
        font = ImageFont.truetype(font_path, points)
        axes = {b"Weight": 710, b"Width": 100}
        font.set_variation_by_axes(
            [axes.get(axis["name"], axis["default"]) for axis in font.get_variation_axes()]
        )
        if max(draw.textlength(line, font=font) for line in lines) <= max_width:
            break
    else:
        raise ValueError(f"Title does not fit: {lines}")
    x, y = position
    line_step = round(points * 1.04)
    for index, line in enumerate(lines):
        draw.text((x, y + index * line_step), line, font=font, fill=color,
                  anchor="mt" if centered else "lt")


def capture(canvas, source, size, *, x=None, y, bottom=2040, shade="#142B23", opacity=45):
    if source.size != (1080, 2040):
        raise ValueError("The layouts require a 1080 × 2040 source capture.")
    # Each treatment uses one continuous area of the actual Android screenshot.
    screen = ImageOps.contain(source.crop((0, 64, 1080, bottom)), size, Image.Resampling.LANCZOS)
    x = (SIZE[0] - screen.width) // 2 if x is None else x
    shadow = Image.new("L", SIZE)
    ImageDraw.Draw(shadow).rectangle(
        (x, y + 10, x + screen.width, y + screen.height + 10), fill=opacity
    )
    canvas.paste(shade, (0, 0, *SIZE), shadow.filter(ImageFilter.GaussianBlur(22)))
    ImageDraw.Draw(canvas).rectangle(
        (x - 2, y - 2, x + screen.width + 1, y + screen.height + 1), fill="#D7E0CF"
    )
    canvas.paste(screen, (x, y))


def month_first(source, scene, lines, font_path):
    canvas = Image.new("RGB", SIZE, "#143B30")
    highlight = Image.new("L", (108, 192))
    ImageDraw.Draw(highlight).ellipse((-39, 27, 150, 186), fill=42)
    canvas.paste("#86B49A", (0, 0, *SIZE),
                 highlight.filter(ImageFilter.GaussianBlur(23)).resize(SIZE, Image.Resampling.BICUBIC))
    draw = ImageDraw.Draw(canvas)
    draw.rounded_rectangle((510, 61, 570, 68), radius=4, fill=SECTION_COLOR[scene])
    title(canvas, lines, font_path, size=86, position=(540, 96), max_width=920,
          color="#F7F8EE", centered=True)
    capture(canvas, source, (920, 1550), y=315, shade="#071D17", opacity=90)
    return canvas


def debt_first(source, scene, lines, font_path):
    canvas = Image.new("RGB", SIZE, "#F8EFE0")
    draw = ImageDraw.Draw(canvas)
    draw.rectangle((0, 0, 1079, 1570), fill="#ECDDC9")
    draw.rectangle((0, 0, 1079, 6), fill="#644D3B")
    draw.line((54, 1598, 1026, 1598), fill="#AD9580", width=2)
    bottom = CLOSEUP_BOTTOM[scene]
    height = min(1490, round((bottom - 64) * 1000 / 1080))
    y = 67 + (1490 - height) // 2
    capture(canvas, source, (1000, 1490), y=y, bottom=bottom, shade="#3A2B21", opacity=55)
    title(canvas, lines, font_path, size=79, position=(540, 1692), max_width=975,
          color="#392A21", centered=True)
    return canvas


def purchase_first(source, scene, lines, font_path):
    canvas = Image.new("RGB", SIZE, "#EFF3EA")
    draw = ImageDraw.Draw(canvas)
    draw.rectangle((889, 0, 1079, 1919), fill=SECTION_COLOR[scene])
    draw.rectangle((0, 0, 14, 1919), fill="#214E3D")
    draw.rounded_rectangle((68, 69, 127, 77), radius=4, fill="#214E3D")
    for line_y in (342, 534, 726, 918, 1110, 1302, 1494, 1686, 1878):
        draw.line((986, line_y, 1032, line_y), fill="#788F7D", width=2)
    title(canvas, lines, font_path, size=84, position=(68, 103), max_width=800, color="#17362B")
    capture(canvas, source, (886, 1552), x=68, y=314, shade="#2F4F3C", opacity=62)
    return canvas


LAYOUT = {"month-first": month_first, "debt-first": debt_first, "purchase-first": purchase_first}


def render(source_root, destination):
    font_path = source_root / "fonts/Roboto-Variable.ttf"
    originals = {}
    for scene, (filename, _) in SCENES.items():
        with Image.open(source_root / "raw/ru-RU" / f"{filename}.png") as image:
            originals[scene] = image.convert("RGB")

    preview_slots = {}
    files = []
    for key, (_, storyboard) in VARIANTS.items():
        directory = destination / key
        directory.mkdir(parents=True, exist_ok=True)
        for index, (scene, lines) in enumerate(storyboard, 1):
            frame = LAYOUT[key](originals[scene], scene, lines, font_path)
            path = directory / f"{index:02}-{scene}.png"
            frame.save(path, optimize=True)
            with Image.open(path) as image:
                if image.size != SIZE or image.mode != "RGB" or "transparency" in image.info:
                    raise ValueError(f"Invalid Google Play PNG: {path.name}")
                image.verify()
            if path.stat().st_size > 8_000_000:
                raise ValueError(f"Image exceeds 8 MB: {path.name}")
            files.append(path)
            preview = frame.resize((270, 480), Image.Resampling.LANCZOS)
            buffer = BytesIO()
            preview.save(buffer, "JPEG", quality=84, optimize=True)
            image_uri = "data:image/jpeg;base64," + base64.b64encode(buffer.getvalue()).decode()
            alt = html.escape(SCENES[scene][1], quote=True)
            preview_slots[f"@@{key}-{index}@@"] = (
                f'<img src="{image_uri}" width="270" height="480" alt="{alt}">'
            )

    with ZipFile(destination / "simpledebt-play-ru.zip", "w", ZIP_DEFLATED) as archive:
        for path in files:
            archive.write(path, path.relative_to(destination))

    fragment = (ROOT / "preview-template.html").read_text()
    for placeholder, markup in preview_slots.items():
        fragment = fragment.replace(placeholder, markup)
    if "@@" in fragment or len(fragment.encode()) > 1_000_000:
        raise ValueError("Invalid inline preview.")
    (destination / "simpledebt-play-variants.html").write_text(fragment)
    print(f"Validated {len(files)} PNGs from {len(originals)} genuine Android captures.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--source", type=Path, default=DEFAULT_SOURCE)
    parser.add_argument("--output", type=Path, default=ROOT)
    args = parser.parse_args()
    render(args.source, args.output)
