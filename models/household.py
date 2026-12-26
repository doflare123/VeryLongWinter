"""Furniture and props of the family home. Run with Pillow from the repository root."""
from pathlib import Path
import math, json, base64, random
from uuid import uuid5,NAMESPACE_URL
from PIL import Image,ImageColor,ImageDraw
src = Path(__file__).resolve().parent
assets = src.parent / "src/main/resources/assets/verylongwinter"
atlas=Image.new("RGBA",(64,64))
tiles={}
rng=random.Random(1839)
palette=dict(oak="81472d",dark="382727",gold="d6a652",face="d59c69",
             red="922e26",cloth="465450",paper="dfcda0",ink="413e38",
             felt="66594b",fur="aa8963",broth="b45c23",leaf="829042",
             pages="f0dda9",print="c3b698",blue="364964",rye="88502b")
for i,(k,h) in enumerate(palette.items()):
    x,y=i%4*16,i//4*16
    tiles[k]=[(x+1)/4,(y+1)/4,(x+15)/4,(y+15)/4]
    for v in range(16):
        for u in range(16):
            light=rng.randint(-9,9)
            if k in ('pages','print') and v%2==1 and 2<u<13 and rng.random()<.78:
                if k=='pages' or u!=8: light-=90
            atlas.putpixel((x+u,y+v),tuple(c+light for c in ImageColor.getrgb('#'+h)))
models={}
def part(mat,x,y,z,w,h,d):
    parts.append((mat+str(len(parts)),(x,y,z),(x+w,y+h,z+d),mat))
for model in ['papers','closed']:
    parts=models[model]=[]
    part('print',1,0,1,13,.22,14)
    for i,c in enumerate(['red','blue']):
        part(c,1,i*1.1+.23,8,7,1.1,7)
        part('paper',1.2,i*1.1+.4,8.2,6.6,.7,6.9)
    part('gold',3,2.44,10,3,.04,1)
    part('cloth',3,.24,1,12,.3,6)
    if model=='papers':
        for x in [3,9]:part('pages',x+.1,.54,1.1,5.8,.22,5.8)
        part('red',6,.8,3,7,.28,.3)
    else:
        part('paper',9,.54,1,6,.45,6)
        part('cloth',9,1,1,6,.14,6)
    part('ink',12,.25,10,2,2,2)
    part('gold',12.25,2.25,10.25,1.5,.4,1.5)
parts=models['icons']=[]
part('oak',0,0,0,16,1,5)
part('paper',0,1,0,16,.22,5.1)
for x in [1,8]:
    part('dark',x,1.22,0,7,11,1)
    part('gold',x+.45,1.6,1,6.1,10.2,.3)
    part('red' if x==1 else 'blue',x+1,2,1.3,5,9,.2)
    part('gold',x+1.5,6.5,1.5,4,4,.2)
    part('dark',x+2,6.1,1.7,3,3.8,.2)
    part('face',x+2.55,7,1.9,1.9,2.1,.2)
    part('cloth',x+1.5,2,1.6,4,4,.2)
    part('gold',x+3.3,2.5,1.8,.4,3,.1)
    part('gold',x+2.6,4.35,1.8,1.8,.35,.1)
parts=models['clock']=[]
part('dark',4,0,0,8,15,2)
part('oak',3,6,0,10,9,3)
part('dark',2,15,0,12,1,4)
part('gold',4,6.5,3,8,8,.25)
part('paper',4.4,6.9,3.25,7.2,7.2,.2)
for i in range(12):
    a=math.pi*i/6
    part('dark',7.8+3*math.sin(a),10.3+3*math.cos(a),3.45,.4,.4,.2)
part('dark',7.75,10,3.6,.5,3,.2)
part('ink',6,10,3.7,2.2,.5,.2)
part('gold',7.8,2,2,.4,4,.5)
part('gold',6.8,1,2,2.4,2.4,.75)
parts=models['soup']=[]
part('dark',4,0,5,6,1,6)
part('oak',3,1,4,8,2.5,8)
part('broth',3.4,3.5,4.4,7.2,.1,7.2)
for i in range(10):
    part('leaf' if i%2 else 'paper',4+rng.random()*5,3.6,5+rng.random()*5,1,.08,.6)
part('rye',12,0,6,3,1.8,5)
part('fur',12.2,1.8,6.25,2.6,.1,4.5)
part('oak',2,0,2,9,.35,1)
parts=models['coat']=[]
part('oak',1,14,0,14,1,2)
part('cloth',4,0,1,8,13,3)
part('fur',4,11,1,8,2,3.5)
for x in [2,12]:part('cloth',x,3,1,2,9,2)
part('dark',4,5,4,8,1,.25)
for model in ['boots','turned']:
    parts=models[model]=[]
    for x in [3,9]:
        part('felt',x,0,4,4,3,8)
        part('dark',x,0,4,4,.6,8)
        z=4 if model=='boots' else 8
        part('felt',x,3,z,4,6,4)
        part('fur',x,9,z,4,1,4)
        part('dark',x+.5,10,z+.5,3,.1,3)
for model,parts in models.items():


    for folder in ["textures/block","models/block","blockstates"]:
        (assets/folder).mkdir(exist_ok=True,parents=True)
    def uid(key):
        return str(uuid5(NAMESPACE_URL, f"verylongwinter/{model}/" + key))


    def save(file, obj):
        file.write_text(json.dumps(obj, indent=2, allow_nan=False)+"\n", encoding="utf8")
        assert json.loads(file.read_text()) == obj


    atlas.save(src / "household.png")
    png = (src / "household.png").read_bytes()
    (assets / "textures/block/household.png").write_bytes(png)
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
         textures={"0":"verylongwinter:block/household","particle":"#0"},elements=elements))
    save(src / f"{model}.bbmodel",dict(meta=dict(format_version="4.10",model_format="java_block",box_uv=False),
         name=model,resolution=dict(width=64,height=64),elements=cubes,outliner=ids,animations=[],
         textures=[dict(uuid=uid("atlas"),name="household.png",id="0",width=64,height=64,uv_width=16,uv_height=16,
                        source="data:image/png;base64,"+base64.b64encode(png).decode())]))

    # Orthographic proof with per-pixel depth, including the edges of overlapping fittings.
    def render(yaw, pitch, size):
        out = Image.new("RGB",(size,size),"#222932")
        depth = [-100.]*(size*size)
        c,s = math.cos(math.radians(yaw)),math.sin(math.radians(yaw))
        p,q = math.cos(math.radians(pitch)),math.sin(math.radians(pitch))
        def project(x,y,z):
            x,y,z = x-8,y-6,z-8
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
    for x,yaw,pitch,size in [(0,0,0,280),(280,-31,34,280),(550,-90,0,280)]:
        proof.paste(render(yaw,pitch,size),(x,0))
    proof.paste(render(-24,14,16).resize((80,80),Image.Resampling.NEAREST),(737,100))
    proof.save(src / f"{model}-preview.png")
