"""Wave 5B (#34..#38) — Legacy v3 garments & props upgraded to v6.1 lineless gouache & 36/36 species fits."""

from __future__ import annotations

from ..geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d, tapered_limb_d
from ..schema import CREAM_HI, PartDef, Prim, SpeciesFit, lin_grad, shift_hex
from ..species_registry import SpeciesSpec
from .helpers import ALL_SPECIES, V4_IDS, sleeve_pair, torso_body_d, v4_grounded_foot_prims
from .angles.alpaca_master import alpaca_front_trench_fit
from .angles.barn_owl_master import barn_owl_front_trench_fit
from .angles.capybara_master import capybara_front_trench_fit
from .angles.cottontail_rabbit_master import rabbit_front_trench_fit
from .angles.corgi_master import corgi_front_trench_fit
from .angles.emperor_penguin_master import penguin_front_trench_fit
from .angles.grizzly_bear_master import bear_front_trench_fit
from .angles.hedgehog_master import hedgehog_front_trench_fit
from .angles.narwhal_master import narwhal_front_trench_fit
from .angles.raven_master import raven_front_trench_fit
from .angles.octopus_master import octopus_front_trench_fit
from .angles.red_fox_master import red_fox_front_trench_fit
from .angles.red_panda_master import rp_front_trench_fit
from .angles.sea_otter_master import otter_front_trench_fit
from .angles.shiba_inu_master import shiba_front_trench_fit
from .angles.koala_master import koala_front_trench_fit
from .angles.fennec_fox_master import fennec_front_trench_fit
from .angles.tree_frog_master import frog_front_trench_fit
from .angles.snow_leopard_master import snow_leopard_front_trench_fit
from .angles.axolotl_master import axolotl_front_trench_fit
from .angles.blue_whale_master import bw_front_trench_fit
from .angles.brachiosaurus_master import br_front_trench_fit
from .angles.ankylosaurus_master import ak_front_trench_fit
from .angles.flamingo_master import fl_front_trench_fit
from .angles.kingfisher_master import kf_front_trench_fit
from .angles.pangolin_master import pg_front_trench_fit
from .angles.parasaurolophus_master import ps_front_trench_fit
from .angles.atlantic_puffin_master import pf_front_trench_fit
from .angles.raccoon_master import rc_front_trench_fit
from .angles.highland_cow_master import hcow_front_trench_fit
from .angles.sea_turtle_master import turtle_front_trench_fit
from .angles.stegosaurus_master import stego_front_trench_fit
from .angles.tanuki_master import tanuki_front_trench_fit
from .angles.t_rex_master import trex_front_trench_fit
from .angles.triceratops_master import triceratops_front_trench_fit
from .angles.tuxedo_cat_master import tuxedo_cat_front_trench_fit
from .wave3_cultural import wrist_paws
from .wave4_props import hand_anchor


