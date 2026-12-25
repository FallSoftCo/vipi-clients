"""Parametric per-species wardrobe fitter generating bespoke `speciesFits[speciesId]` paths."""

from __future__ import annotations

from .geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d, tapered_limb_d, tilted_ellipse_d
from .pose_frames import draw_shoe_front
from .schema import CREAM_HI, INK_LIGHT, PartDef, Prim, SpeciesFit, lin_grad, rad_grad, soft_shadow
from .species_registry import SPECIES_LIST, SpeciesSpec
from .wardrobe.wave5_v3_defaults import build_wave5_overrides
from .wardrobe.wave5b_v3_garments import build_wave5b_overrides


def _fit_beanie(s: SpeciesSpec) -> SpeciesFit:
    top_y = s.head_top_y - 24.0
    if s.species_id == "tree_frog":
        # Sit charmingly BETWEEN the perched eyes so frog eyes shine cleanly!
        cx = 128.0
        w = 21.0
        cuff_y = s.head_top_y + 3.0
        return SpeciesFit(
            z_offset=4,
            paths=[
                Prim(
                    d=f"{move(cx - w, cuff_y)} {cubic(cx - w + 1, top_y - 1, cx + w - 1, top_y - 1, cx + w, cuff_y)} Z",
                    grad=lin_grad(cx - w, top_y, cx + w, cuff_y, "accent_primary:+0.28", "accent_primary", "accent_primary:-0.20"),
                    stroke=INK_LIGHT, sw=2.1, shadow=soft_shadow(0, 3, 4, 0.18),
                ),
                Prim(
                    d=f"{move(cx - w - 3, cuff_y + 6)} {quad(cx, cuff_y - 1, cx + w + 3, cuff_y + 6)} {cubic(cx + w + 4, cuff_y - 2, cx + w + 2, cuff_y - 8, cx + w, cuff_y - 8)} {quad(cx, cuff_y - 12, cx - w, cuff_y - 8)} {cubic(cx - w - 2, cuff_y - 8, cx - w - 4, cuff_y - 2, cx - w - 3, cuff_y + 6)} Z",
                    grad=lin_grad(cx - w, cuff_y - 9, cx + w, cuff_y + 6, "accent_secondary:+0.22", "accent_secondary", "accent_secondary:-0.16"),
                    stroke=INK_LIGHT, sw=2.0,
                ),
                Prim(
                    d=ellipse_d(cx, top_y - 4.0, 6.8, 6.0),
                    grad=rad_grad(cx - 2, top_y - 6, 7.5, (0.0, "accent_secondary:+0.30", 1.0), (1.0, "accent_secondary:-0.16", 1.0)),
                    stroke=INK_LIGHT, sw=1.9,
                ),
            ],
        )

    # Hug cranium dome cleanly between/above ears!
    hw = s.head_rx_top * (0.86 if s.ear_style in ("fox_tall", "cat_pointed", "rabbit_tall", "corgi_wide", "fennec_giant") else 0.94)
    if s.species_id == "barn_owl":
        hw = s.head_rx_top * 0.88
    cuff_y = s.head_top_y + (13.0 if s.species_id == "barn_owl" else 17.0)
    crown_y = s.head_top_y - 24.0
    prims = [
        # Soft cast shadow onto forehead
        Prim(
            d=f"{move(128 - hw + 2, cuff_y + 5.5)} {quad(128, cuff_y + 0.5, 128 + hw - 2, cuff_y + 5.5)}",
            stroke="#2E1C28", sw=4.2, opacity=0.16,
        ),
        # Knit dome
        Prim(
            d=f"{move(128 - hw, cuff_y)} {cubic(128 - hw + 2, crown_y + 2, 128 - 18, crown_y - 2, 128, crown_y - 2)} {cubic(128 + 18, crown_y - 2, 128 + hw - 2, crown_y + 2, 128 + hw, cuff_y)} Z",
            grad=lin_grad(128 - hw, crown_y, 128 + hw, cuff_y, "accent_primary:+0.28", "accent_primary", "accent_primary:-0.20"),
            stroke=INK_LIGHT, sw=2.2,
            shadow=soft_shadow(0, 3.5, 5, 0.20),
        ),
        # Knit ribbed fold cuff hugging skull curvature
        Prim(
            d=f"{move(128 - hw - 4.0, cuff_y + 5.0)} {quad(128, cuff_y - 4.5, 128 + hw + 4.0, cuff_y + 5.0)} {cubic(128 + hw + 5.5, cuff_y - 3.0, 128 + hw + 3.0, cuff_y - 10.5, 128 + hw, cuff_y - 11.5)} {quad(128, cuff_y - 19.5, 128 - hw, cuff_y - 11.5)} {cubic(128 - hw - 3.0, cuff_y - 10.5, 128 - hw - 5.5, cuff_y - 3.0, 128 - hw - 4.0, cuff_y + 5.0)} Z",
            grad=lin_grad(128 - hw, cuff_y - 14, 128 + hw, cuff_y + 5, "accent_secondary:+0.24", "accent_secondary", "accent_secondary:-0.16"),
            stroke=INK_LIGHT, sw=2.1,
        ),
    ]
    # Vertical knit rib ticks
    for frac in (-0.62, -0.31, 0.0, 0.31, 0.62):
        rx = 128.0 + hw * frac
        dy_c = -3.8 * (1.0 - frac * frac)
        prims.append(Prim(
            d=f"{move(rx, cuff_y - 12.0 + dy_c)} {line(rx, cuff_y + 1.0 + dy_c)}",
            stroke=INK_LIGHT, sw=1.25, opacity=0.38,
        ))
    # Fluffy pom-pom!
    prims.append(Prim(
        d=ellipse_d(128.0, crown_y - 6.0, 8.8, 7.6),
        grad=rad_grad(125.0, crown_y - 9.0, 10.0, (0.0, "accent_secondary:+0.32", 1.0), (1.0, "accent_secondary:-0.16", 1.0)),
        stroke=INK_LIGHT, sw=2.0,
    ))
    return SpeciesFit(paths=prims, z_offset=3)


