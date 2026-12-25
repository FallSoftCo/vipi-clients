"""Pure lineless Monument Valley x Studio Ghibli gouache shape DSL for Horizon v4.0 buildings.

All coordinates use the canonical 200x180 building viewBox (baseline groundY = 172.0).
Every building is composed strictly from filled polygons, rounded rects, ellipses, and smooth
cubic/quadratic paths with directional sunlit-left / cool-plum-shaded-right lighting and zero
dark wireframe strokes. Coordinates are rounded to 1 decimal place for compact gzip storage.
"""

from __future__ import annotations

import math
from typing import Any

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


def lit(base: str) -> str:
    return mix(base, "#FFF8EC", 0.14)


def shade(base: str) -> str:
    return mix(base, "#4D3D58", 0.28)


def deep(base: str) -> str:
    return mix(base, "#32243A", 0.46)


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


class BuildingCanvas:
    """Builds a single lineless gouache building entry with base & night-lit primitive lists."""

    def __init__(
        self,
        bid: str,
        name: str,
        category: str,
        biomes: list[str],
        region: str,
        place_type: str,
    ) -> None:
        self.bid = bid
        self.name = name
        self.category = category
        self.biomes = biomes
        self.region = region
        self.place_type = place_type
        self.prims: list[dict[str, Any]] = []
        self.lit_prims: list[dict[str, Any]] = []
        # Soft directional ground contact shadow on every building
        self.ellipse(100, GROUND_Y + 1, 78, 6.5, "#3E2A36", a=0.20)

    def _target(self, is_lit: bool) -> list[dict[str, Any]]:
        return self.lit_prims if is_lit else self.prims

    def rect(
        self,
        x: float,
        y: float,
        w: float,
        h: float,
        fill: str | None = None,
        grad: dict[str, Any] | None = None,
        a: float = 1.0,
        rx: float = 0.0,
        is_lit: bool = False,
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
        self,
        cx: float,
        cy: float,
        rx: float,
        ry: float,
        fill: str | None = None,
        grad: dict[str, Any] | None = None,
        a: float = 1.0,
        is_lit: bool = False,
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
        self,
        pts: list[tuple[float, float]],
        fill: str | None = None,
        grad: dict[str, Any] | None = None,
        a: float = 1.0,
        is_lit: bool = False,
    ) -> None:
        if len(pts) < 3:
            return
        d = f"M{_r(pts[0][0])},{_r(pts[0][1])}" + "".join(
            f"L{_r(px)},{_r(py)}" for px, py in pts[1:]
        ) + "Z"
        self.path(d, fill=fill, grad=grad, a=a, is_lit=is_lit)

    def path(
        self,
        d: str,
        fill: str | None = None,
        grad: dict[str, Any] | None = None,
        a: float = 1.0,
        is_lit: bool = False,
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
        self,
        x: float,
        y: float,
        w: float,
        h: float,
        fill: str | None = None,
        grad: dict[str, Any] | None = None,
        a: float = 1.0,
        is_lit: bool = False,
    ) -> None:
        r = w * 0.5
        ay = min(y + r, y + h)
        # Smooth two-cubic semicircle top arch
        k = r * 0.5523
        d = (
            f"M{_r(x)},{_r(y + h)}"
            f"L{_r(x)},{_r(ay)}"
            f"C{_r(x)},{_r(ay - k)},{_r(x + r - k)},{_r(y)},{_r(x + r)},{_r(y)}"
            f"C{_r(x + r + k)},{_r(y)},{_r(x + w)},{_r(ay - k)},{_r(x + w)},{_r(ay)}"
            f"L{_r(x + w)},{_r(y + h)}Z"
        )
        self.path(d, fill=fill, grad=grad, a=a, is_lit=is_lit)

    def dome(
        self,
        cx: float,
        base_y: float,
        rx: float,
        ry: float,
        base_color: str,
        ribs: bool = True,
    ) -> None:
        k_x = rx * 0.5523
        k_y = ry * 0.5523
        d = (
            f"M{_r(cx - rx)},{_r(base_y)}"
            f"C{_r(cx - rx)},{_r(base_y - k_y)},{_r(cx - k_x)},{_r(base_y - ry)},{_r(cx)},{_r(base_y - ry)}"
            f"C{_r(cx + k_x)},{_r(base_y - ry)},{_r(cx + rx)},{_r(base_y - k_y)},{_r(cx + rx)},{_r(base_y)}Z"
        )
        self.path(d, grad=lin_grad(cx - rx, base_y - ry, cx + rx, base_y, lit(base_color), shade(base_color)))
        if ribs:
            self.ellipse(cx - rx * 0.34, base_y - ry * 0.44, rx * 0.14, ry * 0.36, "#FFF8EC", a=0.22)
            self.ellipse(cx + rx * 0.34, base_y - ry * 0.42, rx * 0.12, ry * 0.34, deep(base_color), a=0.24)

    def two_plane_wall(
        self,
        x: float,
        y: float,
        front_w: float,
        side_w: float,
        h: float,
        base_color: str,
        texture: str = "plaster",
        plinth: bool = True,
        seed: int = 1,
    ) -> None:
        f_lit = lit(base_color)
        f_bot = mix(f_lit, shade(base_color), 0.18)
        self.rect(x, y, front_w + 0.6, h, grad=lin_grad(x, y, x, y + h, f_lit, f_bot))
        if texture == "brick":
            self.masonry_clusters(x, y, front_w, h, base_color, bw=max(7.0, front_w * 0.11), bh=4.5, count=10, seed=seed)
        elif texture == "stone":
            self.masonry_clusters(x, y, front_w, h, base_color, bw=max(9.0, front_w * 0.16), bh=6.0, count=7, seed=seed)
        elif texture == "wood":
            self.wood_planks(x, y, front_w, h, base_color, count=7)
        else:
            self.plaster_mottle(x, y, front_w, h, base_color, seed=seed)
        if side_w > 0.5:
            s_col = shade(base_color)
            self.rect(x + front_w, y, side_w, h, s_col)
            if texture == "wood":
                self.wood_planks(x + front_w, y, side_w, h, s_col, count=3)
            elif texture in ("brick", "stone"):
                self.masonry_clusters(x + front_w, y, side_w, h, s_col, bw=max(6.0, side_w * 0.32), bh=5.0, count=4, seed=seed + 5)
        if plinth:
            ph = max(4.5, h * 0.10)
            pb = mix(shade(base_color), "#786862", 0.36)
            self.rect(x, y + h - ph, front_w + 0.6, ph, pb)
            self.rect(x, y + h - ph, front_w + side_w, 1.8, lit("#ECE0D4"), a=0.52)
            if side_w > 0.5:
                self.rect(x + front_w, y + h - ph, side_w, ph, deep(base_color))

    def eaves_shadow(self, x: float, y: float, w: float, depth: float = 7.0) -> None:
        self.poly(
            [(x, y), (x + w, y), (x + w, y + depth * 0.62), (x, y + depth)],
            "#322036",
            a=0.22,
        )

    def plaster_mottle(self, x: float, y: float, w: float, h: float, base: str, seed: int = 1) -> None:
        hi = mix(base, "#FFFBF2", 0.28)
        lo = mix(base, "#7C5A52", 0.18)
        pts = [(0.22, 0.26, 0.28), (0.72, 0.34, 0.24), (0.38, 0.70, 0.30)]
        for i, (fx, fy, rf) in enumerate(pts):
            sh = ((seed * 13 + i * 29) % 10 - 5) * 0.02
            self.ellipse(x + w * (fx + sh), y + h * fy, w * rf * 0.55, h * rf * 0.34, hi if i % 2 == 0 else lo, a=0.18)

    def masonry_clusters(
        self,
        x: float,
        y: float,
        w: float,
        h: float,
        base: str,
        bw: float = 8.0,
        bh: float = 5.0,
        count: int = 8,
        seed: int = 1,
    ) -> None:
        cols = max(2, int(w // bw))
        rows = max(2, int(h // bh))
        hi = mix(base, "#FFF2D8", 0.24)
        lo = mix(base, "#422826", 0.24)
        warm = mix(base, "#D87A52", 0.20)
        for i in range(count):
            r = (seed * 7 + i * 11) % rows
            c = (seed * 13 + i * 17 + r * 3) % cols
            bx = x + c * bw + (bw * 0.45 if r % 2 == 1 else 0.0)
            by = y + r * bh
            if bx + bw > x + w - 1 or by + bh > y + h - 2:
                continue
            tone = lo if i % 3 == 0 else (hi if i % 3 == 1 else warm)
            self.rect(bx, by, bw * 0.86, bh * 0.76, tone, a=0.34, rx=1.0)

    def wood_planks(self, x: float, y: float, w: float, h: float, base: str, count: int = 7) -> None:
        pw = w / max(1, count)
        hi = mix(base, "#FFF4DC", 0.16)
        lo = mix(base, "#3A251B", 0.18)
        for i in range(count):
            self.rect(x + i * pw, y, max(1.0, pw - 0.7), h, hi if i % 2 == 0 else lo, a=0.26)

    def cutout_window(
        self,
        x: float,
        y: float,
        w: float,
        h: float,
        arched: bool = False,
        shutters: str | None = None,
        flowerbox: bool = False,
        mullions: bool = True,
        day_tint: str = "#FFE9AC",
        night_halo: bool = True,
    ) -> None:
        if shutters:
            sw = w * 0.26
            self.rect(x - sw - 1.5, y, sw, h, lit(shutters), rx=1.4)
            self.rect(x + w + 1.5, y, sw, h, shade(shutters), rx=1.4)
        # Recessed reveal
        if arched:
            self.arch(x - 1.8, y - 1.8, w + 3.6, h + 3.6, "#4A363E", a=0.48)
            self.arch(x, y, w, h, grad=lin_grad(x, y, x, y + h, "#FBE8BE", "#B9CBE0" if day_tint == "#B9CBE0" else "#EAB25E"))
            self.arch(x, y, w, h, grad=lin_grad(x, y, x, y + h, "#FFF4BF", "#F09B38"), is_lit=True)
        else:
            self.rect(x - 1.8, y - 1.8, w + 3.6, h + 3.6, "#4A363E", a=0.48, rx=1.8)
            self.rect(x, y, w, h, grad=lin_grad(x, y, x, y + h, day_tint, mix(day_tint, "#E3A650", 0.35)), rx=1.4)
            self.rect(x, y, w, h, grad=lin_grad(x, y, x, y + h, "#FFF4BF", "#F09B38"), rx=1.4, is_lit=True)
        if night_halo:
            hr = max(w, h) * 1.15
            self.ellipse(x + w * 0.5, y + h * 0.5, hr, hr, grad=rad_grad(x + w * 0.5, y + h * 0.5, hr, "#FFD98A", "#FFD98A", 0.42, 0.0), is_lit=True)
        if mullions:
            mc = "#FFF8EC"
            mw = max(1.0, min(2.0, w * 0.055))
            self.rect(x + w * 0.5 - mw * 0.5, y, mw, h, mc, a=0.84)
            self.rect(x, y + h * 0.52 - mw * 0.5, w, mw, mc, a=0.84)
        self.rect(x - 2.2, y + h - 0.5, w + 4.4, max(2.4, h * 0.12), lit("#EAE0D4"), rx=1.0)
        if flowerbox:
            bh = max(3.6, h * 0.22)
            self.rect(x - 1.5, y + h - 0.5, w + 3.0, bh, shade("#9E5B46"), rx=1.4)
            for fx, fc in ((0.20, "#D65E58"), (0.48, "#56844E"), (0.76, "#F5A092")):
                self.ellipse(x + w * fx, y + h - bh * 0.18, bh * 0.42, bh * 0.40, fc)

    def striped_awning(
        self,
        left: float,
        right: float,
        top_y: float,
        bot_y: float,
        primary: str,
        cream: str = "#FFF6E8",
        stripes: int = 6,
    ) -> None:
        seg = (right - left) / stripes
        ah = bot_y - top_y
        self.eaves_shadow(left + 2, bot_y, right - left - 4, ah * 0.72)
        for i in range(stripes):
            x0 = left + i * seg
            x1 = x0 + seg
            tc = lit(primary) if i % 2 == 0 else lit(cream)
            vc = shade(primary) if i % 2 == 0 else shade(cream)
            self.poly([(x0 + 1.5, top_y), (x1 + 1.5, top_y), (x1, bot_y), (x0, bot_y)], tc)
            self.path(f"M{_r(x0)},{_r(bot_y)}L{_r(x1)},{_r(bot_y)}Q{_r((x0 + x1) * 0.5)},{_r(bot_y + ah * 0.62)},{_r(x0)},{_r(bot_y)}Z", vc)

    def foliage(
        self,
        cx: float,
        cy: float,
        rx: float,
        ry: float,
        deep_col: str = "#3E5E48",
        mid_col: str = "#648C62",
        lit_col: str = "#9EBC84",
        blossom: str | None = None,
    ) -> None:
        for dx, dy, s in ((-0.42, 0.12, 0.48), (-0.18, -0.32, 0.54), (0.20, -0.36, 0.50), (0.44, 0.04, 0.46), (0.04, 0.18, 0.54)):
            self.ellipse(cx + rx * dx, cy + ry * (dy + 0.14), rx * s * 0.58, ry * s * 0.52, deep_col)
        for dx, dy, s in ((-0.40, 0.10, 0.44), (-0.16, -0.32, 0.48), (0.18, -0.36, 0.46), (0.40, 0.02, 0.42)):
            self.ellipse(cx + rx * dx, cy + ry * dy, rx * s * 0.52, ry * s * 0.46, mid_col)
        for dx, dy, s in ((-0.24, -0.36, 0.36), (0.12, -0.40, 0.36)):
            self.ellipse(cx + rx * dx, cy + ry * dy, rx * s * 0.48, ry * s * 0.40, lit_col)
        if blossom:
            for dx, dy in ((-0.32, -0.06), (-0.04, -0.32), (0.26, -0.18), (0.34, 0.12)):
                self.ellipse(cx + rx * dx, cy + ry * dy, 2.6, 2.6, blossom, a=0.92)

    def chochin_lantern(self, cx: float, cy: float, lw: float = 9.0, lh: float = 15.0) -> None:
        self.ellipse(cx, cy, max(lw, lh) * 1.45, max(lw, lh) * 1.45, grad=rad_grad(cx, cy, max(lw, lh) * 1.45, "#FFD484", "#E87042", 0.58, 0.0), is_lit=True)
        self.rect(cx - 0.8, cy - lh * 0.72, 1.6, lh * 0.25, "#281D1E")
        self.ellipse(cx, cy, lw * 0.5, lh * 0.5, grad=rad_grad(cx - lw * 0.08, cy - lh * 0.08, lh * 0.65, "#FFECAA", "#C04236", 1.0, 1.0))
        self.ellipse(cx, cy, lw * 0.5, lh * 0.5, grad=rad_grad(cx, cy, lh * 0.6, "#FFF4C4", "#EC6D3E", 0.9, 0.6), is_lit=True)
        for rf in (-0.24, 0.0, 0.24):
            self.ellipse(cx, cy + lh * rf, lw * 0.48, 0.9, "#5A221C", a=0.32)
        cap_w, cap_h = lw * 0.58, 2.2
        self.rect(cx - cap_w * 0.5, cy - lh * 0.5 - 0.6, cap_w, cap_h, "#281D1E", rx=0.8)
        self.rect(cx - cap_w * 0.5, cy + lh * 0.5 - 1.6, cap_w, cap_h, "#281D1E", rx=0.8)
        self.poly([(cx - 1.0, cy + lh * 0.5 + 0.5), (cx + 1.0, cy + lh * 0.5 + 0.5), (cx + 2.2, cy + lh * 0.82), (cx - 2.2, cy + lh * 0.82)], "#A83430")

    def brass_sconce(self, x: float, y: float, s: float = 4.2) -> None:
        self.poly([(x - s * 0.45, y + s * 0.2), (x + s * 0.45, y + s * 0.2), (x + s * 1.8, y + s * 3.6), (x - s * 1.8, y + s * 3.6)], grad=lin_grad(x, y, x, y + s * 3.6, "#FFD98A", "#FFD98A", 0.46, 0.0), is_lit=True)
        self.rect(x - s * 0.22, y - s * 0.6, s * 0.44, s * 0.85, "#8C663B", rx=1.0)
        self.poly([(x - s * 0.26, y - s * 0.2), (x + s * 0.26, y - s * 0.2), (x + s * 0.72, y + s * 0.28), (x - s * 0.72, y + s * 0.28)], "#D2A45E")
        self.ellipse(x, y + s * 0.34, s * 0.24, s * 0.18, "#FFEEB0")

    def steam(self, x: float, top_y: float, scale: float = 1.0) -> None:
        for dx, dy, r in ((0.0, -6.0, 4.0), (5.0, -14.0, 5.6), (-1.5, -24.0, 6.8)):
            self.ellipse(x + dx * scale, top_y + dy * scale, r * scale, r * 0.72 * scale, "#FFFFFF", a=0.40)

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
