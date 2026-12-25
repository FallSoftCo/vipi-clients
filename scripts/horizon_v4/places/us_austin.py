"""#022 Austin, Texas, USA — v6.1 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Lady Bird Lake & Texas Hill Country editorial craft:
  - Broad amber-peach & coral Texas sunset fading into warm plum-indigo twilight
  - Unmistakable Downtown Austin skyline across Lady Bird Lake:
    * The iconic frosted-blue glass owl-crown of the FROST BANK TOWER
    * The stacked cantilevered shifting glass blocks of THE INDEPENDENT ("Jenga Tower")
    * The sunset-pink granite dome of the TEXAS STATE CAPITOL peeking left-center
    * Varied modern Austin waterfront glass towers w/ lit twilight office bands
  - Star hero landmark spanning Lady Bird Lake:
    * CONGRESS AVENUE BRIDGE (cream concrete piers, 5 sweeping parabolic arches, steel deck
      railings & golden streetlamp necklace reflected down into the lake!)
    * Iconic DUSK BAT EMERGENCE: delicate ribbon swarm of tiny Mexican free-tailed bat
      silhouettes sweeping gracefully out from beneath the bridge into the sunset sky!
  - Shimmering Lady Bird Lake with broken skyline reflections, kayak w/ paddler & shoreline reeds
  - Foreground Ann & Roy Butler crushed decomposed-granite trail (ZERO brick grid!) framed by
    sprawling Texas Live Oaks, pale Hill Country limestone boulders & clusters of bluebonnets!
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _bat_silhouette(c: PlaceSceneCanvas, bx: float, by: float, sc: float, flap: float, layer: str = "sky_haze") -> None:
    """Delicate curved Mexican free-tailed bat silhouette soaring in the dusk emergence ribbon."""
    w = 6.2 * sc
    h = 2.6 * sc * flap
    c.path(
        layer,
        f"M{_r(bx - w)},{_r(by - h)}Q{_r(bx - w * 0.45)},{_r(by - h * 1.45)},{_r(bx)},{_r(by - 0.5 * sc)}"
        f"Q{_r(bx + w * 0.45)},{_r(by - h * 1.45)},{_r(bx + w)},{_r(by - h)}"
        f"Q{_r(bx + w * 0.5)},{_r(by + 0.6 * sc)},{_r(bx)},{_r(by + 1.2 * sc)}"
        f"Q{_r(bx - w * 0.5)},{_r(by + 0.6 * sc)},{_r(bx - w)},{_r(by - h)}Z",
        fill="#2E2634",
        a=0.78,
    )


def _draw_sky_and_austin_skyline(c: PlaceSceneCanvas) -> None:
    wl = 178.0
    # Warm wide Texas amber-coral sunset wash
    c.rect("sky_haze", 0, 22, PLACE_VB_W, 158, grad=lin_grad(0, 22, 0, 180, "#F09B78", "#FFE6B4", 0.0, 0.72))
    c.ellipse("sky_haze", 290, 134, 150, 150, grad=rad_grad(290, 134, 150, "#FFF4CE", "#F8A068", 0.36, 0.0))
    c.cirrus_streak(186, 28, 212, 4.0, "#FFE4CA", 0.30)
    c.cirrus_streak(688, 24, 198, 3.6, "#FCD4CA", 0.28)
    c.cumulus_bank(154, 58, 218, 22, "#9A84AA", "#D6949C", "#FDE0BA", a=0.40, seed=4)
    c.cumulus_bank(792, 52, 232, 24, "#8E7CA2", "#CE8E9A", "#FCD8B2", a=0.38, seed=9)

    # Soft rolling Texas Hill Country distant ridge behind skyline
    c.path(
        "far_horizon",
        "M0,178Q120,148,260,162Q380,154,500,166Q640,146,790,158Q890,152,964,164L964,180L0,180Z",
        fill="#72708C",
        a=0.60,
    )

    # ===== Plane 1: Far Austin Glass High-Rises (richer multi-column lit windows!) =====
    for tx, tw, th in [
        (178, 26, 56), (208, 30, 66), (242, 24, 52), (346, 30, 68), (382, 28, 86),
        (416, 26, 60), (546, 30, 74), (582, 28, 62), (616, 32, 84), (656, 28, 64), (692, 30, 56),
    ]:
        c.rect("far_horizon", tx, wl - th, tw, th, "#5A6C88", a=0.82)
        c.rect("far_horizon", tx, wl - th, 2.0, th, "#FFDDB8", a=0.38)
        for wy in range(int(wl - th + 8), int(wl - 10), 8):
            if (tx + wy) % 5 == 0:
                continue
            cols = max(2, int((tw - 6) // 8))
            cw = (tw - 8) / cols
            for ci in range(cols):
                if (tx + wy + ci * 7) % 3 == 0:
                    continue
                c.rect(
                    "lit_night",
                    tx + 4 + ci * cw,
                    wy,
                    cw - 2.0,
                    2.6,
                    "#FFE096" if ((ci + wy) % 2 == 0) else "#A8E0EE",
                    a=0.66,
                )

    # ===== Iconic Sunset-Pink Granite TEXAS STATE CAPITOL DOME (left-center!) =====
    cx, cy = 286.0, wl - 42.0
    c.rect("far_horizon", cx - 32, cy + 16, 64, 28, "#D49E8E")
    c.rect("far_horizon", cx - 18, cy + 2, 36, 16, "#E2B2A2")
    c.path(
        "far_horizon",
        f"M{_r(cx - 16)},{_r(cy + 2)}Q{_r(cx - 14)},{_r(cy - 24)},{_r(cx)},{_r(cy - 26)}"
        f"Q{_r(cx + 14)},{_r(cy - 24)},{_r(cx + 16)},{_r(cy + 2)}Z",
        grad=lin_grad(cx - 15, cy - 26, cx + 15, cy + 2, "#F2C6B4", "#B87C70"),
    )
    for rib in (-7, 0, 7):
        c.beam("far_horizon", cx + rib, cy + 1, cx + rib * 0.14, cy - 24, 0.9, "#FAF0E6", a=0.58)
    c.rect("far_horizon", cx - 2.6, cy - 33, 5.2, 7.2, "#E8B8A4")
    c.rect("far_horizon", cx - 0.9, cy - 41, 1.8, 9.0, "#F6DE98")
    c.glow_halo(cx, cy - 22, 22, "#FFE4A6", "#F09A48", 0.34)

    # ===== Iconic FROST BANK TOWER (frosted blue-glass stepped OWL CROWN!) =====
    fx, fw, fy = 456.0, 34.0, wl - 104.0
    c.rect("far_horizon", fx, fy + 26, fw, 78, grad=lin_grad(fx, fy, fx + fw, fy, "#7DB6C8", "#426E84"))
    # Signature stepped frosted-glass owl-crown facets!
    c.poly("far_horizon", [(fx + 2, fy + 26), (fx + 7, fy + 10), (fx + fw - 7, fy + 10), (fx + fw - 2, fy + 26)], "#9AD0DE")
    c.poly("far_horizon", [(fx + 7, fy + 10), (fx + 10, fy - 4), (fx + fw - 10, fy - 4), (fx + fw - 7, fy + 10)], "#B6E2EC")
    # Twin illuminated diagonal glass "owl ears" peaking at crown!
    c.poly("far_horizon", [(fx + 10, fy - 4), (fx + 12, fy - 14), (fx + 16, fy - 4)], "#D8F4FA")
    c.poly("far_horizon", [(fx + fw - 16, fy - 4), (fx + fw - 12, fy - 14), (fx + fw - 10, fy - 4)], "#D8F4FA")
    c.rect("lit_night", fx + 8, fy + 12, fw - 16, 10, "#C4F2FF", a=0.72)
    for wy in range(int(fy + 30), int(wl - 6), 8):
        c.rect("far_horizon", fx + 2, wy, fw - 4, 1.4, "#A6D4E0", a=0.38)
        if wy % 16 == 0:
            c.rect("lit_night", fx + 4, wy + 2, fw - 8, 3.0, "#FFE296", a=0.68)

    # ===== Iconic THE INDEPENDENT ("Jenga Tower" — shifting cantilevered stacked cubes!) =====
    jx, jw = 504.0, 26.0
    tiers = [
        (0, 18, 0), (18, 16, -4), (34, 18, 3), (50, 18, -3), (68, 18, 4), (86, 16, -2),
    ]
    cur_y = wl
    for _, th, shift in tiers:
        cur_y -= th
        c.rect("far_horizon", jx + shift, cur_y, jw, th, grad=lin_grad(jx + shift, cur_y, jx + shift + jw, cur_y, "#84A4BC", "#4B647C"))
        c.rect("far_horizon", jx + shift, cur_y, jw, 1.6, "#C4DCE8", a=0.45)
        c.rect("lit_night", jx + shift + 4, cur_y + 5, jw - 8, 3.0, "#FFE4A2" if (int(cur_y) % 2 == 0) else "#B6E8F6", a=0.70)

    # Soft leafy river shoreline bank separating skyline from Lady Bird Lake!
    c.path("far_horizon", f"M0,{wl}Q140,{wl - 14},320,{wl - 4}Q580,{wl - 12},964,{wl - 2}L964,{wl + 4}L0,{wl + 4}Z", fill="#2D4C42", a=0.92)


def _draw_lady_bird_lake_and_bridge(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    wl = 178.0
    # ===== Lady Bird Lake Shimmering Teal-Amber Water =====
    c.rect("mid_water", 0, wl, PLACE_VB_W, gy - wl + 2, grad=lin_grad(0, wl, 0, gy, "#3B7E96", "#1C4F68"))
    # Vertical broken sunset & tower reflections shimmering softly on the calm lake!
    for rx, rw, rcol in [(286, 18, "#F2B68E"), (472, 22, "#9CE2F2"), (516, 16, "#FFE2A6"), (386, 16, "#D8A688"), (630, 18, "#8ED2E6")]:
        for i in range(6):
            c.wave_glint("mid_water", rx + ((i * 7) % 5) - 2, wl + 5 + i * 7.2, rw - i * 1.4, 1.4, rcol, 0.34 - i * 0.04)
    for wx, wy, wl_g in [(112, 194, 42), (218, 212, 48), (344, 204, 52), (598, 216, 46), (764, 202, 54), (866, 218, 42)]:
        c.wave_glint("mid_water", wx, wy, wl_g, 1.3, "#DCF4FA", 0.38)

    # ===== Hero Landmark: CONGRESS AVENUE BRIDGE spanning edge-to-edge across Lady Bird Lake! =====
    by = 192.0
    # Concrete roadway deck extending solidly shore-to-shore
    c.rect("mid_landmark", 0, by - 5.0, PLACE_VB_W + 4, 6.2, "#E4DAC6")
    c.rect("mid_landmark", 0, by + 1.2, PLACE_VB_W + 4, 2.2, "#A69B8A")
    # 7 classic cream-concrete parabolic arches & piers standing solidly in lake water!
    span_w = 132.0
    for i in range(8):
        px = 16.0 + i * span_w
        c.rect("mid_landmark", px - 7.5, by + 1.0, 15.0, gy - by + 2, grad=lin_grad(px - 7.5, by, px + 7.5, by, "#DDD2BE", "#9E9282"))
        c.wave_glint("mid_water", px, by + 24.0, 22.0, 1.6, "#E2FCFF", 0.56)
        if i < 7:
            ax0 = px + 7.5
            ax1 = px + span_w - 7.5
            acx = (ax0 + ax1) * 0.5
            c.path(
                "mid_landmark",
                f"M{_r(ax0)},{_r(by + 16)}Q{_r(acx)},{_r(by - 2)},{_r(ax1)},{_r(by + 16)}"
                f"L{_r(ax1)},{_r(by + 1.0)}L{_r(ax0)},{_r(by + 1.0)}Z",
                fill="#C8BDA8",
            )
            c.path(
                "mid_landmark",
                f"M{_r(ax0 + 4)},{_r(by + 16)}Q{_r(acx)},{_r(by + 1.5)},{_r(ax1 - 4)},{_r(by + 16)}"
                f"Q{_r(acx)},{_r(by + 5.5)},{_r(ax0 + 4)},{_r(by + 16)}Z",
                fill="#4E4C58",
                a=0.52,
            )
    # Bridge pedestrian railing & warm vintage deck streetlamp necklace!
    c.rect("mid_landmark", 0, by - 9.0, PLACE_VB_W + 4, 1.4, "#5A5452")
    for lx in range(82, 920, 66):
        c.rect("mid_landmark", lx - 0.9, by - 19, 1.8, 14, "#3A3638")
        c.ellipse("lit_night", lx, by - 20.5, 2.4, 2.4, "#FFF2BA")
        c.glow_halo(lx, by - 20.5, 13, "#FFD882", "#EA8838", 0.50)
        # Golden shimmer reflection column falling vertically under each bridge lamp!
        c.wave_glint("lit_night", lx, by + 26, 8.0, 2.2, "#FFD888", 0.42)

    # ===== ICONIC AUSTIN DUSK BAT EMERGENCE sweeping in front of bridge & skyline! =====
    for i in range(20):
        t = i / 19.0
        bx = 428.0 + t * 238.0 + math.sin(t * 7.0) * 14.0
        by_b = 196.0 - t * 144.0 - math.sin(t * 4.5) * 12.0
        sc = 0.58 + (i % 4) * 0.14
        flap = 0.65 + ((i * 3) % 5) * 0.14
        _bat_silhouette(c, bx, by_b, sc, flap, layer="near_street")
        if i % 2 == 0:
            _bat_silhouette(c, bx + 12.0, by_b + 7.5, sc * 0.80, 0.9, layer="near_street")

    # Bright coral-yellow recreational kayak gliding across Lady Bird Lake!
    kx, ky = 338.0, 221.0
    c.path("mid_water", f"M{_r(kx - 20)},{_r(ky)}Q{_r(kx)},{_r(ky - 4.2)},{_r(kx + 20)},{_r(ky)}Q{_r(kx)},{_r(ky + 3.4)},{_r(kx - 20)},{_r(ky)}Z", fill="#F2BA3E")
    c.ellipse("mid_water", kx - 1, ky - 6.8, 1.8, 2.0, "#3A363E")
    c.rect("mid_water", kx - 2.8, ky - 5.0, 3.6, 4.6, "#E25C48", rx=0.8)
    c.beam("mid_water", kx - 10, ky - 7, kx + 10, ky + 1.5, 1.0, "#362C28")
    c.wave_glint("mid_water", kx - 22, ky + 3.2, 24, 1.1, "#E8FCFF", 0.56)


def _draw_granite_trail_live_oaks_and_bluebonnets(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Ann & Roy Butler Decomposed-Granite Hike-and-Bike Trail (ZERO brick grid!) =====
    # Lush grassy shoreline berm
    c.path(
        "ground_surface",
        f"M0,{gy - 2}Q240,{gy - 8},480,{gy - 1}Q720,{gy + 4},964,{gy - 4}L964,{gy + 16}L0,{gy + 16}Z",
        fill="#5C7C46",
    )
    # Warm crushed peach-ochre decomposed-granite Texas running trail!
    c.rect("ground_surface", 0, gy + 12, PLACE_VB_W, 80, grad=lin_grad(0, gy + 12, 0, 320, "#DFC8A6", "#B69C78"))
    # Subtle natural gravel pebbles & grass edge tufts
    for i in range(36):
        px = 18 + ((i * 53) % 924)
        py = gy + 18 + ((i * 29) % 62)
        c.ellipse("ground_surface", px, py, 2.0 + (i % 2) * 0.8, 1.0, "#9E8668" if i % 2 == 0 else "#EFE0C6", a=0.58)
    # Split-timber rustic trail curb edging the grassy lake bank
    c.rect("ground_surface", 0, gy + 11, PLACE_VB_W, 3.2, "#7C5E42", a=0.80)

    # Pale Hill Country limestone boulders tucked along shoreline bank!
    for bx, bw, bh in [(152, 22, 10), (176, 16, 8), (748, 24, 11), (776, 18, 8.5)]:
        c.path(
            "ground_surface",
            f"M{_r(bx - bw * 0.5)},{_r(gy + 10)}L{_r(bx - bw * 0.34)},{_r(gy + 10 - bh)}"
            f"L{_r(bx + bw * 0.2)},{_r(gy + 10 - bh * 1.1)}L{_r(bx + bw * 0.52)},{_r(gy + 10)}Z",
            fill="#CFC6B4",
        )
        c.poly("ground_surface", [(bx + bw * 0.1, gy + 10 - bh * 1.08), (bx + bw * 0.52, gy + 10), (bx + bw * 0.08, gy + 10)], "#9E9484", a=0.45)

    # Iconic Texas BLUEBONNET wildflower clusters dotting the grassy berm!
    for fx in (198, 212, 224, 672, 686, 702, 718):
        fy = gy + 5.0 + ((fx * 7) % 5)
        c.rect("ground_surface", fx - 0.6, fy - 7, 1.2, 7.5, "#38603A")
        c.ellipse("ground_surface", fx, fy - 8.5, 2.2, 4.0, "#2F58A8")
        c.ellipse("ground_surface", fx, fy - 11.2, 1.4, 1.4, "#F8F4F0")

    # ===== Sprawling Texas Live Oaks Framing Both Ends of Lady Bird Lake! =====
    c.botanical_tree(
        tx=68,
        gy=gy + 6,
        height=148,
        crown_rx=68,
        crown_ry=42,
        deep_col="#224230",
        mid_col="#3D6844",
        hi_col="#769452",
        rim_col="#EFC476",
        bark_dark="#44342C",
        bark_lit="#7C6456",
        seed=2,
        bounce_glow=True,
    )
    c.botanical_tree(
        tx=892,
        gy=gy + 6,
        height=152,
        crown_rx=66,
        crown_ry=44,
        deep_col="#224230",
        mid_col="#3B6442",
        hi_col="#729050",
        rim_col="#EFC476",
        bark_dark="#44342C",
        bark_lit="#7C6456",
        seed=8,
        bounce_glow=True,
    )
    # Warm wooden Butler Trail bench overlooking Lady Bird Lake!
    bnx, bny = 612.0, gy + 10.0
    c.rect("near_street", bnx - 22, bny - 14, 44, 3.2, "#9A6C44", rx=0.6)
    c.rect("near_street", bnx - 22, bny - 9, 44, 2.8, "#825838", rx=0.6)
    c.rect("near_street", bnx - 18, bny - 15, 2.4, 15, "#32383A")
    c.rect("near_street", bnx + 15.6, bny - 15, 2.4, 15, "#32383A")
    # Warm modern trail bollard lights
    for lx in (272, 480, 718):
        c.rect("near_street", lx - 2.0, gy + 2, 4.0, 14, "#364044", rx=0.8)
        c.rect("near_street", lx - 1.5, gy + 4, 3.0, 3.4, "#FFF2C8")
        c.glow_halo(lx, gy + 5.5, 11, "#FFE088", "#EA8838", 0.36)


def build_austin() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="us/austin",
        name="Austin",
        subtitle="Congress Ave Bridge · Lady Bird Lake · TX",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_austin_skyline(c)
    _draw_lady_bird_lake_and_bridge(c)
    _draw_granite_trail_live_oaks_and_bluebonnets(c)
    return c.to_scene_dict()
