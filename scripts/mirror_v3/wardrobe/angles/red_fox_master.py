"""Gold-standard Mobbin-grounded multi-angle fits & bare anatomy for #01 Red Fox.

Grounded against Duolingo (Sneaky Cat / Chewy Pencil), Alan Marmot, Finch, and Reddit Animal Style:
- Organic pear/A-line torso taper (narrower sloped shoulders -> softly flaring hips/hem)
- Outward-angled sleeves with real negative space separating arms from torso on FRONT
- Unmistakable near sleeves ON TOP of coat body with cast-shadow separation & elbow fold
- Recessed far sleeve + cuff + fox paw genuinely holding coffee_cup on FRONT, 3/4 R & PROFILE
- Zero strokes (0), compact 0.1px paths, cohesive dark-furred fox paws with thumb lobe
"""

from __future__ import annotations

from ...geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d
from ...schema import CREAM_HI, Prim, SpeciesFit, lin_grad, rad_grad
from ...species_registry import SpeciesSpec

FOX_FUR_HI = "#E2835B"
FOX_FUR_MID = "#C86743"
FOX_FUR_LO = "#98442B"
FOX_CREAM_HI = "#FFF9F0"
FOX_CREAM_LO = "#E4D2BE"

FOX_PAW_HI = "#52323D"
FOX_PAW_MID = "#3B222C"
FOX_PAW_LO = "#26151C"
FOX_PAW_FAR = "#2E1A22"

TR_HI = "#EAD3AD"
TR_MID = "#CFAF83"
TR_LO = "#A38155"
TR_DK = "#7A5B37"
TR_BELT = "#B38E60"
TR_SH = "#422731"
HORN_DK = "#4A2E26"
HORN_HI = "#9C7458"


def fox_paw_prims(
    px: float,
    py: float,
    *,
    bone_id: str,
    facing: str = "3q",
    far: bool = False,
    scale: float = 1.0,
) -> list[Prim]:
    """Sculpted dark-furred Red Fox paw with wrist taper, thumb lobe & subtle toe notch (0 strokes!)."""
    hi = FOX_PAW_FAR if far else FOX_PAW_HI
    mid = FOX_PAW_FAR if far else FOX_PAW_MID
    lo = "#1D1016" if far else FOX_PAW_LO
    s = scale
    if facing == "back":
        d = (
            f"{move(px - 6.8 * s, py - 4.0 * s)} "
            f"{cubic(px - 9.2 * s, py + 1.5 * s, px - 8.4 * s, py + 8.5 * s, px - 2.0 * s, py + 10.2 * s)} "
            f"{cubic(px + 2.5 * s, py + 11.0 * s, px + 8.2 * s, py + 8.8 * s, px + 8.2 * s, py + 2.0 * s)} "
            f"{cubic(px + 8.2 * s, py - 1.5 * s, px + 5.8 * s, py - 4.2 * s, px + 5.2 * s, py - 4.2 * s)} Z"
        )
        return [
            Prim(d=d, grad=lin_grad(px - 8 * s, py - 4 * s, px + 8 * s, py + 10 * s, hi, mid, lo), bone_id=bone_id),
            Prim(d=ellipse_d(px - 2.2 * s, py + 1.5 * s, 2.8 * s, 3.6 * s), fill=CREAM_HI, opacity=0.09 if far else 0.14, bone_id=bone_id),
        ]
    d = (
        f"{move(px - 6.2 * s, py - 4.5 * s)} "
        f"{cubic(px - 8.6 * s, py + 2.0 * s, px - 5.5 * s, py + 9.2 * s, px + 1.5 * s, py + 10.2 * s)} "
        f"{cubic(px + 7.4 * s, py + 10.6 * s, px + 10.0 * s, py + 6.4 * s, px + 9.4 * s, py + 1.8 * s)} "
        f"{cubic(px + 12.2 * s, py + 0.6 * s, px + 11.6 * s, py - 4.0 * s, px + 7.2 * s, py - 3.6 * s)} "
        f"{line(px + 5.8 * s, py - 4.5 * s)} Z"
    )
    return [
        Prim(d=d, grad=lin_grad(px - 7 * s, py - 4 * s, px + 11 * s, py + 10 * s, hi, mid, lo), bone_id=bone_id),
        Prim(d=ellipse_d(px - 1.2 * s, py + 1.8 * s, 3.4 * s, 4.0 * s), fill=CREAM_HI, opacity=0.10 if far else 0.16, bone_id=bone_id),
        Prim(d=ellipse_d(px + 4.4 * s, py + 7.6 * s, 0.9 * s, 2.3 * s), fill="#1A0E14", opacity=0.55, bone_id=bone_id),
    ]


