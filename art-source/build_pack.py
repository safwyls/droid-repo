"""
Turn Sam's parts sheet (and the tow cable file) into Droid Repo's bundled part art.

Every file keeps the sheet's own units and coordinates, so all parts share one scale. Each file gets:
  - data-main / data-trim on the root: the colourway it's drawn in. The app draws that colourway as drawn.
  - class="body" / "accent" on the shapes that take a colourway's main and trim colour, with the drawn
    colour left as a fill attribute (CSS overrides it; without CSS it shows as drawn). Shading drawn as a
    darker or lighter tone of those colours becomes the base colour plus a see-through black or white layer.
  - extra classes the app recolours for accessories: detail (R pills), panels (R lower boxes), strips (A-LT).
  - mount-* rects: where the part attaches. The app lines these up to assemble the droid.
"""
import colorsys, copy, json, os, re, shutil
import xml.etree.ElementTree as ET
import extract as X

NS = X.NS
OUT = 'pack'
shutil.rmtree(OUT, ignore_errors=True); os.makedirs(f'{OUT}/side')

def rgb(s):
    s = s.strip()
    if s == 'white': return (255, 255, 255)
    if s == 'black': return (0, 0, 0)
    m = re.match(r'rgb\((\d+),(\d+),(\d+)\)', s)
    if m: return tuple(int(v) for v in m.groups())
    m = re.match(r'#([0-9a-fA-F]{6})', s)
    if m: return tuple(int(m.group(1)[i:i + 2], 16) for i in (0, 2, 4))
    return None

hexc = lambda c: '#%02X%02X%02X' % c
near = lambda a, b, t=6: a is not None and b is not None and max(abs(x - y) for x, y in zip(a, b)) <= t
whitish = lambda c: c is not None and min(c) >= 228 and max(c) - min(c) <= 14
lum = lambda c: 0.299 * c[0] + 0.587 * c[1] + 0.114 * c[2]
def hsv(c): return colorsys.rgb_to_hsv(*(v / 255 for v in c))

SHAPES = {'path', 'rect', 'circle', 'ellipse', 'polygon', 'polyline', 'line'}
tag = lambda e: e.tag.split('}')[-1]

def style_get(e, k):
    m = re.search(rf'(?:^|;)\s*{k}\s*:\s*([^;]+)', e.get('style', ''))
    return m.group(1).strip() if m else None

def style_drop(e, k):
    st = ';'.join(p for p in e.get('style', '').split(';') if p.strip() and not p.strip().startswith(k + ':'))
    e.set('style', st)

def leaves(e):
    if tag(e) in SHAPES: yield e
    for c in e:
        if tag(c) == 'g' or tag(c) in SHAPES: yield from leaves(c)

def classify(root, cfg):
    """Mark colourway shapes, extras and tones in place. Returns how many of each it marked."""
    body_cols = cfg.get('body', [])
    acc_cols = cfg.get('accent', [])
    labeled = cfg.get('labeled')  # prefix of *-body / *-accent groups, or None
    counts = {}
    parent = {c: p for p in root.iter() for c in p}

    def base_for(c, grp):
        if grp == 'body' and (whitish(c) if body_cols == 'white' else any(near(c, b) for b in body_cols)): return 'body'
        if grp == 'accent' and any(near(c, a) for a in acc_cols): return 'accent'
        return None

    def in_group(e, suffix):
        p = parent.get(e)
        while p is not None:
            gid = p.get('id', '')
            if gid.endswith(suffix) or gid == suffix.lstrip('-'): return True
            p = parent.get(p)
        return False

    for e in list(leaves(root)):
        f = style_get(e, 'fill')
        c = rgb(f) if f else None
        if c is None: continue
        cls = []
        if labeled:
            if in_group(e, '-body') and (not body_cols or base_for(c, 'body')): cls.append('body')
            elif in_group(e, '-accent'): cls.append('accent')
            elif acc_cols and any(near(c, a) for a in acc_cols): cls.append('accent')
        else:
            if base_for(c, 'body'): cls.append('body')
            elif base_for(c, 'accent'): cls.append('accent')
        if e.get('data-x'):
            cls.append(e.get('data-x')); del e.attrib['data-x']
        tone = None
        if not cls:
            tone = tone_of(c, cfg)
            if tone: cls.append(tone[0])
        if not cls: continue
        for k in cls: counts[k] = counts.get(k, 0) + 1
        style_drop(e, 'fill')
        e.set('class', ' '.join(cls))
        if tone:
            base, layer, alpha = tone[1], tone[2], tone[3]
            e.set('fill', hexc(base))
            shade = copy.deepcopy(e)
            del shade.attrib['class']
            shade.set('fill', layer); shade.set('fill-opacity', f'{alpha:.3f}')
            style_drop(shade, 'stroke'); shade.set('stroke', 'none')
            p = parent[e]; p.insert(list(p).index(e) + 1, shade)
        else:
            e.set('fill', hexc(c))
    return counts

