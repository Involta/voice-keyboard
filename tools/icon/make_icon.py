"""Involta Voice Keyboard: foreground/monochrome vector drawables + preview PNG.

Text "voice" from Noto Sans Bold converted to outlines (fontTools).
Usage: python make_icon.py <font.ttf> <res_dir> <preview.png>
"""
import sys
from fontTools.ttLib import TTFont
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen
from fontTools.pens.basePen import BasePen
from PIL import Image, ImageDraw

font_path, res_dir, preview_path = sys.argv[1:4]
TEXT = "voice"
TEXT_W = 42.0          # dp, ~64% of the 66dp safe zone
TRACK = 0.04           # extra letter spacing, em
KB = dict(x=32.0, y=29.0, w=44.0, h=31.0, r=6.0, stroke=4.0)
KEY = 6.0
DOT_GAP = 5.0          # dp between keyboard stroke bottom and the top of the "i" dot
TEXT_COLOR = "#FF1C1C1E"
KB_COLOR = "#FF000000"

font = TTFont(font_path)
gs = font.getGlyphSet()
cmap = font.getBestCmap()
upm = font["head"].unitsPerEm
names = [cmap[ord(c)] for c in TEXT]
hmtx = font["hmtx"]

# Text width in font units (advances + tracking, minus side bearings at ends).
adv = [hmtx[n][0] for n in names]
lsb0 = hmtx[names[0]][1]
glyf = font["glyf"]
last = glyf[names[-1]]
rsb_last = adv[-1] - last.xMax
total_units = sum(adv) + TRACK * upm * (len(names) - 1) - lsb0 - rsb_last
scale = TEXT_W / total_units

# Vertical: top of the tallest glyph ("i" dot) sits DOT_GAP below the keyboard.
y_max = max(glyf[n].yMax for n in names)
kb_bottom = KB["y"] + KB["h"] + KB["stroke"] / 2
top = kb_bottom + DOT_GAP
baseline = top + y_max * scale
x0 = 54.0 - TEXT_W / 2 - lsb0 * scale


def glyph_transforms():
    x = x0
    for n, a in zip(names, adv):
        yield n, (scale, 0, 0, -scale, x, baseline)
        x += (a + TRACK * upm) * scale


# --- SVG path data for the text ---
parts = []
for n, t in glyph_transforms():
    pen = SVGPathPen(gs, ntos=lambda v: ("%.2f" % v).rstrip("0").rstrip("."))
    gs[n].draw(TransformPen(pen, t))
    parts.append(pen.getCommands())
text_path = "".join(parts)

# --- keyboard: outline, 2 rows x 4 keys, space bar ---
kx, ky, kw, kh, kr = KB["x"], KB["y"], KB["w"], KB["h"], KB["r"]
outline = (f"M{kx+kr},{ky}L{kx+kw-kr},{ky}A{kr},{kr} 0,0 1,{kx+kw},{ky+kr}"
           f"L{kx+kw},{ky+kh-kr}A{kr},{kr} 0,0 1,{kx+kw-kr},{ky+kh}"
           f"L{kx+kr},{ky+kh}A{kr},{kr} 0,0 1,{kx},{ky+kh-kr}"
           f"L{kx},{ky+kr}A{kr},{kr} 0,0 1,{kx+kr},{ky}Z")
inner_l = kx + 6.0
inner_r = kx + kw - 6.0
gap = (inner_r - inner_l - 4 * KEY) / 3
rows_y = [ky + 5.5, ky + 5.5 + KEY + 2.5]
keys = []
for ry in rows_y:
    for i in range(4):
        keys.append((inner_l + i * (KEY + gap), ry, KEY, KEY))
space_y = rows_y[1] + KEY + 2.5
keys.append((inner_l + KEY + gap, space_y, 2 * KEY + gap, 3.5))
keys_path = "".join(f"M{x:.2f},{y:.2f}h{w:.2f}v{h:.2f}h{-w:.2f}z" for x, y, w, h in keys)


def vector(kb_color, text_color, comment):
    return f"""<?xml version="1.0" encoding="utf-8"?>
<!-- Involta Voice Keyboard: {comment} (108dp, safe zone 66dp). «voice» — Noto Sans Bold в контурах (OFL). -->
<!-- Сгенерировано скриптом из make_icon.py, не правьте вручную. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp" android:height="108dp"
    android:viewportWidth="108" android:viewportHeight="108">
    <path android:strokeColor="{kb_color}" android:strokeWidth="{KB['stroke']}" android:fillColor="#00000000"
        android:strokeLineJoin="round"
        android:pathData="{outline}"/>
    <path android:fillColor="{kb_color}"
        android:pathData="{keys_path}"/>
    <path android:fillColor="{text_color}"
        android:pathData="{text_path}"/>
</vector>
"""


