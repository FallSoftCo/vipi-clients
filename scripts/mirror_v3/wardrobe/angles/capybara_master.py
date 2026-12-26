"""Gold-standard Mobbin-grounded multi-angle fits & bare anatomy for #02 Capybara.

Authentic Capybara proportions & gouache craft (parallel pattern to red_fox_master.py):
- Stocky warm cocoa barrel/pear body with soft cream belly oval & rounded rump (no fox tail!)
- Outward-angled plush arms with negative-space gap on FRONT/BACK
- Sculpted near sleeves ON TOP of coat body with cast-shadow separation, elbow fold & cuff strap
- Recessed far sleeve + cuff + chestnut capybara paw genuinely holding coffee_cup
- True 3D-coherent Parisian wool beret across all 4 angles + exact GROUND_Y=318.0 flat soles
- Zero strokes (0), compact 0.1px paths
"""

from __future__ import annotations

from ...geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d
from ...schema import CREAM_HI, Prim, SpeciesFit, lin_grad, rad_grad
from ...species_registry import SpeciesSpec

CAPY_HI = "#B67A56"
CAPY_MID = "#975E40"
CAPY_LO = "#6B3F29"
CAPY_BELLY_HI = "#F3DCC4"
CAPY_BELLY_LO = "#D6B799"

CAPY_PAW_HI = "#6E4332"
CAPY_PAW_MID = "#513023"
CAPY_PAW_LO = "#371F17"
CAPY_PAW_FAR = "#3E241B"

TR_HI = "#EAD3AD"
TR_MID = "#CFAF83"
TR_LO = "#A38155"
TR_DK = "#7A5B37"
TR_BELT = "#B38E60"
TR_SH = "#422731"
HORN_DK = "#4A2E26"
HORN_HI = "#9C7458"


def capybara_paw_prims(
    px: float,
    py: float,
    *,
    bone_id: str,
    facing: str = "3q",
    far: bool = False,
    scale: float = 1.0,
) -> list[Prim]:
    """Rounded dark-chestnut Capybara paw with soft thumb lobe & subtle toe dimples (0 strokes!)."""
    hi = CAPY_PAW_FAR if far else CAPY_PAW_HI
    mid = CAPY_PAW_FAR if far else CAPY_PAW_MID
    lo = "#24140F" if far else CAPY_PAW_LO
    s = scale
    if facing == "back":
        d = (
            f"{move(px - 7.8 * s, py - 4.2 * s)} "
            f"{cubic(px - 10.2 * s, py + 1.8 * s, px - 9.2 * s, py + 8.8 * s, px - 2.0 * s, py + 10.4 * s)} "
            f"{cubic(px + 2.8 * s, py + 11.2 * s, px + 9.2 * s, py + 9.0 * s, px + 9.0 * s, py + 1.8 * s)} "
            f"{cubic(px + 9.0 * s, py - 1.8 * s, px + 6.4 * s, py - 4.4 * s, px + 5.6 * s, py - 4.4 * s)} Z"
        )
        return [
            Prim(d=d, grad=lin_grad(px - 9 * s, py - 4 * s, px + 9 * s, py + 10 * s, hi, mid, lo), bone_id=bone_id),
            Prim(d=ellipse_d(px - 2.4 * s, py + 1.2 * s, 3.0 * s, 3.8 * s), fill=CREAM_HI, opacity=0.09 if far else 0.14, bone_id=bone_id),
        ]
    d = (
        f"{move(px - 7.2 * s, py - 4.6 * s)} "
        f"{cubic(px - 9.8 * s, py + 2.0 * s, px - 6.4 * s, py + 9.4 * s, px + 1.6 * s, py + 10.4 * s)} "
        f"{cubic(px + 8.2 * s, py + 10.8 * s, px + 10.8 * s, py + 6.4 * s, px + 10.2 * s, py + 1.6 * s)} "
        f"{cubic(px + 12.8 * s, py + 0.4 * s, px + 12.0 * s, py - 4.2 * s, px + 7.6 * s, py - 3.8 * s)} "
        f"{line(px + 6.2 * s, py - 4.6 * s)} Z"
    )
    return [
        Prim(d=d, grad=lin_grad(px - 8 * s, py - 4 * s, px + 12 * s, py + 10 * s, hi, mid, lo), bone_id=bone_id),
        Prim(d=ellipse_d(px - 1.4 * s, py + 1.6 * s, 3.6 * s, 4.2 * s), fill=CREAM_HI, opacity=0.10 if far else 0.16, bone_id=bone_id),
        Prim(d=ellipse_d(px + 4.8 * s, py + 7.8 * s, 1.0 * s, 2.3 * s), fill="#1D100C", opacity=0.52, bone_id=bone_id),
    ]


