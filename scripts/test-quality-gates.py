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
RED_GREEN_SCRIPT = REPO_ROOT / "scripts/verify-red-green.py"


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
        app_java / "immersion/BergamotNative.kt",
        "package co.fallsoft.vipi.immersion\nobject BergamotNative { external fun translate(): Int }\n",
    )
    write_text(
        root / "android/app/src/main/cpp/bergamot_jni.cpp",
        'extern "C" int Java_co_fallsoft_vipi_immersion_BergamotNative_translate() { return 0; }\n',
    )
    write_text(
        root / "android/app/proguard-rules.pro",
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

    def test_swiftui_owned_types_in_observable_and_bindable_scroll_rejected(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scaffold_clean_ios_repo(root)
            write_text(
                root / "ios/Vipi/Chat/BadBindableScroll.swift",
                "import SwiftUI\nstruct BadView: View {\n"
                "    var store: Store\n"
                "    var body: some View {\n"
                "        ScrollView { EmptyView() }\n"
                "            .scrollPosition(Bindable(store).position)\n"
                "    }\n}\n",
            )
            res = run_gate(IOS_SCRIPT, root, ["--skip-swift-format"])
            self.assertNotEqual(res.returncode, 0)
            self.assertIn(".scrollPosition(Bindable(...)) is forbidden", res.stderr)

        for label, decl, expected_type in (
            ("scroll_pos", "var scrollPos = ScrollPosition(idType: UUID.self, edge: .bottom)", "ScrollPosition"),
            ("focus_state", "@FocusState var editing: Bool", "FocusState"),
            ("scroll_proxy", "var proxy: ScrollViewProxy?", "ScrollViewProxy"),
            ("text_sel", "var selection: TextSelection?", "TextSelection"),
        ):
            with self.subTest(label=label), tempfile.TemporaryDirectory() as tmp:
                root = Path(tmp)
                scaffold_clean_ios_repo(root)
                write_text(
                    root / "ios/Vipi/Chat/BadObservableOwned.swift",
                    "import SwiftUI\nimport Observation\n@Observable\n@MainActor final class BadStore {\n"
                    f"    {decl}\n"
                    "}\n",
                )
                res = run_gate(IOS_SCRIPT, root, ["--skip-swift-format"])
                self.assertNotEqual(res.returncode, 0)
                self.assertIn(f"SwiftUI-owned type '{expected_type}'", res.stderr)
                self.assertIn("@Observable class 'BadStore'", res.stderr)

        # Positive control: ViewModifier @State ScrollPosition, View @FocusState, and ScrollViewProxy param pass.
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scaffold_clean_ios_repo(root)
            write_text(
                root / "ios/Vipi/Chat/GoodLeafOwned.swift",
                "import SwiftUI\n"
                "struct GoodModifier: ViewModifier {\n"
                "    @State private var position = ScrollPosition(idType: UUID.self, edge: .bottom)\n"
                "    @FocusState private var editing: Bool\n"
                "    func scroll(_ proxy: ScrollViewProxy) { _ = proxy }\n"
                "    func body(content: Content) -> some View { content.scrollPosition($position) }\n"
                "}\n",
            )
            res = run_gate(IOS_SCRIPT, root, ["--skip-swift-format"])
            self.assertEqual(res.returncode, 0, msg=res.stderr + res.stdout)

    def test_debug_harness_symbols_outside_if_debug_rejected(self) -> None:
        # MainThreadHangWatchdog, XCTestConfigurationFilePath, and "-vipi-" inside #else branch of #if DEBUG
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scaffold_clean_ios_repo(root)
            write_text(
                root / "ios/Vipi/App/LeakyElse.swift",
                "import Foundation\nfunc boot() {\n"
                "    #if DEBUG\n    let ok = true\n    #else\n"
                "    MainThreadHangWatchdog.shared.start()\n"
                '    let t = ProcessInfo.processInfo.environment["XCTestConfigurationFilePath"]\n'
                '    let a = ProcessInfo.processInfo.arguments.contains("-vipi-surfaces-qa")\n'
                "    #endif\n}\n",
            )
            res = run_gate(IOS_SCRIPT, root, ["--skip-swift-format"])
            self.assertNotEqual(res.returncode, 0)
            self.assertIn("MainThreadHangWatchdog referenced outside #if DEBUG", res.stderr)
            self.assertIn("XCTestConfigurationFilePath check outside #if DEBUG", res.stderr)
            self.assertIn("'-vipi-' debug launch-arg check outside #if DEBUG", res.stderr)

        # Positive control: wrapped inside #if DEBUG passes.
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scaffold_clean_ios_repo(root)
            write_text(
                root / "ios/Vipi/App/GuardedDebug.swift",
                "import Foundation\nfunc boot() {\n"
                "    #if DEBUG\n"
                "    MainThreadHangWatchdog.shared.start()\n"
                '    let t = ProcessInfo.processInfo.environment["XCTestConfigurationFilePath"] != nil\n'
                '    let a = ProcessInfo.processInfo.arguments.contains("-vipi-surfaces-qa")\n'
                "    #endif\n}\n",
            )
            res = run_gate(IOS_SCRIPT, root, ["--skip-swift-format"])
            self.assertEqual(res.returncode, 0, msg=res.stderr + res.stdout)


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

    def test_start_foreground_2_arg_rejected_and_typed_accepted(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scaffold_clean_android_repo(root)
            write_text(
                root / "android/app/src/main/java/co/fallsoft/vipi/media/BadFgs.kt",
                "package co.fallsoft.vipi.media\nfun promote() { startForeground(1, notif) }\n",
            )
            res = run_gate(ANDROID_SCRIPT, root)
            self.assertNotEqual(res.returncode, 0)
            self.assertIn("untyped 2-arg startForeground() is forbidden", res.stderr)

        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            scaffold_clean_android_repo(root)
            write_text(
                root / "android/app/src/main/java/co/fallsoft/vipi/media/GoodFgs.kt",
                "package co.fallsoft.vipi.media\n"
                "fun promoteA() { ServiceCompat.startForeground(this, 1, notif, type) }\n"
                "fun promoteB() { startForeground(1, notif, type) }\n",
            )
            res = run_gate(ANDROID_SCRIPT, root)
            self.assertEqual(res.returncode, 0, msg=res.stderr + res.stdout)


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


def _init_git_repo(root: Path) -> str:
    subprocess.run(["git", "init"], cwd=root, check=True, capture_output=True)
    subprocess.run(["git", "config", "user.email", "qa@example.com"], cwd=root, check=True, capture_output=True)
    subprocess.run(["git", "config", "user.name", "QA"], cwd=root, check=True, capture_output=True)
    write_text(root / "app.py", "def filter_items(items):\n    return list(items)\n")
    subprocess.run(["git", "add", "."], cwd=root, check=True, capture_output=True)
    subprocess.run(["git", "commit", "-m", "base bug"], cwd=root, check=True, capture_output=True)
    return subprocess.run(
        ["git", "rev-parse", "HEAD"], cwd=root, check=True, capture_output=True, text=True
    ).stdout.strip()


def _run_red_green(args: list[str]) -> subprocess.CompletedProcess[str]:
    return subprocess.run(
        [sys.executable, str(RED_GREEN_SCRIPT), *args],
        cwd=REPO_ROOT,
        capture_output=True,
        text=True,
        check=False,
    )


class VerifyRedGreenHarnessTests(unittest.TestCase):
    def test_accepts_genuine_causal_red_green_and_cleans_worktrees(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            repo = Path(tmp)
            base = _init_git_repo(repo)
            write_text(repo / "app.py", "def filter_items(items):\n    return [x for x in items if x >= 0]\n")
            write_text(
                repo / "test_app.py",
                "import unittest\nfrom app import filter_items\n"
                "class T(unittest.TestCase):\n"
                "    def test_drops_negatives(self):\n"
                "        self.assertEqual(filter_items([1, -2, 3]), [1, 3])\n",
            )
            res = _run_red_green(
                [
                    "--repo", str(repo),
                    "--base", base,
                    "--test-file", "test_app.py",
                    "--prod-file", "app.py",
                    "--test-cmd", f"{sys.executable} -m unittest test_app.py",
                ]
            )
            self.assertEqual(res.returncode, 0, msg=res.stdout + res.stderr)
            payload = json.loads(res.stdout)
            self.assertEqual(payload["verdict"], "CAUSAL_RED_GREEN_VERIFIED")
            self.assertEqual(payload["red"]["failed"], 1)
            self.assertEqual(payload["green"]["passed"], 1)
            wt_list = subprocess.run(
                ["git", "worktree", "list", "--porcelain"],
                cwd=repo, check=True, capture_output=True, text=True,
            ).stdout
            self.assertEqual(wt_list.count("worktree "), 1)

    def test_rejects_always_passing_fake_test(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            repo = Path(tmp)
            base = _init_git_repo(repo)
            write_text(repo / "app.py", "def filter_items(items):\n    return [x for x in items if x >= 0]\n")
            write_text(
                repo / "test_fake.py",
                "import unittest\nclass T(unittest.TestCase):\n"
                "    def test_fake(self):\n        self.assertTrue(True)\n",
            )
            res = _run_red_green(
                [
                    "--repo", str(repo),
                    "--base", base,
                    "--test-file", "test_fake.py",
                    "--prod-file", "app.py",
                    "--test-cmd", f"{sys.executable} -m unittest test_fake.py",
                ]
            )
            self.assertNotEqual(res.returncode, 0)
            payload = json.loads(res.stdout)
            self.assertEqual(payload["verdict"], "REJECTED")
            self.assertTrue(any("RED phase PASSED" in r for r in payload["reasons"]))

    def test_rejects_skipped_and_zero_collected_tests(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            repo = Path(tmp)
            base = _init_git_repo(repo)
            write_text(repo / "app.py", "def filter_items(items):\n    return [x for x in items if x >= 0]\n")
            write_text(
                repo / "test_empty.py",
                "import unittest\nclass T(unittest.TestCase):\n    pass\n",
            )
            res = _run_red_green(
                [
                    "--repo", str(repo),
                    "--base", base,
                    "--test-file", "test_empty.py",
                    "--prod-file", "app.py",
                    "--test-cmd", f"{sys.executable} -m unittest test_empty.py",
                ]
            )
            self.assertNotEqual(res.returncode, 0)
            payload = json.loads(res.stdout)
            self.assertTrue(any("0 tests" in r for r in payload["reasons"]))

        with tempfile.TemporaryDirectory() as tmp:
            repo = Path(tmp)
            base = _init_git_repo(repo)
            write_text(repo / "app.py", "def filter_items(items):\n    return [x for x in items if x >= 0]\n")
            write_text(
                repo / "test_skip.py",
                "import unittest\nfrom app import filter_items\n"
                "class T(unittest.TestCase):\n"
                "    def test_real(self):\n"
                "        self.assertEqual(filter_items([-1, 2]), [2])\n"
                "    @unittest.skip('later')\n"
                "    def test_skipped(self):\n"
                "        pass\n",
            )
            res = _run_red_green(
                [
                    "--repo", str(repo),
                    "--base", base,
                    "--test-file", "test_skip.py",
                    "--prod-file", "app.py",
                    "--test-cmd", f"{sys.executable} -m unittest test_skip.py",
                ]
            )
            self.assertNotEqual(res.returncode, 0)
            payload = json.loads(res.stdout)
            self.assertTrue(any("skipped 1 test" in r for r in payload["reasons"]))

    def test_rejects_overlap_and_unchanged_prod_file(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            repo = Path(tmp)
            base = _init_git_repo(repo)
            write_text(repo / "test_app.py", "import unittest\n")
            overlap = _run_red_green(
                [
                    "--repo", str(repo), "--base", base,
                    "--test-file", "app.py", "--prod-file", "app.py",
                    "--test-cmd", "true",
                ]
            )
            self.assertNotEqual(overlap.returncode, 0)
            self.assertIn("must not overlap", overlap.stderr)

            unchanged = _run_red_green(
                [
                    "--repo", str(repo), "--base", base,
                    "--test-file", "test_app.py", "--prod-file", "app.py",
                    "--test-cmd", "true",
                ]
            )
            self.assertNotEqual(unchanged.returncode, 0)
            self.assertIn("did not change", unchanged.stderr)

    def test_rejects_unknown_runner_and_supports_gradle_junit_xml_fallback(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            repo = Path(tmp)
            base = _init_git_repo(repo)
            write_text(repo / "app.py", "def filter_items(items):\n    return [x for x in items if x >= 0]\n")
            write_text(repo / "test_app.py", "# opaque runner\n")
            # Unknown runner output fails both RED and GREEN (even with --allow-import-error without compile marker).
            res = _run_red_green(
                [
                    "--repo", str(repo), "--base", base,
                    "--test-file", "test_app.py", "--prod-file", "app.py",
                    "--allow-import-error",
                    "--test-cmd", f"{sys.executable} -c 'import pathlib, sys; sys.exit(0 if \"-2\" not in pathlib.Path(\"app.py\").read_text() else 1)'",
                ]
            )
            self.assertNotEqual(res.returncode, 0)
            payload = json.loads(res.stdout)
            self.assertTrue(any("RED phase runner output is unknown" in r for r in payload["reasons"]))
            self.assertTrue(any("GREEN phase runner output is unknown" in r for r in payload["reasons"]))

            # Gradle JUnit XML fallback parses fresh TEST-*.xml files written during each phase.
            gradle_cmd = (
                f"{sys.executable} -c '"
                "import pathlib; "
                "p = pathlib.Path(\"app/build/test-results/testDebugUnitTest\"); "
                "p.mkdir(parents=True, exist_ok=True); "
                "is_fixed = \"x >= 0\" in pathlib.Path(\"app.py\").read_text(); "
                "f = 0 if is_fixed else 1; "
                "(p / \"TEST-Sample.xml\").write_text(f\"<testsuite tests=\\\"1\\\" failures=\\\"{f}\\\" errors=\\\"0\\\" skipped=\\\"0\\\"/>\"); "
                "raise SystemExit(f)'"
            )
            ok = _run_red_green(
                [
                    "--repo", str(repo), "--base", base,
                    "--test-file", "test_app.py", "--prod-file", "app.py",
                    "--test-cmd", gradle_cmd,
                ]
            )
            self.assertEqual(ok.returncode, 0, msg=ok.stdout + ok.stderr)
            ok_payload = json.loads(ok.stdout)
            self.assertEqual(ok_payload["red"]["runner"], "gradle-junit-xml")
            self.assertEqual(ok_payload["red"]["failed"], 1)
            self.assertEqual(ok_payload["green"]["runner"], "gradle-junit-xml")
            self.assertEqual(ok_payload["green"]["passed"], 1)

    def test_rejects_unittest_import_and_syntax_errors_without_flag(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            repo = Path(tmp)
            base = _init_git_repo(repo)
            write_text(
                repo / "app.py",
                "def filter_items(items):\n    return [x for x in items if x >= 0]\n"
                "def brand_new_helper():\n    return 42\n",
            )
            write_text(
                repo / "test_import.py",
                "import unittest\nfrom app import brand_new_helper\n"
                "class T(unittest.TestCase):\n"
                "    def test_new(self):\n"
                "        self.assertEqual(brand_new_helper(), 42)\n",
            )
            res = _run_red_green(
                [
                    "--repo", str(repo), "--base", base,
                    "--test-file", "test_import.py", "--prod-file", "app.py",
                    "--test-cmd", f"{sys.executable} -m unittest test_import.py",
                ]
            )
            self.assertNotEqual(res.returncode, 0)
            payload = json.loads(res.stdout)
            self.assertTrue(any("import/syntax/loader error" in r for r in payload["reasons"]))

    def test_rejects_missing_prod_file_partial_unchanged_and_repo_path_leak(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            repo = Path(tmp)
            base = _init_git_repo(repo)
            write_text(repo / "untouched.py", "X = 1\n")
            subprocess.run(["git", "add", "untouched.py"], cwd=repo, check=True, capture_output=True)
            subprocess.run(["git", "commit", "-m", "add untouched"], cwd=repo, check=True, capture_output=True)
            base = subprocess.run(
                ["git", "rev-parse", "HEAD"], cwd=repo, check=True, capture_output=True, text=True
            ).stdout.strip()
            write_text(repo / "app.py", "def filter_items(items):\n    return [x for x in items if x >= 0]\n")
            write_text(repo / "test_app.py", "import unittest\n")

            # 1. Missing required --prod-file
            missing = _run_red_green(
                [
                    "--repo", str(repo), "--base", base,
                    "--test-file", "test_app.py",
                    "--test-cmd", "true",
                ]
            )
            self.assertNotEqual(missing.returncode, 0)
            self.assertIn("--prod-file", missing.stderr)

            # 2. Partial unchanged --prod-file (app.py changed, untouched.py did not)
            partial = _run_red_green(
                [
                    "--repo", str(repo), "--base", base,
                    "--test-file", "test_app.py",
                    "--prod-file", "app.py",
                    "--prod-file", "untouched.py",
                    "--test-cmd", "true",
                ]
            )
            self.assertNotEqual(partial.returncode, 0)
            self.assertIn("untouched.py", partial.stderr)

            # 3. Fixed-repo absolute path leak in test_cmd (cd, arg, and PYTHONPATH)
            resolved_repo = repo.resolve()
            for bad_cmd in (
                f"cd {resolved_repo} && pytest test_app.py",
                f"pytest {resolved_repo}/test_app.py",
                f"PYTHONPATH={resolved_repo} pytest test_app.py",
            ):
                with self.subTest(bad_cmd=bad_cmd):
                    leak = _run_red_green(
                        [
                            "--repo", str(repo), "--base", base,
                            "--test-file", "test_app.py",
                            "--prod-file", "app.py",
                            "--test-cmd", bad_cmd,
                        ]
                    )
                    self.assertNotEqual(leak.returncode, 0)
                    self.assertIn("leaks fixed repo path", leak.stderr)

            # 4. Also reject pytest exit 3/4 even with --allow-import-error.
            bad_pytest = _run_red_green(
                [
                    "--repo", str(repo), "--base", base,
                    "--test-file", "test_app.py",
                    "--prod-file", "app.py",
                    "--allow-import-error",
                    "--test-cmd", f"{sys.executable} -c 'import sys; print(\"usage: pytest\"); sys.exit(4)'",
                ]
            )
            self.assertNotEqual(bad_pytest.returncode, 0)
            payload = json.loads(bad_pytest.stdout)
            self.assertTrue(any("pytest internal/usage error (exit 4)" in r for r in payload["reasons"]))


if __name__ == "__main__":
    unittest.main(verbosity=2)
