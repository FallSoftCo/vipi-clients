#!/usr/bin/env python3
"""Prepare a private, reviewable client-source archive from one committed revision.

No Git history, backend, operations, credentials, private receipts or research
conversation datasets are selected. This command neither publishes nor signs a
release. Native builds, dependency compatibility and the final distribution
review remain separate from this archive's exact-file verification.
"""

import argparse
import gzip
import hashlib
import io
import json
import os
from pathlib import Path, PurePosixPath
import posixpath
import shutil
import subprocess
import tarfile

TREES = ("android", "ios", "data/readings", "data/tutorial", "data/translation")
FILES = (
    "CLIENT_SOURCE.md",
    "scripts/build-android.sh",
    "scripts/fetch-bergamot-packs.py",
    "scripts/android-dependency-inventory.gradle",
    "scripts/collect-android-notices.py",
    "scripts/check-client-reading-data.py",
    "scripts/prepare-ios-project.sh",
    "scripts/prepare-client-source.py",
    "scripts/export-marked-chinese-readings.mjs",
    "scripts/build-arabic-reading-lexicon.py",
    "scripts/curate-reading-lexicons.py",
    "qa/protocol/alone-time-vectors-v1.json",
    "qa/protocol/arabic-immersion-vectors-v1.json",
    "qa/protocol/custom-sounds-vectors-v1.json",
    "qa/protocol/etiquette-vectors-v1.json",
    "qa/protocol/floor0-walkie-threadflow-vectors-v1.json",
    "qa/protocol/grammar/af-grammar-vectors-v1.json",
    "qa/protocol/grammar/arabic-grammar-vectors-v1.json",
    "qa/protocol/grammar/az-grammar-vectors-v1.json",
    "qa/protocol/grammar/be-grammar-vectors-v1.json",
    "qa/protocol/grammar/bengali-grammar-vectors-v1.json",
    "qa/protocol/grammar/bg-grammar-vectors-v1.json",
    "qa/protocol/grammar/bs-grammar-vectors-v1.json",
    "qa/protocol/grammar/catalan-grammar-vectors-v1.json",
    "qa/protocol/grammar/cy-grammar-vectors-v1.json",
    "qa/protocol/grammar/czech-grammar-vectors-v1.json",
    "qa/protocol/grammar/danish-grammar-vectors-v1.json",
    "qa/protocol/grammar/de-grammar-vectors-v1.json",
    "qa/protocol/grammar/dutch-grammar-vectors-v1.json",
    "qa/protocol/grammar/english-grammar-vectors-v1.json",
    "qa/protocol/grammar/eo-grammar-vectors-v1.json",
    "qa/protocol/grammar/es-grammar-vectors-v1.json",
    "qa/protocol/grammar/estonian-grammar-vectors-v1.json",
    "qa/protocol/grammar/eu-grammar-vectors-v1.json",
    "qa/protocol/grammar/finnish-grammar-vectors-v1.json",
    "qa/protocol/grammar/french-grammar-vectors-v1.json",
    "qa/protocol/grammar/ga-grammar-vectors-v1.json",
    "qa/protocol/grammar/gl-grammar-vectors-v1.json",
    "qa/protocol/grammar/greek-grammar-vectors-v1.json",
    "qa/protocol/grammar/gujarati-grammar-vectors-v1.json",
    "qa/protocol/grammar/hebrew-grammar-vectors-v1.json",
    "qa/protocol/grammar/hindi-grammar-vectors-v1.json",
    "qa/protocol/grammar/hr-grammar-vectors-v1.json",
    "qa/protocol/grammar/ht-grammar-vectors-v1.json",
    "qa/protocol/grammar/hungarian-grammar-vectors-v1.json",
    "qa/protocol/grammar/indonesian-grammar-vectors-v1.json",
    "qa/protocol/grammar/is-grammar-vectors-v1.json",
    "qa/protocol/grammar/italian-grammar-vectors-v1.json",
    "qa/protocol/grammar/ja-grammar-vectors-v1.json",
    "qa/protocol/grammar/ka-grammar-vectors-v1.json",
    "qa/protocol/grammar/kannada-grammar-vectors-v1.json",
    "qa/protocol/grammar/ko-grammar-vectors-v1.json",
    "qa/protocol/grammar/latvian-grammar-vectors-v1.json",
    "qa/protocol/grammar/lithuanian-grammar-vectors-v1.json",
    "qa/protocol/grammar/malay-grammar-vectors-v1.json",
    "qa/protocol/grammar/malayalam-grammar-vectors-v1.json",
    "qa/protocol/grammar/marathi-grammar-vectors-v1.json",
    "qa/protocol/grammar/mk-grammar-vectors-v1.json",
    "qa/protocol/grammar/mt-grammar-vectors-v1.json",
    "qa/protocol/grammar/norwegian-grammar-vectors-v1.json",
    "qa/protocol/grammar/persian-grammar-vectors-v1.json",
    "qa/protocol/grammar/polish-grammar-vectors-v1.json",
    "qa/protocol/grammar/portuguese-grammar-vectors-v1.json",
    "qa/protocol/grammar/romanian-grammar-vectors-v1.json",
    "qa/protocol/grammar/ru-grammar-vectors-v1.json",
    "qa/protocol/grammar/sk-grammar-vectors-v1.json",
    "qa/protocol/grammar/sl-grammar-vectors-v1.json",
    "qa/protocol/grammar/sq-grammar-vectors-v1.json",
    "qa/protocol/grammar/sr-grammar-vectors-v1.json",
    "qa/protocol/grammar/swahili-grammar-vectors-v1.json",
    "qa/protocol/grammar/swedish-grammar-vectors-v1.json",
    "qa/protocol/grammar/tagalog-grammar-vectors-v1.json",
    "qa/protocol/grammar/tamil-grammar-vectors-v1.json",
    "qa/protocol/grammar/telugu-grammar-vectors-v1.json",
    "qa/protocol/grammar/thai-grammar-vectors-v1.json",
    "qa/protocol/grammar/tr-grammar-vectors-v1.json",
    "qa/protocol/grammar/ug-grammar-vectors-v1.json",
    "qa/protocol/grammar/ukrainian-grammar-vectors-v1.json",
    "qa/protocol/grammar/urdu-grammar-vectors-v1.json",
    "qa/protocol/grammar/vietnamese-grammar-vectors-v1.json",
    "qa/protocol/grammar/zh-grammar-vectors-v1.json",
    "qa/protocol/groups-v2-vectors-v1.json",
    "qa/protocol/immersion-quota-vectors-v1.json",
    "qa/protocol/keyboard-autocorrect-vectors-v1.json",
    "qa/protocol/keyboard-wave1-layouts-v1.json",
    "qa/protocol/me-bot-intents-v1.json",
    "qa/protocol/media-radio-vectors-v1.json",
    "qa/protocol/mirror-avatar-vectors-v1.json",
    "qa/protocol/multilang-immersion-vectors-v1.json",
    "qa/protocol/personal-broadcasts-parcels-vectors-v1.json",
    "qa/protocol/phonemizer-vectors-v1.json",
    "qa/protocol/pronunciation-vectors-v1.json",
    "qa/protocol/receipt-currency-vectors-v1.json",
    "qa/protocol/share-target-vectors-v1.json",
    "qa/protocol/wire-vectors-v1.json",
    "qa/immersion/chinese-reading-upstream-r01/pinyin-pro-3.29.5.tgz",
    "qa/immersion/chinese-reading-upstream-r01/LICENSE.upstream",
    "qa/immersion/chinese-reading-upstream-r01/provenance.json",
    "qa/immersion/corpus.json",
    "qa/immersion/speech.json",
    "qa/immersion/speech-lengths.json",
    "qa/backup/ascii.vipihistory",
    "qa/backup/unicode.vipihistory",
    "qa/backup/android-history-v1.vipihistory",
    "qa/backup/ios-history-v1.vipihistory",
    "qa/backup/vectors.json",
    "qa/backup/format-v1.json",
    "qa/backup/history_v1.py",
)
FIXTURE_TREES = ()
EXCLUDED = frozenset(
    (
        "android/BUILDING.md",
        "ios/BUILDING.md",
        "android/app/src/androidTest/java/co/fallsoft/vipi/ProfileSnapshotCompareDeviceTest.kt",
    )
)
EXCLUDED_SUBTREES = ("data/immersion/", "data/lexical/", "data/examples/")
EXCLUSION_REASONS = {
    "android/BUILDING.md": "Internal host-specific build instructions",
    "ios/BUILDING.md": "Internal host-specific build instructions",
    "android/app/src/androidTest/java/co/fallsoft/vipi/ProfileSnapshotCompareDeviceTest.kt": "Private account-state diagnostic, not a client build input",
    "data/immersion/": "Retired custom translation catalogs",
    "data/lexical/": "Retired custom translation catalogs",
    "data/examples/": "Retired authored translation and reading examples",
}


