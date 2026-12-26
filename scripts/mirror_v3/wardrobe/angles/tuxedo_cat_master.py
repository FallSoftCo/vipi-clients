"""Gold-standard Mobbin-grounded multi-angle fits & bare anatomy for #04 Tuxedo Cat.

Directly inspired by Duolingo Sneaky Cat (velvety plum-charcoal coat, crisp ivory tuxedo chest bib,
white-gloved paws & ankle socks, outward-flared sleek arms, graceful ivory-tipped S-curved tail):
- True unadorned bare anatomy across ALL 4 angles (zero floating-head gaps!)
- Tailored sleek feline A-line trench coat (guava-rose inner placket) + cuff straps + white paws
- Connected held marigold-sleeve ceramic mug across FRONT / 3/4 R / PROFILE
- True 3D-coherent Parisian wool beret hugging crown with intact pointed ears across all 4 angles
- Exact GROUND_Y=318.0 dead-flat soles (bare socks + hiking boots), zero strokes (0)
"""

from __future__ import annotations

from ...geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d
from ...schema import CREAM_HI, Prim, SpeciesFit, lin_grad
from ...species_registry import SpeciesSpec

CAT_HI = "#584E6D"
CAT_MID = "#423A52"
CAT_LO = "#2A2436"
CAT_BIB_HI = "#FFFBF4"
CAT_BIB_LO = "#DFD3C3"

CAT_PAW_HI = "#FFFBF4"
CAT_PAW_MID = "#F2E9DC"
CAT_PAW_LO = "#CFC2B2"
CAT_PAW_FAR = "#DDD1C2"

TR_HI = "#EAD3AD"
TR_MID = "#CFAF83"
TR_LO = "#A38155"
TR_DK = "#7A5B37"
TR_BELT = "#B38E60"
TR_SH = "#2F2233"
HORN_DK = "#4A2E26"
HORN_HI = "#9C7458"


def cat_paw_prims(
    px: float,
    py: float,
    *,
    bone_id: str,
    facing: str = "3q",
    far: bool = False,
    scale: float = 1.0,
) -> list[Prim]:
    """Crisp white-gloved feline paw with delicate thumb lobe & toe dimple (0 strokes!)."""
    hi = CAT_PAW_FAR if far else CAT_PAW_HI
    mid = CAT_PAW_FAR if far else CAT_PAW_MID
    lo = "#BFB1A0" if far else CAT_PAW_LO
    s = scale
    if facing == "back":
        d = (
            f"{move(px - 6.6 * s, py - 3.8 * s)} "
            f"{cubic(px - 8.8 * s, py + 1.5 * s, px - 8.0 * s, py + 8.4 * s, px - 1.8 * s, py + 9.8 * s)} "
            f"{cubic(px + 2.4 * s, py + 10.6 * s, px + 7.8 * s, py + 8.6 * s, px + 7.8 * s, py + 1.8 * s)} "
            f"{cubic(px + 7.8 * s, py - 1.4 * s, px + 5.6 * s, py - 4.0 * s, px + 5.0 * s, py - 4.0 * s)} Z"
        )
        return [
            Prim(d=d, grad=lin_grad(px - 8 * s, py - 4 * s, px + 8 * s, py + 10 * s, hi, mid, lo), bone_id=bone_id),
            Prim(d=ellipse_d(px - 2.0 * s, py + 1.4 * s, 2.6 * s, 3.4 * s), fill="#FFFFFF", opacity=0.28 if far else 0.44, bone_id=bone_id),
        ]
    d = (
        f"{move(px - 6.0 * s, py - 4.2 * s)} "
        f"{cubic(px - 8.2 * s, py + 2.0 * s, px - 5.2 * s, py + 9.0 * s, px + 1.4 * s, py + 9.8 * s)} "
        f"{cubic(px + 7.0 * s, py + 10.2 * s, px + 9.6 * s, py + 6.2 * s, px + 9.0 * s, py + 1.6 * s)} "
        f"{cubic(px + 11.6 * s, py + 0.4 * s, px + 11.0 * s, py - 3.8 * s, px + 6.8 * s, py - 3.4 * s)} "
        f"{line(px + 5.4 * s, py - 4.2 * s)} Z"
    )
    return [
        Prim(d=d, grad=lin_grad(px - 7 * s, py - 4 * s, px + 11 * s, py + 10 * s, hi, mid, lo), bone_id=bone_id),
        Prim(d=ellipse_d(px - 1.0 * s, py + 1.5 * s, 3.0 * s, 3.6 * s), fill="#FFFFFF", opacity=0.30 if far else 0.48, bone_id=bone_id),
        Prim(d=ellipse_d(px + 4.2 * s, py + 7.2 * s, 0.9 * s, 2.2 * s), fill="#A39589", opacity=0.60, bone_id=bone_id),
    ]


