"""
Builds app/src/main/assets/anatomy.bin from BodyParts3D meshes.

BodyParts3D, (c) The Database Center for Life Science, licensed under CC Attribution 4.0 International.
The meshes are simplified, trimmed and given bone weights here; the abs and lats, which the data set does
not include, are shaped onto the body surface.

Usage: python make_anatomy.py <folder holding obj/, pick.py, index.tsv and the parts tables> <output file>
"""
import collections, heapq, math, os, struct, sys

SOURCE, OUT = sys.argv[1], sys.argv[2]
os.chdir(SOURCE)
exec(open('pick.py').read())

# ---------- small vector helpers ----------
def add(a, b): return (a[0] + b[0], a[1] + b[1], a[2] + b[2])
def sub(a, b): return (a[0] - b[0], a[1] - b[1], a[2] - b[2])
def mul(a, k): return (a[0] * k, a[1] * k, a[2] * k)
def dot(a, b): return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]
def cross(a, b): return (a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])
def length(a): return math.sqrt(dot(a, a))
def unit(a):
    n = length(a)
    return (0.0, 1.0, 0.0) if n < 1e-9 else mul(a, 1 / n)
def mean(points): return mul((sum(p[0] for p in points), sum(p[1] for p in points), sum(p[2] for p in points)), 1 / len(points))
def clamp(x, a=0.0, b=1.0): return max(a, min(b, x))
def smooth(x):
    x = clamp(x)
    return x * x * (3 - 2 * x)

# ---------- reading ----------
def read(name):
    """One OBJ as (points, triangles), turned into x = the body's left, y = up, z = front (millimetres)."""
    points, faces = [], []
    with open('obj/%s.obj' % name, encoding='latin-1') as f:
        for line in f:
            if line.startswith('v '):
                _, x, y, z = line.split()[:4]
                points.append((float(x), float(z), -float(y)))
            elif line.startswith('f '):
                ids = [int(w.split('/')[0]) - 1 for w in line.split()[1:]]
                for i in range(1, len(ids) - 1):
                    faces.append((ids[0], ids[i], ids[i + 1]))
    return points, faces

def load(muscle):
    points, faces = [], []
    for element in chosen[muscle][1]:
        p, f = read(element)
        n = len(points)
        points += p
        faces += [(a + n, b + n, c + n) for a, b, c in f]
    return points, faces

def normals(points, faces):
    total = [[0.0, 0.0, 0.0] for _ in points]
    volume = 0.0
    for a, b, c in faces:
        n = cross(sub(points[b], points[a]), sub(points[c], points[a]))
        volume += dot(points[a], n)
        for i in (a, b, c):
            total[i][0] += n[0]; total[i][1] += n[1]; total[i][2] += n[2]
    flip = -1 if volume < 0 else 1
    return [unit(mul(n, flip)) for n in total]

