"""Gold-standard Mobbin-grounded multi-angle fits & bare anatomy for #29 Brachiosaurus.

- Honey-gold sauropod body, luminous cream belly, dappled neck & long tapered tail
- Outward-flared arms with waist air gap (FRONT/BACK) & bent near arm + cast shadow + far arm (3/4 R/PROFILE)
- Tailored A-line trench coat (olive-sage placket) + cuff straps + ochre dino paws + held mug
- True 3D-coherent Parisian wool beret snugly seated on the tall sauropod dome:
    ALL 4 angles: beret(150) > markings(64) > head(60)
- Exact GROUND_Y=318.0 dead-flat soles (bare feet + hiking boots), zero duplicate sneakers, 0 strokes
"""

from __future__ import annotations

from ...geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d
from ...schema import CREAM_HI, Prim, SpeciesFit, lin_grad
from ...species_registry import SpeciesSpec

BR_HI = "#ECC99B"
BR_MID = "#D6AD78"
BR_LO = "#A98150"
BR_FAR = "#946F43"
BR_BL_HI = "#FFFDF7"
BR_BL_MID = "#F7EFE0"
BR_BL_LO = "#E0D3BC"
BR_PW_HI = "#D2A774"
BR_PW_MID = "#BA8E5B"
BR_PW_LO = "#8F6A3E"
BR_PW_FAR = "#7D5B34"

TR_HI = "#EAD3AD"
TR_MID = "#CFAF83"
TR_LO = "#A38155"
TR_DK = "#7A5B37"
TR_BELT = "#B38E60"
TR_SH = "#2F221B"
HORN_DK = "#4A2E26"
HORN_HI = "#9C7458"
PLACKET = "#5D7862"


def br_paw_prims(
    px: float, py: float, *, bone_id: str, facing: str = "3q", far: bool = False, scale: float = 1.0,
) -> list[Prim]:
    hi = BR_PW_FAR if far else BR_PW_HI
    mid = BR_PW_FAR if far else BR_PW_MID
    lo = "#634627" if far else BR_PW_LO
    s = scale
    if facing == "back":
        d = (
            f"{move(px - 6.8 * s, py - 3.8 * s)} "
            f"{cubic(px - 9.2 * s, py + 1.8 * s, px - 8.0 * s, py + 8.6 * s, px - 1.5 * s, py + 10.2 * s)} "
            f"{cubic(px + 2.6 * s, py + 10.6 * s, px + 8.0 * s, py + 8.6 * s, px + 7.8 * s, py + 1.8 * s)} "
            f"{cubic(px + 7.8 * s, py - 1.6 * s, px + 5.6 * s, py - 4.0 * s, px + 5.0 * s, py - 4.0 * s)} Z"
        )
        return [
            Prim(d=d, grad=lin_grad(px - 8 * s, py - 4 * s, px + 8 * s, py + 10 * s, hi, mid, lo), bone_id=bone_id),
            Prim(d=ellipse_d(px - 1.8 * s, py + 1.4 * s, 2.6 * s, 3.4 * s), fill="#FFFFFF", opacity=0.18 if far else 0.28, bone_id=bone_id),
        ]
    d = (
        f"{move(px - 6.6 * s, py - 4.2 * s)} "
        f"{cubic(px - 8.8 * s, py + 2.0 * s, px - 5.6 * s, py + 9.0 * s, px + 1.5 * s, py + 10.0 * s)} "
        f"{cubic(px + 7.4 * s, py + 10.4 * s, px + 9.8 * s, py + 6.0 * s, px + 9.2 * s, py + 1.6 * s)} "
        f"{cubic(px + 12.0 * s, py + 0.4 * s, px + 11.0 * s, py - 4.2 * s, px + 7.0 * s, py - 3.8 * s)} "
        f"{line(px + 5.6 * s, py - 4.2 * s)} Z"
    )
    return [
        Prim(d=d, grad=lin_grad(px - 8 * s, py - 4 * s, px + 11 * s, py + 10 * s, hi, mid, lo), bone_id=bone_id),
        Prim(d=ellipse_d(px - 1.2 * s, py + 1.6 * s, 3.0 * s, 3.6 * s), fill="#FFFFFF", opacity=0.18 if far else 0.28, bone_id=bone_id),
    ]


