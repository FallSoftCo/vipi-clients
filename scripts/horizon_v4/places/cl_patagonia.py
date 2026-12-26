"""#084 Patagonia, Chile — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Torres del Paine & Lago Pehoé Alpenglow (shard-02):
  - Sweeping southern Andean dusk with dramatic lenticular cloud bands,
    alpenglow peach-crimson-indigo gradient, crescent moon & 32 Blue Hour stars
  - Hero landmark: Iconic sheer granite monolith spires of TORRES DEL PAINE
    & snow-dusted jagged Cuernos del Paine ridges glowing fiery rose-amber
    over the electric-turquoise glacial waters of LAGO PEHOÉ!
  - Left architecture: Gale-resistant Patagonian timber & zinc ESTANCIA
    REFUGIO lodge with stone chimney smoke wisp, glowing hearth windows,
    stacked split lenga firewood & brass porch lantern
  - Right architecture: Steep A-frame cedar MIRADOR BOATHOUSE & MATE CAFÉ
    with glowing recessed windows, painted moss shutters & red wind sock
  - Foreground: Wind-swept golden coirón steppe grass, sculpted lenga
    trees, wild purple Patagonian lupines, slate boulders & cedar/stone
    sendero boardwalk trail!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _lenga_tree(c: PlaceSceneCanvas, x: float, gy: float, h: float, lean: float, seed: int) -> None:
    tx, ty = x + lean, gy - h
    # Wind-swept Patagonian lenga beech trunk (perpendicular width, zero vertical collapse!)
    left_pts = []
    right_pts = []
    for i in range(9):
        t = i / 8.0
        mt = 1.0 - t
        cx_t = x + lean * 0.25
        cy_t = gy - h * 0.55
        px = mt * mt * x + 2 * mt * t * cx_t + t * t * tx
        py = mt * mt * (gy + 1) + 2 * mt * t * cy_t + t * t * ty
        half = (7.2 + (2.6 - 7.2) * t) * 0.5
        left_pts.append((px - half, py))
        right_pts.append((px + half, py))
    c.poly("near_street", left_pts + list(reversed(right_pts)), "#4F3B32")
    # Wind-sheared layered foliage pads streaming downwind (rightward!)
    pads = [
        (tx - 6, ty + 14, 18, 8, "#284B3E"),
        (tx + 12, ty + 10, 22, 9, "#37634E"),
        (tx + 2, ty + 2, 20, 8.5, "#4E7F5E"),
        (tx + 18, ty + 2, 16, 7.5, "#74A26E"),
        (tx + 10, ty - 6, 13, 6.2, "#A8BA78" if seed % 2 == 0 else "#C47D4E"),
    ]
    for cx_p, cy_p, rx, ry, col in pads:
        c.ellipse("near_street", cx_p, cy_p, rx, ry, col, a=0.96)


def _draw_sky_torres_and_lago(c: PlaceSceneCanvas) -> None:
    wl, gy = 176.0, c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, wl + 4, grad=lin_grad(0, 0, 0, wl + 4, "#1C295A", "#F89A6C", 0.0, 0.96))
    c.rect("sky_haze", 0, 62, PLACE_VB_W, 118, grad=lin_grad(0, 62, 0, wl + 4, "#C65466", "#FFDBA0", 0.0, 0.42))
    c.ellipse("sky_haze", 478, 134, 218, 118, grad=rad_grad(478, 134, 218, "#FFF4CE", "#E86E58", 0.56, 0.0))
    # Iconic Patagonian sculpted wavy lenticular saucer clouds backlit apricot-rose!
    for cx_l, cy_l, rx_l, ry_l, col_t, col_b in [
        (336, 48, 88, 9.0, "#6E5A88", "#F8BA96"),
        (596, 38, 106, 10.0, "#5A5284", "#F6B494"),
        (468, 66, 62, 6.8, "#8E6488", "#FFD8A8"),
    ]:
        c.path(
            "sky_haze",
            f"M{_r(cx_l - rx_l)},{_r(cy_l + 1.5)}"
            f"Q{_r(cx_l - rx_l * 0.48)},{_r(cy_l - ry_l * 1.35)},{_r(cx_l)},{_r(cy_l - ry_l * 0.85)}"
            f"Q{_r(cx_l + rx_l * 0.50)},{_r(cy_l - ry_l * 1.25)},{_r(cx_l + rx_l)},{_r(cy_l + 1.0)}"
            f"Q{_r(cx_l + rx_l * 0.35)},{_r(cy_l + ry_l * 0.85)},{_r(cx_l - rx_l)},{_r(cy_l + 1.5)}Z",
            col_t,
            a=0.56,
        )
        c.path(
            "sky_haze",
            f"M{_r(cx_l - rx_l * 0.86)},{_r(cy_l + 1.8)}"
            f"Q{_r(cx_l)},{_r(cy_l - ry_l * 0.15)},{_r(cx_l + rx_l * 0.86)},{_r(cy_l + 1.6)}"
            f"Q{_r(cx_l)},{_r(cy_l + ry_l * 0.90)},{_r(cx_l - rx_l * 0.86)},{_r(cy_l + 1.8)}Z",
            col_b,
            a=0.58,
        )
    mx, my = 864.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.8)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.8)}"
        f"Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.8)}Z",
        "#FFF6DC",
        a=0.92,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2BE86", 0.28)
    for bx, by, s in [(396, 56, 0.72), (424, 46, 0.54)]:
        c.path(
            "sky_haze",
            f"M{_r(bx - 8 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.5 * s)}"
            f"Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 8 * s)},{_r(by)}"
            f"Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}"
            f"Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 8 * s)},{_r(by)}Z",
            "#32263C",
            a=0.72,
        )
    for i in range(34):
        sx = 18 + ((i * 223 + (i % 5) * 41 + 13) % 924)
        sy = 6 + ((i * 39 + (i // 3) * 19 + (i % 7) * 5) % 48)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.84 if i % 2 else 0.48)

    # Distant blue Andean glacier range flanking the main granite massif
    c.path("far_horizon", f"M218,{wl}L268,128L312,144L356,118L406,142L568,136L622,108L678,138L746,{wl}Z", "#556880", a=0.88)
    c.poly("far_horizon", [(268, 128), (288, 138), (262, 146)], "#E6EEF2", a=0.68)
    c.poly("far_horizon", [(622, 108), (646, 126), (610, 128)], "#E6EEF2", a=0.68)

    # HERO LANDMARK: Iconic jagged three-spired granite TORRES DEL PAINE (x=308..646)!
    c.poly(
        "mid_landmark",
        [(304, wl), (336, 134), (362, 114), (382, 102), (398, 62), (408, 42), (414, 52), (421, 48), (428, 88), (446, 98), (456, 56), (465, 28), (473, 40), (480, 34), (489, 86), (506, 94), (522, 60), (532, 46), (540, 58), (558, 110), (586, 126), (618, 146), (650, wl)],
        grad=lin_grad(330, 28, 620, wl, "#766D7A", "#3B4152"),
    )
    # Fiery crimson-amber sunlit alpenglow western crag faces + shadowed slate eastern planes
    c.poly("mid_landmark", [(398, 62), (408, 42), (414, 52), (412, 98), (388, 114)], "#E88E6E", a=0.92)
    c.poly("mid_landmark", [(456, 56), (465, 28), (473, 40), (472, 106), (446, 114)], "#F4A076", a=0.94)
    c.poly("mid_landmark", [(522, 60), (532, 46), (536, 62), (534, 116), (510, 120)], "#E2866A", a=0.90)
    # Continuous glacial snow apron & blue-shadowed ridge couloirs clinging naturally to the massif saddles!
    c.poly(
        "mid_landmark",
        [(334, 136), (362, 114), (382, 118), (396, 132), (424, 116), (446, 128), (470, 118), (492, 132), (518, 120), (546, 134), (586, 126), (618, 146), (598, 158), (552, 150), (510, 158), (464, 146), (416, 158), (370, 148), (324, 156)],
        "#E4ECF2",
        a=0.72,
    )
    for pts in [
        [(362, 114), (382, 118), (396, 132), (370, 148), (350, 138)],
        [(424, 116), (446, 128), (464, 146), (416, 158), (408, 136)],
        [(492, 132), (518, 120), (546, 134), (510, 158), (484, 142)],
        [(546, 134), (586, 126), (598, 158), (552, 150)],
    ]:
        c.poly("mid_landmark", pts, "#9FB4C8", a=0.58)
    # Cuernos dark-granite striated bands & rock texture flecks
    for fi in range(118):
        fx = 336 + ((fi * 23) % 256)
        fy = 104 + ((fi * 13) % 62)
        c.rect("mid_landmark", fx, fy, 4.2, 1.4, "#F0B698" if fi % 3 == 0 else "#DCE6EE" if fi % 5 == 0 else "#2E3240", a=0.34)
    # Pine/moraine foothills framing Lago Pehoé shore
    for i in range(114):
        fx = 224 + ((i * 39 + (i // 5) * 19) % 518)
        fy = wl - 6 + ((i * 7) % 8)
        c.ellipse("mid_landmark", fx, fy, 8.0 + (i % 3) * 2.8, 3.8 + (i % 2) * 1.4, "#2C4D46" if i % 2 else "#3D6256", a=0.90)
    c.cirrus_streak(478, 154, 240, 4.8, "#FCECE4", 0.24)

    # Electric-turquoise glacial LAGO PEHOÉ (280 shimmering wave glints + wooden pier!)
    c.rect("mid_water", 218, wl, 530, gy - wl, grad=lin_grad(218, wl, 218, gy, "#1D7F9C", "#134C64"))
    for i in range(14):
        c.wave_glint("mid_water", 478 + ((i * 7) % 15) - 7, wl + 4 + i * 3.5, 138 - i * 5.8, 1.8, "#FFDFAA", 0.46 - i * 0.025)
    for i in range(360):
        c.wave_glint("mid_water", 224 + ((i * 79) % 514), wl + 3 + ((i * 17) % 48), 7 + (i % 4) * 5, 0.95, "#A8ECF4", 0.28 + (i % 3) * 0.06)
    # Subtle rose-gold tower reflection slivers in glacial water
    for rx, rw in [(414, 10), (470, 14), (534, 9)]:
        for ri in range(6):
            c.wave_glint("mid_water", rx, wl + 7 + ri * 5.5, rw - ri * 0.8, 1.4, "#F2A884", 0.34 - ri * 0.04)
    # Wooden rustic lakeside pier stretching from right shore!
    c.rect("mid_water", 618, gy - 12, 88, 3.6, "#6E523A")
    for px_p in range(626, 706, 18):
        c.rect("mid_water", px_p, gy - 9, 3.2, 10, "#4E3828")


def _draw_refugio_and_boathouse(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Left: Patagonian timber & corrugated-zinc ESTANCIA REFUGIO Lodge (x=10..236)
    bx, bw, btop = 10.0, 226.0, 104.0
    # Warm stone chimney + gentle wood-smoke curl!
    c.rect("mid_architecture", bx + 30, btop - 48, 22, 52, "#6E6A66")
    for si in range(6):
        c.rect("mid_architecture", bx + 32 + (si % 2) * 8, btop - 44 + si * 7, 8, 5, "#8E8A84", a=0.58)
    for cx_s, cy_s, rx_s in [(bx + 44, btop - 56, 7), (bx + 54, btop - 64, 9), (bx + 68, btop - 71, 11)]:
        c.ellipse("sky_haze", cx_s, cy_s, rx_s, rx_s * 0.56, "#F6EEE6", a=0.34)
    # Steep gale-resistant zinc gable roof!
    c.poly("mid_architecture", [(bx - 8, btop + 4), (bx + bw * 0.5, btop - 34), (bx + bw + 8, btop + 4)], grad=lin_grad(bx, btop - 34, bx, btop + 4, "#4A5A66", "#2E3A44"))
    for ri in range(18):
        tx_r = bx + 4 + ri * 12.2
        c.rect("mid_architecture", tx_r, btop - 10, 1.4, 13, "#708492", a=0.45)
    # Horizontal honey-cedar board siding + weathered woodgrain flecks
    c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, "#9E6E48", "#744D32"))
    for wy in range(int(btop) + 8, int(gy), 9):
        c.rect("mid_architecture", bx, wy, bw, 1.1, "#4E3422", a=0.40)
    for fi in range(64):
        c.rect("mid_architecture", bx + 6 + ((fi * 29) % 212), btop + 6 + ((fi * 17) % 112), 4.4, 1.2, "#C8986E" if fi % 2 else "#4E3220", a=0.28)
    # Dark slate stone plinth base & stacked split lenga firewood bay!
    c.rect("mid_architecture", bx, gy - 16, bw, 16, "#5C5A58")
    for si in range(28):
        c.rect("mid_architecture", bx + 4 + ((si * 19) % 214), gy - 14 + ((si * 7) % 10), 6.5, 3.6, "#7A7672" if si % 2 else "#464442", a=0.52)
    for fy_w in range(int(gy) - 18, int(gy) - 4, 4):
        for fx_w in range(int(bx) + 14, int(bx) + 64, 6):
            c.ellipse("mid_architecture", fx_w, fy_w, 2.6, 2.0, "#C69A6C" if (fx_w + fy_w) % 2 else "#9C7046")
    # Cozy recessed hearth windows & timber lodge door
    for wx in (bx + 26, bx + 84, bx + 150):
        ww = 42.0 if wx == bx + 84 else 38.0
        c.rect("mid_architecture", wx - 3, btop + 22, ww + 6, 42, "#EAE0CE")
        c.rect("mid_architecture", wx, btop + 25, ww, 36, "#2A363E")
        c.rect("mid_architecture", wx + ww * 0.5 - 0.8, btop + 25, 1.6, 36, "#4A5860")
        c.rect("mid_architecture", wx, btop + 42, ww, 1.6, "#4A5860")
        c.rect("lit_night", wx + 1.5, btop + 26.5, ww - 3, 33, "#FFE096", a=0.84)
        c.rect("lit_night", wx + ww * 0.5 - 0.8, btop + 26, 1.6, 34, "#4A3222", a=0.90)
        c.rect("lit_night", wx + 1, btop + 42, ww - 2, 1.6, "#4A3222", a=0.90)
    # Recessed porch lantern & grounded lodge entry door
    for layer_name in ("mid_architecture", "lit_night"):
        c.rect(layer_name, bx + 196, gy - 58, 24, 56, "#2E544C")
        c.rect(layer_name, bx + 200, gy - 52, 16, 22, "#FFE6A2", a=0.84)
    c.ellipse("lit_night", bx + 192, gy - 44, 3.0, 3.2, "#FFF4C4", a=0.96)
    c.glow_halo(bx + 192, gy - 44, 11, "#FFE498", "#E89242", 0.30)

    # 2. Right: Steep A-frame cedar MIRADOR BOATHOUSE & MATE CAFÉ (x=742..948)
    mx, mw, mtop = 742.0, 206.0, 96.0
    c.poly("mid_architecture", [(mx - 10, gy), (mx + mw * 0.5, mtop - 48), (mx + mw + 10, gy)], grad=lin_grad(mx, mtop - 48, mx + mw, gy, "#384B56", "#222E38"))
    # Recessed honey-timber A-frame gable facade + glowing panoramic triangular window!
    c.poly("mid_architecture", [(mx + 12, gy), (mx + mw * 0.5, mtop - 24), (mx + mw - 12, gy)], grad=lin_grad(mx, mtop - 24, mx + mw, gy, "#B68052", "#845836"))
    c.poly("mid_architecture", [(mx + 42, gy - 58), (mx + mw * 0.5, mtop - 8), (mx + mw - 42, gy - 58)], "#24343C")
    c.poly("lit_night", [(mx + 45, gy - 60), (mx + mw * 0.5, mtop - 3), (mx + mw - 45, gy - 60)], "#FFDF92", a=0.84)
    c.rect("mid_architecture", mx + mw * 0.5 - 1.2, mtop - 8, 2.4, 52, "#463022")
    c.rect("mid_architecture", mx + 54, gy - 84, 98, 2.2, "#463022")
    c.rect("lit_night", mx + mw * 0.5 - 1.2, mtop - 4, 2.4, 48, "#463022", a=0.90)
    c.rect("lit_night", mx + 54, gy - 84, 98, 2.2, "#463022", a=0.90)
    # Mate café counter bay + painted moss shutters + hanging Edison pendants
    c.rect("mid_architecture", mx + 34, gy - 52, mw - 68, 52, "#241D1B")
    for layer_name in ("mid_architecture", "lit_night"):
        c.rect(layer_name, mx + 36, gy - 50, mw - 72, 36, "#5E4632" if layer_name == "mid_architecture" else "#FFD888", a=0.82)
        for bi, bcol in enumerate(["#42845A", "#D49B4E", "#C84B3E", "#FAF0DC"]):
            c.rect(layer_name, mx + 46 + bi * 14, gy - 26, 8, 9, bcol, rx=1.2)
        c.rect(layer_name, mx + 122, gy - 46, 26, 32, "#2E5A4E")
        c.rect(layer_name, mx + 126, gy - 42, 18, 18, "#FFE8A8", a=0.86)
        c.rect(layer_name, mx + 36, gy - 14, mw - 72, 14, "#4A3424" if layer_name == "mid_architecture" else "#38261A")
    for lp_x in (mx + 62, mx + 98):
        c.rect("lit_night", lp_x - 0.6, gy - 50, 1.2, 8.5, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 40.5, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 40.5, 10, "#FFE498", "#E89242", 0.30)
    # Red wind-sock pole fluttering cleanly above the open lakeshore!
    c.rect("near_street", 684, mtop + 38, 2.2, gy - (mtop + 38), "#3C3E44")
    c.poly("near_street", [(686, mtop + 40), (708, mtop + 44), (706, mtop + 50), (686, mtop + 48)], "#D8483E")
    c.rect("near_street", 693, mtop + 41.8, 3.6, 6.8, "#FAF4EA")


def _draw_sendero_flora_and_lamps(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Hand-laid Patagonian cedar boardwalk & slate gravel SENDERO trail!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#8B7D6C", "#5E5346"))
    # Central weathered cedar plank boardwalk spanning the vista
    c.rect("ground_surface", 0, gy + 16, PLACE_VB_W, 38, "#6E5540")
    for pi in range(52):
        px = pi * 18.8
        c.rect("ground_surface", px + 1.0, gy + 17.5, 16.4, 35.0, "#8C6D50" if pi % 3 else "#7A5D42" if pi % 2 else "#967658", rx=1.0)
        for ny_n in (gy + 22, gy + 48):
            c.ellipse("ground_surface", px + 4.0, ny_n, 0.9, 0.9, "#3A2C22", a=0.72)
            c.ellipse("ground_surface", px + 14.5, ny_n, 0.9, 0.9, "#3A2C22", a=0.72)
    # Golden wind-swept coirón tussock steppe grass tufts & granite gravel flecks
    for i in range(520):
        fx = 4 + ((i * 67 + (i // 13) * 23) % 952)
        fy = gy + 2 + ((i * 31 + (i // 17) * 11) % 82)
        col = "#D6B676" if fy < gy + 16 or fy > gy + 54 else "#4A3828"
        c.rect("ground_surface", fx, fy, 1.8 if col == "#D6B676" else 1.4, 1.0, col, a=0.34 if col == "#D6B676" else 0.22)
    # Scattered slate trail stones edging the cedar boardwalk
    for si in range(36):
        sx = 12 + ((si * 53 + (si // 4) * 19) % 936)
        sy = gy + 58 + (si % 3) * 7
        c.ellipse("ground_surface", sx, sy, 4.2 + (si % 3) * 1.4, 2.2 + (si % 2) * 0.8, "#6E6A64" if si % 2 else "#847E76", a=0.78)
    # Wild purple/pink Patagonian lupine clusters bordering the boardwalk!
    for lx in (38, 124, 294, 368, 548, 612, 706, 868, 922):
        for si in range(4):
            sx = lx + si * 5.2 - 8
            sh = 9.0 + (si % 2) * 3.5
            c.rect("ground_surface", sx, gy + 4 - sh * 0.5, 1.2, sh * 0.5 + 8, "#386246")
            c.ellipse("ground_surface", sx + 0.6, gy + 3 - sh * 0.45, 2.2, 4.2, "#8A5EA8" if si % 2 else "#C8689E")
    # Wind-swept Patagonian lenga trees framing the twin-tower panorama!
    _lenga_tree(c, 254, gy, 108, 12, 3)
    _lenga_tree(c, 718, gy, 102, 10, 8)
    # Rugged wooden trailhead globe lanterns
    for lx in (242, 734):
        c.rect("near_street", lx - 1.8, 166, 3.6, gy - 164, "#3A3632")
        c.rect("near_street", lx - 4.8, 164, 9.6, 2.4, "#3A3632")
        c.ellipse("near_street", lx, 159, 3.8, 4.2, "#FFF4CE")
        c.ellipse("lit_night", lx, 159, 4.4, 4.8, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 159, 16, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 7, 164), (lx + 7, 164), (lx + 28, gy + 24), (lx - 28, gy + 24)], "#FFD888", a=0.14)


def build_patagonia() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "cl/patagonia",
        "Patagonia",
        "Torres del Paine · Lago Pehoé · Estancia Refugio · Lenga Trail",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_torres_and_lago(c)
    _draw_refugio_and_boathouse(c)
    _draw_sendero_flora_and_lamps(c)
    return c.to_scene_dict()
