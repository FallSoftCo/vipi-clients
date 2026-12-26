"""Gold-standard Mobbin-grounded multi-angle fits & bare anatomy for #21 Snow Leopard.

- Misty ivory fur with slate rosette spots, snow-white chest bib & plush pale paws
- Outward-flared arms with waist air gap (FRONT/BACK) & bent near arm + cast shadow + far arm (3/4 R/PROFILE)
- Tailored A-line trench coat (Parisian slate-indigo placket) + cuff straps + snow paws + held mug
- True 3D-coherent Parisian wool beret with rounded snow-leopard ears:
    FRONT: head(60) < beret(62) < ears(63)
    3/4 R & PROFILE: far ear_r(59) < head(60) < beret(62) < near ear_l(63)
    BACK: beret(150) > head(60) > ears(59)
- Exact GROUND_Y=318.0 dead-flat soles (bare paws + hiking boots), zero duplicate sneakers, 0 strokes
"""

from __future__ import annotations

from ...geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d
from ...schema import CREAM_HI, Prim, SpeciesFit, lin_grad
from ...species_registry import SpeciesSpec

SL_HI = "#EBE9E4"
SL_MID = "#DBD9D4"
SL_LO = "#B3AEA7"
SL_FAR = "#9A958E"
SL_SPOT = "#6E6D75"
SL_BB_HI = "#FFFFFF"
SL_BB_MID = "#F7F3EC"
SL_BB_LO = "#DDD6CA"
SL_PW_HI = "#F5F3EF"
SL_PW_MID = "#EAE7E2"
SL_PW_LO = "#C2BCB3"
SL_PW_FAR = "#ABA59C"

TR_HI = "#EAD3AD"
TR_MID = "#CFAF83"
TR_LO = "#A38155"
TR_DK = "#7A5B37"
TR_BELT = "#B38E60"
TR_SH = "#332320"
HORN_DK = "#4A2E26"
HORN_HI = "#9C7458"
PLACKET = "#47536A"


def sl_paw_prims(
    px: float, py: float, *, bone_id: str, facing: str = "3q", far: bool = False, scale: float = 1.0,
) -> list[Prim]:
    hi = SL_PW_FAR if far else SL_PW_HI
    mid = SL_PW_FAR if far else SL_PW_MID
    lo = "#8E8880" if far else SL_PW_LO
    s = scale
    if facing == "back":
        d = (
            f"{move(px - 6.8 * s, py - 3.8 * s)} "
            f"{cubic(px - 9.0 * s, py + 1.8 * s, px - 8.0 * s, py + 8.6 * s, px - 1.5 * s, py + 10.2 * s)} "
            f"{cubic(px + 2.6 * s, py + 10.6 * s, px + 8.0 * s, py + 8.6 * s, px + 7.8 * s, py + 1.8 * s)} "
            f"{cubic(px + 7.8 * s, py - 1.6 * s, px + 5.6 * s, py - 4.2 * s, px + 5.0 * s, py - 4.2 * s)} Z"
        )
        return [
            Prim(d=d, grad=lin_grad(px - 8 * s, py - 4 * s, px + 8 * s, py + 10 * s, hi, mid, lo), bone_id=bone_id),
            Prim(d=ellipse_d(px - 1.8 * s, py + 1.4 * s, 2.6 * s, 3.4 * s), fill="#FFFFFF", opacity=0.22 if far else 0.36, bone_id=bone_id),
        ]
    d = (
        f"{move(px - 6.4 * s, py - 4.2 * s)} "
        f"{cubic(px - 8.8 * s, py + 2.0 * s, px - 5.6 * s, py + 9.0 * s, px + 1.5 * s, py + 10.0 * s)} "
        f"{cubic(px + 7.4 * s, py + 10.4 * s, px + 10.0 * s, py + 6.0 * s, px + 9.4 * s, py + 1.6 * s)} "
        f"{cubic(px + 12.0 * s, py + 0.4 * s, px + 11.2 * s, py - 4.0 * s, px + 7.0 * s, py - 3.6 * s)} "
        f"{line(px + 5.6 * s, py - 4.2 * s)} Z"
    )
    return [
        Prim(d=d, grad=lin_grad(px - 8 * s, py - 4 * s, px + 11 * s, py + 10 * s, hi, mid, lo), bone_id=bone_id),
        Prim(d=ellipse_d(px - 1.2 * s, py + 1.6 * s, 3.0 * s, 3.6 * s), fill="#FFFFFF", opacity=0.22 if far else 0.36, bone_id=bone_id),
    ]


