"""Paints the Windows desktop wallpapers: python3 tools/skins/wallpapers.py -> app/src/main/assets/wallpapers"""
import numpy as np, os
from PIL import Image
W, H = 1920, 1200
x, y = np.meshgrid(np.linspace(0, W / H, W, dtype=np.float32), np.linspace(0, 1, H, dtype=np.float32))
rng = np.random.default_rng(7)
def noise1(at, seed, octaves=6, rough=.5):
    r = np.random.default_rng(seed); out = 0; amp = 1; total = 0
    for o in range(octaves):
        g = r.random(4096, dtype=np.float32); i = np.floor(at).astype(int); f = at - i; f = f * f * (3 - 2 * f)
        out = out + amp * (g[i % 4096] * (1 - f) + g[(i + 1) % 4096] * f); total += amp; amp *= rough; at = at * 2 + 13.7
    return out / total
def noise2(u, v, seed, octaves=5):
    r = np.random.default_rng(seed); g = r.random((256, 256), dtype=np.float32); out = 0; amp = 1; total = 0
    for o in range(octaves):
        i, j = np.floor(u).astype(int), np.floor(v).astype(int); a, b = u - i, v - j; a, b = a * a * (3 - 2 * a), b * b * (3 - 2 * b); i &= 255; j &= 255; k, l = (i + 1) & 255, (j + 1) & 255
        out = out + amp * ((g[j, i] * (1 - a) + g[j, k] * a) * (1 - b) + (g[l, i] * (1 - a) + g[l, k] * a) * b); total += amp; amp *= .5; u, v = u * 2 + 5.3, v * 2 + 9.1
    return out / total
S = lambda a, b, v: (lambda t: t * t * (3 - 2 * t))(np.clip((v - a) / (b - a), 0, 1))
C = lambda *c: np.array(c, np.float32)
def save(name, img):
    img = np.clip(img, 0, 1); img = img + (rng.random((H, W, 1), dtype=np.float32) - .5) / 128
    d = f'app/src/main/assets/wallpapers/{name}'; os.makedirs(d, exist_ok=True)
    Image.fromarray((np.clip(img, 0, 1) * 255).astype(np.uint8)).save(d + '/image.jpg', quality=90)
def silk(name, deep, body, light, seed):
    """Folded ribbons of light sweeping through the dark."""
    img = np.zeros((H, W, 3), np.float32) + deep * (1.25 - y)[..., None]
    for k in range(9):
        r = np.random.default_rng(seed + k); t = k / 8
        base = .30 + .52 * t + .13 * np.sin(x * (1.6 + r.random()) + r.random() * 6 + t * 2.2) + .05 * np.sin(x * 4.1 + r.random() * 6) - .16 * (x - .8)
        thick = .10 + .12 * r.random() + .05 * np.sin(x * 2 + k)
        d = (y - base) / thick; sheet = S(0, .03, d) * np.exp(-np.maximum(d, 0) * 1.5)
        strong = (.35 + .65 * S(0, .9, x) * S(1.65, .7, x)) * (.55 + .45 * np.sin(x * 2.3 + k * 1.3) ** 2)
        img = img * (1 - sheet * .55 * strong)[..., None] + body * (sheet * strong * .75)[..., None]
        img += light * (np.exp(-(d * thick * 330) ** 2) * strong * .85)[..., None] + body * (np.exp(-np.abs(d) * 2.4) * .10 * strong)[..., None]
    save(name, img * (1 - .45 * ((x - .8) ** 2 + (y - .5) ** 2))[..., None])
def range_(img, base, height, scale, seed, color, rim, sharp=.52):
    line = base - height * noise1(x[0] * scale + seed, seed, 8, sharp); d = y - line[None]; inside = S(0, .0018, d)
    return line, d, img * (1 - inside)[..., None] + (color * (1 + .0 * d)[..., None]) * inside[..., None] + rim * (np.exp(-np.maximum(d, 0) * 60) * inside * .30)[..., None]
