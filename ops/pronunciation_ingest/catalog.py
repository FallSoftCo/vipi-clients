"""Unified multi-language CDN catalog aggregator & Android+iOS manifest parity verifier.

Re-exports validation constants/helpers from `catalog_validation.py` and multi-shard
merging, `--min-terms` quality gating, and Zipf reporting from `catalog_merge.py`.
"""

from __future__ import annotations

from ops.pronunciation_ingest.catalog_merge import merge_catalog
from ops.pronunciation_ingest.catalog_validation import (
    DEFAULT_CDN_BASE_URL,
    DEFAULT_MAX_CORE_BYTES,
    MAX_ALLOWED_CORE_BYTES,
    MAX_BLOOM_BYTES,
    MAX_BUCKET_BYTES,
    MAX_CATALOG_BYTES,
    MAX_CORE_PACK_BYTES,
    MAX_NUM_BUCKETS,
    MIN_BLOOM_BYTES,
    MIN_CORE_PACK_BYTES,
    CatalogValidationError,
    find_lang_bloom_file,
    find_lang_core_pack,
    sanitize_cdn_relative_path,
    validate_catalog_manifest_parity,
    versioned_bloom_filename,
    versioned_core_filename,
)

__all__ = [
    "CatalogValidationError",
    "DEFAULT_CDN_BASE_URL",
    "DEFAULT_MAX_CORE_BYTES",
    "MAX_ALLOWED_CORE_BYTES",
    "MAX_BLOOM_BYTES",
    "MAX_BUCKET_BYTES",
    "MAX_CATALOG_BYTES",
    "MAX_CORE_PACK_BYTES",
    "MAX_NUM_BUCKETS",
    "MIN_BLOOM_BYTES",
    "MIN_CORE_PACK_BYTES",
    "find_lang_bloom_file",
    "find_lang_core_pack",
    "merge_catalog",
    "sanitize_cdn_relative_path",
    "validate_catalog_manifest_parity",
    "versioned_bloom_filename",
    "versioned_core_filename",
]