def _fit_beret(s: SpeciesSpec) -> SpeciesFit:
    # Charming tilted French wool beret seated flush on cranium between tall ears!
    hw = s.head_rx_top * (0.76 if s.ear_style in ("fox_tall", "rabbit_tall", "fennec_giant") else 0.88)
    base_y = s.head_top_y + 7.5
    if s.species_id == "tree_frog":
        hw = 22.0
        base_y = s.head_top_y + 1.5
    # Slight stylish tilt to the right-up
    return SpeciesFit(
        z_offset=4,
        paths=[
            Prim(
                d=f"{move(128 - hw + 2, base_y + 5.0)} {quad(128, base_y - 1.0, 128 + hw - 2, base_y + 3.0)}",
                stroke="#2E1C28", sw=4.0, opacity=0.18,
            ),
            Prim(
                d=f"{move(128 - hw, base_y + 2.0)} {cubic(128 - hw - 6, base_y - 24, 128 + 10, base_y - 31, 128 + hw + 5, base_y - 10)} {cubic(128 + hw + 10, base_y - 2, 128 + hw, base_y + 4, 128 + hw - 4, base_y + 2)} {quad(128, base_y - 6.0, 128 - hw, base_y + 2.0)} Z",
                grad=lin_grad(128 - hw, base_y - 28, 128 + hw, base_y + 4, "accent_primary:+0.32", "accent_primary", "accent_primary:-0.20"),
                stroke=INK_LIGHT, sw=2.2, shadow=soft_shadow(0, 3.5, 4.5, 0.22),
            ),
            # Soft crown highlight + wool seam + cute stem nib!
            Prim(
                d=f"{move(128 - hw * 0.52, base_y - 15)} {quad(128 - 2, base_y - 23, 128 + hw * 0.45, base_y - 16)}",
                stroke="accent_primary:+0.48", sw=2.0, opacity=0.55,
            ),
            Prim(
                d=f"{move(128 - hw + 4, base_y - 1.0)} {quad(128, base_y - 8.5, 128 + hw - 6, base_y - 1.5)}",
                stroke="accent_primary:-0.26", sw=1.4, opacity=0.58,
            ),
            Prim(
                d=f"{move(128 + 3, base_y - 22.5)} {quad(128 + 8, base_y - 30.5, 128 + 14, base_y - 28.0)}",
                stroke=INK_LIGHT, sw=2.4,
            ),
        ],
    )


