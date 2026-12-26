"""Compiles all 18 Mirror v3 Species Classes, fitted wardrobe & clips into core-pack-v3.json."""

from __future__ import annotations

import gzip
from pathlib import Path
import sys
from typing import Any

# Allow running either as module or script
ROOT = Path(__file__).resolve().parents[2]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from scripts.mirror_v3.clips import build_all_clips
from scripts.mirror_v3.expressions import build_expression_parts
from scripts.mirror_v3.eyes_and_faces import build_brows_parts, build_eyes_parts, build_muzzle_and_mouth_parts
from scripts.mirror_v3.jaw_anchors import validate_jaw_anchors
from scripts.mirror_v3.schema import (
    CANONICAL_SLOT_Z,
    DEFAULT_CLIP_MASKS,
    FULL_BODY_SKELETON,
    VIEWBOX_HEIGHT,
    VIEWBOX_WIDTH,
    canonical_json,
    gzip_size,
    sha256_hex,
)
from scripts.mirror_v3.pose_frames import build_all_pose_parts
from scripts.mirror_v3.shape_style import FACIAL_SHAPE_FIRST_SLOTS, apply_shape_first_style
from scripts.mirror_v3.species_anatomy import build_species_parts
from scripts.mirror_v3.species_registry import SPECIES_LIST
from scripts.mirror_v3.species_v4_extra import NEW_V4_SPECIES, get_family_for_species
from scripts.mirror_v3.turnaround_angles import (
    FLAGSHIP_TURNAROUND_IDS,
    build_back_parts,
    build_profile_right_parts,
    build_three_quarter_parts,
)
from scripts.mirror_v3.v4_anatomy import build_v4_species_parts
from scripts.mirror_v3.v4_wardrobe import build_v4_biome_wardrobe
from scripts.mirror_v3.wardrobe.angles import build_all_angle_wardrobe_parts
from scripts.mirror_v3.wardrobe_fitter import build_all_wardrobe_parts


