"""Regenerate the five Russian listing PNGs with Pillow and the release screen captures."""
from dataclasses import dataclass
from functools import lru_cache
from pathlib import Path
from zipfile import ZIP_STORED, ZipFile
from PIL import Image, ImageColor, ImageDraw, ImageFilter, ImageFont
import math

OUT = Path(__file__).resolve().parent
ASSETS = Path(__file__).resolve().parents[2]
RAW = ASSETS / 'raw/ru-RU'
SIZE = (1080, 1920)
NAMES = ('01-month', '02-expense', '03-goal', '04-debt', '05-year')
CREAM = '#FAF4DF'
LIME = '#C8EDA4'
PEACH = '#FFB9A3'
RESAMPLE = Image.Resampling.LANCZOS


def field(width, top, middle, base, light, center):
    """One continuous light source for the opener, including the store's two-tile cut."""
    width_small = width // 6
    height_small = SIZE[1] // 6
    colors = [ImageColor.getrgb(c) for c in (top, middle, base, light)]
    data = []
    for j in range(height_small):
        y = j / (height_small - 1)
        progress = min(1, y / .69) if y < .69 else (y-.69) / .31
        first, second = colors[0:2] if y < .69 else colors[1:3]
        ground = [a*(1-progress)+b*progress for a,b in zip(first, second)]
        for i in range(width_small):
            x = i / (width_small - 1)
            wash = .76*math.exp(-(((x-center[0])/.45)**2+((y-center[1])/.29)**2))
            data.append(tuple(round(a*(1-wash)+b*wash) for a,b in zip(ground, colors[3])))
    small = Image.new('RGB',(width_small,height_small))
    small.putdata(data)
    return small.resize((width,SIZE[1]), Image.Resampling.BICUBIC)


@lru_cache
def face(size):
    f = ImageFont.truetype(str(ASSETS/'fonts/Roboto-Variable.ttf'), size)
    axes = {b'Weight':735, b'Width':100}
    f.set_variation_by_axes([axes.get(a['name'],a['default']) for a in f.get_variation_axes()])
    return f


def title(im, x, lines, accent=LIME):
    draw = ImageDraw.Draw(im)
    size = 132
    while max(draw.textlength(s,font=face(size)) for s in lines) > 911:
        size -= 1
    for index,line in enumerate(lines):
        draw.text((x, 202 + index*131), line, font=face(size),
                  fill=(CREAM,accent)[index], anchor='ls', stroke_width=0)


def mask(size, radius):
    # A high resolution edge mask keeps arcs clean at both gallery and store-preview scale.
    m = Image.new('L',(size[0]*2,size[1]*2))
    ImageDraw.Draw(m).rounded_rectangle((0,0,m.width-1,m.height-1),2*radius,fill=255)
    return m.resize(size, RESAMPLE)


def shadow(canvas, size, xy, radius, spread, offset, opacity):
    pad = spread * 3
    m = Image.new('L',(size[0]+2*pad,size[1]+2*pad))
    ImageDraw.Draw(m).rounded_rectangle((pad,pad,pad+size[0]-1,pad+size[1]-1),radius,fill=opacity)
    m = m.filter(ImageFilter.GaussianBlur(spread))
    x,y = xy[0]-pad, xy[1]-pad+offset
    canvas.paste('#071810',(x,y,x+m.width,y+m.height),m)


@lru_cache
def raw(name):
    with Image.open(RAW/(name+'.png')) as source:
        assert source.size==(1080,2040)
        return source.convert('RGB')


@dataclass(frozen=True)
class Phone:
    name: str
    x: int
    y: int
    width: int

    @property
    def scale(self):
        return (self.width-20)/1080

    def scene_y(self, source_y):
        return self.y+10+(source_y-64)*self.scale

    def draw(self, canvas):
        display = raw(self.name).crop((0,64,1080,2040))
        screen_size = self.width-20, round(display.height*self.scale)
        size = self.width, screen_size[1]+20
        radius = round(self.width*.077)
        shadow(canvas,size,(self.x,self.y),radius,33,18,78)
        hardware = Image.new('RGB',size,'#17211D')
        border = ImageDraw.Draw(hardware)
        border.rounded_rectangle((1,1,size[0]-2,size[1]-2),radius,outline='#8D9988',width=2)
        border.rounded_rectangle((4,4,size[0]-5,size[1]-5),radius-3,outline='#38483F',width=2)
        hardware.paste(display.resize(screen_size,RESAMPLE),(10,10),mask(screen_size,radius-8))
        canvas.paste(hardware,(self.x,self.y),mask(size,radius))

    def detail(self, canvas, box, width, x, radius, *, shift=0):
        cut = raw(self.name).crop(box)
        height = round(cut.height*width/cut.width)
        # Respect the original registration of the lifted card relative to adjacent UI.
        y = round(self.scene_y((box[1]+box[3])/2) - height/2 + shift)
        cut = cut.resize((width,height),RESAMPLE)
        r = round(radius*width/(box[2]-box[0]))
        shadow(canvas,cut.size,(x,y),r,21,12,86)
        shadow(canvas,cut.size,(x,y),r,5,4,64)
        canvas.paste(cut,(x,y),mask(cut.size,r))


