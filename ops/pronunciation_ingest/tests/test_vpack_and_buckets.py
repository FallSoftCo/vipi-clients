"""Tests for `.vpack` binary round-trip, corruption defense, Bloom filter, k~=100 buckets, and CLI."""

from __future__ import annotations

import json
import struct
from pathlib import Path

import pytest

from ops.pronunciation_ingest.audio_dsp import condition_audio_file
from ops.pronunciation_ingest.bloom import LanguageBloomFilter, crc32c, crc32c_update
from ops.pronunciation_ingest.cli import main as cli_main
from ops.pronunciation_ingest.license_policy import LicenseId
from ops.pronunciation_ingest.models import (
    ClipFlags,
    ConditionedClip,
    PackFlags,
    TermEntry,
)
from ops.pronunciation_ingest.normalizer import (
    bucket_id_for_hash,
    compute_key_hash64,
    normalize_term,
)
from ops.pronunciation_ingest.tests.conftest import write_speech_like_wav
from ops.pronunciation_ingest.vpack_writer import (
    CLIP_STRUCT,
    HEADER_STRUCT,
    SPEAKER_STRUCT,
    TERM_STRUCT,
    VpackErrorCode,
    VpackFormatError,
    VpackVerifier,
    build_core_pack,
    build_privacy_buckets,
    serialize_vpack,
)


def _real_opus_bytes(tmp_path: Path, name: str, f0: float = 140.0) -> bytes:
    wav = write_speech_like_wav(tmp_path / f"{name}.wav", f0_hz=f0, speech_ms=550)
    return condition_audio_file(wav).opus_bytes


def _make_term(
    lang: str,
    display: str,
    opus_bytes: bytes,
    *,
    speaker: str = "Marreromarco",
    region: str = "es-MX",
    license_id: int = int(LicenseId.CC_BY_SA_4_0),
    ipa: str = "",
    lemma: str = "",
    anchor: bool = True,
) -> TermEntry:
    canon = normalize_term(display, lang)
    clip = ConditionedClip(
        lang=lang,
        canonical_key=canon,
        display_text=display,
        speaker_name=speaker,
        source_id="lingualibre",
        license_id=license_id,
        source_url=f"https://commons.wikimedia.org/wiki/File:{speaker}-{canon}.wav",
        base_url="https://commons.wikimedia.org/wiki/File:",
        slug=f"LL-{speaker}-{canon}.wav",
        region_tag=region,
        opus_bytes=opus_bytes,
        duration_ms=610,
        speech_start_ms=20,
        speech_end_ms=570,
        lufs=-16.0,
        f0_median_hz=140.0,
        rms_dbfs=-18.0,
        snr_db=28.0,
        clip_flags=ClipFlags.ANCHOR if anchor else ClipFlags.NONE,
        ipa=ipa,
        lemma=lemma,
    )
    return TermEntry(
        lang=lang,
        canonical_key=canon,
        display_text=display,
        clips=[clip],
        ipa=ipa,
        lemma=lemma,
        freq_rank_bucket=5,
    )


def test_crc32c_known_rfc_vector() -> None:
    assert crc32c(b"123456789") == 0xE3069283


