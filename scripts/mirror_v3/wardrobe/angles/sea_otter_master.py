"""Gold-standard Mobbin-grounded multi-angle fits & bare anatomy for #07 Sea Otter.

- Sleek playful warm-walnut otter silhouette with creamy wheat belly & broad rudder tail
- Outward-flared arms with waist air gap (FRONT/BACK) & bent arms (3/4 R/PROFILE)
- Tailored A-line trench coat (slate-teal placket) + cuff straps + dark webbed otter paws + mug
- True 3D-coherent Parisian wool beret hugging crown with tiny low side ears across all 4 angles
- Exact GROUND_Y=318.0 dead-flat soles (bare feet + hiking boots), zero strokes (0)
"""

from __future__ import annotations

from ...geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d
from ...schema import CREAM_HI, Prim, SpeciesFit, lin_grad
from ...species_registry import SpeciesSpec

OT_HI = "#906851"
OT_MID = "#75513E"
OT_LO = "#4E3326"
OT_BELLY_HI = "#FAF0E2"
OT_BELLY_LO = "#D9C4AE"

OT_PAW_HI = "#624334"
OT_PAW_MID = "#483025"
OT_PAW_LO = "#2E1E17"
OT_PAW_FAR = "#37241C"

TR_HI = "#EAD3AD"
TR_MID = "#CFAF83"
TR_LO = "#A38155"
TR_DK = "#7A5B37"
TR_BELT = "#B38E60"
TR_SH = "#332320"
HORN_DK = "#4A2E26"
HORN_HI = "#9C7458"


def otter_paw_prims(
    px: float, py: float, *, bone_id: str, facing: str = "3q", far: bool = False, scale: float = 1.0,
) -> list[Prim]:
    hi = OT_PAW_FAR if far else OT_PAW_HI
    mid = OT_PAW_FAR if far else OT_PAW_MID
    lo = "#21140F" if far else OT_PAW_LO
    s = scale
    if facing == "back":
        d = (
            f"{move(px - 7.0 * s, py - 3.8 * s)} "
            f"{cubic(px - 9.4 * s, py + 1.8 * s, px - 8.4 * s, py + 8.6 * s, px - 1.8 * s, py + 10.2 * s)} "
            f"{cubic(px + 2.6 * s, py + 10.8 * s, px + 8.4 * s, py + 8.8 * s, px + 8.2 * s, py + 1.8 * s)} "
            f"{cubic(px + 8.2 * s, py - 1.6 * s, px + 5.8 * s, py - 4.2 * s, px + 5.2 * s, py - 4.2 * s)} Z"
        )
        return [
            Prim(d=d, grad=lin_grad(px - 8 * s, py - 4 * s, px + 8 * s, py + 10 * s, hi, mid, lo), bone_id=bone_id),
            Prim(d=ellipse_d(px - 2.0 * s, py + 1.4 * s, 2.8 * s, 3.6 * s), fill=CREAM_HI, opacity=0.09 if far else 0.14, bone_id=bone_id),
        ]
    d = (
        f"{move(px - 6.6 * s, py - 4.2 * s)} "
        f"{cubic(px - 9.0 * s, py + 2.0 * s, px - 5.8 * s, py + 9.2 * s, px + 1.6 * s, py + 10.2 * s)} "
        f"{cubic(px + 7.6 * s, py + 10.6 * s, px + 10.2 * s, py + 6.2 * s, px + 9.6 * s, py + 1.6 * s)} "
        f"{cubic(px + 12.2 * s, py + 0.4 * s, px + 11.4 * s, py - 4.0 * s, px + 7.2 * s, py - 3.6 * s)} "
        f"{line(px + 5.8 * s, py - 4.2 * s)} Z"
    )
    return [
        Prim(d=d, grad=lin_grad(px - 8 * s, py - 4 * s, px + 11 * s, py + 10 * s, hi, mid, lo), bone_id=bone_id),
        Prim(d=ellipse_d(px - 1.2 * s, py + 1.6 * s, 3.2 * s, 3.8 * s), fill=CREAM_HI, opacity=0.10 if far else 0.16, bone_id=bone_id),
        Prim(d=ellipse_d(px + 4.4 * s, py + 7.4 * s, 0.9 * s, 2.2 * s), fill="#1D110C", opacity=0.55, bone_id=bone_id),
    ]


