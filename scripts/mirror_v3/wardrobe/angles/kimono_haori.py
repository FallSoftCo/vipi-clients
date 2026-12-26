"""Gold-standard Mobbin-grounded multi-angle aizome indigo kimono haori (#19) for all 36 species.

Craft bar matching our #01..#36 master turnaround standard:
- Rich aizome indigo silk-cotton haori (#566891 -> #374464 -> #222B43) draping cleanly past hips
  so zero base-layer hem ever peeks underneath
- Wide draped rectangular Japanese sode kimono sleeves sculpted ON TOP of body in 3/4 & PROFILE
  with soft under-sleeve cast shadow, dark sleeve-mouth lining, ivory juban cuff peek & species paws
- Authentic living left-over-right folded ivory eri collar (y-fold) across FRONT, 3/4 R & PROFILE
- Vermilion braided haori-himo tie cord, pom knot & hanging tassels + ochre obi sash peek
- Golden-ochre scalloped seigaiha wave border wrapping around hem on all 4 angles + kamon crests
- Zero strokes (0), <= 30 paths/part across all 36 x 4 = 144 species-angle combinations
"""

from __future__ import annotations

from ...geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d
from ...schema import CREAM_HI, Prim, SpeciesFit, lin_grad, shift_hex
from ...species_registry import SpeciesSpec
from ..helpers import V4_IDS

IND_HI = "#566891"
IND_MID = "#374464"
IND_LO = "#242D45"
IND_DK = "#161D30"
ERI_HI = "#FBF5EA"
ERI_LO = "#E0D1B9"
GOLD = "#E4B969"
GOLD_LO = "#B88B42"
VER_HI = "#E27054"
VER_LO = "#AD432E"
SH_INK = "#1E1928"


def _paw_prims(
    px: float,
    py: float,
    paw_col: str,
    *,
    bone_id: str,
    facing: str = "3q",
    far: bool = False,
    scale: float = 0.92,
) -> list[Prim]:
    hi = shift_hex(paw_col, -0.10 if far else 0.14)
    mid = shift_hex(paw_col, -0.20 if far else 0.0)
    lo = shift_hex(paw_col, -0.34 if far else -0.22)
    s = scale
    if facing == "back":
        d = (
            f"{move(px - 6.4 * s, py - 3.6 * s)} "
            f"{cubic(px - 8.6 * s, py + 1.4 * s, px - 7.8 * s, py + 8.0 * s, px - 1.6 * s, py + 9.4 * s)} "
            f"{cubic(px + 2.4 * s, py + 10.2 * s, px + 7.8 * s, py + 8.2 * s, px + 7.8 * s, py + 1.8 * s)} "
            f"{cubic(px + 7.8 * s, py - 1.4 * s, px + 5.4 * s, py - 3.8 * s, px + 4.8 * s, py - 3.8 * s)} Z"
        )
    else:
        d = (
            f"{move(px - 5.8 * s, py - 4.0 * s)} "
            f"{cubic(px - 8.0 * s, py + 1.8 * s, px - 5.0 * s, py + 8.6 * s, px + 1.4 * s, py + 9.6 * s)} "
            f"{cubic(px + 7.0 * s, py + 10.0 * s, px + 9.4 * s, py + 6.0 * s, px + 8.8 * s, py + 1.6 * s)} "
            f"{cubic(px + 11.4 * s, py + 0.6 * s, px + 10.8 * s, py - 3.6 * s, px + 6.6 * s, py - 3.2 * s)} "
            f"{line(px + 5.4 * s, py - 4.0 * s)} Z"
        )
    return [
        Prim(d=d, grad=lin_grad(px - 7 * s, py - 4 * s, px + 10 * s, py + 9 * s, hi, mid, lo), bone_id=bone_id),
        Prim(d=ellipse_d(px - 1.2 * s, py + 1.6 * s, 2.8 * s, 3.4 * s), fill=CREAM_HI, opacity=0.10 if far else 0.15, bone_id=bone_id),
    ]


def _hem_y(s: SpeciesSpec) -> float:
    if s.species_id == "octopus":
        return 264.0
    if s.species_id == "atlantic_puffin":
        return 277.0
    return max(s.crotch_y + 27.0, 274.0)


