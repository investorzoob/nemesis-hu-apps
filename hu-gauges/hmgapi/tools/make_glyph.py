#!/usr/bin/env python3
"""Draw the white gauge line icon (transparent PNG) that tools/mkicon.sh turns into the
all-apps tile. Needs Pillow.   make_glyph.py <out.png>"""
import math, sys
from PIL import Image, ImageDraw
S, SC = 128, 4   # draw 4x, then shrink for smooth edges
im = Image.new("RGBA", (S * SC, S * SC), (0, 0, 0, 0))
d = ImageDraw.Draw(im)
cx, cy, r, w = 64 * SC, 76 * SC, 48 * SC, 8 * SC
d.arc((cx - r, cy - r, cx + r, cy + r), 180 + 10, 360 - 10, fill=(255, 255, 255, 255), width=w)
a = math.radians(-50)   # needle up and to the right
d.line((cx, cy, cx + 38 * SC * math.cos(a), cy + 38 * SC * math.sin(a)), fill=(255, 255, 255, 255), width=7 * SC)
d.ellipse((cx - 8 * SC, cy - 8 * SC, cx + 8 * SC, cy + 8 * SC), fill=(255, 255, 255, 255))
im.resize((S, S), Image.LANCZOS).save(sys.argv[1])
