"""Shared synthetic audio fixtures for hermetic ffmpeg DSP & .vpack tests."""

from __future__ import annotations

import array
import math
import wave
from pathlib import Path

import pytest


def write_speech_like_wav(
    path: Path,
    *,
    f0_hz: float = 150.0,
    speech_ms: int = 700,
    lead_silence_ms: int = 300,
    tail_silence_ms: int = 350,
    amplitude: float = 0.25,
    noise_amp: float = 0.001,
    rumble_40hz_amp: float = 0.0,
    sample_rate: int = 48000,
) -> Path:
    """Generate a harmonic voiced speech-like mono PCM16 WAV with controlled margins."""
    lead_n = int(sample_rate * lead_silence_ms / 1000)
    speech_n = int(sample_rate * speech_ms / 1000)
    tail_n = int(sample_rate * tail_silence_ms / 1000)
    total_n = lead_n + speech_n + tail_n

    samples = array.array("h")
    # Deterministic lightweight pseudo-noise (LCG) for repeatable SNR testing.
    seed = 123456789

    for i in range(total_n):
        seed = (1103515245 * seed + 12345) & 0x7FFFFFFF
        noise = ((seed / 0x7FFFFFFF) * 2.0 - 1.0) * noise_amp
        val = noise

        if rumble_40hz_amp > 0.0:
            val += rumble_40hz_amp * math.sin(2.0 * math.pi * 40.0 * i / sample_rate)

        if lead_n <= i < lead_n + speech_n:
            t_local = (i - lead_n) / float(sample_rate)
            # Smooth syllable envelope.
            pos = (i - lead_n) / max(1.0, float(speech_n - 1))
            env = math.sin(math.pi * pos) ** 0.4
            # Voiced formant-like harmonic stack (F0, 2*F0, 3*F0, 5*F0).
            voiced = (
                0.55 * math.sin(2.0 * math.pi * f0_hz * t_local)
                + 0.28 * math.sin(2.0 * math.pi * 2.0 * f0_hz * t_local)
                + 0.14 * math.sin(2.0 * math.pi * 3.0 * f0_hz * t_local)
                + 0.07 * math.sin(2.0 * math.pi * 5.0 * f0_hz * t_local)
            )
            val += amplitude * env * voiced

        clamped = max(-0.98, min(0.98, val))
        samples.append(int(clamped * 32767.0))

    path.parent.mkdir(parents=True, exist_ok=True)
    with wave.open(str(path), "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(sample_rate)
        wf.writeframes(samples.tobytes())
    return path


@pytest.fixture
def sample_speech_wav(tmp_path: Path) -> Path:
    return write_speech_like_wav(tmp_path / "sample_speech.wav")
