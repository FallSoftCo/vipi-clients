#!/usr/bin/env python3
"""Comprehensive verification suite for VSL1 normalizer, compiler, safety gate, golden vectors, and publisher."""

from __future__ import annotations

import base64
import gzip
import hashlib
import importlib.util
import json
from pathlib import Path
import struct
import subprocess
import sys
import tempfile
import unittest
from unittest import mock

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from ops.pronunciation_ingest.bunny_upload import BunnyVoicesConfig  # noqa: E402
from scripts.slang_normalizer import (  # noqa: E402
    FLAG_ACCENT_FOLD_SAFE,
    FLAG_CLAUSE_OPENER_ONLY,
    FLAG_IS_FOLDED_ALIAS,
    HEADER_STRUCT,
    RECORD_STRUCT,
    VSL1_HEADER_SIZE,
    VSL1_MAGIC,
    VSL1_RECORD_SIZE,
    Vsl1EntryInput,
    Vsl1Pack,
    elongation_candidates,
    encode_vsl1,
    fnv1a_64,
    fnv1a_64_str,
    fold_accents,
    fold_script,
    locale_lower,
    make_entry_flags,
    normalize_for_lookup,
    reattach_envelope,
)


def _load_script_module(name: str, filename: str):
    path = ROOT / "scripts" / filename
    spec = importlib.util.spec_from_file_location(name, path)
    assert spec is not None and spec.loader is not None
    mod = importlib.util.module_from_spec(spec)
    sys.modules[name] = mod
    spec.loader.exec_module(mod)
    return mod


BUILD_MOD = _load_script_module("build_slang_packs", "build-slang-packs.py")
PUBLISH_MOD = _load_script_module("publish_slang_cdn", "publish-slang-cdn.py")


class TestNormalizerAndHash(unittest.TestCase):
    def test_fnv1a_64_known_vectors(self) -> None:
        # Standard FNV-1a 64-bit official test vectors
        self.assertEqual(fnv1a_64(b""), 0xCBF29CE484222325)
        self.assertEqual(fnv1a_64(b"a"), 0xAF63DC4C8601EC8C)
        self.assertEqual(fnv1a_64(b"foobar"), 0x85944171F73967E8)
        self.assertEqual(fnv1a_64_str("a"), 0xAF63DC4C8601EC8C)

    def test_envelope_laughter_emoji_polarity(self) -> None:
        env = normalize_for_lookup("  Haha, ¿Qué onda? 😂🔥  ", "es")
        self.assertEqual(env.leading_ws, "  ")
        self.assertEqual(env.trailing_ws, "  ")
        self.assertEqual(env.leading_laughter, "Haha, ")
        self.assertEqual(env.leading_punct, "¿")
        self.assertEqual(env.core_norm, "qué onda")
        self.assertEqual(env.trailing_punct, "?")
        self.assertEqual(env.trailing_emoji, " 😂🔥")
        self.assertEqual(env.polarity, "question")
        self.assertTrue(env.was_capitalized)
        self.assertEqual(
            reattach_envelope(env, "what's up?", target_lang="en"),
            "  Haha, What's up? 😂🔥  ",
        )
        self.assertEqual(
            reattach_envelope(env, "¿cómo estás?", target_lang="es"),
            "  Haha, ¿Cómo estás? 😂🔥  ",
        )

    def test_standalone_laughter_not_stripped(self) -> None:
        import unicodedata

        for tok in ("haha", "lol", "jajaja", "ㅋㅋ", "555", "mdr"):
            env = normalize_for_lookup(tok, "en")
            self.assertEqual(env.leading_laughter, "", msg=tok)
            self.assertEqual(env.core_norm, unicodedata.normalize("NFKC", tok).lower(), msg=tok)

    def test_turkish_and_azerbaijani_case_rules(self) -> None:
        self.assertEqual(locale_lower("İYİ IŞIK", "tr"), "iyi ışık")
        self.assertEqual(locale_lower("İSTANBUL", "az"), "istanbul")
        self.assertEqual(locale_lower("I AM", "en"), "i am")
        env = normalize_for_lookup("IŞIK", "tr")
        self.assertEqual(env.core_norm, "ışık")
        self.assertEqual(reattach_envelope(env, "ışık", target_lang="tr"), "Işık")
        env2 = normalize_for_lookup("İYİ", "tr")
        self.assertEqual(reattach_envelope(env2, "iyi", target_lang="tr"), "İyi")

    def test_script_folding_arabic_greek_hebrew(self) -> None:
        self.assertEqual(fold_script("مَرْحَبًا"), "مرحبا")
        self.assertEqual(fold_script("أإآـــلى"), "ااالي")
        self.assertEqual(fold_script("γεια σας"), "γεια σασ")
        self.assertEqual(fold_script("שָׁלוֹם"), "שלום")

    def test_elongation_and_accent_folding(self) -> None:
        self.assertEqual(elongation_candidates("noooo"), ["noooo", "noo", "no"])
        self.assertEqual(elongation_candidates("goooood"), ["goooood", "good", "god"])
        self.assertEqual(elongation_candidates("555"), ["555"])
        self.assertEqual(fold_accents("qué onda"), "que onda")
        self.assertEqual(fold_accents("c'est génial"), "c'est genial")

    def test_zwj_and_keycap_emoji_peeling(self) -> None:
        env = normalize_for_lookup("love you 👨‍👩‍👧‍👦❤️", "en")
        self.assertEqual(env.core_norm, "love you")
        self.assertEqual(env.trailing_emoji, " 👨‍👩‍👧‍👦❤️")
        env_keycap = normalize_for_lookup("top 1️⃣", "en")
        self.assertEqual(env_keycap.core_norm, "top")
        self.assertEqual(env_keycap.trailing_emoji, " 1️⃣")


