"""Wave 5 (#29..#38) — Legacy v3 default wardrobe upgraded to v6.1 lineless gouache & 36/36 species fits."""

from __future__ import annotations

from ..geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d
from ..schema import CREAM_HI, PartDef, Prim, SpeciesFit, lin_grad, rad_grad
from ..species_registry import SpeciesSpec
from .helpers import ALL_SPECIES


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


def build_wave5_overrides() -> dict[str, PartDef]:
    """Return upgraded v6.1 lineless gouache PartDefs keyed by part_id."""
    specs = [
        ("glasses_round", "Round Brass Glasses", "glasses", "glasses", (128, 114), fit_glasses_round, []),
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
