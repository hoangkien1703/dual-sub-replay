#!/usr/bin/env python3
"""
Draw the New Year and Tết (Spring Festival, Seollal) logo layers from one set of shapes.

Writes the app's vector drawables (app/src/main/res/drawable/ic_holiday_*.xml) and the website's logos
(site/new-year-logo.svg, site/tet-logo.svg), so the app and the site always match. Every layer uses the logo's
4..94 canvas: the logo square is 18..90 and the player plate 30..78, like the Christmas hat
(docs/specs/2026-12-15-new-year-and-tet-logos.md). Owner picks 2026-12-15: fireworks for New Year, blossoms for Tết.

Usage:
  python3 tools/holiday_logo_art.py          # write the files
  python3 tools/holiday_logo_art.py --check  # exit 1 if a written file is out of date
"""

import math
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DRAWABLE = ROOT / "app/src/main/res/drawable"
SITE = ROOT / "site"


def num(value):
    text = f"{value:.2f}".rstrip("0").rstrip(".")
    return "0" if text in ("-0", "") else text


def circle(cx, cy, r):
    return (
        f"M{num(cx - r)},{num(cy)} A{num(r)},{num(r)} 0 1 1 {num(cx + r)},{num(cy)} "
        f"A{num(r)},{num(r)} 0 1 1 {num(cx - r)},{num(cy)} Z"
    )


def ellipse(cx, cy, rx, ry, rotation):
    """An ellipse whose long axis (ry) points `rotation` degrees clockwise from straight up."""
    a = math.radians(rotation)
    dx, dy = ry * math.sin(a), -ry * math.cos(a)
    p1, p2 = (cx + dx, cy + dy), (cx - dx, cy - dy)
    arc = f"A{num(ry)},{num(rx)} {num(rotation - 90)} 1 1"
    return f"M{num(p1[0])},{num(p1[1])} {arc} {num(p2[0])},{num(p2[1])} {arc} {num(p1[0])},{num(p1[1])} Z"


def polygon(points):
    return "M" + " L".join(f"{num(x)},{num(y)}" for x, y in points) + " Z"


def fill(d, color, alpha=1.0):
    return ("fill", d, color, alpha)


def stroke(d, color, width):
    return ("stroke", d, color, width)


def group(translate, scale, children):
    return ("group", translate, scale, children)


def star(cx, cy, r, color, rotation=0):
    points = []
    for i in range(8):
        a = math.radians(rotation + i * 45)
        rr = r if i % 2 == 0 else r * 0.3
        points.append((cx + rr * math.sin(a), cy - rr * math.cos(a)))
    return fill(polygon(points), color)


def ray(cx, cy, angle, r0, r1, w0, w1):
    a = math.radians(angle)
    ux, uy = math.cos(a), math.sin(a)
    nx, ny = -uy, ux
    bx, by = cx + r0 * ux, cy + r0 * uy
    tx, ty = cx + r1 * ux, cy + r1 * uy
    return polygon([
        (bx + nx * w0 / 2, by + ny * w0 / 2),
        (tx + nx * w1 / 2, ty + ny * w1 / 2),
        (tx + ux * w1 * 0.6, ty + uy * w1 * 0.6),
        (tx - nx * w1 / 2, ty - ny * w1 / 2),
        (bx - nx * w0 / 2, by - ny * w0 / 2),
    ])


def burst(cx, cy, radius, count, color, tip, inner, rotation=0, core="#FFF8E1", width=2.4):
    """A two-ring firework: long tapered streaks with bright tips, short streaks between them and a white core."""
    shapes = [fill(circle(cx, cy, radius * 0.5), "#FFFFFF", 0.18)]
    for i in range(count):
        angle = rotation + i * 360 / count
        long = i % 2 == 0
        reach = radius if long else radius * 0.86
        w = width if long else width * 0.85
        shapes.append(fill(ray(cx, cy, angle, radius * 0.42, reach, 0.7, w), color))
        a = math.radians(angle)
        tip_at = reach + width * 0.95
        shapes.append(fill(circle(cx + tip_at * math.cos(a), cy + tip_at * math.sin(a), width * (0.6 if long else 0.48)), tip))
    for i in range(count):
        angle = rotation + 180 / count + i * 360 / count
        shapes.append(fill(ray(cx, cy, angle, radius * 0.2, radius * 0.5, 0.4, width * 0.6), inner))
    shapes += [fill(circle(cx, cy, radius * 0.2), core), fill(circle(cx, cy, radius * 0.1), "#FFFFFF")]
    return shapes


