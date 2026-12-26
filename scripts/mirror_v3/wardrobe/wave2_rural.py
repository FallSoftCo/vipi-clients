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


def fit_waxed_rain_slicker(s: SpeciesSpec) -> SpeciesFit:
    """#09 Waxed Rain Slicker — maritime ochre oilskin coat with corduroy collar, storm yoke & brass snaps."""
    cx, ny = 128.0, s.neck_y
    sh = s.shoulder_hw + 5.2
    wh = max(s.waist_hw, s.hip_hw - 3.0) + 4.2
    hh = s.hip_hw + (7.2 if s.species_id in V4_IDS else 5.8)
    hem_y = max(s.crotch_y + 18.0, 266.0)
    if s.species_id == "octopus":
        hem_y = 260.0
    elif s.species_id == "atlantic_puffin":
        hem_y = 276.0

    hi, mid, lo, dk = "#ECC362", "#D59D36", "#A7721E", "#754C10"
    cord_hi, cord_lo = "#64583C", "#423925"
    snap_dk, snap_hi = "#5D421C", "#F6D98E"

    placket_d = rounded_rect_d(cx - 5.5, ny + 12.0, 11.0, hem_y - ny - 7.0, 2.2)
    placket_sh = rounded_rect_d(cx + 5.2, ny + 12.0, 2.0, hem_y - ny - 8.0, 0.9)
    # Corduroy turned-down collar wings (soft rounded maritime points)
    col_l = f"{move(cx - s.neck_hw - 3.0, ny + 0.5)} {quad(cx - 21.5, ny + 12.0, cx - 18.5, ny + 18.0)} {quad(cx - 8.5, ny + 17.0, cx - 1.5, ny + 9.5)} {line(cx - 8.5, ny - 0.5)} Z"
    col_r = f"{move(cx + s.neck_hw + 3.0, ny + 0.5)} {quad(cx + 21.5, ny + 12.0, cx + 18.5, ny + 18.0)} {quad(cx + 8.5, ny + 17.0, cx + 1.5, ny + 9.5)} {line(cx + 8.5, ny - 0.5)} Z"
    # Upper rain-yoke shoulder cape shadow arc
    yoke_sh = f"{move(cx - sh + 2.0, s.shoulder_y + 17.0)} {quad(cx, s.shoulder_y + 23.0, cx + sh - 2.0, s.shoulder_y + 17.0)} {line(cx + sh - 1.0, s.shoulder_y + 19.8)} {quad(cx, s.shoulder_y + 25.8, cx - sh + 1.0, s.shoulder_y + 19.8)} Z"
    # Glossy waxed-cotton sheen band on left side
    sheen_d = f"{move(cx - sh + 5.0, s.shoulder_y + 10.0)} {cubic(cx - wh - 1.0, s.waist_y, cx - hh + 4.0, hem_y - 30.0, cx - hh + 6.0, hem_y - 10.0)} {line(cx - hh + 12.0, hem_y - 10.0)} {cubic(cx - hh + 10.0, hem_y - 32.0, cx - wh + 6.0, s.waist_y, cx - sh + 12.0, s.shoulder_y + 10.0)} Z"
    # Brass storm snaps down placket (4 snaps, compound paths)
    ys = [ny + 26.0 + i * ((hem_y - ny - 44.0) / 3.0) for i in range(4)]
    snaps_d = " ".join(ellipse_d(cx, sy, 3.0, 3.0) for sy in ys)
    snaps_hi = " ".join(ellipse_d(cx - 0.9, sy - 0.9, 1.1, 1.0) for sy in ys)
    # Bellows rain pockets with storm flaps
    py = max(s.waist_y + 4.0, ny + 56.0)
    pw = max(13.5, min(18.5, hh * 0.43))
    pox = max(9.5, hh * 0.31)
    return SpeciesFit(paths=[
        *sleeve_pair(s, hi, mid, lo, dk, extra_w=3.2, length_ratio=0.80, cuff_h=6.8, cover_bird=False),
        Prim(d=torso_body_d(s, sh, wh, hh, hem_y, neck_pad=4.0), grad=lin_grad(cx - hh, ny, cx + hh, hem_y, hi, mid, lo), bone_id="torso"),
        Prim(d=f"{move(cx + hh * 0.44, s.shoulder_y + 16)} {cubic(cx + wh + 1, s.waist_y, cx + hh - 1, hem_y - 24, cx + hh - 1, hem_y - 5)} {quad(cx + hh * 0.62, hem_y + 4, cx + hh * 0.50, hem_y + 5)} {cubic(cx + hh * 0.62, hem_y - 24, cx + wh * 0.60, s.waist_y, cx + hh * 0.44, s.shoulder_y + 16)} Z", fill=dk, opacity=0.30, bone_id="torso"),
        Prim(d=sheen_d, fill=CREAM_HI, opacity=0.18, bone_id="torso"),
        Prim(d=yoke_sh, fill=dk, opacity=0.22, bone_id="torso"),
        Prim(d=f"{move(cx - hh + 2.0, hem_y - 3.0)} {quad(cx, hem_y + 3.0, cx + hh - 2.0, hem_y - 3.0)} {line(cx + hh - 3.5, hem_y + 4.0)} {quad(cx, hem_y + 8.0, cx - hh + 3.5, hem_y + 4.0)} Z", fill=dk, opacity=0.34, bone_id="torso"),
        Prim(d=placket_sh, fill=dk, opacity=0.40, bone_id="torso"),
        Prim(d=placket_d, grad=lin_grad(cx - 5, ny, cx + 5, hem_y, hi, lo), bone_id="torso"),
        # Under-collar shadows + corduroy turned-down collar
        Prim(d=f"{move(cx - s.neck_hw - 3.0, ny + 3.0)} {line(cx - 20.5, ny + 21.5)} {line(cx - 2.0, ny + 14.0)} {line(cx + 20.5, ny + 21.5)} {line(cx + s.neck_hw + 3.0, ny + 3.0)} Z", fill=dk, opacity=0.28, bone_id="torso"),
        Prim(d=col_l, grad=lin_grad(cx - 22, ny, cx - 2, ny + 18, cord_hi, cord_lo), bone_id="torso"),
        Prim(d=col_r, grad=lin_grad(cx + 2, ny, cx + 22, ny + 18, cord_hi, cord_lo), bone_id="torso"),
        Prim(d=f"{move(cx - 10.0, ny - 1.0)} {quad(cx, ny + 8.0, cx + 10.0, ny - 1.0)} Z", fill="#3E2735", opacity=0.22, bone_id="torso"),
        # Deep bellows pockets + flaps + pocket snaps
        Prim(d=rounded_rect_d(cx - pox - pw, py + 3.0, pw, 16.0, 3.2), fill=lo, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - pox - pw - 0.5, py + 1.8, pw + 1.0, 6.2, 2.2), fill=dk, opacity=0.45, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - pox - pw - 0.5, py, pw + 1.0, 6.0, 2.2), fill=hi, bone_id="torso"),
        Prim(d=rounded_rect_d(cx + pox, py + 3.0, pw, 16.0, 3.2), fill=lo, bone_id="torso"),
        Prim(d=rounded_rect_d(cx + pox - 0.5, py + 1.8, pw + 1.0, 6.2, 2.2), fill=dk, opacity=0.45, bone_id="torso"),
        Prim(d=rounded_rect_d(cx + pox - 0.5, py, pw + 1.0, 6.0, 2.2), fill=mid, bone_id="torso"),
        Prim(d=f"{ellipse_d(cx - pox - pw * 0.5, py + 3.2, 1.8, 1.8)} {ellipse_d(cx + pox + pw * 0.5, py + 3.2, 1.8, 1.8)}", fill=snap_dk, bone_id="torso"),
        Prim(d=snaps_d, fill=snap_dk, bone_id="torso"),
        Prim(d=snaps_hi, fill=snap_hi, bone_id="torso"),
    ])


