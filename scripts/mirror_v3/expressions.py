"""Ten cohesive, calm-editorial (non-chibi) expressions for Mirror v3.2 across all 18 species."""

from __future__ import annotations

from .geometry import cubic, ellipse_d, line, move, quad, tilted_ellipse_d
from .schema import BLUSH_SOFT, BLUSH_WARM, CREAM_HI, INK_LIGHT, PartDef, Prim, SpeciesFit, rad_grad
from .species_registry import SPECIES_LIST, SpeciesSpec

EXPRESSION_IDS: tuple[str, ...] = (
    "calm_warm",
    "joyful_smile",
    "laughing_crinkle",
    "curious_tilt",
    "sleepy_cozy",
    "focused_reading",
    "surprised_oh",
    "shy_blush",
    "determined",
    "playful_wink",
)


def _blush(cx: float, cy: float, rx: float = 10.6, ry: float = 6.4, op: float = 0.44) -> Prim:
    return Prim(
        d=ellipse_d(cx, cy, rx, ry),
        grad=rad_grad(
            cx,
            cy,
            rx * 1.15,
            (0.0, BLUSH_WARM, op),
            (0.62, BLUSH_SOFT, op * 0.42),
            (1.0, BLUSH_SOFT, 0.0),
        ),
    )


def _calm_single_eye(s: SpeciesSpec, cx: float, cy: float, dy_pupil: float = 0.0, dx_pupil: float = 0.0, scale_y: float = 1.0, wide: bool = False) -> list[Prim]:
    sc = s.eye_scale
    if s.eye_style == "frog_perched":
        r = (8.8 if not wide else 9.6) * sc
        return [
            Prim(d=ellipse_d(cx, cy, r, r * 0.94 * scale_y), fill="#EFE3AC"),
            Prim(d=ellipse_d(cx + dx_pupil, cy + 0.4 + dy_pupil, 4.9 * sc, 5.1 * sc * scale_y), fill="#33202E"),
            Prim(d=ellipse_d(cx - 1.7 * sc + dx_pupil * 0.4, cy - 1.9 * sc + dy_pupil * 0.4, 1.55 * sc, 1.4 * sc), fill=CREAM_HI, opacity=0.84),
        ]
    if s.eye_style == "owl_disc":
        r = (9.5 if not wide else 10.4) * sc
        return [
            Prim(d=ellipse_d(cx, cy, r, r * scale_y), grad=rad_grad(cx, cy - 1.0, r, (0.0, "#F0C872", 1.0), (0.68, "#C3883B", 1.0), (1.0, "#6E4726", 1.0))),
            Prim(d=ellipse_d(cx + dx_pupil, cy + dy_pupil, r * 0.62, r * 0.64 * scale_y), fill="#2B1B26"),
            Prim(d=ellipse_d(cx - 2.4 * sc, cy - 2.4 * sc, 1.85 * sc, 1.65 * sc), fill=CREAM_HI, opacity=0.86),
        ]
    if s.eye_style == "zen_oval" and not wide:
        rx, ry = 7.4 * sc, 4.7 * sc * scale_y
        return [
            Prim(d=ellipse_d(cx, cy, rx, ry), fill=INK_LIGHT),
            Prim(d=f"{move(cx - rx - 1.6, cy - 1.8)} {quad(cx, cy - ry - 1.6, cx + rx + 1.6, cy - 1.4)}", stroke=INK_LIGHT, sw=2.3),
            Prim(d=ellipse_d(cx - 1.8 * sc, cy - 1.0 * sc, 1.35 * sc, 1.15 * sc), fill=CREAM_HI, opacity=0.78),
        ]
    # Serene editorial oval eye with gentle eyelid curve & ONE refined light speck
    rx = (6.8 if not wide else 7.4) * sc
    ry = (7.1 if not wide else 8.1) * sc * scale_y
    out: list[Prim] = [
        Prim(d=ellipse_d(cx + dx_pupil, cy + dy_pupil, rx, ry), fill="#33202E"),
    ]
    if s.eye_style == "cat_bright":
        out.append(Prim(d=ellipse_d(cx + dx_pupil, cy + 0.8 + dy_pupil, rx * 0.72, ry * 0.62), fill="eye", opacity=0.52))
    out.append(Prim(d=f"{move(cx - rx - 0.8, cy - 1.0)} {quad(cx, cy - ry - 1.2, cx + rx + 0.8, cy - 1.2)}", stroke=INK_LIGHT, sw=2.0))
    out.append(Prim(d=ellipse_d(cx - 1.8 * sc + dx_pupil * 0.5, cy - 1.9 * sc + dy_pupil * 0.5, 1.6 * sc, 1.4 * sc), fill=CREAM_HI, opacity=0.84))
    return out


