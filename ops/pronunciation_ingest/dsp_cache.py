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

from ops.pronunciation_ingest.audio_vad import (
    ADC_CLIP_MAX_CLEAN_RATIO,
    ADC_CLIP_PEAK_THRESHOLD,
    CLICK_MAX_GAP_FRAMES,
    DIGITAL_ZERO_MAX_CLEAN_RATIO,
    HF_HIGHPASS_HZ,
    SANE_NOISE_FLOOR_DBFS,
    SANE_SNR_CAP_DB,
)

CONDITION_CACHE_VERSION = 3
DEFAULT_PRE_ROLL_MS = 100
DEFAULT_RELEASE_TAIL_MS = 180
DEFAULT_FADE_IN_MS = 5
DEFAULT_FADE_OUT_MS = 10
DSP_HPF_HZ = 90
DSP_LPF_HZ = 11000
DSP_TARGET_LUFS = -16.0
DSP_TARGET_TRUE_PEAK = -1.5
DSP_PRE_GAIN_TARGET_LUFS = -18.0
DSP_EQ_LOW_CUT_HZ = 280
DSP_EQ_LOW_CUT_DB = -2.0
DSP_EQ_PRESENCE_HZ = 3200
DSP_EQ_PRESENCE_DB = 2.5
DSP_COMP_THRESHOLD_DB = -22.0
DSP_COMP_RATIO = 2.5
DSP_BROADBAND_VAD_FLOOR_DBFS = -50.0
DSP_HF_VAD_FLOOR_DBFS = -58.0
DSP_HF_MIN_DYNAMIC_RANGE_DB = 12.0
_SAFE_EXT_RE = re.compile(r"\.[a-z0-9]{1,8}")
_CHUNK_BYTES = 65_536


def build_dsp_config_signature(**overrides: float | int) -> str:
    """Hash all DSP filter & acoustic scorer constants to detect future config drift."""
    cfg: dict[str, float | int] = {
        "hpf_hz": DSP_HPF_HZ,
        "lpf_hz": DSP_LPF_HZ,
        "target_lufs": DSP_TARGET_LUFS,
        "target_true_peak": DSP_TARGET_TRUE_PEAK,
        "pre_gain_target_lufs": DSP_PRE_GAIN_TARGET_LUFS,
        "eq_low_cut_hz": DSP_EQ_LOW_CUT_HZ,
        "eq_low_cut_db": DSP_EQ_LOW_CUT_DB,
        "eq_presence_hz": DSP_EQ_PRESENCE_HZ,
        "eq_presence_db": DSP_EQ_PRESENCE_DB,
        "comp_threshold_db": DSP_COMP_THRESHOLD_DB,
        "comp_ratio": DSP_COMP_RATIO,
        "bb_vad_floor_dbfs": DSP_BROADBAND_VAD_FLOOR_DBFS,
        "hf_vad_floor_dbfs": DSP_HF_VAD_FLOOR_DBFS,
        "hf_min_dyn_range_db": DSP_HF_MIN_DYNAMIC_RANGE_DB,
        "hf_highpass_hz": HF_HIGHPASS_HZ,
        "adc_clip_peak": ADC_CLIP_PEAK_THRESHOLD,
        "adc_clip_max_ratio": ADC_CLIP_MAX_CLEAN_RATIO,
        "digital_zero_max_ratio": DIGITAL_ZERO_MAX_CLEAN_RATIO,
        "sane_noise_floor_dbfs": SANE_NOISE_FLOOR_DBFS,
        "sane_snr_cap_db": SANE_SNR_CAP_DB,
        "click_max_gap_frames": CLICK_MAX_GAP_FRAMES,
    }
    cfg.update(overrides)
    encoded = json.dumps(cfg, sort_keys=True, separators=(",", ":")).encode("utf-8")
    return hashlib.sha256(encoded).hexdigest()[:16]


DSP_CONFIG_SIGNATURE = build_dsp_config_signature()
# Frozen v3 baseline signature matching existing CONDITION_CACHE_VERSION=3 disk caches.
V3_BASELINE_DSP_CONFIG_SIGNATURE = build_dsp_config_signature(
    hpf_hz=90,
    lpf_hz=11000,
    target_lufs=-16.0,
    target_true_peak=-1.5,
    pre_gain_target_lufs=-18.0,
    eq_low_cut_hz=280,
    eq_low_cut_db=-2.0,
    eq_presence_hz=3200,
    eq_presence_db=2.5,
    comp_threshold_db=-22.0,
    comp_ratio=2.5,
    bb_vad_floor_dbfs=-50.0,
    hf_vad_floor_dbfs=-58.0,
    hf_min_dyn_range_db=12.0,
    hf_highpass_hz=2500.0,
    adc_clip_peak=32700,
    adc_clip_max_ratio=0.0005,
    digital_zero_max_ratio=0.06,
    sane_noise_floor_dbfs=-68.0,
    sane_snr_cap_db=42.0,
    click_max_gap_frames=4,
)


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
    dsp_config_signature: str | None = None,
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
    sig = DSP_CONFIG_SIGNATURE if dsp_config_signature is None else dsp_config_signature
    if sig != V3_BASELINE_DSP_CONFIG_SIGNATURE:
        spec = f"{spec}|cfg={sig}"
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
