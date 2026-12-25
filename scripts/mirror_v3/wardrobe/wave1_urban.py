"""Wave 1 (#01..#07) — Flagship & Urban lineless editorial gouache wardrobe items."""

from __future__ import annotations

from ..geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d
from ..schema import CREAM_HI, PartDef, Prim, SpeciesFit, lin_grad, shift_hex
from ..species_registry import SpeciesSpec
from .helpers import ALL_SPECIES, V4_IDS, sleeve_pair, v4_grounded_foot_prims


def fit_tailored_overcoat(s: SpeciesSpec) -> SpeciesFit:
    """#01 Tailored Overcoat — lineless editorial double-breasted wool coat with notched lapels & sleeves."""
    cx = 128.0
    ny = s.neck_y
    sh = s.shoulder_hw + 5.0
    wh = max(s.waist_hw, s.hip_hw - 3.0) + 3.8
    hh = s.hip_hw + (7.2 if s.species_id in V4_IDS else 5.8)
    hem_y = max(s.crotch_y + 26.0, 274.0)
    if s.species_id == "octopus":
        hem_y = 262.0
    elif s.species_id == "atlantic_puffin":
        hem_y = 278.0

    wool_hi, wool_mid, wool_lo = "#5D6C87", "#435068", "#2E384C"
    wool_dk = "#232A3A"
    lapel_l, lapel_r = "#6C7D9A", "#50607A"
    placket_mid = "#39455B"
    cream_hi, cream_lo = "#F7EFE3", "#DDD0BC"
    horn_dk, horn_hi = "#3B2622", "#8E6348"

    v_bot_y = ny + 48.0
    coat_d = (
        f"{move(cx - s.neck_hw - 4.0, ny - 0.5)} "
        f"{cubic(cx - sh - 2.0, s.shoulder_y - 2.0, cx - wh - 3.0, s.waist_y - 4.0, cx - hh, hem_y - 5.0)} "
        f"{quad(cx - hh + 0.5, hem_y + 3.5, cx - hh + 7.5, hem_y + 3.5)} "
        f"{quad(cx, hem_y + 7.5, cx + hh - 7.5, hem_y + 3.5)} "
        f"{quad(cx + hh - 0.5, hem_y + 3.5, cx + hh, hem_y - 5.0)} "
        f"{cubic(cx + wh + 3.0, s.waist_y - 4.0, cx + sh + 2.0, s.shoulder_y - 2.0, cx + s.neck_hw + 4.0, ny - 0.5)} "
        f"{quad(cx, ny + 8.5, cx - s.neck_hw - 4.0, ny - 0.5)} Z"
    )
    side_sh_d = (
        f"{move(cx + hh * 0.42, s.shoulder_y + 16.0)} "
        f"{cubic(cx + wh + 0.5, s.waist_y, cx + hh - 1.0, hem_y - 26.0, cx + hh - 1.0, hem_y - 4.0)} "
        f"{quad(cx + hh - 2.5, hem_y + 3.0, cx + hh * 0.58, hem_y + 5.0)} "
        f"{cubic(cx + hh * 0.62, hem_y - 28.0, cx + wh * 0.62, s.waist_y + 4.0, cx + hh * 0.42, s.shoulder_y + 16.0)} Z"
    )
    sh_hi_d = (
        f"{move(cx - sh + 1.5, s.shoulder_y + 6.5)} "
        f"{cubic(cx - sh + 0.5, s.shoulder_y - 1.5, cx - s.neck_hw - 6.5, ny + 0.5, cx - s.neck_hw - 3.5, ny + 2.0)} "
        f"{quad(cx - sh * 0.50, s.shoulder_y + 6.0, cx - sh + 1.5, s.shoulder_y + 6.5)} Z"
    )
    collar_roll_d = (
        f"{move(cx - s.neck_hw - 3.5, ny + 1.5)} "
        f"{quad(cx, ny - 3.8, cx + s.neck_hw + 3.5, ny + 1.5)} "
        f"{quad(cx, ny + 6.0, cx - s.neck_hw - 3.5, ny + 1.5)} Z"
    )
    inner_d = (
        f"{move(cx - 12.5, ny - 0.5)} {line(cx + 12.5, ny - 0.5)} "
        f"{quad(cx + 6.5, v_bot_y - 10.0, cx, v_bot_y)} "
        f"{quad(cx - 6.5, v_bot_y - 10.0, cx - 12.5, ny - 0.5)} Z"
    )
    chin_sh_d = f"{move(cx - 15.0, ny - 0.5)} {quad(cx, ny + 14.0, cx + 15.0, ny - 0.5)} Z"
    lap_l_sh = f"{move(cx - s.neck_hw - 4.0, ny + 2.0)} {line(cx - 22.0, ny + 28.0)} {line(cx - 13.5, ny + 31.5)} {line(cx - 2.5, v_bot_y + 6.5)} {line(cx - 1.0, v_bot_y)} {line(cx - 13.0, ny + 12.0)} Z"
    lap_r_sh = f"{move(cx + s.neck_hw + 4.0, ny + 2.0)} {line(cx + 22.0, ny + 28.0)} {line(cx + 13.5, ny + 31.5)} {line(cx + 2.5, v_bot_y + 6.5)} {line(cx + 1.0, v_bot_y)} {line(cx + 13.0, ny + 12.0)} Z"
    lap_l_d = f"{move(cx - s.neck_hw - 3.5, ny)} {line(cx - 21.5, ny + 20.0)} {line(cx - 15.0, ny + 22.0)} {line(cx - 20.0, ny + 28.0)} {line(cx - 1.5, v_bot_y + 2.0)} {line(cx - 12.0, ny + 2.0)} Z"
    lap_r_d = f"{move(cx + s.neck_hw + 3.5, ny)} {line(cx + 21.5, ny + 20.0)} {line(cx + 15.0, ny + 22.0)} {line(cx + 20.0, ny + 28.0)} {line(cx + 1.5, v_bot_y + 2.0)} {line(cx + 12.0, ny + 2.0)} Z"
    placket_d = rounded_rect_d(cx - 2.5, v_bot_y - 2.0, 12.0, hem_y - v_bot_y + 6.0, 2.0)
    placket_edge = rounded_rect_d(cx + 8.6, v_bot_y - 1.0, 1.8, hem_y - v_bot_y + 4.5, 0.9)
    hem_sh_d = f"{move(cx - hh + 2.0, hem_y - 3.5)} {quad(cx, hem_y + 2.5, cx + hh - 2.0, hem_y - 3.5)} {line(cx + hh - 4.0, hem_y + 4.0)} {quad(cx, hem_y + 8.0, cx - hh + 4.0, hem_y + 4.0)} Z"
    pkt_y = max(v_bot_y + 16.0, s.waist_y + 8.0)
    pkt_w = max(13.0, min(19.0, hh * 0.44))
    pkt_ox = max(10.5, hh * 0.36)
    btn_d = " ".join(ellipse_d(bx, by, 3.0, 3.0) for bx in (cx - 7.5, cx + 5.5) for by in (v_bot_y + 9.0, v_bot_y + 26.0))
    glint_d = " ".join(ellipse_d(bx - 0.9, by - 0.9, 1.1, 1.0) for bx in (cx - 7.5, cx + 5.5) for by in (v_bot_y + 9.0, v_bot_y + 26.0))

    return SpeciesFit(paths=[
        *sleeve_pair(s, wool_hi, wool_mid, wool_lo, wool_dk, extra_w=3.0, length_ratio=0.80, cuff_h=6.5, cover_bird=False),
        Prim(d=coat_d, grad=lin_grad(cx - hh, ny, cx + hh, hem_y, wool_hi, wool_mid, wool_lo), bone_id="torso"),
        Prim(d=side_sh_d, fill=wool_dk, opacity=0.34, bone_id="torso"),
        Prim(d=sh_hi_d, fill=CREAM_HI, opacity=0.16, bone_id="torso"),
        Prim(d=hem_sh_d, fill=wool_dk, opacity=0.45, bone_id="torso"),
        Prim(d=collar_roll_d, fill=wool_dk, bone_id="torso"),
        Prim(d=inner_d, grad=lin_grad(cx - 10, ny, cx + 10, v_bot_y, cream_hi, cream_lo), bone_id="torso"),
        Prim(d=chin_sh_d, fill="#3E2735", opacity=0.22, bone_id="torso"),
        Prim(d=placket_d, fill=placket_mid, opacity=0.82, bone_id="torso"),
        Prim(d=placket_edge, fill=wool_dk, opacity=0.52, bone_id="torso"),
        Prim(d=lap_l_sh, fill=wool_dk, opacity=0.36, bone_id="torso"),
        Prim(d=lap_r_sh, fill=wool_dk, opacity=0.36, bone_id="torso"),
        Prim(d=lap_l_d, grad=lin_grad(cx - 24, ny, cx - 2, v_bot_y, lapel_l, wool_mid), bone_id="torso"),
        Prim(d=lap_r_d, grad=lin_grad(cx + 2, ny, cx + 24, v_bot_y, lapel_r, wool_lo), bone_id="torso"),
        Prim(d=rounded_rect_d(cx - pkt_ox - pkt_w, pkt_y + 4.0, pkt_w, 5.2, 2.0), fill=wool_dk, opacity=0.65, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - pkt_ox - pkt_w, pkt_y, pkt_w, 6.2, 2.2), fill=lapel_r, bone_id="torso"),
        Prim(d=rounded_rect_d(cx + pkt_ox, pkt_y + 4.0, pkt_w, 5.2, 2.0), fill=wool_dk, opacity=0.65, bone_id="torso"),
        Prim(d=rounded_rect_d(cx + pkt_ox, pkt_y, pkt_w, 6.2, 2.2), fill=wool_mid, bone_id="torso"),
        Prim(d=btn_d, fill=horn_dk, bone_id="torso"),
        Prim(d=glint_d, fill=horn_hi, bone_id="torso"),
    ])


