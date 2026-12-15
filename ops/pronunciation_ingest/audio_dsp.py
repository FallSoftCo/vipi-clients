"""Deterministic ffmpeg Audio DSP & 20 kbps VBR Ogg Opus conditioning pipeline.

Pipeline per audio clip (clean subprocess calls, `-map_metadata -1`):
1. Decode any input container (WAV/FLAC/OGG/MP3/Opus) -> 48 kHz mono PCM16 with
   80 Hz 2nd-order Butterworth high-pass filter (`highpass=f=80:poles=2`).
2. Frame-level VAD silence detection (`10 ms` frames):
   - Computes active speech RMS (`rms_dbfs`), noise floor, `snr_db`,
     `speech_start_ms`, `speech_end_ms`, and median fundamental frequency `f0_median_hz`.
   - Rejects silent clips, clipped/empty inputs, or clips outside `[150 ms, 6000 ms]`.
   - Computes trim boundaries preserving `20 ms` pre-roll + `40 ms` release tail.
3. Two-pass EBU R128 loudness normalization (`-16.0 LUFS`, `-1.5 dBTP`) with
   `8 ms` fade-in & `12 ms` fade-out, encoded directly to standalone Ogg Opus:
   `-map_metadata -1 -c:a libopus -b:a 20k -vbr on -application voip -ac 1 -ar 48000`.
"""

from __future__ import annotations

import array
import json
import math
import re
import subprocess
import tempfile
import wave
from dataclasses import dataclass
from pathlib import Path

from ops.pronunciation_ingest.dsp_cache import (
    ConditionedAudioResult,
    compute_audio_cache_key,
    load_conditioned_cache,
    store_conditioned_cache,
)
from ops.pronunciation_ingest.models import (
    AudioCandidate,
    ClipFlags,
    ConditionedClip,
)

OPUS_SAMPLE_RATE = 48000
TARGET_LUFS = -16.0
TARGET_TRUE_PEAK = -1.5
TARGET_LRA = 11.0
PRE_ROLL_MS = 20
RELEASE_TAIL_MS = 40
FADE_IN_MS = 8
FADE_OUT_MS = 12
MIN_DURATION_MS = 150
MAX_DURATION_MS = 6000
MAX_OPUS_BYTES = 65536
MIN_SPEECH_RMS_DBFS = -45.0
MIN_SNR_DB = 6.0

_LOUDNORM_JSON_RE = re.compile(r"\{[^{}]*\"input_i\"[^{}]*\}", re.DOTALL)


class AudioQualityError(ValueError):
    """Raised when an audio clip fails duration, silence, SNR, or encoding invariants."""


@dataclass(frozen=True, slots=True)
class AudioAnalysis:
    """Measured acoustic & VAD properties of a pre-filtered 48 kHz mono waveform."""

    total_duration_ms: int
    trim_start_ms: int
    trim_end_ms: int
    speech_start_ms: int  # Relative to trimmed clip start (typically ~20 ms).
    speech_end_ms: int  # Relative to trimmed clip start.
    trimmed_duration_ms: int
    rms_dbfs: float
    noise_floor_dbfs: float
    snr_db: float
    f0_median_hz: float


def _run_ffmpeg(
    args: list[str], *, timeout_sec: float = 30.0
) -> subprocess.CompletedProcess[str]:
    cmd = ["ffmpeg", "-hide_banner", "-nostdin", "-y", *args]
    proc = subprocess.run(
        cmd,
        capture_output=True,
        text=True,
        timeout=timeout_sec,
        check=False,
    )
    if proc.returncode != 0:
        stderr_tail = (proc.stderr or "").strip()[-400:]
        raise AudioQualityError(f"ffmpeg exited with {proc.returncode}: {stderr_tail}")
    return proc


