"""Core data structures for Vipi native pronunciation ingestion."""

from __future__ import annotations

from dataclasses import dataclass, field
from enum import IntEnum, IntFlag
from pathlib import Path


class PackFlags(IntFlag):
    """Bitflags in the `.vpack` v1 header `flags` field."""

    CORE = 1 << 0
    BUCKET = 1 << 1


class TermFlags(IntFlag):
    """Lower-byte bitflags in `.vpack` Term Index `term_flags` (high byte = freq bucket)."""

    SURFACE = 1 << 0
    PHRASE = 1 << 1
    LEMMA = 1 << 2


class ClipFlags(IntFlag):
    """Bitflags in `.vpack` Clip Record `clip_flags`."""

    NONE = 0
    ANCHOR = 1 << 0
    STUDIO = 1 << 1
    PHRASE = 1 << 2
    CV_EXTRACTED = 1 << 3


class TimbreClass(IntEnum):
    """Coarse vocal pitch register stored in `.vpack` Speaker Table."""

    UNKNOWN = 0
    LOW = 1
    MID = 2
    HIGH = 3

    @classmethod
    def from_f0(cls, f0_hz: float | None) -> TimbreClass:
        if f0_hz is None or f0_hz <= 0.0:
            return cls.UNKNOWN
        if f0_hz < 145.0:
            return cls.LOW
        if f0_hz < 205.0:
            return cls.MID
        return cls.HIGH


@dataclass(slots=True)
class AudioCandidate:
    """Raw pronunciation candidate emitted by any open-source connector."""

    lang: str
    display_text: str
    canonical_key: str
    speaker_name: str
    source_id: str
    raw_license: str
    source_url: str
    slug: str
    audio_url: str | None = None
    local_audio_path: Path | None = None
    region_tag: str = ""
    ipa: str = ""
    lemma: str = ""
    is_phrase: bool = False
    is_studio: bool = False
    is_cv_extracted: bool = False
    base_url: str = ""
    duration_hint_ms: int | None = None
    snr_db_hint: float | None = None
    f0_median_hz_hint: float | None = None
    up_votes: int = 0
    down_votes: int = 0
    quality_score: float = 0.85
    extra: dict[str, str] = field(default_factory=dict)


@dataclass(slots=True)
class SpeakerProfile:
    """Aggregated speaker statistics for anchor-speaker continuity solving."""

    speaker_key: str
    speaker_name: str
    source_id: str
    license_id: int
    base_url: str
    default_region: str
    f0_median_hz: float = 0.0
    mfcc_signature: tuple[float, ...] = ()
    timbre: TimbreClass = TimbreClass.UNKNOWN
    clip_count: int = 0
    mean_quality: float = 0.85
    weighted_coverage: float = 0.0
    is_anchor: bool = False


@dataclass(slots=True)
class ConditionedClip:
    """DSP-conditioned, loudness-normalized Ogg Opus clip ready for `.vpack` packing."""

    lang: str
    canonical_key: str
    display_text: str
    speaker_name: str
    source_id: str
    license_id: int
    source_url: str
    base_url: str
    slug: str
    region_tag: str
    opus_bytes: bytes
    duration_ms: int
    speech_start_ms: int
    speech_end_ms: int
    lufs: float
    f0_median_hz: float
    rms_dbfs: float
    snr_db: float
    clip_flags: ClipFlags = ClipFlags.NONE
    ipa: str = ""
    lemma: str = ""
    is_phrase: bool = False
    quality_score: float = 0.85


@dataclass(slots=True)
class TermEntry:
    """One indexed word/phrase and its ordered clips (anchor speaker first)."""

    lang: str
    canonical_key: str
    display_text: str
    clips: list[ConditionedClip]
    ipa: str = ""
    lemma: str = ""
    freq_rank_bucket: int = 255
    is_phrase: bool = False
    is_lemma_only: bool = False


@dataclass(slots=True)
class AuditRecord:
    """Per-item license & audio ingestion audit record."""

    status: str  # "accepted" | "rejected"
    source_id: str
    lang: str
    term: str
    speaker_name: str
    raw_license: str
    normalized_license: str | None
    license_id: int | None
    source_url: str
    reason: str = ""
