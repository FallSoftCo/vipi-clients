"""Modular per-species turnaround detail builders for Mirror Wave 3 (#13–#18).

Kept separate from ``turnaround_angles.py`` so both files stay well below
the repository's 600 soft / 950 hard Python LOC guidelines.
"""

from __future__ import annotations

import math

from .geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d, tilted_ellipse_d
from .negspace_jaws import two_plane_split_beak
from .schema import CREAM_HI, INK_LIGHT, Prim, lin_grad, rad_grad
from .shape_style import _dim_paint as _tint
from .species_registry import SpeciesSpec


def add_3q_head_details(s: SpeciesSpec, cx: float, ht: float, h_prims: list[Prim]) -> None:
    """Append Wave 3 species-specific 3/4 RIGHT head markings."""
    sid = s.species_id
    if sid == "snow_leopard":
        # Plush cream muzzle cushion beneath rosette-dappled icy forehead!
        h_prims.append(Prim(
            d=f"{move(cx + 8, s.nose_y - 10)} {cubic(cx + 28, s.nose_y - 8, cx + s.head_rx_cheek * 0.86, s.head_y_cheek + 4, cx + 12, s.chin_y - 1)} {cubic(cx - 18, s.chin_y - 1, cx - s.head_rx_cheek * 0.78, s.head_y_cheek + 4, cx + 8, s.nose_y - 10)} Z",
            fill="#F4F2EE", opacity=0.90,
        ))
    elif sid == "koala":
        # Soft sunlit forehead sheen & subtle chin warmth on velvet eucalyptus fur!
        h_prims.append(Prim(d=ellipse_d(cx - 2, ht + 16, 22.0, 9.0), fill="fur_primary:+0.20", opacity=0.28))
        h_prims.append(Prim(d=ellipse_d(cx + 12, s.chin_y - 3.5, 16.0, 3.2), fill="#333738", opacity=0.14))
    elif sid == "corgi":
        # Signature cream Corgi forehead stripe (blaze) flowing cleanly toward beret!
        h_prims.append(Prim(
            d=f"{move(cx + 12, ht + 14)} {quad(cx + 16, s.eye_y - 6, cx + 19, s.nose_y - 4)} {quad(cx + 10, s.nose_y - 2, cx + 4, s.nose_y - 6)} {quad(cx + 7, s.eye_y - 6, cx + 12, ht + 14)} Z",
            fill=s.fur_secondary,
        ))


def build_3q_eyes_override(s: SpeciesSpec, near_ex: float, far_ex: float, ey: float) -> list[Prim] | None:
    """Return bespoke 3/4 RIGHT eyes for Wave 3 species with signature irises."""
    sid = s.species_id
    if sid == "snow_leopard":
        prims: list[Prim] = []
        for ex, sc in ((near_ex, 1.0), (far_ex, 0.84)):
            er = 8.4 * s.eye_scale * sc
            prims.append(Prim(d=ellipse_d(ex, ey, er, er * 1.02), grad=rad_grad(ex, ey - 1.0, er, (0.0, "#A0D4E2", 1.0), (0.64, "#5A96A8", 1.0), (1.0, "#2F5666", 1.0))))
            prims.append(Prim(d=ellipse_d(ex + 0.5, ey, er * 0.48, er * 0.72), fill="#241822"))
            prims.append(Prim(d=ellipse_d(ex - er * 0.25, ey - er * 0.25, er * 0.24, er * 0.21), fill=CREAM_HI, opacity=0.90))
        return prims
    return None


