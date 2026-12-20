#!/usr/bin/env python3
"""Verify the committed live-reading data; never prepare translation catalogs."""

import hashlib
import json
from pathlib import Path

REQUIRED_PROVENANCES = (
    ("chinese-ordinary.provenance.json", "chinese-ordinary.json"),
    ("arabic-vocalized.provenance.json", "arabic-vocalized.tsv.gz"),
    ("thai-reading.provenance.json", "thai-reading.tsv.gz"),
    ("persian-reading.provenance.json", "persian-reading.tsv.gz"),
    ("urdu-reading.provenance.json", "urdu-reading.tsv.gz"),
    ("hebrew-reading.provenance.json", "hebrew-reading.tsv.gz"),
)

SWIFT_BUNDLED_GZIP_RESOURCES = (
    "arabic-vocalized.tsv.gz",
    "thai-reading.tsv.gz",
    "persian-reading.tsv.gz",
    "urdu-reading.tsv.gz",
    "hebrew-reading.tsv.gz",
)


def verify(directory):
    directory = Path(directory)
    verified_resources = []
    for prov_name, expected_resource in REQUIRED_PROVENANCES:
        provenance = json.loads((directory / prov_name).read_text(encoding="utf-8"))
        if provenance["runtime_data"] != expected_resource:
            raise ValueError(f"Unexpected live-reading resource in {prov_name}")
        data = (directory / expected_resource).read_bytes()
        if (
            len(data) != provenance["bytes"]
            or hashlib.sha256(data).hexdigest() != provenance["sha256"]
        ):
            raise ValueError(
                f"Live-reading data {expected_resource} differs from its committed provenance"
            )
        verified_resources.append(
            {
                "resource": provenance["runtime_data"],
                "sha256": provenance["sha256"],
                "bytes": provenance["bytes"],
            }
        )
    # Keep the SwiftPM VipiCore bundled copies byte-identical to data/readings when present in repo.
    repo_root = directory.parents[1] if len(directory.parents) >= 2 else None
    if repo_root is not None:
        for name in SWIFT_BUNDLED_GZIP_RESOURCES:
            swift_copy = repo_root / "ios/VipiCore/Sources/VipiCore/Resources" / name
            if swift_copy.is_file():
                canonical = (directory / name).read_bytes()
                if swift_copy.read_bytes() != canonical:
                    raise ValueError(
                        f"VipiCore bundled {name} differs from data/readings/{name}"
                    )
    return {
        "verified": True,
        "resource": verified_resources[0]["resource"],
        "sha256": verified_resources[0]["sha256"],
        "resources": verified_resources,
    }


if __name__ == "__main__":
    print(json.dumps(verify(Path(__file__).resolve().parents[1] / "data/readings")))
