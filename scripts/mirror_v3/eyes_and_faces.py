"""Expressive multi-layer eyes, brows, muzzles, beaks, whiskers, and expression override sets."""

from __future__ import annotations

from .geometry import cubic, ellipse_d, f, line, move, quad, smooth_open_d, tilted_ellipse_d
from .schema import BLUSH_SOFT, BLUSH_WARM, CREAM_HI, INK_LIGHT, PartDef, Prim, SpeciesFit, lin_grad, rad_grad, GradStop
from .species_registry import SPECIES_LIST, SpeciesSpec


def cheek_blush(cx: float, cy: float, rx: float = 11.5, ry: float = 7.2, op: float = 0.50) -> Prim:
    return Prim(
        d=ellipse_d(cx, cy, rx, ry),
        grad=rad_grad(
            cx, cy, rx * 1.1,
            (0.0, BLUSH_WARM, op),
            (0.6, BLUSH_SOFT, op * 0.48),
            (1.0, BLUSH_SOFT, 0.0),
        ),
    )


def _single_eye(spec: SpeciesSpec, cx: float, cy: float, side: int) -> list[Prim]:
    """side = -1 for left eye, +1 for right eye. Multi-layer soulful illustrator eyes."""
    s = spec.eye_scale
    st = spec.eye_style
    out: list[Prim] = []

    if st == "zen_oval":
        # Capybara iconic calm, warm, slightly heavy-lidded eyes
        rx, ry = 7.5 * s, 5.2 * s
        out.append(Prim(d=ellipse_d(cx, cy, rx, ry), fill=INK_LIGHT, stroke=INK_LIGHT, sw=1.0))
        out.append(Prim(d=ellipse_d(cx, cy + 1.0 * s, rx * 0.72, ry * 0.62), fill="eye:+0.22", opacity=0.45))
        # Relaxed heavy upper lid bar
        out.append(Prim(
            d=f"{move(cx - rx - 2.2, cy - 2.0)} {quad(cx, cy - ry - 1.5, cx + rx + 2.2, cy - 1.6)}",
            stroke=INK_LIGHT, sw=2.6,
        ))
        # Gentle bottom highlight + single warm catchlight
        out.append(Prim(d=ellipse_d(cx - 2.3 * s, cy - 1.3 * s, 1.8 * s, 1.5 * s), fill=CREAM_HI, opacity=0.92))
        out.append(Prim(d=ellipse_d(cx + 2.1 * s, cy + 1.4 * s, 0.9 * s, 0.8 * s), fill=CREAM_HI, opacity=0.65))
        return out

    if st == "owl_disc":
        # Huge luminous nocturnal owl eyes with warm golden outer ring
        r = 10.2 * s
        out.append(Prim(
            d=ellipse_d(cx, cy, r + 1.4, r + 1.4),
            fill=None, stroke="#8B684A", sw=1.8, opacity=0.72,
        ))
        out.append(Prim(
            d=ellipse_d(cx, cy, r, r),
            grad=rad_grad(cx, cy - 1.5, r, (0.0, "#F5D07E", 1.0), (0.68, "#C98D3B", 1.0), (1.0, "#754C26", 1.0)),
            stroke=INK_LIGHT, sw=2.0,
        ))
        out.append(Prim(d=ellipse_d(cx, cy, r * 0.66, r * 0.68), fill="#261922"))
        # Warm rim crescent inside iris
        out.append(Prim(
            d=f"{move(cx - r * 0.62, cy + r * 0.35)} {quad(cx, cy + r * 0.82, cx + r * 0.62, cy + r * 0.35)}",
            stroke="#FCE5A2", sw=1.8, opacity=0.72,
        ))
        # Double catchlight
        out.append(Prim(d=tilted_ellipse_d(cx - 3.6 * s, cy - 3.8 * s, 3.0 * s, 2.3 * s, -22), fill=CREAM_HI))
        out.append(Prim(d=ellipse_d(cx + 3.2 * s, cy + 2.8 * s, 1.4 * s, 1.4 * s), fill=CREAM_HI, opacity=0.88))
        return out

    if st == "frog_perched":
        # Glossy wide golden-rimmed eyes sitting high atop the frog's head
        r = 9.2 * s
        out.append(Prim(
            d=ellipse_d(cx, cy, r, r * 0.96),
            grad=rad_grad(cx - 2, cy - 3, r, (0.0, "#FAF2CE", 1.0), (0.72, "#E8D08B", 1.0), (1.0, "#BFA159", 1.0)),
            stroke=INK_LIGHT, sw=2.1,
        ))
        out.append(Prim(d=ellipse_d(cx, cy + 0.5, 5.4 * s, 5.6 * s), fill="#2B1C25"))
        out.append(Prim(d=tilted_ellipse_d(cx - 2.3 * s, cy - 2.4 * s, 2.4 * s, 1.9 * s, -24), fill=CREAM_HI))
        out.append(Prim(d=ellipse_d(cx + 2.2 * s, cy + 2.2 * s, 1.1 * s, 1.1 * s), fill=CREAM_HI, opacity=0.82))
        return out

    if st == "cat_bright":
        # Expressive slightly upturned almond feline eyes with luminous lower iris crescent
        rx, ry = 8.4 * s, 8.8 * s
        out.append(Prim(d=tilted_ellipse_d(cx, cy, rx * 1.06, ry * 0.98, side * -6), fill=CREAM_HI, stroke=INK_LIGHT, sw=1.8))
        out.append(Prim(
            d=tilted_ellipse_d(cx, cy + 0.3, rx * 0.80, ry * 0.84, side * -4),
            grad=lin_grad(cx, cy - ry, cx, cy + ry, "eye:-0.32", "eye", "eye:+0.36"),
        ))
        out.append(Prim(d=ellipse_d(cx, cy + 0.4, rx * 0.38, ry * 0.62), fill="#231622"))
        # Thick charming upper eyelash curve with flick
        out.append(Prim(
            d=f"{move(cx - side * (rx * 0.95), cy - 1.5)} {quad(cx, cy - ry - 1.5, cx + side * (rx * 1.18), cy - 5.2)}",
            stroke=INK_LIGHT, sw=2.7,
        ))
        # Double catchlights
        out.append(Prim(d=tilted_ellipse_d(cx - 2.5 * s, cy - 2.6 * s, 2.3 * s, 1.8 * s, -22), fill=CREAM_HI))
        out.append(Prim(d=ellipse_d(cx + 2.3 * s, cy + 2.6 * s, 1.1 * s, 1.1 * s), fill=CREAM_HI, opacity=0.88))
        return out

    if st == "avian_sharp":
        # Crisp glossy dark bird eyes with warm subtle ring
        r = 6.8 * s
        if spec.species_id == "raven":
            out.append(Prim(d=ellipse_d(cx, cy, r + 2.0, r + 1.6), fill="#4E4668", opacity=0.45))
        out.append(Prim(
            d=ellipse_d(cx, cy, r, r),
            grad=rad_grad(cx - 1.5, cy - 2, r, (0.0, "#4E3E52", 1.0), (0.65, "#241925", 1.0), (1.0, "#1A121C", 1.0)),
            stroke=INK_LIGHT, sw=1.7,
        ))
        out.append(Prim(d=tilted_ellipse_d(cx - 2.2 * s, cy - 2.2 * s, 2.1 * s, 1.7 * s, -20), fill=CREAM_HI))
        out.append(Prim(d=ellipse_d(cx + 2.0 * s, cy + 2.0 * s, 0.95 * s, 0.95 * s), fill=CREAM_HI, opacity=0.80))
        return out

    if st == "almond_warm":
        # Fox / Shiba / Corgi warm expressive storybook eyes (sclera + rich amber-brown iris + glossy catchlights + upper lash)
        rx, ry = 7.9 * s, 8.2 * s
        out.append(Prim(d=ellipse_d(cx, cy, rx, ry), fill=CREAM_HI, stroke=INK_LIGHT, sw=1.5))
        out.append(Prim(
            d=ellipse_d(cx, cy + 0.3, rx * 0.78, ry * 0.80),
            grad=lin_grad(cx, cy - ry * 0.7, cx, cy + ry * 0.8, "eye:-0.35", "eye", "eye:+0.38"),
        ))
        out.append(Prim(d=ellipse_d(cx, cy + 0.2, rx * 0.45, ry * 0.48), fill="#261722"))
        # Soft warm crescent bottom glow
        out.append(Prim(
            d=f"{move(cx - rx * 0.42, cy + ry * 0.45)} {quad(cx, cy + ry * 0.72, cx + rx * 0.42, cy + ry * 0.45)}",
            stroke="#F5D3A1", sw=1.3, opacity=0.62,
        ))
        # Upper curved lid
        out.append(Prim(
            d=f"{move(cx - rx - 0.8, cy - 1.2)} {quad(cx, cy - ry - 2.0, cx + rx + side * 1.8, cy - 2.6)}",
            stroke=INK_LIGHT, sw=2.6,
        ))
        # Catchlights
        out.append(Prim(d=tilted_ellipse_d(cx - 2.2 * s, cy - 2.5 * s, 2.3 * s, 1.8 * s, -22), fill=CREAM_HI))
        out.append(Prim(d=ellipse_d(cx + 2.2 * s, cy + 2.3 * s, 1.05 * s, 1.05 * s), fill=CREAM_HI, opacity=0.86))
        return out

    # Default: dewy_round (Rabbit, Bear, Red Panda, Otter, Hedgehog, Tanuki, Koala, Fennec)
    rx, ry = 7.4 * s, 8.0 * s
    out.append(Prim(d=ellipse_d(cx, cy, rx, ry), fill="#33202E", stroke=INK_LIGHT, sw=1.2))
    # Subtle warm iris pool in lower half
    out.append(Prim(
        d=ellipse_d(cx, cy + 1.5 * s, rx * 0.72, ry * 0.56),
        grad=lin_grad(cx, cy, cx, cy + ry, "eye:-0.15", "eye:+0.42"),
        opacity=0.68,
    ))
    # Upper curved lid with gentle thickness
    out.append(Prim(
        d=f"{move(cx - rx - 0.6, cy - 1.2)} {quad(cx, cy - ry - 1.3, cx + rx + side * 1.2, cy - 1.6)}",
        stroke=INK_LIGHT, sw=2.1,
    ))
    out.append(Prim(d=tilted_ellipse_d(cx - 2.3 * s, cy - 2.6 * s, 2.4 * s, 1.9 * s, -22), fill=CREAM_HI))
    out.append(Prim(d=ellipse_d(cx + 2.2 * s, cy + 2.3 * s, 1.1 * s, 1.1 * s), fill=CREAM_HI, opacity=0.82))
    return out


