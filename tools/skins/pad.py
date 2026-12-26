"""One-time: splits the green controller into a dark body and its lights, and writes the violet logo and icons.
python3 tools/skins/pad.py <folder with the green originals: deck_logo.png and mipmap-*/>"""
import glob, os, sys
import numpy as np
from PIL import Image, ImageFilter
RES = 'app/src/main/res/'

def split(image):
    """Body without lights; lights as white (R) and coloured (G) light with their cover (A)."""
    a = np.asarray(image.convert('RGBA')).astype(float) / 255
    r, g, b, alpha = a[..., 0], a[..., 1], a[..., 2], a[..., 3]
    other = np.maximum(r, b)
    lead = np.clip(g - other, 0, 1)
    # Leaves the teal triangle alone: there blue is close to green and far above red.
    teal = np.clip(((b - r) - 0.18) / 0.12, 0, 1)
    lead = lead * (1 - teal)
    lead = np.where(lead < 0.015, 0, lead)
    white = np.minimum(r, b) * np.clip(lead * 6, 0, 1) * 0.55
    body = np.stack([np.where(lead > 0, np.minimum(r, g - lead), r), g - lead, np.where(lead > 0, np.minimum(b, g - lead), b)], -1)
    gray = body.mean(-1, keepdims=True)
    lit = np.clip(lead * 5, 0, 1)[..., None]
    # Under a bright light the plastic is dark, not white.
    body = body * (1 - lit) + np.minimum(gray, 0.10) * lit
    return body, lead, white, alpha

def tint(body, lead, white, colour, power=1.0):
    light = lead[..., None] * np.array(colour) * 1.25 + white[..., None]
    return np.clip(body + light * power, 0, 1)

def save(rgb, alpha, path):
    Image.fromarray((np.dstack([rgb, alpha]) * 255 + .5).clip(0, 255).astype('uint8'), 'RGBA').save(path)

VIOLET = (0.62, 0.30, 1.0)
if __name__ == '__main__':
    source = sys.argv[1]
    logo = Image.open(source + '/deck_logo.png')
    body, lead, white, alpha = split(logo)
    save(tint(body, lead, white, VIOLET), alpha, RES + 'drawable-nodpi/deck_logo.png')
    save(body, alpha, RES + 'drawable-nodpi/deck_pad_body.png')
    # Straight colour for the light: how white it is, and how strong.
    strong = np.clip(lead * 1.25 + white, 0, 1) * alpha
    whiteness = np.where(strong > 0, white / np.maximum(lead * 1.25 + white, 1e-3), 0)
    save(np.dstack([whiteness, 1 - whiteness, np.zeros_like(white)]), strong, RES + 'drawable-nodpi/deck_pad_lights.png')
    for path in glob.glob(source + '/mipmap-*/*.png'):
        image = Image.open(path)
        b, l, w, a = split(image)
        save(tint(b, l, w, VIOLET), a, RES + path[len(source) + 1:])
