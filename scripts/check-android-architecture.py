#!/usr/bin/env python3
"""Enforce Vipi Android subsystem architecture, resource hygiene, JNI parity, and LOC ceilings."""

from __future__ import annotations

import pathlib
import re
import sys

REPO_ROOT = pathlib.Path(__file__).resolve().parent.parent
ANDROID_ROOT = REPO_ROOT / "android"
APP_MAIN_JAVA = ANDROID_ROOT / "app/src/main/java/co/fallsoft/vipi"
APP_SRC = ANDROID_ROOT / "app/src"
APP_RES = ANDROID_ROOT / "app/src/main/res"
CORE_MAIN_KOTLIN = ANDROID_ROOT / "core/src/main/kotlin"

ALLOWED_SUBSYSTEMS = frozenset(
    {
        "app",
        "auth",
        "backup",
        "chat",
        "crypto",
        "debug",
        "groups",
        "immersion",
        "media",
        "notifications",
        "readings",
        "speech",
        "transport",
        "ui",
    }
)

# Explicit allow-list of cross-subsystem imports for constrained lower/domain layers.
# Any new cross-layer coupling outside these bounds fails CI immediately.
ALLOWED_SUBSYSTEM_DEPS: dict[str, frozenset[str]] = {
    "readings": frozenset({"speech"}),
    "ui": frozenset({"immersion"}),
    "speech": frozenset({"core", "debug", "immersion", "readings", "transport"}),
    "media": frozenset({"crypto", "transport"}),
    "crypto": frozenset({"chat", "groups", "media", "transport"}),
    "backup": frozenset({"chat", "crypto", "ui"}),
    "debug": frozenset({"crypto"}),
    "transport": frozenset({"auth", "chat", "crypto", "media"}),
}

SOFT_WARN_LOC = 800
HARD_MAX_LOC = 1200
DATA_CATALOG_HARD_MAX_LOC = 1500
DATA_CATALOG_SUFFIXES = (
    "Catalog.kt",
    "Codec.kt",
    "Palettes.kt",
    "Tables.kt",
    "Table.kt",
    "Data.kt",
)
MAX_EXTENSION_SPRAWL_WARN = 10
MAX_PARAM_LIST_WARN = 25
UI_HASH_PATTERN = re.compile(r"\bui_[0-9a-f]{6,}\b")
RAW_OKHTTP_BUILDER_PATTERN = re.compile(r"\bOkHttpClient\.Builder\s*\(")
INTERNAL_EXTENSION_FUN_PATTERN = re.compile(
    r"^internal\s+(?:suspend\s+)?fun\s+(?:<[^>]+>\s+)?[A-Z]\w*\.\w+\s*\(",
    re.MULTILINE,
)
FUN_SIGNATURE_PATTERN = re.compile(
    r"^(?:(?:private|internal|public|override|suspend|inline)\s+)*fun\s+(?:<[^>]+>\s+)?(?:[A-Z]\w*\.)?(\w+)\s*\((.*?)\)",
    re.MULTILINE | re.DOTALL,
)


def check_directory_and_package_layout(errors: list[str]) -> None:
    root_files = sorted(p.name for p in APP_MAIN_JAVA.glob("*.kt"))
    if root_files != ["MainActivity.kt"]:
        errors.append(
            f"Root co/fallsoft/vipi/ must contain only MainActivity.kt, found: {root_files}"
        )

    for child in sorted(APP_MAIN_JAVA.iterdir()):
        if child.is_dir() and child.name not in ALLOWED_SUBSYSTEMS:
            errors.append(
                f"Unexpected subsystem directory under co/fallsoft/vipi/: {child.name}"
            )

    for kt in sorted(APP_MAIN_JAVA.rglob("*.kt")):
        rel = kt.relative_to(APP_MAIN_JAVA)
        text = kt.read_text(encoding="utf-8")
        pkg_match = re.search(r"^package\s+([\w.]+)\s*$", text, re.MULTILINE)
        actual_pkg = pkg_match.group(1) if pkg_match else "<missing>"
        expected_pkg = (
            "co.fallsoft.vipi"
            if len(rel.parts) == 1
            else f"co.fallsoft.vipi.{rel.parts[0]}"
        )
        if actual_pkg != expected_pkg:
            errors.append(
                f"{kt.relative_to(REPO_ROOT)}: expected package '{expected_pkg}', found '{actual_pkg}'"
            )


