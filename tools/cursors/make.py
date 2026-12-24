"""Draws the pointer set: every shape in a 26x26 box, 4 pixels per unit, white on black with soft edges.
python3 tools/cursors/make.py  ->  app/src/main/res/drawable-nodpi/deck_cursors.png"""
from PIL import Image, ImageDraw
import math
U, SS, OUT = 26, 32, 4   # units, drawing pixels per unit, final pixels per unit
N = U * SS

class Shape:
    def __init__(s): s.black, s.white = Image.new('L', (N, N)), Image.new('L', (N, N)); s.b, s.w = ImageDraw.Draw(s.black), ImageDraw.Draw(s.white)
    def disc(s, d, x, y, r, v=255): d.ellipse([(x - r) * SS, (y - r) * SS, (x + r) * SS, (y + r) * SS], fill=v)
    def line(s, d, pts, width, v=255):
        for (x0, y0), (x1, y1) in zip(pts, pts[1:]):
            n = max(1, int(math.hypot(x1 - x0, y1 - y0) * 8))
            for i in range(n + 1): s.disc(d, x0 + (x1 - x0) * i / n, y0 + (y1 - y0) * i / n, width / 2, v)
    def poly(s, pts, edge=1.0):
        """White polygon with a black edge that lies outside of it."""
        s.line(s.b, pts + pts[:1], edge * 2); s.b.polygon([(x * SS, y * SS) for x, y in pts], fill=255)
        s.w.polygon([(x * SS, y * SS) for x, y in pts], fill=255)
    def stroke(s, pts, width, edge=1.0): s.line(s.b, pts, width + edge * 2); s.line(s.w, pts, width)
    def finish(s):
        size = U * OUT
        a = s.black.resize((size, size), Image.BOX); w = s.white.resize((size, size), Image.BOX); out = Image.new('RGBA', (size, size))
        pa, pw = a.load(), w.load()
        for y in range(size):
            for x in range(size):
                if pa[x, y]: v = min(255, round(255 * pw[x, y] / pa[x, y])); out.putpixel((x, y), (v, v, v, pa[x, y]))
        return out

def turn(pts, angle, cx=13, cy=13):
    c, k = math.cos(math.radians(angle)), math.sin(math.radians(angle))
    return [(cx + (x - cx) * c - (y - cy) * k, cy + (x - cx) * k + (y - cy) * c) for x, y in pts]

ARROW = [(2, 3.2), (2, 17.3), (5.3, 14.2), (7.75, 19.9), (9.9, 19), (7.5, 13.4), (12.1, 13.4)]
def arrow(): s = Shape(); s.poly(ARROW, 1.0); return s
def double(angle):
    s = Shape(); s.poly(turn([(13, 3), (17.2, 7.6), (14.1, 7.6), (14.1, 18.4), (17.2, 18.4), (13, 23), (8.8, 18.4), (11.9, 18.4), (11.9, 7.6), (8.8, 7.6)], angle)); return s
def ring(s, cx, cy, r, width):
    s.b.ellipse([(cx - r - width / 2 - 1) * SS, (cy - r - width / 2 - 1) * SS, (cx + r + width / 2 + 1) * SS, (cy + r + width / 2 + 1) * SS], fill=255)
    k = r - width / 2 - 1; s.b.ellipse([(cx - k) * SS, (cy - k) * SS, (cx + k) * SS, (cy + k) * SS], fill=0)
    for i in range(720):  # a tail that fades, like the busy ring of a PC
        t = i / 720; a = 2 * math.pi * t - math.pi / 2
        s.disc(s.w, cx + r * math.cos(a), cy + r * math.sin(a), width / 2, int(60 + 195 * t))
