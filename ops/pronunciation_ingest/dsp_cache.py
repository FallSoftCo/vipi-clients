"""Atomic file I/O, collision-free download naming, and incremental DSP cache."""

from __future__ import annotations

import hashlib
import json
import math
import os
import re
import secrets
from dataclasses import dataclass
from pathlib import Path

CONDITION_CACHE_VERSION = 3
DEFAULT_PRE_ROLL_MS = 100
DEFAULT_RELEASE_TAIL_MS = 180
DEFAULT_FADE_IN_MS = 5
DEFAULT_FADE_OUT_MS = 10
_SAFE_EXT_RE = re.compile(r"\.[a-z0-9]{1,8}")
_CHUNK_BYTES = 65_536


@dataclass(frozen=True, slots=True)
class ConditionedAudioResult:
    """Encoded Ogg Opus bytes plus verified DSP metrics."""

    opus_bytes: bytes
    duration_ms: int
    speech_start_ms: int
    speech_end_ms: int
    lufs: float
    f0_median_hz: float
    rms_dbfs: float
    snr_db: float
    acoustic_studio_score: float = 0.85


def atomic_write_bytes(dest: Path, data: bytes) -> Path:
    """Write bytes crash-safely via `.tmp.<pid>.<rand>` + `os.replace()`."""
    dest.parent.mkdir(parents=True, exist_ok=True)
    tmp_path = dest.parent / f".{dest.name}.tmp.{os.getpid()}.{secrets.token_hex(6)}"
    try:
        with tmp_path.open("wb") as fh:
            fh.write(data)
            fh.flush()
            os.fsync(fh.fileno())
        os.replace(tmp_path, dest)
    except BaseException:
        tmp_path.unlink(missing_ok=True)
        raise
    return dest


def atomic_write_text(dest: Path, text: str, *, encoding: str = "utf-8") -> Path:
    """Write UTF-8 text crash-safely via `.tmp.<pid>.<rand>` + `os.replace()`."""
    return atomic_write_bytes(dest, text.encode(encoding))


def raw_download_filename(source_id: str, slug: str) -> str:
    """Derive a collision-free raw download filename `SHA-256(source_id:slug)[:24] + ext`."""
    digest = hashlib.sha256(f"{source_id}:{slug}".encode("utf-8")).hexdigest()[:24]
    ext = Path(slug).suffix.lower()
    if not ext or not _SAFE_EXT_RE.fullmatch(ext):
        ext = ".audio"
    return f"{digest}{ext}"


def sha256_path(path: Path) -> str:
    """Stream-hash a file on disk using SHA-256."""
    hasher = hashlib.sha256()
    with path.open("rb") as fh:
        while chunk := fh.read(_CHUNK_BYTES):
            hasher.update(chunk)
    return hasher.hexdigest()


def compute_audio_cache_key(
    input_path: Path,
    *,
    bitrate: str,
    min_duration_ms: int,
    max_duration_ms: int,
    min_rms_dbfs: float,
    min_snr_db: float,
    pre_roll_ms: int = DEFAULT_PRE_ROLL_MS,
    release_tail_ms: int = DEFAULT_RELEASE_TAIL_MS,
    fade_in_ms: int = DEFAULT_FADE_IN_MS,
    fade_out_ms: int = DEFAULT_FADE_OUT_MS,
) -> str:
    """Compute a deterministic SHA-256 cache key for an input file + DSP v3 settings."""
    file_digest = sha256_path(input_path)
    spec = (
        f"vipi-dsp-v{CONDITION_CACHE_VERSION}|dsp_v{CONDITION_CACHE_VERSION}|{bitrate}|"
        f"pre={pre_roll_ms}|tail={release_tail_ms}|"
        f"fi={fade_in_ms}|fo={fade_out_ms}|"
        f"{min_duration_ms}|{max_duration_ms}|"
        f"{min_rms_dbfs:.4f}|{min_snr_db:.4f}|{file_digest}"
    )
    return hashlib.sha256(spec.encode("utf-8")).hexdigest()


def _is_valid_int(val: object) -> bool:
    return isinstance(val, int) and not isinstance(val, bool)


