"""#035 Downtown LA, Los Angeles, California, USA — v6.1 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Grand Avenue & Bunker Hill editorial craft:
  - Rose-amber SoCal twilight sky gleaming across DTLA glass towers: unmistakable
    stepped cylindrical U.S. BANK TOWER w/ glowing crown ring, curved-sail Wilshire
    Grand spire & clustered high-rises
  - Left hero: Frank Gehry's sculptural stainless-steel WALT DISNEY CONCERT HALL
    (billowing curved brushed-steel sails catching warm sunset gold & cool indigo
    shadows + glowing warm glass atrium canyons!)
  - Center hero: historic orange ANGELS FLIGHT funicular climbing Bunker Hill
    (parallel steel trestle rails, arched cream/terracotta hilltop portal & passing
    tangerine-orange vintage cable cars with glowing passenger windows!)
  - Right hero: historic GRAND CENTRAL MARKET red-brick arcade with striped stalls
    & vintage glowing crimson-and-cream MARKET neon marquee sign
  - Towering Mexican fan palms, sandstone plaza pavers & warm feathered twilight pools!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas
from horizon_v4.places.us_la import _draw_fan_palm


def _draw_sky_and_dtla_skyline(c: PlaceSceneCanvas) -> None:
    c.rect(
        "sky_haze",
        0,
        0,
        PLACE_VB_W,
        196,
        grad=lin_grad(0, 0, 0, 196, "#DC7C76", "#FFE0AE", 0.0, 0.78),
    )
    c.cirrus_streak(224, 24, 206, 3.6, "#FFE2CC", 0.28)
    c.cirrus_streak(688, 28, 212, 3.8, "#FCCACC", 0.26)
    c.cumulus_bank(476, 48, 192, 18, "#987EA6", "#D48E9A", "#FDE0B6", a=0.38, seed=6)

    # ===== DTLA Skyline: U.S. Bank Tower + Wilshire Grand + Glass Curtain Towers =====
    base_y = 228.0
    for tx, tw, th, col, y_cut in [
        (332, 34, 108, "#5A6680", 142),
        (372, 38, 128, "#4E5C76", 146),
        (518, 36, 118, "#5C6884", 184),
        (560, 42, 146, "#4C5A74", 204),
        (608, 34, 112, "#626E88", 204),
    ]:
        c.rect("far_horizon", tx, base_y - th, tw, th, col, a=0.90)
        c.rect("far_horizon", tx, base_y - th, 2.2, th, "#FCD8B8", a=0.36)
        for wy in range(int(base_y - th + 10), y_cut, 10):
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
                    "#FFE094" if (ci + wy) % 2 == 0 else "#A8DCE8",
                    a=0.62,
                )

    # Iconic stepped cylindrical U.S. BANK TOWER w/ glowing white glass crown ring!
    ux, uy_top = 466.0, base_y - 186.0
    c.rect("far_horizon", ux - 22, uy_top + 46, 44, 140, "#8C98AE")
    c.rect("far_horizon", ux + 4, uy_top + 46, 18, 140, "#5E6A82")
    c.rect("far_horizon", ux - 18, uy_top + 24, 36, 22, "#9AA6BC")
    c.rect("far_horizon", ux - 14, uy_top + 10, 28, 14, "#AAB6CA")
    # Glowing signature glass crown ring!
    c.rect("far_horizon", ux - 12, uy_top, 24, 10, "#DCE8F0")
    c.rect("lit_night", ux - 12, uy_top + 1, 24, 8, "#FFF4D0", a=0.88)
    c.glow_halo(ux, uy_top + 4, 28, "#FFF2C4", "#A8DCF0", 0.36)
    for wy in range(int(uy_top + 32), 168, 9):
        c.rect("lit_night", ux - 15, wy, 28, 2.2, "#FFE096" if wy % 18 == 0 else "#B8E8F4", a=0.66)

    # Sleek Wilshire Grand curved sail spire to the left of U.S. Bank Tower
    wx = 418.0
    c.path(
        "far_horizon",
        f"M{_r(wx - 14)},{_r(base_y)}L{_r(wx - 14)},{_r(base_y - 148)}Q{_r(wx)},{_r(base_y - 166)},{_r(wx + 14)},{_r(base_y - 142)}L{_r(wx + 14)},{_r(base_y)}Z",
        grad=lin_grad(wx - 14, base_y - 166, wx + 14, base_y, "#84A2BA", "#485E78"),
    )
    c.rect("far_horizon", wx + 4, base_y - 192, 2.0, 48, "#EAE4DE")
    c.ellipse("lit_night", wx + 5, base_y - 193, 2.0, 2.0, "#FF4E42")


def _draw_disney_concert_hall(c: PlaceSceneCanvas) -> None:
    """Frank Gehry's iconic billowing brushed stainless-steel WALT DISNEY CONCERT HALL!"""
    gy = c.ground_y
    # Grounded warm concrete museum terrace plinth & dark recessed interior backing
    c.rect("mid_landmark", 16, 206, 292, 26, "#CBC2B4")
    # Dark interior glass lobby canyons tucked purely behind the steel sails (NO yellow box on top!)
    c.rect("mid_landmark", 58, 128, 198, 86, "#283644")

    # Billowing Curved Stainless-Steel Sails (layered sunset peach-gold vs cool indigo-slate!)
    # Far left flaring sail
    c.path(
        "mid_landmark",
        "M22,208Q14,132,74,84Q92,138,108,208Z",
        grad=lin_grad(22, 84, 108, 208, "#FCE0C6", "#8B98AC"),
    )
    # Tall sweeping west hero sail
    c.path(
        "mid_landmark",
        "M68,208Q78,94,158,66Q136,136,162,208Z",
        grad=lin_grad(78, 66, 162, 208, "#FFF0DC", "#9AA6B8"),
    )
    # Cool shaded overlapping inner curl petal
    c.path(
        "mid_landmark",
        "M126,208Q144,108,214,82Q192,142,208,208Z",
        grad=lin_grad(136, 82, 214, 208, "#8E9CB4", "#4E5C74"),
    )
    # Dramatic sharp right swooping sail
    c.path(
        "mid_landmark",
        "M186,208Q208,118,284,102Q272,158,288,208Z",
        grad=lin_grad(196, 102, 288, 208, "#F8D8BC", "#6E7E94"),
    )
    # Foreground low curved steel apron billowing across entrance steps
    c.path(
        "mid_landmark",
        "M42,208Q108,158,188,168Q242,154,296,208Z",
        grad=lin_grad(42, 158, 296, 208, "#E8ECF0", "#9EAAB8"),
    )
    # Glowing Grand Ave lobby entrance slot peeking beneath sails
    c.poly("mid_landmark", [(124, 208), (138, 178), (176, 178), (168, 208)], "#242C36")
    c.poly("lit_night", [(128, 206), (140, 182), (172, 182), (166, 206)], "#FFE090", a=0.90)
    c.glow_halo(150, 194, 34, "#FFD882", "#E68232", 0.36)


