"""#176 India · Mumbai · Colaba — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Gateway of India & Taj Mahal Palace Hotel (shard-04):
  - Luminous Arabian Sea golden-rose-indigo harbour dusk sky with soaring gulls,
    soft layered cumulus banks, crescent moon & 56 twinkling stars
  - Dual unmistakable South Mumbai icons rising side-by-side over Apollo Bunder:
      • Center-left: Monumental honey-basalt GATEWAY OF INDIA Indo-Saracenic
        triumphal arch with deep open vault, carved side galleries, four
        octagonal turrets & domed crown framing the glowing sunset harbour!
      • Center-right: Grand cream-and-sandstone TAJ MAHAL PALACE HOTEL with
        iconic colossal terracotta-crimson main dome, corner turrets, arched
        seafront loggia & hundreds of tiny warm amber hotel windows!
  - Harbour & Causeway foreground: Shimmering Mumbai Harbour with colorful
    wooden Elephanta ferry boats, Victorian heritage lamps, Irani café corner
    awning, parked black-and-yellow KAALI-PEELI taxi & dressed basalt plaza!
"""

from __future__ import annotations

from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _gateway_of_india(c: PlaceSceneCanvas, gy: float) -> None:
    cx = 368.0
    bw = 196.0
    x0 = cx - bw * 0.5
    top_y = gy - 118.0
    # Base wide basalt plinth steps
    c.rect("mid_landmark", x0 - 8, gy - 8, bw + 16, 8, "#7D6A54")
    # Main honey-yellow Kharodi basalt Indo-Saracenic arch piers!
    c.rect("mid_landmark", x0, top_y, bw, gy - 8 - top_y, grad=lin_grad(x0, top_y, x0 + bw, gy, "#D8B67A", "#9E7E52"))
    # Carved horizontal basalt ashlar masonry courses across Gateway piers
    for ry_b in range(int(top_y + 12), int(gy - 12), 14):
        c.rect("mid_landmark", x0 + 2, ry_b, bw - 4, 1.3, "#7A6040", a=0.35)
    # Deep central pointed Indo-Saracenic triumphal arch cut-through revealing sunset!
    aw = 70.0
    ah_top = gy - 80.0
    c.path(
        "mid_landmark",
        f"M{_r(cx - aw * 0.5)},{_r(gy - 8)}L{_r(cx - aw * 0.5)},{_r(ah_top + 22)}"
        f"Q{_r(cx - aw * 0.42)},{_r(ah_top - 4)},{_r(cx)},{_r(ah_top - 16)}"
        f"Q{_r(cx + aw * 0.42)},{_r(ah_top - 4)},{_r(cx + aw * 0.5)},{_r(ah_top + 22)}"
        f"L{_r(cx + aw * 0.5)},{_r(gy - 8)}Z",
        grad=lin_grad(cx, ah_top - 16, cx, gy - 8, "#E89A68", "#2B4A68"),
    )
    # Shimmering sunset sea & distant Elephanta Island silhouette peeking right through vault!
    c.rect("mid_landmark", cx - aw * 0.5, gy - 26, aw, 18, "#1A4A68", a=0.72)
    c.path("mid_landmark", f"M{_r(cx - 26)},{_r(gy - 26)}Q{_r(cx - 8)},{_r(gy - 36)},{_r(cx + 12)},{_r(gy - 30)}Q{_r(cx + 24)},{_r(gy - 28)},{_r(cx + 32)},{_r(gy - 26)}Z", "#4D4660", a=0.65)
    for si_v in range(5):
        c.rect("mid_landmark", cx - 18 + si_v * 3, gy - 22 + si_v * 3.0, 36 - si_v * 6, 1.1, "#FFE4A6", a=0.45)
    # Hanging brass triumphal vault lantern inside the Gateway opening
    c.rect("mid_landmark", cx - 0.6, ah_top - 12, 1.2, 18, "#3A2C22")
    c.ellipse("lit_night", cx, ah_top + 8, 3.0, 3.8, "#FFF4C2", a=0.92)
    c.glow_halo(cx, ah_top + 8, 22, "#FFE290", "#E8862C", 0.34)
    # Recessed interior arch soffit shadow rim & warm uplight glow inside vault!
    c.path(
        "mid_landmark",
        f"M{_r(cx - aw * 0.5 - 3)},{_r(gy - 8)}L{_r(cx - aw * 0.5 - 3)},{_r(ah_top + 21)}"
        f"Q{_r(cx)},{_r(ah_top - 22)},{_r(cx + aw * 0.5 + 3)},{_r(ah_top + 21)}"
        f"L{_r(cx + aw * 0.5 + 3)},{_r(gy - 8)}L{_r(cx + aw * 0.5)},{_r(gy - 8)}"
        f"L{_r(cx + aw * 0.5)},{_r(ah_top + 22)}Q{_r(cx)},{_r(ah_top - 16)},{_r(cx - aw * 0.5)},{_r(ah_top + 22)}"
        f"L{_r(cx - aw * 0.5)},{_r(gy - 8)}Z",
        "#68523A",
    )
    # Side blind arched galleries & carved Gujarati stone jali bays
    for sgn in (-1, 1):
        sx = cx + sgn * 64.0
        for row_y, h_b in [(gy - 58, 34), (gy - 96, 26)]:
            c.rect("mid_landmark", sx - 16, row_y, 32, h_b, "#6A543E", a=0.78)
            c.path("mid_landmark", f"M{sx - 16},{row_y + 2}Q{sx},{row_y - 10},{sx + 16},{row_y + 2}Z", "#6A543E", a=0.78)
            c.rect("mid_landmark", sx - 11, row_y + 4, 22, h_b - 6, "#B4925E", a=0.42)
            c.rect("lit_night", sx - 8, row_y + 6, 16, h_b - 10, "#FFD882", a=0.52)
            # Carved Gujarati diamond stone jali latticework inside Gateway side galleries
            for ji_x in (-6.0, 0.0, 6.0):
                for ji_y in (8.0, 16.0):
                    if row_y + ji_y + 3 < row_y + h_b - 2:
                        c.poly(
                            "mid_landmark",
                            [(sx + ji_x, row_y + ji_y - 2.2), (sx + ji_x + 2.2, row_y + ji_y), (sx + ji_x, row_y + ji_y + 2.2), (sx + ji_x - 2.2, row_y + ji_y)],
                            "#7A5E3E",
                            a=0.65,
                        )
            c.rect("mid_landmark", sx - 0.8, row_y + 2, 1.6, h_b - 2, "#6A543E")
            c.rect("lit_night", sx - 0.8, row_y + 2, 1.6, h_b - 2, "#5E4632", a=0.82)
    # Bold projecting basalt cornice ledges & crenellated parapet band
    c.rect("mid_landmark", x0 - 5, top_y - 3, bw + 10, 5.2, "#E8C88C")
    c.rect("mid_landmark", x0 - 3, top_y + 2.2, bw + 6, 2.8, "#6A5238")
    c.rect("mid_landmark", x0 - 2, top_y - 16, bw + 4, 13, "#C8A468")
    for mi in range(18):
        c.rect("mid_landmark", x0 + 4 + mi * 10.6, top_y - 13, 6.2, 6.8, "#8A6C44", a=0.72)
    # Four iconic octagonal corner turrets capped with lotus domes (grounded finials!)
    for tx_o in (x0 + 6, x0 + 48, x0 + bw - 48, x0 + bw - 6):
        is_inner = abs(tx_o - cx) < 60
        th = 34.0 if is_inner else 26.0
        tw = 15.0 if is_inner else 13.0
        c.rect("mid_landmark", tx_o - tw * 0.5, top_y - 16 - th, tw, th, "#D4B274")
        c.rect("mid_landmark", tx_o - tw * 0.5 - 2, top_y - 16 - th, tw + 4, 2.8, "#6A5238")
        c.path("mid_landmark", f"M{_r(tx_o - tw * 0.52)},{_r(top_y - 16 - th)}Q{_r(tx_o)},{_r(top_y - 30 - th)},{_r(tx_o + tw * 0.52)},{_r(top_y - 16 - th)}Z", "#E4C48A")
        c.rect("mid_landmark", tx_o - 0.9, top_y - 30 - th, 1.8, 8.0, "#F2D478")
        c.ellipse("mid_landmark", tx_o, top_y - 30.5 - th, 1.8, 1.8, "#F8E092")
    # Central wide flattened dome crowning Gateway of India (grounded finial!)
    c.path("mid_landmark", f"M{_r(cx - 46)},{_r(top_y - 16)}Q{_r(cx)},{_r(top_y - 54)},{_r(cx + 46)},{_r(top_y - 16)}Z", "#B89864")
    c.rect("mid_landmark", cx - 1.2, top_y - 44, 2.4, 11.0, "#F2D478")
    c.ellipse("mid_landmark", cx, top_y - 44.5, 2.2, 2.2, "#F8E092")
    # Soft warm floodlight wash bathing Gateway arches at Blue Hour
    c.glow_halo(cx, gy - 68, 96, "#FFE296", "#E88E38", 0.22)


