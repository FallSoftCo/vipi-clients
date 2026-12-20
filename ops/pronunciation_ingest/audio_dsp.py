"""Deterministic ffmpeg Audio DSP v3 & 20 kbps VBR Ogg Opus mastering pipeline.

Pipeline per audio clip (clean subprocess calls, `-map_metadata -1`):
1. Decode any input container (WAV/FLAC/OGG/MP3/Opus) -> 48 kHz mono PCM16 with
   band-pass cleaning (`highpass=f=90:poles=2,lowpass=f=11000:poles=2`) to strip
   rumble/plosives and ultrasonic laptop-mic hiss.
2. Dual-band frame-level VAD (`10 ms` frames, broadband + `> 2.5 kHz` biquad HPF):
   - Preserves quiet unvoiced fricative/plosive onsets (`/s/`, `/ʃ/`, `/f/`, `/h/`)
     and natural breathy tails while rejecting isolated 1-frame mic clicks.
   - Rejects silent clips, clipped/empty inputs, or clips outside `[150 ms, 6000 ms]`.
   - Computes trim boundaries preserving `100 ms` pre-roll + `180 ms` release tail.
3. Broadcast Speech-Gated K-Weighted Mastering (`-16.0 LUFS`, `-1.5 dBTP`):
   - Stage 3a: ITU-R BS.1770-4 active-speech K-LUFS pre-gain to `-18.0 LUFS`,
     gentle vocal clarity EQ (`-2.0 dB @ 280 Hz`, `+2.5 dB @ 3.2 kHz`), and
     transparent speech leveling compression (`-22 dB`, `2.5:1`, 10/80 ms).
   - Stage 3b: Exact active-speech K-LUFS makeup to `-16.0 LUFS`, lookahead
     true-peak limiter (`-1.5 dB`), gentle `5 ms` / `10 ms` edge de-click fades,
     and standalone Ogg Opus encoding (`20k` VBR, `voip`, 48 kHz mono).
"""

from __future__ import annotations

import array
import math
import subprocess
import tempfile
import unicodedata
import wave
from pathlib import Path

