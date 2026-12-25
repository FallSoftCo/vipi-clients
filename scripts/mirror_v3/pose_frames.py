"""Pre-baked perspective-reconciled pose frames (FRONT wave/sip/read/celebrate + 3/4 RIGHT walk stride)."""

from __future__ import annotations

import math

from .geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d, tilted_ellipse_d
from .schema import CREAM_HI, INK_LIGHT, PartDef, Prim, SpeciesFit, lin_grad, shift_hex, soft_shadow
from .species_registry import SPECIES_LIST, SpeciesSpec


def shift_hex_or_role(ref: str, shift: float) -> str:
    if ref.startswith("#") and len(ref) == 7:
        return shift_hex(ref, shift)
    return f"{ref}:{shift:+.2f}"


def _rot(px: float, py: float, cx: float, cy: float, deg: float) -> tuple[float, float]:
    r = math.radians(deg)
    ca, sa = math.cos(r), math.sin(r)
    dx, dy = px - cx, py - cy
    return cx + dx * ca - dy * sa, cy + dx * sa + dy * ca


def draw_shoe_front(
    cx: float,
    sole_y: float,
    rx: float = 13.5,
    h: float = 13.5,
    upper_role: str = "accent_primary",
    bone_id: str | None = None,
    sole_col: str = CREAM_HI,
    foxing_col: str = "#8C4A58",
    tilt_deg: float = 0.0,
) -> list[Prim]:
    """True FRONT-VIEW studio sneaker: symmetrical rounded toe box facing viewer, front laces & sole!"""
    def p(dx: float, dy: float) -> tuple[float, float]:
        return _rot(cx + dx, sole_y + dy, cx, sole_y, tilt_deg)

    y_mid = -h * 0.34
    y_top = -h
    # Rounded front ankle collar -> plump front canvas dome
    upper_d = (
        f"{move(*p(-rx, y_mid))} "
        f"{cubic(*p(-rx - 0.5, y_top * 0.72), *p(-rx * 0.65, y_top), *p(0, y_top))} "
        f"{cubic(*p(rx * 0.65, y_top), *p(rx + 0.5, y_top * 0.72), *p(rx, y_mid))} Z"
    )
    # Soft upper-left volumetric sheen plane on rounded dome
    hi_d = (
        f"{move(*p(-rx * 0.65, y_top * 0.52))} "
        f"{cubic(*p(-rx * 0.52, y_top * 0.88), *p(-rx * 0.05, y_top * 0.92), *p(rx * 0.15, y_top * 0.76))} "
        f"{cubic(*p(-rx * 0.10, y_top * 0.72), *p(-rx * 0.44, y_top * 0.68), *p(-rx * 0.65, y_top * 0.52))} Z"
    )
    # Bright cream rounded front rubber toe-cap facing straight toward viewer!
    toe_d = (
        f"{move(*p(-rx * 0.78, y_mid))} "
        f"{cubic(*p(-rx * 0.68, y_mid - h * 0.36), *p(rx * 0.68, y_mid - h * 0.36), *p(rx * 0.78, y_mid))} Z"
    )
    # Clean cream gum sole strip!
    sole_d = (
        f"{move(*p(-rx - 0.6, y_mid))} "
        f"{line(*p(rx + 0.6, y_mid))} "
        f"{cubic(*p(rx + 1.0, -0.5), *p(rx - 1.5, 0.5), *p(rx - 4.0, 0.5))} "
        f"{line(*p(-rx + 4.0, 0.5))} "
        f"{cubic(*p(-rx + 1.5, 0.5), *p(-rx - 1.0, -0.5), *p(-rx - 0.6, y_mid))} Z"
    )
    # Thin contrasting foxing band across front sole
    fox_d = f"{move(*p(-rx + 0.2, y_mid * 0.50))} {line(*p(rx - 0.2, y_mid * 0.50))}"
    # Symmetrical front tongue lace bars!
    lace_d = (
        f"{move(*p(-rx * 0.38, y_top * 0.74))} {line(*p(rx * 0.38, y_top * 0.74))} "
        f"{move(*p(-rx * 0.34, y_top * 0.54))} {line(*p(rx * 0.34, y_top * 0.54))}"
    )
    return [
        Prim(
            d=upper_d,
            grad=lin_grad(cx - rx, sole_y + y_top, cx + rx, sole_y + y_mid, f"{upper_role}:+0.22", upper_role, f"{upper_role}:-0.22"),
            bone_id=bone_id,
        ),
        Prim(d=hi_d, fill=CREAM_HI, opacity=0.22, bone_id=bone_id),
        Prim(d=toe_d, fill=sole_col, bone_id=bone_id),
        Prim(d=sole_d, fill=sole_col, bone_id=bone_id),
        Prim(d=fox_d, stroke=foxing_col, sw=1.35, opacity=0.78, bone_id=bone_id),
        Prim(d=lace_d, stroke=CREAM_HI, sw=1.8, bone_id=bone_id),
    ]


