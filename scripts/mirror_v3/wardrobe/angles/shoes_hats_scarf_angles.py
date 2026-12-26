"""True 3D multi-angle variants (__3q, __prof, __back) for shoes (4), headwear (6), and scarf (1)."""

from __future__ import annotations

from ...geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d
from ...schema import CREAM_HI, PartDef, Prim, SpeciesFit, lin_grad, rad_grad, shift_hex
from ...species_registry import SpeciesSpec
from ..helpers import V4_IDS
from .common import head_frame, leg_pair_xs, make_angle_parts, shift_paint
from .alpaca_master import alpaca_beret_fit
from .barn_owl_master import barn_owl_beret_fit
from .capybara_master import capybara_beret_fit
from .cottontail_rabbit_master import rabbit_beret_fit
from .corgi_master import corgi_beret_fit
from .emperor_penguin_master import penguin_beret_fit
from .grizzly_bear_master import bear_beret_fit
from .hedgehog_master import hedgehog_beret_fit
from .narwhal_master import narwhal_beret_fit
from .raven_master import raven_beret_fit
from .octopus_master import octopus_beret_fit
from .red_fox_master import red_fox_beret_fit
from .red_panda_master import rp_beret_fit
from .sea_otter_master import otter_beret_fit
from .shiba_inu_master import shiba_beret_fit
from .koala_master import koala_beret_fit
from .fennec_fox_master import fennec_beret_fit
from .tree_frog_master import frog_beret_fit
from .snow_leopard_master import snow_leopard_beret_fit
from .axolotl_master import axolotl_beret_fit
from .blue_whale_master import bw_beret_fit
from .brachiosaurus_master import br_beret_fit
from .ankylosaurus_master import ak_beret_fit
from .flamingo_master import fl_beret_fit
from .kingfisher_master import kf_beret_fit
from .pangolin_master import pg_beret_fit
from .parasaurolophus_master import ps_beret_fit
from .atlantic_puffin_master import pf_beret_fit
from .raccoon_master import rc_beret_fit
from .highland_cow_master import hcow_beret_fit
from .sea_turtle_master import turtle_beret_fit
from .stegosaurus_master import stego_beret_fit
from .tanuki_master import tanuki_beret_fit
from .t_rex_master import trex_beret_fit
from .triceratops_master import triceratops_beret_fit
from .tuxedo_cat_master import tuxedo_cat_beret_fit


def _shoe_3q_shape(
    cx: float,
    sole_y: float,
    hi: str,
    mid: str,
    lo: str,
    sole_col: str,
    welt_col: str,
    *,
    boot_h: float = 13.0,
    scale: float = 1.0,
    style: str = "sneaker",
) -> list[Prim]:
    """Zero-stroke right-facing 3/4 or side-profile shoe/boot/welly grounded flush at sole_y."""
    w_back = 10.5 * scale
    w_toe = 19.5 * scale
    h = boot_h * scale
    sh_h = 5.0 * scale if style == "chunky" else 3.8 * scale
    top_y = sole_y - h
    body_d = (
        f"{move(cx - w_back, sole_y - sh_h)} "
        f"{line(cx - w_back + 0.8, top_y + 1.5)} "
        f"{quad(cx - w_back + 5.5, top_y - 1.0, cx + 2.5 * scale, top_y + 2.0)} "
        f"{cubic(cx + 8.5 * scale, top_y + h * 0.45, cx + w_toe + 1.5, sole_y - sh_h - 4.0, cx + w_toe, sole_y - sh_h)} Z"
    )
    out = [
        Prim(d=body_d, grad=lin_grad(cx - w_back, top_y, cx + w_toe, sole_y, hi, mid, lo), bone_id="hips"),
    ]
    if style == "welly":
        # Tall waterproof shaft + gold buckle tab + glossy side highlight!
        out.append(Prim(d=rounded_rect_d(cx - w_back - 0.6, top_y - 1.2, 17.5 * scale, 4.2 * scale, 1.8), fill=hi, bone_id="hips"))
        out.append(Prim(d=rounded_rect_d(cx - w_back + 3.0, top_y + 1.5, 4.6 * scale, 4.2 * scale, 1.0), fill="#C99A44", bone_id="hips"))
        out.append(Prim(d=rounded_rect_d(cx - 2.0, top_y + 4.5, 3.0 * scale, h * 0.56, 1.4), fill=CREAM_HI, opacity=0.22, bone_id="hips"))
    elif style == "boot":
        # Padded leather ankle collar + brass eyelets + diagonal laces
        out.append(Prim(d=rounded_rect_d(cx - w_back - 0.4, top_y - 1.2, 16.5 * scale, 4.8 * scale, 2.2), fill="#4E3024", bone_id="hips"))
        laces = " ".join(
            rounded_rect_d(cx + 1.0 * scale + i * 3.0 * scale, top_y + (2.5 + i * 2.8) * scale, 5.2 * scale, 1.6 * scale, 0.7)
            for i in range(3)
        )
        out.append(Prim(d=laces, fill="#E8D8BE", bone_id="hips"))
    elif style == "chunky":
        # Layered sculptural toe bumper + bold tongue + wavy midsole heel accent
        out.append(Prim(d=rounded_rect_d(cx - w_back + 2.5, top_y - 1.6, 8.5 * scale, 4.2 * scale, 1.8), fill="#E8DAC6", bone_id="hips"))
        out.append(Prim(d=rounded_rect_d(cx + 1.0 * scale, top_y + 4.0 * scale, 7.5 * scale, 1.9 * scale, 0.8), fill=CREAM_HI, bone_id="hips"))
        out.append(Prim(d=rounded_rect_d(cx - w_back + 2.0, sole_y - sh_h - 1.0, 9.0 * scale, 3.0 * scale, 1.2), fill="#A84E3A", bone_id="hips"))
    else:
        # Classic canvas sneaker rubber toe-cap + white laces
        out.append(Prim(d=f"{move(cx + 9.5 * scale, sole_y - sh_h)} {quad(cx + w_toe + 1.5, sole_y - sh_h - 6.0, cx + w_toe, sole_y - sh_h)} Z", fill=CREAM_HI, bone_id="hips"))
        out.append(Prim(d=rounded_rect_d(cx + 0.5 * scale, top_y + 3.8 * scale, 7.0 * scale, 1.8 * scale, 0.8), fill=CREAM_HI, bone_id="hips"))
    # Grounded sole + subtle lug/welt stripe flush at sole_y
    out.append(Prim(d=rounded_rect_d(cx - w_back - 1.0, sole_y - sh_h, w_back + w_toe + 2.0, sh_h, 2.0), fill=sole_col, bone_id="hips"))
    out.append(Prim(d=rounded_rect_d(cx - w_back, sole_y - sh_h * 0.52, w_back + w_toe, max(1.2, sh_h * 0.28), 0.6), fill=welt_col, bone_id="hips"))
    return out


