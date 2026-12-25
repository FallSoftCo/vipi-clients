"""#026 Cambridge (Harvard Yard / Brattle St), MA — v6.1 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x collegiate New England autumn editorial craft:
  - Crisp golden-rose autumn sky framing wide leafy Harvard Yard lawns & crimson-gold maples
  - Star hero landmark centered across the Yard:
    * IVY-DRAPED GEORGIAN RED-BRICK ACADEMIC HALL with slate hipped roof, gabled dormers,
      white wood bell cupola + gilded weathervane finial, tall glowing arched study windows,
      flanking chimneys & cascading autumn ivy!
    * Iconic wrought-iron & brick CEREMONIAL YARD GATE (red-brick piers w/ carved white stone
      ball finials, arched scrollwork iron arch & gilded shield crest!)
  - Left: Cozy Georgian brick student hall w/ white cornices & warm amber reading-room lights
  - Right: Historic cream-clapboard Brattle St. bookshop & café w/ hunter-green striped awning
    & glowing book-spine windows
  - Foreground wide red-brick Yard walkways cutting across lush autumn turf (ZERO endless flat
    brick grid!), campus steel bike rack w/ two commuter bikes, wooden bench, acorn globe
    Yard lamps, fiery crimson/gold autumn maples & organic fallen leaf scatter!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, mix
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas, _scallop_cloud_path


def _georgian_window(c: PlaceSceneCanvas, wx: float, wy: float, w: float, h: float, arch: bool = False) -> None:
    """Collegiate Georgian window with crisp white lintel/sill & 6-over-6 muntins preserved at night."""
    c.rect("mid_architecture", wx - 1.6, wy - 3.0, w + 3.2, 3.0, "#F2EAE0")
    c.rect("mid_architecture", wx - 1.6, wy + h, w + 3.2, 2.4, "#E6DCD0")
    if arch:
        c.arch_win("mid_architecture", wx, wy, w, h, "#2F3D48")
        c.arch_win("lit_night", wx + 1, wy + 1, w - 2, h - 2, "#FFD278", a=0.92)
    else:
        c.rect("mid_architecture", wx, wy, w, h, "#2F3D48")
        c.rect("lit_night", wx + 1, wy + 1, w - 2, h - 2, "#FFD278", a=0.92)
    for l_n in ("mid_architecture", "lit_night"):
        c.rect(l_n, wx + w * 0.5 - 0.5, wy + 1, 1.0, h - 2, "#F6EFE4", a=0.88)
        c.rect(l_n, wx + 1, wy + h * 0.36, w - 2, 1.0, "#F6EFE4", a=0.85)
        c.rect(l_n, wx + 1, wy + h * 0.68, w - 2, 1.0, "#F6EFE4", a=0.85)


def _draw_sky_and_georgian_hall(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 18, PLACE_VB_W, 184, grad=lin_grad(0, 18, 0, 202, "#E89B82", "#FFE6BA", 0.0, 0.72))
    c.cirrus_streak(196, 26, 198, 4.0, "#FFE4CA", 0.28)
    c.cirrus_streak(712, 22, 186, 3.6, "#FCD4CA", 0.28)
    c.cumulus_bank(156, 56, 212, 22, "#9886AA", "#D4969E", "#FDE0BA", a=0.38, seed=3)
    c.cumulus_bank(792, 52, 226, 24, "#8E7CA2", "#CE8E9A", "#FCD8B2", a=0.38, seed=8)

    # ===== Hero Center Landmark: Ivy-Draped Georgian Red-Brick Academic Hall =====
    hx, hy, hw = 304.0, 118.0, 352.0
    # Tall flanking Georgian red-brick chimney stacks w/ white stone caps
    for chx in (hx + 34, hx + hw - 52):
        c.rect("mid_landmark", chx, hy - 42, 18, 46, "#9A4234")
        c.rect("mid_landmark", chx - 2, hy - 44, 22, 4.0, "#EDE4D4")
    # Slate hipped roof & 4 crisp white gabled dormers
    c.poly("mid_landmark", [(hx - 8, hy + 2), (hx + 24, hy - 26), (hx + hw - 24, hy - 26), (hx + hw + 8, hy + 2)], "#3B4552")
    for dx in (hx + 66, hx + 124, hx + 228, hx + 286):
        c.poly("mid_landmark", [(dx - 11, hy - 6), (dx, hy - 20), (dx + 11, hy - 6)], "#F2EAE0")
        c.rect("mid_landmark", dx - 8, hy - 6, 16, 8, "#F2EAE0")
        c.rect("mid_landmark", dx - 5, hy - 4, 10, 6, "#323E4A")
        c.rect("lit_night", dx - 4, hy - 3, 8, 5, "#FFD278", a=0.90)
    # Iconic White-Painted Collegiate Bell Cupola + Gilded Dome & Spire!
    cx = hx + hw * 0.5
    c.rect("mid_landmark", cx - 22, hy - 38, 44, 14, "#F2EAE0")
    c.rect("mid_landmark", cx - 16, hy - 62, 32, 24, "#FAF2E4")
    for px_c in (cx - 12, cx - 4, cx + 4, cx + 12):
        c.rect("mid_landmark", px_c - 1.2, hy - 60, 2.4, 20, "#D6CCC0")
    c.arch_win("mid_landmark", cx - 6, hy - 56, 12, 14, "#384048")
    c.path("mid_landmark", f"M{_r(cx - 14)},{_r(hy - 62)}Q{_r(cx)},{_r(hy - 84)},{_r(cx + 14)},{_r(hy - 62)}Z", grad=lin_grad(cx - 14, hy - 84, cx + 14, hy - 62, "#FFE87A", "#C48B22"))
    c.rect("mid_landmark", cx - 0.9, hy - 90, 1.8, 12, "#F4CE5C")
    c.ellipse("mid_landmark", cx, hy - 90, 2.0, 2.0, "#FFE47A")
    c.glow_halo(cx, hy - 70, 26, "#FFE68E", "#EA9A34", 0.40)

    # Main Georgian red-brick facade w/ classical pedimented entry & subtle masonry patches
    c.rect("mid_architecture", hx, hy, hw, gy - hy, grad=lin_grad(hx, hy, hx + hw, hy, "#BC5642", "#9A4234"))
    for bi in range(12):
        bx_p = hx + 14 + ((bi * 47) % int(hw - 42))
        by_p = hy + 12 + ((bi * 29) % int(gy - hy - 36))
        c.rect("mid_architecture", bx_p, by_p, 18, 4.8, "#CD6B56" if bi % 2 == 0 else "#863428", a=0.45)
    c.cornice_dentils("mid_architecture", hx, hy - 1, hw, 5.2, "#F2EAE0", "#FFF8EC", "#4E2420")
    # Center projecting classical pediment & white pilasters
    c.poly("mid_architecture", [(cx - 56, hy + 2), (cx, hy - 22), (cx + 56, hy + 2)], "#F4ECE0")
    c.rect("mid_architecture", cx - 48, hy + 2, 96, gy - hy - 2, grad=lin_grad(cx - 48, hy, cx + 48, hy, "#B44F3D", "#943E30"))
    for px_p in (cx - 46, cx - 22, cx + 22, cx + 46):
        c.rect("mid_architecture", px_p - 2.6, hy + 4, 5.2, gy - hy - 6, "#F2EAE0")
    # Tall arched Georgian study windows across both stories
    for wx in (hx + 28, hx + 68, hx + 108, cx - 10, hx + 224, hx + 264, hx + 304):
        _georgian_window(c, wx, hy + 18, 20, 28, arch=(wx == cx - 10))
        if wx != cx - 10:
            _georgian_window(c, wx, hy + 62, 20, 28)
    # Main arched mahogany Yard entry portal
    c.arch_win("mid_architecture", cx - 14, gy - 44, 28, 44, "#3A2824")
    c.arch_win("lit_night", cx - 11, gy - 41, 22, 41, "#FFD278", a=0.58)
    c.rect("mid_architecture", cx - 0.9, gy - 41, 1.8, 41, "#2A1C18")

    # Cascading autumn crimson-emerald ivy draping Georgian brick corners!
    for side_x, sd in [(hx + 10, 2), (hx + hw - 10, 9)]:
        for oy, w_i, h_i, col in [(hy + 26, 30, 22, "#2F5B3A"), (hy + 48, 26, 20, "#9E3426"), (hy + 68, 24, 18, "#D4642C"), (hy + 86, 20, 16, "#386842")]:
            c.path("mid_architecture", _scallop_cloud_path(side_x, oy, w_i, h_i, lobes=5, seed=sd + int(oy)), fill=col)


def _draw_side_buildings_and_gate(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Left: Classic Georgian Dorm Hall =====
    lx, ly, lw = 12.0, 132.0, 174.0
    c.rect("mid_architecture", lx, ly, lw, gy - ly, grad=lin_grad(lx, ly, lx + lw, ly, "#AD4A3A", "#8C3A2E"))
    c.poly("mid_architecture", [(lx - 4, ly + 2), (lx + 10, ly - 16), (lx + lw - 10, ly - 16), (lx + lw + 4, ly + 2)], "#3C4652")
    c.cornice_dentils("mid_architecture", lx, ly - 1, lw, 4.8, "#F2EAE0", "#FFF8EC", "#4E2420")
    for wx in (lx + 24, lx + 74, lx + 124):
        _georgian_window(c, wx, ly + 18, 20, 26)
        _georgian_window(c, wx, ly + 56, 20, 26)

    # ===== Right: Cream-Clapboard Brattle St. Bookshop & Café =====
    rx, ry, rw = 768.0, 128.0, 182.0
    c.rect("mid_architecture", rx, ry, rw, gy - ry, grad=lin_grad(rx, ry, rx + rw, ry, "#F6ECDC", "#DDD0B8"))
    for py in range(int(ry) + 8, int(gy - 44), 6):
        c.rect("mid_architecture", rx, py, rw, 0.9, "#C2B094", a=0.28)
    c.poly("mid_architecture", [(rx - 6, ry + 2), (rx + 12, ry - 18), (rx + rw - 12, ry - 18), (rx + rw + 6, ry + 2)], "#3D464C")
    c.cornice_dentils("mid_architecture", rx, ry - 1, rw, 4.8, "#EAE0CC", "#FFF8EC", "#5A4634")
    for wx in (rx + 26, rx + 78, rx + 130):
        _georgian_window(c, wx, ry + 18, 20, 26)
    c.scalloped_awning("mid_architecture", rx + 14, gy - 44, 154, 12, 10, "#2A5842", "#FAF2E2", "#242022")
    c.rect("mid_architecture", rx + 22, gy - 32, 92, 32, "#2E2626")
    c.rect("lit_night", rx + 24, gy - 30, 88, 30, "#FFD47E", a=0.90)
    # Colorful book spine silhouettes inside bookshop bay!
    for bi in range(11):
        bh_b = 11 + ((bi * 5) % 6)
        bcol = ["#A83A36", "#2E6A74", "#DCA438", "#4A7848", "#6C4C78"][bi % 5]
        c.rect("mid_architecture", rx + 30 + bi * 7.2, gy - 6 - bh_b, 5.4, bh_b, bcol, a=0.88)
        c.rect("lit_night", rx + 30 + bi * 7.2, gy - 6 - bh_b, 5.4, bh_b, bcol, a=0.55)
    c.rect("mid_architecture", rx + 126, gy - 32, 28, 32, "#284E3C")
    c.rect("mid_architecture", rx + 130, gy - 28, 20, 14, "#384650")
    c.rect("lit_night", rx + 130, gy - 28, 20, 14, "#FFD480", a=0.90)

    # ===== Iconic Brick & Wrought-Iron CEREMONIAL YARD GATE (Johnston Gate vibe!) =====
    for gpx in (282.0, 678.0):
        c.rect("near_street", gpx - 10, gy - 54, 20, 56, grad=lin_grad(gpx - 10, gy, gpx + 10, gy, "#B65240", "#8B3B2E"))
        c.rect("near_street", gpx - 12, gy - 58, 24, 5.0, "#EFE6D4")
        c.ellipse("near_street", gpx, gy - 62, 5.5, 5.5, "#F2EAE0")  # carved limestone ball finial!
    # Low flanking brick fence walls & wrought-iron vertical picket bars
    for x0, x1 in [(194, 272), (688, 764)]:
        c.rect("near_street", x0, gy - 14, x1 - x0, 16, "#9C4436")
        c.rect("near_street", x0, gy - 16, x1 - x0, 2.6, "#EFE6D4")
        c.rect("near_street", x0, gy - 36, x1 - x0, 1.8, "#26282C")
        for px_i in range(x0 + 6, x1, 8):
            c.rect("near_street", px_i, gy - 36, 1.4, 20, "#26282C")
    # Decorative wrought-iron lantern sconces on gate piers
    for gpx in (282.0, 678.0):
        c.rect("near_street", gpx - 3.2, gy - 48, 6.4, 8.6, "#28282C", rx=0.8)
        c.rect("lit_night", gpx - 2.0, gy - 46.5, 4.0, 5.6, "#FFF2B8")
        c.glow_halo(gpx, gy - 44, 20, "#FFD880", "#E88E34", 0.50)


def _draw_yard_lawn_bikes_and_maples(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Wide Autumn Collegiate Lawn + Central Red-Brick Yard Walkway (ZERO endless brick grid!) =====
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 92, grad=lin_grad(0, gy, 0, gy + 92, "#5E7B44", "#445E34"))
    # Perspective red-brick central walkway cutting through Harvard Yard turf
    c.poly("ground_surface", [(330, gy - 2), (630, gy - 2), (760, 320), (200, 320)], grad=lin_grad(480, gy, 480, 320, "#B86652", "#8E4A3B"))
    for row in range(6):
        ry = gy + 4 + row * 14.5
        frac = row / 6.0
        xl = 330.0 - frac * 110.0
        xr = 630.0 + frac * 110.0
        c.rect("ground_surface", xl, ry, xr - xl, 1.0, "#70362B", a=0.28)
    # Crosswise foreground brick sidewalk strip for walking friends
    c.rect("ground_surface", 0, gy + 24, PLACE_VB_W, 24, grad=lin_grad(0, gy + 24, 0, gy + 48, "#C2705A", "#9E5240"))

    # Classic green Harvard Yard wooden bench on left lawn verge
    bnx = 132.0
    c.rect("near_street", bnx - 22, gy - 10, 44, 3.0, "#2E5A46", rx=0.6)
    c.rect("near_street", bnx - 22, gy - 5, 44, 2.8, "#254A38", rx=0.6)
    c.rect("near_street", bnx - 18, gy - 12, 2.4, 13, "#2A2E30")
    c.rect("near_street", bnx + 15.6, gy - 12, 2.4, 13, "#2A2E30")

    # Steel campus bike rack w/ parked commuter bicycle unobstructed outside Brattle St. bookshop!
    bx_r = 858.0
    for ho in (-12, 0, 12):
        c.rect("near_street", bx_r + ho - 3.5, gy - 12, 1.4, 13, "#3A3E44")
        c.rect("near_street", bx_r + ho + 2.1, gy - 12, 1.4, 13, "#3A3E44")
        c.rect("near_street", bx_r + ho - 3.5, gy - 13, 7.0, 1.6, "#3A3E44", rx=0.6)
    # Parked teal bike leaning on rack
    bkx, bky = bx_r - 2.0, gy + 2.0
    for wx_b in (bkx - 10, bkx + 10):
        c.ellipse("near_street", wx_b, bky - 6.0, 6.2, 6.2, "#323438")
        c.ellipse("near_street", wx_b, bky - 6.0, 4.4, 4.4, "#EDE0CE")
    c.beam("near_street", bkx - 10, bky - 6, bkx - 1, bky - 13, 1.4, "#2F7E84")
    c.beam("near_street", bkx - 1, bky - 13, bkx + 7, bky - 14, 1.4, "#2F7E84")
    c.beam("near_street", bkx + 7, bky - 14, bkx + 10, bky - 6, 1.4, "#2F7E84")
    c.rect("near_street", bkx - 4.8, bky - 15.2, 5.2, 2.0, "#7E5236", rx=0.8)

    # ===== Towering Fiery Crimson & Gold Sugar Maples Framing the Yard! =====
    c.botanical_tree(
        tx=234,
        gy=gy + 2,
        height=160,
        crown_rx=54,
        crown_ry=42,
        deep_col="#7C2824",
        mid_col="#B8442E",
        hi_col="#E48436",
        rim_col="#F8CE6E",
        bark_dark="#3E302C",
        bark_lit="#745E52",
        seed=4,
        bounce_glow=True,
    )
    c.botanical_tree(
        tx=728,
        gy=gy + 2,
        height=158,
        crown_rx=52,
        crown_ry=40,
        deep_col="#6E3A1E",
        mid_col="#C26E2A",
        hi_col="#E8A438",
        rim_col="#FBE082",
        bark_dark="#3E302C",
        bark_lit="#745E52",
        seed=10,
        bounce_glow=True,
    )
    # Organic fallen crimson & gold maple leaf scatter across lawn & brick!
    for i in range(44):
        px = 42 + ((i * 83 + i * i * 7) % 876)
        py = gy + 2 + ((i * 29 + i * i * 5) % 68)
        col = "#D44834" if i % 3 == 0 else ("#E8A434" if i % 3 == 1 else "#A82C26")
        c.ellipse("ground_surface", px, py, 2.6 + (i % 2), 1.1, col, a=0.82)


def build_cambridge() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="us/boston/cambridge",
        name="Cambridge",
        subtitle="Harvard Yard · Brattle St · MA",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_georgian_hall(c)
    _draw_side_buildings_and_gate(c)
    _draw_yard_lawn_bikes_and_maples(c)
    return c.to_scene_dict()