class TestVsl1BinaryFormat(unittest.TestCase):
    def test_struct_sizes_and_header(self) -> None:
        self.assertEqual(HEADER_STRUCT.size, 64)
        self.assertEqual(RECORD_STRUCT.size, 36)
        raw = encode_vsl1("es", [], [], [])
        self.assertEqual(len(raw), VSL1_HEADER_SIZE)
        self.assertEqual(raw[:4], VSL1_MAGIC)
        pack = Vsl1Pack(raw)
        self.assertEqual(pack.lang, "es")
        self.assertEqual(pack.sec1_count, 0)

    def test_roundtrip_dedup_and_accent_fold_safety(self) -> None:
        sec1 = [
            Vsl1EntryInput(
                key="qué onda",
                primary="what's up",
                canon="cómo estás",
                gloss="lit. what wave",
                entry_flags=make_entry_flags(accent_fold_safe=True, register="slang"),
            ),
            # Marked safe, BUT exact "esta" exists -> MUST NOT emit colliding alias!
            Vsl1EntryInput(
                key="está",
                primary="it is",
                canon="está",
                entry_flags=make_entry_flags(accent_fold_safe=True, register="casual"),
            ),
            Vsl1EntryInput(
                key="esta",
                primary="this (fem.)",
                canon="esta",
                entry_flags=make_entry_flags(register="casual"),
            ),
            # NOT marked safe -> MUST NOT emit alias!
            Vsl1EntryInput(
                key="sí señor",
                primary="yes sir",
                canon="sí señor",
                entry_flags=make_entry_flags(accent_fold_safe=False, register="polite"),
            ),
            # Two distinct keys folding to "cafe" -> MUST NOT emit colliding alias!
            Vsl1EntryInput(
                key="café",
                primary="coffee",
                canon="café",
                entry_flags=make_entry_flags(accent_fold_safe=True),
            ),
            Vsl1EntryInput(
                key="cafè",
                primary="coffee alt",
                canon="cafè",
                entry_flags=make_entry_flags(accent_fold_safe=True),
            ),
        ]
        # Shared identical string "what's up" across sec1 and sec3 tests string pool dedup.
        sec3 = [
            Vsl1EntryInput(key="sup", primary="what's up", canon="", entry_flags=make_entry_flags()),
        ]
        raw = encode_vsl1("es", sec1, [], sec3)
        pack = Vsl1Pack(raw)

        # Only "que onda" should have been added as a folded alias (6 base + 1 alias = 7).
        self.assertEqual(pack.sec1_count, 7)
        alias = pack.lookup_exact(1, "que onda")
        self.assertIsNotNone(alias)
        assert alias is not None
        self.assertTrue(alias.is_folded_alias)
        self.assertEqual(alias.primary, "what's up")

        # Exact "esta" MUST remain untouched.
        esta = pack.lookup_exact(1, "esta")
        self.assertIsNotNone(esta)
        assert esta is not None
        self.assertFalse(esta.is_folded_alias)
        self.assertEqual(esta.primary, "this (fem.)")

        # Non-safe "si senor" and ambiguous "cafe" MUST NOT exist.
        self.assertIsNone(pack.lookup_exact(1, "si senor"))
        self.assertIsNone(pack.lookup_exact(1, "cafe"))

        # Verify pool dedup: "what's up" appears once in string pool.
        pool_bytes = raw[VSL1_HEADER_SIZE + (7 + 1) * VSL1_RECORD_SIZE :]
        self.assertEqual(pool_bytes.count(b"what's up"), 1)

    def test_crc32_corruption_rejection(self) -> None:
        raw = encode_vsl1(
            "fr",
            [Vsl1EntryInput(key="mdr", primary="lol", canon="mort de rire", entry_flags=make_entry_flags())],
            [],
            [],
        )
        for flip_pos in (VSL1_HEADER_SIZE, VSL1_HEADER_SIZE + 10, len(raw) - 1):
            corrupted = bytearray(raw)
            corrupted[flip_pos] ^= 0x01
            with self.assertRaisesRegex(ValueError, "CRC32"):
                Vsl1Pack(bytes(corrupted))

        bad_magic = b"NOPE" + raw[4:]
        with self.assertRaisesRegex(ValueError, "magic"):
            Vsl1Pack(bad_magic)

    def test_hash_collision_binary_search_exact_byte_compare(self) -> None:
        # Force two distinct keys to collide in FNV-1a bucket via mocked hash function.
        def colliding_hash(data: bytes) -> int:
            return 0x1234567890ABCDEF

        with (
            mock.patch("scripts.slang_normalizer.fnv1a_64", side_effect=colliding_hash),
            mock.patch("scripts.slang_normalizer.fnv1a_64_str", return_value=0x1234567890ABCDEF),
        ):
            entries = [
                Vsl1EntryInput(key="alpha", primary="first", entry_flags=make_entry_flags()),
                Vsl1EntryInput(key="beta", primary="second", entry_flags=make_entry_flags()),
                Vsl1EntryInput(key="gamma", primary="third", entry_flags=make_entry_flags()),
            ]
            raw = encode_vsl1("en", entries, [], [])
            pack = Vsl1Pack(raw)
            self.assertEqual(pack.lookup_exact(1, "alpha").primary, "first")  # type: ignore[union-attr]
            self.assertEqual(pack.lookup_exact(1, "beta").primary, "second")  # type: ignore[union-attr]
            self.assertEqual(pack.lookup_exact(1, "gamma").primary, "third")  # type: ignore[union-attr]
            self.assertIsNone(pack.lookup_exact(1, "delta"))

    def test_clause_opener_only_sec2_semantics(self) -> None:
        raw = encode_vsl1(
            "es",
            [],
            [
                Vsl1EntryInput(
                    key="oye",
                    primary="disculpa",
                    canon="disculpa",
                    entry_flags=make_entry_flags(clause_opener_only=True, register="casual"),
                )
            ],
            [],
        )
        pack = Vsl1Pack(raw)
        rewritten_start, m1 = pack.apply_shorthand_rewrites("oye, vamos ya", lang="es")
        self.assertEqual(rewritten_start, "disculpa, vamos ya")
        self.assertEqual(len(m1), 1)
        # Must NOT rewrite mid-sentence!
        rewritten_mid, m2 = pack.apply_shorthand_rewrites("él no oye nada", lang="es")
        self.assertEqual(rewritten_mid, "él no oye nada")
        self.assertEqual(m2, [])

    def test_url_hostname_email_boundary_protection(self) -> None:
        raw = encode_vsl1(
            "fr",
            [],
            [
                Vsl1EntryInput(key="tkt", primary="ne t'inquiète pas", canon="ne t'inquiète pas"),
                Vsl1EntryInput(key="mdr", primary="mort de rire", canon="mort de rire"),
                Vsl1EntryInput(key="ntp", primary="no te preocupes", canon="no te preocupes"),
                Vsl1EntryInput(key="tkm", primary="te quiero mucho", canon="te quiero mucho"),
                Vsl1EntryInput(key="idk", primary="i don't know", canon="i don't know"),
                Vsl1EntryInput(key="tbh", primary="to be honest", canon="to be honest"),
                Vsl1EntryInput(key="brb", primary="be right back", canon="be right back"),
                Vsl1EntryInput(key="mfg", primary="mit freundlichen grüßen", canon="mit freundlichen grüßen"),
            ],
            [],
        )
        pack = Vsl1Pack(raw)
        # Must NOT rewrite inside URLs, hostnames, paths, or emails
        for sent in (
            "Revisa pool.ntp.org por favor",
            "Regarde www.mdr.de merci",
            "Visit www.idk.com or www.tbh.org",
            "Check https://app.brb.io/status",
            "Schau auf www.mfg.de vorbei",
            "Écris à info@tkt.fr merci",
        ):
            rewritten, matches = pack.apply_shorthand_rewrites(sent, lang="fr")
            self.assertEqual(rewritten, sent, msg=sent)
            self.assertEqual(matches, [], msg=sent)

        # Normal sentence punctuation MUST still rewrite cleanly
        self.assertEqual(pack.apply_shorthand_rewrites("tkt. j'arrive", lang="fr")[0], "ne t'inquiète pas. j'arrive")
        self.assertEqual(pack.apply_shorthand_rewrites("ntp, nos vemos mañana", lang="fr")[0], "no te preocupes, nos vemos mañana")
        self.assertEqual(pack.apply_shorthand_rewrites("ntp!", lang="fr")[0], "no te preocupes!")
        self.assertEqual(pack.apply_shorthand_rewrites("tkm.", lang="fr")[0], "te quiero mucho.")


