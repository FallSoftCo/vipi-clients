"""Gold-standard Mobbin-grounded multi-angle tailored turtleneck & blazer (#03) for all 36 species.

Craft bar matching our #01..#36 master turnaround standard:
- Structured plum-aubergine wool A-line/tapered jacket silhouette tailored to every species
- Sculpted outward-bowed sleeves with cast-shadow separation, cream turtleneck cuff peek,
  brass surgeon-cuff buttons & thumb-lobed paws in species paw color across all 4 angles
- Authentic rolled ribbed cream knit turtleneck, notched lapels with under-roll shadow wedges,
  terracotta pocket square in welt breast pocket, flap hip pockets & burnished brass buttons
- Back tailoring: shoulder yoke, center back seam, real center-back vent slit & hem shadow
- Zero strokes (0), <= 30 paths/part across all 36 x 4 = 144 species-angle combinations
"""

from __future__ import annotations

from ...geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d
from ...schema import CREAM_HI, Prim, SpeciesFit, lin_grad, shift_hex
from ...species_registry import SpeciesSpec
from ..helpers import V4_IDS

# Curated editorial gouache plum-wool & cream-knit palette
PLUM_HI = "#75648A"
PLUM_MID = "#4D405C"
PLUM_LO = "#332940"
PLUM_DK = "#221A2C"
LAPEL_L = "#7E6E92"
LAPEL_R = "#5D4D6F"
CREAM_MID = "#EFE4D3"
CREAM_LO = "#D5C5AE"
RIB_SH = "#BFAEA0"
BRASS_HI = "#EBC67A"
BRASS_DK = "#6E4A1D"
PSQ_HI = "#EA9171"
PSQ_LO = "#C2593E"
SH_INK = "#2B1B2E"


def _paw_prims(
    px: float,
    py: float,
    paw_col: str,
    *,
    bone_id: str,
    facing: str = "3q",
    far: bool = False,
    scale: float = 1.0,
) -> list[Prim]:
    """Sculpted species-tinted paw/hand with thumb lobe & sunlit top sheen (0 strokes, 2 prims)."""
    hi = shift_hex(paw_col, -0.10 if far else 0.14)
    mid = shift_hex(paw_col, -0.20 if far else 0.0)
    lo = shift_hex(paw_col, -0.34 if far else -0.22)
    s = scale
    if facing == "back":
        d = (
            f"{move(px - 6.6 * s, py - 3.8 * s)} "
            f"{cubic(px - 8.8 * s, py + 1.4 * s, px - 8.0 * s, py + 8.2 * s, px - 1.8 * s, py + 9.8 * s)} "
            f"{cubic(px + 2.4 * s, py + 10.6 * s, px + 8.0 * s, py + 8.4 * s, px + 8.0 * s, py + 1.8 * s)} "
            f"{cubic(px + 8.0 * s, py - 1.4 * s, px + 5.6 * s, py - 4.0 * s, px + 5.0 * s, py - 4.0 * s)} Z"
        )
    else:
        d = (
            f"{move(px - 6.0 * s, py - 4.2 * s)} "
            f"{cubic(px - 8.2 * s, py + 1.8 * s, px - 5.2 * s, py + 8.8 * s, px + 1.4 * s, py + 9.8 * s)} "
            f"{cubic(px + 7.2 * s, py + 10.2 * s, px + 9.6 * s, py + 6.2 * s, px + 9.0 * s, py + 1.6 * s)} "
            f"{cubic(px + 11.8 * s, py + 0.6 * s, px + 11.2 * s, py - 3.8 * s, px + 6.8 * s, py - 3.4 * s)} "
            f"{line(px + 5.6 * s, py - 4.2 * s)} Z"
        )
    return [
        Prim(d=d, grad=lin_grad(px - 7 * s, py - 4 * s, px + 10 * s, py + 10 * s, hi, mid, lo), bone_id=bone_id),
        Prim(d=ellipse_d(px - 1.4 * s, py + 1.8 * s, 3.0 * s, 3.6 * s), fill=CREAM_HI, opacity=0.10 if far else 0.16, bone_id=bone_id),
    ]


def _hem_y(s: SpeciesSpec) -> float:
    if s.species_id == "octopus":
        return 264.0
    if s.species_id == "atlantic_puffin":
        return 277.0
    # Match/exceed species outfit_base hem (272) so zero base-layer hem ever peeks below the blazer!
    return max(s.crotch_y + 27.0, 274.0)


