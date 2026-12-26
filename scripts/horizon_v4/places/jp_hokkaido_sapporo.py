"""#180 Japan · Hokkaido · Sapporo — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Odori Park TV Tower, Clock Tower & Streetcar (shard-04):
  - Crisp northern Hokkaido indigo-rose-gold winter-dusk sky with falling snow
    motes, soft glowing cumulus banks, crescent moon & 56 stars
  - Hero monument: Iconic crimson-and-ivory steel lattice SAPPORO TV TOWER rising
    dead-center above Odori Park with tapered truss struts, glowing observation
    deck, warm crimson spire & illuminated digital clock plaque!
  - Heritage icon: Charming white-and-terracotta SAPPORO CLOCK TOWER (Tokeidai)
    with red steep gable roof, red star finial, belfry clock face & glowing eaves
  - Urban Hokkaido life: Green-and-cream Sapporo City Tramway streetcar gliding
    along snowy brick Odori boulevard, illuminated Susukino winter ramen shop,
    golden birch/elm trees dusted with snow & sparkling snow-lined pavement!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _sapporo_tv_tower(c: PlaceSceneCanvas, gy: float) -> None:
    cx = 480.0
    base_y = gy - 2.0
    top_y = 32.0
    # Lower 4-story cream-slate concrete Odori Park base pedestal (grounded cleanly onto Odori!)
    c.rect("mid_landmark", cx - 44, base_y - 32, 88, 32, "#888C9A")
    for wi in range(7):
        c.rect("lit_night", cx - 37 + wi * 11, base_y - 24, 7.2, 8.0, "#FFD880", a=0.72)
        c.rect("lit_night", cx - 37 + wi * 11, base_y - 12, 7.2, 7.0, "#FFE6A2", a=0.62)
    # Iconic tapered steel-lattice legs painted vermilion-red & sage-green/ivory
    c.poly("mid_landmark", [(cx - 34, base_y - 32), (cx - 24, base_y - 32), (cx - 8, 92), (cx - 12, 92)], "#C84038")
    c.poly("mid_landmark", [(cx + 24, base_y - 32), (cx + 34, base_y - 32), (cx + 12, 92), (cx + 8, 92)], "#C84038")
    # Crisp horizontal cross-trusses & diagonal X-bracing climbing the TV tower
    levels = [base_y - 32, base_y - 60, base_y - 88, base_y - 116, 92]
    for i in range(len(levels) - 1):
        y0, y1 = levels[i], levels[i + 1]
        t0, t1 = i / (len(levels) - 1), (i + 1) / (len(levels) - 1)
        w0 = 28 - t0 * 18
        w1 = 28 - t1 * 18
        c.rect("mid_landmark", cx - w0, y0 - 2.0, w0 * 2, 3.0, "#E46252")
        c.poly("mid_landmark", [(cx - w0 + 2, y0), (cx - w0 + 4.2, y0), (cx + w1 - 2, y1), (cx + w1 - 4.2, y1)], "#84B2A0", a=0.78)
        c.poly("mid_landmark", [(cx + w0 - 2, y0), (cx + w0 - 4.2, y0), (cx - w1 + 2, y1), (cx - w1 + 4.2, y1)], "#84B2A0", a=0.78)
    # Iconic glowing green/amber digital clock sign plaque mounted mid-tower
    c.rect("mid_landmark", cx - 14, base_y - 96, 28, 12, "#242A34")
    c.rect("lit_night", cx - 11.5, base_y - 93.5, 23, 7.0, "#FFE28A", a=0.90)
    c.glow_halo(cx, base_y - 90, 20, "#FFE89A", "#E8A236", 0.30)
    # Glass-wrapped circular observation deck cantilevered high above Odori Park
    c.rect("mid_landmark", cx - 22, 82, 44, 14, "#D8DFE6")
    c.rect("mid_landmark", cx - 26, 80, 52, 3.2, "#C84038")
    c.rect("mid_landmark", cx - 26, 94, 52, 3.2, "#C84038")
    for wi in range(6):
        c.rect("lit_night", cx - 19 + wi * 6.8, 84, 5.2, 8.2, "#FFE69C", a=0.90)
    c.glow_halo(cx, 88, 34, "#FFE6A2", "#E88234", 0.32)
    # Upper tapered antenna spire & glowing crimson aviation beacon
    c.poly("mid_landmark", [(cx - 8, 80), (cx + 8, 80), (cx + 2.2, top_y + 18), (cx - 2.2, top_y + 18)], "#C84038")
    c.rect("mid_landmark", cx - 1.4, top_y, 2.8, 22, "#F2ECE8")
    c.ellipse("lit_night", cx, top_y - 1.0, 2.6, 2.6, "#FF6E58", a=0.96)
    c.glow_halo(cx, top_y - 1.0, 16, "#FF9A80", "#E84838", 0.38)


def _sapporo_clock_tower(c: PlaceSceneCanvas, x: float, w: float, top_y: float) -> None:
    gy = c.ground_y
    cx = x + w * 0.5
    # Classic cream-white clapboard Sapporo Clock Tower (Tokeidai) with red steep roof!
    c.rect("mid_architecture", x, top_y + 18, w, gy - (top_y + 18), grad=lin_grad(x, top_y + 18, x, gy, "#F6F2EC", "#D8D2CA"))
    for bi in range(int((gy - top_y - 26) // 8)):
        c.rect("mid_architecture", x + 2, top_y + 22 + bi * 8, w - 4, 1.0, "#BEB6AC", a=0.45)
    c.rect("mid_architecture", x - 2, gy - 10, w + 4, 10, "#7E7878")
    # Steep crimson-red snow-dusted pitched gable roof
    c.poly("mid_architecture", [(x - 10, top_y + 22), (cx, top_y - 22), (x + w + 10, top_y + 22)], grad=lin_grad(x, top_y - 22, x, top_y + 22, "#B43C36", "#742222"))
    c.path("mid_architecture", f"M{x - 12},{top_y + 21}L{cx},{top_y - 25}L{x + w + 12},{top_y + 21}L{x + w + 6},{top_y + 23}L{cx},{top_y - 18}L{x - 6},{top_y + 23}Z", "#F2F4FA", a=0.80)
    # Charming square wooden clock belfry perched squarely on gable ridge!
    c.rect("mid_architecture", cx - 18, top_y - 44, 36, 30, "#F6F2EC")
    c.poly("mid_architecture", [(cx - 21, top_y - 44), (cx, top_y - 68), (cx + 21, top_y - 44)], "#A83630")
    c.rect("mid_architecture", cx - 0.8, top_y - 76, 1.6, 9.0, "#E4B84E")
    # Iconic glowing circular clock face with crisp dark hands!
    c.ellipse("mid_architecture", cx, top_y - 29, 9.2, 9.2, "#323036")
    c.ellipse("lit_night", cx, top_y - 29, 7.6, 7.6, "#FFF6D2", a=0.92)
    c.rect("mid_architecture", cx - 0.7, top_y - 34.5, 1.4, 6.2, "#242228")
    c.rect("mid_architecture", cx - 0.2, top_y - 29.6, 5.2, 1.3, "#242228")
    c.rect("lit_night", cx - 0.7, top_y - 34.5, 1.4, 6.2, "#242228", a=0.92)
    c.rect("lit_night", cx - 0.2, top_y - 29.6, 5.2, 1.3, "#242228", a=0.92)
    # Red pioneer star emblem (Hokkaido Kaitakushi star!) placed clearly on cream facade beneath belfry
    c.ellipse("mid_architecture", cx, top_y + 27, 4.4, 4.4, "#C8382E")
    c.ellipse("mid_architecture", cx, top_y + 27, 1.8, 1.8, "#F8ECE6")
    # Delicate eaves icicles along Clock Tower roof lip
    for ic in range(int(w // 12)):
        ix_c = x - 4 + ic * 12
        c.poly("mid_architecture", [(ix_c, top_y + 22), (ix_c + 2.6, top_y + 22), (ix_c + 1.3, top_y + 27 + (ic % 3) * 2.0)], "#DCE8F6", a=0.75)
    # Warm timber-trimmed American-style sash windows glowing gold at Blue Hour
    for fl_y in (top_y + 34, top_y + 68):
        for ci in range(3):
            wx = x + 22 + ci * ((w - 44 - 22) / 2.0)
            c.rect("mid_architecture", wx - 2, fl_y - 2, 26, 26, "#FAF6F0")
            c.rect("mid_architecture", wx, fl_y, 22, 22, "#2A2428")
            c.rect("lit_night", wx + 2, fl_y + 2, 18, 18, "#FFD476", a=0.80)
            c.rect("mid_architecture", wx + 10.2, fl_y, 1.6, 22, "#F6F2EC")
            c.rect("lit_night", wx + 10.2, fl_y, 1.6, 22, "#463632", a=0.82)
            c.rect("mid_architecture", wx, fl_y + 10.2, 22, 1.6, "#F6F2EC")
            c.rect("lit_night", wx, fl_y + 10.2, 22, 1.6, "#463632", a=0.82)


def _ramen_izakaya_block(c: PlaceSceneCanvas, x: float, w: float, top_y: float) -> None:
    gy = c.ground_y
    c.rect("mid_architecture", x, top_y, w, gy - top_y, grad=lin_grad(x, top_y, x, gy, "#5B4A4A", "#382E34"))
    c.rect("mid_architecture", x - 4, top_y - 4, w + 8, 5.2, "#F2F4FA", a=0.85)
    # Upper warm glowing apartment / hotel windows with snow sills
    for fl in range(2):
        for ci in range(3):
            wx = x + 20 + ci * ((w - 40 - 28) / 2.0)
            wy = top_y + 16 + fl * 28
            c.rect("mid_architecture", wx, wy, 28, 19, "#262028")
            c.rect("lit_night", wx + 2, wy + 2, 24, 15, "#FFD478" if (fl + ci) % 2 == 0 else "#FFE8A8", a=0.78)
            c.rect("mid_architecture", wx + 13.2, wy, 1.6, 19, "#463838")
            c.rect("lit_night", wx + 13.2, wy, 1.6, 19, "#3E3030", a=0.82)
    # Ground-floor Sapporo miso-ramen shopfront with mullions, stools, indigo noren & glowing lanterns!
    c.rect("mid_architecture", x + 12, gy - 42, w - 24, 42, "#2A1F1E")
    c.rect("lit_night", x + 16, gy - 38, w - 32, 34, "#EBA44E", a=0.52)
    for mi_r in (x + 56, x + w * 0.5, x + w - 56):
        c.rect("mid_architecture", mi_r - 1.2, gy - 38, 2.4, 34, "#4A3224")
        c.rect("lit_night", mi_r - 1.2, gy - 38, 2.4, 34, "#3A261B", a=0.84)
    for sti in range(4):
        stx = x + 32 + sti * 36
        c.rect("mid_architecture", stx - 4.0, gy - 14, 8.0, 3.0, "#7C5638")
        c.rect("mid_architecture", stx - 1.0, gy - 11, 2.0, 11, "#4A3224")
    # Decorative roof parapet icicles
    for ic in range(int(w // 12)):
        c.poly("mid_architecture", [(x + 2 + ic * 12, top_y + 1.0), (x + 4.4 + ic * 12, top_y + 1.0), (x + 3.2 + ic * 12, top_y + 5.0 + (ic % 3) * 1.8)], "#DCE8F6", a=0.72)
    for ni in range(5):
        nx = x + 18 + ni * ((w - 36) / 5.0)
        c.rect("mid_architecture", nx + 1, gy - 42, ((w - 36) / 5.0) - 2.5, 16, "#243E62")
        c.rect("lit_night", nx + 1, gy - 42, ((w - 36) / 5.0) - 2.5, 16, "#1E3454", a=0.80)
        c.rect("mid_architecture", nx + 6, gy - 37, 6, 2.0, "#F8F2E6", a=0.75)
    # Glowing vertical neon kanji-inspired Susukino ramen blade sign
    c.rect("mid_architecture", x + 2, top_y + 16, 11, 46, "#D83E32")
    c.rect("lit_night", x + 4, top_y + 19, 7, 40, "#FF9A68", a=0.86)
    c.glow_halo(x + 7.5, top_y + 39, 20, "#FF9E70", "#DC3C30", 0.34)
    # Hanging red chōchin lanterns under snow-dusted awning
    for lx_c in (x + 28, x + w - 28):
        c.ellipse("mid_architecture", lx_c, gy - 26, 4.8, 7.0, "#C8382E")
        c.ellipse("lit_night", lx_c, gy - 26, 3.8, 5.6, "#FF8A5C", a=0.86)
        c.glow_halo(lx_c, gy - 26, 16, "#FFB880", "#DC4E36", 0.36)


def _sapporo_streetcar(c: PlaceSceneCanvas, x: float, gy: float) -> None:
    # Classic emerald-and-ivory Sapporo City Tramway streetcar gliding past Odori Park!
    c.rect("near_street", x, gy - 38, 108, 28, "#F2EEE4")
    c.rect("near_street", x, gy - 19, 108, 11, "#2A6A4E")
    c.rect("near_street", x - 2, gy - 41, 112, 4.0, "#D8DFE8")
    # Pantograph diamond touching subtle overhead tram wire
    c.poly("near_street", [(x + 48, gy - 41), (x + 54, gy - 50), (x + 60, gy - 41), (x + 58, gy - 41), (x + 54, gy - 48), (x + 50, gy - 41)], "#2E323A")
    # Warm glowing passenger cabin windows
    for wi in range(5):
        wx = x + 9 + wi * 19
        c.rect("near_street", wx, gy - 33, 14, 11, "#243038")
        c.rect("lit_night", wx + 1.5, gy - 31.5, 11, 8, "#FFE296", a=0.86)
    c.ellipse("lit_night", x + 3.0, gy - 15.0, 2.6, 2.6, "#FFF4C4", a=0.95)
    c.glow_halo(x + 3.0, gy - 15.0, 16, "#FFE694", "#F2A832", 0.34)
    for wx_r in (x + 22, x + 86):
        c.ellipse("near_street", wx_r, gy - 5.5, 5.2, 5.2, "#24262E")


def _draw_sky_and_city(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Crisp Hokkaido indigo-rose-gold winter twilight sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#172048", "#EE9E82", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 142, grad=lin_grad(0, 56, 0, 198, "#726498", "#FFE6D4", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 118, 142, 142, grad=rad_grad(480, 118, 142, "#FFF8EC", "#EA9EA6", 0.32, 0.0))
    c.cirrus_streak(190, 26, 200, 3.0, "#F6E2E8", 0.26)
    c.cirrus_streak(760, 22, 190, 3.0, "#DDE2F2", 0.26)
    c.cumulus_bank(240, 52, 162, 13, "#4A4B74", "#A48EA8", "#FCE6D8", a=0.38, seed=43)
    c.cumulus_bank(728, 48, 166, 13, "#44466E", "#9884A0", "#F8E0D4", a=0.38, seed=83)
    mx, my = 864.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    for i in range(56):
        sx = 16 + ((i * 233 + (i % 7) * 39 + 15) % 928)
        sy = 5 + ((i * 31 + (i // 3) * 19 + (i % 5) * 6) % 52)
        c.ellipse("lit_night", sx, sy, 1.35 if i % 4 == 0 else 0.92, 1.35 if i % 4 == 0 else 0.92, "#FFF6DA", a=0.86 if i % 2 else 0.48)

    # Distant snow-dusted Mount Moiwa & Sapporo mid-rise skyline silhouette!
    c.path("far_horizon", "M0,224L0,154Q160,124,330,154L410,224Z", "#4D5878", a=0.78)
    c.path("far_horizon", "M550,224L630,156Q800,126,960,150L960,224Z", "#465070", a=0.78)
    for tx_s, tw_s, th_s in [
        (216, 26, 72), (246, 22, 88), (272, 28, 64), (304, 24, 96), (332, 26, 78),
        (596, 26, 76), (626, 24, 94), (654, 28, 68), (686, 22, 88), (712, 26, 72),
    ]:
        c.rect("mid_landmark", tx_s, gy - 2 - th_s, tw_s, th_s, "#4B4E68", a=0.90)
        c.rect("mid_landmark", tx_s - 1, gy - 4 - th_s, tw_s + 2, 2.5, "#E8EEF8", a=0.75)
        if th_s >= 84:
            c.rect("mid_landmark", tx_s + tw_s * 0.48, gy - 14 - th_s, 1.4, 10, "#848A9E")
            c.ellipse("lit_night", tx_s + tw_s * 0.48 + 0.7, gy - 15 - th_s, 1.4, 1.4, "#FF7862", a=0.90)
        for wr in range(2, int(th_s // 10)):
            for wc in range(2):
                if ((tx_s + wr * 7 + wc * 13) % 3) != 0:
                    c.rect("lit_night", tx_s + 3.5 + wc * (tw_s * 0.46), gy - 2 - wr * 9.5, tw_s * 0.30, 2.4, "#FFD880", a=0.60)
    # Snow-dusted Odori Park evergreen trees & low hedge framing base of TV Tower
    c.rect("mid_landmark", 198, gy - 9, 560, 9, "#2B4646", a=0.88)
    for px_o in range(208, 756, 22):
        sh_o = 14 + ((px_o * 13) % 9)
        c.poly("mid_landmark", [(px_o - 5.2, gy - 4), (px_o, gy - 4 - sh_o), (px_o + 5.2, gy - 4)], "#213C3E")
        c.poly("mid_landmark", [(px_o - 3.6, gy - 8 - sh_o * 0.35), (px_o, gy - 4 - sh_o), (px_o + 3.6, gy - 8 - sh_o * 0.35)], "#EEF2FA", a=0.78)

    # Hero Monument: Iconic crimson-and-ivory SAPPORO TV TOWER!
    _sapporo_tv_tower(c, gy)

    # Flanking Heritage Sapporo Clock Tower & Susukino winter ramen block!
    _sapporo_clock_tower(c, 12, 188, 122)
    _ramen_izakaya_block(c, 758, 190, 124)

    # Snowy Odori Park bare-branched winter elms dusted with warm string fairy lights!
    for tx_e in (244, 718):
        c.rect("near_street", tx_e - 3.2, gy - 68, 6.4, 68, "#4A3C38")
        for dx_b, dy_b in [(-22, -22), (22, -24), (-14, -36), (14, -36), (0, -42)]:
            c.path("near_street", f"M{tx_e},{gy - 56}L{tx_e + dx_b},{gy - 56 + dy_b}L{tx_e + dx_b + 2.4},{gy - 56 + dy_b + 1.8}L{tx_e + 2},{gy - 54}Z", "#3B302E")
            c.ellipse("lit_night", tx_e + dx_b * 0.7, gy - 56 + dy_b * 0.7, 1.8, 1.8, "#FFF2B2", a=0.90)
            c.glow_halo(tx_e + dx_b * 0.7, gy - 56 + dy_b * 0.7, 7.0, "#FFE290", "#E89830", 0.24)

    # Classic Sapporo City Tramway streetcar gliding along snowy Odori avenue!
    _sapporo_streetcar(c, 316, gy - 1)
    # Warm vintage cast-iron Odori Park snow-capped streetlamps
    for lx_p in (276, 464, 598, 688):
        c.rect("near_street", lx_p - 1.8, gy - 46, 3.6, 46, "#32343C")
        c.rect("near_street", lx_p - 4.8, gy - 48, 9.6, 2.2, "#24262E")
        c.path("near_street", f"M{lx_p - 5.2},{gy - 48}Q{lx_p},{gy - 52},{lx_p + 5.2},{gy - 48}Z", "#F4F6FC")
        c.ellipse("lit_night", lx_p, gy - 43.5, 2.6, 3.4, "#FFF4C2", a=0.95)
        c.glow_halo(lx_p, gy - 43.5, 17, "#FFE290", "#E8862C", 0.34)
    # Overhead subtle tram catenary wire spanning across Sapporo avenue + warm festoon string lights!
    c.rect("near_street", 0, gy - 50, PLACE_VB_W, 1.0, "#2A2E38", a=0.45)
    for x0_f, x1_f in [(276, 464), (464, 598), (598, 688)]:
        c.path("near_street", f"M{x0_f},{gy - 46}Q{(x0_f + x1_f) * 0.5},{gy - 36},{x1_f},{gy - 46}", "#2A2E38", a=0.48)
        for bi_f in range(5):
            t = (bi_f + 1) / 6.0
            fx_s = x0_f + (x1_f - x0_f) * t
            fy_s = gy - 46 + 10 * 4.0 * t * (1.0 - t)
            c.ellipse("lit_night", fx_s, fy_s + 1.4, 1.7, 1.9, "#FFF4C2", a=0.88)
            c.glow_halo(fx_s, fy_s + 1.4, 6.5, "#FFE290", "#E89830", 0.22)
    # Full-width drifting soft winter snowflakes across Sapporo skyline (seeded random!)
    import random
    rng = random.Random(180)
    for fi_s in range(250):
        fx_sn = rng.uniform(12, 948)
        fy_sn = rng.uniform(8, 224)
        r_s = 1.55 if fi_s % 5 == 0 else (1.10 if fi_s % 2 == 0 else 0.85)
        c.ellipse("lit_night", fx_sn, fy_sn, r_s, r_s, "#FFFFFF", a=0.68 if fi_s % 2 else 0.40)

    # Snow-rimmed brick & steel-rail Odori boulevard foreground!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#B8B8C4", "#7C8090"))
    # Steel tram rails running smoothly along street edge
    c.rect("ground_surface", 0, gy + 1.5, PLACE_VB_W, 1.8, "#4A4E58")
    c.rect("ground_surface", 0, gy + 6.5, PLACE_VB_W, 1.8, "#4A4E58")
    row_ys = [gy + 10, gy + 24, gy + 40, gy + 58, gy + 76, 320]
    for ri in range(len(row_ys) - 1):
        y0, y1 = row_ys[ri], row_ys[ri + 1]
        cols = 16 - ri
        step = PLACE_VB_W / cols
        off = (ri % 2) * (step * 0.45)
        for ci in range(-1, cols + 1):
            hx = (((ri * 19 + ci) * 2654435761) >> 14) & 0xFFFF
            sx0 = ci * step + off
            tone = ["#CAD0DC", "#B6BECC", "#D8DEE8", "#A6AEBE", "#C2C8D6"][hx % 5]
            c.poly(
                "ground_surface",
                [(sx0 + 1.2, y0 + 1.1), (sx0 + step - 1.2, y0 + 1.1), (sx0 + step + 2.0, y1 - 1.1), (sx0 - 1.4, y1 - 1.1)],
                tone,
                a=0.78,
            )
    for gi in range(820):
        gx_s = rng.uniform(4, 956)
        gy_s = rng.uniform(gy + 2, 318)
        c.rect("ground_surface", gx_s, gy_s, 2.0 if gi % 4 == 0 else 1.3, 1.0, "#FFFFFF" if gi % 2 else "#5A6070", a=0.32)
    for lx_p in (106, 276, 464, 598, 688, 853):
        c.ellipse("ground_surface", lx_p, gy + 18, 46, 11, grad=rad_grad(lx_p, gy + 18, 46, "#FFD078", "#7C8090", 0.28, 0.0))


def build_sapporo() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "jp/hokkaido/sapporo",
        "Sapporo",
        "TV Tower · Clock Tower · Streetcar · Odori Snow",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_city(c)
    return c.to_scene_dict()
