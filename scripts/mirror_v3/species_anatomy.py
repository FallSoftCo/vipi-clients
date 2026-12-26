"""Full-body bespoke sculpted anatomy builder for all 18 Mirror v3 Species Classes."""

from __future__ import annotations

import math

from .geometry import (
    cubic,
    ellipse_d,
    f,
    line,
    move,
    quad,
    smooth_closed_d,
    sym_closed_head,
    tapered_limb_d,
    tilted_ellipse_d,
)
from .schema import (
    CREAM_HI,
    INK_LIGHT,
    PartDef,
    Prim,
    lin_grad,
    rad_grad,
    soft_shadow,
)
from .species_registry import SpeciesSpec


def _rot_pt(px: float, py: float, cx: float, cy: float, deg: float) -> tuple[float, float]:
    rad = math.radians(deg)
    ca, sa = math.cos(rad), math.sin(rad)
    dx, dy = px - cx, py - cy
    return cx + dx * ca - dy * sa, cy + dx * sa + dy * ca


def _build_ground_shadow(s: SpeciesSpec) -> PartDef:
    rx = max(36.0, s.leg_dx + s.foot_rx + 12.0)
    return PartDef(
        part_id=f"shadow_{s.species_id}",
        name=f"{s.display_name} Shadow",
        slot="shadow_ground",
        bone_id="root",
        anchor=(128.0, 318.0),
        paths=[
            Prim(
                d=ellipse_d(128.0, 318.5, rx, 9.5),
                grad=rad_grad(
                    128.0, 318.5, rx,
                    (0.0, "#352233", 0.22),
                    (0.62, "#352233", 0.10),
                    (1.0, "#352233", 0.0),
                ),
            ),
            Prim(
                d=ellipse_d(128.0 - s.leg_dx - 2.0, 317.8, s.foot_rx * 0.92, 4.2),
                fill="#352233", opacity=0.14,
            ),
            Prim(
                d=ellipse_d(128.0 + s.leg_dx + 2.0, 317.8, s.foot_rx * 0.92, 4.2),
                fill="#352233", opacity=0.14,
            ),
        ],
    )


def _build_bg(s: SpeciesSpec) -> PartDef:
    return PartDef(
        part_id=f"bg_{s.species_id}",
        name=f"{s.display_name} Backdrop",
        slot="bg_shape",
        bone_id="root",
        anchor=(128.0, 128.0),
        paths=[
            Prim(
                d=ellipse_d(128.0, 128.0, 118.0, 118.0),
                grad=rad_grad(
                    102.0, 90.0, 165.0,
                    (0.0, f"{s.bg_hex}:+0.35", 1.0),
                    (0.65, s.bg_hex, 1.0),
                    (1.0, f"{s.bg_hex}:-0.10", 1.0),
                ),
            ),
        ],
    )


def _build_head(s: SpeciesSpec) -> list[PartDef]:
    prims: list[Prim] = []
    # Hedgehog iconic two-tier scalloped pine-cone quill crest (NOT hair/bob!)
    if s.species_id == "hedgehog":
        outer_pts: list[tuple[float, float]] = []
        n_spikes = 13
        for i in range(n_spikes):
            ang = math.radians(-198 + i * (216.0 / (n_spikes - 1)))
            r_tip = 61.5 if 2 <= i <= 10 else 55.0
            outer_pts.append((128.0 + math.cos(ang) * r_tip, 117.0 + math.sin(ang) * r_tip))
            if i < n_spikes - 1:
                ang_m = math.radians(-198 + (i + 0.5) * (216.0 / (n_spikes - 1)))
                outer_pts.append((128.0 + math.cos(ang_m) * 48.0, 117.0 + math.sin(ang_m) * 48.0))
        d_outer = smooth_closed_d(outer_pts + [(128.0, 152.0)], tension=0.14)
        prims.append(Prim(
            d=d_outer,
            grad=lin_grad(68, 56, 188, 152, "#926B54", "#694A39", "#4C3328"),
            stroke=INK_LIGHT, sw=2.3,
            shadow=soft_shadow(0, 3, 5, 0.16),
        ))
        # Cream-tipped warm quill bands for unmistakable storybook hedgehog charm!
        for i in range(1, n_spikes - 1):
            ang = math.radians(-198 + i * (216.0 / (n_spikes - 1)))
            r_tip = 60.0 if 2 <= i <= 10 else 54.0
            x1, y1 = 128 + math.cos(ang) * (r_tip - 9.5), 117 + math.sin(ang) * (r_tip - 9.5)
            x2, y2 = 128 + math.cos(ang) * (r_tip - 1.5), 117 + math.sin(ang) * (r_tip - 1.5)
            prims.append(Prim(d=f"{move(x1, y1)} {line(x2, y2)}", stroke="#E5CDB4", sw=2.4, opacity=0.72))

    # Tree frog eye bumps merged smoothly above cranium!
    if s.species_id == "tree_frog":
        for side in (-1, 1):
            bx = 128.0 + side * s.eye_dx
            by = s.eye_y
            prims.append(Prim(
                d=ellipse_d(bx, by + 2.0, 15.0, 15.0),
                grad=lin_grad(bx - 12, by - 12, bx + 12, by + 16, "fur_primary:+0.22", "fur_primary", "fur_primary:-0.12"),
                stroke=INK_LIGHT, sw=2.3,
            ))

    head_d = sym_closed_head(
        cx=128.0,
        top_y=s.head_top_y,
        rx_top=s.head_rx_top,
        y_upper=s.head_y_upper,
        rx_cheek=s.head_rx_cheek,
        y_cheek=s.head_y_cheek,
        rx_jaw=s.head_rx_jaw,
        y_jaw=s.head_y_jaw,
        chin_y=s.chin_y,
        cheek_tuft=s.cheek_tuft,
        crown_flat=s.crown_flat,
    )
    prims.append(Prim(
        d=head_d,
        grad=lin_grad(
            128.0 - s.head_rx_cheek * 0.72, s.head_top_y,
            128.0 + s.head_rx_cheek * 0.75, s.chin_y,
            "fur_primary:+0.24", "fur_primary", "fur_primary:-0.16",
        ),
        stroke=INK_LIGHT, sw=2.4,
        shadow=soft_shadow(0.0, 4.0, 5.5, 0.16),
    ))
    # Subtle soft crown sunlight sheen (upper-left lighting!)
    prims.append(Prim(
        d=f"{move(128.0 - s.head_rx_top * 0.56, s.head_top_y + 10.0)} {quad(128.0 - 4.0, s.head_top_y + 2.0, 128.0 + s.head_rx_top * 0.34, s.head_top_y + 7.5)}",
        stroke="fur_primary:+0.48" if s.species_id != "raven" else "#7E78A3",
        sw=2.2, opacity=0.52,
    ))
    # Tiny charming crown tuft for Fox, Bear, Shiba, Corgi, Cat, Rabbit, Red Panda
    if s.species_id in ("red_fox", "grizzly_bear", "shiba_inu", "cottontail_rabbit", "red_panda", "tuxedo_cat"):
        ty = s.head_top_y + 1.5
        prims.append(Prim(
            d=f"{move(120, ty + 2)} {quad(124, ty - 7.5, 129, ty + 0.5)} {quad(134, ty - 6.0, 138, ty + 2)}",
            fill="fur_primary:+0.08", stroke=INK_LIGHT, sw=1.9,
        ))
    # Chin underside occlusion shadow
    prims.append(Prim(
        d=f"{move(128.0 - s.head_rx_jaw * 0.65, s.chin_y - 5.5)} {quad(128.0, s.chin_y + 1.0, 128.0 + s.head_rx_jaw * 0.65, s.chin_y - 5.5)}",
        stroke="fur_primary:-0.26", sw=2.6, opacity=0.35,
    ))
    # Cute yuzu citrus orange lives directly on head_capybara (z=60) so bare keeps it & beret (z=62/150) cleanly covers it!
    if s.species_id == "capybara" and s.extras.get("yuzu_hat"):
        cx = 128.0
        prims.extend([
            Prim(d=ellipse_d(cx + 2, s.head_top_y + 7.2, 10.5, 2.8), fill="#3E241C", opacity=0.22),
            Prim(
                d=ellipse_d(cx + 2, s.head_top_y - 1.0, 12.0, 9.5),
                grad=rad_grad(cx - 2, s.head_top_y - 4.0, 13.0, (0.0, "#FFE584", 1.0), (0.65, "#F2A93B", 1.0), (1.0, "#CE7622", 1.0)),
            ),
            Prim(d=ellipse_d(cx - 2.5, s.head_top_y - 4.5, 3.4, 2.0), fill="#FFF6D6", opacity=0.72),
            Prim(
                d=f"{move(cx + 2, s.head_top_y - 9.5)} {cubic(cx + 8, s.head_top_y - 15.5, cx + 15, s.head_top_y - 13.0, cx + 11, s.head_top_y - 8.0)} Z",
                fill="#5E8E52",
            ),
        ])
    return [PartDef(f"head_{s.species_id}", f"{s.display_name} Head", "head", "head", (128.0, 126.0), prims)]


