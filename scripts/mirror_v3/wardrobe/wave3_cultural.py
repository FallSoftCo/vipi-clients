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


def fit_linen_tunic(s: SpeciesSpec) -> SpeciesFit:
    """#17 Linen Tunic — breezy slub-linen tunic with mandarin collar, wooden buttons & tie belt."""
    cx, ny = 128.0, s.neck_y
    sh = s.shoulder_hw + 4.4
    wh = max(s.waist_hw, s.hip_hw - 3.0) + 3.4
    hh = s.hip_hw + (6.8 if s.species_id in V4_IDS else 5.4)
    hem_y = max(s.crotch_y + 18.0, 266.0)
    if s.species_id == "octopus":
        hem_y = 258.0
    elif s.species_id == "atlantic_puffin":
        hem_y = 274.0

    hi, mid, lo, dk = "#FCF7EE", "#EDE1CC", "#D2C0A4", "#AD987A"
    belt_hi, belt_lo = "#C8B292", "#9A8364"
    wd_dk, wd_hi = "#6B4632", "#C99672"
    belt_y = max(s.waist_y - 2.0, ny + 44.0)

    # Relaxed linen sleeves + rolled cuff band
    col_d = f"{move(cx - s.neck_hw - 2.0, ny - 1.5)} {quad(cx, ny + 3.8, cx + s.neck_hw + 2.0, ny - 1.5)} {line(cx + s.neck_hw + 3.0, ny + 7.5)} {quad(cx, ny + 12.8, cx - s.neck_hw - 3.0, ny + 7.5)} Z"
    # Hanging tie belt tails + knot (off-center left for editorial flow!)
    kx = cx - 9.0
    tails_d = (
        f"{move(kx - 2.5, belt_y + 5.0)} {quad(kx - 8.5, belt_y + 19.0, kx - 5.5, belt_y + 28.0)} {line(kx - 0.8, belt_y + 26.8)} {quad(kx - 3.0, belt_y + 18.0, kx + 1.0, belt_y + 5.5)} Z "
        f"{move(kx + 1.0, belt_y + 5.0)} {quad(kx + 5.5, belt_y + 17.0, kx + 8.5, belt_y + 25.0)} {line(kx + 12.5, belt_y + 23.0)} {quad(kx + 9.0, belt_y + 15.0, kx + 4.0, belt_y + 5.0)} Z"
    )
    # Soft vertical linen drape folds below waist belt
    folds_d = (
        f"{move(cx - 16.0, belt_y + 7.0)} {line(cx - 21.0, hem_y + 2.0)} {line(cx - 15.5, hem_y + 3.0)} {line(cx - 12.0, belt_y + 7.0)} Z "
        f"{move(cx + 12.0, belt_y + 7.0)} {line(cx + 17.0, hem_y + 2.0)} {line(cx + 22.0, hem_y + 1.5)} {line(cx + 16.0, belt_y + 7.0)} Z"
    )
    b_ys = (ny + 16.0, ny + 25.5, ny + 35.0)
    return SpeciesFit(
        z_offset=4 if s.species_id in V4_IDS else None,
        paths=[
            *wrist_paws(s),
            *sleeve_pair(s, hi, mid, lo, dk, extra_w=3.0, length_ratio=0.77, cuff_h=6.4, cover_bird=False),
            Prim(d=torso_body_d(s, sh, wh, hh, hem_y, neck_pad=4.0), grad=lin_grad(cx - hh, ny, cx + hh, hem_y, hi, mid, lo), bone_id="torso"),
            Prim(d=f"{move(cx + hh * 0.44, s.shoulder_y + 14)} {cubic(cx + wh + 1, s.waist_y, cx + hh - 1, hem_y - 24, cx + hh - 1, hem_y - 5)} {quad(cx + hh * 0.60, hem_y + 3, cx + hh * 0.48, hem_y + 4)} {cubic(cx + hh * 0.60, hem_y - 24, cx + wh * 0.60, s.waist_y, cx + hh * 0.44, s.shoulder_y + 14)} Z", fill=dk, opacity=0.22, bone_id="torso"),
            Prim(d=folds_d, fill=dk, opacity=0.20, bone_id="torso"),
            # Subtle center hem split + slub weave flecks (0 strokes!)
            Prim(d=f"{move(cx - 2.0, hem_y + 5.5)} {line(cx, hem_y - 8.5)} {line(cx + 2.0, hem_y + 5.5)} Z", fill="#5E4A3E", opacity=0.35, bone_id="torso"),
            Prim(d=f"{rounded_rect_d(cx - 19.0, ny + 28.0, 11.0, 1.8, 0.9)} {rounded_rect_d(cx + 9.0, ny + 38.0, 10.0, 1.8, 0.9)} {rounded_rect_d(cx - 14.0, belt_y + 18.0, 12.0, 1.8, 0.9)}", fill=hi, opacity=0.58, bone_id="torso"),
            # Half-placket + walnut buttons
            Prim(d=rounded_rect_d(cx - 4.2, ny + 9.0, 8.4, 32.0, 2.0), fill=lo, opacity=0.65, bone_id="torso"),
            Prim(d=" ".join(ellipse_d(cx, y, 2.5, 2.5) for y in b_ys), fill=wd_dk, bone_id="torso"),
            Prim(d=" ".join(ellipse_d(cx - 0.7, y - 0.7, 0.9, 0.8) for y in b_ys), fill=wd_hi, bone_id="torso"),
            # Mandarin stand collar + chin shadow
            Prim(d=col_d, grad=lin_grad(cx - s.neck_hw, ny - 2, cx + s.neck_hw, ny + 12, "#F2E7D5", "#C4B193"), bone_id="torso"),
            Prim(d=f"{move(cx - s.neck_hw, ny - 1.4)} {quad(cx, ny + 4.8, cx + s.neck_hw, ny - 1.4)} Z", fill="#4A3230", opacity=0.14, bone_id="torso"),
            # Waist tie belt snugly cinched into tunic silhouette
            Prim(d=rounded_rect_d(cx - wh + 0.5, belt_y + 3.0, (wh - 0.5) * 2, 6.0, 2.6), fill=dk, opacity=0.28, bone_id="torso"),
            Prim(d=rounded_rect_d(cx - wh + 0.5, belt_y, (wh - 0.5) * 2, 7.2, 3.0), grad=lin_grad(cx - wh, belt_y, cx + wh, belt_y + 7, belt_hi, belt_lo), bone_id="torso"),
            Prim(d=tails_d, grad=lin_grad(kx - 8, belt_y + 5, kx + 12, belt_y + 28, belt_hi, belt_lo), bone_id="torso"),
            Prim(d=rounded_rect_d(kx - 4.5, belt_y - 0.8, 9.6, 8.8, 3.2), fill=belt_lo, bone_id="torso"),
        ],
    )


