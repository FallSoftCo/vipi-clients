"""Mathematically locked per-angle eye centers & 0-stroke EVENODD glasses builders.

Solves all 4 user-reported alignment issues across ALL 36 Mirror species:
1. Exact rendered pupil centers in FRONT, 3/4 R (mirrored 3/4 L), and PROFILE
   (fixes up to 8px spec drift on v4 species such as t_rex, alpaca, octopus, blue_whale, pangolin).
2. Zero nose/snout/beak overlap via glasses z_offset=-26 (effectiveZ=104: in front of eyes=90
   and behind nose_muzzle=110) so protruding beaks, snouts, and noses cleanly occlude the
   bridge & far inner rim naturally — zero slicing across noses or beaks!
3. Strongly foreshortened 3/4 R far lens (0.68x) and far cat-eye wing (1.4px subtle lift,
   zero jutting into empty sky past the far cheek contour!).
4. Sleek side-profile vertical lens (rx=3.8px) centered cleanly on the profile eye with a
   delicate curved nose-pad bridge hook and ear/dome-hugging temple arm.
"""

from __future__ import annotations

from ..geometry import cubic, ellipse_d, line, move, quad
from ..schema import CREAM_HI, Prim, SpeciesFit, lin_grad
from ..species_registry import SpeciesSpec
from .helpers import ALL_SPECIES

# Glasses sit cleanly between eyes (z=90) and nose_muzzle (z=110)
GLASSES_Z_OFFSET = -26

# Exact rendered FRONT eye centers (dx_from_128, ey, eye_r) for ALL 36 species
FRONT_EYES: dict[str, tuple[float, float, float]] = {
    "alpaca": (19.0, 112.0, 7.2),
    "ankylosaurus": (21.0, 118.0, 6.4),
    "atlantic_puffin": (17.0, 110.0, 6.0),
    "axolotl": (24.0, 118.0, 6.0),
    "barn_owl": (20.0, 114.0, 8.0),
    "blue_whale": (26.0, 114.0, 6.2),
    "brachiosaurus": (18.0, 110.0, 6.8),
    "capybara": (22.5, 112.0, 7.0),
    "corgi": (20.0, 122.0, 7.4),
    "cottontail_rabbit": (19.5, 120.0, 7.8),
    "emperor_penguin": (18.5, 110.0, 7.0),
    "fennec_fox": (18.5, 120.0, 8.0),
    "flamingo": (16.0, 108.0, 6.0),
    "grizzly_bear": (21.0, 114.0, 7.0),
    "hedgehog": (19.0, 117.0, 7.4),
    "highland_cow": (20.0, 118.0, 6.0),
    "kingfisher": (16.0, 108.0, 6.0),
    "koala": (21.0, 114.0, 7.0),
    "narwhal": (22.0, 118.0, 6.8),
    "octopus": (18.0, 122.0, 6.8),
    "pangolin": (17.0, 114.0, 5.8),
    "parasaurolophus": (18.0, 110.0, 6.6),
    "raccoon": (20.0, 114.0, 6.4),
    "raven": (17.5, 108.0, 7.0),
    "red_fox": (19.5, 117.0, 7.4),
    "red_panda": (20.0, 116.0, 7.4),
    "sea_otter": (19.5, 114.0, 7.0),
    "sea_turtle": (19.0, 114.0, 6.6),
    "shiba_inu": (20.0, 115.0, 7.0),
    "snow_leopard": (20.0, 115.0, 7.8),
    "stegosaurus": (16.0, 112.0, 6.4),
    "t_rex": (20.0, 102.0, 7.0),
    "tanuki": (20.0, 115.0, 7.4),
    "tree_frog": (28.0, 92.0, 8.6),
    "triceratops": (20.0, 114.0, 6.8),
    "tuxedo_cat": (19.5, 115.0, 7.4),
}

# Exact rendered 3/4 R & PROFILE eye centers (q_near_x, q_far_x, q_y, p_x, p_y)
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
    if sid in ("raven", "tuxedo_cat", "black_bear", "emperor_penguin", "atlantic_puffin"):
        return "#F2D99E", "#CC9E56", "#876228"
    return "#BD8E5E", "#6B4539", "#382126"


