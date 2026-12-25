"""Mirror v4.2 — Bespoke Zoological Head, Snout, Beak & Cranial Sculptures
for all 18 v4 species across FRONT, THREE_QUARTER_RIGHT, PROFILE_RIGHT, and BACK.

Every creature has its own dedicated silhouette (NO generic shared dino/mammal oval!)
painted in VipiTown's Monument Valley x Studio Ghibli lineless gouache palette:
warm sunlit upper-left plane -> saturated midtone -> cool plum-slate shaded return.
"""

from __future__ import annotations

import math

from .geometry import cubic, ellipse_d, line, move, quad, tilted_ellipse_d
from .jaw_anchors import get_jaw_anchor, render_jaw_mouth
from .negspace_jaws import two_plane_split_beak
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


def build_v4_head_layers(s: SpeciesSpec, angle: str, expr: str = "calm_warm") -> dict[str, list[Prim]]:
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
            if is_3q:
                eyes.extend(_eye(cx - 1.0, 108, 7.2, blush=(cx - 9, 124, 7.4)))
                eyes.extend(_eye(cx + 22.0, 108, 6.8, 0.72))
            else:
                eyes.extend(_eye(cx + 15.0, 108, 7.0, 0.90, blush=(cx + 7, 124, 7.0)))

    elif sid == "t_rex":
        # DEEP BOXY TYRANNOSAUR SKULL: supraorbital brow ridge, dorsal emerald stripes, flat squared snout, tooth-peek!
        stripe_col = shift_hex(s.fur_primary, -0.24)
        hi_col = shift_hex(s.fur_primary, 0.22)
        if is_f or is_b:
            head.append(Prim(d=f"{move(cx, 66)} {cubic(cx + 34, 66, cx + 44, 80, cx + 44, 108)} {cubic(cx + 46, 128, cx + 38, 152, cx + 26, 157)} {line(cx - 26, 157)} {cubic(cx - 38, 152, cx - 46, 128, cx - 44, 108)} {cubic(cx - 44, 80, cx - 34, 66, cx, 66)} Z", grad=_head_grad(s, cx - 44, 66, cx + 44, 158)))
            # Forest-emerald crown & dorsal stripes + sunlit dome sheen
            mark.append(Prim(d=ellipse_d(cx - 10, 80, 20.0, 7.5), fill=hi_col, opacity=0.30))
            st_defs = (
                ((cx - 4, 69, 4.4, 9.5, -8), (cx + 12, 71, 3.6, 8.0, 10), (cx - 20, 72, 3.6, 7.5, -18))
                if is_f else
                ((cx, 72, 5.2, 10.5, 0), (cx - 16, 78, 4.4, 8.5, -16), (cx + 16, 78, 4.4, 8.5, 16), (cx, 104, 6.2, 5.0, 0), (cx, 124, 5.8, 4.4, 0), (cx, 142, 5.0, 3.8, 0))
            )
            for ox, oy, rx_s, ry_s, ang_s in st_defs:
                mark.append(Prim(d=tilted_ellipse_d(ox, oy, rx_s, ry_s, ang_s), fill=stripe_col, opacity=0.52))
            if is_b:
                mark.append(Prim(d=f"{move(cx - 26, 152)} {quad(cx, 160, cx + 26, 152)} {line(cx + 22, 157)} {quad(cx, 163, cx - 22, 157)} Z", fill="#352233", opacity=0.18))
                for ox, oy in ((cx, 88), (cx, 112), (cx, 134)):
                    mark.append(Prim(d=ellipse_d(ox, oy, 4.8, 3.8), fill=s.accent_primary, opacity=0.86))
                    mark.append(Prim(d=ellipse_d(ox - 1.2, oy - 1.0, 2.0, 1.4), fill=shift_hex(s.accent_primary, 0.28), opacity=0.72))
            if is_f:
                # Subtle brow ridge planes above eyes
                mark.append(Prim(d=tilted_ellipse_d(cx - 21, 91, 9.5, 3.2, 10), fill=stripe_col, opacity=0.42))
                mark.append(Prim(d=tilted_ellipse_d(cx + 21, 91, 9.5, 3.2, -10), fill=stripe_col, opacity=0.42))
                eyes.extend(_eye(cx - 20, 102, 7.0))
                eyes.extend(_eye(cx + 20, 102, 7.0))
                # Soft curved cream chin/jaw patch + delicate tooth-peeks seated flush on smile seam
                muzzle.append(Prim(d=f"{move(cx - 19, 130)} {quad(cx, 125, cx + 19, 130)} {cubic(cx + 21, 146, cx + 14, 156, cx, 157)} {cubic(cx - 14, 156, cx - 21, 146, cx - 19, 130)} Z", fill=s.fur_secondary, opacity=0.92))
                muzzle.append(Prim(d=f"{move(cx - 13, 139)} {line(cx - 10, 144.2)} {line(cx - 7, 139)} Z", fill="#FBF8F0"))
                muzzle.append(Prim(d=f"{move(cx + 7, 139)} {line(cx + 10, 144.2)} {line(cx + 13, 139)} Z", fill="#FBF8F0"))
                muzzle.append(Prim(d=ellipse_d(cx - 8, 122, 2.8, 2.0), fill=s.nose_color))
                muzzle.append(Prim(d=ellipse_d(cx + 8, 122, 2.8, 2.0), fill=s.nose_color))
        else:
            ext = 58.0 if is_p else 46.0
            # Back dorsal osteoderm bumps with subtle sunlit bevels
            for ox, oy in ((-26, 78), (-34, 96), (-36, 114), (-33, 132)):
                back.append(Prim(d=tilted_ellipse_d(cx + ox, oy, 6.4, 4.2, -32), fill=s.accent_primary))
            # Flat boxy snout + pronounced brow ridge!
            head.append(Prim(
                d=f"{move(cx - 18, 70)} {quad(cx + 10, 62, cx + 24, 78)} {line(cx + 30, 88)} {cubic(cx + ext, 86, cx + ext + 6, 98, cx + ext + 4, 124)} {line(cx + ext - 2, 134)} {quad(cx + 34, 136, cx + 26, 148)} {cubic(cx + 14, 158, cx - 18, 158, cx - 30, 144)} {cubic(cx - 40, 126, cx - 38, 86, cx - 18, 70)} Z",
                grad=_head_grad(s, cx - 36, 66, cx + ext, 156),
            ))
            # Sunlit snout bridge & mottled emerald dorsal stripes tucked cleanly inside skull contour
            mark.append(Prim(d=tilted_ellipse_d(cx + ext * 0.62, 93, 15.0, 4.2, 2), fill=hi_col, opacity=0.34))
            for ox, oy, rx_s, ry_s, ang_s in ((-17, 83, 3.8, 6.6, -24), (-3, 79, 3.6, 6.2, -10), (-26, 104, 3.8, 6.0, -56)):
                mark.append(Prim(d=tilted_ellipse_d(cx + ox, oy, rx_s, ry_s, ang_s), fill=stripe_col, opacity=0.46))
            # Distinct boxy lower mandible meeting snout edge cleanly + smiling tooth-peek!
            jaw_x = cx + ext - 1
            muzzle.append(Prim(d=f"{move(cx + 8, 134)} {quad(cx + 34, 132, jaw_x, 133.5)} {cubic(jaw_x + 2, 148, cx + 32, 156, cx + 4, 156)} {quad(cx - 8, 150, cx + 8, 134)} Z", fill=s.fur_secondary))
            muzzle.append(Prim(d=f"{move(jaw_x - 16, 133)} {line(jaw_x - 12, 140)} {line(jaw_x - 8, 133)} Z", fill="#FBF8F0"))
            muzzle.append(Prim(d=f"{move(jaw_x - 28, 134)} {line(jaw_x - 25, 139.5)} {line(jaw_x - 22, 134)} Z", fill="#FBF8F0"))
            muzzle.append(Prim(d=ellipse_d(cx + ext - 10, 102, 3.8, 2.4), fill=s.nose_color))
            mark.append(Prim(d=f"{move(cx + 8, 82)} {quad(cx + 22, 76, cx + 34, 86)}", stroke=stripe_col, sw=3.2))
            if is_3q:
                eyes.extend(_eye(cx + 2, 101, 6.8))
                eyes.extend(_eye(cx + 28, 101, 6.4, 0.72))
            else:
                eyes.extend(_eye(cx + 18, 101, 6.8, 0.90))

    elif sid == "triceratops":
        # CERATOPSIAN: undulating scalloped frill with fan shading + epoccipital rim beads + 3 shaded ivory horns + hooked parrot beak!
        pts: list[tuple[float, float]] = []
        fcx = cx - (8.0 if is_3q else 16.0 if is_p else 0.0)
        frx = 58.0 if (is_f or is_b) else (48.0 if is_3q else 38.0)
        frill_lo = shift_hex(s.fur_primary, -0.22)
        horn_grad = lin_grad(cx - 42, 48, cx + 46, 98, "#FBF6E8", "#E5D4B6", "#C3AA84")
        for i in range(9):
            ang = math.radians(-186 + i * (192.0 / 8.0))
            pts.append((fcx + math.cos(ang) * frx * (1.07 if i % 2 == 0 else 0.93), 108.0 + math.sin(ang) * 58.0 * (1.07 if i % 2 == 0 else 0.93)))
        back.append(Prim(d=move(*pts[0]) + " " + " ".join(line(*p) for p in pts[1:]) + f" {line(fcx, 148)} Z", grad=lin_grad(fcx - frx, 48, fcx + frx, 148, shift_hex(s.fur_primary, 0.20), s.fur_primary, frill_lo)))
        # Subtle gouache radial bone fan wedges inside the frill
        for i in (1, 3, 5, 7):
            px, py = pts[i]
            bx_r = fcx + (px - fcx) * 0.78
            by_r = 108 + (py - 108) * 0.78
            back.append(Prim(d=f"{move(fcx, 122)} {line(bx_r - 5, by_r)} {line(bx_r + 5, by_r)} Z", fill=frill_lo, opacity=0.22))
            back.append(Prim(d=ellipse_d(bx_r, by_r, 4.8, 4.8), grad=rad_grad(bx_r - 1.2, by_r - 1.2, 5.2, (0.0, "#FAF2DE", 0.96), (1.0, shift_hex(s.accent_secondary, -0.18), 0.90))))
        if is_f or is_b:
            head.append(Prim(d=f"{move(cx, 76)} {cubic(cx + 36, 76, cx + 44, 106, cx + 38, 134)} {cubic(cx + 30, 152, cx + 14, 160, cx, 160)} {cubic(cx - 14, 160, cx - 30, 152, cx - 38, 134)} {cubic(cx - 44, 106, cx - 36, 76, cx, 76)} Z", grad=_head_grad(s, cx - 40, 76, cx + 40, 160)))
            mark.append(Prim(d=ellipse_d(cx - 8, 89, 18.0, 6.8), fill=shift_hex(s.fur_primary, 0.22), opacity=0.28))
            if is_b:
                # Subtle nape AO + rear dorsal crest spine ridge + scalloped rim shadow
                mark.append(Prim(d=f"{move(cx - 26, 153)} {quad(cx, 161, cx + 26, 153)} {line(cx + 22, 158)} {quad(cx, 164, cx - 22, 158)} Z", fill="#352233", opacity=0.18))
                mark.append(Prim(d=tilted_ellipse_d(cx, 114, 6.5, 24.0, 0), fill=frill_lo, opacity=0.30))
                for ox, oy in ((-16, 104), (16, 104), (-12, 126), (12, 126)):
                    mark.append(Prim(d=ellipse_d(cx + ox, oy, 4.4, 3.2), fill=frill_lo, opacity=0.28))
            if is_f:
                for side in (-1, 1):
                    mark.append(Prim(d=ellipse_d(cx + side * 16, 86, 8.2, 4.6), fill=frill_lo, opacity=0.38))
                    mark.append(Prim(d=f"{move(cx + side * 20, 88)} {cubic(cx + side * 34, 70, cx + side * 42, 54, cx + side * 32, 48)} {cubic(cx + side * 30, 62, cx + side * 22, 74, cx + side * 12, 82)} Z", grad=horn_grad))
                mark.append(Prim(d=f"{move(cx - 6, 126)} {quad(cx, 106, cx + 6, 126)} Z", grad=lin_grad(cx - 6, 106, cx + 6, 126, "#FBF6E8", "#DECAA8")))
                eyes.extend(_eye(cx - 20, 114, 6.8))
                eyes.extend(_eye(cx + 20, 114, 6.8))
                # Hooked cream parrot-beak with subtle sunlit ridge!
                muzzle.append(Prim(d=f"{move(cx - 14, 132)} {quad(cx, 128, cx + 14, 132)} {quad(cx + 12, 156, cx, 160)} {quad(cx - 12, 156, cx - 14, 132)} Z", grad=lin_grad(cx - 14, 130, cx + 14, 160, "#F6EAD4", "#E6CFAF", "#CEB189")))
                muzzle.append(Prim(d=ellipse_d(cx - 5, 134, 2.2, 1.8), fill=s.nose_color))
                muzzle.append(Prim(d=ellipse_d(cx + 5, 134, 2.2, 1.8), fill=s.nose_color))
        else:
            ext = 56.0 if is_p else 44.0
            # Sloping ceratopsian snout culminating in hooked parrot beak!
            head.append(Prim(
                d=f"{move(cx - 16, 78)} {cubic(cx + 12, 74, cx + 28, 92, cx + ext - 8, 114)} {cubic(cx + ext + 6, 124, cx + ext + 4, 144, cx + ext - 8, 150)} {cubic(cx + 28, 154, cx + 10, 160, cx - 16, 158)} {cubic(cx - 34, 152, cx - 36, 102, cx - 16, 78)} Z",
                grad=_head_grad(s, cx - 34, 78, cx + ext, 158),
            ))
            mark.append(Prim(d=tilted_ellipse_d(cx - 6, 92, 14.0, 5.4, -18), fill=shift_hex(s.fur_primary, 0.22), opacity=0.28))
            # Sweeping forward-curved twin brow horns with warm ivory gradients (far horn foreshortened in 3/4!)
            if is_3q:
                back.append(Prim(d=f"{move(cx + 22, 86)} {cubic(cx + 38, 70, cx + 48, 60, cx + 52, 58)} {cubic(cx + 42, 74, cx + 32, 84, cx + 26, 94)} Z", grad=lin_grad(cx + 22, 92, cx + 52, 58, "#C2AB87", "#E6D7BA")))
            mark.append(Prim(d=ellipse_d(cx + 11, 90, 7.8, 4.6), fill=frill_lo, opacity=0.38))
            mark.append(Prim(d=f"{move(cx + 6, 86)} {cubic(cx + 26, 68, cx + 44, 58, cx + 48, 52)} {cubic(cx + 42, 68, cx + 28, 82, cx + 16, 94)} Z", grad=lin_grad(cx + 6, 92, cx + 48, 52, "#D2BC98", "#F7F0DF")))
            # Upturned nasal horn seated flush on snout bridge!
            nx = cx + (38.0 if is_p else 28.0)
            mark.append(Prim(d=f"{move(nx - 4, 114)} {cubic(nx + 4, 102, nx + 12, 98, nx + 14, 96)} {cubic(nx + 12, 108, nx + 10, 116, nx + 6, 121)} Z", grad=lin_grad(nx - 4, 118, nx + 14, 96, "#D6C19D", "#FBF5E6")))
            # Hooked cream ceratopsian parrot beak at tip!
            tx = cx + ext
            muzzle.append(Prim(d=f"{move(tx - 10, 122)} {cubic(tx + 8, 126, tx + 8, 146, tx - 4, 153)} {line(tx - 18, 146)} Z", grad=lin_grad(tx - 16, 122, tx + 6, 152, "#F5E9D0", "#DFC69E")))
            muzzle.append(Prim(d=ellipse_d(tx - 16, 128, 3.0, 2.2), fill=s.nose_color))
            if is_3q:
                eyes.extend(_eye(cx - 2, 110, 6.8))
                eyes.extend(_eye(cx + 22, 110, 6.3, 0.72))
            else:
                eyes.extend(_eye(cx + 14, 110, 6.8, 0.90))

    elif sid == "stegosaurus":
        # SMALL NARROW TAPERED HERBIVORE SKULL contrasting with anchored terracotta diamond plates!
        hi_col = shift_hex(s.fur_primary, 0.22)
        dot_col = shift_hex(s.fur_primary, -0.20)
        if is_f or is_b:
            # Plates anchored firmly into the cranium/nape (zero floating sky gap!)
            for ox, oy, sz, ang in ((-16, 76, 14.5, -18), (0, 66, 17.5, 0), (16, 76, 14.5, 18)):
                back.append(_stego_plate(cx + ox, oy, sz, ang, s.accent_primary))
                back.append(_stego_plate(cx + ox - 0.8, oy - 1.2, sz * 0.46, ang, shift_hex(s.accent_primary, 0.26)))
            head.append(Prim(d=f"{move(cx, 78)} {cubic(cx + 26, 78, cx + 34, 106, cx + 30, 132)} {cubic(cx + 24, 148, cx + 12, 156, cx, 156)} {cubic(cx - 12, 156, cx - 24, 148, cx - 30, 132)} {cubic(cx - 34, 106, cx - 26, 78, cx, 78)} Z", grad=_head_grad(s, cx - 30, 78, cx + 30, 156)))
            mark.append(Prim(d=ellipse_d(cx - 7, 92, 14.5, 6.2), fill=hi_col, opacity=0.28))
            spots = ((-14, 96, 3.6, 2.6), (14, 94, 3.4, 2.4)) if is_f else ((-12, 98, 4.2, 3.0), (12, 96, 3.8, 2.8), (-10, 124, 3.4, 2.6), (10, 128, 3.6, 2.6))
            for ox, oy, rx_d, ry_d in spots:
                mark.append(Prim(d=ellipse_d(cx + ox, oy, rx_d, ry_d), fill=dot_col, opacity=0.40))
            if is_b:
                mark.append(Prim(d=f"{move(cx - 21, 150)} {quad(cx, 157, cx + 21, 150)} {line(cx + 18, 155)} {quad(cx, 160, cx - 18, 155)} Z", fill="#352233", opacity=0.18))
                for py, sz_b in ((98, 10.5), (120, 12.0), (142, 13.0)):
                    mark.append(_stego_plate(cx, py, sz_b, 0, s.accent_primary))
                    mark.append(_stego_plate(cx - 0.6, py - 1.0, sz_b * 0.44, 0, shift_hex(s.accent_primary, 0.26)))
            if is_f:
                eyes.extend(_eye(cx - 16, 112, 6.4))
                eyes.extend(_eye(cx + 16, 112, 6.4))
                muzzle.append(Prim(d=f"{move(cx - 10, 132)} {quad(cx, 126, cx + 10, 132)} {quad(cx + 8, 152, cx, 156)} {quad(cx - 8, 152, cx - 10, 132)} Z", fill=s.fur_secondary))
                muzzle.append(Prim(d=ellipse_d(cx - 4, 134, 2.0, 1.5), fill=s.nose_color))
                muzzle.append(Prim(d=ellipse_d(cx + 4, 134, 2.0, 1.5), fill=s.nose_color))
        else:
            # Towering beveled plates anchored cleanly along the nape curve into the spine!
            sh = -3.0 if is_3q else -6.0
            for ox, oy, sz, ang in ((-6 + sh, 82, 11.5, -18), (-19 + sh, 98, 14.5, -32), (-25 + sh, 122, 16.5, -42), (-24 + sh, 146, 17.0, -48)):
                back.append(_stego_plate(cx + ox, oy, sz, ang, s.accent_primary))
                back.append(_stego_plate(cx + ox - 0.8, oy - 1.0, sz * 0.46, ang, shift_hex(s.accent_primary, 0.26)))
            ext = 52.0 if is_p else 42.0
            # Distinctly SMALL narrow tapered triangular skull!
            head.append(Prim(
                d=f"{move(cx - 16, 86)} {cubic(cx + 8, 86, cx + 22, 98, cx + ext, 122)} {cubic(cx + ext + 4, 128, cx + ext - 2, 138, cx + ext - 10, 142)} {cubic(cx + 18, 148, cx + 2, 154, cx - 18, 152)} {cubic(cx - 30, 148, cx - 30, 104, cx - 16, 86)} Z",
                grad=_head_grad(s, cx - 28, 86, cx + ext, 152),
            ))
            mark.append(Prim(d=tilted_ellipse_d(cx - 2, 99, 13.0, 4.6, 10), fill=hi_col, opacity=0.30))
            for ox, oy, rx_d, ry_d in ((-16, 110, 3.8, 2.6), (-12, 128, 3.2, 2.2), (6, 100, 3.0, 2.0)):
                mark.append(Prim(d=ellipse_d(cx + ox, oy, rx_d, ry_d), fill=dot_col, opacity=0.40))
            muzzle.append(Prim(d=f"{move(cx + ext - 16, 128)} {quad(cx + ext + 2, 126, cx + ext - 2, 140)} {line(cx + ext - 18, 144)} Z", fill=s.fur_secondary))
            muzzle.append(Prim(d=ellipse_d(cx + ext - 8, 126, 2.4, 1.8), fill=s.nose_color))
            if is_3q:
                eyes.extend(_eye(cx - 1, 114, 6.2))
                eyes.extend(_eye(cx + 18, 114, 5.8, 0.72))
            else:
                eyes.extend(_eye(cx + 10, 114, 6.2, 0.90))

    elif sid == "brachiosaurus":
        # Graceful sauropod head with sculpted domed nasal crest, sunlit dappling & delicate slit nostrils!
        hi_col = shift_hex(s.fur_primary, 0.22)
        if is_f or is_b:
            head.append(Prim(d=f"{move(cx, 62)} {cubic(cx + 26, 62, cx + 34, 80, cx + 38, 100)} {cubic(cx + 42, 122, cx + 38, 146, cx + 24, 152)} {line(cx - 24, 152)} {cubic(cx - 38, 146, cx - 42, 122, cx - 38, 100)} {cubic(cx - 34, 80, cx - 26, 62, cx, 62)} Z", grad=_head_grad(s, cx - 38, 62, cx + 38, 152)))
            mark.append(Prim(d=ellipse_d(cx - 8, 76, 16.0, 7.2), fill=hi_col, opacity=0.34))
            dapples = (
                ((-17, 78, 5.0, 3.6), (14, 74, 5.4, 4.0), (22, 92, 4.2, 3.2), (-21, 96, 4.0, 3.0))
                if is_f else
                ((-16, 80, 5.8, 4.0), (14, 76, 5.6, 4.0), (-4, 100, 6.2, 4.4), (18, 114, 4.8, 3.6), (-18, 124, 4.6, 3.4), (4, 134, 5.0, 3.4))
            )
            for ox, oy, rx, ry in dapples:
                mark.append(Prim(d=ellipse_d(cx + ox, oy, rx, ry), fill="#C97852", opacity=0.66))
            if is_b:
                mark.append(Prim(d=f"{move(cx - 24, 146)} {quad(cx, 154, cx + 24, 146)} {line(cx + 21, 152)} {quad(cx, 157, cx - 21, 152)} Z", fill="#352233", opacity=0.18))
            if is_f:
                eyes.extend(_eye(cx - 18, 110, 6.8, blush=(cx - 26, 124, 6.8)))
                eyes.extend(_eye(cx + 18, 110, 6.8, blush=(cx + 26, 124, 6.8)))
                muzzle.append(Prim(d=ellipse_d(cx, 136, 17, 10.5), fill=s.fur_secondary))
                # Delicate high-dome nostrils (subtle opacity so they never compete with expression brows)
                muzzle.append(Prim(d=tilted_ellipse_d(cx - 4.4, 90.0, 2.2, 1.4, -22), fill=s.nose_color, opacity=0.55))
                muzzle.append(Prim(d=tilted_ellipse_d(cx + 4.4, 90.0, 2.2, 1.4, 22), fill=s.nose_color, opacity=0.55))
        else:
            ext = 56.0 if is_p else 44.0
            # Balanced smooth domed Brachiosaurus nasal hump flowing gracefully into broad muzzle!
            head.append(Prim(
                d=f"{move(cx - 16, 150)} {cubic(cx - 32, 130, cx - 30, 80, cx - 4, 66)} {cubic(cx + 16, 56, cx + 30, 74, cx + 30, 98)} {cubic(cx + 42, 106, cx + ext + 4, 110, cx + ext + 2, 130)} {cubic(cx + ext - 2, 146, cx + 24, 154, cx - 16, 150)} Z",
                grad=_head_grad(s, cx - 28, 60, cx + ext, 152),
            ))
            mark.append(Prim(d=tilted_ellipse_d(cx - 2, 74, 15.0, 6.0, -18), fill=hi_col, opacity=0.34))
            # Delicate slit nostril perched cleanly on the front slope of the nasal dome!
            mark.append(Prim(d=tilted_ellipse_d(cx + 25.5, 86.5, 3.6, 1.6, 30), fill=s.nose_color, opacity=0.86))
            for ox, oy, rx, ry in ((-14, 84, 4.8, 3.6), (-8, 104, 5.4, 4.0), (-18, 122, 4.0, 3.2), (6, 82, 3.6, 2.8)):
                mark.append(Prim(d=ellipse_d(cx + ox, oy, rx, ry), fill="#C97852", opacity=0.66))
            muzzle.append(Prim(d=f"{move(cx + 16, 130)} {cubic(cx + 30, 126, cx + ext - 4, 126, cx + ext, 136)} {cubic(cx + ext - 2, 148, cx + 22, 151, cx + 12, 142)} {quad(cx + 12, 134, cx + 16, 130)} Z", fill=s.fur_secondary, opacity=0.90))
            if is_3q:
                eyes.extend(_eye(cx - 1, 108, 6.8, blush=(cx - 10, 122, 6.6)))
                eyes.extend(_eye(cx + 22, 108, 6.2, 0.72))
            else:
                eyes.extend(_eye(cx + 14, 108, 6.8, 0.90, blush=(cx + 5, 122, 6.2)))

    elif sid == "ankylosaurus":
        # BROAD LOW WEDGE ARMORED SKULL with shaded ivory cheek horns & beveled osteoderm plates!
        plate_lo = shift_hex(s.fur_primary, -0.22)
        plate_hi = shift_hex(s.fur_primary, 0.22)
        horn_g = lin_grad(cx - 56, 76, cx + 56, 148, "#F8F1E2", "#DFCCA8", "#BC9F76")
        if is_f or is_b:
            for side in (-1, 1):
                back.append(Prim(d=f"{move(cx + side * 34, 86)} {line(cx + side * 56, 76)} {line(cx + side * 42, 104)} Z", grad=horn_g))
                back.append(Prim(d=f"{move(cx + side * 36, 126)} {line(cx + side * 58, 138)} {line(cx + side * 38, 146)} Z", grad=horn_g))
            head.append(Prim(d=f"{move(cx, 78)} {cubic(cx + 38, 78, cx + 48, 96, cx + 46, 126)} {cubic(cx + 42, 150, cx + 22, 160, cx, 160)} {cubic(cx - 22, 160, cx - 42, 150, cx - 46, 126)} {cubic(cx - 48, 96, cx - 38, 78, cx, 78)} Z", grad=_head_grad(s, cx - 46, 78, cx + 46, 160)))
            plates_fb = (
                ((-18, 92, 8.2, 4.6), (0, 88, 8.8, 4.8), (18, 92, 8.2, 4.6), (-10, 102, 7.2, 4.0), (10, 102, 7.2, 4.0))
                if is_f else
                ((-18, 92, 8.4, 4.8), (0, 88, 9.0, 4.8), (18, 92, 8.4, 4.8), (-14, 110, 7.8, 4.4), (14, 110, 7.8, 4.4), (0, 118, 8.2, 4.4), (-16, 132, 7.4, 4.2), (16, 132, 7.4, 4.2))
            )
            for ox, oy, rx_o, ry_o in plates_fb:
                mark.append(Prim(d=ellipse_d(cx + ox, oy, rx_o, ry_o), fill=plate_lo, opacity=0.78))
                mark.append(Prim(d=ellipse_d(cx + ox - 0.8, oy - 0.8, rx_o * 0.62, ry_o * 0.56), fill=plate_hi, opacity=0.45))
            if is_b:
                mark.append(Prim(d=f"{move(cx - 30, 153)} {quad(cx, 161, cx + 30, 153)} {line(cx + 26, 158)} {quad(cx, 164, cx - 26, 158)} Z", fill="#352233", opacity=0.18))
            if is_f:
                eyes.extend(_eye(cx - 21, 118, 6.4, blush=(cx - 28, 132, 6.8)))
                eyes.extend(_eye(cx + 21, 118, 6.4, blush=(cx + 28, 132, 6.8)))
                muzzle.append(Prim(d=f"{move(cx - 14, 134)} {quad(cx, 128, cx + 14, 134)} {quad(cx + 12, 156, cx, 160)} {quad(cx - 12, 156, cx - 14, 134)} Z", grad=lin_grad(cx - 14, 130, cx + 14, 160, shift_hex(s.fur_secondary, 0.08), s.fur_secondary, shift_hex(s.fur_secondary, -0.14))))
                muzzle.append(Prim(d=ellipse_d(cx - 5, 136, 2.4, 1.8), fill=s.nose_color))
                muzzle.append(Prim(d=ellipse_d(cx + 5, 136, 2.4, 1.8), fill=s.nose_color))
        else:
            ext = 52.0 if is_p else 42.0
            # Rear armored triangular squamosal & cheek horns with ivory shading!
            back.append(Prim(d=f"{move(cx - 18, 88)} {line(cx - 46, 80)} {line(cx - 24, 108)} Z", grad=lin_grad(cx - 46, 80, cx - 18, 106, "#F8F1E2", "#C9B08A")))
            back.append(Prim(d=f"{move(cx - 16, 128)} {line(cx - 44, 142)} {line(cx - 18, 150)} Z", grad=lin_grad(cx - 44, 142, cx - 16, 138, "#F8F1E2", "#C9B08A")))
            head.append(Prim(
                d=f"{move(cx - 22, 86)} {quad(cx + 12, 82, cx + 32, 98)} {cubic(cx + ext, 108, cx + ext + 4, 124, cx + ext - 2, 142)} {cubic(cx + 30, 156, cx - 12, 158, cx - 28, 144)} {cubic(cx - 38, 128, cx - 36, 98, cx - 22, 86)} Z",
                grad=_head_grad(s, cx - 34, 84, cx + ext, 156),
            ))
            for ox, oy in ((-14, 96), (4, 94), (20, 102)):
                mark.append(Prim(d=tilted_ellipse_d(cx + ox, oy, 8.6, 4.4, 10), fill=plate_lo, opacity=0.78))
                mark.append(Prim(d=tilted_ellipse_d(cx + ox - 0.8, oy - 0.8, 5.2, 2.5, 10), fill=plate_hi, opacity=0.45))
            muzzle.append(Prim(d=f"{move(cx + ext - 14, 126)} {quad(cx + ext + 3, 126, cx + ext - 4, 146)} {line(cx + ext - 20, 148)} Z", fill=s.fur_secondary))
            muzzle.append(Prim(d=ellipse_d(cx + ext - 8, 126, 2.8, 2.0), fill=s.nose_color))
            if is_3q:
                eyes.extend(_eye(cx - 2, 118, 6.2, blush=(cx - 10, 131, 6.4)))
                eyes.extend(_eye(cx + 22, 118, 5.8, 0.72))
            else:
                eyes.extend(_eye(cx + 12, 118, 6.2, 0.90, blush=(cx + 3, 131, 6.2)))

    elif sid == "parasaurolophus":
        # UNBROKEN S-CURVE: swept-back tubular musical crest with terracotta racing stripe -> flared hadrosaur duck-bill!
        crest_lo = shift_hex(s.fur_primary, -0.22)
        hi_col = shift_hex(s.fur_primary, 0.22)
        if is_f or is_b:
            back.append(Prim(d=f"{move(cx - 10, 86)} {cubic(cx - 14, 42, cx + 14, 42, cx + 10, 86)} Z", grad=lin_grad(cx - 12, 42, cx + 12, 86, s.accent_secondary, s.fur_primary, crest_lo)))
            back.append(Prim(d=f"{move(cx - 3.6, 82)} {cubic(cx - 4.5, 52, cx + 4.5, 52, cx + 3.6, 82)} Z", fill=s.accent_primary, opacity=0.90))
            head.append(Prim(d=f"{move(cx, 72)} {cubic(cx + 30, 72, cx + 38, 102, cx + 34, 130)} {cubic(cx + 32, 146, cx + 20, 158, cx, 158)} {cubic(cx - 20, 158, cx - 32, 146, cx - 34, 130)} {cubic(cx - 38, 102, cx - 30, 72, cx, 72)} Z", grad=_head_grad(s, cx - 36, 72, cx + 36, 158)))
            mark.append(Prim(d=ellipse_d(cx - 8, 86, 15.0, 6.4), fill=hi_col, opacity=0.28))
            if is_b:
                mark.append(Prim(d=f"{move(cx - 4.2, 74)} {cubic(cx - 4.8, 104, cx - 4.0, 134, cx - 3.2, 150)} {line(cx + 3.2, 150)} {cubic(cx + 4.0, 134, cx + 4.8, 104, cx + 4.2, 74)} Z", fill=s.accent_primary, opacity=0.78))
                mark.append(Prim(d=f"{move(cx - 24, 152)} {quad(cx, 160, cx + 24, 152)} {line(cx + 21, 157)} {quad(cx, 163, cx - 21, 157)} Z", fill="#352233", opacity=0.18))
            if is_f:
                eyes.extend(_eye(cx - 18, 110, 6.6, blush=(cx - 25, 124, 6.8)))
                eyes.extend(_eye(cx + 18, 110, 6.6, blush=(cx + 25, 124, 6.8)))
                muzzle.append(Prim(d=f"{move(cx - 16, 130)} {quad(cx, 124, cx + 16, 130)} {cubic(cx + 22, 146, cx + 14, 158, cx, 158)} {cubic(cx - 14, 158, cx - 22, 146, cx - 16, 130)} Z", grad=lin_grad(cx - 16, 126, cx + 16, 158, shift_hex(s.fur_secondary, 0.06), s.fur_secondary, shift_hex(s.fur_secondary, -0.12))))
                muzzle.append(Prim(d=ellipse_d(cx - 6, 134, 2.4, 1.8), fill=s.nose_color))
                muzzle.append(Prim(d=ellipse_d(cx + 6, 134, 2.4, 1.8), fill=s.nose_color))
        else:
            ext = 58.0 if is_p else 46.0
            sh = -4.0 if is_3q else -8.0
            # Sleek horizontal-swept hollow trumpet crest (continuous brow-to-crest arc, ZERO rabbit-ear angle!)
            head.append(Prim(
                d=f"{move(cx + ext - 2, 126)} {cubic(cx + ext + 6, 136, cx + ext, 148, cx + ext - 12, 148)} {cubic(cx + 28, 152, cx + 8, 158, cx - 14, 156)} {cubic(cx - 30, 150, cx - 32, 114, cx - 18 + sh, 96)} {cubic(cx - 46 + sh, 90, cx - 72 + sh, 92, cx - 78 + sh, 79)} {cubic(cx - 82 + sh, 66, cx - 44 + sh, 60, cx + 6, 78)} {cubic(cx + 24, 88, cx + 40, 112, cx + ext - 2, 126)} Z",
                grad=_head_grad(s, cx - 78, 62, cx + ext, 156),
            ))
            # Bold terracotta racing stripe + sunlit ochre upper ridge running along the tubular crest!
            mark.append(Prim(d=f"{move(cx - 72 + sh, 76)} {cubic(cx - 44 + sh, 69, cx - 14, 73, cx + 10, 88)} {cubic(cx - 12, 80, cx - 42 + sh, 79, cx - 69 + sh, 84)} Z", fill=s.accent_primary, opacity=0.92))
            mark.append(Prim(d=f"{move(cx - 66 + sh, 71)} {cubic(cx - 40 + sh, 65, cx - 16, 68, cx + 4, 80)} {cubic(cx - 16, 72, cx - 40 + sh, 70, cx - 65 + sh, 74)} Z", fill=s.accent_secondary, opacity=0.72))
            # Flared cream duck-bill!
            muzzle.append(Prim(d=f"{move(cx + 22, 126)} {quad(cx + ext + 2, 124, cx + ext - 2, 142)} {cubic(cx + 38, 152, cx + 18, 152, cx + 22, 126)} Z", fill=s.fur_secondary, opacity=0.92))
            muzzle.append(Prim(d=ellipse_d(cx + ext - 10, 128, 3.0, 2.0), fill=s.nose_color))
            if is_3q:
                eyes.extend(_eye(cx - 1, 108, 6.6, blush=(cx - 9, 122, 6.6)))
                eyes.extend(_eye(cx + 22, 108, 6.1, 0.72))
            else:
                eyes.extend(_eye(cx + 14, 108, 6.6, 0.90, blush=(cx + 5, 122, 6.2)))

    elif sid == "narwhal":
        # Rounded protruding cetacean MELON forehead + Arctic mottled spots + helical ivory tusk!
        if is_f or is_b:
            back.extend(_narwhal_tusk(cx, 72.0, cx, 18.0))
            head.append(Prim(d=f"{move(cx, 66)} {cubic(cx + 36, 66, cx + 48, 96, cx + 46, 128)} {cubic(cx + 44, 152, cx + 26, 162, cx, 162)} {cubic(cx - 26, 162, cx - 44, 152, cx - 46, 128)} {cubic(cx - 48, 96, cx - 36, 66, cx, 66)} Z", grad=_head_grad(s, cx - 46, 66, cx + 46, 162)))
            mark.append(Prim(d=ellipse_d(cx - 10, 82, 20.0, 9.0), fill=shift_hex(s.fur_primary, 0.24), opacity=0.34))
            spots_n = ((-20, 86, 5.2, 3.6), (18, 82, 4.8, 3.4), (24, 96, 3.8, 2.8), (-26, 100, 3.6, 2.6)) if is_f else ((-18, 90, 6.0, 3.8), (16, 86, 5.2, 3.4), (-6, 108, 6.4, 3.8), (20, 114, 4.8, 3.2), (-22, 128, 4.5, 3.0))
            for ox, oy, rx_n, ry_n in spots_n:
                mark.append(Prim(d=ellipse_d(cx + ox, oy, rx_n, ry_n), fill="#B8CFD9", opacity=0.38))
            if is_f:
                eyes.extend(_eye(cx - 22, 118, 6.8, blush=(cx - 29, 132, 7.6)))
                eyes.extend(_eye(cx + 22, 118, 6.8, blush=(cx + 29, 132, 7.6)))
        else:
            tx = cx + (46.0 if is_p else 38.0)
            back.extend(_narwhal_tusk(tx - 16, 86.0, tx + 42, 32.0))
            head.append(Prim(
                d=f"{move(cx - 12, 68)} {cubic(cx + 24, 62, cx + 52, 84, cx + 50, 118)} {cubic(cx + 49, 138, cx + 40, 152, cx + 24, 158)} {cubic(cx + 8, 162, cx - 22, 162, cx - 34, 144)} {cubic(cx - 42, 124, cx - 38, 78, cx - 12, 68)} Z",
                grad=_head_grad(s, cx - 36, 66, cx + 50, 160),
            ))
            mark.append(Prim(d=tilted_ellipse_d(cx - 8, 82, 20.0, 9.0, -14), fill=shift_hex(s.fur_primary, 0.24), opacity=0.34))
            for ox, oy, rx_n, ry_n in ((-18, 92, 5.4, 3.6), (-4, 84, 4.6, 3.2), (-24, 114, 4.8, 3.2), (10, 96, 3.8, 2.8)):
                mark.append(Prim(d=ellipse_d(cx + ox, oy, rx_n, ry_n), fill="#B8CFD9", opacity=0.36))
            # Smooth rounded cream belly-chin curve tucked gently beneath the smiling jaw!
            muzzle.append(Prim(
                d=f"{move(cx - 10, 146)} {cubic(cx + 8, 142, cx + 28, 141, cx + 41, 139)} {cubic(cx + 38, 152, cx + 16, 162, cx - 6, 158)} {cubic(cx - 18, 156, cx - 22, 149, cx - 10, 146)} Z",
                grad=lin_grad(cx - 14, 139, cx + 40, 160, "#F8F3EA", s.fur_secondary, "#CBD2D6"),
                opacity=0.88,
            ))
            if is_3q:
                eyes.extend(_eye(cx - 2, 116, 6.6, blush=(cx - 10, 130, 7.2)))
                eyes.extend(_eye(cx + 26, 116, 6.1, 0.72))
            else:
                eyes.extend(_eye(cx + 16, 116, 6.6, 0.90, blush=(cx + 8, 130, 6.8)))

    elif sid == "blue_whale":
        # Smooth broad cetacean dome + dappled sea-mist mottling + sleek rostrum + ventral pleats!
        if is_f or is_b:
            head.append(Prim(d=f"{move(cx, 68)} {cubic(cx + 44, 68, cx + 54, 98, cx + 50, 132)} {cubic(cx + 46, 154, cx + 28, 162, cx, 162)} {cubic(cx - 28, 162, cx - 46, 154, cx - 50, 132)} {cubic(cx - 54, 98, cx - 44, 68, cx, 68)} Z", grad=_head_grad(s, cx - 50, 68, cx + 50, 162)))
            mark.append(Prim(d=ellipse_d(cx - 12, 84, 22.0, 9.5), fill="#8CB2CC", opacity=0.30))
            mottles = ((-24, 92, 5.4, 3.4), (20, 88, 5.0, 3.2), (28, 102, 3.8, 2.6)) if is_f else ((-20, 94, 6.2, 3.8), (18, 90, 5.4, 3.4), (-4, 114, 6.8, 4.0), (22, 122, 4.8, 3.2), (-22, 134, 4.6, 3.0))
            for ox, oy, rx_m, ry_m in mottles:
                mark.append(Prim(d=ellipse_d(cx + ox, oy, rx_m, ry_m), fill="#9CC0D6", opacity=0.32))
            if is_f:
                eyes.extend(_eye(cx - 26, 114, 6.2, blush=(cx - 32, 126, 7.2)))
                eyes.extend(_eye(cx + 26, 114, 6.2, blush=(cx + 32, 126, 7.2)))
                # Gentle curved cream throat patch with delicate HORIZONTAL ventral pleats BELOW the smile!
                muzzle.append(Prim(d=f"{move(cx - 32, 144)} {quad(cx, 148, cx + 32, 144)} {cubic(cx + 28, 158, cx + 14, 162, cx, 162)} {cubic(cx - 14, 162, cx - 28, 158, cx - 32, 144)} Z", fill=s.fur_secondary, opacity=0.92))
                for py, hw in ((149.5, 22), (154.0, 17), (158.0, 11)):
                    muzzle.append(Prim(d=f"{move(cx - hw, py)} {quad(cx, py + 2.2, cx + hw, py)}", stroke="#8CA0B2", sw=1.25, opacity=0.58))
        else:
            ext = 60.0 if is_p else 48.0
            head.append(Prim(
                d=f"{move(cx - 16, 74)} {cubic(cx + 16, 72, cx + 38, 86, cx + ext, 114)} {cubic(cx + ext + 6, 120, cx + ext + 4, 138, cx + ext - 10, 146)} {cubic(cx + 30, 158, cx - 4, 162, cx - 28, 154)} {cubic(cx - 44, 138, cx - 44, 86, cx - 16, 74)} Z",
                grad=_head_grad(s, cx - 40, 72, cx + ext, 160),
            ))
            mark.append(Prim(d=tilted_ellipse_d(cx - 10, 86, 22.0, 9.0, -10), fill="#8CB2CC", opacity=0.30))
            for ox, oy, rx_m, ry_m in ((-20, 98, 5.6, 3.4), (-2, 88, 4.8, 3.0), (-26, 120, 4.8, 3.0), (14, 98, 4.0, 2.6)):
                mark.append(Prim(d=ellipse_d(cx + ox, oy, rx_m, ry_m), fill="#9CC0D6", opacity=0.32))
            j_end = cx + ext - 8
            muzzle.append(Prim(d=f"{move(cx - 24, 136)} {cubic(cx - 4, 132, cx + 22, 132, j_end, 134)} {cubic(j_end - 8, 150, cx + 14, 159, cx - 20, 155)} {cubic(cx - 32, 150, cx - 32, 140, cx - 24, 136)} Z", fill=s.fur_secondary, opacity=0.95))
            for py in (140.0, 145.5, 150.5):
                muzzle.append(Prim(d=f"{move(cx - 18, py)} {quad(cx + 14, py + 2.5, j_end - 14, py - 0.5)}", stroke="#8CA0B2", sw=1.35, opacity=0.60))
            if is_3q:
                eyes.extend(_eye(cx - 4, 116, 5.8, blush=(cx - 12, 128, 6.8)))
                eyes.extend(_eye(cx + 22, 116, 5.4, 0.72))
            else:
                eyes.extend(_eye(cx + 6, 116, 5.8, 0.90, blush=(cx - 2, 128, 6.6)))

    elif sid == "atlantic_puffin":
        # Crisp white facial disk + kohl eye-streaks + perspective-coherent striped puffin beak!
        head.append(Prim(d=f"{move(cx, 66)} {cubic(cx + 34, 66, cx + 44, 96, cx + 42, 126)} {cubic(cx + 38, 148, cx + 22, 158, cx, 158)} {cubic(cx - 22, 158, cx - 38, 148, cx - 42, 126)} {cubic(cx - 44, 96, cx - 34, 66, cx, 66)} Z", grad=_head_grad(s, cx - 42, 66, cx + 42, 158)))
        if is_b:
            mark.append(Prim(d=ellipse_d(cx - 8, 84, 18.0, 9.0), fill="#56637D", opacity=0.36))
            mark.append(Prim(d=ellipse_d(cx, 152, 22.0, 4.2), fill="#212938", opacity=0.20))
        elif is_f:
            mark.append(Prim(d=ellipse_d(cx, 118, 30, 26), fill="#F7F2E8"))
            # Iconic subtle dark puffin kohl eye-streaks!
            for side in (-1, 1):
                mark.append(Prim(d=f"{move(cx + side * 14, 108)} {line(cx + side * 27, 105)} {line(cx + side * 26, 111)} Z", fill="#3A455B", opacity=0.72))
            eyes.extend(_eye(cx - 17, 110, 6.2))
            eyes.extend(_eye(cx + 17, 110, 6.2))
            # Symmetrical FRONT-facing diamond/wedge striped puffin beak (zero sideways tilt!)
            muzzle.append(Prim(d=f"{move(cx, 114)} {cubic(cx + 12, 115, cx + 16, 126, cx, 138)} {cubic(cx - 16, 126, cx - 12, 115, cx, 114)} Z", fill="#C95E44"))
            muzzle.append(Prim(d=f"{move(cx - 11, 117)} {quad(cx, 114, cx + 11, 117)} {quad(cx, 122, cx - 11, 117)} Z", fill="#475975"))
            muzzle.append(Prim(d=f"{move(cx - 8, 124)} {quad(cx, 120, cx + 8, 124)} {quad(cx, 126.5, cx - 8, 124)} Z", fill="#F2E7D5", opacity=0.92))
            for side in (-1, 1):
                muzzle.append(Prim(d=ellipse_d(cx + side * 10.5, 127.0, 3.0, 4.4), fill="#E5BE52"))
        elif is_3q or is_p:
            # Flush cream facial disk right up to the beak base + iconic trailing eye-streak!
            if is_3q:
                mark.append(Prim(d=ellipse_d(cx + 15, 117, 28, 25), fill="#F7F2E8"))
                mark.append(Prim(d=f"{move(cx - 3, 108)} {line(cx - 14, 106)} {line(cx - 13, 111)} Z", fill="#3A455B", opacity=0.72))
                eyes.extend(_eye(cx - 1, 108, 6.2))
                eyes.extend(_eye(cx + 22, 108, 5.8, 0.72))
            else:
                mark.append(Prim(d=f"{move(cx - 2, 92)} {cubic(cx + 24, 88, cx + 44, 102, cx + 43, 122)} {cubic(cx + 40, 142, cx + 16, 146, cx - 2, 136)} {cubic(cx - 12, 122, cx - 12, 102, cx - 2, 92)} Z", fill="#F7F2E8"))
                mark.append(Prim(d=f"{move(cx + 12, 108)} {line(cx, 106)} {line(cx + 1, 111)} Z", fill="#3A455B", opacity=0.72))
                eyes.extend(_eye(cx + 14, 108, 6.2, 0.90))
            bx = cx + (32.0 if is_p else 22.0)
            btip = bx + (34.0 if is_p else 28.0)
            # Two-plane split parrot puffin beak with real transparent negative-space gap!
            gap = 5.0 if expr == "laughing_crinkle" else (3.6 if expr == "surprised_oh" else 1.5)
            hdrop = 4.2 if expr == "laughing_crinkle" else (2.8 if expr == "surprised_oh" else 0.0)
            if expr in ("laughing_crinkle", "surprised_oh"):
                muzzle.append(Prim(d=f"{move(bx - 4, 123)} {line(btip - 2, 124)} {line(btip - 4, 126 + gap)} {line(bx - 4, 128 + hdrop)} Z", fill="#542232"))
                muzzle.append(Prim(d=f"{move(bx + 2, 126 + hdrop * 0.4)} {quad(bx + 14, 125 + gap * 0.5, btip - 8, 126 + gap * 0.8)} {quad(bx + 12, 128 + gap, bx + 2, 127 + hdrop * 0.8)} Z", fill="#DF7876"))
            # Upper mandible (cobalt base + ochre/cream/vermilion ribbed upper bill!)
            muzzle.append(Prim(d=f"{move(bx - 6, 106)} {cubic(bx + 18, 104, btip + 4, 114, btip, 124 - gap * 0.35)} {line(bx - 6, 124 - gap * 0.35)} Z", fill="#C95E44"))
            muzzle.append(Prim(d=f"{move(bx - 6, 106)} {line(bx + 8, 106)} {line(bx + 8, 124 - gap * 0.35)} {line(bx - 6, 124 - gap * 0.35)} Z", fill="#475975"))
            muzzle.append(Prim(d=f"{move(bx + 10, 106)} {line(bx + 13, 106)} {line(bx + 13, 124 - gap * 0.35)} {line(bx + 10, 124 - gap * 0.35)} Z", fill="#DFAE62"))
            muzzle.append(Prim(d=f"{move(bx + 17, 109)} {line(bx + 19.5, 109)} {line(bx + 19.5, 124 - gap * 0.35)} {line(bx + 17, 124 - gap * 0.35)} Z", fill="#F2E7D5"))
            # Shaded lower mandible separated by crisp REAL NEGATIVE SPACE!
            ly0 = 124 + gap * 0.65 + hdrop * 0.35
            muzzle.append(Prim(d=f"{move(bx - 5, ly0)} {line(btip - 2, 124 + gap * 0.65)} {quad(bx + 16, ly0 + 13, bx - 5, ly0 + 11)} Z", fill="#A64833"))
            muzzle.append(Prim(d=f"{move(bx - 5, ly0)} {line(bx + 8, ly0)} {line(bx + 8, ly0 + 11)} {line(bx - 5, ly0 + 11)} Z", fill="#35445A"))
            muzzle.append(Prim(d=f"{move(bx + 10, ly0)} {line(bx + 13, ly0)} {line(bx + 13, ly0 + 10)} {line(bx + 10, ly0 + 10)} Z", fill="#B88E4A"))
            muzzle.append(Prim(d=ellipse_d(bx - 4, 125 + hdrop * 0.25, 4.0, 5.8), fill="#E5BE52"))

    elif sid == "sea_turtle":
        # Domed reptilian brow + curved chelonian beak + olive-gold cheek scute tiles!
        if is_f or is_b:
            head.append(Prim(d=f"{move(cx, 70)} {cubic(cx + 36, 70, cx + 44, 98, cx + 42, 128)} {cubic(cx + 38, 148, cx + 22, 158, cx, 158)} {cubic(cx - 22, 158, cx - 38, 148, cx - 42, 128)} {cubic(cx - 44, 98, cx - 36, 70, cx, 70)} Z", grad=_head_grad(s, cx - 42, 70, cx + 42, 158)))
            mark.append(Prim(d=ellipse_d(cx - 8, 86, 18.0, 8.5), fill=shift_hex(s.fur_primary, 0.20), opacity=0.30))
            if is_f:
                for side in (-1, 1):
                    for ox, oy, rx_s, ry_s in ((30, 120, 5.2, 4.0), (26, 132, 4.2, 3.2)):
                        mark.append(Prim(d=ellipse_d(cx + side * ox, oy, rx_s, ry_s), fill="#9E8B4A", opacity=0.45))
                eyes.extend(_eye(cx - 19, 114, 6.6))
                eyes.extend(_eye(cx + 19, 114, 6.6))
            else:
                for ox, oy, rx_s, ry_s in ((-16, 102, 5.6, 4.2), (16, 104, 5.2, 3.8), (0, 120, 6.4, 4.6)):
                    mark.append(Prim(d=ellipse_d(cx + ox, oy, rx_s, ry_s), fill="#9E8B4A", opacity=0.34))
        else:
            ext = 52.0 if is_p else 42.0
            head.append(Prim(
                d=f"{move(cx - 14, 72)} {cubic(cx + 18, 70, cx + 36, 92, cx + ext - 4, 118)} {cubic(cx + ext + 4, 126, cx + ext, 142, cx + ext - 12, 146)} {cubic(cx + 22, 154, cx - 10, 158, cx - 28, 148)} {cubic(cx - 40, 132, cx - 38, 86, cx - 14, 72)} Z",
                grad=_head_grad(s, cx - 38, 70, cx + ext, 156),
            ))
            # Subtle olive-amber cheek scute tiles behind the eye!
            for ox, oy, rx, ry in ((-16, 120, 7.0, 5.2), (-6, 130, 6.0, 4.6), (-18, 134, 5.4, 4.0)):
                mark.append(Prim(d=ellipse_d(cx + ox, oy, rx, ry), fill="#9E8B4A", opacity=0.45))
            # Friendly gently hooked chelonian beak tinted cohesively to sage-olive!
            muzzle.append(Prim(d=f"{move(cx + 22, 136)} {quad(cx + ext - 6, 135, cx + ext, 139)} {quad(cx + 32, 150, cx + 20, 145)} Z", fill="#8E9E76", opacity=0.72))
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
            # Wide gently flattened salamander head with luminous sunlit dome sheen!
            head.append(Prim(d=f"{move(cx, 80)} {cubic(cx + 42, 80, cx + 54, 104, cx + 52, 128)} {cubic(cx + 48, 148, cx + 28, 156, cx, 156)} {cubic(cx - 28, 156, cx - 48, 148, cx - 52, 128)} {cubic(cx - 54, 104, cx - 42, 80, cx, 80)} Z", grad=_head_grad(s, cx - 52, 80, cx + 52, 156)))
            mark.append(Prim(d=ellipse_d(cx - 10, 96, 22.0, 9.0), fill="#FCE6EA", opacity=0.38))
            if is_b:
                mark.append(Prim(d=ellipse_d(cx, 149, 26.0, 4.8), fill="#B86B78", opacity=0.20))
            if is_f:
                eyes.extend(_eye(cx - 24, 118, 6.0, blush=(cx - 32, 132, 7.6)))
                eyes.extend(_eye(cx + 24, 118, 6.0, blush=(cx + 32, 132, 7.6)))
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
            mark.append(Prim(d=tilted_ellipse_d(cx - 8, 97, 20.0, 8.5, -10), fill="#FCE6EA", opacity=0.38))
            if is_3q:
                eyes.extend(_eye(cx - 2, 116, 6.0, blush=(cx - 12, 130, 7.2)))
                eyes.extend(_eye(cx + 26, 116, 5.6, 0.72))
            else:
                eyes.extend(_eye(cx + 16, 116, 6.0, 0.90, blush=(cx + 6, 130, 7.0)))

    elif sid == "octopus":
        # Bulbous teardrop cephalopod MANTLE DOME with painterly coral spots & soft rim sheen!
        if is_f or is_b:
            head.append(Prim(d=f"{move(cx, 54)} {cubic(cx + 44, 54, cx + 52, 92, cx + 44, 126)} {cubic(cx + 38, 148, cx + 22, 158, cx, 158)} {cubic(cx - 22, 158, cx - 38, 148, cx - 44, 126)} {cubic(cx - 52, 92, cx - 44, 54, cx, 54)} Z", grad=_head_grad(s, cx - 48, 54, cx + 48, 158)))
            mark.append(Prim(d=ellipse_d(cx - 12, 72, 22.0, 9.5), fill=shift_hex(s.fur_primary, 0.24), opacity=0.34))
            spots = ((-20, 78, 6.2), (18, 72, 7.0), (26, 94, 4.4), (-28, 96, 4.0)) if is_f else ((-18, 86, 6.4), (16, 78, 5.8), (24, 108, 4.8), (-12, 118, 4.2))
            for ox, oy, r in spots:
                mark.append(Prim(d=ellipse_d(cx + ox, oy, r, r * 0.82), grad=rad_grad(cx + ox - r * 0.2, oy - r * 0.2, r + 1.0, (0.0, "#F5D4CA", 0.82), (0.72, "#E8B0A0", 0.65), (1.0, "#C46B56", 0.0))))
            if is_f:
                eyes.extend(_eye(cx - 18, 122, 6.8, blush=(cx - 26, 136, 7.4)))
                eyes.extend(_eye(cx + 18, 122, 6.8, blush=(cx + 26, 136, 7.4)))
        else:
            # Tilted bulbous mantle dome leaning expressively backward with subtle siphon curve!
            head.append(Prim(
                d=f"{move(cx - 20, 56)} {cubic(cx + 22, 46, cx + 44, 78, cx + 46, 118)} {cubic(cx + 48, 138, cx + 36, 154, cx + 10, 158)} {cubic(cx - 18, 160, cx - 42, 146, cx - 48, 122)} {cubic(cx - 54, 88, cx - 44, 62, cx - 20, 56)} Z",
                grad=_head_grad(s, cx - 50, 52, cx + 48, 158),
            ))
            back.append(Prim(d=f"{move(cx - 32, 138)} {cubic(cx - 42, 140, cx - 42, 148, cx - 31, 149)} Z", fill=shift_hex(s.fur_primary, -0.14), opacity=0.78))
            mark.append(Prim(d=tilted_ellipse_d(cx - 18, 72, 20.0, 9.0, -18), fill=shift_hex(s.fur_primary, 0.24), opacity=0.34))
            for ox, oy, r in ((-22, 76, 6.0), (-4, 68, 7.0), (14, 84, 4.6), (-32, 98, 4.4)):
                mark.append(Prim(d=ellipse_d(cx + ox, oy, r, r * 0.82), grad=rad_grad(cx + ox - r * 0.2, oy - r * 0.2, r + 1.0, (0.0, "#F5D4CA", 0.82), (0.72, "#E8B0A0", 0.65), (1.0, "#C46B56", 0.0))))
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
            # Two-plane split kinked flamingo bill with REAL negative-space slit!
            gap = 4.6 if expr == "laughing_crinkle" else (3.2 if expr == "surprised_oh" else 1.4)
            # Upper mandible (sunlit blush proximal -> curved jet-ink tip)
            muzzle.append(Prim(d=f"{move(bx - 6, 114)} {cubic(bx + 12, 113, knee_x + 4, 116, knee_x + 4, 126)} {cubic(knee_x + 4, 134, knee_x + 1, 142, knee_x - 3, 147)} {line(knee_x - 4, 126 - gap * 0.4)} {line(bx - 6, 121 - gap * 0.3)} Z", fill="#F2D4D6"))
            muzzle.append(Prim(d=f"{move(knee_x - 3.5, 127)} {line(knee_x + 4, 126)} {cubic(knee_x + 4, 134, knee_x + 1, 142, knee_x - 3, 147)} Z", fill="#32202E"))
            # Lower mandible (shaded rose proximal -> dark plum tip) cleanly parallel to upper bill!
            if expr in ("laughing_crinkle", "surprised_oh"):
                muzzle.append(Prim(d=f"{move(bx - 5, 121)} {line(knee_x - 3.5, 126.5)} {line(knee_x - 5.5, 141 + gap)} {line(bx - 5, 127 + gap * 0.7)} Z", fill="#542232"))
            muzzle.append(Prim(d=f"{move(bx - 6, 121.6 + gap * 0.55)} {line(knee_x - 4.8, 126.8 + gap * 0.65)} {line(knee_x - 4.5, 146 + gap * 0.35)} {cubic(knee_x - 8.2, 138 + gap * 0.45, knee_x - 9.0, 130.5 + gap * 0.45, knee_x - 8.6, 127.8 + gap * 0.45)} {line(bx - 6, 126.4 + gap * 0.55)} Z", fill="#D9AEB4"))
            muzzle.append(Prim(d=f"{move(knee_x - 8.6, 128.4 + gap * 0.45)} {line(knee_x - 4.6, 127.4 + gap * 0.60)} {line(knee_x - 4.5, 146 + gap * 0.35)} {cubic(knee_x - 8.2, 138 + gap * 0.45, knee_x - 9.0, 130.5 + gap * 0.45, knee_x - 8.6, 128.4 + gap * 0.45)} Z", fill="#251722"))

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
            muzzle.extend(two_plane_split_beak(bx - 8, 122.0, btip, 122.0, "#38435B", "#242B3B", height_up=8.0, height_dn=7.2, expr=expr))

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
            if is_3q:
                eyes.extend(_eye(cx - 2, 114, 5.6))
                eyes.extend(_eye(cx + 22, 114, 5.2, 0.72))
            else:
                eyes.extend(_eye(cx + 14, 114, 5.6, 0.90))

    # Single-source-of-truth TWO-PLANE NEGATIVE-SPACE JawAnchor mouth!
    if not is_b:
        jcol = (
            "#CA988B" if sid == "highland_cow"
            else s.fur_primary if sid in ("axolotl", "octopus", "narwhal", "blue_whale", "sea_turtle", "stegosaurus", "pangolin")
            else s.fur_secondary
        )
        muzzle.extend(render_jaw_mouth(get_jaw_anchor(sid, angle), expr, angle, jaw_col=jcol))

    return {
        "ears_back": back,
        "head": head,
        "markings": mark,
        "eyes": eyes,
        "nose_muzzle": muzzle,
    }
