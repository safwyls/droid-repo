"""Preview of the app's assembly rules: lines up each part's mount-* rects and renders the droid."""
import re, subprocess, sys
from PIL import Image

def marks(name):
    s = open(f'pack/{name}.svg').read()
    vb = [float(v) for v in re.search(r'viewBox="([^"]+)"', s).group(1).split()]
    m = {}
    for r in re.finditer(r'<rect id="mount-([\w-]+)" x="([-\d.]+)" y="([-\d.]+)" width="([\d.]+)" height="([\d.]+)"', s):
        x, y, w, h = map(float, r.groups()[1:])
        m[r.group(1)] = (x, y, x + w, y + h)
    return (vb[0], vb[1], vb[0] + vb[2], vb[1] + vb[3]), m

cx = lambda r: (r[0] + r[2]) / 2
cy = lambda r: (r[1] + r[3]) / 2

def scene(dome, body, leg, center=None, acc=(), tools=(), arms=False, antenna=False, extender=False, tow=False):
    """Pieces as (name, dx, dy, mirror) in scene units: x=0 is the droid's centre line, y=0 the ground."""
    out = []
    bvb, bm = marks(body); lvb, lm = marks(leg)
    # legs stand on the ground; the body hangs from them by its shoulder bumps
    ldy = -lvb[3]
    bdx = -cx(bm['legs'])
    bdy = (cy(lm['body']) + ldy) - cy(bm['legs'])
    ldx = (bm['legs'][0] + bdx) - lm['body'][0]
    if center:
        cvb, _ = marks(center); out.append((center, -cx(cvb), -cvb[3], False))
    if extender:
        evb, em = marks('extender')
        out.append(('extender', bm['extender'][0] + bdx + (bm['extender'][2] - bm['extender'][0]) / 2 - cx(em['body']), bm['extender'][1] + bdy - em['body'][1], False))
    out.append((body, bdx, bdy, False))
    if tow:
        tvb, tm = marks('tow-cable')
        out.append(('tow-cable', bm['tow'][0] + bdx - tm['body'][0], -tvb[3], False))
    out.append((leg, ldx, ldy, False)); out.append((leg, ldx, ldy, True))
    for i, t in enumerate(tools):
        tvb, tm = marks(t)
        side = 'tools-left' if i < 3 else 'tools-right'
        slot = bm[side]
        spread = [-12, 0, 12][i % 3]
        x = cx(slot) + bdx + spread
        out.append((t, x - cx(tm['body']), slot[3] + bdy - tm['body'][3], False))
    for a in acc:
        avb, am = marks(f'{a}-left')
        mx = lm['acc'][0] + ldx; my = cy(lm['acc']) + ldy
        out.append((f'{a}-left', mx - am['leg'][2], my - cy(am['leg']), False))
        out.append((f'{a}-left', mx - am['leg'][2], my - cy(am['leg']), True))
    dvb, dm = marks(dome)
    ddx = bm['dome'][0] + bdx + (bm['dome'][2] - bm['dome'][0]) / 2 - cx(dm['body'])
    ddy = bm['dome'][1] + bdy - dm['body'][1]
    out.append((dome, ddx, ddy, False))
    if arms:
        avb, am = marks('C-arm-left')
        out.append(('C-arm-left', dm['arm-left'][0] + ddx - am['dome'][2], cy(dm['arm-left']) + ddy - cy(am['dome']), False))
        out.append(('C-arm-left', dm['arm-left'][0] + ddx - am['dome'][2], cy(dm['arm-left']) + ddy - cy(am['dome']), True))
    if antenna:
        nvb, nm = marks('C-antenna')
        out.append(('C-antenna', cx(dm['antenna']) + ddx - cx(nm['dome']), dm['antenna'][1] + ddy - nm['dome'][3], False))
    return out

def render(pieces, out, k=0.5, pad=40):
    boxes = []
    for n, dx, dy, mir in pieces:
        vb, _ = marks(n)
        x0, x1 = vb[0] + dx, vb[2] + dx
        if mir: x0, x1 = -x1, -x0
        boxes.append((x0, vb[1] + dy, x1, vb[3] + dy))
    X0 = min(b[0] for b in boxes) - pad; Y0 = min(b[1] for b in boxes) - pad
    X1 = max(b[2] for b in boxes) + pad; Y1 = max(b[3] for b in boxes) + pad
    im = Image.new('RGBA', (int((X1 - X0) * k), int((Y1 - Y0) * k)), (60, 58, 54, 255))
    for (n, dx, dy, mir), b in zip(pieces, boxes):
        vb, _ = marks(n)
        w = int(round((vb[2] - vb[0]) * k))
        subprocess.run(['rsvg-convert', '-w', str(w), f'pack/{n}.svg', '-o', '/tmp/pc.png'], check=True)
        p = Image.open('/tmp/pc.png').convert('RGBA')
        if mir: p = p.transpose(Image.FLIP_LEFT_RIGHT)
        im.alpha_composite(p, (int(round((b[0] - X0) * k)), int(round((b[1] - Y0) * k))))
    # ground line
    from PIL import ImageDraw
    ImageDraw.Draw(im).line([(0, int(-Y0 * k)), (im.width, int(-Y0 * k))], fill=(255, 80, 80, 160), width=1)
    im.save(out)
    return im

if __name__ == '__main__':
    builds = [
        dict(dome='R2', body='R-body', leg='R-leg', center='R-center-leg'),
        dict(dome='C-flat', body='C-body', leg='C-leg', center='C-center-wheel', arms=True, antenna=True),
        dict(dome='A-LT', body='A-LT-body', leg='A-LT-leg'),
        dict(dome='A-LT', body='R-body', leg='R-leg', center='R-center-leg', acc=['jet']),
        dict(dome='R4', body='R-body', leg='R-leg', center='R-center-leg', acc=['blaster'], tools=['tool-articulated-arm', 'tool-computer-terminal', 'tool-power-charge', 'tool-data-probe', 'tool-grasping-arm', 'tool-utility-saw']),
        dict(dome='R5', body='C-body', leg='R-leg', center='R-center-leg', extender=True, tow=True),
    ]
    ims = [render(scene(**b), f'/tmp/a{i}.png', k=0.35) for i, b in enumerate(builds)]
    H = max(i.height for i in ims); W = sum(i.width for i in ims)
    sheet = Image.new('RGBA', (W, H), (60, 58, 54, 255)); x = 0
    for i in ims: sheet.alpha_composite(i, (x, H - i.height)); x += i.width
    sheet.convert('RGB').save('assembled.png'); print(sheet.size)
