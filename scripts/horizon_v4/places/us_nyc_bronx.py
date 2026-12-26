"""#044 The Bronx, New York City, New York, USA — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x River Ave & Grand Concourse Bronx plate:
  - Golden-amber-plum NYC dusk sky w/ soft diagonal sun shafts, cumulus banks,
    well-dispersed Blue Hour stars & crescent moon
  - Distant Manhattan skyline peeking softly south across the Harlem River
  - Hero YANKEE STADIUM Indiana-limestone curved gate facade (iconic scalloped
    white-marble rooftop frieze lacework, tall arched entrance portals, navy
    pennants & towering glowing stadium light standards at Blue Hour!)
  - Elevated IRT / 4-Train riveted dark-green steel viaduct spanning River Ave
    w/ cross-braced columns, rail ties & gleaming 3-car stainless-steel MTA
    subway train (lit passenger windows, green 4 bullet & bright headlight!)
  - Iconic Grand Concourse Art Deco red-brick apartment building (stepped cream
    parapet, corner window bays, fire escapes & wooden rooftop water tower)
  - Classic Bronx corner bodega w/ scalloped green/gold awning, outdoor produce
    crate display, glowing deli window & green-globe subway stair entrance
  - Concrete avenue sidewalk w/ 520 quartz flecks, classic red NYC fire hydrant,
    bench, leafy plane trees, streetlamp pools & spoked commuter bike on rack!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_manhattan_hint(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 180, grad=lin_grad(0, 0, 0, 180, "#5E568A", "#FFCE9E", 0.0, 0.86))
    c.rect("sky_haze", 0, 68, PLACE_VB_W, 96, grad=lin_grad(0, 68, 0, 164, "#E68A6E", "#FFD6A0", 0.0, 0.34))
    c.ellipse("sky_haze", 296, 148, 92, 92, grad=rad_grad(296, 148, 92, "#FFF4CE", "#F28B5E", 0.58, 0.0))
    for sx, sw, tilt, a0 in [(232, 42, -24, 0.14), (296, 68, 16, 0.14), (442, 52, 44, 0.10)]:
        c.poly("sky_haze", [(sx - sw * 0.5, 174), (sx + sw * 0.5, 174), (sx + sw * 0.5 + tilt + 34, 0), (sx - sw * 0.5 + tilt, 0)], "#FFE8C4", a=a0)
    c.cirrus_streak(224, 24, 224, 3.6, "#FFE6CC", 0.30)
    c.cirrus_streak(688, 22, 220, 3.6, "#F8C8D4", 0.28)
    c.cumulus_bank(392, 46, 186, 18, "#7C6E9C", "#D48894", "#FDE0B6", a=0.38, seed=9)
    c.cumulus_bank(808, 44, 178, 17, "#726492", "#C67E8E", "#FCD6B2", a=0.32, seed=13)
    mx, my = 876.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF5D8", a=0.90)
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    for i in range(28):
        sx = 34 + ((i * 223 + (i % 5) * 67 + 19) % 892)
        sy = 8 + ((i * 37 + (i // 3) * 17 + (i % 7) * 5) % 58)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.45, 1.0 if i % 3 else 1.45, "#FFF7DE", a=0.76 if i % 2 else 0.46)

    # Distant hazy Manhattan skyline peeking south behind elevated train trestle
    for tx, ty, tw, col in [(262, 108, 22, "#9284A6"), (288, 92, 26, "#8282A4"), (320, 114, 20, "#9A88A8"), (346, 84, 28, "#7C82A6"), (382, 104, 24, "#8E84A4"), (414, 96, 26, "#8080A2")]:
        c.rect("far_horizon", tx, ty, tw, gy - ty, col, a=0.72)
        for wy in range(ty + 6, 152, 8):
            for wx in range(tx + 3, tx + tw - 4, 6):
                if (wx + wy) % 3:
                    c.rect("lit_night", wx, wy, 2.6, 2.8, "#FFE6A6", a=0.60)


def _draw_grand_concourse_and_bodega(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Iconic Grand Concourse Art Deco Red-Brick Apartment Building (x=0..248)
    ax, ay, aw = 0.0, 74.0, 248.0
    c.rect("mid_architecture", ax, ay, aw, gy - ay, grad=lin_grad(ax, ay, ax + aw, ay, "#C86250", "#964438"))
    c.rect("mid_architecture", ax + aw - 14, ay, 14, gy - ay, "#723228", a=0.52)
    # Stepped cream-terracotta Art Deco parapet crown + vertical accent piers
    c.rect("mid_architecture", ax, ay - 8, aw, 10, "#EDE0CE")
    c.rect("mid_architecture", ax + 68, ay - 22, 92, 14, "#F4E8D6")
    c.rect("mid_architecture", ax + 92, ay - 32, 44, 10, "#D66852")
    c.rect("mid_architecture", ax, ay + 2, aw, 3.0, "#7E3A30", a=0.45)
    # Rooftop cedar water tank on cross-braced steel stilts (classic NYC roof icon!)
    tx, ty = 198.0, 26.0
    for px in (tx - 10, tx + 8):
        c.rect("mid_architecture", px, ty + 28, 2.4, 20, "#3C3842")
    c.beam("mid_architecture", tx - 9, ty + 32, tx + 9, ty + 46, 1.4, "#3C3842")
    c.beam("mid_architecture", tx + 9, ty + 32, tx - 9, ty + 46, 1.4, "#3C3842")
    c.rect("mid_architecture", tx - 12, ty, 24, 28, "#8E6444")
    for hy in (ty + 7, ty + 15, ty + 23):
        c.rect("mid_architecture", tx - 12, hy, 24, 1.4, "#36323C")
    c.poly("mid_architecture", [(tx - 15, ty), (tx, ty - 14), (tx + 15, ty)], "#484C5A")
    # 130 weathered staggered brick tonal flecks
    for bi in range(130):
        bx = 4 + ((bi * 37 + (bi // 9) * 13) % 232)
        by = ay + 8 + ((bi * 17 + (bi // 13) * 7) % 142)
        c.rect("mid_architecture", bx, by, 7.6, 2.8, "#E4806A" if bi % 2 else "#7E342C", a=0.38)
    # Carved Indiana-limestone Art Deco apartment entrance portal w/ warm transom doors
    ex, ey = 108.0, 186.0
    c.rect("mid_architecture", ex - 4, ey - 8, 42, gy - (ey - 8), "#EDE0CE")
    c.rect("mid_architecture", ex, ey, 34, gy - ey, "#2E2A36")
    c.rect("lit_night", ex + 3, ey + 4, 28, gy - (ey + 4), "#FFB864", a=0.78)
    c.rect("mid_architecture", ex + 16.2, ey + 4, 1.6, gy - (ey + 4), "#2E2A36")
    c.rect("lit_night", ex + 16.2, ey + 4, 1.6, gy - (ey + 4), "#2E2A36", a=0.68)
    c.rect("mid_architecture", ex + 3, ey + 14, 28, 1.8, "#2E2A36")
    # Multi-story Art Deco window bays w/ stone sills & wrought-iron fire escape
    for wy in (92, 124, 156, 188):
        for wx in (22, 66, 114, 162, 206):
            if wy == 188 and wx == 114:
                continue
            c.rect("mid_architecture", wx - 1, wy - 2, 24, 20, "#EAE0CE", rx=1.0)
            c.rect("mid_architecture", wx, wy, 22, 17, "#2E3648")
            if (wx * 3 + wy) % 5:
                c.rect("lit_night", wx + 1, wy + 1, 20, 15, "#FFCA7C", a=0.72)
                c.rect("lit_night", wx + 1, wy + 1, 4.8, 15, "#5C443E", a=0.36)
            c.rect("mid_architecture", wx + 10.2, wy, 1.6, 17, "#EAE0CE")
    # Classic dark-iron fire escape lattice descending center bay
    for wy in (110, 142, 174):
        c.rect("mid_architecture", 62, wy, 32, 3.0, "#2A2C36")
        c.rect("mid_architecture", 62, wy - 9, 32, 1.4, "#2A2C36")
        for rx in range(65, 93, 5):
            c.rect("mid_architecture", rx, wy - 9, 1.2, 9, "#2A2C36")
        c.beam("mid_architecture", 66, wy + 3, 88, wy + 31, 1.6, "#2A2C36")

    # 2. Classic Bronx Corner Bodega & Deli (x=782..960)
    bx, by, bw = 782.0, 114.0, 178.0
    c.rect("mid_architecture", bx, by, bw, gy - by, grad=lin_grad(bx, by, bx + bw, by, "#E8BA7A", "#C49052"))
    c.cornice_dentils("mid_architecture", bx - 2, by - 6, bw + 4, 8, "#F8ECDC", "#FFFFFF", "#8C6238")
    for gi in range(64):
        c.rect("mid_architecture", bx + 6 + ((gi * 31) % 164), by + 10 + ((gi * 19) % 52), 5.6, 2.2, "#F6D4A0" if gi % 2 else "#9E6E3C", a=0.36)
    for wx in (bx + 20, bx + 78, bx + 132):
        c.rect("mid_architecture", wx, 134, 28, 22, "#323A4A", rx=1.2)
        c.rect("lit_night", wx + 1, 135, 26, 20, "#FFCA7A", a=0.74)
        c.rect("mid_architecture", wx + 13.2, 135, 1.6, 20, "#F8ECDC")
    # Recessed glowing bodega storefront & green/gold scalloped awning
    c.rect("mid_architecture", bx + 12, 178, 96, 48, "#2A2836")
    c.rect("lit_night", bx + 15, 181, 90, 42, "#FFBE68", a=0.84)
    c.rect("lit_night", bx + 15, 206, 90, 17, "#3E2E36", a=0.40)  # deli counter silhouette
    for px in (bx + 36, bx + 62, bx + 86):
        c.rect("mid_architecture", px - 0.6, 181, 1.2, 8, "#2E2632")
        c.ellipse("lit_night", px, 190, 2.2, 2.2, "#FFF4C2", a=0.95)
    c.rect("mid_architecture", bx + 118, 178, 44, gy - 178, "#4A322C")
    c.rect("mid_architecture", bx + 124, 185, 32, 26, "#362C42")
    c.rect("lit_night", bx + 124, 185, 32, 26, "#FFC270", a=0.78)
    c.scalloped_awning("mid_architecture", bx + 8, 166, 162, 13, 14, "#1E7854", "#F4CE62", "#8E6238")
    c.rect("mid_architecture", bx + 8, 179, 162, 3.0, "#3A2820", a=0.32)
    # Outdoor bodega produce crate display drawn cleanly ON ground_surface (sharp day & night!)
    for ci, (fx, col) in enumerate([(bx + 18, "#E85C46"), (bx + 40, "#F2BA48"), (bx + 62, "#58A65C")]):
        c.rect("ground_surface", fx, gy - 12, 19, 14, "#7E5636")
        c.rect("ground_surface", fx, gy - 6, 19, 1.2, "#523620")
        for ox in (4, 9.5, 15):
            c.ellipse("ground_surface", fx + ox, gy - 13, 3.0, 2.5, col)
            c.ellipse("ground_surface", fx + ox - 0.8, gy - 16, 2.6, 2.2, col)


def _draw_yankee_stadium_and_el_train(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Hero YANKEE STADIUM Indiana-Limestone Gate Facade (x=462..782)
    sx, sy, sw = 462.0, 108.0, 320.0
    # Towering glowing stadium light standards behind upper rim!
    for lx in (514, 622, 730):
        c.rect("mid_landmark", lx - 2.6, 54, 5.2, 56, "#4A5260")
        c.rect("mid_landmark", lx - 16, 48, 32, 14, "#363C4A", rx=1.5)
        for bi in range(4):
            for bj in range(2):
                c.ellipse("mid_landmark", lx - 11 + bi * 7.4, 52 + bj * 5.6, 2.2, 1.9, "#FFF6DA")
                c.ellipse("lit_night", lx - 11 + bi * 7.4, 52 + bj * 5.6, 2.8, 2.4, "#FFF6CE", a=0.96)
        c.glow_halo(lx, 54, 34, "#FFE8A8", "#8CC4F6", 0.30)
    # Curved pale Indiana-limestone stadium exterior wall + subtle masonry courses
    c.rect("mid_landmark", sx, sy, sw, gy - sy, grad=lin_grad(sx, sy, sx + sw, sy, "#EFE8DC", "#CFC6B8"))
    c.rect("mid_landmark", sx, sy, sw, 14, "#1C3258")  # iconic Yankee navy fascia band
    # Signature scalloped white-marble YANKEE STADIUM ROOFTOP FRIEZE lacework!
    c.rect("mid_landmark", sx - 2, sy - 10, sw + 4, 11, "#FAF6EE")
    for fx in range(int(sx), int(sx + sw), 12):
        c.ellipse("mid_landmark", fx + 6, sy + 1, 5.2, 4.4, "#1C3258")
        c.rect("mid_landmark", fx + 4.5, sy - 8, 3.0, 6.0, "#DED6C8")
    # 110 subtle Indiana-limestone block flecks
    for si in range(110):
        c.rect("mid_landmark", sx + 6 + ((si * 43 + (si // 9) * 11) % 306), sy + 18 + ((si * 17) % 102), 8.2, 2.6, "#FFFFFF" if si % 2 else "#B4AA9E", a=0.38)
    # Monumental arched stadium gate portals w/ radial voussoirs & crisp Blue Hour mullions!
    for ax in (sx + 20, sx + 88, sx + 156, sx + 224):
        c.arch_win("mid_landmark", ax - 3, 145, 56, gy - 145, "#B8B0A4")
        for vi in range(7):
            ang = math.pi * (0.10 + vi * 0.13)
            c.ellipse("mid_landmark", ax + 25 - math.cos(ang) * 26.5, 169 - math.sin(ang) * 24.5, 3.0, 2.4, "#FAF6EE" if vi % 2 else "#CFC6B8")
        c.arch_win("mid_landmark", ax, 149, 50, gy - 149, "#1E2E48")
        c.arch_win("lit_night", ax + 3, 152, 44, gy - 152, "#FFE09E", a=0.68)
        c.rect("mid_landmark", ax + 24, 152, 2.0, gy - 152, "#1E2E48")
        c.rect("lit_night", ax + 24, 152, 2.0, gy - 152, "#24344E", a=0.72)
        c.rect("lit_night", ax + 3, 186, 44, 2.2, "#24344E", a=0.66)
        c.rect("lit_night", ax + 3, 212, 44, 18, "#2A364C", a=0.38)
        c.ellipse("lit_night", ax + 14, 174, 2.0, 2.0, "#FFF6CE", a=0.95)
        c.ellipse("lit_night", ax + 36, 174, 2.0, 2.0, "#FFF6CE", a=0.95)
    for px in (sx + 68, sx + 136, sx + 204):
        c.rect("mid_landmark", px, 124, 12, 26, "#1C3258")
        c.rect("mid_landmark", px + 2, 129, 8, 2.0, "#FFFFFF")
        c.rect("mid_landmark", px + 2, 142, 8, 1.8, "#E8BA64")

    # 2. Elevated IRT / 4-Train Dark-Green Steel Viaduct (x=0..466, y=156..170)
    vy = 156.0
    for cx in (264, 344, 424):
        c.rect("mid_landmark", cx - 4.0, vy + 12, 8.0, gy - (vy + 12), "#2F4A40")
        c.rect("mid_landmark", cx + 1.0, vy + 12, 3.0, gy - (vy + 12), "#1E322C")
    c.rect("mid_landmark", 0, vy, 466, 14, grad=lin_grad(0, vy, 0, vy + 14, "#406254", "#243A32"))
    for gx in range(250, 464, 18):
        c.beam("mid_landmark", gx, vy + 2, gx + 14, vy + 12, 1.4, "#1E322C", a=0.66)
    c.rect("mid_landmark", 0, vy - 2.4, 466, 2.8, "#5A7E6E")
    # Gleaming 3-car stainless-steel MTA 4-Train crossing River Ave viaduct!
    tx0 = 258.0
    for ci in range(3):
        cx = tx0 + ci * 68.0
        c.rect("mid_landmark", cx, vy - 24, 64, 22, grad=lin_grad(cx, vy - 24, cx, vy - 2, "#E4EAF0", "#9EA8B4"), rx=2.5)
        c.rect("mid_landmark", cx + 1, vy - 10, 62, 2.8, "#227848")  # iconic green 4-line stripe!
        for wx in (cx + 5, cx + 18, cx + 32, cx + 46):
            c.rect("mid_landmark", wx, vy - 20, 10, 8, "#2B3444", rx=1.0)
            c.rect("lit_night", wx + 1, vy - 19, 8, 6, "#FFE8A2", a=0.92)
    # Green 4 bullet & glowing headlight beam on lead car
    c.ellipse("mid_landmark", tx0 + 196, vy - 15, 3.2, 3.2, "#1E8449")
    c.ellipse("lit_night", tx0 + 201, vy - 7, 2.6, 2.2, "#FFF8D0", a=0.96)
    c.poly("lit_night", [(tx0 + 202, vy - 9), (tx0 + 236, vy - 14), (tx0 + 236, vy + 2), (tx0 + 202, vy - 5)], "#FFE8A2", a=0.20)


def _draw_street_sidewalk_and_props(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Sun-warmed Bronx concrete sidewalk & dark asphalt street edge (y=232..320)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#D4CCC2", "#A8A098"))
    c.rect("ground_surface", 0, gy + 54, PLACE_VB_W, 34, grad=lin_grad(0, gy + 54, 0, 320, "#565664", "#3B3B48"))
    c.rect("ground_surface", 0, gy + 52, PLACE_VB_W, 3.2, "#8E8882")
    for dx in range(28, 954, 62):
        c.rect("ground_surface", dx, gy + 70, 26, 2.2, "#F2CE62", a=0.72)
    for jx in range(44, int(PLACE_VB_W), 82):
        c.beam("ground_surface", jx, gy, jx - 16, gy + 52, 1.1, "#908882", a=0.40)
    # 680 fine mica/quartz sidewalk & asphalt aggregate flecks
    for i in range(680):
        fx = 4 + ((i * 59 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 19) * 13) % 82)
        col = "#F6F0E8" if (fy < gy + 52 and i % 3) else "#7E7C8C" if i % 4 else "#2D2D36"
        c.rect("ground_surface", fx, fy, 1.8 if i % 5 else 2.8, 1.0, col, a=0.34 if i % 2 else 0.24)

    # Classic NYC blue corner mailbox & spoked commuter bike locked to bodega hoop rack
    mx, my = 442.0, gy + 12
    c.rect("ground_surface", mx, my - 18, 12, 18, "#26528C", rx=2.2)
    c.ellipse("ground_surface", mx + 6, my - 18, 6.0, 4.4, "#3468AC")
    c.rect("ground_surface", mx + 2, my - 15, 8, 2.4, "#16345C")
    rx, ry = 880.0, gy + 12
    c.rect("ground_surface", rx - 10, ry - 14, 2.2, 22, "#464C5A")
    c.rect("ground_surface", rx + 8, ry - 14, 2.2, 22, "#464C5A")
    c.beam("ground_surface", rx - 9, ry - 14, rx + 9, ry - 14, 2.2, "#5C6474")
    bx0, by0 = 902.0, gy + 10
    for wx in (bx0 - 13, bx0 + 13):
        c.ellipse("ground_surface", wx, by0, 8.6, 8.6, "#242832")
        c.ellipse("ground_surface", wx, by0, 7.0, 7.0, "#D4CCC2")
        for si in range(8):
            ang = si * math.pi / 4.0
            c.beam("ground_surface", wx, by0, wx + math.cos(ang) * 6.8, by0 + math.sin(ang) * 6.8, 0.7, "#8A8C96", a=0.72)
    c.beam("ground_surface", bx0 - 13, by0, bx0 - 2, by0 - 10, 1.8, "#1E7854")
    c.beam("ground_surface", bx0 - 2, by0 - 10, bx0 + 10, by0 - 12, 1.8, "#1E7854")
    c.beam("ground_surface", bx0 + 13, by0, bx0 + 9, by0 - 17, 1.8, "#1E7854")
    c.ellipse("ground_surface", bx0 - 3, by0 - 12, 4.0, 1.7, "#5C3E2E")
    # Scattered warm autumn leaves near both plane trees
    for li in range(32):
        base = 64 if li < 16 else 894
        c.ellipse("ground_surface", base + ((li * 23) % 72), gy + 4 + ((li * 13) % 24), 2.1, 1.2, "#C88C3C" if li % 2 else "#B4643A", a=0.78)

    # Classic red NYC cast-iron fire hydrant on curb edge
    hx, hy = 312.0, gy + 26
    c.rect("ground_surface", hx - 4.2, hy - 14, 8.4, 16, "#C83E34", rx=1.4)
    c.ellipse("ground_surface", hx, hy - 14, 4.8, 3.6, "#DF5448")
    c.rect("ground_surface", hx - 6.8, hy - 9, 13.6, 3.6, "#A62E28", rx=1.0)
    c.rect("ground_surface", hx - 5.2, hy, 10.4, 3.0, "#7E2420")

    # Wooden park bench overlooking Yankee Stadium plaza
    bx, by = 584.0, gy + 14
    c.ellipse("ground_surface", bx + 26, by + 6, 28, 3.2, "#7C7470", a=0.30)
    c.rect("ground_surface", bx, by - 14, 52, 3.2, "#2F5842")
    c.rect("ground_surface", bx, by - 9, 52, 3.2, "#3E6E52")
    c.rect("ground_surface", bx - 1, by - 3, 54, 3.4, "#2A4C38")
    for lx in (bx + 5, bx + 45):
        c.rect("ground_surface", lx, by - 15, 2.8, 21, "#2A2C36")

    # Iconic green-globe NYC subway stair entrance kiosk corner (x=738..778)
    kx = 742.0
    c.rect("ground_surface", kx, gy - 12, 36, 18, "#266248")
    for sx in range(int(kx) + 4, int(kx) + 34, 6):
        c.rect("ground_surface", sx, gy - 12, 1.8, 18, "#1A4634")
    c.rect("ground_surface", kx + 1, gy - 26, 2.4, 16, "#266248")
    c.ellipse("ground_surface", kx + 2.2, gy - 28, 4.2, 4.6, "#5CC884")
    c.ellipse("lit_night", kx + 2.2, gy - 28, 4.6, 5.0, "#84F4A6", a=0.92)
    c.glow_halo(kx + 2.2, gy - 28, 16, "#88F4AA", "#3CA868", 0.30)

    # Classic Bronx streetlamps + warm conical pavement pools
    for lx in (238, 474, 836):
        c.rect("near_street", lx - 2.0, 166, 4.0, gy - 164, "#2E343E")
        c.rect("near_street", lx - 4.6, gy - 6, 9.2, 8, "#20242E")
        c.ellipse("near_street", lx, 162, 4.8, 5.4, "#FFF4CE")
        c.ellipse("lit_night", lx, 162, 5.4, 6.0, "#FFEAA8", a=0.95)
        c.glow_halo(lx, 162, 22, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 6, 168), (lx + 6, 168), (lx + 36, gy + 28), (lx - 36, gy + 28)], "#FFD888", a=0.14)

    # Leafy Bronx autumn oak/plane trees framing avenue
    c.botanical_tree(104, gy + 2, 130, 38, 32, "#3E5434", "#6C7E40", "#B89A44", "#E2B858", "#423632", "#6A564C", seed=19, bounce_glow="#FFE09C")
    c.botanical_tree(938, gy + 2, 124, 34, 30, "#464C34", "#7C6E3A", "#C07E42", "#E2A652", "#423632", "#6A564C", seed=27, bounce_glow="#FFE09C")


def build_bronx() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/nyc/bronx",
        "The Bronx",
        "Yankee Stadium · Elevated 4-Train · Grand Concourse · Bodega",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_manhattan_hint(c)
    _draw_grand_concourse_and_bodega(c)
    _draw_yankee_stadium_and_el_train(c)
    _draw_street_sidewalk_and_props(c)
    return c.to_scene_dict()
