"""#219 New Zealand · Queenstown — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x The Remarkables, Lake Wakatipu & TSS Earnslaw:
  - Crisp Southern Alps twilight sky shifting deep glacial indigo -> plum-rose
    -> warm apricot alpenglow w/ crescent moon & Random(21902) starfield
  - Monumental jagged THE REMARKABLES mountain range rising sheer across
    Lake Wakatipu: sunlit peach-ivory west snow couloirs & deep glacier-blue
    shadow ridges mirrored in the calm glacial lake!
  - Iconic historic white-and-crimson-funnel TSS EARNSLAW vintage steamship
    cruising silently across Lake Wakatipu puffing translucent wood-fired
    steam plumes & glowing warm saloon windows
  - Flanking timber Queenstown alpine lakefront lodges with steep slate
    gables, stone chimneys, warm golden windows, fiery autumn Lombardy
    poplars & weathered cedar lakefront pier lined with bollards
"""

from __future__ import annotations

import math
import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_tss_earnslaw(c: PlaceSceneCanvas, cx: float, wy: float) -> None:
    # Classic 1912 coal-fired TSS Earnslaw vintage steamship on Lake Wakatipu!
    c.ellipse("mid_water", cx, wy + 7.5, 58, 4.5, "#0B2440", a=0.52)
    # Sleek black/white riveted iron steamer hull
    c.path("mid_water", f"M{cx - 52},{wy - 6}Q{cx},{wy + 6},{cx + 52},{wy - 6}L{cx + 46},{wy + 3.5}Q{cx},{wy + 6},{cx - 46},{wy + 3.5}Z", "#1E2630")
    c.rect("mid_water", cx - 44, wy - 4.0, 88, 2.2, "#E4DCC8")
    c.rect("mid_water", cx - 45, wy - 1.2, 90, 1.0, "#B83B2E", a=0.82)
    # Tiered white timber promenade decks & glowing brass-lit saloon windows
    c.rect("mid_water", cx - 36, wy - 15.0, 72, 9.2, "#F6F3EB")
    c.rect("mid_water", cx - 36, wy - 15.8, 72, 1.6, "#8C623E")
    c.rect("mid_water", cx - 26, wy - 22.8, 52, 7.6, "#FAF8F2")
    c.rect("mid_water", cx - 27, wy - 23.6, 54, 1.4, "#8C623E")
    # Tiny wooden wheelhouse bridge atop upper deck
    c.rect("mid_water", cx + 10, wy - 28.4, 12, 5.2, "#F4F0E6")
    c.rect("mid_water", cx + 12, wy - 27.0, 8, 2.4, "#2A3642")
    c.rect("lit_night", cx + 12.4, wy - 26.6, 7.2, 1.8, "#FFE4A2", a=0.86)
    for wy_d, ww_d, nw in [(wy - 12.8, 62, 10), (wy - 20.6, 42, 7)]:
        for wi in range(nw):
            wx = cx - ww_d * 0.5 + wi * (ww_d / nw) + 1.0
            c.rect("mid_water", wx, wy_d, 4.4, 3.6, "#28323E")
            c.rect("lit_night", wx + 0.4, wy_d + 0.4, 3.6, 2.8, "#FFE29A", a=0.88)
    # Lifeboat tucked on upper starboard rail
    c.ellipse("mid_water", cx - 14, wy - 15.6, 6.2, 1.9, "#FAF6EE")
    c.ellipse("mid_water", cx - 14, wy - 15.2, 5.4, 0.9, "#C84A34", a=0.65)
    # Unmistakable tall crimson-red & black-capped vintage steam funnel!
    c.rect("mid_water", cx - 5.5, wy - 39.0, 11.0, 16.5, grad=lin_grad(cx - 5.5, wy - 39, cx + 5.5, wy - 39, "#DC4034", "#98201A"))
    c.rect("mid_water", cx - 5.8, wy - 39.0, 11.6, 4.2, "#1C1E22")
    c.rect("mid_water", cx - 5.5, wy - 34.8, 11.0, 1.2, "#2C2E34", a=0.55)
    # Delicate translucent steam plume drifting softly behind funnel
    for si in range(6):
        sx = cx - 4 - si * 9.5
        sy = wy - 43 - si * 2.6
        c.ellipse("mid_water", sx, sy, 5.5 + si * 2.5, 3.0 + si * 0.9, "#F6F2EC", a=max(0.05, 0.28 - si * 0.04))
    # Tall slender white masts forward & aft + gentle bow wake
    c.rect("mid_water", cx + 32, wy - 36, 1.4, 21, "#E4DDD0")
    c.rect("mid_water", cx - 32, wy - 32, 1.4, 17, "#E4DDD0")
    c.path("mid_water", f"M{cx - 5},{wy - 35}L{cx - 32},{wy - 29}L{cx - 32},{wy - 28.1}L{cx - 5},{wy - 34.1}Z", "#E4DDD0", a=0.45)
    c.path("mid_water", f"M{cx + 5},{wy - 35}L{cx + 32},{wy - 32}L{cx + 32},{wy - 31.1}L{cx + 5},{wy - 34.1}Z", "#E4DDD0", a=0.45)
    c.wave_glint("mid_water", cx - 64, wy + 4.2, 30, 1.4, "#E8F6FF", 0.46)
    c.wave_glint("mid_water", cx - 42, wy + 6.4, 22, 1.0, "#CBE8FA", 0.34)
    c.wave_glint("mid_water", cx + 48, wy + 2.8, 12, 1.3, "#FFF6EA", 0.56)