def _eyes_for(s: SpeciesSpec, expr: str) -> list[Prim]:
    lx, rx, ey = 128.0 - s.eye_dx, 128.0 + s.eye_dx, s.eye_y
    sc = s.eye_scale
    bl_y = ey + (16.0 if s.eye_style != "frog_perched" else 31.0)
    bl_x = s.eye_dx + (10.5 if s.eye_style != "frog_perched" else 1.5)
    w = 8.4 * sc

    if expr == "calm_warm":
        return _calm_single_eye(s, lx, ey) + _calm_single_eye(s, rx, ey) + [
            _blush(128 - bl_x, bl_y, 10.6, 6.4, 0.44),
            _blush(128 + bl_x, bl_y, 10.6, 6.4, 0.44),
        ]
    if expr == "joyful_smile":
        return [
            Prim(d=f"{move(lx - w, ey + 2.2)} {quad(lx, ey - 6.8 * sc, lx + w, ey + 2.2)}", stroke=INK_LIGHT, sw=2.5),
            Prim(d=f"{move(rx - w, ey + 2.2)} {quad(rx, ey - 6.8 * sc, rx + w, ey + 2.2)}", stroke=INK_LIGHT, sw=2.5),
            _blush(128 - bl_x, bl_y, 11.8, 7.2, 0.56),
            _blush(128 + bl_x, bl_y, 11.8, 7.2, 0.56),
        ]
    if expr == "laughing_crinkle":
        return [
            Prim(d=f"{move(lx - w, ey + 3.0)} {quad(lx, ey - 8.2 * sc, lx + w, ey + 3.0)}", stroke=INK_LIGHT, sw=2.7),
            Prim(d=f"{move(lx - w * 0.65, ey + 4.4)} {quad(lx, ey + 1.0, lx + w * 0.65, ey + 4.4)}", stroke=INK_LIGHT, sw=1.4, opacity=0.45),
            Prim(d=f"{move(rx - w, ey + 3.0)} {quad(rx, ey - 8.2 * sc, rx + w, ey + 3.0)}", stroke=INK_LIGHT, sw=2.7),
            Prim(d=f"{move(rx - w * 0.65, ey + 4.4)} {quad(rx, ey + 1.0, rx + w * 0.65, ey + 4.4)}", stroke=INK_LIGHT, sw=1.4, opacity=0.45),
            _blush(128 - bl_x, bl_y, 12.6, 7.6, 0.64),
            _blush(128 + bl_x, bl_y, 12.6, 7.6, 0.64),
        ]
    if expr == "curious_tilt":
        return _calm_single_eye(s, lx, ey, dx_pupil=1.2, dy_pupil=-0.6) + _calm_single_eye(s, rx, ey - 0.8, dx_pupil=1.2, dy_pupil=-0.8, wide=True) + [
            _blush(128 - bl_x, bl_y, 9.8, 5.8, 0.36),
            _blush(128 + bl_x, bl_y, 9.8, 5.8, 0.36),
        ]
    if expr == "sleepy_cozy":
        return [
            Prim(d=f"{move(lx - w * 0.95, ey - 0.5)} {quad(lx, ey + 4.6, lx + w * 0.95, ey - 0.5)}", stroke=INK_LIGHT, sw=2.3),
            Prim(d=f"{move(rx - w * 0.95, ey - 0.5)} {quad(rx, ey + 4.6, rx + w * 0.95, ey - 0.5)}", stroke=INK_LIGHT, sw=2.3),
            _blush(128 - bl_x, bl_y, 11.4, 6.8, 0.48),
            _blush(128 + bl_x, bl_y, 11.4, 6.8, 0.48),
        ]
    if expr == "focused_reading":
        return _calm_single_eye(s, lx, ey + 1.2, dy_pupil=2.2, scale_y=0.78) + _calm_single_eye(s, rx, ey + 1.2, dy_pupil=2.2, scale_y=0.78) + [
            _blush(128 - bl_x, bl_y, 9.6, 5.6, 0.34),
            _blush(128 + bl_x, bl_y, 9.6, 5.6, 0.34),
        ]
    if expr == "surprised_oh":
        return _calm_single_eye(s, lx, ey - 0.8, wide=True) + _calm_single_eye(s, rx, ey - 0.8, wide=True) + [
            _blush(128 - bl_x, bl_y, 10.2, 6.0, 0.40),
            _blush(128 + bl_x, bl_y, 10.2, 6.0, 0.40),
        ]
    if expr == "shy_blush":
        return _calm_single_eye(s, lx, ey + 0.8, dx_pupil=-2.0, dy_pupil=1.2, scale_y=0.86) + _calm_single_eye(s, rx, ey + 0.8, dx_pupil=-2.0, dy_pupil=1.2, scale_y=0.86) + [
            _blush(128 - bl_x + 2.0, bl_y - 1.5, 13.8, 8.2, 0.68),
            _blush(128 + bl_x - 2.0, bl_y - 1.5, 13.8, 8.2, 0.68),
        ]
    if expr == "determined":
        return _calm_single_eye(s, lx, ey + 0.4, scale_y=0.84) + _calm_single_eye(s, rx, ey + 0.4, scale_y=0.84) + [
            _blush(128 - bl_x, bl_y, 9.4, 5.6, 0.32),
            _blush(128 + bl_x, bl_y, 9.4, 5.6, 0.32),
        ]
    # playful_wink
    return _calm_single_eye(s, lx, ey) + [
        Prim(d=f"{move(rx - w * 0.92, ey + 1.8)} {quad(rx, ey - 6.2 * sc, rx + w * 0.92, ey + 1.8)}", stroke=INK_LIGHT, sw=2.5),
        _blush(128 - bl_x, bl_y, 11.2, 6.8, 0.50),
        _blush(128 + bl_x, bl_y, 12.0, 7.2, 0.56),
    ]