def tuxedo_cat_bare_torso(s: SpeciesSpec, ang: str) -> list[Prim]:
    """Sleek pear-tapered velvety plum-charcoal feline body with crisp ivory tuxedo chest bib."""
    cx, ny, wy, cy = 128.0, s.neck_y, s.waist_y, s.crotch_y + 6.0
    if ang == "prof":
        body = (
            f"{move(115, ny)} {cubic(102, ny + 12, 97, wy - 4, 102, cy - 14)} "
            f"{cubic(105, cy + 5, 134, cy + 8, 151, cy - 10)} "
            f"{cubic(160, wy + 8, 156, ny + 18, 141, ny)} Z"
        )
        bib = (
            f"{move(136, ny + 2)} {cubic(152, ny + 14, 159, wy - 2, 151, cy - 12)} "
            f"{cubic(144, cy - 6, 137, wy + 8, 136, ny + 2)} Z"
        )
        return [
            Prim(d=body, grad=lin_grad(98, ny, 159, cy, CAT_HI, CAT_MID, CAT_LO)),
            Prim(d=bib, grad=lin_grad(136, ny + 2, 158, cy - 10, CAT_BIB_HI, CAT_BIB_LO)),
            Prim(d=f"{move(115, ny)} {quad(128, ny + 13, 141, ny)} Z", fill=TR_SH, opacity=0.28),
        ]
    if ang == "3q":
        body = (
            f"{move(cx - 16, ny)} {cubic(cx - 28, ny + 10, cx - 33, wy, cx - 29, cy - 10)} "
            f"{cubic(cx - 25, cy + 6, cx + 23, cy + 7, cx + 29, cy - 10)} "
            f"{cubic(cx + 34, wy + 2, cx + 28, ny + 12, cx + 16, ny)} Z"
        )
        bib = (
            f"{move(cx - 3, ny + 2)} {cubic(cx + 16, ny + 10, cx + 25, wy + 4, cx + 19, cy - 10)} "
            f"{cubic(cx + 7, cy + 1, cx - 8, cy - 4, cx - 10, wy)} "
            f"{cubic(cx - 11, ny + 18, cx - 7, ny + 8, cx - 3, ny + 2)} Z"
        )
        return [
            Prim(d=body, grad=lin_grad(cx - 32, ny, cx + 32, cy, CAT_HI, CAT_MID, CAT_LO)),
            Prim(d=bib, grad=lin_grad(cx - 8, ny + 2, cx + 22, cy - 6, CAT_BIB_HI, CAT_BIB_LO)),
            Prim(d=f"{move(cx - 15, ny)} {quad(cx + 3, ny + 13, cx + 17, ny)} Z", fill=TR_SH, opacity=0.28),
        ]
    body = (
        f"{move(cx - 17, ny)} {cubic(cx - 27, ny + 12, cx - 34, wy + 4, cx - 31, cy - 10)} "
        f"{cubic(cx - 26, cy + 6, cx + 26, cy + 6, cx + 31, cy - 10)} "
        f"{cubic(cx + 34, wy + 4, cx + 27, ny + 12, cx + 17, ny)} Z"
    )
    prims = [Prim(d=body, grad=lin_grad(cx - 32, ny, cx + 32, cy, CAT_HI, CAT_MID, CAT_LO))]
    if ang == "front":
        prims.append(Prim(
            d=f"{move(cx - 12, ny + 2)} {cubic(cx - 21, ny + 20, cx - 21, cy - 18, cx, cy - 4)} {cubic(cx + 21, cy - 18, cx + 21, ny + 20, cx + 12, ny + 2)} Z",
            grad=lin_grad(cx - 18, ny + 2, cx + 18, cy - 4, CAT_BIB_HI, CAT_BIB_LO),
        ))
    else:
        prims.append(Prim(d=ellipse_d(cx - 9, wy - 6, 12, 22), fill=CAT_HI, opacity=0.28))
    prims.append(Prim(d=f"{move(cx - 17, ny)} {quad(cx, ny + 13, cx + 17, ny)} Z", fill=TR_SH, opacity=0.26))
    return prims


def tuxedo_cat_bare_legs_and_feet(s: SpeciesSpec, ang: str) -> list[Prim]:
    """Sleek charcoal feline legs + crisp white ankle-sock paws locked flat onto GROUND_Y=318."""
    cx = 128.0
    if ang == "3q":
        pairs = ((cx - 12.5, 318.0, True), (cx + 12.0, 318.0, False))
    elif ang == "prof":
        pairs = ((120.5, 318.0, True), (134.5, 318.0, False))
    else:
        pairs = ((cx - 14.0, 318.0, False), (cx + 14.0, 318.0, False))
    out: list[Prim] = []
    for lx, sy, is_far in pairs:
        f_hi = CAT_LO if is_far else CAT_HI
        f_mid = CAT_LO if is_far else CAT_MID
        sock = CAT_PAW_FAR if is_far else CAT_PAW_MID
        leg_d = (
            f"{move(lx - 9.8, 238)} {cubic(lx - 10.8, 266, lx - 8.5, 290, lx - 7.0, sy - 8)} "
            f"{line(lx + 7.0, sy - 8)} {cubic(lx + 8.5, 290, lx + 10.8, 266, lx + 9.8, 238)} Z"
        )
        out.append(Prim(d=leg_d, grad=lin_grad(lx - 10, 238, lx + 10, sy - 8, f_hi, f_mid, CAT_LO), bone_id="hips"))
        if ang in ("3q", "prof"):
            ft_d = (
                f"{move(lx - 8.2, sy)} {line(lx - 7.6, sy - 10.5)} "
                f"{cubic(lx - 1.5, sy - 12.4, lx + 14.5, sy - 9.5, lx + 16.0, sy)} Z"
            )
            out.append(Prim(d=ft_d, fill=sock, bone_id="hips"))
            out.append(Prim(d=rounded_rect_d(lx - 8.2, sy - 2.2, 24.2, 2.2, 1.0), fill="#9E9082", opacity=0.45, bone_id="hips"))
        else:
            out.append(Prim(d=rounded_rect_d(lx - 9.0, sy - 11.0, 18.0, 11.0, 5.2), fill=sock, bone_id="hips"))
    return out


