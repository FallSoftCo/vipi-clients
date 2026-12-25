"""Wave 4 (#22..#28) — Cultural headwear, eyewear & handheld props in v6.1 lineless editorial gouache."""

from __future__ import annotations

from ..geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d, tilted_ellipse_d
from ..schema import CREAM_HI, PartDef, Prim, SpeciesFit, lin_grad, shift_hex
from ..species_registry import SpeciesSpec
from .helpers import ALL_SPECIES, V4_IDS


def hand_anchor(s: SpeciesSpec) -> tuple[float, float]:
    """Right-hand/paw center coordinates matching both v3 articulated arms and v4 curved arms."""
    cx = 128.0
    if s.species_id in V4_IDS:
        return cx + (s.shoulder_hw - 2.0) + 15.0, s.shoulder_y + 60.0
    return cx + (s.shoulder_hw - 4.5) + s.arm_dx_end, s.shoulder_y + 4.0 + s.arm_len


def fit_dastar_turban(s: SpeciesSpec) -> SpeciesFit:
    """#22 Dastar Turban — royal-saffron Punjabi dastar with layered diagonal larh folds & cobalt fifty."""
    cx = 128.0
    is_frog = s.species_id == "tree_frog"
    tall_ears = s.ear_style in ("fox_tall", "cat_pointed", "rabbit_tall", "fennec_giant", "corgi_wide", "shiba_tri")
    hw = 22.0 if is_frog else s.head_rx_top * (0.94 if tall_ears else 1.04)
    base_y = s.head_top_y + (5.0 if is_frog else (19.0 if s.species_id == "barn_owl" else 22.0))
    crown_h = 28.0 if is_frog else 45.0
    top_y = base_y - crown_h

    hi, mid, lo, dk = "#F6C468", "#D98E32", "#A8601A", "#733D0E"
    fifty_col = "#2B4270"

    dome_d = (
        f"{move(cx - hw, base_y - 2.0)} "
        f"{cubic(cx - hw - 4.0, base_y - crown_h * 0.56, cx - hw * 0.56, top_y + 1.0, cx, top_y)} "
        f"{cubic(cx + hw * 0.56, top_y + 1.0, cx + hw + 4.0, base_y - crown_h * 0.56, cx + hw, base_y - 2.0)} "
        f"{line(cx, base_y - 12.0)} Z"
    )
    fifty_d = f"{move(cx - hw * 0.34, base_y - 2.5)} {line(cx, base_y - 16.0)} {line(cx + hw * 0.34, base_y - 2.5)} {quad(cx, base_y - 6.0, cx - hw * 0.34, base_y - 2.5)} Z"
    # Tucked tapered diagonal larh cloth folds staying strictly INSIDE dome_d (0 overhang!)
    larh_prims: list[Prim] = []
    for t, f_col, op in ((0.20, dk, 0.38), (0.42, lo, 0.48), (0.64, dk, 0.30)):
        y_side = base_y - crown_h * t
        y_top = base_y - crown_h * (t + 0.22)
        w_s = hw * (1.0 - t * 0.32) - 2.0
        l_d = f"{move(cx - w_s, y_side)} {quad(cx - w_s * 0.42, y_top - 4.0, cx + 1.0, y_top - 1.5)} {quad(cx - w_s * 0.40, y_top + 0.5, cx - w_s, y_side + 3.2)} Z"
        r_d = f"{move(cx + w_s, y_side + 2.0)} {quad(cx + w_s * 0.42, y_top - 2.0, cx - 1.0, y_top + 1.0)} {quad(cx + w_s * 0.40, y_top + 3.0, cx + w_s, y_side + 5.2)} Z"
        larh_prims.append(Prim(d=l_d, fill=f_col, opacity=op))
        larh_prims.append(Prim(d=r_d, fill=f_col, opacity=op + 0.08))
    hi_l = f"{move(cx - hw * 0.80, base_y - crown_h * 0.38)} {quad(cx - hw * 0.38, top_y + 12.0, cx - 3.0, top_y + 13.0)} {quad(cx - hw * 0.36, top_y + 15.8, cx - hw * 0.78, base_y - crown_h * 0.32)} Z"
    hi_top = f"{move(cx - hw * 0.50, top_y + 11.0)} {quad(cx - 5.0, top_y + 2.5, cx + hw * 0.22, top_y + 8.0)} {quad(cx - 5.0, top_y + 8.8, cx - hw * 0.50, top_y + 11.0)} Z"

    return SpeciesFit(
        z_offset=4,
        paths=[
            Prim(d=f"{move(cx - hw + 3.0, base_y + 3.5)} {quad(cx, base_y - 4.5, cx + hw - 3.0, base_y + 3.5)} {quad(cx, base_y + 1.5, cx - hw + 3.0, base_y + 3.5)} Z", fill="#2E1C28", opacity=0.20),
            Prim(d=fifty_d, fill=fifty_col),
            Prim(d=dome_d, grad=lin_grad(cx - hw, top_y, cx + hw, base_y, hi, mid, lo)),
            *larh_prims,
            Prim(d=hi_l, fill=CREAM_HI, opacity=0.24),
            Prim(d=hi_top, fill=CREAM_HI, opacity=0.26),
        ],
    )


def build_wave4_props() -> list[PartDef]:
    specs = [
        ("dastar_turban", "Dastar Turban", "headwear", "headwear", (128, 72), 150, "universal", fit_dastar_turban),
    ]
    out: list[PartDef] = []
    for pid, name, slot, bone, anchor, bz, biome, fn in specs:
        fits = {s.species_id: fn(s) for s in ALL_SPECIES}
        out.append(PartDef(pid, name, slot, bone, anchor, fits["red_fox"].paths or [], base_z=bz, biome=biome, species_fits=fits))
    return out