def _taj_mahal_palace(c: PlaceSceneCanvas, gy: float) -> None:
    x0 = 492.0
    bw = 256.0
    cx = x0 + bw * 0.5
    top_y = gy - 110.0
    # Grand cream-and-sandstone Indo-Saracenic Taj Mahal Palace facade!
    c.rect("mid_landmark", x0, top_y, bw, gy - 6 - top_y, grad=lin_grad(x0, top_y, x0 + bw, gy, "#F2E2CE", "#C6AE94"))
    c.rect("mid_landmark", x0 - 4, top_y - 3, bw + 8, 4.5, "#B8523A")
    # Rhythmic horizontal arcade ledges separating 4 royal hotel stories
    for fl in range(4):
        fy = top_y + 18 + fl * 22
        c.rect("mid_landmark", x0 - 2, fy - 2.0, bw + 4, 2.4, "#A64A34", a=0.72)
        for ci in range(11):
            wx = x0 + 12 + ci * 22.0
            c.rect("mid_landmark", wx, fy + 1.5, 13, 15, "#362626")
            c.path("mid_landmark", f"M{wx},{fy + 3.5}Q{wx + 6.5},{fy - 2.5},{wx + 13},{fy + 3.5}Z", "#362626")
            if ((fl * 13 + ci * 7) % 5) != 0:
                c.rect("lit_night", wx + 1.5, fy + 3.0, 10, 12, "#FFD476" if (fl + ci) % 2 == 0 else "#FFE8A8", a=0.76)
            c.rect("mid_landmark", wx + 6.0, fy + 2.0, 1.1, 14, "#5E4234")
            c.rect("lit_night", wx + 6.0, fy + 2.0, 1.1, 14, "#4A3224", a=0.80)
    # Rhythmic rooftop sandstone balustrade pickets along Taj Mahal Palace roofline
    for bi_t in range(22):
        bx_t = x0 + 36 + bi_t * 8.6
        if abs(bx_t - cx) > 40:
            c.rect("mid_landmark", bx_t, top_y - 9, 3.0, 6.2, "#EAD8C2")
    c.rect("mid_landmark", x0 + 30, top_y - 10, bw - 60, 1.8, "#C04B36")
    # Four flanking terracotta-domed corner turrets (grounded finials!)
    for tx_o in (x0 + 16, x0 + bw - 16):
        c.rect("mid_landmark", tx_o - 14, top_y - 22, 28, 22, "#EAD8C2")
        c.rect("mid_landmark", tx_o - 16, top_y - 24, 32, 3.0, "#8E3828")
        c.path("mid_landmark", f"M{tx_o - 14},{top_y - 24}Q{tx_o},{top_y - 52},{tx_o + 14},{top_y - 24}Z", "#C04B36")
        c.rect("mid_landmark", tx_o - 0.9, top_y - 46, 1.8, 10.0, "#E8BA54")
        c.ellipse("mid_landmark", tx_o, top_y - 46.5, 2.0, 2.0, "#F8DC84")
    # Sculpted projecting stone corner balconies & central arched royal entrance canopy
    for bx_p in (x0 + 48, cx - 18, x0 + bw - 84):
        c.rect("mid_landmark", bx_p, top_y + 40, 36, 3.2, "#EAD8C2")
        c.rect("mid_landmark", bx_p, top_y + 43.2, 36, 1.6, "#8E3828", a=0.65)
    c.rect("mid_landmark", cx - 22, gy - 26, 44, 20, "#382422")
    c.path("mid_landmark", f"M{cx - 26},{gy - 24}Q{cx},{gy - 36},{cx + 26},{gy - 24}Z", "#B8523A")
    c.rect("lit_night", cx - 16, gy - 23, 32, 17, "#FFD880", a=0.66)
    # Unmistakable colossal CRIMSON-RED Florentine central Taj dome!
    c.rect("mid_landmark", cx - 38, top_y - 26, 76, 26, "#EAD8C2")
    for di_w in range(5):
        wx_d = cx - 30 + di_w * 13.0
        c.rect("mid_landmark", wx_d, top_y - 19, 8.0, 13.0, "#382422")
        c.rect("lit_night", wx_d + 1.2, top_y - 17.5, 5.6, 10.0, "#FFE088", a=0.82)
    c.rect("mid_landmark", cx - 42, top_y - 29, 84, 4.0, "#8C3224")
    c.path(
        "mid_landmark",
        f"M{_r(cx - 38)},{_r(top_y - 29)}Q{_r(cx - 42)},{_r(top_y - 72)},{_r(cx)},{_r(top_y - 96)}"
        f"Q{_r(cx + 42)},{_r(top_y - 72)},{_r(cx + 38)},{_r(top_y - 29)}Z",
        grad=lin_grad(cx - 38, top_y - 96, cx + 38, top_y - 29, "#D8583E", "#8A2B20"),
    )
    # Subtle vertical dome ribs catching warm Arabian sunset glow
    for rx_f in (-20, -6, 8, 22):
        c.path("mid_landmark", f"M{_r(cx + rx_f)},{_r(top_y - 29)}Q{_r(cx + rx_f * 0.6)},{_r(top_y - 68)},{_r(cx)},{_r(top_y - 96)}L{_r(cx + 1.5)},{_r(top_y - 96)}Q{_r(cx + rx_f * 0.6 + 2.0)},{_r(top_y - 68)},{_r(cx + rx_f + 2.4)},{_r(top_y - 29)}Z", "#F4A488", a=0.22)
    # Glowing lantern cupola & brass spire anchored squarely onto Taj dome apex (top_y - 96)!
    c.rect("mid_landmark", cx - 6.0, top_y - 102, 12.0, 9.0, "#F4E4CE")
    c.ellipse("lit_night", cx, top_y - 97.5, 2.8, 2.8, "#FFF4C4", a=0.92)
    c.poly("mid_landmark", [(cx - 7.5, top_y - 102), (cx, top_y - 111), (cx + 7.5, top_y - 102)], "#C84B36")
    c.rect("mid_landmark", cx - 0.9, top_y - 118, 1.8, 8.0, "#E8BA54")
    c.ellipse("mid_landmark", cx, top_y - 118.5, 2.0, 2.0, "#F8DC84")
    c.glow_halo(cx, top_y - 60, 74, "#FFD888", "#E06834", 0.16)


