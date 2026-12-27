"""#221 New Zealand · Queenstown · Milford Sound (Piopiotahi) — v6.2 GRAND FINALE!

Monument Valley x Studio Ghibli x Mitre Peak, Stirling Falls & Fiordland Rainforest:
  - Moody Fiordland alpenglow sky shifting deep storm-indigo -> violet-slate
    -> luminous apricot sunbreak slicing low cloud veils over the fjord
  - Monumental sheer vertical MITRE PEAK (Rahotu) plunging straight into
    mirror-dark obsidian-teal Milford Sound waters w/ inverted mountain reflection
  - Flanking hanging temperate-rainforest cliffs draped in emerald moss tiers,
    roaring twin silver-white waterfalls (Stirling Falls & bridal-veil cascade)
    pouring into billowing mist plumes
  - Classic white-and-teal Milford Sound fjord explorer boat cruising past
    Stirling Falls w/ warm glowing cabins, bow spray & soft wake glints
  - Foreground rain-kissed rimu-timber Fiordland boardwalk w/ puddle reflections,
    carved wooden trail sign, glowing brass ranger bollards, left timber viewing
    shelter & lush arching NZ silver tree ferns (ponga) framed by mossy boulders
"""

from __future__ import annotations

import math
import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_silver_fern(
    c: PlaceSceneCanvas, x: float, gy: float, trunk_h: float, scale: float, flip: float
) -> None:
    # Classic New Zealand ponga (silver tree fern) w/ textured fibrous trunk & arching feathery fronds
    c.ellipse("near_street", x, gy + 1.5, 11 * scale, 2.8, "#101E1C", a=0.36)
    c.path(
        "near_street",
        f"M{x - 4.2 * scale},{gy}Q{x - 2.6 * scale * flip},{gy - trunk_h * 0.5},{x - 2.4 * scale},{gy - trunk_h}L{x + 2.4 * scale},{gy - trunk_h}Q{x + 2.8 * scale * flip},{gy - trunk_h * 0.5},{x + 4.2 * scale},{gy}Z",
        "#48382C",
    )
    for ty in range(6, int(trunk_h - 4), 6):
        c.rect("near_street", x - 2.8 * scale, gy - ty, 5.6 * scale, 1.3, "#2E221A", a=0.45)
    top_y = gy - trunk_h
    # 7 gracefully arching layered fern fronds (deep shadow underside + luminous emerald top + silver midrib)
    fronds = [
        (-1.18, 42, "#1A4638"),
        (-0.82, 48, "#245C46"),
        (-0.42, 44, "#2F7252"),
        (0.0, 36, "#3C845E"),
        (0.42, 44, "#2B6A4E"),
        (0.82, 48, "#20523E"),
        (1.18, 40, "#173D30"),
    ]
    for ang_f, flen, fcol in fronds:
        dx = math.sin(ang_f) * flen * scale
        dy = -math.cos(ang_f) * flen * 0.58 * scale + 10 * scale
        ctrl_x = x + dx * 0.52
        ctrl_y = top_y - 16 * scale
        ex = x + dx
        ey = top_y + dy
        c.path(
            "near_street",
            f"M{x},{top_y}Q{ctrl_x},{ctrl_y - 6 * scale},{ex},{ey}Q{ctrl_x},{ctrl_y + 6 * scale},{x},{top_y + 3.0 * scale}Z",
            fcol,
            a=0.94,
        )
        # Delicate feathery pinnae scallops along frond spine
        for pi in range(1, 6):
            t = pi / 6.0
            px = (1 - t) ** 2 * x + 2 * (1 - t) * t * ctrl_x + t**2 * ex
            py = (1 - t) ** 2 * top_y + 2 * (1 - t) * t * ctrl_y + t**2 * ey
            c.ellipse("near_street", px, py + 2.2 * scale, (3.8 - pi * 0.42) * scale, (1.6 - pi * 0.14) * scale, "#4C9A70", a=0.72)
        c.path(
            "near_street",
            f"M{x},{top_y}Q{ctrl_x},{ctrl_y - 1.2 * scale},{ex},{ey}Q{ctrl_x},{ctrl_y + 0.5 * scale},{x},{top_y + 1.0 * scale}Z",
            "#B8D4C2",
            a=0.45,
        )


