"""Gold-standard Mobbin-grounded multi-angle fits & bare anatomy for #26 Tree Frog.

- Vibrant forest-emerald skin, warm cream belly, perched rear eye domes & coral-orange webbed hands/feet
- Outward-flared arms with waist air gap (FRONT/BACK) & bent near arm + cast shadow + far arm (3/4 R/PROFILE)
- Tailored A-line trench coat (coral-terracotta placket) + cuff straps + webbed frog hands + held mug
- True 3D-coherent Parisian wool beret nestled cleanly between the perched eye domes:
    ALL 4 angles: beret(150) > head(60) (sized & offset to frame perched eye domes cleanly!)
- Exact GROUND_Y=318.0 dead-flat coral-orange webbed feet (hiking boots hidden on all 4 angles!), 0 strokes
"""

from __future__ import annotations

from ...geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d
from ...schema import CREAM_HI, Prim, SpeciesFit, lin_grad
from ...species_registry import SpeciesSpec

TF_HI = "#78AA80"
TF_MID = "#5C8D64"
TF_LO = "#3E6645"
TF_FAR = "#315337"
TF_BL_HI = "#FAF6E4"
TF_BL_MID = "#F0E8CA"
TF_BL_LO = "#CFC6A6"
TF_FT_HI = "#EA9270"
TF_FT_MID = "#D47552"
TF_FT_LO = "#A35035"
TF_FT_FAR = "#B35B3D"

TR_HI = "#EAD3AD"
TR_MID = "#CFAF83"
TR_LO = "#A38155"
TR_DK = "#7A5B37"
TR_BELT = "#B38E60"
TR_SH = "#332320"
HORN_DK = "#4A2E26"
HORN_HI = "#9C7458"
PLACKET = "#D47552"


def frog_hand_prims(
    px: float, py: float, *, bone_id: str, facing: str = "3q", far: bool = False, scale: float = 1.0,
) -> list[Prim]:
    hi = TF_FT_FAR if far else TF_FT_HI
    mid = TF_FT_FAR if far else TF_FT_MID
    lo = "#7D3C26" if far else TF_FT_LO
    s = scale
    if facing == "back":
        d = (
            f"{move(px - 6.8 * s, py - 3.6 * s)} "
            f"{cubic(px - 9.0 * s, py + 1.8 * s, px - 8.0 * s, py + 8.6 * s, px - 1.5 * s, py + 10.2 * s)} "
            f"{cubic(px + 2.6 * s, py + 10.6 * s, px + 8.0 * s, py + 8.6 * s, px + 7.8 * s, py + 1.8 * s)} "
            f"{cubic(px + 7.8 * s, py - 1.6 * s, px + 5.6 * s, py - 4.0 * s, px + 5.0 * s, py - 4.0 * s)} Z"
        )
        pads = f"{ellipse_d(px - 3.4 * s, py + 8.4 * s, 2.0 * s, 2.0 * s)} {ellipse_d(px + 0.4 * s, py + 9.4 * s, 2.1 * s, 2.1 * s)} {ellipse_d(px + 4.0 * s, py + 8.0 * s, 1.9 * s, 1.9 * s)}"
        return [
            Prim(d=d, grad=lin_grad(px - 8 * s, py - 4 * s, px + 8 * s, py + 10 * s, hi, mid, lo), bone_id=bone_id),
            Prim(d=pads, fill=hi, bone_id=bone_id),
        ]
    d = (
        f"{move(px - 6.4 * s, py - 4.0 * s)} "
        f"{cubic(px - 8.6 * s, py + 1.8 * s, px - 5.6 * s, py + 9.0 * s, px + 1.5 * s, py + 10.0 * s)} "
        f"{cubic(px + 7.4 * s, py + 10.4 * s, px + 9.8 * s, py + 6.0 * s, px + 9.2 * s, py + 1.6 * s)} "
        f"{cubic(px + 11.8 * s, py + 0.4 * s, px + 11.0 * s, py - 4.0 * s, px + 7.0 * s, py - 3.6 * s)} "
        f"{line(px + 5.6 * s, py - 4.2 * s)} Z"
    )
    pads = f"{ellipse_d(px + 2.6 * s, py + 9.0 * s, 1.9 * s, 1.9 * s)} {ellipse_d(px + 6.4 * s, py + 7.6 * s, 1.9 * s, 1.9 * s)}"
    return [
        Prim(d=d, grad=lin_grad(px - 8 * s, py - 4 * s, px + 11 * s, py + 10 * s, hi, mid, lo), bone_id=bone_id),
        Prim(d=pads, fill=CREAM_HI, opacity=0.22 if far else 0.34, bone_id=bone_id),
    ]


