"""Gold-standard Mobbin-grounded multi-angle fits & bare anatomy for #25 Fennec Fox.

- Warm desert-sand fur, cream cheek/chest bib, black-tipped bushy tail & giant radar ears
- Outward-flared arms with waist air gap (FRONT/BACK) & bent near arm + cast shadow + far arm (3/4 R/PROFILE)
- Slim tailored A-line trench coat (terracotta placket) + cuff straps + sand paws + held mug
- True 3D-coherent Parisian wool beret with giant radar ears:
    FRONT: head(60) < beret(62) < ears(63)
    3/4 R & PROFILE: far ear_r(59) < head(60) < beret(62) < near ear_l(63)
    BACK: beret(150) > head(60) > ears(59)
- Exact GROUND_Y=318.0 dead-flat soles (bare paws + hiking boots), zero duplicate sneakers, 0 strokes
"""

from __future__ import annotations

from ...geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d
from ...schema import CREAM_HI, Prim, SpeciesFit, lin_grad
from ...species_registry import SpeciesSpec

FN_HI = "#F2D7B2"
FN_MID = "#E6C69C"
FN_LO = "#C29C70"
FN_FAR = "#AE885E"
FN_BB_HI = "#FFFBF4"
FN_BB_MID = "#F9F2E8"
FN_BB_LO = "#DFD3C1"
FN_PW_HI = "#E6C9A2"
FN_PW_MID = "#D4B082"
FN_PW_LO = "#A88459"
FN_PW_FAR = "#9A774E"

TR_HI = "#EAD3AD"
TR_MID = "#CFAF83"
TR_LO = "#A38155"
TR_DK = "#7A5B37"
TR_BELT = "#B38E60"
TR_SH = "#332320"
HORN_DK = "#4A2E26"
HORN_HI = "#9C7458"
PLACKET = "#BD6550"


def fn_paw_prims(
    px: float, py: float, *, bone_id: str, facing: str = "3q", far: bool = False, scale: float = 1.0,
) -> list[Prim]:
    hi = FN_PW_FAR if far else FN_PW_HI
    mid = FN_PW_FAR if far else FN_PW_MID
    lo = "#7D603E" if far else FN_PW_LO
    s = scale
    if facing == "back":
        d = (
            f"{move(px - 6.4 * s, py - 3.6 * s)} "
            f"{cubic(px - 8.4 * s, py + 1.6 * s, px - 7.6 * s, py + 8.2 * s, px - 1.4 * s, py + 9.8 * s)} "
            f"{cubic(px + 2.4 * s, py + 10.2 * s, px + 7.6 * s, py + 8.2 * s, px + 7.4 * s, py + 1.6 * s)} "
            f"{cubic(px + 7.4 * s, py - 1.6 * s, px + 5.2 * s, py - 4.0 * s, px + 4.6 * s, py - 4.0 * s)} Z"
        )
        return [
            Prim(d=d, grad=lin_grad(px - 7 * s, py - 4 * s, px + 7 * s, py + 10 * s, hi, mid, lo), bone_id=bone_id),
            Prim(d=ellipse_d(px - 1.6 * s, py + 1.2 * s, 2.4 * s, 3.2 * s), fill=CREAM_HI, opacity=0.16 if far else 0.28, bone_id=bone_id),
        ]
    d = (
        f"{move(px - 6.0 * s, py - 4.0 * s)} "
        f"{cubic(px - 8.2 * s, py + 1.8 * s, px - 5.2 * s, py + 8.6 * s, px + 1.4 * s, py + 9.6 * s)} "
        f"{cubic(px + 7.0 * s, py + 10.0 * s, px + 9.4 * s, py + 5.8 * s, px + 8.8 * s, py + 1.4 * s)} "
        f"{cubic(px + 11.2 * s, py + 0.4 * s, px + 10.4 * s, py - 3.8 * s, px + 6.6 * s, py - 3.4 * s)} "
        f"{line(px + 5.2 * s, py - 4.0 * s)} Z"
    )
    return [
        Prim(d=d, grad=lin_grad(px - 7 * s, py - 4 * s, px + 10 * s, py + 9 * s, hi, mid, lo), bone_id=bone_id),
        Prim(d=ellipse_d(px - 1.0 * s, py + 1.4 * s, 2.8 * s, 3.4 * s), fill=CREAM_HI, opacity=0.16 if far else 0.28, bone_id=bone_id),
    ]


