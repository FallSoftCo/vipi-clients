"""Mirror Wardrobe 1-by-1 Visual Proof Renderer & Sandbox Telemetry Gate.

Compiles the catalog in memory (never mutates tracked core-pack-v3.json files)
and renders high-resolution proofs across 5 camera angles and 4 body archetypes:
  - woodland: red_fox
  - bird/seabird: atlantic_puffin
  - dinosaur: t_rex
  - sea_creature: octopus
"""

from __future__ import annotations

import argparse
from pathlib import Path
import re
import sys
from typing import Any

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[2]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from scripts.mirror_v3.build_pack import build_catalog_dict
from scripts.mirror_v3.render_proof import load_font, render_character, shift_hex

WAVE1_OUTFITS: list[tuple[str, str, str, dict[str, str | None]]] = [
    ("01", "tailored_overcoat", "Tailored Overcoat", {"outfit_outer": "tailored_overcoat", "scarf": None, "headwear": None, "glasses": None, "prop_hand": None}),
    ("02", "cropped_bomber", "Cropped Bomber", {"outfit_outer": "cropped_bomber", "scarf": None, "headwear": None, "glasses": None, "prop_hand": None}),
    ("03", "turtleneck_blazer", "Turtleneck & Blazer", {"outfit_outer": "turtleneck_blazer", "scarf": None, "headwear": None, "glasses": None, "prop_hand": None}),
    ("04", "wide_trousers", "Wide Trousers", {"bottoms": "wide_trousers", "outfit_outer": None, "scarf": None, "headwear": None, "glasses": None, "prop_hand": None}),
    ("05", "chunky_sneakers", "Chunky Sneakers", {"shoes": "chunky_sneakers", "outfit_outer": None, "scarf": None, "headwear": None, "glasses": None, "prop_hand": None}),
    ("06", "bucket_hat", "Bucket Hat", {"headwear": "bucket_hat", "glasses": None, "prop_hand": None}),
    ("07", "crossbody_messenger", "Crossbody Messenger", {"outfit_outer": "crossbody_messenger", "scarf": None, "headwear": None, "glasses": None, "prop_hand": None}),
]

WAVE2_OUTFITS: list[tuple[str, str, str, dict[str, str | None]]] = [
    ("08", "fisherman_cable_knit", "Fisherman Cable Knit", {"outfit_base": "fisherman_cable_knit", "outfit_outer": None, "scarf": None, "headwear": None, "glasses": None, "prop_hand": None}),
    ("09", "waxed_rain_slicker", "Waxed Rain Slicker", {"outfit_outer": "waxed_rain_slicker", "scarf": None, "headwear": None, "glasses": None, "prop_hand": None}),
    ("10", "denim_overalls", "Denim Overalls", {"outfit_base": "denim_overalls", "outfit_outer": None, "scarf": None, "headwear": None, "glasses": None, "prop_hand": None}),
    ("11", "plaid_flannel", "Plaid Flannel", {"outfit_base": "plaid_flannel", "outfit_outer": None, "scarf": None, "headwear": None, "glasses": None, "prop_hand": None}),
    ("12", "straw_sunhat", "Straw Sunhat", {"headwear": "straw_sunhat", "glasses": None, "prop_hand": None}),
    ("13", "rubber_wellies", "Rubber Wellies", {"shoes": "rubber_wellies", "outfit_outer": None, "scarf": None, "headwear": None, "glasses": None, "prop_hand": None}),
    ("14", "hiking_boots", "Hiking Boots", {"shoes": "hiking_boots", "outfit_outer": None, "scarf": None, "headwear": None, "glasses": None, "prop_hand": None}),
]

