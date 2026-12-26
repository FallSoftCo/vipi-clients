"""Mirror v4.0 bespoke iconic anatomy overlays for all 18 NEW species across
FRONT, THREE_QUARTER_RIGHT, PROFILE_RIGHT, and BACK:
- Sea Creatures (6): octopus, narwhal, axolotl, atlantic_puffin, sea_turtle, blue_whale
- Dinosaurs (6): t_rex, triceratops, stegosaurus, brachiosaurus, ankylosaurus, parasaurolophus
- Expanded Land & Sky (6): highland_cow, raccoon, flamingo, alpaca, kingfisher, pangolin
"""

from __future__ import annotations

import math

from .geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d, tilted_ellipse_d
from .pose_frames import draw_shoe_3q_right, draw_shoe_back, draw_shoe_front
from .schema import PartDef, Prim, lin_grad, rad_grad, shift_hex
from .species_registry import SpeciesSpec
from .v4_heads import _stego_plate, build_v4_head_layers


def _hex_shell(cx: float, cy: float, rx: float, ry: float, col: str) -> list[Prim]:
    """Sculpted hexagonal sea-turtle carapace shell with warm amber-olive central & lateral scutes."""
    d_outer = ellipse_d(cx, cy, rx, ry)
    prims = [
        Prim(d=d_outer, grad=lin_grad(cx - rx, cy - ry, cx + rx, cy + ry, shift_hex(col, 0.24), col, shift_hex(col, -0.22))),
        Prim(d=ellipse_d(cx, cy, rx * 0.84, ry * 0.84), fill=shift_hex(col, -0.14)),
    ]
    for oy in (-ry * 0.42, 0.0, ry * 0.42):
        w = rx * (0.44 if oy == 0 else 0.34)
        h = ry * 0.19
        d_hex = (
            f"{move(cx - w, cy + oy)} {line(cx - w * 0.5, cy + oy - h)} {line(cx + w * 0.5, cy + oy - h)} "
            f"{line(cx + w, cy + oy)} {line(cx + w * 0.5, cy + oy + h)} {line(cx - w * 0.5, cy + oy + h)} Z"
        )
        prims.append(Prim(d=d_hex, fill=shift_hex(col, 0.16), opacity=0.86))
    if rx >= 38.0:
        for side in (-1, 1):
            for oy in (-ry * 0.24, ry * 0.24):
                prims.append(Prim(d=ellipse_d(cx + side * rx * 0.58, cy + oy, rx * 0.16, ry * 0.16), fill=shift_hex(col, 0.08), opacity=0.66))
    return prims


def _stego_plate(px: float, py: float, size: float, angle_deg: float, col: str) -> Prim:
    r = math.radians(angle_deg)
    ca, sa = math.cos(r), math.sin(r)

    def pt(dx: float, dy: float) -> tuple[float, float]:
        return px + dx * ca - dy * sa, py + dx * sa + dy * ca

    d = (
        f"{move(*pt(0, -size))} {line(*pt(size * 0.62, -size * 0.15))} "
        f"{line(*pt(size * 0.36, size * 0.58))} {line(*pt(-size * 0.36, size * 0.58))} "
        f"{line(*pt(-size * 0.62, -size * 0.15))} Z"
    )
    return Prim(d=d, grad=lin_grad(px - size * 0.5, py - size, px + size * 0.5, py + size * 0.5, shift_hex(col, 0.20), col, shift_hex(col, -0.18)))


