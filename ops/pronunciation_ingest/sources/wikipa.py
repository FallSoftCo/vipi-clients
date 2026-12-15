"""Zero-Wikimedia-throttle bulk connector for `pierluigic/WikIPA` & Lingua Libre Parquet.

Phase 1 scans metadata-only columns into per-language JSONL; Phase 2 extracts audio lazily.
"""

from __future__ import annotations

import bisect
import hashlib
import json
import re
from collections.abc import Iterator
from pathlib import Path
from typing import Any

from ops.pronunciation_ingest.dsp_cache import atomic_write_bytes, atomic_write_text
from ops.pronunciation_ingest.models import AudioCandidate
from ops.pronunciation_ingest.normalizer import (
    ALL_SUPPORTED_LANGUAGES,
    ISO_IMPLIED_REGION,
    ISO_TO_VIPI_LANG,
    canonical_lang_code,
    normalize_term,
)
from ops.pronunciation_ingest.sources.lang_catalog import VIPI_TO_LL_ISO3

WIKIPA_SOURCE_ID = "lingualibre_wikipa"
WIKIPA_LICENSE = "CC-BY-SA-4.0"
WIKIPA_BASE_URL = "https://lingualibre.org/"
WIKIPA_DATASET_URL = "https://huggingface.co/datasets/pierluigic/WikIPA"
WORD_RETRIEVAL_DATASET_URL = (
    "https://huggingface.co/datasets/vnahata/LinguaLibre-word-retrieval"
)
WIKIPA_FALLBACK_SPEAKER = "Lingua Libre Contributors"
WIKIPA_INDEX_VERSION = 1

_URL_RE = re.compile(r"^https?://[^\s]+$", re.IGNORECASE)
_SUPPORTED = frozenset(ALL_SUPPORTED_LANGUAGES)
WIKIPA_EXCLUDED_ISO = frozenset("yue wuu nan hak cdo cjy gan hsn lzh".split())
_META_COLS = tuple(
    "lexical_item text id language speaker_username speaker_id "
    "IPA_transcription_broad IPA_transcription_narrow "
    "dialects_broad speaker_residence".split()
)
_JSON_KEYS = tuple(
    "lang display_text canonical_key speaker_name source_id raw_license "
    "source_url slug region_tag ipa is_phrase base_url quality_score extra".split()
)
_AUDIO_EXTS = (".ogg", ".wav", ".flac", ".mp3", ".opus")

_WIKIPA_ISO_TO_VIPI: dict[str, str] = {
    k: v
    for k, v in ISO_TO_VIPI_LANG.items()
    if k not in WIKIPA_EXCLUDED_ISO and v in _SUPPORTED
}
for _v, _ks in VIPI_TO_LL_ISO3.items():
    for _k in _ks if _v in _SUPPORTED else ():
        if _k not in WIKIPA_EXCLUDED_ISO:
            _WIKIPA_ISO_TO_VIPI[_k] = _v
_WIKIPA_ISO_REGION: dict[str, str] = {**ISO_IMPLIED_REGION, "ajp": "ar-JO"}


def _require_pyarrow(*, need_parquet: bool = False) -> tuple[Any, Any, Any]:
    """Lazily import `pyarrow` (`pyarrow.ipc` and optionally `pyarrow.parquet`)."""
    try:
        import pyarrow as pa
        import pyarrow.ipc as pa_ipc

        pq = (
            __import__("pyarrow.parquet", fromlist=["ParquetFile"])
            if need_parquet
            else None
        )
    except ImportError as exc:
        raise RuntimeError(
            "pyarrow is required for WikIPA Arrow/Parquet shards (install pyarrow)."
        ) from exc
    return pa, pa_ipc, pq


def map_wikipa_lang(raw_iso: str | None) -> tuple[str, str] | None:
    """Map WikIPA ISO-639-3 code to `(vipi_lang, region_tag)` or `None` if excluded."""
    if not raw_iso:
        return None
    primary = raw_iso.strip().lower().replace("_", "-").split("-", 1)[0]
    canon = (
        _WIKIPA_ISO_TO_VIPI.get(primary) if primary not in WIKIPA_EXCLUDED_ISO else None
    )
    return (canon, _WIKIPA_ISO_REGION.get(primary, canon)) if canon else None


def format_wikipa_ipa(broad: object, narrow: object) -> str:
    """Compact space-separated WikIPA phone tokens into `/.../` (broad) or `[...]` (narrow)."""
    for raw, left, right in ((broad, "/", "/"), (narrow, "[", "]")):
        items = (
            [raw]
            if isinstance(raw, str)
            else raw
            if isinstance(raw, (list, tuple))
            else ()
        )
        for entry in items:
            if isinstance(entry, str) and (tok := "".join(entry.split())):
                if (tok[0], tok[-1]) in (("/", "/"), ("[", "]")):
                    return tok
                return f"{left}{tok}{right}"
    return ""


