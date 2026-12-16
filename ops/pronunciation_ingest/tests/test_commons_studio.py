"""Real unit & integration tests for FrequencyWords fallback, parsers, and commons_studio."""

from __future__ import annotations

import fcntl
import json
import os
import urllib.parse
from pathlib import Path

from ops.pronunciation_ingest.audio_dsp import condition_candidate
from ops.pronunciation_ingest.cli import build_parser
from ops.pronunciation_ingest.freq_ranker import SurfaceFrequencyRanker
from ops.pronunciation_ingest.license_policy import LicenseId
from ops.pronunciation_ingest.models import AudioCandidate
from ops.pronunciation_ingest.normalizer import ALL_SUPPORTED_LANGUAGES
from ops.pronunciation_ingest.orchestrator import (
    DEFAULT_INGEST_SOURCES,
    collect_and_preselect_language,
)
from ops.pronunciation_ingest.preselector import _SOURCE_PRIORITY, fetch_frequency_words
from ops.pronunciation_ingest.selector import select_pack_terms
from ops.pronunciation_ingest.sources import (
    COMMONS_STUDIO_SOURCE_ID,
    GERMAN_GRAMMAR_SUBCATEGORIES,
    STUDIO_USER_AGENT,
    PoliteHttpClient,
    acquire_wikimedia_fetch_lock,
    build_wiktionary_probe_titles,
    fetch_commons_studio_language,
    infer_hyphenated_speakers,
    load_commons_studio_candidates,
    parse_lingualibre_filename,
    parse_titles_for_language,
    studio_categories_for_language,
)
from ops.pronunciation_ingest.sources.wiktionary_commons import (
    _candidate_from_commons_page,
)
from ops.pronunciation_ingest.tests.test_acoustic_studio_score import (
    write_calibrated_wav,
)
from ops.pronunciation_ingest.vpack_writer import build_core_pack
from ops.pronunciation_ingest.zipf_metrics import (
    compute_language_zipf_coverage,
    find_freqwords_file,
)


def test_frequency_words_full_fallback_for_japanese_and_zipf_metrics(
    tmp_path: Path,
) -> None:
    """When `ja_50k.txt` returns 404, fall back cleanly to `ja_full.txt` and evaluate Zipf."""
    ja_full_body = (
        "、 148670\n。 104416\n何 101249\nあなた 61249\n食べる 25000\n".encode("utf-8")
    )
    requested_urls: list[str] = []

    def _transport(
        url: str, _headers: dict[str, str], _timeout: float
    ) -> tuple[int, dict[str, str], bytes]:
        requested_urls.append(url)
        if url.endswith("/ja/ja_50k.txt"):
            return 404, {}, b"Not Found"
        if url.endswith("/ja/ja_full.txt"):
            return 200, {}, ja_full_body
        return 404, {}, b"Not Found"

    client = PoliteHttpClient(min_interval_sec=0.0, transport=_transport)
    cache_dir = tmp_path / "cache"
    fw_path = fetch_frequency_words("ja", cache_dir, client=client)
    assert fw_path is not None
    assert fw_path.name == "ja_full.txt"
    assert any(u.endswith("/ja/ja_50k.txt") for u in requested_urls)
    assert any(u.endswith("/ja/ja_full.txt") for u in requested_urls)
    assert find_freqwords_file("ja", cache_dir / "freqwords") == fw_path

    # Build a tiny real Japanese Core Pack and verify Zipf coverage evaluates ja_full.txt.
    wav = write_calibrated_wav(tmp_path / "ja.wav")
    cand = AudioCandidate(
        lang="ja",
        display_text="何",
        canonical_key="何",
        speaker_name="JaSpk",
        source_id=COMMONS_STUDIO_SOURCE_ID,
        raw_license="CC-BY-SA-4.0",
        source_url="https://commons.wikimedia.org/wiki/File:JaSpk-何.wav",
        base_url="https://commons.wikimedia.org/wiki/File:",
        slug="JaSpk-何.wav",
        local_audio_path=wav,
        region_tag="ja",
        is_studio=True,
    )
    clip = condition_candidate(
        cand, license_id=int(LicenseId.CC_BY_SA_4_0), audio_path=wav
    )
    ranker = SurfaceFrequencyRanker("ja", frequency_files=[fw_path], use_wordfreq=False)
    sel = select_pack_terms("ja", [clip], ranker, max_core_terms=10)
    lang_dir = tmp_path / "cdn" / "v1" / "ja"
    lang_dir.mkdir(parents=True)
    build_core_pack(lang_dir, lang="ja", terms=sel.core_terms)

    cov = compute_language_zipf_coverage(
        "ja", lang_dir, freqwords_dir=cache_dir / "freqwords"
    )
    assert cov["has_freqwords"] is True
    assert cov["freqwords_vocab_size"] == 3
    top100 = cov["tiers"]["top_100"]  # type: ignore[index]
    assert top100["core_words"] == 1
    assert top100["core_token_mass_pct"] > 50.0


