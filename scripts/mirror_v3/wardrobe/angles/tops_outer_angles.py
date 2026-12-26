"""True 3D multi-angle variants (__3q, __prof, __back) for outerwear (9), tops (7), and bottoms (2)."""

from __future__ import annotations

from ...geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d
from ...schema import CREAM_HI, PartDef, Prim, SpeciesFit, lin_grad, shift_hex
from ...species_registry import SpeciesSpec
from ..helpers import V4_IDS
from .common import (
    back_vent_and_yoke,
    button_dots,
    default_shoe_under_trousers,
    leg_pair_xs,
    make_angle_parts,
    neck_shadow_prim,
    sheen_plane,
    sleeve_prims,
    torso_bounds,
    torso_shell_d,
)
from .alpaca_master import alpaca_trench_fit
from .barn_owl_master import barn_owl_trench_fit
from .capybara_master import capybara_trench_fit
from .cottontail_rabbit_master import rabbit_trench_fit
from .corgi_master import corgi_trench_fit
from .emperor_penguin_master import penguin_trench_fit
from .grizzly_bear_master import bear_trench_fit
from .hedgehog_master import hedgehog_trench_fit
from .narwhal_master import narwhal_trench_fit
from .raven_master import raven_trench_fit
from .octopus_master import octopus_trench_fit
from .red_fox_master import red_fox_trench_fit
from .red_panda_master import rp_trench_fit
from .sea_otter_master import otter_trench_fit
from .shiba_inu_master import shiba_trench_fit
from .koala_master import koala_trench_fit
from .fennec_fox_master import fennec_trench_fit
from .tree_frog_master import frog_trench_fit
from .snow_leopard_master import snow_leopard_trench_fit
from .axolotl_master import axolotl_trench_fit
from .blue_whale_master import bw_trench_fit
from .brachiosaurus_master import br_trench_fit
from .ankylosaurus_master import ak_trench_fit
from .flamingo_master import fl_trench_fit
from .kingfisher_master import kf_trench_fit
from .pangolin_master import pg_trench_fit
from .parasaurolophus_master import ps_trench_fit
from .atlantic_puffin_master import pf_trench_fit
from .raccoon_master import rc_trench_fit
from .highland_cow_master import hcow_trench_fit
from .sea_turtle_master import turtle_trench_fit
from .stegosaurus_master import stego_trench_fit
from .tanuki_master import tanuki_trench_fit
from .t_rex_master import trex_trench_fit
from .triceratops_master import triceratops_trench_fit
from .tuxedo_cat_master import tuxedo_cat_trench_fit


def _hem_long(s: SpeciesSpec, extra: float = 26.0) -> float:
    h = max(s.crotch_y + extra, 272.0)
    return 262.0 if s.species_id == "octopus" else (276.0 if s.species_id == "atlantic_puffin" else h)


def _hem_mid(s: SpeciesSpec) -> float:
    return max(s.crotch_y + 10.0, s.waist_y + 28.0)


