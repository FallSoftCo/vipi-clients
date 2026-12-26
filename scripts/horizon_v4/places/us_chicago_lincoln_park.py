"""#028 Lincoln Park (South Pond, Conservatory & Greystones), Chicago, IL — v6.2 Master-Craft.

Monument Valley x Studio Ghibli x serene Chicago lakefront park editorial gouache:
  - Soft rose-amber Great Lakes autumn sunset w/ double west-side shafts, volumetric cumulus,
    cirrus streaks, migrating Canada geese V-formation, quadratic-Bezier crescent moon &
    16 evening stars.
  - Distant Gold Coast lakefront skyline (8 varied high-rises w/ mullions, setbacks & amber/
    cyan windows + tapered X-braced John Hancock Center w/ twin ruby-tipped spires) AND
    classic Chicago limestone Greystone & red-brick bay-front townhouses w/ peaked slate
    turrets along Lincoln Park West peeking softly behind autumn park oaks.
  - Left hero landmark: Historic Victorian Lincoln Park Conservatory glasshouse (symmetrical
    wings, curved arched Palm House dome, white iron glazing ribs, gilded finial, warm glowing
    amber interior & lush tropical palm silhouettes preserved cleanly at Blue Hour!).
  - Center hero landmark: Studio Gang's sculptural bent-wood Honeycomb Pavilion (Peoples Gas
    Education Pavilion) arching dramatically over South Pond w/ double-layer laminated cedar
    latticework & soft vaulted golden uplight glow.
  - Serene South Pond lagoon w/ broken skyline/pavilion/conservatory reflections, 50+ ripples
    & glints, 2 paddling mallard ducks w/ wakes, 14 V-notched lily pads w/ blush lotus blooms &
    native Illinois tallgrass prairie shoreline (cattails, sedges, goldenrod & coneflowers).
  - Weathered cedar Nature Boardwalk deck (8 plank courses, butt joints, brass nail pairs,
    420+ organic wood-grain flecks, 3-tier steel cable railing, green park benches, 3 vintage
    Chicago Park District globe lamps w/ conical Blue-Hour pools, sculpted Midwest autumn oaks
    & 140+ fallen golden/crimson oak leaves).
"""

from __future__ import annotations

import math
from typing import Any

from horizon_v4.builder import _r, lin_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas, _scallop_cloud_path


def _pseudo(n: int, seed: float = 1.0) -> float:
    return (math.sin(n * 12.9898 + seed * 78.233) * 43758.5453) % 1.0


