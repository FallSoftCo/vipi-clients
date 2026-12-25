"""#007 Sydney · Manly Beachfront, Australia — v6.1 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Australian coastal poster editorial craft:
  - Soft seamless coral-apricot Pacific sunset glow (zero clipped oval edges!), wispy cirrus,
    layered cumulus banks & soaring sea gulls
  - Far Harbour panorama across sparkling Pacific water:
    * SYDNEY HARBOUR BRIDGE (stepped Art-Deco granite pylons, X-braced parabolic steel arch,
      deck trusses, vertical suspenders, Sydney Ferry gliding beneath & Blue-Hour necklace!)
    * SYDNEY OPERA HOUSE (ribbed ceramic sail shells, sunlit cream vs cool slate, amber glass!)
    * North Head coastal sandstone bluff w/ eucalyptus tufts + white LIGHTHOUSE & twilight beam!
  - Manly Corso headland architecture: weathered red boatshed w/ clapboard siding & cupola,
    surf club / shop w/ striped awning, leaning surfboards, lifeguard float buoy, coastal
    cottage & seafoam terrace w/ shutters, balustrades, rooftop vents & glowing `grad=` windows!
  - Organic ground plane (ZERO uniform brick grid!): weathered driftwood timber pier boardwalk
    OVER shimmering turquoise harbour water, with VISIBLE barnacled timber pilings, diagonal
    cross-bracing, tide-line algae, sea-foam collars, continuous handrail & catenary festoons!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _norfolk_pine(c: PlaceSceneCanvas, bx: float, by: float, h: float, seed: int) -> None:
    """Iconic Manly Beachfront tiered asymmetrical Norfolk Island coastal pine."""
    c.ellipse("ground_surface", bx + 6, by + 2, 20, 4.5, "#283E4A", a=0.20)
    c.rect("near_street", bx - 2.6, by - h, 5.2, h, grad=lin_grad(bx - 2.6, by - h, bx + 2.6, by, "#5E483A", "#3A2C24"))
    tiers = 8
    for i in range(tiers):
        t = i / (tiers - 1)
        ty = by - h * (0.28 + t * 0.72)
        hw = (1.0 - t * 0.72) * 28.0 + ((i * 5 + seed * 3) % 4)
        skew = ((i + seed) % 3 - 1) * 2.4
        bcol = ["#2B4F46", "#376252", "#477860", "#5C8E6C"][min(3, i // 2)]
        c.path(
            "near_street",
            f"M{_r(bx)},{_r(ty - 10)}Q{_r(bx + hw * 0.52 + skew)},{_r(ty - 2)},{_r(bx + hw + skew)},{_r(ty + 4)}"
            f"Q{_r(bx + hw * 0.45)},{_r(ty + 7)},{_r(bx)},{_r(ty + 3)}"
            f"Q{_r(bx - hw * 0.45)},{_r(ty + 7)},{_r(bx - hw + skew)},{_r(ty + 4)}"
            f"Q{_r(bx - hw * 0.52 + skew)},{_r(ty - 2)},{_r(bx)},{_r(ty - 10)}Z",
            fill=bcol,
        )
        c.path(
            "near_street",
            f"M{_r(bx)},{_r(ty - 10)}Q{_r(bx - hw * 0.5 + skew)},{_r(ty - 3)},{_r(bx - hw + skew)},{_r(ty + 3.5)}"
            f"Q{_r(bx - hw * 0.4)},{_r(ty + 2.5)},{_r(bx)},{_r(ty - 3)}Z",
            fill=mix(bcol, "#FFE2BC", 0.24),
            a=0.58,
        )


def _sailboat(c: PlaceSceneCanvas, layer: str, cx: float, wy: float, s: float = 1.0, flip: int = 1) -> None:
    """Delicate harbor yacht with crisp white jib & mainsail + water reflection."""
    c.poly(layer, [(cx - 12 * s, wy), (cx + 12 * s, wy), (cx + 9 * s, wy + 4 * s), (cx - 9 * s, wy + 4 * s)], "#344454")
    c.rect(layer, cx - 0.5, wy - 24 * s, 1.0, 24 * s, "#425264")
    c.poly(layer, [(cx + 0.5 * flip, wy - 23 * s), (cx + 11 * s * flip, wy - 3 * s), (cx + 0.5 * flip, wy - 3 * s)], "#FAF4EC")
    c.poly(layer, [(cx - 0.5 * flip, wy - 19 * s), (cx - 8 * s * flip, wy - 3 * s), (cx - 0.5 * flip, wy - 3 * s)], "#E4ECEE")
    c.poly(layer, [(cx - 8 * s, wy + 5 * s), (cx + 8 * s, wy + 5 * s), (cx + 4 * s, wy + 16 * s), (cx - 4 * s, wy + 16 * s)], "#F6EEE6", a=0.26)


def _manly_ferry(c: PlaceSceneCanvas, cx: float, wy: float) -> None:
    """Iconic green-and-gold Sydney Manly Ferry gliding gracefully beneath the Harbour Bridge."""
    c.poly("mid_water", [(cx - 26, wy), (cx + 26, wy), (cx + 21, wy + 5.5), (cx - 21, wy + 5.5)], "#2B5B4A")
    c.rect("mid_water", cx - 22, wy - 1.5, 44, 1.8, "#E8B63E")
    c.rect("mid_water", cx - 19, wy - 7.5, 38, 6.0, "#FAF4EC", rx=0.8)
    c.rect("mid_water", cx - 14, wy - 11.5, 28, 4.2, "#FAF4EC", rx=0.8)
    c.rect("mid_water", cx - 1.5, wy - 16.0, 3.0, 4.5, "#E8B63E")
    for wx in range(int(cx - 15), int(cx + 16), 5):
        c.rect("mid_water", wx, wy - 5.6, 3.0, 2.2, "#384A58")
        c.rect("lit_night", wx, wy - 5.6, 3.0, 2.2, "#FFE29A", a=0.92)
    c.wave_glint("mid_water", cx - 28, wy + 4.5, 22, 1.4, "#F2FAFC", 0.52)


def _draw_sky_and_harbour_skyline(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Seamless vertical warm sunset wash (zero sharp oval arc!)
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 130, grad=lin_grad(0, 56, 0, 186, "#F8B296", "#FFE8C4", 0.0, 0.58))
    c.rect("sky_haze", 0, 128, PLACE_VB_W, 56, grad=lin_grad(0, 128, 0, 184, "#FFF0D4", "#FFF0D4", 0.0, 0.34))
    c.cirrus_streak(164, 26, 184, 4.4, "#FFE6D0", 0.30)
    c.cirrus_streak(642, 24, 176, 4.2, "#FCDED0", 0.26)
    c.cirrus_streak(402, 42, 128, 3.0, "#FFF2DE", 0.24)
    c.cumulus_bank(154, 60, 214, 26, "#A698BA", "#D8A2AA", "#FDE4C8", a=0.44, seed=4)
    c.cumulus_bank(786, 56, 224, 28, "#9E90B4", "#CE9AA6", "#FCDEC4", a=0.44, seed=9)
    for gx, gy_b, gs in [(312, 62, 0.92), (336, 50, 0.72), (598, 56, 0.85), (624, 68, 0.68), (470, 44, 0.62)]:
        c.path(
            "sky_haze",
            f"M{gx - 7 * gs},{gy_b}Q{gx - 3.5 * gs},{gy_b - 4.0 * gs},{gx},{gy_b - 0.5 * gs}"
            f"Q{gx + 3.5 * gs},{gy_b - 4.0 * gs},{gx + 7 * gs},{gy_b}"
            f"Q{gx + 3.0 * gs},{gy_b - 1.9 * gs},{gx},{gy_b + 1.1 * gs}"
            f"Q{gx - 3.0 * gs},{gy_b - 1.9 * gs},{gx - 7 * gs},{gy_b}Z",
            fill="#48465E",
            a=0.52,
        )

    # Distant Pacific horizon bluffs (North Head & South Head sandstone cliffs w/ strata & scrub!)
    c.path("far_horizon", "M0,178Q140,148,290,174L320,178L0,178Z", fill="#7E8DA2", a=0.72)
    c.path("far_horizon", "M680,178Q786,126,906,134Q944,136,964,148L964,178Z", grad=lin_grad(680, 126, 964, 178, "#9C929A", "#687084"))
    for st_y, st_x, st_w in [(152, 748, 86), (160, 722, 118), (168, 704, 144)]:
        c.rect("far_horizon", st_x, st_y, st_w, 2.2, "#B8A69E", a=0.28)
    for ex, ey, er in [(722, 152, 8), (740, 145, 9), (792, 138, 10), (816, 135, 9), (848, 136, 10)]:
        c.ellipse("far_horizon", ex, ey, er, er * 0.58, "#3F5C54", a=0.76)

    # Mid-water Pacific / Sydney Harbour ocean plane stretching horizon -> pier!
    c.rect("mid_water", 0, 176, PLACE_VB_W, gy - 172, grad=lin_grad(0, 176, 0, gy, "#4698AE", "#1E5F78"))
    for wy, wx, wl, wa in [
        (184, 342, 42, 0.44), (192, 514, 58, 0.50), (198, 420, 48, 0.42),
        (206, 610, 52, 0.40), (214, 312, 64, 0.38), (220, 502, 72, 0.46),
        (188, 260, 38, 0.34), (204, 702, 44, 0.38), (216, 412, 54, 0.36),
    ]:
        c.wave_glint("mid_water", wx, wy, wl, 1.5, "#DCF6FA", wa)


def _draw_bridge_opera_and_lighthouse(c: PlaceSceneCanvas) -> None:
    """Iconic Sydney Harbour Bridge, Opera House sails & North Head Lighthouse!"""
    wl = 178.0
    # ===== SYDNEY HARBOUR BRIDGE (left-center horizon x=254..478!) =====
    bx0, bx1 = 254.0, 478.0
    bcx = (bx0 + bx1) * 0.5
    deck_y = wl - 18.0
    for px_p in (bx0, bx1 - 14.0):
        c.rect("mid_landmark", px_p, wl - 48, 14, 48, grad=lin_grad(px_p, wl - 48, px_p + 14, wl, "#C2B8AA", "#78726E"))
        c.rect("mid_landmark", px_p - 1.2, wl - 50, 16.4, 3.0, "#D6CEC2")
        for r_i in range(4):
            c.rect("mid_landmark", px_p + 1, wl - 30 + r_i * 7, 12, 2.2, "#989088", a=0.45)
        c.rect("mid_landmark", px_p + 3.5, wl - 43, 2.8, 10, "#464852")
        c.rect("mid_landmark", px_p + 8.0, wl - 43, 2.8, 10, "#464852")
    arch_pts_top = []
    arch_pts_bot = []
    for i in range(19):
        t = i / 18.0
        ax = bx0 + 12 + t * (bx1 - bx0 - 24)
        u = (t - 0.5) * 2.0
        upper_y = wl - 62 + u * u * 30.0
        lower_y = wl - 49 + u * u * 31.0
        arch_pts_top.append((ax, upper_y))
        arch_pts_bot.append((ax, lower_y))
        if 0 < i < 18 and i % 2 == 0:
            c.rect("mid_landmark", ax - 0.65, lower_y, 1.3, max(1.0, deck_y - lower_y), "#465868")
            c.rect("mid_landmark", ax - 0.65, upper_y, 1.3, lower_y - upper_y, "#4C6070")
    c.poly("mid_landmark", arch_pts_top + list(reversed(arch_pts_bot)), "#56687A")
    # Crisp structural X-truss diagonal lacing inside arch bay
    for i in range(1, 17, 2):
        x0, uy0 = arch_pts_top[i]
        _, ly0 = arch_pts_bot[i]
        x1, uy1 = arch_pts_top[i + 2]
        _, ly1 = arch_pts_bot[i + 2]
        c.beam("mid_landmark", x0, uy0 + 1, x1, ly1 - 1, 0.9, "#344452", a=0.72)
        c.beam("mid_landmark", x0, ly0 - 1, x1, uy1 + 1, 0.9, "#344452", a=0.72)
    top_rim = [(x, y) for x, y in arch_pts_top] + [(x, y + 2.2) for x, y in reversed(arch_pts_top)]
    c.poly("mid_landmark", top_rim, "#A8B8C6", a=0.76)
    c.rect("mid_landmark", bx0 - 18, deck_y, bx1 - bx0 + 36, 4.2, "#3E4E5E")
    for li in range(11):
        lx = bx0 + 4 + li * ((bx1 - bx0 - 8) / 10.0)
        c.ellipse("lit_night", lx, deck_y - 1.2, 1.9, 1.9, "#FFE8A8", a=0.92)
    # Subtle distant North Shore skyline twinkling glow along far left/right bluff bases
    for sx_n in range(28, 250, 26):
        c.ellipse("lit_night", sx_n, 174 + (sx_n % 3), 1.4, 1.2, "#FFE4A8", a=0.72)
    for sx_n in range(692, 756, 18):
        c.ellipse("lit_night", sx_n, 172 + (sx_n % 3), 1.4, 1.2, "#FFE4A8", a=0.70)
    # Red aviation warning beacon atop Harbour Bridge arch crest
    c.ellipse("mid_landmark", bcx, wl - 64.5, 1.6, 1.6, "#C84238")
    c.glow_halo(bcx, wl - 64.5, 9, "#FF7E6E", "#C84238", 0.68)
    c.rect("mid_water", bx0 + 18, wl + 2, bx1 - bx0 - 36, 16, "#2E4C62", a=0.28)
    for li in range(7):
        lx = bx0 + 26 + li * 26
        c.wave_glint("lit_night", lx, wl + 10 + (li % 2) * 5, 10, 1.4, "#FFE0A2", 0.44)

    # ===== SYDNEY OPERA HOUSE (iconic sculpted ceramic shells x=508..658!) =====
    ox = 514.0
    c.rect("mid_landmark", ox - 12, wl - 10, 148, 10, grad=lin_grad(ox - 12, wl - 10, ox + 136, wl, "#9E968A", "#565456"))
    # Forecourt terraced lighting specks
    for fl in range(7):
        c.ellipse("lit_night", ox + fl * 18, wl - 6.5, 1.6, 1.4, "#FFE2A2", a=0.82)
    sails = [
        (ox + 2, 26, 30, True), (ox + 20, 42, 46, True), (ox + 44, 34, 38, True),
        (ox + 72, 24, 28, True), (ox + 90, 34, 36, False), (ox + 108, 22, 24, False),
    ]
    for sx_s, sw, sh, face_r in sails:
        base_y = wl - 10
        if face_r:
            c.path(
                "mid_landmark",
                f"M{_r(sx_s)},{_r(base_y)}Q{_r(sx_s + sw * 0.14)},{_r(base_y - sh * 0.72)},{_r(sx_s + sw * 0.88)},{_r(base_y - sh)}"
                f"Q{_r(sx_s + sw * 0.56)},{_r(base_y - sh * 0.35)},{_r(sx_s + sw)},{_r(base_y)}Z",
                grad=lin_grad(sx_s, base_y - sh, sx_s + sw, base_y, "#FAF4EC", "#C8C6CC"),
            )
            # Subtle ribbed ceramic chevron seams highlighting the shell geometry!
            c.beam("mid_landmark", sx_s + sw * 0.32, base_y - 1, sx_s + sw * 0.82, base_y - sh * 0.90, 0.8, "#B4B4BE", a=0.45)
            c.beam("mid_landmark", sx_s + sw * 0.16, base_y - 1, sx_s + sw * 0.62, base_y - sh * 0.72, 0.7, "#C8C8D2", a=0.40)
            c.path(
                "mid_landmark",
                f"M{_r(sx_s + sw * 0.58)},{_r(base_y)}Q{_r(sx_s + sw * 0.65)},{_r(base_y - sh * 0.42)},{_r(sx_s + sw * 0.86)},{_r(base_y - sh * 0.78)}"
                f"L{_r(sx_s + sw * 0.98)},{_r(base_y)}Z",
                fill="#4C4442",
                a=0.72,
            )
            c.path(
                "lit_night",
                f"M{_r(sx_s + sw * 0.62)},{_r(base_y - 1)}Q{_r(sx_s + sw * 0.68)},{_r(base_y - sh * 0.36)},{_r(sx_s + sw * 0.84)},{_r(base_y - sh * 0.62)}"
                f"L{_r(sx_s + sw * 0.94)},{_r(base_y - 1)}Z",
                fill="#FFD68A",
                a=0.80,
            )
        else:
            c.path(
                "mid_landmark",
                f"M{_r(sx_s + sw)},{_r(base_y)}Q{_r(sx_s + sw * 0.86)},{_r(base_y - sh * 0.72)},{_r(sx_s + sw * 0.12)},{_r(base_y - sh)}"
                f"Q{_r(sx_s + sw * 0.44)},{_r(base_y - sh * 0.35)},{_r(sx_s)},{_r(base_y)}Z",
                grad=lin_grad(sx_s, base_y - sh, sx_s + sw, base_y, "#E6E4E8", "#A8B0BC"),
            )
    for sx_s, sw, sh, _ in sails[:4]:
        c.poly("mid_water", [(sx_s + 2, wl + 2), (sx_s + sw - 2, wl + 2), (sx_s + sw * 0.68, wl + sh * 0.44), (sx_s + sw * 0.25, wl + sh * 0.32)], "#FAF0E2", a=0.26)
        c.wave_glint("mid_water", sx_s + sw * 0.5, wl + 10, sw * 0.9, 1.4, "#FFEEC8", 0.36)
    c.wave_glint("lit_night", ox + 58, wl + 12, 84, 2.0, "#FFE0A4", 0.38)

    # ===== Sydney Manly Ferry + Harbor Sailboats =====
    _manly_ferry(c, 340, wl + 20)
    _sailboat(c, "mid_water", 268, wl + 12, 0.76, 1)
    _sailboat(c, "mid_water", 472, wl + 16, 0.72, -1)
    _sailboat(c, "mid_water", 718, wl + 14, 0.88, -1)

    # ===== White Coastal Lighthouse on Headland Bluff (x=766!) =====
    lhx, lhy = 766.0, 138.0
    c.poly("mid_landmark", [(lhx - 6.5, lhy), (lhx - 4.0, lhy - 32), (lhx + 4.0, lhy - 32), (lhx + 6.5, lhy)], grad=lin_grad(lhx - 6, lhy - 32, lhx + 6, lhy, "#FAF6F0", "#C2C6CE"))
    c.rect("mid_landmark", lhx - 5.2, lhy - 22, 10.4, 5.0, "#C44C42")
    c.rect("mid_landmark", lhx - 5.6, lhy - 33, 11.2, 2.2, "#464A54")
    c.rect("mid_landmark", lhx - 3.6, lhy - 39, 7.2, 6.0, "#FFE2A2")
    c.poly("mid_landmark", [(lhx - 4.6, lhy - 39), (lhx, lhy - 45), (lhx + 4.6, lhy - 39)], "#C44C42")
    c.poly("lit_night", [(lhx - 4, lhy - 36), (lhx - 168, lhy - 62), (lhx - 156, lhy - 20), (lhx - 4, lhy - 34)], grad=lin_grad(lhx - 4, lhy - 36, lhx - 162, lhy - 42, "#FFF2BA", "#FFF2BA", 0.34, 0.0))
    c.glow_halo(lhx, lhy - 36, 18, "#FFF4C4", "#F2A842", 0.72)


def _draw_manly_wharf_and_pavilions(c: PlaceSceneCanvas) -> None:
    """Richly detailed red boatshed, surf club shop, coastal cottage & seafoam beach terrace."""
    gy = c.ground_y
    # ===== Left Red Boatshed (x=-4..104) =====
    c.rect("mid_architecture", -4, gy - 84, 108, 84, grad=lin_grad(-4, gy - 84, 104, gy, "#BC5248", "#803432"))
    for px_w in range(2, 102, 8):
        c.rect("mid_architecture", px_w, gy - 82, 3.6, 82, "#D26B5E" if (px_w // 8) % 2 == 0 else "#6E2B2A", a=0.34)
    # Cast eaves shadow + slate gable roof w/ shingle courses + louvered cupola & brass weathervane
    c.rect("mid_architecture", -4, gy - 84, 108, 4.5, "#3E1818", a=0.36)
    c.rect("mid_architecture", 96, gy - 80, 6.0, 80, "#FAF2E4", a=0.88)  # white corner pilaster trim
    c.poly("mid_architecture", [(-8, gy - 84), (50, gy - 114), (110, gy - 84)], grad=lin_grad(-8, gy - 114, 110, gy - 84, "#4C5E6C", "#2A3640"))
    for sr in range(4):
        sy = gy - 108 + sr * 6.0
        shw = 10 + sr * 12.2
        c.rect("mid_architecture", 50 - shw, sy, shw * 2, 1.2, "#6E8292" if sr % 2 == 0 else "#222C34", a=0.45)
    # Circular louvered gable attic vent
    c.ellipse("mid_architecture", 50, gy - 94, 6.2, 6.2, "#FAF4EC")
    c.ellipse("mid_architecture", 50, gy - 94, 4.2, 4.2, "#384650")
    for lv in (-2, 0, 2):
        c.rect("mid_architecture", 46.5, gy - 94 + lv, 7.0, 0.9, "#FAF4EC", a=0.72)
    c.rect("mid_architecture", 42, gy - 120, 16, 12, "#FAF4EC")
    c.rect("mid_architecture", 45, gy - 116, 10, 5.0, "#46525C")
    c.poly("mid_architecture", [(38, gy - 120), (50, gy - 130), (62, gy - 120)], "#3C7A82")
    c.rect("mid_architecture", 49.4, gy - 136, 1.2, 6.5, "#DFB452")
    # Classic red-and-white lifebuoy ring hung beside window
    c.ellipse("mid_architecture", 47, gy - 52, 5.2, 5.2, "#FAF4EC")
    c.ellipse("mid_architecture", 47, gy - 52, 2.5, 2.5, "#9C3C36")
    c.rect("mid_architecture", 46, gy - 57, 2.0, 2.5, "#C84238")
    c.rect("mid_architecture", 46, gy - 49.5, 2.0, 2.5, "#C84238")
    # Multi-pane mullioned windows w/ real `grad=` amber glow + interior pendant silhouettes!
    for wx in (14, 58):
        c.rect("mid_architecture", wx - 2, gy - 68, 28, 30, "#FAF4EC", rx=1.4)
        c.rect("mid_architecture", wx + 1, gy - 65, 22, 24, "#5C6874")
        c.rect("lit_night", wx + 1, gy - 65, 22, 24, grad=rad_grad(wx + 12, gy - 53, 18, "#FFF4C4", "#E69034", 0.96, 0.80))
        c.rect("mid_architecture", wx + 11.4, gy - 65, 1.4, 24, "#FAF4EC")
        c.rect("mid_architecture", wx + 1, gy - 53.6, 22, 1.4, "#FAF4EC")
        c.rect("lit_night", wx + 11.4, gy - 65, 1.4, 24, "#4A342C", a=0.76)
        c.rect("lit_night", wx + 1, gy - 53.6, 22, 1.4, "#4A342C", a=0.76)
    c.scalloped_awning("mid_architecture", 6, gy - 32, 92, 8.2, 6, "#FAF2E4", "#C84E44")

    # Cream surf shop facade + subtle coastal stucco tonal wash + colorful pennant bunting!
    c.rect("mid_architecture", 104, gy - 72, 104, 72, grad=lin_grad(104, gy - 72, 208, gy, "#F2E6D2", "#C4B49C"))
    for st_i in range(10):
        c.rect("mid_architecture", 108 + ((st_i * 19) % 82), gy - 68 + ((st_i * 13) % 24), 12.0, 3.0, "#FFF6E6" if st_i % 2 == 0 else "#A89882", a=0.28, rx=0.5)
    for bi in range(8):
        bx_f = 114 + bi * 11.0
        bcol = ["#E86C52", "#3A8892", "#F2BE46", "#FAF2E4"][bi % 4]
        c.poly("mid_architecture", [(bx_f, gy - 68), (bx_f + 9.0, gy - 68), (bx_f + 4.5, gy - 61)], bcol, a=0.88)
    c.cornice_dentils("mid_architecture", 102, gy - 78, 108, 7.0, "#3E7E86", "#64A8B0", "#22464E")
    c.rect("mid_architecture", 104, gy - 71, 104, 3.0, "#6E5A48", a=0.28)
    # Upstairs round porthole + striped awning + glowing shopfront interior!
    c.ellipse("mid_architecture", 156, gy - 58, 7.5, 7.5, "#FAF4EC")
    c.ellipse("mid_architecture", 156, gy - 58, 5.2, 5.2, "#4B6E7E")
    c.ellipse("lit_night", 156, gy - 58, 5.2, 5.2, grad=rad_grad(156, gy - 58, 6, "#FFF2C0", "#E49238", 0.96, 0.80))
    c.scalloped_awning("mid_architecture", 112, gy - 44, 88, 8.0, 6, "#3A8892", "#FAF4E8")
    c.rect("mid_architecture", 122, gy - 34, 68, 28, "#3B4A54")
    c.rect("lit_night", 125, gy - 32, 62, 24, grad=rad_grad(156, gy - 20, 34, "#FFEEC0", "#E6923A", 0.94, 0.72))
    c.rect("lit_night", 155, gy - 32, 1.4, 24, "#3A2C26", a=0.72)
    for bx_s, scol, st_col in [(112, "#E86C52", "#FAF4E8"), (198, "#F2BE46", "#2C6B78")]:
        c.ellipse("near_street", bx_s, gy - 18, 4.2, 18.0, scol)
        c.rect("near_street", bx_s - 0.7, gy - 34, 1.4, 32, st_col, a=0.85)

    # ===== Right Coastal Cottage / Gelato Pavilion (x=764..870) =====
    c.rect("mid_architecture", 764, gy - 78, 106, 78, grad=lin_grad(764, gy - 78, 870, gy, "#F6E8D8", "#CBB6A0"))
    c.rect("mid_architecture", 764, gy - 78, 106, 4.0, "#705644", a=0.28)
    c.poly("mid_architecture", [(758, gy - 78), (817, gy - 108), (876, gy - 78)], grad=lin_grad(758, gy - 108, 876, gy - 78, "#C85A4A", "#863832"))
    # Terracotta tiled roof courses
    for r_i in range(4):
        ry = gy - 102 + r_i * 6.0
        half_w = 10 + r_i * 12.5
        c.rect("mid_architecture", 817 - half_w, ry, half_w * 2, 1.4, "#E2846E" if r_i % 2 == 0 else "#762E28", a=0.45)
    # Upstairs shuttered window + scalloped coral awning + glowing gelato display counter
    c.rect("mid_architecture", 803, gy - 68, 28, 18, "#FAF4EC", rx=1.0)
    c.rect("mid_architecture", 796, gy - 68, 6.5, 18, "#3C7A82")
    c.rect("mid_architecture", 831.5, gy - 68, 6.5, 18, "#3C7A82")
    c.rect("lit_night", 805, gy - 66, 24, 14, grad=rad_grad(817, gy - 59, 14, "#FFF4C4", "#E69034", 0.96, 0.80))
    c.scalloped_awning("mid_architecture", 772, gy - 44, 90, 8.0, 6, "#E26C5A", "#FAF4E8")
    c.rect("mid_architecture", 784, gy - 36, 66, 28, "#384652")
    c.rect("lit_night", 787, gy - 34, 60, 24, grad=rad_grad(817, gy - 22, 34, "#FFEEC0", "#E6923A", 0.94, 0.72))
    c.rect("lit_night", 816, gy - 34, 1.4, 24, "#3A2C26", a=0.72)

    # ===== Far-right Seafoam Coastal Terrace House (x=868..964) =====
    # Coastal planter pots w/ spiked agave outside surf shop & cottage!
    for px_p in (118, 192, 774, 858):
        c.rect("mid_architecture", px_p - 4.2, gy - 7.8, 8.4, 7.8, "#C86A4C", rx=1.0)
        for ang_x in (-5, -2, 0, 2, 5):
            c.poly("mid_architecture", [(px_p, gy - 7.5), (px_p + ang_x, gy - 17 + abs(ang_x) * 0.8), (px_p + ang_x * 0.4, gy - 7.5)], "#487E62")
    # Terracotta chimney & shutter louver slats + flower box on right coastal cottage
    c.rect("mid_architecture", 844, gy - 108, 10, 18, "#B86048")
    c.rect("mid_architecture", 842, gy - 110, 14, 3.0, "#8E4434")
    c.rect("mid_architecture", 803, gy - 51, 28, 4.0, "#6E4A36", rx=0.6)
    for fx_g in range(806, 830, 5):
        c.ellipse("mid_architecture", fx_g, gy - 52.5, 2.8, 2.2, "#46764E")
        c.ellipse("mid_architecture", fx_g + 1, gy - 54.0, 1.8, 1.4, "#E65E52")
    # Seafoam coastal terrace house wall + wrought-iron balcony railing & timber slat texture
    c.rect("mid_architecture", 868, gy - 68, 96, 68, grad=lin_grad(868, gy - 68, 964, gy, "#D8E6E4", "#98B0B2"))
    for px_t in range(872, 960, 10):
        c.rect("mid_architecture", px_t, gy - 66, 4.0, 66, "#E6F2F0" if (px_t // 10) % 2 == 0 else "#7F989B", a=0.22)
    c.rect("mid_architecture", 876, gy - 20, 82, 2.0, "#2F424A", a=0.82)
    for rx_i in range(880, 958, 7):
        c.rect("mid_architecture", rx_i, gy - 20, 1.2, 18, "#2F424A", a=0.72)
    c.cornice_dentils("mid_architecture", 866, gy - 74, 100, 7.0, "#466E78", "#6C9BA6", "#26424A")
    for wx in (884, 922):
        c.rect("mid_architecture", wx, gy - 54, 24, 28, "#FAF4EC", rx=1.2)
        c.rect("mid_architecture", wx + 2, gy - 52, 20, 24, "#546E78")
        c.rect("lit_night", wx + 2, gy - 52, 20, 24, grad=rad_grad(wx + 12, gy - 40, 14, "#FFF0BE", "#E4943A", 0.96, 0.78))
        c.rect("mid_architecture", wx + 11.4, gy - 52, 1.2, 24, "#FAF4EC")
        c.rect("lit_night", wx + 11.4, gy - 52, 1.2, 24, "#40322B", a=0.72)


def _draw_timber_pier_and_beach(c: PlaceSceneCanvas) -> None:
    """Weathered timber pier boardwalk over rippling harbour water w/ VISIBLE pilings!"""
    gy = c.ground_y
    # 1. LOWER HARBOUR WATER DRAWN FIRST!
    c.rect("ground_surface", 0, gy + 28, PLACE_VB_W, 60, grad=lin_grad(0, gy + 28, 0, 320, "#2F7B90", "#144256"))
    # Soft pier underside cast shadow darkening water just below deck
    c.rect("ground_surface", 0, gy + 28, PLACE_VB_W, 12, grad=lin_grad(0, gy + 28, 0, gy + 40, "#0D2C3A", "#2F7B90", 0.56, 0.0))
    for i in range(18):
        wy = gy + 40 + (i % 5) * 9.5
        wx = 36 + ((i * 73) % 888)
        c.wave_glint("ground_surface", wx, wy, 36 + (i % 3) * 14, 1.6, "#D8F6FA", 0.44)
    # Inverted glowing warm reflection pools on water from pier festoons
    for fx in (238, 368, 498, 628, 742):
        c.wave_glint("lit_night", fx, gy + 54 + (fx % 3) * 5, 34, 2.0, "#FFE09A", 0.46)

    # 2. VISIBLE BARNACLED TIMBER PILINGS + DIAGONAL BRACING ON TOP OF WATER!
    piling_xs = list(range(38, 948, 86))
    for i, px in enumerate(piling_xs):
        if i < len(piling_xs) - 1 and i % 2 == 0:
            nx = piling_xs[i + 1]
            c.beam("ground_surface", px + 6, gy + 32, nx + 6, gy + 58, 3.6, "#4A3628", a=0.72)
            c.beam("ground_surface", px + 6, gy + 58, nx + 6, gy + 32, 3.6, "#5C4432", a=0.64)
        c.rect("ground_surface", px, gy + 26, 13, 62, grad=lin_grad(px, gy + 26, px + 13, gy + 88, "#765844", "#36271F"))
        # Dark wet algae tide line & sea-foam collar ring
        c.rect("ground_surface", px, gy + 64, 13, 24, "#233432", a=0.62)
        c.wave_glint("ground_surface", px + 6.5, gy + 72, 28, 2.0, "#EAFBFF", 0.62)
        c.wave_glint("ground_surface", px + 6.5, gy + 76, 18, 1.4, "#B8E6EE", 0.46)

    # 3. MAIN WEATHERED TIMBER BOARDWALK DECK (varied driftwood plank strips — ZERO brick grid!)
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 29, grad=lin_grad(0, gy, 0, gy + 29, "#C4A480", "#8A6C4E"))
    c.rect("ground_surface", 0, gy + 27.5, PLACE_VB_W, 4.5, "#4A3526")
    for p_y in range(int(gy + 3), int(gy + 27), 6):
        c.rect("ground_surface", 0, p_y, PLACE_VB_W, 1.0, "#6E5238", a=0.38)
    # Subtle deep-water swell contour ribbons beneath the pilings
    for dy, col, al in [(42, "#195268", 0.34), (62, "#56B2C4", 0.16), (78, "#0F3444", 0.36)]:
        c.path("ground_surface", f"M0,{gy + dy}Q240,{gy + dy - 4},480,{gy + dy + 3}Q720,{gy + dy + 8},960,{gy + dy - 2}L960,{gy + dy + 10}L0,{gy + dy + 10}Z", fill=col, a=al)
    for i in range(28):
        px = i * 36.0
        pcol = ["#CFB28E", "#B2906C", "#C2A07A", "#9E7C5C"][i % 4]
        c.rect("ground_surface", px + 1, gy + 1, 34, 26, pcol, a=0.28)
        # Tactile horizontal driftwood plank grain flecks
        c.rect("ground_surface", px + 6 + (i % 3) * 4, gy + 8 + (i % 2) * 8, 14, 1.0, "#5E4430", a=0.22)
        c.ellipse("ground_surface", px + 5, gy + 6, 1.1, 0.8, "#4A3628", a=0.45)
        c.ellipse("ground_surface", px + 5, gy + 22, 1.1, 0.8, "#4A3628", a=0.45)

    # Warm golden sand cove bank tucking softly behind far-left & far-right pier ends
    c.path("ground_surface", f"M0,{gy}L212,{gy}Q188,{gy + 9},0,{gy + 12}Z", fill="#E8CA94", a=0.72)
    c.path("ground_surface", f"M764,{gy}L960,{gy}L960,{gy + 12}Q784,{gy + 9},764,{gy}Z", fill="#E8CA94", a=0.72)

    # 4. CONTINUOUS TIMBER PIER HANDRAIL, MOORING BOLLARDS & CATENARY FESTOON CABLE!
    posts = [238, 368, 498, 628, 742]
    # Horizontal timber pier handrail & balusters connecting central waterfront promenade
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
            # Coiled hemp rope around mooring bollard
            c.rect("ground_surface", px - 6.4, gy + 16, 12.8, 2.4, "#D6B882", rx=0.8)
            c.rect("ground_surface", px - 6.4, gy + 19, 12.8, 2.2, "#B89A68", rx=0.8)
        if i < len(posts) - 1:
            nx = posts[i + 1]
            # Crisp catenary festoon wire spanning between posts!
            c.path(
                "near_street",
                f"M{_r(px)},{_r(gy - 51)}Q{_r((px + nx) * 0.5)},{_r(gy - 22)},{_r(nx)},{_r(gy - 51)}"
                f"L{_r(nx)},{_r(gy - 49.4)}Q{_r((px + nx) * 0.5)},{_r(gy - 20.4)},{_r(px)},{_r(gy - 49.4)}Z",
                fill="#2E2624",
                a=0.82,
            )
            for bi in range(1, 5):
                t = bi / 5.0
                fx_b = px + (nx - px) * t
                sag = 14.5 * (4.0 * t * (1.0 - t))
                fy_b = gy - 49 + sag
                c.ellipse("near_street", fx_b, fy_b, 2.4, 2.8, "#FAF2D6")
                c.glow_halo(fx_b, fy_b, 12, "#FFE6A4", "#E88E38", 0.56)
                c.ellipse("lit_night", fx_b, fy_b, 2.4, 2.8, "#FFF8D8", a=0.98)

    # Subtle warm porch sconces beside boatshed & cottage doorways
    for sx_l, sy_l in [(108, gy - 48), (202, gy - 48), (768, gy - 48), (864, gy - 48)]:
        c.ellipse("mid_architecture", sx_l, sy_l, 2.2, 2.6, "#FAF2D6")
        c.glow_halo(sx_l, sy_l, 11, "#FFE6A4", "#E88E38", 0.54)
        c.ellipse("lit_night", sx_l, sy_l, 2.2, 2.6, "#FFF8D8", a=0.96)
    # Iconic tiny lifebuoy mounted on central pier post + bobbing red/green harbour channel buoys!
    c.ellipse("near_street", 498, gy - 18, 4.6, 4.6, "#FAF4EC")
    c.ellipse("near_street", 498, gy - 18, 2.2, 2.2, "#46687A")
    c.rect("near_street", 497, gy - 22.4, 2.0, 2.0, "#C84238")
    c.rect("near_street", 497, gy - 15.6, 2.0, 2.0, "#C84238")
    for bu_x, bu_col, gl_col in [(178, "#C8463E", "#FF8E7A"), (790, "#3A8862", "#88E8A8")]:
        c.poly("ground_surface", [(bu_x - 5, gy + 72), (bu_x - 2, gy + 58), (bu_x + 2, gy + 58), (bu_x + 5, gy + 72)], bu_col)
        c.wave_glint("ground_surface", bu_x, gy + 73, 18, 1.4, "#E8FAFC", 0.58)
        c.glow_halo(bu_x, gy + 56, 8, gl_col, bu_col, 0.62)
        c.wave_glint("lit_night", bu_x, gy + 78, 14, 1.6, gl_col, 0.42)
    # Iconic tiered Norfolk Island coastal pines (far-left moved slightly outward to keep windows clear!)
    _norfolk_pine(c, 214, gy + 2, 122, 2)
    _norfolk_pine(c, 744, gy + 2, 118, 5)
    _norfolk_pine(c, 6, gy + 2, 132, 7)
    _norfolk_pine(c, 954, gy + 2, 126, 3)

    # Soft Blue-Hour deck pools kissing timber planks
    for fx in posts:
        c.ellipse("lit_night", fx, gy + 18, 44, 9.0, grad=rad_grad(fx, gy + 18, 44, "#FFDC94", "#E88E38", 0.22, 0.0))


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