def _fit_glasses(s: SpeciesSpec) -> SpeciesFit:
    lx = 128.0 - s.eye_dx
    rx = 128.0 + s.eye_dx
    ey = s.eye_y
    r = max(11.5, min(16.0, 12.6 * s.eye_scale))
    glass_col = "#C8A05E" if s.species_id in ("raven", "tuxedo_cat") else "#4A3238"
    if s.species_id == "tree_frog":
        r = 12.2
        return SpeciesFit(paths=[
            Prim(d=ellipse_d(lx, ey, r - 1.0, r - 1.0), fill="#FFFBF2", opacity=0.14),
            Prim(d=ellipse_d(rx, ey, r - 1.0, r - 1.0), fill="#FFFBF2", opacity=0.14),
            Prim(d=f"{move(lx - r * 0.52, ey - r * 0.36)} {quad(lx - r * 0.14, ey - r * 0.65, lx + r * 0.16, ey - r * 0.45)}", stroke=CREAM_HI, sw=1.6, opacity=0.65),
            Prim(d=f"{move(rx - r * 0.52, ey - r * 0.36)} {quad(rx - r * 0.14, ey - r * 0.65, rx + r * 0.16, ey - r * 0.45)}", stroke=CREAM_HI, sw=1.6, opacity=0.65),
            Prim(d=ellipse_d(lx, ey, r, r), fill=None, stroke=glass_col, sw=2.2, shadow=soft_shadow(0, 2, 3, 0.12)),
            Prim(d=ellipse_d(rx, ey, r, r), fill=None, stroke=glass_col, sw=2.2, shadow=soft_shadow(0, 2, 3, 0.12)),
            # Custom curved high bridge arching cleanly across frog brow between perched eyes!
            Prim(d=f"{move(lx + r, ey - 1.5)} {quad(128.0, ey + 2.5, rx - r, ey - 1.5)}", stroke=glass_col, sw=2.2),
        ])
    temple_end_x = s.head_rx_cheek - 1.0
    prims = [
        # Subtle warm glass lens reflection sheen!
        Prim(d=ellipse_d(lx, ey, r - 1.0, r - 1.0), fill="#FFFBF2", opacity=0.14),
        Prim(d=ellipse_d(rx, ey, r - 1.0, r - 1.0), fill="#FFFBF2", opacity=0.14),
        Prim(d=f"{move(lx - r * 0.55, ey - r * 0.35)} {quad(lx - r * 0.15, ey - r * 0.65, lx + r * 0.18, ey - r * 0.45)}", stroke=CREAM_HI, sw=1.6, opacity=0.65),
        Prim(d=f"{move(rx - r * 0.55, ey - r * 0.35)} {quad(rx - r * 0.15, ey - r * 0.65, rx + r * 0.18, ey - r * 0.45)}", stroke=CREAM_HI, sw=1.6, opacity=0.65),
        # Crisp antique-brass round rims
        Prim(d=ellipse_d(lx, ey, r, r), fill=None, stroke=glass_col, sw=2.3, shadow=soft_shadow(0, 2, 3, 0.12)),
        Prim(d=ellipse_d(rx, ey, r, r), fill=None, stroke=glass_col, sw=2.3, shadow=soft_shadow(0, 2, 3, 0.12)),
        # Bridge arch sized precisely between lenses!
        Prim(
            d=f"{move(lx + r, ey - 1.0)} {quad(128.0, ey - 5.2, rx - r, ey - 1.0)}",
            stroke=glass_col, sw=2.2,
        ),
    ]
    # Temple arms reaching cleanly to skull edge (if space permits)
    if lx - r > 128.0 - temple_end_x + 2.0:
        prims.append(Prim(d=f"{move(lx - r, ey - 1.5)} {line(128.0 - temple_end_x, ey - 4.0)}", stroke=glass_col, sw=2.0))
        prims.append(Prim(d=f"{move(rx + r, ey - 1.5)} {line(128.0 + temple_end_x, ey - 4.0)}", stroke=glass_col, sw=2.0))
    return SpeciesFit(paths=prims)


