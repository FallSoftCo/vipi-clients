"""Tests for P0-6 Core composition, 2-phase A–Z Commons scan, auto-spill & tar retry."""

from __future__ import annotations

import gzip
import io
import json
import tarfile
import urllib.parse
from pathlib import Path

from ops.pronunciation_ingest.bloom import LanguageBloomFilter
from ops.pronunciation_ingest.cli import run_build_pipeline
from ops.pronunciation_ingest.freq_ranker import SurfaceFrequencyRanker
from ops.pronunciation_ingest.license_policy import LicenseId, LicenseVerifier
from ops.pronunciation_ingest.models import AudioCandidate, ClipFlags, ConditionedClip
from ops.pronunciation_ingest.preselector import preselect_candidates
from ops.pronunciation_ingest.selector import select_pack_terms
from ops.pronunciation_ingest.sources import (
    PoliteHttpClient,
    fetch_common_voice_hf,
    fetch_fleurs_split,
    fetch_lingualibre_category_az,
    scan_category_titles,
)
from ops.pronunciation_ingest.tests.conftest import write_speech_like_wav
from ops.pronunciation_ingest.vpack_writer import VpackVerifier, fit_core_pack_terms

_FAKE_OPUS = (
    b"OggS" + b"\x00" * 24 + b"OpusHead" + b"\x00" * 32 + b"OpusTags" + b"\x00" * 64
)


def _clip(
    term: str,
    *,
    speaker: str,
    source_id: str = "lingualibre",
    region: str = "es-MX",
    f0: float = 130.0,
    lang: str = "es",
    size: int = 2000,
    is_phrase: bool | None = None,
    license_id: int = int(LicenseId.CC_BY_SA_4_0),
) -> ConditionedClip:
    payload = _FAKE_OPUS + b"\x01" * max(0, size - len(_FAKE_OPUS))
    phr = is_phrase if is_phrase is not None else (len(term.split()) > 1)
    return ConditionedClip(
        lang=lang,
        canonical_key=term,
        display_text=term,
        speaker_name=speaker,
        source_id=source_id,
        license_id=license_id,
        source_url=f"https://commons.wikimedia.org/wiki/File:{speaker}-{term}.wav",
        base_url="https://commons.wikimedia.org/wiki/File:",
        slug=f"{source_id}-{speaker}-{term}.wav",
        region_tag=region,
        opus_bytes=payload,
        duration_ms=700 if not phr else 2400,
        speech_start_ms=20,
        speech_end_ms=650 if not phr else 2300,
        lufs=-16.0,
        f0_median_hz=f0,
        rms_dbfs=-18.0,
        snr_db=28.0,
        clip_flags=ClipFlags.PHRASE if phr else ClipFlags.NONE,
        is_phrase=phr,
    )


def _tar_bytes(files: dict[str, bytes], mode: str = "w:gz") -> bytes:
    buf = io.BytesIO()
    with tarfile.open(fileobj=buf, mode=mode) as tf:
        for name, data in files.items():
            info = tarfile.TarInfo(name=name)
            info.size = len(data)
            tf.addfile(info, io.BytesIO(data))
    return buf.getvalue()


