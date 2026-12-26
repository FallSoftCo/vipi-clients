"""#070 San Francisco · Hayes Valley — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Patricia's Green & Axial City Hall Dome (shard-02!):
  - Luminous golden-lavender SF Civic Center dusk w/ sun shafts, wispy fog,
    crescent moon, drifting gulls & 32 Blue Hour twilight stars
  - HERO Axial Landmark (cx=480): Monumental Beaux-Arts SAN FRANCISCO CITY HALL
    (limestone Corinthian colonnade, carved pediment, drum windows, ribbed
    patina-verdigris dome w/ gilded Baroque ribs & glowing gold cupola lantern!)
  - Left Streetscape: Edwardian cream & slate-blue bay-window flats w/ wrought
    iron Juliet balconies & teal patisserie + modern cedar-slat & blackened-steel
    Hayes Street DESIGN GALLERY (ceramic vases, pendants & rooftop terrace!)
  - Right Streetscape: Patricia's Green stacked corrugated SHIPPING-CONTAINER
    BIERGARTEN CAFÉ (warm wood deck, Edison string festoons, brass espresso bar
    & picnic benches!) + sage-ochre Victorian BOOK & FLOWER SHOP (flower buckets
    & bookshelves crisp in both Golden Hour & Blue Hour!)
  - Street & Park: Patricia's Green lawn bands, brushed-copper kinetic wave
    sculpture, magnolia & olive trees framing City Hall, vintage acorn lamps,
    commuter bicycle & granite pavement (660 flecks)!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_city_hall(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 182, grad=lin_grad(0, 0, 0, 182, "#2A3264", "#FFBC8F", 0.0, 0.92))
    c.rect("sky_haze", 0, 62, PLACE_VB_W, 120, grad=lin_grad(0, 62, 0, 182, "#DA7576", "#FFE2A8", 0.0, 0.34))
    c.ellipse("sky_haze", 480, 124, 190, 122, grad=rad_grad(480, 124, 190, "#FFF5D6", "#E88266", 0.50, 0.0))
    for sx, sw, tilt, a0 in [(384, 48, -22, 0.08), (480, 92, 0, 0.11), (576, 48, 22, 0.08)]:
        c.poly(
            "sky_haze",
            [(sx - sw * 0.5, 178), (sx + sw * 0.5, 178), (sx + sw * 0.5 + tilt + 34, 0), (sx - sw * 0.5 + tilt - 34, 0)],
            grad=lin_grad(sx, 178, sx + tilt, 0, "#FFE6BA", "#FFE6BA", a0, 0.0),
        )
    c.cirrus_streak(188, 22, 188, 3.0, "#FFE6D0", 0.30)
    c.cirrus_streak(730, 20, 196, 3.2, "#F2C6D8", 0.28)
    c.cumulus_bank(330, 46, 152, 14, "#686298", "#C8849A", "#FFE0BA", a=0.38, seed=23)
    c.cumulus_bank(658, 42, 158, 14, "#5E5A90", "#BC7E94", "#FAD6B4", a=0.34, seed=47)
    mx, my = 892.0, 22.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}"
        f"Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF5D8",
        a=0.92,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    for bx, by, s in [(408, 48, 0.64), (432, 40, 0.52), (538, 44, 0.62)]:
        c.path(
            "sky_haze",
            f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.4 * s)}"
            f"Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}"
            f"Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z",
            "#3B2E46",
            a=0.68,
        )
    for i in range(32):
        sx = 22 + ((i * 211 + (i % 5) * 49 + 13) % 916)
        sy = 7 + ((i * 39 + (i // 3) * 19 + (i % 7) * 5) % 48)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.82 if i % 2 else 0.48)

    # Civic Center background silhouettes + soft wispy fog across base!
    for tx, ty, tw, col in [(362, 134, 34, "#747892"), (564, 130, 38, "#6A6E88"), (396, 146, 26, "#868A9E"), (538, 146, 28, "#7C8094")]:
        c.rect("far_horizon", tx, ty, tw, gy - ty, col, a=0.86)
        for wy in range(ty + 8, int(gy) - 24, 9):
            for wx in range(tx + 5, tx + tw - 6, 8):
                if (wx + wy) % 3:
                    c.rect("lit_night", wx, wy, 3.0, 4.0, "#FFE4A6", a=0.52)
    c.cirrus_streak(480, 152, 232, 6.0, "#F6F0EC", 0.22)

    # HERO AXIAL LANDMARK: Beaux-Arts SAN FRANCISCO CITY HALL (cx=480, green-and-gold dome!)
    cx, base_y = 480.0, gy - 4.0
    # Wide granite base facade + side wings + rusticated plinth
    c.rect("mid_landmark", cx - 78, base_y - 52, 156, 52, grad=lin_grad(cx - 78, base_y - 52, cx + 78, base_y - 52, "#F0E8DA", "#C9C1B2"))
    for bi in range(44):
        c.rect("mid_landmark", cx - 74 + ((bi * 31) % 146), base_y - 48 + ((bi * 13) % 42), 3.6, 1.2, "#A8A090", a=0.28)
    c.rect("mid_landmark", cx - 80, base_y - 54, 160, 3.4, "#DCD4C4")
    c.rect("mid_landmark", cx - 78, base_y - 12, 156, 12, "#BDB5A6")
    # Arched ground & upper granite bays on left & right wings
    for wx in [cx - 68, cx - 54, cx - 40, cx + 32, cx + 46, cx + 60]:
        c.rect("mid_landmark", wx, base_y - 44, 7.6, 16, "#4A5260", rx=3.2)
        c.rect("lit_night", wx + 0.9, base_y - 42.8, 5.8, 13.8, "#FFE4A2", a=0.80)
        c.rect("mid_landmark", wx, base_y - 24, 7.6, 12, "#404854", rx=1.2)
        c.rect("lit_night", wx + 0.9, base_y - 23, 5.8, 10, "#FFDFA0", a=0.74)
    # Central projecting Corinthian portico + carved pediment + deep shadow recess + fluted columns!
    c.rect("mid_landmark", cx - 28, base_y - 56, 56, 56, "#E6DEC8")
    c.poly("mid_landmark", [(cx - 32, base_y - 56), (cx, base_y - 72), (cx + 32, base_y - 56)], "#EFE8DA")
    c.poly("mid_landmark", [(cx - 26, base_y - 57), (cx, base_y - 68), (cx + 26, base_y - 57)], "#C4BCB0")
    c.rect("mid_landmark", cx - 25, base_y - 55, 50, 44, "#8E877D")
    for ox in (-21, -12.6, -4.2, 4.2, 12.6, 21):
        c.rect("mid_landmark", cx + ox - 2.2, base_y - 55, 4.4, 44, "#FAF4E8")
        c.rect("mid_landmark", cx + ox + 0.8, base_y - 55, 1.4, 44, "#B5AC9C")
        c.rect("mid_landmark", cx + ox - 3.0, base_y - 56, 6.0, 2.4, "#DFD7C8")
        c.rect("mid_landmark", cx + ox - 2.8, base_y - 13, 5.6, 2.4, "#DFD7C8")
    c.rect("mid_landmark", cx - 9, base_y - 28, 18, 17, "#2E3642", rx=2.0)
    c.rect("lit_night", cx - 7.5, base_y - 26.5, 15, 14.5, "#FFE6A4", a=0.86)
    # Flanking Beaux-Arts stone parapet urns & gilded frieze trim!
    for ux in (cx - 74, cx + 74):
        c.rect("mid_landmark", ux - 2.6, base_y - 60, 5.2, 6.0, "#EFE8DA")
        c.ellipse("mid_landmark", ux, base_y - 62, 4.0, 2.6, "#DCD4C4")
    c.rect("mid_landmark", cx - 80, base_y - 55.2, 160, 1.4, "#DFB858", a=0.72)
    # Stepped granite drum colonnade w/ glowing arched clerestory!
    c.rect("mid_landmark", cx - 32, base_y - 84, 64, 15, "#DCD4C4")
    c.rect("mid_landmark", cx - 34, base_y - 86, 68, 3.2, "#F2EBE0")
    c.rect("mid_landmark", cx - 26, base_y - 108, 52, 23, grad=lin_grad(cx - 26, base_y - 108, cx + 26, base_y - 108, "#F2EBE0", "#C4BCA8"))
    for ox in range(-22, 24, 7):
        c.rect("mid_landmark", cx + ox - 1.3, base_y - 106, 2.6, 19, "#FAF4E8")
        if ox < 20:
            c.rect("mid_landmark", cx + ox + 1.8, base_y - 103, 3.2, 13, "#4A5860", rx=1.4)
            c.rect("lit_night", cx + ox + 2.2, base_y - 102, 2.4, 11.2, "#FFE4A2", a=0.82)
    c.rect("mid_landmark", cx - 28, base_y - 110, 56, 3.4, "#EFE8DA")
    # ICONIC Patina-Verdigris Ribbed DOME w/ Gilded Baroque Stripes & Gold Cupola Lantern!
    c.path("mid_landmark", f"M{_r(cx - 24)},{_r(base_y - 110)}Q{_r(cx - 24)},{_r(base_y - 148)},{_r(cx)},{_r(base_y - 150)}Q{_r(cx + 24)},{_r(base_y - 148)},{_r(cx + 24)},{_r(base_y - 110)}Z", "#4D8276")
    c.path("mid_landmark", f"M{_r(cx - 24)},{_r(base_y - 110)}Q{_r(cx - 24)},{_r(base_y - 148)},{_r(cx)},{_r(base_y - 150)}L{_r(cx)},{_r(base_y - 110)}Z", "#6EA496")
    for ox in (-16, -8, 0, 8, 16):
        c.cable_quad("mid_landmark", cx + ox, base_y - 110, cx + ox * 0.72, base_y - 134, cx + ox * 0.14, base_y - 149, 1.4, "#E2B952", steps=10)
        c.cable_quad("lit_night", cx + ox, base_y - 110, cx + ox * 0.72, base_y - 134, cx + ox * 0.14, base_y - 149, 1.4, "#FFE07E", steps=10)
    # Lantern cupola + gilded spire finial + warm civic uplight halo
    c.rect("mid_landmark", cx - 6.8, base_y - 163, 13.6, 13.5, "#6AA092")
    c.rect("lit_night", cx - 4.4, base_y - 160, 8.8, 8.5, "#FFE8A8", a=0.88)
    c.path("mid_landmark", f"M{_r(cx - 7.4)},{_r(base_y - 163)}Q{_r(cx)},{_r(base_y - 175)},{_r(cx + 7.4)},{_r(base_y - 163)}Z", "#E2B952")
    c.rect("mid_landmark", cx - 0.9, base_y - 183, 1.8, 10, "#F0CA64")
    c.glow_halo(cx, base_y - 136, 30, "#FFEAB2", "#8ECAC0", 0.24)
    # Green Patricia's Green lawn apron directly framing City Hall base
    c.rect("mid_landmark", cx - 96, base_y - 5, 192, 6.2, "#467048")


def _draw_left_edwardian_and_design_gallery(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Cream & Slate-Blue EDWARDIAN FLATS w/ Patisserie (x=8..150)
    ex, ew, etop = 8.0, 142.0, 94.0
    c.rect("mid_architecture", ex, etop, ew, gy - etop, grad=lin_grad(ex, etop, ex + ew, etop, "#ECE2CE", "#CFC4B0"))
    for fi in range(68):
        c.rect("mid_architecture", ex + 4 + ((fi * 31) % 134), etop + 6 + ((fi * 17) % 130), 4.0, 1.3, "#FFF8EC" if fi % 2 else "#A49884", a=0.28)
    c.cornice_dentils("mid_architecture", ex - 2, etop - 4, ew + 4, 7.2, "#5E7B8C", "#DCE6EC", "#3C5260")
    c.rect("mid_architecture", ex - 2, etop - 10, ew + 4, 6.0, "#3D5564")
    # Curved bow-front bay windows & wrought-iron Juliet balconies
    for fl_y in (etop + 16, etop + 56):
        for bx in (ex + 16, ex + 82):
            c.rect("mid_architecture", bx - 2, fl_y - 2.4, 46, 2.8, "#5E7B8C")
            c.rect("mid_architecture", bx, fl_y, 42, 30, "#6E8B9C")
            for wx in (bx + 4, bx + 22):
                c.rect("mid_architecture", wx, fl_y + 3, 15.5, 24, "#242A32")
                c.rect("lit_night", wx + 1.0, fl_y + 4.0, 13.5, 22, "#FFE29C", a=0.82)
                c.rect("lit_night", wx + 7.2, fl_y + 3, 0.9, 24, "#362826", a=0.88)
            # Subtle iron Juliet rail across sill
            c.rect("mid_architecture", bx + 2, fl_y + 24, 38, 1.2, "#242A30")
            for ri in range(bx_i := int(bx) + 6, int(bx) + 38, 6):
                c.rect("mid_architecture", ri, fl_y + 24, 1.0, 6, "#242A30")
    # Ground-floor teal artisan PATISSERIE w/ glowing pastry counter!
    c.rect("mid_architecture", ex + 10, gy - 54, ew - 20, 54, "#222424")
    c.rect("mid_architecture", ex + 12, gy - 52, ew - 24, 38, "#564234", a=0.72)
    c.rect("lit_night", ex + 12, gy - 52, ew - 24, 38, "#FFD888", a=0.82)
    for pi in range(5):
        px_c = ex + 26 + pi * 14
        col_p = ["#D8824C", "#F2C678", "#C86258", "#E8AE62", "#A86644"][pi]
        c.ellipse("mid_architecture", px_c, gy - 22, 4.4, 2.8, col_p)
        c.ellipse("lit_night", px_c, gy - 22, 4.4, 2.8, col_p, a=0.90)
    c.rect("mid_architecture", ex + 12, gy - 14, ew - 24, 14, "#3B646C")
    c.rect("lit_night", ex + 12, gy - 14, ew - 24, 14, "#2C4D54", a=0.92)
    c.rect("mid_architecture", ex + 102, gy - 50, 22, 50, "#2E4A52")
    c.rect("lit_night", ex + 105, gy - 46, 16, 26, "#FFE6A4", a=0.88)
    for lp_x in (ex + 42, ex + 78):
        c.rect("mid_architecture", lp_x - 0.6, gy - 52, 1.2, 8.0, "#282220")
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.0, "#38261E", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 43, 3.2, 3.0, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 43, 11, "#FFE498", "#E89242", 0.32)
    c.scalloped_awning("mid_architecture", ex + 4, gy - 68, ew - 8, 15, 9, "#3C707A", "#F6F0E4", "#1E262A")

    # 2. Modern Cedar-Slat & Blackened-Steel DESIGN GALLERY (x=156..344)
    gx, gw, gtop = 156.0, 188.0, 112.0
    c.rect("mid_architecture", gx, gtop, gw, gy - gtop, grad=lin_grad(gx, gtop, gx + gw, gtop, "#C98D56", "#9E6A3E"))
    # Vertical architectural cedar rain-screen slats + warm timber texture flecks!
    for sx in range(int(gx) + 6, int(gx) + int(gw) - 4, 8):
        c.rect("mid_architecture", sx, gtop + 4, 2.2, 48, "#824F2A", a=0.45)
    for fi in range(56):
        c.rect("mid_architecture", gx + 6 + ((fi * 29) % 174), gtop + 6 + ((fi * 17) % 108), 3.8, 1.3, "#E4B27A" if fi % 2 else "#784624", a=0.24)
    c.rect("mid_architecture", gx - 2, gtop - 5, gw + 4, 5.5, "#282C32")
    # Rooftop planter greenery shrubs along steel parapet!
    for rx_p in range(int(gx) + 14, int(gx) + int(gw) - 10, 26):
        c.ellipse("mid_architecture", rx_p, gtop - 7, 10, 4.4, "#46704C")
        c.ellipse("mid_architecture", rx_p + 6, gtop - 8.5, 6.5, 3.4, "#689468")
    # Upper floor-to-ceiling loft gallery windows w/ abstract minimal art frames!
    c.rect("mid_architecture", gx + 12, gtop + 14, gw - 24, 34, "#242A30")
    c.rect("lit_night", gx + 14, gtop + 16, gw - 28, 30, "#FFE4A6", a=0.78)
    for mx_w in (gx + 56, gx + 104, gx + 148):
        c.rect("mid_architecture", mx_w, gtop + 14, 2.2, 34, "#242A30")
        c.rect("lit_night", mx_w, gtop + 14, 2.2, 34, "#2C3034", a=0.92)
    for ax_c, acol in [(gx + 32, "#C95A4E"), (gx + 78, "#4A7E8C"), (gx + 126, "#D8A642")]:
        c.rect("mid_architecture", ax_c, gtop + 22, 16, 18, acol, a=0.82)
        c.rect("lit_night", ax_c, gtop + 22, 16, 18, acol, a=0.86)
    # Crisp steel canopy + wide ground-level ceramic & furniture showroom!
    c.rect("mid_architecture", gx + 4, gy - 62, gw - 8, 5.2, "#24282E")
    c.rect("mid_architecture", gx + 12, gy - 57, gw - 24, 57, "#242628")
    c.rect("mid_architecture", gx + 14, gy - 55, gw - 28, 42, "#5E5248", a=0.68)
    c.rect("lit_night", gx + 14, gy - 55, gw - 28, 42, "#FFE09A", a=0.84)
    # Sculptural ceramic vessels & minimalist oak bench visible day & night!
    for vx_c, vh, vcol in [(gx + 34, 14, "#E6DED0"), (gx + 46, 10, "#B86048"), (gx + 122, 16, "#4A7E88"), (gx + 136, 11, "#E2C282")]:
        c.ellipse("mid_architecture", vx_c, gy - 20, 4.4, vh * 0.5, vcol)
        c.ellipse("lit_night", vx_c, gy - 20, 4.4, vh * 0.5, vcol, a=0.90)
    c.rect("mid_architecture", gx + 68, gy - 24, 42, 4.0, "#7C5232")
    c.rect("lit_night", gx + 68, gy - 24, 42, 4.0, "#6E4628", a=0.92)
    c.rect("mid_architecture", gx + 14, gy - 13, gw - 28, 13, "#363A3E")
    c.rect("lit_night", gx + 14, gy - 13, gw - 28, 13, "#2A2E32", a=0.92)
    for lp_x in (gx + 46, gx + 94, gx + 142):
        c.rect("mid_architecture", lp_x - 0.6, gy - 55, 1.2, 10, "#242424")
        c.rect("lit_night", lp_x - 0.6, gy - 55, 1.2, 10, "#302822", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 44, 3.6, 3.6, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 44, 13, "#FFE69C", "#E89844", 0.34)


def _draw_right_biergarten_and_florist(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Iconic Patricia's Green Stacked SHIPPING-CONTAINER BIERGARTEN CAFÉ (x=608..768)
    bx, bw = 608.0, 160.0
    # Upper muted-terracotta container
    c.rect("mid_architecture", bx + 16, gy - 98, 134, 34, grad=lin_grad(bx + 16, gy - 98, bx + 150, gy - 98, "#BA5C48", "#8C4032"))
    for rx in range(int(bx) + 22, int(bx) + 146, 8):
        c.rect("mid_architecture", rx, gy - 96, 2.2, 30, "#6E2E24", a=0.42)
    c.rect("mid_architecture", bx + 28, gy - 90, 42, 18, "#282E34")
    c.rect("lit_night", bx + 30, gy - 88, 38, 14, "#FFE29C", a=0.82)
    c.rect("mid_architecture", bx + 84, gy - 90, 48, 18, "#282E34")
    c.rect("lit_night", bx + 86, gy - 88, 44, 14, "#FFE29C", a=0.82)
    # Lower slate-teal cargo container + recessed espresso serving hatch!
    c.rect("mid_architecture", bx, gy - 64, bw, 64, grad=lin_grad(bx, gy - 64, bx + bw, gy - 64, "#3A6470", "#264652"))
    for rx in range(int(bx) + 6, int(bx) + int(bw) - 4, 8):
        if bx + 22 < rx < bx + 138:
            continue
        c.rect("mid_architecture", rx, gy - 62, 2.2, 60, "#183038", a=0.42)
    c.rect("mid_architecture", bx + 22, gy - 54, 116, 40, "#241E1C")
    c.rect("mid_architecture", bx + 24, gy - 52, 112, 36, "#584232", a=0.74)
    c.rect("lit_night", bx + 24, gy - 52, 112, 36, "#FFD888", a=0.84)
    # Steel corner gusset plates + brass espresso machine + tap handles + menu board + pastry jar!
    for gx_p in (bx + 2, bx + bw - 8):
        for gy_p in (gy - 63, gy - 8):
            c.rect("mid_architecture", gx_p, gy_p, 6, 6, "#182C34")
    c.rect("mid_architecture", bx + 38, gy - 34, 24, 14, "#B86F3E", rx=1.4)
    c.rect("lit_night", bx + 38, gy - 34, 24, 14, "#9A582C", a=0.90)
    # Beer tap tower & hanging slate chalkboard menu inside glowing Biergarten hatch!
    for layer_name in ("mid_architecture", "lit_night"):
        c.rect(layer_name, bx + 78, gy - 34, 4.2, 14, "#9E9484")
        for ti in (-4, 0, 4):
            c.rect(layer_name, bx + 79.4 + ti, gy - 38, 1.8, 5.2, "#E0B458")
        c.rect(layer_name, bx + 98, gy - 44, 24, 13, "#2A3236")
        c.rect(layer_name, bx + 101, gy - 40, 18, 1.3, "#F2E6C8")
        c.rect(layer_name, bx + 101, gy - 36.5, 14, 1.2, "#E8BA54")
        c.ellipse(layer_name, bx + 114, gy - 23, 3.6, 3.4, "#F4E2BE", a=0.86)
    c.rect("mid_architecture", bx + 22, gy - 20, 116, 4.4, "#8C5834")
    c.rect("lit_night", bx + 22, gy - 20, 116, 4.4, "#744424", a=0.92)
    c.rect("mid_architecture", bx + 22, gy - 15.6, 116, 15.6, "#2E4C56")
    c.rect("lit_night", bx + 22, gy - 15.6, 116, 15.6, "#243C44", a=0.92)
    for lx_e in (bx + 46, bx + 80, bx + 114):
        c.rect("lit_night", lx_e - 0.6, gy - 52, 1.2, 8.0, "#38241C", a=0.92)
        c.ellipse("lit_night", lx_e, gy - 43, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lx_e, gy - 43, 10, "#FFE498", "#E89242", 0.30)
    # Hanging Biergarten Edison market festoon arc across upper steel roof overhang!
    c.cable_quad("mid_architecture", bx - 2, gy - 66, bx + bw * 0.5, gy - 54, bx + bw + 2, gy - 66, 1.1, "#2A2422", steps=14)
    for fi in range(7):
        t = (fi + 1) / 8.0
        fx = bx + bw * t
        fy = (1 - t) ** 2 * (gy - 66) + 2 * (1 - t) * t * (gy - 54) + t * t * (gy - 66)
        c.ellipse("mid_architecture", fx, fy + 2.2, 2.0, 2.2, "#FFF4C4")
        c.ellipse("lit_night", fx, fy + 2.2, 2.4, 2.6, "#FFE89C", a=0.96)
        c.glow_halo(fx, fy + 2.2, 8, "#FFE69C", "#F2A248", 0.28)
    # Warm timber Biergarten picnic bench seated forward right of center gap (re-asserted on lit_night!)
    for layer_name in ("near_street", "lit_night"):
        c.rect(layer_name, 666, gy - 11, 66, 3.6, "#9C6A3E")
        c.rect(layer_name, 674, gy - 7.4, 3.2, 7.6, "#34302C")
        c.rect(layer_name, 720, gy - 7.4, 3.2, 7.6, "#34302C")
        c.rect(layer_name, 658, gy - 6.0, 14, 2.6, "#885832")
        c.rect(layer_name, 726, gy - 6.0, 14, 2.6, "#885832")

    # 2. Sage-Ochre Victorian BOOK & FLOWER SHOP (x=774..954)
    fx, fw, ftop = 774.0, 180.0, 108.0
    c.rect("mid_architecture", fx, ftop, fw, gy - ftop, grad=lin_grad(fx, ftop, fx + fw, ftop, "#C9B06C", "#9E874A"))
    for bi in range(72):
        c.rect("mid_architecture", fx + 4 + ((bi * 31) % 170), ftop + 6 + ((bi * 17) % 120), 4.0, 1.4, "#E6D298" if bi % 2 else "#786232", a=0.26)
    c.cornice_dentils("mid_architecture", fx - 2, ftop - 3, fw + 4, 6.2, "#F6EFE0", "#FFFFFF", "#6E5A30")
    for wx in (fx + 18, fx + 74, fx + 130):
        c.rect("mid_architecture", wx - 7, ftop + 15, 6, 30, "#466448")
        c.rect("mid_architecture", wx + 31, ftop + 15, 6, 30, "#466448")
        c.rect("mid_architecture", wx, ftop + 14, 30, 32, "#F6EFE0")
        c.rect("mid_architecture", wx + 2.4, ftop + 16.5, 25.2, 27, "#242A2E")
        c.rect("lit_night", wx + 3.0, ftop + 17.2, 24, 25.6, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 14.5, ftop + 16.5, 1.0, 27, "#362820", a=0.88)
    # Bookshop glowing ground window w/ colorful book spines!
    c.rect("mid_architecture", fx + 12, gy - 54, fw - 24, 54, "#24221E")
    c.rect("mid_architecture", fx + 14, gy - 52, fw - 28, 38, "#5A4434", a=0.72)
    c.rect("lit_night", fx + 14, gy - 52, fw - 28, 38, "#FFD888", a=0.82)
    for sh_y in (gy - 39, gy - 28):
        c.rect("mid_architecture", fx + 18, sh_y, 72, 1.8, "#3C261A")
        c.rect("lit_night", fx + 18, sh_y, 72, 1.8, "#5A3828", a=0.92)
        for bi in range(10):
            bcol = ["#3B7A8C", "#B84448", "#4A7C50", "#D89A3C", "#6E4A7E"][(bi + int(sh_y)) % 5]
            bh = 7.4 + (bi % 2) * 2.0
            c.rect("mid_architecture", fx + 20 + bi * 6.8, sh_y - bh, 5.0, bh, bcol)
            c.rect("lit_night", fx + 20 + bi * 6.8, sh_y - bh, 5.0, bh, bcol, a=0.90)
    for lp_x in (fx + 44, fx + 84):
        c.rect("mid_architecture", lp_x - 0.6, gy - 52, 1.2, 8.0, "#2A2018")
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.0, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 43, 3.2, 3.0, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 43, 11, "#FFE498", "#E89242", 0.32)
    c.rect("mid_architecture", fx + 114, gy - 50, 26, 50, "#466448")
    c.rect("lit_night", fx + 117, gy - 46, 20, 26, "#FFE6A4", a=0.90)
    c.rect("mid_architecture", fx + 14, gy - 14, fw - 28, 14, "#4E5C3E")
    c.rect("lit_night", fx + 14, gy - 14, fw - 28, 14, "#3B4830", a=0.92)
    c.scalloped_awning("mid_architecture", fx + 6, gy - 68, fw - 12, 15, 11, "#C45B46", "#F8EFE0", "#261816")
    # Fresh sidewalk flower buckets cleanly positioned right of tuxedo cat (x=806 -> 868..934!)
    for bi, bcol in enumerate(["#E8963A", "#8D68B0", "#DF6478", "#EED058"]):
        bx_b = 868.0 + bi * 17.0
        c.poly("near_street", [(bx_b - 4.5, gy - 10), (bx_b + 4.5, gy - 10), (bx_b + 3.4, gy + 1), (bx_b - 3.4, gy + 1)], "#8A9296")
        c.ellipse("near_street", bx_b, gy - 11.5, 5.0, 3.2, "#467048")
        c.ellipse("near_street", bx_b - 1.8, gy - 13.5, 2.0, 2.0, bcol)
        c.ellipse("near_street", bx_b + 2.0, gy - 12.8, 2.2, 2.0, bcol)


def _draw_patricias_green_and_promenade(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Hand-laid SF granite sidewalk & crushed gravel apron (740 flecks!)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#C0BBB2", "#80807C"))
    for jx in range(44, int(PLACE_VB_W), 76):
        c.poly("ground_surface", [(jx, gy), (jx + 3, gy), (jx - 18, 320), (jx - 21, 320)], "#64625E", a=0.34)
    for jy in (gy + 19, gy + 44, gy + 68):
        c.rect("ground_surface", 0, jy, PLACE_VB_W, 1.2, "#6A6862", a=0.26)
    for i in range(740):
        fx = 4 + ((i * 61 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 13) % 82)
        col = "#F4EEE2" if i % 3 else "#565856" if i % 2 else "#9C968E"
        c.rect("ground_surface", fx, fy, 1.8 if i % 4 else 2.8, 1.0, col, a=0.30 if i % 2 else 0.22)
    # Patricia's Green double-ring bronze sculpture on stone plinth (x=568, cleanly off City Hall!)
    kx = 568.0
    c.rect("near_street", kx - 6.5, gy - 6, 13, 6.2, "#8A8478")
    c.rect("near_street", kx - 1.4, gy - 34, 2.8, 28, "#8A5E34")
    c.ellipse("near_street", kx, gy - 40, 10.5, 10.5, "#C89048")
    c.ellipse("near_street", kx, gy - 40, 7.6, 7.6, "#7A5648")
    c.ellipse("near_street", kx + 1.5, gy - 41.5, 3.8, 3.8, "#E8B862")
    # Classic commuter bicycle w/ open spoke rims, hub, handlebar & saddle (x=316!)
    bx_k = 316.0
    for wx in (bx_k - 11, bx_k + 11):
        c.ellipse("near_street", wx, gy - 7.0, 7.0, 7.0, "#2A2E34")
        c.ellipse("near_street", wx, gy - 7.0, 5.2, 5.2, "#7C7264")
        c.beam("near_street", wx - 5, gy - 7, wx + 5, gy - 7, 0.7, "#D8D2C6")
        c.beam("near_street", wx, gy - 12, wx, gy - 2, 0.7, "#D8D2C6")
        c.ellipse("near_street", wx, gy - 7.0, 1.3, 1.3, "#E8E2D6")
    c.beam("near_street", bx_k - 11, gy - 7, bx_k, gy - 7, 1.5, "#2F6670")
    c.beam("near_street", bx_k - 11, gy - 7, bx_k - 4, gy - 17, 1.5, "#2F6670")
    c.beam("near_street", bx_k, gy - 7, bx_k + 8, gy - 17, 1.5, "#2F6670")
    c.beam("near_street", bx_k - 4, gy - 17, bx_k + 8, gy - 17, 1.5, "#2F6670")
    c.beam("near_street", bx_k + 8, gy - 17, bx_k + 11, gy - 7, 1.5, "#2F6670")
    c.beam("near_street", bx_k + 8, gy - 17, bx_k + 6, gy - 22, 1.4, "#2A2E34")
    c.rect("near_street", bx_k + 3.5, gy - 22.8, 5.4, 1.8, "#5A3826")
    c.rect("near_street", bx_k - 7.5, gy - 19, 6.2, 1.8, "#5A3826")
    # Sculpted magnolia & olive park trees flanking City Hall dome!
    c.botanical_tree(362, gy + 2, 114, 28, 19, "#2E4A3E", "#446C52", "#649068", "#8AB480", "#544236", "#826E5C", seed=29, bounce_glow=True)
    c.botanical_tree(596, gy + 2, 110, 27, 18, "#304C3C", "#4A7254", "#6A9868", "#8EBA84", "#544236", "#826E5C", seed=61, bounce_glow=True)
    # Vintage SF acorn globe streetlamps
    for lx in (148, 392, 588):
        c.rect("near_street", lx - 1.8, 158, 3.6, gy - 156, "#243638")
        c.rect("near_street", lx - 5.2, 156, 10.4, 2.4, "#243638")
        c.ellipse("near_street", lx, 151, 4.0, 4.4, "#FFF4CE")
        c.ellipse("lit_night", lx, 151, 4.6, 5.0, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 151, 16, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 7, 156), (lx + 7, 156), (lx + 30, gy + 24), (lx - 30, gy + 24)], "#FFD888", a=0.14)


def build_hayes_valley() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/sf/hayes_valley",
        "Hayes Valley",
        "City Hall Dome · Patricia's Green · Design Gallery · Biergarten",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_city_hall(c)
    _draw_left_edwardian_and_design_gallery(c)
    _draw_right_biergarten_and_florist(c)
    _draw_patricias_green_and_promenade(c)
    return c.to_scene_dict()