def tone_of(c, cfg):
    """A darker or lighter tone of the body or accent colour: (class, base, layer colour, opacity)."""
    for grp in ('body', 'accent'):
        bases = cfg.get('tone_' + grp) or []
        for b in bases:
            hb, sb, _ = hsv(b); hc, sc, _ = hsv(c)
            gray_ok = cfg.get('gray_tones') and sb < 0.15 and sc < 0.15
            if not gray_ok:
                if sb < 0.25 or sc < 0.25: continue
                dh = min(abs(hb - hc), 1 - abs(hb - hc))
                if dh > 0.05: continue
            if near(c, b): continue
            lb, lc = lum(b), lum(c)
            if lc < lb: return (grp, b, '#000000', 1 - lc / lb)
            return (grp, b, '#FFFFFF', (lc - lb) / (255 - lb))
    return None

def svg_for(sel_or_tree, box, cfg, name, markers, src_root_style=''):
    x0, y0, x1, y1 = box
    svg = ET.Element(f'{{{NS}}}svg', {'viewBox': f'{x0:.2f} {y0:.2f} {x1 - x0:.2f} {y1 - y0:.2f}'})
    if src_root_style: svg.set('style', src_root_style)
    if cfg.get('paint'):
        svg.set('data-main', cfg['paint'][0]); svg.set('data-trim', cfg['paint'][1])
    ET.SubElement(svg, f'{{{NS}}}title').text = cfg.get('title', name)
    for g in sel_or_tree: svg.append(g)
    # the sheet's own group ids would clash with the app's: keep them as labels only
    for e in svg.iter():
        gid = e.get('id')
        if gid in ('body', 'accent', 'shading', 'glass', 'main', 'trim', 'anchor') or (gid and gid.startswith('mount-')):
            e.set('id', 'part-' + gid)
    counts = classify(svg, cfg)
    for mname, (mx, my, mw, mh) in markers.items():
        ET.SubElement(svg, f'{{{NS}}}rect', {'id': f'mount-{mname}', 'x': f'{mx:.2f}', 'y': f'{my:.2f}',
                                            'width': f'{max(mw, 0.5):.2f}', 'height': f'{max(mh, 0.5):.2f}', 'fill': 'none'})
    return svg, counts

def write(svg, path):
    ET.indent(svg, '  ')
    ET.ElementTree(svg).write(path, xml_declaration=True, encoding='UTF-8')

# ------------------------------------------------------------------ the pieces

BLUE, WHITE = (37, 60, 233), (253, 253, 251)
DOMES = {
    'R2': dict(paint=('silver', 'blue'), body=[(171, 171, 171)], accent=[BLUE]),
    'R3': dict(paint=('clear', 'blue'), body=[BLUE], accent=[BLUE]),
    'R4': dict(paint=('purple', 'white'), body=[(137, 73, 239)], accent=[WHITE], tone_body=[(137, 73, 239)]),
    'R5': dict(paint=('blue', 'white'), body=[BLUE], accent=[WHITE]),
    'R6': dict(paint=('black', 'white'), body=[(32, 32, 32)], accent=[WHITE]),
    'R0': dict(paint=('black', 'orange'), body=[(32, 32, 32)], accent=[(228, 155, 50)]),
    'C-flat': dict(paint=('orange', 'yellow'), body=[(188, 117, 36)], accent=[(239, 228, 117)]),
    'C-round': dict(paint=('black', 'red'), body=[(29, 28, 28)], accent=[(121, 40, 14)], tone_accent=[(121, 40, 14)]),
    'A-LT': dict(paint=('white', 'red'), body=[WHITE], accent=[(187, 64, 13)]),
    'dome-alt-clear': dict(paint=('clear', 'black'), body=[(32, 32, 32)], accent=[(32, 32, 32)]),
}
for k, v in DOMES.items(): v['labeled'] = True; v['title'] = f'{k} dome' if k != 'dome-alt-clear' else 'A-LT dome, clear colourway'