def _species_signature_tail_or_shell(s: SpeciesSpec, angle: str) -> list[Prim]:
    """Iconic shells, dorsal plates, flukes, ringed tails & club tails for FRONT / 3Q / PROF / BACK."""
    sid = s.species_id
    cx = 128.0
    hy = s.hip_y
    if sid == "sea_turtle":
        if angle == "back":
            return _hex_shell(cx, 208.0, 44.0, 46.0, "#7E6B3C")
        if angle in ("three_quarter_right", "profile_right"):
            return _hex_shell(cx - 26.0, 208.0, 26.0, 40.0, "#7E6B3C")
        return _hex_shell(cx - 34.0, 210.0, 14.0, 34.0, "#7E6B3C")
    if sid == "stegosaurus":
        if angle == "back":
            prims_b: list[Prim] = []
            for py in (176, 198, 220, 240):
                prims_b.append(_stego_plate(cx, py, 14.5, 0, s.accent_primary))
                prims_b.append(_stego_plate(cx - 0.6, py - 1.0, 6.5, 0, shift_hex(s.accent_primary, 0.26)))
            return prims_b
        plates: list[Prim] = []
        for ox, py, sz, ang in ((-28, 182, 13.5, -38), (-34, 206, 15.5, -52), (-32, 232, 12.5, -62)):
            plates.append(_stego_plate(cx + ox, py, sz, ang, s.accent_primary))
            plates.append(_stego_plate(cx + ox - 0.6, py - 0.8, sz * 0.44, ang, shift_hex(s.accent_primary, 0.26)))
        tail = [
            # Classic 4-spike thagomizer (2 far spikes slightly shaded behind tail, 2 near bright ivory!)
            Prim(d=f"{move(cx - 60, hy + 12)} {line(cx - 72, hy - 2)} {line(cx - 66, hy + 16)} Z", fill="#DDD0B6"),
            Prim(d=f"{move(cx - 52, hy + 16)} {line(cx - 62, hy + 4)} {line(cx - 57, hy + 20)} Z", fill="#DDD0B6"),
            Prim(
                d=f"{move(cx - 24, hy - 8)} {cubic(cx - 62, hy - 4, cx - 80, hy + 18, cx - 72, hy + 30)} {cubic(cx - 56, hy + 18, cx - 36, hy + 12, cx - 18, hy + 8)} Z",
                grad=lin_grad(cx - 78, hy - 8, cx - 18, hy + 30, shift_hex(s.fur_primary, 0.16), s.fur_primary, shift_hex(s.fur_primary, -0.20)),
            ),
            Prim(d=f"{move(cx - 66, hy + 18)} {line(cx - 82, hy + 8)} {line(cx - 72, hy + 26)} Z", fill="#FAF4E6"),
            Prim(d=f"{move(cx - 58, hy + 22)} {line(cx - 74, hy + 35)} {line(cx - 62, hy + 30)} Z", fill="#FAF4E6"),
        ]
        return plates + tail
    if sid == "ankylosaurus":
        pl_lo = shift_hex(s.fur_primary, -0.22)
        pl_hi = shift_hex(s.fur_primary, 0.20)
        if angle == "back":
            back_p = [
                Prim(d=ellipse_d(cx, 208, 42, 42), grad=lin_grad(cx - 42, 166, cx + 42, 250, shift_hex(s.fur_primary, 0.16), s.fur_primary, pl_lo)),
            ]
            for py in (180, 198, 216, 232):
                back_p.append(Prim(d=rounded_rect_d(cx - 30, py, 60, 8, 4), fill=pl_lo))
                for ox_r in (-18, 0, 18):
                    back_p.append(Prim(d=ellipse_d(cx + ox_r, py + 3.2, 4.4, 2.2), fill=pl_hi, opacity=0.45))
            return back_p
        return [
            Prim(
                d=f"{move(cx - 26, hy - 6)} {cubic(cx - 58, hy - 4, cx - 72, hy + 10, cx - 68, hy + 18)} {cubic(cx - 54, hy + 16, cx - 36, hy + 14, cx - 22, hy + 6)} Z",
                grad=lin_grad(cx - 72, hy - 6, cx - 22, hy + 18, shift_hex(s.fur_primary, 0.16), s.fur_primary, pl_lo),
            ),
            *[Prim(d=ellipse_d(cx + ox_t, hy + oy_t, 4.2, 2.6), fill=pl_lo, opacity=0.72) for ox_t, oy_t in ((-38, 1), (-50, 5), (-60, 9))],
            Prim(d=ellipse_d(cx - 70, hy + 14, 11.0, 8.8), grad=rad_grad(cx - 72, hy + 11, 12.5, (0.0, pl_hi, 0.96), (1.0, pl_lo, 0.98))),
        ]
    if sid == "triceratops":
        return [
            Prim(
                d=f"{move(cx - 22, hy - 8)} {cubic(cx - 56, hy - 4, cx - 72, hy + 16, cx - 64, hy + 28)} {cubic(cx - 46, hy + 18, cx - 32, hy + 14, cx - 16, hy + 8)} Z",
                grad=lin_grad(cx - 70, hy - 8, cx - 16, hy + 28, shift_hex(s.fur_primary, 0.16), s.fur_primary, shift_hex(s.fur_primary, -0.20)),
            ),
            *[Prim(d=ellipse_d(cx + ox, hy + oy, 3.6, 2.8), fill=shift_hex(s.accent_secondary, -0.10), opacity=0.65) for ox, oy in ((-36, -1), (-48, 8), (-56, 19))],
        ]
    if sid == "t_rex":
        stripe_c = shift_hex(s.fur_primary, -0.24)
        return [
            Prim(
                d=f"{move(cx - 24, hy - 14)} {cubic(cx - 66, hy - 8, cx - 86, hy + 16, cx - 74, hy + 28)} {cubic(cx - 52, hy + 14, cx - 34, hy + 12, cx - 18, hy + 8)} Z",
                grad=lin_grad(cx - 82, hy - 14, cx - 20, hy + 28, shift_hex(s.fur_primary, 0.16), s.fur_primary, shift_hex(s.fur_primary, -0.18)),
            ),
            *[Prim(d=tilted_ellipse_d(cx + ox, hy + oy, rx_t, 3.8, ang_t), fill=stripe_c, opacity=0.52) for ox, oy, rx_t, ang_t in ((-42, -5, 6.2, -32), (-56, 3, 5.4, -44), (-68, 15, 4.4, -56))],
        ]
    if sid == "parasaurolophus":
        return [
            Prim(
                d=f"{move(cx - 24, hy - 8)} {cubic(cx - 62, hy - 2, cx - 80, hy + 18, cx - 72, hy + 30)} {cubic(cx - 52, hy + 18, cx - 34, hy + 12, cx - 18, hy + 8)} Z",
                grad=lin_grad(cx - 78, hy - 8, cx - 18, hy + 30, shift_hex(s.fur_primary, 0.16), s.fur_primary, shift_hex(s.fur_primary, -0.20)),
            ),
            *[Prim(d=tilted_ellipse_d(cx + ox, hy + oy, rx_p, 3.2, ang_p), fill=s.accent_primary, opacity=0.78) for ox, oy, rx_p, ang_p in ((-40, -1, 5.8, -28), (-54, 8, 5.0, -40), (-66, 18, 4.2, -52))],
        ]
    if sid == "brachiosaurus":
        return [
            Prim(
                d=f"{move(cx - 24, hy - 8)} {cubic(cx - 64, hy + 4, cx - 82, hy + 28, cx - 76, hy + 38)} {cubic(cx - 56, hy + 24, cx - 34, hy + 14, cx - 18, hy + 8)} Z",
                grad=lin_grad(cx - 80, hy - 8, cx - 18, hy + 38, shift_hex(s.fur_primary, 0.16), s.fur_primary, shift_hex(s.fur_primary, -0.18)),
            ),
            *[Prim(d=ellipse_d(cx + ox, hy + oy, rx_b, ry_b), fill="#C97852", opacity=0.66) for ox, oy, rx_b, ry_b in ((-40, 3, 4.4, 3.2), (-54, 14, 4.0, 2.8), (-66, 26, 3.4, 2.4))],
        ]
    if sid == "blue_whale" or sid == "narwhal":
        return [
            Prim(d=f"{move(cx - 24, hy - 4)} {cubic(cx - 54, hy - 2, cx - 66, hy - 22, cx - 74, hy - 20)} {cubic(cx - 64, hy - 4, cx - 58, hy + 10, cx - 44, hy + 12)} Z", grad=lin_grad(cx - 74, hy - 20, cx - 24, hy + 12, shift_hex(s.fur_primary, 0.14), s.fur_primary, shift_hex(s.fur_primary, -0.18))),
            Prim(d=f"{move(cx - 62, hy - 12)} {cubic(cx - 74, hy - 32, cx - 84, hy - 26, cx - 72, hy - 10)} {cubic(cx - 84, hy + 4, cx - 70, hy + 10, cx - 58, hy - 6)} Z", grad=lin_grad(cx - 84, hy - 28, cx - 58, hy + 8, shift_hex(s.fur_primary, 0.10), shift_hex(s.fur_primary, -0.18))),
        ]
    if sid == "octopus":
        if angle in ("three_quarter_right", "profile_right"):
            # Turned asymmetric octopus tentacles: trailing rear left + curled forward right!
            shift = 6.0 if angle == "profile_right" else 2.0
            rear_cups = " ".join(
                ellipse_d(px, py, 2.4, 2.1)
                for px, py in ((cx - 38 - shift, 266), (cx - 46 - shift, 278), (cx - 42 - shift, 290))
            )
            front_cups = " ".join(
                ellipse_d(px, py, 2.2, 2.0)
                for px, py in ((cx + 32 + shift * 0.5, 272), (cx + 35 + shift * 0.5, 283))
            )
            return [
                Prim(
                    d=f"{move(cx - 12, 240)} {cubic(cx - 50 - shift, 248, cx - 64 - shift, 282, cx - 44 - shift, 300)} {cubic(cx - 32 - shift, 306, cx - 24 - shift, 294, cx - 32 - shift, 284)} {cubic(cx - 36 - shift, 274, cx - 26, 258, cx - 10, 248)} Z",
                    grad=lin_grad(cx - 60, 242, cx - 10, 302, shift_hex(s.fur_primary, 0.08), shift_hex(s.fur_primary, -0.08), shift_hex(s.fur_primary, -0.24)),
                ),
                Prim(d=rear_cups, fill="#DFABA0", opacity=0.88),
                Prim(
                    d=f"{move(cx + 12, 242)} {cubic(cx + 36 + shift * 0.5, 248, cx + 48 + shift * 0.5, 276, cx + 36 + shift * 0.5, 294)} {cubic(cx + 28 + shift * 0.5, 300, cx + 22 + shift * 0.5, 290, cx + 26 + shift * 0.5, 282)} {cubic(cx + 30 + shift * 0.5, 274, cx + 22, 260, cx + 10, 250)} Z",
                    grad=lin_grad(cx + 10, 244, cx + 48, 298, shift_hex(s.fur_primary, 0.16), s.fur_primary, shift_hex(s.fur_primary, -0.16)),
                ),
                Prim(d=front_cups, fill="#F5DCD4", opacity=0.90),
            ]
        # Curled S-wave octopus tentacles with pale cream suction cups lining inner curl!
        cups = " ".join(ellipse_d(px, py, 2.5, 2.2) for px, py in (
            (cx - 44, 266), (cx - 47, 278), (cx - 42, 289),
            (cx + 44, 266), (cx + 47, 278), (cx + 42, 289),
        ))
        return [
            Prim(
                d=f"{move(cx - 20, 240)} {cubic(cx - 56, 246, cx - 64, 280, cx - 48, 298)} {cubic(cx - 38, 306, cx - 28, 296, cx - 34, 286)} {cubic(cx - 40, 276, cx - 32, 260, cx - 14, 250)} Z",
                grad=lin_grad(cx - 58, 242, cx - 14, 300, shift_hex(s.fur_primary, 0.14), s.fur_primary, shift_hex(s.fur_primary, -0.18)),
            ),
            Prim(
                d=f"{move(cx + 20, 240)} {cubic(cx + 56, 246, cx + 64, 280, cx + 48, 298)} {cubic(cx + 38, 306, cx + 28, 296, cx + 34, 286)} {cubic(cx + 40, 276, cx + 32, 260, cx + 14, 250)} Z",
                grad=lin_grad(cx + 14, 242, cx + 58, 300, shift_hex(s.fur_primary, 0.14), s.fur_primary, shift_hex(s.fur_primary, -0.18)),
            ),
            Prim(d=cups, fill="#F3D6CC", opacity=0.90),
        ]
    if sid == "raccoon":
        tp = [
            Prim(
                d=f"{move(cx - 24, hy)} {cubic(cx - 68, hy - 10, cx - 80, hy - 54, cx - 52, hy - 70)} {cubic(cx - 32, hy - 56, cx - 32, hy - 18, cx - 16, hy - 8)} Z",
                grad=lin_grad(cx - 72, hy - 70, cx - 16, hy, "#A8A4AA", s.fur_primary, shift_hex(s.fur_primary, -0.18)),
            ),
        ]
        for ox, oy, rx_r in ((-44, -20, 11.8), (-52, -38, 11.4), (-51, -55, 9.4)):
            tp.append(Prim(d=tilted_ellipse_d(cx + ox, hy + oy, rx_r, 4.8, -24), fill="#3B3540"))
        tp.append(Prim(d=tilted_ellipse_d(cx - 47, hy - 62, 6.8, 4.4, -14), fill="#3B3540"))
        return tp
    if sid == "pangolin":
        tp = [
            Prim(
                d=f"{move(cx - 22, hy - 4)} {cubic(cx - 64, hy + 2, cx - 78, hy + 28, cx - 64, hy + 42)} {cubic(cx - 46, hy + 28, cx - 34, hy + 18, cx - 16, hy + 10)} Z",
                grad=lin_grad(cx - 76, hy - 4, cx - 16, hy + 42, shift_hex(s.fur_primary, 0.16), s.fur_primary, shift_hex(s.fur_primary, -0.22)),
            ),
        ]
        # Layered overlapping beveled keratin scales down tail across side & rear views
        scale_pts = ((-34, hy + 4), (-44, hy + 12), (-52, hy + 22), (-58, hy + 32))
        for ox, oy in scale_pts:
            tp.append(Prim(d=tilted_ellipse_d(cx + ox, oy, 8.8, 5.0, -30), fill=shift_hex(s.fur_primary, -0.20)))
            tp.append(Prim(d=tilted_ellipse_d(cx + ox + 1.2, oy + 0.8, 6.8, 3.4, -30), fill=shift_hex(s.fur_primary, 0.16), opacity=0.78))
            tp.append(Prim(d=tilted_ellipse_d(cx + ox + 0.6, oy - 1.2, 5.0, 1.4, -30), fill=shift_hex(s.fur_primary, 0.34), opacity=0.45))
        return tp
    if sid == "axolotl":
        # Luminous translucent ruffled axolotl tail fin bordering soft rose tail core!
        return [
            Prim(
                d=f"{move(cx - 22, hy - 10)} {cubic(cx - 64, hy - 6, cx - 80, hy + 18, cx - 58, hy + 36)} {cubic(cx - 40, hy + 36, cx - 28, hy + 20, cx - 16, hy + 10)} Z",
                fill="#F7CFD6", opacity=0.72,
            ),
            Prim(
                d=f"{move(cx - 20, hy - 4)} {cubic(cx - 58, hy + 2, cx - 68, hy + 22, cx - 50, hy + 28)} {cubic(cx - 36, hy + 20, cx - 28, hy + 10, cx - 16, hy + 6)} Z",
                grad=lin_grad(cx - 66, hy - 4, cx - 16, hy + 28, "#F2B0BA", s.inner_ear, "#C86B7B"),
            ),
        ]
    if sid == "alpaca":
        # Fluffy rounded woolly alpaca tail puff!
        return [
            Prim(d=ellipse_d(cx - 32, hy + 2, 14.0, 17.5), fill="#DDD0BA", opacity=0.80),
            Prim(d=ellipse_d(cx - 31, hy, 12.6, 16.0), grad=rad_grad(cx - 34, hy - 5, 18.0, (0.0, "#FCF9F2", 0.98), (1.0, "#E4D8C3", 0.96))),
        ]
    if sid == "highland_cow":
        return [
            Prim(d=f"{move(cx - 22, hy - 4)} {cubic(cx - 48, hy + 4, cx - 56, hy + 28, cx - 48, hy + 44)} {cubic(cx - 42, hy + 30, cx - 34, hy + 14, cx - 18, hy + 6)} Z", grad=lin_grad(cx - 54, hy - 4, cx - 18, hy + 44, shift_hex(s.fur_primary, 0.16), s.fur_primary, shift_hex(s.fur_primary, -0.20))),
            Prim(d=ellipse_d(cx - 49, hy + 43, 6.2, 9.5), grad=rad_grad(cx - 51, hy + 40, 10.0, (0.0, shift_hex(s.fur_primary, 0.12), 0.96), (1.0, shift_hex(s.fur_primary, -0.26), 0.98))),
        ]
    if sid == "kingfisher":
        # Neat tapered kingfisher cobalt-and-rust tail wedge!
        return [
            Prim(
                d=f"{move(cx - 18, hy - 6)} {line(cx - 58, hy + 4)} {line(cx - 50, hy + 16)} {line(cx - 18, hy + 6)} Z",
                grad=lin_grad(cx - 58, hy + 4, cx - 18, hy + 6, "#4BA1AF", "#2A6572", "#1D4650"),
            ),
            Prim(d=f"{move(cx - 24, hy + 2)} {line(cx - 50, hy + 11)} {line(cx - 48, hy + 15)} {line(cx - 20, hy + 6)} Z", fill="#D67C46", opacity=0.82),
        ]
    if sid == "flamingo":
        return [
            Prim(
                d=f"{move(cx - 18, hy - 14)} {cubic(cx - 48, hy - 12, cx - 64, hy + 2, cx - 54, hy + 14)} {cubic(cx - 44, hy + 22, cx - 28, hy + 14, cx - 16, hy + 2)} Z",
                grad=lin_grad(cx - 60, hy - 14, cx - 16, hy + 18, shift_hex(s.fur_primary, 0.20), s.fur_primary, shift_hex(s.fur_primary, -0.22)),
            ),
            Prim(
                d=f"{move(cx - 32, hy - 4)} {cubic(cx - 50, hy - 2, cx - 60, hy + 6, cx - 52, hy + 12)} {cubic(cx - 42, hy + 14, cx - 32, hy + 8, cx - 26, hy + 2)} Z",
                fill=shift_hex(s.fur_primary, 0.26), opacity=0.72,
            ),
        ]
    return []


