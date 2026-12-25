"""Mirror v6.1 — 1-by-1 Creature Master-Craft Audit Renderer.

Usage:
  python3 scripts/mirror_v3/render_creature_1by1_proof.py red_fox
  python3 scripts/mirror_v3/render_creature_1by1_proof.py --wave1
"""

from __future__ import annotations

import json
from pathlib import Path
import sys
from typing import Any

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[2]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from scripts.mirror_v3.render_proof import load_font, render_character, shift_hex

OUT_DIR = Path("/home/ai/.gemini/antigravity-cli/brain/28031b9e-85e0-4e30-88df-d2c4d9891035")
PACK_PATH = ROOT / "data" / "mirror" / "core-pack-v3.json"
WAVE1_IDS = ["red_fox", "capybara", "barn_owl", "tuxedo_cat", "cottontail_rabbit", "grizzly_bear"]
WAVE2_IDS = ["red_panda", "shiba_inu", "sea_otter", "hedgehog", "emperor_penguin", "tanuki"]
WAVE3_IDS = ["snow_leopard", "koala", "corgi", "raven", "fennec_fox", "tree_frog"]
WAVE4_IDS = ["octopus", "narwhal", "axolotl", "atlantic_puffin", "sea_turtle", "blue_whale"]
WAVE5_IDS = ["t_rex", "triceratops", "stegosaurus", "brachiosaurus", "ankylosaurus", "parasaurolophus"]
WAVE6_IDS = ["highland_cow", "raccoon", "flamingo", "alpaca", "kingfisher", "pangolin"]
WAVES = {
    "--wave1": ("Wave 1 (#01–#06)", 1, WAVE1_IDS, "mirror_1by1_creatures_wave1_proof.png"),
    "--wave2": ("Wave 2 (#07–#12)", 7, WAVE2_IDS, "mirror_1by1_creatures_wave2_proof.png"),
    "--wave3": ("Wave 3 (#13–#18)", 13, WAVE3_IDS, "mirror_1by1_creatures_wave3_proof.png"),
    "--wave4": ("Wave 4 (#19–#24 · Sea Creatures)", 19, WAVE4_IDS, "mirror_1by1_creatures_wave4_sea_proof.png"),
    "--wave5": ("Wave 5 (#25–#30 · Dinosaurs)", 25, WAVE5_IDS, "mirror_1by1_creatures_wave5_dinos_proof.png"),
    "--wave6": ("Wave 6 (#31–#36 · Land & Sky)", 31, WAVE6_IDS, "mirror_1by1_creatures_wave6_landsky_proof.png"),
}


