"""Semantic backdrop illustrations for the three single-panel Play screenshots."""
from math import dist

from PIL import Image, ImageDraw


_SIZE = (1080, 1920)
_SCALE = 2


def _at(point):
    return tuple(round(value * _SCALE) for value in point)


def _stroke(draw, points, width, fill=255):
    pixels = [_at(point) for point in points]
    draw.line(pixels, fill=fill, width=round(width * _SCALE), joint="curve")
    radius = width * _SCALE / 2
    for x, y in (pixels[0], pixels[-1]):
        draw.ellipse((x - radius, y - radius, x + radius, y + radius), fill=fill)


def _cubic(points, steps=120):
    curve = []
    for index in range(steps + 1):
        t = index / steps
        inverse = 1 - t
        weights = (inverse**3, 3 * t * inverse**2, 3 * t**2 * inverse, t**3)
        x = sum(weight * point[0] for weight, point in zip(weights, points))
        y = sum(weight * point[1] for weight, point in zip(weights, points))
        curve.append((x, y))
    return curve


def _completed_route(points, fraction):
    lengths = [dist(start, end) for start, end in zip(points, points[1:])]
    remaining = sum(lengths) * fraction
    for index, length in enumerate(lengths):
        if remaining <= length:
            start, end = points[index : index + 2]
            cut = tuple(a + (b - a) * remaining / length for a, b in zip(start, end))
            return [*points[: index + 1], cut]
        remaining -= length
    return points


def _tint(canvas, mask, ink, strength):
    mask = mask.resize(canvas.size, Image.Resampling.LANCZOS)
    canvas.paste(ink, (0, 0, *canvas.size), mask.point(lambda a: round(a * strength)))


def _goal(canvas):
    route = _cubic(((-68, 1482), (252, 1538), (686, 711), (921, 623)))
    mask = Image.new("L", _at(_SIZE))
    draw = ImageDraw.Draw(mask)
    _stroke(draw, route, 48)
    _tint(canvas, mask, "#ABD092", .21)

    mask = Image.new("L", _at(_SIZE))
    draw = ImageDraw.Draw(mask)
    _stroke(draw, _completed_route(route, .4), 48)
    _tint(canvas, mask, "#C8EDA4", .30)

    # Google Material Icons, Apache-2.0: SimpleDebt uses Outlined Flag for Goals.
    mask = Image.new("L", _at(_SIZE))
    draw = ImageDraw.Draw(mask)
    outer = [(14, 4), (5, 4), (5, 21), (7, 21), (7, 14), (12.6, 14),
             (13, 16), (20, 16), (20, 6), (14.4, 6)]
    inner = [(12.36, 6), (12.76, 8), (18, 8), (18, 14), (14.64, 14),
             (14.24, 12), (7, 12), (7, 6)]
    for shape, fill in ((outer, 255), (inner, 0)):
        draw.polygon([_at((921 + (x - 6) * 11, 623 + (y - 21) * 11))
                      for x, y in shape], fill=fill)
    _tint(canvas, mask, "#C8EDA4", .44)


def _debt(canvas):
    # Google Material Icons, Apache-2.0: SouthWest is the received-repayment icon.
    received = [(15, 19), (15, 17), (8.41, 17), (20, 5.41), (18.59, 4),
                (7, 15.59), (7, 9), (5, 9), (5, 19)]
    mask = Image.new("L", _at(_SIZE))
    draw = ImageDraw.Draw(mask)
    return_trail = _cubic(((173, 1097), (417, 858), (752, 778), (1120, 575)))
    _stroke(draw, return_trail, 51)
    _tint(canvas, mask, "#E8A18A", .26)

    mask = Image.new("L", _at(_SIZE))
    draw = ImageDraw.Draw(mask)
    draw.polygon([_at((28 + (x - 5) * 10.4, 1241 + (y - 19) * 10.4))
                  for x, y in received], fill=255)
    _tint(canvas, mask, "#FFB9A3", .44)


def year_columns(canvas, income=191_000, spending=43_750):
    # Both columns end on one baseline; their length ratio comes from the capture.
    baseline = 1660
    long_column = 1050
    short_column = round(long_column * spending / income)
    for x, width, height, color, strength in (
        (-31, 176, long_column, "#A0D7A4", .31),
        (926, 168, short_column, "#EEAA96", .39),
    ):
        mask = Image.new("L", _at(_SIZE))
        draw = ImageDraw.Draw(mask)
        bounds = (*_at((x, baseline - height)), *_at((x + width, baseline)))
        draw.rounded_rectangle(bounds, radius=55 * _SCALE, fill=255)
        _tint(canvas, mask, color, strength)
    mask = Image.new("L", _at(_SIZE))
    _stroke(ImageDraw.Draw(mask), [(-40, baseline + 22), (1120, baseline + 22)], 5)
    _tint(canvas, mask, "#B8D8BD", .24)


def backdrop(name, canvas):
    """Return an RGB backdrop, leaving the title area and input image unchanged."""
    if canvas.size != _SIZE:
        raise ValueError(f"Expected an {_SIZE[0]}×{_SIZE[1]} backdrop, got {canvas.size}")
    artwork = canvas.convert("RGB")
    draw_motif = {"03-goal": _goal, "04-debt": _debt, "05-year": year_columns}[name]
    draw_motif(artwork)
    return artwork