def _brows_for(s: SpeciesSpec, expr: str) -> list[Prim]:
    lx, rx, by = 128.0 - s.eye_dx, 128.0 + s.eye_dx, s.brow_y
    if s.species_id == "shiba_inu" or s.species_id == "red_panda":
        col = "#F7EEE0" if s.species_id == "shiba_inu" else "#FFF6E8"
        dy_l, dy_r = {
            "curious_tilt": (0.8, -3.6),
            "surprised_oh": (-3.8, -3.8),
            "sleepy_cozy": (2.0, 2.0),
            "determined": (1.8, 1.8),
            "shy_blush": (1.4, 1.4),
        }.get(expr, (0.0, 0.0))
        tilt_l = 12 if expr == "determined" else (-22 if expr == "shy_blush" else -14)
        tilt_r = -12 if expr == "determined" else (22 if expr == "shy_blush" else 14)
        return [
            Prim(d=tilted_ellipse_d(lx + 1.2, by + dy_l, 5.8, 3.8, tilt_l), fill=col),
            Prim(d=tilted_ellipse_d(rx - 1.2, by + dy_r, 5.8, 3.8, tilt_r), fill=col),
        ]
    col = "#527B48" if s.species_id == "tree_frog" else "#8E6240" if s.species_id == "barn_owl" else INK_LIGHT
    sw = 2.0 if s.species_id != "barn_owl" else 2.2
    if expr == "curious_tilt":
        return [
            Prim(d=f"{move(lx - 5.5, by + 2.2)} {quad(lx, by - 0.5, lx + 5.5, by + 2.0)}", stroke=col, sw=sw, opacity=0.78),
            Prim(d=f"{move(rx - 5.5, by - 1.5)} {quad(rx, by - 7.8, rx + 5.5, by - 1.8)}", stroke=col, sw=sw, opacity=0.82),
        ]
    if expr == "surprised_oh":
        return [
            Prim(d=f"{move(lx - 5.8, by - 2.0)} {quad(lx, by - 8.2, lx + 5.8, by - 2.0)}", stroke=col, sw=sw, opacity=0.80),
            Prim(d=f"{move(rx - 5.8, by - 2.0)} {quad(rx, by - 8.2, rx + 5.8, by - 2.0)}", stroke=col, sw=sw, opacity=0.80),
        ]
    if expr == "determined":
        return [
            Prim(d=f"{move(lx - 6.2, by - 1.6)} {quad(lx, by + 1.2, lx + 6.2, by + 3.6)}", stroke=col, sw=sw + 0.3, opacity=0.85),
            Prim(d=f"{move(rx - 6.2, by + 3.6)} {quad(rx, by + 1.2, rx + 6.2, by - 1.6)}", stroke=col, sw=sw + 0.3, opacity=0.85),
        ]
    if expr == "shy_blush":
        return [
            Prim(d=f"{move(lx - 5.5, by + 3.0)} {quad(lx, by + 0.2, lx + 5.5, by - 2.0)}", stroke=col, sw=sw, opacity=0.72),
            Prim(d=f"{move(rx - 5.5, by - 2.0)} {quad(rx, by + 0.2, rx + 5.5, by + 3.0)}", stroke=col, sw=sw, opacity=0.72),
        ]
    if expr == "focused_reading":
        return [
            Prim(d=f"{move(lx - 5.5, by + 2.4)} {quad(lx, by + 0.2, lx + 5.5, by + 2.0)}", stroke=col, sw=sw, opacity=0.76),
            Prim(d=f"{move(rx - 5.5, by + 2.0)} {quad(rx, by + 0.2, rx + 5.5, by + 2.4)}", stroke=col, sw=sw, opacity=0.76),
        ]
    if expr == "sleepy_cozy":
        return [
            Prim(d=f"{move(lx - 5.0, by + 3.4)} {quad(lx, by + 1.8, lx + 5.0, by + 3.6)}", stroke=col, sw=sw - 0.2, opacity=0.58),
            Prim(d=f"{move(rx - 5.0, by + 3.6)} {quad(rx, by + 1.8, rx + 5.0, by + 3.4)}", stroke=col, sw=sw - 0.2, opacity=0.58),
        ]
    if expr in ("joyful_smile", "laughing_crinkle", "playful_wink"):
        return [
            Prim(d=f"{move(lx - 5.8, by + 0.4)} {quad(lx, by - 5.0, lx + 5.8, by + 0.0)}", stroke=col, sw=sw, opacity=0.72),
            Prim(d=f"{move(rx - 5.8, by + 0.0)} {quad(rx, by - 5.0, rx + 5.8, by + 0.4)}", stroke=col, sw=sw, opacity=0.72),
        ]
    # calm_warm
    return [
        Prim(d=f"{move(lx - 5.8, by + 1.8)} {quad(lx, by - 2.6, lx + 5.8, by + 1.0)}", stroke=col, sw=sw, opacity=0.68),
        Prim(d=f"{move(rx - 5.8, by + 1.0)} {quad(rx, by - 2.6, rx + 5.8, by + 1.8)}", stroke=col, sw=sw, opacity=0.68),
    ]


