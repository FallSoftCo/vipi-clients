"""Wave 3 (#15..#21) — Suburban & Cultural garments in v6.1 lineless editorial gouache."""

from __future__ import annotations

from ..geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d
from ..schema import CREAM_HI, PartDef, Prim, SpeciesFit, lin_grad, shift_hex
from ..species_registry import SpeciesSpec
from .helpers import ALL_SPECIES, V4_IDS, sleeve_pair, torso_body_d


def wrist_paws(s: SpeciesSpec) -> list[Prim]:
    """Cute species-colored paws peeking past cuffs when a v4 outfit_base covers arm_l/arm_r."""
    if s.species_id not in V4_IDS:
        return []
    cx, sy = 128.0, s.shoulder_y + 5.0
    out: list[Prim] = []
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        wx = cx + side * (s.shoulder_hw - 2.0) + side * 15.0
        wy = sy + 55.5
        out.append(Prim(d=ellipse_d(wx, wy, 8.8, 8.0), fill=shift_hex(s.eff_paw, -0.08) if side < 0 else s.eff_paw, bone_id=bid))
    return out


def fit_cozy_cardigan(s: SpeciesSpec) -> SpeciesFit:
    """#15 Cozy Cardigan — chunky oatmeal shawl-collar knit cardigan over ivory tee with tortoiseshell buttons."""
    cx, ny = 128.0, s.neck_y
    sh = s.shoulder_hw + 4.8
    wh = max(s.waist_hw, s.hip_hw - 3.0) + 4.2
    hh = s.hip_hw + (6.2 if s.species_id in V4_IDS else 4.8)
    hem_y = max(s.crotch_y + 10.0, 256.0)
    if s.species_id == "atlantic_puffin":
        hem_y = 268.0

    hi, mid, lo, dk = "#F3E8D6", "#DFCEB4", "#C2AD8E", "#9C866A"
    shawl_hi, shawl_lo = "#F7EFE1", "#C6AE8E"
    tee_hi, tee_lo = "#FFFBF4", "#EBE0CE"
    btn_dk, btn_hi = "#593B2C", "#B8845E"
    v_bot = ny + 44.0

    # Chunky folded shawl collar wrapping around the ivory V-neck tee
    shawl_l = f"{move(cx - s.neck_hw - 4.0, ny - 0.5)} {cubic(cx - s.neck_hw - 8.0, ny + 18.0, cx - 16.0, v_bot - 6.0, cx - 1.5, v_bot + 3.0)} {line(cx - 1.5, v_bot - 6.0)} {cubic(cx - 10.0, ny + 22.0, cx - 12.0, ny + 6.0, cx - 11.0, ny - 0.5)} Z"
    shawl_r = f"{move(cx + s.neck_hw + 4.0, ny - 0.5)} {cubic(cx + s.neck_hw + 8.0, ny + 18.0, cx + 16.0, v_bot - 6.0, cx + 1.5, v_bot + 3.0)} {line(cx + 1.5, v_bot - 6.0)} {cubic(cx + 10.0, ny + 22.0, cx + 12.0, ny + 6.0, cx + 11.0, ny - 0.5)} Z"
    wb_d = f"{move(cx - hh + 0.5, hem_y - 10.0)} {quad(cx, hem_y - 5.0, cx + hh - 0.5, hem_y - 10.0)} {line(cx + hh - 2.5, hem_y + 1.5)} {quad(cx, hem_y + 6.0, cx - hh + 2.5, hem_y + 1.5)} Z"
    wb_ribs = " ".join(ellipse_d(cx + hh * f, hem_y - 3.2 + 2.5 * (1.0 - f * f), 1.2, 3.8) for f in (-0.74, -0.50, -0.25, 0.25, 0.50, 0.74))
    py = max(v_bot + 6.0, s.waist_y + 4.0)
    pw = max(12.0, min(15.5, hh * 0.38))
    pox = max(10.5, hh * 0.31)
    b_ys = [v_bot + 6.5 + i * ((hem_y - v_bot - 22.0) / 2.0) for i in range(3)]
    return SpeciesFit(
        z_offset=4 if s.species_id in V4_IDS else None,
        paths=[
            *wrist_paws(s),
            *sleeve_pair(s, hi, mid, lo, dk, extra_w=3.0, length_ratio=0.79, cuff_h=6.8, cover_bird=False),
            Prim(d=torso_body_d(s, sh, wh, hh, hem_y, neck_pad=4.0), grad=lin_grad(cx - hh, ny, cx + hh, hem_y, hi, mid, lo), bone_id="torso"),
            Prim(d=f"{move(cx + hh * 0.42, s.shoulder_y + 14)} {cubic(cx + wh + 1, s.waist_y, cx + hh - 1, hem_y - 20, cx + hh - 1, hem_y - 6)} {quad(cx + hh * 0.60, hem_y + 2, cx + hh * 0.48, hem_y + 3)} {cubic(cx + hh * 0.60, hem_y - 20, cx + wh * 0.60, s.waist_y, cx + hh * 0.42, s.shoulder_y + 14)} Z", fill=dk, opacity=0.22, bone_id="torso"),
            # Ivory knit tee V-opening + chin shadow
            Prim(d=f"{move(cx - 12.5, ny - 0.5)} {line(cx + 12.5, ny - 0.5)} {quad(cx + 6.5, v_bot - 10.0, cx, v_bot)} {quad(cx - 6.5, v_bot - 10.0, cx - 12.5, ny - 0.5)} Z", grad=lin_grad(cx - 10, ny, cx + 10, v_bot, tee_hi, tee_lo), bone_id="torso"),
            Prim(d=f"{move(cx - 13.0, ny - 0.5)} {quad(cx, ny + 10.5, cx + 13.0, ny - 0.5)} Z", fill="#4A3230", opacity=0.14, bone_id="torso"),
            # Center placket overlap strip & edge shadow
            Prim(d=rounded_rect_d(cx - 4.8, v_bot - 2.0, 9.6, hem_y - v_bot + 5.0, 2.0), fill=shawl_lo, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 4.4, v_bot - 1.0, 1.6, hem_y - v_bot + 4.0, 0.8), fill=dk, opacity=0.40, bone_id="torso"),
            # Folded chunky shawl collar + cast shadow onto chest
            Prim(d=f"{move(cx - s.neck_hw - 5.0, ny + 2.0)} {cubic(cx - s.neck_hw - 8.5, ny + 20.0, cx - 16.0, v_bot - 3.0, cx, v_bot + 6.0)} {cubic(cx + 16.0, v_bot - 3.0, cx + s.neck_hw + 8.5, ny + 20.0, cx + s.neck_hw + 5.0, ny + 2.0)} Z", fill=dk, opacity=0.20, bone_id="torso"),
            Prim(d=shawl_l, grad=lin_grad(cx - 26, ny, cx - 1, v_bot, shawl_hi, shawl_lo), bone_id="torso"),
            Prim(d=shawl_r, grad=lin_grad(cx + 1, ny, cx + 26, v_bot, mid, shawl_lo), bone_id="torso"),
            # Ribbed knit waistband
            Prim(d=wb_d, grad=lin_grad(cx - hh, hem_y - 10, cx + hh, hem_y + 6, mid, lo), bone_id="torso"),
            Prim(d=wb_ribs, fill=dk, opacity=0.38, bone_id="torso"),
            # Knit ribbed patch pockets
            Prim(d=rounded_rect_d(cx - pox - pw, py + 1.8, pw, 16.5, 3.0), fill=dk, opacity=0.28, bone_id="torso"),
            Prim(d=rounded_rect_d(cx - pox - pw, py, pw, 16.0, 2.8), fill=lo, bone_id="torso"),
            Prim(d=rounded_rect_d(cx - pox - pw, py, pw, 4.2, 1.8), fill=shawl_hi, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + pox, py + 1.8, pw, 16.5, 3.0), fill=dk, opacity=0.28, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + pox, py, pw, 16.0, 2.8), fill=lo, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + pox, py, pw, 4.2, 1.8), fill=mid, bone_id="torso"),
            # Tortoiseshell cardigan buttons with amber glints
            Prim(d=" ".join(ellipse_d(cx, y, 3.1, 3.1) for y in b_ys), fill=btn_dk, bone_id="torso"),
            Prim(d=" ".join(ellipse_d(cx - 0.9, y - 0.9, 1.1, 1.0) for y in b_ys), fill=btn_hi, bone_id="torso"),
        ],
    )


