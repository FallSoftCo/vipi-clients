"""#149 Turkey · Istanbul · Karaköy — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Galata Bridge Anglers & Yeni Cami (shard-04):
  - Molten Anatolian sunset sky (deep indigo -> rose-coral -> honey gold),
    soaring Bosphorus seabirds, cumulus banks, crescent moon & 36 stars
  - Across the Golden Horn: iconic cascading stone domes & twin minarets of
    YENI CAMI (New Mosque) + Eminönü waterfront glowing warmly at Blue Hour!
  - Hero foreground: Two-level GALATA BRIDGE parapet lined with anglers'
    rhythmic tilted fishing rods silhouetted against the glowing sunset,
    brass fishing buckets, historic lower-deck seafood tavern awnings &
    hanging Turkish mosaic lanterns!
  - Shimmering Golden Horn water, gliding white-and-yellow Vapur ferry,
    steaming çay samovar cart & warm Anatolian granite quay pavers
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _minaret(c: PlaceSceneCanvas, layer: str, x: float, base_y: float, h: float, w: float = 5.8) -> None:
    top_y = base_y - h
    c.rect(layer, x - w * 0.5, top_y, w, h, grad=lin_grad(x - w * 0.5, top_y, x + w * 0.5, top_y, "#F6EFE2", "#C4B49C"))
    c.rect(layer, x - w * 0.85, top_y + h * 0.30, w * 1.7, 3.4, "#EAE0CE")
    c.ellipse("lit_night", x, top_y + h * 0.30 + 1.7, w * 0.85, 1.4, "#FFE49C", a=0.72)
    c.poly(layer, [(x - w * 0.55, top_y), (x, top_y - 22), (x + w * 0.55, top_y)], "#4A5A6A")
    c.rect(layer, x - 0.7, top_y - 28, 1.4, 6.0, "#E8C252")
    c.ellipse(layer, x, top_y - 29.2, 1.7, 1.7, "#E8C252")


def _draw_sky_and_golden_horn(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 196, grad=lin_grad(0, 0, 0, 196, "#1E224A", "#F69862", 0.0, 0.96))
    c.rect("sky_haze", 0, 46, PLACE_VB_W, 150, grad=lin_grad(0, 46, 0, 196, "#B64E58", "#FFE4AC", 0.0, 0.44))
    c.ellipse("sky_haze", 480, 126, 286, 114, grad=rad_grad(480, 126, 286, "#FFF2CE", "#DE6C48", 0.54, 0.0))
    c.cirrus_streak(180, 22, 190, 3.0, "#FFE2BA", 0.30)
    c.cirrus_streak(736, 18, 188, 3.0, "#F6B4C0", 0.28)
    c.cumulus_bank(304, 42, 152, 13, "#6A486E", "#CE7276", "#FFE0A8", a=0.40, seed=57)
    c.cumulus_bank(678, 38, 166, 14, "#5A3E66", "#C06670", "#FCD4A0", a=0.40, seed=77)
    mx, my = 858.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF8E2",
        a=0.94,
    )
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    for bx_s, by_s, sc in [(378, 72, 1.0), (398, 64, 0.82), (562, 68, 0.90), (584, 78, 0.78)]:
        c.path("sky_haze", f"M{bx_s - 6 * sc},{by_s}Q{bx_s - 2 * sc},{by_s - 4 * sc},{bx_s},{by_s - 1 * sc}Q{bx_s + 2 * sc},{by_s - 4 * sc},{bx_s + 6 * sc},{by_s}Q{bx_s + 2 * sc},{by_s - 1.5 * sc},{bx_s},{by_s + 1 * sc}Q{bx_s - 2 * sc},{by_s - 1.5 * sc},{bx_s - 6 * sc},{by_s}Z", "#2E2634", a=0.72)
    for i in range(36):
        sx = 22 + ((i * 239 + (i % 5) * 41 + 17) % 916)
        sy = 6 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 48)
        r = 1.3 if i % 3 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.84 if i % 2 else 0.48)

    # Shimmering Golden Horn waterway reflecting sunset & mosque silhouette
    c.rect("mid_water", 0, 178, PLACE_VB_W, 54, grad=lin_grad(0, 178, 0, 232, "#244A64", "#12283A"))
    for gi in range(126):
        gx_w = 18 + ((gi * 53 + (gi // 7) * 19) % 924)
        gy_w = 182 + ((gi * 7) % 46)
        c.rect("mid_water", gx_w, gy_w, 12 + (gi % 4) * 6, 1.2, "#F6C892" if gi % 2 else "#D6E8F0", a=0.34)
        if gi % 2 == 0:
            c.rect("lit_night", gx_w + 1.5, gy_w, 10 + (gi % 3) * 5, 1.2, "#FFB866", a=0.30)


def _draw_yeni_cami_and_galata_bridge(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Distant Golden Horn hillside tiered roofs + white Vapur ferry passing behind bridge!
    for hx_r, hw_r, hy_r, hcol in [
        (206, 56, 146, "#C47858"), (264, 52, 138, "#D89A64"), (318, 48, 148, "#B46450"),
        (602, 54, 144, "#D28E5C"), (658, 50, 136, "#BA6E54"), (710, 56, 148, "#DCA46A"),
    ]:
        c.rect("far_horizon", hx_r, hy_r, hw_r, 42, hcol)
        c.poly("far_horizon", [(hx_r - 2, hy_r), (hx_r + 6, hy_r - 6), (hx_r + hw_r - 6, hy_r - 6), (hx_r + hw_r + 2, hy_r)], "#8E4234")
        c.ellipse("lit_night", hx_r + hw_r * 0.5, hy_r + 12, 2.2, 2.6, "#FFE29C", a=0.76)
    for cx_t, by_t, h_t, w_t in [(362, 182, 52, 5.2), (384, 182, 60, 5.8), (576, 182, 58, 5.6), (598, 182, 48, 4.8)]:
        c.rect("mid_landmark", cx_t - 1.2, by_t - 8, 2.4, 8, "#4A3426")
        c.path("mid_landmark", f"M{cx_t - w_t},{by_t - 7}Q{cx_t - w_t * 1.1},{by_t - h_t * 0.56},{cx_t},{by_t - h_t}Q{cx_t + w_t * 1.1},{by_t - h_t * 0.56},{cx_t + w_t},{by_t - 7}Z", "#244234")
    # Classic wooden Turkish bistro chairs flanking çay samovar cart
    for bx_t in (78, 882):
        c.rect("near_street", bx_t - 11, gy - 16, 22, 2.4, "#FAF6EE")
        c.rect("near_street", bx_t - 1.2, gy - 14, 2.4, 14, "#2B2B30")
        c.ellipse("lit_night", bx_t + 5, gy - 19, 1.5, 2.0, "#FFE69C")
        c.glow_halo(bx_t + 5, gy - 19, 8, "#FFE296", "#E89242", 0.28)
    for i in range(60):
        c.rect("ground_surface", 12 + ((i * 59) % 936), gy + 2 + ((i * 23) % 82), 2.0, 1.2, "#F8F0E4" if i % 2 else "#38302A", a=0.22)
    # Grounded Eminönü stone embankment wall across the Golden Horn far shore
    c.rect("mid_water", 198, 178, 564, 5.5, "#B8A890")
    c.rect("mid_water", 198, 177.2, 564, 1.4, "#ECE2CE", a=0.72)
    for eb in range(36):
        c.rect("mid_water", 202 + eb * 15.6, 179.4, 12.0, 2.4, "#8E7E68", a=0.45)

    # Classic gliding white-and-ochre Bosphorus VAPUR ferry crossing Golden Horn (clear of lamp!)
    fx_v = 346.0
    c.poly("mid_water", [(fx_v - 34, 198), (fx_v + 38, 198), (fx_v + 30, 205), (fx_v - 28, 205)], "#F4EFE2")
    c.rect("mid_water", fx_v - 31, 200.8, 62, 1.6, "#1E4662")
    c.rect("mid_water", fx_v - 24, 191, 48, 7.2, "#FAF6EE")
    c.rect("mid_water", fx_v - 26, 189.2, 52, 2.2, "#C68C32")
    for wxi in range(6):
        c.rect("mid_water", fx_v - 20 + wxi * 7.4, 192.6, 4.6, 3.6, "#2A3642")
        c.rect("lit_night", fx_v - 19.3 + wxi * 7.4, 193.2, 3.2, 2.4, "#FFE29C", a=0.84)
    c.rect("mid_water", fx_v - 4, 181, 8.0, 9.0, "#E4B23E")
    c.rect("mid_water", fx_v - 4, 181, 8.0, 2.6, "#24282E")

    # HERO LANDMARK: YENI CAMI (New Mosque) across Golden Horn with cascading domes & minarets!
    mx_c = 480.0
    c.rect("mid_landmark", mx_c - 66, 134, 132, 46, grad=lin_grad(mx_c - 66, 134, mx_c + 66, 134, "#EFE4D0", "#C0B096"))
    for bi in range(44):
        c.rect("mid_landmark", mx_c - 60 + ((bi * 29) % 116), 140 + ((bi * 11) % 34), 5.4, 1.6, "#FFF8EA" if bi % 2 else "#8C785E", a=0.34)
    # Arched Yeni Cami facade windows & royal portico arcade
    for rwx in (mx_c - 50, mx_c - 30, mx_c - 10, mx_c + 10, mx_c + 30, mx_c + 50):
        c.rect("mid_landmark", rwx - 3.6, 144, 7.2, 11, "#2A323C", rx=2.6)
        c.rect("lit_night", rwx - 2.6, 145, 5.2, 9, "#FFE29C", a=0.76, rx=2.0)
    for pax in range(-48, 52, 24):
        c.path("mid_landmark", f"M{mx_c + pax - 7},180L{mx_c + pax - 7},165Q{mx_c + pax},158,{mx_c + pax + 7},165L{mx_c + pax + 7},180Z", "#2E2826", a=0.78)
        c.rect("lit_night", mx_c + pax - 4.8, 166, 9.6, 13, "#FFD888", a=0.58)
    for sdx in (mx_c - 44, mx_c + 44):
        c.path("mid_landmark", f"M{sdx - 24},134Q{sdx},{102},{sdx + 24},134Z", "#5C6E7E")
    c.rect("mid_landmark", mx_c - 38, 120, 76, 16, "#E6D8C0")
    for dwi in range(7):
        c.rect("mid_landmark", mx_c - 32 + dwi * 10.0, 123, 5.2, 8.2, "#2A323C", rx=1.8)
        c.rect("lit_night", mx_c - 31.2 + dwi * 10.0, 123.8, 3.6, 6.6, "#FFE29C", a=0.80)
    c.path("mid_landmark", f"M{mx_c - 38},120Q{mx_c - 36},{76},{mx_c},{72}Q{mx_c + 36},{76},{mx_c + 38},120Z", grad=lin_grad(mx_c - 38, 72, mx_c + 38, 120, "#687C8E", "#3D4E5E"))
    c.rect("mid_landmark", mx_c - 0.9, 60, 1.8, 12, "#E8C252")
    c.ellipse("mid_landmark", mx_c, 58.2, 2.6, 2.6, "#E8C252")
    _minaret(c, "mid_landmark", mx_c - 72, 180, 106, 6.0)
    _minaret(c, "mid_landmark", mx_c + 72, 180, 106, 6.0)

    # Flanking Karaköy Ferry Terminal (Ottoman revival domes) & Eminönü waterfront!
    for bx, bw, btop, hi, lo, awc in [
        (6, 194, 88, "#E2CFAF", "#AC9674", "#1E4B68"),
        (760, 194, 88, "#D49664", "#9E6A42", "#9A2830"),
    ]:
        c.rect("mid_architecture", bx, btop, bw, gy - btop, grad=lin_grad(bx, btop, bx + bw, btop, hi, lo))
        c.cornice_dentils("mid_architecture", bx - 2, btop - 3.5, bw + 4, 6.0, "#FAF4E8", "#FFFFFF", "#7C6450")
        # Iconic Ottoman corner cupola crowning Karaköy terminal wings!
        cx_w = bx + bw * 0.5
        c.rect("mid_architecture", cx_w - 31, btop - 6.5, 62, 4.0, "#EFE6D6")
        c.path("mid_architecture", f"M{cx_w - 28},{btop - 6.5}Q{cx_w},{btop - 32},{cx_w + 28},{btop - 6.5}Z", "#526878")
        c.rect("mid_architecture", cx_w - 0.8, btop - 38, 1.6, 8, "#E8C252")
        for fi in range(44):
            c.rect("mid_architecture", bx + 6 + ((fi * 29) % 178), btop + 10 + ((fi * 17) % 104), 4.6, 1.4, "#FFF6EC" if fi % 2 else "#5A3022", a=0.28)
        for wy in (btop + 16, btop + 52):
            for wx in (bx + 22, bx + 84, bx + 146):
                c.rect("mid_architecture", wx - 1.6, wy - 1.6, 25.2, 27.2, "#FAF4E6")
                c.rect("mid_architecture", wx, wy, 22, 24, "#24303C")
                c.rect("lit_night", wx + 1.0, wy + 1.0, 20, 22, "#FFE29C", a=0.80)
                c.rect("mid_architecture", wx + 10.4, wy, 1.2, 24, "#FAF4E6")
                c.rect("mid_architecture", wx, wy + 11.4, 22, 1.2, "#FAF4E6")
                c.rect("mid_architecture", wx - 3.6, wy + 22.8, 29.2, 2.0, "#24282E")
                for pk in range(5):
                    c.rect("mid_architecture", wx - 2.6 + pk * 6.4, wy + 17.6, 1.1, 5.2, "#24282E")
        c.scalloped_awning("mid_architecture", bx + 4, gy - 62, bw - 8, 13, 9, awc, "#FAF4EA", "#1E1416")
        c.rect("mid_architecture", bx + 10, gy - 49, bw - 20, 49, "#2C2220")
        c.rect("lit_night", bx + 16, gy - 42, bw - 32, 32, "#FFD888", a=0.84)
        for lci, lcol in enumerate(["#E64A52", "#F4BC3A", "#38A89A", "#5678C4"]):
            lx_m = bx + 28 + lci * 44
            c.ellipse("mid_architecture", lx_m, gy - 41, 4.0, 5.0, lcol)
            c.ellipse("lit_night", lx_m, gy - 41, 2.8, 3.6, "#FFF2C0", a=0.82)
            c.glow_halo(lx_m, gy - 41, 9, "#FFE498", lcol, 0.28)

    # Classic GALATA BRIDGE steel-green parapet lined with iconic tilted FISHING RODS!
    c.rect("near_street", 204, gy - 22, 552, 22, "#4B6268")
    for bl in range(44):
        c.rect("near_street", 210 + bl * 12.4, gy - 20, 9.0, 17, "#5C747A" if bl % 2 else "#3E5258", a=0.60)
    c.rect("near_street", 202, gy - 25, 556, 3.6, "#DCE2E0")
    c.rect("near_street", 204, gy - 42, 552, 2.2, "#24363E")
    for rx_i in range(210, 752, 16):
        c.rect("near_street", rx_i, gy - 42, 1.8, 17, "#24363E")
    # Iconic Galata Bridge tilted anglers' fishing rods & white fishing buckets!
    # Keep rods flanking Yeni Cami cleanly so the mosque silhouette breathes clearly.
    for rod_i, rx_a in enumerate([232, 276, 320, 364, 594, 638, 682, 726]):
        ang_dx = -16 if rx_a < 480 else 16
        tip_y = gy - 94 - (rod_i % 3) * 7
        c.poly("near_street", [(rx_a, gy - 32), (rx_a + ang_dx, tip_y), (rx_a + ang_dx + 1.4, tip_y), (rx_a + 1.4, gy - 32)], "#22262A")
        c.rect("near_street", rx_a + ang_dx, tip_y, 0.7, (gy - 24) - tip_y, "#EAE6DC", a=0.38)
        if rod_i % 2 == 0:
            c.rect("near_street", rx_a - 6, gy - 10, 8.6, 10.0, "#F2ECE0", rx=1.2)
            c.rect("near_street", rx_a - 6.6, gy - 11.2, 9.8, 1.8, "#C83E3A")
    # Vintage Karaköy çay samovar & red simit bread cart!
    cx_s = 480.0
    c.rect("near_street", cx_s - 18, gy - 24, 36, 16, "#B82A2E", rx=2.0)
    c.rect("near_street", cx_s - 19, gy - 26, 38, 2.8, "#F2C448")
    c.ellipse("near_street", cx_s - 10, gy - 7, 6.2, 6.2, "#24262A")
    c.ellipse("near_street", cx_s - 10, gy - 7, 2.6, 2.6, "#C4A878")
    c.ellipse("near_street", cx_s + 10, gy - 7, 6.2, 6.2, "#24262A")
    c.ellipse("near_street", cx_s + 10, gy - 7, 2.6, 2.6, "#C4A878")
    c.rect("near_street", cx_s - 6, gy - 38, 12, 12, "#D4A646", rx=2.0)
    c.ellipse("near_street", cx_s, gy - 38, 5.2, 2.2, "#E8C468")
    # Delicate steam wisps rising from brass samovar + golden sesame simit rings!
    c.path("near_street", f"M{cx_s - 1},{gy - 42}Q{cx_s - 5},{gy - 48},{cx_s - 1},{gy - 54}Q{cx_s + 3},{gy - 48},{cx_s + 1},{gy - 42}Z", "#FFF8EC", a=0.52)
    for smx in (cx_s - 12, cx_s + 12):
        c.ellipse("near_street", smx, gy - 28.5, 3.0, 2.6, "#C88A38")
        c.ellipse("near_street", smx, gy - 28.5, 1.3, 1.1, "#F6E2BE")
    # Glowing Istanbul harbor lamps along Galata Bridge
    for lx_a in (284, 676):
        c.rect("near_street", lx_a - 2.0, gy - 68, 4.0, 46, "#1E2A32")
        c.ellipse("near_street", lx_a, gy - 73, 5.2, 5.6, "#FAF6EA")
        c.ellipse("lit_night", lx_a, gy - 73, 4.6, 5.0, "#FFF2C4")
        c.glow_halo(lx_a, gy - 73, 22, "#FFE6A2", "#E89242", 0.36)
        c.poly("lit_night", [(lx_a - 5, gy - 68), (lx_a + 5, gy - 68), (lx_a + 28, gy + 24), (lx_a - 28, gy + 24)], "#FFE6A2", a=0.14)

    # Warm Anatolian basalt & limestone bridge deck pavers
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#9A9288", "#625A52"))
    stone_cols = ["#AAA298", "#867E76", "#B8B0A4", "#787068"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 24 + row * 5
        off = (row % 2) * (rw_base * 0.5)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 20:
            w = rw_base + ((idx * 11) % 7) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.8, stone_cols[idx % len(stone_cols)], rx=1.8, a=0.86)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.4, "#F8F0E4", a=0.20)
            x_cur += w
            idx += 1
    for i in range(520):
        fx = 4 + ((i * 71 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#F8F0E4" if i % 2 else "#38302A", a=0.20)


def build_karakoy() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "tr/istanbul/karakoy",
        "Karaköy",
        "Galata Bridge Anglers · Yeni Cami · Brass Samovar · Karaköy Quay",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_golden_horn(c)
    _draw_yeni_cami_and_galata_bridge(c)
    return c.to_scene_dict()
