"""#093 Prague, Czechia — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Charles Bridge, Prague Castle & Orloj (shard-03):
  - Luminous Bohemian amber-rose-indigo twilight over the Vltava River,
    cirrus bands, crescent moon, drifting gulls & 32 Blue Hour stars
  - Hero landmark: Towering hilltop PRAGUE CASTLE & twin Gothic spires of
    ST. VITUS CATHEDRAL silhouetted behind the arched sandstone CHARLES
    BRIDGE (Karlův most) and its steep-spired Old Town Bridge Tower!
  - Left architecture: Pastel coral & butter-cream Malá Strana baroque
    townhouse with curved scroll gable, red clay tiles, glowing marionette
    & crystal vitrine plus crimson scalloped awning
  - Right architecture: Ochre-and-mint Old Town corner house with golden
    astronomical clock dial (Orloj homage), glowing trdelník bakery bay
    & brass hanging pendants
  - Foreground: Hand-laid Prague kočičí hlavy granite cobbles, sculpted
    linden trees & historic riverfront gas lanterns!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_castle_bridge_and_vltava(c: PlaceSceneCanvas) -> None:
    wl, gy = 184.0, c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, wl + 4, grad=lin_grad(0, 0, 0, wl + 4, "#202A62", "#FFA46E", 0.0, 0.96))
    c.rect("sky_haze", 0, 58, PLACE_VB_W, 130, grad=lin_grad(0, 58, 0, wl + 4, "#D66460", "#FFE2A2", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 128, 224, 114, grad=rad_grad(480, 128, 224, "#FFF6D4", "#EC7A56", 0.56, 0.0))
    c.cirrus_streak(244, 22, 186, 3.0, "#FFE6CC", 0.28)
    c.cirrus_streak(714, 22, 200, 3.2, "#F6C2D4", 0.28)
    c.cumulus_bank(330, 44, 142, 13, "#685E94", "#D08094", "#FFE0B6", a=0.38, seed=11)
    c.cumulus_bank(686, 40, 156, 14, "#5C568E", "#C27E92", "#FAD4AE", a=0.36, seed=29)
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

    # Hilltop Hradčany green Petřín ridge + PRAŽSKÝ HRAD (Prague Castle) & ST. VITUS CATHEDRAL!
    c.path("far_horizon", f"M216,{wl}Q318,118,456,120Q572,118,746,{wl}Z", "#4D5F5A", a=0.92)
    # Long cream facade of Prague Castle flanking the cathedral
    c.rect("far_horizon", 316, 114, 248, 30, "#E4D8C6")
    c.poly("far_horizon", [(312, 114), (324, 104), (556, 104), (568, 114)], "#9C4A3A")
    for wx_c in range(328, 554, 16):
        c.rect("far_horizon", wx_c, 121, 5.5, 8.0, "#38444E")
        if ((wx_c - 328) // 16) % 2 == 0:
            c.rect("lit_night", wx_c + 1.0, 122, 3.5, 6.0, "#FFE49E", a=0.78)
    # Soaring Gothic twin spires + nave pinnacle of St. Vitus Cathedral!
    c.rect("far_horizon", 392, 82, 74, 34, "#D6CBB8")
    for sx_v, sh_v in [(400, 38), (420, 44), (452, 52)]:
        c.poly("far_horizon", [(sx_v - 7, 84), (sx_v, 84 - sh_v), (sx_v + 7, 84)], "#525866")
    c.rect("far_horizon", 451.2, 24, 1.6, 10, "#E8BA54")
    # Classic Prague terracotta Hradčany roofs climbing the hillside
    for hx, hy, hw in [(248, 128, 22), (274, 134, 24), (576, 126, 26), (608, 132, 22)]:
        c.rect("far_horizon", hx, hy, hw, 24, "#E2CBB2")
        c.poly("far_horizon", [(hx - 2, hy), (hx + hw * 0.5, hy - 8), (hx + hw + 2, hy)], "#B04E38")
    c.cirrus_streak(480, 144, 310, 6.0, "#F8EAE2", 0.22)

    # HERO LANDMARK: Sandstone arched CHARLES BRIDGE (Karlův most, x=218..748) & Old Town Bridge Tower!
    by = 158.0
    c.rect("mid_landmark", 218, by, 530, wl - by + 2, grad=lin_grad(218, by, 218, wl, "#A89886", "#786A5C"))
    for ai in range(6):
        ax = 238 + ai * 84
        c.path("mid_landmark", f"M{ax},{wl + 2}L{ax},{by + 16}Q{ax + 29},{by + 2},{ax + 58},{by + 16}L{ax + 58},{wl + 2}Z", "#1D4E66")
        # Iconic V-shaped triangular icebreakers (piers) + baroque bridge statues!
        px_s = ax - 13
        c.poly("mid_landmark", [(px_s, wl + 2), (px_s - 6, by + 18), (px_s, by + 10), (px_s + 6, by + 18)], "#8E7E6E")
        if 230 < px_s < 730 and ai not in (0, 4):
            c.rect("mid_landmark", px_s - 2.6, by - 14, 5.2, 14, "#4B4644")
            c.ellipse("mid_landmark", px_s, by - 16, 2.4, 2.6, "#3C3836")
    for fi in range(74):
        c.rect("mid_landmark", 224 + ((fi * 29) % 518), by + 3 + ((fi * 7) % 12), 4.6, 2.0, "#CCC0B0" if fi % 2 else "#5E5248", a=0.42)
    # Iconic Gothic Old Town Bridge Tower (Staroměstská mostecká věž, x=598..636)!
    tx_b = 598.0
    c.rect("mid_landmark", tx_b, 98, 38, by - 96, grad=lin_grad(tx_b, 98, tx_b + 38, 98, "#948474", "#6E6054"))
    c.poly("mid_landmark", [(tx_b - 4, 98), (tx_b + 19, 60), (tx_b + 42, 98)], "#3C4652")
    for dx_p in (tx_b + 3, tx_b + 31):
        c.poly("mid_landmark", [(dx_p, 98), (dx_p + 2, 82), (dx_p + 4, 98)], "#4A5462")
    c.path("mid_landmark", f"M{tx_b + 11},{by + 2}L{tx_b + 11},{by - 18}Q{tx_b + 19},{by - 28},{tx_b + 27},{by - 18}L{tx_b + 27},{by + 2}Z", "#262426")
    c.ellipse("lit_night", tx_b + 19, 126, 2.8, 3.0, "#FFE498", a=0.84)
    c.glow_halo(tx_b + 19, 126, 12, "#FFE296", "#E89242", 0.24)

    # Shimmering dark-teal Vltava River + mute white Prague swan!
    c.rect("mid_water", 218, wl, 530, gy - wl, grad=lin_grad(218, wl, 218, gy, "#1B5E7A", "#103A50"))
    for i in range(14):
        c.wave_glint("mid_water", 480 + ((i * 7) % 15) - 7, wl + 4 + i * 3.0, 134 - i * 5.8, 1.7, "#FFE2AC", 0.44 - i * 0.025)
    for i in range(300):
        c.wave_glint("mid_water", 224 + ((i * 79) % 514), wl + 2 + ((i * 15) % 42), 7 + (i % 4) * 5, 0.95, "#9ADAE8", 0.26 + (i % 3) * 0.06)
    c.ellipse("mid_water", 364, wl + 26, 6.5, 3.2, "#FAF6EE")
    c.poly("mid_water", [(369, wl + 25), (371.5, wl + 18), (373.5, wl + 19), (370.5, wl + 26)], "#FAF6EE")


def _draw_mala_strana_and_orloj(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Left: Malá Strana Pastel Coral Baroque Townhouse & Marionette Shop (x=8..236)
    bx, bw, btop = 8.0, 228.0, 86.0
    # Curved Bohemian baroque scroll gable!
    c.path("mid_architecture", f"M{bx + 26},{btop}Q{bx + 54},{btop - 12},{bx + 76},{btop - 32}Q{bx + bw * 0.5},{btop - 48},{bx + bw - 76},{btop - 32}Q{bx + bw - 54},{btop - 12},{bx + bw - 26},{btop}Z", "#E28E76")
    c.ellipse("mid_architecture", bx + bw * 0.5, btop - 18, 9.0, 11.0, "#F6EFE2")
    c.ellipse("lit_night", bx + bw * 0.5, btop - 18, 6.2, 8.0, "#FFE49C", a=0.80)
    c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, "#E89C84", "#C67864"))
    for fi in range(74):
        c.rect("mid_architecture", bx + 4 + ((fi * 29) % 218), btop + 6 + ((fi * 17) % 134), 3.6, 1.3, "#FCD4C6" if fi % 2 else "#8E4E3E", a=0.25)
    c.cornice_dentils("mid_architecture", bx - 2, btop - 3, bw + 4, 6.0, "#F6EDE0", "#FFF9EE", "#945242")
    for wx in (bx + 24, bx + 96, bx + 168):
        c.rect("mid_architecture", wx - 3, btop + 14, 42, 4.0, "#F6EDE0")
        c.rect("mid_architecture", wx, btop + 18, 36, 34, "#FAF4E6")
        c.rect("mid_architecture", wx + 2.2, btop + 20.5, 31.6, 29, "#243440")
        c.rect("mid_architecture", wx + 17.5, btop + 20, 1.0, 30, "#465862", a=0.72)
        c.rect("lit_night", wx + 2.8, btop + 21, 30.4, 28, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 17.5, btop + 20.5, 1.0, 29, "#362820", a=0.88)
    # Recessed Marionette & Czech Crystal Vitrine
    c.rect("mid_architecture", bx + 12, gy - 54, bw - 24, 54, "#241D1B")
    for layer_name in ("mid_architecture", "lit_night"):
        c.rect(layer_name, bx + 14, gy - 52, bw - 28, 38, "#6A4E38" if layer_name == "mid_architecture" else "#FFD888", a=0.82)
        for mi, mcol in enumerate(["#D84E4E", "#2A8FA8", "#E8B03C", "#6E4C94"]):
            c.ellipse(layer_name, bx + 32 + mi * 20, gy - 26, 4.2, 6.2, mcol)
            c.ellipse(layer_name, bx + 32 + mi * 20, gy - 34, 3.0, 3.0, "#F6DEC2")
        c.path(layer_name, f"M{bx + 150},{gy - 14}L{bx + 150},{gy - 44}Q{bx + 166},{gy - 53},{bx + 182},{gy - 44}L{bx + 182},{gy - 14}Z", "#8E2834")
        c.path(layer_name, f"M{bx + 154},{gy - 18}L{bx + 154},{gy - 40}Q{bx + 166},{gy - 47},{bx + 178},{gy - 40}L{bx + 178},{gy - 18}Z", "#FFE8A8", a=0.86)
        c.rect(layer_name, bx + 14, gy - 14, bw - 28, 14, "#6E2832" if layer_name == "mid_architecture" else "#4C1A22")
    for lp_x in (bx + 44, bx + 84, bx + 124):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.5, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", bx + 6, gy - 68, bw - 12, 15, 10, "#8E2834", "#FAF4E4", "#321016")

    # 2. Right: Old Town Ochre House w/ Golden Astronomical Clock (Orloj homage!) (x=728..952)
    px, pw, ptop = 728.0, 224.0, 86.0
    c.poly("mid_architecture", [(px - 4, ptop), (px + 14, ptop - 24), (px + pw - 14, ptop - 24), (px + pw + 4, ptop)], "#46505C")
    c.rect("mid_architecture", px, ptop, pw, gy - ptop, grad=lin_grad(px, ptop, px + pw, ptop, "#DFBC76", "#BE9A56"))
    for fi in range(74):
        c.rect("mid_architecture", px + 4 + ((fi * 29) % 214), ptop + 6 + ((fi * 17) % 132), 3.6, 1.3, "#F8E4AE" if fi % 2 else "#8A6A34", a=0.25)
    c.cornice_dentils("mid_architecture", px - 2, ptop - 3, pw + 4, 6.0, "#F6EFE0", "#FFF9EE", "#7A5E30")
    # Centerpiece ORLOJ Astronomical Clock Dial!
    ox, oy = px + pw * 0.5, ptop + 36
    c.rect("mid_architecture", ox - 20, oy - 22, 40, 44, "#2F4A6E", rx=3.0)
    c.ellipse("mid_architecture", ox, oy, 15.5, 15.5, "#1E2E4A")
    c.ellipse("mid_architecture", ox, oy, 13.0, 13.0, "#E8BA46")
    c.ellipse("mid_architecture", ox, oy, 9.6, 9.6, "#2A5888")
    c.ellipse("lit_night", ox, oy, 12.2, 12.2, "#FFE498", a=0.72)
    c.rect("mid_architecture", ox - 0.8, oy - 9.0, 1.6, 9.6, "#38241C")
    c.rect("mid_architecture", ox, oy - 0.8, 7.6, 1.6, "#38241C")
    c.rect("lit_night", ox - 0.8, oy - 9.0, 1.6, 9.6, "#38241C", a=0.92)
    c.rect("lit_night", ox, oy - 0.8, 7.6, 1.6, "#38241C", a=0.92)
    for wx in (px + 20, px + 168):
        c.rect("mid_architecture", wx, ptop + 18, 36, 36, "#F6F0E4")
        c.rect("mid_architecture", wx + 2.2, ptop + 20.5, 31.6, 31, "#243440")
        c.rect("mid_architecture", wx + 17.5, ptop + 20, 1.0, 32, "#465862", a=0.72)
        c.rect("lit_night", wx + 2.8, ptop + 21, 30.4, 30, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 17.5, ptop + 20.5, 1.0, 31, "#362820", a=0.88)
    # Recessed Trdelník Bakery bay
    c.rect("mid_architecture", px + 12, gy - 54, pw - 24, 54, "#241D1B")
    for layer_name in ("mid_architecture", "lit_night"):
        c.rect(layer_name, px + 14, gy - 52, pw - 28, 38, "#6A4E38" if layer_name == "mid_architecture" else "#FFD888", a=0.82)
        for bi in range(5):
            c.rect(layer_name, px + 26 + bi * 16, gy - 29, 10, 13, "#C88A42" if bi % 2 else "#E2AE56", rx=2.6)
        c.rect(layer_name, px + 150, gy - 48, 28, 34, "#2F6652")
        c.rect(layer_name, px + 154, gy - 44, 20, 20, "#FFE8A8", a=0.86)
        c.rect(layer_name, px + 14, gy - 14, pw - 28, 14, "#2F6652" if layer_name == "mid_architecture" else "#204638")
    for lp_x in (px + 44, px + 84, px + 124):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.5, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", px + 6, gy - 68, pw - 12, 15, 10, "#2F6652", "#FAF4E4", "#182E26")


def _draw_prague_cobbles_and_lamps(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#9E978F", "#6D6760"))
    stone_cols = ["#B2ABA2", "#948E86", "#C0B8AE", "#827C75"]
    for row in range(6):
        ry = gy + 3 + row * 14
        rw_base = 22 + row * 4
        off = (row % 2) * (rw_base * 0.50)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 8) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.6, stone_cols[idx % len(stone_cols)], rx=2.2, a=0.82)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.8, "#E8E0D6", a=0.28)
            x_cur += w
            idx += 1
    for i in range(440):
        fx = 4 + ((i * 67 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#EFE7DC" if i % 2 else "#46423C", a=0.22)
    c.botanical_tree(254, gy, 120, 30, 22, "#7C6422", "#B08D34", "#DCB84E", "#F8DE82", seed=13)
    c.botanical_tree(708, gy, 118, 29, 21, "#2F5842", "#4B805E", "#78AE7C", "#ACD6A0", seed=27)
    for lx in (238, 384, 578, 722):
        c.rect("near_street", lx - 1.7, 162, 3.4, gy - 160, "#243036")
        c.rect("near_street", lx - 4.8, 160, 9.6, 2.4, "#243036")
        c.ellipse("near_street", lx, 155, 3.8, 4.2, "#FFF4CE")
        c.ellipse("lit_night", lx, 155, 4.4, 4.8, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 155, 16, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 7, 160), (lx + 7, 160), (lx + 28, gy + 24), (lx - 28, gy + 24)], "#FFD888", a=0.14)


def build_prague() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "cz/prague",
        "Prague",
        "Prague Castle · Charles Bridge · Astronomical Clock · Vltava River",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_castle_bridge_and_vltava(c)
    _draw_mala_strana_and_orloj(c)
    _draw_prague_cobbles_and_lamps(c)
    return c.to_scene_dict()
