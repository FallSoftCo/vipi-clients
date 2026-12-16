"""Comprehensive tests for all 65 Vipi languages, bulk/Commons fetchers, preselector, catalog parity & Bunny upload."""

from __future__ import annotations

import bz2
import io
import json
import tarfile
from pathlib import Path

import pytest

from ops.pronunciation_ingest.bunny_upload import BunnyVoicesConfig, upload_cdn_tree
from ops.pronunciation_ingest.catalog import (
    CatalogValidationError,
    merge_catalog,
    validate_catalog_manifest_parity,
)
from ops.pronunciation_ingest.cli import build_parser, run_build_pipeline
from ops.pronunciation_ingest.cli import main as cli_main
from ops.pronunciation_ingest.license_policy import LicenseId
from ops.pronunciation_ingest.models import AudioCandidate
from ops.pronunciation_ingest.normalizer import (
    ALL_SUPPORTED_LANGUAGES,
    BERGAMOT_ONLY_LANGUAGES,
    CORE_LANGUAGES,
    ISO_TO_VIPI_LANG,
    MLKIT_EXTRA_LANGUAGES,
    canonical_lang_code,
)
from ops.pronunciation_ingest.orchestrator import parse_language_selector
from ops.pronunciation_ingest.preselector import (
    load_candidates_jsonl,
    preselect_candidates,
    save_candidates_jsonl,
)
from ops.pronunciation_ingest.sources import (
    VIPI_TO_COMMONS_CATEGORIES,
    VIPI_TO_CV_LOCALE,
    VIPI_TO_FLEURS_LOCALE,
    VIPI_TO_KAIKKI_NAME,
    VIPI_TO_LL_ISO3,
    VIPI_TO_TATOEBA_ISO3,
    PoliteHttpClient,
    fetch_common_voice_hf,
    fetch_commons_category_audio,
    fetch_fleurs_split,
    fetch_lingualibre_category,
    fetch_shtooka_packs,
    fetch_tatoeba_audio,
)
from ops.pronunciation_ingest.tests.conftest import write_speech_like_wav
from ops.pronunciation_ingest.vpack_writer import sha256_file


def _tar_bytes(files: dict[str, bytes], mode: str = "w") -> bytes:
    buf = io.BytesIO()
    with tarfile.open(fileobj=buf, mode=mode) as tf:
        for name, data in files.items():
            info = tarfile.TarInfo(name=name)
            info.size = len(data)
            tf.addfile(info, io.BytesIO(data))
    return buf.getvalue()


def test_all_65_supported_languages_and_iso_mappings() -> None:
    assert len(CORE_LANGUAGES) == 11
    assert len(MLKIT_EXTRA_LANGUAGES) == 48
    assert len(BERGAMOT_ONLY_LANGUAGES) == 6
    assert len(ALL_SUPPORTED_LANGUAGES) == 65
    assert list(ALL_SUPPORTED_LANGUAGES) == sorted(set(ALL_SUPPORTED_LANGUAGES))
    assert parse_language_selector("all") == list(ALL_SUPPORTED_LANGUAGES)

    required_iso_pairs = {
        "afr": "af",
        "bel": "be",
        "bul": "bg",
        "ben": "bn",
        "cat": "ca",
        "ces": "cs",
        "cze": "cs",
        "cym": "cy",
        "wel": "cy",
        "dan": "da",
        "ell": "el",
        "gre": "el",
        "epo": "eo",
        "est": "et",
        "fas": "fa",
        "pes": "fa",
        "per": "fa",
        "fin": "fi",
        "gle": "ga",
        "glg": "gl",
        "guj": "gu",
        "heb": "he",
        "iw": "he",
        "hin": "hi",
        "hrv": "hr",
        "hat": "ht",
        "hun": "hu",
        "ind": "id",
        "isl": "is",
        "ice": "is",
        "kat": "ka",
        "geo": "ka",
        "kan": "kn",
        "lit": "lt",
        "lav": "lv",
        "lvs": "lv",
        "mkd": "mk",
        "mac": "mk",
        "mar": "mr",
        "msa": "ms",
        "zsm": "ms",
        "may": "ms",
        "mlt": "mt",
        "nld": "nl",
        "dut": "nl",
        "nob": "no",
        "nno": "no",
        "nor": "no",
        "nb": "no",
        "pol": "pl",
        "ron": "ro",
        "rum": "ro",
        "rus": "ru",
        "slk": "sk",
        "slo": "sk",
        "slv": "sl",
        "sqi": "sq",
        "alb": "sq",
        "als": "sq",
        "swe": "sv",
        "tam": "ta",
        "tel": "te",
        "tha": "th",
        "tgl": "tl",
        "fil": "tl",
        "tur": "tr",
        "ukr": "uk",
        "urd": "ur",
        "vie": "vi",
        "aze": "az",
        "azj": "az",
        "bos": "bs",
        "eus": "eu",
        "baq": "eu",
        "mal": "ml",
        "srp": "sr",
        "uig": "ug",
    }
    for raw_iso, expected in required_iso_pairs.items():
        assert ISO_TO_VIPI_LANG[raw_iso] == expected
        assert canonical_lang_code(raw_iso) == expected

    # Every one of the 65 languages is registered across source registries & has >= 1 live source.
    for lang in ALL_SUPPORTED_LANGUAGES:
        assert lang in ISO_TO_VIPI_LANG
        assert lang in VIPI_TO_LL_ISO3
        assert lang in VIPI_TO_COMMONS_CATEGORIES
        assert lang in VIPI_TO_TATOEBA_ISO3
        assert lang in VIPI_TO_KAIKKI_NAME
        has_bulk_or_ll = (
            lang in VIPI_TO_FLEURS_LOCALE
            or lang in VIPI_TO_CV_LOCALE
            or bool(VIPI_TO_LL_ISO3[lang])
        )
        assert has_bulk_or_ll, f"Language {lang} missing live source coverage"

    assert len(VIPI_TO_FLEURS_LOCALE) == 60
    assert len(VIPI_TO_CV_LOCALE) == 58
    assert VIPI_TO_CV_LOCALE["ug"] == "ug"
    assert VIPI_TO_FLEURS_LOCALE["bs"] == "bs_ba"
    assert VIPI_TO_FLEURS_LOCALE["el"] == "el_gr"
    assert VIPI_TO_FLEURS_LOCALE["tl"] == "fil_ph"


