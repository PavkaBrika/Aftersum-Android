"""Render the US English listing from the native Pixel 8 USD captures."""
from pathlib import Path
from tempfile import TemporaryDirectory

from PIL import Image

from render_revision import export_titled, posters


OUTPUT = Path(__file__).resolve().parent / "en-US"
HEADLINES = {
    "01-month": ("Where did my", "money go?"),
    "02-expense": ("Log your", "purchases"),
    "03-goal": ("Save for", "your trip"),
    "04-debt": ("How much", "am I still owed?"),
    "05-year": ("Your year", "in numbers"),
}


def export():
    raw = OUTPUT / "raw"
    with TemporaryDirectory() as directory:
        captures = Path(directory)
        for path in raw.glob("*.png"):
            if path.name != "02-expense.png":
                (captures / path.name).symlink_to(path)

        # This capture has a 63 px system inset. Reserve the same 132 px as
        # the other phones, moving the form intact and keeping the footer fixed.
        with Image.open(raw / "02-expense.png") as source:
            screen = source.convert("RGB")
        form = screen.crop((0, 63, screen.width, 1950))
        screen.paste(screen.getpixel((0, 132)), (0, 63, screen.width, 132))
        screen.paste(form, (0, 132))
        screen.save(captures / "02-expense.png")
        scenes = posters(captures, expenses=(300, 140, 60), year_totals=(7150, 1432))
    export_titled(scenes, HEADLINES, OUTPUT, "simpledebt-en-US.zip")


if __name__ == "__main__":
    export()