def cluster(points, norms, faces, cell):
    """Merges points that fall in the same little box (and face the same way), which thins the mesh."""
    key_of, groups, remap = {}, [], []
    for p, n in zip(points, norms):
        axis = max(range(3), key=lambda i: abs(n[i]))
        key = (int(p[0] // cell), int(p[1] // cell), int(p[2] // cell), axis, n[axis] > 0)
        if key not in key_of:
            key_of[key] = len(groups)
            groups.append([])
        groups[key_of[key]].append(len(remap))
        remap.append(key_of[key])
    new_points = [mean([points[i] for i in g]) for g in groups]
    new_norms = [unit(mean([norms[i] for i in g])) for g in groups]
    seen, new_faces = set(), []
    for a, b, c in faces:
        a, b, c = remap[a], remap[b], remap[c]
        if a == b or b == c or a == c: continue
        k = tuple(sorted((a, b, c)))
        if k in seen: continue
        seen.add(k)
        new_faces.append((a, b, c))
    return new_points, new_norms, new_faces

def compact(points, norms, faces):
    used = sorted({i for f in faces for i in f})
    new = {old: i for i, old in enumerate(used)}
    return [points[i] for i in used], [norms[i] for i in used], [(new[a], new[b], new[c]) for a, b, c in faces], used

def decimate(points, norms, faces, keep):
    """Removes edges, cheapest first, until only about "keep" of the triangles are left (quadric error)."""
    points = list(points)
    norms = list(norms)
    faces = [list(f) for f in faces]
    target = max(12, int(len(faces) * keep))
    around = [set() for _ in points]
    quadric = [[0.0] * 10 for _ in points]

    def plane(n, p, weight, into):
        a, b, c = n
        d = -dot(n, p)
        for i, v in enumerate((a * a, a * b, a * c, a * d, b * b, b * c, b * d, c * c, c * d, d * d)):
            into[i] += v * weight

    edges = collections.Counter()
    for k, f in enumerate(faces):
        a, b, c = (points[i] for i in f)
        n = cross(sub(b, a), sub(c, a))
        area = length(n)
        n = unit(n)
        for i in f:
            around[i].add(k)
            plane(n, a, area, quadric[i])
        for i in range(3):
            edges[tuple(sorted((f[i], f[(i + 1) % 3])))] += 1
    # Hold open edges in place.
    for k, f in enumerate(faces):
        a, b, c = (points[i] for i in f)
        n = unit(cross(sub(b, a), sub(c, a)))
        for i in range(3):
            u, v = f[i], f[(i + 1) % 3]
            if edges[tuple(sorted((u, v)))] != 1: continue
            edge = sub(points[v], points[u])
            wall = unit(cross(edge, n))
            weight = dot(edge, edge) * 4
            plane(wall, points[u], weight, quadric[u])
            plane(wall, points[u], weight, quadric[v])

    def error(q, p):
        x, y, z = p
        return (q[0] * x * x + 2 * q[1] * x * y + 2 * q[2] * x * z + 2 * q[3] * x + q[4] * y * y + 2 * q[5] * y * z
                + 2 * q[6] * y + q[7] * z * z + 2 * q[8] * z + q[9])

    version = [0] * len(points)
    heap = []

    def offer(u, v):
        q = [a + b for a, b in zip(quadric[u], quadric[v])]
        best = min((points[u], points[v], mul(add(points[u], points[v]), 0.5)), key=lambda p: error(q, p))
        heapq.heappush(heap, (error(q, best), u, v, version[u], version[v], best))

    for u, v in edges: offer(u, v)
    alive = len(faces)
    while alive > target and heap:
        _, u, v, version_u, version_v, to = heapq.heappop(heap)
        if version[u] != version_u or version[v] != version_v: continue
        # Refuse a collapse that would fold a triangle over.
        folds = False
        for k in around[u] ^ around[v]:
            f = faces[k]
            old = [points[i] for i in f]
            new = [to if i in (u, v) else points[i] for i in f]
            before = cross(sub(old[1], old[0]), sub(old[2], old[0]))
            after = cross(sub(new[1], new[0]), sub(new[2], new[0]))
            if dot(before, after) <= 0.2 * length(before) * length(after):
                folds = True
                break
        if folds: continue
        points[u] = to
        norms[u] = unit(add(norms[u], norms[v]))
        quadric[u] = [a + b for a, b in zip(quadric[u], quadric[v])]
        for k in list(around[v]):
            f = faces[k]
            if u in f:
                for i in f: around[i].discard(k)
                faces[k] = None
                alive -= 1
            else:
                f[f.index(v)] = u
                around[u].add(k)
        around[v] = set()
        version[u] += 1
        version[v] += 1
        for w in {i for k in around[u] for i in faces[k]} - {u}:
            offer(u, w)

    faces = [tuple(f) for f in faces if f]
    points, norms, faces, _ = compact(points, norms, faces)
    # Directions from the new shape, turned the same way as before.
    total = [(0.0, 0.0, 0.0)] * len(points)
    for a, b, c in faces:
        n = cross(sub(points[b], points[a]), sub(points[c], points[a]))
        if dot(n, add(norms[a], add(norms[b], norms[c]))) < 0: n = mul(n, -1)
        for i in (a, b, c): total[i] = add(total[i], n)
    norms = [unit(add(unit(t), mul(n, 0.35))) for t, n in zip(total, norms)]
    return points, norms, faces

class Grid:
    """Finds the nearest stored point quickly."""
    def __init__(self, points, cell=20.0):
        self.cell, self.points, self.boxes = cell, points, collections.defaultdict(list)
        for i, p in enumerate(points):
            self.boxes[self.key(p)].append(i)

    def key(self, p): return (int(p[0] // self.cell), int(p[1] // self.cell), int(p[2] // self.cell))

    def nearest(self, p, rings=4):
        x, y, z = self.key(p)
        best, found = 1e18, -1
        for r in range(rings + 1):
            for i in range(-r, r + 1):
                for j in range(-r, r + 1):
                    for k in range(-r, r + 1):
                        if max(abs(i), abs(j), abs(k)) != r: continue
                        for n in self.boxes.get((x + i, y + j, z + k), ()):
                            q = self.points[n]
                            d = (p[0] - q[0]) ** 2 + (p[1] - q[1]) ** 2 + (p[2] - q[2]) ** 2
                            if d < best: best, found = d, n
            if found >= 0 and best <= (r * self.cell) ** 2: break
        return found, math.sqrt(best)

# ---------- the skeleton, measured from the bones ----------
def extreme(points, top, depth):
    edge = max(p[1] for p in points) if top else min(p[1] for p in points)
    return [p for p in points if abs(p[1] - edge) <= depth]

SIDES = {'right': -1, 'left': 1}
joint = {}
for side, s in SIDES.items():
    humerus = load(side + ' humerus')[0]
    radius = load(side + ' radius')[0]
    femur = load(side + ' femur')[0]
    tibia = load(side + ' tibia')[0]
    head_of_femur = extreme(femur, True, 45)
    middle = sorted(abs(p[0]) for p in head_of_femur)[len(head_of_femur) // 2]
    j = {
        'shoulder': mean(extreme(humerus, True, 30)),
        'elbow': mean(extreme(humerus, False, 20)),
        'wrist': mean(extreme(radius, False, 15)),
        'hip': mean([p for p in head_of_femur if abs(p[0]) <= middle]),
        'knee': mean(extreme(femur, False, 25)),
        'ankle': mean(extreme(tibia, False, 20)),
    }
    j['grip'] = add(j['wrist'], mul(unit(sub(j['wrist'], j['elbow'])), 72))
    joint[s] = j
    assert joint[s]['shoulder'][0] * s > 0, 'left and right are swapped'

def outer_wall(points, faces, norms, cell=8.0):
    """The skin mesh is a shell with an inside wall. Keeps only what can be seen from outside."""
    grids = []
    for d in range(3):
        u, v = (d + 1) % 3, (d + 2) % 3
        boxes = collections.defaultdict(list)
        for f in faces:
            a, b, c = (points[i] for i in f)
            for i in range(int(min(a[u], b[u], c[u]) // cell), int(max(a[u], b[u], c[u]) // cell) + 1):
                for j in range(int(min(a[v], b[v], c[v]) // cell), int(max(a[v], b[v], c[v]) // cell) + 1):
                    boxes[i, j].append((a[u], a[v], a[d], b[u], b[v], b[d], c[u], c[v], c[d]))
        grids.append((u, v, boxes))

    def seen(q):
        for d, (u, v, boxes) in enumerate(grids):
            x, y = q[u], q[v]
            above = below = False
            for ax, ay, ah, bx, by, bh, cx, cy, ch in boxes.get((int(x // cell), int(y // cell)), ()):
                area = (bx - ax) * (cy - ay) - (cx - ax) * (by - ay)
                if area == 0: continue
                wb = ((x - ax) * (cy - ay) - (cx - ax) * (y - ay)) / area
                wc = ((bx - ax) * (y - ay) - (x - ax) * (by - ay)) / area
                if wb < 0 or wc < 0 or wb + wc > 1: continue
                if ah + (bh - ah) * wb + (ch - ah) * wc > q[d]: above = True
                else: below = True
                if above and below: break
            if not (above and below): return True
        return False

    visible = [seen(add(p, mul(n, 0.6))) for p, n in zip(points, norms)]
    # Tidy up stray points by asking the neighbours.
    neighbours = [set() for _ in points]
    for a, b, c in faces:
        neighbours[a] |= {b, c}; neighbours[b] |= {a, c}; neighbours[c] |= {a, b}
    for _ in range(3):
        visible = [sum(visible[k] for k in neighbours[i]) * 2 > len(neighbours[i]) if neighbours[i] else False
                   for i in range(len(points))]
    kept = [f for f in faces if all(visible[i] for i in f)]
    p, n, kept, _ = compact(points, norms, kept)
    return p, n, kept

skin_points, skin_faces = load('skin')
skin_points, skin_normals, skin_faces = outer_wall(skin_points, skin_faces, normals(skin_points, skin_faces))
print('skin outer wall: %d triangles' % len(skin_faces))
floor = min(p[1] for p in skin_points)
for s in (-1, 1):
    ankle = joint[s]['ankle']
    foot = [p for p in skin_points if p[1] < ankle[1] and p[0] * s > 0]
    tip = max(p[2] for p in foot)
    joint[s]['toe'] = (ankle[0] + s * 12, floor + 28, tip - 45)

HIP = mul(add(joint[1]['hip'], joint[-1]['hip']), 0.5)
CHEST = mul(add(joint[1]['shoulder'], joint[-1]['shoulder']), 0.5)
SPAN = (joint[1]['shoulder'][0] - joint[-1]['shoulder'][0]) / 2
RISE = CHEST[1] - HIP[1]
HEAD_BASE = CHEST[1] + 75
print('shoulder half width %.0f, hip to shoulder %.0f, height %.0f' % (SPAN, RISE, max(p[1] for p in skin_points) - floor))
for s in (1,):
    for k, v in joint[s].items(): print(' ', k, [round(c) for c in v])

# ---------- which bone each point follows ----------
TORSO, HEAD = 0, 1
def of(part, s): return {'upper': 2, 'fore': 4, 'hand': 6, 'thigh': 8, 'shin': 10, 'foot': 12}[part] + (0 if s < 0 else 1)

def along(p, a, b):
    d = sub(b, a)
    return dot(sub(p, a), d) / dot(d, d)

def girdle(p):
    """How much a point rises when the shoulders shrug."""
    return smooth((abs(p[0]) / SPAN - 0.15) / 0.7) * smooth((p[1] - (CHEST[1] - 170)) / 140)

def arm_chain(p, s, start, width):
    j = joint[s]
    t = along(p, j['shoulder'], j['elbow'])
    if t > 0.7: return of('fore', s), smooth((along(p, j['elbow'], j['grip']) + 0.12) / 0.26)
    return of('upper', s), smooth((t - start) / width)

def weights(muscle, key, p):
    """(joint, how far it has gone from the parent bone to this one 0..1, shrug 0..1)"""
    s = -1 if 'right' in muscle else 1 if 'left' in muscle else (1 if p[0] > 0 else -1)
    j = joint[s]
    out = abs(p[0]) / SPAN
    g = girdle(p)
    name = muscle.replace('right ', '').replace('left ', '')
    if 'deltoid' in name:
        return of('upper', s), smooth((along(p, j['shoulder'], j['elbow']) + 0.13) / 0.42), 1.0
    if 'biceps brachii' in name or 'triceps' in name or 'brachialis' in name or 'coracobrachialis' in name:
        jn, w = arm_chain(p, s, -0.04, 0.3)
        return jn, w, 1.0
    if 'pectoralis' in name or 'teres major' in name:
        # Only part of the way: the far end would otherwise ride up over the shoulder muscle.
        return of('upper', s), 0.6 * smooth((out - 0.5) / 0.62) * smooth((p[1] - (CHEST[1] - 190)) / 90), g
    if 'infraspinatus' in name or 'teres minor' in name:
        return of('upper', s), 0.7 * smooth((out - 0.6) / 0.5), g
    if key == 'forearm':
        return of('fore', s), smooth((along(p, j['elbow'], j['grip']) + 0.14) / 0.3), 1.0
    if 'gluteus' in name:
        return of('thigh', s), 0.85 * smooth((along(p, j['hip'], j['knee']) + 0.06) / 0.34), 0.0
    if key in ('quads', 'hams') or name in ('sartorius', 'adductor longus', 'gracilis', 'adductor magnus', 'pectineus', 'tensor fasciae latae'):
        t = along(p, j['hip'], j['knee'])
        if t > 0.7: return of('shin', s), smooth((along(p, j['knee'], j['ankle']) + 0.13) / 0.26), 0.0
        return of('thigh', s), smooth((t + 0.07) / 0.28), 0.0
    if key == 'calves' or name in ('tibialis anterior', 'fibularis longus', 'extensor digitorum longus', 'tibia'):
        t = along(p, j['knee'], j['ankle'])
        if t > 0.88: return of('foot', s), smooth((t - 0.9) / 0.18), 0.0
        return of('shin', s), smooth((t + 0.13) / 0.26), 0.0
    if name == 'patella':
        return of('shin', s), 0.5, 0.0
    return TORSO, 0.0, g

# ---------- muscles ----------
def build(keep):
    pieces = []
    skin_grid = Grid(skin_points, 14.0)
    reference_points, reference_weights = [], []
    for muscle, (key, elements) in chosen.items():
        if key == 'skin' or muscle.endswith(('humerus', 'radius', 'femur')): continue
        points, faces = load(muscle)
        points, norms, faces = cluster(points, normals(points, faces), faces, keep['cell'])
        # Finger and toe tendons would stick out of the hands and feet, which are drawn separately.
        if key == 'forearm':
            j = joint[-1 if 'right' in muscle else 1]
            faces = [f for f in faces if all(along(points[i], j['elbow'], j['wrist']) < 1.0 for i in f)]
        elif key == '' or key == 'calves':
            if any(part in muscle for part in ('tibialis', 'fibularis', 'extensor digitorum longus')):
                j = joint[-1 if 'right' in muscle else 1]
                faces = [f for f in faces if all(along(points[i], j['knee'], j['ankle']) < 1.02 for i in f)]
        # Leave out what can never be seen: deep surfaces, and the inner side of the outer ones.
        depth, inward = [], []
        for p, n in zip(points, norms):
            i, d = skin_grid.nearest(p, 3)
            depth.append(d)
            inward.append(i >= 0 and d > 9 and dot(n, unit(sub(skin_points[i], p))) < -0.25)
        kept = [f for f in faces if min(depth[i] for i in f) < 30 and not all(inward[i] for i in f)]
        if not kept: continue
        points, norms, kept, used = compact(points, norms, kept)
        points, norms, kept = decimate(points, norms, kept, keep['muscle'])
        w = [weights(muscle, key, p) for p in points]
        reference_points += points
        reference_weights += w
        # Stripes run along the muscle: measure each point across its long direction.
        centre = mean(points)
        axis = (0.0, 1.0, 0.0)
        for _ in range(12):
            total = (0.0, 0.0, 0.0)
            for p in points:
                d = sub(p, centre)
                total = add(total, mul(d, dot(d, axis)))
            axis = unit(total)
        stripes = []
        for p, n in zip(points, norms):
            across = unit(cross(axis, n))
            stripes.append(dot(sub(p, centre), across) % 384 / 384)
        side = -1 if 'right' in muscle else 1 if 'left' in muscle else 0
        pieces.append(dict(key='' if key in ('-', 'bone') else key, kind=2 if key == 'bone' else 0, side=side,
                           hand=0, points=points, norms=norms, u=stripes, w=w, faces=kept))
    return pieces, reference_points, reference_weights

# ---------- the body surface: head, hands, feet, what fills the gaps, abs and lats ----------
def inside(x, y, polygon):
    hit, j = False, len(polygon) - 1
    for i in range(len(polygon)):
        xi, yi = polygon[i]
        xj, yj = polygon[j]
        if (yi > y) != (yj > y) and x < (xj - xi) * (y - yi) / (yj - yi) + xi: hit = not hit
        j = i
    return hit

def edge_distance(x, y, polygon):
    best, j = 1e18, len(polygon) - 1
    for i in range(len(polygon)):
        ax, ay = polygon[j]
        bx, by = polygon[i]
        dx, dy = bx - ax, by - ay
        k = clamp(((x - ax) * dx + (y - ay) * dy) / (dx * dx + dy * dy + 1e-9))
        best = min(best, math.hypot(x - ax - dx * k, y - ay - dy * k))
        j = i
    return best

# In (sideways / shoulder half width, height from hip to shoulder).
LATS = [(0.84, 0.78), (0.80, 0.62), (0.66, 0.42), (0.50, 0.24), (0.06, 0.24), (0.06, 0.46), (0.30, 0.60), (0.62, 0.76)]
ABS = [[(0.035, low), (wide, low + 0.008), (wide, high - 0.008), (0.035, high)]
       for low, high, wide in ((-0.02, 0.20, 0.34), (0.215, 0.335, 0.45), (0.35, 0.47, 0.47), (0.485, 0.60, 0.45))]

def thin_keeping_weights(p, n, faces, used, keep):
    """Thins a mesh and finds, for each new point, the old point whose bone weights it should take."""
    new_points, new_norms, new_faces = decimate(p, n, faces, keep)
    grid = Grid(p, 16.0)
    return new_points, new_norms, new_faces, [used[grid.nearest(q, 6)[0]] for q in new_points]

def principal(vectors, without=()):
    """The direction a cloud of points spreads in most, ignoring the directions already taken."""
    axis = (0.3, -0.8, 0.5)
    for _ in range(40):
        total = (0.0, 0.0, 0.0)
        for d in vectors:
            total = add(total, mul(d, dot(d, axis)))
        for other in without:
            total = sub(total, mul(other, dot(total, other)))
        axis = unit(total)
    return axis

def fist(points, norms, j, s):
    """Curls the fingers round whatever is held, and turns the palm to the front."""
    wrist = j['wrist']
    fingers = [q for q in points if length(sub(q, wrist)) > 25]
    centre = mean(fingers)
    around = [sub(q, centre) for q in fingers]
    down = principal(around)
    if dot(down, sub(centre, wrist)) < 0: down = mul(down, -1)
    width = principal(around, (down,))
    palm = unit(cross(down, width))
    # A relaxed hand has its palm towards the body, a little to the front.
    if dot(palm, (-s, 0.0, 0.4)) < 0: palm = mul(palm, -1)
    reach = [dot(sub(q, wrist), down) for q in fingers]
    start = max(reach) * 0.46
    middle = [q for q, r in zip(fingers, reach) if start - 12 < r < start + 12]
    knuckle = mean(middle)
    knuckle = add(knuckle, mul(down, start - dot(sub(knuckle, wrist), down)))
    radius = 24.0
    moved_p, moved_n = [], []
    for q, m in zip(points, norms):
        past = dot(sub(q, knuckle), down)
        if past > 0:
            h = clamp(dot(sub(q, knuckle), palm), -16.0, 16.0)
            angle = min(past / radius, 3.4)
            r = radius - h
            sine, cosine = math.sin(angle), math.cos(angle)
            base = sub(sub(q, mul(down, past)), mul(palm, h))
            q = add(base, add(mul(down, r * sine), mul(palm, radius - r * cosine)))
            nd, nf = dot(m, down), dot(m, palm)
            rest = sub(sub(m, mul(down, nd)), mul(palm, nf))
            m = add(rest, add(mul(down, nd * cosine - nf * sine), mul(palm, nd * sine + nf * cosine)))
        moved_p.append(q)
        moved_n.append(m)
    # Turn about the forearm so the palm faces forward, as when gripping a bar.
    axis = unit(sub(wrist, j['elbow']))
    flat = lambda v: unit(sub(v, mul(axis, dot(v, axis))))
    have, want = flat(palm), flat((0.0, 0.0, 1.0))
    cosine, sine = dot(have, want), dot(cross(have, want), axis)

    def turn(v):
        return add(add(mul(v, cosine), mul(cross(axis, v), sine)), mul(axis, dot(axis, v) * (1 - cosine)))

    return [add(wrist, turn(sub(q, wrist))) for q in moved_p], [turn(m) for m in moved_n]

def regions(points, faces, region):
    """Names each point's part of the body. The hips are as wide as the hanging hands are apart, so what
    counts as a hand is only what is joined to the fingers."""
    kinds = [region(p) for p in points]
    neighbours = [set() for _ in points]
    for a, b, c in faces:
        neighbours[a] |= {b, c}; neighbours[b] |= {a, c}; neighbours[c] |= {a, b}
    for s in (-1, 1):
        hand = [i for i, k in enumerate(kinds) if k == ('hand', s)]
        start = max(hand, key=lambda i: abs(points[i][0]))
        joined, waiting = {start}, [start]
        while waiting:
            for i in neighbours[waiting.pop()]:
                if i not in joined and kinds[i] == ('hand', s):
                    joined.add(i)
                    waiting.append(i)
        for i in hand:
            if i not in joined: kinds[i] = ('body', s)
    return kinds

def surface(keep, reference_points, reference_weights):
    coarse = cluster(skin_points, skin_normals, skin_faces, keep['under_cell'])
    fine = cluster(skin_points, skin_normals, skin_faces, keep['bare_cell'])
    # A hanging hand lies right beside the hip, so arm and body points must only look at their own kind.
    def is_arm(bone): return 2 <= bone <= 7

    def on_arm(p):
        s = 1 if p[0] > 0 else -1
        j = joint[s]
        for a, b, radius in ((j['shoulder'], j['elbow'], 68), (j['elbow'], j['wrist'], 58)):
            t = clamp(along(p, a, b))
            if length(sub(p, add(a, mul(sub(b, a), t)))) < radius: return True
        return False

    grids = {}
    for arm in (False, True):
        ids = [i for i, w in enumerate(reference_weights) if is_arm(w[0]) == arm]
        grids[arm] = (ids, Grid([reference_points[i] for i in ids], 16.0))

    def nearest_reference(p):
        ids, grid = grids[on_arm(p)]
        i, d = grid.nearest(p, 3)
        return (ids[i] if i >= 0 else -1), d

    def region(p):
        s = 1 if p[0] > 0 else -1
        j = joint[s]
        if p[1] > HEAD_BASE and abs(p[0]) < 110: return 'head', s
        t = along(p, j['elbow'], j['wrist'])
        if t > 0.93 and abs(p[0]) > SPAN * 0.95 and j['knee'][1] < p[1] < j['elbow'][1]: return 'hand', s
        if p[1] < j['ankle'][1] + 35: return 'foot', s
        return 'body', s

    pieces = []
    # Head, hands and feet are the real surface.
    points, norms, faces = fine
    kinds = regions(points, faces, region)
    for name, s, hand in [('head', 0, 0)] + [(n, s, h) for s in (-1, 1) for n, h in (('hand', 1), ('hand', 2), ('foot', 0))]:
        kept = [f for f in faces if all(kinds[i][0] == name and (s == 0 or kinds[i][1] == s) for i in f)]
        if not kept: continue
        p, n, kept, _ = compact(points, norms, kept)
        p, n, kept = decimate(p, n, kept, keep[name])
        w = []
        if name == 'head':
            w = [(HEAD, smooth((q[1] - HEAD_BASE) / 35), 0.0) for q in p]
        elif name == 'foot':
            w = [(of('foot', s), smooth((joint[s]['ankle'][1] + 35 - q[1]) / 45), 0.0) for q in p]
        else:
            j = joint[s]
            down = unit(sub(j['wrist'], j['elbow']))
            w = [(of('hand', s), smooth((dot(sub(q, j['wrist']), down) + 15) / 40), 1.0) for q in p]
            if hand == 2:
                p, n = fist(p, n, j, s)
        pieces.append(dict(key='', kind=1, side=s, hand=hand, points=p, norms=n, u=[0.0] * len(p), w=w, faces=kept))

    # Under the muscles: the surface pulled inwards, so no gap ever shows a hole.
    points, norms, faces = coarse
    kinds = regions(points, faces, region)
    near = [nearest_reference(p) for p in points]
    wanted_inset = [clamp(d + 5 if i >= 0 else 14, 7, 27) for i, d in near]
    inset = wanted_inset
    neighbours = [set() for _ in points]
    for a, b, c in faces:
        neighbours[a] |= {b, c}; neighbours[b] |= {a, c}; neighbours[c] |= {a, b}
    for _ in range(6):
        inset = [(inset[i] + sum(inset[k] for k in neighbours[i]) / max(1, len(neighbours[i]))) / 2 for i in range(len(points))]
    # Smoothing must not lift the surface over a muscle.
    inset = [max(a, b - 2) for a, b in zip(inset, wanted_inset)]

    groin_y = HIP[1]
    front_plane = sorted(p[2] for p in points if abs(p[0]) > 55 and abs(p[0]) < 80 and abs(p[1] - (groin_y - 45)) < 30 and p[2] > HIP[2])
    plane = front_plane[int(len(front_plane) * 0.6)] if front_plane else HIP[2] + 70

    def pulled_in(i, p):
        """Where this point goes under the muscles. On a limb it heads for the bone, never past it."""
        j = joint[1 if p[0] > 0 else -1]
        if on_arm(p): segments = (('shoulder', 'elbow'), ('elbow', 'wrist'))
        elif p[1] < HIP[1] - 90: segments = (('hip', 'knee'), ('knee', 'ankle'))
        else: return sub(p, mul(norms[i], inset[i]))
        best = None
        for first, last in segments:
            a, b = j[first], j[last]
            on = add(a, mul(sub(b, a), clamp(along(p, a, b))))
            d = length(sub(p, on))
            if best is None or d < best[0]: best = (d, on)
        d, on = best
        return add(p, mul(unit(sub(on, p)), min(inset[i], d * 0.62)))

    under, under_w, region_of = [], [], []
    for i, p in enumerate(points):
        q = pulled_in(i, p)
        # Keep the groin flat and plain.
        if abs(p[0]) < 75 and groin_y - 150 < p[1] < groin_y + 10: q = (q[0], q[1], min(q[2], plane - 14))
        under.append(q)
        n = near[i][0]
        w = reference_weights[n] if n >= 0 else (TORSO, 0.0, 0.0)
        s = 1 if p[0] > 0 else -1
        j = joint[s]
        # Arms swing far from the body, so this surface does not stretch between them: it is left open
        # round the shoulder, which the muscles cover.
        if on_arm(p): region_of.append('arm')
        elif 2 <= w[0] <= 7: region_of.append('arm'); w = (TORSO, 0.0, w[2])
        else: region_of.append('trunk')
        if length(sub(p, j['shoulder'])) < 95: region_of[-1] = 'shoulder'
        if region_of[-1] == 'trunk' and 2 <= w[0] <= 7: w = (TORSO, 0.0, w[2])
        under_w.append(w)
    body = [f for f in faces if all(kinds[i][0] == 'body' for i in f)
            and len({region_of[i] for i in f}) == 1 and region_of[f[0]] != 'shoulder'
            # Nothing hangs below the shorts between the legs.
            and not any(abs(points[i][0]) < 62 and groin_y - 190 < points[i][1] < groin_y - 55 for i in f)]

    def in_shorts(i):
        p = points[i]
        return groin_y - 120 < p[1] < groin_y + 85 and abs(p[0]) < SPAN * 1.05 and under_w[i][0] in (TORSO, 8, 9)

    for wanted, kind in ((True, 3), (False, 4)):
        kept = [f for f in body if all(in_shorts(i) for i in f) == wanted]
        p, n, kept, used = compact(under, norms, kept)
        p, n, kept, used = thin_keeping_weights(p, n, kept, used, keep['under'])
        pieces.append(dict(key='', kind=kind, side=0, hand=0, points=p, norms=n, u=[0.0] * len(p), w=[under_w[i] for i in used], faces=kept))

    # Abs and lats: not in the data set, so they are raised from the surface itself.
    shapes = [('abs', polygon, True, 5.5) for polygon in ABS] + [('lats', LATS, False, 5.0)]
    for s in (-1, 1):
        for key, polygon, front, bulge in shapes:
            def place(i):
                p = points[i]
                return p[0] * s / SPAN, (p[1] - HIP[1]) / RISE
            def facing(i):
                if front: return norms[i][2] > 0.35
                return norms[i][2] < 0.15 and abs(points[i][0]) < SPAN * 1.02
            kept = [f for f in faces if all(facing(i) and kinds[i][0] == 'body' for i in f)
                    and inside(sum(place(i)[0] for i in f) / 3, sum(place(i)[1] for i in f) / 3, polygon)]
            if not kept: continue
            used = sorted({i for f in kept for i in f})
            new = {old: k for k, old in enumerate(used)}
            new_points, new_w, stripes = [], [], []
            for i in used:
                x, y = place(i)
                edge = edge_distance(x * SPAN, y * RISE, [(a * SPAN, b * RISE) for a, b in polygon]) if inside(x, y, polygon) else 0.0
                lift = bulge * smooth(edge / 20)
                new_points.append(sub(points[i], mul(norms[i], (3.5 if key == 'abs' else 5.5) - lift)))
                if key == 'lats':
                    new_w.append((of('upper', s), 0.3 * smooth((x - 0.62) / 0.3) * smooth((y - 0.55) / 0.25), girdle(points[i])))
                    stripes.append(((x * SPAN * 0.7 - y * RISE * 0.7) % 384) / 384)
                else:
                    new_w.append((TORSO, 0.0, 0.0))
                    stripes.append(((x * SPAN) % 384) / 384)
            patch = [(new[a], new[b], new[c]) for a, b, c in kept]
            # A patch is open, so its directions are checked one by one against the surface it came from.
            new_norms = [n if dot(n, norms[i]) > 0 else mul(n, -1) for n, i in zip(normals(new_points, patch), used)]
            pieces.append(dict(key=key, kind=0, side=s, hand=0, points=new_points, norms=new_norms, u=stripes, w=new_w, faces=patch))
    return pieces

# ---------- writing ----------
KEYS = ['', 'chest', 'fdelt', 'sdelt', 'rdelt', 'biceps', 'triceps', 'forearm', 'abs', 'obliques', 'traps', 'lats', 'lowback', 'glutes', 'quads', 'hams', 'calves']

def frame(start, end, front, side_hint):
    axis = unit(sub(end, start))
    front = unit(sub(front, mul(axis, dot(front, axis))))
    lateral = unit(cross(axis, front))
    if dot(lateral, side_hint) < 0: lateral = mul(lateral, -1)
    return start, lateral, axis, front, length(sub(end, start))

def rest_frames():
    ahead, up = (0.0, 0.0, 1.0), (0.0, 1.0, 0.0)
    left = (1.0, 0.0, 0.0)
    frames = [frame(HIP, (HIP[0], CHEST[1], HIP[2]), ahead, left), frame(CHEST, add(CHEST, (0, 200, 0)), ahead, left)]
    for start, end, front in (('shoulder', 'elbow', ahead), ('elbow', 'grip', ahead), ('grip', None, ahead),
                              ('hip', 'knee', ahead), ('knee', 'ankle', ahead), ('ankle', 'toe', up)):
        for s in (-1, 1):
            j = joint[s]
            a = j[start]
            b = j[end] if end else add(a, unit(sub(j['grip'], j['elbow'])))
            if end == 'toe': b = (b[0], a[1], b[2])  # the foot lies flat
            frames.append(frame(a, b, front, (float(s), 0.0, 0.0)))
    return frames

def write(out, pieces):
    out.write(struct.pack('>H', len(pieces)))
    for piece in pieces:
        n, faces = len(piece['points']), piece['faces']
        assert n < 65536
        out.write(struct.pack('>BBbBHI', KEYS.index(piece['key']), piece['kind'], piece['side'], piece['hand'], n, len(faces)))
        for p, nm, u, (jn, w, g) in zip(piece['points'], piece['norms'], piece['u'], piece['w']):
            nm = unit(nm)
            out.write(struct.pack('>hhhbbbBBBB', *[int(round(c * 10)) for c in p], *[int(round(c * 127)) for c in nm],
                                  int(u * 255), jn, int(round(clamp(w) * 10)), int(round(clamp(g) * 255))))
        for f in faces:
            out.write(struct.pack('>HHH', *f))

with open(OUT, 'wb') as out:
    out.write(b'ANAT')
    for start, lateral, axis, front, size in rest_frames():
        out.write(struct.pack('>13f', *start, *lateral, *axis, *front, size))
    # Full detail for the big picture, then a light version for the small ones in the list.
    for keep in (dict(cell=6.0, muscle=0.27, under_cell=9.0, under=0.3, bare_cell=4.5, head=0.22, hand=0.18, foot=0.18),
                 dict(cell=12.0, muscle=0.3, under_cell=18.0, under=0.4, bare_cell=9.0, head=0.25, hand=0.25, foot=0.25)):
        muscles, reference_points, reference_weights = build(keep)
        pieces = muscles + surface(keep, reference_points, reference_weights)
        write(out, pieces)
        count = collections.Counter()
        for p in pieces: count[p['kind'], p['hand']] += len(p['faces'])
        print(' triangles by (kind, hand):', dict(count))
        print('pieces', len(pieces), 'points', sum(len(p['points']) for p in pieces), 'triangles', sum(len(p['faces']) for p in pieces))
print('wrote', OUT, os.path.getsize(OUT), 'bytes')