def capybara_bare_torso(s: SpeciesSpec, ang: str) -> list[Prim]:
    """Plush warm cocoa barrel-pear Capybara body with soft cream belly & subtle rump contour."""
    cx, ny, wy, cy = 128.0, s.neck_y, s.waist_y, s.crotch_y + 7.0
    if ang == "prof":
        body = (
            f"{move(110, ny)} {cubic(94, ny + 14, 88, wy, 95, cy - 10)} "
            f"{cubic(99, cy + 8, 138, cy + 10, 157, cy - 10)} "
            f"{cubic(168, wy + 8, 163, ny + 18, 145, ny)} Z"
        )
        belly = (
            f"{move(134, ny + 6)} {cubic(156, ny + 18, 165, wy + 2, 156, cy - 12)} "
            f"{cubic(147, cy - 5, 137, wy + 10, 134, ny + 6)} Z"
        )
        # Cute subtle capybara rounded rump shading tucked cleanly inside body contour (no fox tail!)
        rump = f"{move(99, wy + 12)} {cubic(92, wy + 20, 94, cy - 8, 102, cy - 8)} {quad(104, wy + 18, 99, wy + 12)} Z"
        return [
            Prim(d=body, grad=lin_grad(90, ny, 165, cy, CAPY_HI, CAPY_MID, CAPY_LO)),
            Prim(d=rump, fill=CAPY_LO, opacity=0.22),
            Prim(d=belly, grad=lin_grad(134, ny + 6, 163, cy - 10, CAPY_BELLY_HI, CAPY_BELLY_LO)),
            Prim(d=f"{move(110, ny)} {quad(128, ny + 14, 145, ny)} Z", fill=TR_SH, opacity=0.22),
        ]
    if ang == "3q":
        body = (
            f"{move(cx - 22, ny)} {cubic(cx - 38, ny + 12, cx - 44, wy + 4, cx - 39, cy - 8)} "
            f"{cubic(cx - 34, cy + 9, cx + 32, cy + 10, cx + 39, cy - 8)} "
            f"{cubic(cx + 45, wy + 4, cx + 39, ny + 14, cx + 22, ny)} Z"
        )
        belly = (
            f"{move(cx - 5, ny + 6)} {cubic(cx + 22, ny + 14, cx + 34, wy + 6, cx + 26, cy - 8)} "
            f"{cubic(cx + 12, cy + 2, cx - 10, cy - 2, cx - 14, wy + 2)} "
            f"{cubic(cx - 15, ny + 22, cx - 11, ny + 12, cx - 5, ny + 6)} Z"
        )
        return [
            Prim(d=body, grad=lin_grad(cx - 43, ny, cx + 43, cy, CAPY_HI, CAPY_MID, CAPY_LO)),
            Prim(d=belly, grad=lin_grad(cx - 11, ny + 6, cx + 29, cy - 4, CAPY_BELLY_HI, CAPY_BELLY_LO)),
            Prim(d=f"{move(cx - 21, ny)} {quad(cx + 3, ny + 14, cx + 22, ny)} Z", fill=TR_SH, opacity=0.22),
        ]
    # FRONT & BACK barrel-pear cocoa torso
    body = (
        f"{move(cx - 23, ny)} {cubic(cx - 38, ny + 12, cx - 44, wy + 6, cx - 40, cy - 8)} "
        f"{cubic(cx - 34, cy + 9, cx + 34, cy + 9, cx + 40, cy - 8)} "
        f"{cubic(cx + 44, wy + 6, cx + 38, ny + 12, cx + 23, ny)} Z"
    )
    prims = [
        Prim(d=body, grad=lin_grad(cx - 42, ny, cx + 42, cy, CAPY_HI, CAPY_MID, CAPY_LO)),
    ]
    if ang == "front":
        prims.append(Prim(
            d=f"{move(cx - 16, ny + 6)} {cubic(cx - 28, ny + 24, cx - 28, cy - 16, cx, cy - 2)} {cubic(cx + 28, cy - 16, cx + 28, ny + 24, cx + 16, ny + 6)} Z",
            grad=lin_grad(cx - 24, ny + 6, cx + 24, cy - 2, CAPY_BELLY_HI, CAPY_BELLY_LO),
        ))
    else:
        # Soft subtle rounded rear rump contour & warm top-left shoulder highlight
        prims.append(Prim(d=ellipse_d(cx - 12, wy - 6, 15, 22), fill=CAPY_HI, opacity=0.22))
        prims.append(Prim(d=ellipse_d(cx, cy - 10, 12, 9), fill=CAPY_LO, opacity=0.26))
    prims.append(Prim(d=f"{move(cx - 22, ny)} {quad(cx, ny + 14, cx + 22, ny)} Z", fill=TR_SH, opacity=0.20))
    return prims


def capybara_bare_legs_and_feet(s: SpeciesSpec, ang: str) -> list[Prim]:
    """Sturdy cocoa Capybara legs + dark-chestnut stubby feet locked flat onto GROUND_Y=318."""
    cx = 128.0
    if ang == "3q":
        pairs = ((cx - 15.0, 318.0, True), (cx + 14.5, 318.0, False))
    elif ang == "prof":
        pairs = ((119.0, 318.0, True), (136.0, 318.0, False))
    else:
        pairs = ((cx - 17.5, 318.0, False), (cx + 17.5, 318.0, False))
    out: list[Prim] = []
    for lx, sy, is_far in pairs:
        f_hi = CAPY_LO if is_far else CAPY_HI
        f_mid = CAPY_LO if is_far else CAPY_MID
        foot = CAPY_PAW_FAR if is_far else CAPY_PAW_MID
        leg_d = (
            f"{move(lx - 12.8, 242)} {cubic(lx - 13.8, 268, lx - 11.2, 290, lx - 9.8, sy - 8)} "
            f"{line(lx + 9.8, sy - 8)} {cubic(lx + 11.2, 290, lx + 13.8, 268, lx + 12.8, 242)} Z"
        )
        out.append(Prim(d=leg_d, grad=lin_grad(lx - 12, 242, lx + 12, sy - 8, f_hi, f_mid, CAPY_LO), bone_id="hips"))
        if ang in ("3q", "prof"):
            ft_d = (
                f"{move(lx - 10.5, sy)} {line(lx - 9.8, sy - 11.2)} "
                f"{cubic(lx - 2, sy - 13.2, lx + 16.5, sy - 10.2, lx + 18.0, sy)} Z"
            )
            out.append(Prim(d=ft_d, fill=foot, bone_id="hips"))
            out.append(Prim(d=rounded_rect_d(lx - 10.5, sy - 2.3, 28.5, 2.3, 1.0), fill="#1F120E", opacity=0.46, bone_id="hips"))
        else:
            out.append(Prim(d=rounded_rect_d(lx - 11.2, sy - 11.5, 22.4, 11.5, 5.4), fill=foot, bone_id="hips"))
    return out


