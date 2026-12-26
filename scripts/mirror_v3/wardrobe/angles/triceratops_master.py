"""Gold-standard Mobbin-grounded multi-angle fits & bare anatomy for #08 Triceratops.

- Sturdy terracotta-cinnamon ceratopsian silhouette with warm cream belly plate & clawed dino paws
- Outward-flared arms with waist air gap (FRONT/BACK) & bent near arm + cast shadow + far arm (3/4 R/PROFILE)
- Tailored sturdy A-line trench coat (sage-teal placket) + cuff straps + dino paws + held mug
- True 3D-coherent Parisian wool beret:
    FRONT: frill(58) < head(60) < beret(62) < brow horns(64)
    3/4 R & PROFILE: frill+far horn(58) < head(60) < beret(62) < near brow horn(64)
    BACK: beret(150) > rear ridge(64) > head(60) > frill(58)
- Exact GROUND_Y=318.0 dead-flat soles (bare dino feet + hiking boots), zero duplicate sneaker, zero strokes (0)
"""

from __future__ import annotations

from ...geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d
from ...schema import CREAM_HI, Prim, SpeciesFit, lin_grad
from ...species_registry import SpeciesSpec

TC_HI = "#DF8F64"
TC_MID = "#CC7B52"
TC_LO = "#9B5032"
TC_BELLY_HI = "#FBF1DF"
TC_BELLY_LO = "#DFC7A9"

TC_PAW_HI = "#B36440"
TC_PAW_MID = "#8E4B2F"
TC_PAW_LO = "#63311E"
TC_PAW_FAR = "#6E3A25"
CLAW_COL = "#F5ECDA"

TR_HI = "#EAD3AD"
TR_MID = "#CFAF83"
TR_LO = "#A38155"
TR_DK = "#7A5B37"
TR_BELT = "#B38E60"
TR_SH = "#332320"
HORN_DK = "#4A2E26"
HORN_HI = "#9C7458"


def trike_paw_prims(
    px: float, py: float, *, bone_id: str, facing: str = "3q", far: bool = False, scale: float = 1.0,
) -> list[Prim]:
    hi = TC_PAW_FAR if far else TC_PAW_HI
    mid = TC_PAW_FAR if far else TC_PAW_MID
    lo = "#492516" if far else TC_PAW_LO
    s = scale
    if facing == "back":
        d = (
            f"{move(px - 7.8 * s, py - 4.0 * s)} "
            f"{cubic(px - 10.4 * s, py + 2.0 * s, px - 9.0 * s, py + 9.0 * s, px - 1.5 * s, py + 10.6 * s)} "
            f"{cubic(px + 3.0 * s, py + 11.2 * s, px + 9.2 * s, py + 9.2 * s, px + 9.0 * s, py + 2.0 * s)} "
            f"{cubic(px + 9.0 * s, py - 1.8 * s, px + 6.4 * s, py - 4.2 * s, px + 5.6 * s, py - 4.2 * s)} Z"
        )
        return [
            Prim(d=d, grad=lin_grad(px - 9 * s, py - 4 * s, px + 9 * s, py + 11 * s, hi, mid, lo), bone_id=bone_id),
            Prim(d=ellipse_d(px - 2.0 * s, py + 1.4 * s, 3.0 * s, 3.6 * s), fill=CREAM_HI, opacity=0.09 if far else 0.14, bone_id=bone_id),
        ]
    d = (
        f"{move(px - 7.4 * s, py - 4.2 * s)} "
        f"{cubic(px - 10.0 * s, py + 2.2 * s, px - 6.6 * s, py + 9.6 * s, px + 1.8 * s, py + 10.6 * s)} "
        f"{cubic(px + 8.2 * s, py + 11.0 * s, px + 11.0 * s, py + 6.4 * s, px + 10.2 * s, py + 1.6 * s)} "
        f"{cubic(px + 13.0 * s, py + 0.2 * s, px + 12.0 * s, py - 4.2 * s, px + 7.6 * s, py - 3.8 * s)} "
        f"{line(px + 6.0 * s, py - 4.2 * s)} Z"
    )
    claws = " ".join(
        ellipse_d(px + dx * s, py + dy * s, 1.8 * s, 2.2 * s)
        for dx, dy in ((0.4, 9.6), (5.0, 9.2), (9.0, 6.2))
    )
    return [
        Prim(d=d, grad=lin_grad(px - 9 * s, py - 4 * s, px + 12 * s, py + 10 * s, hi, mid, lo), bone_id=bone_id),
        Prim(d=claws, fill="#DDD0B8" if far else CLAW_COL, bone_id=bone_id),
        Prim(d=ellipse_d(px - 1.5 * s, py + 1.4 * s, 3.4 * s, 3.8 * s), fill=CREAM_HI, opacity=0.10 if far else 0.16, bone_id=bone_id),
    ]