def red_fox_bare_torso(s: SpeciesSpec, ang: str) -> list[Prim]:
    """Warm organic pear/teardrop bare Red Fox body + fluffy cream chest/belly ruff (Alan / Finch feel!)."""
    cx, ny, wy, cy = 128.0, s.neck_y, s.waist_y, s.crotch_y + 6.0
    if ang == "prof":
        body = (
            f"{move(114, ny)} {cubic(101, ny + 12, 95, wy - 4, 100, cy - 16)} "
            f"{cubic(103, cy + 4, 134, cy + 8, 152, cy - 10)} "
            f"{cubic(162, wy + 8, 157, ny + 20, 141, ny)} Z"
        )
        ruff = (
            f"{move(134, ny + 2)} {cubic(152, ny + 14, 160, wy - 2, 152, cy - 12)} "
            f"{cubic(144, cy - 6, 136, wy + 8, 134, ny + 2)} Z"
        )
        return [
            Prim(d=body, grad=lin_grad(96, ny, 160, cy, FOX_FUR_HI, FOX_FUR_MID, FOX_FUR_LO)),
            Prim(d=ruff, grad=lin_grad(134, ny + 2, 158, cy - 10, FOX_CREAM_HI, FOX_CREAM_LO)),
            Prim(d=f"{move(114, ny)} {quad(128, ny + 13, 142, ny)} Z", fill=TR_SH, opacity=0.22),
        ]
    if ang == "3q":
        body = (
            f"{move(cx - 17, ny)} {cubic(cx - 29, ny + 10, cx - 35, wy, cx - 31, cy - 10)} "
            f"{cubic(cx - 27, cy + 6, cx + 25, cy + 8, cx + 31, cy - 10)} "
            f"{cubic(cx + 36, wy + 2, cx + 30, ny + 12, cx + 17, ny)} Z"
        )
        ruff = (
            f"{move(cx - 4, ny + 2)} {cubic(cx + 18, ny + 10, cx + 28, wy + 4, cx + 21, cy - 10)} "
            f"{cubic(cx + 8, cy + 1, cx - 8, cy - 4, cx - 10, wy)} "
            f"{cubic(cx - 11, ny + 18, cx - 8, ny + 8, cx - 4, ny + 2)} Z"
        )
        return [
            Prim(d=body, grad=lin_grad(cx - 34, ny, cx + 34, cy, FOX_FUR_HI, FOX_FUR_MID, FOX_FUR_LO)),
            Prim(d=ruff, grad=lin_grad(cx - 8, ny + 2, cx + 24, cy - 6, FOX_CREAM_HI, FOX_CREAM_LO)),
            Prim(d=f"{move(cx - 16, ny)} {quad(cx + 3, ny + 14, cx + 18, ny)} Z", fill=TR_SH, opacity=0.22),
        ]
    # BACK pear-shaped russet torso (or FRONT bare fox body)
    body = (
        f"{move(cx - 18, ny)} {cubic(cx - 28, ny + 12, cx - 36, wy + 4, cx - 33, cy - 10)} "
        f"{cubic(cx - 28, cy + 6, cx + 28, cy + 6, cx + 33, cy - 10)} "
        f"{cubic(cx + 36, wy + 4, cx + 28, ny + 12, cx + 18, ny)} Z"
    )
    prims = [
        Prim(d=body, grad=lin_grad(cx - 34, ny, cx + 34, cy, FOX_FUR_HI, FOX_FUR_MID, FOX_FUR_LO)),
    ]
    if ang == "front":
        prims.append(Prim(
            d=f"{move(cx - 13, ny + 2)} {cubic(cx - 22, ny + 20, cx - 22, cy - 18, cx, cy - 4)} {cubic(cx + 22, cy - 18, cx + 22, ny + 20, cx + 13, ny + 2)} Z",
            grad=lin_grad(cx - 18, ny + 2, cx + 18, cy - 4, FOX_CREAM_HI, FOX_CREAM_LO),
        ))
    prims.append(Prim(d=f"{move(cx - 18, ny)} {quad(cx, ny + 13, cx + 18, ny)} Z", fill=TR_SH, opacity=0.20))
    return prims


def red_fox_bare_legs_and_feet(s: SpeciesSpec, ang: str) -> list[Prim]:
    """Tapered russet bare fox legs + dark sock paws locked flat onto GROUND_Y=318 across all 4 angles."""
    cx = 128.0
    if ang == "3q":
        pairs = ((cx - 13.5, 318.0, True), (cx + 12.5, 318.0, False))
    elif ang == "prof":
        pairs = ((119.5, 318.0, True), (134.5, 318.0, False))
    else:
        pairs = ((cx - 15.0, 318.0, False), (cx + 15.0, 318.0, False))
    out: list[Prim] = []
    for lx, sy, is_far in pairs:
        f_hi = FOX_FUR_LO if is_far else FOX_FUR_HI
        f_mid = FOX_FUR_LO if is_far else FOX_FUR_MID
        sock = FOX_PAW_FAR if is_far else FOX_PAW_MID
        leg_d = (
            f"{move(lx - 10.5, 240)} {cubic(lx - 11.5, 266, lx - 9.0, 290, lx - 7.5, sy - 8)} "
            f"{line(lx + 7.5, sy - 8)} {cubic(lx + 9.0, 290, lx + 11.5, 266, lx + 10.5, 240)} Z"
        )
        out.append(Prim(d=leg_d, grad=lin_grad(lx - 10, 240, lx + 10, sy - 8, f_hi, f_mid, FOX_FUR_LO), bone_id="hips"))
        if ang in ("3q", "prof"):
            # Tapered forward-pointing dark sock foot resting squarely flat on ground plane!
            ft_d = (
                f"{move(lx - 8.5, sy)} {line(lx - 8.0, sy - 10.5)} "
                f"{cubic(lx - 2, sy - 12.5, lx + 15, sy - 9.5, lx + 16.5, sy)} Z"
            )
            out.append(Prim(d=ft_d, fill=sock, bone_id="hips"))
            out.append(Prim(d=rounded_rect_d(lx - 8.5, sy - 2.2, 25.0, 2.2, 1.0), fill="#1F1218", opacity=0.48, bone_id="hips"))
        else:
            out.append(Prim(d=rounded_rect_d(lx - 9.2, sy - 11.0, 18.4, 11.0, 5.2), fill=sock, bone_id="hips"))
    return out


