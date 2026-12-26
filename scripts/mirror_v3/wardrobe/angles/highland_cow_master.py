"""Gold-standard Mobbin-grounded multi-angle fits & bare anatomy for #24 Highland Cow.

- Shaggy copper-rust fur, warm oat bib, dark espresso hooves/paws, tufted tail & wide lyre horns
- Outward-flared arms with waist air gap (FRONT/BACK) & bent near arm + cast shadow + far arm (3/4 R/PROFILE)
- Broad tailored A-line trench coat (forest-sage placket) + cuff straps + hooves/paws + held mug
- True 3D-coherent Parisian wool beret with lyre horns:
    FRONT: head(60) < bangs(64) < beret(66) < horns(68)
    3/4 R: far horn(58) < head(60) < bangs(64) < beret(66) < near horn(68)
    PROFILE: head(60) < bangs(64) < beret(66) < near horn(68)
    BACK: horns(58) < head(60) < markings(64) < beret(150)
- Exact GROUND_Y=318.0 dead-flat soles (bare hooves + hiking boots), zero duplicate sneaker, 0 strokes
"""

from __future__ import annotations

from ...geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d
from ...schema import CREAM_HI, Prim, SpeciesFit, lin_grad
from ...species_registry import SpeciesSpec

HC_HI = "#C47550"
HC_MID = "#A85A38"
HC_LO = "#763A21"
HC_FAR = "#612E19"
HC_BB_HI = "#FAF0E0"
HC_BB_MID = "#E8CEAC"
HC_BB_LO = "#C6A884"
HC_PW_HI = "#824D36"
HC_PW_MID = "#663623"
HC_PW_LO = "#401F12"
HC_PW_FAR = "#4B2618"

TR_HI = "#EAD3AD"
TR_MID = "#CFAF83"
TR_LO = "#A38155"
TR_DK = "#7A5B37"
TR_BELT = "#B38E60"
TR_SH = "#332320"
HORN_DK = "#4A2E26"
HORN_HI = "#9C7458"
PLACKET = "#4D7A6C"


def hcow_hoof_prims(
    px: float, py: float, *, bone_id: str, facing: str = "3q", far: bool = False, scale: float = 1.0,
) -> list[Prim]:
    hi = HC_PW_FAR if far else HC_PW_HI
    mid = HC_PW_FAR if far else HC_PW_MID
    lo = "#2E150C" if far else HC_PW_LO
    s = scale
    if facing == "back":
        d = (
            f"{move(px - 7.4 * s, py - 3.8 * s)} "
            f"{cubic(px - 9.6 * s, py + 1.8 * s, px - 8.6 * s, py + 9.0 * s, px - 1.6 * s, py + 10.6 * s)} "
            f"{cubic(px + 2.8 * s, py + 11.0 * s, px + 8.6 * s, py + 9.0 * s, px + 8.4 * s, py + 1.8 * s)} "
            f"{cubic(px + 8.4 * s, py - 1.6 * s, px + 6.2 * s, py - 4.0 * s, px + 5.4 * s, py - 4.0 * s)} Z"
        )
        return [
            Prim(d=d, grad=lin_grad(px - 8 * s, py - 4 * s, px + 8 * s, py + 10 * s, hi, mid, lo), bone_id=bone_id),
            Prim(d=ellipse_d(px - 2.0 * s, py + 1.4 * s, 2.8 * s, 3.6 * s), fill=CREAM_HI, opacity=0.10 if far else 0.16, bone_id=bone_id),
        ]
    d = (
        f"{move(px - 7.0 * s, py - 4.2 * s)} "
        f"{cubic(px - 9.4 * s, py + 2.0 * s, px - 6.0 * s, py + 9.4 * s, px + 1.6 * s, py + 10.4 * s)} "
        f"{cubic(px + 8.0 * s, py + 10.8 * s, px + 10.6 * s, py + 6.0 * s, px + 10.0 * s, py + 1.6 * s)} "
        f"{cubic(px + 12.6 * s, py + 0.4 * s, px + 11.8 * s, py - 4.0 * s, px + 7.6 * s, py - 3.6 * s)} "
        f"{line(px + 6.2 * s, py - 4.2 * s)} Z"
    )
    return [
        Prim(d=d, grad=lin_grad(px - 8 * s, py - 4 * s, px + 11 * s, py + 10 * s, hi, mid, lo), bone_id=bone_id),
        Prim(d=ellipse_d(px - 1.2 * s, py + 1.6 * s, 3.2 * s, 3.8 * s), fill=CREAM_HI, opacity=0.10 if far else 0.18, bone_id=bone_id),
    ]