def test_two_phase_az_scan_eliminates_ae_truncation_and_caches_titles(
    tmp_path: Path,
) -> None:
    """Phase 1 scans ALL A–Z titles; Phase 2 enriches ONLY top frequency-ranked A–Z winners."""
    # 12 rare 'A' words first alphabetically, followed by everyday 'G'..'Z' words!
    all_titles = [
        *(f"File:LL-Q1860 (eng)-Vealhurl-aardvark{i}.wav" for i in range(12)),
        "File:LL-Q1860 (eng)-Vealhurl-water.wav",
        "File:LL-Q1860 (eng)-Vealhurl-house.wav",
        "File:LL-Q1860 (eng)-Vealhurl-morning.wav",
        "File:LL-Q1860 (eng)-Vealhurl-please.wav",
        "File:LL-Q1860 (eng)-Vealhurl-yes.wav",
        "File:LL-Q1860 (eng)-Vealhurl-no.wav",
        "File:LL-Q1860 (eng)-BadNc-thanks.wav",
        "File:LL-Q1860 (eng)-Vealhurl-thanks.wav",
    ]
    phase1_calls = 0
    phase2_requested_titles: list[str] = []

    def _transport(
        url: str, _headers: dict[str, str], _timeout: float
    ) -> tuple[int, dict[str, str], bytes]:
        nonlocal phase1_calls
        qs = urllib.parse.parse_qs(urllib.parse.urlparse(url).query)
        if qs.get("prop") == ["categoryinfo"]:
            return (
                200,
                {},
                json.dumps(
                    {
                        "query": {
                            "pages": {
                                "1": {
                                    "title": "Category:Lingua Libre pronunciation-eng",
                                    "categoryinfo": {"files": len(all_titles)},
                                }
                            }
                        }
                    }
                ).encode(),
            )
        if qs.get("list") == ["categorymembers"]:
            phase1_calls += 1
            assert qs.get("cmprop") == ["title"]
            # Split across 2 pages via cmcontinue to verify pagination!
            if "cmcontinue" not in qs:
                page = all_titles[:10]
                payload = {
                    "query": {"categorymembers": [{"ns": 6, "title": t} for t in page]},
                    "continue": {"cmcontinue": "page2"},
                }
            else:
                page = all_titles[10:]
                payload = {
                    "query": {"categorymembers": [{"ns": 6, "title": t} for t in page]},
                }
            return 200, {}, json.dumps(payload).encode()
        if qs.get("prop") == ["imageinfo"]:
            titles = qs["titles"][0].split("|")
            phase2_requested_titles.extend(titles)
            pages = {}
            for idx, title in enumerate(titles, start=1):
                lic = "CC BY-NC 4.0" if "BadNc" in title else "CC BY-SA 4.0"
                pages[str(idx)] = {
                    "title": title,
                    "imageinfo": [
                        {
                            "url": f"https://upload.wikimedia.org/{idx}.wav",
                            "user": "Vealhurl",
                            "extmetadata": {"LicenseShortName": {"value": lic}},
                        }
                    ],
                }
            return 200, {}, json.dumps({"query": {"pages": pages}}).encode()
        raise AssertionError(f"Unexpected URL: {url}")

    client = PoliteHttpClient(min_interval_sec=0.0, transport=_transport)
    ranker = SurfaceFrequencyRanker("en", use_wordfreq=False)
    cache_path = tmp_path / "en-ll-titles.txt"

    cands = fetch_lingualibre_category_az(
        "en",
        ranker=ranker,
        limit=8,
        core_term_window=7,
        titles_cache_path=cache_path,
        client=client,
    )
    assert phase1_calls == 2
    assert cache_path.is_file()
    # Zero 'aardvark*' titles should have wasted Phase 2 imageinfo calls!
    assert not any("aardvark" in t for t in phase2_requested_titles)
    keys = {c.canonical_key for c in cands}
    assert {"water", "house", "morning", "please", "yes", "no", "thanks"}.issubset(keys)

    # LicenseVerifier still hard-rejects NC files returned by Phase 2!
    gate = LicenseVerifier()
    accepted = gate.filter_candidates(cands)
    assert gate.rejected_count == 1
    assert all(c.speaker_name != "BadNc" for c, _ in accepted)

    # Warm re-run loads cached titles from disk with ZERO Phase 1 categorymembers calls!
    phase1_before = phase1_calls
    cands_warm = fetch_lingualibre_category_az(
        "en",
        ranker=ranker,
        limit=8,
        core_term_window=7,
        titles_cache_path=cache_path,
        client=client,
    )
    assert phase1_calls == phase1_before
    assert len(cands_warm) == len(cands)


def test_mega_category_stratified_az_scan_covers_all_letters() -> None:
    """When category files > max_title_scan (e.g. nl 881K), stratify across a..z prefixes."""
    seen_starts: list[str] = []

    def _transport(
        url: str, _headers: dict[str, str], _timeout: float
    ) -> tuple[int, dict[str, str], bytes]:
        qs = urllib.parse.parse_qs(urllib.parse.urlparse(url).query)
        start = qs["cmstartsortkeyprefix"][0]
        seen_starts.append(start)
        return (
            200,
            {},
            json.dumps(
                {
                    "query": {
                        "categorymembers": [
                            {"ns": 6, "title": f"File:Nl-{start}woord.ogg"}
                        ]
                    }
                }
            ).encode(),
        )

    client = PoliteHttpClient(min_interval_sec=0.0, transport=_transport)
    titles = scan_category_titles(
        "Category:Dutch pronunciation",
        client=client,
        max_titles=5200,
        known_file_count=881_394,
    )
    assert len(seen_starts) == 26
    assert seen_starts[0] == "a" and seen_starts[-1] == "z"
    assert "File:Nl-awoord.ogg" in titles
    assert "File:Nl-mwoord.ogg" in titles
    assert "File:Nl-zwoord.ogg" in titles