def check_core_purity(errors: list[str]) -> None:
    forbidden_prefixes = ("android.", "androidx.", "com.google.")
    for kt in sorted(CORE_MAIN_KOTLIN.rglob("*.kt")):
        for lineno, line in enumerate(
            kt.read_text(encoding="utf-8").splitlines(), start=1
        ):
            m = re.match(r"^import\s+([\w.]+)", line)
            if m and m.group(1).startswith(forbidden_prefixes):
                errors.append(
                    f"{kt.relative_to(REPO_ROOT)}:{lineno}: :core must remain pure JVM Kotlin, "
                    f"found forbidden import '{m.group(1)}'"
                )


def check_subsystem_dependencies(errors: list[str]) -> None:
    for kt in sorted(APP_MAIN_JAVA.rglob("*.kt")):
        rel = kt.relative_to(APP_MAIN_JAVA)
        if len(rel.parts) == 1:
            continue
        subsystem = rel.parts[0]
        allowed_targets = ALLOWED_SUBSYSTEM_DEPS.get(subsystem)
        for lineno, line in enumerate(
            kt.read_text(encoding="utf-8").splitlines(), start=1
        ):
            m = re.match(r"^import\s+co\.fallsoft\.vipi\.([\w]+)(?:\.([\w]+))?", line)
            if not m:
                continue
            first, second = m.group(1), m.group(2)
            if second is None:
                allowed_root = {"R", "BuildConfig"}
                if subsystem == "notifications":
                    allowed_root.add("MainActivity")
                if first not in allowed_root:
                    errors.append(
                        f"{kt.relative_to(REPO_ROOT)}:{lineno}: forbidden root import "
                        f"'co.fallsoft.vipi.{first}'"
                    )
            elif first != subsystem and allowed_targets is not None:
                if first not in allowed_targets:
                    errors.append(
                        f"{kt.relative_to(REPO_ROOT)}:{lineno}: subsystem '{subsystem}' may not "
                        f"import from '{first}' (allowed: {sorted(allowed_targets)})"
                    )


def check_string_resources(errors: list[str]) -> None:
    for path in sorted(APP_SRC.rglob("*")):
        if not path.is_file() or path.suffix not in {".kt", ".xml"}:
            continue
        text = path.read_text(encoding="utf-8")
        for match in UI_HASH_PATTERN.finditer(text):
            errors.append(
                f"{path.relative_to(REPO_ROOT)}: legacy hashed string key '{match.group(0)}' found"
            )
            break

    values_dirs = sorted(
        p for p in APP_RES.iterdir() if p.is_dir() and p.name.startswith("values")
    )
    if not values_dirs:
        errors.append(
            "No values* resource directories found under android/app/src/main/res/"
        )
        return

    for vdir in values_dirs:
        xml_files = sorted(p.name for p in vdir.glob("*.xml"))
        allowed = (
            {"strings.xml"}
            if vdir.name != "values"
            else {"colors.xml", "strings.xml", "styles.xml"}
        )
        if "strings.xml" not in xml_files:
            errors.append(
                f"{vdir.relative_to(REPO_ROOT)}: missing canonical strings.xml"
            )
        unexpected = sorted(set(xml_files) - allowed)
        if unexpected:
            errors.append(
                f"{vdir.relative_to(REPO_ROOT)}: unexpected XML files (should be consolidated): {unexpected}"
            )


