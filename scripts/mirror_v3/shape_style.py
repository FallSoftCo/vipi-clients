"""Modern shape-first, lineless layered-plane composition transformer (Kurzgesagt/Duolingo/cut-paper style)."""

from __future__ import annotations

import re
from typing import Any

from .ribbon_shapes import convert_stroke_prim_to_filled_shape
from .schema import INK_LIGHT, shift_hex

FACIAL_SHAPE_FIRST_SLOTS = frozenset({
    "head", "eyes", "eyebrows", "nose_muzzle", "mouth", "markings", "ears_back",
})

_NUM_RE = re.compile(r"-?\d+(?:\.\d+)?")
_GRADIENT_LIFT_SLOTS = frozenset({
    "head", "torso", "outfit_base", "outfit_outer", "scarf", "headwear",
    "bottoms", "ears_front", "tail", "arm_l", "arm_r", "hand_l", "hand_r",
})


def _path_bbox(d: str) -> tuple[float, float, float, float] | None:
    nums = [float(x) for x in _NUM_RE.findall(d)]
    if len(nums) < 4:
        return None
    xs = nums[0::2]
    ys = nums[1::2]
    return min(xs), min(ys), max(xs), max(ys)

# Slots where heavy outlines are stripped completely in favor of crisp tonal value planes & shadows!
LINELESS_SLOTS = frozenset({
    "shadow_ground",
    "bg_shape",
    "tail",
    "wings",
    "torso",
    "leg_l",
    "leg_r",
    "foot_l",
    "foot_r",
    "bottoms",
    "shoes",
    "pose_legs",
    "arm_l",
    "arm_r",
    "hand_l",
    "hand_r",
    "pose_arms",
    "outfit_base",
    "outfit_outer",
    "scarf",
    "head",
    "ears_back",
    "ears_front",
    "markings",
    "headwear",
    "prop_hand",
})

# Back-plane bones dimmed slightly cooler/deeper for instant 3D unified 3/4 camera separation!
BACK_PLANE_SLOTS = frozenset({"leg_l", "foot_l", "arm_l", "hand_l", "ears_back"})


def _dim_paint(ref: str, shift: float) -> str:
    if ":" in ref:
        base, suf = ref.split(":", 1)
        if suf.startswith(("+", "-")):
            try:
                cur = float(suf)
                if base.startswith("#") and len(base) == 7:
                    return shift_hex(base, max(-0.75, min(0.75, cur + shift)))
                nxt = max(-0.75, min(0.75, cur + shift))
                return f"{base}:{nxt:+.2f}".rstrip("0").rstrip(".") if abs(nxt) > 0.01 else base
            except ValueError:
                pass
    if ref.startswith("#") and len(ref) == 7:
        return shift_hex(ref, shift)
    return f"{ref}:{shift:+.2f}"


def _sanitize_paint(ref: str) -> str:
    """Fold any chained `:a:b` shifts on either `#RRGGBB` or role names into a valid single token."""
    if ":" not in ref:
        return ref
    parts = ref.split(":")
    base = parts[0]
    total = 0.0
    for suf in parts[1:]:
        if suf.startswith(("+", "-")):
            try:
                total += float(suf)
            except ValueError:
                return ref
        else:
            return ref
    total = max(-0.75, min(0.75, total))
    if base.startswith("#") and len(base) == 7:
        return shift_hex(base, total)
    if abs(total) <= 0.01:
        return base
    return f"{base}:{total:+.2f}".rstrip("0").rstrip(".")


