"""Gold-standard Mobbin-grounded multi-angle fits & bare anatomy for #03 Barn Owl.

Authentic avian pear-teardrop silhouette (Duolingo Duo / Finch craft, parallel to red_fox/capybara):
- Warm cinnamon-ochre speckled feathered body with cream pear belly & layered rear tail fan
- Unmistakable sculpted layered wings (outward air-gap on FRONT/BACK; bent near wing + cast shadow
  + peeking far wing tip on 3/4 R; folded layered near wing on PROFILE)
- Feathered ankles & warm ochre owl talons locked flat onto GROUND_Y=318.0
- Tailored pear A-line trench coat with sculpted sleeves, cuff straps, golden feather-hands & held mug
- True 3D-coherent Parisian wool beret hugging crown with feathered ear tufts (0 strokes!)
"""

from __future__ import annotations

from ...geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d
from ...schema import CREAM_HI, Prim, SpeciesFit, lin_grad, rad_grad
from ...species_registry import SpeciesSpec

OWL_HI = "#CEA173"
OWL_MID = "#B4865B"
OWL_LO = "#845E3E"
OWL_SPEC = "#6B4930"
OWL_CREAM_HI = "#FFFBF3"
OWL_CREAM_LO = "#E6D5BE"

OWL_FEATH_HI = "#D9AC7C"
OWL_FEATH_MID = "#B88A5D"
OWL_FEATH_LO = "#7A5538"
OWL_TALON_HI = "#E2AD58"
OWL_TALON_MID = "#C48F44"
OWL_TALON_LO = "#8F6229"
OWL_TALON_FAR = "#9E6E33"

TR_HI = "#EAD3AD"
TR_MID = "#CFAF83"
TR_LO = "#A38155"
TR_DK = "#7A5B37"
TR_BELT = "#B38E60"
TR_SH = "#422731"
HORN_DK = "#4A2E26"
HORN_HI = "#9C7458"


def owl_feather_hand_prims(
    px: float,
    py: float,
    *,
    bone_id: str,
    facing: str = "3q",
    far: bool = False,
    scale: float = 1.0,
) -> list[Prim]:
    """Sculpted golden-cinnamon scalloped wing-tip feather hand (0 strokes!)."""
    hi = "#9E744F" if far else OWL_FEATH_HI
    mid = "#805B3C" if far else OWL_FEATH_MID
    lo = "#5C3F28" if far else OWL_FEATH_LO
    s = scale
    if facing == "back":
        d = (
            f"{move(px - 6.8 * s, py - 4.0 * s)} "
            f"{cubic(px - 9.4 * s, py + 2.0 * s, px - 6.5 * s, py + 9.5 * s, px, py + 11.2 * s)} "
            f"{cubic(px + 6.5 * s, py + 9.5 * s, px + 9.4 * s, py + 2.0 * s, px + 6.8 * s, py - 4.0 * s)} Z"
        )
        return [
            Prim(d=d, grad=lin_grad(px - 8 * s, py - 4 * s, px + 8 * s, py + 11 * s, hi, mid, lo), bone_id=bone_id),
            Prim(d=ellipse_d(px - 2.0 * s, py + 1.8 * s, 2.4 * s, 4.0 * s), fill=OWL_CREAM_HI, opacity=0.14 if far else 0.24, bone_id=bone_id),
        ]
    d = (
        f"{move(px - 6.2 * s, py - 4.5 * s)} "
        f"{cubic(px - 8.8 * s, py + 2.2 * s, px - 4.8 * s, py + 9.8 * s, px + 2.2 * s, py + 10.8 * s)} "
        f"{cubic(px + 8.0 * s, py + 10.4 * s, px + 10.6 * s, py + 5.8 * s, px + 9.6 * s, py + 1.2 * s)} "
        f"{cubic(px + 12.2 * s, py - 0.2 * s, px + 11.0 * s, py - 4.5 * s, px + 6.8 * s, py - 3.8 * s)} Z"
    )
    return [
        Prim(d=d, grad=lin_grad(px - 7 * s, py - 4 * s, px + 11 * s, py + 11 * s, hi, mid, lo), bone_id=bone_id),
        Prim(d=ellipse_d(px - 1.2 * s, py + 2.0 * s, 3.0 * s, 4.2 * s), fill=OWL_CREAM_HI, opacity=0.16 if far else 0.28, bone_id=bone_id),
        Prim(d=ellipse_d(px + 4.4 * s, py + 7.2 * s, 1.0 * s, 2.6 * s), fill=lo, opacity=0.58, bone_id=bone_id),
    ]


