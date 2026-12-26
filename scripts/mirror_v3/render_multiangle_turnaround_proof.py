"""Render the 8-character multi-angle turnaround proof sheet (FRONT | 3/4 R | PROFILE | BACK)."""

from __future__ import annotations

import gzip
import json
from pathlib import Path
import sys

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts"))

from mirror_v3.render_proof import load_font, render_character  # noqa: E402

OUT_PATH = Path(
    "/home/ai/.gemini/antigravity-cli/brain/28031b9e-85e0-4e30-88df-d2c4d9891035/mirror_true_multiangle_turnaround_proof.png"
)
BASE_OUT_PATH = Path(
    "/home/ai/.gemini/antigravity-cli/brain/28031b9e-85e0-4e30-88df-d2c4d9891035/mirror_multiangle_baseline_before.png"
)

SHOWCASE: list[tuple[str, str, dict[str, str]]] = [
    (
        "red_fox",
        "Red Fox · Trench, Beret, Scarf, Glasses, Boots",
        {
            "outfit_outer": "trench_editorial",
            "headwear": "beret_guava",
            "scarf": "scarf_knit",
            "glasses": "glasses_round",
            "shoes": "hiking_boots",
        },
    ),
    (
        "triceratops",
        "Triceratops · Bucket Hat, Vest, Camera, Boots, Glasses",
        {
            "headwear": "bucket_hat",
            "outfit_outer": "quilted_vest",
            "prop_hand": "film_camera",
            "shoes": "hiking_boots",
            "glasses": "glasses_round",
        },
    ),
    (
        "octopus",
        "Octopus · Beret, Scarf, Cat-Eye Glasses",
        {
            "headwear": "beret_guava",
            "scarf": "scarf_knit",
            "glasses": "cat_eye_glasses",
        },
    ),
    (
        "barn_owl",
        "Barn Owl · Blazer, Open Book, Glasses",
        {
            "outfit_outer": "turtleneck_blazer",
            "prop_hand": "open_book",
            "glasses": "glasses_round",
        },
    ),
    (
        "capybara",
        "Capybara · Haori, Coffee Cup, Sneakers",
        {
            "outfit_outer": "kimono_haori",
            "prop_hand": "coffee_cup",
            "shoes": "sneakers_canvas",
        },
    ),
    (
        "t_rex",
        "T-Rex · Hoodie, Chunky Sneakers, Guitar",
        {
            "outfit_base": "hoodie_cozy",
            "shoes": "chunky_sneakers",
            "prop_hand": "acoustic_guitar",
        },
    ),
    (
        "sea_turtle",
        "Sea Turtle · Rain Slicker, Wellies, Umbrella",
        {
            "outfit_outer": "waxed_rain_slicker",
            "shoes": "rubber_wellies",
            "prop_hand": "umbrella",
        },
    ),
    (
        "flamingo",
        "Flamingo · Cardigan, Tote, Beanie",
        {
            "outfit_base": "cozy_cardigan",
            "prop_hand": "canvas_tote",
            "headwear": "beanie_knit",
        },
    ),
]

ANGLES = [
    ("front", "FRONT"),
    ("three_quarter_right", "3/4 RIGHT"),
    ("profile_right", "PROFILE"),
    ("back", "BACK"),
]


def render_sheet(out_path: Path, title: str) -> None:
    pack_gz = ROOT / "data" / "mirror" / "core-pack-v3.json.gz"
    catalog = json.loads(gzip.decompress(pack_gz.read_bytes()).decode("utf-8"))

    # 2 columns of characters per row x 4 rows (or 4 cols x 2? No: 1 row per char x 4 angles gives crisp big zoom!)
    cell_w, cell_h = 264, 348
    gap_x = 12
    row_pad_y = 30
    label_h = 26
    left_pad = 32
    top_pad = 86
    # Put 2 characters side-by-side (8 cols) -> 2280 wide, 4 rows -> ~1620 tall (super crisp & high zoom!)
    pair_gap = 40
    block_w = 4 * cell_w + 3 * gap_x
    canvas_w = left_pad * 2 + block_w * 2 + pair_gap
    n_rows = (len(SHOWCASE) + 1) // 2
    canvas_h = top_pad + n_rows * (cell_h + label_h + row_pad_y) + 28

    bg = "#F4ECE0"
    img = Image.new("RGBA", (canvas_w, canvas_h), bg)
    draw = ImageDraw.Draw(img)

    f_title = load_font(30, bold=True)
    f_sub = load_font(16, bold=False)
    f_angle = load_font(14, bold=True)
    f_name = load_font(16, bold=True)

    draw.text((left_pad, 24), title, fill="#33202E", font=f_title)
    draw.text(
        (left_pad, 58),
        "Shared wardrobe items resolved per angle (__3q / __prof / __back) + per-angle @speciesFits (0 strokes)",
        fill="#6D545C",
        font=f_sub,
    )

    for idx, (sid, label, overrides) in enumerate(SHOWCASE):
        col_pair = idx % 2
        row = idx // 2
        bx = left_pad + col_pair * (block_w + pair_gap)
        by = top_pad + row * (cell_h + label_h + row_pad_y)
        draw.text((bx, by), label, fill="#33202E", font=f_name)
        for a_i, (ang, ang_label) in enumerate(ANGLES):
            ax = bx + a_i * (cell_w + gap_x)
            ay = by + label_h
            draw.rounded_rectangle(
                [ax, ay, ax + cell_w, ay + cell_h],
                radius=14,
                fill="#FAF4EA",
                outline="#E2D5C5",
                width=2,
            )
            char_img = render_character(
                catalog,
                sid,
                width=cell_w - 8,
                height=cell_h - 24,
                clip_id="idle_breathe",
                time_ms=0,
                framing="full_body",
                include_bg=False,
                slot_overrides=overrides,
                view_angle=ang,
            )
            img.alpha_composite(char_img, (ax + 4, ay + 2))
            draw.text((ax + 12, ay + cell_h - 20), ang_label, fill="#7A6168", font=f_angle)

    out_path.parent.mkdir(parents=True, exist_ok=True)
    img.convert("RGB").save(out_path, optimize=True)
    print(f"Wrote {out_path} ({img.width}x{img.height})")


if __name__ == "__main__":
    target = BASE_OUT_PATH if "--baseline" in sys.argv else OUT_PATH
    title = (
        "Mirror Multi-Angle Turnaround — BEFORE (Frozen Front Wardrobe)"
        if "--baseline" in sys.argv
        else "Mirror Multi-Angle Turnaround — True 3D Wardrobe & Body Turnarounds"
    )
    render_sheet(target, title)