WAVE3_OUTFITS: list[tuple[str, str, str, dict[str, str | None]]] = [
    ("15", "cozy_cardigan", "Cozy Cardigan", {"outfit_base": "cozy_cardigan", "outfit_outer": None, "scarf": None, "headwear": None, "glasses": None, "prop_hand": None}),
    ("16", "quilted_vest", "Quilted Vest", {"outfit_outer": "quilted_vest", "scarf": None, "headwear": None, "glasses": None, "prop_hand": None}),
    ("17", "linen_tunic", "Linen Tunic", {"outfit_base": "linen_tunic", "outfit_outer": None, "scarf": None, "headwear": None, "glasses": None, "prop_hand": None}),
    ("18", "breton_tee", "Breton Striped Tee", {"outfit_base": "breton_tee", "outfit_outer": None, "scarf": None, "headwear": None, "glasses": None, "prop_hand": None}),
    ("19", "kimono_haori", "Kimono Haori", {"outfit_outer": "kimono_haori", "scarf": None, "headwear": None, "glasses": None, "prop_hand": None}),
    ("20", "serape_poncho", "Serape Poncho", {"outfit_outer": "serape_poncho", "scarf": None, "headwear": None, "glasses": None, "prop_hand": None}),
    ("21", "hijab", "Hijab Wrap", {"headwear": "hijab", "glasses": None, "prop_hand": None}),
]

WAVE4_OUTFITS: list[tuple[str, str, str, dict[str, str | None]]] = [
    ("22", "dastar_turban", "Dastar Turban", {"headwear": "dastar_turban", "glasses": None, "prop_hand": None}),
    ("23", "cat_eye_glasses", "Cat-Eye Glasses", {"glasses": "cat_eye_glasses", "headwear": None, "prop_hand": None}),
    ("24", "acoustic_guitar", "Acoustic Guitar", {"prop_hand": "acoustic_guitar", "scarf": None, "headwear": None, "glasses": None}),
    ("25", "film_camera", "Film Camera", {"prop_hand": "film_camera", "scarf": None, "headwear": None, "glasses": None}),
    ("26", "boba_tea", "Boba Milk Tea", {"prop_hand": "boba_tea", "scarf": None, "headwear": None, "glasses": None}),
    ("27", "umbrella", "Walking Umbrella", {"prop_hand": "umbrella", "scarf": None, "headwear": None, "glasses": None}),
    ("28", "canvas_tote", "Canvas Tote", {"prop_hand": "canvas_tote", "scarf": None, "headwear": None, "glasses": None}),
]

WAVE5A_OUTFITS: list[tuple[str, str, str, dict[str, str | None]]] = [
    ("29", "glasses_round", "Round Glasses", {"glasses": "glasses_round", "headwear": None, "prop_hand": None}),
    ("30", "beanie_knit", "Knit Cuffed Beanie", {"headwear": "beanie_knit", "glasses": None, "prop_hand": None}),
    ("31", "beret_guava", "Guava Wool Beret", {"headwear": "beret_guava", "glasses": None, "prop_hand": None}),
    ("32", "scarf_knit", "Ribbed Knit Scarf", {"scarf": "scarf_knit", "headwear": None, "glasses": None, "prop_hand": None}),
    ("33", "sneakers_canvas", "Canvas Sneakers", {"shoes": "sneakers_canvas", "outfit_outer": None, "scarf": None, "headwear": None, "glasses": None, "prop_hand": None}),
]

WAVE5B_OUTFITS: list[tuple[str, str, str, dict[str, str | None]]] = [
    ("34", "jeans_cuffed", "Cuffed Jeans", {"bottoms": "jeans_cuffed", "outfit_outer": None, "scarf": None, "headwear": None, "glasses": None, "prop_hand": None}),
    ("35", "hoodie_cozy", "Cozy Raglan Hoodie", {"outfit_base": "hoodie_cozy", "outfit_outer": None, "scarf": None, "headwear": None, "glasses": None, "prop_hand": None}),
    ("36", "trench_editorial", "Editorial Trench", {"outfit_outer": "trench_editorial", "scarf": None, "headwear": None, "glasses": None, "prop_hand": None}),
    ("37", "coffee_cup", "Matcha Latte Cup", {"prop_hand": "coffee_cup", "scarf": None, "headwear": None, "glasses": None}),
    ("38", "open_book", "Hardcover Book", {"prop_hand": "open_book", "scarf": None, "headwear": None, "glasses": None}),
]

