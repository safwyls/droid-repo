"""Split the parts sheet into one SVG per piece, keeping the original markup and transforms."""
import copy, json, re, sys
import xml.etree.ElementTree as ET
from svgelements import SVG, Group

NS = 'http://www.w3.org/2000/svg'
ET.register_namespace('', NS); ET.register_namespace('xlink', 'http://www.w3.org/1999/xlink')
ET.register_namespace('serif', 'http://www.serif.com/'); ET.register_namespace('affinity', 'https://www.affinity.studio/')
SRC = 'droidparts.svg'
tree = ET.parse(SRC); root = tree.getroot()
gs = [e for e in root if e.tag == f'{{{NS}}}g']
defs = root.find(f'{{{NS}}}defs')
tops = [c for c in SVG.parse(SRC, reify=True) if isinstance(c, Group)]
assert len(tops) == len(gs), (len(tops), len(gs))

def clusters(ti, m=1.5):
    leaves = []
    for i, c in enumerate(tops[ti]):
        try: b = c.bbox()
        except Exception: b = None
        if b: leaves.append((i, b))
    par = list(range(len(leaves)))
    def f(x):
        while par[x] != x: par[x] = par[par[x]]; x = par[x]
        return x
    for a in range(len(leaves)):
        for c in range(a + 1, len(leaves)):
            A, B = leaves[a][1], leaves[c][1]
            if A[0]-m < B[2] and B[0]-m < A[2] and A[1]-m < B[3] and B[1]-m < A[3]: par[f(a)] = f(c)
    comps = {}
    for k in range(len(leaves)): comps.setdefault(f(k), []).append(leaves[k][0])
    return sorted(comps.values(), key=lambda mem: tops[ti][mem[0]].bbox()[0])

def box_of(sel):
    bs = []
    for ti, kids in sel:
        els = [tops[ti]] if kids is None else [tops[ti][k] for k in kids]
        for e in els:
            try: b = e.bbox()
            except Exception: b = None
            if b: bs.append(b)
    return (min(b[0] for b in bs), min(b[1] for b in bs), max(b[2] for b in bs), max(b[3] for b in bs))

def piece(sel):
    """Root-level <g> elements for a selection: whole top groups, or a top group with only some children."""
    out = []
    for ti, kids in sel:
        g = copy.deepcopy(gs[ti])
        if kids is not None:
            keep = set(kids)
            for i, c in reversed(list(enumerate(list(g)))):
                if i not in keep: g.remove(c)
        out.append(g)
    return out

R, C, A = clusters(3), clusters(4), clusters(5)
ARMS = sorted(clusters(17), key=lambda m: (tops[17][m[0]].bbox()[1] > 600, tops[17][m[0]].bbox()[0]))
rng = lambda a, b: [(i, None) for i in range(a, b + 1)]
SEL = {
    'R-body': [(0, None)], 'C-body': [(1, None)], 'A-LT-body': [(2, None)],
    'R-leg': [(3, R[0])], 'R-center-leg': [(3, R[1])], 'R-foot': [(3, R[2])], 'R-foot-tilted': [(3, R[3])],
    'C-leg': [(4, C[0])], 'C-center-leg': [(4, C[1])], 'C-wheel': [(4, C[2])], 'C-wheel-tilted': [(4, C[3])],
    'A-LT-leg': [(5, A[0])], 'A-LT-center': [(5, A[1])],
    'R2': [(6, None)], 'R3': [(7, None)], 'R4': [(8, None)], 'R5': [(9, None)], 'R0': [(10, None)], 'R6': [(11, None)],
    'C-flat': [(12, None)], 'C-round': [(13, None)], 'dome-alt-clear': [(14, None)], 'A-LT': [(15, None)],
    'C-antenna': [(16, None)], 'C-arm-left': [(17, ARMS[0])], 'C-arm-right': [(17, ARMS[1])], 'C-arm-straight': [(17, ARMS[2])],
    'dark-stack': [(18, None)],
    'blaster-left': rng(19, 36), 'blaster-right': rng(37, 54),
    'jet-left': [(55, None)], 'jet-right': [(56, None)],
    'tool-articulated-arm': rng(57, 60), 'tool-computer-terminal': rng(61, 64), 'tool-power-charge': rng(65, 68),
    'tool-data-probe': rng(69, 72), 'tool-grasping-arm': rng(73, 76), 'tool-utility-saw': rng(77, 82),
    # BB units: body spheres, then heads
    'bb-body-1': rng(83, 113), 'bb-body-2': rng(114, 143), 'bb-body-3': rng(144, 172),
    'bb-body-4': rng(173, 207), 'bb-body-5': rng(208, 238), 'bb-body-6': rng(239, 266),
    'bb-body-7': rng(267, 299), 'bb-body-8': rng(300, 332), 'bb-body-9': rng(333, 376),
    'bb-round-1': rng(377, 393), 'bb-round-2': rng(394, 410), 'bb-round-3': rng(411, 427), 'bb-round-4': rng(428, 444),
    'bb-tall-1': rng(445, 457), 'bb-tall-2': rng(458, 470), 'bb-tall-3': rng(471, 483),
    'bb-flat-1': rng(484, 493), 'bb-flat-2': rng(494, 503), 'bb-flat-3': rng(504, 513),
}

def write(name, sel, outdir, pad=4):
    x0, y0, x1, y1 = box_of(sel)
    x0 -= pad; y0 -= pad; x1 += pad; y1 += pad
    svg = ET.Element(f'{{{NS}}}svg', {'viewBox': f'{x0:.2f} {y0:.2f} {x1-x0:.2f} {y1-y0:.2f}',
        'style': root.get('style', '')})
    for g in piece(sel): svg.append(g)
    svg.append(copy.deepcopy(defs))
    ET.ElementTree(svg).write(f'{outdir}/{name}.svg', xml_declaration=True, encoding='UTF-8')
    return (x0, y0, x1, y1)

if __name__ == '__main__':
    import os
    os.makedirs('raw', exist_ok=True)
    boxes = {n: write(n, s, 'raw') for n, s in SEL.items()}
    json.dump(boxes, open('raw/boxes.json', 'w'), indent=1)
    for n, b in boxes.items(): print(f'{n:24s}', [round(v) for v in b])
