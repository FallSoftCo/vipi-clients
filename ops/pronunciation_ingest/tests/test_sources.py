"""Comprehensive hermetic tests for all 6 open pronunciation source connectors."""

from __future__ import annotations

import json
from pathlib import Path

from ops.pronunciation_ingest.license_policy import LicenseId, LicenseVerifier
from ops.pronunciation_ingest.sources import (
    CommonsFileMeta,
    PoliteHttpClient,
    build_lingualibre_sparql_query,
    fetch_commons_prefix_audio,
    fetch_lingualibre_category,
    fetch_lingualibre_sparql,
    load_common_voice_tsv,
    load_fleurs_tsv,
    load_kaikki_jsonl,
    load_lingualibre_jsonl,
    load_shtooka_pack,
    load_tatoeba_audio,
    parse_commons_audio_filename,
    parse_lingualibre_filename,
)


def _mock_client(
    responses: list[tuple[int, dict[str, str], bytes]],
) -> tuple[PoliteHttpClient, list[tuple[str, dict[str, str]]]]:
    calls: list[tuple[str, dict[str, str]]] = []
    idx = 0

    def _transport(
        url: str, headers: dict[str, str], _timeout: float
    ) -> tuple[int, dict[str, str], bytes]:
        nonlocal idx
        calls.append((url, headers))
        resp = responses[min(idx, len(responses) - 1)]
        idx += 1
        return resp

    return PoliteHttpClient(min_interval_sec=0.0, transport=_transport), calls


def test_lingualibre_filename_api_sparql_and_jsonl(tmp_path: Path) -> None:
    # 1. Filename parser including Arabic tashkeel preservation.
    assert parse_lingualibre_filename(
        "File:LL-Q1321 (spa)-Marreromarco-cafetería.wav"
    ) == (
        "spa",
        "Marreromarco",
        "cafetería",
    )
    assert parse_lingualibre_filename("File:LL-Q13955 (ara)-Zinou2go-نَعَم.wav") == (
        "ara",
        "Zinou2go",
        "نَعَم",
    )

    # 2. Commons API mock response (verifies polite User-Agent + extmetadata license).
    api_payload = {
        "query": {
            "pages": {
                "101": {
                    "title": "File:LL-Q13955 (ara)-Zinou2go-نَعَم.wav",
                    "imageinfo": [
                        {
                            "url": "https://upload.wikimedia.org/wikipedia/commons/a/aa/LL-Q13955_%28ara%29-Zinou2go-%D9%86%D9%8E%D8%B9%D9%8E%D9%85.wav",
                            "descriptionurl": "https://commons.wikimedia.org/wiki/File:LL-Q13955_(ara)-Zinou2go-نَعَم.wav",
                            "user": "Zinou2go",
                            "extmetadata": {
                                "LicenseShortName": {"value": "CC BY-SA 4.0"},
                                "Artist": {"value": "<a href='x'>Zinou2go</a>"},
                                "Categories": {
                                    "value": "Lingua Libre pronunciation-ara"
                                },
                            },
                        }
                    ],
                },
                "102": {
                    "title": "File:LL-Q13955 (ara)-BadUser-ممنوع.wav",
                    "imageinfo": [
                        {
                            "url": "https://upload.wikimedia.org/bad.wav",
                            "user": "BadUser",
                            "extmetadata": {
                                "LicenseShortName": {"value": "CC BY-NC 4.0"},
                            },
                        }
                    ],
                },
            }
        }
    }
    client, calls = _mock_client([(200, {}, json.dumps(api_payload).encode("utf-8"))])
    cands = fetch_lingualibre_category(
        "ar", limit=10, iso3_override="ara", client=client
    )
    assert len(cands) == 2
    assert "VipiPronunciationIngest/" in calls[0][1]["User-Agent"]

    verifier = LicenseVerifier()
    accepted = verifier.filter_candidates(cands)
    assert len(accepted) == 1
    cand, lic_id = accepted[0]
    assert cand.display_text == "نَعَم"  # Tashkeel preserved for UI!
    assert cand.canonical_key == "نعم"  # Stripped canonical key for chat matching!
    assert cand.speaker_name == "Zinou2go"
    assert lic_id == LicenseId.CC_BY_SA_4_0
    assert verifier.rejected_count == 1  # NC file hard-rejected!

    # 3. SPARQL query builder & parser.
    sparql_q = build_lingualibre_sparql_query("spa", limit=25)
    assert 'prop:P13 "spa"' in sparql_q and "LIMIT 25" in sparql_q
    sparql_resp = {
        "results": {
            "bindings": [
                {
                    "transcription": {"value": "hola"},
                    "audio": {"value": "LL-Q1321 (spa)-Marreromarco-hola.wav"},
                    "speakerLabel": {"value": "Marreromarco"},
                    "regionLabel": {"value": "Mexico"},
                }
            ]
        }
    }
    s_client, _ = _mock_client([(200, {}, json.dumps(sparql_resp).encode("utf-8"))])
    s_cands = fetch_lingualibre_sparql(
        "es", limit=5, enrich_commons=False, client=s_client
    )
    assert len(s_cands) == 1
    assert s_cands[0].region_tag == "es-MX"
    # Never fabricate CC-BY-SA-4.0 when SPARQL omits license!
    assert s_cands[0].raw_license == ""

    # 4. Offline JSONL ingestor.
    jsonl_path = tmp_path / "ll.jsonl"
    jsonl_path.write_text(
        json.dumps(
            {
                "filename": "File:LL-Q1321 (spa)-Marreromarco-mañana.wav",
                "license": "CC BY-SA 4.0",
                "region": "es-MX",
            }
        )
        + "\n",
        encoding="utf-8",
    )
    loaded = load_lingualibre_jsonl(jsonl_path, lang_filter="es")
    assert len(loaded) == 1
    assert loaded[0].canonical_key == "mañana"
    assert loaded[0].speaker_name == "Marreromarco"