def fit_denim_overalls(s: SpeciesSpec) -> SpeciesFit:
    """#10 Denim Overalls — indigo workwear bib overalls over cream henley with copper clasps & rivets."""
    cx, ny = 128.0, s.neck_y
    sh = s.shoulder_hw + 4.4
    wh = max(s.waist_hw, s.hip_hw - 3.0) + 3.8
    hh = s.hip_hw + (6.0 if s.species_id in V4_IDS else 4.5)
    hem_y = max(s.crotch_y + 8.0, 254.0)
    if s.species_id == "atlantic_puffin":
        hem_y = 266.0

    tee_hi, tee_mid, tee_lo = "#F9F3E8", "#EDE2CE", "#D1C2AA"
    den_hi, den_mid, den_lo, den_dk = "#6585A9", "#486382", "#31455D", "#223144"
    stitch = "#DFAE62"
    br_dk, br_hi = "#784C1C", "#F6D488"

    bib_y = ny + 18.0
    bib_hw = max(16.0, min(22.0, sh * 0.56))
    wb_y = max(s.waist_y - 1.0, bib_y + 34.0)
    # Curved lower denim overall skirt/hips merging neatly over jeans/trousers
    hip_d = (
        f"{move(cx - wh - 1.0, wb_y)} {line(cx + wh + 1.0, wb_y)} "
        f"{cubic(cx + wh + 3.0, (wb_y + hem_y) * 0.55, cx + hh + 0.5, hem_y - 8.0, cx + hh, hem_y)} "
        f"{quad(cx, hem_y + 6.0, cx - hh, hem_y)} "
        f"{cubic(cx - hh - 0.5, hem_y - 8.0, cx - wh - 3.0, (wb_y + hem_y) * 0.55, cx - wh - 1.0, wb_y)} Z"
    )
    # Shoulder suspender straps wrapping smoothly from collar seam to bib corners (zero shoulder poke!)
    st_top_o = min(bib_hw + 1.0, s.neck_hw + 2.5)
    st_l = f"{move(cx - st_top_o, ny + 1.0)} {line(cx - st_top_o + 7.2, ny + 0.8)} {line(cx - bib_hw + 6.4, bib_y + 4.5)} {line(cx - bib_hw - 1.2, bib_y + 4.5)} Z"
    st_r = f"{move(cx + st_top_o, ny + 1.0)} {line(cx + st_top_o - 7.2, ny + 0.8)} {line(cx + bib_hw - 6.4, bib_y + 4.5)} {line(cx + bib_hw + 1.2, bib_y + 4.5)} Z"
    # Front bib chest panel + cast shadow onto cream tee
    bib_d = rounded_rect_d(cx - bib_hw, bib_y, bib_hw * 2, wb_y - bib_y + 6.0, 5.5)
    # Bib patch pocket with pen slot + ochre stitch lip
    px, py, pw, ph = cx - 10.5, bib_y + 11.0, 21.0, 17.5
    # Copper/brass clasps (bib corners) & rivets (pocket corners & hip corners)
    clasp_d = f"{ellipse_d(cx - bib_hw + 3.2, bib_y + 4.2, 3.3, 3.3)} {ellipse_d(cx + bib_hw - 3.2, bib_y + 4.2, 3.3, 3.3)}"
    clasp_hi = f"{ellipse_d(cx - bib_hw + 2.2, bib_y + 3.2, 1.2, 1.1)} {ellipse_d(cx + bib_hw - 4.2, bib_y + 3.2, 1.2, 1.1)}"
    rivet_d = (
        f"{ellipse_d(cx - wh + 3.5, wb_y + 5.5, 2.0, 2.0)} {ellipse_d(cx + wh - 3.5, wb_y + 5.5, 2.0, 2.0)} "
        f"{ellipse_d(px + 2.2, py + 2.2, 1.4, 1.4)} {ellipse_d(px + pw - 2.2, py + 2.2, 1.4, 1.4)}"
    )
    # Curved ochre scoop pocket seam hints on lower hips
    pk_l = f"{move(cx - wh + 1.5, wb_y + 12.0)} {quad(cx - wh + 12.0, wb_y + 14.0, cx - wh + 15.0, wb_y + 3.5)} {line(cx - wh + 13.0, wb_y + 3.5)} {quad(cx - wh + 10.5, wb_y + 12.0, cx - wh + 1.5, wb_y + 10.2)} Z"
    pk_r = f"{move(cx + wh - 1.5, wb_y + 12.0)} {quad(cx + wh - 12.0, wb_y + 14.0, cx + wh - 15.0, wb_y + 3.5)} {line(cx + wh - 13.0, wb_y + 3.5)} {quad(cx + wh - 10.5, wb_y + 12.0, cx + wh - 1.5, wb_y + 10.2)} Z"

    return SpeciesFit(
        z_offset=4 if s.species_id in V4_IDS else None,
        paths=[
            *v4_wrist_paws(s),
            *sleeve_pair(s, tee_hi, tee_mid, tee_lo, "#C5B49A", extra_w=2.8, length_ratio=0.79, cuff_h=6.0, cover_bird=False),
            Prim(d=torso_body_d(s, sh, wh, hh, hem_y, neck_pad=4.0), grad=lin_grad(cx - hh, ny, cx + hh, hem_y, tee_hi, tee_mid, tee_lo), bone_id="torso"),
            # Cream henley collar rim + neck cast shadow
            Prim(d=f"{move(cx - 14.0, ny - 0.5)} {quad(cx, ny + 11.0, cx + 14.0, ny - 0.5)} Z", fill="#5E4638", opacity=0.16, bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 1.8, ny + 6.0, 3.6, 13.0, 1.5), fill=tee_lo, bone_id="torso"),
            # Denim straps + soft shadow under straps
            Prim(d=st_l, fill=den_mid, bone_id="torso"),
            Prim(d=st_r, fill=den_lo, bone_id="torso"),
            # Denim bib + side shadow + lower overall hips
            Prim(d=rounded_rect_d(cx - bib_hw - 1.0, bib_y + 2.0, bib_hw * 2 + 2.0, wb_y - bib_y + 5.0, 5.5), fill=den_dk, opacity=0.22, bone_id="torso"),
            Prim(d=bib_d, grad=lin_grad(cx - bib_hw, bib_y, cx + bib_hw, wb_y + 4, den_hi, den_mid, den_lo), bone_id="torso"),
            Prim(d=hip_d, grad=lin_grad(cx - hh, wb_y, cx + hh, hem_y, den_hi, den_mid, den_lo), bone_id="torso"),
            Prim(d=f"{move(cx + hh * 0.44, wb_y + 4.0)} {cubic(cx + wh + 2, wb_y + 12, cx + hh, hem_y - 12, cx + hh, hem_y)} {quad(cx + hh * 0.58, hem_y + 4, cx + hh * 0.48, hem_y + 4)} {cubic(cx + hh * 0.56, hem_y - 12, cx + wh * 0.56, wb_y + 12, cx + hh * 0.44, wb_y + 4.0)} Z", fill=den_dk, opacity=0.28, bone_id="torso"),
            # Waistband seam + ochre stitch lines
            Prim(d=rounded_rect_d(cx - wh - 0.5, wb_y, (wh + 0.5) * 2, 6.2, 2.2), fill=den_lo, bone_id="torso"),
            Prim(d=rounded_rect_d(cx - wh + 1.0, wb_y + 4.8, (wh - 1.0) * 2, 1.4, 0.7), fill=stitch, opacity=0.72, bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 1.1, wb_y + 7.5, 2.2, max(10.0, hem_y - wb_y - 6.0), 1.0), fill=den_dk, opacity=0.55, bone_id="torso"),
            Prim(d=pk_l, fill=stitch, opacity=0.75, bone_id="torso"),
            Prim(d=pk_r, fill=stitch, opacity=0.75, bone_id="torso"),
            # Bib patch pocket + pen divider + ochre top edge
            Prim(d=rounded_rect_d(px, py + 1.5, pw, ph, 3.0), fill=den_dk, opacity=0.35, bone_id="torso"),
            Prim(d=rounded_rect_d(px, py, pw, ph - 1.2, 2.8), fill=den_mid, bone_id="torso"),
            Prim(d=rounded_rect_d(px + 1.5, py + 1.4, pw - 3.0, 1.4, 0.7), fill=stitch, opacity=0.78, bone_id="torso"),
            Prim(d=rounded_rect_d(px + 6.5, py + 2.6, 1.4, ph - 5.2, 0.7), fill=den_dk, opacity=0.52, bone_id="torso"),
            # Hammered brass/copper hardware clasps & rivets
            Prim(d=clasp_d, fill=br_dk, bone_id="torso"),
            Prim(d=clasp_hi, fill=br_hi, bone_id="torso"),
            Prim(d=rivet_d, fill=stitch, bone_id="torso"),
        ],
    )