def _fit_trench(s: SpeciesSpec, ang: str) -> SpeciesFit:
    if s.species_id == "red_fox":
        return red_fox_trench_fit(s, ang)
    if s.species_id == "capybara":
        return capybara_trench_fit(s, ang)
    if s.species_id == "barn_owl":
        return barn_owl_trench_fit(s, ang)
    if s.species_id == "tuxedo_cat":
        return tuxedo_cat_trench_fit(s, ang)
    if s.species_id == "cottontail_rabbit":
        return rabbit_trench_fit(s, ang)
    if s.species_id == "grizzly_bear":
        return bear_trench_fit(s, ang)
    if s.species_id == "sea_otter":
        return otter_trench_fit(s, ang)
    if s.species_id == "triceratops":
        return triceratops_trench_fit(s, ang)
    if s.species_id == "octopus":
        return octopus_trench_fit(s, ang)
    if s.species_id == "corgi":
        return corgi_trench_fit(s, ang)
    if s.species_id == "red_panda":
        return rp_trench_fit(s, ang)
    if s.species_id == "shiba_inu":
        return shiba_trench_fit(s, ang)
    if s.species_id == "emperor_penguin":
        return penguin_trench_fit(s, ang)
    if s.species_id == "alpaca":
        return alpaca_trench_fit(s, ang)
    if s.species_id == "hedgehog":
        return hedgehog_trench_fit(s, ang)
    if s.species_id == "raven":
        return raven_trench_fit(s, ang)
    if s.species_id == "t_rex":
        return trex_trench_fit(s, ang)
    if s.species_id == "narwhal":
        return narwhal_trench_fit(s, ang)
    if s.species_id == "tanuki":
        return tanuki_trench_fit(s, ang)
    if s.species_id == "koala":
        return koala_trench_fit(s, ang)
    if s.species_id == "snow_leopard":
        return snow_leopard_trench_fit(s, ang)
    if s.species_id == "fennec_fox":
        return fennec_trench_fit(s, ang)
    if s.species_id == "tree_frog":
        return frog_trench_fit(s, ang)
    if s.species_id == "stegosaurus":
        return stego_trench_fit(s, ang)
    if s.species_id == "sea_turtle":
        return turtle_trench_fit(s, ang)
    if s.species_id == "highland_cow":
        return hcow_trench_fit(s, ang)
    if s.species_id == "axolotl":
        return axolotl_trench_fit(s, ang)
    if s.species_id == "blue_whale":
        return bw_trench_fit(s, ang)
    if s.species_id == "brachiosaurus":
        return br_trench_fit(s, ang)
    if s.species_id == "raccoon":
        return rc_trench_fit(s, ang)
    if s.species_id == "atlantic_puffin":
        return pf_trench_fit(s, ang)
    if s.species_id == "ankylosaurus":
        return ak_trench_fit(s, ang)
    if s.species_id == "parasaurolophus":
        return ps_trench_fit(s, ang)
    if s.species_id == "flamingo":
        return fl_trench_fit(s, ang)
    if s.species_id == "kingfisher":
        return kf_trench_fit(s, ang)
    if s.species_id == "pangolin":
        return pg_trench_fit(s, ang)
    lx, rx, ny, cx = torso_bounds(s, ang, extra_w=4.5)
    hem_y = _hem_long(s, 24.0)
    hi, mid, lo, dk = "#E5CCA4", "#C9A87D", "#9B7B52", "#745736"
    shell = torso_shell_d(s, ang, hem_y, extra_w=4.5)
    prims = [
        *sleeve_prims(s, ang, hi, mid, lo, dk),
        Prim(d=shell, grad=lin_grad(lx, ny, rx, hem_y, hi, mid, lo), bone_id="torso"),
        neck_shadow_prim(s, ang),
    ]
    if ang == "back":
        sh = s.shoulder_hw + 3.0
        prims.extend([
            # Classic trench storm-shield cape yoke + back belt tie + center vent!
            Prim(d=f"{move(cx - sh - 2, ny + 4)} {quad(cx, ny + 26, cx + sh + 2, ny + 4)} {line(cx + sh + 1, ny + 22)} {quad(cx, ny + 34, cx - sh - 1, ny + 22)} Z", fill=shift_hex(mid, 0.06), bone_id="torso"),
            Prim(d=rounded_rect_d(lx + 1, s.waist_y - 3, rx - lx - 2, 8.5, 3.8), fill="#B08C5E", bone_id="torso"),
            Prim(d=f"{move(cx - 5, s.waist_y + 4)} {line(cx - 12, s.waist_y + 22)} {line(cx - 5, s.waist_y + 24)} {line(cx, s.waist_y + 5)} Z", fill=lo, bone_id="torso"),
            Prim(d=f"{move(cx + 5, s.waist_y + 4)} {line(cx + 12, s.waist_y + 22)} {line(cx + 5, s.waist_y + 24)} {line(cx, s.waist_y + 5)} Z", fill=dk, bone_id="torso"),
            *back_vent_and_yoke(cx, ny, sh, (rx - lx) * 0.5, hem_y, dk),
        ])
    elif ang == "prof":
        prims.extend([
            Prim(d=f"{move(132, ny + 2)} {line(146, ny + 2)} {line(156, ny + 26)} {line(142, ny + 32)} Z", fill=hi, bone_id="torso"),
            Prim(d=f"{move(141, ny + 1)} {line(149, ny + 1)} {line(155, ny + 24)} {line(146, ny + 24)} Z", fill="#723D4E", bone_id="torso"),
            Prim(d=rounded_rect_d(lx + 1, s.waist_y - 3, rx - lx - 2, 8.2, 3.6), fill="#B08C5E", bone_id="torso"),
            Prim(d=rounded_rect_d(140, s.waist_y - 4.2, 9.5, 10.2, 3.0), fill="#D8BA8E", bone_id="torso"),
            Prim(d=rounded_rect_d(126, s.waist_y + 16, 20, 5.5, 2.2), fill=dk, opacity=0.70, bone_id="torso"),
            sheen_plane(106, ny + 12, 8, 28),
        ])
    else:
        prims.extend([
            Prim(d=rounded_rect_d(cx + 1, ny + 10, 12, hem_y - ny - 8, 2.0), fill="#723D4E", bone_id="torso"),
            Prim(d=f"{move(cx - 14, ny + 1)} {line(cx - 6, ny + 27)} {line(cx + 3, ny + 33)} {line(cx + 3, ny + 11)} Z", fill="#ECD6B2", bone_id="torso"),
            Prim(d=f"{move(cx + 18, ny + 1)} {line(cx + 19, ny + 27)} {line(cx + 12, ny + 33)} {line(cx + 12, ny + 11)} Z", fill="#D6BA8D", bone_id="torso"),
            Prim(d=rounded_rect_d(lx + 1, s.waist_y - 3, rx - lx - 2, 8.4, 3.8), fill="#B08C5E", bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 1, s.waist_y - 4.4, 10.5, 10.6, 3.2), fill="#D8BA8E", bone_id="torso"),
            *button_dots([(cx - 4, s.waist_y + 14), (cx + 18, s.waist_y + 14), (cx - 4, s.waist_y + 30), (cx + 18, s.waist_y + 30)], 2.6, "#5B3F33", "#9D785F"),
            sheen_plane(lx + 9, ny + 16, 9, 30),
        ])
    return SpeciesFit(paths=prims)