def _fit_scarf(s: SpeciesSpec) -> SpeciesFit:
    ny = s.neck_y + 1.0
    nw = s.neck_hw + 11.0
    prims = [
        # Soft under-scarf cast shadow onto chest!
        Prim(
            d=f"{move(128 - nw * 0.85, ny + 18.0)} {quad(128, ny + 25.0, 128 + nw * 0.85, ny + 18.0)}",
            stroke="#2E1C28", sw=5.5, opacity=0.14,
        ),
        # Hanging fringed scarf tail draped gently on right chest!
        Prim(
            d=f"{move(128 + nw * 0.34, ny + 8)} {cubic(128 + nw * 0.48, ny + 26, 128 + nw * 0.56, ny + 42, 128 + nw * 0.48, ny + 54)} {line(128 + nw * 0.08, ny + 55)} {cubic(128 + nw * 0.16, ny + 40, 128 + nw * 0.10, ny + 26, 128 + nw * 0.02, ny + 10)} Z",
            grad=lin_grad(128, ny + 8, 128 + nw * 0.55, ny + 55, "accent_primary:+0.20", "accent_primary", "accent_primary:-0.20"),
            stroke=INK_LIGHT, sw=2.1, shadow=soft_shadow(0, 3, 4, 0.16),
        ),
        # Fringe tassels!
        Prim(
            d=" ".join(
                f"{move(128 + nw * (0.12 + i * 0.095), ny + 54)} {line(128 + nw * (0.10 + i * 0.095), ny + 62)}"
                for i in range(4)
            ),
            stroke="accent_secondary", sw=2.2,
        ),
        # Cozy stripe accent on hanging tail
        Prim(
            d=f"{move(128 + nw * 0.11, ny + 44)} {line(128 + nw * 0.48, ny + 43)}",
            stroke="accent_secondary", sw=3.2, opacity=0.88,
        ),
        # Main wrapped knit ring hugging exact neck circumference!
        Prim(
            d=f"{move(128 - nw, ny)} {cubic(128 - nw - 3, ny + 14, 128 - 14, ny + 22, 128, ny + 22)} {cubic(128 + 14, ny + 22, 128 + nw + 3, ny + 14, 128 + nw, ny)} {quad(128, ny + 7.5, 128 - nw, ny)} Z",
            grad=lin_grad(128 - nw, ny, 128 + nw, ny + 22, "accent_primary:+0.24", "accent_primary", "accent_primary:-0.18"),
            stroke=INK_LIGHT, sw=2.2, shadow=soft_shadow(0, 3.5, 4.5, 0.20),
        ),
        # Knit diagonal rib folds
        Prim(
            d=" ".join(
                f"{move(128 + ox, ny + 6.5)} {quad(128 + ox + 2.5, ny + 13, 128 + ox - 1.5, ny + 19)}"
                for ox in (-nw * 0.56, -nw * 0.22, nw * 0.14, nw * 0.48)
            ),
            stroke=INK_LIGHT, sw=1.35, opacity=0.38,
        ),
    ]
    return SpeciesFit(paths=prims)


def _fit_hoodie(s: SpeciesSpec) -> SpeciesFit:
    cx = 128.0
    ny = s.neck_y + 1.0
    sh = s.shoulder_hw + 2.5
    wh = s.waist_hw + 3.0
    hh = s.hip_hw + 2.0
    hem_y = max(s.crotch_y + 2.0, s.waist_y + 24.0)
    oc = "outfit_tint"
    prims: list[Prim] = [
        # Torso body (`torso` bone) — per-species editorial color palette!
        Prim(
            d=(
                f"{move(cx - s.neck_hw - 3, ny)} "
                f"{cubic(cx - sh - 2, s.shoulder_y - 2, cx - wh - 4, s.chest_y, cx - hh, hem_y - 6)} "
                f"{quad(cx, hem_y + 4, cx + hh, hem_y - 6)} "
                f"{cubic(cx + wh + 4, s.chest_y, cx + sh + 2, s.shoulder_y - 2, cx + s.neck_hw + 3, ny)} "
                f"{quad(cx, ny + 10, cx - s.neck_hw - 3, ny)} Z"
            ),
            grad=lin_grad(cx - hh, ny, cx + hh, hem_y, f"{oc}:+0.18", oc, f"{oc}:-0.22"),
            stroke=INK_LIGHT, sw=2.3, shadow=soft_shadow(0, 3, 4.5, 0.16),
            bone_id="torso",
        ),
        # Ribbed waist cuff with subtle vertical knit ticks!
        Prim(
            d=f"{move(cx - hh + 1, hem_y - 9)} {quad(cx, hem_y - 3, cx + hh - 1, hem_y - 9)} {line(cx + hh - 2, hem_y - 1)} {quad(cx, hem_y + 5, cx - hh + 2, hem_y - 1)} Z",
            fill=f"{oc}:-0.24", stroke=INK_LIGHT, sw=1.8, bone_id="torso",
        ),
        Prim(
            d=" ".join(
                f"{move(cx + ox, hem_y - 5.5)} {line(cx + ox, hem_y + 0.5)}"
                for ox in (-hh * 0.55, -hh * 0.28, 0.0, hh * 0.28, hh * 0.55)
            ),
            stroke=INK_LIGHT, sw=1.1, opacity=0.32, bone_id="torso",
        ),
        # Cozy kangaroo pocket with subtle top stitching!
        Prim(
            d=f"{move(cx - wh * 0.55, hem_y - 28)} {line(cx + wh * 0.55, hem_y - 28)} {cubic(cx + wh * 0.66, hem_y - 22, cx + wh * 0.68, hem_y - 12, cx + wh * 0.54, hem_y - 10)} {line(cx - wh * 0.54, hem_y - 10)} {cubic(cx - wh * 0.68, hem_y - 12, cx - wh * 0.66, hem_y - 22, cx - wh * 0.55, hem_y - 28)} Z",
            fill=f"{oc}:-0.14", stroke=INK_LIGHT, sw=1.5, opacity=0.92, bone_id="torso",
        ),
        # Metal drawstring eyelets + drawstrings + aglet tips!
        Prim(d=ellipse_d(cx - 8, ny + 9, 2.0, 2.0), fill="#352233", bone_id="torso"),
        Prim(d=ellipse_d(cx + 8, ny + 9, 2.0, 2.0), fill="#352233", bone_id="torso"),
        Prim(
            d=f"{move(cx - 8, ny + 9)} {quad(cx - 10, ny + 22, cx - 7, ny + 32)} {move(cx + 8, ny + 9)} {quad(cx + 10, ny + 20, cx + 8, ny + 29)}",
            stroke=CREAM_HI, sw=2.1, bone_id="torso",
        ),
        # Soft shoulder highlight arc
        Prim(
            d=f"{move(cx - sh + 6, s.shoulder_y + 2)} {quad(cx - sh * 0.4, s.shoulder_y - 6, cx - 10, ny + 8)}",
            stroke=f"{oc}:+0.42", sw=1.9, opacity=0.46, bone_id="torso",
        ),
    ]
    # Articulated raglan sleeves attached to `arm_l` & `arm_r` bones so paws poke cleanly out past cuffs!
    if not s.is_bird:
        for side, bid in ((-1, "arm_l"), (1, "arm_r")):
            sx = cx + side * (s.shoulder_hw - 5.0)
            sy = s.shoulder_y + 4.0
            ex = sx + side * (s.arm_dx_end * 0.80)
            ey = sy + s.arm_len * 0.78
            prims.append(Prim(
                d=tapered_limb_d(sx, sy, ex, ey, s.arm_w_top + 2.2, s.arm_w_end + 1.5, bend_x=side * s.arm_bend_x * 0.8, bend_y=3.0, cap_end=False),
                grad=lin_grad(sx, sy, ex, ey, f"{oc}:+0.14", f"{oc}:-0.14"),
                stroke=INK_LIGHT, sw=2.2, bone_id=bid,
            ))
            prims.append(Prim(
                d=ellipse_d(ex, ey + 1.0, s.arm_w_end + 2.0, 4.0),
                fill=f"{oc}:-0.24", stroke=INK_LIGHT, sw=1.7, bone_id=bid,
            ))
    return SpeciesFit(paths=prims)