def tuxedo_cat_bare_arms(s: SpeciesSpec, ang: str) -> list[Prim]:
    """Outward-flared sleek feline arms with crisp negative-space gap & white-gloved paws."""
    ny, sy = s.neck_y, s.shoulder_y + 4.0
    if ang == "3q":
        far = [
            Prim(d=f"{move(144, ny + 8)} {cubic(158, ny + 14, 168, sy + 26, 167, sy + 44)} {line(154, sy + 46)} {cubic(153, sy + 30, 148, sy + 18, 144, ny + 8)} Z", fill=CAT_LO, bone_id="arm_r"),
            *cat_paw_prims(161.0, sy + 48.0, bone_id="arm_r", facing="3q", far=True, scale=0.86),
        ]
        near = [
            Prim(d=f"{move(110, ny + 6)} {cubic(93, ny + 10, 82, sy + 24, 84, sy + 42)} {cubic(86, sy + 52, 93, sy + 57, 101, sy + 60)} {line(115, sy + 56)} {cubic(108, sy + 44, 106, sy + 30, 110, ny + 6)} Z", grad=lin_grad(83, ny + 6, 115, sy + 60, CAT_HI, CAT_MID, CAT_LO), bone_id="arm_l"),
            *cat_paw_prims(107.5, sy + 61.0, bone_id="arm_l", facing="3q", scale=0.94),
        ]
        return far + near
    if ang == "prof":
        return [
            Prim(d=f"{move(118, ny + 7)} {cubic(104, ny + 12, 98, sy + 26, 104, sy + 42)} {cubic(109, sy + 52, 126, sy + 56, 145, sy + 53)} {line(144, sy + 38)} {cubic(130, sy + 38, 126, sy + 32, 127, ny + 16)} Z", grad=lin_grad(100, ny + 8, 146, sy + 55, CAT_HI, CAT_MID, CAT_LO), bone_id="arm_l"),
            *cat_paw_prims(150.5, sy + 45.0, bone_id="arm_l", facing="3q", scale=0.92),
        ]
    out: list[Prim] = []
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        sx = 128.0 + side * 21.0
        wx = 128.0 + side * 41.0
        wy = sy + 49.0
        d = (
            f"{move(sx, ny + 6)} {cubic(sx + side * 14, ny + 10, wx + side * 6, sy + 22, wx + side * 6, wy)} "
            f"{line(wx - side * 8, wy)} {cubic(wx - side * 6, sy + 28, sx - side * 2, sy + 18, sx, ny + 6)} Z"
        )
        out.append(Prim(d=d, grad=lin_grad(sx - 8, ny + 6, wx + 8, wy, CAT_HI if side < 0 else CAT_MID, CAT_MID, CAT_LO), bone_id=bid))
        out.extend(cat_paw_prims(wx - side * 1.0, wy + 5.0, bone_id=bid, facing="back" if ang == "back" else "3q", scale=0.90))
    return out


def _trench_sleeve_3q_near(ny: float, sy: float) -> list[Prim]:
    cast_sh = f"{move(92.0, ny + 14.0)} {cubic(86.0, sy + 20.0, 90.0, sy + 44.0, 102.0, sy + 64.0)} {line(124.0, sy + 62.0)} {cubic(118.0, sy + 44.0, 118.0, sy + 22.0, 116.0, ny + 16.0)} Z"
    sleeve_d = (
        f"{move(109.0, ny + 2.5)} {cubic(92.0, ny + 6.0, 81.5, sy + 19.0, 83.0, sy + 37.0)} "
        f"{cubic(84.5, sy + 49.0, 91.5, sy + 57.0, 100.5, sy + 61.5)} {line(119.5, sy + 58.0)} "
        f"{cubic(115.0, sy + 45.0, 113.0, sy + 32.0, 112.5, sy + 20.0)} {cubic(112.0, ny + 14.0, 113.0, ny + 5.5, 109.0, ny + 2.5)} Z"
    )
    hi_plane = f"{move(104.5, ny + 6.0)} {cubic(92.5, ny + 9.0, 85.0, sy + 21.0, 86.5, sy + 37.0)} {quad(89.5, sy + 50.0, 94.5, sy + 53.0)} {cubic(92.5, sy + 38.0, 95.0, sy + 22.0, 104.5, ny + 6.0)} Z"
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
        Prim(d=ellipse_d(111.6, sy + 65.5, 9.5, 7.6), fill=TR_SH, opacity=0.18, bone_id="arm_l"),
        *cat_paw_prims(110.0, sy + 62.5, bone_id="arm_l", facing="3q", scale=0.96),
    ]


def _trench_sleeve_3q_far(ny: float, sy: float) -> list[Prim]:
    far_sl = f"{move(146.0, ny + 5.0)} {cubic(161.0, ny + 12.0, 171.5, sy + 20.0, 172.5, sy + 35.0)} {quad(173.5, sy + 44.0, 168.5, sy + 49.0)} {line(154.5, sy + 47.0)} {cubic(153.5, sy + 32.0, 149.5, sy + 18.0, 146.0, ny + 5.0)} Z"
    return [
        Prim(d=far_sl, grad=lin_grad(148.0, ny + 5.0, 173.0, sy + 49.0, TR_MID, TR_LO, "#684B2C"), bone_id="arm_r"),
        Prim(d=rounded_rect_d(154.2, sy + 42.0, 16.5, 7.2, 3.0), fill="#5E4326", bone_id="arm_r"),
        Prim(d=rounded_rect_d(155.5, sy + 39.2, 12.5, 3.6, 1.6), fill=TR_BELT, bone_id="arm_r"),
        *cat_paw_prims(163.5, sy + 50.5, bone_id="arm_r", facing="3q", far=True, scale=0.86),
    ]