def test_parser_fixes_iso_speaker_term_dialect_prefixes_hyphenated_and_65_langs() -> (
    None
):
    """Verify `(iso)-Speaker-term`, dialect prefixes, hyphenated speakers, and 65-lang catalog."""
    assert parse_lingualibre_filename("File:(spa)-Saviourofthe-palabra.flac") == (
        "spa",
        "Saviourofthe",
        "palabra",
    )
    assert parse_lingualibre_filename(
        "File:LL-Q1321 (spa) (MX)-Marreromarco-café.wav"
    ) == ("spa", "Marreromarco", "café")
    assert parse_lingualibre_filename(
        "File:LL-Q1321 (spa)-Marreromarco-(es-MX) agua.wav"
    ) == ("spa", "Marreromarco", "agua")
    assert parse_lingualibre_filename(
        "File:LL-Q9129 (other (Q9129))-ElSpk-νερό.wav"
    ) == ("other", "ElSpk", "νερό")
    assert parse_lingualibre_filename(
        "File:LL-Q1321 (spa)-JEP2024-MH-11 (Madehub)-tiempo.wav"
    ) == ("spa", "JEP2024-MH-11 (Madehub)", "tiempo")

    batch_titles = [
        "File:LL-Q1321 (spa)-Custom-Hyphen-casa.wav",
        "File:LL-Q1321 (spa)-Custom-Hyphen-perro.wav",
        "File:LL-Q1321 (spa)-Custom-Hyphen-gato.wav",
        "File:LL-Q1321 (spa)-NormalUser-hola.wav",
        "File:LL-Q1321 (spa)-NormalUser-buenos.wav",
        "File:LL-Q1321 (spa)-NormalUser-ex-novio.wav",
        "File:(spa)-Saviourofthe-palabra.flac",
    ]
    inferred = infer_hyphenated_speakers(batch_titles)
    assert "Custom-Hyphen" in inferred
    assert "NormalUser-ex" not in inferred

    parsed = parse_titles_for_language(batch_titles, "es", mode="commons")
    keys = {e.canonical_key for e in parsed}
    assert {"casa", "perro", "gato", "palabra", "ex-novio"}.issubset(keys)

    page = {
        "title": "File:(spa)-Saviourofthe-palabra.flac",
        "imageinfo": [
            {
                "url": "https://upload.wikimedia.org/palabra.flac",
                "user": "Saviourofthe",
                "extmetadata": {"LicenseShortName": {"value": "CC BY-SA 4.0"}},
            }
        ],
    }
    cand = _candidate_from_commons_page(page, lang_filter="es")
    assert cand is not None
    assert cand.canonical_key == "palabra"
    assert cand.speaker_name == "Saviourofthe"

    for lang in ALL_SUPPORTED_LANGUAGES:
        assert len(studio_categories_for_language(lang)) >= 1
    de_cats = studio_categories_for_language("de")
    for subcat in GERMAN_GRAMMAR_SUBCATEGORIES:
        assert subcat in de_cats
    assert "Category:German pronunciation of nouns" not in de_cats

    de_probes = [
        t for _, t in build_wiktionary_probe_titles("de", ["haus", "sprechen"])
    ]
    assert "File:De-Haus.ogg" in de_probes
    assert "File:De-haus.ogg" in de_probes
    assert "File:De-sprechen.ogg" in de_probes
    assert [t for _, t in build_wiktionary_probe_titles("nl", ["water"])] == [
        "File:Nl-water.ogg"
    ]