def fit_plaid_flannel(s: SpeciesSpec) -> SpeciesFit:
    """#11 Plaid Flannel — woven cranberry tartan shirt with collar, placket, cuffs & chest pockets."""
    cx, ny = 128.0, s.neck_y
    sh = s.shoulder_hw + 4.4
    wh = max(s.waist_hw, s.hip_hw - 3.0) + 3.8
    hh = s.hip_hw + (6.0 if s.species_id in V4_IDS else 4.5)
    hem_y = max(s.crotch_y + 8.0, 254.0)
    if s.species_id == "atlantic_puffin":
        hem_y = 266.0

    hi, mid, lo, dk = "#D66C5A", "#9E443D", "#722C2A", "#4A1B1C"
    tartan = "#2B222A"
    gold = "#E8B962"
    btn_dk, btn_hi = "#4A2A24", "#F5E7D2"

    # Symmetric interior tartan bands hugging torso silhouette cleanly (0 overhang!)
    bw = min(wh, hh) - 1.5
    h_rows = [y for y in (ny + 26.0, ny + 50.0, ny + 74.0) if y < hem_y - 12.0]
    t_h = " ".join(rounded_rect_d(cx - bw, y, bw * 2, 7.2, 1.8) for y in h_rows)
    t_v = " ".join(rounded_rect_d(cx + ox - 3.6, ny + 8.0, 7.2, hem_y - ny - 10.0, 1.8) for ox in (-19.0, 19.0) if abs(ox) < bw - 4.0)
    g_h = " ".join(rounded_rect_d(cx - bw + 1.0, y + 11.5, (bw - 1.0) * 2, 2.2, 0.9) for y in h_rows if y + 14.0 < hem_y - 4.0)
    g_v = " ".join(rounded_rect_d(cx + ox - 1.0, ny + 10.0, 2.0, hem_y - ny - 12.0, 0.8) for ox in (-10.5, 10.5) if abs(ox) < bw - 3.0)

    col_l = f"{move(cx - s.neck_hw - 2.0, ny + 0.5)} {quad(cx - 20.0, ny + 11.0, cx - 16.5, ny + 17.5)} {quad(cx - 7.5, ny + 16.0, cx - 1.0, ny + 8.5)} {line(cx - 8.0, ny - 0.5)} Z"
    col_r = f"{move(cx + s.neck_hw + 2.0, ny + 0.5)} {quad(cx + 20.0, ny + 11.0, cx + 16.5, ny + 17.5)} {quad(cx + 7.5, ny + 16.0, cx + 1.0, ny + 8.5)} {line(cx + 8.0, ny - 0.5)} Z"
    py = ny + 26.0
    px_o, pw = max(9.0, hh * 0.25), max(11.5, min(14.5, hh * 0.36))
    ys = [ny + 22.0 + i * ((hem_y - ny - 36.0) / 3.0) for i in range(4)]

    return SpeciesFit(
        z_offset=4 if s.species_id in V4_IDS else None,
        paths=[
            *v4_wrist_paws(s),
            *sleeve_pair(s, hi, mid, lo, dk, extra_w=2.8, length_ratio=0.79, cuff_h=6.2, cover_bird=False),
            Prim(d=torso_body_d(s, sh, wh, hh, hem_y, neck_pad=4.0), grad=lin_grad(cx - hh, ny, cx + hh, hem_y, hi, mid, lo), bone_id="torso"),
            # Multi-layer woven tartan cross-bands (intersecting fills darken organically!)
            Prim(d=t_h, fill=tartan, opacity=0.34, bone_id="torso"),
            Prim(d=t_v, fill=tartan, opacity=0.32, bone_id="torso"),
            Prim(d=g_h, fill=gold, opacity=0.52, bone_id="torso"),
            Prim(d=g_v, fill=gold, opacity=0.46, bone_id="torso"),
            # Right drape shadow & left sunlit sheen
            Prim(d=f"{move(cx + hh * 0.44, s.shoulder_y + 14)} {cubic(cx + wh + 1, s.waist_y, cx + hh - 1, hem_y - 20, cx + hh - 1, hem_y - 5)} {quad(cx + hh * 0.60, hem_y + 3, cx + hh * 0.48, hem_y + 3)} {cubic(cx + hh * 0.60, hem_y - 20, cx + wh * 0.60, s.waist_y, cx + hh * 0.44, s.shoulder_y + 14)} Z", fill=dk, opacity=0.28, bone_id="torso"),
            Prim(d=f"{move(cx - sh + 5.0, s.shoulder_y + 8)} {quad(cx - sh * 0.42, s.shoulder_y + 1.0, cx - 10.0, ny + 8.0)} {quad(cx - sh * 0.50, s.shoulder_y + 10.0, cx - sh + 5.0, s.shoulder_y + 8)} Z", fill=CREAM_HI, opacity=0.14, bone_id="torso"),
            # Center button placket + edge shadow
            Prim(d=rounded_rect_d(cx - 4.0, ny + 8.0, 8.0, hem_y - ny - 3.0, 1.8), fill=mid, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 3.6, ny + 8.0, 1.6, hem_y - ny - 4.0, 0.8), fill=dk, opacity=0.42, bone_id="torso"),
            # Under-collar shadows + pointed flannel shirt collar
            Prim(d=f"{move(cx - s.neck_hw - 1.5, ny + 3.0)} {line(cx - 17.5, ny + 20.0)} {line(cx, ny + 12.0)} {line(cx + 17.5, ny + 20.0)} {line(cx + s.neck_hw + 1.5, ny + 3.0)} Z", fill=dk, opacity=0.26, bone_id="torso"),
            Prim(d=col_l, grad=lin_grad(cx - 20, ny, cx - 1, ny + 17, hi, lo), bone_id="torso"),
            Prim(d=col_r, grad=lin_grad(cx + 1, ny, cx + 20, ny + 17, mid, lo), bone_id="torso"),
            Prim(d=f"{move(cx - 9.0, ny - 1.0)} {quad(cx, ny + 7.5, cx + 9.0, ny - 1.0)} Z", fill="#3E2735", opacity=0.20, bone_id="torso"),
            # Twin buttoned chest patch pockets
            Prim(d=rounded_rect_d(cx - px_o - pw, py + 1.5, pw, 13.5, 2.2), fill=dk, opacity=0.32, bone_id="torso"),
            Prim(d=rounded_rect_d(cx - px_o - pw, py, pw, 13.0, 2.2), fill=lo, bone_id="torso"),
            Prim(d=rounded_rect_d(cx - px_o - pw, py, pw, 4.8, 1.8), fill=hi, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + px_o, py + 1.5, pw, 13.5, 2.2), fill=dk, opacity=0.32, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + px_o, py, pw, 13.0, 2.2), fill=lo, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + px_o, py, pw, 4.8, 1.8), fill=mid, bone_id="torso"),
            # Horn buttons on placket & pockets
            Prim(d=" ".join(ellipse_d(cx, y, 2.4, 2.4) for y in ys), fill=btn_dk, bone_id="torso"),
            Prim(d=" ".join(ellipse_d(cx - 0.7, y - 0.7, 0.9, 0.8) for y in ys), fill=btn_hi, bone_id="torso"),
            Prim(d=f"{ellipse_d(cx - px_o - pw * 0.5, py + 2.6, 1.5, 1.5)} {ellipse_d(cx + px_o + pw * 0.5, py + 2.6, 1.5, 1.5)}", fill=btn_hi, bone_id="torso"),
        ],
    )