def capybara_bare_arms(s: SpeciesSpec, ang: str) -> list[Prim]:
    """Outward-flared plush cocoa Capybara arms with clear negative space & dark chestnut paws."""
    ny, sy = s.neck_y, s.shoulder_y + 4.0
    if ang == "3q":
        far = [
            Prim(d=f"{move(152, ny + 8)} {cubic(168, ny + 15, 176, sy + 26, 175, sy + 43)} {line(161, sy + 45)} {cubic(160, sy + 29, 156, sy + 18, 152, ny + 8)} Z", fill=CAPY_LO, bone_id="arm_r"),
            *capybara_paw_prims(168.5, sy + 46.5, bone_id="arm_r", facing="3q", far=True, scale=0.86),
        ]
        near = [
            Prim(d=f"{move(104, ny + 7)} {cubic(85, ny + 12, 74, sy + 26, 78, sy + 44)} {cubic(80, sy + 53, 88, sy + 58, 98, sy + 60)} {line(115, sy + 56)} {cubic(106, sy + 44, 103, sy + 30, 104, ny + 7)} Z", grad=lin_grad(76, ny + 7, 115, sy + 60, CAPY_HI, CAPY_MID, CAPY_LO), bone_id="arm_l"),
            *capybara_paw_prims(105.5, sy + 61.0, bone_id="arm_l", facing="3q", scale=0.96),
        ]
        return far + near
    if ang == "prof":
        return [
            Prim(d=f"{move(116, ny + 8)} {cubic(100, ny + 13, 94, sy + 27, 101, sy + 43)} {cubic(107, sy + 53, 126, sy + 57, 148, sy + 53)} {line(147, sy + 37)} {cubic(132, sy + 37, 126, sy + 31, 127, ny + 16)} Z", grad=lin_grad(96, ny + 8, 148, sy + 55, CAPY_HI, CAPY_MID, CAPY_LO), bone_id="arm_l"),
            *capybara_paw_prims(154.0, sy + 44.5, bone_id="arm_l", facing="3q", scale=0.94),
        ]
    # FRONT & BACK outward-angled arms breaking the barrel silhouette with clear air gap!
    out: list[Prim] = []
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        sx = 128.0 + side * 27.0
        wx = 128.0 + side * 49.5
        wy = sy + 48.0
        d = (
            f"{move(sx, ny + 8)} {cubic(sx + side * 16, ny + 12, wx + side * 7, sy + 22, wx + side * 7, wy)} "
            f"{line(wx - side * 9, wy)} {cubic(wx - side * 7, sy + 28, sx - side * 2, sy + 18, sx, ny + 8)} Z"
        )
        out.append(Prim(d=d, grad=lin_grad(sx - 9, ny + 8, wx + 9, wy, CAPY_HI if side < 0 else CAPY_MID, CAPY_MID, CAPY_LO), bone_id=bid))
        out.extend(capybara_paw_prims(wx - side * 1.0, wy + 4.5, bone_id=bid, facing="back" if ang == "back" else "3q", scale=0.92))
    return out