def owl_tail_fan_prims(ang: str) -> list[Prim]:
    """Layered cinnamon-cream Barn Owl feathered tail fan."""
    if ang == "prof":
        d = f"{move(102, 236)} {cubic(84, 250, 74, 268, 72, 278)} {quad(84, 281, 92, 274)} {quad(98, 279, 106, 268)} {line(110, 240)} Z"
        return [
            Prim(d=d, grad=lin_grad(72, 238, 108, 280, OWL_HI, OWL_MID, OWL_LO), bone_id="tail"),
            Prim(d=f"{move(90, 248)} {quad(80, 264, 77, 274)} {line(84, 272)} {quad(87, 262, 96, 248)} Z", fill=OWL_CREAM_LO, opacity=0.32, bone_id="tail"),
        ]
    if ang == "3q":
        d = f"{move(102, 236)} {cubic(86, 252, 78, 270, 78, 280)} {quad(92, 282, 100, 275)} {quad(108, 278, 114, 264)} {line(112, 238)} Z"
        return [
            Prim(d=d, grad=lin_grad(78, 238, 112, 280, OWL_HI, OWL_MID, OWL_LO), bone_id="tail"),
            Prim(d=f"{move(96, 246)} {quad(88, 264, 86, 274)} {line(93, 272)} {quad(96, 262, 102, 246)} Z", fill=OWL_CREAM_LO, opacity=0.30, bone_id="tail"),
        ]
    if ang == "back":
        d = (
            f"{move(108, 236)} {line(94, 274)} {quad(104, 282, 114, 276)} "
            f"{quad(128, 288, 142, 276)} {quad(152, 282, 162, 274)} {line(148, 236)} Z"
        )
        return [
            Prim(d=d, grad=lin_grad(94, 236, 162, 286, OWL_HI, OWL_MID, OWL_LO), bone_id="tail"),
            Prim(d=" ".join(ellipse_d(128 + ox, 262 + oy, 3.0, 6.2) for ox, oy in ((-14, 0), (0, 5), (14, 0))), fill=OWL_CREAM_LO, opacity=0.36, bone_id="tail"),
        ]
    # FRONT subtle peek behind left hip
    d = f"{move(100, 240)} {line(88, 274)} {quad(96, 278, 104, 270)} {line(108, 242)} Z"
    return [Prim(d=d, grad=lin_grad(88, 240, 108, 278, OWL_MID, OWL_LO), bone_id="tail")]


def barn_owl_bare_torso(s: SpeciesSpec, ang: str) -> list[Prim]:
    """Soft pear-teardrop speckled feathered Barn Owl body (Duolingo Duo / Finch craft)."""
    cx, ny, wy, cy = 128.0, s.neck_y, s.waist_y, s.crotch_y + 6.0
    if ang == "prof":
        body = (
            f"{move(114, ny)} {cubic(99, ny + 12, 92, wy - 4, 98, cy - 12)} "
            f"{cubic(102, cy + 7, 134, cy + 9, 152, cy - 10)} "
            f"{cubic(163, wy + 8, 158, ny + 18, 141, ny)} Z"
        )
        belly = (
            f"{move(134, ny + 4)} {cubic(152, ny + 16, 161, wy, 152, cy - 12)} "
            f"{cubic(144, cy - 5, 135, wy + 10, 134, ny + 4)} Z"
        )
        specks = " ".join(ellipse_d(x, y, 2.2, 3.0) for x, y in ((144, 198), (149, 212), (142, 224), (148, 236)))
        return [
            Prim(d=body, grad=lin_grad(94, ny, 160, cy, OWL_HI, OWL_MID, OWL_LO)),
            Prim(d=belly, grad=lin_grad(134, ny + 4, 159, cy - 10, OWL_CREAM_HI, OWL_CREAM_LO)),
            Prim(d=specks, fill=OWL_SPEC, opacity=0.22),
            Prim(d=f"{move(114, ny)} {quad(128, ny + 13, 142, ny)} Z", fill=TR_SH, opacity=0.22),
        ]
    if ang == "3q":
        body = (
            f"{move(cx - 18, ny)} {cubic(cx - 32, ny + 10, cx - 39, wy + 2, cx - 34, cy - 8)} "
            f"{cubic(cx - 29, cy + 8, cx + 27, cy + 9, cx + 34, cy - 8)} "
            f"{cubic(cx + 39, wy + 2, cx + 32, ny + 12, cx + 18, ny)} Z"
        )
        belly = (
            f"{move(cx - 4, ny + 4)} {cubic(cx + 18, ny + 12, cx + 29, wy + 6, cx + 22, cy - 8)} "
            f"{cubic(cx + 9, cy + 2, cx - 9, cy - 2, cx - 12, wy + 2)} "
            f"{cubic(cx - 13, ny + 20, cx - 9, ny + 10, cx - 4, ny + 4)} Z"
        )
        specks = " ".join(ellipse_d(cx + ox, oy, 2.2, 3.0) for ox, oy in ((-2, 198), (11, 196), (4, 214), (16, 216), (1, 230), (13, 232)))
        return [
            Prim(d=body, grad=lin_grad(cx - 37, ny, cx + 37, cy, OWL_HI, OWL_MID, OWL_LO)),
            Prim(d=belly, grad=lin_grad(cx - 10, ny + 4, cx + 26, cy - 4, OWL_CREAM_HI, OWL_CREAM_LO)),
            Prim(d=specks, fill=OWL_SPEC, opacity=0.20),
            Prim(d=f"{move(cx - 17, ny)} {quad(cx + 3, ny + 14, cx + 18, ny)} Z", fill=TR_SH, opacity=0.22),
        ]
    body = (
        f"{move(cx - 19, ny)} {cubic(cx - 32, ny + 12, cx - 40, wy + 6, cx - 36, cy - 8)} "
        f"{cubic(cx - 30, cy + 8, cx + 30, cy + 8, cx + 36, cy - 8)} "
        f"{cubic(cx + 40, wy + 6, cx + 32, ny + 12, cx + 19, ny)} Z"
    )
    prims = [Prim(d=body, grad=lin_grad(cx - 38, ny, cx + 38, cy, OWL_HI, OWL_MID, OWL_LO))]
    if ang == "front":
        prims.append(Prim(
            d=f"{move(cx - 15, ny + 5)} {cubic(cx - 25, ny + 22, cx - 25, cy - 16, cx, cy - 2)} {cubic(cx + 25, cy - 16, cx + 25, ny + 22, cx + 15, ny + 5)} Z",
            grad=lin_grad(cx - 22, ny + 5, cx + 22, cy - 2, OWL_CREAM_HI, OWL_CREAM_LO),
        ))
        prims.append(Prim(
            d=" ".join(ellipse_d(cx + ox, oy, 2.2, 3.0) for ox, oy in ((-10, 198), (10, 198), (0, 212), (-12, 224), (12, 224), (0, 236))),
            fill=OWL_SPEC, opacity=0.20,
        ))
    else:
        # Subtle layered mottled plumage rows on back!
        prims.append(Prim(
            d=" ".join(ellipse_d(cx + ox, oy, 4.4, 2.8) for oy, xs in ((186, (-12, 0, 12)), (202, (-18, -6, 6, 18)), (218, (-14, 0, 14)), (234, (-10, 4))) for ox in xs),
            fill=OWL_SPEC, opacity=0.26,
        ))
    prims.append(Prim(d=f"{move(cx - 19, ny)} {quad(cx, ny + 13, cx + 19, ny)} Z", fill=TR_SH, opacity=0.20))
    return prims


