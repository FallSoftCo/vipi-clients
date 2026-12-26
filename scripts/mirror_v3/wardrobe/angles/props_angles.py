"""True 3D multi-angle variants (__3q, __prof, __back) for all 7 handheld & body props."""

from __future__ import annotations

import math

from ...geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d
from ...schema import CREAM_HI, PartDef, Prim, SpeciesFit, lin_grad
from ...species_registry import SpeciesSpec
from ..helpers import V4_IDS
from .common import make_angle_parts
from .alpaca_master import alpaca_coffee_cup_fit
from .barn_owl_master import barn_owl_coffee_cup_fit
from .capybara_master import capybara_coffee_cup_fit
from .cottontail_rabbit_master import rabbit_coffee_cup_fit
from .corgi_master import corgi_coffee_cup_fit
from .emperor_penguin_master import penguin_coffee_cup_fit
from .grizzly_bear_master import bear_coffee_cup_fit
from .hedgehog_master import hedgehog_coffee_cup_fit
from .narwhal_master import narwhal_coffee_cup_fit
from .raven_master import raven_coffee_cup_fit
from .octopus_master import octopus_coffee_cup_fit
from .red_fox_master import red_fox_coffee_cup_fit
from .red_panda_master import rp_coffee_cup_fit
from .sea_otter_master import otter_coffee_cup_fit
from .shiba_inu_master import shiba_coffee_cup_fit
from .koala_master import koala_coffee_cup_fit
from .fennec_fox_master import fennec_coffee_cup_fit
from .tree_frog_master import frog_coffee_cup_fit
from .snow_leopard_master import snow_leopard_coffee_cup_fit
from .axolotl_master import axolotl_coffee_cup_fit
from .blue_whale_master import bw_coffee_cup_fit
from .brachiosaurus_master import br_coffee_cup_fit
from .ankylosaurus_master import ak_coffee_cup_fit
from .flamingo_master import fl_coffee_cup_fit
from .kingfisher_master import kf_coffee_cup_fit
from .pangolin_master import pg_coffee_cup_fit
from .parasaurolophus_master import ps_coffee_cup_fit
from .atlantic_puffin_master import pf_coffee_cup_fit
from .raccoon_master import rc_coffee_cup_fit
from .highland_cow_master import hcow_coffee_cup_fit
from .sea_turtle_master import turtle_coffee_cup_fit
from .stegosaurus_master import stego_coffee_cup_fit
from .tanuki_master import tanuki_coffee_cup_fit
from .t_rex_master import trex_coffee_cup_fit
from .triceratops_master import triceratops_coffee_cup_fit
from .tuxedo_cat_master import tuxedo_cat_coffee_cup_fit


def _hand_pos(s: SpeciesSpec, ang: str) -> tuple[float, float]:
    cx = 128.0
    is_v4 = s.species_id in V4_IDS
    sy = s.shoulder_y + (5.0 if is_v4 else 6.0)
    arm_len = 50.0 if is_v4 else s.arm_len
    if ang == "prof":
        return 140.0, sy + arm_len - 2.0
    if ang == "3q":
        sh = s.shoulder_hw * 0.90
        return cx + sh + 6.0, sy + arm_len - 2.0
    return cx + s.shoulder_hw + 12.0, sy + arm_len - 2.0


