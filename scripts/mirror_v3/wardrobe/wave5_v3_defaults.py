"""Wave 5 (#29..#38) — Legacy v3 default wardrobe upgraded to v6.1 lineless gouache & 36/36 species fits."""

from __future__ import annotations

from ..geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d
from ..schema import CREAM_HI, PartDef, Prim, SpeciesFit, lin_grad, rad_grad
from ..species_registry import SpeciesSpec
from .glasses_angles import expand_glasses_angle_fits
from .angles.alpaca_master import alpaca_beret_fit
from .angles.barn_owl_master import barn_owl_beret_fit
from .angles.capybara_master import capybara_beret_fit
from .angles.cottontail_rabbit_master import rabbit_beret_fit
from .angles.corgi_master import corgi_beret_fit
from .angles.emperor_penguin_master import penguin_beret_fit
from .angles.grizzly_bear_master import bear_beret_fit
from .angles.hedgehog_master import hedgehog_beret_fit
from .angles.narwhal_master import narwhal_beret_fit
from .angles.raven_master import raven_beret_fit
from .angles.octopus_master import octopus_beret_fit
from .angles.red_fox_master import red_fox_beret_fit
from .angles.red_panda_master import rp_beret_fit
from .angles.sea_otter_master import otter_beret_fit
from .angles.shiba_inu_master import shiba_beret_fit
from .angles.koala_master import koala_beret_fit
from .angles.fennec_fox_master import fennec_beret_fit
from .angles.tree_frog_master import frog_beret_fit
from .angles.snow_leopard_master import snow_leopard_beret_fit
from .angles.axolotl_master import axolotl_beret_fit
from .angles.blue_whale_master import bw_beret_fit
from .angles.brachiosaurus_master import br_beret_fit
from .angles.ankylosaurus_master import ak_beret_fit
from .angles.flamingo_master import fl_beret_fit
from .angles.kingfisher_master import kf_beret_fit
from .angles.pangolin_master import pg_beret_fit
from .angles.parasaurolophus_master import ps_beret_fit
from .angles.atlantic_puffin_master import pf_beret_fit
from .angles.raccoon_master import rc_beret_fit
from .angles.highland_cow_master import hcow_beret_fit
from .angles.sea_turtle_master import turtle_beret_fit
from .angles.stegosaurus_master import stego_beret_fit
from .angles.tanuki_master import tanuki_beret_fit
from .angles.t_rex_master import trex_beret_fit
from .angles.triceratops_master import triceratops_beret_fit
from .angles.tuxedo_cat_master import tuxedo_cat_beret_fit
from .helpers import ALL_SPECIES, V4_IDS