def barn_owl_bare_legs_and_feet(s: SpeciesSpec, ang: str) -> list[Prim]:
    """Feathered cream-ochre ankles & sculpted owl talons locked flat onto GROUND_Y=318."""
    cx = 128.0
    if ang == "3q":
        pairs = ((cx - 12.5, 318.0, True), (cx + 12.5, 318.0, False))
    elif ang == "prof":
        pairs = ((120.5, 318.0, True), (134.5, 318.0, False))
    else:
        pairs = ((cx - 14.0, 318.0, False), (cx + 14.0, 318.0, False))
    out: list[Prim] = []
    for lx, sy, is_far in pairs:
        f_hi = OWL_MID if is_far else "#EAD6BC"
        f_lo = OWL_LO if is_far else "#C6A47E"
        tal = OWL_TALON_FAR if is_far else OWL_TALON_MID
        leg_d = (
            f"{move(lx - 9.0, 246)} {cubic(lx - 9.5, 268, lx - 6.8, 290, lx - 5.2, sy - 8)} "
            f"{line(lx + 5.2, sy - 8)} {cubic(lx + 6.8, 290, lx + 9.5, 268, lx + 9.0, 246)} Z"
        )
        out.append(Prim(d=leg_d, grad=lin_grad(lx - 9, 246, lx + 9, sy - 8, f_hi, f_lo), bone_id="hips"))
        if ang in ("3q", "prof"):
            ft_d = (
                f"{move(lx - 8.5, sy)} {line(lx - 6.5, sy - 8.0)} "
                f"{cubic(lx + 2.0, sy - 9.5, lx + 14.5, sy - 7.5, lx + 16.5, sy)} Z"
            )
            out.append(Prim(d=ft_d, fill=tal, bone_id="hips"))
            out.append(Prim(d=rounded_rect_d(lx - 8.5, sy - 2.0, 25.0, 2.0, 0.9), fill=OWL_TALON_LO, opacity=0.48, bone_id="hips"))
        else:
            out.append(Prim(
                d=f"{move(lx - 11.0, sy)} {cubic(lx - 11.5, sy - 7.5, lx - 5.5, sy - 9.5, lx, sy - 9.2)} {cubic(lx + 5.5, sy - 9.5, lx + 11.5, sy - 7.5, lx + 11.0, sy)} Z",
                fill=tal, bone_id="hips",
            ))
    return out


