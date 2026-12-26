"""Gold-standard Mobbin-grounded multi-angle fits & bare anatomy for #22 Stegosaurus.

- Deep teal-sage herbivore silhouette, warm cream belly, anchored terracotta dorsal plates & 4-spike thagomizer tail
- Outward-flared arms with waist air gap (FRONT/BACK) & bent near arm + cast shadow + far arm (3/4 R/PROFILE)
- Tailored A-line trench coat (terracotta placket) + cuff straps + dino claws + held mug
- True 3D-coherent Parisian wool beret snugly hugging the narrow tapered stegosaurus crown:
    ALL 4 angles: beret(150) > markings(64) > head(60) > dorsal plates(58)
- Exact GROUND_Y=318.0 dead-flat soles (bare dino claws + hiking boots), zero duplicate sneaker, 0 strokes
"""

from __future__ import annotations

from ...geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d
from ...schema import CREAM_HI, Prim, SpeciesFit, lin_grad
from ...species_registry import SpeciesSpec

ST_HI = "#6B9E97"
ST_MID = "#4F827B"
ST_LO = "#335954"
ST_FAR = "#2A4A46"
ST_BL_HI = "#F8F6EC"
ST_BL_MID = "#E8E4D4"
ST_BL_LO = "#C6C0AA"
ST_CL_HI = "#5A8B84"
ST_CL_MID = "#44706A"
ST_CL_LO = "#2B4A46"
ST_CL_FAR = "#335651"

TR_HI = "#EAD3AD"
TR_MID = "#CFAF83"
TR_LO = "#A38155"
TR_DK = "#7A5B37"
TR_BELT = "#B38E60"
TR_SH = "#332320"
HORN_DK = "#4A2E26"
HORN_HI = "#9C7458"
PLACKET = "#C9674E"


def stego_claw_prims(
    px: float, py: float, *, bone_id: str, facing: str = "3q", far: bool = False, scale: float = 1.0,
) -> list[Prim]:
    hi = ST_CL_FAR if far else ST_CL_HI
    mid = ST_CL_FAR if far else ST_CL_MID
    lo = "#203835" if far else ST_CL_LO
    cl_tip = "#DED6BF" if far else "#F5EFE0"
    s = scale
    if facing == "back":
        d = (
            f"{move(px - 7.0 * s, py - 3.8 * s)} "
            f"{cubic(px - 9.2 * s, py + 1.8 * s, px - 8.2 * s, py + 8.8 * s, px - 1.6 * s, py + 10.4 * s)} "
            f"{cubic(px + 2.8 * s, py + 10.8 * s, px + 8.2 * s, py + 8.8 * s, px + 8.0 * s, py + 1.8 * s)} "
            f"{cubic(px + 8.0 * s, py - 1.6 * s, px + 5.8 * s, py - 4.0 * s, px + 5.2 * s, py - 4.0 * s)} Z"
        )
        return [
            Prim(d=d, grad=lin_grad(px - 8 * s, py - 4 * s, px + 8 * s, py + 10 * s, hi, mid, lo), bone_id=bone_id),
            Prim(d=ellipse_d(px - 2.0 * s, py + 1.4 * s, 2.8 * s, 3.6 * s), fill=CREAM_HI, opacity=0.10 if far else 0.16, bone_id=bone_id),
        ]
    d = (
        f"{move(px - 6.6 * s, py - 4.2 * s)} "
        f"{cubic(px - 8.8 * s, py + 2.0 * s, px - 5.8 * s, py + 9.2 * s, px + 1.6 * s, py + 10.2 * s)} "
        f"{cubic(px + 7.6 * s, py + 10.6 * s, px + 10.0 * s, py + 6.0 * s, px + 9.4 * s, py + 1.6 * s)} "
        f"{cubic(px + 12.0 * s, py + 0.4 * s, px + 11.2 * s, py - 4.0 * s, px + 7.2 * s, py - 3.6 * s)} "
        f"{line(px + 5.8 * s, py - 4.2 * s)} Z"
    )
    claws = f"{ellipse_d(px + 2.6 * s, py + 9.4 * s, 1.5 * s, 2.0 * s)} {ellipse_d(px + 6.4 * s, py + 8.2 * s, 1.4 * s, 1.8 * s)}"
    return [
        Prim(d=d, grad=lin_grad(px - 8 * s, py - 4 * s, px + 11 * s, py + 10 * s, hi, mid, lo), bone_id=bone_id),
        Prim(d=claws, fill=cl_tip, bone_id=bone_id),
        Prim(d=ellipse_d(px - 1.2 * s, py + 1.6 * s, 3.0 * s, 3.6 * s), fill=CREAM_HI, opacity=0.10 if far else 0.18, bone_id=bone_id),
    ]