def triceratops_bare_torso(s: SpeciesSpec, ang: str) -> list[Prim]:
    cx, ny, wy, cy = 128.0, s.neck_y, s.waist_y - 2.0, s.crotch_y + 8.0
    if ang == "prof":
        body = (
            f"{move(111, ny)} {cubic(94, ny + 14, 90, wy, 96, cy - 10)} "
            f"{cubic(102, cy + 9, 138, cy + 10, 156, cy - 9)} "
            f"{cubic(166, wy + 8, 162, ny + 18, 144, ny)} Z"
        )
        belly = (
            f"{move(134, ny + 4)} {cubic(156, ny + 16, 164, wy + 2, 155, cy - 11)} "
            f"{cubic(146, cy - 3, 136, wy + 8, 134, ny + 4)} Z"
        )
        return [
            Prim(d=body, grad=lin_grad(92, ny, 164, cy, TC_HI, TC_MID, TC_LO)),
            Prim(d=belly, grad=lin_grad(134, ny + 4, 162, cy - 9, TC_BELLY_HI, TC_BELLY_LO)),
            Prim(d=f"{move(111, ny)} {quad(128, ny + 13, 144, ny)} Z", fill=TR_SH, opacity=0.22),
        ]
    if ang == "3q":
        body = (
            f"{move(cx - 23, ny)} {cubic(cx - 39, ny + 12, cx - 44, wy + 4, cx - 40, cy - 9)} "
            f"{cubic(cx - 34, cy + 9, cx + 32, cy + 10, cx + 39, cy - 9)} "
            f"{cubic(cx + 44, wy + 4, cx + 38, ny + 14, cx + 22, ny)} Z"
        )
        belly = (
            f"{move(cx - 4, ny + 4)} {cubic(cx + 22, ny + 12, cx + 34, wy + 6, cx + 26, cy - 8)} "
            f"{cubic(cx + 12, cy + 3, cx - 10, cy - 1, cx - 13, wy + 2)} "
            f"{cubic(cx - 14, ny + 22, cx - 10, ny + 10, cx - 4, ny + 4)} Z"
        )
        return [
            Prim(d=body, grad=lin_grad(cx - 42, ny, cx + 42, cy, TC_HI, TC_MID, TC_LO)),
            Prim(d=belly, grad=lin_grad(cx - 11, ny + 4, cx + 28, cy - 4, TC_BELLY_HI, TC_BELLY_LO)),
            Prim(d=f"{move(cx - 21, ny)} {quad(cx + 3, ny + 14, cx + 21, ny)} Z", fill=TR_SH, opacity=0.22),
        ]
    body = (
        f"{move(cx - 23, ny)} {cubic(cx - 40, ny + 12, cx - 46, wy + 6, cx - 41, cy - 9)} "
        f"{cubic(cx - 35, cy + 9, cx + 35, cy + 9, cx + 41, cy - 9)} "
        f"{cubic(cx + 46, wy + 6, cx + 40, ny + 12, cx + 23, ny)} Z"
    )
    prims = [Prim(d=body, grad=lin_grad(cx - 44, ny, cx + 44, cy, TC_HI, TC_MID, TC_LO))]
    if ang == "front":
        prims.append(Prim(
            d=f"{move(cx - 18, ny + 4)} {cubic(cx - 29, ny + 22, cx - 28, cy - 14, cx, cy - 1)} {cubic(cx + 28, cy - 14, cx + 29, ny + 22, cx + 18, ny + 4)} Z",
            grad=lin_grad(cx - 24, ny + 4, cx + 24, cy - 1, TC_BELLY_HI, TC_BELLY_LO),
        ))
    else:
        prims.append(Prim(d=ellipse_d(cx - 12, wy - 4, 14, 22), fill=TC_HI, opacity=0.22))
    prims.append(Prim(d=f"{move(cx - 22, ny)} {quad(cx, ny + 13, cx + 22, ny)} Z", fill=TR_SH, opacity=0.20))
    return prims


def triceratops_bare_legs_and_feet(s: SpeciesSpec, ang: str) -> list[Prim]:
    """Sturdy ceratopsian legs & flat 3-toed feet, tucked strictly inside jeans & hiking boots at 318.0."""
    cx = 128.0
    if ang == "3q":
        pairs = ((116.0, 318.0, True), (138.0, 318.0, False))
        hw_top, hw_bot = 9.4, 7.6
    elif ang == "prof":
        pairs = ((125.0, 318.0, True), (131.0, 318.0, False))
        hw_top, hw_bot = 9.0, 7.4
    else:
        pairs = ((cx - 17.0, 318.0, False), (cx + 17.0, 318.0, False))
        hw_top, hw_bot = 10.6, 8.8
    out: list[Prim] = []
    for lx, sy, is_far in pairs:
        f_hi = TC_LO if is_far else TC_HI
        f_mid = TC_LO if is_far else TC_MID
        ft = TC_PAW_FAR if is_far else TC_PAW_MID
        leg_d = (
            f"{move(lx - hw_top, 240)} {cubic(lx - hw_top - 0.6, 268, lx - hw_bot - 1.0, 290, lx - hw_bot, sy - 9)} "
            f"{line(lx + hw_bot, sy - 9)} {cubic(lx + hw_bot + 1.0, 290, lx + hw_top + 0.6, 268, lx + hw_top, 240)} Z"
        )
        out.append(Prim(d=leg_d, grad=lin_grad(lx - hw_top, 240, lx + hw_top, sy - 9, f_hi, f_mid, TC_LO), bone_id="hips"))
        if ang in ("3q", "prof"):
            # Tucked cleanly inside hiking boots (heel lx-6.0, toe lx+16.5, sole 318.0!)
            ft_d = f"{move(lx - 6.0, sy)} {line(lx - 5.4, sy - 11.4)} {cubic(lx + 1.0, sy - 13.4, lx + 15.6, sy - 10.2, lx + 16.5, sy)} Z"
            out.append(Prim(d=ft_d, fill=ft, bone_id="hips"))
            out.append(Prim(d=rounded_rect_d(lx - 6.0, sy - 2.4, 22.5, 2.4, 1.0), fill="#3E1E12", opacity=0.45, bone_id="hips"))
            out.append(Prim(d=ellipse_d(lx + 12.6, sy - 2.6, 2.2, 2.0), fill="#DDD0B8" if is_far else CLAW_COL, bone_id="hips"))
        else:
            out.append(Prim(d=rounded_rect_d(lx - 11.2, sy - 12.0, 22.4, 12.0, 5.2), fill=ft, bone_id="hips"))
            if ang == "front":
                toes = " ".join(ellipse_d(lx + ox, sy - 2.4, 2.4, 2.1) for ox in (-6.0, 0.0, 6.0))
                out.append(Prim(d=toes, fill=CLAW_COL, bone_id="hips"))
    return out