def _irani_cafe_wing(c: PlaceSceneCanvas, x: float, w: float, top_y: float) -> None:
    gy = c.ground_y
    # Classic Colaba Causeway heritage cream/ochre Irani Café with pilasters & cornice dentils!
    c.rect("mid_architecture", x, top_y, w, gy - top_y, grad=lin_grad(x, top_y, x, gy, "#EAD2B0", "#C0A482"))
    c.rect("mid_architecture", x - 3, top_y - 4, w + 6, 5.2, "#7C5E44")
    for di_c in range(int(w // 10)):
        c.rect("mid_architecture", x + 2 + di_c * 10, top_y + 1.5, 5.0, 3.0, "#9A7A58", a=0.72)
    for pi_w in (x + 2, x + w - 6):
        c.rect("mid_architecture", pi_w, top_y + 4, 4.0, gy - top_y - 50, "#F6E8D4", a=0.55)
    # Upper arched heritage wooden louver windows with flowering sill boxes
    for wi in range(3):
        wx = x + 16 + wi * ((w - 42) / 2.0)
        c.rect("mid_architecture", wx, top_y + 16, 26, 32, "#362620")
        c.path("mid_architecture", f"M{wx},{top_y + 18}Q{wx + 13},{top_y + 6},{wx + 26},{top_y + 18}Z", "#362620")
        c.rect("lit_night", wx + 2.5, top_y + 18, 21, 27, "#FFD476", a=0.78)
        c.rect("mid_architecture", wx + 12.2, top_y + 16, 1.6, 32, "#6E4A32")
        c.rect("lit_night", wx + 12.2, top_y + 16, 1.6, 32, "#4E3422", a=0.82)
        c.rect("mid_architecture", wx - 3.5, top_y + 48, 33, 3.0, "#7C5E44")
        c.ellipse("mid_architecture", wx + 13, top_y + 46, 8.0, 3.0, "#2E643A")
        c.ellipse("mid_architecture", wx + 9, top_y + 45, 2.0, 1.6, "#E04E6E")
        c.ellipse("mid_architecture", wx + 17, top_y + 45, 2.0, 1.6, "#F49A24")
    # Ground-floor Irani café striped awning & glowing arched doorway
    c.rect("mid_architecture", x + 12, gy - 44, w - 24, 44, "#2A1E1A")
    c.rect("lit_night", x + 16, gy - 40, w - 32, 36, "#F4B456", a=0.58)
    c.scalloped_awning("mid_architecture", x + 6, gy - 46, w - 12, 10, 7, "#1C6E68", "#FAF4EA", "#221818")
    c.ellipse("lit_night", x + w * 0.5, gy - 32, 2.8, 3.2, "#FFF4C2", a=0.94)
    c.glow_halo(x + w * 0.5, gy - 32, 18, "#FFE290", "#E8862C", 0.34)


def _kaali_peeli_taxi(c: PlaceSceneCanvas, x: float, gy: float) -> None:
    c.ellipse("near_street", x + 32, gy + 1.5, 34, 3.2, "#1A141C", a=0.34)
    c.poly("near_street", [(x + 2, gy - 7), (x + 4, gy - 19), (x + 60, gy - 19), (x + 64, gy - 7)], "#22242A")
    c.rect("near_street", x + 4, gy - 14, 56, 2.4, "#E8B624")
    c.poly("near_street", [(x + 13, gy - 19), (x + 20, gy - 31), (x + 46, gy - 31), (x + 53, gy - 19)], "#F4C22E")
    c.poly("near_street", [(x + 16, gy - 20), (x + 21, gy - 29), (x + 32, gy - 29), (x + 32, gy - 20)], "#283644")
    c.poly("near_street", [(x + 35, gy - 20), (x + 35, gy - 29), (x + 45, gy - 29), (x + 50, gy - 20)], "#283644")
    c.rect("near_street", x + 28, gy - 34.5, 10, 3.4, "#F6C834")
    c.rect("lit_night", x + 29.5, gy - 33.5, 7, 1.6, "#FFF4C4", a=0.90)
    c.ellipse("lit_night", x + 3.2, gy - 15.0, 2.4, 2.8, "#FFF4C2", a=0.95)
    c.glow_halo(x + 3.2, gy - 15.0, 16, "#FFE694", "#F2A832", 0.34)
    for wx_t in (x + 14, x + 50):
        c.ellipse("near_street", wx_t, gy - 6.0, 6.0, 6.0, "#1A1B20")
        c.ellipse("near_street", wx_t, gy - 6.0, 2.6, 2.6, "#D8D6CE")


def _draw_sky_and_monuments(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Luminous Apollo Bunder harbour dusk sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#1A2250", "#F89A5A", 0.0, 0.96))
    c.rect("sky_haze", 0, 56, PLACE_VB_W, 142, grad=lin_grad(0, 56, 0, 198, "#BE5272", "#FFE4A6", 0.0, 0.44))
    c.ellipse("sky_haze", 368, 134, 146, 146, grad=rad_grad(368, 134, 146, "#FFF6D8", "#F28656", 0.40, 0.0))
    c.cirrus_streak(180, 26, 200, 3.0, "#F8D8BE", 0.28)
    c.cirrus_streak(760, 22, 190, 3.0, "#F0B6C8", 0.26)
    c.cumulus_bank(240, 50, 162, 13, "#603C6E", "#C66E86", "#FFE4B2", a=0.40, seed=61)
    c.cumulus_bank(720, 48, 168, 13, "#543666", "#B8647C", "#FCD6A4", a=0.40, seed=97)
    for bx, by, sc in [(274, 66, 0.92), (294, 58, 0.78), (642, 62, 0.90), (664, 68, 0.74)]:
        c.path("sky_haze", f"M{_r(bx - 7 * sc)},{_r(by)}Q{_r(bx - 3 * sc)},{_r(by - 3.6 * sc)},{_r(bx)},{_r(by - 0.5 * sc)}Q{_r(bx + 3 * sc)},{_r(by - 3.6 * sc)},{_r(bx + 7 * sc)},{_r(by)}Q{_r(bx + 3 * sc)},{_r(by - 1.5 * sc)},{_r(bx)},{_r(by + 1.0 * sc)}Q{_r(bx - 3 * sc)},{_r(by - 1.5 * sc)},{_r(bx - 7 * sc)},{_r(by)}Z", "#382644", a=0.66)
    mx, my = 864.0, 26.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    for i in range(56):
        sx = 16 + ((i * 233 + (i % 7) * 39 + 15) % 928)
        sy = 5 + ((i * 31 + (i // 3) * 19 + (i % 5) * 6) % 52)
        c.ellipse("lit_night", sx, sy, 1.35 if i % 4 == 0 else 0.92, 1.35 if i % 4 == 0 else 0.92, "#FFF6DA", a=0.86 if i % 2 else 0.48)

    # Shimmering twilight Mumbai Harbour peeking through Gateway vault & sides!
    c.rect("mid_water", 0, 178, PLACE_VB_W, 56, grad=lin_grad(0, 178, 0, 234, "#1C5C7E", "#0C2B42"))
    for gi in range(210):
        hx = ((gi * 2654435761) >> 14) & 0xFFFF
        hy = (((gi + 109) * 2246822519) >> 14) & 0xFFFF
        c.rect("mid_water", 10 + (hx % 940), 182 + (hy % 46), 12 + (gi % 4) * 6, 1.1, "#CCF0F8" if gi % 2 else "#FFE2A2", a=0.34)
    # Bobbing wooden Elephanta ferry boats moored left of Gateway!
    for fx_b, fy_b in [(216, 206), (254, 214)]:
        c.path("mid_water", f"M{fx_b - 18},{fy_b}Q{fx_b},{fy_b + 6},{fx_b + 18},{fy_b}L{fx_b + 14},{fy_b + 4}L{fx_b - 14},{fy_b + 4}Z", "#245C78")
        c.rect("mid_water", fx_b - 10, fy_b - 6, 20, 6, "#F4ECE0")
        c.rect("mid_water", fx_b - 11, fy_b - 8, 22, 2.2, "#D85838")
        c.ellipse("lit_night", fx_b, fy_b - 3, 2.0, 2.0, "#FFE89C", a=0.90)

    # Dual Monument Icons: Gateway of India + Taj Mahal Palace Hotel!
    _gateway_of_india(c, gy)
    _taj_mahal_palace(c, gy)


def _draw_causeway_and_plaza(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Classic flanking Colaba Causeway Irani café & heritage arcade wings!
    _irani_cafe_wing(c, 8, 178, 134)
    _irani_cafe_wing(c, 774, 178, 134)

    # Iconic black-and-gold Bombay Victorian streetlamps along Apollo Bunder plaza
    for lx_p in (224, 474, 756):
        c.rect("near_street", lx_p - 2.0, gy - 50, 4.0, 50, "#2B2D32")
        c.rect("near_street", lx_p - 5.2, gy - 7, 10.4, 7, "#464850")
        c.rect("near_street", lx_p - 6.0, gy - 51, 12.0, 2.4, "#2B2D32")
        c.ellipse("lit_night", lx_p, gy - 46.5, 3.0, 3.8, "#FFF4C2", a=0.95)
        c.glow_halo(lx_p, gy - 46.5, 17, "#FFE290", "#E8862C", 0.34)
    # Parked vintage kaali-peeli taxi right at Apollo Bunder!
    _kaali_peeli_taxi(c, 188, gy - 1)
    # Wooden stone bollards & drooping bronze harbor chains framing plaza edge
    for bx_p in (260, 294, 444, 520, 680, 718):
        c.rect("near_street", bx_p - 2.8, gy - 12, 5.6, 12, "#5E5650")
        c.rect("near_street", bx_p - 3.6, gy - 14, 7.2, 2.4, "#92867A")
    for x0_c, x1_c in [(260, 294), (680, 718)]:
        c.path("near_street", f"M{x0_c},{gy - 10}Q{(x0_c + x1_c) * 0.5},{gy - 4},{x1_c},{gy - 10}L{x1_c},{gy - 8.6}Q{(x0_c + x1_c) * 0.5},{gy - 2.6},{x0_c},{gy - 8.6}Z", "#3B342E", a=0.80)
    # Lush terracotta potted palms flanking Colaba Causeway Irani café entrances!
    for px_c in (16, 178, 782, 944):
        c.rect("near_street", px_c - 6.0, gy - 10, 12.0, 10, "#B45638")
        c.rect("near_street", px_c - 7.0, gy - 12, 14.0, 2.4, "#8E4028")
        for dx_l, dy_l in [(-10, -10), (10, -10), (-6, -16), (6, -16), (0, -18)]:
            c.path("near_street", f"M{px_c},{gy - 11}Q{px_c + dx_l * 0.6},{gy - 12 + dy_l},{px_c + dx_l},{gy - 10 + dy_l}L{px_c},{gy - 10}Z", "#2E6A3E")
    # Dressed honey-and-slate basalt Apollo Bunder plaza flagstones foreground!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#9A8E80", "#645C54"))
    row_ys = [gy, gy + 14, gy + 31, gy + 51, gy + 74, 320]
    for ri in range(len(row_ys) - 1):
        y0, y1 = row_ys[ri], row_ys[ri + 1]
        cols = 15 - ri
        step = PLACE_VB_W / cols
        off = (ri % 2) * (step * 0.45)
        for ci in range(-1, cols + 1):
            hx = (((ri * 17 + ci) * 2654435761) >> 14) & 0xFFFF
            sx0 = ci * step + off
            tone = ["#A69988", "#948878", "#AE9F8E", "#887C6E", "#9C9080"][hx % 5]
            c.poly(
                "ground_surface",
                [(sx0 + 1.3, y0 + 1.1), (sx0 + step - 1.3, y0 + 1.1), (sx0 + step + 2.0, y1 - 1.1), (sx0 - 1.4, y1 - 1.1)],
                tone,
                a=0.80,
            )
    for gi in range(740):
        hx = ((gi * 2654435761) >> 14) & 0xFFFF
        hy = (((gi + 223) * 2246822519) >> 14) & 0xFFFF
        c.rect("ground_surface", 4 + (hx % 952), gy + 2 + (hy % 84), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#F2E6D4" if gi % 2 else "#38322E", a=0.28)
    for lx_p in (97, 224, 368, 474, 620, 756, 863):
        c.ellipse("ground_surface", lx_p, gy + 18, 46, 11, grad=rad_grad(lx_p, gy + 18, 46, "#F6C06C", "#645C54", 0.24, 0.0))


def build_colaba() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "in/mumbai/colaba",
        "Colaba",
        "Gateway of India · Taj Mahal Palace · Apollo Bunder · Kaali-Peeli",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_monuments(c)
    _draw_causeway_and_plaza(c)
    return c.to_scene_dict()
