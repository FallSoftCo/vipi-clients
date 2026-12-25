"""Pre-baked perspective-reconciled 3/4-right pose frames (wave_hi, walking_stroll, sip_coffee, reading_book)."""

from __future__ import annotations

import math

from .geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d, tilted_ellipse_d
from .schema import CREAM_HI, INK_LIGHT, PartDef, Prim, SpeciesFit, lin_grad, rad_grad, soft_shadow
from .species_registry import SPECIES_LIST, SpeciesSpec


def _rot(px: float, py: float, cx: float, cy: float, deg: float) -> tuple[float, float]:
    r = math.radians(deg)
    ca, sa = math.cos(r), math.sin(r)
    dx, dy = px - cx, py - cy
    return cx + dx * ca - dy * sa, cy + dx * sa + dy * ca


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

    # Sole base silhouette (heel at -rx*0.82, toe tip at +rx*1.08!)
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
            stroke=INK_LIGHT, sw=2.1, bone_id=bone_id,
        ),
        Prim(d=toe_d, fill=sole_col, stroke=INK_LIGHT, sw=1.6, bone_id=bone_id),
        Prim(d=sole_d, fill=sole_col, stroke=INK_LIGHT, sw=1.9, bone_id=bone_id),
        Prim(d=fox_d, stroke=foxing_col, sw=1.4, opacity=0.78, bone_id=bone_id),
        Prim(d=lace_d, stroke=CREAM_HI, sw=1.9, bone_id=bone_id),
    ]


def _sleeve_colors(s: SpeciesSpec) -> tuple[str, str, str]:
    if s.default_outer == "trench_editorial":
        return "#DFC49C", "#C4A276", "#A48056"
    return "outfit_tint:+0.18", "outfit_tint", "outfit_tint:-0.24"


def _wave_paw_open(cx: float, cy: float, angle_deg: float, paw_col: str, r: float = 10.5) -> list[Prim]:
    """Expressive forward-facing open waving paw with rounded fingers & inward thumb."""
    def p(dx: float, dy: float) -> tuple[float, float]:
        return _rot(cx + dx, cy + dy, cx, cy, angle_deg)

    # Palm + 3 distinct gentle fingers + inner thumb facing left (toward face!)
    fingers: list[Prim] = []
    for dx, dy, fw, fh, ang in (
        (-4.8, -8.8, 3.6, 5.8, -14),
        (0.0, -10.5, 3.8, 6.4, 0),
        (4.8, -8.5, 3.5, 5.4, 16),
    ):
        fx, fy = p(dx, dy)
        fingers.append(Prim(
            d=tilted_ellipse_d(fx, fy, fw, fh, angle_deg + ang),
            fill=paw_col, stroke=INK_LIGHT, sw=1.9,
        ))
    tx, ty = p(-8.4, -1.6)
    fingers.append(Prim(
        d=tilted_ellipse_d(tx, ty, 3.6, 4.8, angle_deg - 48),
        fill=paw_col, stroke=INK_LIGHT, sw=1.8,
    ))
    px, py = p(0.0, -1.0)
    palm = Prim(
        d=tilted_ellipse_d(px, py, r * 0.88, r * 0.82, angle_deg),
        grad=lin_grad(px - r, py - r, px + r, py + r, f"{paw_col}:+0.18", paw_col, f"{paw_col}:-0.14"),
        stroke=INK_LIGHT, sw=2.1,
    )
    # Soft warm pink paw pad beans on the open palm!
    pad_x, pad_y = p(0.2, 0.2)
    pad = Prim(d=tilted_ellipse_d(pad_x, pad_y, 3.8, 3.0, angle_deg), fill="#E8A4A0", opacity=0.72)
    return fingers + [palm, pad]