class TestBuildSafetyGatesAndGoldenVectors(unittest.TestCase):
    def _base_source(self, lang: str = "es") -> dict:
        return {
            "lang": lang,
            "language_name": "Spanish",
            "sources_checked": ["https://www.rae.es/"],
            "whole_utterances": [
                {"key": "no mames", "primary": "no way", "canon": "no puede ser", "register": "slang"},
            ],
            "shorthand_rewrites": [
                {"key": "ntp", "primary": "no te preocupes", "canon": "no te preocupes", "register": "internet"},
            ],
            "en_to_local": [
                {"key": "my bad", "primary": "mala mía", "register": "casual"},
            ],
        }

    def test_rejects_banned_sec2_words_and_short_keys(self) -> None:
        for bad in (
            "cap", "bet", "fire", "dead", "cool", "padre", "vale", "grave",
            "chaud", "krass", "a", "the",
            # Units, tech/UI acronyms, bare numbers, and mixed English words
            "kb", "mb", "tb", "cm", "mm", "hz", "pm", "ft", "mt", "kv",
            "lg", "cc", "pr", "pb", "tt", "org", "cv", "app", "abs", "qr",
            "ga", "dc", "toy", "map", "nap", "lap", "fab", "mst",
            "88", "99", "520", "555", "666", "886", "1314", "2333",
        ):
            src = self._base_source("es")
            src["shorthand_rewrites"].append({"key": bad, "primary": "replacement"})
            with self.assertRaises(ValueError, msg=f"Should reject Sec 2 key {bad!r}"):
                BUILD_MOD.compile_source_dict(src, strict=True)

    def test_rejects_slash_alternatives_in_sec2_strict(self) -> None:
        src = self._base_source("ms")
        src["shorthand_rewrites"].append(
            {"key": "huhu", "canonical": "sedih / aduh", "primary": "sedih / aduh"}
        )
        with self.assertRaisesRegex(ValueError, "slash alternative"):
            BUILD_MOD.compile_source_dict(src, strict=True)

    def test_real_sources_negative_corpus_and_no_cyrillic_vi_folded_aliases(self) -> None:
        # Verify units, tech acronyms, bare numbers, mixed English words, and formal ta/hi
        # produce ZERO Sec 1 / Sec 2 false positives on the real compiled repo sources.
        required_langs = [
            "de", "fr", "es", "id", "ms", "ro", "pt", "it", "nl", "pl",
            "tr", "sq", "vi", "ht", "zh", "ta", "hi", "fi", "hu", "lt",
            "is", "ga", "th",
        ]
        neg_langs = {lang for lang, _ in BUILD_MOD.NEGATIVE_CORPUS}
        for lang in required_langs:
            self.assertIn(lang, neg_langs, msg=f"Missing NEGATIVE_CORPUS coverage for {lang}")
            src = json.loads((ROOT / f"data/slang/sources/{lang}.json").read_text(encoding="utf-8"))
            _raw, pack, _meta = BUILD_MOD.compile_source_dict(src, strict=True)
            self.assertEqual(BUILD_MOD.validate_negative_corpus(pack, lang), [], msg=lang)
            # Zero slash leaks in any Sec 2 record
            for rec in pack.iter_section(2):
                self.assertNotIn(" / ", rec.primary, msg=f"{lang}:{rec.key}")
                self.assertNotIn(" / ", rec.canon, msg=f"{lang}:{rec.key}")

        # Verify zh standalone numeric slang works in Sec 1 while never firing in Sec 2!
        zh_src = json.loads((ROOT / "data/slang/sources/zh.json").read_text(encoding="utf-8"))
        _raw, zh_pack, _meta = BUILD_MOD.compile_source_dict(zh_src, strict=True)
        self.assertIsNotNone(zh_pack.lookup_utterance("520", section=1, lang="zh"))
        self.assertIsNotNone(zh_pack.lookup_utterance("88", section=1, lang="zh"))
        self.assertEqual(zh_pack.apply_shorthand_rewrites("我有 99 个苹果。", lang="zh")[1], [])
        self.assertEqual(zh_pack.apply_shorthand_rewrites("价格 88 元。", lang="zh")[1], [])

        # Verify Cyrillic (ru, uk, be, bg, mk, sr) and Vietnamese (vi) emit zero folded aliases!
        for lang in ("ru", "uk", "be", "bg", "mk", "sr", "vi"):
            src = json.loads((ROOT / f"data/slang/sources/{lang}.json").read_text(encoding="utf-8"))
            _raw, pack, _meta = BUILD_MOD.compile_source_dict(src, strict=True)
            folded = [r.key for r in pack.iter_section(1) if r.is_folded_alias]
            self.assertEqual(folded, [], msg=f"{lang} should emit 0 folded aliases, got {len(folded)}")

    def test_rejects_missing_sources_checked(self) -> None:
        src = self._base_source("es")
        src["sources_checked"] = []
        with self.assertRaisesRegex(ValueError, "sources_checked"):
            BUILD_MOD.compile_source_dict(src, strict=True)

    def test_negative_corpus_catches_sec1_false_positive(self) -> None:
        self.assertGreaterEqual(len(BUILD_MOD.NEGATIVE_CORPUS), 60)
        src = self._base_source("es")
        src["whole_utterances"].append(
            {"key": "mi padre está aquí", "primary": "wrong match", "canon": "wrong"}
        )
        with self.assertRaisesRegex(ValueError, "Negative-corpus FP gate"):
            BUILD_MOD.compile_source_dict(src, strict=True)

    def test_slash_primary_and_canon_cleanup(self) -> None:
        src = self._base_source("es")
        src["whole_utterances"].extend(
            [
                {
                    "key": "tranqui",
                    "primary": "don't worry / no worries",
                    "canon": "tranquilo / no pasa nada",
                    "gloss": "chill reassurance",
                },
                {
                    "key": "qué guay",
                    "primary": "super neat / very cool",
                    "canon": "qué genial / qué bien",
                    "gloss": "very cool",
                },
                {
                    "key": "otra vez",
                    "primary": "not canonical / no way!",
                    "canon": "de nuevo",
                    "gloss": "surprise",
                },
            ]
        )
        _raw, pack, _meta = BUILD_MOD.compile_source_dict(src, strict=True)
        r1 = pack.lookup_exact(1, "tranqui")
        assert r1 is not None
        self.assertEqual(r1.primary, "no worries")
        self.assertEqual(r1.canon, "tranquilo")
        self.assertIn("don't worry", r1.gloss)
        self.assertNotIn(" / ", r1.primary)
        self.assertNotIn(" / ", r1.canon)

        r2 = pack.lookup_exact(1, "qué guay")
        assert r2 is not None
        self.assertEqual(r2.primary, "super neat")
        self.assertEqual(r2.canon, "qué genial")
        # "very cool" is already in gloss, must not be duplicated
        self.assertEqual(r2.gloss, "very cool")

        r3 = pack.lookup_exact(1, "otra vez")
        assert r3 is not None
        self.assertEqual(r3.primary, "no way!")
        self.assertIn("not canonical", r3.gloss)

    def test_explicit_polarity_override_strips_stale_punct(self) -> None:
        src = self._base_source("es")
        src["whole_utterances"].extend(
            [
                {"key": "en serio?", "primary": "serious", "canon": "en serio", "polarity": "neutral"},
                {"key": "ya basta?", "primary": "enough!", "canon": "basta", "polarity": "exclamation"},
                {"key": "seguro!", "primary": "sure?", "canon": "seguro", "polarity": "question"},
            ]
        )
        _raw, pack, _meta = BUILD_MOD.compile_source_dict(src, strict=True)
        self.assertIsNotNone(pack.lookup_exact(1, "en serio"))
        self.assertIsNone(pack.lookup_exact(1, "en serio?"))
        self.assertIsNotNone(pack.lookup_exact(1, "ya basta!"))
        self.assertIsNone(pack.lookup_exact(1, "ya basta?"))
        self.assertIsNone(pack.lookup_exact(1, "ya basta?!"))
        self.assertIsNotNone(pack.lookup_exact(1, "seguro?"))
        self.assertIsNone(pack.lookup_exact(1, "seguro!"))

    def test_publish_verify_live_standalone(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            tmp_path = Path(tmp)
            src_dir = tmp_path / "sources"
            out_dir = tmp_path / "dist"
            src_dir.mkdir()
            (src_dir / "es.json").write_text(json.dumps(self._base_source("es")), encoding="utf-8")
            cat_out = tmp_path / "catalog.json"
            vec_out = tmp_path / "vectors.json"
            subprocess.run(
                [
                    sys.executable,
                    str(ROOT / "scripts/build-slang-packs.py"),
                    "--sources-dir",
                    str(src_dir),
                    "--out-dir",
                    str(out_dir),
                    "--catalog-out",
                    str(cat_out),
                    "--vectors-out",
                    str(vec_out),
                    "--strict",
                ],
                capture_output=True,
                text=True,
                check=True,
            )
            fake_cfg = BunnyVoicesConfig(
                storage_zone="test-zone",
                storage_password="fake-password",
                cdn_base_url="https://voices.mambovipi.app",
            )
            with (
                mock.patch.object(PUBLISH_MOD.BunnyVoicesConfig, "from_env_file", return_value=fake_cfg),
                mock.patch.object(PUBLISH_MOD, "upload_slang_cdn", return_value={"dry_run": True}) as m_up,
                mock.patch.object(PUBLISH_MOD, "verify_live_cdn", return_value={"catalog_status": 200}) as m_ver,
                mock.patch.object(
                    sys,
                    "argv",
                    [
                        "publish-slang-cdn.py",
                        "--dist-dir",
                        str(out_dir),
                        "--catalog",
                        str(cat_out),
                        "--stage-dir",
                        str(tmp_path / "stage"),
                        "--verify-live",
                    ],
                ),
            ):
                rc = PUBLISH_MOD.main()
            self.assertEqual(rc, 0)
            m_up.assert_called_once()
            self.assertTrue(m_up.call_args.kwargs["dry_run"])
            m_ver.assert_called_once()

    def test_cli_build_and_dry_run_publisher(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            tmp_path = Path(tmp)
            src_dir = tmp_path / "sources"
            out_dir = tmp_path / "dist"
            stage_dir = tmp_path / "stage"
            src_dir.mkdir()
            (src_dir / "es.json").write_text(json.dumps(self._base_source("es")), encoding="utf-8")
            cat_out = tmp_path / "catalog.json"
            vec_out = tmp_path / "vectors.json"

            proc = subprocess.run(
                [
                    sys.executable,
                    str(ROOT / "scripts/build-slang-packs.py"),
                    "--sources-dir",
                    str(src_dir),
                    "--out-dir",
                    str(out_dir),
                    "--catalog-out",
                    str(cat_out),
                    "--vectors-out",
                    str(vec_out),
                    "--strict",
                ],
                capture_output=True,
                text=True,
                check=True,
            )
            self.assertIn("[catalog] wrote 1 packs", proc.stdout)
            self.assertTrue((out_dir / "slang-es-v1.vsl1").is_file())
            self.assertTrue((out_dir / "slang-es-v1.vsl1.gz").is_file())

            catalog = PUBLISH_MOD.stage_slang_packs(out_dir, cat_out, stage_dir)
            self.assertEqual(catalog["pack_count"], 1)

            cfg = BunnyVoicesConfig(
                storage_zone="test-zone",
                storage_password="fake-password",
                cdn_base_url="https://voices.mambovipi.app",
            )
            calls: list[tuple[str, str]] = []

            def fake_transport(method: str, url: str, headers: dict, body: bytes | None, timeout: float):
                calls.append((method, url))
                if method == "GET":
                    return 404, b""
                return 201, b""

            dry = PUBLISH_MOD.upload_slang_cdn(stage_dir, catalog, cfg, dry_run=True, transport=fake_transport)
            self.assertTrue(dry["dry_run"])
            self.assertEqual(dry["to_upload"], 1)
            self.assertTrue(all(p.startswith("slang-v1/") for p in dry["planned_paths"]))

            # Guard rejects any path outside slang-v1/
            with self.assertRaisesRegex(ValueError, "outside slang-v1/"):
                PUBLISH_MOD._assert_slang_prefix("grammar-v1/es/foo.sqlite.gz")
            with self.assertRaisesRegex(ValueError, "outside slang-v1/"):
                PUBLISH_MOD._assert_slang_prefix("v1/es/foo.vpack")

    def test_repo_golden_vectors_file_valid(self) -> None:
        vec_path = ROOT / "qa/protocol/slang-norm-vectors-v1.json"
        self.assertTrue(vec_path.is_file(), f"Missing {vec_path}")
        doc = json.loads(vec_path.read_text(encoding="utf-8"))
        self.assertEqual(doc["schema"], "vipi-slang-norm-vectors-1")
        self.assertGreaterEqual(len(doc["normalization_vectors"]), 40)

        for fv in doc["fnv1a_64_vectors"]:
            self.assertEqual(f"0x{fnv1a_64_str(fv['input']):016x}", fv["fnv1a_64_hex"])

        for nv in doc["normalization_vectors"]:
            env = normalize_for_lookup(nv["input"], nv["lang"])
            self.assertEqual(env.leading_ws, nv["leading_ws"], msg=nv["id"])
            self.assertEqual(env.trailing_ws, nv["trailing_ws"], msg=nv["id"])
            self.assertEqual(env.leading_laughter, nv["leading_laughter"], msg=nv["id"])
            self.assertEqual(env.leading_punct, nv["leading_punct"], msg=nv["id"])
            self.assertEqual(env.core_norm, nv["core_norm"], msg=nv["id"])
            self.assertEqual(env.trailing_punct, nv["trailing_punct"], msg=nv["id"])
            self.assertEqual(env.trailing_emoji, nv["trailing_emoji"], msg=nv["id"])
            self.assertEqual(env.polarity, nv["polarity"], msg=nv["id"])
            self.assertEqual(env.was_capitalized, nv["was_capitalized"], msg=nv["id"])
            self.assertEqual(f"0x{fnv1a_64_str(env.core_norm):016x}", nv["fnv1a_64_core_hex"], msg=nv["id"])

        packs: dict[str, Vsl1Pack] = {}
        for lang, pinfo in doc["packs"].items():
            raw = base64.b64decode(pinfo["base64"])
            self.assertEqual(len(raw), pinfo["raw_bytes"])
            self.assertEqual(hashlib.sha256(raw).hexdigest(), pinfo["raw_sha256"])
            pack = Vsl1Pack(raw)
            self.assertEqual(f"0x{pack.payload_crc32:08x}", pinfo["payload_crc32"])
            self.assertEqual(pack.sec1_count, pinfo["sec1_count"])
            self.assertEqual(pack.sec2_count, pinfo["sec2_count"])
            self.assertEqual(pack.sec3_count, pinfo["sec3_count"])
            packs[lang] = pack

        for case in doc["pipeline_cases"]:
            kind = case["kind"]
            src_lang = case["source_lang"]
            tgt_lang = case["target_lang"]
            inp = case["input"]
            expected = case["expected"]

            if kind == "sec1_direct":
                hit = packs[src_lang].lookup_utterance(inp, section=1, lang=src_lang)
                actual = reattach_envelope(hit[1], hit[0].primary, target_lang=tgt_lang) if hit else None
            elif kind == "two_hop_sec1_sec3":
                hit = packs[src_lang].lookup_utterance(inp, section=1, lang=src_lang)
                if hit is None:
                    actual = None
                else:
                    en_env = normalize_for_lookup(hit[0].primary, "en")
                    tgt_rec = packs[tgt_lang].lookup_with_stages(3, en_env)
                    actual = (
                        reattach_envelope(hit[1], tgt_rec.primary, target_lang=tgt_lang) if tgt_rec else None
                    )
            elif kind == "sec3_direct":
                hit = packs[tgt_lang].lookup_utterance(inp, section=3, lang="en")
                actual = reattach_envelope(hit[1], hit[0].primary, target_lang=tgt_lang) if hit else None
            elif kind == "sec2_rewrite":
                actual, matched = packs[src_lang].apply_shorthand_rewrites(inp, lang=src_lang)
                if expected is None:
                    self.assertEqual(matched, [], msg=case["id"])
                    self.assertEqual(actual, inp, msg=case["id"])
                    continue
                self.assertTrue(matched, msg=case["id"])
            else:
                self.fail(f"Unknown pipeline case kind: {kind}")

            self.assertEqual(actual, expected, msg=case["id"])

    def test_canonical_en_5000_v2_corpus_invariants(self) -> None:
        v2_path = ROOT / "data/slang/canonical_en_phrases_5000_v2.json"
        v1_path = ROOT / "data/slang/canonical_en_intents_v1.json"
        self.assertTrue(v2_path.is_file(), f"Missing {v2_path}")
        v2 = json.loads(v2_path.read_text(encoding="utf-8"))
        v1 = json.loads(v1_path.read_text(encoding="utf-8"))

        phrases = v2["phrases"]
        self.assertEqual(v2["phrase_count"], 5000)
        self.assertEqual(len(phrases), 5000)
        keys = [p["norm_key"] for p in phrases]
        self.assertEqual(len(set(keys)), 5000, "Duplicate normalized keys in 5000-phrase corpus")

        # Every v1 canonical intent must still be preserved in v2
        v2_key_set = set(keys)
        for item in v1["intents"]:
            env = normalize_for_lookup(item["en"], "en")
            pol = item.get("polarity") or env.polarity
            expected_key = (
                env.core_norm + "?"
                if pol == "question"
                else (env.core_norm + "!" if pol == "exclamation" else env.core_norm)
            )
            self.assertIn(expected_key, v2_key_set, msg=f"Missing v1 intent {item['en']!r}")

        # Strict length / token bounds & zero overlap with English negative corpus
        neg_en = {
            normalize_for_lookup(sent, "en").core_norm
            for lang, sent in BUILD_MOD.NEGATIVE_CORPUS
            if lang == "en"
        }
        for p in phrases:
            bare = p["norm_key"].rstrip("?!")
            self.assertGreaterEqual(len(bare.split()), 1)
            self.assertLessEqual(len(bare.split()), 6, msg=p["en"])
            self.assertLessEqual(len(p["norm_key"]), 64, msg=p["en"])
            self.assertNotIn(bare, neg_en, msg=p["en"])

    def test_5000_entry_vsl1_pack_and_non_latin_accent_fold_safety(self) -> None:
        # Verify 5,000-entry section encodes/decodes cleanly with uint32 offsets and < 1 MB size.
        sec1 = [
            Vsl1EntryInput(
                key=f"எப்படி இருக்க {i}",
                primary=f"how are you {i}",
                canon=f"எப்படி இருக்க {i}",
                entry_flags=make_entry_flags(accent_fold_safe=False, register="casual"),
            )
            for i in range(5000)
        ]
        sec3 = [
            Vsl1EntryInput(
                key=f"how are you {i}",
                primary=f"எப்படி இருக்க {i}",
                entry_flags=make_entry_flags(accent_fold_safe=False, register="casual"),
            )
            for i in range(5000)
        ]
        raw = encode_vsl1("ta", sec1, [], sec3)
        self.assertLess(len(raw), 1_000_000)
        pack = Vsl1Pack(raw)
        # No corrupted Tamil pulli-stripped aliases should be emitted when accent_fold_safe=False!
        self.assertEqual(pack.sec1_count, 5000)
        self.assertEqual(pack.sec3_count, 5000)
        for probe in (0, 1234, 2500, 4999):
            hit1 = pack.lookup_exact(1, f"எப்படி இருக்க {probe}")
            self.assertIsNotNone(hit1)
            assert hit1 is not None
            self.assertEqual(hit1.primary, f"how are you {probe}")
            hit3 = pack.lookup_exact(3, f"how are you {probe}")
            self.assertIsNotNone(hit3)
            assert hit3 is not None
            self.assertEqual(hit3.primary, f"எப்படி இருக்க {probe}")


if __name__ == "__main__":
    unittest.main(verbosity=2)
