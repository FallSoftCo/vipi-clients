"""Crash-safe Stages 1 & 3 for the One-Language-At-A-Time Wikimedia Studio Fetcher.

- Stage 1: Resumable `cmcontinue` title scan (`01_titles.txt` + `01_scan_state.json`)
- Stage 3: Batched 50-title `imageinfo` + Wiktionary probes + strict commercial allowlist
           (`03_verified_meta.jsonl` + `03_cursor.json`)
"""

from __future__ import annotations

import json
import os
from datetime import datetime, timezone
from pathlib import Path

from ops.pronunciation_ingest.downloader import emit_progress
from ops.pronunciation_ingest.dsp_cache import atomic_write_text
from ops.pronunciation_ingest.license_policy import (
    COMMONS_LANDING_URL,
    classify_license,
)
from ops.pronunciation_ingest.models import AudioCandidate
from ops.pronunciation_ingest.script_filter import is_native_script_term
from ops.pronunciation_ingest.sources.commons_az import _chunk_titles_url_safe
from ops.pronunciation_ingest.sources.commons_az_scan import fetch_category_file_counts
from ops.pronunciation_ingest.sources.commons_studio_catalog import (
    StudioGapPlan,
    build_wiktionary_probe_titles,
    studio_categories_for_language,
)
from ops.pronunciation_ingest.sources.http_client import (
    HttpCircuitBreakerOpenError,
    PoliteHttpClient,
)
from ops.pronunciation_ingest.sources.lingualibre import (
    COMMONS_API_URL,
    COMMONS_FILE_BASE_URL,
    candidate_from_commons_page,
)
from ops.pronunciation_ingest.sources.ll_title_parser import is_lingualibre_style_title
from ops.pronunciation_ingest.sources.wiktionary_commons import (
    _candidate_from_commons_page,
)

COMMONS_STUDIO_SOURCE_ID = "commons_studio"
MAX_UPLOAD_WORKERS = 2


def append_jsonl_lines(path: Path, rows: list[dict[str, object]]) -> None:
    """Append compact JSONL rows and fsync for crash-safe checkpoint persistence."""
    if not rows:
        return
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("a", encoding="utf-8") as fh:
        for row in rows:
            fh.write(json.dumps(row, ensure_ascii=False, separators=(",", ":")) + "\n")
        fh.flush()
        os.fsync(fh.fileno())


def append_text_lines(path: Path, lines: list[str]) -> None:
    """Append plain text lines and fsync for crash-safe title checkpointing."""
    if not lines:
        return
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("a", encoding="utf-8") as fh:
        for line in lines:
            fh.write(line + "\n")
        fh.flush()
        os.fsync(fh.fileno())


def load_jsonl_dicts(path: Path) -> list[dict[str, object]]:
    """Read JSONL dict rows cleanly, skipping blank or truncated lines."""
    if not path.is_file():
        return []
    rows: list[dict[str, object]] = []
    with path.open("r", encoding="utf-8", errors="replace") as fh:
        for raw in fh:
            s = raw.strip()
            if not s:
                continue
            try:
                obj = json.loads(s)
            except json.JSONDecodeError:
                continue
            if isinstance(obj, dict):
                rows.append(obj)
    return rows