def fit_breton_tee(s: SpeciesSpec) -> SpeciesFit:
    """#18 Breton Striped Tee — classic French marinière with boat-neck trim & striped long sleeves."""
    cx, ny = 128.0, s.neck_y
    sh = s.shoulder_hw + 4.4
    wh = max(s.waist_hw, s.hip_hw - 3.0) + 3.8
    hh = s.hip_hw + (6.0 if s.species_id in V4_IDS else 4.5)
    hem_y = max(s.crotch_y + 6.0, 250.0)
    if s.species_id == "atlantic_puffin":
        hem_y = 264.0

    hi, mid, lo, dk = "#FCF7EE", "#EFE6D6", "#D4C7B5", "#B5A592"
    navy_hi, navy, navy_lo = "#485975", "#324159", "#212D40"

    # Curved Breton stripes wrapping smoothly across torso cylinder (clean ivory Saint James upper yoke!)
    y0, y1 = ny + 22.0, hem_y - 10.0
    step = (y1 - y0) / 4.0
    stripes: list[str] = []
    for i in range(5):
        sy = y0 + i * step
        frac = max(0.0, min(1.0, (sy - s.shoulder_y) / max(1.0, hem_y - s.shoulder_y)))
        hw_s = sh * (1.0 - frac) + hh * frac - 1.5
        if i == 0:
            hw_s = min(hw_s, sh - 2.0)
        stripes.append(f"{move(cx - hw_s, sy)} {quad(cx, sy + 2.8, cx + hw_s, sy)} {line(cx + hw_s + 0.5, sy + 5.6)} {quad(cx, sy + 8.4, cx - hw_s - 0.5, sy + 5.6)} Z")

    # Striped sleeve cuff accents matching v3/v4 sleeve geometry edge-to-edge
    sl_stripes: list[Prim] = []
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        if s.species_id in V4_IDS:
            sx = cx + side * (s.shoulder_hw - 2.0)
            sy0 = s.shoulder_y + 5.0
            for t in (0.34, 0.56, 0.78):
                mx = sx + side * (15.0 * t)
                my = sy0 + 50.0 * t
                sl_stripes.append(Prim(d=rounded_rect_d(mx - 9.4, my - 2.0, 18.8, 4.4, 1.8), fill=navy_lo if side < 0 else navy, bone_id=bid))
        elif not s.is_bird:
            sx = cx + side * (s.shoulder_hw - 4.5)
            sy0 = s.shoulder_y + 3.2
            ex = sx + side * (s.arm_dx_end * 0.79 + 0.5)
            ey = sy0 + s.arm_len * 0.79 + 0.5
            for t in (0.36, 0.62):
                mx = sx + (ex - sx) * t + side * s.arm_bend_x * 0.25
                my = sy0 + (ey - sy0) * t
                sl_stripes.append(Prim(d=rounded_rect_d(mx - 10.2, my - 2.0, 20.4, 4.2, 1.8), fill=navy_lo if side < 0 else navy, bone_id=bid))

    # Boat-neck wide curved navy trim band
    boat_d = f"{move(cx - s.neck_hw - 3.5, ny - 0.5)} {quad(cx, ny + 12.5, cx + s.neck_hw + 3.5, ny - 0.5)} {line(cx + s.neck_hw + 1.0, ny - 2.0)} {quad(cx, ny + 8.0, cx - s.neck_hw - 1.0, ny - 2.0)} Z"
    return SpeciesFit(
        z_offset=4 if s.species_id in V4_IDS else None,
        paths=[
            *wrist_paws(s),
            *sleeve_pair(s, hi, mid, lo, navy_lo, extra_w=2.8, length_ratio=0.79, cuff_h=6.0, cover_bird=False),
            *sl_stripes,
            Prim(d=torso_body_d(s, sh, wh, hh, hem_y, neck_pad=4.0), grad=lin_grad(cx - hh, ny, cx + hh, hem_y, hi, mid, lo), bone_id="torso"),
            Prim(d=" ".join(stripes), grad=lin_grad(cx - hh, y0, cx + hh, y1, navy_hi, navy, navy_lo), bone_id="torso"),
            Prim(d=f"{move(cx + hh * 0.44, s.shoulder_y + 14)} {cubic(cx + wh + 1, s.waist_y, cx + hh - 1, hem_y - 18, cx + hh - 1, hem_y - 5)} {quad(cx + hh * 0.60, hem_y + 3, cx + hh * 0.48, hem_y + 3)} {cubic(cx + hh * 0.60, hem_y - 18, cx + wh * 0.60, s.waist_y, cx + hh * 0.44, s.shoulder_y + 14)} Z", fill=navy_lo, opacity=0.22, bone_id="torso"),
            Prim(d=boat_d, fill=navy, bone_id="torso"),
            Prim(d=f"{move(cx - s.neck_hw, ny - 1.6)} {quad(cx, ny + 8.5, cx + s.neck_hw, ny - 1.6)} Z", fill="#3E2735", opacity=0.14, bone_id="torso"),
            # Tiny woven coastal terracotta hem tag
            Prim(d=rounded_rect_d(cx + hh * 0.45, hem_y - 3.5, 8.2, 4.4, 1.3), fill="#C9674E", bone_id="torso"),
            Prim(d=rounded_rect_d(cx + hh * 0.45 + 1.8, hem_y - 2.2, 4.6, 1.8, 0.8), fill=CREAM_HI, opacity=0.80, bone_id="torso"),
            Prim(d=f"{move(cx - hh + 2.0, hem_y - 2.5)} {quad(cx, hem_y + 3.0, cx + hh - 2.0, hem_y - 2.5)} {line(cx + hh - 3.0, hem_y + 3.0)} {quad(cx, hem_y + 6.8, cx - hh + 3.0, hem_y + 3.0)} Z", fill=dk, opacity=0.35, bone_id="torso"),
        ],
    )


