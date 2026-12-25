"""Mirror v4.0 biome-adaptive (rural | suburban | urban | universal) & cultural wardrobe + props.

Refined 1-by-1 in v6.1 lineless editorial gouache (0 wireframe strokes,
parametric 36-species `speciesFits`, hard caps <= 32 paths/part & <= 512 cmds/part).
"""

from __future__ import annotations

from .geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d, tapered_limb_d, tilted_ellipse_d
from .pose_frames import draw_shoe_front
from .schema import CREAM_HI, INK_LIGHT, PartDef, Prim, SpeciesFit, lin_grad, shift_hex
from .species_registry import SPECIES_LIST, SpeciesSpec
from .species_v4_extra import NEW_V4_SPECIES

ALL_SPECIES: list[SpeciesSpec] = list(SPECIES_LIST) + list(NEW_V4_SPECIES)
_V4_IDS: frozenset[str] = frozenset(s.species_id for s in NEW_V4_SPECIES)


def _rect_garment(hi: str, mid: str, lo: str, hem_y: float = 248.0, hw: float = 35.0) -> list[Prim]:
    cx = 128.0
    return [
        Prim(
            d=f"{move(cx - 21, 156)} {cubic(cx - hw - 4, 170, cx - hw - 2, 214, cx - hw, hem_y)} {quad(cx, hem_y + 8, cx + hw, hem_y)} {cubic(cx + hw + 2, 214, cx + hw + 4, 170, cx + 21, 156)} Z",
            grad=lin_grad(cx - hw, 156, cx + hw, hem_y, hi, mid, lo),
        ),
        Prim(d=f"{move(cx - 18, 156)} {quad(cx, 170, cx + 18, 156)} Z", fill="#3E2735", opacity=0.20),
    ]


def _sleeve_pair(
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
    if s.species_id in _V4_IDS:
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


def _fit_tailored_overcoat(s: SpeciesSpec) -> SpeciesFit:
    """#01 Tailored Overcoat — lineless editorial double-breasted wool coat with notched lapels & sleeves."""
    cx = 128.0
    ny = s.neck_y
    sh = s.shoulder_hw + 5.0
    wh = max(s.waist_hw, s.hip_hw - 3.0) + 3.8
    hh = s.hip_hw + (7.2 if s.species_id in _V4_IDS else 5.8)
    hem_y = max(s.crotch_y + 26.0, 274.0)
    if s.species_id == "octopus":
        hem_y = 262.0  # Leave octopus tentacle curls gracefully visible!
    elif s.species_id == "atlantic_puffin":
        hem_y = 278.0  # Cleanly cover underlying raincoat hem!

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
    # Right-side shadow drape plane for sculpted gouache volume
    side_sh_d = (
        f"{move(cx + hh * 0.42, s.shoulder_y + 16.0)} "
        f"{cubic(cx + wh + 0.5, s.waist_y, cx + hh - 1.0, hem_y - 26.0, cx + hh - 1.0, hem_y - 4.0)} "
        f"{quad(cx + hh - 2.5, hem_y + 3.0, cx + hh * 0.58, hem_y + 5.0)} "
        f"{cubic(cx + hh * 0.62, hem_y - 28.0, cx + wh * 0.62, s.waist_y + 4.0, cx + hh * 0.42, s.shoulder_y + 16.0)} Z"
    )
    # Sunlit top-left shoulder highlight crescent
    sh_hi_d = (
        f"{move(cx - sh + 1.5, s.shoulder_y + 6.5)} "
        f"{cubic(cx - sh + 0.5, s.shoulder_y - 1.5, cx - s.neck_hw - 6.5, ny + 0.5, cx - s.neck_hw - 3.5, ny + 2.0)} "
        f"{quad(cx - sh * 0.50, s.shoulder_y + 6.0, cx - sh + 1.5, s.shoulder_y + 6.5)} Z"
    )
    # Rolled rear collar stand behind cream knit insert
    collar_roll_d = (
        f"{move(cx - s.neck_hw - 3.5, ny + 1.5)} "
        f"{quad(cx, ny - 3.8, cx + s.neck_hw + 3.5, ny + 1.5)} "
        f"{quad(cx, ny + 6.0, cx - s.neck_hw - 3.5, ny + 1.5)} Z"
    )
    # Cream inner turtleneck V-opening
    inner_d = (
        f"{move(cx - 12.5, ny - 0.5)} {line(cx + 12.5, ny - 0.5)} "
        f"{quad(cx + 6.5, v_bot_y - 10.0, cx, v_bot_y)} "
        f"{quad(cx - 6.5, v_bot_y - 10.0, cx - 12.5, ny - 0.5)} Z"
    )
    # Cast shadow under chin/jaw onto collar & cream insert
    chin_sh_d = f"{move(cx - 15.0, ny - 0.5)} {quad(cx, ny + 14.0, cx + 15.0, ny - 0.5)} Z"
    # Notched left & right lapels + under-lapel cast shadows
    lap_l_sh = f"{move(cx - s.neck_hw - 4.0, ny + 2.0)} {line(cx - 22.0, ny + 28.0)} {line(cx - 13.5, ny + 31.5)} {line(cx - 2.5, v_bot_y + 6.5)} {line(cx - 1.0, v_bot_y)} {line(cx - 13.0, ny + 12.0)} Z"
    lap_r_sh = f"{move(cx + s.neck_hw + 4.0, ny + 2.0)} {line(cx + 22.0, ny + 28.0)} {line(cx + 13.5, ny + 31.5)} {line(cx + 2.5, v_bot_y + 6.5)} {line(cx + 1.0, v_bot_y)} {line(cx + 13.0, ny + 12.0)} Z"
    lap_l_d = (
        f"{move(cx - s.neck_hw - 3.5, ny)} "
        f"{line(cx - 21.5, ny + 20.0)} {line(cx - 15.0, ny + 22.0)} "
        f"{line(cx - 20.0, ny + 28.0)} {line(cx - 1.5, v_bot_y + 2.0)} "
        f"{line(cx - 12.0, ny + 2.0)} Z"
    )
    lap_r_d = (
        f"{move(cx + s.neck_hw + 3.5, ny)} "
        f"{line(cx + 21.5, ny + 20.0)} {line(cx + 15.0, ny + 22.0)} "
        f"{line(cx + 20.0, ny + 28.0)} {line(cx + 1.5, v_bot_y + 2.0)} "
        f"{line(cx + 12.0, ny + 2.0)} Z"
    )
    # Center overlap placket strip + crisp tonal seam bar
    placket_d = rounded_rect_d(cx - 2.5, v_bot_y - 2.0, 12.0, hem_y - v_bot_y + 6.0, 2.0)
    placket_edge = rounded_rect_d(cx + 8.6, v_bot_y - 1.0, 1.8, hem_y - v_bot_y + 4.5, 0.9)
    # Bottom hem cast shadow band
    hem_sh_d = f"{move(cx - hh + 2.0, hem_y - 3.5)} {quad(cx, hem_y + 2.5, cx + hh - 2.0, hem_y - 3.5)} {line(cx + hh - 4.0, hem_y + 4.0)} {quad(cx, hem_y + 8.0, cx - hh + 4.0, hem_y + 4.0)} Z"

    # Pockets (flap + shadow lip)
    pkt_y = max(v_bot_y + 16.0, s.waist_y + 8.0)
    pkt_w = max(13.0, min(19.0, hh * 0.44))
    pkt_ox = max(10.5, hh * 0.36)

    prims: list[Prim] = [
        # Tailored sleeves behind coat chest seam for crisp silhouette
        *_sleeve_pair(s, wool_hi, wool_mid, wool_lo, wool_dk, extra_w=3.0, length_ratio=0.80, cuff_h=6.5, cover_bird=False),
        Prim(d=coat_d, grad=lin_grad(cx - hh, ny, cx + hh, hem_y, wool_hi, wool_mid, wool_lo), bone_id="torso"),
        Prim(d=side_sh_d, fill=wool_dk, opacity=0.34, bone_id="torso"),
        Prim(d=sh_hi_d, fill=CREAM_HI, opacity=0.16, bone_id="torso"),
        Prim(d=hem_sh_d, fill=wool_dk, opacity=0.45, bone_id="torso"),
        Prim(d=collar_roll_d, fill=wool_dk, bone_id="torso"),
        # Cream inner knit V-front + chin cast shadow
        Prim(d=inner_d, grad=lin_grad(cx - 10, ny, cx + 10, v_bot_y, cream_hi, cream_lo), bone_id="torso"),
        Prim(d=chin_sh_d, fill="#3E2735", opacity=0.22, bone_id="torso"),
        # Overlap front placket & subtle edge shadow
        Prim(d=placket_d, fill=placket_mid, opacity=0.82, bone_id="torso"),
        Prim(d=placket_edge, fill=wool_dk, opacity=0.52, bone_id="torso"),
        # Under-lapel shadows + crisp notched lapels
        Prim(d=lap_l_sh, fill=wool_dk, opacity=0.36, bone_id="torso"),
        Prim(d=lap_r_sh, fill=wool_dk, opacity=0.36, bone_id="torso"),
        Prim(d=lap_l_d, grad=lin_grad(cx - 24, ny, cx - 2, v_bot_y, lapel_l, wool_mid), bone_id="torso"),
        Prim(d=lap_r_d, grad=lin_grad(cx + 2, ny, cx + 24, v_bot_y, lapel_r, wool_lo), bone_id="torso"),
        # Angled flap pockets with deep lip shadows
        Prim(d=rounded_rect_d(cx - pkt_ox - pkt_w, pkt_y + 4.0, pkt_w, 5.2, 2.0), fill=wool_dk, opacity=0.65, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - pkt_ox - pkt_w, pkt_y, pkt_w, 6.2, 2.2), fill=lapel_r, bone_id="torso"),
        Prim(d=rounded_rect_d(cx + pkt_ox, pkt_y + 4.0, pkt_w, 5.2, 2.0), fill=wool_dk, opacity=0.65, bone_id="torso"),
        Prim(d=rounded_rect_d(cx + pkt_ox, pkt_y, pkt_w, 6.2, 2.2), fill=wool_mid, bone_id="torso"),
    ]
    # Double-breasted horn buttons with top-left glint (compound path keeps count lean!)
    btn_d = " ".join(
        ellipse_d(bx, by, 3.0, 3.0)
        for bx in (cx - 7.5, cx + 5.5)
        for by in (v_bot_y + 9.0, v_bot_y + 26.0)
    )
    glint_d = " ".join(
        ellipse_d(bx - 0.9, by - 0.9, 1.1, 1.0)
        for bx in (cx - 7.5, cx + 5.5)
        for by in (v_bot_y + 9.0, v_bot_y + 26.0)
    )
    prims.append(Prim(d=btn_d, fill=horn_dk, bone_id="torso"))
    prims.append(Prim(d=glint_d, fill=horn_hi, bone_id="torso"))
    return SpeciesFit(paths=prims)


