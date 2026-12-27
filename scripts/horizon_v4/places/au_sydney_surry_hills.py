"""#218 Australia · Sydney · Surry Hills — v6.2 Master-Craft Lineless Gouache Scene.

Monument Valley x Studio Ghibli x Crown Street Jacarandas & Filigree Terraces:
  - Soft golden-lilac Sydney dusk sky w/ crescent moon, wispy cirrus,
    drifting cumulus & Random(21802) starfield
  - Iconic SURRY HILLS Victorian terrace streetscape:
      • Alternating sage, parchment-cream, terracotta-rose & charcoal
        Victorian terrace rowhouses with tall French windows, pitched slate
        roofs, brick chimneys & ornate iron filigree balconies
      • Flanking leafy purple JACARANDA trees arcing softly over the
        bluestone lane, showering lilac blossom petals onto the sidewalk!
      • Corner specialty espresso bar w/ striped awning, tiny marble
        coffee tables, hanging brass pendants & vintage commuter bikes
  - Classic warm gas-era streetlamps, brick-bordered sandstone pavement &
    tranquil neighborhood dusk vista
"""

from __future__ import annotations

import random
from typing import Any

from horizon_v4.builder import _r, lin_grad, rad_grad
from horizon_v4.place_canvas import PLACE_GROUND_Y, PLACE_VB_W, PlaceSceneCanvas


def _draw_surry_terrace(
    c: PlaceSceneCanvas, x: float, w: float, top_y: float, wt: str, wb: str, iron: str, trim: str, has_cafe: bool
) -> None:
    gy = c.ground_y
    c.rect("mid_architecture", x, top_y, w, gy - top_y, grad=lin_grad(x, top_y, x, gy, wt, wb))
    for ry in range(int(top_y + 10), int(gy - 46), 8):
        c.rect("mid_architecture", x + 2, ry, w - 4, 0.85, "#3E3834", a=0.22)
    # Pitched Welsh-slate roof edge + twin red-brick chimney stacks
    c.poly("mid_architecture", [(x, top_y), (x + 12, top_y - 16), (x + w - 12, top_y - 16), (x + w, top_y)], "#3D4652")
    for ch_x in (x + 18, x + w - 34):
        c.rect("mid_architecture", ch_x, top_y - 28, 16, 16, "#9A4E3C")
        c.rect("mid_architecture", ch_x - 2, top_y - 30, 20, 3.0, "#6E362A")
        for cp_x in (ch_x + 3, ch_x + 9.5):
            c.rect("mid_architecture", cp_x, top_y - 35, 3.6, 5.2, "#B8664E")
    # Classic ornate Victorian cornice pediment & bracket scroll trim
    cx = x + w * 0.5
    c.rect("mid_architecture", x - 2, top_y - 3.5, w + 4, 5.0, trim)
    c.path("mid_architecture", f"M{cx - 24},{top_y - 2}Q{cx},{top_y - 17},{cx + 24},{top_y - 2}Z", trim)
    # Upper paired tall Victorian French doors opening onto lacework balcony
    for wi in range(2):
        wx = x + 20 + wi * (w - 40 - 28)
        wy = top_y + 18
        c.rect("mid_architecture", wx - 2.5, wy - 2.5, 33, 38, trim)
        c.rect("mid_architecture", wx, wy, 28, 33, "#242022")
        c.rect("lit_night", wx + 2, wy + 2, 24, 29, "#FFE29E" if (wi + int(x)) % 2 == 0 else "#FFD380", a=0.78)
        c.rect("mid_architecture", wx + 13.3, wy, 1.4, 33, trim)
        c.rect("lit_night", wx + 13.3, wy, 1.4, 33, "#3A3430", a=0.80)
        c.rect("mid_architecture", wx, wy + 15.5, 28, 1.2, trim)
        c.rect("lit_night", wx, wy + 15.5, 28, 1.2, "#3A3430", a=0.80)
    # Signature ornate Surry Hills iron filigree veranda balcony!
    by = top_y + 53
    c.rect("mid_architecture", x - 2, by, w + 4, 2.4, iron)
    c.rect("mid_architecture", x - 2, by + 13, w + 4, 2.2, iron)
    for rx in range(int(x + 4), int(x + w - 2), 8):
        c.rect("mid_architecture", rx, by, 1.2, 13.5, iron)
        c.ellipse("mid_architecture", rx + 3.5, by + 6.5, 2.0, 2.2, iron, a=0.72)
    # Ground-floor entry door or specialty espresso bar corner!
    if has_cafe:
        c.rect("mid_architecture", x + 10, gy - 44, w - 20, 44, "#231E1E")
        c.rect("lit_night", x + 14, gy - 40, w - 28, 36, "#F8CA7A", a=0.70)
        for pi_l in (x + w * 0.30, x + w * 0.50, x + w * 0.70):
            c.rect("lit_night", pi_l - 0.5, gy - 40, 1.0, 9.0, "#3E302C", a=0.72)
            c.ellipse("lit_night", pi_l, gy - 30, 2.6, 2.2, "#FFF6D4", a=0.92)
        c.scalloped_awning("mid_architecture", x + 6, gy - 46, w - 12, 8.0, 6, "#2E6E58", "#FAF5EC", "#231C1A")
        # Sidewalk round marble espresso table & cups
        tx_c = x + w * 0.5
        c.rect("near_street", tx_c - 10, gy - 12, 20, 2.2, "#F6F1E6")
        c.rect("near_street", tx_c - 1.2, gy - 9.8, 2.4, 9.8, "#322A26")
        c.rect("near_street", tx_c - 2.2, gy - 14.4, 3.8, 2.2, "#FAF6EE")
    else:
        # Elegant arched terrace parlor window & paneled timber front door
        c.rect("mid_architecture", x + 18, gy - 40, 28, 40, "#24363E")
        c.rect("mid_architecture", x + 21, gy - 36, 22, 34, "#2E544C" if int(x) % 2 == 0 else "#8C3B3A")
        c.ellipse("mid_architecture", x + 39, gy - 18, 1.6, 1.6, "#E2B652")
        c.rect("mid_architecture", x + 60, gy - 36, 44, 24, "#242022")
        c.rect("lit_night", x + 62, gy - 34, 40, 20, "#FFE29E", a=0.76)
        c.rect("mid_architecture", x + 81.3, gy - 36, 1.4, 24, trim)
        c.rect("lit_night", x + 81.3, gy - 36, 1.4, 24, "#3A3430", a=0.80)


