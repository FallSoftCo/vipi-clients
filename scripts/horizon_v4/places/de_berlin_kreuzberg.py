"""#095 Kreuzberg, Berlin — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Oberbaumbrücke & Oranienstraße (shard-03):
  - Electric Berlin amber-magenta-indigo dusk over the Spree River, cirrus
    streaks, crescent moon & 32 Blue Hour stars
  - Hero landmark: Iconic twin-spired red-brick neo-Gothic OBERBAUMBRÜCKE
    spanning the shimmering Spree River with pointed arches, crenellated
    pedestrian gallery & the mustard-yellow U1/U3 U-Bahn crossing the deck!
  - Left architecture: Ochre Oranienstraße Altbau corner featuring colorful
    geometric street-art mural frieze & glowing Späti late-night shop
  - Right architecture: Heritage brick Landwehrkanal Turkish bakery & book
    shop displaying golden simit sesame rings, pendants & terracotta awning
  - Foreground: Sculpted emerald & autumn linden trees, classic Berlin gas
    lamps & hand-laid dark granite riverside cobblestones!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_oberbaumbrucke_and_spree(c: PlaceSceneCanvas) -> None:
    wl, gy = 186.0, c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, wl + 4, grad=lin_grad(0, 0, 0, wl + 4, "#202860", "#FF9A6E", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 134, grad=lin_grad(0, 56, 0, wl + 4, "#D65C64", "#FFE0A0", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 128, 224, 114, grad=rad_grad(480, 128, 224, "#FFF6D4", "#EC7658", 0.56, 0.0))
    c.cirrus_streak(244, 22, 186, 3.0, "#FFE6CC", 0.28)
    c.cirrus_streak(714, 22, 200, 3.2, "#F6C2D4", 0.28)
    c.cumulus_bank(330, 44, 142, 13, "#685E94", "#D08094", "#FFE0B6", a=0.38, seed=19)
    c.cumulus_bank(686, 40, 156, 14, "#5C568E", "#C27E92", "#FAD4AE", a=0.36, seed=41)
    mx, my = 876.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}"
        f"Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF6DC",
        a=0.92,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2BE86", 0.28)
    for i in range(32):
        sx = 20 + ((i * 219 + (i % 5) * 41 + 13) % 920)
        sy = 7 + ((i * 39 + (i // 3) * 19 + (i % 7) * 5) % 48)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.82 if i % 2 else 0.48)

    # Subtle distant East Side industrial warehouse silhouette
    for bx_s, bw_s, bh_s in [(226, 48, 42), (682, 54, 48)]:
        c.rect("far_horizon", bx_s, wl - bh_s, bw_s, bh_s + 2, "#4B5268", a=0.80)

    # HERO LANDMARK: Red-brick neo-Gothic double-deck OBERBAUMBRÜCKE (x=218..748)!
    deck_y = 148.0
    # Lower road & river bridge arches
    c.rect("mid_landmark", 218, deck_y + 12, 530, wl - (deck_y + 12) + 2, grad=lin_grad(218, deck_y + 12, 218, wl, "#9C4636", "#743026"))
    for ai in range(7):
        ax = 236 + ai * 74
        c.path("mid_landmark", f"M{ax},{wl + 2}L{ax},{deck_y + 24}Q{ax + 24},{deck_y + 12},{ax + 48},{deck_y + 24}L{ax + 48},{wl + 2}Z", "#1B465E")
    # Iconic upper crenellated pedestrian arcade gallery!
    c.rect("mid_landmark", 218, deck_y, 530, 12.5, "#B45644")
    for gi in range(26):
        gx_a = 228 + gi * 20
        c.rect("mid_landmark", gx_a, deck_y + 2.5, 11, 7.5, "#262832")
        c.rect("lit_night", gx_a + 1.5, deck_y + 3.5, 8.0, 5.5, "#FFE498", a=0.68)
    # Yellow Berlin U1/U3 U-Bahn elevated train gliding across the bridge deck!
    for tx_u in (398, 456, 514):
        c.rect("mid_landmark", tx_u, deck_y - 11.5, 52, 11.5, "#E8B638", rx=1.8)
        c.rect("mid_landmark", tx_u - 1, deck_y - 12.8, 54, 2.0, "#FAF4E4")
        for wx_u in (tx_u + 5, tx_u + 21, tx_u + 37):
            c.rect("mid_landmark", wx_u, deck_y - 9.2, 10, 5.2, "#243440", rx=0.8)
            c.rect("lit_night", wx_u + 1.0, deck_y - 8.6, 8.0, 4.0, "#FFF0B8", a=0.92)
    # Iconic TWIN NEO-GOTHIC RED-BRICK SPIRE TURRETS (x=344 & x=578)!
    for tx_t in (344.0, 578.0):
        c.rect("mid_landmark", tx_t, 92, 34, wl - 90, grad=lin_grad(tx_t, 92, tx_t + 34, 92, "#B0503E", "#7C3428"))
        # Steep octagonal slate spire + stepped neo-Gothic corner pinnacles!
        c.poly("mid_landmark", [(tx_t + 1, 92), (tx_t + 17, 44), (tx_t + 33, 92)], "#3C4652")
        for dx_p in (tx_t - 1, tx_t + 29):
            c.rect("mid_landmark", dx_p, 82, 6, 14, "#A64A3A")
            c.poly("mid_landmark", [(dx_p - 1, 82), (dx_p + 3, 66), (dx_p + 7, 82)], "#4A5462")
        c.rect("mid_landmark", tx_t + 16, 34, 2.0, 12, "#E8BA54")
        # Glowing Gothic lancet windows & brick course flecks
        c.path("mid_landmark", f"M{tx_t + 11},{126}L{tx_t + 11},{108}Q{tx_t + 17},{100},{tx_t + 23},{108}L{tx_t + 23},{126}Z", "#262832")
        c.path("lit_night", f"M{tx_t + 12.5},{124}L{tx_t + 12.5},{109}Q{tx_t + 17},{103},{tx_t + 21.5},{109}L{tx_t + 21.5},{124}Z", "#FFE6A2", a=0.84)
        for bi in range(18):
            c.rect("mid_landmark", tx_t + 3 + ((bi * 11) % 24), 98 + ((bi * 13) % 72), 4.8, 1.8, "#C86A56" if bi % 2 else "#5E261E", a=0.38)
    for fi in range(74):
        c.rect("mid_landmark", 224 + ((fi * 31) % 518), deck_y + 15 + ((fi * 7) % 16), 5.2, 2.0, "#C66A56" if fi % 2 else "#5E281E", a=0.36)

    # Shimmering dark-teal Spree River (300 wave glints!)
    c.rect("mid_water", 218, wl, 530, gy - wl, grad=lin_grad(218, wl, 218, gy, "#1B5F7A", "#10394E"))
    for i in range(14):
        c.wave_glint("mid_water", 480 + ((i * 7) % 15) - 7, wl + 4 + i * 3.0, 134 - i * 5.8, 1.7, "#FFE2AC", 0.44 - i * 0.025)
    for i in range(300):
        c.wave_glint("mid_water", 224 + ((i * 79) % 514), wl + 2 + ((i * 15) % 42), 7 + (i % 4) * 5, 0.95, "#9ADAE8", 0.26 + (i % 3) * 0.06)


def _draw_spati_and_bakery(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Left: Muraled Oranienstraße Altbau & Glowing SPÄTI Late-Night Shop (x=8..236)
    bx, bw, btop = 8.0, 228.0, 82.0
    c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, "#DFBC7A", "#BA9858"))
    for fi in range(74):
        c.rect("mid_architecture", bx + 4 + ((fi * 29) % 218), btop + 6 + ((fi * 17) % 134), 3.6, 1.3, "#F8E4B2" if fi % 2 else "#846632", a=0.25)
    c.cornice_dentils("mid_architecture", bx - 2, btop - 3, bw + 4, 6.0, "#EFE4CE", "#FFFBF2", "#7E663A")
    # Colorful Kreuzberg geometric street-art mural frieze!
    for mi, mcol in enumerate(["#E05A4E", "#2A8FA8", "#EAB238", "#D8587A", "#3A9462", "#6A4C94"]):
        c.rect("mid_architecture", bx + 12 + mi * 34, btop + 8, 30, 8.5, mcol, rx=1.0)
    for wx in (bx + 24, bx + 96, bx + 168):
        c.rect("mid_architecture", wx, btop + 22, 36, 34, "#FAF4E6")
        c.rect("mid_architecture", wx + 2.2, btop + 24.5, 31.6, 29, "#243440")
        c.rect("mid_architecture", wx + 17.5, btop + 24, 1.0, 30, "#465862", a=0.72)
        c.rect("lit_night", wx + 2.8, btop + 25, 30.4, 28, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 17.5, btop + 24.5, 1.0, 29, "#362820", a=0.88)
    # Recessed Späti late-night shop with glowing bottle shelves!
    c.rect("mid_architecture", bx + 12, gy - 54, bw - 24, 54, "#241D1B")
    for layer_name in ("mid_architecture", "lit_night"):
        c.rect(layer_name, bx + 14, gy - 52, bw - 28, 38, "#6A4E38" if layer_name == "mid_architecture" else "#FFD888", a=0.82)
        for bi, bcol in enumerate(["#3A9462", "#E8B03C", "#2A8FA8", "#E05A4E", "#FAF0DC", "#6A4C94"]):
            c.rect(layer_name, bx + 24 + bi * 14, gy - 32, 8.5, 14, bcol, rx=1.2)
        c.rect(layer_name, bx + 150, gy - 48, 28, 34, "#2F6652")
        c.rect(layer_name, bx + 154, gy - 44, 20, 20, "#FFE8A8", a=0.86)
        c.rect(layer_name, bx + 14, gy - 14, bw - 28, 14, "#2A5888" if layer_name == "mid_architecture" else "#1E4266")
    for lp_x in (bx + 44, bx + 84, bx + 124):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.5, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", bx + 6, gy - 68, bw - 12, 15, 10, "#2A5888", "#FAF4E4", "#182D42")

    # 2. Right: Heritage Brick Landwehrkanal Turkish Bakery & Bookshop (x=728..952)
    px, pw, ptop = 728.0, 224.0, 86.0
    c.rect("mid_architecture", px, ptop, pw, gy - ptop, grad=lin_grad(px, ptop, px + pw, ptop, "#A45444", "#7C3E32"))
    for fi in range(88):
        c.rect("mid_architecture", px + 4 + ((fi * 29) % 214), ptop + 6 + ((fi * 17) % 132), 5.6, 2.2, "#C26E5C" if fi % 2 else "#642E24", a=0.32)
    c.cornice_dentils("mid_architecture", px - 2, ptop - 3, pw + 4, 6.0, "#EFE4CE", "#FFFBF2", "#6A362C")
    for wx in (px + 24, px + 94, px + 164):
        c.rect("mid_architecture", wx, ptop + 18, 36, 36, "#FAF4E6")
        c.rect("mid_architecture", wx + 2.2, ptop + 20.5, 31.6, 31, "#243440")
        c.rect("mid_architecture", wx + 17.5, ptop + 20, 1.0, 32, "#465862", a=0.72)
        c.rect("lit_night", wx + 2.8, ptop + 21, 30.4, 30, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 17.5, ptop + 20.5, 1.0, 31, "#362820", a=0.88)
    c.rect("mid_architecture", px + 12, gy - 54, pw - 24, 54, "#241D1B")
    for layer_name in ("mid_architecture", "lit_night"):
        c.rect(layer_name, px + 14, gy - 52, pw - 28, 38, "#6A4E38" if layer_name == "mid_architecture" else "#FFD888", a=0.82)
        # Golden ring-shaped Turkish simit sesame breads!
        for si in range(5):
            sx_r = px + 32 + si * 18
            c.ellipse(layer_name, sx_r, gy - 23, 5.4, 5.4, "#D89A46")
            c.ellipse(layer_name, sx_r, gy - 23, 2.2, 2.2, "#5A4230" if layer_name == "mid_architecture" else "#FFD888")
        c.rect(layer_name, px + 150, gy - 48, 28, 34, "#8E2834")
        c.rect(layer_name, px + 154, gy - 44, 20, 20, "#FFE8A8", a=0.86)
        c.rect(layer_name, px + 14, gy - 14, pw - 28, 14, "#8E2834" if layer_name == "mid_architecture" else "#621A22")
    for lp_x in (px + 44, px + 84, px + 124):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.5, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", px + 6, gy - 68, pw - 12, 15, 10, "#C84B3E", "#FAF4E4", "#321614")


def _draw_kreuzberg_cobbles_and_lamps(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#9E9B96", "#6D6A66"))
    stone_cols = ["#B2AFA9", "#94918C", "#C0BCB6", "#827F7A"]
    for row in range(6):
        ry = gy + 3 + row * 14
        rw_base = 24 + row * 5
        off = (row % 2) * (rw_base * 0.50)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 8) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.6, stone_cols[idx % len(stone_cols)], rx=2.0, a=0.82)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.8, "#EAE6DF", a=0.26)
            x_cur += w
            idx += 1
    for i in range(440):
        fx = 4 + ((i * 67 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#EFECE6" if i % 2 else "#464440", a=0.22)
    c.botanical_tree(254, gy, 120, 30, 22, "#28563C", "#428252", "#70B472", "#A6DA94", seed=13)
    c.botanical_tree(708, gy, 118, 29, 21, "#7C6422", "#B08D34", "#DCB84E", "#F8DE82", seed=23)
    for lx in (238, 384, 578, 722):
        c.rect("near_street", lx - 1.7, 162, 3.4, gy - 160, "#243036")
        c.rect("near_street", lx - 4.8, 160, 9.6, 2.4, "#243036")
        c.ellipse("near_street", lx, 155, 3.8, 4.2, "#FFF4CE")
        c.ellipse("lit_night", lx, 155, 4.4, 4.8, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 155, 16, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 7, 160), (lx + 7, 160), (lx + 28, gy + 24), (lx - 28, gy + 24)], "#FFD888", a=0.14)


def build_kreuzberg() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "de/berlin/kreuzberg",
        "Kreuzberg",
        "Oberbaumbrücke · U1 U-Bahn · Oranienstraße Späti · Turkish Bakery",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_oberbaumbrucke_and_spree(c)
    _draw_spati_and_bakery(c)
    _draw_kreuzberg_cobbles_and_lamps(c)
    return c.to_scene_dict()
