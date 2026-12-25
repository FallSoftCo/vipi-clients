"""Mirror v4.3 Visual Proof Renderer:
1. mirror_v43_jaw_mouth_audit_v4_18.png (2x zoomed Front · 3/4 R · Profile across all 18 v4 species)
2. mirror_v43_jaw_mouth_audit_v3_18.png (2x zoomed Front · 3/4 R [· Profile for 4 flagships] across all 18 v3 species)
3. mirror_v43_expressions_34_profile_proof.png (5 expressions in 3/4 R & Profile across 6 flagship species)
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

from scripts.mirror_v3.jaw_anchors import get_jaw_anchor, render_jaw_mouth
from scripts.mirror_v3.render_proof import load_font, render_character, shift_hex
from scripts.mirror_v3.schema import PartDef
from scripts.mirror_v3.shape_style import apply_shape_first_style
from scripts.mirror_v3.species_registry import SPECIES_BY_ID
from scripts.mirror_v3.species_v4_extra import NEW_V4_SPECIES
from scripts.mirror_v3.v4_anatomy import build_v4_species_parts
from scripts.mirror_v3.v4_heads import build_v4_head_layers

OUT_DIR = Path("/home/ai/.gemini/antigravity-cli/brain/28031b9e-85e0-4e30-88df-d2c4d9891035")
PACK_PATH = ROOT / "data" / "mirror" / "core-pack-v3.json"


def _render_portrait_grid(catalog: dict[str, Any], groups: list[tuple[str, list[str]]], title: str, out_name: str, show_prof_only_if_present: bool = False) -> Path:
    cw, ch = 172, 172
    pad = 10
    ang_gap = 6
    row_w = cw * 3 + ang_gap * 2
    cols = len(groups)
    rows = max(len(g[1]) for g in groups)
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

    draw.text((24, 20), title, font=f_title, fill="#3E2735")
    angles = (("front", "Front"), ("three_quarter_right", "3/4 R"), ("profile_right", "Profile"))

    for col_i, (gname, sids) in enumerate(groups):
        gx = 24 + col_i * (row_w + 24)
        accent = "#C9674E" if col_i == 0 else ("#4D7A6C" if col_i == 1 else "#5D5570")
        draw.text((gx, 58), gname, font=f_sec, fill=accent)
        for row_i, sid in enumerate(sids):
            sp = catalog["species"][sid]
            gy = header_h + sec_h + row_i * (ch + 28 + pad)
            bg = shift_hex(sp["defaultTints"]["bg"], 0.44)
            ang_map = sp.get("defaultPartsByAngle", {})
            for k, (ang, albl) in enumerate(angles):
                px = gx + k * (cw + ang_gap)
                if show_prof_only_if_present and ang == "profile_right" and ang not in ang_map:
                    draw.rounded_rectangle((px, gy, px + cw, gy + ch), radius=12, fill="#EFE9DF")
                    draw.text((px + 26, gy + 78), "— 3/4 mirrored —", font=f_ang, fill="#8A7B7E")
                    continue
                draw.rounded_rectangle((px, gy, px + cw, gy + ch), radius=12, fill=bg)
                img = render_character(catalog, sid, cw, ch, framing="portrait", view_angle=ang)
                canvas.alpha_composite(img, (px, gy))
                draw.text((px + 6, gy + 4), albl, font=f_ang, fill="#6A565A")
            draw.text((gx + 4, gy + ch + 4), f"{sp['displayName']} · {sp['speciesClass']}", font=f_lbl, fill="#3E2735")

    out = OUT_DIR / out_name
    canvas.convert("RGB").save(out)
    return out


def _render_v4_with_expr(catalog: dict[str, Any], s_obj, expr: str, angle: str, size: int) -> Image.Image:
    """Temporarily swap v4 head layers for `expr` to verify real JawAnchor expression motion in 3/4 & Profile!"""
    tmp_cat = {
        **catalog,
        "parts": list(catalog["parts"]),
    }
    sid = s_obj.species_id
    suf = {"front": "", "three_quarter_right": "_3q", "profile_right": "_prof"}[angle]
    hl = build_v4_head_layers(s_obj, angle, expr=expr)
    swap_ids = {f"nose_muzzle_{sid}{suf}", f"eyes_{sid}{suf}", f"head_{sid}{suf}", f"markings_{sid}{suf}", f"ears_back_{sid}{suf}"}
    parts_by_id = {p["partId"]: p for p in tmp_cat["parts"]}
    for slot_k in ("nose_muzzle", "eyes", "head", "markings", "ears_back"):
        pid = f"{slot_k}_{sid}{suf}"
        if pid in swap_ids and hl[slot_k]:
            pdef = PartDef(pid, pid, slot_k, slot_k, (128, 128), hl[slot_k], base_z=110 if slot_k == "nose_muzzle" else 90 if slot_k == "eyes" else 60)
            parts_by_id[pid] = pdef.to_obj()
    tmp_cat["parts"] = list(parts_by_id.values())
    tmp_cat = apply_shape_first_style(tmp_cat)
    return render_character(tmp_cat, sid, size, size, framing="portrait", view_angle=angle)


def _render_v3_red_fox_expr(catalog: dict[str, Any], expr: str, angle: str, size: int) -> Image.Image:
    """Render Red Fox 3/4 R / Profile with JawAnchor expression mouth swapped onto nose_muzzle."""
    sid = "red_fox"
    suf = "_3q" if angle == "three_quarter_right" else "_prof"
    pid = f"nose_muzzle_{sid}{suf}"
    parts_by_id = {p["partId"]: dict(p) for p in catalog["parts"]}
    orig = parts_by_id[pid]
    # Keep nose/muzzle ellipses (all paths except final mouth stroke), append new expression mouth!
    keep_paths = [p for p in orig["paths"][:-1]]
    expr_prims = render_jaw_mouth(get_jaw_anchor(sid, angle), expr, angle)
    new_paths = keep_paths + [pr.to_obj() for pr in expr_prims]
    parts_by_id[pid] = {**orig, "paths": new_paths}
    tmp_cat = {**catalog, "parts": list(parts_by_id.values())}
    return render_character(tmp_cat, sid, size, size, framing="portrait", view_angle=angle)


def render_expressions_34_profile_proof(catalog: dict[str, Any]) -> Path:
    v4_map = {s.species_id: s for s in NEW_V4_SPECIES}
    species_rows = ["alpaca", "t_rex", "triceratops", "atlantic_puffin", "blue_whale", "red_fox"]
    exprs = ["calm_warm", "joyful_smile", "laughing_crinkle", "surprised_oh", "determined"]
    cw, ch = 132, 132
    pad = 8
    header_h = 88
    label_w = 152
    W = label_w + len(exprs) * (cw * 2 + 12) + 28
    H = header_h + len(species_rows) * (ch + 16) + 20
    canvas = Image.new("RGBA", (W, H), "#F6F1E8")
    draw = ImageDraw.Draw(canvas)
    f_title = load_font(25, bold=True)
    f_col = load_font(14, bold=True)
    f_row = load_font(16, bold=True)
    f_ang = load_font(10, bold=True)

    draw.text((20, 20), "Mirror v4.3 — JawAnchor Expressions in 3/4 R & Profile (6 Flagships × 5 Expressions)", font=f_title, fill="#3E2735")
    for ci, ex in enumerate(exprs):
        cx0 = label_w + ci * (cw * 2 + 12)
        draw.text((cx0 + 6, 60), ex.replace("_", " "), font=f_col, fill="#4D7A6C")

    for ri, sid in enumerate(species_rows):
        sp = catalog["species"][sid]
        bg = shift_hex(sp["defaultTints"]["bg"], 0.44)
        ry = header_h + ri * (ch + 16)
        draw.text((20, ry + 52), sp["displayName"], font=f_row, fill="#3E2735")
        for ci, ex in enumerate(exprs):
            cx0 = label_w + ci * (cw * 2 + 12)
            for ai, (ang, albl) in enumerate((("three_quarter_right", "3/4"), ("profile_right", "Prof"))):
                px = cx0 + ai * (cw + 4)
                draw.rounded_rectangle((px, ry, px + cw, ry + ch), radius=10, fill=bg)
                if sid == "red_fox":
                    img = _render_v3_red_fox_expr(catalog, ex, ang, cw)
                else:
                    img = _render_v4_with_expr(catalog, v4_map[sid], ex, ang, cw)
                canvas.alpha_composite(img, (px, ry))
                draw.text((px + 5, ry + 4), albl, font=f_ang, fill="#6A565A")

    out = OUT_DIR / "mirror_v43_expressions_34_profile_proof.png"
    canvas.convert("RGB").save(out)
    return out


def main() -> None:
    catalog = json.loads(PACK_PATH.read_text(encoding="utf-8"))
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    v4_groups = [
        ("Dinosaurs", ["t_rex", "triceratops", "stegosaurus", "brachiosaurus", "ankylosaurus", "parasaurolophus"]),
        ("Sea Creatures", ["octopus", "narwhal", "axolotl", "atlantic_puffin", "sea_turtle", "blue_whale"]),
        ("Birds & Land", ["flamingo", "kingfisher", "highland_cow", "raccoon", "alpaca", "pangolin"]),
    ]
    v3_groups = [
        ("Woodland & Farm", ["red_fox", "cottontail_rabbit", "grizzly_bear", "hedgehog", "tanuki", "capybara"]),
        ("Companions & Wild", ["tuxedo_cat", "shiba_inu", "corgi", "red_panda", "snow_leopard", "koala"]),
        ("Birds, Sea & Frog", ["barn_owl", "emperor_penguin", "raven", "sea_otter", "fennec_fox", "tree_frog"]),
    ]
    p1 = _render_portrait_grid(catalog, v4_groups, "Mirror v4.3 — JawAnchor Mouth & Jaw Audit (18 v4 Species)", "mirror_v43_jaw_mouth_audit_v4_18.png")
    p2 = _render_portrait_grid(catalog, v3_groups, "Mirror v4.3 — JawAnchor Mouth & Jaw Audit (18 v3 Species)", "mirror_v43_jaw_mouth_audit_v3_18.png", show_prof_only_if_present=True)
    p3 = render_expressions_34_profile_proof(catalog)
    print(f"Rendered:\n  {p1}\n  {p2}\n  {p3}")


if __name__ == "__main__":
    main()
