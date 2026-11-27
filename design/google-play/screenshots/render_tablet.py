"""Create the tablet store artwork from full Android tablet captures."""
from PIL import Image, ImageDraw

from motifs import _at, _tint, year_columns
from render_revision import goal_line, pixel, repayment_line


# Native crop boxes. Both sizes show the same Compose layout at different densities.
DETAILS = {
    "tablet-7": (
        (34, 997, 1190, 1120),
        (34, 337, 1190, 529),
        (34, 189, 1190, 479),
        (69, 1194, 1189, 1307),
        (34, 996, 1190, 1496),
    ),
    "tablet-10": (
        (30, 875, 1410, 982),
        (30, 296, 1410, 466),
        (30, 166, 1410, 423),
        (60, 1052, 1410, 1151),
        (30, 874, 1410, 1315),
    ),
}


def tablet_frame(screen, width, profile):
    """Build a graphite tablet bezel around the original aspect ratio."""
    side = 23 if profile == "tablet-7" else 27
    bezel_y = 32 if profile == "tablet-7" else 29
    screen_width = width - 2 * side
    screen_height = round(screen_width * screen.height / screen.width)
    height = screen_height + 2 * bezel_y

    shell = Image.new("RGBA", (width, height))
    draw = ImageDraw.Draw(shell)
    draw.rounded_rectangle((0, 0, width - 1, height - 1), 43, fill="#343C39",
                           outline="#737C75", width=2)
    draw.rounded_rectangle((4, 4, width - 5, height - 5), 39, fill="#151A19",
                           outline="#242C28", width=2)
    draw.arc((1, 1, 86, 86), 181, 270, fill="#BBC0B8", width=2)
    draw.line((43, 1, width - 47, 1), fill="#899087", width=1)
    draw.line((1, 43, 1, height - 48), fill="#636D65", width=1)
    draw.rounded_rectangle((width - 3, 146, width - 1, 232), 2, fill="#97A098")

    size = (screen_width, screen_height)
    shell.paste(screen.resize(size, pixel.RESAMPLE), (side, bezel_y), pixel.mask(size, 16))
    draw = ImageDraw.Draw(shell)
    camera_x, camera_y = (width // 2, bezel_y // 2) if profile == "tablet-7" else (width - side // 2, height // 2)
    draw.ellipse((camera_x - 5, camera_y - 5, camera_x + 5, camera_y + 5),
                 fill="#0A0E0D", outline="#394540")
    draw.ellipse((camera_x - 1, camera_y - 2, camera_x + 1, camera_y), fill="#647B75")
    return shell, (side, bezel_y), screen_width / screen.width


def place_tablet(canvas, screen, box, profile, *, center, top, focus_width, angle=0, lift=0):
    width = 830 if profile == "tablet-7" else 872
    body, origin, screen_scale = tablet_frame(screen, width, profile)
    x = round(center - width / 2)

    # Both the tablet and the raised card share the same physical roll.
    body_layer = Image.new("RGBA", canvas.size)
    body_layer.paste(body, (x, top))
    patch = screen.crop(box)
    height = round(patch.height * focus_width / patch.width)
    patch = patch.resize((focus_width, height), pixel.RESAMPLE).convert("RGBA")
    patch.putalpha(pixel.mask(patch.size, min(44, height // 3)))
    focus_y = round(top + origin[1] + (box[1] + box[3]) * .5 * screen_scale - height / 2 + lift)
    focus_layer = Image.new("RGBA", canvas.size)
    focus_layer.paste(patch, (round(center - focus_width / 2), focus_y))

    if angle:
        pivot = (center, top + body.height / 2)
        body_layer = body_layer.rotate(angle, Image.Resampling.BICUBIC, center=pivot)
        focus_layer = focus_layer.rotate(angle, Image.Resampling.BICUBIC, center=pivot)
    pixel.paste_shadow(canvas, body_layer.getchannel("A"), (0, 0), blur=33, offset=(8, 23), opacity=.53)
    canvas.paste(body_layer, (0, 0), body_layer)
    alpha = focus_layer.getchannel("A")
    pixel.paste_shadow(canvas, alpha, (0, 0), blur=22, offset=(2, 14), opacity=.46)
    pixel.paste_shadow(canvas, alpha, (0, 0), blur=5, offset=(0, 3), opacity=.16)
    canvas.paste(focus_layer, (0, 0), focus_layer)


def tablet_posters(captures, profile, headlines, expenses, year_totals):
    screens = []
    for name in pixel.NAMES:
        with Image.open(captures / (name + ".png")) as source:
            screens.append(source.convert("RGB"))
    boxes = DETAILS[profile]
    spread = pixel.chart_arc(pixel.field(2160, "#0E302A", "#255841", "#0A3129",
                                         "#55965C", (.5, .53)), expenses)
    place_tablet(spread, screens[0], boxes[0], profile, center=550, top=420,
                 focus_width=932, angle=6, lift=14)
    place_tablet(spread, screens[1], boxes[1], profile, center=1620, top=388, focus_width=942)
    scenes = [spread.crop((left, 0, left + 1080, 1920)) for left in (0, 1080)]

    goal = pixel.field(1080, "#163D31", "#315F46", "#14392F", "#78A563", (.78, .48))
    debt = pixel.field(1080, "#412C2A", "#71453D", "#422D2C", "#B76955", (.26, .61))
    for canvas, motif, color, opacity in (
        (goal, goal_line, "#BFE2A1", .38),
        (debt, repayment_line, "#F7B49C", .36),
    ):
        ink = Image.new("L", _at(canvas.size))
        motif(ImageDraw.Draw(ink), 48)
        _tint(canvas, ink, color, opacity)
    place_tablet(goal, screens[2], boxes[2], profile, center=533, top=388, focus_width=922, lift=7)
    place_tablet(debt, screens[3], boxes[3], profile, center=553, top=388, focus_width=938, lift=10)

    year = pixel.field(1080, "#10302D", "#245346", "#12362F", "#589578", (.76, .45))
    year_columns(year, *year_totals)
    place_tablet(year, screens[4], boxes[4], profile, center=540, top=388, focus_width=934, lift=25)
    scenes.extend((goal, debt, year))
    for index, (scene, lines) in enumerate(zip(scenes, headlines, strict=True)):
        pixel.title(scene, 78, lines, pixel.PEACH if index == 3 else pixel.LIME)
    return scenes