def discover_wikipa_shards(wikipa_dir: Path) -> list[Path]:
    """Return sorted completed `.arrow` / `.parquet` shards, skipping `*.part` & empty files."""
    if not wikipa_dir.is_dir():
        return []
    return [
        p
        for p in sorted(wikipa_dir.iterdir(), key=lambda x: x.name)
        if not p.name.startswith(".")
        and not p.name.endswith((".part", ".tmp", ".download"))
        and p.is_file()
        and p.suffix.lower() in (".arrow", ".parquet")
        and p.stat().st_size > 0
    ]


def _iter_arrow_batches(src: Any, pa: Any, pa_ipc: Any) -> Iterator[Any]:
    try:
        yield from pa_ipc.open_stream(src)
        return
    except pa.ArrowInvalid:
        src.seek(0)
    reader = pa_ipc.open_file(src)
    for idx in range(reader.num_record_batches):
        yield reader.get_batch(idx)


def _infer_row_iso(raw_lang: object, raw_id: object, shard_stem: str) -> str | None:
    if isinstance(raw_lang, str) and raw_lang.strip():
        return raw_lang.strip()
    for token in (raw_id, shard_stem):
        if isinstance(token, str) and (t := token.strip()):
            if map_wikipa_lang(prefix := re.split(r"[-_]", t, maxsplit=1)[0]):
                return prefix
    return None


def _index_batch(
    batch: Any,
    shard: Path,
    fmt: str,
    offset: int,
    by_lang: dict[str, list[AudioCandidate]],
) -> int:
    """Extract `AudioCandidate` metadata from one batch (never accesses `audio`)."""
    if (n := batch.num_rows) <= 0:
        return 0
    names = set(batch.schema.names)
    empty: list[Any] = [None] * n
    cols = {c: batch.column(c).to_pylist() for c in _META_COLS if c in names}
    lex_c, txt_c, id_c, lang_c, spk_c, sid_c, ipa_b, ipa_n = (
        cols.get(k, empty) for k in _META_COLS[:8]
    )
    fallback_url = (
        WORD_RETRIEVAL_DATASET_URL
        if (fmt == "parquet" and "lexical_item" not in cols)
        else WIKIPA_DATASET_URL
    )
    for i in range(n):
        raw_item = lex_c[i] or txt_c[i]
        if not isinstance(raw_item, str):
            continue
        if not (display := " ".join(raw_item.strip().split())):
            continue
        mapped = map_wikipa_lang(_infer_row_iso(lang_c[i], id_c[i], shard.stem))
        if mapped is None:
            continue
        canon_lang, region_tag = mapped
        if not (canon_key := normalize_term(display, canon_lang)):
            continue
        spk = " ".join(spk_c[i].strip().split()) if isinstance(spk_c[i], str) else ""
        sid = sid_c[i].strip() if isinstance(sid_c[i], str) else ""
        row_idx = offset + i
        by_lang.setdefault(canon_lang, []).append(
            AudioCandidate(
                lang=canon_lang,
                display_text=display,
                canonical_key=canon_key,
                speaker_name=spk or WIKIPA_FALLBACK_SPEAKER,
                source_id=WIKIPA_SOURCE_ID,
                raw_license=WIKIPA_LICENSE,
                source_url=sid if _URL_RE.match(sid) else fallback_url,
                base_url=WIKIPA_BASE_URL,
                slug=f"wikipa/{canon_lang}/{shard.stem}/{row_idx}",
                region_tag=region_tag,
                ipa=format_wikipa_ipa(ipa_b[i], ipa_n[i]),
                is_phrase=len(canon_key.split()) > 1,
                quality_score=0.90,
                extra={
                    "wikipa_shard": shard.name,
                    "wikipa_row": str(row_idx),
                    "wikipa_format": fmt,
                },
            )
        )
    return n


def _shard_fmt(name: str) -> str:
    return "parquet" if name.lower().endswith(".parquet") else "arrow"


