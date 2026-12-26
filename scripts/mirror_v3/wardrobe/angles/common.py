"""Shared 3D perspective geometry helpers for __3q, __prof, and __back wardrobe variants."""

from __future__ import annotations

from collections.abc import Callable

from ...geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d
from ...schema import CREAM_HI, PartDef, Prim, SpeciesFit, lin_grad, shift_hex
from ...species_registry import SpeciesSpec
from ..helpers import ALL_SPECIES, V4_IDS, compact_part

ANGLES = ("3q", "prof", "back")
ANGLE_WIRE = {"3q": "three_quarter_right", "prof": "profile_right", "back": "back"}


def make_angle_parts(
    part_id: str,
    name: str,
    slot: str,
    bone_id: str,
    fit_fn: Callable[[SpeciesSpec, str], SpeciesFit],
    *,
    base_z: int | None = None,
    biome: str = "universal",
) -> list[PartDef]:
    """Create compacted __3q, __prof, and __back PartDefs fitted to all 36 species."""
    out: list[PartDef] = []
    for suf in ANGLES:
        fits = {s.species_id: fit_fn(s, suf) for s in ALL_SPECIES}
        p = PartDef(
            part_id=f"{part_id}__{suf}",
            name=f"{name} ({suf})",
            slot=slot,
            bone_id=bone_id,
            anchor=(128.0, 128.0),
            paths=[],
            base_z=base_z,
            species_fits=fits,
            biome=biome,
        )
        out.append(compact_part(p))
    return out


def head_frame(s: SpeciesSpec, ang: str) -> tuple[float, float, float]:
    """Return (center_x, base_y, half_width) matched to each species' actual skull per angle."""
    is_frog = s.species_id == "tree_frog"
    tall_ears = s.ear_style in ("fox_tall", "cat_pointed", "rabbit_tall", "corgi_wide", "fennec_giant", "shiba_tri")
    hw0 = 21.0 if is_frog else s.head_rx_top * (0.86 if tall_ears else (0.90 if s.species_id == "barn_owl" else 0.94))
    top_y = s.head_top_y + (3.0 if is_frog else (13.0 if s.species_id == "barn_owl" else 17.5))
    if ang == "3q":
        return 132.5, top_y, hw0 * 0.94
    if ang == "prof":
        return 124.0, top_y, hw0 * 0.88
    return 128.0, top_y, hw0


