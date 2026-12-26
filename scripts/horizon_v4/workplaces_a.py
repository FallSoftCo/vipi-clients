"""Workplaces Wave A (#47–#50) for Horizon v4.5+ (lineless Monument Valley x Ghibli)."""

from __future__ import annotations

from typing import Any

from .builder import BuildingCanvas, GROUND_Y, deep, lin_grad, lit, mix, rad_grad, shade


def build_workplaces_a() -> list[dict[str, Any]]:
    return [
        _modern_office_tower(),
        _creative_tech_studio(),
        _fire_station(),
        _medical_pharmacy(),
    ]


def _modern_office_tower() -> dict[str, Any]:
    b = BuildingCanvas("modern_office_tower", "Office Tower", "workplace", ["urban"], "global", "office")
    # Rooftop garden penthouse glass lounge & brushed-steel bulkhead
    b.rect(113, 19, 22, 23, "#4A5A68", rx=1.0)
    b.rect(116, 22, 16, 15, "#364450", rx=0.6)
    for ly in (24.5, 27.5, 30.5, 33.5):
        b.rect(117.5, ly, 13, 1.3, "#627484", a=0.72)
    # Subtle rooftop aviation beacon dot
    b.ellipse(132.5, 17.5, 1.3, 1.3, "#C84A44")
    b.ellipse(132.5, 17.5, 1.9, 1.9, "#FF7A68", a=0.88, is_lit=True)
    # Stepped-back sunlit rooftop conservatory lounge
    b.rect(62, 22, 48, 20, "#3A4854", rx=1.2)
    b.rect(64, 24, 44, 16, grad=lin_grad(64, 24, 64, 40, "#6E98AE", "#A2C2CE"))
    b.rect(64, 24, 44, 16, grad=lin_grad(64, 24, 64, 40, "#FFEEC0", "#EA9B42"), a=0.84, is_lit=True)
    # Timber rafters & Edison pendants inside rooftop conservatory (redrawn on Blue Hour)
    for is_l in (False, True):
        for mx in (75, 86, 97):
            b.rect(mx, 24, 1.6, 16, "#2E3A44", a=0.90, is_lit=is_l)
        b.rect(64, 24, 44, 2.2, "#5E3C2A", a=0.85, is_lit=is_l)
        b.rect(64, 34, 44, 1.2, "#2E3A44", a=0.72, is_lit=is_l)
        for px in (69.5, 80.5, 91.5, 102.5):
            b.rect(px - 0.3, 25.8, 0.6, 4.0, "#2A2C30", is_lit=is_l)
            b.ellipse(px, 30.6, 1.3, 1.2, "#FFF6C8" if is_l else "#EEDAA6", a=0.92, is_lit=is_l)
    b.rect(59, 19.6, 54, 3.0, "#465664", rx=0.8)
    # Rooftop cedar pergola on left terrace with warm string bulbs & parapet shrubbery
    b.rect(44, 26, 2.2, 16, "#5C3D28")
    b.rect(58, 26, 2.2, 16, "#5C3D28")
    b.rect(42, 24.4, 20, 2.4, "#8C5E3C", rx=0.6)
    for sx in (45, 49, 53, 57):
        b.rect(sx, 26.8, 1.2, 1.1, "#4C3220")
        b.ellipse(sx + 0.6, 29.0, 1.0, 1.0, "#FFF4BC", a=0.92, is_lit=True)
    b.foliage(52, 37, 9.5, 6.2, "#3A5F46", "#5E8B60", "#9FC28C", seed=471)
    # Main warm-limestone & shaded-slate tower mass (two-plane architectural depth)
    b.two_plane_wall(44, 42, 76, 30, GROUND_Y - 42, "#D9CFC0", texture="stone", plinth=False, seed=63)
    # Subtle cooler slate tint wash over shaded right return glass wall
    b.rect(120, 42, 30, GROUND_Y - 42, "#6E8292", a=0.42)
    # Projecting stepped stone parapet cornice + drop shadow
    b.cornice_dentils(41, 39.2, 111.5, 4.6, "#50606E", hi="#90A0AE", shadow_col="#2A3440", step=7.2, side_split_x=120)
    b.eaves_shadow(44, 43.8, 106, 4.5)
    # Vertical limestone pilasters framing 3 crisp curtain-wall bays across 5 office floors
    for px in (44, 68.5, 93.0, 117.5):
        b.rect(px, 43.8, 3.0, 99.2, "#E8E0D2" if px < 117 else "#C8BEB0")
        b.rect(px + 0.5, 44.0, 0.8, 98.0, "#FFF8EC", a=0.38)
    # Office floor rows with projecting horizontal charcoal sun-shade fins & varied lit interiors
    lit_pattern = {
        (0, 0): "warm", (0, 1): "cool", (0, 2): "warm",
        (1, 0): "dim",  (1, 1): "warm", (1, 2): "cool",
        (2, 0): "warm", (2, 1): "warm", (2, 2): "warm",
        (3, 0): "cool", (3, 1): "dim",  (3, 2): "warm",
        (4, 0): "warm", (4, 1): "warm", (4, 2): "dim",
    }
    for fi, ry in enumerate((49, 68, 87, 106, 125)):
        # Projecting horizontal brise-soleil slab fin & subtle under-shadow
        b.rect(43.2, ry + 13.6, 77.2, 2.2, "#465664", rx=0.4)
        b.rect(44.0, ry + 15.8, 76.0, 1.5, "#303A46", a=0.30)
        b.rect(120.0, ry + 13.6, 30.8, 2.2, "#32404C", rx=0.3)
        for bi, cx in enumerate((48.2, 72.7, 97.2)):
            bw, bh = 18.6, 12.6
            mode = lit_pattern[(fi, bi)]
            b.rect(cx - 0.8, ry - 0.8, bw + 1.6, bh + 1.6, "#364652", rx=0.9)
            b.rect(cx, ry, bw, bh, grad=lin_grad(cx, ry, cx + bw, ry + bh, "#6C92A8", "#9AC0CE"))
            # Diagonal glass sky reflection slice
            b.poly([(cx + 1.0, ry + bh), (cx + 6.5, ry), (cx + 9.2, ry), (cx + 3.7, ry + bh)], "#DCECF2", a=0.26)
            if mode == "warm":
                b.rect(cx, ry, bw, bh, grad=lin_grad(cx, ry, cx, ry + bh, "#FFF1BE", "#E89E44"), a=0.86, is_lit=True)
            elif mode == "dim":
                b.rect(cx, ry, bw, bh, grad=lin_grad(cx, ry, cx, ry + bh, "#E8D2A0", "#C08242"), a=0.48, is_lit=True)
            # Varied lived-in interior silhouettes (blinds, bookshelf, desk lamp, ficus) + crisp mullions
            for is_l in ((False, True) if mode in ("warm", "dim") else (False,)):
                b.rect(cx + bw * 0.5 - 0.5, ry, 1.0, bh, "#2F3D48", a=0.85, is_lit=is_l)
                tag = (fi * 3 + bi) % 5
                if tag == 0:
                    b.rect(cx, ry, bw, 3.6, "#564A40", a=0.40 if not is_l else 0.34, is_lit=is_l)
                elif mode == "warm" and tag == 1:
                    b.rect(cx + 2.0, ry + 7.2, 4.4, 5.4, "#3E302C", a=0.46, is_lit=is_l)
                elif mode == "warm" and tag == 2:
                    b.ellipse(cx + 14.0, ry + 5.2, 1.05, 0.95, "#FFF8D0" if is_l else "#EAD090", a=0.88, is_lit=is_l)
                    b.rect(cx + 11.4, ry + 9.2, 5.4, 3.4, "#40322E", a=0.40, is_lit=is_l)
                elif mode == "warm" and tag == 3:
                    b.ellipse(cx + 4.2, ry + 8.6, 2.4, 2.8, "#35503A", a=0.52, is_lit=is_l)
                    b.rect(cx + 3.0, ry + 10.6, 2.4, 2.0, "#6A4838", a=0.52, is_lit=is_l)
                elif mode == "warm" and tag == 4:
                    b.rect(cx + 2.0, ry + 9.4, 14.6, 3.2, "#3E302C", a=0.34, is_lit=is_l)
        # Shaded right return ribbon window bay
        b.rect(125.0, ry - 0.5, 19.6, 13.2, "#2E3C48", rx=0.7)
        b.rect(125.8, ry + 0.3, 18.0, 11.6, "#547286")
        if fi in (1, 3):
            b.rect(125.8, ry + 0.3, 18.0, 11.6, "#F4CA7C", a=0.58, is_lit=True)
        for is_l in ((False, True) if fi in (1, 3) else (False,)):
            b.rect(134.3, ry + 0.3, 1.0, 11.6, "#2A3642", a=0.86, is_lit=is_l)
    # Shaded right return ground-floor vertical cedar slat screen & frosted side exit portal
    b.rect(125.0, 145.2, 19.6, 24.2, "#2D3944", rx=0.6)
    b.rect(126.2, 146.4, 17.2, 23.0, "#3F5464")
    b.rect(126.8, 147.0, 16.0, 7.6, "#628296")
    b.rect(126.8, 147.0, 16.0, 7.6, "#F4CA7C", a=0.62, is_lit=True)
    for sx in (128.0, 131.0, 134.0, 137.0, 140.0):
        b.rect(sx, 155.8, 1.5, 13.4, "#5E4230", a=0.82)
    for is_l in (False, True):
        b.rect(134.3, 147.0, 1.0, 7.6, "#2A3642", is_lit=is_l)
    b.brass_sconce(122.4, 152.5, 2.5)
    # Sleek bronze-charcoal cantilevered lobby canopy + soffit downlights
    b.rect(42.5, 141.6, 80.5, 3.6, "#34404C", rx=0.8)
    b.rect(42.5, 141.2, 80.5, 1.0, "#7E8E9C", a=0.56)
    for dlx in (56, 72, 92, 108):
        b.ellipse(dlx, 145.1, 1.4, 0.7, "#FFEFA8", a=0.90, is_lit=True)
    # Double-height glowing lobby glass atrium with interior reception & pendant globes
    b.rect(48, 145.2, 68, 26.8, "#2C3842")
    b.glow_halo(82, 160, 26.0, "#FFEAB0", "#E89C44", 0.38)
    b.rect(50, 146.6, 64, 25.4, grad=lin_grad(50, 146.6, 50, 172, "#6E8EA0", "#B4CBD4"))
    b.rect(50, 146.6, 64, 25.4, grad=lin_grad(50, 146.6, 50, 172, "#FFF2C0", "#E89A42"), a=0.86, is_lit=True)
    for is_l in (False, True):
        # Vertical bronze mullions + double-entry door transom
        for mx in (64.5, 76.5, 87.5, 99.5):
            b.rect(mx, 146.6, 1.4, 25.4, "#2B3640", is_lit=is_l)
        b.rect(50, 155.8, 64, 1.4, "#2B3640", is_lit=is_l)
        # Interior reception desk silhouette & lobby globe pendants
        b.rect(54.5, 164.0, 18.0, 8.0, "#523A2E", a=0.68 if is_l else 0.78, is_lit=is_l)
        for px in (58, 82, 106):
            b.rect(px - 0.3, 146.6, 0.6, 5.2, "#2A2E34", is_lit=is_l)
            b.ellipse(px, 152.6, 1.7, 1.6, "#FFF8D4" if is_l else "#F0DFB0", a=0.95, is_lit=is_l)
    # Stone plaza curb base plinth
    b.rect(40, 169.4, 112, 2.6, "#9A968E", rx=0.4)
    # Anchored plaza planters with slender birch trees flanking tower
    for tx, seed in ((27.0, 472), (166.0, 473)):
        b.rect(tx - 6.8, 164.2, 13.6, 7.8, "#B4ACA0", rx=0.8)
        b.rect(tx - 7.4, 163.4, 14.8, 1.8, "#D4CCC0", rx=0.5)
        # White birch trunk with delicate dark horizontal bark ticks & fork
        b.rect(tx - 1.3, 143.0, 2.6, 21.0, "#DDD6CA")
        b.beam(tx, 149.0, tx - 3.6, 143.0, 1.1, "#DDD6CA")
        for by in (148.0, 154.0, 159.0):
            b.rect(tx - 1.1, by, 1.6, 0.8, "#5A5248", a=0.72)
        b.foliage(tx, 138.0, 10.6, 10.0, "#3D6248", "#689462", "#AED090", seed=seed)
    return b.to_dict()


