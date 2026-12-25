"""Pure lineless Monument Valley x Studio Ghibli gouache shape DSL for Horizon v4.0+ buildings.

All coordinates use the canonical 200x180 building viewBox (baseline groundY = 172.0).
Every building is composed strictly from filled polygons, rounded rects, ellipses, and smooth
cubic/quadratic paths with directional sunlit-left / cool-plum-shaded-right lighting and zero
dark wireframe strokes. Coordinates are rounded to 1 decimal place for compact gzip storage.
"""

from __future__ import annotations

import math
from typing import Any, Callable

VB_W = 200.0
VB_H = 180.0
GROUND_Y = 172.0


def _r(val: float) -> float:
    return round(float(val), 1)


def _hex_to_rgb(h: str) -> tuple[int, int, int]:
    s = h.lstrip("#")
    return int(s[0:2], 16), int(s[2:4], 16), int(s[4:6], 16)


def _rgb_to_hex(r: float, g: float, b: float) -> str:
    ri = max(0, min(255, int(round(r))))
    gi = max(0, min(255, int(round(g))))
    bi = max(0, min(255, int(round(b))))
    return f"#{ri:02X}{gi:02X}{bi:02X}"


def mix(c0: str, c1: str, t: float) -> str:
    r0, g0, b0 = _hex_to_rgb(c0)
    r1, g1, b1 = _hex_to_rgb(c1)
    u = max(0.0, min(1.0, t))
    return _rgb_to_hex(r0 + (r1 - r0) * u, g0 + (g1 - g0) * u, b0 + (b1 - b0) * u)


def lit(base: str, amount: float = 0.14) -> str:
    return mix(base, "#FFF8EC", amount)


def shade(base: str, amount: float = 0.28) -> str:
    return mix(base, "#4D3D58", amount)


def deep(base: str, amount: float = 0.46) -> str:
    return mix(base, "#32243A", amount)


def lin_grad(x0: float, y0: float, x1: float, y1: float, c0: str, c1: str, a0: float = 1.0, a1: float = 1.0) -> dict[str, Any]:
    return {
        "k": "lin",
        "x0": _r(x0),
        "y0": _r(y0),
        "x1": _r(x1),
        "y1": _r(y1),
        "s": [[0.0, c0, _r(a0)], [1.0, c1, _r(a1)]],
    }


def rad_grad(cx: float, cy: float, r: float, c0: str, c1: str, a0: float = 1.0, a1: float = 0.0) -> dict[str, Any]:
    return {
        "k": "rad",
        "x0": _r(cx),
        "y0": _r(cy),
        "r": _r(max(0.5, r)),
        "s": [[0.0, c0, _r(a0)], [1.0, c1, _r(a1)]],
    }


def _ri(val: float) -> int:
    return int(round(float(val)))


def scallop_path(cx: float, cy: float, w: float, h: float, lobes: int = 5, seed: int = 1, flat_bottom: bool = False) -> str:
    """Organic scalloped quadratic Bezier silhouette (integer coords for tight gzip)."""
    pts: list[tuple[float, float]] = []
    rx, ry = w * 0.5, h * 0.5
    count = max(6, lobes * 2)
    for i in range(count):
        ang = (i / count) * math.tau
        is_crest = i % 2 == 0
        wobble = 0.88 + ((i * 37 + seed * 19) % 23) / 100.0
        amp = 1.08 * wobble if is_crest else 0.78 * wobble
        vy = math.sin(ang) * ry * amp
        if flat_bottom and vy > 0:
            vy *= 0.58
        vx = math.cos(ang) * rx * (1.02 if abs(math.cos(ang)) > 0.7 else amp * 0.96)
        pts.append((cx + vx, cy + vy))
    n = len(pts)
    m0x = (pts[-1][0] + pts[0][0]) * 0.5
    m0y = (pts[-1][1] + pts[0][1]) * 0.5
    d = [f"M{_ri(m0x)},{_ri(m0y)}"]
    for i in range(n):
        p = pts[i]
        nxt = pts[(i + 1) % n]
        mx, my = (p[0] + nxt[0]) * 0.5, (p[1] + nxt[1]) * 0.5
        d.append(f"Q{_ri(p[0])},{_ri(p[1])},{_ri(mx)},{_ri(my)}")
    d.append("Z")
    return "".join(d)