def _draw_angels_flight_funicular(c: PlaceSceneCanvas) -> None:
    """Historic tangerine-orange ANGELS FLIGHT Railway climbing Bunker Hill!"""
    gy = c.ground_y
    # Sloped green Bunker Hill embankment w/ vertical concrete support ribs & low chaparral shrubs
    c.poly("mid_landmark", [(346, gy), (346, 148), (528, 188), (566, gy)], "#3E5A42")
    for rx_t in (386, 424, 462, 500):
        top_t = 148 + (rx_t - 346) * (40.0 / 182.0)
        c.rect("mid_landmark", rx_t - 1.6, top_t, 3.2, gy - top_t, "#2C4432", a=0.70)
    for sx_b, sy_b, sr in [(370, 224, 12), (392, 226, 9), (446, 225, 11), (482, 226, 10)]:
        c.ellipse("mid_landmark", sx_b, sy_b, sr, sr * 0.56, "#2E4A36")
    # Dark-steel inclined railway trestle deck & parallel twin rails
    x0, y0, x1, y1 = 368.0, 142.0, 560.0, 228.0
    c.poly("mid_landmark", [(x0, y0), (x1, y1), (x1, y1 + 8), (x0, y0 + 8)], "#3A3E44")
    c.beam("mid_landmark", x0, y0 - 2, x1, y1 - 2, 2.2, "#B8B6B4")
    c.beam("mid_landmark", x0, y0 + 3, x1, y1 + 3, 2.2, "#8C8A88")
    # Victorian cream-and-terracotta hilltop arched station portal!
    c.rect("mid_landmark", 336, 114, 38, 40, "#EFE4D0")
    c.rect("mid_landmark", 333, 110, 44, 6.0, "#B8523E")
    c.arch_win("mid_landmark", 345, 124, 20, 28, "#382824")
    c.arch_win("lit_night", 348, 127, 14, 22, "#FFE090", a=0.88)
    c.glow_halo(355, 134, 22, "#FFD882", "#E68232", 0.40)

    # Unmistakable Tangerine-Orange & Black Angels Flight cable cars ("Sinai" & "Olivet")!
    for t in (0.34, 0.72):
        cx = x0 + (x1 - x0) * t
        cy = y0 + (y1 - y0) * t - 10
        c.rect("mid_landmark", cx - 18, cy - 8, 36, 18, "#E86C28", rx=2.2)
        c.rect("mid_landmark", cx - 19, cy - 10, 38, 3.6, "#2A282C", rx=1.2)  # dark clerestory roof
        c.rect("mid_landmark", cx - 18, cy + 7, 36, 3.2, "#2A282C")
        for wx_o in (-12, -3, 6):
            c.rect("mid_landmark", cx + wx_o, cy - 4.5, 7.2, 8.0, "#2C3440")
            c.rect("lit_night", cx + wx_o + 0.6, cy - 3.9, 6.0, 6.8, "#FFDC88", a=0.94)


