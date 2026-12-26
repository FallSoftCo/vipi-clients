"""Gold-standard Mobbin-grounded multi-angle fits & bare anatomy for #10 Corgi.

- Beloved Pembroke Welsh Corgi golden-ginger coat, crisp ivory chest bib/paws & fluffy loaf rump
- Outward-flared arms with waist air gap (FRONT/BACK) & bent near arm + cast shadow + far arm (3/4 R/PROFILE)
- Tailored A-line trench coat (guava-berry placket) + cuff straps + white corgi paws + held mug
- True 3D-coherent Parisian wool beret with large triangular corgi ears:
    FRONT: head(60) < beret(62) < ears(63)
    3/4 R & PROFILE: far ear_r(59) < head(60) < beret(62) < near ear_l(63)
    BACK: beret(150) > head(60) > ears(59)
- Exact GROUND_Y=318.0 dead-flat soles (bare paws + hiking boots), zero duplicate sneaker, zero strokes (0)
"""

from __future__ import annotations

from ...geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d
from ...schema import CREAM_HI, Prim, SpeciesFit, lin_grad
from ...species_registry import SpeciesSpec

CG_HI = "#E6A960"
CG_MID = "#D9974A"
CG_LO = "#A66A28"
CG_FAR = "#8B5620"
CG_WH_HI = "#FFFDF9"
CG_WH_MID = "#F4EBDD"
CG_WH_LO = "#DACBB6"
CG_WH_FAR = "#DCD0BE"

TR_HI = "#EAD3AD"
TR_MID = "#CFAF83"
TR_LO = "#A38155"
TR_DK = "#7A5B37"
TR_BELT = "#B38E60"
TR_SH = "#332320"
HORN_DK = "#4A2E26"
HORN_HI = "#9C7458"


def corgi_paw_prims(
    px: float, py: float, *, bone_id: str, facing: str = "3q", far: bool = False, scale: float = 1.0,
) -> list[Prim]:
    hi = CG_WH_FAR if far else CG_WH_HI
    mid = "#C8B8A2" if far else CG_WH_MID
    lo = "#A9967F" if far else CG_WH_LO
    s = scale
    if facing == "back":
        d = (
            f"{move(px - 7.4 * s, py - 4.0 * s)} "
            f"{cubic(px - 9.8 * s, py + 2.0 * s, px - 8.6 * s, py + 9.0 * s, px - 1.6 * s, py + 10.6 * s)} "
            f"{cubic(px + 2.8 * s, py + 11.0 * s, px + 8.8 * s, py + 9.0 * s, px + 8.6 * s, py + 2.0 * s)} "
            f"{cubic(px + 8.6 * s, py - 1.8 * s, px + 6.0 * s, py - 4.2 * s, px + 5.2 * s, py - 4.2 * s)} Z"
        )
        return [
            Prim(d=d, grad=lin_grad(px - 8 * s, py - 4 * s, px + 8 * s, py + 11 * s, hi, mid, lo), bone_id=bone_id),
            Prim(d=ellipse_d(px - 2.0 * s, py + 1.4 * s, 2.8 * s, 3.6 * s), fill=CREAM_HI, opacity=0.14 if far else 0.24, bone_id=bone_id),
        ]
    d = (
        f"{move(px - 7.0 * s, py - 4.2 * s)} "
        f"{cubic(px - 9.4 * s, py + 2.2 * s, px - 6.2 * s, py + 9.4 * s, px + 1.8 * s, py + 10.4 * s)} "
        f"{cubic(px + 7.8 * s, py + 10.8 * s, px + 10.6 * s, py + 6.2 * s, px + 9.8 * s, py + 1.6 * s)} "
        f"{cubic(px + 12.6 * s, py + 0.4 * s, px + 11.8 * s, py - 4.0 * s, px + 7.4 * s, py - 3.6 * s)} "
        f"{line(px + 5.8 * s, py - 4.2 * s)} Z"
    )
    return [
        Prim(d=d, grad=lin_grad(px - 8 * s, py - 4 * s, px + 11 * s, py + 10 * s, hi, mid, lo), bone_id=bone_id),
        Prim(d=ellipse_d(px - 1.4 * s, py + 1.6 * s, 3.2 * s, 3.6 * s), fill=CREAM_HI, opacity=0.16 if far else 0.26, bone_id=bone_id),
        Prim(d=ellipse_d(px + 4.4 * s, py + 7.4 * s, 0.9 * s, 2.1 * s), fill="#8D7A67", opacity=0.45, bone_id=bone_id),
    ]