def triceratops_bare_arms(s: SpeciesSpec, ang: str) -> list[Prim]:
    ny, sy = s.neck_y, s.shoulder_y + 4.0
    if ang == "3q":
        far = [
            Prim(d=f"{move(152, ny + 8)} {cubic(169, ny + 14, 179, sy + 26, 177, sy + 43)} {line(162, sy + 45)} {cubic(161, sy + 29, 156, sy + 18, 152, ny + 8)} Z", fill=TC_LO, bone_id="arm_r"),
            *trike_paw_prims(169.5, sy + 46.5, bone_id="arm_r", facing="3q", far=True, scale=0.88),
        ]
        near = [
            Prim(d=f"{move(104, ny + 7)} {cubic(84, ny + 12, 74, sy + 26, 77, sy + 43)} {cubic(80, sy + 52, 88, sy + 57, 98, sy + 59)} {line(115, sy + 54)} {cubic(106, sy + 42, 103, sy + 28, 104, ny + 7)} Z", grad=lin_grad(76, ny + 7, 115, sy + 59, TC_HI, TC_MID, TC_LO), bone_id="arm_l"),
            *trike_paw_prims(106.0, sy + 59.5, bone_id="arm_l", facing="3q", scale=0.95),
        ]
        return far + near
    if ang == "prof":
        return [
            Prim(d=f"{move(116, ny + 8)} {cubic(100, ny + 13, 94, sy + 26, 100, sy + 42)} {cubic(106, sy + 52, 126, sy + 56, 147, sy + 51)} {line(146, sy + 36)} {cubic(132, sy + 36, 126, sy + 30, 127, ny + 16)} Z", grad=lin_grad(96, ny + 8, 147, sy + 54, TC_HI, TC_MID, TC_LO), bone_id="arm_l"),
            *trike_paw_prims(152.5, sy + 43.0, bone_id="arm_l", facing="3q", scale=0.92),
        ]
    out: list[Prim] = []
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        sx = 128.0 + side * 28.0
        wx = 128.0 + side * 49.5
        wy = sy + 46.0
        d = f"{move(sx, ny + 7)} {cubic(sx + side * 16, ny + 11, wx + side * 7, sy + 21, wx + side * 7, wy)} {line(wx - side * 9, wy)} {cubic(wx - side * 7, sy + 27, sx - side * 2, sy + 18, sx, ny + 7)} Z"
        out.append(Prim(d=d, grad=lin_grad(sx - 9, ny + 7, wx + 9, wy, TC_HI if side < 0 else TC_MID, TC_MID, TC_LO), bone_id=bid))
        out.extend(trike_paw_prims(wx - side * 1.0, wy + 4.5, bone_id=bid, facing="back" if ang == "back" else "3q", scale=0.92))
    return out