def fennec_bare_torso(s: SpeciesSpec, ang: str) -> list[Prim]:
    cx, ny, wy, cy = 128.0, s.neck_y, s.waist_y, s.crotch_y + 8.0
    if ang == "prof":
        body = (
            f"{move(115, ny)} {cubic(100, ny + 14, 96, wy - 2, 100, cy - 8)} "
            f"{cubic(105, cy + 9, 132, cy + 9, 148, cy - 8)} "
            f"{cubic(157, wy + 8, 153, ny + 18, 140, ny)} Z"
        )
        bib = f"{move(133, ny + 4)} {cubic(150, ny + 16, 156, wy, 148, cy - 10)} {cubic(141, cy - 4, 135, wy + 9, 133, ny + 4)} Z"
        return [
            Prim(d=body, grad=lin_grad(98, ny, 155, cy, FN_HI, FN_MID, FN_LO)),
            Prim(d=bib, grad=lin_grad(133, ny + 4, 155, cy - 8, FN_BB_HI, FN_BB_MID, FN_BB_LO)),
            Prim(d=f"{move(115, ny)} {quad(128, ny + 12, 140, ny)} Z", fill=TR_SH, opacity=0.20),
        ]
    if ang == "3q":
        body = (
            f"{move(cx - 17, ny)} {cubic(cx - 29, ny + 12, cx - 33, wy + 3, cx - 30, cy - 8)} "
            f"{cubic(cx - 26, cy + 9, cx + 24, cy + 9, cx + 29, cy - 8)} "
            f"{cubic(cx + 33, wy + 3, cx + 28, ny + 13, cx + 17, ny)} Z"
        )
        bib = (
            f"{move(cx - 4, ny + 4)} {cubic(cx + 16, ny + 12, cx + 26, wy + 6, cx + 20, cy - 8)} "
            f"{cubic(cx + 9, cy + 3, cx - 8, cy - 2, cx - 10, wy + 2)} {cubic(cx - 11, ny + 20, cx - 8, ny + 10, cx - 4, ny + 4)} Z"
        )
        return [
            Prim(d=body, grad=lin_grad(cx - 32, ny, cx + 32, cy, FN_HI, FN_MID, FN_LO)),
            Prim(d=bib, grad=lin_grad(cx - 9, ny + 4, cx + 23, cy - 4, FN_BB_HI, FN_BB_MID, FN_BB_LO)),
            Prim(d=f"{move(cx - 16, ny)} {quad(cx + 3, ny + 13, cx + 17, ny)} Z", fill=TR_SH, opacity=0.20),
        ]
    body = (
        f"{move(cx - 18, ny)} {cubic(cx - 29, ny + 12, cx - 34, wy + 6, cx - 30, cy - 8)} "
        f"{cubic(cx - 26, cy + 9, cx + 26, cy + 9, cx + 30, cy - 8)} "
        f"{cubic(cx + 34, wy + 6, cx + 29, ny + 12, cx + 18, ny)} Z"
    )
    prims = [Prim(d=body, grad=lin_grad(cx - 33, ny, cx + 33, cy, FN_HI, FN_MID, FN_LO))]
    if ang == "front":
        prims.append(Prim(
            d=f"{move(cx - 14, ny + 4)} {cubic(cx - 23, ny + 22, cx - 23, cy - 13, cx, cy)} {cubic(cx + 23, cy - 13, cx + 23, ny + 22, cx + 14, ny + 4)} Z",
            grad=lin_grad(cx - 19, ny + 4, cx + 19, cy, FN_BB_HI, FN_BB_MID, FN_BB_LO),
        ))
    else:
        prims.append(Prim(d=ellipse_d(cx - 9, wy - 6, 12, 20), fill=FN_HI, opacity=0.24))
    prims.append(Prim(d=f"{move(cx - 18, ny)} {quad(cx, ny + 12, cx + 18, ny)} Z", fill=TR_SH, opacity=0.18))
    return prims


def fennec_bare_legs_and_feet(s: SpeciesSpec, ang: str) -> list[Prim]:
    cx = 128.0
    if ang == "3q":
        pairs = ((114.5, 318.0, True), (141.5, 318.0, False))
        hw_top, hw_bot = 8.0, 4.8
    elif ang == "prof":
        pairs = ((124.0, 318.0, True), (130.0, 318.0, False))
        hw_top, hw_bot = 8.0, 4.8
    else:
        pairs = ((cx - 13.5, 318.0, False), (cx + 13.5, 318.0, False))
        hw_top, hw_bot = 9.4, 7.2
    out: list[Prim] = []
    for lx, sy, is_far in pairs:
        f_hi = FN_FAR if is_far else FN_HI
        f_mid = FN_FAR if is_far else FN_MID
        ft = FN_PW_FAR if is_far else FN_PW_MID
        leg_d = (
            f"{move(lx - hw_top, 238)} {cubic(lx - hw_top - 0.5, 268, lx - hw_bot - 1.0, 290, lx - hw_bot, sy - 8)} "
            f"{line(lx + hw_bot, sy - 8)} {cubic(lx + hw_bot + 1.0, 290, lx + hw_top + 0.5, 268, lx + hw_top, 238)} Z"
        )
        out.append(Prim(d=leg_d, grad=lin_grad(lx - hw_top, 238, lx + hw_top, sy - 8, f_hi, f_mid, FN_LO), bone_id="hips"))
        if ang in ("3q", "prof"):
            ft_d = f"{move(lx - 5.4, sy)} {line(lx - 4.8, sy - 10.2)} {cubic(lx + 0.8, sy - 12.0, lx + 14.2, sy - 9.2, lx + 15.2, sy)} Z"
            out.append(Prim(d=ft_d, fill=ft, bone_id="hips"))
            out.append(Prim(d=rounded_rect_d(lx - 5.4, sy - 2.2, 20.6, 2.2, 1.0), fill="#7A5C3C", opacity=0.40, bone_id="hips"))
        else:
            out.append(Prim(d=rounded_rect_d(lx - 9.4, sy - 10.4, 18.8, 10.4, 4.8), fill=ft, bone_id="hips"))
    return out


