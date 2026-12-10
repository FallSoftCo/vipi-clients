#!/usr/bin/env python3
"""Validate data/speech/neural-voices.json schema, digests, licenses, URLs, and eSpeak-NG parity."""

from __future__ import annotations

import json
import pathlib
import re
import sys
from urllib.parse import urlparse

REPO_ROOT = pathlib.Path(__file__).resolve().parent.parent
MANIFEST_PATH = REPO_ROOT / "data/speech/neural-voices.json"
ESPEAK_MANIFEST_PATH = (
    REPO_ROOT / "android/app/src/main/assets/speech/espeak-ng-699e7969/manifest.json"
)

TOP_LEVEL_KEYS = frozenset({"version", "defaultBaseUrl", "voices"})
VOICE_KEYS = frozenset(
    {
        "language",
        "id",
        "espeakVoice",
        "sampleRate",
        "speakerId",
        "baseUrl",
        "onnxPath",
        "onnxBytes",
        "onnxSha256",
        "configPath",
        "configBytes",
        "configSha256",
        "license",
    }
)
OPTIONAL_VOICE_KEYS = frozenset({"phonemeType"})
ALLOWED_PHONEME_TYPES = frozenset({"espeak", "text", "pinyin"})
ALLOWED_SAMPLE_RATES = frozenset({16000, 22050})

ALLOWED_LICENSES = frozenset(
    {
        "Public Domain",
        "Unlicense",
        "CC0",
        "MIT",
        "Apache-2.0",
        "CC-BY",
        "CC-BY 4.0",
        "CC-BY-SA 3.0 ES",
        "CC-BY-SA 4.0",
        "Open RAIL-D 1.0",
    }
)

FORBIDDEN_LICENSE_PATTERNS = (
    re.compile(r"\bnc\b", re.IGNORECASE),
    re.compile(r"\bnon[- ]?commercial\b", re.IGNORECASE),
    re.compile(r"\bpersonal\b", re.IGNORECASE),
    re.compile(r"\b(?:a)?gpl\b", re.IGNORECASE),
    re.compile(r"\bunknown\b", re.IGNORECASE),
    re.compile(r"\bproprietary\b", re.IGNORECASE),
)

HEX64_RE = re.compile(r"^[0-9a-f]{64}$")
LANG_RE = re.compile(r"^[a-z]{2,3}$")
ESPEAK_VOICE_RE = re.compile(r"^[A-Za-z0-9-]{2,24}$")


def is_strict_int(value: object) -> bool:
    return isinstance(value, int) and not isinstance(value, bool)


def validate_https_url(url: object, label: str, errors: list[str]) -> bool:
    if not isinstance(url, str) or not url:
        errors.append(f"{label}: expected non-empty HTTPS URL string")
        return False
    parsed = urlparse(url)
    if parsed.scheme != "https" or not parsed.netloc:
        errors.append(f"{label}: must be an HTTPS URL with a valid host, got {url!r}")
        return False
    if parsed.username or parsed.password:
        errors.append(f"{label}: must not contain embedded credentials")
        return False
    if parsed.query or parsed.fragment:
        errors.append(f"{label}: must not contain query or fragment components")
        return False
    return True


def validate_relative_path(
    path: object, suffix: str, label: str, errors: list[str]
) -> bool:
    if not isinstance(path, str) or not path:
        errors.append(f"{label}: expected non-empty relative path")
        return False
    if path.startswith("/") or "\\" in path:
        errors.append(f"{label}: must be a POSIX relative path, got {path!r}")
        return False
    parts = path.split("/")
    if any(part in {"", ".", ".."} for part in parts):
        errors.append(f"{label}: contains invalid path segment in {path!r}")
        return False
    if not path.endswith(suffix):
        errors.append(f"{label}: must end with {suffix!r}, got {path!r}")
        return False
    return True