class BuildingCanvas:
    """Builds a single lineless gouache building entry with base & night-lit primitive lists."""

    def __init__(self, bid: str, name: str, category: str, biomes: list[str], region: str, place_type: str) -> None:
        self.bid = bid
        self.name = name
        self.category = category
        self.biomes = biomes
        self.region = region
        self.place_type = place_type
        self.prims: list[dict[str, Any]] = []
        self.lit_prims: list[dict[str, Any]] = []
        # Soft directional ground contact shadow (offset slightly right from top-left sun)
        self.ellipse(104, GROUND_Y + 1.0, 76, 6.2, "#32202E", a=0.26)
        self.ellipse(100, GROUND_Y + 0.5, 64, 3.8, "#2A1824", a=0.20)

    def _target(self, is_lit: bool) -> list[dict[str, Any]]:
        return self.lit_prims if is_lit else self.prims

    def rect(
        self, x: float, y: float, w: float, h: float,
        fill: str | None = None, grad: dict[str, Any] | None = None,
        a: float = 1.0, rx: float = 0.0, is_lit: bool = False,
    ) -> None:
        p: dict[str, Any] = {"t": "r", "x": _r(x), "y": _r(y), "w": _r(w), "h": _r(h)}
        if rx > 0.0:
            p["rx"] = _r(rx)
        if grad is not None:
            p["g"] = grad
        elif fill is not None:
            p["f"] = fill
        if a < 0.999:
            p["a"] = _r(a)
        self._target(is_lit).append(p)

    def ellipse(
        self, cx: float, cy: float, rx: float, ry: float,
        fill: str | None = None, grad: dict[str, Any] | None = None,
        a: float = 1.0, is_lit: bool = False,
    ) -> None:
        p: dict[str, Any] = {"t": "e", "cx": _r(cx), "cy": _r(cy), "rx": _r(rx), "ry": _r(ry)}
        if grad is not None:
            p["g"] = grad
        elif fill is not None:
            p["f"] = fill
        if a < 0.999:
            p["a"] = _r(a)
        self._target(is_lit).append(p)

    def poly(
        self, pts: list[tuple[float, float]],
        fill: str | None = None, grad: dict[str, Any] | None = None,
        a: float = 1.0, is_lit: bool = False,
    ) -> None:
        if len(pts) < 3:
            return
        d = f"M{_r(pts[0][0])},{_r(pts[0][1])}" + "".join(f"L{_r(px)},{_r(py)}" for px, py in pts[1:]) + "Z"
        self.path(d, fill=fill, grad=grad, a=a, is_lit=is_lit)

    def beam(
        self, x0: float, y0: float, x1: float, y1: float, thickness: float,
        fill: str, a: float = 1.0, is_lit: bool = False,
    ) -> None:
        dx, dy = x1 - x0, y1 - y0
        length = math.hypot(dx, dy)
        if length < 0.05:
            return
        nx, ny = (-dy / length) * (thickness * 0.5), (dx / length) * (thickness * 0.5)
        self.poly([(x0 + nx, y0 + ny), (x1 + nx, y1 + ny), (x1 - nx, y1 - ny), (x0 - nx, y0 - ny)], fill=fill, a=a, is_lit=is_lit)

    def path(
        self, d: str, fill: str | None = None, grad: dict[str, Any] | None = None,
        a: float = 1.0, is_lit: bool = False,
    ) -> None:
        p: dict[str, Any] = {"t": "p", "d": d}
        if grad is not None:
            p["g"] = grad
        elif fill is not None:
            p["f"] = fill
        if a < 0.999:
            p["a"] = _r(a)
        self._target(is_lit).append(p)

    def arch(
        self, x: float, y: float, w: float, h: float,
        fill: str | None = None, grad: dict[str, Any] | None = None,
        a: float = 1.0, is_lit: bool = False,
    ) -> None:
        r = w * 0.5
        ay = min(y + r, y + h)
        k = r * 0.5523
        d = (
            f"M{_r(x)},{_r(y + h)}L{_r(x)},{_r(ay)}"
            f"C{_r(x)},{_r(ay - k)},{_r(x + r - k)},{_r(y)},{_r(x + r)},{_r(y)}"
            f"C{_r(x + r + k)},{_r(y)},{_r(x + w)},{_r(ay - k)},{_r(x + w)},{_r(ay)}"
            f"L{_r(x + w)},{_r(y + h)}Z"
        )
        self.path(d, fill=fill, grad=grad, a=a, is_lit=is_lit)

    def glow_halo(self, cx: float, cy: float, r: float, core: str = "#FFD98A", edge: str = "#E88E38", a0: float = 0.44) -> None:
        self.ellipse(cx, cy, r, r, grad=rad_grad(cx, cy, r, core, edge, a0, 0.0), is_lit=True)

    def dome(self, cx: float, base_y: float, rx: float, ry: float, base_color: str, ribs: bool = True) -> None:
        kx, ky = rx * 0.5523, ry * 0.5523
        d = (
            f"M{_r(cx - rx)},{_r(base_y)}"
            f"C{_r(cx - rx)},{_r(base_y - ky)},{_r(cx - kx)},{_r(base_y - ry)},{_r(cx)},{_r(base_y - ry)}"
            f"C{_r(cx + kx)},{_r(base_y - ry)},{_r(cx + rx)},{_r(base_y - ky)},{_r(cx + rx)},{_r(base_y)}Z"
        )
        self.path(d, grad=lin_grad(cx - rx, base_y - ry, cx + rx, base_y, lit(base_color), shade(base_color)))
        if ribs:
            self.ellipse(cx - rx * 0.34, base_y - ry * 0.44, rx * 0.14, ry * 0.36, "#FFF8EC", a=0.22)
            self.ellipse(cx + rx * 0.34, base_y - ry * 0.42, rx * 0.12, ry * 0.34, deep(base_color), a=0.24)

    def two_plane_wall(
        self, x: float, y: float, front_w: float, side_w: float, h: float,
        base_color: str, texture: str = "plaster", plinth: bool = True, seed: int = 1,
    ) -> None:
        f_lit = lit(base_color, 0.12)
        f_bot = mix(f_lit, shade(base_color), 0.22)
        self.rect(x, y, front_w + 0.6, h, grad=lin_grad(x, y, x, y + h, f_lit, f_bot))
        # Subtle warm sunlight bevel along left vertical corner edge
        self.rect(x, y, 2.2, h, "#FFF8EC", a=0.22)
        if texture == "brick":
            self.masonry_clusters(x, y, front_w, h, base_color, bw=max(7.0, front_w * 0.10), bh=4.2, count=16, seed=seed)
        elif texture == "stone":
            self.masonry_clusters(x, y, front_w, h, base_color, bw=max(9.0, front_w * 0.15), bh=5.8, count=10, seed=seed)
        elif texture == "wood":
            self.wood_planks(x, y, front_w, h, base_color, count=9)
        else:
            self.plaster_mottle(x, y, front_w, h, base_color, seed=seed)
        if side_w > 0.5:
            s_col = shade(base_color, 0.26)
            self.rect(x + front_w, y, side_w, h, grad=lin_grad(x + front_w, y, x + front_w + side_w, y + h, s_col, deep(base_color, 0.42)))
            # Crisp corner shadow seam separating sunlit front & shaded return wall
            self.rect(x + front_w, y, 1.8, h, "#2D1C28", a=0.20)
            if texture == "wood":
                self.wood_planks(x + front_w, y, side_w, h, s_col, count=4)
            elif texture in ("brick", "stone"):
                self.masonry_clusters(x + front_w, y, side_w, h, s_col, bw=max(6.0, side_w * 0.30), bh=4.8, count=6, seed=seed + 5)
            else:
                self.plaster_mottle(x + front_w, y, side_w, h, s_col, seed=seed + 5)
        if plinth:
            ph = max(5.2, h * 0.10)
            pb = mix(shade(base_color, 0.32), "#6E5E5A", 0.42)
            self.rect(x - 0.6, y + h - ph, front_w + 1.2, ph, pb)
            self.rect(x - 1.0, y + h - ph - 1.4, front_w + side_w + 1.6, 2.2, lit("#EDE2D6"), a=0.72)
            self.rect(x - 0.6, y + h - ph + 0.8, front_w + side_w + 0.8, 1.6, "#2E1C26", a=0.20)
            if side_w > 0.5:
                self.rect(x + front_w, y + h - ph, side_w, ph, deep(base_color, 0.50))

    def cornice_dentils(
        self, x: float, y: float, w: float, h: float, base: str,
        hi: str | None = None, shadow_col: str = "#2E1B24", step: float = 6.5, side_split_x: float | None = None,
    ) -> None:
        """Projecting cornice molding with sunlit cap, rhythmic dentils & cast facade drop shadow."""
        hi_col = hi or lit(base, 0.28)
        self.poly([(x + 0.8, y + h), (x + w, y + h), (x + w, y + h + 4.8), (x + 0.8, y + h + 6.2)], shadow_col, a=0.30)
        if side_split_x is not None and x < side_split_x < x + w:
            self.rect(x - 2.0, y, side_split_x - x + 2.4, h, base)
            self.rect(side_split_x, y, x + w - side_split_x + 2.0, h, shade(base, 0.30))
            self.rect(x - 3.0, y - 2.0, side_split_x - x + 3.4, 2.6, hi_col)
            self.rect(side_split_x, y - 2.0, x + w - side_split_x + 2.8, 2.6, shade(hi_col, 0.26))
        else:
            self.rect(x - 2.0, y, w + 4.0, h, base)
            self.rect(x - 3.0, y - 2.0, w + 6.0, 2.6, hi_col)
        dx = x + 2.0
        while dx < x + w - 4.0:
            dc = hi_col if (side_split_x is None or dx < side_split_x) else shade(hi_col, 0.26)
            self.rect(dx, y + h - 2.4, min(3.2, step * 0.48), 2.6, dc, a=0.78)
            dx += step

    def eaves_shadow(self, x: float, y: float, w: float, depth: float = 7.0) -> None:
        self.poly([(x, y), (x + w, y), (x + w, y + depth * 0.65), (x, y + depth)], "#2C1C2E", a=0.25)

    def plaster_mottle(self, x: float, y: float, w: float, h: float, base: str, seed: int = 1) -> None:
        hi = mix(base, "#FFFBF2", 0.28)
        lo = mix(base, "#7C5A52", 0.16)
        pts = [(0.20, 0.24, 0.28), (0.72, 0.32, 0.24), (0.36, 0.68, 0.30), (0.76, 0.72, 0.22)]
        for i, (fx, fy, rf) in enumerate(pts):
            sh = ((seed * 13 + i * 29) % 10 - 5) * 0.02
            self.ellipse(x + w * (fx + sh), y + h * fy, w * rf * 0.52, h * rf * 0.30, hi if i % 2 == 0 else lo, a=0.19)

    def masonry_clusters(
        self, x: float, y: float, w: float, h: float, base: str,
        bw: float = 8.0, bh: float = 4.6, count: int = 14, seed: int = 1,
    ) -> None:
        cols = max(2, int(w // bw))
        rows = max(2, int(h // bh))
        hi = mix(base, "#FFF0D6", 0.22)
        lo = mix(base, "#422426", 0.26)
        warm = mix(base, "#C86844", 0.18)
        for i in range(count):
            r = (seed * 7 + i * 11) % rows
            c = (seed * 13 + i * 17 + r * 3) % cols
            bx = x + c * bw + (bw * 0.45 if r % 2 == 1 else 0.0)
            by = y + r * bh
            if bx + bw > x + w - 1 or by + bh > y + h - 2:
                continue
            tone = lo if i % 3 == 0 else (hi if i % 3 == 1 else warm)
            self.rect(bx, by, bw * 0.86, bh * 0.68, tone, a=0.34, rx=0.6)

    def tile_roof_courses(self, x0_top: float, x1_top: float, y_top: float, x0_bot: float, x1_bot: float, y_bot: float, base: str, rows: int = 4) -> None:
        """Subtle horizontal shingle/tile course ridges across a sloped roof face."""
        hi = lit(base, 0.22)
        lo = shade(base, 0.26)
        for i in range(1, rows + 1):
            t = i / (rows + 1)
            lx = x0_top + (x0_bot - x0_top) * t
            rx = x1_top + (x1_bot - x1_top) * t
            ry = y_top + (y_bot - y_top) * t
            self.rect(lx + 1, ry, max(2.0, rx - lx - 2), 1.4, lo, a=0.34)
            self.rect(lx + 1, ry - 0.9, max(2.0, rx - lx - 2), 0.9, hi, a=0.22)

    def wood_planks(self, x: float, y: float, w: float, h: float, base: str, count: int = 8) -> None:
        pw = w / max(1, count)
        hi = mix(base, "#FFF4DC", 0.16)
        lo = mix(base, "#3A251B", 0.20)
        for i in range(count):
            self.rect(x + i * pw, y, max(1.0, pw - 0.7), h, hi if i % 2 == 0 else lo, a=0.24)

    def pendant_lamp(self, cx: float, top_y: float, cord_len: float, shade_col: str = "#36272C", is_lit: bool = False) -> None:
        """Williamsburg-style hanging Edison pendant silhouette for window interiors."""
        by = top_y + cord_len
        self.rect(cx - 0.45, top_y, 0.9, cord_len, shade_col, a=0.86, is_lit=is_lit)
        self.poly([(cx - 1.6, by - 0.4), (cx + 1.6, by - 0.4), (cx + 3.2, by + 1.6), (cx - 3.2, by + 1.6)], shade_col, is_lit=is_lit)
        self.ellipse(cx, by + 1.9, 1.5, 1.2, "#FFF6D2", a=0.96, is_lit=is_lit)

    def cutout_window(
        self, x: float, y: float, w: float, h: float,
        arched: bool = False, shutters: str | None = None, flowerbox: bool = False,
        mullions: bool = True, day_tint: str = "#4C6278", night_halo: bool = True,
        lintel_col: str | None = None, sill_col: str = "#DFD0BC",
        frame_col: str = "#3B2D32", interior: Callable[["BuildingCanvas", float, float, float, float, bool], None] | None = None,
        sheen: bool = True,
    ) -> None:
        """Deep recessed gouache window with lintel, sill, backlit interior & crisp night mullions."""
        if shutters:
            sw = max(4.8, w * 0.28)
            for sx, sc in ((x - sw - 1.8, lit(shutters, 0.10)), (x + w + 1.8, shade(shutters, 0.22))):
                self.rect(sx + 0.6, y + 1.0, sw, h, "#2C1C26", a=0.22, rx=0.8)
                self.rect(sx, y, sw, h, sc, rx=0.9)
                for ly in range(int(y + 3), int(y + h - 2), 4):
                    self.rect(sx + 1.0, ly, sw - 2.0, 1.2, deep(shutters, 0.42), a=0.45)

        # Recessed masonry/arch reveal + projecting lintel keystone
        rev_col = lintel_col or "#4A323A"
        lit_bottom_inset = 2.0 if flowerbox else 0.8
        if arched:
            self.arch(x - 2.2, y - 2.4, w + 4.4, h + 3.4, rev_col, a=0.68)
            self.arch(x, y, w, h, grad=lin_grad(x, y, x, y + h, shade(day_tint, 0.18), day_tint))
            self.arch(x + 1.0, y + 1.0, w - 2.0, max(2.0, h - 1.0 - lit_bottom_inset), grad=lin_grad(x, y, x, y + h, "#FFF4C4", "#EDA244"), a=0.92, is_lit=True)
        else:
            if lintel_col:
                self.rect(x - 2.6, y - 3.6, w + 5.2, 3.6, lintel_col, rx=0.6)
                self.rect(x - 2.6, y - 3.6, w + 5.2, 1.1, lit(lintel_col, 0.24))
            self.rect(x - 1.8, y - 1.6, w + 3.6, h + 2.6, "#2E202B", a=0.46, rx=1.2)
            self.rect(x, y, w, h, grad=lin_grad(x, y, x, y + h, shade(day_tint, 0.18), day_tint), rx=0.9)
            self.rect(x + 0.9, y + 0.9, w - 1.8, max(2.0, h - 0.9 - lit_bottom_inset), grad=lin_grad(x, y, x, y + h, "#FFF4C4", "#EDA244"), a=0.92, rx=0.6, is_lit=True)

        # Warm spill halo on surrounding wall at Blue Hour (drawn BEFORE crisp mullions!)
        if night_halo:
            hr = max(w, h) * 0.92
            self.glow_halo(x + w * 0.5, y + h * 0.52, hr, "#FFD888", "#E88E38", 0.36)

        # Interior silhouettes in BOTH Golden Hour base and Blue Hour lit layers
        if interior is not None:
            interior(self, x, y, w, h, False)
            interior(self, x, y, w, h, True)

        # Subtle diagonal glass sheen in daylight / golden hour
        if sheen:
            self.poly([(x + w * 0.12, y + h * 0.72), (x + w * 0.58, y + h * 0.14), (x + w * 0.74, y + h * 0.14), (x + w * 0.28, y + h * 0.72)], "#DCEBF6", a=0.22)

        # Crisp mullions in BOTH layers so Blue Hour glow never washes out window structure!
        if mullions:
            mw = max(1.1, min(1.8, w * 0.055))
            for is_l in (False, True):
                self.rect(x + w * 0.5 - mw * 0.5, y, mw, h, frame_col, a=0.90, is_lit=is_l)
                self.rect(x, y + h * 0.50 - mw * 0.5, w, mw, frame_col, a=0.90, is_lit=is_l)

        # Projecting stone sill + subtle drop shadow underneath
        self.rect(x - 2.0, y + h + 1.8, w + 4.0, 2.2, "#2A1B24", a=0.28)
        self.rect(x - 2.4, y + h - 0.6, w + 4.8, 3.0, sill_col, rx=0.6)
        self.rect(x - 2.4, y + h - 0.6, w + 4.8, 1.0, "#FFF8EC", a=0.52)

        if flowerbox:
            bh = max(4.0, min(5.4, h * 0.18))
            by_box = y + h - 0.2
            for is_l in (False, True):
                if not is_l:
                    self.rect(x - 1.2, by_box + bh - 0.4, w + 2.4, 2.4, "#2A1B24", a=0.24)
                self.rect(x - 1.6, by_box, w + 3.2, bh, shade("#9E5B46", 0.20 if not is_l else 0.34), rx=1.0, is_lit=is_l)
                if not is_l:
                    self.rect(x - 1.6, by_box, w + 3.2, 1.1, lit("#B86E56", 0.22))
                self.path(scallop_path(x + w * 0.5, by_box - 1.4, w * 0.98, bh * 1.25, lobes=5, seed=int(x), flat_bottom=True),
                          "#3B5E3F" if not is_l else "#2D4632", is_lit=is_l)
                self.path(scallop_path(x + w * 0.44, by_box - 2.0, w * 0.80, bh * 0.96, lobes=4, seed=int(x) + 3, flat_bottom=True),
                          "#5F8C58" if not is_l else "#4E784A", is_lit=is_l)
                for fx, fc in ((0.20, "#E0685A"), (0.48, "#F4C264"), (0.76, "#EE8880")):
                    self.ellipse(x + w * fx, by_box - 1.9, 1.9, 1.6, fc, a=0.95 if not is_l else 0.82, is_lit=is_l)

    def striped_awning(
        self, left: float, right: float, top_y: float, bot_y: float,
        primary: str, cream: str = "#FFF5E6", stripes: int = 7, shadow_depth: float | None = None,
    ) -> None:
        """Tapered scalloped striped cloth awning with sunlit fabric sheen & cast facade shadow."""
        w = right - left
        ah = bot_y - top_y
        seg = w / stripes
        sd = shadow_depth if shadow_depth is not None else max(5.5, ah * 0.44)
        flap_h = max(2.0, min(3.2, ah * 0.16))
        # Cast drop shadow projected down/right onto facade
        self.poly([(left + 2.0, bot_y + 0.8), (right + 2.0, bot_y + 0.8), (right + 4.5, bot_y + sd), (left + 1.5, bot_y + sd)], "#261620", a=0.34)
        self.rect(left - 0.5, bot_y - 0.4, w + 1.2, 2.0, "#24141E", a=0.36)
        for i in range(stripes):
            x0, x1 = left + i * seg, left + (i + 1) * seg
            tc = lit(primary, 0.08) if i % 2 == 0 else lit(cream, 0.06)
            vc = shade(primary, 0.18) if i % 2 == 0 else shade(cream, 0.18)
            self.poly([(x0 + 1.4, top_y), (x1 + 1.4, top_y), (x1 + 0.4, bot_y), (x0 - 0.4, bot_y)], tc)
            self.rect(x0 + 1.0, top_y + 0.6, max(1.0, seg - 1.4), ah * 0.24, "#FFF9EE", a=0.16)
            # Crisp short fabric scallop flap (flat top seam, subtle rounded bottom)
            d_flap = (
                f"M{_r(x0 - 0.4)},{_r(bot_y - 0.2)}L{_r(x1 + 0.4)},{_r(bot_y - 0.2)}"
                f"L{_r(x1 + 0.4)},{_r(bot_y + flap_h * 0.55)}"
                f"Q{_r((x0 + x1) * 0.5)},{_r(bot_y + flap_h * 1.45)},{_r(x0 - 0.4)},{_r(bot_y + flap_h * 0.55)}Z"
            )
            self.path(d_flap, vc)
        # Mounting rail bar
        self.rect(left + 0.4, top_y - 1.2, w + 1.4, 2.0, deep(primary, 0.44), rx=0.6)

    def panel_door(
        self, x: float, y: float, w: float, h: float, color: str,
        arched: bool = False, transom: bool = True, step_col: str = "#D4C4B0",
    ) -> None:
        """Recessed architectural door with transom/lite glow, recessed panels, brass knob & step."""
        frame = deep(color, 0.40)
        if arched:
            self.arch(x - 1.8, y - 1.8, w + 3.6, h + 1.8, frame)
            self.arch(x, y, w, h, color)
        else:
            self.rect(x - 1.8, y - 1.8, w + 3.6, h + 1.8, frame, rx=1.0)
            self.rect(x, y, w, h, color, rx=0.6)
        if transom:
            gw, gh = w * 0.62, min(h * 0.36, 17.0)
            gx, gy_w = x + (w - gw) * 0.5, y + (w * 0.28 if arched else 5.0)
            if arched:
                self.arch(gx - 0.8, gy_w - 0.8, gw + 1.6, gh + 1.6, frame)
                self.arch(gx, gy_w, gw, gh, grad=lin_grad(gx, gy_w, gx, gy_w + gh, "#5E7286", "#88A0B2"))
                self.arch(gx, gy_w, gw, gh, grad=lin_grad(gx, gy_w, gx, gy_w + gh, "#FFF2C0", "#E89C42"), a=0.92, is_lit=True)
            else:
                self.rect(gx - 0.8, gy_w - 0.8, gw + 1.6, gh + 1.6, frame, rx=0.6)
                self.rect(gx, gy_w, gw, gh, grad=lin_grad(gx, gy_w, gx, gy_w + gh, "#5E7286", "#88A0B2"), rx=0.4)
                self.rect(gx, gy_w, gw, gh, grad=lin_grad(gx, gy_w, gx, gy_w + gh, "#FFF2C0", "#E89C42"), a=0.92, rx=0.4, is_lit=True)
            for is_l in (False, True):
                self.rect(gx + gw * 0.5 - 0.5, gy_w, 1.0, gh, frame, a=0.85, is_lit=is_l)
                self.rect(gx, gy_w + gh * 0.52, gw, 1.0, frame, a=0.85, is_lit=is_l)
        # Sculpted lower recessed door panel & brass handle
        py = y + h * 0.56
        ph = max(6.0, h * 0.30)
        self.rect(x + w * 0.20, py, w * 0.60, ph, shade(color, 0.28), rx=0.8)
        self.rect(x + w * 0.24, py + 1.0, w * 0.52, 1.0, lit(color, 0.16), a=0.45)
        self.ellipse(x + w * 0.80, y + h * 0.54, 1.3, 1.3, "#E6BE64")
        # Threshold stone step
        self.rect(x - 2.6, y + h - 3.2, w + 5.2, 3.4, step_col, rx=0.6)
        self.rect(x - 2.6, y + h - 3.2, w + 5.2, 1.0, "#FFF8EC", a=0.55)

    def roof_chimney(self, x: float, top_y: float, w: float, h: float, brick_col: str = "#A85644", with_steam: bool = True) -> None:
        self.rect(x, top_y, w, h, grad=lin_grad(x, top_y, x + w, top_y, lit(brick_col, 0.12), shade(brick_col, 0.28)))
        self.rect(x, top_y + h * 0.28, w * 0.45, 2.2, "#FFF2DC", a=0.18)
        self.rect(x - 1.6, top_y - 2.4, w + 3.2, 3.6, shade(brick_col, 0.38), rx=0.6)
        self.rect(x - 1.6, top_y - 2.4, w + 3.2, 1.1, lit(brick_col, 0.24), a=0.58)
        # Clay flue pot
        self.rect(x + w * 0.28, top_y - 6.0, w * 0.44, 4.0, "#8E4A3A", rx=0.6)
        if with_steam:
            self.steam(x + w * 0.5, top_y - 7.5, 0.92)

    def potted_plant(
        self, cx: float, base_y: float, pot_w: float = 10.0, pot_h: float = 9.0,
        pot_col: str = "#BE664C", deep_col: str = "#385A42", mid_col: str = "#5D8A58",
        lit_col: str = "#98BE7E", blossom: str | None = None, seed: int = 1,
    ) -> None:
        pw, ph = pot_w * 0.5, pot_h
        self.poly([(cx - pw * 0.78, base_y), (cx + pw * 0.78, base_y), (cx + pw, base_y - ph), (cx - pw, base_y - ph)],
                  grad=lin_grad(cx - pw, base_y - ph, cx + pw, base_y, lit(pot_col, 0.14), shade(pot_col, 0.30)))
        self.rect(cx - pw - 1.2, base_y - ph - 1.4, pot_w + 2.4, 2.8, lit(pot_col, 0.12), rx=0.7)
        self.foliage(cx, base_y - ph - pot_w * 0.62, pot_w * 0.92, pot_w * 0.80, deep_col, mid_col, lit_col, blossom=blossom, seed=seed)

    def foliage(
        self, cx: float, cy: float, rx: float, ry: float,
        deep_col: str = "#355640", mid_col: str = "#5A8658", lit_col: str = "#98BE7C",
        blossom: str | None = None, seed: int = 1,
    ) -> None:
        """Sculpted multi-plane Bezier foliage cluster (ZERO flat circle blobs!)."""
        w, h = rx * 2.1, ry * 1.9
        lb = 5 if rx >= 11 else 4
        self.path(scallop_path(cx + rx * 0.12, cy + ry * 0.14, w, h, lobes=lb, seed=seed, flat_bottom=True), deep_col)
        self.path(scallop_path(cx - rx * 0.08, cy, w * 0.88, h * 0.84, lobes=max(3, lb - 1), seed=seed + 3, flat_bottom=True), mid_col)
        self.path(scallop_path(cx - rx * 0.22, cy - ry * 0.24, w * 0.56, h * 0.50, lobes=3, seed=seed + 7), lit_col)
        if blossom:
            for dx, dy in ((-0.34, -0.06), (-0.04, -0.32), (0.28, -0.14), (-0.12, 0.16)):
                self.ellipse(cx + rx * dx, cy + ry * dy, 1.9, 1.7, blossom, a=0.94)

    def chochin_lantern(self, cx: float, cy: float, lw: float = 9.0, lh: float = 15.0) -> None:
        self.glow_halo(cx, cy, max(lw, lh) * 1.45, "#FFD484", "#E87042", 0.58)
        self.rect(cx - 0.8, cy - lh * 0.72, 1.6, lh * 0.25, "#281D1E")
        self.ellipse(cx, cy, lw * 0.5, lh * 0.5, grad=rad_grad(cx - lw * 0.08, cy - lh * 0.08, lh * 0.65, "#FFECAA", "#C04236", 1.0, 1.0))
        self.ellipse(cx, cy, lw * 0.5, lh * 0.5, grad=rad_grad(cx, cy, lh * 0.6, "#FFF4C4", "#EC6D3E", 0.9, 0.6), is_lit=True)
        for rf in (-0.24, 0.0, 0.24):
            self.ellipse(cx, cy + lh * rf, lw * 0.48, 0.9, "#5A221C", a=0.32)
        cap_w = lw * 0.58
        self.rect(cx - cap_w * 0.5, cy - lh * 0.5 - 0.6, cap_w, 2.2, "#281D1E", rx=0.8)
        self.rect(cx - cap_w * 0.5, cy + lh * 0.5 - 1.6, cap_w, 2.2, "#281D1E", rx=0.8)
        self.poly([(cx - 1.0, cy + lh * 0.5 + 0.5), (cx + 1.0, cy + lh * 0.5 + 0.5), (cx + 2.2, cy + lh * 0.82), (cx - 2.2, cy + lh * 0.82)], "#A83430")

    def brass_sconce(self, x: float, y: float, s: float = 4.0) -> None:
        self.poly([(x - s * 0.45, y + s * 0.2), (x + s * 0.45, y + s * 0.2), (x + s * 2.2, y + s * 4.4), (x - s * 2.2, y + s * 4.4)],
                  grad=lin_grad(x, y, x, y + s * 4.4, "#FFD98A", "#FFD98A", 0.48, 0.0), is_lit=True)
        self.glow_halo(x, y + s * 0.4, s * 2.6, "#FFE6A2", "#E89238", 0.44)
        self.rect(x - s * 0.22, y - s * 0.6, s * 0.44, s * 0.85, "#6E4F30", rx=0.8)
        self.poly([(x - s * 0.28, y - s * 0.2), (x + s * 0.28, y - s * 0.2), (x + s * 0.78, y + s * 0.30), (x - s * 0.78, y + s * 0.30)], "#D8AA60")
        self.ellipse(x, y + s * 0.36, s * 0.26, s * 0.20, "#FFF2BA")

    def steam(self, x: float, top_y: float, scale: float = 1.0) -> None:
        """Curling calligraphic gouache smoke/steam wisps (zero plain stacked circles)."""
        for dx, dy, w, h, al in ((2.0, -4.5, 11.0, 4.2, 0.48), (8.0, -11.5, 16.0, 5.2, 0.36), (13.0, -20.0, 20.0, 6.2, 0.22)):
            s = scale
            cx, cy, hw, hh = x + dx * s, top_y + dy * s, w * 0.5 * s, h * 0.5 * s
            d = f"M{_r(cx - hw)},{_r(cy)}Q{_r(cx - hw * 0.2)},{_r(cy - hh * 1.4)},{_r(cx + hw * 0.2)},{_r(cy - hh * 0.4)}Q{_r(cx + hw * 0.7)},{_r(cy - hh * 0.2)},{_r(cx + hw)},{_r(cy + hh * 0.2)}Q{_r(cx)},{_r(cy + hh * 1.2)},{_r(cx - hw)},{_r(cy)}Z"
            self.path(d, "#F8EFE6", a=al)

    def clock_dial(self, cx: float, cy: float, r: float) -> None:
        self.ellipse(cx, cy, r * 1.16, r * 1.16, "#C59B50")
        self.ellipse(cx, cy, r, r, "#FFF8E8")
        self.ellipse(cx, cy, r, r, "#FFF2C2", a=0.72, is_lit=True)
        for i in range(12):
            ang = i * (math.pi / 6.0)
            tr = 1.1 if i % 3 == 0 else 0.6
            self.ellipse(cx + math.cos(ang) * r * 0.78, cy + math.sin(ang) * r * 0.78, tr, tr, "#3C2C2A")
        self.poly([(cx - 0.8, cy + 0.8), (cx + 0.8, cy - 0.8), (cx - r * 0.44, cy - r * 0.30), (cx - r * 0.48, cy - r * 0.20)], "#3C2C2A")
        self.poly([(cx - 0.8, cy - 0.8), (cx + 0.8, cy + 0.8), (cx + r * 0.62, cy - r * 0.32), (cx + r * 0.56, cy - r * 0.40)], "#3C2C2A")

    def water_pool(self, cx: float, cy: float, rx: float, ry: float, base: str = "#56B0B8") -> None:
        self.ellipse(cx, cy, rx, ry, grad=lin_grad(cx, cy - ry, cx, cy + ry, lit(base), shade(base)))
        self.rect(cx - rx * 0.52, cy - ry * 0.16, rx * 0.58, 2.0, "#DFF8FA", a=0.58, rx=1.0)
        self.rect(cx + rx * 0.08, cy + ry * 0.24, rx * 0.44, 1.8, "#DFF8FA", a=0.48, rx=1.0)

    def to_dict(self) -> dict[str, Any]:
        return {
            "id": self.bid,
            "name": self.name,
            "category": self.category,
            "biomes": self.biomes,
            "region": self.region,
            "placeType": self.place_type,
            "viewBoxW": VB_W,
            "viewBoxH": VB_H,
            "primitives": self.prims,
            "litPrimitives": self.lit_prims,
        }
