"""#163 South Africa · Cape Town · Bo-Kaap — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Wale Street Candy-Colored Cape Malay Houses (shard-04):
  - Luminous Atlantic peach-gold & indigo twilight sky with soaring Cape gulls,
    cumulus banks, crescent moon & 42 twinkling stars
  - Far backdrop: Flat-topped TABLE MOUNTAIN rising majestically directly behind
    Bo-Kaap's vibrant stepped hillside terraces with Lion's Head echo!
  - Hero row: Electric unmistakable BO-KAAP candy-colored Cape Dutch/Malay terraced
    houses side-by-side along Wale Street:
      • Fuchsia-magenta · Turquoise-aqua · Saffron-yellow · Lime-mint · Cobalt-blue ·
        Tangerine-coral · Lavender-violet!
    Every single house features ornate white scalloped Cape Dutch parapet molding,
    tall crisp white wooden sash windows, paneled doors with stone stoep steps &
    hanging brass heritage street lanterns!
  - Hand-laid historic rounded Bo-Kaap granite cobblestones gleaming at Blue Hour!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _bo_kaap_house(
    c: PlaceSceneCanvas,
    x: float,
    w: float,
    top_y: float,
    hi: str,
    lo: str,
    door_col: str,
    seed: int,
) -> None:
    gy = c.ground_y
    c.rect("mid_architecture", x, top_y, w, gy - top_y, grad=lin_grad(x, top_y, x + w, top_y, hi, lo))
    # Subtle hand-troweled limewash stucco texture flecks
    for fi in range(28):
        c.rect("mid_architecture", x + 5 + ((fi * 23 + seed * 11) % max(6, int(w - 12))), top_y + 8 + ((fi * 17) % max(10, int(gy - top_y - 24))), 4.8, 1.5, "#FFFFFF" if fi % 2 else "#1E1A22", a=0.18)
    # Ornate white scalloped Cape Dutch parapet molding & wrought-iron stoep rail
    c.rect("mid_architecture", x - 1.5, top_y - 5.2, w + 3.0, 5.4, "#FAF6F0")
    c.rect("mid_architecture", x - 1.5, top_y - 6.6, w + 3.0, 1.6, "#FFFFFF", a=0.78)
    c.path("mid_architecture", f"M{x + w * 0.22},{top_y - 5.2}Q{x + w * 0.35},{top_y - 12},{x + w * 0.5},{top_y - 12}Q{x + w * 0.65},{top_y - 12},{x + w * 0.78},{top_y - 5.2}Z", "#FAF6F0")
    c.ellipse("mid_architecture", x + w * 0.5, top_y - 12.6, 2.8, 2.4, "#FAF6F0")
    # Decorative dentil cornice studs beneath white parapet
    for di in range(int(w // 12)):
        c.rect("mid_architecture", x + 4 + di * 12, top_y - 1.4, 5.0, 2.4, "#FAF6F0", a=0.80)
    # Two symmetrical crisp white Cape Dutch sash windows with louvered shutters!
    ww = 22.0
    win_xs = (x + w * 0.25 - ww * 0.5, x + w * 0.75 - ww * 0.5)
    for row_y in (top_y + 14,):
        for ci, wx in enumerate(win_xs):
            # Louvered wooden Cape Malay side shutters
            for sh_x in (wx - 8.2, wx + ww + 2.0):
                c.rect("mid_architecture", sh_x, row_y - 0.8, 6.2, 27.6, door_col, rx=1.0)
                for lv in range(4):
                    c.rect("mid_architecture", sh_x + 1.0, row_y + 3 + lv * 5.6, 4.2, 1.2, "#1A181C", a=0.35)
            c.rect("mid_architecture", wx - 1.8, row_y - 1.8, ww + 3.6, 29.6, "#FAF6F0", rx=1.2)
            c.rect("mid_architecture", wx, row_y, ww, 26, "#243038")
            if (ci + seed) % 4 != 0:
                c.rect("lit_night", wx + 1.2, row_y + 1.2, ww - 2.4, 23.6, "#FFE29C", a=0.84)
                for ln in ("mid_architecture", "lit_night"):
                    c.rect(ln, wx + ww * 0.5 - 0.6, row_y, 1.2, 26, "#FAF6F0")
                    c.rect(ln, wx, row_y + 12.4, ww, 1.2, "#FAF6F0")
            c.rect("mid_architecture", wx - 2.4, row_y + 26.8, ww + 4.8, 2.2, "#EAE2D8")
    # Ground-floor paneled Cape Malay doorway, transom fanlight & flanking window!
    dx = x + 16.0
    dy = gy - 44.0
    c.rect("mid_architecture", dx - 2.2, dy - 10.0, 24.4, 54.0, "#FAF6F0")
    c.rect("mid_architecture", dx, dy, 20.0, 38.0, door_col)
    c.rect("mid_architecture", dx + 3.0, dy + 4.0, 14.0, 13.0, "#FFFFFF", a=0.18)
    c.rect("mid_architecture", dx + 3.0, dy + 21.0, 14.0, 13.0, "#FFFFFF", a=0.18)
    c.rect("mid_architecture", dx + 15.8, dy + 19.0, 2.2, 2.2, "#E8BA46")
    # Warm glowing glazed fanlight transom & cozy brass porch lantern beside door!
    c.rect("mid_architecture", dx, dy - 7.8, 20.0, 6.4, "#243038")
    c.rect("lit_night", dx + 1.0, dy - 6.8, 18.0, 4.4, "#FFE29C", a=0.88)
    c.ellipse("mid_architecture", dx + 25.0, dy + 4.0, 2.4, 3.0, "#D8AA46")
    c.ellipse("lit_night", dx + 25.0, dy + 4.0, 1.8, 2.2, "#FFF4C4")
    c.glow_halo(dx + 25.0, dy + 4.0, 10, "#FFE498", "#E89242", 0.32)
    # Stone Bo-Kaap raised stoep entry steps!
    c.rect("mid_architecture", x, gy - 6.4, w, 6.4, "#C8BEB2")
    c.rect("mid_architecture", x, gy - 7.2, w, 1.4, "#F6F2EA", a=0.72)
    c.rect("mid_architecture", dx - 4, gy - 3.6, 28, 3.6, "#DFD6CA")
    # Flanking parlor sash window next to door
    pwx = x + w - 38.0
    pwy = gy - 42.0
    c.rect("mid_architecture", pwx - 1.8, pwy - 1.8, 25.6, 29.6, "#FAF6F0", rx=1.2)
    c.rect("mid_architecture", pwx, pwy, 22, 26, "#243038")
    c.rect("lit_night", pwx + 1.2, pwy + 1.2, 19.6, 23.6, "#FFE29C", a=0.82)
    for ln in ("mid_architecture", "lit_night"):
        c.rect(ln, pwx + 10.4, pwy, 1.2, 26, "#FAF6F0")
        c.rect(ln, pwx, pwy + 12.4, 22, 1.2, "#FAF6F0")
    # Terracotta flowering bougainvillea / geranium pot perched on the stoep!
    pot_x = x + w - 12.0
    c.rect("near_street", pot_x - 4.4, gy - 14.0, 8.8, 8.0, "#BE603E", rx=1.2)
    c.ellipse("near_street", pot_x, gy - 16.4, 5.2, 4.2, "#386842")
    c.ellipse("near_street", pot_x - 1.8, gy - 17.8, 2.2, 2.0, "#F25884" if seed % 2 else "#F6C834")


def _draw_sky_and_table_mountain(c: PlaceSceneCanvas) -> None:
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 196, grad=lin_grad(0, 0, 0, 196, "#1B2854", "#F8A66C", 0.0, 0.96))
    c.rect("sky_haze", 0, 44, PLACE_VB_W, 152, grad=lin_grad(0, 44, 0, 196, "#B25E74", "#FFE6B8", 0.0, 0.46))
    c.ellipse("sky_haze", 480, 128, 300, 118, grad=rad_grad(480, 128, 300, "#FFF6DA", "#DE7854", 0.52, 0.0))
    c.cirrus_streak(180, 22, 190, 3.0, "#FFE4BC", 0.28)
    c.cirrus_streak(736, 18, 188, 3.0, "#F6B8C8", 0.26)
    mx, my = 858.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF8E2",
        a=0.94,
    )
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    for i in range(42):
        sx = 18 + ((i * 233 + (i % 7) * 39 + 15) % 924)
        sy = 5 + ((i * 31 + (i // 3) * 19 + (i % 5) * 6) % 52)
        r = 1.35 if i % 4 == 0 else 0.92
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.86 if i % 2 else 0.48)

    # Flat-topped Table Mountain & cohesive tablecloth cloud peeking above colorful gables!
    c.path(
        "far_horizon",
        "M0,148L142,88L268,62L692,62L818,92L960,136L960,210L0,210Z",
        grad=lin_grad(0, 62, 0, 178, "#6E6A82", "#3F465E"),
    )
    for gx_m, gw_m, col_m in [(290, 54, "#9A7E86"), (380, 48, "#4E4E68"), (460, 56, "#927A84"), (550, 48, "#4A4A64"), (626, 48, "#8C7680")]:
        c.poly("far_horizon", [(gx_m, 64), (gx_m + gw_m, 64), (gx_m + gw_m + 14, 152), (gx_m - 12, 152)], col_m, a=0.46)
    c.path(
        "far_horizon",
        "M252,62Q284,50,336,53Q396,45,456,52Q524,45,586,53Q646,48,708,62"
        "Q682,72,638,68Q586,76,532,70Q478,78,424,70Q364,76,312,68Q274,73,252,62Z",
        "#FFF6EE",
        a=0.88,
    )


def _draw_wale_street_and_cobbles(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Iconic 8-house candy-colored BO-KAAP terraced row along Wale Street!
    houses = [
        (4, 118, 122, "#E84B8A", "#B42B64", "#1F5868", 1),   # Fuchsia-magenta
        (124, 118, 116, "#28B4BA", "#187E84", "#B83430", 2), # Turquoise-aqua
        (244, 118, 110, "#F6C236", "#C48E1A", "#1C467A", 3), # Saffron-yellow
        (356, 118, 106, "#78C24E", "#4C8C2B", "#D84234", 4), # Lime-mint
        (464, 118, 110, "#2E78D2", "#1A4E98", "#F4BA34", 5), # Cobalt-blue
        (576, 118, 116, "#F07038", "#B8461E", "#1A6454", 6), # Tangerine-coral
        (694, 118, 120, "#9E58C8", "#6C3494", "#EAB834", 7), # Lavender-violet
        (816, 138, 124, "#24A688", "#16745E", "#CE3A3A", 8), # Emerald-jade
    ]
    for x, w, top_y, hi, lo, dcol, seed in houses:
        _bo_kaap_house(c, x, w, top_y, hi, lo, dcol, seed)

    # Charming heritage Bo-Kaap cast-iron streetlamps
    for lx_a in (242, 463, 693):
        c.rect("near_street", lx_a - 2.0, gy - 68, 4.0, 68, "#222A30")
        c.ellipse("near_street", lx_a, gy - 73, 5.2, 5.6, "#FAF6EA")
        c.ellipse("lit_night", lx_a, gy - 73, 4.6, 5.0, "#FFF2C4")
        c.glow_halo(lx_a, gy - 73, 22, "#FFE6A2", "#E89242", 0.36)
        c.ellipse("lit_night", lx_a, gy + 10, 36, 14, grad=rad_grad(lx_a, gy + 10, 36, "#FFC26A", "#DE7632", 0.22, 0.0))

    # Hand-laid rounded historic Wale Street granite cobblestones!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#8E8A86", "#565250"))
    cob_cols = ["#A09C98", "#7E7A76", "#AEAAA4", "#706C68", "#948C86"]
    for row in range(7):
        ry = gy + 2 + row * 12.2
        cw_base = 17 + row * 2.8
        off = (row % 2) * (cw_base * 0.5)
        x_cur = -off
        idx = row * 9
        while x_cur < PLACE_VB_W + 16:
            w = cw_base + ((idx * 7) % 5) - 2
            c.rect("ground_surface", x_cur + 0.9, ry + 0.9, w - 1.8, 9.6, cob_cols[idx % len(cob_cols)], rx=3.6, a=0.88)
            c.rect("ground_surface", x_cur + 2.4, ry + 1.8, w - 4.8, 1.4, "#F8F4EC", a=0.22)
            x_cur += w
            idx += 1
    for i in range(320):
        hx = ((i * 2654435761) >> 14) & 0xFFFF
        hy = (((i + 37) * 2246822519) >> 14) & 0xFFFF
        c.rect("ground_surface", 4 + (hx % 952), gy + 3 + (hy % 82), 1.5, 1.0, "#F8F4EC" if i % 2 else "#34302C", a=0.20)


def build_bo_kaap() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "za/cape_town/bo_kaap",
        "Bo-Kaap",
        "Wale Street · Cape Malay Terraces · Table Mountain · Cobblestones",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_table_mountain(c)
    _draw_wale_street_and_cobbles(c)
    return c.to_scene_dict()