def fit_straw_sunhat(s: SpeciesSpec) -> SpeciesFit:
    """#12 Straw Sunhat — braided raffia sunhat with concentric weave bands & tied sage linen ribbon."""
    cx = 128.0
    is_frog = s.species_id == "tree_frog"
    tall_ears = s.ear_style in ("fox_tall", "cat_pointed", "rabbit_tall", "fennec_giant", "corgi_wide", "shiba_tri")
    cw = 20.0 if is_frog else s.head_rx_top * (0.86 if tall_ears else 0.94)
    brim_w = cw + (14.0 if is_frog else 26.0)
    brim_y = s.head_top_y + (3.5 if is_frog else (19.0 if s.species_id == "barn_owl" else 22.0))
    crown_h = 20.0 if is_frog else 27.5
    top_y = brim_y - crown_h

    hi, mid, lo, dk = "#FAF0C6", "#E5C67B", "#C29B4E", "#8F6B2E"
    weave = "#D1AF60"
    rib_hi, rib_mid, rib_dk = "#6C988A", "#4D7A6C", "#315449"

    cast_d = f"{move(cx - brim_w + 10.0, brim_y + 4.5)} {quad(cx, brim_y - 2.0, cx + brim_w - 10.0, brim_y + 4.5)} {quad(cx, brim_y + 4.5, cx - brim_w + 10.0, brim_y + 4.5)} Z"
    under_d = f"{move(cx - brim_w, brim_y + 1.5)} {quad(cx, brim_y - 8.0, cx + brim_w, brim_y + 1.5)} {quad(cx, brim_y + 8.5, cx - brim_w, brim_y + 1.5)} Z"
    # Gently waving floppy straw brim
    brim_d = (
        f"{move(cx - brim_w, brim_y + 1.5)} "
        f"{cubic(cx - brim_w * 0.60, brim_y - 10.0, cx + brim_w * 0.60, brim_y - 10.0, cx + brim_w, brim_y + 1.5)} "
        f"{cubic(cx + brim_w * 0.58, brim_y + 6.5, cx - brim_w * 0.58, brim_y + 6.5, cx - brim_w, brim_y + 1.5)} Z"
    )
    br_ring1 = (
        f"{move(cx - brim_w + 5.5, brim_y + 1.2)} {quad(cx, brim_y - 6.8, cx + brim_w - 5.5, brim_y + 1.2)} "
        f"{line(cx + brim_w - 5.0, brim_y + 2.4)} {quad(cx, brim_y - 5.2, cx - brim_w + 5.0, brim_y + 2.4)} Z"
    )
    br_ring2 = (
        f"{move(cx - brim_w + 11.5, brim_y + 0.8)} {quad(cx, brim_y - 5.8, cx + brim_w - 11.5, brim_y + 0.8)} "
        f"{line(cx + brim_w - 11.0, brim_y + 1.9)} {quad(cx, brim_y - 4.4, cx - brim_w + 11.0, brim_y + 1.9)} Z"
    )
    # Rounded woven straw crown
    crown_d = (
        f"{move(cx - cw, brim_y - 2.0)} "
        f"{cubic(cx - cw + 1.0, top_y + 2.0, cx - cw * 0.58, top_y - 2.0, cx, top_y - 2.0)} "
        f"{cubic(cx + cw * 0.58, top_y - 2.0, cx + cw - 1.0, top_y + 2.0, cx + cw, brim_y - 2.0)} "
        f"{quad(cx, brim_y - 8.0, cx - cw, brim_y - 2.0)} Z"
    )
    cw_rings = " ".join(
        f"{move(cx - cw * f, y)} {quad(cx, y - 4.6, cx + cw * f, y)} {line(cx + cw * f, y + 1.5)} {quad(cx, y - 3.0, cx - cw * f, y + 1.5)} Z"
        for f, y in ((0.94, brim_y - 12.5), (0.82, brim_y - 19.5))
    )
    # Sage linen ribbon hatband + side bow knot & tails
    band_d = (
        f"{move(cx - cw - 0.5, brim_y - 9.0)} {quad(cx, brim_y - 14.2, cx + cw + 0.5, brim_y - 9.0)} "
        f"{line(cx + cw + 1.0, brim_y - 1.5)} {quad(cx, brim_y - 7.0, cx - cw - 1.0, brim_y - 1.5)} Z"
    )
    bx, by = cx + cw * 0.72, brim_y - 8.2
    bow_l = f"{move(bx, by)} {cubic(bx - 8.0, by - 7.5, bx - 11.2, by + 2.8, bx, by + 2.2)} Z"
    bow_r = f"{move(bx, by)} {cubic(bx + 8.0, by - 7.0, bx + 11.5, by + 2.8, bx, by + 2.2)} Z"
    tail_d = (
        f"{move(bx - 1.0, by + 1.8)} {line(bx - 5.5, by + 13.0)} {line(bx - 1.5, by + 11.8)} {line(bx + 0.8, by + 2.5)} Z "
        f"{move(bx + 1.2, by + 1.8)} {line(bx + 8.5, by + 11.5)} {line(bx + 4.5, by + 12.5)} {line(bx - 0.2, by + 2.8)} Z"
    )
    return SpeciesFit(
        z_offset=3,
        paths=[
            Prim(d=cast_d, fill="#3E2735", opacity=0.18),
            Prim(d=under_d, fill=dk, opacity=0.82),
            Prim(d=brim_d, grad=lin_grad(cx - brim_w, brim_y - 9, cx + brim_w, brim_y + 6, hi, mid, lo)),
            Prim(d=br_ring1, fill=weave, opacity=0.52),
            Prim(d=br_ring2, fill=lo, opacity=0.35),
            Prim(d=crown_d, grad=lin_grad(cx - cw, top_y, cx + cw, brim_y, hi, mid, lo)),
            Prim(d=ellipse_d(cx - cw * 0.24, top_y + 6.5, cw * 0.42, 4.2), fill=CREAM_HI, opacity=0.22),
            Prim(d=cw_rings, fill=lo, opacity=0.36),
            Prim(d=band_d, grad=lin_grad(cx - cw, brim_y - 12, cx + cw, brim_y - 1, rib_hi, rib_mid, rib_dk)),
            Prim(d=tail_d, fill=rib_dk),
            Prim(d=bow_l, fill=rib_hi),
            Prim(d=bow_r, fill=rib_mid),
            Prim(d=rounded_rect_d(bx - 2.6, by - 2.4, 5.2, 5.0, 2.0), fill=rib_dk),
        ],
    )