def test_metadata_first_frequency_preselector_and_jsonl_cache(tmp_path: Path) -> None:
    freq_file = tmp_path / "es_50k.txt"
    freq_file.write_text(
        "hola 900000\ngracias 700000\nagua 500000\ncasa 400000\nraro 10\noscuro 5\n",
        encoding="utf-8",
    )

    verified: list[tuple[AudioCandidate, LicenseId]] = []
    # Prolific anchor speaker covers top words in es-MX; secondary speaker covers es-ES.
    for word in ["hola", "gracias", "agua", "casa", "raro", "oscuro"]:
        verified.append(
            (
                AudioCandidate(
                    lang="es",
                    display_text=word,
                    canonical_key=word,
                    speaker_name="Marreromarco",
                    source_id="lingualibre",
                    raw_license="CC BY-SA 4.0",
                    source_url=f"https://commons.wikimedia.org/wiki/File:LL-{word}.wav",
                    slug=f"LL-anchor-{word}.wav",
                    audio_url=f"https://upload.wikimedia.org/{word}.wav",
                    region_tag="es-MX",
                ),
                LicenseId.CC_BY_SA_4_0,
            )
        )
        verified.append(
            (
                AudioCandidate(
                    lang="es",
                    display_text=word,
                    canonical_key=word,
                    speaker_name="LuciaES",
                    source_id="wiktionary_commons",
                    raw_license="CC BY 4.0",
                    source_url=f"https://commons.wikimedia.org/wiki/File:Es-{word}.ogg",
                    slug=f"Es-spain-{word}.ogg",
                    audio_url=f"https://upload.wikimedia.org/Es-{word}.ogg",
                    region_tag="es-ES",
                    is_studio=True,
                ),
                LicenseId.CC_BY_4_0,
            )
        )

    res = preselect_candidates(
        "es",
        verified,
        frequency_files=[freq_file],
        max_core_terms=2,
        max_stage2_terms=2,
        clips_per_core_term=2,
        clips_per_stage2_term=1,
        core_headroom_ratio=1.0,
        stage2_headroom_ratio=1.0,
    )
    assert res.unique_terms_input == 6
    assert res.selected_core_pool_terms == 2
    assert res.selected_stage2_pool_terms == 2
    selected_keys = [c.canonical_key for c in res.selected_candidates]
    # Top 2 core terms get 2 clips (distinct regions es-MX + es-ES), next 2 stage2 get 1 clip!
    assert selected_keys[:4] == ["hola", "hola", "gracias", "gracias"]
    assert selected_keys[4:] == ["agua", "casa"]
    assert "raro" not in selected_keys and "oscuro" not in selected_keys

    # JSONL metadata cache round-trip preserves all fields cleanly.
    cache_jsonl = tmp_path / "es_meta.jsonl"
    save_candidates_jsonl(cache_jsonl, res.selected_candidates)
    reloaded = load_candidates_jsonl(cache_jsonl, lang_filter="es")
    assert [c.slug for c in reloaded] == [c.slug for c in res.selected_candidates]
    assert [c.raw_license for c in reloaded] == [
        c.raw_license for c in res.selected_candidates
    ]