def draw_shoe_3q_right(
    cx: float,
    sole_y: float,
    rx: float = 16.5,
    h: float = 12.5,
    pitch_deg: float = 0.0,
    upper_role: str = "accent_primary",
    bone_id: str | None = None,
    sole_col: str = CREAM_HI,
    foxing_col: str = "#8C4A58",
    scale: float = 1.0,
) -> list[Prim]:
    """Coherent 3/4 RIGHT studio sneaker: heel LEFT, rounded toe cap & laces facing RIGHT."""
    rx *= scale
    h *= scale
    px, py = cx, sole_y

    def p(dx: float, dy: float) -> tuple[float, float]:
        return _rot(px + dx, py + dy, px, py, pitch_deg)

    x_heel = -rx * 0.80
    x_toe = rx * 1.08
    y_bot = 0.0
    y_mid = -h * 0.34
    y_top = -h

    upper_d = (
        f"{move(*p(x_heel, y_mid))} "
        f"{cubic(*p(x_heel - 2, y_top * 0.72), *p(x_heel + 3, y_top), *p(x_heel + 9, y_top))} "
        f"{line(*p(rx * 0.14, y_top * 0.84))} "
        f"{cubic(*p(rx * 0.45, y_top * 0.78), *p(x_toe, y_top * 0.62), *p(x_toe, y_mid))} Z"
    )
    toe_d = (
        f"{move(*p(rx * 0.38, y_mid))} "
        f"{cubic(*p(rx * 0.56, y_top * 0.68), *p(x_toe, y_top * 0.62), *p(x_toe, y_mid))} Z"
    )
    sole_d = (
        f"{move(*p(x_heel - 1, y_mid))} "
        f"{line(*p(x_toe + 0.5, y_mid))} "
        f"{cubic(*p(x_toe + 1.5, y_bot - 1), *p(x_toe - 1, y_bot + 1), *p(x_toe - 5, y_bot + 1))} "
        f"{line(*p(x_heel + 2, y_bot + 1))} "
        f"{cubic(*p(x_heel - 2, y_bot + 1), *p(x_heel - 2, y_mid + 1), *p(x_heel - 1, y_mid))} Z"
    )
    fox_d = f"{move(*p(x_heel + 0.5, y_mid * 0.52))} {line(*p(x_toe - 0.5, y_mid * 0.52))}"
    lace_d = (
        f"{move(*p(rx * 0.05, y_top * 0.78))} {line(*p(rx * 0.25, y_top * 0.60))} "
        f"{move(*p(rx * 0.22, y_top * 0.64))} {line(*p(rx * 0.42, y_top * 0.46))}"
    )
    return [
        Prim(
            d=upper_d,
            grad=lin_grad(px + x_heel, py + y_top, px + x_toe, py + y_mid, f"{upper_role}:+0.24", upper_role, f"{upper_role}:-0.20"),
            bone_id=bone_id,
        ),
        Prim(d=toe_d, fill=sole_col, bone_id=bone_id),
        Prim(d=sole_d, fill=sole_col, bone_id=bone_id),
        Prim(d=fox_d, stroke=foxing_col, sw=1.4, opacity=0.78, bone_id=bone_id),
        Prim(d=lace_d, stroke=CREAM_HI, sw=1.9, bone_id=bone_id),
    ]