def _fit_overcoat(s: SpeciesSpec, ang: str) -> SpeciesFit:
    lx, rx, ny, cx = torso_bounds(s, ang, extra_w=5.0)
    hem_y = _hem_long(s, 26.0)
    hi, mid, lo, dk = "#5D6C87", "#435068", "#2E384C", "#232A3A"
    prims = [
        *sleeve_prims(s, ang, hi, mid, lo, dk),
        Prim(d=torso_shell_d(s, ang, hem_y, extra_w=5.0), grad=lin_grad(lx, ny, rx, hem_y, hi, mid, lo), bone_id="torso"),
        neck_shadow_prim(s, ang),
    ]
    if ang == "back":
        prims.extend(back_vent_and_yoke(cx, ny, s.shoulder_hw + 3.0, (rx - lx) * 0.5, hem_y, dk))
    elif ang == "prof":
        prims.extend([
            Prim(d=f"{move(134, ny + 1)} {line(146, ny + 1)} {line(156, ny + 26)} {line(142, ny + 32)} Z", fill=hi, bone_id="torso"),
            Prim(d=rounded_rect_d(125, s.waist_y + 12, 22, 5.5, 2.2), fill=dk, opacity=0.72, bone_id="torso"),
            *button_dots([(148, ny + 44), (148, ny + 60)], 2.6, "#3B2622", "#8E6348"),
        ])
    else:
        prims.extend([
            Prim(d=f"{move(cx - 8, ny)} {line(cx + 12, ny)} {line(cx + 4, ny + 44)} Z", fill="#F2E7D5", bone_id="torso"),
            Prim(d=f"{move(cx - 14, ny + 1)} {line(cx - 10, ny + 28)} {line(cx + 2, ny + 44)} {line(cx - 3, ny + 1)} Z", fill="#6C7D9A", bone_id="torso"),
            Prim(d=f"{move(cx + 14, ny + 1)} {line(cx + 20, ny + 28)} {line(cx + 8, ny + 44)} {line(cx + 9, ny + 1)} Z", fill="#50607A", bone_id="torso"),
            *button_dots([(cx - 1, ny + 52), (cx + 14, ny + 52), (cx - 1, ny + 68), (cx + 14, ny + 68)], 2.7, "#3B2622", "#8E6348"),
            Prim(d=rounded_rect_d(lx + 10, s.waist_y + 12, 16, 5.5, 2.0), fill=hi, bone_id="torso"),
        ])
    return SpeciesFit(paths=prims)


def _fit_rain_slicker(s: SpeciesSpec, ang: str) -> SpeciesFit:
    lx, rx, ny, cx = torso_bounds(s, ang, extra_w=4.8)
    hem_y = _hem_long(s, 22.0)
    hi, mid, lo, dk = "#ECC362", "#D59D36", "#A4721B", "#754C10"
    prims = [
        *sleeve_prims(s, ang, hi, mid, lo, dk),
        Prim(d=torso_shell_d(s, ang, hem_y, extra_w=4.8), grad=lin_grad(lx, ny, rx, hem_y, hi, mid, lo), bone_id="torso"),
        neck_shadow_prim(s, ang),
    ]
    if ang == "back":
        sh = s.shoulder_hw + 3.0
        prims.extend([
            Prim(d=f"{move(cx - sh, ny + 2)} {cubic(cx - sh - 4, ny + 28, cx - 10, ny + 32, cx, ny + 30)} {cubic(cx + 10, ny + 32, cx + sh + 4, ny + 28, cx + sh, ny + 2)} Z", fill=shift_hex(mid, 0.08), bone_id="torso"),
            *back_vent_and_yoke(cx, ny, sh, (rx - lx) * 0.5, hem_y, dk),
        ])
    elif ang == "prof":
        prims.extend([
            Prim(d=rounded_rect_d(102, ny - 6, 28, 16, 7.0), fill=lo, bone_id="torso"),
            Prim(d=rounded_rect_d(146, ny + 6, 5.0, hem_y - ny - 6, 2.0), fill=dk, opacity=0.45, bone_id="torso"),
            *button_dots([(148, ny + 22), (148, ny + 44), (148, ny + 66)], 2.6, dk, "#F8E3A3"),
            Prim(d=rounded_rect_d(126, s.waist_y + 10, 20, 6.0, 2.4), fill=hi, bone_id="torso"),
        ])
    else:
        prims.extend([
            Prim(d=rounded_rect_d(cx + 2, ny + 4, 8.5, hem_y - ny - 3, 2.0), fill=lo, opacity=0.80, bone_id="torso"),
            Prim(d=f"{move(cx - 16, ny)} {quad(cx + 4, ny + 18, cx + 22, ny)} {line(cx + 22, ny + 8)} {quad(cx + 4, ny + 24, cx - 16, ny + 8)} Z", fill=hi, bone_id="torso"),
            *button_dots([(cx + 6, ny + 24), (cx + 6, ny + 44), (cx + 6, ny + 64)], 2.6, dk, "#F8E3A3"),
            Prim(d=rounded_rect_d(lx + 10, s.waist_y + 10, 16, 6.0, 2.2), fill=hi, bone_id="torso"),
            sheen_plane(lx + 9, ny + 18, 8, 32),
        ])
    return SpeciesFit(paths=prims)


