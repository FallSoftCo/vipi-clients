"""#083 Santa Teresa, Rio de Janeiro — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Arcos da Lapa & Bohemian Hilltop Village (shard-02):
  - Warm golden-amber-violet tropical mountain dusk with sunlit clouds,
    crescent moon, drifting frigatebirds & 30 Blue Hour stars
  - Hero landmark: Soaring cream-white two-tiered ARCOS DA LAPA (Carioca
    Aqueduct) spanning the misty Tijuca rainforest valley while the iconic
    yellow BONDINHO DE SANTA TERESA open tram glides across the upper deck!
  - Far vista: Layered emerald Atlantic rainforest hills & distant twinkling
    Sugarloaf/Centro valley silhouette through twilight mist
  - Left architecture: Terracotta & butter-cream colonial hillside CASARÃO
    mansion & art atelier draped in vivid magenta bougainvillea, wrought-
    iron Juliet balconies, clay barrel tiles & glowing framed canvases
  - Right architecture: Coral-and-cobalt hillside BOTECO & SAMBA café with
    glazed blue-tile dado, warm hanging Edison pendants, outdoor iron
    chairs & scalloped awning (re-asserted cleanly on lit_night!)
  - Foreground: Winding irregular grey granite PARALELEPÍPEDO cobbles,
    tropical broadleaf trees, bougainvillea cascade & hillside globe lamps
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_hills_and_arcos_da_lapa(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#262D60", "#FFB076", 0.0, 0.96))
    c.rect("sky_haze", 0, 62, PLACE_VB_W, 128, grad=lin_grad(0, 62, 0, 194, "#DF6D62", "#FFE2A2", 0.0, 0.40))
    c.ellipse("sky_haze", 482, 134, 210, 118, grad=rad_grad(482, 134, 210, "#FFF6D2", "#EE7E56", 0.56, 0.0))
    for sx, sw, tilt, a0 in [(384, 52, -24, 0.08), (482, 92, 0, 0.12), (582, 52, 24, 0.08)]:
        c.poly(
            "sky_haze",
            [(sx - sw * 0.5, 196), (sx + sw * 0.5, 196), (sx + sw * 0.5 + tilt + 36, 0), (sx - sw * 0.5 + tilt - 36, 0)],
            grad=lin_grad(sx, 196, sx + tilt, 0, "#FFE8BC", "#FFE8BC", a0, 0.0),
        )
    c.cirrus_streak(248, 22, 190, 3.0, "#FFE6CC", 0.28)
    c.cirrus_streak(714, 24, 200, 3.2, "#F6C2D4", 0.28)
    c.cumulus_bank(338, 44, 146, 13, "#685E94", "#D08094", "#FFE0B6", a=0.38, seed=17)
    c.cumulus_bank(686, 40, 158, 14, "#5C568E", "#C27E92", "#FAD4AE", a=0.36, seed=31)
    mx, my = 884.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}"
        f"Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF6DC",
        a=0.92,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2BE86", 0.28)
    for bx, by, s in [(418, 46, 0.66), (448, 38, 0.54), (552, 48, 0.60)]:
        c.path(
            "sky_haze",
            f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.4 * s)}"
            f"Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}"
            f"Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}"
            f"Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z",
            "#3B2D44",
            a=0.66,
        )
    for i in range(32):
        sx = 20 + ((i * 219 + (i % 5) * 41 + 13) % 920)
        sy = 7 + ((i * 39 + (i // 3) * 19 + (i % 7) * 5) % 48)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.82 if i % 2 else 0.48)

    # Misty far Guanabara ridge + distant Sugarloaf crown peeking above Tijuca hills!
    c.path("far_horizon", f"M218,{gy}Q298,116,386,136Q462,150,516,120Q548,96,580,124Q640,148,746,{gy}Z", "#52686E", a=0.80)
    # Distant Centro valley skyline silhouette behind the aqueduct arches (lit windows placed ONLY inside arches!)
    for bi in range(18):
        bx_s = 304 + bi * 21
        bh = 24 + ((bi * 17) % 34)
        c.rect("far_horizon", bx_s, 174 - bh, 15, bh + 58, "#465864", a=0.72)
    c.cirrus_streak(482, 162, 340, 8.0, "#F6E4DC", 0.24)

    # Lush Tijuca Atlantic rainforest canopy blanket wrapping the valley floor
    c.path("mid_water", f"M210,{gy}Q320,174,442,190Q560,170,682,188Q728,180,760,{gy}Z", "#2B563E")
    for i in range(148):
        fx = 222 + ((i * 39 + (i // 7) * 19) % 526)
        fy = 178 + ((i * 11) % 52)
        col = "#2E5A40" if i % 3 else "#42734E" if i % 2 else "#224632"
        c.ellipse("mid_water", fx, fy, 9.0 + (i % 3) * 3.2, 5.2 + (i % 2) * 2.2, col, a=0.92)
    # Hillside terracotta cottages nestled along the rainforest ravine (strictly below aqueduct arch line!)
    for hi in range(20):
        hx = 242 + ((hi * 27) % 466)
        hy = 186 + ((hi * 11) % 32)
        c.rect("mid_water", hx, hy, 8.5, 6.2, ["#EEDCC8", "#E6B298", "#DECA86", "#9EC4C2"][hi % 4], a=0.90)
        c.poly("mid_water", [(hx - 1.2, hy), (hx + 4.2, hy - 3.6), (hx + 9.7, hy)], "#B4563E")

    # HERO LANDMARK: Two-tiered cream-white ARCOS DA LAPA (Carioca Aqueduct, x=240..726)!
    ax0, ax1 = 240.0, 726.0
    aw = ax1 - ax0
    deck_y = 104.0
    mid_y = 152.0
    # Solid cream spandrel masonry with sunlit-left/cool-right tonal shift
    c.rect("mid_landmark", ax0, deck_y, aw, gy - deck_y, grad=lin_grad(ax0, deck_y, ax1, deck_y, "#F6F0E4", "#DCD3C4"))
    # Carve dramatic valley views through upper (10) & lower (6) Roman arches!
    for ai in range(10):
        arch_w = 28.0
        gap = (aw - 24 - 10 * arch_w) / 9.0
        x_a = ax0 + 12 + ai * (arch_w + gap)
        # Shaded inner soffit arch depth + dark misty green opening
        c.path("mid_landmark", f"M{x_a},{mid_y - 4}L{x_a},{deck_y + 22}Q{x_a + arch_w * 0.5},{deck_y + 6},{x_a + arch_w},{deck_y + 22}L{x_a + arch_w},{mid_y - 4}Z", "#4D5F66")
        c.path("mid_landmark", f"M{x_a + 3.2},{mid_y - 4}L{x_a + 3.2},{deck_y + 23}Q{x_a + arch_w * 0.5},{deck_y + 10},{x_a + arch_w - 3.2},{deck_y + 23}L{x_a + arch_w - 3.2},{mid_y - 4}Z", "#6A8284", a=0.84)
        c.ellipse("mid_landmark", x_a + arch_w * 0.5, mid_y - 12, 11.0, 8.0, "#355E44", a=0.85)
    for ai in range(6):
        arch_w = 50.0
        gap = (aw - 36 - 6 * arch_w) / 5.0
        x_a = ax0 + 18 + ai * (arch_w + gap)
        c.path("mid_landmark", f"M{x_a},{gy}L{x_a},{mid_y + 32}Q{x_a + arch_w * 0.5},{mid_y + 8},{x_a + arch_w},{mid_y + 32}L{x_a + arch_w},{gy}Z", "#2E4D3E")
        c.path("mid_landmark", f"M{x_a + 4.2},{gy}L{x_a + 4.2},{mid_y + 33}Q{x_a + arch_w * 0.5},{mid_y + 13},{x_a + arch_w - 4.2},{mid_y + 33}L{x_a + arch_w - 4.2},{gy}Z", "#224234", a=0.90)
        # Subtle lantern glow inside lower pedestrian archways!
        c.ellipse("lit_night", x_a + arch_w * 0.5, mid_y + 24, 2.2, 2.2, "#FFE498", a=0.84)
        c.glow_halo(x_a + arch_w * 0.5, mid_y + 24, 12, "#FFE296", "#E89242", 0.22)
    # Horizontal stone belt courses, weathered plaster flecks & upper parapet balustrade
    c.rect("mid_landmark", ax0 - 4, mid_y - 5, aw + 8, 6.2, "#E4DBD0")
    c.rect("mid_landmark", ax0 - 4, mid_y + 1.2, aw + 8, 2.2, "#9A8E7E", a=0.58)
    c.rect("mid_landmark", ax0 - 4, deck_y - 3, aw + 8, 5.2, "#FAF6EE")
    c.rect("mid_landmark", ax0 - 4, deck_y + 2.2, aw + 8, 2.2, "#8C8274", a=0.55)
    for fi in range(74):
        c.rect("mid_landmark", ax0 + 8 + ((fi * 29) % 466), deck_y + 4 + ((fi * 17) % 116), 3.8, 1.3, "#FFF9EE" if fi % 2 else "#B2A492", a=0.28)
    # Catenary wire & CLASSIC YELLOW BONDINHO DE SANTA TERESA crossing high on the aqueduct!
    for px_c in (270, 386, 560, 680):
        c.rect("mid_landmark", px_c - 1.0, deck_y - 28, 2.0, 26, "#2E3238")
    c.cable_quad("mid_landmark", 240, deck_y - 24, 480, deck_y - 19, 726, deck_y - 24, 0.9, "#2E3238", steps=14)
    tx, ty = 434.0, deck_y - 32.0
    for layer_name in ("mid_landmark", "lit_night"):
        c.rect(layer_name, tx + 6, deck_y - 6, 76, 4.0, "#282A30")
        c.rect(layer_name, tx, ty + 14, 88, 12, "#E8B638", rx=2.0)
        c.rect(layer_name, tx + 2, ty + 17, 84, 1.8, "#FAF4E4")
        for post_x in (tx + 5, tx + 26, tx + 47, tx + 68, tx + 82):
            c.rect(layer_name, post_x, ty + 2, 1.8, 14, "#6E4A24")
        c.rect(layer_name, tx - 2, ty, 92, 4.0, "#E8B638", rx=1.8)
        c.rect(layer_name, tx + 10, ty - 3.6, 68, 3.8, "#C8962C", rx=1.6)
        c.ellipse(layer_name, tx + 89, ty + 19, 2.6, 2.6, "#FFF4C4")
    c.poly("lit_night", [(tx + 90, ty + 17), (tx + 146, deck_y + 1), (tx + 146, deck_y - 10), (tx + 90, ty + 21)], grad=lin_grad(tx + 90, ty + 19, tx + 146, deck_y - 4, "#FFEAA0", "#FFEAA0", 0.30, 0.0))


def _draw_casarao_left(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Terracotta & butter-cream Colonial Hillside CASARÃO Mansion & Art Atelier (x=8..236)
    bx, bw, btop = 8.0, 228.0, 82.0
    c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, "#E08462", "#BE6448"))
    for fi in range(90):
        c.rect("mid_architecture", bx + 4 + ((fi * 29) % 218), btop + 6 + ((fi * 17) % 138), 3.6, 1.3, "#F8B89A" if fi % 2 else "#8E422C", a=0.25)
    # Barrel-tile clay roof slope & cream cornice dentils
    c.poly("mid_architecture", [(bx - 6, btop), (bx + 14, btop - 22), (bx + bw - 14, btop - 22), (bx + bw + 6, btop)], grad=lin_grad(bx, btop - 22, bx, btop, "#B8523A", "#7E3224"))
    for ti in range(18):
        c.rect("mid_architecture", bx + 10 + ti * 12, btop - 20, 4.0, 19, "#D46E4E" if ti % 2 else "#923A28", a=0.55)
    c.cornice_dentils("mid_architecture", bx - 2, btop - 3, bw + 4, 6.0, "#F6EBD8", "#FFF9EE", "#8A4632")
    # Cream pilasters framing three tall French arched windows + wrought-iron Juliet balconies
    for wx in (bx + 24, bx + 98, bx + 170):
        c.rect("mid_architecture", wx - 5, btop + 16, 4.2, 42, "#2F6C72")
        c.rect("mid_architecture", wx + 36.8, btop + 16, 4.2, 42, "#2F6C72")
        c.path("mid_architecture", f"M{wx},{btop + 58}L{wx},{btop + 28}Q{wx + 18},{btop + 10},{wx + 36},{btop + 28}L{wx + 36},{btop + 58}Z", "#F6F0E4")
        c.path("mid_architecture", f"M{wx + 2.5},{btop + 56}L{wx + 2.5},{btop + 29}Q{wx + 18},{btop + 14},{wx + 33.5},{btop + 29}L{wx + 33.5},{btop + 56}Z", "#263840")
        c.rect("mid_architecture", wx + 17.5, btop + 16, 1.0, 40, "#465860", a=0.72)
        c.path("lit_night", f"M{wx + 2.5},{btop + 56}L{wx + 2.5},{btop + 29}Q{wx + 18},{btop + 14},{wx + 33.5},{btop + 29}L{wx + 33.5},{btop + 56}Z", "#FFE29C", a=0.82)
        c.rect("lit_night", wx + 17.5, btop + 16, 1.0, 40, "#382820", a=0.88)
        # Flush Juliet iron balcony rail anchored cleanly to window sill
        c.rect("mid_architecture", wx - 2, btop + 48, 40, 2.2, "#2C3034")
        c.rect("mid_architecture", wx - 2, btop + 57, 40, 2.8, "#F2E9D8")
        for bi in range(6):
            c.rect("mid_architecture", wx + 2 + bi * 6.4, btop + 48, 1.2, 9.5, "#2C3034")
    # Ground-floor Santa Teresa Art Atelier & Café recessed storefront
    c.rect("mid_architecture", bx + 12, gy - 54, bw - 24, 54, "#241D1B")
    for layer_name in ("mid_architecture", "lit_night"):
        c.rect(layer_name, bx + 14, gy - 52, bw - 28, 38, "#6A4E38" if layer_name == "mid_architecture" else "#FFD888", a=0.82)
        # Displayed colorful Brazilian modern paintings on atelier wall!
        for pi, (px_p, pcol) in enumerate([(bx + 26, "#E8B03C"), (bx + 54, "#3A8E8C"), (bx + 82, "#D84E4E"), (bx + 150, "#467BA6"), (bx + 178, "#5A924E")]):
            c.rect(layer_name, px_p, gy - 40, 18, 16, "#FAF2E4")
            c.rect(layer_name, px_p + 2.2, gy - 37.8, 13.6, 11.6, pcol)
        # Grounded flat-bottom arched double atelier door!
        c.path(layer_name, f"M{bx + 114},{gy - 14}L{bx + 114},{gy - 42}Q{bx + 127},{gy - 51},{bx + 140},{gy - 42}L{bx + 140},{gy - 14}Z", "#2F6C72")
        c.path(layer_name, f"M{bx + 117},{gy - 18}L{bx + 117},{gy - 39}Q{bx + 127},{gy - 46},{bx + 137},{gy - 39}L{bx + 137},{gy - 18}Z", "#FFE8A8", a=0.86)
        c.rect(layer_name, bx + 14, gy - 14, bw - 28, 14, "#2F6C72" if layer_name == "mid_architecture" else "#204C50")
    for lp_x in (bx + 48, bx + 92, bx + 168):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.5, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", bx + 6, gy - 68, bw - 12, 15, 10, "#38867E", "#FAF4E4", "#1B3B38")
    # Cascading electric magenta bougainvillea draping the casarão corner!
    for i in range(44):
        vx = bx + 206 + ((i * 19) % 34) - 10
        vy = btop - 8 + ((i * 13) % 86)
        c.ellipse("mid_architecture", vx, vy, 5.2 + (i % 3) * 1.8, 3.8 + (i % 2) * 1.6, "#346440" if i % 3 == 0 else "#C8386E" if i % 2 else "#E85C92", a=0.92)


def _draw_boteco_right_and_cobbles(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Hand-laid irregular grey granite PARALELEPÍPEDO hillside cobblestone lane!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#9E9890", "#6B6762"))
    # Organic curved cobblestone courses (zero uniform rigid brick grid!)
    stone_cols = ["#ABA59D", "#8F8A83", "#B8B0A6", "#7E7972"]
    for row in range(6):
        ry = gy + 3 + row * 14
        rw_base = 22 + row * 5
        off = (row % 2) * (rw_base * 0.52)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 13) % 10) - 4
            h = 10.5 + ((idx * 7) % 2)
            c.rect("ground_surface", x_cur + 1.2, ry + 1.0, w - 2.4, h - 1.5, stone_cols[idx % len(stone_cols)], rx=2.6, a=0.82)
            c.rect("ground_surface", x_cur + 2.4, ry + 1.8, w - 5.0, 2.0, "#DED6CC", a=0.28)
            x_cur += w
            idx += 1
    for i in range(480):
        fx = 4 + ((i * 67 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#EAE2D8" if i % 2 else "#423E3A", a=0.22)

    # Right side: Bohemian Coral-Pink & Cobalt HILLSIDE BOTECO & SAMBA BAR (x=736..952)!
    bx, bw, btop = 736.0, 216.0, 92.0
    c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, "#E89A8E", "#C4726A"))
    for fi in range(74):
        c.rect("mid_architecture", bx + 4 + ((fi * 29) % 206), btop + 6 + ((fi * 17) % 128), 3.6, 1.3, "#FCD2C8" if fi % 2 else "#904640", a=0.25)
    c.poly("mid_architecture", [(bx - 6, btop), (bx + 12, btop - 18), (bx + bw - 12, btop - 18), (bx + bw + 6, btop)], "#8C4234")
    c.cornice_dentils("mid_architecture", bx - 2, btop - 3, bw + 4, 6.0, "#F4E8D4", "#FFF8EC", "#7E3A32")
    # Upper cobalt shuttered townhouse windows
    for wx in (bx + 26, bx + 92, bx + 158):
        c.rect("mid_architecture", wx - 4, btop + 14, 3.8, 34, "#2A5888")
        c.rect("mid_architecture", wx + 32.2, btop + 14, 3.8, 34, "#2A5888")
        c.rect("mid_architecture", wx, btop + 14, 32, 34, "#F6EFE0")
        c.rect("mid_architecture", wx + 2.2, btop + 16.5, 27.6, 29, "#243442")
        c.rect("mid_architecture", wx + 15.5, btop + 16.5, 1.0, 29, "#465862", a=0.72)
        c.rect("lit_night", wx + 2.6, btop + 17, 26.8, 28, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 15.5, btop + 16.5, 1.0, 29, "#362820", a=0.88)
    # Recessed glowing samba boteco bay w/ blue azulejo tile dado & grounded wooden door
    c.rect("mid_architecture", bx + 12, gy - 54, bw - 24, 54, "#241D1B")
    for layer_name in ("mid_architecture", "lit_night"):
        c.rect(layer_name, bx + 14, gy - 52, bw - 28, 38, "#6A4E38" if layer_name == "mid_architecture" else "#FFD888", a=0.82)
        for bi, bcol in enumerate(["#E8B03C", "#3A8E8C", "#D84E4E", "#5A924E", "#FAF0DC"]):
            c.rect(layer_name, bx + 26 + bi * 15, gy - 28, 8.5, 10, bcol, rx=1.2)
        c.rect(layer_name, bx + 156, gy - 48, 26, 34, "#2A5888")
        c.rect(layer_name, bx + 160, gy - 44, 18, 20, "#FFE8A8", a=0.86)
        # Cobalt-and-cream azulejo checkered dado strip along boteco base
        c.rect(layer_name, bx + 14, gy - 14, bw - 28, 14, "#2A5888" if layer_name == "mid_architecture" else "#1E4266")
        for ti in range(15):
            if ti % 2 == 0:
                c.rect(layer_name, bx + 16 + ti * 12, gy - 12, 8.5, 9.5, "#F2ECE0", a=0.82 if layer_name == "mid_architecture" else 0.56)
    for lp_x in (bx + 44, bx + 84, bx + 124):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.5, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", bx + 6, gy - 68, bw - 12, 15, 10, "#2A5888", "#FAF4E4", "#182D42")

    # Sculpted lush tropical broadleaf trees flanking the Arcos da Lapa vista!
    c.botanical_tree(248, gy, 118, 30, 22, "#244C36", "#3E7A50", "#6CB070", "#9CD48C", seed=11)
    c.botanical_tree(722, gy, 122, 32, 23, "#2A563C", "#468254", "#76B874", "#A4DA92", seed=23)
    # Ornate hillside globe lamp posts casting Blue-Hour pools over the cobblestones
    for lx in (238, 492, 734):
        c.rect("near_street", lx - 1.7, 162, 3.4, gy - 160, "#243036")
        c.rect("near_street", lx - 4.8, 160, 9.6, 2.4, "#243036")
        c.ellipse("near_street", lx, 155, 3.8, 4.2, "#FFF4CE")
        c.ellipse("lit_night", lx, 155, 4.4, 4.8, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 155, 16, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 7, 160), (lx + 7, 160), (lx + 28, gy + 24), (lx - 28, gy + 24)], "#FFD888", a=0.14)


def build_santa_teresa() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "br/rio/santa_teresa",
        "Santa Teresa",
        "Arcos da Lapa · Yellow Bondinho · Bougainvillea Casarão · Hillside Boteco",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_hills_and_arcos_da_lapa(c)
    _draw_casarao_left(c)
    _draw_boteco_right_and_cobbles(c)
    return c.to_scene_dict()