def frost():
    img = C(.012, .03, .085) * (1.5 - y)[..., None] + C(.02, .16, .24) * S(.1, .75, y)[..., None]
    n = rng.random((H, W), dtype=np.float32); star = (n > .9994) * rng.random((H, W), dtype=np.float32)
    from PIL import ImageFilter
    glow = np.asarray(Image.fromarray((star * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(1)), np.float32) / 255
    img += (star * .8 + glow * 3.2)[..., None] * C(.8, .92, 1) * S(.72, .3, y)[..., None]
    for k, (c, h) in enumerate(((C(.10, .95, .62), .44), (C(.15, .62, 1.), .34), (C(.35, .95, .85), .52))):
        low = h + .10 * np.sin(x * 2.1 + k * 2) + .05 * np.sin(x * 5.3 + k); rays = .45 + .55 * noise1(x * 26 + low * 9 + k * 50, 30 + k, 3); d = low - y
        img += c * (S(-.012, .02, d) * np.exp(-np.maximum(d, 0) * (6 + 2 * k)) * rays * .52 * (.35 + .65 * noise1(x * 2 + k * 9, 40 + k, 2)))[..., None]
    mx, my = 1.28, .20; r = np.hypot(x - mx, y - my); img += C(.55, .78, 1) * (np.exp(-r * 9) * .30)[..., None]; img = img + (C(.93, .97, 1) * (.86 + .14 * noise2(x * 30, y * 30, 3))[..., None] - img) * S(.0575, .055, r)[..., None]
    for i, (b, h, s) in enumerate(((.78, .42, 2.4), (.90, .40, 3.3))):
        line, d, img = range_(img, b, h, s, 11 + i * 6, C(.045, .10, .19) / (1 + i * .7), C(.25, .6, .9))
        snow = noise2(x * 13 + d * 5, y * 9 + 3 * i, 60 + i, 6) - d * 2.4; face = noise2(x * 24 - d * 20, y * 20, 70 + i, 5)
        img = img + (C(.55, .74, .92) * (.35 + .75 * face)[..., None] / (1 + i * .35) - img) * (S(.36, .46, snow) * S(0, .003, d) * .85)[..., None]
    fog = noise2(x * 3, y * 7, 90) * S(.62, 1, y); img = img * (1 - fog * .5)[..., None] + C(.16, .36, .52) * (fog * .55)[..., None]
    save('wallpaper-5', img)
def ember():
    img = C(.05, .012, .012) * (1.3 - y)[..., None] + C(.75, .17, .02) * (np.exp(-np.abs(y - .70) * 5.5) * np.exp(-((x - .85) * 1.25) ** 2))[..., None]
    smoke = noise2(x * 3 + .7 * noise2(x * 4, y * 4, 5), y * 4, 8, 6); img *= (.40 + 1.15 * smoke)[..., None]
    for i, (b, h, s) in enumerate(((.80, .38, 2.6), (.92, .34, 3.7))):
        line, d, img = range_(img, b, h, s, 23 + i * 7, C(.055, .018, .016) / (1 + i), C(1, .35, .06))
        crack = np.abs(noise2(x * 7 + d * 3, y * 11, 80 + i, 5) - .5); img += C(1, .32, .04) * (np.exp(-crack * 95) * S(.02, .10, d) * np.exp(-d * 3.2) * (.95 - .25 * i) * S(.42, .62, noise2(x * 3, y * 3, 33 + i, 3)))[..., None]
    pic = np.zeros((H, W), np.float32)
    for _ in range(420):
        a, b, s, v = rng.random() * W, H * rng.random() ** .7, .6 + 2.0 * rng.random() ** 3, .25 + .75 * rng.random()
        x0, x1, y0, y1 = int(max(0, a - 12)), int(min(W, a + 13)), int(max(0, b - 12)), int(min(H, b + 13)); q, p = np.mgrid[y0:y1, x0:x1]
        pic[y0:y1, x0:x1] += v * np.exp(-(((p - a) + (q - b) * .5) ** 2 + ((q - b) * .55) ** 2) / (2 * s * s))
    save('wallpaper-6', img + C(1, .52, .14) * pic[..., None])
if __name__ == '__main__':
    silk('wallpaper-4', C(.004, .030, .014), C(.03, .50, .16), C(.35, 1., .45), 100)
    frost(); ember()
    silk('wallpaper-7', C(.006, .020, .070), C(.05, .27, .86), C(.55, .80, 1.), 240)