def red_fox_bare_arms(s: SpeciesSpec, ang: str) -> list[Prim]:
    """Outward-flared bare fox arms with clear negative space & dark sock paws (Duolingo/Finch style!)."""
    ny, sy = s.neck_y, s.shoulder_y + 4.0
    if ang == "3q":
        far = [
            Prim(d=f"{move(146, ny + 8)} {cubic(160, ny + 14, 170, sy + 26, 169, sy + 44)} {line(156, sy + 46)} {cubic(155, sy + 30, 150, sy + 18, 146, ny + 8)} Z", fill=FOX_FUR_LO, bone_id="arm_r"),
            *fox_paw_prims(163.0, sy + 48.0, bone_id="arm_r", facing="3q", far=True, scale=0.86),
        ]
        near = [
            Prim(d=f"{move(109, ny + 6)} {cubic(92, ny + 10, 81, sy + 24, 83, sy + 42)} {cubic(85, sy + 52, 92, sy + 57, 100, sy + 60)} {line(115, sy + 56)} {cubic(108, sy + 44, 106, sy + 30, 109, ny + 6)} Z", grad=lin_grad(82, ny + 6, 115, sy + 60, FOX_FUR_HI, FOX_FUR_MID, FOX_FUR_LO), bone_id="arm_l"),
            *fox_paw_prims(107.0, sy + 61.0, bone_id="arm_l", facing="3q", scale=0.96),
        ]
        return far + near
    if ang == "prof":
        return [
            Prim(d=f"{move(118, ny + 7)} {cubic(104, ny + 12, 98, sy + 26, 104, sy + 42)} {cubic(109, sy + 52, 126, sy + 56, 145, sy + 53)} {line(144, sy + 38)} {cubic(130, sy + 38, 126, sy + 32, 127, ny + 16)} Z", grad=lin_grad(100, ny + 8, 146, sy + 55, FOX_FUR_HI, FOX_FUR_MID, FOX_FUR_LO), bone_id="arm_l"),
            *fox_paw_prims(150.5, sy + 45.0, bone_id="arm_l", facing="3q", scale=0.94),
        ]
    # FRONT & BACK: outward-angled arms breaking the vertical silhouette with visible air gap!
    out: list[Prim] = []
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        sx = 128.0 + side * 22.0
        wx = 128.0 + side * 42.5
        wy = sy + 50.0
        d = (
            f"{move(sx, ny + 6)} {cubic(sx + side * 14, ny + 10, wx + side * 6, sy + 22, wx + side * 6, wy)} "
            f"{line(wx - side * 8, wy)} {cubic(wx - side * 6, sy + 28, sx - side * 2, sy + 18, sx, ny + 6)} Z"
        )
        out.append(Prim(d=d, grad=lin_grad(sx - 8, ny + 6, wx + 8, wy, FOX_FUR_HI if side < 0 else FOX_FUR_MID, FOX_FUR_MID, FOX_FUR_LO), bone_id=bid))
        out.extend(fox_paw_prims(wx - side * 1.0, wy + 5.0, bone_id=bid, facing="back" if ang == "back" else "3q", scale=0.92))
    return out