def _creative_tech_studio() -> dict[str, Any]:
    b = BuildingCanvas("creative_tech_studio", "Tech Studio", "workplace", ["urban", "suburban"], "global", "office")
    # Iconic 3-bay north-light sawtooth skylight roof glowing warmly at Blue Hour
    for sx in (38, 69, 100):
        # Vertical north-facing skylight glass pane
        b.rect(sx, 25, 3.6, 21, "#323E48")
        b.poly([(sx, 25), (sx + 31, 46), (sx, 46)], grad=lin_grad(sx, 25, sx + 31, 46, "#667886", "#3E4C58"))
        # Sloped bright zinc fascia ridge cap along skylight diagonal
        b.beam(sx, 25.0, sx + 31.0, 45.2, 2.2, "#8C9CA8")
        # Crisp triangular glowing clerestory skylight window facing left
        b.poly([(sx + 2.0, 29.0), (sx + 22.0, 43.4), (sx + 2.0, 43.4)], "#6D94A8")
        b.poly([(sx + 2.0, 29.0), (sx + 22.0, 43.4), (sx + 2.0, 43.4)], grad=lin_grad(sx, 29, sx + 18, 44, "#FFF4C2", "#E89C42"), a=0.88, is_lit=True)
        for is_l in (False, True):
            b.rect(sx + 8.6, 33.4, 1.0, 10.0, "#2E3A44", is_lit=is_l)
            b.rect(sx + 15.0, 38.0, 1.0, 5.4, "#2E3A44", is_lit=is_l)
    # Main honey-cedar & charcoal-steel Williamsburg loft mass
    b.two_plane_wall(34, 46, 94, 30, GROUND_Y - 46, "#C99664", texture="wood", plinth=False, seed=65)
    b.rect(128, 46, 30, GROUND_Y - 46, "#4A4440", a=0.36)
    # Projecting riveted steel I-beam cornice + cast shadow
    b.rect(28, 43.0, 133, 4.8, "#34404A", rx=0.8)
    b.rect(28, 42.6, 133, 1.2, "#788894", a=0.58)
    for rx in range(36, 158, 12):
        b.ellipse(rx, 45.4, 0.7, 0.7, "#1F262C", a=0.72)
    b.eaves_shadow(34, 47.8, 124, 4.6)
    # Upper loft industrial steel-mullioned windows with Edison pendants & rafters
    for wx, ww in ((42, 38), (86, 36)):
        b.rect(wx - 1.0, 53.0, ww + 2.0, 23.0, "#2D3842", rx=0.8)
        b.rect(wx, 54.0, ww, 21.0, grad=lin_grad(wx, 54, wx, 75, "#749CAE", "#A8C6CE"))
        b.poly([(wx + 2.0, 75), (wx + 8.0, 54), (wx + 11.2, 54), (wx + 5.2, 75)], "#E2EFF4", a=0.26)
        b.rect(wx, 54.0, ww, 21.0, grad=lin_grad(wx, 54, wx, 75, "#FFF2C0", "#EA9B42"), a=0.86, is_lit=True)
        for is_l in (False, True):
            for frac in (0.33, 0.67):
                b.rect(wx + ww * frac - 0.5, 54.0, 1.0, 21.0, "#2C3740", is_lit=is_l)
            b.rect(wx, 64.2, ww, 1.0, "#2C3740", is_lit=is_l)
            for px in (wx + ww * 0.25, wx + ww * 0.75):
                b.rect(px - 0.3, 54.0, 0.6, 5.2, "#2A2E34", is_lit=is_l)
                b.ellipse(px, 59.8, 1.25, 1.15, "#FFF8D4" if is_l else "#F0DFB0", a=0.92, is_lit=is_l)
    # Shadow cast underneath cantilevered mezzanine studio bay
    b.rect(34, 118.0, 94, 6.2, "#2C2420", a=0.38)
    # Signature cantilevered black-steel mezzanine studio curtain wall
    b.rect(22, 82.0, 108, 36.4, "#2B3640", rx=1.4)
    b.glow_halo(76, 100, 28.0, "#FFEAB0", "#E89C44", 0.34)
    b.rect(25, 84.4, 102, 31.6, grad=lin_grad(25, 84, 25, 116, "#7BA6B6", "#BDD4DC"))
    b.poly([(29, 116), (40, 84.4), (45, 84.4), (34, 116)], "#E6F2F6", a=0.25)
    b.rect(25, 84.4, 102, 31.6, grad=lin_grad(25, 84, 25, 116, "#FFF3C2", "#E8983E"), a=0.88, is_lit=True)
    # Interior mezzanine studio silhouettes (drafting easel, floating shelf, Edison pendants)
    for is_l in (False, True):
        # Floating timber shelf + studio pinboard + drafting desk
        b.rect(31.0, 95.0, 18.0, 1.6, "#5C3C2A", a=0.72, is_lit=is_l)
        b.rect(33.0, 90.0, 4.0, 5.0, "#704B34", a=0.58, is_lit=is_l)
        b.rect(62.0, 104.5, 22.0, 11.5, "#4E3628", a=0.54, is_lit=is_l)
        b.beam(104.0, 116.0, 108.5, 101.0, 1.2, "#463226", a=0.68, is_lit=is_l)
        b.beam(113.0, 116.0, 108.5, 101.0, 1.2, "#463226", a=0.68, is_lit=is_l)
        # Hanging Edison pendant globes centered cleanly inside each mezzanine bay
        for px in (38.0, 63.5, 88.5, 114.0):
            b.rect(px - 0.3, 84.4, 0.6, 5.6, "#2A2E34", is_lit=is_l)
            b.ellipse(px, 90.8, 1.45, 1.35, "#FFF8D4" if is_l else "#F0DFB0", a=0.95, is_lit=is_l)
        # Razor-sharp vertical charcoal steel mullions & mid transom
        for mx in (51.0, 76.0, 101.0):
            b.rect(mx, 84.4, 1.8, 31.6, "#2B3640", is_lit=is_l)
        b.rect(25.0, 100.2, 102.0, 1.1, "#2B3640", is_lit=is_l)
    # Cantilevered terrace top handrail & vertical steel balusters + terracotta planters (clear of mullions/cords)
    b.rect(22.0, 76.6, 108.0, 1.4, "#2B3640", rx=0.3)
    for bx in range(25, 129, 7):
        b.rect(bx, 77.6, 0.85, 4.6, "#2B3640")
    for px, seed in ((38.0, 481), (63.5, 482), (114.0, 483)):
        b.rect(px - 5.8, 78.6, 11.6, 3.6, "#BA6444", rx=0.6)
        b.rect(px - 6.4, 78.2, 12.8, 1.0, "#CE7A58", rx=0.3)
        b.foliage(px, 75.2, 7.2, 4.4, "#3D6246", "#64925E", "#A4C688", seed=seed)
    # Ground floor industrial storefront studio window
    b.rect(39.0, 127.0, 40.0, 31.0, "#2B3640", rx=0.9)
    b.rect(40.6, 128.6, 36.8, 27.8, grad=lin_grad(40.6, 128.6, 40.6, 156.4, "#6C92A4", "#A4C4CE"))
    b.poly([(43.0, 156.4), (50.0, 128.6), (53.6, 128.6), (46.6, 156.4)], "#E2F0F4", a=0.26)
    b.rect(40.6, 128.6, 36.8, 27.8, grad=lin_grad(40.6, 128.6, 40.6, 156.4, "#FFF2C0", "#E8983E"), a=0.86, is_lit=True)
    for is_l in (False, True):
        b.rect(58.4, 128.6, 1.2, 27.8, "#2B3640", is_lit=is_l)
        b.rect(40.6, 141.6, 36.8, 1.0, "#2B3640", is_lit=is_l)
        b.rect(44.0, 149.2, 12.0, 7.2, "#5A3D2C", a=0.62, is_lit=is_l)
        for px in (49.5, 68.5):
            b.rect(px - 0.3, 128.6, 0.6, 4.8, "#2A2E34", is_lit=is_l)
            b.ellipse(px, 134.2, 1.35, 1.25, "#FFF8D4" if is_l else "#F0DFB0", a=0.94, is_lit=is_l)
    # Arched steel-and-glass double lobby door with glowing radial fanlight
    b.arch(86.0, 125.0, 30.0, 47.0, "#2B3640")
    b.arch(88.2, 127.4, 25.6, 12.8, grad=lin_grad(88, 127, 88, 140, "#5C8094", "#86A8B8"))
    b.arch(88.2, 127.4, 25.6, 12.8, grad=lin_grad(88, 127, 88, 140, "#FFF2BE", "#E8983E"), a=0.88, is_lit=True)
    b.rect(88.2, 140.4, 25.6, 28.4, "#3A4650")
    b.rect(90.4, 142.8, 9.2, 23.2, "#6E92A4")
    b.rect(102.4, 142.8, 9.2, 23.2, "#6E92A4")
    b.rect(90.4, 142.8, 9.2, 23.2, "#FFEBA0", a=0.72, is_lit=True)
    b.rect(102.4, 142.8, 9.2, 23.2, "#FFEBA0", a=0.72, is_lit=True)
    for is_l in (False, True):
        b.beam(101.0, 140.0, 91.0, 132.4, 0.9, "#2B3640", is_lit=is_l)
        b.beam(101.0, 140.0, 101.0, 127.6, 0.9, "#2B3640", is_lit=is_l)
        b.beam(101.0, 140.0, 111.0, 132.4, 0.9, "#2B3640", is_lit=is_l)
        b.rect(87.6, 139.6, 26.8, 1.5, "#2B3640", is_lit=is_l)
        b.rect(100.3, 140.4, 1.4, 28.4, "#2B3640", is_lit=is_l)
        # Brass double-door vertical pull handles
        b.rect(98.2, 152.2, 1.0, 5.2, "#D8B058", rx=0.4, is_lit=is_l)
        b.rect(102.8, 152.2, 1.0, 5.2, "#D8B058", rx=0.4, is_lit=is_l)
    # Stone stoop & glowing warm brass entry sconce
    b.rect(83.0, 168.8, 36.0, 3.2, "#ABA49A", rx=0.4)
    b.rect(34.0, 169.4, 124.0, 2.6, "#8F8A82", rx=0.4)
    b.brass_sconce(121.0, 129.0, 3.2)
    # Shaded return wall tall factory-sash window + lower illuminated studio plaque
    b.rect(136.0, 62.0, 14.0, 44.0, "#2A343C", rx=0.6)
    b.rect(137.4, 63.4, 11.2, 41.2, "#547488")
    b.rect(137.4, 63.4, 11.2, 41.2, "#F2C87A", a=0.60, is_lit=True)
    for is_l in (False, True):
        for wy in (74.0, 84.5, 95.0):
            b.rect(137.4, wy, 11.2, 1.0, "#2A343C", is_lit=is_l)
        b.rect(142.5, 63.4, 1.0, 41.2, "#2A343C", is_lit=is_l)
    b.rect(136.4, 124.0, 13.2, 10.0, "#2A343C", rx=0.8)
    b.rect(137.8, 125.4, 10.4, 7.2, "#D8B46C", a=0.72, rx=0.4)
    b.rect(137.8, 125.4, 10.4, 7.2, "#FFEBA4", a=0.46, rx=0.4, is_lit=True)
    b.rect(139.6, 128.4, 6.8, 1.2, "#3A302A", a=0.65)
    # Lower return louvered vent grill
    b.rect(136.0, 150.0, 14.0, 12.0, "#2E3840", rx=0.5)
    for ly in (152.2, 154.8, 157.4, 160.0):
        b.rect(137.2, ly, 11.6, 1.1, "#52606A", a=0.80)
    # Anchored courtyard olive tree on right side
    b.rect(167.0, 151.0, 2.8, 21.0, "#4F3B2E")
    b.foliage(168.4, 144.0, 12.0, 10.6, "#395842", "#5D845B", "#9EB88B", seed=484)
    return b.to_dict()


