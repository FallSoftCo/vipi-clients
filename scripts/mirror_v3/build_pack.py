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
from scripts.mirror_v3.wardrobe_invariants import (
    validate_beanie_invariants,
    validate_blazer_invariants,
    validate_cateye_invariants,
    validate_kimono_invariants,
)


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


def validate_master_species_invariants(catalog: dict[str, Any], species_id: str) -> None:
    """Assert flat GROUND_Y=318 soles & 3D-coherent ear/beret occlusion across all 4 angles."""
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
        ("hiking_boots", species_id, 9),
        ("hiking_boots__3q", species_id, 5),
        ("hiking_boots__prof", species_id, 5),
        ("hiking_boots__back", species_id, 6),
        (f"leg_l_{species_id}_3q", None, 3),
        (f"leg_l_{species_id}_prof", None, 3),
        (f"leg_l_{species_id}_back", None, 2),
    ]
    for pid, fit_key, split in checks:
        part = by_id[pid]
        prims = part["speciesFits"][fit_key]["paths"] if fit_key else part["paths"]
        far_y, near_y = max_y(prims[:split]), max_y(prims[split:])
        assert abs(near_y - far_y) <= 0.1, f"{species_id} {pid}: uneven soles far={far_y} near={near_y}"
        assert 317.5 <= near_y <= 319.0, f"{species_id} {pid}: near sole {near_y} off ground plane"

    def eff_z(part_id: str, slot: str, fit_key: str | None = None) -> int:
        p = by_id[part_id]
        base = p.get("baseZIndex", CANONICAL_SLOT_Z[slot])
        z_off = p["speciesFits"][fit_key].get("zOffset", 0) if fit_key else p.get("zOffset", 0)
        return int(base) + int(z_off)

    f_head = eff_z(f"head_{species_id}", "head")
    f_beret = eff_z("beret_guava", "headwear", species_id)
    f_el, f_er = eff_z(f"ear_l_{species_id}", "ears_back"), eff_z(f"ear_r_{species_id}", "ears_front")
    assert f_head < f_beret < min(f_el, f_er), f"{species_id} FRONT z invalid: head={f_head} beret={f_beret} ears=({f_el},{f_er})"

    for sfx, label in (("3q", "3/4"), ("prof", "PROFILE")):
        far = by_id[f"ears_back_{species_id}_{sfx}"]
        assert far["boneId"] == "ear_r", f"{species_id} {label} ears_back must be far right ear (ear_r), got {far['boneId']}"
        z_far = eff_z(f"ears_back_{species_id}_{sfx}", "ears_back")
        z_hd = eff_z(f"head_{species_id}_{sfx}", "head")
        z_br = eff_z(f"beret_guava__{sfx}", "headwear", species_id)
        z_nr = eff_z(f"ears_front_{species_id}_{sfx}", "ears_front")
        assert z_far < z_hd < z_br < z_nr, f"{species_id} {label} z invalid: far={z_far} head={z_hd} beret={z_br} near={z_nr}"

    b_el = eff_z(f"ears_back_{species_id}_back", "ears_back")
    b_er = eff_z(f"ears_front_{species_id}_back", "ears_front")
    b_hd = eff_z(f"head_{species_id}_back", "head")
    b_br = eff_z("beret_guava__back", "headwear", species_id)
    assert b_br > max(b_el, b_er, b_hd), f"{species_id} BACK z invalid: beret={b_br} <= ears=({b_el},{b_er}) head={b_hd}"


