#!/usr/bin/env python3
"""Comprehensive verification suite for VSL2 direct-pair codec, safety gates, and golden vectors."""

from __future__ import annotations

import base64
import gzip
import hashlib
import importlib.util
import json
from pathlib import Path
import struct
import sys
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from scripts.slang_lang_profiles import PROFILES  # noqa: E402
from scripts.slang_normalizer import (  # noqa: E402
    FLAG_ACCENT_FOLD_SAFE,
    reattach_envelope,
)
from scripts.slang_pair_codec import (  # noqa: E402
    FLAG_DIRECT_REFINED,
    FLAG_IS_CULTURAL_IDIOM,
    VSL2_HEADER_SIZE,
    VSL2_HEADER_STRUCT,
    VSL2_MAGIC,
    VSL2_RECORD_SIZE,
    VSL2_RECORD_STRUCT,
    Vsl2EntryInput,
    Vsl2PairPack,
    canonical_pair_langs,
    encode_vsl2,
    make_vsl2_entry_flags,
)


def _load_script(name: str, filename: str):
    path = ROOT / "scripts" / filename
    spec = importlib.util.spec_from_file_location(name, path)
    assert spec is not None and spec.loader is not None
    mod = importlib.util.module_from_spec(spec)
    sys.modules[name] = mod
    spec.loader.exec_module(mod)
    return mod


PAIR_BUILD = _load_script("build_slang_pair_packs", "build-slang-pair-packs.py")


