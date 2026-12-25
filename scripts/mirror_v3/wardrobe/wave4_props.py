"""Wave 4 (#22..#28) — Cultural headwear, eyewear & handheld props in v6.1 lineless editorial gouache."""

from __future__ import annotations

import math

from ..geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d, tilted_ellipse_d
from ..schema import CREAM_HI, PartDef, Prim, SpeciesFit, lin_grad, shift_hex
from ..species_registry import SpeciesSpec
from .glasses_angles import expand_glasses_angle_fits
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


def fit_acoustic_guitar(s: SpeciesSpec) -> SpeciesFit:
    """#24 Acoustic Guitar — honey-spruce dreadnought slung across torso with strap & tuning pegs (0 strokes!)."""
    cx = 128.0
    gcx = cx + 8.0
    gcy = max(s.waist_y - 3.0, s.shoulder_y + 42.0)
    ang = math.radians(-28.0)
    ca, sa = math.cos(ang), math.sin(ang)
    sc = 1.12

    def p(lx: float, ly: float) -> tuple[float, float]:
        # Local +x points along guitar neck (up-right at -28 deg)
        sx_l, sy_l = lx * sc, ly * sc
        return gcx + sx_l * ca - sy_l * sa, gcy + sx_l * sa + sy_l * ca

    def rrect(x0: float, y0: float, x1: float, y1: float) -> str:
        return f"{move(*p(x0, y0))} {line(*p(x1, y0))} {line(*p(x1, y1))} {line(*p(x0, y1))} Z"

    # Authentic figure-8 dreadnought outline (lower bout at -x, upper bout at +x)
    def body_path(dx_d: float = 0.0, dy_d: float = 0.0) -> str:
        def q(lx: float, ly: float) -> tuple[float, float]:
            px, py = p(lx, ly)
            return px + dx_d, py + dy_d
        return (
            f"{move(*q(-28, 0))} "
            f"{cubic(*q(-28, -20), *q(-10, -21), *q(-2, -14))} "
            f"{cubic(*q(4, -10), *q(14, -16), *q(22, -12))} "
            f"{cubic(*q(26, -8), *q(26, 8), *q(22, 12))} "
            f"{cubic(*q(14, 16), *q(4, 10), *q(-2, 14))} "
            f"{cubic(*q(-10, 21), *q(-28, 20), *q(-28, 0))} Z"
        )

    hi, mid, lo, rim = "#F5C478", "#D48A3E", "#9E5522", "#522C16"
    dark, cream, leather = "#3B2219", "#F8F0E2", "#6E3B25"
    # Woven guitar strap gently curved over left shoulder collarbone with leather end-tab
    sx0 = cx - max(12.5, min(s.neck_hw + 0.5, s.shoulder_hw * 0.46))
    sy0 = s.neck_y + 1.5
    p_end = p(-21.0, -7.0)
    mx, my = (sx0 + p_end[0]) * 0.5 - 3.5, (sy0 + p_end[1]) * 0.5
    strap_d = (
        f"{move(sx0 - 2.6, sy0 - 1.4)} {quad(mx - 2.8, my, p_end[0] - 2.8, p_end[1] - 1.4)} "
        f"{line(p_end[0] + 2.8, p_end[1] + 1.6)} {quad(mx + 2.8, my, sx0 + 2.6, sy0 + 1.4)} Z"
    )
    tab_d = rrect(-25.0, -9.5, -18.0, -3.5)
    # Soft gouache upper-left spruce highlight crescent on lower bout
    spruce_hi = (
        f"{move(*p(-22.5, -6.5))} {cubic(*p(-21.0, -16.0), *p(-9.0, -16.5), *p(-4.0, -11.5))} "
        f"{cubic(*p(-10.0, -13.0), *p(-18.0, -12.0), *p(-20.5, -5.5))} Z"
    )
    sh_c = p(6.0, 0.0)
    fret_marks = " ".join(rrect(fx, -2.9, fx + 0.8, 2.9) for fx in (28.0, 35.0, 42.0, 49.0, 53.6))
    strings_d = " ".join(rrect(-11.5, sy_s - 0.25, 55.2, sy_s + 0.25) for sy_s in (-1.9, -0.6, 0.6, 1.9))
    pegs = " ".join(
        ellipse_d(*p(px_l, py_l), 1.65, 1.65)
        for px_l in (57.2, 61.8, 66.4)
        for py_l in (-5.6, 5.6)
    )
    # Teardrop tortoiseshell pickguard nestled beneath soundhole
    pg_d = f"{move(*p(8, 5))} {cubic(*p(4, 12.5), *p(-6, 13.5), *p(-10, 6))} {cubic(*p(-4, 5), *p(2, 4), *p(8, 5))} Z"
    return SpeciesFit(paths=[
        Prim(d=strap_d, fill="#556F65", bone_id="torso"),
        Prim(d=tab_d, fill=leather, bone_id="torso"),
        Prim(d=body_path(2.6, 4.8), fill="#2A1922", opacity=0.20, bone_id="torso"),
        Prim(d=body_path(2.4, 3.6), fill=rim, bone_id="torso"),
        Prim(d=body_path(0.0, 0.0), grad=lin_grad(*p(-22, -18), *p(22, 18), hi, mid, lo), bone_id="torso"),
        Prim(d=spruce_hi, fill=CREAM_HI, opacity=0.34, bone_id="torso"),
        Prim(d=pg_d, fill="#5A261D", opacity=0.92, bone_id="torso"),
        Prim(d=ellipse_d(sh_c[0], sh_c[1], 8.2, 8.2), fill=cream, bone_id="torso"),
        Prim(d=ellipse_d(sh_c[0], sh_c[1], 6.4, 6.4), fill="#C97E38", bone_id="torso"),
        Prim(d=ellipse_d(sh_c[0], sh_c[1], 5.6, 5.6), fill=dark, bone_id="torso"),
        # Bridge, ivory saddle & endpin
        Prim(d=rrect(-14.5, -8.2, -9.8, 8.2), fill=dark, bone_id="torso"),
        Prim(d=rrect(-13.0, -6.0, -11.6, 6.0), fill=cream, bone_id="torso"),
        Prim(d=ellipse_d(*p(-28.4, 0.0), 1.5, 1.5), fill=cream, bone_id="torso"),
        # Mahogany neck, fretboard, nut, fret bars, strings & headstock with nickel tuning pegs
        Prim(d=rrect(16.0, -3.5, 55.0, 3.5), fill=dark, bone_id="torso"),
        Prim(d=fret_marks, fill=cream, opacity=0.45, bone_id="torso"),
        Prim(d=strings_d, fill=cream, opacity=0.66, bone_id="torso"),
        Prim(d=rrect(54.2, -4.8, 69.0, 4.8), grad=lin_grad(*p(54, -4), *p(69, 4), "#6E4029", dark), bone_id="torso"),
        Prim(d=pegs, fill="#E5DFD5", bone_id="torso"),
    ])


