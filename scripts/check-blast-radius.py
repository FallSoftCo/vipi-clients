#!/usr/bin/env python3
"""Report Vipi Clients blast-radius seams, cross-platform parity risk, and device-smoke gates."""

from __future__ import annotations

import argparse
from dataclasses import dataclass
import fnmatch
import json
from pathlib import Path, PurePosixPath
import subprocess
import sys
from typing import Any


@dataclass(frozen=True)
class Seam:
    id: str
    title: str
    failure_patterns: tuple[str, ...]
    cross_platform: bool
    requires_device_smoke: bool
    device_smoke_guidance: str
    notes: str
    coupled_android: tuple[str, ...] = ()
    coupled_ios: tuple[str, ...] = ()
    coupled_protocol: tuple[str, ...] = ()
    extra_globs: tuple[str, ...] = ()

    @property
    def all_coupled(self) -> tuple[str, ...]:
        seen: dict[str, None] = {}
        for path in (
            *self.coupled_android,
            *self.coupled_ios,
            *self.coupled_protocol,
        ):
            seen[path] = None
        return tuple(seen)


SEAMS: tuple[Seam, ...] = (
    Seam(
        id="ios-message-vault-lifecycle",
        title="iOS MessageVault callers & 0xdead10cc background suspend guard",
        failure_patterns=("I16.1-I16.3", "I15.1-I15.2", "0xdead10cc"),
        cross_platform=False,
        requires_device_smoke=True,
        device_smoke_guidance=(
            "Real iOS device open/background/NSE-commit smoke; 0 0xdead10cc kills."
        ),
        notes=(
            "Check 0xdead10cc suspend guard across ALL MessageVault callers "
            "(run `git grep -l MessageVault -- ios/`)."
        ),
        coupled_ios=(
            "ios/Vipi/Chat/MessageVault.swift",
            "ios/Vipi/Chat/ChatSession+Lifecycle.swift",
            "ios/Vipi/Chat/ChatSession+Messaging.swift",
            "ios/Vipi/Chat/ConversationHistory.swift",
            "ios/Vipi/Chat/ChatActivityEvents.swift",
            "ios/Vipi/Chat/ChatSession+Immersion.swift",
            "ios/Vipi/Immersion/ConversationImmersion.swift",
            "ios/Vipi/Immersion/ConversationImmersion+Cache.swift",
            "ios/Vipi/Immersion/ConversationImmersion+DraftLens.swift",
            "ios/Vipi/Immersion/ConversationImmersion+Queue.swift",
            "ios/Vipi/Immersion/ConversationImmersion+Romanized.swift",
            "ios/Vipi/Immersion/ConversationImmersion+Translation.swift",
            "ios/Vipi/Immersion/ConversationImmersionViews.swift",
            "ios/Vipi/Groups/GroupsStore.swift",
            "ios/Vipi/Notifications/NotificationServiceProcessor.swift",
            "ios/Vipi/Immersion/SpacedExposureStore.swift",
            "ios/Vipi/Immersion/IncrementalWords.swift",
        ),
        extra_globs=("ios/Vipi/Immersion/ConversationImmersion*.swift",),
    ),
    Seam(
        id="ios-pushkit-callkit-reset-epoch",
        title="iOS PushKit/CallKit resetEpoch across async watchdog & handoff paths",
        failure_patterns=("I15.3", "d7ea5fd2"),
        cross_platform=False,
        requires_device_smoke=True,
        device_smoke_guidance=(
            "Real iPhone SE locked/cold-launch PushKit + CallKit reset smoke; "
            "0 .ips crashes."
        ),
        notes=(
            "Capture and verify resetEpoch across ALL async watchdog, resolution, "
            "and handoff paths plus CallKitBridge.swift."
        ),
        coupled_ios=(
            "ios/Vipi/Notifications/PushKitBridge.swift",
            "ios/Vipi/Media/CallKitBridge.swift",
            "ios/Vipi/Notifications/NotificationServiceProcessor.swift",
        ),
    ),
    Seam(
        id="android-headless-call-fgs",
        title="Android API 34+ typed FGS, terminal HANGUP durability & sign-out order",
        failure_patterns=("A12.1", "A15.3", "RC6-A15"),
        cross_platform=False,
        requires_device_smoke=True,
        device_smoke_guidance=(
            "Real Pixel 6 lock-screen incoming call decline/miss & sign-out smoke; "
            "0 MissingForegroundServiceTypeException / ANRs."
        ),
        notes=(
            "Keep API 34+ typed foregroundServiceType on every startForeground(, "
            "separate durable terminal HANGUP queue, and onAccountSignedOut ordering."
        ),
        coupled_android=(
            "android/app/src/main/java/co/fallsoft/vipi/chat/VoiceCallController.kt",
            "android/app/src/main/java/co/fallsoft/vipi/chat/HeadlessCallHangupFlush.kt",
            "android/app/src/main/java/co/fallsoft/vipi/notifications/"
            "IncomingCallActionReceiver.kt",
            "android/app/src/main/java/co/fallsoft/vipi/media/CallForegroundService.kt",
        ),
    ),
    Seam(
        id="gv2-sender-keys-and-signal-keys",
        title="Cross-platform GV2 sender keys, SignalKeys & peer recovery markers",
        failure_patterns=("A15.1", "A15.2", "A12.4", "I12b.1", "I13.4"),
        cross_platform=True,
        requires_device_smoke=False,
        device_smoke_guidance="",
        notes=(
            "Maintain parity for ACCEPTED_UNVERIFIED_MARKER, "
            '"peer-recovery-needed", KIND_SK_SKIP (no unpurged "group-sk-skip"), '
            "and qa/protocol/groups-v2-vectors-v1.json."
        ),
        coupled_android=(
            "android/app/src/main/java/co/fallsoft/vipi/crypto/SignalKeys.kt",
            "android/app/src/main/java/co/fallsoft/vipi/groups/GroupsV2SenderKeys.kt",
            "android/app/src/main/java/co/fallsoft/vipi/groups/"
            "GroupsV2SkdmDistributor.kt",
            "android/app/src/main/java/co/fallsoft/vipi/chat/PeerPaymentProfileStore.kt",
            "android/app/src/main/java/co/fallsoft/vipi/crypto/GroupsVaultKinds.kt",
        ),
        coupled_ios=(
            "ios/Vipi/Crypto/SignalKeys.swift",
            "ios/Vipi/Groups/GroupsV2SenderKeys.swift",
            "ios/Vipi/Groups/GroupsV2SenderKeys+Quarantine.swift",
            "ios/Vipi/Chat/PeerPaymentProfileStore.swift",
        ),
        coupled_protocol=("qa/protocol/groups-v2-vectors-v1.json",),
    ),
    Seam(
        id="sealed-receipt-outbox-drain",
        title="Cross-platform sealed-receipt partial-cache drain & terminal 4xx drops",
        failure_patterns=("I16.4", "A15.6", "I13.3", "A12.3", "d118f3a1", "95972471"),
        cross_platform=True,
        requires_device_smoke=False,
        device_smoke_guidance="",
        notes=(
            "Verify partial-cache drain loop makes strict progress until empty, "
            "respects certExpiresMs, and drops terminal 4xx without advancing ratchet."
        ),
        coupled_android=(
            "android/app/src/main/java/co/fallsoft/vipi/chat/SealedReceiptOutbox.kt",
            "android/app/src/main/java/co/fallsoft/vipi/chat/ChatSessionLifecycle.kt",
            "android/app/src/main/java/co/fallsoft/vipi/crypto/MessagingCore.kt",
        ),
        coupled_ios=(
            "ios/Vipi/Chat/MessagingCore.swift",
            "ios/Vipi/Chat/ChatActivityEvents.swift",
            "ios/Vipi/Chat/ChatSession+PreviewsAndFeedback.swift",
        ),
        coupled_protocol=("qa/protocol/wire-vectors-v1.json",),
    ),
    Seam(
        id="auth-reauth-and-signout",
        title="Cross-platform auth reauthentication & unconditional Sign out hatches",
        failure_patterns=("A15b.1", "A15b.2", "801a83c3", "A10", "f9074fee"),
        cross_platform=True,
        requires_device_smoke=True,
        device_smoke_guidance=(
            "Real device reauth/fallback + Settings unconditional Sign out smoke "
            "(including null userID / half-signed-out state)."
        ),
        notes=(
            "Preserve max_age=0, login_hint on email/magic-auth fallback, and "
            "unconditional Sign out escape hatch across both platforms."
        ),
        coupled_android=(
            "android/app/src/main/java/co/fallsoft/vipi/auth/IdentityAuthority.kt",
            "android/app/src/main/java/co/fallsoft/vipi/auth/Authentication.kt",
            "android/app/src/main/java/co/fallsoft/vipi/app/MamboAccountSheet.kt",
            "android/app/src/main/java/co/fallsoft/vipi/app/SettingsScreen.kt",
            "android/app/src/main/java/co/fallsoft/vipi/auth/ReauthenticationCard.kt",
            "android/app/src/main/java/co/fallsoft/vipi/chat/ChatsInbox.kt",
            "android/app/src/main/java/co/fallsoft/vipi/chat/ProfileSetupScreen.kt",
        ),
        coupled_ios=(
            "ios/Vipi/Auth/IdentityModels.swift",
            "ios/Vipi/Auth/AuthenticationManager.swift",
            "ios/Vipi/Auth/AuthenticationManager+MagicAuth.swift",
            "ios/Vipi/Auth/AuthenticationManager+Refresh.swift",
            "ios/Vipi/App/SettingsView.swift",
            "ios/Vipi/App/OnboardingAccountSheet.swift",
        ),
    ),
    Seam(
        id="android-push-eligibility",
        title="Android single push-registration eligibility predicate",
        failure_patterns=("A15.4", "A15.5", "RC6-A15"),
        cross_platform=False,
        requires_device_smoke=True,
        device_smoke_guidance=(
            "Real Pixel 6 push opt-out / calls-only / token-recovery smoke."
        ),
        notes=(
            "Route registration, auto-init, worker, and retired-token recovery "
            "through one predicate: allowed || incomingCallAllowed."
        ),
        coupled_android=(
            "android/app/src/main/java/co/fallsoft/vipi/notifications/PushDelivery.kt",
            "android/app/src/main/java/co/fallsoft/vipi/notifications/InboxWorker.kt",
            "android/app/src/main/java/co/fallsoft/vipi/app/VipiModel.kt",
            "android/app/src/main/java/co/fallsoft/vipi/notifications/"
            "NotificationSetup.kt",
        ),
    ),
    Seam(
        id="core-wire-receipt-and-collab-vectors",
        title="Cross-platform core receipt OCR, payment profile & collab CRDT parity",
        failure_patterns=("I12b.1", "A11.1-A11.3", "I11a"),
        cross_platform=True,
        requires_device_smoke=False,
        device_smoke_guidance="",
        notes=(
            "Keep Kotlin :core and Swift VipiCore pinned to shared vectors in "
            "qa/protocol/receipt-currency-vectors-v1.json and wire-vectors-v1.json."
        ),
        coupled_android=(
            "android/core/src/main/kotlin/co/fallsoft/vipi/chat/ReceiptLayoutParser.kt",
            "android/core/src/main/kotlin/co/fallsoft/vipi/chat/PaymentProfileCore.kt",
            "android/core/src/main/kotlin/co/fallsoft/vipi/chat/VipiCollabMerge.kt",
        ),
        coupled_ios=(
            "ios/VipiCore/Sources/VipiCore/ReceiptLayoutParser.swift",
            "ios/VipiCore/Sources/VipiCore/PaymentProfileCore.swift",
            "ios/VipiCore/Sources/VipiCore/VipiCollabMerge.swift",
        ),
        coupled_protocol=(
            "qa/protocol/receipt-currency-vectors-v1.json",
            "qa/protocol/wire-vectors-v1.json",
        ),
    ),
    Seam(
        id="ios-conversation-ui-scroll-state",
        title="iOS conversation UI, @Observable state & ScrollPosition CPU-spin seam",
        failure_patterns=("I10b", "0a2c6054", "I16b.1", "I16b.2", "c45c2469"),
        cross_platform=False,
        requires_device_smoke=True,
        device_smoke_guidance=(
            "Real 375pt iPhone SE open/scroll/pager smoke; verify 0 cpu_resource kills "
            "and 0 .ips crashes."
        ),
        notes=(
            "Never move SwiftUI-owned ScrollPosition/FocusState/ScrollViewProxy/"
            "TextSelection into @Observable."
        ),
        coupled_ios=(
            "ios/Vipi/App/ConnectedChatRoot.swift",
            "ios/Vipi/App/HomeView.swift",
            "ios/Vipi/Chat/FriendConversationView.swift",
            "ios/Vipi/Chat/FriendConversationUIState.swift",
            "ios/Vipi/Chat/FriendConversationTimeline.swift",
            "ios/Vipi/Chat/FriendConversationScrolling.swift",
            "ios/Vipi/Chat/FriendConversationQoL.swift",
            "ios/Vipi/Groups/GroupConversationView.swift",
            "ios/Vipi/Groups/GroupConversationUIState.swift",
        ),
        extra_globs=(
            "ios/Vipi/Chat/FriendConversation*.swift",
            "ios/Vipi/Groups/GroupConversation*.swift",
        ),
    ),
)


