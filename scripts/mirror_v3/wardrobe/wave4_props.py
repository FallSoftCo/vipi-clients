"""Wave 4 (#22..#28) — Cultural headwear, eyewear & handheld props in v6.1 lineless editorial gouache."""

from __future__ import annotations

from ..geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d, tilted_ellipse_d
from ..schema import CREAM_HI, PartDef, Prim, SpeciesFit, lin_grad, shift_hex
from ..species_registry import SpeciesSpec
from .helpers import ALL_SPECIES, V4_IDS


def hand_anchor(s: SpeciesSpec) -> tuple[float, float]:
    """Right-hand/paw center coordinates matching both v3 articulated arms and v4 curved arms."""
    cx = 128.0
    if s.species_id in V4_IDS:
        return cx + (s.shoulder_hw - 2.0) + 15.0, s.shoulder_y + 60.0
    return cx + (s.shoulder_hw - 4.5) + s.arm_dx_end, s.shoulder_y + 4.0 + s.arm_len


def fit_dastar_turban(s: SpeciesSpec) -> SpeciesFit:
    """#22 Dastar Turban — royal-saffron Punjabi dastar with layered diagonal larh folds & cobalt fifty."""
    cx = 128.0
    is_frog = s.species_id == "tree_frog"
    tall_ears = s.ear_style in ("fox_tall", "cat_pointed", "rabbit_tall", "fennec_giant", "corgi_wide", "shiba_tri")
    hw = 22.0 if is_frog else s.head_rx_top * (0.94 if tall_ears else 1.04)
    base_y = s.head_top_y + (5.0 if is_frog else (19.0 if s.species_id == "barn_owl" else 22.0))
    crown_h = 28.0 if is_frog else 45.0
    top_y = base_y - crown_h

    hi, mid, lo, dk = "#F6C468", "#D98E32", "#A8601A", "#733D0E"
    fifty_col = "#2B4270"

    dome_d = (
        f"{move(cx - hw, base_y - 2.0)} "
        f"{cubic(cx - hw - 4.0, base_y - crown_h * 0.56, cx - hw * 0.56, top_y + 1.0, cx, top_y)} "
        f"{cubic(cx + hw * 0.56, top_y + 1.0, cx + hw + 4.0, base_y - crown_h * 0.56, cx + hw, base_y - 2.0)} "
        f"{line(cx, base_y - 12.0)} Z"
    )
    fifty_d = f"{move(cx - hw * 0.34, base_y - 2.5)} {line(cx, base_y - 16.0)} {line(cx + hw * 0.34, base_y - 2.5)} {quad(cx, base_y - 6.0, cx - hw * 0.34, base_y - 2.5)} Z"
    # Tucked tapered diagonal larh cloth folds staying strictly INSIDE dome_d (0 overhang!)
    larh_prims: list[Prim] = []
    for t, f_col, op in ((0.20, dk, 0.38), (0.42, lo, 0.48), (0.64, dk, 0.30)):
        y_side = base_y - crown_h * t
        y_top = base_y - crown_h * (t + 0.22)
        w_s = hw * (1.0 - t * 0.32) - 2.0
        l_d = f"{move(cx - w_s, y_side)} {quad(cx - w_s * 0.42, y_top - 4.0, cx + 1.0, y_top - 1.5)} {quad(cx - w_s * 0.40, y_top + 0.5, cx - w_s, y_side + 3.2)} Z"
        r_d = f"{move(cx + w_s, y_side + 2.0)} {quad(cx + w_s * 0.42, y_top - 2.0, cx - 1.0, y_top + 1.0)} {quad(cx + w_s * 0.40, y_top + 3.0, cx + w_s, y_side + 5.2)} Z"
        larh_prims.append(Prim(d=l_d, fill=f_col, opacity=op))
        larh_prims.append(Prim(d=r_d, fill=f_col, opacity=op + 0.08))
    hi_l = f"{move(cx - hw * 0.80, base_y - crown_h * 0.38)} {quad(cx - hw * 0.38, top_y + 12.0, cx - 3.0, top_y + 13.0)} {quad(cx - hw * 0.36, top_y + 15.8, cx - hw * 0.78, base_y - crown_h * 0.32)} Z"
    hi_top = f"{move(cx - hw * 0.50, top_y + 11.0)} {quad(cx - 5.0, top_y + 2.5, cx + hw * 0.22, top_y + 8.0)} {quad(cx - 5.0, top_y + 8.8, cx - hw * 0.50, top_y + 11.0)} Z"

    return SpeciesFit(
        z_offset=4,
        paths=[
            Prim(d=f"{move(cx - hw + 3.0, base_y + 3.5)} {quad(cx, base_y - 4.5, cx + hw - 3.0, base_y + 3.5)} {quad(cx, base_y + 1.5, cx - hw + 3.0, base_y + 3.5)} Z", fill="#2E1C28", opacity=0.20),
            Prim(d=fifty_d, fill=fifty_col),
            Prim(d=dome_d, grad=lin_grad(cx - hw, top_y, cx + hw, base_y, hi, mid, lo)),
            *larh_prims,
            Prim(d=hi_l, fill=CREAM_HI, opacity=0.24),
            Prim(d=hi_top, fill=CREAM_HI, opacity=0.26),
        ],
    )