def _trench_sleeve_3q_near(ny: float, sy: float) -> list[Prim]:
    cast_sh = (
        f"{move(88.0, ny + 14.0)} {cubic(81.0, sy + 22.0, 86.0, sy + 45.0, 100.0, sy + 64.0)} "
        f"{line(124.0, sy + 61.0)} {cubic(117.0, sy + 44.0, 116.0, sy + 22.0, 113.0, ny + 16.0)} Z"
    )
    sleeve_d = (
        f"{move(105.0, ny + 4.0)} {cubic(85.0, ny + 9.0, 74.5, sy + 22.0, 77.5, sy + 40.0)} "
        f"{cubic(79.5, sy + 51.0, 87.5, sy + 58.0, 98.5, sy + 61.5)} {line(119.5, sy + 57.5)} "
        f"{cubic(113.5, sy + 45.0, 111.0, sy + 32.0, 110.5, sy + 20.0)} {cubic(110.0, ny + 14.0, 110.0, ny + 6.5, 105.0, ny + 4.0)} Z"
    )
    hi_plane = (
        f"{move(100.5, ny + 8.0)} {cubic(87.0, ny + 12.0, 79.5, sy + 24.0, 81.5, sy + 40.0)} "
        f"{quad(85.5, sy + 51.0, 91.5, sy + 53.5)} {cubic(88.5, sy + 39.0, 91.0, sy + 23.0, 100.5, ny + 8.0)} Z"
    )
    fold = f"{move(99.0, sy + 28.0)} {quad(110.0, sy + 31.5, 111.5, sy + 35.0)} {quad(104.0, sy + 34.0, 99.0, sy + 28.0)} Z"
    return [
        Prim(d=cast_sh, fill=TR_SH, opacity=0.22, bone_id="arm_l"),
        Prim(d=sleeve_d, grad=lin_grad(77.0, ny + 5.0, 120.0, sy + 60.0, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=hi_plane, fill=CREAM_HI, opacity=0.24, bone_id="arm_l"),
        Prim(d=fold, fill=TR_DK, opacity=0.38, bone_id="arm_l"),
        Prim(d=rounded_rect_d(96.8, sy + 50.8, 22.8, 9.4, 3.8), grad=lin_grad(96.8, sy + 50.8, 120.0, sy + 60.0, TR_MID, TR_LO, TR_DK), bone_id="arm_l"),
        Prim(d=rounded_rect_d(95.8, sy + 47.8, 17.2, 4.4, 2.0), fill=TR_BELT, bone_id="arm_l"),
        Prim(d=ellipse_d(110.0, sy + 50.0, 2.1, 2.1), fill=HORN_DK, bone_id="arm_l"),
        Prim(d=ellipse_d(109.4, sy + 49.4, 0.75, 0.7), fill=HORN_HI, bone_id="arm_l"),
        Prim(d=ellipse_d(110.0, sy + 65.5, 10.2, 7.8), fill=TR_SH, opacity=0.20, bone_id="arm_l"),
        *capybara_paw_prims(108.5, sy + 62.5, bone_id="arm_l", facing="3q", scale=0.98),
    ]


def _trench_sleeve_3q_far(ny: float, sy: float) -> list[Prim]:
    far_sl = (
        f"{move(150.0, ny + 7.0)} {cubic(166.0, ny + 14.0, 177.5, sy + 22.0, 178.5, sy + 36.0)} "
        f"{quad(179.0, sy + 45.0, 173.5, sy + 49.5)} {line(159.0, sy + 47.5)} "
        f"{cubic(158.0, sy + 32.0, 154.0, sy + 19.0, 150.0, ny + 7.0)} Z"
    )
    return [
        Prim(d=far_sl, grad=lin_grad(152.0, ny + 7.0, 178.0, sy + 49.0, TR_MID, TR_LO, "#684B2C"), bone_id="arm_r"),
        Prim(d=rounded_rect_d(159.0, sy + 42.2, 17.5, 7.4, 3.0), fill="#5E4326", bone_id="arm_r"),
        Prim(d=rounded_rect_d(160.2, sy + 39.4, 13.0, 3.6, 1.6), fill=TR_BELT, bone_id="arm_r"),
        *capybara_paw_prims(168.5, sy + 50.5, bone_id="arm_r", facing="3q", far=True, scale=0.88),
    ]


def _trench_sleeve_prof_near(ny: float, sy: float) -> list[Prim]:
    cast_sh = (
        f"{move(111.0, ny + 12.0)} {cubic(100.0, sy + 20.0, 106.0, sy + 43.0, 128.0, sy + 57.0)} "
        f"{line(161.0, sy + 54.0)} {cubic(147.0, sy + 39.0, 137.0, sy + 22.0, 133.0, ny + 14.0)} Z"
    )
    sleeve_d = (
        f"{move(116.0, ny + 5.0)} {cubic(99.0, ny + 9.0, 93.0, sy + 23.0, 100.0, sy + 39.0)} "
        f"{cubic(105.0, sy + 51.0, 124.0, sy + 56.0, 149.0, sy + 53.5)} {line(148.5, sy + 36.5)} "
        f"{cubic(133.0, sy + 36.0, 127.0, sy + 30.0, 128.0, sy + 18.0)} {cubic(129.0, ny + 11.0, 125.0, ny + 6.0, 116.0, ny + 5.0)} Z"
    )
    hi_plane = (
        f"{move(114.0, ny + 8.0)} {cubic(102.5, ny + 12.0, 98.5, sy + 25.0, 103.5, sy + 38.0)} "
        f"{quad(108.0, sy + 44.0, 115.0, sy + 42.5)} {cubic(109.5, sy + 30.0, 110.5, sy + 17.0, 114.0, ny + 8.0)} Z"
    )
    fold = f"{move(116.0, sy + 30.0)} {quad(126.0, sy + 34.5, 131.0, sy + 38.5)} {quad(120.5, sy + 38.0, 116.0, sy + 30.0)} Z"
    return [
        Prim(d=cast_sh, fill=TR_SH, opacity=0.22, bone_id="arm_l"),
        Prim(d=sleeve_d, grad=lin_grad(96.0, ny + 5.0, 150.0, sy + 55.0, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=hi_plane, fill=CREAM_HI, opacity=0.24, bone_id="arm_l"),
        Prim(d=fold, fill=TR_DK, opacity=0.40, bone_id="arm_l"),
        Prim(d=rounded_rect_d(142.0, sy + 35.5, 9.6, 20.6, 3.6), grad=lin_grad(142.0, sy + 35.5, 152.0, sy + 56.0, TR_MID, TR_LO, TR_DK), bone_id="arm_l"),
        Prim(d=rounded_rect_d(137.2, sy + 37.0, 4.8, 16.5, 1.8), fill=TR_BELT, bone_id="arm_l"),
        Prim(d=ellipse_d(139.6, sy + 47.8, 2.0, 2.0), fill=HORN_DK, bone_id="arm_l"),
        Prim(d=ellipse_d(139.0, sy + 47.2, 0.7, 0.65), fill=HORN_HI, bone_id="arm_l"),
        *capybara_paw_prims(156.5, sy + 44.0, bone_id="arm_l", facing="3q", scale=0.95),
    ]


def _trench_sleeves_back(s: SpeciesSpec, ny: float, sy: float) -> list[Prim]:
    out: list[Prim] = []
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        sx = 128.0 + side * 28.0
        wx = 128.0 + side * 50.0
        wy = sy + 49.0
        sl_d = (
            f"{move(sx - side * 4.5, ny + 4.5)} "
            f"{cubic(sx + side * 16.0, ny + 8.0, wx + side * 11.5, sy + 20.0, wx + side * 10.0, wy)} "
            f"{line(wx - side * 10.0, wy)} "
            f"{cubic(wx - side * 8.0, sy + 26.0, sx - side * 2.5, sy + 16.0, sx - side * 4.5, ny + 4.5)} Z"
        )
        g_hi, g_mid, g_lo = (TR_HI, TR_MID, TR_LO) if side < 0 else (TR_MID, TR_LO, TR_DK)
        out.extend([
            Prim(d=sl_d, grad=lin_grad(sx - 11, ny + 4, wx + 11, wy, g_hi, g_mid, g_lo), bone_id=bid),
            Prim(d=rounded_rect_d(wx - 10.4, wy - 7.8, 20.8, 8.4, 3.2), fill=TR_DK, bone_id=bid),
            Prim(d=rounded_rect_d(wx - 8.8, wy - 11.0, 13.4, 4.0, 1.8), fill=TR_BELT, bone_id="arm_l" if side < 0 else "arm_r"),
            Prim(d=ellipse_d(wx + side * 2.2, wy - 8.9, 1.8, 1.8), fill=HORN_DK, bone_id=bid),
            *capybara_paw_prims(wx, wy + 5.0, bone_id=bid, facing="back", scale=0.92),
        ])
    return out


def capybara_trench_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    """Stocky barrel A-line editorial trench coat tailored for #02 Capybara across 3Q / PROF / BACK."""
    cx = 128.0
    ny = s.neck_y + (1.0 if ang != "back" else 0.0)
    sy = s.shoulder_y + 4.0
    wy = s.waist_y - 3.0
    hem_y = 274.0

    if ang == "3q":
        coat_d = (
            f"{move(cx - 22.0, ny + 1.5)} {cubic(cx - 35.0, ny + 6.0, cx - 39.0, wy - 10.0, cx - 38.0, wy + 4.0)} "
            f"{cubic(cx - 43.0, wy + 22.0, cx - 49.0, hem_y - 14.0, cx - 47.0, hem_y)} "
            f"{quad(cx + 6.0, hem_y + 9.0, cx + 44.5, hem_y - 1.5)} "
            f"{cubic(cx + 49.0, hem_y - 22.0, cx + 43.0, wy + 18.0, cx + 38.0, wy + 2.0)} "
            f"{cubic(cx + 40.0, wy - 14.0, cx + 34.0, ny + 6.0, cx + 20.5, ny + 1.5)} Z"
        )
        right_sh = (
            f"{move(cx + 22.0, ny + 16.0)} {cubic(cx + 35.0, wy - 8.0, cx + 42.0, hem_y - 24.0, cx + 43.0, hem_y - 2.0)} "
            f"{line(cx + 28.0, hem_y + 3.0)} {cubic(cx + 28.0, hem_y - 26.0, cx + 24.0, wy + 4.0, cx + 22.0, ny + 16.0)} Z"
        )
        return SpeciesFit(paths=[
            *_trench_sleeve_3q_far(ny, sy),
            Prim(d=coat_d, grad=lin_grad(cx - 48, ny, cx + 48, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
            Prim(d=right_sh, fill=TR_SH, opacity=0.16, bone_id="torso"),
            Prim(d=f"{move(cx - 21, ny)} {quad(cx + 4, ny + 15, cx + 22, ny)} Z", fill=TR_SH, opacity=0.22, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 4.5, ny + 10.0, 12.0, hem_y - ny - 7.0, 2.0), fill="#4D7A6C", bone_id="torso"),
            Prim(d=f"{move(cx - 12, ny + 2)} {line(cx - 2, ny + 28)} {line(cx + 6, ny + 34)} {line(cx + 6, ny + 11)} Z", fill="#F0DBB8", bone_id="torso"),
            Prim(d=f"{move(cx + 21, ny + 2)} {line(cx + 23, ny + 28)} {line(cx + 16, ny + 34)} {line(cx + 16, ny + 11)} Z", fill="#D6B98C", bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 37.5, wy + 5.8, 75.5, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 38.5, wy, 77.5, 8.8, 3.8), fill=TR_BELT, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 3.5, wy - 1.4, 11.4, 11.6, 3.2), fill="#D8BA8E", bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 6.2, wy + 1.4, 6.0, 6.0, 1.4), fill=TR_BELT, bone_id="torso"),
            Prim(d=" ".join(ellipse_d(bx, by, 2.7, 2.7) for bx in (cx - 1.5, cx + 22.0) for by in (wy + 17.5, wy + 33.5)), fill=HORN_DK, bone_id="torso"),
            Prim(d=" ".join(ellipse_d(bx - 0.7, by - 0.7, 0.9, 0.85) for bx in (cx - 1.5, cx + 22.0) for by in (wy + 17.5, wy + 33.5)), fill=HORN_HI, bone_id="torso"),
            Prim(d=f"{move(cx - 46, hem_y - 3)} {quad(cx + 5, hem_y + 4, cx + 43, hem_y - 3)} {line(cx + 43, hem_y + 1)} {quad(cx + 5, hem_y + 9, cx - 46, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
            *_trench_sleeve_3q_near(ny, sy),
        ])

    if ang == "prof":
        coat_d = (
            f"{move(110.0, ny + 1.5)} {cubic(92.0, ny + 7.0, 89.0, wy - 8.0, 93.0, wy + 4.0)} "
            f"{cubic(85.0, wy + 24.0, 82.0, hem_y - 14.0, 86.0, hem_y)} "
            f"{quad(128.0, hem_y + 8.0, 168.0, hem_y - 1.0)} "
            f"{cubic(172.0, hem_y - 20.0, 168.0, wy + 18.0, 160.5, wy + 2.0)} "
            f"{cubic(164.0, wy - 16.0, 158.0, ny + 14.0, 144.0, ny + 1.5)} Z"
        )
        return SpeciesFit(paths=[
            Prim(d=coat_d, grad=lin_grad(84.0, ny, 171.0, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
            Prim(d=f"{move(110, ny)} {quad(128, ny + 14, 145, ny)} Z", fill=TR_SH, opacity=0.22, bone_id="torso"),
            Prim(d=f"{move(146, ny + 1)} {line(156, ny + 1)} {line(161, ny + 26)} {line(150, ny + 27)} Z", fill="#4D7A6C", bone_id="torso"),
            Prim(d=f"{move(134, ny + 2)} {line(149, ny + 2)} {line(159, ny + 28)} {line(143, ny + 34)} Z", fill="#F0DBB8", bone_id="torso"),
            Prim(d=rounded_rect_d(91.5, wy + 5.6, 69.0, 3.6, 1.5), fill=TR_SH, opacity=0.20, bone_id="torso"),
            Prim(d=rounded_rect_d(91.0, wy, 69.5, 8.4, 3.6), fill=TR_BELT, bone_id="torso"),
            Prim(d=rounded_rect_d(148.0, wy - 1.2, 10.2, 11.0, 3.0), fill="#D8BA8E", bone_id="torso"),
            Prim(d=rounded_rect_d(133.0, wy + 19.0, 22.0, 5.4, 2.2), fill=TR_DK, opacity=0.68, bone_id="torso"),
            Prim(d=f"{move(86, hem_y - 3)} {quad(128, hem_y + 4, 166, hem_y - 3)} {line(166, hem_y + 1)} {quad(128, hem_y + 8, 86, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
            *_trench_sleeve_prof_near(ny, sy),
        ])

    # BACK tailored barrel A-line trench coat
    coat_d = (
        f"{move(cx - 24.0, ny)} {cubic(cx - 37.0, ny + 6.0, cx - 39.0, wy - 10.0, cx - 38.0, wy + 4.0)} "
        f"{cubic(cx - 44.0, wy + 22.0, cx - 49.0, hem_y - 16.0, cx - 46.5, hem_y)} "
        f"{quad(cx, hem_y + 8.0, cx + 46.5, hem_y)} "
        f"{cubic(cx + 49.0, hem_y - 16.0, cx + 44.0, wy + 22.0, cx + 38.0, wy + 4.0)} "
        f"{cubic(cx + 39.0, wy - 10.0, cx + 37.0, ny + 6.0, cx + 24.0, ny)} Z"
    )
    return SpeciesFit(paths=[
        Prim(d=coat_d, grad=lin_grad(cx - 47, ny, cx + 47, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
        *_trench_sleeves_back(s, ny, sy),
        Prim(d=f"{move(cx - 36, ny + 22)} {quad(cx, ny + 38, cx + 36, ny + 22)} {line(cx + 34, ny + 27)} {quad(cx, ny + 43, cx - 34, ny + 27)} Z", fill=TR_SH, opacity=0.18, bone_id="torso"),
        Prim(d=f"{move(cx - 36, ny + 2)} {quad(cx, ny + 18, cx + 36, ny + 2)} {line(cx + 36, ny + 23)} {quad(cx, ny + 38, cx - 36, ny + 23)} Z", grad=lin_grad(cx - 36, ny + 2, cx + 36, ny + 36, "#F0DAB5", TR_MID), bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 1.5, hem_y - 34, 3.0, 35, 1.2), fill=TR_DK, opacity=0.55, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 37.5, wy + 5.8, 75.0, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 39.0, wy, 78.0, 8.8, 3.8), fill=TR_BELT, bone_id="torso"),
        Prim(d=f"{move(cx - 4.8, wy + 5.0)} {line(cx - 14.0, wy + 25.0)} {line(cx - 6.0, wy + 27.0)} {line(cx + 0.5, wy + 6.0)} Z", fill=TR_LO, bone_id="torso"),
        Prim(d=f"{move(cx + 4.8, wy + 5.0)} {line(cx + 14.5, wy + 25.0)} {line(cx + 6.5, wy + 27.0)} {line(cx - 0.5, wy + 6.0)} Z", fill=TR_DK, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 5.6, wy - 0.8, 11.2, 10.0, 3.4), fill="#C9A87C", bone_id="torso"),
        Prim(d=f"{move(cx - 32, ny + 8)} {quad(cx - 13, ny + 14, cx - 2, ny + 16)} {quad(cx - 16, ny + 18, cx - 32, ny + 13)} Z", fill=CREAM_HI, opacity=0.22, bone_id="torso"),
    ])


def capybara_coffee_cup_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    """Warm ceramic mug genuinely HELD inside Capybara's chestnut paw."""
    if ang == "back":
        return SpeciesFit(hidden=True)
    sy = s.shoulder_y + 4.0
    cx, cy = (162.5, sy + 40.5) if ang == "prof" else (171.2, sy + 45.2)
    return SpeciesFit(paths=[
        Prim(d=f"{move(cx - 7.5, cy - 7.5)} {cubic(cx - 14.5, cy - 6.5, cx - 14.5, cy + 5.5, cx - 6.8, cy + 6.2)} {line(cx - 6.8, cy + 3.2)} {cubic(cx - 10.6, cy + 2.4, cx - 10.6, cy - 3.6, cx - 6.8, cy - 4.4)} Z", fill="#C9B79F", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 8.2, cy - 9.8, 16.4, 18.6, 4.2), grad=lin_grad(cx - 8, cy - 10, cx + 8, cy + 9, CREAM_HI, "#F5EADC", "#C9B79F"), bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 8.6, cy - 3.8, 17.2, 8.0, 1.6), fill="#4D7A6C", bone_id="torso"),
        Prim(d=ellipse_d(cx, cy - 9.8, 8.2, 2.7), fill="#6B3F28", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 6.2, cy - 7.8, 2.8, 12.6, 1.2), fill=CREAM_HI, opacity=0.45, bone_id="torso"),
        Prim(d=ellipse_d(cx - 5.4, cy - 0.6, 5.0, 3.7), fill=CAPY_PAW_MID, bone_id="torso"),
        Prim(d=ellipse_d(cx + 0.8, cy + 1.9, 3.5, 2.3), fill=CAPY_PAW_HI, bone_id="torso"),
        Prim(d=ellipse_d(cx - 0.2, cy + 4.5, 2.9, 2.0), fill=CAPY_PAW_MID, bone_id="torso"),
        Prim(d=f"{move(cx - 2.0, cy - 14.5)} {quad(cx - 5.5, cy - 22.0, cx - 0.5, cy - 28.5)} {quad(cx - 2.0, cy - 21.5, cx + 1.0, cy - 14.5)} Z", fill=CREAM_HI, opacity=0.68, bone_id="torso"),
        Prim(d=f"{move(cx + 2.6, cy - 13.5)} {quad(cx + 6.2, cy - 19.0, cx + 3.0, cy - 24.5)} {quad(cx + 3.4, cy - 18.8, cx + 0.8, cy - 13.5)} Z", fill=CREAM_HI, opacity=0.46, bone_id="torso"),
    ])


