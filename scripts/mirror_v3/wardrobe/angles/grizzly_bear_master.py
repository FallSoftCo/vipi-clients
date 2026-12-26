"""Gold-standard Mobbin-grounded multi-angle fits & bare anatomy for #06 Grizzly Bear.

- Broad cozy coffee-umber bear silhouette with warm tan belly oval & cute rounded bob tail
- Outward-flared sturdy bear arms with waist air gap (FRONT/BACK) & bent arms (3/4 R/PROFILE)
- Tailored broad-shoulder A-line trench coat (forest-sage placket) + cuff straps + bear paws + mug
- True 3D-coherent Parisian wool beret hugging crown with rounded bear ears across all 4 angles
- Exact GROUND_Y=318.0 dead-flat soles (bare bear feet + hiking boots), zero strokes (0)
"""

from __future__ import annotations

from ...geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d
from ...schema import CREAM_HI, Prim, SpeciesFit, lin_grad
from ...species_registry import SpeciesSpec

BR_HI = "#865842"
BR_MID = "#6E4634"
BR_LO = "#492C20"
BR_BELLY_HI = "#EED5B6"
BR_BELLY_LO = "#CBA883"

BR_PAW_HI = "#5F3B2D"
BR_PAW_MID = "#482B20"
BR_PAW_LO = "#2E1A13"
BR_PAW_FAR = "#362018"

TR_HI = "#EAD3AD"
TR_MID = "#CFAF83"
TR_LO = "#A38155"
TR_DK = "#7A5B37"
TR_BELT = "#B38E60"
TR_SH = "#33221D"
HORN_DK = "#4A2E26"
HORN_HI = "#9C7458"


def bear_paw_prims(
    px: float, py: float, *, bone_id: str, facing: str = "3q", far: bool = False, scale: float = 1.0,
) -> list[Prim]:
    hi = BR_PAW_FAR if far else BR_PAW_HI
    mid = BR_PAW_FAR if far else BR_PAW_MID
    lo = "#21120E" if far else BR_PAW_LO
    s = scale
    if facing == "back":
        d = (
            f"{move(px - 8.2 * s, py - 4.4 * s)} "
            f"{cubic(px - 10.6 * s, py + 1.8 * s, px - 9.6 * s, py + 9.0 * s, px - 2.0 * s, py + 10.8 * s)} "
            f"{cubic(px + 2.8 * s, py + 11.4 * s, px + 9.6 * s, py + 9.2 * s, px + 9.4 * s, py + 1.8 * s)} "
            f"{cubic(px + 9.4 * s, py - 1.8 * s, px + 6.6 * s, py - 4.6 * s, px + 5.8 * s, py - 4.6 * s)} Z"
        )
        return [
            Prim(d=d, grad=lin_grad(px - 9 * s, py - 4 * s, px + 9 * s, py + 11 * s, hi, mid, lo), bone_id=bone_id),
            Prim(d=ellipse_d(px - 2.4 * s, py + 1.4 * s, 3.2 * s, 4.0 * s), fill=CREAM_HI, opacity=0.09 if far else 0.14, bone_id=bone_id),
        ]
    d = (
        f"{move(px - 7.6 * s, py - 4.8 * s)} "
        f"{cubic(px - 10.2 * s, py + 2.2 * s, px - 6.6 * s, py + 9.8 * s, px + 1.8 * s, py + 10.8 * s)} "
        f"{cubic(px + 8.6 * s, py + 11.2 * s, px + 11.2 * s, py + 6.6 * s, px + 10.6 * s, py + 1.6 * s)} "
        f"{cubic(px + 13.4 * s, py + 0.4 * s, px + 12.6 * s, py - 4.4 * s, px + 8.0 * s, py - 4.0 * s)} "
        f"{line(px + 6.6 * s, py - 4.8 * s)} Z"
    )
    return [
        Prim(d=d, grad=lin_grad(px - 9 * s, py - 4 * s, px + 12 * s, py + 11 * s, hi, mid, lo), bone_id=bone_id),
        Prim(d=ellipse_d(px - 1.5 * s, py + 1.8 * s, 3.6 * s, 4.2 * s), fill=CREAM_HI, opacity=0.10 if far else 0.16, bone_id=bone_id),
        Prim(d=ellipse_d(px + 5.0 * s, py + 8.0 * s, 1.0 * s, 2.4 * s), fill="#1C0F0B", opacity=0.55, bone_id=bone_id),
    ]


