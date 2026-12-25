"""Mirror v4 dinosaur zoological head builders."""

from __future__ import annotations

import math

from ..geometry import cubic, ellipse_d, line, move, quad, tilted_ellipse_d
from ..negspace_jaws import two_plane_split_beak
from ..schema import Prim, lin_grad, rad_grad, shift_hex
from ..species_registry import SpeciesSpec
from .common import _artichoke_scale_group, _eye, _feathery_gill_stalk, _head_grad, _narwhal_tusk, _stego_plate


def add_dino_head_layers(
    s: SpeciesSpec,
    angle: str,
    expr: str,
    cx: float,
    is_f: bool,
    is_3q: bool,
    is_p: bool,
    is_b: bool,
    back: list[Prim],
    head: list[Prim],
    mark: list[Prim],
    eyes: list[Prim],
    muzzle: list[Prim],
) -> bool:
    sid = s.species_id
    if sid == "t_rex":
        # DEEP BOXY TYRANNOSAUR SKULL: supraorbital brow ridge, dorsal emerald stripes, flat squared snout, tooth-peek!
        stripe_col = shift_hex(s.fur_primary, -0.24)
        hi_col = shift_hex(s.fur_primary, 0.22)
        if is_f or is_b:
            head.append(Prim(d=f"{move(cx, 66)} {cubic(cx + 34, 66, cx + 44, 80, cx + 44, 108)} {cubic(cx + 46, 128, cx + 38, 152, cx + 26, 157)} {line(cx - 26, 157)} {cubic(cx - 38, 152, cx - 46, 128, cx - 44, 108)} {cubic(cx - 44, 80, cx - 34, 66, cx, 66)} Z", grad=_head_grad(s, cx - 44, 66, cx + 44, 158)))
            # Forest-emerald crown & dorsal stripes + sunlit dome sheen
            mark.append(Prim(d=ellipse_d(cx - 10, 80, 20.0, 7.5), fill=hi_col, opacity=0.30))
            st_defs = (
                ((cx - 4, 69, 4.4, 9.5, -8), (cx + 12, 71, 3.6, 8.0, 10), (cx - 20, 72, 3.6, 7.5, -18))
                if is_f else
                ((cx, 72, 5.2, 10.5, 0), (cx - 16, 78, 4.4, 8.5, -16), (cx + 16, 78, 4.4, 8.5, 16), (cx, 104, 6.2, 5.0, 0), (cx, 124, 5.8, 4.4, 0), (cx, 142, 5.0, 3.8, 0))
            )
            for ox, oy, rx_s, ry_s, ang_s in st_defs:
                mark.append(Prim(d=tilted_ellipse_d(ox, oy, rx_s, ry_s, ang_s), fill=stripe_col, opacity=0.52))
            if is_b:
                mark.append(Prim(d=f"{move(cx - 26, 152)} {quad(cx, 160, cx + 26, 152)} {line(cx + 22, 157)} {quad(cx, 163, cx - 22, 157)} Z", fill="#352233", opacity=0.18))
                for ox, oy in ((cx, 88), (cx, 112), (cx, 134)):
                    mark.append(Prim(d=ellipse_d(ox, oy, 4.8, 3.8), fill=s.accent_primary, opacity=0.86))
                    mark.append(Prim(d=ellipse_d(ox - 1.2, oy - 1.0, 2.0, 1.4), fill=shift_hex(s.accent_primary, 0.28), opacity=0.72))
            if is_f:
                # Subtle brow ridge planes above eyes
                mark.append(Prim(d=tilted_ellipse_d(cx - 21, 91, 9.5, 3.2, 10), fill=stripe_col, opacity=0.42))
                mark.append(Prim(d=tilted_ellipse_d(cx + 21, 91, 9.5, 3.2, -10), fill=stripe_col, opacity=0.42))
                eyes.extend(_eye(cx - 20, 102, 7.0))
                eyes.extend(_eye(cx + 20, 102, 7.0))
                # Soft curved cream chin/jaw patch + delicate tooth-peeks seated flush on smile seam
                muzzle.append(Prim(d=f"{move(cx - 19, 130)} {quad(cx, 125, cx + 19, 130)} {cubic(cx + 21, 146, cx + 14, 156, cx, 157)} {cubic(cx - 14, 156, cx - 21, 146, cx - 19, 130)} Z", fill=s.fur_secondary, opacity=0.92))
                muzzle.append(Prim(d=f"{move(cx - 13, 139)} {line(cx - 10, 144.2)} {line(cx - 7, 139)} Z", fill="#FBF8F0"))
                muzzle.append(Prim(d=f"{move(cx + 7, 139)} {line(cx + 10, 144.2)} {line(cx + 13, 139)} Z", fill="#FBF8F0"))
                muzzle.append(Prim(d=ellipse_d(cx - 8, 122, 2.8, 2.0), fill=s.nose_color))
                muzzle.append(Prim(d=ellipse_d(cx + 8, 122, 2.8, 2.0), fill=s.nose_color))
        else:
            ext = 58.0 if is_p else 46.0
            # Back dorsal osteoderm bumps with subtle sunlit bevels
            for ox, oy in ((-26, 78), (-34, 96), (-36, 114), (-33, 132)):
                back.append(Prim(d=tilted_ellipse_d(cx + ox, oy, 6.4, 4.2, -32), fill=s.accent_primary))
            # Flat boxy snout + pronounced brow ridge!
            head.append(Prim(
                d=f"{move(cx - 18, 70)} {quad(cx + 10, 62, cx + 24, 78)} {line(cx + 30, 88)} {cubic(cx + ext, 86, cx + ext + 6, 98, cx + ext + 4, 124)} {line(cx + ext - 2, 134)} {quad(cx + 34, 136, cx + 26, 148)} {cubic(cx + 14, 158, cx - 18, 158, cx - 30, 144)} {cubic(cx - 40, 126, cx - 38, 86, cx - 18, 70)} Z",
                grad=_head_grad(s, cx - 36, 66, cx + ext, 156),
            ))
            # Sunlit snout bridge & mottled emerald dorsal stripes tucked cleanly inside skull contour
            mark.append(Prim(d=tilted_ellipse_d(cx + ext * 0.62, 93, 15.0, 4.2, 2), fill=hi_col, opacity=0.34))
            for ox, oy, rx_s, ry_s, ang_s in ((-17, 83, 3.8, 6.6, -24), (-3, 79, 3.6, 6.2, -10), (-26, 104, 3.8, 6.0, -56)):
                mark.append(Prim(d=tilted_ellipse_d(cx + ox, oy, rx_s, ry_s, ang_s), fill=stripe_col, opacity=0.46))
            # Distinct boxy lower mandible meeting snout edge cleanly + smiling tooth-peek!
            jaw_x = cx + ext - 1
            muzzle.append(Prim(d=f"{move(cx + 8, 134)} {quad(cx + 34, 132, jaw_x, 133.5)} {cubic(jaw_x + 2, 148, cx + 32, 156, cx + 4, 156)} {quad(cx - 8, 150, cx + 8, 134)} Z", fill=s.fur_secondary))
            muzzle.append(Prim(d=f"{move(jaw_x - 16, 133)} {line(jaw_x - 12, 140)} {line(jaw_x - 8, 133)} Z", fill="#FBF8F0"))
            muzzle.append(Prim(d=f"{move(jaw_x - 28, 134)} {line(jaw_x - 25, 139.5)} {line(jaw_x - 22, 134)} Z", fill="#FBF8F0"))
            muzzle.append(Prim(d=ellipse_d(cx + ext - 10, 102, 3.8, 2.4), fill=s.nose_color))
            mark.append(Prim(d=f"{move(cx + 8, 82)} {quad(cx + 22, 76, cx + 34, 86)}", stroke=stripe_col, sw=3.2))
            if is_3q:
                eyes.extend(_eye(cx + 2, 101, 6.8))
                eyes.extend(_eye(cx + 28, 101, 6.4, 0.72))
            else:
                eyes.extend(_eye(cx + 18, 101, 6.8, 0.90))

    elif sid == "triceratops":
        # CERATOPSIAN: undulating scalloped frill with fan shading + epoccipital rim beads + 3 shaded ivory horns + hooked parrot beak!
        pts: list[tuple[float, float]] = []
        fcx = cx - (8.0 if is_3q else 16.0 if is_p else 0.0)
        frx = 58.0 if (is_f or is_b) else (48.0 if is_3q else 38.0)
        frill_lo = shift_hex(s.fur_primary, -0.22)
        horn_grad = lin_grad(cx - 42, 48, cx + 46, 98, "#FBF6E8", "#E5D4B6", "#C3AA84")
        for i in range(9):
            ang = math.radians(-186 + i * (192.0 / 8.0))
            pts.append((fcx + math.cos(ang) * frx * (1.07 if i % 2 == 0 else 0.93), 108.0 + math.sin(ang) * 58.0 * (1.07 if i % 2 == 0 else 0.93)))
        back.append(Prim(d=move(*pts[0]) + " " + " ".join(line(*p) for p in pts[1:]) + f" {line(fcx, 148)} Z", grad=lin_grad(fcx - frx, 48, fcx + frx, 148, shift_hex(s.fur_primary, 0.20), s.fur_primary, frill_lo)))
        # Subtle gouache radial bone fan wedges inside the frill
        for i in (1, 3, 5, 7):
            px, py = pts[i]
            bx_r = fcx + (px - fcx) * 0.78
            by_r = 108 + (py - 108) * 0.78
            back.append(Prim(d=f"{move(fcx, 122)} {line(bx_r - 5, by_r)} {line(bx_r + 5, by_r)} Z", fill=frill_lo, opacity=0.22))
            back.append(Prim(d=ellipse_d(bx_r, by_r, 4.8, 4.8), grad=rad_grad(bx_r - 1.2, by_r - 1.2, 5.2, (0.0, "#FAF2DE", 0.96), (1.0, shift_hex(s.accent_secondary, -0.18), 0.90))))
        if is_f or is_b:
            head.append(Prim(d=f"{move(cx, 76)} {cubic(cx + 36, 76, cx + 44, 106, cx + 38, 134)} {cubic(cx + 30, 152, cx + 14, 160, cx, 160)} {cubic(cx - 14, 160, cx - 30, 152, cx - 38, 134)} {cubic(cx - 44, 106, cx - 36, 76, cx, 76)} Z", grad=_head_grad(s, cx - 40, 76, cx + 40, 160)))
            mark.append(Prim(d=ellipse_d(cx - 8, 89, 18.0, 6.8), fill=shift_hex(s.fur_primary, 0.22), opacity=0.28))
            if is_b:
                # Subtle nape AO + rear dorsal crest spine ridge + scalloped rim shadow
                mark.append(Prim(d=f"{move(cx - 26, 153)} {quad(cx, 161, cx + 26, 153)} {line(cx + 22, 158)} {quad(cx, 164, cx - 22, 158)} Z", fill="#352233", opacity=0.18))
                mark.append(Prim(d=tilted_ellipse_d(cx, 114, 6.5, 24.0, 0), fill=frill_lo, opacity=0.30))
                for ox, oy in ((-16, 104), (16, 104), (-12, 126), (12, 126)):
                    mark.append(Prim(d=ellipse_d(cx + ox, oy, 4.4, 3.2), fill=frill_lo, opacity=0.28))
            if is_f:
                for side in (-1, 1):
                    mark.append(Prim(d=ellipse_d(cx + side * 16, 86, 8.2, 4.6), fill=frill_lo, opacity=0.38))
                    mark.append(Prim(d=f"{move(cx + side * 20, 88)} {cubic(cx + side * 34, 70, cx + side * 42, 54, cx + side * 32, 48)} {cubic(cx + side * 30, 62, cx + side * 22, 74, cx + side * 12, 82)} Z", grad=horn_grad))
                mark.append(Prim(d=f"{move(cx - 6, 126)} {quad(cx, 106, cx + 6, 126)} Z", grad=lin_grad(cx - 6, 106, cx + 6, 126, "#FBF6E8", "#DECAA8")))
                eyes.extend(_eye(cx - 20, 114, 6.8))
                eyes.extend(_eye(cx + 20, 114, 6.8))
                # Hooked cream parrot-beak with subtle sunlit ridge!
                muzzle.append(Prim(d=f"{move(cx - 14, 132)} {quad(cx, 128, cx + 14, 132)} {quad(cx + 12, 156, cx, 160)} {quad(cx - 12, 156, cx - 14, 132)} Z", grad=lin_grad(cx - 14, 130, cx + 14, 160, "#F6EAD4", "#E6CFAF", "#CEB189")))
                muzzle.append(Prim(d=ellipse_d(cx - 5, 134, 2.2, 1.8), fill=s.nose_color))
                muzzle.append(Prim(d=ellipse_d(cx + 5, 134, 2.2, 1.8), fill=s.nose_color))
        else:
            ext = 56.0 if is_p else 44.0
            # Sloping ceratopsian snout culminating in hooked parrot beak!
            head.append(Prim(
                d=f"{move(cx - 16, 78)} {cubic(cx + 12, 74, cx + 28, 92, cx + ext - 8, 114)} {cubic(cx + ext + 6, 124, cx + ext + 4, 144, cx + ext - 8, 150)} {cubic(cx + 28, 154, cx + 10, 160, cx - 16, 158)} {cubic(cx - 34, 152, cx - 36, 102, cx - 16, 78)} Z",
                grad=_head_grad(s, cx - 34, 78, cx + ext, 158),
            ))
            mark.append(Prim(d=tilted_ellipse_d(cx - 6, 92, 14.0, 5.4, -18), fill=shift_hex(s.fur_primary, 0.22), opacity=0.28))
            # Sweeping forward-curved twin brow horns with warm ivory gradients (far horn foreshortened in 3/4!)
            if is_3q:
                back.append(Prim(d=f"{move(cx + 22, 86)} {cubic(cx + 38, 70, cx + 48, 60, cx + 52, 58)} {cubic(cx + 42, 74, cx + 32, 84, cx + 26, 94)} Z", grad=lin_grad(cx + 22, 92, cx + 52, 58, "#C2AB87", "#E6D7BA")))
            mark.append(Prim(d=ellipse_d(cx + 11, 90, 7.8, 4.6), fill=frill_lo, opacity=0.38))
            mark.append(Prim(d=f"{move(cx + 6, 86)} {cubic(cx + 26, 68, cx + 44, 58, cx + 48, 52)} {cubic(cx + 42, 68, cx + 28, 82, cx + 16, 94)} Z", grad=lin_grad(cx + 6, 92, cx + 48, 52, "#D2BC98", "#F7F0DF")))
            # Upturned nasal horn seated flush on snout bridge!
            nx = cx + (38.0 if is_p else 28.0)
            mark.append(Prim(d=f"{move(nx - 4, 114)} {cubic(nx + 4, 102, nx + 12, 98, nx + 14, 96)} {cubic(nx + 12, 108, nx + 10, 116, nx + 6, 121)} Z", grad=lin_grad(nx - 4, 118, nx + 14, 96, "#D6C19D", "#FBF5E6")))
            # Hooked cream ceratopsian parrot beak at tip!
            tx = cx + ext
            muzzle.append(Prim(d=f"{move(tx - 10, 122)} {cubic(tx + 8, 126, tx + 8, 146, tx - 4, 153)} {line(tx - 18, 146)} Z", grad=lin_grad(tx - 16, 122, tx + 6, 152, "#F5E9D0", "#DFC69E")))
            muzzle.append(Prim(d=ellipse_d(tx - 16, 128, 3.0, 2.2), fill=s.nose_color))
            if is_3q:
                eyes.extend(_eye(cx - 2, 110, 6.8))
                eyes.extend(_eye(cx + 22, 110, 6.3, 0.72))
            else:
                eyes.extend(_eye(cx + 14, 110, 6.8, 0.90))

    elif sid == "stegosaurus":
        # SMALL NARROW TAPERED HERBIVORE SKULL contrasting with anchored terracotta diamond plates!
        hi_col = shift_hex(s.fur_primary, 0.22)
        dot_col = shift_hex(s.fur_primary, -0.20)
        if is_f or is_b:
            # Plates anchored firmly into the cranium/nape (zero floating sky gap!)
            for ox, oy, sz, ang in ((-16, 76, 14.5, -18), (0, 66, 17.5, 0), (16, 76, 14.5, 18)):
                back.append(_stego_plate(cx + ox, oy, sz, ang, s.accent_primary))
                back.append(_stego_plate(cx + ox - 0.8, oy - 1.2, sz * 0.46, ang, shift_hex(s.accent_primary, 0.26)))
            head.append(Prim(d=f"{move(cx, 78)} {cubic(cx + 26, 78, cx + 34, 106, cx + 30, 132)} {cubic(cx + 24, 148, cx + 12, 156, cx, 156)} {cubic(cx - 12, 156, cx - 24, 148, cx - 30, 132)} {cubic(cx - 34, 106, cx - 26, 78, cx, 78)} Z", grad=_head_grad(s, cx - 30, 78, cx + 30, 156)))
            mark.append(Prim(d=ellipse_d(cx - 7, 92, 14.5, 6.2), fill=hi_col, opacity=0.28))
            spots = ((-14, 96, 3.6, 2.6), (14, 94, 3.4, 2.4)) if is_f else ((-12, 98, 4.2, 3.0), (12, 96, 3.8, 2.8), (-10, 124, 3.4, 2.6), (10, 128, 3.6, 2.6))
            for ox, oy, rx_d, ry_d in spots:
                mark.append(Prim(d=ellipse_d(cx + ox, oy, rx_d, ry_d), fill=dot_col, opacity=0.40))
            if is_b:
                mark.append(Prim(d=f"{move(cx - 21, 150)} {quad(cx, 157, cx + 21, 150)} {line(cx + 18, 155)} {quad(cx, 160, cx - 18, 155)} Z", fill="#352233", opacity=0.18))
                for py, sz_b in ((98, 10.5), (120, 12.0), (142, 13.0)):
                    mark.append(_stego_plate(cx, py, sz_b, 0, s.accent_primary))
                    mark.append(_stego_plate(cx - 0.6, py - 1.0, sz_b * 0.44, 0, shift_hex(s.accent_primary, 0.26)))
            if is_f:
                eyes.extend(_eye(cx - 16, 112, 6.4))
                eyes.extend(_eye(cx + 16, 112, 6.4))
                muzzle.append(Prim(d=f"{move(cx - 10, 132)} {quad(cx, 126, cx + 10, 132)} {quad(cx + 8, 152, cx, 156)} {quad(cx - 8, 152, cx - 10, 132)} Z", fill=s.fur_secondary))
                muzzle.append(Prim(d=ellipse_d(cx - 4, 134, 2.0, 1.5), fill=s.nose_color))
                muzzle.append(Prim(d=ellipse_d(cx + 4, 134, 2.0, 1.5), fill=s.nose_color))
        else:
            # Towering beveled plates anchored cleanly along the nape curve into the spine!
            sh = -3.0 if is_3q else -6.0
            for ox, oy, sz, ang in ((-6 + sh, 82, 11.5, -18), (-19 + sh, 98, 14.5, -32), (-25 + sh, 122, 16.5, -42), (-24 + sh, 146, 17.0, -48)):
                back.append(_stego_plate(cx + ox, oy, sz, ang, s.accent_primary))
                back.append(_stego_plate(cx + ox - 0.8, oy - 1.0, sz * 0.46, ang, shift_hex(s.accent_primary, 0.26)))
            ext = 52.0 if is_p else 42.0
            # Distinctly SMALL narrow tapered triangular skull!
            head.append(Prim(
                d=f"{move(cx - 16, 86)} {cubic(cx + 8, 86, cx + 22, 98, cx + ext, 122)} {cubic(cx + ext + 4, 128, cx + ext - 2, 138, cx + ext - 10, 142)} {cubic(cx + 18, 148, cx + 2, 154, cx - 18, 152)} {cubic(cx - 30, 148, cx - 30, 104, cx - 16, 86)} Z",
                grad=_head_grad(s, cx - 28, 86, cx + ext, 152),
            ))
            mark.append(Prim(d=tilted_ellipse_d(cx - 2, 99, 13.0, 4.6, 10), fill=hi_col, opacity=0.30))
            for ox, oy, rx_d, ry_d in ((-16, 110, 3.8, 2.6), (-12, 128, 3.2, 2.2), (6, 100, 3.0, 2.0)):
                mark.append(Prim(d=ellipse_d(cx + ox, oy, rx_d, ry_d), fill=dot_col, opacity=0.40))
            muzzle.append(Prim(d=f"{move(cx + ext - 16, 128)} {quad(cx + ext + 2, 126, cx + ext - 2, 140)} {line(cx + ext - 18, 144)} Z", fill=s.fur_secondary))
            muzzle.append(Prim(d=ellipse_d(cx + ext - 8, 126, 2.4, 1.8), fill=s.nose_color))
            if is_3q:
                eyes.extend(_eye(cx - 1, 114, 6.2))
                eyes.extend(_eye(cx + 18, 114, 5.8, 0.72))
            else:
                eyes.extend(_eye(cx + 10, 114, 6.2, 0.90))

    elif sid == "brachiosaurus":
        # Graceful sauropod head with sculpted domed nasal crest, sunlit dappling & delicate slit nostrils!
        hi_col = shift_hex(s.fur_primary, 0.22)
        if is_f or is_b:
            head.append(Prim(d=f"{move(cx, 62)} {cubic(cx + 26, 62, cx + 34, 80, cx + 38, 100)} {cubic(cx + 42, 122, cx + 38, 146, cx + 24, 152)} {line(cx - 24, 152)} {cubic(cx - 38, 146, cx - 42, 122, cx - 38, 100)} {cubic(cx - 34, 80, cx - 26, 62, cx, 62)} Z", grad=_head_grad(s, cx - 38, 62, cx + 38, 152)))
            mark.append(Prim(d=ellipse_d(cx - 8, 76, 16.0, 7.2), fill=hi_col, opacity=0.34))
            dapples = (
                ((-17, 78, 5.0, 3.6), (14, 74, 5.4, 4.0), (22, 92, 4.2, 3.2), (-21, 96, 4.0, 3.0))
                if is_f else
                ((-16, 80, 5.8, 4.0), (14, 76, 5.6, 4.0), (-4, 100, 6.2, 4.4), (18, 114, 4.8, 3.6), (-18, 124, 4.6, 3.4), (4, 134, 5.0, 3.4))
            )
            for ox, oy, rx, ry in dapples:
                mark.append(Prim(d=ellipse_d(cx + ox, oy, rx, ry), fill="#C97852", opacity=0.66))
            if is_b:
                mark.append(Prim(d=f"{move(cx - 24, 146)} {quad(cx, 154, cx + 24, 146)} {line(cx + 21, 152)} {quad(cx, 157, cx - 21, 152)} Z", fill="#352233", opacity=0.18))
            if is_f:
                eyes.extend(_eye(cx - 18, 110, 6.8, blush=(cx - 26, 124, 6.8)))
                eyes.extend(_eye(cx + 18, 110, 6.8, blush=(cx + 26, 124, 6.8)))
                muzzle.append(Prim(d=ellipse_d(cx, 136, 17, 10.5), fill=s.fur_secondary))
                # Delicate high-dome nostrils (subtle opacity so they never compete with expression brows)
                muzzle.append(Prim(d=tilted_ellipse_d(cx - 4.4, 90.0, 2.2, 1.4, -22), fill=s.nose_color, opacity=0.55))
                muzzle.append(Prim(d=tilted_ellipse_d(cx + 4.4, 90.0, 2.2, 1.4, 22), fill=s.nose_color, opacity=0.55))
        else:
            ext = 56.0 if is_p else 44.0
            # Balanced smooth domed Brachiosaurus nasal hump flowing gracefully into broad muzzle!
            head.append(Prim(
                d=f"{move(cx - 16, 150)} {cubic(cx - 32, 130, cx - 30, 80, cx - 4, 66)} {cubic(cx + 16, 56, cx + 30, 74, cx + 30, 98)} {cubic(cx + 42, 106, cx + ext + 4, 110, cx + ext + 2, 130)} {cubic(cx + ext - 2, 146, cx + 24, 154, cx - 16, 150)} Z",
                grad=_head_grad(s, cx - 28, 60, cx + ext, 152),
            ))
            mark.append(Prim(d=tilted_ellipse_d(cx - 2, 74, 15.0, 6.0, -18), fill=hi_col, opacity=0.34))
            # Delicate slit nostril perched cleanly on the front slope of the nasal dome!
            mark.append(Prim(d=tilted_ellipse_d(cx + 25.5, 86.5, 3.6, 1.6, 30), fill=s.nose_color, opacity=0.86))
            for ox, oy, rx, ry in ((-14, 84, 4.8, 3.6), (-8, 104, 5.4, 4.0), (-18, 122, 4.0, 3.2), (6, 82, 3.6, 2.8)):
                mark.append(Prim(d=ellipse_d(cx + ox, oy, rx, ry), fill="#C97852", opacity=0.66))
            muzzle.append(Prim(d=f"{move(cx + 16, 130)} {cubic(cx + 30, 126, cx + ext - 4, 126, cx + ext, 136)} {cubic(cx + ext - 2, 148, cx + 22, 151, cx + 12, 142)} {quad(cx + 12, 134, cx + 16, 130)} Z", fill=s.fur_secondary, opacity=0.90))
            if is_3q:
                eyes.extend(_eye(cx - 1, 108, 6.8, blush=(cx - 10, 122, 6.6)))
                eyes.extend(_eye(cx + 22, 108, 6.2, 0.72))
            else:
                eyes.extend(_eye(cx + 14, 108, 6.8, 0.90, blush=(cx + 5, 122, 6.2)))

    elif sid == "ankylosaurus":
        # BROAD LOW WEDGE ARMORED SKULL with shaded ivory cheek horns & beveled osteoderm plates!
        plate_lo = shift_hex(s.fur_primary, -0.22)
        plate_hi = shift_hex(s.fur_primary, 0.22)
        horn_g = lin_grad(cx - 56, 76, cx + 56, 148, "#F8F1E2", "#DFCCA8", "#BC9F76")
        if is_f or is_b:
            for side in (-1, 1):
                back.append(Prim(d=f"{move(cx + side * 34, 86)} {line(cx + side * 56, 76)} {line(cx + side * 42, 104)} Z", grad=horn_g))
                back.append(Prim(d=f"{move(cx + side * 36, 126)} {line(cx + side * 58, 138)} {line(cx + side * 38, 146)} Z", grad=horn_g))
            head.append(Prim(d=f"{move(cx, 78)} {cubic(cx + 38, 78, cx + 48, 96, cx + 46, 126)} {cubic(cx + 42, 150, cx + 22, 160, cx, 160)} {cubic(cx - 22, 160, cx - 42, 150, cx - 46, 126)} {cubic(cx - 48, 96, cx - 38, 78, cx, 78)} Z", grad=_head_grad(s, cx - 46, 78, cx + 46, 160)))
            plates_fb = (
                ((-18, 92, 8.2, 4.6), (0, 88, 8.8, 4.8), (18, 92, 8.2, 4.6), (-10, 102, 7.2, 4.0), (10, 102, 7.2, 4.0))
                if is_f else
                ((-18, 92, 8.4, 4.8), (0, 88, 9.0, 4.8), (18, 92, 8.4, 4.8), (-14, 110, 7.8, 4.4), (14, 110, 7.8, 4.4), (0, 118, 8.2, 4.4), (-16, 132, 7.4, 4.2), (16, 132, 7.4, 4.2))
            )
            for ox, oy, rx_o, ry_o in plates_fb:
                mark.append(Prim(d=ellipse_d(cx + ox, oy, rx_o, ry_o), fill=plate_lo, opacity=0.78))
                mark.append(Prim(d=ellipse_d(cx + ox - 0.8, oy - 0.8, rx_o * 0.62, ry_o * 0.56), fill=plate_hi, opacity=0.45))
            if is_b:
                mark.append(Prim(d=f"{move(cx - 30, 153)} {quad(cx, 161, cx + 30, 153)} {line(cx + 26, 158)} {quad(cx, 164, cx - 26, 158)} Z", fill="#352233", opacity=0.18))
            if is_f:
                eyes.extend(_eye(cx - 21, 118, 6.4, blush=(cx - 28, 132, 6.8)))
                eyes.extend(_eye(cx + 21, 118, 6.4, blush=(cx + 28, 132, 6.8)))
                muzzle.append(Prim(d=f"{move(cx - 14, 134)} {quad(cx, 128, cx + 14, 134)} {quad(cx + 12, 156, cx, 160)} {quad(cx - 12, 156, cx - 14, 134)} Z", grad=lin_grad(cx - 14, 130, cx + 14, 160, shift_hex(s.fur_secondary, 0.08), s.fur_secondary, shift_hex(s.fur_secondary, -0.14))))
                muzzle.append(Prim(d=ellipse_d(cx - 5, 136, 2.4, 1.8), fill=s.nose_color))
                muzzle.append(Prim(d=ellipse_d(cx + 5, 136, 2.4, 1.8), fill=s.nose_color))
        else:
            ext = 52.0 if is_p else 42.0
            # Rear armored triangular squamosal & cheek horns with ivory shading!
            back.append(Prim(d=f"{move(cx - 18, 88)} {line(cx - 46, 80)} {line(cx - 24, 108)} Z", grad=lin_grad(cx - 46, 80, cx - 18, 106, "#F8F1E2", "#C9B08A")))
            back.append(Prim(d=f"{move(cx - 16, 128)} {line(cx - 44, 142)} {line(cx - 18, 150)} Z", grad=lin_grad(cx - 44, 142, cx - 16, 138, "#F8F1E2", "#C9B08A")))
            head.append(Prim(
                d=f"{move(cx - 22, 86)} {quad(cx + 12, 82, cx + 32, 98)} {cubic(cx + ext, 108, cx + ext + 4, 124, cx + ext - 2, 142)} {cubic(cx + 30, 156, cx - 12, 158, cx - 28, 144)} {cubic(cx - 38, 128, cx - 36, 98, cx - 22, 86)} Z",
                grad=_head_grad(s, cx - 34, 84, cx + ext, 156),
            ))
            for ox, oy in ((-14, 96), (4, 94), (20, 102)):
                mark.append(Prim(d=tilted_ellipse_d(cx + ox, oy, 8.6, 4.4, 10), fill=plate_lo, opacity=0.78))
                mark.append(Prim(d=tilted_ellipse_d(cx + ox - 0.8, oy - 0.8, 5.2, 2.5, 10), fill=plate_hi, opacity=0.45))
            muzzle.append(Prim(d=f"{move(cx + ext - 14, 126)} {quad(cx + ext + 3, 126, cx + ext - 4, 146)} {line(cx + ext - 20, 148)} Z", fill=s.fur_secondary))
            muzzle.append(Prim(d=ellipse_d(cx + ext - 8, 126, 2.8, 2.0), fill=s.nose_color))
            if is_3q:
                eyes.extend(_eye(cx - 2, 118, 6.2, blush=(cx - 10, 131, 6.4)))
                eyes.extend(_eye(cx + 22, 118, 5.8, 0.72))
            else:
                eyes.extend(_eye(cx + 12, 118, 6.2, 0.90, blush=(cx + 3, 131, 6.2)))

    elif sid == "parasaurolophus":
        # UNBROKEN S-CURVE: swept-back tubular musical crest with terracotta racing stripe -> flared hadrosaur duck-bill!
        crest_lo = shift_hex(s.fur_primary, -0.22)
        hi_col = shift_hex(s.fur_primary, 0.22)
        if is_f or is_b:
            back.append(Prim(d=f"{move(cx - 10, 86)} {cubic(cx - 14, 42, cx + 14, 42, cx + 10, 86)} Z", grad=lin_grad(cx - 12, 42, cx + 12, 86, s.accent_secondary, s.fur_primary, crest_lo)))
            back.append(Prim(d=f"{move(cx - 3.6, 82)} {cubic(cx - 4.5, 52, cx + 4.5, 52, cx + 3.6, 82)} Z", fill=s.accent_primary, opacity=0.90))
            head.append(Prim(d=f"{move(cx, 72)} {cubic(cx + 30, 72, cx + 38, 102, cx + 34, 130)} {cubic(cx + 32, 146, cx + 20, 158, cx, 158)} {cubic(cx - 20, 158, cx - 32, 146, cx - 34, 130)} {cubic(cx - 38, 102, cx - 30, 72, cx, 72)} Z", grad=_head_grad(s, cx - 36, 72, cx + 36, 158)))
            mark.append(Prim(d=ellipse_d(cx - 8, 86, 15.0, 6.4), fill=hi_col, opacity=0.28))
            if is_b:
                mark.append(Prim(d=f"{move(cx - 4.2, 74)} {cubic(cx - 4.8, 104, cx - 4.0, 134, cx - 3.2, 150)} {line(cx + 3.2, 150)} {cubic(cx + 4.0, 134, cx + 4.8, 104, cx + 4.2, 74)} Z", fill=s.accent_primary, opacity=0.78))
                mark.append(Prim(d=f"{move(cx - 24, 152)} {quad(cx, 160, cx + 24, 152)} {line(cx + 21, 157)} {quad(cx, 163, cx - 21, 157)} Z", fill="#352233", opacity=0.18))
            if is_f:
                eyes.extend(_eye(cx - 18, 110, 6.6, blush=(cx - 25, 124, 6.8)))
                eyes.extend(_eye(cx + 18, 110, 6.6, blush=(cx + 25, 124, 6.8)))
                muzzle.append(Prim(d=f"{move(cx - 16, 130)} {quad(cx, 124, cx + 16, 130)} {cubic(cx + 22, 146, cx + 14, 158, cx, 158)} {cubic(cx - 14, 158, cx - 22, 146, cx - 16, 130)} Z", grad=lin_grad(cx - 16, 126, cx + 16, 158, shift_hex(s.fur_secondary, 0.06), s.fur_secondary, shift_hex(s.fur_secondary, -0.12))))
                muzzle.append(Prim(d=ellipse_d(cx - 6, 134, 2.4, 1.8), fill=s.nose_color))
                muzzle.append(Prim(d=ellipse_d(cx + 6, 134, 2.4, 1.8), fill=s.nose_color))
        else:
            ext = 58.0 if is_p else 46.0
            sh = -4.0 if is_3q else -8.0
            # Sleek horizontal-swept hollow trumpet crest (continuous brow-to-crest arc, ZERO rabbit-ear angle!)
            head.append(Prim(
                d=f"{move(cx + ext - 2, 126)} {cubic(cx + ext + 6, 136, cx + ext, 148, cx + ext - 12, 148)} {cubic(cx + 28, 152, cx + 8, 158, cx - 14, 156)} {cubic(cx - 30, 150, cx - 32, 114, cx - 18 + sh, 96)} {cubic(cx - 46 + sh, 90, cx - 72 + sh, 92, cx - 78 + sh, 79)} {cubic(cx - 82 + sh, 66, cx - 44 + sh, 60, cx + 6, 78)} {cubic(cx + 24, 88, cx + 40, 112, cx + ext - 2, 126)} Z",
                grad=_head_grad(s, cx - 78, 62, cx + ext, 156),
            ))
            # Bold terracotta racing stripe + sunlit ochre upper ridge running along the tubular crest!
            mark.append(Prim(d=f"{move(cx - 72 + sh, 76)} {cubic(cx - 44 + sh, 69, cx - 14, 73, cx + 10, 88)} {cubic(cx - 12, 80, cx - 42 + sh, 79, cx - 69 + sh, 84)} Z", fill=s.accent_primary, opacity=0.92))
            mark.append(Prim(d=f"{move(cx - 66 + sh, 71)} {cubic(cx - 40 + sh, 65, cx - 16, 68, cx + 4, 80)} {cubic(cx - 16, 72, cx - 40 + sh, 70, cx - 65 + sh, 74)} Z", fill=s.accent_secondary, opacity=0.72))
            # Flared cream duck-bill!
            muzzle.append(Prim(d=f"{move(cx + 22, 126)} {quad(cx + ext + 2, 124, cx + ext - 2, 142)} {cubic(cx + 38, 152, cx + 18, 152, cx + 22, 126)} Z", fill=s.fur_secondary, opacity=0.92))
            muzzle.append(Prim(d=ellipse_d(cx + ext - 10, 128, 3.0, 2.0), fill=s.nose_color))
            if is_3q:
                eyes.extend(_eye(cx - 1, 108, 6.6, blush=(cx - 9, 122, 6.6)))
                eyes.extend(_eye(cx + 22, 108, 6.1, 0.72))
            else:
                eyes.extend(_eye(cx + 14, 108, 6.6, 0.90, blush=(cx + 5, 122, 6.2)))


    else:
        return False
    return True