def snow_leopard_bare_torso(s: SpeciesSpec, ang: str) -> list[Prim]:
    cx, ny, wy, cy = 128.0, s.neck_y, s.waist_y, s.crotch_y + 8.0
    if ang == "prof":
        body = (
            f"{move(113, ny)} {cubic(96, ny + 14, 92, wy - 2, 97, cy - 8)} "
            f"{cubic(103, cy + 9, 134, cy + 9, 152, cy - 8)} "
            f"{cubic(162, wy + 8, 157, ny + 18, 142, ny)} Z"
        )
        bib = f"{move(134, ny + 4)} {cubic(153, ny + 16, 160, wy, 152, cy - 10)} {cubic(144, cy - 4, 136, wy + 9, 134, ny + 4)} Z"
        spots = " ".join(ellipse_d(sx, sy, 3.4, 2.5) for sx, sy in ((110, wy - 10), (122, wy + 6), (108, wy + 22)))
        return [
            Prim(d=body, grad=lin_grad(94, ny, 160, cy, SL_HI, SL_MID, SL_LO)),
            Prim(d=bib, grad=lin_grad(134, ny + 4, 159, cy - 8, SL_BB_HI, SL_BB_MID, SL_BB_LO)),
            Prim(d=spots, fill=SL_SPOT, opacity=0.42),
            Prim(d=f"{move(113, ny)} {quad(128, ny + 13, 142, ny)} Z", fill=TR_SH, opacity=0.20),
        ]
    if ang == "3q":
        body = (
            f"{move(cx - 19, ny)} {cubic(cx - 33, ny + 12, cx - 38, wy + 3, cx - 34, cy - 8)} "
            f"{cubic(cx - 30, cy + 9, cx + 27, cy + 9, cx + 33, cy - 8)} "
            f"{cubic(cx + 38, wy + 3, cx + 32, ny + 13, cx + 19, ny)} Z"
        )
        bib = (
            f"{move(cx - 4, ny + 4)} {cubic(cx + 18, ny + 12, cx + 29, wy + 6, cx + 22, cy - 8)} "
            f"{cubic(cx + 10, cy + 3, cx - 9, cy - 2, cx - 12, wy + 2)} {cubic(cx - 13, ny + 20, cx - 9, ny + 10, cx - 4, ny + 4)} Z"
        )
        spots = " ".join(ellipse_d(cx + ox, wy + oy, 3.3, 2.4) for ox, oy in ((-22, -10), (-20, 8), (-24, 22)))
        return [
            Prim(d=body, grad=lin_grad(cx - 37, ny, cx + 37, cy, SL_HI, SL_MID, SL_LO)),
            Prim(d=bib, grad=lin_grad(cx - 10, ny + 4, cx + 25, cy - 4, SL_BB_HI, SL_BB_MID, SL_BB_LO)),
            Prim(d=spots, fill=SL_SPOT, opacity=0.42),
            Prim(d=f"{move(cx - 18, ny)} {quad(cx + 3, ny + 14, cx + 19, ny)} Z", fill=TR_SH, opacity=0.20),
        ]
    body = (
        f"{move(cx - 20, ny)} {cubic(cx - 33, ny + 12, cx - 39, wy + 6, cx - 35, cy - 8)} "
        f"{cubic(cx - 30, cy + 9, cx + 30, cy + 9, cx + 35, cy - 8)} "
        f"{cubic(cx + 39, wy + 6, cx + 33, ny + 12, cx + 20, ny)} Z"
    )
    prims = [Prim(d=body, grad=lin_grad(cx - 38, ny, cx + 38, cy, SL_HI, SL_MID, SL_LO))]
    if ang == "front":
        prims.append(Prim(
            d=f"{move(cx - 15, ny + 4)} {cubic(cx - 25, ny + 22, cx - 25, cy - 13, cx, cy)} {cubic(cx + 25, cy - 13, cx + 25, ny + 22, cx + 15, ny + 4)} Z",
            grad=lin_grad(cx - 21, ny + 4, cx + 21, cy, SL_BB_HI, SL_BB_MID, SL_BB_LO),
        ))
        prims.append(Prim(d=" ".join(ellipse_d(cx + ox, wy + oy, 2.8, 2.1) for ox, oy in ((-26, -4), (26, -4), (-26, 16), (26, 16))), fill=SL_SPOT, opacity=0.40))
    else:
        prims.append(Prim(d=ellipse_d(cx - 10, wy - 6, 13, 21), fill="#FFFFFF", opacity=0.22))
        prims.append(Prim(d=" ".join(ellipse_d(cx + ox, wy + oy, 3.6, 2.6) for ox, oy in ((-14, -18), (12, -16), (-4, -2), (-18, 12), (14, 14), (2, 24))), fill=SL_SPOT, opacity=0.46))
    prims.append(Prim(d=f"{move(cx - 20, ny)} {quad(cx, ny + 13, cx + 20, ny)} Z", fill=TR_SH, opacity=0.18))
    return prims