def fit_glasses_round(s: SpeciesSpec) -> SpeciesFit:
    """#29 Round Brass Glasses — antique-brass EVENODD frames, tinted lenses & glint (0 strokes, 36 fits!)."""
    cx = 128.0
    ey = s.eye_y
    edx = s.eye_dx
    is_frog = s.species_id == "tree_frog"
    r_out = 12.6 if is_frog else max(11.6, min(15.6, 12.8 * s.eye_scale))
    rim_w = 2.15
    r_in = r_out - rim_w
    hi, mid, lo = (
        ("#F2D99E", "#CC9E56", "#876228")
        if s.species_id in ("raven", "tuxedo_cat", "black_bear", "penguin", "atlantic_puffin")
        else ("#BD8E5E", "#6B4539", "#382126")
    )

    lx, rx = cx - edx, cx + edx
    ring_l = f"{ellipse_d(lx, ey, r_out, r_out)} {ellipse_d(lx, ey, r_in, r_in)}"
    ring_r = f"{ellipse_d(rx, ey, r_out, r_out)} {ellipse_d(rx, ey, r_in, r_in)}"
    lens_l = ellipse_d(lx, ey, r_in + 0.3, r_in + 0.3)
    lens_r = ellipse_d(rx, ey, r_in + 0.3, r_in + 0.3)

    def glint(ex: float) -> str:
        return (
            f"{move(ex - r_in * 0.56, ey + r_in * 0.14)} "
            f"{line(ex - r_in * 0.08, ey - r_in * 0.62)} "
            f"{line(ex + r_in * 0.22, ey - r_in * 0.56)} "
            f"{line(ex - r_in * 0.26, ey + r_in * 0.22)} Z "
            f"{ellipse_d(ex + r_in * 0.36, ey + r_in * 0.38, 1.0, 0.9)}"
        )

    bx0, bx1 = lx + r_out - 1.2, rx - r_out + 1.2
    b_arch = ey + 2.8 if is_frog else ey - 5.2
    bridge_d = (
        f"{move(bx0, ey - 1.6)} {quad(cx, b_arch, bx1, ey - 1.6)} "
        f"{line(bx1, ey + 0.5)} {quad(cx, b_arch + 2.1, bx0, ey + 0.5)} Z"
    )
    # Subtle soft drop-shadow rims behind frames + optional slim endpiece hinge lugs
    sh_l = f"{ellipse_d(lx, ey + 1.5, r_out, r_out)} {ellipse_d(lx, ey + 1.5, r_in, r_in)}"
    sh_r = f"{ellipse_d(rx, ey + 1.5, r_out, r_out)} {ellipse_d(rx, ey + 1.5, r_in, r_in)}"
    prims = [
        Prim(d=sh_l, fill_rule="evenodd", fill="#2E1C28", opacity=0.14),
        Prim(d=sh_r, fill_rule="evenodd", fill="#2E1C28", opacity=0.14),
        Prim(d=lens_l, fill="#F4F8FB", opacity=0.19),
        Prim(d=lens_r, fill="#F4F8FB", opacity=0.19),
        Prim(d=glint(lx), fill=CREAM_HI, opacity=0.48),
        Prim(d=glint(rx), fill=CREAM_HI, opacity=0.48),
        Prim(d=bridge_d, grad=lin_grad(bx0, min(b_arch, ey - 2), bx1, ey + 2, hi, lo)),
        Prim(d=ring_l, fill_rule="evenodd", grad=lin_grad(lx - r_out, ey - r_out, lx + r_out, ey + r_out, hi, mid, lo)),
        Prim(d=ring_r, fill_rule="evenodd", grad=lin_grad(rx - r_out, ey - r_out, rx + r_out, ey + r_out, hi, mid, lo)),
    ]
    if not is_frog:
        # Crisp slim endpiece lugs + temple arms when skull allows
        temple_x = s.head_rx_cheek - 0.8
        if lx - r_out > cx - temple_x + 2.0:
            tl = f"{move(lx - r_out + 0.5, ey - 2.4)} {line(cx - temple_x, ey - 4.4)} {line(cx - temple_x, ey - 2.7)} {line(lx - r_out + 0.5, ey - 0.7)} Z"
            tr = f"{move(rx + r_out - 0.5, ey - 2.4)} {line(cx + temple_x, ey - 4.4)} {line(cx + temple_x, ey - 2.7)} {line(rx + r_out - 0.5, ey - 0.7)} Z"
            prims.append(Prim(d=f"{tl} {tr}", fill=lo))
        prims.append(Prim(
            d=f"{ellipse_d(lx - r_out + 0.4, ey - 1.6, 1.5, 1.5)} {ellipse_d(rx + r_out - 0.4, ey - 1.6, 1.5, 1.5)}",
            fill=hi,
        ))
    return SpeciesFit(paths=prims)