def normalize_path(raw: str) -> str:
    cleaned = raw.strip().replace("\\", "/")
    while cleaned.startswith("./"):
        cleaned = cleaned[2:]
    return cleaned


def run_git(repo_root: Path | None, args: list[str]) -> str:
    cmd = ["git"]
    if repo_root is not None:
        cmd.extend(["-C", str(repo_root)])
    cmd.extend(args)
    result = subprocess.run(cmd, capture_output=True, text=True, check=False)
    if result.returncode != 0:
        detail = result.stderr.strip() or result.stdout.strip() or "git command failed"
        raise RuntimeError(f"{' '.join(cmd)} failed ({result.returncode}): {detail}")
    return result.stdout


def detect_repo_root(explicit_repo: Path | None) -> Path | None:
    if explicit_repo is not None:
        return explicit_repo.resolve()
    result = subprocess.run(
        ["git", "rev-parse", "--show-toplevel"],
        capture_output=True,
        text=True,
        check=False,
    )
    if result.returncode == 0 and result.stdout.strip():
        return Path(result.stdout.strip()).resolve()
    return Path(__file__).resolve().parents[1]


def list_staged_files(repo_root: Path) -> list[str]:
    output = run_git(repo_root, ["diff", "--cached", "--name-only", "--no-renames"])
    return sorted(
        {normalize_path(line) for line in output.splitlines() if line.strip()}
    )


