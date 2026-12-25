"""Bespoke organic cubic-Bezier geometry builders for Mirror v3 editorial character art."""

from __future__ import annotations

import math


def f(v: float) -> str:
    # Clean integer rounding for lean gzip packs (visually lossless on 256×340 vector space!)
    ri = int(round(float(v)))
    if abs(v - ri) < 0.35:
        return str(ri)
    r = round(float(v), 1)
    if r == int(r):
        return str(int(r))
    return f"{r:.1f}"


def move(x: float, y: float) -> str:
    return f"M {f(x)} {f(y)}"


def line(x: float, y: float) -> str:
    return f"L {f(x)} {f(y)}"


def quad(cx: float, cy: float, x: float, y: float) -> str:
    return f"Q {f(cx)} {f(cy)} {f(x)} {f(y)}"


def cubic(x1: float, y1: float, x2: float, y2: float, x: float, y: float) -> str:
    return f"C {f(x1)} {f(y1)} {f(x2)} {f(y2)} {f(x)} {f(y)}"


def ellipse_d(cx: float, cy: float, rx: float, ry: float) -> str:
    # Compact 2-cubic smooth oval (exact height at t=0.5 via 4/3 factor, 50% fewer bytes!)
    ky = ry * 1.3333
    return " ".join([
        move(cx - rx, cy),
        cubic(cx - rx, cy - ky, cx + rx, cy - ky, cx + rx, cy),
        cubic(cx + rx, cy + ky, cx - rx, cy + ky, cx - rx, cy),
        "Z",
    ])


def tilted_ellipse_d(cx: float, cy: float, rx: float, ry: float, deg: float) -> str:
    rad = math.radians(deg)
    ca, sa = math.cos(rad), math.sin(rad)

    def rot(px: float, py: float) -> tuple[float, float]:
        return cx + px * ca - py * sa, cy + px * sa + py * ca

    ky = ry * 1.3333
    p_l, p_r = rot(-rx, 0), rot(rx, 0)
    c1, c2 = rot(-rx, -ky), rot(rx, -ky)
    c3, c4 = rot(rx, ky), rot(-rx, ky)
    return " ".join([
        move(*p_l),
        cubic(*c1, *c2, *p_r),
        cubic(*c3, *c4, *p_l),
        "Z",
    ])


def rounded_rect_d(x: float, y: float, w: float, h: float, r: float) -> str:
    r = min(r, w * 0.5, h * 0.5)
    k = r * 0.5523
    x2, y2 = x + w, y + h
    return " ".join([
        move(x + r, y),
        line(x2 - r, y),
        cubic(x2 - r + k, y, x2, y + r - k, x2, y + r),
        line(x2, y2 - r),
        cubic(x2, y2 - r + k, x2 - r + k, y2, x2 - r, y2),
        line(x + r, y2),
        cubic(x + r - k, y2, x, y2 - r + k, x, y2 - r),
        line(x, y + r),
        cubic(x, y + r - k, x + r - k, y, x + r, y),
        "Z",
    ])


def smooth_closed_d(points: list[tuple[float, float]], tension: float = 0.22) -> str:
    """Catmull-Rom style smooth closed cubic-Bezier loop through control points."""
    n = len(points)
    if n < 3:
        return ""
    segs = [move(*points[0])]
    for i in range(n):
        p0 = points[(i - 1) % n]
        p1 = points[i]
        p2 = points[(i + 1) % n]
        p3 = points[(i + 2) % n]
        c1x = p1[0] + (p2[0] - p0[0]) * tension
        c1y = p1[1] + (p2[1] - p0[1]) * tension
        c2x = p2[0] - (p3[0] - p1[0]) * tension
        c2y = p2[1] - (p3[1] - p1[1]) * tension
        segs.append(cubic(c1x, c1y, c2x, c2y, p2[0], p2[1]))
    segs.append("Z")
    return " ".join(segs)


