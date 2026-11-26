"""Regenerate the five Russian listing PNGs with Pillow and the release screen captures."""
from dataclasses import dataclass
from hardware import pack_phone, ASSET_SIZE, SCREEN_ORIGIN
from functools import lru_cache
from pathlib import Path
from zipfile import ZIP_STORED, ZipFile
from PIL import Image, ImageColor, ImageDraw, ImageFilter, ImageFont
import math

OUT = Path(__file__).resolve().parent
ASSETS = Path(__file__).resolve().parents[2]
RAW = OUT / 'raw'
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


def chart_arc(canvas, expenses=(9250, 3700, 1850)):
    # Overscale the November chart as a quiet two-tile background motif.
    overlay = canvas.copy()
    draw = ImageDraw.Draw(overlay)
    bounds = (142, 378, 1976, 2212)
    start = -90
    total = sum(expenses)
    inks = ('#82B983','#BA8873','#64959A','#918FB3')
    for value,ink in zip(expenses, inks[:len(expenses)], strict=True):
        end = start + value * 360 / total
        draw.arc(bounds, start, end, fill=ink, width=114)
        start=end
    return Image.blend(canvas,overlay,.29)


@lru_cache
def read_capture(name_or_path):
    path = name_or_path if isinstance(name_or_path, Path) else RAW/(name_or_path+'.png')
    with Image.open(path) as im:
        assert im.size==(1080,2400)
        return im.convert('RGB')


@lru_cache
def handset(name):
    return pack_phone(read_capture(name), status_height=108)


def paste_shadow(canvas, silhouette, xy, *, blur, offset, opacity):
    surface=Image.new('L',canvas.size)
    surface.paste(silhouette, (xy[0]+offset[0],xy[1]+offset[1]))
    surface=surface.filter(ImageFilter.GaussianBlur(blur)).point(lambda a: round(a*opacity))
    canvas.paste('#0B1712',(0,0,*canvas.size),surface)


@dataclass(frozen=True)
class DevicePose:
    center: tuple
    width: float
    roll: float
    yaw: float
    pitch: float
    distance: float = 10500

    def screen_point(self, px, py, depth):
        """Physical plane coordinates, one camera, and a single uniform distance scale."""
        x,y,z=px-ASSET_SIZE[0]/2,py-ASSET_SIZE[1]/2,depth
        a,b,c = (math.radians(v) for v in (self.yaw,self.pitch,self.roll))
        x,z=math.cos(a)*x+math.sin(a)*z, -math.sin(a)*x+math.cos(a)*z
        y,z=math.cos(b)*y-math.sin(b)*z, math.sin(b)*y+math.cos(b)*z
        x,y=math.cos(c)*x-math.sin(c)*y, math.sin(c)*x+math.cos(c)*y
        scale=(self.width/ASSET_SIZE[0])*self.distance/(self.distance-z)
        return self.center[0]+x*scale, self.center[1]+y*scale

    def plane(self,box,depth=0):
        x,y,r,b=box
        return [self.screen_point(u,v,depth) for u,v in ((x,y),(r,y),(r,b),(x,b))]


def inverse_mapping(dest,src):
    # PIL accepts the inverse of the homography from the screen plane to the camera.
    system=[]
    for (x,y),(u,v) in zip(dest,src):
        system.extend([[x,y,1,0,0,0,-u*x,-u*y,u],[0,0,0,x,y,1,-v*x,-v*y,v]])
    for i in range(8):
        pivot=max(range(i,8),key=lambda row: abs(system[row][i]))
        system[i],system[pivot]=system[pivot],system[i]
        divisor=system[i][i]
        system[i]=[j/divisor for j in system[i]]
        for row in range(8):
            if row!=i:
                factor=system[row][i]
                system[row]=[p-factor*q for p,q in zip(system[row],system[i])]
    return [row[-1] for row in system]


def project(image,quad):
    left=math.floor(min(x for x,y in quad))-2
    top=math.floor(min(y for x,y in quad))-2
    size=(math.ceil(max(x for x,y in quad))-left+2,math.ceil(max(y for x,y in quad))-top+2)
    super_sample=1.5
    high=(round(size[0]*super_sample),round(size[1]*super_sample))
    target=[((x-left)*high[0]/size[0],(y-top)*high[1]/size[1]) for x,y in quad]
    w,h=image.size
    mapping=inverse_mapping(target,[(0,0),(w,0),(w,h),(0,h)])
    patch=image.transform(high, Image.Transform.PERSPECTIVE, mapping, Image.Resampling.BICUBIC)
    return patch.resize(size,RESAMPLE),(left,top)