def test_vpack_binary_round_trip_with_real_opus_and_arabic_tashkeel(
    tmp_path: Path,
) -> None:
    opus_a = _real_opus_bytes(tmp_path, "a", f0=130.0)
    opus_b = _real_opus_bytes(tmp_path, "b", f0=210.0)

    # Spanish pack with multi-accent clip run (anchor first!).
    t_hola = _make_term("es", "hola", opus_a, ipa="/ˈo.la/", anchor=True)
    t_hola.clips.append(
        ConditionedClip(
            lang="es",
            canonical_key="hola",
            display_text="hola",
            speaker_name="LuciaES",
            source_id="wiktionary_commons",
            license_id=int(LicenseId.CC_BY_4_0),
            source_url="https://commons.wikimedia.org/wiki/File:Es-hola.ogg",
            base_url="https://commons.wikimedia.org/wiki/File:",
            slug="Es-hola.ogg",
            region_tag="es-ES",
            opus_bytes=opus_b,
            duration_ms=610,
            speech_start_ms=20,
            speech_end_ms=570,
            lufs=-16.0,
            f0_median_hz=210.0,
            rms_dbfs=-18.0,
            snr_db=29.0,
            clip_flags=ClipFlags.STUDIO,
        )
    )
    t_cafe = _make_term(
        "es", "cafetería", opus_b, ipa="/ka.fe.teˈɾi.a/", lemma="cafetería"
    )
    t_hablo = _make_term("es", "hablo", opus_a, ipa="/ˈa.blo/", lemma="hablar")

    pack_path, notices_path, verifier = build_core_pack(
        tmp_path / "out", lang="es", terms=[t_hola, t_cafe, t_hablo]
    )
    assert pack_path.exists() and notices_path.exists()
    assert verifier.header.flags == PackFlags.CORE
    assert verifier.header.term_cnt == 3
    assert verifier.header.clip_cnt == 4
    assert verifier.header.spk_cnt == 2

    # O(log N) binary search lookup + exact UTF-8 verification.
    found_hola = verifier.lookup("¡Hola!")
    assert found_hola is not None
    assert found_hola.display_text == "hola"
    assert found_hola.ipa == "/ˈo.la/"
    assert len(found_hola.clips) == 2
    assert found_hola.clips[0].speaker.name == "Marreromarco"
    assert ClipFlags.ANCHOR in found_hola.clips[0].clip_flags
    assert found_hola.clips[0].opus_bytes == opus_a
    assert found_hola.clips[1].region == "es-ES"
    assert found_hola.clips[1].speaker.spdx_id == "CC-BY-4.0"

    found_hablo = verifier.lookup("HABLO")
    assert found_hablo is not None and found_hablo.lemma == "hablar"
    assert verifier.lookup("inexistente") is None

    # Arabic pack preserving voweled tashkeel display text while matching unvoweled query!
    t_naam = _make_term("ar", "نَعَم", opus_a, speaker="Zinou2go", region="ar")
    ar_bytes = serialize_vpack(lang="ar", terms=[t_naam], flags=PackFlags.CORE)
    ar_verifier = VpackVerifier(ar_bytes)
    found_ar = ar_verifier.lookup("نعم")
    assert found_ar is not None
    assert found_ar.display_text == "نَعَم"
    assert found_ar.canonical_key == "نعم"


