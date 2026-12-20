"""Unit tests for the VIPIHST1 history backup reference codec against vectors.json."""

import copy
import hashlib
import json
import pathlib
import struct
import sys
import unicodedata
import unittest

from cryptography.exceptions import InvalidTag

BACKUP_DIR = pathlib.Path(__file__).resolve().parent
if str(BACKUP_DIR) not in sys.path:
    sys.path.insert(0, str(BACKUP_DIR))

import history_v1  # noqa: E402


class HistoryBackupV1Test(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls.fixture = json.loads((BACKUP_DIR / "vectors.json").read_text("utf-8"))
        cls.account = cls.fixture["records"][0]["account_id"]

    def test_golden_vectors_and_native_interchange_files(self) -> None:
        expected_records = self.fixture["records"]
        for vector in self.fixture["vectors"]:
            blob = (BACKUP_DIR / vector["file"]).read_bytes()
            self.assertEqual(len(blob), vector["bytes"])
            self.assertEqual(hashlib.sha256(blob).hexdigest(), vector["sha256"])
            salt = bytes.fromhex(vector["salt_hex"])
            self.assertEqual(
                history_v1.key(vector["password"], salt).hex(),
                vector["derived_key_hex"],
            )
            self.assertEqual(
                history_v1.decode(blob, vector["password"], self.account),
                expected_records,
            )
            self.assertEqual(
                history_v1.decode(
                    blob,
                    unicodedata.normalize("NFD", vector["nfd_password"]),
                    self.account,
                ),
                expected_records,
            )
            reencoded = history_v1.encode(
                expected_records,
                vector["password"],
                salt,
                bytes.fromhex(vector["nonce_prefix_hex"]),
            )
            self.assertEqual(reencoded, blob)

        unicode_vector = next(
            v for v in self.fixture["vectors"] if v["file"] == "unicode.vipihistory"
        )
        for native_file in (
            "android-history-v1.vipihistory",
            "ios-history-v1.vipihistory",
        ):
            provenance = json.loads(
                (
                    BACKUP_DIR / native_file.replace(".vipihistory", ".provenance.json")
                ).read_text("utf-8")
            )
            blob = (BACKUP_DIR / native_file).read_bytes()
            self.assertEqual(len(blob), provenance["bytes"])
            self.assertEqual(hashlib.sha256(blob).hexdigest(), provenance["sha256"])
            decoded = history_v1.decode(blob, unicode_vector["password"], self.account)
            if native_file == "ios-history-v1.vipihistory":
                self.assertEqual(decoded, expected_records)
            else:
                self.assertEqual(decoded[1:], expected_records[1:])
                self.assertEqual(
                    {k: v for k, v in decoded[0].items() if k != "created_at_ms"},
                    {
                        k: v
                        for k, v in expected_records[0].items()
                        if k != "created_at_ms"
                    },
                )
                self.assertEqual(decoded[0]["created_at_ms"], 1794090476583)

    def test_negative_cases_rejected(self) -> None:
        vector = self.fixture["vectors"][1]
        password = vector["password"]
        blob = (BACKUP_DIR / vector["file"]).read_bytes()
        end_len = len(history_v1.json_bytes(self.fixture["records"][-1]))
        invalid = {
            "truncated_footer": (blob[:-1], ValueError, "truncated_frame"),
            "missing_footer": (blob[: -end_len - 20], ValueError, "missing_footer"),
            "trailing_data": (blob + b"x", ValueError, "trailing_data"),
            "tampered_header": (
                blob[:28] + bytes([blob[28] ^ 1]) + blob[29:],
                InvalidTag,
                None,
            ),
            "tampered_ciphertext": (
                blob[:55] + bytes([blob[55] ^ 1]) + blob[56:],
                InvalidTag,
                None,
            ),
            "unsupported_iterations": (
                blob[:8] + struct.pack(">I", 1) + blob[12:],
                ValueError,
                "unsupported_format",
            ),
            "oversized_frame": (
                blob[:36]
                + struct.pack(">I", history_v1.MAX_PLAINTEXT + 17)
                + blob[40:],
                ValueError,
                "invalid_frame_size",
            ),
        }
        self.assertEqual(
            set(invalid) | {"wrong_password", "different_account"},
            set(self.fixture["negative_cases"]),
        )
        for name, (bad, exc_type, pattern) in invalid.items():
            with self.subTest(case=name):
                if pattern is not None:
                    with self.assertRaisesRegex(exc_type, pattern):
                        history_v1.decode(bad, password, self.account)
                else:
                    with self.assertRaises(exc_type):
                        history_v1.decode(bad, password, self.account)
        with self.assertRaises(InvalidTag):
            history_v1.decode(blob, "wrong password 2026", self.account)
        with self.assertRaisesRegex(ValueError, "different_account"):
            history_v1.decode(blob, password, self.fixture["records"][1]["id"])

    def test_boundary_cases_from_vectors_fixture(self) -> None:
        by_name = {c["name"]: c for c in self.fixture["boundary_cases"]["cases"]}

        # 1. BiDi marks (U+200E, U+200F) must be rejected in peer display_name.
        bidi_records = copy.deepcopy(self.fixture["records"])
        bidi_records[1] = by_name["peer_display_name_bidi_marks"]["record"]
        bidi_records[2]["peer_id"] = bidi_records[1]["id"]
        bidi_records[3]["peer_id"] = bidi_records[1]["id"]
        with self.assertRaisesRegex(ValueError, "invalid_display_name"):
            history_v1.validate_records(bidi_records, self.account)

        # 2. Blank display_name normalizes to None without mutating caller input.
        blank_case = by_name["peer_display_name_whitespace_only"]
        blank_records = copy.deepcopy(self.fixture["records"])
        blank_records[1] = copy.deepcopy(blank_case["record"])
        blank_records[2]["peer_id"] = blank_records[1]["id"]
        blank_records[3]["peer_id"] = blank_records[1]["id"]
        validated = history_v1.validate_records(blank_records, self.account)
        self.assertIsNone(validated[1]["display_name"])
        self.assertEqual(blank_records[1]["display_name"], "   ")
        self.assertEqual(
            blank_case["expected_normalized_display_name"],
            validated[1]["display_name"],
        )

        # 3-4. NBSP-only and NEL-only message text must be rejected.
        for case_name in ("message_text_nbsp_only", "message_text_nel_only"):
            with self.subTest(case=case_name):
                records = copy.deepcopy(self.fixture["records"])
                records[2] = by_name[case_name]["record"]
                with self.assertRaisesRegex(ValueError, "invalid_message_text"):
                    history_v1.validate_records(records, self.account)

    def test_zwnj_zwj_allowed_and_blank_optional_fields_round_trip(self) -> None:
        for display_name in ("می\u200cخواهم", "Family 👨‍👩‍👧‍👦"):
            with self.subTest(display_name=display_name):
                records = copy.deepcopy(self.fixture["records"])
                records[1]["display_name"] = display_name
                validated = history_v1.validate_records(records, self.account)
                self.assertEqual(validated[1]["display_name"], display_name)

        disallowed_chars = (
            "\u2066",  # LRI
            "\u2067",  # RLI
            "\u2068",  # FSI
            "\u2069",  # PDI
            "\u202a",  # LRE
            "\u202b",  # RLE
            "\u202c",  # PDF
            "\u202d",  # LRO
            "\u202e",  # RLO
            "\u200e",  # LRM
            "\u200f",  # RLM
            "\u061c",  # ALM
            "\u200b",  # ZWSP
            "\ufeff",  # BOM / ZWNBSP
            "\u0085",  # NEL
            "\u009b",  # CSI
            "\u0007",  # BEL
        )
        for char in disallowed_chars:
            disallowed = f"a{char}b"
            with self.subTest(disallowed=repr(disallowed)):
                records = copy.deepcopy(self.fixture["records"])
                records[1]["display_name"] = disallowed
                with self.assertRaisesRegex(ValueError, "invalid_display_name"):
                    history_v1.validate_records(records, self.account)

        # Blank/NBSP/NEL username must be rejected (never coerced to None); only
        # display_name normalizes whitespace-only strings to None (A6/I6 align native).
        for bad_username in ("   ", " \u00a0\t ", "\u0085", ""):
            with self.subTest(bad_username=repr(bad_username)):
                records = copy.deepcopy(self.fixture["records"])
                records[1]["username"] = bad_username
                with self.assertRaisesRegex(ValueError, "invalid_username"):
                    history_v1.validate_records(records, self.account)

        # Whitespace-only display_name normalizes to None across encode/decode.
        for blank_name in ("   ", " \u00a0 ", "\u0085"):
            with self.subTest(blank_name=repr(blank_name)):
                records = copy.deepcopy(self.fixture["records"])
                records[1]["display_name"] = blank_name
                salt = bytes(range(16))
                prefix = bytes(range(160, 168))
                password = "correct horse vipi 2026"
                blob = history_v1.encode(records, password, salt, prefix)
                decoded = history_v1.decode(blob, password, self.account)
                self.assertEqual(decoded[1]["username"], "rafiki")
                self.assertIsNone(decoded[1]["display_name"])
                self.assertEqual(records[1]["display_name"], blank_name)

        # Non-string username/display_name still fail.
        bad_records = copy.deepcopy(self.fixture["records"])
        bad_records[1]["username"] = 123
        with self.assertRaisesRegex(ValueError, "invalid_username"):
            history_v1.validate_records(bad_records, self.account)
        bad_records = copy.deepcopy(self.fixture["records"])
        bad_records[1]["display_name"] = 123
        with self.assertRaisesRegex(ValueError, "invalid_display_name"):
            history_v1.validate_records(bad_records, self.account)


if __name__ == "__main__":
    unittest.main()
