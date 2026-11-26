"""Apply the selected Russian headlines to the five text-free review PNGs."""
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

from PIL import Image

from render_revision import pixel, previous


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
    OUTPUT.mkdir(exist_ok=True)
    scenes = []
    with ZipFile(OUTPUT / "simpledebt-ru.zip", "w") as archive:
        for name, lines in HEADLINES.items():
            with Image.open(SOURCE / f"{name}.png") as source:
                scene = source.convert("RGB")
            pixel.title(scene, 84, lines, pixel.PEACH if name == "04-debt" else pixel.LIME)
            path = OUTPUT / f"{name}.png"
            scene.save(path, optimize=True)
            archive.writestr(ZipInfo(path.name), path.read_bytes(), compress_type=ZIP_DEFLATED)
            scenes.append(scene)
    previous.review_sheet(scenes).save(OUTPUT / "gallery.jpg", quality=95, subsampling=0)


if __name__ == "__main__":
    export()