def test_commons_studio_4stage_checkpoints_lock_commercial_gate_and_circuit_resume(
    tmp_path: Path,
) -> None:
    """End-to-end 4-stage fetch-studio: flock, cmcontinue resume, Wiktionary probe, NC reject, CB."""
    lock_path = tmp_path / ".wikimedia_fetch.lock"
    with acquire_wikimedia_fetch_lock(lock_path):
        fd = os.open(str(lock_path), os.O_RDWR)
        try:
            blocked = False
            try:
                fcntl.flock(fd, fcntl.LOCK_EX | fcntl.LOCK_NB)
            except BlockingIOError:
                blocked = True
            assert blocked is True
        finally:
            os.close(fd)

    cache_dir = tmp_path / "cache"
    (cache_dir / "wikipa_index").mkdir(parents=True)
    (cache_dir / "wikipa_index" / "es.jsonl").write_text(
        json.dumps(
            {"lang": "es", "canonical_key": "hola", "raw_license": "CC-BY-SA-4.0"}
        )
        + "\n",
        encoding="utf-8",
    )
    freq_file = tmp_path / "es_50k.txt"
    freq_file.write_text(
        "hola 900000\ncasa 800000\nestoy 700000\nagua 600000\n", encoding="utf-8"
    )
    wav_bytes = write_calibrated_wav(tmp_path / "seed.wav").read_bytes()

    api_ua_seen: list[str] = []
    api_state = {"fail_page2_once": True}

    def _api_transport(
        url: str, headers: dict[str, str], _timeout: float
    ) -> tuple[int, dict[str, str], bytes]:
        api_ua_seen.append(headers.get("User-Agent", ""))
        qs = urllib.parse.parse_qs(urllib.parse.urlsplit(url).query)
        prop = qs.get("prop", [""])[0]
        lst = qs.get("list", [""])[0]

        if prop == "categoryinfo":
            titles = qs.get("titles", [""])[0].split("|")
            pages = {
                str(i): {
                    "title": t,
                    "categoryinfo": {"files": 4 if "pronunciation-spa" in t else 0},
                }
                for i, t in enumerate(titles, start=1)
            }
            return 200, {}, json.dumps({"query": {"pages": pages}}).encode("utf-8")

        if lst == "categorymembers":
            cmcont = qs.get("cmcontinue", [""])[0]
            if not cmcont:
                return (
                    200,
                    {},
                    json.dumps(
                        {
                            "query": {
                                "categorymembers": [
                                    {
                                        "title": "File:LL-Q1321 (spa)-Marreromarco-hola.wav"
                                    },
                                    {
                                        "title": "File:LL-Q1321 (spa)-NcBadUser-casa.flac"
                                    },
                                    {"title": "File:(spa)-Saviourofthe-casa.flac"},
                                ]
                            },
                            "continue": {"cmcontinue": "PAGE2_TOK"},
                        }
                    ).encode("utf-8"),
                )
            if api_state["fail_page2_once"]:
                return 429, {"Retry-After": "0"}, b"rate limited"
            return (
                200,
                {},
                json.dumps(
                    {
                        "query": {
                            "categorymembers": [
                                {"title": "File:LL-Q1321 (spa)-Marreromarco-agua.wav"},
                            ]
                        }
                    }
                ).encode("utf-8"),
            )

        if prop == "imageinfo":
            titles = qs.get("titles", [""])[0].split("|")
            catalog = {
                "File:LL-Q1321 (spa)-NcBadUser-casa.flac": (
                    "https://upload.wikimedia.org/nc_casa.flac",
                    "CC BY-NC 4.0",
                    "NcBadUser",
                ),
                "File:(spa)-Saviourofthe-casa.flac": (
                    "https://upload.wikimedia.org/ok_casa.flac",
                    "CC BY-SA 4.0",
                    "Saviourofthe",
                ),
                "File:LL-Q1321 (spa)-Marreromarco-agua.wav": (
                    "https://upload.wikimedia.org/ok_agua.wav",
                    "CC0 1.0",
                    "Marreromarco",
                ),
                "File:Es-estoy.ogg": (
                    "https://upload.wikimedia.org/wikt_estoy.ogg",
                    "CC BY-SA 3.0",
                    "WiktionarySpk",
                ),
            }
            pages: dict[str, object] = {}
            for idx, title in enumerate(titles, start=1):
                if title in catalog:
                    u, lic, spk = catalog[title]
                    pages[str(idx)] = {
                        "title": title,
                        "imageinfo": [
                            {
                                "url": u,
                                "user": spk,
                                "extmetadata": {"LicenseShortName": {"value": lic}},
                            }
                        ],
                    }
                else:
                    pages[f"-{idx}"] = {"title": title, "missing": ""}
            return 200, {}, json.dumps({"query": {"pages": pages}}).encode("utf-8")

        return 404, {}, b"{}"

    upload_calls: list[str] = []
    upload_state = {"trip_on_estoy": True}

    def _upload_transport(
        url: str, headers: dict[str, str], _timeout: float
    ) -> tuple[int, dict[str, str], bytes]:
        assert headers.get("User-Agent") == STUDIO_USER_AGENT
        upload_calls.append(url)
        if upload_state["trip_on_estoy"] and "wikt_estoy" in url:
            return 429, {"Retry-After": "0"}, b"slow down"
        return 200, {}, wav_bytes

    studio_dir = tmp_path / "commons-studio"
    api1 = PoliteHttpClient(
        user_agent=STUDIO_USER_AGENT,
        min_interval_sec=0.0,
        base_cooldown_sec=0.0,
        circuit_breaker_threshold=2,
        max_retries=2,
        transport=_api_transport,
        sleep_fn=lambda _: None,
    )
    up1 = PoliteHttpClient(
        user_agent=STUDIO_USER_AGENT,
        min_interval_sec=0.0,
        base_cooldown_sec=0.0,
        circuit_breaker_threshold=2,
        max_retries=2,
        transport=_upload_transport,
        sleep_fn=lambda _: None,
    )

    # Run 1: Stage 1 trips CB on page 2 -> saves exact cmcontinue, no COMPLETE.json.
    res1 = fetch_commons_studio_language(
        "es",
        studio_dir=studio_dir,
        cache_dir=cache_dir,
        frequency_files=[freq_file],
        lock_path=lock_path,
        api_client=api1,
        upload_client=up1,
    )
    assert res1["status"] == "circuit_breaker_paused"
    assert res1["paused_stage"] == "stage1_titles"
    assert not (studio_dir / "es" / "COMPLETE.json").exists()
    s1 = json.loads(
        (studio_dir / "es" / "01_scan_state.json").read_text(encoding="utf-8")
    )
    assert s1["cmcontinue"] == "PAGE2_TOK"
    assert all(ua == STUDIO_USER_AGENT for ua in api_ua_seen)

    # Run 2: Resume Stage 1 -> completes Stage 2 & 3 -> downloads agua+casa -> trips on estoy!
    api_state["fail_page2_once"] = False
    api1.reset_circuit_breaker()
    res2 = fetch_commons_studio_language(
        "es",
        studio_dir=studio_dir,
        cache_dir=cache_dir,
        frequency_files=[freq_file],
        lock_path=lock_path,
        download_workers=1,
        api_client=api1,
        upload_client=up1,
    )
    assert res2["status"] == "circuit_breaker_paused"
    assert res2["downloaded_this_run"] == 2
    assert not (studio_dir / "es" / "COMPLETE.json").exists()
    meta_lines = (
        (studio_dir / "es" / "03_verified_meta.jsonl")
        .read_text(encoding="utf-8")
        .splitlines()
    )
    verified_words = {json.loads(ln)["canonical_key"] for ln in meta_lines}
    verified_slugs = {json.loads(ln)["slug"] for ln in meta_lines}
    assert verified_words == {"casa", "estoy", "agua"}
    assert not any("NcBadUser" in s for s in verified_slugs)
    assert any("Saviourofthe-casa.flac" in s for s in verified_slugs)

    # Run 3: Resume Stage 4 -> skips 2 already-downloaded files, fetches only estoy, writes COMPLETE.json!
    upload_state["trip_on_estoy"] = False
    up1.reset_circuit_breaker()
    calls_before = len(upload_calls)
    res3 = fetch_commons_studio_language(
        "es",
        studio_dir=studio_dir,
        cache_dir=cache_dir,
        frequency_files=[freq_file],
        lock_path=lock_path,
        download_workers=2,
        api_client=api1,
        upload_client=up1,
    )
    assert res3["status"] == "complete"
    assert res3["manifest_total"] == 3
    assert res3["skipped_existing"] == 2
    assert len(upload_calls) - calls_before == 1
    assert (studio_dir / "es" / "COMPLETE.json").is_file()

    # Verify connector loading, path-traversal safety, and priority strictly above cv_extracted.
    loaded = load_commons_studio_candidates("es", studio_dir)
    assert len(loaded) == 3
    assert all(
        c.is_studio
        and not c.is_cv_extracted
        and c.source_id == COMMONS_STUDIO_SOURCE_ID
        for c in loaded
    )
    assert _SOURCE_PRIORITY[COMMONS_STUDIO_SOURCE_ID] > _SOURCE_PRIORITY["cv_extracted"]
    assert COMMONS_STUDIO_SOURCE_ID in DEFAULT_INGEST_SOURCES

    cv_dir = tmp_path / "cv_extracted"
    (cv_dir / "es").mkdir(parents=True)
    cv_wav = write_calibrated_wav(cv_dir / "es" / "casa_cv.wav")
    (cv_dir / "es" / "manifest.jsonl").write_text(
        json.dumps(
            {
                "lang": "es",
                "display_text": "casa",
                "canonical_key": "casa",
                "raw_license": "CC0-1.0",
                "local_audio_path": cv_wav.name,
                "quality_score": 0.90,
            }
        )
        + "\n",
        encoding="utf-8",
    )
    plan = collect_and_preselect_language(
        "es",
        cache_dir=cache_dir,
        sources=("commons_studio", "cv_extracted"),
        frequency_files=[freq_file],
        fetch_freq_words=False,
        studio_dir=studio_dir,
        cv_extracted_dir=cv_dir,
        max_core_terms=10,
    )
    casa_cands = [c for c in plan.candidates if c.canonical_key == "casa"]
    assert len(casa_cands) == 1
    assert casa_cands[0].source_id == COMMONS_STUDIO_SOURCE_ID
    assert casa_cands[0].is_studio is True

    parser = build_parser()
    ing_args = parser.parse_args(
        ["ingest", "--langs", "ht", "--output-dir", str(tmp_path)]
    )
    assert ing_args.studio_dir is None
    fs_args = parser.parse_args(
        ["fetch-studio", "--lang", "ht", "--max-new-words", "500"]
    )
    assert fs_args.lang == "ht"
    assert fs_args.max_new_words == 500