def bear_bare_torso(s: SpeciesSpec, ang: str) -> list[Prim]:
    cx, ny, wy, cy = 128.0, s.neck_y, s.waist_y, s.crotch_y + 7.0
    if ang == "prof":
        body = (
            f"{move(109, ny)} {cubic(92, ny + 13, 87, wy - 2, 94, cy - 10)} "
            f"{cubic(98, cy + 8, 138, cy + 10, 158, cy - 10)} "
            f"{cubic(169, wy + 8, 164, ny + 18, 146, ny)} Z"
        )
        belly = f"{move(134, ny + 5)} {cubic(157, ny + 17, 166, wy + 1, 157, cy - 12)} {cubic(148, cy - 5, 137, wy + 10, 134, ny + 5)} Z"
        return [
            Prim(d=body, grad=lin_grad(89, ny, 166, cy, BR_HI, BR_MID, BR_LO)),
            Prim(d=belly, grad=lin_grad(134, ny + 5, 164, cy - 10, BR_BELLY_HI, BR_BELLY_LO)),
            Prim(d=f"{move(109, ny)} {quad(128, ny + 14, 146, ny)} Z", fill=TR_SH, opacity=0.26),
        ]
    if ang == "3q":
        body = (
            f"{move(cx - 22, ny)} {cubic(cx - 40, ny + 12, cx - 45, wy + 4, cx - 40, cy - 8)} "
            f"{cubic(cx - 35, cy + 9, cx + 33, cy + 10, cx + 40, cy - 8)} "
            f"{cubic(cx + 46, wy + 4, cx + 40, ny + 14, cx + 22, ny)} Z"
        )
        belly = (
            f"{move(cx - 5, ny + 5)} {cubic(cx + 23, ny + 13, cx + 35, wy + 6, cx + 27, cy - 8)} "
            f"{cubic(cx + 12, cy + 2, cx - 10, cy - 2, cx - 14, wy + 2)} {cubic(cx - 15, ny + 22, cx - 11, ny + 12, cx - 5, ny + 5)} Z"
        )
        return [
            Prim(d=body, grad=lin_grad(cx - 44, ny, cx + 44, cy, BR_HI, BR_MID, BR_LO)),
            Prim(d=belly, grad=lin_grad(cx - 11, ny + 5, cx + 30, cy - 4, BR_BELLY_HI, BR_BELLY_LO)),
            Prim(d=f"{move(cx - 21, ny)} {quad(cx + 3, ny + 14, cx + 22, ny)} Z", fill=TR_SH, opacity=0.26),
        ]
    body = (
        f"{move(cx - 24, ny)} {cubic(cx - 40, ny + 12, cx - 46, wy + 6, cx - 42, cy - 8)} "
        f"{cubic(cx - 35, cy + 9, cx + 35, cy + 9, cx + 42, cy - 8)} "
        f"{cubic(cx + 46, wy + 6, cx + 40, ny + 12, cx + 24, ny)} Z"
    )
    prims = [Prim(d=body, grad=lin_grad(cx - 44, ny, cx + 44, cy, BR_HI, BR_MID, BR_LO))]
    if ang == "front":
        prims.append(Prim(
            d=f"{move(cx - 17, ny + 5)} {cubic(cx - 29, ny + 24, cx - 29, cy - 16, cx, cy - 2)} {cubic(cx + 29, cy - 16, cx + 29, ny + 24, cx + 17, ny + 5)} Z",
            grad=lin_grad(cx - 25, ny + 5, cx + 25, cy - 2, BR_BELLY_HI, BR_BELLY_LO),
        ))
    else:
        prims.append(Prim(d=ellipse_d(cx - 13, wy - 6, 16, 22), fill=BR_HI, opacity=0.24))
    prims.append(Prim(d=f"{move(cx - 23, ny)} {quad(cx, ny + 14, cx + 23, ny)} Z", fill=TR_SH, opacity=0.24))
    return prims


def bear_bare_legs_and_feet(s: SpeciesSpec, ang: str) -> list[Prim]:
    cx = 128.0
    if ang == "3q":
        pairs = ((cx - 15.5, 318.0, True), (cx + 15.0, 318.0, False))
    elif ang == "prof":
        pairs = ((119.0, 318.0, True), (136.5, 318.0, False))
    else:
        pairs = ((cx - 18.5, 318.0, False), (cx + 18.5, 318.0, False))
    out: list[Prim] = []
    for lx, sy, is_far in pairs:
        f_hi = BR_LO if is_far else BR_HI
        f_mid = BR_LO if is_far else BR_MID
        ft = BR_PAW_FAR if is_far else BR_PAW_MID
        leg_d = (
            f"{move(lx - 13.8, 240)} {cubic(lx - 14.8, 266, lx - 12.2, 290, lx - 10.6, sy - 8)} "
            f"{line(lx + 10.6, sy - 8)} {cubic(lx + 12.2, 290, lx + 14.8, 266, lx + 13.8, 240)} Z"
        )
        out.append(Prim(d=leg_d, grad=lin_grad(lx - 13, 240, lx + 13, sy - 8, f_hi, f_mid, BR_LO), bone_id="hips"))
        if ang in ("3q", "prof"):
            ft_d = f"{move(lx - 11.2, sy)} {line(lx - 10.4, sy - 11.6)} {cubic(lx - 2, sy - 13.6, lx + 17.0, sy - 10.6, lx + 18.8, sy)} Z"
            out.append(Prim(d=ft_d, fill=ft, bone_id="hips"))
            out.append(Prim(d=rounded_rect_d(lx - 11.2, sy - 2.4, 30.0, 2.4, 1.0), fill="#1C0F0B", opacity=0.46, bone_id="hips"))
        else:
            out.append(Prim(d=rounded_rect_d(lx - 11.8, sy - 11.8, 23.6, 11.8, 5.6), fill=ft, bone_id="hips"))
    return out


