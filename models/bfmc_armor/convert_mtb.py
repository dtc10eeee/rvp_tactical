import math, os, re, sys, zipfile, io, shutil, glob
from PIL import Image

SRC = r"D:\ywzj\ywzj\models\BFMC模型源文件\BFMC模型源文件\护甲"
OUT = os.path.dirname(os.path.abspath(__file__))
OUT_DIR = os.path.join(OUT, "out")
MOD_ASSETS = os.path.normpath(os.path.join(OUT, "..", "..", "rvp_gadget", "assets", "rvp_gadget"))
# RGF 突击兵军服：1.7.10 BFMC Gun Pack 中 RUASS_body 复用 US_Assault 模型，仅替换此贴图
RU_TEXTURE_SRC = os.path.join(OUT, "RU_Assault_1.png")

# BFMC Model.txt Element field[4] -> SBM armor bone names / pivots (matches SBM GeoArmorRendererV2)
ARMOR_BONES = {
    0: ('armorHead', [0, 24, 0]),
    1: ('armorBody', [0, 24, 0]),
    2: ('armorLeftArm', [5, 22, 0]),
    3: ('armorRightArm', [-5, 22, 0]),
    4: ('armorLeftLeg', [2, 12, 0]),
    5: ('armorRightLeg', [-2, 12, 0]),
}

# Shapebox 8-corner order matching the tool's X[8]|Y[8]|Z[8] offset arrays:
# corners 0-3 at -y side (cyclic around x/z), 4-7 at +y side.
SIGNS = [(-1,-1,-1),(1,-1,-1),(1,-1,1),(-1,-1,1),(-1,1,-1),(1,1,-1),(1,1,1),(-1,1,1)]
FACE_CORNERS = {
    'east':  [6, 5, 2, 1],
    'west':  [4, 7, 0, 3],
    'up':    [4, 5, 7, 6],
    'down':  [3, 2, 0, 1],
    'south': [7, 6, 3, 2],
    'north': [5, 4, 1, 0],
}

def num(x): return float(x.replace(',', '.'))

def parse_mtb(path):
    z = zipfile.ZipFile(path)
    lines = z.read('Model.txt').decode('utf-8', errors='replace').splitlines()
    meta = {}
    els = []
    for l in lines:
        p = l.split('|')
        if p[0] == 'Element':
            e = p
            size = [num(e[i]) for i in (9, 10, 11)]
            pos  = [num(e[i]) for i in (15, 16, 17)]
            u0, v0 = num(e[18]), num(e[19])
            xo = [num(x) for x in e[20:28]]
            yo = [num(x) for x in e[28:36]]
            zo = [num(x) for x in e[36:44]]
            pts = []
            for i, (sx, sy, sz) in enumerate(SIGNS):
                bx = pos[0] + (size[0] if sx > 0 else 0)
                by = pos[1] + (size[1] if sy > 0 else 0)
                bz = pos[2] + (size[2] if sz > 0 else 0)
                # Tabula Shapebox offsets are per-corner expand/inset amounts along each corner's own axis.
                pts.append((bx + sx * xo[i], by + sy * yo[i], bz + sz * zo[i]))
            els.append({'size': size, 'pos': pos, 'uv': (u0, v0), 'pts': pts, 'name': e[3], 'part': int(e[4])})
        elif p[0] not in ('Group', 'Element') and len(p) > 1:
            meta[p[0]] = p[1:]
    tex = Image.open(io.BytesIO(z.read('Model.png'))).convert('RGBA')
    return meta, els, tex

def face_uv_rects(u, v, size):
    sx, sy, sz = size
    return {
        'east':  [u, v + sz, u + sz, v + sz + sy],
        'west':  [u + sz + sx, v + sz, u + 2 * sz + sx, v + sz + sy],
        'up':    [u + sz + sx, v + sz, u + sz, v],
        'down':  [u + sz + 2 * sx, v, u + sz + sx, v + sz],
        'south': [u + 2 * sz + sx, v + sz, u + 2 * sz + 2 * sx, v + sz + sy],
        'north': [u + sz, v + sz, u + sz + sx, v + sz + sy],
    }