def build_or_load_wikipa_index(
    wikipa_dir: Path, cache_dir: Path, *, refresh: bool = False
) -> dict[str, object]:
    """Phase 1: build or load cached per-language metadata JSONL index for WikIPA shards."""
    pa, pa_ipc, _ = _require_pyarrow()
    index_dir, shards = cache_dir / "wikipa_index", discover_wikipa_shards(wikipa_dir)
    manifest_path = index_dir / "manifest.json"
    fp = [
        {
            "name": p.name,
            "format": _shard_fmt(p.name),
            "size": st.st_size,
            "mtime_ns": st.st_mtime_ns,
        }
        for p in shards
        for st in (p.stat(),)
    ]
    if not refresh and manifest_path.is_file():
        try:
            m = json.loads(manifest_path.read_text(encoding="utf-8"))
            cts = m.get("lang_counts") if isinstance(m, dict) else None
            if (
                m.get("schema_version") == WIKIPA_INDEX_VERSION
                and m.get("shards") == fp
                and isinstance(cts, dict)
                and all(
                    (index_dir / f"{lg}.jsonl").is_file()
                    for lg, n in cts.items()
                    if int(n) > 0
                )
            ):
                return m
        except (OSError, ValueError):
            pass

    by_lang: dict[str, list[AudioCandidate]] = {}
    pq_mod: Any | None = None
    for shard in shards:
        fmt, offset = _shard_fmt(shard.name), 0
        if fmt == "arrow":
            with pa.memory_map(str(shard), "r") as src:
                for batch in _iter_arrow_batches(src, pa, pa_ipc):
                    offset += _index_batch(batch, shard, fmt, offset, by_lang)
        else:
            pq_mod = pq_mod or _require_pyarrow(need_parquet=True)[2]
            pf = pq_mod.ParquetFile(shard)
            cols = [c for c in _META_COLS if c in set(pf.schema_arrow.names)]
            for batch in pf.iter_batches(batch_size=8192, columns=cols) if cols else ():
                offset += _index_batch(batch, shard, fmt, offset, by_lang)

    index_dir.mkdir(parents=True, exist_ok=True)
    for lang, cands in sorted(by_lang.items()):
        body = "".join(
            json.dumps(
                {k: getattr(c, k) for k in _JSON_KEYS},
                ensure_ascii=False,
                separators=(",", ":"),
            )
            + "\n"
            for c in cands
        )
        atomic_write_text(index_dir / f"{lang}.jsonl", body)
    for stale in index_dir.glob("*.jsonl"):
        if stale.stem not in by_lang:
            stale.unlink(missing_ok=True)

    out = {
        "schema_version": WIKIPA_INDEX_VERSION,
        "wikipa_dir": str(wikipa_dir),
        "shards": fp,
        "lang_counts": {lg: len(cs) for lg, cs in sorted(by_lang.items())},
        "total_candidates": sum(len(cs) for cs in by_lang.values()),
    }
    atomic_write_text(
        manifest_path,
        json.dumps(out, ensure_ascii=False, indent=2, sort_keys=True) + "\n",
    )
    return out


def load_wikipa_candidates(
    lang: str, wikipa_dir: Path, cache_dir: Path, *, refresh: bool = False
) -> list[AudioCandidate]:
    """Load indexed WikIPA candidates for `lang` from cache (rebuilding if shards changed)."""
    canon = canonical_lang_code(lang)
    manifest = build_or_load_wikipa_index(wikipa_dir, cache_dir, refresh=refresh)
    counts = manifest.get("lang_counts")
    jsonl_path = cache_dir / "wikipa_index" / f"{canon}.jsonl"
    if (
        not isinstance(counts, dict)
        or int(counts.get(canon, 0)) <= 0
        or not jsonl_path.is_file()
    ):
        return []
    loaded: list[AudioCandidate] = []
    for line in jsonl_path.read_text(encoding="utf-8").splitlines():
        if not (raw := line.strip()):
            continue
        try:
            row = json.loads(raw)
            if not isinstance(row, dict) or row.get("lang") != canon:
                continue
            extra = row.get("extra")
            kw = {k: row[k] for k in _JSON_KEYS if k in row}
            kw["extra"] = (
                {str(k): str(v) for k, v in extra.items()}
                if isinstance(extra, dict)
                else {}
            )
            loaded.append(AudioCandidate(**kw))
        except (json.JSONDecodeError, KeyError, TypeError, ValueError):
            continue
    return loaded


def _extract_audio_bytes(value: object) -> tuple[bytes | None, str]:
    hint = str(value.get("path") or "") if isinstance(value, dict) else ""
    raw: object = value.get("bytes") if isinstance(value, dict) else value
    if isinstance(raw, (memoryview, bytearray)):
        raw = bytes(raw)
    if not isinstance(raw, bytes) or not raw:
        return None, ""
    for magic, ext in ((b"OggS", ".ogg"), (b"RIFF", ".wav"), (b"fLaC", ".flac")):
        if raw.startswith(magic):
            return raw, ext
    suffix = Path(hint).suffix.lower()
    return raw, (suffix if suffix in _AUDIO_EXTS else ".ogg")