def fit_beanie_knit(s: SpeciesSpec) -> SpeciesFit:
    """#30 Knit Cuffed Beanie — chunky ribbed cuff, sculpted dome & tufted pom-pom (0 strokes, 36 fits!)."""
    cx = 128.0
    is_frog = s.species_id == "tree_frog"
    tall_ears = s.ear_style in ("fox_tall", "cat_pointed", "rabbit_tall", "corgi_wide", "fennec_giant", "shiba_tri")
    hw = 21.0 if is_frog else s.head_rx_top * (0.86 if tall_ears else (0.88 if s.species_id == "barn_owl" else 0.94))
    cuff_y = s.head_top_y + (3.0 if is_frog else (13.0 if s.species_id == "barn_owl" else 17.5))
    crown_y = s.head_top_y - (21.0 if is_frog else 24.0)

    # Soft cast shadow curving onto forehead beneath ribbed cuff
    sh_d = (
        f"{move(cx - hw + 1.5, cuff_y + 4.5)} {quad(cx, cuff_y - 2.0, cx + hw - 1.5, cuff_y + 4.5)} "
        f"{quad(cx, cuff_y + 1.2, cx - hw + 1.5, cuff_y + 4.5)} Z"
    )
    # Sculpted knit dome with top-left soft gouache highlight plane
    dome_d = (
        f"{move(cx - hw, cuff_y - 2.0)} "
        f"{cubic(cx - hw + 1.5, crown_y + 2.0, cx - hw * 0.45, crown_y - 2.0, cx, crown_y - 2.0)} "
        f"{cubic(cx + hw * 0.45, crown_y - 2.0, cx + hw - 1.5, crown_y + 2.0, cx + hw, cuff_y - 2.0)} Z"
    )
    dome_hi = (
        f"{move(cx - hw * 0.72, cuff_y - 12.0)} "
        f"{cubic(cx - hw * 0.62, crown_y + 6.0, cx - hw * 0.25, crown_y + 2.0, cx - 2.0, crown_y + 2.5)} "
        f"{cubic(cx - hw * 0.20, crown_y + 7.5, cx - hw * 0.46, crown_y + 12.0, cx - hw * 0.56, cuff_y - 12.0)} Z"
    )
    # Subtle dome knit seam channels fanning down from pom-pom
    dome_ribs = " ".join(
        f"{move(cx + hw * f0 * 0.90, cuff_y - 10.0)} "
        f"{quad(cx + hw * f0 * 0.45, crown_y + 8.0, cx + hw * f0 * 0.08, crown_y + 1.0)} "
        f"{quad(cx + hw * f0 * 0.48 + 1.6, crown_y + 8.0, cx + hw * f0 * 0.90 + 2.2, cuff_y - 10.0)} Z"
        for f0 in (-0.52, -0.18, 0.22, 0.56)
    )
    # Plush folded ribbed cuff hugging skull curvature
    cw = hw + 3.6
    ch_top = cuff_y - 10.5
    cuff_d = (
        f"{move(cx - cw, cuff_y + 4.8)} {quad(cx, cuff_y - 4.0, cx + cw, cuff_y + 4.8)} "
        f"{cubic(cx + cw + 2.0, cuff_y - 2.5, cx + cw - 0.5, ch_top + 1.0, cx + hw, ch_top)} "
        f"{quad(cx, ch_top - 6.8, cx - hw, ch_top)} "
        f"{cubic(cx - cw + 0.5, ch_top + 1.0, cx - cw - 2.0, cuff_y - 2.5, cx - cw, cuff_y + 4.8)} Z"
    )
    # Vertical knit rib relief channels (alternating trough shadows + highlight ridges — 0 strokes!)
    fracs = (-0.72, -0.48, -0.24, 0.0, 0.24, 0.48, 0.72) if not is_frog else (-0.60, -0.20, 0.20, 0.60)
    troughs_d = " ".join(
        rounded_rect_d(cx + hw * fr - 1.1, ch_top + 0.2 - 3.6 * (1.0 - fr * fr), 2.2, 11.4, 1.0)
        for fr in fracs
    )
    ridges_d = " ".join(
        rounded_rect_d(cx + hw * fr + 1.1, ch_top + 0.8 - 3.6 * (1.0 - fr * fr), 1.4, 10.0, 0.7)
        for fr in fracs[:-1]
    )
    # Subtle curved fold-shadow hugging exact cuff upper rim (0 corner overhang!)
    fold_sh = (
        f"{move(cx - hw + 0.5, ch_top + 1.0)} {quad(cx, ch_top - 8.2, cx + hw - 0.5, ch_top + 1.0)} "
        f"{quad(cx, ch_top - 4.0, cx - hw + 0.5, ch_top + 1.0)} Z"
    )
    # Cozy tufted pom-pom sitting flush on crown apex
    pr = 6.6 if is_frog else 8.8
    py = crown_y - (4.0 if is_frog else 5.8)
    pom_d = (
        f"{ellipse_d(cx, py, pr, pr * 0.88)} "
        f"{ellipse_d(cx - pr * 0.45, py - 0.8, pr * 0.46, pr * 0.44)} "
        f"{ellipse_d(cx + pr * 0.45, py - 0.6, pr * 0.45, pr * 0.43)} "
        f"{ellipse_d(cx, py - pr * 0.42, pr * 0.46, pr * 0.42)}"
    )
    return SpeciesFit(
        z_offset=4,
        paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.18),
            Prim(d=dome_d, grad=lin_grad(cx - hw, crown_y, cx + hw, cuff_y, "accent_primary:+0.28", "accent_primary", "accent_primary:-0.20")),
            Prim(d=dome_ribs, fill="accent_primary:-0.24", opacity=0.30),
            Prim(d=dome_hi, fill=CREAM_HI, opacity=0.24),
            Prim(d=fold_sh, fill="#2E1C28", opacity=0.20),
            Prim(d=cuff_d, grad=lin_grad(cx - cw, ch_top - 5.0, cx + cw, cuff_y + 5.0, "accent_secondary:+0.24", "accent_secondary", "accent_secondary:-0.18")),
            Prim(d=troughs_d, fill="accent_secondary:-0.28", opacity=0.38),
            Prim(d=ridges_d, fill=CREAM_HI, opacity=0.22),
            Prim(d=pom_d, grad=rad_grad(cx - 2.5, py - 2.8, pr * 1.15, (0.0, "accent_secondary:+0.34", 1.0), (1.0, "accent_secondary:-0.18", 1.0))),
            Prim(d=ellipse_d(cx - pr * 0.28, py - pr * 0.30, pr * 0.26, pr * 0.22), fill=CREAM_HI, opacity=0.36),
        ],
    )