def validate_triceratops_invariants(catalog: dict[str, Any]) -> None:
    """Assert flat GROUND_Y=318 soles & 3D-coherent frill < head < beret < brow-horn z-order for #08 Triceratops."""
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
    sid = "triceratops"
    checks = [
        ("hiking_boots", sid, 9),
        ("hiking_boots__3q", sid, 5),
        ("hiking_boots__prof", sid, 5),
        ("hiking_boots__back", sid, 6),
        ("leg_l_triceratops", None, 3),
        ("leg_l_triceratops_3q", None, 4),
        ("leg_l_triceratops_prof", None, 4),
        ("leg_l_triceratops_back", None, 2),
    ]
    for pid, fit_key, split in checks:
        part = by_id[pid]
        prims = part["speciesFits"][fit_key]["paths"] if fit_key else part["paths"]
        far_y, near_y = max_y(prims[:split]), max_y(prims[split:])
        assert abs(near_y - far_y) <= 0.1, f"{sid} {pid}: uneven soles far={far_y} near={near_y}"
        assert 317.5 <= near_y <= 319.0, f"{sid} {pid}: near sole {near_y} off ground plane"

    def eff_z(part_id: str, slot: str, fit_key: str | None = None) -> int:
        p = by_id[part_id]
        base = p.get("baseZIndex", CANONICAL_SLOT_Z[slot])
        z_off = p["speciesFits"][fit_key].get("zOffset", 0) if fit_key else p.get("zOffset", 0)
        return int(base) + int(z_off)

    for sfx, label in (("", "FRONT"), ("_3q", "3/4"), ("_prof", "PROFILE")):
        psfx = "" if not sfx else f"_{sfx}"
        z_frill = eff_z(f"ears_back_{sid}{sfx}", "ears_back")
        z_head = eff_z(f"head_{sid}{sfx}", "head")
        z_beret = eff_z(f"beret_guava{psfx}", "headwear", sid)
        z_horns = eff_z(f"markings_{sid}{sfx}", "markings")
        assert z_frill < z_head < z_beret < z_horns, (
            f"{sid} {label} z invalid: frill={z_frill} head={z_head} beret={z_beret} horns={z_horns}"
        )
    z_bk_frill = eff_z(f"ears_back_{sid}_back", "ears_back")
    z_bk_head = eff_z(f"head_{sid}_back", "head")
    z_bk_ridge = eff_z(f"markings_{sid}_back", "markings")
    z_bk_beret = eff_z("beret_guava__back", "headwear", sid)
    assert z_bk_beret > max(z_bk_frill, z_bk_head, z_bk_ridge), (
        f"{sid} BACK z invalid: beret={z_bk_beret} frill={z_bk_frill} head={z_bk_head} ridge={z_bk_ridge}"
    )


def validate_octopus_invariants(catalog: dict[str, Any]) -> None:
    """Assert flat GROUND_Y=318 tentacle pads, hidden boots on all 4 angles & crown beret z-order for #09 Octopus."""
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
    sid = "octopus"
    for sfx, split in (("", 4), ("_3q", 4), ("_prof", 4), ("_back", 3)):
        prims = by_id[f"leg_l_{sid}{sfx}"]["paths"]
        far_y, near_y = max_y(prims[:split]), max_y(prims[split:])
        assert abs(near_y - far_y) <= 0.1, f"{sid} leg_l{sfx}: uneven pads far={far_y} near={near_y}"
        assert 317.5 <= near_y <= 319.0, f"{sid} leg_l{sfx}: near pad {near_y} off ground plane"
    for psfx in ("", "__3q", "__prof", "__back"):
        assert by_id[f"hiking_boots{psfx}"]["speciesFits"][sid].get("hidden") is True, (
            f"{sid} hiking_boots{psfx} must be hidden for cohesive tentacle anatomy"
        )

    def eff_z(part_id: str, slot: str, fit_key: str | None = None) -> int:
        p = by_id[part_id]
        base = p.get("baseZIndex", CANONICAL_SLOT_Z[slot])
        z_off = p["speciesFits"][fit_key].get("zOffset", 0) if fit_key else p.get("zOffset", 0)
        return int(base) + int(z_off)

    for sfx, psfx, label in (("", "", "FRONT"), ("_3q", "__3q", "3/4"), ("_prof", "__prof", "PROFILE"), ("_back", "__back", "BACK")):
        z_hd = eff_z(f"head_{sid}{sfx}", "head")
        z_mk = eff_z(f"markings_{sid}{sfx}", "markings")
        z_br = eff_z(f"beret_guava{psfx}", "headwear", sid)
        assert z_br > max(z_hd, z_mk), f"{sid} {label} z invalid: beret={z_br} <= head={z_hd}/markings={z_mk}"