def barn_owl_bare_wings(s: SpeciesSpec, ang: str) -> list[Prim]:
    """Unmistakable sculpted layered Barn Owl wings across all 4 angles."""
    ny, sy = s.neck_y, s.shoulder_y + 2.0
    if ang == "3q":
        far = [
            Prim(d=f"{move(148, ny + 8)} {cubic(164, ny + 18, 174, sy + 36, 166, sy + 64)} {quad(158, sy + 62, 152, ny + 18)} Z", fill=OWL_LO, bone_id="arm_r"),
            *owl_feather_hand_prims(163.5, sy + 52.0, bone_id="arm_r", facing="3q", far=True, scale=0.80),
        ]
        near = [
            Prim(d=f"{move(108, ny + 6)} {cubic(84, ny + 14, 72, sy + 34, 82, sy + 62)} {cubic(89, sy + 72, 102, sy + 68, 114, sy + 56)} {cubic(112, sy + 42, 112, sy + 24, 108, ny + 6)} Z", grad=lin_grad(75, ny + 6, 114, sy + 68, OWL_HI, OWL_MID, OWL_LO), bone_id="arm_l"),
            Prim(d=f"{move(88, sy + 24)} {quad(95, sy + 26, 102, sy + 22)} {move(86, sy + 38)} {quad(94, sy + 40, 103, sy + 35)} Z", fill=OWL_SPEC, opacity=0.22, bone_id="arm_l"),
            Prim(d=f"{move(88, sy + 26)} {quad(96, sy + 32, 105, sy + 27)} {line(103, sy + 31)} {quad(95, sy + 36, 86, sy + 30)} Z", fill=OWL_CREAM_LO, opacity=0.32, bone_id="arm_l"),
            Prim(d=f"{move(88, sy + 42)} {quad(96, sy + 48, 106, sy + 43)} {line(104, sy + 47)} {quad(95, sy + 52, 86, sy + 46)} Z", fill=OWL_CREAM_LO, opacity=0.32, bone_id="arm_l"),
        ]
        return far + near
    if ang == "prof":
        return [
            Prim(d=f"{move(116, ny + 8)} {cubic(96, ny + 18, 92, sy + 42, 104, sy + 66)} {cubic(116, sy + 74, 140, sy + 62, 148, sy + 46)} {cubic(140, sy + 34, 130, sy + 22, 128, ny + 12)} Z", grad=lin_grad(94, ny + 8, 148, sy + 70, OWL_HI, OWL_MID, OWL_LO), bone_id="arm_l"),
            Prim(d=f"{move(102, sy + 28)} {quad(114, sy + 35, 126, sy + 29)} {line(124, sy + 33)} {quad(113, sy + 39, 100, sy + 32)} Z", fill=OWL_CREAM_LO, opacity=0.34, bone_id="arm_l"),
            Prim(d=f"{move(106, sy + 44)} {quad(118, sy + 51, 134, sy + 44)} {line(132, sy + 48)} {quad(118, sy + 55, 105, sy + 48)} Z", fill=OWL_CREAM_LO, opacity=0.34, bone_id="arm_l"),
        ]
    # FRONT & BACK outward-flaring feathered wings breaking the pear silhouette cleanly!
    out: list[Prim] = []
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        sx = 128.0 + side * 23.0
        tx = 128.0 + side * 46.0
        wy = sy + 60.0
        d = (
            f"{move(sx, ny + 6)} {cubic(sx + side * 20, ny + 14, tx + side * 12, sy + 34, tx + side * 2, wy)} "
            f"{cubic(tx - side * 8, wy + 10, sx + side * 8, sy + 52, sx + side * 2, sy + 38)} "
            f"{cubic(sx + side * 2, sy + 24, sx, ny + 14, sx, ny + 6)} Z"
        )
        out.append(Prim(d=d, grad=lin_grad(sx - 8, ny + 6, tx + 8, wy + 6, OWL_HI if side < 0 else OWL_MID, OWL_MID, OWL_LO), bone_id=bid))
        out.append(Prim(d=f"{move(sx + side * 8, sy + 22)} {quad(sx + side * 18, sy + 26, tx - side * 2, sy + 21)} {line(tx - side * 4, sy + 25)} {quad(sx + side * 17, sy + 30, sx + side * 7, sy + 26)} Z", fill=OWL_CREAM_LO, opacity=0.32, bone_id=bid))
        out.append(Prim(d=f"{move(sx + side * 10, sy + 38)} {quad(sx + side * 19, sy + 43, tx - side * 2, sy + 38)} {line(tx - side * 4, sy + 42)} {quad(sx + side * 18, sy + 47, sx + side * 9, sy + 42)} Z", fill=OWL_CREAM_LO, opacity=0.32, bone_id=bid))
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
        Prim(d=ellipse_d(111.6, sy + 65.5, 9.5, 7.6), fill=TR_SH, opacity=0.20, bone_id="arm_l"),
        *owl_feather_hand_prims(110.0, sy + 62.5, bone_id="arm_l", facing="3q", scale=0.96),
    ]


def _trench_sleeve_3q_far(ny: float, sy: float) -> list[Prim]:
    far_sl = f"{move(146.0, ny + 5.0)} {cubic(161.0, ny + 12.0, 171.5, sy + 20.0, 172.5, sy + 35.0)} {quad(173.5, sy + 44.0, 168.5, sy + 49.0)} {line(154.5, sy + 47.0)} {cubic(153.5, sy + 32.0, 149.5, sy + 18.0, 146.0, ny + 5.0)} Z"
    return [
        Prim(d=far_sl, grad=lin_grad(148.0, ny + 5.0, 173.0, sy + 49.0, TR_MID, TR_LO, "#684B2C"), bone_id="arm_r"),
        Prim(d=rounded_rect_d(154.2, sy + 42.0, 16.5, 7.2, 3.0), fill="#5E4326", bone_id="arm_r"),
        Prim(d=rounded_rect_d(155.5, sy + 39.2, 12.5, 3.6, 1.6), fill=TR_BELT, bone_id="arm_r"),
        *owl_feather_hand_prims(163.5, sy + 50.5, bone_id="arm_r", facing="3q", far=True, scale=0.86),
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
        *owl_feather_hand_prims(153.5, sy + 44.5, bone_id="arm_l", facing="3q", scale=0.94),
    ]


def _trench_sleeves_back(s: SpeciesSpec, ny: float, sy: float) -> list[Prim]:
    out: list[Prim] = []
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        sx = 128.0 + side * 23.0
        wx = 128.0 + side * 43.0
        wy = sy + 51.0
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
            *owl_feather_hand_prims(wx, wy + 5.5, bone_id=bid, facing="back", scale=0.90),
        ])
    return out