def fit_cropped_bomber(s: SpeciesSpec) -> SpeciesFit:
    """#02 Cropped Bomber — puffed matte satin blouson, ribbed collar/cuffs/waist, brass zip & welt pockets."""
    cx = 128.0
    ny = s.neck_y
    sh = s.shoulder_hw + 5.2
    wh = max(s.waist_hw, s.hip_hw - 3.0) + 5.5
    hem_y = max(s.waist_y + 22.0, s.crotch_y - 2.0)
    if s.species_id == "corgi":
        hem_y = s.waist_y + 22.0
    elif s.species_id == "atlantic_puffin":
        hem_y = s.waist_y + 30.0
    elif s.species_id == "octopus":
        hem_y = s.waist_y + 24.0

    shell_hi, shell_mid, shell_lo = "#73585F", "#533E44", "#38282D"
    shell_dk = "#261B1F"
    rib_dk, rib_hi = "#2A1F24", "#44343B"
    brass_hi, brass_mid, brass_lo = "#ECC476", "#C48F40", "#7D5620"
    cream_hi, cream_lo = "#F7EFE3", "#DDD0BC"

    body_d = (
        f"{move(cx - s.neck_hw - 3.0, ny + 0.5)} "
        f"{cubic(cx - sh - 3.5, s.shoulder_y, cx - wh - 6.0, (s.shoulder_y + hem_y) * 0.54, cx - wh + 1.5, hem_y - 9.0)} "
        f"{quad(cx, hem_y - 3.5, cx + wh - 1.5, hem_y - 9.0)} "
        f"{cubic(cx + wh + 6.0, (s.shoulder_y + hem_y) * 0.54, cx + sh + 3.5, s.shoulder_y, cx + s.neck_hw + 3.0, ny + 0.5)} "
        f"{quad(cx, ny + 10.0, cx - s.neck_hw - 3.0, ny + 0.5)} Z"
    )
    side_sh = (
        f"{move(cx + wh * 0.42, s.shoulder_y + 12.0)} "
        f"{cubic(cx + wh + 3.5, (s.shoulder_y + hem_y) * 0.56, cx + wh + 1.0, hem_y - 18.0, cx + wh - 2.0, hem_y - 9.0)} "
        f"{quad(cx + wh * 0.62, hem_y - 5.5, cx + wh * 0.52, hem_y - 6.0)} "
        f"{cubic(cx + wh * 0.66, hem_y - 22.0, cx + wh * 0.64, s.shoulder_y + 24.0, cx + wh * 0.42, s.shoulder_y + 12.0)} Z"
    )
    satin_hi = (
        f"{move(cx - sh + 2.0, s.shoulder_y + 14.0)} "
        f"{cubic(cx - sh - 1.0, s.shoulder_y + 2.0, cx - s.neck_hw - 8.0, ny + 2.0, cx - 15.0, ny + 10.0)} "
        f"{cubic(cx - 22.0, s.shoulder_y + 20.0, cx - sh * 0.65, s.shoulder_y + 28.0, cx - sh + 2.0, s.shoulder_y + 14.0)} Z"
    )
    collar_d = (
        f"{move(cx - s.neck_hw - 4.0, ny + 3.5)} {quad(cx, ny + 14.5, cx + s.neck_hw + 4.0, ny + 3.5)} "
        f"{line(cx + s.neck_hw + 1.0, ny - 1.5)} {quad(cx, ny + 8.0, cx - s.neck_hw - 1.0, ny - 1.5)} Z"
    )
    tee_d = f"{move(cx - 10.5, ny - 0.5)} {quad(cx, ny + 9.5, cx + 10.5, ny - 0.5)} Z"
    wb_d = (
        f"{move(cx - wh + 1.5, hem_y - 10.5)} {quad(cx, hem_y - 5.0, cx + wh - 1.5, hem_y - 10.5)} "
        f"{line(cx + wh - 3.5, hem_y + 1.0)} {quad(cx, hem_y + 6.5, cx - wh + 3.5, hem_y + 1.0)} Z"
    )
    wb_ribs = " ".join(rounded_rect_d(cx + wh * frac - 1.1, hem_y - 7.5 + 3.0 * (1.0 - frac * frac), 2.2, 8.2, 0.9) for frac in (-0.70, -0.46, -0.23, 0.23, 0.46, 0.70))
    zip_y0 = ny + 9.0
    zip_h = hem_y - zip_y0 + 3.5
    zip_teeth = " ".join(rounded_rect_d(cx - 1.2, zip_y0 + 3.5 + i * 7.2, 2.4, 2.2, 0.6) for i in range(max(4, int((zip_h - 6) // 7.2))))
    py = hem_y - 26.0
    px_o = max(12.0, wh * 0.44)
    pkt_l = f"{move(cx - px_o - 8.5, py)} {line(cx - px_o + 1.0, py + 12.5)} {line(cx - px_o - 2.2, py + 14.2)} {line(cx - px_o - 11.4, py + 1.8)} Z"
    pkt_l_hi = f"{move(cx - px_o - 11.8, py + 1.5)} {line(cx - px_o - 2.6, py + 14.0)} {line(cx - px_o - 4.6, py + 14.8)} {line(cx - px_o - 13.6, py + 2.4)} Z"
    pkt_r = f"{move(cx + px_o + 8.5, py)} {line(cx + px_o - 1.0, py + 12.5)} {line(cx + px_o + 2.2, py + 14.2)} {line(cx + px_o + 11.4, py + 1.8)} Z"
    pkt_r_hi = f"{move(cx + px_o + 11.8, py + 1.5)} {line(cx + px_o + 2.6, py + 14.0)} {line(cx + px_o + 4.6, py + 14.8)} {line(cx + px_o + 13.6, py + 2.4)} Z"
    puff_sh = f"{move(cx - wh + 2.5, hem_y - 12.0)} {quad(cx, hem_y - 6.0, cx + wh - 2.5, hem_y - 12.0)} {line(cx + wh - 1.5, hem_y - 9.0)} {quad(cx, hem_y - 4.0, cx - wh + 1.5, hem_y - 9.0)} Z"
    ux = cx - s.shoulder_hw - (8.5 if s.species_id in V4_IDS else 9.0)
    uy = s.shoulder_y + 14.0

    return SpeciesFit(paths=[
        *sleeve_pair(s, shell_hi, shell_mid, shell_lo, rib_dk, extra_w=3.2, length_ratio=0.79, cuff_h=7.2, cover_bird=False),
        Prim(d=rounded_rect_d(ux - 4.8, uy, 9.6, 12.5, 2.2), fill=shell_lo, bone_id="arm_l"),
        Prim(d=rounded_rect_d(ux - 3.2, uy + 2.0, 2.2, 8.5, 0.9), fill=brass_mid, bone_id="arm_l"),
        Prim(d=body_d, grad=lin_grad(cx - wh, ny, cx + wh, hem_y, shell_hi, shell_mid, shell_lo), bone_id="torso"),
        Prim(d=side_sh, fill=shell_dk, opacity=0.35, bone_id="torso"),
        Prim(d=satin_hi, fill=CREAM_HI, opacity=0.16, bone_id="torso"),
        Prim(d=tee_d, grad=lin_grad(cx - 10, ny, cx + 10, ny + 9, cream_hi, cream_lo), bone_id="torso"),
        Prim(d=collar_d, grad=lin_grad(cx - s.neck_hw, ny, cx + s.neck_hw, ny + 14, rib_hi, rib_dk), bone_id="torso"),
        Prim(d=puff_sh, fill=shell_dk, opacity=0.45, bone_id="torso"),
        Prim(d=wb_d, grad=lin_grad(cx - wh, hem_y - 10, cx + wh, hem_y + 6, rib_hi, rib_dk), bone_id="torso"),
        Prim(d=wb_ribs, fill=shell_dk, opacity=0.55, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 4.2, zip_y0, 8.4, zip_h, 2.0), fill=shell_dk, opacity=0.52, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 1.9, zip_y0, 3.8, zip_h, 1.4), grad=lin_grad(cx - 2, zip_y0, cx + 2, hem_y, brass_hi, brass_mid, brass_lo), bone_id="torso"),
        Prim(d=zip_teeth, fill=brass_hi, opacity=0.72, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 3.2, zip_y0 + 5.0, 6.4, 6.2, 1.5), fill=brass_lo, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 1.4, zip_y0 + 10.2, 2.8, 7.6, 1.2), fill=brass_hi, bone_id="torso"),
        Prim(d=pkt_l, fill=shell_dk, opacity=0.78, bone_id="torso"),
        Prim(d=pkt_l_hi, fill=shell_hi, opacity=0.72, bone_id="torso"),
        Prim(d=pkt_r, fill=shell_dk, opacity=0.78, bone_id="torso"),
        Prim(d=pkt_r_hi, fill=shell_mid, opacity=0.80, bone_id="torso"),
    ])