def _draw_waterfall(
    c: PlaceSceneCanvas, x: float, top_y: float, bot_y: float, width: float, seed: int
) -> None:
    rng = random.Random(seed)
    # Main cascading silver-white glacial ribbon
    c.path(
        "mid_landmark",
        f"M{x - width * 0.45},{top_y}L{x + width * 0.45},{top_y}Q{x + width * 0.65},{(top_y + bot_y) * 0.5},{x + width * 0.85},{bot_y}L{x - width * 0.85},{bot_y}Q{x - width * 0.65},{(top_y + bot_y) * 0.5},{x - width * 0.45},{top_y}Z",
        grad=lin_grad(x, top_y, x, bot_y, "#F2FAFF", "#B8DCF0", 0.92, 0.72),
    )
    # Crisp vertical lacy water streaks
    for si in range(7):
        sx = x - width * 0.42 + si * (width * 0.84 / 6.0)
        sy = top_y + rng.uniform(0, 14)
        sh = (bot_y - sy) * rng.uniform(0.65, 0.98)
        c.rect("mid_landmark", sx, sy, rng.uniform(1.1, 2.4), sh, "#FFFFFF", a=rng.uniform(0.42, 0.76))
    # Billowing translucent waterfall splash mist plumes hugging fjord base
    for mi in range(8):
        ox = rng.uniform(-width * 2.2, width * 2.2)
        oy = bot_y - rng.uniform(0, 12)
        c.ellipse("mid_landmark", x + ox, oy, rng.uniform(10, 22), rng.uniform(5, 11), "#EBF6FC", a=rng.uniform(0.22, 0.44))


def _draw_fjord_boat(c: PlaceSceneCanvas, cx: float, wy: float) -> None:
    # Classic Fiordland scenic catamaran cruising smoothly beneath Stirling Falls!
    c.ellipse("mid_water", cx, wy + 5.5, 42, 3.4, "#081C2C", a=0.52)
    c.path("mid_water", f"M{cx - 38},{wy - 4.5}L{cx + 34},{wy - 4.5}L{cx + 41},{wy - 1.5}L{cx + 35},{wy + 2.8}L{cx - 35},{wy + 2.8}Z", "#F6F6F2")
    c.rect("mid_water", cx - 35, wy - 0.8, 70, 2.0, "#1C5C6E")
    # Tiered glass observation cabins w/ warm interior glow
    c.rect("mid_water", cx - 26, wy - 12.6, 52, 8.2, "#E8EFEF")
    c.rect("mid_water", cx - 18, wy - 19.2, 34, 6.8, "#F2F5F4")
    c.rect("mid_water", cx - 24, wy - 10.6, 48, 4.2, "#22323D")
    c.rect("mid_water", cx - 16, wy - 17.2, 30, 3.2, "#22323D")
    for wi in range(7):
        wx = cx - 22.8 + wi * 6.6
        c.rect("lit_night", wx, wy - 10.2, 4.6, 3.4, "#FFE29A", a=0.88)
    for wi in range(5):
        wx = cx - 14.8 + wi * 5.8
        c.rect("lit_night", wx, wy - 16.8, 4.0, 2.4, "#FFE8AE", a=0.86)
    # Radar arch, roof canopy & crisp white wake trail
    c.path("mid_water", f"M{cx - 8},{wy - 19.2}L{cx - 4},{wy - 25.5}L{cx + 4},{wy - 25.5}L{cx + 8},{wy - 19.2}Z", "#CFDAD8")
    c.rect("mid_water", cx - 0.9, wy - 31.5, 1.8, 6.5, "#EAECE9")
    c.ellipse("lit_night", cx, wy - 31.8, 1.5, 1.5, "#FF6E5A", a=0.90)
    c.wave_glint("mid_water", cx - 48, wy + 2.8, 28, 1.4, "#E2F4FF", 0.48)
    c.wave_glint("mid_water", cx - 64, wy + 4.4, 20, 1.0, "#B8E2F4", 0.34)
    c.wave_glint("mid_water", cx + 39, wy + 1.8, 9, 1.2, "#FFFFFF", 0.62)