def fennec_bare_arms(s: SpeciesSpec, ang: str) -> list[Prim]:
    ny, sy = s.neck_y, s.shoulder_y + 4.0
    if ang == "3q":
        far = [
            Prim(d=f"{move(143, ny + 8)} {cubic(156, ny + 14, 164, sy + 26, 163, sy + 43)} {line(151, sy + 45)} {cubic(150, sy + 29, 147, sy + 18, 143, ny + 8)} Z", fill=FN_FAR, bone_id="arm_r"),
            *fn_paw_prims(157.5, sy + 46.5, bone_id="arm_r", facing="3q", far=True, scale=0.80),
        ]
        near = [
            Prim(d=f"{move(110, ny + 7)} {cubic(94, ny + 12, 85, sy + 26, 88, sy + 43)} {cubic(90, sy + 52, 96, sy + 57, 104, sy + 59)} {line(118, sy + 55)} {cubic(111, sy + 43, 109, sy + 30, 110, ny + 7)} Z", grad=lin_grad(86, ny + 7, 118, sy + 59, FN_HI, FN_MID, FN_LO), bone_id="arm_l"),
            *fn_paw_prims(110.5, sy + 60.0, bone_id="arm_l", facing="3q", scale=0.88),
        ]
        return far + near
    if ang == "prof":
        return [
            Prim(d=f"{move(118, ny + 8)} {cubic(105, ny + 13, 100, sy + 26, 106, sy + 42)} {cubic(111, sy + 52, 126, sy + 56, 143, sy + 52)} {line(142, sy + 37)} {cubic(130, sy + 37, 126, sy + 31, 127, ny + 16)} Z", grad=lin_grad(102, ny + 8, 143, sy + 54, FN_HI, FN_MID, FN_LO), bone_id="arm_l"),
            *fn_paw_prims(148.0, sy + 44.0, bone_id="arm_l", facing="3q", scale=0.86),
        ]
    out: list[Prim] = []
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        sx = 128.0 + side * 21.5
        wx = 128.0 + side * 40.5
        wy = sy + 44.5
        d = f"{move(sx, ny + 7)} {cubic(sx + side * 14, ny + 11, wx + side * 5.5, sy + 21, wx + side * 5.5, wy)} {line(wx - side * 7.5, wy)} {cubic(wx - side * 5.5, sy + 27, sx - side * 2, sy + 18, sx, ny + 7)} Z"
        out.append(Prim(d=d, grad=lin_grad(sx - 7, ny + 7, wx + 7, wy, FN_HI if side < 0 else FN_MID, FN_MID, FN_LO), bone_id=bid))
        out.extend(fn_paw_prims(wx - side * 1.0, wy + 4.5, bone_id=bid, facing="back" if ang == "back" else "3q", scale=0.84))
    return out