def stego_bare_torso(s: SpeciesSpec, ang: str) -> list[Prim]:
    cx, ny, wy, cy = 128.0, s.neck_y - 7.0, s.waist_y, s.crotch_y + 6.0
    if ang == "prof":
        body = (
            f"{move(112, ny)} {cubic(93, ny + 14, 88, wy - 2, 94, cy - 10)} "
            f"{cubic(100, cy + 9, 138, cy + 9, 156, cy - 10)} "
            f"{cubic(166, wy + 8, 160, ny + 18, 143, ny)} Z"
        )
        bib = f"{move(134, ny + 4)} {cubic(156, ny + 16, 164, wy, 155, cy - 12)} {cubic(146, cy - 5, 136, wy + 9, 134, ny + 4)} Z"
        return [
            Prim(d=body, grad=lin_grad(90, ny, 163, cy, ST_HI, ST_MID, ST_LO)),
            Prim(d=bib, grad=lin_grad(134, ny + 4, 162, cy - 10, ST_BL_HI, ST_BL_MID, ST_BL_LO)),
            Prim(d=f"{move(112, ny)} {quad(128, ny + 13, 143, ny)} Z", fill=TR_SH, opacity=0.22),
        ]
    if ang == "3q":
        body = (
            f"{move(cx - 20, ny)} {cubic(cx - 37, ny + 12, cx - 42, wy + 3, cx - 38, cy - 9)} "
            f"{cubic(cx - 33, cy + 9, cx + 30, cy + 9, cx + 37, cy - 9)} "
            f"{cubic(cx + 42, wy + 3, cx + 36, ny + 13, cx + 20, ny)} Z"
        )
        bib = (
            f"{move(cx - 5, ny + 4)} {cubic(cx + 21, ny + 12, cx + 33, wy + 6, cx + 25, cy - 9)} "
            f"{cubic(cx + 11, cy + 3, cx - 10, cy - 2, cx - 13, wy + 2)} {cubic(cx - 14, ny + 20, cx - 10, ny + 10, cx - 5, ny + 4)} Z"
        )
        return [
            Prim(d=body, grad=lin_grad(cx - 41, ny, cx + 41, cy, ST_HI, ST_MID, ST_LO)),
            Prim(d=bib, grad=lin_grad(cx - 11, ny + 4, cx + 28, cy - 5, ST_BL_HI, ST_BL_MID, ST_BL_LO)),
            Prim(d=f"{move(cx - 19, ny)} {quad(cx + 3, ny + 14, cx + 20, ny)} Z", fill=TR_SH, opacity=0.22),
        ]
    body = (
        f"{move(cx - 21, ny)} {cubic(cx - 37, ny + 12, cx - 43, wy + 6, cx - 39, cy - 9)} "
        f"{cubic(cx - 33, cy + 9, cx + 33, cy + 9, cx + 39, cy - 9)} "
        f"{cubic(cx + 43, wy + 6, cx + 37, ny + 12, cx + 21, ny)} Z"
    )
    prims = [Prim(d=body, grad=lin_grad(cx - 41, ny, cx + 41, cy, ST_HI, ST_MID, ST_LO))]
    if ang == "front":
        prims.append(Prim(
            d=f"{move(cx - 16, ny + 4)} {cubic(cx - 28, ny + 22, cx - 28, cy - 15, cx, cy - 1)} {cubic(cx + 28, cy - 15, cx + 28, ny + 22, cx + 16, ny + 4)} Z",
            grad=lin_grad(cx - 23, ny + 4, cx + 23, cy - 1, ST_BL_HI, ST_BL_MID, ST_BL_LO),
        ))
    else:
        prims.append(Prim(d=ellipse_d(cx - 11, wy - 6, 14, 22), fill=ST_HI, opacity=0.22))
    prims.append(Prim(d=f"{move(cx - 21, ny)} {quad(cx, ny + 13, cx + 21, ny)} Z", fill=TR_SH, opacity=0.20))
    return prims