def dome_markers(name, box):
    """Seat at the bottom; arm and antenna sockets on the dome's top surface, found from its silhouette."""
    x0, y0, x1, y1 = [v for v in box]
    x0 += 4; y0 += 4; x1 -= 4; y1 -= 4  # undo the extract padding
    import subprocess
    from PIL import Image
    S = 2
    subprocess.run(['rsvg-convert', '-z', str(S), f'raw/{name}.svg', '-o', '/tmp/dm.png'], check=True)
    a = Image.open('/tmp/dm.png').split()[-1]
    def top_at(x):
        px = int((x - (x0 - 4)) * S)
        for py in range(a.height):
            if a.getpixel((px, py)) > 128: return (y0 - 4) + py / S
        return y0
    w = x1 - x0; cx = (x0 + x1) / 2
    al, ar = cx - 0.29 * w, cx + 0.29 * w
    return {'body': (x0, y1, w, 1), 'arm-left': (al - 1, top_at(al) + 3, 2, 2),
            'arm-right': (ar - 1, top_at(ar) + 3, 2, 2), 'antenna': (cx - 1, top_at(cx) + 2, 2, 2)}

BODIES = {
    'R-body': dict(paint=('white', 'gray'), body='white',
                   m={'dome': (239.2, 362.0, 389.3, 1), 'legs': (230.6, 384.2, 405.0, 144.0), 'extender': (301.9, 789.2, 263.9, 1),
                      'tools-left': (266.3, 401.3, 31.4, 263.8), 'tools-right': (570.0, 401.3, 31.4, 263.8), 'tow': (628.5, 700, 1, 1)}),
    'C-body': dict(paint=('white', 'gray'), body='white', accent=[(139, 144, 159)],
                   m={'dome': (761.0, 459.5, 369.0, 1), 'legs': (755.5, 481.3, 380.0, 128.0), 'extender': (823.0, 800.7, 243.7, 1),
                      'tow': (1130.0, 700, 1, 1)}),
    'A-LT-body': dict(paint=('white', 'red'), labeled=True, body=[(255, 255, 255)], accent=[(207, 32, 5)],
                      m={'dome': (1302.0, 332.4, 443.8, 1), 'legs': (1296.4, 493.9, 455.0, 124.0), 'extender': (1321.7, 789.7, 404.3, 1),
                         'tow': (1745.8, 700, 1, 1)}),
}
LEGS = {
    'R-leg': dict(src='R-leg', paint=('white', 'blue'), body='white', accent=[(16, 26, 118)],
                  m={'body': (319.3, 1135.5, 8.0, 48.0), 'acc': (253.0, 1135.5, 1, 48.0)}),
    'C-leg': dict(src='C-leg', paint=('white', 'yellow'), body='white', accent=[(243, 227, 101)],
                  m={'body': (1474.3, 1273.6, 8.0, 66.9), 'acc': (1385.3, 1273.6, 1, 66.9)}),
    'A-LT-leg': dict(src='A-LT-leg', paint=('white', 'red'), body='white', accent=[(207, 32, 5)],
                     m={'body': (2469.7, 1335.5, 7.0, 49.0), 'acc': (2324.0, 1335.5, 1, 49.0)}),
    'R-center-leg': dict(src='R-foot', paint=('white', 'blue'), body='white', m={}),
    'C-center-wheel': dict(src='C-wheel', paint=('gray', 'black'), body=[(144, 149, 165), (140, 147, 165)], m={}),
}
EXTRAS = {
    'C-arm-left': dict(paint=('gray', 'gray'), body=[(151, 151, 157), (131, 133, 138)], m={'dome': (2124.7, 568.2, 7, 11)}),
    'C-arm-right': dict(paint=('gray', 'gray'), body=[(151, 151, 157), (131, 133, 138)], m={'dome': (2163.3, 568.2, 7, 11)}),
    'C-antenna': dict(m={'dome': (2145.9, 261.6, 6, 1)}),
    'extender': dict(src='dark-stack', m={'body': (1974.3, 779.1, 353.0, 1)}),
    'jet': dict(src='jet-left', m={'leg': (3216.0, 496.6, 27.0, 46.0), 'glow': (3060.0, 740.0, 40.0, 40.0)}),
    'blaster': dict(src='blaster-left', m={'leg': (2626.0, 465.0, 10.0, 50.0), 'glow': (2548.0, 868.0, 20.0, 20.0)}),
    'tool-articulated-arm': dict(m={'body': (3623.5, 1318.7, 26.3, 16.5)}),
}
for t in ['computer-terminal', 'power-charge', 'data-probe', 'grasping-arm', 'utility-saw']:
    EXTRAS[f'tool-{t}'] = dict(m={})