def load_bundled_espeak_voices() -> set[str]:
    data = json.loads(ESPEAK_MANIFEST_PATH.read_text(encoding="utf-8"))
    return {
        row["path"].split("/")[-1]
        for row in data.get("files", [])
        if "/lang/" in row.get("path", "")
    }


def validate_manifest(
    manifest_path: pathlib.Path = MANIFEST_PATH,
    espeak_manifest_path: pathlib.Path = ESPEAK_MANIFEST_PATH,
) -> tuple[list[str], int, int]:
    errors: list[str] = []
    if not manifest_path.is_file():
        return ([f"Missing manifest: {manifest_path}"], 0, 0)

    try:
        root = json.loads(manifest_path.read_text(encoding="utf-8"))
    except json.JSONDecodeError as exc:
        return ([f"{manifest_path}: invalid JSON: {exc}"], 0, 0)

    if not isinstance(root, dict):
        return ([f"{manifest_path}: root must be a JSON object"], 0, 0)

    extra_top = set(root.keys()) - TOP_LEVEL_KEYS
    missing_top = TOP_LEVEL_KEYS - set(root.keys())
    if missing_top:
        errors.append(f"Root missing required keys: {sorted(missing_top)}")
    if extra_top:
        errors.append(f"Root contains unexpected keys: {sorted(extra_top)}")

    version = root.get("version")
    if not is_strict_int(version) or version != 1:
        errors.append(f"version must be integer 1, got {version!r}")

    default_base_url = root.get("defaultBaseUrl")
    if validate_https_url(default_base_url, "defaultBaseUrl", errors):
        if not str(default_base_url).endswith("/"):
            errors.append(f"defaultBaseUrl must end with '/': {default_base_url!r}")

    voices = root.get("voices")
    if not isinstance(voices, list) or not voices:
        errors.append("voices must be a non-empty list")
        return (errors, 0, 0)

    bundled_espeak: set[str] = set()
    if espeak_manifest_path.is_file():
        bundled_espeak = load_bundled_espeak_voices()
    else:
        errors.append(
            f"Missing Android bundled eSpeak manifest: {espeak_manifest_path}"
        )

    seen_languages: set[str] = set()
    seen_ids: set[str] = set()
    multi_speaker_count = 0

    for idx, entry in enumerate(voices):
        label = f"voices[{idx}]"
        if not isinstance(entry, dict):
            errors.append(f"{label}: entry must be a JSON object")
            continue

        missing = VOICE_KEYS - set(entry.keys())
        extra = set(entry.keys()) - (VOICE_KEYS | OPTIONAL_VOICE_KEYS)
        if missing:
            errors.append(f"{label}: missing keys {sorted(missing)}")
        if extra:
            errors.append(f"{label}: unexpected keys {sorted(extra)}")

        lang = entry.get("language")
        vid = entry.get("id")
        if not isinstance(lang, str) or not LANG_RE.match(lang):
            errors.append(f"{label}: invalid language code {lang!r}")
        else:
            if lang in seen_languages:
                errors.append(f"{label}: duplicate language code {lang!r}")
            seen_languages.add(lang)

        if not isinstance(vid, str) or not vid.strip():
            errors.append(f"{label}: invalid voice id {vid!r}")
        else:
            if vid in seen_ids:
                errors.append(f"{label}: duplicate voice id {vid!r}")
            seen_ids.add(vid)
            label = f"{lang}:{vid}"

        phoneme_type = entry.get("phonemeType", "espeak")
        if (
            not isinstance(phoneme_type, str)
            or phoneme_type not in ALLOWED_PHONEME_TYPES
        ):
            errors.append(
                f"{label}: phonemeType must be one of {sorted(ALLOWED_PHONEME_TYPES)}, got {phoneme_type!r}"
            )

        espeak_voice = entry.get("espeakVoice")
        if not isinstance(espeak_voice, str) or not ESPEAK_VOICE_RE.match(espeak_voice):
            errors.append(f"{label}: invalid espeakVoice {espeak_voice!r}")
        elif (
            phoneme_type == "espeak"
            and bundled_espeak
            and espeak_voice not in bundled_espeak
        ):
            errors.append(
                f"{label}: espeakVoice {espeak_voice!r} not found in Android bundled espeak-ng-data"
            )

        sample_rate = entry.get("sampleRate")
        if not is_strict_int(sample_rate) or sample_rate not in ALLOWED_SAMPLE_RATES:
            errors.append(
                f"{label}: sampleRate must be one of {sorted(ALLOWED_SAMPLE_RATES)}, got {sample_rate!r}"
            )

        speaker_id = entry.get("speakerId")
        if speaker_id is not None:
            if not is_strict_int(speaker_id) or speaker_id < 0:
                errors.append(
                    f"{label}: speakerId must be null or non-negative integer, got {speaker_id!r}"
                )
            else:
                multi_speaker_count += 1

        base_url = entry.get("baseUrl")
        effective_base = default_base_url if base_url is None else base_url
        if base_url is not None:
            validate_https_url(base_url, f"{label}.baseUrl", errors)

        onnx_path = entry.get("onnxPath")
        config_path = entry.get("configPath")
        onnx_ok = validate_relative_path(
            onnx_path, ".onnx", f"{label}.onnxPath", errors
        )
        cfg_ok = validate_relative_path(
            config_path, ".onnx.json", f"{label}.configPath", errors
        )
        if onnx_ok and isinstance(effective_base, str):
            validate_https_url(
                f"{effective_base.rstrip('/')}/{str(onnx_path).lstrip('/')}",
                f"{label}.onnxUrl",
                errors,
            )
        if cfg_ok and isinstance(effective_base, str):
            validate_https_url(
                f"{effective_base.rstrip('/')}/{str(config_path).lstrip('/')}",
                f"{label}.configUrl",
                errors,
            )

        onnx_bytes = entry.get("onnxBytes")
        if not is_strict_int(onnx_bytes) or onnx_bytes <= 0:
            errors.append(
                f"{label}: onnxBytes must be positive int, got {onnx_bytes!r}"
            )

        config_bytes = entry.get("configBytes")
        if not is_strict_int(config_bytes) or config_bytes <= 0:
            errors.append(
                f"{label}: configBytes must be positive int, got {config_bytes!r}"
            )

        onnx_sha = entry.get("onnxSha256")
        if not isinstance(onnx_sha, str) or not HEX64_RE.match(onnx_sha):
            errors.append(f"{label}: invalid onnxSha256 {onnx_sha!r}")

        cfg_sha = entry.get("configSha256")
        if not isinstance(cfg_sha, str) or not HEX64_RE.match(cfg_sha):
            errors.append(f"{label}: invalid configSha256 {cfg_sha!r}")

        lic = entry.get("license")
        if not isinstance(lic, str) or not lic.strip():
            errors.append(f"{label}: missing license")
        else:
            for pattern in FORBIDDEN_LICENSE_PATTERNS:
                if pattern.search(lic):
                    errors.append(f"{label}: disallowed license {lic!r}")
            if lic not in ALLOWED_LICENSES:
                errors.append(
                    f"{label}: license {lic!r} is not in commercial allowlist "
                    f"{sorted(ALLOWED_LICENSES)}"
                )

    return (errors, len(voices), multi_speaker_count)


def main() -> int:
    errors, count, multi_speaker = validate_manifest()
    if errors:
        for err in errors:
            print(f"ERROR: {err}", file=sys.stderr)
        print(
            f"\nNeural voices manifest check failed with {len(errors)} violation(s).",
            file=sys.stderr,
        )
        return 1
    print(
        f"Neural voices manifest check passed: {count} voices "
        f"({multi_speaker} multi-speaker), all HTTPS URLs, SHA-256 digests, "
        f"bundled eSpeak-NG voices, and commercial licenses verified."
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