def _trench_sleeve_3q_near(ny: float, sy: float) -> list[Prim]:
    cast_sh = (
        f"{move(92.0, ny + 14.0)} {cubic(86.0, sy + 20.0, 90.0, sy + 44.0, 102.0, sy + 64.0)} "
        f"{line(124.0, sy + 62.0)} {cubic(118.0, sy + 44.0, 118.0, sy + 22.0, 116.0, ny + 16.0)} Z"
    )
    # Outward-bowed raglan elbow breaking the coat silhouette cleanly!
    sleeve_d = (
        f"{move(109.0, ny + 2.5)} {cubic(92.0, ny + 6.0, 81.5, sy + 19.0, 83.0, sy + 37.0)} "
        f"{cubic(84.5, sy + 49.0, 91.5, sy + 57.0, 100.5, sy + 61.5)} {line(119.5, sy + 58.0)} "
        f"{cubic(115.0, sy + 45.0, 113.0, sy + 32.0, 112.5, sy + 20.0)} {cubic(112.0, ny + 14.0, 113.0, ny + 5.5, 109.0, ny + 2.5)} Z"
    )
    hi_plane = (
        f"{move(104.5, ny + 6.0)} {cubic(92.5, ny + 9.0, 85.0, sy + 21.0, 86.5, sy + 37.0)} "
        f"{quad(89.5, sy + 50.0, 94.5, sy + 53.0)} {cubic(92.5, sy + 38.0, 95.0, sy + 22.0, 104.5, ny + 6.0)} Z"
    )
    fold = f"{move(101.5, sy + 27.0)} {quad(111.5, sy + 30.5, 113.0, sy + 34.0)} {quad(106.0, sy + 33.0, 101.5, sy + 27.0)} Z"
    return [
        Prim(d=cast_sh, fill=TR_SH, opacity=0.22, bone_id="arm_l"),
        Prim(d=sleeve_d, grad=lin_grad(83.0, ny + 4.0, 120.0, sy + 60.0, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=hi_plane, fill=CREAM_HI, opacity=0.24, bone_id="arm_l"),
        Prim(d=fold, fill=TR_DK, opacity=0.38, bone_id="arm_l"),
        Prim(d=rounded_rect_d(98.8, sy + 51.0, 21.8, 9.2, 3.6), grad=lin_grad(98.8, sy + 51.0, 120.8, sy + 60.0, TR_MID, TR_LO, TR_DK), bone_id="arm_l"),
        Prim(d=rounded_rect_d(97.8, sy + 48.2, 16.5, 4.4, 2.0), fill=TR_BELT, bone_id="arm_l"),
        Prim(d=ellipse_d(111.5, sy + 50.4, 2.1, 2.1), fill=HORN_DK, bone_id="arm_l"),
        Prim(d=ellipse_d(110.9, sy + 49.8, 0.75, 0.7), fill=HORN_HI, bone_id="arm_l"),
        Prim(d=ellipse_d(111.6, sy + 65.5, 9.5, 7.6), fill=TR_SH, opacity=0.20, bone_id="arm_l"),
        *fox_paw_prims(110.0, sy + 62.5, bone_id="arm_l", facing="3q", scale=0.98),
    ]


def _trench_sleeve_3q_far(ny: float, sy: float) -> list[Prim]:
    far_sl = (
        f"{move(146.0, ny + 5.0)} {cubic(161.0, ny + 12.0, 171.5, sy + 20.0, 172.5, sy + 35.0)} "
        f"{quad(173.5, sy + 44.0, 168.5, sy + 49.0)} {line(154.5, sy + 47.0)} "
        f"{cubic(153.5, sy + 32.0, 149.5, sy + 18.0, 146.0, ny + 5.0)} Z"
    )
    return [
        Prim(d=far_sl, grad=lin_grad(148.0, ny + 5.0, 173.0, sy + 49.0, TR_MID, TR_LO, "#684B2C"), bone_id="arm_r"),
        Prim(d=rounded_rect_d(154.2, sy + 42.0, 16.5, 7.2, 3.0), fill="#5E4326", bone_id="arm_r"),
        Prim(d=rounded_rect_d(155.5, sy + 39.2, 12.5, 3.6, 1.6), fill=TR_BELT, bone_id="arm_r"),
        *fox_paw_prims(163.5, sy + 50.5, bone_id="arm_r", facing="3q", far=True, scale=0.88),
    ]


def _trench_sleeve_prof_near(ny: float, sy: float) -> list[Prim]:
    cast_sh = (
        f"{move(114.0, ny + 12.0)} {cubic(104.0, sy + 18.0, 108.0, sy + 42.0, 128.0, sy + 57.0)} "
        f"{line(158.0, sy + 55.0)} {cubic(144.0, sy + 39.0, 136.0, sy + 22.0, 132.0, ny + 14.0)} Z"
    )
    sleeve_d = (
        f"{move(118.0, ny + 4.0)} {cubic(103.0, ny + 8.0, 97.5, sy + 22.0, 103.0, sy + 38.0)} "
        f"{cubic(107.0, sy + 50.0, 124.0, sy + 56.0, 146.0, sy + 54.0)} {line(146.0, sy + 37.5)} "
        f"{cubic(132.0, sy + 36.5, 127.0, sy + 31.0, 128.0, sy + 19.0)} {cubic(129.0, ny + 11.0, 126.0, ny + 5.0, 118.0, ny + 4.0)} Z"
    )
    hi_plane = (
        f"{move(116.0, ny + 7.0)} {cubic(106.0, ny + 10.0, 102.0, sy + 24.0, 106.5, sy + 37.0)} "
        f"{quad(110.0, sy + 43.5, 116.5, sy + 42.0)} {cubic(111.5, sy + 30.0, 112.5, sy + 16.0, 116.0, ny + 7.0)} Z"
    )
    fold = f"{move(117.0, sy + 30.0)} {quad(126.0, sy + 34.5, 130.5, sy + 38.5)} {quad(121.0, sy + 38.0, 117.0, sy + 30.0)} Z"
    return [
        Prim(d=cast_sh, fill=TR_SH, opacity=0.22, bone_id="arm_l"),
        Prim(d=sleeve_d, grad=lin_grad(100.0, ny + 4.0, 148.0, sy + 55.0, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=hi_plane, fill=CREAM_HI, opacity=0.24, bone_id="arm_l"),
        Prim(d=fold, fill=TR_DK, opacity=0.40, bone_id="arm_l"),
        Prim(d=rounded_rect_d(140.5, sy + 36.0, 9.2, 20.2, 3.6), grad=lin_grad(140.0, sy + 36.0, 150.0, sy + 56.0, TR_MID, TR_LO, TR_DK), bone_id="arm_l"),
        Prim(d=rounded_rect_d(135.8, sy + 37.5, 4.6, 16.0, 1.8), fill=TR_BELT, bone_id="arm_l"),
        Prim(d=ellipse_d(138.1, sy + 48.0, 2.0, 2.0), fill=HORN_DK, bone_id="arm_l"),
        Prim(d=ellipse_d(137.5, sy + 47.4, 0.7, 0.65), fill=HORN_HI, bone_id="arm_l"),
        *fox_paw_prims(153.5, sy + 44.5, bone_id="arm_l", facing="3q", scale=0.95),
    ]


def _trench_sleeves_back(s: SpeciesSpec, ny: float, sy: float) -> list[Prim]:
    """Outward-angled A-line rear sleeves with clear negative-space gap beside waist."""
    out: list[Prim] = []
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        sx = 128.0 + side * 23.0
        wx = 128.0 + side * 43.0
        wy = sy + 51.0
        sl_d = (
            f"{move(sx - side * 4.0, ny + 3.0)} "
            f"{cubic(sx + side * 14.0, ny + 6.0, wx + side * 11.0, sy + 20.0, wx + side * 9.5, wy)} "
            f"{line(wx - side * 9.5, wy)} "
            f"{cubic(wx - side * 7.5, sy + 26.0, sx - side * 2.0, sy + 16.0, sx - side * 4.0, ny + 3.0)} Z"
        )
        g_hi, g_mid, g_lo = (TR_HI, TR_MID, TR_LO) if side < 0 else (TR_MID, TR_LO, TR_DK)
        out.extend([
            Prim(d=sl_d, grad=lin_grad(sx - 10, ny + 3, wx + 10, wy, g_hi, g_mid, g_lo), bone_id=bid),
            Prim(d=rounded_rect_d(wx - 9.8, wy - 7.8, 19.6, 8.2, 3.2), fill=TR_DK, bone_id=bid),
            Prim(d=rounded_rect_d(wx - 8.4, wy - 10.8, 12.6, 4.0, 1.8), fill=TR_BELT, bone_id=bid),
            Prim(d=ellipse_d(wx + side * 2.2, wy - 8.8, 1.8, 1.8), fill=HORN_DK, bone_id=bid),
            *fox_paw_prims(wx, wy + 5.5, bone_id=bid, facing="back", scale=0.92),
        ])
    return out


def red_fox_trench_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    """Pear-tapered A-line editorial trench coat for #01 Red Fox across 3Q / PROF / BACK."""
    cx = 128.0
    ny = s.neck_y + (1.0 if ang != "back" else 0.0)
    sy = s.shoulder_y + 4.0
    wy = s.waist_y - 3.0
    hem_y = 272.0

    if ang == "3q":
        coat_d = (
            f"{move(cx - 17.5, ny + 1.0)} {cubic(cx - 28.0, ny + 5.0, cx - 31.0, wy - 10.0, cx - 30.0, wy + 3.0)} "
            f"{cubic(cx - 35.0, wy + 22.0, cx - 42.0, hem_y - 14.0, cx - 40.5, hem_y)} "
            f"{quad(cx + 6.0, hem_y + 9.0, cx + 38.5, hem_y - 1.5)} "
            f"{cubic(cx + 42.0, hem_y - 22.0, cx + 36.0, wy + 18.0, cx + 30.0, wy + 2.0)} "
            f"{cubic(cx + 32.0, wy - 14.0, cx + 27.0, ny + 6.0, cx + 15.5, ny + 1.0)} Z"
        )
        right_sh = (
            f"{move(cx + 17.5, ny + 16.0)} {cubic(cx + 29.0, wy - 8.0, cx + 36.0, hem_y - 24.0, cx + 37.0, hem_y - 2.0)} "
            f"{line(cx + 23.0, hem_y + 3.0)} {cubic(cx + 23.0, hem_y - 26.0, cx + 20.0, wy + 4.0, cx + 17.5, ny + 16.0)} Z"
        )
        return SpeciesFit(paths=[
            *_trench_sleeve_3q_far(ny, sy),
            Prim(d=coat_d, grad=lin_grad(cx - 41, ny, cx + 41, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
            Prim(d=right_sh, fill=TR_SH, opacity=0.16, bone_id="torso"),
            Prim(d=f"{move(cx - 16, ny)} {quad(cx + 4, ny + 15, cx + 17, ny)} Z", fill=TR_SH, opacity=0.22, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 3.5, ny + 10.0, 11.5, hem_y - ny - 7.0, 2.0), fill="#6D3849", bone_id="torso"),
            Prim(d=f"{move(cx - 10, ny + 2)} {line(cx - 2, ny + 28)} {line(cx + 5, ny + 34)} {line(cx + 5, ny + 11)} Z", fill="#F0DBB8", bone_id="torso"),
            Prim(d=f"{move(cx + 19, ny + 2)} {line(cx + 20, ny + 28)} {line(cx + 14, ny + 34)} {line(cx + 14, ny + 11)} Z", fill="#D6B98C", bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 29.5, wy + 5.8, 59.5, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 30.5, wy, 61.5, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 2.5, wy - 1.4, 11.2, 11.4, 3.2), fill="#D8BA8E", bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 5.2, wy + 1.4, 5.8, 5.8, 1.4), fill=TR_BELT, bone_id="torso"),
            Prim(d=" ".join(ellipse_d(bx, by, 2.6, 2.6) for bx in (cx - 1.5, cx + 19.5) for by in (wy + 17.5, wy + 33.5)), fill=HORN_DK, bone_id="torso"),
            Prim(d=" ".join(ellipse_d(bx - 0.7, by - 0.7, 0.9, 0.85) for bx in (cx - 1.5, cx + 19.5) for by in (wy + 17.5, wy + 33.5)), fill=HORN_HI, bone_id="torso"),
            Prim(d=f"{move(cx - 39, hem_y - 3)} {quad(cx + 4, hem_y + 4, cx + 37, hem_y - 3)} {line(cx + 37, hem_y + 1)} {quad(cx + 4, hem_y + 9, cx - 39, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
            *_trench_sleeve_3q_near(ny, sy),
        ])

    if ang == "prof":
        coat_d = (
            f"{move(114.0, ny + 1.0)} {cubic(99.0, ny + 6.0, 96.0, wy - 8.0, 99.0, wy + 4.0)} "
            f"{cubic(91.0, wy + 24.0, 87.0, hem_y - 14.0, 90.0, hem_y)} "
            f"{quad(128.0, hem_y + 8.0, 163.5, hem_y - 1.0)} "
            f"{cubic(167.0, hem_y - 20.0, 163.0, wy + 18.0, 155.5, wy + 2.0)} "
            f"{cubic(159.0, wy - 16.0, 153.0, ny + 14.0, 140.5, ny + 1.0)} Z"
        )
        return SpeciesFit(paths=[
            Prim(d=coat_d, grad=lin_grad(90.0, ny, 166.0, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
            Prim(d=f"{move(114, ny)} {quad(128, ny + 14, 141, ny)} Z", fill=TR_SH, opacity=0.22, bone_id="torso"),
            Prim(d=f"{move(143, ny + 1)} {line(152, ny + 1)} {line(157, ny + 26)} {line(146, ny + 27)} Z", fill="#6D3849", bone_id="torso"),
            Prim(d=f"{move(132, ny + 2)} {line(145, ny + 2)} {line(155, ny + 28)} {line(140, ny + 34)} Z", fill="#F0DBB8", bone_id="torso"),
            Prim(d=rounded_rect_d(97.5, wy + 5.6, 59.0, 3.6, 1.5), fill=TR_SH, opacity=0.20, bone_id="torso"),
            Prim(d=rounded_rect_d(97.0, wy, 59.5, 8.2, 3.6), fill=TR_BELT, bone_id="torso"),
            Prim(d=rounded_rect_d(144.0, wy - 1.2, 10.0, 10.8, 3.0), fill="#D8BA8E", bone_id="torso"),
            Prim(d=rounded_rect_d(129.0, wy + 19.0, 21.0, 5.4, 2.2), fill=TR_DK, opacity=0.68, bone_id="torso"),
            Prim(d=f"{move(90, hem_y - 3)} {quad(128, hem_y + 4, 162, hem_y - 3)} {line(162, hem_y + 1)} {quad(128, hem_y + 8, 90, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
            *_trench_sleeve_prof_near(ny, sy),
        ])

    # BACK: narrower sloped shoulders -> cinched belt -> gracefully flared A-line coat hem!
    coat_d = (
        f"{move(cx - 19.0, ny)} {cubic(cx - 29.0, ny + 5.0, cx - 31.0, wy - 10.0, cx - 30.0, wy + 4.0)} "
        f"{cubic(cx - 36.0, wy + 22.0, cx - 42.0, hem_y - 16.0, cx - 39.5, hem_y)} "
        f"{quad(cx, hem_y + 8.0, cx + 39.5, hem_y)} "
        f"{cubic(cx + 42.0, hem_y - 16.0, cx + 36.0, wy + 22.0, cx + 30.0, wy + 4.0)} "
        f"{cubic(cx + 31.0, wy - 10.0, cx + 29.0, ny + 5.0, cx + 19.0, ny)} Z"
    )
    return SpeciesFit(paths=[
        Prim(d=coat_d, grad=lin_grad(cx - 40, ny, cx + 40, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
        *_trench_sleeves_back(s, ny, sy),
        Prim(d=f"{move(cx - 29, ny + 22)} {quad(cx, ny + 38, cx + 29, ny + 22)} {line(cx + 27, ny + 27)} {quad(cx, ny + 42, cx - 27, ny + 27)} Z", fill=TR_SH, opacity=0.18, bone_id="torso"),
        Prim(d=f"{move(cx - 29, ny + 2)} {quad(cx, ny + 18, cx + 29, ny + 2)} {line(cx + 29, ny + 23)} {quad(cx, ny + 37, cx - 29, ny + 23)} Z", grad=lin_grad(cx - 29, ny + 2, cx + 29, ny + 36, "#F0DAB5", TR_MID), bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 1.4, hem_y - 34, 2.8, 35, 1.2), fill=TR_DK, opacity=0.55, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 29.5, wy + 5.8, 59.0, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 31.0, wy, 62.0, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
        Prim(d=f"{move(cx - 4.5, wy + 5.0)} {line(cx - 13.0, wy + 24.0)} {line(cx - 5.5, wy + 26.0)} {line(cx + 0.5, wy + 6.0)} Z", fill=TR_LO, bone_id="torso"),
        Prim(d=f"{move(cx + 4.5, wy + 5.0)} {line(cx + 13.5, wy + 24.0)} {line(cx + 6.0, wy + 26.0)} {line(cx - 0.5, wy + 6.0)} Z", fill=TR_DK, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 5.2, wy - 0.8, 10.4, 9.8, 3.4), fill="#C9A87C", bone_id="torso"),
        Prim(d=f"{move(cx - 26, ny + 8)} {quad(cx - 11, ny + 14, cx - 2, ny + 16)} {quad(cx - 13, ny + 18, cx - 26, ny + 13)} Z", fill=CREAM_HI, opacity=0.22, bone_id="torso"),
        Prim(d=ellipse_d(cx + 1.5, wy + 7.0, 15.0, 19.0), grad=rad_grad(cx + 1.5, wy + 7.0, 19.0, (0.0, TR_SH, 0.30), (1.0, TR_SH, 0.0)), bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 2.0, wy + 2.0, 6.0, 8.0, 2.2), fill=TR_SH, opacity=0.35, bone_id="torso"),
    ])


def red_fox_coffee_cup_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    """Coffee cup genuinely HELD in a sculpted dark-furred fox paw (zero floating mugs!)."""
    if ang == "back":
        return SpeciesFit(hidden=True)
    sy = s.shoulder_y + 4.0
    if ang == "prof":
        cx, cy = 158.8, sy + 41.0
    else:
        cx, cy = 165.8, sy + 45.8
    return SpeciesFit(paths=[
        Prim(d=f"{move(cx - 7.5, cy - 7.5)} {cubic(cx - 14.5, cy - 6.5, cx - 14.5, cy + 5.5, cx - 6.8, cy + 6.2)} {line(cx - 6.8, cy + 3.2)} {cubic(cx - 10.6, cy + 2.4, cx - 10.6, cy - 3.6, cx - 6.8, cy - 4.4)} Z", fill="#C9B79F", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 8.2, cy - 9.8, 16.4, 18.6, 4.2), grad=lin_grad(cx - 8, cy - 10, cx + 8, cy + 9, CREAM_HI, "#F5EADC", "#C9B79F"), bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 8.6, cy - 3.8, 17.2, 8.0, 1.6), fill="#B57B52", bone_id="torso"),
        Prim(d=ellipse_d(cx, cy - 9.8, 8.2, 2.7), fill="#6B3F28", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 6.2, cy - 7.8, 2.8, 12.6, 1.2), fill=CREAM_HI, opacity=0.45, bone_id="torso"),
        Prim(d=ellipse_d(cx - 5.2, cy - 0.8, 4.8, 3.6), fill=FOX_PAW_MID, bone_id="torso"),
        Prim(d=ellipse_d(cx + 0.8, cy + 1.8, 3.4, 2.3), fill=FOX_PAW_HI, bone_id="torso"),
        Prim(d=ellipse_d(cx - 0.2, cy + 4.4, 2.8, 2.0), fill=FOX_PAW_MID, bone_id="torso"),
        Prim(d=f"{move(cx - 2.0, cy - 14.5)} {quad(cx - 5.5, cy - 22.0, cx - 0.5, cy - 28.5)} {quad(cx - 2.0, cy - 21.5, cx + 1.0, cy - 14.5)} Z", fill=CREAM_HI, opacity=0.68, bone_id="torso"),
        Prim(d=f"{move(cx + 2.6, cy - 13.5)} {quad(cx + 6.2, cy - 19.0, cx + 3.0, cy - 24.5)} {quad(cx + 3.4, cy - 18.8, cx + 0.8, cy - 13.5)} Z", fill=CREAM_HI, opacity=0.46, bone_id="torso"),
    ])


def red_fox_front_trench_fit(s: SpeciesSpec) -> SpeciesFit:
    """Outward-flared A-line FRONT trench with negative-space arm gaps & held coffee-cup sleeve."""
    cx, ny, sy, wy, hem_y = 128.0, s.neck_y, s.shoulder_y + 4.0, s.waist_y - 3.0, 272.0
    coat_d = (
        f"{move(cx - 19, ny)} {cubic(cx - 29, ny + 5, cx - 32, wy - 10, cx - 31, wy + 4)} "
        f"{cubic(cx - 37, wy + 24, cx - 42, hem_y - 14, cx - 39, hem_y)} "
        f"{quad(cx, hem_y + 8, cx + 39, hem_y)} "
        f"{cubic(cx + 42, hem_y - 14, cx + 37, wy + 24, cx + 31, wy + 4)} "
        f"{cubic(cx + 32, wy - 10, cx + 29, ny + 5, cx + 19, ny)} Z"
    )
    # Left arm: outward-angled with crisp negative-space triangle beside waist!
    sl_l = (
        f"{move(cx - 22, ny + 3)} {cubic(cx - 38, ny + 8, cx - 48, sy + 24, cx - 47, sy + 48)} "
        f"{line(cx - 33, sy + 49)} {cubic(cx - 32, sy + 30, cx - 28, sy + 18, cx - 22, ny + 3)} Z"
    )
    # Right arm: gently bent outward/forward raising wrist to hold coffee_cup cleanly!
    sl_r = (
        f"{move(cx + 22, ny + 3)} {cubic(cx + 39, ny + 8, cx + 52, sy + 20, cx + 53, sy + 42)} "
        f"{line(cx + 39, sy + 46)} {cubic(cx + 37, sy + 28, cx + 30, sy + 18, cx + 22, ny + 3)} Z"
    )
    return SpeciesFit(paths=[
        Prim(d=sl_l, grad=lin_grad(cx - 48, ny + 3, cx - 22, sy + 49, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=rounded_rect_d(cx - 48.5, sy + 43.0, 17.5, 7.6, 3.0), fill=TR_DK, bone_id="arm_l"),
        Prim(d=rounded_rect_d(cx - 47.0, sy + 40.2, 12.2, 3.8, 1.6), fill=TR_BELT, bone_id="arm_l"),
        *fox_paw_prims(cx - 40.0, sy + 54.5, bone_id="arm_l", facing="back", scale=0.92),
        Prim(d=sl_r, grad=lin_grad(cx + 22, ny + 3, cx + 53, sy + 46, TR_MID, TR_LO, TR_DK), bone_id="arm_r"),
        Prim(d=rounded_rect_d(cx + 37.5, sy + 38.0, 17.5, 7.6, 3.0), fill=TR_DK, bone_id="arm_r"),
        Prim(d=rounded_rect_d(cx + 39.0, sy + 35.2, 12.2, 3.8, 1.6), fill=TR_BELT, bone_id="arm_r"),
        *fox_paw_prims(cx + 46.5, sy + 49.0, bone_id="arm_r", facing="3q", scale=0.92),
        Prim(d=coat_d, grad=lin_grad(cx - 40, ny, cx + 40, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
        Prim(d=f"{move(cx - 17, ny)} {quad(cx, ny + 14, cx + 17, ny)} Z", fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 5.5, ny + 12, 11.0, hem_y - ny - 9, 2.0), fill="#6D3849", bone_id="torso"),
        Prim(d=f"{move(cx - 18, ny + 1)} {line(cx - 10, ny + 30)} {line(cx - 4, ny + 35)} {line(cx - 4, ny + 11)} Z", fill="#F0DBB8", bone_id="torso"),
        Prim(d=f"{move(cx + 18, ny + 1)} {line(cx + 10, ny + 30)} {line(cx + 4, ny + 35)} {line(cx + 4, ny + 11)} Z", fill="#D6B98C", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 30.5, wy + 5.8, 61.0, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 31.5, wy, 63.0, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 6.0, wy - 1.4, 12.0, 11.4, 3.2), fill="#D8BA8E", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 3.0, wy + 1.4, 6.0, 5.8, 1.4), fill=TR_BELT, bone_id="torso"),
        Prim(d=" ".join(ellipse_d(bx, by, 2.6, 2.6) for bx in (cx - 12.0, cx + 12.0) for by in (wy + 17.5, wy + 33.5)), fill=HORN_DK, bone_id="torso"),
        Prim(d=" ".join(ellipse_d(bx - 0.7, by - 0.7, 0.9, 0.85) for bx in (cx - 12.0, cx + 12.0) for by in (wy + 17.5, wy + 33.5)), fill=HORN_HI, bone_id="torso"),
        Prim(d=f"{move(cx - 38, hem_y - 3)} {quad(cx, hem_y + 4, cx + 38, hem_y - 3)} {line(cx + 38, hem_y + 1)} {quad(cx, hem_y + 9, cx - 38, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
    ])


def red_fox_beret_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    """True 3D full-width, low-profile (~2.8:1) Parisian wool beret for #01 Red Fox!

    Uses z_offset=-88 (headwear 150 -> effectiveZ=62):
      ears_back (59) < head (60) < beret (62) < ears_front (63)
    So the sleek full-width beret wraps organically across the entire fox crown while intact
    fox ears rise cleanly IN FRONT OF the wool — zero tiny plum, zero ear slicing!
    """
    cx = 128.0
    if ang == "front":
        # Sleek wide low-profile beret (~66px wide x ~22px tall) tilted jauntily across crown!
        band_d = (
            f"{move(cx - 31.0, 81.5)} {quad(cx, 73.5, cx + 31.0, 77.0)} "
            f"{line(cx + 30.0, 82.0)} {quad(cx, 78.8, cx - 30.0, 86.2)} Z"
        )
        sh_d = (
            f"{move(cx - 30.0, 86.2)} {quad(cx, 78.8, cx + 30.0, 82.0)} "
            f"{quad(cx, 82.6, cx - 30.0, 89.4)} Z"
        )
        dome_d = (
            f"{move(cx - 32.0, 81.5)} "
            f"{cubic(cx - 42.0, 69.5, cx - 26.0, 56.0, cx + 2.0, 56.5)} "
            f"{cubic(cx + 28.0, 57.0, cx + 44.0, 66.5, cx + 32.0, 77.0)} "
            f"{quad(cx, 73.5, cx - 32.0, 81.5)} Z"
        )
        hi_d = (
            f"{move(cx - 28.0, 73.0)} {cubic(cx - 22.0, 61.5, cx - 2.0, 59.0, cx + 16.0, 62.0)} "
            f"{cubic(cx, 63.0, cx - 15.0, 66.0, cx - 23.0, 74.0)} Z"
        )
        fold_d = (
            f"{move(cx + 10.0, 70.0)} {quad(cx + 25.0, 69.2, cx + 33.0, 73.5)} "
            f"{quad(cx + 22.0, 74.2, cx + 10.0, 70.0)} Z"
        )
        stem_d = (
            f"{move(cx + 1.5, 57.0)} {quad(cx + 4.8, 50.2, cx + 10.2, 51.0)} "
            f"{quad(cx + 10.8, 53.2, cx + 8.6, 53.8)} {quad(cx + 5.6, 53.5, cx + 4.5, 57.6)} Z"
        )
        return SpeciesFit(z_offset=-88, paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.20),
            Prim(d=dome_d, grad=lin_grad(cx - 38, 56, cx + 38, 82, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=fold_d, fill="accent_primary:-0.30", opacity=0.32),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.30),
            Prim(d=band_d, grad=lin_grad(cx - 31, 74, cx + 31, 86, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])

    if ang == "3q":
        # Full-width sleek Parisian beret wrapping across far brow (covering far ear base cleanly!)
        # z_offset=-88 (effZ=62): ears_back far right (59) < head (60) < beret (62) < ears_front near left (63)
        band_d = (
            f"{move(96.0, 81.0)} {quad(129.0, 74.0, 159.5, 79.2)} "
            f"{line(158.0, 84.4)} {quad(129.0, 79.5, 97.0, 85.8)} Z"
        )
        sh_d = (
            f"{move(97.0, 85.8)} {quad(129.0, 79.5, 158.0, 84.4)} "
            f"{quad(129.0, 83.4, 97.0, 89.0)} Z"
        )
        dome_d = (
            f"{move(95.0, 81.0)} "
            f"{cubic(81.0, 71.0, 92.0, 56.0, 123.0, 56.5)} "
            f"{cubic(150.0, 57.0, 169.0, 66.0, 160.0, 79.5)} "
            f"{quad(129.0, 74.0, 95.0, 81.0)} Z"
        )
        hi_d = (
            f"{move(94.0, 71.5)} {cubic(102.0, 61.0, 125.0, 59.4, 143.0, 63.8)} "
            f"{cubic(124.0, 64.0, 108.0, 66.5, 99.0, 73.0)} Z"
        )
        fold_d = (
            f"{move(90.0, 73.5)} {quad(106.0, 75.5, 120.0, 72.5)} "
            f"{quad(105.0, 78.5, 90.0, 76.5)} Z"
        )
        stem_d = (
            f"{move(122.0, 57.0)} {quad(119.5, 50.2, 114.5, 51.0)} "
            f"{quad(114.2, 53.2, 116.5, 53.6)} {quad(119.0, 53.3, 120.2, 57.8)} Z"
        )
        return SpeciesFit(z_offset=-88, paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.26),
            Prim(d=dome_d, grad=lin_grad(83, 56, 166, 84, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=fold_d, fill="accent_primary:-0.30", opacity=0.30),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.30),
            Prim(d=band_d, grad=lin_grad(96, 74, 159, 86, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])

    if ang == "prof":
        # Full-size backward-slouched beret wrapping cleanly IN FRONT OF far ear (59), BEHIND near ear (63)!
        band_d = (
            f"{move(91.5, 81.5)} {quad(125.0, 74.8, 157.5, 79.8)} "
            f"{line(156.0, 84.8)} {quad(125.0, 80.2, 92.5, 86.2)} Z"
        )
        sh_d = (
            f"{move(92.5, 86.2)} {quad(125.0, 80.2, 156.0, 84.8)} "
            f"{quad(125.0, 84.0, 92.5, 89.2)} Z"
        )
        dome_d = (
            f"{move(90.5, 81.5)} "
            f"{cubic(77.0, 76.2, 86.0, 57.5, 120.0, 57.0)} "
            f"{cubic(147.0, 56.5, 166.0, 66.8, 158.0, 80.0)} "
            f"{quad(125.0, 74.8, 90.5, 81.5)} Z"
        )
        hi_d = (
            f"{move(92.0, 72.5)} {cubic(100.0, 61.5, 123.0, 60.0, 141.0, 64.5)} "
            f"{cubic(122.0, 64.5, 105.0, 67.0, 96.5, 73.5)} Z"
        )
        stem_d = (
            f"{move(114.5, 57.5)} {quad(110.5, 50.8, 105.5, 52.0)} "
            f"{quad(105.5, 54.2, 108.0, 54.4)} {quad(111.5, 54.0, 112.8, 58.2)} Z"
        )
        return SpeciesFit(z_offset=-88, paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.26),
            Prim(d=dome_d, grad=lin_grad(79, 56, 164, 84, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.30),
            Prim(d=band_d, grad=lin_grad(92, 75, 157, 86, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])

    # BACK (180°): z_offset=0 (effZ=150) > head (60) > ears (59)!
    # Physically coherent 3D rotation: since beret sits behind ears in FRONT, from BACK
    # the beret's plush rear crown wraps IN FRONT OF both ear bases & casts a soft shadow on the skull!
    sh_d = (
        f"{move(cx - 32.0, 86.2)} {quad(cx, 80.2, cx + 32.0, 84.4)} "
        f"{quad(cx, 85.4, cx - 32.0, 90.2)} Z"
    )
    band_d = (
        f"{move(cx - 32.5, 81.2)} {quad(cx, 74.8, cx + 32.5, 79.0)} "
        f"{line(cx + 31.8, 84.6)} {quad(cx, 80.6, cx - 31.8, 86.6)} Z"
    )
    dome_d = (
        f"{move(cx - 33.5, 81.2)} "
        f"{cubic(cx - 44.0, 68.0, cx - 27.0, 54.5, cx + 2.0, 55.0)} "
        f"{cubic(cx + 29.0, 55.5, cx + 45.0, 65.8, cx + 33.5, 79.0)} "
        f"{quad(cx, 74.8, cx - 33.5, 81.2)} Z"
    )
    hi_d = (
        f"{move(cx - 28.0, 71.8)} {cubic(cx - 22.0, 60.0, cx - 2.0, 57.5, cx + 16.0, 61.2)} "
        f"{cubic(cx, 62.2, cx - 15.0, 65.2, cx - 23.0, 72.8)} Z"
    )
    fold_d = (
        f"{move(cx + 9.0, 69.8)} {quad(cx + 25.0, 68.6, cx + 34.0, 73.2)} "
        f"{quad(cx + 22.0, 74.2, cx + 9.0, 69.8)} Z"
    )
    stem_d = (
        f"{move(cx - 1.5, 55.5)} {quad(cx - 4.8, 49.0, cx - 10.2, 49.8)} "
        f"{quad(cx - 10.8, 52.0, cx - 8.6, 52.6)} {quad(cx - 5.6, 52.2, cx - 4.5, 56.2)} Z"
    )
    return SpeciesFit(z_offset=0, paths=[
        Prim(d=sh_d, fill="#2E1C28", opacity=0.26),
        Prim(d=dome_d, grad=lin_grad(cx - 40, 55, cx + 40, 83, "accent_primary:+0.22", "accent_primary:-0.04", "accent_primary:-0.28")),
        Prim(d=fold_d, fill="accent_primary:-0.30", opacity=0.28),
        Prim(d=hi_d, fill=CREAM_HI, opacity=0.22),
        Prim(d=band_d, grad=lin_grad(cx - 32, 75, cx + 32, 86, "accent_primary:-0.18", "accent_primary:-0.36")),
        Prim(d=stem_d, fill="accent_primary:-0.36"),
    ])