def _draw_jacaranda(c: PlaceSceneCanvas, x: float, gy: float, h: float, lean: float, seed: int) -> None:
    tx, ty = x + lean, gy - h
    c.path("near_street", f"M{x - 4.0},{gy}Q{x + lean * 0.4 - 2.0},{gy - h * 0.54},{tx - 1.6},{ty + 8}L{tx + 1.6},{ty + 8}Q{x + lean * 0.4 + 2.0},{gy - h * 0.54},{x + 4.0},{gy}Z", "#524136")
    c.path("near_street", f"M{tx},{ty + 20}Q{tx - 14},{ty + 8},{tx - 24},{ty + 2}L{tx - 22},{ty - 1}Q{tx - 12},{ty + 5},{tx},{ty + 16}Z", "#524136")
    c.path("near_street", f"M{tx},{ty + 18}Q{tx + 14},{ty + 6},{tx + 24},{ty - 1}L{tx + 26},{ty + 2}Q{tx + 16},{ty + 8},{tx},{ty + 22}Z", "#524136")
    cols = ["#5C448C", "#785EA8", "#967EC8", "#B69EE4"]
    for ox, oy, rx, ry, col in [(-20, 2, 16, 8.2, cols[0]), (20, 2, 16, 8.2, cols[1]), (-5, -13, 20, 9.4, cols[2]), (9, -5, 17, 8.5, cols[1]), (0, -21, 14, 7.6, cols[3])]:
        c.ellipse("near_street", tx + ox, ty + oy, rx, ry, col)
    rng = random.Random(seed)
    for _ in range(56):
        c.ellipse("near_street", tx + rng.uniform(-34, 34), ty + rng.uniform(-28, 10), rng.uniform(1.9, 3.2), rng.uniform(1.2, 2.0), cols[3] if rng.random() < 0.58 else cols[1], a=0.90)


