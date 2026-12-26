"""#077 Vermont · Woodstock — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Middle Covered Bridge, Village Green & Inn (shard-02!):
  - Luminous crisp New England autumn amber-rose-violet dusk w/ sun shafts,
    valley mist ribbon, crescent moon, drifting geese & 32 Blue Hour stars
  - Far Horizon: Rolling Mount Tom & autumn foliage patchwork ridges (120 tufts!)
  - HERO Center Vista (cx=480): Weathered natural-timber MIDDLE COVERED BRIDGE
    (lattice truss side openings, pitched slate roof & glowing portal lantern!)
    spanning the sparkling OTTAUQUECHEE RIVER (220 wave glints & stone abutments!)
  - Left Village Green: Red-brick Federalist WOODSTOCK INN (white colonnaded
    porch, green shutters, gabled dormers & brass lanterns!) + octagonal white
    VILLAGE GREEN GAZEBO cupola!
  - Right Village: Cream clapboard GENERAL STORE & MAPLE CREAMERY (amber syrup
    tins & hanging pendants!) + sage-blue ARTISAN BOOKSHOP (colorful book spines!)
  - Foreground: Autumn sugar maples, white picket fence, brick-and-bluestone
    promenade (780 flecks!) & scattered fallen golden/crimson leaves!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_hills_and_covered_bridge(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 182, grad=lin_grad(0, 0, 0, 182, "#2A3466", "#FFBE8C", 0.0, 0.92))
    c.rect("sky_haze", 0, 62, PLACE_VB_W, 120, grad=lin_grad(0, 62, 0, 182, "#DC746B", "#FFE0A4", 0.0, 0.34))
    c.ellipse("sky_haze", 480, 132, 188, 118, grad=rad_grad(480, 132, 188, "#FFF5D6", "#EC825E", 0.50, 0.0))
    for sx, sw, tilt, a0 in [(384, 48, -22, 0.08), (480, 92, 0, 0.11), (576, 48, 22, 0.08)]:
        c.poly(
            "sky_haze",
            [(sx - sw * 0.5, 178), (sx + sw * 0.5, 178), (sx + sw * 0.5 + tilt + 34, 0), (sx - sw * 0.5 + tilt - 34, 0)],
            grad=lin_grad(sx, 178, sx + tilt, 0, "#FFE4B6", "#FFE4B6", a0, 0.0),
        )
    c.cirrus_streak(192, 22, 188, 3.0, "#FFE6CC", 0.30)
    c.cirrus_streak(732, 20, 196, 3.2, "#F5C6D4", 0.28)
    c.cumulus_bank(330, 46, 152, 14, "#686296", "#CE8494", "#FFE0B8", a=0.38, seed=19)
    c.cumulus_bank(668, 42, 158, 14, "#605A8E", "#C27E92", "#FAD4B0", a=0.34, seed=47)
    mx, my = 890.0, 22.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}"
        f"Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z",
        "#FFF5D8",
        a=0.92,
    )
    c.glow_halo(mx, my, 17, "#FFF4CE", "#F2C088", 0.28)
    for bx, by, s in [(404, 48, 0.64), (424, 42, 0.56), (538, 46, 0.60)]:
        c.path(
            "sky_haze",
            f"M{_r(bx - 7 * s)},{_r(by)}Q{_r(bx - 3 * s)},{_r(by - 4 * s)},{_r(bx)},{_r(by + 0.4 * s)}"
            f"Q{_r(bx + 3 * s)},{_r(by - 4 * s)},{_r(bx + 7 * s)},{_r(by)}Q{_r(bx + 3 * s)},{_r(by - 2 * s)},{_r(bx)},{_r(by + 1.6 * s)}"
            f"Q{_r(bx - 3 * s)},{_r(by - 2 * s)},{_r(bx - 7 * s)},{_r(by)}Z",
            "#3B2E46",
            a=0.68,
        )
    for i in range(32):
        sx = 22 + ((i * 213 + (i % 5) * 47 + 19) % 916)
        sy = 7 + ((i * 39 + (i // 3) * 19 + (i % 7) * 5) % 48)
        c.ellipse("lit_night", sx, sy, 1.0 if i % 3 else 1.4, 1.0 if i % 3 else 1.4, "#FFF7DE", a=0.82 if i % 2 else 0.48)

    # Mount Tom autumn rolling ridge w/ dappled crimson/ochre/gold forest!
    c.path("far_horizon", "M0,186Q170,126,340,144Q480,114,620,140Q790,118,960,152L960,234L0,234Z", "#5C6878", a=0.88)
    c.path("far_horizon", "M0,198Q190,146,360,162Q500,136,660,156Q820,138,960,174L960,234L0,234Z", "#4F6650", a=0.96)
    fol_cols = ["#C45A38", "#D88E38", "#A43E32", "#E2B246", "#5D784A", "#9E3A28"]
    for i in range(110):
        fx = 240 + ((i * 53 + (i // 7) * 19) % 480)
        fy = 148 + ((i * 17 + (i // 11) * 11) % 34)
        c.ellipse("far_horizon", fx, fy, 8.5 + (i % 3) * 3.2, 4.8 + (i % 2) * 2.0, fol_cols[i % len(fol_cols)], a=0.76)
    c.cirrus_streak(480, 152, 240, 5.8, "#F6F0E8", 0.24)

    # Sparkling OTTAUQUECHEE RIVER beneath Woodstock Middle Covered Bridge!
    wl = gy - 38.0
    c.rect("mid_water", 280, wl, 400, gy - wl, grad=lin_grad(280, wl, 280, gy, "#245A7C", "#13344A"))
    for i in range(210):
        c.wave_glint("mid_water", 288 + ((i * 79) % 380), wl + 3 + ((i * 13) % 32), 7 + (i % 4) * 5, 1.0, "#9ED4E8", 0.24 + (i % 3) * 0.06)
    for ri in range(6):
        c.wave_glint("mid_water", 480, wl + 6 + ri * 4.8, 96 - ri * 8, 1.6, "#FFE2AE", 0.30 - ri * 0.03)
    # Mossy river boulders flanking bridge stone piers
    for bx_r, bw_r in [(342, 12), (356, 8), (604, 11), (618, 9)]:
        c.ellipse("mid_water", bx_r, gy - 4, bw_r, 4.8, "#6E6A62")
        c.ellipse("mid_water", bx_r - 2, gy - 5.5, bw_r * 0.6, 2.8, "#8F8B82")

    # HERO LANDMARK (cx=480): Weathered Timber MIDDLE COVERED BRIDGE (natural Town lattice!)
    cx, by = 480.0, gy - 26.0
    # Granite fieldstone bridge abutments
    for ax in (326, 594):
        c.rect("mid_landmark", ax, by, 40, gy - by + 2, "#8C877E")
        for si in range(12):
            c.rect("mid_landmark", ax + 3 + ((si * 11) % 32), by + 3 + ((si * 7) % 18), 5.6, 3.0, "#ADA79D" if si % 2 else "#64605A")
    # Main weathered cedar-and-spruce covered bridge span (x=358..602)
    c.rect("mid_landmark", 358, by - 46, 244, 46, grad=lin_grad(358, by - 46, 602, by - 46, "#A68462", "#7C5E42"))
    for vx in range(364, 598, 8):
        c.rect("mid_landmark", vx, by - 44, 1.2, 42, "#5E442E", a=0.38)
    # Open lattice truss window strip glowing softly inside bridge at dusk!
    c.rect("mid_landmark", 368, by - 36, 224, 14, "#3A2C22")
    c.rect("lit_night", 370, by - 34, 220, 10, "#FFD884", a=0.68)
    for tx_l in range(374, 588, 12):
        c.beam("mid_landmark", tx_l, by - 36, tx_l + 10, by - 22, 1.2, "#9A7A58")
        c.beam("mid_landmark", tx_l + 10, by - 36, tx_l, by - 22, 1.2, "#9A7A58")
        c.beam("lit_night", tx_l, by - 36, tx_l + 10, by - 22, 1.1, "#6E5238")
        c.beam("lit_night", tx_l + 10, by - 36, tx_l, by - 22, 1.1, "#6E5238")
    # Pitched dark-slate gabled bridge roof + ridge cap + glowing bridge portal!
    c.poly("mid_landmark", [(346, by - 46), (366, by - 68), (594, by - 68), (614, by - 46)], "#3A4048")
    c.poly("mid_landmark", [(346, by - 46), (366, by - 68), (480, by - 68), (480, by - 46)], "#4D5560")
    c.rect("mid_landmark", 364, by - 70, 232, 3.0, "#6E7680")
    # Arched timber central bridge portal & warm hanging lantern!
    c.rect("mid_landmark", cx - 18, by - 44, 36, 44, "#4A3424")
    c.rect("lit_night", cx - 14, by - 40, 28, 36, "#FFD888", a=0.72)
    c.ellipse("lit_night", cx, by - 36, 2.8, 2.8, "#FFF4C4", a=0.96)
    c.glow_halo(cx, by - 36, 14, "#FFE498", "#F09E4A", 0.34)


def _draw_inn_gazebo_and_village_shops(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Left: Brick Federalist WOODSTOCK INN (x=8..198)
    ix, iw, itop = 8.0, 190.0, 102.0
    c.rect("mid_architecture", ix, itop, iw, gy - itop, grad=lin_grad(ix, itop, ix + iw, itop, "#A64638", "#7E3228"))
    for fi in range(80):
        c.rect("mid_architecture", ix + 4 + ((fi * 29) % 180), itop + 8 + ((fi * 17) % 120), 4.2, 1.6, "#C86858" if fi % 2 else "#5E221B", a=0.28)
    c.poly("mid_architecture", [(ix - 4, itop), (ix + 16, itop - 28), (ix + iw - 16, itop - 28), (ix + iw + 4, itop)], "#363E46")
    # 3 White gabled Federalist attic dormers!
    for dx in (ix + 38, ix + 95, ix + 152):
        c.rect("mid_architecture", dx - 11, itop - 22, 22, 18, "#F6F0E4")
        c.poly("mid_architecture", [(dx - 13, itop - 22), (dx, itop - 34), (dx + 13, itop - 22)], "#363E46")
        c.rect("mid_architecture", dx - 6, itop - 18, 12, 12, "#242A30")
        c.rect("lit_night", dx - 4.8, itop - 16.8, 9.6, 9.6, "#FFE29C", a=0.84)
    c.cornice_dentils("mid_architecture", ix - 2, itop - 2, iw + 4, 6.2, "#F6F0E4", "#FFFFFF", "#5E221B")
    # Upper Inn windows w/ dark-green louvered shutters!
    for wx in (ix + 20, ix + 78, ix + 136):
        c.rect("mid_architecture", wx - 5.5, itop + 16, 4.8, 30, "#2F5442")
        c.rect("mid_architecture", wx + 32.7, itop + 16, 4.8, 30, "#2F5442")
        c.rect("mid_architecture", wx, itop + 16, 32, 30, "#F6F0E4")
        c.rect("mid_architecture", wx + 2.4, itop + 18.5, 27.2, 25, "#242A30")
        c.rect("lit_night", wx + 3.0, itop + 19.2, 26, 23.6, "#FFE29C", a=0.82)
        c.rect("lit_night", wx + 15.5, itop + 18.5, 1.0, 25, "#362820", a=0.88)
    # Colonnaded white Inn front porch w/ brass coach lanterns!
    c.rect("mid_architecture", ix + 6, gy - 54, iw - 12, 4.8, "#F6F0E4")
    c.rect("mid_architecture", ix + 10, gy - 49, iw - 20, 49, "#36201C", a=0.45)
    for ox in (ix + 16, ix + 56, ix + 134, ix + 174):
        c.rect("mid_architecture", ox - 2.6, gy - 49, 5.2, 49, "#FAF4E8")
    c.rect("mid_architecture", ix + 80, gy - 48, 30, 48, "#2F5442")
    c.rect("lit_night", ix + 84, gy - 42, 22, 20, "#FFE6A4", a=0.88)
    for wx_p in (ix + 24, ix + 142):
        c.rect("mid_architecture", wx_p, gy - 40, 24, 24, "#242A30")
        c.rect("lit_night", wx_p + 2.0, gy - 38, 20, 20, "#FFE29C", a=0.82)
        c.rect("lit_night", wx_p + 11.5, gy - 38, 1.0, 20, "#382820", a=0.88)
    for lx_i in (ix + 70, ix + 120):
        c.ellipse("lit_night", lx_i, gy - 38, 2.8, 3.2, "#FFF4C4", a=0.96)
        c.glow_halo(lx_i, gy - 38, 12, "#FFE498", "#F09E4A", 0.30)

    # 2. White Octagonal VILLAGE GREEN GAZEBO (x=208..286)
    gx, gw = 208.0, 78.0
    gcx = gx + gw * 0.5
    c.rect("mid_architecture", gx + 4, gy - 16, gw - 8, 16, "#F4EEE2")
    c.rect("mid_architecture", gx + 4, gy - 18, gw - 8, 2.8, "#DFD8CA")
    for px_g in (gx + 10, gx + 28, gx + 50, gx + 68):
        c.rect("mid_architecture", px_g - 2.0, gy - 58, 4.0, 40, "#FAF6EE")
    c.rect("mid_architecture", gx + 8, gy - 28, gw - 16, 2.0, "#FAF6EE")
    for ri in range(int(gx) + 12, int(gx + gw) - 10, 6):
        c.rect("mid_architecture", ri, gy - 26, 1.0, 8.5, "#DFD8CA")
    c.poly("mid_architecture", [(gx - 2, gy - 58), (gcx, gy - 84), (gx + gw + 2, gy - 58)], "#3A444C")
    c.poly("mid_architecture", [(gx - 2, gy - 58), (gcx, gy - 84), (gcx, gy - 58)], "#4F5D68")
    c.rect("mid_architecture", gcx - 5, gy - 90, 10, 7, "#F6F0E4")
    c.ellipse("lit_night", gcx, gy - 44, 3.0, 3.2, "#FFF4C4", a=0.96)
    c.glow_halo(gcx, gy - 44, 16, "#FFE498", "#F09E4A", 0.30)

    # 3. Right: Cream Clapboard GENERAL STORE & MAPLE CREAMERY (x=672..826)
    sx, sw, stop = 672.0, 154.0, 114.0
    c.rect("mid_architecture", sx, stop, sw, gy - stop, grad=lin_grad(sx, stop, sx + sw, stop, "#F2EAD8", "#D4CBB6"))
    for sy in range(int(stop) + 6, int(gy) - 42, 6):
        c.rect("mid_architecture", sx, sy, sw, 0.8, "#B8B0A0", a=0.40)
    c.cornice_dentils("mid_architecture", sx - 2, stop - 3, sw + 4, 6.0, "#2F5442", "#F6F0E4", "#1E382C")
    for wx in (sx + 18, sx + 88):
        c.rect("mid_architecture", wx, stop + 14, 46, 28, "#2F5442")
        c.rect("lit_night", wx + 2.4, stop + 16.5, 41.2, 23, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 22.5, stop + 16.5, 1.0, 23, "#362820", a=0.88)
    c.rect("mid_architecture", sx + 10, gy - 54, sw - 20, 54, "#241E1C")
    c.rect("mid_architecture", sx + 12, gy - 52, sw - 24, 38, "#5A4434", a=0.72)
    c.rect("lit_night", sx + 12, gy - 52, sw - 24, 38, "#FFD888", a=0.82)
    for layer_name in ("mid_architecture", "lit_night"):
        for mi in range(4):
            c.rect(layer_name, sx + 22 + mi * 12, gy - 26, 8.2, 11, "#C88A38" if mi % 2 else "#9E3430", rx=1.4)
        c.rect(layer_name, sx + 96, gy - 50, 24, 36, "#4A3224")
        c.rect(layer_name, sx + 99, gy - 46, 18, 22, "#FFE6A4", a=0.84)
    c.rect("mid_architecture", sx + 12, gy - 14, sw - 24, 14, "#2F5442")
    c.rect("lit_night", sx + 12, gy - 14, sw - 24, 14, "#203B2E", a=0.92)
    for lp_x in (sx + 44, sx + 82):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.0, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 43, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 43, 10, "#FFE498", "#E89242", 0.30)
    c.scalloped_awning("mid_architecture", sx + 4, gy - 68, sw - 8, 15, 10, "#2F5E48", "#F8F0E0", "#1C241E")

    # 4. Far Right: Sage-Blue Artisan BOOKSHOP (x=832..954)
    bx, bw, btop = 832.0, 122.0, 108.0
    c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, "#7E9DA6", "#587680"))
    for fi in range(48):
        c.rect("mid_architecture", bx + 4 + ((fi * 23) % 112), btop + 6 + ((fi * 17) % 114), 3.6, 1.3, "#A8C6CE" if fi % 2 else "#3F5862", a=0.28)
    c.cornice_dentils("mid_architecture", bx - 2, btop - 3, bw + 4, 6.0, "#F6F0E4", "#FFFFFF", "#3F5862")
    for wx in (bx + 16, bx + 68):
        c.rect("mid_architecture", wx, btop + 14, 34, 30, "#F6F0E4")
        c.rect("mid_architecture", wx + 2.2, btop + 16.5, 29.6, 25, "#242A2E")
        c.rect("lit_night", wx + 2.8, btop + 17.2, 28.4, 23.6, "#FFE29C", a=0.80)
        c.rect("lit_night", wx + 16.5, btop + 16.5, 1.0, 25, "#362820", a=0.88)
    c.rect("mid_architecture", bx + 10, gy - 54, bw - 20, 54, "#24221E")
    c.rect("mid_architecture", bx + 12, gy - 52, bw - 24, 38, "#5A4434", a=0.72)
    c.rect("lit_night", bx + 12, gy - 52, bw - 24, 38, "#FFD888", a=0.82)
    for sh_y in (gy - 39, gy - 28):
        c.rect("mid_architecture", bx + 16, sh_y, 72, 1.8, "#3C261A")
        c.rect("lit_night", bx + 16, sh_y, 72, 1.8, "#5A3828", a=0.92)
        for bi in range(9):
            bcol = ["#3B7A8C", "#B84448", "#4A7C50", "#D89A3C", "#6E4A7E"][(bi + int(sh_y)) % 5]
            bh = 7.4 + (bi % 2) * 2.0
            c.rect("mid_architecture", bx + 18 + bi * 7.6, sh_y - bh, 5.4, bh, bcol)
            c.rect("lit_night", bx + 18 + bi * 7.6, sh_y - bh, 5.4, bh, bcol, a=0.90)
    for lp_x in (bx + 42, bx + 80):
        c.rect("lit_night", lp_x - 0.6, gy - 52, 1.2, 8.0, "#38241C", a=0.92)
        c.ellipse("lit_night", lp_x, gy - 43, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 43, 10, "#FFE498", "#E89242", 0.30)
    c.rect("mid_architecture", bx + 12, gy - 14, bw - 24, 14, "#4A5E66")
    c.rect("lit_night", bx + 12, gy - 14, bw - 24, 14, "#35464C", a=0.92)
    c.scalloped_awning("mid_architecture", bx + 4, gy - 68, bw - 8, 15, 8, "#A64438", "#F8F0E0", "#241614")


def _draw_village_promenade(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Hand-laid bluestone & brick Woodstock sidewalk + scattered autumn maple leaves!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#BCB6AE", "#7E7B76"))
    for jx in range(44, int(PLACE_VB_W), 76):
        c.poly("ground_surface", [(jx, gy), (jx + 3, gy), (jx - 18, 320), (jx - 21, 320)], "#62605A", a=0.34)
    for jy in (gy + 19, gy + 44, gy + 68):
        c.rect("ground_surface", 0, jy, PLACE_VB_W, 1.2, "#6A6862", a=0.26)
    for i in range(740):
        fx = 4 + ((i * 61 + (i // 11) * 23) % 952)
        fy = gy + 3 + ((i * 31 + (i // 17) * 13) % 82)
        col = "#F4EEE2" if i % 3 else "#565856" if i % 2 else "#9C968E"
        c.rect("ground_surface", fx, fy, 1.8 if i % 4 else 2.8, 1.0, col, a=0.30 if i % 2 else 0.22)
    for li in range(36):
        lx_f = 18 + ((li * 83) % 924)
        ly_f = gy + 2 + ((li * 17) % 24)
        c.ellipse("ground_surface", lx_f, ly_f, 2.3, 1.2, ["#C84830", "#E29A38", "#A63228", "#EEBF48"][li % 4], a=0.72)
    # Autumn sugar maples framing Middle Covered Bridge cleanly!
    c.botanical_tree(304, gy + 2, 118, 30, 20, "#7C2A22", "#B03C2A", "#D45E32", "#EE9442", "#543E32", "#826856", seed=11, bounce_glow=True)
    c.botanical_tree(652, gy + 2, 114, 29, 19, "#8E4A1E", "#C06C22", "#E09632", "#F4C24C", "#543E32", "#826856", seed=47, bounce_glow=True)
    for lx in (290, 666):
        c.rect("near_street", lx - 1.8, 160, 3.6, gy - 158, "#243638")
        c.rect("near_street", lx - 5.2, 158, 10.4, 2.4, "#243638")
        c.ellipse("near_street", lx, 153, 4.0, 4.4, "#FFF4CE")
        c.ellipse("lit_night", lx, 153, 4.6, 5.0, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 153, 16, "#FFE498", "#F2A258", 0.28)
        c.poly("lit_night", [(lx - 7, 158), (lx + 7, 158), (lx + 30, gy + 24), (lx - 30, gy + 24)], "#FFD888", a=0.14)


def build_woodstock() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "us/vermont/woodstock",
        "Woodstock",
        "Middle Covered Bridge · Village Green · Brick Inn · General Store",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_hills_and_covered_bridge(c)
    _draw_inn_gazebo_and_village_shops(c)
    _draw_village_promenade(c)
    return c.to_scene_dict()