def draw_shoe_back(
    cx: float,
    sole_y: float,
    rx: float = 13.0,
    h: float = 13.0,
    upper_role: str = "accent_primary",
    sole_col: str = CREAM_HI,
) -> list[Prim]:
    """True REAR heel-view studio sneaker: rounded heel counter, back tab & clean sole strip."""
    y_mid = -h * 0.34
    y_top = -h
    upper_d = (
        f"{move(cx - rx, sole_y + y_mid)} "
        f"{cubic(cx - rx, sole_y + y_top * 0.75, cx - rx * 0.6, sole_y + y_top, cx, sole_y + y_top)} "
        f"{cubic(cx + rx * 0.6, sole_y + y_top, cx + rx, sole_y + y_top * 0.75, cx + rx, sole_y + y_mid)} Z"
    )
    heel_tab = rounded_rect_d(cx - 4.0, sole_y + y_top + 1.0, 8.0, 6.5, 2.5)
    sole_d = rounded_rect_d(cx - rx - 0.5, sole_y + y_mid, (rx + 0.5) * 2, abs(y_mid) + 1.0, 2.5)
    return [
        Prim(d=upper_d, grad=lin_grad(cx - rx, sole_y + y_top, cx + rx, sole_y + y_mid, f"{upper_role}:+0.10", f"{upper_role}:-0.16")),
        Prim(d=heel_tab, fill=sole_col),
        Prim(d=sole_d, fill=sole_col),
        Prim(d=f"{move(cx - rx + 1, sole_y + y_mid * 0.5)} {line(cx + rx - 1, sole_y + y_mid * 0.5)}", stroke="#8C4A58", sw=1.3, opacity=0.72),
    ]


def _sleeve_colors(s: SpeciesSpec) -> tuple[str, str, str]:
    if s.default_outer == "trench_editorial":
        return "#DFC49C", "#C4A276", "#A48056"
    return "outfit_tint:+0.18", "outfit_tint", "outfit_tint:-0.24"


def _wave_paw_open(cx: float, cy: float, angle_deg: float, paw_col: str, r: float = 10.5) -> list[Prim]:
    def p(dx: float, dy: float) -> tuple[float, float]:
        return _rot(cx + dx, cy + dy, cx, cy, angle_deg)

    fingers: list[Prim] = []
    for dx, dy, fw, fh, ang in (
        (-4.8, -8.8, 3.6, 5.8, -14),
        (0.0, -10.5, 3.8, 6.4, 0),
        (4.8, -8.5, 3.5, 5.4, 16),
    ):
        fx, fy = p(dx, dy)
        fingers.append(Prim(d=tilted_ellipse_d(fx, fy, fw, fh, angle_deg + ang), fill=paw_col))
    tx, ty = p(-8.4, -1.6)
    fingers.append(Prim(d=tilted_ellipse_d(tx, ty, 3.6, 4.8, angle_deg - 48), fill=paw_col))
    px, py = p(0.0, -1.0)
    palm = Prim(
        d=tilted_ellipse_d(px, py, r * 0.88, r * 0.82, angle_deg),
        grad=lin_grad(px - r, py - r, px + r, py + r, f"{paw_col}:+0.18", paw_col, f"{paw_col}:-0.14"),
    )
    pad_x, pad_y = p(0.2, 0.2)
    pad = Prim(d=tilted_ellipse_d(pad_x, pad_y, 3.8, 3.0, angle_deg), fill="#E8A4A0", opacity=0.72)
    return fingers + [palm, pad]