SIDE = {'R-leg-side': 'R-center-leg', 'R-center-leg-side': 'R-foot-tilted', 'C-leg-side': 'C-center-leg',
        'C-wheel-side': 'C-wheel-tilted', 'A-LT-leg-side': 'A-LT-center', 'C-arm-straight': 'C-arm-straight'}

boxes = json.load(open('raw/boxes.json'))
style = X.root.get('style', '')
report = {}

def used_defs(svg):
    """The sheet's <defs>, cut down to what this file references."""
    text = ET.tostring(svg, encoding='unicode')
    want = set(re.findall(r'url\(#([^)]+)\)', text))
    defs = copy.deepcopy(X.defs)
    byid = {d.get('id'): d for d in defs}
    todo = list(want)
    while todo:
        d = byid.get(todo.pop())
        ref = d is not None and (d.get('{http://www.w3.org/1999/xlink}href') or d.get('href'))
        if ref and ref[1:] not in want: want.add(ref[1:]); todo.append(ref[1:])
    for d in list(defs):
        if d.get('id') not in want: defs.remove(d)
    return defs

def emit(name, src, cfg, markers, folder=OUT, mark=None, scale=1.0):
    box = boxes[src]
    groups = X.piece(X.SEL[src])
    if mark: mark(name, groups)
    if scale != 1.0:
        # drawn at a different scale from the rest: shrink it about the origin, with its frame and mounts
        wrap = ET.Element(f'{{{NS}}}g', {'transform': f'scale({scale})'})
        for g in groups: wrap.append(g)
        groups = [wrap]
        box = [v * scale for v in box]
        markers = {k: tuple(v * scale for v in r) for k, r in markers.items()}
    svg, counts = svg_for(groups, box, cfg, name, markers, style)
    defs = used_defs(svg)
    if len(defs): svg.append(defs)
    write(svg, f'{folder}/{name}.svg')
    report[name] = counts

for name, cfg in DOMES.items():
    emit(name, name, cfg, dome_markers(name, boxes[name]))
def mark(els, what):
    for g in els:
        for e in leaves(g):
            if rgb(style_get(e, 'fill') or '') is not None: e.set('data-x', what)

def mark_bodies(name, groups):
    g = groups[0]
    kids = list(g)
    if name == 'R-body':
        mark([kids[4], kids[5]], 'detail')   # the two pills across the top
        mark([kids[17]], 'panels')           # the lower row of grey boxes
    if name == 'A-LT-body':
        for grille in g.iter():
            if grille.get('id') in ('upper-grille', 'lower-grille'):
                for e in leaves(grille):
                    if near(rgb(style_get(e, 'fill') or ''), (207, 32, 5)): e.set('data-x', 'strips')

for name, cfg in BODIES.items():
    emit(name, name, cfg, cfg['m'], mark=mark_bodies)
for name, cfg in LEGS.items():
    x0, y0, x1, y1 = boxes[cfg['src']]
    m = dict(cfg['m']); m['ground'] = (x0 + 4, y1 - 4, x1 - x0 - 8, 1)
    emit(name, cfg['src'], cfg, m)