def otter_bare_torso(s: SpeciesSpec, ang: str) -> list[Prim]:
    cx, ny, wy, cy = 128.0, s.neck_y, s.waist_y, s.crotch_y + 6.0
    if ang == "prof":
        body = (
            f"{move(113, ny)} {cubic(97, ny + 13, 92, wy - 3, 98, cy - 11)} "
            f"{cubic(102, cy + 7, 136, cy + 9, 154, cy - 10)} "
            f"{cubic(164, wy + 8, 159, ny + 18, 143, ny)} Z"
        )
        belly = f"{move(134, ny + 4)} {cubic(154, ny + 16, 162, wy, 153, cy - 12)} {cubic(145, cy - 5, 136, wy + 9, 134, ny + 4)} Z"
        return [
            Prim(d=body, grad=lin_grad(94, ny, 162, cy, OT_HI, OT_MID, OT_LO)),
            Prim(d=belly, grad=lin_grad(134, ny + 4, 160, cy - 10, OT_BELLY_HI, OT_BELLY_LO)),
            Prim(d=f"{move(113, ny)} {quad(128, ny + 13, 143, ny)} Z", fill=TR_SH, opacity=0.24),
        ]
    if ang == "3q":
        body = (
            f"{move(cx - 19, ny)} {cubic(cx - 34, ny + 11, cx - 39, wy + 2, cx - 35, cy - 9)} "
            f"{cubic(cx - 30, cy + 8, cx + 28, cy + 9, cx + 35, cy - 9)} "
            f"{cubic(cx + 40, wy + 2, cx + 34, ny + 13, cx + 19, ny)} Z"
        )
        belly = (
            f"{move(cx - 4, ny + 4)} {cubic(cx + 19, ny + 12, cx + 30, wy + 6, cx + 23, cy - 9)} "
            f"{cubic(cx + 10, cy + 2, cx - 9, cy - 2, cx - 12, wy + 2)} {cubic(cx - 13, ny + 20, cx - 9, ny + 10, cx - 4, ny + 4)} Z"
        )
        return [
            Prim(d=body, grad=lin_grad(cx - 38, ny, cx + 38, cy, OT_HI, OT_MID, OT_LO)),
            Prim(d=belly, grad=lin_grad(cx - 10, ny + 4, cx + 26, cy - 5, OT_BELLY_HI, OT_BELLY_LO)),
            Prim(d=f"{move(cx - 18, ny)} {quad(cx + 3, ny + 14, cx + 19, ny)} Z", fill=TR_SH, opacity=0.24),
        ]
    body = (
        f"{move(cx - 20, ny)} {cubic(cx - 34, ny + 12, cx - 40, wy + 5, cx - 36, cy - 9)} "
        f"{cubic(cx - 31, cy + 8, cx + 31, cy + 8, cx + 36, cy - 9)} "
        f"{cubic(cx + 40, wy + 5, cx + 34, ny + 12, cx + 20, ny)} Z"
    )
    prims = [Prim(d=body, grad=lin_grad(cx - 38, ny, cx + 38, cy, OT_HI, OT_MID, OT_LO))]
    if ang == "front":
        prims.append(Prim(
            d=f"{move(cx - 15, ny + 4)} {cubic(cx - 25, ny + 22, cx - 25, cy - 16, cx, cy - 2)} {cubic(cx + 25, cy - 16, cx + 25, ny + 22, cx + 15, ny + 4)} Z",
            grad=lin_grad(cx - 21, ny + 4, cx + 21, cy - 2, OT_BELLY_HI, OT_BELLY_LO),
        ))
    else:
        prims.append(Prim(d=ellipse_d(cx - 11, wy - 6, 13, 22), fill=OT_HI, opacity=0.24))
    prims.append(Prim(d=f"{move(cx - 20, ny)} {quad(cx, ny + 13, cx + 20, ny)} Z", fill=TR_SH, opacity=0.22))
    return prims


def otter_bare_legs_and_feet(s: SpeciesSpec, ang: str) -> list[Prim]:
    cx = 128.0
    if ang == "3q":
        pairs = ((114.0, 318.0, True), (142.0, 318.0, False))
        hw_top, hw_bot = 9.4, 7.6
    elif ang == "prof":
        pairs = ((124.0, 318.0, True), (130.0, 318.0, False))
        hw_top, hw_bot = 9.2, 7.5
    else:
        pairs = ((cx - 15.0, 318.0, False), (cx + 15.0, 318.0, False))
        hw_top, hw_bot = 10.6, 8.2
    out: list[Prim] = []
    for lx, sy, is_far in pairs:
        f_hi = OT_LO if is_far else OT_HI
        f_mid = OT_LO if is_far else OT_MID
        ft = OT_PAW_FAR if is_far else OT_PAW_MID
        leg_d = (
            f"{move(lx - hw_top, 242)} {cubic(lx - hw_top - 0.5, 268, lx - hw_bot - 1.0, 290, lx - hw_bot, sy - 8)} "
            f"{line(lx + hw_bot, sy - 8)} {cubic(lx + hw_bot + 1.0, 290, lx + hw_top + 0.5, 268, lx + hw_top, 242)} Z"
        )
        out.append(Prim(d=leg_d, grad=lin_grad(lx - hw_top, 242, lx + hw_top, sy - 8, f_hi, f_mid, OT_LO), bone_id="hips"))
        if ang in ("3q", "prof"):
            ft_d = f"{move(lx - 6.2, sy)} {line(lx - 5.6, sy - 10.6)} {cubic(lx + 0.5, sy - 12.6, lx + 15.0, sy - 9.6, lx + 16.2, sy)} Z"
            out.append(Prim(d=ft_d, fill=ft, bone_id="hips"))
            out.append(Prim(d=rounded_rect_d(lx - 6.2, sy - 2.2, 22.4, 2.2, 1.0), fill="#1D110C", opacity=0.46, bone_id="hips"))
        else:
            out.append(Prim(d=rounded_rect_d(lx - 10.2, sy - 11.0, 20.4, 11.0, 5.2), fill=ft, bone_id="hips"))
    return out


