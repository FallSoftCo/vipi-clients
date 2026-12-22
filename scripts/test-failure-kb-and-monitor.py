#!/usr/bin/env python3
"""Real subprocess tests for Failure KB, query-failure-kb.py, monitor-agent-diff.py, and hooks."""

from __future__ import annotations

import importlib.util
import io
import json
import os
from pathlib import Path
import shutil
import stat
import subprocess
import tempfile
import time
import unittest
from contextlib import redirect_stdout

REPO_ROOT = Path(__file__).resolve().parents[1]
QUERY_SCRIPT = REPO_ROOT / "scripts/query-failure-kb.py"
MONITOR_SCRIPT = REPO_ROOT / "scripts/monitor-agent-diff.py"
BLAST_SCRIPT = REPO_ROOT / "scripts/check-blast-radius.py"
PRE_COMMIT_HOOK = REPO_ROOT / ".githooks/pre-commit"
COMMIT_MSG_HOOK = REPO_ROOT / ".githooks/commit-msg"
INSTALL_HOOKS_SCRIPT = REPO_ROOT / "scripts/install-hooks.sh"
FAILURE_KB_DIR = REPO_ROOT / "docs/failure-kb"

EXPECTED_CLIENT_BUGS = frozenset(
    {
        # 23 iOS bugs
        "I12a.1",
        "I12a.2",
        "I12a.3",
        "I12b.1",
        "I13.1",
        "I13.2",
        "I13.3",
        "I13.4",
        "I14.1",
        "I14.2",
        "I14.3",
        "I14.4",
        "I14.5",
        "I15.1",
        "I15.2",
        "I15.3",
        "I15.4",
        "I16.1",
        "I16.2",
        "I16.3",
        "I16.4",
        "I16b.1",
        "I16b.2",
        # 25 Android bugs
        "A8.1",
        "A11.1",
        "A11.2",
        "A11.3",
        "A12.1",
        "A12.2",
        "A12.3",
        "A12.4",
        "A13.1",
        "A13.2",
        "A13.3",
        "A13.4",
        "A14.1",
        "A14.2",
        "A14.3",
        "A14.4",
        "A14.5",
        "A15.1",
        "A15.2",
        "A15.3",
        "A15.4",
        "A15.5",
        "A15.6",
        "A15b.1",
        "A15b.2",
    }
)


def run_cmd(
    args: list[str],
    *,
    cwd: Path,
    input_text: str | None = None,
    check: bool = True,
) -> subprocess.CompletedProcess[str]:
    env = os.environ.copy()
    env["GIT_TERMINAL_PROMPT"] = "0"
    return subprocess.run(
        args,
        cwd=cwd,
        input=input_text,
        text=True,
        capture_output=True,
        check=check,
        env=env,
    )


def write_file(path: Path, content: str) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(content, encoding="utf-8")


def copy_executable(src: Path, dst: Path) -> None:
    dst.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(src, dst)
    dst.chmod(dst.stat().st_mode | stat.S_IXUSR | stat.S_IXGRP | stat.S_IXOTH)


def init_temp_repo(base: Path) -> Path:
    repo = base / "repo"
    repo.mkdir(parents=True, exist_ok=True)
    run_cmd(["git", "init", "-b", "main"], cwd=repo)
    run_cmd(["git", "config", "user.name", "Vipi Test"], cwd=repo)
    run_cmd(["git", "config", "user.email", "test@vipi.invalid"], cwd=repo)
    run_cmd(["git", "config", "commit.gpgsign", "false"], cwd=repo)
    copy_executable(BLAST_SCRIPT, repo / "scripts/check-blast-radius.py")
    copy_executable(QUERY_SCRIPT, repo / "scripts/query-failure-kb.py")
    copy_executable(MONITOR_SCRIPT, repo / "scripts/monitor-agent-diff.py")
    copy_executable(INSTALL_HOOKS_SCRIPT, repo / "scripts/install-hooks.sh")
    copy_executable(PRE_COMMIT_HOOK, repo / ".githooks/pre-commit")
    copy_executable(COMMIT_MSG_HOOK, repo / ".githooks/commit-msg")
    shutil.copytree(FAILURE_KB_DIR, repo / "docs/failure-kb")
    write_file(repo / "README.md", "# temp fixture\n")
    run_cmd(["git", "add", "."], cwd=repo)
    run_cmd(["git", "commit", "--no-verify", "-m", "chore: initial"], cwd=repo)
    run_cmd([str(repo / "scripts/install-hooks.sh")], cwd=repo)
    return repo