def corgi_bare_torso(s: SpeciesSpec, ang: str) -> list[Prim]:
    cx, ny, wy, cy = 128.0, s.neck_y, s.waist_y, s.crotch_y + 4.0
    if ang == "prof":
        body = (
            f"{move(111, ny)} {cubic(94, ny + 14, 90, wy - 2, 96, cy - 10)} "
            f"{cubic(102, cy + 9, 138, cy + 10, 155, cy - 9)} "
            f"{cubic(165, wy + 8, 160, ny + 18, 144, ny)} Z"
        )
        bib = f"{move(134, ny + 4)} {cubic(155, ny + 16, 163, wy + 2, 154, cy - 11)} {cubic(145, cy - 3, 136, wy + 8, 134, ny + 4)} Z"
        return [
            Prim(d=body, grad=lin_grad(92, ny, 163, cy, CG_HI, CG_MID, CG_LO)),
            Prim(d=bib, grad=lin_grad(134, ny + 4, 161, cy - 9, CG_WH_HI, CG_WH_MID, CG_WH_LO)),
            Prim(d=f"{move(111, ny)} {quad(128, ny + 13, 144, ny)} Z", fill=TR_SH, opacity=0.22),
        ]
    if ang == "3q":
        body = (
            f"{move(cx - 21, ny)} {cubic(cx - 37, ny + 12, cx - 42, wy + 4, cx - 38, cy - 9)} "
            f"{cubic(cx - 32, cy + 9, cx + 30, cy + 10, cx + 37, cy - 9)} "
            f"{cubic(cx + 42, wy + 4, cx + 36, ny + 14, cx + 20, ny)} Z"
        )
        bib = (
            f"{move(cx - 4, ny + 4)} {cubic(cx + 21, ny + 12, cx + 32, wy + 6, cx + 25, cy - 8)} "
            f"{cubic(cx + 11, cy + 3, cx - 10, cy - 1, cx - 13, wy + 2)} {cubic(cx - 14, ny + 22, cx - 10, ny + 10, cx - 4, ny + 4)} Z"
        )
        return [
            Prim(d=body, grad=lin_grad(cx - 40, ny, cx + 40, cy, CG_HI, CG_MID, CG_LO)),
            Prim(d=bib, grad=lin_grad(cx - 11, ny + 4, cx + 27, cy - 4, CG_WH_HI, CG_WH_MID, CG_WH_LO)),
            Prim(d=f"{move(cx - 20, ny)} {quad(cx + 3, ny + 14, cx + 20, ny)} Z", fill=TR_SH, opacity=0.22),
        ]
    body = (
        f"{move(cx - 22, ny)} {cubic(cx - 38, ny + 12, cx - 43, wy + 6, cx - 39, cy - 9)} "
        f"{cubic(cx - 33, cy + 9, cx + 33, cy + 9, cx + 39, cy - 9)} "
        f"{cubic(cx + 43, wy + 6, cx + 38, ny + 12, cx + 22, ny)} Z"
    )
    prims = [Prim(d=body, grad=lin_grad(cx - 42, ny, cx + 42, cy, CG_HI, CG_MID, CG_LO))]
    if ang == "front":
        prims.append(Prim(
            d=f"{move(cx - 17, ny + 4)} {cubic(cx - 27, ny + 22, cx - 26, cy - 14, cx, cy - 1)} {cubic(cx + 26, cy - 14, cx + 27, ny + 22, cx + 17, ny + 4)} Z",
            grad=lin_grad(cx - 22, ny + 4, cx + 22, cy - 1, CG_WH_HI, CG_WH_MID, CG_WH_LO),
        ))
    else:
        prims.append(Prim(d=ellipse_d(cx - 11, wy - 4, 14, 22), fill=CG_HI, opacity=0.22))
    prims.append(Prim(d=f"{move(cx - 21, ny)} {quad(cx, ny + 13, cx + 21, ny)} Z", fill=TR_SH, opacity=0.20))
    return prims


def corgi_bare_legs_and_feet(s: SpeciesSpec, ang: str) -> list[Prim]:
    """Cute white-socked Corgi legs & paws, tucked strictly inside jeans & hiking boots at GROUND_Y=318.0."""
    cx = 128.0
    if ang == "3q":
        pairs = ((112.5, 318.0, True), (143.5, 318.0, False))
        hw_top, hw_bot = 9.0, 5.4
    elif ang == "prof":
        pairs = ((124.0, 318.0, True), (130.0, 318.0, False))
        hw_top, hw_bot = 8.8, 5.2
    else:
        pairs = ((cx - 16.5, 318.0, False), (cx + 16.5, 318.0, False))
        hw_top, hw_bot = 10.6, 8.2
    out: list[Prim] = []
    for lx, sy, is_far in pairs:
        f_hi = CG_FAR if is_far else CG_HI
        f_mid = CG_FAR if is_far else CG_MID
        ft_hi = CG_WH_FAR if is_far else CG_WH_HI
        ft_lo = "#A9967F" if is_far else CG_WH_LO
        leg_d = (
            f"{move(lx - hw_top, 248)} {cubic(lx - hw_top - 0.5, 272, lx - hw_bot - 1.0, 292, lx - hw_bot, sy - 8)} "
            f"{line(lx + hw_bot, sy - 8)} {cubic(lx + hw_bot + 1.0, 292, lx + hw_top + 0.5, 272, lx + hw_top, 248)} Z"
        )
        out.append(Prim(d=leg_d, grad=lin_grad(lx - hw_top, 248, lx + hw_top, sy - 8, f_hi, f_mid, CG_LO), bone_id="hips"))
        if ang in ("3q", "prof"):
            # Tucked cleanly inside hiking boots (heel lx-6.0, toe lx+16.2, sole 318.0!)
            ft_d = f"{move(lx - 6.0, sy)} {line(lx - 5.4, sy - 10.8)} {cubic(lx + 0.8, sy - 12.8, lx + 15.2, sy - 9.8, lx + 16.2, sy)} Z"
            out.append(Prim(d=ft_d, grad=lin_grad(lx - 6, sy - 12, lx + 16, sy, ft_hi, ft_lo), bone_id="hips"))
            out.append(Prim(d=rounded_rect_d(lx - 6.0, sy - 2.2, 22.2, 2.2, 1.0), fill="#8D7A67", opacity=0.45, bone_id="hips"))
        else:
            out.append(Prim(d=rounded_rect_d(lx - 10.2, sy - 11.2, 20.4, 11.2, 5.2), grad=lin_grad(lx - 10, sy - 11, lx + 10, sy, ft_hi, ft_lo), bone_id="hips"))
    return out