def test_shtooka_fetcher_license_gate_path_traversal_and_commons_fallback(
    tmp_path: Path,
) -> None:
    good_tar = _tar_bytes(
        {
            "spa-balmaseda-words/index.tags.txt": (
                b"[GLOBAL]\nSWAC_LANG=spa\nSWAC_SPEAK_NAME=Balmaseda\n"
                b"SWAC_COLL_LICENSE=Creative Commons Attribution 2.0 France\n"
                b"[spa-01.flac]\nSWAC_TEXT=hola\n"
            ),
            "spa-balmaseda-words/spa-01.flac": b"fLaC_DATA",
            "../../evil_escape.txt": b"pwned",
        }
    )
    bad_nc_tar = _tar_bytes(
        {
            "ita-balmaseda-words/index.tags.txt": (
                b"[GLOBAL]\nSWAC_LANG=ita\nSWAC_SPEAK_NAME=BadPack\n"
                b"SWAC_COLL_LICENSE=CC BY-NC 3.0\n"
                b"[ita-01.flac]\nSWAC_TEXT=ciao\n"
            ),
            "ita-balmaseda-words/ita-01.flac": b"fLaC_DATA",
        }
    )

    def _transport(
        url: str, _headers: dict[str, str], _timeout: float
    ) -> tuple[int, dict[str, str], bytes]:
        if "spa-balmaseda-words_flac.tar" in url:
            return 200, {}, good_tar
        if "ita-balmaseda-words_flac.tar" in url:
            return 200, {}, bad_nc_tar
        if "commons.wikimedia.org" in url:
            payload = {
                "query": {
                    "pages": {
                        "1": {
                            "title": "File:De-hallo.ogg",
                            "imageinfo": [
                                {
                                    "url": "https://upload.wikimedia.org/De-hallo.ogg",
                                    "user": "ShtookaUser",
                                    "extmetadata": {
                                        "LicenseShortName": {"value": "CC BY 2.0 FR"},
                                        "Artist": {"value": "Shtooka"},
                                    },
                                }
                            ],
                        }
                    }
                }
            }
            return 200, {}, json.dumps(payload).encode("utf-8")
        return 404, {}, b"not found"

    client = PoliteHttpClient(min_interval_sec=0.0, transport=_transport)

    # 1. Valid CC-BY-2.0-FR tar extracted cleanly & path traversal blocked.
    es_cands = fetch_shtooka_packs(
        "es",
        tmp_path / "cache",
        http_client=client,
        mirror_base_urls=("https://mirror.example/",),
        allow_commons_fallback=False,
    )
    assert len(es_cands) == 1
    assert es_cands[0].canonical_key == "hola"
    assert (
        es_cands[0].local_audio_path is not None
        and es_cands[0].local_audio_path.exists()
    )
    assert not (tmp_path / "evil_escape.txt").exists()

    # 2. Disallowed CC-BY-NC inside index.tags.txt MUST be rejected (0 candidates)!
    it_cands = fetch_shtooka_packs(
        "it",
        tmp_path / "cache",
        http_client=client,
        mirror_base_urls=("https://mirror.example/",),
        allow_commons_fallback=False,
    )
    assert it_cands == []

    # 3. Unreachable mirror falls back cleanly to Wikimedia Commons Shtooka category.
    de_cands = fetch_shtooka_packs(
        "de",
        tmp_path / "cache",
        http_client=client,
        mirror_base_urls=("https://dead-mirror.example/",),
        allow_commons_fallback=True,
    )
    assert len(de_cands) == 1
    assert de_cands[0].canonical_key == "hallo"