def _trench_sleeve_3q_near(ny: float, sy: float) -> list[Prim]:
    cast_sh = f"{move(86.0, ny + 14.0)} {cubic(80.0, sy + 20.0, 84.0, sy + 44.0, 99.0, sy + 64.0)} {line(123.0, sy + 61.0)} {cubic(116.0, sy + 44.0, 116.0, sy + 22.0, 113.0, ny + 16.0)} Z"
    sleeve_d = (
        f"{move(105.0, ny + 3.0)} {cubic(85.0, ny + 7.0, 74.5, sy + 20.0, 77.0, sy + 38.0)} "
        f"{cubic(79.5, sy + 50.0, 87.0, sy + 57.0, 97.5, sy + 61.5)} {line(118.5, sy + 57.0)} "
        f"{cubic(113.0, sy + 44.0, 111.0, sy + 31.0, 110.5, sy + 19.0)} {cubic(110.0, ny + 13.0, 110.0, ny + 6.0, 105.0, ny + 3.0)} Z"
    )
    hi_plane = f"{move(100.0, ny + 7.0)} {cubic(86.5, ny + 10.0, 78.5, sy + 22.0, 81.0, sy + 38.0)} {quad(84.5, sy + 50.0, 90.5, sy + 53.0)} {cubic(87.0, sy + 38.0, 90.0, sy + 22.0, 100.0, ny + 7.0)} Z"
    fold = f"{move(98.5, sy + 27.5)} {quad(109.5, sy + 31.0, 111.0, sy + 34.5)} {quad(103.5, sy + 33.5, 98.5, sy + 27.5)} Z"
    return [
        Prim(d=cast_sh, fill=TR_SH, opacity=0.22, bone_id="arm_l"),
        Prim(d=sleeve_d, grad=lin_grad(76.0, ny + 4.0, 119.0, sy + 60.0, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=hi_plane, fill=CREAM_HI, opacity=0.24, bone_id="arm_l"),
        Prim(d=fold, fill=TR_DK, opacity=0.38, bone_id="arm_l"),
        Prim(d=rounded_rect_d(96.0, sy + 50.5, 22.8, 9.2, 3.6), grad=lin_grad(96.0, sy + 50.5, 118.8, sy + 59.7, TR_MID, TR_LO, TR_DK), bone_id="arm_l"),
        Prim(d=rounded_rect_d(95.0, sy + 47.6, 17.0, 4.4, 2.0), fill=TR_BELT, bone_id="arm_l"),
        Prim(d=ellipse_d(109.2, sy + 49.8, 2.1, 2.1), fill=HORN_DK, bone_id="arm_l"),
        Prim(d=ellipse_d(108.6, sy + 49.2, 0.75, 0.7), fill=HORN_HI, bone_id="arm_l"),
        Prim(d=ellipse_d(109.0, sy + 65.0, 10.2, 7.6), fill=TR_SH, opacity=0.20, bone_id="arm_l"),
        *trike_paw_prims(107.8, sy + 62.0, bone_id="arm_l", facing="3q", scale=0.96),
    ]


def _trench_sleeve_3q_far(ny: float, sy: float) -> list[Prim]:
    far_sl = f"{move(152.0, ny + 6.0)} {cubic(168.0, ny + 13.0, 179.0, sy + 21.0, 180.0, sy + 35.0)} {quad(180.5, sy + 44.0, 175.0, sy + 49.0)} {line(160.5, sy + 47.0)} {cubic(159.5, sy + 32.0, 155.5, sy + 18.0, 152.0, ny + 6.0)} Z"
    return [
        Prim(d=far_sl, grad=lin_grad(154.0, ny + 6.0, 180.0, sy + 49.0, TR_MID, TR_LO, "#684B2C"), bone_id="arm_r"),
        Prim(d=rounded_rect_d(160.0, sy + 41.8, 17.2, 7.2, 3.0), fill="#5E4326", bone_id="arm_r"),
        Prim(d=rounded_rect_d(161.2, sy + 39.0, 13.0, 3.6, 1.6), fill=TR_BELT, bone_id="arm_r"),
        *trike_paw_prims(170.0, sy + 50.2, bone_id="arm_r", facing="3q", far=True, scale=0.88),
    ]


def _trench_sleeve_prof_near(ny: float, sy: float) -> list[Prim]:
    cast_sh = f"{move(110.0, ny + 12.0)} {cubic(100.0, sy + 19.0, 106.0, sy + 42.0, 128.0, sy + 57.0)} {line(160.0, sy + 54.0)} {cubic(146.0, sy + 39.0, 136.0, sy + 22.0, 132.0, ny + 14.0)} Z"
    sleeve_d = (
        f"{move(116.0, ny + 4.5)} {cubic(99.0, ny + 8.5, 93.5, sy + 22.0, 100.0, sy + 38.0)} "
        f"{cubic(104.5, sy + 50.0, 124.0, sy + 56.0, 148.0, sy + 53.0)} {line(147.5, sy + 36.5)} "
        f"{cubic(132.0, sy + 35.5, 126.5, sy + 29.5, 127.5, sy + 18.0)} {cubic(128.5, ny + 11.0, 125.0, ny + 5.5, 116.0, ny + 4.5)} Z"
    )
    hi_plane = f"{move(114.0, ny + 7.5)} {cubic(102.0, ny + 11.0, 98.0, sy + 24.0, 103.5, sy + 37.0)} {quad(107.5, sy + 43.5, 114.0, sy + 42.0)} {cubic(109.0, sy + 30.0, 110.5, sy + 16.0, 114.0, ny + 7.5)} Z"
    fold = f"{move(115.5, sy + 30.0)} {quad(125.5, sy + 34.5, 130.0, sy + 38.5)} {quad(120.0, sy + 38.0, 115.5, sy + 30.0)} Z"
    return [
        Prim(d=cast_sh, fill=TR_SH, opacity=0.22, bone_id="arm_l"),
        Prim(d=sleeve_d, grad=lin_grad(96.0, ny + 4.5, 149.0, sy + 55.0, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=hi_plane, fill=CREAM_HI, opacity=0.24, bone_id="arm_l"),
        Prim(d=fold, fill=TR_DK, opacity=0.40, bone_id="arm_l"),
        Prim(d=rounded_rect_d(141.5, sy + 35.2, 9.6, 20.6, 3.6), grad=lin_grad(141.5, sy + 35.2, 151.1, sy + 55.8, TR_MID, TR_LO, TR_DK), bone_id="arm_l"),
        Prim(d=rounded_rect_d(136.8, sy + 36.8, 4.8, 16.4, 1.8), fill=TR_BELT, bone_id="arm_l"),
        Prim(d=ellipse_d(139.2, sy + 47.4, 2.0, 2.0), fill=HORN_DK, bone_id="arm_l"),
        Prim(d=ellipse_d(138.6, sy + 46.8, 0.7, 0.65), fill=HORN_HI, bone_id="arm_l"),
        *trike_paw_prims(155.0, sy + 43.2, bone_id="arm_l", facing="3q", scale=0.94),
    ]


def _trench_sleeves_back(s: SpeciesSpec, ny: float, sy: float) -> list[Prim]:
    out: list[Prim] = []
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        sx = 128.0 + side * 29.0
        wx = 128.0 + side * 50.0
        wy = sy + 48.0
        sl_d = (
            f"{move(sx - side * 4.5, ny + 3.8)} {cubic(sx + side * 16.0, ny + 7.0, wx + side * 11.5, sy + 20.0, wx + side * 10.2, wy)} "
            f"{line(wx - side * 10.2, wy)} {cubic(wx - side * 8.0, sy + 26.0, sx - side * 2.5, sy + 16.0, sx - side * 4.5, ny + 3.8)} Z"
        )
        g_hi, g_mid, g_lo = (TR_HI, TR_MID, TR_LO) if side < 0 else (TR_MID, TR_LO, TR_DK)
        out.extend([
            Prim(d=sl_d, grad=lin_grad(sx - 10, ny + 3, wx + 10, wy, g_hi, g_mid, g_lo), bone_id=bid),
            Prim(d=rounded_rect_d(wx - 10.4, wy - 7.8, 20.8, 8.2, 3.2), fill=TR_DK, bone_id=bid),
            Prim(d=rounded_rect_d(wx - 9.0, wy - 10.8, 13.4, 4.0, 1.8), fill=TR_BELT, bone_id=bid),
            Prim(d=ellipse_d(wx + side * 2.4, wy - 8.8, 1.8, 1.8), fill=HORN_DK, bone_id=bid),
            *trike_paw_prims(wx, wy + 5.0, bone_id=bid, facing="back", scale=0.92),
        ])
    return out


def triceratops_trench_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    cx, ny, sy, wy, hem_y = 128.0, s.neck_y + (1.0 if ang != "back" else 0.0), s.shoulder_y + 4.0, s.waist_y - 4.0, 272.0
    if ang == "3q":
        coat_d = (
            f"{move(cx - 22.0, ny + 1.2)} {cubic(cx - 36.0, ny + 5.5, cx - 39.0, wy - 10.0, cx - 38.0, wy + 3.5)} "
            f"{cubic(cx - 43.0, wy + 22.0, cx - 49.0, hem_y - 14.0, cx - 47.0, hem_y)} "
            f"{quad(cx + 6.0, hem_y + 9.0, cx + 45.5, hem_y - 1.5)} "
            f"{cubic(cx + 49.0, hem_y - 22.0, cx + 43.0, wy + 18.0, cx + 38.0, wy + 2.0)} "
            f"{cubic(cx + 40.0, wy - 14.0, cx + 33.0, ny + 6.0, cx + 21.0, ny + 1.2)} Z"
        )
        right_sh = f"{move(cx + 22.0, ny + 16.0)} {cubic(cx + 35.0, wy - 8.0, cx + 43.0, hem_y - 24.0, cx + 44.0, hem_y - 2.0)} {line(cx + 28.0, hem_y + 3.0)} {cubic(cx + 28.0, hem_y - 26.0, cx + 23.0, wy + 4.0, cx + 22.0, ny + 16.0)} Z"
        return SpeciesFit(paths=[
            *_trench_sleeve_3q_far(ny, sy),
            Prim(d=coat_d, grad=lin_grad(cx - 48, ny, cx + 48, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
            Prim(d=right_sh, fill=TR_SH, opacity=0.16, bone_id="torso"),
            Prim(d=f"{move(cx - 21, ny)} {quad(cx + 4, ny + 15, cx + 21, ny)} Z", fill=TR_SH, opacity=0.22, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 4.0, ny + 10.0, 12.2, hem_y - ny - 7.0, 2.0), fill="#4D7A6C", bone_id="torso"),
            Prim(d=f"{move(cx - 12, ny + 2)} {line(cx - 2, ny + 28)} {line(cx + 5.5, ny + 34)} {line(cx + 5.5, ny + 11)} Z", fill="#F0DBB8", bone_id="torso"),
            Prim(d=f"{move(cx + 22, ny + 2)} {line(cx + 23, ny + 28)} {line(cx + 15.5, ny + 34)} {line(cx + 15.5, ny + 11)} Z", fill="#D6B98C", bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 37.5, wy + 5.8, 75.5, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 38.5, wy, 77.5, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 3.0, wy - 1.4, 11.4, 11.4, 3.2), fill="#D8BA8E", bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 5.8, wy + 1.4, 5.8, 5.8, 1.4), fill=TR_BELT, bone_id="torso"),
            Prim(d=" ".join(ellipse_d(bx, by, 2.6, 2.6) for bx in (cx - 1.5, cx + 21.5) for by in (wy + 17.5, wy + 33.5)), fill=HORN_DK, bone_id="torso"),
            Prim(d=" ".join(ellipse_d(bx - 0.7, by - 0.7, 0.9, 0.85) for bx in (cx - 1.5, cx + 21.5) for by in (wy + 17.5, wy + 33.5)), fill=HORN_HI, bone_id="torso"),
            Prim(d=f"{move(cx - 46, hem_y - 3)} {quad(cx + 4, hem_y + 4, cx + 44, hem_y - 3)} {line(cx + 44, hem_y + 1)} {quad(cx + 4, hem_y + 9, cx - 46, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
            *_trench_sleeve_3q_near(ny, sy),
        ])
    if ang == "prof":
        coat_d = (
            f"{move(110.0, ny + 1.2)} {cubic(92.0, ny + 6.5, 89.0, wy - 8.0, 93.0, wy + 4.0)} "
            f"{cubic(85.0, wy + 24.0, 82.0, hem_y - 14.0, 86.0, hem_y)} "
            f"{quad(128.0, hem_y + 8.0, 168.5, hem_y - 1.0)} "
            f"{cubic(172.0, hem_y - 20.0, 168.0, wy + 18.0, 160.5, wy + 2.0)} "
            f"{cubic(163.5, wy - 16.0, 157.0, ny + 14.0, 143.0, ny + 1.2)} Z"
        )
        return SpeciesFit(paths=[
            Prim(d=coat_d, grad=lin_grad(84.0, ny, 171.0, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
            Prim(d=f"{move(110, ny)} {quad(128, ny + 14, 144, ny)} Z", fill=TR_SH, opacity=0.22, bone_id="torso"),
            Prim(d=f"{move(145, ny + 1)} {line(156, ny + 1)} {line(161, ny + 26)} {line(150, ny + 27)} Z", fill="#4D7A6C", bone_id="torso"),
            Prim(d=f"{move(134, ny + 2)} {line(148, ny + 2)} {line(158, ny + 28)} {line(142, ny + 34)} Z", fill="#F0DBB8", bone_id="torso"),
            Prim(d=rounded_rect_d(91.5, wy + 5.6, 68.0, 3.6, 1.5), fill=TR_SH, opacity=0.20, bone_id="torso"),
            Prim(d=rounded_rect_d(91.0, wy, 68.5, 8.4, 3.6), fill=TR_BELT, bone_id="torso"),
            Prim(d=rounded_rect_d(148.0, wy - 1.2, 10.2, 10.8, 3.0), fill="#D8BA8E", bone_id="torso"),
            Prim(d=rounded_rect_d(132.0, wy + 19.0, 22.0, 5.4, 2.2), fill=TR_DK, opacity=0.68, bone_id="torso"),
            Prim(d=f"{move(86, hem_y - 3)} {quad(128, hem_y + 4, 167, hem_y - 3)} {line(167, hem_y + 1)} {quad(128, hem_y + 8, 86, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
            *_trench_sleeve_prof_near(ny, sy),
        ])
    coat_d = (
        f"{move(cx - 24.0, ny)} {cubic(cx - 37.0, ny + 5.5, cx - 40.0, wy - 10.0, cx - 39.0, wy + 4.0)} "
        f"{cubic(cx - 44.0, wy + 22.0, cx - 49.0, hem_y - 16.0, cx - 46.5, hem_y)} "
        f"{quad(cx, hem_y + 8.0, cx + 46.5, hem_y)} "
        f"{cubic(cx + 49.0, hem_y - 16.0, cx + 44.0, wy + 22.0, cx + 39.0, wy + 4.0)} "
        f"{cubic(cx + 40.0, wy - 10.0, cx + 37.0, ny + 5.5, cx + 24.0, ny)} Z"
    )
    return SpeciesFit(paths=[
        Prim(d=coat_d, grad=lin_grad(cx - 47, ny, cx + 47, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
        *_trench_sleeves_back(s, ny, sy),
        Prim(d=f"{move(cx - 36, ny + 22)} {quad(cx, ny + 38, cx + 36, ny + 22)} {line(cx + 34, ny + 27)} {quad(cx, ny + 42, cx - 34, ny + 27)} Z", fill=TR_SH, opacity=0.18, bone_id="torso"),
        Prim(d=f"{move(cx - 36, ny + 2)} {quad(cx, ny + 18, cx + 36, ny + 2)} {line(cx + 36, ny + 23)} {quad(cx, ny + 37, cx - 36, ny + 23)} Z", grad=lin_grad(cx - 36, ny + 2, cx + 36, ny + 36, "#F0DAB5", TR_MID), bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 1.4, hem_y - 34, 2.8, 35, 1.2), fill=TR_DK, opacity=0.55, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 38.0, wy + 5.8, 76.0, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 39.5, wy, 79.0, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
        Prim(d=f"{move(cx - 4.8, wy + 5.0)} {line(cx - 14.0, wy + 24.5)} {line(cx - 6.0, wy + 26.5)} {line(cx + 0.5, wy + 6.0)} Z", fill=TR_LO, bone_id="torso"),
        Prim(d=f"{move(cx + 4.8, wy + 5.0)} {line(cx + 14.5, wy + 24.5)} {line(cx + 6.5, wy + 26.5)} {line(cx - 0.5, wy + 6.0)} Z", fill=TR_DK, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 5.6, wy - 0.8, 11.2, 9.8, 3.4), fill="#C9A87C", bone_id="torso"),
        Prim(d=f"{move(cx - 32, ny + 8)} {quad(cx - 13, ny + 14, cx - 2, ny + 16)} {quad(cx - 15, ny + 18, cx - 32, ny + 13)} Z", fill=CREAM_HI, opacity=0.22, bone_id="torso"),
    ])


def triceratops_front_trench_fit(s: SpeciesSpec) -> SpeciesFit:
    cx, ny, sy, wy, hem_y = 128.0, s.neck_y, s.shoulder_y + 4.0, s.waist_y - 4.0, 272.0
    coat_d = (
        f"{move(cx - 24, ny)} {cubic(cx - 37, ny + 5.5, cx - 40, wy - 10, cx - 39, wy + 4)} "
        f"{cubic(cx - 44, wy + 24, cx - 49, hem_y - 14, cx - 46, hem_y)} "
        f"{quad(cx, hem_y + 8, cx + 46, hem_y)} "
        f"{cubic(cx + 49, hem_y - 14, cx + 44, wy + 24, cx + 39, wy + 4)} "
        f"{cubic(cx + 40, wy - 10, cx + 37, ny + 5.5, cx + 24, ny)} Z"
    )
    sl_l = f"{move(cx - 28, ny + 3.5)} {cubic(cx - 46, ny + 9, cx - 56, sy + 24, cx - 55, sy + 46)} {line(cx - 39, sy + 47)} {cubic(cx - 38, sy + 29, cx - 34, sy + 18, cx - 28, ny + 3.5)} Z"
    sl_r = f"{move(cx + 28, ny + 3.5)} {cubic(cx + 47, ny + 9, cx + 60, sy + 20, cx + 61, sy + 40)} {line(cx + 45, sy + 44)} {cubic(cx + 43, sy + 27, cx + 36, sy + 18, cx + 28, ny + 3.5)} Z"
    return SpeciesFit(paths=[
        Prim(d=sl_l, grad=lin_grad(cx - 56, ny + 3.5, cx - 28, sy + 47, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=rounded_rect_d(cx - 56.5, sy + 41.0, 18.6, 7.6, 3.0), fill=TR_DK, bone_id="arm_l"),
        Prim(d=rounded_rect_d(cx - 55.0, sy + 38.2, 13.0, 3.8, 1.6), fill=TR_BELT, bone_id="arm_l"),
        *trike_paw_prims(cx - 47.0, sy + 52.0, bone_id="arm_l", facing="back", scale=0.92),
        Prim(d=sl_r, grad=lin_grad(cx + 28, ny + 3.5, cx + 61, sy + 44, TR_MID, TR_LO, TR_DK), bone_id="arm_r"),
        Prim(d=rounded_rect_d(cx + 43.5, sy + 36.0, 18.6, 7.6, 3.0), fill=TR_DK, bone_id="arm_r"),
        Prim(d=rounded_rect_d(cx + 45.0, sy + 33.2, 13.0, 3.8, 1.6), fill=TR_BELT, bone_id="arm_r"),
        *trike_paw_prims(cx + 53.5, sy + 47.0, bone_id="arm_r", facing="3q", scale=0.92),
        Prim(d=coat_d, grad=lin_grad(cx - 47, ny, cx + 47, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
        Prim(d=f"{move(cx - 22, ny)} {quad(cx, ny + 14, cx + 22, ny)} Z", fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 6.0, ny + 12, 12.0, hem_y - ny - 9, 2.0), fill="#4D7A6C", bone_id="torso"),
        Prim(d=f"{move(cx - 21, ny + 1)} {line(cx - 12, ny + 30)} {line(cx - 4.4, ny + 35)} {line(cx - 4.4, ny + 11)} Z", fill="#F0DBB8", bone_id="torso"),
        Prim(d=f"{move(cx + 21, ny + 1)} {line(cx + 12, ny + 30)} {line(cx + 4.4, ny + 35)} {line(cx + 4.4, ny + 11)} Z", fill="#D6B98C", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 38.0, wy + 5.8, 76.0, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 39.0, wy, 78.0, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 6.2, wy - 1.4, 12.4, 11.4, 3.2), fill="#D8BA8E", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 3.1, wy + 1.4, 6.2, 5.8, 1.4), fill=TR_BELT, bone_id="torso"),
        Prim(d=" ".join(ellipse_d(bx, by, 2.6, 2.6) for bx in (cx - 14.5, cx + 14.5) for by in (wy + 17.5, wy + 33.5)), fill=HORN_DK, bone_id="torso"),
        Prim(d=" ".join(ellipse_d(bx - 0.7, by - 0.7, 0.9, 0.85) for bx in (cx - 14.5, cx + 14.5) for by in (wy + 17.5, wy + 33.5)), fill=HORN_HI, bone_id="torso"),
        Prim(d=f"{move(cx - 45, hem_y - 3)} {quad(cx, hem_y + 4, cx + 45, hem_y - 3)} {line(cx + 45, hem_y + 1)} {quad(cx, hem_y + 9, cx - 45, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
    ])


def triceratops_coffee_cup_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    if ang == "back":
        return SpeciesFit(hidden=True)
    sy = s.shoulder_y + 4.0
    cx, cy = (160.5, sy + 43.2) if ang == "prof" else (172.0, sy + 44.8)
    return SpeciesFit(paths=[
        Prim(d=f"{move(cx - 7.5, cy - 7.5)} {cubic(cx - 14.5, cy - 6.5, cx - 14.5, cy + 5.5, cx - 6.8, cy + 6.2)} {line(cx - 6.8, cy + 3.2)} {cubic(cx - 10.6, cy + 2.4, cx - 10.6, cy - 3.6, cx - 6.8, cy - 4.4)} Z", fill="#C9B79F", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 8.2, cy - 9.8, 16.4, 18.6, 4.2), grad=lin_grad(cx - 8, cy - 10, cx + 8, cy + 9, CREAM_HI, "#F5EADC", "#C9B79F"), bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 8.6, cy - 3.8, 17.2, 8.0, 1.6), fill="#E2B96A", bone_id="torso"),
        Prim(d=ellipse_d(cx, cy - 9.8, 8.2, 2.7), fill="#6B3F28", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 6.2, cy - 7.8, 2.8, 12.6, 1.2), fill=CREAM_HI, opacity=0.45, bone_id="torso"),
        Prim(d=ellipse_d(cx - 5.2, cy - 0.8, 5.0, 3.8), fill=TC_PAW_MID, bone_id="torso"),
        Prim(d=ellipse_d(cx + 0.8, cy + 1.8, 3.5, 2.4), fill=TC_PAW_HI, bone_id="torso"),
        Prim(d=ellipse_d(cx - 0.2, cy + 4.4, 2.9, 2.1), fill=TC_PAW_MID, bone_id="torso"),
        Prim(d=f"{move(cx - 2.0, cy - 14.5)} {quad(cx - 5.5, cy - 22.0, cx - 0.5, cy - 28.5)} {quad(cx - 2.0, cy - 21.5, cx + 1.0, cy - 14.5)} Z", fill=CREAM_HI, opacity=0.68, bone_id="torso"),
        Prim(d=f"{move(cx + 2.6, cy - 13.5)} {quad(cx + 6.2, cy - 19.0, cx + 3.0, cy - 24.5)} {quad(cx + 3.4, cy - 18.8, cx + 0.8, cy - 13.5)} Z", fill=CREAM_HI, opacity=0.46, bone_id="torso"),
    ])


def triceratops_beret_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    """True 3D Parisian wool beret for #08 Triceratops — in front of frill(58)/head(60), behind brow horns(64)!"""
    cx = 128.0
    if ang == "front":
        band_d = f"{move(cx - 32.0, 90.0)} {quad(cx, 83.0, cx + 32.0, 86.2)} {line(cx + 31.0, 91.4)} {quad(cx, 88.2, cx - 31.0, 95.0)} Z"
        sh_d = f"{move(cx - 31.0, 95.0)} {quad(cx, 88.2, cx + 31.0, 91.4)} {quad(cx, 92.2, cx - 31.0, 98.4)} Z"
        dome_d = (
            f"{move(cx - 33.5, 90.0)} {cubic(cx - 43.0, 77.0, cx - 26.0, 62.5, cx + 2.0, 63.0)} "
            f"{cubic(cx + 29.0, 63.5, cx + 44.0, 74.0, cx + 33.5, 86.2)} {quad(cx, 83.0, cx - 33.5, 90.0)} Z"
        )
        hi_d = f"{move(cx - 28.0, 81.0)} {cubic(cx - 22.0, 69.0, cx - 2.0, 66.4, cx + 16.0, 70.0)} {cubic(cx, 71.0, cx - 15.0, 74.0, cx - 23.0, 82.0)} Z"
        stem_d = f"{move(cx + 1.5, 63.5)} {quad(cx + 4.8, 56.5, cx + 10.2, 57.3)} {quad(cx + 10.8, 59.5, cx + 8.4, 60.1)} {quad(cx + 5.6, 59.7, cx + 4.5, 64.1)} Z"
        return SpeciesFit(z_offset=-88, paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.22),
            Prim(d=dome_d, grad=lin_grad(cx - 40, 63, cx + 40, 91, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.28),
            Prim(d=band_d, grad=lin_grad(cx - 32, 83, cx + 32, 95, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])
    if ang == "3q":
        band_d = f"{move(92.0, 90.5)} {quad(126.0, 83.0, 159.0, 89.2)} {line(157.5, 94.4)} {quad(126.0, 88.6, 93.0, 95.6)} Z"
        sh_d = f"{move(93.0, 95.6)} {quad(126.0, 88.6, 157.5, 94.4)} {quad(126.0, 92.6, 93.0, 98.8)} Z"
        dome_d = (
            f"{move(91.0, 90.5)} {cubic(77.0, 79.0, 90.0, 62.5, 122.0, 63.0)} "
            f"{cubic(151.0, 63.5, 169.0, 74.0, 160.0, 89.2)} {quad(126.0, 83.0, 91.0, 90.5)} Z"
        )
        hi_d = f"{move(91.0, 79.5)} {cubic(99.0, 68.5, 124.0, 66.8, 142.0, 71.5)} {cubic(123.0, 71.5, 106.0, 74.5, 96.0, 81.5)} Z"
        stem_d = f"{move(119.5, 63.5)} {quad(116.8, 56.6, 111.6, 57.4)} {quad(111.4, 59.6, 113.8, 60.0)} {quad(116.4, 59.8, 117.8, 64.3)} Z"
        return SpeciesFit(z_offset=-88, paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.24),
            Prim(d=dome_d, grad=lin_grad(80, 63, 166, 94, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.28),
            Prim(d=band_d, grad=lin_grad(92, 83, 159, 95, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])
    if ang == "prof":
        band_d = f"{move(89.0, 90.5)} {quad(123.0, 83.5, 157.0, 89.6)} {line(155.5, 94.6)} {quad(123.0, 89.0, 90.0, 95.4)} Z"
        sh_d = f"{move(90.0, 95.4)} {quad(123.0, 89.0, 155.5, 94.6)} {quad(123.0, 93.0, 90.0, 98.4)} Z"
        dome_d = (
            f"{move(88.0, 90.5)} {cubic(75.0, 83.5, 84.0, 63.8, 119.0, 63.2)} "
            f"{cubic(147.0, 62.8, 166.0, 74.0, 158.0, 89.6)} {quad(123.0, 83.5, 88.0, 90.5)} Z"
        )
        hi_d = f"{move(90.0, 80.0)} {cubic(98.0, 68.8, 122.0, 67.2, 140.0, 72.0)} {cubic(121.0, 72.0, 104.0, 74.5, 94.5, 81.5)} Z"
        stem_d = f"{move(113.5, 63.8)} {quad(109.5, 57.0, 104.2, 58.2)} {quad(104.2, 60.4, 106.8, 60.8)} {quad(110.5, 60.4, 111.8, 64.5)} Z"
        return SpeciesFit(z_offset=-88, paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.24),
            Prim(d=dome_d, grad=lin_grad(77, 63, 164, 94, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.28),
            Prim(d=band_d, grad=lin_grad(89, 83, 157, 95, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])
    sh_d = f"{move(cx - 33.5, 93.0)} {quad(cx, 87.0, cx + 33.5, 91.2)} {quad(cx, 92.4, cx - 33.5, 97.2)} Z"
    band_d = f"{move(cx - 34.0, 88.0)} {quad(cx, 81.6, cx + 34.0, 85.8)} {line(cx + 33.2, 91.4)} {quad(cx, 87.4, cx - 33.2, 93.4)} Z"
    dome_d = (
        f"{move(cx - 35.0, 88.0)} {cubic(cx - 45.0, 74.0, cx - 28.0, 60.0, cx + 2.0, 60.6)} "
        f"{cubic(cx + 30.0, 61.1, cx + 46.0, 71.5, cx + 35.0, 85.8)} {quad(cx, 81.6, cx - 35.0, 88.0)} Z"
    )
    hi_d = f"{move(cx - 28.5, 78.0)} {cubic(cx - 22.5, 66.0, cx - 2.0, 63.4, cx + 16.5, 67.0)} {cubic(cx, 68.0, cx - 15.5, 71.0, cx - 23.5, 79.0)} Z"
    stem_d = f"{move(cx - 1.5, 61.0)} {quad(cx - 4.8, 54.4, cx - 10.2, 55.2)} {quad(cx - 10.8, 57.4, cx - 8.6, 58.0)} {quad(cx - 5.6, 57.6, cx - 4.5, 61.8)} Z"
    return SpeciesFit(z_offset=0, paths=[
        Prim(d=sh_d, fill="#2E1C28", opacity=0.24),
        Prim(d=dome_d, grad=lin_grad(cx - 42, 60, cx + 42, 90, "accent_primary:+0.22", "accent_primary:-0.04", "accent_primary:-0.28")),
        Prim(d=hi_d, fill=CREAM_HI, opacity=0.22),
        Prim(d=band_d, grad=lin_grad(cx - 34, 82, cx + 34, 93, "accent_primary:-0.18", "accent_primary:-0.36")),
        Prim(d=stem_d, fill="accent_primary:-0.36"),
    ])
