"""Build the portable Blockbench project, Java block models and offline proof with Pillow."""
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
palette = dict(board="#95643e", rail="#673e28", end="#805334", peg="#4b3023")
tiles = {}
for i, (name,color) in enumerate(palette.items()):
    x = i*16
    tiles[name]=[(x+1)/4,.25,(x+15)/4,3.75]
    for v in range(16):
        grain = rng.randint(-13,10)
        for u in range(16):
            light = grain+rng.randint(-6,6)+(13 if v==1 else 0)
            atlas.putpixel((x+u,v),tuple(c+light for c in ImageColor.getrgb(color)))

parts = [
    ("plank A",(0,6,3),(16,8,7.96),"board"),
    ("plank B",(0,6,8.04),(16,8,13),"board"),
    ("stretcher",(0,2,7),(16,4,9),"rail")]
for x in [2,12]:
    parts.append((f"trestle {x}",(x,1,4),(x+2,6,12),"end"))
    for z in [4,10]:
        parts.append((f"foot {x} {z}",(x,0,z),(x+2,1,z+2),"rail"))
        parts.append((f"peg {x} {z}",(x+.5,8,z+.5),(x+1.5,8.03,z+1.5),"peg"))

bench = parts
table = [
    ("top",(0,14,0),(16,16,16),"board"),
    ("front apron",(0,11,2),(16,14,3),"end"),
    ("rear apron",(0,11,13),(16,14,14),"end"),
    ("rail",(0,3,7),(16,5,9),"rail")]
for z in [2,11]:
    table.append((f"leg {z}",(6,0,z),(9,14,z+3),"rail"))
table.append(("brace",(6,3,5),(9,5,11),"end"))

for model, parts in [("bench",bench),("table",table)]:
    for folder in ["textures/block","models/block","blockstates"]:
        (assets/folder).mkdir(exist_ok=True,parents=True)
    def uid(key):
        return str(uuid5(NAMESPACE_URL, f"verylongwinter/{model}/" + key))


    def save(file, obj):
        file.write_text(json.dumps(obj, indent=2, allow_nan=False)+"\n", encoding="utf8")
        assert json.loads(file.read_text()) == obj


    atlas.save(src / "bench.png")
    png = (src / "bench.png").read_bytes()
    (assets / "textures/block/bench.png").write_bytes(png)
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


    save(assets / f"blockstates/{model}.json",{"variants":{"":{"model":f"verylongwinter:block/{model}"}}})
    save(assets / f"models/block/{model}.json",dict(parent="minecraft:block/block",
         textures={"0":"verylongwinter:block/bench","particle":"#0"},elements=elements))
    save(src / f"{model}.bbmodel",dict(meta=dict(format_version="4.10",model_format="java_block",box_uv=False),
         name=model,resolution=dict(width=64,height=64),elements=cubes,outliner=ids,animations=[],
         textures=[dict(uuid=uid("atlas"),name="bench.png",id="0",width=64,height=64,uv_width=16,uv_height=16,
                        source="data:image/png;base64,"+base64.b64encode(png).decode())]))

    # Orthographic proof with per-pixel depth, including the edges of overlapping fittings.
    def render(yaw, pitch, size):
        out = Image.new("RGB",(size,size),"#222932")
        depth = [-100.]*(size*size)
        c,s = math.cos(math.radians(yaw)),math.sin(math.radians(yaw))
        p,q = math.cos(math.radians(pitch)),math.sin(math.radians(pitch))
        def project(x,y,z):
            x,y,z = x-8,y-(4 if model=="bench" else 8),z-8
            u,w = x*c+z*s,z*c-x*s
            return (size*(.5+u/21),size*(.5-(y*p-w*q)/21),y*q+w*p)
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
    proof.save(src / f"{model}-preview.png")
