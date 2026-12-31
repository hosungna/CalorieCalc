#!/usr/bin/env python3
"""Generate Calorie Calc icons + Play Store feature graphic (warm editorial palette).

Palette: cream #FBF7F2, sand #F3ECE3, brick-red #B93822, espresso #1F1A17, stone #6E655E.

Emblem: a brick-red plate disc holding a cream fork & knife, with a small "snap" sparkle —
rendered on a canonical 1200 px canvas (disc radius 500) and downsampled for crisp edges.

Outputs:
  downloads/caloriecalc-icon-512.png            (512x512 Play Console icon)
  downloads/caloriecalc-icon-1024.png           (1024x1024 iOS AppIcon, no alpha)
  downloads/caloriecalc-feature-1024x500.png    (1024x500 Play feature graphic)
  caloriecalc-repo/app/src/main/res/mipmap-{mdpi..xxxhdpi}/ic_launcher.png,
      ic_launcher_round.png, ic_launcher_foreground.png
"""
import math
import os

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

REPO = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
WS = os.path.dirname(REPO)
DOWNLOADS = os.path.join(WS, "downloads")
RES = os.path.join(REPO, "app", "src", "main", "res")

CREAM = (0xFB, 0xF7, 0xF2)
SAND = (0xF3, 0xEC, 0xE3)
BRICK = (0xB9, 0x38, 0x22)
BRICK_DEEP = (0x8E, 0x27, 0x16)
BRICK_HI = (0xD4, 0x53, 0x3B)
ESPRESSO = (0x1F, 0x1A, 0x17)
STONE = (0x6E, 0x65, 0x5E)

FONT_SERIF_BOLD = "/usr/share/fonts/truetype/liberation/LiberationSerif-Bold.ttf"
FONT_SERIF = "/usr/share/fonts/truetype/liberation/LiberationSerif-Regular.ttf"
FONT_SANS_BOLD = "/usr/share/fonts/truetype/liberation/LiberationSans-Bold.ttf"
FONT_SANS = "/usr/share/fonts/truetype/liberation/LiberationSans-Regular.ttf"
FONT_CJK = "/usr/share/fonts/pickle-hwp/NotoSansCJKkr-Regular.ttf"

EMBLEM_C = 1200      # canonical emblem canvas
EMBLEM_R = 500       # disc radius inside the canonical canvas


def cream_radial(w, h, cx_frac=0.5, cy_frac=0.42):
    """Warm cream gradient: #FBF7F2 centre -> #F1E8DC edges."""
    y, x = np.mgrid[0:h, 0:w].astype(np.float32)
    cx, cy = cx_frac * w, cy_frac * h
    r = np.sqrt(((x - cx) / (w * 0.75)) ** 2 + ((y - cy) / (h * 0.75)) ** 2)
    t = np.clip(r, 0, 1)[..., None]
    c0 = np.array(CREAM, np.float32)
    c1 = np.array((0xF1, 0xE8, 0xDC), np.float32)
    col = c0 + (c1 - c0) * t
    return Image.fromarray(np.clip(col, 0, 255).astype(np.uint8), "RGB")


