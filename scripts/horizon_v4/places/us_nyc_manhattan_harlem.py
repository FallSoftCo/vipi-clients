"""#052 Harlem, Manhattan, New York City, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x 125th Street Apollo Theater & Strivers' Row plate (shard-02!):
  - Luminous honey-amber-plum Harlem sunset w/ sun shafts sweeping behind the
    Apollo marquee, cirrus wisps, layered cumulus banks, crescent moon,
    dispersed Blue Hour stars & soaring doves
  - Hero 125th Street APOLLO THEATER (x=312..648): cream-and-terracotta
    Beaux-Arts pilasters, grand arched cornice, sweeping stepped crimson-gold
    marquee canopy w/ chased luminous marquee bulbs, glowing cream reader
    board, towering vertical neon blade sign, backlit lobby & velvet stanchions
  - Flanking stately Harlem architecture (fire escape crisp day & night!):
    - Left (x=0..268): Sandstone & sienna Harlem brownstones w/ carved lintels,
      iron-railed stoops, fanlight doors, drapery-edged parlor windows & a
      deep-indigo corner Jazz Lounge w/ hanging pendants & subtle brass horn motif
    - Right (x=692..960): Red-brick Soul-Food Bakery & Bookstore w/ scalloped
      burgundy/sage awnings, pies on ceramic trays, angled colored book spines,
      copper downspout, rooftop cedar water tower & day/night fire escape
  - Broad 125th Street granite sidewalk & wet-asphalt avenue (640 flecks!),
    crimson marquee puddle reflections, green-globe subway stair kiosk w/ cream
    header bar, red hydrant, blue mailbox, slatted bench, spoked bike, corner
    lamps in open piers & flanking autumn plane trees clear of windows!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_backdrop(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, gy + 4, grad=lin_grad(0, 0, 0, gy + 4, "#463B74", "#FFCE98", 0.0, 0.88))
    c.rect("sky_haze", 0, 68, PLACE_VB_W, 122, grad=lin_grad(0, 68, 0, 190, "#DE7A68", "#FFD898", 0.0, 0.36))
    c.ellipse("sky_haze", 480, 146, 138, 114, grad=rad_grad(480, 146, 138, "#FFF4CE", "#EC865C", 0.56, 0.0))
    for sx, sw, tilt, a0 in [(404, 46, -24, 0.13), (480, 74, 14, 0.14), (602, 50, 38, 0.10)]:
        c.poly("sky_haze", [(sx - sw * 0.5, gy), (sx + sw * 0.5, gy), (sx + sw * 0.5 + tilt + 34, 0), (sx - sw * 0.5 + tilt, 0)], "#FFE4BE", a=a0)
    c.cirrus_streak(214, 22, 206, 3.4, "#FFE6CA", 0.30)
    c.cirrus_streak(696, 20, 212, 3.6, "#F8C6D0", 0.28)
    c.cumulus_bank(338, 44, 178, 17, "#766698", "#D4868E", "#FFE0B6", a=0.38, seed=17)
    c.cumulus_bank(748, 42, 168, 16, "#6C5E90", "#C87C88", "#FCD6B4", a=0.32, seed=29)
    mx, my = 876.0, 24.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF5D8", a=0.90)
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    for bx, by, s in [(242, 48, 0.78), (266, 40, 0.62), (618, 44, 0.70)]:
        c.path("sky_haze", f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.4 * s)}Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z", "#423048", a=0.66)
    for i in range(30):
        sx = 28 + ((i * 223 + (i % 5) * 61 + 17) % 904)
        sy = 8 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 54)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.45, 1.0 if i % 3 else 1.45, "#FFF7DE", a=0.78 if i % 2 else 0.48)
    # Distant Harlem pre-war brick walkups peeking inside narrow open side gaps
    for tx, ty, tw, col in [(268, 122, 46, "#7A5662"), (648, 118, 46, "#6C5266")]:
        c.rect("far_horizon", tx, ty, tw, gy - ty, col, a=0.86)
        for wy in range(ty + 10, int(gy) - 24, 16):
            for wx in range(tx + 8, tx + tw - 10, 16):
                c.rect("far_horizon", wx, wy, 7.0, 9.0, "#342A36", a=0.74)
                c.rect("lit_night", wx + 1, wy + 1, 5.0, 7.0, "#FFD888", a=0.72)


def _draw_apollo_theater(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    ax, aw, top = 314.0, 332.0, 86.0
    cx = ax + aw * 0.5
    # Cream-limestone & warm-terracotta Beaux-Arts Apollo Theater facade
    c.rect("mid_landmark", ax, top, aw, gy - top, grad=lin_grad(ax, top, ax + aw, top, "#ECE0CC", "#C4B29A"))
    for si in range(140):
        sx = ax + 6 + ((si * 37 + (si // 11) * 13) % 320)
        sy = top + 10 + ((si * 17 + (si // 9) * 7) % 86)
        c.rect("mid_landmark", sx, sy, 6.2, 2.2, "#FFFBF2" if si % 3 else "#A89680", a=0.40)
    # Classical pedimented parapet cornice w/ terracotta frieze band & dentils
    c.rect("mid_landmark", ax - 4, top - 6, aw + 8, 9.0, "#B84C3C")
    c.rect("mid_landmark", ax - 6, top - 11, aw + 12, 5.5, "#EFE6D8")
    for dx in range(int(ax) + 8, int(ax + aw) - 6, 12):
        c.rect("mid_landmark", dx, top + 3.0, 4.0, 2.8, "#DFD2BE")
    # Fluted pilasters framing tall arched second-floor theater lobby windows
    for px in (ax + 14, ax + 82, ax + 240, ax + 308):
        c.rect("mid_landmark", px, top + 6, 10, gy - top - 6, "#F4ECE0")
        c.rect("mid_landmark", px + 6.5, top + 6, 3.5, gy - top - 6, "#C4B6A4")
    for wx in (ax + 108, ax + 150, ax + 192):
        c.arch_win("mid_landmark", wx, 108, 30, 42, "#323644")
        c.arch_win("lit_night", wx + 2, 112, 26, 36, "#FFD684", a=0.82)
        c.rect("mid_landmark", wx + 14.2, 114, 1.6, 36, "#EFE4D0")
        c.rect("lit_night", wx + 14.2, 114, 1.6, 36, "#4A362C", a=0.68)
    # Towering vertical crimson-and-gold APOLLO blade sign rising past the cornice!
    bx = cx - 94.0
    c.rect("mid_landmark", bx - 10, 24, 20, 126, "#A6282E", rx=3.0)
    c.rect("mid_landmark", bx - 7.5, 28, 15, 118, "#C83838", rx=2.0)
    c.rect("mid_landmark", bx - 12, 22, 24, 3.8, "#E8BA54")
    c.glow_halo(bx, 86, 46, "#FF8A68", "#E84840", 0.24)
    for bi in range(11):
        by = 32 + bi * 10.2
        c.ellipse("mid_landmark", bx, by, 3.6, 2.2, "#FFF2C8")
        c.ellipse("lit_night", bx, by, 4.2, 2.6, "#FFF2A8", a=0.94)
    # Iconic sweeping crimson-and-gold marquee canopy bristling w/ chased bulbs!
    c.poly("mid_landmark", [(ax + 24, 154), (ax + aw - 24, 154), (ax + aw - 8, 182), (ax + 8, 182)], "#9E262E")
    c.rect("mid_landmark", ax + 16, 160, aw - 32, 16, "#FAF0D8")
    c.rect("lit_night", ax + 16, 160, aw - 32, 16, "#FFEAA8", a=0.88)
    # Subtle abstract letter-bar silhouette lines on backlit marquee reader board
    for rx_m, rw_m in [(ax + 42, 46), (ax + 106, 118), (ax + 240, 48)]:
        c.rect("mid_landmark", rx_m, 164.5, rw_m, 2.8, "#382428", a=0.82)
        c.rect("mid_landmark", rx_m + 6, 170.0, rw_m - 12, 2.4, "#8E282E", a=0.78)
        c.rect("lit_night", rx_m, 164.5, rw_m, 2.8, "#2C1C20", a=0.84)
        c.rect("lit_night", rx_m + 6, 170.0, rw_m - 12, 2.4, "#7E1E24", a=0.82)
    for mbx in range(int(ax) + 18, int(ax + aw) - 16, 14):
        c.ellipse("mid_landmark", mbx, 156, 2.0, 2.0, "#FFF6C8")
        c.ellipse("lit_night", mbx, 156, 2.4, 2.4, "#FFEAA0", a=0.96)
        c.ellipse("mid_landmark", mbx, 180, 2.0, 2.0, "#FFF6C8")
        c.ellipse("lit_night", mbx, 180, 2.4, 2.4, "#FFEAA0", a=0.96)
    c.glow_halo(cx, 170, 58, "#FFD888", "#E86848", 0.24)
    # Warm backlit theater lobby glass doors + Playbill vitrines + brass stanchions
    c.rect("mid_landmark", ax + 44, 184, aw - 88, gy - 184, "#2A1E20")
    c.rect("lit_night", ax + 48, 188, aw - 96, gy - 190, "#FFCE7C", a=0.84)
    for vx, vcol in [(ax + 54, "#B83A36"), (ax + 258, "#2C5E6A")]:
        c.rect("mid_landmark", vx, 192, 18, 28, "#D8AA52")
        c.rect("mid_landmark", vx + 2, 194, 14, 24, vcol)
        c.rect("lit_night", vx + 2, 194, 14, 24, "#FFE6A0", a=0.64)
        c.rect("lit_night", vx + 4, 198, 10, 12, vcol, a=0.72)
    for dx in (ax + 96, ax + 148, ax + 200, ax + 240):
        c.rect("mid_landmark", dx, 186, 3.0, gy - 186, "#5C3A2C")
        c.rect("lit_night", dx, 186, 3.0, gy - 186, "#462A20", a=0.82)
        if dx < ax + 230:
            c.rect("mid_landmark", dx + 10, gy - 20, 32, 2.2, "#E4B85A")
            c.rect("lit_night", dx + 10, gy - 20, 32, 2.2, "#D6A248", a=0.86)
    for sx_s in (ax + 114, ax + 218):
        c.rect("ground_surface", sx_s - 1.2, gy - 10, 2.4, 12, "#D8AA52")
        c.ellipse("ground_surface", sx_s, gy - 11, 2.2, 2.2, "#F2CA68")
    c.cable_quad("ground_surface", ax + 114, gy - 8, cx, gy - 3, ax + 218, gy - 8, 1.4, "#9E262E", steps=8)


def _draw_flanking_harlem_blocks(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Left Strivers' Row sandstone brownstones & corner Jazz Lounge (x=0..264)
    c.rect("mid_architecture", 0, 100, 134, gy - 100, grad=lin_grad(0, 100, 134, 100, "#C29268", "#986E4A"))
    c.rect("mid_architecture", 134, 106, 130, gy - 106, grad=lin_grad(134, 106, 264, 106, "#885244", "#663A32"))
    c.rect("mid_architecture", 0, 94, 136, 7.0, "#463228")
    c.rect("mid_architecture", 132, 100, 134, 7.0, "#382624")
    for bi in range(140):
        bx = 4 + ((bi * 37 + (bi // 11) * 13) % 252)
        by = 110 + ((bi * 17) % 62)
        c.rect("mid_architecture", bx, by, 6.4, 2.2, "#DEB286" if bx < 134 else "#A86E5C", a=0.40)
    for wx, wy in [(26, 120), (78, 120), (154, 124), (206, 124)]:
        c.rect("mid_architecture", wx - 2, wy - 2, 30, 32, "#EFE2CA")
        c.rect("mid_architecture", wx, wy, 26, 28, "#2E3442")
        c.rect("lit_night", wx + 1, wy + 1, 24, 26, "#FFC978", a=0.78)
        c.rect("lit_night", wx + 1, wy + 1, 5, 26, "#945A42", a=0.44)
        c.rect("lit_night", wx + 20, wy + 1, 5, 26, "#945A42", a=0.44)
        c.rect("mid_architecture", wx + 12.2, wy, 1.6, 28, "#EFE2CA")
        c.rect("mid_architecture", wx, wy + 13.5, 26, 1.4, "#EFE2CA")
        c.rect("lit_night", wx + 12.2, wy, 1.6, 28, "#3E2C24", a=0.68)
        c.rect("lit_night", wx, wy + 13.5, 26, 1.4, "#3E2C24", a=0.64)
    # Brownstone stoop steps + handrails + fanlight (left) & indigo Jazz Lounge w/ brass horn (right)
    c.arch_win("mid_architecture", 48, 180, 38, gy - 180, "#3A2622")
    c.arch_win("lit_night", 56, 186, 22, 10, "#FFD888", a=0.80)
    for si in range(3):
        c.rect("mid_architecture", 42 - si * 3, gy - 12 + si * 4, 50 + si * 6, 4.0, "#A68E76" if si % 2 else "#C6B098")
    c.beam("mid_architecture", 42, gy - 16, 36, gy, 1.8, "#2A282C")
    c.beam("mid_architecture", 92, gy - 16, 98, gy, 1.8, "#2A282C")
    c.rect("mid_architecture", 136, 152, 12, 22, "#24345A", rx=1.6)
    c.ellipse("mid_architecture", 142, 165, 3.0, 2.4, "#E8BA54")
    c.rect("mid_architecture", 141.5, 156, 1.8, 9.0, "#E8BA54")
    c.glow_halo(142, 163, 12, "#FFE69C", "#5678C0", 0.22)
    c.poly("mid_architecture", [(142, 178), (254, 178), (256, 190), (140, 190)], "#283A64")
    for sx in range(140, 254, 12):
        c.ellipse("mid_architecture", sx + 6, 190, 6.2, 4.0, "#F0E2BE" if (sx // 12) % 2 else "#283A64")
    c.rect("mid_architecture", 146, 192, 104, gy - 192, "#242228")
    c.rect("lit_night", 148, 194, 100, gy - 196, "#FFD488", a=0.82)
    for px in (168, 198, 228):
        c.rect("mid_architecture", px - 0.5, 193, 1.0, 11, "#463022")
        c.ellipse("mid_architecture", px, 205, 2.8, 2.0, "#FFF2BA")
        c.rect("lit_night", px - 0.5, 194, 1.0, 10, "#463022", a=0.72)
        c.ellipse("lit_night", px, 205, 2.8, 2.0, "#FFF2BA", a=0.92)

    # 2. Right Red-Brick Harlem Bakery & Bookstore (x=696..960) + cedar rooftop water tower!
    c.rect("mid_architecture", 696, 102, 134, gy - 102, grad=lin_grad(696, 102, 830, 102, "#A64E3E", "#7C362C"))
    c.rect("mid_architecture", 830, 108, 130, gy - 108, grad=lin_grad(830, 108, 960, 108, "#526E62", "#3A5248"))
    c.rect("mid_architecture", 694, 96, 138, 7.0, "#3E2C2C")
    c.rect("mid_architecture", 828, 102, 132, 7.0, "#2B3634")
    c.rect("mid_architecture", 726, 62, 22, 24, "#8A6244")
    c.poly("mid_architecture", [(723, 62), (737, 48), (751, 62)], "#523A2C")
    c.rect("mid_architecture", 726, 70, 22, 1.2, "#3E2C24")
    c.rect("mid_architecture", 729, 86, 2.0, 10, "#3E2C24")
    c.rect("mid_architecture", 743, 86, 2.0, 10, "#3E2C24")
    for bi in range(130):
        bx = 700 + ((bi * 37 + (bi // 11) * 13) % 252)
        by = 112 + ((bi * 17) % 58)
        c.rect("mid_architecture", bx, by, 6.4, 2.2, "#C46854" if bx < 830 else "#729486", a=0.42)
    for wx, wy in [(716, 120), (768, 120), (852, 126), (904, 126)]:
        c.rect("mid_architecture", wx - 2, wy - 2, 30, 32, "#EFE2CA")
        c.rect("mid_architecture", wx, wy, 26, 28, "#2E3442")
        c.rect("lit_night", wx + 1, wy + 1, 24, 26, "#FFC978", a=0.78)
        c.rect("mid_architecture", wx + 12.2, wy, 1.6, 28, "#EFE2CA")
        c.rect("mid_architecture", wx, wy + 13.5, 26, 1.4, "#EFE2CA")
        c.rect("lit_night", wx + 12.2, wy, 1.6, 28, "#3E2C24", a=0.68)
        c.rect("lit_night", wx, wy + 13.5, 26, 1.4, "#3E2C24", a=0.64)
    for layer in ("mid_architecture", "lit_night"):
        c.rect(layer, 710, 156, 104, 2.4, "#242830")
        c.rect(layer, 710, 146, 104, 1.4, "#242830")
        for rx in range(716, 810, 10):
            c.rect(layer, rx, 146, 1.2, 10, "#242830")
    # Bakery burgundy awning + pies on ceramic stands
    c.poly("mid_architecture", [(706, 178), (818, 178), (820, 190), (704, 190)], "#7A2E38")
    for sx in range(704, 818, 12):
        c.ellipse("mid_architecture", sx + 6, 190, 6.2, 4.0, "#F6EBD8" if (sx // 12) % 2 else "#7A2E38")
    c.rect("mid_architecture", 710, 192, 104, gy - 192, "#262224")
    c.rect("lit_night", 712, 194, 100, gy - 196, "#FFD488", a=0.84)
    c.rect("mid_architecture", 712, gy - 8, 100, 8, "#6E4A36")
    c.rect("lit_night", 712, gy - 8, 100, 8, "#523626", a=0.76)
    for px in (732, 762, 792):
        c.rect("mid_architecture", px - 9, gy - 10, 18, 2.2, "#F6F0E6")
        c.ellipse("mid_architecture", px, gy - 13, 7.6, 3.6, "#DC9248")
        c.ellipse("lit_night", px, gy - 13, 7.6, 3.6, "#A6602A", a=0.58)
    # Bookstore sage awning + angled colored book spines
    c.poly("mid_architecture", [(840, 178), (948, 178), (950, 190), (838, 190)], "#2C5E48")
    for sx in range(838, 948, 12):
        c.ellipse("mid_architecture", sx + 6, 190, 6.2, 4.0, "#F6EBD8" if (sx // 12) % 2 else "#2C5E48")
    c.rect("mid_architecture", 844, 192, 100, gy - 192, "#262224")
    c.rect("lit_night", 846, 194, 96, gy - 196, "#FFCE82", a=0.80)
    for bi in range(14):
        bx = 852 + bi * 6.2
        bh = 10 + (bi % 3) * 3
        bcol = "#A64638" if bi % 4 == 0 else "#466E88" if bi % 3 == 0 else "#C89A46" if bi % 2 else "#426C50"
        c.rect("mid_architecture", bx, gy - bh - 4, 4.6, bh, bcol)
        c.rect("lit_night", bx, gy - bh - 4, 4.6, bh, bcol, a=0.68)


def _draw_street_and_props(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#CCC4B8", "#88848C"))
    c.rect("ground_surface", 0, gy + 54, PLACE_VB_W, 34, "#666470", a=0.62)
    c.rect("ground_surface", 0, gy + 52, PLACE_VB_W, 3.0, "#E4DDD2", a=0.66)
    for jx in range(44, int(PLACE_VB_W), 68):
        c.poly("ground_surface", [(jx, gy), (jx + 3, gy), (jx - 16, gy + 52), (jx - 19, gy + 52)], "#7E7872", a=0.34)
    for i in range(760):
        fx = 4 + ((i * 59 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 19) * 13) % 82)
        c.rect("ground_surface", fx, fy, 1.8 if i % 4 else 2.8, 1.0, "#F6F0E6" if i % 3 else "#5C5858", a=0.32 if i % 2 else 0.22)
    # Terracotta autumn mum urn flanking bookstore entrance + scattered golden-angle leaves
    c.poly("ground_surface", [(940, gy - 10), (956, gy - 10), (954, gy + 5), (942, gy + 5)], "#C46A52")
    c.ellipse("ground_surface", 948, gy - 15, 7.2, 5.2, "#D8823A")
    c.ellipse("ground_surface", 948, gy - 17, 3.8, 2.8, "#F2BA54")
    for li in range(36):
        ang = li * 2.39996
        base = 228 if li < 18 else 720
        c.ellipse("ground_surface", base + math.cos(ang) * (8 + (li % 8) * 5.2), gy + 24 + math.sin(ang) * 9.0, 2.2, 1.3, "#B84434" if li % 3 == 0 else "#D88E38" if li % 3 == 1 else "#E2B24E", a=0.78)
    # Warm Apollo marquee & lamp puddle reflections across 125th St. asphalt
    for rx, col in [(268, "#FFD888"), (480, "#FF8266"), (674, "#FFD888")]:
        c.wave_glint("lit_night", rx, gy + 64, 62, 2.4, col, 0.36)
    # 125th St. green-globe subway stair kiosk (x=268..308) w/ cream header bar
    kx = 268.0
    c.rect("near_street", kx, gy - 20, 40, 22, "#243E32")
    for rx in range(int(kx) + 4, int(kx) + 38, 6):
        c.rect("near_street", rx, gy - 18, 1.4, 18, "#3B624E")
    c.rect("near_street", kx + 2, gy - 32, 36, 5.2, "#22342C")
    c.rect("near_street", kx + 6, gy - 30.2, 28, 1.4, "#ECE6DA", a=0.82)
    for gx in (kx + 2, kx + 38):
        c.rect("near_street", gx - 1.5, gy - 34, 3.0, 14, "#243E32")
        c.ellipse("near_street", gx, gy - 37, 4.2, 4.2, "#58C884")
        c.ellipse("lit_night", gx, gy - 37, 4.6, 4.6, "#6EF09E", a=0.92)
        c.glow_halo(gx, gy - 37, 14, "#6CF09C", "#2A9A5A", 0.26)
    # Red hydrant (x=126), blue mailbox (x=828), bench (x=548) & spoked bike (x=186)
    c.rect("ground_surface", 122, gy - 13, 8, 15, "#C8423A", rx=1.8)
    c.ellipse("ground_surface", 126, gy - 14, 5.2, 2.4, "#E05A4C")
    c.rect("ground_surface", 824, gy - 20, 12, 22, "#2B568A", rx=2.2)
    c.ellipse("ground_surface", 830, gy - 20, 6.0, 4.2, "#386BA6")
    c.ellipse("ground_surface", 574, gy + 24, 28, 3.2, "#6E6A66", a=0.28)
    c.rect("ground_surface", 548, gy + 8, 52, 3.0, "#2F5842")
    c.rect("ground_surface", 548, gy + 13, 52, 3.0, "#3E6E52")
    c.rect("ground_surface", 547, gy + 18, 54, 3.2, "#2A4C38")
    c.rect("ground_surface", 553, gy + 7, 2.6, 17, "#2A2C36")
    c.rect("ground_surface", 593, gy + 7, 2.6, 17, "#2A2C36")
    cx, cy = 186.0, gy + 14
    for wx in (cx - 13, cx + 13):
        c.ellipse("ground_surface", wx, cy, 8.8, 8.8, "#2A3036")
        c.ellipse("ground_surface", wx, cy, 7.2, 7.2, "#CCC4B8")
        for si in range(8):
            ang = si * math.pi / 4.0
            c.beam("ground_surface", wx, cy, wx + math.cos(ang) * 7.0, cy + math.sin(ang) * 7.0, 0.7, "#8A8C96", a=0.72)
    c.beam("ground_surface", cx - 13, cy, cx - 2, cy - 10, 1.8, "#C8423A")
    c.beam("ground_surface", cx - 2, cy - 10, cx + 10, cy - 12, 1.8, "#C8423A")
    c.beam("ground_surface", cx + 13, cy, cx + 9, cy - 17, 1.8, "#C8423A")
    c.rect("ground_surface", cx + 11, cy - 17, 7.5, 6.0, "#D6A868", rx=1.2)
    # 2 vintage cast-iron lamps strictly in open alley seams (ZERO window collisions!)
    for lx in (256, 672):
        c.rect("near_street", lx - 2.0, 166, 4.0, gy - 164, "#2A2E38")
        c.ellipse("near_street", lx, 162, 4.6, 5.2, "#FFF4CE")
        c.ellipse("lit_night", lx, 162, 5.2, 5.8, "#FFEAA8", a=0.95)
        c.glow_halo(lx, 162, 22, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 6, 168), (lx + 6, 168), (lx + 34, gy + 26), (lx - 34, gy + 26)], "#FFD888", a=0.14)


def build_harlem() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/nyc/manhattan/harlem",
        "Harlem",
        "125th St. · Apollo Theater Marquee · Brownstones · Jazz Lounge",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_backdrop(c)
    _draw_apollo_theater(c)
    _draw_flanking_harlem_blocks(c)
    _draw_street_and_props(c)
    return c.to_scene_dict()