def _trench_sleeve_3q_near(ny: float, sy: float) -> list[Prim]:
    cast_sh = f"{move(94.0, ny + 14.0)} {cubic(88.0, sy + 20.0, 92.0, sy + 44.0, 103.0, sy + 64.0)} {line(123.0, sy + 61.0)} {cubic(116.0, sy + 44.0, 116.0, sy + 22.0, 114.0, ny + 16.0)} Z"
    sleeve_d = (
        f"{move(109.0, ny + 3.0)} {cubic(93.0, ny + 7.0, 84.0, sy + 20.0, 86.0, sy + 38.0)} "
        f"{cubic(88.0, sy + 50.0, 94.5, sy + 57.0, 103.0, sy + 61.5)} {line(120.0, sy + 57.5)} "
        f"{cubic(115.0, sy + 45.0, 113.0, sy + 32.0, 112.5, sy + 20.0)} {cubic(112.0, ny + 14.0, 112.5, ny + 6.0, 109.0, ny + 3.0)} Z"
    )
    hi_plane = f"{move(104.5, ny + 7.0)} {cubic(94.0, ny + 10.0, 87.0, sy + 22.0, 89.0, sy + 38.0)} {quad(92.0, sy + 50.0, 96.5, sy + 53.0)} {cubic(94.0, sy + 38.0, 96.0, sy + 22.0, 104.5, ny + 7.0)} Z"
    fold = f"{move(102.5, sy + 27.5)} {quad(112.0, sy + 31.0, 113.5, sy + 34.5)} {quad(107.0, sy + 33.5, 102.5, sy + 27.5)} Z"
    return [
        Prim(d=cast_sh, fill=TR_SH, opacity=0.22, bone_id="arm_l"),
        Prim(d=sleeve_d, grad=lin_grad(85.0, ny + 4.0, 121.0, sy + 60.0, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=hi_plane, fill=CREAM_HI, opacity=0.24, bone_id="arm_l"),
        Prim(d=fold, fill=TR_DK, opacity=0.38, bone_id="arm_l"),
        Prim(d=rounded_rect_d(101.0, sy + 50.8, 20.2, 9.0, 3.6), grad=lin_grad(101.0, sy + 50.8, 121.2, sy + 59.8, TR_MID, TR_LO, TR_DK), bone_id="arm_l"),
        Prim(d=rounded_rect_d(100.0, sy + 48.0, 15.2, 4.4, 2.0), fill=TR_BELT, bone_id="arm_l"),
        Prim(d=ellipse_d(112.6, sy + 50.2, 2.0, 2.0), fill=HORN_DK, bone_id="arm_l"),
        Prim(d=ellipse_d(112.0, sy + 49.6, 0.7, 0.65), fill=HORN_HI, bone_id="arm_l"),
        Prim(d=ellipse_d(112.0, sy + 65.0, 9.2, 7.0), fill=TR_SH, opacity=0.18, bone_id="arm_l"),
        *fn_paw_prims(111.0, sy + 62.0, bone_id="arm_l", facing="3q", scale=0.88),
    ]


def _trench_sleeve_3q_far(ny: float, sy: float) -> list[Prim]:
    far_sl = f"{move(143.0, ny + 6.0)} {cubic(156.0, ny + 13.0, 166.0, sy + 21.0, 167.0, sy + 35.0)} {quad(167.5, sy + 44.0, 162.5, sy + 49.0)} {line(150.5, sy + 47.0)} {cubic(149.5, sy + 32.0, 146.0, sy + 18.0, 143.0, ny + 6.0)} Z"
    return [
        Prim(d=far_sl, grad=lin_grad(145.0, ny + 6.0, 167.0, sy + 49.0, TR_MID, TR_LO, "#684B2C"), bone_id="arm_r"),
        Prim(d=rounded_rect_d(150.2, sy + 42.0, 15.2, 7.0, 3.0), fill="#5E4326", bone_id="arm_r"),
        Prim(d=rounded_rect_d(151.5, sy + 39.2, 11.4, 3.6, 1.6), fill=TR_BELT, bone_id="arm_r"),
        *fn_paw_prims(158.5, sy + 50.5, bone_id="arm_r", facing="3q", far=True, scale=0.80),
    ]


def _trench_sleeve_prof_near(ny: float, sy: float) -> list[Prim]:
    cast_sh = f"{move(113.0, ny + 12.0)} {cubic(104.0, sy + 19.0, 109.0, sy + 42.0, 128.0, sy + 57.0)} {line(156.0, sy + 54.0)} {cubic(143.0, sy + 39.0, 135.0, sy + 22.0, 132.0, ny + 14.0)} Z"
    sleeve_d = (
        f"{move(118.0, ny + 4.5)} {cubic(104.0, ny + 8.5, 99.0, sy + 22.0, 104.5, sy + 38.0)} "
        f"{cubic(108.5, sy + 50.0, 124.0, sy + 56.0, 144.0, sy + 53.5)} {line(143.5, sy + 37.0)} "
        f"{cubic(131.0, sy + 36.0, 126.5, sy + 30.0, 127.5, sy + 18.0)} {cubic(128.5, ny + 11.0, 125.0, ny + 5.5, 118.0, ny + 4.5)} Z"
    )
    hi_plane = f"{move(116.0, ny + 7.5)} {cubic(107.0, ny + 11.0, 103.0, sy + 24.0, 108.0, sy + 37.0)} {quad(111.5, sy + 43.5, 117.0, sy + 42.0)} {cubic(112.5, sy + 30.0, 113.5, sy + 16.0, 116.0, ny + 7.5)} Z"
    fold = f"{move(117.5, sy + 30.0)} {quad(126.5, sy + 34.5, 130.0, sy + 38.5)} {quad(121.0, sy + 38.0, 117.5, sy + 30.0)} Z"
    return [
        Prim(d=cast_sh, fill=TR_SH, opacity=0.22, bone_id="arm_l"),
        Prim(d=sleeve_d, grad=lin_grad(101.0, ny + 4.5, 145.0, sy + 55.0, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=hi_plane, fill=CREAM_HI, opacity=0.24, bone_id="arm_l"),
        Prim(d=fold, fill=TR_DK, opacity=0.40, bone_id="arm_l"),
        Prim(d=rounded_rect_d(138.0, sy + 35.8, 9.0, 20.0, 3.6), grad=lin_grad(138.0, sy + 35.8, 147.0, sy + 55.8, TR_MID, TR_LO, TR_DK), bone_id="arm_l"),
        Prim(d=rounded_rect_d(133.6, sy + 37.2, 4.4, 15.8, 1.8), fill=TR_BELT, bone_id="arm_l"),
        Prim(d=ellipse_d(135.8, sy + 47.6, 1.9, 1.9), fill=HORN_DK, bone_id="arm_l"),
        Prim(d=ellipse_d(135.2, sy + 47.0, 0.7, 0.65), fill=HORN_HI, bone_id="arm_l"),
        *fn_paw_prims(150.5, sy + 44.0, bone_id="arm_l", facing="3q", scale=0.88),
    ]


def _trench_sleeves_back(s: SpeciesSpec, ny: float, sy: float) -> list[Prim]:
    out: list[Prim] = []
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        sx = 128.0 + side * 21.5
        wx = 128.0 + side * 40.5
        wy = sy + 46.5
        sl_d = (
            f"{move(sx - side * 4.0, ny + 3.8)} {cubic(sx + side * 12.5, ny + 7.0, wx + side * 9.5, sy + 20.0, wx + side * 8.8, wy)} "
            f"{line(wx - side * 8.8, wy)} {cubic(wx - side * 7.0, sy + 26.0, sx - side * 2.0, sy + 16.0, sx - side * 4.0, ny + 3.8)} Z"
        )
        g_hi, g_mid, g_lo = (TR_HI, TR_MID, TR_LO) if side < 0 else (TR_MID, TR_LO, TR_DK)
        out.extend([
            Prim(d=sl_d, grad=lin_grad(sx - 9, ny + 3, wx + 9, wy, g_hi, g_mid, g_lo), bone_id=bid),
            Prim(d=rounded_rect_d(wx - 9.0, wy - 7.6, 18.0, 8.0, 3.0), fill=TR_DK, bone_id=bid),
            Prim(d=rounded_rect_d(wx - 7.6, wy - 10.6, 11.4, 3.8, 1.8), fill=TR_BELT, bone_id=bid),
            Prim(d=ellipse_d(wx + side * 2.0, wy - 8.6, 1.7, 1.7), fill=HORN_DK, bone_id=bid),
            *fn_paw_prims(wx, wy + 5.0, bone_id=bid, facing="back", scale=0.84),
        ])
    return out


def fennec_trench_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    cx, ny, sy, wy, hem_y = 128.0, s.neck_y + (1.0 if ang != "back" else 0.0), s.shoulder_y + 4.0, s.waist_y - 2.0, 274.0
    if ang == "3q":
        coat_d = (
            f"{move(cx - 17.5, ny + 1.2)} {cubic(cx - 27.5, ny + 5.5, cx - 30.0, wy - 10.0, cx - 29.0, wy + 3.5)} "
            f"{cubic(cx - 33.5, wy + 22.0, cx - 38.0, hem_y - 14.0, cx - 36.5, hem_y)} "
            f"{quad(cx + 6.0, hem_y + 9.0, cx + 36.0, hem_y - 1.5)} "
            f"{cubic(cx + 39.0, hem_y - 22.0, cx + 34.0, wy + 18.0, cx + 29.5, wy + 2.0)} "
            f"{cubic(cx + 31.0, wy - 14.0, cx + 26.0, ny + 6.0, cx + 16.5, ny + 1.2)} Z"
        )
        right_sh = f"{move(cx + 16.5, ny + 16.0)} {cubic(cx + 27.5, wy - 8.0, cx + 34.0, hem_y - 24.0, cx + 35.0, hem_y - 2.0)} {line(cx + 22.0, hem_y + 3.0)} {cubic(cx + 22.0, hem_y - 26.0, cx + 18.5, wy + 4.0, cx + 16.5, ny + 16.0)} Z"
        return SpeciesFit(paths=[
            *_trench_sleeve_3q_far(ny, sy),
            Prim(d=coat_d, grad=lin_grad(cx - 38, ny, cx + 38, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
            Prim(d=right_sh, fill=TR_SH, opacity=0.16, bone_id="torso"),
            Prim(d=f"{move(cx - 16, ny)} {quad(cx + 4, ny + 14, cx + 17, ny)} Z", fill=TR_SH, opacity=0.22, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 3.5, ny + 10.0, 10.6, hem_y - ny - 7.0, 2.0), fill=PLACKET, bone_id="torso"),
            Prim(d=f"{move(cx - 9.5, ny + 2)} {line(cx - 2, ny + 27)} {line(cx + 4.8, ny + 33)} {line(cx + 4.8, ny + 11)} Z", fill="#F0DBB8", bone_id="torso"),
            Prim(d=f"{move(cx + 17, ny + 2)} {line(cx + 18, ny + 27)} {line(cx + 13.0, ny + 33)} {line(cx + 13.0, ny + 11)} Z", fill="#D6B98C", bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 28.5, wy + 5.8, 57.5, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 29.5, wy, 59.5, 8.4, 3.8), fill=TR_BELT, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 2.5, wy - 1.4, 10.4, 11.2, 3.2), fill="#D8BA8E", bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 5.0, wy + 1.4, 5.4, 5.6, 1.4), fill=TR_BELT, bone_id="torso"),
            Prim(d=" ".join(ellipse_d(bx, by, 2.4, 2.4) for bx in (cx - 1.5, cx + 17.5) for by in (wy + 17.5, wy + 33.5)), fill=HORN_DK, bone_id="torso"),
            Prim(d=" ".join(ellipse_d(bx - 0.7, by - 0.7, 0.85, 0.8) for bx in (cx - 1.5, cx + 17.5) for by in (wy + 17.5, wy + 33.5)), fill=HORN_HI, bone_id="torso"),
            Prim(d=f"{move(cx - 35.5, hem_y - 3)} {quad(cx + 4, hem_y + 4, cx + 34.5, hem_y - 3)} {line(cx + 34.5, hem_y + 1)} {quad(cx + 4, hem_y + 9, cx - 35.5, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
            *_trench_sleeve_3q_near(ny, sy),
        ])
    if ang == "prof":
        coat_d = (
            f"{move(114.0, ny + 1.2)} {cubic(99.0, ny + 6.5, 96.0, wy - 8.0, 99.5, wy + 4.0)} "
            f"{cubic(92.5, wy + 24.0, 89.0, hem_y - 14.0, 93.0, hem_y)} "
            f"{quad(128.0, hem_y + 8.0, 160.5, hem_y - 1.0)} "
            f"{cubic(163.5, hem_y - 20.0, 160.0, wy + 18.0, 154.0, wy + 2.0)} "
            f"{cubic(156.5, wy - 16.0, 151.0, ny + 14.0, 140.0, ny + 1.2)} Z"
        )
        return SpeciesFit(paths=[
            Prim(d=coat_d, grad=lin_grad(91.0, ny, 163.0, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
            Prim(d=f"{move(114, ny)} {quad(128, ny + 13, 141, ny)} Z", fill=TR_SH, opacity=0.22, bone_id="torso"),
            Prim(d=f"{move(141, ny + 1)} {line(150, ny + 1)} {line(154, ny + 26)} {line(144, ny + 27)} Z", fill=PLACKET, bone_id="torso"),
            Prim(d=f"{move(132, ny + 2)} {line(144, ny + 2)} {line(152, ny + 28)} {line(139, ny + 34)} Z", fill="#F0DBB8", bone_id="torso"),
            Prim(d=rounded_rect_d(98.0, wy + 5.6, 56.0, 3.6, 1.5), fill=TR_SH, opacity=0.20, bone_id="torso"),
            Prim(d=rounded_rect_d(97.5, wy, 56.5, 8.2, 3.6), fill=TR_BELT, bone_id="torso"),
            Prim(d=rounded_rect_d(142.0, wy - 1.2, 9.4, 10.6, 3.0), fill="#D8BA8E", bone_id="torso"),
            Prim(d=rounded_rect_d(128.0, wy + 19.0, 19.5, 5.2, 2.2), fill=TR_DK, opacity=0.68, bone_id="torso"),
            Prim(d=f"{move(93.0, hem_y - 3)} {quad(128, hem_y + 4, 159.0, hem_y - 3)} {line(159.0, hem_y + 1)} {quad(128, hem_y + 8, 93.0, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
            *_trench_sleeve_prof_near(ny, sy),
        ])
    coat_d = (
        f"{move(cx - 18.0, ny)} {cubic(cx - 28.0, ny + 5.5, cx - 30.5, wy - 10.0, cx - 29.5, wy + 4.0)} "
        f"{cubic(cx - 34.5, wy + 22.0, cx - 38.5, hem_y - 16.0, cx - 36.5, hem_y)} "
        f"{quad(cx, hem_y + 8.0, cx + 36.5, hem_y)} "
        f"{cubic(cx + 38.5, hem_y - 16.0, cx + 34.5, wy + 22.0, cx + 29.5, wy + 4.0)} "
        f"{cubic(cx + 30.5, wy - 10.0, cx + 28.0, ny + 5.5, cx + 18.0, ny)} Z"
    )
    return SpeciesFit(paths=[
        Prim(d=coat_d, grad=lin_grad(cx - 38, ny, cx + 38, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
        *_trench_sleeves_back(s, ny, sy),
        Prim(d=f"{move(cx - 27.5, ny + 22)} {quad(cx, ny + 36, cx + 27.5, ny + 22)} {line(cx + 26.0, ny + 27)} {quad(cx, ny + 40, cx - 26.0, ny + 27)} Z", fill=TR_SH, opacity=0.18, bone_id="torso"),
        Prim(d=f"{move(cx - 27.5, ny + 2)} {quad(cx, ny + 17, cx + 27.5, ny + 2)} {line(cx + 27.5, ny + 23)} {quad(cx, ny + 35, cx - 27.5, ny + 23)} Z", grad=lin_grad(cx - 27, ny + 2, cx + 27, ny + 34, "#F0DAB5", TR_MID), bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 1.3, hem_y - 34, 2.6, 35, 1.2), fill=TR_DK, opacity=0.55, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 29.0, wy + 5.8, 58.0, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 30.5, wy, 61.0, 8.4, 3.8), fill=TR_BELT, bone_id="torso"),
        Prim(d=f"{move(cx - 4.0, wy + 5.0)} {line(cx - 12.0, wy + 24.5)} {line(cx - 5.0, wy + 26.5)} {line(cx + 0.5, wy + 6.0)} Z", fill=TR_LO, bone_id="torso"),
        Prim(d=f"{move(cx + 4.0, wy + 5.0)} {line(cx + 12.5, wy + 24.5)} {line(cx + 5.5, wy + 26.5)} {line(cx - 0.5, wy + 6.0)} Z", fill=TR_DK, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 5.0, wy - 0.8, 10.0, 9.6, 3.4), fill="#C9A87C", bone_id="torso"),
        Prim(d=f"{move(cx - 25, ny + 8)} {quad(cx - 10, ny + 14, cx - 2, ny + 16)} {quad(cx - 12, ny + 18, cx - 25, ny + 13)} Z", fill=CREAM_HI, opacity=0.22, bone_id="torso"),
    ])


def fennec_front_trench_fit(s: SpeciesSpec) -> SpeciesFit:
    cx, ny, sy, wy, hem_y = 128.0, s.neck_y, s.shoulder_y + 4.0, s.waist_y - 2.0, 274.0
    coat_d = (
        f"{move(cx - 18, ny)} {cubic(cx - 28.0, ny + 5.5, cx - 30.5, wy - 10, cx - 29.5, wy + 4)} "
        f"{cubic(cx - 34.5, wy + 24, cx - 38.5, hem_y - 14, cx - 36.0, hem_y)} "
        f"{quad(cx, hem_y + 8, cx + 36.0, hem_y)} "
        f"{cubic(cx + 38.5, hem_y - 14, cx + 34.5, wy + 24, cx + 29.5, wy + 4)} "
        f"{cubic(cx + 30.5, wy - 10, cx + 28.0, ny + 5.5, cx + 18, ny)} Z"
    )
    sl_l = f"{move(cx - 20.5, ny + 3.5)} {cubic(cx - 36.0, ny + 9, cx - 45.0, sy + 24, cx - 44.0, sy + 44.5)} {line(cx - 30.5, sy + 45.5)} {cubic(cx - 29.5, sy + 29, cx - 26.0, sy + 18, cx - 20.5, ny + 3.5)} Z"
    sl_r = f"{move(cx + 20.5, ny + 3.5)} {cubic(cx + 37.0, ny + 9, cx + 49.0, sy + 20, cx + 50.0, sy + 39)} {line(cx + 36.5, sy + 43)} {cubic(cx + 34.5, sy + 27, cx + 28.0, sy + 18, cx + 20.5, ny + 3.5)} Z"
    return SpeciesFit(paths=[
        Prim(d=sl_l, grad=lin_grad(cx - 45, ny + 3.5, cx - 20, sy + 45.5, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=rounded_rect_d(cx - 45.5, sy + 39.5, 16.0, 7.4, 3.0), fill=TR_DK, bone_id="arm_l"),
        Prim(d=rounded_rect_d(cx - 44.0, sy + 36.8, 11.2, 3.8, 1.6), fill=TR_BELT, bone_id="arm_l"),
        *fn_paw_prims(cx - 37.5, sy + 50.5, bone_id="arm_l", facing="back", scale=0.84),
        Prim(d=sl_r, grad=lin_grad(cx + 20, ny + 3.5, cx + 50, sy + 43, TR_MID, TR_LO, TR_DK), bone_id="arm_r"),
        Prim(d=rounded_rect_d(cx + 35.0, sy + 35.0, 16.0, 7.4, 3.0), fill=TR_DK, bone_id="arm_r"),
        Prim(d=rounded_rect_d(cx + 36.5, sy + 32.2, 11.2, 3.8, 1.6), fill=TR_BELT, bone_id="arm_r"),
        *fn_paw_prims(cx + 43.5, sy + 45.5, bone_id="arm_r", facing="3q", scale=0.84),
        Prim(d=coat_d, grad=lin_grad(cx - 38, ny, cx + 38, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
        Prim(d=f"{move(cx - 17, ny)} {quad(cx, ny + 13, cx + 17, ny)} Z", fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 5.2, ny + 12, 10.4, hem_y - ny - 9, 2.0), fill=PLACKET, bone_id="torso"),
        Prim(d=f"{move(cx - 16.5, ny + 1)} {line(cx - 9.5, ny + 29)} {line(cx - 3.6, ny + 34)} {line(cx - 3.6, ny + 11)} Z", fill="#F0DBB8", bone_id="torso"),
        Prim(d=f"{move(cx + 16.5, ny + 1)} {line(cx + 9.5, ny + 29)} {line(cx + 3.6, ny + 34)} {line(cx + 3.6, ny + 11)} Z", fill="#D6B98C", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 29.5, wy + 5.8, 59.0, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 30.5, wy, 61.0, 8.4, 3.8), fill=TR_BELT, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 5.4, wy - 1.4, 10.8, 11.2, 3.2), fill="#D8BA8E", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 2.7, wy + 1.4, 5.4, 5.6, 1.4), fill=TR_BELT, bone_id="torso"),
        Prim(d=" ".join(ellipse_d(bx, by, 2.4, 2.4) for bx in (cx - 11.5, cx + 11.5) for by in (wy + 17.5, wy + 33.5)), fill=HORN_DK, bone_id="torso"),
        Prim(d=" ".join(ellipse_d(bx - 0.7, by - 0.7, 0.85, 0.8) for bx in (cx - 11.5, cx + 11.5) for by in (wy + 17.5, wy + 33.5)), fill=HORN_HI, bone_id="torso"),
        Prim(d=f"{move(cx - 35.5, hem_y - 3)} {quad(cx, hem_y + 4, cx + 35.5, hem_y - 3)} {line(cx + 35.5, hem_y + 1)} {quad(cx, hem_y + 9, cx - 35.5, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
    ])


def fennec_coffee_cup_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    if ang == "back":
        return SpeciesFit(hidden=True)
    sy = s.shoulder_y + 4.0
    cx, cy = (156.5, sy + 40.5) if ang == "prof" else (162.5, sy + 45.2)
    return SpeciesFit(paths=[
        Prim(d=f"{move(cx - 7.5, cy - 7.5)} {cubic(cx - 14.5, cy - 6.5, cx - 14.5, cy + 5.5, cx - 6.8, cy + 6.2)} {line(cx - 6.8, cy + 3.2)} {cubic(cx - 10.6, cy + 2.4, cx - 10.6, cy - 3.6, cx - 6.8, cy - 4.4)} Z", fill="#C9B79F", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 8.2, cy - 9.8, 16.4, 18.6, 4.2), grad=lin_grad(cx - 8, cy - 10, cx + 8, cy + 9, CREAM_HI, "#F5EADC", "#C9B79F"), bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 8.6, cy - 3.8, 17.2, 8.0, 1.6), fill=PLACKET, bone_id="torso"),
        Prim(d=ellipse_d(cx, cy - 9.8, 8.2, 2.7), fill="#6B3F28", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 6.2, cy - 7.8, 2.8, 12.6, 1.2), fill=CREAM_HI, opacity=0.45, bone_id="torso"),
        Prim(d=ellipse_d(cx - 5.2, cy - 0.8, 4.8, 3.6), fill=FN_PW_MID, bone_id="torso"),
        Prim(d=ellipse_d(cx + 0.8, cy + 1.8, 3.4, 2.3), fill=FN_PW_HI, bone_id="torso"),
        Prim(d=ellipse_d(cx - 0.2, cy + 4.4, 2.8, 2.0), fill=FN_PW_MID, bone_id="torso"),
        Prim(d=f"{move(cx - 2.0, cy - 14.5)} {quad(cx - 5.5, cy - 22.0, cx - 0.5, cy - 28.5)} {quad(cx - 2.0, cy - 21.5, cx + 1.0, cy - 14.5)} Z", fill=CREAM_HI, opacity=0.68, bone_id="torso"),
        Prim(d=f"{move(cx + 2.6, cy - 13.5)} {quad(cx + 6.2, cy - 19.0, cx + 3.0, cy - 24.5)} {quad(cx + 3.4, cy - 18.8, cx + 0.8, cy - 13.5)} Z", fill=CREAM_HI, opacity=0.46, bone_id="torso"),
    ])