def _sleeve_dims(s: SpeciesSpec) -> tuple[float, float, float]:
    """Return (shoulder_anchor_hw, waist_hw, hip_hw) tailored to species silhouette."""
    is_v4 = s.species_id in V4_IDS
    sh_hw = s.shoulder_hw - (0.5 if s.species_id == "red_fox" else 0.0)
    sh_hw = max(23.0, min(35.0, sh_hw))
    w_hw = max(s.waist_hw + 3.0, sh_hw - 1.0)
    h_hw = s.hip_hw + (8.0 if is_v4 else 6.8)
    h_hw = max(h_hw, sh_hw + 4.5)
    return sh_hw, w_hw, h_hw


def _sleeve_3q_far(s: SpeciesSpec, ny: float, sy: float, sh: float) -> list[Prim]:
    x0 = 128.0 + sh - 6.0
    far_sl = (
        f"{move(x0 - 4.0, ny + 5.0)} {cubic(x0 + 11.0, ny + 12.0, x0 + 21.0, sy + 20.0, x0 + 22.0, sy + 35.0)} "
        f"{quad(x0 + 22.8, sy + 43.0, x0 + 18.0, sy + 48.0)} {line(x0 + 4.5, sy + 46.0)} "
        f"{cubic(x0 + 3.5, sy + 32.0, x0 - 0.5, sy + 18.0, x0 - 4.0, ny + 5.0)} Z"
    )
    return [
        Prim(d=far_sl, grad=lin_grad(x0 - 2, ny + 5, x0 + 22, sy + 48, PLUM_MID, PLUM_LO, PLUM_DK), bone_id="arm_r"),
        Prim(d=rounded_rect_d(x0 + 4.2, sy + 41.2, 16.0, 6.8, 2.8), fill=PLUM_DK, bone_id="arm_r"),
        Prim(d=rounded_rect_d(x0 + 5.4, sy + 46.6, 13.6, 2.4, 1.0), fill=CREAM_LO, bone_id="arm_r"),
        *_paw_prims(x0 + 12.8, sy + 50.8, s.eff_paw, bone_id="arm_r", facing="3q", far=True, scale=0.86),
    ]


def _sleeve_3q_near(s: SpeciesSpec, ny: float, sy: float, sh: float) -> list[Prim]:
    ox = 128.0 - sh + 5.0
    cast_sh = (
        f"{move(ox - 10.0, ny + 14.0)} {cubic(ox - 16.0, sy + 20.0, ox - 12.0, sy + 44.0, ox, sy + 64.0)} "
        f"{line(ox + 22.0, sy + 61.5)} {cubic(ox + 16.0, sy + 44.0, ox + 16.0, sy + 22.0, ox + 14.0, ny + 16.0)} Z"
    )
    sleeve_d = (
        f"{move(ox + 7.0, ny + 2.5)} {cubic(ox - 10.0, ny + 6.0, ox - 20.5, sy + 19.0, ox - 19.0, sy + 37.0)} "
        f"{cubic(ox - 17.5, sy + 49.0, ox - 10.5, sy + 57.0, ox - 1.5, sy + 61.2)} {line(ox + 17.2, sy + 57.6)} "
        f"{cubic(ox + 12.8, sy + 45.0, ox + 10.8, sy + 32.0, ox + 10.4, sy + 20.0)} {cubic(ox + 10.0, ny + 14.0, ox + 11.0, ny + 5.5, ox + 7.0, ny + 2.5)} Z"
    )
    hi_plane = (
        f"{move(ox + 2.5, ny + 6.0)} {cubic(ox - 9.5, ny + 9.0, ox - 16.8, sy + 21.0, ox - 15.2, sy + 37.0)} "
        f"{quad(ox - 12.2, sy + 49.5, ox - 7.5, sy + 52.5)} {cubic(ox - 9.5, sy + 37.5, ox - 7.0, sy + 22.0, ox + 2.5, ny + 6.0)} Z"
    )
    fold = f"{move(ox - 0.5, sy + 27.0)} {quad(ox + 9.5, sy + 30.5, ox + 11.0, sy + 34.0)} {quad(ox + 4.0, sy + 33.0, ox - 0.5, sy + 27.0)} Z"
    cuff_btns = f"{ellipse_d(ox + 12.2, sy + 52.0, 1.55, 1.55)} {ellipse_d(ox + 8.6, sy + 52.6, 1.55, 1.55)}"
    return [
        Prim(d=cast_sh, fill=SH_INK, opacity=0.22, bone_id="arm_l"),
        Prim(d=sleeve_d, grad=lin_grad(ox - 20.0, ny + 4.0, ox + 18.0, sy + 60.0, PLUM_HI, PLUM_MID, PLUM_LO), bone_id="arm_l"),
        Prim(d=hi_plane, fill=CREAM_HI, opacity=0.18, bone_id="arm_l"),
        Prim(d=fold, fill=PLUM_DK, opacity=0.42, bone_id="arm_l"),
        Prim(d=rounded_rect_d(ox - 3.0, sy + 50.6, 21.2, 8.6, 3.2), grad=lin_grad(ox - 3, sy + 50.6, ox + 18.2, sy + 59.2, PLUM_MID, PLUM_LO, PLUM_DK), bone_id="arm_l"),
        Prim(d=rounded_rect_d(ox - 1.2, sy + 57.6, 17.6, 3.0, 1.2), fill=CREAM_MID, bone_id="arm_l"),
        Prim(d=cuff_btns, fill=BRASS_HI, bone_id="arm_l"),
        *_paw_prims(ox + 8.0, sy + 63.0, s.eff_paw, bone_id="arm_l", facing="3q", scale=0.96),
    ]