def barn_owl_trench_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    """Pear-teardrop A-line editorial trench coat tailored for #03 Barn Owl across 3Q / PROF / BACK."""
    cx = 128.0
    ny = s.neck_y + (1.0 if ang != "back" else 0.0)
    sy = s.shoulder_y + 4.0
    wy = s.waist_y - 3.0
    hem_y = 272.0

    if ang == "3q":
        coat_d = (
            f"{move(cx - 17.5, ny + 1.0)} {cubic(cx - 28.0, ny + 5.0, cx - 32.0, wy - 10.0, cx - 31.0, wy + 3.0)} "
            f"{cubic(cx - 36.0, wy + 22.0, cx - 43.0, hem_y - 14.0, cx - 41.0, hem_y)} "
            f"{quad(cx + 6.0, hem_y + 9.0, cx + 39.0, hem_y - 1.5)} "
            f"{cubic(cx + 43.0, hem_y - 22.0, cx + 37.0, wy + 18.0, cx + 31.0, wy + 2.0)} "
            f"{cubic(cx + 33.0, wy - 14.0, cx + 27.0, ny + 6.0, cx + 16.0, ny + 1.0)} Z"
        )
        right_sh = f"{move(cx + 18.0, ny + 16.0)} {cubic(cx + 29.0, wy - 8.0, cx + 36.0, hem_y - 24.0, cx + 37.0, hem_y - 2.0)} {line(cx + 23.0, hem_y + 3.0)} {cubic(cx + 23.0, hem_y - 26.0, cx + 20.0, wy + 4.0, cx + 18.0, ny + 16.0)} Z"
        return SpeciesFit(paths=[
            *_trench_sleeve_3q_far(ny, sy),
            Prim(d=coat_d, grad=lin_grad(cx - 41, ny, cx + 41, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
            Prim(d=right_sh, fill=TR_SH, opacity=0.16, bone_id="torso"),
            Prim(d=f"{move(cx - 16, ny)} {quad(cx + 4, ny + 15, cx + 17, ny)} Z", fill=TR_SH, opacity=0.22, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 3.5, ny + 10.0, 11.5, hem_y - ny - 7.0, 2.0), fill="#5D5570", bone_id="torso"),
            Prim(d=f"{move(cx - 10, ny + 2)} {line(cx - 2, ny + 28)} {line(cx + 5, ny + 34)} {line(cx + 5, ny + 11)} Z", fill="#F0DBB8", bone_id="torso"),
            Prim(d=f"{move(cx + 19, ny + 2)} {line(cx + 20, ny + 28)} {line(cx + 14, ny + 34)} {line(cx + 14, ny + 11)} Z", fill="#D6B98C", bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 30.5, wy + 5.8, 61.5, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 31.5, wy, 63.5, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 2.5, wy - 1.4, 11.2, 11.4, 3.2), fill="#D8BA8E", bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 5.2, wy + 1.4, 5.8, 5.8, 1.4), fill=TR_BELT, bone_id="torso"),
            Prim(d=" ".join(ellipse_d(bx, by, 2.6, 2.6) for bx in (cx - 1.5, cx + 19.5) for by in (wy + 17.5, wy + 33.5)), fill=HORN_DK, bone_id="torso"),
            Prim(d=" ".join(ellipse_d(bx - 0.7, by - 0.7, 0.9, 0.85) for bx in (cx - 1.5, cx + 19.5) for by in (wy + 17.5, wy + 33.5)), fill=HORN_HI, bone_id="torso"),
            Prim(d=f"{move(cx - 40, hem_y - 3)} {quad(cx + 4, hem_y + 4, cx + 38, hem_y - 3)} {line(cx + 38, hem_y + 1)} {quad(cx + 4, hem_y + 9, cx - 40, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
            *_trench_sleeve_3q_near(ny, sy),
        ])

    if ang == "prof":
        coat_d = (
            f"{move(114.0, ny + 1.0)} {cubic(99.0, ny + 6.0, 96.0, wy - 8.0, 99.0, wy + 4.0)} "
            f"{cubic(91.0, wy + 24.0, 87.0, hem_y - 14.0, 90.0, hem_y)} "
            f"{quad(128.0, hem_y + 8.0, 163.5, hem_y - 1.0)} "
            f"{cubic(167.0, hem_y - 20.0, 163.0, wy + 18.0, 155.5, wy + 2.0)} "
            f"{cubic(159.0, wy - 16.0, 153.0, ny + 14.0, 140.5, ny + 1.0)} Z"
        )
        return SpeciesFit(paths=[
            Prim(d=coat_d, grad=lin_grad(90.0, ny, 166.0, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
            Prim(d=f"{move(114, ny)} {quad(128, ny + 14, 141, ny)} Z", fill=TR_SH, opacity=0.22, bone_id="torso"),
            Prim(d=f"{move(143, ny + 1)} {line(152, ny + 1)} {line(157, ny + 26)} {line(146, ny + 27)} Z", fill="#5D5570", bone_id="torso"),
            Prim(d=f"{move(132, ny + 2)} {line(145, ny + 2)} {line(155, ny + 28)} {line(140, ny + 34)} Z", fill="#F0DBB8", bone_id="torso"),
            Prim(d=rounded_rect_d(97.5, wy + 5.6, 59.0, 3.6, 1.5), fill=TR_SH, opacity=0.20, bone_id="torso"),
            Prim(d=rounded_rect_d(97.0, wy, 59.5, 8.2, 3.6), fill=TR_BELT, bone_id="torso"),
            Prim(d=rounded_rect_d(144.0, wy - 1.2, 10.0, 10.8, 3.0), fill="#D8BA8E", bone_id="torso"),
            Prim(d=rounded_rect_d(129.0, wy + 19.0, 21.0, 5.4, 2.2), fill=TR_DK, opacity=0.68, bone_id="torso"),
            Prim(d=f"{move(90, hem_y - 3)} {quad(128, hem_y + 4, 162, hem_y - 3)} {line(162, hem_y + 1)} {quad(128, hem_y + 8, 90, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
            *_trench_sleeve_prof_near(ny, sy),
        ])

    coat_d = (
        f"{move(cx - 19.0, ny)} {cubic(cx - 29.0, ny + 5.0, cx - 32.0, wy - 10.0, cx - 31.0, wy + 4.0)} "
        f"{cubic(cx - 37.0, wy + 22.0, cx - 42.0, hem_y - 16.0, cx - 39.5, hem_y)} "
        f"{quad(cx, hem_y + 8.0, cx + 39.5, hem_y)} "
        f"{cubic(cx + 42.0, hem_y - 16.0, cx + 37.0, wy + 22.0, cx + 31.0, wy + 4.0)} "
        f"{cubic(cx + 32.0, wy - 10.0, cx + 29.0, ny + 5.0, cx + 19.0, ny)} Z"
    )
    return SpeciesFit(paths=[
        Prim(d=coat_d, grad=lin_grad(cx - 40, ny, cx + 40, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
        *_trench_sleeves_back(s, ny, sy),
        Prim(d=f"{move(cx - 29, ny + 22)} {quad(cx, ny + 38, cx + 29, ny + 22)} {line(cx + 27, ny + 27)} {quad(cx, ny + 42, cx - 27, ny + 27)} Z", fill=TR_SH, opacity=0.18, bone_id="torso"),
        Prim(d=f"{move(cx - 29, ny + 2)} {quad(cx, ny + 18, cx + 29, ny + 2)} {line(cx + 29, ny + 23)} {quad(cx, ny + 37, cx - 29, ny + 23)} Z", grad=lin_grad(cx - 29, ny + 2, cx + 29, ny + 36, "#F0DAB5", TR_MID), bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 1.4, hem_y - 34, 2.8, 35, 1.2), fill=TR_DK, opacity=0.55, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 29.5, wy + 5.8, 59.0, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 31.0, wy, 62.0, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
        Prim(d=f"{move(cx - 4.5, wy + 5.0)} {line(cx - 13.0, wy + 24.0)} {line(cx - 5.5, wy + 26.0)} {line(cx + 0.5, wy + 6.0)} Z", fill=TR_LO, bone_id="torso"),
        Prim(d=f"{move(cx + 4.5, wy + 5.0)} {line(cx + 13.5, wy + 24.0)} {line(cx + 6.0, wy + 26.0)} {line(cx - 0.5, wy + 6.0)} Z", fill=TR_DK, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 5.2, wy - 0.8, 10.4, 9.8, 3.4), fill="#C9A87C", bone_id="torso"),
        Prim(d=f"{move(cx - 26, ny + 8)} {quad(cx - 11, ny + 14, cx - 2, ny + 16)} {quad(cx - 13, ny + 18, cx - 26, ny + 13)} Z", fill=CREAM_HI, opacity=0.22, bone_id="torso"),
    ])


def barn_owl_coffee_cup_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    """Warm ceramic mug genuinely HELD in Barn Owl's golden feathered wing-hand."""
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
        Prim(d=ellipse_d(cx - 5.2, cy - 0.8, 4.8, 3.6), fill=OWL_FEATH_MID, bone_id="torso"),
        Prim(d=ellipse_d(cx + 0.8, cy + 1.8, 3.4, 2.3), fill=OWL_FEATH_HI, bone_id="torso"),
        Prim(d=ellipse_d(cx - 0.2, cy + 4.4, 2.8, 2.0), fill=OWL_FEATH_MID, bone_id="torso"),
        Prim(d=f"{move(cx - 2.0, cy - 14.5)} {quad(cx - 5.5, cy - 22.0, cx - 0.5, cy - 28.5)} {quad(cx - 2.0, cy - 21.5, cx + 1.0, cy - 14.5)} Z", fill=CREAM_HI, opacity=0.68, bone_id="torso"),
        Prim(d=f"{move(cx + 2.6, cy - 13.5)} {quad(cx + 6.2, cy - 19.0, cx + 3.0, cy - 24.5)} {quad(cx + 3.4, cy - 18.8, cx + 0.8, cy - 13.5)} Z", fill=CREAM_HI, opacity=0.46, bone_id="torso"),
    ])


def barn_owl_front_trench_fit(s: SpeciesSpec) -> SpeciesFit:
    """Outward-flared A-line FRONT trench with negative-space arm gaps & held mug wing-hand."""
    cx, ny, sy, wy, hem_y = 128.0, s.neck_y, s.shoulder_y + 4.0, s.waist_y - 3.0, 272.0
    coat_d = (
        f"{move(cx - 19, ny)} {cubic(cx - 29, ny + 5, cx - 32, wy - 10, cx - 31, wy + 4)} "
        f"{cubic(cx - 37, wy + 24, cx - 42, hem_y - 14, cx - 39, hem_y)} "
        f"{quad(cx, hem_y + 8, cx + 39, hem_y)} "
        f"{cubic(cx + 42, hem_y - 14, cx + 37, wy + 24, cx + 31, wy + 4)} "
        f"{cubic(cx + 32, wy - 10, cx + 29, ny + 5, cx + 19, ny)} Z"
    )
    sl_l = f"{move(cx - 22, ny + 3)} {cubic(cx - 38, ny + 8, cx - 48, sy + 24, cx - 47, sy + 48)} {line(cx - 33, sy + 49)} {cubic(cx - 32, sy + 30, cx - 28, sy + 18, cx - 22, ny + 3)} Z"
    sl_r = f"{move(cx + 22, ny + 3)} {cubic(cx + 39, ny + 8, cx + 52, sy + 20, cx + 53, sy + 42)} {line(cx + 39, sy + 46)} {cubic(cx + 37, sy + 28, cx + 30, sy + 18, cx + 22, ny + 3)} Z"
    return SpeciesFit(paths=[
        Prim(d=sl_l, grad=lin_grad(cx - 48, ny + 3, cx - 22, sy + 49, TR_HI, TR_MID, TR_LO), bone_id="arm_l"),
        Prim(d=rounded_rect_d(cx - 48.5, sy + 43.0, 17.5, 7.6, 3.0), fill=TR_DK, bone_id="arm_l"),
        Prim(d=rounded_rect_d(cx - 47.0, sy + 40.2, 12.2, 3.8, 1.6), fill=TR_BELT, bone_id="arm_l"),
        *owl_feather_hand_prims(cx - 40.0, sy + 54.5, bone_id="arm_l", facing="back", scale=0.90),
        Prim(d=sl_r, grad=lin_grad(cx + 22, ny + 3, cx + 53, sy + 46, TR_MID, TR_LO, TR_DK), bone_id="arm_r"),
        Prim(d=rounded_rect_d(cx + 37.5, sy + 38.0, 17.5, 7.6, 3.0), fill=TR_DK, bone_id="arm_r"),
        Prim(d=rounded_rect_d(cx + 39.0, sy + 35.2, 12.2, 3.8, 1.6), fill=TR_BELT, bone_id="arm_r"),
        *owl_feather_hand_prims(cx + 46.5, sy + 49.0, bone_id="arm_r", facing="3q", scale=0.90),
        Prim(d=coat_d, grad=lin_grad(cx - 40, ny, cx + 40, hem_y, TR_HI, TR_MID, TR_LO), bone_id="torso"),
        Prim(d=f"{move(cx - 17, ny)} {quad(cx, ny + 14, cx + 17, ny)} Z", fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 5.5, ny + 12, 11.0, hem_y - ny - 9, 2.0), fill="#5D5570", bone_id="torso"),
        Prim(d=f"{move(cx - 18, ny + 1)} {line(cx - 10, ny + 30)} {line(cx - 4, ny + 35)} {line(cx - 4, ny + 11)} Z", fill="#F0DBB8", bone_id="torso"),
        Prim(d=f"{move(cx + 18, ny + 1)} {line(cx + 10, ny + 30)} {line(cx + 4, ny + 35)} {line(cx + 4, ny + 11)} Z", fill="#D6B98C", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 30.5, wy + 5.8, 61.0, 3.8, 1.6), fill=TR_SH, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 31.5, wy, 63.0, 8.6, 3.8), fill=TR_BELT, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 6.0, wy - 1.4, 12.0, 11.4, 3.2), fill="#D8BA8E", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 3.0, wy + 1.4, 6.0, 5.8, 1.4), fill=TR_BELT, bone_id="torso"),
        Prim(d=" ".join(ellipse_d(bx, by, 2.6, 2.6) for bx in (cx - 12.0, cx + 12.0) for by in (wy + 17.5, wy + 33.5)), fill=HORN_DK, bone_id="torso"),
        Prim(d=" ".join(ellipse_d(bx - 0.7, by - 0.7, 0.9, 0.85) for bx in (cx - 12.0, cx + 12.0) for by in (wy + 17.5, wy + 33.5)), fill=HORN_HI, bone_id="torso"),
        Prim(d=f"{move(cx - 38, hem_y - 3)} {quad(cx, hem_y + 4, cx + 38, hem_y - 3)} {line(cx + 38, hem_y + 1)} {quad(cx, hem_y + 9, cx - 38, hem_y + 1)} Z", fill=TR_DK, opacity=0.38, bone_id="torso"),
    ])


