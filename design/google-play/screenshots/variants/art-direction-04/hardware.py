"""Pack a native screen capture into the installed Android SDK Pixel 8 skin."""

from functools import lru_cache
from pathlib import Path
import os

from PIL import Image, ImageDraw, ImageFont


ASSET_SIZE = (1187, 2513)
SCREEN_ORIGIN = (49, 55)
SCREEN_SIZE = (1080, 2400)
# The native capture clock and right-side icons have antialiased pixels through y=82.
_CAPTURE_STATUS_INSET = 86


@lru_cache(maxsize=1)
def _skin() -> tuple[Image.Image, Image.Image]:
    """Load the Android SDK skin and its separate front camera / corner overlay."""
    sdk_paths = [Path(p).expanduser() for name in ("ANDROID_HOME", "ANDROID_SDK_ROOT")
                 if (p := os.environ.get(name))]
    sdk_paths += [Path.home() / "Library/Android/sdk", Path.home() / "Android/Sdk"]
    candidates = [Path(__file__).with_name("pixel_8")]
    candidates += [path / "skins/pixel_8" for path in sdk_paths]
    for folder in candidates:
        if (folder / "back.webp").is_file() and (folder / "mask.webp").is_file():
            with Image.open(folder / "back.webp") as pixels:
                body = pixels.convert("RGBA")
            with Image.open(folder / "mask.webp") as pixels:
                glass = pixels.convert("RGBA")
            if body.size != ASSET_SIZE or glass.size != SCREEN_SIZE:
                raise ValueError(f"Unsupported Pixel 8 skin geometry at {folder}")
            return body, glass
    raise FileNotFoundError(
        "Pixel 8 skin missing. Use an installed Android SDK with skins/pixel_8, "
        "or put its back.webp and mask.webp in pixel_8/ alongside this module."
    )


def _status_band(capture: Image.Image, height: int) -> Image.Image:
    width = capture.width
    sample_y = max(0, height - 1)
    background = capture.getpixel((width // 4, sample_y))
    light = .2126 * background[0] + .7152 * background[1] + .0722 * background[2]
    ink = "#242823" if light >= 128 else "#F4F5F2"
    sampling = 3
    bar = Image.new("RGB", (width * sampling, height * sampling), background)
    draw = ImageDraw.Draw(bar)
    scale = min(1., height / 72)
    center = min(66, height - round(19 * scale))

    def at(x, dy):
        return (round(x * sampling), round((center + dy * scale) * sampling))

    clock = ImageFont.load_default(size=round(36 * scale * sampling))
    draw.text(at(63, 0), "9:41", font=clock, anchor="lm", fill=ink, stroke_width=1)

    # Full signal indicators, in the usual Android order: Wi-Fi, cell, battery.
    draw.pieslice((at(890, -13), at(942, 39)), start=-131, end=-49, fill=ink)
    draw.polygon([at(941, 12), at(971, -15), at(971, 12)], fill=ink)
    draw.rounded_rectangle((at(988, -11), at(1025, 11)), radius=15, fill=ink)
    draw.rounded_rectangle((at(1016, -7), at(1022, 7)), radius=4, fill=background)
    draw.rounded_rectangle((at(1025, -5), at(1030, 5)), radius=7, fill=ink)
    return bar.resize((width, height), Image.Resampling.LANCZOS)


def pack_phone(raw: Image.Image, status_height: int = 72) -> Image.Image:
    """Return an upright RGBA phone render with the screen placed at (49, 55).

    The input is a native 1080×2400 screenshot. Pixels below the replaced Android
    status band keep their original scale and coordinates. Status replacement
    clears at least the 86-pixel native status area. The SDK mask covers the real
    device corners and front camera area.
    """
    if raw.size != SCREEN_SIZE:
        raise ValueError(f"Expected a native {SCREEN_SIZE[0]}×{SCREEN_SIZE[1]} capture, got {raw.size}.")
    if not isinstance(status_height, int) or not 44 <= status_height < SCREEN_SIZE[1]:
        raise ValueError("status_height must be an integer from 44 to 2399 pixels.")
    body, glass = _skin()
    display = raw.convert("RGB")
    native_status_height = max(status_height, _CAPTURE_STATUS_INSET)
    display.paste(_status_band(display, native_status_height), (0, 0))
    phone = body.copy()
    phone.paste(display, SCREEN_ORIGIN)
    phone.alpha_composite(glass, SCREEN_ORIGIN)
    return phone
