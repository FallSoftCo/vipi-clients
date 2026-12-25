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
from .schema import CREAM_HI, INK_LIGHT, PartDef, Prim, lin_grad, rad_grad, shift_hex
from .species_registry import SpeciesSpec


def _hex_shell(cx: float, cy: float, rx: float, ry: float, col: str) -> list[Prim]:
    """Sculpted hexagonal sea-turtle carapace shell with warm amber-olive scutes."""
    d_outer = ellipse_d(cx, cy, rx, ry)
    prims = [
        Prim(d=d_outer, grad=lin_grad(cx - rx, cy - ry, cx + rx, cy + ry, shift_hex(col, 0.22), col, shift_hex(col, -0.22))),
        Prim(d=ellipse_d(cx, cy, rx * 0.80, ry * 0.80), fill=shift_hex(col, -0.14)),
    ]
    for oy in (-ry * 0.42, 0.0, ry * 0.42):
        w = rx * (0.48 if oy == 0 else 0.36)
        h = ry * 0.20
        d_hex = (
            f"{move(cx - w, cy + oy)} {line(cx - w * 0.5, cy + oy - h)} {line(cx + w * 0.5, cy + oy - h)} "
            f"{line(cx + w, cy + oy)} {line(cx + w * 0.5, cy + oy + h)} {line(cx - w * 0.5, cy + oy + h)} Z"
        )
        prims.append(Prim(d=d_hex, fill=shift_hex(col, 0.14), opacity=0.82))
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


def _narwhal_tusk(bx: float, by: float, tip_x: float, tip_y: float) -> list[Prim]:
    dx, dy = tip_x - bx, tip_y - by
    length = max(1.0, math.hypot(dx, dy))
    nx, ny = -dy / length, dx / length
    w = 6.2
    d = f"{move(bx + nx * w, by + ny * w)} {line(tip_x, tip_y)} {line(bx - nx * w, by - ny * w)} Z"
    prims = [
        Prim(d=d, grad=lin_grad(bx, by, tip_x, tip_y, "#F7F1E4", "#DFCEB2", "#C4AF8C")),
    ]
    for frac in (0.20, 0.40, 0.60, 0.80):
        px = bx + dx * frac
        py = by + dy * frac
        hw = w * (1.0 - frac * 0.88)
        prims.append(Prim(
            d=f"{move(px + nx * hw, py + ny * hw)} {line(px - nx * hw + dx * 0.04, py - ny * hw + dy * 0.04)}",
            stroke="#9C8362", sw=1.5, opacity=0.72,
        ))
    return prims


def _axolotl_gills(cx: float, cy: float, side: int, scale: float = 1.0) -> list[Prim]:
    prims: list[Prim] = []
    for ang, ln in ((-32, 26), (-4, 30), (24, 24)):
        r = math.radians(ang)
        ex = cx + side * (44.0 + math.cos(r) * ln * scale)
        ey = cy + math.sin(r) * ln * scale
        sx = cx + side * 38.0
        sy = cy + math.sin(r) * 10.0 * scale
        prims.append(Prim(
            d=f"{move(sx, sy - 3.5)} {cubic(sx + side * 14, sy - 6, ex - side * 8, ey - 7, ex, ey)} {cubic(ex - side * 4, ey + 7, sx + side * 12, sy + 6, sx, sy + 3.5)} Z",
            grad=lin_grad(sx, sy, ex, ey, "#DF7A86", "#C85C6C"),
        ))
    return prims