def leg_pair_xs(s: SpeciesSpec, ang: str) -> tuple[float, float, float, float]:
    """Return (back_leg_cx, back_sole_y, front_leg_cx, front_sole_y) matching base body anchors."""
    cx = 128.0
    if s.species_id == "narwhal":
        if ang == "3q":
            return 116.0, 318.0, 138.0, 318.0
        if ang == "prof":
            return 122.0, 318.0, 130.0, 318.0
        return cx - 15.5, 318.0, cx + 15.5, 318.0
    if s.species_id in ("t_rex", "stegosaurus", "sea_turtle"):
        if ang == "3q":
            return 116.0, 318.0, 138.0, 318.0
        if ang == "prof":
            return 122.0, 318.0, 130.0, 318.0
        return cx - 16.0, 318.0, cx + 16.0, 318.0
    if s.species_id == "alpaca":
        if ang == "3q":
            return 116.0, 318.0, 138.0, 318.0
        if ang == "prof":
            return 122.0, 318.0, 130.0, 318.0
        return cx - 15.0, 318.0, cx + 15.0, 318.0
    if s.species_id == "triceratops":
        if ang == "3q":
            return 116.0, 318.0, 138.0, 318.0
        if ang == "prof":
            return 123.0, 318.0, 129.0, 318.0
        return cx - 17.0, 318.0, cx + 17.0, 318.0
    if s.species_id == "highland_cow":
        if ang == "3q":
            return 116.0, 318.0, 138.0, 318.0
        if ang == "prof":
            return 122.0, 318.0, 130.0, 318.0
        return cx - 17.0, 318.0, cx + 17.0, 318.0
    if s.species_id == "axolotl":
        if ang == "3q":
            return 116.0, 318.0, 138.0, 318.0
        if ang == "prof":
            return 124.0, 318.0, 130.0, 318.0
        return cx - 14.5, 318.0, cx + 14.5, 318.0
    if s.species_id == "blue_whale":
        if ang == "3q":
            return 116.0, 318.0, 138.0, 318.0
        if ang == "prof":
            return 124.0, 318.0, 130.0, 318.0
        return cx - 16.5, 318.0, cx + 16.5, 318.0
    if s.species_id == "brachiosaurus":
        if ang == "3q":
            return 116.0, 318.0, 138.0, 318.0
        if ang == "prof":
            return 124.0, 318.0, 130.0, 318.0
        return cx - 15.5, 318.0, cx + 15.5, 318.0
    if s.species_id == "raccoon":
        if ang == "3q":
            return 116.0, 318.0, 138.0, 318.0
        if ang == "prof":
            return 124.0, 318.0, 130.0, 318.0
        return cx - 15.5, 318.0, cx + 15.5, 318.0
    if s.species_id == "atlantic_puffin":
        if ang == "3q":
            return 116.0, 318.0, 138.0, 318.0
        if ang == "prof":
            return 124.0, 318.0, 130.0, 318.0
        return cx - 14.5, 318.0, cx + 14.5, 318.0
    if s.species_id == "ankylosaurus":
        if ang == "3q":
            return 116.0, 318.0, 138.0, 318.0
        if ang == "prof":
            return 124.0, 318.0, 130.0, 318.0
        return cx - 17.5, 318.0, cx + 17.5, 318.0
    if s.species_id == "parasaurolophus":
        if ang == "3q":
            return 116.0, 318.0, 138.0, 318.0
        if ang == "prof":
            return 124.0, 318.0, 130.0, 318.0
        return cx - 15.5, 318.0, cx + 15.5, 318.0
    if s.species_id == "flamingo":
        if ang == "3q":
            return 116.0, 318.0, 138.0, 318.0
        if ang == "prof":
            return 124.0, 318.0, 130.0, 318.0
        return cx - 12.5, 318.0, cx + 12.5, 318.0
    if s.species_id == "kingfisher":
        if ang == "3q":
            return 116.0, 318.0, 138.0, 318.0
        if ang == "prof":
            return 124.0, 318.0, 130.0, 318.0
        return cx - 12.5, 318.0, cx + 12.5, 318.0
    if s.species_id == "pangolin":
        if ang == "3q":
            return 116.0, 318.0, 138.0, 318.0
        if ang == "prof":
            return 124.0, 318.0, 130.0, 318.0
        return cx - 15.0, 318.0, cx + 15.0, 318.0
    if s.species_id in V4_IDS:
        if ang in ("3q", "prof"):
            return cx - 8.0, 316.0, cx + 14.0, 318.0
        return cx - s.leg_dx, 318.0, cx + s.leg_dx, 318.0
    if s.species_id == "raven":
        if ang == "3q":
            return 116.5, 318.0, 139.5, 318.0
        if ang == "prof":
            return 122.0, 318.0, 130.0, 318.0
        return cx - 12.5, 318.0, cx + 12.5, 318.0
    if s.species_id in ("red_fox", "capybara", "barn_owl", "tuxedo_cat", "cottontail_rabbit", "grizzly_bear", "sea_otter", "corgi", "red_panda", "shiba_inu", "hedgehog", "tanuki", "koala", "snow_leopard", "fennec_fox"):
        if ang == "3q":
            return cx - s.leg_dx + 4.0, 318.0, cx + s.leg_dx + 3.0, 318.0
        if ang == "prof":
            return 127.0, 318.0, 133.0, 318.0
        return cx - s.leg_dx, 318.0, cx + s.leg_dx, 318.0
    if ang == "3q":
        return cx - s.leg_dx + 4.0, 314.5, cx + s.leg_dx + 3.0, 318.0
    if ang == "prof":
        return 127.0, 316.0, 133.0, 318.0
    return cx - s.leg_dx, 318.0, cx + s.leg_dx, 318.0


def torso_bounds(s: SpeciesSpec, ang: str, extra_w: float = 2.0) -> tuple[float, float, float, float]:
    """Return (left_x, right_x, neck_y, center_x) for torso shells across 3q/prof/back."""
    cx = 128.0
    ny = s.neck_y + (1.0 if ang != "back" else 0.0)
    if ang == "prof":
        # Narrow true side profile: curved back at ~100, projecting chest at ~158+
        return 100.0 - extra_w * 0.5, 158.0 + extra_w * 0.6, ny, 131.0
    if ang == "3q":
        hh = s.hip_hw * 0.98 + extra_w
        return cx - hh - 4.0, cx + hh + 5.0, ny, cx + 6.5
    hh = s.hip_hw + extra_w
    return cx - hh, cx + hh, ny, cx