def test_fleurs_common_voice_and_tatoeba_bulk_fetchers(tmp_path: Path) -> None:
    wav_path = write_speech_like_wav(
        tmp_path / "sample.wav", f0_hz=150.0, speech_ms=500
    )
    wav_bytes = wav_path.read_bytes()

    # 1. FLEURS: Bosnian `bs_ba` (sparse -> allows up to 8 words / 6s); skips tar when 0 rows match!
    fleurs_dev_tsv = (
        "1\ttoo_long.wav\tone two three four five six seven eight nine ten\t...\t...\t160000\tMALE\n"
    ).encode("utf-8")
    fleurs_test_tsv = (
        "2\tgood_bs.wav\tDobar dan prijatelju\tdobar dan prijatelju\td\t32000\tFEMALE\n"
    ).encode("utf-8")
    fleurs_test_tar = _tar_bytes({"test/good_bs.wav": wav_bytes}, mode="w:gz")
    requested_urls: list[str] = []

    def _fleurs_transport(
        url: str, _h: dict[str, str], _t: float
    ) -> tuple[int, dict[str, str], bytes]:
        requested_urls.append(url)
        if url.endswith("/bs_ba/dev.tsv"):
            return 200, {}, fleurs_dev_tsv
        if url.endswith("/bs_ba/test.tsv"):
            return 200, {}, fleurs_test_tsv
        if url.endswith("/bs_ba/audio/test.tar.gz"):
            return 200, {}, fleurs_test_tar
        return 404, {}, b""

    f_client = PoliteHttpClient(min_interval_sec=0.0, transport=_fleurs_transport)
    bs_cands = fetch_fleurs_split("bs", tmp_path / "fcache", client=f_client)
    assert len(bs_cands) == 1
    assert bs_cands[0].lang == "bs"
    assert bs_cands[0].canonical_key == "dobar dan prijatelju"
    assert (
        bs_cands[0].local_audio_path is not None
        and bs_cands[0].local_audio_path.exists()
    )
    # dev.tsv had 0 qualifying rows -> dev.tar.gz was NEVER requested!
    assert not any("dev.tar.gz" in u for u in requested_urls)

    # 2. Common Voice 22.0: Uyghur `ug` (`CC0-1.0`)!
    cv_dev_tsv = (
        "client_id\tpath\tsentence\tup_votes\tdown_votes\taccents\tlocale\n"
        "u1\tug_good.mp3\tياخشىمۇسىز\t2\t0\t\tug\n"
    ).encode("utf-8")
    cv_dur_tsv = b"clip\tduration[ms]\nug_good.mp3\t1200\n"
    cv_tar = _tar_bytes({"ug_dev_0/ug_good.mp3": wav_bytes}, mode="w")

    def _cv_transport(
        url: str, _h: dict[str, str], _t: float
    ) -> tuple[int, dict[str, str], bytes]:
        if url.endswith("/transcript/ug/clip_durations.tsv"):
            return 200, {}, cv_dur_tsv
        if url.endswith("/transcript/ug/dev.tsv"):
            return 200, {}, cv_dev_tsv
        if "/tree/main/audio/ug/dev" in url:
            return 200, {}, json.dumps([{"path": "audio/ug/dev/ug_dev_0.tar"}]).encode()
        if url.endswith("/audio/ug/dev/ug_dev_0.tar"):
            return 200, {}, cv_tar
        return 404, {}, b""

    cv_client = PoliteHttpClient(min_interval_sec=0.0, transport=_cv_transport)
    ug_cands = fetch_common_voice_hf(
        "ug", tmp_path / "cvcache", splits=("dev",), client=cv_client
    )
    assert len(ug_cands) == 1
    assert ug_cands[0].lang == "ug"
    assert ug_cands[0].raw_license == "CC0-1.0"
    assert (
        ug_cands[0].local_audio_path is not None
        and ug_cands[0].local_audio_path.exists()
    )

    # 3. Tatoeba bulk export: drops NC/blank and uses live download URL!
    tat_audio_tar = _tar_bytes(
        {
            "sentences_with_audio.csv": (
                "10\t9001\tuser_ok\tCC BY 4.0\thttps://tatoeba.org/en/user/profile/user_ok\n"
                "11\t9002\tuser_nc\tCC BY-NC 4.0\thttps://tatoeba.org/en/user/profile/user_nc\n"
            ).encode("utf-8")
        },
        mode="w:bz2",
    )
    tat_sent_bz2 = bz2.compress(b"10\tepo\tSaluton mondo\n11\tepo\tMalpermesita\n")

    def _tat_transport(
        url: str, _h: dict[str, str], _t: float
    ) -> tuple[int, dict[str, str], bytes]:
        if url.endswith("sentences_with_audio.tar.bz2"):
            return 200, {}, tat_audio_tar
        if url.endswith("epo_sentences.tsv.bz2"):
            return 200, {}, tat_sent_bz2
        return 404, {}, b""

    t_client = PoliteHttpClient(min_interval_sec=0.0, transport=_tat_transport)
    eo_cands = fetch_tatoeba_audio("eo", tmp_path / "tcache", client=t_client)
    assert len(eo_cands) == 1
    assert eo_cands[0].canonical_key == "saluton mondo"
    assert eo_cands[0].audio_url == "https://tatoeba.org/audio/download/9001"