def _dims(s: SpeciesSpec) -> tuple[float, float]:
    is_v4 = s.species_id in V4_IDS
    sh = max(24.0, min(36.0, s.shoulder_hw + 2.0))
    hh = max(sh + 5.0, s.hip_hw + (8.6 if is_v4 else 7.4))
    return sh, hh


def _seigaiha_waves(x0: float, x1: float, hem_y: float, n_w: int = 5) -> tuple[str, str]:
    ww = (x1 - x0) / n_w
    outer = " ".join(
        f"{move(x0 + i * ww, hem_y - 1.0)} {quad(x0 + (i + 0.5) * ww, hem_y - 13.0, x0 + (i + 1.0) * ww, hem_y - 1.0)} Z"
        for i in range(n_w)
    )
    inner = " ".join(
        f"{move(x0 + i * ww + 2.8, hem_y - 1.0)} {quad(x0 + (i + 0.5) * ww, hem_y - 8.2, x0 + (i + 1.0) * ww - 2.8, hem_y - 1.0)} Z"
        for i in range(n_w)
    )
    return outer, inner


def _sode_sym(s: SpeciesSpec, ang: str, ny: float, sy: float, sh: float) -> list[Prim]:
    """Wide draped square Japanese sode sleeves for FRONT & BACK (single authentic wrist paw — zero double paws!)."""
    out: list[Prim] = []
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        sx = 128.0 + side * (sh - 4.5)
        ox = sx + side * (22.0 if s.species_id in V4_IDS else min(24.0, s.arm_dx_end + 8.0))
        bot_y = sy + 56.0
        sode_d = (
            f"{move(sx, ny + 3.0)} {quad(ox - side * 2.0, ny + 4.0, ox, ny + 14.0)} "
            f"{line(ox - side * 1.5, bot_y - 6.0)} {quad(ox - side * 4.5, bot_y + 2.5, ox - side * 11.5, bot_y + 2.0)} "
            f"{line(sx - side * 2.5, bot_y - 4.0)} Z"
        )
        g_hi = shift_hex(IND_HI, -0.05) if side > 0 else IND_HI
        # Bottom outer kimono sleeve cuff trim + ivory juban inner peek aligned to real paw exit!
        cuff_y = sy + 44.0
        out.extend([
            Prim(d=sode_d, grad=lin_grad(sx, ny + 3, ox, bot_y, g_hi, IND_MID, IND_LO), bone_id=bid),
            Prim(d=rounded_rect_d(min(sx, ox) + 2.0, bot_y - 10.5, abs(ox - sx) - 4.5, 3.6, 1.4), fill=GOLD, opacity=0.46, bone_id=bid),
            Prim(d=rounded_rect_d(ox - side * 5.2 - 2.0, cuff_y - 14.0, 4.0, 18.0, 1.4), fill=IND_DK, opacity=0.62, bone_id=bid),
            Prim(d=rounded_rect_d(ox - side * 4.4 - 1.5, cuff_y - 11.0, 3.0, 12.0, 1.2), fill=ERI_LO, bone_id=bid),
        ])
        if ang == "back":
            out.extend(_paw_prims(ox - side * 4.0, bot_y + 1.5, s.eff_paw, bone_id=bid, facing="back", scale=0.86))
    return out


def _sode_3q_far(s: SpeciesSpec, ny: float, sy: float, sh: float) -> list[Prim]:
    x0 = 128.0 + sh - 7.0
    ox = x0 + 21.0
    bot_y = sy + 56.0
    sode_d = (
        f"{move(x0 - 2.0, ny + 5.0)} {quad(ox - 2.0, ny + 8.0, ox, ny + 17.0)} "
        f"{line(ox - 1.0, bot_y - 5.0)} {quad(ox - 5.0, bot_y + 2.5, ox - 10.5, bot_y + 2.0)} "
        f"{line(x0 - 2.0, bot_y - 4.0)} Z"
    )
    return [
        Prim(d=sode_d, grad=lin_grad(x0, ny + 5, ox, bot_y, IND_MID, IND_LO, IND_DK), bone_id="arm_r"),
        Prim(d=rounded_rect_d(x0 + 1.5, bot_y - 10.5, ox - x0 - 4.5, 3.6, 1.4), fill=GOLD, opacity=0.40, bone_id="arm_r"),
        Prim(d=rounded_rect_d(ox - 5.8, ny + 18.0, 3.8, 22.0, 1.4), fill=IND_DK, opacity=0.72, bone_id="arm_r"),
        *_paw_prims(ox - 4.5, bot_y + 1.2, s.eff_paw, bone_id="arm_r", facing="3q", far=True, scale=0.82),
    ]