def stage1_scan_titles(
    canon_lang: str,
    lang_dir: Path,
    *,
    api_client: PoliteHttpClient,
    max_category_files: int,
    refresh: bool,
) -> tuple[list[str], bool]:
    """Stage 1: Resumable `cmcontinue` scan into `01_titles.txt` + `01_scan_state.json`."""
    titles_path = lang_dir / "01_titles.txt"
    state_path = lang_dir / "01_scan_state.json"
    categories = studio_categories_for_language(canon_lang)

    if refresh:
        titles_path.unlink(missing_ok=True)
        state_path.unlink(missing_ok=True)

    state: dict[str, object] = {}
    if state_path.is_file():
        try:
            loaded = json.loads(state_path.read_text(encoding="utf-8"))
            if isinstance(loaded, dict):
                state = loaded
        except (OSError, ValueError):
            state = {}

    existing_titles: list[str] = []
    seen: set[str] = set()
    if titles_path.is_file():
        for ln in titles_path.read_text(
            encoding="utf-8", errors="replace"
        ).splitlines():
            t = ln.strip()
            if t and t not in seen:
                seen.add(t)
                existing_titles.append(t)

    if state.get("done") is True and state.get("categories") == categories:
        return existing_titles, True

    completed = {str(c) for c in (state.get("completed_categories") or [])}  # type: ignore[union-attr]
    skipped_mega = dict(state.get("skipped_mega_categories") or {})  # type: ignore[arg-type]
    saved_counts = dict(state.get("category_counts") or {})  # type: ignore[arg-type]
    if not saved_counts and categories:
        saved_counts = fetch_category_file_counts(categories, client=api_client)

    resume_cat = str(state.get("current_category") or "")
    resume_cm = str(state.get("cmcontinue") or "") or None

    def _save_state(cur_cat: str | None, cm_cont: str | None, *, done: bool) -> None:
        payload = {
            "lang": canon_lang,
            "categories": categories,
            "category_counts": saved_counts,
            "completed_categories": sorted(completed),
            "skipped_mega_categories": skipped_mega,
            "current_category": cur_cat,
            "cmcontinue": cm_cont,
            "titles_count": len(existing_titles),
            "done": done,
            "updated_at": datetime.now(timezone.utc).isoformat(),
        }
        atomic_write_text(
            state_path, json.dumps(payload, ensure_ascii=False, indent=2) + "\n"
        )

    for cat in categories:
        if cat in completed:
            continue
        file_cnt = saved_counts.get(cat)
        if file_cnt == 0:
            completed.add(cat)
            _save_state(None, None, done=False)
            continue
        if (
            max_category_files > 0
            and isinstance(file_cnt, int)
            and file_cnt > max_category_files
        ):
            skipped_mega[cat] = file_cnt
            completed.add(cat)
            emit_progress(
                f"[studio:{canon_lang}] stage1 SKIP mega-category {cat} "
                f"({file_cnt} > {max_category_files}; using Wiktionary probes)"
            )
            _save_state(None, None, done=False)
            continue

        cm_continue = resume_cm if (cat == resume_cat) else None
        resume_cat, resume_cm = "", None
        emit_progress(
            f"[studio:{canon_lang}] stage1 scanning {cat} (est={file_cnt}, resume={bool(cm_continue)})"
        )
        while True:
            params: dict[str, str | int] = {
                "action": "query",
                "format": "json",
                "list": "categorymembers",
                "cmtitle": cat,
                "cmnamespace": 6,
                "cmtype": "file",
                "cmlimit": 500,
                "cmprop": "title",
            }
            if cm_continue:
                params["cmcontinue"] = cm_continue
            try:
                data = api_client.get_json(COMMONS_API_URL, params=params)
            except HttpCircuitBreakerOpenError:
                _save_state(cat, cm_continue, done=False)
                return existing_titles, False

            query = data.get("query")
            members = query.get("categorymembers") if isinstance(query, dict) else None
            new_batch: list[str] = []
            if isinstance(members, list):
                for item in members:
                    if not isinstance(item, dict):
                        continue
                    t = str(item.get("title") or "").strip()
                    if t and t not in seen:
                        seen.add(t)
                        existing_titles.append(t)
                        new_batch.append(t)
            append_text_lines(titles_path, new_batch)

            cont = data.get("continue")
            if isinstance(cont, dict) and cont.get("cmcontinue"):
                cm_continue = str(cont["cmcontinue"])
                _save_state(cat, cm_continue, done=False)
            else:
                completed.add(cat)
                _save_state(None, None, done=False)
                break

    if not titles_path.is_file():
        atomic_write_text(titles_path, "")
    _save_state(None, None, done=True)
    return existing_titles, True


def _query_imageinfo_batch(
    titles: list[str],
    *,
    canon_lang: str,
    api_client: PoliteHttpClient,
    known_speakers: set[str] | None = None,
) -> dict[str, AudioCandidate]:
    found: dict[str, AudioCandidate] = {}
    if not titles:
        return found
    data = api_client.get_json(
        COMMONS_API_URL,
        params={
            "action": "query",
            "format": "json",
            "titles": "|".join(titles),
            "prop": "imageinfo",
            "iiprop": "url|user|extmetadata|size|mime",
        },
    )
    query = data.get("query")
    if not isinstance(query, dict):
        return found
    reverse_norm: dict[str, list[str]] = {}
    for item in query.get("normalized") or []:  # type: ignore[union-attr]
        if isinstance(item, dict) and item.get("from") and item.get("to"):
            reverse_norm.setdefault(str(item["to"]), []).append(str(item["from"]))
    pages = query.get("pages")
    if not isinstance(pages, dict):
        return found

    for page in pages.values():
        if not isinstance(page, dict) or "missing" in page:
            continue
        page_title = str(page.get("title") or "").strip()
        if not page_title:
            continue
        if is_lingualibre_style_title(page_title):
            cand = candidate_from_commons_page(
                page, fallback_lang=canon_lang, known_speakers=known_speakers
            )
        else:
            cand = _candidate_from_commons_page(page, lang_filter=canon_lang)
        if (
            cand is None
            or cand.lang != canon_lang
            or not cand.audio_url
            or not is_native_script_term(cand.canonical_key, canon_lang)
        ):
            continue
        for alias in (page_title, *reverse_norm.get(page_title, ())):
            found[alias] = cand
            found[alias.replace("_", " ")] = cand
    return found


