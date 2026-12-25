"""#009 Lisbon · Alfama, Portugal — v6.1 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Portuguese azulejo editorial craft:
  - Luminous Tagus sunset wash fading into dusty lavender-indigo, cirrus streaks, sunlit cumulus
    banks & gliding Atlantic swifts
  - Far Tagus River shimmer (Rio Tejo) + distant South Bank hills + cascading stepped Alfama
    terracotta rooftops climbing behind the miradouro
  - Star landmarks:
    * SANTA ENGRACIA / ALFAMA WHITE-CHALK PANTHEON DOME & belltower crowning the terracotta hill!
    * Iconic sunny canary-yellow LISBON TRAM 28 climbing the stone-paved curve w/ gleaming brass
      pantograph, roof clerestory, glowing amber windows & warm headlight cone!
  - Tight terraced Alfama pastel townhouses: cobalt-and-cream azulejo ceramic tilework,
    butter-ochre plaster, dusty coral-rose limewash, steep terracotta barrel-tile roofs,
    wrought-iron balconies dripping w/ red geraniums & colorful fluttering laundry lines,
    warm scalloped café awnings & arched oak doorways!
  - Overhead festive São João catenary lantern strings crisscrossing street, sculpted Lisbon
    streetlamps, striped terracotta/cream café parasol + bistro table, terracotta olive pots!
  - Organic ground plane (ZERO uniform brick grid!): iconic wavy black-and-cream calçada
    portuguesa mosaic stone terrace, gleaming curved steel tram rails & miradouro parapet!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_tagus(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 58, PLACE_VB_W, 134, grad=lin_grad(0, 58, 0, 192, "#F6A888", "#FFE6BA", 0.0, 0.56))
    c.cirrus_streak(176, 26, 178, 4.2, "#FFE6CC", 0.30)
    c.cirrus_streak(636, 22, 168, 4.0, "#FCDCC2", 0.28)
    c.cumulus_bank(166, 58, 222, 26, "#A698BA", "#D8A2AA", "#FDE4C8", a=0.44, seed=5)
    c.cumulus_bank(778, 54, 224, 28, "#9E90B4", "#CE9AA6", "#FCDEC4", a=0.44, seed=9)
    for gx, gy_b, gs in [(338, 58, 0.85), (360, 48, 0.72), (598, 54, 0.80), (620, 64, 0.66)]:
        c.path(
            "sky_haze",
            f"M{gx - 6 * gs},{gy_b}Q{gx - 3 * gs},{gy_b - 3.6 * gs},{gx},{gy_b - 0.4 * gs}"
            f"Q{gx + 3 * gs},{gy_b - 3.6 * gs},{gx + 6 * gs},{gy_b}"
            f"Q{gx + 2.5 * gs},{gy_b - 1.8 * gs},{gx},{gy_b + 1.0 * gs}"
            f"Q{gx - 2.5 * gs},{gy_b - 1.8 * gs},{gx - 6 * gs},{gy_b}Z",
            fill="#483A4C",
            a=0.52,
        )

    # Distant South Bank hills & lower Tagus River shimmer peeking behind miradouro parapet!
    c.path("far_horizon", "M0,174Q190,146,410,164Q640,140,964,160L964,196L0,196Z", fill="#9292B0", a=0.72)
    c.rect("mid_water", 308, 178, 344, 28, grad=lin_grad(308, 178, 308, 206, "#5AA6BA", "#2E7890"))
    for wx, wy, wl in [(364, 184, 34), (446, 189, 44), (542, 185, 38), (598, 192, 28)]:
        c.wave_glint("mid_water", wx, wy, wl, 1.3, "#E4F8FC", 0.48)
    # Tiny distant sailboat drifting calmly across the Tagus River
    c.poly("mid_water", [(384, 186), (396, 186), (394, 188.5), (386, 188.5)], "#465260")
    c.poly("mid_water", [(390, 174), (396, 185), (390, 185)], "#FAF4EC")
    # Distant Alfama church belltower silhouette peeking on right hillside
    c.rect("far_horizon", 602, gy - 96, 18, 42, "#EAE0D2", a=0.88)
    c.rect("far_horizon", 607, gy - 88, 8, 12, "#46505E", rx=3.5, a=0.82)
    c.poly("far_horizon", [(600, gy - 96), (611, gy - 110), (622, gy - 96)], "#C26046")
    # Cascading layered distant Alfama terracotta rooftops grounding the Pantheon hillside!
    hill_blocks = [
        (308, 56, 48, "#EAD0B8"), (358, 62, 56, "#E2B2A2"), (414, 52, 62, "#F0DCA8"),
        (514, 58, 60, "#DCBEA8"), (566, 62, 54, "#E6B4A4"), (612, 54, 48, "#D4DCE8"),
    ]
    for hx, hw, hh, hcol in hill_blocks:
        hy = gy - hh
        c.rect("far_horizon", hx, hy, hw, hh, grad=lin_grad(hx, hy, hx + hw, gy, hcol, mix(hcol, "#6E525E", 0.28)))
        c.poly("far_horizon", [(hx - 3, hy), (hx + hw * 0.5, hy - 12), (hx + hw + 3, hy)], "#C26046")
        for wx in (hx + 10, hx + hw - 20):
            c.rect("far_horizon", wx, hy + 10, 9, 13, "#4A5260", a=0.76)
            c.rect("lit_night", wx + 1, hy + 11, 7, 11, grad=rad_grad(wx + 4.5, hy + 16.5, 6, "#FFF2C0", "#E69238", 0.90, 0.72))


def _draw_pantheon_and_townhouses(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== STAR LANDMARK 1: WHITE-CHALK PANTHEON DOME (Santa Engrácia, x=480!) =====
    px = 480.0
    # Terracotta hillside plinth grounding Pantheon behind the river & rooftops!
    c.rect("mid_landmark", px - 52, gy - 58, 104, 18, "#DFB6A0")
    c.poly("mid_landmark", [(px - 56, gy - 58), (px - 36, gy - 66), (px + 36, gy - 66), (px + 56, gy - 58)], "#C26046")
    # Ribbed ivory dome drawn BEFORE drum front so drum & arches stay razor-sharp!
    c.ellipse("mid_landmark", px, gy - 116, 33, 30, grad=lin_grad(px - 33, gy - 146, px + 33, gy - 86, "#FAF6F0", "#C0C0CA"))
    for rib_x in (-16, 0, 16):
        c.rect("mid_landmark", px + rib_x - 0.6, gy - 142 + abs(rib_x) * 0.4, 1.2, 26 - abs(rib_x) * 0.4, "#B8B6C0", a=0.52)
    # Pantheon drum + cornice + pilasters + UNOBSTRUCTED arched clerestory windows!
    c.rect("mid_landmark", px - 36, gy - 116, 72, 56, grad=lin_grad(px - 36, gy - 116, px + 36, gy - 60, "#F8F4EC", "#C8C2BA"))
    c.rect("mid_landmark", px - 39, gy - 118, 78, 3.6, "#EAE4DA")
    for ox in (-26, -13, 0, 13, 26):
        c.rect("mid_landmark", px + ox - 2, gy - 114, 4.0, 50, "#E4DDD2")
    for ox in (-19.5, -6.5, 6.5, 19.5):
        c.rect("mid_landmark", px + ox - 3.6, gy - 106, 7.2, 16, "#424D5C", rx=3.2)
        c.rect("lit_night", px + ox - 2.6, gy - 105, 5.2, 14, grad=rad_grad(px + ox, gy - 98, 5, "#FFF4C4", "#E69238", 0.90, 0.70), rx=2.5)
    c.rect("mid_landmark", px - 8, gy - 154, 16, 12, "#F6F2EA")
    c.ellipse("mid_landmark", px, gy - 154, 8.5, 7.5, "#FAF6F0")
    c.rect("mid_landmark", px - 0.8, gy - 168, 1.6, 8.5, "#DFB452")
    c.glow_halo(px, gy - 134, 34, "#FFE6A8", "#E8923C", 0.36)

    # ===== Left & Right Tight Terraced Lisbon Pastel Townhouses =====
    left_houses = [
        (-4, 108, 118, "#E8D286", "#C84E42", "plaster"),
        (100, 106, 134, "#F0EFEA", "#3868A8", "azulejo"),
        (202, 110, 112, "#E8ABA0", "#3D7A72", "plaster"),
    ]
    right_houses = [
        (652, 108, 116, "#EEDBA8", "#3868A8", "azulejo"),
        (756, 108, 132, "#E49E8E", "#466E5E", "plaster"),
        (860, 106, 112, "#C8D8E6", "#C45440", "plaster"),
    ]
    for idx, (hx, hw, hh, wall, accent, style) in enumerate(left_houses + right_houses):
        hy = gy - hh
        sh = mix(wall, "#5A3F4A", 0.28)
        c.rect("mid_architecture", hx, hy, hw, hh, grad=lin_grad(hx, hy, hx + hw, gy, wall, sh))
        # Iconic cobalt-and-cream Portuguese AZULEJO diamond ceramic tile grid!
        if style == "azulejo":
            for ty in range(int(hy + 12), int(gy - 36), 14):
                for tx in range(int(hx + 6), int(hx + hw - 8), 14):
                    c.poly("mid_architecture", [(tx + 5, ty), (tx + 10, ty + 5), (tx + 5, ty + 10), (tx, ty + 5)], "#3868A8", a=0.34)
                    c.ellipse("mid_architecture", tx + 5, ty + 5, 1.8, 1.8, "#FAF6EE", a=0.68)
        else:
            for st_i in range(8):
                c.rect("mid_architecture", hx + 4 + ((st_i * 19) % max(10, hw - 18)), hy + 10 + ((st_i * 17) % max(10, hh - 46)), 12, 3.0, mix(wall, "#FFF4E0", 0.22) if st_i % 2 == 0 else mix(wall, "#563E3A", 0.16), a=0.28)
        # Terracotta barrel-tile pitched roof + scalloped eaves overhang
        c.rect("mid_architecture", hx, hy, hw, 4.0, "#462A26", a=0.34)
        c.poly("mid_architecture", [(hx - 4, hy), (hx + hw * 0.5, hy - 18), (hx + hw + 4, hy)], grad=lin_grad(hx, hy - 18, hx + hw, hy, "#CF6848", "#8A3C2C"))
        for ex in range(int(hx), int(hx + hw + 2), 9):
            c.ellipse("mid_architecture", ex, hy + 0.5, 3.8, 2.2, "#B24E36")
        # Multi-story windows w/ wrought-iron balconies & dripping red geraniums!
        for row_i, wy in enumerate((hy + 22, hy + 58)):
            if wy > gy - 44:
                continue
            for wx in (hx + 18, hx + hw - 42):
                c.rect("mid_architecture", wx - 3, wy, 3.0, 24, accent)
                c.rect("mid_architecture", wx + 22, wy, 3.0, 24, accent)
                c.rect("mid_architecture", wx, wy, 22, 24, "#46505E", rx=0.8)
                c.rect("lit_night", wx + 1, wy + 1, 20, 22, grad=rad_grad(wx + 11, wy + 12, 15, "#FFF4C4", "#E69238", 0.96, 0.78))
                c.rect("mid_architecture", wx + 10.4, wy, 1.2, 24, "#FAF4EC", a=0.80)
                c.rect("lit_night", wx + 10.4, wy, 1.2, 24, "#3A2C28", a=0.76)
                c.rect("lit_night", wx + 1, wy + 11.5, 20, 1.0, "#3A2C28", a=0.70)
                # Wrought-iron balcony + red geranium flowers on upper story!
                if row_i == 0:
                    c.rect("mid_architecture", wx - 4, wy + 18, 30, 1.8, "#2A2428")
                    c.rect("mid_architecture", wx - 4, wy + 25, 30, 2.0, "#2A2428")
                    for bi in range(wx - 2, wx + 26, 5):
                        c.rect("mid_architecture", bi, wy + 18, 1.0, 7.5, "#2A2428")
                    c.ellipse("mid_architecture", wx + 6, wy + 18.5, 3.2, 2.2, "#467048")
                    c.ellipse("mid_architecture", wx + 15, wy + 18.5, 3.0, 2.0, "#467048")
                    c.ellipse("mid_architecture", wx + 6, wy + 16.5, 2.0, 1.6, "#DF4C46")
                    c.ellipse("mid_architecture", wx + 15, wy + 16.5, 2.0, 1.5, "#E86458")
        # Ground-level scalloped pastel café awning + arched oak door w/ stone keystone & panels!
        c.scalloped_awning("mid_architecture", hx + 14, gy - 42, hw - 28, 7.6, 6, accent, "#FAF4E8")
        dcx = hx + hw * 0.5
        c.rect("mid_architecture", dcx - 14, gy - 36, 28, 36, "#DFD6C8", rx=11.0)
        c.rect("mid_architecture", dcx - 11, gy - 33, 22, 33, "#4A3226", rx=9.0)
        c.rect("mid_architecture", dcx - 0.6, gy - 32, 1.2, 32, "#2A1B14", a=0.72)
        c.rect("mid_architecture", dcx - 2.4, gy - 38.5, 4.8, 3.8, "#C8BEB0", rx=0.6)
        c.rect("lit_night", dcx - 8, gy - 29, 16, 27, grad=rad_grad(dcx, gy - 16, 15, "#FFEEC0", "#D87A34", 0.90, 0.70), rx=6.8)
        c.rect("lit_night", dcx - 0.6, gy - 29, 1.2, 27, "#38241A", a=0.65)
        # Terracotta chimneys & clay pots on alternating roofs
        if idx in (0, 2, 4):
            c.rect("mid_architecture", hx + hw * 0.72, hy - 22, 9.5, 16, "#E8D8C8")
            c.rect("mid_architecture", hx + hw * 0.72 - 1.2, hy - 24, 12.0, 2.8, "#C26046")

    # Charming colorful fluttering laundry line strung between upper balconies!
    for lx0, lx1, ly in [(194, 224, gy - 98), (748, 778, gy - 96)]:
        c.rect("mid_architecture", lx0, ly, lx1 - lx0, 1.0, "#382C2A", a=0.72)
        for ci, ccol in enumerate(["#FAF4EC", "#E86C58", "#5E98B8"]):
            c.rect("mid_architecture", lx0 + 4 + ci * 8.5, ly + 1, 6.8, 9.0, ccol, rx=0.6)


def _draw_tram_28(c: PlaceSceneCanvas) -> None:
    """Iconic sunny canary-yellow LISBON TRAM 28 gliding across the miradouro plaza!"""
    gy = c.ground_y
    tx, ty, tw, th = 408.0, gy - 42.0, 142.0, 39.0
    # Contact shadow & steel wheels resting cleanly on tramway rails
    c.ellipse("ground_surface", tx + tw * 0.5, gy + 5, tw * 0.52, 4.5, "#28222C", a=0.34)
    for wx in (tx + 28, tx + 44, tx + tw - 44, tx + tw - 28):
        c.ellipse("ground_surface", wx, gy + 1.5, 4.5, 4.5, "#2A2830")
    # Classic cream & canary-yellow Remodelado body
    c.rect("ground_surface", tx, ty, tw, th, grad=lin_grad(tx, ty, tx, ty + th, "#F6C846", "#D69E28"), rx=4.5)
    c.rect("ground_surface", tx + 1, ty + 2, tw - 2, 16, "#FAF2DE", rx=3.5)
    c.rect("ground_surface", tx + 1, ty + 18, tw - 2, 3.0, "#9E3E32")  # classic red belt stripe
    # Dark roof clerestory & angled brass pantograph reaching overhead catenary!
    c.rect("ground_surface", tx + 8, ty - 4.5, tw - 16, 5.2, "#464852", rx=2.0)
    c.rect("ground_surface", tx + 34, ty - 7.5, tw - 68, 3.5, "#6E727C", rx=1.2)
    pcx = tx + tw * 0.5
    # Overhead electric tram catenary wire spanning street right across brass pantograph!
    c.rect("ground_surface", 260, ty - 27, 440, 1.0, "#2E2A30", a=0.72)
    c.beam("ground_surface", pcx - 10, ty - 7, pcx, ty - 26, 1.5, "#3E3630")
    c.beam("ground_surface", pcx + 10, ty - 7, pcx, ty - 26, 1.5, "#3E3630")
    c.rect("ground_surface", pcx - 11, ty - 27, 22, 1.8, "#DFB452")
    # Classic front & rear curved bumper skirt + side step rails
    c.rect("ground_surface", tx - 2, ty + th - 6, tw + 4, 4.0, "#38343A", rx=1.2)
    c.rect("ground_surface", tx + 10, ty + th - 2, 16, 1.8, "#C8A44E")
    c.rect("ground_surface", tx + tw - 26, ty + th - 2, 16, 1.8, "#C8A44E")
    # Number "28" destination board + row of glowing warm passenger windows!
    c.rect("ground_surface", tx + tw * 0.5 - 11, ty - 3.5, 22, 5.0, "#2A2628", rx=0.8)
    for wi in range(5):
        wx = tx + 12 + wi * 24.5
        c.rect("ground_surface", wx, ty + 5, 19, 11.5, "#42525E", rx=1.4)
        c.rect("lit_night", wx + 1, ty + 6, 17, 9.5, grad=rad_grad(wx + 9.5, ty + 10.5, 11, "#FFF6CC", "#F09E38", 0.96, 0.80), rx=1.0)
    # Warm headlight + soft shorter light beam cone!
    c.ellipse("ground_surface", tx + tw - 2, ty + 28, 3.2, 3.2, "#FFF2C4")
    c.glow_halo(tx + tw - 2, ty + 28, 14, "#FFF4C4", "#E89A38", 0.68)
    c.poly("lit_night", [(tx + tw, ty + 26), (tx + tw + 68, ty + 14), (tx + tw + 68, ty + 46), (tx + tw, ty + 31)], grad=lin_grad(tx + tw, ty + 28, tx + tw + 68, ty + 28, "#FFF2BA", "#FFF2BA", 0.26, 0.0))


def _draw_calcada_terrace_and_festoons(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    gh = 320.0 - gy
    # Iconic cream-limestone calçada portuguesa mosaic terrace (ZERO brick grid!)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, gh, grad=lin_grad(0, gy, 0, 320, "#DCD4C6", "#A49A8C"))
    # Grounding contact shadow bands under townhouses
    c.rect("ground_surface", 0, gy, 314, 7.0, grad=lin_grad(0, gy, 0, gy + 7.0, "#322428", "#48343A", 0.30, 0.0))
    c.rect("ground_surface", 650, gy, 314, 7.0, grad=lin_grad(0, gy, 0, gy + 7.0, "#322428", "#48343A", 0.30, 0.0))

    # Alternating charcoal-basalt wavy Portuguese calçada mosaic bands!
    for w_i in range(3):
        wy = gy + 24 + w_i * 19
        pts_d = []
        for s_i in range(25):
            sx = s_i * 40.0
            sy = wy + math.sin(s_i * 0.9 + w_i * 0.8) * 4.5
            pts_d.append((sx, sy))
        wave_top = "M" + "L".join(f"{_r(x)},{_r(y)}" for x, y in pts_d)
        wave_bot = "L".join(f"{_r(x)},{_r(y + 5.8)}" for x, y in reversed(pts_d))
        c.path("ground_surface", f"{wave_top}L{wave_bot}Z", fill="#4C4A50", a=0.38)
    # Subtle organic hand-laid calçada mosaic cube flecks across the plaza (zero brick grid!)
    for i in range(72):
        cx_c = (i * 179 + 19) % 944 + 8
        cy_c = gy + 16 + ((i * 53 + 9) % 68)
        c.rect("ground_surface", cx_c, cy_c, 4.2, 3.0, "#504D54" if i % 3 == 0 else "#F4EEE2", a=0.24, rx=0.5)
    # Gleaming curved steel tramway rails embedded cleanly across calçada street!
    for ry in (gy + 4, gy + 11):
        c.rect("ground_surface", 0, ry, PLACE_VB_W, 1.8, "#5A5A64")
        c.rect("ground_surface", 0, ry, PLACE_VB_W, 0.7, "#E8EAEF", a=0.68)

    # Central miradouro stone balustrade parapet framing the view over Tagus River
    c.rect("near_street", 312, gy - 22, 340, 3.6, "#EAE2D4")
    c.rect("near_street", 312, gy - 4, 340, 4.0, "#9A9084")
    for bx in range(320, 646, 16):
        c.rect("near_street", bx, gy - 19, 3.2, 16, "#C8C0B4")

    # Iconic festive São João catenary lantern strings crisscrossing street!
    for sx0, sx1, sy, sag in [(280, 680, gy - 102, 24), (200, 360, gy - 84, 16), (600, 760, gy - 84, 16)]:
        c.path(
            "near_street",
            f"M{_r(sx0)},{_r(sy)}Q{_r((sx0 + sx1) * 0.5)},{_r(sy + sag)},{_r(sx1)},{_r(sy)}"
            f"L{_r(sx1)},{_r(sy + 1.4)}Q{_r((sx0 + sx1) * 0.5)},{_r(sy + sag + 1.4)},{_r(sx0)},{_r(sy + 1.4)}Z",
            fill="#2E262A",
            a=0.78,
        )
        for bi in range(1, 8):
            t = bi / 8.0
            bx_f = sx0 + (sx1 - sx0) * t
            by_f = sy + sag * 0.5 * (4.0 * t * (1.0 - t))
            bcol = ["#E85446", "#F2BE46", "#4A9E7E", "#FAF2DE"][bi % 4]
            c.ellipse("near_street", bx_f, by_f + 3.0, 2.8, 3.2, bcol)
            c.glow_halo(bx_f, by_f + 3.0, 10, "#FFE8A8", bcol, 0.52)

    # Charming striped terracotta café parasol & bistro table + terracotta olive pots!
    px_u = 342.0
    c.rect("near_street", px_u - 1.0, gy - 44, 2.0, 44, "#4A3A32")
    c.path("near_street", f"M{_r(px_u - 22)},{_r(gy - 38)}Q{_r(px_u)},{_r(gy - 52)},{_r(px_u + 22)},{_r(gy - 38)}Z", fill="#C85242")
    c.path("near_street", f"M{_r(px_u - 9)},{_r(gy - 38)}Q{_r(px_u)},{_r(gy - 50)},{_r(px_u + 9)},{_r(gy - 38)}Z", fill="#FAF4E8")
    c.rect("near_street", px_u - 12, gy - 16, 24, 2.8, "#FAF4E8", rx=0.8)
    c.rect("near_street", px_u - 1.0, gy - 14, 2.0, 14, "#3A3230")
    # Tiny espresso cup & pastel de nata plate on bistro table
    c.rect("near_street", px_u - 6.5, gy - 18.6, 3.6, 2.6, "#FAF4EC", rx=0.5)
    c.ellipse("near_street", px_u + 5.0, gy - 17.0, 3.6, 1.2, "#DFB452")
    # Small chalkboard A-frame cafe menu beside parasol
    c.poly("near_street", [(px_u + 26, gy), (px_u + 30, gy - 16), (px_u + 34, gy - 16), (px_u + 38, gy)], "#5A4234")
    c.rect("near_street", px_u + 29, gy - 14, 6.2, 8.8, "#2A2C34", rx=0.4)
    # Flanking wrought-iron café bistro chairs
    for cx_b, sgn in [(px_u - 18, -1), (px_u + 18, 1)]:
        c.rect("near_street", cx_b - 4, gy - 10, 8, 1.8, "#3A3230")
        c.rect("near_street", cx_b + sgn * 3.5, gy - 20, 1.4, 20, "#3A3230")
        c.rect("near_street", cx_b - sgn * 3.5, gy - 10, 1.4, 10, "#3A3230")
    for ox_p in (316, 636):
        c.rect("near_street", ox_p - 5, gy - 10, 10, 10, "#C46242", rx=1.2)
        c.ellipse("near_street", ox_p, gy - 14, 7.5, 6.2, "#54764E")
        c.ellipse("near_street", ox_p - 2, gy - 16, 4.2, 3.0, "#769868", a=0.76)

    # Render Tram 28 cleanly AFTER ground rails inside ground_surface!
    _draw_tram_28(c)

    # Soft Blue-Hour warm streetlamp pools kissing townhouse doorways gently
    for lx_g in (148, 480, 812):
        c.ellipse("lit_night", lx_g, gy + 10, 44, 8.5, grad=rad_grad(lx_g, gy + 10, 44, "#FFDC94", "#E88E38", 0.20, 0.0))


def build_alfama() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="pt/lisbon/alfama",
        name="Alfama",
        subtitle="Lisbon Miradouro · Tram 28, Azulejo Townhouses, Pantheon Dome, Tagus & Calçada",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_tagus(c)
    _draw_pantheon_and_townhouses(c)
    _draw_calcada_terrace_and_festoons(c)
    return c.to_scene_dict()