def build_eyes_parts() -> list[PartDef]:
    parts: list[PartDef] = []
    # Default per-species eyes part
    base_fits: dict[str, SpeciesFit] = {}
    for s in SPECIES_LIST:
        prims = (
            _single_eye(s, 128.0 - s.eye_dx, s.eye_y, -1)
            + _single_eye(s, 128.0 + s.eye_dx, s.eye_y, 1)
        )
        # Rosy cheek blushes tucked slightly outward below outer eyes
        blush_y = s.eye_y + (16.5 if s.eye_style != "frog_perched" else 31.0)
        blush_x = s.eye_dx + (11.0 if s.eye_style != "frog_perched" else 1.5)
        prims.append(cheek_blush(128.0 - blush_x, blush_y, 11.2, 6.8, 0.50))
        prims.append(cheek_blush(128.0 + blush_x, blush_y, 11.2, 6.8, 0.50))
        base_fits[s.species_id] = SpeciesFit(paths=prims)
    parts.append(PartDef(
        part_id="eyes_default", name="Species Eyes", slot="eyes", bone_id="eyes",
        anchor=(128.0, 114.0), paths=base_fits["red_fox"].paths or [], species_fits=base_fits,
    ))

    # Expression overrides (each fitted to every species' exact eye coords!)
    happy_fits: dict[str, SpeciesFit] = {}
    blink_fits: dict[str, SpeciesFit] = {}
    dreamy_fits: dict[str, SpeciesFit] = {}
    for s in SPECIES_LIST:
        lx, rx, ey = 128.0 - s.eye_dx, 128.0 + s.eye_dx, s.eye_y
        blush_y = ey + (15.5 if s.eye_style != "frog_perched" else 31.0)
        blush_x = s.eye_dx + (11.0 if s.eye_style != "frog_perched" else 1.5)
        w = 8.8 * s.eye_scale
        happy_fits[s.species_id] = SpeciesFit(paths=[
            Prim(d=f"{move(lx - w, ey + 2.5)} {quad(lx, ey - 7.8 * s.eye_scale, lx + w, ey + 2.5)}", stroke=INK_LIGHT, sw=2.7),
            Prim(d=f"{move(rx - w, ey + 2.5)} {quad(rx, ey - 7.8 * s.eye_scale, rx + w, ey + 2.5)}", stroke=INK_LIGHT, sw=2.7),
            cheek_blush(128.0 - blush_x, blush_y, 12.2, 7.6, 0.62),
            cheek_blush(128.0 + blush_x, blush_y, 12.2, 7.6, 0.62),
        ])
        blink_fits[s.species_id] = SpeciesFit(paths=[
            Prim(d=f"{move(lx - w, ey + 0.5)} {quad(lx, ey + 4.8, lx + w, ey + 0.5)}", stroke=INK_LIGHT, sw=2.5),
            Prim(d=f"{move(rx - w, ey + 0.5)} {quad(rx, ey + 4.8, rx + w, ey + 0.5)}", stroke=INK_LIGHT, sw=2.5),
            cheek_blush(128.0 - blush_x, blush_y, 11.2, 6.8, 0.50),
            cheek_blush(128.0 + blush_x, blush_y, 11.2, 6.8, 0.50),
        ])
        dreamy_fits[s.species_id] = SpeciesFit(paths=[
            Prim(d=ellipse_d(lx, ey - 1.0, 7.6 * s.eye_scale, 7.6 * s.eye_scale), fill="#322030", stroke=INK_LIGHT, sw=1.4),
            Prim(d=ellipse_d(rx, ey - 1.0, 7.6 * s.eye_scale, 7.6 * s.eye_scale), fill="#322030", stroke=INK_LIGHT, sw=1.4),
            Prim(d=f"{move(lx, ey - 5.2)} {line(lx + 1.2, ey - 2.0)} {line(lx + 4.4, ey - 1.0)} {line(lx + 1.2, ey + 0.2)} {line(lx, ey + 3.2)} {line(lx - 1.2, ey + 0.2)} {line(lx - 4.4, ey - 1.0)} {line(lx - 1.2, ey - 2.0)} Z", fill="#FFE99F"),
            Prim(d=f"{move(rx, ey - 5.2)} {line(rx + 1.2, ey - 2.0)} {line(rx + 4.4, ey - 1.0)} {line(rx + 1.2, ey + 0.2)} {line(rx, ey + 3.2)} {line(rx - 1.2, ey + 0.2)} {line(rx - 4.4, ey - 1.0)} {line(rx - 1.2, ey - 2.0)} Z", fill="#FFE99F"),
            cheek_blush(128.0 - blush_x, blush_y, 12.0, 7.4, 0.58),
            cheek_blush(128.0 + blush_x, blush_y, 12.0, 7.4, 0.58),
        ])

    parts.append(PartDef("eyes_happy_arc", "Happy Arc Eyes", "eyes", "eyes", (128, 114), happy_fits["red_fox"].paths or [], species_fits=happy_fits))
    parts.append(PartDef("eyes_blink_line", "Calm Blink Eyes", "eyes", "eyes", (128, 114), blink_fits["red_fox"].paths or [], species_fits=blink_fits))
    parts.append(PartDef("eyes_dreamy", "Stargaze Eyes", "eyes", "eyes", (128, 114), dreamy_fits["red_fox"].paths or [], species_fits=dreamy_fits))
    return parts