def _fit_blazer(s: SpeciesSpec, ang: str) -> SpeciesFit:
    lx, rx, ny, cx = torso_bounds(s, ang, extra_w=4.0)
    hem_y = _hem_mid(s) + 12.0
    hi, mid, lo, dk = "#695A7A", "#4D405C", "#342B40", "#251D2E"
    prims = [
        *sleeve_prims(s, ang, hi, mid, lo, dk),
        Prim(d=torso_shell_d(s, ang, hem_y, extra_w=4.0), grad=lin_grad(lx, ny, rx, hem_y, hi, mid, lo), bone_id="torso"),
        neck_shadow_prim(s, ang),
    ]
    if ang == "back":
        prims.extend(back_vent_and_yoke(cx, ny, s.shoulder_hw + 2.5, (rx - lx) * 0.5, hem_y, dk))
    elif ang == "prof":
        prims.extend([
            Prim(d=rounded_rect_d(122, ny - 1, 24, 15, 5.5), fill="#F2E7D5", bone_id="torso"),
            Prim(d=f"{move(134, ny + 2)} {line(146, ny + 2)} {line(156, ny + 26)} {line(142, ny + 38)} Z", fill=hi, bone_id="torso"),
            *button_dots([(148, ny + 48)], 2.6, "#D4AE6A", CREAM_HI),
        ])
    else:
        prims.extend([
            Prim(d=f"{move(cx - 8, ny)} {line(cx + 12, ny)} {line(cx + 4, ny + 42)} Z", fill="#F2E7D5", bone_id="torso"),
            Prim(d=f"{move(cx - 14, ny + 1)} {line(cx - 9, ny + 28)} {line(cx + 3, ny + 44)} {line(cx - 2, ny + 1)} Z", fill=hi, bone_id="torso"),
            Prim(d=f"{move(cx + 14, ny + 1)} {line(cx + 19, ny + 28)} {line(cx + 8, ny + 44)} {line(cx + 9, ny + 1)} Z", fill=lo, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 14, ny + 24, 9.0, 2.8, 1.0), fill="#E58E72", bone_id="torso"),
            *button_dots([(cx + 6, ny + 50)], 2.6, "#D4AE6A", CREAM_HI),
        ])
    return SpeciesFit(paths=prims)


def _fit_quilted_vest(s: SpeciesSpec, ang: str) -> SpeciesFit:
    lx, rx, ny, cx = torso_bounds(s, ang, extra_w=5.2 if ang == "prof" else 4.0)
    hem_y = _hem_mid(s) + 4.0
    hi, mid, lo, dk = "#E58E72", "#C96A4E", "#984630", "#702F20"
    prims = [
        # Sleeveless vest over species base sweater!
        Prim(d=torso_shell_d(s, ang, hem_y, extra_w=5.2 if ang == "prof" else 4.0), grad=lin_grad(lx, ny, rx, hem_y, hi, mid, lo), bone_id="torso"),
        neck_shadow_prim(s, ang),
    ]
    # Horizontal baffle quilting channels curved softly with body angle
    for qy in range(int(ny + 18), int(hem_y - 6), 14):
        prims.append(Prim(d=rounded_rect_d(lx + 3, qy, rx - lx - 6, 2.4, 1.1), fill=dk, opacity=0.35, bone_id="torso"))
    if ang == "back":
        prims.append(Prim(d=rounded_rect_d(cx - s.neck_hw - 3, ny - 3, (s.neck_hw + 3) * 2, 10, 4.0), fill=lo, bone_id="torso"))
    elif ang == "prof":
        prims.extend([
            Prim(d=rounded_rect_d(114, ny - 4, 30, 10, 4.2), fill=hi, bone_id="torso"),
            Prim(d=rounded_rect_d(149, ny + 4, 3.2, hem_y - ny - 5, 1.2), fill="#D4AE6A", bone_id="torso"),
            Prim(d=rounded_rect_d(126, hem_y - 22, 18, 12, 3.5), fill=lo, bone_id="torso"),
        ])
    else:
        prims.extend([
            Prim(d=rounded_rect_d(cx - s.neck_hw - 2, ny - 4, (s.neck_hw + 2) * 2, 10, 4.2), fill=hi, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 4, ny + 4, 3.8, hem_y - ny - 4, 1.5), fill="#D4AE6A", bone_id="torso"),
            *button_dots([(cx + 6, ny + 18), (cx + 6, ny + 36), (cx + 6, ny + 54)], 2.2, dk, "#F2C678"),
            sheen_plane(lx + 8, ny + 12, 8, 26),
        ])
    return SpeciesFit(paths=prims)


def _fit_bomber(s: SpeciesSpec, ang: str) -> SpeciesFit:
    lx, rx, ny, cx = torso_bounds(s, ang, extra_w=4.2)
    hem_y = max(s.waist_y + 22.0, s.crotch_y - 2.0)
    hi, mid, lo, dk = "#73585F", "#533E44", "#38282D", "#2A1F24"
    prims = [
        *sleeve_prims(s, ang, hi, mid, lo, dk),
        Prim(d=torso_shell_d(s, ang, hem_y, extra_w=4.2), grad=lin_grad(lx, ny, rx, hem_y, hi, mid, lo), bone_id="torso"),
        Prim(d=rounded_rect_d(lx + 1, hem_y - 9, rx - lx - 2, 10.5, 4.2), fill=dk, bone_id="torso"),
        neck_shadow_prim(s, ang),
    ]
    if ang == "back":
        prims.append(Prim(d=rounded_rect_d(cx - s.neck_hw - 3, ny - 2, (s.neck_hw + 3) * 2, 8.5, 3.8), fill=dk, bone_id="torso"))
    elif ang == "prof":
        prims.extend([
            Prim(d=rounded_rect_d(114, ny - 2, 28, 9.0, 3.8), fill=dk, bone_id="torso"),
            Prim(d=rounded_rect_d(149, ny + 6, 3.2, hem_y - ny - 10, 1.2), fill="#ECC476", bone_id="torso"),
        ])
    else:
        prims.extend([
            Prim(d=rounded_rect_d(cx - s.neck_hw - 2, ny - 2, (s.neck_hw + 2) * 2, 9.0, 3.8), fill=dk, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 4, ny + 6, 3.6, hem_y - ny - 8, 1.4), fill="#ECC476", bone_id="torso"),
            sheen_plane(lx + 8, ny + 12, 9, 24),
        ])
    return SpeciesFit(paths=prims)