def sub(a, b): return (a[0]-b[0], a[1]-b[1], a[2]-b[2])
def cross(a, b): return (a[1]*b[2]-a[2]*b[1], a[2]*b[0]-a[0]*b[2], a[0]*b[1]-a[1]*b[0])
def dot(a, b): return a[0]*b[0]+a[1]*b[1]+a[2]*b[2]
def add(a, b): return (a[0]+b[0], a[1]+b[1], a[2]+b[2])
def mul(a, s): return (a[0]*s, a[1]*s, a[2]*s)
def norm(a):
    l = math.sqrt(dot(a, a))
    return (0.0, 0.0, 0.0) if l < 1e-12 else (a[0]/l, a[1]/l, a[2]/l)

def y_up(p):
    # MTB/Java model space: y grows downward, feet at y=24, head top around y=-10.
    # Bedrock/OBJ: y grows upward, feet at y=0.
    return (p[0], 24.0 - p[1], p[2])

def build_raw_faces(meta, els):
    tex_w = float(meta.get('TexSizeX', ['256'])[0])
    tex_h = float(meta.get('TexSizeY', ['128'])[0])
    faces = []
    for el in els:
        rects = face_uv_rects(el['uv'][0], el['uv'][1], el['size'])
        center = (0.0, 0.0, 0.0)
        for p in el['pts']:
            center = add(center, p)
        center = mul(center, 1.0 / len(el['pts']))
        for fname, corners in FACE_CORNERS.items():
            u0, v0, u1, v1 = rects[fname]
            uv = [(u0 / tex_w, v0 / tex_h), (u1 / tex_w, v0 / tex_h),
                  (u0 / tex_w, v1 / tex_h), (u1 / tex_w, v1 / tex_h)]
            vs = [y_up(el['pts'][c]) for c in corners]
            ctr = mul(add(add(vs[0], vs[1]), add(vs[2], vs[3])), 0.25)
            faces.append({'name': fname, 'v': vs, 'uv': uv, 'center': ctr, 'box_center': y_up(center)})
    return faces

def rnd(p, n=5):
    return tuple(round(c, n) for c in p)

def build_triangles(faces):
    """Triangulate every quad, drop degenerate triangles, fix winding outward."""
    tris = []
    for f in faces:
        v = f['v']; uv = f['uv']
        outward = sub(f['center'], f['box_center'])
        for a, b, c in ((0, 2, 1), (2, 3, 1)):
            p0, p1, p2 = v[a], v[b], v[c]
            uv0, uv1, uv2 = uv[a], uv[b], uv[c]
            n = cross(sub(p1, p0), sub(p2, p0))
            if dot(n, n) < 1e-10:
                continue
            if dot(n, outward) < 0:
                p1, p2 = p2, p1
                uv1, uv2 = uv2, uv1
                n = (-n[0], -n[1], -n[2])
            tris.append({'p': [p0, p1, p2], 'uv': [uv0, uv1, uv2], 'n': norm(n)})
    return tris

def smooth_normals(tris):
    """Return per-corner normals averaged across incident faces within 60 degrees."""
    pos_map = {}
    for ti, t in enumerate(tris):
        for ci, p in enumerate(t['p']):
            pos_map.setdefault(rnd(p), []).append((ti, ci))
    cos60 = math.cos(math.radians(60.0))
    out = [[None, None, None] for _ in tris]
    for key, inc in pos_map.items():
        # cluster incident face normals: greedy merge within 60 degrees of cluster sum direction
        clusters = []  # list of [dir, [(ti,ci,n)]]
        for ti, ci in inc:
            n = tris[ti]['n']
            placed = False
            for cl in clusters:
                if dot(cl[0], n) >= cos60:
                    cl[1].append((ti, ci, n))
                    for e in cl[1]:
                        pass
                    # update representative as normalized sum
                    s = (0.0, 0.0, 0.0)
                    for _, _, en in cl[1]:
                        s = add(s, en)
                    cl[0] = norm(s)
                    placed = True
                    break
            if not placed:
                clusters.append([n, [(ti, ci, n)]])
        for rep, items in clusters:
            s = (0.0, 0.0, 0.0)
            for _, _, en in items:
                s = add(s, en)
            nn = norm(s)
            for ti, ci, _ in items:
                out[ti][ci] = nn
    return out