def _sode_3q_near(s: SpeciesSpec, ny: float, sy: float, sh: float) -> list[Prim]:
    """Draped near square sode sleeve layered ON TOP of haori body with soft cast shadow."""
    rx = 128.0 - sh + 9.0
    lx = rx - 29.0
    bot_y = sy + 56.0
    cast_sh = (
        f"{move(lx - 2.0, ny + 12.0)} {line(rx + 6.0, ny + 10.0)} "
        f"{line(rx + 5.0, bot_y + 1.0)} {quad(rx - 8.0, bot_y + 7.0, lx + 2.0, bot_y + 2.0)} Z"
    )
    sode_d = (
        f"{move(rx + 2.0, ny + 2.0)} {cubic(rx - 12.0, ny + 2.0, lx - 2.0, ny + 10.0, lx - 2.0, ny + 22.0)} "
        f"{line(lx - 1.0, bot_y - 6.0)} {quad(lx + 1.5, bot_y + 4.0, lx + 12.0, bot_y + 3.0)} "
        f"{line(rx + 1.0, bot_y - 2.0)} {cubic(rx + 3.0, ny + 38.0, rx + 5.0, ny + 18.0, rx + 2.0, ny + 2.0)} Z"
    )
    hi_plane = (
        f"{move(rx - 2.0, ny + 7.0)} {cubic(rx - 12.0, ny + 8.0, lx + 2.0, ny + 14.0, lx + 2.5, ny + 24.0)} "
        f"{line(lx + 4.0, bot_y - 12.0)} {quad(lx + 9.0, bot_y - 22.0, rx - 2.0, ny + 7.0)} Z"
    )
    mouth_d = (
        f"{move(rx - 4.0, ny + 24.0)} {quad(rx + 3.0, ny + 24.0, rx + 3.0, ny + 34.0)} "
        f"{line(rx + 2.0, ny + 48.0)} {quad(rx - 4.0, ny + 50.0, rx - 4.0, ny + 38.0)} Z"
    )
    return [
        Prim(d=cast_sh, fill=SH_INK, opacity=0.26, bone_id="arm_l"),
        Prim(d=sode_d, grad=lin_grad(lx - 2, ny + 2, rx + 4, bot_y, IND_HI, IND_MID, IND_LO), bone_id="arm_l"),
        Prim(d=hi_plane, fill=CREAM_HI, opacity=0.14, bone_id="arm_l"),
        Prim(d=rounded_rect_d(lx + 2.0, bot_y - 11.5, rx - lx - 3.0, 3.8, 1.5), fill=GOLD, opacity=0.52, bone_id="arm_l"),
        Prim(d=mouth_d, fill=IND_DK, opacity=0.82, bone_id="arm_l"),
        Prim(d=rounded_rect_d(rx - 1.5, ny + 27.0, 3.6, 15.0, 1.4), fill=ERI_LO, bone_id="arm_l"),
        Prim(d=ellipse_d((lx + rx) * 0.5 - 2.0, ny + 22.0, 3.4, 3.4), fill=GOLD, opacity=0.72, bone_id="arm_l"),
        *_paw_prims(rx + 3.5, ny + 35.5, s.eff_paw, bone_id="arm_l", facing="3q", scale=0.86),
    ]