def build_brows_parts() -> list[PartDef]:
    fits: dict[str, SpeciesFit] = {}
    for s in SPECIES_LIST:
        lx, rx, by = 128.0 - s.eye_dx, 128.0 + s.eye_dx, s.brow_y
        if s.species_id == "shiba_inu":
            # Iconic Shiba cream eyebrow beans!
            fits[s.species_id] = SpeciesFit(paths=[
                Prim(d=tilted_ellipse_d(lx + 1.5, by, 5.2, 3.6, -14), fill=s.fur_secondary, stroke=INK_LIGHT, sw=1.1, opacity=0.95),
                Prim(d=tilted_ellipse_d(rx - 1.5, by, 5.2, 3.6, 14), fill=s.fur_secondary, stroke=INK_LIGHT, sw=1.1, opacity=0.95),
            ])
        elif s.species_id == "red_panda":
            fits[s.species_id] = SpeciesFit(paths=[
                Prim(d=tilted_ellipse_d(lx + 1.0, by, 6.2, 4.0, -16), fill="#FFF6E8", opacity=0.95),
                Prim(d=tilted_ellipse_d(rx - 1.0, by, 6.2, 4.0, 16), fill="#FFF6E8", opacity=0.95),
            ])
        elif s.species_id == "tree_frog":
            fits[s.species_id] = SpeciesFit(paths=[
                Prim(d=f"{move(lx - 5.5, by + 2.0)} {quad(lx, by - 1.5, lx + 5.5, by + 2.0)}", stroke="#527B48", sw=1.6, opacity=0.65),
                Prim(d=f"{move(rx - 5.5, by + 2.0)} {quad(rx, by - 1.5, rx + 5.5, by + 2.0)}", stroke="#527B48", sw=1.6, opacity=0.65),
            ])
        elif s.species_id == "barn_owl":
            # Warm feathered brow V-rim above disc
            fits[s.species_id] = SpeciesFit(paths=[
                Prim(d=f"{move(128 - 28, by + 2)} {quad(128 - 10, by - 6, 128, by + 10)} {quad(128 + 10, by - 6, 128 + 28, by + 2)}", stroke="#8E6240", sw=2.6, opacity=0.82),
            ])
        else:
            fits[s.species_id] = SpeciesFit(paths=[
                Prim(d=f"{move(lx - 6.0, by + 1.8)} {quad(lx, by - 3.2, lx + 6.0, by + 1.0)}", stroke=INK_LIGHT, sw=2.0, opacity=0.72),
                Prim(d=f"{move(rx - 6.0, by + 1.0)} {quad(rx, by - 3.2, rx + 6.0, by + 1.8)}", stroke=INK_LIGHT, sw=2.0, opacity=0.72),
            ])
    return [PartDef("brows_default", "Species Brows", "eyebrows", "brows", (128, 96), fits["red_fox"].paths or [], species_fits=fits)]