def bear_bare_arms(s: SpeciesSpec, ang: str) -> list[Prim]:
    ny, sy = s.neck_y, s.shoulder_y + 4.0
    if ang == "3q":
        far = [
            Prim(d=f"{move(153, ny + 8)} {cubic(170, ny + 15, 178, sy + 26, 177, sy + 44)} {line(162, sy + 46)} {cubic(161, sy + 30, 157, sy + 18, 153, ny + 8)} Z", fill=BR_LO, bone_id="arm_r"),
            *bear_paw_prims(170.0, sy + 47.0, bone_id="arm_r", facing="3q", far=True, scale=0.88),
        ]
        near = [
            Prim(d=f"{move(103, ny + 7)} {cubic(83, ny + 12, 72, sy + 26, 76, sy + 44)} {cubic(79, sy + 54, 87, sy + 59, 98, sy + 61)} {line(115, sy + 57)} {cubic(106, sy + 44, 102, sy + 30, 103, ny + 7)} Z", grad=lin_grad(74, ny + 7, 115, sy + 61, BR_HI, BR_MID, BR_LO), bone_id="arm_l"),
            *bear_paw_prims(105.0, sy + 61.5, bone_id="arm_l", facing="3q", scale=0.98),
        ]
        return far + near
    if ang == "prof":
        return [
            Prim(d=f"{move(116, ny + 8)} {cubic(99, ny + 13, 93, sy + 27, 100, sy + 44)} {cubic(106, sy + 54, 126, sy + 58, 148, sy + 54)} {line(147, sy + 37)} {cubic(132, sy + 37, 126, sy + 31, 127, ny + 16)} Z", grad=lin_grad(95, ny + 8, 148, sy + 56, BR_HI, BR_MID, BR_LO), bone_id="arm_l"),
            *bear_paw_prims(154.5, sy + 44.5, bone_id="arm_l", facing="3q", scale=0.96),
        ]
    out: list[Prim] = []
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        sx = 128.0 + side * 28.5
        wx = 128.0 + side * 51.5
        wy = sy + 49.0
        d = f"{move(sx, ny + 8)} {cubic(sx + side * 17, ny + 12, wx + side * 8, sy + 22, wx + side * 8, wy)} {line(wx - side * 10, wy)} {cubic(wx - side * 8, sy + 28, sx - side * 2, sy + 18, sx, ny + 8)} Z"
        out.append(Prim(d=d, grad=lin_grad(sx - 10, ny + 8, wx + 10, wy, BR_HI if side < 0 else BR_MID, BR_MID, BR_LO), bone_id=bid))
        out.extend(bear_paw_prims(wx - side * 1.0, wy + 5.0, bone_id=bid, facing="back" if ang == "back" else "3q", scale=0.94))
    return out