def _trench_sleeve_prof_near(ny: float, sy: float) -> list[Prim]:
    cast_sh = f"{move(114.0, ny + 12.0)} {cubic(104.0, sy + 18.0, 108.0, sy + 42.0, 128.0, sy + 57.0)} {line(158.0, sy + 55.0)} {cubic(144.0, sy + 39.0, 136.0, sy + 22.0, 132.0, ny + 14.0)} Z"
    sleeve_d = (
        f"{move(118.0, ny + 4.0)} {cubic(103.0, ny + 8.0, 97.5, sy + 22.0, 103.0, sy + 38.0)} "
        f"{cubic(107.0, sy + 50.0, 124.0, sy + 56.0, 146.0, sy + 54.0)} {line(146.0, sy + 37.5)} "
        f"{cubic(132.0, sy + 36.5, 127.0, sy + 31.0, 128.0, sy + 19.0)} {cubic(129.0, ny + 11.0, 126.0, ny + 5.0, 118.0, ny + 4.0)} Z"
    )
    hi_plane = f"{move(116.0, ny + 7.0)} {cubic(106.0, ny + 10.0, 102.0, sy + 24.0, 106.5, sy + 37.0)} {quad(110.0, sy + 43.5, 116.5, sy + 42.0)} {cubic(111.5, sy + 30.0, 112.5, sy + 16.0, 116.0, ny + 7.0)} Z"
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
        *cat_paw_prims(153.5, sy + 44.5, bone_id="arm_l", facing="3q", scale=0.94),
    ]


def _trench_sleeves_back(s: SpeciesSpec, ny: float, sy: float) -> list[Prim]:
    out: list[Prim] = []
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        sx = 128.0 + side * 22.0
        wx = 128.0 + side * 42.0
        wy = sy + 50.0
        sl_d = (
            f"{move(sx - side * 4.0, ny + 3.0)} {cubic(sx + side * 14.0, ny + 6.0, wx + side * 11.0, sy + 20.0, wx + side * 9.5, wy)} "
            f"{line(wx - side * 9.5, wy)} {cubic(wx - side * 7.5, sy + 26.0, sx - side * 2.0, sy + 16.0, sx - side * 4.0, ny + 3.0)} Z"
        )
        g_hi, g_mid, g_lo = (TR_HI, TR_MID, TR_LO) if side < 0 else (TR_MID, TR_LO, TR_DK)
        out.extend([
            Prim(d=sl_d, grad=lin_grad(sx - 10, ny + 3, wx + 10, wy, g_hi, g_mid, g_lo), bone_id=bid),
            Prim(d=rounded_rect_d(wx - 9.8, wy - 7.8, 19.6, 8.2, 3.2), fill=TR_DK, bone_id=bid),
            Prim(d=rounded_rect_d(wx - 8.4, wy - 10.8, 12.6, 4.0, 1.8), fill=TR_BELT, bone_id=bid),
            Prim(d=ellipse_d(wx + side * 2.2, wy - 8.8, 1.8, 1.8), fill=HORN_DK, bone_id=bid),
            *cat_paw_prims(wx, wy + 5.5, bone_id=bid, facing="back", scale=0.90),
        ])
    return out