def list_rev_files(repo_root: Path, rev: str) -> list[str]:
    if ".." in rev:
        output = run_git(repo_root, ["diff", "--name-only", "--no-renames", rev])
    else:
        output = run_git(
            repo_root,
            [
                "diff-tree",
                "--root",
                "--no-commit-id",
                "--name-only",
                "-r",
                "--no-renames",
                rev,
            ],
        )
    return sorted(
        {normalize_path(line) for line in output.splitlines() if line.strip()}
    )


def match_file_against_seam(path: str, seam: Seam, allow_basename: bool) -> bool:
    coupled = seam.all_coupled
    if path in coupled:
        return True
    if any(fnmatch.fnmatchcase(path, pattern) for pattern in seam.extra_globs):
        return True
    if allow_basename and "/" not in path:
        return any(PurePosixPath(entry).name == path for entry in coupled)
    return False


def classify_platform(path: str, seam: Seam, allow_basename: bool) -> set[str]:
    platforms: set[str] = set()
    if path.startswith("android/") or (
        allow_basename
        and "/" not in path
        and any(PurePosixPath(entry).name == path for entry in seam.coupled_android)
    ):
        platforms.add("android")
    if path.startswith("ios/") or (
        allow_basename
        and "/" not in path
        and any(PurePosixPath(entry).name == path for entry in seam.coupled_ios)
    ):
        platforms.add("ios")
    if path.startswith("qa/protocol/") or (
        allow_basename
        and "/" not in path
        and any(PurePosixPath(entry).name == path for entry in seam.coupled_protocol)
    ):
        platforms.add("protocol")
    return platforms


