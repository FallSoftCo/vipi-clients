"""#078 Buenos Aires, Argentina — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Obelisco, Belle Époque & Jacaranda Spring (shard-02!):
  - Luminous Rioplatense rose-lilac-amber spring twilight w/ sun shafts, wispy
    clouds, crescent moon, drifting gulls & 32 Blue Hour stars
  - Far Horizon: Grand Avenida 9 de Julio skyline silhouettes flanking Plaza
  - HERO Landmark (cx=480): Towering gleaming limestone OBELISCO DE BUENOS AIRES
    (sunlit/shaded two-plane tapering shaft, pyramidal apex, stepped plinth &
    warm architectural uplighting halo!)
  - Left Row: Parisian-style BELLE ÉPOQUE MANSARD building (slate zinc mansard
    roof, arched dormers, wrought-iron balconies & Confitería chandeliers!) +
    terracotta CAFÉ PORTEÑO (burgundy awning & marble bistro table!)
  - Right Row: Classical limestone TEATRO COLÓN-spirit arcades (paired fluted
    pilasters, gilded cornice & glowing marquee globes!) + ochre LIBRERÍA!
  - Foreground: Blooming purple-violet JACARANDA trees, fallen lavender petals,
    classic black-and-yellow Buenos Aires taxi (re-asserted on lit_night!) &
    hand-laid granite vereda sidewalk (760 flecks!)
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_obelisco(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 182, grad=lin_grad(0, 0, 0, 182, "#2A2C62", "#FFAFA0", 0.0, 0.92))
    c.rect("sky_haze", 0, 62, PLACE_VB_W, 120, grad=lin_grad(0, 62, 0, 182, "#D26D86", "#FFE0B2", 0.0, 0.34))
    c.ellipse("sky_haze", 480, 130, 188, 120, grad=rad_grad(480, 130, 188, "#FFF5DC", "#E47E82", 0.50, 0.0))
    for sx, sw, tilt, a0 in [(384, 48, -22, 0.08), (480, 92, 0, 0.11), (576, 48, 22, 0.08)]:
        c.poly(
            "sky_haze",
            [(sx - sw * 0.5, 178), (sx + sw * 0.5, 178), (sx + sw * 0.5 + tilt + 34, 0), (sx - sw * 0.5 + tilt - 34, 0)],
            grad=lin_grad(sx, 178, sx + tilt, 0, "#FFE6C2", "#FFE6C2", a0, 0.0),
        )
    c.cirrus_streak(192, 22, 188, 3.0, "#FFE6D8", 0.30)
    c.cirrus_streak(732, 20, 196, 3.2, "#E8C2E4", 0.28)
    c.cumulus_bank(330, 46, 152, 14, "#685896", "#C882A4", "#FFE0C2", a=0.38, seed=13)
    c.cumulus_bank(668, 42, 158, 14, "#5E508C", "#BC789E", "#FAD4BE", a=0.34, seed=41)
    mx, my = 890.0, 22.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}"
        f"Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF5D8",
        a=0.92,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    for bx, by, s in [(404, 48, 0.64), (428, 40, 0.52), (538, 44, 0.62)]:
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

    # Distant Avenida 9 de Julio Parisian-Porteño blocks w/ warm lit windows!
    for tx, ty, tw, col in [(334, 134, 46, "#7A7390"), (384, 148, 34, "#88809B"), (544, 146, 38, "#7D7692"), (586, 128, 48, "#6F6886")]:
        c.rect("far_horizon", tx, ty, tw, gy - ty, col, a=0.88)
        c.rect("far_horizon", tx - 1.5, ty - 4, tw + 3, 4.5, "#4E5066")
        for wy in range(ty + 8, int(gy) - 24, 9):
            for wx in range(tx + 5, tx + tw - 6, 8):
                if (wx + wy) % 3:
                    c.rect("lit_night", wx, wy, 3.0, 4.2, "#FFE4A6", a=0.58)
    c.cirrus_streak(480, 162, 240, 5.8, "#F6EAF0", 0.22)

    # HERO LANDMARK (cx=480): Monumental Limestone OBELISCO DE BUENOS AIRES!
    cx, base_y = 480.0, gy - 4.0
    # Stepped Plaza de la República granite pedestal
    c.rect("mid_landmark", cx - 34, base_y - 10, 68, 10, "#CFC6BA")
    c.rect("mid_landmark", cx - 26, base_y - 18, 52, 8, "#E0D8CC")
    # Tall tapering two-plane sunlit/shaded limestone obelisk shaft + pyramidal apex!
    c.poly("mid_landmark", [(cx - 14.5, base_y - 18), (cx - 7.8, base_y - 152), (cx, base_y - 170), (cx, base_y - 18)], "#FAF4E8")
    c.poly("mid_landmark", [(cx, base_y - 18), (cx, base_y - 170), (cx + 7.8, base_y - 152), (cx + 14.5, base_y - 18)], "#CCC4B6")
    for fi in range(44):
        c.rect("mid_landmark", cx - 10 + ((fi * 7) % 19), base_y - 148 + ((fi * 17) % 124), 2.8, 1.2, "#FFFFFF" if fi % 2 else "#A49B8C", a=0.30)
    # Recessed bronze base doorway + twin top lookout slits!
    c.rect("mid_landmark", cx - 5.2, base_y - 34, 10.4, 16, "#4A423A", rx=1.2)
    c.rect("mid_landmark", cx - 5.5, base_y - 146, 3.6, 5.4, "#4A5260")
    c.rect("lit_night", cx - 5.0, base_y - 145.4, 2.6, 4.2, "#FFE6A2", a=0.88)
    c.rect("mid_landmark", cx + 2.0, base_y - 146, 3.6, 5.4, "#3A424E")
    c.rect("lit_night", cx + 2.5, base_y - 145.4, 2.6, 4.2, "#FFE6A2", a=0.84)
    c.glow_halo(cx, base_y - 158, 22, "#FFEAB2", "#F2A868", 0.28)
    c.glow_halo(cx, base_y - 24, 30, "#FFE4A0", "#F0A058", 0.26)
    # Argentine sky-blue & white plaza planters flanking Obelisco
    for px_f in (cx - 64, cx + 64):
        c.rect("mid_landmark", px_f - 14, base_y - 5, 28, 5.5, "#68A8D4")
        c.rect("mid_landmark", px_f - 14, base_y - 3.2, 28, 1.6, "#FAF6EE")


def _draw_left_belle_epoque_and_cafe(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Parisian-Style BELLE ÉPOQUE MANSARD Building (x=8..190)
    bx, bw, btop = 8.0, 182.0, 104.0
    c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, "#F0E5D0", "#D0C4AC"))
    for fi in range(74):
        c.rect("mid_architecture", bx + 4 + ((fi * 29) % 172), btop + 6 + ((fi * 17) % 120), 4.0, 1.3, "#FFF8EC" if fi % 2 else "#A49884", a=0.28)
    # Curved slate zinc mansard roof + 3 ornate dormer windows!
    c.poly("mid_architecture", [(bx - 3, btop), (bx + 12, btop - 30), (bx + bw - 12, btop - 30), (bx + bw + 3, btop)], "#3E4B5A")
    c.poly("mid_architecture", [(bx - 3, btop), (bx + 12, btop - 30), (bx + bw * 0.5, btop - 30), (bx + bw * 0.5, btop)], "#526274")
    for dx in (bx + 36, bx + 91, bx + 146):
        c.rect("mid_architecture", dx - 10, btop - 22, 20, 18, "#EFE6D4")
        c.poly("mid_architecture", [(dx - 12, btop - 22), (dx, btop - 31), (dx + 12, btop - 22)], "#3E4B5A")
        c.rect("mid_architecture", dx - 6, btop - 18, 12, 12, "#242A32")
        c.rect("lit_night", dx - 4.8, btop - 16.8, 9.6, 9.6, "#FFE29C", a=0.84)
    c.cornice_dentils("mid_architecture", bx - 2, btop - 2, bw + 4, 6.2, "#EFE6D4", "#FFFFFF", "#968A76")
    # Tall arched upper windows w/ wrought-iron Porteño balconies
    for wx in (bx + 20, bx + 78, bx + 136):
        c.rect("mid_architecture", wx, btop + 14, 28, 36, "#2E3640", rx=8.0)
        c.rect("lit_night", wx + 2.0, btop + 16.5, 24, 31.5, "#FFE29C", rx=6.5, a=0.82)
        c.rect("lit_night", wx + 13.5, btop + 16, 1.0, 32, "#362820", a=0.88)
        c.rect("mid_architecture", wx - 2, btop + 42, 32, 1.6, "#242428")
        c.rect("lit_night", wx - 2, btop + 42, 32, 1.6, "#242428", a=0.92)
    # Grand CONFITERÍA arched ground storefront w/ golden chandeliers!
    c.rect("mid_architecture", bx + 12, gy - 54, bw - 24, 54, "#241E1C")
    c.rect("mid_architecture", bx + 14, gy - 52, bw - 28, 38, "#5A4234", a=0.72)
    c.rect("lit_night", bx + 14, gy - 52, bw - 28, 38, "#FFD888", a=0.84)
    for lp_x in (bx + 52, bx + 91, bx + 130):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.0, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 43, 4.2, 3.0, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 43, 12, "#FFE498", "#E89242", 0.34)
    for mx_c in (bx + 68, bx + 114):
        c.rect("mid_architecture", mx_c, gy - 52, 1.8, 38, "#3E2C22")
        c.rect("lit_night", mx_c, gy - 52, 1.8, 38, "#4A3224", a=0.90)
    for pi in range(4):
        c.ellipse("mid_architecture", bx + 30 + pi * 12, gy - 21, 3.8, 2.5, "#E2A652")
        c.ellipse("lit_night", bx + 30 + pi * 12, gy - 21, 3.8, 2.5, "#E2A652", a=0.90)
    c.rect("mid_architecture", bx + 14, gy - 14, bw - 28, 14, "#4E3A2C")
    c.rect("lit_night", bx + 14, gy - 14, bw - 28, 14, "#3A281E", a=0.92)
    c.scalloped_awning("mid_architecture", bx + 6, gy - 68, bw - 12, 15, 11, "#2F4E5C", "#F6EFE0", "#1A2228")

    # 2. Terracotta & Sage Corner CAFÉ PORTEÑO (x=196..330)
    cx, cw, ctop = 196.0, 134.0, 116.0
    c.rect("mid_architecture", cx, ctop, cw, gy - ctop, grad=lin_grad(cx, ctop, cx + cw, ctop, "#CA7458", "#9E523E"))
    for fi in range(48):
        c.rect("mid_architecture", cx + 4 + ((fi * 23) % 124), ctop + 6 + ((fi * 17) % 106), 3.6, 1.3, "#EBA68E" if fi % 2 else "#723626", a=0.26)
    c.cornice_dentils("mid_architecture", cx - 2, ctop - 3, cw + 4, 6.0, "#F6EFE0", "#FFFFFF", "#6E3224")
    for wx in (cx + 18, cx + 78):
        c.rect("mid_architecture", wx, ctop + 14, 38, 28, "#F6EFE0")
        c.rect("mid_architecture", wx + 2.2, ctop + 16.5, 33.6, 23, "#242A30")
        c.rect("lit_night", wx + 2.8, ctop + 17.2, 32.4, 21.6, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 18.5, ctop + 16.5, 1.0, 23, "#362820", a=0.88)
    c.rect("mid_architecture", cx + 10, gy - 54, cw - 20, 54, "#241E1C")
    c.rect("mid_architecture", cx + 12, gy - 52, cw - 24, 38, "#5A4234", a=0.72)
    c.rect("lit_night", cx + 12, gy - 52, cw - 24, 38, "#FFD888", a=0.82)
    for layer_name in ("mid_architecture", "lit_night"):
        c.rect(layer_name, cx + 24, gy - 34, 24, 14, "#B86F3E", rx=1.4)
        for pi in range(3):
            c.ellipse(layer_name, cx + 62 + pi * 12, gy - 22, 4.0, 2.6, "#E2A652")
    c.rect("mid_architecture", cx + 12, gy - 14, cw - 24, 14, "#4A6658")
    c.rect("lit_night", cx + 12, gy - 14, cw - 24, 14, "#354B40", a=0.92)
    c.scalloped_awning("mid_architecture", cx + 4, gy - 68, cw - 8, 15, 9, "#8C2C38", "#F8F0E0", "#241416")


def _draw_right_colon_and_libreria(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Classical Limestone TEATRO COLÓN-Spirit Arcades (x=632..804)
    tx, tw, ttop = 632.0, 172.0, 100.0
    c.rect("mid_architecture", tx, ttop, tw, gy - ttop, grad=lin_grad(tx, ttop, tx + tw, ttop, "#E8DFCE", "#C6BCA8"))
    for fi in range(66):
        c.rect("mid_architecture", tx + 4 + ((fi * 29) % 162), ttop + 6 + ((fi * 17) % 124), 3.8, 1.3, "#FFF8EC" if fi % 2 else "#9C9282", a=0.28)
    c.rect("mid_architecture", tx - 2, ttop - 6, tw + 4, 6.2, "#B89A58")
    c.cornice_dentils("mid_architecture", tx - 2, ttop, tw + 4, 6.2, "#F6EFE0", "#FFFFFF", "#8C8272")
    # Paired fluted pilasters flanking glowing classical arched windows
    for ox in (tx + 12, tx + 58, tx + 104, tx + 150):
        c.rect("mid_architecture", ox, ttop + 10, 8.0, gy - ttop - 10, "#F6F0E4")
        c.rect("mid_architecture", ox + 5.2, ttop + 10, 2.8, gy - ttop - 10, "#C4BAA8")
    for wx in (tx + 24, tx + 70, tx + 116):
        c.rect("mid_architecture", wx, ttop + 18, 30, 34, "#2E3640", rx=9.0)
        c.rect("lit_night", wx + 2.2, ttop + 20.5, 25.6, 29.5, "#FFE29C", rx=7.5, a=0.84)
        c.rect("lit_night", wx + 14.5, ttop + 20, 1.0, 30, "#362820", a=0.88)
        c.rect("mid_architecture", wx + 1.0, ttop + 44, 28, 1.4, "#242428")
        c.rect("lit_night", wx + 1.0, ttop + 44, 28, 1.4, "#242428", a=0.92)
        for ri in range(int(wx) + 4, int(wx) + 28, 5):
            c.rect("mid_architecture", ri, ttop + 44, 1.0, 6.5, "#242428")
            c.rect("lit_night", ri, ttop + 44, 1.0, 6.5, "#242428", a=0.92)
        c.rect("mid_architecture", wx, gy - 54, 30, 54, "#322422", rx=9.0)
        c.rect("lit_night", wx + 2.4, gy - 51.5, 25.2, 48, "#FFD888", rx=7.5, a=0.84)
    # Warm gilded marquee sconce globes between arches
    for gx_m in (tx + 16, tx + 62, tx + 108, tx + 154):
        c.ellipse("lit_night", gx_m, gy - 56, 2.6, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(gx_m, gy - 56, 10, "#FFE498", "#F09E4A", 0.30)

    # 2. Ochre & Slate LIBRERÍA Corner Flat (x=810..954)
    lx, lw, ltop = 810.0, 144.0, 110.0
    c.rect("mid_architecture", lx, ltop, lw, gy - ltop, grad=lin_grad(lx, ltop, lx + lw, ltop, "#D8B464", "#AE8C44"))
    for fi in range(54):
        c.rect("mid_architecture", lx + 4 + ((fi * 29) % 134), ltop + 6 + ((fi * 17) % 112), 3.8, 1.3, "#F4D992" if fi % 2 else "#7A5E26", a=0.26)
    c.cornice_dentils("mid_architecture", lx - 2, ltop - 3, lw + 4, 6.2, "#F6EFE0", "#FFFFFF", "#6E5422")
    for wx in (lx + 18, lx + 84):
        c.rect("mid_architecture", wx, ltop + 14, 36, 30, "#F6EFE0")
        c.rect("mid_architecture", wx + 2.2, ltop + 16.5, 31.6, 25, "#242A30")
        c.rect("lit_night", wx + 2.8, ltop + 17.2, 30.4, 23.6, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 17.5, ltop + 16.5, 1.0, 25, "#362820", a=0.88)
    c.rect("mid_architecture", lx + 10, gy - 54, lw - 20, 54, "#24221E")
    c.rect("mid_architecture", lx + 12, gy - 52, lw - 24, 38, "#5A4434", a=0.72)
    c.rect("lit_night", lx + 12, gy - 52, lw - 24, 38, "#FFD888", a=0.82)
    for sh_y in (gy - 39, gy - 28):
        c.rect("mid_architecture", lx + 16, sh_y, 76, 1.8, "#3C261A")
        c.rect("lit_night", lx + 16, sh_y, 76, 1.8, "#5A3828", a=0.92)
        for bi in range(10):
            bcol = ["#3B7A8C", "#B84448", "#4A7C50", "#D89A3C", "#6E4A7E"][(bi + int(sh_y)) % 5]
            bh = 7.4 + (bi % 2) * 2.0
            c.rect("mid_architecture", lx + 18 + bi * 7.2, sh_y - bh, 5.2, bh, bcol)
            c.rect("lit_night", lx + 18 + bi * 7.2, sh_y - bh, 5.2, bh, bcol, a=0.90)
    for lp_x in (lx + 44, lx + 82):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.0, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 43, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 43, 10, "#FFE498", "#E89242", 0.30)
    c.rect("mid_architecture", lx + 104, gy - 50, 24, 36, "#3A4E5A")
    c.rect("lit_night", lx + 107, gy - 46, 18, 22, "#FFE6A4", a=0.86)
    c.rect("mid_architecture", lx + 12, gy - 14, lw - 24, 14, "#3A4E5A")
    c.rect("lit_night", lx + 12, gy - 14, lw - 24, 14, "#283740", a=0.92)
    c.scalloped_awning("mid_architecture", lx + 4, gy - 68, lw - 8, 15, 9, "#364C62", "#F8F0E0", "#1A222C")


def _draw_jacarandas_taxi_and_vereda(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Hand-laid Buenos Aires granite vereda + fallen lavender JACARANDA petals!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#BCB6AE", "#7E7E7A"))
    for jx in range(44, int(PLACE_VB_W), 76):
        c.poly("ground_surface", [(jx, gy), (jx + 3, gy), (jx - 18, 320), (jx - 21, 320)], "#62605C", a=0.34)
    for jy in (gy + 19, gy + 44, gy + 68):
        c.rect("ground_surface", 0, jy, PLACE_VB_W, 1.2, "#6A6862", a=0.26)
    for i in range(740):
        fx = 4 + ((i * 61 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 13) % 82)
        col = "#F4EEE2" if i % 3 else "#565856" if i % 2 else "#9C968E"
        c.rect("ground_surface", fx, fy, 1.8 if i % 4 else 2.8, 1.0, col, a=0.30 if i % 2 else 0.22)
    for pi in range(42):
        px_f = 18 + ((pi * 83) % 924)
        py_f = gy + 2 + ((pi * 17) % 24)
        c.ellipse("ground_surface", px_f, py_f, 2.1, 1.1, "#9B7EC8" if pi % 2 else "#C8B2E6", a=0.72)

    # Classic Black-and-Yellow BUENOS AIRES TAXI (x=664..748, re-asserted on lit_night!)
    vx, vy = 664.0, gy - 26.0
    for layer_name in ("near_street", "lit_night"):
        c.rect(layer_name, vx + 4, gy - 2.0, 76, 3.0, "#242228", a=0.38)
        c.rect(layer_name, vx, vy + 11, 84, 13, "#24262B", rx=3.2)
        c.rect(layer_name, vx + 16, vy + 1.5, 50, 11, "#E8B638", rx=3.8)
        c.rect(layer_name, vx + 35, vy - 1.5, 12, 3.2, "#FAF0DC")
        for wx_t, ww_t in [(vx + 20, 19), (vx + 43, 19)]:
            c.rect(layer_name, wx_t, vy + 3.6, ww_t, 6.8, "#2C343A" if layer_name == "near_street" else "#FFE4A2", rx=1.0)
        c.ellipse(layer_name, vx + 1.2, vy + 18, 2.8, 2.8, "#FFF4C4")
        for wx_w in (vx + 18, vx + 66):
            c.ellipse(layer_name, wx_w, gy - 2.6, 5.2, 5.2, "#24262B")
            c.ellipse(layer_name, wx_w, gy - 2.6, 2.2, 2.2, "#B4BCC2")
    c.poly("lit_night", [(vx + 1, vy + 16), (vx - 44, gy + 8), (vx - 44, gy - 4), (vx + 1, vy + 20)], grad=lin_grad(vx, vy + 18, vx - 44, gy + 2, "#FFEAA0", "#FFEAA0", 0.30, 0.0))

    # Blooming violet-lavender JACARANDA trees framing Obelisco!
    c.botanical_tree(344, gy + 2, 116, 30, 20, "#4B3C78", "#6E56A4", "#9A7EC8", "#C8B2E6", "#544036", "#826A58", seed=17, bounce_glow=True)
    c.botanical_tree(616, gy + 2, 112, 29, 19, "#473872", "#68529E", "#9478C4", "#C4ACE2", "#544036", "#826A58", seed=53, bounce_glow=True)
    for lx in (190, 384, 580):
        c.rect("near_street", lx - 1.8, 158, 3.6, gy - 156, "#243638")
        c.rect("near_street", lx - 5.2, 156, 10.4, 2.4, "#243638")
        c.ellipse("near_street", lx, 151, 4.0, 4.4, "#FFF4CE")
        c.ellipse("lit_night", lx, 151, 4.6, 5.0, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 151, 16, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 7, 156), (lx + 7, 156), (lx + 30, gy + 24), (lx - 30, gy + 24)], "#FFD888", a=0.14)


def build_buenos_aires() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "ar/buenos_aires",
        "Buenos Aires",
        "Obelisco · Belle Époque · Teatro Colón · Jacaranda Spring",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_obelisco(c)
    _draw_left_belle_epoque_and_cafe(c)
    _draw_right_colon_and_libreria(c)
    _draw_jacarandas_taxi_and_vereda(c)
    return c.to_scene_dict()