def fit_turtleneck_blazer(s: SpeciesSpec) -> SpeciesFit:
    """#03 Turtleneck & Blazer — structured plum wool blazer, rolled cream knit turtleneck & pocket square."""
    cx = 128.0
    ny = s.neck_y
    sh = s.shoulder_hw + 5.2
    wh = max(s.waist_hw, s.hip_hw - 3.0) + 3.0
    hh = s.hip_hw + (6.8 if s.species_id in V4_IDS else 5.2)
    hem_y = max(s.crotch_y + 12.0, 258.0)
    if s.species_id == "octopus":
        hem_y = 256.0
    elif s.species_id == "atlantic_puffin":
        hem_y = 272.0

    plum_hi, plum_mid, plum_lo = "#695A7A", "#4D405C", "#352B40"
    plum_dk = "#251D2E"
    lapel_l, lapel_r = "#766688", "#5A4B6A"
    cream_hi, cream_mid, cream_lo = "#F9F2E8", "#EFE4D3", "#D8C9B4"
    rib_sh = "#C4B39A"
    brass_hi, brass_dk = "#E6BD72", "#6A471C"

    v_bot_y = ny + 54.0
    body_d = (
        f"{move(cx - s.neck_hw - 4.0, ny - 0.5)} "
        f"{cubic(cx - sh - 2.5, s.shoulder_y - 1.5, cx - wh - 2.0, s.waist_y, cx - hh, hem_y - 6.0)} "
        f"{quad(cx - hh, hem_y + 3.0, cx - hh + 8.0, hem_y + 4.0)} "
        f"{line(cx - 5.0, hem_y + 4.0)} {quad(cx - 1.0, hem_y + 2.5, cx, hem_y - 4.5)} "
        f"{quad(cx + 1.0, hem_y + 2.5, cx + 5.0, hem_y + 4.0)} "
        f"{line(cx + hh - 8.0, hem_y + 4.0)} {quad(cx + hh, hem_y + 3.0, cx + hh, hem_y - 6.0)} "
        f"{cubic(cx + wh + 2.0, s.waist_y, cx + sh + 2.5, s.shoulder_y - 1.5, cx + s.neck_hw + 4.0, ny - 0.5)} "
        f"{quad(cx, ny + 8.5, cx - s.neck_hw - 4.0, ny - 0.5)} Z"
    )
    side_sh = (
        f"{move(cx + hh * 0.44, s.shoulder_y + 14.0)} "
        f"{cubic(cx + wh + 1.0, s.waist_y, cx + hh - 1.0, hem_y - 20.0, cx + hh - 1.0, hem_y - 5.0)} "
        f"{quad(cx + hh - 3.0, hem_y + 3.0, cx + hh * 0.58, hem_y + 4.0)} "
        f"{cubic(cx + hh * 0.62, hem_y - 22.0, cx + wh * 0.60, s.waist_y + 2.0, cx + hh * 0.44, s.shoulder_y + 14.0)} Z"
    )
    sh_hi = (
        f"{move(cx - sh + 1.5, s.shoulder_y + 7.0)} "
        f"{cubic(cx - sh + 0.5, s.shoulder_y - 1.5, cx - s.neck_hw - 6.0, ny + 0.5, cx - s.neck_hw - 3.0, ny + 2.0)} "
        f"{quad(cx - sh * 0.48, s.shoulder_y + 6.5, cx - sh + 1.5, s.shoulder_y + 7.0)} Z"
    )
    tn_chest = f"{move(cx - 13.0, ny + 2.0)} {line(cx + 13.0, ny + 2.0)} {quad(cx + 7.5, v_bot_y - 14.0, cx, v_bot_y)} {quad(cx - 7.5, v_bot_y - 14.0, cx - 13.0, ny + 2.0)} Z"
    tn_collar = f"{move(cx - 15.0, ny - 2.0)} {quad(cx, ny + 3.5, cx + 15.0, ny - 2.0)} {line(cx + 14.0, ny + 12.0)} {quad(cx, ny + 17.5, cx - 14.0, ny + 12.0)} Z"
    tn_ribs = " ".join(rounded_rect_d(cx + ox - 0.9, ny + 3.2, 1.8, 9.6, 0.8) for ox in (-9.5, -5.0, 0.0, 5.0, 9.5))
    tn_roll_sh = f"{move(cx - 14.0, ny + 12.0)} {quad(cx, ny + 18.2, cx + 14.0, ny + 12.0)} {line(cx + 12.8, ny + 15.6)} {quad(cx, ny + 21.0, cx - 12.8, ny + 15.6)} Z"
    chin_sh = f"{move(cx - 14.5, ny - 1.8)} {quad(cx, ny + 7.5, cx + 14.5, ny - 1.8)} Z"
    lap_l_sh = f"{move(cx - s.neck_hw - 4.0, ny + 2.0)} {line(cx - 22.5, ny + 26.0)} {line(cx - 14.0, ny + 30.0)} {line(cx - 2.0, v_bot_y + 6.0)} {line(cx - 1.0, v_bot_y)} {line(cx - 13.5, ny + 12.0)} Z"
    lap_r_sh = f"{move(cx + s.neck_hw + 4.0, ny + 2.0)} {line(cx + 22.5, ny + 26.0)} {line(cx + 14.0, ny + 30.0)} {line(cx + 2.0, v_bot_y + 6.0)} {line(cx + 1.0, v_bot_y)} {line(cx + 13.5, ny + 12.0)} Z"
    lap_l = f"{move(cx - s.neck_hw - 3.5, ny)} {line(cx - 22.0, ny + 19.0)} {line(cx - 15.5, ny + 21.5)} {line(cx - 20.5, ny + 26.5)} {line(cx - 1.5, v_bot_y + 1.5)} {line(cx - 12.5, ny + 2.5)} Z"
    lap_r = f"{move(cx + s.neck_hw + 3.5, ny)} {line(cx + 22.0, ny + 19.0)} {line(cx + 15.5, ny + 21.5)} {line(cx + 20.5, ny + 26.5)} {line(cx + 1.5, v_bot_y + 1.5)} {line(cx + 12.5, ny + 2.5)} Z"
    cw_x, cw_y = cx + max(14.5, hh * 0.40), ny + 37.5
    psq_d = f"{move(cw_x + 1.8, cw_y + 1.0)} {line(cw_x + 4.4, cw_y - 5.2)} {line(cw_x + 8.0, cw_y - 1.8)} {line(cw_x + 10.2, cw_y - 4.8)} {line(cw_x + 12.4, cw_y + 1.0)} Z"
    py = max(v_bot_y + 11.0, s.waist_y + 8.0)
    pw = max(12.5, min(18.0, hh * 0.42))
    pox = max(10.0, hh * 0.34)
    btns_d = f"{ellipse_d(cx - 1.2, v_bot_y + 7.5, 2.9, 2.9)} {ellipse_d(cx - 1.2, v_bot_y + 21.5, 2.9, 2.9)}"
    btn_hi = f"{ellipse_d(cx - 2.1, v_bot_y + 6.6, 1.0, 1.0)} {ellipse_d(cx - 2.1, v_bot_y + 20.6, 1.0, 1.0)}"

    return SpeciesFit(paths=[
        *sleeve_pair(s, plum_hi, plum_mid, plum_lo, plum_dk, extra_w=3.0, length_ratio=0.79, cuff_h=6.2, cover_bird=False),
        Prim(d=body_d, grad=lin_grad(cx - hh, ny, cx + hh, hem_y, plum_hi, plum_mid, plum_lo), bone_id="torso"),
        Prim(d=side_sh, fill=plum_dk, opacity=0.34, bone_id="torso"),
        Prim(d=sh_hi, fill=CREAM_HI, opacity=0.14, bone_id="torso"),
        Prim(d=tn_chest, grad=lin_grad(cx - 11, ny, cx + 11, v_bot_y, cream_hi, cream_mid, cream_lo), bone_id="torso"),
        Prim(d=tn_roll_sh, fill=rib_sh, opacity=0.52, bone_id="torso"),
        Prim(d=tn_collar, grad=lin_grad(cx - 14, ny, cx + 14, ny + 16, cream_hi, cream_lo), bone_id="torso"),
        Prim(d=tn_ribs, fill=rib_sh, opacity=0.45, bone_id="torso"),
        Prim(d=chin_sh, fill="#3E2735", opacity=0.16, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 1.0, v_bot_y, 2.0, hem_y - v_bot_y - 3.5, 1.0), fill=plum_dk, opacity=0.52, bone_id="torso"),
        Prim(d=lap_l_sh, fill=plum_dk, opacity=0.38, bone_id="torso"),
        Prim(d=lap_r_sh, fill=plum_dk, opacity=0.38, bone_id="torso"),
        Prim(d=lap_l, grad=lin_grad(cx - 24, ny, cx - 2, v_bot_y, lapel_l, plum_mid), bone_id="torso"),
        Prim(d=lap_r, grad=lin_grad(cx + 2, ny, cx + 24, v_bot_y, lapel_r, plum_lo), bone_id="torso"),
        Prim(d=psq_d, grad=lin_grad(cw_x, cw_y - 6, cw_x + 13, cw_y + 1, "#E58B68", "#C45E44"), bone_id="torso"),
        Prim(d=rounded_rect_d(cw_x, cw_y, 14.2, 3.6, 1.4), fill=plum_dk, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - pox - pw, py + 3.5, pw, 4.8, 1.8), fill=plum_dk, opacity=0.65, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - pox - pw, py, pw, 5.6, 2.0), fill=lapel_r, bone_id="torso"),
        Prim(d=rounded_rect_d(cx + pox, py + 3.5, pw, 4.8, 1.8), fill=plum_dk, opacity=0.65, bone_id="torso"),
        Prim(d=rounded_rect_d(cx + pox, py, pw, 5.6, 2.0), fill=plum_mid, bone_id="torso"),
        Prim(d=btns_d, fill=brass_dk, bone_id="torso"),
        Prim(d=btn_hi, fill=brass_hi, bone_id="torso"),
    ])


