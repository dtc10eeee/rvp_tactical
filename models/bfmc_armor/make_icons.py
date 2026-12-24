import os, sys, json
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import convert_mtb as c
from PIL import Image

ICON_DIR = os.path.join(c.MOD_ASSETS, 'textures', 'item')
MODEL_DIR = os.path.join(c.MOD_ASSETS, 'models', 'item')
os.makedirs(ICON_DIR, exist_ok=True)
os.makedirs(MODEL_DIR, exist_ok=True)


def render_icon(tris, tex):
    scale = 4
    pad = 2.0
    w = int((36 + pad * 2) * scale)
    h = int(36 * scale)
    tw, th = tex.size
    texpx = tex.load()
    img = Image.new('RGBA', (w, h), (0, 0, 0, 0))
    px = img.load()
    zbuf = [[1e9] * h for _ in range(w)]
    for t in tris:
        p0, p1, p2 = t['p']
        n = c.cross(c.sub(p1, p0), c.sub(p2, p0))
        if n[2] >= -1e-5:
            continue  # camera at -Z looking +Z
        sp = [((p[0] + 18.0 + pad) * scale, (35.0 - p[1]) * scale, p[2]) for p in (p0, p1, p2)]
        uvs = t['uv']
        # pure-python scanline with alpha output
        (x0, y0, z0), (x1, y1, z1), (x2, y2, z2) = sp
        minx = max(0, int((min(x0, x1, x2)) // 1))
        maxx = min(w - 1, int((max(x0, x1, x2)) // 1) + 1)
        miny = max(0, int((min(y0, y1, y2)) // 1))
        maxy = min(h - 1, int((max(y0, y1, y2)) // 1) + 1)
        den = (y1 - y2) * (x0 - x2) + (x2 - x1) * (y0 - y2)
        if abs(den) < 1e-9:
            continue
        for py in range(miny, maxy + 1):
            cy = py + 0.5
            for pxx in range(minx, maxx + 1):
                cx = pxx + 0.5
                w0 = ((y1 - y2) * (cx - x2) + (x2 - x1) * (cy - y2)) / den
                w1 = ((y2 - y0) * (cx - x2) + (x0 - x2) * (cy - y2)) / den
                w2 = 1.0 - w0 - w1
                if w0 < -0.002 or w1 < -0.002 or w2 < -0.002:
                    continue
                z = w0 * z0 + w1 * z1 + w2 * z2
                if z >= zbuf[pxx][py]:
                    continue
                u = w0 * uvs[0][0] + w1 * uvs[1][0] + w2 * uvs[2][0]
                v = w0 * uvs[0][1] + w1 * uvs[1][1] + w2 * uvs[2][1]
                tx = int(u * tw) % tw
                ty = int(v * th) % th
                r, g, b, a = texpx[tx, ty]
                if a < 128:
                    continue
                zbuf[pxx][py] = z
                px[pxx, py] = (r, g, b, 255)
    bbox = img.getbbox()
    if not bbox:
        return img.resize((64, 64), Image.LANCZOS)
    crop = img.crop(bbox)
    target = 56
    ratio = min(target / crop.width, target / crop.height)
    nw, nh = max(1, round(crop.width * ratio)), max(1, round(crop.height * ratio))
    crop = crop.resize((nw, nh), Image.LANCZOS)
    canvas = Image.new('RGBA', (64, 64), (0, 0, 0, 0))
    canvas.paste(crop, ((64 - nw) // 2, (64 - nh) // 2), crop)
    return canvas


def build_tris(meta, els):
    tris = []
    for part in sorted(c.ARMOR_BONES):
        part_els = [el for el in els if el.get('part') == part]
        if part_els:
            tris.extend(c.build_triangles(c.build_raw_faces(meta, part_els)))
    return tris


def write_icon(name, tris, tex):
    icon = render_icon(tris, tex)
    icon.save(os.path.join(ICON_DIR, 'armor_' + name + '.png'))
    model = {
        'parent': 'item/generated',
        'textures': {'layer0': 'rvp_gadget:item/armor_' + name},
    }
    with open(os.path.join(MODEL_DIR, 'armor_' + name + '.json'), 'w', encoding='utf-8', newline='\n') as fp:
        json.dump(model, fp, ensure_ascii=False, indent=2)
    print('icon', name, icon.size)


def main():
    src = c.SRC
    for f in sorted(os.listdir(src)):
        if not f.endswith('.mtb'):
            continue
        p = os.path.join(src, f)
        meta, els, tex = c.parse_mtb(p)
        write_icon(c.snake_model_name(f), build_tris(meta, els), tex)
    # RGF 突击兵军服复用 US_Assault 模型，仅换 RU 贴图
    ru_meta, ru_els, _ = c.parse_mtb(os.path.join(src, 'ModelUS_Assault.mtb'))
    write_icon('ru_assault', build_tris(ru_meta, ru_els), Image.open(c.RU_TEXTURE_SRC).convert('RGBA'))


if __name__ == '__main__':
    main()