def _mouth_for(s: SpeciesSpec, expr: str) -> list[Prim]:
    if s.is_bird:
        # Birds express through eyes/brows + subtle under-beak open smile/chirp only on laugh/surprise!
        ny = s.nose_y
        if expr == "laughing_crinkle":
            return [Prim(d=f"{move(123, ny + 8.5)} {quad(128, ny + 14.5, 133, ny + 8.5)} Z", fill="#8C4852")]
        if expr == "surprised_oh":
            return [Prim(d=ellipse_d(128, ny + 11.2, 3.0, 2.8), fill="#7A3D47")]
        return []
    my = s.mouth_y
    ny = s.nose_y
    sw = 8.4 if s.species_id in ("grizzly_bear", "sea_otter", "shiba_inu", "corgi") else 7.4
    if s.species_id == "tree_frog":
        if expr == "surprised_oh":
            return [Prim(d=ellipse_d(128, my + 1.0, 6.2, 5.2), fill="#7E3E4A")]
        if expr == "laughing_crinkle":
            return [Prim(d=f"{move(105, my - 2.0)} {cubic(114, my + 12.0, 142, my + 12.0, 151, my - 2.0)} Z", fill="#C96764")]
        if expr == "determined":
            return [Prim(d=f"{move(110, my + 1.5)} {quad(128, my - 1.5, 146, my + 1.5)}", stroke=INK_LIGHT, sw=2.1)]
        if expr == "curious_tilt":
            return [Prim(d=f"{move(116, my + 1.0)} {quad(129, my - 1.5, 140, my + 2.8)}", stroke=INK_LIGHT, sw=2.1)]
        if expr == "playful_wink":
            return [Prim(d=f"{move(106, my + 1.0)} {quad(128, my + 9.0, 150, my - 4.0)}", stroke=INK_LIGHT, sw=2.2)]
        return [Prim(d=f"{move(105, my - 2.0)} {cubic(114, my + 8.0, 142, my + 8.0, 151, my - 2.0)}", stroke=INK_LIGHT, sw=2.1)]

    if expr == "laughing_crinkle":
        return [
            Prim(d=f"{move(128 - sw, my - 2.0)} {cubic(128 - sw * 0.5, my + 10.0, 128 + sw * 0.5, my + 10.0, 128 + sw, my - 2.0)} Z", fill="#B85B5E"),
            Prim(d=f"{move(128 - sw, my - 2.0)} {cubic(128 - sw * 0.5, my + 3.0, 128 + sw * 0.5, my + 3.0, 128 + sw, my - 2.0)}", stroke=INK_LIGHT, sw=1.8),
        ]
    if expr == "surprised_oh":
        return [Prim(d=ellipse_d(128, my + 1.0, 4.4, 5.2), fill="#7A3C49")]
    if expr == "curious_tilt":
        return [Prim(d=f"{move(128 - 4.2, my + 0.6)} {quad(128, my - 1.6, 128 + 4.8, my + 2.2)}", stroke=INK_LIGHT, sw=1.9)]
    if expr == "sleepy_cozy":
        return [Prim(d=f"{move(128 - 4.6, my + 0.2)} {quad(128, my + 3.0, 128 + 4.6, my + 0.2)}", stroke=INK_LIGHT, sw=1.8)]
    if expr == "focused_reading":
        return [Prim(d=f"{move(128 - 5.2, my + 0.6)} {line(128 + 5.2, my + 0.6)}", stroke=INK_LIGHT, sw=1.8)]
    if expr == "shy_blush":
        return [Prim(d=f"{move(128 - 4.5, my + 0.2)} {quad(128 - 1.5, my + 2.6, 128, my + 0.4)} {quad(128 + 1.5, my + 2.6, 128 + 4.5, my + 0.2)}", stroke=INK_LIGHT, sw=1.8)]
    if expr == "determined":
        return [Prim(d=f"{move(128 - 7.0, my + 1.4)} {quad(128, my - 1.0, 128 + 7.2, my - 1.2)}", stroke=INK_LIGHT, sw=2.0)]
    if expr == "playful_wink":
        return [Prim(d=f"{move(128 - sw * 0.75, my - 0.8)} {quad(128 + 1.0, my + 4.6, 128 + sw * 1.0, my - 3.6)}", stroke=INK_LIGHT, sw=2.0)]
    # calm_warm / joyful_smile
    if s.species_id == "capybara":
        return [Prim(d=f"{move(117, my - 3.5)} {cubic(121, my + 3.0, 126, my + 2.0, 128, my - 2.0)} {cubic(130, my + 2.0, 135, my + 3.0, 139, my - 3.5)}", stroke=INK_LIGHT, sw=2.0)]
    if s.species_id == "koala":
        return [Prim(d=f"{move(121, my)} {quad(128, my + 4.6, 135, my)}", stroke=INK_LIGHT, sw=2.0)]
    return [
        Prim(
            d=f"{move(128, ny + 4.4)} {line(128, my - 3.5)} {move(128 - sw, my - 2.6)} {cubic(128 - sw * 0.55, my + 3.8, 128 - 1.5, my + 2.2, 128, my - 3.5)} {cubic(128 + 1.5, my + 2.2, 128 + sw * 0.55, my + 3.8, 128 + sw, my - 2.6)}",
            stroke=INK_LIGHT,
            sw=2.0,
        )
    ]


