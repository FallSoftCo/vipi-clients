"""Gold-standard Mobbin-grounded multi-angle fits & bare anatomy for #28 Blue Whale.

- Deep slate-blue cetacean body, luminous cream pleated belly & forked ocean tail fluke
- Outward-flared flipper-arms with waist air gap (FRONT/BACK) & bent near arm + cast shadow + far arm (3/4 R/PROFILE)
- Tailored A-line trench coat (terracotta placket) + cuff straps + slate-blue flipper paws + held mug
- True 3D-coherent Parisian wool beret snugly seated on the broad rounded whale crown:
    ALL 4 angles: beret(150) > markings(64) > head(60)
- Exact GROUND_Y=318.0 dead-flat soles (bare feet + hiking boots), zero duplicate sneakers, 0 strokes
"""

from __future__ import annotations

from ...geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d
from ...schema import CREAM_HI, Prim, SpeciesFit, lin_grad
from ...species_registry import SpeciesSpec

BW_HI = "#6B8EAD"
BW_MID = "#4A6B88"
BW_LO = "#334C63"
BW_FAR = "#2A4054"
BW_BL_HI = "#FAF7F2"
BW_BL_MID = "#ECE8E0"
BW_BL_LO = "#CFC9BE"
BW_PW_HI = "#6083A3"
BW_PW_MID = "#44637F"
BW_PW_LO = "#2D4359"
BW_PW_FAR = "#24374A"

TR_HI = "#EAD3AD"
TR_MID = "#CFAF83"
TR_LO = "#A38155"
TR_DK = "#7A5B37"
TR_BELT = "#B38E60"
TR_SH = "#2B2228"
HORN_DK = "#4A2E26"
HORN_HI = "#9C7458"
PLACKET = "#C9674E"


def bw_paw_prims(
    px: float, py: float, *, bone_id: str, facing: str = "3q", far: bool = False, scale: float = 1.0,
) -> list[Prim]:
    hi = BW_PW_FAR if far else BW_PW_HI
    mid = BW_PW_FAR if far else BW_PW_MID
    lo = "#1C2B3B" if far else BW_PW_LO
    s = scale
    if facing == "back":
        d = (
            f"{move(px - 7.0 * s, py - 3.8 * s)} "
            f"{cubic(px - 9.4 * s, py + 1.8 * s, px - 8.2 * s, py + 8.8 * s, px - 1.5 * s, py + 10.4 * s)} "
            f"{cubic(px + 2.8 * s, py + 10.8 * s, px + 8.2 * s, py + 8.8 * s, px + 8.0 * s, py + 1.8 * s)} "
            f"{cubic(px + 8.0 * s, py - 1.6 * s, px + 5.8 * s, py - 4.0 * s, px + 5.0 * s, py - 4.0 * s)} Z"
        )
        return [
            Prim(d=d, grad=lin_grad(px - 8 * s, py - 4 * s, px + 8 * s, py + 10 * s, hi, mid, lo), bone_id=bone_id),
            Prim(d=ellipse_d(px - 1.8 * s, py + 1.4 * s, 2.8 * s, 3.6 * s), fill="#FFFFFF", opacity=0.14 if far else 0.24, bone_id=bone_id),
        ]
    d = (
        f"{move(px - 6.6 * s, py - 4.2 * s)} "
        f"{cubic(px - 9.0 * s, py + 2.0 * s, px - 5.8 * s, py + 9.2 * s, px + 1.5 * s, py + 10.2 * s)} "
        f"{cubic(px + 7.6 * s, py + 10.6 * s, px + 10.2 * s, py + 6.2 * s, px + 9.4 * s, py + 1.6 * s)} "
        f"{cubic(px + 12.2 * s, py + 0.4 * s, px + 11.2 * s, py - 4.2 * s, px + 7.2 * s, py - 3.8 * s)} "
        f"{line(px + 5.8 * s, py - 4.2 * s)} Z"
    )
    return [
        Prim(d=d, grad=lin_grad(px - 8 * s, py - 4 * s, px + 11 * s, py + 10 * s, hi, mid, lo), bone_id=bone_id),
        Prim(d=ellipse_d(px - 1.2 * s, py + 1.6 * s, 3.2 * s, 3.8 * s), fill="#FFFFFF", opacity=0.14 if far else 0.24, bone_id=bone_id),
    ]


