"""Gold-standard Mobbin-grounded multi-angle fits & bare anatomy for #35 Kingfisher.

- Electric teal-cobalt plumage, warm rust-copper chest, diving dagger beak & cobalt-rust tail wedge
- Sculpted layered avian wings (outward curve in FRONT/BACK; folded near wing + far wing in 3/4 R/PROFILE)
- Tailored A-line trench coat (rust-copper placket) + cuff straps + rust wing-tip paws + held mug
- True 3D-coherent Parisian wool beret snugly seated on the crown (spiky crest peeks cleanly behind!):
    ALL 4 angles: beret(150) > markings(64) > head(60) > teal crest tuft(58)
- Exact GROUND_Y=318.0 dead-flat soles (bare feet + hiking boots), zero duplicate sneakers, 0 strokes
"""

from __future__ import annotations

from ...geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d
from ...schema import CREAM_HI, Prim, SpeciesFit, lin_grad
from ...species_registry import SpeciesSpec

KF_HI = "#55A1AF"
KF_MID = "#387E8C"
KF_LO = "#225460"
KF_FAR = "#1B444E"
KF_BL_HI = "#EB9B66"
KF_BL_MID = "#D67C46"
KF_BL_LO = "#A3562B"
KF_PW_HI = "#E99562"
KF_PW_MID = "#D47544"
KF_PW_LO = "#9E4F26"
KF_PW_FAR = "#874320"

TR_HI = "#EAD3AD"
TR_MID = "#CFAF83"
TR_LO = "#A38155"
TR_DK = "#7A5B37"
TR_BELT = "#B38E60"
TR_SH = "#232229"
HORN_DK = "#4A2E26"
HORN_HI = "#9C7458"
PLACKET = "#D67C46"


def kf_paw_prims(
    px: float, py: float, *, bone_id: str, facing: str = "3q", far: bool = False, scale: float = 1.0,
) -> list[Prim]:
    hi = KF_PW_FAR if far else KF_PW_HI
    mid = KF_PW_FAR if far else KF_PW_MID
    lo = "#6E351A" if far else KF_PW_LO
    s = scale
    if facing == "back":
        d = (
            f"{move(px - 6.6 * s, py - 3.8 * s)} "
            f"{cubic(px - 8.8 * s, py + 1.8 * s, px - 7.8 * s, py + 8.6 * s, px - 1.5 * s, py + 10.2 * s)} "
            f"{cubic(px + 2.6 * s, py + 10.6 * s, px + 7.8 * s, py + 8.6 * s, px + 7.6 * s, py + 1.8 * s)} "
            f"{cubic(px + 7.6 * s, py - 1.6 * s, px + 5.4 * s, py - 4.0 * s, px + 4.8 * s, py - 4.0 * s)} Z"
        )
        return [
            Prim(d=d, grad=lin_grad(px - 8 * s, py - 4 * s, px + 8 * s, py + 10 * s, hi, mid, lo), bone_id=bone_id),
            Prim(d=ellipse_d(px - 1.8 * s, py + 1.4 * s, 2.5 * s, 3.2 * s), fill="#FFFFFF", opacity=0.18 if far else 0.28, bone_id=bone_id),
        ]
    d = (
        f"{move(px - 6.4 * s, py - 4.2 * s)} "
        f"{cubic(px - 8.6 * s, py + 2.0 * s, px - 5.4 * s, py + 9.0 * s, px + 1.5 * s, py + 10.0 * s)} "
        f"{cubic(px + 7.2 * s, py + 10.4 * s, px + 9.6 * s, py + 6.0 * s, px + 9.0 * s, py + 1.6 * s)} "
        f"{cubic(px + 11.6 * s, py + 0.4 * s, px + 10.6 * s, py - 4.2 * s, px + 6.8 * s, py - 3.8 * s)} "
        f"{line(px + 5.4 * s, py - 4.2 * s)} Z"
    )
    return [
        Prim(d=d, grad=lin_grad(px - 8 * s, py - 4 * s, px + 11 * s, py + 10 * s, hi, mid, lo), bone_id=bone_id),
        Prim(d=ellipse_d(px - 1.2 * s, py + 1.6 * s, 2.8 * s, 3.4 * s), fill="#FFFFFF", opacity=0.18 if far else 0.28, bone_id=bone_id),
    ]