def _sode_prof_near(s: SpeciesSpec, ny: float, sy: float) -> list[Prim]:
    """Side-profile draped sode sleeve hanging cleanly from shoulder with forward sleeve mouth & paw."""
    bot_y = sy + 52.0
    cast_sh = (
        f"{move(102.0, ny + 12.0)} {line(140.0, ny + 10.0)} {line(142.0, bot_y + 1.0)} "
        f"{quad(120.0, bot_y + 7.0, 102.0, bot_y + 1.0)} Z"
    )
    sode_d = (
        f"{move(114.0, ny + 3.0)} {cubic(98.0, ny + 7.0, 94.0, ny + 20.0, 96.0, bot_y - 6.0)} "
        f"{quad(98.0, bot_y + 4.0, 114.0, bot_y + 3.0)} "
        f"{line(136.0, bot_y - 2.0)} {cubic(138.0, ny + 36.0, 134.0, ny + 14.0, 128.0, ny + 3.0)} Z"
    )
    hi_plane = (
        f"{move(112.0, ny + 7.0)} {quad(100.0, ny + 14.0, 101.0, bot_y - 10.0)} "
        f"{line(108.0, bot_y - 12.0)} {quad(109.0, ny + 24.0, 112.0, ny + 7.0)} Z"
    )
    mouth_d = (
        f"{move(128.0, ny + 22.0)} {quad(138.0, ny + 22.0, 138.0, ny + 32.0)} "
        f"{line(136.0, ny + 44.0)} {quad(128.0, ny + 46.0, 128.0, ny + 36.0)} Z"
    )
    return [
        Prim(d=cast_sh, fill=SH_INK, opacity=0.26, bone_id="arm_l"),
        Prim(d=sode_d, grad=lin_grad(95, ny + 3, 138, bot_y, IND_HI, IND_MID, IND_LO), bone_id="arm_l"),
        Prim(d=hi_plane, fill=CREAM_HI, opacity=0.14, bone_id="arm_l"),
        Prim(d=rounded_rect_d(99.0, bot_y - 12.0, 34.0, 4.0, 1.5), fill=GOLD, opacity=0.52, bone_id="arm_l"),
        Prim(d=mouth_d, fill=IND_DK, opacity=0.82, bone_id="arm_l"),
        Prim(d=rounded_rect_d(132.5, ny + 25.0, 3.6, 15.0, 1.4), fill=ERI_LO, bone_id="arm_l"),
        Prim(d=ellipse_d(114.0, ny + 22.0, 3.4, 3.4), fill=GOLD, opacity=0.72, bone_id="arm_l"),
        *_paw_prims(141.0, ny + 33.5, s.eff_paw, bone_id="arm_l", facing="3q", scale=0.86),
    ]


