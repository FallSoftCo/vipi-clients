"""#135 Italy · Tuscany · Val d'Orcia — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Cappella di Vitaleta & Strada Bianca (shard-03):
  - Luminous rose-apricot & golden-honey Tuscan sky, drifting valley mist,
    cumulus banks, crescent moon & 34 stars
  - Sweeping Crete Senesi undulating golden-wheat, burnt-ochre plowed furrows &
    sage-olive hill waves with crisp contour shading & golden round hay bales
  - World-famous winding S-curve white gravel strada bianca climbing the ridge
    framed by a rhythmic double avenue of sentinel Mediterranean cypresses
  - Hero landmark: Iconic limestone CAPPELLA DELLA MADONNA DI VITALETA perched
    on the hilltop crest with arched doorway, rose oculus, bell-cote, warm
    sanctuary glow & twin cypress wings
  - Foreground: Low travertine field wall, golden wheat stalks, crimson poppies,
    weathered wooden hiking post, terracotta olive pot & sunlit gravel lane
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _cypress(c: PlaceSceneCanvas, layer: str, x: float, base_y: float, h: float, w: float) -> None:
    c.rect(layer, x - 1.4, base_y - 8, 2.8, 8, "#4A3426")
    c.path(
        layer,
        f"M{_r(x - w)},{_r(base_y - 7)}"
        f"Q{_r(x - w * 1.1)},{_r(base_y - h * 0.56)},{_r(x)},{_r(base_y - h)}"
        f"Q{_r(x + w * 1.1)},{_r(base_y - h * 0.56)},{_r(x + w)},{_r(base_y - 7)}Z",
        "#23422E",
    )
    c.path(
        layer,
        f"M{_r(x - w * 0.72)},{_r(base_y - 9)}"
        f"Q{_r(x - w * 0.78)},{_r(base_y - h * 0.58)},{_r(x)},{_r(base_y - h + 3.5)}"
        f"Q{_r(x - w * 0.08)},{_r(base_y - h * 0.52)},{_r(x - w * 0.16)},{_r(base_y - 9)}Z",
        "#48744A",
        a=0.60,
    )
    c.path(
        layer,
        f"M{_r(x + w * 0.14)},{_r(base_y - 9)}"
        f"Q{_r(x + w * 0.42)},{_r(base_y - h * 0.48)},{_r(x + w * 0.1)},{_r(base_y - h + 9)}"
        f"Q{_r(x + w * 0.86)},{_r(base_y - h * 0.48)},{_r(x + w * 0.8)},{_r(base_y - 9)}Z",
        "#162C20",
        a=0.45,
    )


def _draw_sky_and_crete_hills(c: PlaceSceneCanvas) -> None:
    c.rect(
        "sky_haze",
        0,
        0,
        PLACE_VB_W,
        196,
        grad=lin_grad(0, 0, 0, 196, "#2A3664", "#F8BA7E", 0.0, 0.96),
    )
    c.rect(
        "sky_haze",
        0,
        44,
        PLACE_VB_W,
        152,
        grad=lin_grad(0, 44, 0, 196, "#D68A6E", "#FFECB8", 0.0, 0.44),
    )
    c.ellipse(
        "sky_haze",
        480,
        122,
        280,
        112,
        grad=rad_grad(480, 122, 280, "#FFF8DE", "#EA985E", 0.54, 0.0),
    )
    c.cirrus_streak(180, 22, 194, 3.0, "#FFEBD0", 0.30)
    c.cirrus_streak(732, 18, 192, 3.0, "#F8CCD4", 0.28)
    c.cumulus_bank(290, 42, 158, 13, "#74628A", "#DE9890", "#FFECB8", a=0.42, seed=41)
    c.cumulus_bank(686, 36, 170, 14, "#665884", "#D08C88", "#FCE4B4", a=0.40, seed=67)
    mx, my = 860.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF8E2",
        a=0.94,
    )
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.26)
    for i in range(34):
        sx = 22 + ((i * 239 + (i % 5) * 41 + 17) % 916)
        sy = 6 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 48)
        r = 1.35 if i % 3 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.82 if i % 2 else 0.46)

    # Layer 1: Far Monte Amiata hazy lavender-blue mountain range
    c.path(
        "far_horizon",
        "M0,180Q150,118,320,132Q510,94,700,126Q840,108,960,138L960,180Z",
        grad=lin_grad(0, 94, 0, 180, "#8A82A0", "#C8A494"),
    )
    # Soft drifting valley mist ribbon hugging distant ridge hollow
    for mx_w, my_w, rx_w, ry_w in [(200, 134, 130, 14), (540, 126, 150, 16), (800, 138, 120, 13)]:
        c.ellipse("far_horizon", mx_w, my_w, rx_w, ry_w, "#FCE6CC", a=0.22)

    # Layer 2: Mid-far sunlit burnt-sienna & ochre Crete Senesi hill wave
    c.path(
        "far_horizon",
        "M0,194Q170,124,350,148Q500,108,690,146Q840,120,960,152L960,194Z",
        grad=lin_grad(0, 108, 0, 194, "#D6AA62", "#9A7442"),
    )
    # Distant Pienza hilltop terrace village silhouette on right ridge + amber glow specks
    c.path("far_horizon", "M738,142Q770,118,822,120Q864,122,882,144Z", "#6E627A")
    for px_t, pw_t, ph_t in [(756, 16, 14), (774, 22, 18), (798, 18, 16), (818, 24, 15), (844, 18, 12)]:
        c.rect("far_horizon", px_t, 128 - ph_t, pw_t, ph_t + 12, "#86768A")
        c.rect("far_horizon", px_t - 1, 128 - ph_t, pw_t + 2, 2.2, "#B88472")
        c.ellipse("lit_night", px_t + pw_t * 0.5, 132 - ph_t + 5, 1.2, 1.2, "#FFE09E", a=0.78)
    # Pienza campanile spire
    c.rect("far_horizon", 782, 92, 6.0, 26, "#9A8A9C")
    c.poly("far_horizon", [(780.5, 92), (785, 80), (789.5, 92)], "#A46458")
    # Plowed agricultural contour furrows sweeping across right golden slope
    for fi in range(22):
        fy0 = 136 + fi * 2.8
        c.path(
            "far_horizon",
            f"M540,{_r(fy0 + 18)}Q700,{_r(fy0 - 4)},960,{_r(fy0 + 14)}L960,{_r(fy0 + 15.6)}Q700,{_r(fy0 - 2.4)},540,{_r(fy0 + 19.6)}Z",
            "#7E5C32" if fi % 2 else "#F0CE86",
            a=0.34,
        )
    # Combed vineyard contour rows across far left golden knoll
    for vi in range(14):
        vx0 = 16 + vi * 16
        c.poly("far_horizon", [(vx0, 178), (vx0 + 2.8, 178), (vx0 + 28, 140), (vx0 + 25.6, 140)], "#4C643C", a=0.52)
    # Distant solitary podere farmhouse perched on far left knoll
    c.rect("far_horizon", 162, 131, 24, 12, "#E4D0AE")
    c.poly("far_horizon", [(160, 131), (174, 125), (188, 131)], "#B25E40")
    c.ellipse("lit_night", 170, 137, 1.3, 1.3, "#FFE29C", a=0.80)
    c.ellipse("lit_night", 178, 137, 1.3, 1.3, "#FFE29C", a=0.80)
    for cx_d, by_d, h_d in [(152, 144, 18), (157, 143, 15), (192, 143, 19), (198, 144, 14)]:
        _cypress(c, "far_horizon", cx_d, by_d, h_d, 2.3)

    # Layer 3: Rolling foreground Val d'Orcia golden-wheat & sage slopes
    c.path(
        "mid_water",
        "M0,232L0,162Q210,136,410,166Q590,140,760,168Q870,152,960,168L960,232Z",
        grad=lin_grad(0, 136, 0, 232, "#CFA65A", "#6A723A"),
    )
    # Left sunlit wheat sweep & golden rim crest
    c.path(
        "mid_water",
        "M0,168Q200,136,410,166Q240,156,0,186Z",
        "#F6DC92",
        a=0.40,
    )
    # Right sage-olive valley shadow fold
    c.path(
        "mid_water",
        "M420,232L420,170Q620,146,820,176Q900,166,960,174L960,232Z",
        grad=lin_grad(420, 146, 960, 232, "#7D8C48", "#42562E"),
        a=0.88,
    )
    # Iconic sweeping S-curve white gravel strada bianca winding toward Cappella di Vitaleta!
    c.path(
        "mid_water",
        "M482,126Q442,140,468,156Q502,176,396,196Q312,212,340,232L432,232Q396,214,462,196Q538,176,492,154Q462,140,492,126Z",
        grad=lin_grad(330, 126, 510, 232, "#F2E6CC", "#C4AE84"),
    )
    # Subtle tire-track shading lines along S-curve strada bianca
    c.path(
        "mid_water",
        "M485,128Q452,142,474,156Q510,176,414,196Q336,212,366,232L376,232Q346,212,422,196Q518,176,480,156Q456,142,488,128Z",
        "#B69C72",
        a=0.45,
    )
    # Golden rolled hay bales resting across both golden slopes
    for hbx, hby, sc in [(76, 178, 1.0), (112, 184, 1.05), (146, 176, 0.9), (642, 176, 0.95), (682, 182, 1.05), (726, 178, 0.92), (824, 188, 1.12), (866, 184, 1.0)]:
        c.ellipse("mid_water", hbx + 2, hby + 3.6 * sc, 9.2 * sc, 3.2 * sc, "#584824", a=0.34)
        c.ellipse("mid_water", hbx, hby, 8.6 * sc, 5.8 * sc, "#E6BE66")
        c.ellipse("mid_water", hbx - 1.8 * sc, hby - 0.6 * sc, 4.8 * sc, 3.5 * sc, "#F8DC90", a=0.58)
        c.ellipse("mid_water", hbx + 3.2 * sc, hby + 0.6 * sc, 3.8 * sc, 4.4 * sc, "#B28840", a=0.84)
        c.ellipse("mid_water", hbx + 3.2 * sc, hby + 0.6 * sc, 1.6 * sc, 1.9 * sc, "#8A662C", a=0.60)
    # Peaceful grazing sheep flock across sunlit right meadow slope
    for sx_s, sy_s in [(662, 198), (674, 202), (688, 196), (702, 204), (716, 200), (734, 206), (758, 198)]:
        c.ellipse("mid_water", sx_s + 0.5, sy_s + 2.8, 4.6, 1.4, "#2C3E20", a=0.32)
        c.ellipse("mid_water", sx_s, sy_s, 4.4, 2.8, "#F4EFE4")
        c.ellipse("mid_water", sx_s - 3.6, sy_s - 0.6, 1.8, 1.6, "#3C3430")
    # Painterly grass & wheat-tuft texture across hillsides
    for gi in range(148):
        gx_f = 10 + ((gi * 53 + (gi // 7) * 19) % 940)
        gy_f = 166 + ((gi * 11) % 58)
        c.rect("mid_water", gx_f, gy_f, 7.2, 1.5, "#F2D88A" if gi % 3 == 0 else ("#9DB25E" if gi % 3 == 1 else "#384E28"), a=0.38)


def _draw_chapel_and_cypress_avenue(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # HERO LANDMARK: CAPPELLA DELLA MADONNA DI VITALETA on hilltop crest (cx=490, base=132)
    hx, hy = 490.0, 128.0
    # Warm stone crest pedestal blending chapel organically into hilltop
    c.path("mid_landmark", f"M{hx - 76},{hy + 12}Q{hx},{hy - 8},{hx + 76},{hy + 12}Z", "#B29A6A")
    # Flanking tiny cypress grove wings framing Vitaleta Chapel
    for cx_w, by_w, h_w, w_w in [
        (hx - 62, hy + 6, 42, 4.5), (hx - 50, hy + 4, 52, 5.2), (hx - 38, hy + 3, 44, 4.6),
        (hx + 38, hy + 3, 46, 4.8), (hx + 50, hy + 4, 54, 5.4), (hx + 62, hy + 6, 40, 4.2),
    ]:
        _cypress(c, "mid_landmark", cx_w, by_w, h_w, w_w)
    # Pale limestone Renaissance chapel facade + side buttresses
    c.rect("mid_landmark", hx - 26, hy - 34, 52, 38, grad=lin_grad(hx - 26, hy - 34, hx + 26, hy - 34, "#F8F0E0", "#CFC0A6"))
    c.rect("mid_landmark", hx - 30, hy - 30, 5.0, 34, "#E2D4BC")
    c.rect("mid_landmark", hx + 25, hy - 30, 5.0, 34, "#C2B094")
    c.poly("mid_landmark", [(hx - 31, hy - 34), (hx, hy - 54), (hx + 31, hy - 34)], grad=lin_grad(hx, hy - 54, hx, hy - 34, "#CA6844", "#8E3E2A"))
    c.rect("mid_landmark", hx - 28, hy - 34, 56, 3.0, "#EFE4D0")
    # Small white limestone bell-cote (campanile a vela) at peak with bronze bell
    c.rect("mid_landmark", hx - 5.2, hy - 66, 10.4, 14, "#F4ECDC")
    c.rect("mid_landmark", hx - 2.6, hy - 62.5, 5.2, 6.2, "#323A44")
    c.ellipse("mid_landmark", hx, hy - 59.5, 1.5, 2.0, "#7C5E3E")
    c.rect("mid_landmark", hx - 0.8, hy - 73, 1.6, 7.2, "#3C322A")
    c.rect("mid_landmark", hx - 3.2, hy - 70.5, 6.4, 1.4, "#3C322A")
    # Rose oculus window + warm arched sanctuary doorway glowing at Blue Hour
    c.ellipse("mid_landmark", hx, hy - 25, 4.4, 4.4, "#323438")
    c.ellipse("lit_night", hx, hy - 25, 3.4, 3.4, "#FFE8A8", a=0.88)
    c.path("mid_landmark", f"M{hx - 7},{hy + 4}L{hx - 7},{hy - 12}Q{hx},{hy - 20},{hx + 7},{hy - 12}L{hx + 7},{hy + 4}Z", "#2E221E")
    c.rect("lit_night", hx - 5.2, hy - 13, 10.4, 16, "#FFD888", a=0.86)
    c.glow_halo(hx, hy - 8, 22, "#FFE498", "#E88E42", 0.36)

    # World-famous double avenue of SENTINEL CYPRESSES flanking the winding strada bianca!
    for cx_t, by_t, h_t, w_t in [
        (42, 198, 66, 6.8), (68, 200, 56, 5.8), (98, 196, 62, 6.4),
        (214, 210, 82, 8.2), (242, 208, 68, 7.0), (274, 206, 76, 7.8),
        (308, 200, 62, 6.4), (356, 194, 52, 5.4), (398, 186, 44, 4.8),
        (434, 174, 36, 4.0), (456, 160, 30, 3.4),
        (518, 162, 32, 3.6), (536, 178, 42, 4.4), (562, 192, 54, 5.6),
        (594, 204, 68, 7.0), (626, 208, 78, 8.0), (748, 202, 62, 6.4),
        (778, 200, 74, 7.6), (888, 204, 66, 6.8), (918, 202, 58, 6.0),
    ]:
        _cypress(c, "near_street" if by_t >= 200 else "mid_landmark", cx_t, by_t, h_t, w_t)

    # Distant left stone winery gatehouse with weathered masonry, barrel tiles & wooden crates
    c.rect("mid_architecture", 112, 180, 52, 40, grad=lin_grad(112, 180, 164, 180, "#E4D0A4", "#AC9064"))
    for bi in range(28):
        c.rect("mid_architecture", 116 + ((bi * 17) % 42), 184 + ((bi * 9) % 30), 5.2, 1.8, "#F8ECDC" if bi % 2 else "#7E6442", a=0.34)
    c.poly("mid_architecture", [(107, 180), (138, 164), (169, 180)], grad=lin_grad(112, 164, 112, 180, "#C46242", "#8E3A26"))
    for ti in range(6):
        c.ellipse("mid_architecture", 111 + ti * 10.6, 179.5, 5.2, 2.5, "#A44C32")
    c.path("mid_architecture", "M130,220L130,200Q138,192,146,200L146,220Z", "#2E2420")
    c.rect("lit_night", 131.5, 199.5, 13, 18, "#FFE09A", a=0.80)
    c.glow_halo(138, 208, 15, "#FFE296", "#E88E46", 0.30)
    # Right Tuscan stone wishing well with arched wrought-iron pulley
    wx_w = 706.0
    c.rect("mid_architecture", wx_w - 13, gy - 26, 26, 16, grad=lin_grad(wx_w - 13, gy - 26, wx_w + 13, gy - 26, "#E2D4B8", "#B0A084"), rx=2.0)
    c.rect("mid_architecture", wx_w - 15, gy - 28.5, 30, 3.0, "#F0E6D0")
    for wi in range(8):
        c.rect("mid_architecture", wx_w - 11 + (wi % 4) * 6, gy - 23 + (wi // 4) * 6, 4.8, 3.6, "#C4B496" if wi % 2 else "#9C8C72")
    c.rect("mid_architecture", wx_w - 11, gy - 46, 2.2, 18, "#342E2A")
    c.rect("mid_architecture", wx_w + 8.8, gy - 46, 2.2, 18, "#342E2A")
    c.path("mid_architecture", f"M{wx_w - 12},{gy - 46}Q{wx_w},{gy - 58},{wx_w + 12},{gy - 46}L{wx_w + 10},{gy - 46}Q{wx_w},{gy - 55},{wx_w - 10},{gy - 46}Z", "#342E2A")
    c.rect("mid_architecture", wx_w - 0.6, gy - 51, 1.2, 18, "#6E5840")
    c.rect("mid_architecture", wx_w - 3.0, gy - 34, 6.0, 5.2, "#8A5434")
    # Stacked wooden harvest crates & terracotta wine jug beside right cypresses
    for cr_x, cr_y in [(648, gy - 22), (664, gy - 22), (656, gy - 31)]:
        c.rect("mid_architecture", cr_x, cr_y, 14, 9.0, "#B48654")
        c.rect("mid_architecture", cr_x, cr_y + 3.0, 14, 1.2, "#7C5630")
        c.rect("mid_architecture", cr_x, cr_y + 6.4, 14, 1.2, "#7C5630")
        for gr in range(3):
            c.ellipse("mid_architecture", cr_x + 3.4 + gr * 3.6, cr_y - 1.2, 2.2, 1.8, "#5C305E")

    # Low rustic travertine roadside wall spanning foreground + coping stones
    for di in range(62):
        dx_w = 12 + di * 15.2
        c.rect("near_street", dx_w, gy - 14 + (di % 2) * 1.4, 14.2, 13.8 - (di % 2) * 1.4, "#C6B89E" if di % 2 else "#9E9078", rx=2.2)
        c.rect("near_street", dx_w - 0.3, gy - 15.6 + (di % 2) * 1.2, 14.8, 2.4, "#E6DAC0", rx=0.9)

    # Weathered wooden Via Francigena trail signpost flanking the strada bianca entrance!
    sx_p = 326.0
    c.rect("near_street", sx_p, gy - 44, 4.2, 44, "#684A32")
    c.poly("near_street", [(sx_p + 3.5, gy - 40), (sx_p + 28, gy - 40), (sx_p + 33, gy - 36.5), (sx_p + 28, gy - 33), (sx_p + 3.5, gy - 33)], "#F2E6CE")
    c.rect("near_street", sx_p + 6, gy - 37.5, 16, 1.8, "#8E3E2A")
    c.poly("near_street", [(sx_p + 0.5, gy - 30), (sx_p - 22, gy - 30), (sx_p - 27, gy - 26.5), (sx_p - 22, gy - 23), (sx_p + 0.5, gy - 23)], "#EAE0C8")
    c.rect("near_street", sx_p - 18, gy - 27.5, 14, 1.8, "#38644E")

    # Terracotta olive planters & warm glowing roadside stone lantern pillars
    for lx_p in (284, 442):
        c.rect("near_street", lx_p - 6, gy - 22, 12, 22, "#D2C4AC")
        c.rect("near_street", lx_p - 7.5, gy - 24.5, 15, 2.8, "#ECE2CE")
        c.rect("near_street", lx_p - 3.6, gy - 31, 7.2, 6.8, "#322A26")
        c.rect("lit_night", lx_p - 2.4, gy - 29.8, 4.8, 4.6, "#FFE8A8")
        c.glow_halo(lx_p, gy - 27.5, 18, "#FFE498", "#E89242", 0.36)
    for ox_t in (176, 804):
        c.botanical_tree(ox_t, gy - 8, 92, 26, 18, "#3E563A", "#647E56", "#92A678", "#C4CEAA", seed=ox_t % 41)

    # Golden wheat stalks, lavender wisps, sunflowers & crimson Tuscan poppies along wall
    for pi in range(96):
        px_f = 16 + ((pi * 29 + (pi % 5) * 9) % 928)
        py_f = gy - 1 - (pi % 3) * 2.0
        c.rect("near_street", px_f, py_f - 7, 1.2, 7, "#5E7238" if pi % 4 else "#8E7A38")
        if pi % 4 == 0:
            c.ellipse("near_street", px_f + 0.6, py_f - 7.8, 2.8, 2.1, "#CE3A34")
            c.ellipse("near_street", px_f + 0.6, py_f - 7.8, 0.9, 0.8, "#2A1C16")
        elif pi % 4 == 1:
            c.ellipse("near_street", px_f + 0.6, py_f - 8.2, 1.7, 3.0, "#E8C464")
        elif pi % 4 == 2:
            c.ellipse("near_street", px_f + 0.6, py_f - 8.0, 1.5, 2.8, "#8A68A8")
        else:
            c.ellipse("near_street", px_f + 0.6, py_f - 9.0, 3.0, 2.8, "#F4C438")
            c.ellipse("near_street", px_f + 0.6, py_f - 9.0, 1.3, 1.3, "#54341E")

    # Sunlit pale-gold limestone gravel country lane foreground
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#DEC99E", "#A08960"))
    stone_cols = ["#E8D5AA", "#C8B286", "#F0DEB6", "#B6A076"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 24 + row * 6
        off = (row % 2) * (rw_base * 0.48)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 24:
            w = rw_base + ((idx * 13) % 10) - 4
            c.rect("ground_surface", x_cur + 1.4, ry + 1.4, w - 2.8, 10.2, stone_cols[idx % len(stone_cols)], rx=3.8, a=0.80)
            c.rect("ground_surface", x_cur + 2.6, ry + 2.0, w - 5.2, 1.4, "#FFF8E4", a=0.26)
            x_cur += w
            idx += 1
    for i in range(420):
        fx_g = 4 + ((i * 71 + (i // 13) * 23) % 952)
        fy_g = gy + 3 + ((i * 29 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx_g, fy_g, 1.6, 1.0, "#FFF6DE" if i % 2 else "#645034", a=0.24)


def build_val_dorcia() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "it/tuscany/val_dorcia",
        "Val d'Orcia",
        "Cappella di Vitaleta · Strada Bianca · Cypress Avenue · Crete Senesi",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_crete_hills(c)
    _draw_chapel_and_cypress_avenue(c)
    return c.to_scene_dict()