def _single_ear(s: SpeciesSpec, side: int) -> list[Prim]:
    bx = 128.0 + side * s.ear_base_x
    by = s.ear_base_y
    w, h = s.ear_w, s.ear_h
    tilt = side * s.ear_tilt_deg

    def rp(dx: float, dy: float) -> tuple[float, float]:
        return _rot_pt(bx + side * dx, by + dy, bx, by, tilt)

    st = s.ear_style
    if st == "none":
        return []

    if st == "raven_crest":
        if side < 0:
            return []
        return [
            Prim(
                d=f"{move(116, 68)} {quad(110, 50, 124, 58)} {quad(126, 46, 134, 60)} {quad(141, 52, 139, 68)}",
                grad=lin_grad(114, 48, 138, 68, "#4E486B", "#2C273B"),
                stroke=INK_LIGHT, sw=2.1,
            ),
        ]

    if st in ("fox_tall", "cat_pointed", "shiba_tri", "corgi_wide", "fennec_giant"):
        p_in = rp(-w * 0.50, 6.0)
        p_tip = rp(w * 0.08, -h)
        p_out = rp(w * 0.58, 8.0)
        c1 = rp(-w * 0.56, -h * 0.52)
        c2 = rp(-w * 0.14, -h * 0.96)
        c3 = rp(w * 0.34, -h * 0.88)
        c4 = rp(w * 0.68, -h * 0.38)
        outer_d = f"{move(*p_in)} {cubic(*c1, *c2, *p_tip)} {cubic(*c3, *c4, *p_out)} {quad(*rp(0, 10), *p_in)} Z"

        out: list[Prim] = [
            Prim(
                d=outer_d,
                grad=lin_grad(bx - w, by - h, bx + w, by + 6, "fur_primary:+0.20", "fur_primary", "fur_primary:-0.16"),
                stroke=INK_LIGHT, sw=2.3,
            )
        ]
        # Dark velvet ear tips for Red Fox & Shiba Inu!
        if s.species_id in ("red_fox", "shiba_inu"):
            t1 = rp(-w * 0.24, -h * 0.52)
            t2 = rp(w * 0.34, -h * 0.44)
            tip_d = f"{move(*t1)} {quad(*rp(-w * 0.08, -h * 0.88), *p_tip)} {quad(*rp(w * 0.26, -h * 0.78), *t2)} {quad(*rp(0.05 * w, -h * 0.56), *t1)} Z"
            out.append(Prim(d=tip_d, fill="#3D2630", stroke=INK_LIGHT, sw=1.4, opacity=0.92))

        # Inner ear shell
        ip_in = rp(-w * 0.26, 2.0)
        ip_tip = rp(w * 0.04, -h * 0.68)
        ip_out = rp(w * 0.34, 4.0)
        inner_d = f"{move(*ip_in)} {cubic(*rp(-w * 0.32, -h * 0.36), *rp(-w * 0.12, -h * 0.64), *ip_tip)} {cubic(*rp(w * 0.22, -h * 0.58), *rp(w * 0.40, -h * 0.26), *ip_out)} {quad(*rp(0, 4), *ip_in)} Z"
        out.append(Prim(
            d=inner_d,
            grad=lin_grad(bx, by - h * 0.6, bx, by + 4, "inner_ear:+0.25", "inner_ear", "inner_ear:-0.14"),
        ))
        # Cute ear fluff tuft strokes at base!
        f1 = rp(-w * 0.18, 2.0)
        f2 = rp(w * 0.02, -h * 0.18)
        f3 = rp(w * 0.14, 1.0)
        f4 = rp(w * 0.26, -h * 0.12)
        out.append(Prim(d=f"{move(*f1)} {quad(*rp(-w * 0.14, -h * 0.16), *f2)} {move(*f3)} {quad(*rp(w * 0.16, -h * 0.14), *f4)}", stroke=CREAM_HI, sw=2.1, opacity=0.88))
        if st == "fennec_giant":
            # Extra lush desert fox ear-fuzz waves inside bottom third!
            w1, w2 = rp(-w * 0.28, -h * 0.18), rp(w * 0.12, -h * 0.34)
            out.append(Prim(d=f"{move(*w1)} {quad(*rp(-w * 0.06, -h * 0.26), *w2)}", stroke=CREAM_HI, sw=2.6, opacity=0.78))
        return out

    if st == "rabbit_tall":
        p_in = rp(-w * 0.48, 8.0)
        p_tip = rp(w * 0.08, -h)
        p_out = rp(w * 0.52, 8.0)
        outer_d = (
            f"{move(*p_in)} "
            f"{cubic(*rp(-w * 0.72, -h * 0.45), *rp(-w * 0.52, -h * 1.04), *p_tip)} "
            f"{cubic(*rp(w * 0.68, -h * 1.02), *rp(w * 0.78, -h * 0.42), *p_out)} "
            f"{quad(*rp(0, 11), *p_in)} Z"
        )
        inner_d = (
            f"{move(*rp(-w * 0.20, 2))} "
            f"{cubic(*rp(-w * 0.38, -h * 0.38), *rp(-w * 0.28, -h * 0.80), *rp(w * 0.05, -h * 0.80))} "
            f"{cubic(*rp(w * 0.38, -h * 0.78), *rp(w * 0.42, -h * 0.34), *rp(w * 0.24, 2))} Z"
        )
        return [
            Prim(d=outer_d, grad=lin_grad(bx - w, by - h, bx + w, by + 6, "fur_primary:+0.22", "fur_primary", "fur_primary:-0.12"), stroke=INK_LIGHT, sw=2.3),
            Prim(d=inner_d, grad=lin_grad(bx, by - h * 0.8, bx, by + 2, "inner_ear:+0.26", "inner_ear", "inner_ear:-0.10")),
        ]

    if st == "owl_tufts":
        # Feathered sweeping ear tufts!
        p1 = rp(-w * 0.4, 8)
        p_tip = rp(w * 0.45, -h)
        p2 = rp(w * 0.55, 8)
        return [
            Prim(
                d=f"{move(*p1)} {cubic(*rp(-w * 0.2, -h * 0.65), *rp(w * 0.1, -h * 0.98), *p_tip)} {quad(*rp(w * 0.7, -h * 0.2), *p2)} Z",
                grad=lin_grad(bx - w, by - h, bx + w, by + 6, "fur_primary:+0.18", "fur_primary", "fur_primary:-0.20"),
                stroke=INK_LIGHT, sw=2.2,
            ),
        ]

    if st in ("bear_round", "panda_round", "koala_fuzzy", "tiny_round"):
        rx = w * 0.60
        ry = h * 0.60
        cx_e, cy_e = rp(0.0, -h * 0.28)
        out = []
        if st == "panda_round":
            # Crisp white fuzzy ear rim for Red Panda & Tanuki!
            out.append(Prim(
                d=tilted_ellipse_d(cx_e, cy_e, rx + 2.4, ry + 2.2, tilt),
                fill="#FFF6EA", stroke=INK_LIGHT, sw=2.3,
            ))
            out.append(Prim(
                d=tilted_ellipse_d(cx_e, cy_e + 1.5, rx * 0.76, ry * 0.74, tilt),
                fill="inner_ear", opacity=0.90,
            ))
        else:
            out.append(Prim(
                d=tilted_ellipse_d(cx_e, cy_e, rx, ry, tilt),
                grad=lin_grad(cx_e - rx, cy_e - ry, cx_e + rx, cy_e + ry, "fur_primary:+0.20", "fur_primary", "fur_primary:-0.16"),
                stroke=INK_LIGHT, sw=2.3,
            ))
            out.append(Prim(
                d=tilted_ellipse_d(cx_e, cy_e + 1.2, rx * 0.56, ry * 0.56, tilt),
                grad=lin_grad(cx_e, cy_e - ry * 0.5, cx_e, cy_e + ry * 0.5, "inner_ear:+0.22", "inner_ear", "inner_ear:-0.12"),
            ))
            if st == "koala_fuzzy":
                # Signature fluffy white inner ear fringe!
                out.append(Prim(
                    d=f"{move(*rp(-w * 0.35, -h * 0.05))} {quad(*rp(-w * 0.52, -h * 0.35), *rp(-w * 0.22, -h * 0.52))} {quad(*rp(-w * 0.12, -h * 0.32), *rp(-w * 0.25, -h * 0.12))}",
                    fill=CREAM_HI, opacity=0.82,
                ))
        return out

    return []


