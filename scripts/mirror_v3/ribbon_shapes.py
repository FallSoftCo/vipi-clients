"""Mirror v4.4 — Convert open SVG stroke paths into organic, sculpted, tapered
FILLED ribbon shapes (`fillRole`, zero `strokeRole` / `strokeWidth`) matching
Duolingo / Kurzgesagt / Monument Valley cut-paper illustration craft.
"""

from __future__ import annotations

import math
import re
from typing import Any

_TOKEN_RE = re.compile(r"[MLQCZmlqcz]|-?\d+(?:\.\d+)?")


def _fmt(v: float) -> str:
    s = f"{v:.1f}"
    return s[:-2] if s.endswith(".0") else s


def _quad_pts(p0: tuple[float, float], p1: tuple[float, float], p2: tuple[float, float], steps: int = 5) -> list[tuple[float, float]]:
    pts: list[tuple[float, float]] = []
    for i in range(1, steps + 1):
        t = i / steps
        mt = 1.0 - t
        pts.append((
            mt * mt * p0[0] + 2 * mt * t * p1[0] + t * t * p2[0],
            mt * mt * p0[1] + 2 * mt * t * p1[1] + t * t * p2[1],
        ))
    return pts


def _cubic_pts(
    p0: tuple[float, float],
    p1: tuple[float, float],
    p2: tuple[float, float],
    p3: tuple[float, float],
    steps: int = 6,
) -> list[tuple[float, float]]:
    pts: list[tuple[float, float]] = []
    for i in range(1, steps + 1):
        t = i / steps
        mt = 1.0 - t
        pts.append((
            mt * mt * mt * p0[0] + 3 * mt * mt * t * p1[0] + 3 * mt * t * t * p2[0] + t * t * t * p3[0],
            mt * mt * mt * p0[1] + 3 * mt * mt * t * p1[1] + 3 * mt * t * t * p2[1] + t * t * t * p3[1],
        ))
    return pts


def _line_pts(p0: tuple[float, float], p1: tuple[float, float], steps: int = 2) -> list[tuple[float, float]]:
    return [
        (p0[0] + (p1[0] - p0[0]) * (i / steps), p0[1] + (p1[1] - p0[1]) * (i / steps))
        for i in range(1, steps + 1)
    ]


def _parse_subpaths(d: str) -> list[list[tuple[float, float]]]:
    tokens = _TOKEN_RE.findall(d)
    subpaths: list[list[tuple[float, float]]] = []
    cur: list[tuple[float, float]] = []
    i = 0
    cmd = ""
    pos = (0.0, 0.0)
    start = (0.0, 0.0)
    while i < len(tokens):
        tok = tokens[i]
        if tok.isalpha():
            cmd = tok
            i += 1
            if cmd in ("Z", "z"):
                if len(cur) >= 2:
                    cur.extend(_line_pts(pos, start, steps=2))
                    subpaths.append(cur)
                cur = []
                pos = start
            continue
        if cmd in ("M", "m"):
            x, y = float(tokens[i]), float(tokens[i + 1])
            i += 2
            if cmd == "m":
                x, y = pos[0] + x, pos[1] + y
            if len(cur) >= 2:
                subpaths.append(cur)
            pos = (x, y)
            start = pos
            cur = [pos]
            cmd = "L" if cmd == "M" else "l"
        elif cmd in ("L", "l"):
            x, y = float(tokens[i]), float(tokens[i + 1])
            i += 2
            if cmd == "l":
                x, y = pos[0] + x, pos[1] + y
            nxt = (x, y)
            cur.extend(_line_pts(pos, nxt, steps=2))
            pos = nxt
        elif cmd in ("Q", "q"):
            cx, cy, x, y = float(tokens[i]), float(tokens[i + 1]), float(tokens[i + 2]), float(tokens[i + 3])
            i += 4
            if cmd == "q":
                cx, cy, x, y = pos[0] + cx, pos[1] + cy, pos[0] + x, pos[1] + y
            nxt = (x, y)
            cur.extend(_quad_pts(pos, (cx, cy), nxt, steps=5))
            pos = nxt
        elif cmd in ("C", "c"):
            c1x, c1y = float(tokens[i]), float(tokens[i + 1])
            c2x, c2y = float(tokens[i + 2]), float(tokens[i + 3])
            x, y = float(tokens[i + 4]), float(tokens[i + 5])
            i += 6
            if cmd == "c":
                c1x, c1y = pos[0] + c1x, pos[1] + c1y
                c2x, c2y = pos[0] + c2x, pos[1] + c2y
                x, y = pos[0] + x, pos[1] + y
            nxt = (x, y)
            cur.extend(_cubic_pts(pos, (c1x, c1y), (c2x, c2y), nxt, steps=6))
            pos = nxt
        else:
            i += 1
    if len(cur) >= 2:
        subpaths.append(cur)
    return subpaths