def fit_jeans_cuffed(s: SpeciesSpec) -> SpeciesFit:
    """#34 Cuffed Editorial Jeans — indigo selvedge denim, copper rivets, belt & cuffs (0 strokes, 36 fits!)."""
    if s.species_id in ("emperor_penguin", "tree_frog"):
        return SpeciesFit(hidden=True)
    cx = 128.0
    is_v4 = s.species_id in V4_IDS
    hip_w = s.hip_hw - 1.0
    wy = s.waist_y - 3.0
    crotch_y = s.crotch_y + 4.0
    hem_y = 296.0 if s.species_id == "octopus" else (306.0 if is_v4 else s.ankle_y + 4.0)

    den_hi, den_mid, den_lo = "#6885A8", "#4B6686", "#334863"
    den_dk = "#26374D"
    wash_hi = "#92AECB"
    belt_col, brass, copper = "#6B4030", "#E4BC6E", "#CE8452"
    selvedge, cuff_in = "#D6DDE4", "#B8C5D1"

    prims: list[Prim] = v4_grounded_foot_prims(s) if is_v4 else []
    # Pelvis block + saddle-tan leather belt + belt loops + brass buckle + center fly + scoop pockets + rivets
    pock_d = (
        f"{move(cx - hip_w + 1.5, wy + 15.0)} {quad(cx - hip_w + 11.5, wy + 15.5, cx - hip_w + 12.5, wy + 7.5)} {line(cx - hip_w + 14.5, wy + 7.5)} {quad(cx - hip_w + 13.0, wy + 17.5, cx - hip_w + 1.5, wy + 17.0)} Z "
        f"{move(cx + hip_w - 1.5, wy + 15.0)} {quad(cx + hip_w - 11.5, wy + 15.5, cx + hip_w - 12.5, wy + 7.5)} {line(cx + hip_w - 14.5, wy + 7.5)} {quad(cx + hip_w - 13.0, wy + 17.5, cx + hip_w - 1.5, wy + 17.0)} Z"
    )
    rivets_d = (
        f"{ellipse_d(cx - hip_w + 13.0, wy + 10.2, 1.35, 1.35)} "
        f"{ellipse_d(cx + hip_w - 13.0, wy + 10.2, 1.35, 1.35)} "
        f"{ellipse_d(cx - hip_w + 3.2, wy + 15.8, 1.25, 1.25)} "
        f"{ellipse_d(cx + hip_w - 3.2, wy + 15.8, 1.25, 1.25)}"
    )
    prims.extend([
        Prim(d=rounded_rect_d(cx - hip_w, wy, hip_w * 2.0, max(22.0, crotch_y - wy + 6.0), 7.8), grad=lin_grad(cx - hip_w, wy, cx + hip_w, crotch_y + 6.0, den_hi, den_mid, den_lo), bone_id="hips"),
        Prim(d=rounded_rect_d(cx - hip_w - 0.5, wy, (hip_w + 0.5) * 2.0, 6.8, 2.5), fill=belt_col, bone_id="hips"),
        Prim(d=" ".join(rounded_rect_d(cx + ox - 1.4, wy - 0.5, 2.8, 8.0, 0.9) for ox in (-hip_w * 0.56, hip_w * 0.56)), fill="#4A2A1F", bone_id="hips"),
        Prim(d=rounded_rect_d(cx - 5.0, wy + 0.4, 10.0, 6.0, 1.5), fill=brass, bone_id="hips"),
        Prim(d=rounded_rect_d(cx - 2.8, wy + 1.8, 5.6, 3.2, 0.8), fill=belt_col, bone_id="hips"),
        Prim(d=rounded_rect_d(cx - 1.0, wy + 7.4, 2.0, max(9.0, crotch_y - wy - 4.0), 0.9), fill=den_dk, opacity=0.62, bone_id="hips"),
        Prim(d=pock_d, fill=brass, opacity=0.68, bone_id="hips"),
        Prim(d=rivets_d, fill=copper, bone_id="hips"),
    ])

    top_y = s.leg_top_y - 3.0
    wt = max(11.6, min(14.8, s.leg_dx - 1.2)) if is_v4 else s.leg_w_top + 2.0
    wb = max(9.6, min(12.8, s.leg_w_end + 2.2))
    for side, bid in ((-1, "leg_l"), (1, "leg_r")):
        lx = cx + side * (s.leg_dx + (0.6 if is_v4 else 0.0))
        ex = lx + side * 1.4
        leg_d = tapered_limb_d(lx, top_y, ex, hem_y - 5.0, wt, wb, bend_x=side * 1.2, cap_end=False)
        wash_d = (
            f"{move(lx - 4.0, top_y + 10.0)} {line(lx + 3.0, top_y + 10.0)} "
            f"{quad(ex + 2.0, (top_y + hem_y) * 0.52, ex + 1.2, hem_y - 12.0)} "
            f"{line(ex - 4.0, hem_y - 12.0)} {quad(lx - 4.0, (top_y + hem_y) * 0.52, lx - 4.0, top_y + 10.0)} Z"
        )
        # Subtle inner-seam shadow + turned-up selvedge cuff with fine red-line selvedge edge
        in_x = lx - side * (wt - 1.8)
        inseam_d = f"{move(in_x - side * 1.6, top_y + 4.0)} {line(in_x + side * 1.6, top_y + 4.0)} {line(ex - side * (wb - 2.4) + side * 1.4, hem_y - 7.5)} {line(ex - side * (wb - 2.4) - side * 1.6, hem_y - 7.5)} Z"
        cw = wb + 2.4
        g_hi = shift_hex(den_hi, -0.05) if side < 0 else den_hi
        prims.extend([
            Prim(d=leg_d, grad=lin_grad(lx - wt, top_y, lx + wt, hem_y, g_hi, den_mid, den_lo), bone_id=bid),
            Prim(d=wash_d, fill=wash_hi, opacity=0.18, bone_id=bid),
            Prim(d=inseam_d, fill=den_dk, opacity=0.40, bone_id=bid),
            Prim(d=rounded_rect_d(ex - cw + 0.2, hem_y - 9.2, (cw - 0.2) * 2.0, 2.4, 1.0), fill=den_dk, opacity=0.52, bone_id=bid),
            Prim(d=rounded_rect_d(ex - cw, hem_y - 7.4, cw * 2.0, 7.6, 2.6), grad=lin_grad(ex - cw, hem_y - 7.4, ex + cw, hem_y, selvedge, cuff_in), bone_id=bid),
            Prim(d=rounded_rect_d(ex + side * (cw - 2.0) - 0.55, hem_y - 6.6, 1.1, 6.0, 0.5), fill="#B84B47", opacity=0.82, bone_id=bid),
        ])
    return SpeciesFit(paths=prims)