def br_bare_torso(s: SpeciesSpec, ang: str) -> list[Prim]:
    cx, ny, wy, cy = 128.0, s.neck_y - 4.0, s.waist_y, s.crotch_y + 6.0
    if ang == "prof":
        body = (
            f"{move(111, ny)} {cubic(94, ny + 18, 89, wy - 2, 95, cy - 10)} "
            f"{cubic(101, cy + 9, 138, cy + 9, 155, cy - 10)} "
            f"{cubic(166, wy + 8, 160, ny + 22, 144, ny)} Z"
        )
        bib = f"{move(134, ny + 4)} {cubic(155, ny + 20, 163, wy, 154, cy - 12)} {cubic(145, cy - 4, 136, wy + 9, 134, ny + 4)} Z"
        return [
            Prim(d=body, grad=lin_grad(91, ny, 163, cy, BR_HI, BR_MID, BR_LO)),
            Prim(d=bib, grad=lin_grad(134, ny + 4, 161, cy - 10, BR_BL_HI, BR_BL_MID, BR_BL_LO)),
            Prim(d=ellipse_d(114, ny + 34, 4.8, 3.6), fill=BR_LO, opacity=0.40),
            Prim(d=ellipse_d(107, wy - 8, 5.6, 4.2), fill=BR_LO, opacity=0.36),
            Prim(d=f"{move(111, ny)} {quad(128, ny + 13, 144, ny)} Z", fill=TR_SH, opacity=0.18),
        ]
    if ang == "3q":
        body = (
            f"{move(cx - 20, ny)} {cubic(cx - 35, ny + 16, cx - 40, wy + 3, cx - 36, cy - 9)} "
            f"{cubic(cx - 31, cy + 9, cx + 29, cy + 9, cx + 35, cy - 9)} "
            f"{cubic(cx + 40, wy + 3, cx + 34, ny + 17, cx + 20, ny)} Z"
        )
        bib = (
            f"{move(cx - 5, ny + 4)} {cubic(cx + 20, ny + 16, cx + 31, wy + 6, cx + 24, cy - 9)} "
            f"{cubic(cx + 10, cy + 3, cx - 9, cy - 2, cx - 12, wy + 2)} {cubic(cx - 13, ny + 22, cx - 9, ny + 10, cx - 5, ny + 4)} Z"
        )
        return [
            Prim(d=body, grad=lin_grad(cx - 39, ny, cx + 39, cy, BR_HI, BR_MID, BR_LO)),
            Prim(d=bib, grad=lin_grad(cx - 10, ny + 4, cx + 27, cy - 5, BR_BL_HI, BR_BL_MID, BR_BL_LO)),
            Prim(d=ellipse_d(cx - 21, ny + 36, 4.6, 3.6), fill=BR_LO, opacity=0.36),
            Prim(d=ellipse_d(cx - 17, wy + 12, 5.2, 4.0), fill=BR_LO, opacity=0.32),
            Prim(d=f"{move(cx - 19, ny)} {quad(cx + 3, ny + 14, cx + 20, ny)} Z", fill=TR_SH, opacity=0.18),
        ]
    body = (
        f"{move(cx - 21, ny)} {cubic(cx - 35, ny + 16, cx - 41, wy + 6, cx - 37, cy - 9)} "
        f"{cubic(cx - 31, cy + 9, cx + 31, cy + 9, cx + 37, cy - 9)} "
        f"{cubic(cx + 41, wy + 6, cx + 35, ny + 16, cx + 21, ny)} Z"
    )
    prims = [Prim(d=body, grad=lin_grad(cx - 39, ny, cx + 39, cy, BR_HI, BR_MID, BR_LO))]
    if ang == "front":
        prims.append(Prim(
            d=f"{move(cx - 16, ny + 4)} {cubic(cx - 27, ny + 24, cx - 27, cy - 14, cx, cy - 1)} {cubic(cx + 27, cy - 14, cx + 27, ny + 24, cx + 16, ny + 4)} Z",
            grad=lin_grad(cx - 22, ny + 4, cx + 22, cy - 1, BR_BL_HI, BR_BL_MID, BR_BL_LO),
        ))
    else:
        prims.extend([
            Prim(d=ellipse_d(cx - 10, wy - 8, 13, 21), fill="#FFFFFF", opacity=0.18),
            Prim(d=ellipse_d(cx + 12, ny + 32, 5.0, 3.8), fill=BR_LO, opacity=0.38),
            Prim(d=ellipse_d(cx - 13, wy + 12, 5.6, 4.2), fill=BR_LO, opacity=0.34),
        ])
    prims.append(Prim(d=f"{move(cx - 21, ny)} {quad(cx, ny + 13, cx + 21, ny)} Z", fill=TR_SH, opacity=0.16))
    return prims


def br_bare_legs_and_feet(s: SpeciesSpec, ang: str) -> list[Prim]:
    cx = 128.0
    if ang == "3q":
        pairs = ((116.0, 318.0, True), (138.0, 318.0, False))
        hw_top, hw_bot = 9.8, 6.0
    elif ang == "prof":
        pairs = ((124.0, 318.0, True), (130.0, 318.0, False))
        hw_top, hw_bot = 9.4, 5.8
    else:
        pairs = ((cx - 15.5, 318.0, False), (cx + 15.5, 318.0, False))
        hw_top, hw_bot = 11.2, 8.4
    out: list[Prim] = []
    for lx, sy, is_far in pairs:
        f_hi = BR_FAR if is_far else BR_HI
        f_mid = BR_FAR if is_far else BR_MID
        ft = BR_PW_FAR if is_far else BR_PW_MID
        leg_d = (
            f"{move(lx - hw_top, 240)} {cubic(lx - hw_top - 0.5, 268, lx - hw_bot - 1.0, 290, lx - hw_bot, sy - 8)} "
            f"{line(lx + hw_bot, sy - 8)} {cubic(lx + hw_bot + 1.0, 290, lx + hw_top + 0.5, 268, lx + hw_top, 240)} Z"
        )
        out.append(Prim(d=leg_d, grad=lin_grad(lx - hw_top, 240, lx + hw_top, sy - 8, f_hi, f_mid, BR_LO), bone_id="hips"))
        if ang in ("3q", "prof"):
            ft_d = f"{move(lx - 6.0, sy)} {line(lx - 5.4, sy - 10.6)} {cubic(lx + 0.8, sy - 12.6, lx + 15.0, sy - 9.6, lx + 16.0, sy)} Z"
            out.append(Prim(d=ft_d, fill=ft, bone_id="hips"))
            out.append(Prim(d=rounded_rect_d(lx - 6.0, sy - 2.2, 22.0, 2.2, 1.0), fill="#5E4326", opacity=0.45, bone_id="hips"))
        else:
            fh = 9.6 if ang == "front" else 10.8
            fw = 19.6 if ang == "back" else 21.0
            out.append(Prim(d=rounded_rect_d(lx - fw * 0.5, sy - 10.8, fw, fh, 4.8), fill=ft, bone_id="hips"))
    return out