def _subpath_to_tapered_polygon(pts: list[tuple[float, float]], half_w: float, tip_ratio: float = 0.20) -> str:
    n = len(pts)
    if n < 2:
        return ""
    # Deduplicate near-zero consecutive points
    clean = [pts[0]]
    for p in pts[1:]:
        if math.hypot(p[0] - clean[-1][0], p[1] - clean[-1][1]) >= 0.15:
            clean.append(p)
    n = len(clean)
    if n < 2:
        x, y = clean[0]
        r = max(0.7, half_w)
        return f"M {_fmt(x - r)} {_fmt(y)} Q {_fmt(x)} {_fmt(y - r)} {_fmt(x + r)} {_fmt(y)} Q {_fmt(x)} {_fmt(y + r)} {_fmt(x - r)} {_fmt(y)} Z"

    # Compute cumulative arc length for smooth taper parameter t in [0, 1]
    cum = [0.0]
    for i in range(1, n):
        cum.append(cum[-1] + math.hypot(clean[i][0] - clean[i - 1][0], clean[i][1] - clean[i - 1][1]))
    total = max(0.01, cum[-1])

    left: list[tuple[float, float]] = []
    right: list[tuple[float, float]] = []
    for i in range(n):
        p_prev = clean[max(0, i - 1)]
        p_next = clean[min(n - 1, i + 1)]
        dx, dy = p_next[0] - p_prev[0], p_next[1] - p_prev[1]
        length = math.hypot(dx, dy)
        if length < 1e-4:
            nx, ny = 0.0, 1.0
        else:
            nx, ny = -dy / length, dx / length
        t = cum[i] / total
        # Sculpted organic taper: plump expressive middle, delicate rounded ends!
        profile = tip_ratio + (1.0 - tip_ratio) * (math.sin(math.pi * t) ** 0.72)
        hw = max(0.28, half_w * profile)
        px, py = clean[i]
        left.append((px + nx * hw, py + ny * hw))
        right.append((px - nx * hw, py - ny * hw))

    contour = left + list(reversed(right))
    return "M " + _fmt(contour[0][0]) + " " + _fmt(contour[0][1]) + " " + " ".join(f"L {_fmt(x)} {_fmt(y)}" for x, y in contour[1:]) + " Z"


def stroke_d_to_ribbon_d(d: str, stroke_width: float, tip_ratio: float = 0.20) -> str:
    """Convert one or more open stroke subpaths into a compound tapered filled ribbon path."""
    subpaths = _parse_subpaths(d)
    half_w = max(0.55, stroke_width * 0.56)
    parts = [_subpath_to_tapered_polygon(sp, half_w, tip_ratio=tip_ratio) for sp in subpaths]
    parts = [p for p in parts if p]
    return " ".join(parts) if parts else d


def convert_stroke_prim_to_filled_shape(prim: dict[str, Any], tip_ratio: float = 0.20) -> dict[str, Any]:
    """Return a copy of `prim` converted from uniform SVG stroke to tapered filled shape."""
    out = dict(prim)
    stroke_role = out.pop("strokeRole", None)
    sw = float(out.pop("strokeWidth", 1.8) or 1.8)
    out["d"] = stroke_d_to_ribbon_d(out["d"], sw, tip_ratio=tip_ratio)
    if stroke_role and not out.get("fillRole") and not out.get("fillGradient"):
        out["fillRole"] = stroke_role
    return out