def build_profile_tail_parts(s: SpeciesSpec) -> list[Prim] | None:
    """Return bespoke side-profile RIGHT tail primitives for Wave 3 species."""
    sid = s.species_id
    if sid == "snow_leopard":
        d_tail = f"{move(108, 224)} {cubic(58, 218, 44, 174, 70, 150)} {cubic(88, 166, 92, 206, 114, 216)} Z"
        tp = [Prim(d=d_tail, grad=lin_grad(48, 150, 110, 224, "#F2F0EC", "fur_primary", "fur_primary:-0.16"))]
        for ox, oy in ((82, 206), (70, 186), (70, 166)):
            tp.append(Prim(d=ellipse_d(ox, oy, 4.8, 3.6), fill="#59535C", opacity=0.72))
        tp.append(Prim(d=ellipse_d(73, 155, 3.2, 2.5), fill="#4E4852", opacity=0.78))
        return tp
    if sid == "corgi":
        # Cute plush cream corgi bun-puff nub tail!
        return [Prim(
            d=ellipse_d(98.0, 228.0, 11.5, 10.5),
            grad=rad_grad(95.0, 225.0, 13.0, (0.0, "#FFFFFF", 1.0), (0.72, s.fur_secondary, 1.0), (1.0, "#DFCEB8", 1.0)),
        )]
    if sid == "raven":
        # Sleek fanned corvid tail feathers extending behind trench coat hem!
        return [
            Prim(d=f"{move(106, 240)} {line(74, 272)} {quad(90, 278, 112, 256)} Z", fill="#353149"),
            Prim(d=f"{move(106, 242)} {line(82, 266)} {quad(92, 270, 109, 252)} Z", fill="#5B567E", opacity=0.45),
        ]
    if sid == "fennec_fox":
        # Lush bushy sandy desert-fox tail with dark espresso tip!
        d_tail = f"{move(108, 224)} {cubic(60, 218, 48, 174, 72, 152)} {cubic(88, 168, 92, 206, 114, 216)} Z"
        return [
            Prim(d=d_tail, grad=lin_grad(52, 152, 110, 224, "fur_primary:+0.18", "fur_primary", "fur_primary:-0.16")),
            Prim(d=f"{move(61, 174)} {cubic(59, 159, 66, 152, 72, 151)} {cubic(82, 158, 84, 172, 79, 180)} {quad(70, 172, 61, 174)} Z", fill="#3E2A2A"),
        ]
    return None