def bw_bare_torso(s: SpeciesSpec, ang: str) -> list[Prim]:
    cx, ny, wy, cy = 128.0, s.neck_y - 4.0, s.waist_y, s.crotch_y + 6.0
    if ang == "prof":
        body = (
            f"{move(110, ny)} {cubic(90, ny + 14, 86, wy - 2, 92, cy - 10)} "
            f"{cubic(98, cy + 10, 140, cy + 10, 158, cy - 10)} "
            f"{cubic(169, wy + 8, 163, ny + 18, 146, ny)} Z"
        )
        bib = f"{move(134, ny + 4)} {cubic(157, ny + 16, 166, wy, 157, cy - 12)} {cubic(147, cy - 4, 137, wy + 9, 134, ny + 4)} Z"
        pleats = " ".join(rounded_rect_d(142.0 + i * 5.2, ny + 14.0, 1.5, cy - ny - 28.0, 0.7) for i in range(3))
        return [
            Prim(d=body, grad=lin_grad(88, ny, 166, cy, BW_HI, BW_MID, BW_LO)),
            Prim(d=bib, grad=lin_grad(134, ny + 4, 164, cy - 10, BW_BL_HI, BW_BL_MID, BW_BL_LO)),
            Prim(d=pleats, fill="#B9B2A6", opacity=0.45),
            Prim(d=f"{move(110, ny)} {quad(128, ny + 13, 146, ny)} Z", fill=TR_SH, opacity=0.20),
        ]
    if ang == "3q":
        body = (
            f"{move(cx - 22, ny)} {cubic(cx - 38, ny + 12, cx - 44, wy + 3, cx - 39, cy - 9)} "
            f"{cubic(cx - 34, cy + 10, cx + 32, cy + 10, cx + 38, cy - 9)} "
            f"{cubic(cx + 44, wy + 3, cx + 38, ny + 13, cx + 22, ny)} Z"
        )
        bib = (
            f"{move(cx - 6, ny + 4)} {cubic(cx + 22, ny + 12, cx + 34, wy + 6, cx + 27, cy - 9)} "
            f"{cubic(cx + 12, cy + 3, cx - 10, cy - 2, cx - 14, wy + 2)} {cubic(cx - 15, ny + 20, cx - 10, ny + 10, cx - 6, ny + 4)} Z"
        )
        pleats = " ".join(rounded_rect_d(cx - 4.0 + i * 7.2, ny + 16.0, 1.6, cy - ny - 28.0, 0.7) for i in range(4))
        return [
            Prim(d=body, grad=lin_grad(cx - 42, ny, cx + 42, cy, BW_HI, BW_MID, BW_LO)),
            Prim(d=bib, grad=lin_grad(cx - 12, ny + 4, cx + 30, cy - 5, BW_BL_HI, BW_BL_MID, BW_BL_LO)),
            Prim(d=pleats, fill="#B9B2A6", opacity=0.45),
            Prim(d=f"{move(cx - 20, ny)} {quad(cx + 3, ny + 14, cx + 22, ny)} Z", fill=TR_SH, opacity=0.20),
        ]
    body = (
        f"{move(cx - 23, ny)} {cubic(cx - 39, ny + 12, cx - 45, wy + 6, cx - 40, cy - 9)} "
        f"{cubic(cx - 34, cy + 10, cx + 34, cy + 10, cx + 40, cy - 9)} "
        f"{cubic(cx + 45, wy + 6, cx + 39, ny + 12, cx + 23, ny)} Z"
    )
    prims = [Prim(d=body, grad=lin_grad(cx - 44, ny, cx + 44, cy, BW_HI, BW_MID, BW_LO))]
    if ang == "front":
        prims.append(Prim(
            d=f"{move(cx - 18, ny + 4)} {cubic(cx - 30, ny + 22, cx - 30, cy - 14, cx, cy - 1)} {cubic(cx + 30, cy - 14, cx + 30, ny + 22, cx + 18, ny + 4)} Z",
            grad=lin_grad(cx - 24, ny + 4, cx + 24, cy - 1, BW_BL_HI, BW_BL_MID, BW_BL_LO),
        ))
        pleats = " ".join(rounded_rect_d(cx - 11.0 + i * 7.0, ny + 14.0, 1.5, cy - ny - 26.0, 0.7) for i in range(4))
        prims.append(Prim(d=pleats, fill="#B9B2A6", opacity=0.45))
    else:
        prims.append(Prim(d=ellipse_d(cx - 11, wy - 6, 15, 22), fill="#FFFFFF", opacity=0.14))
    prims.append(Prim(d=f"{move(cx - 23, ny)} {quad(cx, ny + 13, cx + 23, ny)} Z", fill=TR_SH, opacity=0.18))
    return prims


def bw_bare_legs_and_feet(s: SpeciesSpec, ang: str) -> list[Prim]:
    cx = 128.0
    if ang == "3q":
        pairs = ((116.0, 318.0, True), (138.0, 318.0, False))
        hw_top, hw_bot = 10.2, 6.2
    elif ang == "prof":
        pairs = ((124.0, 318.0, True), (130.0, 318.0, False))
        hw_top, hw_bot = 9.8, 6.0
    else:
        pairs = ((cx - 16.5, 318.0, False), (cx + 16.5, 318.0, False))
        hw_top, hw_bot = 11.6, 8.8
    out: list[Prim] = []
    for lx, sy, is_far in pairs:
        f_hi = BW_FAR if is_far else BW_HI
        f_mid = BW_FAR if is_far else BW_MID
        ft = BW_PW_FAR if is_far else BW_PW_MID
        leg_d = (
            f"{move(lx - hw_top, 240)} {cubic(lx - hw_top - 0.5, 268, lx - hw_bot - 1.0, 290, lx - hw_bot, sy - 8)} "
            f"{line(lx + hw_bot, sy - 8)} {cubic(lx + hw_bot + 1.0, 290, lx + hw_top + 0.5, 268, lx + hw_top, 240)} Z"
        )
        out.append(Prim(d=leg_d, grad=lin_grad(lx - hw_top, 240, lx + hw_top, sy - 8, f_hi, f_mid, BW_LO), bone_id="hips"))
        if ang in ("3q", "prof"):
            ft_d = f"{move(lx - 6.2, sy)} {line(lx - 5.6, sy - 10.6)} {cubic(lx + 0.8, sy - 12.6, lx + 15.2, sy - 9.6, lx + 16.2, sy)} Z"
            out.append(Prim(d=ft_d, fill=ft, bone_id="hips"))
            out.append(Prim(d=rounded_rect_d(lx - 6.2, sy - 2.2, 22.4, 2.2, 1.0), fill="#1D2C3A", opacity=0.45, bone_id="hips"))
        else:
            fh = 9.6 if ang == "front" else 10.8
            fw = 20.0 if ang == "back" else 22.0
            out.append(Prim(d=rounded_rect_d(lx - fw * 0.5, sy - 10.8, fw, fh, 4.8), fill=ft, bone_id="hips"))
    return out


