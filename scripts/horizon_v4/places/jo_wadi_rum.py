"""#156 Jordan · Wadi Rum — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Valley of the Moon, Seven Pillars & Bedouin Camp (shard-04):
  - Vast luminous Martian-apricot to deep desert-indigo twilight sky with rich
    starfield, faint diagonal Milky Way stardust band & crisp crescent moon
  - Hero geology: Cathedral-scale striated rose-crimson & terracotta sandstone
    JEBELS (Seven Pillars of Wisdom!), natural sandstone rock bridge arch,
    vertical cliff fissures & windswept talus aprons!
  - Sweeping wind-rippled apricot-ochre Wadi Rum sand dunes carved in sunlit-left /
    cool-violet-plum-shaded-right Monument Valley facets
  - Foreground Bedouin desert camp: Black-and-cream woven goat-hair bait al-sha'ar
    tent with glowing warm brass lantern, crimson woven rugs, crackling stone-ring
    campfire with rising ember sparks, brass dallah coffee pot, grazing camel
    caravan silhouette & wind-rippled red-sand foreground!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _camel_silhouette(c: PlaceSceneCanvas, layer: str, x: float, y: float, sc: float = 1.0, col: str = "#4E2A22") -> None:
    """Graceful silhouetted dromedary camel walking across the desert ridge."""
    c.ellipse(layer, x, y - 10 * sc, 9.5 * sc, 5.2 * sc, col)
    c.ellipse(layer, x, y - 14.5 * sc, 4.8 * sc, 4.2 * sc, col)
    c.path(layer, f"M{x + 7 * sc},{y - 10 * sc}Q{x + 12 * sc},{y - 12 * sc},{x + 13 * sc},{y - 19 * sc}L{x + 17 * sc},{y - 19.5 * sc}L{x + 16.5 * sc},{y - 16 * sc}Q{x + 14 * sc},{y - 10 * sc},{x + 9 * sc},{y - 7 * sc}Z", col)
    for lx in (-6.5, -3.5, 4.0, 6.8):
        c.rect(layer, x + lx * sc, y - 7 * sc, 1.5 * sc, 8.2 * sc, col)
    c.path(layer, f"M{x - 9 * sc},{y - 9 * sc}L{x - 11.5 * sc},{y - 4 * sc}L{x - 10.5 * sc},{y - 3.6 * sc}L{x - 8 * sc},{y - 8 * sc}Z", col)


def _draw_sky_and_jebels(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 196, grad=lin_grad(0, 0, 0, 196, "#141A3E", "#F8965A", 0.0, 0.96))
    c.rect("sky_haze", 0, 44, PLACE_VB_W, 152, grad=lin_grad(0, 44, 0, 196, "#B44A52", "#FFE2A6", 0.0, 0.48))
    c.ellipse("sky_haze", 480, 134, 310, 120, grad=rad_grad(480, 134, 310, "#FFF4CE", "#E0683E", 0.56, 0.0))
    # Seamless soft radial-gradient Milky Way stardust veil (zero hard ellipse edges!)
    for mx0, my0, mrx, mry, ma in [
        (356, 28, 150, 56, 0.16), (482, 52, 170, 62, 0.18), (608, 74, 150, 52, 0.14),
    ]:
        c.ellipse("lit_night", mx0, my0, mrx, mry, grad=rad_grad(mx0, my0, mrx, "#B6CCFF", "#384682", ma, 0.0))
    c.cirrus_streak(186, 24, 194, 2.8, "#FFE0B4", 0.26)
    c.cirrus_streak(742, 20, 190, 2.8, "#F2B0BC", 0.24)
    c.cumulus_bank(312, 46, 148, 12, "#624066", "#C46C6E", "#FFE0A8", a=0.34, seed=41)
    c.cumulus_bank(668, 40, 158, 13, "#543860", "#B8646C", "#FCD4A0", a=0.34, seed=69)
    mx, my = 846.0, 28.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.8)},{_r(my - 6.8)}Q{_r(mx + 6.0)},{_r(my)},{_r(mx - 3.8)},{_r(my + 6.8)}"
        f"Q{_r(mx + 1.5)},{_r(my)},{_r(mx - 3.8)},{_r(my - 6.8)}Z",
        "#FFF8E2",
        a=0.95,
    )
    c.glow_halo(mx, my, 18, "#FFF4CE", "#F2BE86", 0.30)
    # Dense dazzling Wadi Rum desert stargazing canopy (clear of zenith band edges)
    for i in range(180):
        sx = 14 + ((i * 197 + (i % 7) * 37 + (i // 11) * 19 + 11) % 932)
        sy = 4 + ((i * 29 + (i // 4) * 17 + (i % 5) * 7) % 74)
        r = 1.45 if i % 7 == 0 else (1.05 if i % 3 == 0 else 0.72)
        c.ellipse("lit_night", sx, sy, r, r, "#FFF8E4" if i % 3 else "#D8E8FF", a=0.90 if i % 2 else 0.52)

    # Distant violet-rose sandstone mesa horizon + fine geological bedding lines
    c.path("far_horizon", "M0,180L68,142L144,140L198,168L310,164L370,132L448,134L508,166L612,158L682,126L768,130L836,162L960,152L960,234L0,234Z", grad=lin_grad(0, 126, 0, 210, "#9E5654", "#6E3A46"))
    for fi in range(136):
        fx_m = 16 + ((fi * 83 + (fi % 5) * 17) % 928)
        fy_m = 140 + ((fi * 17) % 42)
        c.rect("far_horizon", fx_m, fy_m, 12.0 + (fi % 4) * 3.5, 1.9, "#D4886A" if fi % 2 else "#5A2E3A", a=0.28)
    # Midground scattered desert scree boulders & rocky ledges along dune bases
    for bi in range(44):
        bx_d = 18 + ((bi * 61 + (bi % 7) * 13) % 924)
        by_d = 212 + ((bi * 11) % 18)
        c.ellipse("mid_architecture", bx_d, by_d, 4.2 + (bi % 3) * 1.4, 2.2 + (bi % 2) * 0.6, "#7A342C" if bi % 2 else "#A4503C", a=0.68)

    # HERO LANDMARK 1 (LEFT): Sculpted jagged SEVEN PILLARS wind-carved sandstone massif!
    sp_x = 186.0
    pillars = [
        (-102, 108, 44, [(0, 14), (10, 4), (24, 0), (36, 9), (44, 22)], "#CA664A", "#7E3634"),
        (-62, 68, 48, [(0, 18), (8, 5), (22, 0), (30, 8), (42, 4), (48, 22)], "#DC7652", "#8E3E3A"),
        (-18, 36, 56, [(0, 26), (12, 8), (22, 0), (36, 6), (48, 12), (56, 30)], "#EA865C", "#9A443E"),
        (32, 52, 48, [(0, 20), (14, 4), (26, 0), (38, 10), (48, 26)], "#DC7450", "#8C3C38"),
        (74, 80, 44, [(0, 16), (10, 2), (24, 6), (36, 12), (44, 26)], "#CC664A", "#7E3634"),
        (108, 114, 40, [(0, 12), (12, 0), (26, 8), (40, 24)], "#BF5C44", "#743030"),
    ]
    for pi, (pw_o, top_y, w_p, crest, hi, lo) in enumerate(pillars):
        x0 = sp_x + pw_o - w_p * 0.5
        pts = [(x0 - 8, 210)] + [(x0 + dx, top_y + dy) for dx, dy in crest] + [(x0 + w_p + 10, 210)]
        c.poly("mid_landmark", pts, grad=lin_grad(x0, top_y, x0 + w_p, top_y, hi, lo))
        # Sunlit left vertical cliff facet & cool shadowed right fissure
        c.poly("mid_landmark", [(x0 - 6, 210)] + [(x0 + dx, top_y + dy) for dx, dy in crest[:3]] + [(x0 + w_p * 0.44, 210)], "#F8B280", a=0.34)
        c.poly("mid_landmark", [(x0 + w_p * 0.56, top_y + crest[2][1] + 8), (x0 + w_p * 0.64, top_y + crest[2][1] + 12), (x0 + w_p * 0.68, 206), (x0 + w_p * 0.58, 206)], "#5A2426", a=0.38)
        for sy_s in range(int(top_y + 18), 204, 8):
            c.rect("mid_landmark", x0 + 3, sy_s, w_p - 6, 1.8, "#FFF0D4" if (sy_s + pi) % 2 else "#5A2424", a=0.22)
        for fi_p in range(18):
            fx_p = x0 + 4 + ((fi_p * 13 + pi * 7) % max(6, int(w_p - 10)))
            fy_p = top_y + 16 + ((fi_p * 19) % max(10, int(196 - top_y - 18)))
            c.rect("mid_landmark", fx_p, fy_p, 6.2, 2.0, "#F8BE8C" if fi_p % 2 else "#5E2626", a=0.26)
        # Sweeping talus debris fan sloping from base onto desert floor
        c.poly("mid_landmark", [(x0 - 14, 212), (x0 + 6, 186), (x0 + w_p - 6, 188), (x0 + w_p + 18, 212)], "#B85C46", a=0.48)

    # HERO LANDMARK 2 (RIGHT): Organic sculpted UM FRUTH natural sandstone ROCK ARCH!
    ax = 758.0
    # Left & right tapered eroded cliff buttresses + curved natural sandstone bridge span
    c.poly("mid_landmark", [(ax - 118, 212), (ax - 92, 134), (ax - 68, 86), (ax - 22, 68), (ax + 26, 70), (ax + 72, 84), (ax + 96, 136), (ax + 118, 212)], grad=lin_grad(ax - 118, 68, ax + 118, 212, "#E47E56", "#863836"))
    # Sunlit ridge crest along top edge of bridge arch
    c.poly("mid_landmark", [(ax - 92, 134), (ax - 68, 86), (ax - 22, 68), (ax + 26, 70), (ax + 22, 78), (ax - 18, 76), (ax - 58, 94), (ax - 80, 140)], "#F8B282", a=0.42)
    # Sky-piercing organic arch window glowing with molten sunset sky!
    c.path("mid_landmark", f"M{ax - 54},212Q{ax - 46},114,{ax - 4},104Q{ax + 38},98,{ax + 54},148L{ax + 58},212Z", grad=lin_grad(ax, 102, ax, 212, "#FFDB9E", "#C8684C"))
    # Subtle warm sunlit underside lip highlighting the arch bridge thickness
    c.path("mid_landmark", f"M{ax - 48},212Q{ax - 40},118,{ax - 2},108Q{ax + 34},102,{ax + 48},150L{ax + 54},148Q{ax + 38},98,{ax - 4},104Q{ax - 46},114,{ax - 54},212Z", "#5E2426", a=0.44)
    # Rich horizontal sandstone strata flecks across left/right buttresses & arch bridge
    for fi_a in range(88):
        fa_x = ax - 96 + ((fi_a * 37) % 188)
        fa_y = 76 + ((fi_a * 17) % 124)
        # Skip flecks floating inside the open sky cutout
        if fa_y > 106 and (ax - 50) < fa_x < (ax + 50):
            continue
        c.rect("mid_landmark", fa_x, fa_y, 8.6 + (fi_a % 3) * 3, 2.0, "#F6B484" if fi_a % 2 else "#5A2426", a=0.28)

    # Layered sweeping wind-sculpted Monument Valley apricot & crimson sand dunes!
    c.path("mid_architecture", "M0,192Q190,158,380,184Q580,148,790,178Q880,164,960,182L960,234L0,234Z", grad=lin_grad(0, 154, 0, 234, "#E68D5E", "#A64E40"))
    c.path("mid_architecture", "M380,184Q495,156,580,148Q590,188,640,234L380,234Z", "#9E463A", a=0.45)
    c.path("mid_architecture", "M0,210Q240,182,480,196Q720,176,960,206L960,234L0,234Z", grad=lin_grad(0, 180, 0, 234, "#D6744C", "#8C3C34"))
    # Walking Bedouin dromedary camel caravan grounded squarely along dune ridge!
    for cm_x, cm_y, cm_s in [(434, 195.5, 0.90), (468, 197.0, 0.84), (500, 196.5, 0.80)]:
        c.ellipse("mid_architecture", cm_x, cm_y + 0.6, 10 * cm_s, 1.8, "#5E2620", a=0.48)
        _camel_silhouette(c, "mid_architecture", cm_x, cm_y, cm_s, "#462220")


def _draw_bedouin_camp_and_dunes(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Traditional black-and-cream woven Bedouin goat-hair tent (bait al-sha'ar!)
    tx = 326.0
    c.poly("near_street", [(tx - 66, gy), (tx - 52, gy - 44), (tx + 54, gy - 48), (tx + 72, gy)], "#261E22")
    # Classic Bedouin cream & crimson woven horizontal stripe across tent roof
    c.poly("near_street", [(tx - 55, gy - 32), (tx + 57, gy - 35), (tx + 59, gy - 29), (tx - 57, gy - 26)], "#ECE0C8", a=0.82)
    c.poly("near_street", [(tx - 57, gy - 26), (tx + 59, gy - 29), (tx + 60, gy - 24), (tx - 58, gy - 21)], "#B63A32", a=0.82)
    # Warm glowing tent interior opening + hanging brass lantern & woven majlis rug!
    c.poly("near_street", [(tx - 34, gy), (tx - 30, gy - 24), (tx + 32, gy - 26), (tx + 38, gy)], "#3A2218")
    c.rect("lit_night", tx - 28, gy - 22, 56, 22, "#FFCC70", a=0.78)
    c.rect("near_street", tx - 42, gy - 3.6, 86, 3.6, "#B83430")
    for rci in range(8):
        c.rect("near_street", tx - 38 + rci * 10.2, gy - 3.2, 5.2, 2.8, "#F2CC74" if rci % 2 else "#1F5666")
    # Support guy-ropes anchoring tent stakes into the red sand
    c.poly("near_street", [(tx - 52, gy - 44), (tx - 84, gy), (tx - 82.6, gy), (tx - 50.6, gy - 44)], "#523B32")
    c.poly("near_street", [(tx + 54, gy - 48), (tx + 92, gy), (tx + 93.4, gy), (tx + 55.4, gy - 48)], "#523B32")
    c.ellipse("near_street", tx, gy - 21, 3.4, 4.6, "#E8B648")
    c.ellipse("lit_night", tx, gy - 21, 2.6, 3.8, "#FFF6C8")
    c.glow_halo(tx, gy - 21, 28, "#FFD67A", "#E67238", 0.42)

    # Cozy stone-ring Bedouin campfire, brass dallah coffee pot & drifting ember sparks!
    fx = 548.0
    for si in range(7):
        c.ellipse("near_street", fx - 14 + si * 4.8, gy - 1.5, 3.8, 2.6, "#7A5446" if si % 2 else "#5E3E36")
    c.path("near_street", f"M{fx - 8},{gy - 3}Q{fx - 6},{gy - 22},{fx},{gy - 26}Q{fx + 6},{gy - 20},{fx + 8},{gy - 3}Z", "#F27430")
    c.path("near_street", f"M{fx - 4.5},{gy - 3}Q{fx - 3},{gy - 14},{fx},{gy - 18}Q{fx + 3},{gy - 14},{fx + 4.5},{gy - 3}Z", "#FFE270")
    c.glow_halo(fx, gy - 10, 34, "#FFCA6A", "#DE582C", 0.44)
    # Soft radial campfire warmth spilling across the red desert sand
    c.ellipse("lit_night", fx, gy + 10, 56, 20, grad=rad_grad(fx, gy + 10, 56, "#FFB860", "#DE582C", 0.28, 0.0))
    for ei in range(10):
        ex = fx - 12 + ((ei * 13) % 24)
        ey = gy - 28 - ei * 5.2
        c.ellipse("lit_night", ex, ey, 1.3, 1.3, "#FFE284", a=0.78 - ei * 0.05)
    # Low woven Bedouin majlis cushions & crimson flag pennant flanking campfire!
    for mx_c, mcol in [(fx - 38, "#B43230"), (fx - 26, "#1E5668"), (fx + 40, "#C47A2A")]:
        c.rect("near_street", mx_c - 8, gy - 5.5, 16, 5.5, mcol, rx=2.2)
        c.rect("near_street", mx_c - 6.5, gy - 4.2, 13, 1.6, "#F4D47A", a=0.55)
    # Fluttering crimson Bedouin pennant & hanging brass shepherd lantern pole
    c.rect("near_street", tx + 62, gy - 66, 2.0, 66, "#4E3426")
    c.poly("near_street", [(tx + 64, gy - 65), (tx + 82, gy - 60), (tx + 64, gy - 55)], "#B8302E")
    for lp_x in (tx - 78, fx + 62):
        c.rect("near_street", lp_x - 1.2, gy - 34, 2.4, 34, "#4A3224")
        c.rect("near_street", lp_x - 1.2, gy - 34, 9.0, 1.8, "#4A3224")
        c.ellipse("near_street", lp_x + 7.2, gy - 29.5, 2.8, 3.6, "#D8A846")
        c.ellipse("lit_night", lp_x + 7.2, gy - 29.5, 2.0, 2.8, "#FFF4C4")
        c.glow_halo(lp_x + 7.2, gy - 29.5, 14, "#FFD880", "#E07834", 0.36)
    # Fine shimmering stardust micro-twinkles inside upper Milky Way
    for si_m in range(42):
        smx = 240 + ((si_m * 97 + (si_m % 5) * 23) % 480)
        smy = 6 + ((si_m * 19 + (si_m // 3) * 11) % 68)
        c.ellipse("lit_night", smx, smy, 0.72, 0.72, "#E8F0FF", a=0.72)
    # Traditional brass Arabian dallah coffee pot sitting by the fire embers
    c.ellipse("near_street", fx + 22, gy - 5.5, 4.4, 5.2, "#D8A846")
    c.rect("near_street", fx + 19.6, gy - 13, 4.8, 5.2, "#E4B858")
    c.path("near_street", f"M{fx + 22},{gy - 13}Q{fx + 29},{gy - 15},{fx + 31},{gy - 9}L{fx + 29.5},{gy - 8.5}Q{fx + 28},{gy - 12},{fx + 23},{gy - 11}Z", "#C8963A")

    # Small scattered red-desert sandstone boulders & tufted desert sage scrub
    for bx_r, rx_r, ry_r, col_r in [
        (66, 18, 9, "#A65040"), (92, 11, 6, "#883E36"), (662, 16, 8, "#A24C3E"),
        (828, 22, 11, "#9E483C"), (860, 14, 7, "#7A3630"), (144, 12, 6, "#8C4038"),
        (734, 14, 7, "#964438"), (236, 15, 7.5, "#9C4A3C"), (908, 17, 8, "#8A3E36"),
    ]:
        c.path("near_street", f"M{bx_r - rx_r},{gy}Q{bx_r - rx_r * 0.7},{gy - ry_r * 1.4},{bx_r},{gy - ry_r}Q{bx_r + rx_r * 0.8},{gy - ry_r * 1.2},{bx_r + rx_r},{gy}Z", col_r)
        c.ellipse("near_street", bx_r - rx_r * 0.25, gy - ry_r * 0.65, rx_r * 0.38, ry_r * 0.25, "#E08862", a=0.35)
    for sx_t in (44, 116, 206, 616, 704, 794, 892):
        for bl in range(6):
            dx = (bl - 2.5) * 3.0
            c.path("near_street", f"M{sx_t},{gy}Q{sx_t + dx},{gy - 9 - (bl % 2) * 4},{sx_t + dx * 1.35},{gy - 11 - (bl % 2) * 4}Q{sx_t + dx * 0.6},{gy - 4},{sx_t + 1.2},{gy}Z", "#6E7B48" if bl % 2 else "#566638")

    # Sculpted wind-rippled red-rose Wadi Rum desert sand foreground (zero brick grid!)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#D67A52", "#8E3E34"))
    for ri in range(18):
        ry_d = gy + 4 + ri * 4.8
        amp = 2.6 + (ri % 3) * 1.2
        phase = (ri * 73) % 160
        c.path(
            "ground_surface",
            f"M-10,{_r(ry_d)}Q{_r(160 + phase * 0.4)},{_r(ry_d - amp)},{_r(360 + phase * 0.2)},{_r(ry_d + amp * 0.6)}"
            f"T{_r(720)},{_r(ry_d - amp * 0.5)}T970,{_r(ry_d + amp * 0.4)}"
            f"L970,{_r(ry_d + 2.2)}T{_r(720)},{_r(ry_d - amp * 0.5 + 2.2)}"
            f"T{_r(360 + phase * 0.2)},{_r(ry_d + amp * 0.6 + 2.2)}Q{_r(160 + phase * 0.4)},{_r(ry_d - amp + 2.2)},-10,{_r(ry_d + 2.2)}Z",
            "#F2AE7A" if ri % 2 == 0 else "#7C3028",
            a=0.22,
        )
    # Fine shimmering quartz sand grain stipples across sunlit wind ripples
    for gi in range(820):
        gx_s = 4 + ((gi * 79 + (gi // 19) * 31) % 952)
        gy_s = gy + 2 + ((gi * 23 + (gi // 17) * 13) % 84)
        c.rect("ground_surface", gx_s, gy_s, 2.0 if gi % 3 == 0 else 1.4, 1.1, "#FFE4BA" if gi % 2 else "#5E241E", a=0.24)
    # Scattered small desert sandstone pebbles & faint footprint track across dune
    for pi in range(38):
        px_s = 28 + ((pi * 67 + (pi % 5) * 19) % 904)
        py_s = gy + 8 + ((pi * 29) % 72)
        c.ellipse("ground_surface", px_s, py_s, 3.0 + (pi % 3) * 0.9, 1.7 + (pi % 2) * 0.5, "#6E2E26" if pi % 2 else "#B46246", a=0.52)


def build_wadi_rum() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "jo/wadi_rum",
        "Wadi Rum",
        "Seven Pillars · Rock Arch · Bedouin Camp · Camel Caravan",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_jebels(c)
    _draw_bedouin_camp_and_dunes(c)
    return c.to_scene_dict()
