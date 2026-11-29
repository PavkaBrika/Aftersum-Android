"""Render the expanded finance and savings-goal examples for SimpleDebt 4.6.6."""
from pathlib import Path
import sys
from tempfile import TemporaryDirectory

from PIL import Image

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "develop-e2a9a3e1"))
from export_galleries import ENGLISH, RUSSIAN, reserve_camera_space
from render_revision import export_titled, pixel, posters


def prepare_capture(source, target, inset):
    if source.stem in {"02-expense", "04-debt"}:
        reserve_camera_space(source, target)
        return
    # Replace the emulator's measured status and camera area with the gallery status bar.
    with Image.open(source) as raw:
        screen = raw.convert("RGB")
    if screen.size != (1080, 2400):
        raise ValueError(f"Unexpected capture size in {source}")
    screen.paste(screen.getpixel((screen.width // 4, inset + 1)), (0, 0, screen.width, inset))
    screen.save(target)


def export(locale, headlines, expenses, year_totals, inset, archive_name):
    target = HERE / locale
    with TemporaryDirectory() as directory:
        prepared = Path(directory)
        for name in pixel.NAMES:
            filename = name + ".png"
            prepare_capture(target / "raw" / filename, prepared / filename, inset)
        scenes = posters(
            prepared, expenses=expenses, year_totals=year_totals,
            category_box=(38, inset + 1072, 1042, inset + 1204),
            goal_box=(39, inset + 718, 1041, inset + 1192), goal_width=790,
            year_detail=((38, inset + 1068, 1042, inset + 1634), 820, 130, 58, 64),
        )
    export_titled(scenes, headlines, target, archive_name)


if __name__ == "__main__":
    export("ru-RU", RUSSIAN, (9250, 2770, 1850, 930), (191000, 43750), 132, "simpledebt-ru.zip")
    export("en-US", ENGLISH, (300, 100, 60, 40), (7150, 1432), 126, "simpledebt-en-US.zip")
