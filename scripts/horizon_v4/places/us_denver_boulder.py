"""#032 Boulder, Colorado, USA — v6.1 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Pearl Street & Flatirons editorial craft:
  - Crisp Colorado alpine sunset alpenglow illuminating the iconic tilted red-sandstone
    FLATIRONS (5 dramatic ~50° Fountain Formation slabs with sunlit coral-terracotta
    faces, cool plum-indigo shadow flanks & diagonal sedimentary striations!)
  - Dark ponderosa pine foothill ridge hugging the Flatirons base + Chautauqua hint
  - Wide open Pearl Street Mall center vista framing the towering Flatirons beneath
    draped warm Edison festoon string lights
  - Left historic red-brick outdoor gear & espresso roastery + right buff-sandstone
    independent bookstore (sandstone lintels, book spines, pendants & striped awnings)
  - Warm varied terracotta/sandstone Pearl Street pedestrian pavers, alpine boulder
    planters, golden aspens, spruce silhouettes, wooden mall bench & vintage road bike!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_and_flatirons(c: PlaceSceneCanvas) -> None:
    c.rect(
        "sky_haze",
        0,
        0,
        PLACE_VB_W,
        198,
        grad=lin_grad(0, 0, 0, 198, "#E09070", "#FFE4B6", 0.0, 0.72),
    )
    c.cirrus_streak(482, 24, 224, 3.8, "#FFE6CA", 0.30)
    c.cirrus_streak(224, 34, 156, 3.2, "#FCD4CA", 0.24)
    c.cumulus_bank(620, 48, 188, 20, "#907EA2", "#CE909A", "#FDE0B6", a=0.38, seed=5)

    # ===== ICONIC MONUMENTAL FLATIRONS (Sculpted broad curved Fountain Formation sandstone slabs!) =====
    # Continuous broad dark-slate green mountain back-massif (NO spiky sky gaps!)
    c.path(
        "far_horizon",
        "M238,214L254,132Q296,94,344,108Q406,48,478,72Q538,56,598,92Q648,106,698,136L712,214Z",
        grad=lin_grad(0, 56, 0, 214, "#5A5A6C", "#2F423B"),
    )
    # Three massive overlapping rounded slanted sandstone monoliths leaning ~48° eastward!
    # Third Flatiron (right shoulder, furthest)
    c.path("far_horizon", "M516,204Q542,126,586,82Q608,76,620,104L656,204Z", grad=lin_grad(526, 204, 610, 80, "#BA624C", "#E08866"))
    c.path("far_horizon", "M588,82Q610,78,622,108L656,204L572,204Z", fill="#5E3642")
    # Second Flatiron (center monumental tilted slab)
    c.path("far_horizon", "M424,204Q462,106,518,62Q542,56,554,88L588,204Z", grad=lin_grad(434, 204, 540, 62, "#C86850", "#EA926E"))
    c.path("far_horizon", "M520,62Q544,58,556,92L588,204L494,204Z", fill="#663844")
    # First Flatiron (iconic towering hero slab on left-center!)
    c.path("far_horizon", "M314,206Q358,96,424,52Q448,48,460,82L498,206Z", grad=lin_grad(324, 206, 444, 54, "#D27054", "#F2A076"))
    c.path("far_horizon", "M426,52Q450,50,462,86L498,206L398,206Z", fill="#6A3B48")
    # Soft diagonal sandstone strata ribbons & warm sunset rim-light hugging the slabs
    for bx0, by0, bx1, by1 in [
        (338, 174, 412, 86), (364, 184, 434, 102),
        (446, 176, 512, 92), (470, 186, 530, 110),
        (536, 178, 586, 108),
    ]:
        c.beam("far_horizon", bx0, by0, bx1, by1, 2.6, "#F8BE92", a=0.22)
    c.beam("lit_night", 326, 184, 424, 54, 2.4, "#FFA676", a=0.36)
    c.beam("lit_night", 436, 182, 518, 64, 2.0, "#FFA676", a=0.30)

    # ===== Rolling Forested Chautauqua Foothills & Multi-Tier Ponderosa Clusters (ZERO sawtooth!) =====
    c.path(
        "mid_landmark",
        "M240,232L240,188Q310,162,388,176Q472,152,556,174Q634,158,700,182L700,232Z",
        grad=lin_grad(0, 152, 0, 232, "#3B5946", "#253A2E"),
    )
    # Organic multi-tier irregular ponderosa pines in asymmetric clusters along the ridge
    pine_clusters = [
        (286, 176, 26), (300, 172, 34), (314, 178, 22),
        (366, 176, 28), (382, 170, 38), (398, 176, 24),
        (468, 166, 30), (484, 160, 40), (500, 166, 26),
        (574, 174, 28), (590, 168, 36), (608, 174, 24),
        (652, 180, 26),
    ]
    for idx, (px, py, ph) in enumerate(pine_clusters):
        col = "#243C30" if idx % 2 == 0 else "#2E4B3B"
        # 3 stacked soft evergreen bough tiers (never sharp repetitive sawtooth!)
        for tier in range(3):
            tw = (ph * 0.42) * (1.0 - tier * 0.24)
            ty_top = py - ph * (0.48 + tier * 0.26)
            ty_bot = py - ph * (0.14 + tier * 0.24) + 12
            c.poly("mid_landmark", [(px - tw, ty_bot), (px, ty_top), (px + tw, ty_bot)], col if tier < 2 else mix(col, "#5C8058", 0.22))


def _draw_pearl_street_facades(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Left Hero: Historic Boulder Red-Brick Outdoor Gear & Espresso Roastery =====
    lx, lw, lt = 0.0, 286.0, 74.0
    c.rect("mid_architecture", lx, lt, lw, gy - lt, grad=lin_grad(lx, lt, lx + lw, lt, "#AE523E", "#8A3E30"))
    c.cornice_dentils("mid_architecture", lx, lt, lw, 13, "#3C625A", "#86AFA2", "#261616")
    # Offset kiln-fired red brick texture patches
    for i in range(16):
        bx = 16 + ((i * 47) % 244)
        by = lt + 22 + ((i * 23) % 80)
        c.rect("mid_architecture", bx, by, 18, 6.0, "#C46850" if i % 2 == 0 else "#763428", a=0.25)
    for row in range(2):
        wy = lt + 26 + row * 38
        for ci in range(4):
            wx = 20 + ci * 64
            c.rect("mid_architecture", wx - 2, wy - 4, 40, 4.5, "#D6C6AA")  # sandstone lintel
            c.rect("mid_architecture", wx, wy, 36, 26, "#2C3640")
            if (row + ci) % 3 != 1:
                c.rect("lit_night", wx + 1.2, wy + 1.2, 33.6, 23.6, "#FFD480", a=0.76)
            c.rect("mid_architecture", wx + 17.2, wy, 1.6, 26, "#282E34")
            c.rect("lit_night", wx + 17.2, wy, 1.6, 26, "#282E34", a=0.88)
    # Ground-floor espresso roastery & outdoor shop glowing windows + forest awning
    c.rect("mid_architecture", 16, 184, 248, 48, "#2A2C30")
    c.rect("lit_night", 20, 188, 240, 42, "#FFD884", a=0.82)
    for px_l in (64, 134, 204):
        c.rect("mid_architecture", px_l - 0.6, 188, 1.2, 13, "#2A1F1D")
        c.ellipse("mid_architecture", px_l, 202, 4.0, 2.4, "#FFF6D2")
        c.rect("lit_night", px_l - 0.6, 188, 1.2, 13, "#2A1F1D", a=0.88)
    c.scalloped_awning("mid_architecture", 12, 176, 256, 11, 16, "#2F584A", "#F4ECE0", "#1E1618")

    # ===== Right Hero: Warm Buff-Sandstone Independent Bookstore & Bakery =====
    rx, rw, rt = 674.0, 290.0, 78.0
    c.rect("mid_architecture", rx, rt, rw, gy - rt, grad=lin_grad(rx, rt, rx + rw, rt, "#E0CEAF", "#BBA684"))
    c.cornice_dentils("mid_architecture", rx - 2, rt, rw + 4, 12, "#C4B08E", "#F6EBD6", "#463830")
    # Decorative arched central parapet gable
    c.path("mid_architecture", f"M{_r(rx + 84)},{_r(rt)}Q{_r(rx + 144)},{_r(rt - 22)},{_r(rx + 204)},{_r(rt)}Z", fill="#D6C2A0")
    for row in range(2):
        wy = rt + 26 + row * 38
        for ci in range(4):
            wx = rx + 22 + ci * 64
            c.arch_win("mid_architecture", wx, wy, 36, 28, "#2C3640")
            if (row + ci) % 3 != 0:
                c.arch_win("lit_night", wx + 1.5, wy + 1.5, 33, 25, "#FFCE76", a=0.76)
            c.rect("mid_architecture", wx + 17.2, wy + 6, 1.6, 22, "#282E34")
            c.rect("lit_night", wx + 17.2, wy + 6, 1.6, 22, "#282E34", a=0.88)
    # Glowing bookstore display window showing colorful book spines & crisp mullions!
    c.rect("mid_architecture", rx + 18, 184, 248, 48, "#2A2C30")
    c.rect("lit_night", rx + 22, 188, 240, 42, "#FFDC88", a=0.80)
    for si, scol in enumerate(["#A84434", "#36685C", "#D89A36", "#5C5482", "#C45E4A", "#46768A", "#C48A3E"]):
        c.rect("mid_architecture", rx + 36 + si * 30, 204, 18, 20, scol)
        c.rect("lit_night", rx + 36 + si * 30, 204, 18, 20, scol, a=0.78)
    for mx_b in (rx + 98, rx + 182):
        c.rect("mid_architecture", mx_b, 186, 2.2, 44, "#2A2C30")
        c.rect("lit_night", mx_b, 186, 2.2, 44, "#2A2C30", a=0.90)
    c.scalloped_awning("mid_architecture", rx + 14, 176, 256, 11, 16, "#B6583E", "#F6ECE0", "#1E1618")

    # Warm Edison festoon string lights draped cleanly across the Flatirons Mall vista!
    c.cable_quad("near_street", 286, 138, 480, 164, 674, 140, 1.5, "#3A3236")
    for i in range(11):
        t = (i + 1) / 12.0
        mt = 1.0 - t
        fx = mt * mt * 286 + 2 * mt * t * 480 + t * t * 674
        fy = mt * mt * 138 + 2 * mt * t * 164 + t * t * 140 + 3.2
        c.ellipse("near_street", fx, fy, 2.4, 2.8, "#FFF4C8")
        c.glow_halo(fx, fy, 13, "#FFE28A", "#E88232", 0.40)


def _draw_pearl_street_mall_ground(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Warm Varied Terracotta/Sandstone Pearl Street Mall Pavers (ZERO uniform dark grid!) =====
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 92, grad=lin_grad(0, gy - 2, 0, gy + 90, "#C8A488", "#9B7A62"))
    # Organic varied staggered sandstone & clay paver washes
    for i in range(44):
        px = (i * 71 + (i * i * 13)) % 920
        py = gy + 2 + ((i * 29 + i * 7) % 68)
        pw = 34 + (i % 4) * 14
        ph = 9 + (i % 3) * 3
        col = "#D8B696" if i % 3 == 0 else ("#B48E72" if i % 3 == 1 else "#CCA88E")
        c.rect("ground_surface", px, py, pw, ph, col, a=0.38, rx=1.4)
    # Soft stone garden planter edge bands framing center mall promenade
    c.rect("ground_surface", 0, gy + 16, PLACE_VB_W, 2.0, "#7E6454", a=0.32)

    # Soft feathered radial warm storefront light pools spilling onto Pearl Street pavers
    for sx, r_s, col, a0 in [(140, 108, "#FFD882", 0.24), (810, 108, "#FFD882", 0.24), (480, 62, "#FFE092", 0.16)]:
        c.ellipse("lit_night", sx, gy + 14, r_s, 18, grad=rad_grad(sx, gy + 14, r_s, col, "#E88232", a0, 0.0))

    # Golden Colorado Autumn Aspen Trees cleanly framing the open Flatirons vista
    c.botanical_tree(
        tx=304,
        gy=gy + 2,
        height=134,
        crown_rx=38,
        crown_ry=32,
        deep_col="#7C5622",
        mid_col="#C6942E",
        hi_col="#EECC48",
        rim_col="#FEF092",
        bark_dark="#6E665C",
        bark_lit="#DCD6CA",
        seed=6,
        bounce_glow=True,
    )
    c.botanical_tree(
        tx=656,
        gy=gy + 2,
        height=130,
        crown_rx=38,
        crown_ry=32,
        deep_col="#704E20",
        mid_col="#BA8C2A",
        hi_col="#E8C242",
        rim_col="#FDE688",
        bark_dark="#6E665C",
        bark_lit="#DCD6CA",
        seed=12,
        bounce_glow=True,
    )

    # Scattered golden aspen leaves on Pearl Street pavers
    for i in range(28):
        lx = 24 + ((i * 89 + i * i * 7) % 912)
        ly = gy + 2 + ((i * 23 + i * i * 5) % 64)
        c.ellipse("ground_surface", lx, ly, 2.3 + (i % 2), 1.0, "#F0C842" if i % 2 == 0 else "#CE842C", a=0.78)

    # Wooden & Dark-Iron Pearl Street Mall Bench + Alpine Wildflower Boulder Planter (ON ground_surface!)
    bx = 442.0
    for lay, al in [("ground_surface", 1.0), ("lit_night", 0.90)]:
        c.rect(lay, bx, gy - 6, 48, 3.6, "#8C5E3C", a=al)
        c.rect(lay, bx, gy - 1.5, 48, 3.4, "#A06C44", a=al)
        c.rect(lay, bx + 4, gy + 1.5, 3.0, 9.5, "#2C2E32", a=al)
        c.rect(lay, bx + 41, gy + 1.5, 3.0, 9.5, "#2C2E32", a=al)

    # Boulder gravel planter w/ alpine columbine wildflowers left-center
    c.ellipse("ground_surface", 364, gy + 10, 20, 9, "#7C766E")
    c.ellipse("ground_surface", 358, gy + 8, 12, 6, "#9C948A")
    for wx, wy, col in [(352, gy + 2, "#8A7CD4"), (360, gy + 0, "#F8F4EC"), (370, gy + 2, "#8A7CD4"), (366, gy + 4, "#F0B838")]:
        c.ellipse("ground_surface", wx, wy, 2.6, 2.2, col)

    # Classic Vintage Red Road Bicycle locked to Pearl Street steel loop rack
    bk = 548.0
    c.rect("ground_surface", bk - 10, gy - 5, 20, 17, "#30343A", rx=5.0)
    c.rect("ground_surface", bk - 7.5, gy - 2.5, 15, 14.5, "#BA967A", rx=3.5)
    for wx_b in (bk - 13, bk + 11):
        c.ellipse("ground_surface", wx_b, gy + 6, 8.0, 8.0, "#26282C")
        c.ellipse("ground_surface", wx_b, gy + 6, 5.6, 5.6, "#BA967A")
        c.ellipse("ground_surface", wx_b, gy + 6, 1.5, 1.5, "#5C6066")
    c.beam("ground_surface", bk - 13, gy + 6, bk - 2, gy - 3, 2.0, "#C44634")
    c.beam("ground_surface", bk - 2, gy - 3, bk + 11, gy + 6, 2.0, "#C44634")
    c.beam("ground_surface", bk - 2, gy - 3, bk + 1, gy + 6, 2.0, "#C44634")
    c.beam("ground_surface", bk + 11, gy + 6, bk + 7, gy - 8, 1.8, "#C44634")

    # Warm Pearl Street globe pedestrian lamps cleanly inside vista gap (zero tree overlap!)
    for lx in (348.0, 612.0):
        c.rect("near_street", lx - 2.0, gy - 84, 4.0, 92, "#2E3A36")
        c.ellipse("near_street", lx, gy - 88, 5.6, 6.4, "#FFF4D2")
        c.glow_halo(lx, gy - 88, 24, "#FFE498", "#E88232", 0.44)


def build_boulder() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="us/denver/boulder",
        name="Boulder",
        subtitle="The Flatirons · Pearl Street Mall · Colorado",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_flatirons(c)
    _draw_pearl_street_facades(c)
    _draw_pearl_street_mall_ground(c)
    return c.to_scene_dict()