def corgi_bare_arms(s: SpeciesSpec, ang: str) -> list[Prim]:
    ny, sy = s.neck_y, s.shoulder_y + 4.0
    if ang == "3q":
        far = [
            Prim(d=f"{move(150, ny + 8)} {cubic(166, ny + 14, 176, sy + 26, 174, sy + 43)} {line(160, sy + 45)} {cubic(159, sy + 29, 154, sy + 18, 150, ny + 8)} Z", fill=CG_FAR, bone_id="arm_r"),
            *corgi_paw_prims(167.5, sy + 46.5, bone_id="arm_r", facing="3q", far=True, scale=0.88),
        ]
        near = [
            Prim(d=f"{move(105, ny + 7)} {cubic(86, ny + 12, 76, sy + 26, 79, sy + 43)} {cubic(81, sy + 52, 89, sy + 57, 99, sy + 59)} {line(115, sy + 54)} {cubic(107, sy + 42, 104, sy + 28, 105, ny + 7)} Z", grad=lin_grad(78, ny + 7, 115, sy + 59, CG_HI, CG_MID, CG_LO), bone_id="arm_l"),
            *corgi_paw_prims(106.5, sy + 59.5, bone_id="arm_l", facing="3q", scale=0.95),
        ]
        return far + near
    if ang == "prof":
        return [
            Prim(d=f"{move(116, ny + 8)} {cubic(100, ny + 13, 94, sy + 26, 100, sy + 42)} {cubic(106, sy + 52, 126, sy + 56, 146, sy + 51)} {line(145, sy + 36)} {cubic(132, sy + 36, 126, sy + 30, 127, ny + 16)} Z", grad=lin_grad(96, ny + 8, 146, sy + 54, CG_HI, CG_MID, CG_LO), bone_id="arm_l"),
            *corgi_paw_prims(152.0, sy + 43.0, bone_id="arm_l", facing="3q", scale=0.92),
        ]
    out: list[Prim] = []
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        sx = 128.0 + side * 26.0
        wx = 128.0 + side * 47.0
        wy = sy + 46.0
        d = f"{move(sx, ny + 7)} {cubic(sx + side * 16, ny + 11, wx + side * 6, sy + 21, wx + side * 6, wy)} {line(wx - side * 8, wy)} {cubic(wx - side * 6, sy + 27, sx - side * 2, sy + 18, sx, ny + 7)} Z"
        out.append(Prim(d=d, grad=lin_grad(sx - 8, ny + 7, wx + 8, wy, CG_HI if side < 0 else CG_MID, CG_MID, CG_LO), bone_id=bid))
        out.extend(corgi_paw_prims(wx - side * 1.0, wy + 4.5, bone_id=bid, facing="back" if ang == "back" else "3q", scale=0.92))
    return out