def validate_emperor_penguin_invariants(catalog: dict[str, Any]) -> None:
    """Assert flat GROUND_Y=318 webbed feet, hidden boots & beret > head across all 4 angles for #13 Emperor Penguin."""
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
    sid = "emperor_penguin"
    fl_y = max_y(by_id[f"foot_l_{sid}"]["paths"])
    fr_y = max_y(by_id[f"foot_r_{sid}"]["paths"])
    assert abs(fl_y - fr_y) <= 0.1 and 317.5 <= fl_y <= 319.0, f"{sid} front feet invalid: l={fl_y} r={fr_y}"
    for sfx, split in (("_3q", 3), ("_prof", 3), ("_back", 3)):
        prims = by_id[f"leg_l_{sid}{sfx}"]["paths"]
        far_y, near_y = max_y(prims[:split]), max_y(prims[split:])
        assert abs(near_y - far_y) <= 0.1, f"{sid} leg_l{sfx}: uneven feet far={far_y} near={near_y}"
        assert 317.5 <= near_y <= 319.0, f"{sid} leg_l{sfx}: near foot {near_y} off ground plane"
    for psfx in ("", "__3q", "__prof", "__back"):
        assert by_id[f"hiking_boots{psfx}"]["speciesFits"][sid].get("hidden") is True, (
            f"{sid} hiking_boots{psfx} must be hidden for cohesive webbed feet"
        )

    def eff_z(part_id: str, slot: str, fit_key: str | None = None) -> int:
        p = by_id[part_id]
        base = p.get("baseZIndex", CANONICAL_SLOT_Z[slot])
        z_off = p["speciesFits"][fit_key].get("zOffset", 0) if fit_key else p.get("zOffset", 0)
        return int(base) + int(z_off)

    for sfx, psfx, label in (("", "", "FRONT"), ("_3q", "__3q", "3/4"), ("_prof", "__prof", "PROFILE"), ("_back", "__back", "BACK")):
        z_hd = eff_z(f"head_{sid}{sfx}", "head")
        z_br = eff_z(f"beret_guava{psfx}", "headwear", sid)
        assert z_br > z_hd, f"{sid} {label} z invalid: beret={z_br} <= head={z_hd}"


def validate_alpaca_invariants(catalog: dict[str, Any]) -> None:
    """Assert flat GROUND_Y=318 soles & beret > topknot > head > banana ears across all 4 angles for #14 Alpaca."""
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
    sid = "alpaca"
    for pid, fit_key, split in [
        ("hiking_boots", sid, 9),
        ("hiking_boots__3q", sid, 5),
        ("hiking_boots__prof", sid, 5),
        ("hiking_boots__back", sid, 6),
        (f"leg_l_{sid}_3q", None, 3),
        (f"leg_l_{sid}_prof", None, 3),
        (f"leg_l_{sid}_back", None, 2),
    ]:
        part = by_id[pid]
        prims = part["speciesFits"][fit_key]["paths"] if fit_key else part["paths"]
        far_y, near_y = max_y(prims[:split]), max_y(prims[split:])
        assert abs(near_y - far_y) <= 0.1, f"{sid} {pid}: uneven soles far={far_y} near={near_y}"
        assert 317.5 <= near_y <= 319.0, f"{sid} {pid}: near sole {near_y} off ground plane"

    def eff_z(part_id: str, slot: str, fit_key: str | None = None) -> int:
        p = by_id[part_id]
        base = p.get("baseZIndex", CANONICAL_SLOT_Z[slot])
        z_off = p["speciesFits"][fit_key].get("zOffset", 0) if fit_key else p.get("zOffset", 0)
        return int(base) + int(z_off)

    for sfx, psfx, label in (("", "", "FRONT"), ("_3q", "__3q", "3/4"), ("_prof", "__prof", "PROFILE")):
        z_hd = eff_z(f"head_{sid}{sfx}", "head")
        z_mk = eff_z(f"markings_{sid}{sfx}", "markings")
        z_br = eff_z(f"beret_guava{psfx}", "headwear", sid)
        z_ef = eff_z(f"ears_front_{sid}{sfx}", "ears_front")
        assert z_hd < z_mk < z_br < z_ef, f"{sid} {label} z invalid: head={z_hd} topknot={z_mk} beret={z_br} front_ears={z_ef}"
        if sfx == "_3q":
            z_eb = eff_z(f"ears_back_{sid}{sfx}", "ears_back")
            assert z_eb < z_hd, f"{sid} 3/4 far ear invalid: far={z_eb} >= head={z_hd}"
    z_bk_e = eff_z(f"ears_back_{sid}_back", "ears_back")
    z_bk_h = eff_z(f"head_{sid}_back", "head")
    z_bk_m = eff_z(f"markings_{sid}_back", "markings")
    z_bk_b = eff_z("beret_guava__back", "headwear", sid)
    assert z_bk_e < z_bk_h < z_bk_m < z_bk_b, f"{sid} BACK z invalid: ears={z_bk_e} head={z_bk_h} topknot={z_bk_m} beret={z_bk_b}"


