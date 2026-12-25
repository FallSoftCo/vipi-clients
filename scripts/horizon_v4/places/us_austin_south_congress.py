"""#023 South Congress (SoCo), Austin, Texas — v6.1 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x iconic South Congress Ave editorial craft:
  - Straight-down-the-boulevard vista aligned on the sunset-pink granite TEXAS STATE CAPITOL
    dome glowing against a coral-gold Texas twilight sky!
  - Left: Cream limestone & red-brick SoCo Boot & Music Shop crowned with a sculptural retro
    TURQUOISE & CORAL COWBOY BOOT rooftop sign, striped awning & warm acoustic window display
  - Center-Right Patio Gap: Gleaming silver vintage AIRSTREAM TACO TRAILER with striped awning,
    glowing serving window, chalkboard menu A-frame, picnic umbrella & overhead Edison bulbs!
  - Right: Mid-century sage-mint Hotel / Music Club facade with horizontal cedar louver screen,
    glowing cantilevered retro coral-and-cream vertical MARQUEE sign, potted prickly-pear cacti
    & blue-green agaves!
  - Sprawling Texas Live Oaks framing the sunlit limestone sidewalk & wide SoCo crosswalk avenue!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_capitol_vista(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 20, PLACE_VB_W, 186, grad=lin_grad(0, 20, 0, 206, "#F09B7A", "#FFE6B6", 0.0, 0.72))
    c.ellipse("sky_haze", 480, 146, 150, 150, grad=rad_grad(480, 146, 150, "#FFF4CE", "#F8A068", 0.36, 0.0))
    c.cirrus_streak(186, 28, 198, 3.8, "#FFE4CA", 0.30)
    c.cirrus_streak(688, 24, 186, 3.6, "#FCD4CA", 0.28)
    c.cumulus_bank(164, 58, 208, 22, "#9A84AA", "#D6949C", "#FDE0BA", a=0.38, seed=3)
    c.cumulus_bank(792, 52, 224, 24, "#8E7CA2", "#CE8E9A", "#FCD8B2", a=0.38, seed=8)

    # ===== Hero End-of-Avenue Vista: Glowing Sunset-Pink TEXAS STATE CAPITOL DOME =====
    cx, base_y = 480.0, gy
    c.rect("mid_landmark", cx - 54, base_y - 46, 108, 48, "#CE9688")
    for px_c in range(int(cx - 42), int(cx + 46), 14):
        c.rect("mid_landmark", px_c, base_y - 42, 4.2, 38, "#E8C0AE", a=0.65)
    c.rect("mid_landmark", cx - 28, base_y - 68, 56, 24, "#DCAB9C")
    c.path(
        "mid_landmark",
        f"M{_r(cx - 24)},{_r(base_y - 66)}Q{_r(cx - 20)},{_r(base_y - 106)},{_r(cx)},{_r(base_y - 110)}"
        f"Q{_r(cx + 20)},{_r(base_y - 106)},{_r(cx + 24)},{_r(base_y - 66)}Z",
        grad=lin_grad(cx - 24, base_y - 110, cx + 24, base_y - 66, "#F4C8B4", "#B87C70"),
    )
    for rib in (-10, 0, 10):
        c.beam("mid_landmark", cx + rib, base_y - 67, cx + rib * 0.14, base_y - 106, 1.0, "#FAF0E6", a=0.58)
    c.rect("mid_landmark", cx - 4.0, base_y - 120, 8.0, 11, "#E8B8A4")
    c.rect("mid_landmark", cx - 1.1, base_y - 130, 2.2, 11, "#F6DE98")
    # Classic subtle lit rotunda windows
    for wx in (cx - 16, cx - 5, cx + 6, cx + 17):
        c.rect("lit_night", wx - 2.0, base_y - 62, 4.0, 9.0, "#FFE096", a=0.72)
    c.glow_halo(cx, base_y - 98, 30, "#FFE4A6", "#F09A48", 0.36)

    # Distant low SoCo shopfronts & trees flanking the Capitol avenue vista
    c.path("far_horizon", f"M290,{gy}L290,192Q360,174,420,188Q480,174,540,188Q600,172,670,190L670,{gy}Z", fill="#345640", a=0.88)


def _draw_boot_shop_left(c: PlaceSceneCanvas) -> None:
    """Left: Cream limestone & red-brick SoCo Boot & Music Shop w/ iconic neon cowboy boot!"""
    gy = c.ground_y
    lx, ly, lw = 12.0, 120.0, 276.0
    c.poly("mid_architecture", [(lx + lw, ly), (lx + lw + 10, ly + 5), (lx + lw + 10, gy), (lx + lw, gy)], "#B4A490")
    c.rect("mid_architecture", lx, ly, lw, gy - ly, grad=lin_grad(lx, ly, lx + lw, ly, "#F2E6D0", "#D6C4AA"))
    # Warm red-brick corner band & Texas limestone base
    c.rect("mid_architecture", lx, ly, 62, gy - ly, "#B65C4A")
    for by in range(int(ly) + 10, int(gy - 12), 14):
        c.rect("mid_architecture", lx + 6 + ((by * 3) % 18), by, 16, 4.5, "#C86E58", a=0.45)
    c.rect("mid_architecture", lx, gy - 16, lw, 16, "#9A9084")
    c.cornice_dentils("mid_architecture", lx, ly - 1, lw, 5.2, "#EFE2CC", "#FFF8EC", "#5A4434")

    # ===== ICONIC SCULPTED RETRO COWBOY BOOT ROOFTOP SIGN! =====
    bx, by = lx + 178.0, ly - 2.0
    c.rect("mid_architecture", bx - 16, by - 10, 2.2, 12, "#3C383A")
    c.rect("mid_architecture", bx + 10, by - 10, 2.2, 12, "#3C383A")
    # Classic curved Western shaft + arched instep + pointed toe + stacked Cuban heel!
    c.path(
        "mid_architecture",
        f"M{_r(bx - 18)},{_r(by - 58)}Q{_r(bx - 4)},{_r(by - 52)},{_r(bx + 10)},{_r(by - 58)}"
        f"Q{_r(bx + 9)},{_r(by - 40)},{_r(bx + 11)},{_r(by - 28)}"
        f"Q{_r(bx + 26)},{_r(by - 22)},{_r(bx + 42)},{_r(by - 14)}"
        f"Q{_r(bx + 44)},{_r(by - 9)},{_r(bx + 36)},{_r(by - 7)}"
        f"L{_r(bx + 8)},{_r(by - 7)}Q{_r(bx + 2)},{_r(by - 12)},{_r(bx - 5)},{_r(by - 11)}"
        f"L{_r(bx - 8)},{_r(by - 6)}L{_r(bx - 21)},{_r(by - 6)}L{_r(bx - 19)},{_r(by - 18)}"
        f"Q{_r(bx - 18)},{_r(by - 38)},{_r(bx - 18)},{_r(by - 58)}Z",
        fill="#2CA2AC",
    )
    # Coral pointed western vamp toe cap & stacked dark-leather Cuban heel!
    c.path(
        "mid_architecture",
        f"M{_r(bx + 10)},{_r(by - 28)}Q{_r(bx + 26)},{_r(by - 22)},{_r(bx + 42)},{_r(by - 14)}"
        f"Q{_r(bx + 44)},{_r(by - 9)},{_r(bx + 36)},{_r(by - 7)}L{_r(bx + 8)},{_r(by - 7)}"
        f"Q{_r(bx + 6)},{_r(by - 18)},{_r(bx + 10)},{_r(by - 28)}Z",
        fill="#E85A4A",
    )
    c.poly("mid_architecture", [(bx - 21, by - 6), (bx - 8, by - 6), (bx - 7, by - 14), (bx - 19, by - 14)], "#4A3026")
    # Cream Western stitch scroll on boot shaft + yellow pull-tabs!
    c.path("mid_architecture", f"M{_r(bx - 11)},{_r(by - 46)}Q{_r(bx - 4)},{_r(by - 34)},{_r(bx + 3)},{_r(by - 46)}L{_r(bx - 4)},{_r(by - 26)}Z", fill="#FAF2DE", a=0.82)
    c.rect("mid_architecture", bx - 16, by - 64, 5.6, 7.0, "#F2C654", rx=1.2)
    c.rect("mid_architecture", bx + 3, by - 64, 5.6, 7.0, "#F2C654", rx=1.2)
    c.glow_halo(bx + 6, by - 32, 34, "#74F4FF", "#28B8C8", 0.42)
    c.ellipse("lit_night", bx - 4, by - 46, 2.2, 2.2, "#FFF2C0")
    c.ellipse("lit_night", bx + 26, by - 15, 2.4, 2.4, "#FFD280")

    # Striped terracotta-and-cream awning + glowing display bays!
    c.scalloped_awning("mid_architecture", lx + 68, gy - 46, 200, 12, 12, "#C85644", "#FAF2E2", "#261E22")
    for wx in (lx + 78, lx + 168):
        c.rect("mid_architecture", wx, gy - 34, 76, 34, "#2E2626")
        c.rect("lit_night", wx + 2, gy - 32, 72, 32, "#FFD27A", a=0.92)
        c.rect("lit_night", wx + 37.5, gy - 32, 1.2, 32, "#4C342A", a=0.82)
    # Warm acoustic guitar silhouette visible DAY & NIGHT inside right shopfront window!
    gx, gy_w = lx + 206, gy - 14
    for layer_g, col_b, col_n in [("mid_architecture", "#A85E32", "#4C2E1E"), ("lit_night", "#5A301C", "#2C1810")]:
        c.ellipse(layer_g, gx, gy_w + 4, 6.0, 7.2, col_b)
        c.ellipse(layer_g, gx, gy_w - 3, 4.4, 4.4, col_b)
        c.rect(layer_g, gx - 1.2, gy_w - 15, 2.4, 12, col_n)
        c.ellipse(layer_g, gx, gy_w + 2, 1.8, 1.8, col_n)
    # Upper arched music-loft windows
    for wx in (lx + 84, lx + 150, lx + 216):
        c.arch_win("mid_architecture", wx, ly + 22, 24, 28, "#344450")
        c.arch_win("lit_night", wx + 1.5, ly + 23.5, 21, 25, "#FFD278", a=0.90)
        c.rect("lit_night", wx + 11.5, ly + 23.5, 1.0, 25, "#4A362C")


def _draw_taco_trailer_and_hotel_right(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Gleaming Silver Vintage Airstream TACO TRAILER in patio courtyard gap! =====
    tx, ty = 588.0, gy + 1.0
    c.ellipse("ground_surface", tx + 4, ty + 3, 52, 5.4, "#3A3034", a=0.22)
    c.path(
        "near_street",
        f"M{_r(tx - 50)},{_r(ty - 7)}Q{_r(tx - 52)},{_r(ty - 42)},{_r(tx - 26)},{_r(ty - 42)}"
        f"L{_r(tx + 26)},{_r(ty - 42)}Q{_r(tx + 52)},{_r(ty - 42)},{_r(tx + 50)},{_r(ty - 7)}Z",
        grad=lin_grad(tx, ty - 42, tx, ty - 7, "#EFF4F6", "#9DA8B0"),
    )
    # Coral accent retro stripe & rounded aluminum gleam
    c.rect("near_street", tx - 48, ty - 18, 96, 3.2, "#E45E48")
    # Serving window + striped awning hatch clearly ABOVE the glowing opening!
    c.rect("near_street", tx - 28, ty - 31, 42, 13, "#2E2628")
    c.rect("lit_night", tx - 26, ty - 29, 38, 11, "#FFD47E", a=0.92)
    c.scalloped_awning("near_street", tx - 32, ty - 39, 50, 7.5, 6, "#E45E48", "#FAF2E2", "#2C2026")
    # Dual trailer wheels
    c.ellipse("near_street", tx - 10, ty - 5.5, 5.6, 5.6, "#2A282C")
    c.ellipse("near_street", tx - 10, ty - 5.5, 2.3, 2.3, "#E2E6E8")
    c.ellipse("near_street", tx + 12, ty - 5.5, 5.6, 5.6, "#2A282C")
    c.ellipse("near_street", tx + 12, ty - 5.5, 2.3, 2.3, "#E2E6E8")
    c.glow_halo(tx - 7, ty - 23, 20, "#FFD882", "#EA8838", 0.46)
    # Tiny chalkboard A-frame menu beside Airstream trailer!
    ax = tx - 44.0
    c.poly("near_street", [(ax - 4, ty), (ax + 2, ty - 14), (ax + 8, ty)], "#363638")
    c.rect("near_street", ax, ty - 9, 4.2, 1.0, "#F6E8CA")
    c.rect("near_street", ax - 0.5, ty - 6, 5.2, 1.0, "#E8986E")

    # ===== Right: Mid-Century Sage-Mint Hotel / Music Club w/ Retro Vertical Marquee! =====
    rx, ry, rw = 672.0, 112.0, 276.0
    c.poly("mid_architecture", [(rx - 12, ry + 6), (rx, ry), (rx, gy), (rx - 12, gy)], "#7B988C")
    c.rect("mid_architecture", rx, ry, rw, gy - ry, grad=lin_grad(rx, ry, rx + rw, ry, "#A8C6B8", "#7E9E92"))
    # Horizontal mid-century cedar louver breeze-screen panel
    c.rect("mid_architecture", rx + 18, ry + 18, 96, 44, "#4A3A30")
    for ly_s in range(int(ry + 22), int(ry + 60), 5):
        c.rect("mid_architecture", rx + 20, ly_s, 92, 2.4, "#C29264")
    # Iconic cantilevered retro vertical MARQUEE blade sign!
    mx, my = rx - 24.0, ry - 12.0
    c.rect("mid_architecture", rx - 4, my + 24, 6.0, 3.0, "#383436")
    c.rect("mid_architecture", rx - 4, my + 56, 6.0, 3.0, "#383436")
    c.rect("mid_architecture", mx, my, 24, 86, "#E25648", rx=3.5)
    c.rect("mid_architecture", mx + 3, my + 3, 18, 80, "#FAF2E2", rx=2.2)
    for dy_m in range(int(my + 10), int(my + 76), 13):
        c.rect("mid_architecture", mx + 7, dy_m, 10, 6.5, "#2C6E76", rx=1.0)
        c.ellipse("lit_night", mx + 1.5, dy_m + 3, 1.5, 1.5, "#FFF4C0")
        c.ellipse("lit_night", mx + 22.5, dy_m + 3, 1.5, 1.5, "#FFF4C0")
    c.glow_halo(mx + 12, my + 42, 34, "#FFAE84", "#E85648", 0.44)
    # Right club awning & glowing storefront arches
    c.cornice_dentils("mid_architecture", rx, ry - 1, rw, 5.2, "#EFE4D2", "#FFF8EC", "#3E524C")
    c.scalloped_awning("mid_architecture", rx + 18, gy - 46, 236, 12, 14, "#2B7078", "#FAF2E2", "#261E24")
    for wx in (rx + 132, rx + 200):
        c.rect("mid_architecture", wx, ry + 20, 48, 34, "#344650")
        c.rect("lit_night", wx + 2, ry + 22, 44, 30, "#FFD47E", a=0.90)
        c.rect("lit_night", wx + 23.5, ry + 22, 1.2, 30, "#4A362E")
    for ax_r in (rx + 28, rx + 124, rx + 196):
        aw_r = 78 if ax_r < rx + 100 else 56
        c.rect("mid_architecture", ax_r, gy - 34, aw_r, 34, "#2E2626")
        c.rect("lit_night", ax_r + 2, gy - 32, aw_r - 4, 32, "#FFD278", a=0.92)


def _draw_soco_avenue_oaks_and_lights(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Pale Texas Limestone Sidewalk + Wide SoCo Asphalt Avenue with Crosswalk! =====
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 30, grad=lin_grad(0, gy, 0, gy + 28, "#DFD4C4", "#C2B6A6"))
    for sx in range(44, 940, 68):
        c.beam("ground_surface", sx, gy - 2, sx - 12, gy + 28, 1.0, "#9E9284", a=0.32)
    c.rect("ground_surface", 0, gy + 27, PLACE_VB_W, 4.5, "#6E6662")
    c.rect("ground_surface", 0, gy + 31.5, PLACE_VB_W, 56, grad=lin_grad(0, gy + 31, 0, 320, "#4A4652", "#34323E"))
    for cx_w in range(288, 682, 44):
        dx = (cx_w - 480.0) * 0.22
        c.poly("ground_surface", [(cx_w, gy + 38), (cx_w + 22, gy + 38), (cx_w + 26 + dx, gy + 66), (cx_w - 2 + dx, gy + 66)], "#EFE8DC", a=0.72)

    # ===== Texas Live Oak flanking left side of Capitol vista + Potted Cacti =====
    c.botanical_tree(
        tx=346,
        gy=gy + 2,
        height=148,
        crown_rx=52,
        crown_ry=38,
        deep_col="#224432",
        mid_col="#3D6844",
        hi_col="#769452",
        rim_col="#EFC476",
        bark_dark="#44342C",
        bark_lit="#7C6456",
        seed=6,
        bounce_glow=True,
    )
    # Overhead patio Edison bulbs draped from Boot Shop to Airstream/Hotel!
    c.cable_quad("near_street", 286, 152, 480, 174, 650, 148, 0.9, "#362C30")
    for i in range(9):
        t = (i + 1) / 10.0
        mt = 1.0 - t
        fx_l = mt * mt * 286 + 2 * mt * t * 480 + t * t * 650
        fy_l = mt * mt * 152 + 2 * mt * t * 174 + t * t * 148 + 1.4
        c.ellipse("lit_night", fx_l, fy_l, 2.0, 2.2, "#FFF2BA")
        c.glow_halo(fx_l, fy_l, 11, "#FFD67E", "#EA8838", 0.50)

    # Terracotta potted prickly-pear cacti flanking Hotel entrance
    for px_p in (664.0, 916.0):
        c.poly("near_street", [(px_p - 10, gy - 12), (px_p + 10, gy - 12), (px_p + 7.2, gy + 1), (px_p - 7.2, gy + 1)], "#C46244")
        c.ellipse("near_street", px_p, gy - 19, 5.2, 7.6, "#3F7248")
        c.ellipse("near_street", px_p - 6.5, gy - 26, 4.2, 6.2, "#4B8254")
        c.ellipse("near_street", px_p + 6.5, gy - 27, 4.0, 6.0, "#386842")


def build_south_congress() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="us/austin/south_congress",
        name="South Congress",
        subtitle="SoCo · Capitol Vista · Austin",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_capitol_vista(c)
    _draw_boot_shop_left(c)
    _draw_taco_trailer_and_hotel_right(c)
    _draw_soco_avenue_oaks_and_lights(c)
    return c.to_scene_dict()
