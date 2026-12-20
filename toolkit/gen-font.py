#!/usr/bin/env python3
"""Build res/font.png from toolkit/font-source.png (8x8 ASCII atlas,
16 columns, light glyphs on dark). Output: white glyphs on top,
black copy below for shadows."""
from PIL import Image

src = Image.open('toolkit/font-source.png').convert('RGBA')
img = Image.new('RGBA', (128, 96), (0, 0, 0, 0))
for code in range(32, 128):
    i = code - 32
    sx, sy = (i % 16) * 8, (i // 16) * 8
    for dy in range(8):
        for dx in range(8):
            r, g, b, a = src.getpixel((sx + dx, sy + dy))
            if r > 128:
                img.putpixel((sx + dx, sy + dy), (255, 255, 255, 255))
                img.putpixel((sx + dx, sy + dy + 48), (0, 0, 0, 255))
img.save('res/font.png', optimize=True)
print('res/font.png', img.size)