def _fit_kimono_haori(s: SpeciesSpec, ang: str) -> SpeciesFit:
    lx, rx, ny, cx = torso_bounds(s, ang, extra_w=4.5)
    hem_y = _hem_long(s, 14.0)
    hi, mid, lo, dk = "#52638A", "#374464", "#232D45", "#171E30"
    prims = [
        *sleeve_prims(s, ang, hi, mid, lo, lo),
        Prim(d=torso_shell_d(s, ang, hem_y, extra_w=4.5), grad=lin_grad(lx, ny, rx, hem_y, hi, mid, lo), bone_id="torso"),
        neck_shadow_prim(s, ang),
    ]
    if ang == "back":
        # Subtle traditional circular kamon crest centered on upper back!
        prims.append(Prim(d=ellipse_d(cx, ny + 26, 7.2, 7.2), fill="#F2E7D5", opacity=0.82, bone_id="torso"))
        prims.append(Prim(d=ellipse_d(cx, ny + 26, 4.2, 4.2), fill=mid, bone_id="torso"))
    elif ang == "prof":
        prims.extend([
            Prim(d=rounded_rect_d(140, ny + 2, 9.5, hem_y - ny - 2, 2.0), fill="#F2E7D5", bone_id="torso"),
            Prim(d=rounded_rect_d(134, ny + 2, 7.5, hem_y - ny - 2, 2.0), fill=dk, bone_id="torso"),
            Prim(d=rounded_rect_d(132, s.waist_y - 2, 22, 6.0, 2.5), fill="#DFAE62", bone_id="torso"),
        ])
    else:
        prims.extend([
            Prim(d=f"{move(cx - 2, ny + 2)} {line(cx + 16, ny + 2)} {line(cx + 16, hem_y)} {line(cx - 2, hem_y)} Z", fill="#F2E7D5", bone_id="torso"),
            Prim(d=f"{move(cx - 10, ny + 2)} {line(cx, ny + 2)} {line(cx + 1, hem_y)} {line(cx - 8, hem_y)} Z", fill=dk, bone_id="torso"),
            Prim(d=f"{move(cx + 13, ny + 2)} {line(cx + 21, ny + 2)} {line(cx + 21, hem_y)} {line(cx + 14, hem_y)} Z", fill=dk, bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 2, s.waist_y - 2, 18, 5.2, 2.2), fill="#DFAE62", bone_id="torso"),
            Prim(d=ellipse_d(cx + 7, s.waist_y + 0.6, 3.8, 3.8), fill="#D97855", bone_id="torso"),
        ])
    return SpeciesFit(paths=prims)


def _fit_serape(s: SpeciesSpec, ang: str) -> SpeciesFit:
    lx, rx, ny, cx = torso_bounds(s, ang, extra_w=8.0)
    hem_y = _hem_mid(s) + 16.0
    prims = [
        Prim(d=torso_shell_d(s, ang, hem_y, extra_w=8.0), grad=lin_grad(lx, ny, rx, hem_y, "#FAF1E2", "#E8D5BA", "#CBB394"), bone_id="torso"),
        neck_shadow_prim(s, ang),
        Prim(d=rounded_rect_d(lx + 4, hem_y - 28, rx - lx - 8, 6.2, 2.2), fill="#E0785A", bone_id="torso"),
        Prim(d=rounded_rect_d(lx + 2, hem_y - 19, rx - lx - 4, 6.2, 2.2), fill="#4D7A6C", bone_id="torso"),
        Prim(d=rounded_rect_d(lx + 1, hem_y - 10, rx - lx - 2, 5.5, 2.0), fill="#DFAE62", bone_id="torso"),
    ]
    if ang != "back":
        prims.append(Prim(d=f"{move(cx - 10, ny)} {quad(cx + 4, ny + 18, cx + 16, ny)} Z", fill="#4E262A", bone_id="torso"))
    return SpeciesFit(paths=prims)


def _fit_crossbody(s: SpeciesSpec, ang: str) -> SpeciesFit:
    cx, ny = 128.0, s.neck_y
    by = s.hip_y - 2.0
    hi, mid, lo = "#9A6D54", "#6E4634", "#4E3022"
    if ang == "back":
        bx = cx + s.hip_hw - 6.0
        return SpeciesFit(paths=[
            Prim(d=f"{move(cx - s.shoulder_hw * 0.55, ny + 2)} {line(bx - 4, by)} {line(bx + 2, by - 2)} {line(cx - s.shoulder_hw * 0.55 + 7, ny + 2)} Z", fill=lo, bone_id="torso"),
            Prim(d=rounded_rect_d(bx - 13, by - 6, 26, 22, 4.0), fill=mid, bone_id="torso"),
        ])
    if ang == "prof":
        return SpeciesFit(paths=[
            Prim(d=f"{move(118, ny + 2)} {line(130, by)} {line(136, by)} {line(125, ny + 2)} Z", fill=lo, bone_id="torso"),
            Prim(d=rounded_rect_d(120, by - 4, 24, 20, 4.0), grad=lin_grad(120, by - 4, 144, by + 16, hi, mid, lo), bone_id="torso"),
            Prim(d=rounded_rect_d(122, by - 4, 20, 8, 3.0), fill=hi, bone_id="torso"),
        ])
    bx = cx + s.hip_hw - 2.0
    return SpeciesFit(paths=[
        Prim(d=f"{move(cx - s.shoulder_hw * 0.45, ny + 2)} {line(bx - 8, by)} {line(bx - 2, by)} {line(cx - s.shoulder_hw * 0.45 + 7, ny + 2)} Z", fill=lo, bone_id="torso"),
        Prim(d=rounded_rect_d(bx - 14, by - 4, 28, 22, 4.0), grad=lin_grad(bx - 14, by - 4, bx + 14, by + 18, hi, mid, lo), bone_id="torso"),
        Prim(d=rounded_rect_d(bx - 12, by - 4, 24, 9, 3.0), fill=hi, bone_id="torso"),
        Prim(d=rounded_rect_d(bx - 3, by + 3, 6, 5, 1.5), fill="#E4BC6E", bone_id="torso"),
    ])


