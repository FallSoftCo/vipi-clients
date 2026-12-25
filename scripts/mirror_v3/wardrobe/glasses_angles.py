"""Mathematically locked per-angle eye coordinates & 0-stroke EVENODD glasses builders.

Uses the exact rendered pupil centers for ALL 36 Mirror species across:
- three_quarter_right (automatically mirrored horizontally for three_quarter_left!)
- profile_right
- back (hidden=True so glasses never render on the back of the head!)
"""

from __future__ import annotations

from ..geometry import cubic, ellipse_d, line, move, quad
from ..schema import CREAM_HI, Prim, SpeciesFit, lin_grad
from ..species_registry import SpeciesSpec
from .helpers import ALL_SPECIES

# Verified 0.1px exact eye centers from rendered core-pack-v3.json:
# species_id -> (q_near_x, q_far_x, q_y, p_x, p_y)
ANGLE_EYES: dict[str, tuple[float, float, float, float, float]] = {
    "alpaca": (127.0, 150.0, 108.0, 143.0, 108.0),
    "ankylosaurus": (126.0, 150.0, 118.0, 140.0, 118.0),
    "atlantic_puffin": (127.0, 150.0, 108.0, 142.0, 108.0),
    "axolotl": (126.0, 154.0, 116.0, 144.0, 116.0),
    "barn_owl": (124.0, 152.0, 114.0, 144.0, 114.0),
    "blue_whale": (124.0, 150.0, 116.0, 134.0, 116.0),
    "brachiosaurus": (127.0, 150.0, 108.0, 142.0, 108.0),
    "capybara": (124.0, 152.0, 112.0, 142.0, 112.0),
    "corgi": (124.0, 152.0, 122.0, 144.0, 122.0),
    "cottontail_rabbit": (124.0, 152.0, 120.0, 144.0, 120.0),
    "emperor_penguin": (124.0, 152.0, 110.0, 144.0, 110.0),
    "fennec_fox": (124.0, 152.0, 120.0, 144.0, 120.0),
    "flamingo": (127.0, 148.0, 108.0, 140.0, 108.0),
    "grizzly_bear": (124.0, 152.0, 114.0, 144.0, 114.0),
    "hedgehog": (124.0, 152.0, 117.0, 144.0, 117.0),
    "highland_cow": (126.0, 150.0, 116.0, 142.0, 116.0),
    "kingfisher": (127.0, 148.0, 108.0, 140.0, 108.0),
    "koala": (124.0, 152.0, 114.0, 144.0, 114.0),
    "narwhal": (126.0, 154.0, 116.0, 144.0, 116.0),
    "octopus": (126.0, 152.0, 120.0, 144.0, 120.0),
    "pangolin": (126.0, 150.0, 114.0, 142.0, 114.0),
    "parasaurolophus": (127.0, 150.0, 108.0, 142.0, 108.0),
    "raccoon": (126.0, 150.0, 114.0, 146.0, 114.0),
    "raven": (124.0, 152.0, 108.0, 144.0, 108.0),
    "red_fox": (124.0, 152.0, 117.0, 144.0, 117.0),
    "red_panda": (124.0, 152.0, 116.0, 144.0, 116.0),
    "sea_otter": (124.0, 152.0, 114.0, 144.0, 114.0),
    "sea_turtle": (127.0, 150.0, 112.0, 142.0, 112.0),
    "shiba_inu": (124.0, 152.0, 115.0, 144.0, 115.0),
    "snow_leopard": (124.0, 152.0, 115.0, 144.0, 115.0),
    "stegosaurus": (127.0, 146.0, 114.0, 138.0, 114.0),
    "t_rex": (130.0, 156.0, 101.0, 146.0, 101.0),
    "tanuki": (124.0, 152.0, 115.0, 144.0, 115.0),
    "tree_frog": (122.0, 150.0, 92.0, 144.0, 92.0),
    "triceratops": (126.0, 150.0, 110.0, 142.0, 110.0),
    "tuxedo_cat": (124.0, 152.0, 115.0, 144.0, 115.0),
}


def _round_palette(sid: str) -> tuple[str, str, str]:
    if sid in ("raven", "tuxedo_cat", "black_bear", "penguin", "atlantic_puffin"):
        return "#F2D99E", "#CC9E56", "#876228"
    return "#BD8E5E", "#6B4539", "#382126"


def _glint_oval(ex: float, ey: float, rx_in: float, ry_in: float) -> str:
    return (
        f"{move(ex - rx_in * 0.54, ey + ry_in * 0.14)} "
        f"{line(ex - rx_in * 0.08, ey - ry_in * 0.60)} "
        f"{line(ex + rx_in * 0.22, ey - ry_in * 0.52)} "
        f"{line(ex - rx_in * 0.24, ey + ry_in * 0.22)} Z"
    )


