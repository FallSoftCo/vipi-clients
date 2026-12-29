#!/usr/bin/env python3
"""Audit compiled VSL2 direct-pair packs, measure matrix storage projection, and extract before-vs-after proofs."""

from __future__ import annotations

import argparse
import gzip
import importlib.util
import json
from pathlib import Path
import sys
from typing import Any

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from scripts.slang_lang_profiles import PROFILES  # noqa: E402
from scripts.slang_pair_codec import Vsl2PairPack  # noqa: E402

_build_spec = importlib.util.spec_from_file_location(
    "build_slang_pair_packs", ROOT / "scripts/build-slang-pair-packs.py"
)
assert _build_spec is not None and _build_spec.loader is not None
PAIR_BUILD = importlib.util.module_from_spec(_build_spec)
_build_spec.loader.exec_module(PAIR_BUILD)

FULL_MATRIX_PAIRS = (
    65 * 64 // 2
)  # 2,080 unordered bidirectional pairs = 4,160 directions


def audit_catalog(
    catalog_path: Path, dist_dir: Path, overlays_dir: Path
) -> dict[str, Any]:
    cat = json.loads(catalog_path.read_text(encoding="utf-8"))
    rows: list[dict[str, Any]] = []
    violations: list[str] = []

    for meta in cat.get("pairs", []):
        pair_id = meta["pair"]
        lang_a = meta["lang_a"]
        lang_b = meta["lang_b"]
        gz_path = dist_dir / meta["remote_path"]
        if not gz_path.is_file():
            violations.append(f"[{pair_id}] Missing staged gzip binary: {gz_path}")
            continue
        gz_bytes = gz_path.read_bytes()
        raw_bytes = gzip.decompress(gz_bytes)
        pack = Vsl2PairPack(raw_bytes)

        if len(raw_bytes) >= PAIR_BUILD.MAX_RAW_PAIR_BYTES:
            violations.append(
                f"[{pair_id}] Raw bytes {len(raw_bytes)} >= {PAIR_BUILD.MAX_RAW_PAIR_BYTES}"
            )

        # Verify zero slashes & zero illegal folded aliases across every compiled record
        slash_leaks = 0
        illegal_folds = 0
        for d, src_lang in ((0, lang_a), (1, lang_b)):
            allow_fold = PROFILES[src_lang].accent_fold_safe
            for rec in pack.iter_direction(d):
                if (
                    " / " in rec.key
                    or " / " in rec.target
                    or "／" in rec.key
                    or "／" in rec.target
                ):
                    slash_leaks += 1
                if not allow_fold and rec.is_folded_alias:
                    illegal_folds += 1
        fp_errs = PAIR_BUILD.validate_pair_negative_corpus(pack)
        if slash_leaks:
            violations.append(f"[{pair_id}] {slash_leaks} slash leak(s)")
        if illegal_folds:
            violations.append(f"[{pair_id}] {illegal_folds} illegal folded alias(es)")
        violations.extend(fp_errs)

        ov_path = overlays_dir / f"{pair_id}.json"
        ov = (
            json.loads(ov_path.read_text(encoding="utf-8")) if ov_path.is_file() else {}
        )
        rows.append(
            {
                "pair": pair_id,
                "ab_count": pack.ab_count,
                "ba_count": pack.ba_count,
                "cultural_ab": meta["cultural_ab_count"],
                "cultural_ba": meta["cultural_ba_count"],
                "curated_ab": len(ov.get("curated_idioms_ab", [])),
                "curated_ba": len(ov.get("curated_idioms_ba", [])),
                "refined_ab": meta["refined_ab_count"],
                "refined_ba": meta["refined_ba_count"],
                "raw_bytes": len(raw_bytes),
                "gzip_bytes": len(gz_bytes),
                "sample_refinements": [
                    {
                        "source": r["source"],
                        "before_bridge": r.get("before_bridge", ""),
                        "direct_refined": r["target"],
                        "reason": r.get("reason", ""),
                    }
                    for r in ov.get("refinements_ab", [])
                    if r.get("before_bridge")
                ][:5],
                "sample_cultural": [
                    {
                        "source": c["source"],
                        "target": c["target"],
                        "register": c.get("register", ""),
                        "gloss": c.get("gloss", ""),
                    }
                    for c in ov.get("cultural_pairs_ab", [])
                ][:5],
            }
        )

    n = len(rows)
    avg_raw = sum(r["raw_bytes"] for r in rows) / n if n else 0.0
    avg_gz = sum(r["gzip_bytes"] for r in rows) / n if n else 0.0
    return {
        "ok": len(violations) == 0 and n > 0,
        "pair_count": n,
        "direction_count": n * 2,
        "total_raw_bytes": sum(r["raw_bytes"] for r in rows),
        "total_gzip_bytes": sum(r["gzip_bytes"] for r in rows),
        "avg_raw_bytes": round(avg_raw),
        "avg_gzip_bytes": round(avg_gz),
        "projected_full_matrix_pairs": FULL_MATRIX_PAIRS,
        "projected_full_matrix_gzip_mb": round(
            (avg_gz * FULL_MATRIX_PAIRS) / (1024 * 1024), 1
        ),
        "projected_full_matrix_raw_mb": round(
            (avg_raw * FULL_MATRIX_PAIRS) / (1024 * 1024), 1
        ),
        "violations": violations,
        "pairs": rows,
    }


def main() -> int:
    parser = argparse.ArgumentParser(
        description="Audit compiled VSL2 direct-pair packs."
    )
    parser.add_argument("--catalog", type=Path, default=PAIR_BUILD.DEFAULT_CATALOG_OUT)
    parser.add_argument("--dist-dir", type=Path, required=True)
    parser.add_argument(
        "--overlays-dir", type=Path, default=PAIR_BUILD.DEFAULT_OVERLAYS_DIR
    )
    args = parser.parse_args()
    report = audit_catalog(args.catalog, args.dist_dir, args.overlays_dir)
    print(json.dumps(report, indent=2, ensure_ascii=False))
    return 0 if report["ok"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