def _glint_oval(ex: float, ey: float, rx_in: float, ry_in: float) -> str:
    return (
        f"{move(ex - rx_in * 0.54, ey + ry_in * 0.14)} "
        f"{line(ex - rx_in * 0.08, ey - ry_in * 0.60)} "
        f"{line(ex + rx_in * 0.22, ey - ry_in * 0.52)} "
        f"{line(ex - rx_in * 0.24, ey + ry_in * 0.22)} Z"
    )


def _temple_arm(sid: str, attach_x: float, ey: float, head_rx: float, is_cat: bool = False) -> str:
    y_top = ey - (2.0 if is_cat else 1.5)
    y_bot = ey + (0.0 if is_cat else 0.3)
    if sid == "tree_frog":
        tx = attach_x - 3.2
        return (
            f"{move(attach_x + 0.6, y_top + 0.6)} {quad(tx - 1.4, ey + 5.2, tx + 2.2, ey + 13.5)} "
            f"{line(tx + 3.8, ey + 12.8)} {quad(tx + 0.6, ey + 5.4, attach_x + 0.6, y_bot + 0.6)} Z"
        )
    if sid in ("red_fox", "capybara", "barn_owl", "tuxedo_cat", "cottontail_rabbit", "grizzly_bear", "sea_otter", "triceratops", "octopus", "corgi", "red_panda", "shiba_inu", "emperor_penguin", "alpaca", "hedgehog", "raven", "t_rex", "narwhal", "tanuki", "koala", "snow_leopard", "stegosaurus", "sea_turtle", "highland_cow", "fennec_fox", "tree_frog", "axolotl", "blue_whale", "brachiosaurus", "raccoon", "atlantic_puffin", "ankylosaurus", "parasaurolophus", "flamingo", "kingfisher", "pangolin"):
        # Sculpted tapered warm tortoise-shell gouache temple bar (zero razor-thin black wireline!)
        tx = max(92.0, attach_x - min(27.0, head_rx * 0.58))
        return (
            f"{move(attach_x + 1.0, ey - 2.3)} "
            f"{quad((attach_x + tx) * 0.5, ey - 3.4, tx, ey - 3.8)} "
            f"{quad(tx - 1.4, ey - 2.8, tx, ey - 1.6)} "
            f"{quad((attach_x + tx) * 0.5, ey - 0.8, attach_x + 1.0, ey + 0.8)} Z"
        )
    tx = max(94.0, attach_x - min(25.0, head_rx * 0.56))
    return f"{move(attach_x + 0.6, y_top)} {line(tx, ey - 3.2)} {line(tx, ey - 1.5)} {line(attach_x + 0.6, y_bot)} Z"


def _profile_nose_hook(px: float, py: float, rx: float) -> str:
    hx = px + rx
    return (
        f"{move(hx - 0.5, py - 1.6)} {quad(hx + 3.2, py - 1.8, hx + 4.0, py + 1.8)} "
        f"{line(hx + 2.6, py + 2.2)} {quad(hx + 2.0, py - 0.2, hx - 0.5, py + 0.1)} Z"
    )


