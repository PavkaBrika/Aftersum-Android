"""Apply the selected Russian headlines to the five text-free review PNGs."""
from pathlib import Path

from PIL import Image

from render_revision import export_titled, pixel


SOURCE = Path(__file__).resolve().parent
OUTPUT = SOURCE / "titled"
HEADLINES = {
    "01-month": ("Куда ушли", "деньги?"),
    "02-expense": ("Запишите", "покупку"),
    "03-goal": ("Копите", "на поездку"),
    "04-debt": ("Сколько мне", "ещё должны?"),
    "05-year": ("Весь год", "в цифрах"),
}


def export():
    scenes = []
    for name in pixel.NAMES:
        with Image.open(SOURCE / f"{name}.png") as source:
            scenes.append(source.convert("RGB"))
    export_titled(scenes, HEADLINES, OUTPUT, "simpledebt-ru.zip")


if __name__ == "__main__":
    export()
