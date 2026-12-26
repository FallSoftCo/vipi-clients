"""Mirror v4 land & sky zoological head builders."""

from __future__ import annotations

import math

from ..geometry import cubic, ellipse_d, line, move, quad, tilted_ellipse_d
from ..negspace_jaws import two_plane_split_beak
from ..schema import Prim, lin_grad, rad_grad, shift_hex
from ..species_registry import SpeciesSpec
from .common import _artichoke_scale_group, _eye, _feathery_gill_stalk, _head_grad, _narwhal_tusk, _stego_plate


def add_land_sky_head_layers(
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
    if sid == "alpaca":
        # CAMELID: banana-curved ears, high cloud-wool crown, concave nasal stop, slender downward muzzle, Y-cleft lip!
        ear_defs = [(-22, 30, -10, 1.0, True), (22, 30, 10, 1.0, True)] if is_f else (
            [(-22, 30, -10, 1.0, False), (22, 30, 10, 1.0, False)] if is_b else (
                [(-20, 32, -14, 1.0, True), (16, 39, 8, 0.78, False)] if is_3q else [(-16, 31, -18, 1.0, True)]
            )
        )
        front_ears: list[Prim] = []
        for dx, tip_y, lean, sc, is_front_ear in ear_defs:
            ex = cx + dx
            target = front_ears if is_front_ear else back
            target.append(Prim(
                d=f"{move(ex - 8 * sc, 78)} {cubic(ex - 11 * sc, 54, ex + lean * 0.5 - 6 * sc, tip_y + 10, ex + lean, tip_y)} {cubic(ex + lean + 6 * sc, tip_y + 8, ex + 10 * sc, 52, ex + 8 * sc, 78)} Z",
                grad=lin_grad(ex - 8, tip_y, ex + 8, 78, "#FAF6EE", "#E6DAC8", "#CAB89D"),
            ))
            target.append(Prim(
                d=f"{move(ex - 4 * sc, 70)} {cubic(ex - 5 * sc, 54, ex + lean - 2 * sc, tip_y + 14, ex + lean, tip_y + 9)} {cubic(ex + 5 * sc, 54, ex + 4 * sc, 70, ex - 4 * sc, 70)} Z",
                fill="#DEAE9F", opacity=0.72,
            ))
        if front_ears:
            # Expose near/front banana ears to v4_anatomy.py via special key on head builder return.
            mark.append(Prim(d="", fill="#00000000", bone_id="__alpaca_ears_marker__"))
            for ep in front_ears:
                mark.append(Prim(d=ep.d, fill=ep.fill, grad=ep.grad, opacity=ep.opacity, bone_id="__alpaca_front_ear__"))
        if is_f or is_b:
            # Narrow slender camelid skull framed by shaded layered cloud-wool cheek-ruff & topknot
            head.append(Prim(d=f"{move(cx, 72)} {cubic(cx + 34, 72, cx + 40, 104, cx + 32, 130)} {cubic(cx + 28, 148, cx + 18, 159, cx, 160)} {cubic(cx - 18, 159, cx - 28, 148, cx - 32, 130)} {cubic(cx - 40, 104, cx - 34, 72, cx, 72)} Z", grad=_head_grad(s, cx - 34, 72, cx + 34, 160)))
            puffs = ((-30, 118, 14, 17), (30, 118, 14, 17), (-22, 74, 18, 14), (0, 66, 22, 16), (22, 74, 18, 14))
            for ox, oy, rx, ry in puffs:
                mark.append(Prim(d=ellipse_d(cx + ox, oy + 2.4, rx, ry), fill="#DDD0BA", opacity=0.76))
                mark.append(Prim(d=ellipse_d(cx + ox, oy, rx * 0.94, ry * 0.92), fill="#FAF6EE"))
            if is_b:
                for ox, oy, rx_b, ry_b in ((-12, 108, 10.5, 9.0), (12, 106, 10.5, 9.0), (0, 124, 12.0, 9.5)):
                    mark.append(Prim(d=ellipse_d(cx + ox, oy + 1.8, rx_b, ry_b), fill="#DDD0BA", opacity=0.62))
                    mark.append(Prim(d=ellipse_d(cx + ox, oy, rx_b * 0.90, ry_b * 0.88), fill="#FAF6EE", opacity=0.88))
                mark.append(Prim(d=f"{move(cx - 22, 153)} {quad(cx, 160, cx + 22, 153)} {line(cx + 19, 158)} {quad(cx, 163, cx - 19, 158)} Z", fill="#352233", opacity=0.16))
            if is_f:
                eyes.extend(_eye(cx - 19, 112, 7.2, blush=(cx - 25, 128, 7.6)))
                eyes.extend(_eye(cx + 19, 112, 7.2, blush=(cx + 25, 128, 7.6)))
                # Slender vertical tapered muzzle + soft oat shadow + iconic Y-cleft camelid upper lip!
                muzzle.append(Prim(d=f"{move(cx - 13, 122)} {cubic(cx - 17, 136, cx - 13, 154, cx, 156)} {cubic(cx + 13, 154, cx + 17, 136, cx + 13, 122)} {quad(cx, 118, cx - 13, 122)} Z", grad=lin_grad(cx - 13, 120, cx + 13, 156, "#FCF8F1", "#EFE5D5", "#DED0B8")))
                muzzle.append(Prim(d=ellipse_d(cx - 5.2, 134, 2.5, 1.7), fill="#7A5A54"))
                muzzle.append(Prim(d=ellipse_d(cx + 5.2, 134, 2.5, 1.7), fill="#7A5A54"))
        else:
            # TRUE CAMELID PROFILE: shaded cloud-wool crown -> concave nasal stop -> downward-angled tapered muzzle!
            ext = 56.0 if is_p else 46.0
            head.append(Prim(
                d=f"{move(cx - 8, 72)} {cubic(cx + 16, 70, cx + 26, 86, cx + 28, 108)} {quad(cx + 38, 116, cx + ext, 128)} {cubic(cx + ext + 6, 136, cx + ext - 2, 150, cx + ext - 14, 151)} {cubic(cx + 30, 152, cx + 18, 159, cx - 4, 160)} {cubic(cx - 28, 159, cx - 34, 128, cx - 30, 96)} {cubic(cx - 28, 76, cx - 20, 72, cx - 8, 72)} Z",
                grad=_head_grad(s, cx - 30, 72, cx + ext, 160),
            ))
            # Fluffy cloud-wool crown & cheek ruff with oat shadow planes
            for ox, oy, rx, ry in ((-18, 76, 16, 14), (-2, 66, 20, 15), (14, 72, 15, 13), (-16, 114, 15, 18)):
                mark.append(Prim(d=ellipse_d(cx + ox, oy + 2.4, rx, ry), fill="#DDD0BA", opacity=0.76))
                mark.append(Prim(d=ellipse_d(cx + ox, oy, rx * 0.94, ry * 0.92), fill="#FAF6EE"))
            # Soft muzzle cream wash, slit nostril & Y-cleft lip at projecting tip!
            tip_x = cx + ext
            muzzle.append(Prim(d=f"{move(tip_x - 24, 126)} {quad(tip_x - 6, 122, tip_x + 2, 130)} {cubic(tip_x + 4, 139, tip_x - 4, 149, tip_x - 16, 150)} {quad(tip_x - 28, 148, tip_x - 24, 126)} Z", grad=lin_grad(tip_x - 24, 124, tip_x + 2, 150, "#FCF8F1", "#EFE5D5", "#DDD0B8")))
            muzzle.append(Prim(d=tilted_ellipse_d(tip_x - 5.5, 131, 3.2, 1.6, 22), fill="#7A5A54"))
            if is_3q:
                eyes.extend(_eye(cx - 1.0, 108, 7.2, blush=(cx - 9, 124, 7.4)))
                eyes.extend(_eye(cx + 22.0, 108, 6.8, 0.72))
            else:
                eyes.extend(_eye(cx + 15.0, 108, 7.0, 0.90, blush=(cx + 7, 124, 7.0)))

    elif sid == "flamingo":
        # Graceful small rounded cranium + symmetrical front bill + bent two-mandible split filter bill + crest sheen!
        crest_hi = shift_hex(s.fur_primary, 0.24)
        crest_lo = shift_hex(s.fur_primary, -0.20)
        head.append(Prim(d=f"{move(cx, 66)} {cubic(cx + 30, 66, cx + 38, 94, cx + 36, 124)} {cubic(cx + 34, 144, cx + 18, 154, cx, 154)} {cubic(cx - 18, 154, cx - 34, 144, cx - 36, 124)} {cubic(cx - 38, 94, cx - 30, 66, cx, 66)} Z", grad=_head_grad(s, cx - 36, 66, cx + 36, 154)))
        # Delicate salmon-coral crown tuft & sunlit sheen across all angles
        back.append(Prim(d=f"{move(cx - 8, 70)} {quad(cx - 4, 52, cx + 3, 60)} {quad(cx + 8, 54, cx + 9, 70)} Z", fill=crest_lo, opacity=0.86))
        mark.append(Prim(d=ellipse_d(cx - 8, 82, 16.0, 6.8), fill=crest_hi, opacity=0.34))
        if is_b:
            for ox, oy, rx_f, ry_f in ((-12, 102, 6.0, 10.5), (0, 96, 6.8, 12.0), (12, 102, 6.0, 10.5)):
                mark.append(Prim(d=ellipse_d(cx + ox, oy, rx_f, ry_f), fill=crest_lo, opacity=0.32))
            mark.append(Prim(d=f"{move(cx - 24, 148)} {quad(cx, 156, cx + 24, 148)} {line(cx + 21, 153)} {quad(cx, 159, cx - 21, 153)} Z", fill="#352233", opacity=0.18))
        if is_f:
            mark.append(Prim(d=ellipse_d(cx, 122, 22, 14), fill="#F7DCE0", opacity=0.72))
            eyes.extend(_eye(cx - 16, 108, 6.0, blush=(cx - 24, 121, 6.4)))
            eyes.extend(_eye(cx + 16, 108, 6.0, blush=(cx + 24, 121, 6.4)))
            # Symmetrical front-facing tapered blush-pink & jet-ink hooked flamingo bill!
            muzzle.append(Prim(d=f"{move(cx - 10, 118)} {quad(cx, 112, cx + 10, 118)} {cubic(cx + 11, 130, cx + 6, 141, cx, 147)} {cubic(cx - 6, 141, cx - 11, 130, cx - 10, 118)} Z", grad=lin_grad(cx - 10, 115, cx + 10, 140, "#FCECEE", "#EFC6CA")))
            muzzle.append(Prim(d=f"{move(cx - 8.2, 129)} {quad(cx, 127, cx + 8.2, 129)} {cubic(cx + 7.2, 138, cx + 3.4, 144, cx, 147)} {cubic(cx - 3.4, 144, cx - 7.2, 138, cx - 8.2, 129)} Z", fill="#32202E"))
        elif is_3q or is_p:
            if is_3q:
                mark.append(Prim(d=ellipse_d(cx + 12, 122, 20, 14), fill="#F7DCE0", opacity=0.72))
                eyes.extend(_eye(cx - 1, 108, 6.0, blush=(cx - 10, 121, 6.0)))
                eyes.extend(_eye(cx + 20, 108, 5.6, 0.72))
            else:
                mark.append(Prim(d=ellipse_d(cx + 20, 122, 18, 13), fill="#F7DCE0", opacity=0.72))
                eyes.extend(_eye(cx + 12, 108, 6.0, 0.90, blush=(cx + 3, 121, 6.0)))
            bx = cx + (30.0 if is_p else 22.0)
            knee_x = bx + (22.0 if is_p else 18.0)
            # Two-plane split kinked flamingo bill with REAL negative-space slit!
            gap = 4.6 if expr == "laughing_crinkle" else (3.2 if expr == "surprised_oh" else 1.4)
            # Upper mandible (sunlit blush proximal -> curved jet-ink tip)
            muzzle.append(Prim(d=f"{move(bx - 6, 114)} {cubic(bx + 12, 113, knee_x + 4, 116, knee_x + 4, 126)} {cubic(knee_x + 4, 134, knee_x + 1, 142, knee_x - 3, 147)} {line(knee_x - 4, 126 - gap * 0.4)} {line(bx - 6, 121 - gap * 0.3)} Z", fill="#F2D4D6"))
            muzzle.append(Prim(d=f"{move(knee_x - 3.5, 127)} {line(knee_x + 4, 126)} {cubic(knee_x + 4, 134, knee_x + 1, 142, knee_x - 3, 147)} Z", fill="#32202E"))
            # Lower mandible (shaded rose proximal -> dark plum tip) cleanly parallel to upper bill!
            if expr in ("laughing_crinkle", "surprised_oh"):
                muzzle.append(Prim(d=f"{move(bx - 5, 121)} {line(knee_x - 3.5, 126.5)} {line(knee_x - 5.5, 141 + gap)} {line(bx - 5, 127 + gap * 0.7)} Z", fill="#542232"))
            muzzle.append(Prim(d=f"{move(bx - 6, 121.6 + gap * 0.55)} {line(knee_x - 4.8, 126.8 + gap * 0.65)} {line(knee_x - 4.5, 146 + gap * 0.35)} {cubic(knee_x - 8.2, 138 + gap * 0.45, knee_x - 9.0, 130.5 + gap * 0.45, knee_x - 8.6, 127.8 + gap * 0.45)} {line(bx - 6, 126.4 + gap * 0.55)} Z", fill="#D9AEB4"))
            muzzle.append(Prim(d=f"{move(knee_x - 8.6, 128.4 + gap * 0.45)} {line(knee_x - 4.6, 127.4 + gap * 0.60)} {line(knee_x - 4.5, 146 + gap * 0.35)} {cubic(knee_x - 8.2, 138 + gap * 0.45, knee_x - 9.0, 130.5 + gap * 0.45, knee_x - 8.6, 128.4 + gap * 0.45)} Z", fill="#251722"))

    elif sid == "kingfisher":
        # Compact head + shaggy swept-back cobalt crest + symmetrical FRONT dagger & long split diving bill!
        crest_hi = "#4BA1AF"
        if is_f or is_b:
            back.append(Prim(d=f"{move(cx - 18, 70)} {quad(cx - 10, 44, cx, 58)} {quad(cx + 10, 40, cx + 18, 60)} {quad(cx + 24, 52, cx + 22, 72)} Z", grad=lin_grad(cx - 18, 42, cx + 22, 72, crest_hi, "#2A6572", "#1D4650")))
        else:
            back.append(Prim(d=f"{move(cx - 38, 68)} {quad(cx - 26, 44, cx - 10, 54)} {quad(cx + 2, 42, cx + 14, 64)} {line(cx - 30, 76)} Z", grad=lin_grad(cx - 36, 42, cx + 12, 74, crest_hi, "#2A6572", "#1D4650")))
        head.append(Prim(d=f"{move(cx, 66)} {cubic(cx + 32, 66, cx + 40, 96, cx + 38, 124)} {cubic(cx + 34, 144, cx + 20, 154, cx, 154)} {cubic(cx - 20, 154, cx - 34, 144, cx - 38, 124)} {cubic(cx - 40, 96, cx - 32, 66, cx, 66)} Z", grad=_head_grad(s, cx - 38, 66, cx + 38, 154)))
        mark.append(Prim(d=ellipse_d(cx - 8, 82, 16.0, 6.8), fill=crest_hi, opacity=0.32))
        if is_b:
            for ox, oy in ((-14, 92), (12, 90), (-4, 108), (16, 114), (-16, 122)):
                mark.append(Prim(d=ellipse_d(cx + ox, oy, 3.8, 2.4), fill="#7BC8D2", opacity=0.45))
            mark.append(Prim(d=f"{move(cx - 24, 146)} {quad(cx, 156, cx + 24, 146)} {line(cx + 20, 153)} {quad(cx, 159, cx - 20, 153)} Z", fill="#F6EFE2", opacity=0.82))
        if is_f:
            mark.append(Prim(d=ellipse_d(cx, 144, 24, 14), fill="#F6EFE2"))
            mark.append(Prim(d=ellipse_d(cx - 26, 122, 10, 8), fill="#D67C46", opacity=0.90))
            mark.append(Prim(d=ellipse_d(cx + 26, 122, 10, 8), fill="#D67C46", opacity=0.90))
            eyes.extend(_eye(cx - 16, 108, 6.0))
            eyes.extend(_eye(cx + 16, 108, 6.0))
            # Symmetrical front-facing tapered diamond diving dagger beak (slate top + dark bottom)!
            muzzle.append(Prim(d=f"{move(cx - 10, 121)} {line(cx, 114)} {line(cx + 10, 121)} {line(cx, 124)} Z", fill="#4D5C7A"))
            muzzle.append(Prim(d=f"{move(cx - 10, 121)} {line(cx, 124)} {line(cx + 10, 121)} {line(cx, 138)} Z", fill="#242C3D"))
        elif is_3q or is_p:
            if is_3q:
                mark.append(Prim(d=ellipse_d(cx + 14, 144, 22, 13), fill="#F6EFE2"))
                mark.append(Prim(d=ellipse_d(cx - 18, 122, 10.5, 8.2), fill="#D67C46", opacity=0.92))
                eyes.extend(_eye(cx - 1, 108, 6.0))
                eyes.extend(_eye(cx + 20, 108, 5.6, 0.72))
            else:
                mark.append(Prim(d=ellipse_d(cx + 22, 144, 20, 12), fill="#F6EFE2"))
                mark.append(Prim(d=ellipse_d(cx - 4, 121, 11.2, 7.6), fill="#D67C46", opacity=0.92))
                eyes.extend(_eye(cx + 12, 108, 6.0, 0.90))
            bx = cx + (30.0 if is_p else 22.0)
            btip = bx + (54.0 if is_p else 44.0)
            muzzle.extend(two_plane_split_beak(bx - 8, 122.0, btip, 122.0, "#38435B", "#242B3B", height_up=8.0, height_dn=7.2, expr=expr))

    elif sid == "highland_cow":
        # Wide lyre-curved ivory-to-espresso horns + shaggy copper bangs with golden streaks + velvety bovine snout!
        # True 3D horn split: FRONT both in front(68); 3/4 near(68)/far(58); PROF near(68); BACK both behind(58).
        fur_hi = shift_hex(s.fur_primary, 0.24)
        fur_lo = shift_hex(s.fur_primary, -0.22)
        front_horns: list[Prim] = []
        for side in (-1, 1):
            if is_p and side > 0:
                continue
            sc = 0.70 if (is_3q and side > 0) else 1.0
            hx = cx + side * (34.0 if (is_f or is_b) else (24.0 if side > 0 else 28.0))
            is_front_horn = is_f or ((is_3q or is_p) and side < 0)
            target = front_horns if is_front_horn else back
            target.append(Prim(
                d=f"{move(hx, 82)} {cubic(hx + side * 26 * sc, 78, hx + side * 38 * sc, 48, hx + side * 24 * sc, 36 + (1 - sc) * 14)} {cubic(hx + side * 22 * sc, 54, hx + side * 12 * sc, 66, hx - side * 4 * sc, 72)} Z",
                grad=lin_grad(hx, 82, hx + side * 26 * sc, 36, "#D9C39E", "#FAF2E0", "#6B4F3E"),
            ))
        if front_horns:
            for hp in front_horns:
                mark.append(Prim(d=hp.d, fill=hp.fill, grad=hp.grad, opacity=hp.opacity, bone_id="__hcow_front_horn__"))
        if is_f or is_b:
            head.append(Prim(d=f"{move(cx, 68)} {cubic(cx + 38, 68, cx + 44, 98, cx + 42, 132)} {cubic(cx + 38, 152, cx + 22, 160, cx, 160)} {cubic(cx - 22, 160, cx - 38, 152, cx - 42, 132)} {cubic(cx - 44, 98, cx - 38, 68, cx, 68)} Z", grad=_head_grad(s, cx - 42, 68, cx + 42, 160)))
            if is_b:
                # Layered shaggy copper rear coat tufts + sunlit crown sheen + nape AO
                mark.append(Prim(d=ellipse_d(cx - 8, 84, 18.0, 8.0), fill=fur_hi, opacity=0.28))
                for ox, oy, rx_t, ry_t in ((-22, 96, 8.5, 11.0), (0, 92, 9.5, 12.0), (22, 96, 8.5, 11.0), (-14, 118, 8.0, 10.5), (14, 118, 8.0, 10.5)):
                    mark.append(Prim(d=ellipse_d(cx + ox, oy, rx_t, ry_t), fill=fur_lo, opacity=0.32))
                mark.append(Prim(d=f"{move(cx - 28, 152)} {quad(cx, 160, cx + 28, 152)} {line(cx + 24, 157)} {quad(cx, 163, cx - 24, 157)} Z", fill="#352233", opacity=0.18))
            if is_f:
                eyes.extend(_eye(cx - 20, 118, 6.0, blush=(cx - 28, 132, 6.8)))
                eyes.extend(_eye(cx + 20, 118, 6.0, blush=(cx + 28, 132, 6.8)))
                # Shaggy copper fringe bangs with golden-copper streaks cascading OVER forehead!
                mark.append(Prim(d=f"{move(cx - 40, 88)} {quad(cx - 26, 116, cx - 14, 98)} {quad(cx - 4, 120, cx + 6, 98)} {quad(cx + 18, 118, cx + 28, 98)} {quad(cx + 38, 112, cx + 40, 86)} {cubic(cx + 24, 60, cx - 24, 60, cx - 40, 88)} Z", grad=lin_grad(cx - 40, 62, cx + 40, 118, fur_hi, s.fur_primary, fur_lo)))
                for ox, oy, ang_s in ((-20, 84, 14), (-2, 82, 4), (16, 84, -12)):
                    mark.append(Prim(d=tilted_ellipse_d(cx + ox, oy, 3.6, 14.0, ang_s), fill=fur_hi, opacity=0.36))
                # Velvety pale-rose rectangular bovine muzzle with subtle shading!
                muzzle.append(Prim(d=f"{move(cx - 22, 132)} {quad(cx, 128, cx + 22, 132)} {cubic(cx + 24, 148, cx + 18, 158, cx, 158)} {cubic(cx - 18, 158, cx - 24, 148, cx - 22, 132)} Z", grad=lin_grad(cx - 22, 130, cx + 22, 158, "#DCB0A4", "#CA988B", "#B07C70")))
                muzzle.append(Prim(d=tilted_ellipse_d(cx - 9, 138, 3.6, 2.2, -16), fill="#6B443E"))
                muzzle.append(Prim(d=tilted_ellipse_d(cx + 9, 138, 3.6, 2.2, 16), fill="#6B443E"))
        else:
            ext = 56.0 if is_p else 44.0
            # Broad flat rectangular bovine snout!
            head.append(Prim(
                d=f"{move(cx - 16, 70)} {cubic(cx + 14, 68, cx + 30, 92, cx + ext - 4, 114)} {cubic(cx + ext + 4, 118, cx + ext + 6, 144, cx + ext - 4, 152)} {cubic(cx + 28, 158, cx - 10, 160, cx - 28, 150)} {cubic(cx - 40, 132, cx - 38, 84, cx - 16, 70)} Z",
                grad=_head_grad(s, cx - 36, 68, cx + ext, 158),
            ))
            fx = cx + (7 if is_3q else 8)
            mark.append(Prim(d=f"{move(fx - 34, 88)} {quad(fx - 22, 120, fx - 10, 102)} {quad(fx + 2, 122, fx + 12, 102)} {quad(fx + 22, 116, fx + 31, 89)} {cubic(fx + 20, 62, fx - 20, 62, fx - 34, 88)} Z", grad=lin_grad(fx - 34, 64, fx + 31, 120, fur_hi, s.fur_primary, fur_lo)))
            for ox, oy, ang_s in ((-16, 84, 14), (4, 82, 2)):
                mark.append(Prim(d=tilted_ellipse_d(fx + ox, oy, 3.4, 13.5, ang_s), fill=fur_hi, opacity=0.36))
            tx = cx + ext
            muzzle.append(Prim(d=f"{move(tx - 18, 122)} {quad(tx + 2, 118, tx + 3, 138)} {cubic(tx + 2, 150, tx - 10, 154, tx - 22, 150)} Z", grad=lin_grad(tx - 20, 120, tx + 3, 154, "#DCB0A4", "#CA988B", "#B07C70")))
            muzzle.append(Prim(d=tilted_ellipse_d(tx - 5, 132, 3.6, 2.2, 14), fill="#6B443E"))
            if is_3q:
                eyes.extend(_eye(cx - 2, 116, 5.8, blush=(cx - 10, 130, 6.4)))
                eyes.extend(_eye(cx + 22, 116, 5.4, 0.72))
            else:
                eyes.extend(_eye(cx + 14, 116, 5.8, 0.90, blush=(cx + 5, 130, 6.2)))

    elif sid == "raccoon":
        # Wide furry cheek tufts + cream-rimmed round ears + crisp brow crescents + synced bandit mask!
        # True 3D ear split: FRONT both in front(68); 3/4 near(68)/far(58); PROF near(68); BACK both behind(58).
        front_ears: list[Prim] = []
        for side in (-1, 1):
            if is_p and side > 0:
                continue
            sc = 0.76 if (is_3q and side > 0) else 1.0
            ex = cx + side * (28.0 if (is_f or is_b) else (22.0 if side > 0 else 24.0))
            is_front_ear = is_f or ((is_3q or is_p) and side < 0)
            target = front_ears if is_front_ear else back
            target.append(Prim(d=ellipse_d(ex, 77, 12.2 * sc, 14.2 * sc), fill="#EFE9DE"))
            target.append(Prim(d=ellipse_d(ex, 78, 10.6 * sc, 12.6 * sc), fill=shift_hex(s.fur_primary, -0.14)))
            target.append(Prim(d=ellipse_d(ex, 79, 6.2 * sc, 7.6 * sc), fill=s.inner_ear))
        if front_ears:
            for ep in front_ears:
                mark.append(Prim(d=ep.d, fill=ep.fill, grad=ep.grad, opacity=ep.opacity, bone_id="__raccoon_front_ear__"))
        if is_f or is_b:
            head.append(Prim(d=f"{move(cx, 70)} {cubic(cx + 30, 70, cx + 44, 96, cx + 56, 124)} {cubic(cx + 48, 146, cx + 26, 158, cx, 158)} {cubic(cx - 26, 158, cx - 48, 146, cx - 56, 124)} {cubic(cx - 44, 96, cx - 30, 70, cx, 70)} Z", grad=_head_grad(s, cx - 54, 70, cx + 54, 158)))
            if is_b:
                mark.append(Prim(d=ellipse_d(cx - 8, 86, 18.0, 7.5), fill=shift_hex(s.fur_primary, 0.24), opacity=0.30))
                mark.append(Prim(d=tilted_ellipse_d(cx, 106, 5.2, 26.0, 0), fill="#3B3540", opacity=0.36))
                mark.append(Prim(d=f"{move(cx - 28, 152)} {quad(cx, 160, cx + 28, 152)} {line(cx + 24, 157)} {quad(cx, 163, cx - 24, 157)} Z", fill="#352233", opacity=0.18))
            if is_f:
                # Cream cheek & brow crescents framing the crisp charcoal bandit eye mask
                mark.append(Prim(d=tilted_ellipse_d(cx, 92, 4.2, 16.0, 0), fill="#3B3540", opacity=0.45))
                for ex in (cx - 20, cx + 20):
                    mark.append(Prim(d=tilted_ellipse_d(ex, 102, 12.6, 5.4, -10 if ex < cx else 10), fill="#F2ECE0", opacity=0.88))
                    mark.append(Prim(d=tilted_ellipse_d(ex, 114, 15.0, 11.2, -9 if ex < cx else 9), fill="#3B3540", opacity=0.94))
                eyes.extend(_eye(cx - 20, 114, 6.4))
                eyes.extend(_eye(cx + 20, 114, 6.4))
                muzzle.append(Prim(d=f"{move(cx - 14, 130)} {quad(cx, 122, cx + 14, 130)} {quad(cx + 10, 148, cx, 152)} {quad(cx - 10, 148, cx - 14, 130)} Z", fill=s.fur_secondary))
                muzzle.append(Prim(d=ellipse_d(cx, 128, 5.2, 3.8), fill=s.nose_color))
                muzzle.append(Prim(d=ellipse_d(cx - 1.6, 126.6, 1.8, 1.1), fill="#FFFFFF", opacity=0.48))
        else:
            ext = 56.0 if is_p else 44.0
            # Sharp pointed triangular procyonid snout + furry back cheek tuft!
            head.append(Prim(
                d=f"{move(cx - 12, 72)} {cubic(cx + 16, 72, cx + 30, 96, cx + ext, 124)} {cubic(cx + ext + 2, 132, cx + ext - 12, 148, cx + 16, 156)} {cubic(cx - 8, 160, cx - 32, 148, cx - 44, 126)} {cubic(cx - 38, 100, cx - 30, 74, cx - 12, 72)} Z",
                grad=_head_grad(s, cx - 42, 72, cx + ext, 158),
            ))
            # Sculpted cream brow crescents + bandit eye mask tightly synced to eye positions!
            if is_3q:
                mark.append(Prim(d=tilted_ellipse_d(cx - 2, 102, 12.2, 5.0, -8), fill="#F2ECE0", opacity=0.88))
                mark.append(Prim(d=tilted_ellipse_d(cx + 22, 102, 8.8, 4.4, 8), fill="#F2ECE0", opacity=0.84))
                mark.append(Prim(d=tilted_ellipse_d(cx - 2, 114, 14.5, 11.0, -8), fill="#3B3540", opacity=0.94))
                mark.append(Prim(d=tilted_ellipse_d(cx + 22, 114, 10.6, 10.0, 8), fill="#3B3540", opacity=0.94))
                eyes.extend(_eye(cx - 2, 114, 6.4))
                eyes.extend(_eye(cx + 22, 114, 5.8, 0.72))
            else:
                mark.append(Prim(d=tilted_ellipse_d(cx + 18, 102, 11.6, 4.8, -4), fill="#F2ECE0", opacity=0.88))
                mark.append(Prim(d=tilted_ellipse_d(cx + 18, 114, 14.0, 10.4, -4), fill="#3B3540", opacity=0.94))
                eyes.extend(_eye(cx + 18, 114, 6.4, 0.90))
            tx = cx + ext
            muzzle.append(Prim(d=f"{move(tx - 24, 130)} {cubic(tx - 16, 122, tx - 6, 120, tx + 2, 126)} {quad(tx - 6, 144, tx - 24, 146)} Z", fill=s.fur_secondary))
            muzzle.append(Prim(d=ellipse_d(tx - 1, 126, 5.0, 3.8), fill=s.nose_color))
            muzzle.append(Prim(d=ellipse_d(tx - 2.4, 124.6, 1.7, 1.0), fill="#FFFFFF", opacity=0.48))
    elif sid == "pangolin":
        # Long narrow DOWNWARD-TAPERED conical snout + thick layered gleaming artichoke scales!
        if is_f or is_b:
            head.append(Prim(d=f"{move(cx, 70)} {cubic(cx + 32, 70, cx + 40, 98, cx + 36, 128)} {cubic(cx + 28, 148, cx + 14, 158, cx, 158)} {cubic(cx - 14, 158, cx - 28, 148, cx - 36, 128)} {cubic(cx - 40, 98, cx - 32, 70, cx, 70)} Z", grad=_head_grad(s, cx - 36, 70, cx + 36, 158)))
            if is_b:
                mark.extend(_artichoke_scale_group([(cx + ox, row_y, 7.8, 5.4, 0.0) for row_y in range(84, 150, 14) for ox in (-18, -6, 6, 18)], s.fur_primary))
                mark.append(Prim(d=f"{move(cx - 24, 151)} {quad(cx, 159, cx + 24, 151)} {line(cx + 21, 156)} {quad(cx, 162, cx - 21, 156)} Z", fill="#352233", opacity=0.18))
            else:
                mark.extend(_artichoke_scale_group([(cx + ox, oy, 8.2, 5.2, 0.0) for ox, oy in ((-20, 82), (-6, 76), (8, 76), (22, 82), (-12, 90), (2, 88), (16, 90))], s.fur_primary))
                eyes.extend(_eye(cx - 17, 114, 5.8, blush=(cx - 24, 128, 6.4)))
                eyes.extend(_eye(cx + 17, 114, 5.8, blush=(cx + 24, 128, 6.4)))
                muzzle.append(Prim(d=ellipse_d(cx, 136, 5.6, 3.8), fill="#3E2735"))
                muzzle.append(Prim(d=ellipse_d(cx - 1.5, 134.8, 1.8, 1.0), fill="#FFFFFF", opacity=0.38))
        else:
            ext = 60.0 if is_p else 48.0
            # Layered artichoke scales running down back of head & nape (compound paths)!
            sh = -2.0 if is_3q else -6.0
            back.extend(_artichoke_scale_group([(cx + ox, oy, 11.2, 6.4, -32.0) for ox, oy in ((-22 + sh, 74), (-32 + sh, 90), (-34 + sh, 108), (-32 + sh, 126), (-28 + sh, 144))], s.fur_primary))
            # True long narrow downward-tapered conical pangolin snout!
            head.append(Prim(
                d=f"{move(cx - 16, 74)} {cubic(cx + 12, 74, cx + 26, 94, cx + ext, 134)} {cubic(cx + ext + 4, 140, cx + ext - 4, 148, cx + ext - 14, 148)} {cubic(cx + 22, 152, cx - 8, 158, cx - 28, 144)} {cubic(cx - 38, 124, cx - 34, 86, cx - 16, 74)} Z",
                grad=_head_grad(s, cx - 34, 74, cx + ext, 154),
            ))
            mark.extend(_artichoke_scale_group([(cx + ox, oy, 7.6, 4.8, -12.0) for ox, oy in ((-10, 82), (4, 80), (16, 88), (-4, 92), (10, 96))], s.fur_primary))
            tx = cx + ext
            muzzle.append(Prim(d=ellipse_d(tx - 1, 138, 4.8, 3.3), fill="#3E2735"))
            muzzle.append(Prim(d=ellipse_d(tx - 2.3, 136.8, 1.5, 0.9), fill="#FFFFFF", opacity=0.38))
            if is_3q:
                eyes.extend(_eye(cx - 2, 114, 5.6, blush=(cx - 10, 128, 6.2)))
                eyes.extend(_eye(cx + 22, 114, 5.2, 0.72))
            else:
                eyes.extend(_eye(cx + 14, 114, 5.6, 0.90, blush=(cx + 5, 128, 6.0)))


    else:
        return False
    return True