def build_round_front_prims(s: SpeciesSpec) -> list[Prim]:
    """Proportional 0-stroke EVENODD round glasses dead-center on exact rendered FRONT eyes."""
    sid = s.species_id
    edx, ey, er = FRONT_EYES[sid]
    cx = 128.0
    is_frog = sid == "tree_frog"
    hi, mid, lo = _round_palette(sid)
    r_out = max(9.6, min(12.2, er * 1.48))
    rim_w = 1.9
    r_in = r_out - rim_w
    lx, rx = cx - edx, cx + edx
    if rx - lx - 2.0 * r_out < 2.0:
        r_out = max(8.8, (rx - lx) * 0.44)
        r_in = r_out - rim_w
    ring_l = f"{ellipse_d(lx, ey, r_out, r_out)} {ellipse_d(lx, ey, r_in, r_in)}"
    ring_r = f"{ellipse_d(rx, ey, r_out, r_out)} {ellipse_d(rx, ey, r_in, r_in)}"
    bx0, bx1 = lx + r_out - 0.9, rx - r_out + 0.9
    b_arch = ey + 2.0 if is_frog else ey - 4.8
    bridge_d = f"{move(bx0, ey - 1.3)} {quad(cx, b_arch, bx1, ey - 1.3)} {line(bx1, ey + 0.6)} {quad(cx, b_arch + 2.0, bx0, ey + 0.6)} Z"
    prims = [
        Prim(d=ellipse_d(lx, ey, r_in + 0.2, r_in + 0.2), fill="#F4F8FB", opacity=0.18),
        Prim(d=ellipse_d(rx, ey, r_in + 0.2, r_in + 0.2), fill="#F4F8FB", opacity=0.18),
        Prim(d=_glint_oval(lx, ey, r_in, r_in), fill=CREAM_HI, opacity=0.44),
        Prim(d=_glint_oval(rx, ey, r_in, r_in), fill=CREAM_HI, opacity=0.44),
        Prim(d=bridge_d, grad=lin_grad(bx0, min(b_arch, ey - 2), bx1, ey + 2, hi, lo)),
        Prim(d=ring_l, fill_rule="evenodd", grad=lin_grad(lx - r_out, ey - r_out, lx + r_out, ey + r_out, hi, mid, lo)),
        Prim(d=ring_r, fill_rule="evenodd", grad=lin_grad(rx - r_out, ey - r_out, rx + r_out, ey + r_out, hi, mid, lo)),
    ]
    if not is_frog:
        tx_off = max(r_out + 2.0, s.head_rx_cheek - edx - 1.2)
        if tx_off > r_out + 1.0:
            tl = f"{move(lx - r_out + 0.6, ey - 1.8)} {line(lx - tx_off, ey - 3.6)} {line(lx - tx_off, ey - 2.0)} {line(lx - r_out + 0.6, ey - 0.2)} Z"
            tr = f"{move(rx + r_out - 0.6, ey - 1.8)} {line(rx + tx_off, ey - 3.6)} {line(rx + tx_off, ey - 2.0)} {line(rx + r_out - 0.6, ey - 0.2)} Z"
            prims.append(Prim(d=f"{tl} {tr}", fill=lo))
    return prims


