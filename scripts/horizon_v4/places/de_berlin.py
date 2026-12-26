"""#094 Berlin, Germany — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Brandenburger Tor & Fernsehturm (shard-03):
  - Electric Berlin peach-rose-indigo twilight over the Spree River, cirrus
    streaks, crescent moon, drifting swifts & 32 Blue Hour stars
  - DUAL HERO LANDMARKS:
      1) Monumental sandstone BRANDENBURG GATE (Brandenburger Tor) with six
         Doric columns, frieze entablature & silhouetted Quadriga chariot!
      2) Towering ALEXANDERPLATZ TV TOWER (Fernsehturm) piercing the dusk
         sky with its faceted gleaming silver sphere & aviation beacon!
  - Background viaduct: Iconic mustard-yellow Berlin U-Bahn train gliding
    along a dark-brick Spree bridge above 290 shimmering water glints!
  - Left architecture: Classic butter-cream Berlin ALTBAU corner building
    with tall Kastenfenster windows, wrought-iron balconies & Bäckerei
  - Right architecture: Warm industrial brick Berlin Gallery & Vinyl Shop
    with geometric mural frieze, glowing pendants & scalloped awning
  - Foreground: Sculpted Tiergarten linden trees, classic Berlin gas lamps
    & wide grey granite Bürgersteig flagstone promenade!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_berlin_icons_and_spree(c: PlaceSceneCanvas) -> None:
    wl, gy = 186.0, c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, wl + 4, grad=lin_grad(0, 0, 0, wl + 4, "#1E2A60", "#FFA472", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 134, grad=lin_grad(0, 56, 0, wl + 4, "#D66464", "#FFE2A2", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 128, 224, 114, grad=rad_grad(480, 128, 224, "#FFF6D4", "#EC7A56", 0.56, 0.0))
    c.cirrus_streak(244, 22, 186, 3.0, "#FFE6CC", 0.28)
    c.cirrus_streak(714, 22, 200, 3.2, "#F6C2D4", 0.28)
    c.cumulus_bank(330, 44, 142, 13, "#685E94", "#D08094", "#FFE0B6", a=0.38, seed=13)
    c.cumulus_bank(686, 40, 156, 14, "#5C568E", "#C27E92", "#FAD4AE", a=0.36, seed=31)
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

    # Distant Berlin Mitte skyline silhouette (soft indigo-slate blocks)
    for bx_s, bw_s, bh_s in [(236, 42, 48), (284, 34, 62), (324, 38, 42), (566, 46, 56), (620, 38, 44), (664, 52, 68)]:
        c.rect("far_horizon", bx_s, wl - bh_s, bw_s, bh_s + 2, "#4B566E", a=0.82)
        for wy_s in range(int(wl - bh_s) + 8, int(wl) - 8, 12):
            for wx_s in range(bx_s + 6, bx_s + bw_s - 8, 10):
                if (wx_s + wy_s) % 3 == 0:
                    c.rect("lit_night", wx_s, wy_s, 3.2, 4.0, "#FFE49E", a=0.58)

    # HERO ICON #1: Towering BERLINER FERNSEHTURM (TV Tower, x=608)!
    tx_tv = 608.0
    c.poly("mid_landmark", [(tx_tv - 8.5, wl), (tx_tv - 2.6, 58), (tx_tv + 2.6, 58), (tx_tv + 8.5, wl)], grad=lin_grad(tx_tv - 8, 58, tx_tv + 8, wl, "#B8C0CC", "#767E8C"))
    c.ellipse("mid_landmark", tx_tv, 66, 17.5, 17.5, grad=rad_grad(tx_tv - 5, 61, 20, "#F4F6FA", "#687282"))
    # Signature crosshatched metallic glint facets on the TV tower sphere
    for dy_f in (-8, -2, 4, 10):
        c.wave_glint("mid_landmark", tx_tv, 66 + dy_f, 26 - abs(dy_f) * 1.1, 1.0, "#E4ECF4", 0.44)
    c.rect("mid_landmark", tx_tv - 1.3, 18, 2.6, 32, "#C83430")
    c.rect("mid_landmark", tx_tv - 1.1, 26, 2.2, 7, "#FAF6EE")
    c.ellipse("lit_night", tx_tv, 18, 2.4, 2.4, "#FF524A", a=0.96)
    c.glow_halo(tx_tv, 18, 10, "#FF645A", "#D83834", 0.42)

    # HERO ICON #2: Monumental sandstone BRANDENBURG GATE (Brandenburger Tor, x=346..534)!
    gx0, gw = 346.0, 188.0
    top_y = 112.0
    # Attic roof & frieze entablature
    c.rect("mid_landmark", gx0 - 6, top_y, gw + 12, 14, grad=lin_grad(gx0, top_y, gx0 + gw, top_y, "#E6D3B0", "#C0AC88"))
    c.rect("mid_landmark", gx0 - 9, top_y - 3.5, gw + 18, 4.5, "#F2E4C8")
    c.rect("mid_landmark", gx0 + 28, top_y - 11, gw - 56, 8.5, "#D6C29E")
    # Silhouetted bronze QUADRIGA chariot & goddess crowning the gate!
    cx_q = gx0 + gw * 0.5
    c.rect("mid_landmark", cx_q - 24, top_y - 16, 48, 5.2, "#384B46")
    for hx_q in (-18, -7, 4, 15):
        c.ellipse("mid_landmark", cx_q + hx_q, top_y - 21, 3.8, 5.4, "#384B46")
    c.rect("mid_landmark", cx_q - 2.0, top_y - 32, 4.0, 16, "#2E403C")
    c.ellipse("mid_landmark", cx_q, top_y - 34, 3.2, 3.2, "#2E403C")
    # Six fluted Doric columns + shadowed flanking pavilions
    for ci in range(6):
        col_x = gx0 + 8 + ci * 32.0
        c.rect("mid_landmark", col_x, top_y + 14, 12, wl - (top_y + 14), grad=lin_grad(col_x, top_y + 14, col_x + 12, top_y + 14, "#EFE0C2", "#B8A27E"))
        c.rect("mid_landmark", col_x - 2, top_y + 14, 16, 4.0, "#F6EBD4")
        c.ellipse("lit_night", col_x + 6, top_y + 30, 1.8, 2.0, "#FFE498", a=0.72)
    for fi in range(74):
        c.rect("mid_landmark", gx0 + 2 + ((fi * 29) % 184), top_y + 2 + ((fi * 7) % 10), 4.0, 1.5, "#FFF9EE" if fi % 2 else "#8C7858", a=0.32)

    # Dark brick Spree bridge viaduct & yellow Berlin U-BAHN train gliding across!
    vy = 172.0
    c.rect("mid_landmark", 218, vy, 530, 16, "#7A4234")
    for ai in range(7):
        ax = 232 + ai * 74
        c.path("mid_landmark", f"M{ax},{wl + 2}L{ax},{vy + 11}Q{ax + 24},{vy + 2},{ax + 48},{vy + 11}L{ax + 48},{wl + 2}Z", "#1B465E")
    for ci, tx_u in enumerate([358, 420, 482]):
        c.rect("mid_landmark", tx_u, vy - 11.5, 56, 11.5, "#E8B638", rx=1.8)
        c.rect("mid_landmark", tx_u - 1, vy - 12.8, 58, 2.0, "#FAF4E4")
        for wx_u in (tx_u + 6, tx_u + 23, tx_u + 40):
            c.rect("mid_landmark", wx_u, vy - 9.2, 11, 5.2, "#243440", rx=0.8)
            c.rect("lit_night", wx_u + 1.0, vy - 8.6, 9.0, 4.0, "#FFF0B8", a=0.92)

    # Shimmering dark-teal Spree River (290 wave glints!)
    c.rect("mid_water", 218, wl, 530, gy - wl, grad=lin_grad(218, wl, 218, gy, "#1B5F7A", "#10394E"))
    for i in range(14):
        c.wave_glint("mid_water", 480 + ((i * 7) % 15) - 7, wl + 4 + i * 3.0, 134 - i * 5.8, 1.7, "#FFE2AC", 0.44 - i * 0.025)
    for i in range(290):
        c.wave_glint("mid_water", 224 + ((i * 79) % 514), wl + 2 + ((i * 15) % 42), 7 + (i % 4) * 5, 0.95, "#9ADAE8", 0.26 + (i % 3) * 0.06)


def _draw_altbau_and_gallery(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Left: Butter-Cream Berlin ALTBAU Corner Building & Bäckerei (x=8..236)
    bx, bw, btop = 8.0, 228.0, 82.0
    c.poly("mid_architecture", [(bx - 4, btop), (bx + 14, btop - 22), (bx + bw - 14, btop - 22), (bx + bw + 4, btop)], "#4E5662")
    c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, "#F4E6C8", "#D6C4A2"))
    for fi in range(74):
        c.rect("mid_architecture", bx + 4 + ((fi * 29) % 218), btop + 6 + ((fi * 17) % 134), 3.6, 1.3, "#FFF9EE" if fi % 2 else "#9C8A6E", a=0.25)
    c.cornice_dentils("mid_architecture", bx - 2, btop - 3, bw + 4, 6.0, "#EFE4CE", "#FFFBF2", "#8E7C60")
    for wx in (bx + 24, bx + 96, bx + 168):
        c.rect("mid_architecture", wx - 3, btop + 14, 42, 4.0, "#EFE4CE")
        c.rect("mid_architecture", wx, btop + 18, 36, 36, "#FAF4E6")
        c.rect("mid_architecture", wx + 2.2, btop + 20.5, 31.6, 31, "#243440")
        c.rect("mid_architecture", wx + 17.5, btop + 20, 1.0, 32, "#465862", a=0.72)
        c.rect("lit_night", wx + 2.8, btop + 21, 30.4, 30, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 17.5, btop + 20.5, 1.0, 31, "#362820", a=0.88)
        c.rect("mid_architecture", wx - 2, btop + 46, 40, 2.2, "#2C3034")
        for bi in range(6):
            c.rect("mid_architecture", wx + 2 + bi * 6.4, btop + 46, 1.2, 8.5, "#2C3034")
    c.rect("mid_architecture", bx + 12, gy - 54, bw - 24, 54, "#241D1B")
    for layer_name in ("mid_architecture", "lit_night"):
        c.rect(layer_name, bx + 14, gy - 52, bw - 28, 38, "#6A4E38" if layer_name == "mid_architecture" else "#FFD888", a=0.82)
        for bi in range(5):
            c.ellipse(layer_name, bx + 32 + bi * 16, gy - 22, 5.4, 4.0, "#C88E46" if bi % 2 else "#E0AE58")
        c.rect(layer_name, bx + 150, gy - 48, 28, 34, "#2F6652")
        c.rect(layer_name, bx + 154, gy - 44, 20, 20, "#FFE8A8", a=0.86)
        c.rect(layer_name, bx + 14, gy - 14, bw - 28, 14, "#2F6652" if layer_name == "mid_architecture" else "#204638")
    for lp_x in (bx + 44, bx + 84, bx + 124):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.5, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", bx + 6, gy - 68, bw - 12, 15, 10, "#2F6652", "#FAF4E4", "#182E26")

    # 2. Right: Warm Industrial Brick Berlin Gallery & Vinyl Shop (x=728..952)
    px, pw, ptop = 728.0, 224.0, 86.0
    c.rect("mid_architecture", px, ptop, pw, gy - ptop, grad=lin_grad(px, ptop, px + pw, ptop, "#A85644", "#824034"))
    for fi in range(88):
        c.rect("mid_architecture", px + 4 + ((fi * 29) % 214), ptop + 6 + ((fi * 17) % 132), 5.6, 2.2, "#C4705C" if fi % 2 else "#6A3026", a=0.32)
    c.cornice_dentils("mid_architecture", px - 2, ptop - 3, pw + 4, 6.0, "#383B44", "#585E6A", "#22242A")
    # Berlin geometric color accent band under cornice
    for mi, mcol in enumerate(["#E8B638", "#2A8FA8", "#E05A4E", "#4A9E74", "#E8B638", "#2A8FA8"]):
        c.rect("mid_architecture", px + 14 + mi * 33, ptop + 8, 28, 7.5, mcol)
    for wx in (px + 24, px + 94, px + 164):
        c.rect("mid_architecture", wx, ptop + 22, 36, 34, "#2C3036")
        c.rect("mid_architecture", wx + 2.2, ptop + 24.5, 31.6, 29, "#243440")
        c.rect("mid_architecture", wx + 17.5, ptop + 24, 1.0, 30, "#465862", a=0.72)
        c.rect("lit_night", wx + 2.8, ptop + 25, 30.4, 28, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 17.5, ptop + 24.5, 1.0, 29, "#362820", a=0.88)
    c.rect("mid_architecture", px + 12, gy - 54, pw - 24, 54, "#241D1B")
    for layer_name in ("mid_architecture", "lit_night"):
        c.rect(layer_name, px + 14, gy - 52, pw - 28, 38, "#6A4E38" if layer_name == "mid_architecture" else "#FFD888", a=0.82)
        for vi, vcol in enumerate(["#2A8FA8", "#E8B638", "#E05A4E", "#383B44"]):
            c.rect(layer_name, px + 26 + vi * 20, gy - 32, 13, 13, vcol, rx=1.0)
        c.rect(layer_name, px + 150, gy - 48, 28, 34, "#2C3036")
        c.rect(layer_name, px + 154, gy - 44, 20, 20, "#FFE8A8", a=0.86)
        c.rect(layer_name, px + 14, gy - 14, pw - 28, 14, "#383B44" if layer_name == "mid_architecture" else "#262830")
    for lp_x in (px + 44, px + 84, px + 124):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.5, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 42.5, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 42.5, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", px + 6, gy - 68, pw - 12, 15, 10, "#383B44", "#E8B638", "#181A20")


def _draw_burgersteig_and_lamps(c: PlaceSceneCanvas) -> None:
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
    c.botanical_tree(254, gy, 120, 30, 22, "#28563C", "#428252", "#70B472", "#A6DA94", seed=17)
    c.botanical_tree(708, gy, 118, 29, 21, "#7C6422", "#B08D34", "#DCB84E", "#F8DE82", seed=29)
    for lx in (238, 384, 578, 722):
        c.rect("near_street", lx - 1.7, 162, 3.4, gy - 160, "#243036")
        c.rect("near_street", lx - 4.8, 160, 9.6, 2.4, "#243036")
        c.ellipse("near_street", lx, 155, 3.8, 4.2, "#FFF4CE")
        c.ellipse("lit_night", lx, 155, 4.4, 4.8, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 155, 16, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 7, 160), (lx + 7, 160), (lx + 28, gy + 24), (lx - 28, gy + 24)], "#FFD888", a=0.14)


def build_berlin() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "de/berlin",
        "Berlin",
        "Brandenburg Gate · Fernsehturm · U-Bahn · Altbau & Gallery",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_berlin_icons_and_spree(c)
    _draw_altbau_and_gallery(c)
    _draw_burgersteig_and_lamps(c)
    return c.to_scene_dict()
