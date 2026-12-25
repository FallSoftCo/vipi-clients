"""#016 Kitsilano, Vancouver, Canada — v6.1 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Pacific Northwest beach-town editorial craft:
  - Low Pacific golden sunset dipping into English Bay with seamless atmospheric sun glow
    (zero hard clipped oval!), drifting gouache cumulus banks & soaring sea gulls
  - Multi-plane West Vancouver & North Shore headlands with subtle Point Atkinson lighthouse
    & twinkling hillside homes at Blue Hour
  - English Bay with anchored sailboats, stand-up paddleboarder, foaming golden surf laps &
    shimmering sun-path column
  - Star landmarks unmistakably screaming KITSILANO:
    * The iconic oceanfront saltwater KITSILANO POOL (luminous aquamarine lap lanes, buoys,
      stainless ladders, starting blocks, draped towel bench, riprap boulders & timber rail)
    * Heritage cedar-and-white KITSILANO BATHHOUSE pavilion with gable window, cedar shingles,
      breezeway arch & warm brass bulkhead lanterns
    * Elevated coral-and-cream CEDAR LIFEGUARD STAND on angled pilings with rescue buoy & stairs
  - Lived-in West 4th beach culture: driftwood logs, striped beach umbrella & towel, vibrant
    surfboard rack, beach coffee shack with pergola/espresso bar/chalkboard/beach cruiser bike,
    sculpted coastal arbutus & Douglas-fir trees, and organic sandy beach + seawall bike lane!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _douglas_fir(c: PlaceSceneCanvas, bx: float, by: float, h: float, w: float, seed: int) -> None:
    """Layered asymmetrical coastal Douglas fir / western red cedar."""
    c.ellipse("ground_surface", bx + 5, by + 2, w * 0.72, 4.0, "#243036", a=0.22)
    c.rect("near_street", bx - 2.6, by - h * 0.36, 5.2, h * 0.38, "#4E382E")
    tiers = 9
    for i in range(tiers):
        t = i / (tiers - 1)
        ty = by - h * (0.20 + t * 0.78)
        hw = (1.0 - t * 0.72) * w + ((i * 7 + seed * 5) % 4)
        skew = ((i + seed) % 3 - 1) * 2.2
        col = ["#1B3A34", "#244A40", "#325F4E", "#48785E"][min(3, i // 2)]
        c.path(
            "near_street",
            f"M{_r(bx)},{_r(ty - 14)}L{_r(bx + hw + skew)},{_r(ty + 6)}"
            f"Q{_r(bx + hw * 0.4)},{_r(ty + 3)},{_r(bx)},{_r(ty + 7)}"
            f"Q{_r(bx - hw * 0.4)},{_r(ty + 3)},{_r(bx - hw + skew)},{_r(ty + 6)}Z",
            fill=col,
        )
        c.path(
            "near_street",
            f"M{_r(bx)},{_r(ty - 14)}L{_r(bx - hw + skew)},{_r(ty + 6)}L{_r(bx - hw * 0.14)},{_r(ty + 2)}Z",
            fill=mix(col, "#FFD8A8", 0.28),
            a=0.45,
        )


def _dune_grass_clump(c: PlaceSceneCanvas, gx: float, gy: float, scale: float, seed: int) -> None:
    """Organic wind-bent coastal marram grass tuft (zero stiff geometric fans!)."""
    c.ellipse("ground_surface", gx + 2, gy + 1, 9.0 * scale, 2.2 * scale, "#4E4234", a=0.20)
    blades = [
        (-5.5, -9.0, -2.5, "#4E6A44"),
        (-3.2, -13.5, 1.0, "#6E8854"),
        (-1.0, -16.0, 4.2, "#9AA868"),
        (1.6, -12.8, 6.2, "#7C9456"),
        (3.8, -9.8, 7.6, "#58764A"),
        (5.2, -7.2, 8.8, "#B4B472"),
    ]
    for i, (ox, h, bend, col) in enumerate(blades):
        wob = ((i * 11 + seed * 7) % 5) - 2.0
        bx = gx + ox * scale
        tip_x = bx + (bend + wob * 0.45) * scale
        tip_y = gy + (h - (wob * 0.35)) * scale
        mid_x = bx + (bend * 0.35) * scale
        mid_y = gy + h * 0.56 * scale
        c.path(
            "ground_surface",
            f"M{_r(bx - 1.1 * scale)},{_r(gy)}Q{_r(mid_x - 0.8 * scale)},{_r(mid_y)},{_r(tip_x)},{_r(tip_y)}"
            f"Q{_r(mid_x + 1.0 * scale)},{_r(mid_y)},{_r(bx + 1.1 * scale)},{_r(gy)}Z",
            fill=col,
            a=0.92,
        )


def _draw_sky_and_bay(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Seamless full-width Pacific sunset wash fading gracefully (zero hard oval clip!)
    c.rect("sky_haze", 0, 26, PLACE_VB_W, 146, grad=lin_grad(0, 26, 0, 172, "#F29E7C", "#FFE4AE", 0.0, 0.72))
    c.rect("sky_haze", 0, 88, PLACE_VB_W, 84, grad=lin_grad(0, 88, 0, 172, "#FFD29E", "#FFEAC4", 0.0, 0.32))
    # Soft circular sunset halo (radius == rx == ry so RadialGradientPaint never clips into an ellipse seam!)
    c.ellipse("sky_haze", 476, 134, 150, 150, grad=rad_grad(476, 134, 150, "#FFF6D6", "#F8A06E", 0.46, 0.0))
    c.ellipse("sky_haze", 476, 135, 22, 22, grad=rad_grad(476, 135, 22, "#FFFCE8", "#FFBA70", 0.96, 0.0))
    c.cirrus_streak(140, 28, 210, 4.2, "#FFE6CC", 0.28)
    c.cirrus_streak(688, 24, 198, 3.8, "#FCDCC6", 0.26)
    c.cirrus_streak(430, 44, 142, 3.0, "#FFEBD2", 0.24)
    c.cumulus_bank(156, 58, 232, 22, "#9A8AAE", "#D6989E", "#FDE0B6", a=0.42, seed=3)
    c.cumulus_bank(794, 54, 244, 24, "#9082A8", "#CE929A", "#FCD8AE", a=0.40, seed=7)
    for gx, gy_b, gs in [(274, 62, 0.86), (298, 52, 0.70), (620, 48, 0.82), (646, 58, 0.68), (528, 68, 0.60)]:
        c.path(
            "sky_haze",
            f"M{_r(gx - 6 * gs)},{_r(gy_b)}Q{_r(gx - 3 * gs)},{_r(gy_b - 3.6 * gs)},{_r(gx)},{_r(gy_b - 0.4 * gs)}"
            f"Q{_r(gx + 3 * gs)},{_r(gy_b - 3.6 * gs)},{_r(gx + 6 * gs)},{_r(gy_b)}"
            f"Q{_r(gx + 2.5 * gs)},{_r(gy_b - 1.8 * gs)},{_r(gx)},{_r(gy_b + 1.0 * gs)}"
            f"Q{_r(gx - 2.5 * gs)},{_r(gy_b - 1.8 * gs)},{_r(gx - 6 * gs)},{_r(gy_b)}Z",
            fill="#4A4256",
            a=0.52,
        )

    # ===== 2-Plane North Shore Mountains & West Vancouver Headlands =====
    # Far misty alpine ridge (atmospheric depth!)
    c.path(
        "far_horizon",
        "M0,156Q68,128,132,122Q196,104,264,116Q328,92,396,114Q452,130,502,136"
        "Q564,106,626,96Q694,112,756,94Q826,110,898,98Q936,108,964,116L964,162L0,162Z",
        grad=lin_grad(480, 92, 480, 162, "#8C8CA8", "#626C86", 0.72, 0.90),
    )
    # Nearer forested West Vancouver headlands with soft organic crest curves
    c.path(
        "far_horizon",
        "M0,160Q44,142,96,136Q154,126,216,120Q278,108,332,124Q384,118,432,138"
        "Q476,144,518,138Q574,116,634,112Q698,124,764,110Q834,122,906,112Q942,118,964,124L964,162L0,162Z",
        grad=lin_grad(480, 108, 480, 162, "#5E6E8A", "#3A4E64"),
    )
    # Sunlit/shadowed organic valley contours for sculpted coastal volume (zero boxy facets!)
    for f_d in [
        "M216,120Q254,112,282,110Q296,134,306,158L226,158Q240,136,216,120Z",
        "M332,124Q364,120,388,122Q398,140,406,158L340,158Q346,138,332,124Z",
        "M574,116Q610,112,638,116Q650,136,660,158L586,158Q590,138,574,116Z",
        "M764,110Q806,118,840,124Q848,140,852,158L774,158Q778,136,764,110Z",
    ]:
        c.path("far_horizon", f_d, fill="#2D3E52", a=0.28)
    # Point Atkinson Lighthouse grounded cleanly on rocky West Van headland!
    lhx, lhy = 128.0, 134.0
    c.poly("far_horizon", [(lhx - 2.8, lhy + 17), (lhx - 1.5, lhy), (lhx + 1.5, lhy), (lhx + 2.8, lhy + 17)], "#F2EAE0")
    c.rect("far_horizon", lhx - 2.0, lhy - 2.8, 4.0, 2.8, "#C84B3C")
    c.poly("lit_night", [(lhx + 1, lhy - 1.5), (lhx + 74, lhy - 12), (lhx + 74, lhy + 6)], "#FFF2BA", a=0.16)
    c.ellipse("lit_night", lhx, lhy - 1.4, 2.4, 2.4, "#FFF4C4", a=0.95)
    # Twinkling West Van hillside home lights at Blue Hour
    for hx in range(40, 920, 42):
        if 426 < hx < 524 or abs(hx - lhx) < 20:
            continue
        c.ellipse("lit_night", hx, 146 + ((hx * 7) % 10), 1.2, 1.0, "#FFE4A6", a=0.72)
    # Soft drifting coastal mist band separating hills from English Bay water
    c.rect("far_horizon", 0, 142, PLACE_VB_W, 22, grad=lin_grad(0, 142, 0, 164, "#FDE4CC", "#FDE4CC", 0.0, 0.34))
    # Dark forested shoreline fringe
    c.path("far_horizon", "M0,160Q120,148,296,156Q420,152,516,158Q700,148,964,154L964,162L0,162Z", fill="#2A4844", a=0.88)

    # ===== English Bay Shimmering Water =====
    c.rect("mid_water", 0, 158, PLACE_VB_W, 56, grad=lin_grad(0, 158, 0, 214, "#4A8FA6", "#1C5872"))
    # Golden sunset reflection path dipping from sun down across English Bay!
    for i in range(11):
        ry = 160.5 + i * 3.8
        rw = 26.0 + i * 5.8
        rx_off = ((i * 13) % 7) - 3.0
        c.wave_glint("mid_water", 476 + rx_off, ry, rw, 1.8 - i * 0.04, "#FFE4A8", 0.72 - i * 0.04)
    # Secondary gentle sky-tinted bay ripples
    for wx, wy, wl, wa in [
        (88, 172, 46, 0.42),
        (220, 174, 54, 0.40),
        (338, 166, 36, 0.38),
        (618, 172, 48, 0.44),
        (742, 168, 44, 0.40),
        (868, 176, 54, 0.38),
        (196, 184, 48, 0.34),
        (686, 186, 56, 0.34),
    ]:
        c.wave_glint("mid_water", wx, wy, wl, 1.3, "#DCF4FA", wa)

    # Anchored sailboats silhouetted softly across English Bay
    for bx, by, sc, tilt in [(262, 168, 0.88, -1), (368, 164, 0.72, 1), (594, 166, 0.94, 1), (758, 172, 0.82, -1)]:
        c.poly(
            "mid_water",
            [(bx - 12 * sc, by), (bx + 12 * sc, by), (bx + 9 * sc, by + 3.4 * sc), (bx - 9 * sc, by + 3.4 * sc)],
            "#FBF4EC",
        )
        c.rect("mid_water", bx - 10 * sc, by + 2.4 * sc, 20 * sc, 1.2 * sc, "#2E5468")
        c.poly("mid_water", [(bx, by - 1.5 * sc), (bx, by - 22 * sc), (bx + 9.5 * sc * tilt, by - 2 * sc)], "#FFF8EE")
        c.poly("mid_water", [(bx - 1.5 * sc * tilt, by - 1.5 * sc), (bx - 1.0 * sc * tilt, by - 17 * sc), (bx - 8.5 * sc * tilt, by - 2 * sc)], "#E6DDD0")
        c.wave_glint("mid_water", bx, by + 4.8 * sc, 18 * sc, 1.1, "#FFF2D6", 0.42)
        c.ellipse("lit_night", bx, by - 22.2 * sc, 1.2, 1.2, "#FFE6A0", a=0.88)

    # Stand-up paddleboarder (with standing silhouette & paddle!) gliding along English Bay
    px, py = 656.0, 185.0
    c.ellipse("mid_water", px, py + 2.0, 14.5, 2.2, "#F6E4CE", a=0.94)
    c.rect("mid_water", px - 11.0, py + 1.4, 22.0, 1.1, "#E86A54")
    c.ellipse("mid_water", px - 1.0, py - 9.8, 1.6, 1.8, "#344654")
    c.rect("mid_water", px - 2.6, py - 7.8, 3.2, 5.4, "#E26A58", rx=0.8)
    c.beam("mid_water", px - 1.6, py - 2.4, px - 1.8, py + 1.4, 1.2, "#2E3E4C")
    c.beam("mid_water", px + 0.6, py - 2.4, px + 0.8, py + 1.4, 1.2, "#2E3E4C")
    c.beam("mid_water", px - 2.0, py - 6.0, px + 4.5, py + 3.0, 0.9, "#46382E")  # paddle
    c.wave_glint("mid_water", px - 14.0, py + 3.6, 20.0, 1.0, "#EAF8FC", 0.54)

    # Foaming golden surf laps curving softly along the Kitsilano sandy shoreline
    c.path(
        "mid_water",
        f"M0,204Q180,192,350,200Q520,206,680,196Q840,190,964,202L964,{gy}L0,{gy}Z",
        fill="#EEDCB8",
    )
    c.path(
        "mid_water",
        "M0,202Q180,190,350,198Q520,204,680,194Q840,188,964,200Q840,192,680,198Q520,208,350,202Q180,195,0,207Z",
        fill="#FFF8EC",
        a=0.78,
    )
    c.path(
        "mid_water",
        "M32,205Q200,196,380,203Q560,209,730,199Q860,194,940,203Q860,197,730,202Q560,212,380,206Q200,199,32,208Z",
        fill="#B6DDE4",
        a=0.46,
    )


def _draw_kits_pool_and_bathhouse(c: PlaceSceneCanvas) -> None:
    """THE unmistakable Kitsilano landmark: 137m saltwater Kits Pool + heritage Bathhouse!"""
    # ===== Granite seawall riprap boulders protecting Kits Pool along ocean edge =====
    boulders = [
        (264, 22, 11), (286, 26, 13), (314, 20, 10), (336, 24, 12),
        (362, 22, 10), (386, 26, 13), (416, 24, 11), (444, 26, 13),
        (472, 22, 10), (496, 26, 12), (522, 24, 11), (546, 26, 12),
    ]
    for bx, bw, bh in boulders:
        by = 197.0
        col = "#666468" if (bx % 3 == 0) else "#7A7678"
        c.path(
            "mid_landmark",
            f"M{_r(bx - bw * 0.5)},{_r(by + bh * 0.4)}L{_r(bx - bw * 0.36)},{_r(by - bh * 0.55)}"
            f"L{_r(bx + bw * 0.14)},{_r(by - bh * 0.65)}L{_r(bx + bw * 0.52)},{_r(by - bh * 0.15)}"
            f"L{_r(bx + bw * 0.46)},{_r(by + bh * 0.45)}Z",
            fill=col,
        )
        c.poly(
            "mid_landmark",
            [(bx - bw * 0.36, by - bh * 0.55), (bx + bw * 0.14, by - bh * 0.65), (bx + bw * 0.20, by - bh * 0.10), (bx - bw * 0.24, by - bh * 0.10)],
            mix(col, "#FFE2BA", 0.32),
            a=0.74,
        )

    # ===== Saltwater Kitsilano Pool Deck & Iconic Aquamarine Basin =====
    c.poly("mid_landmark", [(258, 198), (566, 198), (602, 232), (232, 232)], fill="#EDE6D8")
    c.poly("mid_landmark", [(258, 198), (566, 198), (570, 203), (254, 203)], "#D2C9B6")
    # Coastal safety rail along far seaward side of Kits Pool deck
    c.rect("mid_landmark", 262, 193.5, 300, 1.4, "#F6F0E4")
    for px in range(266, 564, 24):
        c.rect("mid_landmark", px, 193.5, 1.6, 6.2, "#DFD6C6")
    # Aquamarine saltwater basin!
    c.poly(
        "mid_landmark",
        [(272, 204), (552, 204), (578, 224), (250, 224)],
        grad=lin_grad(412, 204, 412, 224, "#36C2CE", "#1892A8"),
    )
    # Crisp painted perspective swim-lane lines & floating coral/white buoys
    for frac in (0.18, 0.34, 0.50, 0.66, 0.82):
        y_ln = 204.0 + frac * 20.0
        xl = 272.0 - frac * 22.0
        xr = 552.0 + frac * 26.0
        c.rect("mid_landmark", xl + 4, y_ln - 0.5, xr - xl - 8, 1.0, "#E6FBFF", a=0.68)
        for bi in range(9):
            bx_d = xl + 18 + bi * ((xr - xl - 36) / 8.0)
            c.ellipse("mid_landmark", bx_d, y_ln, 1.6, 0.9, "#E86858" if (bi % 3 == 0) else "#FFF4DE", a=0.88)
    # Water caustics & gentle swimmer kick ripples
    for wx, wy, wl in [(318, 209, 28), (424, 213, 38), (474, 217, 46), (366, 219, 32), (512, 210, 26)]:
        c.wave_glint("mid_landmark", wx, wy, wl, 1.1, "#E2FCFF", 0.58)
    # Swimmer silhouette & turquoise wake in lane 3!
    swx, swy = 406.0, 212.5
    c.ellipse("mid_landmark", swx, swy, 2.2, 1.8, "#F2B892")
    c.ellipse("mid_landmark", swx - 0.6, swy - 0.7, 2.0, 1.0, "#E86858")  # coral swim cap
    c.wave_glint("mid_landmark", swx - 14, swy + 0.6, 20, 1.2, "#E8FCFF", 0.72)
    # Stainless pool ladders & starting blocks along east end
    for sb_y in (206, 211, 216, 221):
        sb_x = 554 + (sb_y - 204) * 1.18
        c.rect("mid_landmark", sb_x, sb_y - 3.6, 6.2, 4.0, "#F8F2E8", rx=0.6)
        c.rect("mid_landmark", sb_x, sb_y - 4.0, 6.2, 1.2, "#367E8C")
    for lx_l in (312, 492):
        c.beam("mid_landmark", lx_l, 222.5, lx_l + 1, 218.0, 1.1, "#DAE4E8")
        c.beam("mid_landmark", lx_l + 4.5, 222.5, lx_l + 5.5, 218.0, 1.1, "#DAE4E8")
    # Cedar deck bench + draped coral towel near south coping
    c.rect("mid_landmark", 342, 226.5, 28, 3.0, "#8E6444", rx=0.5)
    c.rect("mid_landmark", 346, 226.0, 9, 2.2, "#E86A54", rx=0.4)
    c.rect("mid_landmark", 345, 229.5, 2.0, 2.6, "#5C402E")
    c.rect("mid_landmark", 365, 229.5, 2.0, 2.6, "#5C402E")
    # Underwater turquoise glow strictly INSIDE pool basin at Blue Hour!
    c.poly(
        "lit_night",
        [(272, 204), (552, 204), (578, 224), (250, 224)],
        grad=lin_grad(412, 204, 412, 224, "#5CEEF2", "#18A8C0", 0.44, 0.28),
    )

    # ===== Classic Heritage Kitsilano Bathhouse Pavilion =====
    bx, by, bw, bh = 148.0, 174.0, 126.0, 44.0
    # Subtle side return shadow wall
    c.poly("mid_architecture", [(bx + bw, by), (bx + bw + 8, by + 4), (bx + bw + 8, by + bh), (bx + bw, by + bh)], "#B6A28A")
    c.rect("mid_architecture", bx, by, bw, bh, grad=lin_grad(bx, by, bx, by + bh, "#F6ECDC", "#DCCAB0"))
    # Tactile limewash plaster patches (lineless gouache texture!)
    for px_m, py_m, pw_m, ph_m, col_m in [
        (bx + 8, by + 10, 22, 9, "#E4D4BA"),
        (bx + 88, by + 6, 26, 8, "#EFE4D0"),
        (bx + 36, by + 18, 12, 7, "#D8C4A6"),
        (bx + 104, by + 20, 14, 6, "#E2D0B6"),
    ]:
        c.rect("mid_architecture", px_m, py_m, pw_m, ph_m, col_m, a=0.52, rx=1.2)
    # Cedar wainscot plank band + varied tonal slats
    c.rect("mid_architecture", bx, by + 26, bw, 18, "#8F6042")
    for px in range(int(bx) + 4, int(bx + bw), 6):
        c.rect("mid_architecture", px, by + 26, 5.0, 18, "#9C6B4A" if ((px // 6) % 2 == 0) else "#7D5236", a=0.40)
        c.rect("mid_architecture", px, by + 26, 0.9, 18, "#603B26", a=0.45)
    # Iconic pitched coastal sea-green standing-seam roof with gable dormer!
    c.poly(
        "mid_architecture",
        [(bx - 12, by + 2), (bx + 18, by - 22), (bx + bw - 18, by - 22), (bx + bw + 12, by + 2)],
        grad=lin_grad(bx, by - 22, bx, by + 2, "#46786E", "#284E4A"),
    )
    c.rect("mid_architecture", bx - 12, by + 2, bw + 24, 4.2, "#243436", a=0.38)
    for rx in range(int(bx + 12), int(bx + bw - 10), 9):
        c.beam("mid_architecture", rx, by - 21, rx + (rx - (bx + bw * 0.5)) * 0.16, by + 1, 0.9, "#6A9E90", a=0.48)
    # Center pitched dormer gable with glowing round porthole window!
    gcx = bx + bw * 0.5
    c.poly("mid_architecture", [(gcx - 20, by - 2), (gcx, by - 25), (gcx + 20, by - 2)], "#EFE6D4")
    c.poly("mid_architecture", [(gcx - 23, by - 1), (gcx, by - 28), (gcx + 23, by - 1), (gcx + 19, by), (gcx, by - 22), (gcx - 19, by)], "#2E5650")
    c.ellipse("mid_architecture", gcx, by - 11.5, 5.2, 5.2, "#344C56")
    c.ellipse("lit_night", gcx, by - 11.5, 4.2, 4.2, "#FFD278", a=0.92)
    c.rect("lit_night", gcx - 0.5, by - 15.7, 1.0, 8.4, "#4E3A30")
    c.rect("lit_night", gcx - 4.2, by - 12.0, 8.4, 1.0, "#4E3A30")
    # Cornice dentils, arched central breezeway & sunlit clerestory windows
    c.cornice_dentils("mid_architecture", bx, by - 1, bw, 4.2, "#EDE2CE", "#FFF8EC", "#5A4638")
    c.arch_win("mid_architecture", bx + 48, by + 14, 30, 30, "#2E3A42")
    c.arch_win("lit_night", bx + 49.5, by + 15.5, 27, 28, "#FFCF7A", a=0.88)
    # Small interior cedar shadow silhouettes inside arched breezeway
    c.rect("lit_night", bx + 53, by + 28, 20, 14, "#6A482A", a=0.22)
    for wx in (bx + 12, bx + 28, bx + 86, bx + 102):
        c.rect("mid_architecture", wx - 1, by + 23.5, 13, 2.0, "#E8DCC8")  # sill
        c.rect("mid_architecture", wx, by + 11, 11, 13, "#364C54", rx=1.0)
        c.rect("mid_architecture", wx + 1, by + 12, 9, 11, "#FFDC94", a=0.72)
        c.rect("lit_night", wx + 1, by + 12, 9, 11, "#FFD072", a=0.92)
        c.rect("lit_night", wx + 5.0, by + 12, 1.0, 11, "#5A4436")
        c.rect("lit_night", wx + 1, by + 17, 9, 1.0, "#5A4436")
    # Heritage signage band ("KITS POOL")
    c.rect("mid_architecture", bx + 38, by + 3.8, 50, 7.6, "#285862", rx=1.0)
    for sx in range(int(bx + 43), int(bx + 83), 4):
        c.rect("mid_architecture", sx, by + 6.4, 2.4, 2.4, "#F8F2E6", a=0.90)
    # Hanging colorful towels on wooden wall rack beside bathhouse
    c.rect("mid_architecture", bx + 7, by + 27, 27, 1.8, "#5A3C28")
    for ti, col_t in enumerate(("#E86A54", "#3BA6B2", "#F4C458")):
        tx_t = bx + 10 + ti * 8
        c.rect("mid_architecture", tx_t, by + 28, 5.2, 10.5, col_t, rx=1.0)
    # Vintage teal beach cruiser bike leaning cleanly left of the Bathhouse!
    bkx, bky = 120.0, PLACE_GROUND_Y - 2.0
    for wx_b in (bkx - 10, bkx + 10):
        c.ellipse("near_street", wx_b, bky - 6.0, 6.2, 6.2, "#323438")
        c.ellipse("near_street", wx_b, bky - 6.0, 4.4, 4.4, "#EADAC0")
        c.ellipse("near_street", wx_b, bky - 6.0, 1.2, 1.2, "#46484C")
    c.beam("near_street", bkx - 10, bky - 6, bkx - 2, bky - 13, 1.5, "#3E949A")
    c.beam("near_street", bkx - 2, bky - 13, bkx + 7, bky - 14, 1.5, "#3E949A")
    c.beam("near_street", bkx - 10, bky - 6, bkx - 1, bky - 5.5, 1.5, "#3E949A")
    c.beam("near_street", bkx - 2, bky - 13, bkx - 1, bky - 5.5, 1.5, "#3E949A")
    c.beam("near_street", bkx + 7, bky - 14, bkx + 10, bky - 6, 1.5, "#3E949A")
    c.beam("near_street", bkx + 7, bky - 14, bkx + 6, bky - 18.5, 1.4, "#4C4E52")
    c.rect("near_street", bkx - 5.2, bky - 15.2, 5.4, 2.0, "#7E5236", rx=0.8)
    c.rect("near_street", bkx + 7.5, bky - 17.5, 6.0, 4.8, "#C49A62", rx=0.8)
    # Warm brass bulkhead lanterns flanking breezeway
    for lx in (bx + 42, bx + 84):
        c.rect("mid_architecture", lx - 2.0, by + 20, 4.0, 5.2, "#46382E", rx=0.8)
        c.rect("lit_night", lx - 1.3, by + 21, 2.6, 3.2, "#FFF2C0")
        c.glow_halo(lx, by + 22.5, 14, "#FFD680", "#E88A38", 0.50)


def _draw_lifeguard_stand_and_cafe(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Beach Umbrella & Striped Towel between Kits Pool & Lifeguard Stand =====
    ux, uy = 612.0, gy + 4.0
    c.ellipse("ground_surface", ux + 10, uy + 5.0, 22, 4.8, "#5A4638", a=0.20)
    # Striped beach towel on sand
    c.poly("ground_surface", [(ux - 18, uy + 6), (ux + 6, uy + 4), (ux + 12, uy + 11), (ux - 14, uy + 13)], "#F6ECE0")
    for st in range(3):
        c.poly("ground_surface", [(ux - 15 + st * 8, uy + 6), (ux - 11 + st * 8, uy + 5.6), (ux - 6 + st * 8, uy + 12.2), (ux - 10 + st * 8, uy + 12.5)], "#3894A4" if st % 2 == 0 else "#E86852", a=0.88)
    # Angled beach umbrella
    c.beam("near_street", ux - 2, uy + 5, ux + 2, uy - 24, 1.8, "#D4C4A8")
    c.path("near_street", f"M{_r(ux - 22)},{_r(uy - 18)}Q{_r(ux + 2)},{_r(uy - 36)},{_r(ux + 26)},{_r(uy - 21)}Z", fill="#E86A54")
    c.path("near_street", f"M{_r(ux - 9)},{_r(uy - 20)}Q{_r(ux + 2)},{_r(uy - 34)},{_r(ux + 13)},{_r(uy - 22)}Z", fill="#FFF2E0")
    c.path("near_street", f"M{_r(ux - 2)},{_r(uy - 21)}Q{_r(ux + 2)},{_r(uy - 34)},{_r(ux + 6)},{_r(uy - 21.5)}Z", fill="#348E9E")

    # ===== Elevated Coral-and-Cream Cedar Lifeguard Lookout Stand =====
    lx, ly = 668.0, 166.0
    c.poly("ground_surface", [(lx - 14, gy + 2), (lx + 18, gy + 2), (lx + 64, gy + 16), (lx + 24, gy + 20)], "#5A4638", a=0.20)
    c.beam("near_street", lx - 16, gy + 2, lx - 10, ly + 28, 3.6, "#866248")
    c.beam("near_street", lx + 16, gy + 2, lx + 10, ly + 28, 3.6, "#664632")
    c.beam("near_street", lx - 13, gy - 6, lx + 13, ly + 28, 1.8, "#74523A")
    c.beam("near_street", lx + 13, gy - 6, lx - 13, ly + 28, 1.8, "#74523A")
    c.beam("near_street", lx + 30, gy + 2, lx + 12, ly + 26, 2.8, "#7A583E")
    for st in range(6):
        t = st / 5.0
        sx_t = lx + 28 - t * 14
        sy_t = gy - 2 - t * (gy - ly - 30)
        c.rect("near_street", sx_t - 2, sy_t, 8, 1.8, "#A68262")
    c.rect("near_street", lx - 22, ly + 24, 44, 4.2, "#E8DAC2", rx=0.6)
    c.rect("near_street", lx - 20, ly + 15, 40, 2.0, "#F8F2EA")
    for rx in (-18, -9, 0, 9, 18):
        c.rect("near_street", lx + rx - 1.0, ly + 15, 2.0, 10, "#F2EAE0")
    c.rect("near_street", lx - 13, ly - 2, 26, 26, grad=lin_grad(lx - 13, ly, lx + 13, ly, "#FFF8EE", "#DDD2BE"))
    c.rect("near_street", lx - 13, ly + 13, 26, 5.2, "#E26652")
    c.poly("near_street", [(lx - 21, ly - 2), (lx + 21, ly - 7), (lx + 19, ly - 1), (lx - 19, ly + 2)], "#D45240")
    c.rect("near_street", lx - 19, ly + 1, 38, 2.4, "#2C1E22", a=0.34)
    c.rect("near_street", lx - 9.5, ly + 1, 19, 9.5, "#3E6272")
    c.rect("near_street", lx - 8.5, ly + 2, 8, 7.5, "#A8D4DE", a=0.42)
    c.rect("lit_night", lx - 8.5, ly + 2, 17, 7.5, "#FFD278", a=0.92)
    c.rect("lit_night", lx - 0.5, ly + 2, 1.2, 7.5, "#5A4038")
    # Orange rescue torpedo buoy + small coral flag waving on roof
    c.ellipse("near_street", lx - 21, ly + 19, 2.6, 6.2, "#F2563C")
    c.rect("near_street", lx - 21.6, ly + 10, 1.2, 4.0, "#F8F2E8")
    c.rect("near_street", lx + 15, ly - 19, 1.4, 14, "#4E4238")
    c.poly("near_street", [(lx + 16.4, ly - 19), (lx + 27, ly - 15.5), (lx + 16.4, ly - 12)], "#E85642")
    c.glow_halo(lx + 14, ly - 8, 12, "#FFE498", "#F09438", 0.54)

    # ===== West 4th Beachfront Coffee & Juice Shack (rich coastal craft!) =====
    sx, sy, sw, sh = 742.0, 160.0, 134.0, 72.0
    # Shaded east return wall
    c.poly("mid_architecture", [(sx + sw, sy - 6), (sx + sw + 9, sy - 1), (sx + sw + 9, sy + sh), (sx + sw, sy + sh)], "#BCA890")
    c.rect("mid_architecture", sx, sy, sw, sh, grad=lin_grad(sx, sy, sx + sw, sy, "#F6ECDC", "#DCCAB4"))
    for py in range(int(sy) + 5, int(sy + 44), 5):
        c.rect("mid_architecture", sx, py, sw, 0.9, "#B69C80", a=0.30)
        if (py // 5) % 3 == 0:
            c.rect("mid_architecture", sx + ((py * 7) % 72), py, 32, 4.2, "#EADCC4", a=0.42)
    # Sun-bleached teal lower siding & stone base plinth
    c.rect("mid_architecture", sx, sy + 44, sw, 28, "#4A848A")
    for px in range(int(sx) + 4, int(sx + sw), 8):
        c.rect("mid_architecture", px, sy + 44, 1.0, 28, "#35666E", a=0.42)
    c.rect("mid_architecture", sx, sy + 66, sw, 6, "#666260")
    # Slanted butterfly roof with projecting dark cedar fascia & eaves shadow
    c.poly("mid_architecture", [(sx - 10, sy), (sx + sw + 10, sy - 9), (sx + sw + 10, sy + 1), (sx - 10, sy + 6)], "#344A52")
    c.rect("mid_architecture", sx - 6, sy + 5, sw + 12, 4.2, "#2A1E24", a=0.36)
    # Wooden sign board mounted above awning ("KITS COFFEE")
    c.rect("mid_architecture", sx + 14, sy + 8, 84, 10, "#2C565E", rx=1.2)
    for ch in range(9):
        c.rect("mid_architecture", sx + 22 + ch * 7.4, sy + 11.4, 4.2, 3.0, "#FBF2E0", a=0.90)
    # Scalloped sage-green & cream striped awning!
    c.scalloped_awning("mid_architecture", sx + 10, sy + 20, 92, 13, 8, "#4E8E76", "#FAF2E2", "#282226")
    # Open espresso counter window glowing warmly + interior espresso machine & pendant lamps!
    c.rect("mid_architecture", sx + 18, sy + 33, 76, 17, "#2E2626")
    c.rect("lit_night", sx + 20, sy + 35, 72, 15, "#FFD280", a=0.92)
    for plx in (sx + 34, sx + 56, sx + 78):
        c.rect("mid_architecture", plx - 0.5, sy + 33, 1.0, 5.2, "#3E322E")
        c.poly("mid_architecture", [(plx - 3.6, sy + 40), (plx + 3.6, sy + 40), (plx + 1.8, sy + 37.5), (plx - 1.8, sy + 37.5)], "#C86844")
        c.rect("lit_night", plx - 0.5, sy + 34, 1.0, 4.0, "#46362E", a=0.85)
        c.poly("lit_night", [(plx - 3.6, sy + 40), (plx + 3.6, sy + 40), (plx + 1.8, sy + 37.5), (plx - 1.8, sy + 37.5)], "#7A3A28", a=0.82)
        c.glow_halo(plx, sy + 41, 9, "#FFF0B0", "#E88E38", 0.44)
    # Interior espresso machine & stacked pastry jars (preserved warmly at night!)
    c.rect("mid_architecture", sx + 26, sy + 43, 12, 7.0, "#5C686E", rx=0.8)
    c.rect("mid_architecture", sx + 50, sy + 44, 6, 5.8, "#D49664", rx=1.0)
    c.rect("lit_night", sx + 26, sy + 43, 12, 6.2, "#464C52", a=0.68, rx=0.8)
    c.rect("lit_night", sx + 50, sy + 44, 6, 5.2, "#9E643A", a=0.62, rx=1.0)
    c.rect("mid_architecture", sx + 16, sy + 49, 80, 3.8, "#B48658")
    for cx_p in (sx + 44, sx + 66, sx + 74, sx + 82):
        c.rect("mid_architecture", cx_p, sy + 44.8, 3.4, 4.4, "#FAF2E6", rx=0.6)
        c.rect("lit_night", cx_p, sy + 44.8, 3.4, 4.4, "#D6C4A6", a=0.72, rx=0.6)
    # Two cedar barstools tucked beneath the counter
    for bsx in (sx + 34, sx + 72):
        c.rect("near_street", bsx - 5, gy - 14, 10, 2.4, "#9A6C44", rx=0.6)
        c.beam("near_street", bsx - 3.5, gy - 12, bsx - 5.2, gy + 1, 1.6, "#5C402C")
        c.beam("near_street", bsx + 3.5, gy - 12, bsx + 5.2, gy + 1, 1.6, "#5C402C")
    # Hanging terracotta potted fern under awning
    c.rect("mid_architecture", sx + 106, sy + 32, 1.0, 8, "#48382E")
    c.ellipse("mid_architecture", sx + 106.5, sy + 42, 4.4, 3.2, "#C46E4E")
    c.ellipse("mid_architecture", sx + 106.5, sy + 39, 6.6, 3.8, "#4A7E56")
    # A-frame chalkboard sandwich sign on left corner of café!
    ax = sx + 2.0
    c.poly("near_street", [(ax - 4, gy + 1), (ax + 2, gy - 15), (ax + 8, gy + 1)], "#363638")
    c.poly("near_street", [(ax - 2, gy - 1), (ax + 2, gy - 13), (ax + 6, gy - 1)], "#282A2E")
    c.rect("near_street", ax, gy - 9.5, 4.2, 1.0, "#F6E8CA")
    c.rect("near_street", ax - 0.5, gy - 6.5, 5.2, 1.0, "#E8986E")
    # Vintage timber SURFBOARD RACK leaning against shack right wall!
    rx_s = sx + 114.0
    c.rect("near_street", rx_s - 4, gy - 4, 24, 3.6, "#7A583E")
    for off, h_b, col_b, stripe in [
        (0, 44, "#F6C258", "#FAF2E2"),
        (6, 48, "#E86E58", "#FFF0DC"),
        (12, 42, "#389BA6", "#F8F2E4"),
        (18, 46, "#5C8A6E", "#FFE4A6"),
    ]:
        bx_f = rx_s + off
        c.path(
            "near_street",
            f"M{_r(bx_f - 2.6)},{_r(gy - 3)}Q{_r(bx_f - 3.6)},{_r(gy - h_b * 0.55)},{_r(bx_f)},{_r(gy - h_b)}"
            f"Q{_r(bx_f + 3.6)},{_r(gy - h_b * 0.55)},{_r(bx_f + 2.6)},{_r(gy - 3)}Z",
            fill=col_b,
        )
        c.rect("near_street", bx_f - 0.6, gy - h_b + 5, 1.2, h_b - 9, stripe, a=0.88)
    # Warm Edison string lights draped from café roof to lifeguard stand!
    c.cable_quad("near_street", sx + 4, sy + 2, 706, sy + 22, lx + 16, ly - 4, 0.9, "#362C2E")
    for i in range(6):
        t = (i + 1) / 7.0
        mt = 1.0 - t
        fx = mt * mt * (sx + 4) + 2 * mt * t * 706 + t * t * (lx + 16)
        fy = mt * mt * (sy + 2) + 2 * mt * t * (sy + 22) + t * t * (ly - 4) + 1.4
        c.ellipse("lit_night", fx, fy, 2.0, 2.2, "#FFF2BA")
        c.glow_halo(fx, fy, 11, "#FFD67E", "#EA8838", 0.52)


def _draw_beach_foreground_and_trees(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Organic Golden Sand Beach + Curved Seawall Promenade (ZERO brick grid!) =====
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 92, grad=lin_grad(0, gy, 0, gy + 92, "#ECDCBA", "#C6AE8A"))
    c.path(
        "ground_surface",
        f"M0,{gy + 4}Q180,{gy - 2},360,{gy + 8}Q560,{gy + 16},740,{gy + 4}Q880,{gy - 2},964,{gy + 6}L964,{gy + 28}L0,{gy + 28}Z",
        fill="#E0C9A4",
        a=0.72,
    )
    # Subtle soft pebbles & shell flecks on dry Kits Beach sand
    for px, py, pr in [(64, gy + 16, 1.4), (168, gy + 19, 1.2), (274, gy + 12, 1.3), (446, gy + 18, 1.4), (562, gy + 14, 1.2), (768, gy + 16, 1.5), (842, gy + 12, 1.2)]:
        c.ellipse("ground_surface", px, py, pr, pr * 0.65, "#9C8A74", a=0.52)
    # Timber seawall edge curb separating sand from concrete promenade
    c.path(
        "ground_surface",
        f"M0,{gy + 24}Q240,{gy + 16},500,{gy + 22}Q760,{gy + 26},964,{gy + 18}L964,{gy + 24}Q760,{gy + 32},500,{gy + 28}Q240,{gy + 22},0,{gy + 30}Z",
        fill="#9A8064",
        a=0.78,
    )
    # Concrete coastal seawall path curving along foreground lower strip
    c.path(
        "ground_surface",
        f"M0,{gy + 28}Q240,{gy + 20},500,{gy + 26}Q760,{gy + 30},964,{gy + 22}L964,320L0,320Z",
        grad=lin_grad(0, gy + 22, 0, 320, "#D6CEC2", "#B0A89C"),
    )
    for sx in range(84, 920, 96):
        c.beam("ground_surface", sx, gy + 25, sx - 28, 320, 1.1, "#8A847B", a=0.34)
    # Painted coral-rose bike lane strip + subtle white dashed divider & arrow!
    c.path(
        "ground_surface",
        "M0,294Q260,288,520,292Q780,296,964,288L964,310L0,310Z",
        fill="#A45448",
        a=0.80,
    )
    for dx in range(42, 920, 92):
        c.rect("ground_surface", dx, 299, 26, 2.0, "#F4ECE0", a=0.45, rx=0.8)
    # Weathered pale-silver Vancouver driftwood logs resting organically on Kits Beach sand!
    for dx, dy, dl, dr in [(106, gy + 12, 46, 3.8), (336, gy + 15, 58, 4.2), (598, gy + 19, 44, 3.5), (712, gy + 17, 40, 3.4)]:
        c.ellipse("ground_surface", dx + 3, dy + 3.2, dl * 0.52, 2.2, "#46382E", a=0.22)
        c.rect("ground_surface", dx - dl * 0.5, dy - dr * 0.5, dl, dr, grad=lin_grad(dx, dy - dr, dx, dy + dr, "#D2C8B8", "#8C8276"), rx=dr * 0.45)
        c.ellipse("ground_surface", dx + dl * 0.5 - 1.5, dy, 1.8, dr * 0.48, "#6A5E54")
    # Organic wind-bent dune grass clumps (zero spiky fans!)
    for idx, (gx_t, sc_g) in enumerate([(44, 1.0), (88, 0.85), (138, 0.92), (218, 0.82), (304, 0.78), (576, 0.86), (722, 0.90), (892, 0.94), (936, 0.82)]):
        _dune_grass_clump(c, gx_t, gy + 23, sc_g, seed=idx + 1)

    # ===== Coastal Douglas Firs & Arbutus Framing Both Edges (shifted clean of shack roof!) =====
    _douglas_fir(c, 32, gy + 4, 158, 44, seed=1)
    _douglas_fir(c, 82, gy + 2, 122, 34, seed=4)
    c.botanical_tree(
        tx=926,
        gy=gy + 2,
        height=144,
        crown_rx=42,
        crown_ry=36,
        deep_col="#22443A",
        mid_col="#3C6B4E",
        hi_col="#78985A",
        rim_col="#F2C87E",
        bark_dark="#784434",
        bark_lit="#C27452",
        seed=6,
        bounce_glow=True,
    )
    # Minimal coastal seawall bollard path lights glowing warmly at twilight (strictly local pools!)
    for lx in (176, 302, 576, 718, 858):
        c.rect("near_street", lx - 2.0, gy + 6, 4.0, 16, "#36424A", rx=0.8)
        c.rect("near_street", lx - 1.6, gy + 8, 3.2, 3.6, "#FFF2C8")
        c.glow_halo(lx, gy + 9.5, 13, "#FFE088", "#EA8838", 0.42)


def build_kitsilano() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="ca/vancouver/kitsilano",
        name="Kitsilano",
        subtitle="Kits Pool · English Bay · Vancouver",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_bay(c)
    _draw_kits_pool_and_bathhouse(c)
    _draw_lifeguard_stand_and_cafe(c)
    _draw_beach_foreground_and_trees(c)
    return c.to_scene_dict()