def build_catalog_dict() -> dict[str, Any]:
    validate_jaw_anchors()
    species_obj: dict[str, Any] = {}
    all_parts: dict[str, dict[str, Any]] = {}

    for s in SPECIES_LIST:
        default_parts: dict[str, str] = {
            "shadow_ground": f"shadow_{s.species_id}",
            "bg_shape": f"bg_{s.species_id}",
            "torso": f"torso_{s.species_id}",
            "leg_l": f"leg_l_{s.species_id}",
            "leg_r": f"leg_r_{s.species_id}",
            "foot_l": f"foot_l_{s.species_id}",
            "foot_r": f"foot_r_{s.species_id}",
            "arm_l": f"arm_l_{s.species_id}",
            "arm_r": f"arm_r_{s.species_id}",
            "head": f"head_{s.species_id}",
            "eyes": "eyes_default",
            "eyebrows": "brows_default",
            "nose_muzzle": "nose_muzzle_default",
            "mouth": "mouth_default",
        }
        sp_parts = build_species_parts(s)
        for p in sp_parts:
            all_parts[p.part_id] = p.to_obj()
            if p.slot in ("tail", "ears_back", "ears_front", "markings", "hand_l", "hand_r"):
                default_parts[p.slot] = p.part_id
        if s.default_outfit:
            default_parts["outfit_base"] = s.default_outfit
        if s.default_outer:
            default_parts["outfit_outer"] = s.default_outer
        if s.default_scarf:
            default_parts["scarf"] = s.default_scarf
        if s.default_bottoms:
            default_parts["bottoms"] = s.default_bottoms
        if s.default_shoes:
            default_parts["shoes"] = s.default_shoes
        if s.default_headwear:
            default_parts["headwear"] = s.default_headwear
        if s.default_glasses:
            default_parts["glasses"] = s.default_glasses
        if s.default_prop:
            default_parts["prop_hand"] = s.default_prop

        # Separated multi-perspective angle maps (`three_quarter_right` for ALL 18; `profile_right` + `back` for 4 flagships!)
        angle_maps: dict[str, dict[str, str]] = {}
        tq_parts, tq_slots = build_three_quarter_parts(s)
        for p in tq_parts:
            all_parts[p.part_id] = p.to_obj()
        angle_maps["three_quarter_right"] = dict(sorted(tq_slots.items()))
        if s.species_id in FLAGSHIP_TURNAROUND_IDS:
            pr_parts, pr_slots = build_profile_right_parts(s)
            for p in pr_parts:
                all_parts[p.part_id] = p.to_obj()
            angle_maps["profile_right"] = dict(sorted(pr_slots.items()))
            bk_parts, bk_slots = build_back_parts(s)
            for p in bk_parts:
                all_parts[p.part_id] = p.to_obj()
            angle_maps["back"] = dict(sorted(bk_slots.items()))

        species_obj[s.species_id] = {
            "bonePivots": s.bone_pivots(),
            "defaultParts": dict(sorted(default_parts.items())),
            "defaultPartsByAngle": angle_maps,
            "defaultTints": {
                "accent_primary": s.accent_primary,
                "accent_secondary": s.accent_secondary,
                "bg": s.bg_hex,
                "eye": s.eye_color,
                "fur_primary": s.fur_primary,
                "fur_secondary": s.fur_secondary,
                "inner_ear": s.inner_ear,
                "line_ink": "#33202E",
                "outfit_tint": s.outfit_color,
            },
            "biome": s.biome,
            "displayName": s.display_name,
            "family": get_family_for_species(s.species_id),
            "fullBody": True,
            "portraitCrop": {
                "centerX": 128.0,
                "centerY": s.portrait_cy,
                "size": s.portrait_size,
            },
            "speciesClass": s.species_class,
            "speciesId": s.species_id,
        }

    # --- Mirror v4.0: 18 NEW unique full-body species (Sea Creatures, Dinosaurs & Land/Sky) ---
    for s in NEW_V4_SPECIES:
        fr_parts, fr_slots = build_v4_species_parts(s, angle="front")
        for p in fr_parts:
            all_parts[p.part_id] = p.to_obj()
        angle_maps: dict[str, dict[str, str]] = {}
        tq_parts, tq_slots = build_v4_species_parts(s, angle="three_quarter_right")
        for p in tq_parts:
            all_parts[p.part_id] = p.to_obj()
        angle_maps["three_quarter_right"] = dict(sorted(tq_slots.items()))
        # Full 5-angle turnarounds for all 6 Sea Creatures + all 6 Dinosaurs + 6 new Land/Sky!
        pr_parts, pr_slots = build_v4_species_parts(s, angle="profile_right")
        for p in pr_parts:
            all_parts[p.part_id] = p.to_obj()
        angle_maps["profile_right"] = dict(sorted(pr_slots.items()))
        bk_parts, bk_slots = build_v4_species_parts(s, angle="back")
        for p in bk_parts:
            all_parts[p.part_id] = p.to_obj()
        angle_maps["back"] = dict(sorted(bk_slots.items()))

        species_obj[s.species_id] = {
            "biome": s.biome,
            "bonePivots": s.bone_pivots(),
            "defaultParts": dict(sorted(fr_slots.items())),
            "defaultPartsByAngle": angle_maps,
            "defaultTints": {
                "accent_primary": s.accent_primary,
                "accent_secondary": s.accent_secondary,
                "bg": s.bg_hex,
                "eye": s.eye_color,
                "fur_primary": s.fur_primary,
                "fur_secondary": s.fur_secondary,
                "inner_ear": s.inner_ear,
                "line_ink": "#33202E",
                "outfit_tint": s.outfit_color,
            },
            "displayName": s.display_name,
            "family": s.family,
            "fullBody": True,
            "portraitCrop": {
                "centerX": 128.0,
                "centerY": s.portrait_cy,
                "size": s.portrait_size,
            },
            "speciesClass": s.species_class,
            "speciesId": s.species_id,
        }

    for shared_part in (
        build_eyes_parts()
        + build_brows_parts()
        + build_muzzle_and_mouth_parts()
        + build_expression_parts()
        + build_all_wardrobe_parts()
        + build_v4_biome_wardrobe()
        + build_all_angle_wardrobe_parts()
        + build_all_pose_parts()
    ):
        all_parts[shared_part.part_id] = shared_part.to_obj()

    clips = sorted(build_all_clips(), key=lambda c: c["clipId"])
    parts_sorted = [all_parts[k] for k in sorted(all_parts.keys())]

    catalog = {
        "clipMasks": DEFAULT_CLIP_MASKS,
        "clips": clips,
        "format": "vipi-mirror-core-pack-v3",
        "fullBodyViewBox": [VIEWBOX_WIDTH, VIEWBOX_HEIGHT],
        "parts": parts_sorted,
        "schemaVersion": 3,
        "skeleton": FULL_BODY_SKELETON,
        "species": dict(sorted(species_obj.items())),
    }
    return apply_shape_first_style(catalog)


def validate_zero_facial_strokes(catalog: dict[str, Any]) -> None:
    """Automated Mirror v4.4 gate: assert literally ZERO uniform stroke lines in facial slots!"""
    offenders: list[str] = []
    for part in catalog["parts"]:
        slot = part["slot"]
        if slot not in FACIAL_SHAPE_FIRST_SLOTS:
            continue
        pid = part["partId"]
        for pr in part.get("paths", []):
            if pr.get("strokeRole") or pr.get("strokeWidth"):
                offenders.append(f"{pid}")
        for sid, fit in (part.get("speciesFits") or {}).items():
            for pr in fit.get("paths") or []:
                if pr.get("strokeRole") or pr.get("strokeWidth"):
                    offenders.append(f"{pid}:{sid}")
    assert not offenders, f"Found {len(offenders)} facial stroke lines: {offenders[:10]}"


