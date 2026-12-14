#!/usr/bin/env python3
"""Convert the iOS illustrations Android uses (SVG) into vector drawables.

The SVGs in `ios_app/Syll/Resources/Assets.xcassets/Illustrations` are the source (ios_app docs/DESIGN_SYSTEM.md 4.7).
This writes `app/src/main/res/drawable/<name>.xml` (generated: never edit by hand). To use another illustration, add its
name to ART and run:

    python3 tools/svg2vector/convert.py

Only what those files use is supported: path, rect, circle, ellipse, g, clipPath, and rotate/translate/scale. Anything
else stops the script.
"""

from __future__ import annotations

import sys
import xml.etree.ElementTree as ET
from pathlib import Path
import re

ART = ["ringcards-spot", "box-card-spot", "newmeaning-spot", "jar-spot",
       "tier-0-spot", "tier-1-spot", "tier-2-spot", "tier-3-spot", "tier-4-spot", "tier-5-spot", "tier-6-spot", "tier-7-spot",
       "mic-spot", "trophy-small", "plane-fly"]

ROOT = Path(__file__).resolve().parent.parent.parent
SOURCE = ROOT.parent / "ios_app" / "Syll" / "Resources" / "Assets.xcassets" / "Illustrations"
# Every avatar pattern (iOS design/avatars/gen.py), written as avatar_<name>.xml.
AVATARS = SOURCE.parent / "Avatars"
OUT = ROOT / "app" / "src" / "main" / "res" / "drawable"
SVG = "{http://www.w3.org/2000/svg}"
INHERITED = ["fill", "fill-opacity", "stroke", "stroke-width", "stroke-opacity", "stroke-linecap", "stroke-linejoin"]
IGNORED = {"id", "transform", "clip-path", "d", "x", "y", "width", "height", "rx", "ry", "cx", "cy", "r"}


def num(value: float) -> str:
    return f"{value:.3f}".rstrip("0").rstrip(".") if "." in f"{value:.3f}" else str(value)


def ellipse_path(cx: float, cy: float, rx: float, ry: float) -> str:
    return (f"M{num(cx - rx)},{num(cy)}a{num(rx)},{num(ry)} 0 1,0 {num(2 * rx)},0"
            f"a{num(rx)},{num(ry)} 0 1,0 {num(-2 * rx)},0z")


def rect_path(x: float, y: float, w: float, h: float, r: float) -> str:
    r = min(r, w / 2, h / 2)
    if r == 0:
        return f"M{num(x)},{num(y)}h{num(w)}v{num(h)}h{num(-w)}z"
    arc = lambda dx, dy: f"a{num(r)},{num(r)} 0 0,1 {num(dx)},{num(dy)}"
    return (f"M{num(x + r)},{num(y)}h{num(w - 2 * r)}{arc(r, r)}v{num(h - 2 * r)}{arc(-r, r)}"
            f"h{num(2 * r - w)}{arc(-r, -r)}v{num(2 * r - h)}{arc(r, -r)}z")


def shape_path(el: ET.Element) -> str:
    f = lambda name: float(el.get(name, 0))
    match el.tag.removeprefix(SVG):
        case "path":
            return el.get("d")
        case "rect":
            return rect_path(f("x"), f("y"), f("width"), f("height"), f("rx"))
        case "circle":
            return ellipse_path(f("cx"), f("cy"), f("r"), f("r"))
        case "ellipse":
            return ellipse_path(f("cx"), f("cy"), f("rx"), f("ry"))
    sys.exit(f"Unsupported element: {el.tag}")


