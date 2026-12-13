# The project's icon: cuts the chest out of the demo's icon shot (gradlew runDemo -Pchest3d_demo_exit=true -Pchest3d_icon=true)
# and sets it on a gradient. python tools/make_icon.py run-demo/screenshots/icon.png icon.png   (needs Pillow)
import sys
from PIL import Image, ImageDraw, ImageFilter, ImageEnhance, ImageChops

shot, out = sys.argv[1], sys.argv[2]
SIZE, FILL = 512, 0.86
src = Image.open(shot).convert('RGB')
w, h = src.size

# the floor: what is dark and reached from the picture's edge
r, g, b = src.split()
bright = ImageChops.lighter(ImageChops.lighter(r, g), b).point(lambda v: 0 if v < 34 else 255)  # 255: not floor for sure
outside = bright.copy()
for seed in [(0, 0), (w - 1, 0), (0, h - 1), (w - 1, h - 1), (w // 2, 0), (w // 2, h - 1), (0, h // 2), (w - 1, h // 2)]:
    if outside.getpixel(seed) == 0:
        ImageDraw.floodfill(outside, seed, 128)
mask = outside.point(lambda v: 0 if v == 128 else 255)
# stray specks of floor noise: keep what survives a small erosion, grown back
core = mask.filter(ImageFilter.MinFilter(5)).filter(ImageFilter.MaxFilter(7))
mask = ImageChops.multiply(mask, core)
box = mask.getbbox()
print('chest box', box, 'of', src.size)

chest = src.copy()
chest = ImageEnhance.Brightness(chest).enhance(1.22)
chest = ImageEnhance.Contrast(chest).enhance(1.06)
chest = ImageEnhance.Color(chest).enhance(1.18)
chest.putalpha(mask)
chest = chest.crop(box)
k = SIZE * FILL / max(chest.size)
chest = chest.resize((round(chest.width * k), round(chest.height * k)), Image.LANCZOS)

# background: a cool glow behind the warm chest, dark to the corners
bg = Image.new('RGB', (SIZE, SIZE))
px = bg.load()
cx, cy, R = SIZE * 0.5, SIZE * 0.46, SIZE * 0.78
inner, outer = (58, 70, 132), (11, 12, 26)
for y in range(SIZE):
    for x in range(SIZE):
        d = min(1.0, ((x - cx) ** 2 + (y - cy) ** 2) ** 0.5 / R)
        t = d * d * (3 - 2 * d)
        px[x, y] = tuple(round(inner[i] + (outer[i] - inner[i]) * t) for i in range(3))

ox, oy = (SIZE - chest.width) // 2, (SIZE - chest.height) // 2
# a soft shadow, down and a little aside
shadow = Image.new('L', (SIZE, SIZE), 0)
shadow.paste(chest.getchannel('A'), (ox + 6, oy + 14))
shadow = shadow.filter(ImageFilter.GaussianBlur(14)).point(lambda v: int(v * 0.6))
bg = Image.composite(Image.new('RGB', (SIZE, SIZE), (4, 4, 10)), bg, shadow)
bg.paste(chest, (ox, oy), chest)
bg.save(out)
print('saved', out, bg.size)
