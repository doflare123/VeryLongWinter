"""Build the portable Blockbench project, Java item and offline proof with Pillow."""
import base64
import json
import math
import random
from pathlib import Path
from uuid import uuid5, NAMESPACE_URL

from PIL import Image, ImageDraw, ImageColor

src = Path(__file__).resolve().parent
assets = src.parent / "src/main/resources/assets/verylongwinter"
rng = random.Random(1913)
atlas = Image.new("RGBA", (64, 64))
palette = dict(hide="#395254", spine="#693529", edge="#49281f", paper="#e8ce98",
               brass="#d69c47", label="#f2dfa9", strap="#80412d", ribbon="#ad3028",
               stud="#ffe194")
tiles = {}
for i, (name, color) in enumerate(palette.items()):
    x, y = 16 * (i % 4), 16 * (i // 4)
    tiles[name] = [(x+1)/4, (y+1)/4, (x+15)/4, (y+15)/4]
    for v in range(16):
        for u in range(16):
            light = rng.randint(-8, 8)
            if name == "paper" and u in (3, 6, 8, 12):
                light -= 42
            if name == "brass":
                light += (8-v)*4
            if name == "hide" and (u in (2, 13) or v in (2, 13)):
                light -= 18
            atlas.putpixel((x+u, y+v), tuple(max(0, min(255, c+light)) for c in ImageColor.getrgb(color)))
    if name == "label":
        pen = ImageDraw.Draw(atlas)
        pen.rectangle((x+2,y+2,x+13,y+13), outline="#ab7743")
        for v, end in [(5,11),(7,10),(10,8)]:
            pen.line((x+4,y+v,x+end,y+v), fill="#634232", width=1)

parts = [
    ("leaves", (3,1.9,6.85), (12.65,14.1,9.15), "paper"),
    ("back", (2.8,1.5,6.35), (13,14.5,6.85), "hide"),
    ("cover", (2.8,1.5,9.15), (13,14.5,9.65), "hide"),
    ("binding", (2.45,1.45,6.25), (4.15,14.55,9.75), "spine"),
    ("hinge", (4.15,1.5,9.15), (4.48,14.5,9.72), "edge"),
    ("title plate", (5.6,9,9.65), (10.95,12.65,9.76), "label"),
    ("leather closure", (9.9,5.7,9.65), (13.25,7.55,9.96), "strap"),
    ("fold", (13,5.7,6.3), (13.25,7.55,9.65), "strap"),
    ("back strap", (10,5.7,6.1), (13,7.55,6.35), "strap"),
    ("buckle", (10.15,5.85,9.96), (11.65,7.4,10.15), "brass"),
    ("pin", (10.6,6.3,10.15), (11.2,6.95,10.3), "stud"),
    ("silk", (6.2,.25,8.35), (7.4,2,8.51), "ribbon")
]
for i, y in enumerate((2.55, 12.85)):
    parts.append((f"band {i}",(2.36,y,6.15),(4.2,y+.55,9.85),"brass"))
for i, y in enumerate((1.45,13.3)):
    parts.append((f"corner {i}",(11.7,y,9.1),(13.07,y+1.25,9.8),"brass"))


def uid(key):
    return str(uuid5(NAMESPACE_URL, "verylongwinter/notebook/" + key))


def save(file, obj):
    file.write_text(json.dumps(obj, indent=2, allow_nan=False)+"\n", encoding="utf8")
    assert json.loads(file.read_text()) == obj


atlas.save(src / "notebook.png")
png = (src / "notebook.png").read_bytes()
(assets / "textures/item/notebook.png").write_bytes(png)
elements, cubes = [], []
for name, lo, hi, material in parts:
    assert all(a < b for a,b in zip(lo,hi))
    uv = tiles[material]
    assert all(0 <= n <= 16 for n in uv)
    faces = {d: dict(texture="#0", uv=uv) for d in "east west up down north south".split()}
    cube = {"name":name, "from":list(lo), "to":list(hi), "faces":faces}
    elements.append(cube)
    cubes.append(dict(cube, type="cube", box_uv=False, origin=[8,8,8], uuid=uid(name),
                      faces={d:dict(face,texture=0) for d,face in faces.items()}))
ids = [c["uuid"] for c in cubes]
assert len(set(ids+[uid("atlas")])) == len(ids)+1


def pose(rotation, scale, translation=None):
    return dict(rotation=rotation, scale=[scale]*3, translation=translation or [0,0,0])


display = dict(gui=pose([14,-24,-8],1.02), ground=pose([90,0,0],.55,[0,1,0]),
               fixed=pose([0,180,0],1), head=pose([0,180,0],1,[0,13,0]))
for hand in ("righthand","lefthand"):
    display["firstperson_"+hand] = pose([12,-32,7],.78,[1,1,0])
    display["thirdperson_"+hand] = pose([0,85,0],.55,[0,2,1])
save(assets / "models/item/notebook.json",dict(parent="minecraft:block/block",display=display,
     textures={"0":"verylongwinter:item/notebook","particle":"#0"},elements=elements))
save(src / "notebook.bbmodel",dict(meta=dict(format_version="4.10",model_format="java_block",box_uv=False),
     name="notebook",resolution=dict(width=64,height=64),elements=cubes,outliner=ids,animations=[],display=display,
     textures=[dict(uuid=uid("atlas"),name="notebook.png",id="0",width=64,height=64,uv_width=16,uv_height=16,
                    source="data:image/png;base64,"+base64.b64encode(png).decode())]))

# Orthographic proof with per-pixel depth, including the edges of overlapping fittings.
def render(yaw, pitch, size):
    out = Image.new("RGB",(size,size),"#222932")
    depth = [-100.]*(size*size)
    c,s = math.cos(math.radians(yaw)),math.sin(math.radians(yaw))
    p,q = math.cos(math.radians(pitch)),math.sin(math.radians(pitch))
    def project(x,y,z):
        x,y,z = x-8,y-7.6,z-8
        u,w = x*c+z*s,z*c-x*s
        return (size*(.5+u/16),size*(.5-(y*p-w*q)/16),y*q+w*p)
    for _,a,b,mat in parts:
        for axis, direction, shade in [(2,c,1),(0,-s,.75),(1,q,1.08)]:
            if abs(direction)<1e-6:
                continue
            h,v = [(2,1),(0,2),(0,1)][axis]
            origin = list(a)
            origin[axis] = b[axis] if direction>0 else a[axis]
            origin[v] = b[v] if v==1 else a[v]
            x,y,z = project(*origin)
            def delta(i):
                end = origin.copy()
                end[i] = a[i] if origin[i]==b[i] else b[i]
                return tuple(t-r for t,r in zip(project(*end),(x,y,z)))
            dx,dy,dz = delta(h)
            ex,ey,ez = delta(v)
            det = dx*ey-dy*ex
            if abs(det)<1e-6:
                continue
            def span(t,d,e):
                limits = [t,t+d,t+e,t+d+e]
                return range(max(0,int(min(limits))),min(size,int(max(limits))+1))
            for j in span(y,dy,ey):
                for i in span(x,dx,ex):
                    u = ((i+.5-x)*ey-(j+.5-y)*ex)/det
                    v0 = ((j+.5-y)*dx-(i+.5-x)*dy)/det
                    d = z+u*dz+v0*ez
                    if 0<=u<1 and 0<=v0<1 and d>depth[j*size+i]:
                        depth[j*size+i] = d
                        tx,ty = tiles[mat][:2]
                        rgb = atlas.getpixel((int(tx*4+14*u),int(ty*4+14*v0)))[:3]
                        out.putpixel((i,j),tuple(min(255,int(k*shade)) for k in rgb))
    return out


proof = Image.new("RGB",(825,280),"#222932")
for x,yaw,pitch,size in [(0,0,0,280),(280,-31,19,280),(550,-90,0,280)]:
    proof.paste(render(yaw,pitch,size),(x,0))
proof.paste(render(-24,14,16).resize((80,80),Image.Resampling.NEAREST),(737,100))
proof.save(src / "notebook-preview.png")