def _shoe_back_shape(
    cx: float,
    sole_y: float,
    hi: str,
    mid: str,
    lo: str,
    sole_col: str,
    welt_col: str,
    *,
    boot_h: float = 12.5,
    style: str = "sneaker",
) -> list[Prim]:
    hw = 11.8
    sh_h = 4.6 if style == "chunky" else 3.8
    top_y = sole_y - boot_h
    out = [
        Prim(d=rounded_rect_d(cx - hw, top_y, hw * 2.0, boot_h - sh_h + 1.2, 5.5), grad=lin_grad(cx - hw, top_y, cx + hw, sole_y, hi, mid, lo), bone_id="hips"),
        # Rear heel counter seam + pull loop (zero front laces/toe cap!)
        Prim(d=rounded_rect_d(cx - 2.4, top_y - 2.8, 4.8, 6.2, 1.6), fill=lo, bone_id="hips"),
        Prim(d=rounded_rect_d(cx - 6.5, sole_y - sh_h - 4.2, 13.0, 4.2, 2.0), fill=shift_paint(mid, -0.14), bone_id="hips"),
        Prim(d=rounded_rect_d(cx - hw - 0.6, sole_y - sh_h, (hw + 0.6) * 2.0, sh_h, 1.8), fill=sole_col, bone_id="hips"),
        Prim(d=rounded_rect_d(cx - hw + 1.0, sole_y - sh_h * 0.52, (hw - 1.0) * 2.0, 1.2, 0.5), fill=welt_col, bone_id="hips"),
    ]
    if style == "welly":
        out.append(Prim(d=rounded_rect_d(cx - hw - 0.8, top_y - 1.0, (hw + 0.8) * 2.0, 4.0, 1.8), fill=hi, bone_id="hips"))
    elif style == "boot":
        out.append(Prim(d=rounded_rect_d(cx - hw - 0.4, top_y - 1.0, (hw + 0.4) * 2.0, 4.4, 2.0), fill="#4E3024", bone_id="hips"))
    return out