def fit_film_camera(s: SpeciesSpec) -> SpeciesFit:
    """#25 Film Camera — vintage 35mm rangefinder with brushed silver top-plate & woven strap (0 strokes!)."""
    cx = 128.0
    fcx = cx
    fcy = max(s.shoulder_y + 28.0, min(s.waist_y - 10.0, s.shoulder_y + 38.0))
    bw, bh = 38.0, 24.0
    x0, y0 = fcx - bw * 0.5, fcy - bh * 0.5
    # Woven neck strap looping cleanly from collar seams to camera side lugs (0 strokes!)
    nh = max(13.5, min(s.neck_hw + 0.5, s.shoulder_hw * 0.46))
    ny = s.neck_y + 1.0
    lug_l = (x0 + 1.2, y0 + 6.5)
    lug_r = (x0 + bw - 1.2, y0 + 6.5)

    def strap_ribbon(top_x: float, lug: tuple[float, float], bend: float) -> str:
        mx, my = (top_x + lug[0]) * 0.5 + bend, (ny + lug[1]) * 0.5
        return (
            f"{move(top_x - 2.0, ny)} {quad(mx - 2.0, my, lug[0] - 1.8, lug[1])} "
            f"{line(lug[0] + 1.8, lug[1])} {quad(mx + 2.0, my, top_x + 2.0, ny)} Z"
        )

    silver_hi, silver_mid, silver_lo = "#F4EFE6", "#CDC6B9", "#9A9387"
    body_hi, body_lo = "#4B4756", "#25232E"
    lx, ly = fcx + 1.5, fcy + 2.4
    knurl_d = " ".join(
        ellipse_d(lx + 8.5 * math.cos(a), ly + 8.5 * math.sin(a), 0.7, 0.7)
        for a in (0.4, 1.2, 2.0, 2.8, 3.6, 4.4, 5.2, 6.0)
    )
    return SpeciesFit(paths=[
        Prim(d=strap_ribbon(cx - nh, lug_l, -2.2), fill="#B55942", bone_id="torso"),
        Prim(d=strap_ribbon(cx + nh, lug_r, 2.2), fill="#B55942", bone_id="torso"),
        Prim(d=rounded_rect_d(x0 + 1.8, y0 + 4.0, bw, bh, 4.0), fill="#261A22", opacity=0.22, bone_id="torso"),
        # Brushed silver top-plate + base-plate + charcoal pebble leatherette mid-body
        Prim(d=rounded_rect_d(x0, y0, bw, bh, 3.8), grad=lin_grad(x0, y0, x0 + bw, y0 + bh, silver_hi, silver_mid, silver_lo), bone_id="torso"),
        Prim(d=rounded_rect_d(x0 + 0.4, y0 + 6.8, bw - 0.8, 13.8, 1.4), grad=lin_grad(x0, y0 + 7, x0 + bw, y0 + 21, body_hi, body_lo), bone_id="torso"),
        Prim(d=rounded_rect_d(x0 + 1.4, y0 + 7.6, bw - 2.8, 1.5, 0.7), fill="#746E82", opacity=0.34, bone_id="torso"),
        # Top controls: rewind knob, hot-shoe, advance dial & signature crimson shutter button
        Prim(d=rounded_rect_d(x0 + 4.0, y0 - 2.7, 6.2, 2.9, 1.0), grad=lin_grad(x0 + 4, y0 - 3, x0 + 10, y0, silver_hi, silver_lo), bone_id="torso"),
        Prim(d=rounded_rect_d(fcx - 3.6, y0 - 2.2, 7.6, 2.4, 0.8), fill="#767069", bone_id="torso"),
        Prim(d=rounded_rect_d(x0 + bw - 10.6, y0 - 2.2, 5.6, 2.4, 0.8), grad=lin_grad(x0 + bw - 10, y0 - 2, x0 + bw - 5, y0, silver_hi, silver_lo), bone_id="torso"),
        Prim(d=rounded_rect_d(x0 + bw - 7.8, y0 - 4.2, 3.8, 2.2, 1.0), fill="#DE4E3F", bone_id="torso"),
        # Viewfinder, rangefinder brightline patch & crisp brass self-timer button
        Prim(d=rounded_rect_d(x0 + 3.6, y0 + 1.6, 8.0, 4.1, 1.0), fill="#262C3A", bone_id="torso"),
        Prim(d=rounded_rect_d(x0 + 4.4, y0 + 2.1, 3.4, 1.5, 0.5), fill="#A7DCE8", opacity=0.78, bone_id="torso"),
        Prim(d=rounded_rect_d(x0 + 14.5, y0 + 2.0, 4.4, 3.2, 0.7), fill="#2F3442", bone_id="torso"),
        Prim(d=rounded_rect_d(x0 + bw - 8.6, y0 + 1.8, 5.0, 3.6, 0.8), fill="#333846", bone_id="torso"),
        Prim(d=rounded_rect_d(x0 + bw - 7.8, y0 + 2.3, 2.4, 1.4, 0.4), fill="#F2EAD8", opacity=0.70, bone_id="torso"),
        Prim(d=ellipse_d(x0 + 5.6, y0 + 11.4, 1.6, 1.6), fill="#E8C67C", bone_id="torso"),
        # Metal strap lugs
        Prim(d=f"{ellipse_d(lug_l[0], lug_l[1], 1.7, 1.7)} {ellipse_d(lug_r[0], lug_r[1], 1.7, 1.7)}", fill=silver_hi, bone_id="torso"),
        # Concentric 35mm lens assembly with knurled bezel & cyan optical glint
        Prim(d=ellipse_d(lx + 1.0, ly + 1.5, 9.8, 9.8), fill="#1E1A24", opacity=0.35, bone_id="torso"),
        Prim(d=ellipse_d(lx, ly, 9.5, 9.5), grad=lin_grad(lx - 9, ly - 9, lx + 9, ly + 9, silver_hi, silver_mid, "#6E6A65"), bone_id="torso"),
        Prim(d=knurl_d, fill="#55504D", opacity=0.55, bone_id="torso"),
        Prim(d=ellipse_d(lx, ly, 7.6, 7.6), fill="#282630", bone_id="torso"),
        Prim(d=ellipse_d(lx, ly, 5.5, 5.5), grad=lin_grad(lx - 5, ly - 5, lx + 5, ly + 5, "#233B4D", "#12151E"), bone_id="torso"),
        Prim(d=ellipse_d(lx - 1.8, ly - 1.9, 2.1, 1.3), fill="#7AD8EB", opacity=0.82, bone_id="torso"),
        Prim(d=ellipse_d(lx + 2.0, ly + 2.1, 1.0, 1.0), fill="#FFFFFF", opacity=0.48, bone_id="torso"),
    ])