def fireworks():
    """New Year: a gold burst at the top right with the dotted trail of its rocket, and a pink one at the top left."""
    shapes = [
        fill(circle(63.5, 36.5, 0.6), "#FFE082", 0.5),
        fill(circle(65.6, 34.1, 0.8), "#FFE082", 0.7),
        fill(circle(68.0, 31.5, 1.0), "#FFF3C4", 0.9),
    ]
    shapes += burst(77, 22.5, 13, 14, "#FFC107", "#FFF3C4", "#FFFFFF", rotation=6, width=2.6)
    shapes += burst(27, 26, 9.5, 12, "#FF4081", "#FFD1E3", "#FFE082", rotation=0, width=2.1, core="#FFE3EE")
    return shapes


def fireworks_sparkles():
    """New Year, square logo only: a small purple burst, sparkles and glitter on the logo square."""
    shapes = burst(80, 79, 6.5, 10, "#B388FF", "#EDE3FF", "#FFFFFF", rotation=18, width=1.6, core="#F3EDFF")
    shapes += [
        star(50, 23, 3.3, "#FFFFFF"),
        star(23, 49, 2.7, "#FFE082", 20),
        star(60, 84, 2.5, "#FFFFFF", 10),
        star(86, 52, 2.2, "#FFE082"),
        fill(circle(84, 37, 0.9), "#FFE082", 0.85),
        fill(circle(87, 42, 0.7), "#FFE082", 0.7),
        fill(circle(36, 82, 1.0), "#FF80AB", 0.8),
        fill(circle(22, 66, 0.9), "#FFFFFF", 0.8),
    ]
    return shapes


def flower(cx, cy, r, petal, center, rotation=0):
    shapes = []
    for i in range(5):
        angle = rotation + i * 72
        a = math.radians(angle)
        px, py = cx + r * 0.55 * math.sin(a), cy - r * 0.55 * math.cos(a)
        shapes.append(fill(ellipse(px, py, r * 0.5, r * 0.62, angle), petal))
    shapes.append(fill(circle(cx, cy, r * 0.26), center))
    return shapes


APRICOT, APRICOT_CENTER = "#FFC93C", "#E65100"
PEACH, PEACH_CENTER = "#F8A5C2", "#C2185B"


def blossoms():
    """Tết: a small branch of yellow apricot (mai) and pink peach (đào) flowers over the top-left corner."""
    branch = "#5D3A1A"
    shapes = [
        stroke("M6,44 C14,36 18,30 22,24 C27,16 34,12 46,9", branch, 2.6),
        stroke("M22,24 C17,20 15,14 16,8", branch, 1.8),
        stroke("M34,13 C36,18 40,21 44,22", branch, 1.6),
    ]
    shapes += flower(13, 37, 9, APRICOT, APRICOT_CENTER, 10)
    shapes += flower(25, 22, 10, PEACH, PEACH_CENTER, 30)
    shapes += flower(16, 10, 7, APRICOT, APRICOT_CENTER, 0)
    shapes += flower(40, 10, 8, APRICOT, APRICOT_CENTER, 20)
    shapes += flower(45, 22, 6.5, PEACH, PEACH_CENTER, 5)
    shapes += [fill(circle(31, 14, 2), "#7CB342"), fill(circle(8, 46, 1.8), "#7CB342")]
    return [group((8, 6), 0.82, shapes)]


def blossom_petals():
    """Tết, square logo only: petals on the logo square."""
    petals = [(62, 30, PEACH, 30), (82, 26, APRICOT, -20), (86, 58, PEACH, 40),
              (24, 74, APRICOT, 10), (56, 84, PEACH, -30), (76, 80, APRICOT, 60)]
    return [fill(ellipse(x, y, 1.6, 2.4, angle), color) for x, y, color, angle in petals]


LAYERS = {
    "ic_holiday_fireworks": ("New Year fireworks over the logo's top corners.", fireworks),
    "ic_holiday_fireworks_sparkles": ("New Year sparkles and a small burst on the logo square.", fireworks_sparkles),
    "ic_holiday_blossoms": ("Tết apricot and peach blossoms over the logo's top-left corner.", blossoms),
    "ic_holiday_blossom_petals": ("Tết blossom petals on the logo square.", blossom_petals),
}


def vector_body(shapes, indent):
    out = ""
    for shape in shapes:
        kind = shape[0]
        if kind == "fill":
            _, d, color, alpha = shape
            out += f"{indent}<path\n{indent}    android:fillColor=\"{color}\"\n"
            if alpha < 1:
                out += f"{indent}    android:fillAlpha=\"{num(alpha)}\"\n"
            out += f"{indent}    android:pathData=\"{d}\" />\n"
        elif kind == "stroke":
            _, d, color, width = shape
            out += (
                f"{indent}<path\n{indent}    android:strokeColor=\"{color}\"\n"
                f"{indent}    android:strokeWidth=\"{num(width)}\"\n{indent}    android:strokeLineCap=\"round\"\n"
                f"{indent}    android:pathData=\"{d}\" />\n"
            )
        else:
            _, (tx, ty), scale, children = shape
            out += (
                f"{indent}<group\n{indent}    android:translateX=\"{num(tx)}\"\n{indent}    android:translateY=\"{num(ty)}\"\n"
                f"{indent}    android:scaleX=\"{num(scale)}\"\n{indent}    android:scaleY=\"{num(scale)}\">\n"
                + vector_body(children, indent + "    ")
                + f"{indent}</group>\n"
            )
    return out


