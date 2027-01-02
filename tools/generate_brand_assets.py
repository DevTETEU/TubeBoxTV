"""Generates TubeBox original red brand assets: launcher icons, Android TV banner, and GitHub images.

Run: python tools/generate_brand_assets.py
"""
import os
import struct
import zlib

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "app", "src", "main", "res")
ASSETS = os.path.join(ROOT, "docs", "assets")


def write_png(path, w, h, rgba_fn):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    raw = bytearray()
    for y in range(h):
        raw.append(0)
        for x in range(w):
            r, g, b, a = rgba_fn(x, y, w, h)
            raw.extend((r, g, b, a))

    def chunk(tag, data):
        return (
            struct.pack(">I", len(data))
            + tag
            + data
            + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)
        )

    ihdr = struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0)
    png = (
        b"\x89PNG\r\n\x1a\n"
        + chunk(b"IHDR", ihdr)
        + chunk(b"IDAT", zlib.compress(bytes(raw), 9))
        + chunk(b"IEND", b"")
    )
    with open(path, "wb") as f:
        f.write(png)


def in_round_rect(x, y, x0, y0, x1, y1, r):
    if x < x0 or x > x1 or y < y0 or y > y1:
        return False
    cx = max(x0 + r, min(x, x1 - r))
    cy = max(y0 + r, min(y, y1 - r))
    return (x - cx) ** 2 + (y - cy) ** 2 <= r ** 2


def in_play_triangle(x, y, cx, cy, size):
    x0 = cx - size * 0.42
    x1 = cx + size * 0.58
    if x < x0 or x > x1:
        return False
    t = (x - x0) / (x1 - x0)
    half_h = size * 0.58 * (1.0 - t)
    return abs(y - cy) <= half_h


def icon_pixel(x, y, w, h):
    if not in_round_rect(x, y, 2, 2, w - 3, h - 3, w * 0.22):
        return (0, 0, 0, 0)
    bg_r = int(18 + 10 * (y / h))
    bg_g = int(20 + 10 * (y / h))
    bg_b = int(28 + 14 * (y / h))
    px0, py0 = w * 0.16, h * 0.26
    px1, py1 = w * 0.84, h * 0.74
    if in_round_rect(x, y, px0, py0, px1, py1, h * 0.14):
        if in_play_triangle(x, y, w * 0.50, h * 0.50, h * 0.28):
            return (255, 255, 255, 255)
        return (235, 32, 39, 255)
    return (bg_r, bg_g, bg_b, 255)


def banner_pixel(x, y, w, h):
    t = (x / w) * 0.6 + (y / h) * 0.4
    r = int(16 + 22 * t)
    g = int(18 + 10 * t)
    b = int(28 + 18 * t)
    if y >= h - 8:
        return (235, 32, 39, 255)
    px0, py0 = w * 0.30, h * 0.23
    px1, py1 = w * 0.70, h * 0.73
    if in_round_rect(x, y, px0, py0, px1, py1, h * 0.13):
        if in_play_triangle(x, y, w * 0.50, h * 0.48, h * 0.28):
            return (255, 255, 255, 255)
        return (235, 32, 39, 255)
    return (r, g, b, 255)


def main():
    for folder, px in [
        ("mipmap-mdpi", 48),
        ("mipmap-hdpi", 72),
        ("mipmap-xhdpi", 96),
        ("mipmap-xxhdpi", 144),
        ("mipmap-xxxhdpi", 192),
    ]:
        write_png(os.path.join(RES, folder, "ic_launcher.png"), px, px, icon_pixel)
    write_png(os.path.join(RES, "drawable-xhdpi", "tv_banner.png"), 320, 180, banner_pixel)
    write_png(os.path.join(ASSETS, "icon-512.png"), 512, 512, icon_pixel)
    write_png(os.path.join(ASSETS, "banner.png"), 640, 360, banner_pixel)
    print("Original red brand assets restored successfully!")


if __name__ == "__main__":
    main()