def fit_hoodie_cozy(s: SpeciesSpec) -> SpeciesFit:
    """#35 Cozy Raglan Hoodie — plush fleece pullover, hood collar, drawstrings & kangaroo pocket (0 strokes, 36 fits!)."""
    cx, ny = 128.0, s.neck_y
    is_v4 = s.species_id in V4_IDS
    sh = s.shoulder_hw + 3.2
    wh = max(s.waist_hw, s.hip_hw - 3.5) + 3.8
    hh = s.hip_hw + (4.5 if is_v4 else 3.2)
    hem_y = max(s.crotch_y + 10.0, s.waist_y + 28.0)
    if s.species_id == "atlantic_puffin":
        hem_y = 264.0
    oc = "outfit_tint"

    # Plush sculpted crossover hood collar + dark inner neck well
    hood_d = (
        f"{move(cx - s.neck_hw - 6.0, ny + 4.0)} "
        f"{cubic(cx - s.neck_hw - 9.0, ny - 9.0, cx - 10.0, ny - 10.0, cx, ny - 3.5)} "
        f"{cubic(cx + 10.0, ny - 10.0, cx + s.neck_hw + 9.0, ny - 9.0, cx + s.neck_hw + 6.0, ny + 4.0)} "
        f"{quad(cx, ny + 15.5, cx - s.neck_hw - 6.0, ny + 4.0)} Z"
    )
    hood_in = f"{move(cx - s.neck_hw - 1.5, ny + 1.0)} {quad(cx, ny - 2.0, cx + s.neck_hw + 1.5, ny + 1.0)} {quad(cx, ny + 12.0, cx - s.neck_hw - 1.5, ny + 1.0)} Z"
    hood_sh = f"{move(cx - s.neck_hw - 5.5, ny + 6.5)} {quad(cx, ny + 21.0, cx + s.neck_hw + 5.5, ny + 6.5)} {quad(cx, ny + 16.0, cx - s.neck_hw - 5.5, ny + 6.5)} Z"
    # Ribbed waist cuff + vertical knit ticks
    wb_d = f"{move(cx - hh + 0.5, hem_y - 9.5)} {quad(cx, hem_y - 4.0, cx + hh - 0.5, hem_y - 9.5)} {line(cx + hh - 2.2, hem_y + 1.5)} {quad(cx, hem_y + 6.0, cx - hh + 2.2, hem_y + 1.5)} Z"
    wb_ribs = " ".join(
        rounded_rect_d(cx + hh * fr - 0.9, hem_y - 6.6 + 2.6 * (1.0 - fr * fr), 1.8, 7.6, 0.8)
        for fr in (-0.70, -0.46, -0.22, 0.0, 0.22, 0.46, 0.70)
    )
    # Cozy kangaroo pocket with sloped hand-entry openings, top seam & underside cast shadow
    pw = wh * 0.62
    py0, py1 = hem_y - 30.0, hem_y - 10.2
    kp_d = (
        f"{move(cx - pw * 0.82, py0)} {line(cx + pw * 0.82, py0)} "
        f"{cubic(cx + pw * 1.04, py0 + 6.0, cx + pw * 1.06, py1 - 2.0, cx + pw * 0.86, py1)} "
        f"{quad(cx, py1 + 3.0, cx - pw * 0.86, py1)} "
        f"{cubic(cx - pw * 1.06, py1 - 2.0, cx - pw * 1.04, py0 + 6.0, cx - pw * 0.82, py0)} Z"
    )
    kp_sh = f"{move(cx - pw * 0.84, py1 + 0.5)} {quad(cx, py1 + 6.0, cx + pw * 0.84, py1 + 0.5)} {quad(cx, py1 + 2.8, cx - pw * 0.84, py1 + 0.5)} Z"
    kp_hi = rounded_rect_d(cx - pw * 0.78, py0 + 0.8, pw * 1.56, 1.8, 0.8)
    entry_l = f"{move(cx - pw * 0.84, py0 + 1.0)} {cubic(cx - pw * 1.02, py0 + 7.0, cx - pw * 1.02, py1 - 4.0, cx - pw * 0.86, py1 - 1.5)} {line(cx - pw * 0.74, py1 - 1.5)} {cubic(cx - pw * 0.88, py0 + 8.0, cx - pw * 0.88, py0 + 5.0, cx - pw * 0.72, py0 + 1.0)} Z"
    entry_r = f"{move(cx + pw * 0.84, py0 + 1.0)} {cubic(cx + pw * 1.02, py0 + 7.0, cx + pw * 1.02, py1 - 4.0, cx + pw * 0.86, py1 - 1.5)} {line(cx + pw * 0.74, py1 - 1.5)} {cubic(cx + pw * 0.88, py0 + 8.0, cx + pw * 0.88, py0 + 5.0, cx + pw * 0.72, py0 + 1.0)} Z"
    # Filled cotton hood drawstrings + silver aglet tips (0 strokes!)
    cord_l = f"{move(cx - 8.2, ny + 10.0)} {quad(cx - 10.8, ny + 21.0, cx - 7.8, ny + 31.5)} {line(cx - 5.4, ny + 31.5)} {quad(cx - 8.4, ny + 21.0, cx - 5.8, ny + 10.0)} Z"
    cord_r = f"{move(cx + 5.8, ny + 10.0)} {quad(cx + 8.4, ny + 20.0, cx + 6.4, ny + 28.5)} {line(cx + 8.8, ny + 28.5)} {quad(cx + 10.8, ny + 20.0, cx + 8.2, ny + 10.0)} Z"
    aglets = f"{rounded_rect_d(cx - 8.1, ny + 30.8, 3.0, 4.2, 0.9)} {rounded_rect_d(cx + 6.1, ny + 27.8, 3.0, 4.2, 0.9)}"
    sh_hi = f"{move(cx - sh + 5.0, s.shoulder_y + 4.0)} {quad(cx - sh * 0.42, s.shoulder_y - 5.0, cx - 10.0, ny + 10.0)} {quad(cx - sh * 0.36, s.shoulder_y - 0.5, cx - sh + 7.0, s.shoulder_y + 7.5)} Z"

    # Theme-reactive raglan sleeves (preserves `outfit_tint` role tokens for runtime theme switching)
    sl_prims: list[Prim] = []
    if is_v4:
        sy = s.shoulder_y + 5.0
        for side, bid in ((-1, "arm_l"), (1, "arm_r")):
            sx = cx + side * (s.shoulder_hw - 2.0)
            ex = sx + side * 12.0
            ey_a = sy + 26.0
            wx = sx + side * 15.0
            wy = sy + 50.0
            arm_d = (
                f"{move(sx - side * 7.5, sy - 4.0)} "
                f"{cubic(sx + side * 16.0, sy, ex + side * 16.0, ey_a, wx + side * 11.6, wy)} "
                f"{line(wx - side * 11.6, wy)} "
                f"{cubic(ex - side * 9.5, ey_a + 1.0, sx - side * 9.5, sy + 21.0, sx - side * 7.5, sy - 4.0)} Z"
            )
            hi_t = f"{oc}:+0.10" if side < 0 else f"{oc}:+0.16"
            lo_t = f"{oc}:-0.24" if side < 0 else f"{oc}:-0.18"
            sl_prims.append(Prim(d=arm_d, grad=lin_grad(sx - 8, sy, wx + 8, wy, hi_t, oc, lo_t), bone_id=bid))
            sl_prims.append(Prim(d=rounded_rect_d(wx - 11.2, wy - 5.4, 22.4, 6.8, 2.8), fill=f"{oc}:-0.28", bone_id=bid))
    elif not s.is_bird:
        for side, bid in ((-1, "arm_l"), (1, "arm_r")):
            sx = cx + side * (s.shoulder_hw - 4.5)
            sy = s.shoulder_y + 3.2
            ex = sx + side * (s.arm_dx_end * 0.78 + 0.5)
            ey = sy + s.arm_len * 0.78 + 0.5
            hi_t = f"{oc}:+0.10" if side < 0 else f"{oc}:+0.16"
            lo_t = f"{oc}:-0.24" if side < 0 else f"{oc}:-0.18"
            sl_prims.append(Prim(
                d=tapered_limb_d(sx, sy, ex, ey, s.arm_w_top + 4.2, s.arm_w_end + 2.2, bend_x=side * s.arm_bend_x * 0.82, bend_y=2.8, cap_end=False),
                grad=lin_grad(sx, sy, ex, ey, hi_t, oc, lo_t),
                bone_id=bid,
            ))
            sl_prims.append(Prim(d=ellipse_d(ex, ey, s.arm_w_end + 2.4, 3.8), fill=f"{oc}:-0.28", bone_id=bid))

    prims: list[Prim] = [
        *wrist_paws(s),
        *sl_prims,
        Prim(d=torso_body_d(s, sh, wh, hh, hem_y, neck_pad=4.0), grad=lin_grad(cx - hh, ny, cx + hh, hem_y, f"{oc}:+0.20", oc, f"{oc}:-0.22"), bone_id="torso"),
        Prim(d=sh_hi, fill=CREAM_HI, opacity=0.18, bone_id="torso"),
        Prim(d=wb_d, fill=f"{oc}:-0.24", bone_id="torso"),
        Prim(d=wb_ribs, fill=f"{oc}:-0.36", opacity=0.38, bone_id="torso"),
        Prim(d=kp_sh, fill="#2E1C28", opacity=0.18, bone_id="torso"),
        Prim(d=kp_d, grad=lin_grad(cx - pw, py0, cx + pw, py1, f"{oc}:+0.06", f"{oc}:-0.14"), bone_id="torso"),
        Prim(d=kp_hi, fill=CREAM_HI, opacity=0.20, bone_id="torso"),
        Prim(d=f"{entry_l} {entry_r}", fill=f"{oc}:-0.32", opacity=0.58, bone_id="torso"),
        Prim(d=hood_sh, fill="#2E1C28", opacity=0.18, bone_id="torso"),
        Prim(d=hood_d, grad=lin_grad(cx - 18, ny - 6, cx + 18, ny + 16, f"{oc}:+0.24", oc, f"{oc}:-0.20"), bone_id="torso"),
        Prim(d=hood_in, fill=f"{oc}:-0.38", opacity=0.68, bone_id="torso"),
        Prim(d=f"{ellipse_d(cx - 7.0, ny + 10.2, 2.0, 2.0)} {ellipse_d(cx + 7.0, ny + 10.2, 2.0, 2.0)}", fill="#35242F", bone_id="torso"),
        Prim(d=f"{cord_l} {cord_r}", fill=CREAM_HI, bone_id="torso"),
        Prim(d=aglets, fill="#C8C2B8", bone_id="torso"),
    ]
    return SpeciesFit(z_offset=4 if is_v4 else 0, paths=prims)


