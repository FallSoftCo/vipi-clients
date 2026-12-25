"""Mirror v3.2 Phase 1 Proof Renderer:
1. mirror_v32_turnaround_proof.png (5-angle S-curve lineless turnarounds)
2. mirror_v32_animation_frames_proof.png (all 6 multi-frame animation cycles)
3. mirror_v32_expressions_sheet.png (6 diverse species x 10 editorial expressions)
4. mirror_v32_walk_cycle.gif & mirror_v32_actions.gif (smooth looping previews)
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

from scripts.mirror_v3.expressions import EXPRESSION_IDS
from scripts.mirror_v3.render_proof import load_font, render_character, shift_hex

OUT_DIR = Path("/home/ai/.gemini/antigravity-cli/brain/28031b9e-85e0-4e30-88df-d2c4d9891035")
PACK_PATH = ROOT / "data" / "mirror" / "core-pack-v3.json"


def _expr_overrides(expr: str) -> dict[str, str | None]:
    return {
        "eyes": f"expr_eyes_{expr}",
        "eyebrows": f"expr_brows_{expr}",
        "mouth": f"expr_mouth_{expr}",
    }


def render_turnaround_v32(catalog: dict[str, Any]) -> Path:
    flagships = ["red_fox", "capybara", "barn_owl", "red_panda"]
    angles = [
        ("front", "Front"),
        ("three_quarter_right", "3/4 Right"),
        ("three_quarter_left", "3/4 Left"),
        ("profile_right", "Profile Right"),
        ("back", "Back"),
    ]
    cw, ch = 264, 350
    pad = 20
    header_h = 92
    row_label_h = 34
    W = len(angles) * cw + (len(angles) + 1) * pad
    H = header_h + len(flagships) * (ch + row_label_h + pad) + pad
    canvas = Image.new("RGBA", (W, H), "#F6F1E8")
    draw = ImageDraw.Draw(canvas)
    f_title = load_font(28, bold=True)
    f_col = load_font(16, bold=True)
    f_name = load_font(17, bold=True)

    draw.text((pad, 22), "Mirror v3.2 — Five-Angle S-Curve Lineless Turnaround", font=f_title, fill="#3E2735")
    for j, (_, col_name) in enumerate(angles):
        draw.text((pad + j * (cw + pad) + 6, 58), col_name, font=f_col, fill="#6A565A")

    for i, sid in enumerate(flagships):
        sp = catalog["species"][sid]
        y0 = header_h + i * (ch + row_label_h + pad)
        bg_soft = shift_hex(sp["defaultTints"]["bg"], 0.42)
        for j, (ang, _) in enumerate(angles):
            x0 = pad + j * (cw + pad)
            draw.rounded_rectangle((x0, y0, x0 + cw, y0 + ch), radius=16, fill=bg_soft)
            img = render_character(catalog, sid, cw, ch, framing="full_body", view_angle=ang)
            canvas.alpha_composite(img, (x0, y0))
        draw.text((pad + 4, y0 + ch + 6), sp["displayName"], font=f_name, fill="#3E2735")

    out = OUT_DIR / "mirror_v32_turnaround_proof.png"
    canvas.convert("RGB").save(out)
    return out


def render_animation_frames_proof(catalog: dict[str, Any]) -> Path:
    rows: list[tuple[str, list[tuple[str, str, float, str, str, dict[str, str | None] | None]]]] = [
        (
            "walking_stroll — 8 frames (3/4 Right)",
            [
                ("red_fox", "walking_stroll", i * 125, f"F{i}", "three_quarter_right", None)
                for i in range(8)
            ],
        ),
        (
            "walking_stroll — 8 frames (Profile Right)",
            [
                ("red_fox", "walking_stroll", i * 125, f"P{i}", "profile_right", None)
                for i in range(8)
            ],
        ),
        (
            "wave_hi — 5 frames (Front)",
            [
                ("red_fox", "wave_hi", i * 250, f"W{i}", "front", {"prop_hand": None})
                for i in range(5)
            ],
        ),
        (
            "sip_coffee — 4 frames (Front)",
            [
                ("capybara", "sip_coffee", i * 700, f"S{i}", "front", {"prop_hand": None})
                for i in range(4)
            ],
        ),
        (
            "reading_book — 4 frames (Front)",
            [
                ("barn_owl", "reading_book", i * 800, f"R{i}", "front", {"prop_hand": None})
                for i in range(4)
            ],
        ),
        (
            "idle_breathe — 4 frames (Front)",
            [
                ("red_panda", "idle_breathe", i * 800, f"I{i}", "front", None)
                for i in range(4)
            ],
        ),
        (
            "happy_hop — 5 frames (Front)",
            [
                ("red_panda", "happy_hop", t, lbl, "front", None)
                for t, lbl in ((0, "Squash"), (200, "Launch"), (450, "Apex"), (700, "Drop"), (900, "Settle"))
            ],
        ),
    ]
    cw, ch = 176, 234
    pad = 14
    max_cols = 8
    header_h = 74
    sec_h = 34
    row_h = sec_h + ch + 28 + pad
    W = max_cols * cw + (max_cols + 1) * pad
    H = header_h + len(rows) * row_h + pad
    canvas = Image.new("RGBA", (W, H), "#F6F1E8")
    draw = ImageDraw.Draw(canvas)
    f_title = load_font(28, bold=True)
    f_sec = load_font(18, bold=True)
    f_lbl = load_font(14, bold=True)

    draw.text((pad, 22), "Mirror v3.2 — Full Multi-Frame Animation Audit", font=f_title, fill="#3E2735")
    y = header_h
    for sec_title, frames in rows:
        draw.text((pad, y + 6), sec_title, font=f_sec, fill="#4E3B42")
        fy = y + sec_h
        for i, (sid, cid, t_ms, lbl, ang, ovr) in enumerate(frames):
            x0 = pad + i * (cw + pad)
            sp_bg = catalog["species"][sid]["defaultTints"]["bg"]
            draw.rounded_rectangle((x0, fy, x0 + cw, fy + ch), radius=12, fill=shift_hex(sp_bg, 0.35))
            img = render_character(catalog, sid, cw, ch, framing="full_body", slot_overrides=ovr, clip_id=cid, time_ms=t_ms, view_angle=ang)
            canvas.alpha_composite(img, (x0, fy))
            draw.text((x0 + 6, fy + ch + 5), lbl, font=f_lbl, fill="#524046")
        y += row_h

    out = OUT_DIR / "mirror_v32_animation_frames_proof.png"
    canvas.convert("RGB").save(out)
    return out


def render_expressions_sheet(catalog: dict[str, Any]) -> Path:
    species_ids = ["red_fox", "capybara", "barn_owl", "red_panda", "tree_frog", "emperor_penguin"]
    cw, ch = 152, 152
    pad = 12
    label_col_w = 176
    header_h = 92
    W = label_col_w + len(EXPRESSION_IDS) * (cw + pad) + pad
    H = header_h + len(species_ids) * (ch + pad) + pad
    canvas = Image.new("RGBA", (W, H), "#F6F1E8")
    draw = ImageDraw.Draw(canvas)
    f_title = load_font(28, bold=True)
    f_col = load_font(12, bold=True)
    f_row = load_font(16, bold=True)

    draw.text((pad, 20), "Mirror v3.2 — Ten Editorial Expressions × Six Anatomies", font=f_title, fill="#3E2735")
    for j, expr in enumerate(EXPRESSION_IDS):
        x0 = label_col_w + j * (cw + pad)
        draw.text((x0 + 4, 58), expr.replace("_", " "), font=f_col, fill="#5B4850")

    for i, sid in enumerate(species_ids):
        sp = catalog["species"][sid]
        y0 = header_h + i * (ch + pad)
        draw.text((pad + 4, y0 + ch // 2 - 10), sp["displayName"], font=f_row, fill="#3E2735")
        for j, expr in enumerate(EXPRESSION_IDS):
            x0 = label_col_w + j * (cw + pad)
            img = render_character(
                catalog,
                sid,
                cw,
                ch,
                framing="portrait",
                slot_overrides=_expr_overrides(expr),
                view_angle="front",
            )
            canvas.alpha_composite(img, (x0, y0))

    out = OUT_DIR / "mirror_v32_expressions_sheet.png"
    canvas.convert("RGB").save(out)
    return out


def render_preview_gifs(catalog: dict[str, Any]) -> tuple[Path, Path]:
    # 1. Smooth looping walk cycle GIF (Red Fox 3/4R + Capybara 3/4L + Barn Owl Profile)
    walk_frames: list[Image.Image] = []
    for k in range(16):
        t_ms = (k * 1000.0) / 16.0
        fr = Image.new("RGBA", (660, 310), "#F6F1E8")
        f1 = render_character(catalog, "red_fox", 200, 266, framing="full_body", clip_id="walking_stroll", time_ms=t_ms, view_angle="three_quarter_right")
        f2 = render_character(catalog, "capybara", 200, 266, framing="full_body", clip_id="walking_stroll", time_ms=t_ms, view_angle="three_quarter_left")
        f3 = render_character(catalog, "barn_owl", 200, 266, framing="full_body", clip_id="walking_stroll", time_ms=t_ms, view_angle="profile_right")
        fr.alpha_composite(f1, (20, 24))
        fr.alpha_composite(f2, (230, 24))
        fr.alpha_composite(f3, (440, 24))
        walk_frames.append(fr.convert("P", palette=Image.ADAPTIVE, colors=128))
    p_walk = OUT_DIR / "mirror_v32_walk_cycle.gif"
    walk_frames[0].save(p_walk, save_all=True, append_images=walk_frames[1:], duration=65, loop=0, optimize=True)

    # 2. Looping actions GIF (Wave + Sip Coffee + Reading + Happy Hop)
    act_frames: list[Image.Image] = []
    for k in range(20):
        fr = Image.new("RGBA", (860, 310), "#F6F1E8")
        w = render_character(catalog, "red_fox", 196, 260, framing="full_body", slot_overrides={"prop_hand": None}, clip_id="wave_hi", time_ms=(k * 1250.0) / 20.0)
        s = render_character(catalog, "capybara", 196, 260, framing="full_body", slot_overrides={"prop_hand": None}, clip_id="sip_coffee", time_ms=(k * 2800.0) / 20.0)
        r = render_character(catalog, "barn_owl", 196, 260, framing="full_body", slot_overrides={"prop_hand": None}, clip_id="reading_book", time_ms=(k * 3200.0) / 20.0)
        h = render_character(catalog, "red_panda", 196, 260, framing="full_body", clip_id="happy_hop", time_ms=(k * 1000.0) / 20.0)
        fr.alpha_composite(w, (16, 26))
        fr.alpha_composite(s, (226, 26))
        fr.alpha_composite(r, (436, 26))
        fr.alpha_composite(h, (646, 26))
        act_frames.append(fr.convert("P", palette=Image.ADAPTIVE, colors=128))
    p_act = OUT_DIR / "mirror_v32_actions.gif"
    act_frames[0].save(p_act, save_all=True, append_images=act_frames[1:], duration=85, loop=0, optimize=True)
    return p_walk, p_act


def main() -> None:
    catalog = json.loads(PACK_PATH.read_text(encoding="utf-8"))
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    p1 = render_turnaround_v32(catalog)
    p2 = render_animation_frames_proof(catalog)
    p3 = render_expressions_sheet(catalog)
    g1, g2 = render_preview_gifs(catalog)
    print(f"Rendered:\n  {p1}\n  {p2}\n  {p3}\n  {g1}\n  {g2}")


if __name__ == "__main__":
    main()