def _fit_hoodie(s: SpeciesSpec, ang: str) -> SpeciesFit:
    lx, rx, ny, cx = torso_bounds(s, ang, extra_w=3.2)
    hem_y = _hem_mid(s)
    oc = "outfit_tint"
    prims = [
        *sleeve_prims(s, ang, f"{oc}:+0.16", oc, f"{oc}:-0.22", f"{oc}:-0.28"),
        Prim(d=torso_shell_d(s, ang, hem_y, extra_w=3.2), grad=lin_grad(lx, ny, rx, hem_y, f"{oc}:+0.20", oc, f"{oc}:-0.22"), bone_id="torso"),
        Prim(d=rounded_rect_d(lx + 1, hem_y - 8, rx - lx - 2, 9.5, 4.0), fill=f"{oc}:-0.26", bone_id="torso"),
        neck_shadow_prim(s, ang),
    ]
    if ang == "back":
        # Plush draped hood resting down the upper back (ZERO drawstrings/pocket on back!)
        prims.extend([
            Prim(d=f"{move(cx - 22, ny + 2)} {cubic(cx - 26, ny + 28, cx - 10, ny + 38, cx, ny + 36)} {cubic(cx + 10, ny + 38, cx + 26, ny + 28, cx + 22, ny + 2)} {quad(cx, ny + 12, cx - 22, ny + 2)} Z", grad=lin_grad(cx - 22, ny, cx + 22, ny + 36, f"{oc}:+0.18", oc, f"{oc}:-0.22"), bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 1.2, ny + 10, 2.4, 24, 1.0), fill=f"{oc}:-0.32", opacity=0.45, bone_id="torso"),
        ])
    elif ang == "prof":
        prims.extend([
            Prim(d=f"{move(114, ny + 2)} {cubic(98, ny + 8, 96, ny + 26, 114, ny + 30)} {line(126, ny + 14)} Z", fill=f"{oc}:-0.18", bone_id="torso"),
            Prim(d=rounded_rect_d(126, hem_y - 26, 28, 16, 5.5), fill=f"{oc}:-0.16", bone_id="torso"),
            Prim(d=rounded_rect_d(144, ny + 8, 2.4, 20, 1.0), fill=CREAM_HI, bone_id="torso"),
        ])
    else:
        prims.extend([
            Prim(d=rounded_rect_d(cx - 10, hem_y - 26, (rx - cx) + 4, 17, 6.0), fill=f"{oc}:-0.16", bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 18, ny - 3, 38, 15, 7.0), grad=lin_grad(cx - 18, ny - 3, cx + 20, ny + 12, f"{oc}:+0.20", oc, f"{oc}:-0.18"), bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 12, ny, 26, 7.5, 3.6), fill=f"{oc}:-0.34", opacity=0.62, bone_id="torso"),
            Prim(d=rounded_rect_d(cx - 1, ny + 6, 2.4, 24, 1.0), fill=CREAM_HI, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 12, ny + 6, 2.4, 21, 1.0), fill=CREAM_HI, bone_id="torso"),
        ])
    return SpeciesFit(z_offset=4 if s.species_id in V4_IDS else 0, paths=prims)


def _fit_cardigan(s: SpeciesSpec, ang: str) -> SpeciesFit:
    lx, rx, ny, cx = torso_bounds(s, ang, extra_w=3.0)
    hem_y = _hem_mid(s) + 4.0
    hi, mid, lo, dk = "#F3E8D6", "#DFCEB4", "#B8A284", "#8F795E"
    prims = [
        *sleeve_prims(s, ang, hi, mid, lo, dk),
        Prim(d=torso_shell_d(s, ang, hem_y, extra_w=3.0), grad=lin_grad(lx, ny, rx, hem_y, hi, mid, lo), bone_id="torso"),
        Prim(d=rounded_rect_d(lx + 1, hem_y - 7.0, rx - lx - 2, 7.6, 3.0), fill=lo, bone_id="torso"),
        neck_shadow_prim(s, ang),
    ]
    if ang == "back":
        prims.append(Prim(d=rounded_rect_d(lx + 2, hem_y - 8, rx - lx - 4, 8, 3.0), fill=dk, opacity=0.45, bone_id="torso"))
    elif ang == "prof":
        prims.extend([
            Prim(d=rounded_rect_d(144, ny + 4, 6, hem_y - ny - 4, 2.0), fill=lo, bone_id="torso"),
            *button_dots([(147, ny + 22), (147, ny + 38), (147, ny + 54)], 2.5, "#6E4A36", "#B88464"),
            Prim(d=rounded_rect_d(122, hem_y - 24, 18, 13, 3.0), fill=lo, bone_id="torso"),
        ])
    else:
        prims.extend([
            Prim(d=f"{move(cx - 8, ny)} {line(cx + 12, ny)} {line(cx + 4, ny + 24)} Z", fill="#FAF6EE", bone_id="torso"),
            Prim(d=f"{move(cx - 12, ny + 1)} {line(cx - 3, ny + 26)} {line(cx + 2, ny + 22)} {line(cx - 6, ny + 1)} Z", fill=lo, bone_id="torso"),
            Prim(d=rounded_rect_d(cx + 2, ny + 18, 8.5, hem_y - ny - 16, 2.0), fill=lo, bone_id="torso"),
            *button_dots([(cx + 6, ny + 28), (cx + 6, ny + 44), (cx + 6, ny + 60)], 2.6, "#6E4A36", "#B88464"),
            Prim(d=rounded_rect_d(lx + 8, hem_y - 24, 15, 13, 3.0), fill=lo, bone_id="torso"),
        ])
    return SpeciesFit(z_offset=4 if s.species_id in V4_IDS else 0, paths=prims)