def fit_wide_trousers(s: SpeciesSpec) -> SpeciesFit:
    """#04 Wide Trousers — pleated wide-leg charcoal wool trousers with belt, pressed creases & cuffs."""
    if s.species_id in ("emperor_penguin", "tree_frog"):
        return SpeciesFit(hidden=True)
    cx = 128.0
    hip_w = s.hip_hw - 0.5
    wy = s.waist_y - 2.0
    crotch_y = s.crotch_y + 4.0
    hem_y = 296.0 if s.species_id == "octopus" else (306.5 if s.species_id in V4_IDS else s.ankle_y + 4.0)

    wool_hi, wool_mid, wool_lo = "#555368", "#3F3D50", "#2B2938"
    wool_dk = "#1F1D29"
    crease_hi = "#706D86"
    belt_col, buckle_col = "#6E4332", "#E3BA6F"

    prims: list[Prim] = v4_grounded_foot_prims(s) if s.species_id in V4_IDS else []
    prims.extend([
        Prim(d=rounded_rect_d(cx - hip_w, wy, hip_w * 2, max(24.0, crotch_y - wy + 6.0), 7.5), grad=lin_grad(cx - hip_w, wy, cx + hip_w, crotch_y + 6, wool_hi, wool_mid, wool_lo), bone_id="hips"),
        Prim(d=rounded_rect_d(cx - hip_w - 0.5, wy, (hip_w + 0.5) * 2, 7.5, 2.8), fill=belt_col, bone_id="hips"),
        Prim(d=" ".join(rounded_rect_d(cx + ox - 1.5, wy - 0.6, 3.0, 8.8, 1.0) for ox in (-hip_w * 0.55, hip_w * 0.55)), fill="#4E2E22", bone_id="hips"),
        Prim(d=rounded_rect_d(cx - 5.2, wy + 0.4, 10.4, 6.8, 1.6), fill=buckle_col, bone_id="hips"),
        Prim(d=rounded_rect_d(cx - 3.0, wy + 2.0, 6.0, 3.6, 0.9), fill=belt_col, bone_id="hips"),
        Prim(d=rounded_rect_d(cx - 1.1, wy + 8.0, 2.2, max(10.0, crotch_y - wy - 4.0), 1.0), fill=wool_dk, opacity=0.55, bone_id="hips"),
    ])
    top_y = s.leg_top_y - 4.0
    hw_t = max(12.2, min(16.8, s.leg_dx - 0.2)) if s.species_id in V4_IDS else min(s.leg_dx - 0.6, s.leg_w_top + 3.2)
    hw_b = hw_t + 1.1
    for side, bid in ((-1, "leg_l"), (1, "leg_r")):
        lx = cx + side * (s.leg_dx + 0.8)
        flare = side * 1.8
        leg_d = (
            f"{move(lx - hw_t, top_y)} {line(lx + hw_t, top_y)} "
            f"{cubic(lx + hw_t + 1.2 + flare * 0.4, (top_y + hem_y) * 0.48, lx + hw_b + flare, hem_y - 16.0, lx + hw_b - 0.8 + flare, hem_y)} "
            f"{quad(lx + flare, hem_y + 2.8, lx - hw_b + 0.8 + flare, hem_y)} "
            f"{cubic(lx - hw_b + flare, hem_y - 16.0, lx - hw_t - 1.2 + flare * 0.4, (top_y + hem_y) * 0.48, lx - hw_t, top_y)} Z"
        )
        cr_x = lx + flare * 0.45 - 1.5
        crease_d = f"{move(cr_x - 2.6, top_y + 6.0)} {line(cr_x + 2.4, top_y + 6.0)} {line(cr_x + 1.8 + flare * 0.4, hem_y - 9.0)} {line(cr_x - 2.0 + flare * 0.4, hem_y - 9.0)} Z"
        in_x = lx - side * (hw_t - 1.6)
        inseam_d = f"{move(in_x - side * 2.2, top_y + 4.0)} {line(in_x + side * 2.2, top_y + 4.0)} {line(in_x + side * 1.6 + flare, hem_y - 7.0)} {line(in_x - side * 2.0 + flare, hem_y - 7.0)} Z"
        cx_b = lx + flare
        g_hi = shift_hex(wool_hi, -0.05) if side < 0 else wool_hi
        prims.extend([
            Prim(d=leg_d, grad=lin_grad(lx - hw_b, top_y, lx + hw_b, hem_y, g_hi, wool_mid, wool_lo), bone_id=bid),
            Prim(d=crease_d, fill=crease_hi, opacity=0.18, bone_id=bid),
            Prim(d=inseam_d, fill=wool_dk, opacity=0.38, bone_id=bid),
            Prim(d=rounded_rect_d(cx_b - hw_b - 0.2, hem_y - 9.5, (hw_b + 0.2) * 2, 3.0, 1.2), fill=wool_dk, opacity=0.48, bone_id=bid),
            Prim(d=rounded_rect_d(cx_b - hw_b - 0.6, hem_y - 7.2, (hw_b + 0.6) * 2, 7.6, 2.2), grad=lin_grad(cx_b - hw_b, hem_y - 7, cx_b + hw_b, hem_y, wool_mid, wool_dk), bone_id=bid),
        ])
    return SpeciesFit(paths=prims)