def fit_kimono_haori(s: SpeciesSpec) -> SpeciesFit:
    """#19 Kimono Haori — aizome indigo silk-cotton haori with draped sode sleeves, eri edge & haori-himo."""
    cx, ny = 128.0, s.neck_y
    sh = s.shoulder_hw + 5.0
    hh = s.hip_hw + (7.8 if s.species_id in V4_IDS else 6.6)
    hem_y = max(s.crotch_y + 22.0, 270.0)
    if s.species_id == "octopus":
        hem_y = 260.0
    elif s.species_id == "atlantic_puffin":
        hem_y = 276.0

    hi, mid, lo, dk = "#52638A", "#374464", "#242D45", "#171E30"
    eri_hi, eri_lo = "#FBF5EA", "#E0D2BC"
    gold = "#E3B868"
    ver_hi, ver_lo = "#E06D52", "#AE442F"

    # Wide draped square Japanese sode kimono sleeves (covering v3 & v4 arms cleanly!)
    sode_prims: list[Prim] = []
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        sx = cx + side * (sh - 5.5)
        sy0 = s.shoulder_y + 1.0
        ox = sx + side * (22.0 if s.species_id in V4_IDS else min(24.0, s.arm_dx_end + 8.0))
        bot_y = sy0 + 54.0
        sode_d = (
            f"{move(sx, sy0)} {quad(ox - side * 2.0, sy0 + 2.0, ox, sy0 + 12.0)} "
            f"{line(ox - side * 1.5, bot_y - 6.0)} {quad(ox - side * 4.5, bot_y + 2.0, ox - side * 10.0, bot_y + 2.0)} "
            f"{line(sx - side * 2.0, bot_y - 4.0)} Z"
        )
        sode_prims.append(Prim(d=sode_d, grad=lin_grad(sx, sy0, ox, bot_y, shift_hex(hi, -0.05) if side < 0 else hi, mid, lo), bone_id=bid))
        sode_prims.append(Prim(d=rounded_rect_d(ox - side * 5.0 - 2.0, sy0 + 12.0, 4.0, bot_y - sy0 - 18.0, 1.5), fill=dk, opacity=0.45, bone_id=bid))

    # Straight boxy traditional haori body hanging cleanly past hips
    body_d = (
        f"{move(cx - s.neck_hw - 3.5, ny - 0.5)} {line(cx - sh, s.shoulder_y + 2.0)} "
        f"{line(cx - hh, hem_y - 2.0)} {quad(cx, hem_y + 4.0, cx + hh, hem_y - 2.0)} "
        f"{line(cx + sh, s.shoulder_y + 2.0)} {line(cx + s.neck_hw + 3.5, ny - 0.5)} Z"
    )
    # Authentic living left-over-right folded ivory collar (forms a `y`: wearer's LEFT = viewer's RIGHT on top!)
    inner_d = f"{move(cx - 12.0, ny - 0.5)} {line(cx + 12.0, ny - 0.5)} {line(cx + 11.5, hem_y + 1.0)} {line(cx - 11.5, hem_y + 1.0)} Z"
    eri_under = f"{move(cx - 13.0, ny - 0.5)} {line(cx - 7.5, ny - 0.5)} {line(cx + 1.5, ny + 22.0)} {line(cx - 2.5, ny + 25.0)} Z"
    eri_over = f"{move(cx + 13.0, ny - 0.5)} {line(cx + 7.5, ny - 0.5)} {line(cx - 5.5, ny + 34.0)} {line(cx - 0.5, ny + 36.0)} Z"
    ok_l = f"{move(cx - s.neck_hw - 3.0, ny - 0.5)} {line(cx - 11.5, ny - 0.5)} {line(cx - 10.0, hem_y + 2.5)} {line(cx - 18.5, hem_y + 2.0)} Z"
    ok_r = f"{move(cx + s.neck_hw + 3.0, ny - 0.5)} {line(cx + 11.5, ny - 0.5)} {line(cx + 10.0, hem_y + 2.5)} {line(cx + 18.5, hem_y + 2.0)} Z"
    # Golden-ochre scalloped seigaiha wave crest border along bottom hem (0 strokes!)
    n_w = 5
    ww = (hh * 2 - 8.0) / n_w
    waves = " ".join(
        f"{move(cx - hh + 4.0 + i * ww, hem_y - 1.0)} {quad(cx - hh + 4.0 + (i + 0.5) * ww, hem_y - 13.5, cx - hh + 4.0 + (i + 1.0) * ww, hem_y - 1.0)} Z"
        for i in range(n_w)
    )
    waves_in = " ".join(
        f"{move(cx - hh + 6.8 + i * ww, hem_y - 1.0)} {quad(cx - hh + 4.0 + (i + 0.5) * ww, hem_y - 8.6, cx - hh + 1.2 + (i + 1.0) * ww, hem_y - 1.0)} Z"
        for i in range(n_w)
    )
    hy = ny + 44.0
    cord_d = f"{move(cx - 11.0, hy - 1.8)} {quad(cx, hy + 2.0, cx + 11.0, hy - 1.8)} {line(cx + 11.0, hy + 1.6)} {quad(cx, hy + 5.2, cx - 11.0, hy + 1.6)} Z"
    kamon_d = (
        f"{move(cx - 22.0, ny + 25.0)} {line(cx - 18.5, ny + 28.5)} {line(cx - 22.0, ny + 32.0)} {line(cx - 25.5, ny + 28.5)} Z "
        f"{move(cx + 22.0, ny + 25.0)} {line(cx + 25.5, ny + 28.5)} {line(cx + 22.0, ny + 32.0)} {line(cx + 18.5, ny + 28.5)} Z"
    )
    return SpeciesFit(paths=[
        *sode_prims,
        Prim(d=body_d, grad=lin_grad(cx - hh, ny, cx + hh, hem_y, hi, mid, lo), bone_id="torso"),
        Prim(d=f"{move(cx + hh * 0.44, s.shoulder_y + 16)} {line(cx + hh - 1, hem_y - 2)} {line(cx + hh * 0.58, hem_y + 2)} {line(cx + hh * 0.44, s.shoulder_y + 16)} Z", fill=dk, opacity=0.34, bone_id="torso"),
        Prim(d=waves, fill=gold, opacity=0.62, bone_id="torso"),
        Prim(d=waves_in, fill=lo, opacity=0.88, bone_id="torso"),
        Prim(d=inner_d, grad=lin_grad(cx - 12, ny, cx + 12, hem_y, eri_hi, eri_lo), bone_id="torso"),
        Prim(d=f"{move(cx - 12.0, ny - 0.5)} {quad(cx, ny + 12.0, cx + 12.0, ny - 0.5)} Z", fill="#3E2735", opacity=0.16, bone_id="torso"),
        Prim(d=eri_under, fill=eri_lo, bone_id="torso"),
        Prim(d=eri_over, fill=eri_hi, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 11.0, ny + 14.0, 2.2, hem_y - ny - 14.0, 1.0), fill=dk, opacity=0.35, bone_id="torso"),
        Prim(d=rounded_rect_d(cx + 8.8, ny + 14.0, 2.2, hem_y - ny - 14.0, 1.0), fill=dk, opacity=0.35, bone_id="torso"),
        Prim(d=ok_l, grad=lin_grad(cx - 20, ny, cx - 10, hem_y, hi, mid), bone_id="torso"),
        Prim(d=ok_r, grad=lin_grad(cx + 10, ny, cx + 20, hem_y, mid, lo), bone_id="torso"),
        Prim(d=kamon_d, fill=gold, opacity=0.82, bone_id="torso"),
        Prim(d=cord_d, fill=ver_hi, bone_id="torso"),
        Prim(d=f"{ellipse_d(cx - 11.5, hy, 2.6, 2.6)} {ellipse_d(cx + 11.5, hy, 2.6, 2.6)}", fill=ver_lo, bone_id="torso"),
        Prim(d=f"{move(cx - 1.5, hy + 2.5)} {line(cx - 4.0, hy + 11.5)} {line(cx - 0.8, hy + 11.5)} {line(cx, hy + 3.5)} {line(cx + 0.8, hy + 11.5)} {line(cx + 4.0, hy + 11.5)} {line(cx + 1.5, hy + 2.5)} Z", fill=ver_lo, bone_id="torso"),
        Prim(d=ellipse_d(cx, hy + 2.4, 3.6, 2.8), fill=ver_hi, bone_id="torso"),
    ])