def test_greek_mis_lingualibre_and_commons_category_lang_filtering() -> None:
    ll_payload = {
        "query": {
            "pages": {
                "1": {
                    "title": "File:LL-Q9129 (mis)-NasimiAlRum-άβολος.wav",
                    "imageinfo": [
                        {
                            "url": "https://upload.wikimedia.org/el_avolos.wav",
                            "user": "NasimiAlRum",
                            "extmetadata": {
                                "LicenseShortName": {"value": "CC BY-SA 4.0"}
                            },
                        }
                    ],
                }
            }
        }
    }
    cat_payload = {
        "query": {
            "pages": {
                "1": {
                    "title": "File:Ta-வணக்கம்.ogg",
                    "imageinfo": [
                        {
                            "url": "https://upload.wikimedia.org/ta.ogg",
                            "user": "Spell4Wiki",
                            "extmetadata": {
                                "LicenseShortName": {"value": "CC BY-SA 4.0"}
                            },
                        }
                    ],
                },
                "2": {
                    # Misfiled Igbo clip inside Tamil category MUST be rejected by lang_filter="ta"!
                    "title": "File:Ig-Am.oga",
                    "imageinfo": [
                        {
                            "url": "https://upload.wikimedia.org/ig.oga",
                            "user": "Spell4Wiki",
                            "extmetadata": {
                                "LicenseShortName": {"value": "CC BY-SA 4.0"}
                            },
                        }
                    ],
                },
            }
        }
    }

    def _transport(
        url: str, _h: dict[str, str], _t: float
    ) -> tuple[int, dict[str, str], bytes]:
        if "Q9129" in url:
            return 200, {}, json.dumps(ll_payload).encode()
        if "spell4wiki" in url:
            return 200, {}, json.dumps(cat_payload).encode()
        return 200, {}, json.dumps({"query": {"pages": {}}}).encode()

    client = PoliteHttpClient(min_interval_sec=0.0, transport=_transport)
    el_cands = fetch_lingualibre_category("el", limit=10, client=client)
    assert len(el_cands) == 1
    assert el_cands[0].lang == "el"
    assert el_cands[0].canonical_key == "άβολος"

    ta_cands = fetch_commons_category_audio(
        "Category:Files uploaded by spell4wiki in ta",
        lang_filter="ta",
        limit=10,
        client=client,
    )
    assert len(ta_cands) == 1
    assert ta_cands[0].lang == "ta"
    assert ta_cands[0].canonical_key == "வணக்கம்"


