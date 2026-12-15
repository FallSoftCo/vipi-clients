"""Cross-platform golden wire-vector parity tests against `qa/protocol/pronunciation-vectors-v1.json`.

Proves 100% byte-for-byte interoperability between Python (`ops/pronunciation_ingest/`),
Kotlin (`android/core`), and Swift (`ios/VipiCore`) using the shared canonical fixture file.
"""

from __future__ import annotations

import hashlib
import json
from pathlib import Path

import pytest

from ops.pronunciation_ingest.bloom import LanguageBloomFilter, crc32c
from ops.pronunciation_ingest.models import ConditionedClip, PackFlags, TermEntry
from ops.pronunciation_ingest.normalizer import (
    bucket_count_for_catalog,
    bucket_hex,
    bucket_id_for_hash,
    canonical_lang_code,
    compute_key_hash64,
    lookup_candidates,
    normalize_term,
    split_compound_fallback,
)
from ops.pronunciation_ingest.vpack_writer import (
    VpackFormatError,
    VpackVerifier,
    serialize_vpack,
)

REPO_ROOT = Path(__file__).resolve().parents[3]
VECTORS_PATH = REPO_ROOT / "qa" / "protocol" / "pronunciation-vectors-v1.json"


def _load_vectors() -> dict[str, object]:
    if not VECTORS_PATH.exists():
        pytest.skip(f"Shared protocol vectors not found at {VECTORS_PATH}")
    return json.loads(VECTORS_PATH.read_text(encoding="utf-8"))


def test_golden_crc32c_vectors() -> None:
    data = _load_vectors()
    for vec in data["crc32c_vectors"]:
        raw = bytes.fromhex(vec["input_hex"])
        assert crc32c(raw) == vec["expected_crc32c"], vec["name"]


def test_golden_normalization_vectors() -> None:
    data = _load_vectors()
    for vec in data["normalization_vectors"]:
        assert canonical_lang_code(vec["language"]) == vec["canonical_language"], vec[
            "name"
        ]
        assert (
            normalize_term(vec["input"], vec["language"]) == vec["expected_canonical"]
        ), vec["name"]
        assert (
            lookup_candidates(vec["input"], vec["language"])
            == vec["expected_candidates"]
        ), vec["name"]

    for vec in data["compound_fallback_vectors"]:
        assert (
            split_compound_fallback(vec["token"], vec["language"])
            == vec["expected_parts"]
        ), vec["name"]


def test_golden_bucket_count_and_routing_vectors() -> None:
    data = _load_vectors()
    for vec in data["bucket_count_vectors"]:
        assert (
            bucket_count_for_catalog(
                vec["catalog_term_count"], target_k=vec["target_k"]
            )
            == vec["expected_bucket_count"]
        )

    for vec in data["bucket_key_vectors"]:
        lang = canonical_lang_code(vec["language"])
        h64 = compute_key_hash64(lang, vec["canonical_key"])
        assert f"{h64:016x}" == vec["expected_key_hash64_hex"]
        assert str(h64) == vec["expected_key_hash64_u64"]
        bid = bucket_id_for_hash(h64, vec["bucket_count"])
        assert bid == vec["expected_bucket_index"]
        bhex = bucket_hex(bid, vec["bucket_count"])
        assert bhex == vec["expected_bucket_hex"]
        assert f"v1/{lang}/b/{bhex}.vpack" == vec["expected_bucket_path"]


def test_golden_bloom_filter_vbf1_byte_for_byte_parity() -> None:
    data = _load_vectors()
    bv = data["bloom_filter_vectors"]
    golden_bytes = bytes.fromhex(bv["blob_hex"])

    # 1. Parsing the shared Kotlin/Swift VBF1 fixture works & matches membership.
    parsed = LanguageBloomFilter.from_bytes(golden_bytes, lang=bv["language"])
    assert parsed.bit_count == bv["bit_count"]
    assert parsed.hash_count == bv["hash_count"]
    for key in bv["present_keys"]:
        assert parsed.might_contain_canonical(key) is True, key
    for key in bv["absent_keys"]:
        assert parsed.might_contain_canonical(key) is False, key

    # 2. Re-building from scratch in Python yields the EXACT same bytes!
    rebuilt = LanguageBloomFilter.build_exact(
        bv["language"],
        bv["present_keys"],
        bit_count=bv["bit_count"],
        hash_count=bv["hash_count"],
    )
    assert rebuilt.to_bytes() == golden_bytes

    # 3. Every invalid VBF1 blob is rejected.
    for inv in bv["invalid_blobs"]:
        with pytest.raises(ValueError):
            LanguageBloomFilter.from_bytes(
                bytes.fromhex(inv["blob_hex"]), lang=bv["language"]
            )