def test_lingualibre_sparql_hard_rejects_missing_commons_extmetadata() -> None:
    """[P2-3A] SPARQL rows without verified Commons extmetadata are NEVER defaulted to CC-BY-SA-4.0."""
    sparql_resp = {
        "results": {
            "bindings": [
                {
                    "transcription": {"value": "hola"},
                    "audio": {"value": "LL-Q1321 (spa)-Marreromarco-hola.wav"},
                    "speakerLabel": {"value": "Marreromarco"},
                    "regionLabel": {"value": "Mexico"},
                },
                {
                    "transcription": {"value": "prohibido"},
                    "audio": {"value": "LL-Q1321 (spa)-NcUser-prohibido.wav"},
                    "speakerLabel": {"value": "NcUser"},
                    "regionLabel": {"value": "Spain"},
                },
                {
                    "transcription": {"value": "sinmeta"},
                    "audio": {"value": "LL-Q1321 (spa)-NoMetaUser-sinmeta.wav"},
                    "speakerLabel": {"value": "NoMetaUser"},
                    "regionLabel": {"value": "Spain"},
                },
                {
                    "transcription": {"value": "eliminado"},
                    "audio": {"value": "LL-Q1321 (spa)-DeletedUser-eliminado.wav"},
                    "speakerLabel": {"value": "DeletedUser"},
                    "regionLabel": {"value": "Mexico"},
                },
            ]
        }
    }
    commons_resp = {
        "query": {
            "normalized": [
                {
                    "from": "File:LL-Q1321_(spa)-Marreromarco-hola.wav",
                    "to": "File:LL-Q1321 (spa)-Marreromarco-hola.wav",
                },
                {
                    "from": "File:LL-Q1321_(spa)-NcUser-prohibido.wav",
                    "to": "File:LL-Q1321 (spa)-NcUser-prohibido.wav",
                },
                {
                    "from": "File:LL-Q1321_(spa)-NoMetaUser-sinmeta.wav",
                    "to": "File:LL-Q1321 (spa)-NoMetaUser-sinmeta.wav",
                },
                {
                    "from": "File:LL-Q1321_(spa)-DeletedUser-eliminado.wav",
                    "to": "File:LL-Q1321 (spa)-DeletedUser-eliminado.wav",
                },
            ],
            "pages": {
                "1": {
                    "title": "File:LL-Q1321 (spa)-Marreromarco-hola.wav",
                    "imageinfo": [
                        {
                            "url": "https://upload.wikimedia.org/hola.wav",
                            "descriptionurl": "https://commons.wikimedia.org/wiki/File:LL-Q1321_(spa)-Marreromarco-hola.wav",
                            "user": "Marreromarco",
                            "extmetadata": {
                                "LicenseShortName": {"value": "CC BY-SA 4.0"},
                            },
                        }
                    ],
                },
                "2": {
                    "title": "File:LL-Q1321 (spa)-NcUser-prohibido.wav",
                    "imageinfo": [
                        {
                            "url": "https://upload.wikimedia.org/prohibido.wav",
                            "user": "NcUser",
                            "extmetadata": {
                                "LicenseShortName": {"value": "CC BY-NC 4.0"},
                            },
                        }
                    ],
                },
                "3": {
                    "title": "File:LL-Q1321 (spa)-NoMetaUser-sinmeta.wav",
                    "imageinfo": [
                        {
                            "url": "https://upload.wikimedia.org/sinmeta.wav",
                            "user": "NoMetaUser",
                            "extmetadata": {},
                        }
                    ],
                },
                "-1": {
                    "title": "File:LL-Q1321 (spa)-DeletedUser-eliminado.wav",
                    "missing": "",
                },
            },
        }
    }
    client, calls = _mock_client(
        [
            (200, {}, json.dumps(sparql_resp).encode("utf-8")),
            (200, {}, json.dumps(commons_resp).encode("utf-8")),
        ]
    )
    cands = fetch_lingualibre_sparql("es", limit=10, client=client)
    assert len(calls) == 2
    assert "commons.wikimedia.org/w/api.php" in calls[1][0]
    assert len(cands) == 4

    by_key = {c.canonical_key: c for c in cands}
    assert by_key["hola"].raw_license == "CC BY-SA 4.0"
    assert by_key["hola"].audio_url == "https://upload.wikimedia.org/hola.wav"
    assert by_key["prohibido"].raw_license == "CC BY-NC 4.0"
    # Rows lacking verified Commons extmetadata MUST stay blank, never fabricated!
    assert by_key["sinmeta"].raw_license == ""
    assert by_key["eliminado"].raw_license == ""

    gate = LicenseVerifier()
    accepted = gate.filter_candidates(cands)
    assert len(accepted) == 1
    assert accepted[0][0].canonical_key == "hola"
    assert accepted[0][1] == LicenseId.CC_BY_SA_4_0
    assert gate.rejected_count == 3
    summary = gate.summary()
    rejected_by_reason = summary["rejected_by_reason"]
    assert isinstance(rejected_by_reason, dict)
    assert rejected_by_reason["blank_or_missing_license"] == 2
    assert rejected_by_reason["rejected_non_commercial"] == 1