ALL_OUTFITS: list[tuple[str, str, str, dict[str, str | None]]] = WAVE1_OUTFITS + WAVE2_OUTFITS + WAVE3_OUTFITS + WAVE4_OUTFITS + WAVE5A_OUTFITS + WAVE5B_OUTFITS

ARCHETYPES: list[tuple[str, str]] = [
    ("red_fox", "Red Fox (Woodland)"),
    ("atlantic_puffin", "Puffin (Bird)"),
    ("t_rex", "T-Rex (Dinosaur)"),
    ("octopus", "Octopus (Sea)"),
]

ANGLES: list[tuple[str, str]] = [
    ("front", "FRONT"),
    ("three_quarter_right", "3/4 R"),
    ("three_quarter_left", "3/4 L"),
    ("profile_right", "PROFILE"),
    ("back", "BACK"),
]

_CMD_RE = re.compile(r"[MLQCZmlqcz]")
_OUT_BRAIN = Path("/home/ai/.gemini/antigravity-cli/brain/28031b9e-85e0-4e30-88df-d2c4d9891035")
_SCRATCH = Path("/home/ai/.gemini/antigravity-cli/brain/0627e2f2-f1db-420a-86d1-7386a79102e7/scratch")

MAX_PATHS_CAP = 32
MAX_CMDS_CAP = 512

# Crop boxes in 256×340 vector space for 3× tailoring close-ups by slot
_SLOT_ZOOM_BOX: dict[str, tuple[float, float, float, float]] = {
    "outfit_outer": (56, 144, 200, 294),
    "outfit_base": (60, 144, 196, 276),
    "bottoms": (74, 214, 182, 326),
    "shoes": (76, 274, 180, 330),
    "headwear": (60, 20, 196, 122),
    "glasses": (68, 74, 188, 166),
    "scarf": (64, 128, 192, 240),
    "prop_hand": (82, 108, 224, 274),
}
_PART_ZOOM_BOX: dict[str, tuple[float, float, float, float]] = {
    "umbrella": (84, 14, 228, 158),
}


def count_cmds(d: str) -> int:
    return len(_CMD_RE.findall(d))


def check_wardrobe_telemetry(catalog: dict[str, Any], target_ids: list[str] | None = None) -> dict[str, Any]:
    """Validate max paths/part <= 32, max cmds/part <= 512, and 0 stroke primitives."""
    id_set = set(target_ids) if target_ids is not None else None
    per_part: list[dict[str, Any]] = []
    errors: list[str] = []

    for part in catalog["parts"]:
        pid = part["partId"]
        if id_set is not None and pid not in id_set:
            continue
        if id_set is None and part["slot"] not in (
            "outfit_base", "outfit_outer", "bottoms", "shoes", "headwear", "scarf", "glasses", "prop_hand",
        ):
            continue
        # Skip per-species anatomy parts when checking shared wardrobe ids
        if id_set is None and any(pid.startswith(f"{sl}_") for sl in ("outfit_base", "bottoms", "headwear", "scarf", "glasses")):
            continue

        max_paths = len(part.get("paths", []))
        max_cmds = sum(count_cmds(p["d"]) for p in part.get("paths", []))
        stroke_count = sum(1 for p in part.get("paths", []) if p.get("strokeRole") or p.get("strokeWidth"))
        worst_fit = "default"

        for sid, fit in (part.get("speciesFits") or {}).items():
            fpaths = fit.get("paths") or []
            np = len(fpaths)
            nc = sum(count_cmds(p["d"]) for p in fpaths)
            ns = sum(1 for p in fpaths if p.get("strokeRole") or p.get("strokeWidth"))
            if np > max_paths:
                max_paths = np
                worst_fit = f"{sid}(paths)"
            if nc > max_cmds:
                max_cmds = nc
                worst_fit = f"{sid}(cmds)"
            stroke_count += ns

        fits_n = len({k.split("@", 1)[0] for k in (part.get("speciesFits") or {})})
        rec = {
            "partId": pid,
            "slot": part["slot"],
            "maxPaths": max_paths,
            "maxCmds": max_cmds,
            "strokes": stroke_count,
            "speciesFits": fits_n,
            "worst": worst_fit,
        }
        per_part.append(rec)
        if max_paths > MAX_PATHS_CAP:
            errors.append(f"{pid}: maxPaths={max_paths} > {MAX_PATHS_CAP} ({worst_fit})")
        if max_cmds > MAX_CMDS_CAP:
            errors.append(f"{pid}: maxCmds={max_cmds} > {MAX_CMDS_CAP} ({worst_fit})")
        if id_set is not None and stroke_count > 0:
            errors.append(f"{pid}: strokes={stroke_count} (expected 0 lineless gouache!)")

    return {"parts": per_part, "errors": errors}


