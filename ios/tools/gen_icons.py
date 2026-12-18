#!/usr/bin/env python3
"""Generate the iOS app icon set (blue gradient, layered glass-style download glyph).

Requires Pillow. Run from anywhere:
    python ios/tools/gen_icons.py
Outputs:
    ios/LinkSaver/Resources/Assets.xcassets/AppIcon.appiconset/*
    ios/LinkSaver/Resources/Assets.xcassets/AccentColor.colorset/Contents.json
The generated PNGs are committed, so this script is only needed when changing the icon.
"""
from __future__ import annotations

import json
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "LinkSaver" / "Resources" / "Assets.xcassets"
APPICON = ASSETS / "AppIcon.appiconset"
ACCENT = ASSETS / "AccentColor.colorset"

S = 2048          # supersampled canvas
K = S / 1024.0    # design-space scale


def px(value: float) -> int:
    return int(round(value * K))


def make_icon() -> Image.Image:
    # Diagonal blue → indigo gradient.
    bg = Image.new("RGB", (S, S))
    pixels = bg.load()
    top = (10, 132, 255)
    bottom = (66, 72, 229)
    for y in range(S):
        row_t = (y / (S - 1)) * 0.55
        for x in range(S):
            t = (x / (S - 1)) * 0.45 + row_t
            pixels[x, y] = (
                int(top[0] + (bottom[0] - top[0]) * t),
                int(top[1] + (bottom[1] - top[1]) * t),
                int(top[2] + (bottom[2] - top[2]) * t),
            )
    base = bg.convert("RGBA")

    def blurred(color, box, radius, blur, layer=None):
        target = layer if layer is not None else base
        overlay = Image.new("RGBA", (S, S), (0, 0, 0, 0))
        draw = ImageDraw.Draw(overlay)
        draw.ellipse([px(v) for v in box], fill=color)
        overlay = overlay.filter(ImageFilter.GaussianBlur(px(blur)))
        target.alpha_composite(overlay)

    # Soft light from the top-left and a cool highlight from the top-right.
    blurred((255, 255, 255, 70), (-260, -320, 620, 520), 0, 150)
    blurred((130, 225, 255, 60), (650, -300, 1250, 260), 0, 130)
    # Darker depth in the lower-right corner.
    blurred((15, 18, 95, 80), (380, 520, 1450, 1450), 0, 180)

    # Translucent "glass" tile.
    tile_layer = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    td = ImageDraw.Draw(tile_layer)
    td.rounded_rectangle(
        [px(228), px(228), px(796), px(796)],
        radius=px(154),
        fill=(255, 255, 255, 34),
        outline=(255, 255, 255, 105),
        width=px(6),
    )
    tile_mask = Image.new("L", (S, S), 0)
    ImageDraw.Draw(tile_mask).rounded_rectangle(
        [px(228), px(228), px(796), px(796)], radius=px(154), fill=255
    )
    base.alpha_composite(tile_layer)

    # Specular streak clipped to the tile.
    sheen = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    ImageDraw.Draw(sheen).ellipse([px(-80), px(-200), px(620), px(330)], fill=(255, 255, 255, 64))
    sheen = sheen.filter(ImageFilter.GaussianBlur(px(55)))
    sheen.putalpha(Image.composite(sheen.getchannel("A"), Image.new("L", (S, S), 0), tile_mask))
    base.alpha_composite(sheen)

    # Download glyph.
    def draw_glyph(layer: Image.Image, fill):
        d = ImageDraw.Draw(layer)
        # Arrow shaft.
        d.rounded_rectangle([px(481), px(288), px(543), px(510)], radius=px(31), fill=fill)
        # Arrow head.
        d.polygon([(px(512), px(606)), (px(366), px(462)), (px(658), px(462))], fill=fill)
        # Rounded U-shaped tray.
        width = px(50)
        d.line([(px(340), px(630)), (px(340), px(566))], fill=fill, width=width)
        d.ellipse([px(315), px(541), px(365), px(591)], fill=fill)
        # Pillow draws arc strokes inward from the bounding box, so the bbox uses the
        # outer radius (75) to leave a 50-wide stroke centred on radius 50.
        d.arc([px(315), px(555), px(465), px(705)], start=90, end=180, fill=fill, width=width)
        d.line([(px(390), px(680)), (px(634), px(680))], fill=fill, width=width)
        d.arc([px(559), px(555), px(709), px(705)], start=0, end=90, fill=fill, width=width)
        d.line([(px(684), px(630)), (px(684), px(566))], fill=fill, width=width)
        d.ellipse([px(659), px(541), px(709), px(591)], fill=fill)

    shadow = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    draw_glyph(shadow, (10, 25, 80, 120))
    shadow = shadow.filter(ImageFilter.GaussianBlur(px(16)))
    shifted = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    shifted.alpha_composite(shadow, dest=(0, px(14)))
    base.alpha_composite(shifted)

    glyph = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    draw_glyph(glyph, (255, 255, 255, 255))
    base.alpha_composite(glyph)

    return base.convert("RGB").resize((1024, 1024), Image.Resampling.LANCZOS)