def build_round_3q_prims(s: SpeciesSpec, near_ex: float, far_ex: float, ey: float) -> list[Prim]:
    """Crisp 0-stroke EVENODD foreshortened 3/4 R round glasses dead-center on exact pupils."""
    sid = s.species_id
    is_frog = sid == "tree_frog"
    hi, mid, lo = _round_palette(sid)
    _, _, er = FRONT_EYES[sid]
    sep = far_ex - near_ex
    r_near = min(max(9.2, min(11.4, er * 1.40)), sep * 0.42)
    r_far = r_near * 0.94
    rx_far = r_far * 0.68
    rim_w = 1.9
    if (far_ex - rx_far) - (near_ex + r_near) < 2.2:
        r_near = max(8.4, sep * 0.36)
        r_far = r_near * 0.92
        rx_far = r_far * 0.68
    ry_far = r_far * 0.96
    r_ni = r_near - rim_w
    rx_fi = rx_far - rim_w * 0.78
    ry_fi = ry_far - rim_w
    ring_n = f"{ellipse_d(near_ex, ey, r_near, r_near)} {ellipse_d(near_ex, ey, r_ni, r_ni)}"
    ring_f = f"{ellipse_d(far_ex, ey, rx_far, ry_far)} {ellipse_d(far_ex, ey, rx_fi, ry_fi)}"
    bx0, bx1 = near_ex + r_near - 0.8, far_ex - rx_far + 0.8
    b_mid_x = (bx0 + bx1) * 0.5
    b_arch = ey + 1.8 if is_frog else ey - 4.4
    bridge_d = f"{move(bx0, ey - 1.2)} {quad(b_mid_x, b_arch, bx1, ey - 1.2)} {line(bx1, ey + 0.6)} {quad(b_mid_x, b_arch + 1.9, bx0, ey + 0.6)} Z"
    return [
        Prim(d=ellipse_d(near_ex, ey, r_ni + 0.2, r_ni + 0.2), fill="#F4F8FB", opacity=0.18),
        Prim(d=ellipse_d(far_ex, ey, rx_fi + 0.2, ry_fi + 0.2), fill="#F4F8FB", opacity=0.18),
        Prim(d=_glint_oval(near_ex, ey, r_ni, r_ni), fill=CREAM_HI, opacity=0.44),
        Prim(d=_glint_oval(far_ex, ey, rx_fi, ry_fi), fill=CREAM_HI, opacity=0.38),
        Prim(d=_temple_arm(sid, near_ex - r_near, ey, s.head_rx_cheek), fill="#B3863F" if sid == "tuxedo_cat" else ("#7A4E36" if sid in ("red_fox", "capybara", "barn_owl", "cottontail_rabbit", "grizzly_bear", "sea_otter", "alpaca", "hedgehog", "t_rex", "narwhal", "tanuki", "koala", "snow_leopard", "stegosaurus", "sea_turtle", "highland_cow", "fennec_fox", "tree_frog", "axolotl", "blue_whale", "brachiosaurus", "raccoon", "atlantic_puffin", "ankylosaurus", "parasaurolophus", "flamingo", "kingfisher", "pangolin") else lo)),
        Prim(d=bridge_d, grad=lin_grad(bx0, min(b_arch, ey - 2), bx1, ey + 2, hi, lo)),
        Prim(d=ring_n, fill_rule="evenodd", grad=lin_grad(near_ex - r_near, ey - r_near, near_ex + r_near, ey + r_near, hi, mid, lo)),
        Prim(d=ring_f, fill_rule="evenodd", grad=lin_grad(far_ex - rx_far, ey - ry_far, far_ex + rx_far, ey + ry_far, hi, mid, lo)),
    ]


def build_round_profile_prims(s: SpeciesSpec, px: float, py: float) -> list[Prim]:
    """Sleek vertical side-profile round lens framing the profile pupil with nose-pad hook & temple arm."""
    sid = s.species_id
    hi, mid, lo = _round_palette(sid)
    _, _, er = FRONT_EYES[sid]
    ry = max(9.4, min(11.8, er * 1.42))
    rx = max(4.8, min(6.2, er * 0.78))
    rx_i = rx - 1.55
    ry_i = ry - 1.85
    ring = f"{ellipse_d(px, py, rx, ry)} {ellipse_d(px, py, rx_i, ry_i)}"
    return [
        Prim(d=ellipse_d(px, py, rx_i + 0.15, ry_i + 0.15), fill="#F4F8FB", opacity=0.18),
        Prim(d=_glint_oval(px, py, rx_i, ry_i), fill=CREAM_HI, opacity=0.40),
        Prim(d=_temple_arm(sid, px - rx, py, s.head_rx_cheek), fill="#B3863F" if sid == "tuxedo_cat" else ("#7A4E36" if sid in ("red_fox", "capybara", "barn_owl", "cottontail_rabbit", "grizzly_bear", "sea_otter", "alpaca", "hedgehog", "t_rex", "narwhal", "tanuki", "koala", "snow_leopard", "stegosaurus", "sea_turtle", "highland_cow", "fennec_fox", "tree_frog", "axolotl", "blue_whale", "brachiosaurus", "raccoon", "atlantic_puffin", "ankylosaurus", "parasaurolophus", "flamingo", "kingfisher", "pangolin") else lo)),
        Prim(d=_profile_nose_hook(px, py, rx), fill=hi),
        Prim(d=ring, fill_rule="evenodd", grad=lin_grad(px - rx, py - ry, px + rx, py + ry, hi, mid, lo)),
    ]


