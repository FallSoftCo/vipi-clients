#!/usr/bin/env python3
"""Verify or fetch pinned official Microsoft ONNX Runtime 1.20.0 Apple pods.

Microsoft's download.onnxruntime.ai CDN has had TLS certificate mismatches
(microsoft/onnxruntime#34408) that break CocoaPods trunk downloads. This helper
stages the exact SHA-256-verified Microsoft 1.20.0 XCFramework (from official
nuget.org) and Objective-C wrapper sources (from official github.com tag v1.20.0)
into vendor/onnxruntime/ so `pod install` runs deterministically with strict TLS.
"""

from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path
import shutil
import tarfile
import tempfile
import urllib.request
import zipfile

VERSION = "1.20.0"

NUGET_URL = (
    "https://api.nuget.org/v3-flatcontainer/microsoft.ml.onnxruntime/"
    f"{VERSION}/microsoft.ml.onnxruntime.{VERSION}.nupkg"
)
NUGET_SHA256 = "36dbafacb1bc532e92d02371bd70582a61105872561fc9982314854d1c7ebf72"

GITHUB_TAR_URL = (
    f"https://github.com/microsoft/onnxruntime/archive/refs/tags/v{VERSION}.tar.gz"
)
GITHUB_TAR_SHA256 = "5d0aaced52921b86f3f2b2eaac18cbfc96184d73e83baf2553c94d9d306c4de9"

C_PODSPEC = {
    "name": "onnxruntime-c",
    "version": VERSION,
    "authors": {"ONNX Runtime": "onnxruntime@microsoft.com"},
    "license": {"type": "MIT", "file": "LICENSE"},
    "homepage": "https://github.com/microsoft/onnxruntime",
    "source": {"http": "file:///dev/null"},
    "summary": "ONNX Runtime C/C++ Pod",
    "platforms": {"ios": "13.0", "osx": "11.0"},
    "vendored_frameworks": "onnxruntime.xcframework",
    "static_framework": True,
    "weak_frameworks": ["CoreML"],
    "ios": {
        "frameworks": [
            "CoreFoundation",
            "Foundation",
            "Network",
            "Security",
            "SystemConfiguration",
            "UIKit",
        ]
    },
    "osx": {"frameworks": ["CoreFoundation", "Foundation", "Security"]},
    "libraries": ["c++"],
    "preserve_paths": ["LICENSE"],
    "source_files": "Headers/*.h",
    "public_header_files": "Headers/*.h",
    "header_dir": "onnxruntime",
}

OBJC_PODSPEC = {
    "name": "onnxruntime-objc",
    "version": VERSION,
    "summary": "ONNX Runtime Objective-C Pod",
    "description": "A pod for the ONNX Runtime Objective-C API.",
    "homepage": "https://github.com/microsoft/onnxruntime",
    "license": {"type": "MIT", "file": "LICENSE"},
    "authors": {"ONNX Runtime": "onnxruntime@microsoft.com"},
    "source": {"http": "file:///dev/null"},
    "platforms": {"ios": "13.0", "osx": "11.0"},
    "preserve_paths": ["LICENSE"],
    "default_subspecs": "Core",
    "static_framework": True,
    "subspecs": [
        {
            "name": "Core",
            "dependencies": {"onnxruntime-c": [VERSION]},
            "requires_arc": True,
            "compiler_flags": [
                "-std=c++17",
                "-fobjc-arc-exceptions",
                "-Wall",
                "-Wextra",
                "-Werror",
            ],
            "pod_target_xcconfig": {
                "HEADER_SEARCH_PATHS": '"${PODS_TARGET_SRCROOT}/objectivec"',
                "OTHER_CPLUSPLUSFLAGS": "-fvisibility=hidden -fvisibility-inlines-hidden",
            },
            "public_header_files": [
                "objectivec/include/ort_coreml_execution_provider.h",
                "objectivec/include/ort_custom_op_registration.h",
                "objectivec/include/ort_session.h",
                "objectivec/include/ort_env.h",
                "objectivec/include/onnxruntime.h",
                "objectivec/include/ort_enums.h",
                "objectivec/include/ort_value.h",
                "objectivec/include/ort_xnnpack_execution_provider.h",
            ],
            "source_files": [
                "objectivec/include/ort_env.h",
                "objectivec/error_utils.mm",
                "objectivec/ort_session.mm",
                "objectivec/include/ort_custom_op_registration.h",
                "objectivec/include/ort_session.h",
                "objectivec/ort_coreml_execution_provider.mm",
                "objectivec/ort_env.mm",
                "objectivec/cxx_utils.mm",
                "objectivec/ort_env_internal.h",
                "objectivec/include/ort_xnnpack_execution_provider.h",
                "objectivec/include/ort_coreml_execution_provider.h",
                "objectivec/ort_enums_internal.h",
                "objectivec/ort_value_internal.h",
                "objectivec/include/onnxruntime.h",
                "objectivec/cxx_utils.h",
                "objectivec/include/ort_enums.h",
                "objectivec/ort_session_internal.h",
                "objectivec/assert_arc_enabled.mm",
                "objectivec/cxx_api.h",
                "objectivec/ort_xnnpack_execution_provider.mm",
                "objectivec/ort_value.mm",
                "objectivec/error_utils.h",
                "objectivec/ort_enums.mm",
                "objectivec/include/ort_value.h",
            ],
        }
    ],
}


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
        url, headers={"User-Agent": "vipi-prepare-onnxruntime/1"}
    )
    with urllib.request.urlopen(req, timeout=120) as resp, dest.open("wb") as out:
        shutil.copyfileobj(resp, out, length=1024 * 1024)
    actual = sha256_file(dest)
    if actual != expected_sha256:
        dest.unlink(missing_ok=True)
        raise RuntimeError(
            f"SHA-256 mismatch for {url}: expected {expected_sha256}, got {actual}"
        )


