"""Nine of a demo's screenshots on one sheet: python tools/sheet.py ports/fabric-1.21.1/run-demo [prefix of the shots, s_ with shaders]"""
import sys
from PIL import Image
at, pre = sys.argv[1] + '/', sys.argv[2] if len(sys.argv) > 2 else ''
w, h = 640, 360
sheet = Image.new('RGB', (w * 3, h * 3))
for i, name in enumerate('1_single 5_gear 9_ender 9_barrel 9_barrel_side 9_shulker 4_dark_torch 2_double_cramped 1_carrying'.split()):
    sheet.paste(Image.open(f'{at}screenshots/{pre}{name}.png').convert('RGB').resize((w, h)), (i % 3 * w, i // 3 * h))
sheet.save(at + 'sheet.png')