with open(f"{res_dir}/drawable/ic_launcher_foreground.xml", "w", encoding="utf-8", newline="\n") as f:
    f.write(vector(KB_COLOR, TEXT_COLOR, "передний слой иконки"))
with open(f"{res_dir}/drawable/ic_launcher_monochrome.xml", "w", encoding="utf-8", newline="\n") as f:
    f.write(vector("#FFFFFFFF", "#FFFFFFFF", "monochrome-слой"))

# --- preview ---
S = 16  # px per dp for supersampling (108dp -> 1728px)


class PolyPen(BasePen):
    def __init__(self, gs):
        super().__init__(gs)
        self.contours, self.cur = [], []

    def _moveTo(self, p):
        self.cur = [p]

    def _lineTo(self, p):
        self.cur.append(p)

    def _curveToOne(self, p1, p2, p3):
        p0 = self.cur[-1]
        for i in range(1, 13):
            t = i / 12
            mt = 1 - t
            self.cur.append((mt**3*p0[0] + 3*mt*mt*t*p1[0] + 3*mt*t*t*p2[0] + t**3*p3[0],
                             mt**3*p0[1] + 3*mt*mt*t*p1[1] + 3*mt*t*t*p2[1] + t**3*p3[1]))

    def _qCurveToOne(self, p1, p2):
        p0 = self.cur[-1]
        for i in range(1, 13):
            t = i / 12
            mt = 1 - t
            self.cur.append((mt*mt*p0[0] + 2*mt*t*p1[0] + t*t*p2[0], mt*mt*p0[1] + 2*mt*t*p1[1] + t*t*p2[1]))

    def _closePath(self):
        self.contours.append(self.cur)
        self.cur = []

    _endPath = _closePath


img = Image.new("RGB", (108 * S, 108 * S), "white")
d = ImageDraw.Draw(img)
sw = KB["stroke"] * S
d.rounded_rectangle([kx * S, ky * S, (kx + kw) * S, (ky + kh) * S], radius=kr * S, outline="black", width=int(sw))
# PIL draws the outline inside the box; shift by half the stroke to match Android (stroke centred).
img2 = Image.new("RGB", img.size, "white")
d2 = ImageDraw.Draw(img2)
h = sw / 2
d2.rounded_rectangle([kx * S - h, ky * S - h, (kx + kw) * S + h, (ky + kh) * S + h], radius=kr * S + h, outline="black", width=int(sw))
img, d = img2, d2
for x, y, w, hh in keys:
    d.rectangle([x * S, y * S, (x + w) * S, (y + hh) * S], fill="black")


def area(c):
    return sum(c[i][0] * c[i - 1][1] - c[i - 1][0] * c[i][1] for i in range(len(c))) / 2


for n, t in glyph_transforms():
    pen = PolyPen(gs)
    gs[n].draw(TransformPen(pen, t))
    cs = [[(x * S, y * S) for x, y in c] for c in pen.contours if len(c) > 2]
    outer_sign = 1 if area(max(cs, key=lambda c: abs(area(c)))) > 0 else -1
    for c in sorted(cs, key=lambda c: -abs(area(c))):
        d.polygon(c, fill=(0x1C, 0x1C, 0x1E) if (area(c) > 0) == (outer_sign > 0) else "white")

# Visible part of an adaptive icon: central 72dp of 108dp.
crop = img.crop((18 * S, 18 * S, 90 * S, 90 * S)).resize((192, 192), Image.LANCZOS)
sheet = Image.new("RGB", (192 * 2 + 48 * 3, 192 + 96), (0x9E, 0xA3, 0xA8))
sq_mask = Image.new("L", (192, 192), 0)
ImageDraw.Draw(sq_mask).rounded_rectangle([0, 0, 191, 191], radius=40, fill=255)
ci_mask = Image.new("L", (192, 192), 0)
ImageDraw.Draw(ci_mask).ellipse([0, 0, 191, 191], fill=255)
sheet.paste(crop, (48, 48), sq_mask)
sheet.paste(crop, (48 * 2 + 192, 48), ci_mask)
sheet.save(preview_path)
print("scale", scale, "baseline", baseline, "text x", x0, "keys gap", gap)