def hcow_bare_torso(s: SpeciesSpec, ang: str) -> list[Prim]:
    cx, ny, wy, cy = 128.0, s.neck_y - 6.0, s.waist_y, s.crotch_y + 6.0
    if ang == "prof":
        body = (
            f"{move(111, ny)} {cubic(91, ny + 14, 86, wy - 2, 92, cy - 10)} "
            f"{cubic(98, cy + 9, 139, cy + 9, 158, cy - 10)} "
            f"{cubic(168, wy + 8, 162, ny + 18, 144, ny)} Z"
        )
        bib = f"{move(134, ny + 4)} {cubic(157, ny + 16, 165, wy, 156, cy - 12)} {cubic(147, cy - 5, 137, wy + 9, 134, ny + 4)} Z"
        return [
            Prim(d=body, grad=lin_grad(88, ny, 165, cy, HC_HI, HC_MID, HC_LO)),
            Prim(d=bib, grad=lin_grad(134, ny + 4, 163, cy - 10, HC_BB_HI, HC_BB_MID, HC_BB_LO)),
            Prim(d=f"{move(111, ny)} {quad(128, ny + 13, 144, ny)} Z", fill=TR_SH, opacity=0.22),
        ]
    if ang == "3q":
        body = (
            f"{move(cx - 21, ny)} {cubic(cx - 39, ny + 12, cx - 44, wy + 3, cx - 40, cy - 9)} "
            f"{cubic(cx - 35, cy + 9, cx + 32, cy + 9, cx + 39, cy - 9)} "
            f"{cubic(cx + 44, wy + 3, cx + 38, ny + 13, cx + 21, ny)} Z"
        )
        bib = (
            f"{move(cx - 5, ny + 4)} {cubic(cx + 22, ny + 12, cx + 35, wy + 6, cx + 26, cy - 9)} "
            f"{cubic(cx + 12, cy + 3, cx - 10, cy - 2, cx - 13, wy + 2)} {cubic(cx - 14, ny + 20, cx - 10, ny + 10, cx - 5, ny + 4)} Z"
        )
        return [
            Prim(d=body, grad=lin_grad(cx - 43, ny, cx + 43, cy, HC_HI, HC_MID, HC_LO)),
            Prim(d=bib, grad=lin_grad(cx - 11, ny + 4, cx + 29, cy - 5, HC_BB_HI, HC_BB_MID, HC_BB_LO)),
            Prim(d=f"{move(cx - 20, ny)} {quad(cx + 3, ny + 14, cx + 21, ny)} Z", fill=TR_SH, opacity=0.22),
        ]
    body = (
        f"{move(cx - 22, ny)} {cubic(cx - 39, ny + 12, cx - 45, wy + 6, cx - 41, cy - 9)} "
        f"{cubic(cx - 35, cy + 9, cx + 35, cy + 9, cx + 41, cy - 9)} "
        f"{cubic(cx + 45, wy + 6, cx + 39, ny + 12, cx + 22, ny)} Z"
    )
    prims = [Prim(d=body, grad=lin_grad(cx - 43, ny, cx + 43, cy, HC_HI, HC_MID, HC_LO))]
    if ang == "front":
        prims.append(Prim(
            d=f"{move(cx - 17, ny + 4)} {cubic(cx - 29, ny + 22, cx - 29, cy - 15, cx, cy - 1)} {cubic(cx + 29, cy - 15, cx + 29, ny + 22, cx + 17, ny + 4)} Z",
            grad=lin_grad(cx - 24, ny + 4, cx + 24, cy - 1, HC_BB_HI, HC_BB_MID, HC_BB_LO),
        ))
    else:
        prims.append(Prim(d=ellipse_d(cx - 11, wy - 6, 15, 23), fill=HC_HI, opacity=0.22))
    prims.append(Prim(d=f"{move(cx - 22, ny)} {quad(cx, ny + 13, cx + 22, ny)} Z", fill=TR_SH, opacity=0.20))
    return prims


def hcow_bare_legs_and_feet(s: SpeciesSpec, ang: str) -> list[Prim]:
    cx = 128.0
    if ang == "3q":
        pairs = ((116.0, 318.0, True), (138.0, 318.0, False))
        hw_top, hw_bot = 10.0, 5.8
    elif ang == "prof":
        pairs = ((124.0, 318.0, True), (130.0, 318.0, False))
        hw_top, hw_bot = 9.8, 5.8
    else:
        pairs = ((cx - 17.0, 318.0, False), (cx + 17.0, 318.0, False))
        hw_top, hw_bot = 11.8, 9.0
    out: list[Prim] = []
    for lx, sy, is_far in pairs:
        f_hi = HC_FAR if is_far else HC_HI
        f_mid = HC_FAR if is_far else HC_MID
        ft = HC_PW_FAR if is_far else HC_PW_MID
        leg_d = (
            f"{move(lx - hw_top, 240)} {cubic(lx - hw_top - 0.5, 268, lx - hw_bot - 1.0, 290, lx - hw_bot, sy - 8)} "
            f"{line(lx + hw_bot, sy - 8)} {cubic(lx + hw_bot + 1.0, 290, lx + hw_top + 0.5, 268, lx + hw_top, 240)} Z"
        )
        out.append(Prim(d=leg_d, grad=lin_grad(lx - hw_top, 240, lx + hw_top, sy - 8, f_hi, f_mid, HC_LO), bone_id="hips"))
        if ang in ("3q", "prof"):
            ft_d = f"{move(lx - 6.4, sy)} {line(lx - 5.8, sy - 10.6)} {cubic(lx + 0.8, sy - 12.6, lx + 15.6, sy - 9.6, lx + 16.6, sy)} Z"
            out.append(Prim(d=ft_d, fill=ft, bone_id="hips"))
            out.append(Prim(d=rounded_rect_d(lx - 6.4, sy - 2.2, 23.0, 2.2, 1.0), fill="#2B140B", opacity=0.45, bone_id="hips"))
        else:
            out.append(Prim(d=rounded_rect_d(lx - 11.4, sy - 11.0, 22.8, 11.0, 5.2), fill=ft, bone_id="hips"))
    return out