def snow_leopard_bare_legs_and_feet(s: SpeciesSpec, ang: str) -> list[Prim]:
    cx = 128.0
    if ang == "3q":
        pairs = ((113.0, 318.0, True), (143.0, 318.0, False))
        hw_top, hw_bot = 8.6, 5.0
    elif ang == "prof":
        pairs = ((124.0, 318.0, True), (130.0, 318.0, False))
        hw_top, hw_bot = 8.6, 5.0
    else:
        pairs = ((cx - 15.0, 318.0, False), (cx + 15.0, 318.0, False))
        hw_top, hw_bot = 10.2, 7.8
    out: list[Prim] = []
    for lx, sy, is_far in pairs:
        f_hi = SL_FAR if is_far else SL_HI
        f_mid = SL_FAR if is_far else SL_MID
        ft = SL_PW_FAR if is_far else SL_PW_MID
        leg_d = (
            f"{move(lx - hw_top, 238)} {cubic(lx - hw_top - 0.5, 268, lx - hw_bot - 1.0, 290, lx - hw_bot, sy - 8)} "
            f"{line(lx + hw_bot, sy - 8)} {cubic(lx + hw_bot + 1.0, 290, lx + hw_top + 0.5, 268, lx + hw_top, 238)} Z"
        )
        out.append(Prim(d=leg_d, grad=lin_grad(lx - hw_top, 238, lx + hw_top, sy - 8, f_hi, f_mid, SL_LO), bone_id="hips"))
        if ang in ("3q", "prof"):
            ft_d = f"{move(lx - 5.8, sy)} {line(lx - 5.2, sy - 10.4)} {cubic(lx + 0.8, sy - 12.4, lx + 14.8, sy - 9.4, lx + 15.8, sy)} Z"
            out.append(Prim(d=ft_d, fill=ft, bone_id="hips"))
            out.append(Prim(d=rounded_rect_d(lx - 5.8, sy - 2.2, 21.6, 2.2, 1.0), fill="#6D6965", opacity=0.40, bone_id="hips"))
        else:
            out.append(Prim(d=rounded_rect_d(lx - 10.0, sy - 10.8, 20.0, 10.8, 5.0), fill=ft, bone_id="hips"))
    return out