def chart_arc(canvas):
    # Overscale the November chart as a quiet two-tile background motif.
    overlay = canvas.copy()
    draw = ImageDraw.Draw(overlay)
    bounds = (142, 378, 1976, 2212)
    start = -90
    for value,ink in ((9250,'#82B983'),(3700,'#BA8873'),(1850,'#64959A')):
        end = start + value * 360 / 14800
        draw.arc(bounds, start, end, fill=ink, width=114)
        start=end
    return Image.blend(canvas,overlay,.29)


def opener():
    c = field(2160,'#0E302A','#255841','#0A3129','#55965C',(.5,.53))
    c = chart_arc(c)
    first = Phone(NAMES[0],288,422,804)
    first.draw(c)
    second = Phone(NAMES[1],1294,549,741)
    second.draw(c)
    first.detail(c,(40,1195,1040,1325),1076,35,56)
    second.detail(c,(40,420,1040,664),925,1163,69)
    title(c,84,('Куда ушли','деньги?'))
    title(c,1164,('Запишите','покупку'))
    return c


def single(name, lines, colors, center, phone_geom, detail, accent=LIME):
    c=field(1080,*colors,center)
    handset=Phone(name,*phone_geom)
    handset.draw(c)
    handset.detail(c,*detail)
    title(c,84,lines,accent)
    return c


def posters():
    spread = opener()
    scenes = [spread.crop((0,0,1080,1920)), spread.crop((1080,0,2160,1920))]
    scenes.extend([
        single(NAMES[2],('Копите','на поездку'),
               ('#163D31','#315F46','#14392F','#78A563'),(.78,.48),
               (141,460,802), ((41,253,1039,603),916,82,62)),
        single(NAMES[3],('Анна вернула','часть долга'),
               ('#412C2A','#71453D','#422D2C','#B76955'),(.26,.61),
               (153,440,779), ((80,1492,1040,1638),960,57,62),PEACH),
        single(NAMES[4],('Весь год','в цифрах'),
               ('#10302D','#245346','#12362F','#589578'),(.76,.45),
               (145,448,790), ((42,231,1038,428),957,62,65)),
    ])
    return scenes


def export():
    scenes=posters()
    for name, scene in zip(NAMES,scenes):
        assert scene.size==SIZE and scene.mode=='RGB'
        scene.save(OUT/(name+'.png'),optimize=True)
    strip=Image.new('RGB',(1624,576),'#ECEFE8')
    for x,scene in zip((0,324,650,976,1302),scenes):
        strip.paste(scene.resize((322,572),RESAMPLE),(x,2))
    strip.save(OUT/'strip.jpg',quality=95,subsampling=0)
    spread=Image.new('RGB',(2160,1920))
    spread.paste(scenes[0],(0,0))
    spread.paste(scenes[1],(1080,0))
    spread.save(OUT/'spread.jpg',quality=94,subsampling=0)
    width=1440
    top=1280
    sheet=Image.new('RGB',(width,top+12+846),'#E1E8DF')
    sheet.paste(spread.resize((1440,1280),RESAMPLE),(0,0))
    for i in range(3):
        sheet.paste(scenes[i+2].resize((476,846),RESAMPLE),(i*482,top+12))
    sheet.save(OUT/'gallery.jpg',quality=95,subsampling=0)
    with ZipFile(OUT/'simpledebt-ru-frontal.zip','w',ZIP_STORED) as package:
        for name in NAMES:
            package.write(OUT/(name+'.png'),name+'.png')


if __name__ == '__main__':
    export()