def _build_ears(s: SpeciesSpec) -> list[PartDef]:
    if s.ear_style == "none":
        return []
    l_prims = _single_ear(s, -1)
    r_prims = _single_ear(s, 1)
    parts: list[PartDef] = []
    # Tuck ears slightly behind head (`ears_back`, z=65 -> wait, head is 60, let's set base_z=59 for ears behind head OR 75 for front!)
    # Fox/Cat/Rabbit/Bear/Koala/Panda ears look MUCH cleaner slightly tucked behind the head silhouette!
    ez = 63 if s.species_id in ("red_fox", "capybara", "tuxedo_cat", "cottontail_rabbit", "grizzly_bear", "sea_otter", "corgi", "red_panda", "shiba_inu", "hedgehog", "tanuki", "koala", "snow_leopard", "fennec_fox", "tree_frog") else (59 if s.ear_style != "owl_tufts" else 75)
    if l_prims:
        parts.append(PartDef(f"ear_l_{s.species_id}", f"{s.display_name} Left Ear", "ears_back", "ear_l", (128 - s.ear_base_x, s.ear_base_y), l_prims, base_z=ez))
    if r_prims:
        parts.append(PartDef(f"ear_r_{s.species_id}", f"{s.display_name} Right Ear", "ears_front", "ear_r", (128 + s.ear_base_x, s.ear_base_y), r_prims, base_z=ez))
    return parts