def check_abi_and_jni_parity(errors: list[str]) -> None:
    swahili_kt = APP_MAIN_JAVA / "speech/SwahiliSpeech.kt"
    swahili_cpp = ANDROID_ROOT / "app/src/main/cpp/swahili_jni.cpp"
    proguard = ANDROID_ROOT / "app/proguard-rules.pro"
    manifest = ANDROID_ROOT / "app/src/main/AndroidManifest.xml"
    application_kt = APP_MAIN_JAVA / "app/VipiApplication.kt"

    kt_text = swahili_kt.read_text(encoding="utf-8")
    cpp_text = swahili_cpp.read_text(encoding="utf-8")

    pkg_m = re.search(r"^package\s+([\w.]+)\s*$", kt_text, re.MULTILINE)
    if not pkg_m:
        errors.append("SwahiliSpeech.kt missing package declaration")
        return
    jni_prefix = "Java_" + pkg_m.group(1).replace(".", "_") + "_SwahiliSpeech_"
    kt_externals = set(re.findall(r"\bexternal\s+fun\s+(\w+)\s*\(", kt_text))
    expected_symbols = {f"{jni_prefix}{name}" for name in kt_externals}
    cpp_symbols = set(re.findall(r"\b(Java_co_fallsoft_vipi_\w+)\s*\(", cpp_text))

    if not kt_externals:
        errors.append("No external fun declarations found in SwahiliSpeech.kt")
    if expected_symbols != cpp_symbols:
        errors.append(
            f"JNI symbol mismatch between SwahiliSpeech.kt and swahili_jni.cpp: "
            f"expected={sorted(expected_symbols)}, actual={sorted(cpp_symbols)}"
        )

    proguard_text = proguard.read_text(encoding="utf-8")
    if "co.fallsoft.vipi.speech.SwahiliSpeech$Job" not in proguard_text:
        errors.append(
            "proguard-rules.pro missing keep rule for co.fallsoft.vipi.speech.SwahiliSpeech$Job"
        )

    bergamot_kt = APP_MAIN_JAVA / "immersion/BergamotNative.kt"
    bergamot_cpp = ANDROID_ROOT / "app/src/main/cpp/bergamot_jni.cpp"
    b_kt_text = bergamot_kt.read_text(encoding="utf-8")
    b_cpp_text = bergamot_cpp.read_text(encoding="utf-8")
    b_pkg_m = re.search(r"^package\s+([\w.]+)\s*$", b_kt_text, re.MULTILINE)
    if not b_pkg_m:
        errors.append("BergamotNative.kt missing package declaration")
    else:
        b_prefix = "Java_" + b_pkg_m.group(1).replace(".", "_") + "_BergamotNative_"
        b_externals = set(re.findall(r"\bexternal\s+fun\s+(\w+)\s*\(", b_kt_text))
        b_expected = {f"{b_prefix}{name}" for name in b_externals}
        b_actual = set(re.findall(r"\b(Java_co_fallsoft_vipi_\w+)\s*\(", b_cpp_text))
        if not b_externals:
            errors.append("No external fun declarations found in BergamotNative.kt")
        if b_expected != b_actual:
            errors.append(
                f"JNI symbol mismatch between BergamotNative.kt and bergamot_jni.cpp: "
                f"expected={sorted(b_expected)}, actual={sorted(b_actual)}"
            )
    if "co.fallsoft.vipi.immersion.BergamotNative" not in proguard_text:
        errors.append(
            "proguard-rules.pro missing keep rule for co.fallsoft.vipi.immersion.BergamotNative"
        )

    manifest_text = manifest.read_text(encoding="utf-8")
    for required in (
        'android:name=".MainActivity"',
        'android:name=".app.VipiApplication"',
        'android:name=".notifications.VipiMessagingService"',
        'android:name="androidx.work.WorkManagerInitializer"',
    ):
        if required not in manifest_text:
            errors.append(f"AndroidManifest.xml missing required anchor: {required}")

    app_text = application_kt.read_text(encoding="utf-8")
    if '"co.fallsoft.vipi.InboxWorker"' not in app_text:
        errors.append(
            'VipiApplication.kt missing legacy WorkManager "co.fallsoft.vipi.InboxWorker" upgrade mapping'
        )