def frog_bare_torso(s: SpeciesSpec, ang: str) -> list[Prim]:
    cx, ny, wy, cy = 128.0, s.neck_y - 4.0, s.waist_y, s.crotch_y + 4.0
    if ang == "prof":
        body = (
            f"{move(112, ny)} {cubic(94, ny + 14, 89, wy - 2, 95, cy - 10)} "
            f"{cubic(101, cy + 9, 136, cy + 9, 155, cy - 10)} "
            f"{cubic(165, wy + 8, 159, ny + 18, 143, ny)} Z"
        )
        bib = f"{move(134, ny + 4)} {cubic(155, ny + 16, 163, wy, 154, cy - 12)} {cubic(145, cy - 4, 136, wy + 9, 134, ny + 4)} Z"
        return [
            Prim(d=body, grad=lin_grad(92, ny, 162, cy, TF_HI, TF_MID, TF_LO)),
            Prim(d=bib, grad=lin_grad(134, ny + 4, 161, cy - 10, TF_BL_HI, TF_BL_MID, TF_BL_LO)),
            Prim(d=f"{move(112, ny)} {quad(128, ny + 13, 143, ny)} Z", fill=TR_SH, opacity=0.22),
        ]
    if ang == "3q":
        body = (
            f"{move(cx - 19, ny)} {cubic(cx - 35, ny + 12, cx - 40, wy + 3, cx - 36, cy - 9)} "
            f"{cubic(cx - 31, cy + 9, cx + 29, cy + 9, cx + 35, cy - 9)} "
            f"{cubic(cx + 40, wy + 3, cx + 34, ny + 13, cx + 19, ny)} Z"
        )
        bib = (
            f"{move(cx - 5, ny + 4)} {cubic(cx + 20, ny + 12, cx + 32, wy + 6, cx + 24, cy - 9)} "
            f"{cubic(cx + 11, cy + 3, cx - 10, cy - 2, cx - 13, wy + 2)} {cubic(cx - 14, ny + 20, cx - 10, ny + 10, cx - 5, ny + 4)} Z"
        )
        return [
            Prim(d=body, grad=lin_grad(cx - 39, ny, cx + 39, cy, TF_HI, TF_MID, TF_LO)),
            Prim(d=bib, grad=lin_grad(cx - 11, ny + 4, cx + 27, cy - 5, TF_BL_HI, TF_BL_MID, TF_BL_LO)),
            Prim(d=f"{move(cx - 18, ny)} {quad(cx + 3, ny + 14, cx + 19, ny)} Z", fill=TR_SH, opacity=0.22),
        ]
    body = (
        f"{move(cx - 20, ny)} {cubic(cx - 35, ny + 12, cx - 41, wy + 6, cx - 37, cy - 9)} "
        f"{cubic(cx - 31, cy + 9, cx + 31, cy + 9, cx + 37, cy - 9)} "
        f"{cubic(cx + 41, wy + 6, cx + 35, ny + 12, cx + 20, ny)} Z"
    )
    prims = [Prim(d=body, grad=lin_grad(cx - 39, ny, cx + 39, cy, TF_HI, TF_MID, TF_LO))]
    if ang == "front":
        prims.append(Prim(
            d=f"{move(cx - 15, ny + 4)} {cubic(cx - 26, ny + 22, cx - 26, cy - 14, cx, cy - 1)} {cubic(cx + 26, cy - 14, cx + 26, ny + 22, cx + 15, ny + 4)} Z",
            grad=lin_grad(cx - 21, ny + 4, cx + 21, cy - 1, TF_BL_HI, TF_BL_MID, TF_BL_LO),
        ))
    else:
        prims.append(Prim(d=ellipse_d(cx - 10, wy - 6, 13, 21), fill=TF_HI, opacity=0.22))
        prims.append(Prim(d=ellipse_d(cx + 12, wy + 4, 4.4, 3.2), fill=TF_LO, opacity=0.35))
        prims.append(Prim(d=ellipse_d(cx - 6, wy + 12, 3.8, 2.8), fill=TF_LO, opacity=0.35))
    prims.append(Prim(d=f"{move(cx - 20, ny)} {quad(cx, ny + 13, cx + 20, ny)} Z", fill=TR_SH, opacity=0.20))
    return prims


def frog_bare_legs_and_feet(s: SpeciesSpec, ang: str) -> list[Prim]:
    """Emerald ankles & coral-orange webbed frog feet grounded dead-flat at GROUND_Y=318.0."""
    cx = 128.0
    out: list[Prim] = []
    if ang in ("front", "back"):
        for side in (-1, 1):
            lx = cx + side * 16.5
            d_leg = f"{move(lx - 9.6, 246)} {line(lx - 8.2, 312.0)} {line(lx + 8.2, 312.0)} {line(lx + 9.6, 246)} Z"
            ft_d = f"{move(lx - 13.5, 318.0)} {cubic(lx - 15.5, 309.0, lx - 6.0, 306.8, lx, 306.8)} {cubic(lx + 6.0, 306.8, lx + 15.5, 309.0, lx + 13.5, 318.0)} Z"
            toes = f"{ellipse_d(lx - 8.6, 311.5, 3.2, 2.6)} {ellipse_d(lx, 308.8, 3.4, 2.8)} {ellipse_d(lx + 8.6, 311.5, 3.2, 2.6)}"
            out.append(Prim(d=d_leg, grad=lin_grad(lx - 10, 246, lx + 10, 312, TF_HI, TF_MID, TF_LO), bone_id="hips"))
            out.append(Prim(d=ft_d, grad=lin_grad(lx - 14, 307, lx + 14, 318, TF_FT_HI, TF_FT_MID, TF_FT_LO), bone_id="hips"))
            out.append(Prim(d=toes, fill=TF_FT_HI, opacity=0.85, bone_id="hips"))
            out.append(Prim(d=rounded_rect_d(lx - 12.2, 315.8, 24.4, 2.2, 1.0), fill=TF_FT_LO, opacity=0.44, bone_id="hips"))
        return out
    pairs = ((112.5, True), (143.5, False)) if ang == "3q" else ((122.0, True), (132.0, False))
    for lx, is_far in pairs:
        hi = TF_FAR if is_far else TF_HI
        mid = TF_FAR if is_far else TF_MID
        ft_hi = TF_FT_FAR if is_far else TF_FT_HI
        ft_mid = "#9E5238" if is_far else TF_FT_MID
        ft_lo = "#7A3B26" if is_far else TF_FT_LO
        d_leg = f"{move(lx - 9.0, 246)} {line(lx - 7.8, 312.5)} {line(lx + 9.2, 312.5)} {line(lx + 9.0, 246)} Z"
        ft_d = f"{move(lx - 7.8, 318.0)} {cubic(lx - 9.2, 309.0, lx - 1.0, 306.5, lx + 9.0, 307.6)} {cubic(lx + 18.2, 308.8, lx + 22.0, 313.2, lx + 20.2, 318.0)} Z"
        out.append(Prim(d=d_leg, grad=lin_grad(lx - 9, 246, lx + 9, 313, hi, mid, TF_LO), bone_id="hips"))
        out.append(Prim(d=ft_d, grad=lin_grad(lx - 8, 307, lx + 20, 318, ft_hi, ft_mid, ft_lo), bone_id="hips"))
        out.append(Prim(d=ellipse_d(lx + 17.5, 312.2, 3.4, 2.8), fill=ft_hi, opacity=0.82, bone_id="hips"))
        out.append(Prim(d=rounded_rect_d(lx - 6.8, 315.8, 26.2, 2.2, 1.0), fill=ft_lo, opacity=0.44, bone_id="hips"))
    return out