def _make_shoe_fitter(hi: str, mid: str, lo: str, sole: str, welt: str, boot_h: float, style: str):
    def fit(s: SpeciesSpec, ang: str) -> SpeciesFit:
        if s.species_id in ("emperor_penguin", "tree_frog", "octopus"):
            return SpeciesFit(hidden=True)
        lx, ly, rx, ry = leg_pair_xs(s, ang)
        if ang == "back":
            return SpeciesFit(paths=[
                *_shoe_back_shape(lx, ly, hi, mid, lo, sole, welt, boot_h=boot_h, style=style),
                *_shoe_back_shape(rx, ry, hi, mid, lo, sole, welt, boot_h=boot_h, style=style),
            ])
        sc_b = 1.0 if s.species_id in ("red_fox", "capybara", "barn_owl", "tuxedo_cat", "cottontail_rabbit", "grizzly_bear", "sea_otter", "triceratops", "corgi", "red_panda", "shiba_inu", "alpaca", "hedgehog", "raven", "t_rex", "narwhal", "tanuki", "koala", "snow_leopard", "stegosaurus", "sea_turtle", "highland_cow", "fennec_fox", "axolotl", "blue_whale", "brachiosaurus", "raccoon", "atlantic_puffin", "ankylosaurus", "parasaurolophus", "flamingo", "kingfisher", "pangolin") else (0.94 if ang == "3q" else 0.96)
        dx_b = 2.0 if ang == "prof" else 0.0
        return SpeciesFit(paths=[
            *_shoe_3q_shape(lx + dx_b, ly, shift_paint(hi, -0.08), shift_paint(mid, -0.10), shift_paint(lo, -0.10), shift_paint(sole, -0.08), welt, boot_h=boot_h, scale=sc_b, style=style),
            *_shoe_3q_shape(rx, ry, hi, mid, lo, sole, welt, boot_h=boot_h, scale=1.0, style=style),
        ])

    return fit


