#!/usr/bin/env python3
"""End-to-end negative & positive tests proving every iOS, Android, and Python quality gate catches real violations."""

from __future__ import annotations

import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

REPO_ROOT = Path(__file__).resolve().parents[1]
IOS_SCRIPT = REPO_ROOT / "scripts/check-ios-structure.py"
ANDROID_SCRIPT = REPO_ROOT / "scripts/check-android-architecture.py"
PYTHON_SCRIPT = REPO_ROOT / "scripts/check-python-architecture.py"


def write_text(path: Path, content: str) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(content, encoding="utf-8")


def run_gate(
    script: Path, root: Path, extra_args: list[str] | None = None
) -> subprocess.CompletedProcess[str]:
    cmd = [sys.executable, str(script), "--root", str(root)]
    if extra_args:
        cmd.extend(extra_args)
    return subprocess.run(
        cmd, cwd=REPO_ROOT, capture_output=True, text=True, check=False
    )


def scaffold_clean_ios_repo(root: Path) -> None:
    write_text(
        root / "ios/project.yml",
        "targets:\n  Vipi:\n    sources:\n      - path: Vipi\n",
    )
    write_text(
        root / "ios/Vipi/ThirdPartyNotices/index.json",
        json.dumps(
            [
                {
                    "id": "sample",
                    "title": "Sample Lib",
                    "file": "sample.txt",
                    "origin": "https://example.com",
                }
            ]
        ),
    )
    write_text(root / "ios/Vipi/ThirdPartyNotices/sample.txt", "MIT License\n")
    write_text(
        root / "ios/Vipi/DebugQualification/DebugHarness.swift",
        "#if DEBUG\nimport Foundation\nenum DebugHarness {}\n#endif\n",
    )
    write_text(
        root / "ios/Vipi/UI/VipiDesign.swift",
        "import SwiftUI\nenum VipiDesign {\n    static let spacing: CGFloat = 8\n}\n",
    )
    write_text(
        root / "ios/Vipi/Crypto/CryptoEngine.swift",
        "import Foundation\nstruct CryptoEngine {\n    func seal() -> Data { Data() }\n}\n",
    )
    write_text(
        root / "ios/Vipi/Transport/BoundedHTTPClient.swift",
        "import Foundation\nenum BoundedHTTPClient {\n    static func make() -> URLSession {\n        URLSession(configuration: .ephemeral)\n    }\n}\n",
    )
    # Cohesive 900-LOC file proving the retired 700 LOC cap does NOT fail or warn.
    cohesive_lines = [
        "import SwiftUI",
        "struct ChatType {",
        "    @State private var counter = 0",
    ]
    cohesive_lines.extend(f"    let field{i} = {i}" for i in range(895))
    cohesive_lines.append("}")
    write_text(root / "ios/Vipi/Chat/ChatType.swift", "\n".join(cohesive_lines) + "\n")
    write_text(
        root / "ios/Vipi/Groups/GroupsType.swift",
        "import Foundation\nstruct GroupsType {}\n",
    )
    write_text(
        root / "ios/VipiCore/Sources/VipiCore/PureCore.swift",
        "// Comment mentioning import UIKit must not trigger false positive.\n"
        "import Foundation\nimport CryptoKit\npublic struct PureCore {}\n",
    )
    write_text(
        root / "qa/quality/ios-baseline.json",
        json.dumps(
            {
                "schema_version": 1,
                "internal_state_vars": {},
                "empty_catch_blocks": {},
                "complex_functions": {},
                "dag_back_edges": {},
                "dag_all_edges": {},
            },
            indent=2,
        )
        + "\n",
    )