def excluded_source(name):
    return name in EXCLUDED or any(
        name == prefix.rstrip("/") or name.startswith(prefix)
        for prefix in EXCLUDED_SUBTREES
    )


def selected_source(name):
    roots = (*TREES, *FILES, *FIXTURE_TREES)
    return not excluded_source(name) and any(
        name == p or name.startswith(p + "/") for p in roots
    )


def sha_file(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def safe_name(name):
    path = PurePosixPath(name)
    if path.is_absolute() or ".." in path.parts or "\\" in name:
        raise ValueError("Unsafe archive name")
    return name


STAGING_SYMLINK_SKIP_DIRS = frozenset(
    (".git", ".gradle", ".cxx", ".build", "DerivedData", "build", "__pycache__")
)


def reject_symlinks_in_selection(
    root, selections=None, skip_dirs=STAGING_SYMLINK_SKIP_DIRS
):
    """Fail if the working/staging copy of any selected source entry is a symlink.

    Guards against fuse.sshfs and staging symlink traps before archive export
    while skipping generated build output directories (unless a directory with
    that name is itself a symlink).
    """
    base = Path(root)
    if base.is_symlink():
        raise ValueError(
            "Symlinks rejected in exported source selection: root " + str(base)
        )
    targets = (*TREES, *FILES, *FIXTURE_TREES) if selections is None else selections
    found = set()
    for entry in targets:
        safe_name(entry)
        if excluded_source(entry):
            continue
        parts = PurePosixPath(entry).parts
        target = base
        symlinked = False
        for idx, part in enumerate(parts):
            target = target / part
            if target.is_symlink():
                found.add(PurePosixPath(*parts[: idx + 1]).as_posix())
                symlinked = True
                break
        if symlinked or not target.is_dir():
            continue
        for current, dirnames, filenames in os.walk(target, followlinks=False):
            current_path = Path(current)
            pruned_dirs = []
            for dirname in sorted(dirnames):
                child = current_path / dirname
                rel = child.relative_to(base).as_posix()
                if excluded_source(rel + "/") or excluded_source(rel):
                    continue
                if child.is_symlink():
                    found.add(rel)
                    continue
                if dirname not in skip_dirs:
                    pruned_dirs.append(dirname)
            dirnames[:] = pruned_dirs
            for filename in sorted(filenames):
                child = current_path / filename
                rel = child.relative_to(base).as_posix()
                if excluded_source(rel):
                    continue
                if child.is_symlink():
                    found.add(rel)
    if found:
        raise ValueError(
            "Symlinks rejected in exported source selection: "
            + ", ".join(sorted(found))
        )


def verify_provider_build_inputs(android_build, ios_project):
    # Historical releases must use their pinned exporter. Otherwise this new
    # narrower source archive could omit resources required by an old build.
    for description, content in (("Android", android_build), ("Apple", ios_project)):
        if "data/readings" not in content or any(
            prefix.rstrip("/") in content for prefix in EXCLUDED_SUBTREES
        ):
            raise ValueError(
                description
                + " revision still requires retired translation resources; reconcile the full-message source first"
            )


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--revision", required=True)
    parser.add_argument("--output", required=True, type=Path)
    parser.add_argument("--upstream-root", required=True, type=Path)
    parser.add_argument("--upstream-manifest", required=True, type=Path)
    parser.add_argument("--upstream-manifest-sha256", required=True)
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    revision = subprocess.check_output(
        ["git", "rev-parse", "--verify", args.revision + "^{commit}"],
        cwd=root,
        text=True,
    ).strip()
    output = args.output.resolve()
    if output.exists():
        raise ValueError(
            "Output exists; inspect the original result instead of overwriting it"
        )
    build_inputs = [
        subprocess.check_output(
            ["git", "show", revision + ":" + name], cwd=root, text=True
        )
        for name in ("android/app/build.gradle.kts", "ios/project.yml")
    ]
    verify_provider_build_inputs(*build_inputs)
    if sha_file(args.upstream_manifest) != args.upstream_manifest_sha256:
        raise ValueError("Upstream source manifest differs from the reviewed manifest")
    upstream = json.loads(args.upstream_manifest.read_text())["files"]
    upstream = [r for r in upstream if r["path"].endswith((".tar.gz", ".crate"))]
    if not upstream:
        raise ValueError("No retained upstream sources")
    for row in upstream:
        safe_name(row["path"])
        path = args.upstream_root / row["path"]
        if (
            path.is_symlink()
            or path.stat().st_size != row["bytes"]
            or sha_file(path) != row["sha256"]
        ):
            raise ValueError("Upstream archive differs: " + row["path"])

    selections = [*TREES, *FILES, *FIXTURE_TREES]
    reject_symlinks_in_selection(root, selections)
    # Check every explicit input exists in this revision before creating output.
    for name in selections:
        subprocess.run(
            ["git", "cat-file", "-e", revision + ":" + name],
            cwd=root,
            check=True,
            stdout=subprocess.DEVNULL,
        )
    listing = subprocess.check_output(
        ["git", "ls-tree", "-rlz", revision, "--", *selections], cwd=root
    )
    blobs = {}
    for item in listing.split(b"\0"):
        if not item:
            continue
        metadata, raw_name = item.split(b"\t", 1)
        mode, kind, oid, size = metadata.decode().split()
        name = safe_name(raw_name.decode())
        if not selected_source(name):
            continue
        if kind != "blob" or mode not in ("100644", "100755", "120000"):
            raise ValueError("Source export needs explicit handling for: " + name)
        blobs[name] = {"git_blob": oid, "bytes": int(size), "mode": mode}
    additional_bytes = sum(x["bytes"] for x in blobs.values()) + sum(
        x["bytes"] for x in upstream
    )
    output.parent.mkdir(parents=True, exist_ok=True)
    # Streaming avoids an extracted duplicate tree. Allow uncompressed payload
    # plus manifest/stream overhead and preserve a separate 1 GiB margin.
    if shutil.disk_usage(output.parent).free < additional_bytes + 1024**3:
        raise ValueError("Insufficient disk headroom for the complete archive")
    output.mkdir(mode=0o700)
    manifest = {
        "schema": "vipi-private-client-source-candidate-2",
        "revision": revision,
        "product": "full-message-on-device-provider-apis",
        "published": False,
        "complete_corresponding_source_claim": False,
        "included": selections,
        "upstream_manifest_sha256": args.upstream_manifest_sha256,
        "exclusions": [
            "Git history",
            "backend and operations",
            "private receipts",
            "external conversation research datasets",
            "signing and provider credentials",
            "Internal host-specific build instructions",
        ],
        "excluded_source_paths": sorted(EXCLUDED),
        "excluded_source_subtrees": list(EXCLUDED_SUBTREES),
        "excluded_source_reasons": EXCLUSION_REASONS,
        "files": {},
        "remaining": [
            "Final signed build/source identity",
            "Native dependency source-build instructions and complete combined dependency review",
            "Secret/privacy and language-data attribution review of this exact archive",
            "Public publication and store submission",
        ],
    }
    archive_path = output / "vipi-client-source-candidate.tar.gz"
    with (
        archive_path.open("xb") as raw,
        gzip.GzipFile(
            filename="", mode="wb", fileobj=raw, mtime=0, compresslevel=1
        ) as compressed,
        tarfile.open(fileobj=compressed, mode="w|") as target,
    ):

        def add(name, stream, size, mode=0o644):
            safe_name(name)
            if name in manifest["files"]:
                raise ValueError("Duplicate source member: " + name)
            info = tarfile.TarInfo(name)
            info.size = size
            info.mode = mode
            info.mtime = 0
            # One source blob at a time (largest retained file is about24MiB).
            content = stream.read(size + 1)
            if len(content) != size:
                raise ValueError("Input length changed: " + name)
            target.addfile(info, io.BytesIO(content))
            manifest["files"][name] = {
                "bytes": size,
                "sha256": hashlib.sha256(content).hexdigest(),
            }
            return content

        command = subprocess.Popen(
            ["git", "archive", "--format=tar", revision, "--", *selections],
            cwd=root,
            stdout=subprocess.PIPE,
        )
        try:
            with tarfile.open(fileobj=command.stdout, mode="r|") as source:
                for member in source:
                    if member.isdir():
                        continue
                    if not selected_source(member.name):
                        continue
                    if member.name not in blobs:
                        raise ValueError("Unexpected source member")
                    expected = blobs[member.name]
                    if member.issym() and expected["mode"] == "120000":
                        # Preserve relative internal source links cleanly;
                        # never dereference host files or permit an escaping link.
                        name = member.name
                        link = member.linkname
                        resolved = posixpath.normpath(
                            posixpath.join(posixpath.dirname(name), link)
                        )
                        if (
                            link.startswith("/")
                            or resolved not in blobs
                            or blobs[resolved]["mode"] == "120000"
                        ):
                            raise ValueError(
                                "Source symlink does not resolve to an included regular source file"
                            )
                        content = link.encode()
                        info = tarfile.TarInfo(name)
                        info.type = tarfile.SYMTYPE
                        info.linkname = link
                        info.mode = 0o777
                        target.addfile(info)
                        manifest["files"][name] = {
                            "bytes": len(content),
                            "sha256": hashlib.sha256(content).hexdigest(),
                            "symlink": link,
                            "resolved_member": resolved,
                        }
                    elif member.isfile() and expected["mode"] != "120000":
                        content = add(
                            member.name,
                            source.extractfile(member),
                            member.size,
                            int(expected["mode"], 8) & 0o777,
                        )
                    else:
                        raise ValueError("Source entry type differs from Git")
                    git_hash = hashlib.sha1(
                        b"blob " + str(len(content)).encode() + b"\0" + content
                    ).hexdigest()
                    if git_hash != expected["git_blob"]:
                        raise ValueError("Source blob identity differs: " + member.name)
                    manifest["files"][member.name]["git_blob"] = git_hash
            if command.wait() != 0 or set(blobs) - set(manifest["files"]):
                raise ValueError("Incomplete Git archive")
        finally:
            if command.poll() is None:
                command.terminate()
                command.wait(timeout=10)
        for row in upstream:
            name = "upstream-sources/" + row["path"]
            with (args.upstream_root / row["path"]).open("rb") as stream:
                content = add(name, stream, row["bytes"])
            if hashlib.sha256(content).hexdigest() != row["sha256"]:
                raise ValueError("Upstream archive changed during capture")
        data = (json.dumps(manifest, indent=2) + "\n").encode()
        info = tarfile.TarInfo("SOURCE_MANIFEST.json")
        info.size = len(data)
        info.mode = 0o644
        target.addfile(info, io.BytesIO(data))
    (output / "manifest.json").write_bytes(data)
    receipt = {
        "state": "private_candidate_prepared",
        "revision": revision,
        "archive": archive_path.name,
        "bytes": archive_path.stat().st_size,
        "sha256": sha_file(archive_path),
        "manifest_sha256": hashlib.sha256(data).hexdigest(),
        "files": len(manifest["files"]),
        "generated_lexical_artifacts": 0,
        "retained_upstream_archives": len(upstream),
        "published": False,
    }
    (output / "receipt.json").write_text(json.dumps(receipt, indent=2) + "\n")
    print(json.dumps(receipt))


if __name__ == "__main__":
    main()