def otter_bare_arms(s: SpeciesSpec, ang: str) -> list[Prim]:
    ny, sy = s.neck_y, s.shoulder_y + 4.0
    if ang == "3q":
        far = [
            Prim(d=f"{move(148, ny + 8)} {cubic(163, ny + 14, 172, sy + 26, 171, sy + 43)} {line(157, sy + 45)} {cubic(156, sy + 29, 152, sy + 18, 148, ny + 8)} Z", fill=OT_LO, bone_id="arm_r"),
            *otter_paw_prims(164.5, sy + 46.5, bone_id="arm_r", facing="3q", far=True, scale=0.86),
        ]
        near = [
            Prim(d=f"{move(107, ny + 7)} {cubic(89, ny + 12, 78, sy + 26, 81, sy + 43)} {cubic(83, sy + 52, 90, sy + 57, 99, sy + 59)} {line(115, sy + 55)} {cubic(107, sy + 43, 105, sy + 30, 107, ny + 7)} Z", grad=lin_grad(80, ny + 7, 115, sy + 59, OT_HI, OT_MID, OT_LO), bone_id="arm_l"),
            *otter_paw_prims(106.5, sy + 60.0, bone_id="arm_l", facing="3q", scale=0.94),
        ]
        return far + near
    if ang == "prof":
        return [
            Prim(d=f"{move(117, ny + 8)} {cubic(102, ny + 13, 96, sy + 26, 102, sy + 42)} {cubic(108, sy + 52, 126, sy + 56, 146, sy + 52)} {line(145, sy + 37)} {cubic(131, sy + 37, 126, sy + 31, 127, ny + 16)} Z", grad=lin_grad(98, ny + 8, 146, sy + 54, OT_HI, OT_MID, OT_LO), bone_id="arm_l"),
            *otter_paw_prims(152.0, sy + 44.0, bone_id="arm_l", facing="3q", scale=0.92),
        ]
    out: list[Prim] = []
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        sx = 128.0 + side * 24.0
        wx = 128.0 + side * 44.5
        wy = sy + 46.0
        d = f"{move(sx, ny + 7)} {cubic(sx + side * 15, ny + 11, wx + side * 6, sy + 21, wx + side * 6, wy)} {line(wx - side * 8, wy)} {cubic(wx - side * 6, sy + 27, sx - side * 2, sy + 18, sx, ny + 7)} Z"
        out.append(Prim(d=d, grad=lin_grad(sx - 8, ny + 7, wx + 8, wy, OT_HI if side < 0 else OT_MID, OT_MID, OT_LO), bone_id=bid))
        out.extend(otter_paw_prims(wx - side * 1.0, wy + 4.5, bone_id=bid, facing="back" if ang == "back" else "3q", scale=0.90))
    return out