def scaffold_clean_android_repo(root: Path) -> None:
    app_java = root / "android/app/src/main/java/co/fallsoft/vipi"
    write_text(
        app_java / "MainActivity.kt",
        "package co.fallsoft.vipi\nclass MainActivity\n",
    )
    write_text(
        app_java / "app/VipiApplication.kt",
        'package co.fallsoft.vipi.app\nclass VipiApplication { val legacy = "co.fallsoft.vipi.InboxWorker" }\nclass VipiModel\n',
    )
    write_text(
        app_java / "transport/VipiHttpClients.kt",
        "package co.fallsoft.vipi.transport\nobject VipiHttpClients { fun build() = OkHttpClient.Builder() }\n",
    )
    write_text(
        app_java / "speech/SwahiliSpeech.kt",
        "package co.fallsoft.vipi.speech\nobject SwahiliSpeech { external fun synth(): Int }\n",
    )
    write_text(
        root / "android/app/src/main/cpp/swahili_jni.cpp",
        'extern "C" int Java_co_fallsoft_vipi_speech_SwahiliSpeech_synth() { return 0; }\n',
    )
    write_text(
        app_java / "immersion/BergamotNative.kt",
        "package co.fallsoft.vipi.immersion\nobject BergamotNative { external fun translate(): Int }\n",
    )
    write_text(
        root / "android/app/src/main/cpp/bergamot_jni.cpp",
        'extern "C" int Java_co_fallsoft_vipi_immersion_BergamotNative_translate() { return 0; }\n',
    )
    write_text(
        root / "android/app/proguard-rules.pro",
        "-keep class co.fallsoft.vipi.speech.SwahiliSpeech$Job { *; }\n"
        "-keep class co.fallsoft.vipi.immersion.BergamotNative { *; }\n",
    )
    write_text(
        root / "android/app/src/main/AndroidManifest.xml",
        "<manifest>\n"
        '  <application android:name=".app.VipiApplication">\n'
        '    <activity android:name=".MainActivity"/>\n'
        '    <service android:name=".notifications.VipiMessagingService"/>\n'
        '    <provider android:name="androidx.work.WorkManagerInitializer"/>\n'
        "  </application>\n"
        "</manifest>\n",
    )
    write_text(
        root / "android/app/src/main/res/values/strings.xml",
        '<resources><string name="app_name">Vipi</string></resources>\n',
    )
    # Cohesive 1,000-LOC file proving retired 800 LOC cap does not fail + suspendRunCatching is clean.
    chat_lines = [
        "package co.fallsoft.vipi.chat",
        "class ChatSession {",
        "    suspend fun safeOp(): Result<Int> = suspendRunCatching { 42 }",
    ]
    chat_lines.extend(f"    val field{i}: Int = {i}" for i in range(995))
    chat_lines.append("}")
    write_text(app_java / "chat/ChatSession.kt", "\n".join(chat_lines) + "\n")
    write_text(
        app_java / "groups/GroupsSession.kt",
        "package co.fallsoft.vipi.groups\nclass GroupsSession\n",
    )
    write_text(
        app_java / "media/MediaStore.kt",
        "package co.fallsoft.vipi.media\nclass MediaStore\n",
    )
    write_text(
        app_java / "notifications/Notify.kt",
        "package co.fallsoft.vipi.notifications\nclass Notify\n",
    )
    write_text(
        app_java / "backup/BackupStore.kt",
        "package co.fallsoft.vipi.backup\nclass BackupStore\n",
    )
    write_text(
        root / "android/core/src/main/kotlin/co/fallsoft/vipi/core/PureCore.kt",
        "package co.fallsoft.vipi.core\nclass PureCore\n",
    )
    write_text(
        root / "qa/quality/android-baseline.json",
        json.dumps(
            {
                "schema_version": 1,
                "suspend_run_catching": {},
                "empty_catch_blocks": {},
                "state_class_extensions": {},
                "long_parameter_lists": {},
                "complex_functions": {},
                "dag_back_edges": {},
                "dag_all_edges": {},
            },
            indent=2,
        )
        + "\n",
    )