def barn_owl_beret_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    """True 3D full-width Parisian wool beret hugging #03 Barn Owl's crown & feathered ear tufts!

    - FRONT (0°):    z_offset=-88 (effZ=62) -> head (60) < beret (62) < feathered ear tufts (75)
    - 3/4 R (45°):   z_offset=-88 (effZ=62) -> far tuft (59) < head (60) < beret (62) < near tuft (63)
    - PROFILE (90°): z_offset=-88 (effZ=62) -> far tuft (59) < head (60) < beret (62) < near tuft (63)
    - BACK (180°):   z_offset=0   (effZ=150) -> beret (150) > head (60) > both rear tufts (59)
    """
    cx = 128.0
    if ang == "front":
        band_d = f"{move(cx - 32.0, 77.0)} {quad(cx, 69.5, cx + 32.0, 73.0)} {line(cx + 31.0, 78.2)} {quad(cx, 75.0, cx - 31.0, 82.0)} Z"
        sh_d = f"{move(cx - 31.0, 82.0)} {quad(cx, 75.0, cx + 31.0, 78.2)} {quad(cx, 78.8, cx - 31.0, 85.4)} Z"
        dome_d = (
            f"{move(cx - 33.0, 77.0)} {cubic(cx - 43.0, 64.5, cx - 26.0, 49.5, cx + 2.0, 50.0)} "
            f"{cubic(cx + 29.0, 50.5, cx + 45.0, 61.0, cx + 33.0, 73.0)} {quad(cx, 69.5, cx - 33.0, 77.0)} Z"
        )
        hi_d = f"{move(cx - 28.0, 68.0)} {cubic(cx - 22.0, 55.8, cx - 2.0, 53.0, cx + 17.0, 56.5)} {cubic(cx, 57.5, cx - 15.0, 60.8, cx - 23.0, 69.2)} Z"
        fold_d = f"{move(cx + 10.0, 65.5)} {quad(cx + 25.0, 64.5, cx + 33.5, 69.2)} {quad(cx + 22.0, 70.2, cx + 10.0, 65.5)} Z"
        stem_d = f"{move(cx + 1.5, 50.5)} {quad(cx + 4.8, 43.5, cx + 10.4, 44.3)} {quad(cx + 11.0, 46.5, cx + 8.6, 47.0)} {quad(cx + 5.6, 46.7, cx + 4.5, 51.1)} Z"
        return SpeciesFit(z_offset=-88, paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.22),
            Prim(d=dome_d, grad=lin_grad(cx - 39, 50, cx + 39, 78, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=fold_d, fill="accent_primary:-0.30", opacity=0.32),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.30),
            Prim(d=band_d, grad=lin_grad(cx - 32, 70, cx + 32, 82, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])

    if ang == "3q":
        band_d = f"{move(93.0, 76.5)} {quad(129.0, 69.2, 161.5, 74.8)} {line(160.0, 80.0)} {quad(129.0, 74.8, 94.0, 81.6)} Z"
        sh_d = f"{move(94.0, 81.6)} {quad(129.0, 74.8, 160.0, 80.0)} {quad(129.0, 79.0, 94.0, 84.8)} Z"
        dome_d = (
            f"{move(92.0, 76.5)} {cubic(78.0, 65.8, 90.0, 49.5, 123.0, 50.0)} "
            f"{cubic(152.0, 50.5, 171.0, 60.5, 162.0, 74.8)} {quad(129.0, 69.2, 92.0, 76.5)} Z"
        )
        hi_d = f"{move(92.0, 66.5)} {cubic(100.0, 55.2, 125.0, 53.5, 144.0, 58.0)} {cubic(124.0, 58.2, 107.0, 61.2, 97.0, 68.0)} Z"
        fold_d = f"{move(88.0, 68.8)} {quad(105.0, 70.8, 119.0, 67.6)} {quad(104.0, 73.8, 88.0, 71.8)} Z"
        stem_d = f"{move(121.0, 50.5)} {quad(118.2, 43.6, 113.0, 44.4)} {quad(112.8, 46.6, 115.2, 47.0)} {quad(117.8, 46.8, 119.2, 51.3)} Z"
        return SpeciesFit(z_offset=-88, paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.26),
            Prim(d=dome_d, grad=lin_grad(81, 50, 168, 79, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=fold_d, fill="accent_primary:-0.30", opacity=0.30),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.30),
            Prim(d=band_d, grad=lin_grad(93, 70, 161, 82, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])

    if ang == "prof":
        band_d = f"{move(90.0, 76.5)} {quad(125.0, 69.8, 159.0, 75.0)} {line(157.5, 80.0)} {quad(125.0, 75.2, 91.0, 81.4)} Z"
        sh_d = f"{move(91.0, 81.4)} {quad(125.0, 75.2, 157.5, 80.0)} {quad(125.0, 79.4, 91.0, 84.4)} Z"
        dome_d = (
            f"{move(89.0, 76.5)} {cubic(75.0, 70.5, 85.0, 50.8, 120.0, 50.2)} "
            f"{cubic(149.0, 49.8, 168.0, 61.0, 159.5, 75.0)} {quad(125.0, 69.8, 89.0, 76.5)} Z"
        )
        hi_d = f"{move(91.0, 66.8)} {cubic(99.0, 55.8, 124.0, 54.2, 143.0, 58.8)} {cubic(122.0, 59.0, 105.0, 61.5, 95.5, 68.2)} Z"
        stem_d = f"{move(114.5, 50.8)} {quad(110.5, 44.0, 105.2, 45.2)} {quad(105.2, 47.4, 107.8, 47.8)} {quad(111.5, 47.4, 112.8, 51.5)} Z"
        return SpeciesFit(z_offset=-88, paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.26),
            Prim(d=dome_d, grad=lin_grad(77, 50, 166, 80, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.30),
            Prim(d=band_d, grad=lin_grad(90, 70, 159, 81, "accent_primary:-0.14", "accent_primary:-0.34")),
            Prim(d=stem_d, fill="accent_primary:-0.34"),
        ])

    # BACK (180°): z_offset=0 (effZ=150) > head (60) > both rear ear tufts (59)!
    sh_d = f"{move(cx - 33.0, 81.5)} {quad(cx, 75.5, cx + 33.0, 79.8)} {quad(cx, 80.8, cx - 33.0, 85.4)} Z"
    band_d = f"{move(cx - 33.5, 76.5)} {quad(cx, 70.2, cx + 33.5, 74.4)} {line(cx + 32.8, 79.8)} {quad(cx, 75.8, cx - 32.8, 81.8)} Z"
    dome_d = (
        f"{move(cx - 34.5, 76.5)} {cubic(cx - 45.0, 63.0, cx - 28.0, 48.8, cx + 2.0, 49.4)} "
        f"{cubic(cx + 30.0, 49.9, cx + 46.0, 60.5, cx + 34.5, 74.4)} {quad(cx, 70.2, cx - 34.5, 76.5)} Z"
    )
    hi_d = f"{move(cx - 28.5, 66.8)} {cubic(cx - 22.5, 55.0, cx - 2.0, 52.4, cx + 16.5, 56.0)} {cubic(cx, 57.0, cx - 15.5, 60.0, cx - 23.5, 68.0)} Z"
    fold_d = f"{move(cx + 9.5, 64.8)} {quad(cx + 25.5, 63.8, cx + 34.5, 68.5)} {quad(cx + 22.0, 69.5, cx + 9.5, 64.8)} Z"
    stem_d = f"{move(cx - 1.5, 49.8)} {quad(cx - 4.8, 43.2, cx - 10.2, 44.0)} {quad(cx - 10.8, 46.2, cx - 8.6, 46.8)} {quad(cx - 5.6, 46.4, cx - 4.5, 50.6)} Z"
    return SpeciesFit(z_offset=0, paths=[
        Prim(d=sh_d, fill="#2E1C28", opacity=0.26),
        Prim(d=dome_d, grad=lin_grad(cx - 42, 49, cx + 42, 79, "accent_primary:+0.22", "accent_primary:-0.04", "accent_primary:-0.28")),
        Prim(d=fold_d, fill="accent_primary:-0.30", opacity=0.28),
        Prim(d=hi_d, fill=CREAM_HI, opacity=0.22),
        Prim(d=band_d, grad=lin_grad(cx - 33, 70, cx + 33, 81, "accent_primary:-0.18", "accent_primary:-0.36")),
        Prim(d=stem_d, fill="accent_primary:-0.36"),
    ])