def emblem_canonical():
    """RGBA emblem (1200x1200, disc radius 500 at center) drawn at 2x and downsampled."""
    S = 2
    C = EMBLEM_C * S
    X = Y = C / 2.0
    R = EMBLEM_R * S
    layer = Image.new("RGBA", (C, C), (0, 0, 0, 0))

    # Soft shadow under the disc
    shadow = Image.new("RGBA", (C, C), (0, 0, 0, 0))
    ImageDraw.Draw(shadow).ellipse(
        [X - R, Y - R + R * 0.07, X + R, Y + R + R * 0.07], fill=(31, 26, 23, 64)
    )
    shadow = shadow.filter(ImageFilter.GaussianBlur(R * 0.06))
    layer.alpha_composite(shadow)

    # Disc with a vertical brick gradient (hi top -> deep bottom)
    mask = Image.new("L", (C, C), 0)
    ImageDraw.Draw(mask).ellipse([X - R, Y - R, X + R, Y + R], fill=255)
    y, _ = np.mgrid[0:C, 0:C].astype(np.float32)
    t = np.clip((y - (Y - R)) / (2 * R), 0, 1)[..., None]
    c0 = np.array(BRICK_HI, np.float32)
    c1 = np.array(BRICK, np.float32)
    c2 = np.array(BRICK_DEEP, np.float32)
    lo = np.clip(t / 0.55, 0, 1)
    hi = np.clip((t - 0.55) / 0.45, 0, 1)
    col = c0 + (c1 - c0) * lo
    col = col + (c2 - col) * hi
    disc = Image.fromarray(np.clip(col, 0, 255).astype(np.uint8), "RGB").convert("RGBA")
    layer.paste(disc, (0, 0), mask)

    d = ImageDraw.Draw(layer)

    def rr(x0, y0, x1, y1, radius, fill):
        d.rounded_rectangle([x0, y0, x1, y1], radius=radius, fill=fill)

    # Glossy highlight top-left
    hl = Image.new("RGBA", (C, C), (0, 0, 0, 0))
    ImageDraw.Draw(hl).ellipse(
        [X - R * 0.84, Y - R * 0.90, X + R * 0.40, Y - R * 0.30], fill=(255, 255, 255, 22)
    )
    layer.alpha_composite(hl)
    d = ImageDraw.Draw(layer)

    # Cream rim ring (plate edge)
    ring_r = R * 0.70
    d.ellipse(
        [X - ring_r, Y - ring_r, X + ring_r, Y + ring_r],
        outline=CREAM + (235,), width=int(R * 0.055),
    )

    # ── Fork (left) ─────────────────────────────────────────────────────────
    fx = X - R * 0.30
    tine_w = R * 0.058
    tine_top = Y - R * 0.47
    tine_bot = Y - R * 0.10
    for dx in (-R * 0.115, 0.0, R * 0.115):
        rr(fx + dx - tine_w / 2, tine_top, fx + dx + tine_w / 2, tine_bot + R * 0.04, tine_w / 2, CREAM + (255,))
    rr(fx - R * 0.145, tine_bot - R * 0.02, fx + R * 0.145, tine_bot + R * 0.13, R * 0.07, CREAM + (255,))
    rr(fx - R * 0.062, tine_bot + R * 0.06, fx + R * 0.062, Y + R * 0.50, R * 0.062, CREAM + (255,))

    # ── Knife (right) ───────────────────────────────────────────────────────
    kx = X + R * 0.30
    blade_top = Y - R * 0.47
    blade_bot = Y + R * 0.04
    blade_w = R * 0.145
    rr(kx - blade_w * 0.55, blade_top, kx + blade_w * 0.55, blade_bot, R * 0.10, CREAM + (255,))
    rr(kx - blade_w * 0.55, blade_bot - R * 0.16, kx + blade_w * 0.55, blade_bot + R * 0.06, R * 0.02, CREAM + (255,))
    # brick sliver hinting the blade edge
    d.ellipse(
        [kx + blade_w * 0.05, blade_top + R * 0.03, kx + blade_w * 0.55 + R * 0.02, blade_bot - R * 0.15],
        fill=BRICK + (255,),
    )
    rr(kx - R * 0.062, blade_bot + R * 0.01, kx + R * 0.062, Y + R * 0.50, R * 0.062, CREAM + (255,))

    # ── "Snap" sparkle (4-point star) top-right of the disc ────────────────
    sx, sy, sr = X + R * 0.78, Y - R * 0.78, R * 0.26
    pts = []
    for i in range(8):
        ang = math.radians(-90 + i * 45)
        rad = sr if i % 2 == 0 else sr * 0.28
        pts.append((sx + rad * math.cos(ang), sy + rad * math.sin(ang)))
    d.polygon(pts, fill=CREAM + (255,))

    return layer.resize((EMBLEM_C, EMBLEM_C), Image.LANCZOS)


def paste_emblem(img, cx, cy, disc_r):
    """Composites the canonical emblem so its disc is centred at (cx, cy) with radius disc_r."""
    layer = emblem_canonical()
    scale = disc_r / EMBLEM_R
    size = max(8, int(round(EMBLEM_C * scale)))
    layer = layer.resize((size, size), Image.LANCZOS)
    img.alpha_composite(layer, (int(round(cx - size / 2)), int(round(cy - size / 2))))
    return img


def make_icon(n=1024):
    img = cream_radial(n, n).convert("RGBA")
    paste_emblem(img, n / 2, n / 2, n * 0.295)
    return img.convert("RGB")


def circle_alpha(img):
    w, h = img.size
    mask = Image.new("L", (w, h), 0)
    ImageDraw.Draw(mask).ellipse((0, 0, w - 1, h - 1), fill=255)
    out = img.convert("RGBA")
    out.putalpha(mask)
    return out


