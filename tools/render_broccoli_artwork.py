"""Rebrand the original photo artwork before packaging the Android APK."""
from pathlib import Path
import cv2
import numpy as np
from PIL import Image, ImageDraw, ImageFont

res = Path(__file__).resolve().parents[1] / "app/src/main/res"
font_path = "/usr/share/fonts/truetype/dejavu/DejaVuSansCondensed-Bold.ttf"
if not Path(font_path).exists():
    font_path = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"

def rebrand(im, region, text_region):
    im = im.convert("RGB")
    arr = np.array(im)
    x0,y0,x1,y1 = region
    crop = arr[y0:y1,x0:x1]
    # Remove cream and dark lettering, leaving the photographic wall intact.
    gray = cv2.cvtColor(crop, cv2.COLOR_RGB2GRAY)
    mask = np.zeros(arr.shape[:2], dtype=np.uint8)
    mask[y0:y1,x0:x1] = ((gray > 218) | (gray < 105)).astype(np.uint8)*255
    mask = cv2.dilate(mask, np.ones((5,5), np.uint8))
    clean = Image.fromarray(cv2.inpaint(arr, mask, 7, cv2.INPAINT_TELEA))
    x0,y0,x1,y1 = text_region
    draw = ImageDraw.Draw(clean)
    lines = ["BROCCOLI'S", "ULTIMATE", "EXPERIENCE"]
    colors = [(255,248,226),(66,65,46),(66,65,46)]
    heights = [0.42,0.27,0.27]
    y = y0
    for line, color, fraction in zip(lines, colors, heights):
        height = int((y1-y0)*fraction)
        font = ImageFont.truetype(font_path, max(10,height))
        bbox = font.getbbox(line)
        layer = Image.new("RGBA",(bbox[2]-bbox[0],bbox[3]-bbox[1]))
        ImageDraw.Draw(layer).text((-bbox[0],-bbox[1]),line,font=font,fill=color+(255,))
        width = min(x1-x0, int(layer.width*height/layer.height))
        layer = layer.resize((width,height),Image.Resampling.LANCZOS)
        clean.paste(layer,(x0+(x1-x0-width)//2,y),layer)
        y += height + max(2,int((y1-y0)*0.02))
    return clean

splash_path = res/"drawable-nodpi/splash_successo.png"
logo_path = res/"drawable-nodpi/logo_successo.png"
splash = Image.open(splash_path)
assert splash.size == (720,1280), splash.size
splash = rebrand(splash,(285,295,662,549),(294,302,655,543))
logo = Image.open(logo_path)
assert logo.size == (520,510), logo.size
logo = rebrand(logo,(43,105,495,408),(52,110,486,397))
splash.save(splash_path)
logo.save(logo_path)
# Match the original square portrait crop and regenerate every density.
square = splash.crop((0,170,720,890))
for folder in res.glob("mipmap-*"):
    for path in folder.glob("ic_launcher*.png"):
        with Image.open(path) as old:
            size = old.size
        square.resize(size,Image.Resampling.LANCZOS).save(path)
        print(path, size)
print("Artwork Broccoli's Ultimate Experience generated.")
