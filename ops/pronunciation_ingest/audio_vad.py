"""Pure-Python waveform acoustics: dual-band VAD, F0, K-LUFS, and studio scoring."""

from __future__ import annotations

import array
import math
import wave
from dataclasses import dataclass
from pathlib import Path

HF_HIGHPASS_HZ = 2500.0
ADC_CLIP_PEAK_THRESHOLD = 32700
ADC_CLIP_MAX_CLEAN_RATIO = 0.0005  # 0.05% of active speech samples
DIGITAL_ZERO_MAX_CLEAN_RATIO = 0.06  # > 6% exact zeros flags WebRTC digital noise gate
SANE_NOISE_FLOOR_DBFS = (
    -68.0
)  # Never reward synthetic -120 dBFS silence over a studio booth
SANE_SNR_CAP_DB = 42.0
CLICK_MAX_GAP_FRAMES = 4  # 40 ms at 10 ms frame step

_FFT_SIZE = 512
_HANN_512: tuple[float, ...] = tuple(
    0.5 * (1.0 - math.cos(2.0 * math.pi * i / (_FFT_SIZE - 1)))
    for i in range(_FFT_SIZE)
)


@dataclass(frozen=True, slots=True)
class AudioAnalysis:
    """Measured acoustic & VAD properties of a pre-filtered 48 kHz mono waveform."""

    total_duration_ms: int
    trim_start_ms: int
    trim_end_ms: int
    speech_start_ms: int  # Relative to trimmed clip start (typically ~100 ms).
    speech_end_ms: int  # Relative to trimmed clip start.
    trimmed_duration_ms: int
    rms_dbfs: float
    noise_floor_dbfs: float
    snr_db: float
    f0_median_hz: float
    acoustic_studio_score: float = 0.85


# ITU-R BS.1770-4 exact 48 kHz K-weighting biquad coefficients:
# Stage 1: +4 dB high-shelf pre-filter (~1681.97 Hz) modeling head acoustics.
_K_S1_B0 = 1.53512485958697
_K_S1_B1 = -2.69169618940638
_K_S1_B2 = 1.19839281085285
_K_S1_A1 = -1.69065929318241
_K_S1_A2 = 0.73248077421585
# Stage 2: RLB 2nd-order high-pass filter (~38.14 Hz); b0=1, b1=-2, b2=1.
_K_S2_A1 = -1.99004745483398
_K_S2_A2 = 0.99007225036621
_K_LUFS_OFFSET_DB = -0.691
_K_ACTIVE_GATE_POWER_RATIO = 0.01  # -20.0 dB below peak active speech frame
_K_SILENCE_LUFS = -70.0