def build_round_3q_prims(s: SpeciesSpec, near_ex: float, far_ex: float, ey: float) -> list[Prim]:
    """Crisp 0-stroke EVENODD round glasses tightly centered on exact 3/4 R eye centers."""
    sid = s.species_id
    is_frog = sid == "tree_frog"
    hi, mid, lo = _round_palette(sid)
    sep = far_ex - near_ex
    r_near = min(11.4 if is_frog else max(10.6, min(12.8, 11.4 * s.eye_scale)), sep * 0.44)
    r_far = r_near * 0.94
    rx_far = r_far * 0.76
    rim_w = 2.0
    # Guarantee a visible bridge gap between near and far outer rims even on narrow heads
    if (far_ex - rx_far) - (near_ex + r_near) < 2.2:
        r_near = max(8.8, sep * 0.36)
        r_far = r_near * 0.92
        rx_far = r_far * 0.76

    r_ni = r_near - rim_w
    rx_fi = rx_far - rim_w * 0.85
    ry_fi = r_far - rim_w
    ring_n = f"{ellipse_d(near_ex, ey, r_near, r_near)} {ellipse_d(near_ex, ey, r_ni, r_ni)}"
    ring_f = f"{ellipse_d(far_ex, ey, rx_far, r_far)} {ellipse_d(far_ex, ey, rx_fi, ry_fi)}"
    bx0, bx1 = near_ex + r_near - 0.8, far_ex - rx_far + 0.8
    b_mid_x = (bx0 + bx1) * 0.5
    b_arch = ey + 1.8 if is_frog else ey - 4.4
    bridge_d = (
        f"{move(bx0, ey - 1.3)} {quad(b_mid_x, b_arch, bx1, ey - 1.3)} "
        f"{line(bx1, ey + 0.7)} {quad(b_mid_x, b_arch + 2.0, bx0, ey + 0.7)} Z"
    )
    if is_frog:
        t_end_x = near_ex - r_near - 3.0
        temple_d = (
            f"{move(near_ex - r_near + 0.8, ey - 1.0)} {quad(t_end_x - 1.5, ey + 5.0, t_end_x + 2.0, ey + 13.5)} "
            f"{line(t_end_x + 3.6, ey + 12.8)} {quad(t_end_x + 0.5, ey + 5.2, near_ex - r_near + 0.8, ey + 0.9)} Z"
        )
    else:
        t_end_x = near_ex - r_near - min(28.0, s.head_rx_cheek * 0.62)
        t_end_y = ey - 3.6
        temple_d = (
            f"{move(near_ex - r_near + 0.8, ey - 2.0)} {line(t_end_x, t_end_y - 0.8)} "
            f"{line(t_end_x, t_end_y + 1.0)} {line(near_ex - r_near + 0.8, ey - 0.1)} Z"
        )
    return [
        Prim(d=ellipse_d(near_ex, ey, r_ni + 0.2, r_ni + 0.2), fill="#F4F8FB", opacity=0.20),
        Prim(d=ellipse_d(far_ex, ey, rx_fi + 0.2, ry_fi + 0.2), fill="#F4F8FB", opacity=0.20),
        Prim(d=_glint_oval(near_ex, ey, r_ni, r_ni), fill=CREAM_HI, opacity=0.46),
        Prim(d=_glint_oval(far_ex, ey, rx_fi, ry_fi), fill=CREAM_HI, opacity=0.40),
        Prim(d=temple_d, fill=lo),
        Prim(d=bridge_d, grad=lin_grad(bx0, min(b_arch, ey - 2), bx1, ey + 2, hi, lo)),
        Prim(d=ring_n, fill_rule="evenodd", grad=lin_grad(near_ex - r_near, ey - r_near, near_ex + r_near, ey + r_near, hi, mid, lo)),
        Prim(d=ring_f, fill_rule="evenodd", grad=lin_grad(far_ex - rx_far, ey - r_far, far_ex + rx_far, ey + r_far, hi, mid, lo)),
    ]