def chunky_shoe_front(cx: float, sole_y: float, rx: float, h: float, bone_id: str, dim: bool = False) -> list[Prim]:
    """Lineless v6.1 chunky retro platform sneaker (0 strokes — filled lugs, pods & laces!)."""
    up_hi, up_mid, up_lo = ("#EDE5D7", "#D9CEBC", "#BFB29F") if dim else ("#F9F4EA", "#EAE0CE", "#D1C5B2")
    suede_hi, suede_lo = ("#BC654D", "#924231") if dim else ("#D4775C", "#AA503C")
    mid_hi, mid_lo = ("#F2E9DB", "#D4C7B4") if dim else ("#FFFBF4", "#E2D6C5")
    lug_col = "#36222E" if dim else "#452D3B"
    pod_col = "#A84E3A" if dim else "#C9674E"
    lace_col = "#F5ECE0" if dim else "#FFFDF9"
    y_mid, y_out, y_top = sole_y - h * 0.36, sole_y - 3.6, sole_y - h
    pw = rx * 0.42
    out_d = (
        f"{move(cx - rx - 1.2, y_out)} {line(cx + rx + 1.2, y_out)} "
        f"{cubic(cx + rx + 1.5, sole_y - 0.4, cx + rx - 1.0, sole_y + 0.6, cx + rx - 3.4, sole_y + 0.6)} "
        f"{line(cx - rx + 3.4, sole_y + 0.6)} "
        f"{cubic(cx - rx + 1.0, sole_y + 0.6, cx - rx - 1.5, sole_y - 0.4, cx - rx - 1.2, y_out)} Z"
    )
    mid_d = f"{move(cx - rx - 1.0, y_mid - 1.2)} {quad(cx, y_mid + 0.6, cx + rx + 1.0, y_mid - 1.2)} {line(cx + rx + 1.4, y_out + 0.6)} {quad(cx, sole_y - 2.2, cx - rx - 1.4, y_out + 0.6)} Z"
    pod_d = f"{rounded_rect_d(cx - rx + 1.8, y_mid + 0.7, pw, 2.6, 1.2)} {rounded_rect_d(cx + rx - 1.8 - pw, y_mid + 0.7, pw, 2.6, 1.2)}"
    up_d = f"{move(cx - rx - 0.2, y_mid - 0.5)} {cubic(cx - rx - 1.0, sole_y - h * 0.78, cx - rx * 0.66, y_top, cx, y_top)} {cubic(cx + rx * 0.66, y_top, cx + rx + 1.0, sole_y - h * 0.78, cx + rx + 0.2, y_mid - 0.5)} Z"
    mg_d = f"{move(cx - rx + 0.2, y_mid - 0.5)} {cubic(cx - rx * 0.88, y_mid - h * 0.40, cx + rx * 0.88, y_mid - h * 0.40, cx + rx - 0.2, y_mid - 0.5)} Z"
    throat_d = f"{move(cx - rx * 0.38, y_top + 1.0)} {line(cx + rx * 0.38, y_top + 1.0)} {line(cx + rx * 0.44, y_mid - h * 0.24)} {line(cx - rx * 0.44, y_mid - h * 0.24)} Z"
    hi_d = f"{move(cx - rx * 0.66, y_mid - h * 0.28)} {cubic(cx - rx * 0.56, y_top + 2.0, cx - rx * 0.30, y_top + 1.6, cx - rx * 0.16, y_top + 3.0)} {cubic(cx - rx * 0.28, y_top + 4.2, cx - rx * 0.50, y_top + 4.6, cx - rx * 0.66, y_mid - h * 0.28)} Z"
    laces_d = f"{rounded_rect_d(cx - rx * 0.36, y_top + 2.4, rx * 0.72, 1.9, 0.9)} {rounded_rect_d(cx - rx * 0.40, y_top + 5.2, rx * 0.80, 1.9, 0.9)}"
    return [
        Prim(d=out_d, fill=lug_col, bone_id=bone_id),
        Prim(d=mid_d, grad=lin_grad(cx - rx, y_mid, cx + rx, sole_y, mid_hi, mid_lo), bone_id=bone_id),
        Prim(d=pod_d, fill=pod_col, bone_id=bone_id),
        Prim(d=rounded_rect_d(cx - rx * 0.34, y_top - 2.4, rx * 0.68, 5.2, 2.2), fill=suede_lo, bone_id=bone_id),
        Prim(d=up_d, grad=lin_grad(cx - rx, y_top, cx + rx, y_mid, up_hi, up_mid, up_lo), bone_id=bone_id),
        Prim(d=throat_d, fill="#BFB39E" if not dim else "#ABA08C", opacity=0.72, bone_id=bone_id),
        Prim(d=mg_d, grad=lin_grad(cx - rx, y_mid - h * 0.36, cx + rx, y_mid, suede_hi, suede_lo), bone_id=bone_id),
        Prim(d=hi_d, fill=CREAM_HI, opacity=0.34, bone_id=bone_id),
        Prim(d=laces_d, fill=lace_col, bone_id=bone_id),
    ]


