#!/usr/bin/env python3
"""Verify or fetch pinned official Microsoft ONNX Runtime 1.20.0 as a local Swift Package.

Stages the exact SHA-256-verified Microsoft 1.20.0 `onnxruntime.xcframework` (from official
nuget.org) and Objective-C++ inference wrapper sources (from official github.com tag v1.20.0)
into `vendor/onnxruntime/` with a local `Package.swift` exposing `onnxruntime_objc` for Xcode
SwiftPM integration (zero CocoaPods required).
"""

from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path
import plistlib
import shutil
import tarfile
import tempfile
import urllib.request
import zipfile

VERSION = "1.20.0"
MIN_IOS_VERSION = "18.0"
SLICE_PLATFORMS = (
    ("ios-arm64", "iPhoneOS"),
    ("ios-arm64_x86_64-simulator", "iPhoneSimulator"),
)

NUGET_URL = (
    "https://api.nuget.org/v3-flatcontainer/microsoft.ml.onnxruntime/"
    f"{VERSION}/microsoft.ml.onnxruntime.{VERSION}.nupkg"
)
NUGET_SHA256 = "36dbafacb1bc532e92d02371bd70582a61105872561fc9982314854d1c7ebf72"

GITHUB_TAR_URL = (
    f"https://github.com/microsoft/onnxruntime/archive/refs/tags/v{VERSION}.tar.gz"
)
GITHUB_TAR_SHA256 = "5d0aaced52921b86f3f2b2eaac18cbfc96184d73e83baf2553c94d9d306c4de9"

PUBLIC_HEADERS = (
    "onnxruntime.h",
    "ort_coreml_execution_provider.h",
    "ort_custom_op_registration.h",
    "ort_enums.h",
    "ort_env.h",
    "ort_session.h",
    "ort_value.h",
    "ort_xnnpack_execution_provider.h",
)

INTERNAL_HEADERS = (
    "cxx_api.h",
    "cxx_utils.h",
    "error_utils.h",
    "ort_enums_internal.h",
    "ort_env_internal.h",
    "ort_session_internal.h",
    "ort_value_internal.h",
)

OBJC_SOURCES = (
    "assert_arc_enabled.mm",
    "cxx_utils.mm",
    "error_utils.mm",
    "ort_coreml_execution_provider.mm",
    "ort_enums.mm",
    "ort_env.mm",
    "ort_session.mm",
    "ort_value.mm",
    "ort_xnnpack_execution_provider.mm",
)

MODULE_MAP = """\
module onnxruntime_objc {
    umbrella header "onnxruntime.h"
    export *
}
"""

PACKAGE_SWIFT = """\
// swift-tools-version: 6.0
import PackageDescription

let package = Package(
    name: "OnnxRuntime",
    platforms: [.iOS(.v18)],
    products: [
        .library(name: "onnxruntime_objc", targets: ["onnxruntime_objc"])
    ],
    targets: [
        .binaryTarget(
            name: "onnxruntime",
            path: "onnxruntime.xcframework"
        ),
        .target(
            name: "onnxruntime_objc",
            dependencies: ["onnxruntime"],
            path: "Sources/onnxruntime_objc",
            sources: [
                "assert_arc_enabled.mm",
                "cxx_utils.mm",
                "error_utils.mm",
                "ort_coreml_execution_provider.mm",
                "ort_enums.mm",
                "ort_env.mm",
                "ort_session.mm",
                "ort_value.mm",
                "ort_xnnpack_execution_provider.mm",
            ],
            publicHeadersPath: "include",
            cxxSettings: [
                .headerSearchPath("."),
                .headerSearchPath("c_headers"),
                .unsafeFlags([
                    "-fobjc-arc-exceptions",
                ]),
            ],
            linkerSettings: [
                .linkedFramework("CoreFoundation"),
                .linkedFramework("Foundation"),
                .linkedFramework("Network"),
                .linkedFramework("Security"),
                .linkedFramework("SystemConfiguration"),
                .linkedFramework("UIKit"),
                .linkedLibrary("c++"),
            ]
        ),
    ],
    cxxLanguageStandard: .cxx17
)
"""


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as fh:
        for block in iter(lambda: fh.read(1024 * 1024), b""):
            h.update(block)
    return h.hexdigest()


def download_verified(url: str, dest: Path, expected_sha256: str) -> None:
    if not url.startswith("https://"):
        raise RuntimeError(f"Refusing non-HTTPS URL: {url}")
    req = urllib.request.Request(
        url, headers={"User-Agent": "vipi-prepare-onnxruntime/2"}
    )
    with urllib.request.urlopen(req, timeout=120) as resp, dest.open("wb") as out:
        shutil.copyfileobj(resp, out, length=1024 * 1024)
    actual = sha256_file(dest)
    if actual != expected_sha256:
        dest.unlink(missing_ok=True)
        raise RuntimeError(
            f"SHA-256 mismatch for {url}: expected {expected_sha256}, got {actual}"
        )