def _fit_film_camera(s: SpeciesSpec, ang: str) -> SpeciesFit:
    cx, ny = 128.0, s.neck_y
    cy = max(s.chest_y + 16.0, ny + 34.0)
    if ang == "back":
        # Only woven camera strap draped across rear neck/shoulders!
        return SpeciesFit(paths=[
            Prim(d=f"{move(cx - 17, ny + 2)} {quad(cx, ny + 26, cx + 17, ny + 2)} {line(cx + 13, ny + 2)} {quad(cx, ny + 20, cx - 13, ny + 2)} Z", fill="#96493A", bone_id="torso"),
        ])
    if ang == "prof":
        # True side-profile vintage rangefinder with lens barrel projecting straight RIGHT!
        bx, by = 148.0, cy
        return SpeciesFit(paths=[
            Prim(d=f"{move(134, ny + 2)} {line(bx + 2, by - 8)} {line(bx + 6, by - 8)} {line(138, ny + 2)} Z", fill="#96493A", bone_id="torso"),
            Prim(d=rounded_rect_d(bx - 6, by - 12, 16, 22, 3.0), grad=lin_grad(bx - 6, by - 12, bx + 10, by + 10, "#EFEAE2", "#C9C0B4"), bone_id="torso"),
            Prim(d=rounded_rect_d(bx - 6, by - 6, 16, 13, 1.5), fill="#33262B", bone_id="torso"),
            Prim(d=rounded_rect_d(bx + 9, by - 8.5, 11.5, 15.0, 2.5), grad=lin_grad(bx + 9, by - 8, bx + 20, by + 6, "#5C5458", "#2B2228"), bone_id="torso"),
            Prim(d=ellipse_d(bx + 20.5, by - 1.0, 2.8, 6.2), fill="#4E738E", bone_id="torso"),
            Prim(d=rounded_rect_d(bx - 2, by - 15.5, 7, 4.0, 1.2), fill="#B55942", bone_id="torso"),
        ])
    # 3/4 right angled rangefinder with foreshortened body & lens pointing forward-right!
    bx = cx + 11.0
    return SpeciesFit(paths=[
        Prim(d=f"{move(cx - 10, ny + 2)} {quad(cx + 2, ny + 18, bx - 6, cy - 10)} {line(bx - 2, cy - 10)} {quad(cx + 6, ny + 18, cx - 6, ny + 2)} Z", fill="#96493A", bone_id="torso"),
        Prim(d=f"{move(cx + 20, ny + 2)} {line(bx + 14, cy - 10)} {line(bx + 10, cy - 10)} {line(cx + 16, ny + 2)} Z", fill="#7D3B2E", bone_id="torso"),
        Prim(d=rounded_rect_d(bx - 16, cy - 11, 32, 21, 3.8), grad=lin_grad(bx - 16, cy - 11, bx + 16, cy + 10, "#F4EFE6", "#CFC5B6"), bone_id="torso"),
        Prim(d=rounded_rect_d(bx - 16, cy - 4, 32, 11, 1.5), fill="#33262B", bone_id="torso"),
        Prim(d=rounded_rect_d(bx - 11, cy - 15, 9, 4.5, 1.4), fill="#B55942", bone_id="torso"),
        # Projecting side-offset lens barrel facing 3/4 right!
        Prim(d=rounded_rect_d(bx + 4, cy - 7.5, 12.0, 15.0, 3.5), fill="#4E464A", bone_id="torso"),
        Prim(d=ellipse_d(bx + 12.5, cy, 8.2, 8.8), fill="#261A22", bone_id="torso"),
        Prim(d=ellipse_d(bx + 13.5, cy, 5.4, 5.8), fill="#4E738E", bone_id="torso"),
        Prim(d=ellipse_d(bx + 11.8, cy - 2.2, 1.8, 1.5), fill=CREAM_HI, opacity=0.80, bone_id="torso"),
    ])