def _build_markings(s: SpeciesSpec) -> list[PartDef]:
    prims: list[Prim] = []
    sid = s.species_id
    cx = 128.0
    ey = s.eye_y

    if sid in ("red_fox", "shiba_inu", "corgi", "fennec_fox"):
        # Plush cream cheek & muzzle fur mask with subtle scalloped edge
        prims.append(Prim(
            d=(
                f"{move(cx, s.nose_y - 11)} "
                f"{cubic(cx + 12, s.nose_y - 9, cx + 24, s.eye_y + 16, cx + s.head_rx_cheek - 2, s.head_y_cheek + 2)} "
                f"{cubic(cx + s.head_rx_cheek - 4, s.head_y_jaw + 2, cx + 24, s.chin_y - 1, cx, s.chin_y - 1.5)} "
                f"{cubic(cx - 24, s.chin_y - 1, cx - s.head_rx_cheek + 4, s.head_y_jaw + 2, cx - s.head_rx_cheek + 2, s.head_y_cheek + 2)} "
                f"{cubic(cx - 24, s.eye_y + 16, cx - 12, s.nose_y - 9, cx, s.nose_y - 11)} Z"
            ),
            grad=lin_grad(cx - 32, ey + 10, cx + 32, s.chin_y, "fur_secondary:+0.14", "fur_secondary", "fur_secondary:-0.06"),
            opacity=0.96,
        ))
        if sid == "red_fox":
            # Subtle sunlit russet cheek-ruff wedges + warm under-chin ambient occlusion!
            for side in (-1, 1):
                prims.append(Prim(
                    d=f"{move(cx + side * 34, s.head_y_cheek - 14)} {quad(cx + side * 52, s.head_y_cheek - 2, cx + side * 42, s.head_y_cheek + 6)} {quad(cx + side * 50, s.head_y_cheek + 12, cx + side * 32, s.head_y_jaw)} Z",
                    fill="fur_primary:+0.10", opacity=0.92,
                ))
            prims.append(Prim(d=ellipse_d(cx, s.chin_y - 3.5, 22.0, 4.2), fill="#7A3A28", opacity=0.14))
        elif sid == "corgi":
            # Cute narrow white blaze between eyes!
            prims.append(Prim(
                d=f"{move(cx, s.head_top_y + 14)} {cubic(cx + 8, ey - 8, cx + 10, ey + 14, cx, s.nose_y + 2)} {cubic(cx - 10, ey + 14, cx - 8, ey - 8, cx, s.head_top_y + 14)} Z",
                fill=s.fur_secondary, opacity=0.92,
            ))

    elif sid == "barn_owl":
        # Iconic luminous heart-shaped Barn Owl facial disc with warm scalloped cinnamon rim!
        disc_d = (
            f"{move(cx, s.nose_y - 26)} "
            f"{cubic(cx + 18, s.head_top_y + 10, cx + 42, ey - 10, cx + 39, ey + 14)} "
            f"{cubic(cx + 36, s.head_y_jaw + 2, cx + 16, s.chin_y - 5, cx, s.chin_y - 3)} "
            f"{cubic(cx - 16, s.chin_y - 5, cx - 36, s.head_y_jaw + 2, cx - 39, ey + 14)} "
            f"{cubic(cx - 42, ey - 10, cx - 18, s.head_top_y + 10, cx, s.nose_y - 26)} Z"
        )
        prims.append(Prim(
            d=disc_d,
            grad=rad_grad(cx, ey + 4, 42, (0.0, "#FFFBF3", 1.0), (0.78, "#F8ECE0", 1.0), (1.0, "#DFC1A3", 1.0)),
            stroke="#946542", sw=2.6,
        ))
        # Delicate tawny forehead speckles
        for ox, oy in ((-24, 80), (-14, 75), (14, 75), (24, 80), (-30, 88), (30, 88)):
            prims.append(Prim(d=ellipse_d(cx + ox, oy, 2.0, 2.8), fill="#7A5236", opacity=0.45))

    elif sid == "tuxedo_cat":
        # Crisp symmetrical tuxedo white snout/chin blaze + tiny nose-bridge diamond + sunlit crown sheen!
        prims.append(Prim(
            d=(
                f"{move(cx, ey - 5)} "
                f"{cubic(cx + 8, ey + 9, cx + 23, ey + 13, cx + 25, s.head_y_jaw - 2)} "
                f"{cubic(cx + 22, s.chin_y - 1, cx + 10, s.chin_y - 1, cx, s.chin_y - 1)} "
                f"{cubic(cx - 10, s.chin_y - 1, cx - 22, s.chin_y - 1, cx - 25, s.head_y_jaw - 2)} "
                f"{cubic(cx - 23, ey + 13, cx - 8, ey + 9, cx, ey - 5)} Z"
            ),
            fill=s.fur_secondary,
        ))
        prims.append(Prim(d=ellipse_d(cx, s.chin_y - 3.0, 16.0, 3.4), fill="#9A94A0", opacity=0.14))

    elif sid == "red_panda":
        # Signature cream cheeks + warm chestnut teardrop eye masks!
        prims.append(Prim(
            d=(
                f"{move(cx, s.nose_y - 10)} "
                f"{cubic(cx + 24, s.nose_y - 8, cx + 44, ey + 8, cx + 42, s.head_y_jaw - 6)} "
                f"{cubic(cx + 32, s.chin_y - 2, cx + 14, s.chin_y - 1, cx, s.chin_y - 1)} "
                f"{cubic(cx - 14, s.chin_y - 1, cx - 32, s.chin_y - 2, cx - 42, s.head_y_jaw - 6)} "
                f"{cubic(cx - 44, ey + 8, cx - 24, s.nose_y - 8, cx, s.nose_y - 10)} Z"
            ),
            fill=s.fur_secondary,
        ))
        for side in (-1, 1):
            prims.append(Prim(
                d=tilted_ellipse_d(cx + side * 20.5, ey + 13.0, 7.5, 11.5, side * -12),
                fill="#7D3324", opacity=0.88,
            ))

    elif sid == "tanuki":
        # Soft cream muzzle & cheek framing + iconic dark espresso bandit mask!
        prims.append(Prim(
            d=ellipse_d(cx, s.nose_y + 7.0, 29.0, 18.0),
            fill=s.fur_secondary, opacity=0.92,
        ))
        for side in (-1, 1):
            prims.append(Prim(
                d=tilted_ellipse_d(cx + side * 20.5, ey + 1.5, 15.0, 11.8, side * 10),
                fill="#44302A", opacity=0.92,
            ))

    elif sid == "sea_otter":
        # Warm velvet cream mask surrounding eyes and muzzle
        prims.append(Prim(
            d=ellipse_d(cx, ey + 10.0, 32.0, 26.0),
            grad=rad_grad(cx, ey + 6.0, 34.0, (0.0, "#F8ECE0", 1.0), (0.78, "#ECD8C3", 1.0), (1.0, "#D6BEA5", 0.0)),
        ))

    elif sid == "emperor_penguin":
        # White cheeks + warm golden-apricot emperor ear-neck glow!
        for side in (-1, 1):
            prims.append(Prim(
                d=tilted_ellipse_d(cx + side * 22.0, ey + 16.0, 13.0, 19.0, side * -14),
                grad=lin_grad(cx + side * 22, ey - 2, cx + side * 22, ey + 34, "#FFF9EE", "#F8CE6E", "#F0A34D"),
            ))
        prims.append(Prim(
            d=ellipse_d(cx, ey + 16.0, 22.0, 19.0),
            fill="#FFF9F0",
        ))

    elif sid == "snow_leopard":
        # Organic soft charcoal spots & partial horseshoe rosettes (no bubble-goggles!)
        spots = [
            (-26, 94, 4.0, 2.8, "#5A555E", 0.58),
            (26, 94, 4.0, 2.8, "#5A555E", 0.58),
            (-11, 82, 3.3, 2.3, "#6E6872", 0.48),
            (11, 83, 3.1, 2.2, "#6E6872", 0.48),
            (0, 88, 2.2, 2.0, "#5A555E", 0.42),
            (-36, 128, 3.6, 2.6, "#6E6872", 0.50),
            (36, 128, 3.6, 2.6, "#6E6872", 0.50),
        ]
        for ox, oy, rx, ry, col, op in spots:
            prims.append(Prim(d=tilted_ellipse_d(cx + ox, oy, rx, ry, ox * 0.6), fill=col, opacity=op))

    elif sid == "capybara":
        # Soft ambient occlusion crescent under the boxy snout pad! (Yuzu moved to head_capybara z=60!)
        prims.append(Prim(d=ellipse_d(cx, s.nose_y + 24.5, 20.0, 4.0), fill="#4E2B20", opacity=0.16))

    elif sid == "hedgehog":
        # Soft cream heart face patch
        prims.append(Prim(
            d=ellipse_d(cx, ey + 11.0, 30.0, 26.0),
            fill=s.fur_secondary, opacity=0.95,
        ))

    elif sid == "raven":
        # Iridescent cool slate-indigo crown sheen + soft face mask so eyes & beak POP clearly!
        prims.append(Prim(
            d=f"{move(cx - 28, s.head_top_y + 20)} {quad(cx - 10, s.head_top_y + 6, cx + 14, s.head_top_y + 12)}",
            stroke="#8B98C8", sw=3.0, opacity=0.68,
        ))
        prims.append(Prim(
            d=ellipse_d(cx, ey + 2.0, 31.0, 21.0),
            fill="#4B486B", opacity=0.58,
        ))
        prims.append(Prim(
            d=f"{move(cx - 32, ey + 22)} {quad(cx - 22, ey + 28, cx - 10, ey + 25)}",
            stroke="#6C82A8", sw=2.4, opacity=0.55,
        ))

    elif sid == "tree_frog":
        # Subtle glossy amphibian forehead highlight
        prims.append(Prim(
            d=tilted_ellipse_d(cx - 14.0, s.head_top_y + 14.0, 8.5, 3.8, -14),
            fill="#C7E6A8", opacity=0.52,
        ))

    if not prims:
        return []
    return [PartDef(f"markings_{sid}", f"{s.display_name} Markings", "markings", "head", (128, 118), prims)]