def fit_trench_editorial(s: SpeciesSpec) -> SpeciesFit:
    """#36 Editorial Trench — double-breasted gabardine trench with gun-flap, belt & epaulettes (0 strokes, 36 fits!)."""
    if s.species_id == "red_fox":
        return red_fox_front_trench_fit(s)
    if s.species_id == "capybara":
        return capybara_front_trench_fit(s)
    if s.species_id == "barn_owl":
        return barn_owl_front_trench_fit(s)
    if s.species_id == "tuxedo_cat":
        return tuxedo_cat_front_trench_fit(s)
    if s.species_id == "cottontail_rabbit":
        return rabbit_front_trench_fit(s)
    if s.species_id == "grizzly_bear":
        return bear_front_trench_fit(s)
    if s.species_id == "sea_otter":
        return otter_front_trench_fit(s)
    if s.species_id == "triceratops":
        return triceratops_front_trench_fit(s)
    if s.species_id == "octopus":
        return octopus_front_trench_fit(s)
    if s.species_id == "corgi":
        return corgi_front_trench_fit(s)
    if s.species_id == "red_panda":
        return rp_front_trench_fit(s)
    if s.species_id == "shiba_inu":
        return shiba_front_trench_fit(s)
    if s.species_id == "emperor_penguin":
        return penguin_front_trench_fit(s)
    if s.species_id == "alpaca":
        return alpaca_front_trench_fit(s)
    if s.species_id == "hedgehog":
        return hedgehog_front_trench_fit(s)
    if s.species_id == "raven":
        return raven_front_trench_fit(s)
    if s.species_id == "t_rex":
        return trex_front_trench_fit(s)
    if s.species_id == "narwhal":
        return narwhal_front_trench_fit(s)
    if s.species_id == "tanuki":
        return tanuki_front_trench_fit(s)
    if s.species_id == "koala":
        return koala_front_trench_fit(s)
    if s.species_id == "snow_leopard":
        return snow_leopard_front_trench_fit(s)
    if s.species_id == "fennec_fox":
        return fennec_front_trench_fit(s)
    if s.species_id == "tree_frog":
        return frog_front_trench_fit(s)
    if s.species_id == "stegosaurus":
        return stego_front_trench_fit(s)
    if s.species_id == "sea_turtle":
        return turtle_front_trench_fit(s)
    if s.species_id == "highland_cow":
        return hcow_front_trench_fit(s)
    if s.species_id == "axolotl":
        return axolotl_front_trench_fit(s)
    if s.species_id == "blue_whale":
        return bw_front_trench_fit(s)
    if s.species_id == "brachiosaurus":
        return br_front_trench_fit(s)
    if s.species_id == "raccoon":
        return rc_front_trench_fit(s)
    if s.species_id == "atlantic_puffin":
        return pf_front_trench_fit(s)
    if s.species_id == "ankylosaurus":
        return ak_front_trench_fit(s)
    if s.species_id == "parasaurolophus":
        return ps_front_trench_fit(s)
    if s.species_id == "flamingo":
        return fl_front_trench_fit(s)
    if s.species_id == "kingfisher":
        return kf_front_trench_fit(s)
    if s.species_id == "pangolin":
        return pg_front_trench_fit(s)
    cx, ny = 128.0, s.neck_y
    is_v4 = s.species_id in V4_IDS
    sh = s.shoulder_hw + 5.0
    wh = max(s.waist_hw, s.hip_hw - 3.0) + 4.5
    hh = s.hip_hw + (10.5 if is_v4 else 10.0)
    hem_y = max(s.crotch_y + 22.0, 272.0)
    if s.species_id == "atlantic_puffin":
        hem_y = 280.0
    wy = s.waist_y - 2.0

    hi, mid, lo, dk = "#E5CCA4", "#C9A87D", "#A48056", "#7D5E3C"
    lap_hi, lap_lo = "#ECD5AC", "#CBB084"
    horn_dk, horn_hi, brass = "#4A2E23", "#8E634D", "#E2B96B"

    # Left & right flowing coat panels framing center opening
    pan_l = (
        f"{move(cx - s.neck_hw - 2.5, ny)} "
        f"{cubic(cx - sh - 2.5, s.shoulder_y - 2.0, cx - wh - 3.5, wy - 6.0, cx - hh, hem_y)} "
        f"{quad(cx - hh * 0.45, hem_y + 6.0, cx - 5.2, hem_y + 2.5)} "
        f"{line(cx - 5.2, ny + 18.0)} {line(cx - s.neck_hw - 2.5, ny)} Z"
    )
    pan_r = (
        f"{move(cx + s.neck_hw + 2.5, ny)} "
        f"{cubic(cx + sh + 2.5, s.shoulder_y - 2.0, cx + wh + 3.5, wy - 6.0, cx + hh, hem_y)} "
        f"{quad(cx + hh * 0.45, hem_y + 6.0, cx + 5.2, hem_y + 2.5)} "
        f"{line(cx + 5.2, ny + 18.0)} {line(cx + s.neck_hw + 2.5, ny)} Z"
    )
    # Shoulder epaulettes draped softly across shoulder seams
    ep_l = f"{move(cx - sh + 2.5, s.shoulder_y + 2.0)} {quad(cx - (sh + s.neck_hw) * 0.5, s.shoulder_y - 1.5, cx - s.neck_hw - 1.5, ny + 1.5)} {line(cx - s.neck_hw - 0.5, ny + 6.2)} {quad(cx - (sh + s.neck_hw) * 0.5, s.shoulder_y + 3.2, cx - sh + 4.0, s.shoulder_y + 6.8)} Z"
    ep_r = f"{move(cx + sh - 2.5, s.shoulder_y + 2.0)} {quad(cx + (sh + s.neck_hw) * 0.5, s.shoulder_y - 1.5, cx + s.neck_hw + 1.5, ny + 1.5)} {line(cx + s.neck_hw + 0.5, ny + 6.2)} {quad(cx + (sh + s.neck_hw) * 0.5, s.shoulder_y + 3.2, cx + sh - 4.0, s.shoulder_y + 6.8)} Z"
    ep_btns = f"{ellipse_d(cx - s.neck_hw - 3.6, ny + 4.0, 1.35, 1.35)} {ellipse_d(cx + s.neck_hw + 3.6, ny + 4.0, 1.35, 1.35)}"
    # Right-chest storm gun-flap + soft underside shadow
    gf_d = (
        f"{move(cx + 6.5, ny + 13.0)} {line(cx + sh - 4.5, s.shoulder_y + 9.0)} "
        f"{quad(cx + sh - 3.5, ny + 27.5, cx + 12.0, ny + 29.5)} {line(cx + 6.5, ny + 22.5)} Z"
    )
    gf_sh = (
        f"{move(cx + 7.0, ny + 24.5)} {quad(cx + sh - 4.5, ny + 32.5, cx + sh - 4.0, ny + 26.5)} "
        f"{quad(cx + 18.0, ny + 30.5, cx + 7.0, ny + 24.5)} Z"
    )
    # Tailored wide notched lapels with cast shadows
    lap_l = f"{move(cx - s.neck_hw - 3.0, ny + 0.5)} {line(cx - 21.0, ny + 26.0)} {line(cx - 7.5, ny + 36.0)} {line(cx - 5.2, ny + 14.0)} Z"
    lap_r = f"{move(cx + s.neck_hw + 3.0, ny + 0.5)} {line(cx + 21.0, ny + 26.0)} {line(cx + 7.5, ny + 36.0)} {line(cx + 5.2, ny + 14.0)} Z"
    lap_l_sh = f"{move(cx - 21.0, ny + 28.5)} {line(cx - 7.5, ny + 38.8)} {line(cx - 5.2, ny + 36.0)} {line(cx - 20.5, ny + 26.0)} Z"
    lap_r_sh = f"{move(cx + 21.0, ny + 28.5)} {line(cx + 7.5, ny + 38.8)} {line(cx + 5.2, ny + 36.0)} {line(cx + 20.5, ny + 26.0)} Z"
    # Tied waist belt, knot, brass buckle & draped hanging tie tails clear of all 6 buttons
    tie_l = f"{move(cx - 9.0, wy + 5.5)} {quad(cx - 10.6, wy + 18.0, cx - 8.2, wy + 29.0)} {line(cx - 4.0, wy + 28.0)} {quad(cx - 5.8, wy + 17.0, cx - 4.2, wy + 5.5)} Z"
    tie_r = f"{move(cx - 3.2, wy + 5.5)} {quad(cx - 0.5, wy + 16.0, cx - 2.6, wy + 24.5)} {line(cx + 1.8, wy + 23.5)} {quad(cx + 3.4, wy + 15.0, cx + 0.6, wy + 5.5)} Z"
    # 6 double-breasted tortoiseshell buttons + glint
    btn_ys = (wy - 14.0, wy + 16.0, wy + 34.0)
    btns_d = " ".join(ellipse_d(cx + ox, by, 2.75, 2.75) for by in btn_ys for ox in (-13.5, 13.5))
    btn_hi = " ".join(ellipse_d(cx + ox - 0.8, by - 0.8, 0.95, 0.85) for by in btn_ys for ox in (-13.5, 13.5))

    prims: list[Prim] = [
        *wrist_paws(s),
        *sleeve_pair(s, hi, mid, lo, dk, extra_w=2.8, length_ratio=0.80, cuff_h=5.8, cover_bird=is_v4),
        Prim(d=pan_l, grad=lin_grad(cx - hh, ny, cx, hem_y, hi, mid, lo), bone_id="torso"),
        Prim(d=pan_r, grad=lin_grad(cx, ny, cx + hh, hem_y, shift_hex(hi, -0.04), mid, lo), bone_id="torso"),
        Prim(d=gf_sh, fill=dk, opacity=0.35, bone_id="torso"),
        Prim(d=gf_d, grad=lin_grad(cx + 6, ny + 14, cx + sh - 4, ny + 31, hi, mid), bone_id="torso"),
        Prim(d=f"{ep_l} {ep_r}", fill=mid, bone_id="torso"),
        Prim(d=ep_btns, fill=horn_dk, bone_id="torso"),
        Prim(d=f"{lap_l_sh} {lap_r_sh}", fill=dk, opacity=0.34, bone_id="torso"),
        Prim(d=lap_l, grad=lin_grad(cx - 22, ny, cx - 5, ny + 36, lap_hi, mid), bone_id="torso"),
        Prim(d=lap_r, grad=lin_grad(cx + 5, ny, cx + 22, ny + 36, lap_lo, lo), bone_id="torso"),
        Prim(d=rounded_rect_d(cx - wh - 3.0, wy + 5.8, (wh + 3.0) * 2.0, 3.2, 1.2), fill=dk, opacity=0.34, bone_id="torso"),
        Prim(d=f"{tie_l} {tie_r}", grad=lin_grad(cx - 17, wy + 6, cx + 2, wy + 29, mid, dk), bone_id="torso"),
        Prim(d=rounded_rect_d(cx - wh - 3.2, wy - 2.0, (wh + 3.2) * 2.0, 8.6, 3.2), grad=lin_grad(cx - wh, wy - 2, cx + wh, wy + 7, mid, lo), bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 13.5, wy - 3.0, 11.2, 10.6, 3.4), grad=lin_grad(cx - 14, wy - 3, cx - 2, wy + 8, lap_hi, dk), bone_id="torso"),
        Prim(d=rounded_rect_d(cx + 2.5, wy - 1.6, 9.2, 7.8, 1.8), fill=brass, bone_id="torso"),
        Prim(d=rounded_rect_d(cx + 4.4, wy - 0.1, 5.4, 4.8, 1.0), fill=lo, bone_id="torso"),
        Prim(d=btns_d, fill=horn_dk, bone_id="torso"),
        Prim(d=btn_hi, fill=horn_hi, opacity=0.68, bone_id="torso"),
    ]
    return SpeciesFit(paths=prims)