def _fit_open_book(s: SpeciesSpec, ang: str) -> SpeciesFit:
    if ang == "back":
        return SpeciesFit(hidden=True)
    cy = max(s.chest_y + 18.0, s.neck_y + 38.0)
    if ang == "prof":
        bx = 152.0
        return SpeciesFit(paths=[
            Prim(d=f"{move(bx - 12, cy - 16)} {line(bx + 12, cy - 10)} {line(bx + 10, cy + 18)} {line(bx - 12, cy + 14)} Z", grad=lin_grad(bx - 12, cy - 16, bx + 12, cy + 18, "#D95748", "#9D2E2A"), bone_id="torso"),
            Prim(d=f"{move(bx - 10, cy - 18)} {quad(bx + 4, cy - 22, bx + 16, cy - 11)} {line(bx + 14, cy + 15)} {quad(bx + 2, cy + 6, bx - 10, cy + 11)} Z", fill="#FAF2E4", bone_id="torso"),
            Prim(d=rounded_rect_d(bx - 7, cy - 8, 12, 1.8, 0.8), fill="#855264", opacity=0.45, bone_id="torso"),
            Prim(d=rounded_rect_d(bx - 7, cy - 2, 11, 1.8, 0.8), fill="#855264", opacity=0.45, bone_id="torso"),
        ])
    # 3/4 right angled open book (far right page foreshortened narrower + crisp center spine fold!)
    bx = 139.0
    return SpeciesFit(paths=[
        Prim(d=f"{move(bx - 22, cy - 12)} {quad(bx - 4, cy - 16, bx + 4, cy - 10)} {line(bx + 4, cy + 19)} {quad(bx - 4, cy + 13, bx - 22, cy + 17)} Z", fill="#B83E35", bone_id="torso"),
        Prim(d=f"{move(bx + 4, cy - 10)} {quad(bx + 15, cy - 15, bx + 22, cy - 9)} {line(bx + 22, cy + 19)} {quad(bx + 15, cy + 14, bx + 4, cy + 19)} Z", fill="#8C2B26", bone_id="torso"),
        Prim(d=f"{move(bx - 19, cy - 15)} {quad(bx - 6, cy - 19, bx + 3, cy - 12)} {line(bx + 3, cy + 16)} {quad(bx - 6, cy + 9, bx - 19, cy + 14)} Z", fill="#FCF6EA", bone_id="torso"),
        Prim(d=f"{move(bx + 5, cy - 12)} {quad(bx + 13, cy - 17, bx + 20, cy - 11)} {line(bx + 20, cy + 16)} {quad(bx + 13, cy + 11, bx + 5, cy + 16)} Z", fill="#EDE2CE", bone_id="torso"),
        Prim(d=rounded_rect_d(bx + 2.4, cy - 12, 3.2, 28, 1.0), fill="#B89C88", opacity=0.65, bone_id="torso"),
        Prim(d=rounded_rect_d(bx - 14, cy - 7, 13, 1.7, 0.7), fill="#855264", opacity=0.45, bone_id="torso"),
        Prim(d=rounded_rect_d(bx - 14, cy - 1, 12, 1.7, 0.7), fill="#855264", opacity=0.45, bone_id="torso"),
    ])