def _build_tail(s: SpeciesSpec) -> PartDef | None:
    sid = s.species_id
    hx = 128.0 - s.hip_hw * 0.65
    hy = s.hip_y - 8.0
    prims: list[Prim] = []

    if sid == "red_fox":
        d = f"{move(hx, hy)} {cubic(hx - 42, hy - 10, hx - 58, hy - 56, hx - 26, hy - 80)} {cubic(hx - 4, hy - 70, hx - 6, hy - 24, hx + 8, hy - 12)} Z"
        prims.append(Prim(d=d, grad=lin_grad(hx - 52, hy - 78, hx + 6, hy - 4, "fur_primary:+0.20", "fur_primary", "fur_primary:-0.22")))
        # Plush scalloped cream fox tail tip + subtle under-tail warmth shadow!
        tip_d = f"{move(hx - 42, hy - 48)} {cubic(hx - 45, hy - 64, hx - 36, hy - 75, hx - 26, hy - 80)} {cubic(hx - 14, hy - 72, hx - 10, hy - 56, hx - 17, hy - 44)} {quad(hx - 23, hy - 53, hx - 29, hy - 46)} {quad(hx - 35, hy - 54, hx - 42, hy - 48)} Z"
        prims.append(Prim(d=tip_d, grad=lin_grad(hx - 42, hy - 78, hx - 12, hy - 44, "#FFFBF4", s.fur_secondary, "#DFCEB8")))
        prims.append(Prim(d=f"{move(hx - 8, hy - 14)} {cubic(hx - 28, hy - 26, hx - 36, hy - 44, hx - 36, hy - 48)} {cubic(hx - 22, hy - 42, hx - 12, hy - 28, hx + 4, hy - 14)} Z", fill="#6E2E22", opacity=0.20))

    elif sid == "red_panda":
        d = f"{move(hx, hy + 4)} {cubic(hx - 46, hy + 6, hx - 56, hy - 38, hx - 36, hy - 68)} {cubic(hx - 16, hy - 74, hx - 6, hy - 46, hx + 6, hy - 12)} Z"
        prims.append(Prim(d=d, grad=lin_grad(hx - 52, hy - 68, hx + 4, hy + 4, "#D6663E", "#B84C2E", "#8A3621"), stroke=INK_LIGHT, sw=2.3))
        # Iconic warm ringed stripes!
        for ox, oy, w_s in ((-20, -18, 12), (-29, -34, 13), (-33, -50, 12)):
            prims.append(Prim(d=tilted_ellipse_d(hx + ox, hy + oy, w_s, 4.5, -24), fill="#F2CAA0", opacity=0.88))
        prims.append(Prim(d=tilted_ellipse_d(hx - 31, hy - 63, 9.5, 6.2, -18), fill="#3E2826", opacity=0.92))

    elif sid == "tanuki":
        d = f"{move(hx, hy + 2)} {cubic(hx - 44, hy - 4, hx - 50, hy - 40, hx - 26, hy - 56)} {cubic(hx - 10, hy - 48, hx - 8, hy - 22, hx + 6, hy - 10)} Z"
        prims.append(Prim(d=d, grad=lin_grad(hx - 46, hy - 56, hx + 4, hy + 2, "#A68468", "#7E5E48"), stroke=INK_LIGHT, sw=2.3))
        for ox, oy in ((-18, -16), (-26, -32), (-25, -46)):
            prims.append(Prim(d=tilted_ellipse_d(hx + ox, hy + oy, 10.5, 4.0, -26), fill="#44302A", opacity=0.86))

    elif sid == "snow_leopard":
        d = f"{move(hx, hy + 4)} {cubic(hx - 50, hy + 12, hx - 60, hy - 34, hx - 38, hy - 66)} {cubic(hx - 24, hy - 64, hx - 24, hy - 28, hx + 6, hy - 6)} Z"
        prims.append(Prim(d=d, grad=lin_grad(hx - 54, hy - 66, hx, hy + 4, "#EBE7E1", "#CFC9C1"), stroke=INK_LIGHT, sw=2.2))
        for ox, oy in ((-24, -12), (-36, -28), (-36, -48)):
            prims.append(Prim(d=ellipse_d(hx + ox, hy + oy, 4.5, 3.5), fill="#59535C", opacity=0.68))

    elif sid == "tuxedo_cat":
        # Slender curved dark S-curve cat tail with charming white tuxedo tip!
        d = f"{move(hx + 2, hy)} {cubic(hx - 32, hy + 6, hx - 48, hy - 24, hx - 34, hy - 58)} {cubic(hx - 28, hy - 70, hx - 16, hy - 64, hx - 22, hy - 50)} {cubic(hx - 32, hy - 24, hx - 18, hy - 6, hx + 6, hy - 8)} Z"
        prims.append(Prim(d=d, grad=lin_grad(hx - 44, hy - 66, hx + 4, hy, "#534F63", s.fur_primary, "#262332")))
        prims.append(Prim(d=ellipse_d(hx - 27, hy - 57, 7.2, 8.2), fill=s.fur_secondary))

    elif sid == "shiba_inu":
        # Cheerful curled Shiba donut tail!
        prims.append(Prim(
            d=f"{move(hx + 2, hy)} {cubic(hx - 26, hy - 6, hx - 30, hy - 44, hx - 6, hy - 44)} {cubic(hx + 12, hy - 42, hx + 12, hy - 18, hx - 4, hy - 18)} {cubic(hx - 12, hy - 18, hx - 10, hy - 8, hx + 6, hy - 8)} Z",
            grad=lin_grad(hx - 28, hy - 44, hx + 8, hy, "fur_primary:+0.20", "fur_primary", "fur_primary:-0.12"),
            stroke=INK_LIGHT, sw=2.3,
        ))
        prims.append(Prim(d=tilted_ellipse_d(hx - 14, hy - 26, 7.5, 4.5, -35), fill=s.fur_secondary, opacity=0.88))

    elif sid == "cottontail_rabbit":
        # Plush scalloped cotton-puff bunny tail with soft cream shading!
        prims.append(Prim(
            d=f"{move(hx - 16, hy + 3)} {cubic(hx - 20, hy - 11, hx - 5, hy - 18, hx + 4, hy - 10)} {cubic(hx + 13, hy - 10, hx + 14, hy + 6, hx + 6, hy + 13)} {cubic(hx, hy + 18, hx - 14, hy + 15, hx - 16, hy + 3)} Z",
            grad=rad_grad(hx - 6, hy - 3, 17.0, (0.0, "#FFFFFF", 1.0), (0.72, "#F6EFE6", 1.0), (1.0, "#E2D5C8", 1.0)),
        ))

    elif sid == "corgi":
        prims.append(Prim(
            d=ellipse_d(hx - 4, hy - 2, 10.5, 9.0),
            fill=s.fur_secondary, stroke=INK_LIGHT, sw=2.1,
        ))

    elif sid == "sea_otter":
        prims.append(Prim(
            d=f"{move(hx + 2, hy - 4)} {cubic(hx - 34, hy + 8, hx - 42, hy + 36, hx - 14, hy + 42)} {cubic(hx - 6, hy + 26, hx, hy + 10, hx + 6, hy + 2)} Z",
            grad=lin_grad(hx - 38, hy, hx + 4, hy + 40, "fur_primary:+0.12", "fur_primary", "fur_primary:-0.20"),
            stroke=INK_LIGHT, sw=2.2,
        ))

    elif sid == "fennec_fox":
        d = f"{move(hx, hy)} {cubic(hx - 42, hy - 10, hx - 52, hy - 46, hx - 30, hy - 64)} {cubic(hx - 12, hy - 54, hx - 10, hy - 22, hx + 8, hy - 10)} Z"
        prims.append(Prim(d=d, grad=lin_grad(hx - 48, hy - 64, hx, hy, "fur_primary:+0.18", "fur_primary", "fur_primary:-0.12"), stroke=INK_LIGHT, sw=2.2))
        prims.append(Prim(d=tilted_ellipse_d(hx - 32, hy - 54, 10.0, 6.5, -24), fill="#3E2A2A", opacity=0.90))

    elif sid in ("barn_owl", "raven", "emperor_penguin"):
        tail_col = "#403752" if sid == "raven" else "#2F384A" if sid == "emperor_penguin" else "#9E7857"
        prims.append(Prim(
            d=f"{move(hx + 8, hy + 16)} {line(hx - 18, hy + 42)} {quad(hx - 4, hy + 52, hx + 14, hy + 36)} Z",
            fill=tail_col, stroke=INK_LIGHT, sw=2.1,
        ))
    elif sid == "grizzly_bear":
        prims.append(Prim(
            d=ellipse_d(hx - 2, hy + 2, 10.5, 10.0),
            grad=rad_grad(hx - 5, hy - 1, 12.0, (0.0, "fur_primary:+0.16", 1.0), (0.72, "fur_primary", 1.0), (1.0, "fur_primary:-0.20", 1.0)),
        ))
    else:
        return None

    return PartDef(f"tail_{sid}", f"{s.display_name} Tail", "tail", "tail", (hx, hy), prims)