def wellie_boot_front(cx: float, sole_y: float, rx: float, bone_id: str, dim: bool = False) -> list[Prim]:
    """Lineless v6.1 glossy molded rubber Wellington rain boot (0 strokes!)."""
    hi, mid, lo, dk = ("#538576", "#376256", "#23433A", "#1A322B") if dim else ("#649A8A", "#427365", "#2B5146", "#1D3830")
    sole_hi, sole_lo = ("#C99A44", "#8A621E") if dim else ("#EAC06A", "#B8842E")
    lug_col = "#362518" if dim else "#483222"
    sw = rx * 0.84
    top_y, y_mid, y_out = sole_y - 35.0, sole_y - 7.5, sole_y - 3.6
    # Tapered molded shaft + glossy outer sheen + dark rim collar
    shaft_d = (
        f"{move(cx - sw - 0.5, top_y)} {quad(cx, top_y + 2.2, cx + sw + 0.5, top_y)} "
        f"{cubic(cx + sw + 0.2, top_y + 12.0, cx + sw - 0.6, y_mid - 4.0, cx + rx, y_mid)} "
        f"{line(cx - rx, y_mid)} "
        f"{cubic(cx - sw + 0.6, y_mid - 4.0, cx - sw - 0.2, top_y + 12.0, cx - sw - 0.5, top_y)} Z"
    )
    toe_d = f"{move(cx - rx - 0.4, y_mid + 0.6)} {cubic(cx - rx - 0.6, y_mid - 9.0, cx + rx + 0.6, y_mid - 9.0, cx + rx + 0.4, y_mid + 0.6)} Z"
    gloss_d = (
        f"{move(cx - sw * 0.56, top_y + 5.0)} {cubic(cx - sw * 0.52, top_y + 14.0, cx - rx * 0.56, y_mid - 6.0, cx - rx * 0.62, y_mid - 2.0)} "
        f"{line(cx - rx * 0.28, y_mid - 2.0)} {cubic(cx - rx * 0.24, y_mid - 6.0, cx - sw * 0.22, top_y + 14.0, cx - sw * 0.24, top_y + 5.0)} Z"
    )
    toe_hi = ellipse_d(cx - rx * 0.28, y_mid - 4.2, rx * 0.30, 1.9)
    out_d = f"{move(cx - rx - 1.0, y_out)} {line(cx + rx + 1.0, y_out)} {cubic(cx + rx + 1.2, sole_y - 0.4, cx + rx - 1.0, sole_y + 0.6, cx + rx - 3.0, sole_y + 0.6)} {line(cx - rx + 3.0, sole_y + 0.6)} {cubic(cx - rx + 1.0, sole_y + 0.6, cx - rx - 1.2, sole_y - 0.4, cx - rx - 1.0, y_out)} Z"
    return [
        Prim(d=out_d, fill=lug_col, bone_id=bone_id),
        Prim(d=rounded_rect_d(cx - rx - 0.8, y_mid - 1.2, (rx + 0.8) * 2, 5.2, 2.2), grad=lin_grad(cx - rx, y_mid, cx + rx, sole_y, sole_hi, sole_lo), bone_id=bone_id),
        Prim(d=rounded_rect_d(cx - sw - 1.2, top_y - 2.4, 3.8, 5.0, 1.6), fill=dk, bone_id=bone_id),
        Prim(d=rounded_rect_d(cx + sw - 2.6, top_y - 2.4, 3.8, 5.0, 1.6), fill=dk, bone_id=bone_id),
        Prim(d=shaft_d, grad=lin_grad(cx - sw, top_y, cx + sw, y_mid, hi, mid, lo), bone_id=bone_id),
        Prim(d=toe_d, grad=lin_grad(cx - rx, y_mid - 8, cx + rx, y_mid, hi, mid, lo), bone_id=bone_id),
        Prim(d=gloss_d, fill=CREAM_HI, opacity=0.28, bone_id=bone_id),
        Prim(d=toe_hi, fill=CREAM_HI, opacity=0.32, bone_id=bone_id),
        Prim(d=rounded_rect_d(cx - sw - 1.2, top_y - 0.8, (sw + 1.2) * 2, 4.4, 2.2), fill=dk, bone_id=bone_id),
        Prim(d=rounded_rect_d(cx - 4.2, top_y + 6.4, 8.4, 4.4, 1.3), fill=CREAM_HI, opacity=0.82, bone_id=bone_id),
        Prim(d=rounded_rect_d(cx - 2.8, top_y + 7.5, 5.6, 2.2, 0.7), fill="#C9674E", bone_id=bone_id),
    ]