def _draw_sky_and_surry_hills(c: PlaceSceneCanvas) -> None:
    gy = c.ground_y
    # Soft golden-lilac Surry Hills dusk sky
    c.rect("sky_haze", 0, 0, PLACE_VB_W, 198, grad=lin_grad(0, 0, 0, 198, "#222E64", "#F4A688", 0.0, 0.96))
    c.rect("sky_haze", 0, 42, PLACE_VB_W, 156, grad=lin_grad(0, 42, 0, 198, "#8C70A4", "#FFEAC8", 0.0, 0.42))
    c.ellipse("sky_haze", 480, 118, 156, 156, grad=rad_grad(480, 118, 156, "#FFF8E4", "#E88B82", 0.36, 0.0))
    c.cirrus_streak(186, 22, 208, 2.8, "#FDE4D6", 0.28)
    c.cirrus_streak(766, 20, 198, 2.8, "#E2DCEB", 0.26)
    c.cumulus_bank(216, 48, 150, 12, "#463F74", "#B67E9E", "#FFE8CA", a=0.36, seed=218)
    c.cumulus_bank(748, 46, 156, 12, "#40386E", "#AC7494", "#FADDC4", a=0.36, seed=79)
    mx, my = 860.0, 24.0
    c.path("sky_haze", f"M{_r(mx - 3.6)},{_r(my - 6.6)}Q{_r(mx + 5.8)},{_r(my)},{_r(mx - 3.6)},{_r(my + 6.6)}Q{_r(mx + 1.4)},{_r(my)},{_r(mx - 3.6)},{_r(my - 6.6)}Z", "#FFF8E2", a=0.94)
    c.glow_halo(mx, my, 16, "#FFF4CE", "#F2BE86", 0.28)
    rng_s = random.Random(21802)
    for i in range(60):
        sx, sy = rng_s.uniform(18, 942), rng_s.uniform(5, 56)
        rad = rng_s.uniform(1.1, 1.55) if i % 4 == 0 else rng_s.uniform(0.7, 1.0)
        c.ellipse("lit_night", sx, sy, rad, rad, "#FFF8DF", a=rng_s.uniform(0.45, 0.90))

    # Charming continuous Surry Hills Victorian filigree terrace row!
    terraces = [
        (8, 158, 96, "#EFE4D0", "#CEC0A8", "#232226", "#FAF4E6", True),
        (166, 156, 92, "#92B4A8", "#6C8E82", "#1F2626", "#F6EFE2", False),
        (322, 158, 98, "#D4968A", "#AA6E64", "#241E22", "#FAF4E6", False),
        (480, 158, 90, "#ECE0CC", "#C6B8A0", "#222428", "#FAF4E6", True),
        (638, 156, 96, "#7A8D9A", "#566674", "#1E2226", "#F2EEE4", False),
        (794, 158, 92, "#C89878", "#9E7256", "#26201E", "#FAF4E6", True),
    ]
    for sx, sw, ty, wt, wb, iron, trim, cafe in terraces:
        _draw_surry_terrace(c, sx, sw, ty, wt, wb, iron, trim, cafe)

    # Blooming purple Jacaranda street trees framing Crown Street vista!
    _draw_jacaranda(c, 226, gy, 92, 12, 21811)
    _draw_jacaranda(c, 480, gy, 88, 6, 21812)
    _draw_jacaranda(c, 734, gy, 94, -12, 21813)

    # Classic warm wrought-iron gas-era streetlamps & potted rosemary urns
    for lx_p in (166, 322, 638, 794):
        c.rect("near_street", lx_p - 2.6, gy - 4, 5.2, 4, "#242428")
        c.rect("near_street", lx_p - 1.5, gy - 42, 3.0, 38, "#2C2E34")
        c.ellipse("lit_night", lx_p, gy - 44, 4.0, 4.0, "#FFF6CE", a=0.95)
        c.glow_halo(lx_p, gy - 44, 15, "#FFE69C", "#E89834", 0.32)

    # Bluestone & brick-edged Surry Hills sidewalk drenched in fallen jacaranda petals!
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 88, grad=lin_grad(0, gy, 0, 320, "#948E92", "#68626C"))
    c.rect("ground_surface", 0, gy, PLACE_VB_W, 7.5, "#A85E48", a=0.88)
    for bx_s in range(0, int(PLACE_VB_W), 16):
        c.rect("ground_surface", bx_s, gy, 1.2, 7.5, "#5E2E22", a=0.45)
    for ry in (gy + 22, gy + 42, gy + 64):
        c.rect("ground_surface", 0, ry, PLACE_VB_W, 1.1, "#403C44", a=0.38)
    for sx_p in range(0, int(PLACE_VB_W), 62):
        c.rect("ground_surface", sx_p, gy + 7.5, 1.0, 80.5, "#403C44", a=0.25)
    rng = random.Random(218)
    for gi in range(690):
        c.rect("ground_surface", rng.uniform(4, 956), rng.uniform(gy + 9, 318), 2.0 if gi % 4 == 0 else 1.3, 1.0, "#F6EFE8" if gi % 2 else "#302C34", a=0.24)
    # Lush lilac jacaranda blossom carpet scattered down the whole street!
    for _ in range(96):
        c.ellipse("ground_surface", rng.uniform(40, 920), rng.uniform(gy + 8, gy + 58), 2.2, 1.25, "#A68EE0" if rng.random() < 0.65 else "#8468BC", a=0.82)
    for lx_p in (88, 166, 322, 480, 638, 794, 872):
        c.ellipse("ground_surface", lx_p, gy + 22, 48, 12, grad=rad_grad(lx_p, gy + 22, 48, "#FFE2A2", "#68626C", 0.24, 0.0))


def build_surry_hills() -> dict[str, Any]:
    c = PlaceSceneCanvas(
        "au/sydney/surry_hills",
        "Surry Hills",
        "Filigree Terraces · Jacarandas · Espresso Corner · Bluestone",
        ground_y=PLACE_GROUND_Y,
    )
    _draw_sky_and_surry_hills(c)
    return c.to_scene_dict()