def _build_torso(s: SpeciesSpec) -> PartDef:
    cx = 128.0
    ny = s.neck_y
    sh = s.shoulder_hw
    wh = s.waist_hw
    hh = s.hip_hw
    cy = s.crotch_y + 4.0

    torso_d = (
        f"{move(cx - s.neck_hw, ny)} "
        f"{cubic(cx - sh - 2, s.shoulder_y - 2, cx - wh - 3, s.chest_y, cx - hh, s.hip_y)} "
        f"{cubic(cx - hh + 2, cy - 2, cx - 14, cy + 2, cx, cy + 2)} "
        f"{cubic(cx + 14, cy + 2, cx + hh - 2, cy - 2, cx + hh, s.hip_y)} "
        f"{cubic(cx + wh + 3, s.chest_y, cx + sh + 2, s.shoulder_y - 2, cx + s.neck_hw, ny)} Z"
    )
    prims: list[Prim] = [
        Prim(
            d=torso_d,
            grad=lin_grad(cx - hh, ny, cx + hh, cy, "fur_primary:+0.18", "fur_primary", "fur_primary:-0.18"),
            stroke=INK_LIGHT, sw=2.3,
        ),
    ]
    # Cream belly patch (tucked cleanly inside torso so never peeks below clothes!)
    prims.append(Prim(
        d=ellipse_d(cx, (s.shoulder_y + cy) * 0.5 + 1.0, wh * 0.68, (cy - s.shoulder_y) * 0.40),
        grad=lin_grad(cx - 18, s.shoulder_y + 8, cx + 18, cy - 6, "fur_secondary:+0.10", "fur_secondary", "fur_secondary:-0.08"),
    ))
    # Soft under-chin shadow cast by head onto neck
    prims.append(Prim(
        d=ellipse_d(cx, ny + 4.0, s.neck_hw * 0.96, 7.5),
        fill="#2E1C28", opacity=0.20,
    ))
    return PartDef(f"torso_{s.species_id}", f"{s.display_name} Torso", "torso", "torso", (128.0, s.chest_y), prims)


def _build_arm_prims(s: SpeciesSpec, side: int) -> list[Prim]:
    sx = 128.0 + side * (s.shoulder_hw - 5.0)
    sy = s.shoulder_y + 4.0
    ex = sx + side * s.arm_dx_end
    ey = sy + s.arm_len
    bx = side * s.arm_bend_x

    if s.is_bird:
        # Sculpted scalloped wing / penguin flipper!
        wing_d = (
            f"{move(sx - side * 4, sy - 2)} "
            f"{cubic(sx + side * 20, sy + 12, ex + side * 12, ey - 14, ex + side * 2, ey + 6)} "
            f"{cubic(ex - side * 8, ey - 4, sx + side * 2, sy + 28, sx - side * 6, sy + 14)} Z"
        )
        prims = [
            Prim(
                d=wing_d,
                grad=lin_grad(sx, sy, ex, ey, "fur_primary:+0.18", "fur_primary", "fur_primary:-0.20"),
                stroke=INK_LIGHT, sw=2.2,
            )
        ]
        if s.species_id == "barn_owl":
            # Scalloped wing feather accents
            for fy in (sy + 20, sy + 32, sy + 44):
                prims.append(Prim(
                    d=f"{move(sx + side * 4, fy)} {quad(sx + side * 12, fy + 4, sx + side * 16, fy - 1)}",
                    stroke="#6B4D35", sw=1.4, opacity=0.55,
                ))
        return prims

    limb_d = tapered_limb_d(sx, sy, ex, ey, s.arm_w_top, s.arm_w_end, bend_x=bx, bend_y=4.0)
    prims = [
        Prim(
            d=limb_d,
            grad=lin_grad(sx, sy, ex, ey, "fur_primary:+0.16", "fur_primary", "fur_primary:-0.16"),
            stroke=INK_LIGHT, sw=2.2,
        ),
    ]
    # Distinct dark/white paw socks or coral frog fingertips!
    if s.paw_color:
        prims.append(Prim(
            d=ellipse_d(ex, ey + 2.0, s.arm_w_end * 1.05, s.arm_w_end * 0.95),
            fill=s.paw_color, stroke=INK_LIGHT, sw=1.8,
        ))
    # Subtle cute thumb/toe creases on paw
    prims.append(Prim(
        d=f"{move(ex - 2.6, ey + 4.5)} {line(ex - 2.6, ey + 7.2)} {move(ex + 2.6, ey + 4.5)} {line(ex + 2.6, ey + 7.2)}",
        stroke=INK_LIGHT if s.species_id not in ("tuxedo_cat", "red_panda") else "#6E5860",
        sw=1.2, opacity=0.58,
    ))
    return prims