def smooth_open_d(points: list[tuple[float, float]], tension: float = 0.20) -> str:
    """Smooth open cubic-Bezier spline through points."""
    n = len(points)
    if n < 2:
        return ""
    segs = [move(*points[0])]
    for i in range(n - 1):
        p0 = points[max(0, i - 1)]
        p1 = points[i]
        p2 = points[i + 1]
        p3 = points[min(n - 1, i + 2)]
        c1x = p1[0] + (p2[0] - p0[0]) * tension
        c1y = p1[1] + (p2[1] - p0[1]) * tension
        c2x = p2[0] - (p3[0] - p1[0]) * tension
        c2y = p2[1] - (p3[1] - p1[1]) * tension
        segs.append(cubic(c1x, c1y, c2x, c2y, p2[0], p2[1]))
    return " ".join(segs)


def mirror_x(pts: list[tuple[float, float]], cx: float = 128.0) -> list[tuple[float, float]]:
    return [(2.0 * cx - x, y) for (x, y) in pts]


def sym_closed_head(
    cx: float,
    top_y: float,
    rx_top: float,
    y_upper: float,
    rx_cheek: float,
    y_cheek: float,
    rx_jaw: float,
    y_jaw: float,
    chin_y: float,
    cheek_tuft: float = 0.0,
    crown_flat: float = 0.56,
) -> str:
    """Build an organic symmetric animal cranium with distinct brow, cheeks, and tapered jaw."""
    segs = [
        move(cx, top_y),
        cubic(cx + rx_top * crown_flat, top_y, cx + rx_top, y_upper - 10, cx + rx_top * 0.96, y_upper),
    ]
    if cheek_tuft > 0.5:
        # Organic soft fur cheek fluff flare (two subtle tufts each side!)
        segs.append(cubic(cx + rx_cheek * 0.98, y_upper + 7, cx + rx_cheek + cheek_tuft, y_cheek - 6, cx + rx_cheek + cheek_tuft * 0.65, y_cheek + 1))
        segs.append(cubic(cx + rx_cheek + cheek_tuft * 0.85, y_cheek + 5, cx + rx_cheek + cheek_tuft * 0.25, y_cheek + 10, cx + rx_jaw * 1.03, y_jaw - 3))
        segs.append(cubic(cx + rx_jaw * 0.92, y_jaw + 6, cx + rx_jaw * 0.50, chin_y, cx, chin_y))
        segs.append(cubic(cx - rx_jaw * 0.50, chin_y, cx - rx_jaw * 0.92, y_jaw + 6, cx - rx_jaw * 1.03, y_jaw - 3))
        segs.append(cubic(cx - rx_cheek - cheek_tuft * 0.25, y_cheek + 10, cx - rx_cheek - cheek_tuft * 0.85, y_cheek + 5, cx - rx_cheek - cheek_tuft * 0.65, y_cheek + 1))
        segs.append(cubic(cx - rx_cheek - cheek_tuft, y_cheek - 6, cx - rx_cheek * 0.98, y_upper + 7, cx - rx_top * 0.96, y_upper))
    else:
        segs.append(cubic(cx + rx_cheek, y_upper + 8, cx + rx_cheek, y_cheek - 6, cx + rx_cheek * 0.98, y_cheek))
        segs.append(cubic(cx + rx_cheek * 0.95, y_cheek + 12, cx + rx_jaw, y_jaw + 2, cx + rx_jaw * 0.62, y_jaw + 10))
        segs.append(cubic(cx + rx_jaw * 0.34, chin_y, cx + rx_jaw * 0.14, chin_y, cx, chin_y))
        segs.append(cubic(cx - rx_jaw * 0.14, chin_y, cx - rx_jaw * 0.34, chin_y, cx - rx_jaw * 0.62, y_jaw + 10))
        segs.append(cubic(cx - rx_jaw, y_jaw + 2, cx - rx_cheek * 0.95, y_cheek + 12, cx - rx_cheek * 0.98, y_cheek))
        segs.append(cubic(cx - rx_cheek, y_cheek - 6, cx - rx_cheek, y_upper + 8, cx - rx_top * 0.96, y_upper))
    segs.append(cubic(cx - rx_top, y_upper - 10, cx - rx_top * crown_flat, top_y, cx, top_y))
    segs.append("Z")
    return " ".join(segs)