def hcow_bare_arms(s: SpeciesSpec, ang: str) -> list[Prim]:
    ny, sy = s.neck_y, s.shoulder_y + 4.0
    if ang == "3q":
        far = [
            Prim(d=f"{move(150, ny + 8)} {cubic(165, ny + 14, 174, sy + 26, 173, sy + 43)} {line(159, sy + 45)} {cubic(158, sy + 29, 154, sy + 18, 150, ny + 8)} Z", fill=HC_FAR, bone_id="arm_r"),
            *hcow_hoof_prims(166.5, sy + 46.5, bone_id="arm_r", facing="3q", far=True, scale=0.86),
        ]
        near = [
            Prim(d=f"{move(105, ny + 7)} {cubic(87, ny + 12, 76, sy + 26, 79, sy + 43)} {cubic(81, sy + 52, 88, sy + 57, 97, sy + 59)} {line(113, sy + 55)} {cubic(105, sy + 43, 103, sy + 30, 105, ny + 7)} Z", grad=lin_grad(78, ny + 7, 113, sy + 59, HC_HI, HC_MID, HC_LO), bone_id="arm_l"),
            *hcow_hoof_prims(105.0, sy + 60.0, bone_id="arm_l", facing="3q", scale=0.94),
        ]
        return far + near
    if ang == "prof":
        return [
            Prim(d=f"{move(117, ny + 8)} {cubic(101, ny + 13, 95, sy + 26, 101, sy + 42)} {cubic(107, sy + 52, 126, sy + 56, 147, sy + 52)} {line(146, sy + 37)} {cubic(132, sy + 37, 127, sy + 31, 128, ny + 16)} Z", grad=lin_grad(97, ny + 8, 147, sy + 54, HC_HI, HC_MID, HC_LO), bone_id="arm_l"),
            *hcow_hoof_prims(153.0, sy + 44.0, bone_id="arm_l", facing="3q", scale=0.92),
        ]
    out: list[Prim] = []
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        sx = 128.0 + side * 28.5
        wx = 128.0 + side * 49.0
        wy = sy + 46.0
        d = f"{move(sx, ny + 7)} {cubic(sx + side * 16, ny + 11, wx + side * 6, sy + 21, wx + side * 6, wy)} {line(wx - side * 8, wy)} {cubic(wx - side * 6, sy + 27, sx - side * 2, sy + 18, sx, ny + 7)} Z"
        out.append(Prim(d=d, grad=lin_grad(sx - 8, ny + 7, wx + 8, wy, HC_HI if side < 0 else HC_MID, HC_MID, HC_LO), bone_id=bid))
        out.extend(hcow_hoof_prims(wx - side * 1.0, wy + 4.5, bone_id=bid, facing="back" if ang == "back" else "3q", scale=0.90))
    return out