def _cateye_lens(ex: float, ey: float, rw: float, rh: float, wing: float, side: int) -> tuple[str, str, str, tuple[float, float]]:
    outer = (
        f"{move(ex - side * rw * 0.96, ey - 1.0)} "
        f"{cubic(ex - side * rw * 0.36, ey - rh - 1.2, ex + side * rw * 0.62, ey - rh - 1.6, ex + side * (rw + wing), ey - rh * 0.90)} "
        f"{cubic(ex + side * (rw + wing * 0.42), ey + 1.6, ex + side * rw * 0.85, ey + rh + 1.2, ex + side * 0.8, ey + rh + 1.0)} "
        f"{cubic(ex - side * rw * 0.85, ey + rh + 1.0, ex - side * rw * 0.96, ey + 3.4, ex - side * rw * 0.96, ey - 1.0)} Z"
    )
    ri_w = max(1.6, rw - 2.1)
    ri_h = max(3.0, rh - 1.9)
    inner = (
        f"{move(ex - side * ri_w * 0.94, ey - 0.4)} "
        f"{cubic(ex - side * ri_w * 0.35, ey - ri_h - 0.2, ex + side * ri_w * 0.65, ey - ri_h - 0.4, ex + side * (ri_w + wing * 0.24), ey - ri_h * 0.42)} "
        f"{cubic(ex + side * (ri_w + wing * 0.14), ey + 2.2, ex + side * ri_w * 0.72, ey + ri_h + 0.4, ex, ey + ri_h + 0.4)} "
        f"{cubic(ex - side * ri_w * 0.75, ey + ri_h + 0.4, ex - side * ri_w * 0.94, ey + 3.0, ex - side * ri_w * 0.94, ey - 0.4)} Z"
    )
    return outer + " " + inner, inner, _glint_oval(ex, ey, ri_w, ri_h), (ex + side * (rw + wing * 0.25), ey - rh * 0.64)


def _cateye_temple_bar(sid: str, attach_x: float, ey: float, head_rx: float) -> str:
    """Sculpted tapered warm tortoiseshell gouache temple bar curving gently toward the ear tip."""
    if sid == "tree_frog":
        tx = attach_x - 3.2
        return (
            f"{move(attach_x + 0.8, ey - 1.6)} {quad(tx - 1.6, ey + 5.2, tx + 2.0, ey + 13.8)} "
            f"{line(tx + 3.8, ey + 13.0)} {quad(tx + 0.5, ey + 5.4, attach_x + 0.8, ey + 0.8)} Z"
        )
    tx = max(92.0, attach_x - min(27.0, head_rx * 0.58))
    return (
        f"{move(attach_x + 1.2, ey - 3.0)} "
        f"{cubic((attach_x + tx) * 0.52, ey - 4.0, tx + 4.0, ey - 4.4, tx - 1.2, ey - 1.8)} "
        f"{quad(tx - 2.0, ey - 0.5, tx - 0.4, ey - 0.2)} "
        f"{cubic(tx + 4.2, ey - 2.0, (attach_x + tx) * 0.52, ey - 1.2, attach_x + 1.2, ey + 0.2)} Z"
    )


def _cateye_flecks(ex: float, ey: float, rw: float, rh: float, wing: float, side: int) -> str:
    """Subtle warm amber tortoiseshell acetate flecks tucked along the upper upswept brow horn."""
    return (
        f"{ellipse_d(ex + side * (rw * 0.62 + wing * 0.28), ey - rh * 0.86, 1.9, 1.15)} "
        f"{ellipse_d(ex + side * (rw * 0.22), ey - rh * 0.98, 1.4, 0.95)}"
    )


