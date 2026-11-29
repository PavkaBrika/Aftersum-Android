"""Render the text-free Russian review gallery and a separate headline placement proof."""
from math import cos, radians, sin
from pathlib import Path
import sys
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

from PIL import Image, ImageDraw

OUT = Path(__file__).resolve().parent
# The same five Pixel 8 captures, color fields, projection and hardware as the previous series.
sys.path.insert(0, str(OUT.parent / 'art-direction-04'))
import render as pixel
from hardware import ASSET_SIZE, _status_band
from motifs import backdrop

NAMES = pixel.NAMES
OLD_HEADLINES = [
    ('Куда ушли', 'деньги?'),
    ('Запишите', 'покупку'),
    ('Копите', 'на поездку'),
    ('Анна вернула', 'часть долга'),
    ('Весь год', 'в цифрах'),
]


def purchase_mark(canvas):
    # A large, quiet line drawing of the plate and cutlery on the selected grocery chip.
    scale = 2
    mark = Image.new('L', (560*scale, 505*scale))
    d = ImageDraw.Draw(mark)
    def scaled(points):
        return tuple(round(v*scale) for v in points)
    def stroke(points, width):
        d.line(scaled(points),fill=255,width=scale*width,joint='curve')
    d.ellipse(scaled((96,62,465,431)),outline=255,width=scale*9)
    d.ellipse(scaled((129,95,432,398)),outline=255,width=scale*4)
    for x in (22,40,58):
        stroke((x,71,x,142),8)
    d.arc(scaled((22,117,58,161)),start=0,end=180,fill=255,width=scale*8)
    stroke((40,156,40,413),9)
    # One curved blade and a straight handle, echoing the emoji instead of printing it.
    d.arc(scaled((484,65,542,234)),start=91,end=259,fill=255,width=scale*8)
    stroke((505,69,505,414),8)
    mark=mark.rotate(-9,Image.Resampling.BICUBIC,expand=True)
    mark=mark.resize((mark.width//scale,mark.height//scale),pixel.RESAMPLE)
    mark=mark.point(lambda a:a*70//255)
    x,y=1588,393
    canvas.paste('#B0CC9E',(x,y,x+mark.width,y+mark.height),mark)


def body_perimeter(inset):
    """A rounded Pixel chassis in its native coordinate system, with outward normals."""
    radius=162-inset
    for cx,cy,start in ((1178-162,162,-90),(1178-162,2512-162,0),
                        (162,2512-162,90),(162,162,180)):
        for step in range(25):
            angle=radians(start+90*step/24)
            yield cx+radius*cos(angle),cy+radius*sin(angle),cos(angle),sin(angle)


def bottom_slot(draw, pose, cx, width, height, depth, color):
    # A capsule on the lower chassis surface (the USB-C opening or an acoustic opening).
    pts=[]
    radius=height/2
    for endpoint,start in ((cx+width/2-radius,-90),(cx-width/2+radius,90)):
        for k in range(19):
            angle=radians(start+10*k)
            pts.append(pose.screen_point(endpoint+radius*cos(angle),2511,depth+radius*sin(angle)))
    draw.polygon(pts,fill=color)


def device_body(canvas,pose):
    quad=pose.plane((0,0,*ASSET_SIZE))
    front,xy=pixel.project(pixel.handset(NAMES[0]),quad)
    rear=pose.plane((3,3,1176,2509),depth=-109)
    rear_mask, rear_xy=pixel.project(pixel.mask((1174,2507),161),rear)
    pixel.paste_shadow(canvas,rear_mask,rear_xy,blur=57,offset=(5,40),opacity=.43)
    pixel.paste_shadow(canvas,rear_mask,rear_xy,blur=18,offset=(4,17),opacity=.32)
    d=ImageDraw.Draw(canvas)
    # Native rounded front and back planes share one body. Bevel rings model the lower
    # rail's surface under a broad light, rather than translating copies of the face.
    controls=[(-109,12,31),(-106,6,41),(-99,1,55),(-82,0,66),
              (-62,0,63),(-33,0,54),(-15,0,62),(-7,0.5,74),(0,2,49)]
    sections=[controls[0]]
    for low,high in zip(controls,controls[1:]):
        count=round((high[0]-low[0])/1.25)
        for i in range(1,count+1):
            t=i/count
            sections.append([a+(b-a)*t for a,b in zip(low,high)])
    last=None
    for z,inset,light in sections:
        loop=list(body_perimeter(inset))
        projected=[pose.screen_point(x,y,z) for x,y,nx,ny in loop]
        if last is not None:
            for i,(_,_,nx,ny) in enumerate(loop):
                j=(i+1)%len(loop)
                normal_light=(.48*ny-.33*nx)
                shade=round(light+20*normal_light)
                d.polygon((last[i],last[j],projected[j],projected[i]),
                          fill=(shade-3,shade+1,shade))
        last=projected
    # Pixel 8 bottom hardware layout follows Google's Pixel phone hardware diagram.
    for cx,w,h in ((341,98,18),(589,138,36),(837,98,18)):
        bottom_slot(d,pose,cx,w+4,h+3,-54,'#6A716B')
        bottom_slot(d,pose,cx,w,h,-54,'#131915')
        if cx==589:
            bottom_slot(d,pose,cx,w*.70,5,-53,'#555D56')
    canvas.paste(front,xy,front)


def raised(canvas,layer,position,blur=20):
    alpha=layer.getchannel('A')
    pixel.paste_shadow(canvas,alpha,position,blur=blur,offset=(4,17),opacity=.36)
    pixel.paste_shadow(canvas,alpha,position,blur=5,offset=(1,4),opacity=.29)
    canvas.paste(layer,position,layer)


def category_detail(canvas):
    # Lift the three rows together so all category amounts stay on the first tile.
    cut=pixel.card(NAMES[0],(42,1436,1038,1938),71)
    cut=cut.resize((647,326),pixel.RESAMPLE)
    raised(canvas,cut,(79,1419))


def purchase_detail(canvas):
    # This is one excerpt from the filled form on Android. It has no device bezel.
    # Preserve the shared clean status bar while omitting the physical camera of a second device.
    form=pixel.read_capture(NAMES[1]).copy()
    form.paste(_status_band(form,108),(0,0))
    excerpt=form.crop((0,0,1080,1764)).convert('RGBA')
    excerpt.putalpha(pixel.mask(excerpt.size,74))
    width=574
    excerpt=excerpt.resize((width,round(width*excerpt.height/excerpt.width)),pixel.RESAMPLE)
    raised(canvas,excerpt,(1495,717),blur=27)


def opener():
    canvas=pixel.chart_arc(pixel.field(2160,'#0E302A','#255841','#0A3129','#55965C',(.5,.53)))
    purchase_mark(canvas)
    # Camera recovered against the four corners of the original two-tile composition.
    # A rigid 1187 × 2513 Pixel 8 and its native 1080 × 2400 display share this projection.
    pose=pixel.DevicePose((1082,1041),1007,-31.03,17.12,49.46,15924)
    device_body(canvas,pose)
    category_detail(canvas)
    purchase_detail(canvas)
    return canvas


def flat(name,colors,center,geometry,detail):
    canvas=backdrop(name,pixel.field(1080,*colors,center))
    y,k=pixel.upright(canvas,name,*geometry)
    pixel.upright_focus(canvas,name,y,k,*detail)
    return canvas


def posters():
    spread=opener()
    return [
        spread.crop((0,0,1080,1920)),spread.crop((1080,0,2160,1920)),
        flat(NAMES[2],('#163D31','#315F46','#14392F','#78A563'),(.78,.48),
             (187,420,703),((44,348,1037,687),820,130,57,0)),
        flat(NAMES[3],('#412C2A','#71453D','#422D2C','#B76955'),(.26,.61),
             (196,421,687),((87,1642,1033,1793),892,94,67,0)),
        flat(NAMES[4],('#10302D','#245346','#12362F','#589578'),(.76,.45),
             (192,420,696),((44,314,1036,495),864,108,58,3)),
    ]


def spread_for(scenes):
    result=Image.new('RGB',(2160,1920))
    for i,scene in enumerate(scenes[:2]):
        result.paste(scene,(i*1080,0))
    return result


def review_sheet(scenes):
    sheet=Image.new('RGB',(1440,2138),'#E1E8DF')
    sheet.paste(spread_for(scenes).resize((1440,1280),pixel.RESAMPLE),(0,0))
    for i,scene in enumerate(scenes[2:]):
        sheet.paste(scene.resize((476,846),pixel.RESAMPLE),(i*482,1292))
    return sheet


def export():
    scenes=posters()
    with ZipFile(OUT/'simpledebt-ru-no-headlines.zip','w') as package:
        for name,scene in zip(NAMES,scenes):
            path=OUT/(name+'.png')
            scene.save(path,optimize=True)
            entry=ZipInfo(path.name)
            package.writestr(entry,path.read_bytes(),compress_type=ZIP_DEFLATED)
    spread_for(scenes).save(OUT/'spread.jpg',quality=95,subsampling=0)
    review_sheet(scenes).save(OUT/'gallery.jpg',quality=95,subsampling=0)
    for name,scene,lines in zip(NAMES,scenes,OLD_HEADLINES):
        pixel.title(scene,84,lines,pixel.PEACH if name==NAMES[3] else pixel.LIME)
    review_sheet(scenes).save(OUT/'headline-placement.jpg',quality=95,subsampling=0)


if __name__=='__main__':
    export()