def kf_bare_torso(s: SpeciesSpec, ang: str) -> list[Prim]:
    cx, ny, wy, cy = 128.0, s.neck_y - 4.0, s.waist_y, s.crotch_y + 4.0
    if ang == "prof":
        body = (
            f"{move(113, ny)} {cubic(97, ny + 14, 92, wy - 2, 98, cy - 10)} "
            f"{cubic(104, cy + 9, 136, cy + 9, 152, cy - 10)} "
            f"{cubic(162, wy + 8, 156, ny + 18, 141, ny)} Z"
        )
        bib = f"{move(133, ny + 4)} {cubic(152, ny + 16, 159, wy, 151, cy - 12)} {cubic(143, cy - 4, 135, wy + 9, 133, ny + 4)} Z"
        return [
            Prim(d=body, grad=lin_grad(94, ny, 160, cy, KF_HI, KF_MID, KF_LO)),
            Prim(d=bib, grad=lin_grad(133, ny + 4, 157, cy - 10, KF_BL_HI, KF_BL_MID, KF_BL_LO)),
            Prim(d=f"{move(113, ny)} {quad(128, ny + 13, 141, ny)} Z", fill=TR_SH, opacity=0.20),
        ]
    if ang == "3q":
        body = (
            f"{move(cx - 18, ny)} {cubic(cx - 32, ny + 12, cx - 36, wy + 3, cx - 32, cy - 9)} "
            f"{cubic(cx - 28, cy + 9, cx + 26, cy + 9, cx + 32, cy - 9)} "
            f"{cubic(cx + 36, wy + 3, cx + 31, ny + 13, cx + 18, ny)} Z"
        )
        bib = (
            f"{move(cx - 4, ny + 4)} {cubic(cx + 18, ny + 12, cx + 28, wy + 6, cx + 22, cy - 9)} "
            f"{cubic(cx + 9, cy + 3, cx - 8, cy - 2, cx - 11, wy + 2)} {cubic(cx - 12, ny + 20, cx - 8, ny + 10, cx - 4, ny + 4)} Z"
        )
        return [
            Prim(d=body, grad=lin_grad(cx - 35, ny, cx + 35, cy, KF_HI, KF_MID, KF_LO)),
            Prim(d=bib, grad=lin_grad(cx - 10, ny + 4, cx + 24, cy - 5, KF_BL_HI, KF_BL_MID, KF_BL_LO)),
            Prim(d=f"{move(cx - 17, ny)} {quad(cx + 3, ny + 14, cx + 18, ny)} Z", fill=TR_SH, opacity=0.20),
        ]
    body = (
        f"{move(cx - 18, ny)} {cubic(cx - 32, ny + 12, cx - 37, wy + 6, cx - 33, cy - 9)} "
        f"{cubic(cx - 28, cy + 9, cx + 28, cy + 9, cx + 33, cy - 9)} "
        f"{cubic(cx + 37, wy + 6, cx + 32, ny + 12, cx + 18, ny)} Z"
    )
    prims = [Prim(d=body, grad=lin_grad(cx - 36, ny, cx + 36, cy, KF_HI, KF_MID, KF_LO))]
    if ang == "front":
        prims.append(Prim(
            d=f"{move(cx - 14, ny + 4)} {cubic(cx - 24, ny + 22, cx - 24, cy - 14, cx, cy - 1)} {cubic(cx + 24, cy - 14, cx + 24, ny + 22, cx + 14, ny + 4)} Z",
            grad=lin_grad(cx - 20, ny + 4, cx + 20, cy - 1, KF_BL_HI, KF_BL_MID, KF_BL_LO),
        ))
    else:
        prims.append(Prim(d=ellipse_d(cx - 9, wy - 6, 12, 20), fill="#FFFFFF", opacity=0.16))
        prims.append(Prim(d=" ".join(ellipse_d(cx + ox, ny + oy, 3.0, 2.0) for ox, oy in ((-10, 26), (8, 30), (-4, 48), (12, 54))), fill=KF_HI, opacity=0.58))
    prims.append(Prim(d=f"{move(cx - 18, ny)} {quad(cx, ny + 13, cx + 18, ny)} Z", fill=TR_SH, opacity=0.18))
    return prims


def kf_bare_legs_and_feet(s: SpeciesSpec, ang: str) -> list[Prim]:
    cx = 128.0
    if ang == "3q":
        pairs = ((116.0, 318.0, True), (138.0, 318.0, False))
        hw_top, hw_bot = 6.8, 4.4
    elif ang == "prof":
        pairs = ((124.0, 318.0, True), (130.0, 318.0, False))
        hw_top, hw_bot = 6.6, 4.2
    else:
        pairs = ((cx - 12.5, 318.0, False), (cx + 12.5, 318.0, False))
        hw_top, hw_bot = 7.6, 5.4
    out: list[Prim] = []
    for lx, sy, is_far in pairs:
        f_hi = KF_FAR if is_far else KF_HI
        f_mid = KF_FAR if is_far else KF_MID
        ft = KF_PW_FAR if is_far else KF_PW_MID
        leg_d = (
            f"{move(lx - hw_top, 244)} {cubic(lx - hw_top - 0.5, 270, lx - hw_bot - 0.8, 290, lx - hw_bot, sy - 8)} "
            f"{line(lx + hw_bot, sy - 8)} {cubic(lx + hw_bot + 0.8, 290, lx + hw_top + 0.5, 270, lx + hw_top, 244)} Z"
        )
        out.append(Prim(d=leg_d, grad=lin_grad(lx - hw_top, 244, lx + hw_top, sy - 8, f_hi, f_mid, KF_LO), bone_id="hips"))
        if ang in ("3q", "prof"):
            ft_d = f"{move(lx - 5.6, sy)} {line(lx - 5.0, sy - 10.2)} {cubic(lx + 0.8, sy - 12.0, lx + 14.8, sy - 9.2, lx + 15.8, sy)} Z"
            out.append(Prim(d=ft_d, fill=ft, bone_id="hips"))
            out.append(Prim(d=rounded_rect_d(lx - 5.6, sy - 2.2, 21.4, 2.2, 1.0), fill="#6E351A", opacity=0.45, bone_id="hips"))
        else:
            fh = 9.6 if ang == "front" else 10.8
            fw = 18.8 if ang == "back" else 20.0
            out.append(Prim(d=rounded_rect_d(lx - fw * 0.5, sy - 10.8, fw, fh, 4.6), fill=ft, bone_id="hips"))
    return out