def fit_rubber_wellies(s: SpeciesSpec) -> SpeciesFit:
    """#13 Rubber Wellies — glossy molded hunter-green rain boots with ochre lugged soles (0 strokes!)."""
    if s.species_id in ("emperor_penguin", "tree_frog"):
        return SpeciesFit(hidden=True)
    cx = 128.0
    dx = s.leg_dx + (0.5 if s.species_id in V4_IDS else 1.5)
    rx = max(13.8, min(16.6, s.foot_rx * 0.94))
    if s.species_id in ("atlantic_puffin", "flamingo", "kingfisher", "octopus"):
        rx = max(14.8, rx)
    b_l = "leg_l" if s.species_id in V4_IDS else "foot_l"
    b_r = "leg_r" if s.species_id in V4_IDS else "foot_r"
    return SpeciesFit(paths=[*wellie_boot_front(cx - dx, 318.0, rx, b_l, dim=True), *wellie_boot_front(cx + dx, 318.0, rx, b_r, dim=False)])


def hiking_boot_front(cx: float, sole_y: float, rx: float, bone_id: str, dim: bool = False) -> list[Prim]:
    """Lineless v6.1 oiled-leather alpine hiking boot with Vibram lugs & brass speed-hooks (0 strokes!)."""
    hi, mid, lo, dk = ("#8E5A3E", "#6E412D", "#4A2A1E", "#331C16") if dim else ("#A66948", "#7E4A32", "#553021", "#3B2018")
    welt_hi, welt_lo = ("#C99A44", "#8A621E") if dim else ("#EBC26E", "#B58430")
    lug_col = "#241920" if dim else "#33232C"
    lace_col = "#E8D5B8" if dim else "#F9EFE0"
    hook_col = "#C99A44" if dim else "#F2C974"

    sw = rx * 0.86
    top_y, y_mid, y_out = sole_y - 24.5, sole_y - 7.5, sole_y - 4.0
    # Lugged Vibram-style outsole with 4 carved tread teeth
    out_d = (
        f"{move(cx - rx - 1.0, y_out)} {line(cx + rx + 1.0, y_out)} "
        f"{line(cx + rx + 1.2, sole_y + 0.5)} {line(cx + rx * 0.55, sole_y + 0.5)} {line(cx + rx * 0.45, sole_y - 0.8)} "
        f"{line(cx + rx * 0.12, sole_y - 0.8)} {line(cx + rx * 0.04, sole_y + 0.5)} {line(cx - rx * 0.04, sole_y + 0.5)} "
        f"{line(cx - rx * 0.12, sole_y - 0.8)} {line(cx - rx * 0.45, sole_y - 0.8)} {line(cx - rx * 0.55, sole_y + 0.5)} "
        f"{line(cx - rx - 1.2, sole_y + 0.5)} Z"
    )
    # Mid-cut leather boot shaft & toe
    up_d = (
        f"{move(cx - sw, top_y)} {line(cx + sw, top_y)} "
        f"{cubic(cx + sw + 0.4, top_y + 9.0, cx + rx + 0.8, y_mid - 5.0, cx + rx + 0.3, y_mid)} "
        f"{line(cx - rx - 0.3, y_mid)} "
        f"{cubic(cx - rx - 0.8, y_mid - 5.0, cx - sw - 0.4, top_y + 9.0, cx - sw, top_y)} Z"
    )
    # Reinforced suede toe bumper
    bump_d = f"{move(cx - rx - 0.2, y_mid + 0.2)} {cubic(cx - rx * 0.88, y_mid - 8.5, cx + rx * 0.88, y_mid - 8.5, cx + rx + 0.2, y_mid + 0.2)} Z"
    # Recessed tongue placket + brass speed-hooks + alpine laces (compound filled paths!)
    throat_d = f"{move(cx - sw * 0.36, top_y + 1.0)} {line(cx + sw * 0.36, top_y + 1.0)} {line(cx + sw * 0.44, y_mid - 5.0)} {line(cx - sw * 0.44, y_mid - 5.0)} Z"
    ys = (top_y + 4.2, top_y + 8.6, top_y + 12.8)
    hooks_d = " ".join(f"{ellipse_d(cx - sw * 0.42, y, 1.5, 1.5)} {ellipse_d(cx + sw * 0.42, y, 1.5, 1.5)}" for y in ys)
    laces_d = " ".join(rounded_rect_d(cx - sw * 0.34, y - 0.9, sw * 0.68, 1.8, 0.8) for y in ys)
    return [
        Prim(d=out_d, fill=lug_col, bone_id=bone_id),
        Prim(d=rounded_rect_d(cx - rx - 0.7, y_mid - 0.8, (rx + 0.7) * 2, 4.4, 1.8), grad=lin_grad(cx - rx, y_mid, cx + rx, sole_y, welt_hi, welt_lo), bone_id=bone_id),
        Prim(d=up_d, grad=lin_grad(cx - rx, top_y, cx + rx, y_mid, hi, mid, lo), bone_id=bone_id),
        Prim(d=rounded_rect_d(cx - sw - 1.2, top_y - 2.6, (sw + 1.2) * 2, 5.2, 2.5), grad=lin_grad(cx - sw, top_y - 2.6, cx + sw, top_y + 2.6, "#5C3B2D" if not dim else "#4B2F24", dk), bone_id=bone_id),
        Prim(d=throat_d, fill=lo, bone_id=bone_id),
        Prim(d=bump_d, grad=lin_grad(cx - rx, y_mid - 8, cx + rx, y_mid, mid, dk), bone_id=bone_id),
        Prim(d=ellipse_d(cx - rx * 0.32, y_mid - 3.8, rx * 0.28, 1.8), fill=CREAM_HI, opacity=0.22, bone_id=bone_id),
        Prim(d=hooks_d, fill=hook_col, bone_id=bone_id),
        Prim(d=laces_d, fill=lace_col, bone_id=bone_id),
    ]