def _is_finite_num(val: object) -> bool:
    return (
        isinstance(val, (int, float))
        and not isinstance(val, bool)
        and math.isfinite(float(val))
    )


def load_conditioned_cache(
    cache_dir: Path,
    cache_key: str,
    *,
    expected_bitrate: str,
) -> ConditionedAudioResult | None:
    """Load and verify a cached `{sha256}.opus` + `{sha256}.meta.json` pair."""
    opus_path = cache_dir / f"{cache_key}.opus"
    meta_path = cache_dir / f"{cache_key}.meta.json"
    if not meta_path.is_file() or not opus_path.is_file():
        return None

    try:
        meta = json.loads(meta_path.read_text(encoding="utf-8"))
        if not isinstance(meta, dict):
            return None
        if meta.get("schema_version") != CONDITION_CACHE_VERSION:
            return None
        if meta.get("bitrate") != expected_bitrate:
            return None

        expected_len = meta.get("opus_bytes_len")
        expected_sha = meta.get("opus_sha256")
        if not _is_valid_int(expected_len) or not isinstance(expected_sha, str):
            return None

        duration_ms = meta.get("duration_ms")
        speech_start_ms = meta.get("speech_start_ms")
        speech_end_ms = meta.get("speech_end_ms")
        if not (
            _is_valid_int(duration_ms)
            and _is_valid_int(speech_start_ms)
            and _is_valid_int(speech_end_ms)
        ):
            return None
        assert isinstance(duration_ms, int)
        assert isinstance(speech_start_ms, int)
        assert isinstance(speech_end_ms, int)
        if not (
            0 <= speech_start_ms <= speech_end_ms <= duration_ms and duration_ms > 0
        ):
            return None

        float_keys = (
            "lufs",
            "f0_median_hz",
            "rms_dbfs",
            "snr_db",
            "acoustic_studio_score",
        )
        if not all(_is_finite_num(meta.get(k)) for k in float_keys):
            return None
        studio_score = float(meta["acoustic_studio_score"])
        if not (0.0 <= studio_score <= 1.0):
            return None

        opus_bytes = opus_path.read_bytes()
        if len(opus_bytes) != expected_len:
            return None
        if hashlib.sha256(opus_bytes).hexdigest() != expected_sha:
            return None

        return ConditionedAudioResult(
            opus_bytes=opus_bytes,
            duration_ms=duration_ms,
            speech_start_ms=speech_start_ms,
            speech_end_ms=speech_end_ms,
            lufs=float(meta["lufs"]),
            f0_median_hz=float(meta["f0_median_hz"]),
            rms_dbfs=float(meta["rms_dbfs"]),
            snr_db=float(meta["snr_db"]),
            acoustic_studio_score=studio_score,
        )
    except (OSError, ValueError, TypeError):
        return None


def store_conditioned_cache(
    cache_dir: Path,
    cache_key: str,
    *,
    bitrate: str,
    entry: ConditionedAudioResult,
) -> tuple[Path, Path]:
    """Persist `{sha256}.opus` then `{sha256}.meta.json` atomically to `cache_dir`."""
    opus_path = cache_dir / f"{cache_key}.opus"
    meta_path = cache_dir / f"{cache_key}.meta.json"

    atomic_write_bytes(opus_path, entry.opus_bytes)
    meta_payload = {
        "schema_version": CONDITION_CACHE_VERSION,
        "bitrate": bitrate,
        "opus_sha256": hashlib.sha256(entry.opus_bytes).hexdigest(),
        "opus_bytes_len": len(entry.opus_bytes),
        "duration_ms": entry.duration_ms,
        "speech_start_ms": entry.speech_start_ms,
        "speech_end_ms": entry.speech_end_ms,
        "lufs": entry.lufs,
        "f0_median_hz": entry.f0_median_hz,
        "rms_dbfs": entry.rms_dbfs,
        "snr_db": entry.snr_db,
        "acoustic_studio_score": entry.acoustic_studio_score,
    }
    atomic_write_text(
        meta_path,
        json.dumps(meta_payload, sort_keys=True, separators=(",", ":")) + "\n",
    )
    return opus_path, meta_path