def test_merge_catalog_android_ios_parity_and_bunny_atomic_upload(
    tmp_path: Path,
) -> None:
    def _build_shard(shard_dir: Path, lang: str, words: list[str]) -> None:
        cands: list[AudioCandidate] = []
        for idx, word in enumerate(words):
            wav = write_speech_like_wav(
                tmp_path / "wavs" / f"{lang}_{idx}.wav",
                f0_hz=135.0 + idx * 10,
                speech_ms=520,
            )
            cands.append(
                AudioCandidate(
                    lang=lang,
                    display_text=word,
                    canonical_key=word,
                    speaker_name=f"Speaker_{lang}",
                    source_id="lingualibre",
                    raw_license="CC BY-SA 4.0",
                    source_url=f"https://commons.wikimedia.org/wiki/File:{lang}_{idx}.wav",
                    base_url="https://commons.wikimedia.org/wiki/File:",
                    slug=f"{lang}_{idx}.wav",
                    local_audio_path=wav,
                    region_tag=lang,
                )
            )
        run_build_pipeline(
            lang=lang,
            candidates=cands,
            output_dir=shard_dir,
            max_core_terms=2,  # Leaves 1 long-tail term on 3-word langs; 0 on 2-word sparse lang!
            workers=1,
        )

    shard_local = tmp_path / "shard_local"
    shard_bld = tmp_path / "shard_bld"
    _build_shard(shard_local, "es", ["hola", "gracias", "mañana"])
    # Sparse language with 0 long-tail terms MUST still emit valid non-optional bloom for iOS!
    _build_shard(shard_local, "el", ["γεια", "ευχαριστώ"])
    _build_shard(shard_bld, "sw", ["habari", "asante", "kitabu"])

    unified = tmp_path / "unified_cdn"
    rc = cli_main(
        [
            "merge-catalog",
            "--input-dir",
            str(shard_local),
            "--input-dir",
            str(shard_bld),
            "--output-dir",
            str(unified),
        ]
    )
    assert rc == 0
    assert cli_main(["verify", str(unified)]) == 0

    cat_path = unified / "v1" / "catalog-v1.json"
    manifest = json.loads(cat_path.read_text(encoding="utf-8"))
    assert manifest["schema_version"] == 1
    assert manifest["cdn_base_url"] == "https://voices.mambovipi.app"
    assert [e["lang"] for e in manifest["languages"]] == ["el", "es", "sw"]
    assert (unified / "v1" / "THIRD_PARTY_AUDIO_NOTICES.json").is_file()

    # Every language (including sparse `el` with 0 long-tail terms!) passes strict Android+iOS parity!
    parity = validate_catalog_manifest_parity(
        manifest, cdn_root=unified, verify_buckets=True
    )
    assert parity["languages_count"] == 3

    # Adversarial parity rejections matching PronunciationCdnClient.kt & PronunciationCdnClient.swift:
    bad_no_bloom = json.loads(json.dumps(manifest))
    del bad_no_bloom["languages"][0]["bloom"]
    with pytest.raises(CatalogValidationError, match="non-optional bloom"):
        validate_catalog_manifest_parity(bad_no_bloom)

    bad_buckets = json.loads(json.dumps(manifest))
    bad_buckets["languages"][0]["buckets"]["num_buckets"] = 100  # Not power of 2!
    with pytest.raises(CatalogValidationError, match="power-of-2"):
        validate_catalog_manifest_parity(bad_buckets)

    bad_path = json.loads(json.dumps(manifest))
    bad_path["languages"][0]["core_pack"]["path"] = "../escape.vpack"
    with pytest.raises(CatalogValidationError, match="Unsafe CDN relative path"):
        validate_catalog_manifest_parity(bad_path)

    # Bunny Storage uploader: atomic order (catalog-v1.json LAST!), checksum skip, and Pull Zone purge!
    env_file = tmp_path / "bunny-voices.env"
    env_file.write_text(
        "BUNNY_VOICES_STORAGE_ZONE=vipi-voices\n"
        "BUNNY_VOICES_STORAGE_PASSWORD=test-storage-secret\n"
        "BUNNY_VOICES_API_KEY=test-account-secret\n"
        "BUNNY_VOICES_CDN_BASE_URL=https://voices.mambovipi.app\n",
        encoding="utf-8",
    )
    cfg = BunnyVoicesConfig.from_env_file(env_file)

    # Verify content-hashed immutable paths for core_pack & bloom + compatible buckets!
    by_lang_manifest = {e["lang"]: e for e in manifest["languages"]}
    el_bloom_rel = by_lang_manifest["el"]["bloom"]["path"]
    es_core_rel = by_lang_manifest["es"]["core_pack"]["path"]
    sw_core_rel = by_lang_manifest["sw"]["core_pack"]["path"]
    assert (
        el_bloom_rel
        == f"v1/el/bloom-v1-{by_lang_manifest['el']['bloom']['sha256'][:8]}.bin"
    )
    assert (
        es_core_rel
        == f"v1/es/es-core-v1-{by_lang_manifest['es']['core_pack']['sha256'][:8]}.vpack"
    )
    assert (
        sw_core_rel
        == f"v1/sw/sw-core-v1-{by_lang_manifest['sw']['core_pack']['sha256'][:8]}.vpack"
    )
    assert (
        by_lang_manifest["es"]["buckets"]["url_template"]
        == "v1/es/b/{bucket_hex}.vpack"
    )

    # Pretend `el` bloom is already uploaded remotely with matching SHA-256.
    el_bloom = unified / el_bloom_rel
    el_bloom_sha = sha256_file(el_bloom).upper()
    el_bloom_len = el_bloom.stat().st_size
    el_notices = unified / "v1" / "el" / "THIRD_PARTY_AUDIO_NOTICES.json"
    el_notices_sha = sha256_file(el_notices).upper()
    el_notices_len = el_notices.stat().st_size

    put_order: list[str] = []
    put_cache_controls: dict[str, str] = {}
    purged: list[str] = []
    skip_notices = {"enabled": False}

    def _bunny_transport(
        method: str,
        url: str,
        headers: dict[str, str],
        _body: bytes | None,
        _timeout: float,
    ) -> tuple[int, bytes]:
        if method == "GET" and url.endswith("/v1/el/"):
            entries = [
                {
                    "ObjectName": el_bloom.name,
                    "Length": el_bloom_len,
                    "Checksum": el_bloom_sha,
                    "IsDirectory": False,
                }
            ]
            if skip_notices["enabled"]:
                entries.append(
                    {
                        "ObjectName": "THIRD_PARTY_AUDIO_NOTICES.json",
                        "Length": el_notices_len,
                        "Checksum": el_notices_sha,
                        "IsDirectory": False,
                    }
                )
            return 200, json.dumps(entries).encode()
        if method == "GET":
            return 200, b"[]"
        if method == "PUT":
            assert headers["AccessKey"] == "test-storage-secret"
            assert len(headers["Checksum"]) == 64
            put_order.append(url)
            put_cache_controls[url] = headers["Cache-Control"]
            return 201, b"{}"
        if method == "POST" and "api.bunny.net/purge" in url:
            assert headers["AccessKey"] == "test-account-secret"
            purged.append(url)
            return 200, b"{}"
        return 404, b""

    # >10 changed assets with BUNNY_VOICES_PULL_ZONE_ID unset MUST fail fast before any PUT!
    with pytest.raises(ValueError, match="BUNNY_VOICES_PULL_ZONE_ID"):
        upload_cdn_tree(unified, cfg, dry_run=False, transport=_bunny_transport)
    assert put_order == []

    # With <=10 changed assets (2 files already synced), per-URL purge succeeds cleanly!
    skip_notices["enabled"] = True
    dry = upload_cdn_tree(unified, cfg, dry_run=True, transport=_bunny_transport)
    assert dry["dry_run"] is True
    assert dry["skipped_unchanged"] == 2
    assert put_order == []

    report = upload_cdn_tree(
        unified, cfg, concurrency=4, dry_run=False, transport=_bunny_transport
    )
    assert report["skipped_unchanged"] == 2
    assert report["catalog_uploaded_last"] is True
    assert report["pullzone_purged"] is False
    assert not any(u.endswith(f"/{el_bloom_rel}") for u in put_order)
    # CRITICAL INVARIANT: catalog-v1.json MUST be the very last PUT and NEVER immutable!
    assert put_order[-1].endswith("/v1/catalog-v1.json")
    assert put_cache_controls[put_order[-1]] == "public, max-age=300"
    for put_url, cc in put_cache_controls.items():
        if put_url.endswith(f"/{es_core_rel}") or put_url.endswith(f"/{sw_core_rel}"):
            assert cc == "public, max-age=31536000, immutable"
        elif "/b/" in put_url or put_url.endswith("THIRD_PARTY_AUDIO_NOTICES.json"):
            assert cc == "public, max-age=3600"
    assert any("catalog-v1.json" in u for u in purged)
    # Overwritten/uploaded vpack assets MUST also be purged per-URL when <=10 assets change!
    assert any(Path(es_core_rel).name in u for u in purged)
    assert any(Path(sw_core_rel).name in u for u in purged)
    assert not any(el_bloom.name in u for u in purged)

    # Pull Zone edge-cache purge behavior when BUNNY_VOICES_PULL_ZONE_ID is configured!
    env_pz = tmp_path / "bunny-voices-pz.env"
    env_pz.write_text(
        "BUNNY_VOICES_STORAGE_ZONE=vipi-voices\n"
        "BUNNY_VOICES_STORAGE_PASSWORD=test-storage-secret\n"
        "BUNNY_VOICES_ACCOUNT_API_KEY=test-account-secret\n"
        "BUNNY_VOICES_PULL_ZONE_ID=7204955\n"
        "BUNNY_VOICES_CDN_BASE_URL=https://voices.mambovipi.app\n",
        encoding="utf-8",
    )
    cfg_pz = BunnyVoicesConfig.from_env_file(env_pz)
    assert cfg_pz.pull_zone_id == "7204955"

    # Build remote index containing every file in `unified/v1` so we can simulate:
    # (a) >10 changed assets -> single POST /pullzone/7204955/purgeCache
    # (b) 1 overwritten asset (`es-core-v1.vpack`) -> targeted per-URL purge (no full zone nuke)
    # (c) 0 changed assets -> no full zone purge
    # (d) --no-purge-pullzone -> per-URL purge even when >10 assets change
    all_v1_files = [
        p
        for p in sorted((unified / "v1").rglob("*"))
        if p.is_file() and not p.name.startswith(".")
    ]
    assert len(all_v1_files) >= 12  # >= 11 assets + catalog-v1.json

    def _make_pz_transport(
        *, stale_rels: set[str] | None = None, all_stale: bool = False
    ) -> tuple[list[str], list[str], object]:
        url_purges: list[str] = []
        pz_purges: list[str] = []
        stale = stale_rels or set()

        def _tx(
            method: str,
            url: str,
            headers: dict[str, str],
            _body: bytes | None,
            _timeout: float,
        ) -> tuple[int, bytes]:
            if method == "GET":
                if all_stale:
                    return 200, b"[]"
                marker = f"/{cfg_pz.storage_zone}/"
                rel_dir = url.split(marker, 1)[1].strip("/")
                entries = []
                for fpath in all_v1_files:
                    rel = fpath.relative_to(unified).as_posix()
                    if str(Path(rel).parent.as_posix()) == rel_dir:
                        sha = "0" * 64 if rel in stale else sha256_file(fpath).upper()
                        entries.append(
                            {
                                "ObjectName": fpath.name,
                                "Length": fpath.stat().st_size,
                                "Checksum": sha,
                                "IsDirectory": False,
                            }
                        )
                return 200, json.dumps(entries).encode()
            if method == "PUT":
                return 201, b"{}"
            if method == "POST" and "/pullzone/7204955/purgeCache" in url:
                assert headers["AccessKey"] == "test-account-secret"
                pz_purges.append(url)
                return 204, b""
            if method == "POST" and "api.bunny.net/purge?" in url:
                assert headers["AccessKey"] == "test-account-secret"
                url_purges.append(url)
                return 200, b"{}"
            return 404, b""

        return url_purges, pz_purges, _tx

    # (a) >10 changed assets with pull_zone_id + default purge_pullzone=True -> single zone purge!
    u_a, pz_a, tx_a = _make_pz_transport(all_stale=True)
    dry_a = upload_cdn_tree(unified, cfg_pz, dry_run=True, transport=tx_a)
    assert dry_a["pullzone_will_purge"] is True
    assert dry_a["purge_urls"] == []
    rep_a = upload_cdn_tree(unified, cfg_pz, concurrency=4, transport=tx_a)
    assert rep_a["uploaded_assets"] > 10
    assert rep_a["pullzone_purged"] is True
    assert rep_a["purged_urls"] == []
    assert pz_a == ["https://api.bunny.net/pullzone/7204955/purgeCache"]
    assert u_a == []

    # (b) Overwriting 1 existing `.vpack` -> targeted per-URL purge for that `.vpack` + catalog!
    u_b, pz_b, tx_b = _make_pz_transport(stale_rels={es_core_rel})
    rep_b = upload_cdn_tree(unified, cfg_pz, concurrency=2, transport=tx_b)
    assert rep_b["uploaded_assets"] == 1
    assert rep_b["pullzone_purged"] is False
    assert pz_b == []
    assert len(u_b) == 2
    assert any(Path(es_core_rel).name in u for u in u_b)
    assert any("catalog-v1.json" in u for u in u_b)

    # (c) 0 changed assets -> NEVER nukes the full Pull Zone cache!
    u_c, pz_c, tx_c = _make_pz_transport(stale_rels=set())
    rep_c = upload_cdn_tree(unified, cfg_pz, concurrency=2, transport=tx_c)
    assert rep_c["uploaded_assets"] == 0
    assert rep_c["pullzone_purged"] is False
    assert pz_c == []
    assert len(u_c) == 1 and "catalog-v1.json" in u_c[0]

    # (d) purge_pullzone=False (--no-purge-pullzone) falls back to per-URL purges even for >10 files!
    u_d, pz_d, tx_d = _make_pz_transport(all_stale=True)
    rep_d = upload_cdn_tree(
        unified, cfg_pz, concurrency=4, purge_pullzone=False, transport=tx_d
    )
    assert rep_d["pullzone_purged"] is False
    assert pz_d == []
    assert len(u_d) == int(rep_d["uploaded_assets"]) + 1
    assert any(Path(es_core_rel).name in u for u in u_d)

    # (e) purge_catalog=False (--no-purge) sends ZERO purge calls!
    u_e, pz_e, tx_e = _make_pz_transport(all_stale=True)
    rep_e = upload_cdn_tree(
        unified, cfg_pz, concurrency=4, purge_catalog=False, transport=tx_e
    )
    assert rep_e["pullzone_purged"] is False
    assert rep_e["purged_urls"] == []
    assert pz_e == [] and u_e == []

    # Verify CLI parser defaults `--purge-pullzone` to True and supports `--no-purge-pullzone`.
    parser = build_parser()
    assert (
        parser.parse_args(["upload-bunny", "--cdn-root", str(unified)]).purge_pullzone
        is True
    )
    assert (
        parser.parse_args(
            ["upload-bunny", "--cdn-root", str(unified), "--no-purge-pullzone"]
        ).purge_pullzone
        is False
    )

    # Also verify `merge_catalog` directly raises when source dirs have no packs.
    with pytest.raises(CatalogValidationError, match="No built"):
        merge_catalog([tmp_path / "empty_dir"], tmp_path / "out_empty")
