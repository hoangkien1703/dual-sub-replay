#!/usr/bin/env python3
"""
Redraw the website's PNG and ICO icons, which Google Search needs, from the SVG logos in site/.

Run it after site/favicon.svg or site/favicon-tiny.svg changes, and commit the two files it writes:
  site/favicon-192.png  192 from favicon.svg, the real logo with the wave
  site/favicon.ico      48 from favicon.svg; 16 and 32 from the simpler favicon-tiny.svg

Needs two packages that CI does not install: python3 -m pip install cairosvg pillow

Usage:
  python3 tools/search_icons.py
"""

import io
from pathlib import Path

import cairosvg
from PIL import Image

SITE = Path(__file__).resolve().parents[1] / "site"


def draw(name, size):
    png = cairosvg.svg2png(url=str(SITE / name), output_width=size, output_height=size)
    return Image.open(io.BytesIO(png)).convert("RGBA")


def main():
    draw("favicon.svg", 192).save(SITE / "favicon-192.png", optimize=True)
    small = [draw("favicon-tiny.svg", 16), draw("favicon-tiny.svg", 32)]
    draw("favicon.svg", 48).save(
        SITE / "favicon.ico", sizes=[(16, 16), (32, 32), (48, 48)], append_images=small
    )


if __name__ == "__main__":
    main()