def _draw_market_neon_word(c: PlaceSceneCanvas, word: str, cx: float, y: float, col: str) -> None:
    lw, lh, t, gap = 8.5, 10.5, 2.0, 3.5
    sx = cx - (len(word) * lw + (len(word) - 1) * gap) * 0.5
    for idx, ch in enumerate(word):
        x = sx + idx * (lw + gap)
        if ch == "M":
            c.rect("mid_architecture", x, y, t, lh, col)
            c.rect("mid_architecture", x + lw - t, y, t, lh, col)
            c.poly("mid_architecture", [(x, y), (x + t, y), (x + lw * 0.5, y + lh * 0.65), (x + lw * 0.5 - 1.4, y + lh * 0.65)], col)
            c.poly("mid_architecture", [(x + lw - t, y), (x + lw, y), (x + lw * 0.5 + 1.4, y + lh * 0.65), (x + lw * 0.5, y + lh * 0.65)], col)
        elif ch == "A":
            c.poly("mid_architecture", [(x + lw * 0.5 - 1.0, y), (x + lw * 0.5 + 1.0, y), (x + lw, y + lh), (x + lw - t, y + lh)], col)
            c.poly("mid_architecture", [(x + lw * 0.5 - 1.0, y), (x + lw * 0.5 + 1.0, y), (x + t, y + lh), (x, y + lh)], col)
            c.rect("mid_architecture", x + 1.6, y + lh * 0.58, lw - 3.2, 1.8, col)
        elif ch == "R":
            c.rect("mid_architecture", x, y, t, lh, col)
            c.rect("mid_architecture", x, y, lw, t, col)
            c.rect("mid_architecture", x, y + lh * 0.44, lw, t, col)
            c.rect("mid_architecture", x + lw - t, y, t, lh * 0.52, col)
            c.poly("mid_architecture", [(x + lw * 0.42, y + lh * 0.5), (x + lw * 0.66, y + lh * 0.5), (x + lw, y + lh), (x + lw - t, y + lh)], col)
        elif ch == "K":
            c.rect("mid_architecture", x, y, t, lh, col)
            c.poly("mid_architecture", [(x + t, y + lh * 0.46), (x + lw - t, y), (x + lw, y), (x + t + 1.4, y + lh * 0.52)], col)
            c.poly("mid_architecture", [(x + t, y + lh * 0.50), (x + lw, y + lh), (x + lw - t, y + lh), (x + t, y + lh * 0.58)], col)
        elif ch == "E":
            c.rect("mid_architecture", x, y, t, lh, col)
            c.rect("mid_architecture", x, y, lw, t, col)
            c.rect("mid_architecture", x, y + lh * 0.42, lw * 0.85, t, col)
            c.rect("mid_architecture", x, y + lh - t, lw, t, col)
        elif ch == "T":
            c.rect("mid_architecture", x, y, lw, t, col)
            c.rect("mid_architecture", x + lw * 0.5 - t * 0.55, y, t * 1.1, lh, col)