def _fit_trench(s: SpeciesSpec) -> SpeciesFit:
    cx = 128.0
    ny = s.neck_y + 1.0
    sh = s.shoulder_hw + 5.0
    wh = s.waist_hw + 4.5
    hh = s.hip_hw + 10.0
    hem_y = s.crotch_y + 22.0
    coat_hi, coat_mid, coat_lo = "#DFC49C", "#C8A77C", "#A6845C"

    prims: list[Prim] = [
        # Left flowing coat panel (`torso` bone)
        Prim(
            d=(
                f"{move(cx - s.neck_hw - 2, ny)} "
                f"{cubic(cx - sh - 2, s.shoulder_y - 2, cx - wh - 3, s.waist_y - 6, cx - hh, hem_y)} "
                f"{quad(cx - hh * 0.45, hem_y + 6, cx - 5.5, hem_y + 2)} "
                f"{line(cx - 5.5, ny + 18)} {line(cx - s.neck_hw - 2, ny)} Z"
            ),
            grad=lin_grad(cx - hh, ny, cx, hem_y, coat_hi, coat_mid, coat_lo),
            stroke=INK_LIGHT, sw=2.3, shadow=soft_shadow(0, 3, 4.5, 0.16),
            bone_id="torso",
        ),
        # Right flowing coat panel
        Prim(
            d=(
                f"{move(cx + s.neck_hw + 2, ny)} "
                f"{cubic(cx + sh + 2, s.shoulder_y - 2, cx + wh + 3, s.waist_y - 6, cx + hh, hem_y)} "
                f"{quad(cx + hh * 0.45, hem_y + 6, cx + 5.5, hem_y + 2)} "
                f"{line(cx + 5.5, ny + 18)} {line(cx + s.neck_hw + 2, ny)} Z"
            ),
            grad=lin_grad(cx, ny, cx + hh, hem_y, coat_hi, coat_mid, coat_lo),
            stroke=INK_LIGHT, sw=2.3, shadow=soft_shadow(0, 3, 4.5, 0.16),
            bone_id="torso",
        ),
        # Tailored notched lapels!
        Prim(
            d=f"{move(cx - s.neck_hw - 3, ny + 1)} {line(cx - 19, ny + 26)} {line(cx - 7, ny + 34)} {line(cx - 5.5, ny + 14)} Z",
            fill="#E3CA9E", stroke=INK_LIGHT, sw=1.8, bone_id="torso",
        ),
        Prim(
            d=f"{move(cx + s.neck_hw + 3, ny + 1)} {line(cx + 19, ny + 26)} {line(cx + 7, ny + 34)} {line(cx + 5.5, ny + 14)} Z",
            fill="#D8BC8E", stroke=INK_LIGHT, sw=1.8, bone_id="torso",
        ),
        # Tied waist belt with off-center editorial knot & hanging tie ends!
        Prim(
            d=rounded_rect_d(cx - wh - 3.5, s.waist_y - 4.0, (wh + 3.5) * 2, 9.0, 4.0),
            fill="#B59164", stroke=INK_LIGHT, sw=1.9, bone_id="torso",
        ),
        Prim(
            d=f"{move(cx - 10, s.waist_y + 3)} {quad(cx - 15, s.waist_y + 15, cx - 12, s.waist_y + 23)} {move(cx - 5, s.waist_y + 3)} {quad(cx - 2, s.waist_y + 14, cx - 4, s.waist_y + 20)}",
            stroke="#A17C52", sw=4.6, bone_id="torso",
        ),
        Prim(
            d=f"{move(cx - 10, s.waist_y + 3)} {quad(cx - 15, s.waist_y + 15, cx - 12, s.waist_y + 23)} {move(cx - 5, s.waist_y + 3)} {quad(cx - 2, s.waist_y + 14, cx - 4, s.waist_y + 20)}",
            stroke=INK_LIGHT, sw=1.4, opacity=0.72, bone_id="torso",
        ),
        Prim(d=rounded_rect_d(cx - 13, s.waist_y - 5.2, 11.5, 11.0, 4.0), fill="#C9A87C", stroke=INK_LIGHT, sw=1.8, bone_id="torso"),
        # Horn buttons
        Prim(d=ellipse_d(cx - 11.5, s.waist_y - 16.0, 2.8, 2.8), fill="#5B3F33", bone_id="torso"),
        Prim(d=ellipse_d(cx + 11.5, s.waist_y - 16.0, 2.8, 2.8), fill="#5B3F33", bone_id="torso"),
        Prim(d=ellipse_d(cx - 11.5, s.waist_y + 15.0, 2.8, 2.8), fill="#5B3F33", bone_id="torso"),
        Prim(d=ellipse_d(cx + 11.5, s.waist_y + 15.0, 2.8, 2.8), fill="#5B3F33", bone_id="torso"),
    ]
    if not s.is_bird:
        for side, bid in ((-1, "arm_l"), (1, "arm_r")):
            sx = cx + side * (s.shoulder_hw - 4.5)
            sy = s.shoulder_y + 4.0
            ex = sx + side * (s.arm_dx_end * 0.82)
            ey = sy + s.arm_len * 0.80
            prims.append(Prim(
                d=tapered_limb_d(sx, sy, ex, ey, s.arm_w_top + 2.6, s.arm_w_end + 2.0, bend_x=side * s.arm_bend_x * 0.8, bend_y=3.0, cap_end=False),
                grad=lin_grad(sx, sy, ex, ey, coat_hi, coat_lo),
                stroke=INK_LIGHT, sw=2.2, bone_id=bid,
            ))
            prims.append(Prim(
                d=ellipse_d(ex, ey, s.arm_w_end + 2.2, 3.6),
                fill="#B08C60", stroke=INK_LIGHT, sw=1.6, bone_id=bid,
            ))
    return SpeciesFit(paths=prims)