def validate_smooth_dome_master_invariants(catalog: dict[str, Any], sid: str) -> None:
    """Assert flat GROUND_Y=318 soles & beret > head across all 4 angles for smooth-domed master birds (e.g. #16 Raven)."""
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
    for pid, fit_key, split in [
        ("hiking_boots", sid, 9),
        ("hiking_boots__3q", sid, 5),
        ("hiking_boots__prof", sid, 5),
        ("hiking_boots__back", sid, 6),
        (f"leg_l_{sid}_3q", None, 3),
        (f"leg_l_{sid}_prof", None, 3),
        (f"leg_l_{sid}_back", None, 2),
    ]:
        part = by_id[pid]
        prims = part["speciesFits"][fit_key]["paths"] if fit_key else part["paths"]
        far_y, near_y = max_y(prims[:split]), max_y(prims[split:])
        assert abs(near_y - far_y) <= 0.1, f"{sid} {pid}: uneven soles far={far_y} near={near_y}"
        assert 317.5 <= near_y <= 319.0, f"{sid} {pid}: near sole {near_y} off ground plane"

    def eff_z(part_id: str, slot: str, fit_key: str | None = None) -> int:
        p = by_id[part_id]
        base = p.get("baseZIndex", CANONICAL_SLOT_Z[slot])
        z_off = p["speciesFits"][fit_key].get("zOffset", 0) if fit_key else p.get("zOffset", 0)
        return int(base) + int(z_off)

    for sfx, psfx, label in (("", "", "FRONT"), ("_3q", "__3q", "3/4"), ("_prof", "__prof", "PROFILE"), ("_back", "__back", "BACK")):
        z_hd = eff_z(f"head_{sid}{sfx}", "head")
        z_br = eff_z(f"beret_guava{psfx}", "headwear", sid)
        assert z_br > z_hd, f"{sid} {label} z invalid: beret={z_br} <= head={z_hd}"


def validate_narwhal_invariants(catalog: dict[str, Any]) -> None:
    """Assert flat GROUND_Y=318 soles & 3D-coherent tusk/beret z-order across all 4 angles for #18 Narwhal."""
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
    sid = "narwhal"
    for pid, fit_key, split in [
        ("hiking_boots", sid, 9),
        ("hiking_boots__3q", sid, 5),
        ("hiking_boots__prof", sid, 5),
        ("hiking_boots__back", sid, 6),
        (f"leg_l_{sid}_3q", None, 3),
        (f"leg_l_{sid}_prof", None, 3),
        (f"leg_l_{sid}_back", None, 2),
    ]:
        part = by_id[pid]
        prims = part["speciesFits"][fit_key]["paths"] if fit_key else part["paths"]
        far_y, near_y = max_y(prims[:split]), max_y(prims[split:])
        assert abs(near_y - far_y) <= 0.1, f"{sid} {pid}: uneven soles far={far_y} near={near_y}"
        assert 317.5 <= near_y <= 319.0, f"{sid} {pid}: near sole {near_y} off ground plane"

    def eff_z(part_id: str, slot: str, fit_key: str | None = None) -> int:
        p = by_id[part_id]
        base = p.get("baseZIndex", CANONICAL_SLOT_Z[slot])
        z_off = p["speciesFits"][fit_key].get("zOffset", 0) if fit_key else p.get("zOffset", 0)
        return int(base) + int(z_off)

    for sfx, psfx, label in (("", "", "FRONT"), ("_3q", "__3q", "3/4"), ("_prof", "__prof", "PROFILE")):
        z_hd = eff_z(f"head_{sid}{sfx}", "head")
        z_mk = eff_z(f"markings_{sid}{sfx}", "markings")
        z_br = eff_z(f"beret_guava{psfx}", "headwear", sid)
        z_tk = eff_z(f"ears_front_{sid}{sfx}", "ears_front")
        assert z_hd < z_mk < z_br < z_tk, f"{sid} {label} z invalid: head={z_hd} mark={z_mk} beret={z_br} tusk={z_tk}"
    assert eff_z(f"ears_back_{sid}_back", "ears_back") < eff_z(f"head_{sid}_back", "head") < eff_z("beret_guava__back", "headwear", sid)