def stego_bare_legs_and_feet(s: SpeciesSpec, ang: str) -> list[Prim]:
    cx = 128.0
    if ang == "3q":
        pairs = ((116.0, 318.0, True), (138.0, 318.0, False))
        hw_top, hw_bot = 9.6, 5.6
    elif ang == "prof":
        pairs = ((124.0, 318.0, True), (130.0, 318.0, False))
        hw_top, hw_bot = 9.4, 5.6
    else:
        pairs = ((cx - 16.0, 318.0, False), (cx + 16.0, 318.0, False))
        hw_top, hw_bot = 11.4, 8.8
    out: list[Prim] = []
    for lx, sy, is_far in pairs:
        f_hi = ST_FAR if is_far else ST_HI
        f_mid = ST_FAR if is_far else ST_MID
        ft = ST_CL_FAR if is_far else ST_CL_MID
        leg_d = (
            f"{move(lx - hw_top, 240)} {cubic(lx - hw_top - 0.5, 268, lx - hw_bot - 1.0, 290, lx - hw_bot, sy - 8)} "
            f"{line(lx + hw_bot, sy - 8)} {cubic(lx + hw_bot + 1.0, 290, lx + hw_top + 0.5, 268, lx + hw_top, 240)} Z"
        )
        out.append(Prim(d=leg_d, grad=lin_grad(lx - hw_top, 240, lx + hw_top, sy - 8, f_hi, f_mid, ST_LO), bone_id="hips"))
        if ang in ("3q", "prof"):
            ft_d = f"{move(lx - 6.2, sy)} {line(lx - 5.6, sy - 10.6)} {cubic(lx + 0.8, sy - 12.6, lx + 15.2, sy - 9.6, lx + 16.2, sy)} Z"
            out.append(Prim(d=ft_d, fill=ft, bone_id="hips"))
            out.append(Prim(d=rounded_rect_d(lx - 6.2, sy - 2.2, 22.4, 2.2, 1.0), fill="#1E3431", opacity=0.45, bone_id="hips"))
        else:
            out.append(Prim(d=rounded_rect_d(lx - 11.0, sy - 11.0, 22.0, 11.0, 5.2), fill=ft, bone_id="hips"))
    return out


def stego_bare_arms(s: SpeciesSpec, ang: str) -> list[Prim]:
    ny, sy = s.neck_y, s.shoulder_y + 4.0
    if ang == "3q":
        far = [
            Prim(d=f"{move(148, ny + 8)} {cubic(163, ny + 14, 172, sy + 26, 171, sy + 43)} {line(157, sy + 45)} {cubic(156, sy + 29, 152, sy + 18, 148, ny + 8)} Z", fill=ST_FAR, bone_id="arm_r"),
            *stego_claw_prims(164.5, sy + 46.5, bone_id="arm_r", facing="3q", far=True, scale=0.86),
        ]
        near = [
            Prim(d=f"{move(107, ny + 7)} {cubic(89, ny + 12, 78, sy + 26, 81, sy + 43)} {cubic(83, sy + 52, 90, sy + 57, 99, sy + 59)} {line(115, sy + 55)} {cubic(107, sy + 43, 105, sy + 30, 107, ny + 7)} Z", grad=lin_grad(80, ny + 7, 115, sy + 59, ST_HI, ST_MID, ST_LO), bone_id="arm_l"),
            *stego_claw_prims(106.5, sy + 60.0, bone_id="arm_l", facing="3q", scale=0.94),
        ]
        return far + near
    if ang == "prof":
        return [
            Prim(d=f"{move(117, ny + 8)} {cubic(102, ny + 13, 96, sy + 26, 102, sy + 42)} {cubic(108, sy + 52, 126, sy + 56, 146, sy + 52)} {line(145, sy + 37)} {cubic(131, sy + 37, 126, sy + 31, 127, ny + 16)} Z", grad=lin_grad(98, ny + 8, 146, sy + 54, ST_HI, ST_MID, ST_LO), bone_id="arm_l"),
            *stego_claw_prims(152.0, sy + 44.0, bone_id="arm_l", facing="3q", scale=0.92),
        ]
    out: list[Prim] = []
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        sx = 128.0 + side * 26.5
        wx = 128.0 + side * 47.0
        wy = sy + 46.0
        d = f"{move(sx, ny + 7)} {cubic(sx + side * 16, ny + 11, wx + side * 6, sy + 21, wx + side * 6, wy)} {line(wx - side * 8, wy)} {cubic(wx - side * 6, sy + 27, sx - side * 2, sy + 18, sx, ny + 7)} Z"
        out.append(Prim(d=d, grad=lin_grad(sx - 8, ny + 7, wx + 8, wy, ST_HI if side < 0 else ST_MID, ST_MID, ST_LO), bone_id=bid))
        out.extend(stego_claw_prims(wx - side * 1.0, wy + 4.5, bone_id=bid, facing="back" if ang == "back" else "3q", scale=0.90))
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
        *stego_claw_prims(109.2, sy + 62.5, bone_id="arm_l", facing="3q", scale=0.96),
    ]


def _trench_sleeve_3q_far(ny: float, sy: float) -> list[Prim]:
    far_sl = f"{move(148.0, ny + 6.0)} {cubic(163.0, ny + 13.0, 174.0, sy + 21.0, 175.0, sy + 35.0)} {quad(175.5, sy + 44.0, 170.5, sy + 49.0)} {line(156.5, sy + 47.0)} {cubic(155.5, sy + 32.0, 151.5, sy + 18.0, 148.0, ny + 6.0)} Z"
    return [
        Prim(d=far_sl, grad=lin_grad(150.0, ny + 6.0, 175.0, sy + 49.0, TR_MID, TR_LO, "#684B2C"), bone_id="arm_r"),
        Prim(d=rounded_rect_d(156.2, sy + 42.0, 16.8, 7.2, 3.0), fill="#5E4326", bone_id="arm_r"),
        Prim(d=rounded_rect_d(157.5, sy + 39.2, 12.6, 3.6, 1.6), fill=TR_BELT, bone_id="arm_r"),
        *stego_claw_prims(165.5, sy + 50.5, bone_id="arm_r", facing="3q", far=True, scale=0.86),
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
        *stego_claw_prims(154.5, sy + 44.0, bone_id="arm_l", facing="3q", scale=0.94),
    ]