def fit_beret_guava(s: SpeciesSpec) -> SpeciesFit:
    """#31 Guava Wool Beret — sculpted tilted French wool beret with cabillou stem (0 strokes, 36 fits!)."""
    if s.species_id == "red_fox":
        return red_fox_beret_fit(s, "front")
    if s.species_id == "capybara":
        return capybara_beret_fit(s, "front")
    if s.species_id == "barn_owl":
        return barn_owl_beret_fit(s, "front")
    if s.species_id == "tuxedo_cat":
        return tuxedo_cat_beret_fit(s, "front")
    if s.species_id == "cottontail_rabbit":
        return rabbit_beret_fit(s, "front")
    if s.species_id == "grizzly_bear":
        return bear_beret_fit(s, "front")
    if s.species_id == "sea_otter":
        return otter_beret_fit(s, "front")
    if s.species_id == "triceratops":
        return triceratops_beret_fit(s, "front")
    if s.species_id == "octopus":
        return octopus_beret_fit(s, "front")
    if s.species_id == "corgi":
        return corgi_beret_fit(s, "front")
    if s.species_id == "red_panda":
        return rp_beret_fit(s, "front")
    if s.species_id == "shiba_inu":
        return shiba_beret_fit(s, "front")
    if s.species_id == "emperor_penguin":
        return penguin_beret_fit(s, "front")
    if s.species_id == "alpaca":
        return alpaca_beret_fit(s, "front")
    if s.species_id == "hedgehog":
        return hedgehog_beret_fit(s, "front")
    if s.species_id == "raven":
        return raven_beret_fit(s, "front")
    if s.species_id == "t_rex":
        return trex_beret_fit(s, "front")
    if s.species_id == "narwhal":
        return narwhal_beret_fit(s, "front")
    if s.species_id == "tanuki":
        return tanuki_beret_fit(s, "front")
    if s.species_id == "koala":
        return koala_beret_fit(s, "front")
    if s.species_id == "snow_leopard":
        return snow_leopard_beret_fit(s, "front")
    if s.species_id == "fennec_fox":
        return fennec_beret_fit(s, "front")
    if s.species_id == "tree_frog":
        return frog_beret_fit(s, "front")
    if s.species_id == "stegosaurus":
        return stego_beret_fit(s, "front")
    if s.species_id == "sea_turtle":
        return turtle_beret_fit(s, "front")
    if s.species_id == "highland_cow":
        return hcow_beret_fit(s, "front")
    if s.species_id == "axolotl":
        return axolotl_beret_fit(s, "front")
    if s.species_id == "blue_whale":
        return bw_beret_fit(s, "front")
    if s.species_id == "brachiosaurus":
        return br_beret_fit(s, "front")
    if s.species_id == "raccoon":
        return rc_beret_fit(s, "front")
    if s.species_id == "atlantic_puffin":
        return pf_beret_fit(s, "front")
    if s.species_id == "ankylosaurus":
        return ak_beret_fit(s, "front")
    if s.species_id == "parasaurolophus":
        return ps_beret_fit(s, "front")
    if s.species_id == "flamingo":
        return fl_beret_fit(s, "front")
    if s.species_id == "kingfisher":
        return kf_beret_fit(s, "front")
    if s.species_id == "pangolin":
        return pg_beret_fit(s, "front")
    cx = 128.0
    is_frog = s.species_id == "tree_frog"
    tall_ears = s.ear_style in ("fox_tall", "rabbit_tall", "fennec_giant")
    hw = 22.0 if is_frog else s.head_rx_top * (0.78 if tall_ears else 0.90)
    by = s.head_top_y + (2.0 if is_frog else (10.5 if s.species_id == "barn_owl" else 11.5))

    # Soft headband cast shadow onto forehead
    sh_d = (
        f"{move(cx - hw + 2.0, by + 5.2)} {quad(cx, by - 2.0, cx + hw - 2.0, by + 3.2)} "
        f"{quad(cx, by + 0.6, cx - hw + 2.0, by + 5.2)} Z"
    )
    # Iconic jaunty French beret dome tilting right-up
    dome_d = (
        f"{move(cx - hw, by + 2.0)} "
        f"{cubic(cx - hw - 7.5, by - 24.5, cx + 12.0, by - 32.0, cx + hw + 6.5, by - 10.5)} "
        f"{cubic(cx + hw + 11.0, by - 2.0, cx + hw + 0.5, by + 4.5, cx + hw - 4.0, by + 2.0)} "
        f"{quad(cx, by - 6.2, cx - hw, by + 2.0)} Z"
    )
    # Underside curved wool rim crease shadow
    rim_sh = (
        f"{move(cx - hw + 2.5, by + 0.8)} {quad(cx, by - 8.5, cx + hw - 3.5, by + 0.8)} "
        f"{quad(cx, by - 4.2, cx - hw + 2.5, by + 0.8)} Z"
    )
    # Sunlit top-left felt wool highlight crescent + soft draped right fold shadow
    hi_d = (
        f"{move(cx - hw * 0.72, by - 10.5)} "
        f"{cubic(cx - hw * 0.40, by - 24.0, cx + hw * 0.22, by - 26.0, cx + hw * 0.56, by - 17.5)} "
        f"{cubic(cx + hw * 0.16, by - 19.2, cx - hw * 0.34, by - 17.0, cx - hw * 0.52, by - 8.5)} Z"
    )
    fold_d = (
        f"{move(cx + hw * 0.24, by - 9.5)} "
        f"{cubic(cx + hw * 0.58, by - 10.5, cx + hw * 0.88, by - 6.5, cx + hw + 5.0, by - 4.0)} "
        f"{cubic(cx + hw * 0.90, by + 1.5, cx + hw * 0.50, by + 1.5, cx + hw * 0.24, by - 9.5)} Z"
    )
    # Sculpted curved cabillou stem on top with rounded tip (filled ribbon — 0 strokes!)
    stem_d = (
        f"{move(cx + 2.2, by - 22.0)} {quad(cx + 7.5, by - 30.8, cx + 13.8, by - 28.4)} "
        f"{cubic(cx + 15.2, by - 27.8, cx + 14.4, by - 25.4, cx + 12.6, by - 25.8)} "
        f"{quad(cx + 8.4, by - 27.4, cx + 5.6, by - 21.6)} Z"
    )
    # Subtle inner tucked felt headband edge hugging skull curvature
    band_d = (
        f"{move(cx - hw + 1.0, by + 2.4)} {quad(cx, by - 5.2, cx + hw - 3.0, by + 2.4)} "
        f"{quad(cx, by - 2.2, cx - hw + 1.0, by + 2.4)} Z"
    )
    return SpeciesFit(
        z_offset=4,
        paths=[
            Prim(d=sh_d, fill="#2E1C28", opacity=0.18),
            Prim(d=dome_d, grad=lin_grad(cx - hw, by - 29.0, cx + hw, by + 4.0, "accent_primary:+0.32", "accent_primary", "accent_primary:-0.22")),
            Prim(d=fold_d, fill="accent_primary:-0.28", opacity=0.30),
            Prim(d=rim_sh, fill="accent_primary:-0.30", opacity=0.40),
            Prim(d=band_d, fill="accent_primary:-0.34", opacity=0.38),
            Prim(d=hi_d, fill=CREAM_HI, opacity=0.32),
            Prim(d=stem_d, grad=lin_grad(cx + 2, by - 29, cx + 14, by - 22, "accent_primary:-0.08", "accent_primary:-0.34")),
            Prim(d=ellipse_d(cx + 3.8, by - 21.8, 3.0, 1.4), fill="accent_primary:-0.32", opacity=0.52),
        ],
    )