def build_poly_mesh(tris, normals):
    positions, normals_idx, uvs, polys = [], [], [], []
    pos_map, n_map, uv_map = {}, {}, {}
    def idx(m, arr, v, nd):
        k = rnd(v, nd)
        if k not in m:
            m[k] = len(arr)
            arr.append([round(c, nd if nd else 5) for c in v])
        return m[k]
    for ti, t in enumerate(tris):
        # SBM's armor bake maps Bedrock y-up geometry into Java's y-down model space by reflecting Y,
        # which reverses handedness; RVP mixes polyMeshCutout to a CULLED render type, so reverse the
        # vertex order here to keep outer faces front-facing in game. Normals already point outward.
        poly = []
        for ci in (0, 2, 1):
            p = idx(pos_map, positions, t['p'][ci], 5)
            n = idx(n_map, normals_idx, normals[ti][ci], 5)
            u = idx(uv_map, uvs, (t['uv'][ci][0], 1.0 - t['uv'][ci][1]), 5)
            poly.append([p, n, u])
        poly.append(poly[0])
        polys.append(poly)
    return {
        'normalized_uvs': True,
        'positions': positions,
        'normals': normals_idx,
        'uvs': uvs,
        'polys': polys,
    }

def snake_model_name(fname):
    base = os.path.splitext(os.path.basename(fname))[0]
    if base.startswith('Model'):
        base = base[5:]
    s = re.sub(r'([a-z0-9])([A-Z])', r'\1_\2', base)
    s = s.replace('__', '_').replace(' ', '_')
    s = re.sub(r'_+', '_', s).strip('_').lower()
    return s

def write_obj(path, name, tris, normals):
    pos_map, n_map, uv_map = {}, {}, {}
    positions, vnormals, uvs = [], [], []
    def idx(m, arr, v, nd, fmt):
        k = rnd(v, nd)
        if k not in m:
            m[k] = len(arr) + 1
            arr.append(fmt.format(*[round(c, 6) for c in v]))
        return m[k]
    faces = []
    for ti, t in enumerate(tris):
        vi = [idx(pos_map, positions, t['p'][ci], 5, 'v {:.6f} {:.6f} {:.6f}') for ci in range(3)]
        ni = [idx(n_map, vnormals, normals[ti][ci], 5, 'vn {:.6f} {:.6f} {:.6f}') for ci in range(3)]
        ui = [idx(uv_map, uvs, (t['uv'][ci][0], 1.0 - t['uv'][ci][1], 0.0), 5, 'vt {:.6f} {:.6f}') for ci in range(3)]
        faces.append('f ' + ' '.join(f'{vi[k]}/{ui[k]}/{ni[k]}' for k in range(3)))
    with open(path, 'w', encoding='utf-8', newline='\n') as fp:
        fp.write(f'mtllib {name}.mtl\no {name}\nusemtl {name}\n')
        fp.write('\n'.join(positions) + '\n')
        fp.write('\n'.join(uvs) + '\n')
        fp.write('\n'.join(vnormals) + '\n')
        fp.write('\n'.join(faces) + '\n')

def write_mtl(path, name):
    with open(path, 'w', encoding='utf-8', newline='\n') as fp:
        fp.write(f'newmtl {name}\nKa 1 1 1\nKd 1 1 1\nKs 0.1 0.1 0.1\nNs 10\nd 1\nillum 2\nmap_Kd {name}.png\n')

def write_bedrock_armor(path, ident, meta, tex, part_meshes):
    tw, th = tex.size
    bones = [{'name': 'bone', 'pivot': [0, 0, 0]}]
    for part in part_meshes:
        bones.append({
            'name': part['name'],
            'parent': 'bone',
            'pivot': part['pivot'],
            'poly_mesh': part['poly_mesh'],
        })
    geom = {
        'format_version': '1.12.0',
        'minecraft:geometry': [{
            'description': {
                'identifier': 'geometry.' + ident,
                'texture_width': tw,
                'texture_height': th,
                'visible_bounds_width': 3,
                'visible_bounds_height': 3.5,
                'visible_bounds_offset': [0, 1.25, 0],
            },
            'bones': bones,
        }],
    }
    import json
    with open(path, 'w', encoding='utf-8', newline='\n') as fp:
        json.dump(geom, fp, ensure_ascii=False, separators=(',', ':'))