def _fit_wave_frame(s: SpeciesSpec, hand_dx: float, hand_dy: float, hand_tilt: float) -> SpeciesFit:
    sx = 128.0 + s.shoulder_hw - 6.0
    sy = s.shoulder_y + 4.0
    elbow_x = sx + 22.0
    elbow_y = sy + 9.0
    wrist_x = elbow_x + hand_dx
    wrist_y = elbow_y + hand_dy

    hi, mid, lo = _sleeve_colors(s)
    if s.is_bird:
        wing_d = (
            f"{move(sx - 2, sy - 4)} "
            f"{cubic(sx + 18, sy - 10, elbow_x + 12, elbow_y - 10, wrist_x + 6, wrist_y - 8)} "
            f"{cubic(wrist_x + 2, wrist_y + 10, elbow_x + 2, elbow_y + 16, sx - 2, sy + 16)} Z"
        )
        return SpeciesFit(paths=[
            Prim(d=wing_d, grad=lin_grad(sx, sy, wrist_x, wrist_y, "fur_primary:+0.18", "fur_primary", "fur_primary:-0.18")),
        ])

    # Solid, continuous filled sleeve connecting cleanly inside shoulder — ZERO cream gap/peek under elbow!
    arm_sleeve_d = (
        f"{move(sx - 8, sy - 7)} "
        f"{cubic(sx + 8, sy - 9, elbow_x - 2, elbow_y - 10, wrist_x - 8.5, wrist_y + 3)} "
        f"{line(wrist_x + 8.5, wrist_y + 3)} "
        f"{cubic(wrist_x + 12, elbow_y + 4, elbow_x + 14, elbow_y + 14, elbow_x - 2, elbow_y + 16)} "
        f"{cubic(sx + 8, sy + 18, sx - 4, sy + 17, sx - 8, sy + 14)} Z"
    )
    # Soft darker inner elbow fold wedge (shape-first tonal depth, zero hollow line gap!)
    fold_d = (
        f"{move(elbow_x - 4, elbow_y - 1)} "
        f"{quad(elbow_x + 2, elbow_y + 3, elbow_x + 5, elbow_y - 3)} "
        f"{quad(elbow_x + 1, elbow_y + 5, elbow_x - 4, elbow_y - 1)} Z"
    )
    cuff_d = rounded_rect_d(wrist_x - 9.5, wrist_y + 0.5, 19.0, 6.8, 3.2)
    paw_prims = _wave_paw_open(wrist_x, wrist_y - 5.0, hand_tilt, s.eff_paw, r=s.arm_w_end + 1.8)
    return SpeciesFit(paths=[
        Prim(d=arm_sleeve_d, grad=lin_grad(sx, sy - 8, wrist_x + 8, elbow_y + 12, hi, mid, lo)),
        Prim(d=fold_d, fill=lo, opacity=0.45),
        Prim(d=cuff_d, fill=lo),
    ] + paw_prims)


def _draw_leg_seg(
    hip_x: float,
    hip_y: float,
    knee_x: float,
    knee_y: float,
    ank_x: float,
    ank_y: float,
    w_hip: float,
    w_ank: float,
    col_hi: str,
    col_mid: str,
    col_lo: str,
    cuff_col: str = "#D4DCE2",
    show_cuff: bool = True,
) -> list[Prim]:
    leg_d = (
        f"{move(hip_x - w_hip, hip_y)} "
        f"{quad(knee_x - w_hip * 0.92, knee_y, ank_x - w_ank, ank_y)} "
        f"{line(ank_x + w_ank, ank_y)} "
        f"{quad(knee_x + w_hip * 0.92, knee_y, hip_x + w_hip, hip_y)} Z"
    )
    prims = [
        Prim(d=leg_d, grad=lin_grad(hip_x - w_hip, hip_y, ank_x + w_ank, ank_y, col_hi, col_mid, col_lo)),
        Prim(d=f"{move(hip_x - 2, hip_y + 8)} {quad(knee_x - 2, knee_y, ank_x - 1.5, ank_y - 6)}", stroke="#9AB5CE" if show_cuff else col_hi, sw=2.2, opacity=0.30),
    ]
    if show_cuff:
        prims.append(Prim(d=rounded_rect_d(ank_x - w_ank - 2.0, ank_y - 5.5, (w_ank + 2.0) * 2, 7.6, 3.0), fill=cuff_col))
    return prims