def fit_hiking_boots(s: SpeciesSpec) -> SpeciesFit:
    """#14 Hiking Boots — oiled chestnut leather alpine boots with Vibram lugs & brass hooks (0 strokes!)."""
    if s.species_id in ("emperor_penguin", "tree_frog", "octopus"):
        return SpeciesFit(hidden=True)
    cx = 128.0
    dx = s.leg_dx + (0.5 if s.species_id in V4_IDS else 1.5)
    rx = max(14.0, min(16.8, s.foot_rx * 0.96))
    if s.species_id in ("atlantic_puffin", "flamingo", "kingfisher", "octopus"):
        rx = max(15.0, rx)
    b_l = "leg_l" if s.species_id in V4_IDS else "foot_l"
    b_r = "leg_r" if s.species_id in V4_IDS else "foot_r"
    return SpeciesFit(paths=[*hiking_boot_front(cx - dx, 318.0, rx, b_l, dim=True), *hiking_boot_front(cx + dx, 318.0, rx, b_r, dim=False)])


def build_wave2_rural() -> list[PartDef]:
    specs = [
        ("fisherman_cable_knit", "Fisherman Cable Knit", "outfit_base", "torso", (128, 200), 50, fit_fisherman_cable_knit),
        ("waxed_rain_slicker", "Waxed Rain Slicker", "outfit_outer", "torso", (128, 205), 54, fit_waxed_rain_slicker),
        ("denim_overalls", "Denim Overalls", "outfit_base", "torso", (128, 210), 50, fit_denim_overalls),
        ("plaid_flannel", "Plaid Flannel", "outfit_base", "torso", (128, 200), 50, fit_plaid_flannel),
        ("straw_sunhat", "Straw Sunhat", "headwear", "headwear", (128, 72), 150, fit_straw_sunhat),
        ("rubber_wellies", "Rubber Wellies", "shoes", "foot_l", (128, 306), 39, fit_rubber_wellies),
        ("hiking_boots", "Hiking Boots", "shoes", "foot_l", (128, 306), 39, fit_hiking_boots),
    ]
    out: list[PartDef] = []
    for pid, name, slot, bone, anchor, bz, fn in specs:
        fits = {s.species_id: fn(s) for s in ALL_SPECIES}
        out.append(PartDef(pid, name, slot, bone, anchor, fits["red_fox"].paths or [], base_z=bz, biome="rural", species_fits=fits))
    return out