def _fit_jeans(s: SpeciesSpec) -> SpeciesFit:
    if s.species_id in ("emperor_penguin", "tree_frog"):
        return SpeciesFit(hidden=True)
    cx = 128.0
    hip_w = s.hip_hw - 1.5
    waist_y = s.waist_y + 4.0
    prims: list[Prim] = [
        # Pelvis / waist block (`hips` bone)
        Prim(
            d=rounded_rect_d(cx - hip_w, waist_y, hip_w * 2, max(18.0, s.crotch_y - waist_y + 6.0), 8.0),
            grad=lin_grad(cx - hip_w, waist_y, cx + hip_w, s.crotch_y + 6, "#5C7594", "#445B78"),
            stroke=INK_LIGHT, sw=2.2, bone_id="hips",
        ),
        # Center fly seam + curved pocket stitching + brass rivet!
        Prim(d=f"{move(cx, waist_y + 2)} {line(cx, s.crotch_y + 3)}", stroke=INK_LIGHT, sw=1.4, opacity=0.58, bone_id="hips"),
        Prim(d=f"{move(cx - hip_w + 2, waist_y + 10)} {quad(cx - hip_w + 13, waist_y + 14, cx - hip_w + 14, waist_y + 2)}", stroke="#C9B27D", sw=1.3, opacity=0.72, bone_id="hips"),
        Prim(d=f"{move(cx + hip_w - 2, waist_y + 10)} {quad(cx + hip_w - 13, waist_y + 14, cx + hip_w - 14, waist_y + 2)}", stroke="#C9B27D", sw=1.3, opacity=0.72, bone_id="hips"),
    ]
    # Two independently swinging denim legs (`leg_l` / `leg_r` bones) with rolled cream cuffs!
    for side, bid in ((-1, "leg_l"), (1, "leg_r")):
        lx = cx + side * s.leg_dx
        ly = s.leg_top_y - 2.0
        ex = lx + side * 1.5
        ey = s.ankle_y - 3.0
        prims.append(Prim(
            d=tapered_limb_d(lx, ly, ex, ey, s.leg_w_top + 2.0, s.leg_w_end + 1.8, bend_x=side * 1.4, cap_end=False),
            grad=lin_grad(lx - s.leg_w_top, ly, lx + s.leg_w_top, ey, "#6580A0", "#4A627F", "#3A4E66"),
            stroke=INK_LIGHT, sw=2.2, bone_id=bid,
        ))
        # Subtle denim thigh highlight
        prims.append(Prim(
            d=f"{move(lx - 2.5, ly + 8)} {line(ex - 2.0, ey - 10)}",
            stroke="#94AFC9", sw=2.4, opacity=0.35, bone_id=bid,
        ))
        # Rolled warm-cream denim cuff!
        cuff_w = s.leg_w_end + 3.0
        prims.append(Prim(
            d=rounded_rect_d(ex - cuff_w, ey - 4.5, cuff_w * 2, 8.0, 3.0),
            fill="#C9D3DC", stroke=INK_LIGHT, sw=1.9, bone_id=bid,
        ))
    return SpeciesFit(paths=prims)


