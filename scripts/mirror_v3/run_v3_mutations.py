"""Empirical mutation harness for Mirror v3 cross-platform pure-core invariants."""

from __future__ import annotations

import os
from pathlib import Path
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[2]

MUTATIONS: list[tuple[str, str, str, str]] = [
    (
        "M1_disable_species_fit_lookup",
        "android/core/src/main/kotlin/co/fallsoft/vipi/mirror/MirrorLayerGraph.kt",
        "val fit = candidate.speciesFits[angleFitKey] ?: candidate.speciesFits[speciesId]",
        "val fit: MirrorSpeciesFit? = null",
    ),
    (
        "M2_ignore_hidden_species_fit",
        "android/core/src/main/kotlin/co/fallsoft/vipi/mirror/MirrorLayerGraph.kt",
        "if (fit.hidden) continue",
        "if (false && fit.hidden) continue",
    ),
    (
        "M3_disable_species_bone_pivots",
        "android/core/src/main/kotlin/co/fallsoft/vipi/mirror/MirrorLayerGraph.kt",
        "if (species.bonePivots.isEmpty()) {",
        "if (true || species.bonePivots.isEmpty()) {",
    ),
    (
        "M4_disable_anti_ghosting_hidden_bones",
        "android/core/src/main/kotlin/co/fallsoft/vipi/mirror/MirrorLayerGraph.kt",
        "if (primBone in hiddenBones) continue",
        "if (false && primBone in hiddenBones) continue",
    ),
    (
        "M5_wrong_fullbody_height",
        "android/core/src/main/kotlin/co/fallsoft/vipi/mirror/MirrorLayerGraph.kt",
        "if (framing == MirrorFraming.FULL_BODY && species.fullBody) {",
        "if (false && framing == MirrorFraming.FULL_BODY && species.fullBody) {",
    ),
    (
        "M6_drop_applied_fit_tracking",
        "android/core/src/main/kotlin/co/fallsoft/vipi/mirror/MirrorLayerGraph.kt",
        "appliedFits[slot] = speciesId",
        "Unit",
    ),
    (
        "M7_disable_sha256_check",
        "android/core/src/main/kotlin/co/fallsoft/vipi/mirror/MirrorV3CatalogCodec.kt",
        "if (expectedSha256 != null && MirrorPackCodec.sha256Hex(rawJson) != expectedSha256) {",
        "if (false && expectedSha256 != null && MirrorPackCodec.sha256Hex(rawJson) != expectedSha256) {",
    ),
    (
        "M8_reject_outfit_tint_role",
        "android/core/src/main/kotlin/co/fallsoft/vipi/mirror/MirrorPathSandbox.kt",
        "base == \"outfit_tint\" ||",
        "",
    ),
    (
        "M9_collapse_prim_bone_grouping",
        "android/core/src/main/kotlin/co/fallsoft/vipi/mirror/MirrorLayerGraph.kt",
        "val primBone = prim.boneId ?: entry.effectiveBoneId",
        "val primBone = entry.effectiveBoneId",
    ),
    (
        "M10_ignore_fit_z_offset",
        "android/core/src/main/kotlin/co/fallsoft/vipi/mirror/MirrorLayerGraph.kt",
        "val effectiveZ = candidate.effectiveZ(fit?.zOffset)",
        "val effectiveZ = candidate.effectiveZ(null)",
    ),
    (
        "M11_ignore_view_angle_parts",
        "android/core/src/main/kotlin/co/fallsoft/vipi/mirror/MirrorLayerGraph.kt",
        "val baseSlots = angleParts ?: species.defaultParts",
        "val baseSlots = species.defaultParts",
    ),
    (
        "M12_break_angle_fallback_flag",
        "android/core/src/main/kotlin/co/fallsoft/vipi/mirror/MirrorLayerGraph.kt",
        "val usedAngleFallback = effAngle != MirrorViewAngle.FRONT && angleParts == null",
        "val usedAngleFallback = false",
    ),
    (
        "M13_disable_mirror_horizontal",
        "android/core/src/main/kotlin/co/fallsoft/vipi/mirror/MirrorLayerGraph.kt",
        "val mirrorHorizontal = !usedAngleFallback && viewAngle.isMirroredHorizontal",
        "val mirrorHorizontal = false",
    ),
    (
        "M14_break_expression_eyes_override",
        "android/core/src/main/kotlin/co/fallsoft/vipi/mirror/MirrorModels.kt",
        '"eyes" to "expr_eyes_$wireName",',
        '"eyes" to "expr_eyes_calm_warm",',
    ),
    (
        "M15_break_expression_brows_override",
        "android/core/src/main/kotlin/co/fallsoft/vipi/mirror/MirrorModels.kt",
        '"eyebrows" to "expr_brows_$wireName",',
        '"eyebrows" to "expr_brows_calm_warm",',
    ),
    (
        "M16_break_expression_wire_lookup",
        "android/core/src/main/kotlin/co/fallsoft/vipi/mirror/MirrorModels.kt",
        "fun fromWireName(raw: String): MirrorExpression? = entries.firstOrNull {",
        "fun fromWireName(raw: String): MirrorExpression? = null; private fun _unused(raw: String): MirrorExpression? = entries.firstOrNull {",
    ),
    (
        "M17_ignore_species_family_decode",
        "android/core/src/main/kotlin/co/fallsoft/vipi/mirror/MirrorV3CatalogCodec.kt",
        'm["family"]?.asStringOrNull()?.let(MirrorSpeciesFamily::fromWireName)',
        "null",
    ),
    (
        "M18_ignore_part_biome_decode",
        "android/core/src/main/kotlin/co/fallsoft/vipi/mirror/MirrorV3CatalogCodec.kt",
        "speciesFits = fits,\n                    biome = biome,",
        "speciesFits = fits,\n                    biome = MirrorOutfitBiome.UNIVERSAL,",
    ),
    (
        "M19_break_dinosaur_family_wire",
        "android/core/src/main/kotlin/co/fallsoft/vipi/mirror/MirrorModels.kt",
        'DINOSAUR("dinosaur"),',
        'DINOSAUR("dino_wrong"),',
    ),
    (
        "M20_break_urban_biome_wire",
        "android/core/src/main/kotlin/co/fallsoft/vipi/mirror/MirrorModels.kt",
        'URBAN("urban"),',
        'URBAN("urban_wrong"),',
    ),
    (
        "M21_ignore_view_angle_species_fit",
        "android/core/src/main/kotlin/co/fallsoft/vipi/mirror/MirrorLayerGraph.kt",
        "val fit = candidate.speciesFits[angleFitKey] ?: candidate.speciesFits[speciesId]",
        "val fit = candidate.speciesFits[speciesId]",
    ),
    (
        "M22_ignore_wardrobe_angle_variant",
        "android/core/src/main/kotlin/co/fallsoft/vipi/mirror/MirrorLayerGraph.kt",
        "var candidate = angleVariant ?: catalog.parts[requestedPartId]",
        "var candidate = catalog.parts[requestedPartId]",
    ),
    (
        "M23_ignore_back_rig_suppression",
        "android/core/src/main/kotlin/co/fallsoft/vipi/mirror/MirrorLayerGraph.kt",
        "if (resolvedAngle == MirrorViewAngle.BACK && slot in BACK_SUPPRESSED_RIG_SLOTS) {",
        "if (false && resolvedAngle == MirrorViewAngle.BACK && slot in BACK_SUPPRESSED_RIG_SLOTS) {",
    ),
]