def build_expression_parts() -> list[PartDef]:
    """Generate 10 cohesive editorial eye/brow/mouth part triplets across all 18 species."""
    out: list[PartDef] = []
    for expr in EXPRESSION_IDS:
        eye_fits = {s.species_id: SpeciesFit(paths=_eyes_for(s, expr)) for s in SPECIES_LIST}
        brow_fits = {s.species_id: SpeciesFit(paths=_brows_for(s, expr)) for s in SPECIES_LIST}
        mouth_fits: dict[str, SpeciesFit] = {}
        for s in SPECIES_LIST:
            mp = _mouth_for(s, expr)
            mouth_fits[s.species_id] = SpeciesFit(paths=mp) if mp else SpeciesFit(hidden=True)

        out.append(PartDef(f"expr_eyes_{expr}", f"Eyes {expr}", "eyes", "eyes", (128, 114), eye_fits["red_fox"].paths or [], species_fits=eye_fits))
        out.append(PartDef(f"expr_brows_{expr}", f"Brows {expr}", "eyebrows", "brows", (128, 96), brow_fits["red_fox"].paths or [], species_fits=brow_fits))
        out.append(PartDef(f"expr_mouth_{expr}", f"Mouth {expr}", "mouth", "mouth", (128, 140), mouth_fits["red_fox"].paths or [], species_fits=mouth_fits))
    return out