def _fit_sneakers(s: SpeciesSpec) -> SpeciesFit:
    if s.species_id in ("emperor_penguin", "tree_frog"):
        return SpeciesFit(hidden=True)
    # True FRONT-VIEW sneakers matching the front-facing head, torso, and stance!
    prims: list[Prim] = []
    prims.extend(draw_shoe_front(
        cx=128.0 - s.leg_dx - 1.5,
        sole_y=318.0,
        rx=s.foot_rx * 0.88,
        h=13.5,
        upper_role="accent_primary",
        bone_id="foot_l",
        tilt_deg=0.0,
    ))
    prims.extend(draw_shoe_front(
        cx=128.0 + s.leg_dx + 1.5,
        sole_y=318.0,
        rx=s.foot_rx * 0.88,
        h=13.5,
        upper_role="accent_primary",
        bone_id="foot_r",
        tilt_deg=0.0,
    ))
    return SpeciesFit(paths=prims)


def _fit_coffee_cup(s: SpeciesSpec) -> SpeciesFit:
    # Anchored snugly inside the curling right paw (`arm_r` bone, drawn just behind paw fingers or right on hand)!
    hx = 128.0 + (s.shoulder_hw - 5.0) + s.arm_dx_end + 3.0
    hy = s.shoulder_y + 4.0 + s.arm_len + 1.0
    return SpeciesFit(
        bone_id="arm_r",
        paths=[
            # Steam curls
            Prim(
                d=f"{move(hx - 4, hy - 20)} {cubic(hx - 7, hy - 26, hx - 1, hy - 30, hx - 4, hy - 36)} {move(hx + 3, hy - 22)} {cubic(hx, hy - 28, hx + 6, hy - 32, hx + 3, hy - 38)}",
                stroke=CREAM_HI, sw=2.1, opacity=0.80,
            ),
            # Ceramic mug handle
            Prim(
                d=f"{move(hx + 9, hy - 9)} {cubic(hx + 16, hy - 9, hx + 16, hy + 1, hx + 9, hy + 1)}",
                stroke=INK_LIGHT, sw=2.4,
            ),
            # Warm cream mug body
            Prim(
                d=f"{move(hx - 10, hy - 14)} {line(hx + 10, hy - 14)} {line(hx + 8, hy + 5)} {quad(hx, hy + 7.5, hx - 8, hy + 5)} Z",
                grad=lin_grad(hx - 10, hy - 14, hx + 10, hy + 6, "#FFFBF4", "#EFE4D3"),
                stroke=INK_LIGHT, sw=2.1, shadow=soft_shadow(0, 2.5, 4, 0.16),
            ),
            # Matcha / sage kraft sleeve!
            Prim(
                d=f"{move(hx - 9.4, hy - 8)} {line(hx + 9.4, hy - 8)} {line(hx + 8.6, hy + 0.5)} {line(hx - 8.6, hy + 0.5)} Z",
                fill="#7D9B76", stroke=INK_LIGHT, sw=1.5,
            ),
            # Coffee surface ellipse
            Prim(
                d=ellipse_d(hx, hy - 14, 10.0, 3.0),
                fill="#6C4A38", stroke=INK_LIGHT, sw=1.6,
            ),
            # Cute curled thumb/paw tip wrapping the front edge of the cup!
            Prim(
                d=ellipse_d(hx - 8.2, hy - 3.5, 4.8, 3.8),
                fill=s.eff_paw, stroke=INK_LIGHT, sw=1.7,
            ),
        ],
    )