def is_staged(root: Path) -> bool:
    c_dir = root / "onnxruntime-c"
    objc_dir = root / "onnxruntime-objc"
    return (
        (c_dir / "onnxruntime.xcframework/Info.plist").is_file()
        and (c_dir / "Headers/onnxruntime_c_api.h").is_file()
        and (c_dir / "onnxruntime-c.podspec.json").is_file()
        and (objc_dir / "objectivec/ort_session.mm").is_file()
        and (objc_dir / "onnxruntime-objc.podspec.json").is_file()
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
    root = args.vendor_root

    if is_staged(root):
        print(json.dumps({"verified": True, "version": VERSION, "root": str(root)}))
        return 0
    if not args.fetch:
        raise RuntimeError(
            f"ONNX Runtime pods not staged at {root}; pass --fetch to download verified Microsoft {VERSION} artifacts."
        )

    root.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="ort-stage-", dir=root) as tmp:
        tmp_path = Path(tmp)
        nupkg = tmp_path / f"microsoft.ml.onnxruntime.{VERSION}.nupkg"
        tarball = tmp_path / f"onnxruntime-v{VERSION}.tar.gz"
        download_verified(NUGET_URL, nupkg, NUGET_SHA256)
        download_verified(GITHUB_TAR_URL, tarball, GITHUB_TAR_SHA256)

        c_stage = tmp_path / "onnxruntime-c"
        (c_stage / "Headers").mkdir(parents=True)
        with zipfile.ZipFile(nupkg) as zf:
            zf.extract("runtimes/ios/native/onnxruntime.xcframework.zip", tmp_path)
            zf.extract("LICENSE", c_stage)
        with zipfile.ZipFile(
            tmp_path / "runtimes/ios/native/onnxruntime.xcframework.zip"
        ) as xzf:
            xzf.extractall(c_stage)
        for header in (
            c_stage / "onnxruntime.xcframework/ios-arm64/onnxruntime.framework/Headers"
        ).glob("*.h"):
            shutil.copy2(header, c_stage / "Headers" / header.name)
        (c_stage / "onnxruntime-c.podspec.json").write_text(
            json.dumps(C_PODSPEC, indent=2) + "\n", encoding="utf-8"
        )

        objc_stage = tmp_path / "onnxruntime-objc"
        objc_stage.mkdir(parents=True)
        prefix = f"onnxruntime-{VERSION}/"
        with tarfile.open(tarball, "r:gz") as tf:
            members = [
                m
                for m in tf.getmembers()
                if m.name == prefix + "LICENSE"
                or m.name.startswith(prefix + "objectivec/")
            ]
            for member in members:
                rel = Path(member.name[len(prefix) :])
                if rel.is_absolute() or ".." in rel.parts:
                    raise RuntimeError(f"Unsafe tar entry: {member.name}")
                dest = objc_stage / rel
                if member.isdir():
                    dest.mkdir(parents=True, exist_ok=True)
                elif member.isfile():
                    dest.parent.mkdir(parents=True, exist_ok=True)
                    with tf.extractfile(member) as src, dest.open("wb") as dst:
                        shutil.copyfileobj(src, dst)
        (objc_stage / "onnxruntime-objc.podspec.json").write_text(
            json.dumps(OBJC_PODSPEC, indent=2) + "\n", encoding="utf-8"
        )

        for name, staged in (
            ("onnxruntime-c", c_stage),
            ("onnxruntime-objc", objc_stage),
        ):
            target = root / name
            if target.exists():
                shutil.rmtree(target)
            shutil.move(str(staged), str(target))

    assert is_staged(root), "Staged ONNX Runtime pods failed verification"
    print(
        json.dumps(
            {"verified": True, "fetched": True, "version": VERSION, "root": str(root)}
        )
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