def _fire_station() -> dict[str, Any]:
    b = BuildingCanvas("fire_station", "Fire Station", "workplace", ["urban", "suburban"], "global", "office")
    # Classic heritage brick hose/bell tower on right side
    b.two_plane_wall(122, 36, 28, 16, GROUND_Y - 36, "#B64A3E", texture="brick", plinth=False, seed=67)
    b.rect(150, 36, 16, GROUND_Y - 36, "#62322D", a=0.28)
    # Steep slate hipped belfry roof + gilded brass finial spire (clean 3D pyramid)
    b.rect(135.2, 7.0, 1.6, 9.5, "#C89E48")
    b.ellipse(136.0, 6.2, 2.0, 2.0, "#ECC868")
    b.poly([(118, 36), (136, 15.5), (154, 36)], "#4A5260")
    b.poly([(136, 15.5), (154, 36), (169, 36)], "#333946")
    # Slate roof shingle tier accents
    for sy, sx0, sx1 in ((24.0, 128.0, 144.0), (30.0, 123.0, 149.0)):
        b.rect(sx0, sy, sx1 - sx0, 0.9, "#2C323E", a=0.42)
    b.cornice_dentils(120, 34.4, 48, 4.2, "#EFE4D6", hi="#FFFBF2", shadow_col="#3B201C", step=5.6, side_split_x=150)
    b.eaves_shadow(122, 38.6, 44, 4.2)
    # Open arched belfry chamber with hanging brass fire bell
    b.arch(127.5, 42.5, 17.0, 19.5, "#2C1D22")
    b.arch(129.0, 44.0, 14.0, 16.5, grad=lin_grad(129, 44, 129, 60, "#4B302C", "#B86E42"))
    b.arch(129.5, 44.5, 13.0, 15.5, "#F6C874", a=0.48, is_lit=True)
    for is_l in (False, True):
        b.rect(135.4, 43.2, 1.2, 4.6, "#2E2220", is_lit=is_l)
        b.poly([(132.4, 54.4), (134.2, 47.6), (137.8, 47.6), (139.6, 54.4)], "#D9AE52" if not is_l else "#523624", is_lit=is_l)
        b.ellipse(136.0, 55.2, 1.3, 1.1, "#9A742C" if not is_l else "#3A261A", is_lit=is_l)
    # Stone sill & belt courses on tower + slender hose-drying lancet window
    b.rect(121.0, 62.0, 30.0, 2.8, "#EFE4D6", rx=0.4)
    b.rect(150.0, 62.0, 17.0, 2.8, "#C8BEB0")
    b.arch(131.5, 82.0, 9.0, 26.0, "#EFE4D6")
    b.arch(132.8, 83.4, 6.4, 23.2, "#465E70")
    b.arch(132.8, 83.4, 6.4, 23.2, "#FFE6A0", a=0.72, is_lit=True)
    for is_l in (False, True):
        b.rect(132.8, 94.5, 6.4, 1.1, "#443632" if is_l else "#EFE4D6", is_lit=is_l)
    # Shaded return tower narrow blind-arch vents
    b.arch(154.0, 82.0, 7.6, 22.0, "#2C1D20", a=0.52)
    b.arch(154.0, 124.0, 7.6, 22.0, "#2C1D20", a=0.52)
    b.rect(122.0, 165.0, 44.0, 7.0, "#9E9488")
    # Main red-brick engine house body
    b.two_plane_wall(28, 66, 94, 0, GROUND_Y - 66, "#C45444", texture="brick", plinth=False, seed=69)
    # Alternating cream limestone corner quoins
    for qy in range(72, 164, 12):
        qw = 5.6 if (qy // 12) % 2 == 0 else 3.8
        b.rect(28.0, qy, qw, 6.2, "#EFE4D6", rx=0.4)
        b.rect(122.0 - qw, qy, qw, 6.2, "#DFD2C2", rx=0.4)
    # Stepped parapet pediment crest with station shield plaque
    b.rect(58.0, 52.0, 34.0, 11.0, "#EFE4D6", rx=1.2)
    b.rect(61.0, 54.0, 28.0, 7.2, "#8F342C", rx=0.8)
    b.ellipse(75.0, 57.6, 4.4, 2.8, "#E2B958")
    b.ellipse(75.0, 57.6, 2.4, 1.5, "#FFF4CE", a=0.72, is_lit=True)
    b.cornice_dentils(24, 62.4, 100, 5.2, "#EFE4D6", hi="#FFFBF2", shadow_col="#3B201C", step=6.2)
    b.eaves_shadow(28, 67.6, 94, 5.0)
    # Upper crew quarters tall arched sash windows with limestone keystones & warm interiors
    for idx, wx in enumerate((38.5, 66.0, 93.5)):
        b.rect(wx - 1.6, 77.6, 21.2, 2.6, "#EFE4D6", rx=0.4)
        b.rect(wx + 7.2, 76.4, 3.6, 3.4, "#FFF6E6", rx=0.4)
        b.cutout_window(
            wx, 80.2, 18.0, 24.4, day_tint="#5C7C92", lintel_col="#EFE4D6", sill_col="#EFE4D6",
            interior=lambda c, x, y, w, h, l, i=idx: [
                c.rect(x + w * 0.5 - 0.55, y, 1.1, h, "#EFE4D6", is_lit=l),
                c.rect(x, y + h * 0.48, w, 1.1, "#EFE4D6", is_lit=l),
                c.rect(x + 1.0, y, 2.6, h, "#7A4038", a=0.48, is_lit=l) if i != 1 else None,
                c.rect(x + w * 0.5 - 0.3, y, 0.6, 4.6, "#2C2424", is_lit=l),
                c.ellipse(x + w * 0.5, y + 5.2, 1.2, 1.1, "#FFF6CC" if l else "#EAD29C", a=0.92, is_lit=l),
            ],
        )
    # Stone belt molding separating crew quarters & engine bay (clear of keystones)
    b.rect(26.5, 108.8, 97.0, 2.8, "#EFE4D6", rx=0.4)
    b.rect(28.0, 111.6, 94.0, 1.6, "#4E221D", a=0.28)
    # Twin iconic arched apparatus bay doors with limestone voussoirs, crimson panels & lit panes
    for dx in (35.5, 79.5):
        b.arch(dx - 2.2, 115.6, 38.4, 56.4, "#EFE4D6")
        # Raised limestone keystone at arch crown
        b.rect(dx + 14.8, 114.6, 4.4, 4.8, "#FFF8EC", rx=0.4)
        b.arch(dx + 1.4, 119.0, 31.2, 53.0, "#4E1E1A")
        b.arch(dx + 2.6, 120.2, 28.8, 51.8, "#C23E34")
        # Warm engine-bay multi-pane window band & crisp red muntins
        b.rect(dx + 5.2, 134.0, 23.6, 11.4, "#7BA0B0", rx=0.8)
        b.rect(dx + 5.2, 134.0, 23.6, 11.4, grad=lin_grad(dx + 5, 134, dx + 5, 145, "#FFF4C2", "#E89A3E"), a=0.90, rx=0.8, is_lit=True)
        for is_l in (False, True):
            for mx in (dx + 12.6, dx + 16.5, dx + 20.6):
                b.rect(mx, 134.0, 1.0, 11.4, "#5E1E18" if is_l else "#8F2A22", is_lit=is_l)
            b.rect(dx + 5.2, 139.2, 23.6, 1.0, "#5E1E18" if is_l else "#8F2A22", is_lit=is_l)
        # Double carriage door center seam, lower recessed panels & brass hinges
        b.rect(dx + 16.3, 120.2, 1.4, 51.8, "#6E201A")
        for px in (dx + 5.2, dx + 19.6):
            b.rect(px, 149.0, 9.2, 18.0, "#9E2E26", rx=0.6)
            b.rect(px + 1.0, 150.2, 7.2, 15.6, "#B2362C", rx=0.4)
        for hy in (148.0, 163.0):
            b.rect(dx + 2.4, hy, 4.0, 1.3, "#D8AE52")
            b.rect(dx + 27.6, hy, 4.0, 1.3, "#D8AE52")
        # Subtle warm spill strictly along concrete bay apron
        b.ellipse(dx + 17.0, 172.0, 14.5, 1.4, "#FFD888", a=0.28, is_lit=True)
    # Granite foundation water-table segments flanking bays
    b.rect(28.0, 165.0, 6.0, 7.0, "#9E9488")
    b.rect(72.0, 165.0, 6.0, 7.0, "#9E9488")
    b.rect(116.0, 165.0, 6.0, 7.0, "#9E9488")
    # Classic crimson firehouse globe lantern sconce on central pier
    b.glow_halo(75.0, 118.0, 12.0, "#FFBC88", "#E85642", 0.42)
    b.rect(73.8, 120.0, 2.4, 4.2, "#2E3036")
    b.ellipse(75.0, 118.0, 3.2, 3.6, "#D84238")
    b.ellipse(75.0, 118.0, 2.6, 2.9, "#FF9A68", a=0.88, is_lit=True)
    # Iconic cast-iron crimson fire hydrant anchored on left curb
    b.rect(14.5, 160.2, 5.8, 11.8, "#C63C32", rx=1.2)
    b.ellipse(17.4, 159.4, 3.5, 2.6, "#D84C3E")
    b.rect(16.6, 155.8, 1.6, 1.8, "#D8B052")
    b.rect(12.2, 163.4, 2.6, 2.2, "#D8B052", rx=0.4)
    b.rect(20.0, 163.4, 2.6, 2.2, "#D8B052", rx=0.4)
    b.rect(13.6, 170.0, 7.6, 2.0, "#9E2E26", rx=0.4)
    return b.to_dict()


def _medical_pharmacy() -> dict[str, Any]:
    b = BuildingCanvas("medical_pharmacy", "Pharmacy", "workplace", ["urban", "suburban"], "global", "market_bazaar")
    # Heritage Parisian/European sage-green & cream corner apothecary
    b.two_plane_wall(34, 62, 92, 32, GROUND_Y - 62, "#EBE8DE", texture="plaster", plinth=False, seed=71)
    b.rect(126, 62, 32, GROUND_Y - 62, "#6E766E", a=0.22)
    # Sculpted mansard slate roof crest + small copper chimney
    b.rect(134.0, 44.0, 10.0, 14.0, "#A89E90", rx=0.6)
    b.rect(132.8, 42.6, 12.4, 2.2, "#7C7468", rx=0.4)
    b.poly([(30, 62), (42, 48), (146, 48), (160, 62)], "#4A565E")
    b.poly([(126, 62), (146, 48), (160, 62)], "#354048")
    b.rect(40, 47.0, 107.0, 1.8, "#7D8B92", rx=0.4)
    # Projecting emerald-and-cream dentil cornice + cast drop shadow
    b.cornice_dentils(30, 58.6, 132, 5.2, "#467258", hi="#84AE92", shadow_col="#283A30", step=6.5, side_split_x=126)
    b.eaves_shadow(34, 63.8, 124, 4.8)
    # Upper floor shuttered sash windows with terracotta lavender/herb windowboxes
    for idx, wx in enumerate((46.0, 86.0)):
        # Forest-sage louvered wooden shutters flanking each window
        for sx in (wx - 7.8, wx + 22.8):
            b.rect(sx, 75.6, 7.0, 26.0, "#4E7B60", rx=0.6)
            for ly in (78.5, 83.0, 87.5, 92.0, 96.5):
                b.rect(sx + 1.0, ly, 5.0, 1.1, "#355844", a=0.72)
        b.cutout_window(
            wx, 75.6, 22.0, 26.0, day_tint="#648B9C", lintel_col="#F6F2E8", sill_col="#F6F2E8",
            interior=lambda c, x, y, w, h, l: [
                c.rect(x + w * 0.5 - 0.55, y, 1.1, h, "#F6F2E8", is_lit=l),
                c.rect(x, y + h * 0.48, w, 1.1, "#F6F2E8", is_lit=l),
                c.rect(x + w * 0.5 - 0.3, y, 0.6, 5.0, "#302A28", is_lit=l),
                c.ellipse(x + w * 0.5, y + 5.8, 1.3, 1.2, "#FFF6CC" if l else "#EAD29C", a=0.92, is_lit=l),
            ],
        )
        # Terracotta herb/lavender windowbox below sill
        b.rect(wx - 2.0, 102.0, 26.0, 4.2, "#BC6648", rx=0.6)
        b.foliage(wx + 5.0, 100.6, 7.2, 4.0, "#3B6244", "#62905C", "#A0C488", blossom="#9B7EC4", seed=500 + idx * 2)
        b.foliage(wx + 16.5, 100.8, 6.8, 3.8, "#3B6244", "#62905C", "#A0C488", blossom="#A88CD0", seed=501 + idx * 2)
    # Ornate wrought-iron projecting glowing apothecary cross sign (bracket reaches both hangers)
    b.beam(126.0, 81.2, 155.2, 81.2, 1.8, "#2C3B34")
    b.beam(126.0, 91.0, 138.0, 81.2, 1.4, "#2C3B34")
    b.rect(144.0, 80.2, 1.6, 4.8, "#2C3B34")
    b.rect(152.0, 80.2, 1.6, 4.8, "#2C3B34")
    b.glow_halo(149.0, 94.0, 16.0, "#A8FFCC", "#42A872", 0.44)
    b.rect(139.0, 84.0, 20.0, 20.0, "#3C6650", rx=3.2)
    b.rect(140.4, 85.4, 17.2, 17.2, "#548C6E", rx=2.4)
    # Glowing crisp white apothecary cross redrawn on Blue Hour
    for is_l in (False, True):
        b.rect(147.0, 87.6, 4.0, 12.8, "#F2FFF6" if is_l else "#FFFFFF", rx=0.7, a=0.98 if is_l else 1.0, is_lit=is_l)
        b.rect(142.6, 92.0, 12.8, 4.0, "#F2FFF6" if is_l else "#FFFFFF", rx=0.7, a=0.98 if is_l else 1.0, is_lit=is_l)
    # Emerald wood shopfront fascia signboard ("PHARMACIE" brass rule band)
    b.rect(34.0, 110.2, 92.0, 9.6, "#365C48", rx=0.8)
    b.rect(36.0, 111.8, 88.0, 6.4, "#45745A", rx=0.5)
    for tx in range(44, 116, 10):
        b.rect(tx, 114.0, 6.2, 2.0, "#F2D48C", rx=0.3)
    # Scalloped sage-and-cream striped cloth awning casting soft shopfront shadow
    b.rect(34.0, 128.0, 92.0, 5.2, "#2B3A32", a=0.34)
    b.striped_awning(30, 129, 128, 120, "#4B7D60", "#F8F3E8", stripes=7)
    # Recessed paneled timber shopfront plinth & stone threshold
    b.rect(34.0, 159.0, 92.0, 13.0, "#3D6650")
    b.rect(38.0, 161.4, 48.0, 8.2, "#305240", rx=0.6)
    b.rect(34.0, 169.4, 124.0, 2.6, "#9C9890", rx=0.4)
    # Backlit apothecary display window packed with amber, emerald & cobalt glass tincture jars
    b.rect(38.0, 131.6, 48.0, 27.6, "#2E4C3E", rx=0.8)
    b.glow_halo(62.0, 146.0, 22.0, "#FFEEC0", "#E89C42", 0.36)
    b.rect(39.6, 133.2, 44.8, 24.4, grad=lin_grad(39.6, 133.2, 39.6, 157.6, "#A6CAD2", "#DCECE8"))
    b.poly([(42.0, 157.6), (49.0, 133.2), (52.6, 133.2), (45.6, 157.6)], "#FFFFFF", a=0.28)
    b.rect(39.6, 133.2, 44.8, 24.4, grad=lin_grad(39.6, 133.2, 39.6, 157.6, "#FFF4C4", "#E89C42"), a=0.88, is_lit=True)
    # Interior apothecary wooden shelving & colorful bottle silhouettes (redrawn on Blue Hour)
    for is_l in (False, True):
        for sy in (142.2, 150.2):
            b.rect(40.2, sy, 43.6, 1.3, "#543B2C", a=0.82, is_lit=is_l)
        for bx, bh, col in (
            (43.5, 5.2, "#B86432"), (48.0, 6.4, "#3A7456"), (52.8, 4.8, "#4A6E98"),
            (58.5, 5.8, "#A84E3A"), (65.0, 6.2, "#3A7456"), (70.0, 4.6, "#B86432"),
            (74.8, 5.6, "#4A6E98"), (79.2, 4.8, "#A84E3A"),
        ):
            b.rect(bx, 142.2 - bh, 2.8, bh, col, rx=0.5, a=0.78 if is_l else 0.88, is_lit=is_l)
        for bx, bh, col in ((45.5, 5.4, "#3A7456"), (51.0, 4.8, "#B86432"), (56.5, 6.0, "#4A6E98"), (67.5, 5.2, "#B86432"), (73.0, 5.8, "#3A7456")):
            b.rect(bx, 150.2 - bh, 3.0, bh, col, rx=0.5, a=0.78 if is_l else 0.88, is_lit=is_l)
        # Hanging milk-glass apothecary pendants + crisp central window mullion
        b.rect(61.4, 133.2, 1.2, 24.4, "#2E4C3E", is_lit=is_l)
        b.rect(50.8, 133.2, 0.6, 2.4, "#2C2E30", is_lit=is_l)
        b.ellipse(51.1, 135.8, 1.5, 1.0, "#FFF8D8" if is_l else "#F0E6CC", a=0.92, is_lit=is_l)
        b.rect(72.6, 133.2, 0.6, 2.4, "#2C2E30", is_lit=is_l)
        b.ellipse(72.9, 135.8, 1.5, 1.0, "#FFF8D8" if is_l else "#F0E6CC", a=0.92, is_lit=is_l)
    # Arched paneled forest-sage entry door with glowing oval glass & brass knob
    b.arch(92.0, 128.0, 26.0, 44.0, "#2B4638")
    b.arch(94.0, 130.0, 22.0, 41.0, "#4A785C")
    b.ellipse(105.0, 143.0, 6.2, 9.2, "#92B8BE")
    b.ellipse(105.0, 143.0, 6.2, 9.2, "#FFF2BE", a=0.84, is_lit=True)
    b.rect(98.0, 156.0, 14.0, 10.6, "#396048", rx=0.5)
    b.ellipse(112.4, 154.0, 1.1, 1.1, "#E2BE66")
    # Shaded return wall narrow medicine-room sash window
    b.cutout_window(136.0, 126.0, 14.0, 24.0, day_tint="#50707E", lintel_col="#D8D2C6", sill_col="#D8D2C6")
    b.brass_sconce(121.2, 132.0, 3.0)
    # Sidewalk potted rosemary/lavender terracotta planter flanking left corner
    b.potted_plant(22.5, GROUND_Y, pot_w=12.4, pot_h=10.6, pot_col="#BC6648", deep_col="#3B6244", mid_col="#62905C", lit_col="#A0C488", blossom="#9B7EC4", seed=505)
    return b.to_dict()
