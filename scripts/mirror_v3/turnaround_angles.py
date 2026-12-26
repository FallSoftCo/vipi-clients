"""Coherent multi-perspective turnaround generators: THREE_QUARTER_RIGHT, PROFILE_RIGHT, BACK."""

from __future__ import annotations

import math

from .geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d, tilted_ellipse_d
from .jaw_anchors import get_jaw_anchor, render_jaw_mouth
from .negspace_jaws import two_plane_split_beak
from .pose_frames import draw_shoe_3q_right, draw_shoe_back
from .schema import CREAM_HI, INK_LIGHT, PartDef, Prim, lin_grad, rad_grad, shift_hex, soft_shadow
from .shape_style import _dim_paint as _tint
from .species_registry import SPECIES_LIST, SpeciesSpec
from .turnaround_species_details import (
    add_3q_head_details,
    add_back_head_details,
    add_profile_head_details,
    build_3q_eyes_override,
    build_back_tail_parts,
    build_profile_eyes_override,
    build_profile_nose_override,
    build_profile_tail_parts,
)

FLAGSHIP_TURNAROUND_IDS = ("red_fox", "capybara", "barn_owl", "tuxedo_cat", "cottontail_rabbit", "grizzly_bear", "red_panda", "shiba_inu", "sea_otter", "hedgehog", "emperor_penguin", "tanuki", "snow_leopard", "koala", "corgi", "raven", "fennec_fox", "tree_frog")


def _coat_colors(s: SpeciesSpec) -> tuple[str, str, str]:
    if s.default_outer == "trench_editorial":
        return "#DFC49C", "#C6A478", "#A38055"
    oc = s.outfit_color
    return shift_hex(oc, 0.18), oc, shift_hex(oc, -0.22)


def _ear_3q(s: SpeciesSpec, side: int, tx: float, scale_x: float = 1.0) -> list[Prim]:
    """Asymmetric 3/4 ear: far ear (side=+1) recessed behind cranium & slightly smaller."""
    if s.ear_style == "none":
        return []
    is_far = side > 0
    bx = 128.0 + side * s.ear_base_x * (0.80 if is_far else 1.02) + tx * (0.45 if is_far else 0.15)
    by = s.ear_base_y + (2.0 if is_far else 0.0)
    w = s.ear_w * (0.82 if is_far else 1.0) * scale_x
    h = s.ear_h * (0.88 if is_far else 1.0)
    fc = "fur_primary:-0.12" if is_far else "fur_primary"
    ic = "inner_ear:-0.10" if is_far else "inner_ear"

    if s.ear_style in ("fox_tall", "cat_pointed", "shiba_tri", "corgi_wide", "fennec_giant"):
        tilt = -12.0 if not is_far else 22.0
        tip_x = bx + (w * 0.25 if is_far else -w * 0.18)
        tip_y = by - h
        d_out = f"{move(bx - w * 0.52, by + 8)} {cubic(bx - w * 0.55, by - h * 0.55, tip_x - w * 0.15, tip_y + 2, tip_x, tip_y)} {cubic(tip_x + w * 0.22, tip_y + 2, bx + w * 0.65, by - h * 0.45, bx + w * 0.52, by + 8)} Z"
        prims = [Prim(d=d_out, grad=lin_grad(bx - w, by - h, bx + w, by + 8, f"{fc}:+0.18", fc, f"{fc}:-0.16"))]
        if s.species_id in ("red_fox", "shiba_inu"):
            prims.append(Prim(
                d=f"{move(tip_x - w * 0.26, by - h * 0.52)} {quad(tip_x, tip_y - 1, tip_x + w * 0.28, by - h * 0.46)} {quad(tip_x, by - h * 0.56, tip_x - w * 0.26, by - h * 0.52)} Z",
                fill="#3D2630",
            ))
        if not is_far or s.ear_style != "fennec_giant":
            prims.append(Prim(
                d=f"{move(bx - w * 0.26, by + 3)} {quad(tip_x, tip_y + h * 0.22, bx + w * 0.30, by + 4)} Z",
                fill=ic,
            ))
        return prims

    if s.ear_style == "rabbit_tall":
        return [
            Prim(d=tilted_ellipse_d(bx, by - h * 0.46, w * 0.48, h * 0.52, -8 if not is_far else 14), fill=fc),
            Prim(d=tilted_ellipse_d(bx + (1 if not is_far else -1), by - h * 0.44, w * 0.28, h * 0.36, -8 if not is_far else 14), fill=ic),
        ]

    if s.ear_style == "raven_crest":
        if side < 0:
            return []
        return [
            Prim(
                d=f"{move(116 + tx * 0.4, 68)} {quad(112 + tx * 0.4, 50, 125 + tx * 0.4, 58)} {quad(128 + tx * 0.4, 46, 136 + tx * 0.4, 60)} {quad(142 + tx * 0.4, 52, 139 + tx * 0.4, 68)} Z",
                fill="#474166",
            )
        ]

    if s.ear_style == "owl_tufts":
        return [
            Prim(
                d=f"{move(bx - w * 0.42, by + 8)} {quad(bx + side * w * 0.62, by - h - 5, bx + w * 0.52, by + 8)} Z",
                fill=fc,
            )
        ]

    # Round ears (bear, capybara, panda, tanuki, koala, otter, hedgehog, snow leopard)
    r = w * 0.58
    prims = []
    if s.ear_style == "panda_round":
        prims.append(Prim(d=ellipse_d(bx, by - r * 0.35, r + 2.2, r + 2.0), fill="#F5ECE2" if is_far else "#FFF6EA"))
        prims.append(Prim(d=ellipse_d(bx + (1 if not is_far else -1), by - r * 0.25, r * 0.72, r * 0.68), fill=ic))
    else:
        prims.append(Prim(d=ellipse_d(bx, by - r * 0.35, r, r), fill=fc))
        prims.append(Prim(d=ellipse_d(bx + (2 if not is_far else -1), by - r * 0.25, r * 0.54, r * 0.52), fill=ic))
    return prims


