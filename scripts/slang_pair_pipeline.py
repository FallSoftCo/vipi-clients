#!/usr/bin/env python3
"""Resumable workspace prep, chunk merger, QA linter, and audit reporter for VSL2 direct pairs."""

from __future__ import annotations

import argparse
from collections import Counter
import importlib.util
import json
from pathlib import Path
import re
import sys
from typing import Any

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from scripts.slang_lang_profiles import PROFILES  # noqa: E402
from scripts.slang_normalizer import normalize_for_lookup  # noqa: E402
from scripts.slang_pair_codec import canonical_pair_langs  # noqa: E402

_build_spec = importlib.util.spec_from_file_location(
    "build_slang_pair_packs", ROOT / "scripts/build-slang-pair-packs.py"
)
assert _build_spec is not None and _build_spec.loader is not None
PAIR_BUILD = importlib.util.module_from_spec(_build_spec)
_build_spec.loader.exec_module(PAIR_BUILD)

CHUNK_SIZE = 1000
_NUMBER_PREFIX_RE = re.compile(r"^\d+[\.\):\-]\s*")


def _clean_phrase(text: str, lang: str, polarity: str) -> str:
    profile = PROFILES[lang]
    s = " ".join(str(text).strip().split())
    s = _NUMBER_PREFIX_RE.sub("", s)
    s = s.strip("\"'`«»“”‘’ ")
    if " / " in s:
        s = s.split(" / ", 1)[0].strip()
    if "／" in s:
        s = s.split("／", 1)[0].strip()
    s = s.rstrip(".।。")
    if lang == "el" and s.endswith(";"):
        s = s[:-1] + "?"
    if polarity == "question":
        s = s.rstrip("?؟？!; ")
        if s:
            s = s + profile.question_mark
        if lang == "es" and s and not s.startswith("¿"):
            s = "¿" + s
    elif polarity == "exclamation":
        s = s.rstrip("!！ ")
        if s:
            s = s + ("！" if lang in ("ja", "zh") else "!")
    return s.strip()