def validate_highland_cow_invariants(catalog: dict[str, Any]) -> None:
    """Assert flat GROUND_Y=318 soles & 3D-coherent lyre-horn/beret z-order across all 4 angles for #24 Highland Cow."""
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
    sid = "highland_cow"
    for pid, fit_key, split in [
        ("hiking_boots", sid, 9),
        ("hiking_boots__3q", sid, 5),
        ("hiking_boots__prof", sid, 5),
        ("hiking_boots__back", sid, 6),
        (f"leg_l_{sid}_3q", None, 3),
        (f"leg_l_{sid}_prof", None, 3),
        (f"leg_l_{sid}_back", None, 2),
    ]:
        part = by_id[pid]
        prims = part["speciesFits"][fit_key]["paths"] if fit_key else part["paths"]
        far_y, near_y = max_y(prims[:split]), max_y(prims[split:])
        assert abs(near_y - far_y) <= 0.1, f"{sid} {pid}: uneven soles far={far_y} near={near_y}"
        assert 317.5 <= near_y <= 319.0, f"{sid} {pid}: near sole {near_y} off ground plane"

    def eff_z(part_id: str, slot: str, fit_key: str | None = None) -> int:
        p = by_id[part_id]
        base = p.get("baseZIndex", CANONICAL_SLOT_Z[slot])
        z_off = p["speciesFits"][fit_key].get("zOffset", 0) if fit_key else p.get("zOffset", 0)
        return int(base) + int(z_off)

    for sfx, psfx, label in (("", "", "FRONT"), ("_3q", "__3q", "3/4"), ("_prof", "__prof", "PROFILE")):
        z_hd = eff_z(f"head_{sid}{sfx}", "head")
        z_mk = eff_z(f"markings_{sid}{sfx}", "markings")
        z_br = eff_z(f"beret_guava{psfx}", "headwear", sid)
        z_hr = eff_z(f"ears_front_{sid}{sfx}", "ears_front")
        assert z_hd < z_mk < z_br < z_hr, f"{sid} {label} z invalid: head={z_hd} bangs={z_mk} beret={z_br} horns={z_hr}"
    assert eff_z(f"ears_back_{sid}_3q", "ears_back") < eff_z(f"head_{sid}_3q", "head")
    assert eff_z(f"ears_back_{sid}_back", "ears_back") < eff_z(f"head_{sid}_back", "head") < eff_z("beret_guava__back", "headwear", sid)




def validate_tree_frog_invariants(catalog: dict[str, Any]) -> None:
    """Assert flat GROUND_Y=318 webbed feet, hidden boots & beret>head across all 4 angles for #26 Tree Frog."""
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
    sid = "tree_frog"
    for pid in ("hiking_boots", "hiking_boots__3q", "hiking_boots__prof", "hiking_boots__back"):
        assert by_id[pid]["speciesFits"][sid].get("hidden") is True, f"{sid} {pid} should hide boots"
    for pid, split in [(f"leg_l_{sid}_3q", 4), (f"leg_l_{sid}_prof", 4), (f"leg_l_{sid}_back", 4)]:
        prims = by_id[pid]["paths"]
        far_y, near_y = max_y(prims[:split]), max_y(prims[split:])
        assert abs(near_y - far_y) <= 0.1, f"{sid} {pid}: uneven webbed feet far={far_y} near={near_y}"
        assert 317.5 <= near_y <= 319.0, f"{sid} {pid}: webbed foot {near_y} off ground plane"
    for sfx, psfx in (("", ""), ("_3q", "__3q"), ("_prof", "__prof"), ("_back", "__back")):
        p_h = by_id[f"head_{sid}{sfx}"]
        p_b = by_id[f"beret_guava{psfx}"]
        z_h = int(p_h.get("baseZIndex", CANONICAL_SLOT_Z["head"])) + int(p_h.get("zOffset", 0))
        z_b = int(p_b.get("baseZIndex", CANONICAL_SLOT_Z["headwear"])) + int(p_b["speciesFits"][sid].get("zOffset", 0))
        assert z_b > z_h, f"{sid} {sfx}: beret={z_b} <= head={z_h}"
        if sfx != "_back":
            p_e = by_id.get(f"eyes_{sid}{sfx}")
            z_e = (int(p_e.get("baseZIndex", CANONICAL_SLOT_Z["eyes"])) + int(p_e.get("zOffset", 0))) if p_e else CANONICAL_SLOT_Z["eyes"]
            assert z_b < z_e, f"{sid} {sfx}: beret={z_b} must sit behind perched eyes={z_e}"


