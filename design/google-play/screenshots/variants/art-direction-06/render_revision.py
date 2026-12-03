"""Render the shared Pixel 8 poster layout and the Russian review proofs."""
from pathlib import Path
import sys
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED

from PIL import Image, ImageDraw

OUT = Path(__file__).resolve().parent
V5 = OUT.parent / 'art-direction-05'
sys.path.insert(0, str(V5))
import render_review as previous
from motifs import _at, _cubic, _stroke, _tint, year_columns

pixel = previous.pixel


def opening_pair(captures=pixel.RAW, expenses=(9250, 3700, 1850), category_box=(44,1448,1037,1590)):
    canvas = pixel.chart_arc(pixel.field(2160, '#0E302A', '#255841', '#0A3129',
                                         '#55965C', (.5, .53)), expenses)
    pixel.hero(canvas, captures/'01-month.png', category_box)
    purchase = captures/'02-expense.png'
    y, scale = pixel.upright(canvas, purchase, 1354, 469, 662)
    pixel.upright_focus(canvas, purchase, y, scale,
                        (43,521,1036,756), 842,1240,62,1)
    return [canvas.crop((0, 0, 1080, 1920)), canvas.crop((1080, 0, 2160, 1920))]


def goal_line(draw, width):
    # The trail finishes vertically as the flagpole, then outlines the waving fabric.
    # Adjacent Bezier curves have a shared tangent, including the turn onto the pole.
    start = (-68, 1482)
    curves = [
        ((252, 1538), (530, 1035), (712, 941)),
        ((852, 869), (926, 771), (926, 620)),
        ((926, 565), (926, 498), (926, 456)),
        ((926, 430), (935, 415), (952, 415)),
        ((979, 415), (989, 448), (1013, 443)),
        ((1028, 440), (1040, 429), (1050, 417)),
    ]
    points = [start]
    for cp1, cp2, end in curves:
        points.extend(_cubic((points[-1], cp1, cp2, end))[1:])
    # Fold back along the bottom of the flag to meet the pole on the same ink layer.
    points.append((1050, 525))
    points.extend(_cubic((points[-1], (1038, 542), (1027, 552), (1012, 553)))[1:])
    points.extend(_cubic((points[-1], (981, 556), (962, 512), (926, 528)))[1:])
    _stroke(draw, points, width)


def repayment_line(draw, width):
    # The final tangent points into the corner of the arrowhead.
    tip = (52, 1229)
    approach = (352, 956)
    trail = _cubic(((1120, 575), (825, 744), (549, 823), approach))
    trail.extend(_cubic((approach, (244, 1029), (134, 1147), tip))[1:])
    _stroke(draw, trail, width)
    _stroke(draw, [(52, 1107), tip, (174, 1229)], width)
    # Round the outside of the turn at the same radius as the shaft.
    x, y = _at(tip)
    radius = _at((width/2, 0))[0]
    draw.ellipse((x-radius,y-radius,x+radius,y+radius), fill=255)


def scene_with_line(name, colors, center, geometry, detail, path, color, opacity):
    canvas = pixel.field(1080, *colors, center)
    # A single mask and a single application of the tint avoid density changes at joins.
    ink = Image.new('L', _at(canvas.size))
    path(ImageDraw.Draw(ink), 48)
    _tint(canvas, ink, color, opacity)
    y, scale = pixel.upright(canvas, name, *geometry)
    pixel.upright_focus(canvas, name, y, scale, *detail)
    return canvas


def posters(captures=pixel.RAW, *, expenses=(9250, 3700, 1850),
            year_totals=(191_000, 43_750), goal_box=(44,348,1037,687), goal_width=820,
            category_box=(44,1448,1037,1590), repayment_box=(87,1642,1033,1793),
            year_detail=((44,314,1036,495),864,108,58,3)):
    scenes = opening_pair(captures, expenses, category_box)
    scenes.append(scene_with_line(
        captures/'03-goal.png', ('#163D31','#315F46','#14392F','#78A563'), (.78,.48),
        (187,420,703), (goal_box, goal_width, (1080 - goal_width) // 2, 57, 0),
        goal_line, '#BFE2A1', .38))
    scenes.append(scene_with_line(
        captures/'04-debt.png', ('#412C2A','#71453D','#422D2C','#B76955'), (.26,.61),
        (196,421,687), (repayment_box,892,94,67,0),
        repayment_line, '#F7B49C', .36))
    year = captures/'05-year.png'
    canvas = pixel.field(1080, '#10302D','#245346','#12362F','#589578', (.76,.45))
    year_columns(canvas, *year_totals)
    y, scale = pixel.upright(canvas, year, 192,420,696)
    pixel.upright_focus(canvas, year, y, scale, *year_detail)
    scenes.append(canvas)
    return scenes


def export_titled(scenes, headlines, output, archive_name):
    output.mkdir(exist_ok=True)
    with ZipFile(output / archive_name, "w") as archive:
        for name, scene in zip(pixel.NAMES, scenes, strict=True):
            pixel.title(scene, 84, headlines[name], pixel.PEACH if name == "04-debt" else pixel.LIME)
            path = output / f"{name}.png"
            scene.save(path, optimize=True)
            archive.writestr(ZipInfo(path.name), path.read_bytes(), compress_type=ZIP_DEFLATED)
    previous.review_sheet(scenes).save(output / "gallery.jpg", quality=95, subsampling=0)


def export():
    scenes = posters()
    with ZipFile(OUT/'simpledebt-ru-review.zip', 'w') as archive:
        for name, scene in zip(pixel.NAMES, scenes):
            dest = OUT/(name+'.png')
            scene.save(dest, optimize=True)
            archive.writestr(ZipInfo(dest.name), dest.read_bytes(), compress_type=ZIP_DEFLATED)
    previous.spread_for(scenes).save(OUT/'spread.jpg', quality=95, subsampling=0)
    previous.review_sheet(scenes).save(OUT/'gallery.jpg', quality=95, subsampling=0)
    for i, (scene, lines) in enumerate(zip(scenes, previous.OLD_HEADLINES)):
        pixel.title(scene, 84, lines, pixel.PEACH if i == 3 else pixel.LIME)
    previous.review_sheet(scenes).save(OUT/'headline-placement.jpg', quality=95, subsampling=0)


if __name__ == '__main__':
    export()
