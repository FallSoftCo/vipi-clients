"""#007 Sydney · Manly Beachfront, Australia — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Australian coastal poster editorial craft
matching #001-#006 v6.2 museum quality:
  - Seamless coral-apricot Pacific sunset glow w/ double diagonal sunset shafts, wispy
    cirrus, layered cumulus banks & soaring coastal gulls
  - North & South Head sandstone cliffs w/ layered sedimentary strata & coastal scrub
  - Icons: Sydney Harbour Bridge (ashlar granite pylons, riveted X-braced steel arch, deck
    lamps, red beacon & reflections), ribbed Sydney Opera House sails (amber foyer glass
    & reflections), green-gold Manly Ferry w/ bow wake, yachts & North Head Lighthouse beam
  - Manly waterfront architecture: Red Boatshed (clapboards, slate shingle courses, cupola,
    lifebuoy, crossed oars, lived-in pendant windows), Surf Shop & Patrol Club (Art Deco
    crest, bunting, porthole, red/yellow patrol flags, cedar rack w/ 4 hand-shaped
    surfboards), Gelato Pavilion (staggered terracotta tiles, shutters, gelato display
    counter, alfresco café table & umbrella), Seafoam Terrace (vertical battens, balcony
    rail, outdoor shower post & agave planters)
  - Authentic whorled tiered Norfolk Island Pines (Araucaria heterophylla) w/ feathery
    horizontal needle fans clear of windows
  - Weathered driftwood timber pier deck (staggered planks, grain, nail heads, wave-tile
    inlay, rope mooring bollards, handrail, lifebuoy & Edison festoons) over shimmering
    harbour water w/ barnacled pilings, bolt plates, sea-foam collars & channel buoys
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _norfolk_pine(c: PlaceSceneCanvas, bx: float, by: float, h: float, seed: int) -> None:
    """Authentic whorled tiered Norfolk Island pine w/ horizontal needle fans."""
    c.ellipse("ground_surface", bx + 6, by + 2, 22, 4.8, "#283E4A", a=0.22)
    c.rect("near_street", bx - 2.6, by - h, 5.2, h, grad=lin_grad(bx - 2.6, by - h, bx + 2.6, by, "#5E483A", "#3A2C24"))
    for i in range(9):
        t = i / 8.0
        ty = by - h * (0.24 + t * 0.76)
        hw = (1.0 - t * 0.72) * 30.0 + ((i * 5 + seed * 3) % 4)
        skew = ((i + seed) % 3 - 1) * 2.2
        bcol = ["#24463E", "#2F5B4D", "#3F7059", "#548668", "#6A9A74"][min(4, i // 2)]
        # Central horizontal whorl arm + scalloped feathery needle tufts
        c.path(
            "near_street",
            f"M{_r(bx)},{_r(ty - 8)}Q{_r(bx + hw * 0.56 + skew)},{_r(ty - 1)},{_r(bx + hw + skew)},{_r(ty + 3.5)}"
            f"Q{_r(bx + hw * 0.72)},{_r(ty + 6.5)},{_r(bx + hw * 0.36)},{_r(ty + 3.2)}"
            f"Q{_r(bx)},{_r(ty + 5.5)},{_r(bx - hw * 0.36)},{_r(ty + 3.2)}"
            f"Q{_r(bx - hw * 0.72)},{_r(ty + 6.5)},{_r(bx - hw + skew)},{_r(ty + 3.5)}"
            f"Q{_r(bx - hw * 0.56 + skew)},{_r(ty - 1)},{_r(bx)},{_r(ty - 8)}Z",
            fill=bcol,
        )
        # Sunlit west needle tips
        c.path(
            "near_street",
            f"M{_r(bx)},{_r(ty - 8)}Q{_r(bx - hw * 0.52 + skew)},{_r(ty - 2)},{_r(bx - hw + skew)},{_r(ty + 3.0)}"
            f"Q{_r(bx - hw * 0.42)},{_r(ty + 1.8)},{_r(bx)},{_r(ty - 2.5)}Z",
            fill=mix(bcol, "#FFE2BC", 0.28),
            a=0.62,
        )
        # Delicate vertical needle-cluster bristles along horizontal arm
        for nx_f in (-0.65, -0.32, 0.32, 0.65):
            nx = bx + hw * nx_f + skew * 0.5
            c.ellipse("near_street", nx, ty - 0.5, 2.8, 1.8, mix(bcol, "#FFE6C4", 0.14 if nx_f < 0 else -0.10), a=0.72)


def _sailboat(c: PlaceSceneCanvas, layer: str, cx: float, wy: float, s: float = 1.0, flip: int = 1) -> None:
    c.poly(layer, [(cx - 12 * s, wy), (cx + 12 * s, wy), (cx + 9 * s, wy + 4 * s), (cx - 9 * s, wy + 4 * s)], "#344454")
    c.rect(layer, cx - 0.5, wy - 24 * s, 1.0, 24 * s, "#425264")
    c.poly(layer, [(cx + 0.5 * flip, wy - 23 * s), (cx + 11 * s * flip, wy - 3 * s), (cx + 0.5 * flip, wy - 3 * s)], "#FAF4EC")
    c.poly(layer, [(cx - 0.5 * flip, wy - 19 * s), (cx - 8 * s * flip, wy - 3 * s), (cx - 0.5 * flip, wy - 3 * s)], "#E4ECEE")
    c.poly(layer, [(cx - 8 * s, wy + 5 * s), (cx + 8 * s, wy + 5 * s), (cx + 4 * s, wy + 16 * s), (cx - 4 * s, wy + 16 * s)], "#F6EEE6", a=0.26)


def _manly_ferry(c: PlaceSceneCanvas, cx: float, wy: float) -> None:
    c.poly("mid_water", [(cx - 28, wy), (cx + 28, wy), (cx + 22, wy + 5.8), (cx - 22, wy + 5.8)], "#2B5B4A")
    c.rect("mid_water", cx - 23, wy - 1.5, 46, 1.8, "#E8B63E")
    c.rect("mid_water", cx - 20, wy - 7.8, 40, 6.2, "#FAF4EC", rx=0.8)
    c.rect("mid_water", cx - 15, wy - 11.8, 30, 4.2, "#FAF4EC", rx=0.8)
    c.rect("mid_water", cx - 1.6, wy - 16.5, 3.2, 4.8, "#E8B63E")
    c.rect("mid_water", cx + 0.6, wy - 19.5, 0.8, 3.6, "#344454")
    for wx in range(int(cx - 16), int(cx + 17), 5):
        c.rect("mid_water", wx, wy - 5.8, 3.0, 2.2, "#384A58")
        c.rect("lit_night", wx, wy - 5.8, 3.0, 2.2, "#FFE29A", a=0.92)
    c.wave_glint("mid_water", cx - 30, wy + 4.5, 26, 1.5, "#F2FAFC", 0.58)
    c.wave_glint("mid_water", cx + 4, wy + 8.0, 38, 1.6, "#DCF6FA", 0.36)
    c.wave_glint("lit_night", cx, wy + 10.0, 36, 2.0, "#FFE0A0", 0.42)


def _lived_in_window(c: PlaceSceneCanvas, wx: float, wy: float, ww: float, wh: float, frame_col: str, pendant: bool = True) -> None:
    c.rect("mid_architecture", wx - 2, wy - 2, ww + 4, wh + 4, frame_col, rx=1.2)
    c.rect("mid_architecture", wx, wy, ww, wh, "#4C5E6C")
    c.poly("mid_architecture", [(wx + 2, wy + wh - 2), (wx + ww * 0.55, wy + 2), (wx + ww * 0.72, wy + 2), (wx + ww * 0.25, wy + wh - 2)], "#B8DCEB", a=0.28)
    c.rect("lit_night", wx, wy, ww, wh, grad=rad_grad(wx + ww * 0.5, wy + wh * 0.5, max(ww, wh) * 0.72, "#FFF4C4", "#E69034", 0.96, 0.80))
    if pendant:
        c.rect("lit_night", wx + ww * 0.5 - 0.5, wy, 1.0, 5.5, "#3A2824", a=0.72)
        c.ellipse("lit_night", wx + ww * 0.5, wy + 6.5, 2.0, 1.4, "#FFFCE2", a=0.96)
    c.poly("lit_night", [(wx + 2, wy + wh - 2), (wx + ww * 0.55, wy + 2), (wx + ww * 0.72, wy + 2), (wx + ww * 0.25, wy + wh - 2)], "#B8DCEB", a=0.18)
    c.rect("mid_architecture", wx + ww * 0.5 - 0.65, wy, 1.3, wh, frame_col)
    c.rect("mid_architecture", wx, wy + wh * 0.5 - 0.65, ww, 1.3, frame_col)
    c.rect("lit_night", wx + ww * 0.5 - 0.65, wy, 1.3, wh, "#4A342C", a=0.78)
    c.rect("lit_night", wx, wy + wh * 0.5 - 0.65, ww, 1.3, "#4A342C", a=0.78)


def _draw_sky_and_harbour_skyline(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 130, grad=lin_grad(0, 56, 0, 186, "#F8B296", "#FFE8C4", 0.0, 0.60))
    c.rect("sky_haze", 0, 128, PLACE_VB_W, 56, grad=lin_grad(0, 128, 0, 184, "#FFF0D4", "#FFF0D4", 0.0, 0.36))
    # Double Pacific coral-apricot sunset shafts fanning over Harbour Bridge & Opera House
    c.poly("sky_haze", [(264, 0), (428, 0), (500, 180), (318, 180)], grad=lin_grad(345, 0, 410, 180, "#FFE6BA", "#FFE6BA", 0.14, 0.0))
    c.poly("sky_haze", [(500, 0), (620, 0), (682, 180), (566, 180)], grad=lin_grad(560, 0, 624, 180, "#FFDAB8", "#FFDAB8", 0.10, 0.0))
    for cx, cy, cw, ch, col, al in [(164, 26, 184, 4.4, "#FFE6D0", 0.32), (402, 42, 134, 3.2, "#FFF2DE", 0.26), (642, 24, 176, 4.2, "#FCDED0", 0.28), (824, 36, 138, 3.6, "#FCD8C6", 0.24)]:
        c.cirrus_streak(cx, cy, cw, ch, col, al)
    c.cumulus_bank(154, 60, 218, 30, "#A698BA", "#D8A2AA", "#FDE4C8", a=0.46, seed=4)
    c.cumulus_bank(786, 56, 228, 32, "#9E90B4", "#CE9AA6", "#FCDEC4", a=0.46, seed=9)
    # Soft billowing secondary mid-sky puff banks for fuller Pacific depth
    c.cumulus_bank(396, 74, 148, 18, "#B4A2C2", "#E6B4B2", "#FFE9CE", a=0.28, seed=12)
    c.cumulus_bank(620, 68, 136, 16, "#AE9DC0", "#E0AEAE", "#FFE4C8", a=0.26, seed=17)
    for gx, gy_b, gs in [(312, 62, 0.92), (336, 50, 0.72), (598, 56, 0.85), (624, 68, 0.68), (470, 44, 0.62), (242, 46, 0.70), (546, 38, 0.56), (710, 48, 0.64)]:
        c.path("sky_haze", f"M{gx - 7 * gs},{gy_b}Q{gx - 3.5 * gs},{gy_b - 4.0 * gs},{gx},{gy_b - 0.5 * gs}Q{gx + 3.5 * gs},{gy_b - 4.0 * gs},{gx + 7 * gs},{gy_b}Q{gx + 3.0 * gs},{gy_b - 1.9 * gs},{gx},{gy_b + 1.1 * gs}Q{gx - 3.0 * gs},{gy_b - 1.9 * gs},{gx - 7 * gs},{gy_b}Z", fill="#48465E", a=0.52)

    # North Head & South Head sedimentary sandstone cliffs w/ layered strata & eucalyptus scrub
    c.path("far_horizon", "M0,178Q140,148,290,174L320,178L0,178Z", fill="#7E8DA2", a=0.72)
    c.path("far_horizon", "M680,178Q786,126,906,134Q944,136,964,148L964,178Z", grad=lin_grad(680, 126, 964, 178, "#9C929A", "#687084"))
    for st_y, st_x, st_w, col in [(146, 766, 68, "#C6B2A6"), (154, 742, 98, "#9A8E90"), (162, 718, 128, "#C2AE9E"), (170, 698, 154, "#8E848A")]:
        c.rect("far_horizon", st_x, st_y, st_w, 2.2, col, a=0.34)
    for ex, ey, er in [(722, 152, 8), (740, 145, 9), (792, 138, 10), (816, 135, 9), (848, 136, 10), (878, 137, 8)]:
        c.ellipse("far_horizon", ex, ey, er, er * 0.58, "#3F5C54", a=0.78)
    # Atmospheric mist veil separating harbour icons from shimmering ocean
    c.rect("far_horizon", 0, 166, PLACE_VB_W, 14, grad=lin_grad(0, 166, 0, 180, "#FFE8C8", "#FFE8C8", 0.0, 0.24))

    # Mid-water Pacific / Tasman Sea ocean plane w/ layered swells & curling crests!
    c.rect("mid_water", 0, 176, PLACE_VB_W, gy - 172, grad=lin_grad(0, 176, 0, gy, "#469BB2", "#1C5D76"))
    for dy, col, al in [(184, "#38849A", 0.34), (198, "#58B2C6", 0.20), (212, "#195268", 0.32)]:
        c.path("mid_water", f"M0,{dy}Q260,{dy - 3},520,{dy + 2}Q760,{dy + 5},960,{dy - 2}L960,{dy + 8}L0,{dy + 8}Z", fill=col, a=al)
    # Tasman Sea whitecaps & golden sunset sun-path shimmer ripples
    for wy, wx, wl, wa in [(184, 342, 42, 0.44), (192, 514, 58, 0.50), (198, 420, 48, 0.42), (206, 610, 52, 0.40), (214, 312, 64, 0.38), (220, 502, 72, 0.46), (188, 260, 38, 0.34), (204, 702, 44, 0.38), (216, 412, 54, 0.36), (196, 682, 34, 0.42), (208, 368, 46, 0.38)]:
        c.wave_glint("mid_water", wx, wy, wl, 1.5, "#DCF6FA", wa)
    for si in range(10):
        c.wave_glint("mid_water", 392 + (si % 3 - 1) * 18, 182 + si * 4.5, 22 + si * 3.5, 1.2, "#FFECC4", 0.30 - si * 0.02)


def _draw_bridge_opera_and_lighthouse(c: PlaceSceneCanvas) -> None:
    wl, bx0, bx1 = 178.0, 254.0, 478.0
    bcx, deck_y = (bx0 + bx1) * 0.5, wl - 18.0
    # Sydney Harbour Bridge pylons w/ ashlar granite courses & west sunset bevels
    for px_p in (bx0, bx1 - 14.0):
        c.rect("mid_landmark", px_p, wl - 48, 14, 48, grad=lin_grad(px_p, wl - 48, px_p + 14, wl, "#C6BCB0", "#76706C"))
        c.rect("mid_landmark", px_p, wl - 48, 2.2, 48, "#F2E2CC", a=0.52)
        c.rect("mid_landmark", px_p - 1.2, wl - 50, 16.4, 3.0, "#DED6CA")
        for r_i in range(5):
            c.rect("mid_landmark", px_p + 1, wl - 32 + r_i * 6.4, 12, 2.0, "#989088", a=0.42)
        c.rect("mid_landmark", px_p + 3.5, wl - 43, 2.8, 10, "#464852")
        c.rect("mid_landmark", px_p + 8.0, wl - 43, 2.8, 10, "#464852")
    arch_top, arch_bot = [], []
    for i in range(19):
        t = i / 18.0
        ax, u = bx0 + 12 + t * (bx1 - bx0 - 24), (t - 0.5) * 2.0
        uy, ly = wl - 62 + u * u * 30.0, wl - 49 + u * u * 31.0
        arch_top.append((ax, uy))
        arch_bot.append((ax, ly))
        if 0 < i < 18 and i % 2 == 0:
            c.rect("mid_landmark", ax - 0.65, ly, 1.3, max(1.0, deck_y - ly), "#465868")
            c.rect("mid_landmark", ax - 0.65, uy, 1.3, ly - uy, "#4C6070")
    c.poly("mid_landmark", arch_top + list(reversed(arch_bot)), "#56687A")
    for i in range(1, 17, 2):
        c.beam("mid_landmark", arch_top[i][0], arch_top[i][1] + 1, arch_top[i + 2][0], arch_bot[i + 2][1] - 1, 0.9, "#344452", a=0.72)
        c.beam("mid_landmark", arch_top[i][0], arch_bot[i][1] - 1, arch_top[i + 2][0], arch_top[i + 2][1] + 1, 0.9, "#344452", a=0.72)
    c.poly("mid_landmark", arch_top + [(x, y + 2.2) for x, y in reversed(arch_top)], "#B4C4D2", a=0.80)
    # Approach viaduct spans flanking Harbour Bridge pylons + deck & trusses
    for vx0 in (bx0 - 30, bx1):
        c.rect("mid_landmark", vx0, deck_y + 4, 30, 14, "#6A7078", a=0.72)
        for ax_v in (vx0 + 8, vx0 + 22):
            c.arch_win("mid_landmark", ax_v - 4.5, deck_y + 7, 9, 11, "#3A4E5E")
    # Diagonal deck truss lacing & gusset rivet dots across Harbour Bridge chord
    for i in range(0, 18, 2):
        ax_d = bx0 + 12 + (i / 18.0) * (bx1 - bx0 - 24)
        c.ellipse("mid_landmark", ax_d, arch_top[i][1] + 2.0, 1.3, 1.3, "#2A3846", a=0.72)
        c.ellipse("mid_landmark", ax_d, arch_bot[i][1] - 1.5, 1.3, 1.3, "#2A3846", a=0.72)
    c.rect("mid_landmark", bx0 - 32, deck_y, bx1 - bx0 + 64, 4.2, "#3E4E5E")
    for li in range(13):
        c.ellipse("lit_night", bx0 - 10 + li * ((bx1 - bx0 + 20) / 12.0), deck_y - 1.2, 1.9, 1.9, "#FFE8A8", a=0.92)
    for sx_n in range(28, 250, 26):
        c.ellipse("lit_night", sx_n, 174 + (sx_n % 3), 1.4, 1.2, "#FFE4A8", a=0.72)
    for sx_n in range(692, 756, 18):
        c.ellipse("lit_night", sx_n, 172 + (sx_n % 3), 1.4, 1.2, "#FFE4A8", a=0.70)
    c.ellipse("mid_landmark", bcx, wl - 64.5, 1.6, 1.6, "#C84238")
    c.glow_halo(bcx, wl - 64.5, 9, "#FF7E6E", "#C84238", 0.68)
    c.rect("mid_water", bx0 + 18, wl + 2, bx1 - bx0 - 36, 16, "#2E4C62", a=0.28)
    for li in range(7):
        c.wave_glint("lit_night", bx0 + 26 + li * 26, wl + 10 + (li % 2) * 5, 10, 1.4, "#FFE0A2", 0.44)

    # Sydney Opera House w/ Bennelong Point stepped podium arches & ribbed ceramic sails
    ox = 514.0
    c.rect("mid_landmark", ox - 12, wl - 10, 148, 10, grad=lin_grad(ox - 12, wl - 10, ox + 136, wl, "#A8A094", "#565456"))
    c.rect("mid_landmark", ox - 12, wl - 10, 148, 2.0, "#DCD4C8", a=0.68)
    for pa in range(0, 136, 16):
        c.rect("mid_landmark", ox - 6 + pa, wl - 6.0, 9.5, 5.5, "#3E424C", rx=0.6, a=0.58)
    for fl in range(8):
        c.ellipse("lit_night", ox - 2 + fl * 17, wl - 6.5, 1.6, 1.4, "#FFE2A2", a=0.84)
    sails = [(ox + 2, 26, 30, True), (ox + 20, 42, 46, True), (ox + 44, 34, 38, True), (ox + 72, 24, 28, True), (ox + 90, 34, 36, False), (ox + 108, 22, 24, False)]
    for sx_s, sw, sh, face_r in sails:
        by = wl - 10
        if face_r:
            c.path("mid_landmark", f"M{_r(sx_s)},{_r(by)}Q{_r(sx_s + sw * 0.14)},{_r(by - sh * 0.72)},{_r(sx_s + sw * 0.88)},{_r(by - sh)}Q{_r(sx_s + sw * 0.56)},{_r(by - sh * 0.35)},{_r(sx_s + sw)},{_r(by)}Z", grad=lin_grad(sx_s, by - sh, sx_s + sw, by, "#FAF4EC", "#C8C6CC"))
            for f1, f2, f3 in [(0.32, 0.82, 0.90), (0.16, 0.62, 0.72), (0.48, 0.86, 0.78)]:
                c.beam("mid_landmark", sx_s + sw * f1, by - 1, sx_s + sw * f2, by - sh * f3, 0.75, "#B4B4BE", a=0.45)
            c.path("mid_landmark", f"M{_r(sx_s + sw * 0.58)},{_r(by)}Q{_r(sx_s + sw * 0.65)},{_r(by - sh * 0.42)},{_r(sx_s + sw * 0.86)},{_r(by - sh * 0.78)}L{_r(sx_s + sw * 0.98)},{_r(by)}Z", fill="#4C4442", a=0.72)
            c.path("lit_night", f"M{_r(sx_s + sw * 0.62)},{_r(by - 1)}Q{_r(sx_s + sw * 0.68)},{_r(by - sh * 0.36)},{_r(sx_s + sw * 0.84)},{_r(by - sh * 0.62)}L{_r(sx_s + sw * 0.94)},{_r(by - 1)}Z", fill="#FFD68A", a=0.82)
        else:
            c.path("mid_landmark", f"M{_r(sx_s + sw)},{_r(by)}Q{_r(sx_s + sw * 0.86)},{_r(by - sh * 0.72)},{_r(sx_s + sw * 0.12)},{_r(by - sh)}Q{_r(sx_s + sw * 0.44)},{_r(by - sh * 0.35)},{_r(sx_s)},{_r(by)}Z", grad=lin_grad(sx_s, by - sh, sx_s + sw, by, "#E6E4E8", "#A8B0BC"))
    for sx_s, sw, sh, _ in sails[:4]:
        c.poly("mid_water", [(sx_s + 2, wl + 2), (sx_s + sw - 2, wl + 2), (sx_s + sw * 0.68, wl + sh * 0.44), (sx_s + sw * 0.25, wl + sh * 0.32)], "#FAF0E2", a=0.26)
        c.wave_glint("mid_water", sx_s + sw * 0.5, wl + 10, sw * 0.9, 1.4, "#FFEEC8", 0.36)
    c.wave_glint("lit_night", ox + 58, wl + 12, 84, 2.0, "#FFE0A4", 0.38)

    _manly_ferry(c, 340, wl + 20)
    for sx_y, sy_y, sc_y, fl_y in [(268, wl + 12, 0.76, 1), (472, wl + 16, 0.72, -1), (718, wl + 14, 0.88, -1)]:
        _sailboat(c, "mid_water", sx_y, sy_y, sc_y, fl_y)

    # North Head Lighthouse w/ masonry bands, gallery rail & sweeping beam
    lhx, lhy = 766.0, 138.0
    c.poly("mid_landmark", [(lhx - 6.5, lhy), (lhx - 4.0, lhy - 32), (lhx + 4.0, lhy - 32), (lhx + 6.5, lhy)], grad=lin_grad(lhx - 6, lhy - 32, lhx + 6, lhy, "#FAF6F0", "#C2C6CE"))
    for ly_b in (lhy - 22, lhy - 10):
        c.rect("mid_landmark", lhx - 5.2, ly_b, 10.4, 4.6, "#C44C42")
    c.rect("mid_landmark", lhx - 6.4, lhy - 33, 12.8, 2.2, "#464A54")
    c.rect("mid_landmark", lhx - 3.6, lhy - 39, 7.2, 6.0, "#FFE2A2")
    c.rect("mid_landmark", lhx - 0.5, lhy - 39, 1.0, 6.0, "#464A54", a=0.72)
    c.poly("mid_landmark", [(lhx - 4.8, lhy - 39), (lhx, lhy - 45), (lhx + 4.8, lhy - 39)], "#C44C42")
    c.poly("lit_night", [(lhx - 4, lhy - 36), (lhx - 168, lhy - 62), (lhx - 156, lhy - 20), (lhx - 4, lhy - 34)], grad=lin_grad(lhx - 4, lhy - 36, lhx - 162, lhy - 42, "#FFF2BA", "#FFF2BA", 0.34, 0.0))
    c.glow_halo(lhx, lhy - 36, 18, "#FFF4C4", "#F2A842", 0.72)


def _draw_manly_wharf_and_pavilions(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Left Red Boatshed (x=-4..104) =====
    c.rect("mid_architecture", -4, gy - 84, 108, 84, grad=lin_grad(-4, gy - 84, 104, gy, "#BC5248", "#803432"))
    for px_w in range(2, 102, 8):
        c.rect("mid_architecture", px_w, gy - 82, 3.6, 82, "#D26B5E" if (px_w // 8) % 2 == 0 else "#6E2B2A", a=0.34)
    c.rect("mid_architecture", -4, gy - 84, 108, 4.5, "#3E1818", a=0.36)
    c.rect("mid_architecture", 96, gy - 80, 6.0, 80, "#FAF2E4", a=0.88)
    c.poly("mid_architecture", [(-8, gy - 84), (50, gy - 114), (110, gy - 84)], grad=lin_grad(-8, gy - 114, 110, gy - 84, "#4C5E6C", "#2A3640"))
    # Staggered weathered slate roof-shingle courses on Red Boatshed
    for sr in range(5):
        sy = gy - 110 + sr * 5.2
        shw = 6 + sr * 10.6
        sx_cur = 50.0 - shw
        k = 0
        while sx_cur < 50.0 + shw - 4:
            sw_s = min(50.0 + shw - sx_cur, 7.5 + (k % 2) * 1.5)
            c.rect("mid_architecture", sx_cur + 0.5, sy, sw_s - 0.8, 3.6, "#6E8292" if (k + sr) % 2 == 0 else "#2E3B46", a=0.50, rx=0.4)
            sx_cur += sw_s
            k += 1
    c.ellipse("mid_architecture", 50, gy - 94, 6.2, 6.2, "#FAF4EC")
    c.ellipse("mid_architecture", 50, gy - 94, 4.2, 4.2, "#384650")
    for lv in (-2, 0, 2):
        c.rect("mid_architecture", 46.5, gy - 94 + lv, 7.0, 0.9, "#FAF4EC", a=0.72)
    c.rect("mid_architecture", 42, gy - 120, 16, 12, "#FAF4EC")
    c.rect("mid_architecture", 45, gy - 116, 10, 5.0, "#46525C")
    c.poly("mid_architecture", [(38, gy - 120), (50, gy - 130), (62, gy - 120)], "#3C7A82")
    c.rect("mid_architecture", 49.4, gy - 136, 1.2, 6.5, "#DFB452")
    # Crossed wooden oars + classic red/white lifebuoy
    c.beam("mid_architecture", 38, gy - 72, 62, gy - 80, 1.8, "#C99864", 0.90)
    c.beam("mid_architecture", 38, gy - 80, 62, gy - 72, 1.8, "#A67646", 0.90)
    c.ellipse("mid_architecture", 47, gy - 52, 5.2, 5.2, "#FAF4EC")
    c.ellipse("mid_architecture", 47, gy - 52, 2.5, 2.5, "#9C3C36")
    c.rect("mid_architecture", 46, gy - 57, 2.0, 2.5, "#C84238")
    c.rect("mid_architecture", 46, gy - 49.5, 2.0, 2.5, "#C84238")
    for wx in (14, 58):
        _lived_in_window(c, wx + 1, gy - 65, 22, 24, "#FAF4EC")
    c.scalloped_awning("mid_architecture", 6, gy - 32, 92, 8.2, 6, "#FAF2E4", "#C84E44")

    # ===== Cream Art Deco Surf Club / Surf Shop (x=104..208) =====
    c.rect("mid_architecture", 104, gy - 72, 104, 72, grad=lin_grad(104, gy - 72, 208, gy, "#F2E6D2", "#C4B49C"))
    # Staggered clapboard wood courses + weather-worn pigment patches across Surf Shop
    for r_c in range(9):
        c.rect("mid_architecture", 104, gy - 70 + r_c * 7.8, 104, 1.0, "#9E8D78", a=0.20)
    for st_i in range(18):
        c.rect("mid_architecture", 108 + ((st_i * 19) % 82), gy - 68 + ((st_i * 13) % 52), 12.0, 3.0, "#FFF6E6" if st_i % 2 == 0 else "#A89882", a=0.28, rx=0.5)
    # Stepped Art Deco parapet medallion!
    c.rect("mid_architecture", 140, gy - 88, 32, 12, "#E8DAC4", rx=1.0)
    c.rect("mid_architecture", 144, gy - 86, 24, 3.0, "#C85A4A")
    for bi in range(8):
        bx_f = 114 + bi * 11.0
        c.poly("mid_architecture", [(bx_f, gy - 68), (bx_f + 9.0, gy - 68), (bx_f + 4.5, gy - 61)], ["#E86C52", "#3A8892", "#F2BE46", "#FAF2E4"][bi % 4], a=0.88)
    c.cornice_dentils("mid_architecture", 102, gy - 78, 108, 7.0, "#3E7E86", "#64A8B0", "#22464E")
    c.rect("mid_architecture", 104, gy - 71, 104, 3.0, "#6E5A48", a=0.28)
    c.ellipse("mid_architecture", 156, gy - 58, 7.5, 7.5, "#FAF4EC")
    c.ellipse("mid_architecture", 156, gy - 58, 5.2, 5.2, "#4B6E7E")
    c.ellipse("lit_night", 156, gy - 58, 5.2, 5.2, grad=rad_grad(156, gy - 58, 6, "#FFF2C0", "#E49238", 0.96, 0.80))
    c.scalloped_awning("mid_architecture", 112, gy - 44, 88, 8.0, 6, "#3A8892", "#FAF4E8")
    c.rect("mid_architecture", 122, gy - 34, 68, 28, "#3B4A54")
    c.rect("lit_night", 125, gy - 32, 62, 24, grad=rad_grad(156, gy - 20, 34, "#FFEEC0", "#E6923A", 0.94, 0.72))
    # Shopfront hanging pendants & surfboard tee rack silhouettes!
    for px_p in (138, 156, 174):
        c.rect("lit_night", px_p - 0.4, gy - 32, 0.8, 5.0, "#3A2C26", a=0.72)
        c.ellipse("lit_night", px_p, gy - 26, 2.2, 1.4, "#FFFCE2", a=0.95)
    c.rect("lit_night", 155, gy - 32, 1.4, 24, "#3A2C26", a=0.72)
    # Cedar outdoor surfboard rack w/ crossbars & 4 hand-shaped colorful surfboards!
    for rx_bar in (106, 184):
        c.rect("near_street", rx_bar, gy - 14, 20, 2.0, "#6E4C34", rx=0.4)
        c.rect("near_street", rx_bar + 1.0, gy - 12, 1.8, 12, "#583C28")
        c.rect("near_street", rx_bar + 17.2, gy - 12, 1.8, 12, "#583C28")
    for bx_s, scol, st_col in [(112, "#E86C52", "#FAF4E8"), (120, "#3A8892", "#F2BE46"), (190, "#FAF2E4", "#C84E44"), (198, "#F2BE46", "#2C6B78")]:
        c.ellipse("near_street", bx_s, gy - 18, 4.0, 18.0, scol)
        c.rect("near_street", bx_s - 0.7, gy - 34, 1.4, 32, st_col, a=0.85)
    # Iconic red-and-yellow Manly Surf Life Saving patrol flag (unobstructed right of pine!)
    c.rect("near_street", 248, gy - 50, 1.8, 50, "#5A4434")
    c.rect("near_street", 249.8, gy - 49, 14, 5.2, "#C83E38")
    c.rect("near_street", 249.8, gy - 43.8, 14, 5.2, "#F2BE34")
    # Night-safe weathered wooden crate w/ lobster-float buoy beside Red Boatshed corner (x=88)
    c.rect("near_street", 80, gy - 11, 16, 11, "#8A6444", rx=0.8)
    c.rect("near_street", 80, gy - 6.0, 16, 1.2, "#5E422A")
    c.ellipse("near_street", 88, gy - 13.5, 3.8, 3.0, "#C84638")
    c.rect("near_street", 84.5, gy - 14.0, 7.0, 1.2, "#FAF0DC", a=0.75)

    # ===== Right Coastal Cottage / Gelato Pavilion (x=764..870) =====
    c.rect("mid_architecture", 764, gy - 78, 106, 78, grad=lin_grad(764, gy - 78, 870, gy, "#F6E8D8", "#CBB6A0"))
    for st_i in range(10):
        c.rect("mid_architecture", 768 + ((st_i * 17) % 82), gy - 72 + ((st_i * 13) % 24), 12.0, 3.0, "#FFF6E6" if st_i % 2 == 0 else "#B8A490", a=0.28, rx=0.5)
    c.rect("mid_architecture", 764, gy - 78, 106, 4.0, "#705644", a=0.28)
    c.poly("mid_architecture", [(758, gy - 78), (817, gy - 108), (876, gy - 78)], grad=lin_grad(758, gy - 108, 876, gy - 78, "#C85A4A", "#863832"))
    # Staggered scalloped terracotta barrel-tile courses on Gelato Pavilion!
    for r_i in range(5):
        ry = gy - 104 + r_i * 5.2
        half_w = 6 + r_i * 10.6
        sx_cur = 817.0 - half_w
        k = 0
        while sx_cur < 817.0 + half_w - 4:
            tw = min(817.0 + half_w - sx_cur, 7.2)
            c.ellipse("mid_architecture", sx_cur + tw * 0.5, ry + 1.8, tw * 0.52, 2.2, "#E4866E" if (k + r_i) % 2 == 0 else "#984034", a=0.68)
            sx_cur += tw
            k += 1
    c.rect("mid_architecture", 844, gy - 108, 10, 18, "#B86048")
    c.rect("mid_architecture", 842, gy - 110, 14, 3.0, "#8E4434")
    c.rect("mid_architecture", 796, gy - 68, 6.5, 18, "#3C7A82")
    c.rect("mid_architecture", 831.5, gy - 68, 6.5, 18, "#3C7A82")
    _lived_in_window(c, 805, gy - 66, 24, 14, "#FAF4EC", pendant=False)
    c.rect("mid_architecture", 803, gy - 51, 28, 4.0, "#6E4A36", rx=0.6)
    for fx_g in range(806, 830, 5):
        c.ellipse("mid_architecture", fx_g, gy - 52.5, 2.8, 2.2, "#46764E")
        c.ellipse("mid_architecture", fx_g + 1, gy - 54.0, 1.8, 1.4, "#E65E52")
    c.scalloped_awning("mid_architecture", 772, gy - 44, 90, 8.0, 6, "#E26C5A", "#FAF4E8")
    c.rect("mid_architecture", 784, gy - 36, 66, 28, "#384652")
    c.rect("lit_night", 787, gy - 34, 60, 24, grad=rad_grad(817, gy - 22, 34, "#FFEEC0", "#E6923A", 0.94, 0.72))
    # Colorful gelato tub display strip & globe pendants inside shopfront
    for gi, gc in enumerate(["#F4A0AE", "#A2E0CE", "#FFE09A", "#B8A2D4", "#F28A58"]):
        c.rect("lit_night", 792 + gi * 10, gy - 16, 8.0, 4.5, gc, rx=0.6, a=0.88)
    for px_p in (802, 832):
        c.ellipse("lit_night", px_p, gy - 27, 2.2, 1.4, "#FFFCE2", a=0.95)
    c.rect("lit_night", 816, gy - 34, 1.4, 24, "#3A2C26", a=0.72)

    # ===== Far-right Seafoam Coastal Terrace House (x=868..964) =====
    for px_p in (118, 192, 774, 858):
        c.rect("mid_architecture", px_p - 4.2, gy - 7.8, 8.4, 7.8, "#C86A4C", rx=1.0)
        for ang_x in (-5, -2, 0, 2, 5):
            c.poly("mid_architecture", [(px_p, gy - 7.5), (px_p + ang_x, gy - 17 + abs(ang_x) * 0.8), (px_p + ang_x * 0.4, gy - 7.5)], "#487E62")
    c.rect("mid_architecture", 868, gy - 68, 96, 68, grad=lin_grad(868, gy - 68, 964, gy, "#D8E6E4", "#98B0B2"))
    for px_t in range(872, 960, 10):
        c.rect("mid_architecture", px_t, gy - 66, 4.0, 66, "#E6F2F0" if (px_t // 10) % 2 == 0 else "#7F989B", a=0.22)
    c.rect("mid_architecture", 876, gy - 20, 82, 2.0, "#2F424A", a=0.82)
    for rx_i in range(880, 958, 7):
        c.rect("mid_architecture", rx_i, gy - 20, 1.2, 18, "#2F424A", a=0.72)
    c.cornice_dentils("mid_architecture", 866, gy - 74, 100, 7.0, "#466E78", "#6C9BA6", "#26424A")
    for wx in (884, 922):
        _lived_in_window(c, wx + 2, gy - 52, 20, 24, "#FAF4EC")
    # Brass outdoor beach shower post on terrace edge
    c.rect("near_street", 874, gy - 36, 1.8, 36, "#C99646")
    c.rect("near_street", 874, gy - 36, 6.0, 1.6, "#C99646")
    c.ellipse("near_street", 880, gy - 34.4, 2.2, 1.0, "#8E6E38")


def _draw_timber_pier_and_beach(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 1. Lower Harbour water & swell contours
    c.rect("ground_surface", 0, gy + 28, PLACE_VB_W, 60, grad=lin_grad(0, gy + 28, 0, 320, "#2F7B90", "#144256"))
    c.rect("ground_surface", 0, gy + 28, PLACE_VB_W, 12, grad=lin_grad(0, gy + 28, 0, gy + 40, "#0D2C3A", "#2F7B90", 0.56, 0.0))
    for i in range(24):
        c.wave_glint("ground_surface", 36 + ((i * 73) % 888), gy + 40 + (i % 5) * 9.5, 36 + (i % 3) * 14, 1.6, "#D8F6FA", 0.44)
    for dy, col, al in [(42, "#195268", 0.34), (62, "#56B2C4", 0.16), (78, "#0F3444", 0.36)]:
        c.path("ground_surface", f"M0,{gy + dy}Q240,{gy + dy - 4},480,{gy + dy + 3}Q720,{gy + dy + 8},960,{gy + dy - 2}L960,{gy + dy + 10}L0,{gy + dy + 10}Z", fill=col, a=al)
    for fx in (238, 368, 498, 628, 742):
        c.wave_glint("lit_night", fx, gy + 54 + (fx % 3) * 5, 34, 2.0, "#FFE09A", 0.48)

    # 2. Barnacled timber pilings, bolt plates, vertical water reflections, bracing & sea-foam curls
    piling_xs = list(range(38, 948, 86))
    for i, px in enumerate(piling_xs):
        if i < len(piling_xs) - 1 and i % 2 == 0:
            nx = piling_xs[i + 1]
            c.beam("ground_surface", px + 6, gy + 32, nx + 6, gy + 58, 3.6, "#4A3628", a=0.72)
            c.beam("ground_surface", px + 6, gy + 58, nx + 6, gy + 32, 3.6, "#5C4432", a=0.64)
            c.ellipse("ground_surface", (px + nx) * 0.5 + 6, gy + 45, 2.2, 2.2, "#32363E")  # iron bolt plate
        c.rect("ground_surface", px, gy + 26, 13, 62, grad=lin_grad(px, gy + 26, px + 13, gy + 88, "#765844", "#36271F"))
        c.rect("ground_surface", px + 0.8, gy + 26, 2.0, 38, "#C2A07A", a=0.34)
        c.rect("ground_surface", px, gy + 64, 13, 24, "#233432", a=0.62)
        for bx_f, by_f in [(2.5, 68), (8.0, 72), (5.0, 62), (9.5, 66)]:
            c.ellipse("ground_surface", px + bx_f, gy + by_f, 1.3, 1.0, "#D4CCB8", a=0.58)
        c.path(
            "ground_surface",
            f"M{_r(px - 8)},{_r(gy + 72)}Q{_r(px + 2)},{_r(gy + 69)},{_r(px + 7)},{_r(gy + 72.5)}Q{_r(px + 14)},{_r(gy + 69)},{_r(px + 21)},{_r(gy + 72)}L{_r(px + 19)},{_r(gy + 74)}Q{_r(px + 7)},{_r(gy + 75.5)},{_r(px - 6)},{_r(gy + 74)}Z",
            fill="#E8FAFC",
            a=0.56,
        )
        c.wave_glint("ground_surface", px + 6.5, gy + 72, 28, 2.0, "#EAFBFF", 0.64)
        c.wave_glint("ground_surface", px + 6.5, gy + 76, 18, 1.4, "#B8E6EE", 0.46)
        c.wave_glint("ground_surface", px + 6.5, gy + 82, 12, 1.2, "#92D2DE", 0.34)

    # Staggered individual weathered driftwood boardwalk planks w/ grain & brass nail pairs!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 29, grad=lin_grad(0, gy, 0, gy + 29, "#C4A480", "#8A6C4E"))
    c.rect("ground_surface", 0, gy + 27.5, PLACE_VB_W, 4.5, "#4A3526")
    for r_i in range(4):
        ry = gy + 1.5 + r_i * 6.2
        sx_p = -14.0 + (r_i * 23) % 36
        k = 0
        while sx_p < PLACE_VB_W + 10:
            pw = 36.0 + ((k * 17 + r_i * 13) % 22)
            pcol = ["#D4B894", "#B2906C", "#C6A47E", "#9C7A5A"][(k + r_i) % 4]
            c.rect("ground_surface", sx_p + 0.8, ry, pw - 1.6, 5.2, pcol, a=0.42, rx=0.4)
            c.rect("ground_surface", sx_p + 6, ry + 2.2, min(14.0, pw - 10), 0.9, "#5E4430", a=0.22)
            c.ellipse("ground_surface", sx_p + 3.2, ry + 1.8, 0.85, 0.7, "#4A3628", a=0.52)
            c.ellipse("ground_surface", sx_p + 3.2, ry + 3.8, 0.85, 0.7, "#4A3628", a=0.52)
            c.ellipse("ground_surface", sx_p + pw - 3.6, ry + 1.8, 0.85, 0.7, "#4A3628", a=0.52)
            c.ellipse("ground_surface", sx_p + pw - 3.6, ry + 3.8, 0.85, 0.7, "#4A3628", a=0.52)
            sx_p += pw
            k += 1
    # Inlaid teal coastal wave-tile border along pier lip
    for tx_w in range(0, 960, 24):
        c.rect("ground_surface", tx_w + 2, gy + 24.5, 16, 2.2, "#3C8894" if (tx_w // 24) % 2 == 0 else "#E8D2A4", a=0.58)
    # Golden Manly sand coves + colorful towels + spinifex grass blades
    c.path("ground_surface", f"M0,{gy}L212,{gy}Q188,{gy + 9},0,{gy + 12}Z", fill="#E8CA94", a=0.72)
    c.path("ground_surface", f"M764,{gy}L960,{gy}L960,{gy + 12}Q784,{gy + 9},764,{gy}Z", fill="#E8CA94", a=0.72)
    c.poly("ground_surface", [(146, gy + 3), (172, gy + 2), (168, gy + 7), (142, gy + 8)], "#E26C5A", a=0.82)
    c.poly("ground_surface", [(824, gy + 2), (848, gy + 3), (844, gy + 8), (820, gy + 7)], "#3A8892", a=0.82)
    for gx_d in (18, 28, 198, 772, 922, 938):
        for ox, gh_d in [(-2.5, 5.2), (0, 7.6), (2.5, 5.8)]:
            c.poly("ground_surface", [(gx_d + ox - 0.9, gy + 2), (gx_d + ox, gy - gh_d + 2), (gx_d + ox + 0.9, gy + 2)], "#5C804E")

    # 4. Continuous handrail, rope-wrapped bollards, festoons, buoys & Norfolk pines
    posts = [238, 368, 498, 628, 742]
    c.rect("near_street", posts[0], gy - 26, posts[-1] - posts[0], 3.4, "#8A6A4E")
    c.rect("near_street", posts[0], gy - 14, posts[-1] - posts[0], 2.2, "#6E523C")
    for bx_r in range(posts[0] + 18, posts[-1], 22):
        c.rect("near_street", bx_r, gy - 24, 2.2, 24, "#6A4E38")
    for i, px in enumerate(posts):
        c.rect("near_street", px - 3.6, gy - 54, 7.2, 56, grad=lin_grad(px - 3.6, gy - 54, px + 3.6, gy, "#7C5E44", "#4A3628"))
        c.rect("near_street", px - 5.2, gy - 57, 10.4, 4.0, "#8E6E52", rx=1.0)
        if i in (0, 2, 4):
            c.rect("ground_surface", px - 5.5, gy + 11, 11, 14, "#5A4434", rx=1.4)
            c.rect("ground_surface", px - 6.8, gy + 10, 13.6, 3.0, "#7E644E", rx=1.0)
            c.rect("ground_surface", px - 6.4, gy + 16, 12.8, 2.4, "#D6B882", rx=0.8)
            c.rect("ground_surface", px - 6.4, gy + 19, 12.8, 2.2, "#B89A68", rx=0.8)
        if i < len(posts) - 1:
            nx = posts[i + 1]
            c.path("near_street", f"M{_r(px)},{_r(gy - 51)}Q{_r((px + nx) * 0.5)},{_r(gy - 22)},{_r(nx)},{_r(gy - 51)}L{_r(nx)},{_r(gy - 49.4)}Q{_r((px + nx) * 0.5)},{_r(gy - 20.4)},{_r(px)},{_r(gy - 49.4)}Z", fill="#2E2624", a=0.82)
            for bi in range(1, 5):
                t = bi / 5.0
                fx_b, fy_b = px + (nx - px) * t, gy - 49 + 14.5 * (4.0 * t * (1.0 - t))
                c.ellipse("near_street", fx_b, fy_b, 2.4, 2.8, "#FAF2D6")
                c.glow_halo(fx_b, fy_b, 12, "#FFE6A4", "#E88E38", 0.56)
                c.ellipse("lit_night", fx_b, fy_b, 2.4, 2.8, "#FFF8D8", a=0.98)
    for sx_l, sy_l in [(108, gy - 48), (202, gy - 48), (768, gy - 48), (864, gy - 48)]:
        c.ellipse("mid_architecture", sx_l, sy_l, 2.2, 2.6, "#FAF2D6")
        c.glow_halo(sx_l, sy_l, 11, "#FFE6A4", "#E88E38", 0.54)
        c.ellipse("lit_night", sx_l, sy_l, 2.2, 2.6, "#FFF8D8", a=0.96)
    c.ellipse("near_street", 498, gy - 18, 4.6, 4.6, "#FAF4EC")
    c.ellipse("near_street", 498, gy - 18, 2.2, 2.2, "#46687A")
    c.rect("near_street", 497, gy - 22.4, 2.0, 2.0, "#C84238")
    c.rect("near_street", 497, gy - 15.6, 2.0, 2.0, "#C84238")
    for bu_x, bu_col, gl_col in [(178, "#C8463E", "#FF8E7A"), (790, "#3A8862", "#88E8A8")]:
        c.poly("ground_surface", [(bu_x - 5, gy + 72), (bu_x - 2, gy + 58), (bu_x + 2, gy + 58), (bu_x + 5, gy + 72)], bu_col)
        c.wave_glint("ground_surface", bu_x, gy + 73, 18, 1.4, "#E8FAFC", 0.58)
        c.glow_halo(bu_x, gy + 56, 8, gl_col, bu_col, 0.62)
        c.wave_glint("lit_night", bu_x, gy + 78, 14, 1.6, gl_col, 0.42)
    # Alfresco coastal café table + chairs w/ cups cleanly seated ON boardwalk (zero window glow bleed!)
    for tx_c, cup_col in [(156.0, "#C84E44"), (818.0, "#3A8892")]:
        c.ellipse("ground_surface", tx_c, gy + 10.5, 16, 3.0, "#3E2E22", a=0.28)
        c.rect("ground_surface", tx_c - 1.2, gy - 3, 2.4, 13, "#4E3828")
        c.ellipse("ground_surface", tx_c, gy - 3.5, 10.5, 2.8, "#F2E4CE")
        c.rect("ground_surface", tx_c - 4.2, gy - 6.6, 2.6, 2.6, cup_col, rx=0.4)
        c.ellipse("ground_surface", tx_c + 3.2, gy - 5.4, 2.2, 1.2, "#FAF4EC")
        c.ellipse("ground_surface", tx_c + 3.2, gy - 6.3, 1.5, 1.0, "#F4A0AE")
        for dx_c in (-12.5, 12.5):
            c.rect("ground_surface", tx_c + dx_c - 3.2, gy + 2.0, 6.4, 1.8, "#8A5E3E")
            c.rect("ground_surface", tx_c + dx_c - 2.6, gy + 2.0, 1.2, 8.0, "#4E3428")
            c.rect("ground_surface", tx_c + dx_c + 1.4, gy + 2.0, 1.2, 8.0, "#4E3428")
    # Crisp coral striped alfresco umbrella w/ grounded base stand & cast shadow beside Gelato Pavilion
    ux = 860.0
    c.ellipse("ground_surface", ux + 4, gy + 9.2, 12, 2.8, "#3E2E22", a=0.24)
    c.ellipse("ground_surface", ux, gy + 8.6, 5.2, 1.6, "#4A423C")
    c.rect("ground_surface", ux - 0.9, gy - 26, 1.8, 34, "#5A4434")
    c.poly("ground_surface", [(ux - 18, gy - 22), (ux, gy - 30), (ux + 18, gy - 22)], "#E26C5A")
    c.poly("ground_surface", [(ux - 18, gy - 22), (ux, gy - 30), (ux - 6, gy - 22)], "#FAF2E4", a=0.88)
    c.poly("ground_surface", [(ux + 6, gy - 22), (ux, gy - 30), (ux + 18, gy - 22)], "#FAF2E4", a=0.88)
    # Soft coiled hemp mooring lines draped between bollards & classic Steyne globe lamps!
    for b_i in (0, 2):
        bx_m0, bx_m1 = posts[b_i], posts[b_i + 2]
        c.cable_quad("ground_surface", bx_m0 + 4, gy + 18, (bx_m0 + bx_m1) * 0.5, gy + 24, bx_m1 - 4, gy + 18, 1.2, "#C8A874", steps=14, a=0.72)
    for lx_s in (238, 742):
        c.rect("near_street", lx_s - 1.6, gy - 72, 3.2, 18, "#283E46")
        c.ellipse("near_street", lx_s, gy - 74, 4.2, 4.2, "#FFF6D8")
        c.glow_halo(lx_s, gy - 74, 24, "#FFE8A4", "#E89238", 0.72)
        c.ellipse("lit_night", lx_s, gy - 74, 3.6, 3.6, "#FFFCE6", a=0.98)
    for nx_p, nh_p, ns in [(214, 122, 2), (760, 118, 5), (6, 132, 7), (954, 126, 3)]:
        _norfolk_pine(c, nx_p, gy + 2, nh_p, ns)
    # Subtle evening harbour stars peeking over Tasman sunset horizon
    for st_x, st_y in [(120, 22), (290, 16), (440, 26), (590, 18), (740, 24), (880, 14), (208, 34), (368, 28), (520, 12), (672, 30)]:
        c.ellipse("lit_night", st_x, st_y, 1.2, 1.2, "#FFF8E4", a=0.72)
    for fx in posts:
        c.ellipse("lit_night", fx, gy + 18, 46, 9.0, grad=rad_grad(fx, gy + 18, 46, "#FFDC94", "#E88E38", 0.24, 0.0))


def build_manly() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="au/sydney/manly/beachfront",
        name="Manly Beachfront",
        subtitle="Sydney Harbour · Harbour Bridge, Opera House, Ferry, Lighthouse & Timber Pier",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_harbour_skyline(c)
    _draw_bridge_opera_and_lighthouse(c)
    _draw_manly_wharf_and_pavilions(c)
    _draw_timber_pier_and_beach(c)
    return c.to_scene_dict()