def _draw_grand_central_market_and_plaza(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Right Hero: Historic GRAND CENTRAL MARKET Red-Brick Arcade =====
    mx, mw, top = 668.0, 272.0, 102.0
    c.rect("mid_architecture", mx, top, mw, gy - top, grad=lin_grad(mx, top, mx + mw, top, "#C27252", "#964E38"))
    c.cornice_dentils("mid_architecture", mx - 3, top, mw + 6, 13, "#8A4632", "#E6B48E", "#2C1814")
    # Classic Beaux-Arts upper arcade windows
    for ci in range(4):
        wx = mx + 24 + ci * 60
        c.arch_win("mid_architecture", wx, top + 24, 38, 34, "#2C3640")
        c.arch_win("lit_night", wx + 1.5, top + 26, 35, 30, "#FFD680", a=0.76)
        c.rect("mid_architecture", wx + 18.2, top + 30, 1.6, 26, "#2C3640")
        c.rect("lit_night", wx + 18.2, top + 30, 1.6, 26, "#2C3640", a=0.88)

    # Signature Glowing Crimson-and-Gold Vintage `MARKET` Marquee Sign!
    sx = mx + mw * 0.5
    c.rect("mid_architecture", sx - 68, top - 28, 136, 24, "#9E2026", rx=3.0)
    c.rect("mid_architecture", sx - 64, top - 24, 128, 16, "#7A161E", rx=1.8)
    _draw_market_neon_word(c, "MARKET", sx, top - 21.5, "#FFF4CE")
    c.glow_halo(sx, top - 16, 48, "#FF6E50", "#B82228", 0.36)

    # Wide glowing market hall entrance bays w/ stall piers, hanging pendants & crisp night depth!
    c.rect("mid_architecture", mx + 18, 178, mw - 36, 54, "#2A2426")
    c.rect("lit_night", mx + 22, 182, mw - 44, 48, "#FFDA86", a=0.84)
    for lay, al in [("mid_architecture", 1.0), ("lit_night", 0.90)]:
        for div_x in (mx + 88, mx + 136, mx + 184):
            c.rect(lay, div_x - 1.5, 180, 3.0, 52, "#322624", a=al)
        for px_m in (mx + 54, mx + 112, mx + 160, mx + 216):
            c.rect(lay, px_m - 0.6, 180, 1.2, 12, "#2A1F1D", a=al)
            c.ellipse(lay, px_m, 193, 3.8, 2.4, "#FFF6D4", a=al)
    c.scalloped_awning("mid_architecture", mx + 14, 170, 114, 10, 8, "#C44C38", "#F6ECE0", "#1E1618")
    c.scalloped_awning("mid_architecture", mx + 144, 170, 114, 10, 8, "#38685C", "#F6ECE0", "#1E1618")

    # ===== Palm-Lined Sandstone DTLA Plaza =====
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 92, grad=lin_grad(0, gy - 2, 0, gy + 90, "#CEC4B6", "#A49A8E"))
    for i in range(28):
        px = (i * 83 + (i * i * 17)) % 920
        py = gy + 8 + ((i * 23 + i * 7) % 62)
        c.rect("ground_surface", px, py, 48 + (i % 3) * 18, 10, "#E0D6C8" if i % 2 == 0 else "#B8AEA0", a=0.30, rx=2.0)

    # Soft feathered radial warm light pools across Grand Ave & Hill St plaza
    for sx_p, r_s, col, a0 in [(150, 74, "#FFD882", 0.24), (804, 112, "#FFD278", 0.26), (562, 48, "#FFE092", 0.16)]:
        c.ellipse("lit_night", sx_p, gy + 18, r_s, 18, grad=rad_grad(sx_p, gy + 18, r_s, col, "#E88232", a0, 0.0))

    # Tall slender DTLA Mexican fan palms framing Disney Hall & Grand Central Market
    _draw_fan_palm(c, 314, gy, 300, 44, scale=1.02)
    _draw_fan_palm(c, 636, gy, 650, 48, scale=0.98)
    _draw_fan_palm(c, 944, gy, 926, 62, scale=0.92)


def build_la_downtown() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="us/la/downtown",
        name="Downtown LA",
        subtitle="Disney Hall · Angels Flight · Grand Central Market",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_dtla_skyline(c)
    _draw_disney_concert_hall(c)
    _draw_angels_flight_funicular(c)
    _draw_grand_central_market_and_plaza(c)
    return c.to_scene_dict()