def _draw_viewing_shelter(c: PlaceSceneCanvas, x: float, w: float, gy: float) -> None:
    # Dark oiled-rimu timber Fiordland ranger shelter / viewing pavilion on left boardwalk!
    roof_y = gy - 78
    # Shadowed open timber deck & rear rain-screen slat wall
    c.rect("mid_architecture", x + 6, roof_y + 18, w - 12, gy - roof_y - 18, "#28221E", a=0.72)
    for sy_s in range(int(roof_y + 24), int(gy - 12), 5):
        c.rect("mid_architecture", x + 8, sy_s, w - 16, 1.4, "#4A3A2E", a=0.62)
    # Chunky mossy timber posts & diagonal braces
    for px_p in (x + 10, x + w * 0.5 - 2.5, x + w - 15):
        c.rect("mid_architecture", px_p, roof_y + 18, 5.2, gy - roof_y - 18, "#5A4230")
        c.rect("mid_architecture", px_p + 2.8, roof_y + 18, 2.4, gy - roof_y - 18, "#38281D", a=0.65)
        c.path("mid_architecture", f"M{px_p + 5},{roof_y + 18}L{px_p + 15},{roof_y + 18}L{px_p + 5},{roof_y + 28}Z", "#463222")
    # Sloped dark-slate corrugated rain roof w/ moss tuft & crisp silver fascia overhang
    c.path(
        "mid_architecture",
        f"M{x - 10},{roof_y + 22}L{x + w * 0.36},{roof_y - 7}L{x + w + 12},{roof_y + 14}L{x + w + 10},{roof_y + 20}L{x - 8},{roof_y + 25}Z",
        "#3A4C58",
    )
    c.path(
        "mid_architecture",
        f"M{x + w * 0.36},{roof_y - 7}L{x + w + 12},{roof_y + 14}L{x + w * 0.36},{roof_y + 18}Z",
        "#25323B",
        a=0.62,
    )
    c.path(
        "mid_architecture",
        f"M{x - 10},{roof_y + 21}L{x + w * 0.36},{roof_y - 7}L{x + w + 12},{roof_y + 13}L{x + w + 12},{roof_y + 15.6}L{x + w * 0.36},{roof_y - 4.0}L{x - 10},{roof_y + 23.6}Z",
        "#927054",
    )
    # Corrugated standing-seam ribs along shelter roof
    for ri in range(1, 9):
        t = ri / 9.0
        rx_r = x - 6 + t * (w + 14)
        ry_r = (roof_y + 20) - 24 * (1 - abs(t - 0.36) * 1.45)
        c.rect("mid_architecture", rx_r, max(roof_y - 5, ry_r), 1.0, 9.0, "#6E8290", a=0.32)
    # Emerald Fiordland moss patches clinging to slate roof edge
    for mx_p, mw_p in [(x + 14, 16), (x + 56, 22), (x + 106, 14)]:
        c.ellipse("mid_architecture", mx_p, roof_y + 15, mw_p * 0.5, 2.4, "#4A7844", a=0.82)
    # Timber bench inside viewing shelter
    c.rect("mid_architecture", x + 18, gy - 11, w - 36, 3.0, "#7C583C")
    c.rect("mid_architecture", x + 22, gy - 8, 3.0, 8.0, "#463020")
    c.rect("mid_architecture", x + w - 25, gy - 8, 3.0, 8.0, "#463020")
    # Warm timber interpretive Milford Sound map board inside shelter!
    bx, by, bw, bh = x + 22, gy - 44, w - 44, 24
    c.rect("mid_architecture", bx, by, bw, bh, "#4A3424")
    c.rect("mid_architecture", bx + 3, by + 3, bw - 6, bh - 6, "#2A363A")
    c.rect("lit_night", bx + 3, by + 3, bw - 6, bh - 6, "#FFD894", a=0.58)
    c.path("lit_night", f"M{bx + 6},{by + 16}L{bx + 18},{by + 7}L{bx + 28},{by + 14}L{bx + 42},{by + 5}L{bx + 54},{by + 16}Z", "#3B4A48", a=0.64)
    # Hanging brass ranger lantern illuminating map board & wet boardwalk
    lx_h = x + w * 0.5
    c.rect("mid_architecture", lx_h - 0.8, roof_y + 18, 1.6, 8.0, "#24201E")
    c.rect("mid_architecture", lx_h - 4.0, roof_y + 25.5, 8.0, 2.2, "#24201E")
    c.ellipse("lit_night", lx_h, roof_y + 30.8, 3.6, 4.4, "#FFF6CE", a=0.95)
    c.glow_halo(lx_h, roof_y + 30.8, 22, "#FFE69C", "#E09034", 0.40)