def prepare_pair_workspace(
    pair_id: str,
    work_dir: Path,
    *,
    sources_dir: Path = PAIR_BUILD.DEFAULT_SOURCES_DIR,
    canonical_en_path: Path = PAIR_BUILD.DEFAULT_CANONICAL_EN,
) -> dict[str, Any]:
    """Extract 5,000 aligned rows (5 x 1,000 TSV chunks) and curated native Sec 1 idioms."""
    raw_a, raw_b = pair_id.split("-", 1)
    lang_a, lang_b = canonical_pair_langs(raw_a, raw_b)
    canon_pair = f"{lang_a}-{lang_b}"

    en_doc = json.loads(canonical_en_path.read_text(encoding="utf-8"))
    src_a = json.loads((sources_dir / f"{lang_a}.json").read_text(encoding="utf-8"))
    src_b = json.loads((sources_dir / f"{lang_b}.json").read_text(encoding="utf-8"))

    map_a = {
        str(x.get("en") or "").strip(): PAIR_BUILD._clean_base_slash(
            str(x.get("local") or "")
        )
        for x in src_a.get("en_to_local", [])
    }
    map_b = {
        str(x.get("en") or "").strip(): PAIR_BUILD._clean_base_slash(
            str(x.get("local") or "")
        )
        for x in src_b.get("en_to_local", [])
    }

    pair_dir = work_dir / canon_pair
    (pair_dir / "inputs").mkdir(parents=True, exist_ok=True)
    (pair_dir / "outputs").mkdir(parents=True, exist_ok=True)

    rows: list[dict[str, Any]] = []
    for p in en_doc["phrases"]:
        en = str(p["en"]).strip()
        a_txt = map_a.get(en, "")
        b_txt = map_b.get(en, "")
        if not a_txt or not b_txt:
            continue
        rows.append(
            {
                "id": int(p["id"]),
                "domain": str(p.get("domain") or ""),
                "polarity": str(p.get("polarity") or "neutral"),
                "register": str(p.get("register") or "casual"),
                "en": en,
                "a": a_txt,
                "b": b_txt,
            }
        )

    # Identify bridge collisions (multiple concepts sharing same A or B text)
    cnt_a = Counter(r["a"] for r in rows)
    cnt_b = Counter(r["b"] for r in rows)

    chunk_files: list[str] = []
    for idx in range(0, len(rows), CHUNK_SIZE):
        cnum = (idx // CHUNK_SIZE) + 1
        chunk = rows[idx : idx + CHUNK_SIZE]
        lines = ["id\tpol\tdomain\ten\t" + lang_a + "\t" + lang_b + "\tdup"]
        for r in chunk:
            dup_flag = ""
            if cnt_a[r["a"]] > 1 and cnt_b[r["b"]] > 1:
                dup_flag = "ab"
            elif cnt_a[r["a"]] > 1:
                dup_flag = "a"
            elif cnt_b[r["b"]] > 1:
                dup_flag = "b"
            lines.append(
                f"{r['id']}\t{r['polarity']}\t{r['domain']}\t{r['en']}\t{r['a']}\t{r['b']}\t{dup_flag}"
            )
        cpath = pair_dir / "inputs" / f"chunk_{cnum:02d}.tsv"
        cpath.write_text("\n".join(lines) + "\n", encoding="utf-8")
        chunk_files.append(str(cpath))

    def _write_curated(src_doc: dict[str, Any], lang: str, filename: str) -> int:
        seen: set[str] = set()
        lines = ["key\tpol\treg\ten_gloss\tnote"]
        count = 0
        for item in src_doc.get("whole_utterances", []):
            if item.get("origin") == "vipi_casual_5k_v2":
                continue
            key = PAIR_BUILD._clean_base_slash(str(item.get("key") or ""))
            if not key or len(key) > 72 or len(key.split()) > 8:
                continue
            norm = normalize_for_lookup(key, lang).core_norm
            if not norm or norm in seen:
                continue
            seen.add(norm)
            pol = str(item.get("polarity") or "neutral")
            reg = str(item.get("register") or "slang")
            en_g = PAIR_BUILD._clean_base_slash(
                str(item.get("en") or item.get("primary") or "")
            )
            note = str(item.get("gloss") or "").replace("\t", " ").replace("\n", " ")
            lines.append(f"{key}\t{pol}\t{reg}\t{en_g}\t{note}")
            count += 1
        (pair_dir / "inputs" / filename).write_text(
            "\n".join(lines) + "\n", encoding="utf-8"
        )
        return count

    cur_a_cnt = _write_curated(src_a, lang_a, f"curated_{lang_a}.tsv")
    cur_b_cnt = _write_curated(src_b, lang_b, f"curated_{lang_b}.tsv")

    meta = {
        "pair": canon_pair,
        "lang_a": lang_a,
        "lang_b": lang_b,
        "aligned_count": len(rows),
        "chunk_count": len(chunk_files),
        "curated_a_count": cur_a_cnt,
        "curated_b_count": cur_b_cnt,
        "dup_a_keys": sum(1 for v in cnt_a.values() if v > 1),
        "dup_b_keys": sum(1 for v in cnt_b.values() if v > 1),
    }
    (pair_dir / "summary.json").write_text(
        json.dumps(meta, indent=2) + "\n", encoding="utf-8"
    )
    return meta


def _filter_clean_items(
    items: list[dict[str, Any]],
    *,
    src_lang: str,
    dst_lang: str,
    is_refinement: bool = False,
    base_src_by_id: dict[int, str] | None = None,
    base_dst_by_id: dict[int, str] | None = None,
    base_pol_by_id: dict[int, str] | None = None,
) -> tuple[list[dict[str, Any]], list[dict[str, Any]]]:
    """Normalize, deduplicate, and QA-filter overlay items; returns (valid_items, rejected_items)."""
    valid: list[dict[str, Any]] = []
    rejected: list[dict[str, Any]] = []
    seen_ids: set[int] = set()
    seen_keys: set[str] = set()
    neg_src = PAIR_BUILD._build_neg_key_set(src_lang)

    for raw in items:
        if not isinstance(raw, dict):
            continue
        reg = PAIR_BUILD._normalize_register(raw.get("register"))
        if reg not in PAIR_BUILD.VSL2_REGISTER_NAME_TO_CODE:
            reg = "casual"
        pol = str(raw.get("polarity") or "").strip().lower()
        gloss = " ".join(str(raw.get("gloss") or "").strip().split())

        if is_refinement:
            if "concept_id" not in raw:
                continue
            cid = int(raw["concept_id"])
            if cid in seen_ids or (base_src_by_id and cid not in base_src_by_id):
                continue
            if pol not in ("question", "exclamation", "neutral") and base_pol_by_id:
                pol = base_pol_by_id.get(cid, "neutral")
            src_txt = _clean_phrase(
                str(raw.get("source") or base_src_by_id[cid]), src_lang, pol
            )
            tgt_txt = _clean_phrase(str(raw.get("target") or ""), dst_lang, pol)
            before_bridge = base_dst_by_id.get(cid, "") if base_dst_by_id else ""
            if (
                not tgt_txt
                or tgt_txt == before_bridge
                and src_txt == base_src_by_id[cid]
            ):
                continue
        else:
            cid = int(raw.get("concept_id") or 0)
            src_raw = str(raw.get("source") or raw.get("key") or "")
            tgt_raw = str(raw.get("target") or "")
            if pol not in ("question", "exclamation", "neutral"):
                env_s = normalize_for_lookup(src_raw, src_lang)
                pol = (
                    env_s.polarity
                    if env_s.polarity in ("question", "exclamation")
                    else "neutral"
                )
            src_txt = _clean_phrase(src_raw, src_lang, pol)
            tgt_txt = _clean_phrase(tgt_raw, dst_lang, pol)

        if not src_txt or not tgt_txt:
            rejected.append({"item": raw, "errors": ["empty source or target"]})
            continue

        errs = PAIR_BUILD.validate_phrase_hygiene(
            src_txt,
            src_lang,
            role="key",
            check_formal=(reg not in ("polite", "honorific")),
        ) + PAIR_BUILD.validate_phrase_hygiene(
            tgt_txt,
            dst_lang,
            role="target",
            check_formal=(reg not in ("polite", "honorific")),
        )

        try:
            nk, norm_pol = PAIR_BUILD._normalize_pair_key(src_txt, src_lang, pol)
        except ValueError as exc:
            errs.append(str(exc))
            nk, norm_pol = "", pol

        bare = nk.rstrip("?!")
        if bare in neg_src:
            errs.append("matches negative corpus")
        if len(bare.split()) > 8 or len(nk) > 72:
            errs.append(f"key exceeds length/token cap: {nk!r}")

        if errs:
            rejected.append({"source": src_txt, "target": tgt_txt, "errors": errs})
            continue

        if is_refinement:
            seen_ids.add(cid)
            rec: dict[str, Any] = {
                "concept_id": cid,
                "source": src_txt,
                "target": tgt_txt,
                "polarity": norm_pol,
                "register": reg,
            }
            if before_bridge and before_bridge != tgt_txt:
                rec["before_bridge"] = before_bridge
            if gloss:
                rec["gloss"] = gloss
            reason = str(raw.get("reason") or "").strip()
            if reason:
                rec["reason"] = reason
            valid.append(rec)
        else:
            if nk in seen_keys:
                continue
            seen_keys.add(nk)
            rec = {
                "source": src_txt,
                "target": tgt_txt,
                "polarity": norm_pol,
                "register": reg,
            }
            if gloss:
                rec["gloss"] = gloss
            valid.append(rec)

    return valid, rejected


def merge_and_compile_pair(
    pair_id: str,
    work_dir: Path,
    overlays_dir: Path,
    dist_dir: Path,
    *,
    tier: int = 1,
    sources_dir: Path = PAIR_BUILD.DEFAULT_SOURCES_DIR,
    canonical_en_path: Path = PAIR_BUILD.DEFAULT_CANONICAL_EN,
    min_cultural: int = 150,
) -> dict[str, Any]:
    """Merge checkpointed chunk outputs into overlay JSON, QA-gate, and compile `.vsl2`/`.vsl2.gz`."""
    raw_a, raw_b = pair_id.split("-", 1)
    lang_a, lang_b = canonical_pair_langs(raw_a, raw_b)
    canon_pair = f"{lang_a}-{lang_b}"

    out_dir = work_dir / canon_pair / "outputs"
    en_doc = json.loads(canonical_en_path.read_text(encoding="utf-8"))
    map_a = PAIR_BUILD._load_source_5k_map(sources_dir, lang_a)
    map_b = PAIR_BUILD._load_source_5k_map(sources_dir, lang_b)

    base_a_by_id: dict[int, str] = {}
    base_b_by_id: dict[int, str] = {}
    base_pol_by_id: dict[int, str] = {}
    for p in en_doc["phrases"]:
        cid = int(p["id"])
        en = str(p["en"]).strip()
        if en in map_a and en in map_b:
            base_a_by_id[cid] = map_a[en]
            base_b_by_id[cid] = map_b[en]
            base_pol_by_id[cid] = str(p.get("polarity") or "neutral")

    raw_ref_ab: list[dict[str, Any]] = []
    raw_ref_ba: list[dict[str, Any]] = []
    for rpath in sorted(out_dir.glob("refine_*.json")):
        doc = json.loads(rpath.read_text(encoding="utf-8"))
        raw_ref_ab.extend(doc.get("refinements_ab", []))
        raw_ref_ba.extend(doc.get("refinements_ba", []))

    raw_cur_ab: list[dict[str, Any]] = []
    raw_cur_ba: list[dict[str, Any]] = []
    cur_path = out_dir / "curated.json"
    if cur_path.is_file():
        cdoc = json.loads(cur_path.read_text(encoding="utf-8"))
        raw_cur_ab.extend(cdoc.get("curated_idioms_ab", []))
        raw_cur_ba.extend(cdoc.get("curated_idioms_ba", []))
    for side, bucket in (
        ("curated_ab.json", raw_cur_ab),
        ("curated_ba.json", raw_cur_ba),
    ):
        sp = out_dir / side
        if sp.is_file():
            sdoc = json.loads(sp.read_text(encoding="utf-8"))
            bucket.extend(sdoc if isinstance(sdoc, list) else sdoc.get("items", []))

    raw_cult_ab: list[dict[str, Any]] = []
    raw_cult_ba: list[dict[str, Any]] = []
    cult_path = out_dir / "cultural.json"
    if cult_path.is_file():
        kdoc = json.loads(cult_path.read_text(encoding="utf-8"))
        raw_cult_ab.extend(kdoc.get("cultural_pairs_ab", []))
        raw_cult_ba.extend(kdoc.get("cultural_pairs_ba", []))
        # Also support compact bidirectional `pairs: [{a, b, register, polarity, gloss}]`
        for bi in kdoc.get("bidirectional", []):
            if isinstance(bi, dict) and bi.get("a") and bi.get("b"):
                shared = {
                    "polarity": bi.get("polarity", ""),
                    "register": bi.get("register", "idiom"),
                    "gloss": bi.get("gloss", ""),
                }
                raw_cult_ab.append({"source": bi["a"], "target": bi["b"], **shared})
                raw_cult_ba.append({"source": bi["b"], "target": bi["a"], **shared})

    ref_ab, rej_ref_ab = _filter_clean_items(
        raw_ref_ab,
        src_lang=lang_a,
        dst_lang=lang_b,
        is_refinement=True,
        base_src_by_id=base_a_by_id,
        base_dst_by_id=base_b_by_id,
        base_pol_by_id=base_pol_by_id,
    )
    ref_ba, rej_ref_ba = _filter_clean_items(
        raw_ref_ba,
        src_lang=lang_b,
        dst_lang=lang_a,
        is_refinement=True,
        base_src_by_id=base_b_by_id,
        base_dst_by_id=base_a_by_id,
        base_pol_by_id=base_pol_by_id,
    )
    cur_ab, rej_cur_ab = _filter_clean_items(
        raw_cur_ab, src_lang=lang_a, dst_lang=lang_b
    )
    cur_ba, rej_cur_ba = _filter_clean_items(
        raw_cur_ba, src_lang=lang_b, dst_lang=lang_a
    )
    cult_ab, rej_cult_ab = _filter_clean_items(
        raw_cult_ab, src_lang=lang_a, dst_lang=lang_b
    )
    cult_ba, rej_cult_ba = _filter_clean_items(
        raw_cult_ba, src_lang=lang_b, dst_lang=lang_a
    )

    overlay: dict[str, Any] = {
        "schema": PAIR_BUILD.PAIR_OVERLAY_SCHEMA,
        "pair": canon_pair,
        "lang_a": lang_a,
        "lang_b": lang_b,
        "tier": tier,
        "sources_checked": [
            f"local:data/slang/sources/{lang_a}.json",
            f"local:data/slang/sources/{lang_b}.json",
            "vipi-direct-pair-refinement-v2",
            "vipi-direct-pair-cultural-idioms-v2",
        ],
        "cultural_pairs_ab": cult_ab,
        "cultural_pairs_ba": cult_ba,
        "curated_idioms_ab": cur_ab,
        "curated_idioms_ba": cur_ba,
        "refinements_ab": sorted(ref_ab, key=lambda x: x["concept_id"]),
        "refinements_ba": sorted(ref_ba, key=lambda x: x["concept_id"]),
    }

    raw, gz, _pack, meta = PAIR_BUILD.compile_pair_from_overlay(
        overlay,
        sources_dir=sources_dir,
        canonical_en_path=canonical_en_path,
        strict=True,
    )

    overlays_dir.mkdir(parents=True, exist_ok=True)
    overlay_path = overlays_dir / f"{canon_pair}.json"
    overlay_path.write_text(
        json.dumps(overlay, indent=2, ensure_ascii=False) + "\n", encoding="utf-8"
    )

    pair_dist = dist_dir / PAIR_BUILD.PAIR_CDN_PREFIX / canon_pair
    pair_dist.mkdir(parents=True, exist_ok=True)
    gz_name = Path(meta["remote_path"]).name
    raw_name = gz_name.removesuffix(".gz")
    for stale in pair_dist.glob(f"pair-{canon_pair}-v2-*.vsl2*"):
        if stale.name not in (raw_name, gz_name):
            stale.unlink()
    (pair_dist / raw_name).write_bytes(raw)
    (pair_dist / gz_name).write_bytes(gz)

    rejected_total = (
        len(rej_ref_ab)
        + len(rej_ref_ba)
        + len(rej_cur_ab)
        + len(rej_cur_ba)
        + len(rej_cult_ab)
        + len(rej_cult_ba)
    )
    ok_cultural = (
        meta["cultural_ab_count"] >= min_cultural
        and meta["cultural_ba_count"] >= min_cultural
    )
    return {
        "ok": ok_cultural,
        "pair": canon_pair,
        "ab_count": meta["ab_count"],
        "ba_count": meta["ba_count"],
        "cultural_ab": meta["cultural_ab_count"],
        "cultural_ba": meta["cultural_ba_count"],
        "curated_ab": len(cur_ab),
        "curated_ba": len(cur_ba),
        "refined_ab": meta["refined_ab_count"],
        "refined_ba": meta["refined_ba_count"],
        "raw_bytes": meta["raw_bytes"],
        "gzip_bytes": meta["gzip_bytes"],
        "rejected_filtered": rejected_total,
        "sample_rejected": (rej_cult_ab + rej_cult_ba + rej_ref_ab + rej_ref_ba)[:10],
        "remote_path": meta["remote_path"],
    }


def main() -> int:
    parser = argparse.ArgumentParser(
        description="Prepare and merge VSL2 direct-pair generation workspaces."
    )
    sub = parser.add_subparsers(dest="cmd", required=True)

    p_prep = sub.add_parser(
        "prepare", help="Prepare 5x1,000 TSV chunks + curated lists for pairs."
    )
    p_prep.add_argument(
        "--pairs", required=True, help="Comma-separated pairs or 'tier1'."
    )
    p_prep.add_argument("--work-dir", type=Path, required=True)

    p_merge = sub.add_parser(
        "merge", help="Merge checkpointed outputs, QA-gate, and compile VSL2."
    )
    p_merge.add_argument(
        "--pairs", required=True, help="Comma-separated pairs or 'tier1'."
    )
    p_merge.add_argument("--work-dir", type=Path, required=True)
    p_merge.add_argument(
        "--overlays-dir", type=Path, default=PAIR_BUILD.DEFAULT_OVERLAYS_DIR
    )
    p_merge.add_argument("--dist-dir", type=Path, required=True)
    p_merge.add_argument("--min-cultural", type=int, default=150)
    p_merge.add_argument("--tier", type=int, default=1)

    args = parser.parse_args()
    raw_pairs = args.pairs.strip().lower()
    if raw_pairs == "tier1":
        pair_list = [f"{a}-{b}" for a, b, _ in PAIR_BUILD.FLAGSHIP_TIER1_PAIRS]
    elif raw_pairs == "tier2":
        pair_list = [f"{a}-{b}" for a, b, _ in PAIR_BUILD.TIER2_PAIRS]
    elif raw_pairs == "tier3":
        pair_list = [f"{a}-{b}" for a, b, _ in PAIR_BUILD.TIER3_PAIRS]
    else:
        pair_list = [p.strip().lower() for p in args.pairs.split(",") if p.strip()]

    if args.cmd == "prepare":
        results = [prepare_pair_workspace(pid, args.work_dir) for pid in pair_list]
        print(
            json.dumps(
                {"prepared": len(results), "pairs": results},
                indent=2,
                ensure_ascii=False,
            )
        )
        return 0

    if args.cmd == "merge":
        results = [
            merge_and_compile_pair(
                pid,
                args.work_dir,
                args.overlays_dir,
                args.dist_dir,
                tier=args.tier,
                min_cultural=args.min_cultural,
            )
            for pid in pair_list
        ]
        print(
            json.dumps(
                {"merged": len(results), "results": results},
                indent=2,
                ensure_ascii=False,
            )
        )
        return 0 if all(r["ok"] for r in results) else 1

    return 0


if __name__ == "__main__":
    raise SystemExit(main())