def run_test(env: dict[str, str]) -> bool:
    cmd = [
        "./android/gradlew", "-p", "android", ":core:test",
        "--tests", "co.fallsoft.vipi.mirror.MirrorV3FullBodyCoreTest",
        "--quiet",
    ]
    res = subprocess.run(cmd, cwd=ROOT, env=env, capture_output=True, text=True)
    return res.returncode == 0


def main() -> None:
    sdk = os.environ.get("ANDROID_HOME") or str(Path.home() / "Android/Sdk")
    env = dict(os.environ)
    env["ANDROID_HOME"] = sdk
    env["ANDROID_SDK_ROOT"] = sdk

    killed = 0
    survived: list[str] = []
    for name, rel, target, repl in MUTATIONS:
        path = ROOT / rel
        orig = path.read_text(encoding="utf-8")
        if orig.count(target) != 1:
            print(f"SKIP/BAD_TARGET {name}: count={orig.count(target)}")
            sys.exit(2)
        try:
            path.write_text(orig.replace(target, repl, 1), encoding="utf-8")
            passed = run_test(env)
            if not passed:
                killed += 1
                print(f"KILLED   {name}")
            else:
                survived.append(name)
                print(f"SURVIVED {name}")
        finally:
            path.write_text(orig, encoding="utf-8")

    print(f"\nSUMMARY: {killed}/{len(MUTATIONS)} mutants killed")
    if survived:
        print(f"SURVIVED LIST: {survived}")
        sys.exit(1)


if __name__ == "__main__":
    main()