def fit_boba_tea(s: SpeciesSpec) -> SpeciesFit:
    """#26 Boba Milk Tea — clear domed cup with brown-sugar tiger stripes, pearls & wide straw (0 strokes!)."""
    hx, hy = hand_anchor(s)
    # Seat cup flush against right paw/wingtip/tentacle across both v3 and v4 rigs
    is_v4 = s.species_id in V4_IDS
    bcx = hx - (4.5 if is_v4 else -0.5)
    bcy = hy - (8.0 if is_v4 else 4.0)
    tw, bw, ch = 12.2, 8.8, 30.0
    top_y, bot_y = bcy - ch * 0.5, bcy + ch * 0.5
    cup_d = (
        f"{move(bcx - tw, top_y)} {line(bcx + tw, top_y)} "
        f"{line(bcx + bw, bot_y - 2.2)} {quad(bcx + bw, bot_y, bcx + bw - 2.5, bot_y)} "
        f"{line(bcx - bw + 2.5, bot_y)} {quad(bcx - bw, bot_y, bcx - bw, bot_y - 2.2)} Z"
    )
    # Tilted wide boba straw (0 strokes!) with lower segment faintly visible inside cup
    straw_top = (
        f"{move(bcx + 4.8, top_y - 21.5)} {line(bcx + 9.2, top_y - 20.5)} "
        f"{line(bcx + 4.8, top_y - 4.0)} {line(bcx + 0.4, top_y - 5.0)} Z"
    )
    straw_in = (
        f"{move(bcx + 0.4, top_y - 5.0)} {line(bcx + 4.8, top_y - 4.0)} "
        f"{line(bcx - 1.0, bot_y - 3.0)} {line(bcx - 5.0, bot_y - 4.0)} Z"
    )
    # Creamy milk-foam top band + caramel brown-sugar tiger stripes sweeping inside glass wall
    foam_d = f"{move(bcx - tw + 0.6, top_y + 1.0)} {line(bcx + tw - 0.6, top_y + 1.0)} {line(bcx + tw - 1.2, top_y + 7.2)} {quad(bcx, top_y + 9.2, bcx - tw + 1.2, top_y + 7.2)} Z"
    stripe_l = (
        f"{move(bcx - tw + 1.0, top_y + 5.0)} {cubic(bcx - 5.0, top_y + 9.5, bcx - 7.5, bot_y - 12.0, bcx - 2.0, bot_y - 7.0)} "
        f"{line(bcx - bw + 0.5, bot_y - 3.0)} {line(bcx - tw + 0.4, top_y + 11.0)} Z"
    )
    stripe_r = (
        f"{move(bcx + tw - 1.2, top_y + 8.0)} {cubic(bcx + 4.5, top_y + 11.0, bcx + 6.5, bot_y - 10.0, bcx + 1.5, bot_y - 4.5)} "
        f"{line(bcx + bw - 0.5, bot_y - 2.5)} {line(bcx + tw - 0.4, top_y + 15.0)} Z"
    )
    # Glossy chewy espresso tapioca pearls nestled along cup base
    pearl_pts = [
        (-5.6, -3.2), (-1.9, -2.5), (1.9, -2.8), (5.5, -3.4),
        (-3.6, -6.5), (0.4, -6.2), (4.0, -6.8),
    ]
    pearls_d = " ".join(ellipse_d(bcx + dx, bot_y + dy, 2.25, 2.25) for dx, dy in pearl_pts)
    glints_d = " ".join(ellipse_d(bcx + dx - 0.7, bot_y + dy - 0.7, 0.72, 0.62) for dx, dy in pearl_pts)
    # Domed clear lid & specular sheen
    dome_d = f"{move(bcx - tw - 1.0, top_y)} {cubic(bcx - tw - 1.0, top_y - 13.5, bcx + tw + 1.0, top_y - 13.5, bcx + tw + 1.0, top_y)} Z"
    lid_hi = f"{move(bcx - tw + 2.5, top_y - 2.0)} {cubic(bcx - 8.5, top_y - 9.5, bcx - 2.0, top_y - 10.0, bcx - 0.8, top_y - 8.0)} {quad(bcx - 6.0, top_y - 6.8, bcx - tw + 4.8, top_y - 2.0)} Z"
    cup_hi = f"{move(bcx - tw + 2.4, top_y + 3.0)} {line(bcx - tw + 4.4, top_y + 3.0)} {line(bcx - bw + 3.4, bot_y - 9.0)} {line(bcx - bw + 1.6, bot_y - 9.0)} Z"
    # Floating ice cubes
    ice_d = f"{rounded_rect_d(bcx - 7.8, top_y + 2.2, 6.2, 5.4, 1.3)} {rounded_rect_d(bcx + 1.2, top_y + 3.6, 5.8, 5.0, 1.2)}"
    return SpeciesFit(paths=[
        Prim(d=straw_top, grad=lin_grad(bcx + 2, top_y - 22, bcx + 9, top_y - 5, "#D97C63", "#A4493A")),
        Prim(d=cup_d, grad=lin_grad(bcx - tw, top_y, bcx + tw, bot_y, "#FAF0DC", "#E4C193", "#B9854E")),
        Prim(d=foam_d, fill="#FFF8EA", opacity=0.66),
        Prim(d=straw_in, fill="#B85C48", opacity=0.38),
        Prim(d=stripe_l, fill="#703C1E", opacity=0.58),
        Prim(d=stripe_r, fill="#633219", opacity=0.52),
        Prim(d=ice_d, fill="#FFFBF2", opacity=0.56),
        Prim(d=pearls_d, fill="#2F1B24"),
        Prim(d=glints_d, fill="#FFFFFF", opacity=0.58),
        Prim(d=rounded_rect_d(bcx - bw + 0.8, bot_y - 1.6, (bw - 0.8) * 2.0, 1.8, 0.9), fill="#6B4A35", opacity=0.45),
        Prim(d=cup_hi, fill="#FFFFFF", opacity=0.48),
        Prim(d=dome_d, grad=lin_grad(bcx - tw, top_y - 12, bcx + tw, top_y, "#FFFFFF", "#DCEBF2"), opacity=0.62),
        Prim(d=lid_hi, fill="#FFFFFF", opacity=0.72),
        Prim(d=rounded_rect_d(bcx - tw - 1.6, top_y - 1.6, (tw + 1.6) * 2.0, 3.4, 1.6), grad=lin_grad(bcx - tw, top_y - 2, bcx + tw, top_y + 2, "#FFFFFF", "#CBD8E0")),
        Prim(d=ellipse_d(bcx + 2.6, top_y - 5.2, 2.7, 1.1), fill="#5D372E", opacity=0.45),
    ])


