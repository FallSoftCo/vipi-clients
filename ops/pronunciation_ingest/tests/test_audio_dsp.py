"""Real ffmpeg DSP v3 & 20 kbps Ogg Opus mastering tests (zero mocked subprocesses!)."""

from __future__ import annotations

import array
import hashlib
import json
import math
import subprocess
import wave
from pathlib import Path

import pytest

from ops.pronunciation_ingest.audio_dsp import (
    FADE_IN_MS,
    FADE_OUT_MS,
    PRE_ROLL_MS,
    RELEASE_TAIL_MS,
    AudioQualityError,
    analyze_wav_48k,
    condition_audio_file,
    condition_candidate,
    measure_active_speech_k_lufs,
    min_plausible_active_speech_ms,
    score_raw_audio_file,
    validate_ogg_opus_bytes,
)
from ops.pronunciation_ingest.models import AudioCandidate
from ops.pronunciation_ingest.dsp_cache import (
    CONDITION_CACHE_VERSION,
    compute_audio_cache_key,
    load_conditioned_cache,
)
from ops.pronunciation_ingest.tests.conftest import write_speech_like_wav


def _ffprobe_json(path: Path) -> dict[str, object]:
    proc = subprocess.run(
        [
            "ffprobe",
            "-v",
            "error",
            "-show_format",
            "-show_streams",
            "-of",
            "json",
            str(path),
        ],
        capture_output=True,
        text=True,
        check=True,
    )
    return json.loads(proc.stdout)


def test_real_ffmpeg_dsp_trim_loudnorm_opus_and_metadata_strip(tmp_path: Path) -> None:
    raw_wav = write_speech_like_wav(
        tmp_path / "raw_male.wav",
        f0_hz=125.0,
        speech_ms=720,
        lead_silence_ms=400,
        tail_silence_ms=450,
        amplitude=0.12,
        noise_amp=0.0008,
        rumble_40hz_amp=0.05,  # Should be attenuated by 80 Hz HPF!
    )
    # Re-mux with injected metadata tags to prove `-map_metadata -1` strips them!
    tagged_ogg = tmp_path / "tagged_input.ogg"
    subprocess.run(
        [
            "ffmpeg",
            "-hide_banner",
            "-nostdin",
            "-y",
            "-i",
            str(raw_wav),
            "-metadata",
            "artist=SECRET_DEVICE_ID",
            "-metadata",
            "comment=PII_LEAK_TEST",
            "-c:a",
            "libvorbis",
            str(tagged_ogg),
        ],
        check=True,
        capture_output=True,
    )

    result = condition_audio_file(tagged_ogg)
    validate_ogg_opus_bytes(result.opus_bytes)

    # Confirm compact 20 kbps VBR Opus footprint (~1.5 - 6.5 KB for ~1.00 s clip).
    assert 800 <= len(result.opus_bytes) <= 6500
    # Confirm leading/trailing 850 ms of dead silence was trimmed keeping 100 ms pre-roll + 180 ms tail.
    assert 850 <= result.duration_ms <= 1150
    assert 80 <= result.speech_start_ms <= 120
    assert result.speech_end_ms <= result.duration_ms
    # Confirm speech-gated K-weighted loudness normalized to -16.0 LUFS.
    assert -16.8 <= result.lufs <= -15.2
    # Confirm male F0 (~125 Hz) accurately detected.
    assert 105.0 <= result.f0_median_hz <= 145.0
    # Confirm injected metadata stripped from final Ogg Opus bytes!
    assert b"SECRET_DEVICE_ID" not in result.opus_bytes
    assert b"PII_LEAK_TEST" not in result.opus_bytes

    # Independent ffprobe verification of standalone Ogg Opus stream.
    out_path = tmp_path / "verified.opus"
    out_path.write_bytes(result.opus_bytes)
    probe = _ffprobe_json(out_path)
    streams = probe["streams"]
    assert isinstance(streams, list) and len(streams) == 1
    assert streams[0]["codec_name"] == "opus"
    assert int(streams[0]["channels"]) == 1
    assert str(streams[0]["sample_rate"]) == "48000"


def test_f0_distinguishes_female_vs_male_voice(tmp_path: Path) -> None:
    female_wav = write_speech_like_wav(
        tmp_path / "female.wav", f0_hz=220.0, speech_ms=650
    )
    res = condition_audio_file(female_wav)
    assert 195.0 <= res.f0_median_hz <= 245.0