def _trench_sleeve_3q_near(ny: float, sy: float) -> list[Prim]:
    cast_sh = f"{move(90.0, ny + 14.0)} {cubic(84.0, sy + 20.0, 88.0, sy + 44.0, 101.0, sy + 64.0)} {line(124.0, sy + 61.0)} {cubic(117.0, sy + 44.0, 117.0, sy + 22.0, 115.0, ny + 16.0)} Z"
    sleeve_d = (
        f"{move(107.0, ny + 3.0)} {cubic(89.0, ny + 7.0, 78.5, sy + 20.0, 81.0, sy + 38.0)} "
        f"{cubic(83.0, sy + 50.0, 90.0, sy + 57.0, 99.5, sy + 61.5)} {line(119.5, sy + 57.5)} "
        f"{cubic(114.0, sy + 45.0, 112.0, sy + 32.0, 111.5, sy + 20.0)} {cubic(111.0, ny + 14.0, 111.5, ny + 6.0, 107.0, ny + 3.0)} Z"
    )
    hi_plane = f"{move(102.5, ny + 7.0)} {cubic(90.0, ny + 10.0, 82.5, sy + 22.0, 84.5, sy + 38.0)} {quad(88.0, sy + 50.0, 93.5, sy + 53.0)} {cubic(90.5, sy + 38.0, 93.0, sy + 22.0, 102.5, ny + 7.0)} Z"
    fold = f"{move(100.5, sy + 27.5)} {quad(111.0, sy + 31.0, 112.5, sy + 34.5)} {quad(105.0, sy + 33.5, 100.5, sy + 27.5)} Z"
    return [
        Prim(d=cast_sh, fill=TR_SH, opacity=0.22, bone_id="arm_l"),
        Prim(d=sleeve_d, grad=lin_grad(80.0, ny + 4.0, 120.0, sy + 60.0, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=hi_plane, fill=CREAM_HI, opacity=0.24, bone_id="arm_l"),
        Prim(d=fold, fill=TR_DK, opacity=0.38, bone_id="arm_l"),
        Prim(d=rounded_rect_d(97.8, sy + 50.8, 22.2, 9.2, 3.6), grad=lin_grad(97.8, sy + 50.8, 120.0, sy + 60.0, TR_MID, TR_LO, TR_DK), bone_id="arm_l"),
        Prim(d=rounded_rect_d(96.8, sy + 48.0, 16.8, 4.4, 2.0), fill=TR_BELT, bone_id="arm_l"),
        Prim(d=ellipse_d(110.8, sy + 50.2, 2.1, 2.1), fill=HORN_DK, bone_id="arm_l"),
        Prim(d=ellipse_d(110.2, sy + 49.6, 0.75, 0.7), fill=HORN_HI, bone_id="arm_l"),
        Prim(d=ellipse_d(110.8, sy + 65.5, 9.8, 7.6), fill=TR_SH, opacity=0.20, bone_id="arm_l"),
        *otter_paw_prims(109.2, sy + 62.5, bone_id="arm_l", facing="3q", scale=0.96),
    ]


def _trench_sleeve_3q_far(ny: float, sy: float) -> list[Prim]:
    far_sl = f"{move(148.0, ny + 6.0)} {cubic(163.0, ny + 13.0, 174.0, sy + 21.0, 175.0, sy + 35.0)} {quad(175.5, sy + 44.0, 170.5, sy + 49.0)} {line(156.5, sy + 47.0)} {cubic(155.5, sy + 32.0, 151.5, sy + 18.0, 148.0, ny + 6.0)} Z"
    return [
        Prim(d=far_sl, grad=lin_grad(150.0, ny + 6.0, 175.0, sy + 49.0, TR_MID, TR_LO, "#684B2C"), bone_id="arm_r"),
        Prim(d=rounded_rect_d(156.2, sy + 42.0, 16.8, 7.2, 3.0), fill="#5E4326", bone_id="arm_r"),
        Prim(d=rounded_rect_d(157.5, sy + 39.2, 12.6, 3.6, 1.6), fill=TR_BELT, bone_id="arm_r"),
        *otter_paw_prims(165.5, sy + 50.5, bone_id="arm_r", facing="3q", far=True, scale=0.86),
    ]


def _trench_sleeve_prof_near(ny: float, sy: float) -> list[Prim]:
    cast_sh = f"{move(112.0, ny + 12.0)} {cubic(102.0, sy + 19.0, 107.0, sy + 42.0, 128.0, sy + 57.0)} {line(159.0, sy + 54.0)} {cubic(145.0, sy + 39.0, 136.0, sy + 22.0, 132.0, ny + 14.0)} Z"
    sleeve_d = (
        f"{move(117.0, ny + 4.5)} {cubic(101.0, ny + 8.5, 95.5, sy + 22.0, 101.5, sy + 38.0)} "
        f"{cubic(106.0, sy + 50.0, 124.0, sy + 56.0, 147.0, sy + 53.5)} {line(146.5, sy + 37.0)} "
        f"{cubic(132.0, sy + 36.0, 127.0, sy + 30.0, 128.0, sy + 18.0)} {cubic(129.0, ny + 11.0, 125.5, ny + 5.5, 117.0, ny + 4.5)} Z"
    )
    hi_plane = f"{move(115.0, ny + 7.5)} {cubic(104.0, ny + 11.0, 100.0, sy + 24.0, 105.0, sy + 37.0)} {quad(109.0, sy + 43.5, 115.5, sy + 42.0)} {cubic(110.5, sy + 30.0, 111.5, sy + 16.0, 115.0, ny + 7.5)} Z"
    fold = f"{move(116.5, sy + 30.0)} {quad(126.0, sy + 34.5, 130.5, sy + 38.5)} {quad(120.5, sy + 38.0, 116.5, sy + 30.0)} Z"
    return [
        Prim(d=cast_sh, fill=TR_SH, opacity=0.22, bone_id="arm_l"),
        Prim(d=sleeve_d, grad=lin_grad(98.0, ny + 4.5, 148.0, sy + 55.0, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=hi_plane, fill=CREAM_HI, opacity=0.24, bone_id="arm_l"),
        Prim(d=fold, fill=TR_DK, opacity=0.40, bone_id="arm_l"),
        Prim(d=rounded_rect_d(141.0, sy + 35.8, 9.4, 20.4, 3.6), grad=lin_grad(141.0, sy + 35.8, 150.5, sy + 56.0, TR_MID, TR_LO, TR_DK), bone_id="arm_l"),
        Prim(d=rounded_rect_d(136.4, sy + 37.2, 4.6, 16.2, 1.8), fill=TR_BELT, bone_id="arm_l"),
        Prim(d=ellipse_d(138.8, sy + 47.8, 2.0, 2.0), fill=HORN_DK, bone_id="arm_l"),
        Prim(d=ellipse_d(138.2, sy + 47.2, 0.7, 0.65), fill=HORN_HI, bone_id="arm_l"),
        *otter_paw_prims(154.5, sy + 44.0, bone_id="arm_l", facing="3q", scale=0.94),
    ]


def _trench_sleeves_back(s: SpeciesSpec, ny: float, sy: float) -> list[Prim]:
    out: list[Prim] = []
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        sx = 128.0 + side * 25.0
        wx = 128.0 + side * 45.0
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
            *otter_paw_prims(wx, wy + 5.0, bone_id=bid, facing="back", scale=0.90),
        ])
    return out