def _build_leg_prims(s: SpeciesSpec, side: int) -> list[Prim]:
    lx = 128.0 + side * s.leg_dx
    ly = s.leg_top_y
    ex = lx + side * 1.5
    ey = s.ankle_y
    fill_col = s.paw_color if s.species_id in ("red_panda", "emperor_penguin") else "fur_primary"
    if s.is_bird and s.species_id != "emperor_penguin":
        fill_col = s.paw_color or "#C9985A"
    limb_d = tapered_limb_d(lx, ly, ex, ey, s.leg_w_top, s.leg_w_end, bend_x=side * 1.5)
    return [
        Prim(
            d=limb_d,
            grad=lin_grad(lx - s.leg_w_top, ly, lx + s.leg_w_top, ey, f"{fill_col}:+0.12", fill_col, f"{fill_col}:-0.18"),
            stroke=INK_LIGHT, sw=2.2,
        ),
    ]


def _build_foot_prims(s: SpeciesSpec, side: int) -> list[Prim]:
    # True FRONT-VIEW bare feet matching the front-facing body & stance!
    fx = 128.0 + side * (s.leg_dx + 1.5)
    fy = 311.5
    rx = s.foot_rx * 0.90
    ry = s.foot_ry

    if s.species_id == "emperor_penguin":
        return [
            Prim(
                d=ellipse_d(fx, fy + 1.0, rx, ry),
                grad=lin_grad(fx, fy - ry, fx, fy + ry, "#F8B25D", "#DF7E34"),
            ),
            Prim(
                d=f"{move(fx - 3.5, fy + 1)} {line(fx - 4.5, fy + 6.5)} {move(fx + 3.5, fy + 1)} {line(fx + 4.5, fy + 6.5)}",
                stroke=INK_LIGHT, sw=1.35, opacity=0.48,
            ),
        ]
    if s.species_id == "tree_frog":
        toes = [
            Prim(d=ellipse_d(fx + dx, fy + dy, 4.6, 4.0), fill="#E8926E")
            for dx, dy in ((-7.0, 1.5), (0.0, 2.5), (7.0, 1.5))
        ]
        return [Prim(d=ellipse_d(fx, fy, rx * 0.88, ry), fill=s.fur_primary)] + toes

    col = s.paw_color or s.fur_primary
    return [
        Prim(
            d=ellipse_d(fx, fy, rx, ry),
            grad=lin_grad(fx, fy - ry, fx, fy + ry, f"{col}:+0.14", col, f"{col}:-0.16"),
        ),
        Prim(
            d=f"{move(fx - 3.6, fy + 1.0)} {line(fx - 3.6, fy + ry - 1.5)} {move(fx + 3.6, fy + 1.0)} {line(fx + 3.6, fy + ry - 1.5)}",
            stroke=INK_LIGHT, sw=1.25, opacity=0.35,
        ),
    ]


def _build_hand_prims(s: SpeciesSpec, side: int) -> list[Prim]:
    if s.is_bird:
        return []
    sx = 128.0 + side * (s.shoulder_hw - 5.0)
    sy = s.shoulder_y + 4.0
    ex = sx + side * s.arm_dx_end
    ey = sy + s.arm_len
    paw_col = s.eff_paw
    r = s.arm_w_end + 1.8
    # Charming rounded paw/mitten sitting ABOVE sleeves (z=56!) with tiny thumb nub & toe lines
    return [
        Prim(
            d=ellipse_d(ex, ey + 1.5, r, r * 0.96),
            grad=lin_grad(ex - r, ey - r, ex + r, ey + r, f"{paw_col}:+0.18", paw_col, f"{paw_col}:-0.14"),
            stroke=INK_LIGHT, sw=2.1,
        ),
        # Subtle inner thumb curve
        Prim(
            d=ellipse_d(ex - side * (r * 0.72), ey - 1.0, r * 0.44, r * 0.52),
            fill=paw_col, stroke=INK_LIGHT, sw=1.7,
        ),
        Prim(
            d=f"{move(ex - 2.6, ey + 3.0)} {line(ex - 2.6, ey + 6.2)} {move(ex + 2.6, ey + 3.0)} {line(ex + 2.6, ey + 6.2)}",
            stroke=INK_LIGHT if s.species_id not in ("tuxedo_cat", "red_panda") else "#6E5860",
            sw=1.25, opacity=0.56,
        ),
    ]