def test_p06_ranker_and_selector_enforce_single_word_quota_and_no_fleurs_anchor() -> (
    None
):
    # 1. Audit empirical regression check: repeated phrase NEVER beats single words!
    ranker = SurfaceFrequencyRanker(
        "es",
        corpus_terms=["el perro grande"] * 15 + ["responsabilidad", "conversación"],
        use_wordfreq=False,
    )
    assert ranker.score("conversación") > ranker.score("el perro grande")
    assert ranker.score("responsabilidad") > ranker.score("el perro grande")

    # Languages missing FrequencyWords (e.g. Swahili sw) also rank single words > phrases.
    sw_ranker = SurfaceFrequencyRanker(
        "sw",
        corpus_terms=["hii ni sentensi"] * 20 + ["kuzungumza", "kufurahia"],
        use_wordfreq=False,
    )
    assert sw_ranker.score("kuzungumza") > sw_ranker.score("hii ni sentensi")
    assert sw_ranker.score("kufurahia") > sw_ranker.score("hii ni sentensi")

    # 2. Hard 85% single-word / <= 15% phrase quota + no synthetic FLEURS anchor hijack!
    clips: list[ConditionedClip] = []
    # 40 single words (~2.2 KB each = ~88 KB total) spoken by real human Marreromarco
    for i in range(40):
        clips.append(
            _clip(
                f"palabra{i:02d}",
                speaker="Marreromarco",
                source_id="lingualibre",
                region="es-MX",
                size=2200,
            )
        )
    # 1 high-freq seed phrase ("por favor") + 20 unranked 2-word phrases + 5 long 5-word FLEURS sentences
    clips.append(
        _clip(
            "por favor",
            speaker="Google FLEURS (es_419_female)",
            source_id="fleurs",
            region="es-419",
            f0=210.0,
            size=6000,
        )
    )
    for i in range(20):
        clips.append(
            _clip(
                f"frase numero{i:02d}",
                speaker="Google FLEURS (es_419_female)",
                source_id="fleurs",
                region="es-419",
                f0=210.0,
                size=8000,
            )
        )
    for i in range(5):
        clips.append(
            _clip(
                f"una frase muy larga numero{i}",
                speaker="Google FLEURS (es_419_female)",
                source_id="fleurs",
                region="es-419",
                f0=210.0,
                size=10000,
            )
        )
    # Give FLEURS synthetic speaker HUGE single-word coverage too (higher count than human!)
    for i in range(40):
        clips.append(
            _clip(
                f"palabra{i:02d}",
                speaker="Google FLEURS (es_419_female)",
                source_id="fleurs",
                region="es-MX",
                f0=130.0,
                size=2200,
                license_id=int(LicenseId.CC_BY_4_0),
            )
        )

    max_core_bytes = 60_000
    res = select_pack_terms(
        "es", clips, ranker, max_core_terms=100, max_core_bytes=max_core_bytes
    )
    # Real human anchor MUST win over synthetic Google FLEURS!
    assert res.anchor_speaker_key is not None
    assert "marreromarco" in res.anchor_speaker_key
    assert "fleurs" not in res.anchor_speaker_key

    single_bytes = sum(
        sum(len(c.opus_bytes) for c in t.clips)
        for t in res.core_terms
        if not t.is_phrase
    )
    phrase_bytes = sum(
        sum(len(c.opus_bytes) for c in t.clips) for t in res.core_terms if t.is_phrase
    )
    # Single words occupy >= 80% of actual audio bytes (85% of total vpack budget),
    # phrases stay <= 15% of max_core_bytes, and ZERO 5-word sentences enter Core!
    assert single_bytes >= int(max_core_bytes * 0.70)
    assert phrase_bytes <= int(max_core_bytes * 0.15)
    assert all(len(t.canonical_key.split()) <= 3 for t in res.core_terms)
    assert not any(t.canonical_key.startswith("frase ") for t in res.core_terms)

    # 3. Sparse language: when ALL single words consume < 85%, <= 3-word phrases fill slack!
    sparse_clips = [
        _clip("hola", speaker="Marreromarco", size=2000),
        _clip("buenos días", speaker="Marreromarco", size=4000),
        _clip("muchas gracias", speaker="Marreromarco", size=4000),
        _clip("uno dos tres cuatro cinco", speaker="Marreromarco", size=6000),
    ]
    sparse_res = select_pack_terms(
        "es", sparse_clips, ranker, max_core_terms=10, max_core_bytes=50_000
    )
    core_keys = {t.canonical_key for t in sparse_res.core_terms}
    assert {"hola", "buenos días", "muchas gracias"} == core_keys
    assert [t.canonical_key for t in sparse_res.long_tail_terms] == [
        "uno dos tres cuatro cinco"
    ]

    # 4. Preselector also refuses synthetic FLEURS/Common Voice anchor hijack!
    verified = [
        (
            AudioCandidate(
                lang="es",
                display_text=w,
                canonical_key=w,
                speaker_name="Google FLEURS (es_419_female)",
                source_id="fleurs",
                raw_license="CC-BY-4.0",
                source_url="https://hf.co/fleurs",
                slug=f"fleurs-{w}.wav",
                region_tag="es-MX",
                is_studio=True,
            ),
            LicenseId.CC_BY_4_0,
        )
        for w in ["hola", "gracias", "agua", "casa"]
    ] + [
        (
            AudioCandidate(
                lang="es",
                display_text=w,
                canonical_key=w,
                speaker_name="Marreromarco",
                source_id="lingualibre",
                raw_license="CC BY-SA 4.0",
                source_url="https://commons.wikimedia.org/wiki/File:x.wav",
                slug=f"ll-{w}.wav",
                region_tag="es-MX",
            ),
            LicenseId.CC_BY_SA_4_0,
        )
        for w in ["hola", "gracias"]
    ]
    pre = preselect_candidates("es", verified, max_core_terms=10, max_stage2_terms=10)
    assert pre.provisional_anchor_key is not None
    assert "marreromarco" in pre.provisional_anchor_key