def _trench_sleeve_3q_near(ny: float, sy: float) -> list[Prim]:
    cast_sh = f"{move(88.0, ny + 14.0)} {cubic(82.0, sy + 20.0, 86.0, sy + 44.0, 100.0, sy + 64.0)} {line(124.0, sy + 61.0)} {cubic(117.0, sy + 44.0, 117.0, sy + 22.0, 114.0, ny + 16.0)} Z"
    sleeve_d = (
        f"{move(106.0, ny + 3.0)} {cubic(87.0, ny + 7.0, 76.5, sy + 20.0, 79.0, sy + 38.0)} "
        f"{cubic(81.5, sy + 50.0, 89.0, sy + 57.0, 99.0, sy + 61.5)} {line(119.5, sy + 57.0)} "
        f"{cubic(114.0, sy + 44.0, 112.0, sy + 31.0, 111.5, sy + 19.0)} {cubic(111.0, ny + 13.0, 111.0, ny + 6.0, 106.0, ny + 3.0)} Z"
    )
    hi_plane = f"{move(101.5, ny + 7.0)} {cubic(88.5, ny + 10.0, 80.5, sy + 22.0, 83.0, sy + 38.0)} {quad(86.5, sy + 50.0, 92.5, sy + 53.0)} {cubic(89.0, sy + 38.0, 91.5, sy + 22.0, 101.5, ny + 7.0)} Z"
    fold = f"{move(99.5, sy + 27.5)} {quad(110.5, sy + 31.0, 112.0, sy + 34.5)} {quad(104.5, sy + 33.5, 99.5, sy + 27.5)} Z"
    return [
        Prim(d=cast_sh, fill=TR_SH, opacity=0.22, bone_id="arm_l"),
        Prim(d=sleeve_d, grad=lin_grad(78.0, ny + 4.0, 120.0, sy + 60.0, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=hi_plane, fill=CREAM_HI, opacity=0.24, bone_id="arm_l"),
        Prim(d=fold, fill=TR_DK, opacity=0.38, bone_id="arm_l"),
        Prim(d=rounded_rect_d(97.0, sy + 50.5, 22.6, 9.2, 3.6), grad=lin_grad(97.0, sy + 50.5, 119.6, sy + 59.7, TR_MID, TR_LO, TR_DK), bone_id="arm_l"),
        Prim(d=rounded_rect_d(96.0, sy + 47.6, 17.0, 4.4, 2.0), fill=TR_BELT, bone_id="arm_l"),
        Prim(d=ellipse_d(110.0, sy + 49.8, 2.1, 2.1), fill=HORN_DK, bone_id="arm_l"),
        Prim(d=ellipse_d(109.4, sy + 49.2, 0.75, 0.7), fill=HORN_HI, bone_id="arm_l"),
        Prim(d=ellipse_d(110.0, sy + 65.0, 10.0, 7.6), fill=TR_SH, opacity=0.20, bone_id="arm_l"),
        *corgi_paw_prims(108.5, sy + 62.0, bone_id="arm_l", facing="3q", scale=0.95),
    ]


def _trench_sleeve_3q_far(ny: float, sy: float) -> list[Prim]:
    far_sl = f"{move(150.0, ny + 6.0)} {cubic(166.0, ny + 13.0, 177.0, sy + 21.0, 178.0, sy + 35.0)} {quad(178.5, sy + 44.0, 173.0, sy + 49.0)} {line(158.5, sy + 47.0)} {cubic(157.5, sy + 32.0, 153.5, sy + 18.0, 150.0, ny + 6.0)} Z"
    return [
        Prim(d=far_sl, grad=lin_grad(152.0, ny + 6.0, 178.0, sy + 49.0, TR_MID, TR_LO, "#684B2C"), bone_id="arm_r"),
        Prim(d=rounded_rect_d(158.0, sy + 41.8, 17.0, 7.2, 3.0), fill="#5E4326", bone_id="arm_r"),
        Prim(d=rounded_rect_d(159.2, sy + 39.0, 12.8, 3.6, 1.6), fill=TR_BELT, bone_id="arm_r"),
        *corgi_paw_prims(168.0, sy + 50.2, bone_id="arm_r", facing="3q", far=True, scale=0.86),
    ]


def _trench_sleeve_prof_near(ny: float, sy: float) -> list[Prim]:
    cast_sh = f"{move(111.0, ny + 12.0)} {cubic(101.0, sy + 19.0, 106.0, sy + 42.0, 128.0, sy + 57.0)} {line(159.0, sy + 54.0)} {cubic(145.0, sy + 39.0, 136.0, sy + 22.0, 132.0, ny + 14.0)} Z"
    sleeve_d = (
        f"{move(116.5, ny + 4.5)} {cubic(100.0, ny + 8.5, 94.5, sy + 22.0, 101.0, sy + 38.0)} "
        f"{cubic(105.5, sy + 50.0, 124.0, sy + 56.0, 147.0, sy + 53.0)} {line(146.5, sy + 36.5)} "
        f"{cubic(132.0, sy + 35.5, 126.5, sy + 29.5, 127.5, sy + 18.0)} {cubic(128.5, ny + 11.0, 125.0, ny + 5.5, 116.5, ny + 4.5)} Z"
    )
    hi_plane = f"{move(114.5, ny + 7.5)} {cubic(103.0, ny + 11.0, 99.0, sy + 24.0, 104.5, sy + 37.0)} {quad(108.5, sy + 43.5, 115.0, sy + 42.0)} {cubic(110.0, sy + 30.0, 111.0, sy + 16.0, 114.5, ny + 7.5)} Z"
    fold = f"{move(116.0, sy + 30.0)} {quad(126.0, sy + 34.5, 130.5, sy + 38.5)} {quad(120.5, sy + 38.0, 116.0, sy + 30.0)} Z"
    return [
        Prim(d=cast_sh, fill=TR_SH, opacity=0.22, bone_id="arm_l"),
        Prim(d=sleeve_d, grad=lin_grad(97.0, ny + 4.5, 148.0, sy + 55.0, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=hi_plane, fill=CREAM_HI, opacity=0.24, bone_id="arm_l"),
        Prim(d=fold, fill=TR_DK, opacity=0.40, bone_id="arm_l"),
        Prim(d=rounded_rect_d(141.0, sy + 35.2, 9.4, 20.6, 3.6), grad=lin_grad(141.0, sy + 35.2, 150.4, sy + 55.8, TR_MID, TR_LO, TR_DK), bone_id="arm_l"),
        Prim(d=rounded_rect_d(136.4, sy + 36.8, 4.6, 16.4, 1.8), fill=TR_BELT, bone_id="arm_l"),
        Prim(d=ellipse_d(138.8, sy + 47.4, 2.0, 2.0), fill=HORN_DK, bone_id="arm_l"),
        Prim(d=ellipse_d(138.2, sy + 46.8, 0.7, 0.65), fill=HORN_HI, bone_id="arm_l"),
        *corgi_paw_prims(154.5, sy + 43.2, bone_id="arm_l", facing="3q", scale=0.94),
    ]


def _trench_sleeves_back(s: SpeciesSpec, ny: float, sy: float) -> list[Prim]:
    out: list[Prim] = []
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        sx = 128.0 + side * 27.0
        wx = 128.0 + side * 47.5
        wy = sy + 48.0
        sl_d = (
            f"{move(sx - side * 4.4, ny + 3.8)} {cubic(sx + side * 15.5, ny + 7.0, wx + side * 11.2, sy + 20.0, wx + side * 10.0, wy)} "
            f"{line(wx - side * 10.0, wy)} {cubic(wx - side * 7.8, sy + 26.0, sx - side * 2.4, sy + 16.0, sx - side * 4.4, ny + 3.8)} Z"
        )
        g_hi, g_mid, g_lo = (TR_HI, TR_MID, TR_LO) if side < 0 else (TR_MID, TR_LO, TR_DK)
        out.extend([
            Prim(d=sl_d, grad=lin_grad(sx - 10, ny + 3, wx + 10, wy, g_hi, g_mid, g_lo), bone_id=bid),
            Prim(d=rounded_rect_d(wx - 10.2, wy - 7.8, 20.4, 8.2, 3.2), fill=TR_DK, bone_id=bid),
            Prim(d=rounded_rect_d(wx - 8.8, wy - 10.8, 13.0, 4.0, 1.8), fill=TR_BELT, bone_id=bid),
            Prim(d=ellipse_d(wx + side * 2.3, wy - 8.8, 1.8, 1.8), fill=HORN_DK, bone_id=bid),
            *corgi_paw_prims(wx, wy + 5.0, bone_id=bid, facing="back", scale=0.92),
        ])
    return out


def corgi_trench_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    cx, ny, sy, wy, hem_y = 128.0, s.neck_y + (1.0 if ang != "back" else 0.0), s.shoulder_y + 4.0, s.waist_y - 3.0, 276.0
    if ang == "3q":
        coat_d = (
            f"{move(cx - 21.0, ny + 1.2)} {cubic(cx - 35.0, ny + 5.5, cx - 38.0, wy - 10.0, cx - 37.0, wy + 3.5)} "
            f"{cubic(cx - 42.0, wy + 22.0, cx - 47.0, hem_y - 14.0, cx - 45.0, hem_y)} "
            f"{quad(cx + 6.0, hem_y + 9.0, cx + 43.5, hem_y - 1.5)} "
            f"{cubic(cx + 47.0, hem_y - 22.0, cx + 41.0, wy + 18.0, cx + 36.0, wy + 2.0)} "
            f"{cubic(cx + 38.0, wy - 14.0, cx + 32.0, ny + 6.0, cx + 20.0, ny + 1.2)} Z"
        )
        right_sh = f"{move(cx + 21.0, ny + 16.0)} {cubic(cx + 33.0, wy - 8.0, cx + 41.0, hem_y - 24.0, cx + 42.0, hem_y - 2.0)} {line(cx + 26.0, hem_y + 3.0)} {cubic(cx + 26.0, hem_y - 26.0, cx + 22.0, wy + 4.0, cx + 21.0, ny + 16.0)} Z"
        return SpeciesFit(paths=[
            *_trench_sleeve_3q_far(ny, sy),
            Prim(d=coat_d, grad=lin_grad(cx - 46, ny, cx + 46, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
            Prim(d=right_sh, fill=TR_SH, opacity=0.16, bone_id="torso"),
            Prim(d=f"{move(cx - 20, ny)} {quad(cx + 4, ny + 15, cx + 20, ny)} Z", fill=TR_SH, opacity=0.22, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 4.0, ny + 10.0, 12.0, hem_y - ny - 7.0, 2.0), fill="#873852", bone_id="torso"),
            Prim(d=f"{move(cx - 11, ny + 2)} {line(cx - 2, ny + 28)} {line(cx + 5.5, ny + 34)} {line(cx + 5.5, ny + 11)} Z", fill="#F0DBB8", bone_id="torso"),
            Prim(d=f"{move(cx + 21, ny + 2)} {line(cx + 22, ny + 28)} {line(cx + 15.5, ny + 34)} {line(cx + 15.5, ny + 11)} Z", fill="#D6B98C", bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 36.5, wy + 5.8, 73.5, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 37.5, wy, 75.5, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 3.0, wy - 1.4, 11.4, 11.4, 3.2), fill="#D8BA8E", bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 5.8, wy + 1.4, 5.8, 5.8, 1.4), fill=TR_BELT, bone_id="torso"),
            Prim(d=" ".join(ellipse_d(bx, by, 2.6, 2.6) for bx in (cx - 1.5, cx + 21.0) for by in (wy + 17.5, wy + 33.5)), fill=HORN_DK, bone_id="torso"),
            Prim(d=" ".join(ellipse_d(bx - 0.7, by - 0.7, 0.9, 0.85) for bx in (cx - 1.5, cx + 21.0) for by in (wy + 17.5, wy + 33.5)), fill=HORN_HI, bone_id="torso"),
            Prim(d=f"{move(cx - 44, hem_y - 3)} {quad(cx + 4, hem_y + 4, cx + 42, hem_y - 3)} {line(cx + 42, hem_y + 1)} {quad(cx + 4, hem_y + 9, cx - 44, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
            *_trench_sleeve_3q_near(ny, sy),
        ])
    if ang == "prof":
        coat_d = (
            f"{move(111.0, ny + 1.2)} {cubic(93.0, ny + 6.5, 90.0, wy - 8.0, 94.0, wy + 4.0)} "
            f"{cubic(86.0, wy + 24.0, 83.0, hem_y - 14.0, 87.0, hem_y)} "
            f"{quad(128.0, hem_y + 8.0, 167.0, hem_y - 1.0)} "
            f"{cubic(170.5, hem_y - 20.0, 166.5, wy + 18.0, 159.5, wy + 2.0)} "
            f"{cubic(162.5, wy - 16.0, 156.0, ny + 14.0, 143.0, ny + 1.2)} Z"
        )
        return SpeciesFit(paths=[
            Prim(d=coat_d, grad=lin_grad(85.0, ny, 169.5, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
            Prim(d=f"{move(111, ny)} {quad(128, ny + 14, 144, ny)} Z", fill=TR_SH, opacity=0.22, bone_id="torso"),
            Prim(d=f"{move(145, ny + 1)} {line(155, ny + 1)} {line(160, ny + 26)} {line(149, ny + 27)} Z", fill="#873852", bone_id="torso"),
            Prim(d=f"{move(134, ny + 2)} {line(148, ny + 2)} {line(158, ny + 28)} {line(142, ny + 34)} Z", fill="#F0DBB8", bone_id="torso"),
            Prim(d=rounded_rect_d(92.5, wy + 5.6, 66.0, 3.6, 1.5), fill=TR_SH, opacity=0.20, bone_id="torso"),
            Prim(d=rounded_rect_d(92.0, wy, 66.5, 8.4, 3.6), fill=TR_BELT, bone_id="torso"),
            Prim(d=rounded_rect_d(147.0, wy - 1.2, 10.2, 10.8, 3.0), fill="#D8BA8E", bone_id="torso"),
            Prim(d=rounded_rect_d(131.5, wy + 19.0, 21.8, 5.4, 2.2), fill=TR_DK, opacity=0.68, bone_id="torso"),
            Prim(d=f"{move(87, hem_y - 3)} {quad(128, hem_y + 4, 166, hem_y - 3)} {line(166, hem_y + 1)} {quad(128, hem_y + 8, 87, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
            *_trench_sleeve_prof_near(ny, sy),
        ])
    coat_d = (
        f"{move(cx - 22.0, ny)} {cubic(cx - 35.0, ny + 5.5, cx - 38.0, wy - 10.0, cx - 37.0, wy + 4.0)} "
        f"{cubic(cx - 42.0, wy + 22.0, cx - 47.0, hem_y - 16.0, cx - 44.5, hem_y)} "
        f"{quad(cx, hem_y + 8.0, cx + 44.5, hem_y)} "
        f"{cubic(cx + 47.0, hem_y - 16.0, cx + 42.0, wy + 22.0, cx + 37.0, wy + 4.0)} "
        f"{cubic(cx + 38.0, wy - 10.0, cx + 35.0, ny + 5.5, cx + 22.0, ny)} Z"
    )
    return SpeciesFit(paths=[
        Prim(d=coat_d, grad=lin_grad(cx - 45, ny, cx + 45, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
        *_trench_sleeves_back(s, ny, sy),
        Prim(d=f"{move(cx - 34, ny + 22)} {quad(cx, ny + 38, cx + 34, ny + 22)} {line(cx + 32, ny + 27)} {quad(cx, ny + 42, cx - 32, ny + 27)} Z", fill=TR_SH, opacity=0.18, bone_id="torso"),
        Prim(d=f"{move(cx - 34, ny + 2)} {quad(cx, ny + 18, cx + 34, ny + 2)} {line(cx + 34, ny + 23)} {quad(cx, ny + 37, cx - 34, ny + 23)} Z", grad=lin_grad(cx - 34, ny + 2, cx + 34, ny + 36, "#F0DAB5", TR_MID), bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 1.4, hem_y - 34, 2.8, 35, 1.2), fill=TR_DK, opacity=0.55, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 36.0, wy + 5.8, 72.0, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 37.5, wy, 75.0, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
        Prim(d=f"{move(cx - 4.8, wy + 5.0)} {line(cx - 13.8, wy + 24.5)} {line(cx - 6.0, wy + 26.5)} {line(cx + 0.5, wy + 6.0)} Z", fill=TR_LO, bone_id="torso"),
        Prim(d=f"{move(cx + 4.8, wy + 5.0)} {line(cx + 14.2, wy + 24.5)} {line(cx + 6.4, wy + 26.5)} {line(cx - 0.5, wy + 6.0)} Z", fill=TR_DK, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 5.5, wy - 0.8, 11.0, 9.8, 3.4), fill="#C9A87C", bone_id="torso"),
        Prim(d=f"{move(cx - 30, ny + 8)} {quad(cx - 12, ny + 14, cx - 2, ny + 16)} {quad(cx - 14, ny + 18, cx - 30, ny + 13)} Z", fill=CREAM_HI, opacity=0.22, bone_id="torso"),
    ])


def corgi_front_trench_fit(s: SpeciesSpec) -> SpeciesFit:
    cx, ny, sy, wy, hem_y = 128.0, s.neck_y, s.shoulder_y + 4.0, s.waist_y - 3.0, 276.0
    coat_d = (
        f"{move(cx - 22, ny)} {cubic(cx - 35, ny + 5.5, cx - 38, wy - 10, cx - 37, wy + 4)} "
        f"{cubic(cx - 42, wy + 24, cx - 47, hem_y - 14, cx - 44, hem_y)} "
        f"{quad(cx, hem_y + 8, cx + 44, hem_y)} "
        f"{cubic(cx + 47, hem_y - 14, cx + 42, wy + 24, cx + 37, wy + 4)} "
        f"{cubic(cx + 38, wy - 10, cx + 35, ny + 5.5, cx + 22, ny)} Z"
    )
    sl_l = f"{move(cx - 26, ny + 3.5)} {cubic(cx - 43, ny + 9, cx - 53, sy + 24, cx - 52, sy + 46)} {line(cx - 37, sy + 47)} {cubic(cx - 36, sy + 29, cx - 32, sy + 18, cx - 26, ny + 3.5)} Z"
    sl_r = f"{move(cx + 26, ny + 3.5)} {cubic(cx + 44, ny + 9, cx + 57, sy + 20, cx + 58, sy + 40)} {line(cx + 43, sy + 44)} {cubic(cx + 41, sy + 27, cx + 34, sy + 18, cx + 26, ny + 3.5)} Z"
    return SpeciesFit(paths=[
        Prim(d=sl_l, grad=lin_grad(cx - 53, ny + 3.5, cx - 26, sy + 47, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=rounded_rect_d(cx - 53.5, sy + 41.0, 18.2, 7.6, 3.0), fill=TR_DK, bone_id="arm_l"),
        Prim(d=rounded_rect_d(cx - 52.0, sy + 38.2, 12.6, 3.8, 1.6), fill=TR_BELT, bone_id="arm_l"),
        *corgi_paw_prims(cx - 44.5, sy + 52.0, bone_id="arm_l", facing="back", scale=0.92),
        Prim(d=sl_r, grad=lin_grad(cx + 26, ny + 3.5, cx + 58, sy + 44, TR_MID, TR_LO, TR_DK), bone_id="arm_r"),
        Prim(d=rounded_rect_d(cx + 41.5, sy + 36.0, 18.2, 7.6, 3.0), fill=TR_DK, bone_id="arm_r"),
        Prim(d=rounded_rect_d(cx + 43.0, sy + 33.2, 12.6, 3.8, 1.6), fill=TR_BELT, bone_id="arm_r"),
        *corgi_paw_prims(cx + 51.0, sy + 47.0, bone_id="arm_r", facing="3q", scale=0.92),
        Prim(d=coat_d, grad=lin_grad(cx - 45, ny, cx + 45, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
        Prim(d=f"{move(cx - 21, ny)} {quad(cx, ny + 14, cx + 21, ny)} Z", fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 5.8, ny + 12, 11.6, hem_y - ny - 9, 2.0), fill="#873852", bone_id="torso"),
        Prim(d=f"{move(cx - 20, ny + 1)} {line(cx - 12, ny + 30)} {line(cx - 4.4, ny + 35)} {line(cx - 4.4, ny + 11)} Z", fill="#F0DBB8", bone_id="torso"),
        Prim(d=f"{move(cx + 20, ny + 1)} {line(cx + 12, ny + 30)} {line(cx + 4.4, ny + 35)} {line(cx + 4.4, ny + 11)} Z", fill="#D6B98C", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 36.0, wy + 5.8, 72.0, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 37.0, wy, 74.0, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 6.0, wy - 1.4, 12.0, 11.4, 3.2), fill="#D8BA8E", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 3.0, wy + 1.4, 6.0, 5.8, 1.4), fill=TR_BELT, bone_id="torso"),
        Prim(d=" ".join(ellipse_d(bx, by, 2.6, 2.6) for bx in (cx - 14.0, cx + 14.0) for by in (wy + 17.5, wy + 33.5)), fill=HORN_DK, bone_id="torso"),
        Prim(d=" ".join(ellipse_d(bx - 0.7, by - 0.7, 0.9, 0.85) for bx in (cx - 14.0, cx + 14.0) for by in (wy + 17.5, wy + 33.5)), fill=HORN_HI, bone_id="torso"),
        Prim(d=f"{move(cx - 43, hem_y - 3)} {quad(cx, hem_y + 4, cx + 43, hem_y - 3)} {line(cx + 43, hem_y + 1)} {quad(cx, hem_y + 9, cx - 43, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
    ])


def corgi_coffee_cup_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    if ang == "back":
        return SpeciesFit(hidden=True)
    sy = s.shoulder_y + 4.0
    cx, cy = (160.5, sy + 40.5) if ang == "prof" else (170.0, sy + 45.0)
    return SpeciesFit(paths=[
        Prim(d=f"{move(cx - 7.5, cy - 7.5)} {cubic(cx - 14.5, cy - 6.5, cx - 14.5, cy + 5.5, cx - 6.8, cy + 6.2)} {line(cx - 6.8, cy + 3.2)} {cubic(cx - 10.6, cy + 2.4, cx - 10.6, cy - 3.6, cx - 6.8, cy - 4.4)} Z", fill="#C9B79F", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 8.2, cy - 9.8, 16.4, 18.6, 4.2), grad=lin_grad(cx - 8, cy - 10, cx + 8, cy + 9, CREAM_HI, "#F5EADC", "#C9B79F"), bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 8.6, cy - 3.8, 17.2, 8.0, 1.6), fill="#4D7A6C", bone_id="torso"),
        Prim(d=ellipse_d(cx, cy - 9.8, 8.2, 2.7), fill="#6B3F28", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 6.2, cy - 7.8, 2.8, 12.6, 1.2), fill=CREAM_HI, opacity=0.45, bone_id="torso"),
        Prim(d=ellipse_d(cx - 5.2, cy - 0.8, 4.8, 3.6), fill=CG_WH_MID, bone_id="torso"),
        Prim(d=ellipse_d(cx + 0.8, cy + 1.8, 3.4, 2.3), fill=CG_WH_HI, bone_id="torso"),
        Prim(d=ellipse_d(cx - 0.2, cy + 4.4, 2.8, 2.0), fill=CG_WH_MID, bone_id="torso"),
        Prim(d=f"{move(cx - 2.0, cy - 14.5)} {quad(cx - 5.5, cy - 22.0, cx - 0.5, cy - 28.5)} {quad(cx - 2.0, cy - 21.5, cx + 1.0, cy - 14.5)} Z", fill=CREAM_HI, opacity=0.68, bone_id="torso"),
        Prim(d=f"{move(cx + 2.6, cy - 13.5)} {quad(cx + 6.2, cy - 19.0, cx + 3.0, cy - 24.5)} {quad(cx + 3.4, cy - 18.8, cx + 0.8, cy - 13.5)} Z", fill=CREAM_HI, opacity=0.46, bone_id="torso"),
    ])


def corgi_beret_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    """True 3D full-width Parisian wool beret tailored for #10 Corgi's wide-eared crown!"""
    cx = 128.0
    if ang == "front":
        band_d = f"{move(cx - 33.0, 91.0)} {quad(cx, 83.5, cx + 33.0, 87.0)} {line(cx + 32.0, 92.2)} {quad(cx, 89.0, cx - 32.0, 95.8)} Z"
        sh_d = f"{move(cx - 32.0, 95.8)} {quad(cx, 89.0, cx + 32.0, 92.2)} {quad(cx, 93.0, cx - 32.0, 99.2)} Z"
        dome_d = (
            f"{move(cx - 34.0, 91.0)} {cubic(cx - 44.0, 77.5, cx - 27.0, 62.5, cx + 2.0, 63.0)} "
            f"{cubic(cx + 30.0, 63.5, cx + 45.0, 74.5, cx + 34.0, 87.0)} {quad(cx, 83.5, cx - 34.0, 91.0)} Z"
        )
        hi_d = f"{move(cx - 29.0, 81.5)} {cubic(cx - 23.0, 69.5, cx - 2.0, 66.8, cx + 17.0, 70.5)} {cubic(cx, 71.5, cx - 15.0, 74.5, cx - 24.0, 82.5)} Z"
        stem_d = f"{move(cx + 1.5, 63.5)} {quad(cx + 4.8, 56.5, cx + 10.2, 57.3)} {quad(cx + 10.8, 59.5, cx + 8.4, 60.1)} {quad(cx + 5.6, 59.7, cx + 4.5, 64.1)} Z"
        return SpeciesFit(z_offset=-88, paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.22),
            Prim(d=dome_d, grad=lin_grad(cx - 41, 63, cx + 41, 92, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.28),
            Prim(d=band_d, grad=lin_grad(cx - 33, 83, cx + 33, 96, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])
    if ang == "3q":
        band_d = f"{move(92.0, 90.0)} {quad(128.0, 82.8, 161.0, 88.4)} {line(159.5, 93.6)} {quad(128.0, 88.4, 93.0, 95.2)} Z"
        sh_d = f"{move(93.0, 95.2)} {quad(128.0, 88.4, 159.5, 93.6)} {quad(128.0, 92.4, 93.0, 98.4)} Z"
        dome_d = (
            f"{move(91.0, 90.0)} {cubic(77.0, 78.5, 89.0, 62.5, 122.0, 63.0)} "
            f"{cubic(151.0, 63.5, 170.0, 74.0, 161.5, 88.4)} {quad(128.0, 82.8, 91.0, 90.0)} Z"
        )
        hi_d = f"{move(91.0, 79.5)} {cubic(99.0, 68.5, 124.0, 66.8, 143.0, 71.5)} {cubic(123.0, 71.5, 106.0, 74.5, 96.0, 81.5)} Z"
        stem_d = f"{move(120.0, 63.5)} {quad(117.2, 56.6, 112.0, 57.4)} {quad(111.8, 59.6, 114.2, 60.0)} {quad(116.8, 59.8, 118.2, 64.3)} Z"
        return SpeciesFit(z_offset=-88, paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.24),
            Prim(d=dome_d, grad=lin_grad(80, 63, 167, 93, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.28),
            Prim(d=band_d, grad=lin_grad(92, 83, 161, 95, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])
    if ang == "prof":
        band_d = f"{move(89.0, 90.0)} {quad(124.0, 83.0, 158.0, 88.6)} {line(156.5, 93.6)} {quad(124.0, 88.6, 90.0, 95.0)} Z"
        sh_d = f"{move(90.0, 95.0)} {quad(124.0, 88.6, 156.5, 93.6)} {quad(124.0, 92.6, 90.0, 98.0)} Z"
        dome_d = (
            f"{move(88.0, 90.0)} {cubic(75.0, 83.2, 84.0, 63.8, 119.0, 63.2)} "
            f"{cubic(148.0, 62.8, 167.0, 74.0, 158.5, 88.6)} {quad(124.0, 83.0, 88.0, 90.0)} Z"
        )
        hi_d = f"{move(90.0, 80.0)} {cubic(98.0, 68.8, 123.0, 67.2, 142.0, 72.0)} {cubic(121.0, 72.0, 104.0, 74.5, 94.5, 81.5)} Z"
        stem_d = f"{move(114.0, 63.8)} {quad(110.0, 57.0, 104.8, 58.2)} {quad(104.8, 60.4, 107.2, 60.8)} {quad(111.0, 60.4, 112.2, 64.5)} Z"
        return SpeciesFit(z_offset=-88, paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.24),
            Prim(d=dome_d, grad=lin_grad(77, 63, 165, 93, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.28),
            Prim(d=band_d, grad=lin_grad(89, 83, 158, 95, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])
    sh_d = f"{move(cx - 33.5, 94.5)} {quad(cx, 88.5, cx + 33.5, 92.8)} {quad(cx, 93.8, cx - 33.5, 98.5)} Z"
    band_d = f"{move(cx - 34.0, 89.5)} {quad(cx, 83.2, cx + 34.0, 87.4)} {line(cx + 33.2, 93.0)} {quad(cx, 89.0, cx - 33.2, 95.0)} Z"
    dome_d = (
        f"{move(cx - 35.0, 89.5)} {cubic(cx - 45.0, 75.5, cx - 28.0, 61.5, cx + 2.0, 62.0)} "
        f"{cubic(cx + 30.0, 62.5, cx + 46.0, 73.0, cx + 35.0, 87.4)} {quad(cx, 83.2, cx - 35.0, 89.5)} Z"
    )
    hi_d = f"{move(cx - 28.5, 79.5)} {cubic(cx - 22.5, 67.5, cx - 2.0, 64.8, cx + 16.5, 68.5)} {cubic(cx, 69.5, cx - 15.5, 72.5, cx - 23.5, 80.5)} Z"
    stem_d = f"{move(cx - 1.5, 62.4)} {quad(cx - 4.8, 55.8, cx - 10.2, 56.6)} {quad(cx - 10.8, 58.8, cx - 8.6, 59.4)} {quad(cx - 5.6, 59.0, cx - 4.5, 63.2)} Z"
    return SpeciesFit(z_offset=0, paths=[
        Prim(d=sh_d, fill="#2E1C28", opacity=0.24),
        Prim(d=dome_d, grad=lin_grad(cx - 42, 62, cx + 42, 92, "accent_primary:+0.22", "accent_primary:-0.04", "accent_primary:-0.28")),
        Prim(d=hi_d, fill=CREAM_HI, opacity=0.22),
        Prim(d=band_d, grad=lin_grad(cx - 34, 83, cx + 34, 95, "accent_primary:-0.18", "accent_primary:-0.36")),
        Prim(d=stem_d, fill="accent_primary:-0.36"),
    ])