def build_species_parts(s: SpeciesSpec) -> list[PartDef]:
    parts: list[PartDef] = [
        _build_ground_shadow(s),
        _build_bg(s),
    ]
    t = _build_tail(s)
    if t:
        parts.append(t)
    if s.species_id in ("capybara", "barn_owl", "tuxedo_cat", "cottontail_rabbit", "grizzly_bear", "sea_otter", "corgi", "red_panda", "shiba_inu", "emperor_penguin", "hedgehog", "raven", "tanuki", "koala", "snow_leopard", "fennec_fox", "tree_frog"):
        if s.species_id == "capybara":
            from .wardrobe.angles.capybara_master import (
                capybara_bare_arms as _b_arms,
                capybara_bare_legs_and_feet as _b_legs,
                capybara_bare_torso as _b_torso,
            )
        elif s.species_id == "barn_owl":
            from .wardrobe.angles.barn_owl_master import (
                barn_owl_bare_legs_and_feet as _b_legs,
                barn_owl_bare_torso as _b_torso,
                barn_owl_bare_wings as _b_arms,
            )
        elif s.species_id == "tuxedo_cat":
            from .wardrobe.angles.tuxedo_cat_master import (
                tuxedo_cat_bare_arms as _b_arms,
                tuxedo_cat_bare_legs_and_feet as _b_legs,
                tuxedo_cat_bare_torso as _b_torso,
            )
        elif s.species_id == "cottontail_rabbit":
            from .wardrobe.angles.cottontail_rabbit_master import (
                rabbit_bare_arms as _b_arms,
                rabbit_bare_legs_and_feet as _b_legs,
                rabbit_bare_torso as _b_torso,
            )
        elif s.species_id == "grizzly_bear":
            from .wardrobe.angles.grizzly_bear_master import (
                bear_bare_arms as _b_arms,
                bear_bare_legs_and_feet as _b_legs,
                bear_bare_torso as _b_torso,
            )
        elif s.species_id == "corgi":
            from .wardrobe.angles.corgi_master import (
                corgi_bare_arms as _b_arms,
                corgi_bare_legs_and_feet as _b_legs,
                corgi_bare_torso as _b_torso,
            )
        elif s.species_id == "red_panda":
            from .wardrobe.angles.red_panda_master import (
                rp_bare_arms as _b_arms,
                rp_bare_legs_and_feet as _b_legs,
                rp_bare_torso as _b_torso,
            )
        elif s.species_id == "shiba_inu":
            from .wardrobe.angles.shiba_inu_master import (
                shiba_bare_arms as _b_arms,
                shiba_bare_legs_and_feet as _b_legs,
                shiba_bare_torso as _b_torso,
            )
        elif s.species_id == "emperor_penguin":
            from .wardrobe.angles.emperor_penguin_master import (
                penguin_bare_arms as _b_arms,
                penguin_bare_legs_and_feet as _b_legs,
                penguin_bare_torso as _b_torso,
            )
        elif s.species_id == "hedgehog":
            from .wardrobe.angles.hedgehog_master import (
                hedgehog_bare_arms as _b_arms,
                hedgehog_bare_legs_and_feet as _b_legs,
                hedgehog_bare_torso as _b_torso,
            )
        elif s.species_id == "raven":
            from .wardrobe.angles.raven_master import (
                raven_bare_arms as _b_arms,
                raven_bare_legs_and_feet as _b_legs,
                raven_bare_torso as _b_torso,
            )
        elif s.species_id == "tanuki":
            from .wardrobe.angles.tanuki_master import (
                tanuki_bare_arms as _b_arms,
                tanuki_bare_legs_and_feet as _b_legs,
                tanuki_bare_torso as _b_torso,
            )
        elif s.species_id == "koala":
            from .wardrobe.angles.koala_master import (
                koala_bare_arms as _b_arms,
                koala_bare_legs_and_feet as _b_legs,
                koala_bare_torso as _b_torso,
            )
        elif s.species_id == "snow_leopard":
            from .wardrobe.angles.snow_leopard_master import (
                snow_leopard_bare_arms as _b_arms,
                snow_leopard_bare_legs_and_feet as _b_legs,
                snow_leopard_bare_torso as _b_torso,
            )
        elif s.species_id == "fennec_fox":
            from .wardrobe.angles.fennec_fox_master import (
                fennec_bare_arms as _b_arms,
                fennec_bare_legs_and_feet as _b_legs,
                fennec_bare_torso as _b_torso,
            )
        elif s.species_id == "tree_frog":
            from .wardrobe.angles.tree_frog_master import (
                frog_bare_arms as _b_arms,
                frog_bare_legs_and_feet as _b_legs,
                frog_bare_torso as _b_torso,
            )
        else:
            from .wardrobe.angles.sea_otter_master import (
                otter_bare_arms as _b_arms,
                otter_bare_legs_and_feet as _b_legs,
                otter_bare_torso as _b_torso,
            )

        legs_f = _b_legs(s, "front")
        arms_f = _b_arms(s, "front")
        parts.append(PartDef(f"torso_{s.species_id}", f"{s.display_name} Torso", "torso", "torso", (128.0, s.chest_y), _b_torso(s, "front")))
        if s.species_id == "emperor_penguin":
            parts.append(PartDef(f"leg_l_{s.species_id}", f"{s.display_name} Left Leg", "leg_l", "leg_l", (128 - s.leg_dx, s.leg_top_y), [legs_f[0]]))
            parts.append(PartDef(f"leg_r_{s.species_id}", f"{s.display_name} Right Leg", "leg_r", "leg_r", (128 + s.leg_dx, s.leg_top_y), [legs_f[3]]))
            parts.append(PartDef(f"foot_l_{s.species_id}", f"{s.display_name} Left Foot", "foot_l", "foot_l", (128 - s.leg_dx, s.ankle_y), legs_f[1:3]))
            parts.append(PartDef(f"foot_r_{s.species_id}", f"{s.display_name} Right Foot", "foot_r", "foot_r", (128 + s.leg_dx, s.ankle_y), legs_f[4:6]))
        elif s.species_id == "tree_frog":
            parts.append(PartDef(f"leg_l_{s.species_id}", f"{s.display_name} Left Leg", "leg_l", "leg_l", (128 - s.leg_dx, s.leg_top_y), [legs_f[0]]))
            parts.append(PartDef(f"leg_r_{s.species_id}", f"{s.display_name} Right Leg", "leg_r", "leg_r", (128 + s.leg_dx, s.leg_top_y), [legs_f[4]]))
            parts.append(PartDef(f"foot_l_{s.species_id}", f"{s.display_name} Left Foot", "foot_l", "foot_l", (128 - s.leg_dx, s.ankle_y), legs_f[1:4]))
            parts.append(PartDef(f"foot_r_{s.species_id}", f"{s.display_name} Right Foot", "foot_r", "foot_r", (128 + s.leg_dx, s.ankle_y), legs_f[5:8]))
        else:
            parts.append(PartDef(f"leg_l_{s.species_id}", f"{s.display_name} Left Leg", "leg_l", "leg_l", (128 - s.leg_dx, s.leg_top_y), [legs_f[0]]))
            parts.append(PartDef(f"leg_r_{s.species_id}", f"{s.display_name} Right Leg", "leg_r", "leg_r", (128 + s.leg_dx, s.leg_top_y), [legs_f[2]]))
            parts.append(PartDef(f"foot_l_{s.species_id}", f"{s.display_name} Left Foot", "foot_l", "foot_l", (128 - s.leg_dx, s.ankle_y), [legs_f[1]]))
            parts.append(PartDef(f"foot_r_{s.species_id}", f"{s.display_name} Right Foot", "foot_r", "foot_r", (128 + s.leg_dx, s.ankle_y), [legs_f[3]]))
        parts.append(PartDef(f"arm_l_{s.species_id}", f"{s.display_name} Left Arm", "arm_l", "arm_l", (128 - s.shoulder_hw + 5, s.shoulder_y + 4), [p for p in arms_f if p.bone_id == "arm_l"]))
        parts.append(PartDef(f"arm_r_{s.species_id}", f"{s.display_name} Right Arm", "arm_r", "arm_r", (128 + s.shoulder_hw - 5, s.shoulder_y + 4), [p for p in arms_f if p.bone_id == "arm_r"]))
    else:
        parts.append(_build_torso(s))
        parts.append(PartDef(f"leg_l_{s.species_id}", f"{s.display_name} Left Leg", "leg_l", "leg_l", (128 - s.leg_dx, s.leg_top_y), _build_leg_prims(s, -1)))
        parts.append(PartDef(f"leg_r_{s.species_id}", f"{s.display_name} Right Leg", "leg_r", "leg_r", (128 + s.leg_dx, s.leg_top_y), _build_leg_prims(s, 1)))
        parts.append(PartDef(f"foot_l_{s.species_id}", f"{s.display_name} Left Foot", "foot_l", "foot_l", (128 - s.leg_dx, s.ankle_y), _build_foot_prims(s, -1)))
        parts.append(PartDef(f"foot_r_{s.species_id}", f"{s.display_name} Right Foot", "foot_r", "foot_r", (128 + s.leg_dx, s.ankle_y), _build_foot_prims(s, 1)))
        parts.append(PartDef(f"arm_l_{s.species_id}", f"{s.display_name} Left Arm", "arm_l", "arm_l", (128 - s.shoulder_hw + 5, s.shoulder_y + 4), _build_arm_prims(s, -1)))
        parts.append(PartDef(f"arm_r_{s.species_id}", f"{s.display_name} Right Arm", "arm_r", "arm_r", (128 + s.shoulder_hw - 5, s.shoulder_y + 4), _build_arm_prims(s, 1)))
        hl = _build_hand_prims(s, -1)
        hr = _build_hand_prims(s, 1)
        if hl:
            parts.append(PartDef(f"hand_l_{s.species_id}", f"{s.display_name} Left Paw", "hand_l", "arm_l", (128 - s.shoulder_hw + 5, s.shoulder_y + 4), hl, base_z=56))
        if hr:
            parts.append(PartDef(f"hand_r_{s.species_id}", f"{s.display_name} Right Paw", "hand_r", "arm_r", (128 + s.shoulder_hw - 5, s.shoulder_y + 4), hr, base_z=56))
    parts.extend(_build_head(s))
    parts.extend(_build_ears(s))
    parts.extend(_build_markings(s))
    return parts