def build_round_profile_prims(s: SpeciesSpec, px: float, py: float) -> list[Prim]:
    """Crisp 0-stroke EVENODD single side-profile round lens centered on exact profile eye."""
    sid = s.species_id
    hi, mid, lo = _round_palette(sid)
    ry = 11.2 if sid == "tree_frog" else max(10.0, min(12.4, 11.2 * s.eye_scale))
    rx = ry * 0.56
    rim_w = 2.0
    rx_i = rx - rim_w * 0.85
    ry_i = ry - rim_w
    ring = f"{ellipse_d(px, py, rx, ry)} {ellipse_d(px, py, rx_i, ry_i)}"
    if sid == "tree_frog":
        t_end_x = px - rx - 3.0
        temple_d = (
            f"{move(px - rx + 0.8, py - 1.0)} {quad(t_end_x - 1.5, py + 5.0, t_end_x + 2.0, py + 13.5)} "
            f"{line(t_end_x + 3.6, py + 12.8)} {quad(t_end_x + 0.5, py + 5.2, px - rx + 0.8, py + 0.9)} Z"
        )
    else:
        t_end_x = max(92.0, px - rx - min(28.0, s.head_rx_cheek * 0.64))
        temple_d = (
            f"{move(px - rx + 0.8, py - 2.0)} {line(t_end_x, py - 4.4)} "
            f"{line(t_end_x, py - 2.6)} {line(px - rx + 0.8, py - 0.2)} Z"
        )
    return [
        Prim(d=ellipse_d(px, py, rx_i + 0.2, ry_i + 0.2), fill="#F4F8FB", opacity=0.20),
        Prim(d=_glint_oval(px, py, rx_i, ry_i), fill=CREAM_HI, opacity=0.44),
        Prim(d=temple_d, fill=lo),
        Prim(d=ring, fill_rule="evenodd", grad=lin_grad(px - rx, py - ry, px + rx, py + ry, hi, mid, lo)),
        Prim(d=ellipse_d(px - rx + 0.3, py - 1.1, 1.4, 1.4), fill=hi),
    ]


def _cateye_lens_3q(ex: float, ey: float, rw: float, rh: float, wing: float, side: int) -> tuple[str, str, str, tuple[float, float]]:
    # side=+1 upsweeps right (far lens), side=-1 upsweeps left (near lens toward temple!)
    outer = (
        f"{move(ex - side * rw * 0.96, ey - 1.2)} "
        f"{cubic(ex - side * rw * 0.35, ey - rh - 1.4, ex + side * rw * 0.62, ey - rh - 1.8, ex + side * (rw + wing), ey - rh * 0.92)} "
        f"{cubic(ex + side * (rw + wing * 0.45), ey + 1.8, ex + side * rw * 0.85, ey + rh + 1.4, ex + side * 1.0, ey + rh + 1.2)} "
        f"{cubic(ex - side * rw * 0.85, ey + rh + 1.2, ex - side * rw * 0.96, ey + 3.8, ex - side * rw * 0.96, ey - 1.2)} Z"
    )
    ri_w = rw - 2.3
    ri_h = rh - 2.1
    inner = (
        f"{move(ex - side * ri_w * 0.94, ey - 0.5)} "
        f"{cubic(ex - side * ri_w * 0.35, ey - ri_h - 0.2, ex + side * ri_w * 0.65, ey - ri_h - 0.4, ex + side * (ri_w + wing * 0.28), ey - ri_h * 0.40)} "
        f"{cubic(ex + side * (ri_w + wing * 0.15), ey + 2.4, ex + side * ri_w * 0.72, ey + ri_h + 0.4, ex, ey + ri_h + 0.4)} "
        f"{cubic(ex - side * ri_w * 0.75, ey + ri_h + 0.4, ex - side * ri_w * 0.94, ey + 3.2, ex - side * ri_w * 0.94, ey - 0.5)} Z"
    )
    return outer + " " + inner, inner, _glint_oval(ex, ey, ri_w, ri_h), (ex + side * (rw + wing * 0.28), ey - rh * 0.64)