def _trench_sleeve_3q_near(ny: float, sy: float) -> list[Prim]:
    cast_sh = f"{move(88.0, ny + 14.0)} {cubic(82.0, sy + 20.0, 86.0, sy + 44.0, 99.0, sy + 64.0)} {line(123.0, sy + 61.0)} {cubic(116.0, sy + 44.0, 116.0, sy + 22.0, 114.0, ny + 16.0)} Z"
    sleeve_d = (
        f"{move(106.0, ny + 3.0)} {cubic(87.0, ny + 7.0, 76.5, sy + 20.0, 79.0, sy + 38.0)} "
        f"{cubic(81.0, sy + 50.0, 88.0, sy + 57.0, 98.0, sy + 61.5)} {line(118.5, sy + 57.5)} "
        f"{cubic(113.0, sy + 45.0, 111.0, sy + 32.0, 110.5, sy + 20.0)} {cubic(110.0, ny + 14.0, 110.5, ny + 6.0, 106.0, ny + 3.0)} Z"
    )
    hi_plane = f"{move(101.0, ny + 7.0)} {cubic(88.0, ny + 10.0, 80.5, sy + 22.0, 82.5, sy + 38.0)} {quad(86.0, sy + 50.0, 92.0, sy + 53.0)} {cubic(88.5, sy + 38.0, 91.0, sy + 22.0, 101.0, ny + 7.0)} Z"
    fold = f"{move(99.0, sy + 27.5)} {quad(109.5, sy + 31.0, 111.0, sy + 34.5)} {quad(103.5, sy + 33.5, 99.0, sy + 27.5)} Z"
    return [
        Prim(d=cast_sh, fill=TR_SH, opacity=0.22, bone_id="arm_l"),
        Prim(d=sleeve_d, grad=lin_grad(78.0, ny + 4.0, 119.0, sy + 60.0, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=hi_plane, fill=CREAM_HI, opacity=0.24, bone_id="arm_l"),
        Prim(d=fold, fill=TR_DK, opacity=0.38, bone_id="arm_l"),
        Prim(d=rounded_rect_d(96.5, sy + 50.8, 22.4, 9.2, 3.6), grad=lin_grad(96.5, sy + 50.8, 118.9, sy + 60.0, TR_MID, TR_LO, TR_DK), bone_id="arm_l"),
        Prim(d=rounded_rect_d(95.5, sy + 48.0, 17.0, 4.4, 2.0), fill=TR_BELT, bone_id="arm_l"),
        Prim(d=ellipse_d(109.5, sy + 50.2, 2.1, 2.1), fill=HORN_DK, bone_id="arm_l"),
        Prim(d=ellipse_d(108.9, sy + 49.6, 0.75, 0.7), fill=HORN_HI, bone_id="arm_l"),
        Prim(d=ellipse_d(109.5, sy + 65.5, 9.8, 7.6), fill=TR_SH, opacity=0.20, bone_id="arm_l"),
        *hcow_hoof_prims(108.0, sy + 62.5, bone_id="arm_l", facing="3q", scale=0.96),
    ]


def _trench_sleeve_3q_far(ny: float, sy: float) -> list[Prim]:
    far_sl = f"{move(150.0, ny + 6.0)} {cubic(165.0, ny + 13.0, 176.0, sy + 21.0, 177.0, sy + 35.0)} {quad(177.5, sy + 44.0, 172.5, sy + 49.0)} {line(158.5, sy + 47.0)} {cubic(157.5, sy + 32.0, 153.5, sy + 18.0, 150.0, ny + 6.0)} Z"
    return [
        Prim(d=far_sl, grad=lin_grad(152.0, ny + 6.0, 177.0, sy + 49.0, TR_MID, TR_LO, "#684B2C"), bone_id="arm_r"),
        Prim(d=rounded_rect_d(158.2, sy + 42.0, 16.8, 7.2, 3.0), fill="#5E4326", bone_id="arm_r"),
        Prim(d=rounded_rect_d(159.5, sy + 39.2, 12.6, 3.6, 1.6), fill=TR_BELT, bone_id="arm_r"),
        *hcow_hoof_prims(167.5, sy + 50.5, bone_id="arm_r", facing="3q", far=True, scale=0.86),
    ]


def _trench_sleeve_prof_near(ny: float, sy: float) -> list[Prim]:
    cast_sh = f"{move(112.0, ny + 12.0)} {cubic(102.0, sy + 19.0, 107.0, sy + 42.0, 128.0, sy + 57.0)} {line(160.0, sy + 54.0)} {cubic(146.0, sy + 39.0, 137.0, sy + 22.0, 133.0, ny + 14.0)} Z"
    sleeve_d = (
        f"{move(117.0, ny + 4.5)} {cubic(101.0, ny + 8.5, 95.5, sy + 22.0, 101.5, sy + 38.0)} "
        f"{cubic(106.0, sy + 50.0, 125.0, sy + 56.0, 148.0, sy + 53.5)} {line(147.5, sy + 37.0)} "
        f"{cubic(133.0, sy + 36.0, 128.0, sy + 30.0, 129.0, sy + 18.0)} {cubic(130.0, ny + 11.0, 126.5, ny + 5.5, 117.0, ny + 4.5)} Z"
    )
    hi_plane = f"{move(115.0, ny + 7.5)} {cubic(104.0, ny + 11.0, 100.0, sy + 24.0, 105.0, sy + 37.0)} {quad(109.0, sy + 43.5, 115.5, sy + 42.0)} {cubic(110.5, sy + 30.0, 111.5, sy + 16.0, 115.0, ny + 7.5)} Z"
    fold = f"{move(117.0, sy + 30.0)} {quad(126.5, sy + 34.5, 131.0, sy + 38.5)} {quad(121.0, sy + 38.0, 117.0, sy + 30.0)} Z"
    return [
        Prim(d=cast_sh, fill=TR_SH, opacity=0.22, bone_id="arm_l"),
        Prim(d=sleeve_d, grad=lin_grad(98.0, ny + 4.5, 149.0, sy + 55.0, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=hi_plane, fill=CREAM_HI, opacity=0.24, bone_id="arm_l"),
        Prim(d=fold, fill=TR_DK, opacity=0.40, bone_id="arm_l"),
        Prim(d=rounded_rect_d(142.0, sy + 35.8, 9.4, 20.4, 3.6), grad=lin_grad(142.0, sy + 35.8, 151.5, sy + 56.0, TR_MID, TR_LO, TR_DK), bone_id="arm_l"),
        Prim(d=rounded_rect_d(137.4, sy + 37.2, 4.6, 16.2, 1.8), fill=TR_BELT, bone_id="arm_l"),
        Prim(d=ellipse_d(139.8, sy + 47.8, 2.0, 2.0), fill=HORN_DK, bone_id="arm_l"),
        Prim(d=ellipse_d(139.2, sy + 47.2, 0.7, 0.65), fill=HORN_HI, bone_id="arm_l"),
        *hcow_hoof_prims(155.5, sy + 44.0, bone_id="arm_l", facing="3q", scale=0.94),
    ]


def _trench_sleeves_back(s: SpeciesSpec, ny: float, sy: float) -> list[Prim]:
    out: list[Prim] = []
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        sx = 128.0 + side * 28.5
        wx = 128.0 + side * 49.0
        wy = sy + 48.0
        sl_d = (
            f"{move(sx - side * 4.2, ny + 3.8)} {cubic(sx + side * 15.0, ny + 7.0, wx + side * 11.0, sy + 20.0, wx + side * 9.8, wy)} "
            f"{line(wx - side * 9.8, wy)} {cubic(wx - side * 7.8, sy + 26.0, sx - side * 2.2, sy + 16.0, sx - side * 4.2, ny + 3.8)} Z"
        )
        g_hi, g_mid, g_lo = (TR_HI, TR_MID, TR_LO) if side < 0 else (TR_MID, TR_LO, TR_DK)
        out.extend([
            Prim(d=sl_d, grad=lin_grad(sx - 10, ny + 3, wx + 10, wy, g_hi, g_mid, g_lo), bone_id=bid),
            Prim(d=rounded_rect_d(wx - 10.0, wy - 7.8, 20.0, 8.2, 3.2), fill=TR_DK, bone_id=bid),
            Prim(d=rounded_rect_d(wx - 8.6, wy - 10.8, 12.8, 4.0, 1.8), fill=TR_BELT, bone_id=bid),
            Prim(d=ellipse_d(wx + side * 2.2, wy - 8.8, 1.8, 1.8), fill=HORN_DK, bone_id=bid),
            *hcow_hoof_prims(wx, wy + 5.0, bone_id=bid, facing="back", scale=0.90),
        ])
    return out


def hcow_trench_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    cx, ny, sy, wy, hem_y = 128.0, s.neck_y + (1.0 if ang != "back" else 0.0), s.shoulder_y + 4.0, s.waist_y - 3.0, 274.0
    if ang == "3q":
        coat_d = (
            f"{move(cx - 22.0, ny + 1.2)} {cubic(cx - 35.5, ny + 5.5, cx - 38.5, wy - 10.0, cx - 37.5, wy + 3.5)} "
            f"{cubic(cx - 42.5, wy + 22.0, cx - 48.5, hem_y - 14.0, cx - 46.5, hem_y)} "
            f"{quad(cx + 6.0, hem_y + 9.0, cx + 45.0, hem_y - 1.5)} "
            f"{cubic(cx + 48.5, hem_y - 22.0, cx + 42.5, wy + 18.0, cx + 37.5, wy + 2.0)} "
            f"{cubic(cx + 39.5, wy - 14.0, cx + 33.5, ny + 6.0, cx + 21.0, ny + 1.2)} Z"
        )
        right_sh = f"{move(cx + 22.0, ny + 16.0)} {cubic(cx + 35.5, wy - 8.0, cx + 42.5, hem_y - 24.0, cx + 43.5, hem_y - 2.0)} {line(cx + 28.0, hem_y + 3.0)} {cubic(cx + 28.0, hem_y - 26.0, cx + 24.0, wy + 4.0, cx + 22.0, ny + 16.0)} Z"
        return SpeciesFit(paths=[
            *_trench_sleeve_3q_far(ny, sy),
            Prim(d=coat_d, grad=lin_grad(cx - 48, ny, cx + 48, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
            Prim(d=right_sh, fill=TR_SH, opacity=0.16, bone_id="torso"),
            Prim(d=f"{move(cx - 20, ny)} {quad(cx + 4, ny + 15, cx + 21, ny)} Z", fill=TR_SH, opacity=0.22, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 4.0, ny + 10.0, 12.0, hem_y - ny - 7.0, 2.0), fill=PLACKET, bone_id="torso"),
            Prim(d=f"{move(cx - 11.5, ny + 2)} {line(cx - 2, ny + 28)} {line(cx + 5.5, ny + 34)} {line(cx + 5.5, ny + 11)} Z", fill="#F0DBB8", bone_id="torso"),
            Prim(d=f"{move(cx + 21, ny + 2)} {line(cx + 22, ny + 28)} {line(cx + 15.5, ny + 34)} {line(cx + 15.5, ny + 11)} Z", fill="#D6B98C", bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 37.0, wy + 5.8, 74.5, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 38.0, wy, 76.5, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 3.0, wy - 1.4, 11.4, 11.4, 3.2), fill="#D8BA8E", bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 5.8, wy + 1.4, 5.8, 5.8, 1.4), fill=TR_BELT, bone_id="torso"),
            Prim(d=" ".join(ellipse_d(bx, by, 2.6, 2.6) for bx in (cx - 1.5, cx + 21.5) for by in (wy + 17.5, wy + 33.5)), fill=HORN_DK, bone_id="torso"),
            Prim(d=" ".join(ellipse_d(bx - 0.7, by - 0.7, 0.9, 0.85) for bx in (cx - 1.5, cx + 21.5) for by in (wy + 17.5, wy + 33.5)), fill=HORN_HI, bone_id="torso"),
            Prim(d=f"{move(cx - 45.5, hem_y - 3)} {quad(cx + 4, hem_y + 4, cx + 43.5, hem_y - 3)} {line(cx + 43.5, hem_y + 1)} {quad(cx + 4, hem_y + 9, cx - 45.5, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
            *_trench_sleeve_3q_near(ny, sy),
        ])
    if ang == "prof":
        coat_d = (
            f"{move(111.0, ny + 1.2)} {cubic(93.5, ny + 6.5, 90.5, wy - 8.0, 94.5, wy + 4.0)} "
            f"{cubic(86.5, wy + 24.0, 82.5, hem_y - 14.0, 86.5, hem_y)} "
            f"{quad(128.0, hem_y + 8.0, 167.5, hem_y - 1.0)} "
            f"{cubic(171.0, hem_y - 20.0, 167.0, wy + 18.0, 160.0, wy + 2.0)} "
            f"{cubic(163.0, wy - 16.0, 157.0, ny + 14.0, 143.0, ny + 1.2)} Z"
        )
        return SpeciesFit(paths=[
            Prim(d=coat_d, grad=lin_grad(84.5, ny, 170.0, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
            Prim(d=f"{move(111, ny)} {quad(128, ny + 14, 144, ny)} Z", fill=TR_SH, opacity=0.22, bone_id="torso"),
            Prim(d=f"{move(145, ny + 1)} {line(155, ny + 1)} {line(160, ny + 26)} {line(149, ny + 27)} Z", fill=PLACKET, bone_id="torso"),
            Prim(d=f"{move(134, ny + 2)} {line(148, ny + 2)} {line(158, ny + 28)} {line(142, ny + 34)} Z", fill="#F0DBB8", bone_id="torso"),
            Prim(d=rounded_rect_d(93.0, wy + 5.6, 66.0, 3.6, 1.5), fill=TR_SH, opacity=0.20, bone_id="torso"),
            Prim(d=rounded_rect_d(92.5, wy, 66.5, 8.4, 3.6), fill=TR_BELT, bone_id="torso"),
            Prim(d=rounded_rect_d(148.0, wy - 1.2, 10.0, 10.8, 3.0), fill="#D8BA8E", bone_id="torso"),
            Prim(d=rounded_rect_d(132.0, wy + 19.0, 22.0, 5.4, 2.2), fill=TR_DK, opacity=0.68, bone_id="torso"),
            Prim(d=f"{move(86.5, hem_y - 3)} {quad(128, hem_y + 4, 166.0, hem_y - 3)} {line(166.0, hem_y + 1)} {quad(128, hem_y + 8, 86.5, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
            *_trench_sleeve_prof_near(ny, sy),
        ])
    coat_d = (
        f"{move(cx - 22.0, ny)} {cubic(cx - 35.5, ny + 5.5, cx - 38.5, wy - 10.0, cx - 37.5, wy + 4.0)} "
        f"{cubic(cx - 43.5, wy + 22.0, cx - 48.5, hem_y - 16.0, cx - 46.0, hem_y)} "
        f"{quad(cx, hem_y + 8.0, cx + 46.0, hem_y)} "
        f"{cubic(cx + 48.5, hem_y - 16.0, cx + 43.5, wy + 22.0, cx + 37.5, wy + 4.0)} "
        f"{cubic(cx + 38.5, wy - 10.0, cx + 35.5, ny + 5.5, cx + 22.0, ny)} Z"
    )
    return SpeciesFit(paths=[
        Prim(d=coat_d, grad=lin_grad(cx - 47, ny, cx + 47, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
        *_trench_sleeves_back(s, ny, sy),
        Prim(d=f"{move(cx - 35.5, ny + 22)} {quad(cx, ny + 38, cx + 35.5, ny + 22)} {line(cx + 33.5, ny + 27)} {quad(cx, ny + 42, cx - 33.5, ny + 27)} Z", fill=TR_SH, opacity=0.18, bone_id="torso"),
        Prim(d=f"{move(cx - 35.5, ny + 2)} {quad(cx, ny + 18, cx + 35.5, ny + 2)} {line(cx + 35.5, ny + 23)} {quad(cx, ny + 37, cx - 35.5, ny + 23)} Z", grad=lin_grad(cx - 35, ny + 2, cx + 35, ny + 36, "#F0DAB5", TR_MID), bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 1.4, hem_y - 34, 2.8, 35, 1.2), fill=TR_DK, opacity=0.55, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 37.0, wy + 5.8, 74.0, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 38.5, wy, 77.0, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
        Prim(d=f"{move(cx - 4.6, wy + 5.0)} {line(cx - 14.0, wy + 24.5)} {line(cx - 6.0, wy + 26.5)} {line(cx + 0.5, wy + 6.0)} Z", fill=TR_LO, bone_id="torso"),
        Prim(d=f"{move(cx + 4.6, wy + 5.0)} {line(cx + 14.5, wy + 24.5)} {line(cx + 6.4, wy + 26.5)} {line(cx - 0.5, wy + 6.0)} Z", fill=TR_DK, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 5.4, wy - 0.8, 10.8, 9.8, 3.4), fill="#C9A87C", bone_id="torso"),
        Prim(d=f"{move(cx - 32, ny + 8)} {quad(cx - 12, ny + 14, cx - 2, ny + 16)} {quad(cx - 14, ny + 18, cx - 32, ny + 13)} Z", fill=CREAM_HI, opacity=0.22, bone_id="torso"),
    ])


def hcow_front_trench_fit(s: SpeciesSpec) -> SpeciesFit:
    cx, ny, sy, wy, hem_y = 128.0, s.neck_y, s.shoulder_y + 4.0, s.waist_y - 3.0, 274.0
    coat_d = (
        f"{move(cx - 22, ny)} {cubic(cx - 35.5, ny + 5.5, cx - 38.5, wy - 10, cx - 37.5, wy + 4)} "
        f"{cubic(cx - 43.5, wy + 24, cx - 48.5, hem_y - 14, cx - 45.5, hem_y)} "
        f"{quad(cx, hem_y + 8, cx + 45.5, hem_y)} "
        f"{cubic(cx + 48.5, hem_y - 14, cx + 43.5, wy + 24, cx + 37.5, wy + 4)} "
        f"{cubic(cx + 38.5, wy - 10, cx + 35.5, ny + 5.5, cx + 22, ny)} Z"
    )
    sl_l = f"{move(cx - 27.5, ny + 3.5)} {cubic(cx - 44.5, ny + 9, cx - 54.5, sy + 24, cx - 53.5, sy + 46)} {line(cx - 38.5, sy + 47)} {cubic(cx - 37.5, sy + 29, cx - 33.5, sy + 18, cx - 27.5, ny + 3.5)} Z"
    sl_r = f"{move(cx + 27.5, ny + 3.5)} {cubic(cx + 45.5, ny + 9, cx + 58.5, sy + 20, cx + 59.5, sy + 40)} {line(cx + 44.5, sy + 44)} {cubic(cx + 42.5, sy + 27, cx + 35.5, sy + 18, cx + 27.5, ny + 3.5)} Z"
    return SpeciesFit(paths=[
        Prim(d=sl_l, grad=lin_grad(cx - 54, ny + 3.5, cx - 27, sy + 47, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=rounded_rect_d(cx - 55.0, sy + 41.0, 17.8, 7.6, 3.0), fill=TR_DK, bone_id="arm_l"),
        Prim(d=rounded_rect_d(cx - 53.5, sy + 38.2, 12.4, 3.8, 1.6), fill=TR_BELT, bone_id="arm_l"),
        *hcow_hoof_prims(cx - 46.0, sy + 52.0, bone_id="arm_l", facing="back", scale=0.90),
        Prim(d=sl_r, grad=lin_grad(cx + 27, ny + 3.5, cx + 60, sy + 44, TR_MID, TR_LO, TR_DK), bone_id="arm_r"),
        Prim(d=rounded_rect_d(cx + 43.0, sy + 36.0, 17.8, 7.6, 3.0), fill=TR_DK, bone_id="arm_r"),
        Prim(d=rounded_rect_d(cx + 44.5, sy + 33.2, 12.4, 3.8, 1.6), fill=TR_BELT, bone_id="arm_r"),
        *hcow_hoof_prims(cx + 52.5, sy + 47.0, bone_id="arm_r", facing="3q", scale=0.90),
        Prim(d=coat_d, grad=lin_grad(cx - 47, ny, cx + 47, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
        Prim(d=f"{move(cx - 21, ny)} {quad(cx, ny + 14, cx + 21, ny)} Z", fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 6.0, ny + 12, 12.0, hem_y - ny - 9, 2.0), fill=PLACKET, bone_id="torso"),
        Prim(d=f"{move(cx - 20, ny + 1)} {line(cx - 11.5, ny + 30)} {line(cx - 4.4, ny + 35)} {line(cx - 4.4, ny + 11)} Z", fill="#F0DBB8", bone_id="torso"),
        Prim(d=f"{move(cx + 20, ny + 1)} {line(cx + 11.5, ny + 30)} {line(cx + 4.4, ny + 35)} {line(cx + 4.4, ny + 11)} Z", fill="#D6B98C", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 37.5, wy + 5.8, 75.0, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 38.5, wy, 77.0, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 6.0, wy - 1.4, 12.0, 11.4, 3.2), fill="#D8BA8E", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 3.0, wy + 1.4, 6.0, 5.8, 1.4), fill=TR_BELT, bone_id="torso"),
        Prim(d=" ".join(ellipse_d(bx, by, 2.6, 2.6) for bx in (cx - 14.0, cx + 14.0) for by in (wy + 17.5, wy + 33.5)), fill=HORN_DK, bone_id="torso"),
        Prim(d=" ".join(ellipse_d(bx - 0.7, by - 0.7, 0.9, 0.85) for bx in (cx - 14.0, cx + 14.0) for by in (wy + 17.5, wy + 33.5)), fill=HORN_HI, bone_id="torso"),
        Prim(d=f"{move(cx - 44.5, hem_y - 3)} {quad(cx, hem_y + 4, cx + 44.5, hem_y - 3)} {line(cx + 44.5, hem_y + 1)} {quad(cx, hem_y + 9, cx - 44.5, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
    ])


def hcow_coffee_cup_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    if ang == "back":
        return SpeciesFit(hidden=True)
    sy = s.shoulder_y + 4.0
    cx, cy = (161.5, sy + 40.5) if ang == "prof" else (170.0, sy + 45.2)
    return SpeciesFit(paths=[
        Prim(d=f"{move(cx - 7.5, cy - 7.5)} {cubic(cx - 14.5, cy - 6.5, cx - 14.5, cy + 5.5, cx - 6.8, cy + 6.2)} {line(cx - 6.8, cy + 3.2)} {cubic(cx - 10.6, cy + 2.4, cx - 10.6, cy - 3.6, cx - 6.8, cy - 4.4)} Z", fill="#C9B79F", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 8.2, cy - 9.8, 16.4, 18.6, 4.2), grad=lin_grad(cx - 8, cy - 10, cx + 8, cy + 9, CREAM_HI, "#F5EADC", "#C9B79F"), bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 8.6, cy - 3.8, 17.2, 8.0, 1.6), fill=PLACKET, bone_id="torso"),
        Prim(d=ellipse_d(cx, cy - 9.8, 8.2, 2.7), fill="#6B3F28", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 6.2, cy - 7.8, 2.8, 12.6, 1.2), fill=CREAM_HI, opacity=0.45, bone_id="torso"),
        Prim(d=ellipse_d(cx - 5.2, cy - 0.8, 4.8, 3.6), fill=HC_PW_MID, bone_id="torso"),
        Prim(d=ellipse_d(cx + 0.8, cy + 1.8, 3.4, 2.3), fill=HC_PW_HI, bone_id="torso"),
        Prim(d=ellipse_d(cx - 0.2, cy + 4.4, 2.8, 2.0), fill=HC_PW_MID, bone_id="torso"),
        Prim(d=f"{move(cx - 2.0, cy - 14.5)} {quad(cx - 5.5, cy - 22.0, cx - 0.5, cy - 28.5)} {quad(cx - 2.0, cy - 21.5, cx + 1.0, cy - 14.5)} Z", fill=CREAM_HI, opacity=0.68, bone_id="torso"),
        Prim(d=f"{move(cx + 2.6, cy - 13.5)} {quad(cx + 6.2, cy - 19.0, cx + 3.0, cy - 24.5)} {quad(cx + 3.4, cy - 18.8, cx + 0.8, cy - 13.5)} Z", fill=CREAM_HI, opacity=0.46, bone_id="torso"),
    ])


def hcow_beret_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    """True 3D Parisian wool beret with #24 Highland Cow's lyre horns (effZ=66 front/3q/prof, 150 back)."""
    cx = 128.0
    if ang == "front":
        dy = 3.5
        band_d = f"{move(cx - 34.5, 76.0 + dy)} {quad(cx, 68.5 + dy, cx + 34.5, 72.0 + dy)} {line(cx + 33.5, 77.2 + dy)} {quad(cx, 74.0 + dy, cx - 33.5, 80.8 + dy)} Z"
        sh_d = f"{move(cx - 33.5, 80.8 + dy)} {quad(cx, 74.0 + dy, cx + 33.5, 77.2 + dy)} {quad(cx, 78.0 + dy, cx - 33.5, 84.4 + dy)} Z"
        dome_d = (
            f"{move(cx - 36.0, 76.0 + dy)} {cubic(cx - 46.0, 62.5 + dy, cx - 29.0, 48.5 + dy, cx + 2.0, 49.0 + dy)} "
            f"{cubic(cx + 32.0, 49.5 + dy, cx + 47.0, 60.0 + dy, cx + 36.0, 72.0 + dy)} {quad(cx, 68.5 + dy, cx - 36.0, 76.0 + dy)} Z"
        )
        hi_d = f"{move(cx - 30.5, 66.5 + dy)} {cubic(cx - 24.0, 55.0 + dy, cx - 2.0, 52.0 + dy, cx + 18.0, 56.0 + dy)} {cubic(cx, 57.0 + dy, cx - 16.0, 60.0 + dy, cx - 25.0, 67.5 + dy)} Z"
        stem_d = f"{move(cx + 1.5, 49.5 + dy)} {quad(cx + 4.8, 42.5 + dy, cx + 10.4, 43.3 + dy)} {quad(cx + 11.0, 45.5 + dy, cx + 8.6, 46.1 + dy)} {quad(cx + 5.6, 45.7 + dy, cx + 4.5, 50.1 + dy)} Z"
        return SpeciesFit(z_offset=-84, paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.22),
            Prim(d=dome_d, grad=lin_grad(cx - 44, 48 + dy, cx + 44, 78 + dy, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.30),
            Prim(d=band_d, grad=lin_grad(cx - 35, 68 + dy, cx + 35, 81 + dy, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])
    if ang in ("3q", "prof"):
        dx = -2.0 if ang == "3q" else -4.0
        dy = 3.5
        band_d = f"{move(90.0 + dx, 77.5 + dy)} {quad(125.0 + dx, 69.5 + dy, 160.5 + dx, 75.5 + dy)} {line(159.0 + dx, 80.7 + dy)} {quad(125.0 + dx, 75.0 + dy, 91.0 + dx, 82.8 + dy)} Z"
        sh_d = f"{move(91.0 + dx, 82.8 + dy)} {quad(125.0 + dx, 75.0 + dy, 159.0 + dx, 80.7 + dy)} {quad(125.0 + dx, 79.4 + dy, 91.0 + dx, 86.2 + dy)} Z"
        dome_d = (
            f"{move(89.0 + dx, 77.5 + dy)} {cubic(75.0 + dx, 66.0 + dy, 87.5 + dx, 49.0 + dy, 120.5 + dx, 49.5 + dy)} "
            f"{cubic(150.5 + dx, 50.0 + dy, 171.0 + dx, 61.0 + dy, 162.0 + dx, 75.5 + dy)} {quad(125.0 + dx, 69.5 + dy, 89.0 + dx, 77.5 + dy)} Z"
        )
        hi_d = f"{move(91.0 + dx, 66.5 + dy)} {cubic(99.0 + dx, 55.0 + dy, 124.0 + dx, 53.2 + dy, 143.0 + dx, 58.0 + dy)} {cubic(122.5 + dx, 58.0 + dy, 105.5 + dx, 61.0 + dy, 95.5 + dx, 68.5 + dy)} Z"
        stem_d = f"{move(116.5 + dx, 50.0 + dy)} {quad(113.0 + dx, 43.0 + dy, 107.5 + dx, 44.0 + dy)} {quad(107.5 + dx, 46.2 + dy, 110.1 + dx, 46.6 + dy)} {quad(113.5 + dx, 46.2 + dy, 114.9 + dx, 50.8 + dy)} Z"
        return SpeciesFit(z_offset=-84, paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.24),
            Prim(d=dome_d, grad=lin_grad(76 + dx, 49 + dy, 167 + dx, 80 + dy, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.30),
            Prim(d=band_d, grad=lin_grad(90 + dx, 69 + dy, 160 + dx, 83 + dy, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])
    dy = 3.5
    sh_d = f"{move(cx - 35.0, 81.0 + dy)} {quad(cx, 74.7 + dy, cx + 35.0, 79.0 + dy)} {quad(cx, 80.1 + dy, cx - 35.0, 85.1 + dy)} Z"
    band_d = f"{move(cx - 35.5, 76.0 + dy)} {quad(cx, 69.7 + dy, cx + 35.5, 73.9 + dy)} {line(cx + 34.8, 79.5 + dy)} {quad(cx, 75.5 + dy, cx - 34.8, 81.5 + dy)} Z"
    dome_d = (
        f"{move(cx - 36.5, 76.0 + dy)} {cubic(cx - 46.5, 62.0 + dy, cx - 29.5, 48.0 + dy, cx + 2.0, 48.5 + dy)} "
        f"{cubic(cx + 31.5, 49.0 + dy, cx + 47.0, 60.0 + dy, cx + 36.5, 73.9 + dy)} {quad(cx, 69.7 + dy, cx - 36.5, 76.0 + dy)} Z"
    )
    hi_d = f"{move(cx - 30.0, 66.0 + dy)} {cubic(cx - 23.0, 54.0 + dy, cx - 2.0, 51.5 + dy, cx + 17.5, 55.0 + dy)} {cubic(cx, 56.0 + dy, cx - 15.5, 59.0 + dy, cx - 24.5, 67.0 + dy)} Z"
    stem_d = f"{move(cx - 1.5, 49.0 + dy)} {quad(cx - 4.8, 42.5 + dy, cx - 10.2, 43.3 + dy)} {quad(cx - 10.8, 45.5 + dy, cx - 8.6, 46.1 + dy)} {quad(cx - 5.6, 45.7 + dy, cx - 4.5, 49.9 + dy)} Z"
    return SpeciesFit(z_offset=0, paths=[
        Prim(d=sh_d, fill="#2E1C28", opacity=0.24),
        Prim(d=dome_d, grad=lin_grad(cx - 45, 48 + dy, cx + 45, 79 + dy, "accent_primary:+0.22", "accent_primary:-0.04", "accent_primary:-0.28")),
        Prim(d=hi_d, fill=CREAM_HI, opacity=0.22),
        Prim(d=band_d, grad=lin_grad(cx - 35, 69 + dy, cx + 35, 82 + dy, "accent_primary:-0.18", "accent_primary:-0.36")),
        Prim(d=stem_d, fill="accent_primary:-0.36"),
    ])