def _iter_audio_slices(
    shard_path: Path, fmt: str, needed: list[int], pa: Any, pa_ipc: Any, pq_mod: Any
) -> Iterator[tuple[list[int], list[object]]]:
    max_needed, offset = needed[-1], 0

    def _window(end: int) -> list[int]:
        return needed[
            bisect.bisect_left(needed, offset) : bisect.bisect_left(needed, end)
        ]

    if fmt == "arrow":
        with pa.memory_map(str(shard_path), "r") as src:
            for batch in _iter_arrow_batches(src, pa, pa_ipc):
                end = offset + batch.num_rows
                if (rows := _window(end)) and "audio" in batch.schema.names:
                    idx = pa.array([r - offset for r in rows], type=pa.int32())
                    yield rows, batch.column("audio").take(idx).to_pylist()
                if (offset := end) > max_needed:
                    break
        return
    pf = pq_mod.ParquetFile(shard_path)
    if "audio" not in pf.schema_arrow.names:
        return
    for rg in range(pf.num_row_groups):
        end = offset + pf.metadata.row_group(rg).num_rows
        if rows := _window(end):
            idx = pa.array([r - offset for r in rows], type=pa.int32())
            col = pf.read_row_group(rg, columns=["audio"]).column("audio")
            yield rows, col.take(idx).to_pylist()
        if (offset := end) > max_needed:
            break


def _cached_audio(adir: Path, digest: str) -> Path | None:
    for ext in _AUDIO_EXTS:
        if (p := adir / f"{digest}{ext}").is_file() and p.stat().st_size > 0:
            return p
    return None


def materialize_wikipa_audio(
    candidates: list[AudioCandidate], wikipa_dir: Path, cache_dir: Path
) -> dict[str, int]:
    """Phase 2: lazily extract audio bytes ONLY for selected WikIPA candidates."""
    already_cached = extracted = missing = shards_read = 0
    pending: dict[tuple[str, str], dict[int, list[tuple[str, AudioCandidate]]]] = {}
    for cand in candidates:
        lp = cand.local_audio_path
        if lp and lp.is_file() and lp.stat().st_size > 0:
            already_cached += int("wikipa_shard" in cand.extra)
            continue
        shard, row_str = cand.extra.get("wikipa_shard"), cand.extra.get("wikipa_row")
        if not shard or row_str is None:
            continue
        if not row_str.isdigit():
            missing += 1
            continue
        digest = hashlib.sha256(f"{cand.source_id}:{cand.slug}".encode()).hexdigest()[
            :24
        ]
        if hit := _cached_audio(cache_dir / "wikipa_audio" / cand.lang, digest):
            cand.local_audio_path = hit
            already_cached += 1
            continue
        fmt = cand.extra.get("wikipa_format") or (
            "parquet" if shard.lower().endswith(".parquet") else "arrow"
        )
        pending.setdefault((shard, fmt), {}).setdefault(int(row_str), []).append(
            (digest, cand)
        )

    stats = {
        "already_cached": already_cached,
        "extracted": 0,
        "missing": missing,
        "shards_read": 0,
    }
    if not pending:
        return stats
    pa, pa_ipc, pq_mod = _require_pyarrow(
        need_parquet=any(f == "parquet" for _, f in pending)
    )
    for (shard_name, fmt), by_row in sorted(pending.items()):
        shard_path = wikipa_dir / shard_name
        if Path(shard_name).name != shard_name or not shard_path.is_file():
            missing += sum(len(v) for v in by_row.values())
            continue
        needed, found = sorted(by_row), set()
        shards_read += 1
        for s_rows, vals in _iter_audio_slices(
            shard_path, fmt, needed, pa, pa_ipc, pq_mod
        ):
            for r_idx, val in zip(s_rows, vals, strict=True):
                raw_bytes, ext = _extract_audio_bytes(val)
                targets = by_row[r_idx]
                if raw_bytes is None:
                    missing += len(targets)
                    continue
                for digest, cand in targets:
                    dest = cache_dir / "wikipa_audio" / cand.lang / f"{digest}{ext}"
                    if not (dest.is_file() and dest.stat().st_size > 0):
                        atomic_write_bytes(dest, raw_bytes)
                    cand.local_audio_path = dest
                    extracted += 1
            found.update(s_rows)
        missing += sum(len(by_row[r]) for r in needed if r not in found)
    stats.update(extracted=extracted, missing=missing, shards_read=shards_read)
    return stats
