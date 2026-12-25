"""Wave 2 (#08..#14) — Rural garments, headwear & footwear in v6.1 lineless editorial gouache."""

from __future__ import annotations

from ..geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d, tilted_ellipse_d
from ..schema import CREAM_HI, PartDef, Prim, SpeciesFit, lin_grad, shift_hex
from ..species_registry import SpeciesSpec
from .helpers import ALL_SPECIES, V4_IDS, sleeve_pair, torso_body_d


def v4_wrist_paws(s: SpeciesSpec) -> list[Prim]:
    """Cute species-colored paws peeking past cuffs when a v4 outfit_base covers arm_l/arm_r."""
    if s.species_id not in V4_IDS:
        return []
    cx, sy = 128.0, s.shoulder_y + 5.0
    out: list[Prim] = []
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        wx = cx + side * (s.shoulder_hw - 2.0) + side * 15.0
        wy = sy + 55.5
        col = shift_hex(s.eff_paw, -0.08) if side < 0 else s.eff_paw
        out.append(Prim(d=ellipse_d(wx, wy, 8.8, 8.0), fill=col, bone_id=bid))
    return out


def fit_fisherman_cable_knit(s: SpeciesSpec) -> SpeciesFit:
    """#08 Fisherman Cable Knit — chunky undyed Aran wool sweater with braided & diamond relief ribs."""
    cx, ny = 128.0, s.neck_y
    sh = s.shoulder_hw + 4.8
    wh = max(s.waist_hw, s.hip_hw - 3.0) + 4.2
    hh = s.hip_hw + (6.0 if s.species_id in V4_IDS else 4.5)
    hem_y = max(s.crotch_y + 8.0, 254.0)
    if s.species_id == "atlantic_puffin":
        hem_y = 266.0

    hi, mid, lo = "#FCF6EC", "#EFE3CF", "#D6C4A8"
    sh_col, rib_dk = "#C4AE90", "#9C896C"

    # Build 3-column Aran relief cables as compact compound filled shapes (0 strokes!)
    y0, y1 = ny + 19.0, hem_y - 12.0
    step = 14.5
    n_rows = min(5, max(3, int((y1 - y0) // step)))
    braid_sh: list[str] = []
    braid_hi: list[str] = []
    diam_hi: list[str] = []
    diam_sh: list[str] = []

    for i in range(n_rows):
        ry = y0 + i * step + 4.5
        if ry > y1 - 2.0:
            break
        diam_sh.append(f"{move(cx, ry - 4.8)} {line(cx + 6.4, ry + 1.8)} {line(cx, ry + 8.4)} {line(cx - 6.4, ry + 1.8)} Z")
        diam_hi.append(f"{move(cx, ry - 6.0)} {line(cx + 5.2, ry + 0.6)} {line(cx, ry + 7.2)} {line(cx - 5.2, ry + 0.6)} Z")
        deg = 22.0 if i % 2 == 0 else -22.0
        for ox in (-17.5, 17.5):
            bx = cx + ox
            braid_sh.append(tilted_ellipse_d(bx + 0.4, ry + 1.1, 4.0, 5.4, deg))
            braid_hi.append(tilted_ellipse_d(bx - 0.5, ry - 0.1, 3.6, 4.9, deg))

    # Ribbed mock-neck collar + ribbed bottom hem
    collar_hw = s.neck_hw + 1.8
    collar_d = (
        f"{move(cx - collar_hw, ny - 2.0)} {quad(cx, ny + 4.5, cx + collar_hw, ny - 2.0)} "
        f"{line(cx + collar_hw + 1.4, ny + 10.5)} {quad(cx, ny + 17.5, cx - collar_hw - 1.4, ny + 10.5)} Z"
    )
    collar_ribs = " ".join(
        ellipse_d(cx + collar_hw * f, ny + 7.2 + 2.2 * (1.0 - f * f), 1.1, 4.2)
        for f in (-0.68, -0.40, -0.14, 0.14, 0.40, 0.68)
    )
    wb_d = (
        f"{move(cx - hh + 0.5, hem_y - 10.5)} {quad(cx, hem_y - 5.5, cx + hh - 0.5, hem_y - 10.5)} "
        f"{line(cx + hh - 2.5, hem_y + 1.5)} {quad(cx, hem_y + 6.5, cx - hh + 2.5, hem_y + 1.5)} Z"
    )
    wb_ribs = " ".join(
        ellipse_d(cx + hh * f, hem_y - 3.6 + 2.6 * (1.0 - f * f), 1.2, 4.0)
        for f in (-0.74, -0.50, -0.25, 0.0, 0.25, 0.50, 0.74)
    )
    return SpeciesFit(
        z_offset=4 if s.species_id in V4_IDS else None,
        paths=[
            *v4_wrist_paws(s),
            *sleeve_pair(s, hi, mid, lo, sh_col, extra_w=3.2, length_ratio=0.79, cuff_h=7.4, cover_bird=False),
            Prim(d=torso_body_d(s, sh, wh, hh, hem_y, neck_pad=4.0), grad=lin_grad(cx - hh, ny, cx + hh, hem_y, hi, mid, lo), bone_id="torso"),
            Prim(d=f"{move(cx + hh * 0.42, s.shoulder_y + 12)} {cubic(cx + wh + 1, s.waist_y, cx + hh - 1, hem_y - 22, cx + hh - 1, hem_y - 6)} {quad(cx + hh * 0.60, hem_y + 2, cx + hh * 0.48, hem_y + 3)} {cubic(cx + hh * 0.60, hem_y - 20, cx + wh * 0.60, s.waist_y, cx + hh * 0.42, s.shoulder_y + 12)} Z", fill=rib_dk, opacity=0.22, bone_id="torso"),
            # Vertical framing knit channels flanking cables
            Prim(d=f"{rounded_rect_d(cx - 10.5, y0, 2.2, y1 - y0, 1.0)} {rounded_rect_d(cx + 8.3, y0, 2.2, y1 - y0, 1.0)}", fill=sh_col, opacity=0.42, bone_id="torso"),
            Prim(d=" ".join(diam_sh), fill=sh_col, opacity=0.55, bone_id="torso"),
            Prim(d=" ".join(diam_hi), fill=hi, opacity=0.92, bone_id="torso"),
            Prim(d=" ".join(braid_sh), fill=sh_col, opacity=0.58, bone_id="torso"),
            Prim(d=" ".join(braid_hi), fill=hi, opacity=0.90, bone_id="torso"),
            # Hem shadow + ribbed waistband + collar
            Prim(d=f"{move(cx - hh + 2.0, hem_y - 12.2)} {quad(cx, hem_y - 6.8, cx + hh - 2.0, hem_y - 12.2)} {line(cx + hh - 1.0, hem_y - 9.5)} {quad(cx, hem_y - 4.6, cx - hh + 1.0, hem_y - 9.5)} Z", fill=rib_dk, opacity=0.28, bone_id="torso"),
            Prim(d=wb_d, grad=lin_grad(cx - hh, hem_y - 10, cx + hh, hem_y + 6, mid, sh_col), bone_id="torso"),
            Prim(d=wb_ribs, fill=rib_dk, opacity=0.38, bone_id="torso"),
            Prim(d=f"{move(cx - s.neck_hw - 3.5, ny + 10.5)} {quad(cx, ny + 19.5, cx + s.neck_hw + 3.5, ny + 10.5)} {line(cx + s.neck_hw + 1.0, ny + 14.5)} {quad(cx, ny + 22.0, cx - s.neck_hw - 1.0, ny + 14.5)} Z", fill=rib_dk, opacity=0.24, bone_id="torso"),
            Prim(d=collar_d, grad=lin_grad(cx - s.neck_hw, ny - 2, cx + s.neck_hw, ny + 17, hi, lo), bone_id="torso"),
            Prim(d=collar_ribs, fill=rib_dk, opacity=0.34, bone_id="torso"),
            Prim(d=f"{move(cx - s.neck_hw - 2.0, ny - 1.8)} {quad(cx, ny + 5.0, cx + s.neck_hw + 2.0, ny - 1.8)} Z", fill="#5E4638", opacity=0.14, bone_id="torso"),
        ],
    )


def build_wave2_rural() -> list[PartDef]:
    specs = [
        ("fisherman_cable_knit", "Fisherman Cable Knit", "outfit_base", "torso", (128, 200), 50, fit_fisherman_cable_knit),
    ]
    out: list[PartDef] = []
    for pid, name, slot, bone, anchor, bz, fn in specs:
        fits = {s.species_id: fn(s) for s in ALL_SPECIES}
        out.append(PartDef(pid, name, slot, bone, anchor, fits["red_fox"].paths or [], base_z=bz, biome="rural", species_fits=fits))
    return out
