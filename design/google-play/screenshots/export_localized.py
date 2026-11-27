"""Package the localized phone and tablet captures for SimpleDebt 4.6.6."""
from argparse import ArgumentParser
from pathlib import Path
from shutil import copyfile
import sys
from tempfile import TemporaryDirectory
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

from PIL import Image

ROOT = Path(__file__).resolve().parent
sys.path.insert(0, str(ROOT / "variants" / "art-direction-06"))
sys.path.insert(0, str(ROOT / "variants" / "develop-e2a9a3e1"))
from export_galleries import ENGLISH, RUSSIAN, reserve_camera_space
from render_revision import export_titled, pixel, posters, previous
from hardware import _status_band
from render_tablet import tablet_posters

PHONE_HEADLINES = {
    "de-DE": (
        ("Wo ist mein", "Geld geblieben?"),
        ("Käufe", "erfassen"),
        ("Für eine Reise", "sparen"),
        ("Was schuldet", "man mir noch?"),
        ("Ihr Jahr", "in Zahlen"),
    ),
    "fr-FR": (
        ("Où va", "mon argent ?"),
        ("Notez", "vos achats"),
        ("Épargnez pour", "votre voyage"),
        ("Combien me", "doit-on encore ?"),
        ("Votre année", "en chiffres"),
    ),
}
LOCALES = ("ru-RU", "en-US", "de-DE", "fr-FR")
TABLET_HEADLINES = {"ru-RU": tuple(RUSSIAN.values()), "en-US": tuple(ENGLISH.values()), **PHONE_HEADLINES}
TABLETS = {"tablet-7": (1224, 2176), "tablet-10": (1440, 2560)}
TABLET_STATUS_HEIGHTS = {"tablet-7": 48, "tablet-10": 42}
PHONE_TALL_INSETS = {("de-DE", "04-debt"), ("de-DE", "05-year"), ("fr-FR", "05-year")}


def prepare_tablet(source, target, profile):
    """Replace the system status area and save the native tablet UI as RGB."""
    with Image.open(source) as raw:
        screenshot = raw.convert("RGB")
    if screenshot.size != TABLETS[profile]:
        raise ValueError(f"Unexpected tablet resolution in {source}")
    height = TABLET_STATUS_HEIGHTS[profile]
    status_reference = screenshot.crop((0, 0, screenshot.width, height))
    status_reference = status_reference.resize((1080, height), pixel.RESAMPLE)
    bar = _status_band(status_reference, height).resize((screenshot.width, height), pixel.RESAMPLE)
    screenshot.paste(bar, (0, 0))
    screenshot.save(target, optimize=True)


def package_tablet(profile, locale, size):
    directory = ROOT / "approved" / profile / locale
    expenses = (9250, 3700, 1850) if locale == "ru-RU" else (300, 140, 60)
    year_totals = (191000, 43750) if locale == "ru-RU" else (7150, 1432)
    scenes = tablet_posters(directory / "raw", profile, TABLET_HEADLINES[locale], expenses, year_totals)
    with ZipFile(directory / f"simpledebt-{profile}-{locale}.zip", "w") as archive:
        for name, scene in zip(pixel.NAMES, scenes, strict=True):
            path = directory / (name + ".png")
            scene.resize(size, pixel.RESAMPLE).save(path, optimize=True)
            data = path.read_bytes()
            if scene.mode != "RGB" or len(data) > 8_000_000:
                raise ValueError(f"Invalid tablet screenshot {path}")
            archive.writestr(ZipInfo(path.name), data, compress_type=ZIP_DEFLATED)
    previous.review_sheet(scenes).save(directory / "gallery.jpg", quality=95, subsampling=0)


def package_phone(locale, headlines):
    directory = ROOT / "approved" / locale
    with TemporaryDirectory() as workspace:
        prepared = Path(workspace)
        for name in pixel.NAMES:
            filename = name + ".png"
            # The year uses 360 dpi so the four income rows are readable at once.
            inset = 126 if (locale, name) in PHONE_TALL_INSETS else 63
            reserve_camera_space(directory / "raw" / filename, prepared / filename, inset)
        scenes = posters(
            prepared, expenses=(300, 140, 60), year_totals=(7150, 1432),
            goal_box=(44, 345, 1037, 873), goal_width=734,
            repayment_box=(87, 1768, 1033, 1919),
            year_detail=((38, 1200, 1042, 1766), 820, 130, 58, 64),
        )
    export_titled(scenes, dict(zip(pixel.NAMES, headlines, strict=True)), directory, f"simpledebt-{locale}.zip")


if __name__ == "__main__":
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("--captures", type=Path, help="Native captures grouped by device and locale.")
    captures = parser.parse_args().captures
    for locale, headlines in PHONE_HEADLINES.items():
        if captures:
            raw = ROOT / "approved" / locale / "raw"
            raw.mkdir(parents=True, exist_ok=True)
            for name in pixel.NAMES:
                filename = name + ".png"
                copyfile(captures / "phone" / locale / filename, raw / filename)
        package_phone(locale, headlines)
    for profile, size in TABLETS.items():
        for locale in LOCALES:
            if captures:
                directory = ROOT / "approved" / profile / locale / "raw"
                directory.mkdir(parents=True, exist_ok=True)
                for name in pixel.NAMES:
                    filename = name + ".png"
                    prepare_tablet(captures / profile / locale / filename, directory / filename, profile)
            package_tablet(profile, locale, size)
