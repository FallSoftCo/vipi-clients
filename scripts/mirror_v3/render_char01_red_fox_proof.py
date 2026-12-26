"""Dedicated high-resolution Master Model Sheet for #01 Red Fox (Base + Clothed + 2x Detail Crops)."""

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
    "/home/ai/.gemini/antigravity-cli/brain/28031b9e-85e0-4e30-88df-d2c4d9891035/mirror_1by1_char01_red_fox_master_proof.png"
)

BARE_ANATOMY = {
    "headwear": None,
    "scarf": None,
    "glasses": None,
    "outfit_base": None,
    "outfit_outer": None,
    "bottoms": None,
    "shoes": None,
    "prop_hand": None,
}

CLOTHED = {
    "outfit_outer": "trench_editorial",
    "headwear": "beret_guava",
    "scarf": "scarf_knit",
    "glasses": "glasses_round",
    "shoes": "hiking_boots",
    "prop_hand": "coffee_cup",
}

ANGLES = [
    ("front", "FRONT"),
    ("three_quarter_right", "3/4 RIGHT"),
    ("profile_right", "PROFILE"),
    ("back", "BACK"),
]


def _card(draw: ImageDraw.ImageDraw, x: int, y: int, w: int, h: int, label: str, font) -> None:
    draw.rounded_rectangle([x, y, x + w, y + h], radius=16, fill="#FAF4EA", outline="#E2D5C5", width=2)
    draw.text((x + 14, y + h - 24), label, fill="#6F565E", font=font)


