#!/usr/bin/env python3
"""Verify the committed ScriptCore ONNX models, lexicons, and rules against provenance.json."""

from __future__ import annotations

import hashlib
import json
from pathlib import Path


def verify(directory: Path) -> dict[str, object]:
    provenance = json.loads((directory / "provenance.json").read_text(encoding="utf-8"))
    files = provenance.get("files")
    if not isinstance(files, dict) or not files:
        raise ValueError("Missing files map in scriptcore provenance.json")
    total_bytes = 0
    for name, expected in files.items():
        path = directory / name
        if not path.is_file():
            raise ValueError(f"Missing ScriptCore asset: {name}")
        data = path.read_bytes()
        if len(data) != expected["bytes"]:
            raise ValueError(
                f"ScriptCore asset {name} byte count mismatch: {len(data)} != {expected['bytes']}"
            )
        digest = hashlib.sha256(data).hexdigest()
        if digest != expected["sha256"]:
            raise ValueError(
                f"ScriptCore asset {name} SHA-256 mismatch: {digest} != {expected['sha256']}"
            )
        total_bytes += len(data)
    return {
        "verified": True,
        "files": len(files),
        "total_bytes": total_bytes,
    }


if __name__ == "__main__":
    print(json.dumps(verify(Path(__file__).resolve().parents[1] / "data/scriptcore")))