def _trench_sleeve_3q_near(ny: float, sy: float) -> list[Prim]:
    cast_sh = f"{move(87.0, ny + 14.0)} {cubic(80.0, sy + 22.0, 85.0, sy + 45.0, 99.0, sy + 64.0)} {line(124.0, sy + 61.0)} {cubic(117.0, sy + 44.0, 116.0, sy + 22.0, 113.0, ny + 16.0)} Z"
    sleeve_d = (
        f"{move(104.0, ny + 4.0)} {cubic(83.0, ny + 9.0, 72.5, sy + 22.0, 76.0, sy + 40.0)} "
        f"{cubic(78.0, sy + 52.0, 86.5, sy + 58.0, 98.0, sy + 61.5)} {line(119.5, sy + 57.5)} "
        f"{cubic(113.5, sy + 45.0, 111.0, sy + 32.0, 110.5, sy + 20.0)} {cubic(110.0, ny + 14.0, 109.5, ny + 6.5, 104.0, ny + 4.0)} Z"
    )
    hi_plane = f"{move(99.5, ny + 8.0)} {cubic(85.5, ny + 12.0, 78.0, sy + 24.0, 80.5, sy + 40.0)} {quad(84.5, sy + 51.0, 90.5, sy + 53.5)} {cubic(87.5, sy + 39.0, 90.0, sy + 23.0, 99.5, ny + 8.0)} Z"
    fold = f"{move(98.5, sy + 28.0)} {quad(109.5, sy + 31.5, 111.0, sy + 35.0)} {quad(103.5, sy + 34.0, 98.5, sy + 28.0)} Z"
    return [
        Prim(d=cast_sh, fill=TR_SH, opacity=0.22, bone_id="arm_l"),
        Prim(d=sleeve_d, grad=lin_grad(75.0, ny + 5.0, 120.0, sy + 60.0, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=hi_plane, fill=CREAM_HI, opacity=0.24, bone_id="arm_l"),
        Prim(d=fold, fill=TR_DK, opacity=0.38, bone_id="arm_l"),
        Prim(d=rounded_rect_d(96.0, sy + 50.8, 23.6, 9.6, 3.8), grad=lin_grad(96.0, sy + 50.8, 120.0, sy + 60.0, TR_MID, TR_LO, TR_DK), bone_id="arm_l"),
        Prim(d=rounded_rect_d(95.0, sy + 47.8, 17.6, 4.4, 2.0), fill=TR_BELT, bone_id="arm_l"),
        Prim(d=ellipse_d(109.5, sy + 50.0, 2.1, 2.1), fill=HORN_DK, bone_id="arm_l"),
        Prim(d=ellipse_d(108.9, sy + 49.4, 0.75, 0.7), fill=HORN_HI, bone_id="arm_l"),
        Prim(d=ellipse_d(109.5, sy + 65.5, 10.6, 8.0), fill=TR_SH, opacity=0.20, bone_id="arm_l"),
        *bear_paw_prims(108.0, sy + 62.5, bone_id="arm_l", facing="3q", scale=0.98),
    ]


def _trench_sleeve_3q_far(ny: float, sy: float) -> list[Prim]:
    far_sl = f"{move(151.0, ny + 7.0)} {cubic(167.0, ny + 14.0, 179.0, sy + 22.0, 180.0, sy + 36.0)} {quad(180.5, sy + 45.0, 175.0, sy + 49.5)} {line(160.0, sy + 47.5)} {cubic(159.0, sy + 32.0, 155.0, sy + 19.0, 151.0, ny + 7.0)} Z"
    return [
        Prim(d=far_sl, grad=lin_grad(153.0, ny + 7.0, 180.0, sy + 49.0, TR_MID, TR_LO, "#684B2C"), bone_id="arm_r"),
        Prim(d=rounded_rect_d(160.0, sy + 42.2, 18.0, 7.6, 3.0), fill="#5E4326", bone_id="arm_r"),
        Prim(d=rounded_rect_d(161.2, sy + 39.4, 13.4, 3.6, 1.6), fill=TR_BELT, bone_id="arm_r"),
        *bear_paw_prims(170.0, sy + 50.5, bone_id="arm_r", facing="3q", far=True, scale=0.88),
    ]


def _trench_sleeve_prof_near(ny: float, sy: float) -> list[Prim]:
    cast_sh = f"{move(111.0, ny + 12.0)} {cubic(100.0, sy + 20.0, 106.0, sy + 43.0, 128.0, sy + 57.0)} {line(162.0, sy + 54.0)} {cubic(147.0, sy + 39.0, 137.0, sy + 22.0, 133.0, ny + 14.0)} Z"
    sleeve_d = (
        f"{move(116.0, ny + 5.0)} {cubic(99.0, ny + 9.0, 93.0, sy + 23.0, 100.0, sy + 39.0)} "
        f"{cubic(105.0, sy + 51.0, 124.0, sy + 56.0, 150.0, sy + 53.5)} {line(149.5, sy + 36.5)} "
        f"{cubic(133.0, sy + 36.0, 127.0, sy + 30.0, 128.0, sy + 18.0)} {cubic(129.0, ny + 11.0, 125.0, ny + 6.0, 116.0, ny + 5.0)} Z"
    )
    hi_plane = f"{move(114.0, ny + 8.0)} {cubic(102.5, ny + 12.0, 98.5, sy + 25.0, 103.5, sy + 38.0)} {quad(108.0, sy + 44.0, 115.0, sy + 42.5)} {cubic(109.5, sy + 30.0, 110.5, sy + 17.0, 114.0, ny + 8.0)} Z"
    fold = f"{move(116.0, sy + 30.0)} {quad(126.0, sy + 34.5, 131.0, sy + 38.5)} {quad(120.5, sy + 38.0, 116.0, sy + 30.0)} Z"
    return [
        Prim(d=cast_sh, fill=TR_SH, opacity=0.22, bone_id="arm_l"),
        Prim(d=sleeve_d, grad=lin_grad(96.0, ny + 5.0, 150.0, sy + 55.0, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=hi_plane, fill=CREAM_HI, opacity=0.24, bone_id="arm_l"),
        Prim(d=fold, fill=TR_DK, opacity=0.40, bone_id="arm_l"),
        Prim(d=rounded_rect_d(142.5, sy + 35.5, 9.8, 20.8, 3.6), grad=lin_grad(142.5, sy + 35.5, 152.5, sy + 56.0, TR_MID, TR_LO, TR_DK), bone_id="arm_l"),
        Prim(d=rounded_rect_d(137.8, sy + 37.0, 4.8, 16.5, 1.8), fill=TR_BELT, bone_id="arm_l"),
        Prim(d=ellipse_d(140.2, sy + 47.8, 2.0, 2.0), fill=HORN_DK, bone_id="arm_l"),
        Prim(d=ellipse_d(139.6, sy + 47.2, 0.7, 0.65), fill=HORN_HI, bone_id="arm_l"),
        *bear_paw_prims(157.5, sy + 44.0, bone_id="arm_l", facing="3q", scale=0.96),
    ]


def _trench_sleeves_back(s: SpeciesSpec, ny: float, sy: float) -> list[Prim]:
    out: list[Prim] = []
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        sx = 128.0 + side * 29.0
        wx = 128.0 + side * 52.0
        wy = sy + 49.0
        sl_d = (
            f"{move(sx - side * 4.5, ny + 4.5)} {cubic(sx + side * 17.0, ny + 8.0, wx + side * 12.0, sy + 20.0, wx + side * 10.5, wy)} "
            f"{line(wx - side * 10.5, wy)} {cubic(wx - side * 8.5, sy + 26.0, sx - side * 2.5, sy + 16.0, sx - side * 4.5, ny + 4.5)} Z"
        )
        g_hi, g_mid, g_lo = (TR_HI, TR_MID, TR_LO) if side < 0 else (TR_MID, TR_LO, TR_DK)
        out.extend([
            Prim(d=sl_d, grad=lin_grad(sx - 11, ny + 4, wx + 11, wy, g_hi, g_mid, g_lo), bone_id=bid),
            Prim(d=rounded_rect_d(wx - 11.0, wy - 7.8, 22.0, 8.6, 3.2), fill=TR_DK, bone_id=bid),
            Prim(d=rounded_rect_d(wx - 9.4, wy - 11.0, 14.0, 4.0, 1.8), fill=TR_BELT, bone_id=bid),
            Prim(d=ellipse_d(wx + side * 2.4, wy - 8.9, 1.8, 1.8), fill=HORN_DK, bone_id=bid),
            *bear_paw_prims(wx, wy + 5.5, bone_id=bid, facing="back", scale=0.94),
        ])
    return out


def bear_trench_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    cx, ny, sy, wy, hem_y = 128.0, s.neck_y + (1.0 if ang != "back" else 0.0), s.shoulder_y + 4.0, s.waist_y - 3.0, 274.0
    if ang == "3q":
        coat_d = (
            f"{move(cx - 22.0, ny + 1.5)} {cubic(cx - 36.0, ny + 6.0, cx - 40.0, wy - 10.0, cx - 39.0, wy + 4.0)} "
            f"{cubic(cx - 44.0, wy + 22.0, cx - 50.0, hem_y - 14.0, cx - 48.0, hem_y)} "
            f"{quad(cx + 6.0, hem_y + 9.0, cx + 45.5, hem_y - 1.5)} "
            f"{cubic(cx + 50.0, hem_y - 22.0, cx + 44.0, wy + 18.0, cx + 39.0, wy + 2.0)} "
            f"{cubic(cx + 41.0, wy - 14.0, cx + 35.0, ny + 6.0, cx + 21.0, ny + 1.5)} Z"
        )
        right_sh = f"{move(cx + 22.5, ny + 16.0)} {cubic(cx + 36.0, wy - 8.0, cx + 43.0, hem_y - 24.0, cx + 44.0, hem_y - 2.0)} {line(cx + 28.0, hem_y + 3.0)} {cubic(cx + 28.0, hem_y - 26.0, cx + 24.0, wy + 4.0, cx + 22.5, ny + 16.0)} Z"
        return SpeciesFit(paths=[
            *_trench_sleeve_3q_far(ny, sy),
            Prim(d=coat_d, grad=lin_grad(cx - 49, ny, cx + 49, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
            Prim(d=right_sh, fill=TR_SH, opacity=0.16, bone_id="torso"),
            Prim(d=f"{move(cx - 21, ny)} {quad(cx + 4, ny + 15, cx + 22, ny)} Z", fill=TR_SH, opacity=0.22, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 4.5, ny + 10.0, 12.2, hem_y - ny - 7.0, 2.0), fill="#3F695B", bone_id="torso"),
            Prim(d=f"{move(cx - 12, ny + 2)} {line(cx - 2, ny + 28)} {line(cx + 6, ny + 34)} {line(cx + 6, ny + 11)} Z", fill="#F0DBB8", bone_id="torso"),
            Prim(d=f"{move(cx + 21, ny + 2)} {line(cx + 23, ny + 28)} {line(cx + 16, ny + 34)} {line(cx + 16, ny + 11)} Z", fill="#D6B98C", bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 38.5, wy + 5.8, 77.5, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 39.5, wy, 79.5, 8.8, 3.8), fill=TR_BELT, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 3.5, wy - 1.4, 11.4, 11.6, 3.2), fill="#D8BA8E", bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 6.2, wy + 1.4, 6.0, 6.0, 1.4), fill=TR_BELT, bone_id="torso"),
            Prim(d=" ".join(ellipse_d(bx, by, 2.7, 2.7) for bx in (cx - 1.5, cx + 22.0) for by in (wy + 17.5, wy + 33.5)), fill=HORN_DK, bone_id="torso"),
            Prim(d=" ".join(ellipse_d(bx - 0.7, by - 0.7, 0.9, 0.85) for bx in (cx - 1.5, cx + 22.0) for by in (wy + 17.5, wy + 33.5)), fill=HORN_HI, bone_id="torso"),
            Prim(d=f"{move(cx - 47, hem_y - 3)} {quad(cx + 5, hem_y + 4, cx + 44, hem_y - 3)} {line(cx + 44, hem_y + 1)} {quad(cx + 5, hem_y + 9, cx - 47, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
            *_trench_sleeve_3q_near(ny, sy),
        ])
    if ang == "prof":
        coat_d = (
            f"{move(109.0, ny + 1.5)} {cubic(91.0, ny + 7.0, 88.0, wy - 8.0, 92.0, wy + 4.0)} "
            f"{cubic(84.0, wy + 24.0, 81.0, hem_y - 14.0, 85.0, hem_y)} "
            f"{quad(128.0, hem_y + 8.0, 169.0, hem_y - 1.0)} "
            f"{cubic(173.0, hem_y - 20.0, 169.0, wy + 18.0, 161.5, wy + 2.0)} "
            f"{cubic(165.0, wy - 16.0, 159.0, ny + 14.0, 145.0, ny + 1.5)} Z"
        )
        return SpeciesFit(paths=[
            Prim(d=coat_d, grad=lin_grad(83.0, ny, 172.0, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
            Prim(d=f"{move(109, ny)} {quad(128, ny + 14, 146, ny)} Z", fill=TR_SH, opacity=0.22, bone_id="torso"),
            Prim(d=f"{move(147, ny + 1)} {line(157, ny + 1)} {line(162, ny + 26)} {line(151, ny + 27)} Z", fill="#3F695B", bone_id="torso"),
            Prim(d=f"{move(135, ny + 2)} {line(150, ny + 2)} {line(160, ny + 28)} {line(144, ny + 34)} Z", fill="#F0DBB8", bone_id="torso"),
            Prim(d=rounded_rect_d(90.5, wy + 5.6, 71.0, 3.6, 1.5), fill=TR_SH, opacity=0.20, bone_id="torso"),
            Prim(d=rounded_rect_d(90.0, wy, 71.5, 8.4, 3.6), fill=TR_BELT, bone_id="torso"),
            Prim(d=rounded_rect_d(149.0, wy - 1.2, 10.2, 11.0, 3.0), fill="#D8BA8E", bone_id="torso"),
            Prim(d=rounded_rect_d(134.0, wy + 19.0, 22.0, 5.4, 2.2), fill=TR_DK, opacity=0.68, bone_id="torso"),
            Prim(d=f"{move(85, hem_y - 3)} {quad(128, hem_y + 4, 167, hem_y - 3)} {line(167, hem_y + 1)} {quad(128, hem_y + 8, 85, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
            *_trench_sleeve_prof_near(ny, sy),
        ])
    coat_d = (
        f"{move(cx - 25.0, ny)} {cubic(cx - 38.0, ny + 6.0, cx - 40.0, wy - 10.0, cx - 39.0, wy + 4.0)} "
        f"{cubic(cx - 45.0, wy + 22.0, cx - 50.0, hem_y - 16.0, cx - 47.5, hem_y)} "
        f"{quad(cx, hem_y + 8.0, cx + 47.5, hem_y)} "
        f"{cubic(cx + 50.0, hem_y - 16.0, cx + 45.0, wy + 22.0, cx + 39.0, wy + 4.0)} "
        f"{cubic(cx + 40.0, wy - 10.0, cx + 38.0, ny + 6.0, cx + 25.0, ny)} Z"
    )
    return SpeciesFit(paths=[
        Prim(d=coat_d, grad=lin_grad(cx - 48, ny, cx + 48, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
        *_trench_sleeves_back(s, ny, sy),
        Prim(d=f"{move(cx - 37, ny + 22)} {quad(cx, ny + 38, cx + 37, ny + 22)} {line(cx + 35, ny + 27)} {quad(cx, ny + 43, cx - 35, ny + 27)} Z", fill=TR_SH, opacity=0.18, bone_id="torso"),
        Prim(d=f"{move(cx - 37, ny + 2)} {quad(cx, ny + 18, cx + 37, ny + 2)} {line(cx + 37, ny + 23)} {quad(cx, ny + 38, cx - 37, ny + 23)} Z", grad=lin_grad(cx - 37, ny + 2, cx + 37, ny + 36, "#F0DAB5", TR_MID), bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 1.5, hem_y - 34, 3.0, 35, 1.2), fill=TR_DK, opacity=0.55, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 38.5, wy + 5.8, 77.0, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 40.0, wy, 80.0, 8.8, 3.8), fill=TR_BELT, bone_id="torso"),
        Prim(d=f"{move(cx - 4.8, wy + 5.0)} {line(cx - 14.0, wy + 25.0)} {line(cx - 6.0, wy + 27.0)} {line(cx + 0.5, wy + 6.0)} Z", fill=TR_LO, bone_id="torso"),
        Prim(d=f"{move(cx + 4.8, wy + 5.0)} {line(cx + 14.5, wy + 25.0)} {line(cx + 6.5, wy + 27.0)} {line(cx - 0.5, wy + 6.0)} Z", fill=TR_DK, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 5.6, wy - 0.8, 11.2, 10.0, 3.4), fill="#C9A87C", bone_id="torso"),
        Prim(d=f"{move(cx - 33, ny + 8)} {quad(cx - 13, ny + 14, cx - 2, ny + 16)} {quad(cx - 16, ny + 18, cx - 33, ny + 13)} Z", fill=CREAM_HI, opacity=0.22, bone_id="torso"),
    ])


def bear_coffee_cup_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    if ang == "back":
        return SpeciesFit(hidden=True)
    sy = s.shoulder_y + 4.0
    cx, cy = (163.5, sy + 40.5) if ang == "prof" else (172.5, sy + 45.2)
    return SpeciesFit(paths=[
        Prim(d=f"{move(cx - 7.5, cy - 7.5)} {cubic(cx - 14.5, cy - 6.5, cx - 14.5, cy + 5.5, cx - 6.8, cy + 6.2)} {line(cx - 6.8, cy + 3.2)} {cubic(cx - 10.6, cy + 2.4, cx - 10.6, cy - 3.6, cx - 6.8, cy - 4.4)} Z", fill="#C9B79F", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 8.2, cy - 9.8, 16.4, 18.6, 4.2), grad=lin_grad(cx - 8, cy - 10, cx + 8, cy + 9, CREAM_HI, "#F5EADC", "#C9B79F"), bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 8.6, cy - 3.8, 17.2, 8.0, 1.6), fill="#DFAE62", bone_id="torso"),
        Prim(d=ellipse_d(cx, cy - 9.8, 8.2, 2.7), fill="#6B3F28", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 6.2, cy - 7.8, 2.8, 12.6, 1.2), fill=CREAM_HI, opacity=0.45, bone_id="torso"),
        Prim(d=ellipse_d(cx - 5.4, cy - 0.6, 5.0, 3.7), fill=BR_PAW_MID, bone_id="torso"),
        Prim(d=ellipse_d(cx + 0.8, cy + 1.9, 3.5, 2.3), fill=BR_PAW_HI, bone_id="torso"),
        Prim(d=ellipse_d(cx - 0.2, cy + 4.5, 2.9, 2.0), fill=BR_PAW_MID, bone_id="torso"),
        Prim(d=f"{move(cx - 2.0, cy - 14.5)} {quad(cx - 5.5, cy - 22.0, cx - 0.5, cy - 28.5)} {quad(cx - 2.0, cy - 21.5, cx + 1.0, cy - 14.5)} Z", fill=CREAM_HI, opacity=0.68, bone_id="torso"),
        Prim(d=f"{move(cx + 2.6, cy - 13.5)} {quad(cx + 6.2, cy - 19.0, cx + 3.0, cy - 24.5)} {quad(cx + 3.4, cy - 18.8, cx + 0.8, cy - 13.5)} Z", fill=CREAM_HI, opacity=0.46, bone_id="torso"),
    ])