def frog_bare_arms(s: SpeciesSpec, ang: str) -> list[Prim]:
    ny, sy = s.neck_y, s.shoulder_y + 4.0
    if ang == "3q":
        far = [
            Prim(d=f"{move(146, ny + 8)} {cubic(160, ny + 14, 169, sy + 26, 168, sy + 43)} {line(155, sy + 45)} {cubic(154, sy + 29, 150, sy + 18, 146, ny + 8)} Z", fill=TF_FAR, bone_id="arm_r"),
            *frog_hand_prims(162.0, sy + 46.5, bone_id="arm_r", facing="3q", far=True, scale=0.84),
        ]
        near = [
            Prim(d=f"{move(108, ny + 7)} {cubic(91, ny + 12, 81, sy + 26, 84, sy + 43)} {cubic(86, sy + 52, 93, sy + 57, 101, sy + 59)} {line(116, sy + 55)} {cubic(109, sy + 43, 107, sy + 30, 108, ny + 7)} Z", grad=lin_grad(82, ny + 7, 116, sy + 59, TF_HI, TF_MID, TF_LO), bone_id="arm_l"),
            *frog_hand_prims(108.0, sy + 60.0, bone_id="arm_l", facing="3q", scale=0.92),
        ]
        return far + near
    if ang == "prof":
        return [
            Prim(d=f"{move(117, ny + 8)} {cubic(103, ny + 13, 97, sy + 26, 103, sy + 42)} {cubic(109, sy + 52, 126, sy + 56, 145, sy + 52)} {line(144, sy + 37)} {cubic(131, sy + 37, 126, sy + 31, 127, ny + 16)} Z", grad=lin_grad(99, ny + 8, 145, sy + 54, TF_HI, TF_MID, TF_LO), bone_id="arm_l"),
            *frog_hand_prims(150.5, sy + 44.0, bone_id="arm_l", facing="3q", scale=0.90),
        ]
    out: list[Prim] = []
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        sx = 128.0 + side * 24.5
        wx = 128.0 + side * 44.5
        wy = sy + 45.5
        d = f"{move(sx, ny + 7)} {cubic(sx + side * 15, ny + 11, wx + side * 6, sy + 21, wx + side * 6, wy)} {line(wx - side * 8, wy)} {cubic(wx - side * 6, sy + 27, sx - side * 2, sy + 18, sx, ny + 7)} Z"
        out.append(Prim(d=d, grad=lin_grad(sx - 8, ny + 7, wx + 8, wy, TF_HI if side < 0 else TF_MID, TF_MID, TF_LO), bone_id=bid))
        out.extend(frog_hand_prims(wx - side * 1.0, wy + 4.5, bone_id=bid, facing="back" if ang == "back" else "3q", scale=0.88))
    return out