def br_bare_arms(s: SpeciesSpec, ang: str) -> list[Prim]:
    ny, sy = s.neck_y, s.shoulder_y + 4.0
    if ang == "3q":
        far = [
            Prim(d=f"{move(146, ny + 12)} {cubic(161, ny + 18, 170, sy + 26, 169, sy + 43)} {line(156, sy + 45)} {cubic(155, sy + 29, 151, sy + 20, 146, ny + 12)} Z", fill=BR_FAR, bone_id="arm_r"),
            *br_paw_prims(163.0, sy + 46.5, bone_id="arm_r", facing="3q", far=True, scale=0.84),
        ]
        near = [
            Prim(d=f"{move(107, ny + 11)} {cubic(90, ny + 16, 80, sy + 26, 83, sy + 43)} {cubic(85, sy + 52, 92, sy + 57, 100, sy + 59)} {line(115, sy + 55)} {cubic(108, sy + 43, 106, sy + 30, 107, ny + 11)} Z", grad=lin_grad(81, ny + 11, 115, sy + 59, BR_HI, BR_MID, BR_LO), bone_id="arm_l"),
            *br_paw_prims(107.0, sy + 60.0, bone_id="arm_l", facing="3q", scale=0.92),
        ]
        return far + near
    if ang == "prof":
        return [
            Prim(d=f"{move(116, ny + 12)} {cubic(102, ny + 17, 96, sy + 26, 102, sy + 42)} {cubic(108, sy + 52, 125, sy + 56, 145, sy + 52)} {line(144, sy + 37)} {cubic(130, sy + 37, 125, sy + 31, 126, ny + 20)} Z", grad=lin_grad(98, ny + 12, 145, sy + 54, BR_HI, BR_MID, BR_LO), bone_id="arm_l"),
            *br_paw_prims(150.5, sy + 44.0, bone_id="arm_l", facing="3q", scale=0.90),
        ]
    out: list[Prim] = []
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        sx = 128.0 + side * 25.0
        wx = 128.0 + side * 46.0
        wy = sy + 45.5
        d = f"{move(sx, ny + 11)} {cubic(sx + side * 15, ny + 15, wx + side * 6, sy + 21, wx + side * 6, wy)} {line(wx - side * 8, wy)} {cubic(wx - side * 6, sy + 27, sx - side * 2, sy + 20, sx, ny + 11)} Z"
        out.append(Prim(d=d, grad=lin_grad(sx - 8, ny + 11, wx + 8, wy, BR_HI if side < 0 else BR_MID, BR_MID, BR_LO), bone_id=bid))
        out.extend(br_paw_prims(wx - side * 1.0, wy + 4.5, bone_id=bid, facing="back" if ang == "back" else "3q", scale=0.88))
    return out


