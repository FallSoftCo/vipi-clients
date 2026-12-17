#!/usr/bin/env python3
"""Verify, stage, or build VipiBergamot.xcframework as a local Swift Package.

Stages `vendor/bergamot/VipiBergamot.xcframework` + `vendor/bergamot/Package.swift`
for Xcode / SwiftPM (`ios/project.yml`).

- Without flags: verifies an already-staged `vendor/bergamot/VipiBergamot.xcframework`
  and writes `Package.swift` if needed.
- `--prebuilt <path>`: copies and verifies a prebuilt `VipiBergamot.xcframework`.
- `--build`: builds `VipiBergamot.xcframework` from complete source on macOS using
  `android/vendor/bergamot`, `android/app/src/main/cpp/bergamot_ssplit.cpp`, and
  `ios/VipiBergamot/` (applying the two surgical iOS patches to a temporary staging copy).
"""

from __future__ import annotations

import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

IOS_DIR = Path(__file__).resolve().parent
REPO_ROOT = IOS_DIR.parent
SOURCE_ROOT = IOS_DIR / "VipiBergamot"
DEFAULT_VENDOR_ROOT = REPO_ROOT / "vendor/bergamot"

PACKAGE_SWIFT = """\
// swift-tools-version: 6.0
import PackageDescription

let package = Package(
    name: "VipiBergamot",
    platforms: [.iOS(.v18)],
    products: [
        .library(name: "VipiBergamot", targets: ["VipiBergamot"])
    ],
    targets: [
        .binaryTarget(
            name: "VipiBergamot",
            path: "VipiBergamot.xcframework"
        )
    ]
)
"""

REQUIRED_SLICES = (
    "ios-arm64/VipiBergamot.framework/VipiBergamot",
    "ios-arm64/VipiBergamot.framework/Headers/vipi_bergamot_c_api.h",
    "ios-arm64/VipiBergamot.framework/Modules/module.modulemap",
    "ios-arm64-simulator/VipiBergamot.framework/VipiBergamot",
    "ios-arm64-simulator/VipiBergamot.framework/Headers/vipi_bergamot_c_api.h",
    "ios-arm64-simulator/VipiBergamot.framework/Modules/module.modulemap",
)


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


def is_staged(root: Path) -> bool:
    xcf = root / "VipiBergamot.xcframework"
    if not (xcf / "Info.plist").is_file() or not (root / "Package.swift").is_file():
        return False
    return all((xcf / rel).is_file() for rel in REQUIRED_SLICES)


def verify_xcframework(xcf: Path) -> dict[str, str]:
    if not (xcf / "Info.plist").is_file():
        raise RuntimeError(f"Missing VipiBergamot.xcframework Info.plist at {xcf}")
    for rel in REQUIRED_SLICES:
        p = xcf / rel
        if not p.is_file() or p.stat().st_size == 0:
            raise RuntimeError(f"Missing or empty slice artifact: {p}")
    return {
        "ios-arm64": sha256_file(xcf / "ios-arm64/VipiBergamot.framework/VipiBergamot"),
        "ios-arm64-simulator": sha256_file(
            xcf / "ios-arm64-simulator/VipiBergamot.framework/VipiBergamot"
        ),
    }


def write_package_swift(root: Path) -> None:
    root.mkdir(parents=True, exist_ok=True)
    pkg = root / "Package.swift"
    if not pkg.is_file() or pkg.read_text(encoding="utf-8") != PACKAGE_SWIFT:
        pkg.write_text(PACKAGE_SWIFT, encoding="utf-8")


def build_from_source(root: Path, jobs: int) -> None:
    if sys.platform != "darwin":
        raise RuntimeError(
            "Building VipiBergamot.xcframework requires macOS with Xcode CLT."
        )
    bergamot_src = REPO_ROOT / "android/vendor/bergamot"
    ssplit_src = REPO_ROOT / "android/app/src/main/cpp/bergamot_ssplit.cpp"
    if not bergamot_src.is_dir() or not ssplit_src.is_file():
        raise RuntimeError("Missing android/vendor/bergamot or bergamot_ssplit.cpp")

    root.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="vipi-bergamot-build-", dir=root) as tmp:
        tmp_path = Path(tmp)
        stage_bergamot = tmp_path / "bergamot"
        shutil.copytree(bergamot_src, stage_bergamot)
        for patch_name in (
            "0001-marian-ios-skip-terminate-handler.patch",
            "0002-cpuinfo-apple-feat-dotprod-sysctl.patch",
        ):
            patch_path = SOURCE_ROOT / "patches" / patch_name
            subprocess.run(
                ["patch", "-p1", "-d", str(stage_bergamot), "-i", str(patch_path)],
                check=True,
            )
        out_xcf = tmp_path / "VipiBergamot.xcframework"
        subprocess.run(
            [
                sys.executable,
                str(SOURCE_ROOT / "build_xcframework.py"),
                "--root",
                str(SOURCE_ROOT),
                "--bergamot-root",
                str(stage_bergamot),
                "--ssplit-cpp",
                str(ssplit_src),
                "--build-dir",
                str(tmp_path / "build"),
                "--output",
                str(out_xcf),
                "--jobs",
                str(jobs),
            ],
            check=True,
        )
        verify_xcframework(out_xcf)
        dest_xcf = root / "VipiBergamot.xcframework"
        if dest_xcf.exists():
            shutil.rmtree(dest_xcf)
        shutil.move(str(out_xcf), str(dest_xcf))
    write_package_swift(root)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--vendor-root",
        type=Path,
        default=DEFAULT_VENDOR_ROOT,
        help="Destination directory for staged SPM package + XCFramework",
    )
    parser.add_argument(
        "--prebuilt",
        type=Path,
        default=None,
        help="Path to an existing VipiBergamot.xcframework to stage and verify",
    )
    parser.add_argument(
        "--build",
        action="store_true",
        help="Build VipiBergamot.xcframework from source on macOS when absent",
    )
    parser.add_argument("--jobs", type=int, default=os.cpu_count() or 8)
    args = parser.parse_args()

    root = args.vendor_root.resolve()
    dest_xcf = root / "VipiBergamot.xcframework"

    prebuilt = args.prebuilt
    if prebuilt is None and os.environ.get("VIPI_BERGAMOT_PREBUILT_XCF"):
        prebuilt = Path(os.environ["VIPI_BERGAMOT_PREBUILT_XCF"])

    if prebuilt is not None and not is_staged(root):
        src_xcf = prebuilt.resolve()
        verify_xcframework(src_xcf)
        root.mkdir(parents=True, exist_ok=True)
        if dest_xcf.exists():
            shutil.rmtree(dest_xcf)
        shutil.copytree(src_xcf, dest_xcf)
        write_package_swift(root)
    elif not is_staged(root):
        if (dest_xcf / "Info.plist").is_file():
            verify_xcframework(dest_xcf)
            write_package_swift(root)
        elif args.build:
            build_from_source(root, args.jobs)
        else:
            raise RuntimeError(
                f"VipiBergamot.xcframework not staged at {root}; "
                "pass --build on macOS or --prebuilt <path>."
            )

    digests = verify_xcframework(dest_xcf)
    write_package_swift(root)
    print(
        json.dumps(
            {
                "verified": True,
                "root": str(root),
                "slices": digests,
            }
        )
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