def scaffold_clean_python_repo(root: Path) -> None:
    # Cohesive 900-LOC Python file proving retired 600 LOC cap does not fail.
    lines = [
        '"""Clean ingest helper module."""',
        "def public_helper(x: int) -> int:",
        "    return x + 1",
    ]
    lines.extend(f"CONST_{i} = {i}" for i in range(895))
    write_text(root / "ops/pronunciation_ingest/helper.py", "\n".join(lines) + "\n")
    write_text(
        root / "ops/pronunciation_ingest/worker.py",
        '"""Clean worker."""\nfrom ops.pronunciation_ingest.helper import public_helper\n\ndef run(x: int) -> int:\n    return public_helper(x)\n',
    )
    write_text(
        root / "qa/quality/python-baseline.json",
        json.dumps(
            {
                "schema_version": 1,
                "c901_complexity": {},
                "ruff_diagnostics": {},
                "private_cross_imports": {},
                "hardcoded_paths": {},
            },
            indent=2,
        )
        + "\n",
    )


class IosQualityGateTests(unittest.TestCase):
    def test_clean_ios_passes_including_900_loc_cohesive_file(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scaffold_clean_ios_repo(root)
            res = run_gate(IOS_SCRIPT, root, ["--skip-swift-format"])
            self.assertEqual(res.returncode, 0, msg=res.stderr + res.stdout)

    def test_vipicore_purity_rejects_uikit_import(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scaffold_clean_ios_repo(root)
            write_text(
                root / "ios/VipiCore/Sources/VipiCore/Leak.swift",
                "import Foundation\nimport UIKit\npublic struct Leak {}\n",
            )
            res = run_gate(IOS_SCRIPT, root, ["--skip-swift-format"])
            self.assertNotEqual(res.returncode, 0)
            self.assertIn("VipiCore purity violation", res.stderr)
            self.assertIn("UIKit", res.stderr)

    def test_pooled_http_rejects_urlsession_shared_and_raw_config(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scaffold_clean_ios_repo(root)
            write_text(
                root / "ios/Vipi/Chat/BadShared.swift",
                "import Foundation\nlet s = URLSession.shared\n",
            )
            res = run_gate(IOS_SCRIPT, root, ["--skip-swift-format"])
            self.assertNotEqual(res.returncode, 0)
            self.assertIn("URLSession.shared is forbidden", res.stderr)

        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scaffold_clean_ios_repo(root)
            write_text(
                root / "ios/Vipi/Chat/BadConfig.swift",
                "import Foundation\nlet s = URLSession(\n    configuration: .ephemeral\n)\n",
            )
            res = run_gate(IOS_SCRIPT, root, ["--skip-swift-format"])
            self.assertNotEqual(res.returncode, 0)
            self.assertIn("raw URLSession(configuration:) is forbidden", res.stderr)

    def test_internal_state_ratchet_rejects_new_internal_state_var(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scaffold_clean_ios_repo(root)
            write_text(
                root / "ios/Vipi/Chat/LeakyView.swift",
                "import SwiftUI\nstruct LeakyView: View {\n    @State var leaked = false\n    var body: some View { EmptyView() }\n}\n",
            )
            res = run_gate(IOS_SCRIPT, root, ["--skip-swift-format"])
            self.assertNotEqual(res.returncode, 0)
            self.assertIn("internal '@State var' regression", res.stderr)

    def test_empty_catch_ratchet_rejects_new_empty_catch(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scaffold_clean_ios_repo(root)
            write_text(
                root / "ios/Vipi/Chat/Swallow.swift",
                "import Foundation\nfunc f() {\n    do { try g() } catch { /* ignore */ }\n}\n",
            )
            res = run_gate(IOS_SCRIPT, root, ["--skip-swift-format"])
            self.assertNotEqual(res.returncode, 0)
            self.assertIn("empty catch {} regression", res.stderr)

    def test_complexity_ratchet_rejects_new_god_function(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scaffold_clean_ios_repo(root)
            branches = "\n".join(f"    if x == {i} {{ return {i} }}" for i in range(26))
            write_text(
                root / "ios/Vipi/Chat/GodFunc.swift",
                f"import Foundation\nfunc godFunc(_ x: Int) -> Int {{\n{branches}\n    return 0\n}}\n",
            )
            res = run_gate(IOS_SCRIPT, root, ["--skip-swift-format"])
            self.assertNotEqual(res.returncode, 0)
            self.assertIn("new over-complex function", res.stderr)

    def test_folder_dag_rejects_ui_leaf_and_headless_to_ui_and_back_edge(self) -> None:
        # 1. UI leaf -> Chat
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scaffold_clean_ios_repo(root)
            write_text(
                root / "ios/Vipi/UI/BadLeaf.swift",
                "import SwiftUI\nstruct BadLeaf { let c: ChatType }\n",
            )
            res = run_gate(IOS_SCRIPT, root, ["--skip-swift-format"])
            self.assertNotEqual(res.returncode, 0)
            self.assertIn("pure leaf 'UI' must never depend on 'Chat'", res.stderr)

        # 2. Headless Transport -> UI
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scaffold_clean_ios_repo(root)
            write_text(
                root / "ios/Vipi/Transport/BadUiRef.swift",
                "import Foundation\nlet x = VipiDesign.spacing\n",
            )
            res = run_gate(IOS_SCRIPT, root, ["--skip-swift-format"])
            self.assertNotEqual(res.returncode, 0)
            self.assertIn("forbidden new back-edge 'Transport' -> 'UI'", res.stderr)

        # 3. Crypto -> Groups back-edge
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scaffold_clean_ios_repo(root)
            write_text(
                root / "ios/Vipi/Crypto/BadBackEdge.swift",
                "import Foundation\nstruct BadCrypto { let g: GroupsType }\n",
            )
            res = run_gate(IOS_SCRIPT, root, ["--skip-swift-format"])
            self.assertNotEqual(res.returncode, 0)
            self.assertIn("forbidden new back-edge 'Crypto' -> 'Groups'", res.stderr)

    def test_hard_monolith_ceiling_2200_rejects_oversized_file(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scaffold_clean_ios_repo(root)
            write_text(
                root / "ios/Vipi/Chat/Huge.swift",
                "import Foundation\n"
                + "\n".join(f"let v{i} = {i}" for i in range(2205))
                + "\n",
            )
            res = run_gate(IOS_SCRIPT, root, ["--skip-swift-format"])
            self.assertNotEqual(res.returncode, 0)
            self.assertIn("hard monolith sanity ceiling of 2200 LOC", res.stderr)

    def test_view_body_length_and_baselined_state_regression_rejected(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scaffold_clean_ios_repo(root)
            write_text(
                root / "qa/quality/ios-baseline.json",
                json.dumps(
                    {
                        "schema_version": 1,
                        "internal_state_vars": {"ios/Vipi/Chat/ViewA.swift": 1},
                        "empty_catch_blocks": {},
                        "complex_functions": {},
                        "dag_back_edges": {},
                        "dag_all_edges": {},
                    }
                ),
            )
            body_lines = "\n".join(f'        Text("{i}")' for i in range(225))
            write_text(
                root / "ios/Vipi/Chat/ViewA.swift",
                "import SwiftUI\nstruct ViewA: View {\n"
                "    @State var okLegacy = 1\n"
                "    @State var newRegression = 2\n"
                f"    var body: some View {{\n        VStack {{\n{body_lines}\n        }}\n    }}\n"
                "}\n",
            )
            res = run_gate(IOS_SCRIPT, root, ["--skip-swift-format"])
            self.assertNotEqual(res.returncode, 0)
            self.assertIn(
                "internal '@State var' regression (2 > ratcheted baseline 1)",
                res.stderr,
            )
            self.assertIn(
                "ViewA.swift::body [view]: new over-complex function", res.stderr
            )


class AndroidQualityGateTests(unittest.TestCase):
    def test_clean_android_passes_including_1000_loc_file_and_suspend_run_catching(
        self,
    ) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scaffold_clean_android_repo(root)
            res = run_gate(ANDROID_SCRIPT, root)
            self.assertEqual(res.returncode, 0, msg=res.stderr + res.stdout)

    def test_suspend_run_catching_rejects_block_and_expression_body(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scaffold_clean_android_repo(root)
            write_text(
                root / "android/app/src/main/java/co/fallsoft/vipi/chat/BadSuspend.kt",
                "package co.fallsoft.vipi.chat\n"
                "suspend fun badBlock(): Result<Int> {\n"
                "    return runCatching { 1 }\n"
                "}\n",
            )
            res = run_gate(ANDROID_SCRIPT, root)
            self.assertNotEqual(res.returncode, 0)
            self.assertIn("suspend runCatching regression", res.stderr)

        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scaffold_clean_android_repo(root)
            write_text(
                root
                / "android/app/src/main/java/co/fallsoft/vipi/chat/BadExprSuspend.kt",
                "package co.fallsoft.vipi.chat\n"
                "suspend fun badExpr() = withContext(Dispatchers.IO) {\n"
                "    runCatching { 1 }\n"
                "}\n",
            )
            res = run_gate(ANDROID_SCRIPT, root)
            self.assertNotEqual(res.returncode, 0)
            self.assertIn("suspend runCatching regression", res.stderr)

    def test_empty_catch_ratchet_rejects_new_empty_catch(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scaffold_clean_android_repo(root)
            write_text(
                root / "android/app/src/main/java/co/fallsoft/vipi/chat/Swallow.kt",
                "package co.fallsoft.vipi.chat\nfun f() { try { g() } catch (_: Exception) { /* ignore */ } }\n",
            )
            res = run_gate(ANDROID_SCRIPT, root)
            self.assertNotEqual(res.returncode, 0)
            self.assertIn("empty catch {} regression", res.stderr)

    def test_state_class_extension_ratchet_rejects_cross_file_extension(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scaffold_clean_android_repo(root)
            write_text(
                root / "android/app/src/main/java/co/fallsoft/vipi/chat/ChatExt.kt",
                "package co.fallsoft.vipi.chat\ninternal fun ChatSession.slicedHelper(): Int = 1\n",
            )
            res = run_gate(ANDROID_SCRIPT, root)
            self.assertNotEqual(res.returncode, 0)
            self.assertIn("cross-file state-class extension regression", res.stderr)

    def test_param_cap_rejects_function_with_more_than_12_params(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scaffold_clean_android_repo(root)
            params = ", ".join(f"p{i}: Int" for i in range(13))
            write_text(
                root / "android/app/src/main/java/co/fallsoft/vipi/chat/ManyParams.kt",
                f"package co.fallsoft.vipi.chat\nfun tooMany({params}): Int = 0\n",
            )
            res = run_gate(ANDROID_SCRIPT, root)
            self.assertNotEqual(res.returncode, 0)
            self.assertIn("exceeds 12-parameter cap", res.stderr)

    def test_complexity_and_nesting_ratchet_rejects_deep_god_function(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scaffold_clean_android_repo(root)
            body = "if (a) { if (b) { if (c) { if (d) { if (e) { if (f) { if (g) { x() } } } } } } }"
            write_text(
                root / "android/app/src/main/java/co/fallsoft/vipi/chat/DeepFn.kt",
                f"package co.fallsoft.vipi.chat\nfun deepLogic() {{\n    {body}\n}}\n",
            )
            res = run_gate(ANDROID_SCRIPT, root)
            self.assertNotEqual(res.returncode, 0)
            self.assertIn("new over-complex function", res.stderr)

    def test_14_subsystem_dag_rejects_new_back_edges_including_previously_unguarded_subsystems(
        self,
    ) -> None:
        # 1. Previously unguarded 'notifications' importing 'groups'
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scaffold_clean_android_repo(root)
            write_text(
                root
                / "android/app/src/main/java/co/fallsoft/vipi/notifications/BadDep.kt",
                "package co.fallsoft.vipi.notifications\nimport co.fallsoft.vipi.groups.GroupsSession\nclass BadDep\n",
            )
            res = run_gate(ANDROID_SCRIPT, root)
            self.assertNotEqual(res.returncode, 0)
            self.assertIn(
                "forbidden new back-edge 'notifications' -> 'groups'", res.stderr
            )

        # 2. 'backup' importing 'app'
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scaffold_clean_android_repo(root)
            write_text(
                root / "android/app/src/main/java/co/fallsoft/vipi/backup/BadAppDep.kt",
                "package co.fallsoft.vipi.backup\nimport co.fallsoft.vipi.app.VipiModel\nclass BadAppDep\n",
            )
            res = run_gate(ANDROID_SCRIPT, root)
            self.assertNotEqual(res.returncode, 0)
            self.assertIn("forbidden new back-edge 'backup' -> 'app'", res.stderr)

    def test_globalscope_and_httpurlconnection_rejected(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scaffold_clean_android_repo(root)
            write_text(
                root / "android/app/src/main/java/co/fallsoft/vipi/chat/BadRuntime.kt",
                "package co.fallsoft.vipi.chat\nimport java.net.HttpURLConnection\nfun f() { GlobalScope.launch {} }\n",
            )
            res = run_gate(ANDROID_SCRIPT, root)
            self.assertNotEqual(res.returncode, 0)
            self.assertIn("GlobalScope is forbidden", res.stderr)
            self.assertIn("HttpURLConnection", res.stderr)

    def test_hard_monolith_ceiling_2200_rejects_oversized_kotlin_file(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scaffold_clean_android_repo(root)
            write_text(
                root / "android/app/src/main/java/co/fallsoft/vipi/chat/Huge.kt",
                "package co.fallsoft.vipi.chat\n"
                + "\n".join(f"val v{i} = {i}" for i in range(2205))
                + "\n",
            )
            res = run_gate(ANDROID_SCRIPT, root)
            self.assertNotEqual(res.returncode, 0)
            self.assertIn("2200 LOC hard monolith sanity ceiling", res.stderr)

    def test_android_new_mutual_cycle_rejected_even_on_downward_edge(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scaffold_clean_android_repo(root)
            # Legacy back-edge backup -> chat is baselined; adding chat -> backup creates a new 2-cycle.
            write_text(
                root / "qa/quality/android-baseline.json",
                json.dumps(
                    {
                        "schema_version": 1,
                        "suspend_run_catching": {},
                        "empty_catch_blocks": {},
                        "state_class_extensions": {},
                        "long_parameter_lists": {},
                        "complex_functions": {},
                        "dag_back_edges": {"backup": ["chat"]},
                        "dag_all_edges": {"backup": ["chat"]},
                    }
                ),
            )
            write_text(
                root
                / "android/app/src/main/java/co/fallsoft/vipi/backup/BackupStore.kt",
                "package co.fallsoft.vipi.backup\nimport co.fallsoft.vipi.chat.ChatSession\nclass BackupStore\n",
            )
            write_text(
                root / "android/app/src/main/java/co/fallsoft/vipi/chat/CycleMaker.kt",
                "package co.fallsoft.vipi.chat\nimport co.fallsoft.vipi.backup.BackupStore\nclass CycleMaker\n",
            )
            res = run_gate(ANDROID_SCRIPT, root)
            self.assertNotEqual(res.returncode, 0)
            self.assertIn("creates a mutual 2-cycle", res.stderr)


class PythonQualityGateTests(unittest.TestCase):
    def test_clean_python_passes_including_900_loc_cohesive_file(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scaffold_clean_python_repo(root)
            res = run_gate(PYTHON_SCRIPT, root)
            self.assertEqual(res.returncode, 0, msg=res.stderr + res.stdout)

    def test_c901_complexity_ratchet_rejects_complex_function(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scaffold_clean_python_repo(root)
            branches = "\n".join(
                f"    if x == {i}:\n        return {i}" for i in range(16)
            )
            write_text(
                root / "ops/pronunciation_ingest/complex_mod.py",
                f'"""Complex module."""\ndef too_complex(x: int) -> int:\n{branches}\n    return 0\n',
            )
            res = run_gate(PYTHON_SCRIPT, root)
            self.assertNotEqual(res.returncode, 0)
            self.assertIn("exceeds McCabe C901 limit", res.stderr)

    def test_ble_security_ratchet_rejects_blind_except(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scaffold_clean_python_repo(root)
            write_text(
                root / "ops/pronunciation_ingest/blind.py",
                '"""Blind except."""\ndef f() -> int:\n    try:\n        return 1\n    except Exception:\n        return 0\n',
            )
            res = run_gate(PYTHON_SCRIPT, root)
            self.assertNotEqual(res.returncode, 0)
            self.assertIn("BLE001", res.stderr)

    def test_private_cross_import_ratchet_rejects_private_helper_import(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scaffold_clean_python_repo(root)
            write_text(
                root / "ops/pronunciation_ingest/leaker.py",
                '"""Private import."""\nfrom ops.pronunciation_ingest.helper import _secret_helper\n\nX = _secret_helper\n',
            )
            res = run_gate(PYTHON_SCRIPT, root)
            self.assertNotEqual(res.returncode, 0)
            self.assertIn(
                "forbidden new cross-module private '_helper' import", res.stderr
            )

    def test_hardcoded_local_paths_rejected(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scaffold_clean_python_repo(root)
            write_text(
                root / "ops/pronunciation_ingest/paths.py",
                '"""Bad paths."""\nA = "/home/ai/secret"\nB = "/mnt/extradrive1/cache"\n',
            )
            res = run_gate(PYTHON_SCRIPT, root)
            self.assertNotEqual(res.returncode, 0)
            self.assertIn(
                "forbidden new hardcoded '/home/ai/' or '/mnt/extradrive1/' path",
                res.stderr,
            )

    def test_hard_monolith_ceiling_1800_rejects_oversized_python_file(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scaffold_clean_python_repo(root)
            write_text(
                root / "ops/pronunciation_ingest/huge.py",
                "\n".join(f"X_{i} = {i}" for i in range(1805)) + "\n",
            )
            res = run_gate(PYTHON_SCRIPT, root)
            self.assertNotEqual(res.returncode, 0)
            self.assertIn("1800 LOC hard monolith sanity ceiling", res.stderr)

    def test_baselined_c901_complexity_regression_rejected(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scaffold_clean_python_repo(root)
            write_text(
                root / "qa/quality/python-baseline.json",
                json.dumps(
                    {
                        "schema_version": 1,
                        "c901_complexity": {
                            "ops/pronunciation_ingest/complex_mod.py::legacy_fn": 17
                        },
                        "ruff_diagnostics": {},
                        "private_cross_imports": {},
                        "hardcoded_paths": {},
                    }
                ),
            )
            branches = "\n".join(
                f"    if x == {i}:\n        return {i}" for i in range(18)
            )
            write_text(
                root / "ops/pronunciation_ingest/complex_mod.py",
                f'"""Regressed function."""\ndef legacy_fn(x: int) -> int:\n{branches}\n    return 0\n',
            )
            res = run_gate(PYTHON_SCRIPT, root)
            self.assertNotEqual(res.returncode, 0)
            self.assertIn(
                "McCabe C901 complexity regression (19 > ratcheted baseline 17)",
                res.stderr,
            )


if __name__ == "__main__":
    unittest.main(verbosity=2)