def estimate_f0_hz(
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


def compute_dual_band_frame_dbs(
    samples: array.array,
    sample_rate: int,
    frame_samples: int,
    *,
    hf_highpass_hz: float = HF_HIGHPASS_HZ,
) -> tuple[list[float], list[float]]:
    """Compute 10 ms broadband and >2.5 kHz Butterworth-HPF RMS dBFS per frame.

    Initializing the 2nd-order Butterworth HPF per frame (`x1 = x2 = chunk[0]`)
    eliminates DC step transients and prevents IIR ringing from a lone 10 ms
    mic click from bleeding into the adjacent silence frame.
    """
    fc = min(hf_highpass_hz, sample_rate * 0.4)
    w0 = 2.0 * math.pi * fc / sample_rate
    cos_w0 = math.cos(w0)
    alpha = math.sin(w0) / math.sqrt(2.0)
    a0 = 1.0 + alpha
    b0 = (1.0 + cos_w0) * 0.5 / a0
    b1 = -(1.0 + cos_w0) / a0
    b2 = b0
    a1 = (-2.0 * cos_w0) / a0
    a2 = (1.0 - alpha) / a0

    bb_dbs: list[float] = []
    hf_dbs: list[float] = []
    for offset in range(0, len(samples), frame_samples):
        chunk = samples[offset : offset + frame_samples]
        if not chunk:
            continue
        bb_sq = 0.0
        hf_sq = 0.0
        x1 = x2 = float(chunk[0])
        y1 = y2 = 0.0
        for s in chunk:
            sf = float(s)
            bb_sq += sf * sf
            y = b0 * sf + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2, x1, y2, y1 = x1, sf, y1, y
            hf_sq += y * y
        inv_n = 1.0 / len(chunk)
        bb_dbs.append(20.0 * math.log10(max(math.sqrt(bb_sq * inv_n) / 32768.0, 1e-6)))
        hf_dbs.append(20.0 * math.log10(max(math.sqrt(hf_sq * inv_n) / 32768.0, 1e-6)))
    return bb_dbs, hf_dbs


def estimate_noise_floor_db(frame_dbs: list[float]) -> float:
    """Estimate background floor from the 5th percentile and outer 50 ms pockets."""
    sorted_dbs = sorted(frame_dbs)
    p5_idx = min(len(sorted_dbs) - 1, max(0, int((len(sorted_dbs) - 1) * 0.05)))
    floor_db = sorted_dbs[p5_idx]
    if len(frame_dbs) > 30:  # > 300 ms: also inspect outer 50 ms pockets (5 frames).
        lead_med = sorted(frame_dbs[:5])[2]
        tail_med = sorted(frame_dbs[-5:])[2]
        floor_db = min(floor_db, lead_med, tail_med)
    return floor_db


def filter_isolated_clicks(
    active_indices: list[int], *, max_gap_frames: int = CLICK_MAX_GAP_FRAMES
) -> list[int]:
    """Drop lone 1-frame pops >40 ms away from any neighboring active speech frame."""
    return [
        idx
        for pos, idx in enumerate(active_indices)
        if (pos > 0 and idx - active_indices[pos - 1] <= max_gap_frames)
        or (
            pos + 1 < len(active_indices)
            and active_indices[pos + 1] - idx <= max_gap_frames
        )
    ]


def measure_active_speech_k_lufs(
    wav_path: Path, speech_start_ms: int, speech_end_ms: int
) -> float:
    """Measure ITU-R BS.1770-4 K-weighted active speech loudness (LUFS) at 48 kHz.

    Integrates K-weighted 10 ms frame power strictly inside `[speech_start_ms,
    speech_end_ms]` for frames within 20 dB of the peak speech frame, so outer
    pre-roll/tail silence and internal voiceless stop closures never pull down
    short-word loudness measurements.
    """
    with wave.open(str(wav_path), "rb") as wf:
        channels = wf.getnchannels()
        sampwidth = wf.getsampwidth()
        sample_rate = wf.getframerate()
        n_frames = wf.getnframes()
        raw = wf.readframes(n_frames)

    if channels != 1 or sampwidth != 2 or sample_rate != 48000:
        raise ValueError(
            f"Expected 48 kHz mono PCM16 WAV for K-LUFS, got ch={channels} width={sampwidth} sr={sample_rate}"
        )
    if n_frames == 0:
        return _K_SILENCE_LUFS

    samples = array.array("h")
    samples.frombytes(raw)
    total_n = len(samples)
    start_samp = max(
        0, min(total_n, int(round(speech_start_ms * sample_rate / 1000.0)))
    )
    end_samp = max(
        start_samp, min(total_n, int(round(speech_end_ms * sample_rate / 1000.0)))
    )
    if end_samp <= start_samp:
        start_samp, end_samp = 0, total_n

    # Warm up cascaded biquads over 10 ms preceding `start_samp` for steady-state entry.
    frame_samples = sample_rate // 100  # 480 samples = 10 ms
    warmup_start = max(0, start_samp - frame_samples)
    x1 = x2 = y1 = y2 = 0.0
    z1 = z2 = w1 = w2 = 0.0
    inv_scale = 1.0 / 32768.0
    k_weighted: list[float] = []

    for idx in range(warmup_start, end_samp):
        x = samples[idx] * inv_scale
        y = _K_S1_B0 * x + _K_S1_B1 * x1 + _K_S1_B2 * x2 - _K_S1_A1 * y1 - _K_S1_A2 * y2
        x2, x1, y2, y1 = x1, x, y1, y
        w = y - 2.0 * z1 + z2 - _K_S2_A1 * w1 - _K_S2_A2 * w2
        z2, z1, w2, w1 = z1, y, w1, w
        if idx >= start_samp:
            k_weighted.append(w)

    frame_powers: list[float] = []
    min_partial = frame_samples // 4
    for offset in range(0, len(k_weighted), frame_samples):
        chunk = k_weighted[offset : offset + frame_samples]
        if not chunk or (frame_powers and len(chunk) < min_partial):
            continue
        frame_powers.append(sum(v * v for v in chunk) / len(chunk))

    if not frame_powers:
        return _K_SILENCE_LUFS
    peak_power = max(frame_powers)
    if peak_power <= 1e-12:
        return _K_SILENCE_LUFS

    gate_power = peak_power * _K_ACTIVE_GATE_POWER_RATIO
    gated_powers = [p for p in frame_powers if p >= gate_power]
    mean_power = sum(gated_powers) / len(gated_powers)
    return _K_LUFS_OFFSET_DB + 10.0 * math.log10(max(mean_power, 1e-12))


def _slice_rms_dbfs(samples: array.array, start: int, end: int) -> float:
    n = end - start
    if n <= 0:
        return -120.0
    sq = 0.0
    for idx in range(start, end):
        sf = float(samples[idx])
        sq += sf * sf
    return 20.0 * math.log10(max(math.sqrt(sq / n) / 32768.0, 1e-6))


def _fft_radix2(buf: list[complex]) -> list[complex]:
    """In-place radix-2 Cooley-Tukey FFT (`len(buf)` must be a power of 2)."""
    n = len(buf)
    j = 0
    for i in range(1, n):
        bit = n >> 1
        while j & bit:
            j ^= bit
            bit >>= 1
        j ^= bit
        if i < j:
            buf[i], buf[j] = buf[j], buf[i]
    length = 2
    while length <= n:
        ang = -2.0 * math.pi / length
        wlen = complex(math.cos(ang), math.sin(ang))
        half = length // 2
        for i in range(0, n, length):
            w = 1.0 + 0.0j
            for k in range(half):
                u = buf[i + k]
                v = buf[i + k + half] * w
                buf[i + k] = u + v
                buf[i + k + half] = u - v
                w *= wlen
        length <<= 1
    return buf


def _measure_spectral_bands_fft(
    samples: array.array, sample_rate: int, start_samp: int, end_samp: int
) -> tuple[float, float, float, float]:
    """Measure active-speech FFT power in broadband, 2.5–8 kHz, 4–8 kHz, and 8–12 kHz."""
    span = end_samp - start_samp
    if span < _FFT_SIZE:
        pad = [0.0] * _FFT_SIZE
        for i in range(span):
            pad[i] = samples[start_samp + i] / 32768.0
        offsets = [-1]
    else:
        pad = []
        max_frames = 14
        step = max(_FFT_SIZE // 2, (span - _FFT_SIZE) // max(1, max_frames - 1))
        offsets = list(range(start_samp, end_samp - _FFT_SIZE + 1, step))[:max_frames]

    bin_hz = sample_rate / float(_FFT_SIZE)
    half = _FFT_SIZE // 2
    b_lo = max(1, int(math.ceil(90.0 / bin_hz)))
    b_2k5 = max(1, int(round(2500.0 / bin_hz)))
    b_4k = max(1, int(round(4000.0 / bin_hz)))
    b_8k = min(half, int(round(8000.0 / bin_hz)))
    b_12k = min(half, int(round(12000.0 / bin_hz)))

    bb_pow = mid_hi_pow = hi_pow = air_pow = 0.0
    inv_scale = 1.0 / 32768.0
    for off in offsets:
        if off < 0:
            buf = [complex(pad[i] * _HANN_512[i], 0.0) for i in range(_FFT_SIZE)]
        else:
            buf = [
                complex(samples[off + i] * inv_scale * _HANN_512[i], 0.0)
                for i in range(_FFT_SIZE)
            ]
        spec = _fft_radix2(buf)
        mags2 = [z.real * z.real + z.imag * z.imag for z in spec[: half + 1]]
        bb_pow += sum(mags2[b_lo : b_12k + 1])
        if b_2k5 < b_8k:
            mid_hi_pow += sum(mags2[b_2k5 : b_8k + 1])
        if b_4k < b_8k:
            hi_pow += sum(mags2[b_4k : b_8k + 1])
        if b_8k < b_12k:
            air_pow += sum(mags2[b_8k + 1 : b_12k + 1])
    return bb_pow, mid_hi_pow, hi_pow, air_pow


def compute_acoustic_studio_score(
    samples: array.array,
    sample_rate: int,
    analysis: AudioAnalysis,
    *,
    hpf_samples: array.array | None = None,
    hpf_sample_rate: int | None = None,
) -> float:
    """Deterministic `[0.0, 1.0]` studio waveform score.

    Uses `samples` (raw pre-LPF 48 kHz PCM) for 8–12 kHz fullband air FFT, ADC clipping,
    and digital-zero gate forensics, while measuring `tail_drop_db` / `lead_drop_db` on
    `hpf_samples` (same 90 Hz high-pass domain as `analysis.rms_dbfs`) when provided.

    Combines five acoustic detectors:
    1. True Fullband Air Ratio (`8–12 kHz` vs `4–8 kHz` active speech FFT): full credit at
       `>= -16 dB`, linear penalty to `0.0` at `-32 dB` (flags WebRTC / 16 kHz brickwall mics).
    2. Full-bandwidth vocal clarity (`2.5–8 kHz` vs broadband active speech FFT).
    3. Sane SNR (`15 -> 42 dB` cap, noise floor clamped at `-68 dBFS` so synthetic `-120 dBFS`
       digital zeros never outscore a quiet studio booth).
    4. Dry close-mic release tail cleanliness (post-core voiced energy decay on 90 Hz HPF PCM).
    5. Heavy multiplicative penalties for ADC clipping (`> 0.05%` hits `>= 32700`) and WebRTC
       digital-zero noise-gate pumping (`> 6%` exact zero samples).
    """
    total_n = len(samples)
    if total_n == 0 or sample_rate <= 0:
        return 0.0

    # 1. Sane SNR score (clamped studio booth floor, capped at 42 dB).
    eff_floor = max(SANE_NOISE_FLOOR_DBFS, float(analysis.noise_floor_dbfs))
    eff_snr = min(
        SANE_SNR_CAP_DB,
        max(0.0, min(float(analysis.snr_db), float(analysis.rms_dbfs) - eff_floor)),
    )
    if eff_snr <= 15.0:
        snr_score = 0.25 * max(0.0, (eff_snr - 6.0) / 9.0)
    else:
        snr_score = 0.25 + 0.75 * ((eff_snr - 15.0) / (SANE_SNR_CAP_DB - 15.0))

    # Locate active speech span inside the full raw waveform.
    raw_start_ms = analysis.trim_start_ms + analysis.speech_start_ms
    raw_end_ms = analysis.trim_start_ms + analysis.speech_end_ms
    start_samp = max(0, min(total_n, int(round(raw_start_ms * sample_rate / 1000.0))))
    end_samp = max(
        start_samp, min(total_n, int(round(raw_end_ms * sample_rate / 1000.0)))
    )
    if end_samp - start_samp < max(16, sample_rate // 100):
        start_samp, end_samp = 0, total_n

    # 2. Exact forensic FFT bands: True Fullband Air (8–12 kHz vs 4–8 kHz) + 2.5–8 kHz clarity.
    bb_pow, mid_hi_pow, hi_pow, air_pow = _measure_spectral_bands_fft(
        samples, sample_rate, start_samp, end_samp
    )
    if bb_pow <= 1e-18:
        clarity_score = 0.0
        air_score = 0.0
    else:
        hf_ratio_db = 10.0 * math.log10(max(mid_hi_pow, 1e-18) / bb_pow)
        if hf_ratio_db >= -18.0:
            clarity_score = 1.0
        elif hf_ratio_db <= -36.0:
            clarity_score = 0.05
        else:
            clarity_score = 0.05 + 0.95 * ((hf_ratio_db + 36.0) / 18.0)

        if sample_rate < 24000 or hi_pow <= 1e-18:
            air_score = 0.0
        else:
            air_ratio_db = 10.0 * math.log10(max(air_pow, 1e-18) / hi_pow)
            if air_ratio_db >= -16.0:
                air_score = 1.0
            elif air_ratio_db <= -32.0:
                air_score = 0.0
            else:
                air_score = (air_ratio_db + 32.0) / 16.0

    # 3. Dry close-mic cleanliness (post-core voiced energy drop in the 90 Hz HPF domain,
    #    matching `analysis.rms_dbfs` so harmless 50/60 Hz AC rumble never distorts tail_drop_db).
    tail_samples = hpf_samples if hpf_samples is not None else samples
    tail_sr = (
        hpf_sample_rate
        if (hpf_samples is not None and hpf_sample_rate and hpf_sample_rate > 0)
        else sample_rate
    )
    tail_total_n = len(tail_samples)
    tail_start_samp = max(
        0, min(tail_total_n, int(round(raw_start_ms * tail_sr / 1000.0)))
    )
    tail_end_samp = max(
        tail_start_samp, min(tail_total_n, int(round(raw_end_ms * tail_sr / 1000.0)))
    )
    if tail_end_samp - tail_start_samp < max(16, tail_sr // 100):
        tail_start_samp, tail_end_samp = 0, tail_total_n

    frame_step = max(1, tail_sr // 100)  # 10 ms
    speech_frame_dbs: list[tuple[int, float]] = []
    for off in range(tail_start_samp, tail_end_samp, frame_step):
        stop = min(tail_end_samp, off + frame_step)
        if stop - off >= frame_step // 4:
            speech_frame_dbs.append((stop, _slice_rms_dbfs(tail_samples, off, stop)))
    core_end_samp = tail_end_samp
    if speech_frame_dbs:
        peak_sp_db = max(db for _, db in speech_frame_dbs)
        core_stops = [stop for stop, db in speech_frame_dbs if db >= peak_sp_db - 15.0]
        if core_stops:
            core_end_samp = core_stops[-1]

    min_pocket = max(16, int(round(0.040 * tail_sr)))
    gap_60ms = int(round(0.060 * tail_sr))
    win_220ms = int(round(0.220 * tail_sr))
    tail_a = min(tail_total_n, core_end_samp + gap_60ms)
    tail_b = min(tail_total_n, core_end_samp + win_220ms)
    if tail_b - tail_a >= min_pocket:
        tail_drop_db = float(analysis.rms_dbfs) - _slice_rms_dbfs(
            tail_samples, tail_a, tail_b
        )
        dry_score = max(0.0, min(1.0, (tail_drop_db - 12.0) / 20.0))
    else:
        lead_a = max(0, tail_start_samp - win_220ms)
        lead_b = max(0, tail_start_samp - gap_60ms)
        if lead_b - lead_a >= min_pocket:
            lead_drop_db = float(analysis.rms_dbfs) - _slice_rms_dbfs(
                tail_samples, lead_a, lead_b
            )
            dry_score = max(0.0, min(1.0, (lead_drop_db - 12.0) / 20.0))
        else:
            dry_score = 0.75

    # 4. Zero ADC clipping + WebRTC digital-zero noise-gate penalties.
    clipped_count = 0
    for idx in range(start_samp, end_samp):
        raw_s = samples[idx]
        if raw_s >= ADC_CLIP_PEAK_THRESHOLD or raw_s <= -ADC_CLIP_PEAK_THRESHOLD:
            clipped_count += 1
    clip_ratio = clipped_count / max(1, end_samp - start_samp)
    if clip_ratio <= ADC_CLIP_MAX_CLEAN_RATIO:
        clip_mult = 1.0
    else:
        excess = clip_ratio - ADC_CLIP_MAX_CLEAN_RATIO
        clip_mult = max(0.15, 1.0 - min(0.85, 0.40 + 45.0 * excess))

    zero_count = sum(1 for s in samples if s == 0)
    zero_ratio = zero_count / total_n
    if zero_ratio <= DIGITAL_ZERO_MAX_CLEAN_RATIO:
        gate_mult = 1.0
    else:
        z_excess = zero_ratio - DIGITAL_ZERO_MAX_CLEAN_RATIO
        gate_mult = max(0.35, 1.0 - min(0.65, 0.20 + 2.5 * z_excess))

    combined = (
        0.30 * air_score + 0.25 * clarity_score + 0.25 * snr_score + 0.20 * dry_score
    ) * (clip_mult * gate_mult)
    return round(max(0.0, min(1.0, combined)), 4)