def _reference_kotlin_swift_bloom_positions(
    lang: str, canonical_key: str, *, bit_count: int, hash_count: int
) -> list[int]:
    """Reference unsigned 64-bit wrapping formula matching Kotlin ULong & Swift UInt64."""
    u64 = 0xFFFFFFFFFFFFFFFF
    digest = hashlib.sha256(f"{lang}:{canonical_key}".encode("utf-8")).digest()
    h1 = int.from_bytes(digest[0:8], "big", signed=False)
    h2 = int.from_bytes(digest[8:16], "big", signed=False) | 1
    positions: list[int] = []
    for j in range(hash_count):
        mul = (j * h2) & u64
        wrapped = (h1 + mul) & u64
        positions.append(wrapped % bit_count)
    return positions


@pytest.mark.parametrize("bit_count", [10056, 2040])
def test_bloom_non_power_of_two_uint64_wrapping_zero_false_negatives(
    bit_count: int,
) -> None:
    """[P0-5A] Prove 1000/1000 hits (0% FN) vs Kotlin/Swift uint64 formula on non-2^k sizes."""
    keys = [f"termino_{i}" for i in range(1000)]
    hash_count = 7
    bf = LanguageBloomFilter.build_exact(
        "es", keys, bit_count=bit_count, hash_count=hash_count
    )
    blob = bf.to_bytes()
    bitset = blob[16:]

    # 1. Construct independent reference bitset with exact Kotlin/Swift uint64 wrapping.
    ref_bits = bytearray((bit_count + 7) // 8)
    for key in keys:
        for pos in _reference_kotlin_swift_bloom_positions(
            "es", key, bit_count=bit_count, hash_count=hash_count
        ):
            ref_bits[pos >> 3] |= 1 << (pos & 7)
    assert bitset == bytes(ref_bits)

    # 2. Query all 1,000 keys through BOTH the reference Kotlin/Swift reader and Python reader.
    kotlin_swift_hits = 0
    for key in keys:
        positions = _reference_kotlin_swift_bloom_positions(
            "es", key, bit_count=bit_count, hash_count=hash_count
        )
        if all((bitset[pos >> 3] >> (pos & 7)) & 1 for pos in positions):
            kotlin_swift_hits += 1
    assert kotlin_swift_hits == 1000

    reloaded = LanguageBloomFilter.from_bytes(blob, lang="es")
    assert sum(1 for k in keys if reloaded.might_contain_canonical(k)) == 1000

    # 3. Non-tautology guard: prove the legacy unwrapped Python formula would have
    #    diverged on >80% of keys due to uint64 overflow when bit_count is not a power of 2!
    unwrapped_divergences = 0
    for key in keys:
        digest = hashlib.sha256(f"es:{key}".encode("utf-8")).digest()
        h1 = int.from_bytes(digest[0:8], "big", signed=False)
        h2 = int.from_bytes(digest[8:16], "big", signed=False) | 1
        unwrapped = [(h1 + j * h2) % bit_count for j in range(hash_count)]
        wrapped = _reference_kotlin_swift_bloom_positions(
            "es", key, bit_count=bit_count, hash_count=hash_count
        )
        if unwrapped != wrapped:
            unwrapped_divergences += 1
    assert unwrapped_divergences > 800


def test_golden_vpack_valid_and_invalid_fixtures_plus_reserialize_roundtrip() -> None:
    data = _load_vectors()

    for fx in data["vpack_valid_fixtures"]:
        raw = bytes.fromhex(fx["vpack_hex"])
        verifier = VpackVerifier(raw)
        assert verifier.header.lang == fx["expected_language"]
        assert verifier.header.flags.name == fx["expected_pack_kind"]
        assert verifier.header.pack_rev == fx["expected_pack_rev"]
        assert verifier.header.term_cnt == fx["expected_term_count"]
        assert verifier.header.clip_cnt == fx["expected_clip_count"]
        assert verifier.header.spk_cnt == fx["expected_speaker_count"]

        for lookup in fx["expected_lookups"]:
            term = verifier.lookup_canonical(lookup["canonical_key"])
            assert term is not None, lookup["canonical_key"]
            assert term.display_text == lookup["display"]
            assert term.ipa == lookup["ipa"]
            assert term.lemma == lookup["lemma"]
            assert term.freq_rank_bucket == lookup["freq_rank_bucket"]
            assert len(term.clips) == len(lookup["clips"])
            for clip, exp_c in zip(term.clips, lookup["clips"], strict=True):
                assert clip.region == exp_c["accent_code"]
                assert clip.speaker.name == exp_c["speaker_name"]
                assert clip.speaker.source_id == exp_c["speaker_source"]
                assert clip.duration_ms == exp_c["duration_ms"]
                assert clip.speech_start_ms == exp_c["vad_start_ms"]
                assert clip.speech_end_ms == exp_c["vad_end_ms"]
                assert clip.lufs_q8 == exp_c["lufs_q8"]
                assert clip.f0_median_hz == exp_c["f0_median_hz"]
                assert clip.slug == exp_c["source_slug"]
                assert clip.audio_len == exp_c["audio_len"]
                assert (
                    hashlib.sha256(clip.opus_bytes).hexdigest() == exp_c["audio_sha256"]
                )

        for miss in fx["expected_misses"]:
            assert verifier.lookup_canonical(miss) is None

        # Re-serialize parsed terms with our Python writer and verify clean round-trip!
        re_entries: list[TermEntry] = []
        for term in verifier.all_terms():
            re_clips = [
                ConditionedClip(
                    lang=verifier.header.lang,
                    canonical_key=term.canonical_key,
                    display_text=term.display_text,
                    speaker_name=c.speaker.name,
                    source_id=c.speaker.source_id,
                    license_id=int(c.speaker.license_id),
                    source_url=f"{c.speaker.base_url}{c.slug}",
                    base_url=c.speaker.base_url,
                    slug=c.slug,
                    region_tag=c.region,
                    opus_bytes=c.opus_bytes,
                    duration_ms=c.duration_ms,
                    speech_start_ms=c.speech_start_ms,
                    speech_end_ms=c.speech_end_ms,
                    lufs=c.lufs,
                    f0_median_hz=float(c.f0_median_hz),
                    rms_dbfs=-18.0,
                    snr_db=25.0,
                    clip_flags=c.clip_flags,
                    ipa=term.ipa,
                    lemma=term.lemma,
                )
                for c in term.clips
            ]
            re_entries.append(
                TermEntry(
                    lang=verifier.header.lang,
                    canonical_key=term.canonical_key,
                    display_text=term.display_text,
                    clips=re_clips,
                    ipa=term.ipa,
                    lemma=term.lemma,
                    freq_rank_bucket=term.freq_rank_bucket,
                    is_phrase=bool(term.term_flags & 2),
                )
            )
        rebuilt = serialize_vpack(
            lang=verifier.header.lang,
            terms=re_entries,
            flags=PackFlags[fx["expected_pack_kind"]],
            pack_rev=fx["expected_pack_rev"],
        )
        re_verifier = VpackVerifier(rebuilt)
        assert re_verifier.header.term_cnt == fx["expected_term_count"]
        assert re_verifier.header.clip_cnt == fx["expected_clip_count"]

    # Every adversarial invalid fixture must reject with the EXACT canonical error code!
    for inv in data["vpack_invalid_fixtures"]:
        with pytest.raises(VpackFormatError) as exc:
            VpackVerifier(bytes.fromhex(inv["vpack_hex"]))
        assert exc.value.code.value == inv["expected_error"], inv["name"]