def _fit_coffee_cup(s: SpeciesSpec, ang: str) -> SpeciesFit:
    if s.species_id == "red_fox":
        return red_fox_coffee_cup_fit(s, ang)
    if s.species_id == "capybara":
        return capybara_coffee_cup_fit(s, ang)
    if s.species_id == "barn_owl":
        return barn_owl_coffee_cup_fit(s, ang)
    if s.species_id == "tuxedo_cat":
        return tuxedo_cat_coffee_cup_fit(s, ang)
    if s.species_id == "cottontail_rabbit":
        return rabbit_coffee_cup_fit(s, ang)
    if s.species_id == "grizzly_bear":
        return bear_coffee_cup_fit(s, ang)
    if s.species_id == "sea_otter":
        return otter_coffee_cup_fit(s, ang)
    if s.species_id == "triceratops":
        return triceratops_coffee_cup_fit(s, ang)
    if s.species_id == "octopus":
        return octopus_coffee_cup_fit(s, ang)
    if s.species_id == "corgi":
        return corgi_coffee_cup_fit(s, ang)
    if s.species_id == "red_panda":
        return rp_coffee_cup_fit(s, ang)
    if s.species_id == "shiba_inu":
        return shiba_coffee_cup_fit(s, ang)
    if s.species_id == "emperor_penguin":
        return penguin_coffee_cup_fit(s, ang)
    if s.species_id == "alpaca":
        return alpaca_coffee_cup_fit(s, ang)
    if s.species_id == "hedgehog":
        return hedgehog_coffee_cup_fit(s, ang)
    if s.species_id == "raven":
        return raven_coffee_cup_fit(s, ang)
    if s.species_id == "t_rex":
        return trex_coffee_cup_fit(s, ang)
    if s.species_id == "narwhal":
        return narwhal_coffee_cup_fit(s, ang)
    if s.species_id == "tanuki":
        return tanuki_coffee_cup_fit(s, ang)
    if s.species_id == "koala":
        return koala_coffee_cup_fit(s, ang)
    if s.species_id == "snow_leopard":
        return snow_leopard_coffee_cup_fit(s, ang)
    if s.species_id == "fennec_fox":
        return fennec_coffee_cup_fit(s, ang)
    if s.species_id == "tree_frog":
        return frog_coffee_cup_fit(s, ang)
    if s.species_id == "stegosaurus":
        return stego_coffee_cup_fit(s, ang)
    if s.species_id == "sea_turtle":
        return turtle_coffee_cup_fit(s, ang)
    if s.species_id == "highland_cow":
        return hcow_coffee_cup_fit(s, ang)
    if s.species_id == "axolotl":
        return axolotl_coffee_cup_fit(s, ang)
    if s.species_id == "blue_whale":
        return bw_coffee_cup_fit(s, ang)
    if s.species_id == "brachiosaurus":
        return br_coffee_cup_fit(s, ang)
    if s.species_id == "raccoon":
        return rc_coffee_cup_fit(s, ang)
    if s.species_id == "atlantic_puffin":
        return pf_coffee_cup_fit(s, ang)
    if s.species_id == "ankylosaurus":
        return ak_coffee_cup_fit(s, ang)
    if s.species_id == "parasaurolophus":
        return ps_coffee_cup_fit(s, ang)
    if s.species_id == "flamingo":
        return fl_coffee_cup_fit(s, ang)
    if s.species_id == "kingfisher":
        return kf_coffee_cup_fit(s, ang)
    if s.species_id == "pangolin":
        return pg_coffee_cup_fit(s, ang)
    if ang == "back":
        return SpeciesFit(hidden=True)
    hx, hy = _hand_pos(s, ang)
    cx = hx + (18.0 if ang == "prof" else 7.0)
    cy = hy - 5.0
    return SpeciesFit(paths=[
        Prim(d=f"{move(cx - 8, cy - 8)} {cubic(cx - 15, cy - 7, cx - 15, cy + 5, cx - 7, cy + 6)} {line(cx - 7, cy + 3)} {cubic(cx - 11, cy + 2, cx - 11, cy - 4, cx - 7, cy - 5)} Z", fill="#C9B79F", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 8.5, cy - 10, 17, 19, 4.5), grad=lin_grad(cx - 8, cy - 10, cx + 8, cy + 9, CREAM_HI, "#F5EADC", "#C9B79F"), bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 9.0, cy - 4, 18, 8.2, 1.6), fill="#B57B52", bone_id="torso"),
        Prim(d=ellipse_d(cx, cy - 10, 8.5, 2.8), fill="#6B3F28", bone_id="torso"),
        Prim(d=ellipse_d(cx - 6.0, cy + 2.5, 6.2, 5.4), fill=s.eff_paw, bone_id="torso"),
        Prim(d=f"{move(cx - 2, cy - 15)} {quad(cx - 6, cy - 22, cx - 1, cy - 28)} {quad(cx - 2, cy - 21, cx + 1, cy - 15)} Z", fill=CREAM_HI, opacity=0.65, bone_id="torso"),
    ])


def _fit_boba_tea(s: SpeciesSpec, ang: str) -> SpeciesFit:
    if ang == "back":
        return SpeciesFit(hidden=True)
    hx, hy = _hand_pos(s, ang)
    cx = hx + (4.0 if ang == "prof" else 1.0)
    cy = hy - 2.0
    return SpeciesFit(paths=[
        Prim(d=f"{move(cx - 8.5, cy - 11)} {line(cx + 8.5, cy - 11)} {line(cx + 6.5, cy + 12)} {line(cx - 6.5, cy + 12)} Z", grad=lin_grad(cx - 8, cy - 11, cx + 8, cy + 12, "#FAF0DC", "#E4C193", "#C59763"), bone_id="torso"),
        Prim(d=f"{move(cx + 1, cy - 11)} {line(cx + 6, cy - 24)} {line(cx + 9.5, cy - 23)} {line(cx + 4.5, cy - 11)} Z", fill="#D97C63", bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 9.5, cy - 13.5, 19, 3.8, 1.8), fill="#E4C193", bone_id="torso"),
        Prim(d=" ".join(ellipse_d(cx + ox, cy + oy, 2.0, 2.0) for ox, oy in ((-3, 8), (1.5, 8.5), (4.2, 6.2), (-1, 4.8))), fill="#3B2420", bone_id="torso"),
    ])


