#!/usr/bin/env python3
"""Generate launcher icons for com.lingguang.toolkit from the AI icon artwork.

Source: media-generation-lingguang-toolkit-icon-0-92d929d2-....webp (1600x1600,
golden open box + light burst on deep violet, full-bleed rounded square).

Outputs (into app/src/main/res/):
  mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher.png        48/72/96/144/192
  mipmap-*/ic_launcher_round.png                                 same art (launcher masks to circle)
  mipmap-xxxhdpi/ic_launcher_foreground.png                      432x432, art scaled to the
                                                                 adaptive safe zone (66/108dp)
  mipmap-xxxhdpi/ic_launcher_background.png                      432x432 solid #180446 (sampled
                                                                 from the artwork corners, so the
                                                                 foreground's violet field blends
                                                                 with no seam)
  mipmap-anydpi-v26/ic_launcher.xml + ic_launcher_round.xml      adaptive icon XML
  drawable/app_icon.png                                          512x512, in-app header/about use

Previews (for visual inspection, not shipped):
  icon-source/preview-legacy-xxxhdpi.png
  icon-source/preview-adaptive.png   (foreground over background, squircle mask approx.)
  icon-source/preview-round.png      (circle mask)
"""
import os
from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
SRC = os.path.join(HERE, "media-generation-lingguang-toolkit-icon-0-92d929d2-f803-42c7-ae94-80505c2e9856.webp")
RES = os.path.join(ROOT, "app", "src", "main", "res")
BG = (24, 4, 70)  # #180446, sampled from artwork corners

DENSITIES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}

art = Image.open(SRC).convert("RGB")
assert art.size == (1600, 1600), art.size

for dens, size in DENSITIES.items():
    d = os.path.join(RES, f"mipmap-{dens}")
    os.makedirs(d, exist_ok=True)
    small = art.resize((size, size), Image.LANCZOS)
    small.save(os.path.join(d, "ic_launcher.png"))
    small.save(os.path.join(d, "ic_launcher_round.png"))

# Adaptive foreground: 432x432 transparent canvas, art scaled to the 66dp
# safe zone of the 108dp adaptive canvas (432 * 66 / 108 = 264).
FG = 432
fg = Image.new("RGBA", (FG, FG), (0, 0, 0, 0))
inner = art.resize((264, 264), Image.LANCZOS).convert("RGBA")
fg.paste(inner, ((FG - 264) // 2, (FG - 264) // 2), inner)
xxx = os.path.join(RES, "mipmap-xxxhdpi")
fg.save(os.path.join(xxx, "ic_launcher_foreground.png"))
bg = Image.new("RGB", (FG, FG), BG)
bg.save(os.path.join(xxx, "ic_launcher_background.png"))

anydpi = os.path.join(RES, "mipmap-anydpi-v26")
os.makedirs(anydpi, exist_ok=True)
for name in ("ic_launcher", "ic_launcher_round"):
    with open(os.path.join(anydpi, f"{name}.xml"), "w") as f:
        f.write(
            '<?xml version="1.0" encoding="utf-8"?>\n'
            '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
            '    <background android:drawable="@mipmap/ic_launcher_background" />\n'
            '    <foreground android:drawable="@mipmap/ic_launcher_foreground" />\n'
            "</adaptive-icon>\n"
        )

# In-app artwork (header / about).
os.makedirs(os.path.join(RES, "drawable"), exist_ok=True)
art.resize((512, 512), Image.LANCZOS).save(os.path.join(RES, "drawable", "app_icon.png"))

# ---- previews for visual inspection ----
art192 = art.resize((192, 192), Image.LANCZOS)
art192.save(os.path.join(HERE, "preview-legacy-xxxhdpi.png"))

comp = Image.new("RGB", (FG, FG), BG)
comp.paste(fg, (0, 0), fg)
# approximate the adaptive squircle mask with a rounded rect
mask = Image.new("L", (FG, FG), 0)
ImageDraw.Draw(mask).rounded_rectangle([0, 0, FG - 1, FG - 1], radius=96, fill=255)
out = Image.new("RGB", (FG, FG), (255, 255, 255))
out.paste(comp, (0, 0), mask)
out.save(os.path.join(HERE, "preview-adaptive.png"))

circ = Image.new("L", (192, 192), 0)
ImageDraw.Draw(circ).ellipse([0, 0, 191, 191], fill=255)
rnd = Image.new("RGB", (192, 192), (255, 255, 255))
rnd.paste(art192, (0, 0), circ)
rnd.save(os.path.join(HERE, "preview-round.png"))
print("icons written")