from ops.pronunciation_ingest.audio_vad import (
    CLICK_MAX_GAP_FRAMES,
    HF_HIGHPASS_HZ,
    AudioAnalysis,
    compute_acoustic_studio_score,
    compute_dual_band_frame_dbs as _compute_dual_band_frame_dbs,
    estimate_f0_hz as _estimate_f0_hz,
    estimate_noise_floor_db as _estimate_noise_floor_db,
    filter_isolated_clicks as _filter_isolated_clicks,
    measure_active_speech_k_lufs,
)
from ops.pronunciation_ingest.dsp_cache import (
    DEFAULT_FADE_IN_MS,
    DEFAULT_FADE_OUT_MS,
    DEFAULT_PRE_ROLL_MS,
    DEFAULT_RELEASE_TAIL_MS,
    DSP_BROADBAND_VAD_FLOOR_DBFS,
    DSP_COMP_RATIO,
    DSP_COMP_THRESHOLD_DB,
    DSP_EQ_LOW_CUT_DB,
    DSP_EQ_LOW_CUT_HZ,
    DSP_EQ_PRESENCE_DB,
    DSP_EQ_PRESENCE_HZ,
    DSP_HF_MIN_DYNAMIC_RANGE_DB,
    DSP_HF_VAD_FLOOR_DBFS,
    DSP_HPF_HZ,
    DSP_LPF_HZ,
    DSP_PRE_GAIN_TARGET_LUFS,
    DSP_TARGET_LUFS,
    DSP_TARGET_TRUE_PEAK,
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
TARGET_LUFS = DSP_TARGET_LUFS
TARGET_TRUE_PEAK = DSP_TARGET_TRUE_PEAK
PRE_GAIN_TARGET_LUFS = DSP_PRE_GAIN_TARGET_LUFS
PRE_GAIN_MIN_DB = -24.0
PRE_GAIN_MAX_DB = 30.0
MAKEUP_MIN_DB = -18.0
MAKEUP_MAX_DB = 18.0
COMP_THRESHOLD_LINEAR = 10.0 ** (DSP_COMP_THRESHOLD_DB / 20.0)
LIMITER_CEILING_LINEAR = 10.0 ** (TARGET_TRUE_PEAK / 20.0)
PRE_ROLL_MS = DEFAULT_PRE_ROLL_MS
RELEASE_TAIL_MS = DEFAULT_RELEASE_TAIL_MS
FADE_IN_MS = DEFAULT_FADE_IN_MS
FADE_OUT_MS = DEFAULT_FADE_OUT_MS
MIN_DURATION_MS = 150
MAX_DURATION_MS = 6000
GENERAL_MIN_ACTIVE_SPEECH_MS = 60
MAX_OPUS_BYTES = 65536
MIN_SPEECH_RMS_DBFS = -45.0
MIN_SNR_DB = 6.0
BROADBAND_VAD_FLOOR_DBFS = DSP_BROADBAND_VAD_FLOOR_DBFS
HF_VAD_FLOOR_DBFS = DSP_HF_VAD_FLOOR_DBFS
HF_MIN_DYNAMIC_RANGE_DB = DSP_HF_MIN_DYNAMIC_RANGE_DB


def min_plausible_active_speech_ms(term_text: str | None) -> int:
    """Minimum plausible active VAD duration (ms) before silence padding.

    Matches client `isClipSpeechDurationPlausible` exactly:
    - `n >= 4` base letters: `min(220, n * 35)` ms
    - `n in 1..3` base letters: `60` ms
    - `term_text is None` or `n == 0`: `GENERAL_MIN_ACTIVE_SPEECH_MS` (`60` ms)
    """
    if term_text is None:
        return GENERAL_MIN_ACTIVE_SPEECH_MS
    letter_count = 0
    for ch in term_text:
        if ch == "\u0640":  # Arabic tatweel (Unicode Lm)
            continue
        if unicodedata.category(ch)[0] == "L":
            letter_count += 1
    if letter_count >= 4:
        return min(220, letter_count * 35)
    if letter_count >= 1:
        return 60
    return GENERAL_MIN_ACTIVE_SPEECH_MS


def _require_plausible_active_speech(
    active_speech_ms: int, term_text: str | None
) -> None:
    min_active_ms = min_plausible_active_speech_ms(term_text)
    if active_speech_ms < min_active_ms:
        raise AudioQualityError(
            f"Active speech too short ({active_speech_ms} ms < {min_active_ms} ms)"
        )


class AudioQualityError(ValueError):
    """Raised when an audio clip fails duration, silence, SNR, or encoding invariants."""


def _run_ffmpeg(
    args: list[str], *, timeout_sec: float = 30.0
) -> subprocess.CompletedProcess[str]:
    cmd = ["ffmpeg", "-hide_banner", "-nostdin", "-y", *args]
    proc = subprocess.run(
        cmd,
        capture_output=True,
        text=True,
        encoding="utf-8",
        errors="replace",
        timeout=timeout_sec,
        check=False,
    )
    if proc.returncode != 0:
        stderr_tail = (proc.stderr or "").strip()[-400:]
        raise AudioQualityError(f"ffmpeg exited with {proc.returncode}: {stderr_tail}")
    return proc


def analyze_wav_48k(
    wav_path: Path,
    *,
    raw_wav_path: Path | None = None,
    min_duration_ms: int = MIN_DURATION_MS,
    max_duration_ms: int = MAX_DURATION_MS,
    min_rms_dbfs: float = MIN_SPEECH_RMS_DBFS,
    min_snr_db: float = MIN_SNR_DB,
    term_text: str | None = None,
) -> AudioAnalysis:
    """Measure dual-band VAD onset/offset, RMS, SNR, and F0 on a 48 kHz mono WAV."""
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
    frame_dbs, hf_frame_dbs = _compute_dual_band_frame_dbs(
        samples, sample_rate, frame_samples, hf_highpass_hz=HF_HIGHPASS_HZ
    )
    if not frame_dbs:
        raise AudioQualityError("No analysis frames extracted")

    sorted_dbs = sorted(frame_dbs)
    peak_db = sorted_dbs[-1]
    if peak_db < min_rms_dbfs:
        raise AudioQualityError(f"Audio is silent (peak={peak_db:.1f} dBFS)")

    # Use 2nd-highest frame for adaptive reference peaks so a lone 10 ms click cannot
    # elevate thresholds and mask genuine quiet fricative onsets.
    ref_bb_peak = sorted_dbs[-2] if len(sorted_dbs) >= 5 else peak_db
    noise_floor_db = _estimate_noise_floor_db(frame_dbs)
    bb_thresh = min(
        peak_db - 3.0,
        max(BROADBAND_VAD_FLOOR_DBFS, noise_floor_db + 6.0, ref_bb_peak - 36.0),
    )

    sorted_hf = sorted(hf_frame_dbs)
    hf_peak_db = sorted_hf[-2] if len(sorted_hf) >= 5 else sorted_hf[-1]
    hf_noise_floor_db = _estimate_noise_floor_db(hf_frame_dbs)
    hf_enabled = (hf_peak_db - hf_noise_floor_db) >= HF_MIN_DYNAMIC_RANGE_DB
    hf_thresh = (
        max(HF_VAD_FLOOR_DBFS, hf_noise_floor_db + 9.0, hf_peak_db - 26.0)
        if hf_enabled
        else float("inf")
    )

    raw_active = [
        idx
        for idx, (bb_db, hf_db) in enumerate(zip(frame_dbs, hf_frame_dbs))
        if bb_db >= bb_thresh or hf_db >= hf_thresh
    ]
    active_indices = _filter_isolated_clicks(
        raw_active, max_gap_frames=CLICK_MAX_GAP_FRAMES
    )
    if not active_indices:
        raise AudioQualityError(
            f"No active speech frames above threshold ({bb_thresh:.1f} dBFS)"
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

    _require_plausible_active_speech(raw_speech_end_ms - raw_speech_start_ms, term_text)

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

    # Estimate median F0 over evenly spaced voiced-level frames (max 12 for speed).
    voiced_indices = [
        i for i in active_indices if frame_dbs[i] >= ref_bb_peak - 24.0
    ] or active_indices
    pitch_window = max(1, int(sample_rate * 0.040))  # 40 ms window
    step = max(1, len(voiced_indices) // 12)
    f0_estimates: list[float] = []
    for frame_idx in voiced_indices[::step]:
        start_samp = frame_idx * frame_samples
        if start_samp + pitch_window <= len(samples):
            f0 = _estimate_f0_hz(samples, sample_rate, start_samp, pitch_window)
            if f0 is not None:
                f0_estimates.append(f0)

    f0_median = 0.0
    if f0_estimates:
        f0_estimates.sort()
        f0_median = f0_estimates[len(f0_estimates) // 2]

    prelim = AudioAnalysis(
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
    score_samples = samples
    score_sr = sample_rate
    if raw_wav_path is not None and raw_wav_path.is_file():
        with wave.open(str(raw_wav_path), "rb") as rwf:
            if (
                rwf.getnchannels() == 1
                and rwf.getsampwidth() == 2
                and rwf.getnframes() > 0
            ):
                score_sr = rwf.getframerate()
                raw_arr = array.array("h")
                raw_arr.frombytes(rwf.readframes(rwf.getnframes()))
                score_samples = raw_arr
    studio_score = compute_acoustic_studio_score(
        score_samples,
        score_sr,
        prelim,
        hpf_samples=samples,
        hpf_sample_rate=sample_rate,
    )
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
        acoustic_studio_score=studio_score,
    )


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
    term_text: str | None = None,
) -> ConditionedAudioResult:
    """Run DSP v3 speech-gated K-weighted mastering + 20 kbps Ogg Opus encoding."""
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
            pre_roll_ms=PRE_ROLL_MS,
            release_tail_ms=RELEASE_TAIL_MS,
            fade_in_ms=FADE_IN_MS,
            fade_out_ms=FADE_OUT_MS,
        )
        cached = load_conditioned_cache(cache_dir, cache_key, expected_bitrate=bitrate)
        if cached is not None:
            try:
                validate_ogg_opus_bytes(cached.opus_bytes)
            except AudioQualityError:
                cached = None
        if cached is not None:
            _require_plausible_active_speech(
                cached.speech_end_ms - cached.speech_start_ms, term_text
            )
            return cached

    with tempfile.TemporaryDirectory(prefix="vipi_dsp_") as tmp:
        tmp_dir = Path(tmp)
        raw_wav = tmp_dir / "raw_48k.wav"
        hpf_wav = tmp_dir / "hpf_48k.wav"
        premaster_wav = tmp_dir / "premaster_48k.wav"
        out_opus = tmp_dir / "out.opus"
        pcm_args = ["-ac", "1", "-ar", str(OPUS_SAMPLE_RATE), "-c:a", "pcm_s16le"]

        # Stage 1: Single-pass decode -> raw 48 kHz mono (for pre-LPF fullband air & zero-gate
        # forensics) AND 90 Hz–11 kHz cleaned 48 kHz mono (for dual-band VAD & mastering).
        _run_ffmpeg(
            [
                "-i",
                str(input_path),
                "-map",
                "0:a:0",
                "-map_metadata",
                "-1",
                *pcm_args,
                str(raw_wav),
                "-map",
                "0:a:0",
                "-map_metadata",
                "-1",
                "-af",
                f"highpass=f={DSP_HPF_HZ}:poles=2,lowpass=f={DSP_LPF_HZ}:poles=2",
                *pcm_args,
                str(hpf_wav),
            ]
        )

        # Stage 2: Dual-band VAD trim + quality gate + F0 + pre-LPF studio acoustic score.
        analysis = analyze_wav_48k(
            hpf_wav,
            raw_wav_path=raw_wav,
            min_duration_ms=min_duration_ms,
            max_duration_ms=max_duration_ms,
            min_rms_dbfs=min_rms_dbfs,
            min_snr_db=min_snr_db,
            term_text=term_text,
        )

        # Stage 3a: Speech-gated K-LUFS pre-gain -> vocal clarity EQ -> leveling comp.
        raw_speech_start_ms = analysis.trim_start_ms + analysis.speech_start_ms
        raw_speech_end_ms = analysis.trim_start_ms + analysis.speech_end_ms
        init_k_lufs = measure_active_speech_k_lufs(
            hpf_wav, raw_speech_start_ms, raw_speech_end_ms
        )
        pre_gain_db = max(
            PRE_GAIN_MIN_DB,
            min(PRE_GAIN_MAX_DB, PRE_GAIN_TARGET_LUFS - init_k_lufs),
        )

        start_s = analysis.trim_start_ms / 1000.0
        dur_s = analysis.trimmed_duration_ms / 1000.0
        premaster_filter = (
            f"atrim=start={start_s:.4f}:duration={dur_s:.4f},asetpts=PTS-STARTPTS,"
            f"volume={pre_gain_db:.3f}dB,"
            f"equalizer=f={DSP_EQ_LOW_CUT_HZ}:t=q:w=1.1:g={DSP_EQ_LOW_CUT_DB:.1f},"
            f"equalizer=f={DSP_EQ_PRESENCE_HZ}:t=q:w=1.2:g={DSP_EQ_PRESENCE_DB:.1f},"
            f"acompressor=threshold={COMP_THRESHOLD_LINEAR:.4f}"
            f":ratio={DSP_COMP_RATIO:.1f}:attack=10:release=80:knee=4:makeup=1"
        )
        _run_ffmpeg(
            [
                "-i",
                str(hpf_wav),
                "-map_metadata",
                "-1",
                "-af",
                premaster_filter,
                *pcm_args,
                str(premaster_wav),
            ]
        )

        # Stage 3b: Exact active-speech K-LUFS match + true-peak limiter + edge de-click -> Opus.
        post_k_lufs = measure_active_speech_k_lufs(
            premaster_wav, analysis.speech_start_ms, analysis.speech_end_ms
        )
        makeup_db = max(MAKEUP_MIN_DB, min(MAKEUP_MAX_DB, TARGET_LUFS - post_k_lufs))
        output_lufs = post_k_lufs + makeup_db

        fade_in_s = min(FADE_IN_MS / 1000.0, dur_s * 0.25)
        fade_out_s = min(FADE_OUT_MS / 1000.0, dur_s * 0.25)
        fade_out_start = max(0.0, dur_s - fade_out_s)
        master_filter = (
            f"volume={makeup_db:.3f}dB,"
            f"alimiter=limit={LIMITER_CEILING_LINEAR:.4f}"
            ":attack=2:release=40:level=false:latency=true,"
            f"afade=t=in:st=0:d={fade_in_s:.4f},"
            f"afade=t=out:st={fade_out_start:.4f}:d={fade_out_s:.4f},"
            f"aresample={OPUS_SAMPLE_RATE}"
        )
        _run_ffmpeg(
            [
                "-i",
                str(premaster_wav),
                "-map_metadata",
                "-1",
                "-fflags",
                "+bitexact",
                "-af",
                master_filter,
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

        result = ConditionedAudioResult(
            opus_bytes=opus_bytes,
            duration_ms=analysis.trimmed_duration_ms,
            speech_start_ms=analysis.speech_start_ms,
            speech_end_ms=analysis.speech_end_ms,
            lufs=output_lufs,
            f0_median_hz=analysis.f0_median_hz,
            rms_dbfs=analysis.rms_dbfs,
            snr_db=analysis.snr_db,
            acoustic_studio_score=analysis.acoustic_studio_score,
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
    res = condition_audio_file(
        audio_path,
        bitrate=bitrate,
        cache_dir=cache_dir,
        term_text=candidate.display_text,
    )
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
        quality_score=res.acoustic_studio_score,
    )


def score_raw_audio_file(input_path: Path) -> float | None:
    """Fast pre-LPF acoustic studio quality probe (`0.0..1.0`) for downloaded studio files."""
    if not input_path.is_file() or input_path.stat().st_size <= 0:
        return None
    pcm_args = ["-ac", "1", "-ar", str(OPUS_SAMPLE_RATE), "-c:a", "pcm_s16le"]
    try:
        with tempfile.TemporaryDirectory(prefix="vipi_score_") as tmp:
            tmp_dir = Path(tmp)
            raw_wav, hpf_wav = tmp_dir / "raw.wav", tmp_dir / "hpf.wav"
            _run_ffmpeg(
                [
                    "-i",
                    str(input_path),
                    "-map",
                    "0:a:0",
                    "-map_metadata",
                    "-1",
                    *pcm_args,
                    str(raw_wav),
                    "-map",
                    "0:a:0",
                    "-map_metadata",
                    "-1",
                    "-af",
                    "highpass=f=90:poles=2,lowpass=f=11000:poles=2",
                    *pcm_args,
                    str(hpf_wav),
                ]
            )
            return analyze_wav_48k(hpf_wav, raw_wav_path=raw_wav).acoustic_studio_score
    except (AudioQualityError, OSError, subprocess.SubprocessError):
        return None