def validate_red_fox_ground_plane(catalog: dict[str, Any]) -> None:
    """Assert #01 Red Fox bare feet & hiking boots rest flat on GROUND_Y across all 4 angles."""
    import re

    def max_y(prims: list[dict[str, Any]]) -> float:
        ys: list[float] = []
        for pr in prims:
            toks = re.findall(r"[MLQCZ]|[-+]?\d+(?:\.\d+)?", pr.get("d", ""))
            i, cmd = 0, ""
            while i < len(toks):
                t = toks[i]
                if t in "MLQCZ":
                    cmd = t
                    i += 1
                    continue
                if cmd in "ML":
                    ys.append(float(toks[i + 1]))
                    i += 2
                elif cmd == "Q":
                    ys.extend([float(toks[i + 1]), float(toks[i + 3])])
                    i += 4
                elif cmd == "C":
                    ys.extend([float(toks[i + 1]), float(toks[i + 3]), float(toks[i + 5])])
                    i += 6
                else:
                    i += 1
        return max(ys)

    by_id = {p["partId"]: p for p in catalog["parts"]}
    checks = [
        ("hiking_boots", "red_fox", 9),
        ("hiking_boots__3q", "red_fox", 5),
        ("hiking_boots__prof", "red_fox", 5),
        ("hiking_boots__back", "red_fox", 6),
        ("leg_l_red_fox_3q", None, 3),
        ("leg_l_red_fox_prof", None, 3),
        ("leg_l_red_fox_back", None, 2),
    ]
    for pid, fit_key, split in checks:
        part = by_id[pid]
        prims = part["speciesFits"][fit_key]["paths"] if fit_key else part["paths"]
        far_y, near_y = max_y(prims[:split]), max_y(prims[split:])
        assert abs(near_y - far_y) <= 0.1, f"{pid}: uneven soles far={far_y} near={near_y}"
        assert near_y == far_y or abs(near_y - far_y) <= 0.1, f"{pid}: near sole {near_y} != far sole {far_y}"
        assert 317.5 <= near_y <= 319.0, f"{pid}: near sole {near_y} off ground plane"


def validate_red_fox_beret_3d_order(catalog: dict[str, Any]) -> None:
    """Assert physically coherent 3D ear/beret occlusion across all 4 angles for #01 Red Fox."""
    by_id = {p["partId"]: p for p in catalog["parts"]}

    def eff_z(part_id: str, slot: str, fit_key: str | None = None) -> int:
        p = by_id[part_id]
        base = p.get("baseZIndex", CANONICAL_SLOT_Z[slot])
        z_off = p["speciesFits"][fit_key].get("zOffset", 0) if fit_key else p.get("zOffset", 0)
        return int(base) + int(z_off)

    f_head = eff_z("head_red_fox", "head")
    f_beret = eff_z("beret_guava", "headwear", "red_fox")
    f_el, f_er = eff_z("ear_l_red_fox", "ears_back"), eff_z("ear_r_red_fox", "ears_front")
    assert f_head < f_beret < min(f_el, f_er), f"FRONT z invalid: head={f_head} beret={f_beret} ears=({f_el},{f_er})"

    for sfx, label in (("3q", "3/4"), ("prof", "PROFILE")):
        far = by_id[f"ears_back_red_fox_{sfx}"]
        assert far["boneId"] == "ear_r", f"{label} ears_back must be far right ear (ear_r), got {far['boneId']}"
        z_far = eff_z(f"ears_back_red_fox_{sfx}", "ears_back")
        z_hd = eff_z(f"head_red_fox_{sfx}", "head")
        z_br = eff_z(f"beret_guava__{sfx}", "headwear", "red_fox")
        z_nr = eff_z(f"ears_front_red_fox_{sfx}", "ears_front")
        assert z_far < z_hd < z_br < z_nr, f"{label} z invalid: far={z_far} head={z_hd} beret={z_br} near={z_nr}"

    b_el = eff_z("ears_back_red_fox_back", "ears_back")
    b_er = eff_z("ears_front_red_fox_back", "ears_front")
    b_hd = eff_z("head_red_fox_back", "head")
    b_br = eff_z("beret_guava__back", "headwear", "red_fox")
    assert b_br > max(b_el, b_er, b_hd), f"BACK z invalid: beret={b_br} <= ears=({b_el},{b_er}) head={b_hd}"


def write_pack() -> tuple[Path, int, int, str]:
    catalog = build_catalog_dict()
    validate_zero_facial_strokes(catalog)
    validate_red_fox_ground_plane(catalog)
    validate_red_fox_beret_3d_order(catalog)
    text = canonical_json(catalog)
    digest = sha256_hex(text)
    raw_bytes = len(text.encode("utf-8"))
    gz_bytes = gzip_size(text)

    out_dir = ROOT / "data" / "mirror"
    out_dir.mkdir(parents=True, exist_ok=True)
    out_json = out_dir / "core-pack-v3.json"
    out_gz = out_dir / "core-pack-v3.json.gz"
    out_json.write_text(text, encoding="utf-8")
    out_gz.write_bytes(gzip.compress(text.encode("utf-8"), compresslevel=9, mtime=0))
    return out_json, raw_bytes, gz_bytes, digest


if __name__ == "__main__":
    path, raw_b, gz_b, digest = write_pack()
    print(f"Wrote {path}: species={len(SPECIES_LIST)} raw={raw_b:,} B gz={gz_b:,} B sha256={digest}")