def run_commit_msg(
    repo: Path, files: dict[str, str], message: str
) -> subprocess.CompletedProcess[str]:
    for rel, content in files.items():
        write_file(repo / rel, content)
    run_cmd(["git", "add", *sorted(files.keys())], cwd=repo)
    msg_file = repo / ".git/COMMIT_EDITMSG_KB_TEST"
    msg_file.write_text(message, encoding="utf-8")
    return run_cmd(
        [str(repo / ".githooks/commit-msg"), str(msg_file)],
        cwd=repo,
        check=False,
    )


class TestFailureKBQuery(unittest.TestCase):
    def test_validate_and_all_48_client_bugs_covered(self) -> None:
        proc = run_cmd(["python3", str(QUERY_SCRIPT), "--validate"], cwd=REPO_ROOT)
        self.assertIn("KB valid: 49 entries", proc.stdout)
        index = json.loads((FAILURE_KB_DIR / "index.json").read_text(encoding="utf-8"))
        present_suffixes = {entry["id"].split("-", 2)[2] for entry in index["entries"]}
        self.assertTrue(EXPECTED_CLIENT_BUGS.issubset(present_suffixes))
        self.assertIn("M1.1", present_suffixes)
        readme_lines = (
            (FAILURE_KB_DIR / "README.md").read_text(encoding="utf-8").splitlines()
        )
        self.assertLessEqual(len(readme_lines), 35)

    def test_validate_rejects_malformed_index(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            bad_index = Path(tmp) / "index.json"
            bad_index.write_text(
                json.dumps(
                    {
                        "schema_version": 1,
                        "entries": [
                            {
                                "id": "KB-IOS-DUP",
                                "platform": "ios",
                                "pattern": "bogus-pattern",
                                "severity": "P0",
                                "introducing_sha": "abc12345",
                                "fix_sha": "def67890",
                                "title": "Bad test entry for validation",
                                "paths": ["ios/Vipi/Foo.swift"],
                                "keywords": ["foo"],
                                "wrong_shortcut": "Skipping validation entirely.",
                                "required_invariant": "Always fail validation on bad schema.",
                                "stop_and_check": ["Not a question"],
                                "card": "docs/failure-kb/cards/missing.md",
                            },
                            {
                                "id": "KB-IOS-DUP",
                                "platform": "invalid",
                                "pattern": "release-hygiene",
                                "severity": "P9",
                                "introducing_sha": "bad",
                                "fix_sha": "WIP",
                                "title": "Duplicate ID entry",
                                "paths": [],
                                "keywords": [],
                                "wrong_shortcut": "Dup shortcut text.",
                                "required_invariant": "Unique IDs required.",
                                "stop_and_check": [],
                                "card": "docs/failure-kb/cards/missing.md",
                            },
                        ],
                    }
                ),
                encoding="utf-8",
            )
            proc = run_cmd(
                ["python3", str(QUERY_SCRIPT), "--validate", "--kb", str(bad_index)],
                cwd=REPO_ROOT,
                check=False,
            )
            self.assertNotEqual(proc.returncode, 0)
            for needle in (
                "invalid pattern",
                "duplicate id",
                "invalid platform",
                "invalid severity",
                "stop_and_check",
                "does not exist",
            ):
                self.assertIn(needle, proc.stderr)

    def test_plan_and_file_queries_return_exact_kb_ids(self) -> None:
        q1 = json.loads(
            run_cmd(
                [
                    "python3",
                    str(QUERY_SCRIPT),
                    "--plan",
                    "move ScrollPosition into @Observable UIState",
                    "--json",
                ],
                cwd=REPO_ROOT,
            ).stdout
        )
        self.assertEqual(q1["matched_ids"][0], "KB-IOS-I16b.1")

        q2 = json.loads(
            run_cmd(
                [
                    "python3",
                    str(QUERY_SCRIPT),
                    "--plan",
                    "hide Sign out when userID is null",
                    "--json",
                ],
                cwd=REPO_ROOT,
            ).stdout
        )
        self.assertEqual(q2["matched_ids"][0], "KB-AND-A15b.2")

        q3 = json.loads(
            run_cmd(
                [
                    "python3",
                    str(QUERY_SCRIPT),
                    "--files",
                    "android/app/src/main/java/co/fallsoft/vipi/crypto/SignalKeys.kt",
                    "--json",
                ],
                cwd=REPO_ROOT,
            ).stdout
        )
        self.assertIn("KB-XP-A15.1", q3["matched_ids"])
        self.assertIn("KB-IOS-I13.4", q3["matched_ids"])

        q4 = json.loads(
            run_cmd(
                ["python3", str(QUERY_SCRIPT), "--topic", "pushkit", "--json"],
                cwd=REPO_ROOT,
            ).stdout
        )
        self.assertIn("KB-IOS-I15.3", q4["matched_ids"])
        self.assertIn("KB-IOS-I13.1", q4["matched_ids"])

    def test_query_latency_under_50ms_in_process(self) -> None:
        spec = importlib.util.spec_from_file_location("query_failure_kb", QUERY_SCRIPT)
        assert spec and spec.loader
        mod = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(mod)
        buf = io.StringIO()
        start = time.perf_counter()
        with redirect_stdout(buf):
            rc = mod.main(
                ["--plan", "move ScrollPosition into @Observable UIState", "--json"]
            )
        elapsed_ms = (time.perf_counter() - start) * 1000.0
        self.assertEqual(rc, 0)
        self.assertLess(elapsed_ms, 50.0, msg=f"Query took {elapsed_ms:.1f}ms")


class TestMonitorAgentDiff(unittest.TestCase):
    def test_historical_bad_commit_0a2c6054_rc6_i10b(self) -> None:
        report = json.loads(
            run_cmd(
                ["python3", str(MONITOR_SCRIPT), "--rev", "0a2c6054", "--json"],
                cwd=REPO_ROOT,
            ).stdout
        )
        hits = {(f["file"], f["line"], f["category"]) for f in report["findings"]}
        self.assertIn(
            (
                "ios/Vipi/Chat/FriendConversationTimeline.swift",
                376,
                "ui_ownership_or_layout_change",
            ),
            hits,
        )
        self.assertIn(
            (
                "ios/Vipi/Chat/FriendConversationUIState.swift",
                86,
                "ui_ownership_or_layout_change",
            ),
            hits,
        )
        self.assertIn("KB-IOS-I16b.1", report["matched_kb_ids"])
        # Empty #else Release shim in QualificationHooks.swift must NOT be flagged.
        self.assertFalse(
            any(
                f["file"] == "ios/Vipi/Transport/QualificationHooks.swift"
                for f in report["findings"]
            ),
            msg=report["findings"],
        )
        # Renamed ui.speech.close() / ui.immersion.close() must NOT spam teardown warnings.
        self.assertFalse(
            any(
                f["category"] == "unbounded_loop_or_unguarded_teardown"
                for f in report["findings"]
            ),
            msg=report["findings"],
        )

    def test_historical_bad_commit_801a83c3_rc6_a13(self) -> None:
        report = json.loads(
            run_cmd(
                ["python3", str(MONITOR_SCRIPT), "--rev", "801a83c3", "--json"],
                cwd=REPO_ROOT,
            ).stdout
        )
        self.assertTrue(
            any(
                f["file"]
                == "android/app/src/main/java/co/fallsoft/vipi/app/SettingsScreen.kt"
                and f["line"] == 335
                and f["category"] == "sibling_guard_asymmetry"
                and "KB-AND-A15b.2" in f["kb_ids"]
                for f in report["findings"]
            ),
            msg=report["findings"],
        )

    def test_historical_bad_commit_994b4a6f_rc6_i12(self) -> None:
        report = json.loads(
            run_cmd(
                ["python3", str(MONITOR_SCRIPT), "--rev", "994b4a6f", "--json"],
                cwd=REPO_ROOT,
            ).stdout
        )
        self.assertTrue(
            any(
                f["file"] == "ios/Vipi/App/MainThreadHangWatchdog.swift"
                and f["line"] == 27
                and f["category"] == "sibling_guard_asymmetry"
                and "KB-IOS-I12a.2" in f["kb_ids"]
                for f in report["findings"]
            ),
            msg=report["findings"],
        )
        self.assertTrue(
            any(
                f["file"] == "ios/Vipi/App/MainThreadHangWatchdog.swift"
                and f["line"] in (57, 58)
                and f["category"] == "sibling_guard_asymmetry"
                for f in report["findings"]
            ),
            msg=report["findings"],
        )

    def test_detects_weakened_tests_and_allows_balanced_replacement(self) -> None:
        bad_diff = """\
diff --git a/ios/VipiCryptoTests/SampleTests.swift b/ios/VipiCryptoTests/SampleTests.swift
--- a/ios/VipiCryptoTests/SampleTests.swift
+++ b/ios/VipiCryptoTests/SampleTests.swift
@@ -1,4 +1,4 @@
 func testThing() {
-    XCTAssertEqual(actual, expected)
+    XCTAssertTrue(true)
 }
diff --git a/android/app/src/test/java/co/fallsoft/vipi/SampleTest.kt b/android/app/src/test/java/co/fallsoft/vipi/SampleTest.kt
--- a/android/app/src/test/java/co/fallsoft/vipi/SampleTest.kt
+++ b/android/app/src/test/java/co/fallsoft/vipi/SampleTest.kt
@@ -1,4 +1,5 @@
+@Ignore("flaky")
 @Test fun check() {
-    assertEquals(1, result)
+    XCTSkip("nope")
 }
"""
        report = json.loads(
            run_cmd(
                ["python3", str(MONITOR_SCRIPT), "--diff-stdin", "--json"],
                cwd=REPO_ROOT,
                input_text=bad_diff,
            ).stdout
        )
        self.assertTrue(report["has_weakened_tests"])
        msgs = [f["message"] for f in report["weakened_tests"]]
        self.assertTrue(any("tautological" in m for m in msgs), msg=msgs)
        self.assertTrue(any("skipped" in m for m in msgs), msg=msgs)

        # --strict exits 1 on weakened_tests
        strict_proc = run_cmd(
            ["python3", str(MONITOR_SCRIPT), "--diff-stdin", "--strict"],
            cwd=REPO_ROOT,
            input_text=bad_diff,
            check=False,
        )
        self.assertEqual(strict_proc.returncode, 1)

        # Replacing 1 assertion with 1 real assertion is NOT flagged.
        balanced_diff = """\
diff --git a/ios/VipiCryptoTests/SampleTests.swift b/ios/VipiCryptoTests/SampleTests.swift
--- a/ios/VipiCryptoTests/SampleTests.swift
+++ b/ios/VipiCryptoTests/SampleTests.swift
@@ -1,3 +1,3 @@
 func testThing() {
-    XCTAssertEqual(oldExpected, actual)
+    XCTAssertEqual(newExpected, actual)
 }
"""
        balanced = json.loads(
            run_cmd(
                ["python3", str(MONITOR_SCRIPT), "--diff-stdin", "--json"],
                cwd=REPO_ROOT,
                input_text=balanced_diff,
            ).stdout
        )
        self.assertFalse(balanced["has_weakened_tests"], msg=balanced["findings"])

    def test_detects_swallowed_catch_fallbacks_and_unguarded_teardown(self) -> None:
        diff = """\
diff --git a/ios/Vipi/Immersion/ReaderHelper.swift b/ios/Vipi/Immersion/ReaderHelper.swift
--- a/ios/Vipi/Immersion/ReaderHelper.swift
+++ b/ios/Vipi/Immersion/ReaderHelper.swift
@@ -1,2 +1,8 @@
+func load() {
+    do { try step() } catch {}
+    let title = translated ?? article.title
+    do {
+        try other()
+    } catch {
+    }
+}
diff --git a/android/app/src/main/java/co/fallsoft/vipi/media/BadHelper.kt b/android/app/src/main/java/co/fallsoft/vipi/media/BadHelper.kt
--- a/android/app/src/main/java/co/fallsoft/vipi/media/BadHelper.kt
+++ b/android/app/src/main/java/co/fallsoft/vipi/media/BadHelper.kt
@@ -1,2 +1,7 @@
+fun stop() {
+    runCatching { erase() }.getOrNull()
+    startForeground(7, notif)
+    pendingOutboundSignals.clear()
+    audioManager.unregisterAudioRecordingCallback(cb)
+}
diff --git a/android/app/src/main/java/co/fallsoft/vipi/immersion/OggDecoder.kt b/android/app/src/main/java/co/fallsoft/vipi/immersion/OggDecoder.kt
--- a/android/app/src/main/java/co/fallsoft/vipi/immersion/OggDecoder.kt
+++ b/android/app/src/main/java/co/fallsoft/vipi/immersion/OggDecoder.kt
@@ -1,2 +1,5 @@
+fun decode() {
+    while (true) {
+        readPacket()
+    }
+}
"""
        report = json.loads(
            run_cmd(
                ["python3", str(MONITOR_SCRIPT), "--diff-stdin", "--json"],
                cwd=REPO_ROOT,
                input_text=diff,
            ).stdout
        )
        cats = report["counts_by_category"]
        self.assertGreaterEqual(
            cats.get("silent_exception_swallow", 0), 3, msg=report["findings"]
        )
        self.assertGreaterEqual(
            cats.get("fallback_or_overloaded_sentinel", 0), 3, msg=report["findings"]
        )
        self.assertGreaterEqual(
            cats.get("unbounded_loop_or_unguarded_teardown", 0),
            2,
            msg=report["findings"],
        )

        # Guarded teardown inside defer / finally must NOT fire.
        clean_diff = """\
diff --git a/android/app/src/main/java/co/fallsoft/vipi/media/GoodHelper.kt b/android/app/src/main/java/co/fallsoft/vipi/media/GoodHelper.kt
--- a/android/app/src/main/java/co/fallsoft/vipi/media/GoodHelper.kt
+++ b/android/app/src/main/java/co/fallsoft/vipi/media/GoodHelper.kt
@@ -1,2 +1,6 @@
+fun stop() {
+    try { work() } finally {
+        audioManager.unregisterAudioRecordingCallback(cb)
+    }
+}
"""
        clean = json.loads(
            run_cmd(
                ["python3", str(MONITOR_SCRIPT), "--diff-stdin", "--json"],
                cwd=REPO_ROOT,
                input_text=clean_diff,
            ).stdout
        )
        self.assertEqual(clean["finding_count"], 0, msg=clean["findings"])


class TestHooksIntegration(unittest.TestCase):
    def test_commit_msg_enforces_kb_checked_and_rejects_fake_or_partial(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            repo = init_temp_repo(Path(tmp))
            files = {
                "ios/Vipi/Chat/FriendConversationUIState.swift": "struct State {}\n",
                "ios/VipiCryptoTests/StateTests.swift": "func t() { XCTAssertEqual(a, b) }\n",
            }

            missing = run_commit_msg(
                repo,
                files,
                "chore(chat): touch ui state\n\n"
                "Siblings-Checked: FriendConversationView checked\n"
                "Device-Smoke: iPhone SE scroll smoke 0 kills\n",
            )
            self.assertNotEqual(missing.returncode, 0)
            self.assertIn("KB-Checked", missing.stderr)
            self.assertIn("KB-IOS-I16b.1", missing.stderr)

            placeholder = run_commit_msg(
                repo,
                files,
                "chore(chat): touch ui state\n\n"
                "Siblings-Checked: FriendConversationView checked\n"
                "Device-Smoke: iPhone SE scroll smoke 0 kills\n"
                "KB-Checked: none\n",
            )
            self.assertNotEqual(placeholder.returncode, 0)
            self.assertIn("KB-Checked", placeholder.stderr)

            fake_only = run_commit_msg(
                repo,
                files,
                "chore(chat): touch ui state\n\n"
                "Siblings-Checked: FriendConversationView checked\n"
                "Device-Smoke: iPhone SE scroll smoke 0 kills\n"
                "KB-Checked: KB-FAKE-99\n",
            )
            self.assertNotEqual(fake_only.returncode, 0)
            self.assertIn("unknown KB ID", fake_only.stderr)
            self.assertIn("KB-FAKE-99", fake_only.stderr)

            valid_plus_fake = run_commit_msg(
                repo,
                files,
                "chore(chat): touch ui state\n\n"
                "Siblings-Checked: FriendConversationView checked\n"
                "Device-Smoke: iPhone SE scroll smoke 0 kills\n"
                "KB-Checked: KB-IOS-I16b.1, KB-FAKE-99\n",
            )
            self.assertNotEqual(valid_plus_fake.returncode, 0)
            self.assertIn("KB-FAKE-99", valid_plus_fake.stderr)

            ok = run_commit_msg(
                repo,
                files,
                "chore(chat): touch ui state\n\n"
                "Siblings-Checked: FriendConversationView checked\n"
                "Device-Smoke: iPhone SE scroll smoke 0 kills\n"
                "KB-Checked: KB-IOS-I16b.1\n",
            )
            self.assertEqual(ok.returncode, 0, msg=ok.stderr)

    def test_commit_msg_rejects_partial_kb_checked_on_signal_keys(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            repo = init_temp_repo(Path(tmp))
            files = {
                "android/app/src/main/java/co/fallsoft/vipi/crypto/SignalKeys.kt": (
                    "package co.fallsoft.vipi.crypto\n"
                ),
                "android/app/src/test/java/co/fallsoft/vipi/SignalKeysTest.kt": (
                    "fun t() { assertEquals(expected, actual) }\n"
                ),
            }
            partial = run_commit_msg(
                repo,
                files,
                "chore(crypto): update marker\n\n"
                "Siblings-Checked: SignalKeys.kt audited\n"
                "Single-Platform-Reason: android doc comment only\n"
                "KB-Checked: KB-XP-A15.1\n",
            )
            self.assertNotEqual(partial.returncode, 0)
            self.assertIn("missing matched Failure-KB ID", partial.stderr)
            self.assertIn("KB-IOS-I13.4", partial.stderr)

            full = run_commit_msg(
                repo,
                files,
                "chore(crypto): update marker\n\n"
                "Siblings-Checked: SignalKeys.kt audited\n"
                "Single-Platform-Reason: android doc comment only\n"
                "KB-Checked: KB-XP-A15.1, KB-IOS-I13.4\n",
            )
            self.assertEqual(full.returncode, 0, msg=full.stderr)

    def test_commit_msg_blocks_test_only_weakened_assertion_without_reason(
        self,
    ) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            repo = init_temp_repo(Path(tmp))
            test_rel = "ios/VipiCryptoTests/AuthTests.swift"
            write_file(
                repo / test_rel,
                "func testLogin() {\n    XCTAssertEqual(expected, actual)\n}\n",
            )
            run_cmd(["git", "add", test_rel], cwd=repo)
            run_cmd(["git", "commit", "--no-verify", "-m", "test: seed"], cwd=repo)

            # Delete XCTAssertEqual in a test-only commit (no prod files staged).
            blocked = run_commit_msg(
                repo,
                {test_rel: "func testLogin() {\n    // removed\n}\n"},
                "test: trim login test\n",
            )
            self.assertNotEqual(blocked.returncode, 0)
            self.assertIn("Test-Change-Reason", blocked.stderr)

            bad_reason = run_commit_msg(
                repo,
                {test_rel: "func testLogin() {\n    // removed\n}\n"},
                "test: trim login test\n\nTest-Change-Reason: N/A\n",
            )
            self.assertNotEqual(bad_reason.returncode, 0)
            self.assertIn("Test-Change-Reason", bad_reason.stderr)

            allowed = run_commit_msg(
                repo,
                {test_rel: "func testLogin() {\n    // removed\n}\n"},
                "test: trim login test\n\n"
                "Test-Change-Reason: covered by AuthIntegrationTests.testLoginFlow\n",
            )
            self.assertEqual(allowed.returncode, 0, msg=allowed.stderr)

    def test_pre_commit_runs_monitor_and_warns_non_blockingly(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            repo = init_temp_repo(Path(tmp))
            # Provide stub check-ios-structure.py in the minimal temp fixture (real hook stays fail-closed).
            write_file(
                repo / "scripts/check-ios-structure.py",
                "raise SystemExit(0)\n",
            )
            (repo / "scripts/check-ios-structure.py").chmod(0o755)
            write_file(
                repo / "docs/notes.md",
                "hello\n",
            )
            write_file(
                repo / "ios/Vipi/Immersion/ReaderSample.swift",
                "func f() { do { try g() } catch {} }\n",
            )
            run_cmd(
                [
                    "git",
                    "add",
                    "scripts/check-ios-structure.py",
                    "docs/notes.md",
                    "ios/Vipi/Immersion/ReaderSample.swift",
                ],
                cwd=repo,
            )
            proc = run_cmd([str(repo / ".githooks/pre-commit")], cwd=repo, check=False)
            self.assertEqual(proc.returncode, 0, msg=proc.stdout + proc.stderr)
            self.assertIn("Behavioral diff monitor:", proc.stdout)
            self.assertIn("silent_exception_swallow", proc.stdout)

    def test_monitor_self_check_zero_weakened_tests_and_all_bypasses(self) -> None:
        # 1. Self-check: staging THIS test file (containing string literals like
        #    XCTAssertTrue(true) and @Ignore) must report 0 weakened_tests via Python AST!
        with tempfile.TemporaryDirectory() as tmp:
            repo = init_temp_repo(Path(tmp))
            self_rel = "scripts/test-failure-kb-and-monitor.py"
            copy_executable(REPO_ROOT / self_rel, repo / self_rel)
            run_cmd(["git", "add", self_rel], cwd=repo)
            self_report = json.loads(
                run_cmd(
                    [
                        "python3",
                        str(repo / "scripts/monitor-agent-diff.py"),
                        "--staged",
                        "--json",
                    ],
                    cwd=repo,
                ).stdout
            )
            self.assertEqual(
                self_report["weakened_tests"], [], msg=self_report["weakened_tests"]
            )

            # 2. Deleted test file & renamed test file outside test path.
            del_rel = "ios/VipiCryptoTests/DeleteMeTests.swift"
            ren_rel = "ios/VipiCryptoTests/RenameMeTests.swift"
            write_file(repo / del_rel, "func testKeep() { XCTAssertEqual(a, b) }\n")
            write_file(repo / ren_rel, "func testMove() { XCTAssertEqual(a, b) }\n")
            run_cmd(["git", "add", del_rel, ren_rel], cwd=repo)
            run_cmd(
                ["git", "commit", "--no-verify", "-m", "test: seed delete/rename"],
                cwd=repo,
            )
            run_cmd(["git", "rm", del_rel], cwd=repo)
            run_cmd(["git", "mv", ren_rel, "docs/renamed.swift"], cwd=repo)
            del_ren_report = json.loads(
                run_cmd(
                    [
                        "python3",
                        str(repo / "scripts/monitor-agent-diff.py"),
                        "--staged",
                        "--json",
                    ],
                    cwd=repo,
                ).stdout
            )
            msgs = [f["message"] for f in del_ren_report["weakened_tests"]]
            self.assertTrue(any("Deleted test file" in m for m in msgs), msg=msgs)
            self.assertTrue(
                any("Renamed test file outside test path" in m for m in msgs), msg=msgs
            )

        # 3. ops/*/tests/test_*.py blocked by commit-msg when weakened without Test-Change-Reason.
        with tempfile.TemporaryDirectory() as tmp:
            repo = init_temp_repo(Path(tmp))
            ops_test = "ops/worker/tests/test_worker.py"
            write_file(repo / ops_test, "def test_ok():\n    assert 1 == 2\n")
            run_cmd(["git", "add", ops_test], cwd=repo)
            run_cmd(["git", "commit", "--no-verify", "-m", "test: seed ops"], cwd=repo)
            blocked = run_commit_msg(
                repo,
                {ops_test: "def test_ok():\n    assert x == x\n"},
                "test(ops): weaken assertion\n",
            )
            self.assertNotEqual(blocked.returncode, 0)
            self.assertIn("Test-Change-Reason", blocked.stderr)

        # 4. Expanded skip/tautology/entrypoint checks + block comments + header spoofing guard.
        bypass_diff = """\
diff --git a/ios/VipiCryptoTests/BypassTests.swift b/ios/VipiCryptoTests/BypassTests.swift
--- a/ios/VipiCryptoTests/BypassTests.swift
+++ b/ios/VipiCryptoTests/BypassTests.swift
@@ -1,5 +1,4 @@
-func testRemoved() {
-    /* XCTAssertEqual(a, b) */
-}
+@Test(.disabled("skip"))
+func testKept() { let s = "XCTAssertTrue(true)" }
diff --git a/android/app/src/test/java/co/fallsoft/vipi/BypassTest.kt b/android/app/src/test/java/co/fallsoft/vipi/BypassTest.kt
--- a/android/app/src/test/java/co/fallsoft/vipi/BypassTest.kt
+++ b/android/app/src/test/java/co/fallsoft/vipi/BypassTest.kt
@@ -1,3 +1,5 @@
+--- fake/header
+assumeFalse(true)
+assertEquals("a", "b")
diff --git a/scripts/test-sample.py b/scripts/test-sample.py
--- a/scripts/test-sample.py
+++ b/scripts/test-sample.py
@@ -1,2 +1,5 @@
+@unittest.skipIf(True, "skip")
+def test_a():
+    self.assertFalse(False)
+    self.skipTest("nope")
"""
        report = json.loads(
            run_cmd(
                ["python3", str(MONITOR_SCRIPT), "--diff-stdin", "--json"],
                cwd=REPO_ROOT,
                input_text=bypass_diff,
            ).stdout
        )
        self.assertTrue(report["has_weakened_tests"])
        weak_msgs = [(f["file"], f["message"]) for f in report["weakened_tests"]]
        self.assertTrue(
            any("BypassTests.swift" in p and "skipped" in m for p, m in weak_msgs),
            msg=weak_msgs,
        )
        self.assertFalse(
            any("BypassTests.swift" in p and "tautological" in m for p, m in weak_msgs),
            msg=weak_msgs,
        )
        self.assertTrue(
            any("BypassTest.kt" in p and "skipped" in m for p, m in weak_msgs),
            msg=weak_msgs,
        )
        self.assertTrue(
            any("test-sample.py" in p and "tautological" in m for p, m in weak_msgs),
            msg=weak_msgs,
        )

        # 5. Basename bug fixed: unrelated dir SignalKeys.kt must NOT match.
        unrelated = json.loads(
            run_cmd(
                [
                    "python3",
                    str(QUERY_SCRIPT),
                    "--files",
                    "other/dir/SignalKeys.kt",
                    "--json",
                ],
                cwd=REPO_ROOT,
            ).stdout
        )
        self.assertEqual(unrelated["matched_ids"], [])

        # 6. Path-only query defaults to unlimited (no --limit 8 truncation).
        big_query = json.loads(
            run_cmd(
                [
                    "python3",
                    str(QUERY_SCRIPT),
                    "--files",
                    "ios/Vipi/Chat/MessageVault.swift",
                    "ios/Vipi/Notifications/PushKitBridge.swift",
                    "android/app/src/main/java/co/fallsoft/vipi/crypto/SignalKeys.kt",
                    "android/app/src/main/java/co/fallsoft/vipi/app/SettingsScreen.kt",
                    "--json",
                ],
                cwd=REPO_ROOT,
            ).stdout
        )
        self.assertGreater(
            len(big_query["matched_ids"]), 8, msg=big_query["matched_ids"]
        )


if __name__ == "__main__":
    unittest.main()