class TestVsl2BinaryCodec(unittest.TestCase):
    def test_struct_sizes_and_canonical_order(self) -> None:
        self.assertEqual(VSL2_HEADER_STRUCT.size, 64)
        self.assertEqual(VSL2_RECORD_STRUCT.size, 32)
        self.assertEqual(canonical_pair_langs("ta", "hi"), ("hi", "ta"))
        self.assertEqual(canonical_pair_langs("JA", "ko"), ("ja", "ko"))
        with self.assertRaises(ValueError):
            canonical_pair_langs("ja", "ja")
        with self.assertRaises(ValueError):
            encode_vsl2("ta", "hi", [], [])  # Non-canonical order rejected!

    def test_shared_string_pool_dedup_and_roundtrip(self) -> None:
        ab = [
            Vsl2EntryInput(
                key="お疲れ様",
                target="수고했어",
                gloss="work ritual",
                entry_flags=make_vsl2_entry_flags(
                    is_cultural_idiom=True, register="honorific", direct_refined=True
                ),
                concept_id=5001,
            ),
            Vsl2EntryInput(
                key="ただいま",
                target="다녀왔어",
                entry_flags=make_vsl2_entry_flags(
                    register="casual", direct_refined=True
                ),
                concept_id=5002,
            ),
        ]
        ba = [
            Vsl2EntryInput(
                key="수고했어",
                target="お疲れ様",
                gloss="work ritual",
                entry_flags=make_vsl2_entry_flags(
                    is_cultural_idiom=True, register="honorific", direct_refined=True
                ),
                concept_id=5001,
            ),
            Vsl2EntryInput(
                key="다녀왔어",
                target="ただいま",
                entry_flags=make_vsl2_entry_flags(
                    register="casual", direct_refined=True
                ),
                concept_id=5002,
            ),
        ]
        raw = encode_vsl2("ja", "ko", ab, ba)
        self.assertEqual(raw[:4], VSL2_MAGIC)
        pack = Vsl2PairPack(raw)
        self.assertEqual(pack.pair_id, "ja-ko")
        self.assertEqual(pack.ab_count, 2)
        self.assertEqual(pack.ba_count, 2)

        # Shared pool should store each unique string only once!
        expected_pool_bytes = sum(
            len(s.encode("utf-8"))
            for s in ("お疲れ様", "수고했어", "work ritual", "ただいま", "다녀왔어")
        )
        self.assertEqual(pack._pool_bytes, expected_pool_bytes)

        hit_ab = pack.lookup_direct("お疲れ様!", source_lang="ja", target_lang="ko")
        self.assertIsNotNone(hit_ab)
        assert hit_ab is not None
        self.assertEqual(hit_ab[0].target, "수고했어")
        self.assertTrue(hit_ab[0].is_cultural_idiom)
        self.assertTrue(hit_ab[0].is_direct_refined)
        self.assertEqual(hit_ab[0].register, "honorific")
        self.assertEqual(hit_ab[0].concept_id, 5001)
        self.assertEqual(
            reattach_envelope(hit_ab[1], hit_ab[0].target, target_lang="ko"),
            "수고했어!",
        )

        hit_ba = pack.lookup_direct("다녀왔어", source_lang="ko", target_lang="ja")
        self.assertIsNotNone(hit_ba)
        assert hit_ba is not None
        self.assertEqual(hit_ba[0].target, "ただいま")

        # Wrong language pair returns None cleanly.
        self.assertIsNone(
            pack.lookup_direct("お疲れ様", source_lang="ja", target_lang="zh")
        )

    def test_corruption_and_header_rejection(self) -> None:
        raw = encode_vsl2(
            "hi",
            "ta",
            [
                Vsl2EntryInput(
                    "दीदी", "அக்கா", entry_flags=make_vsl2_entry_flags(register="kinship")
                )
            ],
            [
                Vsl2EntryInput(
                    "அக்கா", "दीदी", entry_flags=make_vsl2_entry_flags(register="kinship")
                )
            ],
        )
        # Truncated
        with self.assertRaises(ValueError):
            Vsl2PairPack(raw[:32])
        # Bad magic
        bad = bytearray(raw)
        bad[0] = ord("X")
        with self.assertRaises(ValueError):
            Vsl2PairPack(bytes(bad))
        # Bad version
        bad = bytearray(raw)
        bad[4] = 99
        with self.assertRaises(ValueError):
            Vsl2PairPack(bytes(bad))
        # Non-zero reserved byte
        bad = bytearray(raw)
        bad[60] = 1
        with self.assertRaises(ValueError):
            Vsl2PairPack(bytes(bad))
        # Flipped payload byte -> CRC mismatch
        bad = bytearray(raw)
        bad[-1] ^= 0xFF
        with self.assertRaises(ValueError):
            Vsl2PairPack(bytes(bad))
        # Non-canonical lang_a >= lang_b in header (recomputed CRC)
        bad = bytearray(raw)
        bad[8:16] = b"ta\x00\x00\x00\x00\x00\x00"
        bad[16:24] = b"hi\x00\x00\x00\x00\x00\x00"
        with self.assertRaises(ValueError):
            Vsl2PairPack(bytes(bad))

    def test_hash_collision_tie_breaking(self) -> None:
        # Construct two records with identical synthetic FNV-1a hash to verify exact UTF-8 tie-break.
        raw = bytearray(
            encode_vsl2(
                "es",
                "pt",
                [
                    Vsl2EntryInput("alpha", "um"),
                    Vsl2EntryInput("beta", "dois"),
                ],
                [],
            )
        )
        # Patch both record hashes to the exact same value, sort by UTF-8 ("alpha" < "beta"), update CRC.
        import zlib
        from scripts.slang_normalizer import fnv1a_64_str

        rec0 = VSL2_HEADER_SIZE
        rec1 = VSL2_HEADER_SIZE + VSL2_RECORD_SIZE
        # Verify both normal lookups succeed before mutation
        pack = Vsl2PairPack(bytes(raw))
        self.assertEqual(pack.lookup_exact(0, "alpha").target, "um")
        self.assertEqual(pack.lookup_exact(0, "beta").target, "dois")
        # Now force identical hash = fnv1a("beta") on both records (still sorted because "alpha" < "beta")
        h_beta = fnv1a_64_str("beta")
        # Read pool strings to make sure rec0 is alpha and rec1 is beta
        r0 = pack._decode_record_at(0, 0)
        r1 = pack._decode_record_at(0, 1)
        if r0.key > r1.key:
            tmp = bytes(raw[rec0 : rec0 + VSL2_RECORD_SIZE])
            raw[rec0 : rec0 + VSL2_RECORD_SIZE] = raw[rec1 : rec1 + VSL2_RECORD_SIZE]
            raw[rec1 : rec1 + VSL2_RECORD_SIZE] = tmp
        struct.pack_into("<Q", raw, rec0, h_beta)
        struct.pack_into("<Q", raw, rec1, h_beta)
        crc = zlib.crc32(memoryview(raw)[VSL2_HEADER_SIZE:]) & 0xFFFFFFFF
        struct.pack_into("<I", raw, 48, crc)
        colliding_pack = Vsl2PairPack(bytes(raw))
        hit = colliding_pack.lookup_exact(0, "beta")
        self.assertIsNotNone(hit)
        assert hit is not None
        self.assertEqual(hit.target, "dois")