def build_cateye_3q_prims(s: SpeciesSpec, near_ex: float, far_ex: float, ey: float) -> list[Prim]:
    """Burgundy acetate cat-eye frames tightly centered on exact 3/4 R eye centers."""
    hi, mid, lo, gold = "#A64A64", "#742942", "#4B172B", "#F2CA74"
    sep = far_ex - near_ex
    rw_n = min(max(10.6, min(12.6, 11.2 * s.eye_scale)), sep * 0.42)
    rw_f = rw_n * 0.76
    rh = max(8.8, min(10.8, 9.6 * s.eye_scale))
    fl, il, gl, rl = _cateye_lens_3q(near_ex, ey, rw_n, rh, 4.8, -1)
    fr, ir, gr, rr = _cateye_lens_3q(far_ex, ey, rw_f, rh * 0.96, 3.0, 1)
    bx0, bx1 = near_ex + rw_n - 1.0, far_ex - rw_f + 1.0
    b_mid_x = (bx0 + bx1) * 0.5
    b_top = ey - (3.4 if s.species_id == "tree_frog" else 4.8)
    bridge_d = f"{move(bx0, ey - 1.4)} {quad(b_mid_x, b_top, bx1, ey - 1.4)} {line(bx1, ey + 0.9)} {quad(b_mid_x, b_top + 2.4, bx0, ey + 0.9)} Z"
    if s.species_id == "tree_frog":
        t_end_x = near_ex - rw_n - 3.0
        temple_d = (
            f"{move(near_ex - rw_n - 0.8, ey - 1.6)} {quad(t_end_x - 1.5, ey + 5.0, t_end_x + 2.0, ey + 13.5)} "
            f"{line(t_end_x + 3.6, ey + 12.8)} {quad(t_end_x + 0.5, ey + 5.2, near_ex - rw_n - 0.8, ey + 0.4)} Z"
        )
    else:
        t_end_x = near_ex - rw_n - min(28.0, s.head_rx_cheek * 0.60)
        temple_d = f"{move(near_ex - rw_n - 1.0, ey - 2.6)} {line(t_end_x, ey - 4.4)} {line(t_end_x, ey - 2.4)} {line(near_ex - rw_n - 1.0, ey - 0.5)} Z"
    return [
        Prim(d=il, fill="#EAF2F8", opacity=0.22),
        Prim(d=ir, fill="#EAF2F8", opacity=0.22),
        Prim(d=gl, fill="#FFFFFF", opacity=0.44),
        Prim(d=gr, fill="#FFFFFF", opacity=0.38),
        Prim(d=temple_d, fill=lo),
        Prim(d=bridge_d, grad=lin_grad(bx0, b_top, bx1, ey + 2, hi, lo)),
        Prim(d=fl, fill_rule="evenodd", grad=lin_grad(near_ex - rw_n, ey - rh, near_ex + rw_n, ey + rh, hi, mid, lo)),
        Prim(d=fr, fill_rule="evenodd", grad=lin_grad(far_ex - rw_f, ey - rh, far_ex + rw_f, ey + rh, hi, mid, lo)),
        Prim(d=f"{ellipse_d(rl[0], rl[1], 1.4, 1.4)} {ellipse_d(rr[0], rr[1], 1.2, 1.2)}", fill=gold),
    ]


def build_cateye_profile_prims(s: SpeciesSpec, px: float, py: float) -> list[Prim]:
    """Side-profile burgundy acetate cat-eye lens centered on exact profile eye."""
    hi, mid, lo, gold = "#A64A64", "#742942", "#4B172B", "#F2CA74"
    rh = max(9.0, min(11.0, 9.8 * s.eye_scale))
    rw = rh * 0.60
    fl, il, gl, rl = _cateye_lens_3q(px, py, rw, rh, 3.6, -1)
    if s.species_id == "tree_frog":
        t_end_x = px - rw - 3.0
        temple_d = (
            f"{move(px - rw - 0.6, py - 1.4)} {quad(t_end_x - 1.5, py + 5.0, t_end_x + 2.0, py + 13.5)} "
            f"{line(t_end_x + 3.6, py + 12.8)} {quad(t_end_x + 0.5, py + 5.2, px - rw - 0.6, py + 0.5)} Z"
        )
    else:
        t_end_x = max(92.0, px - rw - min(28.0, s.head_rx_cheek * 0.64))
        temple_d = f"{move(px - rw - 0.8, py - 2.4)} {line(t_end_x, py - 4.4)} {line(t_end_x, py - 2.4)} {line(px - rw - 0.8, py - 0.4)} Z"
    return [
        Prim(d=il, fill="#EAF2F8", opacity=0.22),
        Prim(d=gl, fill="#FFFFFF", opacity=0.44),
        Prim(d=temple_d, fill=lo),
        Prim(d=fl, fill_rule="evenodd", grad=lin_grad(px - rw, py - rh, px + rw, py + rh, hi, mid, lo)),
        Prim(d=ellipse_d(rl[0], rl[1], 1.3, 1.3), fill=gold),
    ]


def expand_glasses_angle_fits(pid: str, base_fits: dict[str, SpeciesFit]) -> dict[str, SpeciesFit]:
    """Attach @three_quarter_right, @profile_right, and @back(hidden=True) fits for all 36 species."""
    out = dict(base_fits)
    is_cat = pid == "cat_eye_glasses"
    for s in ALL_SPECIES:
        sid = s.species_id
        qx_n, qx_f, qy, px, py = ANGLE_EYES[sid]
        out[f"{sid}@three_quarter_right"] = SpeciesFit(
            paths=build_cateye_3q_prims(s, qx_n, qx_f, qy) if is_cat else build_round_3q_prims(s, qx_n, qx_f, qy),
        )
        out[f"{sid}@profile_right"] = SpeciesFit(
            paths=build_cateye_profile_prims(s, px, py) if is_cat else build_round_profile_prims(s, px, py),
        )
        out[f"{sid}@back"] = SpeciesFit(hidden=True)
    return out