def _sleeve_prof_near(s: SpeciesSpec, ny: float, sy: float) -> list[Prim]:
    cast_sh = (
        f"{move(114.0, ny + 12.0)} {cubic(104.0, sy + 18.0, 108.0, sy + 42.0, 128.0, sy + 57.0)} "
        f"{line(158.0, sy + 55.0)} {cubic(144.0, sy + 39.0, 136.0, sy + 22.0, 132.0, ny + 14.0)} Z"
    )
    sleeve_d = (
        f"{move(118.0, ny + 4.0)} {cubic(103.0, ny + 8.0, 97.5, sy + 22.0, 103.0, sy + 38.0)} "
        f"{cubic(107.0, sy + 50.0, 124.0, sy + 56.0, 145.5, sy + 54.0)} {line(145.5, sy + 37.5)} "
        f"{cubic(132.0, sy + 36.5, 127.0, sy + 31.0, 128.0, sy + 19.0)} {cubic(129.0, ny + 11.0, 126.0, ny + 5.0, 118.0, ny + 4.0)} Z"
    )
    hi_plane = (
        f"{move(116.0, ny + 7.0)} {cubic(106.0, ny + 10.0, 102.0, sy + 24.0, 106.5, sy + 37.0)} "
        f"{quad(110.0, sy + 43.5, 116.5, sy + 42.0)} {cubic(111.5, sy + 30.0, 112.5, sy + 16.0, 116.0, ny + 7.0)} Z"
    )
    fold = f"{move(117.0, sy + 30.0)} {quad(126.0, sy + 34.5, 130.5, sy + 38.5)} {quad(121.0, sy + 38.0, 117.0, sy + 30.0)} Z"
    cuff_btns = f"{ellipse_d(143.0, sy + 48.0, 1.55, 1.55)} {ellipse_d(143.0, sy + 43.8, 1.55, 1.55)}"
    return [
        Prim(d=cast_sh, fill=SH_INK, opacity=0.22, bone_id="arm_l"),
        Prim(d=sleeve_d, grad=lin_grad(100.0, ny + 4.0, 148.0, sy + 55.0, PLUM_HI, PLUM_MID, PLUM_LO), bone_id="arm_l"),
        Prim(d=hi_plane, fill=CREAM_HI, opacity=0.18, bone_id="arm_l"),
        Prim(d=fold, fill=PLUM_DK, opacity=0.42, bone_id="arm_l"),
        Prim(d=rounded_rect_d(139.5, sy + 36.2, 8.8, 19.6, 3.2), grad=lin_grad(139.5, sy + 36.2, 148.3, sy + 55.8, PLUM_MID, PLUM_LO, PLUM_DK), bone_id="arm_l"),
        Prim(d=rounded_rect_d(146.5, sy + 37.8, 3.0, 16.4, 1.2), fill=CREAM_MID, bone_id="arm_l"),
        Prim(d=cuff_btns, fill=BRASS_HI, bone_id="arm_l"),
        *_paw_prims(153.2, sy + 44.8, s.eff_paw, bone_id="arm_l", facing="3q", scale=0.95),
    ]


def _sleeves_sym(s: SpeciesSpec, ang: str, ny: float, sy: float, sh: float) -> list[Prim]:
    """Outward-angled sleeves with clear waist air-gap on FRONT & BACK (right wrist raised slightly for cup on FRONT)."""
    out: list[Prim] = []
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        sx = 128.0 + side * (sh - 3.5)
        raised = ang == "front" and side > 0
        wx = 128.0 + side * (sh + (22.0 if raised else 18.5))
        wy = sy + (43.0 if raised else 49.5)
        sl_d = (
            f"{move(sx - side * 4.0, ny + 3.0)} "
            f"{cubic(sx + side * 14.0, ny + 7.0, wx + side * 10.0, sy + 20.0, wx + side * 8.8, wy)} "
            f"{line(wx - side * 8.8, wy)} "
            f"{cubic(wx - side * 7.0, sy + 26.0, sx - side * 2.0, sy + 17.0, sx - side * 4.0, ny + 3.0)} Z"
        )
        g_hi, g_mid, g_lo = (PLUM_HI, PLUM_MID, PLUM_LO) if side < 0 else (PLUM_MID, PLUM_LO, PLUM_DK)
        out.extend([
            Prim(d=sl_d, grad=lin_grad(sx - 10, ny + 3, wx + 10, wy, g_hi, g_mid, g_lo), bone_id=bid),
            Prim(d=rounded_rect_d(wx - 9.2, wy - 7.0, 18.4, 7.6, 3.0), fill=PLUM_DK, bone_id=bid),
            Prim(d=rounded_rect_d(wx - 7.8, wy - 0.8, 15.6, 2.8, 1.1), fill=CREAM_MID if ang == "front" else CREAM_LO, bone_id=bid),
            Prim(d=ellipse_d(wx + side * 4.6, wy - 3.2, 1.4, 1.4), fill=BRASS_HI, bone_id=bid),
            *_paw_prims(wx, wy + 5.2, s.eff_paw, bone_id=bid, facing="back" if ang == "back" else ("3q" if side > 0 else "back"), scale=0.92),
        ])
    return out