def _fit_beret(s: SpeciesSpec, ang: str) -> SpeciesFit:
    if s.species_id == "red_fox":
        return red_fox_beret_fit(s, ang)
    if s.species_id == "capybara":
        return capybara_beret_fit(s, ang)
    if s.species_id == "barn_owl":
        return barn_owl_beret_fit(s, ang)
    if s.species_id == "tuxedo_cat":
        return tuxedo_cat_beret_fit(s, ang)
    if s.species_id == "cottontail_rabbit":
        return rabbit_beret_fit(s, ang)
    if s.species_id == "grizzly_bear":
        return bear_beret_fit(s, ang)
    if s.species_id == "sea_otter":
        return otter_beret_fit(s, ang)
    if s.species_id == "triceratops":
        return triceratops_beret_fit(s, ang)
    if s.species_id == "octopus":
        return octopus_beret_fit(s, ang)
    if s.species_id == "corgi":
        return corgi_beret_fit(s, ang)
    if s.species_id == "red_panda":
        return rp_beret_fit(s, ang)
    if s.species_id == "shiba_inu":
        return shiba_beret_fit(s, ang)
    if s.species_id == "emperor_penguin":
        return penguin_beret_fit(s, ang)
    if s.species_id == "alpaca":
        return alpaca_beret_fit(s, ang)
    if s.species_id == "hedgehog":
        return hedgehog_beret_fit(s, ang)
    if s.species_id == "raven":
        return raven_beret_fit(s, ang)
    if s.species_id == "t_rex":
        return trex_beret_fit(s, ang)
    if s.species_id == "narwhal":
        return narwhal_beret_fit(s, ang)
    if s.species_id == "tanuki":
        return tanuki_beret_fit(s, ang)
    if s.species_id == "koala":
        return koala_beret_fit(s, ang)
    if s.species_id == "snow_leopard":
        return snow_leopard_beret_fit(s, ang)
    if s.species_id == "fennec_fox":
        return fennec_beret_fit(s, ang)
    if s.species_id == "tree_frog":
        return frog_beret_fit(s, ang)
    if s.species_id == "stegosaurus":
        return stego_beret_fit(s, ang)
    if s.species_id == "sea_turtle":
        return turtle_beret_fit(s, ang)
    if s.species_id == "highland_cow":
        return hcow_beret_fit(s, ang)
    if s.species_id == "axolotl":
        return axolotl_beret_fit(s, ang)
    if s.species_id == "blue_whale":
        return bw_beret_fit(s, ang)
    if s.species_id == "brachiosaurus":
        return br_beret_fit(s, ang)
    if s.species_id == "raccoon":
        return rc_beret_fit(s, ang)
    if s.species_id == "atlantic_puffin":
        return pf_beret_fit(s, ang)
    if s.species_id == "ankylosaurus":
        return ak_beret_fit(s, ang)
    if s.species_id == "parasaurolophus":
        return ps_beret_fit(s, ang)
    if s.species_id == "flamingo":
        return fl_beret_fit(s, ang)
    if s.species_id == "kingfisher":
        return kf_beret_fit(s, ang)
    if s.species_id == "pangolin":
        return pg_beret_fit(s, ang)
    hx, by, hw = head_frame(s, ang)
    if ang == "back":
        return SpeciesFit(z_offset=4, paths=[
            Prim(d=f"{move(hx - hw - 1, by + 2)} {cubic(hx - hw - 10, by - 16, hx - hw * 0.4, by - 34, hx, by - 31)} {cubic(hx + hw * 0.45, by - 34, hx + hw + 10, by - 16, hx + hw + 1, by + 2)} {quad(hx, by + 8, hx - hw - 1, by + 2)} Z", grad=lin_grad(hx - hw, by - 32, hx + hw, by + 6, "accent_primary:+0.20", "accent_primary", "accent_primary:-0.26")),
            Prim(d=rounded_rect_d(hx - hw * 0.88, by - 2.0, hw * 1.76, 6.2, 3.0), fill="accent_primary:-0.28"),
            Prim(d=rounded_rect_d(hx - 2.2, by - 37, 4.4, 8.5, 2.0), fill="accent_primary:-0.32"),
        ])
    if ang == "prof":
        # Sleek side-slouch beret cradling the skull cleanly (zero forehead gap!)
        hw_p = hw * (1.06 if s.species_id == "red_fox" else 1.08)
        by_p = by + (3.8 if s.species_id == "red_fox" else 2.5)
        return SpeciesFit(z_offset=4, paths=[
            Prim(d=f"{move(hx - hw_p - 10, by_p - 4)} {cubic(hx - hw_p - 14, by_p - 26, hx - 2, by_p - 36, hx + hw_p * 0.62, by_p - 25)} {cubic(hx + hw_p * 1.08, by_p - 15, hx + hw_p + 5, by_p - 1, hx + hw_p - 1, by_p + 3.5)} {quad(hx - 2, by_p + 1, hx - hw_p - 10, by_p - 4)} Z", grad=lin_grad(hx - hw_p - 10, by_p - 34, hx + hw_p, by_p + 3, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.26")),
            Prim(d=f"{move(hx - hw_p - 3, by_p - 9)} {quad(hx - 2, by_p - 26, hx + hw_p * 0.30, by_p - 21)} {quad(hx - 4, by_p - 18, hx - hw_p - 3, by_p - 9)} Z", fill=CREAM_HI, opacity=0.22),
            Prim(d=rounded_rect_d(hx - hw_p + 3, by_p - 1.5, hw_p * 1.88, 6.2, 3.0), fill="accent_primary:-0.28"),
            Prim(d=rounded_rect_d(hx - 11, by_p - 37, 4.6, 8.2, 2.0), fill="accent_primary:-0.32"),
        ])
    # 3/4 right tilted forward-right editorial beret (hug forehead flush on red_fox!)
    brim_drop = 2.0 if s.species_id == "red_fox" else 0.0
    return SpeciesFit(z_offset=4, paths=[
        Prim(d=f"{move(hx - hw - 2, by + 2.5)} {quad(hx + 2, by - 4.0, hx + hw + 2, by + 4.0 + brim_drop)} {quad(hx + 2, by + 1.0, hx - hw - 2, by + 2.5)} Z", fill="#2E1C28", opacity=0.18),
        Prim(d=f"{move(hx - hw - 12, by - 2)} {cubic(hx - hw - 16, by - 28, hx + 4, by - 38, hx + hw + 8, by - 20 + brim_drop * 0.5)} {cubic(hx + hw + 13, by - 10, hx + hw + 4, by + 2 + brim_drop, hx + hw - 2, by + 3 + brim_drop)} {quad(hx - 4, by + 0.5, hx - hw - 12, by - 2)} Z", grad=lin_grad(hx - hw - 10, by - 36, hx + hw + 10, by + 3, "accent_primary:+0.32", "accent_primary", "accent_primary:-0.26")),
        Prim(d=f"{move(hx - hw - 4, by - 11)} {quad(hx - 2, by - 28, hx + hw * 0.40, by - 22)} {quad(hx - 4, by - 19, hx - hw - 4, by - 11)} Z", fill=CREAM_HI, opacity=0.22),
        Prim(d=f"{move(hx - hw + 1, by - 2)} {quad(hx + 2, by - 5, hx + hw - 1, by + 1 + brim_drop)} {line(hx + hw - 2, by + 5 + brim_drop)} {quad(hx + 2, by - 1, hx - hw + 2, by + 3)} Z", fill="accent_primary:-0.28"),
        Prim(d=rounded_rect_d(hx - 10, by - 40, 4.6, 8.8, 2.0), fill="accent_primary:-0.32"),
    ])


def _fit_bucket_hat(s: SpeciesSpec, ang: str) -> SpeciesFit:
    hx, by, hw = head_frame(s, ang)
    if s.species_id == "triceratops":
        by += 4.0
    hi, mid, lo, dk = "#6E9A8A", "#4D7A6C", "#335449", "#223932"
    if ang == "back":
        return SpeciesFit(z_offset=3, paths=[
            Prim(d=f"{move(hx - hw * 0.88, by - 6)} {cubic(hx - hw * 0.86, by - 29, hx + hw * 0.86, by - 29, hx + hw * 0.88, by - 6)} Z", grad=lin_grad(hx - hw, by - 28, hx + hw, by - 6, mid, lo, dk)),
            Prim(d=rounded_rect_d(hx - hw * 0.90, by - 8.5, hw * 1.80, 5.2, 2.0), fill=dk),
            Prim(d=f"{move(hx - hw - 13, by + 4)} {cubic(hx - hw * 0.92, by - 9, hx + hw * 0.92, by - 9, hx + hw + 13, by + 4)} {quad(hx, by + 12, hx - hw - 13, by + 4)} Z", grad=lin_grad(hx - hw - 12, by - 8, hx + hw + 12, by + 10, mid, lo, dk)),
        ])
    if ang == "prof":
        # Long projecting front visor over brow/snout, shorter rear brim!
        return SpeciesFit(z_offset=3, paths=[
            Prim(d=f"{move(hx - hw * 0.96, by - 6)} {cubic(hx - hw * 0.94, by - 30, hx + hw * 0.72, by - 30, hx + hw * 0.86, by - 6)} Z", grad=lin_grad(hx - hw, by - 28, hx + hw, by - 6, hi, mid, lo)),
            Prim(d=rounded_rect_d(hx - hw * 0.96, by - 8.5, hw * 1.84, 5.2, 2.0), fill=dk),
            Prim(d=f"{move(hx - hw - 10, by + 4)} {quad(hx - 2, by - 9, hx + hw + 18, by + 6)} {quad(hx + 4, by + 11, hx - hw - 10, by + 4)} Z", grad=lin_grad(hx - hw - 8, by - 6, hx + hw + 18, by + 10, hi, mid, lo)),
        ])
    return SpeciesFit(z_offset=3, paths=[
        Prim(d=f"{move(hx - hw * 0.86, by - 6)} {cubic(hx - hw * 0.84, by - 30, hx + hw * 0.82, by - 30, hx + hw * 0.86, by - 6)} Z", grad=lin_grad(hx - hw, by - 28, hx + hw, by - 6, hi, mid, lo)),
        Prim(d=rounded_rect_d(hx - hw * 0.88, by - 8.5, hw * 1.76, 5.2, 2.0), fill=dk),
        Prim(d=f"{move(hx - hw - 9, by + 3)} {quad(hx + 2, by - 9, hx + hw + 17, by + 5)} {quad(hx + 4, by + 13, hx - hw - 9, by + 3)} Z", grad=lin_grad(hx - hw - 9, by - 8, hx + hw + 17, by + 12, hi, mid, lo)),
        Prim(d=f"{move(hx - hw * 0.56, by - 22)} {quad(hx - hw * 0.16, by - 28, hx + hw * 0.24, by - 22)} {quad(hx - hw * 0.16, by - 21, hx - hw * 0.56, by - 22)} Z", fill=CREAM_HI, opacity=0.20),
    ])


def _fit_beanie(s: SpeciesSpec, ang: str) -> SpeciesFit:
    hx, by, hw = head_frame(s, ang)
    crown_y = by - 41.0 if s.species_id != "tree_frog" else by - 24.0
    if ang == "back":
        return SpeciesFit(z_offset=4, paths=[
            Prim(d=f"{move(hx - hw, by - 2)} {cubic(hx - hw + 2, crown_y + 2, hx - hw * 0.45, crown_y - 2, hx, crown_y - 2)} {cubic(hx + hw * 0.45, crown_y - 2, hx + hw - 2, crown_y + 2, hx + hw, by - 2)} Z", grad=lin_grad(hx - hw, crown_y, hx + hw, by, "accent_primary:+0.18", "accent_primary", "accent_primary:-0.26")),
            Prim(d=rounded_rect_d(hx - hw - 3.0, by - 10.5, (hw + 3.0) * 2.0, 14.0, 5.5), grad=lin_grad(hx - hw, by - 10, hx + hw, by + 3, "accent_primary:+0.14", "accent_primary:-0.22")),
            Prim(d=ellipse_d(hx, crown_y - 2.8, 8.6, 8.0), grad=rad_grad(hx - 2, crown_y - 5, 10.0, (0.0, "accent_secondary:+0.20", 1.0), (1.0, "accent_secondary:-0.20", 1.0))),
        ])
    pom_x = hx - 8.0 if ang == "prof" else hx - 4.5
    return SpeciesFit(z_offset=4, paths=[
        Prim(d=f"{move(hx - hw - 1, by + 4)} {quad(hx + 2, by - 3, hx + hw + 1, by + 4)} {quad(hx + 2, by + 1, hx - hw - 1, by + 4)} Z", fill="#2E1C28", opacity=0.18),
        Prim(d=f"{move(hx - hw - 1, by - 2)} {cubic(hx - hw - 3, crown_y + 4, hx - hw * 0.4, crown_y - 2, pom_x + 4, crown_y - 1)} {cubic(hx + hw * 0.55, crown_y, hx + hw + 1, crown_y + 6, hx + hw, by - 2)} Z", grad=lin_grad(hx - hw, crown_y, hx + hw, by, "accent_primary:+0.28", "accent_primary", "accent_primary:-0.24")),
        Prim(d=f"{move(hx - hw - 3, by - 10)} {quad(hx + 2, by - 15, hx + hw + 3, by - 9)} {line(hx + hw + 2, by + 4)} {quad(hx + 2, by - 2, hx - hw - 2, by + 4)} Z", grad=lin_grad(hx - hw, by - 12, hx + hw, by + 4, "accent_primary:+0.24", "accent_primary:-0.18")),
        Prim(d=" ".join(rounded_rect_d(hx + hw * fr - 1.0, by - 10.0, 2.0, 11.2, 0.8) for fr in (-0.65, -0.32, 0.02, 0.36, 0.68)), fill="accent_primary:-0.32", opacity=0.45),
        Prim(d=ellipse_d(pom_x, crown_y - 2.8, 8.6, 8.0), grad=rad_grad(pom_x - 2, crown_y - 5, 10.0, (0.0, "accent_secondary:+0.24", 1.0), (1.0, "accent_secondary:-0.18", 1.0))),
    ])


def _fit_dastar(s: SpeciesSpec, ang: str) -> SpeciesFit:
    hx, by, hw = head_frame(s, ang)
    by += 13.0 if s.species_id == "stegosaurus" else 4.5
    top_y = by - (28.0 if s.species_id == "tree_frog" else 42.0)
    hi, mid, lo, dk = "#F6C468", "#D98E32", "#A8601A", "#733D0E"
    if ang == "back":
        return SpeciesFit(z_offset=4, paths=[
            Prim(d=f"{move(hx - hw, by - 2)} {cubic(hx - hw - 4, by - 26, hx - hw * 0.56, top_y, hx, top_y)} {cubic(hx + hw * 0.56, top_y, hx + hw + 4, by - 26, hx + hw, by - 2)} Z", grad=lin_grad(hx - hw, top_y, hx + hw, by, mid, lo, dk)),
            Prim(d=f"{move(hx - hw * 0.82, by - 12)} {quad(hx, by - 24, hx + hw * 0.82, by - 12)} {line(hx + hw * 0.78, by - 8)} {quad(hx, by - 19, hx - hw * 0.78, by - 8)} Z", fill=dk, opacity=0.42),
        ])
    peak_x = hx + (5.0 if ang == "3q" else 9.0)
    return SpeciesFit(z_offset=4, paths=[
        Prim(d=f"{move(hx - hw, by - 2)} {cubic(hx - hw - 4, by - 26, hx - hw * 0.4, top_y, peak_x - 4, top_y)} {cubic(peak_x + hw * 0.56, top_y + 2, hx + hw + 4, by - 24, hx + hw, by - 2)} {line(peak_x, by - 12)} Z", grad=lin_grad(hx - hw, top_y, hx + hw, by, hi, mid, lo)),
        Prim(d=f"{move(peak_x - 10, by - 2.5)} {line(peak_x, by - 14)} {line(peak_x + 10, by - 2.5)} Z", fill="#2B4270"),
        Prim(d=f"{move(hx - hw * 0.82, by - 18)} {quad(peak_x - 4, by - 28, hx + hw * 0.72, by - 20)} {line(hx + hw * 0.68, by - 16)} {quad(peak_x - 4, by - 24, hx - hw * 0.80, by - 14)} Z", fill=dk, opacity=0.40),
    ])


def _fit_hijab(s: SpeciesSpec, ang: str) -> SpeciesFit:
    hx, by, hw = head_frame(s, ang)
    ny = s.neck_y + 2.0
    hi, mid, lo = "#83A39E", "#557974", "#375450"
    if ang == "back":
        return SpeciesFit(paths=[
            Prim(d=f"{move(hx - hw - 6, ny + 26)} {cubic(hx - hw - 14, ny - 10, hx - hw - 6, by - 30, hx, by - 28)} {cubic(hx + hw + 6, by - 30, hx + hw + 14, ny - 10, hx + hw + 6, ny + 26)} {quad(hx, ny + 34, hx - hw - 6, ny + 26)} Z", grad=lin_grad(hx - hw, by - 28, hx + hw, ny + 30, mid, lo, "#263B38")),
        ])
    # Open face-framing hijab wrap: crowns head, sweeps down behind jaw, drapes across chest (ZERO face cover!)
    face_cy = (by + s.chin_y) * 0.5 + 1.0
    face_rx = hw * (0.76 if ang == "3q" else 0.70)
    face_ry = max(22.0, (s.chin_y - by) * 0.56)
    face_cx = hx + (7.5 if ang == "3q" else 11.5)
    outer_d = (
        f"{move(hx - hw - 8, ny + 20)} "
        f"{cubic(hx - hw - 14, ny - 14, hx - hw * 0.45, by - 32, hx + 4, by - 28)} "
        f"{cubic(hx + hw * 0.92, by - 24, hx + hw + 10, by - 2, hx + hw + 5, ny + 14)} "
        f"{quad(hx + 2, ny + 26, hx - hw - 8, ny + 20)} Z"
    )
    hole_d = ellipse_d(face_cx, face_cy, face_rx, face_ry)
    return SpeciesFit(paths=[
        Prim(d=f"{outer_d} {hole_d}", fill_rule="evenodd", grad=lin_grad(hx - hw - 6, by - 30, hx + hw + 6, ny + 22, hi, mid, lo)),
        Prim(d=f"{move(hx - hw - 4, ny + 4)} {quad(hx + 2, ny + 16, hx + hw * 0.45, ny + 12)} {quad(hx + 4, ny + 26, hx - hw - 6, ny + 18)} Z", fill=lo, opacity=0.45),
    ])


def _fit_straw_sunhat(s: SpeciesSpec, ang: str) -> SpeciesFit:
    hx, by, hw = head_frame(s, ang)
    hi, mid, lo = "#FAF0C6", "#E5C67B", "#BD9648"
    if ang == "back":
        return SpeciesFit(z_offset=3, paths=[
            Prim(d=f"{move(hx - hw * 0.78, by - 6)} {cubic(hx - hw * 0.74, by - 28, hx + hw * 0.74, by - 28, hx + hw * 0.78, by - 6)} Z", grad=lin_grad(hx - hw, by - 28, hx + hw, by - 6, mid, lo)),
            Prim(d=rounded_rect_d(hx - hw * 0.80, by - 10, hw * 1.60, 5.2, 2.0), fill="#8E4F3D"),
            Prim(d=ellipse_d(hx, by + 2, hw + 22, 10.5), grad=lin_grad(hx - hw - 22, by - 8, hx + hw + 22, by + 12, hi, mid, lo)),
        ])
    off_r = 18.0 if ang == "prof" else 14.0
    return SpeciesFit(z_offset=3, paths=[
        Prim(d=f"{move(hx - hw - 18, by + 3)} {quad(hx + 4, by - 10, hx + hw + off_r + 10, by + 5)} {quad(hx + 6, by + 14, hx - hw - 18, by + 3)} Z", grad=lin_grad(hx - hw - 18, by - 8, hx + hw + off_r + 10, by + 12, hi, mid, lo)),
        Prim(d=f"{move(hx - hw * 0.78, by - 5)} {cubic(hx - hw * 0.74, by - 29, hx + hw * 0.74, by - 29, hx + hw * 0.78, by - 5)} Z", grad=lin_grad(hx - hw, by - 29, hx + hw, by - 5, hi, mid, lo)),
        Prim(d=rounded_rect_d(hx - hw * 0.80, by - 9.5, hw * 1.60, 5.2, 2.0), fill="#8E4F3D"),
    ])


def _fit_scarf_knit(s: SpeciesSpec, ang: str) -> SpeciesFit:
    cx = 128.0
    ny = s.neck_y + (1.0 if ang != "back" else 0.0)
    nw = s.neck_hw + (7.5 if ang == "prof" else 9.5)
    if ang == "back":
        return SpeciesFit(paths=[
            Prim(d=f"{move(cx - 12, ny + 12)} {cubic(cx - 22, ny + 28, cx - 20, ny + 44, cx - 16, ny + 54)} {line(cx - 2, ny + 53)} {cubic(cx - 4, ny + 40, cx - 2, ny + 24, cx - 1, ny + 12)} Z", fill="accent_primary:-0.14"),
            Prim(d=rounded_rect_d(cx - 16.5, ny + 42, 14.5, 3.2, 1.4), fill="accent_secondary"),
            Prim(d=rounded_rect_d(cx - nw, ny - 1, nw * 2.0, 18.5, 9.0), grad=lin_grad(cx - nw, ny, cx + nw, ny + 18, "accent_primary:+0.16", "accent_primary:-0.06", "accent_primary:-0.28")),
        ])
    if ang == "prof":
        # Trailing knit scarf tail drifting slightly back-left behind neck!
        return SpeciesFit(paths=[
            Prim(d=f"{move(112, ny + 10)} {cubic(98, ny + 24, 92, ny + 40, 88, ny + 54)} {line(103, ny + 55)} {cubic(108, ny + 40, 114, ny + 24, 120, ny + 10)} Z", fill="accent_primary:-0.12"),
            Prim(d=rounded_rect_d(89.5, ny + 43, 14.5, 3.2, 1.4), fill="accent_secondary"),
            Prim(d=" ".join(rounded_rect_d(90.0 + k * 3.5, ny + 48.0, 2.0, 7.0, 0.8) for k in range(4)), fill="accent_secondary"),
            Prim(d=rounded_rect_d(107.0, ny - 1.0, 40.0, 18.0, 8.8), grad=lin_grad(107, ny, 147, ny + 17, "accent_primary:+0.28", "accent_primary", "accent_primary:-0.24")),
            Prim(d=rounded_rect_d(113.0, ny + 1.5, 24.0, 4.4, 2.2), fill=CREAM_HI, opacity=0.26),
        ])
    # 3/4 right wrap with knit tail draped over turned chest!
    return SpeciesFit(paths=[
        Prim(d=f"{move(cx + 12, ny + 10)} {cubic(cx + 21, ny + 26, cx + 24, ny + 44, cx + 21, ny + 55)} {line(cx + 7, ny + 54)} {cubic(cx + 9, ny + 42, cx + 7, ny + 24, cx + 2, ny + 10)} Z", fill="accent_primary:-0.08"),
        Prim(d=rounded_rect_d(cx + 8.0, ny + 42.5, 14.0, 3.2, 1.4), fill="accent_secondary"),
        Prim(d=" ".join(rounded_rect_d(cx + 8.8 + k * 3.4, ny + 47.5, 2.0, 7.0, 0.8) for k in range(4)), fill="accent_secondary"),
        Prim(d=rounded_rect_d(cx - nw + 2, ny - 1.0, nw * 2.0 + 2, 19.0, 9.2), grad=lin_grad(cx - nw, ny, cx + nw, ny + 18, "accent_primary:+0.30", "accent_primary", "accent_primary:-0.24")),
        Prim(d=rounded_rect_d(cx - nw + 10, ny + 1.5, nw * 1.35, 4.6, 2.2), fill=CREAM_HI, opacity=0.28),
    ])


def build_shoes_hats_scarf_angle_parts() -> list[PartDef]:
    out: list[PartDef] = []
    # 4 Shoes
    out += make_angle_parts("hiking_boots", "Hiking Boots", "shoes", "foot_l", _make_shoe_fitter("#B87B56", "#8E5A3E", "#5B3624", "#2D1E1E", "#C99A44", 16.0, "boot"), base_z=39, biome="rural")
    out += make_angle_parts("chunky_sneakers", "Chunky Sneakers", "shoes", "foot_l", _make_shoe_fitter("#F8F2E8", "#E6DAC6", "#C8B8A2", "#36222E", "#A84E3A", 13.5, "chunky"), base_z=39, biome="urban")
    out += make_angle_parts("sneakers_canvas", "Canvas Sneakers", "shoes", "foot_l", _make_shoe_fitter("accent_primary:+0.20", "accent_primary", "accent_primary:-0.24", "#F2E9DB", "#9C4A42", 12.2, "sneaker"), base_z=None, biome="universal")
    out += make_angle_parts("rubber_wellies", "Rubber Wellies", "shoes", "foot_l", _make_shoe_fitter("#567F6F", "#3D6153", "#253E34", "#22362E", "#C99A44", 20.5, "welly"), base_z=39, biome="rural")
    # 6 Headwear
    out += make_angle_parts("beret_guava", "Guava Beret", "headwear", "headwear", _fit_beret, base_z=None, biome="universal")
    out += make_angle_parts("bucket_hat", "Bucket Hat", "headwear", "headwear", _fit_bucket_hat, base_z=150, biome="urban")
    out += make_angle_parts("beanie_knit", "Knit Beanie", "headwear", "headwear", _fit_beanie, base_z=None, biome="universal")
    out += make_angle_parts("dastar_turban", "Dastar Turban", "headwear", "headwear", _fit_dastar, base_z=150, biome="universal")
    out += make_angle_parts("hijab", "Hijab", "headwear", "head", _fit_hijab, base_z=148, biome="universal")
    out += make_angle_parts("straw_sunhat", "Straw Sunhat", "headwear", "headwear", _fit_straw_sunhat, base_z=150, biome="rural")
    # 1 Scarf
    out += make_angle_parts("scarf_knit", "Knit Scarf", "scarf", "scarf", _fit_scarf_knit, base_z=None, biome="universal")
    return out
