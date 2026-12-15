"""Vipi Multi-Source Native Pronunciation Ingestion Pipeline.

Builds commercial-safe, license-verified `.vpack` v1 offline Core Packs,
Stage 2 `k ~= 100` privacy-preserving CDN buckets, language Bloom filters,
and per-pack `THIRD_PARTY_AUDIO_NOTICES.json` attribution ledgers.
"""

from ops.pronunciation_ingest.license_policy import (
    ALLOWED_LICENSES,
    LicenseDecision,
    LicenseId,
    LicensePolicyError,
    LicenseVerifier,
)
from ops.pronunciation_ingest.models import (
    AudioCandidate,
    ClipFlags,
    ConditionedClip,
    PackFlags,
    SpeakerProfile,
    TermEntry,
    TermFlags,
)
from ops.pronunciation_ingest.normalizer import (
    bucket_count_for_catalog,
    bucket_hex,
    bucket_id_for_hash,
    canonical_lang_code,
    compute_key_hash64,
    normalize_region_tag,
    normalize_term,
)

__version__ = "1.0.0"

__all__ = [
    "ALLOWED_LICENSES",
    "AudioCandidate",
    "ClipFlags",
    "ConditionedClip",
    "LicenseDecision",
    "LicenseId",
    "LicensePolicyError",
    "LicenseVerifier",
    "PackFlags",
    "SpeakerProfile",
    "TermEntry",
    "TermFlags",
    "__version__",
    "bucket_count_for_catalog",
    "bucket_hex",
    "bucket_id_for_hash",
    "canonical_lang_code",
    "compute_key_hash64",
    "normalize_region_tag",
    "normalize_term",
]
