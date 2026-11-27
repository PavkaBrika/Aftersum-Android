from pathlib import Path
from PIL import Image, ImageDraw, ImageFilter, ImageFont, ImageChops, ImageColor
import math
import random

DEST = Path(__file__).resolve().parent
ASSET = Path(__file__).resolve().parents[3]
RAW = ASSET / 'raw' / 'ru-RU'
WIDTH = 1080
HEIGHT = 1920
INK = '#F6F2DE'
NEON = '#C8EDAB'
STATES = ('01-month', '02-expense', '03-goal', '04-debt', '05-year')
OUTPUT = ('01-month.png', '02-expense.png', '03-goal.png', '04-debt.png', '05-year.png')


def rgb(color):
    return ImageColor.getrgb(color) if isinstance(color, str) else color


def color_mix(one, two, t):
    return tuple(round(a + (b - a) * t) for a, b in zip(rgb(one), rgb(two)))


def bg(size, stops, halos, seed=4):
    width, height = size
    gradient = Image.new('RGB', (1, height))
    g = ImageDraw.Draw(gradient)
    for y in range(height):
        t = y / (height - 1)
        k = min(int(t * (len(stops) - 1)), len(stops) - 2)
        g.point((0, y), fill=color_mix(stops[k], stops[k+1], t*(len(stops)-1)-k))
    output = gradient.resize(size, Image.Resampling.BILINEAR)
    for box, color, blur, opacity in halos:
        alpha = Image.new('L', size)
        ImageDraw.Draw(alpha).ellipse(box, fill=opacity)
        output.paste(color, (0, 0, width, height), alpha.filter(ImageFilter.GaussianBlur(blur)))
    rng = random.Random(seed)
    noise = Image.frombytes('L', size, rng.randbytes(width * height))
    noise = noise.point(lambda n: max(0, int((n - 104) * .085)))
    output.paste('#eaf0df', (0, 0, width, height), noise)
    return output.convert('RGBA')


def font(size, weight=745):
    f = ImageFont.truetype(str(ASSET / 'fonts' / 'Roboto-Variable.ttf'), size)
    props = {b'Weight': weight, b'Width': 100}
    f.set_variation_by_axes([props.get(a['name'], a['default']) for a in f.get_variation_axes()])
    return f


def headline(canvas, x, y, lines, *, max_width=900, size=124, accent=NEON):
    draw = ImageDraw.Draw(canvas)
    while max(draw.textlength(s, font=font(size)) for s in lines) > max_width:
        size -= 1
    face = font(size)
    for i, s in enumerate(lines):
        draw.text((x, y + i*int(size*1.01)), s, font=face, anchor='ls',
                  fill=INK if i == 0 else accent)


def screen(state):
    im = Image.open(RAW/f'{state}.png').convert('RGB')
    assert im.size == (1080,2040), im.size
    return im


def coeffs(target, source):
    m = []
    for (x, y), (u, v) in zip(target, source):
        m.extend([[x,y,1,0,0,0,-u*x,-u*y,u], [0,0,0,x,y,1,-v*x,-v*y,v]])
    for k in range(8):
        ind = max(range(k,8),key=lambda i: abs(m[i][k]))
        m[k],m[ind] = m[ind],m[k]
        val = m[k][k]
        m[k] = [x/val for x in m[k]]
        for j in range(8):
            if j != k:
                val = m[j][k]
                m[j] = [x-val*y for x,y in zip(m[j],m[k])]
    return [x[-1] for x in m]


def warp(image, quad):
    left = math.floor(min(x for x,y in quad)) - 4
    top = math.floor(min(y for x,y in quad)) - 4
    right = math.ceil(max(x for x,y in quad)) + 4
    bottom = math.ceil(max(y for x,y in quad)) + 4
    local = [(x-left, y-top) for x,y in quad]
    w,h = image.size
    src = [(0,0),(w,0),(w,h),(0,h)]
    projected = image.transform((right-left,bottom-top),Image.Transform.PERSPECTIVE,
                                coeffs(local,src),Image.Resampling.BICUBIC)
    return projected, (left,top)


