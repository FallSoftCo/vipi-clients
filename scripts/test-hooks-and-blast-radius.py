#!/usr/bin/env python3
"""End-to-end subprocess tests for check-blast-radius.py, .githooks/*, and install-hooks.sh."""

from __future__ import annotations

import json
import os
from pathlib import Path
import shutil
import stat
import subprocess
import tempfile
import unittest

REPO_ROOT = Path(__file__).resolve().parents[1]
BLAST_RADIUS_SCRIPT = REPO_ROOT / "scripts/check-blast-radius.py"
QUERY_KB_SCRIPT = REPO_ROOT / "scripts/query-failure-kb.py"
MONITOR_DIFF_SCRIPT = REPO_ROOT / "scripts/monitor-agent-diff.py"
FAILURE_KB_DIR = REPO_ROOT / "docs/failure-kb"
PRE_COMMIT_HOOK = REPO_ROOT / ".githooks/pre-commit"
COMMIT_MSG_HOOK = REPO_ROOT / ".githooks/commit-msg"
INSTALL_HOOKS_SCRIPT = REPO_ROOT / "scripts/install-hooks.sh"
ANDROID_ARCH_SCRIPT = REPO_ROOT / "scripts/check-android-architecture.py"


def run_cmd(
    args: list[str],
    *,
    cwd: Path,
    check: bool = True,
    env: dict[str, str] | None = None,
) -> subprocess.CompletedProcess[str]:
    merged_env = os.environ.copy()
    merged_env["GIT_TERMINAL_PROMPT"] = "0"
    if env:
        merged_env.update(env)
    return subprocess.run(
        args,
        cwd=cwd,
        text=True,
        capture_output=True,
        check=check,
        env=merged_env,
    )


def write_file(path: Path, content: str, *, executable: bool = False) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(content, encoding="utf-8")
    if executable:
        mode = path.stat().st_mode
        path.chmod(mode | stat.S_IXUSR | stat.S_IXGRP | stat.S_IXOTH)


def copy_executable(src: Path, dst: Path) -> None:
    dst.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(src, dst)
    mode = dst.stat().st_mode
    dst.chmod(mode | stat.S_IXUSR | stat.S_IXGRP | stat.S_IXOTH)


def init_temp_repo(base: Path, *, install_hooks: bool = True) -> Path:
    repo = base / "repo"
    repo.mkdir(parents=True, exist_ok=True)
    run_cmd(["git", "init", "-b", "main"], cwd=repo)
    run_cmd(["git", "config", "user.name", "Vipi Test"], cwd=repo)
    run_cmd(["git", "config", "user.email", "test@vipi.invalid"], cwd=repo)
    run_cmd(["git", "config", "commit.gpgsign", "false"], cwd=repo)

    copy_executable(BLAST_RADIUS_SCRIPT, repo / "scripts/check-blast-radius.py")
    copy_executable(QUERY_KB_SCRIPT, repo / "scripts/query-failure-kb.py")
    copy_executable(MONITOR_DIFF_SCRIPT, repo / "scripts/monitor-agent-diff.py")
    shutil.copytree(FAILURE_KB_DIR, repo / "docs/failure-kb")
    copy_executable(INSTALL_HOOKS_SCRIPT, repo / "scripts/install-hooks.sh")
    copy_executable(PRE_COMMIT_HOOK, repo / ".githooks/pre-commit")
    copy_executable(COMMIT_MSG_HOOK, repo / ".githooks/commit-msg")

    write_file(repo / "README.md", "# Temp Vipi test fixture\n")
    run_cmd(["git", "add", "."], cwd=repo)
    run_cmd(["git", "commit", "-m", "chore: initial fixture"], cwd=repo)

    if install_hooks:
        run_cmd([str(repo / "scripts/install-hooks.sh")], cwd=repo)
    return repo


def run_blast_radius(args: list[str], *, cwd: Path) -> dict[str, object]:
    proc = run_cmd(
        ["python3", str(BLAST_RADIUS_SCRIPT), *args, "--json"],
        cwd=cwd,
        check=True,
    )
    return json.loads(proc.stdout)


def stage_and_commit(
    repo: Path,
    files: dict[str, str],
    message: str,
) -> subprocess.CompletedProcess[str]:
    for rel_path, content in files.items():
        write_file(repo / rel_path, content)
    run_cmd(["git", "add", *sorted(files.keys())], cwd=repo)
    return run_cmd(
        ["git", "commit", "-m", message],
        cwd=repo,
        check=False,
    )


