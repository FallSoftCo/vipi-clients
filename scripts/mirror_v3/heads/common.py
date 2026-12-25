"""Shared helpers for Mirror v4 modular zoological head builders."""

from __future__ import annotations

import math

from ..geometry import cubic, ellipse_d, line, move, quad, tilted_ellipse_d
from ..schema import CREAM_HI, INK_LIGHT, Prim, lin_grad, rad_grad, shift_hex
from ..species_registry import SpeciesSpec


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
    rim_d = " ".join(tilted_ellipse_d(px - 0.4, py - ry * 0.34, rx * 0.56, ry * 0.28, ang) for px, py, rx, ry, ang in coords)
    return [
        Prim(d=dark_d, fill=shift_hex(col, -0.22)),
        Prim(d=lit_d, fill=shift_hex(col, 0.14), opacity=0.88),
        Prim(d=rim_d, fill=shift_hex(col, 0.34), opacity=0.45),
    ]