def _species_signature_head_back(s: SpeciesSpec, angle: str) -> list[Prim]:
    """Signature species overlays drawn behind head (`z=58-59`) for FRONT / 3Q / PROF / BACK."""
    sid = s.species_id
    cx = 128.0
    prims: list[Prim] = []
    if sid == "axolotl":
        if angle == "front":
            prims.extend(_axolotl_gills(cx, 118.0, -1))
            prims.extend(_axolotl_gills(cx, 118.0, 1))
        elif angle == "three_quarter_right":
            prims.extend(_axolotl_gills(cx - 2, 118.0, -1, 1.0))
            prims.extend(_axolotl_gills(cx + 2, 118.0, 1, 0.72))
        elif angle == "profile_right":
            prims.extend(_axolotl_gills(cx - 10, 118.0, -1, 0.96))
        else:
            prims.extend(_axolotl_gills(cx, 118.0, -1))
            prims.extend(_axolotl_gills(cx, 118.0, 1))
    elif sid == "triceratops":
        # Iconic scalloped ochre-terracotta neck frill!
        pts: list[tuple[float, float]] = []
        frill_cx = cx - (6.0 if angle == "three_quarter_right" else 14.0 if angle == "profile_right" else 0.0)
        frill_rx = 58.0 if angle in ("front", "back") else 48.0 if angle == "three_quarter_right" else 36.0
        for i in range(9):
            ang = math.radians(-185 + i * (190.0 / 8.0))
            r_x = frill_rx * (1.06 if i % 2 == 0 else 0.94)
            r_y = 58.0 * (1.06 if i % 2 == 0 else 0.94)
            pts.append((frill_cx + math.cos(ang) * r_x, 112.0 + math.sin(ang) * r_y))
        d = move(*pts[0]) + " " + " ".join(line(*p) for p in pts[1:]) + f" {line(frill_cx, 146)} Z"
        prims.append(Prim(d=d, grad=lin_grad(frill_cx - frill_rx, 50, frill_cx + frill_rx, 146, shift_hex(s.fur_primary, 0.16), s.fur_primary, shift_hex(s.fur_primary, -0.18))))
        # Decorative cream spots on frill rim
        for i in (1, 3, 5, 7):
            px, py = pts[i]
            prims.append(Prim(d=ellipse_d(frill_cx + (px - frill_cx) * 0.78, 112 + (py - 112) * 0.78, 4.2, 4.2), fill=s.accent_secondary, opacity=0.80))
    elif sid == "parasaurolophus":
        # Sweeping iconic curved teal-and-cream head crest!
        if angle == "front":
            prims.append(Prim(d=f"{move(118, 86)} {cubic(112, 44, 126, 26, 134, 42)} {cubic(138, 56, 138, 72, 136, 86)} Z", grad=lin_grad(114, 28, 138, 86, shift_hex(s.fur_primary, 0.18), s.fur_primary, s.accent_primary)))
        elif angle in ("three_quarter_right", "profile_right"):
            sh = -6.0 if angle == "three_quarter_right" else -10.0
            prims.append(Prim(d=f"{move(124 + sh, 74)} {cubic(104 + sh, 40, 66 + sh, 40, 62 + sh, 64)} {cubic(78 + sh, 62, 102 + sh, 70, 114 + sh, 88)} Z", grad=lin_grad(64 + sh, 40, 126 + sh, 86, s.accent_primary, s.fur_primary, shift_hex(s.fur_primary, -0.18))))
        else:
            prims.append(Prim(d=f"{move(118, 88)} {cubic(112, 34, 144, 34, 138, 88)} Z", grad=lin_grad(116, 34, 140, 88, s.accent_primary, s.fur_primary)))
    elif sid == "highland_cow":
        # Iconic curved cream horns!
        for side in (-1, 1):
            if angle == "profile_right" and side > 0:
                continue
            hx = cx + side * (36.0 if angle in ("front", "back") else 28.0)
            prims.append(Prim(
                d=f"{move(hx, 82)} {cubic(hx + side * 24, 78, hx + side * 34, 52, hx + side * 22, 42)} {cubic(hx + side * 20, 56, hx + side * 12, 68, hx - side * 4, 72)} Z",
                grad=lin_grad(hx, 42, hx + side * 28, 82, "#F6EEDB", "#D9C39E"),
            ))
    elif sid == "stegosaurus" and angle in ("front", "back"):
        for ox, oy, ang in ((-16, 62, -16), (0, 52, 0), (16, 62, 16)):
            prims.append(_stego_plate(cx + ox, oy, 13.0, ang, s.accent_primary))
    elif sid == "t_rex" and angle in ("three_quarter_right", "profile_right"):
        for ox, oy in ((-24, 74), (-32, 92), (-36, 110)):
            prims.append(Prim(d=tilted_ellipse_d(cx + ox, oy, 6.0, 4.0, -35), fill=s.accent_primary))
    elif sid == "narwhal":
        if angle == "front":
            prims.extend(_narwhal_tusk(128.0, 74.0, 128.0, 22.0))
        elif angle in ("three_quarter_right", "profile_right"):
            prims.extend(_narwhal_tusk(148.0, 82.0, 188.0, 32.0))
        else:
            prims.extend(_narwhal_tusk(128.0, 74.0, 128.0, 26.0))
    return prims


