"""Render transparent settings assets: blender --factory-startup -b -P render_settings.py."""
import math
from pathlib import Path
import bpy
from mathutils import Vector

OUT = Path(__file__).resolve().parents[1] / 'settings'
pi = math.pi

def material(name, rgb, metal, rough, transmission=0):
    mat = bpy.data.materials.new(name)
    mat.use_nodes = True
    bs = next(n for n in mat.node_tree.nodes if n.type == 'BSDF_PRINCIPLED').inputs
    for key, val in [('Base Color', (*rgb, 1)), ('Metallic', metal), ('Roughness', rough),
                     ('Transmission Weight', transmission), ('Coat Weight', .35)]:
        bs[key].default_value = val
    return mat

jade = material('Cast jade', (.022,.63,.26), .32,.19,.28)
clear = material('Sea glass', (.49,.97,.81), .12,.16,.52)
chrome = material('Satin titanium', (.62,.74,.70), .82,.22)
graphite = material('Graphite enamel', (.023,.046,.048), .62,.25)
pearl = material('Opal', (.86,.99,.91), .26,.19)

def finish(o, mat, bevel=0):
    o.data.materials.append(mat)
    for f in o.data.polygons: f.use_smooth = True
    if bevel:
        m=o.modifiers.new('Machined edge','BEVEL'); m.width=bevel; m.segments=5
        o.modifiers.new('Face normals','WEIGHTED_NORMAL')
    return o

def box(loc, dims, radius, mat):
    bpy.ops.mesh.primitive_cube_add(size=1,location=loc); o=bpy.context.object
    o.dimensions=dims; bpy.ops.object.transform_apply(location=False,rotation=False,scale=True)
    return finish(o,mat,radius)

def disk(x,y,z,r,depth,mat):
    bpy.ops.mesh.primitive_cylinder_add(vertices=96,radius=r,depth=depth,location=(x,y,z),rotation=(pi/2,0,0))
    return finish(bpy.context.object,mat,.035)

def line(points, radius, mat):
    c=bpy.data.curves.new('Profile','CURVE'); c.dimensions='3D'; c.bevel_depth=radius; c.bevel_resolution=5; c.use_fill_caps=True
    s=c.splines.new('POLY');s.points.add(len(points)-1)
    for p,pos in zip(s.points,points): p.co=(*pos,1)
    o=bpy.data.objects.new('Inlay',c);bpy.context.collection.objects.link(o);o.data.materials.append(mat)

def ring(x,y,z,r,thick,mat):
    line([(x+r*math.cos(a*pi/64),y,z+r*math.sin(a*pi/64)) for a in range(129)],thick,mat)

def theme():
    # A mechanical day/night dial, with a pearl crescent inlaid on its face.
    disk(0,0,0,1,.50,clear);disk(0,-.22,0,.94,.27,chrome);disk(0,-.37,0,.89,.13,graphite)
    ring(0,-.44,0,.80,.018,jade)
    for i in range(12):
        a=i*pi/6;line([(r*math.cos(a),-.45,r*math.sin(a)) for r in (.69,.75)],.014,chrome)
    # Circular arcs joined at their intersections form a smooth crescent.
    r=.49; dx=.22; dz=.14; d=math.hypot(dx,dz); mid=math.atan2(dz,dx); ang=math.acos(d/(2*r))
    def arc(cx,cz,a,b):return [(cx+r*math.cos(a+(b-a)*i/64),cz+r*math.sin(a+(b-a)*i/64)) for i in range(65)]
    pts=arc(0,0,mid+ang,mid+2*pi-ang)+arc(dx,dz,mid+pi+ang,mid+pi-ang)[1:-1]
    c=bpy.data.curves.new('Pearl crescent','CURVE');c.dimensions='2D';c.fill_mode='BOTH';c.extrude=.035;c.bevel_depth=.018;c.bevel_resolution=4
    s=c.splines.new('POLY');s.points.add(len(pts)-1);s.use_cyclic_u=True
    for p,(x,z) in zip(s.points,pts):p.co=(x,z,0,1)
    o=bpy.data.objects.new('Moon',c);bpy.context.collection.objects.link(o);o.rotation_euler.x=pi/2;o.location.y=-.47;c.materials.append(pearl)
    disk(.30,-.49,.28,.065,.06,jade)