for name, cfg in EXTRAS.items():
    src = cfg.get('src', name)
    m = dict(cfg['m'])
    if name.startswith('tool-') and not m:
        x0, y0, x1, y1 = boxes[src]
        m['body'] = ((x0 + x1) / 2 - 4, y1 - 4 - 1, 8, 1)
    emit(name, src, cfg, m)
for name, src in SIDE.items():
    emit(name, src, {}, {}, f'{OUT}/side')

# BB units. Each drawing is one colourway, drawn as is (no recolour classes). The first colourway of each
# shape is the shape's own file; the others are named after their catalog part.
# The sheet's BB parts are drawn larger than the astromech parts. Droid Depot gives an R unit as about 12.5 in
# tall and 8.5 in wide (the R parts here: about 70 units an inch) and a BB unit as about 10 in tall and 7 in
# wide, so the BB parts shrink to match.
BB_SCALE = 0.78
BB = {
    # shape file: [(piece, catalog id, (main, trim)), ...]
    'BB-rings-body': [('bb-body-1', 'body-bb-rings-black', ('white', 'black')), ('bb-body-2', 'body-bb-rings-purple', ('white', 'purple')),
                      ('bb-body-3', 'body-bb-rings-amber', ('white', 'amber'))],
    'BB-hub-body': [('bb-body-8', 'body-bb-hub-orange', ('white', 'orange')), ('bb-body-7', 'body-bb-hub-purple', ('purple', 'white')),
                    ('bb-body-9', 'body-bb-hub-black', ('black', 'gray'))],
    'BB-wedge-body': [('bb-body-4', 'body-bb-wedge-orange', ('orange', 'black'))],
    'BB-plain-body': [('bb-body-5', 'body-bb-plain-blue', ('blue', 'gray'))],
    'BB-cutaway-body': [('bb-body-6', 'body-bb-cutaway-amber', ('amber', 'white'))],
    'BB-round-head': [('bb-round-3', 'dome-bb-round-white', ('white', 'amber')), ('bb-round-1', 'dome-bb-round-orange', ('orange', 'silver')),
                      ('bb-round-2', 'dome-bb-round-black', ('black', 'silver')), ('bb-round-4', 'dome-bb-round-purple', ('purple', 'white'))],
    'BB-flat-head': [('bb-flat-1', 'dome-bb-flat-black', ('black', 'blue')), ('bb-flat-2', 'dome-bb-flat-purple', ('purple', 'blue')),
                     ('bb-flat-3', 'dome-bb-flat-white', ('white', 'orange'))],
    'BB-tall-head': [('bb-tall-1', 'dome-bb-tall-blue', ('blue', 'black')), ('bb-tall-2', 'dome-bb-tall-white', ('white', 'gray')),
                     ('bb-tall-3', 'dome-bb-tall-amber', ('amber', 'gray'))],
}
for shape, ways in BB.items():
    for i, (src, cid, paint) in enumerate(ways):
        x0, y0, x1, y1 = [v + d for v, d in zip(boxes[src], (4, 4, -4, -4))]
        if shape.endswith('body'):
            d = x1 - x0
            # the head sits on the top of the sphere, sunk in a little so it reads as seated
            m = {'head': ((x0 + x1) / 2 - 1, y0 + 0.025 * d, 2, 1), 'ground': (x0, y1, d, 1)}
        else:
            m = {'body': (x0, y1, x1 - x0, 1)}
        name = shape if i == 0 else cid
        emit(name, src, {'paint': paint, 'title': f"{shape.replace('-', ' ')}, {paint[0]} and {paint[1]}"}, m, scale=BB_SCALE)

# the tow cable and crate: its own file, same scale; the fitting end hooks to the body
tow = ET.parse('tow-and-crate.svg').getroot()
kids = [copy.deepcopy(c) for c in tow]
svg, counts = svg_for(kids, (0, 0, 479, 356), {'title': 'Tow cable and crate'}, 'tow-cable', {'body': (5, 7, 1, 31), 'ground': (294, 351, 180, 1)})
write(svg, f'{OUT}/tow-cable.svg')

print(json.dumps(report, indent=0))