def build_three_quarter_parts(s: SpeciesSpec) -> tuple[list[PartDef], dict[str, str]]:
    """Build cohesive FULL-BODY THREE_QUARTER_RIGHT parts for one species (head, ears, eyes, nose, hat, glasses, scarf, coat, tail, legs, shoes!)."""
    sid = s.species_id
    cx = 128.0
    tx = 10.0  # Unified 3/4 RIGHT head/face yaw offset!
    parts: list[PartDef] = []
    slots: dict[str, str] = {}
    hi, mid, lo = _coat_colors(s)

    def add(slot: str, bone: str, prims: list[Prim], z: int | None = None) -> None:
        pid = f"{slot}_{sid}_3q"
        parts.append(PartDef(pid, f"{s.display_name} 3Q {slot}", slot, bone, (128, 128), prims, base_z=z))
        slots[slot] = pid

    # Ground shadow shifted subtly right
    rx_sh = max(36.0, s.leg_dx + s.foot_rx + 12.0)
    add("shadow_ground", "root", [
        Prim(d=ellipse_d(130.0, 318.5, rx_sh, 9.5), grad=rad_grad(130.0, 318.5, rx_sh, (0.0, "#352233", 0.22), (0.65, "#352233", 0.09), (1.0, "#352233", 0.0))),
    ], z=5)

    # Species-authentic 3/4 RIGHT tail projecting cleanly behind left hip!
    hx_t = cx - s.hip_hw * 0.72
    hy_t = s.hip_y - 6.0
    if sid == "cottontail_rabbit":
        # Plush scalloped cotton-puff bunny tail!
        tx_r, ty_r = hx_t - 6.0, hy_t + 2.0
        add("tail", "tail", [
            Prim(
                d=f"{move(tx_r - 12, ty_r + 1)} {cubic(tx_r - 16, ty_r - 12, tx_r - 3, ty_r - 18, tx_r + 5, ty_r - 10)} {cubic(tx_r + 14, ty_r - 11, tx_r + 16, ty_r + 4, tx_r + 8, ty_r + 10)} {cubic(tx_r + 4, ty_r + 16, tx_r - 10, ty_r + 14, tx_r - 12, ty_r + 1)} Z",
                grad=rad_grad(tx_r - 3, ty_r - 4, 16.0, (0.0, "#FFFFFF", 1.0), (0.72, "#F6EFE6", 1.0), (1.0, "#E2D5C8", 1.0)),
            ),
        ], z=25)
    elif sid == "grizzly_bear":
        # Plush rounded bear nub tail with soft sunlit shading!
        add("tail", "tail", [
            Prim(d=ellipse_d(hx_t - 4, hy_t + 3, 10.5, 10.0), grad=rad_grad(hx_t - 7, hy_t, 12.0, (0.0, "fur_primary:+0.16", 1.0), (0.72, "fur_primary", 1.0), (1.0, "fur_primary:-0.20", 1.0))),
        ], z=25)
    elif sid == "corgi":
        add("tail", "tail", [Prim(d=ellipse_d(hx_t - 4, hy_t + 2, 11.5, 11.0), fill=s.fur_secondary)], z=25)
    elif sid == "shiba_inu":
        # Signature Shiba curled donut tail gets plush cream gradient!
        add("tail", "tail", [
            Prim(d=f"{move(hx_t + 2, hy_t)} {cubic(hx_t - 28, hy_t - 6, hx_t - 32, hy_t - 44, hx_t - 6, hy_t - 44)} {cubic(hx_t + 12, hy_t - 42, hx_t + 12, hy_t - 18, hx_t - 4, hy_t - 18)} {cubic(hx_t - 12, hy_t - 18, hx_t - 10, hy_t - 8, hx_t + 6, hy_t - 8)} Z", grad=lin_grad(hx_t - 28, hy_t - 44, hx_t + 10, hy_t, "fur_primary:+0.18", "fur_primary", "fur_primary:-0.16")),
            Prim(d=tilted_ellipse_d(hx_t - 14, hy_t - 26, 7.5, 4.5, -35), fill=s.fur_secondary),
        ], z=25)
    elif sid == "tuxedo_cat":
        # Slender curved tuxedo cat tail with silky plush white tip!
        add("tail", "tail", [
            Prim(d=f"{move(hx_t + 2, hy_t)} {cubic(hx_t - 30, hy_t + 4, hx_t - 46, hy_t - 24, hx_t - 32, hy_t - 58)} {cubic(hx_t - 26, hy_t - 68, hx_t - 16, hy_t - 62, hx_t - 22, hy_t - 48)} {cubic(hx_t - 30, hy_t - 24, hx_t - 16, hy_t - 6, hx_t + 6, hy_t - 8)} Z", grad=lin_grad(hx_t - 42, hy_t - 64, hx_t + 6, hy_t, "fur_primary:+0.14", "fur_primary", "fur_primary:-0.16")),
            Prim(d=f"{move(hx_t - 35.5, hy_t - 47)} {cubic(hx_t - 34, hy_t - 60, hx_t - 27, hy_t - 67, hx_t - 21.5, hy_t - 63)} {cubic(hx_t - 18, hy_t - 58, hx_t - 20.5, hy_t - 49, hx_t - 25.5, hy_t - 43)} {cubic(hx_t - 29, hy_t - 46, hx_t - 32.5, hy_t - 48, hx_t - 35.5, hy_t - 47)} Z", grad=lin_grad(hx_t - 36, hy_t - 64, hx_t - 20, hy_t - 44, "#FFFDF8", "#FFF7EC", "#E8E0D5")),
        ], z=25)
    elif sid == "sea_otter":
        # Sleek low-slung plush rudder tail with warm gradient!
        add("tail", "tail", [
            Prim(d=f"{move(hx_t + 4, hy_t - 2)} {cubic(hx_t - 36, hy_t + 10, hx_t - 46, hy_t + 36, hx_t - 16, hy_t + 40)} {cubic(hx_t - 6, hy_t + 24, hx_t, hy_t + 10, hx_t + 8, hy_t + 2)} Z", grad=lin_grad(hx_t - 40, hy_t, hx_t + 6, hy_t + 40, "fur_primary:+0.14", "fur_primary", "fur_primary:-0.20")),
        ], z=25)
    elif sid in ("red_fox", "red_panda", "tanuki", "snow_leopard", "fennec_fox"):
        d_tail = f"{move(hx_t + 4, hy_t)} {cubic(hx_t - 44, hy_t - 8, hx_t - 58, hy_t - 52, hx_t - 30, hy_t - 72)} {cubic(hx_t - 10, hy_t - 60, hx_t - 8, hy_t - 22, hx_t + 8, hy_t - 10)} Z"
        tp = [Prim(d=d_tail, grad=lin_grad(hx_t - 52, hy_t - 70, hx_t + 6, hy_t, "fur_primary:+0.16", "fur_primary", "fur_primary:-0.18"))]
        if sid == "red_fox":
            tp.append(Prim(d=f"{move(hx_t - 43, hy_t - 44)} {cubic(hx_t - 46, hy_t - 60, hx_t - 38, hy_t - 68, hx_t - 30, hy_t - 72)} {cubic(hx_t - 18, hy_t - 64, hx_t - 16, hy_t - 50, hx_t - 22, hy_t - 40)} Z", fill=s.fur_secondary))
        elif sid == "fennec_fox":
            tp.append(Prim(d=tilted_ellipse_d(hx_t - 32, hy_t - 56, 9.5, 6.0, -24), fill="#3E2A2A"))
        elif sid == "red_panda":
            for ox, oy in ((-22, -20), (-31, -36), (-35, -52)):
                tp.append(Prim(d=tilted_ellipse_d(hx_t + ox, hy_t + oy, 11.5, 4.2, -24), fill="#F2CAA0"))
            tp.append(Prim(d=tilted_ellipse_d(hx_t - 33, hy_t - 65, 9.0, 5.8, -18), fill="#3E2826"))
        elif sid == "tanuki":
            for ox, oy in ((-20, -18), (-28, -36), (-29, -52)):
                tp.append(Prim(d=tilted_ellipse_d(hx_t + ox, hy_t + oy, 9.6, 3.8, -24), fill="#44302A"))
            tp.append(Prim(d=tilted_ellipse_d(hx_t - 32, hy_t - 64, 8.6, 5.4, -18), fill="#33221E"))
        elif sid == "snow_leopard":
            for ox, oy in ((-24, -14), (-36, -32), (-36, -52)):
                tp.append(Prim(d=ellipse_d(hx_t + ox, hy_t + oy, 4.5, 3.4), fill="#59535C", opacity=0.72))
        add("tail", "tail", tp, z=25)

    # Far arm (camera-far right shoulder peeking behind turned torso with subtle forward bend!)
    if not s.is_bird:
        far_sx = cx + s.shoulder_hw * 0.62
        far_sy = s.shoulder_y + 5.0
        far_ex = far_sx + 10.0
        far_ey = far_sy + s.arm_len * 0.50
        far_wx = far_ex + 7.0
        far_wy = far_sy + s.arm_len
        add("arm_r", "arm_r", [
            Prim(
                d=f"{move(far_sx - 5, far_sy - 2)} {cubic(far_sx + 11, far_sy + 4, far_ex + 10, far_ey - 4, far_wx + 6, far_wy)} {line(far_wx - 8, far_wy)} {cubic(far_ex - 6, far_ey + 4, far_sx - 8, far_sy + 18, far_sx - 5, far_sy - 2)} Z",
                fill=_tint(lo, -0.10),
            ),
            Prim(d=ellipse_d(far_wx, far_wy + 2.5, s.arm_w_end * 0.94, s.arm_w_end * 0.88), fill=_tint(s.eff_paw, -0.14)),
        ], z=30)

    # Bare organic master torso & flat-grounded bare legs (visible when outfit/bottoms removed!)
    if sid in ("red_fox", "capybara", "barn_owl", "tuxedo_cat", "cottontail_rabbit", "grizzly_bear", "sea_otter", "corgi", "red_panda", "shiba_inu", "emperor_penguin", "hedgehog", "raven", "tanuki", "koala", "snow_leopard", "fennec_fox", "tree_frog"):
        if sid == "red_fox":
            from .wardrobe.angles.red_fox_master import red_fox_bare_legs_and_feet as _legs, red_fox_bare_torso as _torso
        elif sid == "capybara":
            from .wardrobe.angles.capybara_master import capybara_bare_legs_and_feet as _legs, capybara_bare_torso as _torso
        elif sid == "barn_owl":
            from .wardrobe.angles.barn_owl_master import barn_owl_bare_legs_and_feet as _legs, barn_owl_bare_torso as _torso, owl_tail_fan_prims

            add("tail", "tail", owl_tail_fan_prims("3q"), z=25)
        elif sid == "tuxedo_cat":
            from .wardrobe.angles.tuxedo_cat_master import tuxedo_cat_bare_legs_and_feet as _legs, tuxedo_cat_bare_torso as _torso
        elif sid == "cottontail_rabbit":
            from .wardrobe.angles.cottontail_rabbit_master import rabbit_bare_legs_and_feet as _legs, rabbit_bare_torso as _torso
        elif sid == "grizzly_bear":
            from .wardrobe.angles.grizzly_bear_master import bear_bare_legs_and_feet as _legs, bear_bare_torso as _torso
        elif sid == "corgi":
            from .wardrobe.angles.corgi_master import corgi_bare_legs_and_feet as _legs, corgi_bare_torso as _torso
        elif sid == "red_panda":
            from .wardrobe.angles.red_panda_master import rp_bare_legs_and_feet as _legs, rp_bare_torso as _torso
        elif sid == "shiba_inu":
            from .wardrobe.angles.shiba_inu_master import shiba_bare_legs_and_feet as _legs, shiba_bare_torso as _torso
        elif sid == "emperor_penguin":
            from .wardrobe.angles.emperor_penguin_master import penguin_bare_legs_and_feet as _legs, penguin_bare_torso as _torso
        elif sid == "hedgehog":
            from .wardrobe.angles.hedgehog_master import hedgehog_bare_legs_and_feet as _legs, hedgehog_bare_torso as _torso
        elif sid == "raven":
            from .wardrobe.angles.raven_master import raven_bare_legs_and_feet as _legs, raven_bare_torso as _torso
        elif sid == "tanuki":
            from .wardrobe.angles.tanuki_master import tanuki_bare_legs_and_feet as _legs, tanuki_bare_torso as _torso
        elif sid == "koala":
            from .wardrobe.angles.koala_master import koala_bare_legs_and_feet as _legs, koala_bare_torso as _torso
        elif sid == "snow_leopard":
            from .wardrobe.angles.snow_leopard_master import snow_leopard_bare_legs_and_feet as _legs, snow_leopard_bare_torso as _torso
        elif sid == "fennec_fox":
            from .wardrobe.angles.fennec_fox_master import fennec_bare_legs_and_feet as _legs, fennec_bare_torso as _torso
        elif sid == "tree_frog":
            from .wardrobe.angles.tree_frog_master import frog_bare_legs_and_feet as _legs, frog_bare_torso as _torso
        else:
            from .wardrobe.angles.sea_otter_master import otter_bare_legs_and_feet as _legs, otter_bare_torso as _torso

        add("leg_l", "hips", _legs(s, "3q"), z=34)
        add("torso", "torso", _torso(s, "3q"), z=40)

    # 3/4 RIGHT legs & coherent 3/4 RIGHT shoes!
    use_jeans = sid not in ("emperor_penguin", "tree_frog")
    shoe_col = "#E68A3E" if sid == "emperor_penguin" else "#E8926E" if sid == "tree_frog" else "accent_primary"
    l_prims: list[Prim] = []
    # Back leg (left side, cooler!)
    lx = cx - s.leg_dx + 1.0
    rx = cx + s.leg_dx - 1.0
    l_col = "#4E6684" if use_jeans else _tint(s.fur_primary, -0.12)
    r_col = "#647E9E" if use_jeans else "fur_primary"
    if sid in ("emperor_penguin", "tree_frog"):
        l_prims = []
        add("bottoms", "hips", l_prims, z=38)
    else:
        l_prims.append(Prim(d=rounded_rect_d(lx - 10, s.leg_top_y, 20, (308 if sid in ("red_fox", "capybara", "barn_owl", "tuxedo_cat", "cottontail_rabbit", "grizzly_bear", "sea_otter", "corgi", "red_panda", "shiba_inu", "hedgehog", "raven", "tanuki", "koala", "snow_leopard", "fennec_fox", "tree_frog") else 304) - s.leg_top_y, 8), fill=l_col))
        if use_jeans:
            cuff_y_b = 301 if sid in ("red_fox", "capybara", "barn_owl", "tuxedo_cat", "cottontail_rabbit", "grizzly_bear", "sea_otter", "corgi", "red_panda", "shiba_inu", "hedgehog", "raven", "tanuki", "koala", "snow_leopard", "fennec_fox", "tree_frog") else 298
            l_prims.append(Prim(d=rounded_rect_d(lx - 11.5, cuff_y_b, 23, 7.5, 3), fill="#BAC4CE"))
            back_sole_y = 318.0 if sid in ("red_fox", "capybara", "barn_owl", "tuxedo_cat", "cottontail_rabbit", "grizzly_bear", "sea_otter", "corgi", "red_panda", "shiba_inu", "hedgehog", "raven", "tanuki", "koala", "snow_leopard", "fennec_fox", "tree_frog") else 314.5
            back_sc = 1.0 if sid in ("red_fox", "capybara", "barn_owl", "tuxedo_cat", "cottontail_rabbit", "grizzly_bear", "sea_otter", "corgi", "red_panda", "shiba_inu", "hedgehog", "raven", "tanuki", "koala", "snow_leopard", "fennec_fox", "tree_frog") else 0.95
            if sid not in ("red_fox", "capybara", "barn_owl", "tuxedo_cat", "cottontail_rabbit", "grizzly_bear", "sea_otter", "corgi", "red_panda", "shiba_inu", "hedgehog", "raven", "tanuki", "koala", "snow_leopard", "fennec_fox", "tree_frog"):
                l_prims.extend(draw_shoe_3q_right(lx + 3.0, back_sole_y, s.foot_rx + 1.5, 12.5, 0.0, _tint(shoe_col, -0.12), scale=back_sc))
            # Pelvis bridge shifted slightly right!
            hw = s.hip_hw - 3.5
            l_prims.append(Prim(d=rounded_rect_d(cx - hw + 2, s.waist_y + 3, hw * 2, max(20.0, s.crotch_y - s.waist_y + 4), 8), fill="#526C8B"))
            l_prims.append(Prim(d=f"{move(cx + 8, s.waist_y + 5)} {line(cx + 8, s.crotch_y + 2)}", stroke=INK_LIGHT, sw=1.2, opacity=0.35))
        else:
            l_prims.append(Prim(d=ellipse_d(lx + 3.5, 310.0, s.foot_rx * 0.94, s.foot_ry), fill=_tint(shoe_col, -0.12)))
        # Front leg (right side, brighter!)
        l_prims.append(Prim(d=rounded_rect_d(rx - 10.5, s.leg_top_y, 21, 308 - s.leg_top_y, 8), fill=r_col))
        if use_jeans:
            l_prims.append(Prim(d=rounded_rect_d(rx - 12, 301, 24, 7.5, 3), fill="#D4DCE2"))
            if sid not in ("red_fox", "capybara", "barn_owl", "tuxedo_cat", "cottontail_rabbit", "grizzly_bear", "sea_otter", "corgi", "red_panda", "shiba_inu", "hedgehog", "raven", "tanuki", "koala", "snow_leopard", "fennec_fox", "tree_frog"):
                l_prims.extend(draw_shoe_3q_right(rx + 4.0, 318.0, s.foot_rx + 1.8, 13.0, 0.0, shoe_col, scale=1.0))
        else:
            l_prims.append(Prim(d=ellipse_d(rx + 4.5, 313.5, s.foot_rx, s.foot_ry), fill=shoe_col))
        add("bottoms", "hips", l_prims, z=38)

    # 3/4 RIGHT Torso & Outerwear — natural anatomical S-curve posture (gentle chest projection, slight waist curve, softly flared hem!)
    sh = s.shoulder_hw * 0.90
    hh = s.hip_hw * 0.98
    ny = s.neck_y + 1.0
    hem_y = s.crotch_y + (22.0 if s.default_outer == "trench_editorial" else 6.0)
    coat_d = (
        f"{move(cx - s.neck_hw - 3, ny)} "
        f"{cubic(cx - sh - 2, s.shoulder_y + 2, cx - hh + 4, s.chest_y + 10, cx - hh - 4, hem_y)} "
        f"{quad(cx + 8, hem_y + 7, cx + hh + 5, hem_y)} "
        f"{cubic(cx + hh + 8, s.chest_y + 18, cx + sh + 8, s.shoulder_y + 12, cx + s.neck_hw - 2, ny)} Z"
    )
    t_prims: list[Prim] = [
        Prim(d=coat_d, grad=lin_grad(cx - hh, ny, cx + hh + 4, hem_y, hi, mid, lo)),
        # Crisp cool-plum under-chin neck cast-shadow wedge!
        Prim(d=f"{move(cx - s.neck_hw, ny)} {quad(cx + 4, ny + 14, cx + s.neck_hw + 2, ny)} Z", fill="#3E2735", opacity=0.22),
    ]
    if s.default_outer == "trench_editorial":
        # Open placket & lapels shifted +10px right to match turned chest!
        t_prims.append(Prim(d=rounded_rect_d(cx + 3, ny + 12, 11, hem_y - ny - 10, 2), fill="#723D4E"))
        t_prims.append(Prim(d=f"{move(cx - 8, ny + 2)} {line(cx - 2, ny + 26)} {line(cx + 6, ny + 32)} {line(cx + 6, ny + 12)} Z", fill="#E5CEAA"))
        t_prims.append(Prim(d=f"{move(cx + 18, ny + 2)} {line(cx + 19, ny + 26)} {line(cx + 12, ny + 32)} {line(cx + 12, ny + 12)} Z", fill="#D3B688"))
        t_prims.append(Prim(d=rounded_rect_d(cx - hh - 1, s.waist_y - 3, hh * 2 + 2, 8.5, 4), fill="#B59164"))
        t_prims.append(Prim(d=rounded_rect_d(cx + 2, s.waist_y - 4.5, 10, 10.5, 3.5), fill="#C9A87C"))
        t_prims.append(Prim(d=ellipse_d(cx - 3, s.waist_y + 15, 2.6, 2.6), fill="#5B3F33"))
        t_prims.append(Prim(d=ellipse_d(cx + 18, s.waist_y + 15, 2.6, 2.6), fill="#5B3F33"))
    else:
        # Hoodie drawstrings & pocket shifted +9px right!
        t_prims.append(Prim(d=rounded_rect_d(cx - hh * 0.35, hem_y - 26, hh * 1.15, 18, 6), fill=lo))
        t_prims.append(Prim(d=f"{move(cx + 2, ny + 10)} {quad(cx + 2, ny + 22, cx + 4, ny + 31)} {move(cx + 14, ny + 10)} {quad(cx + 15, ny + 20, cx + 14, ny + 29)}", stroke=CREAM_HI, sw=2.0))
        t_prims.append(Prim(d=rounded_rect_d(cx - hh + 2, hem_y - 8, hh * 2 - 2, 8, 3), fill=lo))
    add("outfit_base", "torso", t_prims, z=50)

    # Near arm (camera-near left side, natural relaxed shoulder-to-elbow-to-wrist bend!)
    if sid in ("red_fox", "capybara", "barn_owl", "tuxedo_cat", "cottontail_rabbit", "grizzly_bear", "sea_otter", "corgi", "red_panda", "shiba_inu", "emperor_penguin", "hedgehog", "raven", "tanuki", "koala", "snow_leopard", "fennec_fox", "tree_frog"):
        if sid == "red_fox":
            from .wardrobe.angles.red_fox_master import red_fox_bare_arms as _arms
        elif sid == "capybara":
            from .wardrobe.angles.capybara_master import capybara_bare_arms as _arms
        elif sid == "barn_owl":
            from .wardrobe.angles.barn_owl_master import barn_owl_bare_wings as _arms
        elif sid == "tuxedo_cat":
            from .wardrobe.angles.tuxedo_cat_master import tuxedo_cat_bare_arms as _arms
        elif sid == "cottontail_rabbit":
            from .wardrobe.angles.cottontail_rabbit_master import rabbit_bare_arms as _arms
        elif sid == "grizzly_bear":
            from .wardrobe.angles.grizzly_bear_master import bear_bare_arms as _arms
        elif sid == "corgi":
            from .wardrobe.angles.corgi_master import corgi_bare_arms as _arms
        elif sid == "red_panda":
            from .wardrobe.angles.red_panda_master import rp_bare_arms as _arms
        elif sid == "shiba_inu":
            from .wardrobe.angles.shiba_inu_master import shiba_bare_arms as _arms
        elif sid == "emperor_penguin":
            from .wardrobe.angles.emperor_penguin_master import penguin_bare_arms as _arms
        elif sid == "hedgehog":
            from .wardrobe.angles.hedgehog_master import hedgehog_bare_arms as _arms
        elif sid == "raven":
            from .wardrobe.angles.raven_master import raven_bare_arms as _arms
        elif sid == "tanuki":
            from .wardrobe.angles.tanuki_master import tanuki_bare_arms as _arms
        elif sid == "koala":
            from .wardrobe.angles.koala_master import koala_bare_arms as _arms
        elif sid == "snow_leopard":
            from .wardrobe.angles.snow_leopard_master import snow_leopard_bare_arms as _arms
        elif sid == "fennec_fox":
            from .wardrobe.angles.fennec_fox_master import fennec_bare_arms as _arms
        elif sid == "tree_frog":
            from .wardrobe.angles.tree_frog_master import frog_bare_arms as _arms
        else:
            from .wardrobe.angles.sea_otter_master import otter_bare_arms as _arms

        m_a = _arms(s, "3q")
        add("arm_r", "arm_r", [p for p in m_a if p.bone_id == "arm_r"], z=30)
        add("arm_l", "arm_l", [p for p in m_a if p.bone_id == "arm_l"], z=54)
    elif not s.is_bird:
        nx_s = cx - sh * 0.44
        ny_s = s.shoulder_y + 7.0
        ex = nx_s - 6.0
        ey_a = ny_s + s.arm_len * 0.48
        wx = ex + 10.0
        wy = ny_s + s.arm_len - 2.0
        add("arm_l", "arm_l", [
            Prim(
                d=f"{move(nx_s - 8, ny_s - 3)} {cubic(nx_s - 15, ny_s + 14, ex - 10, ey_a + 6, wx - 8, wy)} {line(wx + 8, wy)} {cubic(ex + 9, ey_a + 4, nx_s + 12, ny_s + 12, nx_s + 6, ny_s - 3)} Z",
                grad=lin_grad(ex - 10, ny_s, wx + 8, wy, hi, mid, lo),
            ),
            Prim(d=f"{move(ex + 3, ey_a - 2)} {quad(ex + 8, ey_a + 3, ex + 2, ey_a + 7)} Z", fill=lo, opacity=0.38),
            Prim(d=rounded_rect_d(wx - 9.5, wy - 4.0, 19.0, 6.5, 3.0), fill=lo),
            Prim(d=ellipse_d(wx + 1.0, wy + 5.0, s.arm_w_end + 1.4, s.arm_w_end + 0.3), fill=s.eff_paw),
        ], z=54)
    else:
        add("arm_l", "arm_l", [
            Prim(d=f"{move(cx - 22, s.shoulder_y + 8)} {cubic(cx - 32, s.chest_y + 18, cx - 12, s.crotch_y + 4, cx + 4, s.chest_y + 20)} {cubic(cx + 8, s.shoulder_y + 14, cx - 6, s.shoulder_y, cx - 22, s.shoulder_y + 8)} Z", grad=lin_grad(cx - 28, s.shoulder_y, cx + 4, s.crotch_y, "fur_primary:+0.16", "fur_primary", "fur_primary:-0.20")),
        ], z=54)

    # Scarf wrapping 3/4 right neck cleanly with knit fold & gold tassel fringe!
    if s.default_scarf:
        nw = s.neck_hw + 9.5
        add("scarf", "scarf", [
            Prim(d=f"{move(cx + 10, ny + 10)} {cubic(cx + 19, ny + 26, cx + 23, ny + 44, cx + 20, ny + 54)} {line(cx + 6, ny + 54)} {cubic(cx + 8, ny + 42, cx + 6, ny + 24, cx + 1, ny + 10)} Z", fill="accent_primary:-0.08", shadow=soft_shadow(0, 2, 3, 0.16)),
            Prim(d=f"{move(cx + 7, ny + 42)} {line(cx + 21, ny + 41)}", stroke="accent_secondary", sw=3.2),
            *[Prim(d=f"{move(cx + 8.5 + k * 3.5, ny + 46)} {line(cx + 8.5 + k * 3.5, ny + 53)}", stroke="accent_secondary", sw=1.8) for k in range(4)],
            Prim(d=rounded_rect_d(cx - nw + 1, ny - 1, nw * 2 + 2, 19, 9.5), grad=lin_grad(cx - nw, ny, cx + nw, ny + 19, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.24"), shadow=soft_shadow(0, 2, 3, 0.16)),
            Prim(d=rounded_rect_d(cx - nw + 8, ny + 1, nw * 1.45, 5, 2.5), fill="accent_primary:+0.36", opacity=0.45),
        ], z=58)

    # Ears: far ear behind head (`z=59`), near ear beside/front (`z=63`)
    if s.ear_style != "none":
        add("ears_back", "ear_r", _ear_3q(s, 1, tx), z=59)
        add("ears_front", "ear_l", _ear_3q(s, -1, tx), z=63)

    # Asymmetric 3/4 RIGHT cranium!
    ht, hc, rx = s.head_top_y, s.head_y_cheek, s.head_rx_cheek
    h_prims: list[Prim] = []
    if sid == "hedgehog":
        # Iconic cream-tipped quill back-crest behind 3/4 hedgehog skull!
        qpts: list[tuple[float, float]] = []
        for i in range(9):
            ang = math.radians(-218 + i * (145.0 / 8.0))
            r_t = 62.0 if 1 <= i <= 7 else 55.0
            qpts.append((cx - 8 + math.cos(ang) * r_t, 118 + math.sin(ang) * r_t))
            if i < 8:
                am = math.radians(-218 + (i + 0.5) * (145.0 / 8.0))
                qpts.append((cx - 8 + math.cos(am) * 48.0, 118 + math.sin(am) * 48.0))
        qd = move(*qpts[0]) + " " + " ".join(line(*p) for p in qpts[1:]) + f" {line(cx - 8, 152)} Z"
        h_prims.append(Prim(d=qd, fill="#6B4B3B"))
    if sid == "tree_frog":
        # Iconic perched golden-rimmed eye bumps atop 3/4 frog head!
        h_prims.append(Prim(d=ellipse_d(cx + 22, s.eye_y + 2, 13.5, 13.5), fill="fur_primary:-0.08"))
        h_prims.append(Prim(d=ellipse_d(cx - 6, s.eye_y + 2, 14.5, 14.5), fill="fur_primary"))
    head_d = (
        f"{move(cx - 2, ht)} "
        f"{cubic(cx + rx * 0.68, ht, cx + rx * 0.88, s.head_y_upper - 2, cx + rx * 0.82, s.head_y_upper + 14)} "
        f"{cubic(cx + rx * 1.02, hc - 4, cx + rx * 0.96, s.head_y_jaw, cx + 12, s.chin_y)} "
        f"{cubic(cx - 22, s.chin_y, cx - rx * 0.98, s.head_y_jaw + 2, cx - rx * 0.96, hc - 2)} "
        f"{cubic(cx - rx * 1.02, s.head_y_upper + 4, cx - rx * 0.72, ht, cx - 2, ht)} Z"
    )
    h_prims.append(Prim(d=head_d, grad=lin_grad(cx - rx * 0.7, ht, cx + rx * 0.8, s.chin_y, "fur_primary:+0.24", "fur_primary", "fur_primary:-0.16"), shadow=soft_shadow(0, 4, 5, 0.16)))
    if sid == "grizzly_bear":
        # Subtle warm grizzly crown fur tuft & forehead sunlit warmth!
        h_prims.append(Prim(d=f"{move(cx - 5, ht + 3)} {quad(cx - 1, ht - 6.5, cx + 5, ht + 1)} {quad(cx + 9, ht - 5.0, cx + 14, ht + 3)} Z", fill="fur_primary:+0.08"))
    if sid in ("red_fox", "shiba_inu", "corgi", "fennec_fox", "red_panda", "tuxedo_cat", "cottontail_rabbit", "sea_otter", "hedgehog"):
        h_prims.append(Prim(
            d=f"{move(cx + 8, s.nose_y - 10)} {cubic(cx + 28, s.nose_y - 8, cx + rx * 0.88, hc + 4, cx + 12, s.chin_y - 1)} {cubic(cx - 18, s.chin_y - 1, cx - rx * 0.82, hc + 4, cx + 8, s.nose_y - 10)} Z",
            fill=s.fur_secondary,
        ))
    if sid == "red_panda":
        # Lush arched cream cheek/muzzle blaze, chestnut teardrop mask, cream brow spots!
        h_prims.append(Prim(d=tilted_ellipse_d(cx - 4, s.eye_y + 13, 6.8, 10.5, -10), fill="#7D3324", opacity=0.88))
        h_prims.append(Prim(d=ellipse_d(cx - 4, s.eye_y - 11, 5.2, 3.0), fill="#FFF6E8"))
        h_prims.append(Prim(d=ellipse_d(cx + 23, s.eye_y - 10, 4.4, 2.6), fill="#FFF6E8"))
    elif sid == "shiba_inu":
        # Signature Shiba maro cream eyebrow dots + sunlit crown tuft!
        h_prims.append(Prim(d=f"{move(cx - 5, ht + 3)} {quad(cx - 1, ht - 6.5, cx + 5, ht + 1)} {quad(cx + 9, ht - 4.5, cx + 13, ht + 3)} Z", fill="fur_primary:+0.10"))
        h_prims.append(Prim(d=ellipse_d(cx - 4, s.eye_y - 13.5, 4.8, 3.0), fill="#FFF6E8"))
        h_prims.append(Prim(d=ellipse_d(cx + 23, s.eye_y - 12.5, 4.0, 2.6), fill="#FFF6E8"))
    elif sid == "sea_otter":
        # Signature full velvet cream mask framing eyes & muzzle in 3/4 R!
        h_prims.append(Prim(d=ellipse_d(cx + 9.0, s.eye_y + 10.0, 29.0, 24.5), grad=rad_grad(cx + 11.0, s.eye_y + 6.0, 31.0, (0.0, "#F9EFE4", 1.0), (0.76, "#ECD8C3", 1.0), (1.0, "#C9AB91", 0.0))))
    elif sid == "hedgehog":
        # Subtle layered cream-tipped inner quill sheen + soft cream hedgehog face framing eyes!
        iqpts: list[tuple[float, float]] = []
        for i in range(7):
            ang = math.radians(-210 + i * (130.0 / 6.0))
            r_t = 57.5 if 1 <= i <= 5 else 49.0
            iqpts.append((cx - 8 + math.cos(ang) * r_t, 118 + math.sin(ang) * r_t))
            if i < 6:
                am = math.radians(-210 + (i + 0.5) * (130.0 / 6.0))
                iqpts.append((cx - 8 + math.cos(am) * 46.5, 118 + math.sin(am) * 46.5))
        h_prims.append(Prim(d=move(*iqpts[0]) + " " + " ".join(line(*p) for p in iqpts[1:]) + f" {line(cx - 8, 146)} Z", fill="#8A6650", opacity=0.45))
        h_prims.append(Prim(d=ellipse_d(cx + 10.0, s.eye_y + 8.0, 28.0, 24.5), grad=rad_grad(cx + 12.0, s.eye_y + 5.0, 30.0, (0.0, "#FFFBF4", 1.0), (0.82, "#F2E2CE", 1.0), (1.0, "#E4CEB4", 0.96))))
    elif sid == "tanuki":
        h_prims.append(Prim(d=ellipse_d(cx + 12, s.nose_y + 7.0, 24.0, 15.5), fill=s.fur_secondary, opacity=0.92))
        h_prims.append(Prim(d=tilted_ellipse_d(cx - 4, s.eye_y + 1, 13.5, 11.0, -8), fill="#44302A", opacity=0.92))
        h_prims.append(Prim(d=tilted_ellipse_d(cx + 24, s.eye_y + 1, 10.8, 9.8, 8), fill="#44302A", opacity=0.92))
    elif sid == "snow_leopard":
        for ox, oy in ((-18, 92), (10, 82), (24, 92), (-28, 122)):
            h_prims.append(Prim(d=ellipse_d(cx + ox, oy, 3.6, 2.6), fill="#5A555E", opacity=0.58))
    elif sid == "barn_owl":
        # Cinnamon scalloped rim framing the luminous heart-shaped facial disc!
        h_prims.append(Prim(d=ellipse_d(cx + 8.0, s.eye_y + 4.0, 36.2, 38.0), fill="#9A6A46", opacity=0.45))
        h_prims.append(Prim(
            d=ellipse_d(cx + 8.0, s.eye_y + 4.0, 34.0, 36.0),
            grad=rad_grad(cx + 10, s.eye_y + 2, 36, (0.0, "#FFFBF3", 1.0), (0.82, "#F6E9D8", 1.0), (1.0, "#DFC1A3", 1.0)),
        ))
    elif sid == "emperor_penguin":
        # Sleek Emperor Penguin cheek mask with warm golden-apricot ear-patch crescent!
        h_prims.append(Prim(d=tilted_ellipse_d(cx + 10, s.eye_y + 12, 19.5, 24.5, -10), grad=lin_grad(cx + 4, s.eye_y - 10, cx + 24, s.eye_y + 34, "#FFE68F", "#F2A84B", "#D97F36")))
        h_prims.append(Prim(d=tilted_ellipse_d(cx + 14, s.eye_y + 10, 17.5, 21.5, -8), fill="#FFFBF2"))
    elif sid == "raven":
        h_prims.append(Prim(d=ellipse_d(cx + 10, s.eye_y + 4, 30, 22), fill="#5B567E", opacity=0.78))
    add_3q_head_details(s, cx, ht, h_prims)
    add("head", "head", h_prims, z=60)

    # 3/4 RIGHT Eyes (near eye larger, far eye shifted right & foreshortened 0.82x!)
    ey = s.eye_y
    near_ex, far_ex = (cx - 6.0, cx + 22.0) if sid == "tree_frog" else (cx - 4.0, cx + 24.0)
    e_prims: list[Prim] = []
    override_3q = build_3q_eyes_override(s, near_ex, far_ex, ey)
    if override_3q is not None:
        e_prims.extend(override_3q)
    elif sid == "tree_frog":
        for ex, sc in ((near_ex, 1.0), (far_ex, 0.88)):
            er = 9.0 * sc
            e_prims.append(Prim(d=ellipse_d(ex, ey, er, er * 0.96), fill="#EFE0A4"))
            e_prims.append(Prim(d=ellipse_d(ex + 1, ey, er * 0.56, er * 0.58), fill="#2B1C25"))
            e_prims.append(Prim(d=ellipse_d(ex - 1.5, ey - 2.0, er * 0.24, er * 0.20), fill=CREAM_HI))
    elif sid == "capybara":
        for ex, sc in ((near_ex, 1.0), (far_ex, 0.82)):
            er = 7.0 * sc
            e_prims.append(Prim(d=ellipse_d(ex, ey, er, er * 0.68), fill=INK_LIGHT))
            e_prims.append(Prim(d=f"{move(ex - er - 1, ey - 2)} {quad(ex, ey - er * 0.9, ex + er + 1, ey - 2)}", stroke=INK_LIGHT, sw=2.4))
            e_prims.append(Prim(d=ellipse_d(ex - 1.8, ey - 1.0, 1.6, 1.4), fill=CREAM_HI))
    elif sid == "barn_owl":
        # Signature luminous amber-gold Barn Owl iris gradients!
        for ex, sc in ((near_ex, 1.0), (far_ex, 0.84)):
            er = 9.2 * s.eye_scale * sc
            e_prims.append(Prim(d=ellipse_d(ex, ey, er, er), grad=rad_grad(ex, ey - 1.0, er, (0.0, "#F0C872", 1.0), (0.68, "#C3883B", 1.0), (1.0, "#6E4726", 1.0))))
            e_prims.append(Prim(d=ellipse_d(ex, ey, er * 0.62, er * 0.64), fill="#2B1B26"))
            e_prims.append(Prim(d=ellipse_d(ex - er * 0.24, ey - er * 0.24, er * 0.22, er * 0.19), fill=CREAM_HI, opacity=0.86))
    elif sid == "tuxedo_cat":
        # Luminous sage-emerald feline iris gradients!
        for ex, sc in ((near_ex, 1.0), (far_ex, 0.84)):
            er = 8.4 * s.eye_scale * sc
            e_prims.append(Prim(d=ellipse_d(ex, ey, er, er * 1.02), grad=rad_grad(ex, ey - 1.0, er, (0.0, "#86C2B0", 1.0), (0.66, "#4D8A7B", 1.0), (1.0, "#2F5850", 1.0))))
            e_prims.append(Prim(d=ellipse_d(ex + 0.5, ey, er * 0.48, er * 0.72), fill="#241822"))
            e_prims.append(Prim(d=ellipse_d(ex - er * 0.26, ey - er * 0.26, er * 0.24, er * 0.21), fill=CREAM_HI, opacity=0.88))
    else:
        for ex, sc in ((near_ex, 1.0), (far_ex, 0.82)):
            er = 7.4 * s.eye_scale * sc
            e_prims.append(Prim(d=ellipse_d(ex, ey, er, er * 1.05), fill="#33202E"))
            e_prims.append(Prim(d=ellipse_d(ex - er * 0.25, ey - er * 0.28, er * 0.28, er * 0.24), fill=CREAM_HI))
            e_prims.append(Prim(d=f"{move(ex - er - 1, ey - 1.5)} {quad(ex, ey - er - 2, ex + er + 1, ey - 2)}", stroke=INK_LIGHT, sw=2.1))
    bl_y = ey + (30.0 if sid == "tree_frog" else 15.0)
    e_prims.append(Prim(d=ellipse_d(near_ex - 10, bl_y, 9.5, 5.8), grad=rad_grad(near_ex - 10, bl_y, 10, (0.0, "#EA8A7B", 0.50), (1.0, "#F5B8AA", 0.0))))
    add("eyes", "eyes", e_prims, z=90)

    # Projecting 3/4 RIGHT Nose / Muzzle / Two-Plane Split Beak + Negative-Space Jaw!
    ny = s.nose_y
    n_prims: list[Prim] = []
    if s.is_bird:
        if sid == "raven":
            n_prims.extend(two_plane_split_beak(cx + 21, ny + 2.0, cx + 49, ny + 3.0, "#7E799C", "#3D3952", height_up=9.5, height_dn=8.0, hook_dn=3.2))
        elif sid == "barn_owl":
            n_prims.extend(two_plane_split_beak(cx + 21, ny + 2.0, cx + 38, ny + 3.0, "#EAB868", "#C89242", height_up=7.2, height_dn=6.2, hook_dn=4.5))
        elif sid == "emperor_penguin":
            n_prims.extend(two_plane_split_beak(cx + 21, ny + 1.5, cx + 41, ny + 2.5, "#4E5973", "#E8893E", height_up=6.6, height_dn=5.2, hook_dn=2.4))
        else:
            n_prims.extend(two_plane_split_beak(cx + 21, ny + 2.0, cx + 40, ny + 2.5, "#55607A", "#323A4E", height_up=6.8, height_dn=6.0, hook_dn=2.4))
    elif sid == "capybara":
        n_prims.append(Prim(d=rounded_rect_d(cx + 8, ny - 14, 38, 36, 15), fill="#8E6240", shadow=soft_shadow(0, 2, 2, 0.14)))
        n_prims.append(Prim(d=ellipse_d(cx + 34, ny - 3, 3.0, 2.2), fill=INK_LIGHT))
        n_prims.extend(render_jaw_mouth(get_jaw_anchor(sid, "three_quarter_right"), "calm_warm", "three_quarter_right", jaw_col="#8E6240"))
    elif sid == "koala":
        n_prims.append(Prim(d=ellipse_d(cx + 22, ny + 1, 10.5, 13.0), fill="#3E383C"))
        n_prims.append(Prim(d=ellipse_d(cx + 19, ny - 4, 3.4, 2.2), fill="#9A949C", opacity=0.55))
        n_prims.extend(render_jaw_mouth(get_jaw_anchor(sid, "three_quarter_right"), "calm_warm", "three_quarter_right", jaw_col=s.fur_primary))
    elif sid == "grizzly_bear":
        # Broad plush ursid tan muzzle pad + sculpted espresso nose leather!
        n_prims.append(Prim(d=ellipse_d(cx + 19, ny + 6.5, 20.5, 13.0), grad=lin_grad(cx + 2, ny - 6, cx + 38, ny + 20, "#EBD4B6", s.fur_secondary, "#C8A47E")))
        n_prims.append(Prim(d=ellipse_d(cx + 27.5, ny - 0.5, 7.6, 5.4), fill=s.nose_color))
        n_prims.append(Prim(d=ellipse_d(cx + 25.5, ny - 2.2, 2.4, 1.4), fill=CREAM_HI, opacity=0.72))
        n_prims.extend(render_jaw_mouth(get_jaw_anchor(sid, "three_quarter_right"), "calm_warm", "three_quarter_right", jaw_col=s.fur_secondary))
    elif sid == "tree_frog":
        n_prims.extend(render_jaw_mouth(get_jaw_anchor(sid, "three_quarter_right"), "calm_warm", "three_quarter_right", jaw_col=s.fur_primary))
    else:
        n_prims.append(Prim(d=ellipse_d(cx + 18, ny + 5, 16, 10), fill=s.fur_secondary))
        n_prims.append(Prim(d=ellipse_d(cx + 26, ny, 6.2, 4.6), fill=s.nose_color))
        n_prims.append(Prim(d=ellipse_d(cx + 24.4, ny - 1.4, 1.9, 1.2), fill=CREAM_HI, opacity=0.72))
        if s.has_whiskers:
            for wy in (ny + 3, ny + 7):
                n_prims.append(Prim(d=f"{move(cx + 6, wy)} {line(cx - 12, wy - 2)}", stroke=INK_LIGHT, sw=1.2, opacity=0.55))
        n_prims.extend(render_jaw_mouth(get_jaw_anchor(sid, "three_quarter_right"), "calm_warm", "three_quarter_right", jaw_col=s.fur_secondary))
    add("nose_muzzle", "nose_muzzle", n_prims, z=110)

    # 3/4 RIGHT Glasses (0-stroke EVENODD foreshortened lenses dead-center on exact 3/4 eyes!)
    if s.default_glasses:
        from .wardrobe.glasses_angles import build_round_3q_prims

        add("glasses", "glasses", build_round_3q_prims(s, near_ex, far_ex, ey), z=104)

    # 3/4 RIGHT Headwear shifted to match turned skull!
    if s.default_headwear == "beret_guava":
        by = s.head_top_y + 8.0
        add("headwear", "headwear", [
            Prim(d=f"{move(cx - 32, by + 2)} {cubic(cx - 36, by - 22, cx + 14, by - 28, cx + 38, by - 6)} {quad(cx + 8, by - 4, cx - 32, by + 2)} Z", grad=lin_grad(cx - 32, by - 24, cx + 36, by + 2, "accent_primary:+0.28", "accent_primary", "accent_primary:-0.20")),
            Prim(d=f"{move(cx + 4, by - 21)} {quad(cx + 9, by - 29, cx + 14, by - 27)}", stroke=INK_LIGHT, sw=2.2),
        ], z=153)
    elif s.default_headwear == "beanie_knit":
        cy_h = s.head_top_y + 15.0
        cr_y = s.head_top_y - 24.0
        pom_y = 0.25 * cy_h + 0.75 * cr_y - 2.5
        add("headwear", "headwear", [
            Prim(d=f"{move(cx - 34, cy_h)} {cubic(cx - 32, cr_y, cx + 36, cr_y, cx + 38, cy_h)} Z", grad=lin_grad(cx - 34, cr_y, cx + 38, cy_h, "accent_primary:+0.26", "accent_primary", "accent_primary:-0.20")),
            Prim(d=rounded_rect_d(cx - 37, cy_h - 10, 79, 15, 7), fill="accent_secondary"),
            Prim(d=ellipse_d(cx + 3, pom_y, 8.5, 7.2), grad=rad_grad(cx + 1, pom_y - 2.2, 9.0, (0.0, "accent_secondary:+0.30", 1.0), (1.0, "accent_secondary:-0.16", 1.0))),
        ], z=153)
    elif sid == "capybara":
        add("markings", "head", [
            Prim(d=ellipse_d(cx + 4, s.head_top_y + 6.8, 10.0, 2.6), fill="#3E241C", opacity=0.22),
            Prim(d=ellipse_d(cx + 4, s.head_top_y - 1.0, 11.5, 9.2), grad=rad_grad(cx + 1, s.head_top_y - 4.0, 12.5, (0.0, "#FFE584", 1.0), (1.0, "#CE7622", 1.0))),
            Prim(d=ellipse_d(cx + 0.5, s.head_top_y - 4.5, 3.0, 1.8), fill="#FFF6D6", opacity=0.70),
            Prim(d=f"{move(cx + 4, s.head_top_y - 9)} {cubic(cx + 10, s.head_top_y - 15, cx + 17, s.head_top_y - 12, cx + 12, s.head_top_y - 7)} Z", fill="#5E8E52"),
        ], z=61)

    return parts, slots


def build_profile_right_parts(s: SpeciesSpec) -> tuple[list[PartDef], dict[str, str]]:
    """Pure SIDE-PROFILE RIGHT turnaround for flagship species."""
    sid = s.species_id
    cx = 128.0
    hi, mid, lo = _coat_colors(s)
    parts: list[PartDef] = []
    slots: dict[str, str] = {}

    def add(slot: str, bone: str, prims: list[Prim], z: int | None = None) -> None:
        pid = f"{slot}_{sid}_prof"
        parts.append(PartDef(pid, f"{s.display_name} Profile {slot}", slot, bone, (128, 128), prims, base_z=z))
        slots[slot] = pid

    add("shadow_ground", "root", [Prim(d=ellipse_d(128.0, 318.5, 36.0, 9.0), grad=rad_grad(128.0, 318.5, 36.0, (0.0, "#352233", 0.22), (1.0, "#352233", 0.0)))], z=5)

    # Tail extending cleanly left behind spine!
    if sid == "cottontail_rabbit":
        tx_p, ty_p = 96.0, 224.0
        add("tail", "tail", [
            Prim(
                d=f"{move(tx_p - 13, ty_p + 1)} {cubic(tx_p - 18, ty_p - 13, tx_p - 3, ty_p - 19, tx_p + 6, ty_p - 11)} {cubic(tx_p + 15, ty_p - 11, tx_p + 17, ty_p + 5, tx_p + 9, ty_p + 11)} {cubic(tx_p + 4, ty_p + 17, tx_p - 10, ty_p + 14, tx_p - 13, ty_p + 1)} Z",
                grad=rad_grad(tx_p - 3, ty_p - 4, 17.0, (0.0, "#FFFFFF", 1.0), (0.72, "#F6EFE6", 1.0), (1.0, "#E2D5C8", 1.0)),
            ),
        ], z=25)
    elif sid == "tuxedo_cat":
        add("tail", "tail", [
            Prim(d=f"{move(106, 224)} {cubic(76, 226, 62, 198, 76, 166)} {cubic(82, 154, 92, 160, 86, 174)} {cubic(76, 198, 86, 214, 112, 216)} Z", grad=lin_grad(66, 158, 110, 224, "fur_primary:+0.14", "fur_primary", "fur_primary:-0.16")),
            Prim(d=f"{move(72, 176)} {cubic(75, 162, 81, 154, 88, 158)} {cubic(92, 163, 89, 172, 84, 178)} {quad(78, 173, 72, 176)} Z", fill="#FFFBF2"),
        ], z=25)
    elif sid == "grizzly_bear":
        add("tail", "tail", [
            Prim(d=ellipse_d(97, 228, 10.5, 10.0), grad=rad_grad(94, 225, 12.0, (0.0, "fur_primary:+0.16", 1.0), (0.72, "fur_primary", 1.0), (1.0, "fur_primary:-0.20", 1.0))),
        ], z=25)
    elif sid == "shiba_inu":
        # Iconic curled Shiba donut tail in pure side-profile!
        hx_s, hy_s = 104.0, 224.0
        add("tail", "tail", [
            Prim(d=f"{move(hx_s + 4, hy_s)} {cubic(hx_s - 28, hy_s - 4, hx_s - 34, hy_s - 44, hx_s - 8, hy_s - 44)} {cubic(hx_s + 12, hy_s - 42, hx_s + 12, hy_s - 18, hx_s - 4, hy_s - 18)} {cubic(hx_s - 12, hy_s - 18, hx_s - 10, hy_s - 8, hx_s + 6, hy_s - 8)} Z", grad=lin_grad(hx_s - 30, hy_s - 44, hx_s + 10, hy_s, "fur_primary:+0.18", "fur_primary", "fur_primary:-0.16")),
            Prim(d=tilted_ellipse_d(hx_s - 14, hy_s - 26, 7.5, 4.5, -35), fill=s.fur_secondary),
        ], z=25)
    elif sid == "sea_otter":
        # Sleek low-slung plush otter rudder tail in pure side-profile!
        add("tail", "tail", [
            Prim(d=f"{move(108, 228)} {cubic(70, 236, 56, 266, 86, 272)} {cubic(98, 256, 104, 240, 114, 232)} Z", grad=lin_grad(62, 230, 112, 272, "fur_primary:+0.14", "fur_primary", "fur_primary:-0.20")),
        ], z=25)
    elif sid == "emperor_penguin":
        # Cute stubby sloped penguin wedge tail in pure side-profile!
        add("tail", "tail", [
            Prim(d=f"{move(108, 238)} {line(82, 266)} {quad(96, 272, 114, 254)} Z", fill="#2F384A"),
        ], z=25)
    elif sid == "tanuki":
        # Bushy dark-ringed Tanuki tail with espresso velvet tip in pure side-profile!
        d_tail_t = f"{move(108, 224)} {cubic(62, 218, 50, 174, 74, 152)} {cubic(90, 168, 94, 206, 114, 216)} Z"
        tp_t = [
            Prim(d=d_tail_t, grad=lin_grad(54, 152, 110, 224, "fur_primary:+0.16", "fur_primary", "fur_primary:-0.18")),
            Prim(d=tilted_ellipse_d(88, 208, 9.5, 3.8, -22), fill="#44302A"),
            Prim(d=tilted_ellipse_d(80, 190, 9.8, 3.8, -20), fill="#44302A"),
            Prim(d=tilted_ellipse_d(77, 172, 9.2, 3.8, -16), fill="#44302A"),
            Prim(d=tilted_ellipse_d(74, 158, 8.2, 5.2, -16), fill="#33221E"),
        ]
        add("tail", "tail", tp_t, z=25)
    elif sid in ("red_fox", "red_panda"):
        d_tail = f"{move(108, 224)} {cubic(60, 218, 48, 174, 72, 152)} {cubic(88, 168, 92, 206, 114, 216)} Z"
        tp = [Prim(d=d_tail, grad=lin_grad(52, 152, 110, 224, "fur_primary:+0.16", "fur_primary", "fur_primary:-0.18"))]
        if sid == "red_fox":
            tp.append(Prim(d=f"{move(60, 178)} {cubic(57, 160, 65, 152, 72, 150)} {cubic(84, 158, 86, 174, 80, 184)} {quad(74, 176, 68, 182)} {quad(63, 174, 60, 178)} Z", grad=lin_grad(58, 152, 84, 184, "#FFFBF4", s.fur_secondary, "#DFCEB8")))
            tp.append(Prim(d=f"{move(96, 218)} {cubic(76, 206, 68, 188, 66, 178)} {cubic(78, 192, 86, 208, 108, 216)} Z", fill="#6E2E22", opacity=0.18))
        else:
            for ox, oy in ((-18, -14), (-26, -32), (-29, -50)):
                tp.append(Prim(d=tilted_ellipse_d(106 + ox, 222 + oy, 11, 4, -22), fill="#F2CAA0"))
            tp.append(Prim(d=tilted_ellipse_d(72.5, 158.0, 9.2, 5.8, -18), fill="#3E2826"))
        add("tail", "tail", tp, z=25)
    else:
        w3_tail = build_profile_tail_parts(s)
        if w3_tail is not None:
            add("tail", "tail", w3_tail, z=25)

    # Bare organic master torso & flat-grounded bare legs (visible when outfit/bottoms removed!)
    if sid in ("red_fox", "capybara", "barn_owl", "tuxedo_cat", "cottontail_rabbit", "grizzly_bear", "sea_otter", "corgi", "red_panda", "shiba_inu", "emperor_penguin", "hedgehog", "raven", "tanuki", "koala", "snow_leopard", "fennec_fox", "tree_frog"):
        if sid == "red_fox":
            from .wardrobe.angles.red_fox_master import red_fox_bare_legs_and_feet as _legs, red_fox_bare_torso as _torso
        elif sid == "capybara":
            from .wardrobe.angles.capybara_master import capybara_bare_legs_and_feet as _legs, capybara_bare_torso as _torso
        elif sid == "barn_owl":
            from .wardrobe.angles.barn_owl_master import barn_owl_bare_legs_and_feet as _legs, barn_owl_bare_torso as _torso, owl_tail_fan_prims

            add("tail", "tail", owl_tail_fan_prims("prof"), z=25)
        elif sid == "tuxedo_cat":
            from .wardrobe.angles.tuxedo_cat_master import tuxedo_cat_bare_legs_and_feet as _legs, tuxedo_cat_bare_torso as _torso
        elif sid == "cottontail_rabbit":
            from .wardrobe.angles.cottontail_rabbit_master import rabbit_bare_legs_and_feet as _legs, rabbit_bare_torso as _torso
        elif sid == "grizzly_bear":
            from .wardrobe.angles.grizzly_bear_master import bear_bare_legs_and_feet as _legs, bear_bare_torso as _torso
        elif sid == "corgi":
            from .wardrobe.angles.corgi_master import corgi_bare_legs_and_feet as _legs, corgi_bare_torso as _torso
        elif sid == "red_panda":
            from .wardrobe.angles.red_panda_master import rp_bare_legs_and_feet as _legs, rp_bare_torso as _torso
        elif sid == "shiba_inu":
            from .wardrobe.angles.shiba_inu_master import shiba_bare_legs_and_feet as _legs, shiba_bare_torso as _torso
        elif sid == "emperor_penguin":
            from .wardrobe.angles.emperor_penguin_master import penguin_bare_legs_and_feet as _legs, penguin_bare_torso as _torso
        elif sid == "hedgehog":
            from .wardrobe.angles.hedgehog_master import hedgehog_bare_legs_and_feet as _legs, hedgehog_bare_torso as _torso
        elif sid == "raven":
            from .wardrobe.angles.raven_master import raven_bare_legs_and_feet as _legs, raven_bare_torso as _torso
        elif sid == "tanuki":
            from .wardrobe.angles.tanuki_master import tanuki_bare_legs_and_feet as _legs, tanuki_bare_torso as _torso
        elif sid == "koala":
            from .wardrobe.angles.koala_master import koala_bare_legs_and_feet as _legs, koala_bare_torso as _torso
        elif sid == "snow_leopard":
            from .wardrobe.angles.snow_leopard_master import snow_leopard_bare_legs_and_feet as _legs, snow_leopard_bare_torso as _torso
        elif sid == "fennec_fox":
            from .wardrobe.angles.fennec_fox_master import fennec_bare_legs_and_feet as _legs, fennec_bare_torso as _torso
        elif sid == "tree_frog":
            from .wardrobe.angles.tree_frog_master import frog_bare_legs_and_feet as _legs, frog_bare_torso as _torso
        else:
            from .wardrobe.angles.sea_otter_master import otter_bare_legs_and_feet as _legs, otter_bare_torso as _torso

        add("leg_l", "hips", _legs(s, "prof"), z=34)
        add("torso", "torso", _torso(s, "prof"), z=40)

    # Overlapping side-profile legs & shoes facing pure RIGHT (webbed feet for penguin & tree frog!)
    if sid in ("emperor_penguin", "tree_frog"):
        add("bottoms", "hips", [], z=38)
    elif sid == "tree_frog":
        ft_c = "#E68A3E" if sid == "emperor_penguin" else "#E8926E"
        ft_b = "#D4762F" if sid == "emperor_penguin" else "#D07A56"
        add("bottoms", "hips", [
            Prim(d=rounded_rect_d(114, 236, 20, 74, 8), fill=_tint(s.fur_primary, -0.14)),
            Prim(d=ellipse_d(129, 311.0, s.foot_rx * 0.96, s.foot_ry), fill=ft_b),
            Prim(d=rounded_rect_d(119, 236, 22, 77, 9), fill="fur_primary"),
            Prim(d=ellipse_d(136, 313.5, s.foot_rx + 1.0, s.foot_ry), fill=ft_c),
        ], z=38)
    else:
        add("bottoms", "hips", [
            Prim(d=rounded_rect_d(114, 236, 20, (72 if sid in ("red_fox", "capybara", "barn_owl", "tuxedo_cat", "cottontail_rabbit", "grizzly_bear", "sea_otter", "corgi", "red_panda", "shiba_inu", "hedgehog", "raven", "tanuki", "koala", "snow_leopard", "fennec_fox", "tree_frog") else 68), 8), fill="#4A6280"),
            Prim(d=rounded_rect_d(113, 301 if sid in ("red_fox", "capybara", "barn_owl", "tuxedo_cat", "cottontail_rabbit", "grizzly_bear", "sea_otter", "corgi", "red_panda", "shiba_inu", "hedgehog", "raven", "tanuki", "koala", "snow_leopard", "fennec_fox", "tree_frog") else 298, 22, 7.5, 3), fill="#BAC4CE"),
            *([] if sid in ("red_fox", "capybara", "barn_owl", "tuxedo_cat", "cottontail_rabbit", "grizzly_bear", "sea_otter", "corgi", "red_panda", "shiba_inu", "hedgehog", "raven", "tanuki", "koala", "snow_leopard", "fennec_fox", "tree_frog") else draw_shoe_3q_right(127, 318.0 if sid in ("red_fox", "capybara", "barn_owl", "tuxedo_cat", "cottontail_rabbit", "grizzly_bear", "sea_otter", "corgi", "red_panda", "shiba_inu", "hedgehog", "raven", "tanuki", "koala", "snow_leopard", "fennec_fox", "tree_frog") else 316.0, 17.0, 12.5, 0.0, "accent_primary:-0.10", scale=1.0 if sid in ("red_fox", "capybara", "barn_owl", "tuxedo_cat", "cottontail_rabbit", "grizzly_bear", "sea_otter", "corgi", "red_panda", "shiba_inu", "hedgehog", "raven", "tanuki", "koala", "snow_leopard", "fennec_fox", "tree_frog") else 0.96)),
            Prim(d=rounded_rect_d(119, 236, 22, 72, 9), fill="#5F799A"),
            Prim(d=rounded_rect_d(118, 301, 24, 7.5, 3), fill="#D4DCE2"),
            *([] if sid in ("red_fox", "capybara", "barn_owl", "tuxedo_cat", "cottontail_rabbit", "grizzly_bear", "sea_otter", "corgi", "red_panda", "shiba_inu", "hedgehog", "raven", "tanuki", "koala", "snow_leopard", "fennec_fox", "tree_frog") else draw_shoe_3q_right(133, 318.0, 17.5, 13.0, 0.0, "accent_primary", scale=1.0)),
        ], z=38)

    # Side-profile torso & coat with natural anatomical S-curve posture (projecting chest, lumbar sway, flared hem)!
    ny = s.neck_y + 1.0
    hem_y = s.crotch_y + (22.0 if s.default_outer == "trench_editorial" else 6.0)
    add("outfit_base", "torso", [
        Prim(
            d=f"{move(114, ny)} {cubic(102, 180, 96, 208, 102, 228)} {quad(98, 244, 100, hem_y)} {quad(130, hem_y + 6, 158, hem_y)} {cubic(160, 232, 166, 202, 148, 178)} {quad(144, 168, 140, ny)} Z",
            grad=lin_grad(98, ny, 164, hem_y, hi, mid, lo),
        ),
        Prim(d=f"{move(114, ny)} {quad(128, ny + 14, 140, ny)} Z", fill="#3E2735", opacity=0.22),
        *([Prim(d=rounded_rect_d(100, s.waist_y - 3, 56, 8, 4), fill="#B59164")] if s.default_outer == "trench_editorial" else []),
    ], z=50)

    # Near side arm — naturally bent at elbow & gently resting slightly forward!
    if sid in ("red_fox", "capybara", "barn_owl", "tuxedo_cat", "cottontail_rabbit", "grizzly_bear", "sea_otter", "corgi", "red_panda", "shiba_inu", "emperor_penguin", "hedgehog", "raven", "tanuki", "koala", "snow_leopard", "fennec_fox", "tree_frog"):
        if sid == "red_fox":
            from .wardrobe.angles.red_fox_master import red_fox_bare_arms as _arms
        elif sid == "capybara":
            from .wardrobe.angles.capybara_master import capybara_bare_arms as _arms
        elif sid == "barn_owl":
            from .wardrobe.angles.barn_owl_master import barn_owl_bare_wings as _arms
        elif sid == "tuxedo_cat":
            from .wardrobe.angles.tuxedo_cat_master import tuxedo_cat_bare_arms as _arms
        elif sid == "cottontail_rabbit":
            from .wardrobe.angles.cottontail_rabbit_master import rabbit_bare_arms as _arms
        elif sid == "grizzly_bear":
            from .wardrobe.angles.grizzly_bear_master import bear_bare_arms as _arms
        elif sid == "corgi":
            from .wardrobe.angles.corgi_master import corgi_bare_arms as _arms
        elif sid == "red_panda":
            from .wardrobe.angles.red_panda_master import rp_bare_arms as _arms
        elif sid == "shiba_inu":
            from .wardrobe.angles.shiba_inu_master import shiba_bare_arms as _arms
        elif sid == "emperor_penguin":
            from .wardrobe.angles.emperor_penguin_master import penguin_bare_arms as _arms
        elif sid == "hedgehog":
            from .wardrobe.angles.hedgehog_master import hedgehog_bare_arms as _arms
        elif sid == "raven":
            from .wardrobe.angles.raven_master import raven_bare_arms as _arms
        elif sid == "tanuki":
            from .wardrobe.angles.tanuki_master import tanuki_bare_arms as _arms
        elif sid == "koala":
            from .wardrobe.angles.koala_master import koala_bare_arms as _arms
        elif sid == "snow_leopard":
            from .wardrobe.angles.snow_leopard_master import snow_leopard_bare_arms as _arms
        elif sid == "fennec_fox":
            from .wardrobe.angles.fennec_fox_master import fennec_bare_arms as _arms
        elif sid == "tree_frog":
            from .wardrobe.angles.tree_frog_master import frog_bare_arms as _arms
        else:
            from .wardrobe.angles.sea_otter_master import otter_bare_arms as _arms

        add("arm_l", "arm_l", _arms(s, "prof"), z=54)
    elif not s.is_bird:
        sy_a = s.shoulder_y + 6.0
        wy_a = sy_a + s.arm_len + 2.0
        add("arm_l", "arm_l", [
            Prim(
                d=f"{move(114, sy_a - 2)} {cubic(105, sy_a + 14, 108, sy_a + 30, 122, wy_a)} {line(139, wy_a - 1)} {cubic(128, sy_a + 28, 129, sy_a + 12, 131, sy_a - 2)} Z",
                grad=lin_grad(108, sy_a, 139, wy_a, hi, mid, lo),
            ),
            Prim(d=rounded_rect_d(121, wy_a - 4.5, 19.0, 6.2, 3.0), fill=lo),
            Prim(d=ellipse_d(132, wy_a + 4.5, 9.2, 8.5), fill=s.eff_paw),
        ], z=54)
    else:
        add("arm_l", "arm_l", [
            Prim(d=f"{move(112, s.shoulder_y + 8)} {cubic(102, 210, 118, 250, 138, 224)} {cubic(140, 198, 128, 178, 112, s.shoulder_y + 8)} Z", fill="fur_primary:-0.10"),
        ], z=54)

    if s.default_scarf:
        add("scarf", "scarf", [
            Prim(d=rounded_rect_d(106, ny, 44, 18, 9), fill="accent_primary"),
        ], z=58)

    # Side-profile ear seated behind crown (plus receding far ear for 3D depth on master species!)
    if s.ear_style != "none":
        if sid in ("red_fox", "capybara", "barn_owl", "tuxedo_cat", "cottontail_rabbit", "grizzly_bear", "sea_otter", "corgi", "red_panda", "shiba_inu", "hedgehog", "tanuki", "koala", "snow_leopard", "fennec_fox"):
            add("ears_back", "ear_r", _ear_3q(s, 1, 8.0, scale_x=0.78), z=59)
        add("ears_front", "ear_l", _ear_3q(s, -1, 0.0, scale_x=0.85), z=63)

    # Side-profile head with projecting snout/beak!
    ht, hc = s.head_top_y, s.head_y_cheek
    snout_ext = 178.0 if sid == "capybara" else 166.0
    head_d = (
        f"{move(122, ht)} "
        f"{cubic(154, ht, 166, s.head_y_upper, 164, hc - 8)} "
        f"{cubic(snout_ext, hc - 2, snout_ext, s.head_y_jaw, 146, s.chin_y)} "
        f"{cubic(102, s.chin_y, 84, s.head_y_jaw, 86, hc)} "
        f"{cubic(84, s.head_y_upper, 94, ht, 122, ht)} Z"
    )
    hp = [Prim(d=head_d, grad=lin_grad(88, ht, snout_ext, s.chin_y, "fur_primary:+0.24", "fur_primary", "fur_primary:-0.16"))]
    if sid == "hedgehog":
        # Iconic fanning rear hedgehog quill mantle behind side-profile skull!
        qpts_p: list[tuple[float, float]] = []
        for i in range(9):
            ang = math.radians(-228 + i * (145.0 / 8.0))
            r_t = 62.0 if 1 <= i <= 7 else 53.0
            qpts_p.append((124 + math.cos(ang) * r_t, 118 + math.sin(ang) * r_t))
            if i < 8:
                am = math.radians(-228 + (i + 0.5) * (145.0 / 8.0))
                qpts_p.append((124 + math.cos(am) * 47.0, 118 + math.sin(am) * 47.0))
        qd_p = move(*qpts_p[0]) + " " + " ".join(line(*p) for p in qpts_p[1:]) + f" {line(124, 152)} Z"
        hp.insert(0, Prim(d=qd_p, fill="#6B4B3B"))
        # Warm inner quill highlight layer
        iq_p: list[tuple[float, float]] = []
        for i in range(7):
            ang = math.radians(-218 + i * (125.0 / 6.0))
            r_t = 57.0 if 1 <= i <= 5 else 48.0
            iq_p.append((124 + math.cos(ang) * r_t, 118 + math.sin(ang) * r_t))
            if i < 6:
                am = math.radians(-218 + (i + 0.5) * (125.0 / 6.0))
                iq_p.append((124 + math.cos(am) * 46.0, 118 + math.sin(am) * 46.0))
        hp.insert(1, Prim(d=move(*iq_p[0]) + " " + " ".join(line(*p) for p in iq_p[1:]) + f" {line(124, 146)} Z", fill="#8C6650", opacity=0.48))
        # Soft cream hedgehog face mask sweeping softly around eye & snout!
        hp.append(Prim(d=f"{move(124, s.eye_y - 3)} {cubic(132, s.eye_y - 16, 152, s.eye_y - 14, 165, s.nose_y - 5)} {cubic(169, s.nose_y + 3, 166, s.chin_y - 1, 146, s.chin_y - 1)} {cubic(128, s.chin_y - 1, 118, s.eye_y + 12, 124, s.eye_y - 3)} Z", grad=rad_grad(147, s.eye_y + 6, 30.0, (0.0, "#FFFBF4", 1.0), (0.78, "#F2E2CE", 1.0), (1.0, "#D8BEA3", 0.90))))
        hp.append(Prim(d=ellipse_d(131, s.eye_y + 14.5, 8.2, 4.8), grad=rad_grad(131, s.eye_y + 14.5, 9.0, (0.0, "#EA8A7B", 0.40), (1.0, "#F5B8AA", 0.0))))
    if sid == "grizzly_bear":
        hp.append(Prim(d=f"{move(116, ht + 3)} {quad(121, ht - 6.5, 126, ht + 1)} {quad(130, ht - 4.5, 135, ht + 3)} Z", fill="fur_primary:+0.08"))
        # Broad warm tan projecting ursid muzzle pad in pure side-profile!
        hp.append(Prim(d=f"{move(134, s.nose_y - 11)} {cubic(152, s.nose_y - 13, 170, s.nose_y - 7, 174, s.nose_y + 2)} {cubic(175, s.nose_y + 15, 166, s.chin_y - 1, 148, s.chin_y - 1)} {cubic(135, s.chin_y - 1, 126, s.chin_y - 8, 134, s.nose_y - 11)} Z", grad=lin_grad(132, s.nose_y - 12, 175, s.chin_y, "#EBD4B6", s.fur_secondary, "#C8A47E")))
        hp.append(Prim(d=ellipse_d(150, s.chin_y - 3.2, 14.5, 2.8), fill="#4E3024", opacity=0.14))
        hp.append(Prim(d=ellipse_d(134, s.eye_y + 16.0, 9.2, 5.4), grad=rad_grad(134, s.eye_y + 16.0, 10.0, (0.0, "#D97F6E", 0.36), (1.0, "#E5A092", 0.0))))
    if sid == "red_fox":
        # Lush arched fox cheek-ruff sweeping gracefully beneath eye!
        hp.append(Prim(d=f"{move(118, s.eye_y + 10)} {cubic(132, s.eye_y + 6, 148, s.nose_y - 12, 170, s.nose_y - 4)} {cubic(172, s.nose_y + 14, 164, s.chin_y - 1, 144, s.chin_y - 1)} {cubic(124, s.chin_y - 1, 106, s.chin_y - 8, 118, s.eye_y + 10)} Z", grad=lin_grad(114, s.eye_y + 8, 170, s.chin_y, "#FFFBF4", s.fur_secondary, "#E2D1BA")))
        hp.append(Prim(d=ellipse_d(142, s.chin_y - 3.0, 18.0, 3.8), fill="#7A3A28", opacity=0.14))
    elif sid == "tuxedo_cat":
        # Iconic crisp arched tuxedo white muzzle & soft rounded chin blaze + tapered feline whiskers!
        hp.append(Prim(d=f"{move(124, s.nose_y - 13)} {cubic(138, s.nose_y - 16, 157, s.nose_y - 10, 167, s.nose_y - 1)} {cubic(169, s.nose_y + 10, 162, s.chin_y - 0.5, 144, s.chin_y - 0.5)} {cubic(128, s.chin_y - 0.5, 117, s.chin_y - 6, 124, s.nose_y - 13)} Z", grad=lin_grad(120, s.nose_y - 14, 168, s.chin_y, "#FFFDF8", s.fur_secondary, "#DED6CC")))
        hp.append(Prim(d=ellipse_d(144, s.chin_y - 3.5, 15.0, 3.0), fill="#332230", opacity=0.12))
    elif sid == "cottontail_rabbit":
        # Plush cream bunny cheek & softly rounded muzzle puff in side-profile!
        hp.append(Prim(d=f"{move(126, s.nose_y - 10)} {cubic(142, s.nose_y - 13, 159, s.nose_y - 7, 167, s.nose_y + 1)} {cubic(168, s.nose_y + 11, 159, s.chin_y - 1, 144, s.chin_y - 1)} {cubic(131, s.chin_y - 1.5, 121, s.chin_y - 8, 126, s.nose_y - 10)} Z", grad=lin_grad(124, s.nose_y - 12, 168, s.chin_y, "#FFFDF8", s.fur_secondary, "#E5D7CA")))
        hp.append(Prim(d=ellipse_d(144, s.chin_y - 3.2, 14.0, 2.8), fill="#6D5045", opacity=0.10))
        hp.append(Prim(d=ellipse_d(132, s.eye_y + 14.0, 8.8, 5.2), grad=rad_grad(132, s.eye_y + 14.0, 9.5, (0.0, "#EA8A7B", 0.42), (1.0, "#F5B8AA", 0.0))))
    elif sid == "red_panda":
        # Lush arched cream cheek/muzzle blaze + chestnut teardrop eye-mask + cream brow spot + blush!
        hp.append(Prim(d=f"{move(118, s.eye_y + 10)} {cubic(132, s.eye_y + 7, 150, s.nose_y - 11, 168, s.nose_y - 2)} {cubic(170, s.nose_y + 12, 162, s.chin_y - 1, 144, s.chin_y - 1)} {cubic(126, s.chin_y - 1, 112, s.chin_y - 7, 118, s.eye_y + 10)} Z", grad=lin_grad(116, s.eye_y + 8, 168, s.chin_y, "#FFFDF8", s.fur_secondary, "#E4D3BE")))
        hp.append(Prim(d=tilted_ellipse_d(142, s.eye_y + 13.5, 6.2, 10.2, -10), fill="#7D3324", opacity=0.88))
        hp.append(Prim(d=ellipse_d(143, s.eye_y - 11.5, 4.8, 2.8), fill="#FFF6E8"))
        hp.append(Prim(d=ellipse_d(130, s.eye_y + 15.0, 8.2, 4.8), grad=rad_grad(130, s.eye_y + 15.0, 9.0, (0.0, "#EA8A7B", 0.36), (1.0, "#F5B8AA", 0.0))))
        hp.append(Prim(d=ellipse_d(146, s.chin_y - 3.0, 14.0, 2.8), fill="#6E2E22", opacity=0.12))
    elif sid == "shiba_inu":
        # Lush Shiba urajiro cream cheek/muzzle blaze + iconic maro cream brow dot + crown tuft!
        hp.append(Prim(d=f"{move(116, ht + 3)} {quad(121, ht - 6.0, 126, ht + 1)} {quad(130, ht - 4.5, 134, ht + 3)} Z", fill="fur_primary:+0.10"))
        hp.append(Prim(d=f"{move(118, s.eye_y + 11)} {cubic(132, s.eye_y + 7, 150, s.nose_y - 11, 169, s.nose_y - 2)} {cubic(170, s.nose_y + 12, 162, s.chin_y - 1, 144, s.chin_y - 1)} {cubic(126, s.chin_y - 1, 111, s.chin_y - 7, 118, s.eye_y + 11)} Z", grad=lin_grad(116, s.eye_y + 9, 169, s.chin_y, "#FFFDF8", s.fur_secondary, "#E8DAC4")))
        hp.append(Prim(d=ellipse_d(143, s.eye_y - 13.0, 4.6, 2.8), fill="#FFF6E8"))
        hp.append(Prim(d=ellipse_d(130, s.eye_y + 15.0, 8.4, 5.0), grad=rad_grad(130, s.eye_y + 15.0, 9.2, (0.0, "#EA8A7B", 0.36), (1.0, "#F5B8AA", 0.0))))
        hp.append(Prim(d=ellipse_d(145, s.chin_y - 3.2, 14.0, 2.8), fill="#7A4B28", opacity=0.12))
    elif sid == "sea_otter":
        # Full velvet cream otter face mask curving softly around eye & snout!
        hp.append(Prim(d=f"{move(124, s.eye_y - 4)} {cubic(132, s.eye_y - 17, 152, s.eye_y - 15, 165, s.nose_y - 6)} {cubic(169, s.nose_y + 2, 166, s.chin_y - 1, 146, s.chin_y - 1)} {cubic(128, s.chin_y - 1, 118, s.eye_y + 12, 124, s.eye_y - 4)} Z", grad=rad_grad(147, s.eye_y + 6, 30.0, (0.0, "#F9EFE4", 1.0), (0.76, "#ECD8C3", 1.0), (1.0, "#D4B89D", 0.90))))
        hp.append(Prim(d=ellipse_d(131, s.eye_y + 14.5, 8.0, 4.8), grad=rad_grad(131, s.eye_y + 14.5, 8.8, (0.0, "#EA8A7B", 0.38), (1.0, "#F5B8AA", 0.0))))
        hp.append(Prim(d=ellipse_d(145, s.chin_y - 3.2, 13.5, 2.8), fill="#523626", opacity=0.12))
    elif sid == "barn_owl":
        hp.append(Prim(d=ellipse_d(146, s.eye_y + 4, 22.0, 34.0), fill="#9A6A46", opacity=0.45))
        hp.append(Prim(d=ellipse_d(146, s.eye_y + 4, 20.0, 32.0), grad=rad_grad(148, s.eye_y + 2, 32, (0.0, "#FFFBF3", 1.0), (0.82, "#F6E9D8", 1.0), (1.0, "#DFC1A3", 1.0))))
    elif sid == "emperor_penguin":
        # Golden-apricot emperor ear-neck glow hugging crisp white cheek mask!
        hp.append(Prim(d=tilted_ellipse_d(139, s.eye_y + 11, 20.0, 23.0, -10), grad=lin_grad(132, s.eye_y - 10, 154, s.eye_y + 34, "#FFE68F", "#F2A84B", "#D97F36")))
        hp.append(Prim(d=tilted_ellipse_d(146, s.eye_y + 9, 17.5, 20.5, -8), fill="#FFFBF2"))
    elif sid == "tanuki":
        # Signature cream tanuki cheek/muzzle framing + espresso bandit mask + rosy blush!
        hp.append(Prim(d=ellipse_d(148, s.nose_y + 6.5, 21.5, 14.5), grad=lin_grad(128, s.nose_y - 8, 170, s.chin_y, "#FFFDF8", s.fur_secondary, "#DFCEB8")))
        hp.append(Prim(d=tilted_ellipse_d(143, s.eye_y + 1.0, 13.5, 10.6, -6), fill="#44302A", opacity=0.92))
        hp.append(Prim(d=ellipse_d(130, s.eye_y + 15.0, 8.2, 4.8), grad=rad_grad(130, s.eye_y + 15.0, 9.0, (0.0, "#EA8A7B", 0.36), (1.0, "#F5B8AA", 0.0))))
    add_profile_head_details(s, ht, hp)
    add("head", "head", hp, z=60)

    # Single side-profile eye (preserve Capybara's iconic calm zen half-lidded eye!)
    ey = s.eye_y
    override_prof = build_profile_eyes_override(s, ey)
    if override_prof is not None:
        add("eyes", "eyes", override_prof, z=90)
    elif sid == "capybara":
        add("eyes", "eyes", [
            Prim(d=ellipse_d(142, ey, 7.2, 4.9), fill=INK_LIGHT),
            Prim(d=f"{move(134, ey - 1.6)} {quad(142, ey - 6.8, 150, ey - 1.6)}", stroke=INK_LIGHT, sw=2.3),
            Prim(d=ellipse_d(140.2, ey - 1.0, 1.5, 1.3), fill=CREAM_HI, opacity=0.80),
            Prim(d=ellipse_d(131, ey + 15.0, 9.0, 5.4), grad=rad_grad(131, ey + 15.0, 10.0, (0.0, "#EA8A7B", 0.44), (1.0, "#F5B8AA", 0.0))),
        ], z=90)
    elif sid == "barn_owl":
        er = 9.4 * s.eye_scale
        add("eyes", "eyes", [
            Prim(d=ellipse_d(144, ey, er, er), grad=rad_grad(144, ey - 1.0, er, (0.0, "#F0C872", 1.0), (0.68, "#C3883B", 1.0), (1.0, "#6E4726", 1.0))),
            Prim(d=ellipse_d(144, ey, er * 0.62, er * 0.64), fill="#2B1B26"),
            Prim(d=ellipse_d(141.6, ey - 2.2, 2.1, 1.8), fill=CREAM_HI, opacity=0.86),
        ], z=90)
    elif sid == "tuxedo_cat":
        er = 8.4 * s.eye_scale
        add("eyes", "eyes", [
            Prim(d=ellipse_d(144, ey, er, er * 1.02), grad=rad_grad(144, ey - 1.0, er, (0.0, "#86C2B0", 1.0), (0.66, "#4D8A7B", 1.0), (1.0, "#2F5850", 1.0))),
            Prim(d=ellipse_d(145, ey, er * 0.44, er * 0.72), fill="#241822"),
            Prim(d=ellipse_d(141.8, ey - 2.2, 2.1, 1.8), fill=CREAM_HI, opacity=0.88),
        ], z=90)
    else:
        add("eyes", "eyes", [
            Prim(d=ellipse_d(144, ey, 7.2 * s.eye_scale, 7.6 * s.eye_scale), fill="#33202E"),
            Prim(d=ellipse_d(142, ey - 2, 2.2, 1.9), fill=CREAM_HI),
            Prim(d=f"{move(136, ey - 2)} {quad(144, ey - 10, 152, ey - 2)}", stroke=INK_LIGHT, sw=2.1),
        ], z=90)
    if s.is_bird:
        raven_bk = build_profile_nose_override(s, s.nose_y)
        if raven_bk is not None:
            add("nose_muzzle", "nose_muzzle", raven_bk, z=110)
        elif sid == "emperor_penguin":
            add("nose_muzzle", "nose_muzzle", two_plane_split_beak(159, s.nose_y + 1.0, 180, s.nose_y + 2.0, "#4E5973", "#E8893E", height_up=6.6, height_dn=5.2, hook_dn=2.4), z=110)
        else:
            add("nose_muzzle", "nose_muzzle", two_plane_split_beak(159, s.nose_y + 1.0, 177, s.nose_y + 2.0, "#EAB868", "#C89242", height_up=6.8, height_dn=5.8, hook_dn=3.8), z=110)
    elif sid == "capybara":
        # Iconic broad square-ended Capybara snout box in true side-profile!
        ny_c = s.nose_y
        add("nose_muzzle", "nose_muzzle", [
            Prim(d=rounded_rect_d(144, ny_c - 14, 34, 35, 13), grad=lin_grad(144, ny_c - 14, 178, ny_c + 21, "#9E714B", "#865A38", "#6B4429")),
            Prim(d=tilted_ellipse_d(169, ny_c - 3.5, 3.2, 2.1, -18), fill=INK_LIGHT),
            *render_jaw_mouth(get_jaw_anchor(sid, "profile_right"), "calm_warm", "profile_right", jaw_col="#865A38"),
        ], z=110)
    elif sid == "grizzly_bear":
        ny_b = s.nose_y
        add("nose_muzzle", "nose_muzzle", [
            Prim(d=ellipse_d(171.5, ny_b - 1.0, 7.6, 5.6), fill=s.nose_color),
            Prim(d=ellipse_d(169.5, ny_b - 2.6, 2.4, 1.4), fill=CREAM_HI, opacity=0.72),
            *render_jaw_mouth(get_jaw_anchor(sid, "profile_right"), "calm_warm", "profile_right", jaw_col=s.fur_secondary),
        ], z=110)
    else:
        nose_ov = build_profile_nose_override(s, s.nose_y)
        if nose_ov is not None:
            np_prims = list(nose_ov)
        else:
            np_prims = [
                Prim(d=ellipse_d(166, s.nose_y, 5.5, 4.5), fill=s.nose_color),
                Prim(d=ellipse_d(164.5, s.nose_y - 1.3, 1.8, 1.1), fill=CREAM_HI, opacity=0.72),
            ]
        if s.has_whiskers:
            for wy, dy in ((s.nose_y + 4.0, -1.6), (s.nose_y + 8.5, 1.4)):
                np_prims.append(Prim(d=f"{move(152, wy - 0.8)} {quad(138, wy + dy * 0.4 - 0.5, 124, wy + dy)} {quad(138, wy + dy * 0.4 + 0.7, 152, wy + 0.8)} Z", fill=INK_LIGHT, opacity=0.42))
        np_prims.extend(render_jaw_mouth(get_jaw_anchor(sid, "profile_right"), "calm_warm", "profile_right", jaw_col=s.fur_primary if sid == "tree_frog" else s.fur_secondary))
        add("nose_muzzle", "nose_muzzle", np_prims, z=110)

    if s.default_glasses:
        from .wardrobe.glasses_angles import build_round_profile_prims

        add("glasses", "glasses", build_round_profile_prims(s, 144.0, ey), z=104)
    if s.default_headwear == "beret_guava":
        by = s.head_top_y + 8.0
        add("headwear", "headwear", [
            Prim(d=f"{move(92, by + 2)} {cubic(88, by - 22, 134, by - 26, 158, by - 4)} Z", fill="accent_primary"),
        ], z=153)
    elif s.default_headwear == "beanie_knit":
        cy_h = s.head_top_y + 14.0
        cr_y = s.head_top_y - 24.0
        pom_y = 0.25 * cy_h + 0.75 * cr_y - 2.5
        add("headwear", "headwear", [
            Prim(d=f"{move(92, cy_h)} {cubic(94, cr_y, 156, cr_y, 158, cy_h)} Z", fill="accent_primary"),
            Prim(d=rounded_rect_d(88, cy_h - 10, 74, 15, 7), fill="accent_secondary"),
            Prim(d=ellipse_d(125, pom_y, 8.2, 7.2), grad=rad_grad(122.5, pom_y - 2.0, 8.8, (0.0, "accent_secondary:+0.30", 1.0), (1.0, "accent_secondary:-0.16", 1.0))),
        ], z=153)
    elif sid == "capybara":
        add("markings", "head", [
            Prim(d=ellipse_d(128, s.head_top_y + 6.6, 10.0, 2.6), fill="#3E241C", opacity=0.22),
            Prim(d=ellipse_d(128, s.head_top_y - 1, 11.5, 9), grad=rad_grad(124, s.head_top_y - 4.0, 12.5, (0.0, "#FFE584", 1.0), (1.0, "#CE7622", 1.0))),
            Prim(d=ellipse_d(124.5, s.head_top_y - 4.2, 3.0, 1.8), fill="#FFF6D6", opacity=0.70),
            Prim(d=f"{move(128, s.head_top_y - 9)} {quad(138, s.head_top_y - 14, 136, s.head_top_y - 7)} Z", fill="#5E8E52"),
        ], z=61)
    return parts, slots


def build_back_parts(s: SpeciesSpec) -> tuple[list[PartDef], dict[str, str]]:
    """True REAR-VIEW turnaround: back of head, back of ears, folded hood / trench storm flap, HERO foreground tail, rear sneakers!"""
    sid = s.species_id
    cx = 128.0
    hi, mid, lo = _coat_colors(s)
    parts: list[PartDef] = []
    slots: dict[str, str] = {}

    def add(slot: str, bone: str, prims: list[Prim], z: int | None = None) -> None:
        pid = f"{slot}_{sid}_back"
        parts.append(PartDef(pid, f"{s.display_name} Back {slot}", slot, bone, (128, 128), prims, base_z=z))
        slots[slot] = pid

    add("shadow_ground", "root", [Prim(d=ellipse_d(128.0, 318.5, 42.0, 9.0), grad=rad_grad(128.0, 318.5, 42.0, (0.0, "#352233", 0.22), (1.0, "#352233", 0.0)))], z=5)

    # Bare organic master torso & legs on BACK (visible when outfit/bottoms removed!)
    if sid in ("red_fox", "capybara", "barn_owl", "tuxedo_cat", "cottontail_rabbit", "grizzly_bear", "sea_otter", "corgi", "red_panda", "shiba_inu", "emperor_penguin", "hedgehog", "raven", "tanuki", "koala", "snow_leopard", "fennec_fox", "tree_frog"):
        if sid == "red_fox":
            from .wardrobe.angles.red_fox_master import red_fox_bare_legs_and_feet as _legs, red_fox_bare_torso as _torso
        elif sid == "capybara":
            from .wardrobe.angles.capybara_master import capybara_bare_legs_and_feet as _legs, capybara_bare_torso as _torso
        elif sid == "barn_owl":
            from .wardrobe.angles.barn_owl_master import barn_owl_bare_legs_and_feet as _legs, barn_owl_bare_torso as _torso, owl_tail_fan_prims

            add("tail", "tail", owl_tail_fan_prims("back"), z=25)
        elif sid == "tuxedo_cat":
            from .wardrobe.angles.tuxedo_cat_master import tuxedo_cat_bare_legs_and_feet as _legs, tuxedo_cat_bare_torso as _torso
        elif sid == "cottontail_rabbit":
            from .wardrobe.angles.cottontail_rabbit_master import rabbit_bare_legs_and_feet as _legs, rabbit_bare_torso as _torso
        elif sid == "grizzly_bear":
            from .wardrobe.angles.grizzly_bear_master import bear_bare_legs_and_feet as _legs, bear_bare_torso as _torso
        elif sid == "corgi":
            from .wardrobe.angles.corgi_master import corgi_bare_legs_and_feet as _legs, corgi_bare_torso as _torso
        elif sid == "red_panda":
            from .wardrobe.angles.red_panda_master import rp_bare_legs_and_feet as _legs, rp_bare_torso as _torso
        elif sid == "shiba_inu":
            from .wardrobe.angles.shiba_inu_master import shiba_bare_legs_and_feet as _legs, shiba_bare_torso as _torso
        elif sid == "emperor_penguin":
            from .wardrobe.angles.emperor_penguin_master import penguin_bare_legs_and_feet as _legs, penguin_bare_torso as _torso
        elif sid == "hedgehog":
            from .wardrobe.angles.hedgehog_master import hedgehog_bare_legs_and_feet as _legs, hedgehog_bare_torso as _torso
        elif sid == "raven":
            from .wardrobe.angles.raven_master import raven_bare_legs_and_feet as _legs, raven_bare_torso as _torso
        elif sid == "tanuki":
            from .wardrobe.angles.tanuki_master import tanuki_bare_legs_and_feet as _legs, tanuki_bare_torso as _torso
        elif sid == "koala":
            from .wardrobe.angles.koala_master import koala_bare_legs_and_feet as _legs, koala_bare_torso as _torso
        elif sid == "snow_leopard":
            from .wardrobe.angles.snow_leopard_master import snow_leopard_bare_legs_and_feet as _legs, snow_leopard_bare_torso as _torso
        elif sid == "fennec_fox":
            from .wardrobe.angles.fennec_fox_master import fennec_bare_legs_and_feet as _legs, fennec_bare_torso as _torso
        elif sid == "tree_frog":
            from .wardrobe.angles.tree_frog_master import frog_bare_legs_and_feet as _legs, frog_bare_torso as _torso
        else:
            from .wardrobe.angles.sea_otter_master import otter_bare_legs_and_feet as _legs, otter_bare_torso as _torso

        add("leg_l", "hips", _legs(s, "back"), z=34)
        add("torso", "torso", _torso(s, "back"), z=40)

    # Rear legs & heel-view sneakers (webbed feet for penguin & tree frog!)
    if sid in ("emperor_penguin", "tree_frog"):
        add("bottoms", "hips", [], z=38)
    elif sid == "tree_frog":
        ft_c = "#D97E34" if sid == "emperor_penguin" else "#E08862"
        add("bottoms", "hips", [
            Prim(d=rounded_rect_d(cx - s.leg_dx - 10, s.leg_top_y, 20, 310 - s.leg_top_y, 8), fill="fur_primary:-0.12"),
            Prim(d=ellipse_d(cx - s.leg_dx - 1.5, 313.0, s.foot_rx * 0.94, s.foot_ry), fill=ft_c),
            Prim(d=rounded_rect_d(cx + s.leg_dx - 10, s.leg_top_y, 20, 310 - s.leg_top_y, 8), fill="fur_primary:-0.12"),
            Prim(d=ellipse_d(cx + s.leg_dx + 1.5, 313.0, s.foot_rx * 0.94, s.foot_ry), fill=ft_c),
        ], z=38)
    else:
        add("bottoms", "hips", [
            Prim(d=rounded_rect_d(cx - s.hip_hw + 2, s.waist_y + 3, (s.hip_hw - 2) * 2, 24, 8), fill="#49617D"),
            Prim(d=rounded_rect_d(cx - s.leg_dx - 11, s.leg_top_y, 22, 305 - s.leg_top_y, 8), fill="#526C8A"),
            Prim(d=rounded_rect_d(cx - s.leg_dx - 12, 300, 24, 7.5, 3), fill="#C9D3DC"),
            *([] if sid in ("hedgehog", "raven", "tanuki", "koala", "snow_leopard", "fennec_fox", "tree_frog") else draw_shoe_back(cx - s.leg_dx, 318.0, s.foot_rx * 0.85, 13.0, "accent_primary")),
            Prim(d=rounded_rect_d(cx + s.leg_dx - 11, s.leg_top_y, 22, 305 - s.leg_top_y, 8), fill="#526C8A"),
            Prim(d=rounded_rect_d(cx + s.leg_dx - 12, 300, 24, 7.5, 3), fill="#C9D3DC"),
            *([] if sid in ("hedgehog", "raven", "tanuki", "koala", "snow_leopard", "fennec_fox", "tree_frog") else draw_shoe_back(cx + s.leg_dx, 318.0, s.foot_rx * 0.85, 13.0, "accent_primary")),
        ], z=38)

    # Rear torso + folded hoodie hood OR trench storm-flap & back belt!
    ny = s.neck_y + 1.0
    sh = s.shoulder_hw + 3.0
    hh = s.hip_hw + 4.0
    hem_y = s.crotch_y + (20.0 if s.default_outer == "trench_editorial" else 4.0)
    t_prims = [
        Prim(d=f"{move(cx - s.neck_hw - 2, ny)} {cubic(cx - sh, s.shoulder_y, cx - hh, s.chest_y, cx - hh + 2, hem_y)} {line(cx + hh - 2, hem_y)} {cubic(cx + hh, s.chest_y, cx + sh, s.shoulder_y, cx + s.neck_hw + 2, ny)} Z", grad=lin_grad(cx - hh, ny, cx + hh, hem_y, mid, lo)),
    ]
    if s.default_outer == "trench_editorial":
        t_prims.append(Prim(d=f"{move(cx - sh + 4, ny + 4)} {quad(cx, ny + 40, cx + sh - 4, ny + 4)} Z", fill=hi))
        t_prims.append(Prim(d=rounded_rect_d(cx - hh + 1, s.waist_y - 3, (hh - 1) * 2, 8.5, 4), fill="#B59164"))
        t_prims.append(Prim(d=f"{move(cx, s.waist_y + 5)} {line(cx, hem_y)}", stroke=INK_LIGHT, sw=1.4, opacity=0.30))
    else:
        # Draped cozy hood resting softly on upper back!
        t_prims.append(Prim(d=f"{move(cx - 26, ny + 2)} {cubic(cx - 32, ny + 32, cx - 10, ny + 44, cx, ny + 44)} {cubic(cx + 10, ny + 44, cx + 32, ny + 32, cx + 26, ny + 2)} Z", fill=hi))
    add("outfit_base", "torso", t_prims, z=50)

    # Rear arms
    if sid in ("red_fox", "capybara", "barn_owl", "tuxedo_cat", "cottontail_rabbit", "grizzly_bear", "sea_otter", "corgi", "red_panda", "shiba_inu", "emperor_penguin", "hedgehog", "raven", "tanuki", "koala", "snow_leopard", "fennec_fox", "tree_frog"):
        if sid == "red_fox":
            from .wardrobe.angles.red_fox_master import red_fox_bare_arms as _arms
        elif sid == "capybara":
            from .wardrobe.angles.capybara_master import capybara_bare_arms as _arms
        elif sid == "barn_owl":
            from .wardrobe.angles.barn_owl_master import barn_owl_bare_wings as _arms
        elif sid == "tuxedo_cat":
            from .wardrobe.angles.tuxedo_cat_master import tuxedo_cat_bare_arms as _arms
        elif sid == "cottontail_rabbit":
            from .wardrobe.angles.cottontail_rabbit_master import rabbit_bare_arms as _arms
        elif sid == "grizzly_bear":
            from .wardrobe.angles.grizzly_bear_master import bear_bare_arms as _arms
        elif sid == "corgi":
            from .wardrobe.angles.corgi_master import corgi_bare_arms as _arms
        elif sid == "red_panda":
            from .wardrobe.angles.red_panda_master import rp_bare_arms as _arms
        elif sid == "shiba_inu":
            from .wardrobe.angles.shiba_inu_master import shiba_bare_arms as _arms
        elif sid == "emperor_penguin":
            from .wardrobe.angles.emperor_penguin_master import penguin_bare_arms as _arms
        elif sid == "hedgehog":
            from .wardrobe.angles.hedgehog_master import hedgehog_bare_arms as _arms
        elif sid == "raven":
            from .wardrobe.angles.raven_master import raven_bare_arms as _arms
        elif sid == "tanuki":
            from .wardrobe.angles.tanuki_master import tanuki_bare_arms as _arms
        elif sid == "koala":
            from .wardrobe.angles.koala_master import koala_bare_arms as _arms
        elif sid == "snow_leopard":
            from .wardrobe.angles.snow_leopard_master import snow_leopard_bare_arms as _arms
        elif sid == "fennec_fox":
            from .wardrobe.angles.fennec_fox_master import fennec_bare_arms as _arms
        elif sid == "tree_frog":
            from .wardrobe.angles.tree_frog_master import frog_bare_arms as _arms
        else:
            from .wardrobe.angles.sea_otter_master import otter_bare_arms as _arms

        m_bk = _arms(s, "back")
        add("arm_l", "arm_l", [p for p in m_bk if p.bone_id == "arm_l"], z=52)
        add("arm_r", "arm_r", [p for p in m_bk if p.bone_id == "arm_r"], z=52)
    elif not s.is_bird:
        for side in (-1, 1):
            ax = cx + side * (s.shoulder_hw + 8.0)
            add("arm_l" if side < 0 else "arm_r", "arm_l" if side < 0 else "arm_r", [
                Prim(d=rounded_rect_d(ax - 9, s.shoulder_y + 6, 18, s.arm_len, 9), fill=lo),
                Prim(d=ellipse_d(ax, s.shoulder_y + s.arm_len + 7, 8.5, 8.0), fill=s.eff_paw),
            ], z=48)
    else:
        for side in (-1, 1):
            wx = cx + side * (s.shoulder_hw + 4.0)
            add("arm_l" if side < 0 else "arm_r", "arm_l" if side < 0 else "arm_r", [
                Prim(d=ellipse_d(wx, s.chest_y + 12, 11, 28), fill="fur_primary:-0.12"),
            ], z=48)

    if s.default_scarf:
        add("scarf", "scarf", [
            Prim(d=rounded_rect_d(cx - s.neck_hw - 10, ny, (s.neck_hw + 10) * 2, 18, 9), fill="accent_primary:-0.08"),
        ], z=58)

    # Back of ears (NO pink inner ear — pure back-of-fur + Fox dark tips!)
    if s.ear_style != "none":
        for side in (-1, 1):
            bx = cx + side * s.ear_base_x
            by = s.ear_base_y
            w, h = s.ear_w, s.ear_h
            if s.ear_style in ("fox_tall", "shiba_tri"):
                # True pointed cubic-Bezier rear ears peaking cleanly with dark velvet tips (mirror-safe!)
                tip_x = bx + side * 8.0
                tip_y = by - h - (10.0 if s.ear_style == "fox_tall" else 6.0)
                ep = [
                    Prim(d=f"{move(bx - side * w * 0.50, by + 10)} {cubic(bx - side * w * 0.48, by - h * 0.52, tip_x - side * 4, tip_y + 4, tip_x, tip_y)} {cubic(tip_x + side * 6, tip_y + 8, bx + side * w * 0.60, by - h * 0.42, bx + side * w * 0.52, by + 10)} Z", fill="fur_primary:-0.10"),
                    Prim(d=f"{move(tip_x - w * 0.22, tip_y + 16)} {cubic(tip_x - w * 0.14, tip_y + 7, tip_x - w * 0.04, tip_y + 2, tip_x, tip_y)} {cubic(tip_x + w * 0.06, tip_y + 2, tip_x + w * 0.16, tip_y + 7, tip_x + w * 0.22, tip_y + 16)} {quad(tip_x, tip_y + 13, tip_x - w * 0.22, tip_y + 16)} Z", fill="#3D2630"),
                ]
            elif s.ear_style == "owl_tufts":
                # Symmetric feathered sweeping rear owl ear-tufts (mirror-safe for side = -1 & +1!)
                tip_x = bx + side * w * 0.68
                tip_y = by - h - 10.0
                ep = [Prim(d=f"{move(bx - side * w * 0.36, by + 12)} {cubic(bx - side * w * 0.14, by - h * 0.50, tip_x - side * 4, tip_y + 4, tip_x, tip_y)} {cubic(tip_x - side * 1, tip_y + 12, bx + side * w * 0.44, by - h * 0.20, bx + side * w * 0.48, by + 12)} Z", fill="fur_primary:-0.12")]
            elif s.ear_style == "cat_pointed":
                # Symmetric tall pointed rear cat ears (mirror-safe for side = -1 & +1!)
                tip_x = bx + side * 6.0
                tip_y = by - h - 8.0
                ep = [Prim(d=f"{move(bx - side * w * 0.48, by + 10)} {cubic(bx - side * w * 0.42, by - h * 0.50, tip_x - side * 4, tip_y + 4, tip_x, tip_y)} {cubic(tip_x + side * 5, tip_y + 8, bx + side * w * 0.58, by - h * 0.42, bx + side * w * 0.52, by + 10)} Z", fill="fur_primary:-0.10")]
            elif s.ear_style == "corgi_wide":
                # Symmetric giant wide pointed rear Corgi radar ears (mirror-safe!)
                tip_x = bx + side * 11.0
                tip_y = by - h - 8.0
                ep = [Prim(d=f"{move(bx - side * w * 0.54, by + 12)} {cubic(bx - side * w * 0.48, by - h * 0.52, tip_x - side * 5, tip_y + 4, tip_x, tip_y)} {cubic(tip_x + side * 6, tip_y + 8, bx + side * w * 0.64, by - h * 0.36, bx + side * w * 0.58, by + 12)} Z", grad=lin_grad(bx - w, by - h, bx + w, by + 8, "fur_primary:+0.14", "fur_primary:-0.14"))]
            elif s.ear_style == "fennec_giant":
                # Symmetric iconic oversized desert-fox radar rear ears (mirror-safe!)
                tip_x = bx + side * 14.0
                tip_y = by - h - 8.0
                ep = [Prim(d=f"{move(bx - side * w * 0.52, by + 14)} {cubic(bx - side * w * 0.56, by - h * 0.58, tip_x - side * 5, tip_y + 4, tip_x, tip_y)} {cubic(tip_x + side * 6, tip_y + 8, bx + side * w * 0.66, by - h * 0.38, bx + side * w * 0.56, by + 14)} Z", grad=lin_grad(bx - w, by - h, bx + w, by + 10, "fur_primary:+0.16", "fur_primary:-0.14"))]
            elif s.ear_style == "rabbit_tall":
                # Symmetric tall rounded rear bunny ears (mirror-safe for side = -1 & +1!)
                ep = [Prim(d=tilted_ellipse_d(bx + side * 3.0, by - h * 0.46, w * 0.50, h * 0.54, side * 11), grad=lin_grad(bx - w, by - h, bx + w, by + 6, "fur_primary:+0.10", "fur_primary:-0.12"))]
            elif s.ear_style == "bear_round":
                # Symmetric plush round rear bear ears with sunlit upper rim!
                ep = [Prim(d=ellipse_d(bx, by - h * 0.30, w * 0.62, h * 0.62), grad=lin_grad(bx - w, by - h, bx + w, by + 4, "fur_primary:+0.14", "fur_primary:-0.14"))]
            elif s.ear_style == "koala_fuzzy":
                # Plush round rear koala ears with subtle fluffy white inner-rim peek!
                r = w * 0.62
                ep = [
                    Prim(d=ellipse_d(bx, by - h * 0.30, r, r), grad=lin_grad(bx - r, by - h, bx + r, by + 4, "fur_primary:+0.16", "fur_primary:-0.14")),
                    Prim(d=ellipse_d(bx - side * r * 0.44, by - h * 0.14, r * 0.36, r * 0.30), fill="#F7F1E8", opacity=0.72),
                ]
            elif s.ear_style == "panda_round":
                # Signature fuzzy white ear rim on back of round Red Panda & Tanuki ears!
                r = w * 0.60
                ep = [
                    Prim(d=ellipse_d(bx, by - h * 0.28, r + 2.4, r + 2.2), fill="#FFF6EA"),
                    Prim(d=ellipse_d(bx, by - h * 0.28, r * 0.86, r * 0.84), grad=lin_grad(bx - r, by - h, bx + r, by + 4, "fur_primary:+0.10", "fur_primary:-0.16")),
                ]
            elif s.ear_style == "raven_crest":
                if side < 0:
                    continue
                ep = [Prim(d=f"{move(116, 68)} {quad(110, 50, 124, 58)} {quad(128, 46, 134, 60)} {quad(141, 52, 139, 68)} Z", fill="#474166")]
            else:
                ep = [Prim(d=ellipse_d(bx, by - h * 0.28, w * 0.56, h * 0.56), fill="fur_primary:-0.12")]
            add("ears_back" if side < 0 else "ears_front", "ear_l" if side < 0 else "ear_r", ep, z=59)

    # Pure back of head (ZERO face/eyes/mouth!)
    ht, rx = s.head_top_y, s.head_rx_cheek
    bh_prims = [
        Prim(d=ellipse_d(cx, (ht + s.chin_y) * 0.5, rx * 0.94, (s.chin_y - ht) * 0.50), grad=lin_grad(cx - rx, ht, cx + rx, s.chin_y, "fur_primary:+0.10", "fur_primary:-0.14")),
    ]
    if sid == "barn_owl":
        for row_y, xs in ((96, (-14, 0, 14)), (110, (-22, -7, 7, 22)), (124, (-18, -5, 5, 18)), (138, (-12, 0, 12))):
            for ox in xs:
                bh_prims.append(Prim(d=ellipse_d(cx + ox, row_y, 5.2, 3.0), fill="#7A5A42", opacity=0.38))
    elif sid == "cottontail_rabbit":
        # Soft nape ambient occlusion under rear pear-shaped skull (zero knob bumps!)
        bh_prims.append(Prim(d=ellipse_d(cx, s.chin_y - 5.5, rx * 0.62, 5.2), fill="#6D5045", opacity=0.14))
        bh_prims.append(Prim(d=ellipse_d(cx - 8, s.head_top_y + 18, rx * 0.44, 10.0), fill="fur_primary:+0.14", opacity=0.28))
    elif sid == "grizzly_bear":
        bh_prims.append(Prim(d=ellipse_d(cx, s.chin_y - 5.5, rx * 0.64, 5.5), fill="#3E241A", opacity=0.16))
        bh_prims.append(Prim(d=ellipse_d(cx - 9, s.head_top_y + 19, rx * 0.46, 11.0), fill="fur_primary:+0.18", opacity=0.26))
    elif sid == "sea_otter":
        bh_prims.append(Prim(d=ellipse_d(cx, s.chin_y - 5.5, rx * 0.62, 5.2), fill="#422B1E", opacity=0.16))
        bh_prims.append(Prim(d=ellipse_d(cx - 8, s.head_top_y + 18, rx * 0.46, 10.5), fill="fur_primary:+0.18", opacity=0.26))
    elif sid == "hedgehog":
        # HERO radial spiky hedgehog quill fan across entire rear silhouette!
        qpts_b: list[tuple[float, float]] = []
        for i in range(13):
            ang = math.radians(-195 + i * (210.0 / 12.0))
            r_t = 58.0 if 1 <= i <= 11 else 49.0
            qpts_b.append((cx + math.cos(ang) * r_t, 120 + math.sin(ang) * r_t))
            if i < 12:
                am = math.radians(-195 + (i + 0.5) * (210.0 / 12.0))
                qpts_b.append((cx + math.cos(am) * 44.0, 120 + math.sin(am) * 44.0))
        bh_prims.insert(0, Prim(d=move(*qpts_b[0]) + " " + " ".join(line(*p) for p in qpts_b[1:]) + f" {line(cx, 152)} Z", fill="#6B4B3B"))
        # Layered mid-tone rear quill chevron textures for true gouache depth!
        for row_y, xs in ((108, (-24, -8, 8, 24)), (124, (-30, -14, 0, 14, 30)), (140, (-20, -6, 6, 20))):
            for ox in xs:
                bh_prims.append(Prim(d=f"{move(cx + ox - 5, row_y)} {line(cx + ox, row_y - 7)} {line(cx + ox + 5, row_y)} Z", fill="#9E795E", opacity=0.42))
    add_back_head_details(s, cx, bh_prims)
    add("head", "head", bh_prims, z=60)

    if s.default_headwear == "beret_guava":
        add("headwear", "headwear", [Prim(d=ellipse_d(cx, s.head_top_y + 2, 34, 20), fill="accent_primary:-0.08")], z=153)
    elif s.default_headwear == "beanie_knit":
        cy_h = s.head_top_y + 18.0
        cr_y = s.head_top_y - 24.0
        pom_y = 0.25 * cy_h + 0.75 * cr_y - 2.5
        add("headwear", "headwear", [
            Prim(d=f"{move(cx - 38, cy_h)} {cubic(cx - 36, cr_y, cx + 36, cr_y, cx + 38, cy_h)} Z", fill="accent_primary:-0.06"),
            Prim(d=rounded_rect_d(cx - 41, cy_h - 12, 82, 16, 8), fill="accent_secondary:-0.06"),
            Prim(d=ellipse_d(cx, pom_y, 8.8, 7.6), grad=rad_grad(cx - 2.5, pom_y - 2.2, 9.2, (0.0, "accent_secondary:+0.28", 1.0), (1.0, "accent_secondary:-0.16", 1.0))),
        ], z=153)
    elif sid == "capybara":
        add("markings", "head", [
            Prim(d=ellipse_d(cx, s.head_top_y + 6.6, 10.0, 2.6), fill="#3E241C", opacity=0.22),
            Prim(d=ellipse_d(cx, s.head_top_y - 1, 11.5, 9), grad=rad_grad(cx - 3, s.head_top_y - 4.0, 12.5, (0.0, "#FFE584", 1.0), (1.0, "#CE7622", 1.0))),
            Prim(d=ellipse_d(cx - 3.5, s.head_top_y - 4.2, 3.0, 1.8), fill="#FFF6D6", opacity=0.70),
            Prim(d=f"{move(cx, s.head_top_y - 9)} {cubic(cx + 6, s.head_top_y - 15, cx + 13, s.head_top_y - 12, cx + 9, s.head_top_y - 7)} Z", fill="#5E8E52"),
        ], z=61)

    # HERO FOREGROUND TAIL emerging cleanly from lower back (ON TOP of hoodie/trench!)
    if sid == "red_fox":
        # Dynamic diagonal S-curved bushy rear fox tail with scalloped cream tip!
        add("tail", "tail", [
            Prim(d=f"{move(cx - 2, s.hip_y - 2)} {cubic(cx + 26, s.hip_y - 4, cx + 52, s.hip_y - 28, cx + 44, s.hip_y - 68)} {cubic(cx + 38, s.hip_y - 76, cx + 24, s.hip_y - 62, cx + 12, s.hip_y - 36)} {quad(cx + 2, s.hip_y - 16, cx - 2, s.hip_y - 2)} Z", grad=lin_grad(cx, s.hip_y - 72, cx + 46, s.hip_y, "fur_primary:+0.18", "fur_primary", "fur_primary:-0.20")),
            Prim(d=f"{move(cx + 22, s.hip_y - 50)} {cubic(cx + 28, s.hip_y - 66, cx + 38, s.hip_y - 74, cx + 44, s.hip_y - 68)} {cubic(cx + 50, s.hip_y - 56, cx + 46, s.hip_y - 44, cx + 38, s.hip_y - 40)} {quad(cx + 30, s.hip_y - 48, cx + 22, s.hip_y - 50)} Z", grad=lin_grad(cx + 24, s.hip_y - 72, cx + 46, s.hip_y - 40, "#FFFBF4", s.fur_secondary, "#DFCEB8")),
        ], z=64)
    elif sid == "tuxedo_cat":
        # Graceful rear white-tipped S-curve tuxedo cat tail!
        add("tail", "tail", [
            Prim(d=f"{move(cx - 2, s.hip_y - 2)} {cubic(cx + 26, s.hip_y + 2, cx + 42, s.hip_y - 24, cx + 30, s.hip_y - 58)} {cubic(cx + 24, s.hip_y - 70, cx + 14, s.hip_y - 62, cx + 20, s.hip_y - 48)} {cubic(cx + 28, s.hip_y - 24, cx + 16, s.hip_y - 8, cx - 2, s.hip_y - 8)} Z", grad=lin_grad(cx, s.hip_y - 66, cx + 40, s.hip_y, "fur_primary:+0.14", "fur_primary", "fur_primary:-0.16")),
            Prim(d=f"{move(cx + 33.5, s.hip_y - 47)} {cubic(cx + 32, s.hip_y - 60, cx + 26, s.hip_y - 67, cx + 20, s.hip_y - 64)} {cubic(cx + 16.5, s.hip_y - 58, cx + 19, s.hip_y - 49, cx + 24, s.hip_y - 43.5)} {cubic(cx + 27.5, s.hip_y - 46, cx + 30.5, s.hip_y - 48, cx + 33.5, s.hip_y - 47)} Z", grad=lin_grad(cx + 17, s.hip_y - 65, cx + 34, s.hip_y - 43, "#FFFDF8", "#FFF7EC", "#E8E0D5")),
        ], z=64)
    elif sid == "cottontail_rabbit":
        # HERO foreground plush scalloped cotton-puff tail on lower back!
        ty_b = s.hip_y + 4.0
        add("tail", "tail", [
            Prim(
                d=f"{move(cx - 14, ty_b + 1)} {cubic(cx - 19, ty_b - 13, cx - 4, ty_b - 20, cx + 4, ty_b - 12)} {cubic(cx + 15, ty_b - 14, cx + 19, ty_b + 2, cx + 11, ty_b + 11)} {cubic(cx + 4, ty_b + 18, cx - 11, ty_b + 16, cx - 14, ty_b + 1)} Z",
                grad=rad_grad(cx - 4, ty_b - 4, 19.0, (0.0, "#FFFFFF", 1.0), (0.72, "#F6EFE6", 1.0), (1.0, "#DFD1C3", 1.0)),
            ),
            Prim(d=ellipse_d(cx, ty_b + 13.0, 12.0, 3.0), fill="#3E2735", opacity=0.14),
        ], z=64)
    elif sid == "grizzly_bear":
        # HERO foreground plush rounded bear nub tail!
        ty_b = s.hip_y + 4.0
        add("tail", "tail", [
            Prim(d=ellipse_d(cx, ty_b, 12.0, 11.5), grad=rad_grad(cx - 3.5, ty_b - 3.5, 13.5, (0.0, "fur_primary:+0.18", 1.0), (0.72, "fur_primary", 1.0), (1.0, "fur_primary:-0.20", 1.0))),
            Prim(d=ellipse_d(cx, ty_b + 10.5, 9.5, 2.8), fill="#2E1B16", opacity=0.18),
        ], z=64)
    elif sid == "sea_otter":
        # HERO foreground sleek tapered otter rudder tail curving gracefully down-right!
        ty_b = s.hip_y - 4.0
        add("tail", "tail", [
            Prim(d=f"{move(cx - 6, ty_b)} {cubic(cx - 2, ty_b + 20, cx + 12, ty_b + 42, cx + 22, ty_b + 48)} {cubic(cx + 28, ty_b + 38, cx + 20, ty_b + 14, cx + 10, ty_b - 2)} Z", grad=lin_grad(cx - 4, ty_b, cx + 24, ty_b + 48, "fur_primary:+0.14", "fur_primary", "fur_primary:-0.20")),
        ], z=64)
    elif sid == "emperor_penguin":
        # Cute stubby penguin wedge tail emerging cleanly beneath hoodie hem!
        ty_b = s.hip_y + 10.0
        add("tail", "tail", [
            Prim(d=f"{move(cx - 11, ty_b - 4)} {quad(cx, ty_b + 24, cx + 11, ty_b - 4)} Z", fill="#2F384A"),
        ], z=64)
    elif sid == "tanuki":
        # Dynamic diagonal S-curved bushy ringed Tanuki tail with dark espresso tip!
        ty_b = s.hip_y - 2.0
        tp_b = [
            Prim(d=f"{move(cx - 4, ty_b)} {cubic(cx + 24, ty_b - 2, cx + 48, ty_b - 26, cx + 40, ty_b - 66)} {cubic(cx + 34, ty_b - 76, cx + 20, ty_b - 62, cx + 10, ty_b - 36)} {quad(cx, ty_b - 14, cx - 4, ty_b)} Z", grad=lin_grad(cx, ty_b - 72, cx + 44, ty_b, "fur_primary:+0.16", "fur_primary", "fur_primary:-0.20")),
            Prim(d=tilted_ellipse_d(cx + 18, ty_b - 19, 8.8, 3.8, -32), fill="#44302A"),
            Prim(d=tilted_ellipse_d(cx + 28, ty_b - 35, 9.6, 3.8, -20), fill="#44302A"),
            Prim(d=tilted_ellipse_d(cx + 33, ty_b - 51, 8.6, 3.6, -10), fill="#44302A"),
            Prim(d=tilted_ellipse_d(cx + 33, ty_b - 64, 7.6, 5.2, -14), fill="#33221E"),
        ]
        add("tail", "tail", tp_b, z=64)
    elif sid == "shiba_inu":
        # HERO foreground plump curled Shiba donut/cinnabon tail centered on lower back!
        ty_b = s.hip_y - 10.0
        add("tail", "tail", [
            Prim(d=f"{move(cx - 4, ty_b + 16)} {cubic(cx - 24, ty_b + 14, cx - 28, ty_b - 14, cx - 8, ty_b - 22)} {cubic(cx + 14, ty_b - 28, cx + 30, ty_b - 8, cx + 24, ty_b + 12)} {cubic(cx + 18, ty_b + 24, cx + 4, ty_b + 22, cx - 2, ty_b + 12)} {cubic(cx - 8, ty_b + 2, cx + 4, ty_b - 4, cx + 10, ty_b + 2)} {cubic(cx + 6, ty_b + 12, cx - 2, ty_b + 14, cx - 4, ty_b + 16)} Z", grad=lin_grad(cx - 24, ty_b - 24, cx + 24, ty_b + 20, "fur_primary:+0.20", "fur_primary", "fur_primary:-0.18")),
            Prim(d=f"{move(cx - 2, ty_b - 20)} {cubic(cx + 14, ty_b - 22, cx + 24, ty_b - 8, cx + 18, ty_b + 6)} {cubic(cx + 12, ty_b - 4, cx + 2, ty_b - 10, cx - 2, ty_b - 20)} Z", fill=s.fur_secondary),
            Prim(d=ellipse_d(cx, ty_b + 20.0, 14.0, 3.2), fill="#3E2735", opacity=0.14),
        ], z=64)
    elif sid == "red_panda":
        # Dynamic diagonal S-curved bushy ringed red panda tail with dark velvet tip!
        ty_b = s.hip_y - 2.0
        tp = [
            Prim(d=f"{move(cx - 4, ty_b)} {cubic(cx + 24, ty_b - 2, cx + 48, ty_b - 26, cx + 40, ty_b - 66)} {cubic(cx + 34, ty_b - 76, cx + 20, ty_b - 62, cx + 10, ty_b - 36)} {quad(cx, ty_b - 14, cx - 4, ty_b)} Z", grad=lin_grad(cx, ty_b - 72, cx + 44, ty_b, "fur_primary:+0.16", "fur_primary", "fur_primary:-0.20")),
            Prim(d=tilted_ellipse_d(cx + 18, ty_b - 19, 8.8, 3.8, -32), fill="#F2CAA0"),
            Prim(d=tilted_ellipse_d(cx + 28, ty_b - 35, 9.6, 3.8, -20), fill="#F2CAA0"),
            Prim(d=tilted_ellipse_d(cx + 33, ty_b - 51, 8.6, 3.6, -10), fill="#F2CAA0"),
            Prim(d=tilted_ellipse_d(cx + 33, ty_b - 64, 7.6, 5.2, -14), fill="#3E2826"),
        ]
        add("tail", "tail", tp, z=64)
    else:
        w3_btail = build_back_tail_parts(s, cx)
        if w3_btail is not None:
            add("tail", "tail", w3_btail, z=64)
    return parts, slots