def _fit_simple_top(s: SpeciesSpec, ang: str, hi: str, mid: str, lo: str, style: str) -> SpeciesFit:
    lx, rx, ny, cx = torso_bounds(s, ang, extra_w=2.8)
    hem_y = _hem_mid(s)
    prims = [
        *sleeve_prims(s, ang, hi, mid, lo, lo),
        Prim(d=torso_shell_d(s, ang, hem_y, extra_w=2.8), grad=lin_grad(lx, ny, rx, hem_y, hi, mid, lo), bone_id="torso"),
        neck_shadow_prim(s, ang),
    ]
    if style == "breton":
        for sy_b in range(int(ny + 14), int(hem_y - 6), 13):
            prims.append(Prim(d=rounded_rect_d(lx + 2, sy_b, rx - lx - 4, 4.8, 2.0), fill="#212D40", opacity=0.86, bone_id="torso"))
    elif style == "cable":
        xs = (cx - 14, cx, cx + 14) if ang != "prof" else (118, 132, 146)
        for ox in xs:
            prims.append(Prim(d=rounded_rect_d(ox - 2.2, ny + 12, 4.4, hem_y - ny - 18, 2.0), fill=shift_hex(mid, -0.14), opacity=0.45, bone_id="torso"))
    elif style == "overalls":
        if ang == "back":
            prims.extend([
                Prim(d=f"{move(cx - 18, ny + 2)} {line(cx + 18, ny + 44)} {line(cx + 11, ny + 46)} {line(cx - 24, ny + 4)} Z", fill="#465E7D", bone_id="torso"),
                Prim(d=f"{move(cx + 18, ny + 2)} {line(cx - 18, ny + 44)} {line(cx - 11, ny + 46)} {line(cx + 24, ny + 4)} Z", fill="#465E7D", bone_id="torso"),
                Prim(d=rounded_rect_d(lx + 2, s.waist_y + 2, rx - lx - 4, hem_y - s.waist_y, 5.0), fill="#465E7D", bone_id="torso"),
            ])
        else:
            bx = 124.0 if ang == "prof" else cx - 12.0
            bw = 26.0 if ang == "prof" else 34.0
            prims.extend([
                Prim(d=rounded_rect_d(bx, ny + 18, bw, hem_y - ny - 16, 5.0), fill="#465E7D", bone_id="torso"),
                Prim(d=rounded_rect_d(bx + 4, ny + 2, 5.5, 22, 1.8), fill="#465E7D", bone_id="torso"),
                *button_dots([(bx + 6.8, ny + 22)] + ([(bx + bw - 6.8, ny + 22)] if ang != "prof" else []), 2.8, "#DFAE62", CREAM_HI),
            ])
    elif style == "plaid":
        for sy_b in range(int(ny + 16), int(hem_y - 6), 16):
            prims.append(Prim(d=rounded_rect_d(lx + 2, sy_b, rx - lx - 4, 4.2, 1.5), fill="#4A1B1C", opacity=0.36, bone_id="torso"))
        if ang != "back":
            px = 145.0 if ang == "prof" else cx + 6.0
            prims.extend(button_dots([(px, ny + 18), (px, ny + 34), (px, ny + 50)], 2.2, "#3B2219", "#C5B49A"))
    elif style == "linen" and ang != "back":
        px = 144.0 if ang == "prof" else cx + 5.0
        prims.append(Prim(d=rounded_rect_d(px - 2.0, ny + 2, 4.0, 26, 1.6), fill=shift_hex(mid, -0.22), bone_id="torso"))
    return SpeciesFit(z_offset=4 if s.species_id in V4_IDS else 0, paths=prims)