def analyze_files(files: list[str], *, allow_basename: bool = False) -> dict[str, Any]:
    normalized = sorted({normalize_path(f) for f in files if normalize_path(f)})

    matched_seams: list[dict[str, Any]] = []
    all_coupled: set[str] = set()
    parity_risk_seams: list[str] = []
    device_smoke_seams: list[str] = []

    for seam in SEAMS:
        hits = [
            f
            for f in normalized
            if match_file_against_seam(f, seam, allow_basename=allow_basename)
        ]
        if not hits:
            continue

        all_coupled.update(seam.all_coupled)
        missing_platforms: list[str] = []
        single_platform_parity_risk = False

        if seam.cross_platform:
            touched_platforms: set[str] = set()
            for hit in hits:
                touched_platforms.update(
                    classify_platform(hit, seam, allow_basename=allow_basename)
                )
            has_android = "android" in touched_platforms
            has_ios = "ios" in touched_platforms
            has_protocol = "protocol" in touched_platforms

            if has_android and not has_ios:
                missing_platforms.append("ios")
            elif has_ios and not has_android:
                missing_platforms.append("android")
            elif has_protocol and not (has_android and has_ios):
                missing_platforms.extend(["android", "ios"])
            single_platform_parity_risk = bool(missing_platforms)

        if single_platform_parity_risk:
            parity_risk_seams.append(seam.id)
        if seam.requires_device_smoke:
            device_smoke_seams.append(seam.id)

        matched_seams.append(
            {
                "id": seam.id,
                "title": seam.title,
                "failure_patterns": list(seam.failure_patterns),
                "cross_platform": seam.cross_platform,
                "requires_device_smoke": seam.requires_device_smoke,
                "single_platform_parity_risk": single_platform_parity_risk,
                "matched_files": hits,
                "coupled_files": list(seam.all_coupled),
                "coupled_android": list(seam.coupled_android),
                "coupled_ios": list(seam.coupled_ios),
                "coupled_protocol": list(seam.coupled_protocol),
                "missing_platforms": missing_platforms,
                "device_smoke_guidance": seam.device_smoke_guidance,
                "notes": seam.notes,
            }
        )

    matched_set = set(normalized)
    if allow_basename:
        unchecked = sorted(
            path
            for path in all_coupled
            if path not in matched_set and PurePosixPath(path).name not in matched_set
        )
    else:
        unchecked = sorted(path for path in all_coupled if path not in matched_set)

    return {
        "files": normalized,
        "matched_seams": matched_seams,
        "coupled_files": sorted(all_coupled),
        "unchecked_coupled_files": unchecked,
        "is_single_platform_parity_risk": bool(parity_risk_seams),
        "parity_risk_seams": parity_risk_seams,
        "requires_device_smoke": bool(device_smoke_seams),
        "device_smoke_seams": device_smoke_seams,
    }


