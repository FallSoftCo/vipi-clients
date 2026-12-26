"""#049 Greenpoint, Brooklyn, New York City, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Transmitter Park Pier & St. Anthony's Spire plate (shard-02!):
  - Luminous rose-amber-lavender sunset looking west across wide East River
    straight at Midtown Manhattan: Empire State, Chrysler sunburst crown,
    One Vanderbilt glass spire, UN slab & 12+ lit towers + vertical river reflections
  - Iconic white-and-orange NYC Ferry gliding across shimmering East River w/
    glowing cabin windows & tapered foaming wake
  - Hero TRANSMITTER PARK weathered cedar wood-plank pier (x=0..464) on dark
    barnacle-flecked timber pilings, rope bollards, railing & glowing pier globes
  - Unmistakable ST. ANTHONY OF PADUA Gothic red-brick bell tower & soaring
    verdigris-copper needle spire (x=520..600) w/ lancet arches & gilded cross
  - Charming Manhattan Ave Polish-Brooklyn rowhouse strip (x=604..960):
    - Mint-sage Polish Bakery w/ burgundy awning, braided loaves/pastries & pendants
    - Terracotta Flower Shop & Café w/ outside wooden flower buckets on ground_surface
      (sunflowers, coral tulips & lavender — razor-sharp day & night!)
    - Cream-and-slate Corner Vinyl/Book Shop w/ peeking LP discs & warm pendants
  - Seamless wood-plank pier → granite-flecked sidewalk promenade (580 flecks),
    park benches, spoked mint commuter bike, red hydrant, autumn London plane
    tree clear of all windows, pier-seam lamps & golden-angle fallen leaves!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_midtown_and_river(c: PlaceSceneCanvas) -> None:
    wl, gy = 166.0, c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, wl + 4, grad=lin_grad(0, 0, 0, wl + 4, "#52508A", "#FFD4AE", 0.0, 0.88))
    c.rect("sky_haze", 0, 68, PLACE_VB_W, 98, grad=lin_grad(0, 68, 0, 166, "#E6867A", "#FFDA9E", 0.0, 0.34))
    c.ellipse("sky_haze", 242, 146, 114, 96, grad=rad_grad(242, 146, 114, "#FFF6D4", "#F4946C", 0.58, 0.0))
    for sx, sw, tilt, a0 in [(168, 44, -22, 0.14), (242, 70, 18, 0.14), (392, 52, 42, 0.10)]:
        c.poly("sky_haze", [(sx - sw * 0.5, wl), (sx + sw * 0.5, wl), (sx + sw * 0.5 + tilt + 34, 0), (sx - sw * 0.5 + tilt, 0)], "#FFE6C2", a=a0)
    c.cirrus_streak(196, 22, 212, 3.4, "#FFE8CE", 0.32)
    c.cirrus_streak(688, 24, 206, 3.6, "#F8C8D6", 0.28)
    c.cumulus_bank(338, 44, 178, 17, "#7C70A0", "#DA9096", "#FFE0B6", a=0.38, seed=17)
    c.cumulus_bank(746, 46, 168, 16, "#706896", "#CC8892", "#FCD6B4", a=0.32, seed=29)
    mx, my = 876.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF5D8", a=0.90)
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    for bx, by, s in [(184, 52, 0.78), (210, 44, 0.60), (476, 42, 0.70)]:
        c.path("sky_haze", f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.4 * s)}Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z", "#423448", a=0.66)
    for i in range(30):
        sx = 28 + ((i * 223 + (i % 5) * 61 + 17) % 904)
        sy = 8 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 56)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.45, 1.0 if i % 3 else 1.45, "#FFF7DE", a=0.78 if i % 2 else 0.48)

    # Midtown Manhattan skyline silhouettes across East River (x=0..500)
    backs = [(8, 108, 28, "#7E789C"), (40, 92, 32, "#6E7498"), (76, 104, 24, "#867DA0"), (104, 86, 30, "#70769A"), (174, 96, 26, "#827A9E"), (272, 102, 26, "#7A7698"), (302, 82, 30, "#6A7094"), (336, 98, 24, "#847C9E"), (396, 88, 28, "#72789A"), (428, 106, 28, "#7E769A"), (460, 92, 32, "#6E7496")]
    for tx, ty, tw, col in backs:
        c.rect("far_horizon", tx, ty, tw, wl - ty, col, a=0.84)
        c.rect("far_horizon", tx + tw * 0.68, ty, tw * 0.32, wl - ty, "#484A6A", a=0.44)
        for wy in range(ty + 6, int(wl) - 6, 7):
            for wx in range(tx + 3, tx + tw - 4, 6):
                if (wx * 5 + wy * 3) % 4:
                    c.rect("lit_night", wx, wy, 2.6, 2.8, "#FFE6A6" if (wx + wy) % 3 else "#F8CCA0", a=0.70)
    # HERO 1: EMPIRE STATE BUILDING (x=140..168)
    ex = 154.0
    c.rect("far_horizon", ex - 13, 98, 26, wl - 98, "#BFB6C8")
    c.rect("far_horizon", ex - 9, 76, 18, 22, "#CFC6D4")
    c.rect("far_horizon", ex - 5.5, 62, 11, 14, "#E0D6E0")
    c.rect("far_horizon", ex - 1.2, 40, 2.4, 22, "#F2EAEF")
    c.ellipse("lit_night", ex, 40, 1.8, 1.8, "#FF6470", a=0.96)
    c.rect("lit_night", ex - 4.5, 64, 9, 10, "#FFE69C", a=0.70)
    # HERO 2: CHRYSLER BUILDING terraced sunburst crown (x=218..244)
    cx = 231.0
    c.rect("far_horizon", cx - 12, 84, 24, wl - 84, "#DDD6CE")
    c.rect("far_horizon", cx + 4, 84, 8, wl - 84, "#A6A0A8", a=0.52)
    for rw, rh, ry, col in [(11, 26, 84, "#ECEEF2"), (8.5, 20, 78, "#9CA6B6"), (6.5, 16, 76, "#F0F4F8"), (4.0, 10, 71, "#8A94A6")]:
        c.path("far_horizon", f"M{cx - rw},{ry}Q{cx},{ry - rh},{cx + rw},{ry}Z", col)
    c.rect("far_horizon", cx - 1.0, 44, 2.0, 20, "#EEF2F6")
    for ay, rw in [(68, 3.2), (74, 4.8), (80, 6.2)]:
        c.ellipse("lit_night", cx, ay, rw, 1.4, "#FFEAA8", a=0.86)
    # HERO 3: ONE VANDERBILT slanted glass spire (x=366..390)
    c.poly("far_horizon", [(366, wl), (366, 74), (390, 56), (390, wl)], grad=lin_grad(366, 56, 390, wl, "#C8E0F0", "#587EA0"))
    c.rect("far_horizon", 377.4, 34, 1.8, 28, "#E8F0F8")
    c.ellipse("lit_night", 378.3, 34, 1.8, 1.8, "#FF6470", a=0.94)

    # Shimmering East River (x=0..540) w/ Midtown sunset reflections + NYC Ferry!
    c.rect("mid_water", 0, wl, 540, gy - wl, grad=lin_grad(0, wl, 0, gy, "#285E80", "#1A3E5A"))
    for i in range(12):
        c.wave_glint("mid_water", 242 + ((i * 9) % 15) - 7, wl + 3 + i * 4.4, 84 - i * 4.4, 1.8, "#FFE2B2", 0.50 - i * 0.036)
    for i in range(44):
        c.wave_glint("mid_water", 14 + ((i * 83) % 496), wl + 6 + ((i * 19) % 46), 10 + (i % 4) * 5, 1.1, "#A8D6E6", 0.24 + (i % 3) * 0.07)
    for rx in (154, 231, 378, 438):
        c.wave_glint("lit_night", rx, wl + 18, 24, 2.0, "#FFD88E", 0.40)
    # Iconic bright-orange NYC Ferry gliding cleanly across river gap!
    fx, fy = 78.0, 188.0
    c.poly("mid_water", [(fx, fy), (fx + 62, fy), (fx + 56, fy + 6), (fx + 6, fy + 6)], "#E66E34")
    c.rect("mid_water", fx + 8, fy - 7, 46, 7.2, "#F27E42", rx=1.2)
    c.rect("mid_water", fx + 16, fy - 12, 30, 5.2, "#FFF2E2", rx=1.0)
    for wx in range(int(fx) + 12, int(fx) + 50, 7):
        c.rect("lit_night", wx, fy - 5, 4.0, 2.8, "#FFE89A", a=0.90)
    c.wave_glint("mid_water", fx + 31, fy + 8, 56, 1.8, "#E8F4FA", 0.44)
    c.wave_glint("lit_night", fx + 31, fy + 14, 48, 2.2, "#FFA05C", 0.42)


def _draw_transmitter_pier_and_spire(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Transmitter Park / Greenpoint wooden pier railing & timber pilings (x=0..462)
    for px in range(18, 462, 54):
        c.rect("mid_landmark", px - 3.6, gy - 12, 7.2, 22, "#463830")
        c.rect("mid_landmark", px - 3.6, gy + 2, 7.2, 4, "#304842", a=0.72)  # barnacle/moss band
        c.rect("mid_landmark", px - 4.4, gy - 14, 8.8, 3.0, "#6E5648")
        c.rect("mid_landmark", px - 2.0, gy - 16, 4.0, 2.0, "#C49C5C")  # rope bollard cap
    c.rect("mid_landmark", 0, gy - 20, 462, 3.0, "#2A443E")
    c.rect("mid_landmark", 0, gy - 11, 462, 2.2, "#2A443E")
    for rx in range(10, 460, 14):
        c.rect("mid_landmark", rx, gy - 20, 1.4, 20, "#2A443E")

    # Iconic ST. ANTHONY OF PADUA Gothic red-brick bell tower & verdigris needle spire (x=518..602)
    tx, tw = 526.0, 68.0
    tcx = tx + tw * 0.5
    c.rect("mid_landmark", tx, 96, tw, gy - 96, grad=lin_grad(tx, 96, tx + tw, 96, "#A64E3E", "#76342A"))
    for bi in range(110):
        bx = tx + 4 + ((bi * 37 + (bi // 7) * 13) % 54)
        by = 104 + ((bi * 17 + (bi // 5) * 9) % 86)
        c.rect("mid_landmark", bx, by, 5.8, 2.2, "#C46854" if bi % 4 == 0 else "#622822" if bi % 3 == 0 else "#964638", a=0.48)
    c.rect("mid_landmark", tx - 4, 92, tw + 8, 6.0, "#E6DCD0")
    # Pointed Gothic lancet belfry arches
    for ax in (tx + 14, tx + 38):
        c.arch_win("mid_landmark", ax, 110, 16, 30, "#2C2428")
        c.arch_win("lit_night", ax + 2, 114, 12, 24, "#FFD282", a=0.72)
    # Rose circular transom window w/ radial stone tracery
    c.ellipse("mid_landmark", tcx, 162, 11, 11, "#E6DCD0")
    c.ellipse("mid_landmark", tcx, 162, 8.2, 8.2, "#384660")
    c.ellipse("lit_night", tcx, 162, 8.0, 8.0, "#FFD88A", a=0.78)
    for si in range(4):
        ang = si * math.pi / 4.0
        for layer in ("mid_landmark", "lit_night"):
            c.beam(layer, tcx - math.cos(ang) * 7.6, 162 - math.sin(ang) * 7.6, tcx + math.cos(ang) * 7.6, 162 + math.sin(ang) * 7.6, 0.9, "#E6DCD0", a=0.72 if layer == "lit_night" else 0.85)
    # Recessed pointed arched timber church doorway w/ stone surround
    c.arch_win("mid_landmark", tcx - 16, 192, 32, gy - 192, "#DCD2C4")
    c.arch_win("mid_landmark", tcx - 12, 196, 24, gy - 196, "#4A322A")
    c.rect("mid_landmark", tcx - 0.8, 200, 1.6, gy - 200, "#2C1E1B")
    c.arch_win("lit_night", tcx - 6, 200, 12, 8, "#FFE09A", a=0.76)
    # Soaring verdigris-copper octagonal needle spire & gilded cross!
    c.poly("mid_landmark", [(tx + 6, 92), (tcx, 12), (tx + tw - 6, 92)], "#528E82")
    c.poly("mid_landmark", [(tcx, 12), (tcx + 2, 92), (tx + tw - 6, 92)], "#386860", a=0.72)
    c.rect("mid_landmark", tcx - 1.0, 2, 2.0, 14, "#E8BA5C")
    c.rect("mid_landmark", tcx - 5.0, 6, 10.0, 2.0, "#E8BA5C")
    c.glow_halo(tcx, 7, 10, "#FFE89A", "#F0A850", 0.24)


def _draw_manhattan_ave_strip(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Mint-sage Polish Bakery "Piekarnia" (x=604..724)
    c.rect("mid_architecture", 604, 104, 120, gy - 104, grad=lin_grad(604, 104, 724, 104, "#92B4A6", "#6E9286"))
    c.rect("mid_architecture", 602, 98, 124, 7.0, "#384A46")
    # 2. Terracotta Flower Shop & Café (x=724..842)
    c.rect("mid_architecture", 724, 110, 118, gy - 110, grad=lin_grad(724, 110, 842, 110, "#C46850", "#964A3A"))
    c.rect("mid_architecture", 722, 104, 122, 7.0, "#462E2A")
    # 3. Cream & slate Vinyl/Book Corner (x=842..960)
    c.rect("mid_architecture", 842, 102, 118, gy - 102, grad=lin_grad(842, 102, 960, 102, "#E8DCC2", "#C4B498"))
    c.rect("mid_architecture", 840, 96, 120, 7.0, "#46423E")
    for dx in range(608, 956, 12):
        c.rect("mid_architecture", dx, 105 if dx < 724 else 111 if dx < 842 else 103, 4.0, 2.8, "#526862" if dx < 724 else "#6A423A" if dx < 842 else "#6E6458")
    # Tactile siding/brick flecks
    for bi in range(150):
        bx = 608 + ((bi * 37) % 344)
        by = 116 + ((bi * 13) % 58)
        col = "#B2D2C4" if bx < 724 else "#DA8268" if bx < 842 else "#FAF2E0"
        c.rect("mid_architecture", bx, by, 6.2, 2.2, col, a=0.38)
    # Upper apartment windows w/ drapery edges
    for wx, wy in [(624, 122), (674, 122), (744, 126), (792, 126), (860, 120), (910, 120)]:
        c.rect("mid_architecture", wx - 2, wy - 2, 30, 32, "#EFE4D0")
        c.rect("mid_architecture", wx, wy, 26, 28, "#2E3644")
        c.rect("lit_night", wx + 1, wy + 1, 24, 26, "#FFC978", a=0.78)
        c.rect("lit_night", wx + 1, wy + 1, 5, 26, "#945A42", a=0.44)
        c.rect("lit_night", wx + 20, wy + 1, 5, 26, "#945A42", a=0.44)
        c.rect("mid_architecture", wx + 12.2, wy, 1.6, 28, "#EFE4D0")
        c.rect("mid_architecture", wx, wy + 13.5, 26, 1.4, "#EFE4D0")
        c.rect("lit_night", wx + 12.2, wy, 1.6, 28, "#3E2C24", a=0.68)
        c.rect("lit_night", wx, wy + 13.5, 26, 1.4, "#3E2C24", a=0.64)
    # Bakery burgundy awning + braided loaves/pączki on ceramic stands!
    c.poly("mid_architecture", [(612, 180), (716, 180), (718, 192), (610, 192)], "#7A2E38")
    for sx in range(610, 716, 12):
        c.ellipse("mid_architecture", sx + 6, 192, 6.2, 4.0, "#F6EBD8" if (sx // 12) % 2 else "#7A2E38")
    c.rect("mid_architecture", 616, 194, 96, gy - 194, "#262224")
    c.rect("lit_night", 618, 196, 92, gy - 198, "#FFD488", a=0.84)
    c.rect("mid_architecture", 618, gy - 8, 92, 8, "#6E4A36")
    c.rect("lit_night", 618, gy - 8, 92, 8, "#523626", a=0.76)
    for px in (636, 664, 692):
        c.rect("mid_architecture", px - 9, gy - 10, 18, 2.2, "#F6F0E6")
        c.ellipse("mid_architecture", px, gy - 13, 7.6, 3.6, "#DC9248")
        c.ellipse("lit_night", px, gy - 13, 7.6, 3.6, "#A6602A", a=0.58)
        c.rect("mid_architecture", px - 0.5, 195, 1.0, 11, "#463022")
        c.ellipse("mid_architecture", px, 207, 2.8, 2.0, "#FFF2BA")
        c.rect("lit_night", px - 0.5, 196, 1.0, 10, "#463022", a=0.72)
        c.ellipse("lit_night", px, 207, 2.8, 2.0, "#FFF2BA", a=0.92)
    # Flower shop green awning + warm window w/ hanging Edison pendants
    c.poly("mid_architecture", [(732, 180), (834, 180), (836, 192), (730, 192)], "#2C5E48")
    for sx in range(730, 834, 12):
        c.ellipse("mid_architecture", sx + 6, 192, 6.2, 4.0, "#F6EBD8" if (sx // 12) % 2 else "#2C5E48")
    c.rect("mid_architecture", 736, 194, 94, gy - 194, "#242224")
    c.rect("lit_night", 738, 196, 90, 20, "#FFD488", a=0.82)
    for px in (756, 783, 810):
        c.rect("mid_architecture", px - 0.5, 195, 1.0, 9, "#463022")
        c.ellipse("mid_architecture", px, 205, 2.8, 2.0, "#FFF2BA")
        c.rect("lit_night", px - 0.5, 196, 1.0, 8, "#463022", a=0.72)
        c.ellipse("lit_night", px, 205, 2.8, 2.0, "#FFF2BA", a=0.92)
    # Vinyl shop slate-blue awning + peeking LP discs!
    c.poly("mid_architecture", [(850, 180), (950, 180), (952, 192), (848, 192)], "#2C4C5A")
    for sx in range(848, 950, 12):
        c.ellipse("mid_architecture", sx + 6, 192, 6.2, 4.0, "#EEDEB8" if (sx // 12) % 2 else "#2C4C5A")
    c.rect("mid_architecture", 854, 194, 92, gy - 194, "#242228")
    c.rect("lit_night", 856, 196, 88, gy - 198, "#FFCA7A", a=0.80)
    for vi in range(5):
        vx = 862 + vi * 16.5
        vcol = "#D45A4A" if vi % 3 == 0 else "#3E7A8C" if vi % 2 else "#D8A644"
        c.ellipse("mid_architecture", vx + 9, gy - 13, 5.2, 5.2, "#24242C")
        c.rect("mid_architecture", vx, gy - 19, 12, 12, vcol)
        c.ellipse("lit_night", vx + 9, gy - 13, 5.2, 5.2, "#1E1E26", a=0.78)
        c.rect("lit_night", vx, gy - 19, 12, 12, vcol, a=0.72)


def _draw_pier_deck_sidewalk_and_props(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Left cedar wood-plank pier deck (x=0..464) → right granite sidewalk (x=464..960)
    c.rect("ground_surface", 0, gy, 464, 88, grad=lin_grad(0, gy, 0, 320, "#B8946E", "#7C5E44"))
    for wy in range(int(gy) + 8, 320, 12):
        c.rect("ground_surface", 0, wy, 464, 1.4, "#5E4632", a=0.45)
    c.rect("ground_surface", 464, gy, 496, 88, grad=lin_grad(0, gy, 0, 320, "#CEC6BC", "#9A9490"))
    # Physical raised granite bulkhead coping seam transitioning pier planks → sidewalk!
    c.rect("ground_surface", 459, gy - 2, 10, 90, "#A8A098")
    c.rect("ground_surface", 459, gy - 2, 3.0, 90, "#E4DDD2", a=0.80)
    for by_b in (gy + 16, gy + 56):
        c.rect("ground_surface", 460.5, by_b, 7.0, 9.0, "#383A44", rx=1.6)
        c.ellipse("ground_surface", 464, by_b, 4.2, 2.0, "#565A64")
    for jx in range(524, 960, 68):
        c.poly("ground_surface", [(jx, gy), (jx + 3, gy), (jx - 16, 320), (jx - 19, 320)], "#807A74", a=0.34)
    # 580 fine cedar grain & granite/mica flecks
    for i in range(580):
        fx = 4 + ((i * 59 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 19) * 13) % 82)
        col = "#E8CFA8" if fx < 464 and i % 3 else "#4E3828" if fx < 464 else "#F6F0E6" if i % 3 else "#6E6A66"
        c.rect("ground_surface", fx, fy, 2.4 if fx < 464 else 1.8, 1.0, col, a=0.30 if i % 2 else 0.20)
    # Wooden flower shop buckets placed on ground_surface (sharp day & night!)
    for bx_f, fcol in [(748, "#F2C038"), (770, "#E26656"), (792, "#9268B8")]:
        c.poly("ground_surface", [(bx_f - 7, gy - 11), (bx_f + 7, gy - 11), (bx_f + 5.5, gy + 4), (bx_f - 5.5, gy + 4)], "#9A6C48")
        c.rect("ground_surface", bx_f - 7, gy - 6, 14, 1.2, "#463226")
        for dx, dy in [(-4, -14), (0, -17), (4, -14)]:
            c.ellipse("ground_surface", bx_f + dx, gy + dy, 3.0, 2.8, fcol)
            c.ellipse("ground_surface", bx_f + dx, gy + dy, 1.0, 1.0, "#4E3828")
    # Pier park bench (x=218) + red hydrant (x=602) + spoked mint commuter bike (x=428)
    c.ellipse("ground_surface", 244, gy + 24, 28, 3.2, "#5E4632", a=0.28)
    c.rect("ground_surface", 218, gy + 8, 52, 3.0, "#2F5842")
    c.rect("ground_surface", 218, gy + 13, 52, 3.0, "#3E6E52")
    c.rect("ground_surface", 217, gy + 18, 54, 3.2, "#2A4C38")
    c.rect("ground_surface", 223, gy + 7, 2.6, 17, "#2A2C36")
    c.rect("ground_surface", 263, gy + 7, 2.6, 17, "#2A2C36")
    c.ellipse("ground_surface", 602, gy + 2, 7.5, 2.0, "#6E6A66", a=0.28)
    c.rect("ground_surface", 598, gy - 13, 8, 15, "#C8423A", rx=1.8)
    c.ellipse("ground_surface", 602, gy - 14, 5.2, 2.4, "#E05A4C")
    cx, cy = 428.0, gy + 16
    for wx in (cx - 13, cx + 13):
        c.ellipse("ground_surface", wx, cy, 8.8, 8.8, "#2A3036")
        c.ellipse("ground_surface", wx, cy, 7.2, 7.2, "#B8946E")
        for si in range(8):
            ang = si * math.pi / 4.0
            c.beam("ground_surface", wx, cy, wx + math.cos(ang) * 7.0, cy + math.sin(ang) * 7.0, 0.7, "#5E4E40", a=0.72)
    c.beam("ground_surface", cx - 13, cy, cx - 2, cy - 10, 1.8, "#4DA08A")
    c.beam("ground_surface", cx - 2, cy - 10, cx + 10, cy - 12, 1.8, "#4DA08A")
    c.beam("ground_surface", cx + 13, cy, cx + 9, cy - 17, 1.8, "#4DA08A")
    c.rect("ground_surface", cx + 11, cy - 17, 7.5, 6.0, "#D6A868", rx=1.2)
    # 4 vintage cast-iron pier/seam lamps (ZERO window collisions!)
    for lx in (148, 356, 724, 842):
        c.rect("near_street", lx - 2.0, 166, 4.0, gy - 164, "#2A2E38")
        c.ellipse("near_street", lx, 162, 4.6, 5.2, "#FFF4CE")
        c.ellipse("lit_night", lx, 162, 5.2, 5.8, "#FFEAA8", a=0.95)
        c.glow_halo(lx, 162, 22, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 6, 168), (lx + 6, 168), (lx + 34, gy + 26), (lx - 34, gy + 26)], "#FFD888", a=0.14)
    # Sculpted autumn London plane tree in open pocket between pier & church spire!
    c.botanical_tree(492, gy + 2, 118, 32, 28, "#464C34", "#84783A", "#C89844", "#E6BE58", "#44342E", "#6E564C", seed=41, bounce_glow="#FFE09C")
    for li in range(44):
        ang = li * 2.39996
        fx = 492 + math.cos(ang) * (10 + (li % 9) * 4.8)
        fy = gy + 16 + math.sin(ang) * 10.0
        c.ellipse("ground_surface", fx, fy, 2.2, 1.3, "#B84434" if li % 3 == 0 else "#D88E38" if li % 3 == 1 else "#E2B24E", a=0.80)


def build_greenpoint() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/nyc/brooklyn/greenpoint",
        "Greenpoint",
        "Transmitter Park Pier · St. Anthony's Spire · Midtown Skyline · Polish Bakery",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_midtown_and_river(c)
    _draw_transmitter_pier_and_spire(c)
    _draw_manhattan_ave_strip(c)
    _draw_pier_deck_sidewalk_and_props(c)
    return c.to_scene_dict()