def _draw_sky_and_milford(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    water_top = gy - 54
    # Moody luminous Fiordland rain-mist alpenglow sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, water_top + 8, grad=lin_grad(0, 0, 0, water_top + 8, "#12243E", "#C89A9A", 0.0, 0.96))
    c.rect("sky_haze", 0, 38, PLACE_VB_W, water_top - 32, grad=lin_grad(0, 38, 0, water_top + 8, "#4A5878", "#F9E2CE", 0.0, 0.44))
    # Soft crepuscular sunbreak glowing right behind Mitre Peak gap
    c.ellipse("sky_haze", 548, 128, 196, 146, grad=rad_grad(548, 128, 196, "#FFF7E6", "#CE9282", 0.40, 0.0))
    for rx_s, rw_s in [(478, 34), (546, 46), (620, 28)]:
        c.path("sky_haze", f"M{rx_s},0L{rx_s + rw_s},0L{rx_s + rw_s + 58},{water_top}L{rx_s + 16},{water_top}Z", "#FFF2DA", a=0.07)
    c.cirrus_streak(190, 20, 220, 3.0, "#E4E6F0", 0.28)
    c.cirrus_streak(768, 22, 196, 2.8, "#F8DEC8", 0.28)
    c.cumulus_bank(210, 42, 178, 14, "#303E58", "#7E8CA4", "#E6ECF4", a=0.40, seed=221)
    c.cumulus_bank(748, 44, 174, 13, "#36405A", "#9086A2", "#FBE4CC", a=0.38, seed=88)
    mx, my = 848.0, 24.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    rng_s = random.Random(22101)
    for i in range(62):
        sx, sy = rng_s.uniform(18, 942), rng_s.uniform(5, 50)
        rad = rng_s.uniform(1.05, 1.5) if i % 4 == 0 else rng_s.uniform(0.68, 0.96)
        c.ellipse("lit_night", sx, sy, rad, rad, "#FFF8DF", a=rng_s.uniform(0.45, 0.92))

    # Distant misty blue-violet Fiordland headlands peeking through the sound mouth
    c.path("far_horizon", f"M320,{water_top + 4}L418,{water_top - 64}L532,{water_top - 78}L648,{water_top - 56}L748,{water_top + 4}Z", "#4D5D78", a=0.68)

    # MONUMENTAL ICONIC MITRE PEAK (Rahotu — 1,692m sheer granite spire!)
    pk_x, pk_y = 434.0, 26.0
    # Full brooding granite triangle + secondary shoulder buttress
    c.path(
        "far_horizon",
        f"M236,{water_top + 4}L298,{water_top - 86}L332,{water_top - 96}L{pk_x},{pk_y}L482,{water_top - 76}L518,{water_top - 98}L562,{water_top - 62}L616,{water_top + 4}Z",
        "#2D3E52",
    )
    # Luminous pearl-amber sunlit west face & deep indigo-slate shadow lee face
    c.poly("far_horizon", [(332, water_top - 96), (pk_x, pk_y), (426, water_top + 4), (274, water_top + 4)], "#7A8C9C", a=0.72)
    c.poly("far_horizon", [(372, water_top - 110), (pk_x, pk_y), (402, water_top - 28)], "#EED6C4", a=0.64)
    c.poly("far_horizon", [(pk_x, pk_y), (482, water_top - 76), (512, water_top + 4), (426, water_top + 4)], "#213044", a=0.84)
    c.poly("far_horizon", [(518, water_top - 98), (562, water_top - 62), (616, water_top + 4), (506, water_top + 4)], "#1B2A3C", a=0.88)
    # Wet dark glacial mineral streaks & clinging emerald rainforest lower apron on Mitre Peak!
    for sx_m, sw_m in [(356, 4.5), (382, 3.2), (446, 4.0), (470, 5.2)]:
        c.path("far_horizon", f"M{sx_m},{water_top - 80}L{sx_m + 3},{water_top - 80}L{sx_m + 8},{water_top + 2}L{sx_m + 2},{water_top + 2}Z", "#162434", a=0.38)
    # Clinging emerald rainforest conifer & moss apron along Mitre Peak lower flanks!
    c.path(
        "far_horizon",
        f"M236,{water_top + 4}Q286,{water_top - 48},348,{water_top - 36}Q416,{water_top - 52},474,{water_top - 30}Q542,{water_top - 44},618,{water_top + 4}Z",
        grad=lin_grad(0, water_top - 48, 0, water_top + 4, "#2A5844", "#18362C"),
    )
    rng_mp = random.Random(22144)
    for tx_m in range(256, 594, 12):
        ht_m = rng_mp.uniform(10, 20)
        ty_m = water_top - rng_mp.uniform(6, 28)
        c.poly("far_horizon", [(tx_m - 4.8, ty_m + 6), (tx_m, ty_m - ht_m), (tx_m + 4.8, ty_m + 6)], rng_mp.choice(["#17352B", "#1F4436", "#2B5A44"]), a=0.88)
    # Iconic silver alpine cloud ribbon drifting gracefully halfway across Mitre Peak!
    for cl_i, (cx_c, cy_c, cw_c, ch_c, ca_c) in enumerate([
        (332, 96, 62, 7.5, 0.36),
        (386, 102, 76, 8.5, 0.34),
        (454, 98, 68, 7.2, 0.30),
        (518, 92, 54, 6.4, 0.24),
    ]):
        c.ellipse("far_horizon", cx_c, cy_c, cw_c, ch_c, "#F6F0EC", a=ca_c)

    # Flanking sheer Fiordland rainforest cliffs (Stirling Falls cliff right + bridal-veil left!)
    # Exact cliff-crest interpolation helpers so ZERO foliage ellipses ever float in sky!
    def _crest_l(xv: float) -> float:
        pts = [(0.0, 28.0), (128.0, 44.0), (172.0, 78.0), (212.0, 68.0), (264.0, water_top - 28.0), (304.0, water_top + 4.0)]
        for (x0, y0), (x1, y1) in zip(pts, pts[1:]):
            if xv <= x1:
                return y0 + (xv - x0) / max(1.0, x1 - x0) * (y1 - y0)
        return water_top + 4.0

    def _crest_r(xv: float) -> float:
        pts = [(624.0, water_top + 4.0), (672.0, water_top - 56.0), (718.0, water_top - 78.0), (774.0, water_top - 86.0), (826.0, 48.0), (960.0, 26.0)]
        for (x0, y0), (x1, y1) in zip(pts, pts[1:]):
            if xv <= x1:
                return y0 + (xv - x0) / max(1.0, x1 - x0) * (y1 - y0)
        return 26.0

    c.path(
        "mid_landmark",
        f"M0,{water_top + 4}L0,28L128,44L172,78L212,68L264,{water_top - 28}L304,{water_top + 4}Z",
        grad=lin_grad(0, 28, 280, water_top, "#1E3438", "#2B4642"),
    )
    # Subtle sunlit granite facet streaks on left cliff face
    c.poly("mid_landmark", [(128, 44), (172, 78), (154, water_top + 4), (96, water_top + 4)], "#2A4448", a=0.52)
    c.path(
        "mid_landmark",
        f"M624,{water_top + 4}L672,{water_top - 56}L718,{water_top - 78}L774,{water_top - 86}L826,48L960,26L960,{water_top + 4}Z",
        grad=lin_grad(624, 26, 960, water_top, "#263D42", "#16262C"),
    )
    c.poly("mid_landmark", [(672, water_top - 56), (718, water_top - 78), (702, water_top + 4), (656, water_top + 4)], "#304B50", a=0.48)
    # Lush clinging emerald/moss hanging rainforest strictly clamped INSIDE cliff polygons!
    rng_f = random.Random(22177)
    moss_cols = ["#1A4434", "#245A40", "#326E4C", "#3E8058", "#18362B"]
    for _ in range(56):
        fx_l = rng_f.uniform(12, 248)
        top_l = _crest_l(fx_l) + 9.0
        if top_l < water_top - 10:
            fy_l = rng_f.uniform(top_l, water_top - 8)
            c.ellipse("mid_landmark", fx_l, fy_l, rng_f.uniform(10, 20), rng_f.uniform(5.5, 10.5), rng_f.choice(moss_cols), a=0.88)
    for _ in range(62):
        fx_r = rng_f.uniform(658, 948)
        top_r = _crest_r(fx_r) + 9.0
        if top_r < water_top - 10:
            fy_r = rng_f.uniform(top_r, water_top - 8)
            c.ellipse("mid_landmark", fx_r, fy_r, rng_f.uniform(10, 22), rng_f.uniform(5.5, 11.0), rng_f.choice(moss_cols), a=0.88)

    # Rock-notch lips & roaring STIRLING FALLS (155m sheer plunge right!) + left bridal-veil cascade!
    for lx_n, ly_n, lw_n in [(742.0, water_top - 78, 28), (712.0, water_top - 70, 16), (198.0, water_top - 70, 16)]:
        c.ellipse("mid_landmark", lx_n, ly_n + 1, lw_n * 0.65, 4.5, "#1E4234")
    _draw_waterfall(c, 742.0, water_top - 76, water_top + 3, 17.5, 2211)
    _draw_waterfall(c, 712.0, water_top - 68, water_top + 3, 8.0, 2212)
    _draw_waterfall(c, 198.0, water_top - 68, water_top + 3, 7.0, 2213)

    # Three tiny soaring sea-birds / alpine kea gliding across the fjord opening
    for bx, by, sc in [(488, 66, 0.9), (512, 58, 0.72), (618, 72, 0.80)]:
        c.path("sky_haze", f"M{bx - 8 * sc},{by}Q{bx - 3 * sc},{by - 5 * sc},{bx},{by - 1 * sc}Q{bx + 3 * sc},{by - 5 * sc},{bx + 8 * sc},{by}Q{bx + 3 * sc},{by - 2 * sc},{bx},{by + 1.5 * sc}Q{bx - 3 * sc},{by - 2 * sc},{bx - 8 * sc},{by}Z", "#263042", a=0.72)

    # Mirror-dark obsidian-teal MILFORD SOUND fjord waters w/ full inverted Mitre Peak reflection!
    c.rect("mid_water", 0, water_top, PLACE_VB_W, 56, grad=lin_grad(0, water_top, 0, gy + 2, "#0E2D3D", "#164458"))
    # Inverted Mitre Peak shadow & amber edge reflected down the calm glass sound
    c.poly("mid_water", [(328, water_top), (434, water_top + 48), (546, water_top)], "#1A2B3C", a=0.46)
    c.poly("mid_water", [(370, water_top), (434, water_top + 48), (402, water_top + 16)], "#C8B8B0", a=0.16)
    # Inverted soft waterfall silver reflection below Stirling Falls
    c.rect("mid_water", 732, water_top, 22, 34, grad=lin_grad(742, water_top, 742, water_top + 34, "#DDF2FC", "#143E52", 0.34, 0.0))
    rng_w = random.Random(22199)
    for i in range(44):
        c.wave_glint("mid_water", rng_w.uniform(110, 880), water_top + rng_w.uniform(3, 46), rng_w.uniform(16, 54), 1.25, "#E8F6FF" if i % 3 == 0 else "#9ECED8", 0.32)
    # Tiny dolphin dorsal arc surfacing gently left of tour boat
    c.path("mid_water", f"M392,{water_top + 32}Q399,{water_top + 24},408,{water_top + 32}Q401,{water_top + 29},392,{water_top + 32}Z", "#1B2E38")
    c.wave_glint("mid_water", 386, water_top + 32.5, 16, 1.0, "#D4ECF4", 0.44)

    # Classic Milford Sound scenic explorer boat cruising past Stirling Falls!
    _draw_fjord_boat(c, 588.0, water_top + 30.0)

    # Low soft shore mist ribbon hugging far fjord base
    c.rect("mid_water", 0, water_top - 4, PLACE_VB_W, 12, grad=lin_grad(0, water_top - 4, 0, water_top + 8, "#E8F0F4", "#E8F0F4", 0.0, 0.16))

    # Foreground left Fiordland ranger viewing shelter, trail sign & NZ silver tree ferns!
    _draw_viewing_shelter(c, 18, 134, gy)
    # Rustic Fiordland boardwalk timber safety rail along water edge
    c.rect("near_street", 154, gy - 14, 718, 2.4, "#5E4634")
    c.rect("near_street", 154, gy - 7.5, 718, 1.5, "#463426", a=0.88)
    for rx_p in range(166, 868, 30):
        c.rect("near_street", rx_p, gy - 14, 2.6, 14, "#4A3628")
        c.ellipse("near_street", rx_p + 1.3, gy + 1.2, 3.4, 1.1, "#181412", a=0.34)
    # Carved wooden "Piopiotahi" trail signpost near right of shelter
    c.rect("near_street", 232, gy - 34, 3.2, 34, "#4A3424")
    c.rect("near_street", 214, gy - 32, 38, 10, "#6E4C32")
    c.rect("near_street", 216, gy - 30, 34, 6, "#2C221A")
    c.rect("lit_night", 219, gy - 28, 28, 2.0, "#F6E2AE", a=0.72)
    # Mossy wet dark-granite fjord boulders & NZ silver tree ferns (ponga) framing both ends!
    for bx_r, by_r, rw_r, rh_r in [(828, gy - 8, 26, 13), (866, gy - 12, 34, 18), (912, gy - 6, 28, 12), (168, gy - 6, 20, 10)]:
        c.ellipse("near_street", bx_r, by_r, rw_r, rh_r, "#384044")
        c.ellipse("near_street", bx_r - 3, by_r - 3, rw_r * 0.72, rh_r * 0.56, "#546064", a=0.70)
        c.ellipse("near_street", bx_r + 2, by_r - rh_r * 0.52, rw_r * 0.54, 3.8, "#3C6E42", a=0.84)
    _draw_silver_fern(c, 190, gy, 54, 1.05, 1.0)
    _draw_silver_fern(c, 818, gy, 62, 1.15, -1.0)
    _draw_silver_fern(c, 882, gy, 46, 0.96, -1.0)
    _draw_silver_fern(c, 926, gy, 68, 1.18, -1.0)

    # Warm Fiordland brass-capped ranger bollard lamps glowing along misty boardwalk
    for lx_p in (278, 436, 594, 742):
        c.rect("near_street", lx_p - 2.8, gy - 5, 5.6, 5, "#242220")
        c.rect("near_street", lx_p - 1.6, gy - 36, 3.2, 32, "#35302B")
        c.rect("near_street", lx_p - 4.4, gy - 41.5, 8.8, 2.0, "#201E1C")
        c.ellipse("lit_night", lx_p, gy - 37.8, 3.6, 3.6, "#FFF6CE", a=0.95)
        c.glow_halo(lx_p, gy - 37.8, 18, "#FFE69C", "#E89834", 0.38)

    # Rain-slick dark oiled-rimu timber boardwalk w/ nail pairs, moss seams & wet lamp reflections!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#6D5B4E", "#44372E"))
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 6.5, "#5A4A3E", a=0.94)
    for ry in (gy + 16, gy + 32, gy + 50, gy + 68):
        c.rect("ground_surface", 0, ry, PLACE_VB_W, 1.4, "#2B221B", a=0.52)
    for sx_p in range(0, int(PLACE_VB_W), 48):
        c.rect("ground_surface", sx_p, gy + 6.5, 1.2, 81.5, "#2B221B", a=0.34)
        for ry_n in (gy + 11, gy + 24, gy + 41, gy + 59):
            c.ellipse("ground_surface", sx_p + 3.2, ry_n, 0.9, 0.9, "#1E1814", a=0.46)
            c.ellipse("ground_surface", sx_p - 2.6, ry_n + 2.0, 0.9, 0.9, "#1E1814", a=0.46)
    rng = random.Random(221)
    # Glistening rainwater boardwalk puddles reflecting slate sky & warm lamps
    for px_p, py_p, pw_p, ph_p in [(280, gy + 38, 44, 6), (446, gy + 44, 62, 7.5), (618, gy + 36, 48, 6), (764, gy + 48, 40, 5.5)]:
        c.ellipse("ground_surface", px_p, py_p, pw_p, ph_p, "#6A8C9C", a=0.28)
        c.ellipse("ground_surface", px_p - 8, py_p - 1, pw_p * 0.56, ph_p * 0.45, "#C8E0EC", a=0.22)
        c.ellipse("lit_night", px_p + 2, py_p, pw_p * 0.44, ph_p * 0.48, "#FFE2A0", a=0.26)
    for gi in range(600):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 8, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#D8CFC6" if gi % 2 else "#221A15", a=0.22)
    # Soft emerald moss tufts & stray fallen beech leaves along damp boardwalk edges
    for _ in range(38):
        c.ellipse("ground_surface", rng.uniform(16, 944), rng.uniform(gy + 5.5, gy + 11), rng.uniform(3.2, 7.0), rng.uniform(1.3, 2.5), "#3C6E42", a=0.68)
    for lx_p in (85, 278, 436, 594, 742):
        c.ellipse("ground_surface", lx_p, gy + 24, 52, 13, grad=rad_grad(lx_p, gy + 24, 52, "#FFE2A2", "#44372E", 0.28, 0.0))


def build_milford() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "nz/queenstown/milford",
        "Milford Sound",
        "Mitre Peak · Stirling Falls · Fiordland · Silver Ferns",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_milford(c)
    return c.to_scene_dict()