def _draw_alpine_lodge(c: PlaceSceneCanvas, x: float, w: float, top_y: float, is_left: bool) -> None:
    gy = c.ground_y
    cx = x + w * 0.5
    body_top = top_y + 22
    # Warm oiled-cedar timber chalet body with directional sunlit-left/shaded-right wash
    c.rect("mid_architecture", x, body_top, w, gy - body_top, grad=lin_grad(x, body_top, x + w, gy, "#A17650" if is_left else "#8C6544", "#4E3624"))
    for ry in range(int(body_top + 6), int(gy - 52), 6):
        c.rect("mid_architecture", x + 2, ry, w - 4, 0.9, "#342014", a=0.28)
        if ry % 12 == 0:
            c.rect("mid_architecture", x + 2, ry + 1.0, w - 4, 0.6, "#C99A6C", a=0.14)
    # Otago stacked schist dry-stone foundation plinth & corner quoins
    c.rect("mid_architecture", x - 1, gy - 14, w + 2, 14, "#6D6862")
    rng_q = random.Random(21931 if is_left else 21932)
    for row in range(2):
        qy = gy - 12.5 + row * 6.5
        qx = x + (0 if row == 0 else 7)
        while qx < x + w - 4:
            qw = rng_q.uniform(11, 18)
            c.rect("mid_architecture", qx, qy, min(qw, x + w - qx - 1), 5.2, rng_q.choice(["#847E76", "#5E5A55", "#76726A", "#908A80"]))
            qx += qw + 1.8
    for qi in range(7):
        qy = body_top + 10 + qi * 16
        qw = 9.0 if qi % 2 == 0 else 6.0
        c.rect("mid_architecture", x, qy, qw, 13.0, "#7E7870" if qi % 2 == 0 else "#6A655E")
        c.rect("mid_architecture", x + w - qw, qy, qw, 13.0, "#625D56" if qi % 2 == 0 else "#54504A")
    # Schist stone hearth chimney rising crisply past slate gable + stone cap
    ch_x = x + (16 if is_left else w - 34)
    c.rect("mid_architecture", ch_x, top_y - 24, 18, 48, "#7C7772")
    c.rect("mid_architecture", ch_x + 9, top_y - 24, 9, 48, "#5A5652", a=0.58)
    for sy_c in range(int(top_y - 18), int(top_y + 22), 5):
        c.rect("mid_architecture", ch_x + 1, sy_c, 16, 0.9, "#3E3B37", a=0.40)
        sx_off = 3 if (sy_c // 5) % 2 == 0 else 9
        c.rect("mid_architecture", ch_x + sx_off, sy_c + 1, 5.5, 3.6, "#969088", a=0.42)
    c.rect("mid_architecture", ch_x - 2, top_y - 27, 22, 3.5, "#4E4B48")
    c.rect("mid_architecture", ch_x + 4.5, top_y - 32, 9, 5, "#8E4B32")
    # Hearth woodsmoke drifting gently up into twilight
    for sm in range(4):
        c.ellipse("mid_architecture", ch_x + 9 + sm * 4.8, top_y - 36 - sm * 5.2, 3.6 + sm * 1.5, 2.0 + sm * 0.7, "#F4EEE6", a=0.22 - sm * 0.04)
    # Deep gable soffit shadow & steep corrugated-iron alpine roof
    c.poly("mid_architecture", [(x - 16, top_y + 32), (cx, top_y - 10), (x + w + 16, top_y + 32)], "#221915", a=0.62)
    c.poly("mid_architecture", [(x - 16, top_y + 28), (cx, top_y - 12), (x + w + 16, top_y + 28)], "#364250")
    c.poly("mid_architecture", [(cx, top_y - 12), (x + w + 16, top_y + 28), (cx, top_y + 28)], "#232C36", a=0.64)
    # Corrugated roof standing seams & subtle frost/snow eave trim
    for ri in range(1, 10):
        t = ri / 10.0
        rx_l = x - 14 + t * (cx - (x - 14))
        ry_l = (top_y + 28) + t * ((top_y - 12) - (top_y + 28))
        c.path("mid_architecture", f"M{_r(rx_l)},{_r(ry_l)}L{_r(rx_l)},{_r(ry_l + 6.5)}L{_r(rx_l + 1.2)},{_r(ry_l + 6.5)}L{_r(rx_l + 1.2)},{_r(ry_l)}Z", "#4D5C6E", a=0.45)
    c.path("mid_architecture", f"M{_r(x - 16)},{_r(top_y + 27)}L{_r(cx)},{_r(top_y - 12)}L{_r(x + w + 16)},{_r(top_y + 27)}L{_r(x + w + 14)},{_r(top_y + 30)}L{_r(cx)},{_r(top_y - 7.5)}L{_r(x - 14)},{_r(top_y + 30)}Z", "#745238")
    # Crisp exposed alpine timber king-post truss beams in gable
    c.rect("mid_architecture", cx - 2.4, top_y - 6, 4.8, 34, "#5A3B24")
    c.path("mid_architecture", f"M{_r(cx - 28)},{_r(top_y + 26)}L{_r(cx - 2)},{_r(top_y + 6)}L{_r(cx - 2)},{_r(top_y + 10)}L{_r(cx - 23)},{_r(top_y + 26)}Z", "#5A3B24")
    c.path("mid_architecture", f"M{_r(cx + 28)},{_r(top_y + 26)}L{_r(cx + 2)},{_r(top_y + 6)}L{_r(cx + 2)},{_r(top_y + 10)}L{_r(cx + 23)},{_r(top_y + 26)}Z", "#442C1A")
    # Triangular glowing attic gable window with center mullion
    c.poly("mid_architecture", [(cx - 17, top_y + 25), (cx, top_y + 3), (cx + 17, top_y + 25)], "#241D1B")
    c.poly("lit_night", [(cx - 13.5, top_y + 22.5), (cx, top_y + 6.5), (cx + 13.5, top_y + 22.5)], "#FFE4A2", a=0.80)
    c.rect("mid_architecture", cx - 1.1, top_y + 5.5, 2.2, 18.0, "#3C281B")
    c.rect("lit_night", cx - 1.1, top_y + 5.5, 2.2, 18.0, "#342216", a=0.86)
    # Second-floor pair of timber-mullioned alpine windows w/ green shutters & geranium boxes!
    uw_y = body_top + 20
    for wx in (x + 24, x + w - 62):
        # Forest-green wooden shutters
        c.rect("mid_architecture", wx - 9, uw_y, 8, 28, "#2E4D42")
        c.rect("mid_architecture", wx + 39, uw_y, 8, 28, "#264036")
        for sy_s in (uw_y + 4, uw_y + 10, uw_y + 16, uw_y + 22):
            c.rect("mid_architecture", wx - 7.8, sy_s, 5.6, 1.4, "#406658", a=0.65)
            c.rect("mid_architecture", wx + 40.2, sy_s, 5.6, 1.4, "#35564A", a=0.65)
        # Window recess & golden interior glow
        c.rect("mid_architecture", wx - 2, uw_y - 2, 42, 32, "#36251A")
        c.rect("mid_architecture", wx, uw_y, 38, 28, "#282224")
        c.rect("lit_night", wx + 2, uw_y + 2, 34, 24, "#FFD684", a=0.78)
        # Subtle warm curtain drapes inside upper window
        c.path("lit_night", f"M{wx + 2},{uw_y + 2}L{wx + 11},{uw_y + 2}Q{wx + 8},{uw_y + 14},{wx + 2},{uw_y + 22}Z", "#C99264", a=0.42)
        c.path("lit_night", f"M{wx + 36},{uw_y + 2}L{wx + 27},{uw_y + 2}Q{wx + 30},{uw_y + 14},{wx + 36},{uw_y + 22}Z", "#B27A4E", a=0.42)
        # Crisp window mullions
        c.rect("mid_architecture", wx + 18, uw_y, 2.0, 28, "#4A3222")
        c.rect("mid_architecture", wx, uw_y + 13, 38, 1.8, "#4A3222")
        c.rect("lit_night", wx + 18, uw_y, 2.0, 28, "#382418", a=0.88)
        c.rect("lit_night", wx, uw_y + 13, 38, 1.8, "#382418", a=0.88)
        # Wooden flower box spilling crimson/coral alpine geraniums
        c.rect("mid_architecture", wx - 3, uw_y + 27, 44, 6.2, "#5E3C26")
        c.rect("mid_architecture", wx - 3, uw_y + 27, 44, 1.6, "#885B3C")
        for fi in range(7):
            fx = wx + 1 + fi * 5.8
            c.ellipse("mid_architecture", fx, uw_y + 25.4, 3.8, 3.0, "#3A5F3E")
            if fi % 2 == 0:
                c.ellipse("mid_architecture", fx + 0.6, uw_y + 24.4, 2.1, 1.7, "#D64940")
            else:
                c.ellipse("mid_architecture", fx - 0.4, uw_y + 25.0, 1.8, 1.5, "#F08C76")
    # Small timber signage plaque centered between upper windows
    c.rect("mid_architecture", cx - 15, uw_y + 8, 30, 11, "#2A2422")
    c.rect("mid_architecture", cx - 13, uw_y + 10, 26, 7, "#4D3526")
    c.rect("lit_night", cx - 10, uw_y + 12.6, 20, 1.8, "#FFE6A8", a=0.68)
    # Veranda deck canopy, timber posts, diagonal knee braces & hanging brass lantern!
    c.rect("mid_architecture", x + 6, gy - 50, w - 12, 6.0, "#3C2B20")
    c.rect("mid_architecture", x + 6, gy - 50, w - 12, 1.8, "#6E523C")
    for px_v in (x + 12, x + w - 16):
        c.rect("mid_architecture", px_v, gy - 44, 4.2, 44, "#4A3426")
        c.path("mid_architecture", f"M{px_v + 4},{gy - 44}L{px_v + 12},{gy - 44}L{px_v + 4},{gy - 36}Z", "#3B281D")
        c.path("mid_architecture", f"M{px_v},{gy - 44}L{px_v - 8},{gy - 44}L{px_v},{gy - 36}Z", "#3B281D")
    # Rich ground-floor French doors & glowing hearth interior (zero blank yellow rect!)
    win_x, win_w = x + 18, w - 36
    c.rect("mid_architecture", win_x, gy - 44, win_w, 34, "#241D1B")
    c.rect("lit_night", win_x + 3, gy - 41, win_w - 6, 31, "#FFC86E", a=0.68)
    # Interior warm schist fireplace glow & framed print silhouettes
    c.ellipse("lit_night", cx, gy - 20, 22, 16, grad=rad_grad(cx, gy - 20, 22, "#FFEBA8", "#E0782C", 0.56, 0.0))
    c.rect("mid_architecture", win_x + 10, gy - 36, 16, 11, "#3A2820", a=0.58)
    c.rect("lit_night", win_x + 10, gy - 36, 16, 11, "#5E3B26", a=0.52)
    c.rect("mid_architecture", win_x + win_w - 30, gy - 28, 22, 3, "#362218", a=0.72)
    c.rect("lit_night", win_x + win_w - 30, gy - 28, 22, 3, "#3B2518", a=0.80)
    # Hanging interior brass pendant lamps
    for p_off in (win_w * 0.25, win_w * 0.75):
        c.rect("lit_night", win_x + p_off - 0.6, gy - 41, 1.2, 8.5, "#3C281C", a=0.78)
        c.ellipse("lit_night", win_x + p_off, gy - 31.5, 4.0, 2.2, "#FFF2C0", a=0.92)
    # French-door mullions & transom bar
    for mi in (win_x + win_w * 0.33, win_x + win_w * 0.66):
        c.rect("mid_architecture", mi - 1.2, gy - 42, 2.4, 32, "#4A3222")
        c.rect("lit_night", mi - 1.2, gy - 42, 2.4, 32, "#342216", a=0.86)
    c.rect("mid_architecture", win_x + 2, gy - 29, win_w - 4, 1.6, "#4A3222")
    c.rect("lit_night", win_x + 2, gy - 29, win_w - 4, 1.6, "#342216", a=0.84)
    # Hanging exterior glowing brass lodge lantern under veranda eave
    lan_x = x + (w - 28 if is_left else 28)
    c.rect("mid_architecture", lan_x - 0.7, gy - 44, 1.4, 6.0, "#24201E")
    c.rect("mid_architecture", lan_x - 3.6, gy - 38.5, 7.2, 2.0, "#24201E")
    c.ellipse("lit_night", lan_x, gy - 34, 3.0, 3.8, "#FFF4C4", a=0.95)
    c.glow_halo(lan_x, gy - 34, 16, "#FFE69C", "#E0882C", 0.36)
    # Alpine storytelling props flanking porch: firewood stack, leaning vintage skis & cedar bench
    fx_s = x + (20 if is_left else w - 50)
    c.rect("mid_architecture", fx_s, gy - 12, 30, 12, "#3A261A")
    for lr in range(2):
        for lc in range(5):
            lx_log = fx_s + 3.2 + lc * 5.8 + (1.6 if lr == 1 else 0)
            ly_log = gy - 3.0 - lr * 5.2
            c.ellipse("mid_architecture", lx_log, ly_log, 2.5, 2.3, "#9C744E" if (lc + lr) % 2 == 0 else "#C89C6E")
            c.ellipse("mid_architecture", lx_log, ly_log, 1.1, 1.0, "#6E4A2E")
    # Pair of leaning vintage wooden skis + poles
    sk_x = x + (w - 42 if is_left else 34)
    c.path("mid_architecture", f"M{sk_x},{gy}L{sk_x + 7},{gy - 34}L{sk_x + 9.2},{gy - 34}L{sk_x + 2.2},{gy}Z", "#B83B2E")
    c.path("mid_architecture", f"M{sk_x + 4},{gy}L{sk_x + 11},{gy - 33}L{sk_x + 13.0},{gy - 33}L{sk_x + 6.0},{gy}Z", "#2B567A")
    c.path("mid_architecture", f"M{sk_x + 10},{gy}L{sk_x + 13},{gy - 28}L{sk_x + 14.0},{gy - 28}L{sk_x + 11.0},{gy}Z", "#C8C2B8")
    # Weathered cedar lodge bench & stone lupin planter
    bx = x + (64 if is_left else w - 108)
    c.rect("mid_architecture", bx, gy - 8, 42, 2.8, "#8A6242")
    c.rect("mid_architecture", bx + 3, gy - 5.5, 3.0, 5.5, "#4E3626")
    c.rect("mid_architecture", bx + 36, gy - 5.5, 3.0, 5.5, "#4E3626")
    c.rect("mid_architecture", bx, gy - 13, 42, 2.6, "#7B5538")


def _draw_autumn_poplar(c: PlaceSceneCanvas, x: float, gy: float, h: float, seed: int) -> None:
    # Tall flame-shaped golden-amber Queenstown autumn Lombardy poplar w/ light/shadow planes
    c.rect("near_street", x - 2.4, gy - h * 0.34, 4.8, h * 0.34, "#5A4A3C")
    c.rect("near_street", x + 0.2, gy - h * 0.34, 2.2, h * 0.34, "#3A2F26", a=0.55)
    c.ellipse("near_street", x, gy + 1, 9, 2.6, "#2C221A", a=0.32)
    rng = random.Random(seed)
    shadow_cols = ["#9C6218", "#B47420", "#C68426"]
    lit_cols = ["#E8A832", "#F4C244", "#FBD864", "#D98A28"]
    for i in range(28):
        t = i / 27.0
        py = gy - h * (0.18 + t * 0.80)
        rw = 14.5 * (math.sin(t * math.pi) ** 0.78) + 3.2
        ox = rng.uniform(-rw * 0.26, rw * 0.26)
        c.ellipse("near_street", x + ox + 1.8, py + 1.2, rw * 0.62, 6.2, shadow_cols[i % 3], a=0.90)
        c.ellipse("near_street", x + ox - 1.6, py - 0.8, rw * 0.56, 5.4, lit_cols[i % 4], a=0.92)
    # Soft drifting falling golden leaves around poplar
    for _ in range(5):
        c.ellipse("near_street", x + rng.uniform(-18, 22), gy - rng.uniform(8, h * 0.62), 2.1, 1.1, "#F4C446", a=0.78)


def _draw_sky_and_queenstown(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    water_top = gy - 44
    # Crisp Southern Alps alpenglow twilight sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, water_top + 6, grad=lin_grad(0, 0, 0, water_top + 6, "#142450", "#F3A482", 0.0, 0.96))
    c.rect("sky_haze", 0, 42, PLACE_VB_W, water_top - 38, grad=lin_grad(0, 42, 0, water_top + 6, "#7A6294", "#FFE8C8", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 118, 166, 166, grad=rad_grad(480, 118, 166, "#FFF8E4", "#EC8A72", 0.36, 0.0))
    c.cirrus_streak(186, 22, 212, 2.8, "#FDE4D6", 0.28)
    c.cirrus_streak(766, 20, 198, 2.8, "#E0D6F0", 0.26)
    c.cumulus_bank(216, 48, 152, 12, "#423B6E", "#B47896", "#FFE8C8", a=0.36, seed=219)
    c.cumulus_bank(748, 46, 156, 12, "#3C3566", "#AA7090", "#FADDC2", a=0.36, seed=66)
    mx, my = 860.0, 24.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    rng_s = random.Random(21902)
    for i in range(66):
        sx, sy = rng_s.uniform(18, 942), rng_s.uniform(5, 56)
        rad = rng_s.uniform(1.1, 1.55) if i % 4 == 0 else rng_s.uniform(0.7, 1.0)
        c.ellipse("lit_night", sx, sy, rad, rad, "#FFF8DF", a=rng_s.uniform(0.45, 0.92))

    # Three soaring Southern Alps kea/hawk silhouettes drifting over the range
    for bx, by, sc in [(364, 52, 1.0), (392, 44, 0.78), (642, 48, 0.85)]:
        c.path("sky_haze", f"M{bx - 8 * sc},{by}Q{bx - 3 * sc},{by - 5 * sc},{bx},{by - 1 * sc}Q{bx + 3 * sc},{by - 5 * sc},{bx + 8 * sc},{by}Q{bx + 3 * sc},{by - 2 * sc},{bx},{by + 1.5 * sc}Q{bx - 3 * sc},{by - 2 * sc},{bx - 8 * sc},{by}Z", "#2E2C4C", a=0.68)

    # Organic asymmetric multi-ridge THE REMARKABLES massif (far haze layer + main sculpted range!)
    c.path(
        "far_horizon",
        f"M140,{water_top + 2}L178,{water_top - 48}L212,{water_top - 64}L246,{water_top - 44}L288,{water_top - 84}L332,{water_top - 72}L376,{water_top - 102}L412,{water_top - 78}L462,{water_top - 96}L518,{water_top - 110}L566,{water_top - 84}L614,{water_top - 104}L664,{water_top - 74}L712,{water_top - 88}L764,{water_top - 46}L820,{water_top + 2}Z",
        "#6C7298",
        a=0.58,
    )
    # Main jagged Remarkables silhouette: Double Cone, Single Cone & steep glacier chutes
    c.path(
        "far_horizon",
        f"M152,{water_top + 2}L188,{water_top - 36}L214,{water_top - 52}L236,{water_top - 46}L268,{water_top - 82}L286,{water_top - 78}L306,{water_top - 94}L326,{water_top - 70}L352,{water_top - 62}L390,{water_top - 114}L416,{water_top - 100}L438,{water_top - 118}L468,{water_top - 90}L494,{water_top - 82}L524,{water_top - 126}L542,{water_top - 130}L558,{water_top - 112}L578,{water_top - 118}L606,{water_top - 82}L632,{water_top - 74}L666,{water_top - 102}L688,{water_top - 86}L718,{water_top - 76}L752,{water_top - 44}L784,{water_top - 32}L814,{water_top + 2}Z",
        "#425074",
    )
    # Asymmetric sunlit rose-peach snow slopes & shaded glacier-blue couloir facets
    facets = [
        # (peak_x, peak_y, left_x, left_y, mid_x, mid_y, right_x, right_y)
        (268, water_top - 82, 236, water_top - 46, 260, water_top - 22, 286, water_top - 78),
        (306, water_top - 94, 286, water_top - 78, 304, water_top - 34, 326, water_top - 70),
        (390, water_top - 114, 352, water_top - 62, 384, water_top - 28, 416, water_top - 100),
        (438, water_top - 118, 416, water_top - 100, 444, water_top - 38, 468, water_top - 90),
        (542, water_top - 130, 494, water_top - 82, 532, water_top - 32, 558, water_top - 112),
        (578, water_top - 118, 558, water_top - 112, 582, water_top - 44, 606, water_top - 82),
        (666, water_top - 102, 632, water_top - 74, 662, water_top - 30, 688, water_top - 86),
        (718, water_top - 76, 688, water_top - 86, 712, water_top - 28, 752, water_top - 44),
    ]
    for px, py, lx, ly, mx_f, my_f, rx, ry in facets:
        c.poly("far_horizon", [(lx, ly), (px, py), (mx_f, my_f)], "#F0D4C4", a=0.80)
        c.poly("far_horizon", [(px, py), (rx, ry), (mx_f, my_f)], "#647B9E", a=0.58)
        # Crisp bright alpenglow snow cornice ridge
        c.poly("far_horizon", [(px, py), (lx + (px - lx) * 0.55, ly + (py - ly) * 0.55), (px - 5, py + 19)], "#FFF8EC", a=0.88)
        # Subtle glacier chute shadow slash
        c.poly("far_horizon", [(px - 2, py + 10), (mx_f + 4, my_f + 4), (mx_f - 3, my_f - 8)], "#334264", a=0.40)
    # Soft rose-lavender alpine valley mist veil across lower flank
    c.rect("far_horizon", 148, water_top - 36, 664, 34, grad=lin_grad(0, water_top - 36, 0, water_top - 2, "#F2CFC6", "#F2CFC6", 0.0, 0.24))
    # Dark conifer foothill bank along far shore + dotted alpine cabins & conifers
    c.path("far_horizon", f"M158,{water_top + 2}Q280,{water_top - 20},388,{water_top - 16}Q492,{water_top - 24},622,{water_top - 15}Q726,{water_top - 22},810,{water_top + 2}Z", "#264642")
    rng_t = random.Random(21977)
    for tx in range(186, 780, 14):
        th = rng_t.uniform(8, 17)
        ty = water_top - rng_t.uniform(4, 15)
        c.poly("far_horizon", [(tx - 4, ty + 6), (tx, ty - th), (tx + 4, ty + 6)], rng_t.choice(["#1C3836", "#23423C", "#2C4E46"]), a=0.90)
    for cx_d in (284, 326, 412, 598, 636, 694):
        c.rect("far_horizon", cx_d, water_top - 10, 5.5, 4.0, "#6E523E")
        c.ellipse("lit_night", cx_d + 2.6, water_top - 8.2, 1.5, 1.2, "#FFE49C", a=0.88)

    # Deep glacial sapphire Lake Wakatipu waters reflecting Remarkables & alpenglow!
    c.rect("mid_water", 0, water_top, PLACE_VB_W, 48, grad=lin_grad(0, water_top, 0, gy + 2, "#123458", "#1E587E"))
    c.ellipse("mid_water", 480, water_top + 14, 180, 14, grad=rad_grad(480, water_top + 14, 180, "#F2C6B0", "#18466C", 0.30, 0.0))
    # Inverted faint mountain alpenglow reflections mirrored onto calm lake
    for rx_m, rw_m in [(306, 26), (438, 36), (542, 40), (666, 30)]:
        c.poly("mid_water", [(rx_m - rw_m, water_top + 1), (rx_m, water_top + 20), (rx_m + rw_m, water_top + 1)], "#E4C8C4", a=0.14)
    rng_w = random.Random(21999)
    for i in range(42):
        c.wave_glint("mid_water", rng_w.uniform(160, 800), water_top + rng_w.uniform(3, 39), rng_w.uniform(18, 48), 1.3, "#FFF0D8" if abs(i - 20) < 9 else "#A2D4EE", 0.36)

    # Distant tiny white sailboat gliding peacefully east of TSS Earnslaw
    sbx, sby = 656.0, water_top + 15.0
    c.path("mid_water", f"M{sbx - 9},{sby}Q{sbx},{sby + 2.8},{sbx + 9},{sby}L{sbx + 7},{sby + 2.2}L{sbx - 7},{sby + 2.2}Z", "#F2ECE0")
    c.poly("mid_water", [(sbx, sby - 1.2), (sbx, sby - 19), (sbx + 8.5, sby - 1.2)], "#FAF6EE", a=0.92)
    c.poly("mid_water", [(sbx - 1, sby - 1.2), (sbx - 1, sby - 14), (sbx - 6.5, sby - 1.2)], "#DCE8F2", a=0.82)
    c.wave_glint("mid_water", sbx - 6, sby + 3.8, 12, 1.0, "#EAF6FF", 0.40)

    # Iconic 1912 vintage steamship TSS Earnslaw!
    _draw_tss_earnslaw(c, 496.0, water_top + 24.0)

    # Flanking Queenstown cedar alpine lodges & fiery golden Lombardy poplars!
    _draw_alpine_lodge(c, 8, 178, 92, True)
    _draw_alpine_lodge(c, 774, 178, 92, False)
    _draw_autumn_poplar(c, 212, gy, 112, 21911)
    _draw_autumn_poplar(c, 250, gy, 90, 21912)
    _draw_autumn_poplar(c, 710, gy, 92, 21913)
    _draw_autumn_poplar(c, 748, gy, 114, 21914)

    # Timber lakefront guardrail, mooring bollards & warm heritage Queenstown lamps
    c.rect("near_street", 186, gy - 14, 588, 2.2, "#5E4634")
    c.rect("near_street", 186, gy - 7.5, 588, 1.3, "#4A3628", a=0.86)
    for rx_p in range(202, 770, 28):
        c.rect("near_street", rx_p, gy - 14, 2.2, 14, "#4A3628")
        c.ellipse("near_street", rx_p + 1.1, gy + 1.2, 3.2, 1.1, "#2A2018", a=0.30)
    # Rope-wrapped cedar mooring bollards along pier edge
    for bpx in (356, 614):
        c.rect("near_street", bpx - 3.6, gy - 9.5, 7.2, 9.5, "#5A4230")
        c.rect("near_street", bpx - 4.4, gy - 10.6, 8.8, 2.2, "#745840")
        c.rect("near_street", bpx - 3.9, gy - 6.8, 7.8, 1.4, "#C8AC80")
        c.rect("near_street", bpx - 3.9, gy - 4.4, 7.8, 1.4, "#B89A6E")
        c.ellipse("near_street", bpx + 2, gy + 1.6, 6.2, 1.8, "#261C14", a=0.34)
    for lx_p in (296, 424, 568, 668):
        c.rect("near_street", lx_p - 3.0, gy - 5, 6.0, 5, "#2A2426")
        c.rect("near_street", lx_p - 1.5, gy - 40, 3.0, 36, "#3A322E")
        c.rect("near_street", lx_p - 4.6, gy - 46.5, 9.2, 2.0, "#24201E")
        c.ellipse("lit_night", lx_p, gy - 42, 4.0, 4.0, "#FFF6CE", a=0.95)
        c.glow_halo(lx_p, gy - 42, 16, "#FFE69C", "#E89834", 0.34)

    # Warm weathered cedar-plank lakefront pier dusted w/ nail pairs & golden poplar leaves!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#9E8268", "#6E5846"))
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 6.5, "#8E7A6A", a=0.90)
    for ry in (gy + 16, gy + 32, gy + 50, gy + 68):
        c.rect("ground_surface", 0, ry, PLACE_VB_W, 1.3, "#4A3628", a=0.45)
    for sx_p in range(0, int(PLACE_VB_W), 48):
        c.rect("ground_surface", sx_p, gy + 6.5, 1.1, 81.5, "#4A3628", a=0.28)
        for ry_n in (gy + 11, gy + 24, gy + 41, gy + 59):
            c.ellipse("ground_surface", sx_p + 3.2, ry_n, 0.9, 0.9, "#36281E", a=0.42)
            c.ellipse("ground_surface", sx_p - 2.6, ry_n + 2.0, 0.9, 0.9, "#36281E", a=0.42)
    rng = random.Random(219)
    for gi in range(620):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 8, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#F6E8D8" if gi % 2 else "#38281E", a=0.22)
    for _ in range(68):
        px_l = rng.uniform(150, 320) if rng.random() < 0.5 else rng.uniform(640, 810)
        c.ellipse("ground_surface", px_l, rng.uniform(gy + 8, gy + 58), 2.3, 1.25, "#F0BA42" if rng.random() < 0.65 else "#D88428", a=0.84)
    for lx_p in (98, 296, 424, 568, 668, 862):
        c.ellipse("ground_surface", lx_p, gy + 22, 48, 12, grad=rad_grad(lx_p, gy + 22, 48, "#FFE2A2", "#6E5846", 0.24, 0.0))


def build_queenstown() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "nz/queenstown",
        "Queenstown",
        "The Remarkables · Lake Wakatipu · TSS Earnslaw · Poplars",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_queenstown(c)
    return c.to_scene_dict()
