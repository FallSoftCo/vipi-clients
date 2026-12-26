"""Dedicated high-resolution Master Model Sheet for #13 Emperor Penguin (Base + Clothed + 5 2x Crops)."""

from __future__ import annotations

from pathlib import Path
import sys

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from mirror_v3.build_pack import build_catalog_dict  # noqa: E402
from mirror_v3.render_proof import load_font, render_character  # noqa: E402

OUT_PATH = Path(
    "/home/ai/.gemini/antigravity-cli/brain/28031b9e-85e0-4e30-88df-d2c4d9891035/mirror_1by1_char13_emperor_penguin_master_proof.png"
)

BARE_ANATOMY = {
    "outfit_base": None,
    "outfit_outer": None,
    "bottoms": None,
    "shoes": None,
    "scarf": None,
    "headwear": None,
    "glasses": None,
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
    draw.rounded_rectangle([x, y, x + w, y + h], radius=16, fill="#FAF4EA", outline="#DFD2BE", width=2)
    draw.text((x + 16, y + h - 28), label, fill="#574046", font=font)


def main() -> None:
    catalog = build_catalog_dict()
    W, H = 2260, 1674
    img = Image.new("RGBA", (W, H), "#F4ECE0")
    draw = ImageDraw.Draw(img)

    pad, gap = 36, 20
    top_h, row_label_h, row_gap = 104, 34, 24
    cw = (W - 2 * pad - 3 * gap) // 4
    ch = 456

    f_title = load_font(32, bold=True)
    f_sub = load_font(17)
    f_row = load_font(18, bold=True)
    f_lbl = load_font(15, bold=True)

    draw.text((pad, 24), "#13 Emperor Penguin — Master Multi-Angle Character Model Sheet", fill="#33202E", font=f_title)
    draw.text(
        (pad, 62),
        "Tuxedo slate & snow-white plumage, golden ear glow, flippers, flat 0px webbed feet & 3D-coherent beret (0 strokes)",
        fill="#6D545C",
        font=f_sub,
    )

    y1 = top_h
    draw.text((pad, y1), "ROW 1 · TRUE BASE ANATOMY (EAR GLOW, SNOW BELLY, FLIPPERS, STUBBY TAIL & WEBBED FEET — ZERO WARDROBE)", fill="#3E2735", font=f_row)
    y1c = y1 + row_label_h
    for i, (ang, albl) in enumerate(ANGLES):
        x = pad + i * (cw + gap)
        _card(draw, x, y1c, cw, ch, f"BARE BASE · {albl}", f_lbl)
        char = render_character(
            catalog, "emperor_penguin", width=336, height=444, clip_id="idle_breathe", time_ms=0,
            framing="full_body", include_bg=False, slot_overrides=BARE_ANATOMY, view_angle=ang,
        )
        img.alpha_composite(char, (x + (cw - 336) // 2, y1c + 4))

    y2 = y1c + ch + row_gap
    draw.text((pad, y2), "ROW 2 · CLOTHED (TRENCH + BERET + SCARF + GLASSES + HIKING BOOTS HIDDEN + COFFEE CUP)", fill="#3E2735", font=f_row)
    y2c = y2 + row_label_h
    clothed_hi: dict[str, Image.Image] = {}
    for i, (ang, albl) in enumerate(ANGLES):
        x = pad + i * (cw + gap)
        _card(draw, x, y2c, cw, ch, f"CLOTHED · {albl}", f_lbl)
        char_2x = render_character(
            catalog, "emperor_penguin", width=672, height=888, clip_id="idle_breathe", time_ms=0,
            framing="full_body", include_bg=False, slot_overrides=CLOTHED, view_angle=ang,
        )
        clothed_hi[ang] = char_2x
        img.alpha_composite(char_2x.resize((336, 444), Image.Resampling.LANCZOS), (x + (cw - 336) // 2, y2c + 4))

    y3 = y2c + ch + row_gap
    draw.text((pad, y3), "ROW 3 · 2× CLOSE-UP 3D TURNAROUND INSPECTION (ALL 4 BERET ANGLES + WEBBED FEET PLANE)", fill="#3E2735", font=f_row)
    y3c = y3 + row_label_h
    c5w = (W - 2 * pad - 4 * gap) // 5
    c5h = H - y3c - pad
    crops = [
        ("front", (140, 82, 532, 462), "FRONT · CROWN & BERET"),
        ("three_quarter_right", (134, 82, 526, 462), "3/4 R · BEAK, BERET & GLASSES"),
        ("profile_right", (126, 82, 518, 462), "PROFILE · BEAK, BERET & GLASSES"),
        ("back", (140, 82, 532, 462), "BACK · CROWN & BERET"),
        ("three_quarter_right", (118, 492, 538, 868), "3/4 R · WEBBED FEET (0px DIFF)"),
    ]
    for i, (ang, box, clbl) in enumerate(crops):
        x = pad + i * (c5w + gap)
        _card(draw, x, y3c, c5w, c5h, clbl, f_lbl)
        sub = clothed_hi[ang].crop(box)
        sub.thumbnail((c5w - 20, c5h - 46), Image.Resampling.LANCZOS)
        img.alpha_composite(sub, (x + (c5w - sub.width) // 2, y3c + 10))

    OUT_PATH.parent.mkdir(parents=True, exist_ok=True)
    img.convert("RGB").save(OUT_PATH)
    print(f"Wrote {OUT_PATH} ({W}x{H})")

    for label, ov, ang in [
        ("BARE_3Q", {**BARE_ANATOMY, "shadow_ground": None}, "three_quarter_right"),
        ("CLOTHED_3Q", {**CLOTHED, "shadow_ground": None}, "three_quarter_right"),
        ("BARE_FRONT", {**BARE_ANATOMY, "shadow_ground": None}, "front"),
        ("CLOTHED_BACK", {**CLOTHED, "shadow_ground": None}, "back"),
    ]:
        probe = render_character(
            catalog, "emperor_penguin", width=256, height=340, clip_id="idle_breathe", time_ms=0,
            framing="full_body", include_bg=False, slot_overrides=ov, view_angle=ang,
        )
        px = probe.load()
        left_y = max((y for y in range(280, 340) for x in range(80, 127) if px[x, y][3] > 32), default=-1)
        right_y = max((y for y in range(280, 340) for x in range(129, 190) if px[x, y][3] > 32), default=-1)
        diff = abs(left_y - right_y)
        print(f"GROUND_CHECK {label}: left_max_y={left_y} right_max_y={right_y} diff={diff}")
        assert diff == 0, f"{label} uneven ground plane: {left_y} vs {right_y}"


if __name__ == "__main__":
    main()