def fit_scarf_knit(s: SpeciesSpec) -> SpeciesFit:
    """#32 Ribbed Knit Scarf — layered neck wrap, draped striped tail & tassels (0 strokes, 36 fits!)."""
    cx = 128.0
    ny = s.neck_y + 1.0
    nw = s.neck_hw + (10.0 if s.species_id in ("atlantic_puffin", "octopus") else 11.0)
    # Soft cast shadow beneath collar ring onto chest
    collar_sh = (
        f"{move(cx - nw * 0.90, ny + 18.0)} {quad(cx, ny + 29.0, cx + nw * 0.90, ny + 18.0)} "
        f"{quad(cx, ny + 21.5, cx - nw * 0.90, ny + 18.0)} Z"
    )
    # Draped hanging tail on viewer's right chest + subtle soft drop shadow
    t_x0, t_x1 = cx + nw * 0.04, cx + nw * 0.48
    def tail_shape(dx: float = 0.0, dy: float = 0.0) -> str:
        return (
            f"{move(t_x0 + dx, ny + 10.0 + dy)} "
            f"{cubic(cx + nw * 0.14 + dx, ny + 26.0 + dy, cx + nw * 0.18 + dx, ny + 41.0 + dy, cx + nw * 0.10 + dx, ny + 55.0 + dy)} "
            f"{line(cx + nw * 0.50 + dx, ny + 54.0 + dy)} "
            f"{cubic(cx + nw * 0.58 + dx, ny + 41.0 + dy, cx + nw * 0.50 + dx, ny + 25.0 + dy, t_x1 - 2.0 + dx, ny + 9.0 + dy)} Z"
        )
    # Heritage twin woven stripes near hem + subtle vertical knit rib relief on tail
    stripe_d = (
        f"{move(cx + nw * 0.13, ny + 42.2)} {line(cx + nw * 0.52, ny + 41.2)} "
        f"{line(cx + nw * 0.51, ny + 45.8)} {line(cx + nw * 0.12, ny + 46.8)} Z "
        f"{move(cx + nw * 0.14, ny + 37.0)} {line(cx + nw * 0.52, ny + 36.0)} "
        f"{line(cx + nw * 0.52, ny + 38.6)} {line(cx + nw * 0.13, ny + 39.6)} Z"
    )
    tail_hi = (
        f"{move(cx + nw * 0.18, ny + 16.0)} {line(cx + nw * 0.25, ny + 16.0)} "
        f"{quad(cx + nw * 0.29, ny + 32.0, cx + nw * 0.22, ny + 52.0)} "
        f"{line(cx + nw * 0.16, ny + 52.0)} {quad(cx + nw * 0.22, ny + 32.0, cx + nw * 0.18, ny + 16.0)} Z"
    )
    # 5 sculpted filled fringe tassels dangling beneath hem (0 strokes!)
    tassels_d = " ".join(
        f"{move(cx + nw * (0.11 + i * 0.088) - 1.0, ny + 53.6)} "
        f"{line(cx + nw * (0.11 + i * 0.088) + 1.1, ny + 53.4)} "
        f"{line(cx + nw * (0.095 + i * 0.088) + 1.1, ny + 62.0)} "
        f"{line(cx + nw * (0.095 + i * 0.088) - 1.0, ny + 62.2)} Z"
        for i in range(5)
    )
    # Chunky wrapped knit neck collar hugging skull base + layered diagonal fold troughs
    ring_d = (
        f"{move(cx - nw, ny)} "
        f"{cubic(cx - nw - 3.0, ny + 14.0, cx - 14.0, ny + 22.5, cx, ny + 22.5)} "
        f"{cubic(cx + 14.0, ny + 22.5, cx + nw + 3.0, ny + 14.0, cx + nw, ny)} "
        f"{quad(cx, ny + 7.5, cx - nw, ny)} Z"
    )
    ribs_d = " ".join(
        f"{move(cx + ox - 1.2, ny + 7.6)} {quad(cx + ox + 1.5, ny + 13.4, cx + ox - 2.4, ny + 19.4)} "
        f"{line(cx + ox - 0.1, ny + 19.8)} {quad(cx + ox + 3.8, ny + 13.4, cx + ox + 1.1, ny + 7.6)} Z"
        for ox in (-nw * 0.62, -nw * 0.30, nw * 0.04, nw * 0.36, nw * 0.64)
    )
    chin_fold = (
        f"{move(cx - nw + 1.5, ny + 1.6)} {quad(cx, ny + 8.5, cx + nw - 1.5, ny + 1.6)} "
        f"{quad(cx, ny + 12.2, cx - nw + 1.5, ny + 1.6)} Z"
    )
    ring_hi = (
        f"{move(cx - nw * 0.78, ny + 6.4)} {quad(cx - nw * 0.25, ny + 11.4, cx + nw * 0.22, ny + 10.8)} "
        f"{quad(cx - nw * 0.25, ny + 13.8, cx - nw * 0.74, ny + 9.4)} Z"
    )
    return SpeciesFit(paths=[
        Prim(d=collar_sh, fill="#2E1C28", opacity=0.16),
        Prim(d=tail_shape(2.2, 2.8), fill="#2E1C28", opacity=0.16),
        Prim(d=tassels_d, fill="accent_secondary"),
        Prim(d=tail_shape(), grad=lin_grad(t_x0, ny + 8.0, t_x1, ny + 55.0, "accent_primary:+0.20", "accent_primary", "accent_primary:-0.22")),
        Prim(d=stripe_d, fill="accent_secondary"),
        Prim(d=tail_hi, fill=CREAM_HI, opacity=0.18),
        Prim(d=ring_d, grad=lin_grad(cx - nw, ny, cx + nw, ny + 22.0, "accent_primary:+0.26", "accent_primary", "accent_primary:-0.20")),
        Prim(d=chin_fold, fill="#2E1C28", opacity=0.14),
        Prim(d=ribs_d, fill="accent_primary:-0.30", opacity=0.34),
        Prim(d=ring_hi, fill=CREAM_HI, opacity=0.22),
    ])


