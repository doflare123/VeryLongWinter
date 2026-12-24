"""Run with Python and Pillow from the repository root."""
import base64
import json
from pathlib import Path
from uuid import uuid5, NAMESPACE_URL
from PIL import Image, ImageDraw

root = Path("src/main/resources/assets/verylongwinter")
source = Path(__file__).parent
name = "kerosene_flask"
def uid(part):
    return str(uuid5(NAMESPACE_URL, "verylongwinter/flask/" + part))

def save(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2, ensure_ascii=False) + "\n", encoding="utf8")

colors = ["#383434", "#737874", "#a9aa97", "#635344", "#aa6b34", "#d5964c", "#e4c283", "#43372d"]
texture = Image.new("RGBA", (16, 16))
draw = ImageDraw.Draw(texture)
for i, color in enumerate(colors):
    draw.rectangle((2*i, 0, 2*i+1, 15), fill=color)
texture.save(source / (name+".png"))
runtime = root / "textures/item/kerosene_flask.png"
runtime.parent.mkdir(parents=True, exist_ok=True)
texture.save(runtime)

parts = [
    ("tin", (4,2,6), (12,11,10), 1),
    ("foot", (3.8,1.5,5.8), (12.2,2.4,10.2), 0),
    ("shoulder", (5,11,6.5), (11,12,9.5), 2),
    ("neck", (6.6,12,6.8), (9.4,14,9.2), 0),
    ("stopper", (6.3,13.6,6.5), (9.7,15,9.5), 4),
    ("leather", (3.8,3,5.8), (12.2,9,10.2), 3),
    ("strap", (3.6,7.8,5.6), (12.4,8.8,10.4), 7),
    ("clasp", (7,6,5.45), (9,9,5.7), 5),
    ("rivet", (7.5,7,5.3), (8.5,8,5.5), 6),
    ("seam", (4.4,3.3,5.65), (4.8,7.8,5.8), 4),
    ("rim", (3.8,10,5.8), (12.2,11,10.2), 2)
]
elements, cubes = [], []
for part, a, b, color in parts:
    faces = {}
    for direction in ("north","south","west","east","up","down"):
        i = color
        uv = [2*i+.25, 1, 2*i+1.75, 15]
        assert all(0 <= v <= 16 for v in uv)
        faces[direction] = dict(texture="#0", uv=uv)
    cube = {"name":part, "from":a, "to":b, "faces":faces}
    elements.append(cube)
    cubes.append(dict(cube, type="cube", uuid=uid(part), origin=[8,8,8], box_uv=False,
                      faces={d:dict(face, texture=0) for d,face in faces.items()}))
save(root / "models/item/kerosene_flask.json", dict(parent="minecraft:block/block",
     textures={"0":"verylongwinter:item/kerosene_flask", "particle":"#0"}, elements=elements))
ids = [c["uuid"] for c in cubes]
assert len(set(ids+[uid("texture")])) == len(ids)+1
save(source / "kerosene_flask.bbmodel", dict(meta=dict(format_version="4.10", model_format="java_block",
     box_uv=False), name=name, resolution=dict(width=16,height=16), elements=cubes, outliner=ids,
     textures=[dict(uuid=uid("texture"),name=name+".png",id="0",width=16,height=16,uv_width=16,uv_height=16,
                    source="data:image/png;base64,"+base64.b64encode(runtime.read_bytes()).decode())]))
preview = Image.new("RGB",(384,224),"#212630")
draw = ImageDraw.Draw(preview)
for index, (axis, depth) in enumerate([(0,2),(2,0)]):
    for part,a,b,color in sorted(parts, key=lambda p:-p[1][depth]):
        x = 96+192*index
        draw.rectangle((x+12*(a[axis]-8),208-12*b[1],x+12*(b[axis]-8),208-12*a[1]),fill=colors[color])
preview.save(source / "preview.png")
