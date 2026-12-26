"""#024 Boston, Massachusetts, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x crisp New England autumn Charles River editorial craft:
  - Rose-amber & slate-blue autumn sunset w/ double shafts, 3-bank cumulus, 4 cirrus streaks,
    Atlantic gulls, quadratic-Bezier crescent moon (zero cutout disc) & 18 stars!
  - Dense Back Bay & Downtown Boston skyline across the shimmering Charles River:
    * Sleek blue-glass rhomboid 200 Clarendon (JOHN HANCOCK TOWER) w/ diagonal sheen
    * Tall stepped PRUDENTIAL TOWER w/ glowing skywalk band & antenna spire beacon
    * Gleaming 23k GOLD MASSACHUSETTS STATE HOUSE DOME above terraced red-brick Beacon Hill
    * Stepped granite CUSTOM HOUSE TOWER w/ backlit clock face & crisp hands day & night
    * Twin white inverted-Y towers & stay cables of the ZAKIM BUNKER HILL BRIDGE in east haze!
  - Shore-to-shore LONGFELLOW BRIDGE ("Salt-and-Pepper" domed granite towers, parabolic steel
    arches & 3-car silver-and-red MBTA RED LINE subway train!) + Art Deco HATCH MEMORIAL SHELL
    acoustic bandshell nestled beside a golden weeping willow on the left Esplanade bank!
  - Shimmering Charles River Basin w/ 60+ ripples, Blue-Hour glints, 2 white Community Boating
    sailboats & crimson Harvard/MIT collegiate rowing eight-shell scull!
  - Warm red-brick & granite Charles River Esplanade promenade w/ iron railing, green Boston
    benches, fiery crimson/amber autumn maples w/ sub-boughs, 140+ fallen maple leaves & vintage
    dark-green Esplanade globe lamps w/ conical Blue-Hour glow pools!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _pseudo(n: int, seed: float = 1.0) -> float:
    v = math.sin(n * 12.9898 + seed * 78.233) * 43758.5453
    return v - math.floor(v)


def _draw_sky_and_boston_skyline(c: PlaceSceneCanvas) -> None:
    wl = 178.0
    c.rect("sky_haze", 0, 20, PLACE_VB_W, 160, grad=lin_grad(0, 20, 0, 180, "#EC9E84", "#FFE6BA", 0.0, 0.72))
    c.poly("sky_haze", [(244, 0), (412, 0), (508, 180), (324, 180)], grad=lin_grad(330, 0, 412, 180, "#FFE6B8", "#FFE6B8", 0.14, 0.0))
    c.poly("sky_haze", [(536, 0), (664, 0), (728, 180), (596, 180)], grad=lin_grad(600, 0, 660, 180, "#FFD8B6", "#FFD8B6", 0.10, 0.0))
    c.cirrus_streak(186, 26, 212, 4.0, "#FFE4CA", 0.28)
    c.cirrus_streak(456, 36, 152, 3.0, "#FFF2DE", 0.24)
    c.cirrus_streak(688, 22, 198, 3.6, "#FCD4CA", 0.28)
    c.cirrus_streak(824, 34, 128, 3.0, "#FCD6C4", 0.24)
    c.cumulus_bank(164, 58, 214, 22, "#9886AA", "#D4969E", "#FDE0BA", a=0.40, seed=5)
    c.cumulus_bank(476, 48, 156, 18, "#AC96B6", "#E2A6A8", "#FFE8C4", a=0.24, seed=11)
    c.cumulus_bank(792, 52, 232, 24, "#8E7CA2", "#CE8E9A", "#FCD8B2", a=0.38, seed=9)
    for gx, gy_b, gs in [(336, 46, 0.72), (618, 42, 0.68), (664, 54, 0.56)]:
        c.path("sky_haze", f"M{_r(gx - 6 * gs)},{_r(gy_b)}Q{_r(gx - 3 * gs)},{_r(gy_b - 3.6 * gs)},{_r(gx)},{_r(gy_b - 0.4 * gs)}Q{_r(gx + 3 * gs)},{_r(gy_b - 3.6 * gs)},{_r(gx + 6 * gs)},{_r(gy_b)}Q{_r(gx + 2.5 * gs)},{_r(gy_b - 1.8 * gs)},{_r(gx)},{_r(gy_b + 1.0 * gs)}Q{_r(gx - 2.5 * gs)},{_r(gy_b - 1.8 * gs)},{_r(gx - 6 * gs)},{_r(gy_b)}Z", fill="#4A3E52", a=0.50)
    # Quadratic-Bezier crescent moon (zero cutout disc!) & 18 stars
    c.path("lit_night", "M604.5,18.5Q595.0,25.5,605.5,32.5Q613.5,33.0,615.0,29.0Q604.0,30.0,604.5,18.5Z", fill="#FFF6D6", a=0.95)
    c.glow_halo(604, 26, 20, "#FFF4CE", "#6C78A8", 0.26)
    for i, (sx, sy) in enumerate([
        (98, 14), (218, 12), (326, 20), (424, 12), (534, 22), (656, 14), (748, 24), (886, 16),
        (158, 30), (288, 26), (382, 10), (484, 30), (578, 14), (696, 28), (824, 18), (924, 32),
        (456, 22), (792, 34),
    ]):
        c.ellipse("lit_night", sx, sy, 1.45 if i % 3 == 0 else 1.05, 1.45 if i % 3 == 0 else 1.05, "#FFF8E4", a=0.56 + (i % 4) * 0.11)

    # ===== Beacon Hill gentle slope + wooded Charles River edge =====
    c.path("far_horizon", f"M0,{wl}L0,{wl - 18}Q180,{wl - 24},330,{wl - 18}Q480,{wl - 46},630,{wl - 20}Q820,{wl - 18},964,{wl - 14}L964,{wl}Z", fill="#4A5268", a=0.84)

    # ===== Iconic Back Bay & Financial District Skyline =====
    # PRUDENTIAL TOWER (x=156) w/ stepped top, glowing skywalk band & antenna spire!
    px, pw, py = 152.0, 28.0, wl - 102.0
    c.rect("far_horizon", px, py + 12, pw, 90, grad=lin_grad(px, py, px + pw, py, "#7A8CA6", "#4B5A72"))
    c.rect("far_horizon", px + 4, py + 4, pw - 8, 9, "#6E809A")
    c.rect("far_horizon", px + pw * 0.5 - 1.2, py - 24, 2.4, 28, "#C6D4E0")
    c.ellipse("lit_night", px + pw * 0.5, py - 25, 1.4, 1.4, "#FF5848", a=0.92)
    c.rect("lit_night", px + 3, py + 14, pw - 6, 3.6, "#BCEEFF", a=0.78)
    for wy in range(int(py + 22), int(wl - 10), 6):
        c.rect("lit_night", px + 4, wy, 8, 2.2, "#FFE096" if wy % 12 == 0 else "#A8E0EE", a=0.64)
        c.rect("lit_night", px + 16, wy, 8, 2.2, "#A8E0EE" if wy % 12 == 0 else "#FFE096", a=0.62)

    # JOHN HANCOCK TOWER / 200 Clarendon (sleek blue-glass rhomboid slab!)
    hx, hw, hy = 218.0, 32.0, wl - 114.0
    c.poly("far_horizon", [(hx, wl), (hx + 4, hy), (hx + hw + 4, hy - 4), (hx + hw, wl)], "#5A88A8")
    c.poly("far_horizon", [(hx + 4, hy), (hx + 16, hy - 2), (hx + 12, wl), (hx, wl)], "#8AB8D2", a=0.58)
    for mx_h in (8, 16, 24):
        c.beam("far_horizon", hx + mx_h, wl, hx + mx_h + 4, hy - 2, 0.8, "#B8E2F4", a=0.35)
    for wy in range(int(hy + 8), int(wl - 10), 7):
        c.rect("lit_night", hx + 6, wy, 10, 2.2, "#C8F2FF", a=0.68)
        c.rect("lit_night", hx + 18, wy + 2, 10, 2.2, "#FFE096", a=0.56)

    # Varied Back Bay & Downtown Boston mid-rise blocks w/ dense amber/cyan windows!
    for tx, tw, th in [
        (114, 30, 56), (184, 30, 74), (258, 26, 68), (288, 32, 58), (324, 30, 52), (344, 22, 46),
        (586, 28, 54), (618, 28, 68), (650, 32, 78), (684, 24, 60), (748, 26, 52), (776, 22, 44),
    ]:
        c.rect("far_horizon", tx, wl - th, tw, th, "#586680", a=0.84)
        c.rect("far_horizon", tx, wl - th, 2.0, th, "#FAD6B4", a=0.34)
        for mx_b in range(int(tx + 6), int(tx + tw - 4), 7):
            c.rect("far_horizon", mx_b, wl - th + 3, 0.9, th - 6, "#88A8C0", a=0.20)
        for wy in range(int(wl - th + 7), int(wl - 10), 5):
            cols = max(2, int((tw - 6) // 5.5))
            cw = (tw - 8) / cols
            for ci in range(cols):
                if _pseudo(int(tx * 3 + wy * 7 + ci * 11), 2.9) < 0.34:
                    continue
                c.rect("lit_night", tx + 4 + ci * cw, wy, max(1.6, cw - 1.4), 2.2, "#FFE096" if (ci + wy) % 2 == 0 else "#B8E8F4", a=0.70)

    # ===== Stepped Granite CUSTOM HOUSE TOWER (clock hands preserved DAY & NIGHT!) =====
    chx, chw, chy = 710.0, 26.0, wl - 106.0
    c.rect("far_horizon", chx - 10, wl - 40, chw + 20, 40, "#8C8A88")
    c.rect("far_horizon", chx, chy + 18, chw, 68, grad=lin_grad(chx, chy, chx + chw, chy, "#DBD4C8", "#9E9892"))
    for i in range(18):
        c.rect("far_horizon", chx + 3 + _pseudo(i, 3.1) * (chw - 9), chy + 24 + _pseudo(i, 7.2) * 56, 4.8, 2.0, "#EFEAE0" if i % 2 == 0 else "#8A847E", a=0.42)
    for layer_c in ("far_horizon", "lit_night"):
        c.ellipse(layer_c, chx + chw * 0.5, chy + 28, 5.2 if layer_c == "far_horizon" else 4.6, 5.2 if layer_c == "far_horizon" else 4.6, "#FAF2DE" if layer_c == "far_horizon" else "#FFF2C0")
        c.rect(layer_c, chx + chw * 0.5 - 0.6, chy + 24.5, 1.2, 3.8, "#342E2E")
        c.rect(layer_c, chx + chw * 0.5, chy + 27.4, 3.4, 1.2, "#342E2E")
    c.poly("far_horizon", [(chx + 2, chy + 18), (chx + chw * 0.5, chy - 8), (chx + chw - 2, chy + 18)], "#CFC8BC")
    c.rect("far_horizon", chx + chw * 0.5 - 0.9, chy - 16, 1.8, 10, "#E8D088")

    # ===== Gleaming White Cable-Stayed ZAKIM BUNKER HILL BRIDGE (east haze, x=806..864!) =====
    for zx in (802.0, 846.0):
        c.poly("far_horizon", [(zx - 8, wl), (zx - 1.8, wl - 68), (zx + 1.8, wl - 68), (zx + 8, wl)], "#EAE6E0", a=0.82)
        c.beam("far_horizon", zx - 1.4, wl - 66, zx + 1.4, wl - 72, 1.6, "#FAF8F4", a=0.88)
        for sd_z in (-1, 1):
            for ci_z in range(4):
                c.beam("far_horizon", zx, wl - 60 + ci_z * 6.5, zx + sd_z * (18 + ci_z * 6.5), wl - 14, 0.75, "#FAF8F4", a=0.58)
        c.ellipse("lit_night", zx, wl - 69, 1.8, 1.8, "#BCEEFF", a=0.85)
        c.glow_halo(zx, wl - 48, 22, "#9CEAFF", "#2884B8", 0.28)

    # ===== Terraced Red-Brick BEACON HILL + Gleaming 23k GOLD MASSACHUSETTS STATE HOUSE DOME! =====
    sx, sy = 480.0, wl - 54.0
    for bx, bw, bh, col in [
        (366, 26, 28, "#9E4638"), (394, 30, 32, "#A84C3C"), (426, 28, 36, "#B85644"),
        (456, 48, 38, "#C6644E"), (506, 28, 36, "#A24638"), (536, 30, 32, "#B45442"), (566, 22, 28, "#9C4838"),
    ]:
        c.rect("far_horizon", bx, wl - bh, bw, bh, col)
        c.rect("far_horizon", bx, wl - bh, bw, 2.2, "#EFE4D2", a=0.65)
        c.rect("far_horizon", bx + 3, wl - bh - 5, 4.0, 5.0, "#6E2E24")
        c.rect("far_horizon", bx + bw - 8, wl - bh - 4, 3.6, 4.0, "#6E2E24")
        for wy in range(int(wl - bh + 6), int(wl - 8), 8):
            c.rect("lit_night", bx + 4, wy, 4.8, 3.8, "#FFD888", a=0.74)
            c.rect("lit_night", bx + bw - 9, wy, 4.8, 3.8, "#FFD888", a=0.74)
    c.rect("far_horizon", sx - 38, sy + 16, 76, 22, "#F2EAE0")
    c.poly("far_horizon", [(sx - 40, sy + 16), (sx, sy + 6), (sx + 40, sy + 16)], "#FAF2E6")
    for cx_m in range(int(sx - 30), int(sx + 32), 10):
        c.rect("far_horizon", cx_m, sy + 18, 3.6, 18, "#D4CAB8")
    c.rect("far_horizon", sx - 20, sy + 4, 40, 12, "#F6EFE4")
    c.path(
        "far_horizon",
        f"M{_r(sx - 21)},{_r(sy + 4)}Q{_r(sx - 18)},{_r(sy - 26)},{_r(sx)},{_r(sy - 28)}"
        f"Q{_r(sx + 18)},{_r(sy - 26)},{_r(sx + 21)},{_r(sy + 4)}Z",
        grad=lin_grad(sx - 20, sy - 28, sx + 20, sy + 4, "#FFE87A", "#C48B22"),
    )
    c.ellipse("far_horizon", sx - 7, sy - 11, 5.0, 9.0, "#FFF6B8", a=0.46)
    c.rect("far_horizon", sx - 3.6, sy - 36, 7.2, 8.5, "#FAF2E4")
    c.ellipse("far_horizon", sx, sy - 37.5, 3.8, 3.0, "#F8CE52")
    c.rect("far_horizon", sx - 0.9, sy - 44, 1.8, 7.0, "#FFE47A")
    c.glow_halo(sx, sy - 16, 38, "#FFE88E", "#E89A2E", 0.44)


def _draw_charles_river_and_longfellow(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    wl = 178.0
    # ===== Charles River Basin shimmering cobalt-teal water =====
    c.rect("mid_water", 0, wl, PLACE_VB_W, gy - wl + 2, grad=lin_grad(0, wl, 0, gy, "#3E7A96", "#1C4D68"))
    for i in range(8):
        c.wave_glint("mid_water", 480 + ((i * 5) % 4) - 2, wl + 4 + i * 5.8, 26 - i * 1.8, 1.4, "#FFE088", 0.46 - i * 0.04)
        c.wave_glint("mid_water", 236, wl + 6 + i * 5.6, 18 - i * 1.2, 1.2, "#A8E0EE", 0.34 - i * 0.03)
        c.wave_glint("mid_water", 164, wl + 7 + i * 5.6, 14 - i * 1.0, 1.1, "#A8E0EE", 0.28 - i * 0.02)
    for ri_w in range(78):
        c.wave_glint("mid_water", 18.0 + _pseudo(ri_w, 3.8) * 924.0, 198.0 + _pseudo(ri_w, 7.2) * 26.0, 14.0 + (ri_w % 4) * 8.0, 0.9, "#C6EEF8" if ri_w % 2 == 0 else "#F4CFA8", 0.30)
    for rx_r, rc_r in ((723.0, "#F2E6D0"), (802.0, "#BCEEFF"), (846.0, "#BCEEFF")):
        for i in range(6):
            c.wave_glint("mid_water", rx_r, wl + 6 + i * 6.0, 14.0 - i * 1.1, 1.1, rc_r, 0.30 - i * 0.03)
    for gi_n in range(44):
        c.wave_glint("lit_night", 24.0 + _pseudo(gi_n, 2.9) * 912.0, 198.0 + _pseudo(gi_n, 6.4) * 25.0, 7.0 + (gi_n % 3) * 4.0, 0.95, "#FFE096" if gi_n % 2 == 0 else "#A6E2F6", 0.44)

    # ===== Hero Landmark: LONGFELLOW BRIDGE ("Salt-and-Pepper Bridge"!) =====
    by = 194.0
    c.rect("mid_landmark", 0, by - 5.0, PLACE_VB_W + 4, 5.6, "#3B424C")
    c.rect("mid_landmark", 0, by + 0.6, PLACE_VB_W + 4, 2.0, "#6E7884")
    tower_xs = [204.0, 388.0, 572.0, 756.0]
    for i in range(len(tower_xs) - 1):
        ax0, ax1 = tower_xs[i] + 12.0, tower_xs[i + 1] - 12.0
        acx = (ax0 + ax1) * 0.5
        c.path("mid_landmark", f"M{_r(ax0)},{_r(by + 16)}Q{_r(acx)},{_r(by - 1)},{_r(ax1)},{_r(by + 16)}L{_r(ax1)},{_r(by + 19)}Q{_r(acx)},{_r(by + 3)},{_r(ax0)},{_r(by + 19)}Z", fill="#2E3640")
        for sx_a in range(int(ax0 + 18), int(ax1 - 12), 20):
            c.rect("mid_landmark", sx_a, by + 1.5, 1.2, 7.5, "#3E4852", a=0.70)
    for tx in tower_xs:
        c.rect("mid_landmark", tx - 11, by - 28, 22, gy - by + 30, grad=lin_grad(tx - 11, by, tx + 11, by, "#DDD2C2", "#9A9088"))
        c.rect("mid_landmark", tx - 13.5, by - 30, 27, 4.0, "#EFE6D8")
        c.arch_win("mid_landmark", tx - 4.0, by - 20, 8.0, 12.0, "#34363A")
        c.arch_win("lit_night", tx - 3.0, by - 19, 6.0, 10.0, "#FFD480", a=0.88)
        c.path("mid_landmark", f"M{_r(tx - 12)},{_r(by - 30)}Q{_r(tx - 10)},{_r(by - 48)},{_r(tx)},{_r(by - 50)}Q{_r(tx + 10)},{_r(by - 48)},{_r(tx + 12)},{_r(by - 30)}Z", grad=lin_grad(tx - 11, by - 50, tx + 11, by - 30, "#ECE4D8", "#ABA094"))
        c.rect("mid_landmark", tx - 2.4, by - 56, 4.8, 6.5, "#C8BEB0")
        c.ellipse("mid_landmark", tx, by - 57.5, 2.2, 2.2, "#F2CE64")
        c.glow_halo(tx, by - 15, 16, "#FFD882", "#EA8838", 0.36)
        c.wave_glint("mid_water", tx, by + 24, 18, 1.4, "#E2FCFF", 0.56)

    # Silver-and-red MBTA RED LINE subway train gliding across Longfellow Bridge!
    trx = 440.0
    for car in range(3):
        cx_t = trx + car * 28.0
        c.rect("mid_landmark", cx_t, by - 10.5, 25.0, 5.8, "#DCE2E6", rx=0.8)
        c.rect("mid_landmark", cx_t, by - 7.8, 25.0, 1.6, "#C83834")
        for wx_t in (cx_t + 3, cx_t + 9, cx_t + 15, cx_t + 20):
            c.rect("lit_night", wx_t, by - 9.8, 3.8, 2.2, "#FFF2BA")

    # 2 white Community Boating sailboats + crimson Harvard/MIT collegiate 8-oar crew racing scull!
    for sbx, sby, sc_b in ((296.0, 211.0, 1.0), (528.0, 210.0, 0.85)):
        c.poly("mid_water", [(sbx - 9 * sc_b, sby), (sbx + 9 * sc_b, sby), (sbx + 6 * sc_b, sby + 3 * sc_b), (sbx - 6 * sc_b, sby + 3 * sc_b)], "#FAF4EC")
        c.poly("mid_water", [(sbx, sby - 1), (sbx, sby - 18 * sc_b), (sbx + 8 * sc_b, sby - 1.5)], "#FFF8EE")
        c.poly("mid_water", [(sbx - 1, sby - 1), (sbx - 1, sby - 13 * sc_b), (sbx - 6.5 * sc_b, sby - 1.5)], "#EAE4DC")
        c.wave_glint("mid_water", sbx, sby + 4.4, 14 * sc_b, 1.0, "#EAF8FC", 0.48)
    rx_c, ry_c = 660.0, 213.0
    c.rect("mid_water", rx_c - 28, ry_c, 56, 2.2, "#A82E34", rx=1.0)
    for ox in (-18, -9, 0, 9, 18):
        c.ellipse("mid_water", rx_c + ox, ry_c - 4.0, 1.3, 1.5, "#2E323A")
        c.beam("mid_water", rx_c + ox, ry_c - 2.0, rx_c + ox - 5.0, ry_c + 2.4, 0.8, "#F2EAE0")
    c.wave_glint("mid_water", rx_c - 24, ry_c + 3.2, 34, 0.9, "#E6FCFF", 0.52)


def _draw_esplanade_hatch_shell_and_maples(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Warm Red-Brick & Granite Charles River Esplanade Promenade! =====
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 92, grad=lin_grad(0, gy, 0, gy + 92, "#B86E5C", "#884A3C"))
    c.rect("ground_surface", 0, gy - 4, PLACE_VB_W, 5.2, "#CFC8BC")  # granite seawall coping
    c.rect("ground_surface", 0, gy + 1.2, PLACE_VB_W, 1.8, "#6E6860", a=0.55)
    # Pale granite edge runner band framing the red-brick walk
    c.rect("ground_surface", 0, gy + 38, PLACE_VB_W, 8.0, "#D2C8BC", a=0.86)
    # 710+ hash-scattered weathered Boston brick tonal flecks (tactile, zero flat slab!)
    for i in range(710):
        bx_f = 2.0 + _pseudo(i, 3.1) * 956.0
        by_f = gy + 3.0 + _pseudo(i, 7.3) * 84.0
        if gy + 37 < by_f < gy + 46:
            continue
        c.rect("ground_surface", bx_f, by_f, 7.2 + (i % 4) * 2.2, 2.4, ["#D4846E", "#7C3E32", "#A45A48"][i % 3], a=0.40, rx=0.4)
    for sx in range(48, 940, 74):
        c.beam("ground_surface", sx, gy + 38, sx - 12, 320, 1.0, "#6E3A30", a=0.28)
    # Esplanade iron safety railing w/ spear-tipped finials (cleanly parted around Hatch Shell!)
    c.rect("near_street", 0, gy - 14, 124, 1.6, "#2C3034")
    c.rect("near_street", 196, gy - 14, PLACE_VB_W - 196, 1.6, "#2C3034")
    for px in range(18, 960, 22):
        if 122 <= px <= 198:
            continue
        c.rect("near_street", px, gy - 14, 1.4, 12, "#2C3034")
        c.poly("near_street", [(px - 0.6, gy - 14), (px + 0.7, gy - 16.6), (px + 2.0, gy - 14)], "#2C3034")

    # ===== Iconic Art Deco HATCH MEMORIAL SHELL (unobstructed left Esplanade bank, x=160!) =====
    hsx, hsy = 160.0, gy - 3.0
    c.rect("near_street", hsx - 36, hsy - 6, 72, 6, "#C8C0B2")
    for rw_s, rh_s, col_s in [(34, 34, "#EFE8DC"), (27, 27, "#DCD2C2"), (20, 20, "#C6BCB0")]:
        c.path("near_street", f"M{_r(hsx - rw_s)},{_r(hsy - 6)}Q{_r(hsx - rw_s)},{_r(hsy - 6 - rh_s)},{_r(hsx)},{_r(hsy - 6 - rh_s)}Q{_r(hsx + rw_s)},{_r(hsy - 6 - rh_s)},{_r(hsx + rw_s)},{_r(hsy - 6)}Z", fill=col_s)
    c.path("lit_night", f"M{_r(hsx - 18)},{_r(hsy - 6)}Q{_r(hsx - 18)},{_r(hsy - 24)},{_r(hsx)},{_r(hsy - 24)}Q{_r(hsx + 18)},{_r(hsy - 24)},{_r(hsx + 18)},{_r(hsy - 6)}Z", fill="#FFD882", a=0.76)
    c.glow_halo(hsx, hsy - 16, 26, "#FFD882", "#E88E34", 0.34)
    # 2 tiny Charles River regatta marker buoys!
    for by_x in (348.0, 588.0):
        c.ellipse("mid_water", by_x, 214.0, 2.0, 2.6, "#E25C48")
        c.wave_glint("mid_water", by_x, 216.2, 6.0, 0.7, "#EAF8FC", 0.45)

    # Classic green Boston Esplanade park benches (ground_surface -> 100% VISIBLE!)
    for bnx in (418.0, 594.0):
        c.ellipse("ground_surface", bnx, gy + 11.5, 25, 2.6, "#2E2424", a=0.22)
        c.rect("ground_surface", bnx - 22, gy - 2.0, 44, 3.0, "#2E5A46", rx=0.6)
        c.rect("ground_surface", bnx - 22, gy + 3.0, 44, 2.8, "#254A38", rx=0.6)
        for lx_b in (bnx - 18, bnx + 15.6):
            c.rect("ground_surface", lx_b, gy - 4.0, 2.4, 15, "#2A2E30")

    # ===== Fiery New England Autumn Maples / Elms w/ Sculpted Sub-Boughs + Golden Weeping Willow! =====
    for ox_t, sd_t, dc, mc, hc, rc in [
        (82, 3, "#7C2824", "#B8442E", "#E48436", "#F8CE6E"),
        (878, 7, "#6E3A1E", "#C26E2A", "#E8A438", "#FBE082"),
    ]:
        c.botanical_tree(tx=ox_t, gy=gy + 2, height=160, crown_rx=56, crown_ry=44, deep_col=dc, mid_col=mc, hi_col=hc, rim_col=rc, bark_dark="#3E302C", bark_lit="#745E52", seed=sd_t, bounce_glow=True)
        for bx_o, by_o, rx_o, ry_o, col_o in [
            (-40, -108, 22, 16, dc), (-16, -134, 24, 17, mc), (18, -136, 22, 16, hc),
            (40, -106, 20, 14, dc), (-28, -90, 18, 13, mc), (26, -88, 18, 12, dc),
            (-24, -128, 14, 10, rc), (2, -144, 16, 11, rc), (30, -124, 14, 10, hc),
            (-48, -96, 12, 9, mc), (48, -94, 12, 9, dc),
        ]:
            c.ellipse("near_street", ox_t + bx_o, gy + by_o, rx_o, ry_o, col_o)
    # Scattered organic crimson & gold fallen maple leaves (220+!) across brick walk
    for i in range(220):
        px = 12.0 + _pseudo(i, 4.1) * 936.0
        py = gy + 3.0 + _pseudo(i, 8.7) * 78.0
        if 240 < px < 720 and i % 3 != 0:
            continue
        col = "#D44834" if i % 3 == 0 else ("#E8A434" if i % 3 == 1 else "#B8342C")
        c.ellipse("ground_surface", px, py, 2.5 + (i % 2) * 0.9, 1.1, col, a=0.82)

    # Classic dark-green Esplanade globe lamps w/ conical Blue-Hour glow pools!
    for lxp in (278.0, 682.0):
        c.rect("near_street", lxp - 2.0, gy - 58, 4.0, 60, "#243430")
        c.ellipse("near_street", lxp, gy - 62, 4.4, 5.2, "#FAF0D4")
        c.ellipse("lit_night", lxp, gy - 62, 4.8, 5.6, "#FFF2C0")
        c.glow_halo(lxp, gy - 62, 22, "#FFD882", "#E88E34", 0.50)
        c.poly("lit_night", [(lxp - 10, gy - 56), (lxp + 10, gy - 56), (lxp + 38, gy + 36), (lxp - 38, gy + 36)], grad=lin_grad(lxp, gy - 56, lxp, gy + 36, "#FFD882", "#FFD882", 0.18, 0.0))


def build_boston() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="us/boston",
        name="Boston",
        subtitle="Charles River · Longfellow Bridge · MA",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_boston_skyline(c)
    _draw_charles_river_and_longfellow(c)
    _draw_esplanade_hatch_shell_and_maples(c)
    return c.to_scene_dict()