def tuxedo_cat_trench_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    """Sleek pear-tapered A-line trench coat for #04 Tuxedo Cat (guava-rose placket)."""
    cx = 128.0
    ny = s.neck_y + (1.0 if ang != "back" else 0.0)
    sy = s.shoulder_y + 4.0
    wy = s.waist_y - 3.0
    hem_y = 272.0

    if ang == "3q":
        coat_d = (
            f"{move(cx - 16.5, ny + 1.0)} {cubic(cx - 27.0, ny + 5.0, cx - 30.0, wy - 10.0, cx - 29.0, wy + 3.0)} "
            f"{cubic(cx - 34.0, wy + 22.0, cx - 41.0, hem_y - 14.0, cx - 39.0, hem_y)} "
            f"{quad(cx + 6.0, hem_y + 9.0, cx + 38.0, hem_y - 1.5)} "
            f"{cubic(cx + 41.0, hem_y - 22.0, cx + 35.0, wy + 18.0, cx + 29.0, wy + 2.0)} "
            f"{cubic(cx + 31.0, wy - 14.0, cx + 26.0, ny + 6.0, cx + 15.0, ny + 1.0)} Z"
        )
        right_sh = f"{move(cx + 17.0, ny + 16.0)} {cubic(cx + 28.0, wy - 8.0, cx + 35.0, hem_y - 24.0, cx + 36.0, hem_y - 2.0)} {line(cx + 22.0, hem_y + 3.0)} {cubic(cx + 22.0, hem_y - 26.0, cx + 19.0, wy + 4.0, cx + 17.0, ny + 16.0)} Z"
        return SpeciesFit(paths=[
            *_trench_sleeve_3q_far(ny, sy),
            Prim(d=coat_d, grad=lin_grad(cx - 40, ny, cx + 40, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
            Prim(d=right_sh, fill=TR_SH, opacity=0.16, bone_id="torso"),
            Prim(d=f"{move(cx - 15, ny)} {quad(cx + 4, ny + 15, cx + 16, ny)} Z", fill=TR_SH, opacity=0.22, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 3.5, ny + 10.0, 11.2, hem_y - ny - 7.0, 2.0), fill="#9E4858", bone_id="torso"),
            Prim(d=f"{move(cx - 10, ny + 2)} {line(cx - 2, ny + 28)} {line(cx + 5, ny + 34)} {line(cx + 5, ny + 11)} Z", fill="#F0DBB8", bone_id="torso"),
            Prim(d=f"{move(cx + 18, ny + 2)} {line(cx + 19, ny + 28)} {line(cx + 13, ny + 34)} {line(cx + 13, ny + 11)} Z", fill="#D6B98C", bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 28.5, wy + 5.8, 57.5, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 29.5, wy, 59.5, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 2.5, wy - 1.4, 11.2, 11.4, 3.2), fill="#D8BA8E", bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 5.2, wy + 1.4, 5.8, 5.8, 1.4), fill=TR_BELT, bone_id="torso"),
            Prim(d=" ".join(ellipse_d(bx, by, 2.6, 2.6) for bx in (cx - 1.5, cx + 19.0) for by in (wy + 17.5, wy + 33.5)), fill=HORN_DK, bone_id="torso"),
            Prim(d=" ".join(ellipse_d(bx - 0.7, by - 0.7, 0.9, 0.85) for bx in (cx - 1.5, cx + 19.0) for by in (wy + 17.5, wy + 33.5)), fill=HORN_HI, bone_id="torso"),
            Prim(d=f"{move(cx - 38, hem_y - 3)} {quad(cx + 4, hem_y + 4, cx + 36, hem_y - 3)} {line(cx + 36, hem_y + 1)} {quad(cx + 4, hem_y + 9, cx - 38, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
            *_trench_sleeve_3q_near(ny, sy),
        ])

    if ang == "prof":
        coat_d = (
            f"{move(114.0, ny + 1.0)} {cubic(100.0, ny + 6.0, 97.0, wy - 8.0, 100.0, wy + 4.0)} "
            f"{cubic(92.0, wy + 24.0, 88.0, hem_y - 14.0, 91.0, hem_y)} "
            f"{quad(128.0, hem_y + 8.0, 162.5, hem_y - 1.0)} "
            f"{cubic(166.0, hem_y - 20.0, 162.0, wy + 18.0, 154.5, wy + 2.0)} "
            f"{cubic(158.0, wy - 16.0, 152.0, ny + 14.0, 140.0, ny + 1.0)} Z"
        )
        return SpeciesFit(paths=[
            Prim(d=coat_d, grad=lin_grad(91.0, ny, 165.0, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
            Prim(d=f"{move(114, ny)} {quad(128, ny + 14, 141, ny)} Z", fill=TR_SH, opacity=0.22, bone_id="torso"),
            Prim(d=f"{move(143, ny + 1)} {line(151, ny + 1)} {line(156, ny + 26)} {line(145, ny + 27)} Z", fill="#9E4858", bone_id="torso"),
            Prim(d=f"{move(132, ny + 2)} {line(144, ny + 2)} {line(154, ny + 28)} {line(139, ny + 34)} Z", fill="#F0DBB8", bone_id="torso"),
            Prim(d=rounded_rect_d(98.5, wy + 5.6, 57.0, 3.6, 1.5), fill=TR_SH, opacity=0.20, bone_id="torso"),
            Prim(d=rounded_rect_d(98.0, wy, 57.5, 8.2, 3.6), fill=TR_BELT, bone_id="torso"),
            Prim(d=rounded_rect_d(143.0, wy - 1.2, 10.0, 10.8, 3.0), fill="#D8BA8E", bone_id="torso"),
            Prim(d=rounded_rect_d(128.0, wy + 19.0, 21.0, 5.4, 2.2), fill=TR_DK, opacity=0.68, bone_id="torso"),
            Prim(d=f"{move(91, hem_y - 3)} {quad(128, hem_y + 4, 161, hem_y - 3)} {line(161, hem_y + 1)} {quad(128, hem_y + 8, 91, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
            *_trench_sleeve_prof_near(ny, sy),
        ])

    coat_d = (
        f"{move(cx - 18.0, ny)} {cubic(cx - 28.0, ny + 5.0, cx - 30.0, wy - 10.0, cx - 29.0, wy + 4.0)} "
        f"{cubic(cx - 35.0, wy + 22.0, cx - 41.0, hem_y - 16.0, cx - 38.5, hem_y)} "
        f"{quad(cx, hem_y + 8.0, cx + 38.5, hem_y)} "
        f"{cubic(cx + 41.0, hem_y - 16.0, cx + 35.0, wy + 22.0, cx + 29.0, wy + 4.0)} "
        f"{cubic(cx + 30.0, wy - 10.0, cx + 28.0, ny + 5.0, cx + 18.0, ny)} Z"
    )
    return SpeciesFit(paths=[
        Prim(d=coat_d, grad=lin_grad(cx - 39, ny, cx + 39, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
        *_trench_sleeves_back(s, ny, sy),
        Prim(d=f"{move(cx - 28, ny + 22)} {quad(cx, ny + 38, cx + 28, ny + 22)} {line(cx + 26, ny + 27)} {quad(cx, ny + 42, cx - 26, ny + 27)} Z", fill=TR_SH, opacity=0.18, bone_id="torso"),
        Prim(d=f"{move(cx - 28, ny + 2)} {quad(cx, ny + 18, cx + 28, ny + 2)} {line(cx + 28, ny + 23)} {quad(cx, ny + 37, cx - 28, ny + 23)} Z", grad=lin_grad(cx - 28, ny + 2, cx + 28, ny + 36, "#F0DAB5", TR_MID), bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 1.4, hem_y - 34, 2.8, 35, 1.2), fill=TR_DK, opacity=0.55, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 28.5, wy + 5.8, 57.0, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 30.0, wy, 60.0, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
        Prim(d=f"{move(cx - 4.5, wy + 5.0)} {line(cx - 13.0, wy + 24.0)} {line(cx - 5.5, wy + 26.0)} {line(cx + 0.5, wy + 6.0)} Z", fill=TR_LO, bone_id="torso"),
        Prim(d=f"{move(cx + 4.5, wy + 5.0)} {line(cx + 13.5, wy + 24.0)} {line(cx + 6.0, wy + 26.0)} {line(cx - 0.5, wy + 6.0)} Z", fill=TR_DK, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 5.2, wy - 0.8, 10.4, 9.8, 3.4), fill="#C9A87C", bone_id="torso"),
        Prim(d=f"{move(cx - 25, ny + 8)} {quad(cx - 11, ny + 14, cx - 2, ny + 16)} {quad(cx - 13, ny + 18, cx - 25, ny + 13)} Z", fill=CREAM_HI, opacity=0.22, bone_id="torso"),
    ])


def tuxedo_cat_coffee_cup_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    """Warm ceramic mug genuinely HELD in Tuxedo Cat's white-gloved paw."""
    if ang == "back":
        return SpeciesFit(hidden=True)
    sy = s.shoulder_y + 4.0
    cx, cy = (158.8, sy + 41.0) if ang == "prof" else (165.8, sy + 45.8)
    return SpeciesFit(paths=[
        Prim(d=f"{move(cx - 7.5, cy - 7.5)} {cubic(cx - 14.5, cy - 6.5, cx - 14.5, cy + 5.5, cx - 6.8, cy + 6.2)} {line(cx - 6.8, cy + 3.2)} {cubic(cx - 10.6, cy + 2.4, cx - 10.6, cy - 3.6, cx - 6.8, cy - 4.4)} Z", fill="#C9B79F", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 8.2, cy - 9.8, 16.4, 18.6, 4.2), grad=lin_grad(cx - 8, cy - 10, cx + 8, cy + 9, CREAM_HI, "#F5EADC", "#C9B79F"), bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 8.6, cy - 3.8, 17.2, 8.0, 1.6), fill="#DFAE62", bone_id="torso"),
        Prim(d=ellipse_d(cx, cy - 9.8, 8.2, 2.7), fill="#6B3F28", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 6.2, cy - 7.8, 2.8, 12.6, 1.2), fill=CREAM_HI, opacity=0.45, bone_id="torso"),
        Prim(d=ellipse_d(cx - 5.2, cy - 0.8, 4.8, 3.6), fill=CAT_PAW_MID, bone_id="torso"),
        Prim(d=ellipse_d(cx + 0.8, cy + 1.8, 3.4, 2.3), fill=CAT_PAW_HI, bone_id="torso"),
        Prim(d=ellipse_d(cx - 0.2, cy + 4.4, 2.8, 2.0), fill=CAT_PAW_MID, bone_id="torso"),
        Prim(d=f"{move(cx - 2.0, cy - 14.5)} {quad(cx - 5.5, cy - 22.0, cx - 0.5, cy - 28.5)} {quad(cx - 2.0, cy - 21.5, cx + 1.0, cy - 14.5)} Z", fill=CREAM_HI, opacity=0.68, bone_id="torso"),
        Prim(d=f"{move(cx + 2.6, cy - 13.5)} {quad(cx + 6.2, cy - 19.0, cx + 3.0, cy - 24.5)} {quad(cx + 3.4, cy - 18.8, cx + 0.8, cy - 13.5)} Z", fill=CREAM_HI, opacity=0.46, bone_id="torso"),
    ])


def tuxedo_cat_front_trench_fit(s: SpeciesSpec) -> SpeciesFit:
    """Outward-flared A-line FRONT trench with negative-space arm gaps & white-gloved paws."""
    cx, ny, sy, wy, hem_y = 128.0, s.neck_y, s.shoulder_y + 4.0, s.waist_y - 3.0, 272.0
    coat_d = (
        f"{move(cx - 18, ny)} {cubic(cx - 28, ny + 5, cx - 31, wy - 10, cx - 30, wy + 4)} "
        f"{cubic(cx - 36, wy + 24, cx - 41, hem_y - 14, cx - 38, hem_y)} "
        f"{quad(cx, hem_y + 8, cx + 38, hem_y)} "
        f"{cubic(cx + 41, hem_y - 14, cx + 36, wy + 24, cx + 30, wy + 4)} "
        f"{cubic(cx + 31, wy - 10, cx + 28, ny + 5, cx + 18, ny)} Z"
    )
    sl_l = f"{move(cx - 21, ny + 3)} {cubic(cx - 37, ny + 8, cx - 47, sy + 24, cx - 46, sy + 48)} {line(cx - 32, sy + 49)} {cubic(cx - 31, sy + 30, cx - 27, sy + 18, cx - 21, ny + 3)} Z"
    sl_r = f"{move(cx + 21, ny + 3)} {cubic(cx + 38, ny + 8, cx + 51, sy + 20, cx + 52, sy + 42)} {line(cx + 38, sy + 46)} {cubic(cx + 36, sy + 28, cx + 29, sy + 18, cx + 21, ny + 3)} Z"
    return SpeciesFit(paths=[
        Prim(d=sl_l, grad=lin_grad(cx - 47, ny + 3, cx - 21, sy + 49, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=rounded_rect_d(cx - 47.5, sy + 43.0, 17.5, 7.6, 3.0), fill=TR_DK, bone_id="arm_l"),
        Prim(d=rounded_rect_d(cx - 46.0, sy + 40.2, 12.2, 3.8, 1.6), fill=TR_BELT, bone_id="arm_l"),
        *cat_paw_prims(cx - 39.0, sy + 54.5, bone_id="arm_l", facing="back", scale=0.90),
        Prim(d=sl_r, grad=lin_grad(cx + 21, ny + 3, cx + 52, sy + 46, TR_MID, TR_LO, TR_DK), bone_id="arm_r"),
        Prim(d=rounded_rect_d(cx + 36.5, sy + 38.0, 17.5, 7.6, 3.0), fill=TR_DK, bone_id="arm_r"),
        Prim(d=rounded_rect_d(cx + 38.0, sy + 35.2, 12.2, 3.8, 1.6), fill=TR_BELT, bone_id="arm_r"),
        *cat_paw_prims(cx + 45.5, sy + 49.0, bone_id="arm_r", facing="3q", scale=0.90),
        Prim(d=coat_d, grad=lin_grad(cx - 39, ny, cx + 39, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
        Prim(d=f"{move(cx - 16, ny)} {quad(cx, ny + 14, cx + 16, ny)} Z", fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 5.5, ny + 12, 11.0, hem_y - ny - 9, 2.0), fill="#9E4858", bone_id="torso"),
        Prim(d=f"{move(cx - 17, ny + 1)} {line(cx - 10, ny + 30)} {line(cx - 4, ny + 35)} {line(cx - 4, ny + 11)} Z", fill="#F0DBB8", bone_id="torso"),
        Prim(d=f"{move(cx + 17, ny + 1)} {line(cx + 10, ny + 30)} {line(cx + 4, ny + 35)} {line(cx + 4, ny + 11)} Z", fill="#D6B98C", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 29.5, wy + 5.8, 59.0, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 30.5, wy, 61.0, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 6.0, wy - 1.4, 12.0, 11.4, 3.2), fill="#D8BA8E", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 3.0, wy + 1.4, 6.0, 5.8, 1.4), fill=TR_BELT, bone_id="torso"),
        Prim(d=" ".join(ellipse_d(bx, by, 2.6, 2.6) for bx in (cx - 12.0, cx + 12.0) for by in (wy + 17.5, wy + 33.5)), fill=HORN_DK, bone_id="torso"),
        Prim(d=" ".join(ellipse_d(bx - 0.7, by - 0.7, 0.9, 0.85) for bx in (cx - 12.0, cx + 12.0) for by in (wy + 17.5, wy + 33.5)), fill=HORN_HI, bone_id="torso"),
        Prim(d=f"{move(cx - 37, hem_y - 3)} {quad(cx, hem_y + 4, cx + 37, hem_y - 3)} {line(cx + 37, hem_y + 1)} {quad(cx, hem_y + 9, cx - 37, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
    ])


def tuxedo_cat_beret_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    """True 3D full-width Parisian wool beret for #04 Tuxedo Cat!

    - FRONT (0°):    z_offset=-88 (effZ=62) -> head (60) < beret (62) < both pointed ears (63)
    - 3/4 R (45°):   z_offset=-88 (effZ=62) -> far ear_r (59) < head (60) < beret (62) < near ear_l (63)
    - PROFILE (90°): z_offset=-88 (effZ=62) -> far ear_r (59) < head (60) < beret (62) < near ear_l (63)
    - BACK (180°):   z_offset=0   (effZ=150) -> beret (150) > head (60) > both rear ears (59)
    """
    cx = 128.0
    if ang == "front":
        band_d = f"{move(cx - 31.0, 81.5)} {quad(cx, 73.5, cx + 31.0, 77.0)} {line(cx + 30.0, 82.0)} {quad(cx, 78.8, cx - 30.0, 86.2)} Z"
        sh_d = f"{move(cx - 30.0, 86.2)} {quad(cx, 78.8, cx + 30.0, 82.0)} {quad(cx, 82.6, cx - 30.0, 89.4)} Z"
        dome_d = (
            f"{move(cx - 32.0, 81.5)} {cubic(cx - 42.0, 69.5, cx - 26.0, 56.0, cx + 2.0, 56.5)} "
            f"{cubic(cx + 28.0, 57.0, cx + 44.0, 66.5, cx + 32.0, 77.0)} {quad(cx, 73.5, cx - 32.0, 81.5)} Z"
        )
        hi_d = f"{move(cx - 28.0, 73.0)} {cubic(cx - 22.0, 61.5, cx - 2.0, 59.0, cx + 16.0, 62.0)} {cubic(cx, 63.0, cx - 15.0, 66.0, cx - 23.0, 74.0)} Z"
        fold_d = f"{move(cx + 10.0, 70.0)} {quad(cx + 25.0, 69.2, cx + 33.0, 73.5)} {quad(cx + 22.0, 74.2, cx + 10.0, 70.0)} Z"
        stem_d = f"{move(cx + 1.5, 57.0)} {quad(cx + 4.8, 50.2, cx + 10.2, 51.0)} {quad(cx + 10.8, 53.2, cx + 8.6, 53.8)} {quad(cx + 5.6, 53.5, cx + 4.5, 57.6)} Z"
        return SpeciesFit(z_offset=-88, paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.22),
            Prim(d=dome_d, grad=lin_grad(cx - 38, 56, cx + 38, 82, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=fold_d, fill="accent_primary:-0.30", opacity=0.32),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.30),
            Prim(d=band_d, grad=lin_grad(cx - 31, 74, cx + 31, 86, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])

    if ang == "3q":
        band_d = f"{move(96.0, 81.0)} {quad(129.0, 74.0, 159.5, 79.2)} {line(158.0, 84.4)} {quad(129.0, 79.5, 97.0, 85.8)} Z"
        sh_d = f"{move(97.0, 85.8)} {quad(129.0, 79.5, 158.0, 84.4)} {quad(129.0, 83.4, 97.0, 89.0)} Z"
        dome_d = (
            f"{move(95.0, 81.0)} {cubic(81.0, 71.0, 92.0, 56.0, 123.0, 56.5)} "
            f"{cubic(150.0, 57.0, 169.0, 66.0, 160.0, 79.5)} {quad(129.0, 74.0, 95.0, 81.0)} Z"
        )
        hi_d = f"{move(94.0, 71.5)} {cubic(102.0, 61.0, 125.0, 59.4, 143.0, 63.8)} {cubic(124.0, 64.0, 108.0, 66.5, 99.0, 73.0)} Z"
        fold_d = f"{move(90.0, 73.5)} {quad(106.0, 75.5, 120.0, 72.5)} {quad(105.0, 78.5, 90.0, 76.5)} Z"
        stem_d = f"{move(122.0, 57.0)} {quad(119.5, 50.2, 114.5, 51.0)} {quad(114.2, 53.2, 116.5, 53.6)} {quad(119.0, 53.3, 120.2, 57.8)} Z"
        return SpeciesFit(z_offset=-88, paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.26),
            Prim(d=dome_d, grad=lin_grad(83, 56, 166, 84, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=fold_d, fill="accent_primary:-0.30", opacity=0.30),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.30),
            Prim(d=band_d, grad=lin_grad(96, 74, 159, 86, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])

    if ang == "prof":
        band_d = f"{move(91.5, 81.5)} {quad(125.0, 74.8, 157.5, 79.8)} {line(156.0, 84.8)} {quad(125.0, 80.2, 92.5, 86.2)} Z"
        sh_d = f"{move(92.5, 86.2)} {quad(125.0, 80.2, 156.0, 84.8)} {quad(125.0, 84.0, 92.5, 89.2)} Z"
        dome_d = (
            f"{move(90.5, 81.5)} {cubic(77.0, 76.2, 86.0, 57.5, 120.0, 57.0)} "
            f"{cubic(147.0, 56.5, 166.0, 66.8, 158.0, 80.0)} {quad(125.0, 74.8, 90.5, 81.5)} Z"
        )
        hi_d = f"{move(92.0, 72.5)} {cubic(100.0, 61.5, 123.0, 60.0, 141.0, 64.5)} {cubic(122.0, 64.5, 105.0, 67.0, 96.5, 73.5)} Z"
        stem_d = f"{move(114.5, 57.5)} {quad(110.5, 50.8, 105.5, 52.0)} {quad(105.5, 54.2, 108.0, 54.4)} {quad(111.5, 54.0, 112.8, 58.2)} Z"
        return SpeciesFit(z_offset=-88, paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.26),
            Prim(d=dome_d, grad=lin_grad(79, 56, 164, 84, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.30),
            Prim(d=band_d, grad=lin_grad(92, 75, 157, 86, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])

    # BACK (180°): z_offset=0 (effZ=150) > head (60) > both rear ears (59)!
    sh_d = f"{move(cx - 32.0, 86.2)} {quad(cx, 80.2, cx + 32.0, 84.4)} {quad(cx, 85.4, cx - 32.0, 90.2)} Z"
    band_d = f"{move(cx - 32.5, 81.2)} {quad(cx, 74.8, cx + 32.5, 79.0)} {line(cx + 31.8, 84.6)} {quad(cx, 80.6, cx - 31.8, 86.6)} Z"
    dome_d = (
        f"{move(cx - 33.5, 81.2)} {cubic(cx - 44.0, 68.0, cx - 27.0, 54.5, cx + 2.0, 55.0)} "
        f"{cubic(cx + 29.0, 55.5, cx + 45.0, 65.8, cx + 33.5, 79.0)} {quad(cx, 74.8, cx - 33.5, 81.2)} Z"
    )
    hi_d = f"{move(cx - 28.0, 71.8)} {cubic(cx - 22.0, 60.0, cx - 2.0, 57.5, cx + 16.0, 61.2)} {cubic(cx, 62.2, cx - 15.0, 65.2, cx - 23.0, 72.8)} Z"
    fold_d = f"{move(cx + 9.0, 69.8)} {quad(cx + 25.0, 68.6, cx + 34.0, 73.2)} {quad(cx + 22.0, 74.2, cx + 9.0, 69.8)} Z"
    stem_d = f"{move(cx - 1.5, 55.5)} {quad(cx - 4.8, 49.0, cx - 10.2, 49.8)} {quad(cx - 10.8, 52.0, cx - 8.6, 52.6)} {quad(cx - 5.6, 52.2, cx - 4.5, 56.2)} Z"
    return SpeciesFit(z_offset=0, paths=[
        Prim(d=sh_d, fill="#2E1C28", opacity=0.26),
        Prim(d=dome_d, grad=lin_grad(cx - 40, 55, cx + 40, 83, "accent_primary:+0.22", "accent_primary:-0.04", "accent_primary:-0.28")),
        Prim(d=fold_d, fill="accent_primary:-0.30", opacity=0.28),
        Prim(d=hi_d, fill=CREAM_HI, opacity=0.22),
        Prim(d=band_d, grad=lin_grad(cx - 32, 75, cx + 32, 86, "accent_primary:-0.18", "accent_primary:-0.36")),
        Prim(d=stem_d, fill="accent_primary:-0.36"),
    ])