def kf_bare_arms(s: SpeciesSpec, ang: str) -> list[Prim]:
    ny, sy = s.neck_y, s.shoulder_y + 4.0
    if ang == "3q":
        far = [
            Prim(d=f"{move(143, ny + 8)} {cubic(157, ny + 14, 166, sy + 27, 162, sy + 46)} {cubic(159, sy + 52, 152, sy + 50, 150, sy + 42)} {cubic(149, sy + 29, 146, sy + 18, 143, ny + 8)} Z", fill=KF_FAR, bone_id="arm_r"),
        ]
        near = [
            Prim(d=f"{move(111, ny + 7)} {cubic(92, ny + 12, 80, sy + 28, 86, sy + 47)} {cubic(92, sy + 58, 106, sy + 60, 116, sy + 53)} {cubic(114, sy + 38, 112, sy + 24, 111, ny + 7)} Z", grad=lin_grad(82, ny + 7, 117, sy + 58, KF_HI, KF_MID, KF_LO), bone_id="arm_l"),
            Prim(d=f"{move(96, sy + 24)} {cubic(91, sy + 36, 96, sy + 48, 107, sy + 52)} {cubic(106, sy + 40, 103, sy + 30, 96, sy + 24)} Z", fill=KF_LO, opacity=0.45, bone_id="arm_l"),
        ]
        return far + near
    if ang == "prof":
        return [
            Prim(d=f"{move(119, ny + 8)} {cubic(101, ny + 14, 94, sy + 29, 102, sy + 46)} {cubic(111, sy + 57, 128, sy + 56, 139, sy + 45)} {cubic(133, sy + 31, 128, sy + 18, 119, ny + 8)} Z", grad=lin_grad(97, ny + 8, 139, sy + 54, KF_HI, KF_MID, KF_LO), bone_id="arm_l"),
            Prim(d=f"{move(109, sy + 26)} {cubic(107, sy + 39, 115, sy + 48, 128, sy + 49)} {cubic(124, sy + 37, 117, sy + 30, 109, sy + 26)} Z", fill=KF_LO, opacity=0.45, bone_id="arm_l"),
        ]
    out: list[Prim] = []
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        sx = 128.0 + side * 21.0
        wx = 128.0 + side * 42.0
        wy = sy + 46.0
        d = f"{move(sx, ny + 7)} {cubic(sx + side * 15, ny + 11, wx + side * 8, sy + 22, wx + side * 4, wy)} {cubic(wx - side * 4, wy + 8, wx - side * 12, wy + 4, wx - side * 10, wy - 4)} {cubic(wx - side * 8, sy + 26, sx - side * 2, sy + 18, sx, ny + 7)} Z"
        out.append(Prim(d=d, grad=lin_grad(sx - 8, ny + 7, wx + 8, wy, KF_HI if side < 0 else KF_MID, KF_MID, KF_LO), bone_id=bid))
    return out