def fit_serape_poncho(s: SpeciesSpec) -> SpeciesFit:
    """#20 Serape Poncho — woven terracotta/teal/ochre poncho with chevron diamond frieze & cotton fringe."""
    cx, ny = 128.0, s.neck_y
    sh = s.shoulder_hw + 8.0
    hw = s.hip_hw + (16.5 if s.species_id in V4_IDS else 15.5)
    side_y = max(s.waist_y + 18.0, s.crotch_y - 2.0)
    tip_y = side_y + 24.0
    if s.species_id == "octopus":
        side_y, tip_y = 236.0, 258.0

    hi, mid, lo, dk = "#E0785A", "#BC5238", "#8B3522", "#562018"
    teal, gold, cream, burg = "#3D7D72", "#EDBA5C", "#FAF1E2", "#4E262A"

    def poncho_hw_at(y: float) -> float:
        t = max(0.0, min(1.0, (y - ny) / max(1.0, side_y - ny)))
        return (s.neck_hw + 4.0) * (1.0 - t) + hw * t

    def chev_band(y: float, h: float, dip: float = 12.0, inset: float = 1.5) -> str:
        w0 = poncho_hw_at(y) - inset
        w1 = poncho_hw_at(y + h) - inset
        return f"{move(cx - w0, y)} {line(cx, y + dip)} {line(cx + w0, y)} {line(cx + w1, y + h)} {line(cx, y + h + dip)} {line(cx - w1, y + h)} Z"

    # Sloping wool poncho body with V-pointed diamond hem
    body_d = (
        f"{move(cx - s.neck_hw - 3.5, ny - 0.5)} "
        f"{cubic(cx - sh - 3.0, s.shoulder_y + 4.0, cx - hw + 2.0, side_y - 24.0, cx - hw, side_y)} "
        f"{line(cx, tip_y)} {line(cx + hw, side_y)} "
        f"{cubic(cx + hw - 2.0, side_y - 24.0, cx + sh + 3.0, s.shoulder_y + 4.0, cx + s.neck_hw + 3.5, ny - 0.5)} "
        f"{quad(cx, ny + 8.5, cx - s.neck_hw - 3.5, ny - 0.5)} Z"
    )
    # Woven stepped diamond frieze across chest band
    fy = ny + 32.0
    f_dip = 9.0
    n_d = 5
    fw = (poncho_hw_at(fy + 8.0) - 6.0) * 2.0 / n_d
    d_out: list[str] = []
    d_in: list[str] = []
    for i in range(n_d):
        dx = cx - (fw * n_d * 0.5) + (i + 0.5) * fw
        dy = fy + 6.5 + (1.0 - abs(dx - cx) / max(1.0, fw * n_d * 0.5)) * f_dip
        d_out.append(f"{move(dx, dy - 6.0)} {line(dx + 5.6, dy)} {line(dx, dy + 6.0)} {line(dx - 5.6, dy)} Z")
        d_in.append(f"{move(dx, dy - 2.8)} {line(dx + 2.6, dy)} {line(dx, dy + 2.8)} {line(dx - 2.6, dy)} Z")

    # Hanging cream cotton fringe tassels hugging V-pointed hem (compact ellipses — 0 strokes!)
    n_fr = 13
    fringe: list[str] = []
    for i in range(n_fr):
        u = i / (n_fr - 1)
        px = cx - hw + 4.0 + u * (hw * 2 - 8.0)
        py = tip_y - abs(px - cx) / max(1.0, hw) * (tip_y - side_y)
        fringe.append(ellipse_d(px, py + 4.5, 1.8, 5.2))

    # Cozy folded cream/burgundy V-neck opening
    col_d = f"{move(cx - s.neck_hw - 4.0, ny - 0.5)} {quad(cx, ny + 18.0, cx + s.neck_hw + 4.0, ny - 0.5)} {line(cx + s.neck_hw + 1.0, ny - 1.5)} {quad(cx, ny + 12.0, cx - s.neck_hw - 1.0, ny - 1.5)} Z"
    return SpeciesFit(paths=[
        Prim(d=" ".join(fringe), fill=cream, bone_id="torso"),
        Prim(d=body_d, grad=lin_grad(cx - hw, ny, cx + hw, tip_y, hi, mid, lo), bone_id="torso"),
        # Woven multi-stripe chevron Saltillo bands tucked neatly inside woven selvedge border
        Prim(d=chev_band(ny + 18.0, 6.0, 7.0, 2.5), fill=burg, opacity=0.80, bone_id="torso"),
        Prim(d=chev_band(fy - 1.0, 14.5, f_dip, 2.8), fill=teal, opacity=0.92, bone_id="torso"),
        Prim(d=" ".join(d_out), fill=cream, bone_id="torso"),
        Prim(d=" ".join(d_in), fill=gold, bone_id="torso"),
        Prim(d=chev_band(side_y - 24.0, 7.0, 18.0, 3.2), fill=gold, bone_id="torso"),
        Prim(d=chev_band(side_y - 15.0, 6.5, 18.5, 3.6), fill=teal, bone_id="torso"),
        Prim(d=chev_band(side_y - 6.8, 4.5, 19.5, 4.2), fill=cream, bone_id="torso"),
        # Soft directional drape fold shadows & top-left sunlit sheen
        Prim(d=f"{move(cx + sh * 0.35, ny + 14.0)} {line(cx + hw - 2.0, side_y)} {line(cx + hw * 0.52, side_y + 11.0)} {line(cx + sh * 0.18, ny + 16.0)} Z", fill=dk, opacity=0.26, bone_id="torso"),
        Prim(d=f"{move(cx - sh + 2.0, s.shoulder_y + 12.0)} {quad(cx - sh * 0.42, s.shoulder_y + 2.0, cx - s.neck_hw - 1.0, ny + 4.0)} {quad(cx - sh * 0.48, s.shoulder_y + 14.0, cx - sh + 2.0, s.shoulder_y + 12.0)} Z", fill=CREAM_HI, opacity=0.14, bone_id="torso"),
        # Cozy neck opening collar & shadow
        Prim(d=col_d, grad=lin_grad(cx - s.neck_hw, ny, cx + s.neck_hw, ny + 18, gold, cream), bone_id="torso"),
        Prim(d=f"{move(cx - s.neck_hw, ny - 1.2)} {quad(cx, ny + 11.0, cx + s.neck_hw, ny - 1.2)} Z", fill="#3E2735", opacity=0.22, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 1.2, ny + 12.5, 2.4, 12.0, 1.0), fill=dk, opacity=0.55, bone_id="torso"),
    ])


