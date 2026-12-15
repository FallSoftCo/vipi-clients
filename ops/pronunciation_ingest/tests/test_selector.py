"""Tests for surface-form frequency ranking and Anchor-Speaker Continuity Solver."""

from __future__ import annotations

from pathlib import Path

from ops.pronunciation_ingest.freq_ranker import SurfaceFrequencyRanker
from ops.pronunciation_ingest.license_policy import LicenseId
from ops.pronunciation_ingest.models import ClipFlags, ConditionedClip
from ops.pronunciation_ingest.selector import select_pack_terms

_FAKE_OPUS = (
    b"OggS" + b"\x00" * 24 + b"OpusHead" + b"\x00" * 32 + b"OpusTags" + b"\x00" * 64
)


def _clip(
    term: str,
    *,
    speaker: str,
    region: str = "es-MX",
    f0: float = 130.0,
    snr: float = 28.0,
    lang: str = "es",
    size: int = 2400,
    studio: bool = False,
) -> ConditionedClip:
    payload = _FAKE_OPUS + b"\x01" * max(0, size - len(_FAKE_OPUS))
    return ConditionedClip(
        lang=lang,
        canonical_key=term,
        display_text=term,
        speaker_name=speaker,
        source_id="lingualibre",
        license_id=int(LicenseId.CC_BY_SA_4_0),
        source_url=f"https://commons.wikimedia.org/wiki/File:{speaker}-{term}.wav",
        base_url="https://commons.wikimedia.org/wiki/File:",
        slug=f"{speaker}-{term}.wav",
        region_tag=region,
        opus_bytes=payload,
        duration_ms=800,
        speech_start_ms=20,
        speech_end_ms=760,
        lufs=-16.0,
        f0_median_hz=f0,
        rms_dbfs=-18.0,
        snr_db=snr,
        clip_flags=ClipFlags.STUDIO if studio else ClipFlags.NONE,
    )


def test_surface_frequency_ranker_ranks_conjugated_chat_forms_high(
    tmp_path: Path,
) -> None:
    freq_tsv = tmp_path / "es_subtitles.txt"
    freq_tsv.write_text(
        "estoy 950000\nquiero 800000\nfui 550000\nornitorrinco 12\n",
        encoding="utf-8",
    )
    ranker = SurfaceFrequencyRanker(
        "es", frequency_files=[freq_tsv], use_wordfreq=False
    )
    ranked = ranker.rank_terms(
        ["ornitorrinco", "fui", "estoy", "quiero", "electroencefalograma"]
    )
    ordered_keys = [k for k, _, _ in ranked]
    assert ordered_keys[:3] == ["estoy", "quiero", "fui"]
    assert ranked[0][2] == 0  # Highest frequency bucket
    assert ranked[-1][2] == 255  # Lowest frequency bucket


def test_anchor_speaker_continuity_fallback_and_secondary_regional_accents() -> None:
    ranker = SurfaceFrequencyRanker("es", use_wordfreq=False)

    # Prolific anchor speaker (Marreromarco, es-MX, male ~130 Hz) covers 5 top words.
    # Timbre-matched fallback (MateoMX, es-MX, male ~135 Hz) has "fui" (which anchor lacks).
    # Mismatched fallback (LuciaES, es-ES, female ~225 Hz) also has "fui" AND "hola" (for secondary accent!).
    clips = [
        _clip("hola", speaker="Marreromarco", region="es-MX", f0=130.0),
        _clip("gracias", speaker="Marreromarco", region="es-MX", f0=132.0),
        _clip("estoy", speaker="Marreromarco", region="es-MX", f0=128.0),
        _clip("quiero", speaker="Marreromarco", region="es-MX", f0=131.0),
        _clip("hablo", speaker="Marreromarco", region="es-MX", f0=129.0),
        # Competing regional accent on "hola" & "gracias":
        _clip("hola", speaker="LuciaES", region="es-ES", f0=225.0),
        _clip("gracias", speaker="LuciaES", region="es-ES", f0=222.0),
        # Word anchor lacks ("fui"): both MateoMX (close F0 + same dialect) and LuciaES (far F0 + diff dialect) have it!
        _clip("fui", speaker="MateoMX", region="es-MX", f0=134.0),
        _clip("fui", speaker="LuciaES", region="es-ES", f0=225.0),
    ]

    result = select_pack_terms(
        "es",
        clips,
        ranker,
        max_core_terms=10,
        secondary_accent_top_n=5,
        max_secondary_accents_core=1,
        ipa_index={"hola": "/ˈo.la/"},
    )
    assert result.anchor_speaker_key is not None
    assert "marreromarco" in result.anchor_speaker_key

    by_key = {entry.canonical_key: entry for entry in result.core_terms}

    # Anchor speaker is ALWAYS clip #0 with ClipFlags.ANCHOR, plus secondary es-ES accent!
    hola = by_key["hola"]
    assert hola.ipa == "/ˈo.la/"
    assert hola.clips[0].speaker_name == "Marreromarco"
    assert ClipFlags.ANCHOR in hola.clips[0].clip_flags
    assert len(hola.clips) == 2
    assert hola.clips[1].speaker_name == "LuciaES"
    assert hola.clips[1].region_tag == "es-ES"

    # For "fui" (anchor lacks it), timbre/dialect-matched MateoMX beats LuciaES as primary!
    fui = by_key["fui"]
    assert fui.clips[0].speaker_name == "MateoMX"
    assert ClipFlags.ANCHOR not in fui.clips[0].clip_flags


def test_core_vs_long_tail_capacity_split() -> None:
    ranker = SurfaceFrequencyRanker("es", use_wordfreq=False)
    clips = [
        _clip(f"word{i}", speaker="Marreromarco", region="es-MX", size=3000)
        for i in range(15)
    ]
    res = select_pack_terms(
        "es", clips, ranker, max_core_terms=6, max_core_bytes=15_500_000
    )
    assert len(res.core_terms) == 6
    assert len(res.long_tail_terms) == 9

    # Also test strict byte-budget split.
    res_bytes = select_pack_terms(
        "es", clips, ranker, max_core_terms=100, max_core_bytes=18_000
    )
    assert 1 <= len(res_bytes.core_terms) < 15
    assert len(res_bytes.core_terms) + len(res_bytes.long_tail_terms) == 15
