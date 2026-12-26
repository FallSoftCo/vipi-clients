"""#075 San Francisco · Outer Sunset — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Ocean Beach, Murphy Windmill & N-Judah (shard-02!):
  - Luminous Pacific coral-apricot-indigo sunset w/ sun shafts, drifting Karl
    the Fog ribbons, crescent moon, soaring gulls & 32 Blue Hour stars
  - Wide PACIFIC OCEAN vista w/ shimmering sunset path, breaking white-foam
    surf rollers (240 wave glints!) & distant Marin coastal headland silhouette
  - HERO Landmark (cx=564): Iconic shingled Dutch MURPHY WINDMILL rising over
    grassy Golden Gate Park dunes (octagonal body, white cap & 4 sweeping
    lattice wooden windmill sails!)
  - Left Row: Iconic pastel SF DOELGER stucco rowhouses (mint, blush-coral &
    sky-blue w/ bay windows & garage doors!) + weathered cedar SURF & COFFEE
    SHACK (standing colorful surfboards, navy scalloped awning & espresso bar!)
  - Right Icons: Vintage orange-and-cream N-JUDAH MUNI STREETCAR on rail tracks
    (re-asserted cleanly on lit_night!) + warm coral corner bakery & dunes!
  - Foreground: Wind-bent Monterey cypress trees, weathered dune fence posts,
    drifting beach sand ripples & hand-laid granite promenade (700 flecks!)
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_pacific_and_windmill(c: PlaceSceneCanvas) -> None:
    wl, gy = 172.0, c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, wl + 4, grad=lin_grad(0, 0, 0, wl + 4, "#2B386C", "#FFA678", 0.0, 0.94))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 116, grad=lin_grad(0, 56, 0, wl, "#E06D68", "#FFE09E", 0.0, 0.36))
    c.ellipse("sky_haze", 436, 138, 178, 112, grad=rad_grad(436, 138, 178, "#FFF6D4", "#F27E58", 0.56, 0.0))
    for sx, sw, tilt, a0 in [(340, 48, -24, 0.08), (436, 90, 0, 0.11), (532, 48, 24, 0.08)]:
        c.poly(
            "sky_haze",
            [(sx - sw * 0.5, wl), (sx + sw * 0.5, wl), (sx + sw * 0.5 + tilt + 36, 0), (sx - sw * 0.5 + tilt - 36, 0)],
            grad=lin_grad(sx, wl, sx + tilt, 0, "#FFE6BA", "#FFE6BA", a0, 0.0),
        )
    c.cirrus_streak(192, 22, 198, 3.2, "#FFE6CC", 0.30)
    c.cirrus_streak(732, 20, 198, 3.2, "#F6C4D4", 0.28)
    c.cumulus_bank(330, 46, 152, 14, "#6A6296", "#D28294", "#FFE0B8", a=0.38, seed=17)
    c.cumulus_bank(742, 40, 158, 14, "#605A8E", "#C47E92", "#FAD4B0", a=0.34, seed=41)
    mx, my = 890.0, 22.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}"
        f"Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF5D8",
        a=0.92,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    for bx, by, s in [(368, 52, 0.70), (392, 44, 0.54), (496, 48, 0.64)]:
        c.path(
            "sky_haze",
            f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.4 * s)}"
            f"Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}"
            f"Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z",
            "#3B2E46",
            a=0.68,
        )
    for i in range(32):
        sx = 22 + ((i * 213 + (i % 5) * 47 + 19) % 916)
        sy = 7 + ((i * 39 + (i // 3) * 19 + (i % 7) * 5) % 48)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.82 if i % 2 else 0.48)

    # Distant Point Reyes / Marin headland hazy bluff + wispy fog ribbons
    c.path("far_horizon", f"M320,{wl}Q392,154,458,162Q520,168,580,{wl}Z", "#6A5C70", a=0.60)
    c.cirrus_streak(448, 128, 224, 6.0, "#F6EFEA", 0.28)

    # Wide shimmering PACIFIC OCEAN + breaking Ocean Beach white-foam surf rollers!
    c.rect("mid_water", 320, wl, 330, gy - wl, grad=lin_grad(320, wl, 320, gy, "#245B7E", "#12324A"))
    for i in range(15):
        c.wave_glint("mid_water", 436 + ((i * 7) % 15) - 7, wl + 5 + i * 3.4, 124 - i * 5.2, 1.8, "#FFE2AE", 0.52 - i * 0.028)
    for i in range(280):
        c.wave_glint("mid_water", 328 + ((i * 79) % 306), wl + 4 + ((i * 17) % 48), 6 + (i % 4) * 5, 1.0, "#A0D4E8", 0.22 + (i % 3) * 0.06)
    # Distant tiny white sailboat on Pacific horizon
    c.poly("mid_water", [(384, wl + 15), (396, wl + 15), (394, wl + 17.5), (386, wl + 17.5)], "#F6F0E4")
    c.poly("mid_water", [(390, wl + 4), (390, wl + 14.5), (396, wl + 14.5)], "#FAF6EE")
    # Layered curling foam surf rollers marching toward sandy beach dunes!
    for wy, wa in [(gy - 22, 0.52), (gy - 13, 0.64), (gy - 5.5, 0.72)]:
        c.path("mid_water", f"M322,{wy}Q392,{wy - 4},462,{wy + 1}Q532,{wy - 3},634,{wy + 1}L634,{wy + 4.5}L322,{wy + 4.5}Z", "#EAF4F6", a=wa)
    # Golden sandy Ocean Beach dune apron + dune grass tufts!
    c.path("mid_landmark", f"M320,{gy}Q416,{gy - 14},508,{gy - 9}Q582,{gy - 24},652,{gy - 14}L652,{gy + 4}L320,{gy + 4}Z", "#D8C094")
    for gx_d in range(340, 640, 18):
        dy = gy - 8 if gx_d < 540 else gy - 14
        for blade in (-3, 0, 3):
            c.beam("mid_landmark", gx_d, dy + 2, gx_d + blade, dy - 7 - (gx_d % 4), 1.0, "#5B7A4E")

    # HERO LANDMARK (cx=564): Iconic shingled Dutch MURPHY WINDMILL over GGP dunes!
    wx, base_y = 564.0, gy - 14.0
    c.poly("mid_landmark", [(wx - 20, base_y), (wx - 11, base_y - 76), (wx + 11, base_y - 76), (wx + 20, base_y)], grad=lin_grad(wx - 20, base_y - 76, wx + 20, base_y - 76, "#7A8C84", "#4E5F5C"))
    for fi in range(38):
        c.rect("mid_landmark", wx - 14 + ((fi * 13) % 27), base_y - 70 + ((fi * 11) % 62), 3.4, 1.3, "#9FB0A8" if fi % 2 else "#384642", a=0.34)
    # White octagonal windmill cap dome + glowing watch window + plank door
    c.path("mid_landmark", f"M{_r(wx - 13)},{_r(base_y - 76)}Q{_r(wx)},{_r(base_y - 96)},{_r(wx + 13)},{_r(base_y - 76)}Z", "#F2ECE0")
    c.rect("mid_landmark", wx - 4.0, base_y - 46, 8.0, 12, "#2C343A", rx=1.2)
    c.rect("lit_night", wx - 3.0, base_y - 45, 6.0, 10, "#FFE4A2", a=0.88)
    c.rect("mid_landmark", wx - 6.0, base_y - 18, 12, 18, "#4A3224", rx=3.5)
    # 4 Sweeping wooden lattice windmill sails rotated dynamically at 38 degrees!
    hub_x, hub_y = wx, base_y - 74.0
    for si in range(4):
        ang = math.radians(38 + si * 90)
        ex = hub_x + math.cos(ang) * 56.0
        ey = hub_y + math.sin(ang) * 56.0
        px_n = -math.sin(ang) * 7.5
        py_n = math.cos(ang) * 7.5
        c.beam("mid_landmark", hub_x, hub_y, ex, ey, 2.2, "#5C3D28")
        c.poly(
            "mid_landmark",
            [(hub_x + math.cos(ang) * 12, hub_y + math.sin(ang) * 12), (ex, ey), (ex + px_n, ey + py_n), (hub_x + math.cos(ang) * 12 + px_n, hub_y + math.sin(ang) * 12 + py_n)],
            "#F4EDE0",
            a=0.86,
        )
        for ri in range(1, 5):
            t = 0.25 + ri * 0.16
            rx0 = hub_x + math.cos(ang) * 56.0 * t
            ry0 = hub_y + math.sin(ang) * 56.0 * t
            c.beam("mid_landmark", rx0, ry0, rx0 + px_n, ry0 + py_n, 0.8, "#8A6242")
    c.ellipse("mid_landmark", hub_x, hub_y, 3.8, 3.8, "#C8A252")


def _draw_doelger_row_and_surf_shack(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Pastel Sunset SF DOELGER STUCCO ROWHOUSES (x=8..198 — mint, blush-coral & sky-blue!)
    row = [
        (8.0, 62.0, 108.0, "#9DC0AE", "#749888"),
        (72.0, 62.0, 100.0, "#E4A49A", "#BA7C74"),
        (136.0, 62.0, 112.0, "#9AB6CC", "#728EA4"),
    ]
    for rx, rw, rtop, lit_c, sh_c in row:
        c.rect("mid_architecture", rx, rtop, rw, gy - rtop, grad=lin_grad(rx, rtop, rx + rw, rtop, lit_c, sh_c))
        for fi in range(30):
            c.rect("mid_architecture", rx + 4 + ((fi * 23) % int(rw - 8)), rtop + 8 + ((fi * 17) % int(gy - rtop - 16)), 3.4, 1.2, "#FFFFFF" if fi % 2 else sh_c, a=0.26)
        # Stepped mid-century Doelger stucco parapet + cream trim!
        c.rect("mid_architecture", rx - 1.5, rtop - 4, rw + 3, 5.2, "#F6F0E4")
        c.rect("mid_architecture", rx + 8, rtop - 9, rw - 16, 5.5, lit_c)
        # Classic Sunset angled bay window + warm interior glow + garage sconces!
        c.rect("mid_architecture", rx + 8, rtop + 16, rw - 16, 36, "#F6F0E4")
        c.rect("mid_architecture", rx + 11, rtop + 19, rw - 22, 30, "#242A30")
        c.rect("lit_night", rx + 12, rtop + 20, rw - 24, 28, "#FFE29C", a=0.82)
        c.rect("lit_night", rx + rw * 0.5 - 0.5, rtop + 19, 1.0, 30, "#362820", a=0.88)
        c.rect("lit_night", rx + 12, rtop + 33.5, rw - 24, 0.9, "#362820", a=0.80)
        for sc_x in (rx + 7, rx + rw - 7):
            c.ellipse("lit_night", sc_x, gy - 36, 1.8, 2.0, "#FFE8A4", a=0.92)
        # Signature recessed ground-floor garage door & front stoop!
        c.rect("mid_architecture", rx + 10, gy - 40, rw - 20, 40, "#EFEAE0")
        for gy_l in range(int(gy) - 34, int(gy) - 4, 7):
            c.rect("mid_architecture", rx + 12, gy_l, rw - 24, 1.0, "#B8B2A4")
        c.rect("mid_architecture", rx + 10, gy - 50, rw - 20, 6.2, "#323A42", rx=1.2)
        c.rect("lit_night", rx + 10, gy - 50, rw - 20, 6.2, "#FFE6A4", a=0.72)

    # 2. Weathered Cedar SURF & COFFEE SHACK (x=204..332)
    sx, sw, stop = 204.0, 128.0, 126.0
    c.rect("mid_architecture", sx, stop, sw, gy - stop, grad=lin_grad(sx, stop, sx + sw, stop, "#A68462", "#7C5E42"))
    for vx in range(int(sx) + 6, int(sx + sw) - 4, 8):
        c.rect("mid_architecture", vx, stop + 4, 1.2, gy - stop - 4, "#5E442E", a=0.38)
    c.poly("mid_architecture", [(sx - 4, stop), (sx + sw * 0.5, stop - 22), (sx + sw + 4, stop)], "#2C4656")
    # Glowing surf-shack espresso bar window + hanging brass pendants!
    c.rect("mid_architecture", sx + 10, gy - 54, sw - 20, 54, "#241E1C")
    c.rect("mid_architecture", sx + 12, gy - 52, sw - 24, 38, "#5A4434", a=0.72)
    c.rect("lit_night", sx + 12, gy - 52, sw - 24, 38, "#FFD888", a=0.82)
    for layer_name in ("mid_architecture", "lit_night"):
        c.rect(layer_name, sx + 28, gy - 34, 22, 14, "#B86F3E", rx=1.4)
        c.ellipse(layer_name, sx + 74, gy - 20, 4.0, 3.0, "#F4ECDC")
    c.rect("mid_architecture", sx + 12, gy - 14, sw - 24, 14, "#2C4656")
    c.rect("lit_night", sx + 12, gy - 14, sw - 24, 14, "#203440", a=0.92)
    for lp_x in (sx + 44, sx + 84):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.0, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 43, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 43, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", sx + 4, gy - 68, sw - 8, 15, 8, "#2C5670", "#F8F0E0", "#182430")
    # 3 Standing colorful surfboards leaning against cedar shack (re-asserted on lit_night!)
    for layer_name in ("near_street", "lit_night"):
        for bi, (bx_s, bcol, stripe) in enumerate([(220, "#E89242", "#F8F0DC"), (231, "#3B8B8C", "#F6E8CC"), (242, "#D85A58", "#F8F0E0")]):
            c.ellipse(layer_name, bx_s, gy - 22 + bi * 1.5, 4.6, 22.0, bcol)
            c.rect(layer_name, bx_s - 0.9, gy - 42 + bi * 1.5, 1.8, 38, stripe)


def _draw_njudah_bakery_and_promenade(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Hand-laid SF granite promenade w/ embedded Muni steel rails & windblown sand ripples!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#C0B8AA", "#827C74"))
    for jx in range(44, int(PLACE_VB_W), 76):
        c.poly("ground_surface", [(jx, gy), (jx + 3, gy), (jx - 18, 320), (jx - 21, 320)], "#64605A", a=0.34)
    for jy in (gy + 19, gy + 44, gy + 68):
        c.rect("ground_surface", 0, jy, PLACE_VB_W, 1.2, "#6A665E", a=0.26)
    c.rect("ground_surface", 620, gy + 2, 340, 2.2, "#464C54")
    c.rect("ground_surface", 620, gy + 6.0, 340, 2.2, "#464C54")
    for i in range(820):
        fx = 4 + ((i * 61 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 13) % 82)
        col = "#F4EBD6" if i % 3 else "#565856" if i % 2 else "#C8AE82"
        c.rect("ground_surface", fx, fy, 1.8 if i % 4 else 2.8, 1.0, col, a=0.32 if i % 2 else 0.22)

    # Right Edge: Warm Coral & Cream SUNSET CORNER BAKERY (x=786..954)
    kx, kw, ktop = 786.0, 168.0, 108.0
    c.rect("mid_architecture", kx, ktop, kw, gy - ktop, grad=lin_grad(kx, ktop, kx + kw, ktop, "#DF9682", "#B66E5E"))
    for fi in range(58):
        c.rect("mid_architecture", kx + 4 + ((fi * 29) % 158), ktop + 6 + ((fi * 17) % 116), 3.8, 1.3, "#F6C2B2" if fi % 2 else "#844238", a=0.26)
    c.cornice_dentils("mid_architecture", kx - 2, ktop - 3, kw + 4, 6.2, "#F6EFE0", "#FFFFFF", "#7A3E36")
    for wx in (kx + 18, kx + 72, kx + 124):
        c.rect("mid_architecture", wx - 5, ktop + 14, 4.5, 30, "#4A6E62")
        c.rect("mid_architecture", wx + 28.5, ktop + 14, 4.5, 30, "#4A6E62")
        c.rect("mid_architecture", wx, ktop + 14, 28, 30, "#F6EFE0")
        c.rect("mid_architecture", wx + 2.2, ktop + 16.5, 23.6, 25, "#242A2E")
        c.rect("lit_night", wx + 2.8, ktop + 17.2, 22.4, 23.6, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 13.5, ktop + 16.5, 1.0, 25, "#362820", a=0.88)
        c.rect("mid_architecture", wx - 1.5, ktop + 43.5, 31, 3.0, "#6E4A34")
        c.ellipse("mid_architecture", wx + 8, ktop + 42.5, 3.2, 2.0, "#4A784C")
        c.ellipse("mid_architecture", wx + 20, ktop + 42.5, 3.0, 1.9, "#E89242")
    c.rect("mid_architecture", kx + 10, gy - 54, kw - 20, 54, "#241E1C")
    c.rect("mid_architecture", kx + 12, gy - 52, kw - 24, 38, "#5A4234", a=0.72)
    c.rect("lit_night", kx + 12, gy - 52, kw - 24, 38, "#FFD888", a=0.82)
    for layer_name in ("mid_architecture", "lit_night"):
        for bi, bcol in enumerate(["#E29852", "#D87A48", "#F2C672", "#C88E54"]):
            c.ellipse(layer_name, kx + 30 + bi * 18, gy - 22, 6.2, 3.6, bcol, a=0.90)
        c.rect(layer_name, kx + 114, gy - 50, 24, 36, "#4A3224")
        c.rect(layer_name, kx + 117, gy - 46, 18, 22, "#FFE6A4", a=0.84)
    for lp_x in (kx + 46, kx + 86):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.0, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 43, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 43, 10, "#FFE498", "#E89242", 0.30)
    c.rect("mid_architecture", kx + 12, gy - 14, kw - 24, 14, "#4A6E62")
    c.rect("lit_night", kx + 12, gy - 14, kw - 24, 14, "#36524A", a=0.92)
    c.scalloped_awning("mid_architecture", kx + 4, gy - 68, kw - 8, 15, 10, "#C85A46", "#F8F0E0", "#261614")

    # Vintage Orange-and-Cream N-JUDAH MUNI STREETCAR (x=646..774 — clear of 470 & 806!)
    tx, ty = 646.0, gy - 44.0
    for layer_name in ("near_street", "lit_night"):
        c.rect(layer_name, tx + 8, gy - 6, 112, 6.5, "#26282E")
        for wx_w in (tx + 24, tx + 48, tx + 80, tx + 104):
            c.ellipse(layer_name, wx_w, gy - 1.5, 4.6, 4.6, "#3C424C")
        c.rect(layer_name, tx, ty + 20, 128, 15, "#DC6A32", rx=2.2)
        c.rect(layer_name, tx + 2, ty + 23, 124, 2.2, "#F6F0E4")
        c.rect(layer_name, tx + 4, ty + 4, 120, 16, "#F6F0E4")
        for wx_t in range(int(tx) + 10, int(tx) + 114, 16):
            c.rect(layer_name, wx_t, ty + 6.5, 11.5, 11, "#2A303A" if layer_name == "near_street" else "#FFE296", rx=1.0)
        c.rect(layer_name, tx - 2, ty, 132, 4.8, "#B8B0A0", rx=2.0)
        c.rect(layer_name, tx + 46, ty - 4.8, 36, 5.0, "#384048", rx=1.2)
        c.rect(layer_name, tx + 50, ty - 3.6, 28, 2.6, "#FFE6A0")
        c.ellipse(layer_name, tx - 1.5, ty + 26, 3.2, 3.2, "#FFF4C4")
    c.poly("lit_night", [(tx - 2, ty + 24), (tx - 58, gy + 12), (tx - 58, gy - 5), (tx - 2, ty + 28)], grad=lin_grad(tx - 2, ty + 26, tx - 58, gy + 4, "#FFEAA0", "#FFEAA0", 0.30, 0.0))

    # Wind-bent Monterey cypress trees framing Ocean Beach sunset + weathered dune fence!
    for fpx in range(344, 620, 32):
        c.rect("near_street", fpx - 1.2, gy - 12, 2.4, 13, "#7E664E")
    c.beam("near_street", 344, gy - 9, 616, gy - 9, 1.4, "#9E8466")
    c.botanical_tree(342, gy + 2, 112, 28, 19, "#2C483C", "#42684E", "#648E62", "#8AB278", "#544036", "#826A58", seed=23, bounce_glow=True)
    c.botanical_tree(622, gy + 2, 108, 26, 17, "#2E4A3E", "#466E50", "#689464", "#8CB67C", "#544036", "#826A58", seed=59, bounce_glow=True)
    for lx in (200, 360, 636):
        c.rect("near_street", lx - 1.8, 160, 3.6, gy - 158, "#243638")
        c.rect("near_street", lx - 5.2, 158, 10.4, 2.4, "#243638")
        c.ellipse("near_street", lx, 153, 4.0, 4.4, "#FFF4CE")
        c.ellipse("lit_night", lx, 153, 4.6, 5.0, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 153, 16, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 7, 158), (lx + 7, 158), (lx + 30, gy + 24), (lx - 30, gy + 24)], "#FFD888", a=0.14)


def build_sunset() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/sf/sunset",
        "Outer Sunset",
        "Ocean Beach · Murphy Windmill · N-Judah Streetcar · Doelger Homes",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_pacific_and_windmill(c)
    _draw_doelger_row_and_surf_shack(c)
    _draw_njudah_bakery_and_promenade(c)
    return c.to_scene_dict()