def torso_shell_d(s: SpeciesSpec, ang: str, hem_y: float, extra_w: float = 2.0) -> str:
    """Sculpted S-curve torso shell: asymmetric 3/4, narrow side profile, or clean rear back."""
    cx = 128.0
    ny = s.neck_y + (1.0 if ang != "back" else 0.0)
    sh = s.shoulder_hw * (0.90 if ang == "3q" else 1.0) + extra_w * 0.7
    hh = s.hip_hw + extra_w
    if ang == "prof":
        lx = 100.0 - extra_w * 0.6
        rx = 158.0 + extra_w * 0.8
        return (
            f"{move(114, ny)} "
            f"{cubic(102, 180, lx - 4, 208, lx, hem_y)} "
            f"{quad(130, hem_y + 6.5, rx, hem_y)} "
            f"{cubic(rx + 4, 218, rx + 7, 198, 148, 176)} "
            f"{quad(144, 168, 140, ny)} Z"
        )
    if ang == "3q":
        hh3 = hh * 0.98
        return (
            f"{move(cx - s.neck_hw - 3, ny)} "
            f"{cubic(cx - sh - 2, s.shoulder_y + 2, cx - hh3 + 2, s.chest_y + 10, cx - hh3 - 4, hem_y)} "
            f"{quad(cx + 8, hem_y + 7, cx + hh3 + 5, hem_y)} "
            f"{cubic(cx + hh3 + 8, s.chest_y + 18, cx + sh + 8, s.shoulder_y + 12, cx + s.neck_hw - 1, ny)} Z"
        )
    # Clean rear silhouette
    return (
        f"{move(cx - s.neck_hw - 3.5, ny - 0.5)} "
        f"{cubic(cx - sh - 2, s.shoulder_y - 1, cx - hh - 2, s.waist_y, cx - hh, hem_y - 3)} "
        f"{quad(cx, hem_y + 7, cx + hh, hem_y - 3)} "
        f"{cubic(cx + hh + 2, s.waist_y, cx + sh + 2, s.shoulder_y - 1, cx + s.neck_hw + 3.5, ny - 0.5)} "
        f"{quad(cx, ny + 4, cx - s.neck_hw - 3.5, ny - 0.5)} Z"
    )


def shift_paint(color: str, delta: float) -> str:
    """Shift either a hex color (#RRGGBB) or a theme tint token (e.g. 'outfit_tint:+0.16')."""
    if color.startswith("#"):
        return shift_hex(color, delta)
    if ":" in color:
        base, off_s = color.split(":", 1)
        try:
            total = max(-0.85, min(0.85, float(off_s) + delta))
            return f"{base}:{total:+.2f}"
        except ValueError:
            return color
    return f"{color}:{delta:+.2f}"