def capybara_front_trench_fit(s: SpeciesSpec) -> SpeciesFit:
    """Outward-flared barrel A-line FRONT trench with negative-space arm gaps & held mug sleeve."""
    cx, ny, sy, wy, hem_y = 128.0, s.neck_y, s.shoulder_y + 4.0, s.waist_y - 3.0, 274.0
    coat_d = (
        f"{move(cx - 24, ny)} {cubic(cx - 37, ny + 6, cx - 40, wy - 10, cx - 39, wy + 4)} "
        f"{cubic(cx - 44, wy + 24, cx - 49, hem_y - 14, cx - 46, hem_y)} "
        f"{quad(cx, hem_y + 8, cx + 46, hem_y)} "
        f"{cubic(cx + 49, hem_y - 14, cx + 44, wy + 24, cx + 39, wy + 4)} "
        f"{cubic(cx + 40, wy - 10, cx + 37, ny + 6, cx + 24, ny)} Z"
    )
    sl_l = (
        f"{move(cx - 27, ny + 4)} {cubic(cx - 45, ny + 10, cx - 55, sy + 24, cx - 54, sy + 47)} "
        f"{line(cx - 39, sy + 48)} {cubic(cx - 38, sy + 30, cx - 33, sy + 18, cx - 27, ny + 4)} Z"
    )
    sl_r = (
        f"{move(cx + 27, ny + 4)} {cubic(cx + 46, ny + 10, cx + 59, sy + 20, cx + 60, sy + 41)} "
        f"{line(cx + 45, sy + 45)} {cubic(cx + 43, sy + 28, cx + 35, sy + 18, cx + 27, ny + 4)} Z"
    )
    return SpeciesFit(paths=[
        Prim(d=sl_l, grad=lin_grad(cx - 55, ny + 4, cx - 27, sy + 48, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=rounded_rect_d(cx - 55.5, sy + 42.0, 18.2, 7.8, 3.0), fill=TR_DK, bone_id="arm_l"),
        Prim(d=rounded_rect_d(cx - 54.0, sy + 39.2, 12.6, 3.8, 1.6), fill=TR_BELT, bone_id="arm_l"),
        *capybara_paw_prims(cx - 46.5, sy + 53.0, bone_id="arm_l", facing="back", scale=0.92),
        Prim(d=sl_r, grad=lin_grad(cx + 27, ny + 4, cx + 60, sy + 45, TR_MID, TR_LO, TR_DK), bone_id="arm_r"),
        Prim(d=rounded_rect_d(cx + 43.5, sy + 37.0, 18.2, 7.8, 3.0), fill=TR_DK, bone_id="arm_r"),
        Prim(d=rounded_rect_d(cx + 45.0, sy + 34.2, 12.6, 3.8, 1.6), fill=TR_BELT, bone_id="arm_r"),
        *capybara_paw_prims(cx + 53.0, sy + 48.0, bone_id="arm_r", facing="3q", scale=0.92),
        Prim(d=coat_d, grad=lin_grad(cx - 47, ny, cx + 47, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
        Prim(d=f"{move(cx - 22, ny)} {quad(cx, ny + 14, cx + 22, ny)} Z", fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 6.0, ny + 12, 12.0, hem_y - ny - 9, 2.0), fill="#4D7A6C", bone_id="torso"),
        Prim(d=f"{move(cx - 22, ny + 1)} {line(cx - 12, ny + 30)} {line(cx - 4.5, ny + 35)} {line(cx - 4.5, ny + 11)} Z", fill="#F0DBB8", bone_id="torso"),
        Prim(d=f"{move(cx + 22, ny + 1)} {line(cx + 12, ny + 30)} {line(cx + 4.5, ny + 35)} {line(cx + 4.5, ny + 11)} Z", fill="#D6B98C", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 38.0, wy + 5.8, 76.0, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 39.0, wy, 78.0, 8.8, 3.8), fill=TR_BELT, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 6.2, wy - 1.4, 12.4, 11.6, 3.2), fill="#D8BA8E", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 3.2, wy + 1.4, 6.4, 6.0, 1.4), fill=TR_BELT, bone_id="torso"),
        Prim(d=" ".join(ellipse_d(bx, by, 2.7, 2.7) for bx in (cx - 14.5, cx + 14.5) for by in (wy + 17.5, wy + 33.5)), fill=HORN_DK, bone_id="torso"),
        Prim(d=" ".join(ellipse_d(bx - 0.7, by - 0.7, 0.9, 0.85) for bx in (cx - 14.5, cx + 14.5) for by in (wy + 17.5, wy + 33.5)), fill=HORN_HI, bone_id="torso"),
        Prim(d=f"{move(cx - 45, hem_y - 3)} {quad(cx, hem_y + 4, cx + 45, hem_y - 3)} {line(cx + 45, hem_y + 1)} {quad(cx, hem_y + 9, cx - 45, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
    ])