def _trench_sleeve_3q_near(ny: float, sy: float) -> list[Prim]:
    cast_sh = f"{move(93.0, ny + 14.0)} {cubic(87.0, sy + 20.0, 91.0, sy + 44.0, 103.0, sy + 64.0)} {line(124.0, sy + 61.0)} {cubic(117.0, sy + 44.0, 117.0, sy + 22.0, 115.0, ny + 16.0)} Z"
    sleeve_d = (
        f"{move(109.0, ny + 3.0)} {cubic(92.0, ny + 7.0, 82.0, sy + 20.0, 84.0, sy + 38.0)} "
        f"{cubic(86.0, sy + 50.0, 93.0, sy + 57.0, 102.0, sy + 61.5)} {line(120.0, sy + 57.5)} "
        f"{cubic(114.5, sy + 45.0, 112.5, sy + 32.0, 112.0, sy + 20.0)} {cubic(111.5, ny + 14.0, 112.0, ny + 6.0, 109.0, ny + 3.0)} Z"
    )
    hi_plane = f"{move(104.5, ny + 7.0)} {cubic(93.0, ny + 10.0, 85.5, sy + 22.0, 87.5, sy + 38.0)} {quad(91.0, sy + 50.0, 96.0, sy + 53.0)} {cubic(93.0, sy + 38.0, 95.5, sy + 22.0, 104.5, ny + 7.0)} Z"
    fold = f"{move(102.5, sy + 27.5)} {quad(112.5, sy + 31.0, 114.0, sy + 34.5)} {quad(107.0, sy + 33.5, 102.5, sy + 27.5)} Z"
    return [
        Prim(d=cast_sh, fill=TR_SH, opacity=0.22, bone_id="arm_l"),
        Prim(d=sleeve_d, grad=lin_grad(83.0, ny + 4.0, 121.0, sy + 60.0, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=hi_plane, fill=CREAM_HI, opacity=0.24, bone_id="arm_l"),
        Prim(d=fold, fill=TR_DK, opacity=0.38, bone_id="arm_l"),
        Prim(d=rounded_rect_d(100.0, sy + 50.8, 21.0, 9.2, 3.6), grad=lin_grad(100.0, sy + 50.8, 121.0, sy + 60.0, TR_MID, TR_LO, TR_DK), bone_id="arm_l"),
        Prim(d=rounded_rect_d(99.0, sy + 48.0, 16.0, 4.4, 2.0), fill=TR_BELT, bone_id="arm_l"),
        Prim(d=ellipse_d(112.0, sy + 50.2, 2.1, 2.1), fill=HORN_DK, bone_id="arm_l"),
        Prim(d=ellipse_d(111.4, sy + 49.6, 0.75, 0.7), fill=HORN_HI, bone_id="arm_l"),
        Prim(d=ellipse_d(112.0, sy + 65.5, 9.2, 7.2), fill=TR_SH, opacity=0.18, bone_id="arm_l"),
        *kf_paw_prims(111.0, sy + 62.5, bone_id="arm_l", facing="3q", scale=0.90),
    ]


def _trench_sleeve_3q_far(ny: float, sy: float) -> list[Prim]:
    far_sl = f"{move(143.0, ny + 6.0)} {cubic(157.0, ny + 13.0, 168.0, sy + 21.0, 169.0, sy + 35.0)} {quad(169.5, sy + 44.0, 164.5, sy + 49.0)} {line(152.5, sy + 47.0)} {cubic(151.5, sy + 32.0, 147.5, sy + 18.0, 143.0, ny + 6.0)} Z"
    return [
        Prim(d=far_sl, grad=lin_grad(145.0, ny + 6.0, 169.0, sy + 49.0, TR_MID, TR_LO, "#684B2C"), bone_id="arm_r"),
        Prim(d=rounded_rect_d(152.2, sy + 42.0, 15.8, 7.2, 3.0), fill="#5E4326", bone_id="arm_r"),
        Prim(d=rounded_rect_d(153.5, sy + 39.2, 11.8, 3.6, 1.6), fill=TR_BELT, bone_id="arm_r"),
        *kf_paw_prims(160.5, sy + 50.5, bone_id="arm_r", facing="3q", far=True, scale=0.82),
    ]


def _trench_sleeve_prof_near(ny: float, sy: float) -> list[Prim]:
    cast_sh = f"{move(112.0, ny + 12.0)} {cubic(103.0, sy + 19.0, 108.0, sy + 42.0, 128.0, sy + 57.0)} {line(156.0, sy + 54.0)} {cubic(143.0, sy + 39.0, 135.0, sy + 22.0, 131.0, ny + 14.0)} Z"
    sleeve_d = (
        f"{move(117.0, ny + 4.5)} {cubic(102.0, ny + 8.5, 96.5, sy + 22.0, 102.5, sy + 38.0)} "
        f"{cubic(107.0, sy + 50.0, 123.0, sy + 56.0, 145.0, sy + 53.5)} {line(144.5, sy + 37.0)} "
        f"{cubic(130.0, sy + 36.0, 126.0, sy + 30.0, 127.0, sy + 18.0)} {cubic(128.0, ny + 11.0, 124.5, ny + 5.5, 117.0, ny + 4.5)} Z"
    )
    hi_plane = f"{move(115.0, ny + 7.5)} {cubic(105.0, ny + 11.0, 101.0, sy + 24.0, 106.0, sy + 37.0)} {quad(110.0, sy + 43.5, 116.0, sy + 42.0)} {cubic(111.5, sy + 30.0, 112.5, sy + 16.0, 115.0, ny + 7.5)} Z"
    fold = f"{move(116.5, sy + 30.0)} {quad(126.0, sy + 34.5, 130.0, sy + 38.5)} {quad(120.5, sy + 38.0, 116.5, sy + 30.0)} Z"
    return [
        Prim(d=cast_sh, fill=TR_SH, opacity=0.22, bone_id="arm_l"),
        Prim(d=sleeve_d, grad=lin_grad(99.0, ny + 4.5, 146.0, sy + 55.0, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=hi_plane, fill=CREAM_HI, opacity=0.24, bone_id="arm_l"),
        Prim(d=fold, fill=TR_DK, opacity=0.40, bone_id="arm_l"),
        Prim(d=rounded_rect_d(139.0, sy + 35.8, 9.2, 20.4, 3.6), grad=lin_grad(139.0, sy + 35.8, 148.2, sy + 56.0, TR_MID, TR_LO, TR_DK), bone_id="arm_l"),
        Prim(d=rounded_rect_d(134.4, sy + 37.2, 4.6, 16.2, 1.8), fill=TR_BELT, bone_id="arm_l"),
        Prim(d=ellipse_d(136.8, sy + 47.8, 2.0, 2.0), fill=HORN_DK, bone_id="arm_l"),
        Prim(d=ellipse_d(136.2, sy + 47.2, 0.7, 0.65), fill=HORN_HI, bone_id="arm_l"),
        *kf_paw_prims(152.0, sy + 44.0, bone_id="arm_l", facing="3q", scale=0.88),
    ]


def _trench_sleeves_back(s: SpeciesSpec, ny: float, sy: float) -> list[Prim]:
    out: list[Prim] = []
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        sx = 128.0 + side * 21.0
        wx = 128.0 + side * 42.0
        wy = sy + 47.5
        sl_d = (
            f"{move(sx - side * 4.0, ny + 3.8)} {cubic(sx + side * 13.5, ny + 7.0, wx + side * 10.0, sy + 20.0, wx + side * 9.0, wy)} "
            f"{line(wx - side * 9.0, wy)} {cubic(wx - side * 7.0, sy + 26.0, sx - side * 2.0, sy + 16.0, sx - side * 4.0, ny + 3.8)} Z"
        )
        g_hi, g_mid, g_lo = (TR_HI, TR_MID, TR_LO) if side < 0 else (TR_MID, TR_LO, TR_DK)
        out.extend([
            Prim(d=sl_d, grad=lin_grad(sx - 10, ny + 3, wx + 10, wy, g_hi, g_mid, g_lo), bone_id=bid),
            Prim(d=rounded_rect_d(wx - 9.2, wy - 7.8, 18.4, 8.2, 3.2), fill=TR_DK, bone_id=bid),
            Prim(d=rounded_rect_d(wx - 7.8, wy - 10.8, 11.8, 4.0, 1.8), fill=TR_BELT, bone_id=bid),
            Prim(d=ellipse_d(wx + side * 2.2, wy - 8.8, 1.8, 1.8), fill=HORN_DK, bone_id=bid),
            *kf_paw_prims(wx, wy + 5.0, bone_id=bid, facing="back", scale=0.84),
        ])
    return out


def kf_trench_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    cx, ny, sy, wy, hem_y = 128.0, s.neck_y + (1.0 if ang != "back" else 0.0), s.shoulder_y + 4.0, s.waist_y - 3.0, 274.0
    if ang == "3q":
        coat_d = (
            f"{move(cx - 18.5, ny + 1.2)} {cubic(cx - 29.5, ny + 5.5, cx - 32.5, wy - 10.0, cx - 31.5, wy + 3.5)} "
            f"{cubic(cx - 36.5, wy + 22.0, cx - 40.5, hem_y - 14.0, cx - 38.5, hem_y)} "
            f"{quad(cx + 5.0, hem_y + 9.0, cx + 38.0, hem_y - 1.5)} "
            f"{cubic(cx + 41.5, hem_y - 22.0, cx + 36.0, wy + 18.0, cx + 31.0, wy + 2.0)} "
            f"{cubic(cx + 33.0, wy - 14.0, cx + 27.0, ny + 6.0, cx + 17.5, ny + 1.2)} Z"
        )
        right_sh = f"{move(cx + 17.5, ny + 16.0)} {cubic(cx + 29.0, wy - 8.0, cx + 36.0, hem_y - 24.0, cx + 37.0, hem_y - 2.0)} {line(cx + 23.0, hem_y + 3.0)} {cubic(cx + 23.0, hem_y - 26.0, cx + 19.5, wy + 4.0, cx + 17.5, ny + 16.0)} Z"
        return SpeciesFit(paths=[
            *_trench_sleeve_3q_far(ny, sy),
            Prim(d=coat_d, grad=lin_grad(cx - 40, ny, cx + 40, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
            Prim(d=right_sh, fill=TR_SH, opacity=0.16, bone_id="torso"),
            Prim(d=f"{move(cx - 17, ny)} {quad(cx + 4, ny + 15, cx + 18, ny)} Z", fill=TR_SH, opacity=0.22, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 3.5, ny + 10.0, 11.0, hem_y - ny - 7.0, 2.0), fill=PLACKET, bone_id="torso"),
            Prim(d=f"{move(cx - 10, ny + 2)} {line(cx - 2, ny + 28)} {line(cx + 5.0, ny + 34)} {line(cx + 5.0, ny + 11)} Z", fill="#F0DBB8", bone_id="torso"),
            Prim(d=f"{move(cx + 18, ny + 2)} {line(cx + 18, ny + 28)} {line(cx + 13.5, ny + 34)} {line(cx + 13.5, ny + 11)} Z", fill="#D6B98C", bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 31.5, wy + 5.8, 63.5, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 32.5, wy, 65.5, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 2.5, wy - 1.4, 10.8, 11.4, 3.2), fill="#D8BA8E", bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 5.2, wy + 1.4, 5.4, 5.8, 1.4), fill=TR_BELT, bone_id="torso"),
            Prim(d=" ".join(ellipse_d(bx, by, 2.4, 2.4) for bx in (cx - 1.5, cx + 18.5) for by in (wy + 17.5, wy + 33.5)), fill=HORN_DK, bone_id="torso"),
            Prim(d=" ".join(ellipse_d(bx - 0.6, by - 0.6, 0.85, 0.8) for bx in (cx - 1.5, cx + 18.5) for by in (wy + 17.5, wy + 33.5)), fill=HORN_HI, bone_id="torso"),
            Prim(d=f"{move(cx - 38.0, hem_y - 3)} {quad(cx + 4, hem_y + 4, cx + 36.5, hem_y - 3)} {line(cx + 36.5, hem_y + 1)} {quad(cx + 4, hem_y + 9, cx - 38.0, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
            *_trench_sleeve_3q_near(ny, sy),
        ])
    if ang == "prof":
        coat_d = (
            f"{move(114.0, ny + 1.2)} {cubic(98.0, ny + 6.5, 95.0, wy - 8.0, 99.0, wy + 4.0)} "
            f"{cubic(91.5, wy + 24.0, 88.0, hem_y - 14.0, 92.0, hem_y)} "
            f"{quad(128.0, hem_y + 8.0, 161.5, hem_y - 1.0)} "
            f"{cubic(165.0, hem_y - 20.0, 161.0, wy + 18.0, 154.5, wy + 2.0)} "
            f"{cubic(157.5, wy - 16.0, 151.5, ny + 14.0, 140.0, ny + 1.2)} Z"
        )
        return SpeciesFit(paths=[
            Prim(d=coat_d, grad=lin_grad(90.0, ny, 164.0, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
            Prim(d=f"{move(114, ny)} {quad(128, ny + 14, 141, ny)} Z", fill=TR_SH, opacity=0.22, bone_id="torso"),
            Prim(d=f"{move(141, ny + 1)} {line(150, ny + 1)} {line(155, ny + 26)} {line(144, ny + 27)} Z", fill=PLACKET, bone_id="torso"),
            Prim(d=f"{move(132, ny + 2)} {line(144, ny + 2)} {line(153, ny + 28)} {line(138, ny + 34)} Z", fill="#F0DBB8", bone_id="torso"),
            Prim(d=rounded_rect_d(97.5, wy + 5.6, 57.0, 3.6, 1.5), fill=TR_SH, opacity=0.20, bone_id="torso"),
            Prim(d=rounded_rect_d(97.0, wy, 57.5, 8.4, 3.6), fill=TR_BELT, bone_id="torso"),
            Prim(d=rounded_rect_d(143.5, wy - 1.2, 9.6, 10.8, 3.0), fill="#D8BA8E", bone_id="torso"),
            Prim(d=rounded_rect_d(128.0, wy + 19.0, 20.0, 5.4, 2.2), fill=TR_DK, opacity=0.68, bone_id="torso"),
            Prim(d=f"{move(92.0, hem_y - 3)} {quad(128, hem_y + 4, 160.0, hem_y - 3)} {line(160.0, hem_y + 1)} {quad(128, hem_y + 8, 92.0, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
            *_trench_sleeve_prof_near(ny, sy),
        ])
    coat_d = (
        f"{move(cx - 19.0, ny)} {cubic(cx - 30.0, ny + 5.5, cx - 33.0, wy - 10.0, cx - 32.0, wy + 4.0)} "
        f"{cubic(cx - 37.0, wy + 22.0, cx - 41.0, hem_y - 16.0, cx - 38.5, hem_y)} "
        f"{quad(cx, hem_y + 8.0, cx + 38.5, hem_y)} "
        f"{cubic(cx + 41.0, hem_y - 16.0, cx + 37.0, wy + 22.0, cx + 32.0, wy + 4.0)} "
        f"{cubic(cx + 33.0, wy - 10.0, cx + 30.0, ny + 5.5, cx + 19.0, ny)} Z"
    )
    return SpeciesFit(paths=[
        Prim(d=coat_d, grad=lin_grad(cx - 40, ny, cx + 40, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
        *_trench_sleeves_back(s, ny, sy),
        Prim(d=f"{move(cx - 30.0, ny + 22)} {quad(cx, ny + 38, cx + 30.0, ny + 22)} {line(cx + 28.0, ny + 27)} {quad(cx, ny + 42, cx - 28.0, ny + 27)} Z", fill=TR_SH, opacity=0.18, bone_id="torso"),
        Prim(d=f"{move(cx - 30.0, ny + 2)} {quad(cx, ny + 18, cx + 30.0, ny + 2)} {line(cx + 30.0, ny + 23)} {quad(cx, ny + 37, cx - 30.0, ny + 23)} Z", grad=lin_grad(cx - 30, ny + 2, cx + 30, ny + 36, "#F0DAB5", TR_MID), bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 1.4, hem_y - 34, 2.8, 35, 1.2), fill=TR_DK, opacity=0.55, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 32.0, wy + 5.8, 64.0, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 33.5, wy, 67.0, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
        Prim(d=f"{move(cx - 4.4, wy + 5.0)} {line(cx - 12.5, wy + 24.5)} {line(cx - 5.2, wy + 26.5)} {line(cx + 0.5, wy + 6.0)} Z", fill=TR_LO, bone_id="torso"),
        Prim(d=f"{move(cx + 4.4, wy + 5.0)} {line(cx + 13.0, wy + 24.5)} {line(cx + 5.6, wy + 26.5)} {line(cx - 0.5, wy + 6.0)} Z", fill=TR_DK, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 5.2, wy - 0.8, 10.4, 9.8, 3.4), fill="#C9A87C", bone_id="torso"),
        Prim(d=f"{move(cx - 26, ny + 8)} {quad(cx - 10, ny + 14, cx - 2, ny + 16)} {quad(cx - 12, ny + 18, cx - 26, ny + 13)} Z", fill=CREAM_HI, opacity=0.22, bone_id="torso"),
    ])


def kf_front_trench_fit(s: SpeciesSpec) -> SpeciesFit:
    cx, ny, sy, wy, hem_y = 128.0, s.neck_y, s.shoulder_y + 4.0, s.waist_y - 3.0, 274.0
    coat_d = (
        f"{move(cx - 19, ny)} {cubic(cx - 30.0, ny + 5.5, cx - 33.0, wy - 10, cx - 32.0, wy + 4)} "
        f"{cubic(cx - 37.0, wy + 24, cx - 41.0, hem_y - 14, cx - 38.0, hem_y)} "
        f"{quad(cx, hem_y + 8, cx + 38.0, hem_y)} "
        f"{cubic(cx + 41.0, hem_y - 14, cx + 37.0, wy + 24, cx + 32.0, wy + 4)} "
        f"{cubic(cx + 33.0, wy - 10, cx + 30.0, ny + 5.5, cx + 19, ny)} Z"
    )
    sl_l = f"{move(cx - 21.0, ny + 3.5)} {cubic(cx - 38.0, ny + 9, cx - 48.0, sy + 24, cx - 47.0, sy + 45.5)} {line(cx - 33.0, sy + 46.5)} {cubic(cx - 32.0, sy + 29, cx - 28.0, sy + 18, cx - 21.0, ny + 3.5)} Z"
    sl_r = f"{move(cx + 21.0, ny + 3.5)} {cubic(cx + 39.0, ny + 9, cx + 51.0, sy + 20, cx + 52.0, sy + 40)} {line(cx + 38.0, sy + 44)} {cubic(cx + 36.0, sy + 27, cx + 29.0, sy + 18, cx + 21.0, ny + 3.5)} Z"
    return SpeciesFit(paths=[
        Prim(d=sl_l, grad=lin_grad(cx - 48, ny + 3.5, cx - 21, sy + 46.5, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=rounded_rect_d(cx - 48.5, sy + 40.5, 16.8, 7.6, 3.0), fill=TR_DK, bone_id="arm_l"),
        Prim(d=rounded_rect_d(cx - 47.0, sy + 37.8, 11.6, 3.8, 1.6), fill=TR_BELT, bone_id="arm_l"),
        *kf_paw_prims(cx - 40.2, sy + 51.5, bone_id="arm_l", facing="back", scale=0.84),
        Prim(d=sl_r, grad=lin_grad(cx + 21, ny + 3.5, cx + 52, sy + 44, TR_MID, TR_LO, TR_DK), bone_id="arm_r"),
        Prim(d=rounded_rect_d(cx + 36.5, sy + 35.8, 16.8, 7.6, 3.0), fill=TR_DK, bone_id="arm_r"),
        Prim(d=rounded_rect_d(cx + 38.0, sy + 33.0, 11.6, 3.8, 1.6), fill=TR_BELT, bone_id="arm_r"),
        *kf_paw_prims(cx + 45.2, sy + 46.5, bone_id="arm_r", facing="3q", scale=0.84),
        Prim(d=coat_d, grad=lin_grad(cx - 40, ny, cx + 40, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
        Prim(d=f"{move(cx - 18, ny)} {quad(cx, ny + 14, cx + 18, ny)} Z", fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 5.4, ny + 12, 10.8, hem_y - ny - 9, 2.0), fill=PLACKET, bone_id="torso"),
        Prim(d=f"{move(cx - 17, ny + 1)} {line(cx - 10.0, ny + 30)} {line(cx - 4.0, ny + 35)} {line(cx - 4.0, ny + 11)} Z", fill="#F0DBB8", bone_id="torso"),
        Prim(d=f"{move(cx + 17, ny + 1)} {line(cx + 10.0, ny + 30)} {line(cx + 4.0, ny + 35)} {line(cx + 4.0, ny + 11)} Z", fill="#D6B98C", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 32.5, wy + 5.8, 65.0, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 33.5, wy, 67.0, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 5.4, wy - 1.4, 10.8, 11.4, 3.2), fill="#D8BA8E", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 2.7, wy + 1.4, 5.4, 5.8, 1.4), fill=TR_BELT, bone_id="torso"),
        Prim(d=" ".join(ellipse_d(bx, by, 2.4, 2.4) for bx in (cx - 12.2, cx + 12.2) for by in (wy + 17.5, wy + 33.5)), fill=HORN_DK, bone_id="torso"),
        Prim(d=" ".join(ellipse_d(bx - 0.6, by - 0.6, 0.85, 0.8) for bx in (cx - 12.2, cx + 12.2) for by in (wy + 17.5, wy + 33.5)), fill=HORN_HI, bone_id="torso"),
        Prim(d=f"{move(cx - 38.0, hem_y - 3)} {quad(cx, hem_y + 4, cx + 38.0, hem_y - 3)} {line(cx + 38.0, hem_y + 1)} {quad(cx, hem_y + 9, cx - 38.0, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
    ])


def kf_coffee_cup_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    if ang == "back":
        return SpeciesFit(hidden=True)
    sy = s.shoulder_y + 4.0
    cx, cy = (158.0, sy + 40.5) if ang == "prof" else (164.0, sy + 45.2)
    return SpeciesFit(paths=[
        Prim(d=f"{move(cx - 7.5, cy - 7.5)} {cubic(cx - 14.5, cy - 6.5, cx - 14.5, cy + 5.5, cx - 6.8, cy + 6.2)} {line(cx - 6.8, cy + 3.2)} {cubic(cx - 10.6, cy + 2.4, cx - 10.6, cy - 3.6, cx - 6.8, cy - 4.4)} Z", fill="#C9B79F", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 8.2, cy - 9.8, 16.4, 18.6, 4.2), grad=lin_grad(cx - 8, cy - 10, cx + 8, cy + 9, CREAM_HI, "#F5EADC", "#C9B79F"), bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 8.6, cy - 3.8, 17.2, 8.0, 1.6), fill=PLACKET, bone_id="torso"),
        Prim(d=ellipse_d(cx, cy - 9.8, 8.2, 2.7), fill="#6B3F28", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 6.2, cy - 7.8, 2.8, 12.6, 1.2), fill=CREAM_HI, opacity=0.45, bone_id="torso"),
        Prim(d=ellipse_d(cx - 5.2, cy - 0.8, 4.8, 3.6), fill=KF_PW_MID, bone_id="torso"),
        Prim(d=ellipse_d(cx + 0.8, cy + 1.8, 3.4, 2.3), fill=KF_PW_HI, bone_id="torso"),
        Prim(d=ellipse_d(cx - 0.2, cy + 4.4, 2.8, 2.0), fill=KF_PW_MID, bone_id="torso"),
        Prim(d=f"{move(cx - 2.0, cy - 14.5)} {quad(cx - 5.5, cy - 22.0, cx - 0.5, cy - 28.5)} {quad(cx - 2.0, cy - 21.5, cx + 1.0, cy - 14.5)} Z", fill=CREAM_HI, opacity=0.68, bone_id="torso"),
        Prim(d=f"{move(cx + 2.6, cy - 13.5)} {quad(cx + 6.2, cy - 19.0, cx + 3.0, cy - 24.5)} {quad(cx + 3.4, cy - 18.8, cx + 0.8, cy - 13.5)} Z", fill=CREAM_HI, opacity=0.46, bone_id="torso"),
    ])


def kf_beret_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    """True 3D Parisian wool beret seated snugly on #35 Kingfisher's dome ahead of the spiky crest tuft."""
    cx = 128.0
    if ang == "front":
        dy = 3.0
        band_d = f"{move(cx - 33.0, 74.0 + dy)} {quad(cx, 66.0 + dy, cx + 33.0, 69.5 + dy)} {line(cx + 32.0, 74.8 + dy)} {quad(cx, 71.5 + dy, cx - 32.0, 78.8 + dy)} Z"
        sh_d = f"{move(cx - 32.0, 78.8 + dy)} {quad(cx, 71.5 + dy, cx + 32.0, 74.8 + dy)} {quad(cx, 75.6 + dy, cx - 32.0, 82.2 + dy)} Z"
        dome_d = (
            f"{move(cx - 34.5, 74.0 + dy)} {cubic(cx - 44.0, 60.0 + dy, cx - 28.0, 46.5 + dy, cx + 2.0, 47.0 + dy)} "
            f"{cubic(cx + 31.0, 47.5 + dy, cx + 44.5, 58.0 + dy, cx + 34.5, 69.5 + dy)} {quad(cx, 66.0 + dy, cx - 34.5, 74.0 + dy)} Z"
        )
        hi_d = f"{move(cx - 29.0, 64.5 + dy)} {cubic(cx - 22.5, 52.5 + dy, cx - 2.0, 50.0 + dy, cx + 18.0, 54.0 + dy)} {cubic(cx, 54.8 + dy, cx - 15.0, 57.5 + dy, cx - 23.5, 65.5 + dy)} Z"
        stem_d = f"{move(cx + 1.5, 47.5 + dy)} {quad(cx + 4.8, 40.5 + dy, cx + 10.2, 41.3 + dy)} {quad(cx + 10.8, 43.5 + dy, cx + 8.4, 44.1 + dy)} {quad(cx + 5.6, 43.7 + dy, cx + 4.5, 48.1 + dy)} Z"
        return SpeciesFit(z_offset=0, paths=[
            Prim(d=sh_d, fill="#241923", opacity=0.22),
            Prim(d=dome_d, grad=lin_grad(cx - 42, 46 + dy, cx + 42, 75 + dy, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.30),
            Prim(d=band_d, grad=lin_grad(cx - 33, 66 + dy, cx + 33, 79 + dy, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])
    if ang in ("3q", "prof"):
        dx = 3.0
        dy = 3.5
        band_d = f"{move(94.0 + dx, 76.0 + dy)} {quad(126.0 + dx, 67.5 + dy, 158.0 + dx, 73.5 + dy)} {line(156.5 + dx, 78.7 + dy)} {quad(126.0 + dx, 73.0 + dy, 95.0 + dx, 81.3 + dy)} Z"
        sh_d = f"{move(95.0 + dx, 81.3 + dy)} {quad(126.0 + dx, 73.0 + dy, 156.5 + dx, 78.7 + dy)} {quad(126.0 + dx, 77.5 + dy, 95.0 + dx, 84.2 + dy)} Z"
        dome_d = (
            f"{move(93.0 + dx, 76.0 + dy)} {cubic(80.0 + dx, 64.0 + dy, 92.0 + dx, 47.0 + dy, 122.0 + dx, 47.5 + dy)} "
            f"{cubic(149.0 + dx, 48.0 + dy, 167.0 + dx, 58.5 + dy, 159.0 + dx, 73.5 + dy)} {quad(126.0 + dx, 67.5 + dy, 93.0 + dx, 76.0 + dy)} Z"
        )
        hi_d = f"{move(96.0 + dx, 65.0 + dy)} {cubic(103.5 + dx, 53.0 + dy, 125.0 + dx, 51.0 + dy, 141.0 + dx, 56.0 + dy)} {cubic(123.5 + dx, 56.0 + dy, 108.0 + dx, 59.0 + dy, 99.0 + dx, 67.0 + dy)} Z"
        stem_d = f"{move(118.0 + dx, 48.0 + dy)} {quad(114.5 + dx, 41.0 + dy, 109.0 + dx, 42.0 + dy)} {quad(109.0 + dx, 44.2 + dy, 111.5 + dx, 44.6 + dy)} {quad(115.0 + dx, 44.2 + dy, 116.2 + dx, 48.8 + dy)} Z"
        return SpeciesFit(z_offset=0, paths=[
            Prim(d=sh_d, fill="#241923", opacity=0.24),
            Prim(d=dome_d, grad=lin_grad(82 + dx, 47 + dy, 165 + dx, 79 + dy, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.30),
            Prim(d=band_d, grad=lin_grad(94 + dx, 67 + dy, 157 + dx, 82 + dy, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])
    dy = 3.0
    sh_d = f"{move(cx - 33.5, 79.0 + dy)} {quad(cx, 72.5 + dy, cx + 33.5, 77.0 + dy)} {quad(cx, 78.0 + dy, cx - 33.5, 83.0 + dy)} Z"
    band_d = f"{move(cx - 34.0, 74.0 + dy)} {quad(cx, 67.5 + dy, cx + 34.0, 71.8 + dy)} {line(cx + 33.2, 77.4 + dy)} {quad(cx, 73.2 + dy, cx - 33.2, 79.4 + dy)} Z"
    dome_d = (
        f"{move(cx - 35.0, 74.0 + dy)} {cubic(cx - 44.5, 59.5 + dy, cx - 28.5, 45.5 + dy, cx + 2.0, 46.0 + dy)} "
        f"{cubic(cx + 30.5, 46.5 + dy, cx + 44.5, 57.5 + dy, cx + 35.0, 71.8 + dy)} {quad(cx, 67.5 + dy, cx - 35.0, 74.0 + dy)} Z"
    )
    hi_d = f"{move(cx - 28.5, 64.0 + dy)} {cubic(cx - 22.0, 51.5 + dy, cx - 2.0, 49.0 + dy, cx + 17.0, 52.5 + dy)} {cubic(cx, 53.5 + dy, cx - 14.5, 56.5 + dy, cx - 23.0, 65.0 + dy)} Z"
    stem_d = f"{move(cx - 1.5, 46.5 + dy)} {quad(cx - 4.8, 40.0 + dy, cx - 10.2, 41.0 + dy)} {quad(cx - 10.8, 43.2 + dy, cx - 8.6, 43.8 + dy)} {quad(cx - 5.6, 43.4 + dy, cx - 4.5, 47.4 + dy)} Z"
    return SpeciesFit(z_offset=0, paths=[
        Prim(d=sh_d, fill="#241923", opacity=0.24),
        Prim(d=dome_d, grad=lin_grad(cx - 42, 45 + dy, cx + 42, 77 + dy, "accent_primary:+0.22", "accent_primary:-0.04", "accent_primary:-0.28")),
        Prim(d=hi_d, fill=CREAM_HI, opacity=0.22),
        Prim(d=band_d, grad=lin_grad(cx - 33, 67 + dy, cx + 33, 80 + dy, "accent_primary:-0.18", "accent_primary:-0.36")),
        Prim(d=stem_d, fill="accent_primary:-0.36"),
    ])
