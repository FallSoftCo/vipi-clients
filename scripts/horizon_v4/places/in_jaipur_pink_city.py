"""#170 India · Jaipur · Pink City — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Hawa Mahal (Palace of Winds) & Johari Bazaar (shard-04):
  - Warm royal rose-saffron-indigo Rajasthani dusk sky with soaring pigeons,
    soft layered cumulus banks, crescent moon & 56 twinkling stars
  - Hero monument: The unmistakable terracotta-pink honeycomb pyramid of
    HAWA MAHAL — 5 stepped tiers of curved scalloped jharokha lattice windows,
    delicate white lime-stucco piping, curved bangla roofs, crowned chhatri
    domes & stained-glass amber/emerald/ruby panes glowing at Blue Hour!
  - Flanking bazaar: Iconic Johari Bazaar uniform pink-sandstone colonnaded
    arcades, colorful block-print textile awnings, marigold toran garlands,
    brass hanging lanterns, wooden textile handcart & garlanded green/yellow
    auto-rickshaw parked along hand-laid Jaipur sandstone cobbles!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _chhatri(c: PlaceSceneCanvas, layer: str, cx: float, base_y: float, w: float, h: float) -> None:
    c.rect(layer, cx - w * 0.5, base_y - 2.6, w, 2.6, "#F6E8D8")
    for pf in (-0.38, -0.12, 0.12, 0.38):
        c.rect(layer, cx + w * pf - 0.9, base_y - h * 0.52, 1.8, h * 0.52, "#C46D5D")
    c.poly(
        layer,
        [(cx - w * 0.62, base_y - h * 0.48), (cx - w * 0.46, base_y - h * 0.56), (cx + w * 0.46, base_y - h * 0.56), (cx + w * 0.62, base_y - h * 0.48)],
        "#9A493E",
    )
    dy = base_y - h * 0.56
    c.path(
        layer,
        f"M{_r(cx - w * 0.42)},{_r(dy)}Q{_r(cx - w * 0.52)},{_r(dy - h * 0.34)},{_r(cx)},{_r(dy - h * 0.52)}"
        f"Q{_r(cx + w * 0.52)},{_r(dy - h * 0.34)},{_r(cx + w * 0.42)},{_r(dy)}Z",
        "#F4E0CC",
    )
    c.rect(layer, cx - 0.7, dy - h * 0.52 - 5.0, 1.4, 5.2, "#E2B24E")


def _jharokha_bay(
    c: PlaceSceneCanvas, cx: float, top_y: float, bw: float, bh: float, glow_col: str, lit_a: float
) -> None:
    # Sculpted curved-roof Rajasthani semi-octagonal projecting lattice window bay
    c.rect("mid_landmark", cx - bw * 0.5, top_y + 4, bw, bh - 4, "#DE8272")
    c.rect("mid_landmark", cx - bw * 0.52, top_y + 3, bw * 1.04, 2.0, "#F8ECDE")
    # Faceted shaded side planes for sculpted architectural depth
    c.rect("mid_landmark", cx - bw * 0.5, top_y + 5, bw * 0.24, bh - 5, "#B65B4E", a=0.72)
    c.rect("mid_landmark", cx + bw * 0.26, top_y + 5, bw * 0.24, bh - 5, "#F2B6A4", a=0.40)
    # Curved bangla canopy dome cap
    c.path(
        "mid_landmark",
        f"M{_r(cx - bw * 0.58)},{_r(top_y + 4.5)}Q{_r(cx)},{_r(top_y - 4.0)},{_r(cx + bw * 0.58)},{_r(top_y + 4.5)}Z",
        "#C86858",
    )
    c.path(
        "mid_landmark",
        f"M{_r(cx - bw * 0.54)},{_r(top_y + 4.2)}Q{_r(cx)},{_r(top_y - 2.6)},{_r(cx + bw * 0.54)},{_r(top_y + 4.2)}"
        f"L{_r(cx + bw * 0.44)},{_r(top_y + 4.8)}Q{_r(cx)},{_r(top_y - 0.8)},{_r(cx - bw * 0.44)},{_r(top_y + 4.8)}Z",
        "#F8ECDE",
        a=0.88,
    )
    # Stained-glass arched jali aperture glowing jewel tones at Blue Hour!
    aw, ah = bw * 0.44, bh * 0.56
    ay = top_y + bh * 0.28
    c.rect("mid_landmark", cx - aw * 0.5, ay + 2, aw, ah - 2, "#381E20")
    c.path("mid_landmark", f"M{_r(cx - aw * 0.5)},{_r(ay + 2.5)}Q{_r(cx)},{_r(ay - 2.5)},{_r(cx + aw * 0.5)},{_r(ay + 2.5)}Z", "#381E20")
    c.rect("lit_night", cx - aw * 0.40, ay + 2.8, aw * 0.80, ah - 3.6, glow_col, a=lit_a)
    c.rect("mid_landmark", cx - 0.45, ay + 2.2, 0.9, ah - 2.4, "#F8ECDE", a=0.72)
    c.rect("lit_night", cx - 0.45, ay + 2.2, 0.9, ah - 2.4, "#6A342E", a=0.80)


def _hawa_mahal(c: PlaceSceneCanvas, gy: float) -> None:
    cx = 480.0
    # Lower ground-floor arcade plinth (full width beneath honeycomb tiers)
    base_w = 404.0
    x0 = cx - base_w * 0.5
    c.rect("mid_landmark", x0, gy - 44, base_w, 44, grad=lin_grad(x0, gy - 44, x0, gy, "#D87868", "#A85246"))
    c.rect("mid_landmark", x0 - 4, gy - 47, base_w + 8, 4.0, "#F8EDE0")
    for ai in range(11):
        ax = x0 + 16 + ai * 34.5
        c.rect("mid_landmark", ax, gy - 32, 22, 32, "#341B1C")
        c.path("mid_landmark", f"M{_r(ax)},{_r(gy - 31)}Q{_r(ax + 11)},{_r(gy - 41)},{_r(ax + 22)},{_r(gy - 31)}Z", "#341B1C")
        c.rect("lit_night", ax + 3, gy - 29, 16, 26, "#FFCB70", a=0.44)
        c.path("mid_landmark", f"M{_r(ax - 1.4)},{_r(gy - 31)}Q{_r(ax + 11)},{_r(gy - 43)},{_r(ax + 23.4)},{_r(gy - 31)}L{_r(ax + 21.4)},{_r(gy - 30)}Q{_r(ax + 11)},{_r(gy - 39.5)},{_r(ax + 0.6)},{_r(gy - 30)}Z", "#F8ECDE", a=0.84)

    # Stepped pyramidal sandstone honeycomb tiers (Sharad, Ratan, Vichitra, Prakash & Hawa Mandirs!)
    tiers = [
        (384.0, gy - 47, 34.0, 9),
        (348.0, gy - 81, 32.0, 7),
        (288.0, gy - 113, 30.0, 5),
        (196.0, gy - 143, 28.0, 3),
    ]
    glows = ["#FFD378", "#FF9A68", "#74D4BC", "#FFE296"]
    for ti, (tw, y_bot, th, bays) in enumerate(tiers):
        y_top = y_bot - th
        tx0 = cx - tw * 0.5
        c.rect("mid_landmark", tx0, y_top, tw, th, grad=lin_grad(tx0, y_top, tx0 + tw, y_bot, "#E48D7A", "#BD6354"))
        # Iconic crisp white Jaipur lime-stucco stringcourses & eaves piping!
        c.rect("mid_landmark", tx0 - 3, y_top - 2.6, tw + 6, 3.2, "#F8ECDE")
        c.rect("mid_landmark", tx0 - 1.5, y_top + 0.6, tw + 3, 1.8, "#8F3F34")
        c.rect("mid_landmark", tx0 - 2, y_bot - 2.2, tw + 4, 2.2, "#F6E8D8")
        # Subtle white diamond stucco frieze along top cornice of every tier
        for di_h in range(int(tw // 12)):
            dx_h = tx0 + 6 + di_h * 12
            c.poly("mid_landmark", [(dx_h, y_top - 1.4), (dx_h + 2.0, y_top + 0.6), (dx_h, y_top + 2.4), (dx_h - 2.0, y_top + 0.6)], "#F8ECDE", a=0.68)
        # Row of richly packed projecting curved jharokha honeycomb lattice windows!
        span = tw - 28
        step = span / max(bays - 1, 1) if bays > 1 else 0
        for bi in range(bays):
            bx = (tx0 + 14 + bi * step) if bays > 1 else cx
            gcol = glows[(ti + bi) % len(glows)]
            _jharokha_bay(c, bx, y_top + 4, 24.0 if bays >= 7 else 26.0, th - 7.5, gcol, 0.72)
            # Fluted tiny white-piped arched niche between neighboring jharokha bays!
            if bi < bays - 1:
                nx = bx + step * 0.5
                c.rect("mid_landmark", nx - 5.5, y_top + 10, 11, th - 16, "#B85C4E", a=0.62)
                c.path("mid_landmark", f"M{_r(nx - 5.5)},{_r(y_top + 10.5)}Q{_r(nx)},{_r(y_top + 4.5)},{_r(nx + 5.5)},{_r(y_top + 10.5)}Z", "#B85C4E", a=0.62)
                c.rect("mid_landmark", nx - 3.6, y_top + 11.5, 7.2, th - 18.5, "#3E1F22", a=0.72)
                c.rect("lit_night", nx - 2.4, y_top + 13, 4.8, th - 21, glows[(ti + bi + 1) % len(glows)], a=0.45)
                c.rect("mid_landmark", nx - 0.5, y_top + 10, 1.0, th - 16, "#F8ECDE", a=0.58)
        # Flanking corner mini-chhatris on each stepped shoulder
        if ti < 3:
            _chhatri(c, "mid_landmark", tx0 + 8, y_top - 2.6, 15, 22)
            _chhatri(c, "mid_landmark", tx0 + tw - 8, y_top - 2.6, 15, 22)

    # Topmost curved bangla crown pavilion (Hawa Mandir!)
    top_base = gy - 171
    c.rect("mid_landmark", cx - 54, top_base - 20, 108, 20, "#DC806E")
    c.path(
        "mid_landmark",
        f"M{_r(cx - 64)},{_r(top_base - 17)}Q{_r(cx)},{_r(top_base - 36)},{_r(cx + 64)},{_r(top_base - 17)}"
        f"L{_r(cx + 58)},{_r(top_base - 13)}Q{_r(cx)},{_r(top_base - 28)},{_r(cx - 58)},{_r(top_base - 13)}Z",
        "#F8ECDE",
    )
    c.path(
        "mid_landmark",
        f"M{_r(cx - 58)},{_r(top_base - 16)}Q{_r(cx)},{_r(top_base - 32)},{_r(cx + 58)},{_r(top_base - 16)}Z",
        "#C86656",
    )
    for ci_t in range(3):
        _jharokha_bay(c, cx - 28 + ci_t * 28, top_base - 16, 18, 15, "#FFE088", 0.78)
    # Three golden kalash finials crowning the Hawa Mandir crest
    for fx_k, fh_k in [(cx - 20, 7), (cx, 11), (cx + 20, 7)]:
        c.rect("mid_landmark", fx_k - 0.9, top_base - 29 - fh_k, 1.8, fh_k, "#E4B852")
        c.ellipse("mid_landmark", fx_k, top_base - 29 - fh_k, 2.0, 2.0, "#F6D472")
    # Soft warm palace radiance halo at Blue Hour
    c.glow_halo(cx, gy - 110, 130, "#FFE096", "#E8823A", 0.14)


def _bazaar_wing(c: PlaceSceneCanvas, x: float, w: float, top_y: float, awc_list: list[str]) -> None:
    gy = c.ground_y
    # Iconic Johari Bazaar pink-terracotta arcaded shopfront
    c.rect("mid_architecture", x, top_y, w, gy - top_y, grad=lin_grad(x, top_y, x, gy, "#D97F6E", "#A65347"))
    c.rect("mid_architecture", x - 4, top_y - 4, w + 8, 5.0, "#F8EDE0")
    for ci in range(int(w // 12)):
        c.poly("mid_architecture", [(x + 2 + ci * 12, top_y - 4), (x + 6 + ci * 12, top_y - 9.0), (x + 10 + ci * 12, top_y - 4)], "#E4917E")
    # Delicate scalloped sandstone stucco cornice + vertical pilaster ribs
    c.rect("mid_architecture", x - 2, top_y + 1.2, w + 4, 2.0, "#8E4036")
    for pi_w in (x + 12, x + 88, x + 162, x + w - 16):
        c.rect("mid_architecture", pi_w, top_y + 4, 3.2, 46, "#F6E8D8", a=0.42)
    # Upper-floor stencil-trimmed Rajasthani windows with cusped hoods & corbel sills
    win_n = 3
    for wi in range(win_n):
        wx = x + 32 + wi * 82
        c.rect("mid_architecture", wx - 3, top_y + 12, 26, 28, "#F8EDE0", a=0.78)
        c.path("mid_architecture", f"M{wx - 5},{top_y + 12}Q{wx + 10},{top_y + 2},{wx + 25},{top_y + 12}Z", "#F8ECDE")
        c.path("mid_architecture", f"M{wx - 3},{top_y + 12}Q{wx + 10},{top_y + 4.5},{wx + 23},{top_y + 12}Z", "#C46656")
        c.rect("mid_architecture", wx, top_y + 14, 20, 24, "#341C1E")
        c.rect("lit_night", wx + 2, top_y + 16, 16, 20, "#FFD478", a=0.76)
        c.rect("mid_architecture", wx + 9.2, top_y + 14, 1.6, 24, "#F6E8D8", a=0.72)
        c.rect("lit_night", wx + 9.2, top_y + 14, 1.6, 24, "#6E3830", a=0.80)
        c.rect("mid_architecture", wx - 4, top_y + 38, 28, 3.2, "#9A4A3E")
        c.rect("mid_architecture", wx - 2, top_y + 41, 4.0, 3.5, "#78362E")
        c.rect("mid_architecture", wx + 18, top_y + 41, 4.0, 3.5, "#78362E")
        # Hanging colorful silk bandhani pennant fluttering beside window
        sc_f = awc_list[(wi + 1) % len(awc_list)]
        c.poly("mid_architecture", [(wx + 28, top_y + 14), (wx + 36, top_y + 14), (wx + 36, top_y + 30), (wx + 32, top_y + 25), (wx + 28, top_y + 30)], sc_f, a=0.85)
    # Ground-floor bazaar arcades with colorful block-print textile banners!
    arch_w = (w - 30) / 3.0
    for ai in range(3):
        ax = x + 9 + ai * (arch_w + 6)
        ay = top_y + 52
        ah = gy - ay
        c.rect("mid_architecture", ax, ay + 8, arch_w, ah - 8, "#2C1818")
        c.path("mid_architecture", f"M{_r(ax)},{_r(ay + 9)}Q{_r(ax + arch_w * 0.5)},{_r(ay - 5)},{_r(ax + arch_w)},{_r(ay + 9)}Z", "#2C1818")
        c.rect("lit_night", ax + 3, ay + 12, arch_w - 6, ah - 14, "#F0A84E", a=0.46)
        # Vibrant Rajasthani hanging cloth canopy awning
        c.scalloped_awning("mid_architecture", ax - 1, ay + 9, arch_w + 2, 8.5, 5, awc_list[ai % len(awc_list)], "#FAF0E0", "#2A1614")
        # Draped marigold toran garlands across every bazaar archway!
        for gi_m in range(7):
            t = gi_m / 6.0
            mx_f = ax + 3 + t * (arch_w - 6)
            my_f = ay + 19 + 4.8 * (1.0 - abs(t - 0.5) * 2.0)
            c.ellipse("mid_architecture", mx_f, my_f, 1.9, 1.9, "#F49A24" if gi_m % 2 == 0 else "#F8CA2E")
        # Hanging brass shop lantern
        lx_s = ax + arch_w * 0.5
        c.ellipse("lit_night", lx_s, ay + 24, 2.5, 3.5, "#FFF2C0", a=0.92)
        c.glow_halo(lx_s, ay + 24, 12, "#FFE494", "#E88A2C", 0.32)
        # Shop display shelves of folded sarees/bandhani silk
        for si_s in range(4):
            scol = ["#D83B5E", "#F09C24", "#247488", "#683668"][(ai + si_s) % 4]
            c.rect("mid_architecture", ax + 6 + si_s * 12, gy - 12, 9.5, 10, scol, a=0.88)
            c.rect("lit_night", ax + 6 + si_s * 12, gy - 12, 9.5, 10, scol, a=0.58)
    _chhatri(c, "mid_architecture", x + w * 0.5, top_y - 4, 26, 36)


def _auto_rickshaw(c: PlaceSceneCanvas, x: float, gy: float) -> None:
    # Iconic Indian green-and-yellow three-wheeled auto-rickshaw adorned with marigolds!
    c.ellipse("near_street", x + 28, gy + 1.5, 30, 3.2, "#2A1816", a=0.32)
    # Body lower emerald green tub + upper sunny yellow hood
    c.poly("near_street", [(x + 4, gy - 8), (x + 6, gy - 22), (x + 52, gy - 22), (x + 56, gy - 8)], "#1D784E")
    c.rect("near_street", x + 4, gy - 11, 52, 3.5, "#F2B824")
    c.path("near_street", f"M{x + 8},{gy - 22}Q{x + 12},{gy - 40},{x + 30},{gy - 40}L{x + 48},{gy - 38}Q{x + 54},{gy - 32},{x + 52},{gy - 22}Z", "#F2BE2E")
    c.path("near_street", f"M{x + 12},{gy - 22}L{x + 16},{gy - 36}L{x + 28},{gy - 36}L{x + 26},{gy - 22}Z", "#263638", a=0.82)
    c.rect("near_street", x + 31, gy - 35, 16, 13, "#2A2426", a=0.72)
    # Glowing round headlamp & marigold garland draped over bumper!
    c.ellipse("lit_night", x + 5.5, gy - 16, 2.8, 3.2, "#FFF6C8", a=0.95)
    c.glow_halo(x + 5.5, gy - 16, 18, "#FFE694", "#F2A832", 0.34)
    for mi in range(5):
        c.ellipse("near_street", x + 7 + mi * 3.0, gy - 22 + (1.5 if mi % 2 else 0), 1.8, 1.8, "#F48A1E" if mi % 2 else "#F8C828")
    # Front and rear rubber wheels with pale hubs
    for wx_r in (x + 12, x + 45):
        c.ellipse("near_street", wx_r, gy - 5.5, 6.2, 6.2, "#242228")
        c.ellipse("near_street", wx_r, gy - 5.5, 2.6, 2.6, "#D6CEBE")


def _textile_cart(c: PlaceSceneCanvas, x: float, gy: float) -> None:
    # Wooden Johari Bazaar vendor handcart piled high with rolled bandhani silk bolts
    c.rect("near_street", x, gy - 18, 48, 6, "#885432")
    c.rect("near_street", x + 4, gy - 12, 4, 9, "#6E4224")
    c.rect("near_street", x + 40, gy - 12, 4, 9, "#6E4224")
    c.ellipse("near_street", x + 12, gy - 7.5, 7.5, 7.5, "#5A3620")
    c.ellipse("near_street", x + 12, gy - 7.5, 5.2, 5.2, "#B88456")
    c.ellipse("near_street", x + 36, gy - 7.5, 7.5, 7.5, "#5A3620")
    c.ellipse("near_street", x + 36, gy - 7.5, 5.2, 5.2, "#B88456")
    for ri, col in enumerate(["#D83B68", "#F2A822", "#1C7A82", "#8E346E", "#E45A32", "#3A8854"]):
        rx_c = x + 6 + (ri % 4) * 9.5
        ry_c = gy - 23 - (ri // 4) * 6.5
        c.ellipse("near_street", rx_c, ry_c, 5.2, 3.8, col)
        c.ellipse("near_street", rx_c, ry_c, 2.0, 1.4, "#F8ECDE", a=0.55)


def _draw_sky_and_street(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Royal Rajasthani rose-saffron-indigo sunset sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#22245C", "#F69A5E", 0.0, 0.96))
    c.rect("sky_haze", 0, 58, PLACE_VB_W, 140, grad=lin_grad(0, 58, 0, 198, "#BE5A74", "#FFE2A2", 0.0, 0.42))
    c.ellipse("sky_haze", 730, 108, 134, 134, grad=rad_grad(730, 108, 134, "#FFF4D4", "#F28656", 0.36, 0.0))
    c.cirrus_streak(180, 26, 200, 3.0, "#F8D6BC", 0.28)
    c.cirrus_streak(760, 22, 190, 3.0, "#F0B8C8", 0.26)
    c.cumulus_bank(216, 48, 152, 13, "#624070", "#C87286", "#FFE4B2", a=0.38, seed=29)
    c.cumulus_bank(748, 46, 160, 13, "#563868", "#BA6678", "#FCD6A4", a=0.38, seed=71)
    # Flock of Pink City courtyard pigeons wheeling across Hawa Mahal
    for bx, by, sc in [(296, 62, 0.92), (318, 54, 0.80), (338, 66, 0.72), (618, 58, 0.90), (638, 66, 0.76), (656, 56, 0.68)]:
        c.path("sky_haze", f"M{_r(bx - 7 * sc)},{_r(by)}Q{_r(bx - 3 * sc)},{_r(by - 3.6 * sc)},{_r(bx)},{_r(by - 0.5 * sc)}Q{_r(bx + 3 * sc)},{_r(by - 3.6 * sc)},{_r(bx + 7 * sc)},{_r(by)}Q{_r(bx + 3 * sc)},{_r(by - 1.5 * sc)},{_r(bx)},{_r(by + 1.0 * sc)}Q{_r(bx - 3 * sc)},{_r(by - 1.5 * sc)},{_r(bx - 7 * sc)},{_r(by)}Z", "#382846", a=0.66)
    mx, my = 868.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    for i in range(56):
        sx = 16 + ((i * 233 + (i % 7) * 39 + 15) % 928)
        sy = 5 + ((i * 31 + (i // 3) * 19 + (i % 5) * 6) % 52)
        c.ellipse("lit_night", sx, sy, 1.35 if i % 4 == 0 else 0.92, 1.35 if i % 4 == 0 else 0.92, "#FFF6DA", a=0.86 if i % 2 else 0.48)

    # Distant Nahargarh Ridge silhouette framing behind Pink City rooftops
    c.path("far_horizon", "M0,180L0,136Q140,104,280,122Q440,144,610,118Q790,98,960,128L960,180Z", "#7D585E", a=0.78)
    c.path("far_horizon", "M0,180L0,154Q170,134,340,150Q560,162,760,138Q880,126,960,140L960,180Z", "#5E404A", a=0.84)

    # Hero Landmark: Hawa Mahal ("Palace of Winds") dead-center!
    _hawa_mahal(c, gy)

    # Flanking Johari Bazaar pink-sandstone wings!
    _bazaar_wing(c, 8, 250, 122, ["#1C7A82", "#D84838", "#E89E28"])
    _bazaar_wing(c, 702, 250, 122, ["#783668", "#D86A2C", "#246A62"])

    # Overhead festoon marigold garlands strung between bazaar wings and street lamps!
    for x0, x1 in [(258, 290), (670, 702)]:
        for mi in range(5):
            t = (mi + 0.5) / 5.0
            c.ellipse("near_street", x0 + (x1 - x0) * t, 174 + 7.5 * (1.0 - abs(t - 0.5) * 2.0), 2.3, 2.3, "#F49A24" if mi % 2 else "#F8CA2E")

    # Ornate cast-iron Jaipur heritage streetlamps flanking Hawa Mahal plaza
    for lx_p in (276, 684):
        c.rect("near_street", lx_p - 2.0, gy - 54, 4.0, 54, "#3A2628")
        c.rect("near_street", lx_p - 5.0, gy - 8, 10.0, 8, "#5A3834")
        c.rect("near_street", lx_p - 10, gy - 52, 20, 2.2, "#3A2628")
        for dx_l in (-8.5, 8.5):
            c.ellipse("lit_night", lx_p + dx_l, gy - 46, 3.0, 3.8, "#FFF4C4", a=0.95)
            c.glow_halo(lx_p + dx_l, gy - 46, 16, "#FFE290", "#E8862C", 0.34)

    # Marigold garlands festooning Hawa Mahal's ground arcade arches!
    for ai_g in range(11):
        ax_g = 278 + 16 + ai_g * 34.5
        for mi in range(3):
            c.ellipse("near_street", ax_g + 4 + mi * 7.0, gy - 32 + (2.5 if mi == 1 else 0), 1.9, 1.9, "#F49A24" if mi % 2 == 0 else "#F8CA2E")
    # Signature street-level storytelling: garlanded auto-rickshaw & bandhani textile cart!
    _auto_rickshaw(c, 314, gy - 1)
    _textile_cart(c, 594, gy - 1)
    # Terracotta flowering bougainvillea planters framing the plaza corners
    for px_pl in (264, 696):
        c.rect("near_street", px_pl - 6.0, gy - 10, 12.0, 10, "#B45638")
        c.rect("near_street", px_pl - 7.0, gy - 12, 14.0, 2.4, "#8E4028")
        c.ellipse("near_street", px_pl, gy - 17, 9.0, 6.5, "#2C6238")
        for bi_p in range(5):
            c.ellipse("near_street", px_pl - 5 + bi_p * 2.5, gy - 18 + (bi_p % 2) * 3.0, 2.0, 1.7, "#E03F6E" if bi_p % 2 else "#F47B96")

    # Hand-laid pink-sandstone & cream Johari Bazaar cobble street foreground!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#AC6A5C", "#6E423A"))
    row_ys = [gy, gy + 13, gy + 29, gy + 49, gy + 72, 320]
    for ri in range(len(row_ys) - 1):
        y0, y1 = row_ys[ri], row_ys[ri + 1]
        cols = 18 - ri
        step = PLACE_VB_W / cols
        off = (ri % 2) * (step * 0.45)
        for ci in range(-1, cols + 1):
            hx = (((ri * 17 + ci) * 2654435761) >> 14) & 0xFFFF
            sx0 = ci * step + off
            tone = ["#BA7464", "#A45E52", "#C68270", "#96544A", "#D49B86"][hx % 5]
            c.poly(
                "ground_surface",
                [(sx0 + 1.2, y0 + 1.1), (sx0 + step - 1.2, y0 + 1.1), (sx0 + step + 1.8, y1 - 1.1), (sx0 - 1.2, y1 - 1.1)],
                tone,
                a=0.78,
            )
    # Fine red-sandstone dust grit flecks via Knuth hash
    for gi in range(520):
        hx = ((gi * 2654435761) >> 14) & 0xFFFF
        hy = (((gi + 163) * 2246822519) >> 14) & 0xFFFF
        c.rect("ground_surface", 4 + (hx % 952), gy + 2 + (hy % 84), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#F6E2CE" if gi % 2 else "#4E2A26", a=0.28)
    # Warm dusk glow pools thrown onto pink-sandstone cobbles from bazaar & rickshaw
    for lx_p in (133, 276, 480, 684, 827):
        c.ellipse("ground_surface", lx_p, gy + 18, 52, 11, grad=rad_grad(lx_p, gy + 18, 52, "#F6C06C", "#6E423A", 0.24, 0.0))


def build_pink_city() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "in/jaipur/pink_city",
        "Pink City",
        "Hawa Mahal · Johari Bazaar · Sandstone Arcades · Auto-Rickshaw",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_street(c)
    return c.to_scene_dict()