def _fit_stride_frame(s: SpeciesSpec, frame: int) -> SpeciesFit:
    """8-frame pre-baked coherent 3/4 RIGHT walk cycle (Contact→Down→Passing→High ×2) — every shoe points RIGHT!"""
    cx = 128.0
    hip_y = s.waist_y + 8.0
    leg_len = s.ankle_y - s.leg_top_y
    use_jeans = s.species_id not in ("emperor_penguin", "tree_frog")
    c_hi, c_mid, c_lo = ("#6883A4", "#4D6684", "#3B506A") if use_jeans else (shift_hex_or_role(s.fur_primary, 0.12), s.fur_primary, shift_hex_or_role(s.fur_primary, -0.18))
    b_hi, b_mid, b_lo = ("#566F8E", "#3E5470", "#2E4057") if use_jeans else (s.fur_primary, shift_hex_or_role(s.fur_primary, -0.12), shift_hex_or_role(s.fur_primary, -0.26))
    shoe_col = "#DF9646" if s.species_id == "emperor_penguin" else "#D47552" if s.species_id == "tree_frog" else "accent_primary"

    # (back_leg, front_leg): (hip_dx, knee_dx, ank_dx, ank_dy, pitch_deg, scale)
    configs = {
        0: ((-8.0, -16.0, -26.0, -11.0, 20.0, 0.94), (6.0, 17.0, 24.0, -5.0, -16.0, 1.0)),   # Contact R
        1: ((-6.0, -8.0, -19.0, -14.0, 16.0, 0.94), (5.0, 14.0, 15.0, -2.0, -6.0, 1.0)),     # Down R
        2: ((-4.0, 6.0, -6.0, -19.0, 10.0, 0.94), (4.0, 4.0, 2.0, -3.0, 0.0, 1.0)),          # Passing A
        3: ((-2.0, 14.0, 10.0, -14.0, -4.0, 0.94), (4.0, -3.0, -11.0, -5.0, 10.0, 1.0)),     # High A
        4: ((-6.0, 16.0, 22.0, -8.0, -15.0, 0.94), (5.0, -12.0, -23.0, -10.0, 21.0, 1.0)),   # Contact L
        5: ((-5.0, 12.0, 13.0, -4.0, -5.0, 0.94), (5.0, -5.0, -16.0, -14.0, 15.0, 1.0)),     # Down L
        6: ((-3.0, -1.0, -1.0, -7.0, 0.0, 0.94), (5.0, 12.0, -2.0, -18.0, 10.0, 1.0)),       # Passing B
        7: ((-4.0, -10.0, -14.0, -8.0, 10.0, 0.94), (6.0, 16.0, 12.0, -12.0, -8.0, 1.0)),    # High B
    }
    l_cfg, r_cfg = configs[frame % 8]
    w_hip = s.leg_w_top + (2.0 if use_jeans else 0.5)
    w_ank = s.leg_w_end + (1.6 if use_jeans else 0.2)

    prims: list[Prim] = []
    # Back leg (cooler/dimmer!)
    lx_h, lx_k, lx_a = cx + l_cfg[0], cx + l_cfg[1], cx + l_cfg[2]
    ly_a = 318.0 + l_cfg[3] - 4.0
    ly_k = (hip_y + leg_len * 0.45 + ly_a) * 0.5
    prims.extend(_draw_leg_seg(lx_h, hip_y + 12.0, lx_k, ly_k, lx_a, ly_a, w_hip * 0.94, w_ank * 0.94, b_hi, b_mid, b_lo, cuff_col="#BAC4CE", show_cuff=use_jeans))
    if use_jeans:
        prims.extend(draw_shoe_3q_right(lx_a + 3.0, 318.0 + l_cfg[3] + 2.0, s.foot_rx + 1.5, 12.5, l_cfg[4], shift_hex_or_role(shoe_col, -0.12), scale=l_cfg[5]))
    else:
        prims.append(Prim(d=tilted_ellipse_d(lx_a + 4.0, 318.0 + l_cfg[3] - 1.0, s.foot_rx, s.foot_ry, l_cfg[4]), fill=shift_hex_or_role(shoe_col, -0.12)))

    if use_jeans:
        hw = s.hip_hw - 1.5
        prims.append(Prim(
            d=rounded_rect_d(cx - hw, s.waist_y + 3.0, hw * 2, max(20.0, s.crotch_y - s.waist_y + 4.0), 8.0),
            grad=lin_grad(cx - hw, s.waist_y + 3, cx + hw, s.crotch_y + 6, "#5F7B9D", "#435975"),
        ))
        prims.append(Prim(d=f"{move(cx + 6, s.waist_y + 5)} {line(cx + 6, s.crotch_y + 2)}", stroke=INK_LIGHT, sw=1.2, opacity=0.35))

    # Front leg
    rx_h, rx_k, rx_a = cx + r_cfg[0], cx + r_cfg[1], cx + r_cfg[2]
    ry_a = 318.0 + r_cfg[3] - 4.0
    ry_k = (hip_y + leg_len * 0.45 + ry_a) * 0.5
    prims.extend(_draw_leg_seg(rx_h, hip_y + 12.0, rx_k, ry_k, rx_a, ry_a, w_hip, w_ank, c_hi, c_mid, c_lo, show_cuff=use_jeans))
    if use_jeans:
        prims.extend(draw_shoe_3q_right(rx_a + 3.5, 318.0 + r_cfg[3] + 2.0, s.foot_rx + 1.5, 12.5, r_cfg[4], shoe_col, scale=r_cfg[5]))
    else:
        prims.append(Prim(d=tilted_ellipse_d(rx_a + 4.5, 318.0 + r_cfg[3] - 1.0, s.foot_rx, s.foot_ry, r_cfg[4]), fill=shoe_col))

    return SpeciesFit(paths=prims)