def _fit_canvas_tote(s: SpeciesSpec, ang: str) -> SpeciesFit:
    cx = 128.0
    sy = s.shoulder_y + 4.0
    by = s.hip_y - 4.0
    if ang == "back":
        tx = cx + s.hip_hw - 4.0
        return SpeciesFit(paths=[
            Prim(d=f"{move(cx + s.shoulder_hw * 0.45, sy)} {line(tx - 4, by - 4)} {line(tx + 2, by - 4)} {line(cx + s.shoulder_hw * 0.45 + 6, sy)} Z", fill="#73604B", bone_id="torso"),
            Prim(d=rounded_rect_d(tx - 15, by - 6, 30, 34, 4.0), grad=lin_grad(tx - 15, by - 6, tx + 15, by + 28, "#D9C6AA", "#B39B7E"), bone_id="torso"),
        ])
    if ang == "prof":
        # Sleek narrow side-gusset view hanging at near shoulder/hip!
        tx = 126.0
        return SpeciesFit(paths=[
            Prim(d=f"{move(tx - 4, sy + 2)} {line(tx - 6, by - 4)} {line(tx + 6, by - 4)} {line(tx + 4, sy + 2)} Z", fill="#9C8468", bone_id="torso"),
            Prim(d=rounded_rect_d(tx - 10, by - 6, 20, 34, 4.0), grad=lin_grad(tx - 10, by - 6, tx + 10, by + 28, "#EFE2CD", "#C7B092"), bone_id="torso"),
            Prim(d=rounded_rect_d(tx - 3, by - 4, 6, 30, 2.0), fill="#9C8468", opacity=0.35, bone_id="torso"),
        ])
    # 3/4 right angled canvas tote beside near hip
    tx = cx - s.hip_hw - 10.0
    return SpeciesFit(paths=[
        Prim(d=f"{move(cx - s.shoulder_hw * 0.42, sy + 2)} {line(tx + 4, by - 4)} {line(tx + 10, by - 4)} {line(cx - s.shoulder_hw * 0.42 + 6, sy + 2)} Z", fill="#9C8468", bone_id="torso"),
        Prim(d=rounded_rect_d(tx - 14, by - 6, 28, 34, 4.0), grad=lin_grad(tx - 14, by - 6, tx + 14, by + 28, "#F4E9D8", "#CBB394"), bone_id="torso"),
        Prim(d=ellipse_d(tx + 1, by + 11, 6.5, 6.0), fill="#CC893B", bone_id="torso"),
        Prim(d=ellipse_d(tx, by + 10, 3.2, 3.0), fill="#F2C678", bone_id="torso"),
    ])