def vector(description, shapes):
    return (
        '<?xml version="1.0" encoding="utf-8"?>\n<!--\n'
        f"  {description}\n"
        "  Generated by tools/holiday_logo_art.py; edit the shapes there, not here. Drawn over the app logo on its\n"
        "  holiday days (ui/HolidayLogo.kt). Logo units: the logo square is 18..90 and the player plate 30..78. Every\n"
        "  holiday layer uses this same 4..94 canvas, so a layer can stick out of the logo's corners.\n-->\n"
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
        '    android:width="90dp"\n    android:height="90dp"\n'
        '    android:viewportWidth="90"\n    android:viewportHeight="90">\n'
        '    <group\n        android:translateX="-4"\n        android:translateY="-4">\n'
        + vector_body(shapes, "        ")
        + "    </group>\n</vector>\n"
    )


def svg_body(shapes):
    out = ""
    for shape in shapes:
        kind = shape[0]
        if kind == "fill":
            _, d, color, alpha = shape
            opacity = f' fill-opacity="{num(alpha)}"' if alpha < 1 else ""
            out += f'<path fill="{color}"{opacity} d="{d}"/>'
        elif kind == "stroke":
            _, d, color, width = shape
            out += f'<path fill="none" stroke="{color}" stroke-width="{num(width)}" stroke-linecap="round" d="{d}"/>'
        else:
            _, (tx, ty), scale, children = shape
            out += f'<g transform="translate({num(tx)},{num(ty)}) scale({num(scale)})">' + svg_body(children) + "</g>"
    return out


# The website logo (site/favicon.svg) on the 4..94 canvas, like site/holiday-logo.svg.
SITE_LOGO = (
    '<defs><radialGradient id="ocean" gradientUnits="userSpaceOnUse" cx="99" cy="1150" r="1080"><stop offset="0" stop-color="#1056b5"/><stop offset="0.24" stop-color="#0e64bf"/><stop offset="0.48" stop-color="#088bd2"/><stop offset="0.72" stop-color="#02b0df"/><stop offset="0.93" stop-color="#00c4df"/><stop offset="1" stop-color="#00c6de"/></radialGradient></defs>'
    '<g transform="translate(17.2353 17.2353) scale(0.0588235)"><rect x="13" y="13" width="1224" height="1224" rx="272" fill="url(#ocean)"/></g>'
)
SITE_PLATE = (
    '<g transform="translate(17.2353 17.2353) scale(0.0588235)"><path fill="#091c1e" fill-rule="evenodd" d="M384 344 H866 A169 169 0 0 1 1035 513 V737 A169 169 0 0 1 866 906 H384 A169 169 0 0 1 215 737 V513 A169 169 0 0 1 384 344 Z M468 586 V494 C468 444 518 411 563 435 L750 548 C780 565 761 614 711 614 C652 614 587 539 535 539 C504 539 484 561 468 586 Z M772 561 C816 602 802 647 751 674 L563 788 C518 814 463 779 463 728 V664 C463 602 512 558 575 586 C619 606 661 647 706 647 C760 647 794 607 772 561 Z"/></g>'
)


def site_logo(behind_plate, in_front):
    return (
        '<svg xmlns="http://www.w3.org/2000/svg" viewBox="4 4 90 90">'
        + SITE_LOGO
        + svg_body(behind_plate)
        + SITE_PLATE
        + svg_body(in_front)
        + "</svg>\n"
    )


def outputs():
    files = {}
    for name, (description, shapes) in LAYERS.items():
        files[DRAWABLE / f"{name}.xml"] = vector(description, shapes())
    files[SITE / "new-year-logo.svg"] = site_logo(fireworks_sparkles(), fireworks())
    files[SITE / "tet-logo.svg"] = site_logo(blossom_petals(), blossoms())
    return files


def main(argv):
    check = "--check" in argv
    stale = []
    for path, text in outputs().items():
        if check:
            if not path.exists() or path.read_text(encoding="utf-8") != text:
                stale.append(path.relative_to(ROOT))
        else:
            path.write_text(text, encoding="utf-8")
    if stale:
        print("Out of date (run python3 tools/holiday_logo_art.py):", *stale, sep="\n  ")
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