def _fit_celebrate_legs(s: SpeciesSpec) -> SpeciesFit:
    """Joyful FRONT-facing jumped pose with coherent front sneakers (NO sideways rotation!)."""
    cx = 128.0
    hip_y = s.waist_y + 8.0
    use_jeans = s.species_id not in ("emperor_penguin", "tree_frog")
    c_hi, c_mid, c_lo = ("#6883A4", "#4D6684", "#3B506A") if use_jeans else (f"{s.fur_primary}:+0.12", s.fur_primary, f"{s.fur_primary}:-0.18")
    shoe_col = "#E68A3E" if s.species_id == "emperor_penguin" else "#E8926E" if s.species_id == "tree_frog" else "accent_primary"
    w_hip = s.leg_w_top + (2.0 if use_jeans else 0.5)
    w_ank = s.leg_w_end + (1.6 if use_jeans else 0.2)

    prims: list[Prim] = []
    if use_jeans:
        hw = s.hip_hw - 1.5
        prims.append(Prim(
            d=rounded_rect_d(cx - hw, s.waist_y + 3.0, hw * 2, max(20.0, s.crotch_y - s.waist_y + 4.0), 8.0),
            grad=lin_grad(cx - hw, s.waist_y + 3, cx + hw, s.crotch_y + 6, "#5F7B9D", "#435975"),
        ))
    for side in (-1, 1):
        hx = cx + side * s.leg_dx
        kx = cx + side * (s.leg_dx + 12.0)
        ky = (hip_y + 294.0) * 0.5
        ax = cx + side * (s.leg_dx + 10.0)
        ay = 294.0
        prims.extend(_draw_leg_seg(hx, hip_y + 12.0, kx, ky, ax, ay, w_hip, w_ank, c_hi, c_mid, c_lo, show_cuff=use_jeans))
        if use_jeans:
            prims.extend(draw_shoe_front(ax, 305.0, rx=s.foot_rx * 0.90, h=13.0, upper_role=shoe_col, tilt_deg=side * -8.0))
        else:
            prims.append(Prim(d=ellipse_d(ax, 300.0, s.foot_rx * 0.88, s.foot_ry), fill=shoe_col))
    return SpeciesFit(paths=prims)