def test_vpack_verifier_rejects_all_adversarial_corruptions(tmp_path: Path) -> None:
    opus = _real_opus_bytes(tmp_path, "adv")
    t1 = _make_term("es", "hola", opus)
    t2 = _make_term("es", "gracias", opus)
    good = serialize_vpack(lang="es", terms=[t1, t2], flags=PackFlags.CORE)
    hdr = VpackVerifier(good).header

    def _re_crc(buf: bytearray) -> bytes:
        mv = memoryview(buf)
        c = crc32c_update(0xFFFFFFFF, mv[:60])
        full_crc = crc32c_update(c, mv[64:]) ^ 0xFFFFFFFF
        struct.pack_into("<I", buf, 60, full_crc)
        return bytes(buf)

    # 1. Truncated file (< 64 B)
    with pytest.raises(VpackFormatError) as exc:
        VpackVerifier(good[:32])
    assert exc.value.code == VpackErrorCode.TRUNCATED

    # 2. Bad magic
    bad = bytearray(good)
    bad[0:4] = b"NOPE"
    with pytest.raises(VpackFormatError) as exc:
        VpackVerifier(bytes(bad))
    assert exc.value.code == VpackErrorCode.INVALID_MAGIC

    # 3. Unsupported version
    bad = bytearray(good)
    struct.pack_into("<H", bad, 8, 99)
    with pytest.raises(VpackFormatError) as exc:
        VpackVerifier(_re_crc(bad))
    assert exc.value.code == VpackErrorCode.UNSUPPORTED_VERSION

    # 4. Invalid flags
    bad = bytearray(good)
    struct.pack_into("<H", bad, 10, 0)
    with pytest.raises(VpackFormatError) as exc:
        VpackVerifier(_re_crc(bad))
    assert exc.value.code == VpackErrorCode.INVALID_PACK_KIND

    # 5. Full-file CRC32C mismatch (single bit flip in pack_rev without updating CRC)
    bad = bytearray(good)
    bad[20] ^= 0x01
    with pytest.raises(VpackFormatError) as exc:
        VpackVerifier(bytes(bad))
    assert exc.value.code == VpackErrorCode.CHECKSUM_MISMATCH

    # 6. total_bytes mismatch (trailing junk byte)
    with pytest.raises(VpackFormatError) as exc:
        VpackVerifier(good + b"\x00")
    assert exc.value.code == VpackErrorCode.SIZE_MISMATCH

    # 7. Illegal license_id = 99 injected into Speaker Table (with valid CRC!)
    bad = bytearray(good)
    bad[hdr.spk_off + 20] = 99
    with pytest.raises(VpackFormatError) as exc:
        VpackVerifier(_re_crc(bad))
    assert exc.value.code == VpackErrorCode.DISALLOWED_LICENSE

    # 8. Out-of-order key_hash64 in Term Index (swap the 2 term entries, valid CRC)
    bad = bytearray(good)
    e0 = bytes(bad[hdr.term_off : hdr.term_off + TERM_STRUCT.size])
    e1 = bytes(
        bad[hdr.term_off + TERM_STRUCT.size : hdr.term_off + 2 * TERM_STRUCT.size]
    )
    bad[hdr.term_off : hdr.term_off + TERM_STRUCT.size] = e1
    bad[hdr.term_off + TERM_STRUCT.size : hdr.term_off + 2 * TERM_STRUCT.size] = e0
    with pytest.raises(VpackFormatError) as exc:
        VpackVerifier(_re_crc(bad))
    assert exc.value.code == VpackErrorCode.UNSORTED_TERM_INDEX

    # 9. Corrupted key_hash64 mismatching SHA-256(lang:key)
    bad = bytearray(good)
    struct.pack_into("<Q", bad, hdr.term_off, 0)
    with pytest.raises(VpackFormatError) as exc:
        VpackVerifier(_re_crc(bad))
    assert exc.value.code == VpackErrorCode.INVALID_TERM_RECORD

    # 10. Corrupted OggS magic on audio slice (with valid CRC)
    bad = bytearray(good)
    bad[hdr.blob_off : hdr.blob_off + 4] = b"XXXX"
    with pytest.raises(VpackFormatError) as exc:
        VpackVerifier(_re_crc(bad))
    assert exc.value.code == VpackErrorCode.INVALID_AUDIO_FORMAT

    # 11. audio_len > 65536 (with valid CRC)
    bad = bytearray(good)
    struct.pack_into("<I", bad, hdr.clip_off + 4, 70_000)
    with pytest.raises(VpackFormatError) as exc:
        VpackVerifier(_re_crc(bad))
    assert exc.value.code == VpackErrorCode.INVALID_CLIP_BOUNDS

    # 12. Out-of-bounds string pool offset on speaker name (with valid CRC)
    bad = bytearray(good)
    struct.pack_into("<I", bad, hdr.spk_off, 999_999)
    with pytest.raises(VpackFormatError) as exc:
        VpackVerifier(_re_crc(bad))
    assert exc.value.code == VpackErrorCode.INVALID_STRING_BOUNDS

    assert HEADER_STRUCT.size == 64
    assert TERM_STRUCT.size == 32
    assert CLIP_STRUCT.size == 32
    assert SPEAKER_STRUCT.size == 24


def test_bloom_filter_zero_false_negatives_and_low_fpr(tmp_path: Path) -> None:
    inserted = [f"palabra_{i}" for i in range(5000)]
    bf = LanguageBloomFilter.build("es", inserted, target_fpr=0.008, num_buckets=64)

    bloom_path = tmp_path / "bloom-v1.bin"
    bf.write(bloom_path)
    loaded = LanguageBloomFilter.read(bloom_path, lang="es")

    # Zero false negatives invariant!
    assert all(loaded.might_contain_canonical(k) for k in inserted)

    # Empirical FPR across 10,000 disjoint unseen keys must stay well under 1.5%.
    unseen_hits = sum(
        1 for i in range(10_000) if loaded.might_contain_canonical(f"unseen_xyz_{i}")
    )
    fpr = unseen_hits / 10_000.0
    assert fpr < 0.015, f"Bloom FPR too high: {fpr:.4f}"

    # Bit flip in bitset rejected by full-file CRC32C.
    raw = bytearray(bloom_path.read_bytes())
    raw[-1] ^= 0x01
    with pytest.raises(ValueError, match="CRC32C"):
        LanguageBloomFilter.from_bytes(bytes(raw), lang="es")