def add_profile_head_details(s: SpeciesSpec, ht: float, hp: list[Prim]) -> None:
    """Append Wave 3 species-specific side-profile RIGHT head markings."""
    sid = s.species_id
    if sid == "snow_leopard":
        hp.append(Prim(
            d=f"{move(124, s.nose_y - 12)} {cubic(138, s.nose_y - 15, 157, s.nose_y - 9, 167, s.nose_y)} {cubic(169, s.nose_y + 11, 162, s.chin_y - 0.5, 144, s.chin_y - 0.5)} {cubic(128, s.chin_y - 0.5, 117, s.chin_y - 6, 124, s.nose_y - 12)} Z",
            grad=lin_grad(120, s.nose_y - 14, 168, s.chin_y, "#FAF8F4", "#ECEAE4", "#D0CCC6"),
        ))
        for ox, oy, rx_r, ry_r in ((108, 92, 4.0, 2.8), (126, 82, 3.8, 2.6), (144, 90, 3.4, 2.4), (104, 122, 3.8, 2.8)):
            hp.append(Prim(d=ellipse_d(ox, oy, rx_r, ry_r), fill="#5A555E", opacity=0.62))
        hp.append(Prim(d=ellipse_d(130, s.eye_y + 15.0, 8.2, 4.8), grad=rad_grad(130, s.eye_y + 15.0, 9.0, (0.0, "#E5989B", 0.36), (1.0, "#F2C0C0", 0.0))))
    elif sid == "koala":
        hp.append(Prim(d=ellipse_d(118, ht + 18, 22.0, 9.0), fill="fur_primary:+0.20", opacity=0.28))
        hp.append(Prim(d=ellipse_d(131, s.eye_y + 15.5, 8.8, 5.2), grad=rad_grad(131, s.eye_y + 15.5, 9.6, (0.0, "#E08D8A", 0.36), (1.0, "#E8B0AD", 0.0))))
        hp.append(Prim(d=ellipse_d(146, s.chin_y - 3.2, 14.5, 3.0), fill="#333738", opacity=0.14))
    elif sid == "corgi":
        # Arched cream corgi cheek/muzzle blaze + iconic forehead stripe + blush!
        hp.append(Prim(
            d=f"{move(124, s.eye_y + 11)} {cubic(138, s.eye_y + 7, 154, s.nose_y - 10, 168, s.nose_y - 1)} {cubic(170, s.nose_y + 12, 162, s.chin_y - 1, 144, s.chin_y - 1)} {cubic(128, s.chin_y - 1, 116, s.chin_y - 7, 124, s.eye_y + 11)} Z",
            grad=lin_grad(120, s.eye_y + 9, 169, s.chin_y, "#FFFDF8", s.fur_secondary, "#E5D5BE"),
        ))
        hp.append(Prim(
            d=f"{move(144, ht + 16)} {quad(152, s.eye_y - 4, 158, s.nose_y - 4)} {quad(148, s.nose_y - 4, 142, s.nose_y - 8)} {quad(141, s.eye_y - 4, 144, ht + 16)} Z",
            fill=s.fur_secondary, opacity=0.92,
        ))
        hp.append(Prim(d=ellipse_d(130, s.eye_y + 15.0, 8.2, 4.8), grad=rad_grad(130, s.eye_y + 15.0, 9.0, (0.0, "#EA8A7B", 0.36), (1.0, "#F5B8AA", 0.0))))
    elif sid == "raven":
        # Tufted 3-feather corvid crown crest + iridescent slate-violet face sheen + subtle rosy cheek!
        hp.append(Prim(d=f"{move(112, 68)} {quad(108, 50, 121, 58)} {quad(124, 46, 132, 60)} {quad(138, 52, 135, 68)} Z", fill="#474166"))
        hp.append(Prim(d=ellipse_d(144, s.eye_y + 4, 24.0, 21.0), fill="#5B567E", opacity=0.68))
        hp.append(Prim(d=ellipse_d(132, s.eye_y + 15.0, 8.0, 4.6), grad=rad_grad(132, s.eye_y + 15.0, 8.8, (0.0, "#C97F84", 0.34), (1.0, "#E5A8AC", 0.0))))
    elif sid == "tree_frog":
        # Iconic perched frog eye-dome bump + glossy crown highlight + soft rosy blush!
        hp.insert(0, Prim(d=ellipse_d(144.0, s.eye_y + 2.0, 14.5, 14.5), fill="fur_primary"))
        hp.append(Prim(d=ellipse_d(122.0, ht + 16.0, 22.0, 8.0), fill="fur_primary:+0.22", opacity=0.34))
        hp.append(Prim(d=ellipse_d(131.0, s.eye_y + 28.0, 9.0, 5.2), grad=rad_grad(131.0, s.eye_y + 28.0, 10.0, (0.0, "#EA8A7B", 0.44), (1.0, "#F5B8AA", 0.0))))
    elif sid == "fennec_fox":
        # Lush arched cream fennec cheek-ruff + rosy desert blush!
        hp.append(Prim(
            d=f"{move(120, s.eye_y + 10)} {cubic(134, s.eye_y + 7, 150, s.nose_y - 11, 169, s.nose_y - 3)} {cubic(171, s.nose_y + 12, 163, s.chin_y - 1, 144, s.chin_y - 1)} {cubic(126, s.chin_y - 1, 111, s.chin_y - 7, 120, s.eye_y + 10)} Z",
            grad=lin_grad(116, s.eye_y + 8, 169, s.chin_y, "#FFFDF8", s.fur_secondary, "#E4D3BA"),
        ))
        hp.append(Prim(d=ellipse_d(130, s.eye_y + 15.0, 8.2, 4.8), grad=rad_grad(130, s.eye_y + 15.0, 9.0, (0.0, "#EA8A7B", 0.36), (1.0, "#F5B8AA", 0.0))))


def build_profile_eyes_override(s: SpeciesSpec, ey: float) -> list[Prim] | None:
    """Return bespoke side-profile RIGHT eyes for Wave 3 species."""
    sid = s.species_id
    if sid == "snow_leopard":
        er = 8.4 * s.eye_scale
        return [
            Prim(d=ellipse_d(144, ey, er, er * 1.02), grad=rad_grad(144, ey - 1.0, er, (0.0, "#A0D4E2", 1.0), (0.64, "#5A96A8", 1.0), (1.0, "#2F5666", 1.0))),
            Prim(d=ellipse_d(145, ey, er * 0.44, er * 0.72), fill="#241822"),
            Prim(d=ellipse_d(141.8, ey - 2.2, 2.1, 1.8), fill=CREAM_HI, opacity=0.90),
        ]
    if sid == "tree_frog":
        # Iconic warm golden-cream amphibian iris perched atop the frog dome!
        return [
            Prim(d=ellipse_d(144.0, ey, 9.6, 9.4), fill="#EFE0A4"),
            Prim(d=ellipse_d(145.2, ey, 5.4, 5.6), fill="#2B1C25"),
            Prim(d=ellipse_d(142.4, ey - 2.2, 2.2, 1.8), fill=CREAM_HI, opacity=0.90),
        ]
    return None


