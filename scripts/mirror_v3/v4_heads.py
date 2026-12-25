"""Mirror v4.2 — Bespoke Zoological Head, Snout, Beak & Cranial Sculptures
for all 18 v4 species across FRONT, THREE_QUARTER_RIGHT, PROFILE_RIGHT, and BACK.

Every creature has its own dedicated silhouette (NO generic shared dino/mammal oval!)
painted in VipiTown's Monument Valley x Studio Ghibli lineless gouache palette:
warm sunlit upper-left plane -> saturated midtone -> cool plum-slate shaded return.
"""

from __future__ import annotations

import math

from .geometry import cubic, ellipse_d, line, move, quad, tilted_ellipse_d
from .schema import CREAM_HI, INK_LIGHT, Prim, lin_grad, rad_grad, shift_hex
from .species_registry import SpeciesSpec


def _head_grad(s: SpeciesSpec, x0: float, y0: float, x1: float, y1: float) -> dict:
    return lin_grad(x0, y0, x1, y1, shift_hex(s.fur_primary, 0.16), s.fur_primary, shift_hex(s.fur_primary, -0.15))


def _eye(ex: float, ey: float, r: float, squash_x: float = 1.0, lid: bool = True, blush: tuple[float, float, float] | None = None) -> list[Prim]:
    rx = r * squash_x
    prims = [
        Prim(d=ellipse_d(ex, ey, rx, r * 1.02), fill="#33202E"),
        Prim(d=ellipse_d(ex - 1.5 * squash_x, ey - 1.7, max(1.0, 1.55 * squash_x), 1.35), fill=CREAM_HI, opacity=0.84),
    ]
    if lid:
        prims.append(Prim(d=f"{move(ex - rx - 0.8, ey - 1.1)} {quad(ex, ey - r - 1.1, ex + rx + 0.8, ey - 1.1)}", stroke=INK_LIGHT, sw=1.85))
    if blush is not None:
        bx, by, br = blush
        prims.append(Prim(d=ellipse_d(bx, by, br, br * 0.62), grad=rad_grad(bx, by, br + 1.5, (0.0, "#EA8A7B", 0.40), (1.0, "#F5B8AA", 0.0))))
    return prims


def _stego_plate(px: float, py: float, size: float, angle_deg: float, col: str) -> Prim:
    r = math.radians(angle_deg)
    ca, sa = math.cos(r), math.sin(r)

    def pt(dx: float, dy: float) -> tuple[float, float]:
        return px + dx * ca - dy * sa, py + dx * sa + dy * ca

    d = (
        f"{move(*pt(0, -size))} {line(*pt(size * 0.62, -size * 0.14))} "
        f"{line(*pt(size * 0.36, size * 0.56))} {line(*pt(-size * 0.36, size * 0.56))} "
        f"{line(*pt(-size * 0.62, -size * 0.14))} Z"
    )
    return Prim(d=d, grad=lin_grad(px - size * 0.5, py - size, px + size * 0.5, py + size * 0.5, shift_hex(col, 0.20), col, shift_hex(col, -0.18)))


def _narwhal_tusk(bx: float, by: float, tip_x: float, tip_y: float, hw_base: float = 6.4) -> list[Prim]:
    dx, dy = tip_x - bx, tip_y - by
    length = max(1.0, math.hypot(dx, dy))
    nx, ny = -dy / length, dx / length
    d = f"{move(bx + nx * hw_base, by + ny * hw_base)} {line(tip_x, tip_y)} {line(bx - nx * hw_base, by - ny * hw_base)} Z"
    prims = [Prim(d=d, grad=lin_grad(bx, by, tip_x, tip_y, "#FAF4E7", "#DFCEB2", "#BDA581"))]
    for frac in (0.16, 0.32, 0.48, 0.64, 0.80):
        px, py = bx + dx * frac, by + dy * frac
        hw = hw_base * (1.0 - frac * 0.86)
        prims.append(Prim(
            d=f"{move(px + nx * hw, py + ny * hw)} {line(px - nx * hw + dx * 0.045, py - ny * hw + dy * 0.045)}",
            stroke="#947B5A", sw=1.45, opacity=0.72,
        ))
    return prims


def _feathery_gill_stalk(sx: float, sy: float, ex: float, ey: float, side: int, scale: float = 1.0) -> list[Prim]:
    """One layered coral axolotl external gill stalk with sculpted feathery fronds (compound path)."""
    dx, dy = ex - sx, ey - sy
    length = max(1.0, math.hypot(dx, dy))
    nx, ny = -dy / length, dx / length
    frond_parts: list[str] = []
    for frac, fl in ((0.35, 8.5), (0.60, 10.5), (0.82, 8.0)):
        bx, by = sx + dx * frac, sy + dy * frac
        for sgn in (-1, 1):
            fx = bx + nx * sgn * fl * scale + dx * 0.08
            fy = by + ny * sgn * fl * scale + dy * 0.08
            frond_parts.append(
                f"{move(bx - dx * 0.04, by - dy * 0.04)} "
                f"{quad(bx + nx * sgn * fl * 0.8 * scale, by + ny * sgn * fl * 0.8 * scale, fx, fy)} "
                f"{quad(bx + dx * 0.09 + nx * sgn * fl * 0.35 * scale, by + dy * 0.09 + ny * sgn * fl * 0.35 * scale, bx + dx * 0.08, by + dy * 0.08)} Z"
            )
    return [
        Prim(d=" ".join(frond_parts), fill="#D46677", opacity=0.88),
        Prim(
            d=f"{move(sx, sy - 3.0 * scale)} {cubic(sx + dx * 0.45, sy + dy * 0.35 - 4.0 * scale, ex - dx * 0.18, ey - 3.6 * scale, ex, ey)} {cubic(ex - dx * 0.18, ey + 3.6 * scale, sx + dx * 0.45, sy + dy * 0.35 + 4.0 * scale, sx, sy + 3.0 * scale)} Z",
            grad=lin_grad(sx, sy, ex, ey, "#E88996", "#C85A6B"),
        ),
    ]


def _artichoke_scale_group(coords: list[tuple[float, float, float, float, float]], col: str) -> list[Prim]:
    dark_d = " ".join(tilted_ellipse_d(px, py, rx, ry, ang) for px, py, rx, ry, ang in coords)
    lit_d = " ".join(tilted_ellipse_d(px + 1.0, py - 0.8, rx * 0.78, ry * 0.68, ang) for px, py, rx, ry, ang in coords)
    return [
        Prim(d=dark_d, fill=shift_hex(col, -0.20)),
        Prim(d=lit_d, fill=shift_hex(col, 0.14), opacity=0.85),
    ]