def build_cateye_front_prims(s: SpeciesSpec) -> list[Prim]:
    """Chic crimson-tortoiseshell acetate cat-eye frames dead-center on exact rendered FRONT eyes."""
    sid = s.species_id
    edx, ey, er = FRONT_EYES[sid]
    cx = 128.0
    is_frog = sid == "tree_frog"
    hi, mid, lo, gold, amber = "#C25A6D", "#82263C", "#4A1424", "#F5D27E", "#D98A4A"
    rw = max(10.0, min(12.2, er * 1.46))
    rh = max(8.2, min(10.2, er * 1.24))
    fl, il, gl, rl = _cateye_lens(cx - edx, ey, rw, rh, 4.6, -1)
    fr, ir, gr, rr = _cateye_lens(cx + edx, ey, rw, rh, 4.6, 1)
    bx0, bx1 = cx - edx + rw - 1.0, cx + edx - rw + 1.0
    b_top = ey - (3.0 if is_frog else 4.8)
    bridge_d = f"{move(bx0, ey - 1.4)} {quad(cx, b_top, bx1, ey - 1.4)} {line(bx1, ey + 0.9)} {quad(cx, b_top + 2.4, bx0, ey + 0.9)} Z"
    prims = [
        Prim(d=il, fill="#EAF2F8", opacity=0.20),
        Prim(d=ir, fill="#EAF2F8", opacity=0.20),
        Prim(d=gl, fill="#FFFFFF", opacity=0.44),
        Prim(d=gr, fill="#FFFFFF", opacity=0.44),
    ]
    if not is_frog:
        lx, rx = cx - edx, cx + edx
        tx_off = max(rw + 5.2, s.head_rx_cheek - edx - 1.2)
        if tx_off > rw + 4.4:
            tl = f"{move(lx - rw - 2.6, ey - rh * 0.72)} {quad(lx - tx_off, ey - rh * 0.84, lx - tx_off, ey - rh * 0.62)} {line(lx - rw - 2.4, ey - rh * 0.42)} Z"
            tr = f"{move(rx + rw + 2.6, ey - rh * 0.72)} {quad(rx + tx_off, ey - rh * 0.84, rx + tx_off, ey - rh * 0.62)} {line(rx + rw + 2.4, ey - rh * 0.42)} Z"
            prims.append(Prim(d=f"{tl} {tr}", fill="#6B2135"))
    prims.extend([
        Prim(d=bridge_d, grad=lin_grad(bx0, b_top, bx1, ey + 2, hi, lo)),
        Prim(d=fl, fill_rule="evenodd", grad=lin_grad(cx - edx - rw, ey - rh, cx - edx + rw, ey + rh, hi, mid, lo)),
        Prim(d=fr, fill_rule="evenodd", grad=lin_grad(cx + edx - rw, ey - rh, cx + edx + rw, ey + rh, hi, mid, lo)),
        Prim(d=_cateye_flecks(cx - edx, ey, rw, rh, 4.6, -1) + " " + _cateye_flecks(cx + edx, ey, rw, rh, 4.6, 1), fill=amber, opacity=0.58),
        Prim(d=f"{ellipse_d(rl[0], rl[1], 1.35, 1.35)} {ellipse_d(rr[0], rr[1], 1.35, 1.35)}", fill=gold),
    ])
    return prims


def build_cateye_3q_prims(s: SpeciesSpec, near_ex: float, far_ex: float, ey: float) -> list[Prim]:
    """Crimson-tortoiseshell cat-eye 3/4 R frames with tapered temple bar & foreshortened far wing."""
    sid = s.species_id
    _, _, er = FRONT_EYES[sid]
    hi, mid, lo, gold, amber = "#C25A6D", "#82263C", "#4A1424", "#F5D27E", "#D98A4A"
    sep = far_ex - near_ex
    rw_n = min(max(9.4, min(11.4, er * 1.40)), sep * 0.41)
    rw_f = rw_n * 0.68
    rh = max(8.2, min(10.0, er * 1.24))
    fl, il, gl, rl = _cateye_lens(near_ex, ey, rw_n, rh, 4.0, -1)
    fr, ir, gr, rr = _cateye_lens(far_ex, ey, rw_f, rh * 0.94, 1.4, 1)
    bx0, bx1 = near_ex + rw_n - 0.9, far_ex - rw_f + 0.9
    b_mid_x = (bx0 + bx1) * 0.5
    b_top = ey - (3.0 if sid == "tree_frog" else 4.8)
    bridge_d = f"{move(bx0, ey - 1.3)} {quad(b_mid_x, b_top, bx1, ey - 1.3)} {line(bx1, ey + 0.8)} {quad(b_mid_x, b_top + 2.3, bx0, ey + 0.8)} Z"
    return [
        Prim(d=il, fill="#EAF2F8", opacity=0.20),
        Prim(d=ir, fill="#EAF2F8", opacity=0.20),
        Prim(d=gl, fill="#FFFFFF", opacity=0.44),
        Prim(d=gr, fill="#FFFFFF", opacity=0.38),
        Prim(d=_cateye_temple_bar(sid, near_ex - rw_n - 1.8, ey - 0.8, s.head_rx_cheek), grad=lin_grad(near_ex - 30, ey - 4, near_ex - rw_n, ey + 1, mid, lo)),
        Prim(d=bridge_d, grad=lin_grad(bx0, b_top, bx1, ey + 2, hi, lo)),
        Prim(d=fl, fill_rule="evenodd", grad=lin_grad(near_ex - rw_n, ey - rh, near_ex + rw_n, ey + rh, hi, mid, lo)),
        Prim(d=fr, fill_rule="evenodd", grad=lin_grad(far_ex - rw_f, ey - rh, far_ex + rw_f, ey + rh, hi, mid, lo)),
        Prim(d=_cateye_flecks(near_ex, ey, rw_n, rh, 4.0, -1), fill=amber, opacity=0.58),
        Prim(d=f"{ellipse_d(rl[0], rl[1], 1.3, 1.3)} {ellipse_d(rr[0], rr[1], 1.0, 1.0)}", fill=gold),
    ]