def currency():
    for x,y,z,r,mat in [(-.50,.32,-.14,.69,chrome),(.20,-.12,0,.91,jade)]:
        disk(x,y,z,r,.28,mat);disk(x,y-.15,z,r*.85,.07,mat);ring(x,y-.193,z,r*.76,.021,pearl)
        for i in range(52):
            a=i*2*pi/52;px=x+r*math.cos(a);pz=z+r*math.sin(a)
            line([(px,y-.066,pz),(px,y+.066,pz)],.012,chrome)
    # Embossed ruble, built from geometry to avoid system font dependencies.
    y=-.35; line([(-.01,y,-.39),(-.01,y,.40),(.27,y,.40)]+[(.27+.21*math.sin(t*pi/32),y,.19+.21*math.cos(t*pi/32)) for t in range(1,33)]+[(-.15,y,-.02)],.052,pearl)
    line([(-.15,y,-.19),(.34,y,-.19)],.047,pearl)

def backup():
    for x,y,z,mat in [(-.12,.28,.10,clear),(0,-.03,0,chrome),(.10,-.29,-.07,graphite)]:box((x,y,z),(1.76,.31,1.37),.14,mat)
    # Raised green upload arrow above the activity strip of a pocket drive.
    line([(.14,-.50,-.17),(.14,-.50,.37)],.076,jade)
    line([(-.14,-.50,.10),(.14,-.50,.39),(.42,-.50,.10)],.073,jade)
    box((-.37,-.458,-.49),(.37,.04,.051),.019,clear);disk(.65,-.46,-.49,.038,.035,jade)

def lock():
    pts=[(-.46,0,.12),(-.46,0,.60)]+[(.46*math.cos(pi-i*pi/64),0,.60+.46*math.sin(pi-i*pi/64)) for i in range(1,65)]+[(.46,0,.12)]
    line(pts,.122,chrome);box((0,.03,-.21),(1.55,.56,1.10),.18,clear);box((0,-.20,-.21),(1.48,.30,1.01),.14,jade)
    disk(0,-.37,-.12,.135,.05,graphite); box((0,-.39,-.27),(.084,.054,.24),.025,graphite)

def render(name,model):
    bpy.ops.object.select_all(action='SELECT');bpy.ops.object.delete(use_global=False);model()
    scene=bpy.context.scene;scene.render.engine='CYCLES';scene.cycles.samples=32;scene.cycles.use_denoising=True
    scene.world.color=(.42,.42,.42);scene.render.film_transparent=True
    def aim(o,target):o.rotation_euler=(Vector(target)-o.location).to_track_quat('-Z','Y').to_euler()
    for loc,size,power in [((-3,-4,5),4,390),((4,-1,4),2.8,420),((0,3,2),2,500),((-2,-4,-1),2,85)]:
        bpy.ops.object.light_add(type='AREA',location=loc);o=bpy.context.object;o.data.energy=power;o.data.shape='DISK';o.data.size=size;aim(o,(0,0,0))
    bpy.ops.object.camera_add(location=(3,-7,2.7));cam=bpy.context.object;aim(cam,(0,0,.04));cam.data.type='ORTHO';cam.data.ortho_scale=2.72;scene.camera=cam
    scene.render.resolution_x=384;scene.render.resolution_y=320;scene.render.resolution_percentage=100
    scene.render.image_settings.file_format='PNG';scene.render.image_settings.color_mode='RGBA';scene.render.filepath=str(OUT/(name+'.png'));bpy.ops.render.render(write_still=True)

for name,model in [('theme',theme),('currency',currency),('backup',backup),('lock',lock)]:render(name,model)