def _fit_sip_coffee_pose(s: SpeciesSpec, stage: int = 2) -> SpeciesFit:
    """4-frame sip_coffee: 0=hold low, 1=lift, 2=cozy sip w/ steam, 3=lower."""
    sx = 128.0 + s.shoulder_hw - 5.0
    sy = s.shoulder_y + 5.0
    lift = {0: 32.0, 1: 12.0, 2: -4.0, 3: 18.0}[stage]
    cup_x = 128.0 + {0: 32.0, 1: 24.0, 2: 14.0, 3: 27.0}[stage]
    cup_y = s.chin_y + 18.0 + lift
    elbow_x = sx + 12.0
    elbow_y = sy + 28.0 + lift * 0.25
    hi, mid, lo = _sleeve_colors(s)
    prims: list[Prim] = []
    if not s.is_bird:
        # Clean folded upper-arm -> rounded elbow -> angled forearm wrapping to mug!
        upper_d = (
            f"{move(sx - 6, sy - 5)} "
            f"{cubic(sx + 10, sy - 2, elbow_x + 12, elbow_y - 6, elbow_x + 8, elbow_y + 10)} "
            f"{cubic(elbow_x + 2, elbow_y + 18, elbow_x - 8, elbow_y + 14, sx - 7, sy + 14)} Z"
        )
        forearm_d = (
            f"{move(elbow_x - 2, elbow_y + 12)} "
            f"{cubic(elbow_x + 6, elbow_y + 16, cup_x + 16, cup_y + 14, cup_x + 12, cup_y + 4)} "
            f"{line(cup_x + 4, cup_y - 2)} "
            f"{cubic(cup_x + 6, cup_y + 6, elbow_x + 2, elbow_y + 4, elbow_x - 4, elbow_y + 2)} Z"
        )
        prims.append(Prim(d=upper_d, grad=lin_grad(sx - 6, sy - 4, elbow_x + 10, elbow_y + 14, hi, mid, lo)))
        prims.append(Prim(d=forearm_d, grad=lin_grad(cup_x, cup_y, elbow_x + 8, elbow_y + 14, hi, mid, lo)))
    # Delicate rising steam curls (fullest at sip peak!)
    steam_op = {0: 0.45, 1: 0.65, 2: 0.88, 3: 0.55}[stage]
    sway = {0: 0.0, 1: 2.5, 2: -2.0, 3: 1.5}[stage]
    prims.append(Prim(
        d=f"{move(cup_x - 3, cup_y - 14)} {cubic(cup_x - 6 + sway, cup_y - 21, cup_x - sway, cup_y - 27, cup_x - 2 + sway, cup_y - 33)} {move(cup_x + 4, cup_y - 15)} {cubic(cup_x + 1 - sway, cup_y - 22, cup_x + 7 + sway, cup_y - 27, cup_x + 4 - sway, cup_y - 34)}",
        stroke="#F6EFE2", sw=1.8, opacity=steam_op,
    ))
    prims.append(Prim(d=f"{move(cup_x + 8.5, cup_y - 5.5)} {cubic(cup_x + 15.5, cup_y - 5.5, cup_x + 15.5, cup_y + 4.5, cup_x + 8.5, cup_y + 4.5)}", stroke=INK_LIGHT, sw=2.3))
    prims.append(Prim(
        d=f"{move(cup_x - 9.5, cup_y - 10.5)} {line(cup_x + 9.5, cup_y - 10.5)} {line(cup_x + 7.8, cup_y + 8)} {quad(cup_x, cup_y + 11, cup_x - 7.8, cup_y + 8)} Z",
        grad=lin_grad(cup_x - 9.5, cup_y - 10.5, cup_x + 9.5, cup_y + 9, "#F9F2E8", "#E6D9C7"),
    ))
    prims.append(Prim(d=f"{move(cup_x - 9.0, cup_y - 4.5)} {line(cup_x + 9.0, cup_y - 4.5)} {line(cup_x + 8.2, cup_y + 3.5)} {line(cup_x - 8.2, cup_y + 3.5)} Z", fill="#4D7A6C"))
    prims.append(Prim(d=ellipse_d(cup_x, cup_y - 10.5, 9.5, 2.6), fill="#57392E"))
    prims.append(Prim(d=ellipse_d(cup_x + 8.5, cup_y + 1.5, 5.8, 5.0), fill=s.eff_paw))
    return SpeciesFit(paths=prims)


def _fit_reading_book_pose(s: SpeciesSpec, stage: int = 0) -> SpeciesFit:
    """4-frame reading_book with subtle page flutter on stage 1."""
    cx = 128.0
    cy = s.chest_y + 6.0 + (1.2 if stage in (1, 2) else 0.0)
    hi, mid, lo = _sleeve_colors(s)
    prims: list[Prim] = []
    if not s.is_bird:
        for side in (-1, 1):
            sx = 128.0 + side * (s.shoulder_hw - 4.0)
            sy = s.shoulder_y + 4.0
            ex = cx + side * 32.0
            ey = cy + 3.0
            prims.append(Prim(
                d=f"{move(sx - side * 5, sy - 6)} {cubic(sx + side * 12, sy, ex + side * 10, ey - 8, ex + side * 2, ey + 6)} {line(ex - side * 4, ey + 10)} {cubic(sx + side * 2, sy + 20, sx - side * 2, sy + 14, sx - side * 6, sy + 12)} Z",
                grad=lin_grad(sx, sy, ex, ey, hi, mid, lo),
            ))
    prims.append(Prim(
        d=f"{move(cx, cy - 11)} {quad(cx - 17, cy - 16, cx - 30, cy - 10)} {line(cx - 31, cy + 15)} {quad(cx - 17, cy + 10, cx, cy + 15)} {quad(cx + 17, cy + 10, cx + 31, cy + 15)} {line(cx + 30, cy - 10)} {quad(cx + 17, cy - 16, cx, cy - 11)} Z",
        grad=lin_grad(cx - 30, cy - 12, cx + 30, cy + 16, "#6E3B4B", "#4F2B38"),
    ))
    prims.append(Prim(
        d=f"{move(cx, cy - 12)} {quad(cx - 13, cy - 17, cx - 26, cy - 12)} {line(cx - 26, cy + 12)} {quad(cx - 13, cy + 7, cx, cy + 12)} {quad(cx + 13, cy + 7, cx + 26, cy + 12)} {line(cx + 26, cy - 12)} {quad(cx + 13, cy - 17, cx, cy - 12)} Z",
        fill="#F8F0E2",
    ))
    if stage == 1:
        # Crisp turning leaf flutter!
        prims.append(Prim(d=f"{move(cx, cy - 12)} {cubic(cx + 6, cy - 24, cx + 18, cy - 20, cx + 15, cy - 2)} {quad(cx + 6, cy + 4, cx, cy + 12)} Z", fill="#EFE4D2"))
    prims.append(Prim(d=f"{move(cx, cy - 12)} {line(cx, cy + 12)}", stroke="#C9B2A2", sw=1.4))
    prims.append(Prim(
        d=f"{move(cx - 19, cy - 6)} {line(cx - 5, cy - 6)} {move(cx - 19, cy)} {line(cx - 5, cy)} {move(cx + 5, cy - 6)} {line(cx + 19, cy - 6)} {move(cx + 5, cy)} {line(cx + 19, cy)}",
        stroke="#A48D84", sw=1.3, opacity=0.68,
    ))
    prims.append(Prim(d=ellipse_d(cx - 28.0, cy + 4.0, 5.8, 6.4), fill=s.eff_paw))
    prims.append(Prim(d=ellipse_d(cx + 28.0, cy + 4.0, 5.8, 6.4), fill=s.eff_paw))
    return SpeciesFit(paths=prims)


