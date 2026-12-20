#!/usr/bin/env python3
"""Check that source publication includes build inputs without retired catalogs."""

import pathlib
import runpy
import subprocess
import tempfile
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
MODULE = runpy.run_path(str(ROOT / "scripts/prepare-client-source.py"))
READINGS = runpy.run_path(str(ROOT / "scripts/check-client-reading-data.py"))


class SourceSelectionTest(unittest.TestCase):
    def test_retired_data_and_private_material_are_not_selected(self):
        selected = MODULE["selected_source"]
        for path in (
            "data/immersion/all-pair-source-catalog-001.json",
            "data/lexical/catalog.json",
            "data/lexical/en-es.sqlite.zlib",
            "data/examples/sentence-readings.json",
            "language-packs/accepted-local-source-003/manifest.json",
            "language-packs/expansion-starter-20261117-r02/packs/source.json",
            "backend/vipi/config.py",
            "release/receipt.json",
            ".git/config",
            "android/BUILDING.md",
            "ios/BUILDING.md",
            "android/app/src/androidTest/java/co/fallsoft/vipi/ProfileSnapshotCompareDeviceTest.kt",
            "qa/immersion/chinese-reading-upstream-r01/private-note.json",
        ):
            self.assertFalse(selected(path), path)

    def test_real_tree_keeps_readings_and_native_build_inputs(self):
        names = subprocess.check_output(
            ["git", "ls-tree", "-r", "--name-only", "HEAD"], cwd=ROOT, text=True
        ).splitlines()
        selected = {name for name in names if MODULE["selected_source"](name)}
        for path in (
            "android/app/build.gradle.kts",
            "ios/project.yml",
            "ios/Package.resolved",
            "ios/prepare-bergamot.py",
            "ios/prepare-onnxruntime.py",
            "ios/VipiBergamot/LICENSES.md",
            "data/readings/chinese-ordinary.json",
            "data/readings/chinese-reviewed-words.json",
            "data/tutorial/coffee-lesson.json",
            "data/translation/bergamot-v3-manifest.json",
            "data/translation/bergamot-ios-catalog-v1.json",
            "scripts/fetch-bergamot-packs.py",
            "scripts/export-marked-chinese-readings.mjs",
            "qa/immersion/chinese-reading-upstream-r01/pinyin-pro-3.29.5.tgz",
            "qa/immersion/chinese-reading-upstream-r01/LICENSE.upstream",
            "qa/backup/android-history-v1.vipihistory",
            "qa/immersion/speech.json",
            "scripts/build-android.sh",
            "scripts/prepare-ios-project.sh",
        ):
            self.assertIn(path, selected)
        for path in (
            "data/readings/arabic-vocalized.tsv.gz",
            "data/readings/arabic-vocalized.provenance.json",
            "data/readings/thai-reading.tsv.gz",
            "data/readings/thai-reading.provenance.json",
            "data/readings/persian-reading.tsv.gz",
            "data/readings/persian-reading.provenance.json",
            "data/readings/urdu-reading.tsv.gz",
            "data/readings/urdu-reading.provenance.json",
            "data/readings/hebrew-reading.tsv.gz",
            "data/readings/hebrew-reading.provenance.json",
            "scripts/build-arabic-reading-lexicon.py",
            "scripts/curate-reading-lexicons.py",
        ):
            self.assertTrue(MODULE["selected_source"](path), path)
            self.assertTrue((ROOT / path).is_file(), path)
        self.assertFalse(MODULE["selected_source"]("backend/"))
        self.assertFalse(MODULE["selected_source"]("backend/vipi/config.py"))
        self.assertFalse(
            any(name == "backend" or name.startswith("backend/") for name in selected)
        )
        protocol_vectors = sorted((ROOT / "qa/protocol").glob("*.json"))
        self.assertGreaterEqual(len(protocol_vectors), 7)
        for vector_path in protocol_vectors:
            rel = vector_path.relative_to(ROOT).as_posix()
            self.assertIn(rel, selected, rel)
            self.assertTrue(MODULE["selected_source"](rel), rel)
        self.assertFalse(
            any(
                name.startswith(
                    (
                        "data/immersion/",
                        "data/lexical/",
                        "data/examples/",
                        "language-packs/",
                        "vendor/cld2/",
                    )
                )
                for name in selected
            )
        )

    def test_runtime_readings_verify_without_any_translation_catalog(self):
        directory = ROOT / "data/readings"
        expected = READINGS["verify"](directory)
        with tempfile.TemporaryDirectory(prefix="vipi-reading-source-") as temporary:
            isolated = pathlib.Path(temporary)
            for name in (
                "chinese-ordinary.json",
                "chinese-ordinary.provenance.json",
                "arabic-vocalized.tsv.gz",
                "arabic-vocalized.provenance.json",
                "thai-reading.tsv.gz",
                "thai-reading.provenance.json",
                "persian-reading.tsv.gz",
                "persian-reading.provenance.json",
                "urdu-reading.tsv.gz",
                "urdu-reading.provenance.json",
                "hebrew-reading.tsv.gz",
                "hebrew-reading.provenance.json",
            ):
                (isolated / name).write_bytes((directory / name).read_bytes())
            self.assertEqual(READINGS["verify"](isolated), expected)
            raw = (isolated / "chinese-ordinary.json").read_bytes()
            (isolated / "chinese-ordinary.json").write_bytes(b" " + raw[1:])
            self.assertEqual(
                len(raw), (isolated / "chinese-ordinary.json").stat().st_size
            )
            with self.assertRaisesRegex(ValueError, "differs"):
                READINGS["verify"](isolated)
            (isolated / "chinese-ordinary.json").write_bytes(raw)
            ar_raw = (isolated / "arabic-vocalized.tsv.gz").read_bytes()
            (isolated / "arabic-vocalized.tsv.gz").write_bytes(
                bytes([ar_raw[0] ^ 0xFF]) + ar_raw[1:]
            )
            with self.assertRaisesRegex(ValueError, "differs"):
                READINGS["verify"](isolated)

    def test_export_path_safety_and_prefix_boundaries(self):
        for name in ("/private/key", "../key", "data/../key", "data\\key"):
            with self.assertRaises(ValueError):
                MODULE["safe_name"](name)
        self.assertFalse(MODULE["selected_source"]("android-private/key"))
        self.assertFalse(MODULE["selected_source"]("data/readings-private/key"))
        self.assertTrue(MODULE["excluded_source"]("data/immersion"))
        self.assertFalse(MODULE["excluded_source"]("data/immersion-extra"))

    def test_old_release_cannot_be_exported_without_its_required_catalogs(self):
        old_android = 'from("../../data/immersion/catalog.json")'
        old_ios = "resources: [../data/readings/chinese-ordinary.json, ../data/immersion/catalog.json]"
        with self.assertRaisesRegex(ValueError, "retired translation resources"):
            MODULE["verify_provider_build_inputs"](old_android, old_ios)

    def test_symlink_preflight_rejects_selection_symlinks_and_skips_build_outputs(self):
        reject_symlinks = MODULE["reject_symlinks_in_selection"]
        reject_symlinks(ROOT)
        with tempfile.TemporaryDirectory(prefix="vipi-symlink-check-") as temporary:
            staging = pathlib.Path(temporary)
            (staging / "ios").mkdir()
            (staging / "qa/protocol").mkdir(parents=True)
            (staging / "android/app/build/outputs").mkdir(parents=True)
            target = staging / "real.txt"
            target.write_text("ok", encoding="utf-8")
            # Build output internals may hold Gradle/CMake symlinks.
            (staging / "android/app/build/outputs/out.so").symlink_to(target)
            # Excluded paths are not exported.
            (staging / "ios/BUILDING.md").symlink_to(target)
            reject_symlinks(staging)

            # Symlinked source file fails.
            bad_file = staging / "ios/link.swift"
            bad_file.symlink_to(target)
            with self.assertRaisesRegex(ValueError, "ios/link.swift"):
                reject_symlinks(staging)
            bad_file.unlink()

            # Symlinked directory named like a skipped dir still fails.
            bad_dir = staging / "ios/build"
            bad_dir.symlink_to(staging / "qa")
            with self.assertRaisesRegex(ValueError, "ios/build"):
                reject_symlinks(staging)
            bad_dir.unlink()

            # Symlinked intermediate parent of an explicit file fails.
            (staging / "qa/protocol").rmdir()
            (staging / "qa/protocol").symlink_to(staging / "ios")
            with self.assertRaisesRegex(ValueError, "qa/protocol"):
                reject_symlinks(staging)
            (staging / "qa/protocol").unlink()
            (staging / "qa/protocol").mkdir()

            # Excluded subtree passed without trailing slash is still skipped.
            (staging / "data/immersion").mkdir(parents=True)
            (staging / "data/immersion/secret.json").symlink_to(target)
            reject_symlinks(staging, selections=("data/immersion",))

            # Symlinked root itself fails.
            root_link = staging / "root-link"
            root_link.symlink_to(staging / "ios")
            with self.assertRaisesRegex(ValueError, "root "):
                reject_symlinks(root_link, selections=())


if __name__ == "__main__":
    unittest.main()