def _fit_wave_frame(s: SpeciesSpec, hand_dx: float, hand_dy: float, hand_tilt: float) -> SpeciesFit:
    sx = 128.0 + s.shoulder_hw - 4.0
    sy = s.shoulder_y + 4.0
    elbow_x = sx + 22.0
    elbow_y = sy + 6.0
    wrist_x = elbow_x + hand_dx
    wrist_y = elbow_y + hand_dy

    hi, mid, lo = _sleeve_colors(s)
    if s.is_bird:
        # Raised scalloped bird wing waving cheerfully!
        wing_d = (
            f"{move(sx - 2, sy - 4)} "
            f"{cubic(sx + 18, sy - 10, elbow_x + 12, elbow_y - 10, wrist_x + 6, wrist_y - 8)} "
            f"{cubic(wrist_x + 2, wrist_y + 10, elbow_x + 2, elbow_y + 16, sx - 2, sy + 16)} Z"
        )
        return SpeciesFit(paths=[
            Prim(d=wing_d, grad=lin_grad(sx, sy, wrist_x, wrist_y, "fur_primary:+0.18", "fur_primary", "fur_primary:-0.18"), stroke=INK_LIGHT, sw=2.2),
        ])

    # Seamless single-contour rounded bent sleeve: shoulder -> elbow -> wrist (NO kink, NO step!)
    arm_sleeve_d = (
        f"{move(sx - 4, sy - 8)} "
        f"{cubic(sx + 10, sy - 10, elbow_x + 12, elbow_y - 6, elbow_x + 10, elbow_y + 2)} "
        f"{cubic(elbow_x + 10, elbow_y + 10, wrist_x + 11, wrist_y + 10, wrist_x + 8.5, wrist_y + 3)} "
        f"{line(wrist_x - 8.5, wrist_y + 3)} "
        f"{cubic(wrist_x - 10, elbow_y - 2, elbow_x - 6, elbow_y - 6, sx - 2, sy + 14)} "
        f"{quad(sx - 5, sy + 4, sx - 4, sy - 8)} Z"
    )
    cuff_d = rounded_rect_d(wrist_x - 9.5, wrist_y + 0.5, 19.0, 6.8, 3.2)
    paw_prims = _wave_paw_open(wrist_x, wrist_y - 5.0, hand_tilt, s.eff_paw, r=s.arm_w_end + 1.8)
    return SpeciesFit(paths=[
        Prim(d=arm_sleeve_d, grad=lin_grad(sx, sy - 8, wrist_x + 8, elbow_y + 10, hi, mid, lo), stroke=INK_LIGHT, sw=2.2),
        # Soft inner elbow crease arc
        Prim(d=f"{move(elbow_x - 4, elbow_y - 1)} {quad(elbow_x + 1, elbow_y - 3, elbow_x + 3, elbow_y + 3)}", stroke=INK_LIGHT, sw=1.4, opacity=0.38),
        Prim(d=cuff_d, fill=lo, stroke=INK_LIGHT, sw=1.8),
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
        Prim(d=leg_d, grad=lin_grad(hip_x - w_hip, hip_y, ank_x + w_ank, ank_y, col_hi, col_mid, col_lo), stroke=INK_LIGHT, sw=2.2),
        Prim(d=f"{move(hip_x - 2, hip_y + 8)} {quad(knee_x - 2, knee_y, ank_x - 1.5, ank_y - 6)}", stroke="#9AB5CE" if show_cuff else col_hi, sw=2.2, opacity=0.32),
    ]
    if show_cuff:
        prims.append(Prim(d=rounded_rect_d(ank_x - w_ank - 2.0, ank_y - 5.5, (w_ank + 2.0) * 2, 7.6, 3.0), fill=cuff_col, stroke=INK_LIGHT, sw=1.8))
    return prims


def _fit_stride_frame(s: SpeciesSpec, frame: int) -> SpeciesFit:
    """4-frame pre-baked coherent 3/4 RIGHT walk cycle — every shoe points RIGHT!"""
    cx = 128.0
    hip_y = s.waist_y + 8.0
    leg_len = s.ankle_y - s.leg_top_y
    use_jeans = s.species_id not in ("emperor_penguin", "tree_frog")
    c_hi, c_mid, c_lo = ("#6883A4", "#4D6684", "#3B506A") if use_jeans else (f"{s.fur_primary}:+0.12", s.fur_primary, f"{s.fur_primary}:-0.18")
    shoe_col = "#E68A3E" if s.species_id == "emperor_penguin" else "#E8926E" if s.species_id == "tree_frog" else "accent_primary"

    # Left = back/far leg, Right = front/near leg.
    # (hip_dx, knee_dx, ank_dx, ank_dy_from_318, pitch_deg, scale)
    configs = {
        0: ((-7.0, -16.0, -25.0, -13.0, 20.0, 0.94), (6.0, 16.0, 22.0, -6.0, -16.0, 1.0)),    # Right forward heel-strike, Left back toe-off
        1: ((-4.0, 5.0, -7.0, -19.0, 11.0, 0.94), (4.0, 3.0, 2.0, -5.0, 0.0, 1.0)),           # Passing A: Right planted, Left bent lifted
        2: ((-6.0, 15.0, 21.0, -9.0, -15.0, 0.94), (5.0, -12.0, -21.0, -11.0, 21.0, 1.0)),   # Left forward heel-strike, Right back toe-off
        3: ((-3.0, -2.0, -1.0, -9.0, 0.0, 0.94), (5.0, 13.0, -2.0, -18.0, 11.0, 1.0)),       # Passing B: Left planted, Right bent lifted
    }
    l_cfg, r_cfg = configs[frame]
    w_hip = s.leg_w_top + (2.0 if use_jeans else 0.5)
    w_ank = s.leg_w_end + (1.6 if use_jeans else 0.2)

    prims: list[Prim] = []
    # Back leg (camera-far left side) drawn FIRST
    lx_h = cx + l_cfg[0]
    lx_k = cx + l_cfg[1]
    lx_a = cx + l_cfg[2]
    ly_a = 318.0 + l_cfg[3] - 4.0
    ly_k = (hip_y + leg_len * 0.45 + ly_a) * 0.5
    prims.extend(_draw_leg_seg(lx_h, hip_y + 12.0, lx_k, ly_k, lx_a, ly_a, w_hip * 0.94, w_ank * 0.94, c_hi, c_mid, c_lo, show_cuff=use_jeans))
    if use_jeans:
        prims.extend(draw_shoe_3q_right(lx_a + 3.0, 318.0 + l_cfg[3] + 2.0, s.foot_rx + 1.5, 12.5, l_cfg[4], shoe_col, scale=l_cfg[5]))
    else:
        prims.append(Prim(d=tilted_ellipse_d(lx_a + 4.0, 318.0 + l_cfg[3] - 1.0, s.foot_rx, s.foot_ry, l_cfg[4]), fill=shoe_col, stroke=INK_LIGHT, sw=2.0))

    # Pelvis bridge (jeans waistband!) covering hip seam cleanly
    if use_jeans:
        hw = s.hip_hw - 1.5
        prims.append(Prim(
            d=rounded_rect_d(cx - hw, s.waist_y + 3.0, hw * 2, max(20.0, s.crotch_y - s.waist_y + 4.0), 8.0),
            grad=lin_grad(cx - hw, s.waist_y + 3, cx + hw, s.crotch_y + 6, "#5F7B9D", "#435975"),
            stroke=INK_LIGHT, sw=2.2,
        ))
        prims.append(Prim(d=f"{move(cx + 3, s.waist_y + 5)} {line(cx + 3, s.crotch_y + 2)}", stroke=INK_LIGHT, sw=1.4, opacity=0.58))

    # Front leg (camera-near right side) drawn ON TOP
    rx_h = cx + r_cfg[0]
    rx_k = cx + r_cfg[1]
    rx_a = cx + r_cfg[2]
    ry_a = 318.0 + r_cfg[3] - 4.0
    ry_k = (hip_y + leg_len * 0.45 + ry_a) * 0.5
    prims.extend(_draw_leg_seg(rx_h, hip_y + 12.0, rx_k, ry_k, rx_a, ry_a, w_hip, w_ank, c_hi, c_mid, c_lo, show_cuff=use_jeans))
    if use_jeans:
        prims.extend(draw_shoe_3q_right(rx_a + 3.5, 318.0 + r_cfg[3] + 2.0, s.foot_rx + 1.5, 12.5, r_cfg[4], shoe_col, scale=r_cfg[5]))
    else:
        prims.append(Prim(d=tilted_ellipse_d(rx_a + 4.5, 318.0 + r_cfg[3] - 1.0, s.foot_rx, s.foot_ry, r_cfg[4]), fill=shoe_col, stroke=INK_LIGHT, sw=2.0))

    return SpeciesFit(paths=prims)


def _fit_sip_coffee_pose(s: SpeciesSpec) -> SpeciesFit:
    sx = 128.0 + s.shoulder_hw - 4.0
    sy = s.shoulder_y + 4.0
    elbow_x = sx + 14.0
    elbow_y = sy + 24.0
    cup_x = 128.0 + 25.0
    cup_y = s.chin_y + 18.0
    hi, mid, lo = _sleeve_colors(s)
    prims: list[Prim] = []
    if not s.is_bird:
        sleeve_d = (
            f"{move(sx - 4, sy - 6)} "
            f"{cubic(sx + 14, sy - 2, elbow_x + 16, elbow_y + 8, elbow_x + 6, elbow_y + 18)} "
            f"{cubic(elbow_x - 2, elbow_y + 22, cup_x + 14, cup_y + 16, cup_x + 6, cup_y + 8)} "
            f"{line(cup_x + 8, cup_y - 4)} "
            f"{cubic(cup_x + 10, cup_y + 6, elbow_x + 2, elbow_y + 8, sx - 4, sy + 14)} Z"
        )
        prims.append(Prim(
            d=sleeve_d,
            grad=lin_grad(cup_x, cup_y, elbow_x + 8, elbow_y + 14, hi, mid, lo), stroke=INK_LIGHT, sw=2.2,
        ))
    # Steam curls rising delicately beside chin!
    prims.append(Prim(
        d=f"{move(cup_x - 3, cup_y - 16)} {cubic(cup_x - 6, cup_y - 23, cup_x, cup_y - 28, cup_x - 3, cup_y - 34)} {move(cup_x + 4, cup_y - 18)} {cubic(cup_x + 1, cup_y - 25, cup_x + 7, cup_y - 29, cup_x + 4, cup_y - 35)}",
        stroke=CREAM_HI, sw=2.0, opacity=0.82,
    ))
    # Ceramic mug handle + body + matcha sleeve + coffee top!
    prims.append(Prim(d=f"{move(cup_x + 9, cup_y - 6)} {cubic(cup_x + 16, cup_y - 6, cup_x + 16, cup_y + 4, cup_x + 9, cup_y + 4)}", stroke=INK_LIGHT, sw=2.4))
    prims.append(Prim(
        d=f"{move(cup_x - 10, cup_y - 11)} {line(cup_x + 10, cup_y - 11)} {line(cup_x + 8, cup_y + 8)} {quad(cup_x, cup_y + 11, cup_x - 8, cup_y + 8)} Z",
        grad=lin_grad(cup_x - 10, cup_y - 11, cup_x + 10, cup_y + 9, "#FFFBF4", "#ECE0CF"),
        stroke=INK_LIGHT, sw=2.1, shadow=soft_shadow(0, 2.5, 4, 0.16),
    ))
    prims.append(Prim(d=f"{move(cup_x - 9.4, cup_y - 5)} {line(cup_x + 9.4, cup_y - 5)} {line(cup_x + 8.6, cup_y + 3.5)} {line(cup_x - 8.6, cup_y + 3.5)} Z", fill="#769570", stroke=INK_LIGHT, sw=1.5))
    prims.append(Prim(d=ellipse_d(cup_x, cup_y - 11, 10.0, 2.8), fill="#6C4A38", stroke=INK_LIGHT, sw=1.6))
    # Cute paw fingers hugging RIGHT side of mug!
    prims.append(Prim(d=ellipse_d(cup_x + 8.5, cup_y + 2.0, 6.2, 5.2), fill=s.eff_paw, stroke=INK_LIGHT, sw=1.8))
    return SpeciesFit(paths=prims)


def _fit_reading_book_pose(s: SpeciesSpec) -> SpeciesFit:
    cx = 130.0
    cy = s.chest_y + 6.0
    hi, mid, lo = _sleeve_colors(s)
    prims: list[Prim] = []
    if not s.is_bird:
        for side in (-1, 1):
            sx = 128.0 + side * (s.shoulder_hw - 4.0)
            sy = s.shoulder_y + 4.0
            ex = cx + side * 32.0
            ey = cy + 3.0
            prims.append(Prim(
                d=f"{move(sx - side * 4, sy - 6)} {cubic(sx + side * 12, sy, ex + side * 10, ey - 8, ex + side * 2, ey + 6)} {line(ex - side * 4, ey + 10)} {cubic(sx + side * 2, sy + 20, sx - side * 2, sy + 14, sx - side * 6, sy + 12)} Z",
                grad=lin_grad(sx, sy, ex, ey, hi, mid, lo), stroke=INK_LIGHT, sw=2.1,
            ))
    # Unified 3/4-right tilted open hardcover book!
    prims.append(Prim(
        d=f"{move(cx, cy - 11)} {quad(cx - 17, cy - 17, cx - 29, cy - 10)} {line(cx - 31, cy + 16)} {quad(cx - 17, cy + 10, cx, cy + 16)} {quad(cx + 18, cy + 11, cx + 31, cy + 15)} {line(cx + 29, cy - 11)} {quad(cx + 18, cy - 17, cx, cy - 11)} Z",
        grad=lin_grad(cx - 30, cy - 12, cx + 30, cy + 16, "#7B4E60", "#563242"),
        stroke=INK_LIGHT, sw=2.2, shadow=soft_shadow(0, 3, 4.5, 0.18),
    ))
    prims.append(Prim(
        d=f"{move(cx, cy - 12)} {quad(cx - 13, cy - 18, cx - 25, cy - 12)} {line(cx - 26, cy + 12)} {quad(cx - 13, cy + 7, cx, cy + 12)} {quad(cx + 14, cy + 8, cx + 26, cy + 11)} {line(cx + 25, cy - 13)} {quad(cx + 14, cy - 18, cx, cy - 12)} Z",
        fill="#FFF8EB", stroke=INK_LIGHT, sw=1.8,
    ))
    prims.append(Prim(d=f"{move(cx, cy - 12)} {line(cx, cy + 12)}", stroke=INK_LIGHT, sw=1.6))
    prims.append(Prim(
        d=f"{move(cx - 19, cy - 6)} {line(cx - 5, cy - 6)} {move(cx - 19, cy)} {line(cx - 5, cy)} {move(cx + 6, cy - 6)} {line(cx + 19, cy - 6)} {move(cx + 6, cy)} {line(cx + 19, cy)}",
        stroke="#9C847C", sw=1.3, opacity=0.68,
    ))
    # Cute paws gripping LEFT & RIGHT book edges!
    prims.append(Prim(d=ellipse_d(cx - 28.0, cy + 4.0, 5.8, 6.4), fill=s.eff_paw, stroke=INK_LIGHT, sw=1.8))
    prims.append(Prim(d=ellipse_d(cx + 28.0, cy + 4.0, 5.8, 6.4), fill=s.eff_paw, stroke=INK_LIGHT, sw=1.8))
    return SpeciesFit(paths=prims)


def build_all_pose_parts() -> list[PartDef]:
    parts: list[PartDef] = []
    # Wave frames (pre-baked perspective-reconciled!)
    for pid, name, hdx, hdy, tilt in (
        ("pose_wave_0", "Wave Raise", 10.0, -18.0, -8.0),
        ("pose_wave_1", "Wave Peak", 18.0, -24.0, 14.0),
        ("pose_wave_2", "Wave Swing", 8.0, -26.0, -16.0),
    ):
        fits = {s.species_id: _fit_wave_frame(s, hdx, hdy, tilt) for s in SPECIES_LIST}
        parts.append(PartDef(pid, name, "pose_arms", "torso", (128, 180), fits["red_fox"].paths or [], base_z=57, species_fits=fits))

    # 4-frame coherent 3/4 RIGHT walk stride!
    for frame in range(4):
        fits = {s.species_id: _fit_stride_frame(s, frame) for s in SPECIES_LIST}
        parts.append(PartDef(f"pose_stride_{frame}", f"Stride Frame {frame}", "pose_legs", "hips", (128, 240), fits["red_fox"].paths or [], base_z=39, species_fits=fits))

    # Sip coffee & reading book pre-baked poses (drawn at z=62 cleanly in front of scarf/torso!)
    sip_fits = {s.species_id: _fit_sip_coffee_pose(s) for s in SPECIES_LIST}
    parts.append(PartDef("pose_sip_coffee", "Sip Coffee Pose", "pose_arms", "torso", (128, 180), sip_fits["red_fox"].paths or [], base_z=62, species_fits=sip_fits))

    read_fits = {s.species_id: _fit_reading_book_pose(s) for s in SPECIES_LIST}
    parts.append(PartDef("pose_reading_book", "Reading Book Pose", "pose_arms", "torso", (128, 180), read_fits["red_fox"].paths or [], base_z=62, species_fits=read_fits))

    return parts