def bear_front_trench_fit(s: SpeciesSpec) -> SpeciesFit:
    cx, ny, sy, wy, hem_y = 128.0, s.neck_y, s.shoulder_y + 4.0, s.waist_y - 3.0, 274.0
    coat_d = (
        f"{move(cx - 25, ny)} {cubic(cx - 38, ny + 6, cx - 41, wy - 10, cx - 40, wy + 4)} "
        f"{cubic(cx - 45, wy + 24, cx - 50, hem_y - 14, cx - 47, hem_y)} "
        f"{quad(cx, hem_y + 8, cx + 47, hem_y)} "
        f"{cubic(cx + 50, hem_y - 14, cx + 45, wy + 24, cx + 40, wy + 4)} "
        f"{cubic(cx + 41, wy - 10, cx + 38, ny + 6, cx + 25, ny)} Z"
    )
    sl_l = f"{move(cx - 28, ny + 4)} {cubic(cx - 46, ny + 10, cx - 57, sy + 24, cx - 56, sy + 47)} {line(cx - 40, sy + 48)} {cubic(cx - 39, sy + 30, cx - 34, sy + 18, cx - 28, ny + 4)} Z"
    sl_r = f"{move(cx + 28, ny + 4)} {cubic(cx + 47, ny + 10, cx + 61, sy + 20, cx + 62, sy + 41)} {line(cx + 46, sy + 45)} {cubic(cx + 44, sy + 28, cx + 36, sy + 18, cx + 28, ny + 4)} Z"
    return SpeciesFit(paths=[
        Prim(d=sl_l, grad=lin_grad(cx - 57, ny + 4, cx - 28, sy + 48, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=rounded_rect_d(cx - 57.5, sy + 42.0, 19.0, 8.0, 3.0), fill=TR_DK, bone_id="arm_l"),
        Prim(d=rounded_rect_d(cx - 56.0, sy + 39.2, 13.0, 3.8, 1.6), fill=TR_BELT, bone_id="arm_l"),
        *bear_paw_prims(cx - 48.0, sy + 53.5, bone_id="arm_l", facing="back", scale=0.94),
        Prim(d=sl_r, grad=lin_grad(cx + 28, ny + 4, cx + 62, sy + 45, TR_MID, TR_LO, TR_DK), bone_id="arm_r"),
        Prim(d=rounded_rect_d(cx + 44.5, sy + 37.0, 19.0, 8.0, 3.0), fill=TR_DK, bone_id="arm_r"),
        Prim(d=rounded_rect_d(cx + 46.0, sy + 34.2, 13.0, 3.8, 1.6), fill=TR_BELT, bone_id="arm_r"),
        *bear_paw_prims(cx + 54.5, sy + 48.0, bone_id="arm_r", facing="3q", scale=0.94),
        Prim(d=coat_d, grad=lin_grad(cx - 48, ny, cx + 48, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
        Prim(d=f"{move(cx - 22, ny)} {quad(cx, ny + 14, cx + 22, ny)} Z", fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 6.0, ny + 12, 12.0, hem_y - ny - 9, 2.0), fill="#3F695B", bone_id="torso"),
        Prim(d=f"{move(cx - 22, ny + 1)} {line(cx - 12, ny + 30)} {line(cx - 4.5, ny + 35)} {line(cx - 4.5, ny + 11)} Z", fill="#F0DBB8", bone_id="torso"),
        Prim(d=f"{move(cx + 22, ny + 1)} {line(cx + 12, ny + 30)} {line(cx + 4.5, ny + 35)} {line(cx + 4.5, ny + 11)} Z", fill="#D6B98C", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 39.0, wy + 5.8, 78.0, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 40.0, wy, 80.0, 8.8, 3.8), fill=TR_BELT, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 6.2, wy - 1.4, 12.4, 11.6, 3.2), fill="#D8BA8E", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 3.2, wy + 1.4, 6.4, 6.0, 1.4), fill=TR_BELT, bone_id="torso"),
        Prim(d=" ".join(ellipse_d(bx, by, 2.7, 2.7) for bx in (cx - 15.0, cx + 15.0) for by in (wy + 17.5, wy + 33.5)), fill=HORN_DK, bone_id="torso"),
        Prim(d=" ".join(ellipse_d(bx - 0.7, by - 0.7, 0.9, 0.85) for bx in (cx - 15.0, cx + 15.0) for by in (wy + 17.5, wy + 33.5)), fill=HORN_HI, bone_id="torso"),
        Prim(d=f"{move(cx - 46, hem_y - 3)} {quad(cx, hem_y + 4, cx + 46, hem_y - 3)} {line(cx + 46, hem_y + 1)} {quad(cx, hem_y + 9, cx - 46, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
    ])


