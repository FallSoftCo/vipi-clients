"""#028 Lincoln Park, Chicago, Illinois, USA — v6.1 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x South Pond Nature Boardwalk editorial craft:
  - Soft rose-amber Great Lakes autumn sunset glowing over lush Lincoln Park oaks
  - Distant Lakefront skyline peeking above the golden park canopy: unmistakable tapered
    X-braced JOHN HANCOCK CENTER + twin ruby-tipped spires & neighboring Gold Coast towers
  - Left hero landmark: historic Victorian LINCOLN PARK CONSERVATORY glass palm-house dome
    glowing warmly amber with tropical palm silhouettes inside at Blue Hour!
  - Center hero landmark: Jeanne Gang's sculptural curved laminated-timber HONEYCOMB PAVILION
    with warm cedar ribs & open geometric tortoise-shell vault arching over South Pond!
  - Serene South Pond with emerald V-notched lily pads, soft prairie cattails & skyline shimmer
  - Weathered timber boardwalk deck (ZERO brick grid!) with cross-grain planks, low cable rail,
    fiery amber/crimson Midwest autumn oaks & soft bollard path lights!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, mix
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_lakefront_skyline(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 18, PLACE_VB_W, 168, grad=lin_grad(0, 18, 0, 186, "#E89A82", "#FFE6BA", 0.0, 0.72))
    c.cirrus_streak(196, 26, 206, 4.0, "#FFE4CA", 0.28)
    c.cirrus_streak(696, 22, 192, 3.6, "#FCD4CA", 0.28)
    c.cumulus_bank(154, 58, 210, 22, "#9886AA", "#D4969E", "#FDE0BA", a=0.38, seed=4)
    c.cumulus_bank(792, 52, 226, 24, "#8E7CA2", "#CE8E9A", "#FCD8B2", a=0.38, seed=9)

    # ===== Distant Gold Coast High-Rises peeking above autumn park canopy =====
    base_y = 186.0
    for tx, tw, th in [(548, 28, 72), (582, 30, 86), (696, 28, 78), (732, 32, 64), (770, 28, 56)]:
        c.rect("far_horizon", tx, base_y - th, tw, th, "#5A6A84", a=0.80)
        c.rect("far_horizon", tx, base_y - th, 2.0, th, "#FAD6B4", a=0.36)
        for wy in range(int(base_y - th + 8), int(base_y - 20), 9):
            if (tx + wy) % 5 == 0:
                continue
            cols = max(2, int((tw - 6) // 8))
            cw = (tw - 8) / cols
            for ci in range(cols):
                if (tx + wy + ci * 7) % 3 == 0:
                    continue
                c.rect("lit_night", tx + 4 + ci * cw, wy, cw - 2.0, 2.4, "#FFE096" if (ci + wy) % 2 == 0 else "#B6E8F4", a=0.62)

    # Iconic Tapered X-Braced JOHN HANCOCK CENTER framing South Pond!
    hx, hy_top = 648.0, base_y - 122.0
    c.poly("far_horizon", [(hx - 22, base_y), (hx - 13, hy_top), (hx + 13, hy_top), (hx + 22, base_y)], "#2B323A")
    for tier in range(4):
        t0 = tier / 4.0
        t1 = (tier + 1) / 4.0
        y0 = hy_top + t0 * (base_y - hy_top)
        y1 = hy_top + t1 * (base_y - hy_top)
        w0 = 13.0 + t0 * 9.0
        w1 = 13.0 + t1 * 9.0
        c.beam("far_horizon", hx - w0, y0, hx + w1, y1, 1.4, "#626C78")
        c.beam("far_horizon", hx + w0, y0, hx - w1, y1, 1.4, "#626C78")
        c.rect("lit_night", hx - w0 + 4, y0 + 10, (w0 - 4) * 2.0, 2.6, "#FFE296" if tier % 2 == 0 else "#A8E0EE", a=0.68)
    for ax in (hx - 6.5, hx + 6.5):
        c.rect("far_horizon", ax - 1.1, hy_top - 24, 2.2, 26, "#EAE4DE")
        c.ellipse("lit_night", ax, hy_top - 25, 2.0, 2.0, "#FF4E42")

    # Lush golden-green autumn park shoreline ridge behind South Pond
    c.path(
        "far_horizon",
        f"M0,{base_y}L0,{base_y - 26}Q140,{base_y - 42},280,{base_y - 26}Q440,{base_y - 38},600,{base_y - 22}Q780,{base_y - 36},964,{base_y - 20}L964,{base_y}Z",
        fill="#4A5D38",
        a=0.92,
    )


def _draw_conservatory_and_honeycomb(c: PlaceSceneCanvas) -> None:
    wl = 184.0
    # ===== Left Hero Landmark: Historic Victorian LINCOLN PARK CONSERVATORY Glass Dome =====
    cx, cy = 228.0, wl
    # Side greenhouse glass wings
    for wx in (cx - 76, cx + 28):
        c.rect("mid_landmark", wx, cy - 28, 48, 28, "#C8E0DA", a=0.86)
        c.rect("lit_night", wx + 2, cy - 26, 44, 24, "#FFD684", a=0.68)
        for rx_g in range(int(wx) + 8, int(wx + 46), 8):
            c.rect("mid_landmark", rx_g, cy - 28, 1.2, 28, "#F4EEE2")
        c.rect("mid_landmark", wx - 2, cy - 30, 52, 3.0, "#F2EAE0")
    # Central arched Victorian palm-house iron-and-glass dome!
    c.path("mid_landmark", f"M{_r(cx - 34)},{_r(cy)}Q{_r(cx - 30)},{_r(cy - 62)},{_r(cx)},{_r(cy - 66)}Q{_r(cx + 30)},{_r(cy - 62)},{_r(cx + 34)},{_r(cy)}Z", grad=lin_grad(cx - 30, cy - 66, cx + 30, cy, "#D8ECE6", "#8CB0AA"))
    c.path("lit_night", f"M{_r(cx - 29)},{_r(cy - 2)}Q{_r(cx - 25)},{_r(cy - 54)},{_r(cx)},{_r(cy - 58)}Q{_r(cx + 25)},{_r(cy - 54)},{_r(cx + 29)},{_r(cy - 2)}Z", fill="#FFCE74", a=0.58)
    # Grounded pale limestone pond-edge plinths under BOTH Conservatory & Honeycomb Pavilion!
    c.rect("mid_landmark", cx - 80, cy - 3, 160, 5.5, "#C8C0B2")
    # Graceful curved tropical palm fronds silhouetted inside the glass conservatory!
    for dx_f, dy_f in [(-18, -32), (-10, -40), (0, -43), (10, -40), (18, -32)]:
        c.path("mid_landmark", f"M{_r(cx)},{_r(cy - 6)}Q{_r(cx + dx_f * 0.45)},{_r(cy + dy_f * 0.85)},{_r(cx + dx_f)},{_r(cy + dy_f)}Q{_r(cx + dx_f * 0.5)},{_r(cy + dy_f * 0.6)},{_r(cx)},{_r(cy - 6)}Z", fill="#2A583E", a=0.80)
    # Crisp white iron conservatory ribs & finial
    for rx_d in (-18, -6, 6, 18):
        c.beam("mid_landmark", cx + rx_d * 1.4, cy - 1, cx + rx_d * 0.2, cy - 62, 1.1, "#F6F0E4", a=0.88)
    c.rect("mid_landmark", cx - 35, cy - 22, 70, 1.4, "#F6F0E4")
    c.rect("mid_landmark", cx - 30, cy - 42, 60, 1.4, "#F6F0E4")
    c.rect("mid_landmark", cx - 1.0, cy - 75, 2.0, 11, "#D6C488")

    # ===== Center Hero Landmark: Jeanne Gang's Sculptural Bent-Timber HONEYCOMB PAVILION! =====
    px, py = 472.0, wl + 2
    # Warm sunlit parabolic cedar lattice arch dome
    c.path(
        "mid_landmark",
        f"M{_r(px - 62)},{_r(py)}Q{_r(px - 52)},{_r(py - 56)},{_r(px)},{_r(py - 58)}"
        f"Q{_r(px + 52)},{_r(py - 56)},{_r(px + 62)},{_r(py)}L{_r(px + 50)},{_r(py)}"
        f"Q{_r(px + 42)},{_r(py - 40)},{_r(px)},{_r(py - 42)}Q{_r(px - 42)},{_r(py - 40)},{_r(px - 50)},{_r(py)}Z",
        grad=lin_grad(px - 62, py - 58, px + 62, py, "#DCA466", "#9E6A3A"),
    )
    # Crisp diagonal bent-timber honeycomb latticework ribs!
    for ox in range(-48, 52, 16):
        h_rib = 42.0 * (1.0 - (ox / 62.0) ** 2)
        c.beam("mid_landmark", px + ox - 6, py - 2, px + ox + 6, py - h_rib - 8, 2.2, "#B87E46")
        c.beam("mid_landmark", px + ox + 6, py - 2, px + ox - 6, py - h_rib - 8, 2.2, "#C89254")
    # Soft warm golden arch interior glow strictly tucked inside Honeycomb vault at Blue Hour!
    c.ellipse("lit_night", px, py - 14, 34, 16, "#FFD278", a=0.34)
    c.rect("mid_landmark", px - 68, py - 2, 136, 5.0, "#C4B8A8")


def _draw_south_pond_and_boardwalk(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    wl = 184.0
    # ===== Calm South Pond / Alfred Caldwell Lily Pool =====
    c.rect("mid_water", 0, wl, PLACE_VB_W, gy - wl + 4, grad=lin_grad(0, wl, 0, gy, "#386F7A", "#1C4852"))
    # Vertical broken sunset & Hancock reflections on the pond
    for i in range(6):
        c.wave_glint("mid_water", 648, wl + 6 + i * 6.8, 20 - i * 1.6, 1.3, "#FFE096", 0.36 - i * 0.04)
        c.wave_glint("mid_water", 472, wl + 6 + i * 6.8, 30 - i * 2.0, 1.3, "#E8BA78", 0.32 - i * 0.04)
    # Floating emerald V-notched lily pads & tiny pale lotus blossoms!
    for lpx, lpy, lrx in [(164, 212, 11), (186, 218, 9), (324, 208, 12), (348, 216, 10), (546, 214, 11), (722, 209, 10), (748, 218, 12)]:
        c.ellipse("mid_water", lpx, lpy, lrx, lrx * 0.36, "#4A7D48")
        c.poly("mid_water", [(lpx, lpy), (lpx + lrx, lpy - 2.0), (lpx + lrx, lpy + 2.0)], "#285862")
    for flx, fly in [(186, 216), (324, 206), (748, 216)]:
        c.ellipse("mid_water", flx, fly, 3.0, 2.2, "#F6CCD6")

    # Prairie cattails & golden marsh reeds framing pond shoreline edges!
    for rx in (116, 126, 134, 376, 386, 588, 598, 796, 808):
        rh = 22 + ((rx * 7) % 10)
        c.beam("near_street", rx, gy - 2, rx + ((rx % 5) - 2) * 1.6, gy - rh, 1.5, "#6E7E44")
        if rx % 2 == 0:
            c.rect("near_street", rx - 1.6, gy - rh + 2, 3.2, 6.2, "#5E3A2A", rx=1.4)

    # ===== Weathered Cedar Timber Nature Boardwalk (ZERO brick grid!) =====
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 92, grad=lin_grad(0, gy, 0, gy + 92, "#BC966E", "#8B6A4A"))
    # Subtle horizontal wood plank seams & varied tonal board bands
    for row in range(7):
        ry = gy + 2 + row * 13.0
        c.rect("ground_surface", 0, ry, PLACE_VB_W, 1.2, "#6E5238", a=0.38)
        c.rect("ground_surface", 0, ry + 1.2, PLACE_VB_W, 5.2, "#CFA97E" if row % 2 == 0 else "#9E7854", a=0.22)
    # Sleek modern prairie boardwalk dark-steel cable railing
    c.rect("near_street", 0, gy - 14, PLACE_VB_W, 1.6, "#363838")
    for px in range(28, 956, 48):
        c.rect("near_street", px, gy - 14, 1.8, 13, "#363838")

    # ===== Fiery Midwest Autumn Oaks Framing South Pond =====
    c.botanical_tree(
        tx=64,
        gy=gy + 2,
        height=156,
        crown_rx=58,
        crown_ry=42,
        deep_col="#7C3422",
        mid_col="#BC542A",
        hi_col="#E89A38",
        rim_col="#F8D872",
        bark_dark="#3E302C",
        bark_lit="#745E52",
        seed=5,
        bounce_glow=True,
    )
    c.botanical_tree(
        tx=892,
        gy=gy + 2,
        height=154,
        crown_rx=56,
        crown_ry=42,
        deep_col="#6E3A1E",
        mid_col="#B86626",
        hi_col="#E4A238",
        rim_col="#FBE082",
        bark_dark="#3E302C",
        bark_lit="#745E52",
        seed=9,
        bounce_glow=True,
    )
    # Fallen golden & burnt-amber oak leaves scattered organically along the timber boardwalk!
    for i in range(28):
        px = 28 + ((i * 89 + i * i * 7) % 904)
        py = gy + 4 + ((i * 31 + i * i * 5) % 62)
        col = "#D45C2E" if i % 3 == 0 else ("#E8A638" if i % 3 == 1 else "#A83E26")
        c.ellipse("ground_surface", px, py, 2.5 + (i % 2), 1.1, col, a=0.78)
    # Subtle warm boardwalk bollard path lights clear of strolling characters
    for lx in (348, 616):
        c.rect("near_street", lx - 2.0, gy - 1, 4.0, 14, "#343A3A", rx=0.8)
        c.rect("near_street", lx - 1.5, gy + 1, 3.0, 3.2, "#FFF2C8")
        c.glow_halo(lx, gy + 2.5, 13, "#FFE088", "#EA8838", 0.40)


def build_lincoln_park() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="us/chicago/lincoln_park",
        name="Lincoln Park",
        subtitle="South Pond · Conservatory · Chicago",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_lakefront_skyline(c)
    _draw_conservatory_and_honeycomb(c)
    _draw_south_pond_and_boardwalk(c)
    return c.to_scene_dict()