def build_all_pose_parts() -> list[PartDef]:
    parts: list[PartDef] = []
    # 5-frame smooth wave_hi cycle!
    for pid, name, hdx, hdy, tilt in (
        ("pose_wave_0", "Wave Lift", 6.0, -8.0, -4.0),
        ("pose_wave_1", "Wave Raise", 16.0, -24.0, 14.0),
        ("pose_wave_2", "Wave Swing L", 7.0, -27.0, -16.0),
        ("pose_wave_3", "Wave Peak R", 19.0, -22.0, 16.0),
        ("pose_wave_4", "Wave Lower", 10.0, -14.0, -4.0),
    ):
        fits = {s.species_id: _fit_wave_frame(s, hdx, hdy, tilt) for s in SPECIES_LIST}
        parts.append(PartDef(pid, name, "pose_arms", "torso", (128, 180), fits["red_fox"].paths or [], base_z=57, species_fits=fits))

    # 8-frame smooth walking_stroll cycle!
    for frame in range(8):
        fits = {s.species_id: _fit_stride_frame(s, frame) for s in SPECIES_LIST}
        parts.append(PartDef(f"pose_stride_{frame}", f"Stride Frame {frame}", "pose_legs", "hips", (128, 240), fits["red_fox"].paths or [], base_z=39, species_fits=fits))

    cel_fits = {s.species_id: _fit_celebrate_legs(s) for s in SPECIES_LIST}
    parts.append(PartDef("pose_celebrate_legs", "Celebrate Jump Legs", "pose_legs", "hips", (128, 240), cel_fits["red_fox"].paths or [], base_z=39, species_fits=cel_fits))

    # 4-frame sip_coffee cycle (keep legacy pose_sip_coffee alias -> stage 2!)
    for st in range(4):
        sip_fits = {s.species_id: _fit_sip_coffee_pose(s, st) for s in SPECIES_LIST}
        parts.append(PartDef(f"pose_sip_{st}", f"Sip Coffee {st}", "pose_arms", "torso", (128, 180), sip_fits["red_fox"].paths or [], base_z=62, species_fits=sip_fits))
    sip_peak = {s.species_id: _fit_sip_coffee_pose(s, 2) for s in SPECIES_LIST}
    parts.append(PartDef("pose_sip_coffee", "Sip Coffee Pose", "pose_arms", "torso", (128, 180), sip_peak["red_fox"].paths or [], base_z=62, species_fits=sip_peak))

    # 4-frame reading_book cycle (keep legacy pose_reading_book alias -> stage 0!)
    for st in range(4):
        rd_fits = {s.species_id: _fit_reading_book_pose(s, st) for s in SPECIES_LIST}
        parts.append(PartDef(f"pose_read_{st}", f"Reading Book {st}", "pose_arms", "torso", (128, 180), rd_fits["red_fox"].paths or [], base_z=62, species_fits=rd_fits))
    read_base = {s.species_id: _fit_reading_book_pose(s, 0) for s in SPECIES_LIST}
    parts.append(PartDef("pose_reading_book", "Reading Book Pose", "pose_arms", "torso", (128, 180), read_base["red_fox"].paths or [], base_z=62, species_fits=read_base))

    return parts
