"""#034 Los Angeles, California, USA — v6.1 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Sunset Blvd & Griffith Observatory editorial craft:
  - Iconic rose-coral to apricot-gold Southern California sunset glow
  - Rolling chaparral Hollywood Hills crowned by unmistakable white Art-Deco
    GRIFFITH OBSERVATORY (three oxidized verdigris-copper domes, colonnade wings,
    glowing rotunda entrance & hillside twilight lights!)
  - Soaring slender MEXICAN FAN PALMS (Washingtonia robusta) silhouetted against the
    rose-amber sky flanking Sunset Boulevard
  - Hero Mid-Century GOOGIE Coffee Shop/Diner: dramatic cantilevered boomerang roof,
    Palos Verdes stone pier, tilted wrap-around glass glowing warm amber w/ vinyl
    counter stools & soaring retro coral-and-teal starburst pylon sign!
  - Classic turquoise convertible cruiser w/ chrome trim, pastel stucco Sunset Blvd
    courtyard shop w/ bougainvillea & wide palm-lit concrete boulevard!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, mix, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_fan_palm(c: PlaceSceneCanvas, bx: float, by: float, tx: float, ty: float, scale: float = 1.0) -> None:
    """Soaring slender LA Mexican fan palm (Washingtonia robusta) w/ tight starburst crown."""
    mx = (bx + tx) * 0.5 + (8.0 if tx >= bx else -8.0) * scale
    my = (by + ty) * 0.5
    pts_l: list[tuple[float, float]] = []
    pts_r: list[tuple[float, float]] = []
    steps = 12
    for i in range(steps + 1):
        t = i / steps
        mt = 1.0 - t
        px = mt * mt * bx + 2 * mt * t * mx + t * t * tx
        py = mt * mt * by + 2 * mt * t * my + t * t * ty
        half = (3.0 * (1.0 - t * 0.52)) * scale
        pts_l.append((px - half, py))
        pts_r.append((px + half, py))
    c.poly("near_street", pts_l + list(reversed(pts_r)), grad=lin_grad(bx - 3, by, tx + 3, ty, "#6C5248", "#3E2E34"))
    # Tight shag of dry golden skirt fronds directly beneath crown
    c.poly("near_street", [(tx - 6.5 * scale, ty + 14 * scale), (tx, ty + 2 * scale), (tx + 6.5 * scale, ty + 14 * scale)], "#6E4C36")
    # Crisp starburst fan fronds
    fronds = [
        (-28, 12, -14, -4, "#284438"),
        (-30, -2, -14, -14, "#365C48"),
        (-18, -18, -8, -22, "#4C7654"),
        (0, -24, 0, -28, "#5A8458"),
        (18, -18, 8, -22, "#467050"),
        (30, -2, 14, -14, "#325644"),
        (28, 12, 14, -4, "#243F34"),
    ]
    for dx, dy, cx_o, cy_o, col in fronds:
        d = (
            f"M{_r(tx)},{_r(ty)}"
            f"Q{_r(tx + cx_o * scale)},{_r(ty + cy_o * scale)},{_r(tx + dx * scale)},{_r(ty + dy * scale)}"
            f"Q{_r(tx + cx_o * 0.7 * scale)},{_r(ty + (cy_o + 9) * scale)},{_r(tx)},{_r(ty + 2 * scale)}Z"
        )
        c.path("near_street", d, fill=col)


def _draw_sky_and_griffith(c: PlaceSceneCanvas) -> None:
    c.rect(
        "sky_haze",
        0,
        0,
        PLACE_VB_W,
        196,
        grad=lin_grad(0, 0, 0, 196, "#DE7A7A", "#FFE0A8", 0.0, 0.80),
    )
    c.ellipse("sky_haze", 492, 146, 98, 98, grad=rad_grad(492, 146, 98, "#FFF2C8", "#FF8B6A", 0.50, 0.0))
    c.cirrus_streak(196, 28, 224, 3.6, "#FFE0CC", 0.30)
    c.cirrus_streak(688, 24, 212, 3.8, "#FCC8C8", 0.28)
    c.cumulus_bank(334, 52, 186, 18, "#9E7CA4", "#DC8E9A", "#FDE0B4", a=0.38, seed=2)

    # ===== Rolling Chaparral Hollywood Hills Ridge =====
    c.path(
        "far_horizon",
        "M0,228L0,152Q132,126,274,142Q412,118,546,108Q656,100,776,128Q878,144,960,136L960,228Z",
        grad=lin_grad(0, 100, 0, 228, "#7D6878", "#484452"),
    )
    # Warm sunset-lit chaparral slope shoulders
    c.path("far_horizon", "M440,176Q538,112,642,108Q728,120,796,176Z", fill="#94747A", a=0.55)
    # Delicate hillside bungalow lights twinkling across Hollywood Hills at Blue Hour
    for lx, ly in [(164, 152), (186, 160), (222, 154), (374, 144), (412, 150), (696, 138), (724, 146), (762, 154), (824, 158)]:
        c.ellipse("lit_night", lx, ly, 1.5, 1.5, "#FFE6A0", a=0.80)

    # ===== Unmistakable Art-Deco GRIFFITH OBSERVATORY grounded into Mount Hollywood! =====
    ox, oy = 568.0, 108.0
    # Sculpted hillside retaining berm & stone esplanade wrapping solidly into the slope
    c.poly("far_horizon", [(ox - 84, oy + 26), (ox - 64, oy + 4), (ox + 64, oy + 4), (ox + 86, oy + 26)], "#C8BEB2")
    c.path("far_horizon", f"M{_r(ox - 102)},{_r(oy + 36)}Q{_r(ox - 66)},{_r(oy + 8)},{_r(ox - 28)},{_r(oy + 18)}Q{_r(ox + 28)},{_r(oy + 12)},{_r(ox + 104)},{_r(oy + 36)}Z", fill="#544D5A")
    # Symmetrical white Art-Deco concrete wings w/ vertical recessed pilasters
    c.rect("far_horizon", ox - 56, oy - 12, 112, 18, "#EFEAE0")
    c.rect("far_horizon", ox - 20, oy - 22, 40, 28, "#F8F3EA")
    for wx_o in (-48, -32, -12, 10, 30, 46):
        c.rect("far_horizon", ox + wx_o, oy - 8, 2.2, 11, "#C4BCB0")
    # Three signature oxidized verdigris-copper domes!
    c.path(
        "far_horizon",
        f"M{_r(ox - 16)},{_r(oy - 22)}Q{_r(ox - 15)},{_r(oy - 42)},{_r(ox)},{_r(oy - 43)}Q{_r(ox + 15)},{_r(oy - 42)},{_r(ox + 16)},{_r(oy - 22)}Z",
        grad=lin_grad(ox - 16, oy - 43, ox + 16, oy - 22, "#78ABA0", "#3F6B64"),
    )
    for dx_d in (-40.0, 40.0):
        c.rect("far_horizon", ox + dx_d - 9, oy - 18, 18, 10, "#E8E0D2")
        c.path(
            "far_horizon",
            f"M{_r(ox + dx_d - 9)},{_r(oy - 18)}Q{_r(ox + dx_d - 8)},{_r(oy - 30)},{_r(ox + dx_d)},{_r(oy - 31)}Q{_r(ox + dx_d + 8)},{_r(oy - 30)},{_r(ox + dx_d + 9)},{_r(oy - 18)}Z",
            grad=lin_grad(ox + dx_d - 9, oy - 31, ox + dx_d + 9, oy - 18, "#72A49A", "#3B645D"),
        )
    # Dark chaparral olive bushes grounding left & right terrace edges
    for bx_g, br in [(ox - 64, 9), (ox - 54, 7), (ox + 56, 8), (ox + 68, 9)]:
        c.ellipse("far_horizon", bx_g, oy + 6, br, br * 0.62, "#3E4A42")
    # Glowing Observatory entrance rotunda & subtle uplights
    c.arch_win("lit_night", ox - 5, oy - 10, 10, 14, "#FFE292", a=0.90)
    c.glow_halo(ox, oy - 12, 32, "#FFE6A0", "#82C8BA", 0.30)


def _draw_googie_diner_and_stucco_shop(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Left Hero: Iconic Mid-Century GOOGIE Coffee Shop / Diner =====
    dx, dw = 68.0, 268.0
    # Soaring dramatic cantilevered boomerang butterfly roof!
    c.poly(
        "mid_architecture",
        [(dx - 16, 126), (dx + 102, 146), (dx + dw + 26, 114), (dx + dw + 28, 124), (dx + 102, 156), (dx - 16, 136)],
        grad=lin_grad(dx - 16, 114, dx + dw + 28, 156, "#F8F2E6", "#CFC5B4"),
    )
    c.poly("mid_architecture", [(dx - 16, 136), (dx + 102, 156), (dx + dw + 28, 124), (dx + dw + 14, 130), (dx + 102, 162), (dx - 4, 142)], "#387C78")
    # Stacked Palos Verdes flagstone anchor pier supporting butterfly roof
    c.rect("mid_architecture", dx + 4, 134, 46, gy - 134, "#D6CBB8")
    for sy in range(140, int(gy), 8):
        c.rect("mid_architecture", dx + 4, sy, 46, 2.2, "#B4A690" if sy % 16 == 0 else "#C6B8A2", a=0.65)
    # Tilted wrap-around Mid-Century curtain glass wall glowing warm amber!
    c.poly("mid_architecture", [(dx + 50, 152), (dx + dw - 6, 134), (dx + dw - 18, gy), (dx + 50, gy)], "#365C64")
    c.poly("lit_night", [(dx + 54, 156), (dx + dw - 12, 140), (dx + dw - 22, gy - 4), (dx + 54, gy - 4)], "#FFD680", a=0.84)
    # Interior hanging Mid-Century globe pendants & retro red vinyl counter stools!
    for lay, al in [("mid_architecture", 1.0), ("lit_night", 0.90)]:
        for mx_w in (dx + 104, dx + 160, dx + 216):
            c.beam(lay, mx_w, 144, mx_w - 4, gy - 2, 2.2, "#2A3E44", a=al)
        for px_l in (dx + 80, dx + 132, dx + 188):
            c.rect(lay, px_l - 0.6, 150, 1.2, 18, "#2A2424", a=al)
            c.ellipse(lay, px_l, 169, 4.8, 2.6, "#FFF6D2", a=al)
        # Diner counter & red vinyl stools
        c.rect(lay, dx + 60, 206, 184, 5.0, "#EFE4D4", a=al)
        c.rect(lay, dx + 60, 211, 184, 20, "#387874", a=al)
        for sx_s in range(int(dx + 76), int(dx + 232), 26):
            c.rect(lay, sx_s - 5.5, 198, 11.0, 4.2, "#D64C42", rx=1.8, a=al)
            c.rect(lay, sx_s - 1.2, 202, 2.4, 28, "#C6C8CC", a=al)

    # Soaring Retro Googie Coral-and-Teal Starburst Rooftop Neon Pylon Sign!
    px_s = dx + 24.0
    c.rect("mid_architecture", px_s - 3.0, 62, 6.0, 74, "#E86A54")
    c.rect("mid_architecture", px_s + 2.0, 72, 2.2, 64, "#3C9C96")
    # Angled boomerang sign fins
    c.poly("mid_architecture", [(px_s - 22, 82), (px_s + 28, 70), (px_s + 24, 92), (px_s - 18, 98)], "#38948E")
    c.rect("mid_architecture", px_s - 14, 83, 30, 3.0, "#FFF4CE")
    c.rect("mid_architecture", px_s - 10, 89, 22, 2.2, "#FFD280")
    # Four-point atomic Googie starburst crowning the pylon!
    c.poly("mid_architecture", [(px_s, 48), (px_s + 3, 59), (px_s + 14, 62), (px_s + 3, 65), (px_s, 76), (px_s - 3, 65), (px_s - 14, 62), (px_s - 3, 59)], "#FFE89C")
    c.glow_halo(px_s, 62, 24, "#FFE894", "#FF7852", 0.50)
    c.glow_halo(px_s + 2, 86, 30, "#66E6DE", "#288882", 0.36)

    # ===== Right Edge: Pastel Terracotta Sunset Blvd Courtyard Wall w/ Bougainvillea =====
    rx, rw, rt = 758.0, 204.0, 146.0
    c.rect("mid_architecture", rx, rt, rw, gy - rt, grad=lin_grad(rx, rt, rx + rw, rt, "#EABFA6", "#C89882"))
    c.rect("mid_architecture", rx - 3, rt - 4, rw + 6, 6.0, "#A84E3C")
    # Arched glowing courtyard shopfront & hanging brass lantern!
    c.arch_win("mid_architecture", rx + 24, rt + 26, 52, 60, "#3A2C2E")
    c.arch_win("lit_night", rx + 27, rt + 29, 46, 54, "#FFD680", a=0.80)
    c.rect("mid_architecture", rx + 49.4, rt + 29, 1.2, 13, "#302224")
    c.ellipse("mid_architecture", rx + 50, rt + 43, 3.6, 2.4, "#FFF4C8")
    c.rect("lit_night", rx + 49.4, rt + 29, 1.2, 13, "#302224", a=0.88)
    c.scalloped_awning("mid_architecture", rx + 96, rt + 32, 86, 10, 8, "#3C6E66", "#F6ECE0", "#1E1618")
    c.rect("mid_architecture", rx + 100, rt + 44, 78, 42, "#2A2C30")
    c.rect("lit_night", rx + 103, rt + 47, 72, 36, "#FFDC88", a=0.78)
    # Cascading organic leafy bougainvillea vine cresting the terracotta stucco wall!
    c.path("mid_architecture", "M752,158Q764,132,788,136Q806,138,816,154Q796,158,778,150Q764,164,752,158Z", fill="#2F543E")
    for bx_b, by_b, br, col in [
        (762, 146, 6.2, "#9E2E52"), (772, 139, 7.2, "#C8426E"), (782, 146, 6.8, "#DF5E84"),
        (792, 140, 6.2, "#B83862"), (800, 148, 5.4, "#EC7A9C"), (758, 154, 4.8, "#D44C76"),
        (776, 149, 4.6, "#F494B2"), (788, 149, 4.2, "#E4688E"),
    ]:
        c.ellipse("mid_architecture", bx_b, by_b, br, br * 0.78, col)


def _draw_boulevard_palms_and_convertible(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Sun-Bleached LA Concrete Sidewalk & Sunset Boulevard =====
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 24, grad=lin_grad(0, gy - 2, 0, gy + 22, "#D8CEC0", "#B8AE9E"))
    for jx in range(0, 960, 68):
        c.rect("ground_surface", jx, gy - 2, 1.3, 23, "#8C8274", a=0.38)
    c.rect("ground_surface", 0, gy + 22, PLACE_VB_W, 4.0, "#7C7468")
    # Sunset Boulevard damp rose-slate asphalt roadbed
    c.rect("ground_surface", 0, gy + 26, PLACE_VB_W, 66, grad=lin_grad(0, gy + 26, 0, gy + 92, "#38343E", "#22202A"))
    # Dashed amber center lane marks
    for lx in range(36, 920, 88):
        c.rect("ground_surface", lx, gy + 58, 38, 3.0, "#EAB854", a=0.52)

    # Soft feathered radial warm light pools spilling onto Sunset Blvd & sidewalk!
    for sx, r_s, col, a0 in [(206, 96, "#FFD882", 0.24), (846, 74, "#FFD278", 0.22)]:
        c.ellipse("lit_night", sx, gy + 18, r_s, 18, grad=rad_grad(sx, gy + 18, r_s, col, "#E88232", a0, 0.0))

    # Soaring iconic LA Mexican Fan Palms framing Griffith Observatory & Sunset Blvd!
    _draw_fan_palm(c, 378, gy, 358, 38, scale=1.08)
    _draw_fan_palm(c, 422, gy, 444, 62, scale=0.92)
    _draw_fan_palm(c, 678, gy, 694, 48, scale=1.02)
    _draw_fan_palm(c, 728, gy, 712, 74, scale=0.86)
    _draw_fan_palm(c, 34, gy, 48, 52, scale=0.96)

    # Classic Mid-Century Turquoise Convertible Cruiser grounded cleanly on Sunset Blvd asphalt!
    cx = 472.0
    cy_c = gy + 11.0
    c.ellipse("ground_surface", cx + 48, cy_c + 24, 54, 5.5, "#16121C", a=0.50)
    c.rect("ground_surface", cx, cy_c + 3, 96, 16, "#46A6A4", rx=4.5)
    c.rect("ground_surface", cx + 4, cy_c + 1, 88, 3.2, "#7ED2CC")
    # Classic sweeping chrome trim strip & tilted windshield
    c.rect("ground_surface", cx + 3, cy_c + 10.5, 90, 2.0, "#F0F4F4")
    c.poly("ground_surface", [(cx + 58, cy_c + 3), (cx + 66, cy_c - 8), (cx + 71, cy_c - 8), (cx + 64, cy_c + 3)], "#C6E8F0")
    # Tan leather seat headrests
    c.rect("ground_surface", cx + 28, cy_c - 3, 14, 6, "#C88A56", rx=1.8)
    # Whitewall tires!
    for wx in (cx + 20, cx + 76):
        c.ellipse("ground_surface", wx, cy_c + 19, 8.2, 8.2, "#1E1E24")
        c.ellipse("ground_surface", wx, cy_c + 19, 5.6, 5.6, "#F4F0E6")
        c.ellipse("ground_surface", wx, cy_c + 19, 3.0, 3.0, "#B8BEC2")
    # Warm twin headlights, ruby tail light & soft Sunset Blvd asphalt reflections
    c.ellipse("lit_night", cx + 94, cy_c + 9, 2.6, 2.6, "#FFF8D8")
    c.glow_halo(cx + 98, cy_c + 9, 22, "#FFE898", "#F0A838", 0.52)
    c.ellipse("lit_night", cx + 114, cy_c + 24, 34, 9, grad=rad_grad(cx + 114, cy_c + 24, 34, "#FFE694", "#E89A34", 0.24, 0.0))
    c.ellipse("lit_night", cx + 2.0, cy_c + 9, 2.4, 2.2, "#FF4A3E")
    c.glow_halo(cx - 2, cy_c + 9, 16, "#FF6454", "#B82228", 0.46)
    c.ellipse("lit_night", cx - 10, cy_c + 24, 22, 8, grad=rad_grad(cx - 10, cy_c + 24, 22, "#FF604E", "#881822", 0.22, 0.0))

    # Classic LA concrete Art-Deco hexagonal globe streetlamp
    lx = 744.0
    c.rect("near_street", lx - 2.4, gy - 88, 4.8, 96, "#C6BEB2")
    c.ellipse("near_street", lx, gy - 92, 5.6, 6.4, "#FFF4D0")
    c.glow_halo(lx, gy - 92, 24, "#FFE498", "#E88232", 0.46)


def build_la() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="us/la",
        name="Los Angeles",
        subtitle="Griffith Observatory · Fan Palms · Sunset Blvd",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_griffith(c)
    _draw_googie_diner_and_stucco_shop(c)
    _draw_boulevard_palms_and_convertible(c)
    return c.to_scene_dict()