def patch_framework_plists(xcframework_root: Path) -> None:
    """Ensure iOS slices declare MinimumOSVersion and CFBundleSupportedPlatforms.

    Microsoft's NuGet onnxruntime.xcframework ships framework Info.plists without
    MinimumOSVersion, which App Store Connect rejects (ITMS-90530 / 90208 / 90360)
    when Xcode embeds the converted framework in Vipi.app/Frameworks.
    """
    for slice_name, platform in SLICE_PLATFORMS:
        plist_path = xcframework_root / slice_name / "onnxruntime.framework/Info.plist"
        if not plist_path.is_file():
            continue
        info = plistlib.loads(plist_path.read_bytes())
        changed = False
        defaults = {
            "CFBundleDevelopmentRegion": "en",
            "CFBundleInfoDictionaryVersion": "6.0",
            "CFBundleSupportedPlatforms": [platform],
            "MinimumOSVersion": MIN_IOS_VERSION,
        }
        for key, value in defaults.items():
            if info.get(key) != value:
                info[key] = value
                changed = True
        if changed:
            plist_path.write_bytes(plistlib.dumps(info, fmt=plistlib.FMT_XML))


def is_staged(root: Path) -> bool:
    src_dir = root / "Sources/onnxruntime_objc"
    return (
        (root / "Package.swift").is_file()
        and (root / "onnxruntime.xcframework/Info.plist").is_file()
        and (src_dir / "c_headers/onnxruntime_c_api.h").is_file()
        and (src_dir / "include/onnxruntime.h").is_file()
        and (src_dir / "include/module.modulemap").is_file()
        and all((src_dir / name).is_file() for name in OBJC_SOURCES)
    )


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--fetch",
        action="store_true",
        help="Download and verify official Microsoft 1.20.0 artifacts when absent",
    )
    parser.add_argument(
        "--vendor-root",
        type=Path,
        default=Path(__file__).resolve().parent.parent / "vendor/onnxruntime",
    )
    args = parser.parse_args()
    root = args.vendor_root.resolve()

    if is_staged(root):
        pkg_path = root / "Package.swift"
        if pkg_path.read_text(encoding="utf-8") != PACKAGE_SWIFT:
            pkg_path.write_text(PACKAGE_SWIFT, encoding="utf-8")
        patch_framework_plists(root / "onnxruntime.xcframework")
        print(json.dumps({"verified": True, "version": VERSION, "root": str(root)}))
        return 0
    if not args.fetch:
        raise RuntimeError(
            f"ONNX Runtime Swift package not staged at {root}; "
            f"pass --fetch to download verified Microsoft {VERSION} artifacts."
        )

    root.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="ort-stage-", dir=root) as tmp:
        tmp_path = Path(tmp)
        nupkg = tmp_path / f"microsoft.ml.onnxruntime.{VERSION}.nupkg"
        tarball = tmp_path / f"onnxruntime-v{VERSION}.tar.gz"
        download_verified(NUGET_URL, nupkg, NUGET_SHA256)
        download_verified(GITHUB_TAR_URL, tarball, GITHUB_TAR_SHA256)

        pkg_stage = tmp_path / "pkg"
        src_stage = pkg_stage / "Sources/onnxruntime_objc"
        inc_stage = src_stage / "include"
        chdr_stage = src_stage / "c_headers"
        inc_stage.mkdir(parents=True)
        chdr_stage.mkdir(parents=True)

        with zipfile.ZipFile(nupkg) as zf:
            zf.extract("runtimes/ios/native/onnxruntime.xcframework.zip", tmp_path)
            zf.extract("LICENSE", pkg_stage)
        with zipfile.ZipFile(
            tmp_path / "runtimes/ios/native/onnxruntime.xcframework.zip"
        ) as xzf:
            xzf.extractall(pkg_stage)
        patch_framework_plists(pkg_stage / "onnxruntime.xcframework")

        for header in (
            pkg_stage
            / "onnxruntime.xcframework/ios-arm64/onnxruntime.framework/Headers"
        ).glob("*.h"):
            shutil.copy2(header, chdr_stage / header.name)

        prefix = f"onnxruntime-{VERSION}/objectivec/"
        wanted_root = set(OBJC_SOURCES) | set(INTERNAL_HEADERS)
        wanted_include = set(PUBLIC_HEADERS)

        with tarfile.open(tarball, "r:gz") as tf:
            for member in tf.getmembers():
                if not member.isfile() or not member.name.startswith(prefix):
                    continue
                rel = Path(member.name[len(prefix) :])
                if rel.is_absolute() or ".." in rel.parts:
                    raise RuntimeError(f"Unsafe tar entry: {member.name}")
                if len(rel.parts) == 1 and rel.name in wanted_root:
                    dest = src_stage / rel.name
                elif (
                    len(rel.parts) == 2
                    and rel.parts[0] == "include"
                    and rel.parts[1] in wanted_include
                ):
                    dest = inc_stage / rel.parts[1]
                else:
                    continue
                with tf.extractfile(member) as src, dest.open("wb") as dst:
                    shutil.copyfileobj(src, dst)

        (inc_stage / "module.modulemap").write_text(MODULE_MAP, encoding="utf-8")
        (pkg_stage / "Package.swift").write_text(PACKAGE_SWIFT, encoding="utf-8")

        for old_name in (
            "onnxruntime-c",
            "onnxruntime-objc",
            "onnxruntime.xcframework",
            "Sources",
            "Package.swift",
            "LICENSE",
        ):
            target = root / old_name
            if target.is_dir():
                shutil.rmtree(target)
            elif target.exists():
                target.unlink()

        for child in pkg_stage.iterdir():
            shutil.move(str(child), str(root / child.name))

    assert is_staged(root), "Staged ONNX Runtime Swift package failed verification"
    print(
        json.dumps(
            {"verified": True, "fetched": True, "version": VERSION, "root": str(root)}
        )
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