def fit_chunky_sneakers(s: SpeciesSpec) -> SpeciesFit:
    """#05 Chunky Sneakers — zero-stroke retro platform sneakers fitted cleanly to every species' stance."""
    if s.species_id in ("emperor_penguin", "tree_frog"):
        return SpeciesFit(hidden=True)
    cx = 128.0
    dx = s.leg_dx + (0.5 if s.species_id in V4_IDS else 1.5)
    rx = max(13.8, min(16.8, s.foot_rx * 0.94))
    h = 15.8 if s.species_id in V4_IDS else 15.2
    if s.species_id in ("atlantic_puffin", "flamingo", "kingfisher"):
        rx = max(14.8, rx)
    elif s.species_id == "octopus":
        rx, h = 14.5, 16.0
    b_l = "leg_l" if s.species_id in V4_IDS else "foot_l"
    b_r = "leg_r" if s.species_id in V4_IDS else "foot_r"
    return SpeciesFit(paths=[*chunky_shoe_front(cx - dx, 318.0, rx, h, b_l, dim=True), *chunky_shoe_front(cx + dx, 318.0, rx, h, b_r, dim=False)])


def fit_bucket_hat(s: SpeciesSpec) -> SpeciesFit:
    """#06 Bucket Hat — washed sage-twill streetwear bucket hat seated flush per cranium & ears."""
    cx = 128.0
    is_frog = s.species_id == "tree_frog"
    tall_ears = s.ear_style in ("fox_tall", "cat_pointed", "rabbit_tall", "fennec_giant", "corgi_wide", "shiba_tri")
    cw_b = 20.5 if is_frog else s.head_rx_top * (0.88 if tall_ears else 0.96)
    cw_t = cw_b * 0.80
    brim_w = cw_b + (9.0 if is_frog else 15.0)
    brim_y = s.head_top_y + (3.5 if is_frog else (19.0 if s.species_id == "barn_owl" else 22.0))
    crown_h = 20.0 if is_frog else 27.5
    top_y = brim_y - crown_h
    hi, mid, lo, dk, stitch = "#6E9A8A", "#4D7A6C", "#35584D", "#223932", "#8AB3A4"
    gx, gy = cx - cw_b * 0.62, brim_y - crown_h * 0.44
    tag_d = rounded_rect_d(cx + cw_b * 0.28, brim_y - 9.8, 9.5, 4.8, 1.4)
    return SpeciesFit(
        z_offset=3,
        paths=[
            Prim(d=f"{move(cx - brim_w + 5.0, brim_y + 4.0)} {quad(cx, brim_y - 2.0, cx + brim_w - 5.0, brim_y + 4.0)} {quad(cx, brim_y + 3.0, cx - brim_w + 5.0, brim_y + 4.0)} Z", fill="#2E1C28", opacity=0.18),
            Prim(d=f"{move(cx - brim_w + 1.0, brim_y + 3.4)} {quad(cx, brim_y - 5.5, cx + brim_w - 1.0, brim_y + 3.4)} {quad(cx, brim_y + 5.8, cx - brim_w + 1.0, brim_y + 3.4)} Z", fill=dk, opacity=0.84),
            Prim(d=f"{move(cx - cw_b, brim_y - 1.5)} {cubic(cx - cw_b + 1.5, top_y + crown_h * 0.35, cx - cw_t - 1.0, top_y + 3.0, cx - cw_t, top_y + 1.5)} {quad(cx, top_y - 3.8, cx + cw_t, top_y + 1.5)} {cubic(cx + cw_t + 1.0, top_y + 3.0, cx + cw_b - 1.5, top_y + crown_h * 0.35, cx + cw_b, brim_y - 1.5)} {quad(cx, brim_y - 7.0, cx - cw_b, brim_y - 1.5)} Z", grad=lin_grad(cx - cw_b, top_y, cx + cw_b, brim_y, hi, mid, lo)),
            Prim(d=ellipse_d(cx - cw_t * 0.14, top_y + 0.8, cw_t * 0.82, 3.6 if is_frog else 4.8), fill=stitch, opacity=0.24),
            Prim(d=f"{move(cx + cw_t * 0.35, top_y + 2.0)} {line(cx + cw_t, top_y + 1.5)} {cubic(cx + cw_b - 1.0, top_y + crown_h * 0.4, cx + cw_b, brim_y - 4.0, cx + cw_b, brim_y - 1.5)} {quad(cx + cw_b * 0.52, brim_y - 5.2, cx + cw_b * 0.42, brim_y - 5.5)} Z", fill=dk, opacity=0.30),
            Prim(d=f"{move(cx - cw_b - 0.5, brim_y - 2.0)} {quad(cx, brim_y - 8.2, cx + cw_b + 0.5, brim_y - 2.0)} {line(cx + cw_b + 1.2, brim_y + 0.8)} {quad(cx, brim_y - 4.8, cx - cw_b - 1.2, brim_y + 0.8)} Z", fill=dk, opacity=0.45),
            Prim(d=f"{move(cx - cw_b, brim_y - 2.2)} {quad(cx, brim_y - 8.0, cx + cw_b, brim_y - 2.2)} {cubic(cx + cw_b + 7.0, brim_y + 0.0, cx + brim_w + 1.5, brim_y + 3.0, cx + brim_w, brim_y + 4.8)} {quad(cx, brim_y - 2.0, cx - brim_w, brim_y + 4.8)} {cubic(cx - brim_w - 1.5, brim_y + 3.0, cx - cw_b - 7.0, brim_y + 0.0, cx - cw_b, brim_y - 2.2)} Z", grad=lin_grad(cx - brim_w, brim_y - 7, cx + brim_w, brim_y + 5, hi, mid, lo)),
            Prim(d=f"{move(cx - brim_w + 4.0, brim_y + 1.6)} {quad(cx, brim_y - 4.6, cx + brim_w - 4.0, brim_y + 1.6)} {line(cx + brim_w - 3.6, brim_y + 2.6)} {quad(cx, brim_y - 3.4, cx - brim_w + 3.6, brim_y + 2.6)} Z", fill=stitch, opacity=0.36),
            Prim(d=f"{move(cx - brim_w + 8.0, brim_y - 0.8)} {quad(cx, brim_y - 6.6, cx + brim_w - 8.0, brim_y - 0.8)} {line(cx + brim_w - 7.6, brim_y + 0.1)} {quad(cx, brim_y - 5.5, cx - brim_w + 7.6, brim_y + 0.1)} Z", fill=stitch, opacity=0.28),
            Prim(d=f"{ellipse_d(gx, gy, 2.3, 2.3)} {ellipse_d(gx + 6.4, gy - 1.2, 2.1, 2.1)}", fill="#BFA878", opacity=0.72),
            Prim(d=f"{ellipse_d(gx, gy, 1.3, 1.3)} {ellipse_d(gx + 6.4, gy - 1.2, 1.2, 1.2)}", fill=dk),
            Prim(d=tag_d, fill="#C9674E"),
            Prim(d=rounded_rect_d(cx + cw_b * 0.28 + 1.6, brim_y - 8.5, 6.3, 2.2, 0.8), fill=CREAM_HI, opacity=0.78),
        ],
    )