def bw_bare_arms(s: SpeciesSpec, ang: str) -> list[Prim]:
    ny, sy = s.neck_y, s.shoulder_y + 4.0
    if ang == "3q":
        far = [
            Prim(d=f"{move(148, ny + 8)} {cubic(164, ny + 14, 173, sy + 26, 172, sy + 43)} {line(158, sy + 45)} {cubic(157, sy + 29, 153, sy + 18, 148, ny + 8)} Z", fill=BW_FAR, bone_id="arm_r"),
            *bw_paw_prims(165.5, sy + 46.5, bone_id="arm_r", facing="3q", far=True, scale=0.86),
        ]
        near = [
            Prim(d=f"{move(105, ny + 7)} {cubic(87, ny + 12, 76, sy + 26, 79, sy + 43)} {cubic(81, sy + 52, 88, sy + 57, 97, sy + 59)} {line(113, sy + 55)} {cubic(105, sy + 43, 103, sy + 30, 105, ny + 7)} Z", grad=lin_grad(78, ny + 7, 113, sy + 59, BW_HI, BW_MID, BW_LO), bone_id="arm_l"),
            *bw_paw_prims(105.0, sy + 60.0, bone_id="arm_l", facing="3q", scale=0.94),
        ]
        return far + near
    if ang == "prof":
        return [
            Prim(d=f"{move(116, ny + 8)} {cubic(101, ny + 13, 95, sy + 26, 101, sy + 42)} {cubic(107, sy + 52, 125, sy + 56, 145, sy + 52)} {line(144, sy + 37)} {cubic(130, sy + 37, 125, sy + 31, 126, ny + 16)} Z", grad=lin_grad(97, ny + 8, 145, sy + 54, BW_HI, BW_MID, BW_LO), bone_id="arm_l"),
            *bw_paw_prims(150.5, sy + 44.0, bone_id="arm_l", facing="3q", scale=0.92),
        ]
    out: list[Prim] = []
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        sx = 128.0 + side * 28.0
        wx = 128.0 + side * 49.0
        wy = sy + 45.5
        d = f"{move(sx, ny + 7)} {cubic(sx + side * 16, ny + 11, wx + side * 7, sy + 21, wx + side * 7, wy)} {line(wx - side * 9, wy)} {cubic(wx - side * 7, sy + 27, sx - side * 2, sy + 18, sx, ny + 7)} Z"
        out.append(Prim(d=d, grad=lin_grad(sx - 9, ny + 7, wx + 9, wy, BW_HI if side < 0 else BW_MID, BW_MID, BW_LO), bone_id=bid))
        out.extend(bw_paw_prims(wx - side * 1.0, wy + 4.5, bone_id=bid, facing="back" if ang == "back" else "3q", scale=0.90))
    return out