def _species_signature_head_front(s: SpeciesSpec, angle: str) -> list[Prim]:
    """Signature face/crown overlays drawn ON TOP of head (`z=64-82`) for iconic silhouette reading!"""
    sid = s.species_id
    cx = 128.0
    prims: list[Prim] = []
    if sid == "triceratops":
        # 3 cream horns!
        if angle == "front":
            for side in (-1, 1):
                prims.append(Prim(d=f"{move(cx + side * 24, 88)} {line(cx + side * 34, 62)} {line(cx + side * 14, 84)} Z", fill="#F4EAD5"))
            prims.append(Prim(d=f"{move(cx - 6, 124)} {line(cx, 108)} {line(cx + 6, 124)} Z", fill="#F4EAD5"))
        elif angle in ("three_quarter_right", "profile_right"):
            prims.append(Prim(d=f"{move(cx + 12, 86)} {line(cx + 38, 60)} {line(cx + 22, 90)} Z", fill="#F4EAD5"))
            prims.append(Prim(d=f"{move(cx + 38, 122)} {line(cx + 52, 106)} {line(cx + 46, 128)} Z", fill="#F4EAD5"))
    elif sid == "highland_cow":
        # Shaggy copper-auburn fringe bangs across the forehead!
        fx = cx + (6.0 if angle == "three_quarter_right" else 0.0)
        if angle != "back":
            prims.append(Prim(
                d=f"{move(fx - 38, 88)} {quad(fx - 26, 114, fx - 14, 98)} {quad(fx - 4, 118, fx + 6, 98)} {quad(fx + 16, 116, fx + 26, 98)} {quad(fx + 36, 112, fx + 38, 86)} {cubic(fx + 22, 62, fx - 22, 62, fx - 38, 88)} Z",
                grad=lin_grad(fx - 36, 66, fx + 36, 116, shift_hex(s.fur_primary, 0.16), s.fur_primary, shift_hex(s.fur_primary, -0.16)),
            ))
    elif sid == "alpaca":
        # Fluffy cloud-cream fleece crown & puffy side cheeks!
        fx = cx + (4.0 if angle == "three_quarter_right" else 0.0)
        for ox, oy, rx, ry in ((-18, 70, 16, 13), (0, 64, 19, 15), (18, 70, 16, 13)):
            prims.append(Prim(d=ellipse_d(fx + ox, oy, rx, ry), fill="#FAF6EE"))
    elif sid == "octopus":
        # Soft sunlit coral mantle spots!
        fx = cx + (8.0 if angle == "three_quarter_right" else 0.0)
        for ox, oy, r in ((-18, 82, 5.2), (16, 78, 6.2), (24, 94, 4.0), (-26, 98, 3.8)):
            prims.append(Prim(d=ellipse_d(fx + ox, oy, r, r * 0.85), fill="#E9B8AC", opacity=0.68))
    elif sid == "brachiosaurus":
        # Warm terracotta dappled spots + cream brow highlight!
        for ox, oy, rx, ry in ((-18, 86, 5.2, 4.0), (14, 78, 6.0, 4.6), (22, 96, 4.4, 3.4), (-22, 102, 3.8, 3.0)):
            prims.append(Prim(d=ellipse_d(cx + ox, oy, rx, ry), fill="#C97852", opacity=0.68))
    elif sid == "raccoon" and angle != "back":
        fx = cx + (4.0 if angle == "three_quarter_right" else 0.0)
        for ex, rw in ((fx - 20.0, 14.5), (fx + 20.0, 14.5 if angle == "front" else 11.5)):
            prims.append(Prim(d=tilted_ellipse_d(ex, s.eye_y, rw, 11.5, -8 if ex < fx else 8), fill="#3B3540", opacity=0.92))
    elif sid == "atlantic_puffin" and angle != "back":
        fx = cx + (10.0 if angle == "three_quarter_right" else 0.0)
        prims.append(Prim(d=ellipse_d(fx, s.eye_y + 6, 30, 26), fill="#F7F2E8"))
    elif sid == "blue_whale" and angle != "back":
        fx = cx + (8.0 if angle == "three_quarter_right" else 0.0)
        prims.append(Prim(d=ellipse_d(fx, 146, 30, 12), fill="#ECE8E0", opacity=0.92))
        for ox in (-12, -4, 4, 12):
            prims.append(Prim(d=f"{move(fx + ox, 138)} {line(fx + ox, 155)}", stroke="#8CA0B2", sw=1.3, opacity=0.55))
    elif sid == "kingfisher" and angle != "back":
        fx = cx + (8.0 if angle == "three_quarter_right" else 0.0)
        # Signature cream throat bib + burnt-ochre cheek flashes + feathered crest!
        prims.append(Prim(d=f"{move(fx - 18, 68)} {quad(fx - 10, 46, fx, 58)} {quad(fx + 10, 42, fx + 18, 60)} {quad(fx + 24, 52, fx + 22, 70)} Z", fill="#2D6A78"))
        prims.append(Prim(d=ellipse_d(fx, 144, 24, 14), fill="#F6EFE2"))
        prims.append(Prim(d=ellipse_d(fx - 26, 122, 10, 8), fill="#D67C46", opacity=0.90))
        prims.append(Prim(d=ellipse_d(fx + 26, 122, 10, 8), fill="#D67C46", opacity=0.90))
    elif sid == "flamingo" and angle != "back":
        fx = cx + (8.0 if angle == "three_quarter_right" else 0.0)
        prims.append(Prim(d=ellipse_d(fx, 126, 24, 16), fill="#F7DCE0", opacity=0.72))
    elif sid == "pangolin":
        if angle == "back":
            for row_y in range(86, 150, 14):
                for ox in (-18, -6, 6, 18):
                    prims.append(Prim(d=ellipse_d(cx + ox, row_y, 7.2, 5.2), fill=shift_hex(s.fur_primary, -0.14 if (row_y // 14) % 2 else 0.08)))
        else:
            # Crown scalloped scale cap peeking over forehead so Pangolin reads immediately in FRONT/3Q!
            for ox, oy in ((-22, 82), (-8, 76), (8, 76), (22, 82), (-14, 88), (0, 86), (14, 88)):
                prims.append(Prim(d=ellipse_d(cx + ox, oy, 8.2, 5.6), fill=shift_hex(s.fur_primary, -0.16), opacity=0.82))
    return prims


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
            return [_stego_plate(cx, py, 14.0, 0, s.accent_primary) for py in (176, 198, 220, 240)]
        plates = [_stego_plate(cx - 28, 182, 13, -38, s.accent_primary), _stego_plate(cx - 34, 206, 15, -52, s.accent_primary), _stego_plate(cx - 32, 232, 12, -62, s.accent_primary)]
        tail = [
            Prim(d=f"{move(cx - 24, hy - 8)} {cubic(cx - 62, hy - 4, cx - 80, hy + 18, cx - 72, hy + 30)} {cubic(cx - 56, hy + 18, cx - 36, hy + 12, cx - 18, hy + 8)} Z", fill=s.fur_primary),
            Prim(d=f"{move(cx - 66, hy + 18)} {line(cx - 80, hy + 8)} {line(cx - 72, hy + 26)} Z", fill="#F2EAD8"),
            Prim(d=f"{move(cx - 58, hy + 22)} {line(cx - 72, hy + 34)} {line(cx - 62, hy + 30)} Z", fill="#F2EAD8"),
        ]
        return plates + tail
    if sid == "ankylosaurus":
        if angle == "back":
            return [
                Prim(d=ellipse_d(cx, 208, 42, 42), grad=lin_grad(cx - 42, 166, cx + 42, 250, shift_hex(s.fur_primary, 0.14), s.fur_primary, shift_hex(s.fur_primary, -0.22))),
                *[Prim(d=rounded_rect_d(cx - 30, py, 60, 8, 4), fill=shift_hex(s.fur_primary, -0.20)) for py in (180, 198, 216, 232)],
            ]
        return [
            Prim(d=f"{move(cx - 26, hy - 6)} {cubic(cx - 58, hy - 4, cx - 72, hy + 10, cx - 68, hy + 18)} {cubic(cx - 54, hy + 16, cx - 36, hy + 14, cx - 22, hy + 6)} Z", fill=s.fur_primary),
            Prim(d=ellipse_d(cx - 70, hy + 14, 10.5, 8.5), fill=shift_hex(s.fur_primary, -0.18)),
        ]
    if sid == "t_rex":
        return [Prim(d=f"{move(cx - 24, hy - 14)} {cubic(cx - 66, hy - 8, cx - 86, hy + 16, cx - 74, hy + 28)} {cubic(cx - 52, hy + 14, cx - 34, hy + 12, cx - 18, hy + 8)} Z", fill=s.fur_primary)]
    if sid == "brachiosaurus":
        return [Prim(d=f"{move(cx - 24, hy - 8)} {cubic(cx - 64, hy + 4, cx - 82, hy + 28, cx - 76, hy + 38)} {cubic(cx - 56, hy + 24, cx - 34, hy + 14, cx - 18, hy + 8)} Z", fill=s.fur_primary)]
    if sid == "blue_whale" or sid == "narwhal":
        return [
            Prim(d=f"{move(cx - 24, hy - 4)} {cubic(cx - 54, hy - 2, cx - 66, hy - 22, cx - 74, hy - 20)} {cubic(cx - 64, hy - 4, cx - 58, hy + 10, cx - 44, hy + 12)} Z", fill=s.fur_primary),
            Prim(d=f"{move(cx - 62, hy - 12)} {cubic(cx - 74, hy - 32, cx - 84, hy - 26, cx - 72, hy - 10)} {cubic(cx - 84, hy + 4, cx - 70, hy + 10, cx - 58, hy - 6)} Z", fill=shift_hex(s.fur_primary, -0.14)),
        ]
    if sid == "octopus":
        return [
            Prim(d=f"{move(cx - 20, 242)} {cubic(cx - 54, 248, cx - 58, 286, cx - 38, 294)} {cubic(cx - 28, 282, cx - 30, 260, cx - 12, 250)} Z", fill=s.fur_primary),
            Prim(d=f"{move(cx + 20, 242)} {cubic(cx + 54, 248, cx + 58, 286, cx + 38, 294)} {cubic(cx + 28, 282, cx + 30, 260, cx + 12, 250)} Z", fill=s.fur_primary),
        ]
    if sid == "raccoon":
        tp = [Prim(d=f"{move(cx - 24, hy)} {cubic(cx - 68, hy - 10, cx - 80, hy - 54, cx - 52, hy - 70)} {cubic(cx - 32, hy - 56, cx - 32, hy - 18, cx - 16, hy - 8)} Z", fill=s.fur_primary)]
        for ox, oy in ((-44, -20), (-52, -38), (-54, -56)):
            tp.append(Prim(d=tilted_ellipse_d(cx + ox, hy + oy, 11.5, 4.4, -24), fill="#3B3540"))
        return tp
    if sid == "pangolin":
        return [
            Prim(d=f"{move(cx - 22, hy - 4)} {cubic(cx - 64, hy + 2, cx - 78, hy + 28, cx - 64, hy + 42)} {cubic(cx - 46, hy + 28, cx - 34, hy + 18, cx - 16, hy + 10)} Z", fill=s.fur_primary),
        ]
    if sid == "axolotl":
        return [Prim(d=f"{move(cx - 20, hy - 4)} {cubic(cx - 64, hy + 4, cx - 74, hy + 24, cx - 50, hy + 28)} {cubic(cx - 36, hy + 20, cx - 28, hy + 10, cx - 16, hy + 6)} Z", fill=s.inner_ear)]
    if sid == "flamingo":
        return [Prim(d=ellipse_d(cx - 22, hy - 4, 16, 12), fill=shift_hex(s.fur_primary, 0.14))]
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

    # Legs & angle-coherent footwear!
    use_jeans = sid not in ("octopus", "atlantic_puffin", "flamingo", "kingfisher")
    shoe_col = s.accent_primary
    leg_prims: list[Prim] = []
    if angle in ("front", "back"):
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
                    leg_prims.extend(draw_shoe_front(lx, 318.0, 14.0, 13.0, shoe_col) if angle == "front" else draw_shoe_back(lx, 318.0, 13.0, 13.0, shoe_col))
                else:
                    leg_prims.append(Prim(d=ellipse_d(lx, 313, 13.5, 6.8), fill=s.paw_color or "#D97E44"))
    else:
        for idx, lx in enumerate((cx - 12.0, cx + 10.0)):
            is_back = idx == 0
            lcol = ("#465C78" if use_jeans else shift_hex(s.fur_primary, -0.14)) if is_back else ("#5D7899" if use_jeans else s.fur_primary)
            leg_prims.append(Prim(d=rounded_rect_d(lx - 10, 240, 20, 64, 8), fill=lcol))
            if use_jeans:
                leg_prims.append(Prim(d=rounded_rect_d(lx - 11.5, 299, 23, 7.5, 3), fill="#C8D2DC"))
                leg_prims.extend(draw_shoe_3q_right(lx + 4.0, 316.0 if is_back else 318.0, 15.5, 12.5, 0.0, shift_hex(shoe_col, -0.12) if is_back else shoe_col))
            else:
                leg_prims.append(Prim(d=ellipse_d(lx + 4.0, 313.0 if is_back else 315.0, 14.0, 6.8), fill=s.paw_color or "#D97E44"))
    add("bottoms", "hips", leg_prims, z=38)

    # Torso & natural S-curve coat/knitwear silhouette!
    ny = s.neck_y
    sh = s.shoulder_hw * (0.90 if angle != "front" else 1.0)
    hh = s.hip_hw
    hem_y = s.crotch_y + 10.0
    if angle in ("three_quarter_right", "profile_right"):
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
    if angle in ("front", "back"):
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
    else:
        add("arm_l", "arm_l", [
            Prim(d=f"{move(cx - 18, s.shoulder_y + 5)} {cubic(cx - 28, s.shoulder_y + 24, cx - 18, s.shoulder_y + 40, cx - 4, s.shoulder_y + 54)} {line(cx + 12, s.shoulder_y + 52)} {cubic(cx + 4, s.shoulder_y + 34, cx + 2, s.shoulder_y + 18, cx - 4, s.shoulder_y + 5)} Z", grad=lin_grad(cx - 24, s.shoulder_y, cx + 12, s.shoulder_y + 54, hi, mid, lo)),
            Prim(d=ellipse_d(cx + 4, s.shoulder_y + 56, 8.8, 8.2), fill=s.eff_paw),
        ], z=54)

    # Signature species head-back features (frills, gills, horns, crests, tusks, dorsal plates!)
    add("ears_back", "head", _species_signature_head_back(s, angle), z=58)

    # Cranium
    ht, hc, rx = s.head_top_y, s.head_y_cheek, s.head_rx_cheek
    head_d = (
        f"{move(cx, ht)} "
        f"{cubic(cx + rx * 0.72, ht, cx + rx, s.head_y_upper, cx + rx * 0.96, hc)} "
        f"{cubic(cx + rx * 0.98, s.head_y_jaw, cx + rx * 0.6, s.chin_y, cx, s.chin_y)} "
        f"{cubic(cx - rx * 0.6, s.chin_y, cx - rx * 0.98, s.head_y_jaw, cx - rx * 0.96, hc)} "
        f"{cubic(cx - rx, s.head_y_upper, cx - rx * 0.72, ht, cx, ht)} Z"
    )
    add("head", "head", [
        Prim(d=head_d, grad=lin_grad(cx - rx * 0.7, ht, cx + rx * 0.8, s.chin_y, shift_hex(s.fur_primary, 0.16), s.fur_primary, shift_hex(s.fur_primary, -0.14))),
    ], z=60)

    # Signature head-front features (horns, bangs, fleece, spots, puffin mask, whale pleats, pangolin scales!)
    add("markings", "head", _species_signature_head_front(s, angle), z=64)

    # Eyes, beaks/snouts & calm editorial smiles (skipped in BACK view!)
    if angle != "back":
        ey = s.eye_y
        e_prims: list[Prim] = []
        eye_xs = [cx - s.eye_dx, cx + s.eye_dx] if angle == "front" else ([cx - 2.0, cx + 24.0] if angle == "three_quarter_right" else [cx + 18.0])
        for idx, ex in enumerate(eye_xs):
            sc = 0.86 if (angle == "three_quarter_right" and idx == 1) else 1.0
            er = 6.8 * s.eye_scale * sc
            e_prims.append(Prim(d=ellipse_d(ex, ey, er, er * 1.02), fill="#33202E"))
            e_prims.append(Prim(d=ellipse_d(ex - 1.6 * sc, ey - 1.8 * sc, 1.6 * sc, 1.4 * sc), fill=CREAM_HI, opacity=0.84))
            e_prims.append(Prim(d=f"{move(ex - er - 1, ey - 1.2)} {quad(ex, ey - er - 1.2, ex + er + 1, ey - 1.2)}", stroke=INK_LIGHT, sw=2.0))
        # Subtle warm watercolor cheek blushes matching v3.2 universe!
        if angle == "front":
            for side in (-1, 1):
                bx = cx + side * (s.eye_dx + 9.0)
                by = ey + 15.0
                e_prims.append(Prim(d=ellipse_d(bx, by, 9.6, 5.8), grad=rad_grad(bx, by, 10.5, (0.0, "#EA8A7B", 0.44), (1.0, "#F5B8AA", 0.0))))
        elif angle == "three_quarter_right":
            e_prims.append(Prim(d=ellipse_d(cx - 10.0, ey + 15.0, 9.2, 5.6), grad=rad_grad(cx - 10.0, ey + 15.0, 10.0, (0.0, "#EA8A7B", 0.44), (1.0, "#F5B8AA", 0.0))))
        add("eyes", "eyes", e_prims, z=90)

        # Iconic beaks & snouts!
        n_prims: list[Prim] = []
        ny_m = s.nose_y
        nx_m = cx + tx * 1.25
        if sid == "atlantic_puffin":
            n_prims.append(Prim(d=f"{move(nx_m - 11, ny_m - 6)} {cubic(nx_m + 4, ny_m - 10, nx_m + 22, ny_m - 2, nx_m + 18, ny_m + 8)} {line(nx_m - 11, ny_m + 8)} Z", fill="#C9674E"))
            n_prims.append(Prim(d=f"{move(nx_m - 2, ny_m - 6)} {line(nx_m - 2, ny_m + 8)}", stroke="#DFAE62", sw=3.2))
            n_prims.append(Prim(d=f"{move(nx_m + 6, ny_m - 4)} {line(nx_m + 6, ny_m + 8)}", stroke="#F2E7D5", sw=2.0))
        elif sid == "flamingo":
            n_prims.append(Prim(d=f"{move(nx_m - 6, ny_m - 5)} {cubic(nx_m + 16, ny_m - 4, nx_m + 18, ny_m + 8, nx_m + 10, ny_m + 18)} {quad(nx_m + 2, ny_m + 10, nx_m - 6, ny_m + 4)} Z", fill="#EBB4B8"))
            n_prims.append(Prim(d=f"{move(nx_m + 6, ny_m + 8)} {line(nx_m + 14, ny_m + 8)} {line(nx_m + 10, ny_m + 18)} Z", fill="#3E2735"))
        elif sid == "kingfisher":
            n_prims.append(Prim(d=f"{move(nx_m - 8, ny_m - 5)} {line(nx_m + 30, ny_m + 1)} {line(nx_m - 8, ny_m + 6)} Z", fill="#2E3648"))
            n_prims.append(Prim(d=f"{move(nx_m - 5, ny_m - 2.5)} {line(nx_m + 24, ny_m + 0.5)}", stroke="#7A8CA6", sw=1.4, opacity=0.72))
        elif sid == "pangolin":
            n_prims.append(Prim(d=ellipse_d(nx_m, ny_m + 1, 6.2, 4.4), fill="#3E2735"))
            n_prims.append(Prim(d=f"{move(nx_m - 7, s.mouth_y - 1)} {quad(nx_m, s.mouth_y + 4.8, nx_m + 7, s.mouth_y - 1)}", stroke=INK_LIGHT, sw=1.9))
        elif sid == "highland_cow":
            n_prims.append(Prim(d=ellipse_d(nx_m, ny_m + 4, 19.0, 12.0), fill="#C9988A"))
            n_prims.append(Prim(d=ellipse_d(nx_m - 6.5, ny_m + 1, 2.8, 2.0), fill=INK_LIGHT))
            n_prims.append(Prim(d=ellipse_d(nx_m + 6.5, ny_m + 1, 2.8, 2.0), fill=INK_LIGHT))
        elif sid in ("t_rex", "triceratops", "stegosaurus", "brachiosaurus", "ankylosaurus", "parasaurolophus"):
            n_prims.append(Prim(d=ellipse_d(nx_m, ny_m + 3, 15.0 if sid == "t_rex" else 12.0, 9.0), fill=s.fur_secondary, opacity=0.85))
            n_prims.append(Prim(d=ellipse_d(nx_m - 4.5, ny_m - 1, 2.2, 1.8), fill=s.nose_color))
            n_prims.append(Prim(d=ellipse_d(nx_m + 4.5, ny_m - 1, 2.2, 1.8), fill=s.nose_color))
            n_prims.append(Prim(d=f"{move(nx_m - 9, s.mouth_y - 1)} {quad(nx_m, s.mouth_y + 5.5, nx_m + 9, s.mouth_y - 1)}", stroke=INK_LIGHT, sw=2.0))
        elif sid == "raccoon":
            n_prims.append(Prim(d=ellipse_d(nx_m, ny_m + 4, 14.0, 9.5), fill=s.fur_secondary))
            n_prims.append(Prim(d=ellipse_d(nx_m, ny_m, 5.5, 4.0), fill=s.nose_color))
            n_prims.append(Prim(d=f"{move(nx_m - 7, s.mouth_y - 1)} {quad(nx_m, s.mouth_y + 4, nx_m + 7, s.mouth_y - 1)}", stroke=INK_LIGHT, sw=1.9))
        else:
            n_prims.append(Prim(d=f"{move(nx_m - 8, s.mouth_y - 1)} {quad(nx_m, s.mouth_y + 5.5, nx_m + 8, s.mouth_y - 1)}", stroke=INK_LIGHT, sw=2.0))
        add("nose_muzzle", "nose_muzzle", n_prims, z=110)

    return parts, slots
