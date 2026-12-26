"""#167 Indonesia · Bali · Canggu — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Echo Beach Black-Sand Surf & Bamboo Warungs (shard-04):
  - Molten Indian Ocean coral-mango-indigo sunset sky, soaring reef terns,
    layered cumulus banks, crescent moon & 54 twinkling stars
  - Far horizon & mid landmark: Stepped emerald subak rice-terrace headlands,
    finely sculpted Pura Tanah Lot sea-stack temple with crashing white reef spray
    & tiny surfer silhouettes paddling out into the golden lineup!
  - Hero surf coast: Rolling cobalt-teal swells with organic sunset reflection
    ribbons & curling glass-green Echo Beach surf barrels (drawn cleanly on
    mid_water behind the beachfront warungs!)
  - Iconic Canggu beachfront scene:
      • Twin thatched alang-alang bamboo beach WARUNGS with woven rattan
        pendants, surfboard menus, coconut shelves, front bamboo framing preserved
        cleanly at Blue Hour & festooned Edison string lights!
      • Leaning coconut palms with coconuts, glowing bamboo tiki torches,
        horizontal wooden surfboard rack + upright retro longboards, boho rattan
        beanbags with fringed umbrellas, driftwood & volcanic black quartz sand!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _palm_tree(
    c: PlaceSceneCanvas, layer: str, x: float, base_y: float, h: float, lean: float
) -> None:
    tx = x + lean
    ty = base_y - h
    c.path(
        layer,
        f"M{_r(x - 3.8)},{_r(base_y)}Q{_r(x + lean * 0.4 - 2.3)},{_r(base_y - h * 0.55)},{_r(tx - 1.9)},{_r(ty)}"
        f"L{_r(tx + 1.9)},{_r(ty)}Q{_r(x + lean * 0.4 + 2.3)},{_r(base_y - h * 0.55)},{_r(x + 3.8)},{_r(base_y)}Z",
        "#6A4C38",
    )
    for fi in range(8):
        fx = x + lean * (fi / 8.0)
        fy = base_y - (fi + 1) * (h / 9.0)
        c.rect(layer, fx - 2.8, fy, 5.6, 1.3, "#463022", a=0.56)
    # Cluster of three coconuts tucked under fronds
    for cx_c, cy_c, ccol in [(-2.6, 2.5, "#6E4A24"), (2.4, 2.8, "#5A3C1E"), (0.0, 4.4, "#7C562C")]:
        c.ellipse(layer, tx + cx_c, ty + cy_c, 2.6, 2.4, ccol)
    for dx, dy, cx_off, cy_off, col in [
        (-36, 14, -20, -14, "#2A583E"),
        (-28, -14, -16, -24, "#427850"),
        (-6, -26, -3, -30, "#5C8E58"),
        (22, -20, 14, -26, "#427850"),
        (36, 12, 20, -14, "#28543C"),
        (20, 24, 15, -2, "#1C402E"),
        (-20, 24, -14, -2, "#1C402E"),
        (10, -24, 8, -28, "#366846"),
    ]:
        c.path(
            layer,
            f"M{_r(tx)},{_r(ty)}Q{_r(tx + cx_off)},{_r(ty + cy_off)},{_r(tx + dx)},{_r(ty + dy)}"
            f"Q{_r(tx + cx_off * 0.58)},{_r(ty + cy_off * 0.28)},{_r(tx)},{_r(ty + 2.2)}Z",
            col,
        )
        # Subtle golden sunset highlight edge on upper fronds
        if dy < 0:
            c.path(
                layer,
                f"M{_r(tx)},{_r(ty)}Q{_r(tx + cx_off * 0.92)},{_r(ty + cy_off * 0.92)},{_r(tx + dx * 0.85)},{_r(ty + dy * 0.85)}"
                f"Q{_r(tx + cx_off * 0.72)},{_r(ty + cy_off * 0.62)},{_r(tx)},{_r(ty + 0.9)}Z",
                "#88B468",
                a=0.34,
            )


def _bamboo_warung(c: PlaceSceneCanvas, x: float, w: float, top_y: float, awc: str) -> None:
    gy = c.ground_y
    # Deep open-air interior shadow box with warm sunset-amber surf bar glow
    c.rect("mid_architecture", x + 10, top_y + 24, w - 20, gy - (top_y + 24), "#2B1E17")
    c.rect("lit_night", x + 14, top_y + 30, w - 28, gy - (top_y + 34), "#EBA64A", a=0.46)
    # Interior warm backlit shelving with tropical bottles & coconut stacks
    for sh_y in (top_y + 52, top_y + 66):
        c.rect("lit_night", x + 28, sh_y, w - 56, 2.0, "#4A2E1E", a=0.82)
        for bi in range(9):
            bx_s = x + 32 + bi * ((w - 66) / 9.0)
            bh_s = 6.0 + (bi % 3) * 2.2
            bcol = ["#2C6B5C", "#8C3B2B", "#D89A34", "#3E5268"][bi % 4]
            c.rect("mid_architecture", bx_s, sh_y - bh_s, 3.2, bh_s, bcol, a=0.85)
            c.rect("lit_night", bx_s, sh_y - bh_s, 3.2, bh_s, bcol, a=0.68)
    # Chalkboard menu easel mounted behind left counter
    c.rect("mid_architecture", x + 24, top_y + 44, 18, 22, "#5C3E24")
    c.rect("mid_architecture", x + 26, top_y + 46, 14, 18, "#222A28")
    c.rect("lit_night", x + 26, top_y + 46, 14, 18, "#1E2624", a=0.72)
    for li in range(4):
        c.rect("lit_night", x + 28, top_y + 49 + li * 3.8, 10 - (li % 2) * 2.4, 1.0, "#F4E8CE", a=0.65)
    # Three woven rattan dome pendant lamps hanging down from rafters
    for lpi in range(3):
        lx_p = x + 42 + lpi * ((w - 84) / 2.0)
        ly_p = top_y + 46
        c.rect("lit_night", lx_p - 0.5, top_y + 30, 1.0, 14, "#2A1B12", a=0.82)
        c.path(
            "mid_architecture",
            f"M{_r(lx_p - 7.5)},{_r(ly_p + 5)}Q{_r(lx_p)},{_r(ly_p - 7)},{_r(lx_p + 7.5)},{_r(ly_p + 5)}Z",
            "#A87842",
        )
        c.path(
            "lit_night",
            f"M{_r(lx_p - 7.5)},{_r(ly_p + 5)}Q{_r(lx_p)},{_r(ly_p - 7)},{_r(lx_p + 7.5)},{_r(ly_p + 5)}Z",
            "#5E3A1E",
            a=0.72,
        )
        c.ellipse("lit_night", lx_p, ly_p + 5.2, 4.0, 2.0, "#FFF2C2", a=0.92)
        c.glow_halo(lx_p, ly_p + 6.0, 14, "#FFE6A2", "#E89E32", 0.34)
    # Bamboo vertical structural poles & diagonal knee-braces (repeated on lit_night for sharp night silhouettes!)
    for px_b in (x + 12, x + w * 0.5 - 2.0, x + w - 16):
        c.rect("mid_architecture", px_b, top_y + 22, 4.4, gy - (top_y + 22), "#C4A05A")
        c.rect("lit_night", px_b, top_y + 22, 4.4, gy - (top_y + 22), "#6A4E2A", a=0.84)
        for n_y in range(int(top_y + 30), int(gy - 8), 14):
            c.rect("mid_architecture", px_b - 0.6, n_y, 5.6, 1.3, "#7A5B2C", a=0.70)
            c.rect("lit_night", px_b - 0.6, n_y, 5.6, 1.3, "#3D2A14", a=0.78)
    # Steep layered alang-alang woven grass thatched roof with double overhang
    c.poly(
        "mid_architecture",
        [(x - 14, top_y + 28), (x + 14, top_y - 18), (x + w - 14, top_y - 18), (x + w + 14, top_y + 28)],
        grad=lin_grad(x, top_y - 18, x, top_y + 28, "#947046", "#46321F"),
    )
    # Subtle horizontal thatch layering bands for woven texture
    for row_i in range(4):
        ry_t = top_y - 8 + row_i * 8.5
        t_inset = 10 - row_i * 5.0
        c.rect("mid_architecture", x + t_inset, ry_t, w - t_inset * 2, 1.8, "#5A4026", a=0.38)
    for th in range(22):
        tx_r = x - 8 + th * ((w + 16) / 22.0)
        c.rect("mid_architecture", tx_r, top_y + 24, 3.0, 5.8, "#6A4C2C" if th % 2 else "#3A2818")
    # Decorative bamboo ridge beam & crossed gable finials
    c.rect("mid_architecture", x + 12, top_y - 20, w - 24, 4.0, "#C8A45C")
    for fx_r, dir_f in ((x + 14, -1), (x + w - 14, 1)):
        c.poly(
            "mid_architecture",
            [(fx_r, top_y - 16), (fx_r + dir_f * 8, top_y - 26), (fx_r + dir_f * 10, top_y - 24), (fx_r + dir_f * 2, top_y - 14)],
            "#A88442",
        )
    # Scalloped surf-shack awning + warm Edison string bulbs draped under eaves
    c.scalloped_awning("mid_architecture", x + 6, top_y + 28, w - 12, 11, 8, awc, "#FAF4EA", "#1E1416")
    for bi in range(7):
        bx_b = x + 18 + bi * ((w - 36) / 6.0)
        sag = 3.5 * (1.0 - abs(bi - 3) / 3.0)
        c.ellipse("lit_night", bx_b, top_y + 40 + sag, 2.3, 2.3, "#FFF6CC", a=0.92)
        c.glow_halo(bx_b, top_y + 40 + sag, 9.5, "#FFE498", "#F2A838", 0.30)
    # Split-bamboo front counter bar (kept crisp on lit_night too!)
    c.rect("mid_architecture", x + 14, gy - 20, w - 28, 20, "#8A663C")
    c.rect("lit_night", x + 14, gy - 20, w - 28, 20, "#5C4024", a=0.86)
    for si in range(int((w - 32) // 7)):
        sx_b = x + 16 + si * 7
        c.rect("mid_architecture", sx_b, gy - 18, 2.0, 16, "#5A3F22", a=0.58)
        c.rect("lit_night", sx_b, gy - 18, 2.0, 16, "#382514", a=0.72)
    c.rect("mid_architecture", x + 11, gy - 22, w - 22, 3.2, "#D8BA7C")
    c.rect("lit_night", x + 11, gy - 22, w - 22, 3.2, "#9A7A48", a=0.84)
    # Three bamboo bar stools tucked in front of warung counter
    for sti in range(3):
        stx = x + 38 + sti * ((w - 76) / 2.0)
        c.rect("near_street", stx - 5.2, gy - 12.0, 1.8, 12.0, "#7C5A34")
        c.rect("near_street", stx + 3.4, gy - 12.0, 1.8, 12.0, "#7C5A34")
        c.rect("near_street", stx - 4.4, gy - 5.0, 8.8, 1.4, "#5E4224")
        c.ellipse("near_street", stx, gy - 12.8, 7.0, 2.2, "#D2B070")


def _tiki_torch(c: PlaceSceneCanvas, x: float, gy: float, h: float) -> None:
    c.rect("near_street", x - 1.5, gy - h, 3.0, h, "#7E5B32")
    for ni in range(3):
        c.rect("near_street", x - 2.0, gy - h * (0.28 + ni * 0.24), 4.0, 1.2, "#4E361C")
    # Woven conical bamboo torch basket
    c.poly("near_street", [(x - 4.2, gy - h - 6.0), (x + 4.2, gy - h - 6.0), (x + 2.4, gy - h + 1.0), (x - 2.4, gy - h + 1.0)], "#9A723A")
    # Soft dancing flame + amber halo
    c.path("lit_night", f"M{_r(x)},{_r(gy - h - 15.5)}Q{_r(x + 4.5)},{_r(gy - h - 10.5)},{_r(x + 2.8)},{_r(gy - h - 6.0)}L{_r(x - 2.8)},{_r(gy - h - 6.0)}Q{_r(x - 4.5)},{_r(gy - h - 10.5)},{_r(x)},{_r(gy - h - 15.5)}Z", "#FFA83E", a=0.92)
    c.ellipse("lit_night", x, gy - h - 8.5, 1.8, 2.8, "#FFF6C8", a=0.95)
    c.glow_halo(x, gy - h - 9.0, 18, "#FFD680", "#EA762C", 0.34)


def _surfer_silhouette(c: PlaceSceneCanvas, x: float, y: float, facing: int) -> None:
    # Subtle distant surfer standing/popping on a longboard inside the swell
    c.ellipse("mid_water", x, y + 1.6, 8.8, 1.6, "#1E2632", a=0.82)
    c.path(
        "mid_water",
        f"M{_r(x - 1.5)},{_r(y + 1.2)}L{_r(x - 0.8 + facing * 1.4)},{_r(y - 6.0)}"
        f"L{_r(x + 1.6 + facing * 1.0)},{_r(y - 5.4)}L{_r(x + 2.0)},{_r(y + 1.2)}Z",
        "#1E2430",
        a=0.84,
    )
    c.ellipse("mid_water", x + facing * 1.0, y - 7.8, 1.7, 1.7, "#1E2430", a=0.84)


def _draw_sky_and_surf(c: PlaceSceneCanvas) -> None:
    # Smooth, continuous Indian Ocean sunset gradient — zero hard oval edge!
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 196, grad=lin_grad(0, 0, 0, 196, "#1B2452", "#FA9A5E", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 140, grad=lin_grad(0, 56, 0, 196, "#C4546E", "#FFE2A0", 0.0, 0.44))
    # Soft circular sunset glow safely contained inside canvas (no clipped elliptical rim!)
    c.ellipse("sky_haze", 480, 128, 150, 150, grad=rad_grad(480, 128, 150, "#FFF6D8", "#F48A58", 0.42, 0.0))
    c.ellipse("sky_haze", 480, 128, 30, 30, grad=rad_grad(480, 128, 30, "#FFFCE8", "#FFD078", 0.94, 0.0))
    c.cirrus_streak(150, 26, 200, 3.0, "#FFE4BC", 0.28)
    c.cirrus_streak(736, 20, 196, 3.0, "#F6B8C8", 0.26)
    c.cirrus_streak(480, 44, 156, 2.2, "#FFDCA8", 0.24)
    c.cumulus_bank(262, 54, 168, 14, "#644272", "#CC7284", "#FFE4B0", a=0.40, seed=45)
    c.cumulus_bank(704, 48, 174, 14, "#543868", "#BC6678", "#FCD6A4", a=0.40, seed=79)
    # Soaring Indian Ocean reef terns across coral dusk
    for bx, by, sc in [(342, 74, 1.0), (362, 68, 0.8), (378, 78, 0.72), (598, 66, 0.92), (618, 72, 0.74)]:
        c.path("sky_haze", f"M{_r(bx - 7 * sc)},{_r(by)}Q{_r(bx - 3 * sc)},{_r(by - 4 * sc)},{_r(bx)},{_r(by - 0.6 * sc)}Q{_r(bx + 3 * sc)},{_r(by - 4 * sc)},{_r(bx + 7 * sc)},{_r(by)}Q{_r(bx + 3 * sc)},{_r(by - 1.8 * sc)},{_r(bx)},{_r(by + 1.0 * sc)}Q{_r(bx - 3 * sc)},{_r(by - 1.8 * sc)},{_r(bx - 7 * sc)},{_r(by)}Z", "#382842", a=0.64)
    mx, my = 862.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF8E2",
        a=0.94,
    )
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    for i in range(54):
        sx = 16 + ((i * 233 + (i % 7) * 39 + 15) % 928)
        sy = 5 + ((i * 31 + (i // 3) * 19 + (i % 5) * 6) % 52)
        r = 1.35 if i % 4 == 0 else 0.92
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.86 if i % 2 else 0.48)

    # Distant stepped emerald Balinese subak rice-terrace coastal headlands
    c.path("far_horizon", "M0,180Q110,148,228,158Q294,164,344,180L0,180Z", "#3A6446", a=0.88)
    c.path("far_horizon", "M0,180Q90,160,188,166Q256,170,312,180Z", "#2B4D36", a=0.72)
    c.path("far_horizon", "M628,180Q714,158,826,156Q904,154,960,168L960,180Z", "#345A40", a=0.88)
    for ti in range(4):
        c.path("far_horizon", f"M{_r(20 + ti * 12)},{_r(160 + ti * 4.5)}Q110,{_r(154 + ti * 4.5)},{_r(218 - ti * 6)},{_r(164 + ti * 4.0)}L{_r(218 - ti * 6)},{_r(166 + ti * 4.0)}Q110,{_r(156 + ti * 4.5)},{_r(20 + ti * 12)},{_r(162 + ti * 4.5)}Z", "#6A9660", a=0.42)
        c.path("far_horizon", f"M{_r(700 + ti * 10)},{_r(164 + ti * 3.8)}Q824,{_r(158 + ti * 3.8)},954,{_r(166 + ti * 3.8)}L954,{_r(168 + ti * 3.8)}Q824,{_r(160 + ti * 3.8)},{_r(700 + ti * 10)},{_r(166 + ti * 3.8)}Z", "#628C58", a=0.40)

    # Sculpted Pura Tanah Lot volcanic sea-stack & 3-tier Meru shrine standing clear of palms!
    c.poly(
        "mid_landmark",
        [(300, 182), (308, 166), (320, 158), (340, 154), (364, 155), (378, 164), (388, 182)],
        grad=lin_grad(300, 154, 388, 182, "#4B444E", "#26242C"),
    )
    c.poly("mid_landmark", [(312, 174), (322, 162), (342, 160), (330, 178)], "#685862", a=0.52)
    # Lush cliff-top frangipani/scrub tuft & stepped stone shrine plinth
    for fx_s, fy_s, rx_s, ry_s in [(318, 157, 7, 3.6), (365, 155, 8, 3.8), (332, 154, 6, 3.0)]:
        c.ellipse("mid_landmark", fx_s, fy_s, rx_s, ry_s, "#32583D")
    c.rect("mid_landmark", 334, 149, 26, 6, "#5C5456")
    # 3-tier thatched ijuk Meru tower + smaller flanking shrine
    for tier in range(3):
        tw = 22 - tier * 5.2
        ty = 148 - tier * 7.2
        c.poly("mid_landmark", [(347 - tw * 0.5, ty), (347, ty - 7.8), (347 + tw * 0.5, ty)], "#24222A")
        c.rect("mid_landmark", 347 - tw * 0.34, ty, tw * 0.68, 2.2, "#4E4246")
    c.rect("mid_landmark", 346.2, 121, 1.6, 4.5, "#D8A852")
    # Tiny warm shrine lamp glow at dusk
    c.ellipse("lit_night", 347, 146.5, 2.2, 1.8, "#FFE28E", a=0.90)
    c.glow_halo(347, 146.5, 11, "#FFD880", "#E88430", 0.36)
    # Second mini shrine on shoulder of sea stack
    c.poly("mid_landmark", [(322, 151), (328, 143), (334, 151)], "#24222A")
    c.rect("mid_landmark", 325, 151, 6, 4, "#4A444A")
    # Crashing white reef spray at Tanah Lot sea-stack base!
    for sp_x, sp_y, sp_rx in [(304, 180, 12), (324, 181, 15), (352, 180, 16), (380, 181, 13), (394, 182, 8)]:
        c.ellipse("mid_landmark", sp_x, sp_y, sp_rx, 2.8, "#F8F4EC", a=0.72)

    # Distant rolling headland coconut silhouettes for Bali depth
    for hx_p, hy_p, hh_p in [(104, 160, 22), (146, 158, 19), (748, 158, 20), (804, 156, 24), (866, 156, 21)]:
        c.rect("mid_landmark", hx_p - 0.8, hy_p - hh_p, 1.6, hh_p, "#2B4634")
        for dx_h, dy_h in [(-7, -3), (7, -3), (-5, 3), (5, 3), (0, -7)]:
            c.path("mid_landmark", f"M{_r(hx_p)},{_r(hy_p - hh_p)}Q{_r(hx_p + dx_h * 0.6)},{_r(hy_p - hh_p + dy_h - 3)},{_r(hx_p + dx_h)},{_r(hy_p - hh_p + dy_h)}Q{_r(hx_p + dx_h * 0.4)},{_r(hy_p - hh_p + dy_h * 0.3)},{_r(hx_p)},{_r(hy_p - hh_p + 1.0)}Z", "#2B4634")

    # Rolling emerald-cobalt Indian Ocean swells (drawn cleanly behind beachfront warungs!)
    c.rect("mid_water", 0, 178, PLACE_VB_W, 56, grad=lin_grad(0, 178, 0, 234, "#1C748C", "#0D3A4E"))
    # Organic tapering golden sunset shimmer ribbons instead of stiff trapezoid!
    for si in range(28):
        sy_r = 181 + si * 1.85
        spread = 22 + si * 2.5
        jit = (((si * 2654435761) >> 14) % 19) - 9
        w_r = spread * (0.55 + (si % 3) * 0.22)
        c.rect("mid_water", 480 + jit - w_r * 0.5, sy_r, w_r, 1.4, "#FFE8AE" if si % 2 == 0 else "#FFB474", a=0.46 - si * 0.008)
    for gi in range(220):
        hx = ((gi * 2654435761) >> 14) & 0xFFFF
        hy = (((gi + 61) * 2246822519) >> 14) & 0xFFFF
        gx_w = 10 + (hx % 940)
        gy_w = 182 + (hy % 46)
        c.rect("mid_water", gx_w, gy_w, 12 + (gi % 4) * 6, 1.2, "#CCF2F8" if gi % 2 else "#FFE2A2", a=0.38)
    # Curling glass-green Echo Beach surf wave barrels & foaming lips (on mid_water — NEVER slicing warungs!)
    for wy_b, ph, h_w in [(196, 0, 6.5), (211, 64, 5.8)]:
        c.path(
            "mid_water",
            f"M-10,{wy_b + 3}Q{150 + ph},{wy_b - h_w},340,{wy_b + 1}T720,{wy_b - h_w * 0.7}T970,{wy_b + 1}"
            f"L970,{wy_b + 7}T720,{wy_b + 2}T340,{wy_b + 6}Q{150 + ph},{wy_b - 1},-10,{wy_b + 7}Z",
            "#2A8E9C",
            a=0.86,
        )
        c.path(
            "mid_water",
            f"M-10,{wy_b}Q{150 + ph},{wy_b - h_w - 1},340,{wy_b}T720,{wy_b - h_w * 0.7 - 1}T970,{wy_b}"
            f"L970,{wy_b + 3.2}T720,{wy_b - h_w * 0.7 + 2.4}T340,{wy_b + 3.2}Q{150 + ph},{wy_b - h_w + 2.6},-10,{wy_b + 3.2}Z",
            "#FAF8F2",
            a=0.84,
        )
    # Two distant surfers enjoying the sunset lineup
    _surfer_silhouette(c, 422, 198, 1)
    _surfer_silhouette(c, 544, 206, -1)
    # Soft shoreline swash lap resting along volcanic black sand edge
    c.path("mid_water", "M0,224Q210,217,480,226T960,222L960,236L0,236Z", "#D8EEF2", a=0.64)


def _draw_warungs_boards_and_black_sand(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    _bamboo_warung(c, 8, 178, 134, "#1C7A82")
    _bamboo_warung(c, 774, 178, 134, "#D65A42")

    # Leaning Canggu coconut palms framing the sunset lineup
    _palm_tree(c, "near_street", 216, gy - 2, 118, 15)
    _palm_tree(c, "near_street", 284, gy - 2, 92, -13)
    _palm_tree(c, "near_street", 676, gy - 2, 96, 13)
    _palm_tree(c, "near_street", 744, gy - 2, 120, -15)

    # Overhead warm Edison string lights connecting each warung to nearest coconut palm!
    for x0, y0, x1, y1 in [(186, 162, 224, 178), (774, 162, 736, 178)]:
        c.path("near_street", f"M{x0},{y0}Q{(x0 + x1) * 0.5},{(y0 + y1) * 0.5 + 10},{x1},{y1}", "#2E241E", a=0.68)
        for bi in range(4):
            t = (bi + 1) / 5.0
            lx_s = x0 + (x1 - x0) * t
            ly_s = y0 + (y1 - y0) * t + 10 * 4.0 * t * (1.0 - t)
            c.ellipse("lit_night", lx_s, ly_s + 1.8, 2.0, 2.2, "#FFF4C2", a=0.92)
            c.glow_halo(lx_s, ly_s + 2.0, 8, "#FFE296", "#F09C34", 0.30)

    # Bamboo tiki torches lining the beach club perimeter!
    for tx_t, th_t in [(312, 34), (478, 30), (648, 34)]:
        _tiki_torch(c, tx_t, gy - 1.0, th_t)

    # Colorful retro longboard surfboards stuck upright in volcanic black sand!
    for sbx, scol, tilt, stripe in [
        (246, "#F26444", -3.0, "#FAF6EE"),
        (258, "#24A8B2", 2.5, "#FFE07C"),
        (344, "#F6C236", -2.2, "#C84232"),
        (616, "#E8507E", 2.4, "#FAF6EE"),
        (702, "#56B86C", -2.5, "#FFE8A8"),
        (714, "#F28434", 3.0, "#244A64"),
    ]:
        c.path(
            "near_street",
            f"M{_r(sbx - 3.9)},{_r(gy)}Q{_r(sbx - 4.7 + tilt * 0.5)},{_r(gy - 21)},{_r(sbx + tilt)},{_r(gy - 34)}"
            f"Q{_r(sbx + 4.7 + tilt * 0.5)},{_r(gy - 21)},{_r(sbx + 3.9)},{_r(gy)}Z",
            scol,
        )
        c.rect("near_street", sbx - 0.55 + tilt * 0.3, gy - 30, 1.1, 28, stripe, a=0.78)
        c.ellipse("near_street", sbx + tilt * 0.5, gy - 18, 2.8, 0.8, stripe, a=0.45)

    # Boho woven rattan beanbags & fringed low bamboo sunset umbrellas!
    for bx_u, ucol in [(394, "#E8A632"), (566, "#1C7A82")]:
        c.rect("near_street", bx_u - 1.2, gy - 29, 2.4, 29, "#6A4C34")
        c.path("near_street", f"M{_r(bx_u - 25)},{_r(gy - 23)}Q{_r(bx_u)},{_r(gy - 39)},{_r(bx_u + 25)},{_r(gy - 23)}Z", ucol)
        c.path("near_street", f"M{_r(bx_u - 10)},{_r(gy - 23)}Q{_r(bx_u)},{_r(gy - 39)},{_r(bx_u + 10)},{_r(gy - 23)}Z", "#FAF6EE", a=0.90)
        for fi_u in range(9):
            c.rect("near_street", bx_u - 23 + fi_u * 5.6, gy - 23, 2.4, 2.6, "#FAF2E4", a=0.80)
        # Low wooden pallet beach table between each beanbag pair
        c.rect("near_street", bx_u - 7.5, gy - 6.0, 15, 2.2, "#A87C4C")
        c.rect("near_street", bx_u - 6.0, gy - 4.0, 1.8, 4.0, "#6E4E2E")
        c.rect("near_street", bx_u + 4.2, gy - 4.0, 1.8, 4.0, "#6E4E2E")
        c.ellipse("near_street", bx_u, gy - 7.6, 2.4, 2.2, "#548244")
        for dx_bb, bcol in [(-16, "#C84B3E"), (16, "#245C78")]:
            c.ellipse("near_street", bx_u + dx_bb, gy - 5.2, 9.4, 5.2, bcol)
            c.ellipse("near_street", bx_u + dx_bb, gy - 7.2, 6.2, 2.2, "#FAF4E8", a=0.34)

    # Weathered driftwood log & fallen frangipani blossoms along high-tide line
    c.path("near_street", f"M428,{gy + 4}Q452,{gy + 1},474,{gy + 5}L472,{gy + 8}Q450,{gy + 4.5},427,{gy + 7.5}Z", "#827060")
    c.path("near_street", f"M498,{gy + 5}Q516,{gy + 2.5},536,{gy + 6}L534,{gy + 8.5}Q516,{gy + 5},496,{gy + 8}Z", "#6E5D4E")
    for fx_b, fy_b in [(196, gy + 12), (268, gy + 18), (692, gy + 14), (760, gy + 16), (434, gy + 10)]:
        c.ellipse("near_street", fx_b, fy_b, 2.2, 1.4, "#FFFDF6", a=0.88)
        c.ellipse("near_street", fx_b, fy_b, 0.9, 0.7, "#F4B428", a=0.92)

    # Signature glowing warm volcanic-slate BLACK SAND Canggu beach foreground!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#6E6866", "#3C383A"))
    # Wet mirror-dark volcanic sheen band along the surf edge
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 12, grad=lin_grad(0, gy, 0, gy + 12, "#28363E", "#5A5454"), a=0.58)
    for ri in range(13):
        ry_d = gy + 12 + ri * 5.6
        amp = 2.0 + (ri % 3) * 0.85
        phase = (ri * 61) % 140
        c.path(
            "ground_surface",
            f"M-10,{_r(ry_d)}Q{_r(160 + phase * 0.4)},{_r(ry_d - amp)},{_r(360 + phase * 0.2)},{_r(ry_d + amp * 0.6)}"
            f"T{_r(720)},{_r(ry_d - amp * 0.5)}T970,{_r(ry_d + amp * 0.4)}"
            f"L970,{_r(ry_d + 2.0)}T{_r(720)},{_r(ry_d - amp * 0.5 + 2.0)}"
            f"T{_r(360 + phase * 0.2)},{_r(ry_d + amp * 0.6 + 2.0)}Q{_r(160 + phase * 0.4)},{_r(ry_d - amp + 2.0)},-10,{_r(ry_d + 2.0)}Z",
            "#B8AA9E" if ri % 2 == 0 else "#282428",
            a=0.22,
        )
    # Fine shimmering volcanic quartz mica grains & scattered dark pebbles
    for gi in range(560):
        hx = ((gi * 2654435761) >> 14) & 0xFFFF
        hy = (((gi + 131) * 2246822519) >> 14) & 0xFFFF
        c.rect("ground_surface", 4 + (hx % 952), gy + 2 + (hy % 84), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#EADCD2" if gi % 2 else "#1C1A1E", a=0.28)
    for si in range(28):
        hx = ((si * 3266489917) >> 14) & 0xFFFF
        hy = (((si + 43) * 668265263) >> 14) & 0xFFFF
        c.ellipse("ground_surface", 24 + (hx % 912), gy + 8 + (hy % 72), 2.6, 1.5, "#F2C6B8" if si % 2 else "#DCE8EC", a=0.58)
    # Subtle warm pool of twilight reflection cast by warungs onto damp sand
    for wx_p in (98, 862):
        c.ellipse("ground_surface", wx_p, gy + 16, 72, 12, grad=rad_grad(wx_p, gy + 16, 72, "#E8A44E", "#4E3A30", 0.24, 0.0))


def build_canggu() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "id/bali/canggu",
        "Canggu",
        "Echo Beach · Black Sand · Bamboo Warungs · Surfboards",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_surf(c)
    _draw_warungs_boards_and_black_sand(c)
    return c.to_scene_dict()