def rounded_mask(size, radius):
    mask = Image.new('L', size)
    ImageDraw.Draw(mask).rounded_rectangle((0,0,size[0]-1,size[1]-1),radius=radius,fill=255)
    return mask


def shaded_shadow(canvas, mask, at, *, color='#071511', radii=((51,28,61,113),(17,10,20,135))):
    for blur, dx, dy, opacity in radii:
        field = Image.new('L', canvas.size)
        field.paste(mask.point(lambda x: x*opacity//255), (at[0]+dx,at[1]+dy))
        canvas.paste(color,(0,0,*canvas.size),field.filter(ImageFilter.GaussianBlur(blur)))


def steel_render(raw, color1, color2, display_crop=(0,64,1080,2040)):
    # The original screen is inserted as one contiguous image. The frame is drawn separately.
    display = raw.crop(display_crop)
    edge_x = 31
    edge_y = 35
    w = display.width+2*edge_x
    h = display.height+2*edge_y
    bezel = Image.new('RGBA',(w,h))
    rim = Image.new('RGB',(w,h))
    rd=ImageDraw.Draw(rim)
    for y in range(h):
        t = .05 + .93*(.5 + .5*math.sin(y/h*5.5+1.37))
        rd.line((0,y,w,y),fill=color_mix(color1,color2,t))
    bezel.paste(rim,(0,0),rounded_mask((w,h),90))
    top=ImageDraw.Draw(bezel,'RGBA')
    top.rounded_rectangle((1,1,w-2,h-2),radius=89,outline=color_mix(color1,'#e6f2e5',.5),width=3)
    top.rounded_rectangle((6,6,w-7,h-7),radius=84,outline=color_mix(color1,'#212d29',.65),width=4)
    top.rounded_rectangle((11,11,w-12,h-12),radius=80,fill='#0c1413',outline='#070d0d',width=4)
    top.rounded_rectangle((24,28,w-25,h-29),radius=69,outline='#303e38',width=3)
    bezel.paste(display,(edge_x,edge_y),rounded_mask(display.size,65))
    top.line((w/2-30,20,w/2+30,20),width=3,fill='#28322e')
    top.line((w/2-16,22,w/2+16,22),width=2,fill='#131b19')
    return bezel


def render_phone(canvas, state, quad, *, metal=('#86a294','#283c37'), dz=(19,35)):
    face, loc = warp(steel_render(screen(state), *metal), quad)
    mask = face.getchannel('A')
    shaded_shadow(canvas,mask,loc,radii=((64,37,83,111),(20,12,42,151)))
    # The lower layers are the phone's tapered sidewalls. Light falls from the upper left.
    m=rgb(metal[0])
    for k in range(31,0,-1):
        t=k/31
        tone=color_mix('#172522',m,.14+.47*t)
        if 0.14 < t < 0.22:
            tone=color_mix(tone,'#cfdbc4',.19)
        layer = Image.new('RGBA', face.size, tone + (255,))
        layer.putalpha(mask)
        canvas.alpha_composite(layer,(loc[0]+round(dz[0]*t),loc[1]+round(dz[1]*t)))
    # Projection on the outer sidewall, tucked under the front geometry.
    draw=ImageDraw.Draw(canvas)
    a,b=quad[1],quad[2]
    for f,g in ((.22,.30),(.34,.385)):
        points=[]
        for t,q in [(f,.61),(g,.61),(g,.96),(f,.96)]:
            points.append((a[0]+(b[0]-a[0])*t+dz[0]*q,
                           a[1]+(b[1]-a[1])*t+dz[1]*q))
        draw.polygon(points,fill=color_mix(m,'#152724',.48))
        draw.line(points[:2],fill=color_mix(m,'#C9D7CE',.25),width=2)
    canvas.alpha_composite(face,loc)


def lift(canvas, state, crop, width, at, *, angle=0, rim='#DDE7D6', pad=6, curve=42):
    raw = screen(state).crop(crop)
    height = round(raw.height * width/raw.width)
    fitted = raw.resize((width,height), Image.Resampling.LANCZOS)
    card = Image.new('RGBA',(width+pad*2,height+pad*2))
    round_mask = rounded_mask(card.size,curve)
    card.paste(rim,(0,0,*card.size),round_mask)
    card.paste(fitted,(pad,pad),rounded_mask(fitted.size,curve-pad))
    if angle:
        card = card.rotate(angle,Image.Resampling.BICUBIC,expand=True)
    mask=card.getchannel('A')
    shaded_shadow(canvas,mask,at,color='#0a1511',radii=((50,11,35,142),(11,4,15,129)))
    canvas.alpha_composite(card,at)


def panorama():
    canvas = bg((2160,1920),['#102E2B','#145B48','#092B25'],[
        ((-220,510,1940,1730),'#66AB70',174,112),
        ((1150,730,2450,2100),'#5B9474',148,98),
        ((-600,-540,1200,810),'#123731',210,181),
    ])
    render_phone(canvas,'01-month',[(292,645),(1195,371),(1965,1539),(965,1880)])
    lift(canvas,'01-month',(33,1090,1046,1651),568,(91,1399),angle=1,rim='#D9E7D7',curve=28)
    lift(canvas,'02-expense',(39,63,1041,1600),530,(1509,704),angle=-5,rim='#E7E4D4',curve=34)
    headline(canvas,92,233,('Куда ушли','деньги?'),size=134)
    headline(canvas,1202,233,('Покупка','на 850 ₽'),size=134)
    return [canvas.crop((0,0,1080,1920)),canvas.crop((1080,0,2160,1920))]


def goal():
    canvas=bg((WIDTH,HEIGHT),['#254037','#386E55','#17382D'],[
        ((-200,500,1670,2200),'#6AA770',190,127),
        ((-800,-300,1130,1100),'#223b36',133,179),
    ],seed=9)
    render_phone(canvas,'03-goal',[(72,781),(952,593),(1271,2200),(297,2411)],
                 metal=('#B8C7AD','#374B3F'),dz=(23,33))
    headline(canvas,90,233,('На что','копите?'),size=134)
    return canvas


def debt():
    canvas=bg((WIDTH,HEIGHT),['#382D2B','#654539','#2C2626'],[
        ((-400,488,1255,2050),'#9B6153',187,136),
        ((-710,-255,1290,1060),'#523C36',149,180),
    ],seed=12)
    render_phone(canvas,'04-debt',[(172,562),(1131,756),(908,2270),(-98,2090)],
                 metal=('#C9ACA2','#464040'),dz=(22,31))
    headline(canvas,90,233,('Кто сколько','должен?'),size=134,accent='#FFCEB8')
    return canvas


def year():
    canvas=bg((WIDTH,HEIGHT),['#112F2C','#245245','#0E2E29'],[
        ((-570,405,1230,2080),'#48856C',149,131),
        ((-500,-400,1110,810),'#123832',167,122),
    ],seed=29)
    render_phone(canvas,'05-year',[(42,659),(1071,559),(1253,2353),(190,2474)],
                 metal=('#8EAAA3','#243934'),dz=(23,33))
    headline(canvas,90,233,('Год','в цифрах'),size=134)
    return canvas


def preview(paths):
    w=299
    h=round(w*HEIGHT/WIDTH)
    gap=12
    light='#1C2624'
    sheet=Image.new('RGB',(5*w+3*gap+40,h+42),light)
    x=20
    for i,p in enumerate(paths):
        thumb=Image.open(p).convert('RGB').resize((w,h),Image.Resampling.LANCZOS)
        sheet.paste(thumb,(x,21))
        x+=w+(gap if i else 0)
    sheet.save(DEST/'preview.jpg',quality=92,subsampling=0,optimize=True)


def main():
    canvases=[*panorama(),goal(),debt(),year()]
    outputs=[]
    for output,canvas in zip(OUTPUT,canvases):
        path=DEST/output
        canvas.convert('RGB').save(path,compress_level=7)
        with Image.open(path) as png:
            assert png.size==(WIDTH,HEIGHT) and png.mode=='RGB'
            png.verify()
        outputs.append(path)
    preview(outputs)

if __name__=='__main__':
    main()