def build_profile_nose_override(s: SpeciesSpec, ny: float) -> list[Prim] | None:
    """Return bespoke side-profile RIGHT nose/beak primitives (without mouth) for Wave 3 species."""
    sid = s.species_id
    if sid == "koala":
        return [
            Prim(d=ellipse_d(164.0, ny + 1.0, 10.6, 13.0), grad=lin_grad(154, ny - 12, 174, ny + 14, "#544E52", "#3E383C", "#2A2528")),
            Prim(d=ellipse_d(161.2, ny - 4.2, 3.4, 2.2), fill="#A6A0A8", opacity=0.58),
        ]
    if sid == "raven":
        return two_plane_split_beak(159, ny + 1.5, 188, ny + 2.5, "#7E799C", "#3D3952", height_up=9.2, height_dn=7.8, hook_dn=3.0)
    if sid == "tree_frog":
        # Delicate amphibian nostril dot — ZERO mammal button nose!
        return [Prim(d=ellipse_d(164.0, ny - 2.0, 1.7, 1.4), fill="#365C32", opacity=0.88)]
    return None


def add_back_head_details(s: SpeciesSpec, cx: float, bh_prims: list[Prim]) -> None:
    """Append Wave 3 species-specific rear head markings."""
    sid = s.species_id
    if sid == "snow_leopard":
        # Organic asymmetrical snow-leopard rosette clusters across rear skull (never grid polka dots!)
        for ox, oy, rx_r, ry_r, ang in (
            (-22, 92, 4.4, 3.0, -18), (6, 86, 4.0, 2.8, 12), (24, 96, 3.6, 2.6, 24),
            (-12, 108, 4.8, 3.1, -10), (16, 112, 4.2, 2.9, 16), (-28, 122, 3.5, 2.6, -24),
            (-2, 128, 4.5, 3.2, 8), (22, 130, 3.8, 2.6, -14), (-16, 140, 3.4, 2.4, 10),
        ):
            bh_prims.append(Prim(d=tilted_ellipse_d(cx + ox, oy, rx_r, ry_r, ang), fill="#5A555E", opacity=0.52))
        bh_prims.append(Prim(d=ellipse_d(cx, s.chin_y - 5.5, s.head_rx_cheek * 0.58, 5.0), fill="#504A54", opacity=0.14))
    elif sid == "koala":
        bh_prims.append(Prim(d=ellipse_d(cx - 8, s.head_top_y + 19, s.head_rx_cheek * 0.44, 10.5), fill="fur_primary:+0.20", opacity=0.28))
        bh_prims.append(Prim(d=ellipse_d(cx, s.chin_y - 5.5, s.head_rx_cheek * 0.60, 5.2), fill="#333738", opacity=0.16))
    elif sid == "corgi":
        bh_prims.append(Prim(d=ellipse_d(cx - 8, s.head_top_y + 18, s.head_rx_cheek * 0.44, 10.0), fill="fur_primary:+0.18", opacity=0.26))
        bh_prims.append(Prim(d=ellipse_d(cx, s.chin_y - 5.5, s.head_rx_cheek * 0.60, 5.2), fill="#6D4420", opacity=0.14))
    elif sid == "raven":
        # Subtle iridescent indigo-teal sheen across back of corvid skull!
        bh_prims.append(Prim(d=ellipse_d(cx - 8, s.head_top_y + 20, s.head_rx_cheek * 0.48, 12.0), fill="#66628E", opacity=0.40))
        bh_prims.append(Prim(d=ellipse_d(cx, s.chin_y - 5.5, s.head_rx_cheek * 0.56, 5.0), fill="#221E30", opacity=0.22))
    elif sid == "fennec_fox":
        bh_prims.append(Prim(d=ellipse_d(cx - 8, s.head_top_y + 18, s.head_rx_cheek * 0.44, 10.0), fill="fur_primary:+0.18", opacity=0.26))
        bh_prims.append(Prim(d=ellipse_d(cx, s.chin_y - 5.5, s.head_rx_cheek * 0.58, 5.0), fill="#8B6B46", opacity=0.14))
    elif sid == "tree_frog":
        # Symmetrical perched rear green frog eye-dome bumps + subtle dorsal moss spots!
        for side in (-1, 1):
            bh_prims.insert(0, Prim(d=ellipse_d(cx + side * s.eye_dx, s.eye_y + 2.0, 14.5, 14.5), fill="fur_primary:-0.08"))
        for ox, oy, rx_d, ry_d in ((-16, 108, 4.5, 3.4), (18, 114, 4.0, 3.0), (0, 128, 5.0, 3.5)):
            bh_prims.append(Prim(d=ellipse_d(cx + ox, oy, rx_d, ry_d), fill="#3B6947", opacity=0.32))