def _fit_cropped_bomber(s: SpeciesSpec) -> SpeciesFit:
    """#02 Cropped Bomber — puffed matte satin blouson, ribbed collar/cuffs/waist, brass zip & welt pockets."""
    cx = 128.0
    ny = s.neck_y
    sh = s.shoulder_hw + 5.2
    wh = max(s.waist_hw, s.hip_hw - 3.0) + 5.5
    hem_y = max(s.waist_y + 22.0, s.crotch_y - 2.0)
    if s.species_id == "corgi":
        hem_y = s.waist_y + 22.0
    elif s.species_id == "atlantic_puffin":
        hem_y = s.waist_y + 30.0  # Balanced crop over puffin's taller torso!
    elif s.species_id == "octopus":
        hem_y = s.waist_y + 24.0

    shell_hi, shell_mid, shell_lo = "#73585F", "#533E44", "#38282D"
    shell_dk = "#261B1F"
    rib_dk, rib_hi = "#2A1F24", "#44343B"
    brass_hi, brass_mid, brass_lo = "#ECC476", "#C48F40", "#7D5620"
    cream_hi, cream_lo = "#F7EFE3", "#DDD0BC"

    # Puffed blouson body ending snugly at ribbed waistband
    body_d = (
        f"{move(cx - s.neck_hw - 3.0, ny + 0.5)} "
        f"{cubic(cx - sh - 3.5, s.shoulder_y, cx - wh - 6.0, (s.shoulder_y + hem_y) * 0.54, cx - wh + 1.5, hem_y - 9.0)} "
        f"{quad(cx, hem_y - 3.5, cx + wh - 1.5, hem_y - 9.0)} "
        f"{cubic(cx + wh + 6.0, (s.shoulder_y + hem_y) * 0.54, cx + sh + 3.5, s.shoulder_y, cx + s.neck_hw + 3.0, ny + 0.5)} "
        f"{quad(cx, ny + 10.0, cx - s.neck_hw - 3.0, ny + 0.5)} Z"
    )
    # Right shadow drape crescent + left satin sheen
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
    # Ribbed baseball stand collar + soft chin shadow + cream tee peek
    collar_d = (
        f"{move(cx - s.neck_hw - 4.0, ny + 3.5)} "
        f"{quad(cx, ny + 14.5, cx + s.neck_hw + 4.0, ny + 3.5)} "
        f"{line(cx + s.neck_hw + 1.0, ny - 1.5)} "
        f"{quad(cx, ny + 8.0, cx - s.neck_hw - 1.0, ny - 1.5)} Z"
    )
    tee_d = f"{move(cx - 10.5, ny - 0.5)} {quad(cx, ny + 9.5, cx + 10.5, ny - 0.5)} Z"
    # Ribbed bottom waistband + compound rib ticks (0 strokes!)
    wb_d = (
        f"{move(cx - wh + 1.5, hem_y - 10.5)} {quad(cx, hem_y - 5.0, cx + wh - 1.5, hem_y - 10.5)} "
        f"{line(cx + wh - 3.5, hem_y + 1.0)} {quad(cx, hem_y + 6.5, cx - wh + 3.5, hem_y + 1.0)} Z"
    )
    wb_ribs = " ".join(
        rounded_rect_d(cx + wh * frac - 1.1, hem_y - 7.5 + 3.0 * (1.0 - frac * frac), 2.2, 8.2, 0.9)
        for frac in (-0.70, -0.46, -0.23, 0.23, 0.46, 0.70)
    )
    # Center wind-flap shadow + brass zipper track + teeth highlight + pull tab
    zip_y0 = ny + 9.0
    zip_h = hem_y - zip_y0 + 3.5
    zip_sh = rounded_rect_d(cx - 4.2, zip_y0, 8.4, zip_h, 2.0)
    zip_track = rounded_rect_d(cx - 1.9, zip_y0, 3.8, zip_h, 1.4)
    zip_teeth = " ".join(
        rounded_rect_d(cx - 1.2, zip_y0 + 3.5 + i * 7.2, 2.4, 2.2, 0.6)
        for i in range(max(4, int((zip_h - 6) // 7.2)))
    )
    slider_d = rounded_rect_d(cx - 3.2, zip_y0 + 5.0, 6.4, 6.2, 1.5)
    pull_d = rounded_rect_d(cx - 1.4, zip_y0 + 10.2, 2.8, 7.6, 1.2)
    # Angled welt slash pockets (left + right)
    py = hem_y - 26.0
    px_o = max(12.0, wh * 0.44)
    pkt_l = f"{move(cx - px_o - 8.5, py)} {line(cx - px_o + 1.0, py + 12.5)} {line(cx - px_o - 2.2, py + 14.2)} {line(cx - px_o - 11.4, py + 1.8)} Z"
    pkt_l_hi = f"{move(cx - px_o - 11.8, py + 1.5)} {line(cx - px_o - 2.6, py + 14.0)} {line(cx - px_o - 4.6, py + 14.8)} {line(cx - px_o - 13.6, py + 2.4)} Z"
    pkt_r = f"{move(cx + px_o + 8.5, py)} {line(cx + px_o - 1.0, py + 12.5)} {line(cx + px_o + 2.2, py + 14.2)} {line(cx + px_o + 11.4, py + 1.8)} Z"
    pkt_r_hi = f"{move(cx + px_o + 11.8, py + 1.5)} {line(cx + px_o + 2.6, py + 14.0)} {line(cx + px_o + 4.6, py + 14.8)} {line(cx + px_o + 13.6, py + 2.4)} Z"
    # Soft hem puff shadow onto waistband
    puff_sh = f"{move(cx - wh + 2.5, hem_y - 12.0)} {quad(cx, hem_y - 6.0, cx + wh - 2.5, hem_y - 12.0)} {line(cx + wh - 1.5, hem_y - 9.0)} {quad(cx, hem_y - 4.0, cx - wh + 1.5, hem_y - 9.0)} Z"
    # Sleeve utility pocket on left upper arm (iconic MA-1 detail!)
    sl_bid = "arm_l"
    ux = cx - s.shoulder_hw - (8.5 if s.species_id in _V4_IDS else 9.0)
    uy = s.shoulder_y + 14.0

    prims: list[Prim] = [
        *_sleeve_pair(s, shell_hi, shell_mid, shell_lo, rib_dk, extra_w=3.2, length_ratio=0.79, cuff_h=7.2, cover_bird=False),
        Prim(d=rounded_rect_d(ux - 4.8, uy, 9.6, 12.5, 2.2), fill=shell_lo, bone_id=sl_bid),
        Prim(d=rounded_rect_d(ux - 3.2, uy + 2.0, 2.2, 8.5, 0.9), fill=brass_mid, bone_id=sl_bid),
        Prim(d=body_d, grad=lin_grad(cx - wh, ny, cx + wh, hem_y, shell_hi, shell_mid, shell_lo), bone_id="torso"),
        Prim(d=side_sh, fill=shell_dk, opacity=0.35, bone_id="torso"),
        Prim(d=satin_hi, fill=CREAM_HI, opacity=0.16, bone_id="torso"),
        Prim(d=tee_d, grad=lin_grad(cx - 10, ny, cx + 10, ny + 9, cream_hi, cream_lo), bone_id="torso"),
        Prim(d=collar_d, grad=lin_grad(cx - s.neck_hw, ny, cx + s.neck_hw, ny + 14, rib_hi, rib_dk), bone_id="torso"),
        Prim(d=puff_sh, fill=shell_dk, opacity=0.45, bone_id="torso"),
        Prim(d=wb_d, grad=lin_grad(cx - wh, hem_y - 10, cx + wh, hem_y + 6, rib_hi, rib_dk), bone_id="torso"),
        Prim(d=wb_ribs, fill=shell_dk, opacity=0.55, bone_id="torso"),
        Prim(d=zip_sh, fill=shell_dk, opacity=0.52, bone_id="torso"),
        Prim(d=zip_track, grad=lin_grad(cx - 2, zip_y0, cx + 2, hem_y, brass_hi, brass_mid, brass_lo), bone_id="torso"),
        Prim(d=zip_teeth, fill=brass_hi, opacity=0.72, bone_id="torso"),
        Prim(d=slider_d, fill=brass_lo, bone_id="torso"),
        Prim(d=pull_d, fill=brass_hi, bone_id="torso"),
        Prim(d=pkt_l, fill=shell_dk, opacity=0.78, bone_id="torso"),
        Prim(d=pkt_l_hi, fill=shell_hi, opacity=0.72, bone_id="torso"),
        Prim(d=pkt_r, fill=shell_dk, opacity=0.78, bone_id="torso"),
        Prim(d=pkt_r_hi, fill=shell_mid, opacity=0.80, bone_id="torso"),
    ]
    return SpeciesFit(paths=prims)


def _fit_turtleneck_blazer(s: SpeciesSpec) -> SpeciesFit:
    """#03 Turtleneck & Blazer — structured plum wool blazer, rolled cream knit turtleneck & pocket square."""
    cx = 128.0
    ny = s.neck_y
    sh = s.shoulder_hw + 5.2
    wh = max(s.waist_hw, s.hip_hw - 3.0) + 3.0
    hh = s.hip_hw + (6.8 if s.species_id in _V4_IDS else 5.2)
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
    tn_chest = (
        f"{move(cx - 13.0, ny + 2.0)} {line(cx + 13.0, ny + 2.0)} "
        f"{quad(cx + 7.5, v_bot_y - 14.0, cx, v_bot_y)} "
        f"{quad(cx - 7.5, v_bot_y - 14.0, cx - 13.0, ny + 2.0)} Z"
    )
    tn_collar = (
        f"{move(cx - 15.0, ny - 2.0)} {quad(cx, ny + 3.5, cx + 15.0, ny - 2.0)} "
        f"{line(cx + 14.0, ny + 12.0)} {quad(cx, ny + 17.5, cx - 14.0, ny + 12.0)} Z"
    )
    tn_ribs = " ".join(
        rounded_rect_d(cx + ox - 0.9, ny + 3.2, 1.8, 9.6, 0.8)
        for ox in (-9.5, -5.0, 0.0, 5.0, 9.5)
    )
    tn_roll_sh = f"{move(cx - 14.0, ny + 12.0)} {quad(cx, ny + 18.2, cx + 14.0, ny + 12.0)} {line(cx + 12.8, ny + 15.6)} {quad(cx, ny + 21.0, cx - 12.8, ny + 15.6)} Z"
    chin_sh = f"{move(cx - 14.5, ny - 1.8)} {quad(cx, ny + 7.5, cx + 14.5, ny - 1.8)} Z"
    lap_l_sh = f"{move(cx - s.neck_hw - 4.0, ny + 2.0)} {line(cx - 22.5, ny + 26.0)} {line(cx - 14.0, ny + 30.0)} {line(cx - 2.0, v_bot_y + 6.0)} {line(cx - 1.0, v_bot_y)} {line(cx - 13.5, ny + 12.0)} Z"
    lap_r_sh = f"{move(cx + s.neck_hw + 4.0, ny + 2.0)} {line(cx + 22.5, ny + 26.0)} {line(cx + 14.0, ny + 30.0)} {line(cx + 2.0, v_bot_y + 6.0)} {line(cx + 1.0, v_bot_y)} {line(cx + 13.5, ny + 12.0)} Z"
    lap_l = (
        f"{move(cx - s.neck_hw - 3.5, ny)} {line(cx - 22.0, ny + 19.0)} {line(cx - 15.5, ny + 21.5)} "
        f"{line(cx - 20.5, ny + 26.5)} {line(cx - 1.5, v_bot_y + 1.5)} {line(cx - 12.5, ny + 2.5)} Z"
    )
    lap_r = (
        f"{move(cx + s.neck_hw + 3.5, ny)} {line(cx + 22.0, ny + 19.0)} {line(cx + 15.5, ny + 21.5)} "
        f"{line(cx + 20.5, ny + 26.5)} {line(cx + 1.5, v_bot_y + 1.5)} {line(cx + 12.5, ny + 2.5)} Z"
    )
    seam_d = rounded_rect_d(cx - 1.0, v_bot_y, 2.0, hem_y - v_bot_y - 3.5, 1.0)
    cw_x, cw_y = cx + max(14.5, hh * 0.40), ny + 37.5
    psq_d = f"{move(cw_x + 1.8, cw_y + 1.0)} {line(cw_x + 4.4, cw_y - 5.2)} {line(cw_x + 8.0, cw_y - 1.8)} {line(cw_x + 10.2, cw_y - 4.8)} {line(cw_x + 12.4, cw_y + 1.0)} Z"
    py = max(v_bot_y + 11.0, s.waist_y + 8.0)
    pw = max(12.5, min(18.0, hh * 0.42))
    pox = max(10.0, hh * 0.34)
    btns_d = f"{ellipse_d(cx - 1.2, v_bot_y + 7.5, 2.9, 2.9)} {ellipse_d(cx - 1.2, v_bot_y + 21.5, 2.9, 2.9)}"
    btn_hi = f"{ellipse_d(cx - 2.1, v_bot_y + 6.6, 1.0, 1.0)} {ellipse_d(cx - 2.1, v_bot_y + 20.6, 1.0, 1.0)}"
    return SpeciesFit(paths=[
        *_sleeve_pair(s, plum_hi, plum_mid, plum_lo, plum_dk, extra_w=3.0, length_ratio=0.79, cuff_h=6.2, cover_bird=False),
        Prim(d=body_d, grad=lin_grad(cx - hh, ny, cx + hh, hem_y, plum_hi, plum_mid, plum_lo), bone_id="torso"),
        Prim(d=side_sh, fill=plum_dk, opacity=0.34, bone_id="torso"),
        Prim(d=sh_hi, fill=CREAM_HI, opacity=0.14, bone_id="torso"),
        Prim(d=tn_chest, grad=lin_grad(cx - 11, ny, cx + 11, v_bot_y, cream_hi, cream_mid, cream_lo), bone_id="torso"),
        Prim(d=tn_roll_sh, fill=rib_sh, opacity=0.52, bone_id="torso"),
        Prim(d=tn_collar, grad=lin_grad(cx - 14, ny, cx + 14, ny + 16, cream_hi, cream_lo), bone_id="torso"),
        Prim(d=tn_ribs, fill=rib_sh, opacity=0.45, bone_id="torso"),
        Prim(d=chin_sh, fill="#3E2735", opacity=0.16, bone_id="torso"),
        Prim(d=seam_d, fill=plum_dk, opacity=0.52, bone_id="torso"),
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


def _v4_grounded_foot_prims(s: SpeciesSpec) -> list[Prim]:
    """Zero-stroke grounded feet/shoes under trousers for v4 species (since v4 `bottoms` owns feet!)."""
    cx = 128.0
    sid = s.species_id
    out: list[Prim] = []
    if sid == "octopus":
        for side in (-1, 1):
            lx = cx + side * 16.0
            out.append(Prim(d=f"{move(lx - 10, 292)} {cubic(lx - 12, 304, lx - 10, 314, lx, 317)} {cubic(lx + 10, 314, lx + 12, 304, lx + 10, 292)} Z", fill=s.fur_primary, bone_id="leg_l" if side < 0 else "leg_r"))
            out.append(Prim(d=ellipse_d(lx, 314, 12.2, 5.2), fill="#E8B8AC", bone_id="leg_l" if side < 0 else "leg_r"))
        return out
    if sid in ("atlantic_puffin", "flamingo", "kingfisher"):
        pcol = s.paw_color or "#D97E44"
        for side in (-1, 1):
            lx = cx + side * s.leg_dx
            bid = "leg_l" if side < 0 else "leg_r"
            out.append(Prim(d=rounded_rect_d(lx - 4.5, 302, 9.0, 11.5, 3.5), fill=shift_hex(pcol, -0.10), bone_id=bid))
            out.append(Prim(d=ellipse_d(lx, 314.0, 13.5, 5.8), fill=pcol, bone_id=bid))
        return out
    # Clean zero-stroke minimalist sneaker grounded at y=318 matching species accent!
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


def _fit_wide_trousers(s: SpeciesSpec) -> SpeciesFit:
    """#04 Wide Trousers — pleated wide-leg charcoal wool trousers with belt, pressed creases & cuffs."""
    if s.species_id in ("emperor_penguin", "tree_frog"):
        return SpeciesFit(hidden=True)
    cx = 128.0
    hip_w = s.hip_hw - 0.5
    wy = s.waist_y - 2.0
    crotch_y = s.crotch_y + 4.0
    hem_y = 296.0 if s.species_id == "octopus" else (306.5 if s.species_id in _V4_IDS else s.ankle_y + 4.0)

    wool_hi, wool_mid, wool_lo = "#555368", "#3F3D50", "#2B2938"
    wool_dk = "#1F1D29"
    crease_hi = "#706D86"
    belt_col, buckle_col = "#6E4332", "#E3BA6F"

    pelvis_d = rounded_rect_d(cx - hip_w, wy, hip_w * 2, max(24.0, crotch_y - wy + 6.0), 7.5)
    belt_d = rounded_rect_d(cx - hip_w - 0.5, wy, (hip_w + 0.5) * 2, 7.5, 2.8)
    loops_d = " ".join(rounded_rect_d(cx + ox - 1.5, wy - 0.6, 3.0, 8.8, 1.0) for ox in (-hip_w * 0.55, hip_w * 0.55))
    buckle_d = rounded_rect_d(cx - 5.2, wy + 0.4, 10.4, 6.8, 1.6)
    buckle_in = rounded_rect_d(cx - 3.0, wy + 2.0, 6.0, 3.6, 0.9)
    fly_d = rounded_rect_d(cx - 1.1, wy + 8.0, 2.2, max(10.0, crotch_y - wy - 4.0), 1.0)

    prims: list[Prim] = []
    if s.species_id in _V4_IDS:
        prims.extend(_v4_grounded_foot_prims(s))
    prims.extend([
        Prim(d=pelvis_d, grad=lin_grad(cx - hip_w, wy, cx + hip_w, crotch_y + 6, wool_hi, wool_mid, wool_lo), bone_id="hips"),
        Prim(d=belt_d, fill=belt_col, bone_id="hips"),
        Prim(d=loops_d, fill="#4E2E22", bone_id="hips"),
        Prim(d=buckle_d, fill=buckle_col, bone_id="hips"),
        Prim(d=buckle_in, fill=belt_col, bone_id="hips"),
        Prim(d=fly_d, fill=wool_dk, opacity=0.55, bone_id="hips"),
    ])
    top_y = s.leg_top_y - 4.0
    hw_t = max(12.2, min(16.8, s.leg_dx - 0.2)) if s.species_id in _V4_IDS else min(s.leg_dx - 0.6, s.leg_w_top + 3.2)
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
        # Soft vertical pressed front crease highlight (lineless!)
        cr_x = lx + flare * 0.45 - 1.5
        crease_d = (
            f"{move(cr_x - 2.6, top_y + 6.0)} {line(cr_x + 2.4, top_y + 6.0)} "
            f"{line(cr_x + 1.8 + flare * 0.4, hem_y - 9.0)} {line(cr_x - 2.0 + flare * 0.4, hem_y - 9.0)} Z"
        )
        # Deep inseam inner-shadow strip separating legs cleanly
        in_x = lx - side * (hw_t - 1.6)
        inseam_d = (
            f"{move(in_x - side * 2.2, top_y + 4.0)} {line(in_x + side * 2.2, top_y + 4.0)} "
            f"{line(in_x + side * 1.6 + flare, hem_y - 7.0)} {line(in_x - side * 2.0 + flare, hem_y - 7.0)} Z"
        )
        # Turned-up tailored trouser cuff + underside shadow lip
        cx_b = lx + flare
        cuff_sh = rounded_rect_d(cx_b - hw_b - 0.2, hem_y - 9.5, (hw_b + 0.2) * 2, 3.0, 1.2)
        cuff_d = rounded_rect_d(cx_b - hw_b - 0.6, hem_y - 7.2, (hw_b + 0.6) * 2, 7.6, 2.2)
        g_hi = shift_hex(wool_hi, -0.05) if side < 0 else wool_hi
        prims.extend([
            Prim(d=leg_d, grad=lin_grad(lx - hw_b, top_y, lx + hw_b, hem_y, g_hi, wool_mid, wool_lo), bone_id=bid),
            Prim(d=crease_d, fill=crease_hi, opacity=0.18, bone_id=bid),
            Prim(d=inseam_d, fill=wool_dk, opacity=0.38, bone_id=bid),
            Prim(d=cuff_sh, fill=wool_dk, opacity=0.48, bone_id=bid),
            Prim(d=cuff_d, grad=lin_grad(cx_b - hw_b, hem_y - 7, cx_b + hw_b, hem_y, wool_mid, wool_dk), bone_id=bid),
        ])
    return SpeciesFit(paths=prims)


def _chunky_shoe_front(cx: float, sole_y: float, rx: float, h: float, bone_id: str, dim: bool = False) -> list[Prim]:
    """Lineless v6.1 chunky retro platform sneaker (0 strokes — filled lugs, pods & laces!)."""
    up_hi, up_mid, up_lo = ("#EDE5D7", "#D9CEBC", "#BFB29F") if dim else ("#F9F4EA", "#EAE0CE", "#D1C5B2")
    suede_hi, suede_lo = ("#BC654D", "#924231") if dim else ("#D4775C", "#AA503C")
    mid_hi, mid_lo = ("#F2E9DB", "#D4C7B4") if dim else ("#FFFBF4", "#E2D6C5")
    lug_col = "#36222E" if dim else "#452D3B"
    pod_col = "#A84E3A" if dim else "#C9674E"
    lace_col = "#F5ECE0" if dim else "#FFFDF9"

    y_mid = sole_y - h * 0.36
    y_out = sole_y - 3.6
    y_top = sole_y - h
    # 1. Lugged rubber outsole + chunky base
    out_d = (
        f"{move(cx - rx - 1.2, y_out)} {line(cx + rx + 1.2, y_out)} "
        f"{cubic(cx + rx + 1.5, sole_y - 0.4, cx + rx - 1.0, sole_y + 0.6, cx + rx - 3.4, sole_y + 0.6)} "
        f"{line(cx - rx + 3.4, sole_y + 0.6)} "
        f"{cubic(cx - rx + 1.0, sole_y + 0.6, cx - rx - 1.5, sole_y - 0.4, cx - rx - 1.2, y_out)} Z"
    )
    # 2. Stacked sculpted EVA midsole
    mid_d = (
        f"{move(cx - rx - 1.0, y_mid - 1.2)} {quad(cx, y_mid + 0.6, cx + rx + 1.0, y_mid - 1.2)} "
        f"{line(cx + rx + 1.4, y_out + 0.6)} {quad(cx, sole_y - 2.2, cx - rx - 1.4, y_out + 0.6)} Z"
    )
    # 3. Terracotta midsole accent stabilizer pods (2 crisp recessed outer cushioning pods!)
    pw = rx * 0.42
    pod_d = (
        f"{rounded_rect_d(cx - rx + 1.8, y_mid + 0.7, pw, 2.6, 1.2)} "
        f"{rounded_rect_d(cx + rx - 1.8 - pw, y_mid + 0.7, pw, 2.6, 1.2)}"
    )
    # 4. Rounded retro mesh/leather upper dome
    up_d = (
        f"{move(cx - rx - 0.2, y_mid - 0.5)} "
        f"{cubic(cx - rx - 1.0, sole_y - h * 0.78, cx - rx * 0.66, y_top, cx, y_top)} "
        f"{cubic(cx + rx * 0.66, y_top, cx + rx + 1.0, sole_y - h * 0.78, cx + rx + 0.2, y_mid - 0.5)} Z"
    )
    # 5. Terracotta suede toe mudguard crescent
    mg_d = (
        f"{move(cx - rx + 0.2, y_mid - 0.5)} "
        f"{cubic(cx - rx * 0.88, y_mid - h * 0.40, cx + rx * 0.88, y_mid - h * 0.40, cx + rx - 0.2, y_mid - 0.5)} Z"
    )
    # 6. Padded collar tongue peek + recessed lace throat placket + top-left toe sheen + 2 sculpted lace bars
    tongue_d = rounded_rect_d(cx - rx * 0.34, y_top - 2.4, rx * 0.68, 5.2, 2.2)
    throat_d = (
        f"{move(cx - rx * 0.38, y_top + 1.0)} {line(cx + rx * 0.38, y_top + 1.0)} "
        f"{line(cx + rx * 0.44, y_mid - h * 0.24)} {line(cx - rx * 0.44, y_mid - h * 0.24)} Z"
    )
    hi_d = (
        f"{move(cx - rx * 0.66, y_mid - h * 0.28)} "
        f"{cubic(cx - rx * 0.56, y_top + 2.0, cx - rx * 0.30, y_top + 1.6, cx - rx * 0.16, y_top + 3.0)} "
        f"{cubic(cx - rx * 0.28, y_top + 4.2, cx - rx * 0.50, y_top + 4.6, cx - rx * 0.66, y_mid - h * 0.28)} Z"
    )
    laces_d = (
        f"{rounded_rect_d(cx - rx * 0.36, y_top + 2.4, rx * 0.72, 1.9, 0.9)} "
        f"{rounded_rect_d(cx - rx * 0.40, y_top + 5.2, rx * 0.80, 1.9, 0.9)}"
    )
    return [
        Prim(d=out_d, fill=lug_col, bone_id=bone_id),
        Prim(d=mid_d, grad=lin_grad(cx - rx, y_mid, cx + rx, sole_y, mid_hi, mid_lo), bone_id=bone_id),
        Prim(d=pod_d, fill=pod_col, bone_id=bone_id),
        Prim(d=tongue_d, fill=suede_lo, bone_id=bone_id),
        Prim(d=up_d, grad=lin_grad(cx - rx, y_top, cx + rx, y_mid, up_hi, up_mid, up_lo), bone_id=bone_id),
        Prim(d=throat_d, fill="#BFB39E" if not dim else "#ABA08C", opacity=0.72, bone_id=bone_id),
        Prim(d=mg_d, grad=lin_grad(cx - rx, y_mid - h * 0.36, cx + rx, y_mid, suede_hi, suede_lo), bone_id=bone_id),
        Prim(d=hi_d, fill=CREAM_HI, opacity=0.34, bone_id=bone_id),
        Prim(d=laces_d, fill=lace_col, bone_id=bone_id),
    ]


def _fit_chunky_sneakers(s: SpeciesSpec) -> SpeciesFit:
    """#05 Chunky Sneakers — zero-stroke retro platform sneakers fitted cleanly to every species' stance."""
    if s.species_id in ("emperor_penguin", "tree_frog"):
        return SpeciesFit(hidden=True)
    cx = 128.0
    dx = s.leg_dx + (0.5 if s.species_id in _V4_IDS else 1.5)
    rx = max(13.8, min(16.8, s.foot_rx * 0.94))
    h = 15.8 if s.species_id in _V4_IDS else 15.2
    if s.species_id in ("atlantic_puffin", "flamingo", "kingfisher"):
        rx = max(14.8, rx)  # Completely wrap bird webbed toes!
    elif s.species_id == "octopus":
        rx = 14.5  # Grounded over rounded tentacle pads!
        h = 16.0
    b_l = "leg_l" if s.species_id in _V4_IDS else "foot_l"
    b_r = "leg_r" if s.species_id in _V4_IDS else "foot_r"
    prims = [
        *_chunky_shoe_front(cx - dx, 318.0, rx, h, b_l, dim=True),
        *_chunky_shoe_front(cx + dx, 318.0, rx, h, b_r, dim=False),
    ]
    return SpeciesFit(paths=prims)


def _fit_bucket_hat(s: SpeciesSpec) -> SpeciesFit:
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

    hi, mid, lo = "#6E9A8A", "#4D7A6C", "#35584D"
    dk = "#223932"
    stitch = "#8AB3A4"

    cast_d = (
        f"{move(cx - brim_w + 5.0, brim_y + 4.0)} "
        f"{quad(cx, brim_y - 2.0, cx + brim_w - 5.0, brim_y + 4.0)} "
        f"{quad(cx, brim_y + 3.0, cx - brim_w + 5.0, brim_y + 4.0)} Z"
    )
    under_d = (
        f"{move(cx - brim_w + 1.0, brim_y + 3.4)} {quad(cx, brim_y - 5.5, cx + brim_w - 1.0, brim_y + 3.4)} "
        f"{quad(cx, brim_y + 5.8, cx - brim_w + 1.0, brim_y + 3.4)} Z"
    )
    crown_d = (
        f"{move(cx - cw_b, brim_y - 1.5)} "
        f"{cubic(cx - cw_b + 1.5, top_y + crown_h * 0.35, cx - cw_t - 1.0, top_y + 3.0, cx - cw_t, top_y + 1.5)} "
        f"{quad(cx, top_y - 3.8, cx + cw_t, top_y + 1.5)} "
        f"{cubic(cx + cw_t + 1.0, top_y + 3.0, cx + cw_b - 1.5, top_y + crown_h * 0.35, cx + cw_b, brim_y - 1.5)} "
        f"{quad(cx, brim_y - 7.0, cx - cw_b, brim_y - 1.5)} Z"
    )
    top_oval = ellipse_d(cx - cw_t * 0.14, top_y + 0.8, cw_t * 0.82, 3.6 if is_frog else 4.8)
    cr_sh = (
        f"{move(cx + cw_t * 0.35, top_y + 2.0)} {line(cx + cw_t, top_y + 1.5)} "
        f"{cubic(cx + cw_b - 1.0, top_y + crown_h * 0.4, cx + cw_b, brim_y - 4.0, cx + cw_b, brim_y - 1.5)} "
        f"{quad(cx + cw_b * 0.52, brim_y - 5.2, cx + cw_b * 0.42, brim_y - 5.5)} Z"
    )
    band_d = (
        f"{move(cx - cw_b - 0.5, brim_y - 2.0)} {quad(cx, brim_y - 8.2, cx + cw_b + 0.5, brim_y - 2.0)} "
        f"{line(cx + cw_b + 1.2, brim_y + 0.8)} {quad(cx, brim_y - 4.8, cx - cw_b - 1.2, brim_y + 0.8)} Z"
    )
    brim_d = (
        f"{move(cx - cw_b, brim_y - 2.2)} {quad(cx, brim_y - 8.0, cx + cw_b, brim_y - 2.2)} "
        f"{cubic(cx + cw_b + 7.0, brim_y + 0.0, cx + brim_w + 1.5, brim_y + 3.0, cx + brim_w, brim_y + 4.8)} "
        f"{quad(cx, brim_y - 2.0, cx - brim_w, brim_y + 4.8)} "
        f"{cubic(cx - brim_w - 1.5, brim_y + 3.0, cx - cw_b - 7.0, brim_y + 0.0, cx - cw_b, brim_y - 2.2)} Z"
    )
    st1_d = (
        f"{move(cx - brim_w + 4.0, brim_y + 1.6)} {quad(cx, brim_y - 4.6, cx + brim_w - 4.0, brim_y + 1.6)} "
        f"{line(cx + brim_w - 3.6, brim_y + 2.6)} {quad(cx, brim_y - 3.4, cx - brim_w + 3.6, brim_y + 2.6)} Z"
    )
    st2_d = (
        f"{move(cx - brim_w + 8.0, brim_y - 0.8)} {quad(cx, brim_y - 6.6, cx + brim_w - 8.0, brim_y - 0.8)} "
        f"{line(cx + brim_w - 7.6, brim_y + 0.1)} {quad(cx, brim_y - 5.5, cx - brim_w + 7.6, brim_y + 0.1)} Z"
    )
    # Subtle brass-ringed side vent grommets (angled high on outer crown so they never read like eyes!)
    gx = cx - cw_b * 0.62
    gy = brim_y - crown_h * 0.44
    eye_ring = f"{ellipse_d(gx, gy, 2.3, 2.3)} {ellipse_d(gx + 6.4, gy - 1.2, 2.1, 2.1)}"
    eye_d = f"{ellipse_d(gx, gy, 1.3, 1.3)} {ellipse_d(gx + 6.4, gy - 1.2, 1.2, 1.2)}"
    tag_d = rounded_rect_d(cx + cw_b * 0.28, brim_y - 9.8, 9.5, 4.8, 1.4)
    return SpeciesFit(
        z_offset=3,
        paths=[
            Prim(d=cast_d, fill="#2E1C28", opacity=0.18),
            Prim(d=under_d, fill=dk, opacity=0.84),
            Prim(d=crown_d, grad=lin_grad(cx - cw_b, top_y, cx + cw_b, brim_y, hi, mid, lo)),
            Prim(d=top_oval, fill=stitch, opacity=0.24),
            Prim(d=cr_sh, fill=dk, opacity=0.30),
            Prim(d=band_d, fill=dk, opacity=0.45),
            Prim(d=brim_d, grad=lin_grad(cx - brim_w, brim_y - 7, cx + brim_w, brim_y + 5, hi, mid, lo)),
            Prim(d=st1_d, fill=stitch, opacity=0.36),
            Prim(d=st2_d, fill=stitch, opacity=0.28),
            Prim(d=eye_ring, fill="#BFA878", opacity=0.72),
            Prim(d=eye_d, fill=dk),
            Prim(d=tag_d, fill="#C9674E"),
            Prim(d=rounded_rect_d(cx + cw_b * 0.28 + 1.6, brim_y - 8.5, 6.3, 2.2, 0.8), fill=CREAM_HI, opacity=0.78),
        ],
    )


def _fit_crossbody_messenger(s: SpeciesSpec) -> SpeciesFit:
    """#07 Crossbody Messenger — cognac saddle-leather satchel, curved woven strap & brass hardware (0 strokes!)."""
    cx = 128.0
    sh = s.shoulder_hw
    ny = s.neck_y
    bx = cx + max(13.0, s.hip_hw - 16.0)
    by = max(s.waist_y + 6.0, s.shoulder_y + 46.0)
    bw, bh = 32.0, 26.0
    if s.species_id in ("fennec_fox", "raven", "kingfisher"):
        bw, bh = 28.0, 23.0

    # Anchors for curved woven crossbody strap hugging collar-to-hip S-curve cleanly
    sx0, sy0 = cx - max(14.0, min(s.neck_hw + 1.0, sh * 0.54)), ny + 1.5
    mx, my = cx + 1.0, (sy0 + by) * 0.52 + 3.0
    sx1, sy1 = bx + 3.6, by + 2.2
    sw = 4.0  # Half-width of strap ribbon

    def strap_ribbon(dx_off: float, dy_off: float, hw: float) -> str:
        x0, y0 = sx0 + dx_off, sy0 + dy_off
        xm, ym = mx + dx_off, my + dy_off
        x1, y1 = sx1 + dx_off, sy1 + dy_off
        # Approximate perpendicular normal of diagonal (~45 deg)
        nx, ny_n = hw * 0.68, -hw * 0.73
        return (
            f"{move(x0 + nx, y0 + ny_n)} {quad(xm + nx, ym + ny_n, x1 + nx, y1 + ny_n)} "
            f"{line(x1 - nx, y1 - ny_n)} {quad(xm - nx, ym - ny_n, x0 - nx, y0 - ny_n)} Z"
        )

    cog_hi, cog_mid, cog_lo = "#B47452", "#8E5538", "#613622"
    flap_hi, flap_lo = "#BE7E5A", "#92573A"
    dk = "#3B2014"
    strap_hi, strap_lo = "#6E4634", "#4E3022"
    brass_hi, brass_mid, brass_dk = "#ECC476", "#C48F40", "#734F1E"

    # Bag body (front panel + darker depth gusset on right/bottom)
    gusset_d = rounded_rect_d(bx + 2.0, by + 1.5, bw, bh, 6.0)
    body_d = rounded_rect_d(bx, by, bw - 2.0, bh - 1.0, 5.5)
    # Deep cast shadow under overhanging flap
    flap_sh = (
        f"{move(bx, by + 11.0)} {line(bx + bw - 2.0, by + 11.0)} "
        f"{line(bx + bw - 2.0, by + 15.8)} {quad(bx + (bw - 2.0) * 0.5, by + 19.2, bx, by + 15.8)} Z"
    )
    # Curved overhanging saddle-leather messenger flap
    flap_d = (
        f"{move(bx - 1.0, by + 5.0)} {cubic(bx - 1.0, by - 1.0, bx + 4.0, by - 1.5, bx + 7.0, by - 1.5)} "
        f"{line(bx + bw - 7.0, by - 1.5)} {cubic(bx + bw - 4.0, by - 1.5, bx + bw - 1.0, by - 1.0, bx + bw - 1.0, by + 5.0)} "
        f"{line(bx + bw - 1.0, by + 11.5)} {quad(bx + (bw - 2.0) * 0.5, by + 16.5, bx - 1.0, by + 11.5)} Z"
    )
    flap_hi_d = (
        f"{move(bx + 2.0, by + 2.2)} {quad(bx + bw * 0.45, by - 0.4, bx + bw - 5.0, by + 2.2)} "
        f"{quad(bx + bw * 0.45, by + 3.6, bx + 2.0, by + 2.2)} Z"
    )
    # Twin vertical buckle straps + brass roller buckles
    str_l = rounded_rect_d(bx + 5.5, by + 2.0, 4.2, 16.5, 1.4)
    str_r = rounded_rect_d(bx + bw - 11.7, by + 2.0, 4.2, 16.5, 1.4)
    bkl_l = rounded_rect_d(bx + 4.6, by + 11.8, 6.0, 5.2, 1.2)
    bkl_r = rounded_rect_d(bx + bw - 12.6, by + 11.8, 6.0, 5.2, 1.2)
    bkl_in = f"{rounded_rect_d(bx + 5.9, by + 13.0, 3.4, 2.8, 0.7)} {rounded_rect_d(bx + bw - 11.3, by + 13.0, 3.4, 2.8, 0.7)}"
    # Mid-chest brass strap adjuster slider
    adj_x = sx0 + (sx1 - sx0) * 0.34
    adj_y = sy0 + (sy1 - sy0) * 0.34 + 1.0
    adj_d = rounded_rect_d(adj_x - 4.5, adj_y - 3.6, 9.0, 7.2, 1.6)
    adj_in = rounded_rect_d(adj_x - 2.6, adj_y - 1.8, 5.2, 3.6, 0.8)
    # Side brass D-ring connecting strap cleanly to bag upper-left corner
    dring_d = ellipse_d(bx + 2.2, by + 2.0, 4.2, 3.2)
    dring_in = ellipse_d(bx + 2.2, by + 2.0, 2.0, 1.5)
    # Small embossed saddle seam / edge glint on lower front pocket
    pocket_lip = rounded_rect_d(bx + 4.0, by + 19.6, bw - 10.0, 1.8, 0.9)

    return SpeciesFit(paths=[
        Prim(d=strap_ribbon(1.5, 3.2, sw + 0.6), fill="#2A1812", opacity=0.22, bone_id="torso"),
        Prim(d=strap_ribbon(0.0, 0.0, sw), grad=lin_grad(sx0, sy0, sx1, sy1, strap_hi, strap_lo), bone_id="torso"),
        Prim(d=strap_ribbon(-0.8, -0.8, 1.0), fill="#9A6D54", opacity=0.45, bone_id="torso"),
        Prim(d=adj_d, grad=lin_grad(adj_x - 4, adj_y - 3, adj_x + 4, adj_y + 3, brass_hi, brass_dk), bone_id="torso"),
        Prim(d=adj_in, fill=strap_lo, bone_id="torso"),
        Prim(d=dring_d, fill=brass_mid, bone_id="torso"),
        Prim(d=dring_in, fill=strap_lo, bone_id="torso"),
        Prim(d=gusset_d, fill=dk, bone_id="torso"),
        Prim(d=body_d, grad=lin_grad(bx, by, bx + bw, by + bh, cog_hi, cog_mid, cog_lo), bone_id="torso"),
        Prim(d=pocket_lip, fill=cog_lo, opacity=0.65, bone_id="torso"),
        Prim(d=flap_sh, fill=dk, opacity=0.48, bone_id="torso"),
        Prim(d=flap_d, grad=lin_grad(bx, by, bx + bw, by + 16, flap_hi, flap_lo), bone_id="torso"),
        Prim(d=flap_hi_d, fill=CREAM_HI, opacity=0.20, bone_id="torso"),
        Prim(d=str_l, fill=strap_lo, bone_id="torso"),
        Prim(d=str_r, fill=strap_lo, bone_id="torso"),
        Prim(d=bkl_l, grad=lin_grad(bx + 4, by + 11, bx + 11, by + 17, brass_hi, brass_mid), bone_id="torso"),
        Prim(d=bkl_r, grad=lin_grad(bx + bw - 13, by + 11, bx + bw - 6, by + 17, brass_hi, brass_mid), bone_id="torso"),
        Prim(d=bkl_in, fill=strap_lo, bone_id="torso"),
    ])


def build_v4_biome_wardrobe() -> list[PartDef]:
    """28 biome-tagged rural, suburban, urban & cultural garments, headwear, glasses, shoes, and props."""
    parts: list[PartDef] = []
    cx = 128.0

    # --- RURAL ---
    parts.append(PartDef("fisherman_cable_knit", "Fisherman Cable Knit", "outfit_base", "torso", (128, 200), _rect_garment("#F7EFE2", "#EAE0CE", "#D4C6AF") + [
        Prim(d=f"{move(cx - 18, 168)} {line(cx - 18, 240)} {move(cx - 6, 168)} {line(cx - 6, 240)} {move(cx + 6, 168)} {line(cx + 6, 240)} {move(cx + 18, 168)} {line(cx + 18, 240)}", stroke="#C4B39A", sw=3.0, opacity=0.62),
    ], base_z=50, biome="rural"))
    parts.append(PartDef("waxed_rain_slicker", "Waxed Rain Slicker", "outfit_outer", "torso", (128, 205), _rect_garment("#DFAF4D", "#C89336", "#9E6E24", hem_y=264, hw=37) + [
        Prim(d=rounded_rect_d(cx - 3, 166, 6, 98, 2), fill="#7A541C"),
        Prim(d=rounded_rect_d(cx - 28, 214, 18, 12, 3), fill="#9E6E24"),
        Prim(d=rounded_rect_d(cx + 10, 214, 18, 12, 3), fill="#9E6E24"),
    ], base_z=54, biome="rural"))
    parts.append(PartDef("denim_overalls", "Denim Overalls", "outfit_base", "torso", (128, 210), _rect_garment("#5B7898", "#465E7D", "#334761", hem_y=252, hw=34) + [
        Prim(d=rounded_rect_d(cx - 18, 174, 36, 48, 6), fill="#526C8C"),
        Prim(d=ellipse_d(cx - 12, 180, 3.0, 3.0), fill="#DFAE62"),
        Prim(d=ellipse_d(cx + 12, 180, 3.0, 3.0), fill="#DFAE62"),
    ], base_z=50, biome="rural"))
    parts.append(PartDef("plaid_flannel", "Plaid Flannel", "outfit_base", "torso", (128, 200), _rect_garment("#C96254", "#9E4642", "#753132") + [
        Prim(d=rounded_rect_d(cx - 33, 182, 66, 6, 2), fill="#3E2735", opacity=0.35),
        Prim(d=rounded_rect_d(cx - 33, 210, 66, 6, 2), fill="#DFAE62", opacity=0.45),
        Prim(d=rounded_rect_d(cx - 18, 162, 6, 84, 2), fill="#3E2735", opacity=0.30),
        Prim(d=rounded_rect_d(cx + 12, 162, 6, 84, 2), fill="#3E2735", opacity=0.30),
    ], base_z=50, biome="rural"))
    parts.append(PartDef("straw_sunhat", "Straw Sunhat", "headwear", "headwear", (128, 72), [
        Prim(d=ellipse_d(cx, 72, 62, 12), grad=lin_grad(66, 64, 190, 80, "#F2DC9F", "#D9BA73")),
        Prim(d=f"{move(cx - 34, 72)} {cubic(cx - 32, 34, cx + 32, 34, cx + 34, 72)} Z", grad=lin_grad(94, 34, 162, 72, "#F6E2AE", "#D4B166")),
        Prim(d=rounded_rect_d(cx - 35, 62, 70, 8, 4), fill="#4D7A6C"),
    ], base_z=150, biome="rural"))
    parts.append(PartDef("rubber_wellies", "Rubber Wellies", "shoes", "hips", (128, 306), [
        Prim(d=rounded_rect_d(101, 286, 24, 26, 7), fill="#4D7A6C"),
        Prim(d=rounded_rect_d(131, 286, 24, 26, 7), fill="#4D7A6C"),
        *draw_shoe_front(113, 318, 13.5, 11.5, "#3E6659", sole_col="#DFAE62"),
        *draw_shoe_front(143, 318, 13.5, 11.5, "#3E6659", sole_col="#DFAE62"),
    ], base_z=39, biome="rural"))
    parts.append(PartDef("hiking_boots", "Hiking Boots", "shoes", "hips", (128, 306), [
        *draw_shoe_front(113, 318, 14.5, 15.0, "#7C4E38", sole_col="#3E2735", foxing_col="#DFAE62"),
        *draw_shoe_front(143, 318, 14.5, 15.0, "#7C4E38", sole_col="#3E2735", foxing_col="#DFAE62"),
    ], base_z=39, biome="rural"))

    # --- SUBURBAN ---
    parts.append(PartDef("cozy_cardigan", "Cozy Cardigan", "outfit_base", "torso", (128, 200), _rect_garment("#EAE0CF", "#D9CCB8", "#BFAEA0") + [
        Prim(d=f"{move(cx - 12, 156)} {line(cx, 198)} {line(cx + 12, 156)} Z", fill="#F9F4EA"),
        *[Prim(d=ellipse_d(cx, py, 2.8, 2.8), fill="#6E5348") for py in (204, 218, 232)],
    ], base_z=50, biome="suburban"))
    parts.append(PartDef("quilted_vest", "Quilted Vest", "outfit_outer", "torso", (128, 200), _rect_garment("#D67A5E", "#C26046", "#9E4634", hem_y=242, hw=35) + [
        Prim(d=f"{move(cx - 28, 178)} {line(cx + 28, 224)} {move(cx - 28, 224)} {line(cx + 28, 178)}", stroke="#8C392A", sw=1.6, opacity=0.35),
    ], base_z=54, biome="suburban"))
    parts.append(PartDef("linen_tunic", "Linen Tunic", "outfit_base", "torso", (128, 205), _rect_garment("#F2EBDE", "#E2D7C5", "#C8B8A2", hem_y=258, hw=36) + [
        Prim(d=rounded_rect_d(cx - 24, 216, 48, 5, 2.5), fill="#BFA88E"),
    ], base_z=50, biome="suburban"))
    parts.append(PartDef("breton_tee", "Breton Striped Tee", "outfit_base", "torso", (128, 200), _rect_garment("#F7F1E6", "#EAE2D3", "#CFC5B4", hem_y=244, hw=33) + [
        *[Prim(d=rounded_rect_d(cx - 31, sy, 62, 6, 2), fill="#47536A") for sy in (172, 190, 208, 226)],
    ], base_z=50, biome="suburban"))

    # --- URBAN ---
    overcoat_fits = {s.species_id: _fit_tailored_overcoat(s) for s in ALL_SPECIES}
    parts.append(PartDef("tailored_overcoat", "Tailored Overcoat", "outfit_outer", "torso", (128, 215), overcoat_fits["red_fox"].paths or [], base_z=54, biome="urban", species_fits=overcoat_fits))
    bomber_fits = {s.species_id: _fit_cropped_bomber(s) for s in ALL_SPECIES}
    parts.append(PartDef("cropped_bomber", "Cropped Bomber", "outfit_outer", "torso", (128, 196), bomber_fits["red_fox"].paths or [], base_z=54, biome="urban", species_fits=bomber_fits))
    blazer_fits = {s.species_id: _fit_turtleneck_blazer(s) for s in ALL_SPECIES}
    parts.append(PartDef("turtleneck_blazer", "Turtleneck & Blazer", "outfit_outer", "torso", (128, 205), blazer_fits["red_fox"].paths or [], base_z=54, biome="urban", species_fits=blazer_fits))
    trousers_fits = {s.species_id: _fit_wide_trousers(s) for s in ALL_SPECIES}
    parts.append(PartDef("wide_trousers", "Wide Trousers", "bottoms", "hips", (128, 274), trousers_fits["red_fox"].paths or [], base_z=38, biome="urban", species_fits=trousers_fits))
    sneaker_fits = {s.species_id: _fit_chunky_sneakers(s) for s in ALL_SPECIES}
    parts.append(PartDef("chunky_sneakers", "Chunky Sneakers", "shoes", "foot_l", (128, 308), sneaker_fits["red_fox"].paths or [], base_z=39, biome="urban", species_fits=sneaker_fits))
    bucket_fits = {s.species_id: _fit_bucket_hat(s) for s in ALL_SPECIES}
    parts.append(PartDef("bucket_hat", "Bucket Hat", "headwear", "headwear", (128, 72), bucket_fits["red_fox"].paths or [], base_z=150, biome="urban", species_fits=bucket_fits))
    messenger_fits = {s.species_id: _fit_crossbody_messenger(s) for s in ALL_SPECIES}
    parts.append(PartDef("crossbody_messenger", "Crossbody Messenger", "outfit_outer", "torso", (128, 210), messenger_fits["red_fox"].paths or [], base_z=56, biome="urban", species_fits=messenger_fits))

    # --- CULTURAL & PROPS ---
    parts.append(PartDef("kimono_haori", "Kimono Haori", "outfit_outer", "torso", (128, 210), _rect_garment("#58627E", "#424B66", "#2E354C", hem_y=266, hw=40) + [
        Prim(d=f"{move(cx - 12, 156)} {line(cx + 12, 266)}", stroke="#DFAE62", sw=5.0),
        Prim(d=f"{move(cx - 8, 200)} {line(cx + 8, 200)}", stroke="#C9674E", sw=3.5),
    ], base_z=54, biome="universal"))
    parts.append(PartDef("serape_poncho", "Serape Poncho", "outfit_outer", "torso", (128, 208), [
        Prim(d=f"{move(cx - 18, 158)} {line(cx - 48, 242)} {quad(cx, 262, cx + 48, 242)} {line(cx + 18, 158)} Z", grad=lin_grad(80, 158, 176, 260, "#D46E52", "#B9503A", "#8C3828")),
        Prim(d=rounded_rect_d(cx - 40, 216, 80, 8, 3), fill="#DFAE62"),
        Prim(d=rounded_rect_d(cx - 44, 228, 88, 7, 3), fill="#4D7A6C"),
        Prim(d=rounded_rect_d(cx - 38, 239, 76, 5, 2), fill="#F2E7D5"),
    ], base_z=54, biome="universal"))
    # Hijab with true EVENODD face cutout!
    parts.append(PartDef("hijab", "Hijab Wrap", "headwear", "head", (128, 118), [
        Prim(
            d=(
                f"{move(cx - 50, 114)} {cubic(cx - 50, 56, cx + 50, 56, cx + 50, 114)} "
                f"{cubic(cx + 50, 158, cx + 38, 176, cx, 178)} {cubic(cx - 38, 176, cx - 50, 158, cx - 50, 114)} Z "
                f"{move(cx - 36, 118)} {cubic(cx - 36, 82, cx + 36, 82, cx + 36, 118)} "
                f"{cubic(cx + 36, 152, cx - 36, 152, cx - 36, 118)} Z"
            ),
            fill_rule="evenodd",
            grad=lin_grad(78, 58, 178, 178, "#6E8582", "#4D6D6A", "#385250"),
        ),
    ], base_z=148, biome="universal"))
    parts.append(PartDef("dastar_turban", "Dastar Turban", "headwear", "headwear", (128, 72), [
        Prim(d=f"{move(cx - 44, 86)} {cubic(cx - 46, 40, cx + 46, 40, cx + 44, 86)} Z", grad=lin_grad(84, 42, 172, 86, "#E3A85A", "#C98536", "#9E6424")),
        Prim(d=f"{move(cx - 42, 74)} {quad(cx, 54, cx + 42, 74)}", stroke="#F2D08C", sw=4.0, opacity=0.72),
    ], base_z=150, biome="universal"))
    parts.append(PartDef("cat_eye_glasses", "Cat-Eye Glasses", "glasses", "glasses", (128, 114), [
        Prim(d=f"{move(92, 110)} {quad(108, 102, 122, 114)} {quad(108, 128, 94, 118)} Z", stroke="#873852", sw=2.4),
        Prim(d=f"{move(164, 110)} {quad(148, 102, 134, 114)} {quad(148, 128, 162, 118)} Z", stroke="#873852", sw=2.4),
        Prim(d=f"{move(122, 114)} {quad(128, 110, 134, 114)}", stroke="#873852", sw=2.2),
    ], base_z=130, biome="urban"))
    parts.append(PartDef("acoustic_guitar", "Acoustic Guitar", "prop_hand", "torso", (156, 224), [
        Prim(d=f"{move(146, 174)} {line(180, 214)}", stroke="#57392E", sw=5.5),
        Prim(d=tilted_ellipse_d(172, 222, 16, 22, -26), grad=lin_grad(158, 202, 188, 242, "#DF9B56", "#B36A34")),
        Prim(d=ellipse_d(170, 220, 5.2, 5.2), fill="#3E2735"),
    ], base_z=160, biome="universal"))
    parts.append(PartDef("film_camera", "Film Camera", "prop_hand", "torso", (166, 214), [
        Prim(d=rounded_rect_d(152, 204, 30, 20, 4), fill="#3E3C4C"),
        Prim(d=rounded_rect_d(158, 199, 10, 5, 2), fill="#D9D2C5"),
        Prim(d=ellipse_d(167, 214, 7.5, 7.5), fill="#7A8699"),
        Prim(d=ellipse_d(167, 214, 4.2, 4.2), fill="#2B2F3B"),
    ], base_z=160, biome="urban"))
    parts.append(PartDef("boba_tea", "Boba Milk Tea", "prop_hand", "prop_right", (174, 216), [
        Prim(d=f"{move(174, 194)} {line(174, 206)}", stroke="#4D7A6C", sw=3.2),
        Prim(d=f"{move(164, 206)} {line(184, 206)} {line(181, 232)} {line(167, 232)} Z", fill="#F2DEC2"),
        *[Prim(d=ellipse_d(170 + i * 4, 228, 2.2, 2.2), fill="#3E2735") for i in range(3)],
    ], base_z=160, biome="urban"))
    parts.append(PartDef("umbrella", "Paper Umbrella", "prop_hand", "prop_right", (174, 180), [
        Prim(d=f"{move(174, 134)} {line(174, 218)}", stroke="#57392E", sw=3.0),
        Prim(d=f"{move(132, 136)} {cubic(144, 96, 204, 96, 216, 136)} Z", grad=lin_grad(132, 98, 216, 136, "#D9785E", "#B84E3E")),
    ], base_z=160, biome="rural"))
    parts.append(PartDef("canvas_tote", "Canvas Tote", "prop_hand", "prop_right", (178, 236), [
        Prim(d=f"{move(168, 220)} {cubic(168, 200, 188, 200, 188, 220)}", stroke="#8C7B68", sw=3.0),
        Prim(d=rounded_rect_d(162, 220, 32, 30, 4), fill="#EFE6D6"),
        Prim(d=ellipse_d(178, 235, 6.0, 6.0), fill="#C9674E", opacity=0.75),
    ], base_z=160, biome="suburban"))
    return parts
