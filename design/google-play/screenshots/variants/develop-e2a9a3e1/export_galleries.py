"""Export both Play galleries from the 4.6.6 (45) Pixel 8 screenshots."""
from pathlib import Path
import sys
from tempfile import TemporaryDirectory

from PIL import Image, ImageChops

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "art-direction-06"))
from export_en import HEADLINES as ENGLISH
from export_ru import HEADLINES as RUSSIAN
from render_revision import export_titled, pixel, posters

NATIVE_INSET = 63
FRAME_INSET = 132


def reserve_camera_space(source, target, native_inset=NATIVE_INSET):
    """Fit the native status inset to the Pixel 8 frame's 132 px inset."""
    with Image.open(source) as raw:
        screen = raw.convert("RGB")
    if screen.size != (1080, 2400):
        raise ValueError(f"Unexpected capture size in {source}")
    background = screen.getpixel((0, FRAME_INSET))
    difference = ImageChops.difference(screen, Image.new("RGB", screen.size, background))
    occupied_rows = difference.getprojection()[1]
    extra = FRAME_INSET - native_inset
    # Consume only blank space between the content and the pinned bottom controls.
    # The top content moves as one native-resolution block. The footer stays in place.
    for y in range(1970 - extra, 1000, -1):
        if not any(occupied_rows[y:y + extra]):
            content = screen.crop((0, native_inset, screen.width, y))
            screen.paste(background, (0, native_inset, screen.width, FRAME_INSET))
            screen.paste(content, (0, FRAME_INSET))
            screen.save(target)
            return
    raise ValueError(f"No empty space for the camera inset in {source}")


def export(locale, headlines, expenses, year_totals, archive):
    target = HERE / locale
    with TemporaryDirectory() as directory:
        prepared = Path(directory)
        for name in pixel.NAMES:
            filename = f"{name}.png"
            reserve_camera_space(target / "raw" / filename, prepared / filename)
        # Fit the deposit action inside the raised card, above the completed goal.
        scenes = posters(prepared, expenses=expenses, year_totals=year_totals,
                        goal_box=(44, 345, 1037, 873), goal_width=734)
    export_titled(scenes, headlines, target, archive)


if __name__ == "__main__":
    export("ru-RU", RUSSIAN, (9250, 3700, 1850), (191000, 43750), "simpledebt-ru.zip")
    export("en-US", ENGLISH, (300, 140, 60), (7150, 1432), "simpledebt-en-US.zip")