def build_v4_species_parts(s: SpeciesSpec, angle: str = "front") -> tuple[list[PartDef], dict[str, str]]:
    """Build cohesive full-body parts for a NEW v4.0 species across FRONT / 3Q / PROF / BACK."""
    sid = s.species_id
    cx = 128.0
    parts: list[PartDef] = []
    slots: dict[str, str] = {}
    suf = {"front": "", "three_quarter_right": "_3q", "profile_right": "_prof", "back": "_back"}[angle]
    tx = 9.0 if angle == "three_quarter_right" else (16.0 if angle == "profile_right" else 0.0)
    outfit_col = s.outfit_color
    hi, mid, lo = shift_hex(outfit_col, 0.16), outfit_col, shift_hex(outfit_col, -0.20)

    def add(slot: str, bone: str, prims: list[Prim], z: int | None = None) -> None:
        if not prims:
            return
        pid = f"{slot}_{sid}{suf}"
        parts.append(PartDef(pid, f"{s.display_name} {angle} {slot}", slot, bone, (128, 128), prims, base_z=z))
        slots[slot] = pid

    # Ground shadow
    add("shadow_ground", "root", [
        Prim(d=ellipse_d(cx, 318.5, 42.0, 9.5), grad=rad_grad(cx, 318.5, 42.0, (0.0, "#352233", 0.24), (1.0, "#352233", 0.0))),
    ], z=5)

    # Tail / shell / dorsal plates (behind torso for front/3q/prof; HERO foreground for sea_turtle/stego/anky back!)
    ts_prims = _species_signature_tail_or_shell(s, angle)
    ts_z = 64 if (angle == "back" and sid in ("sea_turtle", "stegosaurus", "ankylosaurus", "raccoon")) else 25
    add("tail", "tail", ts_prims, z=ts_z)

    # Bare organic master torso & flat-grounded bare legs for #08 Triceratops & #09 Octopus
    if sid == "triceratops":
        from .wardrobe.angles.triceratops_master import (
            triceratops_bare_arms as _trike_arms,
            triceratops_bare_legs_and_feet as _trike_legs,
            triceratops_bare_torso as _trike_torso,
        )

        add("leg_l", "hips", _trike_legs(s, suf.lstrip("_") or "front"), z=34)
        add("torso", "torso", _trike_torso(s, suf.lstrip("_") or "front"), z=40)
        _master_arms = _trike_arms
    elif sid == "octopus":
        from .wardrobe.angles.octopus_master import (
            octopus_bare_arms as _octo_arms,
            octopus_bare_torso as _octo_torso,
            octopus_flat_tentacle_legs as _octo_legs,
        )

        add("leg_l", "hips", _octo_legs(s, suf.lstrip("_") or "front"), z=34)
        add("torso", "torso", _octo_torso(s, suf.lstrip("_") or "front"), z=40)
        _master_arms = _octo_arms
        _octo_legs_fn = _octo_legs
    elif sid == "alpaca":
        from .wardrobe.angles.alpaca_master import (
            alpaca_bare_arms as _alpaca_arms,
            alpaca_bare_legs_and_feet as _alpaca_legs,
            alpaca_bare_torso as _alpaca_torso,
        )

        add("leg_l", "hips", _alpaca_legs(s, suf.lstrip("_") or "front"), z=34)
        add("torso", "torso", _alpaca_torso(s, suf.lstrip("_") or "front"), z=40)
        _master_arms = _alpaca_arms
        _octo_legs_fn = None
    elif sid == "t_rex":
        from .wardrobe.angles.t_rex_master import (
            trex_bare_arms as _trex_arms,
            trex_bare_legs_and_feet as _trex_legs,
            trex_bare_torso as _trex_torso,
        )

        add("leg_l", "hips", _trex_legs(s, suf.lstrip("_") or "front"), z=34)
        add("torso", "torso", _trex_torso(s, suf.lstrip("_") or "front"), z=40)
        _master_arms = _trex_arms
        _octo_legs_fn = None
    elif sid == "narwhal":
        from .wardrobe.angles.narwhal_master import (
            narwhal_bare_arms as _nw_arms,
            narwhal_bare_legs_and_feet as _nw_legs,
            narwhal_bare_torso as _nw_torso,
        )

        add("leg_l", "hips", _nw_legs(s, suf.lstrip("_") or "front"), z=34)
        add("torso", "torso", _nw_torso(s, suf.lstrip("_") or "front"), z=40)
        _master_arms = _nw_arms
        _octo_legs_fn = None
    elif sid == "stegosaurus":
        from .wardrobe.angles.stegosaurus_master import (
            stego_bare_arms as _st_arms,
            stego_bare_legs_and_feet as _st_legs,
            stego_bare_torso as _st_torso,
        )

        add("leg_l", "hips", _st_legs(s, suf.lstrip("_") or "front"), z=34)
        add("torso", "torso", _st_torso(s, suf.lstrip("_") or "front"), z=40)
        _master_arms = _st_arms
        _octo_legs_fn = None
    elif sid == "sea_turtle":
        from .wardrobe.angles.sea_turtle_master import (
            turtle_bare_arms as _tu_arms,
            turtle_bare_legs_and_feet as _tu_legs,
            turtle_bare_torso as _tu_torso,
        )

        add("leg_l", "hips", _tu_legs(s, suf.lstrip("_") or "front"), z=34)
        add("torso", "torso", _tu_torso(s, suf.lstrip("_") or "front"), z=40)
        _master_arms = _tu_arms
        _octo_legs_fn = None
    elif sid == "highland_cow":
        from .wardrobe.angles.highland_cow_master import (
            hcow_bare_arms as _hc_arms,
            hcow_bare_legs_and_feet as _hc_legs,
            hcow_bare_torso as _hc_torso,
        )

        add("leg_l", "hips", _hc_legs(s, suf.lstrip("_") or "front"), z=34)
        add("torso", "torso", _hc_torso(s, suf.lstrip("_") or "front"), z=40)
        _master_arms = _hc_arms
        _octo_legs_fn = None
    elif sid == "axolotl":
        from .wardrobe.angles.axolotl_master import (
            axolotl_bare_arms as _ax_arms,
            axolotl_bare_legs_and_feet as _ax_legs,
            axolotl_bare_torso as _ax_torso,
        )

        add("leg_l", "hips", _ax_legs(s, suf.lstrip("_") or "front"), z=34)
        add("torso", "torso", _ax_torso(s, suf.lstrip("_") or "front"), z=40)
        _master_arms = _ax_arms
        _octo_legs_fn = None
    elif sid == "blue_whale":
        from .wardrobe.angles.blue_whale_master import (
            bw_bare_arms as _bw_arms,
            bw_bare_legs_and_feet as _bw_legs,
            bw_bare_torso as _bw_torso,
        )

        add("leg_l", "hips", _bw_legs(s, suf.lstrip("_") or "front"), z=34)
        add("torso", "torso", _bw_torso(s, suf.lstrip("_") or "front"), z=40)
        _master_arms = _bw_arms
        _octo_legs_fn = None
    elif sid == "brachiosaurus":
        from .wardrobe.angles.brachiosaurus_master import (
            br_bare_arms as _br_arms,
            br_bare_legs_and_feet as _br_legs,
            br_bare_torso as _br_torso,
        )

        add("leg_l", "hips", _br_legs(s, suf.lstrip("_") or "front"), z=34)
        add("torso", "torso", _br_torso(s, suf.lstrip("_") or "front"), z=40)
        _master_arms = _br_arms
        _octo_legs_fn = None
    elif sid == "raccoon":
        from .wardrobe.angles.raccoon_master import (
            rc_bare_arms as _rc_arms,
            rc_bare_legs_and_feet as _rc_legs,
            rc_bare_torso as _rc_torso,
        )

        add("leg_l", "hips", _rc_legs(s, suf.lstrip("_") or "front"), z=34)
        add("torso", "torso", _rc_torso(s, suf.lstrip("_") or "front"), z=40)
        _master_arms = _rc_arms
        _octo_legs_fn = None
    elif sid == "atlantic_puffin":
        from .wardrobe.angles.atlantic_puffin_master import (
            pf_bare_arms as _pf_arms,
            pf_bare_legs_and_feet as _pf_legs,
            pf_bare_torso as _pf_torso,
        )

        add("leg_l", "hips", _pf_legs(s, suf.lstrip("_") or "front"), z=34)
        add("torso", "torso", _pf_torso(s, suf.lstrip("_") or "front"), z=40)
        _master_arms = _pf_arms
        _octo_legs_fn = None
    elif sid == "ankylosaurus":
        from .wardrobe.angles.ankylosaurus_master import (
            ak_bare_arms as _ak_arms,
            ak_bare_legs_and_feet as _ak_legs,
            ak_bare_torso as _ak_torso,
        )

        add("leg_l", "hips", _ak_legs(s, suf.lstrip("_") or "front"), z=34)
        add("torso", "torso", _ak_torso(s, suf.lstrip("_") or "front"), z=40)
        _master_arms = _ak_arms
        _octo_legs_fn = None
    elif sid == "parasaurolophus":
        from .wardrobe.angles.parasaurolophus_master import (
            ps_bare_arms as _ps_arms,
            ps_bare_legs_and_feet as _ps_legs,
            ps_bare_torso as _ps_torso,
        )

        add("leg_l", "hips", _ps_legs(s, suf.lstrip("_") or "front"), z=34)
        add("torso", "torso", _ps_torso(s, suf.lstrip("_") or "front"), z=40)
        _master_arms = _ps_arms
        _octo_legs_fn = None
    elif sid == "flamingo":
        from .wardrobe.angles.flamingo_master import (
            fl_bare_arms as _fl_arms,
            fl_bare_legs_and_feet as _fl_legs,
            fl_bare_torso as _fl_torso,
        )

        add("leg_l", "hips", _fl_legs(s, suf.lstrip("_") or "front"), z=34)
        add("torso", "torso", _fl_torso(s, suf.lstrip("_") or "front"), z=40)
        _master_arms = _fl_arms
        _octo_legs_fn = None
    elif sid == "kingfisher":
        from .wardrobe.angles.kingfisher_master import (
            kf_bare_arms as _kf_arms,
            kf_bare_legs_and_feet as _kf_legs,
            kf_bare_torso as _kf_torso,
        )

        add("leg_l", "hips", _kf_legs(s, suf.lstrip("_") or "front"), z=34)
        add("torso", "torso", _kf_torso(s, suf.lstrip("_") or "front"), z=40)
        _master_arms = _kf_arms
        _octo_legs_fn = None
    elif sid == "pangolin":
        from .wardrobe.angles.pangolin_master import (
            pg_bare_arms as _pg_arms,
            pg_bare_legs_and_feet as _pg_legs,
            pg_bare_torso as _pg_torso,
        )

        add("leg_l", "hips", _pg_legs(s, suf.lstrip("_") or "front"), z=34)
        add("torso", "torso", _pg_torso(s, suf.lstrip("_") or "front"), z=40)
        _master_arms = _pg_arms
        _octo_legs_fn = None
    else:
        _master_arms = None
        _octo_legs_fn = None

    # Legs & angle-coherent footwear!
    use_jeans = sid not in ("octopus", "atlantic_puffin", "flamingo", "kingfisher")
    shoe_col = s.accent_primary
    leg_prims: list[Prim] = []
    if sid == "octopus":
        pass
    elif angle in ("front", "back"):
        if sid == "octopus":
            for side in (-1, 1):
                lx = cx + side * 16.0
                leg_prims.append(Prim(d=f"{move(lx - 10, 238)} {cubic(lx - 14, 274, lx - 12, 304, lx, 312)} {cubic(lx + 12, 304, lx + 14, 274, lx + 10, 238)} Z", fill=s.fur_primary))
                leg_prims.append(Prim(d=ellipse_d(lx, 311, 12.5, 6.5), fill="#E8B8AC"))
        else:
            for side in (-1, 1):
                lx = cx + side * s.leg_dx
                lcol = "#4D6684" if use_jeans else s.fur_primary
                leg_prims.append(Prim(d=rounded_rect_d(lx - 10.5, 240, 21, 64, 8), fill=lcol))
                if use_jeans:
                    leg_prims.append(Prim(d=rounded_rect_d(lx - 12, 299, 24, 7.5, 3), fill="#D4DCE2"))
                    if sid not in ("triceratops", "alpaca", "t_rex", "narwhal", "stegosaurus", "sea_turtle", "highland_cow", "axolotl", "blue_whale", "brachiosaurus", "raccoon", "atlantic_puffin", "ankylosaurus", "parasaurolophus", "flamingo", "kingfisher", "pangolin"):
                        leg_prims.extend(draw_shoe_front(lx, 318.0, 14.0, 13.0, shoe_col) if angle == "front" else draw_shoe_back(lx, 318.0, 13.0, 13.0, shoe_col))
                else:
                    if sid not in ("atlantic_puffin", "flamingo", "kingfisher"):
                        leg_prims.append(Prim(d=ellipse_d(lx, 311.2, 13.5, 6.8), fill=s.paw_color or "#D97E44"))
    else:
        if sid == "octopus":
            # Forward-pointing curved octopus tentacle legs!
            for idx, lx in enumerate((cx - 12.0, cx + 8.0)):
                is_back = idx == 0
                tc = shift_hex(s.fur_primary, -0.16) if is_back else s.fur_primary
                tip_dx = 10.0 if is_back else 13.0
                tip_y = 310.0 if is_back else 312.0
                leg_prims.append(Prim(
                    d=f"{move(lx - 9, 240)} {cubic(lx - 11, 268, lx - 6, 298, lx + tip_dx - 9, tip_y)} {quad(lx + tip_dx + 6, tip_y + 4, lx + tip_dx + 12, tip_y - 2)} {cubic(lx + 11, 292, lx + 12, 268, lx + 9, 240)} Z",
                    fill=tc,
                ))
                leg_prims.append(Prim(d=ellipse_d(lx + tip_dx + 2.0, tip_y + 1.0, 12.0, 4.8), fill="#DDB0A4" if is_back else "#F0C8BC"))
        else:
            xs_prof = (122.0, 132.0) if (sid in ("triceratops", "alpaca", "t_rex", "narwhal", "stegosaurus", "sea_turtle", "highland_cow", "axolotl", "blue_whale", "brachiosaurus", "raccoon", "atlantic_puffin", "ankylosaurus", "parasaurolophus", "flamingo", "kingfisher", "pangolin") and angle == "profile_right") else (cx - 12.0, cx + 10.0)
            for idx, lx in enumerate(xs_prof):
                is_back = idx == 0
                lcol = ("#465C78" if use_jeans else shift_hex(s.fur_primary, -0.14)) if is_back else ("#5D7899" if use_jeans else s.fur_primary)
                if sid in ("axolotl", "blue_whale", "brachiosaurus", "raccoon", "atlantic_puffin", "ankylosaurus", "parasaurolophus", "flamingo", "kingfisher", "pangolin"):
                    ax_lx = (124.0 if is_back else 130.0) if angle == "profile_right" else (116.0 if is_back else 138.0)
                    hw_c = 6.6 if sid in ("flamingo", "kingfisher") else (8.0 if sid == "atlantic_puffin" else (9.0 if sid == "axolotl" else (9.6 if sid in ("blue_whale", "ankylosaurus") else 9.3)))
                    leg_prims.append(Prim(d=rounded_rect_d(ax_lx - hw_c, 240, hw_c * 2.0, 62.0, 7), fill=lcol))
                    if use_jeans:
                        leg_prims.append(Prim(d=rounded_rect_d(ax_lx - hw_c - 1.0, 297.0, hw_c * 2.0 + 2.0, 7.2, 3), fill="#C8D2DC"))
                    continue
                leg_prims.append(Prim(d=rounded_rect_d(lx - 10, 240, 20, 68 if sid in ("triceratops", "alpaca", "t_rex", "narwhal", "stegosaurus", "sea_turtle", "highland_cow", "axolotl", "blue_whale", "brachiosaurus", "raccoon", "atlantic_puffin", "ankylosaurus", "parasaurolophus", "flamingo", "kingfisher", "pangolin") else 64, 8), fill=lcol))
                if use_jeans:
                    leg_prims.append(Prim(d=rounded_rect_d(lx - 11.5, 301 if sid in ("triceratops", "alpaca", "t_rex", "narwhal", "stegosaurus", "sea_turtle", "highland_cow", "axolotl", "blue_whale", "brachiosaurus", "raccoon", "atlantic_puffin", "ankylosaurus", "parasaurolophus", "flamingo", "kingfisher", "pangolin") else 299, 23, 7.5, 3), fill="#C8D2DC"))
                    if sid not in ("triceratops", "alpaca", "t_rex", "narwhal", "stegosaurus", "sea_turtle", "highland_cow", "axolotl", "blue_whale", "brachiosaurus", "raccoon", "atlantic_puffin", "ankylosaurus", "parasaurolophus", "flamingo", "kingfisher", "pangolin"):
                        leg_prims.extend(draw_shoe_3q_right(lx + 4.0, 316.0 if is_back else 318.0, 15.5, 12.5, 0.0, shift_hex(shoe_col, -0.12) if is_back else shoe_col))
                else:
                    if sid not in ("atlantic_puffin", "flamingo", "kingfisher"):
                        leg_prims.append(Prim(d=ellipse_d(lx + 4.0, 310.0 if is_back else 311.2, 14.0, 6.8), fill=s.paw_color or "#D97E44"))
    add("bottoms", "hips", leg_prims, z=38)

    # Torso & natural S-curve coat/knitwear silhouette!
    ny = s.neck_y
    sh = s.shoulder_hw * (0.90 if angle != "front" else 1.0)
    hh = s.hip_hw
    hem_y = s.crotch_y + 10.0
    if angle == "profile_right":
        torso_d = (
            f"{move(cx - 14, ny)} "
            f"{cubic(cx - 26, s.shoulder_y + 12, cx - 29, 210, cx - 24, hem_y)} "
            f"{quad(cx + 4, hem_y + 6, cx + 28, hem_y)} "
            f"{cubic(cx + 31, 218, cx + 34, s.shoulder_y + 20, cx + 14, ny)} Z"
        )
    elif angle == "three_quarter_right":
        torso_d = (
            f"{move(cx - 18, ny)} "
            f"{cubic(cx - sh - 2, s.shoulder_y + 2, cx - hh + 4, 206, cx - hh - 3, hem_y)} "
            f"{quad(cx + 8, hem_y + 7, cx + hh + 5, hem_y)} "
            f"{cubic(cx + hh + 8, 212, cx + sh + 6, s.shoulder_y + 10, cx + 18, ny)} Z"
        )
    else:
        torso_d = (
            f"{move(cx - 22, ny)} {cubic(cx - sh - 4, s.shoulder_y, cx - hh - 2, 214, cx - hh, hem_y)} "
            f"{quad(cx, hem_y + 8, cx + hh, hem_y)} "
            f"{cubic(cx + hh + 2, 214, cx + sh + 4, s.shoulder_y, cx + 22, ny)} Z"
        )
    t_prims = [
        Prim(d=torso_d, grad=lin_grad(cx - hh, ny, cx + hh, hem_y, hi, mid, lo)),
        Prim(d=f"{move(cx - 18, ny)} {quad(cx + tx * 0.3, ny + 14, cx + 18, ny)} Z", fill="#3E2735", opacity=0.20),
    ]
    if angle != "back":
        # Cozy center detail (buttons / bib clasps / Breton stripes / kimono wrap)
        if s.default_outfit == "breton_tee":
            for sy_b in range(int(ny + 18), int(hem_y - 10), 16):
                t_prims.append(Prim(d=rounded_rect_d(cx - hh + 4, sy_b, (hh - 4) * 2, 5.5, 2.5), fill="#F2E9DB", opacity=0.88))
        elif s.default_outfit == "fisherman_cable_knit":
            for ox in (-16, -6, 6, 16):
                t_prims.append(Prim(d=f"{move(cx + ox, ny + 14)} {line(cx + ox, hem_y - 8)}", stroke="#C8B9A0", sw=2.6, opacity=0.55))
        elif s.default_outfit == "serape_poncho":
            for sy_b, sc in ((hem_y - 26, "#DFAE62"), (hem_y - 18, "#4D7A6C"), (hem_y - 10, "#F2E7D5")):
                t_prims.append(Prim(d=rounded_rect_d(cx - hh + 2, sy_b, (hh - 2) * 2, 5.5, 2), fill=sc))
        elif s.default_outfit == "denim_overalls":
            t_prims.append(Prim(d=rounded_rect_d(cx - 18, ny + 16, 36, hem_y - ny - 16, 6), fill="#465E7D"))
            t_prims.append(Prim(d=ellipse_d(cx - 13, ny + 22, 3.0, 3.0), fill="#DFAE62"))
            t_prims.append(Prim(d=ellipse_d(cx + 13, ny + 22, 3.0, 3.0), fill="#DFAE62"))
        elif s.default_outfit == "kimono_haori":
            t_prims.append(Prim(d=f"{move(cx - 14, ny)} {line(cx + 12, hem_y)}", stroke="#DFAE62", sw=4.0))
    add("outfit_base", "torso", t_prims, z=50)

    # Arms (naturally draped curved sleeves with knitted cuffs matching v3.2 flagship polish!)
    if _master_arms is not None:
        m_arms = _master_arms(s, suf.lstrip("_") or "front")
        add("arm_l", "arm_l", [p for p in m_arms if p.bone_id == "arm_l"], z=54)
        add("arm_r", "arm_r", [p for p in m_arms if p.bone_id == "arm_r"], z=42 if angle == "three_quarter_right" else 54)
    elif angle in ("front", "back"):
        for side in (-1, 1):
            sx = cx + side * (sh - 2.0)
            sy = s.shoulder_y + 5.0
            ex = sx + side * 12.0
            ey_a = sy + 26.0
            wx = sx + side * 15.0
            wy = sy + 50.0
            arm_d = (
                f"{move(sx - side * 4.0, sy - 2.0)} "
                f"{cubic(sx + side * 12.0, sy + 2.0, ex + side * 12.0, ey_a, wx + side * 8.5, wy)} "
                f"{line(wx - side * 8.5, wy)} "
                f"{cubic(ex - side * 6.0, ey_a + 2.0, sx - side * 6.0, sy + 22.0, sx - side * 4.0, sy - 2.0)} Z"
            )
            add("arm_l" if side < 0 else "arm_r", "arm_l" if side < 0 else "arm_r", [
                Prim(d=arm_d, grad=lin_grad(sx - 8, sy, wx + 8, wy, hi, mid, lo)),
                Prim(d=rounded_rect_d(wx - 9.5, wy - 5.0, 19.0, 6.2, 3.0), fill=lo),
                Prim(d=ellipse_d(wx, wy + 5.5, 8.6, 8.0), fill=s.eff_paw),
            ], z=54)
    elif angle == "three_quarter_right":
        sy_a = s.shoulder_y + 5.0
        if s.is_bird:
            add("arm_r", "arm_r", [
                Prim(d=f"{move(cx + 16, sy_a + 6)} {cubic(cx + 30, sy_a + 24, cx + 26, sy_a + 44, cx + 14, sy_a + 42)} Z", fill=shift_hex(s.fur_primary, -0.18)),
            ], z=42)
            add("arm_l", "arm_l", [
                Prim(d=f"{move(cx - 22, sy_a + 4)} {cubic(cx - 34, sy_a + 28, cx - 14, sy_a + 52, cx + 6, sy_a + 32)} {cubic(cx + 10, sy_a + 18, cx - 6, sy_a, cx - 22, sy_a + 4)} Z", grad=lin_grad(cx - 28, sy_a, cx + 8, sy_a + 50, shift_hex(s.fur_primary, 0.14), s.fur_primary, shift_hex(s.fur_primary, -0.18))),
            ], z=54)
        else:
            # Far recessed arm peeking forward-right behind torso (`z=42`)
            add("arm_r", "arm_r", [
                Prim(d=f"{move(cx + sh - 6, sy_a)} {cubic(cx + sh + 6, sy_a + 16, cx + sh + 8, sy_a + 34, cx + sh + 4, sy_a + 48)} {line(cx + sh - 8, sy_a + 48)} {cubic(cx + sh - 8, sy_a + 30, cx + sh - 12, sy_a + 16, cx + sh - 14, sy_a)} Z", fill=shift_hex(mid, -0.16)),
                Prim(d=ellipse_d(cx + sh - 1, sy_a + 52, 7.6, 7.2), fill=shift_hex(s.eff_paw, -0.14)),
            ], z=42)
            # Near draped curved arm on turned left shoulder
            nx_s = cx - sh * 0.56
            add("arm_l", "arm_l", [
                Prim(d=f"{move(nx_s - 7, sy_a - 2)} {cubic(nx_s - 14, sy_a + 16, nx_s - 10, sy_a + 34, nx_s + 2, sy_a + 50)} {line(nx_s + 17, sy_a + 49)} {cubic(nx_s + 10, sy_a + 30, nx_s + 11, sy_a + 14, nx_s + 7, sy_a - 2)} Z", grad=lin_grad(nx_s - 12, sy_a, nx_s + 16, sy_a + 50, hi, mid, lo)),
                Prim(d=rounded_rect_d(nx_s + 0.5, sy_a + 45, 18.0, 5.8, 2.8), fill=lo),
                Prim(d=ellipse_d(nx_s + 10.0, sy_a + 55, 8.6, 8.0), fill=s.eff_paw),
            ], z=54)
    else:
        sy_a = s.shoulder_y + 5.0
        if s.is_bird:
            add("arm_l", "arm_l", [
                Prim(d=f"{move(cx - 12, sy_a + 6)} {cubic(cx - 24, sy_a + 32, cx - 6, sy_a + 56, cx + 14, sy_a + 34)} {cubic(cx + 16, sy_a + 18, cx + 4, sy_a + 2, cx - 12, sy_a + 6)} Z", fill=shift_hex(s.fur_primary, -0.10)),
            ], z=54)
        else:
            add("arm_l", "arm_l", [
                Prim(d=f"{move(cx - 12, sy_a - 1)} {cubic(cx - 22, sy_a + 16, cx - 18, sy_a + 34, cx - 4, sy_a + 50)} {line(cx + 12, sy_a + 48)} {cubic(cx + 2, sy_a + 30, cx + 3, sy_a + 14, cx + 4, sy_a - 1)} Z", grad=lin_grad(cx - 20, sy_a, cx + 12, sy_a + 50, hi, mid, lo)),
                Prim(d=rounded_rect_d(cx - 5.5, sy_a + 44, 18.5, 5.8, 2.8), fill=lo),
                Prim(d=ellipse_d(cx + 4.5, sy_a + 54, 8.6, 8.0), fill=s.eff_paw),
            ], z=54)

    # Bespoke Mirror v4.2 zoological head, snout, beak, brow, crest & ear sculptures!
    hl = build_v4_head_layers(s, angle)
    if sid == "narwhal" and angle != "back":
        add("ears_front", "head", hl["ears_back"], z=68)
    else:
        add("ears_back", "head", hl["ears_back"], z=58)
    add("head", "head", hl["head"], z=60)
    if sid in ("alpaca", "highland_cow", "raccoon"):
        mark_clean = [p for p in hl["markings"] if p.bone_id not in ("__alpaca_ears_marker__", "__alpaca_front_ear__", "__hcow_front_horn__", "__raccoon_front_ear__")]
        front_ears = [
            Prim(d=p.d, fill=p.fill, grad=p.grad, opacity=p.opacity, bone_id="head")
            for p in hl["markings"]
            if p.bone_id in ("__alpaca_front_ear__", "__hcow_front_horn__", "__raccoon_front_ear__")
        ]
        add("markings", "head", mark_clean, z=64)
        if front_ears:
            add("ears_front", "head", front_ears, z=68)
    else:
        add("markings", "head", hl["markings"], z=64)
    if angle != "back":
        add("eyes", "eyes", hl["eyes"], z=90)
        add("nose_muzzle", "nose_muzzle", hl["nose_muzzle"], z=110)

    return parts, slots