def write_json(path: Path, payload) -> None:
    path.write_text(json.dumps(payload, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def main() -> None:
    APPICON.mkdir(parents=True, exist_ok=True)
    ACCENT.mkdir(parents=True, exist_ok=True)

    master = make_icon()
    master.save(APPICON / "icon-1024.png", "PNG", optimize=True)

    images = []
    # (idiom, point size, scale, pixels)
    specs = [
        ("iphone", "20x20", "2x", 40),
        ("iphone", "20x20", "3x", 60),
        ("iphone", "29x29", "2x", 58),
        ("iphone", "29x29", "3x", 87),
        ("iphone", "40x40", "2x", 80),
        ("iphone", "40x40", "3x", 120),
        ("iphone", "60x60", "2x", 120),
        ("iphone", "60x60", "3x", 180),
        ("ipad", "20x20", "1x", 20),
        ("ipad", "20x20", "2x", 40),
        ("ipad", "29x29", "1x", 29),
        ("ipad", "29x29", "2x", 58),
        ("ipad", "40x40", "1x", 40),
        ("ipad", "40x40", "2x", 80),
        ("ipad", "76x76", "1x", 76),
        ("ipad", "76x76", "2x", 152),
        ("ipad", "83.5x83.5", "2x", 167),
    ]
    for idiom, size, scale, pixels in specs:
        filename = f"icon-{idiom}-{size.replace('.', '_')}@{scale}.png"
        master.resize((pixels, pixels), Image.Resampling.LANCZOS).save(
            APPICON / filename, "PNG", optimize=True
        )
        images.append({"idiom": idiom, "size": size, "scale": scale, "filename": filename})
    images.append({"idiom": "ios-marketing", "size": "1024x1024", "scale": "1x", "filename": "icon-1024.png"})

    write_json(APPICON / "Contents.json", {"images": images, "info": {"author": "xcode", "version": 1}})
    write_json(ASSETS / "Contents.json", {"info": {"author": "xcode", "version": 1}})

    accent = {
        "colors": [
            {
                "idiom": "universal",
                "color": {
                    "color-space": "srgb",
                    "components": {"red": "0.000", "green": "0.478", "blue": "1.000", "alpha": "1.000"},
                },
            },
            {
                "idiom": "universal",
                "appearances": [{"appearance": "luminosity", "value": "dark"}],
                "color": {
                    "color-space": "srgb",
                    "components": {"red": "0.039", "green": "0.518", "blue": "1.000", "alpha": "1.000"},
                },
            },
        ],
        "info": {"author": "xcode", "version": 1},
    }
    write_json(ACCENT / "Contents.json", accent)
    print(f"Wrote AppIcon ({len(images)} images) to {APPICON}")


if __name__ == "__main__":
    main()
