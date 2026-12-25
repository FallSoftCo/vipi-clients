"""Reusable lineless gouache PlaceSceneCanvas DSL for Horizon v6 1-by-1 crafted place scenes.

Canonical cinematic viewBox: 960 x 320 (groundY = 232.0).
Each crafted place scene decomposes into 8 ordered semantic layers so Kotlin Compose and SwiftUI
can parallax, tint, and light-react identically from one compact gzipped pack:
  sky_haze, far_horizon, mid_water, mid_landmark, mid_architecture,
  near_street, ground_surface, lit_night
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad

PLACE_VB_W = 960.0
PLACE_VB_H = 320.0
PLACE_GROUND_Y = 232.0

SCENE_LAYERS = (
    "sky_haze",
    "far_horizon",
    "mid_water",
    "mid_landmark",
    "mid_architecture",
    "near_street",
    "ground_surface",
    "lit_night",
)


class PlaceSceneCanvas:
    """Builds a single richly detailed lineless gouache place scene with 8 semantic layers."""

    def __init__(self, place_id: str, name: str, subtitle: str, ground_y: float = PLACE_GROUND_Y) -> None:
        self.place_id = place_id
        self.name = name
        self.subtitle = subtitle
        self.ground_y = ground_y
        self.layers: dict[str, list[dict[str, Any]]] = {k: [] for k in SCENE_LAYERS}

    def _add(self, layer: str, prim: dict[str, Any]) -> None:
        assert layer in self.layers, f"Unknown layer {layer!r}"
        self.layers[layer].append(prim)

    def rect(
        self,
        layer: str,
        x: float,
        y: float,
        w: float,
        h: float,
        fill: str | None = None,
        grad: dict[str, Any] | None = None,
        a: float = 1.0,
        rx: float = 0.0,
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
        self._add(layer, p)

    def ellipse(
        self,
        layer: str,
        cx: float,
        cy: float,
        rx: float,
        ry: float,
        fill: str | None = None,
        grad: dict[str, Any] | None = None,
        a: float = 1.0,
    ) -> None:
        p: dict[str, Any] = {"t": "e", "cx": _r(cx), "cy": _r(cy), "rx": _r(rx), "ry": _r(ry)}
        if grad is not None:
            p["g"] = grad
        elif fill is not None:
            p["f"] = fill
        if a < 0.999:
            p["a"] = _r(a)
        self._add(layer, p)

    def path(
        self,
        layer: str,
        d: str,
        fill: str | None = None,
        grad: dict[str, Any] | None = None,
        a: float = 1.0,
    ) -> None:
        p: dict[str, Any] = {"t": "p", "d": d}
        if grad is not None:
            p["g"] = grad
        elif fill is not None:
            p["f"] = fill
        if a < 0.999:
            p["a"] = _r(a)
        self._add(layer, p)

    def poly(
        self,
        layer: str,
        pts: list[tuple[float, float]],
        fill: str | None = None,
        grad: dict[str, Any] | None = None,
        a: float = 1.0,
    ) -> None:
        if len(pts) < 3:
            return
        parts = [f"M{_r(pts[0][0])},{_r(pts[0][1])}"]
        for px, py in pts[1:]:
            parts.append(f"L{_r(px)},{_r(py)}")
        parts.append("Z")
        self.path(layer, "".join(parts), fill=fill, grad=grad, a=a)

    def beam(
        self,
        layer: str,
        x0: float,
        y0: float,
        x1: float,
        y1: float,
        thickness: float,
        fill: str,
        a: float = 1.0,
    ) -> None:
        """Filled oriented quad between (x0, y0) and (x1, y1) — zero stroked wireframes!"""
        dx = x1 - x0
        dy = y1 - y0
        length = math.hypot(dx, dy)
        if length < 0.05:
            return
        nx = (-dy / length) * (thickness * 0.5)
        ny = (dx / length) * (thickness * 0.5)
        self.poly(
            layer,
            [
                (x0 + nx, y0 + ny),
                (x1 + nx, y1 + ny),
                (x1 - nx, y1 - ny),
                (x0 - nx, y0 - ny),
            ],
            fill=fill,
            a=a,
        )

    def cable_quad(
        self,
        layer: str,
        x0: float,
        y0: float,
        cx: float,
        cy: float,
        x1: float,
        y1: float,
        thickness: float,
        fill: str,
        steps: int = 18,
        a: float = 1.0,
    ) -> None:
        """Filled parabolic ribbon along a quadratic Bezier curve."""
        top_pts: list[tuple[float, float]] = []
        bot_pts: list[tuple[float, float]] = []
        half = thickness * 0.5
        for i in range(steps + 1):
            t = i / steps
            mt = 1.0 - t
            px = mt * mt * x0 + 2 * mt * t * cx + t * t * x1
            py = mt * mt * y0 + 2 * mt * t * cy + t * t * y1
            top_pts.append((px, py - half))
            bot_pts.append((px, py + half))
        self.poly(layer, top_pts + list(reversed(bot_pts)), fill=fill, a=a)

    def arch_win(
        self,
        layer: str,
        x: float,
        y: float,
        w: float,
        h: float,
        fill: str,
        a: float = 1.0,
    ) -> None:
        r = w * 0.5
        d = (
            f"M{_r(x)},{_r(y + h)}"
            f"L{_r(x)},{_r(y + r)}"
            f"Q{_r(x)},{_r(y)},{_r(x + r)},{_r(y)}"
            f"Q{_r(x + w)},{_r(y)},{_r(x + w)},{_r(y + r)}"
            f"L{_r(x + w)},{_r(y + h)}Z"
        )
        self.path(layer, d, fill=fill, a=a)

    def cloud_wisp(
        self,
        cx: float,
        cy: float,
        w: float,
        h: float,
        top_col: str,
        bot_col: str,
        a: float = 0.65,
    ) -> None:
        """Sculpted tapered gouache cloud ribbon with sunlit underside."""
        hw = w * 0.5
        d = (
            f"M{_r(cx - hw)},{_r(cy + h * 0.25)}"
            f"Q{_r(cx - hw * 0.5)},{_r(cy - h * 0.7)},{_r(cx - hw * 0.1)},{_r(cy - h * 0.45)}"
            f"Q{_r(cx + hw * 0.25)},{_r(cy - h * 1.0)},{_r(cx + hw * 0.55)},{_r(cy - h * 0.35)}"
            f"Q{_r(cx + hw * 0.85)},{_r(cy - h * 0.1)},{_r(cx + hw)},{_r(cy + h * 0.35)}"
            f"Q{_r(cx)},{_r(cy + h * 0.65)},{_r(cx - hw)},{_r(cy + h * 0.25)}Z"
        )
        self.path("sky_haze", d, grad=lin_grad(cx, cy - h, cx, cy + h * 0.5, top_col, bot_col, a, a * 0.75))

    def foliage_crown(
        self,
        layer: str,
        cx: float,
        cy: float,
        rx: float,
        ry: float,
        deep_col: str,
        mid_col: str,
        hi_col: str,
    ) -> None:
        """Lush multi-lobed organic tree canopy (zero lollipop circles!)."""
        self.ellipse(layer, cx + rx * 0.10, cy + ry * 0.14, rx * 0.96, ry * 0.68, deep_col)
        self.ellipse(layer, cx - rx * 0.44, cy + ry * 0.08, rx * 0.58, ry * 0.56, deep_col)
        self.ellipse(layer, cx + rx * 0.46, cy + ry * 0.06, rx * 0.54, ry * 0.54, mix(deep_col, mid_col, 0.35))
        self.ellipse(layer, cx - rx * 0.18, cy - ry * 0.12, rx * 0.78, ry * 0.62, mid_col)
        self.ellipse(layer, cx + rx * 0.26, cy - ry * 0.16, rx * 0.56, ry * 0.52, mix(mid_col, hi_col, 0.35))
        self.ellipse(layer, cx - rx * 0.28, cy - ry * 0.34, rx * 0.52, ry * 0.38, hi_col)
        self.ellipse(layer, cx + rx * 0.14, cy - ry * 0.30, rx * 0.36, ry * 0.26, mix(hi_col, "#FFF4D8", 0.35), a=0.72)

    def glow_halo(self, cx: float, cy: float, r: float, core: str, edge: str, a0: float = 0.78) -> None:
        self.ellipse("lit_night", cx, cy, r, r, grad=rad_grad(cx, cy, r, core, edge, a0, 0.0))

    def total_primitives(self) -> int:
        return sum(len(v) for v in self.layers.values())

    def to_scene_dict(self) -> dict[str, Any]:
        return {
            "id": self.place_id,
            "name": self.name,
            "subtitle": self.subtitle,
            "viewBoxW": PLACE_VB_W,
            "viewBoxH": PLACE_VB_H,
            "groundY": self.ground_y,
            "layers": self.layers,
        }