def hand():
    s = Shape()
    parts = [([(9, 3.6), (9, 14)], 2.5), ([(12, 9.4), (12, 14)], 2.4), ([(14.8, 10.1), (14.8, 14)], 2.4), ([(17.4, 11.2), (17.4, 15)], 2.2), ([(5.1, 12.7), (8.6, 17.2)], 2.3)]
    palm = [(8, 12.5), (18.3, 12.5), (18.3, 16.5), (16.6, 20), (16.6, 22.4), (9.4, 22.4), (9.4, 20.4), (7.4, 17.4)]
    for p, w in parts: s.line(s.b, p, w + 2)
    s.line(s.b, palm + palm[:1], 2); s.b.polygon([(x * SS, y * SS) for x, y in palm], fill=255)
    for p, w in parts: s.line(s.w, p, w)
    s.w.polygon([(x * SS, y * SS) for x, y in palm], fill=255)
    for x, y in ((10.55, 9.5), (13.4, 9.5), (16.15, 10.3)): s.line(s.w, [(x, y), (x, 14.6)], .7, 0)
    return s
def beam():
    s = Shape()
    for p in ([(13, 4.5), (13, 21.5)], [(10, 3.6), (12, 3.6), (13, 4.6), (14, 3.6), (16, 3.6)], [(10, 22.4), (12, 22.4), (13, 21.4), (14, 22.4), (16, 22.4)]): s.stroke(p, 1.1, .85)
    return s
def fleur():
    s = Shape(); arm = [(13, 2.6), (16.4, 6.4), (14, 6.4), (14, 12)]
    pts = []
    for q in range(4): pts += turn([(12, 12), (12, 6.4), (9.6, 6.4), (13, 2.6), (16.4, 6.4), (14, 6.4), (14, 12)], 90 * q)
    s.poly(pts); return s
def cross(): s = Shape(); s.stroke([(13, 3.5), (13, 22.5)], 1.1, .85); s.stroke([(3.5, 13), (22.5, 13)], 1.1, .85); return s
def no():
    s = Shape(); r = 8
    pts = [(13 + r * math.cos(i * math.pi / 60), 13 + r * math.sin(i * math.pi / 60)) for i in range(121)]; k = r * .7071
    s.line(s.b, pts, 4.4); s.line(s.b, [(13 - k, 13 - k), (13 + k, 13 + k)], 4.4); s.line(s.w, pts, 2.4); s.line(s.w, [(13 - k, 13 - k), (13 + k, 13 + k)], 2.4); return s
def help_():
    s = arrow(); pts = [(15.4 + 3 * math.cos(a), 6.4 + 3 * math.sin(a)) for a in [math.radians(v) for v in range(180, 415, 10)]]
    pts = [(x + 2.4, y - .4) for x, y in pts] + [(17.8, 10), (17.8, 11.6)]; s.stroke(pts, 1.7, .9); s.stroke([(17.8, 14.6), (17.8, 14.7)], 1.9, .9); return s
def busy(): s = Shape(); ring(s, 13, 13, 7, 3.2); return s
def working(): s = arrow(); t = Shape(); ring(t, 18.6, 7.2, 3.7, 2); from PIL import ImageChops as C; s.black, s.white = C.lighter(s.black, t.black), C.lighter(s.white, t.white); return s
def move():
    s = Shape()
    for q in range(4): s.stroke(turn([(5, 9.5), (5, 5), (9.5, 5)], 90 * q), 1.8)
    s.stroke([(13, 10.5), (13, 15.5)], 1.3); s.stroke([(10.5, 13), (15.5, 13)], 1.3); return s

# Same order as SHAPES in PointerShapes.java, with the hot spot there.
SET = [arrow, hand, beam, busy, working, lambda: double(90), lambda: double(0), lambda: double(-45), lambda: double(45), fleur, cross, no, help_, move]
if __name__ == '__main__':
    cell = U * OUT; sheet = Image.new('RGBA', (cell * len(SET), cell))
    for i, make in enumerate(SET): sheet.paste(make().finish(), (i * cell, 0))
    import os; os.makedirs('app/src/main/res/drawable-nodpi', exist_ok=True); sheet.save('app/src/main/res/drawable-nodpi/deck_cursors.png'); print(sheet.size)