def capybara_beret_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    """True 3D full-width Parisian wool beret tailored for #02 Capybara's broad flat crown!

    - FRONT (0°):   z_offset=-88 (effZ=62) -> head (60) < beret (62) < both small round ears (63)
    - 3/4 R (45°):  z_offset=-88 (effZ=62) -> far ear (59) < head (60) < beret (62) < near ear (63)
    - PROFILE (90°):z_offset=-88 (effZ=62) -> far ear (59) < head (60) < beret (62) < near ear (63)
    - BACK (180°):  z_offset=0   (effZ=150) -> beret (150) > head (60) > both rear ears (59)
    Also completely covers bare Capybara's little golden yuzu orange when worn!
    """
    cx = 128.0
    if ang == "front":
        band_d = f"{move(cx - 34.0, 82.5)} {quad(cx, 75.5, cx + 34.0, 79.0)} {line(cx + 33.0, 84.4)} {quad(cx, 81.2, cx - 33.0, 87.8)} Z"
        sh_d = f"{move(cx - 33.0, 87.8)} {quad(cx, 81.2, cx + 33.0, 84.4)} {quad(cx, 85.0, cx - 33.0, 91.2)} Z"
        dome_d = (
            f"{move(cx - 35.0, 82.5)} {cubic(cx - 46.0, 69.0, cx - 28.0, 54.0, cx + 2.0, 54.5)} "
            f"{cubic(cx + 31.0, 55.0, cx + 47.0, 65.5, cx + 35.0, 79.0)} {quad(cx, 75.5, cx - 35.0, 82.5)} Z"
        )
        hi_d = f"{move(cx - 30.0, 73.0)} {cubic(cx - 24.0, 60.5, cx - 2.0, 57.8, cx + 18.0, 61.5)} {cubic(cx, 62.5, cx - 16.0, 65.8, cx - 24.5, 74.2)} Z"
        fold_d = f"{move(cx + 11.0, 70.5)} {quad(cx + 27.0, 69.5, cx + 35.5, 74.5)} {quad(cx + 24.0, 75.5, cx + 11.0, 70.5)} Z"
        stem_d = f"{move(cx + 1.5, 55.0)} {quad(cx + 5.0, 48.0, cx + 10.6, 48.8)} {quad(cx + 11.2, 51.0, cx + 8.8, 51.6)} {quad(cx + 5.8, 51.2, cx + 4.5, 55.6)} Z"
        return SpeciesFit(z_offset=-88, paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.22),
            Prim(d=dome_d, grad=lin_grad(cx - 42, 54, cx + 42, 84, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=fold_d, fill="accent_primary:-0.30", opacity=0.32),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.30),
            Prim(d=band_d, grad=lin_grad(cx - 34, 75, cx + 34, 88, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])

    if ang == "3q":
        band_d = f"{move(92.0, 82.0)} {quad(129.0, 74.8, 163.0, 80.2)} {line(161.5, 85.4)} {quad(129.0, 80.4, 93.0, 87.2)} Z"
        sh_d = f"{move(93.0, 87.2)} {quad(129.0, 80.4, 161.5, 85.4)} {quad(129.0, 84.4, 93.0, 90.4)} Z"
        dome_d = (
            f"{move(91.0, 82.0)} {cubic(77.0, 71.0, 89.0, 54.0, 123.0, 54.5)} "
            f"{cubic(153.0, 55.0, 173.0, 65.5, 163.5, 80.2)} {quad(129.0, 74.8, 91.0, 82.0)} Z"
        )
        hi_d = f"{move(91.0, 71.5)} {cubic(100.0, 60.0, 126.0, 58.2, 146.0, 62.8)} {cubic(125.0, 63.0, 108.0, 66.0, 97.0, 73.2)} Z"
        fold_d = f"{move(87.0, 74.0)} {quad(105.0, 76.0, 120.0, 72.8)} {quad(104.0, 79.2, 87.0, 77.0)} Z"
        stem_d = f"{move(121.0, 55.0)} {quad(118.2, 48.0, 113.0, 48.8)} {quad(112.8, 51.0, 115.2, 51.4)} {quad(117.8, 51.2, 119.2, 55.8)} Z"
        return SpeciesFit(z_offset=-88, paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.26),
            Prim(d=dome_d, grad=lin_grad(80, 54, 170, 85, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=fold_d, fill="accent_primary:-0.30", opacity=0.30),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.30),
            Prim(d=band_d, grad=lin_grad(92, 75, 163, 87, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])

    if ang == "prof":
        band_d = f"{move(89.0, 82.0)} {quad(125.0, 75.0, 160.5, 80.4)} {line(159.0, 85.4)} {quad(125.0, 80.6, 90.0, 87.0)} Z"
        sh_d = f"{move(90.0, 87.0)} {quad(125.0, 80.6, 159.0, 85.4)} {quad(125.0, 84.8, 90.0, 90.0)} Z"
        dome_d = (
            f"{move(88.0, 82.0)} {cubic(74.0, 75.8, 84.0, 55.5, 120.0, 55.0)} "
            f"{cubic(150.0, 54.5, 170.0, 66.0, 161.0, 80.4)} {quad(125.0, 75.0, 88.0, 82.0)} Z"
        )
        hi_d = f"{move(90.0, 72.0)} {cubic(99.0, 60.5, 124.0, 59.0, 144.0, 63.8)} {cubic(123.0, 64.0, 105.0, 66.5, 95.0, 73.5)} Z"
        stem_d = f"{move(114.5, 55.5)} {quad(110.5, 48.6, 105.2, 49.8)} {quad(105.2, 52.0, 107.8, 52.4)} {quad(111.5, 52.0, 112.8, 56.2)} Z"
        return SpeciesFit(z_offset=-88, paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.26),
            Prim(d=dome_d, grad=lin_grad(76, 55, 168, 85, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.30),
            Prim(d=band_d, grad=lin_grad(89, 75, 160, 87, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])

    # BACK (180°): z_offset=0 (effZ=150) > head (60) > both rear ears (59)!
    sh_d = f"{move(cx - 35.0, 87.0)} {quad(cx, 81.0, cx + 35.0, 85.2)} {quad(cx, 86.2, cx - 35.0, 91.0)} Z"
    band_d = f"{move(cx - 35.5, 82.0)} {quad(cx, 75.6, cx + 35.5, 79.8)} {line(cx + 34.8, 85.4)} {quad(cx, 81.4, cx - 34.8, 87.4)} Z"
    dome_d = (
        f"{move(cx - 36.5, 82.0)} {cubic(cx - 47.0, 68.0, cx - 29.0, 53.5, cx + 2.0, 54.0)} "
        f"{cubic(cx + 31.0, 54.5, cx + 48.0, 65.5, cx + 36.5, 79.8)} {quad(cx, 75.6, cx - 36.5, 82.0)} Z"
    )
    hi_d = f"{move(cx - 30.0, 72.0)} {cubic(cx - 24.0, 59.8, cx - 2.0, 57.2, cx + 17.0, 61.0)} {cubic(cx, 62.0, cx - 16.0, 65.0, cx - 25.0, 73.2)} Z"
    fold_d = f"{move(cx + 10.0, 70.0)} {quad(cx + 27.0, 69.0, cx + 36.0, 73.8)} {quad(cx + 23.0, 74.8, cx + 10.0, 70.0)} Z"
    stem_d = f"{move(cx - 1.5, 54.5)} {quad(cx - 4.8, 47.8, cx - 10.2, 48.6)} {quad(cx - 10.8, 50.8, cx - 8.6, 51.4)} {quad(cx - 5.6, 51.0, cx - 4.5, 55.2)} Z"
    return SpeciesFit(z_offset=0, paths=[
        Prim(d=sh_d, fill="#2E1C28", opacity=0.26),
        Prim(d=dome_d, grad=lin_grad(cx - 44, 54, cx + 44, 84, "accent_primary:+0.22", "accent_primary:-0.04", "accent_primary:-0.28")),
        Prim(d=fold_d, fill="accent_primary:-0.30", opacity=0.28),
        Prim(d=hi_d, fill=CREAM_HI, opacity=0.22),
        Prim(d=band_d, grad=lin_grad(cx - 35, 75, cx + 35, 87, "accent_primary:-0.18", "accent_primary:-0.36")),
        Prim(d=stem_d, fill="accent_primary:-0.36"),
    ])