def sleeve_prims(
    s: SpeciesSpec,
    ang: str,
    hi: str,
    mid: str,
    lo: str,
    cuff_col: str,
    *,
    show_paw: bool = True,
    cover_bird: bool = False,
) -> list[Prim]:
    """Perspective-coherent sleeves (plus wrist cuff & paw) matching exact 3q/prof/back body arms."""
    if s.is_bird and not cover_bird:
        return []
    cx = 128.0
    is_v4 = s.species_id in V4_IDS
    sh = s.shoulder_hw * (0.90 if ang == "3q" else 1.0)
    sy = s.shoulder_y + (5.0 if is_v4 else 6.0)
    arm_len = 50.0 if is_v4 else s.arm_len
    paw_r = 8.4 if is_v4 else s.arm_w_end + 1.2
    prims: list[Prim] = []

    if ang == "3q":
        # Recessed darker far sleeve peeking at front-right chest edge
        fx = cx + sh - 5.0
        fwy = sy + arm_len - 4.0
        prims.append(Prim(
            d=f"{move(fx - 7, sy)} {cubic(fx + 6, sy + 14, fx + 9, sy + 30, fx + 6, fwy)} {line(fx - 7, fwy)} {cubic(fx - 6, sy + 28, fx - 10, sy + 14, fx - 12, sy)} Z",
            fill=lo, bone_id="arm_r",
        ))
        if show_paw:
            prims.append(Prim(d=ellipse_d(fx, fwy + 4.5, paw_r * 0.88, paw_r * 0.82), fill=shift_hex(s.eff_paw, -0.14), bone_id="arm_r"))
        # Near curved sleeve on turned left shoulder
        nx = cx - sh * (0.56 if is_v4 else 0.44)
        ex = nx - 6.0
        ey = sy + arm_len * 0.48
        wx = ex + 10.0
        wy = sy + arm_len - 2.0
        prims.append(Prim(
            d=f"{move(nx - 8.5, sy - 3)} {cubic(nx - 16, sy + 14, ex - 11, ey + 6, wx - 9, wy)} {line(wx + 9, wy)} {cubic(ex + 10, ey + 4, nx + 13, sy + 12, nx + 7, sy - 3)} Z",
            grad=lin_grad(ex - 11, sy, wx + 9, wy, hi, mid, lo), bone_id="arm_l",
        ))
        prims.append(Prim(d=rounded_rect_d(wx - 10.2, wy - 4.2, 20.4, 6.2, 2.8), fill=cuff_col, bone_id="arm_l"))
        if show_paw:
            prims.append(Prim(d=ellipse_d(wx + 1.0, wy + 5.0, paw_r, paw_r * 0.92), fill=s.eff_paw, bone_id="arm_l"))
        return prims

    if ang == "prof":
        wy = sy + arm_len
        prims.append(Prim(
            d=f"{move(114, sy - 2)} {cubic(104, sy + 14, 108, sy + 30, 122, wy)} {line(140, wy - 1)} {cubic(129, sy + 28, 130, sy + 12, 132, sy - 2)} Z",
            grad=lin_grad(106, sy, 140, wy, hi, mid, lo), bone_id="arm_l",
        ))
        prims.append(Prim(d=rounded_rect_d(120.5, wy - 4.5, 20.0, 6.2, 2.8), fill=cuff_col, bone_id="arm_l"))
        if show_paw:
            prims.append(Prim(d=ellipse_d(131.5, wy + 4.8, paw_r, paw_r * 0.92), fill=s.eff_paw, bone_id="arm_l"))
        return prims

    # Back: slightly cooler symmetric rear sleeves
    for side, bid in ((-1, "arm_l"), (1, "arm_r")):
        sx = cx + side * (s.shoulder_hw - 3.0)
        wx = sx + side * (12.0 if is_v4 else s.arm_dx_end * 0.85)
        wy = sy + arm_len - 2.0
        sh_hi = shift_paint(hi, -0.08) if side > 0 else hi
        prims.append(Prim(
            d=f"{move(sx - side * 5, sy - 3)} {cubic(sx + side * 12, sy + 2, wx + side * 11, sy + arm_len * 0.55, wx + side * 9, wy)} {line(wx - side * 9, wy)} {cubic(wx - side * 9, sy + arm_len * 0.55, sx - side * 8, sy + 18, sx - side * 5, sy - 3)} Z",
            grad=lin_grad(sx - 8, sy, wx + 8, wy, sh_hi, mid, lo), bone_id=bid,
        ))
        prims.append(Prim(d=rounded_rect_d(wx - 9.8, wy - 4.2, 19.6, 6.0, 2.6), fill=cuff_col, bone_id=bid))
        if show_paw:
            prims.append(Prim(d=ellipse_d(wx, wy + 5.0, paw_r * 0.94, paw_r * 0.88), fill=shift_hex(s.eff_paw, -0.08), bone_id=bid))
    return prims


def neck_shadow_prim(s: SpeciesSpec, ang: str, op: float = 0.22) -> Prim:
    cx, ny = 128.0, s.neck_y + (1.0 if ang != "back" else 0.0)
    if ang == "prof":
        return Prim(d=f"{move(114, ny)} {quad(128, ny + 12, 140, ny)} Z", fill="#3E2735", opacity=op, bone_id="torso")
    return Prim(d=f"{move(cx - s.neck_hw, ny)} {quad(cx + (4 if ang == '3q' else 0), ny + 12, cx + s.neck_hw + (2 if ang == '3q' else 0), ny)} Z", fill="#3E2735", opacity=op, bone_id="torso")