def validate_raccoon_invariants(catalog: dict[str, Any]) -> None:
    """Assert flat GROUND_Y=318 soles & 3D-coherent split ear/beret z-order across all 4 angles for #30 Raccoon."""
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
    sid = "raccoon"
    for pid, fit_key, split in [
        ("hiking_boots", sid, 9),
        ("hiking_boots__3q", sid, 5),
        ("hiking_boots__prof", sid, 5),
        ("hiking_boots__back", sid, 6),
        (f"leg_l_{sid}_3q", None, 3),
        (f"leg_l_{sid}_prof", None, 3),
        (f"leg_l_{sid}_back", None, 2),
    ]:
        part = by_id[pid]
        prims = part["speciesFits"][fit_key]["paths"] if fit_key else part["paths"]
        far_y, near_y = max_y(prims[:split]), max_y(prims[split:])
        assert abs(near_y - far_y) <= 0.1, f"{sid} {pid}: uneven soles far={far_y} near={near_y}"
        assert 317.5 <= near_y <= 319.0, f"{sid} {pid}: near sole {near_y} off ground plane"

    def eff_z(part_id: str, slot: str, fit_key: str | None = None) -> int:
        p = by_id[part_id]
        base = p.get("baseZIndex", CANONICAL_SLOT_Z[slot])
        z_off = p["speciesFits"][fit_key].get("zOffset", 0) if fit_key else p.get("zOffset", 0)
        return int(base) + int(z_off)

    for sfx, psfx, label in (("", "", "FRONT"), ("_3q", "__3q", "3/4"), ("_prof", "__prof", "PROFILE")):
        z_hd = eff_z(f"head_{sid}{sfx}", "head")
        z_mk = eff_z(f"markings_{sid}{sfx}", "markings")
        z_br = eff_z(f"beret_guava{psfx}", "headwear", sid)
        z_er = eff_z(f"ears_front_{sid}{sfx}", "ears_front")
        assert z_hd < z_mk < z_br < z_er, f"{sid} {label} z invalid: head={z_hd} mask={z_mk} beret={z_br} ears={z_er}"
    assert eff_z(f"ears_back_{sid}_3q", "ears_back") < eff_z(f"head_{sid}_3q", "head")
    assert eff_z(f"ears_back_{sid}_back", "ears_back") < eff_z(f"head_{sid}_back", "head") < eff_z("beret_guava__back", "headwear", sid)


def write_pack() -> tuple[Path, int, int, str]:
    catalog = build_catalog_dict()
    validate_zero_facial_strokes(catalog)
    for master_sid in ("red_fox", "capybara", "barn_owl", "tuxedo_cat", "cottontail_rabbit", "grizzly_bear", "sea_otter", "corgi", "red_panda", "shiba_inu", "hedgehog", "tanuki", "koala", "snow_leopard", "fennec_fox"):
        validate_master_species_invariants(catalog, master_sid)
    validate_triceratops_invariants(catalog)
    validate_octopus_invariants(catalog)
    validate_emperor_penguin_invariants(catalog)
    validate_alpaca_invariants(catalog)
    validate_smooth_dome_master_invariants(catalog, "raven")
    validate_smooth_dome_master_invariants(catalog, "t_rex")
    validate_smooth_dome_master_invariants(catalog, "stegosaurus")
    validate_smooth_dome_master_invariants(catalog, "sea_turtle")
    validate_smooth_dome_master_invariants(catalog, "axolotl")
    validate_smooth_dome_master_invariants(catalog, "blue_whale")
    validate_smooth_dome_master_invariants(catalog, "brachiosaurus")
    validate_raccoon_invariants(catalog)
    validate_smooth_dome_master_invariants(catalog, "atlantic_puffin")
    validate_smooth_dome_master_invariants(catalog, "ankylosaurus")
    validate_smooth_dome_master_invariants(catalog, "parasaurolophus")
    validate_smooth_dome_master_invariants(catalog, "flamingo")
    validate_smooth_dome_master_invariants(catalog, "kingfisher")
    validate_smooth_dome_master_invariants(catalog, "pangolin")
    validate_narwhal_invariants(catalog)
    validate_highland_cow_invariants(catalog)
    validate_tree_frog_invariants(catalog)
    validate_blazer_invariants(catalog)
    validate_kimono_invariants(catalog)
    validate_beanie_invariants(catalog)
    validate_cateye_invariants(catalog)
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