def fit_quilted_vest(s: SpeciesSpec) -> SpeciesFit:
    """#16 Quilted Vest — terracotta diamond-quilted down gilet with stand collar & brass snaps (0 strokes!)."""
    cx, ny = 128.0, s.neck_y
    sh = s.shoulder_hw + 3.2
    wh = max(s.waist_hw, s.hip_hw - 3.0) + 4.5
    hh = s.hip_hw + (5.8 if s.species_id in V4_IDS else 4.2)
    hem_y = max(s.waist_y + 26.0, s.crotch_y + 4.0)
    if s.species_id == "atlantic_puffin":
        hem_y = s.crotch_y + 10.0

    hi, mid, lo, dk = "#E58E72", "#C96A4E", "#9C4934", "#702F20"
    fleece_hi, fleece_lo = "#FAF3E7", "#DFD1BC"
    snap_dk, snap_hi = "#5C3D18", "#F7D98D"

    # Symmetric 2-column diamond-quilted puff baffles flanking placket cleanly (0 strokes!)
    y0, y1 = ny + 22.0, hem_y - 16.0
    ox_c = max(12.5, min(17.5, wh * 0.48))
    baffles: list[str] = []
    baffle_hi: list[str] = []
    step_y = 17.5
    n_rows = min(4, max(2, int((y1 - y0) // step_y) + 1))
    for r in range(n_rows):
        cy_b = y0 + r * step_y + 2.0
        if cy_b > y1:
            break
        for ox in (-ox_c, ox_c):
            bx = cx + ox
            baffles.append(f"{move(bx, cy_b - 8.2)} {line(bx + 10.6, cy_b)} {line(bx, cy_b + 8.2)} {line(bx - 10.6, cy_b)} Z")
            baffle_hi.append(f"{move(bx, cy_b - 6.8)} {line(bx + 8.8, cy_b - 1.2)} {line(bx, cy_b + 4.4)} {line(bx - 8.8, cy_b - 1.2)} Z")

    col_d = f"{move(cx - s.neck_hw - 3.5, ny - 2.0)} {quad(cx, ny + 4.0, cx + s.neck_hw + 3.5, ny - 2.0)} {line(cx + s.neck_hw + 4.5, ny + 11.0)} {quad(cx, ny + 17.5, cx - s.neck_hw - 4.5, ny + 11.0)} Z"
    arm_l = f"{move(cx - sh + 1.5, s.shoulder_y - 1.0)} {cubic(cx - sh + 5.5, s.shoulder_y + 12.0, cx - sh + 5.5, s.shoulder_y + 26.0, cx - wh - 2.0, s.shoulder_y + 34.0)} {line(cx - wh + 1.0, s.shoulder_y + 36.0)} {cubic(cx - sh + 8.5, s.shoulder_y + 26.0, cx - sh + 8.5, s.shoulder_y + 12.0, cx - sh + 4.0, s.shoulder_y)} Z"
    arm_r = f"{move(cx + sh - 1.5, s.shoulder_y - 1.0)} {cubic(cx + sh - 5.5, s.shoulder_y + 12.0, cx + sh - 5.5, s.shoulder_y + 26.0, cx + wh + 2.0, s.shoulder_y + 34.0)} {line(cx + wh - 1.0, s.shoulder_y + 36.0)} {cubic(cx + sh - 8.5, s.shoulder_y + 26.0, cx + sh - 8.5, s.shoulder_y + 12.0, cx + sh - 4.0, s.shoulder_y)} Z"
    ys = [ny + 24.0 + i * ((hem_y - ny - 36.0) / 3.0) for i in range(4)]
    py = hem_y - 26.0
    px_o = max(11.0, wh * 0.42)
    return SpeciesFit(paths=[
        Prim(d=torso_body_d(s, sh, wh, hh, hem_y, neck_pad=3.5), grad=lin_grad(cx - hh, ny, cx + hh, hem_y, hi, mid, lo), bone_id="torso"),
        Prim(d=" ".join(baffles), fill=dk, opacity=0.30, bone_id="torso"),
        Prim(d=" ".join(baffle_hi), fill=hi, opacity=0.58, bone_id="torso"),
        Prim(d=f"{move(cx + hh * 0.42, s.shoulder_y + 14)} {cubic(cx + wh + 1, s.waist_y, cx + hh - 1, hem_y - 16, cx + hh - 1, hem_y - 5)} {quad(cx + hh * 0.60, hem_y + 3, cx + hh * 0.48, hem_y + 3)} {cubic(cx + hh * 0.60, hem_y - 16, cx + wh * 0.60, s.waist_y, cx + hh * 0.42, s.shoulder_y + 14)} Z", fill=dk, opacity=0.28, bone_id="torso"),
        Prim(d=arm_l, fill=dk, opacity=0.46, bone_id="torso"),
        Prim(d=arm_r, fill=dk, opacity=0.46, bone_id="torso"),
        Prim(d=col_d, grad=lin_grad(cx - s.neck_hw, ny - 2, cx + s.neck_hw, ny + 17, hi, lo), bone_id="torso"),
        Prim(d=f"{move(cx - s.neck_hw - 2.0, ny - 2.4)} {quad(cx, ny + 5.2, cx + s.neck_hw + 2.0, ny - 2.4)} {quad(cx, ny + 1.4, cx - s.neck_hw - 2.0, ny - 2.4)} Z", grad=lin_grad(cx - 14, ny - 2, cx + 14, ny + 5, fleece_hi, fleece_lo), bone_id="torso"),
        # Placket + brass snaps
        Prim(d=rounded_rect_d(cx - 4.6, ny + 12.0, 9.2, hem_y - ny - 6.0, 2.0), fill=mid, bone_id="torso"),
        Prim(d=rounded_rect_d(cx + 4.2, ny + 12.0, 1.8, hem_y - ny - 7.0, 0.9), fill=dk, opacity=0.45, bone_id="torso"),
        Prim(d=" ".join(ellipse_d(cx, y, 2.9, 2.9) for y in ys), fill=snap_dk, bone_id="torso"),
        Prim(d=" ".join(ellipse_d(cx - 0.8, y - 0.8, 1.1, 1.0) for y in ys), fill=snap_hi, bone_id="torso"),
        # Angled welt pockets
        Prim(d=f"{move(cx - px_o - 8.5, py)} {line(cx - px_o + 0.5, py + 12.5)} {line(cx - px_o - 2.6, py + 14.0)} {line(cx - px_o - 11.4, py + 1.5)} Z", fill=dk, opacity=0.78, bone_id="torso"),
        Prim(d=f"{move(cx + px_o + 8.5, py)} {line(cx + px_o - 0.5, py + 12.5)} {line(cx + px_o + 2.6, py + 14.0)} {line(cx + px_o + 11.4, py + 1.5)} Z", fill=dk, opacity=0.78, bone_id="torso"),
        # Bottom hem binding shadow
        Prim(d=f"{move(cx - hh + 2.0, hem_y - 2.0)} {quad(cx, hem_y + 3.5, cx + hh - 2.0, hem_y - 2.0)} {line(cx + hh - 3.0, hem_y + 3.5)} {quad(cx, hem_y + 7.5, cx - hh + 3.0, hem_y + 3.5)} Z", fill=dk, opacity=0.42, bone_id="torso"),
    ])


def build_wave3_cultural() -> list[PartDef]:
    specs = [
        ("cozy_cardigan", "Cozy Cardigan", "outfit_base", "torso", (128, 200), 50, "suburban", fit_cozy_cardigan),
        ("quilted_vest", "Quilted Vest", "outfit_outer", "torso", (128, 200), 54, "suburban", fit_quilted_vest),
    ]
    out: list[PartDef] = []
    for pid, name, slot, bone, anchor, bz, biome, fn in specs:
        fits = {s.species_id: fn(s) for s in ALL_SPECIES}
        out.append(PartDef(pid, name, slot, bone, anchor, fits["red_fox"].paths or [], base_z=bz, biome=biome, species_fits=fits))
    return out