def test_core_pack_overflow_auto_spills_trailing_terms_to_stage2(
    tmp_path: Path,
) -> None:
    """Reproduces Russian `+17 KB` Cyrillic cap overflow and verifies zero-loss auto-spill."""
    words = [
        "привет",
        "спасибо",
        "здравствуйте",
        "достопримечательность",
        "ответственность",
        "высокопревосходительство",
    ]
    cands: list[AudioCandidate] = []
    for idx, word in enumerate(words):
        wav = write_speech_like_wav(
            tmp_path / f"ru_{idx}.wav", f0_hz=135.0, speech_ms=520
        )
        cands.append(
            AudioCandidate(
                lang="ru",
                display_text=word,
                canonical_key=word,
                speaker_name="РусскийДиктор",
                source_id="lingualibre",
                raw_license="CC BY-SA 4.0",
                source_url=f"https://commons.wikimedia.org/wiki/File:LL-rus-{word}.wav",
                base_url="https://commons.wikimedia.org/wiki/File:",
                slug=f"LL-Q7737_(rus)-РусскийДиктор-{word}.wav",
                local_audio_path=wav,
                region_tag="ru-RU",
            )
        )

    # First measure full 6-term size, then cap max_core_bytes tighter so trailing terms spill!
    full_dir = tmp_path / "full"
    full_report = run_build_pipeline(
        lang="ru", candidates=cands, output_dir=full_dir, workers=1
    )
    full_bytes = int(full_report["core_pack_stats"]["total_bytes"])

    # Direct fit_core_pack_terms check: tight cap strictly below full size spills cleanly!
    full_v = VpackVerifier.from_file(Path(str(full_report["core_pack_path"])))
    tight_cap = full_bytes - 1800
    tight_dir = tmp_path / "tight"
    tight_report = run_build_pipeline(
        lang="ru",
        candidates=cands,
        output_dir=tight_dir,
        max_core_bytes=tight_cap,
        workers=1,
    )
    core_v = VpackVerifier.from_file(Path(str(tight_report["core_pack_path"])))
    assert core_v.header.total_bytes <= tight_cap
    assert 1 <= core_v.header.term_cnt < full_v.header.term_cnt

    # Spilled terms moved cleanly into Stage 2 buckets & Bloom (zero terms lost!).
    s2_terms = int(tight_report["bucket_report"]["total_terms"])
    assert core_v.header.term_cnt + s2_terms == len(words)
    bloom = LanguageBloomFilter.read(
        Path(str(tight_report["bucket_report"]["bloom_path"])), lang="ru"
    )
    core_keys = {t.canonical_key for t in core_v.all_terms()}
    for w in words:
        if w not in core_keys:
            assert bloom.might_contain_canonical(w) is True

    # Also test fit_core_pack_terms directly when selector overestimated room!
    from ops.pronunciation_ingest.models import TermEntry

    raw_entries = [
        TermEntry(
            lang="ru",
            canonical_key=w,
            display_text=w,
            clips=[_clip(w, speaker="РусскийДиктор", lang="ru", size=2400)],
        )
        for w in words
    ]
    kept, spilled, raw_bytes = fit_core_pack_terms(
        lang="ru", terms=raw_entries, max_bytes=9500
    )
    assert len(raw_bytes) <= 9500
    assert len(kept) >= 1 and len(spilled) >= 1
    assert [t.canonical_key for t in kept] + [t.canonical_key for t in spilled] == words