def _fit_blazer_front(s: SpeciesSpec) -> SpeciesFit:
    cx, ny, sy = 128.0, s.neck_y, s.shoulder_y + 4.0
    wy, hem_y = s.waist_y - 2.0, _hem_y(s)
    sh, wh, hh = _sleeve_dims(s)
    v_bot = ny + 52.0
    coat_d = (
        f"{move(cx - s.neck_hw - 3.5, ny - 0.5)} "
        f"{cubic(cx - sh - 3.0, ny + 5.0, cx - wh - 2.5, wy - 6.0, cx - hh, hem_y - 6.0)} "
        f"{quad(cx - hh, hem_y + 3.0, cx - hh + 8.0, hem_y + 4.0)} "
        f"{line(cx - 5.0, hem_y + 4.0)} {quad(cx - 1.0, hem_y + 2.5, cx, hem_y - 4.5)} "
        f"{quad(cx + 1.0, hem_y + 2.5, cx + 5.0, hem_y + 4.0)} "
        f"{line(cx + hh - 8.0, hem_y + 4.0)} {quad(cx + hh, hem_y + 3.0, cx + hh, hem_y - 6.0)} "
        f"{cubic(cx + wh + 2.5, wy - 6.0, cx + sh + 3.0, ny + 5.0, cx + s.neck_hw + 3.5, ny - 0.5)} "
        f"{quad(cx, ny + 8.0, cx - s.neck_hw - 3.5, ny - 0.5)} Z"
    )
    side_sh = (
        f"{move(cx + hh * 0.44, sy + 8.0)} {cubic(cx + wh + 1.0, wy, cx + hh - 1.0, hem_y - 18.0, cx + hh - 1.0, hem_y - 5.0)} "
        f"{quad(cx + hh - 3.0, hem_y + 3.0, cx + hh * 0.56, hem_y + 4.0)} {cubic(cx + hh * 0.62, hem_y - 20.0, cx + wh * 0.60, wy + 2.0, cx + hh * 0.44, sy + 8.0)} Z"
    )
    tn_chest = f"{move(cx - 13.0, ny + 2.0)} {line(cx + 13.0, ny + 2.0)} {quad(cx + 7.5, v_bot - 14.0, cx, v_bot)} {quad(cx - 7.5, v_bot - 14.0, cx - 13.0, ny + 2.0)} Z"
    tn_collar = f"{move(cx - 15.0, ny - 2.0)} {quad(cx, ny + 3.5, cx + 15.0, ny - 2.0)} {line(cx + 14.0, ny + 12.0)} {quad(cx, ny + 17.5, cx - 14.0, ny + 12.0)} Z"
    tn_ribs = " ".join(rounded_rect_d(cx + ox - 0.9, ny + 3.2, 1.8, 9.6, 0.8) for ox in (-9.5, -5.0, 0.0, 5.0, 9.5))
    tn_sh = f"{move(cx - 14.0, ny + 12.0)} {quad(cx, ny + 18.2, cx + 14.0, ny + 12.0)} {line(cx + 12.8, ny + 15.6)} {quad(cx, ny + 21.0, cx - 12.8, ny + 15.6)} Z"
    lap_l_sh = f"{move(cx - s.neck_hw - 3.5, ny + 2.0)} {line(cx - 22.0, ny + 26.0)} {line(cx - 13.5, ny + 30.0)} {line(cx - 1.5, v_bot + 6.0)} {line(cx - 0.8, v_bot)} {line(cx - 13.0, ny + 12.0)} Z"
    lap_r_sh = f"{move(cx + s.neck_hw + 3.5, ny + 2.0)} {line(cx + 22.0, ny + 26.0)} {line(cx + 13.5, ny + 30.0)} {line(cx + 1.5, v_bot + 6.0)} {line(cx + 0.8, v_bot)} {line(cx + 13.0, ny + 12.0)} Z"
    lap_l = f"{move(cx - s.neck_hw - 3.0, ny)} {line(cx - 21.5, ny + 19.0)} {line(cx - 15.2, ny + 21.5)} {line(cx - 20.0, ny + 26.5)} {line(cx - 1.2, v_bot + 1.5)} {line(cx - 12.2, ny + 2.5)} Z"
    lap_r = f"{move(cx + s.neck_hw + 3.0, ny)} {line(cx + 21.5, ny + 19.0)} {line(cx + 15.2, ny + 21.5)} {line(cx + 20.0, ny + 26.5)} {line(cx + 1.2, v_bot + 1.5)} {line(cx + 12.2, ny + 2.5)} Z"
    cw_x, cw_y = cx + max(13.5, hh * 0.36), ny + 37.5
    psq_d = f"{move(cw_x + 1.8, cw_y + 1.0)} {line(cw_x + 4.4, cw_y - 5.2)} {line(cw_x + 8.0, cw_y - 1.8)} {line(cw_x + 10.2, cw_y - 4.8)} {line(cw_x + 12.4, cw_y + 1.0)} Z"
    py = max(v_bot + 11.0, wy + 10.0)
    pw = max(12.5, min(17.5, hh * 0.40))
    pox = max(9.5, hh * 0.30)
    pock_sh = f"{rounded_rect_d(cx - pox - pw, py + 3.5, pw, 4.8, 1.8)} {rounded_rect_d(cx + pox, py + 3.5, pw, 4.8, 1.8)}"
    pock_fl = f"{rounded_rect_d(cx - pox - pw, py, pw, 5.6, 2.0)} {rounded_rect_d(cx + pox, py, pw, 5.6, 2.0)}"
    btns = f"{ellipse_d(cx - 1.2, v_bot + 7.5, 2.9, 2.9)} {ellipse_d(cx - 1.2, v_bot + 21.0, 2.9, 2.9)}"
    btn_hi = f"{ellipse_d(cx - 2.1, v_bot + 6.6, 1.0, 1.0)} {ellipse_d(cx - 2.1, v_bot + 20.1, 1.0, 1.0)}"

    # Merge minor sleeve trim/button dots cleanly so FRONT stays <= 28 paths/part!
    return SpeciesFit(paths=[
        *_sleeves_sym(s, "front", ny, sy, sh),
        Prim(d=coat_d, grad=lin_grad(cx - hh, ny, cx + hh, hem_y, PLUM_HI, PLUM_MID, PLUM_LO), bone_id="torso"),
        Prim(d=side_sh, fill=PLUM_DK, opacity=0.34, bone_id="torso"),
        Prim(d=tn_chest, grad=lin_grad(cx - 11, ny, cx + 11, v_bot, CREAM_HI, CREAM_MID, CREAM_LO), bone_id="torso"),
        Prim(d=tn_sh, fill=RIB_SH, opacity=0.52, bone_id="torso"),
        Prim(d=tn_collar, grad=lin_grad(cx - 14, ny, cx + 14, ny + 16, CREAM_HI, CREAM_LO), bone_id="torso"),
        Prim(d=tn_ribs, fill=RIB_SH, opacity=0.45, bone_id="torso"),
        Prim(d=f"{move(cx - 14.5, ny - 1.8)} {quad(cx, ny + 7.5, cx + 14.5, ny - 1.8)} Z", fill=SH_INK, opacity=0.18, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 1.0, v_bot, 2.0, hem_y - v_bot - 3.5, 1.0), fill=PLUM_DK, opacity=0.55, bone_id="torso"),
        Prim(d=lap_l_sh + " " + lap_r_sh, fill=PLUM_DK, opacity=0.38, bone_id="torso"),
        Prim(d=lap_l, grad=lin_grad(cx - 24, ny, cx - 2, v_bot, LAPEL_L, PLUM_MID), bone_id="torso"),
        Prim(d=lap_r, grad=lin_grad(cx + 2, ny, cx + 24, v_bot, LAPEL_R, PLUM_LO), bone_id="torso"),
        Prim(d=psq_d, grad=lin_grad(cw_x, cw_y - 6, cw_x + 13, cw_y + 1, PSQ_HI, PSQ_LO), bone_id="torso"),
        Prim(d=rounded_rect_d(cw_x, cw_y, 14.2, 3.6, 1.4), fill=PLUM_DK, bone_id="torso"),
        Prim(d=pock_sh, fill=PLUM_DK, opacity=0.65, bone_id="torso"),
        Prim(d=pock_fl, fill=LAPEL_R, bone_id="torso"),
        Prim(d=btns, fill=BRASS_DK, bone_id="torso"),
        Prim(d=btn_hi, fill=BRASS_HI, bone_id="torso"),
    ])