class TestVsl2SafetyGatesAndGoldenVectors(unittest.TestCase):
    def test_rejects_slashes_and_illegal_accent_fold_safe(self) -> None:
        # Slash leak banned
        with self.assertRaises(ValueError):
            PAIR_BUILD.compile_pair_entries(
                "es", "pt", [Vsl2EntryInput("hola", "oi / olá")], []
            )
        # Illegal accent_fold_safe on Tamil/Hindi/CJK/Cyrillic/Vietnamese banned
        for bad_lang, partner in (
            ("ta", "hi"),
            ("ja", "ko"),
            ("ru", "uk"),
            ("vi", "zh"),
        ):
            a, b = canonical_pair_langs(bad_lang, partner)
            self.assertFalse(PROFILES[bad_lang].accent_fold_safe)
            bad_entry = [Vsl2EntryInput("x", "y", entry_flags=FLAG_ACCENT_FOLD_SAFE)]
            ab, ba = (bad_entry, []) if a == bad_lang else ([], bad_entry)
            with self.assertRaises(ValueError):
                PAIR_BUILD.compile_pair_entries(a, b, ab, ba)

    def test_rejects_formal_leaks_and_placeholders(self) -> None:
        self.assertTrue(
            PAIR_BUILD.validate_phrase_hygiene("என்ன செய்கிறேன்", "ta", role="target")
        )
        self.assertTrue(
            PAIR_BUILD.validate_phrase_hygiene("hello {name}", "es", role="target")
        )
        self.assertTrue(
            PAIR_BUILD.validate_phrase_hygiene("1. hola", "es", role="target")
        )
        self.assertTrue(
            PAIR_BUILD.validate_phrase_hygiene("சூப்பர் super", "ta", role="target")
        )
        self.assertEqual(
            PAIR_BUILD.validate_phrase_hygiene("சூப்பர்", "ta", role="target"), []
        )

    def test_negative_corpus_fp_gate(self) -> None:
        # Inserting a formal Tamil negative sentence must fail compilation.
        neg_ta = "நாளை காலை ஒன்பது மணிக்கு கூட்டம் தொடங்கும்"
        with self.assertRaises(ValueError):
            PAIR_BUILD.compile_pair_entries(
                "hi",
                "ta",
                [],
                [Vsl2EntryInput(neg_ta, "कल सुबह नौ बजे बैठक होगी")],
            )

    def test_golden_vectors_generation_and_repo_consistency(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            out_path = Path(tmp) / "slang-pair-vectors-v2.json"
            doc = PAIR_BUILD.generate_pair_golden_vectors(out_path)
            self.assertEqual(doc["schema"], "vipi-slang-pair-vectors-2")
            self.assertEqual(
                set(doc["packs"].keys()), {"ja-ko", "hi-ta", "es-pt", "ar-tr"}
            )
            for pid, meta in doc["packs"].items():
                raw = base64.b64decode(meta["base64"])
                self.assertEqual(len(raw), meta["raw_bytes"])
                self.assertEqual(hashlib.sha256(raw).hexdigest(), meta["raw_sha256"])
                pack = Vsl2PairPack(raw)
                self.assertEqual(pack.pair_id, pid)

            repo_vec = ROOT / "qa/protocol/slang-pair-vectors-v2.json"
            if repo_vec.is_file():
                repo_doc = json.loads(repo_vec.read_text(encoding="utf-8"))
                self.assertEqual(repo_doc, doc)


if __name__ == "__main__":
    unittest.main()