def fit_hijab(s: SpeciesSpec) -> SpeciesFit:
    """#21 Hijab Wrap — gracefully pleated modal-silk hijab framing every face cleanly (EVENODD cutout!)."""
    cx = 128.0
    hi, mid, lo, dk = "#83A39E", "#557974", "#375450", "#223634"
    under_col = "#9AB7B2"

    # Generous tailored face-opening hole guaranteeing eyes, brows, cheeks, smiles & beaks shine clearly!
    f_top = min(s.brow_y - 10.0, s.eye_y - 20.0)
    f_bot = s.chin_y + 2.5
    f_cy = (f_top + f_bot) * 0.50
    f_hw = max(s.eye_dx + 17.5, s.head_rx_cheek * 0.84)
    if s.species_id == "atlantic_puffin":
        f_hw = max(f_hw, 37.5)
    o_top = min(s.head_top_y - 5.0, f_top - 12.0)
    o_hw = max(s.head_rx_cheek + 6.5, f_hw + 10.5)
    drape_y = s.shoulder_y + 20.0

    # Flowing lower chest veil & diagonal pleated shoulder drape (behind face ring)
    chest_d = (
        f"{move(cx - o_hw + 3.0, f_bot - 16.0)} "
        f"{cubic(cx - o_hw - 3.0, s.neck_y + 4.0, cx - s.shoulder_hw * 0.96, drape_y - 4.0, cx - s.shoulder_hw * 0.72, drape_y + 3.0)} "
        f"{quad(cx, drape_y + 13.0, cx + s.shoulder_hw * 0.82, drape_y + 4.0)} "
        f"{cubic(cx + s.shoulder_hw * 1.02, drape_y - 4.0, cx + o_hw + 3.0, s.neck_y + 4.0, cx + o_hw - 3.0, f_bot - 16.0)} Z"
    )
    tail_d = (
        f"{move(cx + s.shoulder_hw * 0.24, f_bot)} "
        f"{cubic(cx + s.shoulder_hw * 0.62, s.shoulder_y + 10.0, cx + s.shoulder_hw * 0.76, drape_y + 8.0, cx + s.shoulder_hw * 0.70, drape_y + 20.0)} "
        f"{quad(cx + s.shoulder_hw * 0.42, drape_y + 19.0, cx + s.shoulder_hw * 0.22, drape_y + 11.0)} "
        f"{cubic(cx + s.shoulder_hw * 0.16, s.shoulder_y + 10.0, cx + s.shoulder_hw * 0.08, f_bot + 5.0, cx + s.shoulder_hw * 0.24, f_bot)} Z"
    )
    # EVENODD main hood wrap hugging cranium & leaving clean open face frame!
    wrap_d = (
        f"{move(cx - o_hw, f_cy)} "
        f"{cubic(cx - o_hw, o_top + 4.0, cx - o_hw * 0.62, o_top, cx, o_top)} "
        f"{cubic(cx + o_hw * 0.62, o_top, cx + o_hw, o_top + 4.0, cx + o_hw, f_cy)} "
        f"{cubic(cx + o_hw, f_bot + 10.0, cx + f_hw + 6.0, f_bot + 18.0, cx, f_bot + 20.0)} "
        f"{cubic(cx - f_hw - 6.0, f_bot + 18.0, cx - o_hw, f_bot + 10.0, cx - o_hw, f_cy)} Z "
        f"{move(cx - f_hw, f_cy)} "
        f"{cubic(cx - f_hw, f_top + 2.0, cx - f_hw * 0.56, f_top, cx, f_top)} "
        f"{cubic(cx + f_hw * 0.56, f_top, cx + f_hw, f_top + 2.0, cx + f_hw, f_cy)} "
        f"{cubic(cx + f_hw, f_bot - 4.0, cx + f_hw * 0.54, f_bot, cx, f_bot)} "
        f"{cubic(cx - f_hw * 0.54, f_bot, cx - f_hw, f_bot - 4.0, cx - f_hw, f_cy)} Z"
    )
    # Soft upper silk under-cap crescent peeking gracefully at crown hairline
    undercap_d = (
        f"{move(cx - f_hw * 0.80, f_top + 4.0)} {quad(cx, f_top - 4.5, cx + f_hw * 0.80, f_top + 4.0)} "
        f"{quad(cx, f_top + 1.5, cx - f_hw * 0.80, f_top + 4.0)} Z"
    )
    # Draped neck pleat shadows + sunlit crown silk sheen
    pl1 = f"{move(cx - f_hw * 0.78, f_bot + 1.0)} {quad(cx, f_bot + 9.5, cx + f_hw * 0.82, f_bot - 2.0)} {line(cx + f_hw * 0.74, f_bot + 2.0)} {quad(cx, f_bot + 13.0, cx - f_hw * 0.72, f_bot + 5.0)} Z"
    pl2 = f"{move(cx - s.shoulder_hw * 0.55, s.neck_y + 10.0)} {quad(cx + 2.0, drape_y + 2.0, cx + s.shoulder_hw * 0.62, s.neck_y + 8.0)} {line(cx + s.shoulder_hw * 0.56, s.neck_y + 12.0)} {quad(cx + 2.0, drape_y + 6.0, cx - s.shoulder_hw * 0.48, s.neck_y + 14.0)} Z"
    cr_hi = f"{move(cx - o_hw * 0.66, f_cy - 18.0)} {cubic(cx - o_hw * 0.62, o_top + 6.0, cx - 10.0, o_top + 2.5, cx + 6.0, o_top + 5.5)} {cubic(cx - 10.0, o_top + 8.0, cx - o_hw * 0.42, o_top + 12.0, cx - o_hw * 0.66, f_cy - 18.0)} Z"

    return SpeciesFit(
        z_offset=0,
        paths=[
            Prim(d=chest_d, grad=lin_grad(cx - o_hw, f_bot - 8, cx + o_hw, drape_y + 12, mid, lo, dk), bone_id="head"),
            Prim(d=tail_d, grad=lin_grad(cx + 8, f_bot, cx + s.shoulder_hw, drape_y + 18, hi, mid, lo), bone_id="head"),
            Prim(d=pl2, fill=dk, opacity=0.34, bone_id="head"),
            Prim(d=wrap_d, fill_rule="evenodd", grad=lin_grad(cx - o_hw, o_top, cx + o_hw, f_bot + 20, hi, mid, lo), bone_id="head"),
            Prim(d=undercap_d, fill=under_col, opacity=0.82, bone_id="head"),
            Prim(d=cr_hi, fill=CREAM_HI, opacity=0.22, bone_id="head"),
            Prim(d=pl1, fill=dk, opacity=0.36, bone_id="head"),
            # Delicate gold-rimmed pearl chin pin
            Prim(d=ellipse_d(cx, f_bot + 4.8, 2.8, 2.8), fill="#E3B868", bone_id="head"),
            Prim(d=ellipse_d(cx - 0.3, f_bot + 4.5, 1.8, 1.8), fill="#FFFBF2", bone_id="head"),
        ],
    )