def _verified_row_from_candidate(
    cand: AudioCandidate, *, origin: str, freq_rank: int | None = None
) -> dict[str, object]:
    raw_base = (cand.base_url or "").strip()
    base_url = (
        COMMONS_LANDING_URL
        if (not raw_base or raw_base.startswith(COMMONS_FILE_BASE_URL))
        else raw_base
    )
    return {
        "lang": cand.lang,
        "display_text": cand.display_text,
        "canonical_key": cand.canonical_key,
        "speaker_name": cand.speaker_name,
        "source_id": COMMONS_STUDIO_SOURCE_ID,
        "origin_source": origin,
        "raw_license": cand.raw_license,
        "source_url": cand.source_url,
        "base_url": base_url,
        "slug": cand.slug,
        "audio_url": cand.audio_url,
        "region_tag": cand.region_tag or cand.lang,
        "freq_rank": freq_rank,
    }


def stage3_verify_metadata(
    canon_lang: str,
    lang_dir: Path,
    *,
    plan: StudioGapPlan,
    api_client: PoliteHttpClient,
    known_speakers: set[str] | None = None,
    refresh: bool = False,
) -> tuple[list[dict[str, object]], bool]:
    """Stage 3: 50-title `imageinfo` + Wiktionary probes + commercial license allowlist."""
    meta_path = lang_dir / "03_verified_meta.jsonl"
    cursor_path = lang_dir / "03_cursor.json"
    if refresh:
        meta_path.unlink(missing_ok=True)
        cursor_path.unlink(missing_ok=True)

    verified_rows = load_jsonl_dicts(meta_path)
    word_speakers: dict[str, set[str]] = {}
    for r in verified_rows:
        w_key = str(r.get("canonical_key") or "")
        if w_key:
            word_speakers.setdefault(w_key, set()).add(
                str(r.get("speaker_name") or "").strip().lower()
            )
    covered_words = set(word_speakers.keys())

    cursor: dict[str, object] = {}
    if cursor_path.is_file():
        try:
            loaded = json.loads(cursor_path.read_text(encoding="utf-8"))
            if isinstance(loaded, dict):
                cursor = loaded
        except (OSError, ValueError):
            cursor = {}
    if cursor.get("done") is True:
        return verified_rows, True

    top_idx = int(cursor.get("top_idx") or 0)
    probe_idx = int(cursor.get("probe_idx") or 0)
    tail_idx = int(cursor.get("tail_idx") or 0)
    rejected_license = int(cursor.get("rejected_license") or 0)
    missing_titles = int(cursor.get("missing_titles") or 0)

    def _save_cursor(*, done: bool) -> None:
        atomic_write_text(
            cursor_path,
            json.dumps(
                {
                    "lang": canon_lang,
                    "top_idx": top_idx,
                    "probe_idx": probe_idx,
                    "tail_idx": tail_idx,
                    "verified_count": len(verified_rows),
                    "rejected_license": rejected_license,
                    "missing_titles": missing_titles,
                    "done": done,
                    "updated_at": datetime.now(timezone.utc).isoformat(),
                },
                ensure_ascii=False,
                indent=2,
            )
            + "\n",
        )

    def _verify_targets(
        targets: list[dict[str, object]], start_idx: int, label: str
    ) -> tuple[int, bool]:
        nonlocal rejected_license, missing_titles
        idx = start_idx
        while idx < len(targets) and len(covered_words) < plan.max_new_words:
            batch_start = idx
            batch: list[dict[str, object]] = []
            while idx < len(targets) and len(batch) < 50:
                tgt = targets[idx]
                idx += 1
                w_key = str(tgt.get("word") or "")
                quota = max(1, int(tgt.get("max_clips") or 1))
                if len(word_speakers.get(w_key, ())) < quota:
                    batch.append(tgt)
            if not batch:
                break

            # Flatten candidate titles per target by round; Top-2k words collect up to `max_clips`
            # distinct speakers so real fullband acoustic scoring can reject WebRTC-crushed mics!
            max_rounds = max(
                (1 + len(t.get("backups") or []) for t in batch),
                default=1,  # type: ignore[arg-type]
            )
            for rnd in range(min(max_rounds, 5)):
                pairs: list[tuple[dict[str, object], str]] = []
                for tgt in batch:
                    w_key = str(tgt.get("word") or "")
                    quota = max(1, int(tgt.get("max_clips") or 1))
                    if len(word_speakers.get(w_key, ())) >= quota:
                        continue
                    if (
                        w_key not in covered_words
                        and len(covered_words) >= plan.max_new_words
                    ):
                        continue
                    if rnd == 0:
                        t_str = str(tgt.get("title") or "")
                    else:
                        bks = tgt.get("backups")
                        b_list = bks if isinstance(bks, list) else []
                        t_str = str(b_list[rnd - 1]) if rnd - 1 < len(b_list) else ""
                    if t_str:
                        pairs.append((tgt, t_str))
                if not pairs:
                    break

                found_map: dict[str, AudioCandidate] = {}
                for chunk in _chunk_titles_url_safe([t for _, t in pairs]):
                    try:
                        found_map.update(
                            _query_imageinfo_batch(
                                chunk,
                                canon_lang=canon_lang,
                                api_client=api_client,
                                known_speakers=known_speakers,
                            )
                        )
                    except HttpCircuitBreakerOpenError:
                        return batch_start, False

                new_rows: list[dict[str, object]] = []
                for tgt, t_str in pairs:
                    word = str(tgt.get("word") or "")
                    quota = max(1, int(tgt.get("max_clips") or 1))
                    seen_spks = word_speakers.get(word, set())
                    if len(seen_spks) >= quota:
                        continue
                    if (
                        word not in covered_words
                        and len(covered_words) >= plan.max_new_words
                    ):
                        continue
                    cand = found_map.get(t_str) or found_map.get(
                        t_str.replace("_", " ")
                    )
                    if cand is None:
                        missing_titles += 1
                        continue
                    if not classify_license(cand.raw_license).allowed:
                        rejected_license += 1
                        continue
                    spk_low = cand.speaker_name.strip().lower()
                    if spk_low in seen_spks:
                        continue
                    fr = tgt.get("freq_rank")
                    row = _verified_row_from_candidate(
                        cand,
                        origin=label,
                        freq_rank=fr if isinstance(fr, int) else None,
                    )
                    row["canonical_key"] = word
                    word_speakers.setdefault(word, set()).add(spk_low)
                    covered_words.add(word)
                    verified_rows.append(row)
                    new_rows.append(row)
                append_jsonl_lines(meta_path, new_rows)

            if label == "top_freq":
                nonlocal top_idx
                top_idx = idx
            else:
                nonlocal tail_idx
                tail_idx = idx
            _save_cursor(done=False)
        return idx, True

    top_idx, ok = _verify_targets(plan.top_freq_targets, top_idx, "top_freq")
    if not ok:
        _save_cursor(done=False)
        return verified_rows, False

    probes = build_wiktionary_probe_titles(canon_lang, plan.wiktionary_probe_words)
    if probes and probe_idx < len(probes) and len(covered_words) < plan.max_new_words:
        emit_progress(
            f"[studio:{canon_lang}] stage3 probing {len(probes) - probe_idx} Wiktionary titles"
        )
        while probe_idx < len(probes) and len(covered_words) < plan.max_new_words:
            batch_start = probe_idx
            pairs: list[tuple[str, str]] = []
            while probe_idx < len(probes) and len(pairs) < 50:
                w, t = probes[probe_idx]
                probe_idx += 1
                if w not in covered_words:
                    pairs.append((w, t))
            if not pairs:
                break
            found_map: dict[str, AudioCandidate] = {}
            for chunk in _chunk_titles_url_safe([t for _, t in pairs]):
                try:
                    found_map.update(
                        _query_imageinfo_batch(
                            chunk,
                            canon_lang=canon_lang,
                            api_client=api_client,
                            known_speakers=known_speakers,
                        )
                    )
                except HttpCircuitBreakerOpenError:
                    probe_idx = batch_start
                    _save_cursor(done=False)
                    return verified_rows, False
            new_rows: list[dict[str, object]] = []
            for w, t in pairs:
                if w in covered_words or len(covered_words) >= plan.max_new_words:
                    continue
                cand = found_map.get(t) or found_map.get(t.replace("_", " "))
                if cand is None:
                    continue
                if not classify_license(cand.raw_license).allowed:
                    rejected_license += 1
                    continue
                row = _verified_row_from_candidate(cand, origin="wiktionary_probe")
                row["canonical_key"] = w
                covered_words.add(w)
                verified_rows.append(row)
                new_rows.append(row)
            append_jsonl_lines(meta_path, new_rows)
            _save_cursor(done=False)

    tail_idx, ok = _verify_targets(plan.tail_targets, tail_idx, "studio_tail")
    if not ok:
        _save_cursor(done=False)
        return verified_rows, False

    if not meta_path.is_file():
        atomic_write_text(meta_path, "")
    _save_cursor(done=True)
    return verified_rows, True