def fit_crossbody_messenger(s: SpeciesSpec) -> SpeciesFit:
    """#07 Crossbody Messenger — cognac saddle-leather satchel, curved woven strap & brass hardware (0 strokes!)."""
    cx = 128.0
    sh, ny = s.shoulder_hw, s.neck_y
    bx = cx + max(13.0, s.hip_hw - 16.0)
    by = max(s.waist_y + 6.0, s.shoulder_y + 46.0)
    bw, bh = (28.0, 23.0) if s.species_id in ("fennec_fox", "raven", "kingfisher") else (32.0, 26.0)
    sx0, sy0 = cx - max(14.0, min(s.neck_hw + 1.0, sh * 0.54)), ny + 1.5
    mx, my = cx + 1.0, (sy0 + by) * 0.52 + 3.0
    sx1, sy1, sw = bx + 3.6, by + 2.2, 4.0

    def ribbon(dx_off: float, dy_off: float, hw: float) -> str:
        nx, ny_n = hw * 0.68, -hw * 0.73
        return (
            f"{move(sx0 + dx_off + nx, sy0 + dy_off + ny_n)} {quad(mx + dx_off + nx, my + dy_off + ny_n, sx1 + dx_off + nx, sy1 + dy_off + ny_n)} "
            f"{line(sx1 + dx_off - nx, sy1 + dy_off - ny_n)} {quad(mx + dx_off - nx, my + dy_off - ny_n, sx0 + dx_off - nx, sy0 + dy_off - ny_n)} Z"
        )

    cog_hi, cog_mid, cog_lo, dk = "#B47452", "#8E5538", "#613622", "#3B2014"
    strap_hi, strap_lo = "#6E4634", "#4E3022"
    brass_hi, brass_mid, brass_dk = "#ECC476", "#C48F40", "#734F1E"
    adj_x, adj_y = sx0 + (sx1 - sx0) * 0.34, sy0 + (sy1 - sy0) * 0.34 + 1.0
    flap_d = (
        f"{move(bx - 1.0, by + 5.0)} {cubic(bx - 1.0, by - 1.0, bx + 4.0, by - 1.5, bx + 7.0, by - 1.5)} "
        f"{line(bx + bw - 7.0, by - 1.5)} {cubic(bx + bw - 4.0, by - 1.5, bx + bw - 1.0, by - 1.0, bx + bw - 1.0, by + 5.0)} "
        f"{line(bx + bw - 1.0, by + 11.5)} {quad(bx + (bw - 2.0) * 0.5, by + 16.5, bx - 1.0, by + 11.5)} Z"
    )
    return SpeciesFit(paths=[
        Prim(d=ribbon(1.5, 3.2, sw + 0.6), fill="#2A1812", opacity=0.22, bone_id="torso"),
        Prim(d=ribbon(0.0, 0.0, sw), grad=lin_grad(sx0, sy0, sx1, sy1, strap_hi, strap_lo), bone_id="torso"),
        Prim(d=ribbon(-0.8, -0.8, 1.0), fill="#9A6D54", opacity=0.45, bone_id="torso"),
        Prim(d=rounded_rect_d(adj_x - 4.5, adj_y - 3.6, 9.0, 7.2, 1.6), grad=lin_grad(adj_x - 4, adj_y - 3, adj_x + 4, adj_y + 3, brass_hi, brass_dk), bone_id="torso"),
        Prim(d=rounded_rect_d(adj_x - 2.6, adj_y - 1.8, 5.2, 3.6, 0.8), fill=strap_lo, bone_id="torso"),
        Prim(d=ellipse_d(bx + 2.2, by + 2.0, 4.2, 3.2), fill=brass_mid, bone_id="torso"),
        Prim(d=ellipse_d(bx + 2.2, by + 2.0, 2.0, 1.5), fill=strap_lo, bone_id="torso"),
        Prim(d=rounded_rect_d(bx + 2.0, by + 1.5, bw, bh, 6.0), fill=dk, bone_id="torso"),
        Prim(d=rounded_rect_d(bx, by, bw - 2.0, bh - 1.0, 5.5), grad=lin_grad(bx, by, bx + bw, by + bh, cog_hi, cog_mid, cog_lo), bone_id="torso"),
        Prim(d=rounded_rect_d(bx + 4.0, by + 19.6, bw - 10.0, 1.8, 0.9), fill=cog_lo, opacity=0.65, bone_id="torso"),
        Prim(d=f"{move(bx, by + 11.0)} {line(bx + bw - 2.0, by + 11.0)} {line(bx + bw - 2.0, by + 15.8)} {quad(bx + (bw - 2.0) * 0.5, by + 19.2, bx, by + 15.8)} Z", fill=dk, opacity=0.48, bone_id="torso"),
        Prim(d=flap_d, grad=lin_grad(bx, by, bx + bw, by + 16, "#BE7E5A", "#92573A"), bone_id="torso"),
        Prim(d=f"{move(bx + 2.0, by + 2.2)} {quad(bx + bw * 0.45, by - 0.4, bx + bw - 5.0, by + 2.2)} {quad(bx + bw * 0.45, by + 3.6, bx + 2.0, by + 2.2)} Z", fill=CREAM_HI, opacity=0.20, bone_id="torso"),
        Prim(d=rounded_rect_d(bx + 5.5, by + 2.0, 4.2, 16.5, 1.4), fill=strap_lo, bone_id="torso"),
        Prim(d=rounded_rect_d(bx + bw - 11.7, by + 2.0, 4.2, 16.5, 1.4), fill=strap_lo, bone_id="torso"),
        Prim(d=rounded_rect_d(bx + 4.6, by + 11.8, 6.0, 5.2, 1.2), grad=lin_grad(bx + 4, by + 11, bx + 11, by + 17, brass_hi, brass_mid), bone_id="torso"),
        Prim(d=rounded_rect_d(bx + bw - 12.6, by + 11.8, 6.0, 5.2, 1.2), grad=lin_grad(bx + bw - 13, by + 11, bx + bw - 6, by + 17, brass_hi, brass_mid), bone_id="torso"),
        Prim(d=f"{rounded_rect_d(bx + 5.9, by + 13.0, 3.4, 2.8, 0.7)} {rounded_rect_d(bx + bw - 11.3, by + 13.0, 3.4, 2.8, 0.7)}", fill=strap_lo, bone_id="torso"),
    ])


