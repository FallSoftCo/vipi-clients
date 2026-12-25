"""#025 Beacon Hill (Acorn Street), Boston, MA — v6.1 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x historic Federalist autumn cobblestone editorial craft:
  - Crisp rose-amber New England twilight sky with a delicate peek of the gleaming 23k GOLD
    Massachusetts State House dome cresting gently over the red-brick hill!
  - Continuous terraced row of 5 FEDERALIST RED-BRICK TOWNHOUSES stepping uphill left-to-right:
    * Varied aged Boston kiln-fired brick washes (lineless offset masonry patches!)
    * Tall brick chimneys w/ clay pots & curling wisps, slate roofs & arched attic dormers
    * White limestone lintels & sills, classic BLACK LOUVERED SHUTTERS, arched fanlight entry
      doors in Hunter Green, Navy & Oxblood w/ brass knockers & granite stoop steps
    * Signature bowed Federalist bay windows glowing warm golden amber at Blue Hour
    * Asymmetrical climbing fiery crimson & amber BOSTON IVY spilling across the brick!
  - Three unmistakable flickering COPPER GASLAMPS on black cast-iron posts casting warm halos
  - Red-brick sidewalk verge bordering famous Acorn Street rounded river-stone cobblestones
    scattered organically with fallen crimson & gold autumn maple leaves!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, mix
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas, _scallop_cloud_path


def _gaslamp(c: PlaceSceneCanvas, lx: float, gy: float) -> None:
    """Iconic Beacon Hill black cast-iron gaslamp crowned with flickering hexagonal copper lantern."""
    c.rect("near_street", lx - 2.0, gy - 62, 4.0, 64, "#232528")
    c.rect("near_street", lx - 4.2, gy - 8, 8.4, 10, "#1D1F22", rx=1.2)
    # Cross ladder-rest bar (classic gaslamp silhouette!)
    c.rect("near_street", lx - 6.8, gy - 60, 13.6, 1.8, "#232528")
    # Copper lantern cage & domed cap
    c.poly("near_street", [(lx - 5.2, gy - 62), (lx + 5.2, gy - 62), (lx + 6.4, gy - 74), (lx - 6.4, gy - 74)], "#362C28")
    c.poly("near_street", [(lx - 7.4, gy - 74), (lx, gy - 81), (lx + 7.4, gy - 74)], "#8C583E")
    c.ellipse("near_street", lx, gy - 81.5, 1.6, 1.6, "#B47A56")
    # Warm flickering amber gaslight flame & glass panes
    c.poly("near_street", [(lx - 4.0, gy - 63.5), (lx + 4.0, gy - 63.5), (lx + 4.8, gy - 72.5), (lx - 4.8, gy - 72.5)], "#FFE098", a=0.78)
    c.poly("lit_night", [(lx - 4.0, gy - 63.5), (lx + 4.0, gy - 63.5), (lx + 4.8, gy - 72.5), (lx - 4.8, gy - 72.5)], "#FFF2B8", a=0.96)
    c.ellipse("lit_night", lx, gy - 67.5, 2.0, 3.2, "#FFAE42")
    c.glow_halo(lx, gy - 68, 28, "#FFD880", "#E8822E", 0.56)


def _federal_window(c: PlaceSceneCanvas, wx: float, wy: float, w: float, h: float, bowed: bool = False) -> None:
    """Federalist multi-pane window with stone lintel/sill, black shutters & optional bay bow."""
    # Black louvered shutters flanking window
    c.rect("mid_architecture", wx - 5.6, wy, 4.8, h, "#23262A", rx=0.4)
    c.rect("mid_architecture", wx + w + 0.8, wy, 4.8, h, "#23262A", rx=0.4)
    # Stone lintel & sill
    c.rect("mid_architecture", wx - 2.0, wy - 3.6, w + 4.0, 3.6, "#EDE4D4")
    c.rect("mid_architecture", wx - 2.2, wy + h, w + 4.4, 2.6, "#DFD5C4")
    if bowed:
        c.rect("mid_architecture", wx - 2.6, wy + 1, w + 5.2, h - 2, "#323C48", rx=4.0)
        c.rect("lit_night", wx - 1.2, wy + 2, w + 2.4, h - 4, "#FFD278", a=0.92, rx=3.2)
    else:
        c.rect("mid_architecture", wx, wy, w, h, "#323C48")
        c.rect("lit_night", wx + 1.0, wy + 1.0, w - 2.0, h - 2.0, "#FFD278", a=0.92)
    # Crisp 6-over-6 white Federalist muntins preserved at night!
    for l_n in ("mid_architecture", "lit_night"):
        c.rect(l_n, wx + w * 0.5 - 0.5, wy + 1, 1.0, h - 2, "#F6EFE2", a=0.88)
        c.rect(l_n, wx + 1, wy + h * 0.36, w - 2, 1.0, "#F6EFE2", a=0.85)
        c.rect(l_n, wx + 1, wy + h * 0.68, w - 2, 1.0, "#F6EFE2", a=0.85)


def _draw_sky_and_state_house_peek(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 18, PLACE_VB_W, 182, grad=lin_grad(0, 18, 0, 200, "#E49682", "#FFE6BA", 0.0, 0.72))
    c.cirrus_streak(196, 26, 198, 4.0, "#FFE4CA", 0.28)
    c.cirrus_streak(704, 22, 186, 3.6, "#FCD4CA", 0.28)
    c.cumulus_bank(480, 44, 232, 20, "#9684AA", "#D4969E", "#FDE0BA", a=0.38, seed=4)
    # Subtle gleaming gold State House dome peeking clearly above the uphill townhouses right-center!
    dx, dy = 668.0, 74.0
    c.path("mid_landmark", f"M{_r(dx - 24)},{_r(dy + 34)}Q{_r(dx - 20)},{_r(dy - 14)},{_r(dx)},{_r(dy - 16)}Q{_r(dx + 20)},{_r(dy - 14)},{_r(dx + 24)},{_r(dy + 34)}Z", grad=lin_grad(dx - 22, dy - 16, dx + 22, dy + 34, "#FFE87A", "#C48B22"))
    c.rect("mid_landmark", dx - 3.6, dy - 24, 7.2, 9, "#FAF2E4")
    c.ellipse("mid_landmark", dx, dy - 25.5, 4.0, 3.0, "#F8CE52")
    c.glow_halo(dx, dy - 4, 30, "#FFE88E", "#E89A2E", 0.38)


def _draw_beacon_hill_row(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # 5 terraced Federalist red-brick townhouses stepping gently uphill!
    houses = [
        (16, 186, 128, "#B44F3D", "#254E3A"),   # Hunter green door
        (202, 184, 118, "#9E4436", "#233658"),  # Deep navy door
        (386, 188, 108, "#BE5A46", "#6E282C"),  # Oxblood door
        (574, 184, 98, "#A64838", "#254E3A"),   # Hunter green door
        (758, 186, 90, "#B85442", "#233658"),   # Deep navy door
    ]
    for idx, (hx, hw, hy, brick_col, door_col) in enumerate(houses):
        # Tall red-brick chimney stack w/ clay chimney pots + curling autumn smoke wisp!
        chx = hx + hw - 28 if idx % 2 == 0 else hx + 16
        c.rect("mid_architecture", chx, hy - 34, 16, 36, mix(brick_col, "#3A2220", 0.20))
        c.rect("mid_architecture", chx - 2, hy - 36, 20, 4.0, "#52322E")
        for px_c in (chx + 2, chx + 10):
            c.rect("mid_architecture", px_c, hy - 42, 4.2, 6.5, "#C86E4E")
        if idx in (1, 3):
            c.path("sky_haze", f"M{_r(chx + 6)},{_r(hy - 44)}Q{_r(chx + 18)},{_r(hy - 58)},{_r(chx + 34)},{_r(hy - 62)}Q{_r(chx + 22)},{_r(hy - 50)},{_r(chx + 6)},{_r(hy - 44)}Z", fill="#FFF2E8", a=0.38)

        # Slate roof slope + arched attic dormer!
        c.poly("mid_architecture", [(hx - 2, hy + 2), (hx + 10, hy - 14), (hx + hw - 10, hy - 14), (hx + hw + 2, hy + 2)], "#3C4652")
        dm_x = hx + hw * 0.5
        c.arch_win("mid_architecture", dm_x - 10, hy - 14, 20, 16, "#F4ECDC")
        c.arch_win("mid_architecture", dm_x - 7, hy - 11, 14, 12, "#323C48")
        c.arch_win("lit_night", dm_x - 6, hy - 10, 12, 10, "#FFD278", a=0.90)

        # Main aged Boston red-brick facade w/ lineless offset masonry patches!
        c.rect("mid_architecture", hx, hy, hw, gy - hy, grad=lin_grad(hx, hy, hx + hw, hy, mix(brick_col, "#FFE0C0", 0.08), mix(brick_col, "#3A2226", 0.16)))
        for bi in range(8):
            bx_p = hx + 10 + ((bi * 37 + idx * 19) % max(20, int(hw - 36)))
            by_p = hy + 10 + ((bi * 29 + idx * 11) % max(20, int(gy - hy - 44)))
            c.rect("mid_architecture", bx_p, by_p, 16, 4.6, mix(brick_col, "#FFE4CA", 0.16) if bi % 2 == 0 else mix(brick_col, "#3A1E1E", 0.16), a=0.45)

        # Crisp Federalist white cornice moulding
        c.cornice_dentils("mid_architecture", hx, hy - 1, hw, 4.6, "#EFE6D4", "#FFF8EC", "#4E2624")
        # Upper-floor shuttered Federalist windows
        win_y1 = hy + 16
        win_y2 = hy + 52
        for wx_off in (24, 82, 138):
            if wx_off + 24 < hw:
                _federal_window(c, hx + wx_off, win_y1, 20, 26)
                if win_y2 + 28 < gy - 46:
                    _federal_window(c, hx + wx_off, win_y2, 20, 26, bowed=(wx_off == 82))

        # Ground-floor arched fanlight entry door + granite stoop steps!
        dx = hx + 26 if idx % 2 == 0 else hx + hw - 60
        c.rect("mid_architecture", dx - 5, gy - 48, 38, 48, "#EDE4D4")
        c.rect("mid_architecture", dx, gy - 40, 28, 40, door_col)
        # Classical glowing fanlight transom arch above door
        c.path("mid_architecture", f"M{_r(dx)},{_r(gy - 41)}Q{_r(dx + 14)},{_r(gy - 53)},{_r(dx + 28)},{_r(gy - 41)}Z", fill="#343E4A")
        c.path("lit_night", f"M{_r(dx + 2)},{_r(gy - 42)}Q{_r(dx + 14)},{_r(gy - 51)},{_r(dx + 26)},{_r(gy - 42)}Z", fill="#FFD278", a=0.92)
        c.ellipse("mid_architecture", dx + 14, gy - 20, 1.8, 1.8, "#F2C854")  # brass knocker!
        # Granite entry steps
        c.rect("mid_architecture", dx - 6, gy - 6, 40, 6, "#C4BBB0")
        c.rect("mid_architecture", dx - 9, gy - 2, 46, 4, "#ABA298")

        # Ground-floor parlor bowed window beside entry door
        pwx = hx + hw - 64 if idx % 2 == 0 else hx + 24
        _federal_window(c, pwx, gy - 38, 30, 26, bowed=True)

        # Climbing fiery crimson & amber autumn BOSTON IVY spilling boldly across brick seam!
        if idx in (1, 3):
            for ox, oy, w_i, h_i, sd, col in [
                (4, hy + 28, 32, 22, 2, "#8C2C26"),
                (0, hy + 52, 28, 20, 5, "#C84A2C"),
                (8, hy + 72, 24, 18, 9, "#E48832"),
                (4, hy + 90, 20, 16, 13, "#B83A28"),
            ]:
                c.path("near_street", _scallop_cloud_path(hx + ox, oy, w_i, h_i, lobes=5, seed=sd + idx), fill=col)

        # Wrought-iron window box w/ evergreen ivy & cream autumn mums under bowed parlor window
        if idx in (0, 2, 4):
            c.rect("mid_architecture", pwx - 2, gy - 11, 34, 4.6, "#25272B", rx=0.6)
            c.ellipse("mid_architecture", pwx + 15, gy - 12.5, 13, 3.2, "#355E3D")
            for mx_f in (pwx + 6, pwx + 15, pwx + 24):
                c.ellipse("mid_architecture", mx_f, gy - 13.5, 2.6, 2.0, "#F6E8CC" if mx_f != pwx + 15 else "#E29438")


def _draw_acorn_cobbles_and_gaslamps(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # ===== Contrasting Red-Brick Sidewalk Verge + Acorn Street River-Stone Cobbles =====
    c.rect("ground_surface", 0, gy - 2, PLACE_VB_W, 20, grad=lin_grad(0, gy, 0, gy + 18, "#B45E4A", "#8E4434"))
    c.rect("ground_surface", 0, gy + 17, PLACE_VB_W, 4.0, "#C4BAB0")  # worn granite curb!
    c.rect("ground_surface", 0, gy + 21, PLACE_VB_W, 70, grad=lin_grad(0, gy + 21, 0, 320, "#9E948E", "#6B6262"))
    stone_palette = ["#B8ACA4", "#928782", "#A89B94", "#847976", "#C2B2A2", "#9D918C"]
    for row in range(5):
        ry = gy + 26 + row * 14.0
        rx = -10.0 + ((row * 23) % 28)
        idx = row * 17
        while rx < PLACE_VB_W + 24:
            rw = 14.0 + ((idx * 13) % 10) + row * 1.4
            rh = 5.4 + ((idx * 7) % 3) * 0.6 + row * 0.4
            col = stone_palette[idx % len(stone_palette)]
            c.ellipse("ground_surface", rx + rw * 0.5, ry, rw * 0.52, rh, col, a=0.74)
            c.ellipse("ground_surface", rx + rw * 0.42, ry - rh * 0.25, rw * 0.28, rh * 0.30, "#F4EBE0", a=0.22)
            rx += rw + 2.4
            idx += 1

    # Organic scattered fallen crimson & gold autumn maple leaves on cobbles & brick!
    for i in range(42):
        px = 24 + ((i * 89 + i * i * 7) % 912)
        py = gy + 4 + ((i * 31 + i * i * 5) % 68)
        col = "#D44834" if i % 3 == 0 else ("#E8A434" if i % 3 == 1 else "#A82C26")
        c.ellipse("ground_surface", px, py, 2.5 + (i % 2), 1.1, col, a=0.80)

    # ===== Three Flickering Copper Gaslamps aligned along party walls =====
    for lx in (202, 574, 758):
        _gaslamp(c, lx, gy + 14)


def build_beacon_hill() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        place_id="us/boston/beacon_hill",
        name="Beacon Hill",
        subtitle="Acorn Street · Gaslamps · Boston",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_state_house_peek(c)
    _draw_beacon_hill_row(c)
    _draw_acorn_cobbles_and_gaslamps(c)
    return c.to_scene_dict()