def snow_leopard_bare_arms(s: SpeciesSpec, ang: str) -> list[Prim]:
    ny, sy = s.neck_y, s.shoulder_y + 4.0
    if ang == "3q":
        far = [
            Prim(d=f"{move(146, ny + 8)} {cubic(160, ny + 14, 169, sy + 26, 168, sy + 43)} {line(155, sy + 45)} {cubic(154, sy + 29, 150, sy + 18, 146, ny + 8)} Z", fill=SL_FAR, bone_id="arm_r"),
            *sl_paw_prims(162.0, sy + 46.5, bone_id="arm_r", facing="3q", far=True, scale=0.84),
        ]
        near = [
            Prim(d=f"{move(108, ny + 7)} {cubic(91, ny + 12, 81, sy + 26, 84, sy + 43)} {cubic(86, sy + 52, 93, sy + 57, 101, sy + 59)} {line(116, sy + 55)} {cubic(109, sy + 43, 107, sy + 30, 108, ny + 7)} Z", grad=lin_grad(82, ny + 7, 116, sy + 59, SL_HI, SL_MID, SL_LO), bone_id="arm_l"),
            *sl_paw_prims(108.0, sy + 60.0, bone_id="arm_l", facing="3q", scale=0.92),
        ]
        return far + near
    if ang == "prof":
        return [
            Prim(d=f"{move(117, ny + 8)} {cubic(103, ny + 13, 97, sy + 26, 103, sy + 42)} {cubic(109, sy + 52, 126, sy + 56, 145, sy + 52)} {line(144, sy + 37)} {cubic(131, sy + 37, 126, sy + 31, 127, ny + 16)} Z", grad=lin_grad(99, ny + 8, 145, sy + 54, SL_HI, SL_MID, SL_LO), bone_id="arm_l"),
            *sl_paw_prims(150.5, sy + 44.0, bone_id="arm_l", facing="3q", scale=0.90),
        ]
    out: list[Prim] = []
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        sx = 128.0 + side * 24.5
        wx = 128.0 + side * 44.5
        wy = sy + 45.5
        d = f"{move(sx, ny + 7)} {cubic(sx + side * 15, ny + 11, wx + side * 6, sy + 21, wx + side * 6, wy)} {line(wx - side * 8, wy)} {cubic(wx - side * 6, sy + 27, sx - side * 2, sy + 18, sx, ny + 7)} Z"
        out.append(Prim(d=d, grad=lin_grad(sx - 8, ny + 7, wx + 8, wy, SL_HI if side < 0 else SL_MID, SL_MID, SL_LO), bone_id=bid))
        out.extend(sl_paw_prims(wx - side * 1.0, wy + 4.5, bone_id=bid, facing="back" if ang == "back" else "3q", scale=0.88))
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
        *sl_paw_prims(110.0, sy + 62.5, bone_id="arm_l", facing="3q", scale=0.94),
    ]


def _trench_sleeve_3q_far(ny: float, sy: float) -> list[Prim]:
    far_sl = f"{move(146.0, ny + 6.0)} {cubic(160.0, ny + 13.0, 171.0, sy + 21.0, 172.0, sy + 35.0)} {quad(172.5, sy + 44.0, 167.5, sy + 49.0)} {line(154.5, sy + 47.0)} {cubic(153.5, sy + 32.0, 149.5, sy + 18.0, 146.0, ny + 6.0)} Z"
    return [
        Prim(d=far_sl, grad=lin_grad(148.0, ny + 6.0, 172.0, sy + 49.0, TR_MID, TR_LO, "#684B2C"), bone_id="arm_r"),
        Prim(d=rounded_rect_d(154.2, sy + 42.0, 16.2, 7.2, 3.0), fill="#5E4326", bone_id="arm_r"),
        Prim(d=rounded_rect_d(155.5, sy + 39.2, 12.2, 3.6, 1.6), fill=TR_BELT, bone_id="arm_r"),
        *sl_paw_prims(163.0, sy + 50.5, bone_id="arm_r", facing="3q", far=True, scale=0.84),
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
        *sl_paw_prims(153.0, sy + 44.0, bone_id="arm_l", facing="3q", scale=0.92),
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
            *sl_paw_prims(wx, wy + 5.0, bone_id=bid, facing="back", scale=0.88),
        ])
    return out


