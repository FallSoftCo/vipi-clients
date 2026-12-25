"""Generates canonical cross-platform golden test vectors for Mirror v3 (Kotlin & Swift)."""

from __future__ import annotations

import json
from pathlib import Path
import sys
from typing import Any

ROOT = Path(__file__).resolve().parents[2]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from scripts.mirror_v3.render_proof import eval_rig
from scripts.mirror_v3.schema import CANONICAL_SLOT_Z, gzip_size, sha256_hex

PACK_JSON_PATH = ROOT / "data" / "mirror" / "core-pack-v3.json"
OUT_PATH = ROOT / "qa" / "protocol" / "mirror" / "mirror-v3-fullbody-vectors.json"


def main() -> None:
    raw_text = PACK_JSON_PATH.read_text(encoding="utf-8")
    catalog = json.loads(raw_text)
    sha = sha256_hex(raw_text)
    gz_len = gzip_size(raw_text)

    parts_by_id = {p["partId"]: p for p in catalog["parts"]}

    # 1. Walking stride + clip kinematics vectors across species
    anim_cases: list[dict[str, Any]] = []
    probes = [
        ("red_fox", "walking_stroll", 0, ["hips", "leg_l", "leg_r", "foot_l", "foot_r", "arm_l", "arm_r", "tail"]),
        ("red_fox", "walking_stroll", 250, ["hips", "leg_l", "leg_r", "head"]),
        ("red_fox", "walking_stroll", 500, ["hips", "leg_l", "leg_r", "foot_l", "foot_r", "arm_l", "arm_r"]),
        ("red_fox", "walking_stroll", 750, ["hips", "leg_l", "leg_r"]),
        ("capybara", "walking_stroll", 0, ["hips", "leg_l", "leg_r", "arm_r"]),
        ("corgi", "walking_stroll", 500, ["hips", "leg_l", "leg_r", "ear_l", "ear_r"]),
        ("red_fox", "wave_hi", 0, ["arm_r", "head", "tail"]),
        ("red_fox", "wave_hi", 250, ["arm_r", "head", "tail"]),
        ("red_fox", "wave_hi", 750, ["arm_r", "head", "tail"]),
        ("red_panda", "happy_hop", 450, ["hips", "arm_l", "arm_r", "ear_l", "ear_r"]),
        ("red_panda", "celebrate", 260, ["hips", "arm_l", "arm_r", "leg_l", "leg_r"]),
        ("barn_owl", "reading_book", 800, ["head", "arm_l", "arm_r"]),
        ("capybara", "sip_coffee", 1400, ["head", "arm_r"]),
        ("red_panda", "idle_breathe", 2000, ["torso", "hips", "head", "tail"]),
        ("red_fox", "listening_music", 300, ["hips", "head", "ear_l", "ear_r"]),
        ("red_fox", "stargaze", 1200, ["head", "arm_l", "arm_r"]),
    ]
    for sid, cid, t_ms, bone_ids in probes:
        sp = catalog["species"][sid]
        world, overrides = eval_rig(catalog, sp, cid, float(t_ms))
        bone_mats = {bid: [round(x, 6) for x in world[bid]] for bid in bone_ids}
        anim_cases.append({
            "name": f"{sid}_{cid}_{t_ms}ms",
            "species_id": sid,
            "clip_id": cid,
            "time_ms": t_ms,
            "expected_bones": bone_mats,
            "expected_slot_overrides": dict(sorted(overrides.items())),
        })

    # 2. Per-species fit & framing vectors
    fit_cases: list[dict[str, Any]] = []
    for sid in ("red_fox", "capybara", "barn_owl", "cottontail_rabbit", "grizzly_bear", "tree_frog", "emperor_penguin", "corgi"):
        sp = catalog["species"][sid]
        # Equip identical full-body wardrobe
        merged = dict(sp["defaultParts"])
        merged.update({
            "headwear": "beanie_knit",
            "glasses": "glasses_round",
            "scarf": "scarf_knit",
            "outfit_base": "hoodie_cozy",
            "outfit_outer": "trench_editorial",
            "bottoms": "jeans_cuffed",
            "shoes": "sneakers_canvas",
            "prop_hand": "coffee_cup",
        })
        hidden_slots = []
        fit_slots = []
        sub_layer_count = 0
        for slot in sorted(merged.keys()):
            pid = merged[slot]
            part = parts_by_id.get(pid)
            if not part:
                continue
            fit = part.get("speciesFits", {}).get(sid)
            if fit is not None:
                fit_slots.append(slot)
                if fit.get("hidden"):
                    hidden_slots.append(slot)
                    continue
            prims = fit["paths"] if fit and "paths" in fit else part["paths"]
            def_bone = fit.get("boneId", part["boneId"]) if fit else part["boneId"]
            prev_bone = None
            for pr in prims:
                b = pr.get("boneId") or def_bone
                if b != prev_bone:
                    sub_layer_count += 1
                    prev_bone = b
        fit_cases.append({
            "name": f"wardrobe_fit_{sid}",
            "species_id": sid,
            "expected_fit_slots": sorted(fit_slots),
            "expected_hidden_slots": sorted(hidden_slots),
            "expected_layer_count": sub_layer_count,
            "expected_portrait_crop_y": sp["portraitCrop"]["centerY"],
            "expected_portrait_crop_size": sp["portraitCrop"]["size"],
        })

    # 3. First-class multi-perspective viewAngle turnaround & fallback vectors
    view_angle_cases: list[dict[str, Any]] = []
    angle_probes = [
        ("red_fox", "front"),
        ("red_fox", "three_quarter_right"),
        ("red_fox", "three_quarter_left"),
        ("red_fox", "profile_right"),
        ("red_fox", "back"),
        ("capybara", "back"),
        ("barn_owl", "profile_right"),
        ("red_panda", "three_quarter_left"),
        ("corgi", "three_quarter_right"),
        ("corgi", "profile_right"),
        ("corgi", "back"),
    ]
    for sid, ang in angle_probes:
        sp = catalog["species"][sid]
        eff = "three_quarter_right" if ang == "three_quarter_left" else ang
        by_ang = sp.get("defaultPartsByAngle", {}).get(eff) if eff != "front" else None
        used_fallback = eff != "front" and by_ang is None
        resolved = "front" if used_fallback else eff
        mirror_h = (not used_fallback) and ang == "three_quarter_left"
        active_map = by_ang if by_ang is not None else sp["defaultParts"]
        view_angle_cases.append({
            "name": f"{sid}_{ang}",
            "species_id": sid,
            "view_angle": ang,
            "expected_resolved_angle": resolved,
            "expected_mirror_horizontal": mirror_h,
            "expected_used_fallback": used_fallback,
            "expected_head_part_id": active_map.get("head"),
            "expected_bottoms_part_id": active_map.get("bottoms"),
        })

    # 4. Pack audit + combined payload
    payload = {
        "schema_version": 3,
        "format": "vipi-mirror-core-pack-v3",
        "pack_audit": {
            "species_count": len(catalog["species"]),
            "species_ids": sorted(catalog["species"].keys()),
            "part_count": len(catalog["parts"]),
            "clip_count": len(catalog["clips"]),
            "bone_count": len(catalog["skeleton"]),
            "full_body_viewbox": catalog["fullBodyViewBox"],
            "canonical_json_sha256": sha,
            "gzip_bytes": gz_len,
            "max_gzip_bytes": 1310720,
        },
        "family_counts": {
            fam: sum(1 for sp in catalog["species"].values() if sp.get("family") == fam)
            for fam in sorted({sp.get("family", "woodland") for sp in catalog["species"].values()})
        },
        "v4_biome_part_checks": [
            {"part_id": "fisherman_cable_knit", "expected_biome": "rural"},
            {"part_id": "denim_overalls", "expected_biome": "rural"},
            {"part_id": "cozy_cardigan", "expected_biome": "suburban"},
            {"part_id": "tailored_overcoat", "expected_biome": "urban"},
            {"part_id": "cropped_bomber", "expected_biome": "urban"},
            {"part_id": "hijab", "expected_biome": "universal"},
        ],
        "v4_species_family_checks": [
            {"species_id": "octopus", "expected_family": "sea_creature"},
            {"species_id": "narwhal", "expected_family": "sea_creature"},
            {"species_id": "axolotl", "expected_family": "sea_creature"},
            {"species_id": "sea_turtle", "expected_family": "sea_creature"},
            {"species_id": "t_rex", "expected_family": "dinosaur"},
            {"species_id": "triceratops", "expected_family": "dinosaur"},
            {"species_id": "stegosaurus", "expected_family": "dinosaur"},
            {"species_id": "parasaurolophus", "expected_family": "dinosaur"},
            {"species_id": "highland_cow", "expected_family": "woodland"},
            {"species_id": "kingfisher", "expected_family": "bird"},
            {"species_id": "pangolin", "expected_family": "wild_exotic"},
        ],
        "animation_cases": anim_cases,
        "species_fit_cases": fit_cases,
        "view_angle_cases": view_angle_cases,
        "expression_ids": [
            "calm_warm", "joyful_smile", "laughing_crinkle", "curious_tilt", "sleepy_cozy",
            "focused_reading", "surprised_oh", "shy_blush", "determined", "playful_wink",
        ],
        "total_vector_count": len(anim_cases) + len(fit_cases) + len(view_angle_cases) + 10 + 17 + 1,
    }
    OUT_PATH.parent.mkdir(parents=True, exist_ok=True)
    OUT_PATH.write_text(json.dumps(payload, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    print(f"Wrote {OUT_PATH}: total_vectors={payload['total_vector_count']} gz={gz_len:,} B sha256={sha}")


if __name__ == "__main__":
    main()