def fit_cat_eye_glasses(s: SpeciesSpec) -> SpeciesFit:
    """#23 Cat-Eye Glasses — sculpted burgundy acetate EVENODD frames, tinted lenses & gold corner rivets."""
    cx = 128.0
    ey = s.eye_y
    edx = s.eye_dx
    rw = max(12.2, min(15.2, 13.0 * s.eye_scale))
    rh = max(10.0, min(12.8, 10.6 * s.eye_scale))
    hi, mid, lo = "#A64A64", "#742942", "#4B172B"
    gold = "#F2CA74"

    def eye_frame(side: int) -> tuple[str, str, str, tuple[float, float]]:
        ex = cx + side * edx
        # Outer swooping cat-eye brow horn -> lower cheek arc
        o_x0, o_x1 = ex - side * (rw - 0.5), ex + side * (rw + 6.6)
        o_xm = ex + side * 1.5
        outer = (
            f"{move(o_x0, ey - 1.5)} "
            f"{cubic(ex - side * rw * 0.4, ey - rh - 1.6, ex + side * rw * 0.65, ey - rh - 1.8, o_x1, ey - rh * 0.90)} "
            f"{cubic(ex + side * (rw + 3.4), ey + 1.8, ex + side * rw * 0.9, ey + rh + 1.8, o_xm, ey + rh + 1.4)} "
            f"{cubic(ex - side * rw * 0.85, ey + rh + 1.4, o_x0, ey + 4.5, o_x0, ey - 1.5)} Z"
        )
        i_x0, i_x1 = ex - side * (rw - 3.2), ex + side * (rw - 1.2)
        inner = (
            f"{move(i_x0, ey - 0.5)} "
            f"{cubic(ex - side * rw * 0.35, ey - rh + 2.6, ex + side * rw * 0.65, ey - rh + 1.8, i_x1, ey - rh * 0.35)} "
            f"{cubic(ex + side * (rw - 1.8), ey + 3.0, ex + side * rw * 0.75, ey + rh - 1.8, ex, ey + rh - 1.8)} "
            f"{cubic(ex - side * rw * 0.72, ey + rh - 1.8, i_x0, ey + 4.0, i_x0, ey - 0.5)} Z"
        )
        glint = f"{move(ex - 5.5, ey + 1.5)} {line(ex - 1.5, ey - 5.8)} {line(ex + 1.4, ey - 5.8)} {line(ex - 2.6, ey + 1.5)} Z"
        rivet = (ex + side * (rw + 2.0), ey - rh * 0.62)
        return outer + " " + inner, inner, glint, rivet

    fl, il, gl, rl = eye_frame(-1)
    fr, ir, gr, rr = eye_frame(1)
    b_top = ey - (3.8 if s.species_id == "tree_frog" else 5.2)
    bx0, bx1 = cx - edx + rw - 1.5, cx + edx - rw + 1.5
    bridge_d = (
        f"{move(bx0, ey - 1.6)} {quad(cx, b_top, bx1, ey - 1.6)} "
        f"{line(bx1, ey + 1.0)} {quad(cx, b_top + 2.8, bx0, ey + 1.0)} Z"
    )
    return SpeciesFit(paths=[
        Prim(d=il, fill="#EAF2F8", opacity=0.22),
        Prim(d=ir, fill="#EAF2F8", opacity=0.22),
        Prim(d=gl, fill="#FFFFFF", opacity=0.45),
        Prim(d=gr, fill="#FFFFFF", opacity=0.45),
        Prim(d=bridge_d, grad=lin_grad(bx0, b_top, bx1, ey + 2, hi, lo)),
        Prim(d=fl, fill_rule="evenodd", grad=lin_grad(cx - edx - rw, ey - rh, cx - edx + rw, ey + rh, hi, mid, lo)),
        Prim(d=fr, fill_rule="evenodd", grad=lin_grad(cx + edx - rw, ey - rh, cx + edx + rw, ey + rh, hi, mid, lo)),
        Prim(d=f"{ellipse_d(rl[0], rl[1], 1.5, 1.5)} {ellipse_d(rr[0], rr[1], 1.5, 1.5)}", fill=gold),
    ])


def build_wave4_props() -> list[PartDef]:
    specs = [
        ("dastar_turban", "Dastar Turban", "headwear", "headwear", (128, 72), 150, "universal", fit_dastar_turban),
        ("cat_eye_glasses", "Cat-Eye Glasses", "glasses", "glasses", (128, 114), 130, "urban", fit_cat_eye_glasses),
    ]
    out: list[PartDef] = []
    for pid, name, slot, bone, anchor, bz, biome, fn in specs:
        fits = {s.species_id: fn(s) for s in ALL_SPECIES}
        out.append(PartDef(pid, name, slot, bone, anchor, fits["red_fox"].paths or [], base_z=bz, biome=biome, species_fits=fits))
    return out