def _estimate_f0_hz(
    samples: array.array, sample_rate: int, frame_start: int, frame_len: int
) -> float | None:
    """Lightweight autocorrelation F0 estimator for voiced speech (`70..380 Hz`)."""
    # Downsample 4x (48 kHz -> 12 kHz) for fast, accurate pitch lag search.
    ds = 4
    ds_rate = sample_rate // ds
    seg = samples[frame_start : frame_start + frame_len : ds]
    n = len(seg)
    if n < 180:
        return None

    mean_val = sum(seg) / n
    centered = [x - mean_val for x in seg]
    energy = sum(x * x for x in centered)
    if energy <= 1e-6:
        return None

    min_lag = max(1, ds_rate // 380)  # ~31 samples
    max_lag = min(n - 1, ds_rate // 70)  # ~171 samples
    corrs: list[tuple[int, float]] = []
    max_corr = 0.0
    for lag in range(min_lag, max_lag + 1):
        num = 0.0
        den_a = 0.0
        den_b = 0.0
        limit = n - lag
        for idx in range(limit):
            a = centered[idx]
            b = centered[idx + lag]
            num += a * b
            den_a += a * a
            den_b += b * b
        denom = math.sqrt(den_a * den_b)
        corr = (num / denom) if denom > 0.0 else 0.0
        corrs.append((lag, corr))
        if corr > max_corr:
            max_corr = corr

    if max_corr < 0.45:
        return None

    # Pick the FIRST strong local peak (shortest period / highest harmonic-free F0)
    # to avoid octave-halving errors (e.g. 220 Hz mis-estimated as 110 Hz).
    threshold = max(0.45, max_corr * 0.85)
    for i in range(1, len(corrs) - 1):
        lag, val = corrs[i]
        if val >= threshold and val >= corrs[i - 1][1] and val >= corrs[i + 1][1]:
            return ds_rate / float(lag)

    best_lag = max(corrs, key=lambda item: item[1])[0]
    return ds_rate / float(best_lag)


def analyze_wav_48k(
    wav_path: Path,
    *,
    min_duration_ms: int = MIN_DURATION_MS,
    max_duration_ms: int = MAX_DURATION_MS,
    min_rms_dbfs: float = MIN_SPEECH_RMS_DBFS,
    min_snr_db: float = MIN_SNR_DB,
) -> AudioAnalysis:
    """Measure VAD onset/offset, RMS, SNR, and median F0 on a 48 kHz mono PCM16 WAV."""
    with wave.open(str(wav_path), "rb") as wf:
        channels = wf.getnchannels()
        sampwidth = wf.getsampwidth()
        sample_rate = wf.getframerate()
        n_frames = wf.getnframes()
        raw = wf.readframes(n_frames)

    if channels != 1 or sampwidth != 2 or sample_rate <= 0:
        raise AudioQualityError(
            f"Expected mono PCM16 WAV, got ch={channels} width={sampwidth} sr={sample_rate}"
        )
    if n_frames == 0:
        raise AudioQualityError("Audio file contains zero frames")

    samples = array.array("h")
    samples.frombytes(raw)
    total_ms = int(round((len(samples) * 1000.0) / sample_rate))
    if total_ms < min_duration_ms:
        raise AudioQualityError(
            f"Audio too short ({total_ms} ms < {min_duration_ms} ms)"
        )

    frame_samples = max(1, sample_rate // 100)  # 10 ms frame
    frame_dbs: list[float] = []
    for offset in range(0, len(samples), frame_samples):
        chunk = samples[offset : offset + frame_samples]
        if not chunk:
            continue
        mean_sq = sum(float(s) * float(s) for s in chunk) / len(chunk)
        rms = math.sqrt(mean_sq) / 32768.0
        db = 20.0 * math.log10(max(rms, 1e-6))
        frame_dbs.append(db)

    if not frame_dbs:
        raise AudioQualityError("No analysis frames extracted")

    sorted_dbs = sorted(frame_dbs)
    peak_db = sorted_dbs[-1]
    if peak_db < min_rms_dbfs:
        raise AudioQualityError(f"Audio is silent (peak={peak_db:.1f} dBFS)")

    # Use the 2nd-percentile frame as background floor so tightly pre-trimmed studio
    # clips (with < 5% silence margins) do not mistake speech syllables for noise.
    noise_idx = min(len(sorted_dbs) - 1, max(1, int(len(sorted_dbs) * 0.02)))
    noise_floor_db = sorted_dbs[noise_idx]
    # Adaptive VAD threshold: strictly above background noise floor AND within 22 dB of peak.
    vad_thresh = max(min_rms_dbfs, noise_floor_db + 9.0, peak_db - 22.0)
    if vad_thresh > peak_db - 3.0:
        vad_thresh = peak_db - 3.0

    active_indices = [idx for idx, db in enumerate(frame_dbs) if db >= vad_thresh]
    if not active_indices:
        raise AudioQualityError(
            f"No active speech frames above threshold ({vad_thresh:.1f} dBFS)"
        )

    first_frame = active_indices[0]
    last_frame = active_indices[-1]
    raw_speech_start_ms = first_frame * 10
    raw_speech_end_ms = min(total_ms, (last_frame + 1) * 10)

    active_dbs = [frame_dbs[i] for i in active_indices]
    # Active speech RMS in linear power domain.
    speech_power = sum(10.0 ** (db / 10.0) for db in active_dbs) / len(active_dbs)
    speech_rms_db = 10.0 * math.log10(max(speech_power, 1e-12))

    # Measure noise floor outside trimmed active region if leading/trailing padding exists.
    quiet_frames = [
        db
        for idx, db in enumerate(frame_dbs)
        if idx < max(0, first_frame - 2) or idx > min(len(frame_dbs), last_frame + 2)
    ]
    if quiet_frames:
        quiet_sorted = sorted(quiet_frames)
        noise_floor_db = quiet_sorted[len(quiet_sorted) // 2]

    snr_db = max(0.0, speech_rms_db - noise_floor_db)
    if speech_rms_db < min_rms_dbfs:
        raise AudioQualityError(
            f"Speech RMS too low ({speech_rms_db:.1f} dBFS < {min_rms_dbfs:.1f} dBFS)"
        )
    if snr_db < min_snr_db:
        raise AudioQualityError(
            f"Audio SNR too low ({snr_db:.1f} dB < {min_snr_db:.1f} dB)"
        )

    trim_start_ms = max(0, raw_speech_start_ms - PRE_ROLL_MS)
    trim_end_ms = min(total_ms, raw_speech_end_ms + RELEASE_TAIL_MS)
    trimmed_duration_ms = trim_end_ms - trim_start_ms

    if trimmed_duration_ms < min_duration_ms:
        # Expand symmetrically inside available audio if word is short (e.g. "no", "si")
        # and raw audio has enough clean margin; otherwise fail min_duration bound.
        deficit = min_duration_ms - trimmed_duration_ms
        pad_left = min(trim_start_ms, deficit // 2)
        trim_start_ms -= pad_left
        trim_end_ms = min(total_ms, trim_end_ms + (deficit - pad_left))
        trimmed_duration_ms = trim_end_ms - trim_start_ms
    if trimmed_duration_ms < min_duration_ms:
        raise AudioQualityError(
            f"Trimmed speech too short ({trimmed_duration_ms} ms < {min_duration_ms} ms)"
        )
    if trimmed_duration_ms > max_duration_ms:
        raise AudioQualityError(
            f"Trimmed speech exceeds cap ({trimmed_duration_ms} ms > {max_duration_ms} ms)"
        )

    speech_start_rel = max(0, raw_speech_start_ms - trim_start_ms)
    speech_end_rel = min(trimmed_duration_ms, raw_speech_end_ms - trim_start_ms)

    # Estimate median F0 over evenly spaced active frames (max 12 frames for speed).
    pitch_window = max(1, int(sample_rate * 0.040))  # 40 ms window
    step = max(1, len(active_indices) // 12)
    f0_estimates: list[float] = []
    for frame_idx in active_indices[::step]:
        start_samp = frame_idx * frame_samples
        if start_samp + pitch_window <= len(samples):
            f0 = _estimate_f0_hz(samples, sample_rate, start_samp, pitch_window)
            if f0 is not None:
                f0_estimates.append(f0)

    f0_median = 0.0
    if f0_estimates:
        f0_estimates.sort()
        f0_median = f0_estimates[len(f0_estimates) // 2]

    return AudioAnalysis(
        total_duration_ms=total_ms,
        trim_start_ms=trim_start_ms,
        trim_end_ms=trim_end_ms,
        speech_start_ms=speech_start_rel,
        speech_end_ms=speech_end_rel,
        trimmed_duration_ms=trimmed_duration_ms,
        rms_dbfs=speech_rms_db,
        noise_floor_dbfs=noise_floor_db,
        snr_db=snr_db,
        f0_median_hz=f0_median,
    )


def _parse_loudnorm_stats(stderr: str) -> dict[str, str] | None:
    matches = _LOUDNORM_JSON_RE.findall(stderr)
    if not matches:
        return None
    try:
        parsed = json.loads(matches[-1])
        return (
            {str(k): str(v) for k, v in parsed.items()}
            if isinstance(parsed, dict)
            else None
        )
    except json.JSONDecodeError:
        return None


def _is_finite_float(value: str | None) -> bool:
    if not value:
        return False
    try:
        return math.isfinite(float(value))
    except ValueError:
        return False


def validate_ogg_opus_bytes(opus_bytes: bytes) -> None:
    """Verify bytes are a valid standalone Ogg Opus stream within size limits."""
    if len(opus_bytes) < 64:
        raise AudioQualityError(f"Ogg Opus output too small ({len(opus_bytes)} bytes)")
    if len(opus_bytes) > MAX_OPUS_BYTES:
        raise AudioQualityError(
            f"Ogg Opus output exceeds {MAX_OPUS_BYTES} bytes ({len(opus_bytes)} bytes)"
        )
    if opus_bytes[:4] != b"OggS":
        raise AudioQualityError("Output does not start with OggS magic")
    if b"OpusHead" not in opus_bytes[:128]:
        raise AudioQualityError("Ogg Opus stream missing OpusHead header")
    if b"OpusTags" not in opus_bytes[:512]:
        raise AudioQualityError("Ogg Opus stream missing OpusTags header")


def condition_audio_file(
    input_path: Path,
    *,
    bitrate: str = "20k",
    min_duration_ms: int = MIN_DURATION_MS,
    max_duration_ms: int = MAX_DURATION_MS,
    min_rms_dbfs: float = MIN_SPEECH_RMS_DBFS,
    min_snr_db: float = MIN_SNR_DB,
    cache_dir: Path | None = None,
) -> ConditionedAudioResult:
    """Run full DSP conditioning + 2-pass EBU R128 + 20 kbps Ogg Opus encoding."""
    if not input_path.exists():
        raise FileNotFoundError(f"Audio input not found: {input_path}")

    cache_key: str | None = None
    if cache_dir is not None:
        cache_key = compute_audio_cache_key(
            input_path,
            bitrate=bitrate,
            min_duration_ms=min_duration_ms,
            max_duration_ms=max_duration_ms,
            min_rms_dbfs=min_rms_dbfs,
            min_snr_db=min_snr_db,
        )
        cached = load_conditioned_cache(cache_dir, cache_key, expected_bitrate=bitrate)
        if cached is not None:
            try:
                validate_ogg_opus_bytes(cached.opus_bytes)
            except AudioQualityError:
                cached = None
        if cached is not None:
            return cached

    with tempfile.TemporaryDirectory(prefix="vipi_dsp_") as tmp:
        tmp_dir = Path(tmp)
        hpf_wav = tmp_dir / "hpf_48k.wav"
        trimmed_wav = tmp_dir / "trimmed_48k.wav"
        out_opus = tmp_dir / "out.opus"

        # Stage 1: Decode -> 48 kHz mono PCM16 + 80 Hz 2nd-order HPF, strip metadata.
        _run_ffmpeg(
            [
                "-i",
                str(input_path),
                "-map",
                "0:a:0",
                "-map_metadata",
                "-1",
                "-af",
                "highpass=f=80:poles=2",
                "-ac",
                "1",
                "-ar",
                str(OPUS_SAMPLE_RATE),
                "-c:a",
                "pcm_s16le",
                str(hpf_wav),
            ]
        )

        # Stage 2: VAD trim + quality gate + F0 profiling.
        analysis = analyze_wav_48k(
            hpf_wav,
            min_duration_ms=min_duration_ms,
            max_duration_ms=max_duration_ms,
            min_rms_dbfs=min_rms_dbfs,
            min_snr_db=min_snr_db,
        )

        start_s = analysis.trim_start_ms / 1000.0
        dur_s = analysis.trimmed_duration_ms / 1000.0
        fade_in_s = min(FADE_IN_MS / 1000.0, dur_s * 0.25)
        fade_out_s = min(FADE_OUT_MS / 1000.0, dur_s * 0.25)
        fade_out_start = max(0.0, dur_s - fade_out_s)

        trim_filter = (
            f"atrim=start={start_s:.4f}:duration={dur_s:.4f},"
            "asetpts=PTS-STARTPTS,"
            f"afade=t=in:st=0:d={fade_in_s:.4f},"
            f"afade=t=out:st={fade_out_start:.4f}:d={fade_out_s:.4f}"
        )
        _run_ffmpeg(
            [
                "-i",
                str(hpf_wav),
                "-map_metadata",
                "-1",
                "-af",
                trim_filter,
                "-ac",
                "1",
                "-ar",
                str(OPUS_SAMPLE_RATE),
                "-c:a",
                "pcm_s16le",
                str(trimmed_wav),
            ]
        )

        # Stage 3a: Two-pass EBU R128 loudness analysis.
        pass1 = _run_ffmpeg(
            [
                "-i",
                str(trimmed_wav),
                "-af",
                f"loudnorm=I={TARGET_LUFS}:TP={TARGET_TRUE_PEAK}:LRA={TARGET_LRA}:print_format=json",
                "-f",
                "null",
                "-",
            ]
        )
        stats = _parse_loudnorm_stats(pass1.stderr)

        # Stage 3b: Apply exact 2-pass loudnorm (fallback to 1-pass if clip is very short
        # and EBU R128 returns -inf) + encode 20 kbps VBR mono 48 kHz Ogg Opus.
        if (
            stats is not None
            and _is_finite_float(stats.get("input_i"))
            and _is_finite_float(stats.get("input_tp"))
            and _is_finite_float(stats.get("input_lra"))
            and _is_finite_float(stats.get("input_thresh"))
            and _is_finite_float(stats.get("target_offset"))
        ):
            loudnorm_filter = (
                f"loudnorm=I={TARGET_LUFS}:TP={TARGET_TRUE_PEAK}:LRA={TARGET_LRA}"
                f":measured_I={stats['input_i']}"
                f":measured_TP={stats['input_tp']}"
                f":measured_LRA={stats['input_lra']}"
                f":measured_thresh={stats['input_thresh']}"
                f":offset={stats['target_offset']}"
                ":linear=true:print_format=json"
            )
        else:
            loudnorm_filter = f"loudnorm=I={TARGET_LUFS}:TP={TARGET_TRUE_PEAK}:LRA={TARGET_LRA}:print_format=json"

        pass2 = _run_ffmpeg(
            [
                "-i",
                str(trimmed_wav),
                "-map_metadata",
                "-1",
                "-fflags",
                "+bitexact",
                "-af",
                f"{loudnorm_filter},aresample={OPUS_SAMPLE_RATE}",
                "-c:a",
                "libopus",
                "-b:a",
                bitrate,
                "-vbr",
                "on",
                "-application",
                "voip",
                "-ac",
                "1",
                "-ar",
                str(OPUS_SAMPLE_RATE),
                "-f",
                "ogg",
                str(out_opus),
            ]
        )

        opus_bytes = out_opus.read_bytes()
        validate_ogg_opus_bytes(opus_bytes)

        pass2_stats = _parse_loudnorm_stats(pass2.stderr)
        output_lufs = TARGET_LUFS
        if pass2_stats and _is_finite_float(pass2_stats.get("output_i")):
            output_lufs = float(pass2_stats["output_i"])

        result = ConditionedAudioResult(
            opus_bytes=opus_bytes,
            duration_ms=analysis.trimmed_duration_ms,
            speech_start_ms=analysis.speech_start_ms,
            speech_end_ms=analysis.speech_end_ms,
            lufs=output_lufs,
            f0_median_hz=analysis.f0_median_hz,
            rms_dbfs=analysis.rms_dbfs,
            snr_db=analysis.snr_db,
        )
        if cache_dir is not None and cache_key is not None:
            store_conditioned_cache(cache_dir, cache_key, bitrate=bitrate, entry=result)
        return result


def condition_candidate(
    candidate: AudioCandidate,
    *,
    license_id: int,
    audio_path: Path,
    bitrate: str = "20k",
    cache_dir: Path | None = None,
) -> ConditionedClip:
    """Condition an `AudioCandidate`'s local audio file into a `ConditionedClip`."""
    res = condition_audio_file(audio_path, bitrate=bitrate, cache_dir=cache_dir)
    flags = ClipFlags.NONE
    if candidate.is_studio:
        flags |= ClipFlags.STUDIO
    if candidate.is_phrase:
        flags |= ClipFlags.PHRASE
    if candidate.is_cv_extracted:
        flags |= ClipFlags.CV_EXTRACTED

    f0_hz = res.f0_median_hz or (candidate.f0_median_hz_hint or 0.0)
    return ConditionedClip(
        lang=candidate.lang,
        canonical_key=candidate.canonical_key,
        display_text=candidate.display_text,
        speaker_name=candidate.speaker_name,
        source_id=candidate.source_id,
        license_id=license_id,
        source_url=candidate.source_url,
        base_url=candidate.base_url,
        slug=candidate.slug,
        region_tag=candidate.region_tag or candidate.lang,
        opus_bytes=res.opus_bytes,
        duration_ms=res.duration_ms,
        speech_start_ms=res.speech_start_ms,
        speech_end_ms=res.speech_end_ms,
        lufs=res.lufs,
        f0_median_hz=f0_hz,
        rms_dbfs=res.rms_dbfs,
        snr_db=res.snr_db,
        clip_flags=flags,
        ipa=candidate.ipa,
        lemma=candidate.lemma,
        is_phrase=candidate.is_phrase,
        quality_score=candidate.quality_score,
    )