def _fit_acoustic_guitar(s: SpeciesSpec, ang: str) -> SpeciesFit:
    cx, ny = 128.0, s.neck_y
    gcy = max(s.waist_y - 4.0, s.shoulder_y + 42.0)
    if ang == "back":
        # Back view: warm mahogany dreadnought back + diagonal strap + headstock!
        return SpeciesFit(paths=[
            Prim(d=f"{move(cx - 18, ny + 2)} {line(cx + 22, gcy + 14)} {line(cx + 16, gcy + 18)} {line(cx - 24, ny + 6)} Z", fill="#556F65", bone_id="torso"),
            Prim(d=f"{move(cx + 16, gcy - 8)} {line(cx + 52, gcy - 28)} {line(cx + 56, gcy - 21)} {line(cx + 20, gcy - 1)} Z", fill="#3B2219", bone_id="torso"),
            Prim(d=f"{move(cx + 49, gcy - 30)} {line(cx + 60, gcy - 36)} {line(cx + 64, gcy - 28)} {line(cx + 53, gcy - 22)} Z", fill="#522C16", bone_id="torso"),
            Prim(d=ellipse_d(cx - 4, gcy + 4, 22, 16), grad=lin_grad(cx - 26, gcy - 12, cx + 18, gcy + 20, "#A95E28", "#6E3B25", "#432215"), bone_id="torso"),
            Prim(d=ellipse_d(cx + 16, gcy - 6, 15, 12), fill="#7A4226", bone_id="torso"),
        ])
    if ang == "prof":
        # Side-rib thickness profile projecting forward-right + thicker neck & headstock!
        bx = 148.0
        return SpeciesFit(paths=[
            Prim(d=f"{move(126, ny + 2)} {line(bx + 2, gcy - 12)} {line(bx + 7, gcy - 10)} {line(132, ny + 2)} Z", fill="#556F65", bone_id="torso"),
            Prim(d=rounded_rect_d(bx - 5, gcy - 20, 16.0, 44, 7.0), grad=lin_grad(bx - 5, gcy - 20, bx + 11, gcy + 24, "#F5C478", "#B86E2E", "#522C16"), bone_id="torso"),
            Prim(d=rounded_rect_d(bx + 8.0, gcy - 17, 3.6, 38, 1.6), fill="#F5C478", bone_id="torso"),
            Prim(d=f"{move(bx + 2, gcy - 14)} {line(bx + 32, gcy - 34)} {line(bx + 36, gcy - 28)} {line(bx + 6, gcy - 8)} Z", fill="#3B2219", bone_id="torso"),
            Prim(d=f"{move(bx + 29, gcy - 36)} {line(bx + 40, gcy - 42)} {line(bx + 44, gcy - 34)} {line(bx + 33, gcy - 28)} Z", fill="#522C16", bone_id="torso"),
            Prim(d=ellipse_d(bx + 4.0, gcy + 2.0, 6.2, 5.6), fill=s.eff_paw, bone_id="torso"),
        ])
    # 3/4 right foreshortened dreadnought angled forward-right!
    gcx = cx + 14.0
    ang_r = math.radians(-26.0)
    ca, sa = math.cos(ang_r), math.sin(ang_r)

    def p(lx: float, ly: float) -> tuple[float, float]:
        return gcx + lx * 0.92 * ca - ly * 1.05 * sa, gcy + lx * 0.92 * sa + ly * 1.05 * ca

    body_d = (
        f"{move(*p(-26, 0))} {cubic(*p(-26, -18), *p(-9, -19), *p(-2, -13))} "
        f"{cubic(*p(4, -9), *p(13, -14), *p(20, -10))} {cubic(*p(24, -6), *p(24, 6), *p(20, 10))} "
        f"{cubic(*p(13, 14), *p(4, 9), *p(-2, 13))} {cubic(*p(-9, 19), *p(-26, 18), *p(-26, 0))} Z"
    )
    neck_d = f"{move(*p(20, -3.5))} {line(*p(56, -3.0))} {line(*p(56, 3.0))} {line(*p(20, 3.5))} Z"
    head_d = f"{move(*p(56, -5.5))} {line(*p(68, -4.5))} {line(*p(68, 4.5))} {line(*p(56, 5.5))} Z"
    return SpeciesFit(paths=[
        Prim(d=f"{move(cx - 10, ny + 2)} {quad(cx + 2, gcy - 18, *p(-20, -8))} {line(*p(-16, -4))} {quad(cx + 6, gcy - 12, cx - 5, ny + 2)} Z", fill="#556F65", bone_id="torso"),
        Prim(d=body_d, grad=lin_grad(*p(-24, -14), *p(22, 14), "#F5C478", "#D48A3E", "#8F4A1E"), bone_id="torso"),
        Prim(d=ellipse_d(*p(5, 0), 6.2, 6.2), fill="#3B2219", bone_id="torso"),
        Prim(d=rounded_rect_d(p(-14, 0)[0] - 2.0, p(-14, 0)[1] - 6.0, 4.2, 12.0, 1.5), fill="#522C16", bone_id="torso"),
        Prim(d=neck_d, fill="#3B2219", bone_id="torso"),
        Prim(d=head_d, fill="#522C16", bone_id="torso"),
    ])