def _trench_sleeve_3q_near(ny: float, sy: float) -> list[Prim]:
    cast_sh = f"{move(89.0, ny + 14.0)} {cubic(83.0, sy + 20.0, 87.0, sy + 44.0, 99.0, sy + 64.0)} {line(122.0, sy + 61.0)} {cubic(115.0, sy + 44.0, 115.0, sy + 22.0, 113.0, ny + 16.0)} Z"
    sleeve_d = (
        f"{move(105.0, ny + 3.0)} {cubic(88.0, ny + 7.0, 77.0, sy + 20.0, 79.0, sy + 38.0)} "
        f"{cubic(81.0, sy + 50.0, 89.0, sy + 57.0, 98.0, sy + 61.5)} {line(118.0, sy + 57.5)} "
        f"{cubic(112.5, sy + 45.0, 110.5, sy + 32.0, 110.0, sy + 20.0)} {cubic(109.5, ny + 14.0, 110.0, ny + 6.0, 105.0, ny + 3.0)} Z"
    )
    hi_plane = f"{move(100.5, ny + 7.0)} {cubic(89.0, ny + 10.0, 81.0, sy + 22.0, 83.0, sy + 38.0)} {quad(87.0, sy + 50.0, 92.0, sy + 53.0)} {cubic(89.0, sy + 38.0, 91.5, sy + 22.0, 100.5, ny + 7.0)} Z"
    fold = f"{move(99.5, sy + 27.5)} {quad(109.5, sy + 31.0, 111.0, sy + 34.5)} {quad(104.0, sy + 33.5, 99.5, sy + 27.5)} Z"
    return [
        Prim(d=cast_sh, fill=TR_SH, opacity=0.22, bone_id="arm_l"),
        Prim(d=sleeve_d, grad=lin_grad(78.0, ny + 4.0, 119.0, sy + 60.0, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=hi_plane, fill=CREAM_HI, opacity=0.24, bone_id="arm_l"),
        Prim(d=fold, fill=TR_DK, opacity=0.38, bone_id="arm_l"),
        Prim(d=rounded_rect_d(96.0, sy + 50.8, 22.0, 9.2, 3.6), grad=lin_grad(96.0, sy + 50.8, 118.0, sy + 60.0, TR_MID, TR_LO, TR_DK), bone_id="arm_l"),
        Prim(d=rounded_rect_d(95.0, sy + 48.0, 16.4, 4.4, 2.0), fill=TR_BELT, bone_id="arm_l"),
        Prim(d=ellipse_d(108.4, sy + 50.2, 2.1, 2.1), fill=HORN_DK, bone_id="arm_l"),
        Prim(d=ellipse_d(107.8, sy + 49.6, 0.75, 0.7), fill=HORN_HI, bone_id="arm_l"),
        Prim(d=ellipse_d(108.4, sy + 65.5, 9.8, 7.4), fill=TR_SH, opacity=0.18, bone_id="arm_l"),
        *bw_paw_prims(107.0, sy + 62.5, bone_id="arm_l", facing="3q", scale=0.96),
    ]


def _trench_sleeve_3q_far(ny: float, sy: float) -> list[Prim]:
    far_sl = f"{move(148.0, ny + 6.0)} {cubic(163.0, ny + 13.0, 174.0, sy + 21.0, 175.0, sy + 35.0)} {quad(175.5, sy + 44.0, 170.5, sy + 49.0)} {line(157.5, sy + 47.0)} {cubic(156.5, sy + 32.0, 152.5, sy + 18.0, 148.0, ny + 6.0)} Z"
    return [
        Prim(d=far_sl, grad=lin_grad(150.0, ny + 6.0, 175.0, sy + 49.0, TR_MID, TR_LO, "#684B2C"), bone_id="arm_r"),
        Prim(d=rounded_rect_d(157.2, sy + 42.0, 16.4, 7.2, 3.0), fill="#5E4326", bone_id="arm_r"),
        Prim(d=rounded_rect_d(158.5, sy + 39.2, 12.2, 3.6, 1.6), fill=TR_BELT, bone_id="arm_r"),
        *bw_paw_prims(166.0, sy + 50.5, bone_id="arm_r", facing="3q", far=True, scale=0.86),
    ]


def _trench_sleeve_prof_near(ny: float, sy: float) -> list[Prim]:
    cast_sh = f"{move(111.0, ny + 12.0)} {cubic(101.0, sy + 19.0, 106.0, sy + 42.0, 128.0, sy + 57.0)} {line(158.0, sy + 54.0)} {cubic(144.0, sy + 39.0, 136.0, sy + 22.0, 132.0, ny + 14.0)} Z"
    sleeve_d = (
        f"{move(116.0, ny + 4.5)} {cubic(100.0, ny + 8.5, 94.5, sy + 22.0, 100.5, sy + 38.0)} "
        f"{cubic(105.0, sy + 50.0, 123.0, sy + 56.0, 146.0, sy + 53.5)} {line(145.5, sy + 37.0)} "
        f"{cubic(131.0, sy + 36.0, 126.0, sy + 30.0, 127.0, sy + 18.0)} {cubic(128.0, ny + 11.0, 124.5, ny + 5.5, 116.0, ny + 4.5)} Z"
    )
    hi_plane = f"{move(114.0, ny + 7.5)} {cubic(103.0, ny + 11.0, 99.0, sy + 24.0, 104.0, sy + 37.0)} {quad(108.0, sy + 43.5, 114.0, sy + 42.0)} {cubic(109.5, sy + 30.0, 110.5, sy + 16.0, 114.0, ny + 7.5)} Z"
    fold = f"{move(115.5, sy + 30.0)} {quad(125.0, sy + 34.5, 129.0, sy + 38.5)} {quad(119.5, sy + 38.0, 115.5, sy + 30.0)} Z"
    return [
        Prim(d=cast_sh, fill=TR_SH, opacity=0.22, bone_id="arm_l"),
        Prim(d=sleeve_d, grad=lin_grad(97.0, ny + 4.5, 147.0, sy + 55.0, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=hi_plane, fill=CREAM_HI, opacity=0.24, bone_id="arm_l"),
        Prim(d=fold, fill=TR_DK, opacity=0.40, bone_id="arm_l"),
        Prim(d=rounded_rect_d(140.0, sy + 35.8, 9.2, 20.4, 3.6), grad=lin_grad(140.0, sy + 35.8, 149.2, sy + 56.0, TR_MID, TR_LO, TR_DK), bone_id="arm_l"),
        Prim(d=rounded_rect_d(135.4, sy + 37.2, 4.6, 16.2, 1.8), fill=TR_BELT, bone_id="arm_l"),
        Prim(d=ellipse_d(137.8, sy + 47.8, 2.0, 2.0), fill=HORN_DK, bone_id="arm_l"),
        Prim(d=ellipse_d(137.2, sy + 47.2, 0.7, 0.65), fill=HORN_HI, bone_id="arm_l"),
        *bw_paw_prims(153.0, sy + 44.0, bone_id="arm_l", facing="3q", scale=0.92),
    ]


def _trench_sleeves_back(s: SpeciesSpec, ny: float, sy: float) -> list[Prim]:
    out: list[Prim] = []
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        sx = 128.0 + side * 28.0
        wx = 128.0 + side * 49.0
        wy = sy + 47.5
        sl_d = (
            f"{move(sx - side * 4.4, ny + 3.8)} {cubic(sx + side * 14.5, ny + 7.0, wx + side * 10.5, sy + 20.0, wx + side * 9.5, wy)} "
            f"{line(wx - side * 9.5, wy)} {cubic(wx - side * 7.5, sy + 26.0, sx - side * 2.2, sy + 16.0, sx - side * 4.4, ny + 3.8)} Z"
        )
        g_hi, g_mid, g_lo = (TR_HI, TR_MID, TR_LO) if side < 0 else (TR_MID, TR_LO, TR_DK)
        out.extend([
            Prim(d=sl_d, grad=lin_grad(sx - 10, ny + 3, wx + 10, wy, g_hi, g_mid, g_lo), bone_id=bid),
            Prim(d=rounded_rect_d(wx - 9.8, wy - 7.8, 19.6, 8.2, 3.2), fill=TR_DK, bone_id=bid),
            Prim(d=rounded_rect_d(wx - 8.4, wy - 10.8, 12.2, 4.0, 1.8), fill=TR_BELT, bone_id=bid),
            Prim(d=ellipse_d(wx + side * 2.2, wy - 8.8, 1.8, 1.8), fill=HORN_DK, bone_id=bid),
            *bw_paw_prims(wx, wy + 5.0, bone_id=bid, facing="back", scale=0.90),
        ])
    return out


def bw_trench_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    cx, ny, sy, wy, hem_y = 128.0, s.neck_y + (1.0 if ang != "back" else 0.0), s.shoulder_y + 4.0, s.waist_y - 3.0, 274.0
    if ang == "3q":
        coat_d = (
            f"{move(cx - 22.5, ny + 1.2)} {cubic(cx - 35.5, ny + 5.5, cx - 39.0, wy - 10.0, cx - 38.0, wy + 3.5)} "
            f"{cubic(cx - 43.0, wy + 22.0, cx - 47.0, hem_y - 14.0, cx - 45.0, hem_y)} "
            f"{quad(cx + 6.0, hem_y + 9.0, cx + 43.0, hem_y - 1.5)} "
            f"{cubic(cx + 46.5, hem_y - 22.0, cx + 41.0, wy + 18.0, cx + 36.0, wy + 2.0)} "
            f"{cubic(cx + 38.0, wy - 14.0, cx + 32.0, ny + 6.0, cx + 21.0, ny + 1.2)} Z"
        )
        right_sh = f"{move(cx + 21.5, ny + 16.0)} {cubic(cx + 34.0, wy - 8.0, cx + 41.0, hem_y - 24.0, cx + 42.0, hem_y - 2.0)} {line(cx + 26.5, hem_y + 3.0)} {cubic(cx + 26.5, hem_y - 26.0, cx + 23.0, wy + 4.0, cx + 21.5, ny + 16.0)} Z"
        return SpeciesFit(paths=[
            *_trench_sleeve_3q_far(ny, sy),
            Prim(d=coat_d, grad=lin_grad(cx - 46, ny, cx + 46, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
            Prim(d=right_sh, fill=TR_SH, opacity=0.16, bone_id="torso"),
            Prim(d=f"{move(cx - 21, ny)} {quad(cx + 4, ny + 15, cx + 22, ny)} Z", fill=TR_SH, opacity=0.22, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 4.5, ny + 10.0, 12.0, hem_y - ny - 7.0, 2.0), fill=PLACKET, bone_id="torso"),
            Prim(d=f"{move(cx - 12, ny + 2)} {line(cx - 2, ny + 28)} {line(cx + 6.0, ny + 34)} {line(cx + 6.0, ny + 11)} Z", fill="#F0DBB8", bone_id="torso"),
            Prim(d=f"{move(cx + 22, ny + 2)} {line(cx + 22, ny + 28)} {line(cx + 15.0, ny + 34)} {line(cx + 15.0, ny + 11)} Z", fill="#D6B98C", bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 37.5, wy + 5.8, 74.5, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 38.5, wy, 76.5, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 3.5, wy - 1.4, 11.4, 11.4, 3.2), fill="#D8BA8E", bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 6.2, wy + 1.4, 5.8, 5.8, 1.4), fill=TR_BELT, bone_id="torso"),
            Prim(d=" ".join(ellipse_d(bx, by, 2.6, 2.6) for bx in (cx - 1.5, cx + 21.0) for by in (wy + 17.5, wy + 33.5)), fill=HORN_DK, bone_id="torso"),
            Prim(d=" ".join(ellipse_d(bx - 0.7, by - 0.7, 0.9, 0.85) for bx in (cx - 1.5, cx + 21.0) for by in (wy + 17.5, wy + 33.5)), fill=HORN_HI, bone_id="torso"),
            Prim(d=f"{move(cx - 44.0, hem_y - 3)} {quad(cx + 4, hem_y + 4, cx + 41.5, hem_y - 3)} {line(cx + 41.5, hem_y + 1)} {quad(cx + 4, hem_y + 9, cx - 44.0, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
            *_trench_sleeve_3q_near(ny, sy),
        ])
    if ang == "prof":
        coat_d = (
            f"{move(111.0, ny + 1.2)} {cubic(92.0, ny + 6.5, 89.0, wy - 8.0, 93.0, wy + 4.0)} "
            f"{cubic(86.5, wy + 24.0, 83.0, hem_y - 14.0, 87.0, hem_y)} "
            f"{quad(128.0, hem_y + 8.0, 166.5, hem_y - 1.0)} "
            f"{cubic(170.0, hem_y - 20.0, 166.0, wy + 18.0, 159.5, wy + 2.0)} "
            f"{cubic(162.5, wy - 16.0, 156.5, ny + 14.0, 144.0, ny + 1.2)} Z"
        )
        return SpeciesFit(paths=[
            Prim(d=coat_d, grad=lin_grad(85.0, ny, 169.0, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
            Prim(d=f"{move(111, ny)} {quad(128, ny + 14, 145, ny)} Z", fill=TR_SH, opacity=0.22, bone_id="torso"),
            Prim(d=f"{move(145, ny + 1)} {line(154, ny + 1)} {line(159, ny + 26)} {line(148, ny + 27)} Z", fill=PLACKET, bone_id="torso"),
            Prim(d=f"{move(134, ny + 2)} {line(148, ny + 2)} {line(157, ny + 28)} {line(142, ny + 34)} Z", fill="#F0DBB8", bone_id="torso"),
            Prim(d=rounded_rect_d(91.5, wy + 5.6, 68.0, 3.6, 1.5), fill=TR_SH, opacity=0.20, bone_id="torso"),
            Prim(d=rounded_rect_d(91.0, wy, 68.5, 8.4, 3.6), fill=TR_BELT, bone_id="torso"),
            Prim(d=rounded_rect_d(147.5, wy - 1.2, 10.0, 10.8, 3.0), fill="#D8BA8E", bone_id="torso"),
            Prim(d=rounded_rect_d(132.0, wy + 19.0, 21.5, 5.4, 2.2), fill=TR_DK, opacity=0.68, bone_id="torso"),
            Prim(d=f"{move(87.0, hem_y - 3)} {quad(128, hem_y + 4, 165.0, hem_y - 3)} {line(165.0, hem_y + 1)} {quad(128, hem_y + 8, 87.0, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
            *_trench_sleeve_prof_near(ny, sy),
        ])
    coat_d = (
        f"{move(cx - 23.0, ny)} {cubic(cx - 36.0, ny + 5.5, cx - 39.5, wy - 10.0, cx - 38.5, wy + 4.0)} "
        f"{cubic(cx - 43.5, wy + 22.0, cx - 47.5, hem_y - 16.0, cx - 45.0, hem_y)} "
        f"{quad(cx, hem_y + 8.0, cx + 45.0, hem_y)} "
        f"{cubic(cx + 47.5, hem_y - 16.0, cx + 43.5, wy + 22.0, cx + 38.5, wy + 4.0)} "
        f"{cubic(cx + 39.5, wy - 10.0, cx + 36.0, ny + 5.5, cx + 23.0, ny)} Z"
    )
    return SpeciesFit(paths=[
        Prim(d=coat_d, grad=lin_grad(cx - 46, ny, cx + 46, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
        *_trench_sleeves_back(s, ny, sy),
        Prim(d=f"{move(cx - 36.0, ny + 22)} {quad(cx, ny + 38, cx + 36.0, ny + 22)} {line(cx + 34.0, ny + 27)} {quad(cx, ny + 42, cx - 34.0, ny + 27)} Z", fill=TR_SH, opacity=0.18, bone_id="torso"),
        Prim(d=f"{move(cx - 36.0, ny + 2)} {quad(cx, ny + 18, cx + 36.0, ny + 2)} {line(cx + 36.0, ny + 23)} {quad(cx, ny + 37, cx - 36.0, ny + 23)} Z", grad=lin_grad(cx - 36, ny + 2, cx + 36, ny + 36, "#F0DAB5", TR_MID), bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 1.4, hem_y - 34, 2.8, 35, 1.2), fill=TR_DK, opacity=0.55, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 38.0, wy + 5.8, 76.0, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 39.5, wy, 79.0, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
        Prim(d=f"{move(cx - 4.4, wy + 5.0)} {line(cx - 13.5, wy + 24.5)} {line(cx - 5.5, wy + 26.5)} {line(cx + 0.5, wy + 6.0)} Z", fill=TR_LO, bone_id="torso"),
        Prim(d=f"{move(cx + 4.4, wy + 5.0)} {line(cx + 14.0, wy + 24.5)} {line(cx + 6.0, wy + 26.5)} {line(cx - 0.5, wy + 6.0)} Z", fill=TR_DK, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 5.2, wy - 0.8, 10.4, 9.8, 3.4), fill="#C9A87C", bone_id="torso"),
        Prim(d=f"{move(cx - 32, ny + 8)} {quad(cx - 12, ny + 14, cx - 2, ny + 16)} {quad(cx - 14, ny + 18, cx - 32, ny + 13)} Z", fill=CREAM_HI, opacity=0.22, bone_id="torso"),
    ])


def bw_front_trench_fit(s: SpeciesSpec) -> SpeciesFit:
    cx, ny, sy, wy, hem_y = 128.0, s.neck_y, s.shoulder_y + 4.0, s.waist_y - 3.0, 274.0
    coat_d = (
        f"{move(cx - 23, ny)} {cubic(cx - 36.0, ny + 5.5, cx - 39.5, wy - 10, cx - 38.5, wy + 4)} "
        f"{cubic(cx - 43.5, wy + 24, cx - 47.5, hem_y - 14, cx - 44.5, hem_y)} "
        f"{quad(cx, hem_y + 8, cx + 44.5, hem_y)} "
        f"{cubic(cx + 47.5, hem_y - 14, cx + 43.5, wy + 24, cx + 38.5, wy + 4)} "
        f"{cubic(cx + 39.5, wy - 10, cx + 36.0, ny + 5.5, cx + 23, ny)} Z"
    )
    sl_l = f"{move(cx - 27.0, ny + 3.5)} {cubic(cx - 44.0, ny + 9, cx - 54.0, sy + 24, cx - 53.0, sy + 45.5)} {line(cx - 38.5, sy + 46.5)} {cubic(cx - 37.5, sy + 29, cx - 33.5, sy + 18, cx - 27.0, ny + 3.5)} Z"
    sl_r = f"{move(cx + 27.0, ny + 3.5)} {cubic(cx + 45.0, ny + 9, cx + 57.5, sy + 20, cx + 58.5, sy + 40)} {line(cx + 44.0, sy + 44)} {cubic(cx + 42.0, sy + 27, cx + 35.0, sy + 18, cx + 27.0, ny + 3.5)} Z"
    return SpeciesFit(paths=[
        Prim(d=sl_l, grad=lin_grad(cx - 54, ny + 3.5, cx - 27, sy + 46.5, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=rounded_rect_d(cx - 54.5, sy + 40.5, 17.6, 7.6, 3.0), fill=TR_DK, bone_id="arm_l"),
        Prim(d=rounded_rect_d(cx - 53.0, sy + 37.8, 12.2, 3.8, 1.6), fill=TR_BELT, bone_id="arm_l"),
        *bw_paw_prims(cx - 45.8, sy + 51.5, bone_id="arm_l", facing="back", scale=0.90),
        Prim(d=sl_r, grad=lin_grad(cx + 27, ny + 3.5, cx + 58, sy + 44, TR_MID, TR_LO, TR_DK), bone_id="arm_r"),
        Prim(d=rounded_rect_d(cx + 42.5, sy + 35.8, 17.6, 7.6, 3.0), fill=TR_DK, bone_id="arm_r"),
        Prim(d=rounded_rect_d(cx + 44.0, sy + 33.0, 12.2, 3.8, 1.6), fill=TR_BELT, bone_id="arm_r"),
        *bw_paw_prims(cx + 51.5, sy + 46.5, bone_id="arm_r", facing="3q", scale=0.90),
        Prim(d=coat_d, grad=lin_grad(cx - 46, ny, cx + 46, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
        Prim(d=f"{move(cx - 22, ny)} {quad(cx, ny + 14, cx + 22, ny)} Z", fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 6.0, ny + 12, 12.0, hem_y - ny - 9, 2.0), fill=PLACKET, bone_id="torso"),
        Prim(d=f"{move(cx - 21, ny + 1)} {line(cx - 12.0, ny + 30)} {line(cx - 4.5, ny + 35)} {line(cx - 4.5, ny + 11)} Z", fill="#F0DBB8", bone_id="torso"),
        Prim(d=f"{move(cx + 21, ny + 1)} {line(cx + 12.0, ny + 30)} {line(cx + 4.5, ny + 35)} {line(cx + 4.5, ny + 11)} Z", fill="#D6B98C", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 38.5, wy + 5.8, 77.0, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 39.5, wy, 79.0, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 6.0, wy - 1.4, 12.0, 11.4, 3.2), fill="#D8BA8E", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 3.0, wy + 1.4, 6.0, 5.8, 1.4), fill=TR_BELT, bone_id="torso"),
        Prim(d=" ".join(ellipse_d(bx, by, 2.6, 2.6) for bx in (cx - 14.2, cx + 14.2) for by in (wy + 17.5, wy + 33.5)), fill=HORN_DK, bone_id="torso"),
        Prim(d=" ".join(ellipse_d(bx - 0.7, by - 0.7, 0.9, 0.85) for bx in (cx - 14.2, cx + 14.2) for by in (wy + 17.5, wy + 33.5)), fill=HORN_HI, bone_id="torso"),
        Prim(d=f"{move(cx - 44.0, hem_y - 3)} {quad(cx, hem_y + 4, cx + 44.0, hem_y - 3)} {line(cx + 44.0, hem_y + 1)} {quad(cx, hem_y + 9, cx - 44.0, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
    ])


def bw_coffee_cup_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    if ang == "back":
        return SpeciesFit(hidden=True)
    sy = s.shoulder_y + 4.0
    cx, cy = (159.0, sy + 40.5) if ang == "prof" else (169.0, sy + 45.2)
    return SpeciesFit(paths=[
        Prim(d=f"{move(cx - 7.5, cy - 7.5)} {cubic(cx - 14.5, cy - 6.5, cx - 14.5, cy + 5.5, cx - 6.8, cy + 6.2)} {line(cx - 6.8, cy + 3.2)} {cubic(cx - 10.6, cy + 2.4, cx - 10.6, cy - 3.6, cx - 6.8, cy - 4.4)} Z", fill="#C9B79F", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 8.2, cy - 9.8, 16.4, 18.6, 4.2), grad=lin_grad(cx - 8, cy - 10, cx + 8, cy + 9, CREAM_HI, "#F5EADC", "#C9B79F"), bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 8.6, cy - 3.8, 17.2, 8.0, 1.6), fill=PLACKET, bone_id="torso"),
        Prim(d=ellipse_d(cx, cy - 9.8, 8.2, 2.7), fill="#6B3F28", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 6.2, cy - 7.8, 2.8, 12.6, 1.2), fill=CREAM_HI, opacity=0.45, bone_id="torso"),
        Prim(d=ellipse_d(cx - 5.2, cy - 0.8, 4.8, 3.6), fill=BW_PW_MID, bone_id="torso"),
        Prim(d=ellipse_d(cx + 0.8, cy + 1.8, 3.4, 2.3), fill=BW_PW_HI, bone_id="torso"),
        Prim(d=ellipse_d(cx - 0.2, cy + 4.4, 2.8, 2.0), fill=BW_PW_MID, bone_id="torso"),
        Prim(d=f"{move(cx - 2.0, cy - 14.5)} {quad(cx - 5.5, cy - 22.0, cx - 0.5, cy - 28.5)} {quad(cx - 2.0, cy - 21.5, cx + 1.0, cy - 14.5)} Z", fill=CREAM_HI, opacity=0.68, bone_id="torso"),
        Prim(d=f"{move(cx + 2.6, cy - 13.5)} {quad(cx + 6.2, cy - 19.0, cx + 3.0, cy - 24.5)} {quad(cx + 3.4, cy - 18.8, cx + 0.8, cy - 13.5)} Z", fill=CREAM_HI, opacity=0.46, bone_id="torso"),
    ])


def bw_beret_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    """True 3D Parisian wool beret seated snugly on #28 Blue Whale's broad rounded dome (z=150 > head=60)."""
    cx = 128.0
    if ang == "front":
        dy = 3.5
        band_d = f"{move(cx - 41.0, 74.0 + dy)} {quad(cx, 65.5 + dy, cx + 41.0, 69.5 + dy)} {line(cx + 40.0, 74.8 + dy)} {quad(cx, 71.0 + dy, cx - 40.0, 79.0 + dy)} Z"
        sh_d = f"{move(cx - 40.0, 79.0 + dy)} {quad(cx, 71.0 + dy, cx + 40.0, 74.8 + dy)} {quad(cx, 75.5 + dy, cx - 40.0, 82.8 + dy)} Z"
        dome_d = (
            f"{move(cx - 42.5, 74.0 + dy)} {cubic(cx - 53.0, 60.0 + dy, cx - 35.0, 45.5 + dy, cx + 2.0, 46.0 + dy)} "
            f"{cubic(cx + 38.0, 46.5 + dy, cx + 53.5, 57.5 + dy, cx + 42.5, 69.5 + dy)} {quad(cx, 65.5 + dy, cx - 42.5, 74.0 + dy)} Z"
        )
        hi_d = f"{move(cx - 35.5, 64.5 + dy)} {cubic(cx - 28.0, 52.0 + dy, cx - 2.0, 49.0 + dy, cx + 22.0, 53.0 + dy)} {cubic(cx, 54.0 + dy, cx - 19.0, 57.0 + dy, cx - 29.0, 65.5 + dy)} Z"
        stem_d = f"{move(cx + 1.5, 46.5 + dy)} {quad(cx + 4.8, 39.5 + dy, cx + 10.6, 40.5 + dy)} {quad(cx + 11.2, 42.8 + dy, cx + 8.8, 43.4 + dy)} {quad(cx + 5.8, 43.0 + dy, cx + 4.5, 47.2 + dy)} Z"
        return SpeciesFit(z_offset=0, paths=[
            Prim(d=sh_d, fill="#241923", opacity=0.24),
            Prim(d=dome_d, grad=lin_grad(cx - 50, 45 + dy, cx + 50, 75 + dy, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.30),
            Prim(d=band_d, grad=lin_grad(cx - 41, 66 + dy, cx + 41, 79 + dy, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])
    if ang in ("3q", "prof"):
        dx = -4.5 if ang == "3q" else -2.5
        dy = 11.0
        band_d = f"{move(88.0 + dx, 76.0 + dy)} {quad(126.0 + dx, 67.5 + dy, 163.5 + dx, 73.5 + dy)} {line(162.0 + dx, 78.7 + dy)} {quad(126.0 + dx, 73.0 + dy, 89.0 + dx, 81.3 + dy)} Z"
        sh_d = f"{move(89.0 + dx, 81.3 + dy)} {quad(126.0 + dx, 73.0 + dy, 162.0 + dx, 78.7 + dy)} {quad(126.0 + dx, 77.5 + dy, 89.0 + dx, 84.5 + dy)} Z"
        dome_d = (
            f"{move(87.0 + dx, 76.0 + dy)} {cubic(73.0 + dx, 64.0 + dy, 86.0 + dx, 46.5 + dy, 122.0 + dx, 47.0 + dy)} "
            f"{cubic(154.0 + dx, 47.5 + dy, 173.5 + dx, 58.5 + dy, 164.5 + dx, 73.5 + dy)} {quad(126.0 + dx, 67.5 + dy, 87.0 + dx, 76.0 + dy)} Z"
        )
        hi_d = f"{move(90.0 + dx, 65.0 + dy)} {cubic(98.5 + dx, 53.0 + dy, 125.0 + dx, 51.0 + dy, 145.0 + dx, 56.0 + dy)} {cubic(123.5 + dx, 56.0 + dy, 106.0 + dx, 59.0 + dy, 95.0 + dx, 67.0 + dy)} Z"
        stem_d = f"{move(118.0 + dx, 47.5 + dy)} {quad(114.5 + dx, 40.5 + dy, 108.5 + dx, 41.5 + dy)} {quad(108.5 + dx, 43.8 + dy, 111.2 + dx, 44.2 + dy)} {quad(114.8 + dx, 43.8 + dy, 116.2 + dx, 48.3 + dy)} Z"
        return SpeciesFit(z_offset=0, paths=[
            Prim(d=sh_d, fill="#241923", opacity=0.24),
            Prim(d=dome_d, grad=lin_grad(74 + dx, 46 + dy, 171 + dx, 79 + dy, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.30),
            Prim(d=band_d, grad=lin_grad(88 + dx, 67 + dy, 163 + dx, 82 + dy, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])
    dy = 3.5
    sh_d = f"{move(cx - 41.5, 79.0 + dy)} {quad(cx, 72.2 + dy, cx + 41.5, 77.0 + dy)} {quad(cx, 78.0 + dy, cx - 41.5, 83.2 + dy)} Z"
    band_d = f"{move(cx - 42.0, 74.0 + dy)} {quad(cx, 67.2 + dy, cx + 42.0, 71.8 + dy)} {line(cx + 41.2, 77.4 + dy)} {quad(cx, 73.0 + dy, cx - 41.2, 79.4 + dy)} Z"
    dome_d = (
        f"{move(cx - 43.0, 74.0 + dy)} {cubic(cx - 53.5, 59.5 + dy, cx - 35.5, 45.0 + dy, cx + 2.0, 45.5 + dy)} "
        f"{cubic(cx + 37.5, 46.0 + dy, cx + 53.5, 57.5 + dy, cx + 43.0, 71.8 + dy)} {quad(cx, 67.2 + dy, cx - 43.0, 74.0 + dy)} Z"
    )
    hi_d = f"{move(cx - 35.0, 64.0 + dy)} {cubic(cx - 27.5, 51.5 + dy, cx - 2.0, 48.5 + dy, cx + 21.0, 52.0 + dy)} {cubic(cx, 53.0 + dy, cx - 18.0, 56.0 + dy, cx - 28.5, 65.0 + dy)} Z"
    stem_d = f"{move(cx - 1.5, 46.0 + dy)} {quad(cx - 4.8, 39.5 + dy, cx - 10.6, 40.5 + dy)} {quad(cx - 11.2, 42.8 + dy, cx - 8.8, 43.4 + dy)} {quad(cx - 5.8, 43.0 + dy, cx - 4.5, 47.0 + dy)} Z"
    return SpeciesFit(z_offset=0, paths=[
        Prim(d=sh_d, fill="#241923", opacity=0.24),
        Prim(d=dome_d, grad=lin_grad(cx - 51, 45 + dy, cx + 51, 77 + dy, "accent_primary:+0.22", "accent_primary:-0.04", "accent_primary:-0.28")),
        Prim(d=hi_d, fill=CREAM_HI, opacity=0.22),
        Prim(d=band_d, grad=lin_grad(cx - 41, 67 + dy, cx + 41, 80 + dy, "accent_primary:-0.18", "accent_primary:-0.36")),
        Prim(d=stem_d, fill="accent_primary:-0.36"),
    ])