def render_view(tris_data, tex, view='front', scale=8, W=None, H=None, pad_x=2.0, y_min=-1.0, y_max=35.0):
    tw, th = tex.size
    texpx = tex.load()
    if W is None: W = int((36 + pad_x * 2) * scale)
    if H is None: H = int((y_max - y_min) * scale)
    img = Image.new('RGB', (W, H), (245, 245, 245))
    px = img.load()
    zbuf = [[1e9] * H for _ in range(W)]
    def project(p):
        x, y, z = p
        if view == 'front':
            return (x, y, z)
        if view == 'back':
            return (-x, y, -z)
        if view == 'right':
            return (-z, y, -x)
        return (z, y, x)  # left
    for t in tris_data:
        # one triangle: p0,p1,p2 already outward-wound in y-up space.
        # choose visible cameras by normal direction: only draw faces facing the camera
        n = cross(sub(t[1], t[0]), sub(t[2], t[0]))
        if view == 'front' and n[2] >= -1e-5: continue   # camera at -Z looking +Z sees faces with normal -Z
        if view == 'back' and n[2] <= 1e-5: continue
        if view == 'right' and n[0] <= 1e-5: continue
        if view == 'left' and n[0] >= -1e-5: continue
        pts = [project(p) for p in t[:3]]
        sp = [((p[0] + 18.0 + pad_x) * scale, (y_max - p[1]) * scale, p[2]) for p in pts]
        uvs = [t[3], t[4], t[5]]
        draw_tri(px, zbuf, W, H, sp, uvs, texpx, tw, th)
    return img

def draw_tri(px, zbuf, W, H, pts, uvs, texpx, tw, th):
    (x0, y0, z0), (x1, y1, z1), (x2, y2, z2) = pts
    minx = max(0, int(math.floor(min(x0, x1, x2))))
    maxx = min(W - 1, int(math.ceil(max(x0, x1, x2))))
    miny = max(0, int(math.floor(min(y0, y1, y2))))
    maxy = min(H - 1, int(math.ceil(max(y0, y1, y2))))
    den = (y1 - y2) * (x0 - x2) + (x2 - x1) * (y0 - y2)
    if abs(den) < 1e-9:
        return
    for py in range(miny, maxy + 1):
        cy = py + 0.5
        for pxx in range(minx, maxx + 1):
            cx = pxx + 0.5
            w0 = ((y1 - y2) * (cx - x2) + (x2 - x1) * (cy - y2)) / den
            w1 = ((y2 - y0) * (cx - x2) + (x0 - x2) * (cy - y2)) / den
            w2 = 1.0 - w0 - w1
            if w0 < -0.001 or w1 < -0.001 or w2 < -0.001:
                continue
            z = w0 * z0 + w1 * z1 + w2 * z2
            if z >= zbuf[pxx][py]:
                continue
            u = w0 * uvs[0][0] + w1 * uvs[1][0] + w2 * uvs[2][0]
            v = w0 * uvs[0][1] + w1 * uvs[1][1] + w2 * uvs[2][1]
            tx = int(u * tw) % tw
            ty = int(v * th) % th
            if tx < 0: tx += tw
            if ty < 0: ty += th
            r, g, b, a = texpx[tx, ty]
            if a < 128:
                continue
            zbuf[pxx][py] = z
            px[pxx, py] = (r, g, b)

def render_preview(tris, tex, path):
    # rendered from y-up transformed triangles in MTB order; sample using y-up geometry
    data = []
    for t in tris:
        data.append([t['p'][0], t['p'][1], t['p'][2], t['uv'][0], t['uv'][1], t['uv'][2]])
    views = [render_view(data, tex, v, 14) for v in ('front', 'back', 'right')]
    w = sum(i.width for i in views) + 20
    h = max(i.height for i in views)
    sheet = Image.new('RGB', (w, h), 'white')
    x = 0
    for im in views:
        sheet.paste(im, (x, 0)); x += im.width + 10
    sheet.save(path)