def fit_umbrella(s: SpeciesSpec) -> SpeciesFit:
    """#27 Walking Umbrella — scalloped forest-green dome canopy & curved varnished J-handle (0 strokes!)."""
    hx, hy = hand_anchor(s)
    is_v4 = s.species_id in V4_IDS
    # Anchor curved J-handle cleanly at paw/wingtip height with breathing room past beaks & ears
    ux = hx - (0.5 if is_v4 else -3.5)
    uy = hy - (2.0 if is_v4 else 1.0)
    # Generous overhead dome canopy keeping brass ferrule comfortably inside canvas
    rim_y = max(56.0, min(s.head_top_y - 10.0, 92.0))
    if s.ear_style in ("fox_tall", "rabbit_tall", "fennec_giant"):
        rim_y = max(58.0, s.head_top_y - 13.0)
    apex_y = max(25.0, rim_y - 31.0)
    dcx = ux - 18.0  # shelters cleanly above the crown while shaft stays outboard
    hw = 46.0
    # Slight graceful lean on wooden shaft from paw straight up to apex ferrule
    sw = 2.0
    t_rim = (uy + 4.0 - rim_y) / max(1.0, (uy + 4.0) - (apex_y + 4.0))
    rx_shaft = ux + (dcx - ux) * t_rim
    shaft_d = (
        f"{move(ux - sw, uy + 4.0)} {line(dcx - sw, apex_y + 4.0)} "
        f"{line(dcx + sw, apex_y + 4.0)} {line(ux + sw, uy + 4.0)} Z"
    )
    # Curved varnished walnut J-handle (filled thick crescent ribbon — 0 strokes!)
    j_outer = (
        f"{move(ux - 2.3, uy + 3.0)} {line(ux - 2.3, uy + 14.0)} "
        f"{cubic(ux - 2.3, uy + 24.5, ux + 13.5, uy + 24.5, ux + 13.5, uy + 13.0)} "
        f"{line(ux + 9.2, uy + 13.0)} "
        f"{cubic(ux + 9.2, uy + 19.8, ux + 2.1, uy + 19.8, ux + 2.1, uy + 14.0)} "
        f"{line(ux + 2.1, uy + 3.0)} Z"
    )
    # Scalloped 4-gore dome canopy with sunlit top-left plane & deep underside interior shadow
    sc_h = 5.8
    xs = [dcx - hw, dcx - hw * 0.5, dcx, dcx + hw * 0.5, dcx + hw]
    canopy_d = (
        f"{move(xs[0], rim_y)} "
        f"{cubic(xs[0] + 3.0, apex_y + 2.0, dcx - 16.0, apex_y, dcx, apex_y)} "
        f"{cubic(dcx + 16.0, apex_y, xs[4] - 3.0, apex_y + 2.0, xs[4], rim_y)} "
        f"{quad((xs[3] + xs[4]) * 0.5, rim_y - sc_h, xs[3], rim_y)} "
        f"{quad((xs[2] + xs[3]) * 0.5, rim_y - sc_h, xs[2], rim_y)} "
        f"{quad((xs[1] + xs[2]) * 0.5, rim_y - sc_h, xs[1], rim_y)} "
        f"{quad((xs[0] + xs[1]) * 0.5, rim_y - sc_h, xs[0], rim_y)} Z"
    )
    under_d = f"{move(xs[0] + 1.5, rim_y - 0.8)} {quad(dcx, rim_y - 12.5, xs[4] - 1.5, rim_y - 0.8)} {quad(dcx, rim_y - 4.0, xs[0] + 1.5, rim_y - 0.8)} Z"
    # Interior stretcher ribs converging concentrically onto brass runner collar
    ry_col = rim_y - 1.5
    ribs_d = " ".join(
        f"{move(rx_shaft - 0.6, ry_col)} {line(rx_shaft + 0.6, ry_col)} {line(tx + 0.5, rim_y - 2.0)} {line(tx - 0.5, rim_y - 2.0)} Z"
        for tx in (xs[1], xs[3])
    )
    gore_l = (
        f"{move(dcx, apex_y)} {cubic(dcx - 11.0, apex_y + 2.0, xs[1] + 2.0, rim_y - 13.0, xs[1], rim_y)} "
        f"{quad((xs[1] + xs[2]) * 0.5, rim_y - sc_h, xs[2], rim_y)} "
        f"{cubic(dcx - 1.0, rim_y - 13.0, dcx - 2.0, apex_y + 7.0, dcx, apex_y)} Z"
    )
    gore_r = (
        f"{move(dcx, apex_y)} {cubic(dcx + 2.0, apex_y + 7.0, dcx + 1.0, rim_y - 13.0, xs[2], rim_y)} "
        f"{quad((xs[2] + xs[3]) * 0.5, rim_y - sc_h, xs[3], rim_y)} "
        f"{cubic(xs[3] - 2.0, rim_y - 13.0, dcx + 11.0, apex_y + 2.0, dcx, apex_y)} Z"
    )
    hi_arc = f"{move(xs[0] + 7.0, rim_y - 10.0)} {cubic(xs[0] + 14.0, apex_y + 7.0, dcx - 12.0, apex_y + 3.5, dcx - 5.0, apex_y + 2.5)} {cubic(dcx - 13.0, apex_y + 6.5, xs[0] + 18.0, apex_y + 10.0, xs[0] + 10.5, rim_y - 10.0)} Z"
    ferrule_d = f"{move(dcx - 2.4, apex_y + 1.5)} {line(dcx - 0.9, apex_y - 8.5)} {line(dcx + 0.9, apex_y - 8.5)} {line(dcx + 2.4, apex_y + 1.5)} Z"
    tips_d = " ".join(ellipse_d(tx, rim_y, 1.4, 1.4) for tx in xs)
    return SpeciesFit(paths=[
        Prim(d=under_d, fill="#162F26"),
        Prim(d=ribs_d, fill="#9A8352", opacity=0.55),
        Prim(d=shaft_d, grad=lin_grad(ux - 2, uy, ux + 2, rim_y, "#8B573A", "#4F2D1D")),
        Prim(d=j_outer, grad=lin_grad(ux - 3, uy + 4, ux + 14, uy + 23, "#9E6340", "#562F1E")),
        Prim(d=rounded_rect_d(ux - 2.9, uy + 2.0, 5.8, 2.8, 1.0), fill="#E6C26E"),
        Prim(d=rounded_rect_d(rx_shaft - 3.0, ry_col - 1.2, 6.0, 2.8, 1.0), fill="#E6C26E"),
        Prim(d=canopy_d, grad=lin_grad(dcx - hw, apex_y, dcx + hw, rim_y, "#4C8C73", "#2E604E", "#1D4034")),
        Prim(d=gore_l, fill="#589B80", opacity=0.45),
        Prim(d=gore_r, fill="#1A3A2E", opacity=0.42),
        Prim(d=hi_arc, fill="#E8F5EC", opacity=0.30),
        Prim(d=ferrule_d, grad=lin_grad(dcx - 2, apex_y - 9, dcx + 2, apex_y, "#F6DA86", "#B08230")),
        Prim(d=tips_d, fill="#E6C26E"),
    ])