def groups(transform: str | None) -> list[str]:
    """One <group> per transform function, outermost first, as SVG applies them."""
    out = []
    for name, args in re.findall(r"(\w+)\(([^)]*)\)", transform or ""):
        v = [float(a) for a in re.split(r"[\s,]+", args.strip())]
        if name == "translate":
            out.append(f'android:translateX="{num(v[0])}" android:translateY="{num(v[1] if len(v) > 1 else 0)}"')
        elif name == "scale":
            out.append(f'android:scaleX="{num(v[0])}" android:scaleY="{num(v[-1])}"')
        elif name == "rotate":
            px, py = v[1:] if len(v) == 3 else (0, 0)
            out.append(f'android:rotation="{num(v[0])}" android:pivotX="{num(px)}" android:pivotY="{num(py)}"')
        else:
            sys.exit(f"Unsupported transform: {name}")
    return out


def path_xml(el: ET.Element, style: dict[str, str], pad: str) -> str:
    attrs = [f'android:pathData="{shape_path(el)}"']
    fill = style.get("fill", "#000000")
    if fill != "none":
        attrs.append(f'android:fillColor="{fill}"')
        if "fill-opacity" in style:
            attrs.append(f'android:fillAlpha="{float(style["fill-opacity"])}"')
    if style.get("stroke", "none") != "none":
        attrs.append(f'android:strokeColor="{style["stroke"]}"')
        attrs.append(f'android:strokeWidth="{num(float(style.get("stroke-width", 1)))}"')
        if "stroke-opacity" in style:
            attrs.append(f'android:strokeAlpha="{float(style["stroke-opacity"])}"')
        if "stroke-linecap" in style:
            attrs.append(f'android:strokeLineCap="{style["stroke-linecap"]}"')
        if "stroke-linejoin" in style:
            attrs.append(f'android:strokeLineJoin="{style["stroke-linejoin"]}"')
    return f"{pad}<path\n" + "\n".join(f"{pad}    {a}" for a in attrs) + " />\n"


def render(el: ET.Element, style: dict[str, str], clips: dict[str, str], depth: int) -> str:
    if el.tag in (SVG + "defs", SVG + "clipPath"):
        return ""
    unknown = set(el.attrib) - IGNORED - set(INHERITED)
    if unknown:
        sys.exit(f"Unsupported attributes: {unknown}")
    style = style | {k: el.get(k) for k in INHERITED if el.get(k) is not None}
    opening = groups(el.get("transform"))
    clip = el.get("clip-path")
    if clip and not opening:
        opening = [""]
    pad = lambda d: "    " * d
    out = ""
    for i, attrs in enumerate(opening):
        out += f"{pad(depth + i)}<group{' ' + attrs if attrs else ''}>\n"
    inner = depth + len(opening)
    if clip:
        out += f'{pad(inner)}<clip-path android:pathData="{clips[clip[5:-1]]}" />\n'
    if el.tag == SVG + "g":
        out += "".join(render(child, style, clips, inner) for child in el)
    else:
        out += path_xml(el, style, pad(inner))
    for i in reversed(range(len(opening))):
        out += f"{pad(depth + i)}</group>\n"
    return out


def convert(name: str, source: Path = SOURCE, prefix: str = "") -> None:
    root = ET.parse(source / f"{name}.imageset" / f"{name}.svg").getroot()
    x, y, w, h = (float(v) for v in root.get("viewBox").split())
    clips = {c.get("id"): " ".join(shape_path(s) for s in c) for c in root.iter(SVG + "clipPath")}
    body = "".join(render(child, {}, clips, 2) for child in root)
    target = OUT / f"{prefix}{name.replace('-', '_')}.xml"
    target.write_text(
        '<?xml version="1.0" encoding="utf-8"?>\n'
        "<!-- Generated by tools/svg2vector/convert.py from the iOS illustration. Do not edit. -->\n"
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
        f'    android:width="{num(w)}dp"\n    android:height="{num(h)}dp"\n'
        f'    android:viewportWidth="{num(w)}"\n    android:viewportHeight="{num(h)}">\n'
        f'    <group android:translateX="{num(-x)}" android:translateY="{num(-y)}">\n{body}    </group>\n</vector>\n'
    )
    print(target.relative_to(ROOT))


for art in ART:
    convert(art)
for folder in sorted(AVATARS.glob("*.imageset")):
    convert(folder.stem, AVATARS, "avatar_")
