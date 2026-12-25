"""Mirror v4.0 Visual Proof Renderer:
1. mirror_v4_sea_and_dinosaurs_sheet.png (6 Sea Creatures + 6 Dinosaurs: Front | 3/4 Right | Back)
2. mirror_v4_new_18_species_sheet.png (All 18 NEW species 19..36 with portrait insets)
3. mirror_v4_biome_outfits_sheet.png (Rural | Suburban | Urban | Cultural outfits across diverse families)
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
from scripts.mirror_v3.species_v4_extra import NEW_V4_SPECIES

OUT_DIR = Path("/home/ai/.gemini/antigravity-cli/brain/28031b9e-85e0-4e30-88df-d2c4d9891035")
PACK_PATH = ROOT / "data" / "mirror" / "core-pack-v3.json"


def render_sea_and_dinosaurs_sheet(catalog: dict[str, Any]) -> Path:
    sea = ["octopus", "narwhal", "axolotl", "atlantic_puffin", "sea_turtle", "blue_whale"]
    dino = ["t_rex", "triceratops", "stegosaurus", "brachiosaurus", "ankylosaurus", "parasaurolophus"]
    cw, ch = 156, 206
    pad = 12
    pair_gap = 8
    header_h = 84
    pair_w = cw * 3 + pair_gap * 2
    cols = 2
    rows = 6
    W = cols * pair_w + (cols + 1) * 32
    H = header_h + rows * (ch + 34 + pad) + pad
    canvas = Image.new("RGBA", (W, H), "#F6F1E8")
    draw = ImageDraw.Draw(canvas)
    f_title = load_font(23, bold=True)
    f_sec = load_font(18, bold=True)
    f_lbl = load_font(15, bold=True)
    f_ang = load_font(11, bold=True)

    draw.text((32, 20), "Mirror v4.0 — Sea Creatures & Dinosaurs (Front · 3/4 Right · Back)", font=f_title, fill="#3E2735")
    draw.text((32, 56), "Sea Creatures", font=f_sec, fill="#4D7A6C")
    draw.text((32 + pair_w + 32, 56), "Dinosaurs", font=f_sec, fill="#C9674E")

    for col_i, group in enumerate((sea, dino)):
        gx = 32 + col_i * (pair_w + 32)
        for row_i, sid in enumerate(group):
            sp = catalog["species"][sid]
            gy = header_h + row_i * (ch + 34 + pad)
            bg = shift_hex(sp["defaultTints"]["bg"], 0.42)
            for k, (ang, albl) in enumerate((("front", "Front"), ("three_quarter_right", "3/4 R"), ("back", "Back"))):
                px = gx + k * (cw + pair_gap)
                draw.rounded_rectangle((px, gy, px + cw, gy + ch), radius=12, fill=bg)
                img = render_character(catalog, sid, cw, ch, framing="full_body", view_angle=ang)
                canvas.alpha_composite(img, (px, gy))
                draw.text((px + 6, gy + 4), albl, font=f_ang, fill="#6A565A")
            draw.text((gx + 4, gy + ch + 6), f"{sp['displayName']} · {sp['speciesClass']}", font=f_lbl, fill="#3E2735")

    out = OUT_DIR / "mirror_v4_sea_and_dinosaurs_sheet.png"
    canvas.convert("RGB").save(out)
    return out


def render_new_18_species_sheet(catalog: dict[str, Any]) -> Path:
    sids = [s.species_id for s in NEW_V4_SPECIES]
    cols, rows = 6, 3
    cw, ch = 264, 350
    pad = 22
    header_h = 80
    W = cols * cw + (cols + 1) * pad
    H = header_h + rows * (ch + 40 + pad) + pad
    canvas = Image.new("RGBA", (W, H), "#F6F1E8")
    draw = ImageDraw.Draw(canvas)
    f_title = load_font(30, bold=True)
    f_lbl = load_font(17, bold=True)
    f_sub = load_font(12, bold=False)

    draw.text((pad, 24), "Mirror v4.0 — 18 New Species Classes (Full Lineup 19–36)", font=f_title, fill="#3E2735")
    for idx, sid in enumerate(sids):
        c, r = idx % cols, idx // cols
        x0 = pad + c * (cw + pad)
        y0 = header_h + r * (ch + 40 + pad)
        sp = catalog["species"][sid]
        draw.rounded_rectangle((x0, y0, x0 + cw, y0 + ch), radius=18, fill=shift_hex(sp["defaultTints"]["bg"], 0.42))
        img = render_character(catalog, sid, cw, ch, framing="full_body", view_angle="front")
        canvas.alpha_composite(img, (x0, y0))
        pimg = render_character(catalog, sid, 66, 66, framing="portrait", view_angle="front")
        canvas.alpha_composite(pimg, (x0 + cw - 76, y0 + 12))
        draw.text((x0 + 4, y0 + ch + 8), sp["displayName"], font=f_lbl, fill="#3E2735")
        draw.text((x0 + 4, y0 + ch + 28), f"{sp['family']} · {sp['biome']}", font=f_sub, fill="#6A565A")

    out = OUT_DIR / "mirror_v4_new_18_species_sheet.png"
    canvas.convert("RGB").save(out)
    return out


def render_biome_outfits_sheet(catalog: dict[str, Any]) -> Path:
    showcase: list[tuple[str, list[tuple[str, str, dict[str, str | None]]]]] = [
        (
            "Rural",
            [
                ("octopus", "Fisherman Knit", {"outfit_base": "fisherman_cable_knit", "headwear": "beanie_knit", "prop_hand": "umbrella"}),
                ("triceratops", "Overalls", {"outfit_base": "denim_overalls", "shoes": "hiking_boots"}),
                ("highland_cow", "Plaid", {"outfit_base": "plaid_flannel", "shoes": "rubber_wellies"}),
                ("sea_turtle", "Linen", {"outfit_base": "linen_tunic", "headwear": "straw_sunhat"}),
                ("atlantic_puffin", "Slicker", {"outfit_outer": "waxed_rain_slicker"}),
            ],
        ),
        (
            "Suburban",
            [
                ("axolotl", "Cardigan", {"outfit_base": "cozy_cardigan", "prop_hand": "canvas_tote"}),
                ("stegosaurus", "Vest", {"outfit_outer": "quilted_vest"}),
                ("blue_whale", "Breton", {"outfit_base": "breton_tee", "scarf": "scarf_knit"}),
                ("flamingo", "Linen", {"outfit_base": "linen_tunic", "prop_hand": "canvas_tote"}),
                ("red_fox", "Cardigan", {"outfit_base": "cozy_cardigan", "outfit_outer": None, "prop_hand": "canvas_tote"}),
            ],
        ),
        (
            "Urban",
            [
                ("t_rex", "Bomber", {"outfit_outer": "cropped_bomber", "shoes": "chunky_sneakers", "prop_hand": "boba_tea"}),
                ("raccoon", "Overcoat", {"outfit_outer": "tailored_overcoat", "glasses": "cat_eye_glasses", "prop_hand": "film_camera"}),
                ("parasaurolophus", "Blazer", {"outfit_outer": "turtleneck_blazer", "headwear": "bucket_hat"}),
                ("ankylosaurus", "Overcoat", {"outfit_outer": "tailored_overcoat", "bottoms": "wide_trousers"}),
                ("red_panda", "Bomber", {"outfit_outer": "cropped_bomber", "prop_hand": "boba_tea"}),
            ],
        ),
        (
            "Cultural & Props",
            [
                ("pangolin", "Haori", {"outfit_outer": "kimono_haori"}),
                ("alpaca", "Poncho", {"outfit_outer": "serape_poncho", "prop_hand": "acoustic_guitar"}),
                ("capybara", "Hijab", {"headwear": "hijab", "outfit_base": "linen_tunic"}),
                ("grizzly_bear", "Dastar", {"headwear": "dastar_turban", "outfit_outer": "kimono_haori"}),
                ("barn_owl", "Camera", {"outfit_outer": "crossbody_messenger", "prop_hand": "film_camera"}),
            ],
        ),
    ]
    cw, ch = 228, 302
    pad = 16
    sec_h = 34
    header_h = 74
    W = 5 * cw + 6 * pad
    H = header_h + len(showcase) * (sec_h + ch + 30 + pad) + pad
    canvas = Image.new("RGBA", (W, H), "#F6F1E8")
    draw = ImageDraw.Draw(canvas)
    f_title = load_font(23, bold=True)
    f_sec = load_font(20, bold=True)
    f_lbl = load_font(15, bold=True)

    draw.text((pad, 22), "Mirror v4.0 — Biome & Cultural Wardrobe (Rural · Suburban · Urban)", font=f_title, fill="#3E2735")
    y = header_h
    for sec_name, entries in showcase:
        draw.text((pad, y + 6), sec_name, font=f_sec, fill="#4D7A6C" if sec_name == "Rural" else "#5D5570")
        fy = y + sec_h
        for i, (sid, lbl, ovr) in enumerate(entries):
            x0 = pad + i * (cw + pad)
            sp = catalog["species"][sid]
            draw.rounded_rectangle((x0, fy, x0 + cw, fy + ch), radius=14, fill=shift_hex(sp["defaultTints"]["bg"], 0.42))
            img = render_character(catalog, sid, cw, ch, framing="full_body", slot_overrides=ovr, view_angle="front")
            canvas.alpha_composite(img, (x0, fy))
            draw.text((x0 + 4, fy + ch + 6), f"{sp['displayName']} · {lbl}", font=f_lbl, fill="#3E2735")
        y += sec_h + ch + 30 + pad

    out = OUT_DIR / "mirror_v4_biome_outfits_sheet.png"
    canvas.convert("RGB").save(out)
    return out


def render_v41_sculpt_proof(catalog: dict[str, Any]) -> Path:
    """Side-by-side Front · 3/4 Right · Profile Right · Back proof for all 18 v4 species."""
    groups = [
        ("Dinosaurs", ["t_rex", "triceratops", "stegosaurus", "brachiosaurus", "ankylosaurus", "parasaurolophus"]),
        ("Sea Creatures", ["octopus", "narwhal", "axolotl", "atlantic_puffin", "sea_turtle", "blue_whale"]),
        ("Birds & Land", ["flamingo", "kingfisher", "highland_cow", "raccoon", "alpaca", "pangolin"]),
    ]
    cw, ch = 152, 200
    pad = 10
    ang_gap = 6
    row_w = cw * 4 + ang_gap * 3
    cols = 3
    rows = 6
    header_h = 84
    sec_h = 28
    W = cols * row_w + (cols + 1) * 24
    H = header_h + sec_h + rows * (ch + 28 + pad) + pad
    canvas = Image.new("RGBA", (W, H), "#F6F1E8")
    draw = ImageDraw.Draw(canvas)
    f_title = load_font(26, bold=True)
    f_sec = load_font(18, bold=True)
    f_lbl = load_font(15, bold=True)
    f_ang = load_font(11, bold=True)

    draw.text((24, 20), "Mirror v4.1 — 3D 3/4 & Profile Snout / Beak / Jaw Sculpt Proof (18 Species)", font=f_title, fill="#3E2735")
    angles = (("front", "Front"), ("three_quarter_right", "3/4 R"), ("profile_right", "Profile"), ("back", "Back"))

    for col_i, (gname, sids) in enumerate(groups):
        gx = 24 + col_i * (row_w + 24)
        accent = "#C9674E" if col_i == 0 else ("#4D7A6C" if col_i == 1 else "#5D5570")
        draw.text((gx, 58), gname, font=f_sec, fill=accent)
        for row_i, sid in enumerate(sids):
            sp = catalog["species"][sid]
            gy = header_h + sec_h + row_i * (ch + 28 + pad)
            bg = shift_hex(sp["defaultTints"]["bg"], 0.44)
            for k, (ang, albl) in enumerate(angles):
                px = gx + k * (cw + ang_gap)
                draw.rounded_rectangle((px, gy, px + cw, gy + ch), radius=10, fill=bg)
                img = render_character(catalog, sid, cw, ch, framing="full_body", view_angle=ang)
                canvas.alpha_composite(img, (px, gy))
                draw.text((px + 5, gy + 4), albl, font=f_ang, fill="#6A565A")
            draw.text((gx + 4, gy + ch + 4), f"{sp['displayName']}", font=f_lbl, fill="#3E2735")

    out = OUT_DIR / "mirror_v41_34_profile_sculpt_proof.png"
    canvas.convert("RGB").save(out)
    return out


def render_v42_profiles_closeup_proof(catalog: dict[str, Any]) -> Path:
    """2x ZOOMED Head & Bust Craft Audit Sheet: Front · 3/4 R · Profile for all 18 v4 species."""
    groups = [
        ("Dinosaurs", ["t_rex", "triceratops", "stegosaurus", "brachiosaurus", "ankylosaurus", "parasaurolophus"]),
        ("Sea Creatures", ["octopus", "narwhal", "axolotl", "atlantic_puffin", "sea_turtle", "blue_whale"]),
        ("Birds & Land", ["flamingo", "kingfisher", "highland_cow", "raccoon", "alpaca", "pangolin"]),
    ]
    cw, ch = 172, 172
    pad = 10
    ang_gap = 6
    row_w = cw * 3 + ang_gap * 2
    cols = 3
    rows = 6
    header_h = 84
    sec_h = 28
    W = cols * row_w + (cols + 1) * 24
    H = header_h + sec_h + rows * (ch + 28 + pad) + pad
    canvas = Image.new("RGBA", (W, H), "#F6F1E8")
    draw = ImageDraw.Draw(canvas)
    f_title = load_font(26, bold=True)
    f_sec = load_font(18, bold=True)
    f_lbl = load_font(15, bold=True)
    f_ang = load_font(11, bold=True)

    draw.text((24, 20), "Mirror v4.2 — 2× Zoomed Zoological Head, Snout & Profile Craft Audit (18 Species)", font=f_title, fill="#3E2735")
    angles = (("front", "Front"), ("three_quarter_right", "3/4 R"), ("profile_right", "Profile"))

    for col_i, (gname, sids) in enumerate(groups):
        gx = 24 + col_i * (row_w + 24)
        accent = "#C9674E" if col_i == 0 else ("#4D7A6C" if col_i == 1 else "#5D5570")
        draw.text((gx, 58), gname, font=f_sec, fill=accent)
        for row_i, sid in enumerate(sids):
            sp = catalog["species"][sid]
            gy = header_h + sec_h + row_i * (ch + 28 + pad)
            bg = shift_hex(sp["defaultTints"]["bg"], 0.44)
            for k, (ang, albl) in enumerate(angles):
                px = gx + k * (cw + ang_gap)
                draw.rounded_rectangle((px, gy, px + cw, gy + ch), radius=12, fill=bg)
                img = render_character(catalog, sid, cw, ch, framing="portrait", view_angle=ang)
                canvas.alpha_composite(img, (px, gy))
                draw.text((px + 6, gy + 4), albl, font=f_ang, fill="#6A565A")
            draw.text((gx + 4, gy + ch + 4), f"{sp['displayName']} · {sp['speciesClass']}", font=f_lbl, fill="#3E2735")

    out = OUT_DIR / "mirror_v42_profiles_closeup_proof.png"
    canvas.convert("RGB").save(out)
    return out


def render_v42_full_turnaround_proof(catalog: dict[str, Any]) -> Path:
    """Updated full-body Front · 3/4 R · Profile · Back proof for all 18 v4 species."""
    out = render_v41_sculpt_proof(catalog)
    dest = OUT_DIR / "mirror_v42_full_turnaround_proof.png"
    img = Image.open(out)
    draw = ImageDraw.Draw(img)
    draw.rectangle((20, 16, 1200, 50), fill="#F6F1E8")
    draw.text((24, 20), "Mirror v4.2 — Full-Body Zoological Turnaround Proof (Front · 3/4 R · Profile · Back)", font=load_font(26, bold=True), fill="#3E2735")
    img.save(dest)
    return dest


def main() -> None:
    catalog = json.loads(PACK_PATH.read_text(encoding="utf-8"))
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    if "--v42" in sys.argv:
        p1 = render_v42_profiles_closeup_proof(catalog)
        p2 = render_v42_full_turnaround_proof(catalog)
        print(f"Rendered:\n  {p1}\n  {p2}")
        return
    if "--v41" in sys.argv:
        p = render_v41_sculpt_proof(catalog)
        print(f"Rendered:\n  {p}")
        return
    p1 = render_sea_and_dinosaurs_sheet(catalog)
    p2 = render_new_18_species_sheet(catalog)
    p3 = render_biome_outfits_sheet(catalog)
    p4 = render_v41_sculpt_proof(catalog)
    print(f"Rendered:\n  {p1}\n  {p2}\n  {p3}\n  {p4}")


if __name__ == "__main__":
    main()