def bear_beret_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    """True 3D full-width Parisian beret tailored for #06 Grizzly Bear's broad dome!"""
    cx = 128.0
    if ang == "front":
        band_d = f"{move(cx - 34.0, 77.5)} {quad(cx, 70.0, cx + 34.0, 73.5)} {line(cx + 33.0, 79.0)} {quad(cx, 75.8, cx - 33.0, 82.6)} Z"
        sh_d = f"{move(cx - 33.0, 82.6)} {quad(cx, 75.8, cx + 33.0, 79.0)} {quad(cx, 79.6, cx - 33.0, 86.0)} Z"
        dome_d = (
            f"{move(cx - 35.0, 77.5)} {cubic(cx - 46.0, 64.0, cx - 28.0, 49.0, cx + 2.0, 49.5)} "
            f"{cubic(cx + 31.0, 50.0, cx + 47.0, 60.5, cx + 35.0, 73.5)} {quad(cx, 70.0, cx - 35.0, 77.5)} Z"
        )
        hi_d = f"{move(cx - 30.0, 68.0)} {cubic(cx - 24.0, 55.5, cx - 2.0, 52.8, cx + 18.0, 56.5)} {cubic(cx, 57.5, cx - 16.0, 60.8, cx - 24.5, 69.2)} Z"
        fold_d = f"{move(cx + 11.0, 65.5)} {quad(cx + 27.0, 64.5, cx + 35.5, 69.5)} {quad(cx + 24.0, 70.5, cx + 11.0, 65.5)} Z"
        stem_d = f"{move(cx + 1.5, 50.0)} {quad(cx + 5.0, 43.0, cx + 10.6, 43.8)} {quad(cx + 11.2, 46.0, cx + 8.8, 46.6)} {quad(cx + 5.8, 46.2, cx + 4.5, 50.6)} Z"
        return SpeciesFit(z_offset=-88, paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.22),
            Prim(d=dome_d, grad=lin_grad(cx - 42, 49, cx + 42, 79, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=fold_d, fill="accent_primary:-0.30", opacity=0.32),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.30),
            Prim(d=band_d, grad=lin_grad(cx - 34, 70, cx + 34, 83, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])
    if ang == "3q":
        band_d = f"{move(92.0, 77.0)} {quad(129.0, 69.8, 163.0, 75.2)} {line(161.5, 80.4)} {quad(129.0, 75.4, 93.0, 82.2)} Z"
        sh_d = f"{move(93.0, 82.2)} {quad(129.0, 75.4, 161.5, 80.4)} {quad(129.0, 79.4, 93.0, 85.4)} Z"
        dome_d = (
            f"{move(91.0, 77.0)} {cubic(77.0, 66.0, 89.0, 49.0, 123.0, 49.5)} "
            f"{cubic(153.0, 50.0, 173.0, 60.5, 163.5, 75.2)} {quad(129.0, 69.8, 91.0, 77.0)} Z"
        )
        hi_d = f"{move(91.0, 66.5)} {cubic(100.0, 55.0, 126.0, 53.2, 146.0, 57.8)} {cubic(125.0, 58.0, 108.0, 61.0, 97.0, 68.2)} Z"
        fold_d = f"{move(87.0, 69.0)} {quad(105.0, 71.0, 120.0, 67.8)} {quad(104.0, 74.2, 87.0, 72.0)} Z"
        stem_d = f"{move(121.0, 50.0)} {quad(118.2, 43.0, 113.0, 43.8)} {quad(112.8, 46.0, 115.2, 46.4)} {quad(117.8, 46.2, 119.2, 50.8)} Z"
        return SpeciesFit(z_offset=-88, paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.26),
            Prim(d=dome_d, grad=lin_grad(80, 49, 170, 80, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=fold_d, fill="accent_primary:-0.30", opacity=0.30),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.30),
            Prim(d=band_d, grad=lin_grad(92, 70, 163, 82, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])
    if ang == "prof":
        band_d = f"{move(89.0, 77.0)} {quad(125.0, 70.0, 160.5, 75.4)} {line(159.0, 80.4)} {quad(125.0, 75.6, 90.0, 82.0)} Z"
        sh_d = f"{move(90.0, 82.0)} {quad(125.0, 75.6, 159.0, 80.4)} {quad(125.0, 79.8, 90.0, 85.0)} Z"
        dome_d = (
            f"{move(88.0, 77.0)} {cubic(74.0, 70.8, 84.0, 50.5, 120.0, 50.0)} "
            f"{cubic(150.0, 49.5, 170.0, 61.0, 161.0, 75.4)} {quad(125.0, 70.0, 88.0, 77.0)} Z"
        )
        hi_d = f"{move(90.0, 67.0)} {cubic(99.0, 55.5, 124.0, 54.0, 144.0, 58.8)} {cubic(123.0, 59.0, 105.0, 61.5, 95.0, 68.5)} Z"
        stem_d = f"{move(114.5, 50.5)} {quad(110.5, 43.6, 105.2, 44.8)} {quad(105.2, 47.0, 107.8, 47.4)} {quad(111.5, 47.0, 112.8, 51.2)} Z"
        return SpeciesFit(z_offset=-88, paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.26),
            Prim(d=dome_d, grad=lin_grad(76, 50, 168, 80, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.30),
            Prim(d=band_d, grad=lin_grad(89, 70, 160, 82, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])
    sh_d = f"{move(cx - 35.0, 82.0)} {quad(cx, 76.0, cx + 35.0, 80.2)} {quad(cx, 81.2, cx - 35.0, 86.0)} Z"
    band_d = f"{move(cx - 35.5, 77.0)} {quad(cx, 70.6, cx + 35.5, 74.8)} {line(cx + 34.8, 80.4)} {quad(cx, 76.4, cx - 34.8, 82.4)} Z"
    dome_d = (
        f"{move(cx - 36.5, 77.0)} {cubic(cx - 47.0, 63.0, cx - 29.0, 48.5, cx + 2.0, 49.0)} "
        f"{cubic(cx + 31.0, 49.5, cx + 48.0, 60.5, cx + 36.5, 74.8)} {quad(cx, 70.6, cx - 36.5, 77.0)} Z"
    )
    hi_d = f"{move(cx - 30.0, 67.0)} {cubic(cx - 24.0, 54.8, cx - 2.0, 52.2, cx + 17.0, 56.0)} {cubic(cx, 57.0, cx - 16.0, 60.0, cx - 25.0, 68.2)} Z"
    fold_d = f"{move(cx + 10.0, 65.0)} {quad(cx + 27.0, 64.0, cx + 36.0, 68.8)} {quad(cx + 23.0, 69.8, cx + 10.0, 65.0)} Z"
    stem_d = f"{move(cx - 1.5, 49.5)} {quad(cx - 4.8, 42.8, cx - 10.2, 43.6)} {quad(cx - 10.8, 45.8, cx - 8.6, 46.4)} {quad(cx - 5.6, 46.0, cx - 4.5, 50.2)} Z"
    return SpeciesFit(z_offset=0, paths=[
        Prim(d=sh_d, fill="#2E1C28", opacity=0.26),
        Prim(d=dome_d, grad=lin_grad(cx - 44, 49, cx + 44, 79, "accent_primary:+0.22", "accent_primary:-0.04", "accent_primary:-0.28")),
        Prim(d=fold_d, fill="accent_primary:-0.30", opacity=0.28),
        Prim(d=hi_d, fill=CREAM_HI, opacity=0.22),
        Prim(d=band_d, grad=lin_grad(cx - 35, 70, cx + 35, 82, "accent_primary:-0.18", "accent_primary:-0.36")),
        Prim(d=stem_d, fill="accent_primary:-0.36"),
    ])
