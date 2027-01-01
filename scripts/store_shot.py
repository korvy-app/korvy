#!/usr/bin/env python3
"""Captioned Play screenshot in the style of the existing ones (navy, orange bar, headline, subtitle, phone frame).
usage: store_shot.py <screenshot.png> <out.png> <headline> <subtitle>"""
import sys
from PIL import Image, ImageDraw, ImageFilter, ImageFont

W, H = 1080, 1920
BG, BAR, HEAD, SUB = (30, 34, 56), (222, 156, 58), (245, 240, 232), (185, 182, 200)
FONT = "/System/Library/Fonts/HelveticaNeue.ttc"
ARROW_FONT = "/System/Library/Fonts/Supplemental/Arial Unicode.ttf"  # Helvetica Neue has no "→"


def text(draw, xy, t, font, fill):
    """Draws t, taking "→" from a font that has it."""
    x, y = xy
    arrow = ImageFont.truetype(ARROW_FONT, round(font.size * 1.3))
    for i, part in enumerate(t.split("→")):
        if i:
            draw.text((x + 2, y - font.size * 0.2), "→", font=arrow, fill=fill); x += draw.textlength("→", font=arrow) + 4
        draw.text((x, y), part, font=font, fill=fill); x += draw.textlength(part, font=font)


def wrap(draw, text, font, width):
    lines, line = [], ""
    for word in text.split():
        t = (line + " " + word).strip()
        if draw.textlength(t, font=font) <= width: line = t
        else: lines.append(line); line = word
    return lines + [line]


def main(src, out, headline, subtitle):
    im = Image.new("RGB", (W, H), BG)
    d = ImageDraw.Draw(im)
    d.rectangle((81, 96, 162, 105), fill=BAR)
    head = ImageFont.truetype(FONT, 76, index=1)  # Helvetica Neue Bold
    sub = ImageFont.truetype(FONT, 38, index=0)
    y = 146
    for line in wrap(d, headline, head, 920):
        text(d, (80, y), line, head, HEAD); y += 82
    y += 22
    for line in wrap(d, subtitle, sub, 920):
        text(d, (80, y), line, sub, SUB); y += 48
    # Phone: 646 px wide frame at x 217, top 588, 6 px bezel, soft shadow; the screen runs off the bottom.
    shot = Image.open(src).convert("RGB")
    sw = 634; sh = round(shot.height * sw / shot.width)
    shot = shot.resize((sw, sh), Image.LANCZOS)
    fx, fy, fw, fh, r = 217, 588, 646, sh + 12, 46
    shadow = Image.new("L", (W, H), 0)
    ImageDraw.Draw(shadow).rounded_rectangle((fx, fy + 10, fx + fw, fy + fh + 10), r, fill=150)
    shadow = shadow.filter(ImageFilter.GaussianBlur(40))
    im.paste(Image.new("RGB", (W, H), (12, 14, 26)), (0, 0), shadow)
    d = ImageDraw.Draw(im)
    d.rounded_rectangle((fx, fy, fx + fw, fy + fh), r, fill=(11, 13, 24))
    mask = Image.new("L", (sw, sh), 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, sw - 1, sh - 1), r - 6, fill=255)
    im.paste(shot, (fx + 6, fy + 6), mask)
    im.save(out)


if __name__ == "__main__":
    main(*sys.argv[1:5])
