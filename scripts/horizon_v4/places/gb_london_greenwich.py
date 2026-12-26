"""#116 London · Greenwich — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Royal Observatory, Naval College & Cutty Sark (shard-03):
  - Luminous Thames estuary dusk sky transitioning from twilight slate-indigo
    to warm peach-gold horizon glow, cumulus banks, cirrus streaks, crescent
    moon & twinkling stars at Blue Hour
  - Rolling emerald Greenwich Park hillside crowned by Flamsteed House & the
    Royal Observatory dome with its iconic red rooftop Time Ball mast and
    delicate Prime Meridian beam descending the slope at Blue Hour
  - Hero architectural centerpiece: Sir Christopher Wren's Old Royal Naval
    College with symmetrical twin Portland-stone baroque domes, colonnaded
    riverside wings & glowing lantern cupolas framing the Palladian Queen's House
  - Shimmering River Thames reflecting the twin domes strictly above the granite
    parapet, paired with the towering 3-masted Cutty Sark tea clipper moored on
    its bright brass-glass dry-dock cradle
  - Flanking Greenwich Village Georgian brick bookshop/tea room & slate-blue
    maritime clockmaker/antiques bow window with crisp sash mullions
  - Foreground: Gleaming engraved brass Prime Meridian strip (0 deg 00' 00")
    cutting across the hand-laid Yorkstone Thames promenade, ornate Victorian
    pier lamps casting warm cones & sculpted Greenwich Park oaks
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_sky_hill_and_observatory(c: PlaceSceneCanvas) -> None:
    c.rect(
        "sky_haze",
        0,
        0,
        PLACE_VB_W,
        196,
        grad=lin_grad(0, 0, 0, 196, "#1C2E4C", "#F0B688", 0.0, 0.96),
    )
    c.rect(
        "sky_haze",
        0,
        54,
        PLACE_VB_W,
        142,
        grad=lin_grad(0, 54, 0, 196, "#A66E7C", "#FFE4B4", 0.0, 0.34),
    )
    c.ellipse(
        "sky_haze",
        480,
        122,
        252,
        104,
        grad=rad_grad(480, 122, 252, "#FFF4D2", "#DC8866", 0.44, 0.0),
    )
    c.cirrus_streak(186, 20, 178, 2.8, "#FFE6CC", 0.25)
    c.cirrus_streak(736, 22, 188, 3.0, "#ECC4D4", 0.26)
    c.cumulus_bank(304, 40, 146, 13, "#5C628A", "#C48C94", "#FADCB4", a=0.38, seed=21)
    c.cumulus_bank(676, 36, 158, 14, "#50587E", "#B6828E", "#F6D0AC", a=0.38, seed=44)
    mx, my = 864.0, 26.0
    c.path(
        "sky_haze",
        f"M{_r(mx - 3.5)},{_r(my - 6.4)}Q{_r(mx + 5.6)},{_r(my)},{_r(mx - 3.5)},{_r(my + 6.4)}"
        f"Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.5)},{_r(my - 6.4)}Z",
        "#FFF6DC",
        a=0.92,
    )
    c.glow_halo(mx, my, 16, "#FFF2C8", "#E6B478", 0.26)
    for i in range(30):
        sx = 20 + ((i * 233 + (i % 5) * 41 + 17) % 920)
        sy = 6 + ((i * 37 + (i // 3) * 19 + (i % 7) * 5) % 48)
        r = 1.3 if i % 3 == 0 else 0.95
        c.ellipse("lit_night", sx, sy, r, r, "#FFF6DA", a=0.80 if i % 2 else 0.46)

    # Rolling emerald Greenwich Park hillside rising behind the Naval College
    c.path(
        "far_horizon",
        "M210,186Q320,118,480,104Q640,118,752,186Z",
        grad=lin_grad(480, 104, 480, 186, "#4D7856", "#2A4B38"),
    )
    c.path("far_horizon", "M210,186Q310,136,410,148Q540,126,752,186Z", "#3B6446", a=0.72)
    # Winding pale-gravel Greenwich Park footpath descending Observatory Hill
    c.path("far_horizon", "M478,106Q462,126,486,140Q504,154,478,176L486,176Q514,154,492,138Q470,124,484,106Z", "#C8BEA6", a=0.45)
    # Soft parkland hedgerow & tree crowns tucked across Greenwich Park slope
    for i in range(52):
        tx_p = 236 + ((i * 29 + (i // 4) * 11) % 484)
        ty_p = 124 + ((i * 13) % 42)
        c.ellipse("far_horizon", tx_p, ty_p, 10 + (i % 4) * 2.5, 6.8, "#2C5238" if i % 3 == 0 else ("#396A45" if i % 2 else "#508254"), a=0.84)
        if i % 3 == 0:
            c.ellipse("far_horizon", tx_p - 2, ty_p - 2.4, 5.2, 3.0, "#7AA86E", a=0.42)

    # Iconic ROYAL OBSERVATORY GREENWICH (Flamsteed House) crowning the hill at cx=480!
    ox, oy = 480.0, 104.0
    # Warm red-brick & Portland-stone Flamsteed House block
    c.rect("far_horizon", ox - 28, oy - 24, 56, 26, "#A24C40")
    c.rect("far_horizon", ox - 30, oy - 26, 60, 3.2, "#EFE6D2")
    for wx_o in (ox - 20, ox - 8, ox + 4, ox + 16):
        c.rect("far_horizon", wx_o, oy - 16, 5.2, 8.5, "#28323C")
        c.rect("lit_night", wx_o + 0.7, oy - 15.2, 3.8, 6.8, "#FFE29C", a=0.78)
    # Verdigris-copper Great Equatorial telescope dome beside Flamsteed House
    c.rect("far_horizon", ox + 28, oy - 18, 22, 18, "#D8CEBC")
    c.path("far_horizon", f"M{ox + 26},{oy - 18}Q{ox + 39},{oy - 36},{ox + 52},{oy - 18}Z", "#4A726B")
    c.rect("far_horizon", ox + 37.5, oy - 30, 3.2, 12, "#243636", a=0.65)
    # Iconic slender rooftop mast with RED TIME BALL (drops daily at 13:00!)
    c.rect("far_horizon", ox - 1.0, oy - 54, 2.0, 28, "#38383E")
    c.ellipse("far_horizon", ox, oy - 44, 4.6, 4.6, "#C82C32")
    c.rect("far_horizon", ox - 5.2, oy - 55, 10.4, 2.0, "#38383E")
    # Subtle iconic glowing green Prime Meridian laser beam at Blue Hour!
    c.poly("lit_night", [(ox - 1.6, oy - 26), (ox + 1.6, oy - 26), (ox + 2.8, 12), (ox - 2.8, 12)], "#6EF4B2", a=0.14)
    c.rect("lit_night", ox - 0.6, 16, 1.2, oy - 42, "#8EFFC6", a=0.52)

    # Shimmering River Thames (strictly above embankment parapet at gy-16 = 216)
    c.rect("mid_water", 0, 186, PLACE_VB_W, 46, grad=lin_grad(0, 186, 0, 232, "#264D64", "#152F40"))
    for gi in range(56):
        gx_w = 228 + ((gi * 49) % 504)
        gy_w = 197 + ((gi * 5) % 16)
        c.rect("mid_water", gx_w, gy_w, 11 + (gi % 4) * 5, 1.2, "#C4DCE8" if gi % 2 else "#FFE09E", a=0.34)
        c.rect("lit_night", gx_w + 1.5, gy_w, 9 + (gi % 3) * 5, 1.1, "#FFD47E", a=0.34)
    # Soft golden twin-dome reflections on Thames water
    for dx_r in (348, 558):
        for ry_r, rw_r in [(199, 24), (202, 18), (205, 14), (208, 10)]:
            c.rect("lit_night", dx_r - rw_r * 0.5, ry_r, rw_r, 1.5, "#FFE098", a=0.34)


def _draw_naval_college_and_queens_house(c: PlaceSceneCanvas) -> None:
    # Quiet white Palladian Queen's House nestled centered between Wren's twin domes
    qx, qy, qw = 432.0, 154.0, 96.0
    c.rect("mid_landmark", qx, qy, qw, 32, grad=lin_grad(qx, qy, qx, qy + 32, "#F6F2EA", "#D8D0C2"))
    c.rect("mid_landmark", qx - 2, qy - 3, qw + 4, 3.6, "#FAF6EE")
    for wi_q in range(7):
        wx_q = qx + 8 + wi_q * 12
        c.rect("mid_landmark", wx_q, qy + 8, 6.2, 10.5, "#2C3846")
        if wi_q % 2 == 0:
            c.rect("lit_night", wx_q + 0.8, qy + 8.8, 4.6, 8.8, "#FFE29C", a=0.72)

    # Sir Christopher Wren's OLD ROYAL NAVAL COLLEGE — Twin Symmetrical Baroque Domes!
    for dx_c, is_left in [(348.0, True), (558.0, False)]:
        # Colonnaded Portland-stone riverside wing extending outward
        wx_0 = dx_c - 78.0 if is_left else dx_c - 28.0
        ww_0 = 106.0
        c.rect("mid_landmark", wx_0, 146, ww_0, 42, grad=lin_grad(wx_0, 146, wx_0, 188, "#EFE7D6", "#BFAEA0"))
        c.rect("mid_landmark", wx_0 - 2, 143, ww_0 + 4, 3.8, "#FAF4E6")
        # Classical twin-column colonnade bays + parapet balustrade balusters + lower arcade
        for ci in range(8):
            cx_col = wx_0 + 6 + ci * 13.0
            c.rect("mid_landmark", cx_col, 150, 3.2, 34, "#FAF4E6", a=0.88)
            c.rect("mid_landmark", cx_col - 0.8, 148, 4.8, 2.2, "#EFE6D4")
            if ci < 7:
                c.rect("mid_landmark", cx_col + 4.4, 154, 6.8, 12, "#2A3642")
                c.rect("mid_landmark", cx_col + 4.4, 170, 6.8, 8.5, "#34424E", a=0.80)
                if (ci + (0 if is_left else 1)) % 2 == 0:
                    c.rect("lit_night", cx_col + 5.2, 154.8, 5.2, 10.4, "#FFE29C", a=0.76)
        for bi_p in range(18):
            c.rect("mid_landmark", wx_0 + 4 + bi_p * 5.6, 139.5, 2.0, 3.6, "#FAF4E6", a=0.82)
        c.rect("mid_landmark", wx_0 - 1, 138.2, ww_0 + 2, 1.5, "#EFE6D4")

        # Towering octagonal Baroque drum & colonnaded peristyle under each dome
        c.rect("mid_landmark", dx_c - 24, 118, 48, 28, grad=lin_grad(dx_c - 24, 118, dx_c + 24, 118, "#F4ECDC", "#C2B6A4"))
        c.rect("mid_landmark", dx_c - 26, 115, 52, 3.4, "#FAF6EC")
        c.rect("mid_landmark", dx_c - 26, 143, 52, 3.4, "#FAF6EC")
        for di in range(5):
            dcx = dx_c - 18 + di * 9.0
            c.rect("mid_landmark", dcx - 1.2, 119, 2.4, 24, "#FCF8F0")
            if di < 4:
                c.rect("mid_landmark", dcx + 2.0, 122, 4.6, 16, "#2C3846")
                c.rect("lit_night", dcx + 2.6, 122.8, 3.4, 14.4, "#FFE4A2", a=0.76)
        # Sculpted lead-and-slate baroque dome curve + gilded cupola lantern!
        c.path(
            "mid_landmark",
            f"M{dx_c - 24},115Q{dx_c - 22},84,{dx_c},80Q{dx_c + 22},84,{dx_c + 24},115Z",
            grad=lin_grad(dx_c - 24, 80, dx_c + 24, 115, "#8EA0AA", "#445460"),
        )
        # Subtle vertical dome lead ribbing
        for rb in (-12, 0, 12):
            c.path("mid_landmark", f"M{dx_c + rb},115Q{dx_c + rb * 0.55},92,{dx_c},81", "#B8C8D2", a=0.35)
        # Golden baroque cupola lantern perched atop each dome
        c.rect("mid_landmark", dx_c - 5.2, 68, 10.4, 12.5, "#EFE6D4")
        c.rect("lit_night", dx_c - 3.6, 70, 7.2, 8.2, "#FFF2BE", a=0.90)
        c.glow_halo(dx_c, 74, 14, "#FFE6A2", "#E89E52", 0.28)
        c.poly("mid_landmark", [(dx_c - 6.2, 68), (dx_c, 58), (dx_c + 6.2, 68)], "#546874")
        c.ellipse("mid_landmark", dx_c, 57, 1.8, 1.8, "#E8C468")


def _draw_cutty_sark(c: PlaceSceneCanvas) -> None:
    # Iconic 3-masted CUTTY SARK tea clipper resting in its dry-dock cradle on right pier (x=612..736)
    cx, hull_y = 674.0, 196.0
    # Raised glass-and-brass illuminated dry-dock plinth
    c.rect("near_street", cx - 58, hull_y + 6, 116, 16, "#2C4C5A")
    c.rect("lit_night", cx - 54, hull_y + 9, 108, 10, "#9CE4E8", a=0.32)
    # Sleek black-and-copper clipper hull with pointed bowsprit
    c.poly("near_street", [(cx - 50, hull_y - 4), (cx + 46, hull_y - 4), (cx + 58, hull_y - 12), (cx + 42, hull_y + 10), (cx - 42, hull_y + 10)], "#1E2228")
    c.rect("near_street", cx - 44, hull_y + 4, 88, 3.2, "#B86E42")
    c.rect("near_street", cx - 46, hull_y - 3, 92, 1.8, "#E2C070")
    # Graceful bowsprit projecting toward the Thames
    c.poly("near_street", [(cx + 46, hull_y - 5), (cx + 76, hull_y - 22), (cx + 74, hull_y - 20), (cx + 44, hull_y - 3)], "#6A4B34")
    # 3 towering raked masts with horizontal yards & delicate furled cream sails (on near_street!)
    for mx_s, mh_s in [(cx - 26, 78), (cx, 96), (cx + 24, 72)]:
        c.poly("near_street", [(mx_s - 1.4, hull_y - 4), (mx_s + 1.4, hull_y - 4), (mx_s + 0.6 - 2, hull_y - mh_s), (mx_s - 0.6 - 2, hull_y - mh_s)], "#7A583E")
        for yf, yw in [(0.32, 34), (0.58, 28), (0.82, 20)]:
            sy_y = hull_y - mh_s * yf
            sx_c = mx_s - 2 * yf
            c.rect("near_street", sx_c - yw * 0.5, sy_y, yw, 1.8, "#5A402C")
            # Furled cream canvas sail bundle resting under yard
            c.rect("near_street", sx_c - yw * 0.44, sy_y + 1.6, yw * 0.88, 2.8, "#F2EAE0", rx=1.2)
    # Delicate lineless clipper rigging stays & warm glowing deck lanterns
    for x0, y0, x1, y1 in [
        (cx - 28, hull_y - 76, cx - 2, hull_y - 95),
        (cx - 2, hull_y - 95, cx + 22, hull_y - 70),
        (cx + 22, hull_y - 70, cx + 74, hull_y - 22),
        (cx - 28, hull_y - 76, cx - 48, hull_y - 4),
        (cx - 2, hull_y - 95, cx - 24, hull_y - 4),
        (cx + 22, hull_y - 70, cx + 44, hull_y - 4),
    ]:
        c.poly("near_street", [(x0, y0), (x0 + 0.9, y0), (x1 + 0.9, y1), (x1, y1)], "#8C7866", a=0.62)
    for dlx in (cx - 32, cx - 8, cx + 16, cx + 38):
        c.ellipse("near_street", dlx, hull_y - 5.5, 2.0, 2.0, "#FFEAB0")
        c.ellipse("lit_night", dlx, hull_y - 5.5, 2.2, 2.2, "#FFE498", a=0.92)
    # Red maritime ensign pennant flying from main mast
    c.poly("near_street", [(cx - 2, hull_y - 96), (cx + 12, hull_y - 94), (cx - 2, hull_y - 90)], "#C42E36")


def _draw_flanking_greenwich_village(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # LEFT: Georgian cream-stucco Greenwich Bookshop & Tea Room (x=6..218)
    lx, lw, ltop = 6.0, 212.0, 82.0
    c.rect("mid_architecture", lx, ltop, lw, gy - ltop, grad=lin_grad(lx, ltop, lx + lw, ltop, "#F0E6D2", "#CCC0A8"))
    for fi in range(56):
        c.rect("mid_architecture", lx + 6 + ((fi * 29) % 198), ltop + 10 + ((fi * 17) % 120), 4.0, 1.3, "#FFF9EE" if fi % 2 else "#9A8E7E", a=0.26)
    c.poly("mid_architecture", [(lx - 2, ltop), (lx + 12, ltop - 22), (lx + lw - 12, ltop - 22), (lx + lw + 2, ltop)], grad=lin_grad(lx, ltop - 22, lx, ltop, "#546272", "#343E4A"))
    for ch_x in (lx + 24, lx + lw - 38):
        c.rect("mid_architecture", ch_x, ltop - 34, 14, 13, "#C6BA9E")
        c.rect("mid_architecture", ch_x + 2, ltop - 39, 3.4, 5.5, "#B6644A")
        c.rect("mid_architecture", ch_x + 8.6, ltop - 39, 3.4, 5.5, "#B6644A")
    c.cornice_dentils("mid_architecture", lx - 2, ltop - 3, lw + 4, 6.0, "#FAF4E8", "#FFFDF6", "#9E9282")
    for wy_l in (ltop + 16, ltop + 54):
        for wx_l in (lx + 20, lx + 86, lx + 150):
            c.rect("mid_architecture", wx_l - 2, wy_l - 2, 40, 32, "#FAF6EC")
            c.rect("mid_architecture", wx_l, wy_l, 36, 28, "#223240")
            c.rect("lit_night", wx_l + 1.4, wy_l + 1.4, 33.2, 25.2, "#FFE29C", a=0.78)
            for ln in ("mid_architecture", "lit_night"):
                c.rect(ln, wx_l + 17.2, wy_l, 1.5, 28, "#362822")
                c.rect(ln, wx_l, wy_l + 13, 36, 1.3, "#362822")
    c.rect("mid_architecture", lx + 8, gy - 58, lw - 16, 58, "#386456")
    c.rect("mid_architecture", lx + 14, gy - 50, lw - 28, 36, "#544032")
    c.rect("lit_night", lx + 14, gy - 50, lw - 28, 36, "#FFD888", a=0.78)
    for ln in ("mid_architecture", "lit_night"):
        c.rect(ln, lx + 14, gy - 14, lw - 28, 14, "#284A40" if ln == "mid_architecture" else "#1E1818")
        for bi in range(10):
            c.rect(ln, lx + 22 + bi * 10.6, gy - 32 + (bi % 2) * 2, 6.8, 16 - (bi % 2) * 2, ["#C8483E", "#2F6B8E", "#E0A83C", "#427D58"][bi % 4])
        c.rect(ln, lx + 142, gy - 46, 32, 32, "#284A40")
        c.rect(ln, lx + 148, gy - 42, 20, 16, "#FFE6A4", a=0.88)
    for lp_x in (lx + 40, lx + 86, lx + 124):
        c.ellipse("lit_night", lp_x, gy - 40, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 40, 10, "#FFE498", "#E69242", 0.30)
    c.scalloped_awning("mid_architecture", lx + 4, gy - 72, lw - 8, 14, 10, "#386456", "#F8F2E4", "#182420")

    # RIGHT: Warm red-brick Greenwich Maritime Clockmaker & Antiques (x=742..954)
    rx, rw, rtop = 742.0, 212.0, 82.0
    c.rect("mid_architecture", rx, rtop, rw, gy - rtop, grad=lin_grad(rx, rtop, rx + rw, rtop, "#A65242", "#72362C"))
    for bi in range(70):
        c.rect("mid_architecture", rx + 6 + ((bi * 29) % 198), rtop + 8 + ((bi * 13) % 72), 6.2, 2.2, "#BC6A56" if bi % 2 else "#602A22", a=0.34)
    c.poly("mid_architecture", [(rx - 2, rtop), (rx + 12, rtop - 22), (rx + rw - 12, rtop - 22), (rx + rw + 2, rtop)], grad=lin_grad(rx, rtop - 22, rx, rtop, "#4A5666", "#2E3642"))
    for ch_x in (rx + 26, rx + rw - 40):
        c.rect("mid_architecture", ch_x, rtop - 34, 14, 13, "#964638")
        c.rect("mid_architecture", ch_x + 2, rtop - 39, 3.4, 5.5, "#C27256")
        c.rect("mid_architecture", ch_x + 8.6, rtop - 39, 3.4, 5.5, "#C27256")
    c.cornice_dentils("mid_architecture", rx - 2, rtop - 3, rw + 4, 6.0, "#EFE6D4", "#FFFBF2", "#7C6E60")
    for wy_r in (rtop + 16, rtop + 54):
        for wx_r in (rx + 20, rx + 86, rx + 150):
            c.rect("mid_architecture", wx_r - 2, wy_r - 2, 40, 32, "#EFE6D4")
            c.rect("mid_architecture", wx_r, wy_r, 36, 28, "#22303C")
            c.rect("lit_night", wx_r + 1.4, wy_r + 1.4, 33.2, 25.2, "#FFE29C", a=0.78)
            for ln in ("mid_architecture", "lit_night"):
                c.rect(ln, wx_r + 17.2, wy_r, 1.5, 28, "#362822")
                c.rect(ln, wx_r, wy_r + 13, 36, 1.3, "#362822")
    # Slate-blue clockmaker bow frontage displaying brass pocket/wall clocks!
    c.rect("mid_architecture", rx + 8, gy - 58, rw - 16, 58, "#284464")
    c.rect("mid_architecture", rx + 14, gy - 50, rw - 28, 36, "#4A3A2E")
    c.rect("lit_night", rx + 14, gy - 50, rw - 28, 36, "#FFD888", a=0.78)
    for ln in ("mid_architecture", "lit_night"):
        c.rect(ln, rx + 14, gy - 14, rw - 28, 14, "#1C324A" if ln == "mid_architecture" else "#1E1818")
        for ci, ckx in enumerate((rx + 36, rx + 68, rx + 100)):
            c.ellipse(ln, ckx, gy - 29 + (ci % 2) * 3, 6.2, 6.2, "#D8B058")
            c.ellipse(ln, ckx, gy - 29 + (ci % 2) * 3, 4.6, 4.6, "#FAF4E4")
            c.rect(ln, ckx - 0.5, gy - 32.5 + (ci % 2) * 3, 1.0, 3.6, "#1E2022")
            c.rect(ln, ckx, gy - 29 + (ci % 2) * 3, 3.2, 0.9, "#1E2022")
        c.rect(ln, rx + 142, gy - 46, 32, 32, "#1C324A")
        c.rect(ln, rx + 148, gy - 42, 20, 16, "#FFE6A4", a=0.88)
    for lp_x in (rx + 40, rx + 86, rx + 124):
        c.ellipse("lit_night", lp_x, gy - 40, 3.0, 2.8, "#FFF4C4", a=0.96)
        c.glow_halo(lp_x, gy - 40, 10, "#FFE498", "#E69242", 0.30)
    c.scalloped_awning("mid_architecture", rx + 4, gy - 72, rw - 8, 14, 10, "#284464", "#F8F2E4", "#181E2A")


def _draw_promenade_and_prime_meridian(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Granite Thames promenade parapet wall
    c.rect("near_street", 218, gy - 16, 524, 16, grad=lin_grad(218, gy - 16, 218, gy, "#CFC8BC", "#9A938A"))
    c.rect("near_street", 216, gy - 19, 528, 4.0, "#EFE8DC")
    for pi in range(13):
        c.rect("near_street", 232 + pi * 42, gy - 15, 2.0, 14, "#8A847C", a=0.45)

    # Sculpted Greenwich Park oak trees positioned cleanly inside embankment opening (clear of windows!)
    c.botanical_tree(242, gy, 114, 24, 19, "#2A563C", "#488454", "#76B672", "#A8DC96", seed=19)
    c.botanical_tree(722, gy, 116, 24, 19, "#7C6220", "#AE8C32", "#DAB64C", "#F6DC80", seed=35)

    # Ornate cast-iron Greenwich pier lamps casting golden pools
    for lx in (312, 480, 616):
        c.rect("near_street", lx - 1.7, 154, 3.4, gy - 154, "#1E262A")
        c.poly("near_street", [(lx - 4.4, 154), (lx - 2.8, 145), (lx + 2.8, 145), (lx + 4.4, 154)], "#FFF4CE")
        c.poly("near_street", [(lx - 5.2, 145), (lx, 140), (lx + 5.2, 145)], "#1E262A")
        c.ellipse("lit_night", lx, 150, 4.2, 4.6, "#FFEAA8", a=0.96)
        c.glow_halo(lx, 150, 16, "#FFE498", "#F2A258", 0.30)
        c.poly("lit_night", [(lx - 7, 156), (lx + 7, 156), (lx + 28, gy + 26), (lx - 28, gy + 26)], "#FFD888", a=0.14)

    # Potted bay-laurel planters flanking Georgian bookshop & maritime clockmaker doorways
    for plx in (138, 186, 874, 922):
        c.poly("near_street", [(plx - 5.2, gy - 11), (plx + 5.2, gy - 11), (plx + 3.8, gy), (plx - 3.8, gy)], "#8A543E")
        c.rect("near_street", plx - 5.8, gy - 12.6, 11.6, 2.2, "#A6684E")
        c.ellipse("near_street", plx, gy - 19, 6.2, 6.8, "#2F5E3E")
        c.ellipse("near_street", plx - 1.8, gy - 21, 3.2, 3.6, "#5C985E", a=0.72)

    # Hand-laid Yorkstone promenade slabs
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#ADA79D", "#6F6B64"))
    stone_cols = ["#BDB7AB", "#9A948C", "#CAC4B8", "#847E76"]
    for row in range(6):
        ry = gy + 2 + row * 14
        rw_base = 28 + row * 6
        off = (row % 2) * (rw_base * 0.48)
        x_cur = -off
        idx = row * 7
        while x_cur < PLACE_VB_W + 24:
            w = rw_base + ((idx * 13) % 8) - 3
            c.rect("ground_surface", x_cur + 1.0, ry + 1.0, w - 2.0, 10.8, stone_cols[idx % len(stone_cols)], rx=1.8, a=0.84)
            c.rect("ground_surface", x_cur + 2.2, ry + 1.8, w - 4.4, 1.5, "#F2ECE0", a=0.22)
            x_cur += w
            idx += 1

    # ICONIC BRASS PRIME MERIDIAN STRIP (0 deg 00' 00") cutting cleanly down the promenade!
    c.poly("ground_surface", [(476.5, gy), (483.5, gy), (488.5, 320), (471.5, 320)], "#3A342C")
    c.poly("ground_surface", [(478.2, gy), (481.8, gy), (485.0, 320), (475.0, 320)], "#E8C468")
    c.poly("lit_night", [(478.5, gy), (481.5, gy), (484.2, 320), (475.8, 320)], "#7DFAC0", a=0.28)
    for ti in range(6):
        ty_m = gy + 8 + ti * 13
        c.rect("ground_surface", 476.8 - ti * 0.5, ty_m, 6.4 + ti * 1.0, 1.4, "#8E6E2C", a=0.65)

    # Subtle Greenwich evening rainwater puddles + specular stone flecks
    for px_w, pw_w, py_w in [(312, 46, gy + 28), (616, 48, gy + 30)]:
        c.ellipse("lit_night", px_w, py_w, pw_w * 0.5, 4.0, "#FFD888", a=0.18)
    for i in range(460):
        fx = 4 + ((i * 71 + (i // 13) * 23) % 952)
        fy = gy + 3 + ((i * 29 + (i // 17) * 11) % 82)
        c.rect("ground_surface", fx, fy, 1.5, 1.0, "#F4EEE2" if i % 2 else "#3E3A36", a=0.20)


def build_greenwich() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "gb/london/greenwich",
        "Greenwich",
        "Royal Observatory · Prime Meridian · Naval College · Cutty Sark",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_hill_and_observatory(c)
    _draw_naval_college_and_queens_house(c)
    _draw_cutty_sark(c)
    _draw_flanking_greenwich_village(c)
    _draw_promenade_and_prime_meridian(c)
    return c.to_scene_dict()