def build_back_tail_parts(s: SpeciesSpec, cx: float) -> list[Prim] | None:
    """Return bespoke HERO foreground rear tail primitives for Wave 3 species."""
    sid = s.species_id
    if sid == "snow_leopard":
        ty_b = s.hip_y - 2.0
        tp = [
            Prim(
                d=f"{move(cx - 4, ty_b)} {cubic(cx + 26, ty_b - 2, cx + 52, ty_b - 28, cx + 42, ty_b - 68)} {cubic(cx + 36, ty_b - 78, cx + 22, ty_b - 62, cx + 10, ty_b - 36)} {quad(cx, ty_b - 14, cx - 4, ty_b)} Z",
                grad=lin_grad(cx, ty_b - 74, cx + 48, ty_b, "#F2F0EC", "fur_primary", "fur_primary:-0.18"),
            ),
        ]
        for ox, oy, rx_r, ry_r in ((18, -18, 4.4, 3.3), (30, -34, 4.8, 3.5), (34, -50, 4.2, 3.2), (32, -64, 3.5, 2.6)):
            tp.append(Prim(d=ellipse_d(cx + ox, ty_b + oy, rx_r, ry_r), fill="#59535C", opacity=0.72))
        return tp
    if sid == "corgi":
        # HERO foreground fluffy cream corgi bun-puff tail!
        ty_b = s.hip_y + 4.0
        return [
            Prim(d=ellipse_d(cx, ty_b, 13.0, 11.5), grad=rad_grad(cx - 3.5, ty_b - 3.5, 14.5, (0.0, "#FFFFFF", 1.0), (0.72, s.fur_secondary, 1.0), (1.0, "#DFCEB8", 1.0))),
            Prim(d=ellipse_d(cx, ty_b + 11.0, 10.5, 2.8), fill="#5A391C", opacity=0.14),
        ]
    if sid == "raven":
        # Sleek fanned corvid tail feathers emerging cleanly below trench coat hem!
        ty_b = s.hip_y + 24.0
        return [
            Prim(d=f"{move(cx - 12, ty_b - 4)} {line(cx - 16, ty_b + 26)} {quad(cx, ty_b + 34, cx + 16, ty_b + 26)} {line(cx + 12, ty_b - 4)} Z", fill="#353149"),
            Prim(d=f"{move(cx - 5, ty_b - 2)} {line(cx - 4, ty_b + 28)} {quad(cx, ty_b + 32, cx + 4, ty_b + 28)} {line(cx + 5, ty_b - 2)} Z", fill="#5B567E", opacity=0.52),
        ]
    if sid == "fennec_fox":
        # Dynamic diagonal S-curved bushy desert-fox tail with dark espresso tip!
        ty_b = s.hip_y - 2.0
        return [
            Prim(d=f"{move(cx - 2, ty_b)} {cubic(cx + 26, ty_b - 4, cx + 52, ty_b - 28, cx + 42, ty_b - 68)} {cubic(cx + 36, ty_b - 76, cx + 22, ty_b - 60, cx + 12, ty_b - 36)} {quad(cx + 2, ty_b - 14, cx - 2, ty_b)} Z", grad=lin_grad(cx, ty_b - 72, cx + 46, ty_b, "fur_primary:+0.18", "fur_primary", "fur_primary:-0.18")),
            Prim(d=f"{move(cx + 24, ty_b - 52)} {cubic(cx + 29, ty_b - 66, cx + 37, ty_b - 73, cx + 42, ty_b - 68)} {cubic(cx + 47, ty_b - 58, cx + 44, ty_b - 48, cx + 36, ty_b - 44)} {quad(cx + 30, ty_b - 50, cx + 24, ty_b - 52)} Z", fill="#3E2A2A"),
        ]
    return None