def build_blazer_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    """Build gold-standard tailored turtleneck & blazer across FRONT, 3/4 R, PROFILE & BACK."""
    if ang == "front":
        return _fit_blazer_front(s)
    cx = 128.0
    ny = s.neck_y + (1.0 if ang != "back" else 0.0)
    sy = s.shoulder_y + 4.0
    wy = s.waist_y - 2.0
    hem_y = _hem_y(s)
    sh, wh, hh = _sleeve_dims(s)
    v_bot = ny + 50.0

    if ang == "3q":
        coat_d = (
            f"{move(cx - 19.0, ny - 1.0)} {cubic(cx - sh - 3.5, ny + 4.5, cx - wh - 2.0, wy - 10.0, cx - wh - 1.0, wy + 3.0)} "
            f"{cubic(cx - hh + 0.5, wy + 20.0, cx - hh - 4.5, hem_y - 12.0, cx - hh - 2.5, hem_y)} "
            f"{quad(cx + 6.0, hem_y + 8.5, cx + hh + 3.5, hem_y - 1.5)} "
            f"{cubic(cx + hh + 6.5, hem_y - 20.0, cx + wh + 6.5, wy + 16.0, cx + wh + 3.0, wy + 2.0)} "
            f"{cubic(cx + wh + 4.0, wy - 14.0, cx + sh + 1.5, ny + 5.0, cx + s.neck_hw + 1.0, ny - 1.0)} Z"
        )
        right_sh = (
            f"{move(cx + hh * 0.42, ny + 16.0)} {cubic(cx + wh + 1.0, wy - 6.0, cx + hh + 2.0, hem_y - 22.0, cx + hh + 1.5, hem_y - 2.0)} "
            f"{line(cx + hh * 0.56, hem_y + 3.0)} {cubic(cx + hh * 0.58, hem_y - 24.0, cx + wh * 0.56, wy + 4.0, cx + hh * 0.42, ny + 16.0)} Z"
        )
        tn_chest = f"{move(cx - 4.0, ny + 2.0)} {line(cx + 18.0, ny + 2.0)} {quad(cx + 14.5, v_bot - 14.0, cx + 10.0, v_bot)} {quad(cx + 1.5, v_bot - 14.0, cx - 4.0, ny + 2.0)} Z"
        tn_collar = f"{move(cx - 7.0, ny - 2.5)} {quad(cx + 7.5, ny + 3.2, cx + 20.0, ny - 2.5)} {line(cx + 19.0, ny + 12.0)} {quad(cx + 7.5, ny + 17.5, cx - 6.0, ny + 12.0)} Z"
        tn_ribs = " ".join(rounded_rect_d(cx + 7.5 + ox - 0.9, ny + 2.8, 1.8, 9.8, 0.8) for ox in (-8.5, -3.5, 1.5, 6.5))
        lap_sh = (
            f"{move(cx - 14.0, ny + 1.0)} {line(cx - 10.5, ny + 28.0)} {line(cx + 9.0, v_bot + 5.0)} {line(cx + 9.5, v_bot)} {line(cx - 3.0, ny + 12.0)} Z "
            f"{move(cx + 20.0, ny + 1.0)} {line(cx + 25.5, ny + 26.0)} {line(cx + 11.5, v_bot + 5.0)} {line(cx + 11.0, v_bot)} {line(cx + 16.5, ny + 12.0)} Z"
        )
        lap_l = f"{move(cx - 13.0, ny)} {line(cx - 16.5, ny + 19.0)} {line(cx - 9.2, ny + 21.8)} {line(cx - 13.8, ny + 27.0)} {line(cx + 9.0, v_bot + 1.5)} {line(cx - 2.8, ny + 2.0)} Z"
        lap_r = f"{move(cx + 19.0, ny)} {line(cx + 27.0, ny + 19.0)} {line(cx + 21.2, ny + 21.5)} {line(cx + 25.0, ny + 27.0)} {line(cx + 11.5, v_bot + 1.5)} {line(cx + 17.2, ny + 2.0)} Z"
        cw_x, cw_y = cx + max(18.0, hh * 0.42), ny + 36.5
        psq_d = f"{move(cw_x + 1.2, cw_y + 1.0)} {line(cw_x + 3.2, cw_y - 5.0)} {line(cw_x + 6.4, cw_y - 1.8)} {line(cw_x + 8.6, cw_y - 4.4)} {line(cw_x + 10.2, cw_y + 1.0)} Z"
        py = max(v_bot + 10.0, wy + 10.0)
        btns = f"{ellipse_d(cx + 9.5, v_bot + 7.5, 2.8, 2.8)} {ellipse_d(cx + 9.5, v_bot + 20.5, 2.8, 2.8)}"
        btn_hi = f"{ellipse_d(cx + 8.6, v_bot + 6.6, 0.95, 0.95)} {ellipse_d(cx + 8.6, v_bot + 19.6, 0.95, 0.95)}"
        near = _sleeve_3q_near(s, ny, sy, sh)
        far = _sleeve_3q_far(s, ny, sy, sh)
        return SpeciesFit(paths=[
            *far,
            Prim(d=coat_d, grad=lin_grad(cx - hh, ny, cx + hh, hem_y, PLUM_HI, PLUM_MID, PLUM_LO), bone_id="torso"),
            Prim(d=right_sh, fill=PLUM_DK, opacity=0.30, bone_id="torso"),
            Prim(d=f"{move(cx - 14, ny)} {quad(cx + 6, ny + 15, cx + 19, ny)} Z", fill=SH_INK, opacity=0.22, bone_id="torso"),
            Prim(d=tn_chest, grad=lin_grad(cx - 2, ny, cx + 18, v_bot, CREAM_HI, CREAM_MID, CREAM_LO), bone_id="torso"),
            Prim(d=tn_collar, grad=lin_grad(cx - 6, ny, cx + 20, ny + 16, CREAM_HI, CREAM_LO), bone_id="torso"),
            Prim(d=tn_ribs, fill=RIB_SH, opacity=0.45, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 9.5, v_bot, 2.0, hem_y - v_bot - 3.5, 1.0), fill=PLUM_DK, opacity=0.52, bone_id="torso"),
            Prim(d=lap_sh, fill=PLUM_DK, opacity=0.36, bone_id="torso"),
            Prim(d=lap_l, grad=lin_grad(cx - 16, ny, cx + 9, v_bot, LAPEL_L, PLUM_MID), bone_id="torso"),
            Prim(d=lap_r, grad=lin_grad(cx + 12, ny, cx + 27, v_bot, LAPEL_R, PLUM_LO), bone_id="torso"),
            Prim(d=psq_d, grad=lin_grad(cw_x, cw_y - 5, cw_x + 11, cw_y + 1, PSQ_HI, PSQ_LO), bone_id="torso"),
            Prim(d=rounded_rect_d(cw_x, cw_y, 11.4, 3.4, 1.3), fill=PLUM_DK, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 18.0, py + 2.8, 16.0, 4.6, 1.8), fill=PLUM_DK, opacity=0.62, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 18.0, py, 16.0, 5.2, 1.8), fill=LAPEL_R, bone_id="torso"),
            Prim(d=btns, fill=BRASS_DK, bone_id="torso"),
            Prim(d=btn_hi, fill=BRASS_HI, bone_id="torso"),
            *near,
        ])

    if ang == "prof":
        coat_d = (
            f"{move(111.5, ny - 1.0)} {cubic(97.5, ny + 5.0, 95.0, wy - 8.0, 98.0, wy + 4.0)} "
            f"{cubic(90.0, wy + 22.0, 88.0, hem_y - 12.0, 90.5, hem_y)} "
            f"{quad(128.0, hem_y + 8.0, 163.0, hem_y - 1.0)} "
            f"{cubic(166.5, hem_y - 18.0, 163.0, wy + 16.0, 155.5, wy + 2.0)} "
            f"{cubic(159.0, wy - 16.0, 153.0, ny + 14.0, 141.5, ny - 1.0)} Z"
        )
        tn_ribs = " ".join(rounded_rect_d(129.0 + k * 4.2, ny + 2.0, 1.7, 10.2, 0.8) for k in range(4))
        return SpeciesFit(paths=[
            Prim(d=coat_d, grad=lin_grad(91.0, ny, 165.0, hem_y, PLUM_HI, PLUM_MID, PLUM_LO), bone_id="torso"),
            Prim(d=f"{move(112, ny - 1)} {quad(128, ny + 14, 142, ny - 1)} Z", fill=SH_INK, opacity=0.22, bone_id="torso"),
            Prim(d=rounded_rect_d(123.5, ny - 2.0, 23.5, 15.2, 5.2), grad=lin_grad(123, ny - 2, 147, ny + 13, CREAM_HI, CREAM_LO), bone_id="torso"),
            Prim(d=tn_ribs, fill=RIB_SH, opacity=0.45, bone_id="torso"),
            Prim(d=f"{move(134, ny + 2)} {line(146, ny + 2)} {line(156, ny + 24)} {line(149, ny + 28)} {line(141, ny + 44)} {line(134, ny + 18)} Z", fill=PLUM_DK, opacity=0.36, bone_id="torso"),
            Prim(d=f"{move(133, ny + 1)} {line(145, ny + 1)} {line(155, ny + 22)} {line(148, ny + 24)} {line(151, ny + 29)} {line(140, ny + 42)} {line(132, ny + 14)} Z", grad=lin_grad(132, ny + 1, 155, ny + 42, LAPEL_L, PLUM_MID), bone_id="torso"),
            Prim(d=rounded_rect_d(129.0, wy + 16.0, 20.0, 4.8, 2.0), fill=PLUM_DK, opacity=0.62, bone_id="torso"),
            Prim(d=rounded_rect_d(129.0, wy + 13.5, 20.0, 5.2, 2.0), fill=LAPEL_R, bone_id="torso"),
            Prim(d=ellipse_d(150.2, v_bot + 7.0, 2.7, 2.7), fill=BRASS_DK, bone_id="torso"),
            Prim(d=ellipse_d(149.4, v_bot + 6.2, 0.95, 0.95), fill=BRASS_HI, bone_id="torso"),
            Prim(d=f"{move(90.5, hem_y - 3)} {quad(128, hem_y + 4, 161.5, hem_y - 3)} {line(161.5, hem_y + 1)} {quad(128, hem_y + 8, 90.5, hem_y + 1)} Z", fill=PLUM_DK, opacity=0.40, bone_id="torso"),
            *_sleeve_prof_near(s, ny, sy),
        ])

    # BACK: tailored shoulder yoke, waist darts, center back seam & real center-back vent slit!
    coat_d = (
        f"{move(cx - s.neck_hw - 3.5, ny)} {cubic(cx - sh - 2.5, ny + 5.0, cx - wh - 2.0, wy - 8.0, cx - wh - 1.0, wy + 4.0)} "
        f"{cubic(cx - hh - 2.0, wy + 20.0, cx - hh - 3.0, hem_y - 14.0, cx - hh + 1.0, hem_y)} "
        f"{quad(cx, hem_y + 7.5, cx + hh - 1.0, hem_y)} "
        f"{cubic(cx + hh + 3.0, hem_y - 14.0, cx + hh + 2.0, wy + 20.0, cx + wh + 1.0, wy + 4.0)} "
        f"{cubic(cx + wh + 2.0, wy - 8.0, cx + sh + 2.5, ny + 5.0, cx + s.neck_hw + 3.5, ny)} Z"
    )
    darts = (
        f"{move(cx - sh * 0.42, ny + 26)} {quad(cx - wh * 0.46, wy + 4, cx - hh * 0.40, hem_y - 26)} {line(cx - hh * 0.40 + 2.2, hem_y - 26)} {quad(cx - wh * 0.46 + 2.2, wy + 4, cx - sh * 0.42 + 2.0, ny + 26)} Z "
        f"{move(cx + sh * 0.42, ny + 26)} {quad(cx + wh * 0.46, wy + 4, cx + hh * 0.40, hem_y - 26)} {line(cx + hh * 0.40 - 2.2, hem_y - 26)} {quad(cx + wh * 0.46 - 2.2, wy + 4, cx + sh * 0.42 - 2.0, ny + 26)} Z"
    )
    return SpeciesFit(paths=[
        Prim(d=coat_d, grad=lin_grad(cx - hh, ny, cx + hh, hem_y, PLUM_HI, PLUM_MID, PLUM_LO), bone_id="torso"),
        *_sleeves_sym(s, "back", ny, sy, sh),
        Prim(d=f"{move(cx - sh + 2, ny + 18)} {quad(cx, ny + 24, cx + sh - 2, ny + 18)} {line(cx + sh - 3, ny + 22)} {quad(cx, ny + 28, cx - sh + 3, ny + 22)} Z", fill=PLUM_DK, opacity=0.40, bone_id="torso"),
        Prim(d=f"{move(cx - 24, ny + 7)} {quad(cx - 10, ny + 12, cx - 2, ny + 14)} {quad(cx - 12, ny + 16, cx - 24, ny + 11)} Z", fill=CREAM_HI, opacity=0.16, bone_id="torso"),
        Prim(d=darts, fill=PLUM_DK, opacity=0.28, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 1.1, ny + 24, 2.2, hem_y - ny - 24, 1.0), fill=PLUM_DK, opacity=0.42, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 1.8, hem_y - 28, 3.6, 29.0, 1.2), fill=PLUM_DK, opacity=0.68, bone_id="torso"),
        Prim(d=f"{move(cx - hh + 2, hem_y - 3)} {quad(cx, hem_y + 4, cx + hh - 2, hem_y - 3)} {line(cx + hh - 2, hem_y + 1)} {quad(cx, hem_y + 8, cx - hh + 2, hem_y + 1)} Z", fill=PLUM_DK, opacity=0.38, bone_id="torso"),
        Prim(d=f"{move(cx - s.neck_hw, ny)} {quad(cx, ny + 11, cx + s.neck_hw, ny)} Z", fill=SH_INK, opacity=0.20, bone_id="torso"),
    ])
