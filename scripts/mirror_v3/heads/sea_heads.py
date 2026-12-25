"""Mirror v4 sea creature zoological head builders."""

from __future__ import annotations

import math

from ..geometry import cubic, ellipse_d, line, move, quad, tilted_ellipse_d
from ..negspace_jaws import two_plane_split_beak
from ..schema import Prim, lin_grad, rad_grad, shift_hex
from ..species_registry import SpeciesSpec
from .common import _artichoke_scale_group, _eye, _feathery_gill_stalk, _head_grad, _narwhal_tusk, _stego_plate


def add_sea_head_layers(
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
    if sid == "narwhal":
        # Rounded protruding cetacean MELON forehead + Arctic mottled spots + helical ivory tusk!
        if is_f or is_b:
            back.extend(_narwhal_tusk(cx, 72.0, cx, 18.0))
            head.append(Prim(d=f"{move(cx, 66)} {cubic(cx + 36, 66, cx + 48, 96, cx + 46, 128)} {cubic(cx + 44, 152, cx + 26, 162, cx, 162)} {cubic(cx - 26, 162, cx - 44, 152, cx - 46, 128)} {cubic(cx - 48, 96, cx - 36, 66, cx, 66)} Z", grad=_head_grad(s, cx - 46, 66, cx + 46, 162)))
            mark.append(Prim(d=ellipse_d(cx - 10, 82, 20.0, 9.0), fill=shift_hex(s.fur_primary, 0.24), opacity=0.34))
            spots_n = ((-20, 86, 5.2, 3.6), (18, 82, 4.8, 3.4), (24, 96, 3.8, 2.8), (-26, 100, 3.6, 2.6)) if is_f else ((-18, 90, 6.0, 3.8), (16, 86, 5.2, 3.4), (-6, 108, 6.4, 3.8), (20, 114, 4.8, 3.2), (-22, 128, 4.5, 3.0))
            for ox, oy, rx_n, ry_n in spots_n:
                mark.append(Prim(d=ellipse_d(cx + ox, oy, rx_n, ry_n), fill="#B8CFD9", opacity=0.38))
            if is_f:
                eyes.extend(_eye(cx - 22, 118, 6.8, blush=(cx - 29, 132, 7.6)))
                eyes.extend(_eye(cx + 22, 118, 6.8, blush=(cx + 29, 132, 7.6)))
        else:
            tx = cx + (46.0 if is_p else 38.0)
            back.extend(_narwhal_tusk(tx - 16, 86.0, tx + 42, 32.0))
            head.append(Prim(
                d=f"{move(cx - 12, 68)} {cubic(cx + 24, 62, cx + 52, 84, cx + 50, 118)} {cubic(cx + 49, 138, cx + 40, 152, cx + 24, 158)} {cubic(cx + 8, 162, cx - 22, 162, cx - 34, 144)} {cubic(cx - 42, 124, cx - 38, 78, cx - 12, 68)} Z",
                grad=_head_grad(s, cx - 36, 66, cx + 50, 160),
            ))
            mark.append(Prim(d=tilted_ellipse_d(cx - 8, 82, 20.0, 9.0, -14), fill=shift_hex(s.fur_primary, 0.24), opacity=0.34))
            for ox, oy, rx_n, ry_n in ((-18, 92, 5.4, 3.6), (-4, 84, 4.6, 3.2), (-24, 114, 4.8, 3.2), (10, 96, 3.8, 2.8)):
                mark.append(Prim(d=ellipse_d(cx + ox, oy, rx_n, ry_n), fill="#B8CFD9", opacity=0.36))
            # Smooth rounded cream belly-chin curve tucked gently beneath the smiling jaw!
            muzzle.append(Prim(
                d=f"{move(cx - 10, 146)} {cubic(cx + 8, 142, cx + 28, 141, cx + 41, 139)} {cubic(cx + 38, 152, cx + 16, 162, cx - 6, 158)} {cubic(cx - 18, 156, cx - 22, 149, cx - 10, 146)} Z",
                grad=lin_grad(cx - 14, 139, cx + 40, 160, "#F8F3EA", s.fur_secondary, "#CBD2D6"),
                opacity=0.88,
            ))
            if is_3q:
                eyes.extend(_eye(cx - 2, 116, 6.6, blush=(cx - 10, 130, 7.2)))
                eyes.extend(_eye(cx + 26, 116, 6.1, 0.72))
            else:
                eyes.extend(_eye(cx + 16, 116, 6.6, 0.90, blush=(cx + 8, 130, 6.8)))

    elif sid == "blue_whale":
        # Smooth broad cetacean dome + dappled sea-mist mottling + sleek rostrum + ventral pleats!
        if is_f or is_b:
            head.append(Prim(d=f"{move(cx, 68)} {cubic(cx + 44, 68, cx + 54, 98, cx + 50, 132)} {cubic(cx + 46, 154, cx + 28, 162, cx, 162)} {cubic(cx - 28, 162, cx - 46, 154, cx - 50, 132)} {cubic(cx - 54, 98, cx - 44, 68, cx, 68)} Z", grad=_head_grad(s, cx - 50, 68, cx + 50, 162)))
            mark.append(Prim(d=ellipse_d(cx - 12, 84, 22.0, 9.5), fill="#8CB2CC", opacity=0.30))
            mottles = ((-24, 92, 5.4, 3.4), (20, 88, 5.0, 3.2), (28, 102, 3.8, 2.6)) if is_f else ((-20, 94, 6.2, 3.8), (18, 90, 5.4, 3.4), (-4, 114, 6.8, 4.0), (22, 122, 4.8, 3.2), (-22, 134, 4.6, 3.0))
            for ox, oy, rx_m, ry_m in mottles:
                mark.append(Prim(d=ellipse_d(cx + ox, oy, rx_m, ry_m), fill="#9CC0D6", opacity=0.32))
            if is_f:
                eyes.extend(_eye(cx - 26, 114, 6.2, blush=(cx - 32, 126, 7.2)))
                eyes.extend(_eye(cx + 26, 114, 6.2, blush=(cx + 32, 126, 7.2)))
                # Gentle curved cream throat patch with delicate HORIZONTAL ventral pleats BELOW the smile!
                muzzle.append(Prim(d=f"{move(cx - 32, 144)} {quad(cx, 148, cx + 32, 144)} {cubic(cx + 28, 158, cx + 14, 162, cx, 162)} {cubic(cx - 14, 162, cx - 28, 158, cx - 32, 144)} Z", fill=s.fur_secondary, opacity=0.92))
                for py, hw in ((149.5, 22), (154.0, 17), (158.0, 11)):
                    muzzle.append(Prim(d=f"{move(cx - hw, py)} {quad(cx, py + 2.2, cx + hw, py)}", stroke="#8CA0B2", sw=1.25, opacity=0.58))
        else:
            ext = 60.0 if is_p else 48.0
            head.append(Prim(
                d=f"{move(cx - 16, 74)} {cubic(cx + 16, 72, cx + 38, 86, cx + ext, 114)} {cubic(cx + ext + 6, 120, cx + ext + 4, 138, cx + ext - 10, 146)} {cubic(cx + 30, 158, cx - 4, 162, cx - 28, 154)} {cubic(cx - 44, 138, cx - 44, 86, cx - 16, 74)} Z",
                grad=_head_grad(s, cx - 40, 72, cx + ext, 160),
            ))
            mark.append(Prim(d=tilted_ellipse_d(cx - 10, 86, 22.0, 9.0, -10), fill="#8CB2CC", opacity=0.30))
            for ox, oy, rx_m, ry_m in ((-20, 98, 5.6, 3.4), (-2, 88, 4.8, 3.0), (-26, 120, 4.8, 3.0), (14, 98, 4.0, 2.6)):
                mark.append(Prim(d=ellipse_d(cx + ox, oy, rx_m, ry_m), fill="#9CC0D6", opacity=0.32))
            j_end = cx + ext - 8
            muzzle.append(Prim(d=f"{move(cx - 24, 136)} {cubic(cx - 4, 132, cx + 22, 132, j_end, 134)} {cubic(j_end - 8, 150, cx + 14, 159, cx - 20, 155)} {cubic(cx - 32, 150, cx - 32, 140, cx - 24, 136)} Z", fill=s.fur_secondary, opacity=0.95))
            for py in (140.0, 145.5, 150.5):
                muzzle.append(Prim(d=f"{move(cx - 18, py)} {quad(cx + 14, py + 2.5, j_end - 14, py - 0.5)}", stroke="#8CA0B2", sw=1.35, opacity=0.60))
            if is_3q:
                eyes.extend(_eye(cx - 4, 116, 5.8, blush=(cx - 12, 128, 6.8)))
                eyes.extend(_eye(cx + 22, 116, 5.4, 0.72))
            else:
                eyes.extend(_eye(cx + 6, 116, 5.8, 0.90, blush=(cx - 2, 128, 6.6)))

    elif sid == "atlantic_puffin":
        # Crisp white facial disk + kohl eye-streaks + perspective-coherent striped puffin beak!
        head.append(Prim(d=f"{move(cx, 66)} {cubic(cx + 34, 66, cx + 44, 96, cx + 42, 126)} {cubic(cx + 38, 148, cx + 22, 158, cx, 158)} {cubic(cx - 22, 158, cx - 38, 148, cx - 42, 126)} {cubic(cx - 44, 96, cx - 34, 66, cx, 66)} Z", grad=_head_grad(s, cx - 42, 66, cx + 42, 158)))
        if is_b:
            mark.append(Prim(d=ellipse_d(cx - 8, 84, 18.0, 9.0), fill="#56637D", opacity=0.36))
            mark.append(Prim(d=ellipse_d(cx, 152, 22.0, 4.2), fill="#212938", opacity=0.20))
        elif is_f:
            mark.append(Prim(d=ellipse_d(cx, 118, 30, 26), fill="#F7F2E8"))
            # Iconic subtle dark puffin kohl eye-streaks!
            for side in (-1, 1):
                mark.append(Prim(d=f"{move(cx + side * 14, 108)} {line(cx + side * 27, 105)} {line(cx + side * 26, 111)} Z", fill="#3A455B", opacity=0.72))
            eyes.extend(_eye(cx - 17, 110, 6.2))
            eyes.extend(_eye(cx + 17, 110, 6.2))
            # Symmetrical FRONT-facing diamond/wedge striped puffin beak (zero sideways tilt!)
            muzzle.append(Prim(d=f"{move(cx, 114)} {cubic(cx + 12, 115, cx + 16, 126, cx, 138)} {cubic(cx - 16, 126, cx - 12, 115, cx, 114)} Z", fill="#C95E44"))
            muzzle.append(Prim(d=f"{move(cx - 11, 117)} {quad(cx, 114, cx + 11, 117)} {quad(cx, 122, cx - 11, 117)} Z", fill="#475975"))
            muzzle.append(Prim(d=f"{move(cx - 8, 124)} {quad(cx, 120, cx + 8, 124)} {quad(cx, 126.5, cx - 8, 124)} Z", fill="#F2E7D5", opacity=0.92))
            for side in (-1, 1):
                muzzle.append(Prim(d=ellipse_d(cx + side * 10.5, 127.0, 3.0, 4.4), fill="#E5BE52"))
        elif is_3q or is_p:
            # Flush cream facial disk right up to the beak base + iconic trailing eye-streak!
            if is_3q:
                mark.append(Prim(d=ellipse_d(cx + 15, 117, 28, 25), fill="#F7F2E8"))
                mark.append(Prim(d=f"{move(cx - 3, 108)} {line(cx - 14, 106)} {line(cx - 13, 111)} Z", fill="#3A455B", opacity=0.72))
                eyes.extend(_eye(cx - 1, 108, 6.2))
                eyes.extend(_eye(cx + 22, 108, 5.8, 0.72))
            else:
                mark.append(Prim(d=f"{move(cx - 2, 92)} {cubic(cx + 24, 88, cx + 44, 102, cx + 43, 122)} {cubic(cx + 40, 142, cx + 16, 146, cx - 2, 136)} {cubic(cx - 12, 122, cx - 12, 102, cx - 2, 92)} Z", fill="#F7F2E8"))
                mark.append(Prim(d=f"{move(cx + 12, 108)} {line(cx, 106)} {line(cx + 1, 111)} Z", fill="#3A455B", opacity=0.72))
                eyes.extend(_eye(cx + 14, 108, 6.2, 0.90))
            bx = cx + (32.0 if is_p else 22.0)
            btip = bx + (34.0 if is_p else 28.0)
            # Two-plane split parrot puffin beak with real transparent negative-space gap!
            gap = 5.0 if expr == "laughing_crinkle" else (3.6 if expr == "surprised_oh" else 1.5)
            hdrop = 4.2 if expr == "laughing_crinkle" else (2.8 if expr == "surprised_oh" else 0.0)
            if expr in ("laughing_crinkle", "surprised_oh"):
                muzzle.append(Prim(d=f"{move(bx - 4, 123)} {line(btip - 2, 124)} {line(btip - 4, 126 + gap)} {line(bx - 4, 128 + hdrop)} Z", fill="#542232"))
                muzzle.append(Prim(d=f"{move(bx + 2, 126 + hdrop * 0.4)} {quad(bx + 14, 125 + gap * 0.5, btip - 8, 126 + gap * 0.8)} {quad(bx + 12, 128 + gap, bx + 2, 127 + hdrop * 0.8)} Z", fill="#DF7876"))
            # Upper mandible (cobalt base + ochre/cream/vermilion ribbed upper bill!)
            muzzle.append(Prim(d=f"{move(bx - 6, 106)} {cubic(bx + 18, 104, btip + 4, 114, btip, 124 - gap * 0.35)} {line(bx - 6, 124 - gap * 0.35)} Z", fill="#C95E44"))
            muzzle.append(Prim(d=f"{move(bx - 6, 106)} {line(bx + 8, 106)} {line(bx + 8, 124 - gap * 0.35)} {line(bx - 6, 124 - gap * 0.35)} Z", fill="#475975"))
            muzzle.append(Prim(d=f"{move(bx + 10, 106)} {line(bx + 13, 106)} {line(bx + 13, 124 - gap * 0.35)} {line(bx + 10, 124 - gap * 0.35)} Z", fill="#DFAE62"))
            muzzle.append(Prim(d=f"{move(bx + 17, 109)} {line(bx + 19.5, 109)} {line(bx + 19.5, 124 - gap * 0.35)} {line(bx + 17, 124 - gap * 0.35)} Z", fill="#F2E7D5"))
            # Shaded lower mandible separated by crisp REAL NEGATIVE SPACE!
            ly0 = 124 + gap * 0.65 + hdrop * 0.35
            muzzle.append(Prim(d=f"{move(bx - 5, ly0)} {line(btip - 2, 124 + gap * 0.65)} {quad(bx + 16, ly0 + 13, bx - 5, ly0 + 11)} Z", fill="#A64833"))
            muzzle.append(Prim(d=f"{move(bx - 5, ly0)} {line(bx + 8, ly0)} {line(bx + 8, ly0 + 11)} {line(bx - 5, ly0 + 11)} Z", fill="#35445A"))
            muzzle.append(Prim(d=f"{move(bx + 10, ly0)} {line(bx + 13, ly0)} {line(bx + 13, ly0 + 10)} {line(bx + 10, ly0 + 10)} Z", fill="#B88E4A"))
            muzzle.append(Prim(d=ellipse_d(bx - 4, 125 + hdrop * 0.25, 4.0, 5.8), fill="#E5BE52"))

    elif sid == "sea_turtle":
        # Domed reptilian brow + curved chelonian beak + olive-gold cheek scute tiles!
        if is_f or is_b:
            head.append(Prim(d=f"{move(cx, 70)} {cubic(cx + 36, 70, cx + 44, 98, cx + 42, 128)} {cubic(cx + 38, 148, cx + 22, 158, cx, 158)} {cubic(cx - 22, 158, cx - 38, 148, cx - 42, 128)} {cubic(cx - 44, 98, cx - 36, 70, cx, 70)} Z", grad=_head_grad(s, cx - 42, 70, cx + 42, 158)))
            mark.append(Prim(d=ellipse_d(cx - 8, 86, 18.0, 8.5), fill=shift_hex(s.fur_primary, 0.20), opacity=0.30))
            if is_f:
                for side in (-1, 1):
                    for ox, oy, rx_s, ry_s in ((30, 120, 5.2, 4.0), (26, 132, 4.2, 3.2)):
                        mark.append(Prim(d=ellipse_d(cx + side * ox, oy, rx_s, ry_s), fill="#9E8B4A", opacity=0.45))
                eyes.extend(_eye(cx - 19, 114, 6.6))
                eyes.extend(_eye(cx + 19, 114, 6.6))
            else:
                for ox, oy, rx_s, ry_s in ((-16, 102, 5.6, 4.2), (16, 104, 5.2, 3.8), (0, 120, 6.4, 4.6)):
                    mark.append(Prim(d=ellipse_d(cx + ox, oy, rx_s, ry_s), fill="#9E8B4A", opacity=0.34))
        else:
            ext = 52.0 if is_p else 42.0
            head.append(Prim(
                d=f"{move(cx - 14, 72)} {cubic(cx + 18, 70, cx + 36, 92, cx + ext - 4, 118)} {cubic(cx + ext + 4, 126, cx + ext, 142, cx + ext - 12, 146)} {cubic(cx + 22, 154, cx - 10, 158, cx - 28, 148)} {cubic(cx - 40, 132, cx - 38, 86, cx - 14, 72)} Z",
                grad=_head_grad(s, cx - 38, 70, cx + ext, 156),
            ))
            # Subtle olive-amber cheek scute tiles behind the eye!
            for ox, oy, rx, ry in ((-16, 120, 7.0, 5.2), (-6, 130, 6.0, 4.6), (-18, 134, 5.4, 4.0)):
                mark.append(Prim(d=ellipse_d(cx + ox, oy, rx, ry), fill="#9E8B4A", opacity=0.45))
            # Friendly gently hooked chelonian beak tinted cohesively to sage-olive!
            muzzle.append(Prim(d=f"{move(cx + 22, 136)} {quad(cx + ext - 6, 135, cx + ext, 139)} {quad(cx + 32, 150, cx + 20, 145)} Z", fill="#8E9E76", opacity=0.72))
            muzzle.append(Prim(d=ellipse_d(cx + ext - 10, 123, 2.5, 1.8), fill=s.nose_color))
            if is_3q:
                eyes.extend(_eye(cx - 1, 112, 6.6))
                eyes.extend(_eye(cx + 22, 112, 6.1, 0.72))
            else:
                eyes.extend(_eye(cx + 14, 112, 6.6, 0.90))

    elif sid == "axolotl":
        # WIDE flattened smiling salamander head + 3 layered FEATHERY coral gill stalks with fronds!
        gill_specs = [
            ((-36, 108, -76, 86, -1, 1.0), (-38, 120, -82, 120, -1, 1.0), (-36, 132, -74, 148, -1, 1.0)),
            ((36, 108, 76, 86, 1, 1.0), (38, 120, 82, 120, 1, 1.0), (36, 132, 74, 148, 1, 1.0)),
        ]
        if is_f or is_b:
            for side_set in gill_specs:
                for g in side_set:
                    back.extend(_feathery_gill_stalk(cx + g[0], g[1], cx + g[2], g[3], g[4], g[5]))
            # Wide gently flattened salamander head with luminous sunlit dome sheen!
            head.append(Prim(d=f"{move(cx, 80)} {cubic(cx + 42, 80, cx + 54, 104, cx + 52, 128)} {cubic(cx + 48, 148, cx + 28, 156, cx, 156)} {cubic(cx - 28, 156, cx - 48, 148, cx - 52, 128)} {cubic(cx - 54, 104, cx - 42, 80, cx, 80)} Z", grad=_head_grad(s, cx - 52, 80, cx + 52, 156)))
            mark.append(Prim(d=ellipse_d(cx - 10, 96, 22.0, 9.0), fill="#FCE6EA", opacity=0.38))
            if is_b:
                mark.append(Prim(d=ellipse_d(cx, 149, 26.0, 4.8), fill="#B86B78", opacity=0.20))
            if is_f:
                eyes.extend(_eye(cx - 24, 118, 6.0, blush=(cx - 32, 132, 7.6)))
                eyes.extend(_eye(cx + 24, 118, 6.0, blush=(cx + 32, 132, 7.6)))
        else:
            for g in gill_specs[0]:
                back.extend(_feathery_gill_stalk(cx + g[0] - (6 if is_p else 2), g[1], cx + g[2] - (4 if is_p else 0), g[3], -1, 1.0))
            if is_3q:
                for g in gill_specs[1]:
                    back.extend(_feathery_gill_stalk(cx + g[0] - 8, g[1], cx + g[2] - 12, g[3], 1, 0.72))
            ext = 52.0 if is_p else 44.0
            # Flattened wide smiling salamander profile tapering gently forward!
            head.append(Prim(
                d=f"{move(cx - 16, 84)} {cubic(cx + 16, 84, cx + 42, 98, cx + ext, 122)} {cubic(cx + ext + 2, 134, cx + ext - 8, 148, cx + 24, 153)} {cubic(cx + 4, 156, cx - 28, 154, cx - 38, 140)} {cubic(cx - 46, 120, cx - 38, 86, cx - 16, 84)} Z",
                grad=_head_grad(s, cx - 42, 84, cx + ext, 154),
            ))
            mark.append(Prim(d=tilted_ellipse_d(cx - 8, 97, 20.0, 8.5, -10), fill="#FCE6EA", opacity=0.38))
            if is_3q:
                eyes.extend(_eye(cx - 2, 116, 6.0, blush=(cx - 12, 130, 7.2)))
                eyes.extend(_eye(cx + 26, 116, 5.6, 0.72))
            else:
                eyes.extend(_eye(cx + 16, 116, 6.0, 0.90, blush=(cx + 6, 130, 7.0)))

    elif sid == "octopus":
        # Bulbous teardrop cephalopod MANTLE DOME with painterly coral spots & soft rim sheen!
        if is_f or is_b:
            head.append(Prim(d=f"{move(cx, 54)} {cubic(cx + 44, 54, cx + 52, 92, cx + 44, 126)} {cubic(cx + 38, 148, cx + 22, 158, cx, 158)} {cubic(cx - 22, 158, cx - 38, 148, cx - 44, 126)} {cubic(cx - 52, 92, cx - 44, 54, cx, 54)} Z", grad=_head_grad(s, cx - 48, 54, cx + 48, 158)))
            mark.append(Prim(d=ellipse_d(cx - 12, 72, 22.0, 9.5), fill=shift_hex(s.fur_primary, 0.24), opacity=0.34))
            spots = ((-20, 78, 6.2), (18, 72, 7.0), (26, 94, 4.4), (-28, 96, 4.0)) if is_f else ((-18, 86, 6.4), (16, 78, 5.8), (24, 108, 4.8), (-12, 118, 4.2))
            for ox, oy, r in spots:
                mark.append(Prim(d=ellipse_d(cx + ox, oy, r, r * 0.82), grad=rad_grad(cx + ox - r * 0.2, oy - r * 0.2, r + 1.0, (0.0, "#F5D4CA", 0.82), (0.72, "#E8B0A0", 0.65), (1.0, "#C46B56", 0.0))))
            if is_f:
                eyes.extend(_eye(cx - 18, 122, 6.8, blush=(cx - 26, 136, 7.4)))
                eyes.extend(_eye(cx + 18, 122, 6.8, blush=(cx + 26, 136, 7.4)))
        else:
            # Tilted bulbous mantle dome leaning expressively backward with subtle siphon curve!
            head.append(Prim(
                d=f"{move(cx - 20, 56)} {cubic(cx + 22, 46, cx + 44, 78, cx + 46, 118)} {cubic(cx + 48, 138, cx + 36, 154, cx + 10, 158)} {cubic(cx - 18, 160, cx - 42, 146, cx - 48, 122)} {cubic(cx - 54, 88, cx - 44, 62, cx - 20, 56)} Z",
                grad=_head_grad(s, cx - 50, 52, cx + 48, 158),
            ))
            back.append(Prim(d=f"{move(cx - 32, 138)} {cubic(cx - 42, 140, cx - 42, 148, cx - 31, 149)} Z", fill=shift_hex(s.fur_primary, -0.14), opacity=0.78))
            mark.append(Prim(d=tilted_ellipse_d(cx - 18, 72, 20.0, 9.0, -18), fill=shift_hex(s.fur_primary, 0.24), opacity=0.34))
            for ox, oy, r in ((-22, 76, 6.0), (-4, 68, 7.0), (14, 84, 4.6), (-32, 98, 4.4)):
                mark.append(Prim(d=ellipse_d(cx + ox, oy, r, r * 0.82), grad=rad_grad(cx + ox - r * 0.2, oy - r * 0.2, r + 1.0, (0.0, "#F5D4CA", 0.82), (0.72, "#E8B0A0", 0.65), (1.0, "#C46B56", 0.0))))
            if is_3q:
                eyes.extend(_eye(cx - 2, 120, 6.8, blush=(cx - 12, 134, 7.0)))
                eyes.extend(_eye(cx + 24, 120, 6.2, 0.72))
            else:
                eyes.extend(_eye(cx + 16, 120, 6.8, 0.90, blush=(cx + 6, 134, 6.8)))


    else:
        return False
    return True
