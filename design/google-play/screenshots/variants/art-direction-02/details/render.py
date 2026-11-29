from dataclasses import dataclass
from pathlib import Path
from PIL import Image, ImageColor, ImageDraw, ImageFilter, ImageFont, ImageChops

ROOT = Path(__file__).resolve().parents[3]
OUTPUT = Path(__file__).resolve().parent
CANVAS = (1080, 1920)
SCALING = 2
STATUS = 64
GEORGIA = Path("/System/Library/Fonts/Supplemental")
DARK = "#182820"
BLACK = "#1D2623"
SCREEN_BG = "#F6F7EF"

@dataclass
class Scene:
    name: str
    source: str
    lines: tuple
    colors: tuple
    accent: str
    cut: tuple
    radius: int
    scale: int
    shift: int

SCENES = [
    Scene("01-pokupka", "02-expense", ("Запишите", "покупку"), ("#FBF1E6", "#E7BB9F", "#EDCFBC"), "#864137", (40,420,1040,664), 69, 930, 5),
    Scene("02-mesyats", "01-month", ("Куда ушли", "деньги?"), ("#F0F3E5", "#B4C9B5", "#C9DEC1"), "#315E48", (38,557,1042,1058), 69, 925, -13),
    Scene("03-poezdka", "03-goal", ("Копите на", "поездку"), ("#FBF4D9", "#DCD39C", "#ECE0A7"), "#765D2A", (41,246,1039,611), 62, 906, -12),
    Scene("04-dolg", "04-debt", ("Анна вернула", "часть долга"), ("#F4EDF1", "#C4B4C2", "#DBC5CF"), "#71465F", (80,1492,1040,1638), 62, 970, 2),
    Scene("05-god", "05-year", ("Весь год", "в цифрах"), ("#EDF3F3", "#AEBEC8", "#C3D5DA"), "#3A5868", (42,221,1038,447), 72, 930, 3),
]

def blend_colors(first, second, fraction):
    return tuple(round(a + fraction*(b-a)) for a,b in zip(first,second))

def background(colors):
    top, bottom, wash = [ImageColor.getrgb(value) for value in colors]
    base = Image.new("RGB",(1080,1920))
    draw = ImageDraw.Draw(base)
    for y in range(1920):
        t = (y / 1919)**1.5
        draw.line((0,y,1080,y),fill=blend_colors(top,bottom,t))
    # A broad soft pool behind the handset, with room for type at the top.
    low = Image.new("L", (270,480))
    glow = ImageDraw.Draw(low)
    glow.ellipse((-57,80,331,440),fill=137)
    glow.ellipse((-8,122,318,380),fill=180)
    low = low.filter(ImageFilter.GaussianBlur(58)).resize(CANVAS,Image.Resampling.BICUBIC)
    base.paste(wash,(0,0,1080,1920),low)
    return base.resize((2160,3840),Image.Resampling.BICUBIC)

def rounded_mask(size, radius, spread=0):
    mask=Image.new("L",size)
    ImageDraw.Draw(mask).rounded_rectangle((0,0,size[0]-1,size[1]-1),radius=radius,fill=255)
    return mask.filter(ImageFilter.GaussianBlur(spread)) if spread else mask

def shade(base, size, position, radius, blur, color, opacity, shift=(0,0)):
    b=round(blur*3)
    layer=Image.new("L", (size[0]+2*b,size[1]+2*b))
    ImageDraw.Draw(layer).rounded_rectangle((b,b,b+size[0]-1,b+size[1]-1),radius=radius,fill=opacity)
    layer=layer.filter(ImageFilter.GaussianBlur(blur))
    base.paste(color,(position[0]+shift[0]-b,position[1]+shift[1]-b,position[0]+shift[0]-b+layer.width,position[1]+shift[1]-b+layer.height),layer)

def title(canvas, scene):
    draw=ImageDraw.Draw(canvas)
    first=ImageFont.truetype(str(GEORGIA/"Georgia Bold.ttf"), 110*2)
    second=ImageFont.truetype(str(GEORGIA/"Georgia Italic.ttf"), 125*2)
    draw.text((540*2,204*2),scene.lines[0],font=first,anchor="ms",fill=DARK)
    draw.text((540*2,334*2),scene.lines[1],font=second,anchor="ms",fill=scene.accent)

def render(scene):
    im=background(scene.colors)
    title(im,scene)
    with Image.open(ROOT/"raw/ru-RU"/(scene.source+".png")) as source:
        original=source.convert("RGB")

    # Real screen perspective remains straight and all card artwork is sampled from the same capture.
    phone_x, phone_y = 125, 475
    phone_width=830
    screen_inset=13
    screen_width=phone_width-2*screen_inset
    ratio=screen_width/original.width
    screen_size=(screen_width*2,round((original.height-STATUS)*ratio*2))
    phone_size=(phone_width*2,screen_size[1]+screen_inset*4)
    phone_xy=(phone_x*2,phone_y*2)
    shade(im,phone_size,phone_xy,148,82,"#181D1A",85,(25,31))
    shade(im,phone_size,phone_xy,148,25,"#181D1A",53,(2,9))
    hardware=Image.new("RGB",phone_size,BLACK)
    hdraw=ImageDraw.Draw(hardware)
    hdraw.rounded_rectangle((4,4,hardware.width-5,hardware.height-5),radius=145,outline="#4B5750",width=3)
    hdraw.rounded_rectangle((13,13,hardware.width-14,hardware.height-14),radius=131,outline="#313A34",width=3)
    im.paste(hardware,phone_xy,rounded_mask(phone_size,148))
    context=original.crop((0,STATUS,1080,2040)).resize(screen_size,Image.Resampling.LANCZOS)
    context=Image.blend(context,Image.new("RGB",context.size,scene.colors[0]),0.06)
    im.paste(context,((phone_x+screen_inset)*2,(phone_y+screen_inset)*2),rounded_mask(screen_size,122))

    card=original.crop(scene.cut)
    card_ratio=scene.scale/card.width
    card_size=(scene.scale*2,round(card.height*card_ratio*2))
    card=card.resize(card_size,Image.Resampling.LANCZOS)
    center=phone_y+screen_inset+((scene.cut[1]+scene.cut[3])/2-STATUS)*ratio
    card_y=round((center+scene.shift)*2-card_size[1]/2)
    card_x=(CANVAS[0]*2-card_size[0])//2
    card_xy=(card_x,card_y)
    scaled_radius=round(scene.radius*card_ratio*2)
    shade(im,card_size,card_xy,scaled_radius,38,"#1D271F",87,(0,21))
    shade(im,card_size,card_xy,scaled_radius,13,"#283025",65,(0,7))
    im.paste(card,card_xy,rounded_mask(card_size,scaled_radius))
    outline=Image.new("RGBA",card_size)
    ImageDraw.Draw(outline).rounded_rectangle((2,2,card_size[0]-3,card_size[1]-3), radius=max(4,scaled_radius-2),outline=(255,255,255,95),width=3)
    im.paste(outline,card_xy,outline)
    return im.resize(CANVAS,Image.Resampling.LANCZOS)

output_paths=[]
for scene in SCENES:
    path=OUTPUT/(scene.name+".png")
    render(scene).save(path,format="PNG",optimize=True)
    output_paths.append(path)
preview=Image.new("RGB",(1450,530),"#F2EFEB")
for index,path in enumerate(output_paths):
    with Image.open(path) as image:
        preview.paste(image.resize((280,498),Image.Resampling.LANCZOS),(7+index*289,16))
preview.save(OUTPUT/"preview.jpg",quality=96,subsampling=0)
