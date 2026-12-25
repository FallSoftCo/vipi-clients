"""Modern shape-first, lineless layered-plane composition transformer (Kurzgesagt/Duolingo/cut-paper style)."""

from __future__ import annotations

from typing import Any

from .schema import INK_LIGHT, shift_hex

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
    if ref.startswith("#") and len(ref) == 7:
        return shift_hex(ref, shift)
    if ":" in ref:
        base, suf = ref.split(":", 1)
        if suf.startswith(("+", "-")):
            try:
                cur = float(suf)
                nxt = max(-0.75, min(0.75, cur + shift))
                return f"{base}:{nxt:+.2f}".rstrip("0").rstrip(".") if abs(nxt) > 0.01 else base
            except ValueError:
                pass
    return f"{ref}:{shift:+.2f}"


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
        # Refine expressive line strokes slightly lighter & sleeker!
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

    # 3. Enhance soft ambient occlusion shadows slightly (layered cut-paper feel!)
    if out.get("shadow"):
        sh = dict(out["shadow"])
        sh["op"] = round(min(0.28, float(sh.get("op", 0.16)) * 1.15), 2)
        sh["b"] = round(float(sh.get("b", 4.0)) * 1.18, 1)
        out["shadow"] = sh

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
