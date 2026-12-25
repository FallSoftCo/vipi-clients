"""#003 NYC · Brooklyn · Park Slope — v6.1 Master-Craft Lineless Gouache Scene.

Museum-grade New Yorker Cover x Monument Valley x Studio Ghibli editorial craft:
  - Golden October sky strata: sunlit diagonal shaft filtering through autumn trees, billowing
    peach/lavender cumulus banks, cirrus streaks & soaring park birds
  - Far Prospect Park ridge: rolling multi-tone autumn forest canopy + distant church steeple
  - Prospect Park pond glimpse: shimmering golden-hour water behind the triumphal arch
  - Star landmark: firmly grounded Grand Army Plaza Soldiers' and Sailors' Arch (coffered arch,
    fluted pilasters, cornice, bronze quadriga crest silhouette, warm Blue-Hour uplights!)
  - Continuous terraced row of 7 stately narrow Brooklyn Brownstones (varied chocolate, sandstone,
    umber, rose-brown & ochre facades): projecting bracketed cornices, polygonal bay windows w/
    lit parlor curtains & mullions, carved entrance stoops, fanlight transoms, brass doorknobs,
    wrought-iron handrails, stoop newel lanterns & weathered ashlar courses
  - Lush street & park life: 5 sculpted botanical Bezier autumn oak/maple/elm trees (crimson,
    amber, gold, sage — ZERO ellipse blobs!), vintage curved-neck park lamps w/ Blue-Hour cones &
    bokeh, slatted park benches, low limestone garden wall w/ boxwood, wrought-iron tree guards &
    parked vintage bicycle w/ basket
  - Tactile limestone flagstone sidewalk: perspectival irregular slabs, dappled canopy shadows,
    thick wind-blown clusters of crimson/amber/ochre leaves & reflective Blue-Hour puddle sheen
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_atmosphere(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 92, PLACE_VB_W, 138, grad=lin_grad(0, 92, 0, 224, "#F9BC96", "#FDE4BE", 0.0, 0.56))
    c.ellipse("sky_haze", 688, 152, 260, 90, grad=rad_grad(688, 152, 260, "#FFECC4", "#EE9B82", 0.42, 0.0))
    # Soft October sun shaft streaming behind Grand Army Plaza Arch into the brownstone block
    c.poly("sky_haze", [(624, 0), (804, 0), (680, 232), (446, 232)], grad=lin_grad(710, 0, 560, 232, "#FFE6B6", "#FFE6B6", 0.14, 0.0))
    c.cirrus_streak(196, 30, 160, 5.0, "#FDE4C8", 0.28)
    c.cirrus_streak(532, 26, 174, 4.8, "#FCDCC0", 0.26)
    c.cirrus_streak(820, 34, 132, 4.2, "#F8D2B8", 0.24)
    c.cumulus_bank(168, 62, 218, 32, "#B8A2C4", "#D8B6C6", "#FEE2BC", a=0.52, seed=4)
    c.cumulus_bank(518, 52, 256, 34, "#B09AC0", "#D0B0C4", "#FCD8B4", a=0.50, seed=9)
    c.cumulus_bank(828, 64, 214, 30, "#B6A0C2", "#D6B4C4", "#FAD2AE", a=0.48, seed=13)
    for gx, gy, gs in [(624, 58, 0.85), (640, 50, 0.70), (792, 62, 0.75)]:
        c.path(
            "sky_haze",
            f"M{gx - 6 * gs},{gy}Q{gx - 3 * gs},{gy - 3.5 * gs},{gx},{gy - 0.5 * gs}"
            f"Q{gx + 3 * gs},{gy - 3.5 * gs},{gx + 6 * gs},{gy}"
            f"Q{gx + 2.5 * gs},{gy - 1.8 * gs},{gx},{gy + 1.1 * gs}"
            f"Q{gx - 2.5 * gs},{gy - 1.8 * gs},{gx - 6 * gs},{gy}Z",
            fill="#4F445C",
            a=0.50,
        )


def _draw_far_park_ridge(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Subtle distant Park Slope church steeple + brick chimneys across brownstone skyline
    c.rect("far_horizon", 174, gy - 178, 20, 48, "#6E6072")
    c.poly("far_horizon", [(172, gy - 178), (184, gy - 214), (196, gy - 178)], "#545668")
    c.rect("far_horizon", 183, gy - 222, 2.0, 9, "#E6D2BC")
    for chx, chy in [(36, 168), (126, 178), (222, 166), (308, 178), (402, 170), (488, 176), (576, 162)]:
        c.rect("far_horizon", chx, gy - chy, 12, 18, "#6A3F36")
        c.rect("far_horizon", chx - 1, gy - chy - 2.5, 14, 2.8, "#4A2C28")
        c.rect("far_horizon", chx + 2, gy - chy - 6.5, 3.0, 4.2, "#B4644A")
        c.rect("far_horizon", chx + 7, gy - chy - 6.5, 3.0, 4.2, "#B4644A")
        if chx in (126, 402):
            c.cirrus_streak(chx + 16, gy - chy - 12, 22, 4.2, "#F6E8DE", 0.36)
            c.cirrus_streak(chx + 32, gy - chy - 20, 30, 5.2, "#F0E0D8", 0.22)

    # Layered rolling Prospect Park autumn forest ridge behind the arch (x=540..960)
    ridge_cols = [
        (596, 128, 84, "#6A4236"),
        (652, 146, 92, "#9E5436"),
        (718, 124, 78, "#466844"),
        (792, 152, 98, "#B86E34"),
        (856, 138, 88, "#8A4032"),
        (916, 144, 94, "#4C6E42"),
    ]
    for cx, h, w, col in ridge_cols:
        c.path(
            "far_horizon",
            f"M{cx - w},{gy}Q{cx - w * 0.6},{gy - h * 0.92},{cx - w * 0.1},{gy - h * 0.80}"
            f"Q{cx + w * 0.35},{gy - h * 1.05},{cx + w},{gy}Z",
            fill=col,
            a=0.86,
        )
        c.path(
            "far_horizon",
            f"M{cx - w * 0.72},{gy - h * 0.25}Q{cx - w * 0.18},{gy - h * 0.96},{cx + w * 0.24},{gy - h * 0.45}"
            f"Q{cx - w * 0.2},{gy - h * 0.18},{cx - w * 0.72},{gy - h * 0.25}Z",
            fill=mix(col, "#F6C876", 0.34),
            a=0.45,
        )
    # Soft autumn golden haze cushion
    c.rect("far_horizon", 540, gy - 44, 420, 44, grad=lin_grad(540, gy - 44, 540, gy, "#F6CFA2", "#F6CFA2", 0.0, 0.26))


def _draw_park_pond_glimpse(c: PlaceSceneCanvas) -> None:
    """Shimmering Prospect Park Long Meadow pond peeking cleanly inside & beside the Arch."""
    gy = c.ground_y
    c.rect("mid_water", 706, gy - 20, 96, 22, grad=lin_grad(706, gy - 20, 706, gy + 2, "#6E9AB4", "#3E6680"))
    for wx, ww in [(730, 26), (758, 34), (746, 18), (776, 22)]:
        c.wave_glint("mid_water", wx, gy - 10 + (wx % 7), ww, 1.4, "#F8E6C6", 0.56)
    c.wave_glint("lit_night", 752, gy - 8, 34, 2.0, "#FFE09E", 0.48)


def _draw_grand_army_plaza_arch(c: PlaceSceneCanvas) -> None:
    """Star landmark: firmly grounded Soldiers' & Sailors' Triumphal Arch (x=752)."""
    gy = c.ground_y
    ax = 752.0
    # Granite base plinth anchored firmly at gy
    c.rect("mid_landmark", ax - 54, gy - 12, 108, 13, "#9E948A")
    c.rect("mid_landmark", ax - 54, gy - 12, 34, 13, "#CEC4B6")
    # Main triumphal arch limestone piers (left sunlit, right softly shaded)
    c.rect("mid_landmark", ax - 48, gy - 134, 96, 122, grad=lin_grad(ax - 48, gy - 134, ax + 48, gy, "#E8DCCA", "#B8AC9E"))
    # Fluted pilasters on both piers
    for px in (ax - 42, ax - 30, ax + 24, ax + 36):
        c.rect("mid_landmark", px, gy - 126, 6.0, 114, "#D2C6B4", a=0.72)
        c.rect("mid_landmark", px + 4.4, gy - 126, 1.6, 114, "#9A8E82", a=0.65)
    # Subtle limestone ashlar course bands on Grand Army Plaza Arch piers
    for ay_b in range(int(gy - 122), int(gy - 16), 14):
        c.rect("mid_landmark", ax - 47, ay_b, 94, 1.0, "#9E9286", a=0.26)
    # Recessed coffered central arch opening (distant sunlit meadow path + trees + pond glint!)
    c.arch_win("mid_landmark", ax - 20, gy - 84, 40, 84, "#3A3646")
    c.arch_win("mid_landmark", ax - 16, gy - 80, 32, 80, "#9EB8C6", a=0.72)
    c.path("mid_landmark", f"M{ax - 16},{gy - 34}Q{ax - 4},{gy - 54},{ax + 16},{gy - 40}L{ax + 16},{gy}L{ax - 16},{gy}Z", fill="#5E7E4C")
    c.poly("mid_landmark", [(ax - 12, gy), (ax - 3, gy - 26), (ax + 4, gy - 26), (ax + 12, gy)], "#DFC8A4", a=0.78)
    # Sculpted neoclassical spandrel relief medallions flanking the arch crown
    for mx in (ax - 24, ax + 24):
        c.ellipse("mid_landmark", mx, gy - 98, 5.2, 5.2, "#C4B8A8")
        c.ellipse("mid_landmark", mx, gy - 98, 3.2, 3.2, "#ECE2D2")
    c.rect("lit_night", ax - 16, gy - 18, 32, 18, grad=lin_grad(ax, gy - 18, ax, gy, "#FFE09E", "#FFE09E", 0.0, 0.42))
    # Cornice dentils + attic block + sculpted bronze Quadriga chariot & winged figure!
    c.cornice_dentils("mid_landmark", ax - 52, gy - 142, 104, 8.5, "#B2A69A", "#F4ECE0", "#584E4E")
    c.rect("mid_landmark", ax - 42, gy - 162, 84, 20, grad=lin_grad(ax - 42, gy - 162, ax + 42, gy - 142, "#E4D8C6", "#AEA296"))
    c.rect("mid_landmark", ax - 44, gy - 165, 88, 3.8, "#F2E9DC")
    # Sculpted oxidized green-bronze Quadriga silhouette (chariot + flanking horses + Nike crest)
    c.rect("mid_landmark", ax - 28, gy - 171, 56, 6.0, "#46685E", rx=1.2)
    c.rect("mid_landmark", ax - 24, gy - 178, 12, 8, "#547B70", rx=2.0)  # left horse mass
    c.rect("mid_landmark", ax + 12, gy - 178, 12, 8, "#547B70", rx=2.0)  # right horse mass
    c.poly("mid_landmark", [(ax - 22, gy - 178), (ax - 18, gy - 186), (ax - 13, gy - 178)], "#689284")
    c.poly("mid_landmark", [(ax + 22, gy - 178), (ax + 18, gy - 186), (ax + 13, gy - 178)], "#689284")
    c.rect("mid_landmark", ax - 8, gy - 180, 16, 10, "#4D7268", rx=1.5)  # chariot cab
    c.poly("mid_landmark", [(ax - 6, gy - 180), (ax - 1, gy - 196), (ax + 2, gy - 196), (ax + 6, gy - 180)], "#6B988C")
    c.poly("mid_landmark", [(ax - 1, gy - 192), (ax - 12, gy - 198), (ax - 4, gy - 186)], "#7DA89C")  # wing L
    c.poly("mid_landmark", [(ax + 2, gy - 192), (ax + 13, gy - 198), (ax + 5, gy - 186)], "#7DA89C")  # wing R
    # Warm Blue-Hour arch floodlight halos
    c.glow_halo(ax - 34, gy - 18, 22, "#FFE49E", "#E88E38", 0.56)
    c.glow_halo(ax + 34, gy - 18, 22, "#FFE49E", "#E88E38", 0.56)
    c.glow_halo(ax, gy - 150, 32, "#FFE6A8", "#D8A464", 0.44)


def _draw_brownstone_row(c: PlaceSceneCanvas) -> None:
    """Continuous terraced row of 7 stately narrow Brooklyn Brownstones (x=-4..612)."""
    gy = c.ground_y
    specs = [
        (-4, 88, 152, "#7C4E3E", "#5A362C", "#422A28"),
        (84, 88, 160, "#9A6650", "#724838", "#4A2E26"),
        (172, 88, 148, "#6E483E", "#4C302A", "#3B2624"),
        (260, 88, 162, "#A87A5C", "#7C5642", "#4E342A"),
        (348, 88, 154, "#865644", "#603B30", "#3E2624"),
        (436, 88, 158, "#94624E", "#6C4436", "#462C26"),
        (524, 88, 146, "#7A4C40", "#56342C", "#3C2422"),
    ]
    for idx, (bx, bw, bh, wall, shade, cornice) in enumerate(specs):
        # Main sandstone facade + shaded return plane
        c.rect("mid_architecture", bx, gy - bh, bw + 1, bh, grad=lin_grad(bx, gy - bh, bx + bw, gy, wall, shade))
        # Subtle weathered ashlar masonry courses (zero lines!)
        for r_i in range(13):
            ry_b = gy - bh + 12 + r_i * 10.2
            for k_i in range(3):
                ax_b = bx + 4 + ((r_i * 29 + k_i * 23 + idx * 11) % 62)
                c.rect("mid_architecture", ax_b, ry_b, 14, 3.0, mix(wall, "#FFF0DE", 0.14) if (r_i + k_i) % 2 == 0 else shade, a=0.28, rx=0.4)
        # Ornate projecting bracketed cornice + cast shadow
        c.cornice_dentils("mid_architecture", bx - 1, gy - bh - 9, bw + 2, 9.0, cornice, mix(cornice, "#EAD4BE", 0.35), "#26181A")
        # Projecting polygonal bay window on parlor + 2nd floor
        bay_x = bx + 10
        bay_w = bw * 0.44
        c.rect("mid_architecture", bay_x, gy - bh + 22, bay_w, bh - 44, shade, a=0.35)
        for r in range(3):
            wy = gy - bh + 24 + r * 32
            wh = 24.0 if r == 2 else 20.0
            is_lit = (idx + r) % 3 != 1
            # Upper/parlor bay window
            c.rect("mid_architecture", bay_x + 4, wy, bay_w - 8, wh, "#2E2A3A", rx=1.4)
            if is_lit:
                c.rect("lit_night", bay_x + 5.4, wy + 1.4, bay_w - 10.8, wh - 2.8, "#FFE09E", rx=1.0, a=0.88)
                # Cozy drawn curtain edge + hanging parlor pendant!
                c.rect("lit_night", bay_x + 5.4, wy + 1.4, 4.5, wh - 2.8, "#B86E52", a=0.48)
                c.rect("lit_night", bay_x + bay_w - 9.9, wy + 1.4, 4.5, wh - 2.8, "#B86E52", a=0.48)
                c.rect("lit_night", bay_x + bay_w * 0.5 - 0.5, wy + 1.4, 0.9, 6.0, "#3D2E30", a=0.72)
                c.ellipse("lit_night", bay_x + bay_w * 0.5, wy + 8.0, 1.9, 1.3, "#FFF8D8", a=0.92)
                c.rect("lit_night", bay_x + 4.8, wy + wh * 0.5, bay_w - 9.6, 1.3, "#3D2E30", a=0.88)
            else:
                c.poly("mid_architecture", [(bay_x + 6, wy + wh - 4), (bay_x + 18, wy + 3), (bay_x + 22, wy + 3), (bay_x + 10, wy + wh - 4)], "#A8C6DC", a=0.22)
            c.rect("mid_architecture", bay_x + 4, wy + wh * 0.5, bay_w - 8, 1.3, "#3E3236")
            c.rect("mid_architecture", bay_x + 2, wy + wh - 0.5, bay_w - 4, 2.8, "#D4BEAA")  # stone sill
            # Narrow upper side window above door
            if r < 2:
                swx = bx + bw * 0.62
                c.rect("mid_architecture", swx, wy, 20, wh, "#2E2A3A", rx=1.2)
                if (idx * 2 + r) % 3 == 0:
                    c.rect("lit_night", swx + 1.4, wy + 1.4, 17.2, wh - 2.8, "#FFD88E", rx=0.8, a=0.84)
                    c.rect("lit_night", swx + 1.0, wy + wh * 0.5, 18.0, 1.2, "#3D2E30", a=0.88)
                c.rect("mid_architecture", swx - 1.5, wy + wh - 0.5, 23, 2.6, "#D4BEAA")
        # Iconic flower box on alternating parlor sills
        if idx % 2 == 0:
            c.rect("mid_architecture", bay_x + 3, gy - 44, bay_w - 6, 4.4, "#5E3C2C", rx=0.8)
            for fx, fc in [(6, "#4E7848"), (12, "#D86E56"), (18, "#5E8A52"), (24, "#F2B858"), (30, "#4E7848")]:
                c.ellipse("mid_architecture", bay_x + fx, gy - 45.8, 3.0, 2.4, fc)
        # Carved sandstone entrance stoop + fanlight double-door + iron handrail + newel globe!
        sx = bx + bw * 0.56
        sw = bw * 0.36
        # Recessed dark-wood double door & arched fanlight transom
        c.arch_win("mid_architecture", sx + 4, gy - 54, sw - 8, 28, "#3B2824")
        c.rect("lit_night", sx + 7, gy - 46, sw - 14, 7.0, "#FFE4A6", a=0.90)  # glowing fanlight
        c.ellipse("mid_architecture", sx + sw * 0.5 + 3, gy - 34, 1.2, 1.2, "#DFB86C")  # brass doorknob
        # Carved stoop steps
        c.rect("mid_architecture", sx, gy - 26, sw, 26, shade)
        for st in range(5):
            c.rect("mid_architecture", sx, gy - 25 + st * 5.0, sw, 2.6, mix(wall, "#F0DCC6", 0.32))
        # Wrought-iron balustrade & glowing stoop newel lantern!
        c.rect("mid_architecture", sx - 1.2, gy - 34, 2.2, 34, "#24222C")
        c.rect("mid_architecture", sx + sw - 1.0, gy - 34, 2.2, 34, "#24222C")
        c.ellipse("mid_architecture", sx, gy - 36, 2.6, 2.6, "#FFF2C8")
        c.glow_halo(sx, gy - 36, 12, "#FFE090", "#E88E38", 0.72)
        # Low iron area-way basement fence beneath bay window + autumn ivy garlands!
        c.rect("mid_architecture", bay_x - 2, gy - 12, bay_w + 4, 1.5, "#262430")
        for fx in range(int(bay_x), int(bay_x + bay_w + 2), 6):
            c.rect("mid_architecture", fx, gy - 12, 1.1, 12, "#262430")
        if idx in (1, 4):
            for iv_i in range(6):
                c.ellipse("mid_architecture", bx + 6 + (iv_i % 2) * 3, gy - 16 - iv_i * 11, 3.8, 3.0, "#466E44" if iv_i % 3 != 0 else "#C45234", a=0.85)
        c.rect("mid_architecture", bay_x - 2, gy - 12, bay_w + 4, 1.5, "#262430")
        for fx in range(int(bay_x), int(bay_x + bay_w + 2), 6):
            c.rect("mid_architecture", fx, gy - 12, 1.1, 12, "#262430")


def _draw_park_and_sidewalk(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    gh = 320.0 - gy
    # Warm Park Slope limestone flagstone sidewalk (ZERO brick grids!)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, gh, grad=lin_grad(0, gy, 0, 320, "#B8A896", "#746458"))
    # Cobble curb apron edge
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 3.6, "#E2D4C0", a=0.72)
    c.rect("ground_surface", 0, gy + 12.0, PLACE_VB_W, 1.6, "#3C2D2C", a=0.22)
    # Perspectival hand-laid limestone flagstone slabs
    rows = [(14, 13, 52, 0.22), (31, 17, 72, 0.24), (52, 20, 90, 0.22), (74, 15, 108, 0.18)]
    for r_i, (dy, sh, avg_w, al) in enumerate(rows):
        sx = -14.0 + (r_i * 31) % 42
        k = 0
        while sx < PLACE_VB_W + 10:
            sw = avg_w + ((k * 19 + r_i * 23) % 26) - 10
            tone = "#DACABA" if (k + r_i) % 3 == 0 else ("#8A786A" if (k + r_i) % 3 == 1 else "#B4A290")
            c.poly("ground_surface", [(sx + 2, gy + dy), (sx + sw, gy + dy + 1), (sx + sw + 5, gy + dy + sh), (sx - 2, gy + dy + sh)], fill=tone, a=al)
            sx += sw + 5.0
            k += 1
    # Limestone micro-texture flecks
    for i in range(44):
        fx = (i * 57 + 13) % 948 + 6
        fy = gy + 16 + ((i * 21 + 5) % 68)
        c.ellipse("ground_surface", fx, fy, 1.8 + (i % 3) * 0.6, 0.9, "#483834" if i % 2 == 0 else "#ECE0D0", a=0.20)

    # Low limestone Prospect Park garden wall, flanking stone urn piers & boxwood hedges!
    c.rect("near_street", 614, gy - 16, 84, 16, "#BDB0A0", rx=1.2)
    c.rect("near_street", 612, gy - 18.5, 88, 3.2, "#E4D8C6", rx=0.8)
    c.rect("near_street", 808, gy - 16, 156, 16, "#BDB0A0", rx=1.2)
    c.rect("near_street", 806, gy - 18.5, 160, 3.2, "#E4D8C6", rx=0.8)
    for pix in (694.0, 808.0):
        c.rect("near_street", pix - 5, gy - 26, 10, 26, "#CFC4B4", rx=1.0)
        c.rect("near_street", pix - 6.5, gy - 28.5, 13, 3.2, "#ECE0D0", rx=0.8)
        c.ellipse("near_street", pix, gy - 32.5, 4.6, 3.8, "#5A4E4C")  # carved stone urn
        c.ellipse("near_street", pix, gy - 36.2, 5.2, 2.8, "#4E7848")
    for hx, hw in [(624, 52), (822, 64), (904, 52)]:
        c.path("near_street", f"M{hx},{gy - 18}Q{hx + hw * 0.25},{gy - 34},{hx + hw * 0.5},{gy - 28}Q{hx + hw * 0.78},{gy - 35},{hx + hw},{gy - 18}Z", fill="#466E44")

    # 5 SCULPTED BOTANICAL BEZIER AUTUMN TREES (crimson, amber, gold, sage — ZERO ellipse blobs!)
    c.botanical_tree(118, gy, 108, 44, 30, "#6E2E22", "#B85432", "#E88E44", "#FBD076", seed=4, bounce_glow=True)
    c.botanical_tree(334, gy, 114, 48, 32, "#7A481E", "#C8822E", "#F2BE4E", "#FDE696", seed=8, bounce_glow=True)
    c.botanical_tree(546, gy, 104, 42, 29, "#2E4A32", "#507848", "#8AB060", "#C8D67E", seed=12, bounce_glow=True)
    c.botanical_tree(660, gy, 118, 46, 33, "#6E2B26", "#AE4636", "#DE7E52", "#F8C284", seed=17, bounce_glow=True)
    c.botanical_tree(886, gy, 116, 48, 32, "#72441E", "#C27E32", "#F0BA4C", "#FDE490", seed=23, bounce_glow=True)

    # Slatted Prospect Park green-iron & wood benches w/ grounded shadows
    for bnx in (632.0, 824.0):
        c.ellipse("ground_surface", bnx + 18, gy + 2, 20, 3.2, "#241926", a=0.28)
        c.rect("near_street", bnx, gy - 11, 36, 3.2, "#9E724C", rx=0.8)
        c.rect("near_street", bnx, gy - 7, 36, 2.8, "#865E3E", rx=0.8)
        c.rect("near_street", bnx + 3, gy - 11, 2.2, 12, "#204032")
        c.rect("near_street", bnx + 31, gy - 11, 2.2, 12, "#204032")

    # Parked vintage bicycle w/ basket leaning against stoop fence (x=422)
    bx = 422.0
    for wx in (bx - 10, bx + 10):
        c.ellipse("near_street", wx, gy - 6.5, 6.4, 6.4, "#282430")
        c.ellipse("near_street", wx, gy - 6.5, 4.7, 4.7, "#8C7868")
        c.beam("near_street", wx - 4.2, gy - 6.5, wx + 4.2, gy - 6.5, 0.7, "#BEB4AA", 0.75)
        c.beam("near_street", wx, gy - 10.7, wx, gy - 2.3, 0.7, "#BEB4AA", 0.75)
    c.beam("near_street", bx - 10, gy - 6.5, bx - 1, gy - 14.2, 1.5, "#3E6E78")
    c.beam("near_street", bx - 1, gy - 14.2, bx + 8.2, gy - 14.2, 1.4, "#3E6E78")
    c.beam("near_street", bx + 8.2, gy - 14.2, bx + 10, gy - 6.5, 1.4, "#2A2630")
    c.rect("near_street", bx - 3.6, gy - 16.2, 5.2, 1.5, "#2A2630", rx=0.6)
    c.rect("near_street", bx + 9.0, gy - 15.6, 5.6, 4.4, "#B88A56", rx=0.8)

    # Drifting autumn leaves caught mid-air between trees & park lamps
    for idx, (lx, ly) in enumerate([
        (146, gy - 68), (168, gy - 44), (368, gy - 72), (388, gy - 48),
        (574, gy - 64), (686, gy - 58), (854, gy - 66), (912, gy - 42),
    ]):
        c.ellipse("near_street", lx, ly, 2.8, 1.4, "#F0B64A" if idx % 2 == 0 else "#D45834", a=0.82)
    # Vintage curved-neck NYC Park cast-iron streetlamps + Blue-Hour cones & bokeh
    for lx in (224, 466, 704, 932):
        c.rect("near_street", lx - 1.8, gy - 72, 3.6, 74, "#213E34")
        c.rect("near_street", lx - 3.8, gy - 8, 7.6, 8, "#193028", rx=1.2)
        c.cable_quad("near_street", lx, gy - 70, lx + 8, gy - 77, lx + 14, gy - 71, 1.8, "#213E34", steps=8)
        c.ellipse("near_street", lx + 14, gy - 68.5, 3.6, 2.6, "#FFF6D8")
        c.glow_halo(lx + 14, gy - 68.5, 24, "#FFE8A4", "#E89238", 0.80)
        c.poly("lit_night", [(lx + 11, gy - 66), (lx + 17, gy - 66), (lx + 48, gy + 18), (lx - 20, gy + 18)], grad=lin_grad(lx + 14, gy - 66, lx + 14, gy + 18, "#FFE096", "#FFE096", 0.22, 0.0))
        c.ellipse("lit_night", lx + 14, gy + 18, 52, 13, grad=rad_grad(lx + 14, gy + 18, 52, "#FFDC8C", "#E88E38", 0.36, 0.0))
        for bxp, byp, br in [(lx + 6, gy - 44, 1.3), (lx + 22, gy - 32, 1.1), (lx + 10, gy - 16, 1.2)]:
            c.ellipse("lit_night", bxp, byp, br, br, "#FFF4CE", a=0.52)

    # Thick wind-blown organic clusters of crimson/amber/ochre autumn leaves on flagstones!
    leaf_clusters = [
        (100, 6), (110, 10), (124, 5), (132, 14), (144, 22), (176, 30),
        (210, 18), (242, 42), (288, 26), (316, 7), (328, 12), (344, 6),
        (356, 16), (378, 38), (412, 24), (446, 48), (484, 28), (528, 8),
        (540, 11), (558, 6), (572, 16), (596, 34), (636, 22), (652, 7),
        (666, 12), (682, 8), (716, 32), (764, 44), (804, 20), (848, 36),
        (872, 7), (888, 11), (904, 6), (924, 26), (62, 34), (26, 22),
    ]
    for idx, (lx, dy) in enumerate(leaf_clusters):
        lcol = "#D45834" if idx % 3 == 0 else ("#F0B64A" if idx % 3 == 1 else "#C87236")
        c.ellipse("ground_surface", lx, gy + dy, 4.2, 2.0, lcol, a=0.86)
    # Warm Blue-Hour sidewalk puddle bounce pools
    c.ellipse("lit_night", 312, gy + 44, 72, 12, grad=rad_grad(312, gy + 44, 72, "#FFE0A4", "#7C8EAE", 0.30, 0.0))
    c.ellipse("lit_night", 752, gy + 48, 68, 12, grad=rad_grad(752, gy + 48, 68, "#FFE0A4", "#6E7A9E", 0.28, 0.0))


def build_park_slope() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="us/nyc/brooklyn/park_slope",
        name="Park Slope",
        subtitle="Brooklyn Brownstones · Grand Army Plaza Arch, Prospect Park & Autumn Canopy",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_atmosphere(c)
    _draw_far_park_ridge(c)
    _draw_park_pond_glimpse(c)
    _draw_grand_army_plaza_arch(c)
    _draw_brownstone_row(c)
    _draw_park_and_sidewalk(c)
    return c.to_scene_dict()