def test_k100_privacy_bucket_uniformity_and_e2e_cli(tmp_path: Path) -> None:
    # 1. Statistical uniformity across 6,400 words partitioned into B=64 buckets (target k=100).
    counts = [0] * 64
    for i in range(6400):
        h64 = compute_key_hash64("es", f"termino_{i}")
        counts[bucket_id_for_hash(h64, 64)] += 1
    mean_k = sum(counts) / 64.0
    assert mean_k == 100.0
    assert min(counts) >= 60 and max(counts) <= 145

    # 2. Real bucket `.vpack` emission + Bloom + verification.
    opus = _real_opus_bytes(tmp_path, "bkt")
    terms = [_make_term("es", f"palabra{i}", opus) for i in range(40)]
    report = build_privacy_buckets(
        tmp_path / "cdn", lang="es", terms=terms, target_k=100, min_buckets=64
    )
    assert report.num_buckets == 64
    assert report.total_terms == 40
    assert report.bloom_path is not None and report.bloom_path.exists()
    assert report.notices_path is not None and report.notices_path.exists()
    # Every emitted bucket must have PackFlags.BUCKET and lookup its words cleanly.
    total_found = 0
    for bpath in report.bucket_paths.values():
        v = VpackVerifier.from_file(bpath)
        assert v.header.flags == PackFlags.BUCKET
        total_found += v.header.term_cnt
    assert total_found == 40

    # 3. End-to-end CLI `build` + `verify` using offline dumps & real ffmpeg!
    wav_dir = tmp_path / "audio"
    w1 = write_speech_like_wav(wav_dir / "hola.wav", f0_hz=130.0, speech_ms=600)
    w2 = write_speech_like_wav(wav_dir / "gracias.wav", f0_hz=132.0, speech_ms=620)
    w3 = write_speech_like_wav(wav_dir / "mañana.wav", f0_hz=210.0, speech_ms=640)

    ll_jsonl = tmp_path / "ll_es.jsonl"
    ll_jsonl.write_text(
        "\n".join(
            [
                json.dumps(
                    {
                        "filename": "File:LL-Q1321 (spa)-Marreromarco-hola.wav",
                        "license": "CC BY-SA 4.0",
                        "region": "es-MX",
                        "local_path": str(w1),
                    }
                ),
                json.dumps(
                    {
                        "filename": "File:LL-Q1321 (spa)-Marreromarco-gracias.wav",
                        "license": "CC BY-SA 4.0",
                        "region": "es-MX",
                        "local_path": str(w2),
                    }
                ),
                json.dumps(
                    {
                        "filename": "File:LL-Q1321 (spa)-BadUser-rechazado.wav",
                        "license": "CC BY-NC 4.0",
                        "local_path": str(w3),
                    }
                ),
                json.dumps(
                    {
                        "filename": "File:LL-Q1321 (spa)-LuciaES-mañana.wav",
                        "license": "CC BY 4.0",
                        "region": "es-ES",
                        "local_path": str(w3),
                    }
                ),
            ]
        )
        + "\n",
        encoding="utf-8",
    )

    out_dir = tmp_path / "cli_out"
    rc = cli_main(
        [
            "build",
            "--lang",
            "es",
            "--lingualibre-jsonl",
            str(ll_jsonl),
            "--output-dir",
            str(out_dir),
            "--max-core-terms",
            "2",
        ]
    )
    assert rc == 0
    assert (out_dir / "es-core-v1.vpack").exists()
    assert (out_dir / "catalog-v1.json").exists()
    assert (out_dir / "es-license-audit.json").exists()
    assert (out_dir / "v1" / "es" / "bloom-v1.bin").exists()

    audit = json.loads((out_dir / "es-license-audit.json").read_text(encoding="utf-8"))
    assert audit["summary"]["accepted"] == 3
    assert audit["summary"]["rejected"] == 1

    # Verify CLI `verify` succeeds on the entire output directory!
    rc_verify = cli_main(["verify", str(out_dir)])
    assert rc_verify == 0