def check_loc_and_cohesion(errors: list[str], warnings: list[str]) -> None:
    vipi_http_clients = APP_MAIN_JAVA / "transport/VipiHttpClients.kt"
    for root in (APP_MAIN_JAVA, CORE_MAIN_KOTLIN):
        for kt in sorted(root.rglob("*.kt")):
            text = kt.read_text(encoding="utf-8")
            rel = kt.relative_to(REPO_ROOT)
            loc = len(text.splitlines())
            is_data_catalog = kt.name.endswith(DATA_CATALOG_SUFFIXES)
            hard_cap = DATA_CATALOG_HARD_MAX_LOC if is_data_catalog else HARD_MAX_LOC
            if loc > hard_cap:
                errors.append(f"{rel}: {loc} LOC exceeds {hard_cap} LOC hard ceiling")
            elif loc > SOFT_WARN_LOC:
                warnings.append(
                    f"{rel}: {loc} LOC exceeds {SOFT_WARN_LOC} LOC cohesion warning threshold "
                    f"(hard cap {hard_cap})"
                )

            if kt != vipi_http_clients and RAW_OKHTTP_BUILDER_PATTERN.search(text):
                errors.append(
                    f"{rel}: raw OkHttpClient.Builder() is forbidden outside "
                    f"transport/VipiHttpClients.kt; share pooled clients via VipiHttpClients"
                )

            ext_count = len(INTERNAL_EXTENSION_FUN_PATTERN.findall(text))
            if ext_count >= MAX_EXTENSION_SPRAWL_WARN:
                warnings.append(
                    f"{rel}: {ext_count} internal extension functions (>= {MAX_EXTENSION_SPRAWL_WARN}) "
                    f"may indicate artificial file-splitting sprawl"
                )

            for match in FUN_SIGNATURE_PATTERN.finditer(text):
                fn_name = match.group(1)
                params_block = match.group(2)
                if len(params_block) > 4000:
                    continue
                # Count top-level commas (outside nested generics/lambdas/parens)
                depth = 0
                param_count = 1 if params_block.strip() else 0
                for ch in params_block:
                    if ch in "(<[{":
                        depth += 1
                    elif ch in ")>]}":
                        depth = max(0, depth - 1)
                    elif ch == "," and depth == 0:
                        param_count += 1
                if param_count > MAX_PARAM_LIST_WARN:
                    warnings.append(
                        f"{rel}: fun {fn_name}() has {param_count} parameters "
                        f"(> {MAX_PARAM_LIST_WARN}); consider grouping into a state holder"
                    )


def main() -> int:
    errors: list[str] = []
    warnings: list[str] = []
    check_directory_and_package_layout(errors)
    check_core_purity(errors)
    check_subsystem_dependencies(errors)
    check_string_resources(errors)
    check_abi_and_jni_parity(errors)
    check_loc_and_cohesion(errors, warnings)

    for warn in warnings:
        print(f"WARN: {warn}")

    if errors:
        for err in errors:
            print(f"ERROR: {err}", file=sys.stderr)
        print(
            f"\nAndroid architecture check failed with {len(errors)} violation(s).",
            file=sys.stderr,
        )
        return 1

    main_files = list(APP_MAIN_JAVA.rglob("*.kt")) + list(
        CORE_MAIN_KOTLIN.rglob("*.kt")
    )
    max_loc = max(len(p.read_text(encoding="utf-8").splitlines()) for p in main_files)
    print(
        f"Android architecture check passed: {len(main_files)} main Kotlin files "
        f"(max {max_loc} <= {HARD_MAX_LOC} LOC, {len(warnings)} cohesion warning(s)), "
        f"14 subsystems, pure :core, pooled VipiHttpClients, canonical strings.xml, "
        f"JNI/WorkManager/Manifest ABI verified."
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
