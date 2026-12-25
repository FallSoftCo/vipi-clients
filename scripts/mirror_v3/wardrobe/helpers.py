"""Shared parametric species metrics, sleeves, and lineless gouache footwear helpers."""

from __future__ import annotations

from dataclasses import replace
import re

from ..geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d, tapered_limb_d
from ..schema import CREAM_HI, GradientSpec, PartDef, Prim, lin_grad, shift_hex
from ..species_registry import SPECIES_LIST, SpeciesSpec
from ..species_v4_extra import NEW_V4_SPECIES

_NUM_RE = re.compile(r"-?\d+(?:\.\d+)?")
_CMD_WS_RE = re.compile(r"\s*([MLQCZmlqcz])\s*")
_WS_RE = re.compile(r"\s+")


def _fmt_tenth(match: re.Match[str]) -> str:
    s = f"{float(match.group(0)):.1f}".rstrip("0").rstrip(".")
    return "0" if s in ("", "-0") else s


def compact_d(d: str) -> str:
    """Round SVG path coords to 0.1px (stripping .0 tails) and trim whitespace around command letters."""
    rounded = _NUM_RE.sub(_fmt_tenth, d)
    collapsed = _WS_RE.sub(" ", rounded).strip()
    return _CMD_WS_RE.sub(r"\1", collapsed)


def _round_tenth(v: float) -> float:
    r = round(v, 1)
    return 0.0 if r == 0.0 else r


def compact_prim(prim: Prim) -> Prim:
    """Compact path data and round gradient coordinates to 0.1px precision."""
    grad: GradientSpec | None = prim.grad
    if grad is not None:
        grad = replace(
            grad,
            x0=_round_tenth(grad.x0),
            y0=_round_tenth(grad.y0),
            x1=_round_tenth(grad.x1),
            y1=_round_tenth(grad.y1),
            radius=_round_tenth(grad.radius),
        )
    return replace(prim, d=compact_d(prim.d), grad=grad)


def compact_part(part: PartDef) -> PartDef:
    """Apply lossless 0.1px path/gradient compaction across a wardrobe PartDef and all species_fits."""
    fits = {
        sid: replace(fit, paths=[compact_prim(p) for p in fit.paths]) if fit.paths is not None else fit
        for sid, fit in part.species_fits.items()
    }
    return replace(part, paths=[compact_prim(p) for p in part.paths], species_fits=fits)

ALL_SPECIES: list[SpeciesSpec] = list(SPECIES_LIST) + list(NEW_V4_SPECIES)
V4_IDS: frozenset[str] = frozenset(s.species_id for s in NEW_V4_SPECIES)


def rect_garment(hi: str, mid: str, lo: str, hem_y: float = 248.0, hw: float = 35.0) -> list[Prim]:
    cx = 128.0
    return [
        Prim(
            d=f"{move(cx - 21, 156)} {cubic(cx - hw - 4, 170, cx - hw - 2, 214, cx - hw, hem_y)} {quad(cx, hem_y + 8, cx + hw, hem_y)} {cubic(cx + hw + 2, 214, cx + hw + 4, 170, cx + 21, 156)} Z",
            grad=lin_grad(cx - hw, 156, cx + hw, hem_y, hi, mid, lo),
        ),
        Prim(d=f"{move(cx - 18, 156)} {quad(cx, 170, cx + 18, 156)} Z", fill="#3E2735", opacity=0.20),
    ]


def sleeve_pair(
    s: SpeciesSpec,
    hi: str,
    mid: str,
    lo: str,
    cuff_col: str,
    *,
    extra_w: float = 2.4,
    length_ratio: float = 0.80,
    cuff_h: float = 6.2,
    cover_bird: bool = False,
) -> list[Prim]:
    """Fitted lineless gouache sleeves covering both v3 articulated arms and v4 curved arms."""
    cx = 128.0
    prims: list[Prim] = []
    if s.species_id in V4_IDS:
        sh = s.shoulder_hw
        sy = s.shoulder_y + 5.0
        for side, bid in ((-1, "arm_l"), (1, "arm_r")):
            sx = cx + side * (sh - 2.0)
            ex = sx + side * 12.0
            ey_a = sy + 26.0
            wx = sx + side * 15.0
            wy = sy + 50.0
            arm_d = (
                f"{move(sx - side * 7.5, sy - 4.0)} "
                f"{cubic(sx + side * (14.5 + extra_w * 0.6), sy + 0.0, ex + side * (14.5 + extra_w * 0.6), ey_a, wx + side * (10.5 + extra_w * 0.45), wy)} "
                f"{line(wx - side * (10.5 + extra_w * 0.45), wy)} "
                f"{cubic(ex - side * (8.5 + extra_w * 0.4), ey_a + 1.0, sx - side * 9.5, sy + 21.0, sx - side * 7.5, sy - 4.0)} Z"
            )
            sh_hi = shift_hex(hi, -0.06) if side < 0 else hi
            sh_lo = shift_hex(lo, -0.08) if side < 0 else lo
            prims.append(Prim(d=arm_d, grad=lin_grad(sx - 8, sy, wx + 8, wy, sh_hi, mid, sh_lo), bone_id=bid))
            prims.append(Prim(d=rounded_rect_d(wx - 11.2, wy - cuff_h + 1.4, 22.4, cuff_h, 2.8), fill=cuff_col, bone_id=bid))
        return prims

    if s.is_bird and not cover_bird:
        return prims
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        sx = cx + side * (s.shoulder_hw - 4.5)
        sy = s.shoulder_y + 3.2
        ex = sx + side * (s.arm_dx_end * length_ratio + 0.5)
        ey = sy + s.arm_len * length_ratio + 0.5
        sh_hi = shift_hex(hi, -0.06) if side < 0 else hi
        sh_lo = shift_hex(lo, -0.08) if side < 0 else lo
        prims.append(Prim(
            d=tapered_limb_d(sx, sy, ex, ey, s.arm_w_top + extra_w + 1.8, s.arm_w_end + extra_w * 0.90, bend_x=side * s.arm_bend_x * 0.82, bend_y=2.8, cap_end=False),
            grad=lin_grad(sx, sy, ex, ey, sh_hi, mid, sh_lo),
            bone_id=bid,
        ))
        prims.append(Prim(d=ellipse_d(ex, ey, s.arm_w_end + extra_w * 0.95, cuff_h * 0.56), fill=cuff_col, bone_id=bid))
    return prims


