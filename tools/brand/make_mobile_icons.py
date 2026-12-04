"""Siyah Sancak telefon simgesinin PNG katmanlarını üretir.

Adaptive icon (API 26+) vektörden çizilir; `minSdk = 23` olduğu için eski
Android sürümleri PNG'ye muhtaç. Geometri `ic_sancak_foreground.xml` ile
birebir aynıdır: üstte 30° boşluk bırakan kırık mühür halkası + ortada tek
dolu elmas, mürekkep zemin üstünde.

Çalıştırma:
    python3 tools/brand/make_mobile_icons.py            # res/mipmap-* doldurulur
    python3 tools/brand/make_mobile_icons.py --preview /tmp/onur.png
"""
from __future__ import annotations

import sys
from math import cos, radians, sin

from PIL import Image, ImageDraw

INK = (8, 8, 10, 255)        # Karargâh zemini (#08080A)
BONE = (233, 231, 226, 255)  # kemik beyazı işaret
OUT_ROOT = "mobile/src/main/res"

# Tasarım tuvali: 108 birim (adaptive icon tuvaliyle aynı oran).
CENTER = 54.0
RING_R = 26.0
RING_W = 5.5
GAP_DEG = 30.0        # halkadaki boşluk, tepede ortalanır
DIAMOND_HALF = 9.0
TILE_RADIUS = 0.235   # eski sürümlerin yuvarlatılmış karo oranı
MARK_SCALE = 1.18     # eski karoda zemin payı daralır, işaret büyür

SIZES = [
    ("mipmap-mdpi", 48),
    ("mipmap-hdpi", 72),
    ("mipmap-xhdpi", 96),
    ("mipmap-xxhdpi", 144),
    ("mipmap-xxxhdpi", 192),
]


def draw_mark(draw: ImageDraw.ImageDraw, scale: float, color) -> None:
    """Kırık halka + elmas. Ölçek, 108 birimlik tasarımdan piksele çevirir."""
    s = scale
    r = RING_R * s
    box = [(CENTER - RING_R) * s, (CENTER - RING_R) * s,
           (CENTER + RING_R) * s, (CENTER + RING_R) * s]
    # PIL açısı 3 yönünden saat yönünde ölçülür; tepe -90°. Boşluk tepede
    # kalsın diye yay -75°'den 255°'ye, yani 330° çizilir.
    draw.arc(box, start=-90 + GAP_DEG / 2, end=270 - GAP_DEG / 2,
             fill=color, width=max(1, int(round(RING_W * s))))
    half = DIAMOND_HALF * s
    c = CENTER * s
    draw.polygon([(c, c - half), (c + half, c), (c, c + half), (c - half, c)], fill=color)


def _point(angle_deg: float, radius: float = RING_R) -> tuple[float, float]:
    """Vektör dosyasıyla kontrol için: tasarım biriminde halka noktası."""
    a = radians(angle_deg)
    return round(CENTER + radius * cos(a), 2), round(CENTER - radius * sin(a), 2)


def tile(size: int, ss: int = 4) -> Image.Image:
    w = size * ss
    img = Image.new("RGBA", (w, w), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    d.rounded_rectangle([0, 0, w - 1, w - 1], radius=int(w * TILE_RADIUS), fill=INK)
    draw_mark(d, scale=w / 108.0 * MARK_SCALE, color=BONE)
    return img.resize((size, size), Image.LANCZOS)


def preview(path: str) -> None:
    """Gerçek boyutlar + iri hâli tek görselde: okunurluk burada karar verir."""
    big = tile(432)
    strip_h = 260
    pad = 28
    widths = [size for _, size in SIZES]
    sheet = Image.new("RGB", (432, strip_h + 432 + pad * 3), (58, 60, 64))
    sheet.paste(big, (pad, pad), big)
    x = pad
    y = pad + 432 + pad
    for size in widths:
        img = tile(size)
        sheet.paste(img, (x, y + (strip_h - size) // 2 - 40), img)
        x += size + 26
    sheet.save(path)
    print("önizleme:", path, "| halka uçları:", _point(75), _point(105))


def main(argv: list[str]) -> int:
    if "--preview" in argv:
        preview(argv[argv.index("--preview") + 1])
        return 0
    for folder, size in SIZES:
        tile(size).save(f"{OUT_ROOT}/{folder}/ic_launcher.png")
        print(folder, size, "ok")
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