def test_wiktionary_commons_and_kaikki_extractor(tmp_path: Path) -> None:
    # 1. Studio Commons filename patterns (`De-*`, `Sw-ke-*`, `En-us-*`, hyphenated words).
    assert parse_commons_audio_filename("De-sprechen.ogg") == ("de", "de", "sprechen")
    assert parse_commons_audio_filename("De-at-Haus.ogg") == ("de", "de-AT", "Haus")
    assert parse_commons_audio_filename("Sw-ke-kitabu.flac") == (
        "sw",
        "sw-KE",
        "kitabu",
    )
    assert parse_commons_audio_filename("En-uk-colour.ogg") == ("en", "en-GB", "colour")
    assert parse_commons_audio_filename("De-gut-gemacht.ogg") == (
        "de",
        "de",
        "gut-gemacht",
    )

    # 2. Commons prefix API fetcher (`Sw-ke-` studio Kenyan Swahili by Waithera Were).
    prefix_payload = {
        "query": {
            "pages": {
                "1": {
                    "title": "File:Sw-ke-kitabu.flac",
                    "imageinfo": [
                        {
                            "url": "https://upload.wikimedia.org/Sw-ke-kitabu.flac",
                            "descriptionurl": "https://commons.wikimedia.org/wiki/File:Sw-ke-kitabu.flac",
                            "user": "Tbm",
                            "extmetadata": {
                                "LicenseShortName": {"value": "CC BY-SA 4.0"},
                                "Artist": {"value": "Waithera Were"},
                            },
                        }
                    ],
                }
            }
        }
    }
    client, _ = _mock_client([(200, {}, json.dumps(prefix_payload).encode("utf-8"))])
    sw_cands = fetch_commons_prefix_audio("Sw-ke-", limit=5, client=client)
    assert len(sw_cands) == 1
    assert sw_cands[0].speaker_name == "Waithera Were"
    assert sw_cands[0].region_tag == "sw-KE"
    assert sw_cands[0].is_studio is True

    # 3. Kaikki JSONL extraction: IPA + dialect tags + strict per-file Commons extmetadata gate!
    kaikki = tmp_path / "kaikki-es.jsonl"
    kaikki.write_text(
        "\n".join(
            [
                json.dumps(
                    {
                        "word": "hablo",
                        "lang_code": "es",
                        "senses": [{"form_of": [{"word": "hablar"}]}],
                        "sounds": [
                            {"ipa": "/ˈa.blo/", "tags": ["Mexico"]},
                            {
                                "audio": "Es-hablo.ogg",
                                "ogg_url": "https://upload.wikimedia.org/Es-hablo.ogg",
                                "tags": ["Mexico"],
                            },
                            {
                                "audio": "Es-hablo-gfdl.ogg",
                                "ogg_url": "https://upload.wikimedia.org/Es-hablo-gfdl.ogg",
                                "tags": ["Spain"],
                            },
                            {
                                "audio": "Es-hablo-unverified.ogg",
                                "tags": ["Spain"],
                            },
                        ],
                    }
                ),
            ]
        )
        + "\n",
        encoding="utf-8",
    )
    meta = {
        "Es-hablo.ogg": CommonsFileMeta(
            title="File:Es-hablo.ogg",
            speaker_name="EsSpeaker",
            raw_license="CC BY-SA 3.0",
            audio_url="https://upload.wikimedia.org/Es-hablo.ogg",
            source_url="https://commons.wikimedia.org/wiki/File:Es-hablo.ogg",
        ),
        "Es-hablo-gfdl.ogg": CommonsFileMeta(
            title="File:Es-hablo-gfdl.ogg",
            speaker_name="LegacyUser",
            raw_license="GFDL",
            audio_url="https://upload.wikimedia.org/Es-hablo-gfdl.ogg",
            source_url="https://commons.wikimedia.org/wiki/File:Es-hablo-gfdl.ogg",
        ),
    }
    res = load_kaikki_jsonl(kaikki, lang_filter="es", commons_metadata=meta)
    assert res.ipa_by_key["hablo"] == "/ˈa.blo/"
    assert res.ipa_by_key_region[("hablo", "es-MX")] == "/ˈa.blo/"
    assert len(res.candidates) == 3

    gate = LicenseVerifier()
    accepted = gate.filter_candidates(res.candidates)
    # Only Es-hablo.ogg (CC BY-SA 3.0) passes; GFDL-only and missing-metadata files rejected!
    assert len(accepted) == 1
    assert accepted[0][0].slug == "Es-hablo.ogg"
    assert accepted[0][0].lemma == "hablar"
    assert accepted[0][1] == LicenseId.CC_BY_SA_3_0
    assert gate.rejected_count == 2