def build_muzzle_and_mouth_parts() -> list[PartDef]:
    muzzle_fits: dict[str, SpeciesFit] = {}
    mouth_fits: dict[str, SpeciesFit] = {}
    for s in SPECIES_LIST:
        ny = s.nose_y
        my = s.mouth_y
        prims: list[Prim] = []
        mprims: list[Prim] = []

        if s.species_id == "barn_owl":
            # Sculpted hooked cream-gold beak
            prims.append(Prim(
                d=f"{move(128, ny - 9.0)} {cubic(135, ny - 7.0, 136, ny + 3.0, 128, ny + 10.0)} {cubic(120, ny + 3.0, 121, ny - 7.0, 128, ny - 9.0)} Z",
                grad=lin_grad(124, ny - 8, 134, ny + 10, "#F5D085", "#D19749", "#9F6B2E"),
                stroke=INK_LIGHT, sw=2.0,
            ))
            prims.append(Prim(d=f"{move(125, ny - 4)} {quad(126.5, ny + 1, 128, ny + 7)}", stroke=CREAM_HI, sw=1.1, opacity=0.58))
        elif s.species_id == "emperor_penguin":
            # Sleek tapered emperor penguin beak with golden-orange side stripe
            prims.append(Prim(
                d=f"{move(128, ny - 6.0)} {cubic(137, ny - 3.0, 138, ny + 3.0, 128, ny + 12.5)} {cubic(118, ny + 3.0, 119, ny - 3.0, 128, ny - 6.0)} Z",
                grad=lin_grad(120, ny - 5, 136, ny + 12, "#4B566E", "#2C3344"),
                stroke=INK_LIGHT, sw=2.0,
            ))
            prims.append(Prim(
                d=f"{move(121, ny - 1.5)} {quad(128, ny + 3.0, 135, ny - 1.5)}",
                stroke="#F29B4B", sw=2.1,
            ))
        elif s.species_id == "raven":
            # Sharp corvid editorial beak
            prims.append(Prim(
                d=f"{move(128, ny - 7.5)} {cubic(139, ny - 3.0, 141, ny + 3.0, 128, ny + 13.5)} {cubic(115, ny + 3.0, 117, ny - 3.0, 128, ny - 7.5)} Z",
                grad=lin_grad(121, ny - 6, 136, ny + 12, "#59546E", "#2B2738"),
                stroke=INK_LIGHT, sw=2.0,
            ))
            prims.append(Prim(d=f"{move(128, ny - 5.5)} {line(128, ny + 9.5)}", stroke="#837D9C", sw=1.1, opacity=0.52))
        elif s.species_id == "capybara":
            # Iconic broad rectangular-oval soft snout!
            prims.append(Prim(
                d=f"{move(128, ny - 14)} {cubic(149, ny - 14, 155, ny - 4, 153, ny + 10)} {cubic(151, ny + 22, 142, ny + 25, 128, ny + 25)} {cubic(114, ny + 25, 105, ny + 22, 103, ny + 10)} {cubic(101, ny - 4, 107, ny - 14, 128, ny - 14)} Z",
                grad=lin_grad(112, ny - 14, 144, ny + 24, "#9A6D48", "#7E5638"),
                stroke=INK_LIGHT, sw=2.1,
            ))
            # Distinct soft comma nostrils
            prims.append(Prim(d=tilted_ellipse_d(118.5, ny - 4.0, 3.0, 2.0, 26), fill=INK_LIGHT))
            prims.append(Prim(d=tilted_ellipse_d(137.5, ny - 4.0, 3.0, 2.0, -26), fill=INK_LIGHT))
            prims.append(Prim(d=f"{move(128, ny + 1.0)} {line(128, ny + 12.5)}", stroke=INK_LIGHT, sw=1.9))
            mprims.append(Prim(
                d=f"{move(117, my - 3.5)} {cubic(121, my + 3.0, 126, my + 2.0, 128, my - 2.0)} {cubic(130, my + 2.0, 135, my + 3.0, 139, my - 3.5)}",
                stroke=INK_LIGHT, sw=2.0,
            ))
        elif s.species_id == "koala":
            # Iconic big plush charcoal oval koala nose!
            prims.append(Prim(
                d=f"{move(128, ny - 12.5)} {cubic(140, ny - 12.5, 141, ny + 2.0, 138, ny + 10.5)} {cubic(135, ny + 15.5, 121, ny + 15.5, 118, ny + 10.5)} {cubic(115, ny + 2.0, 116, ny - 12.5, 128, ny - 12.5)} Z",
                grad=lin_grad(120, ny - 12, 136, ny + 14, "#5D575E", "#332C32"),
                stroke=INK_LIGHT, sw=2.0,
            ))
            prims.append(Prim(d=tilted_ellipse_d(123.5, ny - 5.5, 4.2, 2.6, -24), fill="#9A949C", opacity=0.55))
            mprims.append(Prim(d=f"{move(121, my)} {quad(128, my + 4.8, 135, my)}", stroke=INK_LIGHT, sw=2.0))
        elif s.species_id == "tree_frog":
            # Tiny nostrils + wide cheerful frog smile
            prims.append(Prim(d=ellipse_d(123, ny - 2, 1.5, 1.3), fill="#42673A"))
            prims.append(Prim(d=ellipse_d(133, ny - 2, 1.5, 1.3), fill="#42673A"))
            mprims.append(Prim(
                d=f"{move(104, my - 2.0)} {cubic(114, my + 8.5, 142, my + 8.5, 152, my - 2.0)}",
                stroke=INK_LIGHT, sw=2.2,
            ))
        else:
            # Soft mammal muzzle pad (for bear, otter, fox, shiba, corgi, cat, rabbit, panda, tanuki, leopard, hedgehog, fennec)
            if s.species_id in ("grizzly_bear", "sea_otter", "shiba_inu", "corgi", "red_fox", "red_panda", "tanuki", "snow_leopard"):
                prims.append(Prim(
                    d=ellipse_d(128.0, ny + 6.0, s.muzzle_rx, s.muzzle_ry),
                    grad=lin_grad(128 - s.muzzle_rx, ny - s.muzzle_ry + 4, 128 + s.muzzle_rx, ny + s.muzzle_ry + 8, s.fur_secondary, f"{s.fur_secondary}:-0.06"),
                    stroke=INK_LIGHT if s.species_id in ("grizzly_bear", "sea_otter") else None,
                    sw=1.5 if s.species_id in ("grizzly_bear", "sea_otter") else 0.0,
                    opacity=0.96,
                ))
            # Sculpted nose button / rounded triangle
            nw, nh = (8.0, 5.6) if s.species_id in ("grizzly_bear", "shiba_inu") else (6.5, 4.6)
            if s.species_id in ("tuxedo_cat", "cottontail_rabbit", "snow_leopard", "fennec_fox"):
                nw, nh = 5.6, 4.2
            prims.append(Prim(
                d=f"{move(128 - nw, ny - nh * 0.55)} {cubic(128 - nw * 0.3, ny - nh * 1.15, 128 + nw * 0.3, ny - nh * 1.15, 128 + nw, ny - nh * 0.55)} {cubic(128 + nw * 0.9, ny + nh * 0.45, 128 + nw * 0.35, ny + nh * 1.05, 128, ny + nh * 1.05)} {cubic(128 - nw * 0.35, ny + nh * 1.05, 128 - nw * 0.9, ny + nh * 0.45, 128 - nw, ny - nh * 0.55)} Z",
                fill=s.nose_color, stroke=INK_LIGHT, sw=1.4,
            ))
            # Specular nose highlight
            prims.append(Prim(d=ellipse_d(128 - nw * 0.28, ny - nh * 0.32, nw * 0.26, nh * 0.20), fill=CREAM_HI, opacity=0.72))
            if s.has_whiskers:
                wy = ny + 6.0
                for side in (-1, 1):
                    prims.append(Prim(d=f"{move(128 + side * 14, wy - 1.5)} {quad(128 + side * 26, wy - 3.5, 128 + side * 37, wy - 4.5)}", stroke=INK_LIGHT, sw=1.25, opacity=0.62))
                    prims.append(Prim(d=f"{move(128 + side * 15, wy + 2.5)} {quad(128 + side * 27, wy + 3.0, 128 + side * 36, wy + 4.8)}", stroke=INK_LIGHT, sw=1.25, opacity=0.58))
            # Charming sweet `w` smile!
            sw_mouth = 9.0 if s.species_id in ("grizzly_bear", "sea_otter", "shiba_inu", "corgi") else 7.8
            mprims.append(Prim(
                d=f"{move(128, ny + nh * 1.0)} {line(128, my - 3.5)} {move(128 - sw_mouth, my - 2.6)} {cubic(128 - sw_mouth * 0.55, my + 3.8, 128 - 1.5, my + 2.2, 128, my - 3.5)} {cubic(128 + 1.5, my + 2.2, 128 + sw_mouth * 0.55, my + 3.8, 128 + sw_mouth, my - 2.6)}",
                stroke=INK_LIGHT, sw=2.0,
            ))

        muzzle_fits[s.species_id] = SpeciesFit(paths=prims)
        mouth_fits[s.species_id] = SpeciesFit(paths=mprims) if mprims else SpeciesFit(hidden=True)

    return [
        PartDef("nose_muzzle_default", "Species Muzzle", "nose_muzzle", "nose_muzzle", (128, 128), muzzle_fits["red_fox"].paths or [], species_fits=muzzle_fits),
        PartDef("mouth_default", "Species Smile", "mouth", "mouth", (128, 140), mouth_fits["red_fox"].paths or [], species_fits=mouth_fits),
    ]