def _trench_sleeves_back(s: SpeciesSpec, ny: float, sy: float) -> list[Prim]:
    out: list[Prim] = []
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        sx = 128.0 + side * 26.5
        wx = 128.0 + side * 47.0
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
            *stego_claw_prims(wx, wy + 5.0, bone_id=bid, facing="back", scale=0.90),
        ])
    return out


def stego_trench_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    cx, ny, sy, wy, hem_y = 128.0, s.neck_y + (1.0 if ang != "back" else 0.0), s.shoulder_y + 4.0, s.waist_y - 3.0, 274.0
    if ang == "3q":
        coat_d = (
            f"{move(cx - 21.0, ny + 1.2)} {cubic(cx - 33.5, ny + 5.5, cx - 36.5, wy - 10.0, cx - 35.5, wy + 3.5)} "
            f"{cubic(cx - 40.5, wy + 22.0, cx - 46.5, hem_y - 14.0, cx - 44.5, hem_y)} "
            f"{quad(cx + 6.0, hem_y + 9.0, cx + 43.0, hem_y - 1.5)} "
            f"{cubic(cx + 46.5, hem_y - 22.0, cx + 40.5, wy + 18.0, cx + 35.5, wy + 2.0)} "
            f"{cubic(cx + 37.5, wy - 14.0, cx + 31.5, ny + 6.0, cx + 19.5, ny + 1.2)} Z"
        )
        right_sh = f"{move(cx + 20.5, ny + 16.0)} {cubic(cx + 33.5, wy - 8.0, cx + 40.5, hem_y - 24.0, cx + 41.5, hem_y - 2.0)} {line(cx + 26.5, hem_y + 3.0)} {cubic(cx + 26.5, hem_y - 26.0, cx + 22.5, wy + 4.0, cx + 20.5, ny + 16.0)} Z"
        return SpeciesFit(paths=[
            *_trench_sleeve_3q_far(ny, sy),
            Prim(d=coat_d, grad=lin_grad(cx - 46, ny, cx + 46, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
            Prim(d=right_sh, fill=TR_SH, opacity=0.16, bone_id="torso"),
            Prim(d=f"{move(cx - 19, ny)} {quad(cx + 4, ny + 15, cx + 20, ny)} Z", fill=TR_SH, opacity=0.22, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 4.0, ny + 10.0, 11.8, hem_y - ny - 7.0, 2.0), fill=PLACKET, bone_id="torso"),
            Prim(d=f"{move(cx - 11, ny + 2)} {line(cx - 2, ny + 28)} {line(cx + 5.5, ny + 34)} {line(cx + 5.5, ny + 11)} Z", fill="#F0DBB8", bone_id="torso"),
            Prim(d=f"{move(cx + 20, ny + 2)} {line(cx + 21, ny + 28)} {line(cx + 15, ny + 34)} {line(cx + 15, ny + 11)} Z", fill="#D6B98C", bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 35.0, wy + 5.8, 70.5, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 36.0, wy, 72.5, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 3.0, wy - 1.4, 11.2, 11.4, 3.2), fill="#D8BA8E", bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 5.8, wy + 1.4, 5.8, 5.8, 1.4), fill=TR_BELT, bone_id="torso"),
            Prim(d=" ".join(ellipse_d(bx, by, 2.6, 2.6) for bx in (cx - 1.5, cx + 20.5) for by in (wy + 17.5, wy + 33.5)), fill=HORN_DK, bone_id="torso"),
            Prim(d=" ".join(ellipse_d(bx - 0.7, by - 0.7, 0.9, 0.85) for bx in (cx - 1.5, cx + 20.5) for by in (wy + 17.5, wy + 33.5)), fill=HORN_HI, bone_id="torso"),
            Prim(d=f"{move(cx - 43.5, hem_y - 3)} {quad(cx + 4, hem_y + 4, cx + 41.5, hem_y - 3)} {line(cx + 41.5, hem_y + 1)} {quad(cx + 4, hem_y + 9, cx - 43.5, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
            *_trench_sleeve_3q_near(ny, sy),
        ])
    if ang == "prof":
        coat_d = (
            f"{move(112.0, ny + 1.2)} {cubic(94.5, ny + 6.5, 91.5, wy - 8.0, 95.5, wy + 4.0)} "
            f"{cubic(87.5, wy + 24.0, 83.5, hem_y - 14.0, 87.5, hem_y)} "
            f"{quad(128.0, hem_y + 8.0, 166.0, hem_y - 1.0)} "
            f"{cubic(169.5, hem_y - 20.0, 165.5, wy + 18.0, 158.5, wy + 2.0)} "
            f"{cubic(161.5, wy - 16.0, 155.5, ny + 14.0, 142.0, ny + 1.2)} Z"
        )
        return SpeciesFit(paths=[
            Prim(d=coat_d, grad=lin_grad(85.5, ny, 168.5, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
            Prim(d=f"{move(112, ny)} {quad(128, ny + 14, 143, ny)} Z", fill=TR_SH, opacity=0.22, bone_id="torso"),
            Prim(d=f"{move(144, ny + 1)} {line(154, ny + 1)} {line(159, ny + 26)} {line(148, ny + 27)} Z", fill=PLACKET, bone_id="torso"),
            Prim(d=f"{move(133, ny + 2)} {line(147, ny + 2)} {line(157, ny + 28)} {line(141, ny + 34)} Z", fill="#F0DBB8", bone_id="torso"),
            Prim(d=rounded_rect_d(94.0, wy + 5.6, 64.0, 3.6, 1.5), fill=TR_SH, opacity=0.20, bone_id="torso"),
            Prim(d=rounded_rect_d(93.5, wy, 64.5, 8.4, 3.6), fill=TR_BELT, bone_id="torso"),
            Prim(d=rounded_rect_d(146.5, wy - 1.2, 10.0, 10.8, 3.0), fill="#D8BA8E", bone_id="torso"),
            Prim(d=rounded_rect_d(131.0, wy + 19.0, 21.5, 5.4, 2.2), fill=TR_DK, opacity=0.68, bone_id="torso"),
            Prim(d=f"{move(87.5, hem_y - 3)} {quad(128, hem_y + 4, 164.5, hem_y - 3)} {line(164.5, hem_y + 1)} {quad(128, hem_y + 8, 87.5, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
            *_trench_sleeve_prof_near(ny, sy),
        ])
    coat_d = (
        f"{move(cx - 21.0, ny)} {cubic(cx - 33.5, ny + 5.5, cx - 36.5, wy - 10.0, cx - 35.5, wy + 4.0)} "
        f"{cubic(cx - 41.5, wy + 22.0, cx - 46.5, hem_y - 16.0, cx - 44.0, hem_y)} "
        f"{quad(cx, hem_y + 8.0, cx + 44.0, hem_y)} "
        f"{cubic(cx + 46.5, hem_y - 16.0, cx + 41.5, wy + 22.0, cx + 35.5, wy + 4.0)} "
        f"{cubic(cx + 36.5, wy - 10.0, cx + 33.5, ny + 5.5, cx + 21.0, ny)} Z"
    )
    return SpeciesFit(paths=[
        Prim(d=coat_d, grad=lin_grad(cx - 45, ny, cx + 45, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
        *_trench_sleeves_back(s, ny, sy),
        Prim(d=f"{move(cx - 33.5, ny + 22)} {quad(cx, ny + 38, cx + 33.5, ny + 22)} {line(cx + 31.5, ny + 27)} {quad(cx, ny + 42, cx - 31.5, ny + 27)} Z", fill=TR_SH, opacity=0.18, bone_id="torso"),
        Prim(d=f"{move(cx - 33.5, ny + 2)} {quad(cx, ny + 18, cx + 33.5, ny + 2)} {line(cx + 33.5, ny + 23)} {quad(cx, ny + 37, cx - 33.5, ny + 23)} Z", grad=lin_grad(cx - 33, ny + 2, cx + 33, ny + 36, "#F0DAB5", TR_MID), bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 1.4, hem_y - 34, 2.8, 35, 1.2), fill=TR_DK, opacity=0.55, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 35.0, wy + 5.8, 70.0, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 36.5, wy, 73.0, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
        Prim(d=f"{move(cx - 4.6, wy + 5.0)} {line(cx - 13.5, wy + 24.5)} {line(cx - 5.8, wy + 26.5)} {line(cx + 0.5, wy + 6.0)} Z", fill=TR_LO, bone_id="torso"),
        Prim(d=f"{move(cx + 4.6, wy + 5.0)} {line(cx + 14.0, wy + 24.5)} {line(cx + 6.2, wy + 26.5)} {line(cx - 0.5, wy + 6.0)} Z", fill=TR_DK, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 5.4, wy - 0.8, 10.8, 9.8, 3.4), fill="#C9A87C", bone_id="torso"),
        Prim(d=f"{move(cx - 30, ny + 8)} {quad(cx - 12, ny + 14, cx - 2, ny + 16)} {quad(cx - 14, ny + 18, cx - 30, ny + 13)} Z", fill=CREAM_HI, opacity=0.22, bone_id="torso"),
    ])


def stego_front_trench_fit(s: SpeciesSpec) -> SpeciesFit:
    cx, ny, sy, wy, hem_y = 128.0, s.neck_y, s.shoulder_y + 4.0, s.waist_y - 3.0, 274.0
    coat_d = (
        f"{move(cx - 21, ny)} {cubic(cx - 33.5, ny + 5.5, cx - 36.5, wy - 10, cx - 35.5, wy + 4)} "
        f"{cubic(cx - 41.5, wy + 24, cx - 46.5, hem_y - 14, cx - 43.5, hem_y)} "
        f"{quad(cx, hem_y + 8, cx + 43.5, hem_y)} "
        f"{cubic(cx + 46.5, hem_y - 14, cx + 41.5, wy + 24, cx + 35.5, wy + 4)} "
        f"{cubic(cx + 36.5, wy - 10, cx + 33.5, ny + 5.5, cx + 21, ny)} Z"
    )
    sl_l = f"{move(cx - 25.5, ny + 3.5)} {cubic(cx - 42.5, ny + 9, cx - 52.5, sy + 24, cx - 51.5, sy + 46)} {line(cx - 36.5, sy + 47)} {cubic(cx - 35.5, sy + 29, cx - 31.5, sy + 18, cx - 25.5, ny + 3.5)} Z"
    sl_r = f"{move(cx + 25.5, ny + 3.5)} {cubic(cx + 43.5, ny + 9, cx + 56.5, sy + 20, cx + 57.5, sy + 40)} {line(cx + 42.5, sy + 44)} {cubic(cx + 40.5, sy + 27, cx + 33.5, sy + 18, cx + 25.5, ny + 3.5)} Z"
    return SpeciesFit(paths=[
        Prim(d=sl_l, grad=lin_grad(cx - 52, ny + 3.5, cx - 25, sy + 47, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=rounded_rect_d(cx - 53.0, sy + 41.0, 17.8, 7.6, 3.0), fill=TR_DK, bone_id="arm_l"),
        Prim(d=rounded_rect_d(cx - 51.5, sy + 38.2, 12.4, 3.8, 1.6), fill=TR_BELT, bone_id="arm_l"),
        *stego_claw_prims(cx - 44.0, sy + 52.0, bone_id="arm_l", facing="back", scale=0.90),
        Prim(d=sl_r, grad=lin_grad(cx + 25, ny + 3.5, cx + 58, sy + 44, TR_MID, TR_LO, TR_DK), bone_id="arm_r"),
        Prim(d=rounded_rect_d(cx + 41.0, sy + 36.0, 17.8, 7.6, 3.0), fill=TR_DK, bone_id="arm_r"),
        Prim(d=rounded_rect_d(cx + 42.5, sy + 33.2, 12.4, 3.8, 1.6), fill=TR_BELT, bone_id="arm_r"),
        *stego_claw_prims(cx + 50.5, sy + 47.0, bone_id="arm_r", facing="3q", scale=0.90),
        Prim(d=coat_d, grad=lin_grad(cx - 45, ny, cx + 45, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
        Prim(d=f"{move(cx - 20, ny)} {quad(cx, ny + 14, cx + 20, ny)} Z", fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 5.8, ny + 12, 11.6, hem_y - ny - 9, 2.0), fill=PLACKET, bone_id="torso"),
        Prim(d=f"{move(cx - 19, ny + 1)} {line(cx - 11, ny + 30)} {line(cx - 4.2, ny + 35)} {line(cx - 4.2, ny + 11)} Z", fill="#F0DBB8", bone_id="torso"),
        Prim(d=f"{move(cx + 19, ny + 1)} {line(cx + 11, ny + 30)} {line(cx + 4.2, ny + 35)} {line(cx + 4.2, ny + 11)} Z", fill="#D6B98C", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 35.5, wy + 5.8, 71.0, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 36.5, wy, 73.0, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 6.0, wy - 1.4, 12.0, 11.4, 3.2), fill="#D8BA8E", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 3.0, wy + 1.4, 6.0, 5.8, 1.4), fill=TR_BELT, bone_id="torso"),
        Prim(d=" ".join(ellipse_d(bx, by, 2.6, 2.6) for bx in (cx - 13.5, cx + 13.5) for by in (wy + 17.5, wy + 33.5)), fill=HORN_DK, bone_id="torso"),
        Prim(d=" ".join(ellipse_d(bx - 0.7, by - 0.7, 0.9, 0.85) for bx in (cx - 13.5, cx + 13.5) for by in (wy + 17.5, wy + 33.5)), fill=HORN_HI, bone_id="torso"),
        Prim(d=f"{move(cx - 42.5, hem_y - 3)} {quad(cx, hem_y + 4, cx + 42.5, hem_y - 3)} {line(cx + 42.5, hem_y + 1)} {quad(cx, hem_y + 9, cx - 42.5, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
    ])


def stego_coffee_cup_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    if ang == "back":
        return SpeciesFit(hidden=True)
    sy = s.shoulder_y + 4.0
    cx, cy = (160.5, sy + 40.5) if ang == "prof" else (168.0, sy + 45.2)
    return SpeciesFit(paths=[
        Prim(d=f"{move(cx - 7.5, cy - 7.5)} {cubic(cx - 14.5, cy - 6.5, cx - 14.5, cy + 5.5, cx - 6.8, cy + 6.2)} {line(cx - 6.8, cy + 3.2)} {cubic(cx - 10.6, cy + 2.4, cx - 10.6, cy - 3.6, cx - 6.8, cy - 4.4)} Z", fill="#C9B79F", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 8.2, cy - 9.8, 16.4, 18.6, 4.2), grad=lin_grad(cx - 8, cy - 10, cx + 8, cy + 9, CREAM_HI, "#F5EADC", "#C9B79F"), bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 8.6, cy - 3.8, 17.2, 8.0, 1.6), fill=PLACKET, bone_id="torso"),
        Prim(d=ellipse_d(cx, cy - 9.8, 8.2, 2.7), fill="#6B3F28", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 6.2, cy - 7.8, 2.8, 12.6, 1.2), fill=CREAM_HI, opacity=0.45, bone_id="torso"),
        Prim(d=ellipse_d(cx - 5.2, cy - 0.8, 4.8, 3.6), fill=ST_CL_MID, bone_id="torso"),
        Prim(d=ellipse_d(cx + 0.8, cy + 1.8, 3.4, 2.3), fill=ST_CL_HI, bone_id="torso"),
        Prim(d=ellipse_d(cx - 0.2, cy + 4.4, 2.8, 2.0), fill=ST_CL_MID, bone_id="torso"),
        Prim(d=f"{move(cx - 2.0, cy - 14.5)} {quad(cx - 5.5, cy - 22.0, cx - 0.5, cy - 28.5)} {quad(cx - 2.0, cy - 21.5, cx + 1.0, cy - 14.5)} Z", fill=CREAM_HI, opacity=0.68, bone_id="torso"),
        Prim(d=f"{move(cx + 2.6, cy - 13.5)} {quad(cx + 6.2, cy - 19.0, cx + 3.0, cy - 24.5)} {quad(cx + 3.4, cy - 18.8, cx + 0.8, cy - 13.5)} Z", fill=CREAM_HI, opacity=0.46, bone_id="torso"),
    ])


def stego_beret_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    """True 3D Parisian wool beret snugly seated on #22 Stegosaurus's narrow skull (z=150 > plates=58)."""
    cx = 128.0
    if ang == "front":
        dy = 5.5
        band_d = f"{move(cx - 28.5, 74.0 + dy)} {quad(cx, 67.5 + dy, cx + 28.5, 71.0 + dy)} {line(cx + 27.8, 76.2 + dy)} {quad(cx, 72.8 + dy, cx - 27.8, 79.0 + dy)} Z"
        sh_d = f"{move(cx - 27.8, 79.0 + dy)} {quad(cx, 72.8 + dy, cx + 27.8, 76.2 + dy)} {quad(cx, 77.0 + dy, cx - 27.8, 82.6 + dy)} Z"
        dome_d = (
            f"{move(cx - 30.0, 74.0 + dy)} {cubic(cx - 41.0, 56.0 + dy, cx - 26.0, 39.5 + dy, cx + 1.0, 40.0 + dy)} "
            f"{cubic(cx + 27.0, 40.5 + dy, cx + 42.0, 55.0 + dy, cx + 30.0, 71.0 + dy)} {quad(cx, 67.5 + dy, cx - 30.0, 74.0 + dy)} Z"
        )
        hi_d = f"{move(cx - 25.5, 62.0 + dy)} {cubic(cx - 19.0, 47.5 + dy, cx - 1.5, 44.0 + dy, cx + 15.5, 47.5 + dy)} {cubic(cx, 49.0 + dy, cx - 13.5, 52.5 + dy, cx - 21.0, 63.0 + dy)} Z"
        stem_d = f"{move(cx + 1.0, 40.5 + dy)} {quad(cx + 4.0, 33.5 + dy, cx + 9.2, 34.3 + dy)} {quad(cx + 9.8, 36.5 + dy, cx + 7.6, 37.1 + dy)} {quad(cx + 4.8, 36.7 + dy, cx + 3.8, 41.1 + dy)} Z"
        return SpeciesFit(z_offset=0, paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.22),
            Prim(d=dome_d, grad=lin_grad(cx - 39, 40 + dy, cx + 39, 77 + dy, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.30),
            Prim(d=band_d, grad=lin_grad(cx - 29, 67 + dy, cx + 29, 79 + dy, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])
    if ang in ("3q", "prof"):
        dx = -5.0 if ang == "3q" else -7.5
        dy = 17.5
        band_d = f"{move(98.0 + dx, 74.5 + dy)} {quad(126.0 + dx, 67.5 + dy, 155.0 + dx, 74.5 + dy)} {line(153.5 + dx, 79.5 + dy)} {quad(126.0 + dx, 72.8 + dy, 99.0 + dx, 79.8 + dy)} Z"
        sh_d = f"{move(99.0 + dx, 79.8 + dy)} {quad(126.0 + dx, 72.8 + dy, 153.5 + dx, 79.5 + dy)} {quad(126.0 + dx, 77.2 + dy, 99.0 + dx, 83.2 + dy)} Z"
        dome_d = (
            f"{move(97.0 + dx, 74.5 + dy)} {cubic(84.0 + dx, 63.5 + dy, 96.0 + dx, 48.0 + dy, 124.0 + dx, 48.5 + dy)} "
            f"{cubic(149.0 + dx, 49.0 + dy, 165.0 + dx, 60.0 + dy, 156.0 + dx, 74.5 + dy)} {quad(126.0 + dx, 67.5 + dy, 97.0 + dx, 74.5 + dy)} Z"
        )
        hi_d = f"{move(99.5 + dx, 64.5 + dy)} {cubic(106.0 + dx, 54.0 + dy, 126.5 + dx, 52.0 + dy, 141.5 + dx, 57.0 + dy)} {cubic(125.0 + dx, 57.0 + dy, 111.0 + dx, 59.5 + dy, 103.0 + dx, 66.0 + dy)} Z"
        stem_d = f"{move(120.5 + dx, 49.0 + dy)} {quad(117.0 + dx, 42.0 + dy, 112.0 + dx, 43.0 + dy)} {quad(112.0 + dx, 45.2 + dy, 114.6 + dx, 45.6 + dy)} {quad(117.5 + dx, 45.2 + dy, 119.0 + dx, 49.8 + dy)} Z"
        return SpeciesFit(z_offset=0, paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.24),
            Prim(d=dome_d, grad=lin_grad(86 + dx, 48 + dy, 162 + dx, 79 + dy, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.30),
            Prim(d=band_d, grad=lin_grad(98 + dx, 67 + dy, 155 + dx, 80 + dy, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])
    dy = 5.5
    sh_d = f"{move(cx - 28.5, 79.0 + dy)} {quad(cx, 73.0 + dy, cx + 28.5, 77.2 + dy)} {quad(cx, 78.2 + dy, cx - 28.5, 83.0 + dy)} Z"
    band_d = f"{move(cx - 29.0, 74.0 + dy)} {quad(cx, 68.0 + dy, cx + 29.0, 72.2 + dy)} {line(cx + 28.4, 77.6 + dy)} {quad(cx, 73.6 + dy, cx - 28.4, 79.4 + dy)} Z"
    dome_d = (
        f"{move(cx - 30.0, 74.0 + dy)} {cubic(cx - 41.0, 56.0 + dy, cx - 26.0, 39.5 + dy, cx + 1.0, 40.0 + dy)} "
        f"{cubic(cx + 27.0, 40.5 + dy, cx + 42.0, 55.0 + dy, cx + 30.0, 72.2 + dy)} {quad(cx, 68.0 + dy, cx - 30.0, 74.0 + dy)} Z"
    )
    hi_d = f"{move(cx - 25.0, 61.5 + dy)} {cubic(cx - 19.0, 47.0 + dy, cx - 1.5, 43.5 + dy, cx + 15.0, 47.0 + dy)} {cubic(cx, 48.5 + dy, cx - 13.5, 52.0 + dy, cx - 20.5, 62.5 + dy)} Z"
    stem_d = f"{move(cx - 1.0, 40.5 + dy)} {quad(cx - 4.0, 33.5 + dy, cx - 9.0, 34.3 + dy)} {quad(cx - 9.6, 36.5 + dy, cx - 7.4, 37.1 + dy)} {quad(cx - 4.8, 36.7 + dy, cx - 3.8, 40.9 + dy)} Z"
    return SpeciesFit(z_offset=0, paths=[
        Prim(d=sh_d, fill="#2E1C28", opacity=0.24),
        Prim(d=dome_d, grad=lin_grad(cx - 39, 39 + dy, cx + 39, 77 + dy, "accent_primary:+0.22", "accent_primary:-0.04", "accent_primary:-0.28")),
        Prim(d=hi_d, fill=CREAM_HI, opacity=0.22),
        Prim(d=band_d, grad=lin_grad(cx - 29, 68 + dy, cx + 29, 79 + dy, "accent_primary:-0.18", "accent_primary:-0.36")),
        Prim(d=stem_d, fill="accent_primary:-0.36"),
    ])