def _render_zoom_crop(
    catalog: dict[str, Any],
    species_id: str,
    slot: str,
    overrides: dict[str, str | None],
    view_angle: str,
    out_w: int,
    out_h: int,
) -> Image.Image:
    pid = overrides.get(slot) or ""
    x0, y0, x1, y1 = _PART_ZOOM_BOX.get(pid) or _SLOT_ZOOM_BOX.get(slot, (66, 148, 190, 290))
    scale = 4
    full = render_character(catalog, species_id, 256 * scale, 340 * scale, framing="full_body", slot_overrides=overrides, view_angle=view_angle)
    crop = full.crop((int(x0 * scale), int(y0 * scale), int(x1 * scale), int(y1 * scale)))
    return crop.resize((out_w, out_h), Image.Resampling.LANCZOS)


def render_single_outfit_sheet(catalog: dict[str, Any], num: str, pid: str, name: str, overrides: dict[str, str | None], out_path: Path) -> Path:
    cw, ch = 156, 206
    zw, zh = 186, 186
    pad = 12
    lbl_w = 186
    header_h = 74
    ang_w = cw * len(ANGLES) + pad * (len(ANGLES) - 1)
    zoom_col_w = zw + 18
    W = lbl_w + ang_w + zoom_col_w + pad * 2
    H = header_h + len(ARCHETYPES) * (ch + pad) + 28
    canvas = Image.new("RGBA", (W, H), "#F6F1E8")
    draw = ImageDraw.Draw(canvas)
    f_title = load_font(22, bold=True)
    f_sub = load_font(13, bold=False)
    f_lbl = load_font(14, bold=True)
    f_ang = load_font(11, bold=True)

    part = next(p for p in catalog["parts"] if p["partId"] == pid)
    slot = part["slot"]
    telem = check_wardrobe_telemetry(catalog, [pid])["parts"][0]
    draw.text(
        (pad, 16),
        f"#{num} {name} (`{pid}`) — 5-Angle × 4-Archetype Audit",
        font=f_title,
        fill="#3E2735",
    )
    draw.text(
        (pad, 46),
        f"slot={slot}  biome={part.get('biome', 'universal')}  paths<={telem['maxPaths']}/{MAX_PATHS_CAP}  cmds<={telem['maxCmds']}/{MAX_CMDS_CAP}  strokes={telem['strokes']}  fits={telem['speciesFits']}/36",
        font=f_sub,
        fill="#5D5570",
    )

    for ri, (sid, slbl) in enumerate(ARCHETYPES):
        ry = header_h + ri * (ch + pad)
        bg = shift_hex(catalog["species"][sid]["defaultTints"]["bg"], 0.44)
        draw.text((pad, ry + ch // 2 - 10), slbl, font=f_lbl, fill="#3E2735")
        for ci, (ang, albl) in enumerate(ANGLES):
            px = lbl_w + ci * (cw + pad)
            draw.rounded_rectangle((px, ry, px + cw, ry + ch), radius=10, fill=bg)
            img = render_character(catalog, sid, cw, ch, framing="full_body", slot_overrides=overrides, view_angle=ang)
            canvas.alpha_composite(img, (px, ry))
            if ri == 0:
                draw.text((px + 6, ry + 4), albl, font=f_ang, fill="#6A565A")
        zx = lbl_w + ang_w + 18
        zy = ry + (ch - zh) // 2
        draw.rounded_rectangle((zx, zy, zx + zw, zy + zh), radius=10, fill=bg, outline="#D4C7B8", width=2)
        zimg = _render_zoom_crop(catalog, sid, slot, overrides, "front" if ri % 2 == 0 else "three_quarter_right", zw, zh)
        canvas.alpha_composite(zimg, (zx, zy))
        draw.text((zx + 6, zy + 4), "3× FRONT" if ri % 2 == 0 else "3× 3/4 R", font=f_ang, fill="#6A565A")

    out_path.parent.mkdir(parents=True, exist_ok=True)
    canvas.convert("RGB").save(out_path)
    return out_path


def render_wave_master_sheet(
    catalog: dict[str, Any],
    outfits: list[tuple[str, str, str, dict[str, str | None]]],
    title: str,
    out_path: Path,
) -> Path:
    """Master proof sheet for a wave of outfits: 5-angle turnarounds + 4-species matrix + 3× close-ups."""
    cw, ch = 112, 148
    mcw, mch = 104, 138
    zw, zh = 148, 148
    pad = 8
    sec_gap = 18
    header_h = 84
    lbl_w = 216

    turn_w = len(ANGLES) * cw + (len(ANGLES) - 1) * pad
    mat_w = len(ARCHETYPES) * mcw + (len(ARCHETYPES) - 1) * pad
    zoom_w = zw * 2 + pad
    W = pad + lbl_w + turn_w + sec_gap + mat_w + sec_gap + zoom_w + pad
    row_h = max(ch, zh) + 14
    H = header_h + 26 + len(outfits) * row_h + 28

    canvas = Image.new("RGBA", (W, H), "#F6F1E8")
    draw = ImageDraw.Draw(canvas)
    f_title = load_font(26, bold=True)
    f_sub = load_font(13, bold=False)
    f_sec = load_font(13, bold=True)
    f_lbl = load_font(15, bold=True)
    f_tiny = load_font(10, bold=True)

    ids = [o[1] for o in outfits]
    telem = check_wardrobe_telemetry(catalog, ids)
    max_p = max(r["maxPaths"] for r in telem["parts"])
    max_c = max(r["maxCmds"] for r in telem["parts"])
    tot_s = sum(r["strokes"] for r in telem["parts"])
    tmap = {r["partId"]: r for r in telem["parts"]}

    draw.text((pad + 6, 16), title, font=f_title, fill="#3E2735")
    draw.text(
        (pad + 6, 50),
        f"36 species fitted × 5 angles · max paths/part = {max_p}/{MAX_PATHS_CAP} · max cmds/part = {max_c}/{MAX_CMDS_CAP} · strokes = {tot_s} · zero wireframe lines",
        font=f_sub,
        fill="#4D7A6C" if not telem["errors"] else "#B03A2E",
    )

    x_turn = pad + lbl_w
    x_mat = x_turn + turn_w + sec_gap
    x_zoom = x_mat + mat_w + sec_gap
    hy = header_h
    draw.text((x_turn, hy), "5-Angle Turnaround (Red Fox)", font=f_sec, fill="#4D7A6C")
    draw.text((x_mat, hy), "4-Species Body-Archetype Fit Matrix (Front)", font=f_sec, fill="#5D5570")
    draw.text((x_zoom, hy), "3× Tailoring Close-Ups", font=f_sec, fill="#C9674E")

    for ri, (num, pid, name, overrides) in enumerate(outfits):
        ry = header_h + 24 + ri * row_h
        part = next(p for p in catalog["parts"] if p["partId"] == pid)
        slot = part["slot"]
        rt = tmap[pid]

        draw.rounded_rectangle((pad, ry, W - pad, ry + row_h - 6), radius=12, fill="#EFE9DE")
        draw.text((pad + 12, ry + 26), f"#{num} {name}", font=f_lbl, fill="#3E2735")
        draw.text((pad + 12, ry + 48), pid, font=f_sub, fill="#6A565A")
        draw.text((pad + 12, ry + 70), f"slot: {slot}", font=f_tiny, fill="#5D5570")
        draw.text((pad + 12, ry + 86), f"paths <= {rt['maxPaths']}/{MAX_PATHS_CAP}", font=f_tiny, fill="#4D7A6C")
        draw.text((pad + 12, ry + 100), f"cmds <= {rt['maxCmds']}/{MAX_CMDS_CAP}", font=f_tiny, fill="#4D7A6C")
        draw.text((pad + 12, ry + 114), f"strokes: {rt['strokes']} · fits: {rt['speciesFits']}/36", font=f_tiny, fill="#4D7A6C")

        fox_bg = shift_hex(catalog["species"]["red_fox"]["defaultTints"]["bg"], 0.44)
        for ci, (ang, albl) in enumerate(ANGLES):
            px = x_turn + ci * (cw + pad)
            py = ry + (row_h - 6 - ch) // 2
            draw.rounded_rectangle((px, py, px + cw, py + ch), radius=8, fill=fox_bg)
            img = render_character(catalog, "red_fox", cw, ch, framing="full_body", slot_overrides=overrides, view_angle=ang)
            canvas.alpha_composite(img, (px, py))
            draw.text((px + 4, py + 3), albl, font=f_tiny, fill="#6A565A")

        for ai, (sid, slbl) in enumerate(ARCHETYPES):
            px = x_mat + ai * (mcw + pad)
            py = ry + (row_h - 6 - mch) // 2
            bg = shift_hex(catalog["species"][sid]["defaultTints"]["bg"], 0.44)
            draw.rounded_rectangle((px, py, px + mcw, py + mch), radius=8, fill=bg)
            img = render_character(catalog, sid, mcw, mch, framing="full_body", slot_overrides=overrides, view_angle="front")
            canvas.alpha_composite(img, (px, py))
            draw.text((px + 4, py + 3), slbl.split(" (")[0], font=f_tiny, fill="#6A565A")

        z_sp2 = "atlantic_puffin" if ri % 2 == 0 else "t_rex"
        for zi, (zsid, zang, zlbl) in enumerate((("red_fox", "front", "3× Fox F"), (z_sp2, "three_quarter_right", f"3× {z_sp2[:6]} 3/4"))):
            px = x_zoom + zi * (zw + pad)
            py = ry + (row_h - 6 - zh) // 2
            bg = shift_hex(catalog["species"][zsid]["defaultTints"]["bg"], 0.44)
            draw.rounded_rectangle((px, py, px + zw, py + zh), radius=8, fill=bg, outline="#D4C7B8", width=1)
            zimg = _render_zoom_crop(catalog, zsid, slot, overrides, zang, zw, zh)
            canvas.alpha_composite(zimg, (px, py))
            draw.text((px + 4, py + 3), zlbl, font=f_tiny, fill="#6A565A")

    out_path.parent.mkdir(parents=True, exist_ok=True)
    canvas.convert("RGB").save(out_path)
    return out_path


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--outfit", help="Render single outfit audit sheet by part_id")
    parser.add_argument("--out", help="Output PNG path")
    parser.add_argument("--wave1", action="store_true", help="Render Wave 1 master proof sheet")
    parser.add_argument("--wave2", action="store_true", help="Render Wave 2 master proof sheet")
    parser.add_argument("--wave3", action="store_true", help="Render Wave 3 master proof sheet")
    parser.add_argument("--wave4", action="store_true", help="Render Wave 4 master proof sheet")
    parser.add_argument("--wave5a", action="store_true", help="Render Wave 5A master proof sheet")
    parser.add_argument("--wave5b", action="store_true", help="Render Wave 5B master proof sheet")
    parser.add_argument("--check", action="store_true", help="Run telemetry gate across specified wave or all")
    parser.add_argument("--wave", choices=["1", "2", "3", "4", "5a", "5b", "all"], default="all", help="Wave selection for --check")
    args = parser.parse_args()

    catalog = build_catalog_dict()
    if args.check:
        wmap = {"1": WAVE1_OUTFITS, "2": WAVE2_OUTFITS, "3": WAVE3_OUTFITS, "4": WAVE4_OUTFITS, "5a": WAVE5A_OUTFITS, "5b": WAVE5B_OUTFITS, "all": ALL_OUTFITS}
        sel = wmap[args.wave]
        res = check_wardrobe_telemetry(catalog, [o[1] for o in sel])
        for r in res["parts"]:
            print(f"{r['partId']:22s} slot={r['slot']:12s} paths={r['maxPaths']:2d}/{MAX_PATHS_CAP} cmds={r['maxCmds']:3d}/{MAX_CMDS_CAP} strokes={r['strokes']} fits={r['speciesFits']:2d}/36 worst={r['worst']}")
        if res["errors"]:
            print("ERRORS:")
            for e in res["errors"]:
                print("  -", e)
            raise SystemExit(1)
        print(f"OK: Wave {args.wave} telemetry passed.")
        return

    if args.wave1:
        out = Path(args.out) if args.out else (_OUT_BRAIN / "mirror_1by1_wardrobes_wave1_proof.png")
        p = render_wave_master_sheet(catalog, WAVE1_OUTFITS, "Mirror Wardrobe 1-by-1 — Wave 1 Master Proof (#01–#07 Flagship & Urban, v6.1 Lineless Gouache)", out)
        print(f"Rendered Wave 1 master sheet: {p}")
        return

    if args.wave2:
        out = Path(args.out) if args.out else (_OUT_BRAIN / "mirror_1by1_wardrobes_wave2_proof.png")
        p = render_wave_master_sheet(catalog, WAVE2_OUTFITS, "Mirror Wardrobe 1-by-1 — Wave 2 Master Proof (#08–#14 Rural & Footwear, v6.1 Lineless Gouache)", out)
        print(f"Rendered Wave 2 master sheet: {p}")
        return

    if args.wave3:
        out = Path(args.out) if args.out else (_OUT_BRAIN / "mirror_1by1_wardrobes_wave3_proof.png")
        p = render_wave_master_sheet(catalog, WAVE3_OUTFITS, "Mirror Wardrobe 1-by-1 — Wave 3 Master Proof (#15–#21 Suburban & Cultural, v6.1 Lineless Gouache)", out)
        print(f"Rendered Wave 3 master sheet: {p}")
        return

    if args.wave4:
        out = Path(args.out) if args.out else (_OUT_BRAIN / "mirror_1by1_wardrobes_wave4_proof.png")
        p = render_wave_master_sheet(catalog, WAVE4_OUTFITS, "Mirror Wardrobe 1-by-1 — Wave 4 Master Proof (#22–#28 Headwear, Eyewear & Props)", out)
        print(f"Rendered Wave 4 master sheet: {p}")
        return

    if args.wave5a:
        out = Path(args.out) if args.out else (_OUT_BRAIN / "mirror_1by1_wardrobes_wave5a_proof.png")
        p = render_wave_master_sheet(catalog, WAVE5A_OUTFITS, "Mirror Wardrobe 1-by-1 — Wave 5A Master Proof (#29–#33 Legacy v3 Defaults)", out)
        print(f"Rendered Wave 5A master sheet: {p}")
        return

    if args.wave5b:
        out = Path(args.out) if args.out else (_OUT_BRAIN / "mirror_1by1_wardrobes_wave5b_proof.png")
        p = render_wave_master_sheet(catalog, WAVE5B_OUTFITS, "Mirror Wardrobe 1-by-1 — Wave 5B Master Proof (#34–#38 Legacy v3 Garments & Props)", out)
        print(f"Rendered Wave 5B master sheet: {p}")
        return

    if args.outfit:
        match = next((o for o in ALL_OUTFITS if o[1] == args.outfit), None)
        if not match:
            raise SystemExit(f"Unknown outfit: {args.outfit}")
        num, pid, name, overrides = match
        out = Path(args.out) if args.out else (_SCRATCH / f"outfit_{num}_{pid}.png")
        p = render_single_outfit_sheet(catalog, num, pid, name, overrides, out)
        print(f"Rendered: {p}")
        return

    parser.print_help()


if __name__ == "__main__":
    main()
