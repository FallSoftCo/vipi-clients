"""Invariant validators for gold-standard multi-angle Mirror wardrobe pieces."""

from __future__ import annotations

from typing import Any

from scripts.mirror_v3.schema import CANONICAL_SLOT_Z


def _check_part_budget_and_zero_strokes(by_id: dict[str, dict[str, Any]], base_pid: str, max_paths: int = 32) -> None:
    for suf in ("", "__3q", "__prof", "__back"):
        pid = f"{base_pid}{suf}"
        part = by_id[pid]
        fits = part.get("speciesFits") or {}
        assert len(fits) >= 36, f"{pid}: expected >=36 speciesFits, got {len(fits)}"
        for sid, fit in fits.items():
            if fit.get("hidden"):
                continue
            prims = fit.get("paths") or []
            assert len(prims) <= max_paths, f"{pid}:{sid} has {len(prims)} paths (> {max_paths})"
            for pr in prims:
                assert not pr.get("strokeRole") and not pr.get("strokeWidth"), f"{pid}:{sid} has stroke!"


def validate_blazer_invariants(catalog: dict[str, Any]) -> None:
    """Assert 0 strokes, <=32 paths & 36/36 fits across all 4 angles for turtleneck_blazer."""
    by_id = {p["partId"]: p for p in catalog["parts"]}
    _check_part_budget_and_zero_strokes(by_id, "turtleneck_blazer", max_paths=32)


def validate_kimono_invariants(catalog: dict[str, Any]) -> None:
    """Assert 0 strokes, <=32 paths & 36/36 fits across all 4 angles for kimono_haori."""
    by_id = {p["partId"]: p for p in catalog["parts"]}
    _check_part_budget_and_zero_strokes(by_id, "kimono_haori", max_paths=32)


def validate_beanie_invariants(catalog: dict[str, Any]) -> None:
    """Assert 0 strokes, <=32 paths & exact 3D z-order parity with beret_guava across all 36x4 angles."""
    by_id = {p["partId"]: p for p in catalog["parts"]}
    _check_part_budget_and_zero_strokes(by_id, "beanie_knit", max_paths=32)
    for suf in ("", "__3q", "__prof", "__back"):
        beret = by_id[f"beret_guava{suf}"]
        beanie = by_id[f"beanie_knit{suf}"]
        b_base = int(beret.get("baseZIndex", CANONICAL_SLOT_Z["headwear"]))
        k_base = int(beanie.get("baseZIndex", CANONICAL_SLOT_Z["headwear"]))
        for sid, bfit in beret["speciesFits"].items():
            kfit = beanie["speciesFits"][sid]
            bz = b_base + int(bfit.get("zOffset", 0))
            kz = k_base + int(kfit.get("zOffset", 0))
            assert bz == kz, f"beanie_knit{suf}:{sid} z={kz} != beret_guava z={bz}"


def validate_cateye_invariants(catalog: dict[str, Any]) -> None:
    """Assert 0 strokes, <=32 paths, effectiveZ=104 behind nose_muzzle & 36x4 angle keys for cat_eye_glasses."""
    by_id = {p["partId"]: p for p in catalog["parts"]}
    part = by_id["cat_eye_glasses"]
    base_z = int(part.get("baseZIndex", CANONICAL_SLOT_Z["glasses"]))
    fits = part.get("speciesFits") or {}
    assert len(fits) == 144, f"cat_eye_glasses: expected 144 angle fits, got {len(fits)}"
    for key, fit in fits.items():
        if key.endswith("@back"):
            assert fit.get("hidden"), f"cat_eye_glasses:{key} must be hidden on BACK"
            continue
        eff_z = base_z + int(fit.get("zOffset", 0))
        assert eff_z == 104, f"cat_eye_glasses:{key} effZ={eff_z} != 104"
        prims = fit.get("paths") or []
        assert len(prims) <= 32, f"cat_eye_glasses:{key} has {len(prims)} paths"
        for pr in prims:
            assert not pr.get("strokeRole") and not pr.get("strokeWidth"), f"cat_eye_glasses:{key} has stroke!"