def canvas_shoe_front(cx: float, sole_y: float, rx: float, h: float, bone_id: str, dim: bool = False) -> list[Prim]:
    """Lineless v6.1 vulcanized canvas low-top sneaker with rubber toe cap & foxing stripe (0 strokes!)."""
    up_hi = "accent_primary:+0.16" if dim else "accent_primary:+0.26"
    up_mid = "accent_primary:-0.06" if dim else "accent_primary"
    up_lo = "accent_primary:-0.26" if dim else "accent_primary:-0.18"
    fox_hi, fox_lo = ("#F2E9DB", "#D4C6B2") if dim else ("#FFFBF3", "#E3D6C3")
    cap_hi, cap_lo = ("#EDE4D6", "#D2C3AF") if dim else ("#FFFFFF", "#E6D9C7")
    waffle = "#3D2B36" if dim else "#4D3744"
    stripe = "accent_primary:-0.34"
    lace = "#F5ECE0" if dim else "#FFFDF8"
    y_fox = sole_y - 4.8
    y_bot = sole_y - 1.4
    y_top = sole_y - h
    # Bottom dark waffle tread + cream vulcanized rubber foxing band + curved racing stripe
    tread_d = rounded_rect_d(cx - rx - 0.8, y_bot, (rx + 0.8) * 2.0, 2.2, 1.0)
    fox_d = rounded_rect_d(cx - rx - 1.0, y_fox, (rx + 1.0) * 2.0, 3.8, 1.6)
    stripe_d = (
        f"{move(cx - rx - 0.6, y_fox + 1.1)} {quad(cx, y_fox + 1.9, cx + rx + 0.6, y_fox + 1.1)} "
        f"{line(cx + rx + 0.6, y_fox + 2.3)} {quad(cx, y_fox + 3.1, cx - rx - 0.6, y_fox + 2.3)} Z"
    )
    # Sculpted rounded canvas upper + soft darker tongue peek at ankle collar
    tongue_d = rounded_rect_d(cx - rx * 0.34, y_top - 2.2, rx * 0.68, 5.0, 2.0)
    up_d = (
        f"{move(cx - rx, y_fox + 0.5)} "
        f"{cubic(cx - rx - 0.6, sole_y - h * 0.72, cx - rx * 0.68, y_top, cx, y_top)} "
        f"{cubic(cx + rx * 0.68, y_top, cx + rx + 0.6, sole_y - h * 0.72, cx + rx, y_fox + 0.5)} Z"
    )
    # Recessed lace throat placket + 3 crisp cotton lace bars + silver metal eyelet dots
    throat_d = (
        f"{move(cx - rx * 0.38, y_top + 0.6)} {line(cx + rx * 0.38, y_top + 0.6)} "
        f"{line(cx + rx * 0.44, y_fox - 4.0)} {line(cx - rx * 0.44, y_fox - 4.0)} Z"
    )
    laces_d = " ".join(
        rounded_rect_d(cx - rx * (0.33 + i * 0.03), y_top + 1.3 + i * 1.95, rx * (0.66 + i * 0.06), 1.4, 0.7)
        for i in range(3)
    )
    eyelets_d = " ".join(
        ellipse_d(cx + side * rx * (0.38 + i * 0.025), y_top + 2.0 + i * 1.95, 0.78, 0.78)
        for side in (-1, 1)
        for i in range(3)
    )
    # Iconic glossy ivory rubber toe cap curving above foxing rim + tiny sheen arc
    cap_d = (
        f"{move(cx - rx * 0.74, y_fox + 0.4)} "
        f"{cubic(cx - rx * 0.62, y_fox - 5.0, cx + rx * 0.62, y_fox - 5.0, cx + rx * 0.74, y_fox + 0.4)} Z"
    )
    cap_hi_d = (
        f"{move(cx - rx * 0.54, y_fox - 1.1)} "
        f"{quad(cx - rx * 0.16, y_fox - 4.0, cx + rx * 0.24, y_fox - 3.1)} "
        f"{quad(cx - rx * 0.16, y_fox - 2.2, cx - rx * 0.48, y_fox - 0.5)} Z"
    )
    return [
        Prim(d=tread_d, fill=waffle, bone_id=bone_id),
        Prim(d=fox_d, grad=lin_grad(cx - rx, y_fox, cx + rx, sole_y, fox_hi, fox_lo), bone_id=bone_id),
        Prim(d=stripe_d, fill=stripe, opacity=0.78, bone_id=bone_id),
        Prim(d=tongue_d, fill=up_lo, bone_id=bone_id),
        Prim(d=up_d, grad=lin_grad(cx - rx, y_top, cx + rx, y_fox, up_hi, up_mid, up_lo), bone_id=bone_id),
        Prim(d=throat_d, fill="accent_primary:-0.30", opacity=0.45, bone_id=bone_id),
        Prim(d=eyelets_d, fill="#E6E0D6", bone_id=bone_id),
        Prim(d=laces_d, fill=lace, bone_id=bone_id),
        Prim(d=cap_d, grad=lin_grad(cx - rx * 0.7, y_fox - 5.0, cx + rx * 0.7, y_fox, cap_hi, cap_lo), bone_id=bone_id),
        Prim(d=cap_hi_d, fill="#FFFFFF", opacity=0.65, bone_id=bone_id),
    ]