def upright(canvas,name,x,y,width):
    phone=handset(name)
    scale=width/phone.width
    placed=phone.resize((width,round(phone.height*scale)),RESAMPLE)
    paste_shadow(canvas,placed.getchannel('A'),(x,y),blur=29,offset=(6,17),opacity=.34)
    canvas.paste(placed,(x,y),placed)
    return y+SCREEN_ORIGIN[1]*scale, scale


def card(name,box,radius):
    patch=read_capture(name).crop(box).convert('RGBA')
    patch.putalpha(mask(patch.size,radius))
    return patch


def upright_focus(canvas,name,origin_y,scale,box,width,x,radius,dy):
    patch=card(name,box,radius)
    p=patch.resize((width,round(width*patch.height/patch.width)),RESAMPLE)
    y=round(origin_y + (box[1]+box[3])*.5*scale-p.height*.5+dy)
    position=(x,y)
    alpha=p.getchannel('A')
    paste_shadow(canvas,alpha,position,blur=19,offset=(1,10),opacity=.39)
    paste_shadow(canvas,alpha,position,blur=4,offset=(0,3),opacity=.21)
    canvas.paste(p,position,p)


def hero(canvas, month=NAMES[0], category_box=(44,1448,1037,1590)):
    pose=DevicePose((756,1172),752,-12,-10,6)
    edge=pose.plane((0,0,*ASSET_SIZE))
    front,xy=project(handset(month),edge)
    alpha=front.getchannel('A')
    paste_shadow(canvas,alpha,xy,blur=41,offset=(9,32),opacity=.47)
    # The actual Pixel casing supplies the front profile. A narrow side wall joins the rear plane.
    rear_center=pose.screen_point(ASSET_SIZE[0]/2,ASSET_SIZE[1]/2,-75)
    dx,dy=rear_center[0]-pose.center[0],rear_center[1]-pose.center[1]
    for step in range(10,0,-1):
        k=step/10
        shifted=(xy[0]+round(k*dx),xy[1]+round(k*dy))
        shade=round(33+17*k)
        canvas.paste((shade,shade+3,shade+2),(*shifted,shifted[0]+front.width,shifted[1]+front.height),alpha)
    canvas.paste(front,xy,front)

    # The leading-category row lifts off the screen along the same camera plane.
    box=category_box
    patch=card(month,box,54)
    scale_up=1.38
    half_w=patch.width*scale_up/2
    half_h=patch.height*scale_up/2
    cx=SCREEN_ORIGIN[0]+(box[0]+box[2])*.5-142
    cy=SCREEN_ORIGIN[1]+(box[1]+box[3])*.5
    target=pose.plane((cx-half_w,cy-half_h,cx+half_w,cy+half_h),depth=42)
    lifted,pos=project(patch,target)
    al=lifted.getchannel('A')
    paste_shadow(canvas,al,pos,blur=15,offset=(2,8),opacity=.37)
    paste_shadow(canvas,al,pos,blur=3,offset=(0,2),opacity=.25)
    canvas.paste(lifted,pos,lifted)


def opener():
    c=chart_arc(field(2160,'#0E302A','#255841','#0A3129','#55965C',(.5,.53)))
    hero(c)
    y,k=upright(c,NAMES[1],1354,469,662)
    upright_focus(c,NAMES[1],y,k,(43,521,1036,756),842,1240,62,1)
    title(c,84,('Куда ушли','деньги?'))
    title(c,1164,('Запишите','покупку'))
    return c


def flat_poster(name,lines,colors,center,geometry,detail,accent=LIME):
    canvas=field(1080,*colors,center)
    y,k=upright(canvas,name,*geometry)
    upright_focus(canvas,name,y,k,*detail)
    title(canvas,84,lines,accent)
    return canvas


def posters():
    spread=opener()
    return [
        spread.crop((0,0,1080,1920)),spread.crop((1080,0,2160,1920)),
        flat_poster(NAMES[2],('Копите','на поездку'),
             ('#163D31','#315F46','#14392F','#78A563'),(.78,.48),
             (187,420,703),((44,348,1037,687),820,130,57,0)),
        flat_poster(NAMES[3],('Анна вернула','часть долга'),
             ('#412C2A','#71453D','#422D2C','#B76955'),(.26,.61),
             (196,421,687),((87,1642,1033,1793),892,94,67,0),PEACH),
        flat_poster(NAMES[4],('Весь год','в цифрах'),
             ('#10302D','#245346','#12362F','#589578'),(.76,.45),
             (192,420,696),((44,314,1036,495),864,108,58,3))
    ]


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
    with ZipFile(OUT/'simpledebt-ru-pixel8.zip','w',ZIP_STORED) as package:
        for name in NAMES:
            package.write(OUT/(name+'.png'),name+'.png')


if __name__ == '__main__':
    export()
