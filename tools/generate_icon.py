"""Generate the cream/gold medal application icon from the design language.

Requires Pillow. Run from anywhere:
    python tools/generate_icon.py
"""

from pathlib import Path
import math

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "src" / "main" / "resources" / "dev" / "achievement" / "app"

SIZE = 256
SUPERSAMPLE = 4
canvas_size = SIZE * SUPERSAMPLE
image = Image.new("RGBA", (canvas_size, canvas_size), (0, 0, 0, 0))
draw = ImageDraw.Draw(image)
scale = 2.0 * SUPERSAMPLE
offset_x, offset_y = 28 * SUPERSAMPLE, 15 * SUPERSAMPLE

gold = (232, 183, 106, 255)
gold_dark = (213, 160, 74, 255)
cream = (252, 247, 235, 255)
rim = (200, 150, 72, 255)


def point(x: float, y: float) -> tuple[float, float]:
    return (offset_x + x * scale, offset_y + y * scale)


left_ribbon = [point(32, 62), point(17, 108), point(37, 99), point(46, 113), point(55, 68)]
right_ribbon = [point(80, 62), point(95, 108), point(75, 99), point(66, 113), point(57, 68)]
draw.polygon(left_ribbon, fill=gold_dark)
draw.polygon(right_ribbon, fill=gold_dark)

for x1, y1, x2, y2 in [(80, 18, 87, 9), (90, 31, 100, 27), (76, 10, 79, 2)]:
    draw.line([point(x1, y1), point(x2, y2)], fill=gold_dark, width=int(3.2 * SUPERSAMPLE))

cx, cy, radius = 56, 43, 34
draw.ellipse(
    [point(cx - radius, cy - radius), point(cx + radius, cy + radius)],
    fill=gold,
    outline=rim,
    width=int(1.2 * SUPERSAMPLE),
)

star = []
star_radius = 26
for index in range(180):
    angle = 2 * math.pi * index / 180
    star.append(point(
        cx + star_radius * (math.cos(angle) ** 3),
        cy + star_radius * (math.sin(angle) ** 3),
    ))
draw.polygon(star, fill=cream)

image = image.resize((SIZE, SIZE), Image.Resampling.LANCZOS)
for icon_size in (16, 32, 48, 64, 128, 256):
    image.resize((icon_size, icon_size), Image.Resampling.LANCZOS).save(
        OUT / f"app-icon-{icon_size}.png"
    )
print(f"Wrote icon sizes to {OUT}")