def _draw_sky_and_gold_coast_skyline(c: PlaceSceneCanvas) -> None:
    base_y = 186.0
    c.rect("sky_haze", 0, 0, PLACE_VB_W, base_y + 2, grad=lin_grad(0, 0, 0, 174, "#6A6E98", "#EC9C7C", 1.0, 1.0))
    c.rect("sky_haze", 0, 38, PLACE_VB_W, 148, grad=lin_grad(0, 38, 0, base_y, "#F0A47A", "#FFE8BA", 0.0, 0.90))
    for sx0, sw, a_s in ((86, 112, 0.18), (286, 74, 0.12)):
        c.poly("sky_haze", [(sx0, 0), (sx0 + sw, 0), (sx0 + sw + 220, base_y), (sx0 + 185, base_y)], grad=lin_grad(sx0, 0, sx0 + 210, base_y, "#FFEAB8", "#FFE2A6", a_s, 0.0))
    c.cirrus_streak(196, 24, 212, 3.8, "#FFE6CC", 0.32)
    c.cirrus_streak(532, 18, 202, 3.4, "#FCD8C6", 0.28)
    c.cirrus_streak(804, 22, 188, 3.6, "#F8C8BE", 0.28)
    c.cumulus_bank(156, 52, 214, 22, "#A284A4", "#E09A90", "#FFE4B6", a=0.44, seed=4)
    c.cumulus_bank(518, 42, 234, 20, "#967EA2", "#D69092", "#FFDEA8", a=0.38, seed=7)
    c.cumulus_bank(806, 48, 226, 24, "#8E789E", "#CE8C92", "#FCD2A4", a=0.40, seed=9)

    # Quadratic-Bezier crescent moon (zero cutout disc!), stars & migrating geese
    mx, my = 128.0, 30.0
    c.path("sky_haze", f"M{_r(mx - 2)},{_r(my - 9.0)}Q{_r(mx + 10.0)},{_r(my - 2)},{_r(mx - 1.5)},{_r(my + 9.0)}Q{_r(mx + 3.8)},{_r(my + 0.4)},{_r(mx - 2)},{_r(my - 9.0)}Z", fill="#FFF4D8", a=0.88)
    c.glow_halo(mx + 1.5, my, 20, "#FFF2C8", "#D4A87E", 0.22)
    for si in range(16):
        c.ellipse("lit_night", 24 + _pseudo(si, 4.3) * 912, 8 + _pseudo(si, 8.9) * 44, 0.8 + _pseudo(si, 2.1) * 0.7, 0.8 + _pseudo(si, 2.1) * 0.7, "#FFF6DC", a=0.48 + _pseudo(si, 6.2) * 0.36)
    for bx, by, sc in ((392, 34, 0.90), (408, 40, 0.82), (424, 30, 0.78), (440, 44, 0.72), (456, 36, 0.68)):
        c.path("sky_haze", f"M{_r(bx - 5.2 * sc)},{_r(by)}Q{_r(bx - 2.0 * sc)},{_r(by - 3.2 * sc)},{_r(bx)},{_r(by - 0.5 * sc)}Q{_r(bx + 2.0 * sc)},{_r(by - 3.2 * sc)},{_r(bx + 5.2 * sc)},{_r(by)}Q{_r(bx + 2.0 * sc)},{_r(by - 1.4 * sc)},{_r(bx)},{_r(by + 0.7 * sc)}Q{_r(bx - 2.0 * sc)},{_r(by - 1.4 * sc)},{_r(bx - 5.2 * sc)},{_r(by)}Z", fill="#504050", a=0.72)

    # ===== Lincoln Park West Classic Chicago Greystone & Red-Brick Bay Row (far left on mid_architecture!) =====
    for idx, (gx_h, gw, gh, bcol) in enumerate(((4, 38, 66, "#B6AEA2"), (42, 42, 74, "#A04C3C"), (84, 36, 62, "#C4BCB0"), (120, 38, 68, "#9A4638"))):
        c.rect("mid_architecture", gx_h, base_y - gh, gw, gh, bcol)
        c.rect("mid_architecture", gx_h - 1, base_y - gh - 2, gw + 2, 3.2, "#EFE6D8")
        c.cornice_dentils("mid_architecture", gx_h, base_y - gh - 1, gw, 4.0, "#EFE6D8", "#FFF8EC", "#3C2824")
        c.rect("mid_architecture", gx_h + gw * 0.5 - 8, base_y - gh - 12, 16, 12, "#46505A")
        c.rect("mid_architecture", gx_h + 6, base_y - gh - 22, 8, 12, "#7C382E")  # brick chimney
        for bf in range(6):
            c.rect("mid_architecture", gx_h + 4 + _pseudo(idx * 20 + bf, 2.3) * (gw - 14), base_y - gh + 6 + _pseudo(idx * 20 + bf, 6.1) * (gh - 16), 8.0, 2.4, "#F6EEE2" if bf % 2 == 0 else "#4A3632", a=0.32)
        if idx == 1:
            c.poly("mid_architecture", [(gx_h + 4, base_y - gh), (gx_h + 15, base_y - gh - 24), (gx_h + 26, base_y - gh)], "#3C4652")
            c.rect("mid_architecture", gx_h + 14.3, base_y - gh - 29, 1.4, 6.0, "#DFB858")
        for wy in (base_y - gh + 10, base_y - gh + 28, base_y - gh + 46):
            for wx_o in (gx_h + 7, gx_h + gw - 16):
                c.rect("mid_architecture", wx_o - 1.2, wy - 2.0, 9.4, 2.0, "#EFE6D4")
                c.rect("mid_architecture", wx_o, wy, 7.0, 11.0, "#2E3A46")
                c.rect("lit_night", wx_o + 0.8, wy + 0.8, 5.4, 9.4, "#FFD47E", a=0.80)
                c.rect("lit_night", wx_o + 3.2, wy + 0.8, 0.8, 9.4, "#F4ECE0", a=0.86)

    # ===== Distant Gold Coast High-Rises peeking above autumn park canopy =====
    for idx, (tx, tw, th) in enumerate([(442, 28, 56), (484, 30, 62), (520, 30, 72), (554, 30, 84), (588, 32, 94), (694, 30, 88), (728, 32, 74), (764, 30, 66), (798, 28, 60), (830, 30, 54), (866, 32, 48), (904, 30, 44)]):
        c.rect("far_horizon", tx, base_y - th, tw, th, "#54657E", a=0.86)
        c.rect("far_horizon", tx, base_y - th, 2.2, th, "#FAD6B4", a=0.38)
        if idx % 2 == 0:
            c.rect("far_horizon", tx + 5, base_y - th - 5, tw - 10, 5, "#3E4C62", a=0.88)
            c.rect("far_horizon", tx + 9, base_y - th - 9, tw - 18, 4, "#313C4E", a=0.88)
        if idx in (2, 5, 8):
            c.rect("far_horizon", tx + tw * 0.5 - 0.8, base_y - th - 16, 1.6, 11, "#D6D8E0", a=0.80)
        for mx_m in range(int(tx + 7), int(tx + tw - 3), 7):
            c.rect("far_horizon", mx_m, base_y - th + 3, 0.8, th - 36, "#96B0CE", a=0.22)
        cols = max(2, int((tw - 6) // 7))
        cw = (tw - 8) / cols
        for wy in range(int(base_y - th + 6), int(base_y - 30), 7):
            for ci in range(cols):
                rv = _pseudo(idx * 71 + wy + ci * 11, 2.7)
                if rv < 0.36:
                    continue
                c.rect("lit_night", tx + 4 + ci * cw, wy, cw - 1.6, 2.0, "#FFE096" if rv < 0.72 else "#B6E8F4", a=0.66)

    # Iconic Tapered X-Braced JOHN HANCOCK CENTER framing South Pond!
    hx, hy_top = 648.0, base_y - 126.0
    c.poly("far_horizon", [(hx - 23, base_y), (hx - 13, hy_top), (hx + 13, hy_top), (hx + 23, base_y)], "#272E36")
    for tier in range(5):
        t0, t1 = tier / 5.0, (tier + 1) / 5.0
        y0, y1 = hy_top + t0 * (base_y - hy_top), hy_top + t1 * (base_y - hy_top)
        w0, w1 = 13.0 + t0 * 10.0, 13.0 + t1 * 10.0
        c.beam("far_horizon", hx - w0, y0, hx + w1, y1, 1.5, "#606B78")
        c.beam("far_horizon", hx + w0, y0, hx - w1, y1, 1.5, "#606B78")
        if tier < 4:
            c.rect("lit_night", hx - w0 + 4, y0 + 10, (w0 - 4) * 2.0, 2.6, "#FFE296" if tier % 2 == 0 else "#A8E0EE", a=0.72)
    for ax in (hx - 6.8, hx + 6.8):
        c.rect("far_horizon", ax - 1.1, hy_top - 26, 2.2, 28, "#EAE4DE")
        c.ellipse("lit_night", ax, hy_top - 27, 2.0, 2.0, "#FF4E42")
        c.glow_halo(ax, hy_top - 27, 10, "#FF6E58", "#E84434", 0.44)

    # Layered golden-green autumn park shoreline ridge + multi-lobed distant trees!
    c.path("far_horizon", f"M0,{base_y}L0,{base_y - 26}Q140,{base_y - 42},280,{base_y - 26}Q440,{base_y - 38},600,{base_y - 22}Q780,{base_y - 36},964,{base_y - 20}L964,{base_y}Z", fill="#475B36", a=0.94)
    for fx, fw, fh, fc in (
        (110, 68, 28, "#8F4A32"), (358, 76, 32, "#A8622E"), (392, 62, 38, "#943A28"),
        (566, 66, 26, "#6D7A3A"), (736, 72, 34, "#A25C2A"), (776, 82, 40, "#C4722C"),
        (818, 68, 36, "#863E28"), (856, 64, 30, "#5E6E36"),
    ):
        c.path("far_horizon", _scallop_cloud_path(fx, base_y - 20, fw, fh, lobes=5, seed=int(fx)), fill=fc, a=0.90)
        c.path("far_horizon", _scallop_cloud_path(fx - 8, base_y - 26, fw * 0.56, fh * 0.52, lobes=4, seed=int(fx) + 5), fill="#E2A43E", a=0.45)
    # Charming tiny distant red-brick park boathouse peeking right behind pond shoreline!
    bh_x = 768.0
    c.rect("mid_architecture", bh_x - 18, base_y - 22, 36, 22, "#9C4638")
    c.poly("mid_architecture", [(bh_x - 21, base_y - 22), (bh_x, base_y - 34), (bh_x + 21, base_y - 22)], "#3C4650")
    for bw_x in (bh_x - 11, bh_x + 3):
        c.rect("mid_architecture", bw_x, base_y - 16, 8, 9, "#2E3A46")
        c.rect("lit_night", bw_x + 1, base_y - 15, 6, 7, "#FFD47E", a=0.84)


def _draw_conservatory_and_honeycomb(c: PlaceSceneCanvas) -> None:
    wl = 184.0
    # ===== Left Hero Landmark: Historic Victorian LINCOLN PARK CONSERVATORY Glasshouse =====
    cx, cy = 248.0, wl
    # Lush asymmetrical indoor botanical palms/ferns inside BOTH side greenhouse wings!
    for wx in (cx - 82, cx + 32):
        c.rect("mid_landmark", wx, cy - 28, 50, 28, "#C6E0DA", a=0.90)
        c.rect("lit_night", wx + 2, cy - 26, 46, 24, "#FFD684", a=0.72)
        for fi, (fx_o, fw_f, fh_f, sd_f) in enumerate(((11, 16, 15, 3), (25, 20, 19, 8), (39, 15, 13, 12))):
            c.path("mid_landmark", _scallop_cloud_path(wx + fx_o, cy - fh_f * 0.52, fw_f, fh_f, lobes=5, seed=int(wx) + sd_f), fill="#2B5E42" if fi != 1 else "#387250", a=0.80)
            c.path("lit_night", _scallop_cloud_path(wx + fx_o, cy - fh_f * 0.52, fw_f * 0.88, fh_f * 0.88, lobes=5, seed=int(wx) + sd_f), fill="#234F36", a=0.58)
            c.rect("mid_landmark", wx + fx_o - 3, cy - 5, 6, 4.5, "#8C523E", a=0.78)
        for rx_g in range(int(wx) + 8, int(wx + 48), 8):
            c.rect("mid_landmark", rx_g, cy - 28, 1.2, 28, "#F6F0E4")
            c.rect("lit_night", rx_g, cy - 26, 1.0, 24, "#F6F0E4", a=0.84)
        c.rect("mid_landmark", wx, cy - 15, 50, 1.1, "#F6F0E4", a=0.86)
        c.rect("mid_landmark", wx - 2, cy - 30, 54, 3.2, "#F2EAE0")
        c.rect("mid_landmark", wx + 10, cy - 34, 30, 4.2, "#E4EFEA")
        for vx_f in (wx + 12, wx + 25, wx + 38):
            c.ellipse("mid_landmark", vx_f, cy - 35.2, 1.3, 1.8, "#C4B484")
    # Central arched Victorian Palm House iron-and-glass dome!
    c.path("mid_landmark", f"M{_r(cx - 36)},{_r(cy)}Q{_r(cx - 32)},{_r(cy - 64)},{_r(cx)},{_r(cy - 68)}Q{_r(cx + 32)},{_r(cy - 64)},{_r(cx + 36)},{_r(cy)}Z", grad=lin_grad(cx - 32, cy - 68, cx + 32, cy, "#DCEEE8", "#86ACA6"))
    c.path("lit_night", f"M{_r(cx - 31)},{_r(cy - 2)}Q{_r(cx - 27)},{_r(cy - 56)},{_r(cx)},{_r(cy - 60)}Q{_r(cx + 27)},{_r(cy - 56)},{_r(cx + 31)},{_r(cy - 2)}Z", fill="#FFCE74", a=0.64)
    # Lush curved tropical palm fronds silhouetted cleanly BOTH day & night!
    for ln in ("mid_landmark", "lit_night"):
        for dx_f, dy_f in ((-20, -32), (-11, -42), (0, -46), (11, -42), (20, -32)):
            c.path(ln, f"M{_r(cx)},{_r(cy - 5)}Q{_r(cx + dx_f * 0.45)},{_r(cy + dy_f * 0.85)},{_r(cx + dx_f)},{_r(cy + dy_f)}Q{_r(cx + dx_f * 0.5)},{_r(cy + dy_f * 0.6)},{_r(cx)},{_r(cy - 5)}Z", fill="#25543B", a=0.84 if ln == "mid_landmark" else 0.72)
    # Crisp white iron conservatory ribs & horizontal purlins trimmed STRICTLY inside dome curve!
    for ln in ("mid_landmark", "lit_night"):
        for rx_d in (-18, -6, 6, 18):
            c.beam(ln, cx + rx_d * 1.35, cy - 1, cx + rx_d * 0.22, cy - 61, 1.1, "#F8F2E6", a=0.88)
        c.rect(ln, cx - 29.5, cy - 22, 59, 1.3, "#F8F2E6", a=0.88)
        c.rect(ln, cx - 21.0, cy - 42, 42, 1.3, "#F8F2E6", a=0.88)
    c.rect("mid_landmark", cx - 1.1, cy - 77, 2.2, 12, "#D6B85C")
    c.ellipse("mid_landmark", cx, cy - 78, 2.2, 2.2, "#F6DA72")
    c.glow_halo(cx, cy - 28, 54, "#FFE096", "#E89238", 0.30)
    c.rect("mid_landmark", cx - 86, cy - 3, 172, 6.0, "#C8C0B2")

    # ===== Center Hero Landmark: Studio Gang's Bent-Wood HONEYCOMB PAVILION! =====
    px, py = 492.0, wl + 2
    c.path(
        "mid_landmark",
        f"M{_r(px - 66)},{_r(py)}Q{_r(px - 54)},{_r(py - 58)},{_r(px)},{_r(py - 60)}"
        f"Q{_r(px + 54)},{_r(py - 58)},{_r(px + 66)},{_r(py)}L{_r(px + 53)},{_r(py)}"
        f"Q{_r(px + 44)},{_r(py - 42)},{_r(px)},{_r(py - 44)}Q{_r(px - 44)},{_r(py - 42)},{_r(px - 53)},{_r(py)}Z",
        grad=lin_grad(px - 66, py - 60, px + 66, py, "#E2AA6C", "#8E5A2E"),
    )
    # Cross-laminated cedar honeycomb ribs tucked STRICTLY inside the smooth vault curve!
    for ox in range(-44, 48, 12):
        h_rib = 43.0 * (1.0 - (ox / 58.0) ** 2)
        c.beam("mid_landmark", px + ox - 5, py - 2, px + ox + 5, py - h_rib - 3, 2.0, "#9E6636")
        c.beam("mid_landmark", px + ox + 5, py - 2, px + ox - 5, py - h_rib - 3, 2.0, "#DDA568")
        c.ellipse("mid_landmark", px + ox, py - h_rib * 0.55 - 2, 2.0, 2.0, "#7C4D26")
    for ry_o, w_r in ((-14, 52), (-26, 44), (-38, 30)):
        c.rect("mid_landmark", px - w_r, py + ry_o, w_r * 2, 1.5, "#C89054", a=0.72)
    c.ellipse("lit_night", px, py - 15, 38, 17, "#FFD278", a=0.38)
    c.rect("mid_landmark", px - 72, py - 2.5, 144, 5.5, "#C4B8A8")


def _mallard_duck(c: PlaceSceneCanvas, dx: float, dy: float, facing: float = 1.0) -> None:
    """Tiny paddling mallard duck with iridescent emerald head, chestnut breast & subtle wake."""
    c.ellipse("mid_water", dx, dy, 6.2, 2.8, "#B8B0A6")
    c.ellipse("mid_water", dx + 3.2 * facing, dy - 0.5, 3.0, 2.4, "#6E3E2A")
    c.ellipse("mid_water", dx + 5.2 * facing, dy - 3.6, 2.4, 2.2, "#1E5C48")
    c.poly("mid_water", [(dx + 7.2 * facing, dy - 3.8), (dx + 9.8 * facing, dy - 3.2), (dx + 7.2 * facing, dy - 2.6)], "#E8AE38")
    c.wave_glint("mid_water", dx - 10.0 * facing, dy + 2.2, 14, 0.9, "#D8F6F2", 0.52)


def _draw_south_pond_and_boardwalk(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    wl = 184.0
    # ===== Serene South Pond Lagoon + Reflections + Ducks + Lily Pads =====
    c.rect("mid_water", 0, wl, PLACE_VB_W, gy - wl + 4, grad=lin_grad(0, wl, 0, gy, "#34707C", "#18424A"))
    for rx, rw, rcol in ((248, 42, "#FFDC94"), (492, 36, "#E8BA78"), (648, 22, "#FFE096"), (566, 20, "#98DCE8")):
        for i in range(6):
            c.wave_glint("mid_water", rx + math.sin(i * 1.9) * 2.5, wl + 5 + i * 6.8, rw - i * 2.2, 1.3, rcol, 0.36 - i * 0.04)
    for i in range(62):
        c.wave_glint("mid_water", 18 + _pseudo(i, 2.1) * 924, wl + 4 + _pseudo(i, 7.3) * (gy - wl - 6), 14 + _pseudo(i, 4.5) * 26, 1.0, "#C4F2EE", 0.22 + _pseudo(i, 1.6) * 0.20)
    for i in range(34):
        c.wave_glint("lit_night", 120 + _pseudo(i, 5.9) * 720, wl + 6 + _pseudo(i, 8.7) * (gy - wl - 8), 12 + _pseudo(i, 3.3) * 18, 0.9, "#FFE296", 0.30)

    # 14 V-notched emerald water lily pads & blush-pink lotus blossoms
    pads = [
        (154, 212, 11), (176, 218, 9), (194, 210, 8), (318, 208, 12), (344, 216, 10),
        (364, 208, 9), (538, 214, 11), (560, 218, 9), (710, 209, 10), (734, 218, 12),
        (756, 210, 9), (804, 214, 11), (826, 219, 8), (416, 216, 10),
    ]
    for lpx, lpy, lrx in pads:
        c.ellipse("mid_water", lpx, lpy, lrx, lrx * 0.36, "#4A7D48")
        c.poly("mid_water", [(lpx, lpy), (lpx + lrx, lpy - 2.0), (lpx + lrx, lpy + 2.0)], "#23505A")
    for flx, fly in ((176, 216), (318, 206), (560, 216), (734, 216), (804, 212)):
        c.ellipse("mid_water", flx, fly, 3.0, 2.2, "#F6CCD6")
        c.ellipse("mid_water", flx, fly - 0.6, 1.4, 1.0, "#FFE498")
    # Two paddling mallard ducks & tiny duckling gliding serenely across open water!
    _mallard_duck(c, 434.0, 202.0, facing=1.0)
    _mallard_duck(c, 672.0, 206.0, facing=-1.0)
    _mallard_duck(c, 412.0, 205.0, facing=1.0)
    _mallard_duck(c, 294.0, 200.0, facing=1.0)

    # Native Illinois tallgrass prairie shoreline beds (cattails, sedges, goldenrod, coneflowers & susans!)
    for rx in range(96, 840, 14):
        if (154 <= rx <= 354) or (412 <= rx <= 566) or (626 <= rx <= 764):
            continue
        rh = 18 + int(_pseudo(rx, 4.1) * 16)
        c.beam("near_street", rx, gy - 2, rx + ((rx % 5) - 2) * 1.8, gy - rh, 1.5, "#6A7E42")
        c.beam("near_street", rx + 4, gy - 2, rx + 4 - ((rx % 3) - 1) * 2.2, gy - rh * 0.78, 1.2, "#4F6B38")
        if rx % 3 == 0:
            c.rect("near_street", rx - 1.6, gy - rh + 2, 3.2, 6.4, "#5E3A2A", rx=1.4)
        elif rx % 5 == 0:
            c.ellipse("near_street", rx, gy - rh, 2.4, 3.6, "#E6B438")
        elif rx % 4 == 0:
            c.ellipse("near_street", rx, gy - rh + 1, 2.2, 1.6, "#A65C9E")
        else:
            c.ellipse("near_street", rx, gy - rh, 2.0, 1.6, "#F2C038")
            c.ellipse("near_street", rx, gy - rh, 0.8, 0.7, "#3E2618")

    # ===== Weathered Cedar Timber Nature Boardwalk Deck (8 plank rows + butt joints + nail pairs!) =====
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 92, grad=lin_grad(0, gy, 0, gy + 92, "#BE9870", "#846446"))
    c.rect("ground_surface", 0, gy - 3.5, PLACE_VB_W, 3.2, "#D2B088")  # sunlit edge coping board
    for row in range(8):
        ry = gy + 2 + row * 11.2
        c.rect("ground_surface", 0, ry, PLACE_VB_W, 1.2, "#684C32", a=0.40)
        c.rect("ground_surface", 0, ry + 1.2, PLACE_VB_W, 5.0, "#D2AC82" if row % 2 == 0 else "#9C7854", a=0.22)
        for jx in range(28 + (row % 2) * 52, int(PLACE_VB_W), 104):
            c.rect("ground_surface", jx, ry + 1.0, 1.2, 10.2, "#5E432C", a=0.42)
            c.ellipse("ground_surface", jx - 2.8, ry + 5.6, 0.7, 0.7, "#3E2A1A", a=0.58)
            c.ellipse("ground_surface", jx + 2.8, ry + 5.6, 0.7, 0.7, "#3E2A1A", a=0.58)
    # 460+ subtle organic wood-grain fiber flecks (lineless!)
    for i in range(460):
        wx_f = 4 + _pseudo(i, 1.5) * 952
        wy_f = gy + 2 + _pseudo(i, 6.3) * 86
        c.rect("ground_surface", wx_f, wy_f, 7.0 + (i % 4) * 2.2, 1.0, "#E4C6A0" if i % 2 == 0 else "#6E4F34", a=0.24)

    # Sleek modern 3-tier dark-steel cable railing along pond shoreline
    for ry_c in (gy - 14, gy - 10, gy - 6):
        c.rect("near_street", 0, ry_c, PLACE_VB_W, 1.1 if ry_c > gy - 14 else 1.8, "#343A3A")
    for px in range(28, 956, 48):
        c.rect("near_street", px, gy - 14, 1.8, 13, "#343A3A")

    # Two classic green-slat Lincoln Park wooden benches drawn on ground_surface AFTER boardwalk fill!
    for bnx in (176.0, 704.0):
        c.rect("ground_surface", bnx - 22, gy + 1.5, 44, 2.6, "#241926", a=0.28)
        c.rect("ground_surface", bnx - 22, gy - 14.5, 44, 3.0, "#2E5A46", rx=0.6)
        c.rect("ground_surface", bnx - 22, gy - 10.0, 44, 2.8, "#264C3A", rx=0.6)
        c.rect("ground_surface", bnx - 22, gy - 5.5, 44, 2.8, "#214032", rx=0.6)
        c.rect("ground_surface", bnx - 18, gy - 16.5, 2.4, 18.0, "#24282C")
        c.rect("ground_surface", bnx + 15.6, gy - 16.5, 2.4, 18.0, "#24282C")

    # Three vintage Chicago Park District dark-green cast-iron globe lamps w/ conical pools!
    for lx in (342, 628, 824):
        c.poly("ground_surface", [(lx - 4, gy + 2), (lx + 6, gy + 2), (lx + 38, gy + 18), (lx + 22, gy + 20)], grad=lin_grad(lx, gy + 2, lx + 34, gy + 19, "#241926", "#241926", 0.28, 0.04))
        c.rect("near_street", lx - 3.6, gy - 9, 7.2, 11, "#1C3028", rx=1.2)
        c.rect("near_street", lx - 1.9, gy - 58, 3.8, 51, "#223A30")
        c.ellipse("near_street", lx, gy - 62.5, 4.4, 5.2, "#FAF0D4", a=0.90)
        c.ellipse("lit_night", lx, gy - 62.5, 4.6, 5.4, "#FFF4C4", a=0.96)
        c.glow_halo(lx, gy - 62.5, 32, "#FFE08A", "#E8862E", 0.50)
        c.poly("lit_night", [(lx - 6.0, gy - 58), (lx + 6.0, gy - 58), (lx + 46, gy + 36), (lx - 46, gy + 36)], grad=lin_grad(lx, gy - 58, lx, gy + 36, "#FFD882", "#E88A30", 0.22, 0.0))

    # Fiery Midwest Autumn Oaks framing South Pond!
    c.botanical_tree(tx=56, gy=gy + 2, height=156, crown_rx=54, crown_ry=40, deep_col="#7C3422", mid_col="#BC542A", hi_col="#E29434", rim_col="#F6D068", bark_dark="#3E302C", bark_lit="#745E52", seed=5, bounce_glow=True)
    c.botanical_tree(tx=904, gy=gy + 2, height=154, crown_rx=54, crown_ry=40, deep_col="#6E3A1E", mid_col="#B86626", hi_col="#E29E36", rim_col="#F8D872", bark_dark="#3E302C", bark_lit="#745E52", seed=9, bounce_glow=True)

    # Organic fallen golden, burnt-amber & crimson oak leaves scattered across boardwalk!
    for i in range(142):
        col = "#D45C2E" if i % 4 == 0 else ("#E8A638" if i % 4 == 1 else ("#A83E26" if i % 4 == 2 else "#E28430"))
        c.ellipse("ground_surface", 14 + _pseudo(i, 3.7) * 932, gy + 3 + _pseudo(i, 8.5) * 84, 2.4 + (i % 2) * 0.8, 1.0 + (i % 2) * 0.25, col, a=0.82)


def build_lincoln_park() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="us/chicago/lincoln_park",
        name="Lincoln Park",
        subtitle="South Pond · Conservatory · Chicago",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_gold_coast_skyline(c)
    _draw_conservatory_and_honeycomb(c)
    _draw_south_pond_and_boardwalk(c)
    return c.to_scene_dict()