def convert_one(mtb_path):
    meta, els, tex = parse_mtb(mtb_path)
    name = snake_model_name(mtb_path)
    part_meshes = []
    all_tris = []
    all_normals = []
    for part in sorted(ARMOR_BONES):
        part_els = [el for el in els if el.get('part') == part]
        if not part_els:
            continue
        faces = build_raw_faces(meta, part_els)
        tris = build_triangles(faces)
        if not tris:
            continue
        normals = smooth_normals(tris)
        pm = build_poly_mesh(tris, normals)
        bone_name, pivot = ARMOR_BONES[part]
        part_meshes.append({'name': bone_name, 'pivot': pivot, 'poly_mesh': pm})
        all_tris.extend(tris)
        all_normals.extend(normals)
    xs = [p[0] for t in all_tris for p in t['p']]
    ys = [p[1] for t in all_tris for p in t['p']]
    zs = [p[2] for t in all_tris for p in t['p']]
    bbox = (min(xs), min(ys), min(zs), max(xs), max(ys), max(zs))
    d = os.path.join(OUT_DIR, name)
    os.makedirs(d, exist_ok=True)
    write_obj(os.path.join(d, name + '.obj'), name, all_tris, all_normals)
    write_mtl(os.path.join(d, name + '.mtl'), name)
    tex.save(os.path.join(d, name + '.png'))
    write_bedrock_armor(os.path.join(d, name + '.json'), 'bfmc_' + name, meta, tex, part_meshes)
    render_preview(all_tris, tex, os.path.join(d, 'preview.png'))
    # SBM v2 TreeBedrockModel resources for the mod jar
    armor_dir = os.path.join(MOD_ASSETS, 'models', 'bedrock', 'armor')
    tex_dir = os.path.join(MOD_ASSETS, 'textures', 'bedrock', 'armor')
    os.makedirs(armor_dir, exist_ok=True)
    os.makedirs(tex_dir, exist_ok=True)
    shutil.copyfile(os.path.join(d, name + '.json'), os.path.join(armor_dir, name + '.json'))
    tex.save(os.path.join(tex_dir, name + '.png'))
    total_tris = sum(len(pm['poly_mesh']['polys']) for pm in part_meshes)
    total_verts = sum(len(pm['poly_mesh']['positions']) for pm in part_meshes)
    return name, len(els), total_tris, bbox, total_verts, [pm['name'] for pm in part_meshes]

def convert_ru_variant():
    """生成 RGF 突击兵军服用贴图与参考视图；几何复用 us_assault 的 Bedrock 模型。"""
    name = 'ru_assault'
    meta, els, _ = parse_mtb(os.path.join(SRC, 'ModelUS_Assault.mtb'))
    tex = Image.open(RU_TEXTURE_SRC).convert('RGBA')
    all_tris, all_normals = [], []
    for part in sorted(ARMOR_BONES):
        part_els = [el for el in els if el.get('part') == part]
        if not part_els:
            continue
        tris = build_triangles(build_raw_faces(meta, part_els))
        if not tris:
            continue
        normals = smooth_normals(tris)
        all_tris.extend(tris)
        all_normals.extend(normals)
    xs = [p[0] for t in all_tris for p in t['p']]
    ys = [p[1] for t in all_tris for p in t['p']]
    zs = [p[2] for t in all_tris for p in t['p']]
    bbox = (min(xs), min(ys), min(zs), max(xs), max(ys), max(zs))
    d = os.path.join(OUT_DIR, name)
    os.makedirs(d, exist_ok=True)
    write_obj(os.path.join(d, name + '.obj'), name, all_tris, all_normals)
    write_mtl(os.path.join(d, name + '.mtl'), name)
    tex.save(os.path.join(d, name + '.png'))
    render_preview(all_tris, tex, os.path.join(d, 'preview.png'))
    tex_dir = os.path.join(MOD_ASSETS, 'textures', 'bedrock', 'armor')
    os.makedirs(tex_dir, exist_ok=True)
    tex.save(os.path.join(tex_dir, name + '.png'))
    return name, len(els), len(all_tris), bbox

if __name__ == '__main__':
    files = sorted(glob.glob(os.path.join(SRC, '*.mtb')))
    print('models:', len(files))
    for f in files:
        name, ne, nt, bbox, nv, bones = convert_one(f)
        print(f'{name}: boxes={ne} tris={nt} verts={nv} bones={bones} bbox=({bbox[0]:.1f},{bbox[1]:.1f},{bbox[2]:.1f})..({bbox[3]:.1f},{bbox[4]:.1f},{bbox[5]:.1f})')
    name, ne, nt, bbox = convert_ru_variant()
    print(f'{name}: boxes={ne} tris={nt} (reuses us_assault model) bbox=({bbox[0]:.1f},{bbox[1]:.1f},{bbox[2]:.1f})..({bbox[3]:.1f},{bbox[4]:.1f},{bbox[5]:.1f})')