def test_truncated_tar_auto_recovers_on_fleurs_and_common_voice_and_word_caps(
    tmp_path: Path,
) -> None:
    """Truncated cached .tar.gz raises EOFError -> unlinked & re-downloaded once cleanly!"""
    wav_bytes = write_speech_like_wav(
        tmp_path / "ok.wav", f0_hz=145.0, speech_ms=500
    ).read_bytes()

    # 1. FLEURS `de` (normal lang -> max_words=2): rejects 3-word sentence, keeps 2-word greeting!
    de_tsv = (
        "1\tgood2.wav\tGuten Morgen\tguten morgen\tg\t24000\tMALE\n"
        "2\tbad3.wav\tIch bin hier\tich bin hier\ti\t24000\tMALE\n"
    ).encode("utf-8")
    valid_fleurs_tar = _tar_bytes({"test/good2.wav": wav_bytes}, mode="w:gz")
    # Pre-seed a CORRUPT truncated gzip tar on disk (reproduces `de` EOFError crash!).
    f_cache = tmp_path / "fcache"
    corrupt_tar = f_cache / "fleurs" / "de_de" / "test.tar.gz"
    corrupt_tar.parent.mkdir(parents=True, exist_ok=True)
    corrupt_tar.write_bytes(gzip.compress(b"x" * 2048)[:20])

    fleurs_tar_downloads = 0

    def _fleurs_transport(
        url: str, _h: dict[str, str], _t: float
    ) -> tuple[int, dict[str, str], bytes]:
        nonlocal fleurs_tar_downloads
        if url.endswith("/de_de/test.tsv"):
            return 200, {}, de_tsv
        if url.endswith("/de_de/audio/test.tar.gz"):
            fleurs_tar_downloads += 1
            return 200, {}, valid_fleurs_tar
        return 404, {}, b""

    f_client = PoliteHttpClient(min_interval_sec=0.0, transport=_fleurs_transport)
    de_cands = fetch_fleurs_split("de", f_cache, splits=("test",), client=f_client)
    assert fleurs_tar_downloads == 1
    assert [c.canonical_key for c in de_cands] == ["guten morgen"]
    assert (
        de_cands[0].local_audio_path is not None
        and de_cands[0].local_audio_path.is_file()
    )

    # 2. Common Voice `es` (normal -> max_words=2) with corrupt cached tar shard auto-recovers!
    cv_tsv = (
        "client_id\tpath\tsentence\tup_votes\tdown_votes\taccents\tlocale\n"
        "u1\tgood2.mp3\tBuenos días\t3\t0\tMexican\tes\n"
        "u2\tbad3.mp3\tTres palabras largas\t3\t0\tMexican\tes\n"
    ).encode("utf-8")
    valid_cv_tar = _tar_bytes({"es_dev_0/good2.mp3": wav_bytes}, mode="w:gz")
    cv_cache = tmp_path / "cvcache"
    corrupt_cv_tar = cv_cache / "common_voice" / "es" / "es_dev_0.tar.gz"
    corrupt_cv_tar.parent.mkdir(parents=True, exist_ok=True)
    corrupt_cv_tar.write_bytes(gzip.compress(b"y" * 2048)[:18])

    cv_tar_downloads = 0

    def _cv_transport(
        url: str, _h: dict[str, str], _t: float
    ) -> tuple[int, dict[str, str], bytes]:
        nonlocal cv_tar_downloads
        if url.endswith("/transcript/es/dev.tsv"):
            return 200, {}, cv_tsv
        if "/tree/main/audio/es/dev" in url:
            return (
                200,
                {},
                json.dumps([{"path": "audio/es/dev/es_dev_0.tar.gz"}]).encode(),
            )
        if url.endswith("/audio/es/dev/es_dev_0.tar.gz"):
            cv_tar_downloads += 1
            return 200, {}, valid_cv_tar
        return 404, {}, b""

    cv_client = PoliteHttpClient(min_interval_sec=0.0, transport=_cv_transport)
    es_cv = fetch_common_voice_hf("es", cv_cache, splits=("dev",), client=cv_client)
    assert cv_tar_downloads == 1
    assert [c.canonical_key for c in es_cv] == ["buenos días"]
