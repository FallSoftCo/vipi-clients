"""Reusable lineless gouache PlaceSceneCanvas DSL for Horizon v6.1+ 1-by-1 crafted place scenes.

Canonical cinematic viewBox: 960 x 320 (groundY = 232.0).
Zero strokes, pure filled vector geometry (`p`/`r`/`e` + linear/radial gradients) organized into
8 semantic depth layers so Kotlin Compose and SwiftUI render pixel-identically from one compact
gzipped pack:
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


def _scallop_cloud_path(cx: float, cy: float, w: float, h: float, lobes: int = 5, seed: int = 0) -> str:
    """Generates a billowing organic Bezier cloud/leaf-cluster silhouette (zero circle blobs!)."""
    pts: list[tuple[float, float]] = []
    rx = w * 0.5
    ry = h * 0.5
    count = max(6, lobes * 2)
    for i in range(count):
        ang = (i / count) * math.tau
        is_crest = i % 2 == 0
        wobble = 0.88 + ((i * 37 + seed * 19) % 23) / 100.0
        amp = 1.08 * wobble if is_crest else 0.78 * wobble
        # Slightly flatten underside for cumulus realism
        vy = math.sin(ang) * ry * amp
        if vy > 0:
            vy *= 0.62
        vx = math.cos(ang) * rx * (1.02 if abs(math.cos(ang)) > 0.7 else amp * 0.96)
        pts.append((cx + vx, cy + vy))
    # Smooth closed quadratic spline passing through midpoints
    n = len(pts)
    m0x = (pts[-1][0] + pts[0][0]) * 0.5
    m0y = (pts[-1][1] + pts[0][1]) * 0.5
    d = [f"M{_r(m0x)},{_r(m0y)}"]
    for i in range(n):
        p = pts[i]
        nxt = pts[(i + 1) % n]
        mx = (p[0] + nxt[0]) * 0.5
        my = (p[1] + nxt[1]) * 0.5
        d.append(f"Q{_r(p[0])},{_r(p[1])},{_r(mx)},{_r(my)}")
    d.append("Z")
    return "".join(d)


class PlaceSceneCanvas:
    """Builds a richly detailed lineless gouache place scene with 8 semantic layers."""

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
        assert not isinstance(fill, dict), "Pass grad=... keyword argument instead of positional dict"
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
        assert not isinstance(fill, dict), "Pass grad=... keyword argument instead of positional dict"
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
        dx = x1 - x0
        dy = y1 - y0
        length = math.hypot(dx, dy)
        if length < 0.05:
            return
        nx = (-dy / length) * (thickness * 0.5)
        ny = (dx / length) * (thickness * 0.5)
        self.poly(
            layer,
            [(x0 + nx, y0 + ny), (x1 + nx, y1 + ny), (x1 - nx, y1 - ny), (x0 - nx, y0 - ny)],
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

    def wave_glint(self, layer: str, cx: float, cy: float, w: float, h: float, fill: str, a: float = 0.45) -> None:
        """Tapered calligraphic gouache wave lens (zero flat horizontal bars!)."""
        hw = w * 0.5
        d = (
            f"M{_r(cx - hw)},{_r(cy)}"
            f"Q{_r(cx)},{_r(cy - h)},{_r(cx + hw)},{_r(cy)}"
            f"Q{_r(cx)},{_r(cy + h * 0.55)},{_r(cx - hw)},{_r(cy)}Z"
        )
        self.path(layer, d, fill=fill, a=a)

    def cumulus_bank(
        self,
        cx: float,
        cy: float,
        w: float,
        h: float,
        top_col: str,
        mid_col: str,
        bot_glow: str,
        a: float = 0.62,
        seed: int = 1,
    ) -> None:
        """Editorial billowing cumulus bank with glowing sunlit peach underside."""
        hw = w * 0.5
        # Soft back shadow shelf
        d_main = (
            f"M{_r(cx - hw)},{_r(cy + h * 0.30)}"
            f"Q{_r(cx - hw * 0.72)},{_r(cy - h * 0.34)},{_r(cx - hw * 0.40)},{_r(cy - h * 0.22)}"
            f"Q{_r(cx - hw * 0.22)},{_r(cy - h * 0.88)},{_r(cx + hw * 0.04)},{_r(cy - h * 0.56)}"
            f"Q{_r(cx + hw * 0.28)},{_r(cy - h * 1.05)},{_r(cx + hw * 0.54)},{_r(cy - h * 0.40)}"
            f"Q{_r(cx + hw * 0.80)},{_r(cy - h * 0.28)},{_r(cx + hw)},{_r(cy + h * 0.32)}"
            f"Q{_r(cx + hw * 0.32)},{_r(cy + h * 0.52)},{_r(cx - hw * 0.24)},{_r(cy + h * 0.48)}"
            f"Q{_r(cx - hw * 0.76)},{_r(cy + h * 0.44)},{_r(cx - hw)},{_r(cy + h * 0.30)}Z"
        )
        self.path("sky_haze", d_main, grad=lin_grad(cx, cy - h, cx, cy + h * 0.48, top_col, mid_col, a, a * 0.78))
        # Sunlit apricot rim underside band
        self.path(
            "sky_haze",
            f"M{_r(cx - hw * 0.88)},{_r(cy + h * 0.22)}"
            f"Q{_r(cx - hw * 0.32)},{_r(cy + h * 0.02)},{_r(cx + hw * 0.14)},{_r(cy + h * 0.18)}"
            f"Q{_r(cx + hw * 0.56)},{_r(cy + h * 0.06)},{_r(cx + hw * 0.90)},{_r(cy + h * 0.26)}"
            f"Q{_r(cx + hw * 0.28)},{_r(cy + h * 0.46)},{_r(cx - hw * 0.88)},{_r(cy + h * 0.22)}Z",
            grad=lin_grad(cx, cy + h * 0.04, cx, cy + h * 0.44, bot_glow, bot_glow, a * 0.85, 0.0),
        )
        # Puff highlight cap shifted slightly west (sunward!)
        puff_x = cx - hw * (0.14 + (seed % 3) * 0.06)
        self.path(
            "sky_haze",
            _scallop_cloud_path(puff_x, cy - h * 0.26, w * 0.36, h * 0.44, lobes=4, seed=seed),
            fill=mix(top_col, "#FFF4E0", 0.32),
            a=a * 0.45,
        )

    def cirrus_streak(self, cx: float, cy: float, w: float, h: float, fill: str, a: float = 0.28) -> None:
        hw = w * 0.5
        d = (
            f"M{_r(cx - hw)},{_r(cy)}"
            f"Q{_r(cx - hw * 0.25)},{_r(cy - h)},{_r(cx + hw * 0.18)},{_r(cy - h * 0.35)}"
            f"Q{_r(cx + hw * 0.65)},{_r(cy - h * 0.15)},{_r(cx + hw)},{_r(cy + h * 0.1)}"
            f"Q{_r(cx + hw * 0.1)},{_r(cy + h * 0.65)},{_r(cx - hw)},{_r(cy)}Z"
        )
        self.path("sky_haze", d, fill=fill, a=a)

    def botanical_tree(
        self,
        tx: float,
        gy: float,
        height: float,
        crown_rx: float,
        crown_ry: float,
        deep_col: str,
        mid_col: str,
        hi_col: str,
        rim_col: str,
        bark_dark: str = "#4D3B34",
        bark_lit: str = "#8B7462",
        seed: int = 1,
        bounce_glow: bool = False,
        layer: str = "near_street",
    ) -> None:
        """Sculpted botanical Bezier tree (ZERO ellipse blobs!): forked bark trunk peeking through
        leaf gaps, 4 scalloped foliage tonal planes, outer twig tufts, iron pit grate & cast shadow."""
        # Directional cast shadow stretching SE across promenade
        self.poly(
            "ground_surface",
            [
                (tx - 6, gy + 2),
                (tx + 12, gy + 2),
                (tx + crown_rx * 1.45, gy + 16),
                (tx + crown_rx * 0.60, gy + 22),
                (tx - 2, gy + 10),
            ],
            grad=lin_grad(tx, gy + 2, tx + crown_rx * 1.3, gy + 19, "#241926", "#241926", 0.30, 0.05),
        )
        cy = gy - height * 0.72
        # Plane 1: Deep cool under-canopy scalloped shadow mass
        self.path(
            layer,
            _scallop_cloud_path(tx + 5, cy + 7, crown_rx * 2.12, crown_ry * 1.56, lobes=7, seed=seed),
            fill=deep_col,
        )
        # Tapered organic trunk + forked primary boughs peeking slightly into canopy gaps
        trunk_top = cy + crown_ry * 0.44
        self.poly(
            layer,
            [
                (tx - 6.8, gy + 1),
                (tx - 4.0, trunk_top + 10),
                (tx - 2.6, trunk_top - 4),
                (tx + 2.8, trunk_top - 4),
                (tx + 4.4, trunk_top + 12),
                (tx + 7.2, gy + 1),
            ],
            grad=lin_grad(tx - 7, gy, tx + 7, gy, bark_lit, bark_dark),
        )
        # Mottled sycamore/London-plane bark patches
        self.ellipse(layer, tx - 2.2, gy - height * 0.24, 1.8, 5.4, "#B8A68F", a=0.58)
        self.ellipse(layer, tx + 1.8, gy - height * 0.36, 1.4, 4.2, "#A89882", a=0.45)
        # Forked limbs reaching upward into the scalloped leaf clouds
        self.beam(layer, tx - 1.5, trunk_top + 4, tx - crown_rx * 0.44, cy + 4, 3.0, bark_dark)
        self.beam(layer, tx + 1.5, trunk_top + 3, tx + crown_rx * 0.42, cy + 2, 2.8, bark_dark)
        self.beam(layer, tx, trunk_top, tx - 2, cy - crown_ry * 0.16, 2.2, bark_dark)

        # Plane 2: Rich mid-foliage scalloped main crown & side boughs
        self.path(
            layer,
            _scallop_cloud_path(tx - 6, cy + 1, crown_rx * 1.78, crown_ry * 1.40, lobes=6, seed=seed + 3),
            fill=mid_col,
        )
        self.path(
            layer,
            _scallop_cloud_path(tx + crown_rx * 0.42, cy - 3, crown_rx * 1.05, crown_ry * 1.02, lobes=5, seed=seed + 7),
            fill=mix(deep_col, mid_col, 0.55),
        )
        # Plane 3: Warm sun-catching upper-left scalloped leaf clusters
        self.path(
            layer,
            _scallop_cloud_path(tx - crown_rx * 0.28, cy - crown_ry * 0.28, crown_rx * 1.18, crown_ry * 0.88, lobes=5, seed=seed + 11),
            fill=hi_col,
        )
        self.path(
            layer,
            _scallop_cloud_path(tx + crown_rx * 0.16, cy - crown_ry * 0.38, crown_rx * 0.82, crown_ry * 0.62, lobes=4, seed=seed + 13),
            fill=mix(mid_col, hi_col, 0.72),
        )
        # Plane 4: Delicate sunward golden rim highlight tufts & stray floating outer leaf sprigs
        self.path(
            layer,
            _scallop_cloud_path(tx - crown_rx * 0.40, cy - crown_ry * 0.48, crown_rx * 0.62, crown_ry * 0.44, lobes=4, seed=seed + 17),
            fill=rim_col,
            a=0.88,
        )
        for ox, oy, lr, col in [
            (-crown_rx * 0.96, 2, 5.2, mid_col),
            (-crown_rx * 0.68, -crown_ry * 0.68, 4.4, rim_col),
            (crown_rx * 0.92, -6, 4.8, deep_col),
            (crown_rx * 0.52, -crown_ry * 0.72, 4.2, hi_col),
            (crown_rx * 0.10, -crown_ry * 0.88, 3.8, rim_col),
        ]:
            self.path(layer, _scallop_cloud_path(tx + ox, cy + oy, lr * 2.1, lr * 1.6, lobes=3, seed=seed + int(abs(ox))), fill=col)

        # Wrought-iron NYC tree-pit grate & recessed soil bed
        self.rect(layer, tx - 16, gy - 1, 32, 3.2, "#3B2F2A", rx=0.8)
        self.rect(layer, tx - 17, gy - 3.6, 34, 2.8, "#29252E", rx=0.8)
        for gx in (-12, -6, 0, 6, 12):
            self.rect(layer, tx + gx - 0.6, gy - 3.6, 1.2, 3.0, "#46404E")

        # Warm Blue-Hour streetlamp bounce light kissing the under-canopy leaves!
        if bounce_glow:
            self.ellipse(
                "lit_night",
                tx,
                cy + crown_ry * 0.48,
                crown_rx * 0.68,
                crown_ry * 0.34,
                grad=rad_grad(tx, cy + crown_ry * 0.48, crown_rx * 0.68, "#FFD888", "#E88A38", 0.34, 0.0),
            )

    def scalloped_awning(
        self,
        layer: str,
        x: float,
        y: float,
        w: float,
        h: float,
        stripes: int,
        col_a: str,
        col_b: str,
        shadow_col: str = "#26181F",
    ) -> None:
        """Lived-in striped cloth awning with overhanging cast shadow, tapered panels & scallops."""
        # Cast drop shadow on facade below awning
        self.poly(layer, [(x + 2, y + h), (x + w + 2, y + h), (x + w + 5, y + h + 7), (x + 2, y + h + 7)], shadow_col, a=0.38)
        # Underside valance shadow strip
        self.rect(layer, x - 1, y + h - 1.5, w + 2, 3.5, shadow_col, a=0.45)
        sw = w / stripes
        for i in range(stripes):
            sx = x + i * sw
            col = col_a if i % 2 == 0 else col_b
            self.poly(layer, [(sx, y), (sx + sw + 0.3, y), (sx + sw + 1.4, y + h), (sx - 1.0, y + h)], col)
            # Subtle fabric sunlit top sheen
            self.rect(layer, sx + 0.8, y + 0.5, sw - 1.2, h * 0.28, "#FFF8EC", a=0.14)
            # Curved scallop flap
            self.ellipse(layer, sx + sw * 0.5, y + h, sw * 0.54, 3.8, col)

    def cornice_dentils(self, layer: str, x: float, y: float, w: float, h: float, base: str, hi: str, shade_col: str) -> None:
        """Projecting architectural cornice with sunlit cap, rhythmic dentil blocks & cast shadow."""
        self.rect(layer, x, y + h, w, 4.5, shade_col, a=0.36)  # cast shadow beneath cornice
        self.rect(layer, x - 2, y, w + 4, h, base)
        self.rect(layer, x - 3, y - 2.2, w + 6, 2.8, hi)
        dx = x + 2.0
        while dx < x + w - 4.0:
            self.rect(layer, dx, y + h - 2.4, 3.6, 2.6, hi, a=0.72)
            dx += 8.0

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