def _fit_open_book(s: SpeciesSpec) -> SpeciesFit:
    cx = 128.0
    cy = s.chest_y + 9.0
    return SpeciesFit(
        bone_id="torso",
        paths=[
            # Cover wings
            Prim(
                d=f"{move(cx, cy - 11)} {quad(cx - 18, cy - 16, cx - 30, cy - 9)} {line(cx - 32, cy + 16)} {quad(cx - 18, cy + 10, cx, cy + 15)} {quad(cx + 18, cy + 10, cx + 32, cy + 16)} {line(cx + 30, cy - 9)} {quad(cx + 18, cy - 16, cx, cy - 11)} Z",
                grad=lin_grad(cx - 30, cy - 12, cx + 30, cy + 16, "#7A4F5F", "#563242"),
                stroke=INK_LIGHT, sw=2.2, shadow=soft_shadow(0, 3, 4.5, 0.18),
            ),
            # Warm parchment open pages
            Prim(
                d=f"{move(cx, cy - 12)} {quad(cx - 14, cy - 17, cx - 26, cy - 11)} {line(cx - 27, cy + 12)} {quad(cx - 14, cy + 7, cx, cy + 12)} {quad(cx + 14, cy + 7, cx + 27, cy + 12)} {line(cx + 26, cy - 11)} {quad(cx + 14, cy - 17, cx, cy - 12)} Z",
                fill="#FFF8EB", stroke=INK_LIGHT, sw=1.8,
            ),
            # Spine crease + subtle printed line ticks
            Prim(d=f"{move(cx, cy - 12)} {line(cx, cy + 12)}", stroke=INK_LIGHT, sw=1.6),
            Prim(d=f"{move(cx - 20, cy - 5)} {line(cx - 6, cy - 6)} {move(cx - 20, cy + 1)} {line(cx - 6, cy)} {move(cx + 6, cy - 6)} {line(cx + 20, cy - 5)} {move(cx + 6, cy)} {line(cx + 20, cy + 1)}", stroke="#9C847C", sw=1.3, opacity=0.65),
        ],
    )


def build_all_wardrobe_parts() -> list[PartDef]:
    specs = [
        ("beanie_knit", "Knit Cuffed Beanie", "headwear", "headwear", (128, 72), _fit_beanie, ["crop_top_hair"]),
        ("beret_guava", "Guava Wool Beret", "headwear", "headwear", (128, 72), _fit_beret, ["crop_top_hair"]),
        ("glasses_round", "Round Brass Glasses", "glasses", "glasses", (128, 114), _fit_glasses, []),
        ("scarf_knit", "Ribbed Knit Scarf", "scarf", "scarf", (128, 158), _fit_scarf, []),
        ("hoodie_cozy", "Cozy Raglan Hoodie", "outfit_base", "torso", (128, 198), _fit_hoodie, []),
        ("trench_editorial", "Tailored Trench Coat", "outfit_outer", "torso", (128, 206), _fit_trench, []),
        ("jeans_cuffed", "Cuffed Editorial Jeans", "bottoms", "hips", (128, 240), _fit_jeans, []),
        ("sneakers_canvas", "Canvas Sneakers", "shoes", "foot_l", (128, 310), _fit_sneakers, []),
        ("coffee_cup", "Matcha Latte Cup", "prop_hand", "arm_r", (176, 224), _fit_coffee_cup, []),
        ("open_book", "Hardcover Book", "prop_hand", "torso", (128, 210), _fit_open_book, []),
    ]
    parts: list[PartDef] = []
    overrides = {**build_wave5_overrides(), **build_wave5b_overrides()}
    for pid, name, slot, bone, anchor, fitter, masks in specs:
        if pid in overrides:
            parts.append(overrides[pid])
            continue
        fits = {s.species_id: fitter(s) for s in SPECIES_LIST}
        default_paths = fits["red_fox"].paths or []
        parts.append(PartDef(
            part_id=pid,
            name=name,
            slot=slot,
            bone_id=bone,
            anchor=anchor,
            paths=default_paths,
            clip_mask_ids=masks,
            species_fits=fits,
        ))
    return parts