def build_v4_head_layers(s: SpeciesSpec, angle: str) -> dict[str, list[Prim]]:
    """Return bespoke zoological prims keyed by slot: ears_back, head, markings, eyes, nose_muzzle."""
    sid = s.species_id
    cx = 128.0
    is_f = angle == "front"
    is_3q = angle == "three_quarter_right"
    is_p = angle == "profile_right"
    is_b = angle == "back"

    back: list[Prim] = []
    head: list[Prim] = []
    mark: list[Prim] = []
    eyes: list[Prim] = []
    muzzle: list[Prim] = []

    if sid == "alpaca":
        # CAMELID: banana-curved ears, high cloud-wool crown, concave nasal stop, slender downward muzzle, Y-cleft lip!
        ear_defs = [(-22, 30, -10, 1.0), (22, 30, 10, 1.0)] if (is_f or is_b) else (
            [(-20, 32, -14, 1.0), (16, 39, 8, 0.78)] if is_3q else [(-16, 31, -18, 1.0)]
        )
        for dx, tip_y, lean, sc in ear_defs:
            ex = cx + dx
            back.append(Prim(
                d=f"{move(ex - 8 * sc, 76)} {cubic(ex - 11 * sc, 54, ex + lean * 0.5 - 6 * sc, tip_y + 10, ex + lean, tip_y)} {cubic(ex + lean + 6 * sc, tip_y + 8, ex + 10 * sc, 52, ex + 8 * sc, 76)} Z",
                grad=lin_grad(ex - 8, tip_y, ex + 8, 76, "#FAF6EE", "#E6DAC8", "#CAB89D"),
            ))
            back.append(Prim(
                d=f"{move(ex - 4 * sc, 69)} {cubic(ex - 5 * sc, 54, ex + lean - 2 * sc, tip_y + 14, ex + lean, tip_y + 9)} {cubic(ex + 5 * sc, 54, ex + 4 * sc, 69, ex - 4 * sc, 69)} Z",
                fill="#DEAE9F", opacity=0.72,
            ))
        if is_f or is_b:
            # Narrow slender camelid skull framed by fluffy cheek-ruff
            head.append(Prim(d=f"{move(cx, 72)} {cubic(cx + 34, 72, cx + 40, 104, cx + 32, 130)} {cubic(cx + 28, 148, cx + 18, 159, cx, 160)} {cubic(cx - 18, 159, cx - 28, 148, cx - 32, 130)} {cubic(cx - 40, 104, cx - 34, 72, cx, 72)} Z", grad=_head_grad(s, cx - 34, 72, cx + 34, 160)))
            for ox, oy, rx, ry in ((-30, 118, 14, 17), (30, 118, 14, 17), (-22, 74, 18, 14), (0, 66, 22, 16), (22, 74, 18, 14)):
                mark.append(Prim(d=ellipse_d(cx + ox, oy, rx, ry), fill="#FAF6EE"))
            if is_f:
                eyes.extend(_eye(cx - 19, 112, 7.2, blush=(cx - 25, 128, 7.6)))
                eyes.extend(_eye(cx + 19, 112, 7.2, blush=(cx + 25, 128, 7.6)))
                # Slender vertical tapered muzzle + iconic Y-cleft camelid upper lip!
                muzzle.append(Prim(d=f"{move(cx - 13, 122)} {cubic(cx - 17, 136, cx - 13, 154, cx, 156)} {cubic(cx + 13, 154, cx + 17, 136, cx + 13, 122)} {quad(cx, 118, cx - 13, 122)} Z", fill="#F7F1E7"))
                muzzle.append(Prim(d=ellipse_d(cx - 5.2, 134, 2.5, 1.7), fill="#7A5A54"))
                muzzle.append(Prim(d=ellipse_d(cx + 5.2, 134, 2.5, 1.7), fill="#7A5A54"))
                muzzle.append(Prim(d=f"{move(cx, 136)} {line(cx, 144)} {move(cx - 8, 148)} {quad(cx - 3, 146, cx, 144)} {quad(cx + 3, 146, cx + 8, 148)}", stroke="#7A5A54", sw=1.8))
        else:
            # TRUE CAMELID PROFILE: cloud-wool crown -> concave nasal stop -> downward-angled tapered muzzle!
            ext = 56.0 if is_p else 46.0
            head.append(Prim(
                d=f"{move(cx - 8, 72)} {cubic(cx + 16, 70, cx + 26, 86, cx + 28, 108)} {quad(cx + 38, 116, cx + ext, 128)} {cubic(cx + ext + 6, 136, cx + ext - 2, 150, cx + ext - 14, 151)} {cubic(cx + 30, 152, cx + 18, 159, cx - 4, 160)} {cubic(cx - 28, 159, cx - 34, 128, cx - 30, 96)} {cubic(cx - 28, 76, cx - 20, 72, cx - 8, 72)} Z",
                grad=_head_grad(s, cx - 30, 72, cx + ext, 160),
            ))
            # Fluffy cloud-wool crown & cheek ruff
            for ox, oy, rx, ry in ((-18, 76, 16, 14), (-2, 66, 20, 15), (14, 72, 15, 13), (-16, 114, 15, 18)):
                mark.append(Prim(d=ellipse_d(cx + ox, oy, rx, ry), fill="#FAF6EE"))
            # Soft muzzle cream wash, slit nostril & Y-cleft lip at projecting tip!
            tip_x = cx + ext
            muzzle.append(Prim(d=f"{move(tip_x - 24, 126)} {quad(tip_x - 6, 122, tip_x + 2, 130)} {cubic(tip_x + 4, 139, tip_x - 4, 149, tip_x - 16, 150)} {quad(tip_x - 28, 148, tip_x - 24, 126)} Z", fill="#F7F1E7", opacity=0.92))
            muzzle.append(Prim(d=tilted_ellipse_d(tip_x - 5.5, 131, 3.2, 1.6, 22), fill="#7A5A54"))
            muzzle.append(Prim(d=f"{move(tip_x - 2, 138)} {quad(tip_x - 8, 144, tip_x - 18, 143)}", stroke="#7A5A54", sw=1.8))
            if is_3q:
                eyes.extend(_eye(cx - 1.0, 108, 7.2, blush=(cx - 9, 124, 7.4)))
                eyes.extend(_eye(cx + 22.0, 108, 6.8, 0.72))
            else:
                eyes.extend(_eye(cx + 15.0, 108, 7.0, 0.90, blush=(cx + 7, 124, 7.0)))

    elif sid == "t_rex":
        # DEEP BOXY TYRANNOSAUR SKULL: supraorbital brow ridge, flat squared snout, curved jaw hinge, tiny tooth-peek!
        if is_f or is_b:
            head.append(Prim(d=f"{move(cx, 66)} {cubic(cx + 34, 66, cx + 44, 80, cx + 44, 108)} {cubic(cx + 46, 128, cx + 38, 152, cx + 26, 157)} {line(cx - 26, 157)} {cubic(cx - 38, 152, cx - 46, 128, cx - 44, 108)} {cubic(cx - 44, 80, cx - 34, 66, cx, 66)} Z", grad=_head_grad(s, cx - 44, 66, cx + 44, 158)))
            if is_f:
                eyes.extend(_eye(cx - 20, 102, 7.0))
                eyes.extend(_eye(cx + 20, 102, 7.0))
                # Soft curved cream chin/jaw patch + delicate rounded tooth-peeks (no harsh boxy grin!)
                muzzle.append(Prim(d=f"{move(cx - 19, 130)} {quad(cx, 125, cx + 19, 130)} {cubic(cx + 21, 146, cx + 14, 156, cx, 157)} {cubic(cx - 14, 156, cx - 21, 146, cx - 19, 130)} Z", fill=s.fur_secondary, opacity=0.92))
                muzzle.append(Prim(d=ellipse_d(cx - 8, 122, 2.8, 2.0), fill=s.nose_color))
                muzzle.append(Prim(d=ellipse_d(cx + 8, 122, 2.8, 2.0), fill=s.nose_color))
                muzzle.append(Prim(d=f"{move(cx - 14, 138)} {quad(cx, 145, cx + 14, 138)}", stroke=INK_LIGHT, sw=2.0))
                for ox in (-8, 8):
                    muzzle.append(Prim(d=f"{move(cx + ox - 2.2, 140)} {quad(cx + ox, 145.5, cx + ox + 2.2, 140)} Z", fill="#FBF8F0"))
        else:
            ext = 58.0 if is_p else 46.0
            # Back dorsal osteoderm bumps
            for ox, oy in ((-26, 78), (-34, 96), (-36, 114)):
                back.append(Prim(d=tilted_ellipse_d(cx + ox, oy, 6.2, 4.2, -32), fill=s.accent_primary))
            # Flat boxy snout + pronounced brow ridge!
            head.append(Prim(
                d=f"{move(cx - 18, 70)} {quad(cx + 10, 62, cx + 24, 78)} {line(cx + 30, 88)} {cubic(cx + ext, 86, cx + ext + 6, 98, cx + ext + 4, 124)} {line(cx + ext - 6, 134)} {quad(cx + 34, 136, cx + 26, 148)} {cubic(cx + 14, 158, cx - 18, 158, cx - 30, 144)} {cubic(cx - 40, 126, cx - 38, 86, cx - 18, 70)} Z",
                grad=_head_grad(s, cx - 36, 66, cx + ext, 156),
            ))
            # Distinct boxy lower mandible + smiling tooth-peek!
            jaw_x = cx + ext - 4
            muzzle.append(Prim(d=f"{move(cx + 8, 134)} {quad(cx + 34, 132, jaw_x, 134)} {cubic(jaw_x + 2, 148, cx + 32, 156, cx + 4, 156)} {quad(cx - 8, 150, cx + 8, 134)} Z", fill=s.fur_secondary))
            muzzle.append(Prim(d=f"{move(cx + 14, 133)} {quad(cx + 38, 139, jaw_x + 4, 130)}", stroke=INK_LIGHT, sw=2.2))
            muzzle.append(Prim(d=f"{move(jaw_x - 16, 134)} {line(jaw_x - 12, 142)} {line(jaw_x - 8, 134)} Z", fill="#FBF8F0"))
            muzzle.append(Prim(d=f"{move(jaw_x - 28, 135)} {line(jaw_x - 25, 141)} {line(jaw_x - 22, 135)} Z", fill="#FBF8F0"))
            muzzle.append(Prim(d=ellipse_d(cx + ext - 10, 102, 3.8, 2.4), fill=s.nose_color))
            mark.append(Prim(d=f"{move(cx + 8, 82)} {quad(cx + 22, 76, cx + 34, 86)}", stroke=shift_hex(s.fur_primary, -0.24), sw=3.2))
            if is_3q:
                eyes.extend(_eye(cx + 2, 101, 6.8))
                eyes.extend(_eye(cx + 28, 101, 6.4, 0.72))
            else:
                eyes.extend(_eye(cx + 18, 101, 6.8, 0.90))

    elif sid == "triceratops":
        # CERATOPSIAN: undulating scalloped frill + twin curved brow horns + nasal horn + hooked parrot beak!
        pts: list[tuple[float, float]] = []
        fcx = cx - (8.0 if is_3q else 16.0 if is_p else 0.0)
        frx = 58.0 if (is_f or is_b) else (48.0 if is_3q else 38.0)
        for i in range(9):
            ang = math.radians(-186 + i * (192.0 / 8.0))
            pts.append((fcx + math.cos(ang) * frx * (1.07 if i % 2 == 0 else 0.93), 108.0 + math.sin(ang) * 58.0 * (1.07 if i % 2 == 0 else 0.93)))
        back.append(Prim(d=move(*pts[0]) + " " + " ".join(line(*p) for p in pts[1:]) + f" {line(fcx, 148)} Z", grad=lin_grad(fcx - frx, 48, fcx + frx, 148, shift_hex(s.fur_primary, 0.16), s.fur_primary, shift_hex(s.fur_primary, -0.20))))
        for i in (1, 3, 5, 7):
            px, py = pts[i]
            back.append(Prim(d=ellipse_d(fcx + (px - fcx) * 0.78, 108 + (py - 108) * 0.78, 4.4, 4.4), fill=s.accent_secondary, opacity=0.84))
        if is_f or is_b:
            head.append(Prim(d=f"{move(cx, 76)} {cubic(cx + 36, 76, cx + 44, 106, cx + 38, 134)} {cubic(cx + 30, 152, cx + 14, 160, cx, 160)} {cubic(cx - 14, 160, cx - 30, 152, cx - 38, 134)} {cubic(cx - 44, 106, cx - 36, 76, cx, 76)} Z", grad=_head_grad(s, cx - 40, 76, cx + 40, 160)))
            if is_f:
                for side in (-1, 1):
                    mark.append(Prim(d=f"{move(cx + side * 20, 88)} {cubic(cx + side * 34, 70, cx + side * 42, 54, cx + side * 32, 48)} {cubic(cx + side * 30, 62, cx + side * 22, 74, cx + side * 12, 82)} Z", fill="#F4EAD5"))
                mark.append(Prim(d=f"{move(cx - 6, 126)} {quad(cx, 108, cx + 6, 126)} Z", fill="#F4EAD5"))
                eyes.extend(_eye(cx - 20, 114, 6.8))
                eyes.extend(_eye(cx + 20, 114, 6.8))
                # Hooked cream parrot-beak!
                muzzle.append(Prim(d=f"{move(cx - 14, 132)} {quad(cx, 128, cx + 14, 132)} {quad(cx + 12, 156, cx, 160)} {quad(cx - 12, 156, cx - 14, 132)} Z", fill="#EEDCC0"))
                muzzle.append(Prim(d=ellipse_d(cx - 5, 134, 2.2, 1.8), fill=s.nose_color))
                muzzle.append(Prim(d=ellipse_d(cx + 5, 134, 2.2, 1.8), fill=s.nose_color))
                muzzle.append(Prim(d=f"{move(cx - 10, 144)} {quad(cx, 150, cx + 10, 144)}", stroke=INK_LIGHT, sw=2.0))
        else:
            ext = 56.0 if is_p else 44.0
            # Sloping ceratopsian snout culminating in hooked parrot beak!
            head.append(Prim(
                d=f"{move(cx - 16, 78)} {cubic(cx + 12, 74, cx + 28, 92, cx + ext - 8, 114)} {cubic(cx + ext + 6, 124, cx + ext + 4, 144, cx + ext - 8, 150)} {cubic(cx + 28, 154, cx + 10, 160, cx - 16, 158)} {cubic(cx - 34, 152, cx - 36, 102, cx - 16, 78)} Z",
                grad=_head_grad(s, cx - 34, 78, cx + ext, 158),
            ))
            # Sweeping forward-curved twin brow horns (far horn foreshortened in 3/4!)
            if is_3q:
                back.append(Prim(d=f"{move(cx + 22, 86)} {cubic(cx + 38, 70, cx + 48, 60, cx + 52, 58)} {cubic(cx + 42, 74, cx + 32, 84, cx + 26, 94)} Z", fill="#E4D6B8"))
            mark.append(Prim(d=f"{move(cx + 6, 86)} {cubic(cx + 26, 68, cx + 44, 58, cx + 48, 52)} {cubic(cx + 42, 68, cx + 28, 82, cx + 16, 94)} Z", fill="#F6EEDB"))
            # Upturned nasal horn seated flush on snout bridge!
            nx = cx + (38.0 if is_p else 28.0)
            mark.append(Prim(d=f"{move(nx - 4, 114)} {cubic(nx + 4, 102, nx + 12, 98, nx + 14, 96)} {cubic(nx + 12, 108, nx + 10, 116, nx + 6, 121)} Z", fill="#F6EEDB"))
            # Hooked cream ceratopsian parrot beak at tip!
            tx = cx + ext
            muzzle.append(Prim(d=f"{move(tx - 10, 122)} {cubic(tx + 8, 126, tx + 8, 146, tx - 4, 153)} {line(tx - 18, 146)} Z", fill="#EAD6B4"))
            muzzle.append(Prim(d=f"{move(tx - 14, 140)} {quad(tx - 4, 144, tx + 2, 138)}", stroke=INK_LIGHT, sw=2.0))
            muzzle.append(Prim(d=ellipse_d(tx - 16, 128, 3.0, 2.2), fill=s.nose_color))
            if is_3q:
                eyes.extend(_eye(cx - 2, 110, 6.8))
                eyes.extend(_eye(cx + 22, 110, 6.3, 0.72))
            else:
                eyes.extend(_eye(cx + 14, 110, 6.8, 0.90))

    elif sid == "stegosaurus":
        # SMALL NARROW TAPERED HERBIVORE SKULL contrasting with towering terracotta diamond plates!
        if is_f or is_b:
            for ox, oy, ang in ((-16, 62, -16), (0, 50, 0), (16, 62, 16)):
                back.append(_stego_plate(cx + ox, oy, 14.0, ang, s.accent_primary))
            head.append(Prim(d=f"{move(cx, 78)} {cubic(cx + 26, 78, cx + 34, 106, cx + 30, 132)} {cubic(cx + 24, 148, cx + 12, 156, cx, 156)} {cubic(cx - 12, 156, cx - 24, 148, cx - 30, 132)} {cubic(cx - 34, 106, cx - 26, 78, cx, 78)} Z", grad=_head_grad(s, cx - 30, 78, cx + 30, 156)))
            if is_f:
                eyes.extend(_eye(cx - 16, 112, 6.4))
                eyes.extend(_eye(cx + 16, 112, 6.4))
                muzzle.append(Prim(d=f"{move(cx - 10, 132)} {quad(cx, 126, cx + 10, 132)} {quad(cx + 8, 152, cx, 156)} {quad(cx - 8, 152, cx - 10, 132)} Z", fill=s.fur_secondary))
                muzzle.append(Prim(d=ellipse_d(cx - 4, 134, 2.0, 1.5), fill=s.nose_color))
                muzzle.append(Prim(d=ellipse_d(cx + 4, 134, 2.0, 1.5), fill=s.nose_color))
                muzzle.append(Prim(d=f"{move(cx - 7, 143)} {quad(cx, 148, cx + 7, 143)}", stroke=INK_LIGHT, sw=1.8))
        else:
            # Towering plates stepping dramatically from nape up neck behind tiny tapered head!
            sh = -4.0 if is_3q else -8.0
            for ox, oy, sz, ang in ((-12 + sh, 76, 10.5, -20), (-26 + sh, 94, 13.5, -32), (-32 + sh, 120, 15.5, -40), (-30 + sh, 148, 16.5, -46)):
                back.append(_stego_plate(cx + ox, oy, sz, ang, s.accent_primary))
            ext = 52.0 if is_p else 42.0
            # Distinctly SMALL narrow tapered triangular skull!
            head.append(Prim(
                d=f"{move(cx - 16, 86)} {cubic(cx + 8, 86, cx + 22, 98, cx + ext, 122)} {cubic(cx + ext + 4, 128, cx + ext - 2, 138, cx + ext - 10, 142)} {cubic(cx + 18, 148, cx + 2, 154, cx - 18, 152)} {cubic(cx - 30, 148, cx - 30, 104, cx - 16, 86)} Z",
                grad=_head_grad(s, cx - 28, 86, cx + ext, 152),
            ))
            muzzle.append(Prim(d=f"{move(cx + ext - 16, 128)} {quad(cx + ext + 2, 126, cx + ext - 2, 140)} {line(cx + ext - 18, 144)} Z", fill=s.fur_secondary))
            muzzle.append(Prim(d=ellipse_d(cx + ext - 8, 126, 2.4, 1.8), fill=s.nose_color))
            muzzle.append(Prim(d=f"{move(cx + 14, 137)} {quad(cx + 30, 141, cx + ext - 4, 135)}", stroke=INK_LIGHT, sw=1.8))
            if is_3q:
                eyes.extend(_eye(cx - 1, 114, 6.2))
                eyes.extend(_eye(cx + 18, 114, 5.8, 0.72))
            else:
                eyes.extend(_eye(cx + 10, 114, 6.2, 0.90))

    elif sid == "brachiosaurus":
        # Graceful sauropod head with sculpted domed nasal crest (balanced — never tall/peanut-like!)
        if is_f or is_b:
            head.append(Prim(d=f"{move(cx, 62)} {cubic(cx + 26, 62, cx + 34, 80, cx + 38, 100)} {cubic(cx + 42, 122, cx + 38, 146, cx + 24, 152)} {line(cx - 24, 152)} {cubic(cx - 38, 146, cx - 42, 122, cx - 38, 100)} {cubic(cx - 34, 80, cx - 26, 62, cx, 62)} Z", grad=_head_grad(s, cx - 38, 62, cx + 38, 152)))
            for ox, oy, rx, ry in ((-15, 78, 4.8, 3.6), (14, 74, 5.2, 4.0), (20, 92, 4.2, 3.2), (-20, 96, 3.8, 3.0)):
                mark.append(Prim(d=ellipse_d(cx + ox, oy, rx, ry), fill="#C97852", opacity=0.70))
            if is_f:
                eyes.extend(_eye(cx - 18, 110, 6.8))
                eyes.extend(_eye(cx + 18, 110, 6.8))
                muzzle.append(Prim(d=ellipse_d(cx, 136, 17, 10.5), fill=s.fur_secondary))
                muzzle.append(Prim(d=ellipse_d(cx - 5.0, 98, 2.5, 2.0), fill=s.nose_color))
                muzzle.append(Prim(d=ellipse_d(cx + 5.0, 98, 2.5, 2.0), fill=s.nose_color))
                muzzle.append(Prim(d=f"{move(cx - 10, 136)} {quad(cx, 142, cx + 10, 136)}", stroke=INK_LIGHT, sw=1.9))
        else:
            ext = 56.0 if is_p else 44.0
            # Balanced smooth domed Brachiosaurus nasal hump flowing gracefully into broad muzzle!
            head.append(Prim(
                d=f"{move(cx - 16, 150)} {cubic(cx - 32, 130, cx - 30, 80, cx - 4, 66)} {cubic(cx + 16, 56, cx + 30, 74, cx + 30, 98)} {cubic(cx + 42, 106, cx + ext + 4, 110, cx + ext + 2, 130)} {cubic(cx + ext - 2, 146, cx + 24, 154, cx - 16, 150)} Z",
                grad=_head_grad(s, cx - 28, 60, cx + ext, 152),
            ))
            # Nostril perched cleanly on the front slope of the nasal dome!
            mark.append(Prim(d=ellipse_d(cx + 26, 86, 3.6, 2.5), fill=s.nose_color))
            for ox, oy, rx, ry in ((-14, 84, 4.6, 3.6), (-8, 104, 5.2, 4.0), (-18, 120, 3.8, 3.0)):
                mark.append(Prim(d=ellipse_d(cx + ox, oy, rx, ry), fill="#C97852", opacity=0.70))
            muzzle.append(Prim(d=f"{move(cx + 18, 128)} {quad(cx + ext, 126, cx + ext - 2, 138)} {cubic(cx + 36, 149, cx + 16, 149, cx + 18, 128)} Z", fill=s.fur_secondary, opacity=0.90))
            muzzle.append(Prim(d=f"{move(cx + 18, 132)} {quad(cx + 38, 138, cx + ext - 2, 130)}", stroke=INK_LIGHT, sw=2.0))
            if is_3q:
                eyes.extend(_eye(cx - 1, 108, 6.8))
                eyes.extend(_eye(cx + 22, 108, 6.2, 0.72))
            else:
                eyes.extend(_eye(cx + 14, 108, 6.8, 0.90))

    elif sid == "ankylosaurus":
        # BROAD LOW WEDGE ARMORED SKULL with triangular squamosal & quadratojugal cheek horns!
        if is_f or is_b:
            for side in (-1, 1):
                back.append(Prim(d=f"{move(cx + side * 34, 86)} {line(cx + side * 56, 76)} {line(cx + side * 42, 104)} Z", fill="#EADDC4"))
                back.append(Prim(d=f"{move(cx + side * 36, 126)} {line(cx + side * 58, 138)} {line(cx + side * 38, 146)} Z", fill="#EADDC4"))
            head.append(Prim(d=f"{move(cx, 78)} {cubic(cx + 38, 78, cx + 48, 96, cx + 46, 126)} {cubic(cx + 42, 150, cx + 22, 160, cx, 160)} {cubic(cx - 22, 160, cx - 42, 150, cx - 46, 126)} {cubic(cx - 48, 96, cx - 38, 78, cx, 78)} Z", grad=_head_grad(s, cx - 46, 78, cx + 46, 160)))
            for ox, oy in ((-18, 92), (0, 88), (18, 92), (-10, 102), (10, 102)):
                mark.append(Prim(d=tilted_ellipse_d(cx + ox, oy, 8.2, 4.6, 0), fill=shift_hex(s.fur_primary, -0.20), opacity=0.80))
            if is_f:
                eyes.extend(_eye(cx - 21, 118, 6.4))
                eyes.extend(_eye(cx + 21, 118, 6.4))
                muzzle.append(Prim(d=f"{move(cx - 14, 134)} {quad(cx, 128, cx + 14, 134)} {quad(cx + 12, 156, cx, 160)} {quad(cx - 12, 156, cx - 14, 134)} Z", fill=s.fur_secondary))
                muzzle.append(Prim(d=ellipse_d(cx - 5, 136, 2.4, 1.8), fill=s.nose_color))
                muzzle.append(Prim(d=ellipse_d(cx + 5, 136, 2.4, 1.8), fill=s.nose_color))
                muzzle.append(Prim(d=f"{move(cx - 9, 146)} {quad(cx, 150, cx + 9, 146)}", stroke=INK_LIGHT, sw=1.9))
        else:
            ext = 52.0 if is_p else 42.0
            # Rear armored triangular squamosal & cheek horns!
            back.append(Prim(d=f"{move(cx - 18, 88)} {line(cx - 46, 80)} {line(cx - 24, 108)} Z", fill="#EADDC4"))
            back.append(Prim(d=f"{move(cx - 16, 128)} {line(cx - 44, 142)} {line(cx - 18, 150)} Z", fill="#EADDC4"))
            head.append(Prim(
                d=f"{move(cx - 22, 86)} {quad(cx + 12, 82, cx + 32, 98)} {cubic(cx + ext, 108, cx + ext + 4, 124, cx + ext - 2, 142)} {cubic(cx + 30, 156, cx - 12, 158, cx - 28, 144)} {cubic(cx - 38, 128, cx - 36, 98, cx - 22, 86)} Z",
                grad=_head_grad(s, cx - 34, 84, cx + ext, 156),
            ))
            for ox, oy in ((-14, 96), (4, 94), (20, 102)):
                mark.append(Prim(d=tilted_ellipse_d(cx + ox, oy, 8.6, 4.4, 10), fill=shift_hex(s.fur_primary, -0.20), opacity=0.80))
            muzzle.append(Prim(d=f"{move(cx + ext - 14, 126)} {quad(cx + ext + 3, 126, cx + ext - 4, 146)} {line(cx + ext - 20, 148)} Z", fill=s.fur_secondary))
            muzzle.append(Prim(d=ellipse_d(cx + ext - 8, 126, 2.8, 2.0), fill=s.nose_color))
            muzzle.append(Prim(d=f"{move(cx + 18, 140)} {quad(cx + 34, 144, cx + ext - 4, 138)}", stroke=INK_LIGHT, sw=1.9))
            if is_3q:
                eyes.extend(_eye(cx - 2, 118, 6.2))
                eyes.extend(_eye(cx + 22, 118, 5.8, 0.72))
            else:
                eyes.extend(_eye(cx + 12, 118, 6.2, 0.90))

    elif sid == "parasaurolophus":
        # UNBROKEN S-CURVE: long hollow curved musical crest -> flat sloping brow -> flared hadrosaur duck-bill!
        if is_f or is_b:
            back.append(Prim(d=f"{move(cx - 10, 86)} {cubic(cx - 16, 36, cx + 16, 36, cx + 10, 86)} Z", grad=lin_grad(cx - 12, 36, cx + 12, 86, s.accent_secondary, s.fur_primary, shift_hex(s.fur_primary, -0.18))))
            head.append(Prim(d=f"{move(cx, 72)} {cubic(cx + 30, 72, cx + 38, 102, cx + 34, 130)} {cubic(cx + 32, 146, cx + 20, 158, cx, 158)} {cubic(cx - 20, 158, cx - 32, 146, cx - 34, 130)} {cubic(cx - 38, 102, cx - 30, 72, cx, 72)} Z", grad=_head_grad(s, cx - 36, 72, cx + 36, 158)))
            if is_f:
                eyes.extend(_eye(cx - 18, 110, 6.6))
                eyes.extend(_eye(cx + 18, 110, 6.6))
                muzzle.append(Prim(d=f"{move(cx - 16, 130)} {quad(cx, 124, cx + 16, 130)} {cubic(cx + 22, 146, cx + 14, 158, cx, 158)} {cubic(cx - 14, 158, cx - 22, 146, cx - 16, 130)} Z", fill=s.fur_secondary))
                muzzle.append(Prim(d=ellipse_d(cx - 6, 134, 2.4, 1.8), fill=s.nose_color))
                muzzle.append(Prim(d=ellipse_d(cx + 6, 134, 2.4, 1.8), fill=s.nose_color))
                muzzle.append(Prim(d=f"{move(cx - 12, 144)} {quad(cx, 150, cx + 12, 144)}", stroke=INK_LIGHT, sw=1.9))
        else:
            ext = 58.0 if is_p else 46.0
            sh = -4.0 if is_3q else -8.0
            # Sleek sculpted backward-hooked hollow musical crest (reads 100% Parasaurolophus, 0% rabbit ear!)
            head.append(Prim(
                d=f"{move(cx + ext - 2, 126)} {cubic(cx + ext + 6, 136, cx + ext, 148, cx + ext - 12, 148)} {cubic(cx + 28, 152, cx + 8, 158, cx - 14, 156)} {cubic(cx - 30, 150, cx - 32, 114, cx - 16 + sh, 92)} {cubic(cx - 46 + sh, 74, cx - 72 + sh, 74, cx - 76 + sh, 60)} {cubic(cx - 78 + sh, 46, cx - 44 + sh, 46, cx + 6, 76)} {cubic(cx + 24, 88, cx + 40, 112, cx + ext - 2, 126)} Z",
                grad=_head_grad(s, cx - 74, 48, cx + ext, 156),
            ))
            # Ochre crest resonance stripe running smoothly along the hooked hollow crest!
            mark.append(Prim(d=f"{move(cx - 66 + sh, 57)} {cubic(cx - 42 + sh, 54, cx - 16, 66, cx + 6, 84)}", stroke=s.accent_secondary, sw=4.6, opacity=0.84))
            # Flared cream duck-bill!
            muzzle.append(Prim(d=f"{move(cx + 22, 126)} {quad(cx + ext + 2, 124, cx + ext - 2, 142)} {cubic(cx + 38, 152, cx + 18, 152, cx + 22, 126)} Z", fill=s.fur_secondary, opacity=0.92))
            muzzle.append(Prim(d=ellipse_d(cx + ext - 10, 128, 3.0, 2.0), fill=s.nose_color))
            muzzle.append(Prim(d=f"{move(cx + 18, 138)} {quad(cx + 42, 142, cx + ext - 2, 136)}", stroke=INK_LIGHT, sw=2.0))
            if is_3q:
                eyes.extend(_eye(cx - 1, 108, 6.6))
                eyes.extend(_eye(cx + 22, 108, 6.1, 0.72))
            else:
                eyes.extend(_eye(cx + 14, 108, 6.6, 0.90))

    elif sid == "narwhal":
        # Rounded protruding cetacean MELON forehead + helical ivory spiral tusk!
        if is_f or is_b:
            back.extend(_narwhal_tusk(cx, 72.0, cx, 18.0))
            head.append(Prim(d=f"{move(cx, 66)} {cubic(cx + 36, 66, cx + 48, 96, cx + 46, 128)} {cubic(cx + 44, 152, cx + 26, 162, cx, 162)} {cubic(cx - 26, 162, cx - 44, 152, cx - 46, 128)} {cubic(cx - 48, 96, cx - 36, 66, cx, 66)} Z", grad=_head_grad(s, cx - 46, 66, cx + 46, 162)))
            if is_f:
                eyes.extend(_eye(cx - 22, 118, 6.8, blush=(cx - 29, 132, 7.6)))
                eyes.extend(_eye(cx + 22, 118, 6.8, blush=(cx + 29, 132, 7.6)))
                muzzle.append(Prim(d=f"{move(cx - 14, 138)} {quad(cx, 146, cx + 14, 138)}", stroke=INK_LIGHT, sw=2.1))
        else:
            tx = cx + (46.0 if is_p else 38.0)
            # Helically grooved ivory tusk emerging cleanly from the rounded melon brow!
            back.extend(_narwhal_tusk(tx - 16, 86.0, tx + 42, 32.0))
            # Plump softly rounded cetacean melon dome curving smoothly into friendly chin!
            head.append(Prim(
                d=f"{move(cx - 12, 68)} {cubic(cx + 24, 62, cx + 52, 84, cx + 50, 118)} {cubic(cx + 49, 138, cx + 40, 152, cx + 24, 158)} {cubic(cx + 8, 162, cx - 22, 162, cx - 34, 144)} {cubic(cx - 42, 124, cx - 38, 78, cx - 12, 68)} Z",
                grad=_head_grad(s, cx - 36, 66, cx + 50, 160),
            ))
            muzzle.append(Prim(d=f"{move(cx - 6, 143)} {quad(cx + 18, 138, cx + 40, 139)} {cubic(cx + 35, 152, cx + 12, 160, cx - 14, 156)} Z", fill=s.fur_secondary, opacity=0.88))
            muzzle.append(Prim(d=f"{move(cx + 8, 136)} {quad(cx + 27, 144, cx + 42, 136)}", stroke=INK_LIGHT, sw=2.1))
            if is_3q:
                eyes.extend(_eye(cx - 2, 116, 6.6, blush=(cx - 10, 130, 7.2)))
                eyes.extend(_eye(cx + 26, 116, 6.1, 0.72))
            else:
                eyes.extend(_eye(cx + 16, 116, 6.6, 0.90, blush=(cx + 8, 130, 6.8)))

    elif sid == "blue_whale":
        # Smooth broad cetacean dome + sleek flat-topped rostrum + HORIZONTAL belly pleats (zero denture look!)
        if is_f or is_b:
            head.append(Prim(d=f"{move(cx, 68)} {cubic(cx + 44, 68, cx + 54, 98, cx + 50, 132)} {cubic(cx + 46, 154, cx + 28, 162, cx, 162)} {cubic(cx - 28, 162, cx - 46, 154, cx - 50, 132)} {cubic(cx - 54, 98, cx - 44, 68, cx, 68)} Z", grad=_head_grad(s, cx - 50, 68, cx + 50, 162)))
            if is_f:
                eyes.extend(_eye(cx - 26, 114, 6.2))
                eyes.extend(_eye(cx + 26, 114, 6.2))
                muzzle.append(Prim(d=f"{move(cx - 22, 134)} {quad(cx, 141, cx + 22, 134)}", stroke=INK_LIGHT, sw=2.1))
                # Gentle curved cream throat patch with delicate HORIZONTAL ventral pleats BELOW the smile!
                muzzle.append(Prim(d=f"{move(cx - 32, 144)} {quad(cx, 148, cx + 32, 144)} {cubic(cx + 28, 158, cx + 14, 162, cx, 162)} {cubic(cx - 14, 162, cx - 28, 158, cx - 32, 144)} Z", fill=s.fur_secondary, opacity=0.92))
                for py, hw in ((149.5, 22), (154.0, 17), (158.0, 11)):
                    muzzle.append(Prim(d=f"{move(cx - hw, py)} {quad(cx, py + 2.2, cx + hw, py)}", stroke="#8CA0B2", sw=1.25, opacity=0.58))
        else:
            ext = 60.0 if is_p else 48.0
            # Broad gentle cetacean dome flowing smoothly into sleek flat-topped whale rostrum!
            head.append(Prim(
                d=f"{move(cx - 16, 74)} {cubic(cx + 16, 72, cx + 38, 86, cx + ext, 114)} {cubic(cx + ext + 6, 120, cx + ext + 4, 138, cx + ext - 10, 146)} {cubic(cx + 30, 158, cx - 4, 162, cx - 28, 154)} {cubic(cx - 44, 138, cx - 44, 86, cx - 16, 74)} Z",
                grad=_head_grad(s, cx - 40, 72, cx + ext, 160),
            ))
            # Ventral cream throat pleats tucked cleanly inside lower chin!
            j_end = cx + ext - 8
            muzzle.append(Prim(d=f"{move(cx - 24, 134)} {quad(cx + 16, 132, j_end, 134)} {cubic(j_end - 8, 150, cx + 14, 159, cx - 20, 155)} {cubic(cx - 32, 150, cx - 32, 138, cx - 24, 134)} Z", fill=s.fur_secondary, opacity=0.95))
            for py in (140.0, 145.5, 150.5):
                muzzle.append(Prim(d=f"{move(cx - 18, py)} {quad(cx + 14, py + 2.5, j_end - 14, py - 0.5)}", stroke="#8CA0B2", sw=1.35, opacity=0.60))
            muzzle.append(Prim(d=f"{move(cx - 8, 130)} {quad(cx + 22, 141, cx + ext - 2, 131)}", stroke=INK_LIGHT, sw=2.1))
            if is_3q:
                eyes.extend(_eye(cx - 4, 116, 5.8))
                eyes.extend(_eye(cx + 22, 116, 5.4, 0.72))
            else:
                eyes.extend(_eye(cx + 6, 116, 5.8, 0.90))

    elif sid == "atlantic_puffin":
        # Crisp white facial disk + deep bold parrot-like striped beak with yellow rictal rosette!
        head.append(Prim(d=f"{move(cx, 66)} {cubic(cx + 34, 66, cx + 44, 96, cx + 42, 126)} {cubic(cx + 38, 148, cx + 22, 158, cx, 158)} {cubic(cx - 22, 158, cx - 38, 148, cx - 42, 126)} {cubic(cx - 44, 96, cx - 34, 66, cx, 66)} Z", grad=_head_grad(s, cx - 42, 66, cx + 42, 158)))
        if is_f:
            mark.append(Prim(d=ellipse_d(cx, 118, 30, 26), fill="#F7F2E8"))
            eyes.extend(_eye(cx - 17, 110, 6.2))
            eyes.extend(_eye(cx + 17, 110, 6.2))
            muzzle.append(Prim(d=f"{move(cx - 13, 118)} {cubic(cx + 4, 112, cx + 24, 118, cx + 20, 134)} {line(cx - 13, 136)} Z", fill="#C95E44"))
            muzzle.append(Prim(d=f"{move(cx - 13, 118)} {line(cx - 4, 116)} {line(cx - 4, 135)} {line(cx - 13, 136)} Z", fill="#475975"))
            muzzle.append(Prim(d=f"{move(cx + 4, 116)} {line(cx + 4, 135)}", stroke="#F2E7D5", sw=2.4))
            muzzle.append(Prim(d=ellipse_d(cx - 12, 130, 3.8, 5.2), fill="#E5BE52"))
        elif is_3q or is_p:
            # Flush cream facial disk right up to the beak base!
            if is_3q:
                mark.append(Prim(d=ellipse_d(cx + 15, 117, 28, 25), fill="#F7F2E8"))
                eyes.extend(_eye(cx - 1, 108, 6.2))
                eyes.extend(_eye(cx + 22, 108, 5.8, 0.72))
            else:
                mark.append(Prim(d=f"{move(cx - 2, 92)} {cubic(cx + 24, 88, cx + 44, 102, cx + 43, 122)} {cubic(cx + 40, 142, cx + 16, 146, cx - 2, 136)} {cubic(cx - 12, 122, cx - 12, 102, cx - 2, 92)} Z", fill="#F7F2E8"))
                eyes.extend(_eye(cx + 14, 108, 6.2, 0.90))
            bx = cx + (32.0 if is_p else 22.0)
            btip = bx + (34.0 if is_p else 28.0)
            # Deep bold parrot-like striped beak: slate base + gold rosette + cream & ochre ribbed tip!
            muzzle.append(Prim(d=f"{move(bx - 6, 106)} {cubic(bx + 18, 104, btip + 4, 116, btip, 134)} {quad(bx + 14, 140, bx - 6, 138)} Z", fill="#C95E44"))
            muzzle.append(Prim(d=f"{move(bx - 6, 106)} {line(bx + 8, 106)} {line(bx + 8, 138)} {line(bx - 6, 138)} Z", fill="#475975"))
            muzzle.append(Prim(d=f"{move(bx + 10, 107)} {line(bx + 10, 138)}", stroke="#DFAE62", sw=3.2))
            muzzle.append(Prim(d=f"{move(bx + 18, 109)} {line(bx + 18, 136)}", stroke="#F2E7D5", sw=2.4))
            muzzle.append(Prim(d=ellipse_d(bx - 4, 130, 4.0, 5.8), fill="#E5BE52"))

    elif sid == "sea_turtle":
        # Domed reptilian brow + curved chelonian beak + olive-gold cheek scute tiles!
        if is_f or is_b:
            head.append(Prim(d=f"{move(cx, 70)} {cubic(cx + 36, 70, cx + 44, 98, cx + 42, 128)} {cubic(cx + 38, 148, cx + 22, 158, cx, 158)} {cubic(cx - 22, 158, cx - 38, 148, cx - 42, 128)} {cubic(cx - 44, 98, cx - 36, 70, cx, 70)} Z", grad=_head_grad(s, cx - 42, 70, cx + 42, 158)))
            if is_f:
                eyes.extend(_eye(cx - 19, 114, 6.6))
                eyes.extend(_eye(cx + 19, 114, 6.6))
                muzzle.append(Prim(d=f"{move(cx - 12, 136)} {quad(cx, 144, cx + 12, 136)}", stroke=INK_LIGHT, sw=2.0))
        else:
            ext = 52.0 if is_p else 42.0
            head.append(Prim(
                d=f"{move(cx - 14, 72)} {cubic(cx + 18, 70, cx + 36, 92, cx + ext - 4, 118)} {cubic(cx + ext + 4, 126, cx + ext, 142, cx + ext - 12, 146)} {cubic(cx + 22, 154, cx - 10, 158, cx - 28, 148)} {cubic(cx - 40, 132, cx - 38, 86, cx - 14, 72)} Z",
                grad=_head_grad(s, cx - 38, 70, cx + ext, 156),
            ))
            # Subtle olive-amber cheek scute tiles behind the eye!
            for ox, oy, rx, ry in ((-16, 120, 7.0, 5.2), (-6, 130, 6.0, 4.6), (-18, 134, 5.4, 4.0)):
                mark.append(Prim(d=ellipse_d(cx + ox, oy, rx, ry), fill="#9E8B4A", opacity=0.45))
            # Friendly gently hooked chelonian beak!
            muzzle.append(Prim(d=f"{move(cx + 22, 136)} {quad(cx + ext - 6, 135, cx + ext, 139)} {quad(cx + 32, 150, cx + 20, 145)} Z", fill=s.fur_secondary, opacity=0.88))
            muzzle.append(Prim(d=f"{move(cx + 18, 134)} {quad(cx + 38, 141, cx + ext + 1, 135)}", stroke=INK_LIGHT, sw=2.0))
            muzzle.append(Prim(d=ellipse_d(cx + ext - 10, 123, 2.5, 1.8), fill=s.nose_color))
            if is_3q:
                eyes.extend(_eye(cx - 1, 112, 6.6))
                eyes.extend(_eye(cx + 22, 112, 6.1, 0.72))
            else:
                eyes.extend(_eye(cx + 14, 112, 6.6, 0.90))

    elif sid == "axolotl":
        # WIDE flattened smiling salamander head + 3 layered FEATHERY coral gill stalks with fronds!
        gill_specs = [
            ((-36, 108, -76, 86, -1, 1.0), (-38, 120, -82, 120, -1, 1.0), (-36, 132, -74, 148, -1, 1.0)),
            ((36, 108, 76, 86, 1, 1.0), (38, 120, 82, 120, 1, 1.0), (36, 132, 74, 148, 1, 1.0)),
        ]
        if is_f or is_b:
            for side_set in gill_specs:
                for g in side_set:
                    back.extend(_feathery_gill_stalk(cx + g[0], g[1], cx + g[2], g[3], g[4], g[5]))
            # Wide gently flattened salamander head!
            head.append(Prim(d=f"{move(cx, 80)} {cubic(cx + 42, 80, cx + 54, 104, cx + 52, 128)} {cubic(cx + 48, 148, cx + 28, 156, cx, 156)} {cubic(cx - 28, 156, cx - 48, 148, cx - 52, 128)} {cubic(cx - 54, 104, cx - 42, 80, cx, 80)} Z", grad=_head_grad(s, cx - 52, 80, cx + 52, 156)))
            if is_f:
                eyes.extend(_eye(cx - 24, 118, 6.0, blush=(cx - 32, 132, 7.6)))
                eyes.extend(_eye(cx + 24, 118, 6.0, blush=(cx + 32, 132, 7.6)))
                muzzle.append(Prim(d=f"{move(cx - 18, 138)} {quad(cx, 148, cx + 18, 138)}", stroke=INK_LIGHT, sw=2.0))
        else:
            for g in gill_specs[0]:
                back.extend(_feathery_gill_stalk(cx + g[0] - (6 if is_p else 2), g[1], cx + g[2] - (4 if is_p else 0), g[3], -1, 1.0))
            if is_3q:
                for g in gill_specs[1]:
                    back.extend(_feathery_gill_stalk(cx + g[0] - 8, g[1], cx + g[2] - 12, g[3], 1, 0.72))
            ext = 52.0 if is_p else 44.0
            # Flattened wide smiling salamander profile tapering gently forward!
            head.append(Prim(
                d=f"{move(cx - 16, 84)} {cubic(cx + 16, 84, cx + 42, 98, cx + ext, 122)} {cubic(cx + ext + 2, 134, cx + ext - 8, 148, cx + 24, 153)} {cubic(cx + 4, 156, cx - 28, 154, cx - 38, 140)} {cubic(cx - 46, 120, cx - 38, 86, cx - 16, 84)} Z",
                grad=_head_grad(s, cx - 42, 84, cx + ext, 154),
            ))
            muzzle.append(Prim(d=f"{move(cx + 12, 137)} {quad(cx + 32, 146, cx + ext - 2, 133)}", stroke=INK_LIGHT, sw=2.0))
            if is_3q:
                eyes.extend(_eye(cx - 2, 116, 6.0, blush=(cx - 12, 130, 7.2)))
                eyes.extend(_eye(cx + 26, 116, 5.6, 0.72))
            else:
                eyes.extend(_eye(cx + 16, 116, 6.0, 0.90, blush=(cx + 6, 130, 7.0)))

    elif sid == "octopus":
        # Bulbous teardrop cephalopod MANTLE DOME tilting expressively backward + subtle siphon!
        if is_f or is_b:
            head.append(Prim(d=f"{move(cx, 54)} {cubic(cx + 44, 54, cx + 52, 92, cx + 44, 126)} {cubic(cx + 38, 148, cx + 22, 158, cx, 158)} {cubic(cx - 22, 158, cx - 38, 148, cx - 44, 126)} {cubic(cx - 52, 92, cx - 44, 54, cx, 54)} Z", grad=_head_grad(s, cx - 48, 54, cx + 48, 158)))
            for ox, oy, r in ((-18, 76, 5.8), (16, 72, 6.8), (24, 92, 4.4), (-26, 94, 4.0)):
                mark.append(Prim(d=ellipse_d(cx + ox, oy, r, r * 0.84), fill="#E9B8AC", opacity=0.68))
            if is_f:
                eyes.extend(_eye(cx - 18, 122, 6.8, blush=(cx - 26, 136, 7.4)))
                eyes.extend(_eye(cx + 18, 122, 6.8, blush=(cx + 26, 136, 7.4)))
                muzzle.append(Prim(d=f"{move(cx - 8, 138)} {quad(cx, 145, cx + 8, 138)}", stroke=INK_LIGHT, sw=1.9))
        else:
            # Tilted bulbous mantle dome leaning expressively backward with subtle siphon curve!
            head.append(Prim(
                d=f"{move(cx - 20, 56)} {cubic(cx + 22, 46, cx + 44, 78, cx + 46, 118)} {cubic(cx + 48, 138, cx + 36, 154, cx + 10, 158)} {cubic(cx - 18, 160, cx - 42, 146, cx - 48, 122)} {cubic(cx - 54, 88, cx - 44, 62, cx - 20, 56)} Z",
                grad=_head_grad(s, cx - 50, 52, cx + 48, 158),
            ))
            # Subtle integrated siphon rim shadow tucked seamlessly beneath mantle curve!
            back.append(Prim(d=f"{move(cx - 32, 138)} {cubic(cx - 42, 140, cx - 42, 148, cx - 31, 149)} Z", fill=shift_hex(s.fur_primary, -0.14), opacity=0.78))
            for ox, oy, r in ((-22, 74, 5.8), (-6, 68, 6.8), (12, 82, 4.6), (-30, 96, 4.2)):
                mark.append(Prim(d=ellipse_d(cx + ox, oy, r, r * 0.84), fill="#E9B8AC", opacity=0.68))
            if is_3q:
                eyes.extend(_eye(cx - 2, 120, 6.8, blush=(cx - 12, 134, 7.0)))
                eyes.extend(_eye(cx + 24, 120, 6.2, 0.72))
            else:
                eyes.extend(_eye(cx + 16, 120, 6.8, 0.90, blush=(cx + 6, 134, 6.8)))

    elif sid == "flamingo":
        # Graceful small rounded cranium + unmistakably SHARPLY BENT downward filter-feeder bill!
        head.append(Prim(d=f"{move(cx, 66)} {cubic(cx + 30, 66, cx + 38, 94, cx + 36, 124)} {cubic(cx + 34, 144, cx + 18, 154, cx, 154)} {cubic(cx - 18, 154, cx - 34, 144, cx - 36, 124)} {cubic(cx - 38, 94, cx - 30, 66, cx, 66)} Z", grad=_head_grad(s, cx - 36, 66, cx + 36, 154)))
        if is_f:
            mark.append(Prim(d=ellipse_d(cx, 122, 22, 14), fill="#F7DCE0", opacity=0.72))
            eyes.extend(_eye(cx - 16, 108, 6.0))
            eyes.extend(_eye(cx + 16, 108, 6.0))
            # Gently curved downward tapered flamingo bill (never a blunt square block!)
            muzzle.append(Prim(d=f"{move(cx - 6, 118)} {cubic(cx + 8, 116, cx + 16, 122, cx + 12, 142)} {cubic(cx + 4, 134, cx - 2, 128, cx - 6, 126)} Z", fill="#F2D4D6"))
            muzzle.append(Prim(d=f"{move(cx + 4, 126)} {cubic(cx + 12, 126, cx + 14, 134, cx + 12, 142)} {cubic(cx + 6, 136, cx + 2, 130, cx + 4, 126)} Z", fill="#32202E"))
        elif is_3q or is_p:
            if is_3q:
                mark.append(Prim(d=ellipse_d(cx + 12, 122, 20, 14), fill="#F7DCE0", opacity=0.72))
                eyes.extend(_eye(cx - 1, 108, 6.0))
                eyes.extend(_eye(cx + 20, 108, 5.6, 0.72))
            else:
                mark.append(Prim(d=ellipse_d(cx + 20, 122, 18, 13), fill="#F7DCE0", opacity=0.72))
                eyes.extend(_eye(cx + 12, 108, 6.0, 0.90))
            bx = cx + (30.0 if is_p else 22.0)
            knee_x = bx + (22.0 if is_p else 18.0)
            # Iconic sharply bent curved flamingo bill tapering cleanly to a pointed dark-ink tip!
            muzzle.append(Prim(d=f"{move(bx - 6, 114)} {cubic(bx + 12, 113, knee_x + 4, 116, knee_x + 4, 126)} {cubic(knee_x + 4, 134, knee_x + 1, 144, knee_x - 5, 148)} {cubic(knee_x - 9, 140, knee_x - 10, 130, knee_x - 10, 126)} {line(bx - 6, 126)} Z", fill="#F2D4D6"))
            muzzle.append(Prim(d=f"{move(knee_x - 9, 128)} {cubic(knee_x - 2, 127, knee_x + 4, 128, knee_x + 4, 126)} {cubic(knee_x + 4, 134, knee_x + 1, 144, knee_x - 5, 148)} {cubic(knee_x - 9, 140, knee_x - 10, 131, knee_x - 9, 128)} Z", fill="#32202E"))

    elif sid == "kingfisher":
        # Compact head + shaggy swept-back cobalt crest + EXTRA-LONG razor-straight dagger fishing bill!
        if is_f or is_b:
            back.append(Prim(d=f"{move(cx - 18, 70)} {quad(cx - 10, 44, cx, 58)} {quad(cx + 10, 40, cx + 18, 60)} {quad(cx + 24, 52, cx + 22, 72)} Z", fill="#2A6572"))
        else:
            back.append(Prim(d=f"{move(cx - 38, 68)} {quad(cx - 26, 44, cx - 10, 54)} {quad(cx + 2, 42, cx + 14, 64)} {line(cx - 30, 76)} Z", fill="#2A6572"))
        head.append(Prim(d=f"{move(cx, 66)} {cubic(cx + 32, 66, cx + 40, 96, cx + 38, 124)} {cubic(cx + 34, 144, cx + 20, 154, cx, 154)} {cubic(cx - 20, 154, cx - 34, 144, cx - 38, 124)} {cubic(cx - 40, 96, cx - 32, 66, cx, 66)} Z", grad=_head_grad(s, cx - 38, 66, cx + 38, 154)))
        if is_f:
            mark.append(Prim(d=ellipse_d(cx, 144, 24, 14), fill="#F6EFE2"))
            mark.append(Prim(d=ellipse_d(cx - 26, 122, 10, 8), fill="#D67C46", opacity=0.90))
            mark.append(Prim(d=ellipse_d(cx + 26, 122, 10, 8), fill="#D67C46", opacity=0.90))
            eyes.extend(_eye(cx - 16, 108, 6.0))
            eyes.extend(_eye(cx + 16, 108, 6.0))
            muzzle.append(Prim(d=f"{move(cx - 8, 118)} {line(cx + 34, 124)} {line(cx - 8, 130)} Z", fill="#2A3244"))
            muzzle.append(Prim(d=f"{move(cx - 4, 121)} {line(cx + 26, 123.5)}", stroke="#8EA2BA", sw=1.4, opacity=0.76))
        elif is_3q or is_p:
            if is_3q:
                mark.append(Prim(d=ellipse_d(cx + 14, 144, 22, 13), fill="#F6EFE2"))
                mark.append(Prim(d=ellipse_d(cx - 18, 122, 10.5, 8.2), fill="#D67C46", opacity=0.92))
                eyes.extend(_eye(cx - 1, 108, 6.0))
                eyes.extend(_eye(cx + 20, 108, 5.6, 0.72))
            else:
                mark.append(Prim(d=ellipse_d(cx + 22, 144, 20, 12), fill="#F6EFE2"))
                mark.append(Prim(d=ellipse_d(cx - 4, 121, 11.2, 7.6), fill="#D67C46", opacity=0.92))
                eyes.extend(_eye(cx + 12, 108, 6.0, 0.90))
            bx = cx + (30.0 if is_p else 22.0)
            btip = bx + (54.0 if is_p else 44.0)
            muzzle.append(Prim(d=f"{move(bx - 8, 114)} {line(btip, 123)} {line(bx - 8, 130)} Z", fill="#2A3244"))
            muzzle.append(Prim(d=f"{move(bx - 4, 118)} {line(btip - 8, 122)}", stroke="#8EA2BA", sw=1.6, opacity=0.80))

    elif sid == "highland_cow":
        # Wide lyre-curved ivory horns + cascading shaggy copper bangs + broad flat RECTANGULAR bovine snout!
        for side in (-1, 1):
            if is_p and side > 0:
                continue
            sc = 0.70 if (is_3q and side > 0) else 1.0
            hx = cx + side * (34.0 if (is_f or is_b) else (24.0 if side > 0 else 28.0))
            back.append(Prim(
                d=f"{move(hx, 82)} {cubic(hx + side * 26 * sc, 78, hx + side * 38 * sc, 48, hx + side * 24 * sc, 36 + (1 - sc) * 14)} {cubic(hx + side * 22 * sc, 54, hx + side * 12 * sc, 66, hx - side * 4 * sc, 72)} Z",
                grad=lin_grad(hx, 36, hx + side * 32 * sc, 82, "#FAF2E0", "#D9C39E"),
            ))
        if is_f or is_b:
            head.append(Prim(d=f"{move(cx, 68)} {cubic(cx + 38, 68, cx + 44, 98, cx + 42, 132)} {cubic(cx + 38, 152, cx + 22, 160, cx, 160)} {cubic(cx - 22, 160, cx - 38, 152, cx - 42, 132)} {cubic(cx - 44, 98, cx - 38, 68, cx, 68)} Z", grad=_head_grad(s, cx - 42, 68, cx + 42, 160)))
            if is_f:
                eyes.extend(_eye(cx - 20, 118, 6.0))
                eyes.extend(_eye(cx + 20, 118, 6.0))
                # Shaggy copper fringe bangs cascading OVER forehead!
                mark.append(Prim(d=f"{move(cx - 40, 88)} {quad(cx - 26, 116, cx - 14, 98)} {quad(cx - 4, 120, cx + 6, 98)} {quad(cx + 18, 118, cx + 28, 98)} {quad(cx + 38, 112, cx + 40, 86)} {cubic(cx + 24, 60, cx - 24, 60, cx - 40, 88)} Z", grad=lin_grad(cx - 40, 62, cx + 40, 118, shift_hex(s.fur_primary, 0.16), s.fur_primary, shift_hex(s.fur_primary, -0.18))))
                # Broad flat rectangular bovine muzzle!
                muzzle.append(Prim(d=f"{move(cx - 22, 132)} {quad(cx, 128, cx + 22, 132)} {cubic(cx + 24, 148, cx + 18, 158, cx, 158)} {cubic(cx - 18, 158, cx - 24, 148, cx - 22, 132)} Z", fill="#CA988B"))
                muzzle.append(Prim(d=tilted_ellipse_d(cx - 9, 138, 3.6, 2.2, -16), fill="#6B443E"))
                muzzle.append(Prim(d=tilted_ellipse_d(cx + 9, 138, 3.6, 2.2, 16), fill="#6B443E"))
                muzzle.append(Prim(d=f"{move(cx - 12, 150)} {quad(cx, 154, cx + 12, 150)}", stroke="#6B443E", sw=1.9))
        else:
            ext = 56.0 if is_p else 44.0
            # Broad flat rectangular bovine snout!
            head.append(Prim(
                d=f"{move(cx - 16, 70)} {cubic(cx + 14, 68, cx + 30, 92, cx + ext - 4, 114)} {cubic(cx + ext + 4, 118, cx + ext + 6, 144, cx + ext - 4, 152)} {cubic(cx + 28, 158, cx - 10, 160, cx - 28, 150)} {cubic(cx - 40, 132, cx - 38, 84, cx - 16, 70)} Z",
                grad=_head_grad(s, cx - 36, 68, cx + ext, 158),
            ))
            fx = cx + (7 if is_3q else 8)
            mark.append(Prim(d=f"{move(fx - 34, 88)} {quad(fx - 22, 120, fx - 10, 102)} {quad(fx + 2, 122, fx + 12, 102)} {quad(fx + 22, 116, fx + 31, 89)} {cubic(fx + 20, 62, fx - 20, 62, fx - 34, 88)} Z", grad=lin_grad(fx - 34, 64, fx + 31, 120, shift_hex(s.fur_primary, 0.16), s.fur_primary, shift_hex(s.fur_primary, -0.18))))
            tx = cx + ext
            muzzle.append(Prim(d=f"{move(tx - 18, 122)} {quad(tx + 2, 118, tx + 3, 138)} {cubic(tx + 2, 150, tx - 10, 154, tx - 22, 150)} Z", fill="#CA988B"))
            muzzle.append(Prim(d=tilted_ellipse_d(tx - 5, 132, 3.6, 2.2, 14), fill="#6B443E"))
            muzzle.append(Prim(d=f"{move(tx - 18, 144)} {quad(tx - 8, 148, tx - 1, 143)}", stroke="#6B443E", sw=1.9))
            if is_3q:
                eyes.extend(_eye(cx - 2, 116, 5.8))
                eyes.extend(_eye(cx + 22, 116, 5.4, 0.72))
            else:
                eyes.extend(_eye(cx + 14, 116, 5.8, 0.90))

    elif sid == "raccoon":
        # Wide furry cheek tufts + round ears + sharp pointed triangular snout + synced bandit mask!
        for side in (-1, 1):
            if is_p and side > 0:
                continue
            sc = 0.76 if (is_3q and side > 0) else 1.0
            ex = cx + side * (28.0 if (is_f or is_b) else (22.0 if side > 0 else 24.0))
            back.append(Prim(d=ellipse_d(ex, 78, 11 * sc, 13 * sc), fill=shift_hex(s.fur_primary, -0.12)))
            back.append(Prim(d=ellipse_d(ex, 79, 6.2 * sc, 7.6 * sc), fill=s.inner_ear))
        if is_f or is_b:
            head.append(Prim(d=f"{move(cx, 70)} {cubic(cx + 30, 70, cx + 44, 96, cx + 56, 124)} {cubic(cx + 48, 146, cx + 26, 158, cx, 158)} {cubic(cx - 26, 158, cx - 48, 146, cx - 56, 124)} {cubic(cx - 44, 96, cx - 30, 70, cx, 70)} Z", grad=_head_grad(s, cx - 54, 70, cx + 54, 158)))
            if is_f:
                for ex in (cx - 20, cx + 20):
                    mark.append(Prim(d=tilted_ellipse_d(ex, 114, 15.0, 11.2, -9 if ex < cx else 9), fill="#3B3540", opacity=0.94))
                eyes.extend(_eye(cx - 20, 114, 6.4))
                eyes.extend(_eye(cx + 20, 114, 6.4))
                muzzle.append(Prim(d=f"{move(cx - 14, 130)} {quad(cx, 122, cx + 14, 130)} {quad(cx + 10, 148, cx, 152)} {quad(cx - 10, 148, cx - 14, 130)} Z", fill=s.fur_secondary))
                muzzle.append(Prim(d=ellipse_d(cx, 128, 5.2, 3.8), fill=s.nose_color))
                muzzle.append(Prim(d=f"{move(cx - 7, 140)} {quad(cx, 145, cx + 7, 140)}", stroke=INK_LIGHT, sw=1.9))
        else:
            ext = 56.0 if is_p else 44.0
            # Sharp pointed triangular procyonid snout + furry back cheek tuft!
            head.append(Prim(
                d=f"{move(cx - 12, 72)} {cubic(cx + 16, 72, cx + 30, 96, cx + ext, 124)} {cubic(cx + ext + 2, 132, cx + ext - 12, 148, cx + 16, 156)} {cubic(cx - 8, 160, cx - 32, 148, cx - 44, 126)} {cubic(cx - 38, 100, cx - 30, 74, cx - 12, 72)} Z",
                grad=_head_grad(s, cx - 42, 72, cx + ext, 158),
            ))
            # Sculpted bandit eye mask tightly synced to eye positions!
            if is_3q:
                mark.append(Prim(d=tilted_ellipse_d(cx - 2, 114, 14.5, 11.0, -8), fill="#3B3540", opacity=0.94))
                mark.append(Prim(d=tilted_ellipse_d(cx + 22, 114, 10.6, 10.0, 8), fill="#3B3540", opacity=0.94))
                eyes.extend(_eye(cx - 2, 114, 6.4))
                eyes.extend(_eye(cx + 22, 114, 5.8, 0.72))
            else:
                mark.append(Prim(d=tilted_ellipse_d(cx + 18, 114, 14.0, 10.4, -4), fill="#3B3540", opacity=0.94))
                eyes.extend(_eye(cx + 18, 114, 6.4, 0.90))
            tx = cx + ext
            muzzle.append(Prim(d=f"{move(tx - 24, 130)} {cubic(tx - 16, 122, tx - 6, 120, tx + 2, 126)} {quad(tx - 6, 144, tx - 24, 146)} Z", fill=s.fur_secondary))
            muzzle.append(Prim(d=ellipse_d(tx - 1, 126, 5.0, 3.8), fill=s.nose_color))
            muzzle.append(Prim(d=f"{move(tx - 20, 138)} {quad(tx - 12, 142, tx - 6, 137)}", stroke=INK_LIGHT, sw=1.9))

    elif sid == "pangolin":
        # Long narrow DOWNWARD-TAPERED conical snout + thick layered artichoke scales!
        if is_f or is_b:
            head.append(Prim(d=f"{move(cx, 70)} {cubic(cx + 32, 70, cx + 40, 98, cx + 36, 128)} {cubic(cx + 28, 148, cx + 14, 158, cx, 158)} {cubic(cx - 14, 158, cx - 28, 148, cx - 36, 128)} {cubic(cx - 40, 98, cx - 32, 70, cx, 70)} Z", grad=_head_grad(s, cx - 36, 70, cx + 36, 158)))
            if is_b:
                mark.extend(_artichoke_scale_group([(cx + ox, row_y, 7.8, 5.4, 0.0) for row_y in range(84, 150, 14) for ox in (-18, -6, 6, 18)], s.fur_primary))
            else:
                mark.extend(_artichoke_scale_group([(cx + ox, oy, 8.2, 5.2, 0.0) for ox, oy in ((-20, 82), (-6, 76), (8, 76), (22, 82), (-12, 90), (2, 88), (16, 90))], s.fur_primary))
                eyes.extend(_eye(cx - 17, 114, 5.8))
                eyes.extend(_eye(cx + 17, 114, 5.8))
                muzzle.append(Prim(d=ellipse_d(cx, 136, 6.2, 4.4), fill="#3E2735"))
                muzzle.append(Prim(d=f"{move(cx - 6, 144)} {quad(cx, 148, cx + 6, 144)}", stroke=INK_LIGHT, sw=1.8))
        else:
            ext = 60.0 if is_p else 48.0
            # Layered artichoke scales running down back of head & nape (compound paths)!
            sh = -2.0 if is_3q else -6.0
            back.extend(_artichoke_scale_group([(cx + ox, oy, 11.2, 6.4, -32.0) for ox, oy in ((-22 + sh, 74), (-32 + sh, 90), (-34 + sh, 108), (-32 + sh, 126), (-28 + sh, 144))], s.fur_primary))
            # True long narrow downward-tapered conical pangolin snout!
            head.append(Prim(
                d=f"{move(cx - 16, 74)} {cubic(cx + 12, 74, cx + 26, 94, cx + ext, 134)} {cubic(cx + ext + 4, 140, cx + ext - 4, 148, cx + ext - 14, 148)} {cubic(cx + 22, 152, cx - 8, 158, cx - 28, 144)} {cubic(cx - 38, 124, cx - 34, 86, cx - 16, 74)} Z",
                grad=_head_grad(s, cx - 34, 74, cx + ext, 154),
            ))
            mark.extend(_artichoke_scale_group([(cx + ox, oy, 7.6, 4.8, -12.0) for ox, oy in ((-10, 82), (4, 80), (16, 88), (-4, 92), (10, 96))], s.fur_primary))
            tx = cx + ext
            muzzle.append(Prim(d=ellipse_d(tx - 1, 138, 5.2, 3.6), fill="#3E2735"))
            muzzle.append(Prim(d=f"{move(tx - 16, 144)} {quad(tx - 8, 148, tx - 2, 143)}", stroke=INK_LIGHT, sw=1.8))
            if is_3q:
                eyes.extend(_eye(cx - 2, 114, 5.6))
                eyes.extend(_eye(cx + 22, 114, 5.2, 0.72))
            else:
                eyes.extend(_eye(cx + 14, 114, 5.6, 0.90))

    return {
        "ears_back": back,
        "head": head,
        "markings": mark,
        "eyes": eyes,
        "nose_muzzle": muzzle,
    }