def default_shoe_under_trousers(s: SpeciesSpec, ang: str) -> list[Prim]:
    """Keep bare bird/octopus feet or clean low sneaker under wide trousers/jeans for v4 species."""
    if s.species_id not in V4_IDS:
        return []
    lx, ly, rx, ry = leg_pair_xs(s, ang)
    sid = s.species_id
    if sid == "octopus":
        return [
            Prim(d=ellipse_d(lx, ly - 5, 11.5, 4.8), fill="#DDB0A4", bone_id="leg_l"),
            Prim(d=ellipse_d(rx, ry - 5, 12.2, 5.0), fill="#F0C8BC", bone_id="leg_r"),
        ]
    if sid in ("atlantic_puffin", "flamingo", "kingfisher"):
        pcol = s.paw_color or "#D97E44"
        return [
            Prim(d=ellipse_d(lx, ly - 6, 13.0, 5.4), fill=shift_hex(pcol, -0.10), bone_id="leg_l"),
            Prim(d=ellipse_d(rx, ry - 6, 13.5, 5.6), fill=pcol, bone_id="leg_r"),
        ]
    sc = s.accent_primary
    hi_s, mid_s, lo_s = shift_hex(sc, 0.20), sc, shift_hex(sc, -0.22)
    if ang == "back":
        return [
            Prim(d=rounded_rect_d(lx - 11.2, ly - 11.5, 22.4, 8.6, 4.0), fill=shift_hex(mid_s, -0.10), bone_id="hips"),
            Prim(d=rounded_rect_d(lx - 11.6, ly - 3.6, 23.2, 3.6, 1.6), fill="#F2E9DB", bone_id="hips"),
            Prim(d=rounded_rect_d(rx - 11.2, ry - 11.5, 22.4, 8.6, 4.0), fill=mid_s, bone_id="hips"),
            Prim(d=rounded_rect_d(rx - 11.6, ry - 3.6, 23.2, 3.6, 1.6), fill="#F2E9DB", bone_id="hips"),
        ]
    out: list[Prim] = []
    for sx, sy, s_hi, s_mid, s_lo, sc_f in (
        (lx, ly, shift_hex(hi_s, -0.08), shift_hex(mid_s, -0.10), shift_hex(lo_s, -0.10), 0.94),
        (rx, ry, hi_s, mid_s, lo_s, 1.0),
    ):
        wb, wt, h, sh_h = 9.8 * sc_f, 17.5 * sc_f, 11.5 * sc_f, 3.6 * sc_f
        ty = sy - h
        out.append(Prim(
            d=f"{move(sx - wb, sy - sh_h)} {line(sx - wb + 0.8, ty + 1.5)} {quad(sx - wb + 5.0, ty - 0.8, sx + 2.0 * sc_f, ty + 2.0)} {cubic(sx + 8.0 * sc_f, ty + h * 0.45, sx + wt + 1.2, sy - sh_h - 3.5, sx + wt, sy - sh_h)} Z",
            grad=lin_grad(sx - wb, ty, sx + wt, sy, s_hi, s_mid, s_lo), bone_id="hips",
        ))
        out.append(Prim(d=rounded_rect_d(sx - wb - 0.8, sy - sh_h, wb + wt + 1.6, sh_h, 1.8), fill="#F2E9DB", bone_id="hips"))
    return out


def back_vent_and_yoke(cx: float, ny: float, sh: float, hh: float, hem_y: float, seam_col: str) -> list[Prim]:
    """Crisp tailored shoulder yoke + center back vent slit (0 strokes!)."""
    return [
        Prim(d=f"{move(cx - sh + 2, ny + 18)} {quad(cx, ny + 22, cx + sh - 2, ny + 18)} {line(cx + sh - 3, ny + 21)} {quad(cx, ny + 25, cx - sh + 3, ny + 21)} Z", fill=seam_col, opacity=0.38, bone_id="torso"),
        Prim(d=rounded_rect_d(cx - 1.2, hem_y - 28, 2.4, 29, 1.0), fill=seam_col, opacity=0.52, bone_id="torso"),
    ]


def button_dots(pts: list[tuple[float, float]], r: float, col: str, hi: str) -> list[Prim]:
    return [
        Prim(d=" ".join(ellipse_d(x, y, r, r) for x, y in pts), fill=col, bone_id="torso"),
        Prim(d=" ".join(ellipse_d(x - r * 0.28, y - r * 0.28, r * 0.34, r * 0.32) for x, y in pts), fill=hi, bone_id="torso"),
    ]


def sheen_plane(x: float, y: float, w: float, h: float) -> Prim:
    return Prim(d=rounded_rect_d(x, y, w, h, min(w, h) * 0.45), fill=CREAM_HI, opacity=0.16, bone_id="torso")