def _fit_bottoms(s: SpeciesSpec, ang: str, hi: str, mid: str, lo: str, cuff_col: str | None) -> SpeciesFit:
    if s.species_id in ("emperor_penguin", "tree_frog"):
        return SpeciesFit(hidden=True)
    lx, ly, rx, ry = leg_pair_xs(s, ang)
    hem_b = 296.0 if s.species_id == "octopus" else ly - 12.0
    hem_f = 296.0 if s.species_id == "octopus" else ry - 12.0
    top_y = s.waist_y + 2.0
    prims = default_shoe_under_trousers(s, ang)
    # Far leg + near leg aligned cleanly to exact species leg_pair_xs!
    lw = 20.0 if ang != "back" else 21.0
    prims.extend([
        Prim(d=rounded_rect_d(lx - lw * 0.5, top_y, lw, hem_b - top_y + 4, 7.5), fill=lo, bone_id="hips"),
        *([Prim(d=rounded_rect_d(lx - lw * 0.5 - 1.0, hem_b - 2, lw + 2.0, 7.0, 2.5), fill=shift_hex(cuff_col, -0.10), bone_id="hips")] if cuff_col else []),
        Prim(d=rounded_rect_d(rx - lw * 0.5, top_y, lw, hem_f - top_y + 4, 7.5), grad=lin_grad(rx - lw * 0.5, top_y, rx + lw * 0.5, hem_f, hi, mid, lo), bone_id="hips"),
        *([Prim(d=rounded_rect_d(rx - lw * 0.5 - 1.0, hem_f - 2, lw + 2.0, 7.0, 2.5), fill=cuff_col, bone_id="hips")] if cuff_col else []),
    ])
    # Pelvis bridge + belt
    px0, px1 = min(lx, rx) - lw * 0.5, max(lx, rx) + lw * 0.5
    prims.append(Prim(d=rounded_rect_d(px0, top_y - 4, px1 - px0, 22, 6.5), fill=mid, bone_id="hips"))
    prims.append(Prim(d=rounded_rect_d(px0, top_y - 4, px1 - px0, 6.2, 2.2), fill="#6B4030", bone_id="hips"))
    if ang != "back":
        bx = 140.0 if ang == "prof" else (px0 + px1) * 0.5 + 4.0
        prims.append(Prim(d=rounded_rect_d(bx - 4.5, top_y - 3.5, 9.0, 5.4, 1.4), fill="#E4BC6E", bone_id="hips"))
    else:
        # Rear denim pocket flaps
        prims.append(Prim(d=rounded_rect_d(lx - 6.5, top_y + 6, 13, 11, 2.5), fill=lo, bone_id="hips"))
        prims.append(Prim(d=rounded_rect_d(rx - 6.5, top_y + 6, 13, 11, 2.5), fill=lo, bone_id="hips"))
    return SpeciesFit(paths=prims)


def build_tops_outer_angle_parts() -> list[PartDef]:
    out: list[PartDef] = []
    # 9 Outerwear
    out += make_angle_parts("trench_editorial", "Editorial Trench", "outfit_outer", "torso", _fit_trench, base_z=None, biome="universal")
    out += make_angle_parts("tailored_overcoat", "Tailored Overcoat", "outfit_outer", "torso", _fit_overcoat, base_z=54, biome="urban")
    out += make_angle_parts("waxed_rain_slicker", "Waxed Rain Slicker", "outfit_outer", "torso", _fit_rain_slicker, base_z=54, biome="rural")
    out += make_angle_parts("turtleneck_blazer", "Turtleneck Blazer", "outfit_outer", "torso", _fit_blazer, base_z=54, biome="urban")
    out += make_angle_parts("quilted_vest", "Quilted Vest", "outfit_outer", "torso", _fit_quilted_vest, base_z=54, biome="suburban")
    out += make_angle_parts("cropped_bomber", "Cropped Bomber", "outfit_outer", "torso", _fit_bomber, base_z=54, biome="urban")
    out += make_angle_parts("kimono_haori", "Kimono Haori", "outfit_outer", "torso", _fit_kimono_haori, base_z=54, biome="universal")
    out += make_angle_parts("serape_poncho", "Serape Poncho", "outfit_outer", "torso", _fit_serape, base_z=54, biome="universal")
    out += make_angle_parts("crossbody_messenger", "Crossbody Messenger", "outfit_outer", "torso", _fit_crossbody, base_z=56, biome="urban")
    # 7 Tops
    out += make_angle_parts("hoodie_cozy", "Cozy Hoodie", "outfit_base", "torso", _fit_hoodie, base_z=None, biome="universal")
    out += make_angle_parts("cozy_cardigan", "Cozy Cardigan", "outfit_base", "torso", _fit_cardigan, base_z=50, biome="suburban")
    out += make_angle_parts("breton_tee", "Breton Tee", "outfit_base", "torso", lambda s, a: _fit_simple_top(s, a, "#FCF7EE", "#EFE6D6", "#D2C4AE", "breton"), base_z=50, biome="suburban")
    out += make_angle_parts("fisherman_cable_knit", "Fisherman Cable Knit", "outfit_base", "torso", lambda s, a: _fit_simple_top(s, a, "#FCF6EC", "#EFE3CF", "#C4AE90", "cable"), base_z=50, biome="rural")
    out += make_angle_parts("denim_overalls", "Denim Overalls", "outfit_base", "torso", lambda s, a: _fit_simple_top(s, a, "#F9F3E8", "#EDE2CE", "#C5B49A", "overalls"), base_z=50, biome="rural")
    out += make_angle_parts("linen_tunic", "Linen Tunic", "outfit_base", "torso", lambda s, a: _fit_simple_top(s, a, "#FCF7EE", "#EDE1CC", "#BFA98A", "linen"), base_z=50, biome="suburban")
    out += make_angle_parts("plaid_flannel", "Plaid Flannel", "outfit_base", "torso", lambda s, a: _fit_simple_top(s, a, "#D66C5A", "#B24F44", "#7C2F2B", "plaid"), base_z=50, biome="rural")
    # 2 Bottoms
    out += make_angle_parts("jeans_cuffed", "Cuffed Jeans", "bottoms", "hips", lambda s, a: _fit_bottoms(s, a, "#6885A8", "#4B6686", "#334863", "#D6DDE4"), base_z=None, biome="universal")
    out += make_angle_parts("wide_trousers", "Wide Trousers", "bottoms", "hips", lambda s, a: _fit_bottoms(s, a, "#555368", "#3F3D50", "#2A2838", None), base_z=38, biome="urban")
    return out