def _trench_sleeve_3q_near(ny: float, sy: float) -> list[Prim]:
    cast_sh = f"{move(91.0, ny + 16.0)} {cubic(85.0, sy + 20.0, 89.0, sy + 44.0, 101.0, sy + 64.0)} {line(123.0, sy + 61.0)} {cubic(116.0, sy + 44.0, 116.0, sy + 22.0, 114.0, ny + 18.0)} Z"
    sleeve_d = (
        f"{move(107.0, ny + 6.0)} {cubic(90.0, ny + 10.0, 80.0, sy + 20.0, 82.0, sy + 38.0)} "
        f"{cubic(84.0, sy + 50.0, 91.0, sy + 57.0, 100.0, sy + 61.5)} {line(119.0, sy + 57.5)} "
        f"{cubic(113.5, sy + 45.0, 111.5, sy + 32.0, 111.0, sy + 20.0)} {cubic(110.5, ny + 16.0, 111.0, ny + 9.0, 107.0, ny + 6.0)} Z"
    )
    hi_plane = f"{move(102.5, ny + 10.0)} {cubic(91.0, ny + 13.0, 83.5, sy + 22.0, 85.5, sy + 38.0)} {quad(89.0, sy + 50.0, 94.0, sy + 53.0)} {cubic(91.0, sy + 38.0, 93.5, sy + 22.0, 102.5, ny + 10.0)} Z"
    fold = f"{move(100.5, sy + 27.5)} {quad(110.5, sy + 31.0, 112.0, sy + 34.5)} {quad(105.0, sy + 33.5, 100.5, sy + 27.5)} Z"
    return [
        Prim(d=cast_sh, fill=TR_SH, opacity=0.22, bone_id="arm_l"),
        Prim(d=sleeve_d, grad=lin_grad(81.0, ny + 6.0, 120.0, sy + 60.0, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=hi_plane, fill=CREAM_HI, opacity=0.24, bone_id="arm_l"),
        Prim(d=fold, fill=TR_DK, opacity=0.38, bone_id="arm_l"),
        Prim(d=rounded_rect_d(98.0, sy + 50.8, 21.6, 9.2, 3.6), grad=lin_grad(98.0, sy + 50.8, 119.6, sy + 60.0, TR_MID, TR_LO, TR_DK), bone_id="arm_l"),
        Prim(d=rounded_rect_d(97.0, sy + 48.0, 16.4, 4.4, 2.0), fill=TR_BELT, bone_id="arm_l"),
        Prim(d=ellipse_d(110.4, sy + 50.2, 2.1, 2.1), fill=HORN_DK, bone_id="arm_l"),
        Prim(d=ellipse_d(109.8, sy + 49.6, 0.75, 0.7), fill=HORN_HI, bone_id="arm_l"),
        Prim(d=ellipse_d(110.4, sy + 65.5, 9.6, 7.4), fill=TR_SH, opacity=0.18, bone_id="arm_l"),
        *br_paw_prims(109.0, sy + 62.5, bone_id="arm_l", facing="3q", scale=0.94),
    ]


def _trench_sleeve_3q_far(ny: float, sy: float) -> list[Prim]:
    far_sl = f"{move(146.0, ny + 10.0)} {cubic(160.0, ny + 16.0, 171.0, sy + 21.0, 172.0, sy + 35.0)} {quad(172.5, sy + 44.0, 167.5, sy + 49.0)} {line(154.5, sy + 47.0)} {cubic(153.5, sy + 32.0, 149.5, sy + 20.0, 146.0, ny + 10.0)} Z"
    return [
        Prim(d=far_sl, grad=lin_grad(148.0, ny + 10.0, 172.0, sy + 49.0, TR_MID, TR_LO, "#684B2C"), bone_id="arm_r"),
        Prim(d=rounded_rect_d(154.2, sy + 42.0, 16.2, 7.2, 3.0), fill="#5E4326", bone_id="arm_r"),
        Prim(d=rounded_rect_d(155.5, sy + 39.2, 12.2, 3.6, 1.6), fill=TR_BELT, bone_id="arm_r"),
        *br_paw_prims(163.0, sy + 50.5, bone_id="arm_r", facing="3q", far=True, scale=0.84),
    ]


def _trench_sleeve_prof_near(ny: float, sy: float) -> list[Prim]:
    cast_sh = f"{move(111.0, ny + 15.0)} {cubic(102.0, sy + 19.0, 107.0, sy + 42.0, 128.0, sy + 57.0)} {line(158.0, sy + 54.0)} {cubic(144.0, sy + 39.0, 136.0, sy + 22.0, 132.0, ny + 17.0)} Z"
    sleeve_d = (
        f"{move(116.0, ny + 8.5)} {cubic(101.0, ny + 12.5, 95.5, sy + 22.0, 101.5, sy + 38.0)} "
        f"{cubic(106.0, sy + 50.0, 123.0, sy + 56.0, 146.0, sy + 53.5)} {line(145.5, sy + 37.0)} "
        f"{cubic(131.0, sy + 36.0, 126.0, sy + 30.0, 127.0, sy + 18.0)} {cubic(128.0, ny + 14.0, 124.5, ny + 9.5, 116.0, ny + 8.5)} Z"
    )
    hi_plane = f"{move(114.0, ny + 11.5)} {cubic(104.0, ny + 15.0, 100.0, sy + 24.0, 105.0, sy + 37.0)} {quad(109.0, sy + 43.5, 115.0, sy + 42.0)} {cubic(110.5, sy + 30.0, 111.5, sy + 19.0, 114.0, ny + 11.5)} Z"
    fold = f"{move(115.5, sy + 30.0)} {quad(125.0, sy + 34.5, 129.0, sy + 38.5)} {quad(119.5, sy + 38.0, 115.5, sy + 30.0)} Z"
    return [
        Prim(d=cast_sh, fill=TR_SH, opacity=0.22, bone_id="arm_l"),
        Prim(d=sleeve_d, grad=lin_grad(98.0, ny + 8.5, 147.0, sy + 55.0, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=hi_plane, fill=CREAM_HI, opacity=0.24, bone_id="arm_l"),
        Prim(d=fold, fill=TR_DK, opacity=0.40, bone_id="arm_l"),
        Prim(d=rounded_rect_d(140.0, sy + 35.8, 9.2, 20.4, 3.6), grad=lin_grad(140.0, sy + 35.8, 149.2, sy + 56.0, TR_MID, TR_LO, TR_DK), bone_id="arm_l"),
        Prim(d=rounded_rect_d(135.4, sy + 37.2, 4.6, 16.2, 1.8), fill=TR_BELT, bone_id="arm_l"),
        Prim(d=ellipse_d(137.8, sy + 47.8, 2.0, 2.0), fill=HORN_DK, bone_id="arm_l"),
        Prim(d=ellipse_d(137.2, sy + 47.2, 0.7, 0.65), fill=HORN_HI, bone_id="arm_l"),
        *br_paw_prims(153.0, sy + 44.0, bone_id="arm_l", facing="3q", scale=0.92),
    ]


def _trench_sleeves_back(s: SpeciesSpec, ny: float, sy: float) -> list[Prim]:
    out: list[Prim] = []
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        sx = 128.0 + side * 25.0
        wx = 128.0 + side * 46.0
        wy = sy + 47.5
        sl_d = (
            f"{move(sx - side * 4.2, ny + 7.8)} {cubic(sx + side * 14.0, ny + 11.0, wx + side * 10.5, sy + 20.0, wx + side * 9.5, wy)} "
            f"{line(wx - side * 9.5, wy)} {cubic(wx - side * 7.5, sy + 26.0, sx - side * 2.2, sy + 18.0, sx - side * 4.2, ny + 7.8)} Z"
        )
        g_hi, g_mid, g_lo = (TR_HI, TR_MID, TR_LO) if side < 0 else (TR_MID, TR_LO, TR_DK)
        out.extend([
            Prim(d=sl_d, grad=lin_grad(sx - 10, ny + 7, wx + 10, wy, g_hi, g_mid, g_lo), bone_id=bid),
            Prim(d=rounded_rect_d(wx - 9.6, wy - 7.8, 19.2, 8.2, 3.2), fill=TR_DK, bone_id=bid),
            Prim(d=rounded_rect_d(wx - 8.2, wy - 10.8, 12.2, 4.0, 1.8), fill=TR_BELT, bone_id=bid),
            Prim(d=ellipse_d(wx + side * 2.2, wy - 8.8, 1.8, 1.8), fill=HORN_DK, bone_id=bid),
            *br_paw_prims(wx, wy + 5.0, bone_id=bid, facing="back", scale=0.88),
        ])
    return out


def br_trench_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    cx, ny, sy, wy, hem_y = 128.0, s.neck_y + (2.0 if ang != "back" else 1.0), s.shoulder_y + 4.0, s.waist_y - 3.0, 274.0
    if ang == "3q":
        coat_d = (
            f"{move(cx - 20.5, ny + 4.2)} {cubic(cx - 32.5, ny + 9.5, cx - 36.0, wy - 10.0, cx - 35.0, wy + 3.5)} "
            f"{cubic(cx - 40.0, wy + 22.0, cx - 44.0, hem_y - 14.0, cx - 42.0, hem_y)} "
            f"{quad(cx + 6.0, hem_y + 9.0, cx + 41.0, hem_y - 1.5)} "
            f"{cubic(cx + 44.5, hem_y - 22.0, cx + 39.0, wy + 18.0, cx + 34.0, wy + 2.0)} "
            f"{cubic(cx + 36.0, wy - 14.0, cx + 30.0, ny + 10.0, cx + 19.0, ny + 4.2)} Z"
        )
        right_sh = f"{move(cx + 19.5, ny + 19.0)} {cubic(cx + 32.0, wy - 8.0, cx + 39.0, hem_y - 24.0, cx + 40.0, hem_y - 2.0)} {line(cx + 25.0, hem_y + 3.0)} {cubic(cx + 25.0, hem_y - 26.0, cx + 21.5, wy + 4.0, cx + 19.5, ny + 19.0)} Z"
        return SpeciesFit(paths=[
            *_trench_sleeve_3q_far(ny, sy),
            Prim(d=coat_d, grad=lin_grad(cx - 43, ny, cx + 43, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
            Prim(d=right_sh, fill=TR_SH, opacity=0.16, bone_id="torso"),
            Prim(d=f"{move(cx - 19, ny + 3)} {quad(cx + 4, ny + 17, cx + 20, ny + 3)} Z", fill=TR_SH, opacity=0.22, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 4.0, ny + 13.0, 11.6, hem_y - ny - 10.0, 2.0), fill=PLACKET, bone_id="torso"),
            Prim(d=f"{move(cx - 11, ny + 5)} {line(cx - 2, ny + 30)} {line(cx + 5.5, ny + 36)} {line(cx + 5.5, ny + 14)} Z", fill="#F0DBB8", bone_id="torso"),
            Prim(d=f"{move(cx + 20, ny + 5)} {line(cx + 20, ny + 30)} {line(cx + 14.5, ny + 36)} {line(cx + 14.5, ny + 14)} Z", fill="#D6B98C", bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 34.5, wy + 5.8, 69.5, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 35.5, wy, 71.5, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 3.0, wy - 1.4, 11.2, 11.4, 3.2), fill="#D8BA8E", bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 5.8, wy + 1.4, 5.6, 5.8, 1.4), fill=TR_BELT, bone_id="torso"),
            Prim(d=" ".join(ellipse_d(bx, by, 2.5, 2.5) for bx in (cx - 1.5, cx + 20.0) for by in (wy + 17.5, wy + 33.5)), fill=HORN_DK, bone_id="torso"),
            Prim(d=" ".join(ellipse_d(bx - 0.7, by - 0.7, 0.9, 0.85) for bx in (cx - 1.5, cx + 20.0) for by in (wy + 17.5, wy + 33.5)), fill=HORN_HI, bone_id="torso"),
            Prim(d=f"{move(cx - 41.0, hem_y - 3)} {quad(cx + 4, hem_y + 4, cx + 39.5, hem_y - 3)} {line(cx + 39.5, hem_y + 1)} {quad(cx + 4, hem_y + 9, cx - 41.0, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
            *_trench_sleeve_3q_near(ny, sy),
        ])
    if ang == "prof":
        coat_d = (
            f"{move(112.0, ny + 4.2)} {cubic(95.0, ny + 10.5, 92.0, wy - 8.0, 96.0, wy + 4.0)} "
            f"{cubic(88.5, wy + 24.0, 85.0, hem_y - 14.0, 89.0, hem_y)} "
            f"{quad(128.0, hem_y + 8.0, 164.5, hem_y - 1.0)} "
            f"{cubic(168.0, hem_y - 20.0, 164.0, wy + 18.0, 157.5, wy + 2.0)} "
            f"{cubic(160.5, wy - 16.0, 154.5, ny + 18.0, 142.0, ny + 4.2)} Z"
        )
        return SpeciesFit(paths=[
            Prim(d=coat_d, grad=lin_grad(87.0, ny, 167.0, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
            Prim(d=f"{move(112, ny + 3)} {quad(128, ny + 17, 143, ny + 3)} Z", fill=TR_SH, opacity=0.22, bone_id="torso"),
            Prim(d=f"{move(143, ny + 4)} {line(152, ny + 4)} {line(157, ny + 29)} {line(146, ny + 30)} Z", fill=PLACKET, bone_id="torso"),
            Prim(d=f"{move(133, ny + 5)} {line(146, ny + 5)} {line(155, ny + 31)} {line(140, ny + 37)} Z", fill="#F0DBB8", bone_id="torso"),
            Prim(d=rounded_rect_d(94.5, wy + 5.6, 63.0, 3.6, 1.5), fill=TR_SH, opacity=0.20, bone_id="torso"),
            Prim(d=rounded_rect_d(94.0, wy, 63.5, 8.4, 3.6), fill=TR_BELT, bone_id="torso"),
            Prim(d=rounded_rect_d(145.5, wy - 1.2, 9.8, 10.8, 3.0), fill="#D8BA8E", bone_id="torso"),
            Prim(d=rounded_rect_d(130.0, wy + 19.0, 21.0, 5.4, 2.2), fill=TR_DK, opacity=0.68, bone_id="torso"),
            Prim(d=f"{move(89.0, hem_y - 3)} {quad(128, hem_y + 4, 163.0, hem_y - 3)} {line(163.0, hem_y + 1)} {quad(128, hem_y + 8, 89.0, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
            *_trench_sleeve_prof_near(ny, sy),
        ])
    coat_d = (
        f"{move(cx - 21.0, ny + 3)} {cubic(cx - 33.0, ny + 9.5, cx - 36.5, wy - 10.0, cx - 35.5, wy + 4.0)} "
        f"{cubic(cx - 40.5, wy + 22.0, cx - 44.5, hem_y - 16.0, cx - 42.0, hem_y)} "
        f"{quad(cx, hem_y + 8.0, cx + 42.0, hem_y)} "
        f"{cubic(cx + 44.5, hem_y - 16.0, cx + 40.5, wy + 22.0, cx + 35.5, wy + 4.0)} "
        f"{cubic(cx + 36.5, wy - 10.0, cx + 33.0, ny + 9.5, cx + 21.0, ny + 3)} Z"
    )
    return SpeciesFit(paths=[
        Prim(d=coat_d, grad=lin_grad(cx - 43, ny, cx + 43, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
        *_trench_sleeves_back(s, ny, sy),
        Prim(d=f"{move(cx - 33.0, ny + 25)} {quad(cx, ny + 41, cx + 33.0, ny + 25)} {line(cx + 31.0, ny + 30)} {quad(cx, ny + 45, cx - 31.0, ny + 30)} Z", fill=TR_SH, opacity=0.18, bone_id="torso"),
        Prim(d=f"{move(cx - 33.0, ny + 5)} {quad(cx, ny + 21, cx + 33.0, ny + 5)} {line(cx + 33.0, ny + 26)} {quad(cx, ny + 40, cx - 33.0, ny + 26)} Z", grad=lin_grad(cx - 33, ny + 5, cx + 33, ny + 39, "#F0DAB5", TR_MID), bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 1.4, hem_y - 34, 2.8, 35, 1.2), fill=TR_DK, opacity=0.55, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 35.0, wy + 5.8, 70.0, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 36.5, wy, 73.0, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
        Prim(d=f"{move(cx - 4.4, wy + 5.0)} {line(cx - 13.0, wy + 24.5)} {line(cx - 5.5, wy + 26.5)} {line(cx + 0.5, wy + 6.0)} Z", fill=TR_LO, bone_id="torso"),
        Prim(d=f"{move(cx + 4.4, wy + 5.0)} {line(cx + 13.5, wy + 24.5)} {line(cx + 6.0, wy + 26.5)} {line(cx - 0.5, wy + 6.0)} Z", fill=TR_DK, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 5.2, wy - 0.8, 10.4, 9.8, 3.4), fill="#C9A87C", bone_id="torso"),
        Prim(d=f"{move(cx - 29, ny + 11)} {quad(cx - 11, ny + 17, cx - 2, ny + 19)} {quad(cx - 13, ny + 21, cx - 29, ny + 16)} Z", fill=CREAM_HI, opacity=0.22, bone_id="torso"),
    ])


def br_front_trench_fit(s: SpeciesSpec) -> SpeciesFit:
    cx, ny, sy, wy, hem_y = 128.0, s.neck_y, s.shoulder_y + 4.0, s.waist_y - 3.0, 274.0
    coat_d = (
        f"{move(cx - 21, ny + 3)} {cubic(cx - 33.0, ny + 9.5, cx - 36.5, wy - 10, cx - 35.5, wy + 4)} "
        f"{cubic(cx - 40.5, wy + 24, cx - 44.5, hem_y - 14, cx - 41.5, hem_y)} "
        f"{quad(cx, hem_y + 8, cx + 41.5, hem_y)} "
        f"{cubic(cx + 44.5, hem_y - 14, cx + 40.5, wy + 24, cx + 35.5, wy + 4)} "
        f"{cubic(cx + 36.5, wy - 10, cx + 33.0, ny + 9.5, cx + 21, ny + 3)} Z"
    )
    sl_l = f"{move(cx - 24.0, ny + 7.5)} {cubic(cx - 41.0, ny + 13, cx - 51.0, sy + 24, cx - 50.0, sy + 45.5)} {line(cx - 35.5, sy + 46.5)} {cubic(cx - 34.5, sy + 29, cx - 30.5, sy + 20, cx - 24.0, ny + 7.5)} Z"
    sl_r = f"{move(cx + 24.0, ny + 7.5)} {cubic(cx + 42.0, ny + 13, cx + 54.5, sy + 20, cx + 55.5, sy + 40)} {line(cx + 41.0, sy + 44)} {cubic(cx + 39.0, sy + 27, cx + 32.0, sy + 20, cx + 24.0, ny + 7.5)} Z"
    return SpeciesFit(paths=[
        Prim(d=sl_l, grad=lin_grad(cx - 51, ny + 7.5, cx - 24, sy + 46.5, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=rounded_rect_d(cx - 51.5, sy + 40.5, 17.2, 7.6, 3.0), fill=TR_DK, bone_id="arm_l"),
        Prim(d=rounded_rect_d(cx - 50.0, sy + 37.8, 12.0, 3.8, 1.6), fill=TR_BELT, bone_id="arm_l"),
        *br_paw_prims(cx - 42.8, sy + 51.5, bone_id="arm_l", facing="back", scale=0.88),
        Prim(d=sl_r, grad=lin_grad(cx + 24, ny + 7.5, cx + 55, sy + 44, TR_MID, TR_LO, TR_DK), bone_id="arm_r"),
        Prim(d=rounded_rect_d(cx + 39.5, sy + 35.8, 17.2, 7.6, 3.0), fill=TR_DK, bone_id="arm_r"),
        Prim(d=rounded_rect_d(cx + 41.0, sy + 33.0, 12.0, 3.8, 1.6), fill=TR_BELT, bone_id="arm_r"),
        *br_paw_prims(cx + 48.5, sy + 46.5, bone_id="arm_r", facing="3q", scale=0.88),
        Prim(d=coat_d, grad=lin_grad(cx - 43, ny, cx + 43, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
        Prim(d=f"{move(cx - 20, ny + 3)} {quad(cx, ny + 17, cx + 20, ny + 3)} Z", fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 5.8, ny + 15, 11.6, hem_y - ny - 12, 2.0), fill=PLACKET, bone_id="torso"),
        Prim(d=f"{move(cx - 19, ny + 4)} {line(cx - 11.0, ny + 32)} {line(cx - 4.2, ny + 37)} {line(cx - 4.2, ny + 14)} Z", fill="#F0DBB8", bone_id="torso"),
        Prim(d=f"{move(cx + 19, ny + 4)} {line(cx + 11.0, ny + 32)} {line(cx + 4.2, ny + 37)} {line(cx + 4.2, ny + 14)} Z", fill="#D6B98C", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 35.5, wy + 5.8, 71.0, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 36.5, wy, 73.0, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 5.8, wy - 1.4, 11.6, 11.4, 3.2), fill="#D8BA8E", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 2.9, wy + 1.4, 5.8, 5.8, 1.4), fill=TR_BELT, bone_id="torso"),
        Prim(d=" ".join(ellipse_d(bx, by, 2.5, 2.5) for bx in (cx - 13.5, cx + 13.5) for by in (wy + 17.5, wy + 33.5)), fill=HORN_DK, bone_id="torso"),
        Prim(d=" ".join(ellipse_d(bx - 0.7, by - 0.7, 0.9, 0.85) for bx in (cx - 13.5, cx + 13.5) for by in (wy + 17.5, wy + 33.5)), fill=HORN_HI, bone_id="torso"),
        Prim(d=f"{move(cx - 41.0, hem_y - 3)} {quad(cx, hem_y + 4, cx + 41.0, hem_y - 3)} {line(cx + 41.0, hem_y + 1)} {quad(cx, hem_y + 9, cx - 41.0, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
    ])


def br_coffee_cup_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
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
        Prim(d=ellipse_d(cx - 5.2, cy - 0.8, 4.8, 3.6), fill=BR_PW_MID, bone_id="torso"),
        Prim(d=ellipse_d(cx + 0.8, cy + 1.8, 3.4, 2.3), fill=BR_PW_HI, bone_id="torso"),
        Prim(d=ellipse_d(cx - 0.2, cy + 4.4, 2.8, 2.0), fill=BR_PW_MID, bone_id="torso"),
        Prim(d=f"{move(cx - 2.0, cy - 14.5)} {quad(cx - 5.5, cy - 22.0, cx - 0.5, cy - 28.5)} {quad(cx - 2.0, cy - 21.5, cx + 1.0, cy - 14.5)} Z", fill=CREAM_HI, opacity=0.68, bone_id="torso"),
        Prim(d=f"{move(cx + 2.6, cy - 13.5)} {quad(cx + 6.2, cy - 19.0, cx + 3.0, cy - 24.5)} {quad(cx + 3.4, cy - 18.8, cx + 0.8, cy - 13.5)} Z", fill=CREAM_HI, opacity=0.46, bone_id="torso"),
    ])


def br_beret_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    """True 3D Parisian wool beret seated snugly on #29 Brachiosaurus's graceful sauropod crest (z=150 > head=60)."""
    cx = 128.0
    if ang == "front":
        dy = -0.5
        band_d = f"{move(cx - 33.0, 74.0 + dy)} {quad(cx, 66.0 + dy, cx + 33.0, 69.5 + dy)} {line(cx + 32.0, 74.8 + dy)} {quad(cx, 71.5 + dy, cx - 32.0, 78.8 + dy)} Z"
        sh_d = f"{move(cx - 32.0, 78.8 + dy)} {quad(cx, 71.5 + dy, cx + 32.0, 74.8 + dy)} {quad(cx, 75.6 + dy, cx - 32.0, 82.2 + dy)} Z"
        dome_d = (
            f"{move(cx - 34.5, 74.0 + dy)} {cubic(cx - 44.0, 60.0 + dy, cx - 28.0, 46.5 + dy, cx + 2.0, 47.0 + dy)} "
            f"{cubic(cx + 31.0, 47.5 + dy, cx + 44.5, 58.0 + dy, cx + 34.5, 69.5 + dy)} {quad(cx, 66.0 + dy, cx - 34.5, 74.0 + dy)} Z"
        )
        hi_d = f"{move(cx - 29.0, 64.5 + dy)} {cubic(cx - 22.5, 52.5 + dy, cx - 2.0, 50.0 + dy, cx + 18.0, 54.0 + dy)} {cubic(cx, 54.8 + dy, cx - 15.0, 57.5 + dy, cx - 23.5, 65.5 + dy)} Z"
        stem_d = f"{move(cx + 1.5, 47.5 + dy)} {quad(cx + 4.8, 40.5 + dy, cx + 10.2, 41.3 + dy)} {quad(cx + 10.8, 43.5 + dy, cx + 8.4, 44.1 + dy)} {quad(cx + 5.6, 43.7 + dy, cx + 4.5, 48.1 + dy)} Z"
        return SpeciesFit(z_offset=0, paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.22),
            Prim(d=dome_d, grad=lin_grad(cx - 42, 46 + dy, cx + 42, 75 + dy, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.30),
            Prim(d=band_d, grad=lin_grad(cx - 33, 66 + dy, cx + 33, 79 + dy, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])
    if ang in ("3q", "prof"):
        dx = 5.5
        dy = 3.5
        band_d = f"{move(94.0 + dx, 76.0 + dy)} {quad(126.0 + dx, 67.5 + dy, 157.5 + dx, 73.5 + dy)} {line(156.0 + dx, 78.7 + dy)} {quad(126.0 + dx, 73.0 + dy, 95.0 + dx, 81.3 + dy)} Z"
        sh_d = f"{move(95.0 + dx, 81.3 + dy)} {quad(126.0 + dx, 73.0 + dy, 156.0 + dx, 78.7 + dy)} {quad(126.0 + dx, 77.5 + dy, 95.0 + dx, 84.2 + dy)} Z"
        dome_d = (
            f"{move(93.0 + dx, 76.0 + dy)} {cubic(80.0 + dx, 64.0 + dy, 92.0 + dx, 47.0 + dy, 122.0 + dx, 47.5 + dy)} "
            f"{cubic(149.0 + dx, 48.0 + dy, 166.5 + dx, 58.5 + dy, 158.5 + dx, 73.5 + dy)} {quad(126.0 + dx, 67.5 + dy, 93.0 + dx, 76.0 + dy)} Z"
        )
        hi_d = f"{move(96.0 + dx, 65.0 + dy)} {cubic(103.5 + dx, 53.0 + dy, 125.0 + dx, 51.0 + dy, 141.0 + dx, 56.0 + dy)} {cubic(123.5 + dx, 56.0 + dy, 108.0 + dx, 59.0 + dy, 99.0 + dx, 67.0 + dy)} Z"
        stem_d = f"{move(118.0 + dx, 48.0 + dy)} {quad(114.5 + dx, 41.0 + dy, 109.0 + dx, 42.0 + dy)} {quad(109.0 + dx, 44.2 + dy, 111.5 + dx, 44.6 + dy)} {quad(115.0 + dx, 44.2 + dy, 116.2 + dx, 48.8 + dy)} Z"
        return SpeciesFit(z_offset=0, paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.24),
            Prim(d=dome_d, grad=lin_grad(82 + dx, 47 + dy, 165 + dx, 79 + dy, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.30),
            Prim(d=band_d, grad=lin_grad(94 + dx, 67 + dy, 157 + dx, 82 + dy, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])
    dy = -0.5
    sh_d = f"{move(cx - 33.5, 79.0 + dy)} {quad(cx, 72.5 + dy, cx + 33.5, 77.0 + dy)} {quad(cx, 78.0 + dy, cx - 33.5, 83.0 + dy)} Z"
    band_d = f"{move(cx - 34.0, 74.0 + dy)} {quad(cx, 67.5 + dy, cx + 34.0, 71.8 + dy)} {line(cx + 33.2, 77.4 + dy)} {quad(cx, 73.2 + dy, cx - 33.2, 79.4 + dy)} Z"
    dome_d = (
        f"{move(cx - 35.0, 74.0 + dy)} {cubic(cx - 44.5, 59.5 + dy, cx - 28.5, 45.5 + dy, cx + 2.0, 46.0 + dy)} "
        f"{cubic(cx + 30.5, 46.5 + dy, cx + 44.5, 57.5 + dy, cx + 35.0, 71.8 + dy)} {quad(cx, 67.5 + dy, cx - 35.0, 74.0 + dy)} Z"
    )
    hi_d = f"{move(cx - 28.5, 64.0 + dy)} {cubic(cx - 22.0, 51.5 + dy, cx - 2.0, 49.0 + dy, cx + 17.0, 52.5 + dy)} {cubic(cx, 53.5 + dy, cx - 14.5, 56.5 + dy, cx - 23.0, 65.0 + dy)} Z"
    stem_d = f"{move(cx - 1.5, 46.5 + dy)} {quad(cx - 4.8, 40.0 + dy, cx - 10.2, 41.0 + dy)} {quad(cx - 10.8, 43.2 + dy, cx - 8.6, 43.8 + dy)} {quad(cx - 5.6, 43.4 + dy, cx - 4.5, 47.4 + dy)} Z"
    return SpeciesFit(z_offset=0, paths=[
        Prim(d=sh_d, fill="#2E1C28", opacity=0.24),
        Prim(d=dome_d, grad=lin_grad(cx - 42, 45 + dy, cx + 42, 77 + dy, "accent_primary:+0.22", "accent_primary:-0.04", "accent_primary:-0.28")),
        Prim(d=hi_d, fill=CREAM_HI, opacity=0.22),
        Prim(d=band_d, grad=lin_grad(cx - 33, 67 + dy, cx + 33, 80 + dy, "accent_primary:-0.18", "accent_primary:-0.36")),
        Prim(d=stem_d, fill="accent_primary:-0.36"),
    ])