def snow_leopard_trench_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    cx, ny, sy, wy, hem_y = 128.0, s.neck_y + (1.0 if ang != "back" else 0.0), s.shoulder_y + 4.0, s.waist_y - 2.0, 274.0
    if ang == "3q":
        coat_d = (
            f"{move(cx - 19.5, ny + 1.2)} {cubic(cx - 31.0, ny + 5.5, cx - 34.0, wy - 10.0, cx - 33.0, wy + 3.5)} "
            f"{cubic(cx - 38.0, wy + 22.0, cx - 43.0, hem_y - 14.0, cx - 41.0, hem_y)} "
            f"{quad(cx + 6.0, hem_y + 9.0, cx + 40.0, hem_y - 1.5)} "
            f"{cubic(cx + 43.5, hem_y - 22.0, cx + 38.0, wy + 18.0, cx + 33.0, wy + 2.0)} "
            f"{cubic(cx + 35.0, wy - 14.0, cx + 29.0, ny + 6.0, cx + 18.0, ny + 1.2)} Z"
        )
        right_sh = f"{move(cx + 18.5, ny + 16.0)} {cubic(cx + 31.0, wy - 8.0, cx + 38.0, hem_y - 24.0, cx + 39.0, hem_y - 2.0)} {line(cx + 24.5, hem_y + 3.0)} {cubic(cx + 24.5, hem_y - 26.0, cx + 20.5, wy + 4.0, cx + 18.5, ny + 16.0)} Z"
        return SpeciesFit(paths=[
            *_trench_sleeve_3q_far(ny, sy),
            Prim(d=coat_d, grad=lin_grad(cx - 42, ny, cx + 42, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
            Prim(d=right_sh, fill=TR_SH, opacity=0.16, bone_id="torso"),
            Prim(d=f"{move(cx - 18, ny)} {quad(cx + 4, ny + 15, cx + 19, ny)} Z", fill=TR_SH, opacity=0.22, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 4.0, ny + 10.0, 11.4, hem_y - ny - 7.0, 2.0), fill=PLACKET, bone_id="torso"),
            Prim(d=f"{move(cx - 10, ny + 2)} {line(cx - 2, ny + 28)} {line(cx + 5.5, ny + 34)} {line(cx + 5.5, ny + 11)} Z", fill="#F0DBB8", bone_id="torso"),
            Prim(d=f"{move(cx + 19, ny + 2)} {line(cx + 20, ny + 28)} {line(cx + 14.5, ny + 34)} {line(cx + 14.5, ny + 11)} Z", fill="#D6B98C", bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 32.5, wy + 5.8, 65.5, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 33.5, wy, 67.5, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 3.0, wy - 1.4, 11.0, 11.4, 3.2), fill="#D8BA8E", bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 5.6, wy + 1.4, 5.6, 5.8, 1.4), fill=TR_BELT, bone_id="torso"),
            Prim(d=" ".join(ellipse_d(bx, by, 2.5, 2.5) for bx in (cx - 1.5, cx + 19.5) for by in (wy + 17.5, wy + 33.5)), fill=HORN_DK, bone_id="torso"),
            Prim(d=" ".join(ellipse_d(bx - 0.7, by - 0.7, 0.9, 0.85) for bx in (cx - 1.5, cx + 19.5) for by in (wy + 17.5, wy + 33.5)), fill=HORN_HI, bone_id="torso"),
            Prim(d=f"{move(cx - 40.0, hem_y - 3)} {quad(cx + 4, hem_y + 4, cx + 38.5, hem_y - 3)} {line(cx + 38.5, hem_y + 1)} {quad(cx + 4, hem_y + 9, cx - 40.0, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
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
        f"{move(cx - 20.0, ny)} {cubic(cx - 31.5, ny + 5.5, cx - 34.5, wy - 10.0, cx - 33.5, wy + 4.0)} "
        f"{cubic(cx - 39.0, wy + 22.0, cx - 43.5, hem_y - 16.0, cx - 41.0, hem_y)} "
        f"{quad(cx, hem_y + 8.0, cx + 41.0, hem_y)} "
        f"{cubic(cx + 43.5, hem_y - 16.0, cx + 39.0, wy + 22.0, cx + 33.5, wy + 4.0)} "
        f"{cubic(cx + 34.5, wy - 10.0, cx + 31.5, ny + 5.5, cx + 20.0, ny)} Z"
    )
    return SpeciesFit(paths=[
        Prim(d=coat_d, grad=lin_grad(cx - 42, ny, cx + 42, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
        *_trench_sleeves_back(s, ny, sy),
        Prim(d=f"{move(cx - 31.5, ny + 22)} {quad(cx, ny + 38, cx + 31.5, ny + 22)} {line(cx + 29.5, ny + 27)} {quad(cx, ny + 42, cx - 29.5, ny + 27)} Z", fill=TR_SH, opacity=0.18, bone_id="torso"),
        Prim(d=f"{move(cx - 31.5, ny + 2)} {quad(cx, ny + 18, cx + 31.5, ny + 2)} {line(cx + 31.5, ny + 23)} {quad(cx, ny + 37, cx - 31.5, ny + 23)} Z", grad=lin_grad(cx - 31, ny + 2, cx + 31, ny + 36, "#F0DAB5", TR_MID), bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 1.4, hem_y - 34, 2.8, 35, 1.2), fill=TR_DK, opacity=0.55, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 33.0, wy + 5.8, 66.0, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 34.5, wy, 69.0, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
        Prim(d=f"{move(cx - 4.4, wy + 5.0)} {line(cx - 13.0, wy + 24.5)} {line(cx - 5.5, wy + 26.5)} {line(cx + 0.5, wy + 6.0)} Z", fill=TR_LO, bone_id="torso"),
        Prim(d=f"{move(cx + 4.4, wy + 5.0)} {line(cx + 13.5, wy + 24.5)} {line(cx + 6.0, wy + 26.5)} {line(cx - 0.5, wy + 6.0)} Z", fill=TR_DK, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 5.2, wy - 0.8, 10.4, 9.8, 3.4), fill="#C9A87C", bone_id="torso"),
        Prim(d=f"{move(cx - 28, ny + 8)} {quad(cx - 11, ny + 14, cx - 2, ny + 16)} {quad(cx - 13, ny + 18, cx - 28, ny + 13)} Z", fill=CREAM_HI, opacity=0.22, bone_id="torso"),
    ])


def snow_leopard_front_trench_fit(s: SpeciesSpec) -> SpeciesFit:
    cx, ny, sy, wy, hem_y = 128.0, s.neck_y, s.shoulder_y + 4.0, s.waist_y - 2.0, 274.0
    coat_d = (
        f"{move(cx - 20, ny)} {cubic(cx - 31.5, ny + 5.5, cx - 34.5, wy - 10, cx - 33.5, wy + 4)} "
        f"{cubic(cx - 39.0, wy + 24, cx - 43.5, hem_y - 14, cx - 40.5, hem_y)} "
        f"{quad(cx, hem_y + 8, cx + 40.5, hem_y)} "
        f"{cubic(cx + 43.5, hem_y - 14, cx + 39.0, wy + 24, cx + 33.5, wy + 4)} "
        f"{cubic(cx + 34.5, wy - 10, cx + 31.5, ny + 5.5, cx + 20, ny)} Z"
    )
    sl_l = f"{move(cx - 23.5, ny + 3.5)} {cubic(cx - 40.0, ny + 9, cx - 50.0, sy + 24, cx - 49.0, sy + 45.5)} {line(cx - 34.5, sy + 46.5)} {cubic(cx - 33.5, sy + 29, cx - 29.5, sy + 18, cx - 23.5, ny + 3.5)} Z"
    sl_r = f"{move(cx + 23.5, ny + 3.5)} {cubic(cx + 41.0, ny + 9, cx + 54.0, sy + 20, cx + 55.0, sy + 40)} {line(cx + 40.5, sy + 44)} {cubic(cx + 38.5, sy + 27, cx + 31.5, sy + 18, cx + 23.5, ny + 3.5)} Z"
    return SpeciesFit(paths=[
        Prim(d=sl_l, grad=lin_grad(cx - 50, ny + 3.5, cx - 23, sy + 46.5, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=rounded_rect_d(cx - 50.5, sy + 40.5, 17.2, 7.6, 3.0), fill=TR_DK, bone_id="arm_l"),
        Prim(d=rounded_rect_d(cx - 49.0, sy + 37.8, 12.0, 3.8, 1.6), fill=TR_BELT, bone_id="arm_l"),
        *sl_paw_prims(cx - 41.8, sy + 51.5, bone_id="arm_l", facing="back", scale=0.88),
        Prim(d=sl_r, grad=lin_grad(cx + 23, ny + 3.5, cx + 55, sy + 44, TR_MID, TR_LO, TR_DK), bone_id="arm_r"),
        Prim(d=rounded_rect_d(cx + 39.0, sy + 35.8, 17.2, 7.6, 3.0), fill=TR_DK, bone_id="arm_r"),
        Prim(d=rounded_rect_d(cx + 40.5, sy + 33.0, 12.0, 3.8, 1.6), fill=TR_BELT, bone_id="arm_r"),
        *sl_paw_prims(cx + 48.0, sy + 46.5, bone_id="arm_r", facing="3q", scale=0.88),
        Prim(d=coat_d, grad=lin_grad(cx - 42, ny, cx + 42, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
        Prim(d=f"{move(cx - 19, ny)} {quad(cx, ny + 14, cx + 19, ny)} Z", fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 5.6, ny + 12, 11.2, hem_y - ny - 9, 2.0), fill=PLACKET, bone_id="torso"),
        Prim(d=f"{move(cx - 18, ny + 1)} {line(cx - 10.5, ny + 30)} {line(cx - 4.0, ny + 35)} {line(cx - 4.0, ny + 11)} Z", fill="#F0DBB8", bone_id="torso"),
        Prim(d=f"{move(cx + 18, ny + 1)} {line(cx + 10.5, ny + 30)} {line(cx + 4.0, ny + 35)} {line(cx + 4.0, ny + 11)} Z", fill="#D6B98C", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 33.5, wy + 5.8, 67.0, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 34.5, wy, 69.0, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 5.8, wy - 1.4, 11.6, 11.4, 3.2), fill="#D8BA8E", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 2.9, wy + 1.4, 5.8, 5.8, 1.4), fill=TR_BELT, bone_id="torso"),
        Prim(d=" ".join(ellipse_d(bx, by, 2.5, 2.5) for bx in (cx - 12.8, cx + 12.8) for by in (wy + 17.5, wy + 33.5)), fill=HORN_DK, bone_id="torso"),
        Prim(d=" ".join(ellipse_d(bx - 0.7, by - 0.7, 0.9, 0.85) for bx in (cx - 12.8, cx + 12.8) for by in (wy + 17.5, wy + 33.5)), fill=HORN_HI, bone_id="torso"),
        Prim(d=f"{move(cx - 40.0, hem_y - 3)} {quad(cx, hem_y + 4, cx + 40.0, hem_y - 3)} {line(cx + 40.0, hem_y + 1)} {quad(cx, hem_y + 9, cx - 40.0, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
    ])


def snow_leopard_coffee_cup_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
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
        Prim(d=ellipse_d(cx - 5.2, cy - 0.8, 4.8, 3.6), fill=SL_PW_MID, bone_id="torso"),
        Prim(d=ellipse_d(cx + 0.8, cy + 1.8, 3.4, 2.3), fill=SL_PW_HI, bone_id="torso"),
        Prim(d=ellipse_d(cx - 0.2, cy + 4.4, 2.8, 2.0), fill=SL_PW_MID, bone_id="torso"),
        Prim(d=f"{move(cx - 2.0, cy - 14.5)} {quad(cx - 5.5, cy - 22.0, cx - 0.5, cy - 28.5)} {quad(cx - 2.0, cy - 21.5, cx + 1.0, cy - 14.5)} Z", fill=CREAM_HI, opacity=0.68, bone_id="torso"),
        Prim(d=f"{move(cx + 2.6, cy - 13.5)} {quad(cx + 6.2, cy - 19.0, cx + 3.0, cy - 24.5)} {quad(cx + 3.4, cy - 18.8, cx + 0.8, cy - 13.5)} Z", fill=CREAM_HI, opacity=0.46, bone_id="torso"),
    ])


def snow_leopard_beret_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    """True 3D Parisian wool beret hugging #21 Snow Leopard's round-eared crown."""
    cx = 128.0
    if ang == "front":
        band_d = f"{move(cx - 33.0, 81.5)} {quad(cx, 74.0, cx + 33.0, 77.5)} {line(cx + 32.0, 82.8)} {quad(cx, 79.6, cx - 32.0, 86.4)} Z"
        sh_d = f"{move(cx - 32.0, 86.4)} {quad(cx, 79.6, cx + 32.0, 82.8)} {quad(cx, 83.6, cx - 32.0, 90.0)} Z"
        dome_d = (
            f"{move(cx - 34.5, 81.5)} {cubic(cx - 44.5, 68.0, cx - 27.5, 53.0, cx + 2.0, 53.5)} "
            f"{cubic(cx + 30.5, 54.0, cx + 45.5, 65.0, cx + 34.5, 77.5)} {quad(cx, 74.0, cx - 34.5, 81.5)} Z"
        )
        hi_d = f"{move(cx - 29.0, 72.0)} {cubic(cx - 22.5, 60.0, cx - 2.0, 57.0, cx + 17.0, 61.0)} {cubic(cx, 62.0, cx - 15.0, 65.0, cx - 24.0, 73.0)} Z"
        stem_d = f"{move(cx + 1.5, 54.0)} {quad(cx + 4.8, 47.0, cx + 10.4, 47.8)} {quad(cx + 11.0, 50.0, cx + 8.6, 50.6)} {quad(cx + 5.6, 50.2, cx + 4.5, 54.6)} Z"
        return SpeciesFit(z_offset=-88, paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.22),
            Prim(d=dome_d, grad=lin_grad(cx - 41, 53, cx + 41, 83, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.30),
            Prim(d=band_d, grad=lin_grad(cx - 33, 74, cx + 33, 86, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])
    if ang in ("3q", "prof"):
        dx = -2.0 if ang == "3q" else -4.0
        dy = 3.5
        band_d = f"{move(89.5 + dx, 81.5 + dy)} {quad(125.0 + dx, 73.5 + dy, 161.0 + dx, 79.5 + dy)} {line(159.5 + dx, 84.8 + dy)} {quad(125.0 + dx, 79.0 + dy, 90.5 + dx, 86.8 + dy)} Z"
        sh_d = f"{move(90.5 + dx, 86.8 + dy)} {quad(125.0 + dx, 79.0 + dy, 159.5 + dx, 84.8 + dy)} {quad(125.0 + dx, 83.4 + dy, 90.5 + dx, 90.2 + dy)} Z"
        dome_d = (
            f"{move(88.5 + dx, 81.5 + dy)} {cubic(74.5 + dx, 70.0 + dy, 87.0 + dx, 53.0 + dy, 120.0 + dx, 53.5 + dy)} "
            f"{cubic(150.0 + dx, 54.0 + dy, 171.0 + dx, 65.0 + dy, 162.0 + dx, 79.5 + dy)} {quad(125.0 + dx, 73.5 + dy, 88.5 + dx, 81.5 + dy)} Z"
        )
        hi_d = f"{move(90.5 + dx, 70.5 + dy)} {cubic(98.5 + dx, 59.0 + dy, 123.5 + dx, 57.2 + dy, 142.5 + dx, 62.0 + dy)} {cubic(122.0 + dx, 62.0 + dy, 105.0 + dx, 65.0 + dy, 95.0 + dx, 72.5 + dy)} Z"
        stem_d = f"{move(116.0 + dx, 54.0 + dy)} {quad(112.5 + dx, 47.0 + dy, 107.0 + dx, 48.0 + dy)} {quad(107.0 + dx, 50.2 + dy, 109.6 + dx, 50.6 + dy)} {quad(113.0 + dx, 50.2 + dy, 114.4 + dx, 54.8 + dy)} Z"
        return SpeciesFit(z_offset=-88, paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.24),
            Prim(d=dome_d, grad=lin_grad(76 + dx, 53 + dy, 166 + dx, 84 + dy, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.30),
            Prim(d=band_d, grad=lin_grad(89 + dx, 73 + dy, 161 + dx, 87 + dy, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])
    sh_d = f"{move(cx - 33.5, 86.5)} {quad(cx, 80.2, cx + 33.5, 84.5)} {quad(cx, 85.6, cx - 33.5, 90.6)} Z"
    band_d = f"{move(cx - 34.0, 81.5)} {quad(cx, 75.2, cx + 34.0, 79.4)} {line(cx + 33.3, 85.0)} {quad(cx, 81.0, cx - 33.3, 87.0)} Z"
    dome_d = (
        f"{move(cx - 35.0, 81.5)} {cubic(cx - 45.0, 67.5, cx - 28.0, 53.5, cx + 2.0, 54.0)} "
        f"{cubic(cx + 30.0, 54.5, cx + 46.0, 65.5, cx + 35.0, 79.4)} {quad(cx, 75.2, cx - 35.0, 81.5)} Z"
    )
    hi_d = f"{move(cx - 28.5, 71.5)} {cubic(cx - 22.0, 59.5, cx - 2.0, 57.0, cx + 16.5, 60.5)} {cubic(cx, 61.5, cx - 15.0, 64.5, cx - 23.5, 72.5)} Z"
    stem_d = f"{move(cx - 1.5, 54.5)} {quad(cx - 4.8, 48.0, cx - 10.2, 48.8)} {quad(cx - 10.8, 51.0, cx - 8.6, 51.6)} {quad(cx - 5.6, 51.2, cx - 4.5, 55.4)} Z"
    return SpeciesFit(z_offset=0, paths=[
        Prim(d=sh_d, fill="#2E1C28", opacity=0.24),
        Prim(d=dome_d, grad=lin_grad(cx - 42, 54, cx + 42, 84, "accent_primary:+0.22", "accent_primary:-0.04", "accent_primary:-0.28")),
        Prim(d=hi_d, fill=CREAM_HI, opacity=0.22),
        Prim(d=band_d, grad=lin_grad(cx - 33, 75, cx + 33, 87, "accent_primary:-0.18", "accent_primary:-0.36")),
        Prim(d=stem_d, fill="accent_primary:-0.36"),
    ])
