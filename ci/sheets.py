"""Prints small contact sheets of the screenshots as base64, so they can be reviewed from the log alone."""
import base64, glob, io, os
from PIL import Image
files = [f for f in sorted(glob.glob('shots/*.png')) if os.path.basename(f)[:3] == 'dx-' or os.path.basename(f)[:2] in ('05', '30', '31', '37', '00', '21', '22', '24', '26', '60', '79', '80', '81', '82', '83', '84', '85', '86', '87', '88', '61', '62', '63', '64', '66', '69', '70', '71', '72', '73', '74', '75', '76', '77', '78') or 'FAIL' in f or 'CRASH' in f]
for start in range(0, len(files), 6):
    group = files[start:start + 6]
    sheet = Image.new('RGB', (1608, 504 * ((len(group) + 1) // 2)))
    for i, f in enumerate(group):
        shot = Image.open(f).convert('RGB'); shot.thumbnail((800, 500)); sheet.paste(shot, (i % 2 * 804, i // 2 * 504))
    out = io.BytesIO(); sheet.save(out, 'WEBP', quality=60)
    data = base64.b64encode(out.getvalue()).decode()
    print('SHEET', start // 6, ' '.join(map(os.path.basename, group)))
    for i in range(0, len(data), 4000): print('B64', start // 6, data[i:i + 4000])
