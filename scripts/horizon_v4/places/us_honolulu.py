"""#033 Honolulu, Hawaiʻi, USA — v6.1 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Waikiki & Diamond Head editorial craft:
  - Luminous hibiscus-coral Pacific sunset glow melting into shimmering turquoise reef surf
  - Unmistakable sweeping DIAMOND HEAD (Lēʻahi) volcanic tuff crater rim with eroded
    olive-emerald & cool-plum ridge facets + tiny white cliffside Lighthouse & beacon
  - Iconic coral-pink ROYAL HAWAIIAN ("Pink Palace of the Pacific") Moorish-Spanish
    Revival hotel towers with curved Baroque gables, terracotta dome cupola & lit arcade
  - Curved Waikiki outrigger catamaran under sunset sail & tiny longboard surfer
  - Sculpted arching coconut palm groves (curved ringed trunks, coconuts & feathered fronds),
    woven bamboo tiki torches flickering warmly, colorful upright surfboard rack,
    coral striped beach umbrella, hibiscus seawall & smooth golden Waikiki sand promenade!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_coconut_palm(
    c: PlaceSceneCanvas,
    bx: float,
    by: float,
    tx: float,
    ty: float,
    scale: float = 1.0,
    layer: str = "near_street",
) -> None:
    """Graceful curving coconut palm with ringed trunk, coconuts & feathered curved fronds."""
    # Curved quadratic trunk
    mx = (bx + tx) * 0.5 + (14.0 if tx >= bx else -14.0) * scale
    my = (by + ty) * 0.5 - 6.0 * scale
    pts_l: list[tuple[float, float]] = []
    pts_r: list[tuple[float, float]] = []
    steps = 12
    for i in range(steps + 1):
        t = i / steps
        mt = 1.0 - t
        px = mt * mt * bx + 2 * mt * t * mx + t * t * tx
        py = mt * mt * by + 2 * mt * t * my + t * t * ty
        half = (4.8 * (1.0 - t * 0.58)) * scale
        pts_l.append((px - half, py))
        pts_r.append((px + half, py))
    c.poly(layer, pts_l + list(reversed(pts_r)), grad=lin_grad(bx - 6, by, tx + 6, ty, "#8F6B50", "#593F2E"))
    # Soft bark ring notches
    for i in range(2, steps, 2):
        t = i / steps
        mt = 1.0 - t
        px = mt * mt * bx + 2 * mt * t * mx + t * t * tx
        py = mt * mt * by + 2 * mt * t * my + t * t * ty
        c.rect(layer, px - 2.6 * scale, py, 5.2 * scale, 1.3 * scale, "#463022", a=0.45)

    # Arching feathered fronds (deep underside + sunlit top arcs)
    fronds = [
        (-52, 8, -26, -18, "#2A543E"),
        (-46, -12, -22, -28, "#3B7050"),
        (-18, -32, -8, -42, "#568E5E"),
        (18, -32, 8, -42, "#4C8256"),
        (46, -14, 24, -28, "#396C4C"),
        (54, 10, 26, -16, "#264B38"),
        (-28, 22, -16, -2, "#244734"),
        (30, 22, 16, -2, "#244734"),
    ]
    for dx, dy, cx_o, cy_o, col in fronds:
        ex, ey = tx + dx * scale, ty + dy * scale
        cx, cy = tx + cx_o * scale, ty + cy_o * scale
        d = (
            f"M{_r(tx)},{_r(ty)}"
            f"Q{_r(cx)},{_r(cy - 8 * scale)},{_r(ex)},{_r(ey)}"
            f"Q{_r(cx)},{_r(cy + 6 * scale)},{_r(tx)},{_r(ty + 3 * scale)}Z"
        )
        c.path(layer, d, fill=col)
    # Cluster of coconuts right under the crown
    for ox, oy in [(-4.2, 4.0), (0.8, 5.5), (4.6, 3.6)]:
        c.ellipse(layer, tx + ox * scale, ty + oy * scale, 3.0 * scale, 3.2 * scale, "#4E3422")


def _draw_sky_and_diamond_head(c: PlaceSceneCanvas) -> None:
    c.rect(
        "sky_haze",
        0,
        0,
        PLACE_VB_W,
        196,
        grad=lin_grad(0, 0, 0, 196, "#EC8F76", "#FFE5BA", 0.0, 0.78),
    )
    # Warm Pacific sunset disc softly melting behind western Waikiki horizon
    c.ellipse("sky_haze", 296, 134, 86, 86, grad=rad_grad(296, 134, 86, "#FFF2C8", "#FF9A68", 0.56, 0.0))
    c.cirrus_streak(196, 30, 200, 3.6, "#FFE6CC", 0.30)
    c.cirrus_streak(642, 26, 212, 3.8, "#FCD4CA", 0.28)
    c.cumulus_bank(332, 56, 190, 22, "#A088B0", "#DE989A", "#FDE4BC", a=0.40, seed=3)
    c.cumulus_bank(812, 48, 174, 20, "#947FA6", "#D69098", "#FCDCB6", a=0.38, seed=8)

    # ===== Iconic Sweeping DIAMOND HEAD (Lēʻahi) Volcanic Tuff Crater Rim! =====
    wl = 166.0
    # Continuous broad sloped crater silhouette rising dramatically left-to-right!
    c.path(
        "far_horizon",
        f"M388,{wl}Q456,144,524,136Q602,118,686,102Q734,82,764,74Q788,92,832,126Q888,154,960,158L960,{wl}Z",
        grad=lin_grad(500, 74, 800, wl, "#74865C", "#3A5446"),
    )
    # Crisp eroded volcanic sunlit ridge facets & cool plum-olive shadow gullies
    c.poly("far_horizon", [(624, 166), (686, 102), (764, 74), (734, 118), (694, 166)], "#909866", a=0.68)
    c.poly("far_horizon", [(764, 74), (788, 92), (832, 126), (866, 166), (762, 166), (754, 116)], "#344842", a=0.82)
    c.poly("far_horizon", [(524, 136), (602, 118), (636, 166), (546, 166)], "#809060", a=0.58)
    c.poly("far_horizon", [(602, 118), (642, 126), (666, 166), (618, 166)], "#3D5446", a=0.62)
    # Tiny white Diamond Head Lighthouse perched cleanly unobstructed on cliff + sweeping beam!
    lhx, lhy = 838.0, 144.0
    c.rect("far_horizon", lhx - 3.6, lhy - 12, 7.2, 22, "#F8F4EC")
    c.rect("far_horizon", lhx - 4.4, lhy - 14, 8.8, 3.2, "#C44A3C")
    c.ellipse("lit_night", lhx, lhy - 13, 2.2, 2.2, "#FFF4C8")
    c.glow_halo(lhx, lhy - 13, 18, "#FFE694", "#F0A838", 0.46)
    c.poly(
        "lit_night",
        [(lhx, lhy - 13), (lhx - 68, lhy - 28), (lhx - 68, lhy - 2)],
        grad=lin_grad(lhx, lhy - 13, lhx - 68, lhy - 13, "#FFF0B4", "#FFF0B4", 0.28, 0.0),
    )


def _draw_waikiki_surf_and_royal_hawaiian(c: PlaceSceneCanvas) -> None:
    wl = 166.0
    gy = c.ground_y
    # ===== Turquoise Waikiki Reef Lagoon & Rolling Surf Foam =====
    c.rect(
        "mid_water",
        0,
        wl,
        PLACE_VB_W,
        gy - wl,
        grad=lin_grad(0, wl, 0, gy, "#1E6F88", "#48B4B8"),
    )
    # Sunset coral-gold vertical broken reflection path right below the Pacific sun
    for i in range(6):
        c.wave_glint("mid_water", 296 + ((i * 7) % 11) - 5, wl + 6 + i * 7.2, 72 - i * 6, 1.8, "#FFDCA4", 0.46 - i * 0.05)
    # Soft curved rolling surf white-water ribbons
    for sy, sx0, sx1, al in [(186, 360, 680, 0.54), (198, 220, 880, 0.62), (210, 420, 960, 0.48)]:
        c.path(
            "mid_water",
            f"M{sx0},{sy}Q{(sx0 + sx1) * 0.5},{sy - 4.5},{sx1},{sy}Q{(sx0 + sx1) * 0.5},{sy + 2.5},{sx0},{sy}Z",
            fill="#F4FCFC",
            a=al,
        )

    # White-and-Coral Waikiki Outrigger Catamaran gliding under sunset sail!
    cx_b, cy_b = 456.0, 184.0
    c.poly("mid_water", [(cx_b - 22, cy_b), (cx_b + 20, cy_b), (cx_b + 14, cy_b + 5.5), (cx_b - 16, cy_b + 5.5)], "#FAF4EC")
    c.rect("mid_water", cx_b - 14, cy_b + 1.5, 28, 1.6, "#E25C4E")
    c.rect("mid_water", cx_b - 1.0, cy_b - 34, 2.0, 34, "#D8CFC4")
    c.poly("mid_water", [(cx_b, cy_b - 32), (cx_b + 18, cy_b - 3), (cx_b, cy_b - 3)], "#FFF8F0")
    c.poly("mid_water", [(cx_b - 1, cy_b - 26), (cx_b - 15, cy_b - 4), (cx_b - 1, cy_b - 4)], "#EE8672", a=0.88)
    c.wave_glint("mid_water", cx_b, cy_b + 9, 44, 1.6, "#FFF2DA", 0.36)

    # Tiny distant surfer silhouette paddling out past the Waikiki break
    c.ellipse("mid_water", 574, 194, 9.0, 2.0, "#F2C454")
    c.ellipse("mid_water", 574, 190, 2.6, 3.0, "#3A2C2E")

    # Distant tiny white sailboat near the sunset horizon for extra Waikiki depth
    c.poly("mid_water", [(368, 173), (380, 173), (378, 175.5), (370, 175.5)], "#FAF4EC", a=0.84)
    c.poly("mid_water", [(374, 172.5), (374, 159), (381, 172.5)], "#FFF4E4", a=0.84)

    # ===== Iconic Coral-Pink ROYAL HAWAIIAN ("Pink Palace of the Pacific"!) =====
    hx, hw, top = 22.0, 214.0, 86.0
    # Left & Right Moorish-Spanish Revival coral-pink hotel wings + cream sandstone terrace base
    c.rect("mid_landmark", hx - 4, 212, hw + 8, 22, "#DFD2BE")
    c.rect("mid_landmark", hx, top + 34, hw, 178, grad=lin_grad(hx, top, hx + hw, top, "#F2A4AA", "#CC7280"))
    # Subtle stucco tonal wash patches & cream corner quoins
    for qy in range(int(top + 38), 208, 14):
        c.rect("mid_landmark", hx - 1, qy, 5.0, 8.0, "#F9D6D2", a=0.65)
        c.rect("mid_landmark", hx + hw - 4, qy, 5.0, 8.0, "#BE6472", a=0.55)
    # Central taller pink tower crowned w/ terracotta domed cupola!
    tx0, tw = hx + 68, 78
    c.rect("mid_landmark", tx0, top, tw, 212 - top, grad=lin_grad(tx0, top, tx0 + tw, top, "#F8B2B6", "#CE7482"))
    # Ornate pilasters framing central Moorish tower
    for px_p in (tx0 + 4, tx0 + tw - 9):
        c.rect("mid_landmark", px_p, top + 6, 5.0, 206 - top, "#FAD0CC", a=0.72)
    # Sculpted curved Baroque scalloped Moorish parapet gables + anchored finial!
    c.path(
        "mid_landmark",
        f"M{_r(tx0 - 3)},{_r(top + 2)}Q{_r(tx0 + tw * 0.5)},{_r(top - 22)},{_r(tx0 + tw + 3)},{_r(top + 2)}Z",
        fill="#E8929C",
    )
    c.rect("mid_landmark", tx0 - 4, top, tw + 8, 4.0, "#FAD2CC")
    c.path(
        "mid_landmark",
        f"M{_r(tx0 + tw * 0.5 - 16)},{_r(top - 10)}Q{_r(tx0 + tw * 0.5)},{_r(top - 32)},{_r(tx0 + tw * 0.5 + 16)},{_r(top - 10)}Z",
        fill="#BC5442",
    )
    c.rect("mid_landmark", tx0 + tw * 0.5 - 1.2, top - 30, 2.4, 9, "#EED48A")
    c.ellipse("mid_landmark", tx0 + tw * 0.5, top - 31, 2.8, 2.8, "#F8DE94")
    # Flanking scalloped barrel-tile terracotta roof eaves & sunlit crest
    for gx_w in (hx, hx + hw - 68):
        c.rect("mid_landmark", gx_w - 3, top + 30, 71, 6.0, "#B8503E")
        for tx_r in range(int(gx_w - 2), int(gx_w + 66), 8):
            c.ellipse("mid_landmark", tx_r + 3, top + 36, 4.2, 2.8, "#9E4032")
    # Upper Moorish arched hotel windows w/ cream projecting sills & mullions
    for row in range(2):
        wy = top + 18 + row * 28
        for cx_w in (tx0 + 16, tx0 + 44):
            c.rect("mid_landmark", cx_w - 2, wy + 19, 22, 2.6, "#FAE2DA")
            c.arch_win("mid_landmark", cx_w, wy, 18, 20, "#3A2C34")
            c.arch_win("lit_night", cx_w + 1.2, wy + 1.2, 15.6, 17.6, "#FFD47E", a=0.78)
            c.rect("mid_landmark", cx_w + 8.4, wy + 4, 1.2, 15, "#42323A")
            c.rect("lit_night", cx_w + 8.4, wy + 4, 1.2, 15, "#42323A", a=0.86)
    for row in range(2):
        wy = top + 46 + row * 26
        for wx_w in (hx + 16, hx + 40, hx + hw - 58, hx + hw - 34):
            c.rect("mid_landmark", wx_w - 1.5, wy + 17, 17, 2.4, "#FAE2DA")
            c.arch_win("mid_landmark", wx_w, wy, 14, 18, "#3A2C34")
            c.arch_win("lit_night", wx_w + 1, wy + 1, 12, 16, "#FFD882", a=0.74)
    # Grand ground-floor arched pink colonnade arcade w/ hanging brass pendant lanterns!
    for ai in range(5):
        ax = hx + 16 + ai * 38
        c.arch_win("mid_landmark", ax, 178, 28, 36, "#422C34")
        c.arch_win("lit_night", ax + 2, 180, 24, 32, "#FFDC88", a=0.84)
        c.rect("mid_landmark", ax + 13.4, 180, 1.2, 10, "#322226")
        c.ellipse("mid_landmark", ax + 14, 191, 3.0, 2.2, "#FFF4C8")
        c.rect("lit_night", ax + 13.4, 180, 1.2, 10, "#322226", a=0.86)


def _draw_waikiki_beach_and_palms(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Smooth Golden-Sand Waikiki Beach & Warm Coral-Limestone Kalākaua Promenade =====
    c.path(
        "ground_surface",
        f"M0,{gy - 18}Q260,{gy - 28},540,{gy - 14}Q780,{gy - 6},960,{gy - 18}L960,{gy + 4}L0,{gy + 4}Z",
        grad=lin_grad(0, gy - 26, 0, gy + 4, "#F2D6A4", "#DFBC84"),
    )
    # Low coral-sandstone seawall lip dividing beach sand & promenade walk
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 5.0, "#DED2BC")
    c.rect("ground_surface", 0, gy + 3, PLACE_VB_W, 88, grad=lin_grad(0, gy + 3, 0, gy + 90, "#D4C6B0", "#B2A490"))
    # Subtle coral-limestone promenade flagstones & scattered fallen plumeria petals (zero bare slab!)
    for i in range(26):
        px = (i * 83 + (i * i * 17)) % 920
        py = gy + 8 + ((i * 23 + i * 7) % 62)
        pw = 46 + (i % 3) * 20
        c.rect("ground_surface", px, py, pw, 10 + (i % 2) * 3, "#E4D8C4" if i % 2 == 0 else "#C2B29C", a=0.30, rx=2.0)
    for i in range(20):
        lx = 36 + ((i * 97 + i * i * 11) % 888)
        ly = gy + 6 + ((i * 31 + i * 5) % 58)
        c.ellipse("ground_surface", lx, ly, 2.2, 1.4, "#FFF6DE" if i % 3 != 0 else "#F490A4", a=0.82)

    # Graceful curving Hawaiian Coconut Palms framing Royal Hawaiian & Diamond Head!
    _draw_coconut_palm(c, 266, gy - 6, 304, 86, scale=1.08)
    _draw_coconut_palm(c, 658, gy - 8, 622, 92, scale=0.96)
    _draw_coconut_palm(c, 928, gy - 6, 892, 78, scale=1.10)

    # Classic Waikiki Wood Surfboard Rack w/ 3 Vibrant Upright Painted Longboards!
    sx = 738.0
    for lay, al in [("ground_surface", 1.0), ("lit_night", 0.90)]:
        c.rect(lay, sx - 2, gy - 4, 48, 3.0, "#6E4C32", a=al)
        c.rect(lay, sx - 2, gy + 8, 48, 3.0, "#6E4C32", a=al)
        for bx_o, col, stripe in [(4, "#E26252", "#FFF4E0"), (19, "#3BA29C", "#FFF6DC"), (34, "#EBB838", "#C84B3C")]:
            c.ellipse(lay, sx + bx_o + 5, gy - 14, 6.2, 24.0, col, a=al)
            c.rect(lay, sx + bx_o + 3.6, gy - 36, 2.8, 44, stripe, a=0.85 * al)

    # Striped Coral & Cream Beach Umbrella right on the golden sand
    ux, uy = 548.0, gy - 14
    c.rect("near_street", ux - 1.2, uy - 24, 2.4, 26, "#6A4E36")
    c.path("near_street", f"M{_r(ux - 26)},{_r(uy - 18)}Q{_r(ux)},{_r(uy - 38)},{_r(ux + 26)},{_r(uy - 18)}Z", fill="#E86E5C")
    c.path("near_street", f"M{_r(ux - 10)},{_r(uy - 18)}Q{_r(ux)},{_r(uy - 38)},{_r(ux + 10)},{_r(uy - 18)}Z", fill="#FFF2DC")

    # Warm Flickering Bamboo Tiki Torches lining the Waikiki seawall promenade!
    for tx in (338.0, 486.0, 628.0, 826.0):
        c.rect("ground_surface", tx - 1.8, gy - 28, 3.6, 36, "#7A5234")
        c.poly("ground_surface", [(tx - 4.4, gy - 28), (tx + 4.4, gy - 28), (tx + 2.2, gy - 21), (tx - 2.2, gy - 21)], "#A06E42")
        c.ellipse("ground_surface", tx, gy - 32, 3.2, 5.2, "#FF9E38")
        c.ellipse("ground_surface", tx, gy - 31, 1.8, 3.0, "#FFF4BA")
        c.glow_halo(tx, gy - 32, 26, "#FFD878", "#E87028", 0.48)
        c.ellipse("lit_night", tx, gy + 14, 34, 10, grad=rad_grad(tx, gy + 14, 34, "#FFCF72", "#E87828", 0.24, 0.0))

    # Seawall hibiscus flower tufts framing edges
    for fx, fy, col in [(250, gy - 3, "#E6526A"), (258, gy - 1, "#F4A438"), (674, gy - 3, "#E6526A"), (684, gy - 2, "#F6C84C")]:
        c.ellipse("ground_surface", fx, fy, 4.2, 3.4, col)


def build_honolulu() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="us/honolulu",
        name="Honolulu",
        subtitle="Diamond Head · Waikiki · Royal Hawaiian",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_diamond_head(c)
    _draw_waikiki_surf_and_royal_hawaiian(c)
    _draw_waikiki_beach_and_palms(c)
    return c.to_scene_dict()
