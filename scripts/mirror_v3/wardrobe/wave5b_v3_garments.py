"""Wave 5B (#34..#38) — Legacy v3 garments & props upgraded to v6.1 lineless gouache & 36/36 species fits."""

from __future__ import annotations

from ..geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d, tapered_limb_d
from ..schema import CREAM_HI, PartDef, Prim, SpeciesFit, lin_grad, shift_hex
from ..species_registry import SpeciesSpec
from .helpers import ALL_SPECIES, V4_IDS, sleeve_pair, torso_body_d, v4_grounded_foot_prims
from .wave4_props import hand_anchor


def fit_jeans_cuffed(s: SpeciesSpec) -> SpeciesFit:
    """#34 Cuffed Editorial Jeans — indigo selvedge denim, copper rivets, belt & cuffs (0 strokes, 36 fits!)."""
    if s.species_id in ("emperor_penguin", "tree_frog"):
        return SpeciesFit(hidden=True)
    cx = 128.0
    is_v4 = s.species_id in V4_IDS
    hip_w = s.hip_hw - 1.0
    wy = s.waist_y - 3.0
    crotch_y = s.crotch_y + 4.0
    hem_y = 296.0 if s.species_id == "octopus" else (306.0 if is_v4 else s.ankle_y + 4.0)

    den_hi, den_mid, den_lo = "#6885A8", "#4B6686", "#334863"
    den_dk = "#26374D"
    wash_hi = "#92AECB"
    belt_col, brass, copper = "#6B4030", "#E4BC6E", "#CE8452"
    selvedge, cuff_in = "#D6DDE4", "#B8C5D1"

    prims: list[Prim] = v4_grounded_foot_prims(s) if is_v4 else []
    # Pelvis block + saddle-tan leather belt + belt loops + brass buckle + center fly + scoop pockets + rivets
    pock_d = (
        f"{move(cx - hip_w + 1.5, wy + 15.0)} {quad(cx - hip_w + 11.5, wy + 15.5, cx - hip_w + 12.5, wy + 7.5)} {line(cx - hip_w + 14.5, wy + 7.5)} {quad(cx - hip_w + 13.0, wy + 17.5, cx - hip_w + 1.5, wy + 17.0)} Z "
        f"{move(cx + hip_w - 1.5, wy + 15.0)} {quad(cx + hip_w - 11.5, wy + 15.5, cx + hip_w - 12.5, wy + 7.5)} {line(cx + hip_w - 14.5, wy + 7.5)} {quad(cx + hip_w - 13.0, wy + 17.5, cx + hip_w - 1.5, wy + 17.0)} Z"
    )
    rivets_d = (
        f"{ellipse_d(cx - hip_w + 13.0, wy + 10.2, 1.35, 1.35)} "
        f"{ellipse_d(cx + hip_w - 13.0, wy + 10.2, 1.35, 1.35)} "
        f"{ellipse_d(cx - hip_w + 3.2, wy + 15.8, 1.25, 1.25)} "
        f"{ellipse_d(cx + hip_w - 3.2, wy + 15.8, 1.25, 1.25)}"
    )
    prims.extend([
        Prim(d=rounded_rect_d(cx - hip_w, wy, hip_w * 2.0, max(22.0, crotch_y - wy + 6.0), 7.8), grad=lin_grad(cx - hip_w, wy, cx + hip_w, crotch_y + 6.0, den_hi, den_mid, den_lo), bone_id="hips"),
        Prim(d=rounded_rect_d(cx - hip_w - 0.5, wy, (hip_w + 0.5) * 2.0, 6.8, 2.5), fill=belt_col, bone_id="hips"),
        Prim(d=" ".join(rounded_rect_d(cx + ox - 1.4, wy - 0.5, 2.8, 8.0, 0.9) for ox in (-hip_w * 0.56, hip_w * 0.56)), fill="#4A2A1F", bone_id="hips"),
        Prim(d=rounded_rect_d(cx - 5.0, wy + 0.4, 10.0, 6.0, 1.5), fill=brass, bone_id="hips"),
        Prim(d=rounded_rect_d(cx - 2.8, wy + 1.8, 5.6, 3.2, 0.8), fill=belt_col, bone_id="hips"),
        Prim(d=rounded_rect_d(cx - 1.0, wy + 7.4, 2.0, max(9.0, crotch_y - wy - 4.0), 0.9), fill=den_dk, opacity=0.62, bone_id="hips"),
        Prim(d=pock_d, fill=brass, opacity=0.68, bone_id="hips"),
        Prim(d=rivets_d, fill=copper, bone_id="hips"),
    ])

    top_y = s.leg_top_y - 3.0
    wt = max(11.6, min(14.8, s.leg_dx - 1.2)) if is_v4 else s.leg_w_top + 2.0
    wb = max(9.6, min(12.8, s.leg_w_end + 2.2))
    for side, bid in ((-1, "leg_l"), (1, "leg_r")):
        lx = cx + side * (s.leg_dx + (0.6 if is_v4 else 0.0))
        ex = lx + side * 1.4
        leg_d = tapered_limb_d(lx, top_y, ex, hem_y - 5.0, wt, wb, bend_x=side * 1.2, cap_end=False)
        wash_d = (
            f"{move(lx - 4.0, top_y + 10.0)} {line(lx + 3.0, top_y + 10.0)} "
            f"{quad(ex + 2.0, (top_y + hem_y) * 0.52, ex + 1.2, hem_y - 12.0)} "
            f"{line(ex - 4.0, hem_y - 12.0)} {quad(lx - 4.0, (top_y + hem_y) * 0.52, lx - 4.0, top_y + 10.0)} Z"
        )
        # Subtle inner-seam shadow + turned-up selvedge cuff with fine red-line selvedge edge
        in_x = lx - side * (wt - 1.8)
        inseam_d = f"{move(in_x - side * 1.6, top_y + 4.0)} {line(in_x + side * 1.6, top_y + 4.0)} {line(ex - side * (wb - 2.4) + side * 1.4, hem_y - 7.5)} {line(ex - side * (wb - 2.4) - side * 1.6, hem_y - 7.5)} Z"
        cw = wb + 2.4
        g_hi = shift_hex(den_hi, -0.05) if side < 0 else den_hi
        prims.extend([
            Prim(d=leg_d, grad=lin_grad(lx - wt, top_y, lx + wt, hem_y, g_hi, den_mid, den_lo), bone_id=bid),
            Prim(d=wash_d, fill=wash_hi, opacity=0.18, bone_id=bid),
            Prim(d=inseam_d, fill=den_dk, opacity=0.40, bone_id=bid),
            Prim(d=rounded_rect_d(ex - cw + 0.2, hem_y - 9.2, (cw - 0.2) * 2.0, 2.4, 1.0), fill=den_dk, opacity=0.52, bone_id=bid),
            Prim(d=rounded_rect_d(ex - cw, hem_y - 7.4, cw * 2.0, 7.6, 2.6), grad=lin_grad(ex - cw, hem_y - 7.4, ex + cw, hem_y, selvedge, cuff_in), bone_id=bid),
            Prim(d=rounded_rect_d(ex + side * (cw - 2.0) - 0.55, hem_y - 6.6, 1.1, 6.0, 0.5), fill="#B84B47", opacity=0.82, bone_id=bid),
        ])
    return SpeciesFit(paths=prims)


def build_wave5b_overrides() -> dict[str, PartDef]:
    """Return upgraded v6.1 lineless gouache PartDefs keyed by part_id."""
    specs = [
        ("jeans_cuffed", "Cuffed Jeans", "bottoms", "hips", (128, 240), fit_jeans_cuffed, []),
    ]
    out: dict[str, PartDef] = {}
    for pid, name, slot, bone, anchor, fn, masks in specs:
        fits = {s.species_id: fn(s) for s in ALL_SPECIES}
        out[pid] = PartDef(
            part_id=pid,
            name=name,
            slot=slot,
            bone_id=bone,
            anchor=anchor,
            paths=fits["red_fox"].paths or [],
            clip_mask_ids=masks,
            species_fits=fits,
        )
    return out