def _render_single_creature_row(
    catalog: dict[str, Any],
    sid: str,
    title_prefix: str = "",
) -> Image.Image:
    sp = catalog["species"][sid]
    bg = shift_hex(sp["defaultTints"]["bg"], 0.44)
    has_prof = "profile_right" in sp.get("defaultPartsByAngle", {})
    has_back = "back" in sp.get("defaultPartsByAngle", {})

    f_name = load_font(20, bold=True)
    f_sub = load_font(12, bold=False)
    f_lbl = load_font(11, bold=True)

    fb_w, fb_h = 152, 200
    hd_w, hd_h = 136, 136
    gap = 8
    pad = 16
    row_w = pad * 2 + 5 * fb_w + 4 * gap + 18 + 3 * hd_w + 2 * gap
    row_h = 46 + fb_h + 12 + hd_h + 18
    # Actually side-by-side: 5 full-body angles on left, 4x head close-up + 4 expressions on right?
    # Better: crisp 2-band card: top = 5 full-body perspectives + walking stride; bottom = 3 zoomed 4x heads (Front/3Q/Prof) + 4 expressions!
    n_top = 6
    n_bot = 7
    card_w = max(n_top * fb_w + (n_top - 1) * gap, n_bot * hd_w + (n_bot - 1) * gap) + pad * 2
    card_h = 48 + fb_h + 16 + hd_h + 18
    canvas = Image.new("RGBA", (card_w, card_h), "#FAF6EE")
    draw = ImageDraw.Draw(canvas)
    draw.text((pad, 12), f"{title_prefix}{sp['displayName']} ({sid}) — {sp['speciesClass']}", font=f_name, fill="#3E2735")
    draw.text((pad, 34), "5 Angles + Walk Stride  |  4× Head/Jaw Close-Ups + Expressions", font=f_sub, fill="#6A565A")

    top_items = [
        ("front", "FRONT", None),
        ("three_quarter_right", "3/4 R", None),
        ("three_quarter_left", "3/4 L", None),
        ("profile_right", "PROFILE" if has_prof else "PROF (3Q)", None),
        ("back", "BACK" if has_back else "BACK (—)", None),
        ("three_quarter_right", "WALK", "walking_stroll"),
    ]
    ty = 52
    for i, (ang, lbl, clip) in enumerate(top_items):
        px = pad + i * (fb_w + gap)
        draw.rounded_rectangle((px, ty, px + fb_w, ty + fb_h), radius=12, fill=bg)
        if clip == "walking_stroll":
            img = render_character(catalog, sid, fb_w, fb_h, framing="full_body", view_angle=ang, clip_id=clip, time_ms=120.0)
        else:
            img = render_character(catalog, sid, fb_w, fb_h, framing="full_body", view_angle=ang)
        canvas.alpha_composite(img, (px, ty))
        draw.text((px + 6, ty + 5), lbl, font=f_lbl, fill="#5D4B4F")

    bot_y = ty + fb_h + 14
    bot_items = [
        ("front", "4× Front", None),
        ("three_quarter_right", "4× 3/4 R", None),
        ("profile_right", "4× Prof", None),
        ("front", "laughing", "laughing_crinkle"),
        ("front", "curious", "curious_tilt"),
        ("front", "sleepy", "sleepy_cozy"),
        ("front", "surprised", "surprised_oh"),
    ]
    for i, (ang, lbl, expr) in enumerate(bot_items):
        px = pad + i * (hd_w + gap)
        draw.rounded_rectangle((px, bot_y, px + hd_w, bot_y + hd_h), radius=12, fill=bg)
        ovr = None
        if expr is not None:
            ovr = {
                "eyes": f"expr_eyes_{expr}",
                "eyebrows": f"expr_brows_{expr}",
                "mouth": f"expr_mouth_{expr}",
            }
        img = render_character(catalog, sid, hd_w, hd_h, framing="portrait", view_angle=ang, slot_overrides=ovr)
        canvas.alpha_composite(img, (px, bot_y))
        draw.text((px + 6, bot_y + 5), lbl, font=f_lbl, fill="#5D4B4F")

    return canvas


def main() -> None:
    catalog = json.loads(PACK_PATH.read_text(encoding="utf-8"))
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    if len(sys.argv) > 1 and sys.argv[1] in WAVES:
        label, start_idx, ids, fname = WAVES[sys.argv[1]]
        rows = [_render_single_creature_row(catalog, sid, f"#{i:02d} ") for i, sid in enumerate(ids, start_idx)]
        w = max(r.width for r in rows) + 32
        h = sum(r.height + 16 for r in rows) + 84
        sheet = Image.new("RGBA", (w, h), "#F2EBE0")
        draw = ImageDraw.Draw(sheet)
        draw.text((20, 22), f"Mirror — 1-by-1 Creature Refinement · {label}", font=load_font(23, bold=True), fill="#3E2735")
        draw.text((20, 54), "0 Facial Strokes · Two-Plane Jaws & Split Beaks · 5 Angles + Walk + 4× Head/Expression Audit", font=load_font(15), fill="#6A565A")
        y = 82
        for r in rows:
            sheet.alpha_composite(r, (16, y))
            y += r.height + 16
        out = OUT_DIR / fname
        sheet.convert("RGB").save(out)
        print(f"Rendered: {out}")
    else:
        sid = sys.argv[1] if len(sys.argv) > 1 else "red_fox"
        card = _render_single_creature_row(catalog, sid, "AUDIT: ")
        out = OUT_DIR / f"mirror_1by1_audit_{sid}.png"
        card.convert("RGB").save(out)
        print(f"Rendered: {out}")


if __name__ == "__main__":
    main()