def fit_coffee_cup(s: SpeciesSpec) -> SpeciesFit:
    """#37 Matcha Latte Cup — studio ceramic mug, corrugated sleeve, latte heart & steam (0 strokes, 36 fits!)."""
    hx, hy = hand_anchor(s)
    is_v4 = s.species_id in V4_IDS
    if s.species_id == "red_fox":
        # Center ceramic mug snugly inside Red Fox's bent right sleeve & paw!
        mcx, mcy = 180.5, s.shoulder_y + 44.0
    elif s.species_id == "capybara":
        mcx, mcy = 186.5, s.shoulder_y + 42.5
    elif s.species_id == "barn_owl":
        mcx, mcy = 180.5, s.shoulder_y + 44.0
    elif s.species_id == "tuxedo_cat":
        mcx, mcy = 179.5, s.shoulder_y + 44.0
    elif s.species_id == "cottontail_rabbit":
        mcx, mcy = 180.5, s.shoulder_y + 44.0
    elif s.species_id == "grizzly_bear":
        mcx, mcy = 188.0, s.shoulder_y + 42.5
    elif s.species_id == "sea_otter":
        mcx, mcy = 183.5, s.shoulder_y + 42.5
    elif s.species_id == "triceratops":
        mcx, mcy = 187.5, s.shoulder_y + 43.0
    elif s.species_id == "octopus":
        mcx, mcy = 183.5, s.shoulder_y + 42.0
    elif s.species_id == "corgi":
        mcx, mcy = 185.0, s.shoulder_y + 43.0
    elif s.species_id == "red_panda":
        mcx, mcy = 183.5, s.shoulder_y + 42.5
    elif s.species_id == "shiba_inu":
        mcx, mcy = 183.5, s.shoulder_y + 42.5
    elif s.species_id == "emperor_penguin":
        mcx, mcy = 183.5, s.shoulder_y + 42.5
    elif s.species_id == "alpaca":
        mcx, mcy = 183.5, s.shoulder_y + 42.5
    elif s.species_id == "hedgehog":
        mcx, mcy = 183.5, s.shoulder_y + 42.5
    elif s.species_id == "raven":
        mcx, mcy = 180.5, s.shoulder_y + 44.0
    elif s.species_id == "t_rex":
        mcx, mcy = 183.5, s.shoulder_y + 42.5
    elif s.species_id == "narwhal":
        mcx, mcy = 183.5, s.shoulder_y + 42.5
    elif s.species_id == "tanuki":
        mcx, mcy = 183.5, s.shoulder_y + 42.5
    elif s.species_id == "koala":
        mcx, mcy = 183.5, s.shoulder_y + 42.5
    elif s.species_id == "snow_leopard":
        mcx, mcy = 181.5, s.shoulder_y + 42.5
    elif s.species_id == "fennec_fox":
        mcx, mcy = 177.5, s.shoulder_y + 42.5
    elif s.species_id == "tree_frog":
        mcx, mcy = 181.5, s.shoulder_y + 42.5
    elif s.species_id == "stegosaurus":
        mcx, mcy = 183.5, s.shoulder_y + 42.5
    elif s.species_id == "sea_turtle":
        mcx, mcy = 183.5, s.shoulder_y + 42.5
    elif s.species_id == "highland_cow":
        mcx, mcy = 185.5, s.shoulder_y + 42.5
    elif s.species_id == "axolotl":
        mcx, mcy = 183.5, s.shoulder_y + 42.5
    elif s.species_id == "blue_whale":
        mcx, mcy = 187.5, s.shoulder_y + 42.5
    elif s.species_id == "brachiosaurus":
        mcx, mcy = 184.5, s.shoulder_y + 42.5
    elif s.species_id == "raccoon":
        mcx, mcy = 184.5, s.shoulder_y + 42.5
    elif s.species_id == "atlantic_puffin":
        mcx, mcy = 184.5, s.shoulder_y + 42.5
    elif s.species_id == "ankylosaurus":
        mcx, mcy = 187.5, s.shoulder_y + 42.5
    elif s.species_id == "parasaurolophus":
        mcx, mcy = 184.5, s.shoulder_y + 42.5
    elif s.species_id == "flamingo":
        mcx, mcy = 181.5, s.shoulder_y + 42.5
    elif s.species_id == "kingfisher":
        mcx, mcy = 181.5, s.shoulder_y + 42.5
    elif s.species_id == "pangolin":
        mcx, mcy = 184.5, s.shoulder_y + 42.5
    else:
        mcx = hx - (4.5 if is_v4 else 0.5)
        mcy = hy - (4.0 if is_v4 else 2.0)
    tw, bw, mh = 11.2, 8.8, 22.0
    top_y, bot_y = mcy - mh * 0.5, mcy + mh * 0.5

    # Filled curling gouache steam wisps (0 strokes!)
    steam_l = (
        f"{move(mcx - 4.2, top_y - 4.5)} "
        f"{cubic(mcx - 7.8, top_y - 10.5, mcx - 1.2, top_y - 15.0, mcx - 4.4, top_y - 22.0)} "
        f"{cubic(mcx - 1.0, top_y - 16.0, mcx - 4.4, top_y - 10.5, mcx - 2.0, top_y - 4.5)} Z"
    )
    srx = mcx + 5.8
    steam_r = (
        f"{move(mcx + 2.8, top_y - 6.0)} "
        f"{cubic(mcx - 0.6, top_y - 12.0, srx, top_y - 16.0, mcx + 2.8, top_y - 23.0)} "
        f"{cubic(srx + 1.8, top_y - 15.5, srx - 2.4, top_y - 11.0, srx - 1.0, top_y - 6.0)} Z"
    )
    # Sculpted filled ceramic C-handle (0 strokes!)
    handle_d = (
        f"{move(mcx + tw - 2.0, top_y + 4.0)} "
        f"{cubic(mcx + tw + 8.5, top_y + 3.0, mcx + tw + 8.5, bot_y - 4.0, mcx + bw - 1.5, bot_y - 4.5)} "
        f"{line(mcx + bw - 1.5, bot_y - 7.5)} "
        f"{cubic(mcx + tw + 4.8, bot_y - 7.0, mcx + tw + 4.8, top_y + 6.5, mcx + tw - 2.0, top_y + 7.2)} Z"
    )
    mug_d = (
        f"{move(mcx - tw, top_y)} {line(mcx + tw, top_y)} "
        f"{line(mcx + bw, bot_y - 2.5)} {quad(mcx + bw, bot_y + 1.2, mcx + bw - 3.0, bot_y + 1.4)} "
        f"{quad(mcx, bot_y + 3.0, mcx - bw + 3.0, bot_y + 1.4)} "
        f"{quad(mcx - bw, bot_y + 1.2, mcx - bw, bot_y - 2.5)} Z"
    )
    # Corrugated matcha-sage kraft sleeve + underside shadow + subtle vertical flute ribs
    sy0, sy1 = top_y + 6.8, bot_y - 4.4
    sleeve_sh = f"{move(mcx - bw - 0.8, sy1)} {line(mcx + bw + 0.8, sy1)} {line(mcx + bw + 0.3, sy1 + 1.8)} {line(mcx - bw - 0.3, sy1 + 1.8)} Z"
    sleeve_d = f"{move(mcx - tw + 0.6, sy0)} {line(mcx + tw - 0.6, sy0)} {line(mcx + bw + 0.8, sy1)} {line(mcx - bw - 0.8, sy1)} Z"
    flutes_d = " ".join(
        rounded_rect_d(mcx + ox - 0.7, sy0 + 0.8, 1.4, sy1 - sy0 - 1.6, 0.6)
        for ox in (-6.5, -3.2, 0.0, 3.2, 6.5)
    )
    # Matcha espresso cream ellipse + warm cream heart latte-art swirl
    heart_d = (
        f"{move(mcx, top_y + 1.6)} "
        f"{cubic(mcx - 3.6, top_y - 0.4, mcx - 2.8, top_y - 2.4, mcx, top_y - 0.9)} "
        f"{cubic(mcx + 2.8, top_y - 2.4, mcx + 3.6, top_y - 0.4, mcx, top_y + 1.6)} Z"
    )
    mug_hi = f"{move(mcx - tw + 2.0, top_y + 2.4)} {line(mcx - tw + 4.0, top_y + 2.4)} {line(mcx - bw + 3.0, bot_y - 2.0)} {line(mcx - bw + 1.2, bot_y - 2.0)} Z"
    return SpeciesFit(
        bone_id="arm_r",
        paths=[
            Prim(d=steam_l, fill=CREAM_HI, opacity=0.72),
            Prim(d=steam_r, fill=CREAM_HI, opacity=0.64),
            Prim(d=handle_d, grad=lin_grad(mcx + tw - 2, top_y + 4, mcx + tw + 8, bot_y - 4, "#F5EADC", "#C9B79F")),
            Prim(d=mug_d, grad=lin_grad(mcx - tw, top_y, mcx + tw, bot_y + 2, "#FFFDF7", "#F0E4D2", "#D4C2AA")),
            Prim(d=sleeve_sh, fill="#4E3B33", opacity=0.22),
            Prim(d=sleeve_d, grad=lin_grad(mcx - tw, sy0, mcx + tw, sy1, "#8DAA85", "#6B8A64")),
            Prim(d=flutes_d, fill="#4E6949", opacity=0.32),
            Prim(d=mug_hi, fill="#FFFFFF", opacity=0.52),
            Prim(d=ellipse_d(mcx, top_y, tw - 0.4, 3.2), fill="#EFE3D1"),
            Prim(d=ellipse_d(mcx, top_y + 0.1, tw - 1.8, 2.3), fill="#5F3F2F"),
            Prim(d=heart_d, fill="#FFF8EB", opacity=0.92),
            Prim(d=ellipse_d(mcx - bw + 0.8, mcy + 2.5, 4.6, 3.8), fill=s.eff_paw),
        ],
    )