def fit_sneakers_canvas(s: SpeciesSpec) -> SpeciesFit:
    """#33 Canvas Sneakers — classic vulcanized low-tops with rubber toe cap & foxing stripe (0 strokes, 36 fits!)."""
    if s.species_id in ("emperor_penguin", "tree_frog"):
        return SpeciesFit(hidden=True)
    cx = 128.0
    is_v4 = s.species_id in V4_IDS
    dx = s.leg_dx + (0.5 if is_v4 else 1.5)
    rx = max(13.6, min(16.4, s.foot_rx * 0.92))
    h = 15.2 if is_v4 else 14.6
    if s.species_id in ("atlantic_puffin", "flamingo", "kingfisher"):
        rx = max(14.5, rx)
    elif s.species_id == "octopus":
        rx, h = 14.2, 15.4
    b_l = "leg_l" if is_v4 else "foot_l"
    b_r = "leg_r" if is_v4 else "foot_r"
    return SpeciesFit(paths=[
        *canvas_shoe_front(cx - dx, 318.0, rx, h, b_l, dim=True),
        *canvas_shoe_front(cx + dx, 318.0, rx, h, b_r, dim=False),
    ])


def build_wave5_overrides() -> dict[str, PartDef]:
    """Return upgraded v6.1 lineless gouache PartDefs keyed by part_id."""
    specs = [
        ("glasses_round", "Round Brass Glasses", "glasses", "glasses", (128, 114), fit_glasses_round, []),
        ("beanie_knit", "Knit Cuffed Beanie", "headwear", "headwear", (128, 72), fit_beanie_knit, ["crop_top_hair"]),
        ("beret_guava", "Guava Wool Beret", "headwear", "headwear", (128, 72), fit_beret_guava, ["crop_top_hair"]),
        ("scarf_knit", "Ribbed Knit Scarf", "scarf", "scarf", (128, 158), fit_scarf_knit, []),
        ("sneakers_canvas", "Canvas Sneakers", "shoes", "foot_l", (128, 310), fit_sneakers_canvas, []),
    ]
    out: dict[str, PartDef] = {}
    for pid, name, slot, bone, anchor, fn, masks in specs:
        fits = {s.species_id: fn(s) for s in ALL_SPECIES}
        if pid == "glasses_round":
            fits = expand_glasses_angle_fits(pid, fits)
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