def make_foreground(size=1080):
    """Adaptive-icon foreground: transparent 108dp canvas; emblem inside the 66% safe zone."""
    fg = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    paste_emblem(fg, size / 2, size / 2, size * 0.285)
    return fg


def make_feature():
    W, H = 1024, 500
    img = cream_radial(W, H, 0.3, 0.4).convert("RGBA")

    # Decorative low-alpha brick rings bottom-right
    deco = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    dd = ImageDraw.Draw(deco)
    dd.ellipse((760, 250, 1180, 670), outline=BRICK + (26,), width=30)
    dd.ellipse((860, 350, 1080, 570), outline=BRICK + (18,), width=18)
    dd.ellipse((-120, -160, 160, 120), outline=ESPRESSO + (14,), width=24)
    img.alpha_composite(deco)

    # Left emblem
    cx, cy, r = 196, 250, 128
    paste_emblem(img, cx, cy, r)

    # Right copy (Noto CJK covers both Latin and 한국어)
    x0 = 392
    d = ImageDraw.Draw(img)
    f_title = ImageFont.truetype(FONT_SERIF_BOLD, 74)
    f_sub = ImageFont.truetype(FONT_SERIF_BOLD, 40)
    f_body = ImageFont.truetype(FONT_CJK, 22)
    f_body_b = ImageFont.truetype(FONT_CJK, 22)
    f_small = ImageFont.truetype(FONT_SANS, 18)

    d.text((x0, 56), "Calorie Calc", font=f_title, fill=ESPRESSO)
    sub1 = "Snap it. "
    w1 = d.textlength(sub1, font=f_sub)
    d.text((x0, 148), sub1, font=f_sub, fill=ESPRESSO)
    d.text((x0 + w1, 148), "Count it.", font=f_sub, fill=BRICK)
    d.line((x0, 224, x0 + 88, 224), fill=BRICK, width=5)

    lines = [
        ("Photo", " · barcode · Nutrition label scan"),
        ("334 US & Korean foods", " — English | 한국어, offline"),
        ("Daily goal, macros", " & ½× · 1× · 1.5× · 2× portions"),
    ]
    y = 258
    for bold, rest in lines:
        d.text((x0, y), bold, font=f_body_b, fill=ESPRESSO, stroke_width=1, stroke_fill=ESPRESSO)
        wb = d.textlength(bold, font=f_body_b)
        d.text((x0 + wb, y), rest, font=f_body, fill=STONE)
        y += 44
    d.text((x0, 412), "Estimates only — not medical or nutrition advice.", font=f_small, fill=STONE)
    return img.convert("RGB")


def main():
    os.makedirs(DOWNLOADS, exist_ok=True)
    master = make_icon(1024)
    assert master.size == (1024, 1024)
    master.resize((512, 512), Image.LANCZOS).save(os.path.join(DOWNLOADS, "caloriecalc-icon-512.png"), "PNG", optimize=True)
    master.save(os.path.join(DOWNLOADS, "caloriecalc-icon-1024.png"), "PNG", optimize=True)

    densities = {"mdpi": (48, 108), "hdpi": (72, 162), "xhdpi": (96, 216), "xxhdpi": (144, 324), "xxxhdpi": (192, 432)}
    round_master = circle_alpha(master)
    fg_master = make_foreground(1080)
    for name, (legacy_px, fg_px) in densities.items():
        d = os.path.join(RES, f"mipmap-{name}")
        os.makedirs(d, exist_ok=True)
        master.resize((legacy_px, legacy_px), Image.LANCZOS).convert("RGB").save(os.path.join(d, "ic_launcher.png"), "PNG", optimize=True)
        round_master.resize((legacy_px, legacy_px), Image.LANCZOS).save(os.path.join(d, "ic_launcher_round.png"), "PNG", optimize=True)
        fg_master.resize((fg_px, fg_px), Image.LANCZOS).save(os.path.join(d, "ic_launcher_foreground.png"), "PNG", optimize=True)
        print(f"mipmap-{name}: ic_launcher {legacy_px}px, round {legacy_px}px, foreground {fg_px}px")

    feat = make_feature()
    feat.save(os.path.join(DOWNLOADS, "caloriecalc-feature-1024x500.png"), "PNG", optimize=True)
    print("downloads/caloriecalc-icon-512.png (512x512), caloriecalc-icon-1024.png, caloriecalc-feature-1024x500.png (1024x500)")


if __name__ == "__main__":
    main()