def v4_grounded_foot_prims(s: SpeciesSpec) -> list[Prim]:
    """Zero-stroke grounded feet/shoes under trousers for v4 species (since v4 `bottoms` owns feet!)."""
    cx = 128.0
    sid = s.species_id
    out: list[Prim] = []
    if sid == "octopus":
        for side in (-1, 1):
            lx = cx + side * 16.0
            bid = "leg_l" if side < 0 else "leg_r"
            out.append(Prim(d=f"{move(lx - 10, 292)} {cubic(lx - 12, 304, lx - 10, 314, lx, 317)} {cubic(lx + 10, 314, lx + 12, 304, lx + 10, 292)} Z", fill=s.fur_primary, bone_id=bid))
            out.append(Prim(d=ellipse_d(lx, 314, 12.2, 5.2), fill="#E8B8AC", bone_id=bid))
        return out
    if sid in ("atlantic_puffin", "flamingo", "kingfisher"):
        pcol = s.paw_color or "#D97E44"
        for side in (-1, 1):
            lx = cx + side * s.leg_dx
            bid = "leg_l" if side < 0 else "leg_r"
            out.append(Prim(d=rounded_rect_d(lx - 4.5, 302, 9.0, 11.5, 3.5), fill=shift_hex(pcol, -0.10), bone_id=bid))
            out.append(Prim(d=ellipse_d(lx, 314.0, 13.5, 5.8), fill=pcol, bone_id=bid))
        return out
    sc = s.accent_primary
    for side in (-1, 1):
        lx = cx + side * (s.leg_dx + 0.8)
        bid = "leg_l" if side < 0 else "leg_r"
        rx, h = 13.8, 12.6
        out.append(Prim(d=f"{move(lx - rx, 314)} {cubic(lx - rx - 0.5, 318 - h * 0.72, lx - rx * 0.65, 318 - h, lx, 318 - h)} {cubic(lx + rx * 0.65, 318 - h, lx + rx + 0.5, 318 - h * 0.72, lx + rx, 314)} Z", grad=lin_grad(lx - rx, 318 - h, lx + rx, 314, shift_hex(sc, 0.20), sc, shift_hex(sc, -0.20)), bone_id=bid))
        out.append(Prim(d=f"{move(lx - rx * 0.78, 313.8)} {cubic(lx - rx * 0.65, 309.0, lx + rx * 0.65, 309.0, lx + rx * 0.78, 313.8)} Z", fill=CREAM_HI, bone_id=bid))
        out.append(Prim(d=rounded_rect_d(lx - rx - 0.6, 313.6, (rx + 0.6) * 2, 4.8, 2.2), fill=CREAM_HI, bone_id=bid))
        out.append(Prim(d=rounded_rect_d(lx - rx + 1.0, 315.4, (rx - 1.0) * 2, 1.3, 0.6), fill="#8C4A58", opacity=0.72, bone_id=bid))
    return out


def torso_body_d(s: SpeciesSpec, sh: float, wh: float, hh: float, hem_y: float, neck_pad: float = 4.0) -> str:
    """Clean tailored S-curve torso shell shared across sweaters, coats, flannels, and jackets."""
    cx, ny = 128.0, s.neck_y
    return (
        f"{move(cx - s.neck_hw - neck_pad, ny - 0.5)} "
        f"{cubic(cx - sh - 2.0, s.shoulder_y - 1.5, cx - wh - 3.0, s.waist_y - 4.0, cx - hh, hem_y - 5.0)} "
        f"{quad(cx - hh + 0.5, hem_y + 3.0, cx - hh + 7.5, hem_y + 3.5)} "
        f"{quad(cx, hem_y + 7.0, cx + hh - 7.5, hem_y + 3.5)} "
        f"{quad(cx + hh - 0.5, hem_y + 3.0, cx + hh, hem_y - 5.0)} "
        f"{cubic(cx + wh + 3.0, s.waist_y - 4.0, cx + sh + 2.0, s.shoulder_y - 1.5, cx + s.neck_hw + neck_pad, ny - 0.5)} "
        f"{quad(cx, ny + 8.5, cx - s.neck_hw - neck_pad, ny - 0.5)} Z"
    )