def build_kimono_fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    """Build gold-standard aizome indigo kimono haori across FRONT, 3/4 R, PROFILE & BACK."""
    cx = 128.0
    ny = s.neck_y + (1.0 if ang != "back" else 0.0)
    sy = s.shoulder_y + 4.0
    wy = s.waist_y - 2.0
    hem_y = _hem_y(s)
    sh, hh = _dims(s)

    if ang == "front":
        body_d = (
            f"{move(cx - s.neck_hw - 3.5, ny - 0.5)} {line(cx - sh, sy - 1.0)} "
            f"{line(cx - hh, hem_y - 2.0)} {quad(cx, hem_y + 5.0, cx + hh, hem_y - 2.0)} "
            f"{line(cx + sh, sy - 1.0)} {line(cx + s.neck_hw + 3.5, ny - 0.5)} Z"
        )
        waves, waves_in = _seigaiha_waves(cx - hh + 4.0, cx + hh - 4.0, hem_y, 5)
        inner_d = f"{move(cx - 12.0, ny - 0.5)} {line(cx + 12.0, ny - 0.5)} {line(cx + 11.5, hem_y + 1.5)} {line(cx - 11.5, hem_y + 1.5)} Z"
        # Authentic living left-over-right folded ivory eri collar (wearer's left = viewer's right on top!)
        eri_under = f"{move(cx - 13.0, ny - 0.5)} {line(cx - 7.5, ny - 0.5)} {line(cx + 1.5, ny + 22.0)} {line(cx - 2.5, ny + 25.0)} Z"
        eri_over = f"{move(cx + 13.0, ny - 0.5)} {line(cx + 7.5, ny - 0.5)} {line(cx - 5.5, ny + 34.0)} {line(cx - 0.5, ny + 36.0)} Z"
        ok_l = f"{move(cx - s.neck_hw - 3.0, ny - 0.5)} {line(cx - 11.5, ny - 0.5)} {line(cx - 10.0, hem_y + 2.5)} {line(cx - 18.5, hem_y + 2.0)} Z"
        ok_r = f"{move(cx + s.neck_hw + 3.0, ny - 0.5)} {line(cx + 11.5, ny - 0.5)} {line(cx + 10.0, hem_y + 2.5)} {line(cx + 18.5, hem_y + 2.0)} Z"
        hy = ny + 44.0
        cord_d = f"{move(cx - 11.0, hy - 1.8)} {quad(cx, hy + 2.0, cx + 11.0, hy - 1.8)} {line(cx + 11.0, hy + 1.6)} {quad(cx, hy + 5.2, cx - 11.0, hy + 1.6)} Z"
        tassels = f"{move(cx - 1.5, hy + 2.5)} {line(cx - 4.0, hy + 11.5)} {line(cx - 0.8, hy + 11.5)} {line(cx, hy + 3.5)} {line(cx + 0.8, hy + 11.5)} {line(cx + 4.0, hy + 11.5)} {line(cx + 1.5, hy + 2.5)} Z"
        kamon_d = (
            f"{move(cx - 22.0, ny + 25.0)} {line(cx - 18.5, ny + 28.5)} {line(cx - 22.0, ny + 32.0)} {line(cx - 25.5, ny + 28.5)} Z "
            f"{move(cx + 22.0, ny + 25.0)} {line(cx + 25.5, ny + 28.5)} {line(cx + 22.0, ny + 32.0)} {line(cx + 18.5, ny + 28.5)} Z"
        )
        return SpeciesFit(paths=[
            *_sode_sym(s, "front", ny, sy, sh),
            Prim(d=body_d, grad=lin_grad(cx - hh, ny, cx + hh, hem_y, IND_HI, IND_MID, IND_LO), bone_id="torso"),
            Prim(d=f"{move(cx + hh * 0.44, sy + 12)} {line(cx + hh - 1, hem_y - 2)} {line(cx + hh * 0.58, hem_y + 2)} {line(cx + hh * 0.44, sy + 12)} Z", fill=IND_DK, opacity=0.34, bone_id="torso"),
            Prim(d=waves, fill=GOLD, opacity=0.64, bone_id="torso"),
            Prim(d=waves_in, fill=IND_LO, opacity=0.90, bone_id="torso"),
            Prim(d=inner_d, grad=lin_grad(cx - 12, ny, cx + 12, hem_y, ERI_HI, ERI_LO), bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 11.8, wy, 23.6, 8.2, 2.0), grad=lin_grad(cx - 12, wy, cx + 12, wy + 8, GOLD, GOLD_LO), bone_id="torso"),
            Prim(d=f"{move(cx - 12.0, ny - 0.5)} {quad(cx, ny + 12.0, cx + 12.0, ny - 0.5)} Z", fill=SH_INK, opacity=0.18, bone_id="torso"),
            Prim(d=eri_under, fill=ERI_LO, bone_id="torso"),
            Prim(d=eri_over, fill=ERI_HI, bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 11.0, ny + 14.0, 2.2, hem_y - ny - 14.0, 1.0) + " " + rounded_rect_d(cx + 8.8, ny + 14.0, 2.2, hem_y - ny - 14.0, 1.0), fill=IND_DK, opacity=0.36, bone_id="torso"),
            Prim(d=ok_l, grad=lin_grad(cx - 20, ny, cx - 10, hem_y, IND_HI, IND_MID), bone_id="torso"),
            Prim(d=ok_r, grad=lin_grad(cx + 10, ny, cx + 20, hem_y, IND_MID, IND_LO), bone_id="torso"),
            Prim(d=kamon_d, fill=GOLD, opacity=0.84, bone_id="torso"),
            Prim(d=cord_d, fill=VER_HI, bone_id="torso"),
            Prim(d=f"{ellipse_d(cx - 11.5, hy, 2.5, 2.5)} {ellipse_d(cx + 11.5, hy, 2.5, 2.5)}", fill=VER_LO, bone_id="torso"),
            Prim(d=tassels, fill=VER_LO, bone_id="torso"),
            Prim(d=ellipse_d(cx, hy + 2.4, 3.6, 2.8), fill=VER_HI, bone_id="torso"),
        ])

    if ang == "3q":
        body_d = (
            f"{move(cx - 19.0, ny - 1.0)} {cubic(cx - sh - 2.0, ny + 5.0, cx - hh + 2.0, wy, cx - hh - 3.0, hem_y - 2.0)} "
            f"{quad(cx + 6.0, hem_y + 7.5, cx + hh + 3.5, hem_y - 1.5)} "
            f"{cubic(cx + hh + 6.0, hem_y - 22.0, cx + sh + 4.0, wy, cx + s.neck_hw + 1.0, ny - 1.0)} Z"
        )
        waves, waves_in = _seigaiha_waves(cx - hh + 1.0, cx + hh, hem_y, 5)
        inner_d = f"{move(cx - 1.0, ny - 0.5)} {line(cx + 18.0, ny - 0.5)} {line(cx + 19.5, hem_y + 2.0)} {line(cx + 1.0, hem_y + 2.0)} Z"
        eri_under = f"{move(cx - 2.0, ny - 0.5)} {line(cx + 3.0, ny - 0.5)} {line(cx + 11.5, ny + 22.0)} {line(cx + 7.5, ny + 24.5)} Z"
        eri_over = f"{move(cx + 18.5, ny - 0.5)} {line(cx + 13.5, ny - 0.5)} {line(cx + 5.0, ny + 33.0)} {line(cx + 9.5, ny + 35.0)} Z"
        ok_l = f"{move(cx - 10.5, ny - 0.5)} {line(cx - 0.5, ny - 0.5)} {line(cx + 2.0, hem_y + 2.5)} {line(cx - 6.5, hem_y + 2.0)} Z"
        ok_r = f"{move(cx + 17.5, ny - 0.5)} {line(cx + 25.0, ny - 0.5)} {line(cx + 26.5, hem_y + 2.0)} {line(cx + 19.0, hem_y + 2.5)} Z"
        hy = ny + 44.0
        cord_d = f"{move(cx + 2.0, hy - 1.8)} {quad(cx + 10.5, hy + 2.0, cx + 19.5, hy - 1.8)} {line(cx + 19.5, hy + 1.6)} {quad(cx + 10.5, hy + 5.2, cx + 2.0, hy + 1.6)} Z"
        tassels = f"{move(cx + 9.5, hy + 2.5)} {line(cx + 7.5, hy + 11.0)} {line(cx + 10.2, hy + 11.0)} {line(cx + 11.0, hy + 3.5)} {line(cx + 11.8, hy + 11.0)} {line(cx + 14.5, hy + 11.0)} {line(cx + 12.5, hy + 2.5)} Z"
        return SpeciesFit(paths=[
            *_sode_3q_far(s, ny, sy, sh),
            Prim(d=body_d, grad=lin_grad(cx - hh, ny, cx + hh, hem_y, IND_HI, IND_MID, IND_LO), bone_id="torso"),
            Prim(d=f"{move(cx + hh * 0.42, ny + 18)} {line(cx + hh + 2, hem_y - 2)} {line(cx + hh * 0.58, hem_y + 2)} Z", fill=IND_DK, opacity=0.34, bone_id="torso"),
            Prim(d=waves, fill=GOLD, opacity=0.64, bone_id="torso"),
            Prim(d=waves_in, fill=IND_LO, opacity=0.90, bone_id="torso"),
            Prim(d=inner_d, grad=lin_grad(cx - 1, ny, cx + 19, hem_y, ERI_HI, ERI_LO), bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 0.5, wy, 19.5, 8.2, 2.0), grad=lin_grad(cx, wy, cx + 20, wy + 8, GOLD, GOLD_LO), bone_id="torso"),
            Prim(d=f"{move(cx - 1.5, ny - 0.5)} {quad(cx + 9.0, ny + 12.0, cx + 18.0, ny - 0.5)} Z", fill=SH_INK, opacity=0.18, bone_id="torso"),
            Prim(d=eri_under, fill=ERI_LO, bone_id="torso"),
            Prim(d=eri_over, fill=ERI_HI, bone_id="torso"),
            Prim(d=ok_l, grad=lin_grad(cx - 11, ny, cx + 2, hem_y, IND_HI, IND_MID), bone_id="torso"),
            Prim(d=ok_r, grad=lin_grad(cx + 17, ny, cx + 27, hem_y, IND_MID, IND_LO), bone_id="torso"),
            Prim(d=cord_d, fill=VER_HI, bone_id="torso"),
            Prim(d=tassels, fill=VER_LO, bone_id="torso"),
            Prim(d=ellipse_d(cx + 11.0, hy + 2.4, 3.4, 2.6), fill=VER_HI, bone_id="torso"),
            *_sode_3q_near(s, ny, sy, sh),
        ])

    if ang == "prof":
        body_d = (
            f"{move(111.0, ny - 1.0)} {cubic(97.0, ny + 5.0, 93.0, wy, 91.0, hem_y - 2.0)} "
            f"{quad(128.0, hem_y + 7.5, 161.5, hem_y - 1.5)} "
            f"{cubic(165.0, hem_y - 20.0, 160.0, wy, 141.5, ny - 1.0)} Z"
        )
        waves, waves_in = _seigaiha_waves(93.5, 159.0, hem_y, 4)
        hy = ny + 44.0
        return SpeciesFit(paths=[
            Prim(d=body_d, grad=lin_grad(92, ny, 164, hem_y, IND_HI, IND_MID, IND_LO), bone_id="torso"),
            Prim(d=f"{move(111, ny - 1)} {quad(128, ny + 14, 142, ny - 1)} Z", fill=SH_INK, opacity=0.22, bone_id="torso"),
            Prim(d=waves, fill=GOLD, opacity=0.64, bone_id="torso"),
            Prim(d=waves_in, fill=IND_LO, opacity=0.90, bone_id="torso"),
            Prim(d=rounded_rect_d(140.5, ny + 1.0, 9.0, hem_y - ny - 1.0, 2.0), grad=lin_grad(140, ny, 150, hem_y, ERI_HI, ERI_LO), bone_id="torso"),
            Prim(d=rounded_rect_d(135.8, ny + 1.0, 5.6, hem_y - ny - 1.0, 1.8), fill=IND_DK, bone_id="torso"),
            Prim(d=rounded_rect_d(134.0, wy, 22.0, 8.0, 2.2), grad=lin_grad(134, wy, 156, wy + 8, GOLD, GOLD_LO), bone_id="torso"),
            Prim(d=rounded_rect_d(146.5, hy - 1.0, 7.5, 4.0, 1.6), fill=VER_HI, bone_id="torso"),
            Prim(d=ellipse_d(153.5, hy + 1.2, 3.0, 2.6), fill=VER_LO, bone_id="torso"),
            *_sode_prof_near(s, ny, sy),
        ])

    # BACK: authentic circular kamon crest centered on upper back + scalloped seigaiha wave border!
    body_d = (
        f"{move(cx - s.neck_hw - 4.0, ny - 2.0)} {line(cx - sh - 1.0, sy - 1.5)} "
        f"{line(cx - hh, hem_y - 2.0)} {quad(cx, hem_y + 5.5, cx + hh, hem_y - 2.0)} "
        f"{line(cx + sh + 1.0, sy - 1.5)} {line(cx + s.neck_hw + 4.0, ny - 2.0)} Z"
    )
    waves, waves_in = _seigaiha_waves(cx - hh + 4.0, cx + hh - 4.0, hem_y, 5)
    return SpeciesFit(paths=[
        Prim(d=body_d, grad=lin_grad(cx - hh, ny, cx + hh, hem_y, IND_HI, IND_MID, IND_LO), bone_id="torso"),
        *_sode_sym(s, "back", ny, sy, sh),
        Prim(d=f"{move(cx - s.neck_hw, ny)} {quad(cx, ny + 11, cx + s.neck_hw, ny)} Z", fill=SH_INK, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 1.2, ny + 4, 2.4, hem_y - ny - 14, 1.0), fill=IND_DK, opacity=0.32, bone_id="torso"),
        Prim(d=waves, fill=GOLD, opacity=0.64, bone_id="torso"),
        Prim(d=waves_in, fill=IND_LO, opacity=0.90, bone_id="torso"),
        Prim(d=ellipse_d(cx, ny + 26.0, 8.6, 8.6), fill=ERI_HI, opacity=0.88, bone_id="torso"),
        Prim(d=ellipse_d(cx, ny + 26.0, 5.4, 5.4), fill=IND_MID, bone_id="torso"),
        Prim(d=ellipse_d(cx, ny + 26.0, 2.6, 2.6), fill=GOLD, opacity=0.88, bone_id="torso"),
    ])