def build_wave3_cultural() -> list[PartDef]:
    specs = [
        ("cozy_cardigan", "Cozy Cardigan", "outfit_base", "torso", (128, 200), 50, "suburban", fit_cozy_cardigan),
        ("quilted_vest", "Quilted Vest", "outfit_outer", "torso", (128, 200), 54, "suburban", fit_quilted_vest),
        ("linen_tunic", "Linen Tunic", "outfit_base", "torso", (128, 205), 50, "suburban", fit_linen_tunic),
        ("breton_tee", "Breton Striped Tee", "outfit_base", "torso", (128, 200), 50, "suburban", fit_breton_tee),
        ("kimono_haori", "Kimono Haori", "outfit_outer", "torso", (128, 210), 54, "universal", fit_kimono_haori),
        ("serape_poncho", "Serape Poncho", "outfit_outer", "torso", (128, 208), 54, "universal", fit_serape_poncho),
        ("hijab", "Hijab Wrap", "headwear", "head", (128, 118), 148, "universal", fit_hijab),
    ]
    out: list[PartDef] = []
    for pid, name, slot, bone, anchor, bz, biome, fn in specs:
        fits = {s.species_id: fn(s) for s in ALL_SPECIES}
        out.append(PartDef(pid, name, slot, bone, anchor, fits["red_fox"].paths or [], base_z=bz, biome=biome, species_fits=fits))
    return out
