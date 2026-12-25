"""#024 Boston, Massachusetts, USA — v6.1 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x crisp New England autumn Charles River editorial craft:
  - Rose-amber & slate-blue autumn sunset washing over the Charles River Basin
  - Iconic Boston skyline crowning Beacon Hill across the water:
    * Gleaming 23k GOLD MASSACHUSETTS STATE HOUSE DOME w/ white marble colonnade & lantern!
    * Terraced red-brick Beacon Hill townhouses climbing the slope below the State House
    * Slender blue-glass JOHN HANCOCK TOWER (200 Clarendon) & stepped granite CUSTOM HOUSE
      TOWER with illuminated clock dial & pyramidal spire!
  - Star hero landmark spanning shore-to-shore across the Charles River:
    * LONGFELLOW BRIDGE ("Salt-and-Pepper Bridge"!) with 4 carved granite piers topped by
      unmistakable flared domed shaker cupolas, arched steel ribs, warm deck streetlamps &
      a gliding silver-and-red MBTA RED LINE subway train!
  - Shimmering Charles River Basin with Community Boating white sailboats & a crimson crew shell
  - Foreground Esplanade concrete seawall promenade with wrought-iron rail, fiery crimson &
    amber autumn maples/elms, fallen leaf carpets, green Boston bench & curved globe lamps!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_boston_skyline(c: PlaceSceneCanvas) -> None:
    wl = 178.0
    c.rect("sky_haze", 0, 20, PLACE_VB_W, 160, grad=lin_grad(0, 20, 0, 180, "#EC9E84", "#FFE6BA", 0.0, 0.72))
    c.cirrus_streak(186, 26, 212, 4.0, "#FFE4CA", 0.28)
    c.cirrus_streak(688, 22, 198, 3.6, "#FCD4CA", 0.28)
    c.cumulus_bank(164, 58, 214, 22, "#9886AA", "#D4969E", "#FDE0BA", a=0.40, seed=5)
    c.cumulus_bank(792, 52, 232, 24, "#8E7CA2", "#CE8E9A", "#FCD8B2", a=0.38, seed=9)

    # ===== Beacon Hill gentle slope + red-brick skyline base =====
    c.path(
        "far_horizon",
        f"M0,{wl}L0,{wl - 18}Q180,{wl - 24},330,{wl - 18}Q480,{wl - 46},630,{wl - 20}Q820,{wl - 18},964,{wl - 14}L964,{wl}Z",
        fill="#4A5268",
        a=0.82,
    )

    # ===== Far Financial District & Back Bay Skyline =====
    # John Hancock Tower (200 Clarendon — crisp parallelogram blue glass slab!)
    hx, hw, hy = 224.0, 30.0, wl - 108.0
    c.poly("far_horizon", [(hx, wl), (hx + 4, hy), (hx + hw + 4, hy - 4), (hx + hw, wl)], "#5A88A8")
    c.poly("far_horizon", [(hx + 4, hy), (hx + 14, hy - 2), (hx + 10, wl), (hx, wl)], "#8AB8D2", a=0.55)
    for wy in range(int(hy + 8), int(wl - 12), 10):
        c.rect("lit_night", hx + 6, wy, 10, 2.2, "#C8F2FF", a=0.62)
        c.rect("lit_night", hx + 18, wy + 2, 10, 2.2, "#FFE096", a=0.52)

    # Prudential-style & mid-rise glass blocks (crisp multi-column lit windows!)
    for tx, tw, th in [(152, 28, 62), (184, 34, 78), (262, 26, 68), (294, 32, 54), (620, 28, 66), (654, 32, 74)]:
        c.rect("far_horizon", tx, wl - th, tw, th, "#586680", a=0.82)
        c.rect("far_horizon", tx, wl - th, 2.0, th, "#FAD6B4", a=0.34)
        for wy in range(int(wl - th + 8), int(wl - 10), 9):
            if (tx + wy) % 5 == 0:
                continue
            cols = max(2, int((tw - 6) // 8))
            cw = (tw - 8) / cols
            for ci in range(cols):
                if (tx + wy + ci * 7) % 3 == 0:
                    continue
                c.rect("lit_night", tx + 4 + ci * cw, wy, cw - 2.0, 2.4, "#FFE096" if (ci + wy) % 2 == 0 else "#B8E8F4", a=0.62)

    # ===== Iconic Stepped Granite CUSTOM HOUSE TOWER (right-center!) =====
    chx, chw, chy = 716.0, 26.0, wl - 104.0
    c.rect("far_horizon", chx - 10, wl - 40, chw + 20, 40, "#8C8A88")
    c.rect("far_horizon", chx, chy + 18, chw, 66, grad=lin_grad(chx, chy, chx + chw, chy, "#DBD4C8", "#9E9892"))
    # Illuminated clock face near top of Custom House shaft (hands preserved in lit_night!)
    for layer_c in ("far_horizon", "lit_night"):
        c.ellipse(layer_c, chx + chw * 0.5, chy + 28, 5.2 if layer_c == "far_horizon" else 4.6, 5.2 if layer_c == "far_horizon" else 4.6, "#FAF2DE" if layer_c == "far_horizon" else "#FFF2C0")
        c.rect(layer_c, chx + chw * 0.5 - 0.6, chy + 24.5, 1.2, 3.8, "#342E2E")
        c.rect(layer_c, chx + chw * 0.5, chy + 27.4, 3.4, 1.2, "#342E2E")
    # Pyramidal granite spire crown
    c.poly("far_horizon", [(chx + 2, chy + 18), (chx + chw * 0.5, chy - 8), (chx + chw - 2, chy + 18)], "#CFC8BC")
    c.rect("far_horizon", chx + chw * 0.5 - 0.9, chy - 16, 1.8, 10, "#E8D088")

    # ===== Iconic Gleaming 23k GOLD MASSACHUSETTS STATE HOUSE DOME on Beacon Hill! =====
    sx, sy = 480.0, wl - 54.0
    # Terraced warm red-brick Beacon Hill townhouses hugging the slope right below State House
    for bx, bw, bh, col in [
        (394, 30, 32, "#A84C3C"), (426, 28, 36, "#B85644"), (456, 48, 38, "#C6644E"),
        (506, 28, 36, "#A24638"), (536, 30, 32, "#B45442"),
    ]:
        c.rect("far_horizon", bx, wl - bh, bw, bh, col)
        for wy in range(int(wl - bh + 6), int(wl - 8), 8):
            c.rect("lit_night", bx + 5, wy, 5.0, 4.0, "#FFD888", a=0.72)
            c.rect("lit_night", bx + bw - 10, wy, 5.0, 4.0, "#FFD888", a=0.72)
    # White marble State House pedimented portico & colonnade
    c.rect("far_horizon", sx - 38, sy + 16, 76, 22, "#F2EAE0")
    for cx_m in range(int(sx - 30), int(sx + 32), 10):
        c.rect("far_horizon", cx_m, sy + 18, 3.6, 18, "#D4CAB8")
    c.rect("far_horizon", sx - 20, sy + 4, 40, 12, "#F6EFE4")
    # Unmistakable gleaming gilded gold dome & white cupola lantern!
    c.path(
        "far_horizon",
        f"M{_r(sx - 21)},{_r(sy + 4)}Q{_r(sx - 18)},{_r(sy - 26)},{_r(sx)},{_r(sy - 28)}"
        f"Q{_r(sx + 18)},{_r(sy - 26)},{_r(sx + 21)},{_r(sy + 4)}Z",
        grad=lin_grad(sx - 20, sy - 28, sx + 20, sy + 4, "#FFE87A", "#C48B22"),
    )
    c.ellipse("far_horizon", sx - 7, sy - 11, 5.0, 9.0, "#FFF6B8", a=0.45)  # specular sunlight glint!
    c.rect("far_horizon", sx - 3.6, sy - 36, 7.2, 8.5, "#FAF2E4")
    c.ellipse("far_horizon", sx, sy - 37.5, 3.8, 3.0, "#F8CE52")
    c.rect("far_horizon", sx - 0.9, sy - 44, 1.8, 7.0, "#FFE47A")
    c.glow_halo(sx, sy - 16, 36, "#FFE88E", "#E89A2E", 0.42)


def _draw_charles_river_and_longfellow(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    wl = 178.0
    # ===== Charles River Basin shimmering cobalt-teal water =====
    c.rect("mid_water", 0, wl, PLACE_VB_W, gy - wl + 2, grad=lin_grad(0, wl, 0, gy, "#3E7A96", "#1C4D68"))
    # Golden reflection column directly beneath State House dome & Hancock tower
    for i in range(6):
        c.wave_glint("mid_water", 480 + ((i * 5) % 4) - 2, wl + 5 + i * 7.2, 24 - i * 2.0, 1.5, "#FFE088", 0.46 - i * 0.05)
        c.wave_glint("mid_water", 240, wl + 7 + i * 7.0, 18 - i * 1.4, 1.2, "#A8E0EE", 0.30 - i * 0.03)
    for wx, wy, wl_g in [(120, 198, 42), (344, 212, 52), (618, 206, 48), (824, 216, 46)]:
        c.wave_glint("mid_water", wx, wy, wl_g, 1.3, "#DCF4FA", 0.38)

    # ===== Hero Landmark: LONGFELLOW BRIDGE ("Salt-and-Pepper Bridge"!) =====
    by = 194.0
    c.rect("mid_landmark", 0, by - 5.0, PLACE_VB_W + 4, 5.6, "#3B424C")
    c.rect("mid_landmark", 0, by + 0.6, PLACE_VB_W + 4, 2.0, "#6E7884")
    # Dark steel parabolic arches spanning between the 4 salt-and-pepper granite towers!
    tower_xs = [204.0, 388.0, 572.0, 756.0]
    for i in range(len(tower_xs) - 1):
        ax0 = tower_xs[i] + 12.0
        ax1 = tower_xs[i + 1] - 12.0
        acx = (ax0 + ax1) * 0.5
        c.path(
            "mid_landmark",
            f"M{_r(ax0)},{_r(by + 16)}Q{_r(acx)},{_r(by - 1)},{_r(ax1)},{_r(by + 16)}"
            f"L{_r(ax1)},{_r(by + 19)}Q{_r(acx)},{_r(by + 3)},{_r(ax0)},{_r(by + 19)}Z",
            fill="#2E3640",
        )
    # Four iconic carved granite towers with flared SALT-AND-PEPPER SHAKER domed cupolas!
    for tx in tower_xs:
        c.rect("mid_landmark", tx - 11, by - 28, 22, gy - by + 30, grad=lin_grad(tx - 11, by, tx + 11, by, "#DDD2C2", "#9A9088"))
        # Flared stone cornice belt
        c.rect("mid_landmark", tx - 13.5, by - 30, 27, 4.0, "#EFE6D8")
        # Classic arched window niches
        c.arch_win("mid_landmark", tx - 4.0, by - 20, 8.0, 12.0, "#34363A")
        c.arch_win("lit_night", tx - 3.0, by - 19, 6.0, 10.0, "#FFD480", a=0.88)
        # Signature rounded salt-and-pepper shaker cupola dome + finial!
        c.path(
            "mid_landmark",
            f"M{_r(tx - 12)},{_r(by - 30)}Q{_r(tx - 10)},{_r(by - 48)},{_r(tx)},{_r(by - 50)}"
            f"Q{_r(tx + 10)},{_r(by - 48)},{_r(tx + 12)},{_r(by - 30)}Z",
            grad=lin_grad(tx - 11, by - 50, tx + 11, by - 30, "#ECE4D8", "#ABA094"),
        )
        c.rect("mid_landmark", tx - 2.4, by - 56, 4.8, 6.5, "#C8BEB0")
        c.ellipse("mid_landmark", tx, by - 57.5, 2.2, 2.2, "#F2CE64")
        c.glow_halo(tx, by - 15, 16, "#FFD882", "#EA8838", 0.36)
        c.wave_glint("mid_water", tx, by + 24, 18, 1.4, "#E2FCFF", 0.56)

    # Silver-and-red MBTA Red Line subway train gliding across Longfellow Bridge!
    trx = 444.0
    for car in range(3):
        cx_t = trx + car * 28.0
        c.rect("mid_landmark", cx_t, by - 10.5, 25.0, 5.8, "#DCE2E6", rx=0.8)
        c.rect("mid_landmark", cx_t, by - 7.8, 25.0, 1.6, "#C83834")  # signature Red Line stripe!
        for wx_t in (cx_t + 3, cx_t + 9, cx_t + 15, cx_t + 20):
            c.rect("lit_night", wx_t, by - 9.8, 3.8, 2.2, "#FFF2BA")

    # White Community Boating sailboat & crimson Charles River crew rowing shell (clearly visible above seawall!)
    sbx, sby = 294.0, 211.0
    c.poly("mid_water", [(sbx - 9, sby), (sbx + 9, sby), (sbx + 6, sby + 3), (sbx - 6, sby + 3)], "#FAF4EC")
    c.poly("mid_water", [(sbx, sby - 1), (sbx, sby - 18), (sbx + 8, sby - 1.5)], "#FFF8EE")
    c.wave_glint("mid_water", sbx, sby + 4.4, 14, 1.0, "#EAF8FC", 0.48)
    # Sleek crimson crew scull gliding right!
    rx_c, ry_c = 660.0, 213.0
    c.rect("mid_water", rx_c - 22, ry_c, 44, 2.2, "#A82E34", rx=1.0)
    for ox in (-10, 0, 10):
        c.ellipse("mid_water", rx_c + ox, ry_c - 4.0, 1.4, 1.6, "#2E323A")
        c.beam("mid_water", rx_c + ox, ry_c - 2.0, rx_c + ox - 5.0, ry_c + 2.4, 0.8, "#F2EAE0")
    c.wave_glint("mid_water", rx_c - 20, ry_c + 3.2, 26, 0.9, "#E6FCFF", 0.50)


def _draw_esplanade_and_autumn_trees(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Charles River Esplanade Concrete Seawall Promenade & Wrought-Iron Railing =====
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 92, grad=lin_grad(0, gy, 0, gy + 92, "#D2CAC0", "#AAA29A"))
    c.rect("ground_surface", 0, gy - 4, PLACE_VB_W, 4.5, "#9A9288")  # seawall granite coping
    for sx in range(48, 940, 74):
        c.beam("ground_surface", sx, gy, sx - 16, 320, 1.0, "#867F78", a=0.30)
    # Esplanade iron safety railing overlooking the Charles
    c.rect("near_street", 0, gy - 14, PLACE_VB_W, 1.6, "#2C3034")
    for px in range(18, 960, 22):
        c.rect("near_street", px, gy - 14, 1.4, 12, "#2C3034")

    # Classic green Boston Esplanade park bench
    bnx = 480.0
    c.rect("near_street", bnx - 22, gy - 10, 44, 3.0, "#2E5A46", rx=0.6)
    c.rect("near_street", bnx - 22, gy - 5, 44, 2.8, "#254A38", rx=0.6)
    c.rect("near_street", bnx - 18, gy - 12, 2.4, 13, "#2A2E30")
    c.rect("near_street", bnx + 15.6, gy - 12, 2.4, 13, "#2A2E30")

    # ===== Fiery New England Autumn Crimson & Amber American Elms / Maples! =====
    c.botanical_tree(
        tx=84,
        gy=gy + 2,
        height=160,
        crown_rx=58,
        crown_ry=44,
        deep_col="#7C2824",
        mid_col="#B8442E",
        hi_col="#E48436",
        rim_col="#F8CE6E",
        bark_dark="#3E302C",
        bark_lit="#745E52",
        seed=3,
        bounce_glow=True,
    )
    c.botanical_tree(
        tx=876,
        gy=gy + 2,
        height=156,
        crown_rx=56,
        crown_ry=42,
        deep_col="#6E3A1E",
        mid_col="#C26E2A",
        hi_col="#E8A438",
        rim_col="#FBE082",
        bark_dark="#3E302C",
        bark_lit="#745E52",
        seed=7,
        bounce_glow=True,
    )
    # Scattered fallen crimson & gold autumn leaves organically (zero diagonal rows!)
    for i in range(44):
        side_x = 18.0 if i < 22 else 748.0
        px = side_x + (((i * 73 + (i * i) * 11) % 192))
        py = gy + 4 + (((i * 29 + (i * i) * 7) % 48))
        col = "#D44834" if i % 3 == 0 else ("#E8A434" if i % 3 == 1 else "#B8342C")
        c.ellipse("ground_surface", px, py, 2.6 + (i % 2), 1.1, col, a=0.82)

    # Classic Esplanade dark-green curved-neck globe lamps
    for lx in (278, 682):
        c.rect("near_street", lx - 2.0, gy - 58, 4.0, 60, "#243430")
        c.ellipse("near_street", lx, gy - 62, 4.4, 5.2, "#FAF0D4")
        c.ellipse("lit_night", lx, gy - 62, 4.8, 5.6, "#FFF2C0")
        c.glow_halo(lx, gy - 62, 22, "#FFD882", "#E88E34", 0.50)


def build_boston() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="us/boston",
        name="Boston",
        subtitle="Charles River · Longfellow Bridge · MA",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_boston_skyline(c)
    _draw_charles_river_and_longfellow(c)
    _draw_esplanade_and_autumn_trees(c)
    return c.to_scene_dict()