def format_human(report: dict[str, Any]) -> str:
    seams = report["matched_seams"]
    if not seams:
        return (
            f"Blast radius: {len(report['files'])} file(s) inspected; "
            "no high-risk coupled seam matched."
        )

    lines: list[str] = [
        f"Blast radius: {len(seams)} seam(s) matched across "
        f"{len(report['files'])} file(s)."
    ]
    for seam in seams:
        flags: list[str] = []
        if seam["single_platform_parity_risk"]:
            missing = ", ".join(seam["missing_platforms"])
            flags.append(f"PARITY_RISK missing {missing}")
        if seam["requires_device_smoke"]:
            flags.append("DEVICE_SMOKE_REQUIRED")
        flag_suffix = f" [{' | '.join(flags)}]" if flags else ""
        patterns = ", ".join(seam["failure_patterns"])
        lines.append(f"\n- {seam['id']} ({patterns}){flag_suffix}")
        lines.append(f"  {seam['title']}")
        lines.append(f"  Matched: {', '.join(seam['matched_files'])}")
        lines.append(f"  Note: {seam['notes']}")
        if seam["requires_device_smoke"] and seam["device_smoke_guidance"]:
            lines.append(f"  Smoke: {seam['device_smoke_guidance']}")
        coupled_not_hit = [
            f for f in seam["coupled_files"] if f not in seam["matched_files"]
        ]
        if coupled_not_hit:
            lines.append("  Coupled siblings to audit:")
            for path in coupled_not_hit:
                lines.append(f"    - {path}")

    if report["is_single_platform_parity_risk"]:
        lines.append(
            "\nACTION: Single-platform parity risk detected — update the twin platform "
            "or qa/protocol/, or add `Single-Platform-Reason: <reason>`."
        )
    if report["requires_device_smoke"]:
        lines.append(
            "ACTION: Real-device smoke required — add "
            "`Device-Smoke: <device + flow + result>` or "
            "`Deferred-Device-Smoke: <reason>`."
        )
    return "\n".join(lines)


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(description=__doc__)
    source = parser.add_mutually_exclusive_group(required=True)
    source.add_argument(
        "--staged",
        action="store_true",
        help="Inspect currently staged git paths.",
    )
    source.add_argument(
        "--rev",
        type=str,
        help="Inspect paths changed in a commit SHA/ref or git diff range (a..b).",
    )
    source.add_argument(
        "--files",
        nargs="+",
        help="Inspect an explicit list of repo-relative paths (or bare filenames).",
    )
    parser.add_argument(
        "--repo",
        type=Path,
        default=None,
        help="Git repository root (defaults to current git worktree).",
    )
    parser.add_argument(
        "--json",
        action="store_true",
        help="Emit machine-readable JSON instead of human summary.",
    )
    return parser


def main(argv: list[str] | None = None) -> int:
    parser = build_parser()
    args = parser.parse_args(argv)

    try:
        if args.staged:
            repo_root = detect_repo_root(args.repo)
            if repo_root is None:
                raise RuntimeError("Could not determine git repository root.")
            files = list_staged_files(repo_root)
            allow_basename = False
        elif args.rev is not None:
            repo_root = detect_repo_root(args.repo)
            if repo_root is None:
                raise RuntimeError("Could not determine git repository root.")
            files = list_rev_files(repo_root, args.rev)
            allow_basename = False
        else:
            files = list(args.files)
            allow_basename = True
    except RuntimeError as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        return 2

    report = analyze_files(files, allow_basename=allow_basename)
    if args.json:
        print(json.dumps(report, indent=2, sort_keys=True))
    else:
        print(format_human(report))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