def otter_trench_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    cx, ny, sy, wy, hem_y = 128.0, s.neck_y + (1.0 if ang != "back" else 0.0), s.shoulder_y + 4.0, s.waist_y - 3.0, 274.0
    if ang == "3q":
        coat_d = (
            f"{move(cx - 19.5, ny + 1.2)} {cubic(cx - 32.0, ny + 5.5, cx - 35.0, wy - 10.0, cx - 34.0, wy + 3.5)} "
            f"{cubic(cx - 39.0, wy + 22.0, cx - 45.0, hem_y - 14.0, cx - 43.0, hem_y)} "
            f"{quad(cx + 6.0, hem_y + 9.0, cx + 41.5, hem_y - 1.5)} "
            f"{cubic(cx + 45.0, hem_y - 22.0, cx + 39.0, wy + 18.0, cx + 34.0, wy + 2.0)} "
            f"{cubic(cx + 36.0, wy - 14.0, cx + 30.0, ny + 6.0, cx + 18.0, ny + 1.2)} Z"
        )
        right_sh = f"{move(cx + 19.5, ny + 16.0)} {cubic(cx + 32.0, wy - 8.0, cx + 39.0, hem_y - 24.0, cx + 40.0, hem_y - 2.0)} {line(cx + 25.0, hem_y + 3.0)} {cubic(cx + 25.0, hem_y - 26.0, cx + 21.0, wy + 4.0, cx + 19.5, ny + 16.0)} Z"
        return SpeciesFit(paths=[
            *_trench_sleeve_3q_far(ny, sy),
            Prim(d=coat_d, grad=lin_grad(cx - 44, ny, cx + 44, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
            Prim(d=right_sh, fill=TR_SH, opacity=0.16, bone_id="torso"),
            Prim(d=f"{move(cx - 18, ny)} {quad(cx + 4, ny + 15, cx + 19, ny)} Z", fill=TR_SH, opacity=0.22, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 4.0, ny + 10.0, 11.8, hem_y - ny - 7.0, 2.0), fill="#4B6F7E", bone_id="torso"),
            Prim(d=f"{move(cx - 11, ny + 2)} {line(cx - 2, ny + 28)} {line(cx + 5.5, ny + 34)} {line(cx + 5.5, ny + 11)} Z", fill="#F0DBB8", bone_id="torso"),
            Prim(d=f"{move(cx + 20, ny + 2)} {line(cx + 21, ny + 28)} {line(cx + 15, ny + 34)} {line(cx + 15, ny + 11)} Z", fill="#D6B98C", bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 33.5, wy + 5.8, 67.5, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 34.5, wy, 69.5, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 3.0, wy - 1.4, 11.2, 11.4, 3.2), fill="#D8BA8E", bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 5.8, wy + 1.4, 5.8, 5.8, 1.4), fill=TR_BELT, bone_id="torso"),
            Prim(d=" ".join(ellipse_d(bx, by, 2.6, 2.6) for bx in (cx - 1.5, cx + 20.5) for by in (wy + 17.5, wy + 33.5)), fill=HORN_DK, bone_id="torso"),
            Prim(d=" ".join(ellipse_d(bx - 0.7, by - 0.7, 0.9, 0.85) for bx in (cx - 1.5, cx + 20.5) for by in (wy + 17.5, wy + 33.5)), fill=HORN_HI, bone_id="torso"),
            Prim(d=f"{move(cx - 42, hem_y - 3)} {quad(cx + 4, hem_y + 4, cx + 40, hem_y - 3)} {line(cx + 40, hem_y + 1)} {quad(cx + 4, hem_y + 9, cx - 42, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
            *_trench_sleeve_3q_near(ny, sy),
        ])
    if ang == "prof":
        coat_d = (
            f"{move(112.0, ny + 1.2)} {cubic(95.0, ny + 6.5, 92.0, wy - 8.0, 96.0, wy + 4.0)} "
            f"{cubic(88.0, wy + 24.0, 84.0, hem_y - 14.0, 88.0, hem_y)} "
            f"{quad(128.0, hem_y + 8.0, 165.5, hem_y - 1.0)} "
            f"{cubic(169.0, hem_y - 20.0, 165.0, wy + 18.0, 158.0, wy + 2.0)} "
            f"{cubic(161.0, wy - 16.0, 155.0, ny + 14.0, 142.0, ny + 1.2)} Z"
        )
        return SpeciesFit(paths=[
            Prim(d=coat_d, grad=lin_grad(86.0, ny, 168.0, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
            Prim(d=f"{move(112, ny)} {quad(128, ny + 14, 143, ny)} Z", fill=TR_SH, opacity=0.22, bone_id="torso"),
            Prim(d=f"{move(144, ny + 1)} {line(154, ny + 1)} {line(159, ny + 26)} {line(148, ny + 27)} Z", fill="#4B6F7E", bone_id="torso"),
            Prim(d=f"{move(133, ny + 2)} {line(147, ny + 2)} {line(157, ny + 28)} {line(141, ny + 34)} Z", fill="#F0DBB8", bone_id="torso"),
            Prim(d=rounded_rect_d(94.5, wy + 5.6, 63.0, 3.6, 1.5), fill=TR_SH, opacity=0.20, bone_id="torso"),
            Prim(d=rounded_rect_d(94.0, wy, 63.5, 8.4, 3.6), fill=TR_BELT, bone_id="torso"),
            Prim(d=rounded_rect_d(146.0, wy - 1.2, 10.0, 10.8, 3.0), fill="#D8BA8E", bone_id="torso"),
            Prim(d=rounded_rect_d(131.0, wy + 19.0, 21.5, 5.4, 2.2), fill=TR_DK, opacity=0.68, bone_id="torso"),
            Prim(d=f"{move(88, hem_y - 3)} {quad(128, hem_y + 4, 164, hem_y - 3)} {line(164, hem_y + 1)} {quad(128, hem_y + 8, 88, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
            *_trench_sleeve_prof_near(ny, sy),
        ])
    coat_d = (
        f"{move(cx - 21.0, ny)} {cubic(cx - 33.0, ny + 5.5, cx - 35.0, wy - 10.0, cx - 34.0, wy + 4.0)} "
        f"{cubic(cx - 40.0, wy + 22.0, cx - 45.0, hem_y - 16.0, cx - 42.5, hem_y)} "
        f"{quad(cx, hem_y + 8.0, cx + 42.5, hem_y)} "
        f"{cubic(cx + 45.0, hem_y - 16.0, cx + 40.0, wy + 22.0, cx + 34.0, wy + 4.0)} "
        f"{cubic(cx + 35.0, wy - 10.0, cx + 33.0, ny + 5.5, cx + 21.0, ny)} Z"
    )
    return SpeciesFit(paths=[
        Prim(d=coat_d, grad=lin_grad(cx - 43, ny, cx + 43, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
        *_trench_sleeves_back(s, ny, sy),
        Prim(d=f"{move(cx - 32, ny + 22)} {quad(cx, ny + 38, cx + 32, ny + 22)} {line(cx + 30, ny + 27)} {quad(cx, ny + 42, cx - 30, ny + 27)} Z", fill=TR_SH, opacity=0.18, bone_id="torso"),
        Prim(d=f"{move(cx - 32, ny + 2)} {quad(cx, ny + 18, cx + 32, ny + 2)} {line(cx + 32, ny + 23)} {quad(cx, ny + 37, cx - 32, ny + 23)} Z", grad=lin_grad(cx - 32, ny + 2, cx + 32, ny + 36, "#F0DAB5", TR_MID), bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 1.4, hem_y - 34, 2.8, 35, 1.2), fill=TR_DK, opacity=0.55, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 33.5, wy + 5.8, 67.0, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 35.0, wy, 70.0, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
        Prim(d=f"{move(cx - 4.6, wy + 5.0)} {line(cx - 13.5, wy + 24.5)} {line(cx - 5.8, wy + 26.5)} {line(cx + 0.5, wy + 6.0)} Z", fill=TR_LO, bone_id="torso"),
        Prim(d=f"{move(cx + 4.6, wy + 5.0)} {line(cx + 14.0, wy + 24.5)} {line(cx + 6.2, wy + 26.5)} {line(cx - 0.5, wy + 6.0)} Z", fill=TR_DK, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 5.4, wy - 0.8, 10.8, 9.8, 3.4), fill="#C9A87C", bone_id="torso"),
        Prim(d=f"{move(cx - 29, ny + 8)} {quad(cx - 12, ny + 14, cx - 2, ny + 16)} {quad(cx - 14, ny + 18, cx - 29, ny + 13)} Z", fill=CREAM_HI, opacity=0.22, bone_id="torso"),
    ])


def otter_coffee_cup_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    if ang == "back":
        return SpeciesFit(hidden=True)
    sy = s.shoulder_y + 4.0
    cx, cy = (160.5, sy + 40.5) if ang == "prof" else (168.0, sy + 45.2)
    return SpeciesFit(paths=[
        Prim(d=f"{move(cx - 7.5, cy - 7.5)} {cubic(cx - 14.5, cy - 6.5, cx - 14.5, cy + 5.5, cx - 6.8, cy + 6.2)} {line(cx - 6.8, cy + 3.2)} {cubic(cx - 10.6, cy + 2.4, cx - 10.6, cy - 3.6, cx - 6.8, cy - 4.4)} Z", fill="#C9B79F", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 8.2, cy - 9.8, 16.4, 18.6, 4.2), grad=lin_grad(cx - 8, cy - 10, cx + 8, cy + 9, CREAM_HI, "#F5EADC", "#C9B79F"), bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 8.6, cy - 3.8, 17.2, 8.0, 1.6), fill="#E2B96A", bone_id="torso"),
        Prim(d=ellipse_d(cx, cy - 9.8, 8.2, 2.7), fill="#6B3F28", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 6.2, cy - 7.8, 2.8, 12.6, 1.2), fill=CREAM_HI, opacity=0.45, bone_id="torso"),
        Prim(d=ellipse_d(cx - 5.2, cy - 0.8, 4.8, 3.6), fill=OT_PAW_MID, bone_id="torso"),
        Prim(d=ellipse_d(cx + 0.8, cy + 1.8, 3.4, 2.3), fill=OT_PAW_HI, bone_id="torso"),
        Prim(d=ellipse_d(cx - 0.2, cy + 4.4, 2.8, 2.0), fill=OT_PAW_MID, bone_id="torso"),
        Prim(d=f"{move(cx - 2.0, cy - 14.5)} {quad(cx - 5.5, cy - 22.0, cx - 0.5, cy - 28.5)} {quad(cx - 2.0, cy - 21.5, cx + 1.0, cy - 14.5)} Z", fill=CREAM_HI, opacity=0.68, bone_id="torso"),
        Prim(d=f"{move(cx + 2.6, cy - 13.5)} {quad(cx + 6.2, cy - 19.0, cx + 3.0, cy - 24.5)} {quad(cx + 3.4, cy - 18.8, cx + 0.8, cy - 13.5)} Z", fill=CREAM_HI, opacity=0.46, bone_id="torso"),
    ])


def otter_front_trench_fit(s: SpeciesSpec) -> SpeciesFit:
    cx, ny, sy, wy, hem_y = 128.0, s.neck_y, s.shoulder_y + 4.0, s.waist_y - 3.0, 274.0
    coat_d = (
        f"{move(cx - 21, ny)} {cubic(cx - 33, ny + 5.5, cx - 36, wy - 10, cx - 35, wy + 4)} "
        f"{cubic(cx - 40, wy + 24, cx - 45, hem_y - 14, cx - 42, hem_y)} "
        f"{quad(cx, hem_y + 8, cx + 42, hem_y)} "
        f"{cubic(cx + 45, hem_y - 14, cx + 40, wy + 24, cx + 35, wy + 4)} "
        f"{cubic(cx + 36, wy - 10, cx + 33, ny + 5.5, cx + 21, ny)} Z"
    )
    sl_l = f"{move(cx - 24, ny + 3.5)} {cubic(cx - 41, ny + 9, cx - 51, sy + 24, cx - 50, sy + 46)} {line(cx - 35, sy + 47)} {cubic(cx - 34, sy + 29, cx - 30, sy + 18, cx - 24, ny + 3.5)} Z"
    sl_r = f"{move(cx + 24, ny + 3.5)} {cubic(cx + 42, ny + 9, cx + 55, sy + 20, cx + 56, sy + 40)} {line(cx + 41, sy + 44)} {cubic(cx + 39, sy + 27, cx + 32, sy + 18, cx + 24, ny + 3.5)} Z"
    return SpeciesFit(paths=[
        Prim(d=sl_l, grad=lin_grad(cx - 51, ny + 3.5, cx - 24, sy + 47, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=rounded_rect_d(cx - 51.5, sy + 41.0, 17.8, 7.6, 3.0), fill=TR_DK, bone_id="arm_l"),
        Prim(d=rounded_rect_d(cx - 50.0, sy + 38.2, 12.4, 3.8, 1.6), fill=TR_BELT, bone_id="arm_l"),
        *otter_paw_prims(cx - 42.5, sy + 52.0, bone_id="arm_l", facing="back", scale=0.90),
        Prim(d=sl_r, grad=lin_grad(cx + 24, ny + 3.5, cx + 56, sy + 44, TR_MID, TR_LO, TR_DK), bone_id="arm_r"),
        Prim(d=rounded_rect_d(cx + 39.5, sy + 36.0, 17.8, 7.6, 3.0), fill=TR_DK, bone_id="arm_r"),
        Prim(d=rounded_rect_d(cx + 41.0, sy + 33.2, 12.4, 3.8, 1.6), fill=TR_BELT, bone_id="arm_r"),
        *otter_paw_prims(cx + 49.0, sy + 47.0, bone_id="arm_r", facing="3q", scale=0.90),
        Prim(d=coat_d, grad=lin_grad(cx - 43, ny, cx + 43, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
        Prim(d=f"{move(cx - 19, ny)} {quad(cx, ny + 14, cx + 19, ny)} Z", fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 5.8, ny + 12, 11.6, hem_y - ny - 9, 2.0), fill="#4B6F7E", bone_id="torso"),
        Prim(d=f"{move(cx - 19, ny + 1)} {line(cx - 11, ny + 30)} {line(cx - 4.2, ny + 35)} {line(cx - 4.2, ny + 11)} Z", fill="#F0DBB8", bone_id="torso"),
        Prim(d=f"{move(cx + 19, ny + 1)} {line(cx + 11, ny + 30)} {line(cx + 4.2, ny + 35)} {line(cx + 4.2, ny + 11)} Z", fill="#D6B98C", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 34.0, wy + 5.8, 68.0, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 35.0, wy, 70.0, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 6.0, wy - 1.4, 12.0, 11.4, 3.2), fill="#D8BA8E", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 3.0, wy + 1.4, 6.0, 5.8, 1.4), fill=TR_BELT, bone_id="torso"),
        Prim(d=" ".join(ellipse_d(bx, by, 2.6, 2.6) for bx in (cx - 13.5, cx + 13.5) for by in (wy + 17.5, wy + 33.5)), fill=HORN_DK, bone_id="torso"),
        Prim(d=" ".join(ellipse_d(bx - 0.7, by - 0.7, 0.9, 0.85) for bx in (cx - 13.5, cx + 13.5) for by in (wy + 17.5, wy + 33.5)), fill=HORN_HI, bone_id="torso"),
        Prim(d=f"{move(cx - 41, hem_y - 3)} {quad(cx, hem_y + 4, cx + 41, hem_y - 3)} {line(cx + 41, hem_y + 1)} {quad(cx, hem_y + 9, cx - 41, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
    ])


def otter_beret_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    """True 3D full-width Parisian beret tailored for #07 Sea Otter's rounded dome!"""
    cx = 128.0
    if ang == "front":
        band_d = f"{move(cx - 32.0, 81.5)} {quad(cx, 74.0, cx + 32.0, 77.5)} {line(cx + 31.0, 82.8)} {quad(cx, 79.6, cx - 31.0, 86.4)} Z"
        sh_d = f"{move(cx - 31.0, 86.4)} {quad(cx, 79.6, cx + 31.0, 82.8)} {quad(cx, 83.4, cx - 31.0, 89.8)} Z"
        dome_d = (
            f"{move(cx - 33.0, 81.5)} {cubic(cx - 44.0, 68.5, cx - 27.0, 54.0, cx + 2.0, 54.5)} "
            f"{cubic(cx + 30.0, 55.0, cx + 45.0, 65.5, cx + 33.0, 77.5)} {quad(cx, 74.0, cx - 33.0, 81.5)} Z"
        )
        hi_d = f"{move(cx - 29.0, 72.5)} {cubic(cx - 23.0, 60.5, cx - 2.0, 57.8, cx + 17.0, 61.5)} {cubic(cx, 62.5, cx - 15.0, 65.5, cx - 24.0, 73.5)} Z"
        fold_d = f"{move(cx + 10.5, 69.5)} {quad(cx + 26.0, 68.5, cx + 34.5, 73.5)} {quad(cx + 23.0, 74.5, cx + 10.5, 69.5)} Z"
        stem_d = f"{move(cx + 1.5, 55.0)} {quad(cx + 4.8, 48.0, cx + 10.4, 48.8)} {quad(cx + 11.0, 51.0, cx + 8.6, 51.6)} {quad(cx + 5.6, 51.2, cx + 4.5, 55.6)} Z"
        return SpeciesFit(z_offset=-88, paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.22),
            Prim(d=dome_d, grad=lin_grad(cx - 40, 54, cx + 40, 83, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=fold_d, fill="accent_primary:-0.30", opacity=0.32),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.30),
            Prim(d=band_d, grad=lin_grad(cx - 32, 74, cx + 32, 86, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])
    if ang == "3q":
        band_d = f"{move(93.0, 81.0)} {quad(129.0, 73.8, 161.5, 79.2)} {line(160.0, 84.4)} {quad(129.0, 79.4, 94.0, 86.2)} Z"
        sh_d = f"{move(94.0, 86.2)} {quad(129.0, 79.4, 160.0, 84.4)} {quad(129.0, 83.4, 94.0, 89.4)} Z"
        dome_d = (
            f"{move(92.0, 81.0)} {cubic(78.0, 70.0, 90.0, 53.5, 123.0, 54.0)} "
            f"{cubic(152.0, 54.5, 171.0, 65.0, 162.0, 79.2)} {quad(129.0, 73.8, 92.0, 81.0)} Z"
        )
        hi_d = f"{move(92.0, 70.5)} {cubic(100.0, 59.5, 125.0, 57.8, 144.0, 62.5)} {cubic(124.0, 62.5, 107.0, 65.5, 97.0, 72.5)} Z"
        fold_d = f"{move(88.0, 73.0)} {quad(105.0, 75.0, 119.0, 72.0)} {quad(104.0, 78.2, 88.0, 76.0)} Z"
        stem_d = f"{move(121.0, 54.5)} {quad(118.2, 47.6, 113.0, 48.4)} {quad(112.8, 50.6, 115.2, 51.0)} {quad(117.8, 50.8, 119.2, 55.3)} Z"
        return SpeciesFit(z_offset=-88, paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.26),
            Prim(d=dome_d, grad=lin_grad(81, 54, 168, 84, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=fold_d, fill="accent_primary:-0.30", opacity=0.30),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.30),
            Prim(d=band_d, grad=lin_grad(93, 74, 161, 86, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])
    if ang == "prof":
        band_d = f"{move(90.0, 81.0)} {quad(125.0, 74.0, 159.0, 79.4)} {line(157.5, 84.4)} {quad(125.0, 79.6, 91.0, 86.0)} Z"
        sh_d = f"{move(91.0, 86.0)} {quad(125.0, 79.6, 157.5, 84.4)} {quad(125.0, 83.8, 91.0, 89.0)} Z"
        dome_d = (
            f"{move(89.0, 81.0)} {cubic(75.0, 74.8, 85.0, 54.8, 120.0, 54.2)} "
            f"{cubic(149.0, 53.8, 168.0, 65.0, 159.5, 79.4)} {quad(125.0, 74.0, 89.0, 81.0)} Z"
        )
        hi_d = f"{move(91.0, 71.0)} {cubic(99.0, 59.8, 124.0, 58.2, 143.0, 63.0)} {cubic(122.0, 63.0, 105.0, 65.5, 95.5, 72.5)} Z"
        stem_d = f"{move(114.5, 54.8)} {quad(110.5, 48.0, 105.2, 49.2)} {quad(105.2, 51.4, 107.8, 51.8)} {quad(111.5, 51.4, 112.8, 55.5)} Z"
        return SpeciesFit(z_offset=-88, paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.26),
            Prim(d=dome_d, grad=lin_grad(77, 54, 166, 84, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.30),
            Prim(d=band_d, grad=lin_grad(90, 74, 159, 86, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])
    sh_d = f"{move(cx - 33.0, 86.0)} {quad(cx, 80.0, cx + 33.0, 84.2)} {quad(cx, 85.2, cx - 33.0, 90.0)} Z"
    band_d = f"{move(cx - 33.5, 81.0)} {quad(cx, 74.6, cx + 33.5, 78.8)} {line(cx + 32.8, 84.4)} {quad(cx, 80.4, cx - 32.8, 86.4)} Z"
    dome_d = (
        f"{move(cx - 34.5, 81.0)} {cubic(cx - 45.0, 67.0, cx - 28.0, 52.8, cx + 2.0, 53.4)} "
        f"{cubic(cx + 30.0, 53.9, cx + 46.0, 64.5, cx + 34.5, 78.8)} {quad(cx, 74.6, cx - 34.5, 81.0)} Z"
    )
    hi_d = f"{move(cx - 28.5, 71.0)} {cubic(cx - 22.5, 59.0, cx - 2.0, 56.4, cx + 16.5, 60.0)} {cubic(cx, 61.0, cx - 15.5, 64.0, cx - 23.5, 72.0)} Z"
    fold_d = f"{move(cx + 9.5, 69.0)} {quad(cx + 25.5, 68.0, cx + 34.5, 72.8)} {quad(cx + 22.0, 73.8, cx + 9.5, 69.0)} Z"
    stem_d = f"{move(cx - 1.5, 53.8)} {quad(cx - 4.8, 47.2, cx - 10.2, 48.0)} {quad(cx - 10.8, 50.2, cx - 8.6, 50.8)} {quad(cx - 5.6, 50.4, cx - 4.5, 54.6)} Z"
    return SpeciesFit(z_offset=0, paths=[
        Prim(d=sh_d, fill="#2E1C28", opacity=0.26),
        Prim(d=dome_d, grad=lin_grad(cx - 42, 53, cx + 42, 83, "accent_primary:+0.22", "accent_primary:-0.04", "accent_primary:-0.28")),
        Prim(d=fold_d, fill="accent_primary:-0.30", opacity=0.28),
        Prim(d=hi_d, fill=CREAM_HI, opacity=0.22),
        Prim(d=band_d, grad=lin_grad(cx - 33, 74, cx + 33, 86, "accent_primary:-0.18", "accent_primary:-0.36")),
        Prim(d=stem_d, fill="accent_primary:-0.36"),
    ])