def tapered_limb_d(
    sx: float,
    sy: float,
    ex: float,
    ey: float,
    w_start: float,
    w_end: float,
    bend_x: float = 0.0,
    bend_y: float = 0.0,
    cap_end: bool = True,
) -> str:
    """Smooth tapered organic limb tube with subtle elbow/knee curve and rounded paw/wrist end."""
    mx = (sx + ex) * 0.5 + bend_x
    my = (sy + ey) * 0.5 + bend_y
    dx, dy = ex - sx, ey - sy
    length = math.hypot(dx, dy) or 1.0
    nx, ny = -dy / length, dx / length
    wm = (w_start + w_end) * 0.51

    s_l = (sx + nx * w_start, sy + ny * w_start)
    m_l = (mx + nx * wm, my + ny * wm)
    e_l = (ex + nx * w_end, ey + ny * w_end)
    e_r = (ex - nx * w_end, ey - ny * w_end)
    m_r = (mx - nx * wm, my - ny * wm)
    s_r = (sx - nx * w_start, sy - ny * w_start)

    tx, ty = dx / length, dy / length
    segs = [
        move(*s_l),
        cubic(
            s_l[0] + (m_l[0] - s_l[0]) * 0.55, s_l[1] + (m_l[1] - s_l[1]) * 0.55,
            m_l[0] - (e_l[0] - m_l[0]) * 0.2, m_l[1] - (e_l[1] - m_l[1]) * 0.2,
            m_l[0], m_l[1],
        ),
        cubic(
            m_l[0] + (e_l[0] - m_l[0]) * 0.45, m_l[1] + (e_l[1] - m_l[1]) * 0.45,
            e_l[0] - tx * 2, e_l[1] - ty * 2,
            e_l[0], e_l[1],
        ),
    ]
    if cap_end:
        ext = w_end * 1.15
        segs.append(cubic(
            e_l[0] + tx * ext, e_l[1] + ty * ext,
            e_r[0] + tx * ext, e_r[1] + ty * ext,
            e_r[0], e_r[1],
        ))
    else:
        segs.append(line(*e_r))
    segs.extend([
        cubic(
            e_r[0] - tx * 2, e_r[1] - ty * 2,
            m_r[0] + (e_r[0] - m_r[0]) * 0.45, m_r[1] + (e_r[1] - m_r[1]) * 0.45,
            m_r[0], m_r[1],
        ),
        cubic(
            m_r[0] - (e_r[0] - m_r[0]) * 0.2, m_r[1] - (e_r[1] - m_r[1]) * 0.2,
            s_r[0] + (m_r[0] - s_r[0]) * 0.55, s_r[1] + (m_r[1] - s_r[1]) * 0.55,
            s_r[0], s_r[1],
        ),
        cubic(
            s_r[0] - tx * w_start * 0.45, s_r[1] - ty * w_start * 0.45,
            s_l[0] - tx * w_start * 0.45, s_l[1] - ty * w_start * 0.45,
            s_l[0], s_l[1],
        ),
        "Z",
    ])
    return " ".join(segs)


def transform_path_d(d: str, sx: float = 1.0, sy: float = 1.0, tx: float = 0.0, ty: float = 0.0, cx: float = 128.0, cy: float = 128.0, flip_x: bool = False) -> str:
    """Scale/translate/mirror an M/L/Q/C/Z path around (cx, cy)."""
    import re
    tokens = re.findall(r"[A-Za-z]|[-+]?(?:\d+\.?\d*|\.\d+)", d)
    out: list[str] = []
    i = 0
    cmd = ""
    while i < len(tokens):
        t = tokens[i]
        if t.isalpha():
            cmd = t
            out.append(t)
            i += 1
            continue
        if cmd == "Z":
            continue
        n_args = 2 if cmd in ("M", "L") else 4 if cmd == "Q" else 6 if cmd == "C" else 0
        vals = [float(tokens[i + j]) for j in range(n_args)]
        i += n_args
        mapped: list[str] = []
        for j in range(0, n_args, 2):
            px, py = vals[j], vals[j + 1]
            if flip_x:
                px = 2.0 * cx - px
            px = cx + (px - cx) * sx + tx
            py = cy + (py - cy) * sy + ty
            mapped.append(f(px))
            mapped.append(f(py))
        out.extend(mapped)
    return " ".join(out)