def _trench_sleeve_3q_near(ny: float, sy: float) -> list[Prim]:
    cast_sh = f"{move(92.0, ny + 14.0)} {cubic(86.0, sy + 20.0, 90.0, sy + 44.0, 102.0, sy + 64.0)} {line(124.0, sy + 61.0)} {cubic(117.0, sy + 44.0, 117.0, sy + 22.0, 115.0, ny + 16.0)} Z"
    sleeve_d = (
        f"{move(108.0, ny + 3.0)} {cubic(91.0, ny + 7.0, 81.0, sy + 20.0, 83.0, sy + 38.0)} "
        f"{cubic(85.0, sy + 50.0, 92.0, sy + 57.0, 101.0, sy + 61.5)} {line(120.0, sy + 57.5)} "
        f"{cubic(114.5, sy + 45.0, 112.5, sy + 32.0, 112.0, sy + 20.0)} {cubic(111.5, ny + 14.0, 112.0, ny + 6.0, 108.0, ny + 3.0)} Z"
    )
    hi_plane = f"{move(103.5, ny + 7.0)} {cubic(92.0, ny + 10.0, 84.5, sy + 22.0, 86.5, sy + 38.0)} {quad(90.0, sy + 50.0, 95.0, sy + 53.0)} {cubic(92.0, sy + 38.0, 94.5, sy + 22.0, 103.5, ny + 7.0)} Z"
    fold = f"{move(101.5, sy + 27.5)} {quad(111.5, sy + 31.0, 113.0, sy + 34.5)} {quad(106.0, sy + 33.5, 101.5, sy + 27.5)} Z"
    return [
        Prim(d=cast_sh, fill=TR_SH, opacity=0.22, bone_id="arm_l"),
        Prim(d=sleeve_d, grad=lin_grad(82.0, ny + 4.0, 121.0, sy + 60.0, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=hi_plane, fill=CREAM_HI, opacity=0.24, bone_id="arm_l"),
        Prim(d=fold, fill=TR_DK, opacity=0.38, bone_id="arm_l"),
        Prim(d=rounded_rect_d(99.0, sy + 50.8, 21.6, 9.2, 3.6), grad=lin_grad(99.0, sy + 50.8, 120.6, sy + 60.0, TR_MID, TR_LO, TR_DK), bone_id="arm_l"),
        Prim(d=rounded_rect_d(98.0, sy + 48.0, 16.4, 4.4, 2.0), fill=TR_BELT, bone_id="arm_l"),
        Prim(d=ellipse_d(111.4, sy + 50.2, 2.1, 2.1), fill=HORN_DK, bone_id="arm_l"),
        Prim(d=ellipse_d(110.8, sy + 49.6, 0.75, 0.7), fill=HORN_HI, bone_id="arm_l"),
        Prim(d=ellipse_d(111.4, sy + 65.5, 9.6, 7.4), fill=TR_SH, opacity=0.18, bone_id="arm_l"),
        *frog_hand_prims(110.0, sy + 62.5, bone_id="arm_l", facing="3q", scale=0.94),
    ]


def _trench_sleeve_3q_far(ny: float, sy: float) -> list[Prim]:
    far_sl = f"{move(146.0, ny + 6.0)} {cubic(160.0, ny + 13.0, 171.0, sy + 21.0, 172.0, sy + 35.0)} {quad(172.5, sy + 44.0, 167.5, sy + 49.0)} {line(154.5, sy + 47.0)} {cubic(153.5, sy + 32.0, 149.5, sy + 18.0, 146.0, ny + 6.0)} Z"
    return [
        Prim(d=far_sl, grad=lin_grad(148.0, ny + 6.0, 172.0, sy + 49.0, TR_MID, TR_LO, "#684B2C"), bone_id="arm_r"),
        Prim(d=rounded_rect_d(154.2, sy + 42.0, 16.2, 7.2, 3.0), fill="#5E4326", bone_id="arm_r"),
        Prim(d=rounded_rect_d(155.5, sy + 39.2, 12.2, 3.6, 1.6), fill=TR_BELT, bone_id="arm_r"),
        *frog_hand_prims(163.0, sy + 50.5, bone_id="arm_r", facing="3q", far=True, scale=0.84),
    ]


def _trench_sleeve_prof_near(ny: float, sy: float) -> list[Prim]:
    cast_sh = f"{move(112.0, ny + 12.0)} {cubic(103.0, sy + 19.0, 108.0, sy + 42.0, 128.0, sy + 57.0)} {line(158.0, sy + 54.0)} {cubic(144.0, sy + 39.0, 136.0, sy + 22.0, 132.0, ny + 14.0)} Z"
    sleeve_d = (
        f"{move(117.0, ny + 4.5)} {cubic(102.0, ny + 8.5, 96.5, sy + 22.0, 102.5, sy + 38.0)} "
        f"{cubic(107.0, sy + 50.0, 124.0, sy + 56.0, 146.0, sy + 53.5)} {line(145.5, sy + 37.0)} "
        f"{cubic(132.0, sy + 36.0, 127.0, sy + 30.0, 128.0, sy + 18.0)} {cubic(129.0, ny + 11.0, 125.5, ny + 5.5, 117.0, ny + 4.5)} Z"
    )
    hi_plane = f"{move(115.0, ny + 7.5)} {cubic(105.0, ny + 11.0, 101.0, sy + 24.0, 106.0, sy + 37.0)} {quad(110.0, sy + 43.5, 116.0, sy + 42.0)} {cubic(111.5, sy + 30.0, 112.5, sy + 16.0, 115.0, ny + 7.5)} Z"
    fold = f"{move(116.5, sy + 30.0)} {quad(126.0, sy + 34.5, 130.0, sy + 38.5)} {quad(120.5, sy + 38.0, 116.5, sy + 30.0)} Z"
    return [
        Prim(d=cast_sh, fill=TR_SH, opacity=0.22, bone_id="arm_l"),
        Prim(d=sleeve_d, grad=lin_grad(99.0, ny + 4.5, 147.0, sy + 55.0, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=hi_plane, fill=CREAM_HI, opacity=0.24, bone_id="arm_l"),
        Prim(d=fold, fill=TR_DK, opacity=0.40, bone_id="arm_l"),
        Prim(d=rounded_rect_d(140.0, sy + 35.8, 9.2, 20.4, 3.6), grad=lin_grad(140.0, sy + 35.8, 149.2, sy + 56.0, TR_MID, TR_LO, TR_DK), bone_id="arm_l"),
        Prim(d=rounded_rect_d(135.4, sy + 37.2, 4.6, 16.2, 1.8), fill=TR_BELT, bone_id="arm_l"),
        Prim(d=ellipse_d(137.8, sy + 47.8, 2.0, 2.0), fill=HORN_DK, bone_id="arm_l"),
        Prim(d=ellipse_d(137.2, sy + 47.2, 0.7, 0.65), fill=HORN_HI, bone_id="arm_l"),
        *frog_hand_prims(153.0, sy + 44.0, bone_id="arm_l", facing="3q", scale=0.92),
    ]


def _trench_sleeves_back(s: SpeciesSpec, ny: float, sy: float) -> list[Prim]:
    out: list[Prim] = []
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        sx = 128.0 + side * 24.5
        wx = 128.0 + side * 44.5
        wy = sy + 47.5
        sl_d = (
            f"{move(sx - side * 4.2, ny + 3.8)} {cubic(sx + side * 14.0, ny + 7.0, wx + side * 10.5, sy + 20.0, wx + side * 9.5, wy)} "
            f"{line(wx - side * 9.5, wy)} {cubic(wx - side * 7.5, sy + 26.0, sx - side * 2.2, sy + 16.0, sx - side * 4.2, ny + 3.8)} Z"
        )
        g_hi, g_mid, g_lo = (TR_HI, TR_MID, TR_LO) if side < 0 else (TR_MID, TR_LO, TR_DK)
        out.extend([
            Prim(d=sl_d, grad=lin_grad(sx - 10, ny + 3, wx + 10, wy, g_hi, g_mid, g_lo), bone_id=bid),
            Prim(d=rounded_rect_d(wx - 9.6, wy - 7.8, 19.2, 8.2, 3.2), fill=TR_DK, bone_id=bid),
            Prim(d=rounded_rect_d(wx - 8.2, wy - 10.8, 12.2, 4.0, 1.8), fill=TR_BELT, bone_id=bid),
            Prim(d=ellipse_d(wx + side * 2.2, wy - 8.8, 1.8, 1.8), fill=HORN_DK, bone_id=bid),
            *frog_hand_prims(wx, wy + 5.0, bone_id=bid, facing="back", scale=0.88),
        ])
    return out


def frog_trench_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    cx, ny, sy, wy, hem_y = 128.0, s.neck_y + (1.0 if ang != "back" else 0.0), s.shoulder_y + 4.0, s.waist_y - 3.0, 274.0
    if ang == "3q":
        coat_d = (
            f"{move(cx - 20.0, ny + 1.2)} {cubic(cx - 32.0, ny + 5.5, cx - 35.0, wy - 10.0, cx - 34.0, wy + 3.5)} "
            f"{cubic(cx - 39.0, wy + 22.0, cx - 44.0, hem_y - 14.0, cx - 42.0, hem_y)} "
            f"{quad(cx + 6.0, hem_y + 9.0, cx + 41.0, hem_y - 1.5)} "
            f"{cubic(cx + 44.5, hem_y - 22.0, cx + 39.0, wy + 18.0, cx + 34.0, wy + 2.0)} "
            f"{cubic(cx + 36.0, wy - 14.0, cx + 30.0, ny + 6.0, cx + 18.5, ny + 1.2)} Z"
        )
        right_sh = f"{move(cx + 19.5, ny + 16.0)} {cubic(cx + 32.0, wy - 8.0, cx + 39.0, hem_y - 24.0, cx + 40.0, hem_y - 2.0)} {line(cx + 25.5, hem_y + 3.0)} {cubic(cx + 25.5, hem_y - 26.0, cx + 21.5, wy + 4.0, cx + 19.5, ny + 16.0)} Z"
        return SpeciesFit(paths=[
            *_trench_sleeve_3q_far(ny, sy),
            Prim(d=coat_d, grad=lin_grad(cx - 43, ny, cx + 43, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
            Prim(d=right_sh, fill=TR_SH, opacity=0.16, bone_id="torso"),
            Prim(d=f"{move(cx - 18.5, ny)} {quad(cx + 4, ny + 15, cx + 19.5, ny)} Z", fill=TR_SH, opacity=0.22, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 4.0, ny + 10.0, 11.4, hem_y - ny - 7.0, 2.0), fill=PLACKET, bone_id="torso"),
            Prim(d=f"{move(cx - 10.5, ny + 2)} {line(cx - 2, ny + 28)} {line(cx + 5.5, ny + 34)} {line(cx + 5.5, ny + 11)} Z", fill="#F0DBB8", bone_id="torso"),
            Prim(d=f"{move(cx + 19.5, ny + 2)} {line(cx + 20.5, ny + 28)} {line(cx + 14.5, ny + 34)} {line(cx + 14.5, ny + 11)} Z", fill="#D6B98C", bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 33.5, wy + 5.8, 67.5, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 34.5, wy, 69.5, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 3.0, wy - 1.4, 11.0, 11.4, 3.2), fill="#D8BA8E", bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 5.6, wy + 1.4, 5.6, 5.8, 1.4), fill=TR_BELT, bone_id="torso"),
            Prim(d=" ".join(ellipse_d(bx, by, 2.5, 2.5) for bx in (cx - 1.5, cx + 19.5) for by in (wy + 17.5, wy + 33.5)), fill=HORN_DK, bone_id="torso"),
            Prim(d=" ".join(ellipse_d(bx - 0.7, by - 0.7, 0.9, 0.85) for bx in (cx - 1.5, cx + 19.5) for by in (wy + 17.5, wy + 33.5)), fill=HORN_HI, bone_id="torso"),
            Prim(d=f"{move(cx - 41.0, hem_y - 3)} {quad(cx + 4, hem_y + 4, cx + 39.5, hem_y - 3)} {line(cx + 39.5, hem_y + 1)} {quad(cx + 4, hem_y + 9, cx - 41.0, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
            *_trench_sleeve_3q_near(ny, sy),
        ])
    if ang == "prof":
        coat_d = (
            f"{move(113.0, ny + 1.2)} {cubic(96.0, ny + 6.5, 93.0, wy - 8.0, 97.0, wy + 4.0)} "
            f"{cubic(89.5, wy + 24.0, 86.0, hem_y - 14.0, 90.0, hem_y)} "
            f"{quad(128.0, hem_y + 8.0, 163.5, hem_y - 1.0)} "
            f"{cubic(167.0, hem_y - 20.0, 163.0, wy + 18.0, 156.5, wy + 2.0)} "
            f"{cubic(159.5, wy - 16.0, 153.5, ny + 14.0, 141.0, ny + 1.2)} Z"
        )
        return SpeciesFit(paths=[
            Prim(d=coat_d, grad=lin_grad(88.0, ny, 166.0, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
            Prim(d=f"{move(113, ny)} {quad(128, ny + 14, 142, ny)} Z", fill=TR_SH, opacity=0.22, bone_id="torso"),
            Prim(d=f"{move(143, ny + 1)} {line(152, ny + 1)} {line(157, ny + 26)} {line(146, ny + 27)} Z", fill=PLACKET, bone_id="torso"),
            Prim(d=f"{move(133, ny + 2)} {line(146, ny + 2)} {line(155, ny + 28)} {line(140, ny + 34)} Z", fill="#F0DBB8", bone_id="torso"),
            Prim(d=rounded_rect_d(95.5, wy + 5.6, 61.0, 3.6, 1.5), fill=TR_SH, opacity=0.20, bone_id="torso"),
            Prim(d=rounded_rect_d(95.0, wy, 61.5, 8.4, 3.6), fill=TR_BELT, bone_id="torso"),
            Prim(d=rounded_rect_d(144.5, wy - 1.2, 9.8, 10.8, 3.0), fill="#D8BA8E", bone_id="torso"),
            Prim(d=rounded_rect_d(130.0, wy + 19.0, 20.5, 5.4, 2.2), fill=TR_DK, opacity=0.68, bone_id="torso"),
            Prim(d=f"{move(90.0, hem_y - 3)} {quad(128, hem_y + 4, 162.0, hem_y - 3)} {line(162.0, hem_y + 1)} {quad(128, hem_y + 8, 90.0, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
            *_trench_sleeve_prof_near(ny, sy),
        ])
    coat_d = (
        f"{move(cx - 20.0, ny)} {cubic(cx - 32.0, ny + 5.5, cx - 35.0, wy - 10.0, cx - 34.0, wy + 4.0)} "
        f"{cubic(cx - 39.5, wy + 22.0, cx - 44.0, hem_y - 16.0, cx - 41.5, hem_y)} "
        f"{quad(cx, hem_y + 8.0, cx + 41.5, hem_y)} "
        f"{cubic(cx + 44.0, hem_y - 16.0, cx + 39.5, wy + 22.0, cx + 34.0, wy + 4.0)} "
        f"{cubic(cx + 35.0, wy - 10.0, cx + 32.0, ny + 5.5, cx + 20.0, ny)} Z"
    )
    return SpeciesFit(paths=[
        Prim(d=coat_d, grad=lin_grad(cx - 42, ny, cx + 42, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
        *_trench_sleeves_back(s, ny, sy),
        Prim(d=f"{move(cx - 31.5, ny + 22)} {quad(cx, ny + 38, cx + 31.5, ny + 22)} {line(cx + 29.5, ny + 27)} {quad(cx, ny + 42, cx - 29.5, ny + 27)} Z", fill=TR_SH, opacity=0.18, bone_id="torso"),
        Prim(d=f"{move(cx - 31.5, ny + 2)} {quad(cx, ny + 18, cx + 31.5, ny + 2)} {line(cx + 31.5, ny + 23)} {quad(cx, ny + 37, cx - 31.5, ny + 23)} Z", grad=lin_grad(cx - 31, ny + 2, cx + 31, ny + 36, "#F0DAB5", TR_MID), bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 1.4, hem_y - 34, 2.8, 35, 1.2), fill=TR_DK, opacity=0.55, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 33.5, wy + 5.8, 67.0, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 35.0, wy, 70.0, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
        Prim(d=f"{move(cx - 4.4, wy + 5.0)} {line(cx - 13.0, wy + 24.5)} {line(cx - 5.5, wy + 26.5)} {line(cx + 0.5, wy + 6.0)} Z", fill=TR_LO, bone_id="torso"),
        Prim(d=f"{move(cx + 4.4, wy + 5.0)} {line(cx + 13.5, wy + 24.5)} {line(cx + 6.0, wy + 26.5)} {line(cx - 0.5, wy + 6.0)} Z", fill=TR_DK, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 5.2, wy - 0.8, 10.4, 9.8, 3.4), fill="#C9A87C", bone_id="torso"),
        Prim(d=f"{move(cx - 28, ny + 8)} {quad(cx - 11, ny + 14, cx - 2, ny + 16)} {quad(cx - 13, ny + 18, cx - 28, ny + 13)} Z", fill=CREAM_HI, opacity=0.22, bone_id="torso"),
    ])


def frog_front_trench_fit(s: SpeciesSpec) -> SpeciesFit:
    cx, ny, sy, wy, hem_y = 128.0, s.neck_y, s.shoulder_y + 4.0, s.waist_y - 3.0, 274.0
    coat_d = (
        f"{move(cx - 20, ny)} {cubic(cx - 32.0, ny + 5.5, cx - 35.0, wy - 10, cx - 34.0, wy + 4)} "
        f"{cubic(cx - 39.5, wy + 24, cx - 44.0, hem_y - 14, cx - 41.0, hem_y)} "
        f"{quad(cx, hem_y + 8, cx + 41.0, hem_y)} "
        f"{cubic(cx + 44.0, hem_y - 14, cx + 39.5, wy + 24, cx + 34.0, wy + 4)} "
        f"{cubic(cx + 35.0, wy - 10, cx + 32.0, ny + 5.5, cx + 20, ny)} Z"
    )
    sl_l = f"{move(cx - 23.5, ny + 3.5)} {cubic(cx - 40.0, ny + 9, cx - 50.0, sy + 24, cx - 49.0, sy + 45.5)} {line(cx - 34.5, sy + 46.5)} {cubic(cx - 33.5, sy + 29, cx - 29.5, sy + 18, cx - 23.5, ny + 3.5)} Z"
    sl_r = f"{move(cx + 23.5, ny + 3.5)} {cubic(cx + 41.0, ny + 9, cx + 54.0, sy + 20, cx + 55.0, sy + 40)} {line(cx + 40.5, sy + 44)} {cubic(cx + 38.5, sy + 27, cx + 31.5, sy + 18, cx + 23.5, ny + 3.5)} Z"
    return SpeciesFit(paths=[
        Prim(d=sl_l, grad=lin_grad(cx - 50, ny + 3.5, cx - 23, sy + 46.5, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=rounded_rect_d(cx - 50.5, sy + 40.5, 17.2, 7.6, 3.0), fill=TR_DK, bone_id="arm_l"),
        Prim(d=rounded_rect_d(cx - 49.0, sy + 37.8, 12.0, 3.8, 1.6), fill=TR_BELT, bone_id="arm_l"),
        *frog_hand_prims(cx - 41.8, sy + 51.5, bone_id="arm_l", facing="back", scale=0.88),
        Prim(d=sl_r, grad=lin_grad(cx + 23, ny + 3.5, cx + 55, sy + 44, TR_MID, TR_LO, TR_DK), bone_id="arm_r"),
        Prim(d=rounded_rect_d(cx + 39.0, sy + 35.8, 17.2, 7.6, 3.0), fill=TR_DK, bone_id="arm_r"),
        Prim(d=rounded_rect_d(cx + 40.5, sy + 33.0, 12.0, 3.8, 1.6), fill=TR_BELT, bone_id="arm_r"),
        *frog_hand_prims(cx + 48.0, sy + 46.5, bone_id="arm_r", facing="3q", scale=0.88),
        Prim(d=coat_d, grad=lin_grad(cx - 42, ny, cx + 42, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
        Prim(d=f"{move(cx - 19, ny)} {quad(cx, ny + 14, cx + 19, ny)} Z", fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 5.6, ny + 12, 11.2, hem_y - ny - 9, 2.0), fill=PLACKET, bone_id="torso"),
        Prim(d=f"{move(cx - 18, ny + 1)} {line(cx - 10.5, ny + 30)} {line(cx - 4.0, ny + 35)} {line(cx - 4.0, ny + 11)} Z", fill="#F0DBB8", bone_id="torso"),
        Prim(d=f"{move(cx + 18, ny + 1)} {line(cx + 10.5, ny + 30)} {line(cx + 4.0, ny + 35)} {line(cx + 4.0, ny + 11)} Z", fill="#D6B98C", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 34.0, wy + 5.8, 68.0, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 35.0, wy, 70.0, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 5.8, wy - 1.4, 11.6, 11.4, 3.2), fill="#D8BA8E", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 2.9, wy + 1.4, 5.8, 5.8, 1.4), fill=TR_BELT, bone_id="torso"),
        Prim(d=" ".join(ellipse_d(bx, by, 2.5, 2.5) for bx in (cx - 13.0, cx + 13.0) for by in (wy + 17.5, wy + 33.5)), fill=HORN_DK, bone_id="torso"),
        Prim(d=" ".join(ellipse_d(bx - 0.7, by - 0.7, 0.9, 0.85) for bx in (cx - 13.0, cx + 13.0) for by in (wy + 17.5, wy + 33.5)), fill=HORN_HI, bone_id="torso"),
        Prim(d=f"{move(cx - 40.5, hem_y - 3)} {quad(cx, hem_y + 4, cx + 40.5, hem_y - 3)} {line(cx + 40.5, hem_y + 1)} {quad(cx, hem_y + 9, cx - 40.5, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
    ])


def frog_coffee_cup_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    if ang == "back":
        return SpeciesFit(hidden=True)
    sy = s.shoulder_y + 4.0
    cx, cy = (159.0, sy + 40.5) if ang == "prof" else (166.0, sy + 45.2)
    return SpeciesFit(paths=[
        Prim(d=f"{move(cx - 7.5, cy - 7.5)} {cubic(cx - 14.5, cy - 6.5, cx - 14.5, cy + 5.5, cx - 6.8, cy + 6.2)} {line(cx - 6.8, cy + 3.2)} {cubic(cx - 10.6, cy + 2.4, cx - 10.6, cy - 3.6, cx - 6.8, cy - 4.4)} Z", fill="#C9B79F", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 8.2, cy - 9.8, 16.4, 18.6, 4.2), grad=lin_grad(cx - 8, cy - 10, cx + 8, cy + 9, CREAM_HI, "#F5EADC", "#C9B79F"), bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 8.6, cy - 3.8, 17.2, 8.0, 1.6), fill=PLACKET, bone_id="torso"),
        Prim(d=ellipse_d(cx, cy - 9.8, 8.2, 2.7), fill="#6B3F28", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 6.2, cy - 7.8, 2.8, 12.6, 1.2), fill=CREAM_HI, opacity=0.45, bone_id="torso"),
        Prim(d=ellipse_d(cx - 5.2, cy - 0.8, 4.8, 3.6), fill=TF_FT_MID, bone_id="torso"),
        Prim(d=ellipse_d(cx + 0.8, cy + 1.8, 3.4, 2.3), fill=TF_FT_HI, bone_id="torso"),
        Prim(d=ellipse_d(cx - 0.2, cy + 4.4, 2.8, 2.0), fill=TF_FT_MID, bone_id="torso"),
        Prim(d=f"{move(cx - 2.0, cy - 14.5)} {quad(cx - 5.5, cy - 22.0, cx - 0.5, cy - 28.5)} {quad(cx - 2.0, cy - 21.5, cx + 1.0, cy - 14.5)} Z", fill=CREAM_HI, opacity=0.68, bone_id="torso"),
        Prim(d=f"{move(cx + 2.6, cy - 13.5)} {quad(cx + 6.2, cy - 19.0, cx + 3.0, cy - 24.5)} {quad(cx + 3.4, cy - 18.8, cx + 0.8, cy - 13.5)} Z", fill=CREAM_HI, opacity=0.46, bone_id="torso"),
    ])


def frog_beret_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    """Snug petite Parisian wool beret nestled cleanly between #26 Tree Frog's perched eye domes."""
    cx = 128.0
    if ang == "front":
        band_d = f"{move(cx - 22.0, 91.0)} {quad(cx, 85.0, cx + 22.0, 88.0)} {line(cx + 21.0, 92.5)} {quad(cx, 89.8, cx - 21.0, 95.2)} Z"
        sh_d = f"{move(cx - 21.0, 95.2)} {quad(cx, 89.8, cx + 21.0, 92.5)} {quad(cx, 93.4, cx - 21.0, 98.4)} Z"
        dome_d = (
            f"{move(cx - 23.0, 91.0)} {cubic(cx - 32.0, 79.0, cx - 20.0, 67.0, cx + 1.5, 67.5)} "
            f"{cubic(cx + 22.0, 68.0, cx + 33.0, 77.0, cx + 23.0, 88.0)} {quad(cx, 85.0, cx - 23.0, 91.0)} Z"
        )
        hi_d = f"{move(cx - 19.0, 82.0)} {cubic(cx - 14.0, 72.5, cx - 1.0, 70.0, cx + 12.5, 73.5)} {cubic(cx, 74.5, cx - 10.0, 77.0, cx - 15.5, 83.0)} Z"
        stem_d = f"{move(cx + 1.0, 68.0)} {quad(cx + 3.5, 62.0, cx + 8.0, 62.8)} {quad(cx + 8.4, 64.6, cx + 6.6, 65.2)} {quad(cx + 4.2, 64.8, cx + 3.2, 68.5)} Z"
        return SpeciesFit(z_offset=-62, paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.22),
            Prim(d=dome_d, grad=lin_grad(cx - 30, 67, cx + 30, 93, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.30),
            Prim(d=band_d, grad=lin_grad(cx - 22, 85, cx + 22, 95, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])
    if ang in ("3q", "prof"):
        dx = -8.0 if ang == "3q" else -10.5
        dy = 4.0
        band_d = f"{move(105.0 + dx, 84.5 + dy)} {quad(126.0 + dx, 79.0 + dy, 148.0 + dx, 83.0 + dy)} {line(146.5 + dx, 87.5 + dy)} {quad(126.0 + dx, 83.6 + dy, 106.0 + dx, 89.0 + dy)} Z"
        sh_d = f"{move(106.0 + dx, 89.0 + dy)} {quad(126.0 + dx, 83.6 + dy, 146.5 + dx, 87.5 + dy)} {quad(126.0 + dx, 87.0 + dy, 106.0 + dx, 92.2 + dy)} Z"
        dome_d = (
            f"{move(104.0 + dx, 84.5 + dy)} {cubic(92.0 + dx, 74.0 + dy, 103.0 + dx, 61.0 + dy, 126.0 + dx, 61.5 + dy)} "
            f"{cubic(147.0 + dx, 62.0 + dy, 159.0 + dx, 71.0 + dy, 149.0 + dx, 83.0 + dy)} {quad(126.0 + dx, 79.0 + dy, 104.0 + dx, 84.5 + dy)} Z"
        )
        hi_d = f"{move(106.5 + dx, 75.5 + dy)} {cubic(112.0 + dx, 66.5 + dy, 127.0 + dx, 64.5 + dy, 139.0 + dx, 68.5 + dy)} {cubic(125.0 + dx, 68.5 + dy, 114.5 + dx, 71.0 + dy, 109.5 + dx, 76.5 + dy)} Z"
        stem_d = f"{move(123.5 + dx, 62.0 + dy)} {quad(120.5 + dx, 55.8 + dy, 116.5 + dx, 56.6 + dy)} {quad(116.5 + dx, 58.6 + dy, 118.6 + dx, 59.0 + dy)} {quad(121.0 + dx, 58.8 + dy, 122.2 + dx, 62.6 + dy)} Z"
        return SpeciesFit(z_offset=-62, paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.24),
            Prim(d=dome_d, grad=lin_grad(94 + dx, 61 + dy, 156 + dx, 89 + dy, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.30),
            Prim(d=band_d, grad=lin_grad(105 + dx, 79 + dy, 148 + dx, 89 + dy, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])
    sh_d = f"{move(cx - 22.0, 95.0)} {quad(cx, 89.6, cx + 22.0, 93.0)} {quad(cx, 93.8, cx - 22.0, 98.4)} Z"
    band_d = f"{move(cx - 22.5, 91.0)} {quad(cx, 85.8, cx + 22.5, 89.0)} {line(cx + 22.0, 93.6)} {quad(cx, 90.4, cx - 22.0, 95.4)} Z"
    dome_d = (
        f"{move(cx - 23.5, 91.0)} {cubic(cx - 32.5, 78.5, cx - 20.5, 67.0, cx + 1.5, 67.5)} "
        f"{cubic(cx + 22.5, 68.0, cx + 33.5, 77.5, cx + 23.5, 89.0)} {quad(cx, 85.8, cx - 23.5, 91.0)} Z"
    )
    hi_d = f"{move(cx - 19.0, 82.0)} {cubic(cx - 14.0, 72.5, cx - 1.0, 70.0, cx + 12.5, 73.5)} {cubic(cx, 74.5, cx - 10.0, 77.0, cx - 15.5, 83.0)} Z"
    stem_d = f"{move(cx - 1.0, 68.0)} {quad(cx - 3.5, 62.0, cx - 7.8, 62.8)} {quad(cx - 8.2, 64.6, cx - 6.4, 65.2)} {quad(cx - 4.0, 64.8, cx - 3.0, 68.5)} Z"
    return SpeciesFit(z_offset=0, paths=[
        Prim(d=sh_d, fill="#2E1C28", opacity=0.24),
        Prim(d=dome_d, grad=lin_grad(cx - 31, 67, cx + 31, 93, "accent_primary:+0.22", "accent_primary:-0.04", "accent_primary:-0.28")),
        Prim(d=hi_d, fill=CREAM_HI, opacity=0.22),
        Prim(d=band_d, grad=lin_grad(cx - 22, 85, cx + 22, 95, "accent_primary:-0.18", "accent_primary:-0.36")),
        Prim(d=stem_d, fill="accent_primary:-0.36"),
    ])