def build_cateye_profile_prims(s: SpeciesSpec, px: float, py: float) -> list[Prim]:
    """Sleek vertical side-profile crimson-tortoiseshell cat-eye lens with curved temple bar & nose hook."""
    sid = s.species_id
    _, _, er = FRONT_EYES[sid]
    hi, mid, lo, gold, amber = "#C25A6D", "#82263C", "#4A1424", "#F5D27E", "#D98A4A"
    rh = max(9.2, min(11.2, er * 1.36))
    rw = max(5.0, min(6.4, er * 0.80))
    fl, il, gl, rl = _cateye_lens(px, py, rw, rh, 2.4, -1)
    return [
        Prim(d=il, fill="#EAF2F8", opacity=0.20),
        Prim(d=gl, fill="#FFFFFF", opacity=0.42),
        Prim(d=_cateye_temple_bar(sid, px - rw - 0.8, py - 0.8, s.head_rx_cheek), grad=lin_grad(px - 30, py - 4, px - rw, py + 1, mid, lo)),
        Prim(d=_profile_nose_hook(px, py, rw), fill=hi),
        Prim(d=fl, fill_rule="evenodd", grad=lin_grad(px - rw, py - rh, px + rw, py + rh, hi, mid, lo)),
        Prim(d=ellipse_d(px - rw * 0.55, py - rh * 0.82, 1.4, 0.95), fill=amber, opacity=0.56),
        Prim(d=ellipse_d(rl[0], rl[1], 1.2, 1.2), fill=gold),
    ]


def expand_glasses_angle_fits(pid: str, base_fits: dict[str, SpeciesFit]) -> dict[str, SpeciesFit]:
    """Emit z-layered (effectiveZ=104 behind nose_muzzle=110) exact fits for all 36 species."""
    out: dict[str, SpeciesFit] = {}
    is_cat = pid == "cat_eye_glasses"
    for s in ALL_SPECIES:
        sid = s.species_id
        qx_n, qx_f, qy, px, py = ANGLE_EYES[sid]
        out[sid] = SpeciesFit(
            z_offset=GLASSES_Z_OFFSET,
            paths=build_cateye_front_prims(s) if is_cat else build_round_front_prims(s),
        )
        out[f"{sid}@three_quarter_right"] = SpeciesFit(
            z_offset=GLASSES_Z_OFFSET,
            paths=build_cateye_3q_prims(s, qx_n, qx_f, qy) if is_cat else build_round_3q_prims(s, qx_n, qx_f, qy),
        )
        out[f"{sid}@profile_right"] = SpeciesFit(
            z_offset=GLASSES_Z_OFFSET,
            paths=build_cateye_profile_prims(s, px, py) if is_cat else build_round_profile_prims(s, px, py),
        )
        out[f"{sid}@back"] = SpeciesFit(hidden=True)
    return out
