"""#063 Hawthorne District, Portland, Oregon, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x SE Hawthorne Blvd & Mount Tabor plate (shard-02!):
  - Cozy Pacific Northwest golden-plum autumn evening w/ soft sun shafts, cirrus
    wisps, billowing clouds, crescent moon, swallows & dispersed Blue Hour stars
  - Far Horizon: Forested cinder cone of MOUNT TABOR layered w/ 3 atmospheric tiers
    of tall Douglas firs, autumn bigleaf maples & stone reservoir parapet
  - Shallow rain-kissed street-reflection sheen mirroring warm marquee & cafe glow
  - HERO Center Landmark: 1927 Moorish Revival ART DECO CINEMA (ochre stucco,
    scalloped horseshoe upper arches, stepped tile dome, glowing vertical emerald &
    gold blade sign + cantilevered bulb-chased marquee canopy & poster vitrines!)
  - Left Streetscape: Authentic 1910s PNW Craftsman Bungalow (deep overhanging cedar
    gable, exposed rafter tails, tapered river-stone porch piers, glowing divided
    windows & sword ferns) + Dusty-mustard brick Vintage Vinyl & Guitar Shop!
  - Right Streetscape: Terracotta Tea & Book Nook (teapots, loaves, angled spines &
    Edison pendants) + Slate-blue Craftsman House w/ amber shingle gable + Corner
    Espresso Bar w/ walnut slats, pour-over window & sidewalk A-frame!
  - Moss-kissed Portland sidewalk pavers (680+ flecks!), steel bike staple rack w/
    spoked sage bike, wooden bench, rose/fern barrel planters, Douglas fir & autumn
    maples, vintage Hawthorne lamps & 96 golden-angle fallen leaves!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_mt_tabor(c: PlaceSceneCanvas) -> None:
    wl = 188.0
    c.rect("sky_haze", 0, 0, PLACE_VB_W, wl + 4, grad=lin_grad(0, 0, 0, wl + 4, "#303E68", "#FFCA9E", 0.0, 0.90))
    c.rect("sky_haze", 0, 60, PLACE_VB_W, 128, grad=lin_grad(0, 60, 0, wl, "#D87A72", "#FFDCAA", 0.0, 0.34))
    c.ellipse("sky_haze", 408, 126, 168, 118, grad=rad_grad(408, 126, 168, "#FFF6D8", "#EC8A66", 0.52, 0.0))
    for sx, sw, tilt, a0 in [(314, 48, -24, 0.08), (408, 86, 0, 0.10), (502, 48, 24, 0.08)]:
        c.poly(
            "sky_haze",
            [(sx - sw * 0.5, wl), (sx + sw * 0.5, wl), (sx + sw * 0.5 + tilt + 38, 0), (sx - sw * 0.5 + tilt - 38, 0)],
            grad=lin_grad(sx, wl, sx + tilt, 0, "#FFE4BA", "#FFE4BA", a0, 0.0),
        )
    c.cirrus_streak(196, 22, 200, 3.2, "#FFE6CC", 0.30)
    c.cirrus_streak(734, 20, 202, 3.4, "#F6C8D4", 0.28)
    c.cumulus_bank(312, 42, 164, 15, "#6A6496", "#D08892", "#FFE0B6", a=0.38, seed=13)
    c.cumulus_bank(748, 38, 168, 15, "#625E90", "#C4808E", "#FAD4B2", a=0.32, seed=29)
    mx, my = 886.0, 22.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF5D8",
        a=0.90,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    for bx, by, s in [(248, 46, 0.72), (274, 38, 0.58), (586, 44, 0.66)]:
        c.path(
            "sky_haze",
            f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.4 * s)}"
            f"Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}"
            f"Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z",
            "#3B2E46",
            a=0.68,
        )
    for i in range(30):
        sx = 22 + ((i * 217 + (i % 5) * 53 + 17) % 916)
        sy = 7 + ((i * 39 + (i // 3) * 19 + (i % 7) * 5) % 50)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.80 if i % 2 else 0.48)

    # Mount Tabor forested cinder-cone park rising behind Hawthorne Blvd!
    c.path("far_horizon", "M160,192Q380,98,580,126Q740,116,960,180L960,232L160,232Z", "#3B5652", a=0.88)
    c.path("far_horizon", "M220,204Q420,124,620,152Q780,138,960,192L960,232L220,232Z", "#2D4640", a=0.92)
    # Historic Mount Tabor Reservoir stone parapet peeking through trees
    c.rect("far_horizon", 422, 134, 42, 6.2, "#C8BEB0", a=0.72)
    for fi in range(36):
        fx = 250 + fi * 18.0
        fh = 14 + (fi * 13) % 16
        fy = 152 + ((fi * 7) % 14)
        c.poly("far_horizon", [(fx - 5.5, fy), (fx, fy - fh), (fx + 5.5, fy)], "#243E38" if fi % 2 else "#325246", a=0.90)


def _draw_bagdad_theater(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Subtle rain-slick reflection wash along the boulevard base (mid_water)
    c.rect("mid_water", 0, 224, PLACE_VB_W, 8.0, "#343642", a=0.55)
    for rx_w in (340, 404, 466):
        c.wave_glint("lit_night", rx_w, 229, 34, 2.0, "#FFE08C", 0.34)

    # HERO CENTER: 1927 Moorish Revival ART DECO CINEMA ("Hawthorne Theater", x=306..506)!
    tx, tw = 306.0, 200.0
    tmid = tx + tw * 0.5
    c.rect("mid_landmark", tx, 94, tw, gy - 94, grad=lin_grad(tx, 94, tx + tw, 94, "#DFB878", "#B68E54"))
    for fi in range(110):
        fx = tx + 5 + ((fi * 37 + (fi // 8) * 13) % int(tw - 10))
        fy = 102 + ((fi * 23 + (fi // 6) * 11) % 118)
        c.rect("mid_landmark", fx, fy, 4.2, 1.5, "#946C3E" if fi % 2 else "#F2D29A", a=0.25)
    # Terracotta tile hip roof eaves + Moorish stepped parapet & corner turquoise-tile dome!
    c.rect("mid_landmark", tx - 5, 88, tw + 10, 8.2, "#B8563A")
    for rx_t in range(int(tx) - 2, int(tx + tw) + 4, 12):
        c.ellipse("mid_landmark", rx_t, 96, 5.2, 2.8, "#8E3E2A")
    c.rect("mid_landmark", tx + 18, 76, tw - 36, 14, "#E8C686")
    c.rect("mid_landmark", tx + 18, 76, tw - 36, 3.0, "#2A7068")
    # Decorative Moorish octagonal turret dome right corner (cx=482)
    c.rect("mid_landmark", 464, 72, 34, 20, "#DFB878")
    c.path("mid_landmark", "M462,74Q466,52,481,48Q496,52,500,74Z", "#2E7E74")
    c.ellipse("mid_landmark", 481, 46, 2.8, 2.8, "#E8BA54")
    # Two balanced upper Moorish horseshoe arches cleanly flanking the vertical marquee (zero night bleed!)
    for ax in (338, 446):
        c.arch_win("mid_landmark", ax - 2, 108, 28, 38, "#9E4630")
        c.arch_win("mid_landmark", ax + 1.5, 112, 21, 34, "#28222C")
        c.arch_win("lit_night", ax + 3, 114, 18, 30, "#FFE096", a=0.82)
        c.rect("lit_night", ax + 11.4, 114, 1.2, 30, "#38282C", a=0.90)
        c.rect("lit_night", ax + 3, 128, 18, 1.2, "#38282C", a=0.90)
    # Iconic glowing vertical emerald-jade & crimson blade marquee sign (zero gibberish text!)
    c.rect("mid_landmark", tmid - 14, 48, 28, 104, "#1C5E56", rx=3.0)
    c.rect("mid_landmark", tmid - 11, 52, 22, 96, "#C43E34", rx=2.0)
    # Clean geometric star/film emblem inside vertical marquee
    c.ellipse("mid_landmark", tmid, 68, 6.2, 6.2, "#FFE8A8")
    c.ellipse("mid_landmark", tmid, 90, 4.6, 4.6, "#FFE8A8")
    c.ellipse("mid_landmark", tmid, 112, 4.6, 4.6, "#FFE8A8")
    c.ellipse("mid_landmark", tmid, 134, 4.6, 4.6, "#FFE8A8")
    for by_b in range(52, 148, 10):
        c.ellipse("lit_night", tmid - 12.5, by_b, 1.6, 1.6, "#FFF4BE", a=0.96)
        c.ellipse("lit_night", tmid + 12.5, by_b, 1.6, 1.6, "#FFF4BE", a=0.96)
    c.glow_halo(tmid, 98, 44, "#FFE6A0", "#42C4AE", 0.34)
    # Cantilevered Art Deco theater entrance marquee canopy + luminous chased bulbs!
    c.poly("mid_landmark", [(tx + 20, 178), (tx + tw - 20, 178), (tx + tw - 10, 160), (tx + 10, 160)], "#1C5E56")
    c.rect("mid_landmark", tx + 12, 162, tw - 24, 14, "#F8F0DC")
    c.rect("lit_night", tx + 14, 164, tw - 28, 10, "#FFF4CC", a=0.90)
    for bx_m in range(int(tx) + 18, int(tx + tw) - 16, 10):
        c.ellipse("lit_night", bx_m, 160.5, 1.5, 1.5, "#FFF6C8", a=0.96)
        c.ellipse("lit_night", bx_m, 177.5, 1.5, 1.5, "#FFF6C8", a=0.96)
    c.glow_halo(tmid, 170, 56, "#FFE8A2", "#F2A84C", 0.32)
    # Warm double-glass theater lobby doors + brass ticket booth + framed poster vitrines!
    c.rect("mid_landmark", tx + 24, 180, tw - 48, gy - 180, "#241E20")
    c.rect("lit_night", tx + 68, 182, 64, gy - 182, "#FFD884", a=0.84)
    for dx_d in (tx + 84, tmid, tx + 116):
        c.rect("mid_landmark", dx_d - 1, 182, 2.0, gy - 182, "#4E3828")
        c.rect("lit_night", dx_d - 1, 182, 2.0, gy - 182, "#38241C", a=0.90)
    c.rect("mid_landmark", tx + 68, 210, 64, 2.0, "#D8BA68")
    c.rect("lit_night", tx + 68, 210, 64, 2.0, "#D8BA68", a=0.92)
    # Flanking framed poster vitrines
    for vx, pcol in [(tx + 34, "#D65A46"), (tx + 148, "#3B7AA0")]:
        c.rect("mid_landmark", vx, 188, 18, 26, "#D8BA68")
        c.rect("mid_landmark", vx + 2, 190, 14, 22, pcol)
        c.rect("lit_night", vx + 2, 190, 14, 22, pcol, a=0.88)


def _draw_left_craftsman_and_vinyl(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Left Hero: Authentic 1910s PNW CRAFTSMAN BUNGALOW (x=8..148)
    bx, bw = 8.0, 140.0
    c.rect("mid_architecture", bx, 128, bw, gy - 128, grad=lin_grad(bx, 128, bx + bw, 128, "#6E8068", "#4F604C"))
    for sy in range(134, 224, 6):
        c.rect("mid_architecture", bx, sy, bw, 1.0, "#3D4E3A", a=0.35)
    # Deep overhanging Craftsman cedar gable w/ exposed rafter tails & triangular knee braces!
    c.poly("mid_architecture", [(bx - 6, 128), (bx + bw * 0.5, 90), (bx + bw + 6, 128)], "#4A3A2E")
    c.poly("mid_architecture", [(bx + 8, 126), (bx + bw * 0.5, 98), (bx + bw - 8, 126)], "#9C6E46")
    for rx_t in range(int(bx), int(bx + bw) + 4, 14):
        c.rect("mid_architecture", rx_t, 126, 2.6, 5.2, "#38281E")
    # Classic Craftsman dormer gable window
    c.rect("mid_architecture", bx + 54, 108, 32, 14, "#2C303A")
    c.rect("lit_night", bx + 56, 110, 28, 10, "#FFE096", a=0.84)
    c.rect("lit_night", bx + 69.2, 108, 1.6, 14, "#382C2E", a=0.90)
    # Tapered river-stone & clinker-brick porch piers supporting cream beams!
    c.rect("mid_architecture", bx - 2, 168, bw + 4, 6.4, "#F2ECE0")
    c.poly("mid_architecture", [(bx - 6, 168), (bx + bw + 6, 168), (bx + bw - 2, 158), (bx + 2, 158)], "#4A3A2E")
    for px_p in (bx + 12, bx + 58, bx + 114):
        c.rect("mid_architecture", px_p + 2, 174, 5.6, 24, "#F4EEE2")
        c.poly("mid_architecture", [(px_p - 2, gy), (px_p + 12, gy), (px_p + 9, 198), (px_p + 1, 198)], "#7E746C")
        for si in range(6):
            c.ellipse("mid_architecture", px_p + 4.5, 202 + si * 4.8, 3.6, 2.0, "#9E948A" if si % 2 else "#5E5650")
    # Warm divided-light Craftsman windows & front door
    c.rect("mid_architecture", bx + 24, 138, 28, 22, "#2A2E3A")
    c.rect("lit_night", bx + 25.5, 139.5, 25, 19, "#FFDC8E", a=0.82)
    c.rect("lit_night", bx + 37.2, 138, 1.6, 22, "#34282E", a=0.90)
    c.rect("mid_architecture", bx + 84, 138, 28, 22, "#2A2E3A")
    c.rect("lit_night", bx + 85.5, 139.5, 25, 19, "#FFDC8E", a=0.82)
    c.rect("lit_night", bx + 97.2, 138, 1.6, 22, "#34282E", a=0.90)
    c.rect("mid_architecture", bx + 78, 184, 24, 48, "#6E3A2A")
    c.rect("lit_night", bx + 82, 189, 16, 16, "#FFE296", a=0.90)
    # Lush Pacific Northwest sword ferns bordering Craftsman porch!
    for fx_s in (bx + 32, bx + 48, bx + 132):
        c.ellipse("near_street", fx_s, gy - 4, 8.2, 4.6, "#38683C")
        c.ellipse("near_street", fx_s - 2, gy - 6.5, 5.0, 2.8, "#548E4E")

    # Dusty-mustard brick VINTAGE VINYL & GUITAR SHOP (x=154..290)
    vx, vw = 154.0, 136.0
    c.rect("mid_architecture", vx, 114, vw, gy - 114, grad=lin_grad(vx, 114, vx + vw, 114, "#C8984C", "#9E7234"))
    for bi in range(96):
        px = vx + 4 + ((bi * 31 + (bi // 7) * 13) % int(vw - 10))
        py = 122 + ((bi * 19 + (bi // 6) * 11) % 102)
        c.rect("mid_architecture", px, py, 4.8, 2.0, "#DEAF62" if bi % 3 == 0 else "#785224", a=0.28)
    c.cornice_dentils("mid_architecture", vx, 108, vw, 7.6, "#2E5858", "#4D8282", "#1C3838")
    for wx in (vx + 18, vx + 62, vx + 102):
        c.rect("mid_architecture", wx, 126, 22, 28, "#2A2E3A")
        c.rect("lit_night", wx + 1.5, 127.5, 19, 25, "#FFDE90", a=0.80)
        c.rect("lit_night", wx + 10.2, 126, 1.6, 28, "#34282E", a=0.90)
        c.rect("lit_night", wx, 139, 22, 1.6, "#34282E", a=0.90)
    # Recessed glowing window w/ colorful LP vinyl record sleeves & hanging guitar silhouette!
    c.rect("mid_architecture", vx + 8, 178, vw - 16, gy - 178, "#241E1C")
    c.rect("lit_night", vx + 10, 180, vw - 20, gy - 202, "#FFD27A", a=0.78)
    for si, col in enumerate(["#D64A3E", "#38789C", "#E8BA48", "#508A64", "#98528C"]):
        sx_r = vx + 16 + si * 16
        c.rect("mid_architecture", sx_r, 196, 12, 12, col)
        c.ellipse("mid_architecture", sx_r + 6, 202, 3.8, 3.8, "#1E1C20")
        c.rect("lit_night", sx_r, 196, 12, 12, col, a=0.88)
        c.ellipse("lit_night", sx_r + 6, 202, 3.6, 3.6, "#1E1C20", a=0.92)
    # Vintage honey-cedar acoustic guitar hanging beside the LP vinyl sleeves!
    gx_g = vx + 106
    c.rect("mid_architecture", gx_g - 1.0, 187, 2.0, 13, "#38241C")
    c.ellipse("mid_architecture", gx_g, 200, 4.2, 3.8, "#D48C46")
    c.ellipse("mid_architecture", gx_g, 205.5, 5.6, 4.8, "#C67A36")
    c.ellipse("mid_architecture", gx_g, 202.5, 1.6, 1.6, "#2A1E1A")
    c.ellipse("lit_night", gx_g, 205.5, 5.6, 4.8, "#B86E2C", a=0.88)
    c.ellipse("lit_night", gx_g, 202.5, 1.6, 1.6, "#2A1E1A", a=0.92)
    c.rect("mid_architecture", vx + 10, 211, vw - 20, gy - 211, "#5C3A26")
    c.rect("lit_night", vx + 10, 211, vw - 20, gy - 211, "#44281C", a=0.90)
    for lp_x in (vx + 38, vx + 92):
        c.rect("mid_architecture", lp_x - 0.6, 180, 1.2, 8.5, "#2A2220")
        c.rect("lit_night", lp_x - 0.6, 180, 1.2, 8.5, "#36261E", a=0.90)
        c.ellipse("lit_night", lp_x, 189.5, 3.2, 3.2, "#FFF4C4", a=0.95)
        c.glow_halo(lp_x, 189.5, 11, "#FFE498", "#E89646", 0.34)
    c.scalloped_awning("mid_architecture", vx + 2, 165, vw - 4, 15, 9, "#2E6A68", "#F4ECE0", "#182828")


def _draw_right_tea_craftsman_and_cafe(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Terracotta Tea, Bakery & Book Nook (x=520..666)
    tx, tw = 520.0, 146.0
    c.rect("mid_architecture", tx, 112, tw, gy - 112, grad=lin_grad(tx, 112, tx + tw, 112, "#C26A58", "#94483C"))
    for bi in range(96):
        px = tx + 4 + ((bi * 31 + (bi // 7) * 13) % int(tw - 10))
        py = 120 + ((bi * 19 + (bi // 6) * 11) % 104)
        c.rect("mid_architecture", px, py, 4.8, 2.0, "#D88270" if bi % 3 == 0 else "#702E24", a=0.28)
    c.cornice_dentils("mid_architecture", tx, 106, tw, 7.6, "#E6DCCA", "#F6EFE4", "#4E241E")
    for wx in (tx + 18, tx + 64, tx + 108):
        c.arch_win("mid_architecture", wx, 126, 22, 28, "#2A2E3A")
        c.arch_win("lit_night", wx + 1.5, 127.5, 19, 25, "#FFDE92", a=0.80)
        c.rect("lit_night", wx + 10.2, 127.5, 1.4, 25, "#34282E", a=0.90)
    c.rect("mid_architecture", tx + 8, 178, tw - 16, gy - 178, "#261E1C")
    c.rect("lit_night", tx + 10, 180, tw - 20, gy - 202, "#FFD27A", a=0.76)
    for ti, col in enumerate(["#E8BA48", "#3B7AA0", "#C84638", "#4E8654"]):
        px_t = tx + 22 + ti * 26
        c.ellipse("mid_architecture", px_t, 206, 6.2, 4.8, col)
        c.beam("mid_architecture", px_t + 5, 206, px_t + 9.5, 202.5, 1.6, col)
        c.ellipse("lit_night", px_t, 206, 6.2, 4.8, col, a=0.88)
        c.beam("lit_night", px_t + 5, 206, px_t + 9.5, 202.5, 1.6, col, a=0.88)
        c.ellipse("mid_architecture", px_t, 201, 3.0, 1.8, "#F6F0E4")
        c.ellipse("lit_night", px_t, 201, 3.0, 1.8, "#F6F0E4", a=0.88)
    c.rect("mid_architecture", tx + 10, 210.2, tw - 20, 2.0, "#8E6440")
    c.rect("lit_night", tx + 10, 210.2, tw - 20, 2.0, "#7C5230", a=0.90)
    c.rect("mid_architecture", tx + 10, 211, tw - 20, gy - 211, "#5C3A26")
    c.rect("lit_night", tx + 10, 211, tw - 20, gy - 211, "#44281C", a=0.90)
    for lp_x in (tx + 38, tx + 98):
        c.rect("mid_architecture", lp_x - 0.6, 180, 1.2, 8.5, "#2A2220")
        c.rect("lit_night", lp_x - 0.6, 180, 1.2, 8.5, "#36261E", a=0.90)
        c.ellipse("lit_night", lp_x, 189.5, 3.2, 3.2, "#FFF4C4", a=0.95)
        c.glow_halo(lp_x, 189.5, 11, "#FFE498", "#E89646", 0.34)
    c.scalloped_awning("mid_architecture", tx + 2, 165, tw - 4, 15, 10, "#6E3048", "#F4ECE0", "#221218")

    # Slate-blue Craftsman Bungalow #2 w/ amber shingle upper gable (x=672..814)
    cx0, cw0 = 672.0, 142.0
    c.rect("mid_architecture", cx0, 128, cw0, gy - 128, grad=lin_grad(cx0, 128, cx0 + cw0, 128, "#58728A", "#3E5468"))
    for sy in range(134, 224, 6):
        c.rect("mid_architecture", cx0, sy, cw0, 1.0, "#2E4052", a=0.35)
    c.poly("mid_architecture", [(cx0 - 6, 128), (cx0 + cw0 * 0.5, 92), (cx0 + cw0 + 6, 128)], "#3C322A")
    c.poly("mid_architecture", [(cx0 + 8, 126), (cx0 + cw0 * 0.5, 100), (cx0 + cw0 - 8, 126)], "#C88E46")
    c.rect("mid_architecture", cx0 + 18, 86, 10, 24, "#8A4A38")
    c.rect("mid_architecture", cx0 - 2, 168, cw0 + 4, 6.4, "#F2ECE0")
    for px_p in (cx0 + 14, cx0 + 62, cx0 + 114):
        c.rect("mid_architecture", px_p + 2, 174, 5.6, 24, "#F4EEE2")
        c.poly("mid_architecture", [(px_p - 2, gy), (px_p + 12, gy), (px_p + 9, 198), (px_p + 1, 198)], "#7E746C")
        for si in range(6):
            c.ellipse("mid_architecture", px_p + 4.5, 202 + si * 4.8, 3.6, 2.0, "#9E948A" if si % 2 else "#5E5650")
    for wx in (cx0 + 26, cx0 + 86):
        c.rect("mid_architecture", wx, 138, 28, 22, "#2A2E3A")
        c.rect("lit_night", wx + 1.5, 139.5, 25, 19, "#FFDC8E", a=0.82)
        c.rect("lit_night", wx + 13.2, 138, 1.6, 22, "#34282E", a=0.90)
    c.rect("mid_architecture", cx0 + 78, 184, 24, 48, "#2F4E42")
    c.rect("lit_night", cx0 + 82, 189, 16, 16, "#FFE296", a=0.90)

    # Corner Neighborhood Espresso Bar w/ walnut slats & sidewalk A-frame! (x=820..954)
    ex, ew = 820.0, 134.0
    c.rect("mid_architecture", ex, 118, ew, gy - 118, grad=lin_grad(ex, 118, ex + ew, 118, "#EFE4D2", "#C8BA9E"))
    c.rect("mid_architecture", ex, 164, ew, 14, "#6E462C")
    for sx in range(int(ex) + 6, int(ex + ew) - 4, 8):
        c.rect("mid_architecture", sx, 164, 2.0, 14, "#4A2E1A", a=0.62)
    c.cornice_dentils("mid_architecture", ex, 112, ew, 7.2, "#3C3028", "#685648", "#241E1C")
    for wx in (ex + 18, ex + 72):
        c.rect("mid_architecture", wx, 128, 32, 26, "#2A2E3A")
        c.rect("lit_night", wx + 1.5, 129.5, 29, 23, "#FFDE90", a=0.80)
        c.rect("lit_night", wx + 15.2, 128, 1.6, 26, "#34282E", a=0.90)
    c.rect("mid_architecture", ex + 8, 180, ew - 16, gy - 180, "#241E1C")
    c.rect("lit_night", ex + 10, 182, ew - 44, gy - 204, "#FFD47E", a=0.80)
    # Gleaming brass espresso machine, stacked ceramic cups, mullion & café entrance door!
    c.rect("mid_architecture", ex + 18, 198, 24, 13, "#B86E3E", rx=1.2)
    c.rect("lit_night", ex + 18, 198, 24, 13, "#9A562E", a=0.88)
    c.rect("mid_architecture", ex + 22, 193, 16, 5, "#EAE4DC")
    for ci_e in range(3):
        c.rect("mid_architecture", ex + 52 + ci_e * 8, 204, 5.2, 6.2, "#F6F0E4", rx=0.8)
        c.rect("lit_night", ex + 52 + ci_e * 8, 204, 5.2, 6.2, "#F6F0E4", a=0.88)
    c.rect("mid_architecture", ex + 10, 211, ew - 44, gy - 211, "#5C3A26")
    c.rect("lit_night", ex + 10, 211, ew - 44, gy - 211, "#44281C", a=0.90)
    c.rect("mid_architecture", ex + 48, 182, 2.0, 29, "#42342C")
    c.rect("lit_night", ex + 48, 182, 2.0, 29, "#2E241E", a=0.90)
    c.rect("mid_architecture", ex + 92, 182, 26, gy - 182, "#2E5848")
    c.rect("lit_night", ex + 96, 188, 18, 22, "#FFE296", a=0.90)
    c.rect("lit_night", ex + 104.2, 182, 1.6, 48, "#1E3C32", a=0.92)
    for lp_x in (ex + 30, ex + 68):
        c.rect("mid_architecture", lp_x - 0.6, 182, 1.2, 8.0, "#2A2220")
        c.rect("lit_night", lp_x - 0.6, 182, 1.2, 8.0, "#36261E", a=0.90)
        c.ellipse("lit_night", lp_x, 191, 3.2, 3.2, "#FFF4C4", a=0.95)
        c.glow_halo(lp_x, 191, 11, "#FFE498", "#E89646", 0.34)
    # Charming sidewalk A-frame chalkboard easel shifted cleanly clear of character!
    c.poly("ground_surface", [(ex + 54, gy + 16), (ex + 68, gy + 16), (ex + 65, gy + 1), (ex + 57, gy + 1)], "#2A282E")
    c.rect("ground_surface", ex + 57.5, gy + 5.5, 7.0, 5.2, "#F6F0E4", rx=1.0)
    c.rect("ground_surface", ex + 59.0, gy + 11.2, 4.0, 1.2, "#F6F0E4")


def _draw_sidewalk_and_props(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Moss-kissed SE Portland concrete & basalt sidewalk pavers (680 flecks!)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#BCB8AE", "#80807A"))
    for jx in range(42, int(PLACE_VB_W), 70):
        c.poly("ground_surface", [(jx, gy), (jx + 3, gy), (jx - 18, 320), (jx - 21, 320)], "#64625E", a=0.34)
    for jy in (gy + 18, gy + 42, gy + 66):
        c.rect("ground_surface", 0, jy, PLACE_VB_W, 1.2, "#6A6862", a=0.28)
    for i in range(680):
        fx = 4 + ((i * 61 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 19) * 13) % 82)
        col = "#F4EEE2" if i % 3 else "#585A56" if i % 2 else "#788C64"
        c.rect("ground_surface", fx, fy, 1.8 if i % 4 else 2.8, 1.0, col, a=0.30 if i % 2 else 0.22)

    # Green Portland steel bike staple rack + spoked sage commuter bike + wooden bench!
    for rx_b in (264, 286):
        c.rect("ground_surface", rx_b, gy + 3, 2.2, 16, "#2E5846")
        c.rect("ground_surface", rx_b, gy + 3, 12, 2.2, "#2E5846")
        c.rect("ground_surface", rx_b + 10, gy + 3, 2.2, 16, "#2E5846")
    cx, cy = 278.0, gy + 14
    for wx in (cx - 13, cx + 13):
        c.ellipse("ground_surface", wx, cy, 8.8, 8.8, "#2A3036")
        c.ellipse("ground_surface", wx, cy, 7.2, 7.2, "#BCB8AE")
        for si in range(8):
            ang = si * math.pi / 4.0
            c.beam("ground_surface", wx, cy, wx + math.cos(ang) * 7.0, cy + math.sin(ang) * 7.0, 0.7, "#7C807E", a=0.72)
    c.beam("ground_surface", cx - 13, cy, cx - 2, cy - 10, 1.8, "#5A8E78")
    c.beam("ground_surface", cx - 2, cy - 10, cx + 10, cy - 12, 1.8, "#5A8E78")
    c.beam("ground_surface", cx + 13, cy, cx + 9, cy - 17, 1.8, "#5A8E78")
    c.rect("ground_surface", cx + 11, cy - 17, 7.5, 6.0, "#D6A868", rx=1.2)

    for bx in (546,):
        c.ellipse("ground_surface", bx + 26, gy + 24, 28, 3.2, "#54524C", a=0.28)
        c.rect("ground_surface", bx, gy + 8, 52, 3.0, "#7C5032")
        c.rect("ground_surface", bx, gy + 13, 52, 3.0, "#9A6640")
        c.rect("ground_surface", bx - 1, gy + 18, 54, 3.2, "#684228")
        c.rect("ground_surface", bx + 5, gy + 7, 2.6, 17, "#262832")
        c.rect("ground_surface", bx + 45, gy + 7, 2.6, 17, "#262832")

    # Vintage Portland rose barrels & Hawthorne streetlamps strictly in open seams!
    for px_o in (152, 514, 670):
        c.poly("ground_surface", [(px_o - 7.5, gy + 1), (px_o + 7.5, gy + 1), (px_o + 6, gy + 12), (px_o - 6, gy + 12)], "#7C5234")
        c.ellipse("ground_surface", px_o, gy - 4.5, 9.0, 5.6, "#3B663E")
        for bi in range(4):
            c.ellipse("ground_surface", px_o - 5 + bi * 3.3, gy - 6.8 + (bi % 2) * 1.4, 2.6, 2.4, "#D6384E" if bi % 2 == 0 else "#F494A6")

    for lx in (152, 298, 514, 668, 818):
        c.rect("near_street", lx - 1.8, 162, 3.6, gy - 160, "#243A32")
        c.rect("near_street", lx - 5.2, 160, 10.4, 2.2, "#243A32")
        c.ellipse("near_street", lx, 155, 4.0, 4.4, "#FFF4CE")
        c.ellipse("lit_night", lx, 155, 4.6, 5.0, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 155, 15, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 7, 160), (lx + 7, 160), (lx + 32, gy + 26), (lx - 32, gy + 26)], "#FFD888", a=0.14)

    # Framing Douglas fir & fiery autumn bigleaf maples strictly in facade seams!
    c.botanical_tree(152, gy + 2, 100, 20, 16, "#5C3C2A", "#B26438", "#DE9244", "#F4BA58", "#44342E", "#6E5448", seed=23, bounce_glow=True)
    c.botanical_tree(668, gy + 2, 98, 20, 16, "#642824", "#B63A32", "#DE663E", "#F49E52", "#44342E", "#6E5248", seed=43, bounce_glow=True)
    for li in range(96):
        ang = li * 2.39996
        base = 152 if li < 48 else 668
        c.ellipse(
            "ground_surface",
            base + math.cos(ang) * (10 + (li % 11) * 4.8),
            gy + 16 + math.sin(ang) * 10.0,
            2.2,
            1.3,
            "#C43A32" if li % 3 == 0 else "#DC8236" if li % 3 == 1 else "#E6B44C",
            a=0.82,
        )


def build_hawthorne() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/portland/hawthorne",
        "Hawthorne",
        "Art Deco Cinema · Craftsman Bungalows · Vinyl Shop · Mount Tabor",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_mt_tabor(c)
    _draw_bagdad_theater(c)
    _draw_left_craftsman_and_vinyl(c)
    _draw_right_tea_craftsman_and_cafe(c)
    _draw_sidewalk_and_props(c)
    return c.to_scene_dict()