def build_wave1_urban() -> list[PartDef]:
    specs = [
        ("tailored_overcoat", "Tailored Overcoat", "outfit_outer", "torso", (128, 215), 54, fit_tailored_overcoat),
        ("cropped_bomber", "Cropped Bomber", "outfit_outer", "torso", (128, 196), 54, fit_cropped_bomber),
        ("turtleneck_blazer", "Turtleneck & Blazer", "outfit_outer", "torso", (128, 205), 54, fit_turtleneck_blazer),
        ("wide_trousers", "Wide Trousers", "bottoms", "hips", (128, 274), 38, fit_wide_trousers),
        ("chunky_sneakers", "Chunky Sneakers", "shoes", "foot_l", (128, 308), 39, fit_chunky_sneakers),
        ("bucket_hat", "Bucket Hat", "headwear", "headwear", (128, 72), 150, fit_bucket_hat),
        ("crossbody_messenger", "Crossbody Messenger", "outfit_outer", "torso", (128, 210), 56, fit_crossbody_messenger),
    ]
    out: list[PartDef] = []
    for pid, name, slot, bone, anchor, bz, fn in specs:
        fits = {s.species_id: fn(s) for s in ALL_SPECIES}
        out.append(PartDef(pid, name, slot, bone, anchor, fits["red_fox"].paths or [], base_z=bz, biome="urban", species_fits=fits))
    return out