def fit_canvas_tote(s: SpeciesSpec) -> SpeciesFit:
    """#28 Canvas Tote — heavyweight unbleached bookshop tote with book & baguette (0 strokes!)."""
    hx, hy = hand_anchor(s)
    is_v4 = s.species_id in V4_IDS
    # Loop webbing handle snugly over paw/wingtip/tentacle with bag resting beside hip
    tcx = hx - (6.0 if is_v4 else -2.5)
    top_y = hy + (10.0 if is_v4 else 12.0)
    tw, bw, bh = 16.5, 19.0, 34.0
    bot_y = top_y + bh

    def strap_arch(dx: float, arch_h: float, thick: float) -> str:
        x0, x1 = tcx - 8.5 + dx, tcx + 8.5 + dx
        return (
            f"{move(x0, top_y + 3.0)} {cubic(x0, top_y - arch_h, x1, top_y - arch_h, x1, top_y + 3.0)} "
            f"{line(x1 - thick, top_y + 3.0)} {cubic(x1 - thick, top_y - arch_h + thick + 1.5, x0 + thick, top_y - arch_h + thick + 1.5, x0 + thick, top_y + 3.0)} Z"
        )

    # Slight trapezoid flare of heavyweight cotton duck canvas with dark inner mouth lining
    bag_d = (
        f"{move(tcx - tw, top_y)} {line(tcx + tw, top_y)} "
        f"{line(tcx + bw, bot_y - 3.0)} {quad(tcx + bw, bot_y, tcx + bw - 3.5, bot_y)} "
        f"{line(tcx - bw + 3.5, bot_y)} {quad(tcx - bw, bot_y, tcx - bw, bot_y - 3.0)} Z"
    )
    gusset_r = (
        f"{move(tcx + tw - 4.0, top_y)} {line(tcx + tw, top_y)} "
        f"{line(tcx + bw, bot_y - 3.0)} {quad(tcx + bw, bot_y, tcx + bw - 3.5, bot_y)} "
        f"{line(tcx + bw - 6.5, bot_y)} Z"
    )
    # Hardcover book peeking out left side (slate-teal linen cover + ivory page block + gold band)
    book_cov = f"{move(tcx - 12.0, top_y + 2.0)} {line(tcx - 14.2, top_y - 11.5)} {line(tcx - 3.0, top_y - 13.5)} {line(tcx - 0.8, top_y + 2.0)} Z"
    book_pg = f"{move(tcx - 3.0, top_y - 13.5)} {line(tcx - 0.4, top_y - 12.2)} {line(tcx + 1.6, top_y + 2.0)} {line(tcx - 0.8, top_y + 2.0)} Z"
    book_band = f"{move(tcx - 13.4, top_y - 7.0)} {line(tcx - 2.2, top_y - 9.0)} {line(tcx - 1.9, top_y - 7.0)} {line(tcx - 13.1, top_y - 5.0)} Z"
    # Scored golden French baguette peeking out right side
    baguette_d = (
        f"{move(tcx + 1.8, top_y + 2.0)} {line(tcx + 8.5, top_y - 17.5)} "
        f"{cubic(tcx + 10.5, top_y - 22.0, tcx + 16.5, top_y - 20.0, tcx + 15.0, top_y - 15.2)} "
        f"{line(tcx + 9.2, top_y + 2.0)} Z"
    )
    scores_d = (
        f"{move(tcx + 7.2, top_y - 12.2)} {line(tcx + 12.0, top_y - 13.8)} {line(tcx + 11.6, top_y - 12.3)} {line(tcx + 6.8, top_y - 10.7)} Z "
        f"{move(tcx + 5.2, top_y - 6.6)} {line(tcx + 10.0, top_y - 8.2)} {line(tcx + 9.6, top_y - 6.7)} {line(tcx + 4.8, top_y - 5.1)} Z"
    )
    # Botanical graphic patch on canvas front (terracotta sun + twin olive leaves + caption rule)
    py_c = top_y + 18.0
    leaf_l = f"{move(tcx - 1.0, py_c + 7.0)} {cubic(tcx - 8.0, py_c + 6.5, tcx - 8.5, py_c + 1.0, tcx - 2.0, py_c + 1.5)} {quad(tcx - 0.5, py_c + 4.0, tcx - 1.0, py_c + 7.0)} Z"
    leaf_r = f"{move(tcx + 1.0, py_c + 7.0)} {cubic(tcx + 8.0, py_c + 6.5, tcx + 8.5, py_c + 1.0, tcx + 2.0, py_c + 1.5)} {quad(tcx + 0.5, py_c + 4.0, tcx + 1.0, py_c + 7.0)} Z"
    return SpeciesFit(paths=[
        Prim(d=strap_arch(1.5, 22.0, 2.8), fill="#B39B7E"),
        Prim(d=ellipse_d(tcx, top_y + 0.8, tw - 0.8, 3.0), fill="#73604B"),
        Prim(d=baguette_d, grad=lin_grad(tcx + 2, top_y - 20, tcx + 15, top_y + 2, "#F2C678", "#CC893B")),
        Prim(d=scores_d, fill="#8F541E", opacity=0.68),
        Prim(d=book_cov, grad=lin_grad(tcx - 14, top_y - 13, tcx, top_y + 2, "#4F7D85", "#2F5159")),
        Prim(d=book_pg, fill="#FBF4E4"),
        Prim(d=book_band, fill="#E8C26A", opacity=0.90),
        Prim(d=bag_d, grad=lin_grad(tcx - tw, top_y, tcx + bw, bot_y, "#F7EFE2", "#E6D7C0", "#CEBA9C")),
        Prim(d=gusset_r, fill="#B29A7A", opacity=0.46),
        Prim(d=rounded_rect_d(tcx - bw + 3.0, bot_y - 3.2, (bw - 3.0) * 2.0, 2.6, 1.0), fill="#B09878", opacity=0.42),
        Prim(d=rounded_rect_d(tcx - tw + 0.2, top_y, tw * 2.0 - 0.4, 3.6, 1.4), fill="#EBE0CE"),
        Prim(d=rounded_rect_d(tcx - 11.0, py_c - 6.2, 22.0, 17.8, 2.6), fill="#FDF8F0", opacity=0.72),
        Prim(d=ellipse_d(tcx, py_c - 1.0, 4.6, 4.6), fill="#C9674E"),
        Prim(d=leaf_l, fill="#557359"),
        Prim(d=leaf_r, fill="#435E47"),
        Prim(d=rounded_rect_d(tcx - 6.2, py_c + 8.6, 12.4, 1.4, 0.7), fill="#7A6B59", opacity=0.58),
        Prim(d=strap_arch(-1.0, 21.0, 2.9), fill="#D8C5AA"),
        Prim(d=f"{rounded_rect_d(tcx - 9.8, top_y + 1.8, 3.4, 4.8, 0.8)} {rounded_rect_d(tcx + 6.4, top_y + 1.8, 3.4, 4.8, 0.8)}", fill="#AD9272"),
    ])