def fit_open_book(s: SpeciesSpec) -> SpeciesFit:
    """#38 Hardcover Book — clothbound open book with fanned ivory pages & silk ribbon (0 strokes, 36 fits!)."""
    cx = 128.0
    cy = max(s.shoulder_y + 42.0, s.chest_y + 8.0)

    def cover_shape(dx: float = 0.0, dy: float = 0.0) -> str:
        return (
            f"{move(cx + dx, cy - 11.5 + dy)} {quad(cx - 18.0 + dx, cy - 17.0 + dy, cx - 31.0 + dx, cy - 10.0 + dy)} "
            f"{line(cx - 33.5 + dx, cy + 16.5 + dy)} {quad(cx - 18.0 + dx, cy + 10.0 + dy, cx + dx, cy + 16.0 + dy)} "
            f"{quad(cx + 18.0 + dx, cy + 10.0 + dy, cx + 33.5 + dx, cy + 16.5 + dy)} "
            f"{line(cx + 31.0 + dx, cy - 10.0 + dy)} {quad(cx + 18.0 + dx, cy - 17.0 + dy, cx + dx, cy - 11.5 + dy)} Z"
        )

    # Stacked page block thickness edge peeking beneath open spread
    edge_d = (
        f"{move(cx, cy + 12.2)} {quad(cx - 14.0, cy + 6.5, cx - 28.2, cy + 12.0)} "
        f"{line(cx - 29.0, cy + 14.8)} {quad(cx - 14.0, cy + 9.2, cx, cy + 15.0)} "
        f"{quad(cx + 14.0, cy + 9.2, cx + 29.0, cy + 14.8)} {line(cx + 28.2, cy + 12.0)} "
        f"{quad(cx + 14.0, cy + 6.5, cx, cy + 12.2)} Z"
    )
    page_l = (
        f"{move(cx, cy - 12.0)} {quad(cx - 14.0, cy - 17.5, cx - 26.8, cy - 11.2)} "
        f"{line(cx - 28.0, cy + 12.0)} {quad(cx - 14.0, cy + 6.2, cx, cy + 12.2)} Z"
    )
    page_r = (
        f"{move(cx, cy - 12.0)} {quad(cx + 14.0, cy - 17.5, cx + 26.8, cy - 11.2)} "
        f"{line(cx + 28.0, cy + 12.0)} {quad(cx + 14.0, cy + 6.2, cx, cy + 12.2)} Z"
    )
    gutter_d = f"{move(cx - 3.6, cy - 12.4)} {line(cx + 3.6, cy - 12.4)} {line(cx + 2.8, cy + 12.4)} {line(cx - 2.8, cy + 12.4)} Z"
    # Filled typographic text-line bars on left page + editorial sunset print & caption bars on right
    lines_l = " ".join(
        f"{move(cx - 21.5, cy + dy)} {line(cx - 6.0, cy + dy - 1.2)} {line(cx - 6.0, cy + dy + 0.5)} {line(cx - 21.5, cy + dy + 1.7)} Z"
        for dy in (-6.0, -2.0, 2.0, 6.0)
    )
    thumb_r = f"{move(cx + 6.5, cy - 8.2)} {line(cx + 21.0, cy - 7.0)} {line(cx + 21.5, cy + 1.4)} {line(cx + 6.5, cy + 0.2)} Z"
    sun_r = ellipse_d(cx + 16.5, cy - 3.6, 2.0, 2.0)
    lines_r = " ".join(
        f"{move(cx + 6.5, cy + dy)} {line(cx + 21.5, cy + dy + 1.1)} {line(cx + 21.5, cy + dy + 2.7)} {line(cx + 6.5, cy + dy + 1.6)} Z"
        for dy in (3.2, 6.8)
    )
    # Swallowtail crimson silk ribbon bookmark peeking down from center spine
    ribbon_d = (
        f"{move(cx - 1.6, cy + 11.0)} {line(cx + 2.2, cy + 11.0)} "
        f"{line(cx + 2.8, cy + 25.0)} {line(cx + 0.6, cy + 22.2)} {line(cx - 1.8, cy + 25.0)} Z"
    )
    return SpeciesFit(
        bone_id="torso",
        paths=[
            Prim(d=cover_shape(1.6, 3.6), fill="#2B1823", opacity=0.22),
            Prim(d=ribbon_d, grad=lin_grad(cx - 2, cy + 11, cx + 3, cy + 25, "#D95748", "#9D2E2A")),
            Prim(d=cover_shape(), grad=lin_grad(cx - 32, cy - 14, cx + 32, cy + 16, "#855264", "#553040")),
            Prim(d=edge_d, fill="#D6C6AC"),
            Prim(d=page_l, grad=lin_grad(cx - 28, cy - 14, cx, cy + 12, "#FFFDF7", "#F4E9D6")),
            Prim(d=page_r, grad=lin_grad(cx, cy - 14, cx + 28, cy + 12, "#EFE3CE", "#FBF4E7")),
            Prim(d=gutter_d, fill="#C5B298", opacity=0.45),
            Prim(d=rounded_rect_d(cx - 0.8, cy - 12.2, 1.6, 24.4, 0.6), fill="#8D7568", opacity=0.62),
            Prim(d=lines_l, fill="#8C766D", opacity=0.58),
            Prim(d=thumb_r, grad=lin_grad(cx + 6, cy - 8, cx + 22, cy + 2, "#E38B6A", "#4F7D73")),
            Prim(d=sun_r, fill="#FFF2D6", opacity=0.90),
            Prim(d=lines_r, fill="#8C766D", opacity=0.55),
        ],
    )


def build_wave5b_overrides() -> dict[str, PartDef]:
    """Return upgraded v6.1 lineless gouache PartDefs keyed by part_id."""
    specs = [
        ("jeans_cuffed", "Cuffed Jeans", "bottoms", "hips", (128, 240), fit_jeans_cuffed, []),
        ("hoodie_cozy", "Cozy Raglan Hoodie", "outfit_base", "torso", (128, 198), fit_hoodie_cozy, []),
        ("trench_editorial", "Editorial Trench", "outfit_outer", "torso", (128, 206), fit_trench_editorial, []),
        ("coffee_cup", "Matcha Latte Cup", "prop_hand", "arm_r", (176, 224), fit_coffee_cup, []),
        ("open_book", "Hardcover Book", "prop_hand", "torso", (128, 210), fit_open_book, []),
    ]
    out: dict[str, PartDef] = {}
    for pid, name, slot, bone, anchor, fn, masks in specs:
        fits = {s.species_id: fn(s) for s in ALL_SPECIES}
        out[pid] = PartDef(
            part_id=pid,
            name=name,
            slot=slot,
            bone_id=bone,
            anchor=anchor,
            paths=fits["red_fox"].paths or [],
            clip_mask_ids=masks,
            species_fits=fits,
        )
    return out