def test_shtooka_swac_connector_and_license_check(tmp_path: Path) -> None:
    pack_dir = tmp_path / "fra-balmaseda"
    pack_dir.mkdir()
    (pack_dir / "fra-001.flac").write_bytes(b"fake")
    (pack_dir / "index.tags.txt").write_text(
        """[GLOBAL]
SWAC_LANG=fra
SWAC_SPEAK_NAME=Balmaseda
SWAC_SPEAK_LANG_COUNTRY=France
SWAC_COLL_LICENSE=Creative Commons Attribution 2.0 France
SWAC_COLL_URL=http://shtooka.net/project/swac/

[fra-001.flac]
SWAC_TEXT=bonjour
SWAC_PRON_PHON=bɔ̃.ʒuʁ
""",
        encoding="utf-8",
    )

    cands = load_shtooka_pack(pack_dir, lang_filter="fr")
    assert len(cands) == 1
    assert cands[0].ipa == "bɔ̃.ʒuʁ"
    assert cands[0].region_tag == "fr-FR"
    assert cands[0].is_studio is True
    assert cands[0].local_audio_path == pack_dir / "fra-001.flac"

    gate = LicenseVerifier()
    accepted = gate.filter_candidates(cands)
    assert len(accepted) == 1
    assert accepted[0][1] == LicenseId.CC_BY_2_0_FR