def fennec_beret_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    """True 3D Parisian wool beret tucked cleanly between/behind #25 Fennec Fox's giant radar ears."""
    cx = 128.0
    if ang == "front":
        band_d = f"{move(cx - 32.0, 82.0)} {quad(cx, 74.5, cx + 32.0, 78.0)} {line(cx + 31.0, 83.2)} {quad(cx, 80.0, cx - 31.0, 86.8)} Z"
        sh_d = f"{move(cx - 31.0, 86.8)} {quad(cx, 80.0, cx + 31.0, 83.2)} {quad(cx, 84.0, cx - 31.0, 90.4)} Z"
        dome_d = (
            f"{move(cx - 33.5, 82.0)} {cubic(cx - 43.5, 68.5, cx - 26.5, 53.5, cx + 2.0, 54.0)} "
            f"{cubic(cx + 29.5, 54.5, cx + 44.5, 65.5, cx + 33.5, 78.0)} {quad(cx, 74.5, cx - 33.5, 82.0)} Z"
        )
        hi_d = f"{move(cx - 28.0, 72.5)} {cubic(cx - 21.5, 60.5, cx - 2.0, 57.5, cx + 16.5, 61.5)} {cubic(cx, 62.5, cx - 14.5, 65.5, cx - 23.0, 73.5)} Z"
        stem_d = f"{move(cx + 1.5, 54.5)} {quad(cx + 4.8, 47.5, cx + 10.2, 48.3)} {quad(cx + 10.8, 50.5, cx + 8.4, 51.1)} {quad(cx + 5.6, 50.7, cx + 4.5, 55.1)} Z"
        return SpeciesFit(z_offset=-88, paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.22),
            Prim(d=dome_d, grad=lin_grad(cx - 40, 53, cx + 40, 84, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.30),
            Prim(d=band_d, grad=lin_grad(cx - 32, 74, cx + 32, 87, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])
    if ang in ("3q", "prof"):
        dx = -2.0 if ang == "3q" else -4.0
        dy = 4.0
        band_d = f"{move(90.0 + dx, 82.0 + dy)} {quad(125.0 + dx, 74.0 + dy, 160.0 + dx, 80.0 + dy)} {line(158.5 + dx, 85.2 + dy)} {quad(125.0 + dx, 79.4 + dy, 91.0 + dx, 87.2 + dy)} Z"
        sh_d = f"{move(91.0 + dx, 87.2 + dy)} {quad(125.0 + dx, 79.4 + dy, 158.5 + dx, 85.2 + dy)} {quad(125.0 + dx, 83.8 + dy, 91.0 + dx, 90.6 + dy)} Z"
        dome_d = (
            f"{move(89.0 + dx, 82.0 + dy)} {cubic(75.5 + dx, 70.5 + dy, 88.0 + dx, 53.5 + dy, 120.0 + dx, 54.0 + dy)} "
            f"{cubic(149.0 + dx, 54.5 + dy, 169.5 + dx, 65.5 + dy, 161.0 + dx, 80.0 + dy)} {quad(125.0 + dx, 74.0 + dy, 89.0 + dx, 82.0 + dy)} Z"
        )
        hi_d = f"{move(91.0 + dx, 71.0 + dy)} {cubic(99.0 + dx, 59.5 + dy, 123.5 + dx, 57.7 + dy, 142.0 + dx, 62.5 + dy)} {cubic(122.0 + dx, 62.5 + dy, 105.5 + dx, 65.5 + dy, 95.5 + dx, 73.0 + dy)} Z"
        stem_d = f"{move(116.0 + dx, 54.5 + dy)} {quad(112.5 + dx, 47.5 + dy, 107.0 + dx, 48.5 + dy)} {quad(107.0 + dx, 50.7 + dy, 109.6 + dx, 51.1 + dy)} {quad(113.0 + dx, 50.7 + dy, 114.4 + dx, 55.3 + dy)} Z"
        return SpeciesFit(z_offset=-88, paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.24),
            Prim(d=dome_d, grad=lin_grad(77 + dx, 53 + dy, 165 + dx, 85 + dy, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.30),
            Prim(d=band_d, grad=lin_grad(90 + dx, 74 + dy, 160 + dx, 88 + dy, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])
    sh_d = f"{move(cx - 32.5, 87.0)} {quad(cx, 80.7, cx + 32.5, 85.0)} {quad(cx, 86.1, cx - 32.5, 91.1)} Z"
    band_d = f"{move(cx - 33.0, 82.0)} {quad(cx, 75.7, cx + 33.0, 79.9)} {line(cx + 32.3, 85.5)} {quad(cx, 81.5, cx - 32.3, 87.5)} Z"
    dome_d = (
        f"{move(cx - 34.0, 82.0)} {cubic(cx - 44.0, 68.0, cx - 27.0, 54.0, cx + 2.0, 54.5)} "
        f"{cubic(cx + 29.0, 55.0, cx + 45.0, 66.0, cx + 34.0, 79.9)} {quad(cx, 75.7, cx - 34.0, 82.0)} Z"
    )
    hi_d = f"{move(cx - 27.5, 72.0)} {cubic(cx - 21.0, 60.0, cx - 2.0, 57.5, cx + 16.0, 61.0)} {cubic(cx, 62.0, cx - 14.5, 65.0, cx - 22.5, 73.0)} Z"
    stem_d = f"{move(cx - 1.5, 55.0)} {quad(cx - 4.8, 48.5, cx - 10.2, 49.3)} {quad(cx - 10.8, 51.5, cx - 8.6, 52.1)} {quad(cx - 5.6, 51.7, cx - 4.5, 55.9)} Z"
    return SpeciesFit(z_offset=0, paths=[
        Prim(d=sh_d, fill="#2E1C28", opacity=0.24),
        Prim(d=dome_d, grad=lin_grad(cx - 41, 54, cx + 41, 85, "accent_primary:+0.22", "accent_primary:-0.04", "accent_primary:-0.28")),
        Prim(d=hi_d, fill=CREAM_HI, opacity=0.22),
        Prim(d=band_d, grad=lin_grad(cx - 32, 75, cx + 32, 88, "accent_primary:-0.18", "accent_primary:-0.36")),
        Prim(d=stem_d, fill="accent_primary:-0.36"),
    ])