def _convert_prim(prim: dict[str, Any], slot: str, is_back: bool) -> dict[str, Any]:
    out = dict(prim)
    has_fill = out.get("fillRole") is not None or out.get("fillGradient") is not None
    stroke_role = out.get("strokeRole")
    sw = float(out.get("strokeWidth", 0.0))

    # 1. Strip heavy dark structural outlines on filled shapes! (Pure shape-first cut-paper composition!)
    if slot in LINELESS_SLOTS and has_fill and stroke_role in (INK_LIGHT, "#33202E", "#352233", "#2E1C28"):
        out.pop("strokeRole", None)
        out.pop("strokeWidth", None)
    elif slot in LINELESS_SLOTS and has_fill and stroke_role is not None and sw >= 1.5:
        # Also remove heavy local-ink outlines (e.g. barn owl disc rim stays soft tonal contrast!)
        if slot != "markings":
            out.pop("strokeRole", None)
            out.pop("strokeWidth", None)
        else:
            out["strokeWidth"] = round(min(sw, 1.2), 1)
            out["opacity"] = round(min(float(out.get("opacity", 1.0)), 0.55), 2)
    elif slot == "nose_muzzle" and has_fill and stroke_role in (INK_LIGHT, "#33202E"):
        # Clean lineless sculpted noses & beaks!
        out.pop("strokeRole", None)
        out.pop("strokeWidth", None)
    elif slot == "eyes" and has_fill and stroke_role in (INK_LIGHT, "#33202E"):
        # Remove blocky outlines around irises/sclera — keep only expressive upper eyelid strokes!
        out.pop("strokeRole", None)
        out.pop("strokeWidth", None)
    elif slot in ("eyes", "eyebrows", "mouth"):
        # Refine expressive stroke weight before converting to sculpted tapered filled ribbon!
        if stroke_role is not None and sw > 2.2:
            out["strokeWidth"] = round(sw * 0.85, 1)
    elif slot == "glasses":
        # Sleek modern thin designer acetate/brass rims!
        if stroke_role is not None and sw >= 2.0:
            out["strokeWidth"] = 1.9
    elif not has_fill and stroke_role in (INK_LIGHT, "#33202E") and slot in ("scarf", "outfit_base", "outfit_outer", "headwear", "bottoms", "shoes", "pose_arms", "pose_legs", "hand_l", "hand_r", "foot_l", "foot_r"):
        # Soften internal decorative seam strokes (knit ribs, toe lines, fold creases) into delicate low-opacity tonal marks!
        out["strokeWidth"] = round(min(sw, 1.25), 1)
        out["opacity"] = round(min(float(out.get("opacity", 1.0)), 0.28), 2)

    # 2. Subtle atmospheric 3D depth separation on back limbs/ear (NO dark outlines needed!)
    if is_back and slot not in ("bg_shape", "shadow_ground"):
        if out.get("fillRole"):
            out["fillRole"] = _dim_paint(out["fillRole"], -0.10)
        if out.get("fillGradient"):
            g = dict(out["fillGradient"])
            g["stops"] = [
                {**s, "c": _dim_paint(s["c"], -0.10)}
                for s in g["stops"]
            ]
            out["fillGradient"] = g

    # 3. True lineless gouache cut-paper: REMOVE muddy cutout drop-shadow halos around heads/garments!
    # Directional volume comes from sunlit-top-left / cool-plum-bottom-right gradients + ground shadow only.
    if slot != "shadow_ground" and out.get("shadow"):
        out.pop("shadow", None)

    # 4. Also dim back-bone sub-primitives inside multi-bone wardrobe parts (`arm_l`, `leg_l`, `foot_l`)
    p_bone = out.get("boneId")
    if p_bone in ("arm_l", "leg_l", "foot_l") and not is_back:
        if out.get("fillRole"):
            out["fillRole"] = _dim_paint(out["fillRole"], -0.09)
        if out.get("fillGradient"):
            g = dict(out["fillGradient"])
            g["stops"] = [
                {**s, "c": _dim_paint(s["c"], -0.09)}
                for s in g["stops"]
            ]
            out["fillGradient"] = g

    # 5. Subtle Duolingo-grade sculptural directional gradient on major flat-filled forms!
    if (
        slot in _GRADIENT_LIFT_SLOTS
        and out.get("fillRole")
        and not out.get("fillGradient")
        and float(out.get("opacity", 1.0)) >= 0.90
        and out["fillRole"] not in ("#FFFFFF", "#FFFBF4", "#FFFBF5", "#FFFBF3", "#FFF8EE")
    ):
        bb = _path_bbox(out["d"])
        if bb is not None:
            x0, y0, x1, y1 = bb
            if (x1 - x0) * (y1 - y0) >= 1200.0:
                base = out.pop("fillRole")
                out["fillGradient"] = {
                    "kind": "linear",
                    "x0": round(x0, 1),
                    "y0": round(y0, 1),
                    "x1": round(x1, 1),
                    "y1": round(y1, 1),
                    "stops": [
                        {"o": 0.0, "c": _dim_paint(base, 0.12)},
                        {"o": 0.54, "c": _sanitize_paint(base)},
                        {"o": 1.0, "c": _dim_paint(base, -0.12)},
                    ],
                }

    # 6. Mirror v4.4 ZERO-WIREFRAME FACES: convert ALL stroke-only facial lines
    # into organic, sculpted, tapered FILLED ribbon shapes (Duolingo/Kurzgesagt craft)!
    if slot in FACIAL_SHAPE_FIRST_SLOTS and (out.get("strokeRole") or out.get("strokeWidth")):
        if not has_fill:
            tip = 0.24 if slot == "eyebrows" else (0.18 if slot in ("mouth", "eyes") else 0.20)
            out = convert_stroke_prim_to_filled_shape(out, tip_ratio=tip)
        else:
            out.pop("strokeRole", None)
            out.pop("strokeWidth", None)

    # 7. Guarantee zero malformed `#RRGGBB:+/-0.xx` paint tokens anywhere in output!
    if out.get("fillRole"):
        out["fillRole"] = _sanitize_paint(out["fillRole"])
    if out.get("strokeRole"):
        out["strokeRole"] = _sanitize_paint(out["strokeRole"])
    if out.get("fillGradient"):
        g = dict(out["fillGradient"])
        g["stops"] = [{**s, "c": _sanitize_paint(s["c"])} for s in g["stops"]]
        out["fillGradient"] = g

    return out


def apply_shape_first_style(catalog: dict[str, Any]) -> dict[str, Any]:
    """Transform catalog parts into crisp lineless, layered-plane modern studio vector art."""
    new_parts: list[dict[str, Any]] = []
    for part in catalog["parts"]:
        slot = part["slot"]
        is_back = slot in BACK_PLANE_SLOTS
        p = dict(part)
        p["paths"] = [_convert_prim(pr, slot, is_back) for pr in part["paths"]]
        if "speciesFits" in part:
            new_fits: dict[str, Any] = {}
            for sid, fit in part["speciesFits"].items():
                nf = dict(fit)
                if "paths" in fit:
                    nf["paths"] = [_convert_prim(pr, slot, is_back) for pr in fit["paths"]]
                new_fits[sid] = nf
            p["speciesFits"] = new_fits
        new_parts.append(p)
    out = dict(catalog)
    out["parts"] = new_parts
    return out