def render_sheet() -> None:
    pack_gz = ROOT / "data" / "mirror" / "core-pack-v3.json.gz"
    catalog = json.loads(gzip.decompress(pack_gz.read_bytes()).decode("utf-8"))

    # Spacious 2280x1680 editorial model sheet
    pad = 36
    gap = 20
    cw, ch = 532, 468
    canvas_w = pad * 2 + 4 * cw + 3 * gap
    top_h = 92
    row_label_h = 30
    row_gap = 26
    canvas_h = top_h + 3 * (row_label_h + ch) + 2 * row_gap + 36

    img = Image.new("RGBA", (canvas_w, canvas_h), "#F4ECE0")
    draw = ImageDraw.Draw(img)
    f_title = load_font(32, bold=True)
    f_sub = load_font(16, bold=False)
    f_row = load_font(18, bold=True)
    f_lbl = load_font(15, bold=True)

    draw.text((pad, 24), "#01 Red Fox — Master Multi-Angle Character Model Sheet", fill="#33202E", font=f_title)
    draw.text(
        (pad, 62),
        "Sculpted arms, cast-shadow sleeve separation, cuff straps, dark fox paws, far-arm depth & cohesive 3D turnaround (0 strokes)",
        fill="#6D545C",
        font=f_sub,
    )

    # Row 1: TRUE Unadorned Base Anatomy (NO trench coat, NO hat, NO scarf, NO glasses, NO cup!)
    y1 = top_h
    draw.text((pad, y1), "ROW 1 · TRUE BASE ANATOMY (BARE BODY, ARMS, PAWS, LEGS, EARS & TAIL — ZERO WARDROBE)", fill="#3E2735", font=f_row)
    y1c = y1 + row_label_h
    base_hi: dict[str, Image.Image] = {}
    for i, (ang, albl) in enumerate(ANGLES):
        x = pad + i * (cw + gap)
        _card(draw, x, y1c, cw, ch, f"BARE BASE · {albl}", f_lbl)
        char = render_character(
            catalog,
            "red_fox",
            width=336,
            height=444,
            clip_id="idle_breathe",
            time_ms=0,
            framing="full_body",
            include_bg=False,
            slot_overrides=BARE_ANATOMY,
            view_angle=ang,
        )
        base_hi[ang] = char
        img.alpha_composite(char, (x + (cw - 336) // 2, y1c + 4))

    # Row 2: Signature Clothed Look
    y2 = y1c + ch + row_gap
    draw.text(
        (pad, y2),
        "ROW 2 · CLOTHED (TRENCH + BERET + SCARF + GLASSES + HIKING BOOTS + COFFEE CUP)",
        fill="#3E2735",
        font=f_row,
    )
    y2c = y2 + row_label_h
    clothed_hi: dict[str, Image.Image] = {}
    for i, (ang, albl) in enumerate(ANGLES):
        x = pad + i * (cw + gap)
        _card(draw, x, y2c, cw, ch, f"CLOTHED · {albl}", f_lbl)
        # Render at 2x resolution for ultra-crisp Row 3 detail crops!
        char_2x = render_character(
            catalog,
            "red_fox",
            width=672,
            height=888,
            clip_id="idle_breathe",
            time_ms=0,
            framing="full_body",
            include_bg=False,
            slot_overrides=CLOTHED,
            view_angle=ang,
        )
        clothed_hi[ang] = char_2x
        img.alpha_composite(char_2x.resize((336, 444), Image.Resampling.LANCZOS), (x + (cw - 336) // 2, y2c + 4))

    # Row 3: 5 High-Res 2x Detail Crops (ALL 4 BERET ANGLES + BOOTS GROUND PLANE!)
    y3 = y2c + ch + row_gap
    draw.text((pad, y3), "ROW 3 · 2× CLOSE-UP 3D TURNAROUND INSPECTION (ALL 4 BERET ANGLES + GROUND PLANE)", fill="#3E2735", font=f_row)
    y3c = y3 + row_label_h
    gap3 = 16
    cw3 = (canvas_w - 2 * pad - 4 * gap3) // 5
    crops = [
        ("front", (125, 42, 545, 462), "FRONT · BEHIND BOTH EARS"),
        ("three_quarter_right", (125, 42, 545, 462), "3/4 R · FRONT OF FAR, BEHIND NEAR"),
        ("profile_right", (120, 42, 540, 462), "PROFILE · FRONT OF FAR, BEHIND NEAR"),
        ("back", (125, 42, 545, 462), "BACK · IN FRONT OF BOTH EARS"),
        ("three_quarter_right", (90, 495, 510, 888), "3/4 R · BOOTS PLANE (0px DIFF)"),
    ]
    for i, (ang, box, clbl) in enumerate(crops):
        x = pad + i * (cw3 + gap3)
        _card(draw, x, y3c, cw3, ch, clbl, f_lbl)
        sub = clothed_hi[ang].crop(box)
        sub_fit = sub.resize((cw3 - 28, ch - 44), Image.Resampling.LANCZOS)
        img.alpha_composite(sub_fit, (x + 14, y3c + 10))

    # Automated rendered-pixel ground-plane assertion (excluding shadow_ground)!
    for label, ov, ang in [
        ("BARE_3Q", {**BARE_ANATOMY, "shadow_ground": None}, "three_quarter_right"),
        ("BOOTS_3Q", {**CLOTHED, "shadow_ground": None}, "three_quarter_right"),
        ("BARE_FRONT", {**BARE_ANATOMY, "shadow_ground": None}, "front"),
        ("BOOTS_BACK", {**CLOTHED, "shadow_ground": None}, "back"),
    ]:
        probe = render_character(
            catalog, "red_fox", width=256, height=340, clip_id=None, time_ms=0,
            framing="full_body", include_bg=False, slot_overrides=ov, view_angle=ang,
        )
        px = probe.load()
        split_x = 130
        l_bot = max((y for y in range(295, 338) for x in range(90, split_x) if px[x, y][3] > 180), default=-1)
        r_bot = max((y for y in range(295, 338) for x in range(split_x, 180) if px[x, y][3] > 180), default=-1)
        print(f"GROUND_CHECK {label}: left_max_y={l_bot} right_max_y={r_bot} diff={abs(r_bot - l_bot)}")
        assert abs(r_bot - l_bot) == 0, f"{label}: feet not flat! left={l_bot} right={r_bot}"

    OUT_PATH.parent.mkdir(parents=True, exist_ok=True)
    img.convert("RGB").save(OUT_PATH, optimize=True)
    print(f"Wrote {OUT_PATH} ({img.width}x{img.height})")


if __name__ == "__main__":
    render_sheet()