def build_wave4_props() -> list[PartDef]:
    specs = [
        ("dastar_turban", "Dastar Turban", "headwear", "headwear", (128, 72), 150, "universal", fit_dastar_turban),
        ("cat_eye_glasses", "Cat-Eye Glasses", "glasses", "glasses", (128, 114), 130, "urban", fit_cat_eye_glasses),
        ("acoustic_guitar", "Acoustic Guitar", "prop_hand", "torso", (156, 224), 160, "universal", fit_acoustic_guitar),
        ("film_camera", "Film Camera", "prop_hand", "torso", (132, 210), 160, "urban", fit_film_camera),
        ("boba_tea", "Boba Milk Tea", "prop_hand", "prop_right", (174, 216), 160, "urban", fit_boba_tea),
        ("umbrella", "Walking Umbrella", "prop_hand", "prop_right", (174, 180), 160, "rural", fit_umbrella),
        ("canvas_tote", "Canvas Tote", "prop_hand", "prop_right", (178, 236), 160, "suburban", fit_canvas_tote),
    ]
    out: list[PartDef] = []
    for pid, name, slot, bone, anchor, bz, biome, fn in specs:
        fits = {s.species_id: fn(s) for s in ALL_SPECIES}
        if pid == "cat_eye_glasses":
            fits = expand_glasses_angle_fits(pid, fits)
        out.append(PartDef(pid, name, slot, bone, anchor, fits["red_fox"].paths or [], base_z=bz, biome=biome, species_fits=fits))
    return out