def test_quality_gate_rejects_silence_too_short_too_long_and_low_snr(
    tmp_path: Path,
) -> None:
    silent = write_speech_like_wav(
        tmp_path / "silent.wav", amplitude=0.0, noise_amp=0.0, speech_ms=500
    )
    with pytest.raises(AudioQualityError, match="silent"):
        condition_audio_file(silent)

    too_short = write_speech_like_wav(
        tmp_path / "short.wav", speech_ms=60, lead_silence_ms=20, tail_silence_ms=20
    )
    with pytest.raises(AudioQualityError, match="too short"):
        condition_audio_file(too_short)

    too_long = write_speech_like_wav(
        tmp_path / "long.wav", speech_ms=6500, lead_silence_ms=100, tail_silence_ms=100
    )
    with pytest.raises(AudioQualityError, match="exceeds cap"):
        condition_audio_file(too_long)

    noisy = write_speech_like_wav(
        tmp_path / "noisy.wav",
        speech_ms=600,
        lead_silence_ms=300,
        tail_silence_ms=300,
        amplitude=0.08,
        noise_amp=0.12,  # Speech buried in loud broadband noise!
    )
    with pytest.raises(AudioQualityError, match="SNR"):
        condition_audio_file(noisy)


def _write_fricative_vowel_wav(
    path: Path,
    *,
    lead_silence_ms: int = 300,
    onset_fric_ms: int = 120,
    closure_gap_ms: int = 0,
    vowel_ms: int = 250,
    tail_fric_ms: int = 100,
    tail_silence_ms: int = 300,
    silence_dbfs: float = -70.0,
    fric_dbfs: float = -34.0,
    vowel_dbfs: float = -6.0,
    click_at_ms: int | None = None,
    click_duration_ms: int = 10,
    click_dbfs: float = -12.0,
    sample_rate: int = 48000,
) -> Path:
    """Synthesize calibrated 48 kHz mono PCM16 WAV with soft HF fricatives & loud vowel."""
    n_lead = int(sample_rate * lead_silence_ms / 1000)
    n_onset = int(sample_rate * onset_fric_ms / 1000)
    n_gap = int(sample_rate * closure_gap_ms / 1000)
    n_vowel = int(sample_rate * vowel_ms / 1000)
    n_tail_f = int(sample_rate * tail_fric_ms / 1000)
    n_tail_s = int(sample_rate * tail_silence_ms / 1000)
    total_n = n_lead + n_onset + n_gap + n_vowel + n_tail_f + n_tail_s

    # Uniform noise RMS = amp / sqrt(3).
    sil_amp = (10.0 ** (silence_dbfs / 20.0)) * math.sqrt(3.0)
    fric_rms = 10.0 ** (fric_dbfs / 20.0)
    vowel_amp = (10.0 ** (vowel_dbfs / 20.0)) * math.sqrt(2.0)
    click_amp = (10.0 ** (click_dbfs / 20.0)) * math.sqrt(2.0)

    c0 = int(sample_rate * click_at_ms / 1000) if click_at_ms is not None else -1
    c1 = c0 + int(sample_rate * click_duration_ms / 1000) if c0 >= 0 else -1

    # 8 dense inharmonic frequencies spanning 4.1..7.9 kHz + modulated LCG noise for bright /ʃ/.
    fric_freqs = (4120.0, 4630.0, 5170.0, 5710.0, 6290.0, 6830.0, 7310.0, 7870.0)
    fric_norm = math.sqrt(len(fric_freqs) / 2.0)

    onset_end = n_lead + n_onset
    gap_end = onset_end + n_gap
    vowel_end = gap_end + n_vowel
    tail_f_end = vowel_end + n_tail_f

    seed = 987654321
    samples = array.array("h")
    for i in range(total_n):
        seed = (1103515245 * seed + 12345) & 0x7FFFFFFF
        val = ((seed / 0x7FFFFFFF) * 2.0 - 1.0) * sil_amp
        t = i / float(sample_rate)

        if c0 <= i < c1:
            win = math.sin(math.pi * (i - c0) / max(1, c1 - c0))
            val += click_amp * win * math.sin(2.0 * math.pi * 5500.0 * t)

        if n_lead <= i < onset_end or vowel_end <= i < tail_f_end:
            hf = sum(math.sin(2.0 * math.pi * f * t) for f in fric_freqs) / fric_norm
            val += fric_rms * hf
        elif gap_end <= i < vowel_end:
            val += vowel_amp * math.sin(2.0 * math.pi * 200.0 * t)

        samples.append(int(max(-0.98, min(0.98, val)) * 32767.0))

    path.parent.mkdir(parents=True, exist_ok=True)
    with wave.open(str(path), "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(sample_rate)
        wf.writeframes(samples.tobytes())
    return path


def test_dual_band_vad_preserves_soft_fricative_onset_and_trailing_consonant(
    tmp_path: Path,
) -> None:
    # 300ms silence (-70dBFS) + 120ms /ʃ/ (-34dBFS, 4-8kHz) + 250ms 200Hz vowel (-6dBFS)
    # + 100ms trailing consonant (-34dBFS) + 300ms silence -> active speech spans [300, 770] ms.
    wav = _write_fricative_vowel_wav(tmp_path / "soft_fricative.wav")
    analysis = analyze_wav_48k(wav)

    assert PRE_ROLL_MS == 100
    assert RELEASE_TAIL_MS == 180
    assert FADE_IN_MS == 5
    assert FADE_OUT_MS == 10

    # Entire 120 ms fricative onset (starting at 300 ms) AND entire 100 ms trailing consonant
    # (ending at 770 ms) MUST be preserved with studio pre-roll and release tail!
    assert analysis.trim_start_ms <= 300
    assert analysis.trim_end_ms >= 770
    assert analysis.trim_start_ms == 200  # 300 ms onset - 100 ms pre-roll
    assert analysis.trim_end_ms == 950  # 770 ms offset + 180 ms release tail
    assert analysis.speech_start_ms == 100
    assert (
        analysis.speech_end_ms == 570
    )  # 470 ms active speech (300..770) + 100 ms pre-roll

    # Even with an ultra-quiet -42 dBFS onset (36 dB below -6 dBFS vowel) AND a 70 ms
    # voiceless stop closure gap (like German "sprechen" /ʃ/ + /p/ closure + /ɛ/), the
    # high-frequency >2.5 kHz band preserves the full /ʃ/ onset!
    sprechen_like = _write_fricative_vowel_wav(
        tmp_path / "sprechen_like.wav",
        lead_silence_ms=300,
        onset_fric_ms=80,
        closure_gap_ms=70,
        vowel_ms=250,
        tail_fric_ms=100,
        tail_silence_ms=300,
        fric_dbfs=-42.0,
    )
    sp_analysis = analyze_wav_48k(sprechen_like)
    assert (
        sp_analysis.trim_start_ms <= 220
    )  # Caught /ʃ/ at 300 ms with 100 ms pre-roll!
    assert sp_analysis.trim_end_ms >= 800

    # Full end-to-end ffmpeg conditioning preserves the same duration & boundaries.
    conditioned = condition_audio_file(wav)
    validate_ogg_opus_bytes(conditioned.opus_bytes)
    assert conditioned.duration_ms >= 720
    assert 80 <= conditioned.speech_start_ms <= 110


def test_isolated_10ms_click_rejected_without_dragging_onset(tmp_path: Path) -> None:
    # Speech begins at 500 ms; lone 10 ms bright HF mic pop sits 400 ms earlier at 100..110 ms.
    wav = _write_fricative_vowel_wav(
        tmp_path / "click_before_speech.wav",
        lead_silence_ms=500,
        onset_fric_ms=120,
        vowel_ms=250,
        tail_fric_ms=100,
        tail_silence_ms=300,
        click_at_ms=100,
        click_duration_ms=10,
        click_dbfs=-10.0,
    )
    analysis = analyze_wav_48k(wav)

    # Lone 10 ms click at 100 ms MUST be rejected, while 120 ms /ʃ/ at 500 ms is 100% preserved!
    assert 360 <= analysis.trim_start_ms <= 410
    assert analysis.trim_end_ms >= 970
    assert analysis.speech_start_ms == 100


def test_tightly_sliced_clip_clamps_margins_without_chopping(tmp_path: Path) -> None:
    # Tightly sliced CV_EXTRACTED-style clip (0 ms lead/tail silence) clamps cleanly to [0, total].
    tight = _write_fricative_vowel_wav(
        tmp_path / "tight_cv.wav",
        lead_silence_ms=0,
        onset_fric_ms=90,
        vowel_ms=260,
        tail_fric_ms=80,
        tail_silence_ms=0,
    )
    analysis = analyze_wav_48k(tight)
    assert analysis.trim_start_ms == 0
    assert analysis.trim_end_ms == analysis.total_duration_ms
    assert analysis.trimmed_duration_ms == analysis.total_duration_ms


def _decode_opus_to_48k_wav(opus_bytes: bytes, dest_wav: Path) -> Path:
    opus_path = dest_wav.with_suffix(".opus")
    opus_path.write_bytes(opus_bytes)
    subprocess.run(
        [
            "ffmpeg",
            "-hide_banner",
            "-nostdin",
            "-y",
            "-i",
            str(opus_path),
            "-ac",
            "1",
            "-ar",
            "48000",
            "-c:a",
            "pcm_s16le",
            str(dest_wav),
        ],
        check=True,
        capture_output=True,
    )
    return dest_wav


def _wav_peak_dbfs(wav_path: Path) -> float:
    with wave.open(str(wav_path), "rb") as wf:
        samples = array.array("h")
        samples.frombytes(wf.readframes(wf.getnframes()))
    peak = max((abs(s) for s in samples), default=0) / 32768.0
    return 20.0 * math.log10(max(peak, 1e-6))


def test_itu_bs1770_k_lufs_calibration_and_silence_gating(tmp_path: Path) -> None:
    # Per ITU-R BS.1770-4, a 997 Hz sine with -16.0 dBFS RMS MUST measure -16.00 LUFS!
    sr = 48000
    amp = (10.0 ** (-16.0 / 20.0)) * math.sqrt(2.0)
    tone_samples = array.array(
        "h",
        [
            int(amp * math.sin(2.0 * math.pi * 997.0 * i / sr) * 32767.0)
            for i in range(sr)
        ],
    )
    tone_wav = tmp_path / "cal_997hz.wav"
    with wave.open(str(tone_wav), "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(sr)
        wf.writeframes(tone_samples.tobytes())
    assert measure_active_speech_k_lufs(tone_wav, 0, 1000) == pytest.approx(
        -16.0, abs=0.05
    )

    # Adding 400 ms outer silence and an internal 100 ms stop-closure gap MUST NOT pull
    # active-speech K-LUFS down!
    sil_400 = array.array("h", [0] * int(sr * 0.4))
    gap_100 = array.array("h", [0] * int(sr * 0.1))
    seg_200 = tone_samples[: int(sr * 0.2)]
    gapped = array.array("h", [*sil_400, *seg_200, *gap_100, *seg_200, *sil_400])
    gapped_wav = tmp_path / "cal_gapped.wav"
    with wave.open(str(gapped_wav), "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(sr)
        wf.writeframes(gapped.tobytes())
    assert measure_active_speech_k_lufs(gapped_wav, 400, 900) == pytest.approx(
        -16.0, abs=0.1
    )


def test_broadcast_v3_loudness_consistency_across_short_quiet_and_long_spiky_voices(
    tmp_path: Path,
) -> None:
    sr = 48000
    # (a) Short 300 ms quiet voice (~-36 dBFS active RMS) surrounded by 400 ms silence!
    quiet_short = write_speech_like_wav(
        tmp_path / "short_quiet.wav",
        f0_hz=175.0,
        speech_ms=300,
        lead_silence_ms=400,
        tail_silence_ms=400,
        amplitude=0.036,  # ~-36 dBFS voiced speech
        noise_amp=0.00015,
    )

    # (b) Long 1,200 ms loud spiky multi-syllable voice (~-7 dBFS peaky syllables)!
    lead_n = int(sr * 0.15)
    speech_n = int(sr * 1.20)
    tail_n = int(sr * 0.15)
    spiky_samples = array.array("h")
    seed = 24681357
    for i in range(lead_n + speech_n + tail_n):
        seed = (1103515245 * seed + 12345) & 0x7FFFFFFF
        val = ((seed / 0x7FFFFFFF) * 2.0 - 1.0) * 0.0004
        if lead_n <= i < lead_n + speech_n:
            t = (i - lead_n) / float(sr)
            # 4 spiky syllable bursts + high crest harmonics hitting ~-7 dBFS RMS / near -1 dBFS peaks.
            syl = abs(math.sin(math.pi * 4.0 * t / 1.20)) ** 1.6
            voiced = (
                0.52 * math.sin(2.0 * math.pi * 135.0 * t)
                + 0.30 * math.sin(2.0 * math.pi * 270.0 * t)
                + 0.22 * math.sin(2.0 * math.pi * 675.0 * t)
                + 0.16 * math.sin(2.0 * math.pi * 1890.0 * t)
                + 0.10 * math.sin(2.0 * math.pi * 3510.0 * t)
            )
            val += 0.92 * syl * voiced
        spiky_samples.append(int(max(-0.98, min(0.98, val)) * 32767.0))
    loud_long = tmp_path / "long_loud_spiky.wav"
    with wave.open(str(loud_long), "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(sr)
        wf.writeframes(spiky_samples.tobytes())

    res_short = condition_audio_file(quiet_short)
    res_long = condition_audio_file(loud_long)
    validate_ogg_opus_bytes(res_short.opus_bytes)
    validate_ogg_opus_bytes(res_long.opus_bytes)

    dec_short = _decode_opus_to_48k_wav(
        res_short.opus_bytes, tmp_path / "dec_short.wav"
    )
    dec_long = _decode_opus_to_48k_wav(res_long.opus_bytes, tmp_path / "dec_long.wav")

    k_short = measure_active_speech_k_lufs(
        dec_short, res_short.speech_start_ms, res_short.speech_end_ms
    )
    k_long = measure_active_speech_k_lufs(
        dec_long, res_long.speech_start_ms, res_long.speech_end_ms
    )

    # Both drastically different clips MUST land within -16.0 +/- 0.8 LUFS and <= 1.0 dB apart!
    assert -16.8 <= k_short <= -15.2, (
        f"short quiet clip K-LUFS out of range: {k_short:.2f}"
    )
    assert -16.8 <= k_long <= -15.2, (
        f"long spiky clip K-LUFS out of range: {k_long:.2f}"
    )
    assert abs(k_short - k_long) <= 1.0, (
        f"loudness mismatch between short ({k_short:.2f}) and long ({k_long:.2f})"
    )
    # True-peak ceiling prevents clipping on both decoded Opus outputs!
    assert _wav_peak_dbfs(dec_short) <= -1.0
    assert _wav_peak_dbfs(dec_long) <= -1.0


def test_dsp_cache_v3_invalidates_stale_v1_and_v2_entries(tmp_path: Path) -> None:
    assert CONDITION_CACHE_VERSION == 3
    wav = write_speech_like_wav(tmp_path / "cache_v3.wav", speech_ms=500)

    k_default = compute_audio_cache_key(
        wav,
        bitrate="20k",
        min_duration_ms=150,
        max_duration_ms=6000,
        min_rms_dbfs=-45.0,
        min_snr_db=6.0,
    )
    k_v2_margins = compute_audio_cache_key(
        wav,
        bitrate="20k",
        min_duration_ms=150,
        max_duration_ms=6000,
        min_rms_dbfs=-45.0,
        min_snr_db=6.0,
        pre_roll_ms=80,
        release_tail_ms=120,
    )
    assert k_default != k_v2_margins

    # Stale v1 and v2 `.meta.json` files MUST be rejected by load_conditioned_cache!
    cache_dir = tmp_path / "cache"
    cache_dir.mkdir()
    fake_opus = b"OggS" + b"\x00" * 100
    (cache_dir / f"{k_default}.opus").write_bytes(fake_opus)
    for stale_ver in (1, 2):
        (cache_dir / f"{k_default}.meta.json").write_text(
            json.dumps(
                {
                    "schema_version": stale_ver,
                    "bitrate": "20k",
                    "opus_sha256": hashlib.sha256(fake_opus).hexdigest(),
                    "opus_bytes_len": len(fake_opus),
                    "duration_ms": 500,
                    "speech_start_ms": 80,
                    "speech_end_ms": 400,
                    "lufs": -16.0,
                    "f0_median_hz": 150.0,
                    "rms_dbfs": -20.0,
                    "snr_db": 40.0,
                }
            ),
            encoding="utf-8",
        )
        assert (
            load_conditioned_cache(cache_dir, k_default, expected_bitrate="20k") is None
        )


def test_ffmpeg_handles_non_utf8_metadata_bytes_without_crashing(
    tmp_path: Path,
) -> None:
    """Real audio file containing invalid UTF-8 metadata (0xf0) must decode & score cleanly."""
    clean_wav = write_speech_like_wav(
        tmp_path / "clean.wav", speech_ms=700, amplitude=0.25
    )
    # Build a valid RIFF/WAVE with a LIST/INFO INAM chunk containing raw invalid UTF-8 byte 0xf0.
    raw = bytearray(clean_wav.read_bytes())
    tag_val = b"portugues_\xf0_meta\x00"
    if len(tag_val) % 2:
        tag_val += b"\x00"
    inam = b"INAM" + len(tag_val).to_bytes(4, "little") + tag_val
    list_body = b"INFO" + inam
    list_chunk = b"LIST" + len(list_body).to_bytes(4, "little") + list_body
    raw.extend(list_chunk)
    raw[4:8] = (len(raw) - 8).to_bytes(4, "little")
    latin_wav = tmp_path / "latin_meta.wav"
    latin_wav.write_bytes(bytes(raw))

    # Prove real ffmpeg actually echoes raw non-UTF-8 bytes to stderr on this fixture!
    raw_probe = subprocess.run(
        ["ffmpeg", "-hide_banner", "-nostdin", "-i", str(latin_wav), "-f", "null", "-"],
        capture_output=True,
        check=False,
    )
    assert b"\xf0" in raw_probe.stderr

    score = score_raw_audio_file(latin_wav)
    assert score is not None and 0.0 <= score <= 1.0
    conditioned = condition_audio_file(latin_wav)
    validate_ogg_opus_bytes(conditioned.opus_bytes)


def test_active_speech_duration_floor_rejects_truncated_blips_before_padding(
    tmp_path: Path,
) -> None:
    assert min_plausible_active_speech_ms("الجديدة") == 220
    assert min_plausible_active_speech_ms("الج\u0640ديدة") == 220
    assert min_plausible_active_speech_ms("الأزمة") == 210
    assert min_plausible_active_speech_ms("مَسْئُوْلِيَّة") == 220
    assert min_plausible_active_speech_ms("جديدة") == 175
    assert min_plausible_active_speech_ms("أين") == 60
    assert min_plausible_active_speech_ms("تقع") == 60
    assert min_plausible_active_speech_ms("no") == 60
    assert min_plausible_active_speech_ms(None) == 60

    # 130 ms speech padded with generous silence so total duration >= 310 ms (previously passed!).
    blip_130 = write_speech_like_wav(
        tmp_path / "aljadida_130ms.wav",
        speech_ms=130,
        lead_silence_ms=100,
        tail_silence_ms=180,
    )
    with pytest.raises(AudioQualityError, match="Active speech too short"):
        analyze_wav_48k(blip_130, term_text="الجديدة")
    with pytest.raises(AudioQualityError, match="Active speech too short"):
        condition_audio_file(blip_130, term_text="الجديدة")
    cand = AudioCandidate(
        lang="ar",
        canonical_key="الجديدة",
        display_text="الجديدة",
        speaker_name="spk",
        source_id="wikipa",
        raw_license="CC-BY-4.0",
        source_url="https://example.com",
        base_url="https://example.com",
        slug="wikipa/ar/test/7353",
    )
    with pytest.raises(AudioQualityError, match="Active speech too short"):
        condition_candidate(cand, license_id=1, audio_path=blip_130)

    # 20 ms blip rejected even when term_text is omitted (general floor = 60 ms).
    blip_20 = write_speech_like_wav(
        tmp_path / "alazma_20ms.wav",
        speech_ms=20,
        lead_silence_ms=150,
        tail_silence_ms=150,
    )
    with pytest.raises(AudioQualityError, match="Active speech too short"):
        analyze_wav_48k(blip_20, term_text="الأزمة")
    with pytest.raises(AudioQualityError, match="Active speech too short"):
        analyze_wav_48k(blip_20)

    # 160 ms speech rejected for diacritized 7-base-letter Arabic word 'مَسْئُوْلِيَّة'.
    blip_160 = write_speech_like_wav(
        tmp_path / "masuliyya_160ms.wav",
        speech_ms=160,
        lead_silence_ms=100,
        tail_silence_ms=180,
    )
    with pytest.raises(AudioQualityError, match="Active speech too short"):
        analyze_wav_48k(blip_160, term_text="مَسْئُوْلِيَّة")

    # Plausible clips pass cleanly.
    for term, speech_ms in (("جديدة", 600), ("أين", 400), ("تقع", 410), ("no", 120)):
        wav = write_speech_like_wav(
            tmp_path / f"ok_{speech_ms}.wav",
            speech_ms=speech_ms,
            lead_silence_ms=100,
            tail_silence_ms=180,
        )
        analysis = analyze_wav_48k(wav, term_text=term)
        assert (
            analysis.speech_end_ms - analysis.speech_start_ms
            >= min_plausible_active_speech_ms(term)
        )