def _fit_umbrella(s: SpeciesSpec, ang: str) -> SpeciesFit:
    hx, hy = _hand_pos(s, ang)
    ux = hx - (6.0 if ang == "3q" else (10.0 if ang == "prof" else 2.0))
    top_y = max(14.0, s.head_top_y - 54.0)
    col_hi, col_mid, col_lo = "#4F8372", "#315B4E", "#1C3930"
    tilt = 6.0 if ang == "prof" else (4.0 if ang == "3q" else 0.0)
    canopy_d = (
        f"{move(ux - 44 + tilt, top_y + 28)} "
        f"{cubic(ux - 36, top_y - 2, ux + 36, top_y - 2, ux + 44 + tilt, top_y + 28)} "
        f"{quad(ux + 22 + tilt, top_y + 21, ux + tilt, top_y + 28)} "
        f"{quad(ux - 22 + tilt, top_y + 21, ux - 44 + tilt, top_y + 28)} Z"
    )
    shaft_d = f"{move(ux + tilt - 1.6, top_y)} {line(ux + tilt + 1.6, top_y)} {line(ux + 1.6, hy + 6)} {line(ux - 1.6, hy + 6)} Z"
    handle_d = f"{move(ux - 1.6, hy + 4)} {cubic(ux - 1.6, hy + 18, ux + 10.5, hy + 18, ux + 10.5, hy + 6)} {line(ux + 7.2, hy + 6)} {cubic(ux + 7.2, hy + 13.5, ux + 1.6, hy + 13.5, ux + 1.6, hy + 4)} Z"
    paw_grip = [Prim(d=ellipse_d(ux + 0.4, hy + 2.5, 6.2, 5.4), fill=s.eff_paw, bone_id="torso")] if ang != "back" else []
    return SpeciesFit(paths=[
        Prim(d=shaft_d, fill="#4F2D1D", bone_id="torso"),
        Prim(d=handle_d, fill="#8B573A", bone_id="torso"),
        *paw_grip,
        Prim(d=canopy_d, grad=lin_grad(ux - 42, top_y, ux + 44, top_y + 28, col_hi, col_mid, col_lo), bone_id="torso"),
        Prim(d=f"{move(ux - 22 + tilt, top_y + 21)} {quad(ux - 10 + tilt, top_y + 4, ux + tilt, top_y + 3)} {quad(ux - 4 + tilt, top_y + 10, ux + tilt, top_y + 28)} {quad(ux - 12 + tilt, top_y + 22, ux - 22 + tilt, top_y + 21)} Z", fill=CREAM_HI, opacity=0.14, bone_id="torso"),
    ])


def build_props_angle_parts() -> list[PartDef]:
    out: list[PartDef] = []
    out += make_angle_parts("film_camera", "Film Camera", "prop_hand", "torso", _fit_film_camera, base_z=160, biome="urban")
    out += make_angle_parts("open_book", "Open Book", "prop_hand", "torso", _fit_open_book, base_z=None, biome="universal")
    out += make_angle_parts("coffee_cup", "Coffee Cup", "prop_hand", "arm_r", _fit_coffee_cup, base_z=None, biome="universal")
    out += make_angle_parts("boba_tea", "Boba Tea", "prop_hand", "prop_right", _fit_boba_tea, base_z=160, biome="urban")
    out += make_angle_parts("canvas_tote", "Canvas Tote", "prop_hand", "prop_right", _fit_canvas_tote, base_z=160, biome="suburban")
    out += make_angle_parts("acoustic_guitar", "Acoustic Guitar", "prop_hand", "torso", _fit_acoustic_guitar, base_z=160, biome="universal")
    out += make_angle_parts("umbrella", "Umbrella", "prop_hand", "prop_right", _fit_umbrella, base_z=160, biome="rural")
    return out