def test_common_voice_tsv_filtering(tmp_path: Path) -> None:
    tsv = tmp_path / "validated.tsv"
    tsv.write_text(
        "client_id\tpath\tsentence\tup_votes\tdown_votes\taccents\tlocale\n"
        "u1\tgood_word.mp3\tHola\t3\t0\tMexican\tes\n"
        "u1\tgood_phrase.mp3\t¿Cómo estás hoy?\t2\t0\tMexican\tes\n"
        "u2\tlow_vote.mp3\tGracias\t1\t0\tSpain\tes\n"
        "u3\tdownvoted.mp3\tBueno\t4\t1\tSpain\tes\n"
        "u4\ttoo_long_words.mp3\tuno dos tres cuatro cinco seis siete\t3\t0\tSpain\tes\n"
        "u5\ttoo_long_dur.mp3\tBuenos días\t3\t0\tSpain\tes\n",
        encoding="utf-8",
    )
    durations = tmp_path / "clip_durations.tsv"
    durations.write_text(
        "clip\tduration[ms]\n"
        "good_word.mp3\t850\n"
        "good_phrase.mp3\t2200\n"
        "too_long_dur.mp3\t5200\n",
        encoding="utf-8",
    )

    cands = load_common_voice_tsv(tsv, lang="es", durations_tsv=durations)
    keys = [c.canonical_key for c in cands]
    assert keys == ["hola", "cómo estás hoy"]
    assert cands[0].is_phrase is False
    assert cands[1].is_phrase is True
    assert cands[0].region_tag == "es-MX"
    assert cands[0].raw_license == "CC0-1.0"

    gate = LicenseVerifier()
    accepted = gate.filter_candidates(cands)
    assert len(accepted) == 2
    assert all(lic == LicenseId.CC0_1_0 for _, lic in accepted)


def test_tatoeba_strict_allowlist_drops_nc_and_blank(tmp_path: Path) -> None:
    sentences = tmp_path / "sentences.csv"
    sentences.write_text(
        "10\tspa\t¡Muchas gracias!\n"
        "11\tspa\tHasta mañana.\n"
        "12\tspa\tNo comercial.\n"
        "13\tspa\tSin licencia.\n"
        "14\tspa\tEsta frase tiene muchas palabras demasiadas para aceptar.\n",
        encoding="utf-8",
    )
    audio_csv = tmp_path / "sentences_with_audio.csv"
    audio_csv.write_text(
        "10\t100\tmarcelo\tCC-BY 2.0 FR\thttps://tatoeba.org/en/user/profile/marcelo\n"
        "11\t101\tpublic_user\tCC0\thttps://tatoeba.org/en/user/profile/public_user\n"
        "12\t102\tnc_user\tCC BY-NC 4.0\thttps://tatoeba.org/en/user/profile/nc_user\n"
        "13\t103\tblank_user\t\\N\t\\N\n"
        "14\t104\tmarcelo\tCC0\thttps://tatoeba.org/en/user/profile/marcelo\n",
        encoding="utf-8",
    )

    gate = LicenseVerifier()
    cands = load_tatoeba_audio(
        audio_csv,
        sentences_csv=sentences,
        lang_filter="es",
        verifier=gate,
        strict_filter=True,
    )
    assert [c.canonical_key for c in cands] == ["muchas gracias", "hasta mañana"]
    assert gate.accepted_count == 2
    assert gate.rejected_count == 2  # NC and blank(\N) both audit-logged and dropped!


def test_fleurs_connector_underserved_languages(tmp_path: Path) -> None:
    tsv = tmp_path / "test.tsv"
    tsv.write_text(
        "1001\t1001.wav\tHabari za asubuhi\thabari za asubuhi\th a b a r i\t32000\tFEMALE\n"
        "1002\t1002.wav\tHii ni sentensi ndefu sana yenye maneno mengi kupita kiasi kabisa\t...\t...\t48000\tMALE\n"
        "1003\t1003.wav\tAsante sana\tasante sana\ta s a n t e\t128000\tMALE\n",  # 8.0s > 6.0s cap
        encoding="utf-8",
    )
    cands = load_fleurs_tsv(tsv, fleurs_locale="sw_ke")
    assert len(cands) == 1
    assert cands[0].lang == "sw"
    assert cands[0].region_tag == "sw-KE"
    assert cands[0].canonical_key == "habari za asubuhi"
    assert cands[0].raw_license == "CC-BY-4.0"
    assert cands[0].duration_hint_ms == 2000

    gate = LicenseVerifier()
    accepted = gate.filter_candidates(cands)
    assert len(accepted) == 1
    assert accepted[0][1] == LicenseId.CC_BY_4_0