def run_commit_msg_only(
    repo: Path,
    files: dict[str, str],
    message: str,
) -> subprocess.CompletedProcess[str]:
    """Stage files and execute the real .githooks/commit-msg hook directly."""
    for rel_path, content in files.items():
        write_file(repo / rel_path, content)
    run_cmd(["git", "add", *sorted(files.keys())], cwd=repo)
    msg_file = repo / ".git/COMMIT_EDITMSG_TEST"
    msg_file.write_text(message, encoding="utf-8")
    return run_cmd(
        [str(repo / ".githooks/commit-msg"), str(msg_file)],
        cwd=repo,
        check=False,
    )


class TestBlastRadius(unittest.TestCase):
    def test_signal_keys_kt_coupled_and_single_platform_risk(self) -> None:
        report = run_blast_radius(
            [
                "--files",
                "android/app/src/main/java/co/fallsoft/vipi/crypto/SignalKeys.kt",
            ],
            cwd=REPO_ROOT,
        )
        self.assertTrue(report["is_single_platform_parity_risk"])
        self.assertFalse(report["requires_device_smoke"])
        coupled = set(report["coupled_files"])  # type: ignore[arg-type]
        self.assertIn("ios/Vipi/Crypto/SignalKeys.swift", coupled)
        self.assertIn(
            "android/app/src/main/java/co/fallsoft/vipi/groups/GroupsV2SenderKeys.kt",
            coupled,
        )
        self.assertIn("ios/Vipi/Groups/GroupsV2SenderKeys.swift", coupled)
        self.assertIn(
            "android/app/src/main/java/co/fallsoft/vipi/groups/"
            "GroupsV2SkdmDistributor.kt",
            coupled,
        )
        self.assertIn(
            "android/app/src/main/java/co/fallsoft/vipi/chat/PeerPaymentProfileStore.kt",
            coupled,
        )
        self.assertIn("ios/Vipi/Chat/PeerPaymentProfileStore.swift", coupled)
        self.assertIn("qa/protocol/groups-v2-vectors-v1.json", coupled)

    def test_friend_conversation_ui_state_requires_device_smoke_only(self) -> None:
        report = run_blast_radius(
            ["--files", "ios/Vipi/Chat/FriendConversationUIState.swift"],
            cwd=REPO_ROOT,
        )
        self.assertFalse(report["is_single_platform_parity_risk"])
        self.assertTrue(report["requires_device_smoke"])
        coupled = set(report["coupled_files"])  # type: ignore[arg-type]
        for expected in (
            "ios/Vipi/Chat/FriendConversationView.swift",
            "ios/Vipi/Chat/FriendConversationTimeline.swift",
            "ios/Vipi/Chat/FriendConversationScrolling.swift",
            "ios/Vipi/Chat/FriendConversationQoL.swift",
            "ios/Vipi/Groups/GroupConversationView.swift",
            "ios/Vipi/Groups/GroupConversationUIState.swift",
            "ios/Vipi/App/ConnectedChatRoot.swift",
            "ios/Vipi/App/HomeView.swift",
        ):
            self.assertIn(expected, coupled)

    def test_message_vault_swift_coupled_callers_and_device_smoke(self) -> None:
        report = run_blast_radius(
            ["--files", "ios/Vipi/Chat/MessageVault.swift"],
            cwd=REPO_ROOT,
        )
        self.assertFalse(report["is_single_platform_parity_risk"])
        self.assertTrue(report["requires_device_smoke"])
        coupled = set(report["coupled_files"])  # type: ignore[arg-type]
        for expected in (
            "ios/Vipi/Chat/ChatSession+Lifecycle.swift",
            "ios/Vipi/Chat/ChatSession+Messaging.swift",
            "ios/Vipi/Chat/ConversationHistory.swift",
            "ios/Vipi/Chat/ChatActivityEvents.swift",
            "ios/Vipi/Immersion/ConversationImmersion.swift",
            "ios/Vipi/Chat/ChatSession+Immersion.swift",
            "ios/Vipi/Groups/GroupsStore.swift",
            "ios/Vipi/Notifications/NotificationServiceProcessor.swift",
            "ios/Vipi/Immersion/SpacedExposureStore.swift",
            "ios/Vipi/Immersion/IncrementalWords.swift",
        ):
            self.assertIn(expected, coupled)

    def test_settings_screen_kt_parity_risk_and_device_smoke(self) -> None:
        report = run_blast_radius(
            [
                "--files",
                "android/app/src/main/java/co/fallsoft/vipi/app/SettingsScreen.kt",
            ],
            cwd=REPO_ROOT,
        )
        self.assertTrue(report["is_single_platform_parity_risk"])
        self.assertTrue(report["requires_device_smoke"])
        coupled = set(report["coupled_files"])  # type: ignore[arg-type]
        for expected in (
            "android/app/src/main/java/co/fallsoft/vipi/auth/IdentityAuthority.kt",
            "android/app/src/main/java/co/fallsoft/vipi/auth/Authentication.kt",
            "android/app/src/main/java/co/fallsoft/vipi/app/MamboAccountSheet.kt",
            "android/app/src/main/java/co/fallsoft/vipi/auth/ReauthenticationCard.kt",
            "android/app/src/main/java/co/fallsoft/vipi/chat/ChatsInbox.kt",
            "android/app/src/main/java/co/fallsoft/vipi/chat/ProfileSetupScreen.kt",
            "ios/Vipi/Auth/IdentityModels.swift",
            "ios/Vipi/Auth/AuthenticationManager.swift",
            "ios/Vipi/App/SettingsView.swift",
            "ios/Vipi/App/OnboardingAccountSheet.swift",
        ):
            self.assertIn(expected, coupled)

    def test_sealed_receipt_outbox_includes_previews_and_feedback(self) -> None:
        report = run_blast_radius(
            ["--files", "ios/Vipi/Chat/MessagingCore.swift"],
            cwd=REPO_ROOT,
        )
        self.assertTrue(report["is_single_platform_parity_risk"])
        coupled = set(report["coupled_files"])  # type: ignore[arg-type]
        self.assertIn(
            "ios/Vipi/Chat/ChatSession+PreviewsAndFeedback.swift",
            coupled,
        )

    def test_receipt_layout_parser_swift_parity_risk_and_vectors(self) -> None:
        report = run_blast_radius(
            ["--files", "ios/VipiCore/Sources/VipiCore/ReceiptLayoutParser.swift"],
            cwd=REPO_ROOT,
        )
        self.assertTrue(report["is_single_platform_parity_risk"])
        self.assertFalse(report["requires_device_smoke"])
        coupled = set(report["coupled_files"])  # type: ignore[arg-type]
        for expected in (
            "android/core/src/main/kotlin/co/fallsoft/vipi/chat/ReceiptLayoutParser.kt",
            "android/core/src/main/kotlin/co/fallsoft/vipi/chat/PaymentProfileCore.kt",
            "ios/VipiCore/Sources/VipiCore/PaymentProfileCore.swift",
            "android/core/src/main/kotlin/co/fallsoft/vipi/chat/VipiCollabMerge.kt",
            "ios/VipiCore/Sources/VipiCore/VipiCollabMerge.swift",
            "qa/protocol/receipt-currency-vectors-v1.json",
            "qa/protocol/wire-vectors-v1.json",
        ):
            self.assertIn(expected, coupled)

    def test_paired_and_protocol_updates_clear_parity_risk(self) -> None:
        paired = run_blast_radius(
            [
                "--files",
                "android/app/src/main/java/co/fallsoft/vipi/crypto/SignalKeys.kt",
                "ios/Vipi/Crypto/SignalKeys.swift",
            ],
            cwd=REPO_ROOT,
        )
        self.assertFalse(paired["is_single_platform_parity_risk"])

        android_plus_vectors = run_blast_radius(
            [
                "--files",
                "android/app/src/main/java/co/fallsoft/vipi/crypto/SignalKeys.kt",
                "qa/protocol/groups-v2-vectors-v1.json",
            ],
            cwd=REPO_ROOT,
        )
        self.assertTrue(android_plus_vectors["is_single_platform_parity_risk"])
        gv2_seam = next(
            s
            for s in android_plus_vectors["matched_seams"]  # type: ignore[attr-defined]
            if s["id"] == "gv2-sender-keys-and-signal-keys"
        )
        self.assertEqual(gv2_seam["missing_platforms"], ["ios"])

        paired_with_vectors = run_blast_radius(
            [
                "--files",
                "android/app/src/main/java/co/fallsoft/vipi/crypto/SignalKeys.kt",
                "ios/Vipi/Crypto/SignalKeys.swift",
                "qa/protocol/groups-v2-vectors-v1.json",
            ],
            cwd=REPO_ROOT,
        )
        self.assertFalse(paired_with_vectors["is_single_platform_parity_risk"])

        vectors_only = run_blast_radius(
            ["--files", "qa/protocol/groups-v2-vectors-v1.json"],
            cwd=REPO_ROOT,
        )
        self.assertTrue(vectors_only["is_single_platform_parity_risk"])
        vectors_seam = next(
            s
            for s in vectors_only["matched_seams"]  # type: ignore[attr-defined]
            if s["id"] == "gv2-sender-keys-and-signal-keys"
        )
        self.assertEqual(vectors_seam["missing_platforms"], ["android", "ios"])

        no_cross_seam_leak = run_blast_radius(
            [
                "--files",
                "android/app/src/main/java/co/fallsoft/vipi/app/SettingsScreen.kt",
                "qa/protocol/receipt-currency-vectors-v1.json",
            ],
            cwd=REPO_ROOT,
        )
        self.assertTrue(no_cross_seam_leak["is_single_platform_parity_risk"])
        auth_seam = next(
            s
            for s in no_cross_seam_leak["matched_seams"]  # type: ignore[attr-defined]
            if s["id"] == "auth-reauth-and-signout"
        )
        self.assertEqual(auth_seam["missing_platforms"], ["ios"])
        core_seam = next(
            s
            for s in no_cross_seam_leak["matched_seams"]  # type: ignore[attr-defined]
            if s["id"] == "core-wire-receipt-and-collab-vectors"
        )
        self.assertEqual(core_seam["missing_platforms"], ["android", "ios"])

        bare_name = run_blast_radius(["--files", "SignalKeys.kt"], cwd=REPO_ROOT)
        self.assertTrue(bare_name["is_single_platform_parity_risk"])

    def test_rev_mode_in_temp_git_repo(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            repo = init_temp_repo(Path(tmp), install_hooks=False)
            sig_path = "android/app/src/main/java/co/fallsoft/vipi/crypto/SignalKeys.kt"
            write_file(repo / sig_path, "package co.fallsoft.vipi.crypto\n")
            run_cmd(["git", "add", sig_path], cwd=repo)
            run_cmd(["git", "commit", "-m", "chore: seed SignalKeys"], cwd=repo)

            report = run_blast_radius(["--rev", "HEAD"], cwd=repo)
            self.assertTrue(report["is_single_platform_parity_risk"])
            self.assertEqual(report["files"], [sig_path])


class TestInstallHooks(unittest.TestCase):
    def test_install_hooks_sets_core_hookspath(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            repo = init_temp_repo(Path(tmp), install_hooks=False)
            proc = run_cmd([str(repo / "scripts/install-hooks.sh")], cwd=repo)
            self.assertIn("core.hooksPath=.githooks", proc.stdout)
            configured = run_cmd(
                ["git", "config", "--get", "core.hooksPath"], cwd=repo
            ).stdout.strip()
            self.assertEqual(configured, ".githooks")

    def test_install_hooks_rejects_non_executable_hook(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            repo = init_temp_repo(Path(tmp), install_hooks=False)
            hook = repo / ".githooks/commit-msg"
            hook.chmod(0o644)
            proc = run_cmd(
                [str(repo / "scripts/install-hooks.sh")],
                cwd=repo,
                check=False,
            )
            self.assertNotEqual(proc.returncode, 0)
            self.assertIn("not executable", proc.stderr)


class TestCommitMsgHook(unittest.TestCase):
    def test_blocks_missing_test_and_missing_siblings(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            repo = init_temp_repo(Path(tmp), install_hooks=False)
            proc = run_commit_msg_only(
                repo,
                {
                    "ios/Vipi/Speech/Helper.swift": "struct Helper {}\n",
                },
                "feat(speech): add helper\n",
            )
            self.assertNotEqual(proc.returncode, 0)
            self.assertIn("No-Test-Reason", proc.stderr)
            self.assertIn("Siblings-Checked", proc.stderr)

    def test_blocks_placeholder_siblings_checked(self) -> None:
        for placeholder in (
            "",
            "N/A",
            "none",
            "todo",
            "TBD",
            "...",
            "<callers, branches, 1->0 audited>",
            "<why no test file changed>",
            "<why twin platform / vectors unchanged>",
            "<device + flow + 0 crashes/cpu_resource/ANRs>",
            "<verify-red-green.py base-fail / fix-pass summary>",
            "<why these files must land atomically>",
            "checked <sites/branches> today",
            "none: trivial",
            "n/a - single file",
            "todo: check later",
            "skip: hotfix",
            "no siblings in diff",
        ):
            with self.subTest(placeholder=placeholder):
                with tempfile.TemporaryDirectory() as tmp:
                    repo = init_temp_repo(Path(tmp), install_hooks=False)
                    proc = run_commit_msg_only(
                        repo,
                        {
                            "ios/Vipi/Speech/Helper.swift": "struct Helper {}\n",
                            "ios/VipiCryptoTests/HelperTests.swift": "final class T {}\n",
                        },
                        f"feat(speech): add helper\n\nSiblings-Checked: {placeholder}\n",
                    )
                    self.assertNotEqual(proc.returncode, 0)
                    self.assertIn("Siblings-Checked", proc.stderr)

        with tempfile.TemporaryDirectory() as tmp:
            repo = init_temp_repo(Path(tmp), install_hooks=False)
            allowed = run_commit_msg_only(
                repo,
                {
                    "ios/Vipi/Speech/Helper.swift": "struct Helper {}\n",
                    "ios/VipiCryptoTests/HelperTests.swift": "final class T {}\n",
                },
                "feat(speech): add helper\n\n"
                "Siblings-Checked: Helper.swift count < 5 and 1->0 drain audited\n",
            )
            self.assertEqual(allowed.returncode, 0, msg=allowed.stderr)

    def test_blocks_single_platform_drift_and_passes_with_reason(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            repo = init_temp_repo(Path(tmp), install_hooks=False)
            files = {
                "android/app/src/main/java/co/fallsoft/vipi/crypto/SignalKeys.kt": (
                    "package co.fallsoft.vipi.crypto\n"
                ),
                "android/app/src/test/java/co/fallsoft/vipi/SignalKeysTest.kt": (
                    "class SignalKeysTest\n"
                ),
            }
            blocked = run_commit_msg_only(
                repo,
                files,
                "feat(crypto): tweak helper\n\n"
                "Siblings-Checked: SignalKeys.kt and GroupsV2SenderKeys.kt audited\n",
            )
            self.assertNotEqual(blocked.returncode, 0)
            self.assertIn("Single-Platform-Reason", blocked.stderr)

            passed = run_commit_msg_only(
                repo,
                files,
                "feat(crypto): tweak helper\n\n"
                "Siblings-Checked: SignalKeys.kt and GroupsV2SenderKeys.kt audited\n"
                "Single-Platform-Reason: Android-only keystore wrapper refactor\n"
                "KB-Checked: KB-IOS-I13.4, KB-XP-A15.1\n",
            )
            self.assertEqual(passed.returncode, 0, msg=passed.stderr)

    def test_blocks_ui_scroll_edit_without_device_smoke_and_passes_with_it(
        self,
    ) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            repo = init_temp_repo(Path(tmp), install_hooks=False)
            files = {
                "ios/Vipi/Chat/FriendConversationUIState.swift": "struct State {}\n",
                "ios/VipiCryptoTests/StateTests.swift": "final class StateTests {}\n",
            }
            blocked = run_commit_msg_only(
                repo,
                files,
                "chore(chat): adjust state\n\n"
                "Siblings-Checked: FriendConversationView and Timeline checked\n",
            )
            self.assertNotEqual(blocked.returncode, 0)
            self.assertIn("Device-Smoke", blocked.stderr)

            passed_smoke = run_commit_msg_only(
                repo,
                files,
                "chore(chat): adjust state\n\n"
                "Siblings-Checked: FriendConversationView and Timeline checked\n"
                "Device-Smoke: iPhone SE open/scroll/pager, 0 cpu_resource kills\n"
                "KB-Checked: KB-IOS-I16b.1\n",
            )
            self.assertEqual(passed_smoke.returncode, 0, msg=passed_smoke.stderr)

            passed_deferred = run_commit_msg_only(
                repo,
                files,
                "chore(chat): adjust state\n\n"
                "Siblings-Checked: FriendConversationView and Timeline checked\n"
                "Deferred-Device-Smoke: queued for iPhone SE build batch\n"
                "KB-Checked: KB-IOS-I16b.1\n",
            )
            self.assertEqual(passed_deferred.returncode, 0, msg=passed_deferred.stderr)

    def test_blocks_bugfix_missing_red_green_and_passes_with_it(self) -> None:
        for subject in (
            "fix(speech): handle empty clip",
            "RC6-I17: guard replay task",
            "P0: prevent hang",
            "P1 crash in decoder",
            "bug: drop stale event",
        ):
            with self.subTest(subject=subject):
                with tempfile.TemporaryDirectory() as tmp:
                    repo = init_temp_repo(Path(tmp), install_hooks=False)
                    files = {
                        "ios/Vipi/Speech/Clip.swift": "struct Clip {}\n",
                        "ios/VipiCryptoTests/ClipTests.swift": "final class ClipTests {}\n",
                    }
                    blocked = run_commit_msg_only(
                        repo,
                        files,
                        f"{subject}\n\n"
                        "Siblings-Checked: Clip.swift callers checked via git grep\n",
                    )
                    self.assertNotEqual(blocked.returncode, 0)
                    self.assertIn("Red-Green", blocked.stderr)

                    passed = run_commit_msg_only(
                        repo,
                        files,
                        f"{subject}\n\n"
                        "Siblings-Checked: Clip.swift callers checked via git grep\n"
                        "Red-Green: verify-red-green.py failed on base, passed on HEAD\n",
                    )
                    self.assertEqual(passed.returncode, 0, msg=passed.stderr)

    def test_blocks_mega_commit_by_file_count_and_feature_dirs(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            repo = init_temp_repo(Path(tmp), install_hooks=False)
            thirteen_files = {
                f"ios/Vipi/Speech/File{i}.swift": f"struct File{i} {{}}\n"
                for i in range(13)
            }
            thirteen_files["ios/VipiCryptoTests/SpeechTests.swift"] = (
                "final class T {}\n"
            )
            blocked_count = run_commit_msg_only(
                repo,
                thirteen_files,
                "feat(speech): big batch\n\n"
                "Siblings-Checked: all 13 Speech files reviewed\n",
            )
            self.assertNotEqual(blocked_count.returncode, 0)
            self.assertIn("Batch-Reason", blocked_count.stderr)

            passed_count = run_commit_msg_only(
                repo,
                thirteen_files,
                "feat(speech): big batch\n\n"
                "Siblings-Checked: all 13 Speech files reviewed\n"
                "Batch-Reason: atomic rename across Speech subsystem\n",
            )
            self.assertEqual(passed_count.returncode, 0, msg=passed_count.stderr)

        with tempfile.TemporaryDirectory() as tmp:
            repo = init_temp_repo(Path(tmp), install_hooks=False)
            three_dirs = {
                "ios/Vipi/Speech/A.swift": "struct A {}\n",
                "ios/Vipi/Readings/B.swift": "struct B {}\n",
                "ios/Vipi/UI/C.swift": "struct C {}\n",
                "ios/VipiCryptoTests/Tests.swift": "final class T {}\n",
            }
            blocked_dirs = run_commit_msg_only(
                repo,
                three_dirs,
                "feat(multi): cross subsystem change\n\n"
                "Siblings-Checked: A.swift, B.swift, C.swift checked\n",
            )
            self.assertNotEqual(blocked_dirs.returncode, 0)
            self.assertIn("Batch-Reason", blocked_dirs.stderr)

    def test_passes_paired_twin_commit_without_single_platform_reason(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            repo = init_temp_repo(Path(tmp), install_hooks=False)
            proc = run_commit_msg_only(
                repo,
                {
                    "android/app/src/main/java/co/fallsoft/vipi/crypto/SignalKeys.kt": (
                        "package co.fallsoft.vipi.crypto\n"
                    ),
                    "ios/Vipi/Crypto/SignalKeys.swift": "struct SignalKeys {}\n",
                    "ios/VipiCryptoTests/SignalKeysTests.swift": "final class T {}\n",
                },
                "fix(crypto): align marker across platforms\n\n"
                "Siblings-Checked: SignalKeys.kt and SignalKeys.swift updated together\n"
                "Red-Green: verify-red-green.py base failed, HEAD passed\n"
                "KB-Checked: KB-IOS-I13.4, KB-XP-A15.1\n",
            )
            self.assertEqual(proc.returncode, 0, msg=proc.stderr)

    def test_passes_merge_and_revert_and_non_prod_and_ignores_comments(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            repo = init_temp_repo(Path(tmp), install_hooks=False)

            # Non-prod commit passes with no trailers.
            non_prod = run_commit_msg_only(
                repo,
                {"docs/notes.md": "hello\n"},
                "docs: add note\n",
            )
            self.assertEqual(non_prod.returncode, 0, msg=non_prod.stderr)

            # Real merge commit passes even with prod files staged.
            run_cmd(["git", "checkout", "-b", "topic"], cwd=repo)
            write_file(repo / "ios/Vipi/Speech/Topic.swift", "struct Topic {}\n")
            run_cmd(["git", "add", "ios/Vipi/Speech/Topic.swift"], cwd=repo)
            run_cmd(["git", "commit", "-m", "feat: topic"], cwd=repo)
            run_cmd(["git", "checkout", "main"], cwd=repo)
            write_file(repo / "OTHER.md", "main line\n")
            run_cmd(["git", "add", "OTHER.md"], cwd=repo)
            run_cmd(["git", "commit", "-m", "docs: main line"], cwd=repo)
            run_cmd(["git", "merge", "--no-commit", "--no-ff", "topic"], cwd=repo)
            msg_file = repo / ".git/COMMIT_EDITMSG_MERGE"
            msg_file.write_text("Merge branch 'topic'\n", encoding="utf-8")
            merge_proc = run_cmd(
                [str(repo / ".githooks/commit-msg"), str(msg_file)],
                cwd=repo,
                check=False,
            )
            self.assertEqual(merge_proc.returncode, 0, msg=merge_proc.stderr)
            run_cmd(["git", "merge", "--abort"], cwd=repo)

            # Revert commit passes gracefully.
            revert_proc = run_commit_msg_only(
                repo,
                {"ios/Vipi/Speech/Reverted.swift": "struct R {}\n"},
                'Revert "feat: previous change"\n',
            )
            self.assertEqual(revert_proc.returncode, 0, msg=revert_proc.stderr)

            # Commented-out / scissors trailers must NOT satisfy commit-msg.
            comment_proc = run_commit_msg_only(
                repo,
                {
                    "ios/Vipi/Speech/New.swift": "struct New {}\n",
                    "ios/VipiCryptoTests/NewTests.swift": "final class T {}\n",
                },
                "feat(speech): add new\n\n"
                "# Siblings-Checked: ignored comment\n"
                "# ------------------------ >8 ------------------------\n"
                "Siblings-Checked: ignored below scissors\n",
            )
            self.assertNotEqual(comment_proc.returncode, 0)
            self.assertIn("Siblings-Checked", comment_proc.stderr)


class TestPreCommitHook(unittest.TestCase):
    def _build_android_fixture(self, repo: Path) -> None:
        copy_executable(
            ANDROID_ARCH_SCRIPT, repo / "scripts/check-android-architecture.py"
        )
        write_file(
            repo / "android/app/src/main/java/co/fallsoft/vipi/MainActivity.kt",
            "package co.fallsoft.vipi\n\nclass MainActivity\n",
        )
        write_file(
            repo / "android/app/src/main/java/co/fallsoft/vipi/ui/Tokens.kt",
            "package co.fallsoft.vipi.ui\n\nobject Tokens\n",
        )
        write_file(
            repo / "android/app/proguard-rules.pro",
            "-keep class co.fallsoft.vipi.immersion.BergamotNative { *; }\n",
        )
        write_file(
            repo / "android/app/src/main/java/co/fallsoft/vipi/immersion/"
            "BergamotNative.kt",
            "package co.fallsoft.vipi.immersion\n\n"
            "object BergamotNative {\n"
            "    external fun ping(): Int\n"
            "}\n",
        )
        write_file(
            repo / "android/app/src/main/cpp/bergamot_jni.cpp",
            'extern "C" int Java_co_fallsoft_vipi_immersion_BergamotNative_ping() '
            "{ return 0; }\n",
        )
        write_file(
            repo / "android/app/src/main/java/co/fallsoft/vipi/app/VipiApplication.kt",
            "package co.fallsoft.vipi.app\n\n"
            "class VipiApplication {\n"
            '    val legacyWorker = "co.fallsoft.vipi.InboxWorker"\n'
            "}\n",
        )
        write_file(
            repo / "android/app/src/main/AndroidManifest.xml",
            '<manifest package="co.fallsoft.vipi">\n'
            '  <application android:name=".app.VipiApplication">\n'
            '    <activity android:name=".MainActivity" />\n'
            '    <service android:name=".notifications.VipiMessagingService" />\n'
            '    <provider android:name="androidx.work.WorkManagerInitializer" />\n'
            "  </application>\n"
            "</manifest>\n",
        )
        write_file(
            repo / "android/app/src/main/res/values/strings.xml",
            '<resources><string name="app_name">Vipi</string></resources>\n',
        )
        write_file(
            repo / "android/app/build.gradle.kts",
            'android { defaultConfig { ndk { abiFilters += listOf("arm64-v8a") } } }\n',
        )
        write_file(
            repo / "android/core/src/main/kotlin/co/fallsoft/vipi/core/Core.kt",
            "package co.fallsoft.vipi.core\n\nobject Core\n",
        )
        run_cmd(
            [
                "python3",
                str(repo / "scripts/check-android-architecture.py"),
                "--write-baseline",
            ],
            cwd=repo,
        )
        run_cmd(["git", "add", "."], cwd=repo)
        run_cmd(
            [
                "git",
                "commit",
                "--no-verify",
                "-m",
                "chore: seed valid android fixture",
            ],
            cwd=repo,
        )

    def test_pre_commit_blocks_real_android_architecture_violation(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            repo = init_temp_repo(Path(tmp), install_hooks=True)
            self._build_android_fixture(repo)

            # Valid Android file passes pre-commit (commit-msg also satisfied).
            clean = stage_and_commit(
                repo,
                {
                    "android/app/src/main/java/co/fallsoft/vipi/ui/Clean.kt": (
                        "package co.fallsoft.vipi.ui\n\nclass Clean\n"
                    ),
                    "android/app/src/test/java/co/fallsoft/vipi/CleanTest.kt": (
                        "class CleanTest\n"
                    ),
                },
                "chore(ui): add clean helper\n\n"
                "Siblings-Checked: Clean.kt standalone ui helper\n",
            )
            self.assertEqual(clean.returncode, 0, msg=clean.stdout + clean.stderr)

            # Real violation (GlobalScope.launch + 2-arg startForeground) is blocked.
            bad = stage_and_commit(
                repo,
                {
                    "android/app/src/main/java/co/fallsoft/vipi/media/BadService.kt": (
                        "package co.fallsoft.vipi.media\n\n"
                        "fun bad() {\n"
                        "    GlobalScope.launch {}\n"
                        "    startForeground(1, notif)\n"
                        "}\n"
                    ),
                    "android/app/src/test/java/co/fallsoft/vipi/BadTest.kt": (
                        "class BadTest\n"
                    ),
                },
                "chore(media): bad service\n\n"
                "Siblings-Checked: BadService.kt fixture\n",
            )
            self.assertNotEqual(bad.returncode, 0)
            combined = bad.stdout + bad.stderr
            self.assertIn("Android architecture check failed", combined)
            self.assertTrue(
                "GlobalScope" in combined or "startForeground" in combined,
                msg=combined,
            )

    def test_pre_commit_runs_script_tests_and_prints_blast_radius(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            repo = init_temp_repo(Path(tmp), install_hooks=True)
            marker = repo / ".ran-markers.log"
            write_file(
                repo / "scripts/test-quality-gates.py",
                "from pathlib import Path\n"
                "with Path('.ran-markers.log').open('a') as f: f.write('quality\\n')\n",
                executable=True,
            )
            write_file(
                repo / "scripts/test-hooks-and-blast-radius.py",
                "from pathlib import Path\n"
                "with Path('.ran-markers.log').open('a') as f: f.write('hooks\\n')\n",
                executable=True,
            )
            write_file(repo / "qa/sample.txt", "sample\n")
            run_cmd(
                [
                    "git",
                    "add",
                    "scripts/test-quality-gates.py",
                    "scripts/test-hooks-and-blast-radius.py",
                    "qa/sample.txt",
                ],
                cwd=repo,
            )
            proc = run_cmd(
                ["git", "commit", "-m", "test: trigger scripts gate"],
                cwd=repo,
                check=False,
            )
            self.assertEqual(proc.returncode, 0, msg=proc.stdout + proc.stderr)
            self.assertIn("Blast radius:", proc.stdout + proc.stderr)
            ran = marker.read_text(encoding="utf-8").splitlines()
            self.assertEqual(ran, ["quality", "hooks"])

    def test_pre_commit_blocks_partial_staging_without_stashing(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            repo = init_temp_repo(Path(tmp), install_hooks=True)
            note = repo / "docs/partial.md"
            write_file(note, "staged content\n")
            run_cmd(["git", "add", "docs/partial.md"], cwd=repo)
            write_file(note, "staged content\nunstaged edit\n")

            blocked = run_cmd(
                ["git", "commit", "-m", "docs: partial edit"],
                cwd=repo,
                check=False,
            )
            self.assertNotEqual(blocked.returncode, 0)
            self.assertIn("Partial staging detected", blocked.stderr)
            self.assertIn("docs/partial.md", blocked.stderr)
            # Read-only guard must leave working-tree edits intact.
            self.assertEqual(
                note.read_text(encoding="utf-8"),
                "staged content\nunstaged edit\n",
            )

            run_cmd(["git", "add", "docs/partial.md"], cwd=repo)
            passed = run_cmd(
                ["git", "commit", "-m", "docs: full edit"],
                cwd=repo,
                check=False,
            )
            self.assertEqual(passed.returncode, 0, msg=passed.stdout + passed.stderr)


if __name__ == "__main__":
    unittest.main()
