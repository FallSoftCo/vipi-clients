"""Android + iOS CDN catalog manifest parity validator & shared safety constants.

Ensures `v1/catalog-v1.json` and `v1/{lang}/` strictly obey every invariant enforced by:
- Android `PronunciationCatalogParser.kt` & `PronunciationCdnClient.kt`
- iOS `PronunciationCatalogParser.swift` & `PronunciationCdnClient.swift`
"""

from __future__ import annotations

import json
import re
from pathlib import Path

from ops.pronunciation_ingest.bloom import LanguageBloomFilter
from ops.pronunciation_ingest.license_policy import MAX_ALLOWED_LICENSE_ID
from ops.pronunciation_ingest.models import PackFlags
from ops.pronunciation_ingest.normalizer import (
    bucket_hex,
    bucket_id_for_hash,
    compute_key_hash64,
)
from ops.pronunciation_ingest.vpack_writer import VpackVerifier, sha256_file

DEFAULT_CDN_BASE_URL = "https://voices.mambovipi.app"
MAX_CATALOG_BYTES = 512 * 1024
MAX_BLOOM_BYTES = 4 * 1024 * 1024
MAX_BUCKET_BYTES = 2 * 1024 * 1024
# Both Android & iOS PronunciationCatalogParser enforce <= 25_000_000 (safely <= 25 MiB client cap).
MAX_CORE_PACK_BYTES = 25_000_000
MAX_ALLOWED_CORE_BYTES = 24_000_000
DEFAULT_MAX_CORE_BYTES = 23_500_000
MIN_CORE_PACK_BYTES = 64
MIN_BLOOM_BYTES = 16
MAX_NUM_BUCKETS = 65_536

_LANG_CODE_RE = re.compile(r"^[a-z]{2,8}$")
_SHA256_RE = re.compile(r"^[0-9a-f]{64}$")
_BUCKET_HEX_RE = re.compile(r"^[0-9a-f]{2,4}$")
_VERSIONED_CORE_RE = re.compile(r"^[a-z]{2,8}-core-v1-([0-9a-f]{8,64})\.vpack$")
_VERSIONED_BLOOM_RE = re.compile(r"^bloom-v1-([0-9a-f]{8,64})\.bin$")


def versioned_core_filename(lang: str, sha256_hex: str) -> str:
    """Return content-addressed immutable Core Pack filename `{lang}-core-v1-{sha8}.vpack`."""
    return f"{lang}-core-v1-{sha256_hex[:8].lower()}.vpack"


def versioned_bloom_filename(sha256_hex: str) -> str:
    """Return content-addressed immutable Bloom filename `bloom-v1-{sha8}.bin`."""
    return f"bloom-v1-{sha256_hex[:8].lower()}.bin"


def find_lang_core_pack(lang_dir: Path, lang: str) -> Path | None:
    """Locate content-hashed `{lang}-core-v1-{sha}.vpack` or unversioned `{lang}-core-v1.vpack`."""
    if not lang_dir.is_dir():
        return None
    versioned = sorted(
        (
            p
            for p in lang_dir.glob(f"{lang}-core-v1-*.vpack")
            if p.is_file() and _VERSIONED_CORE_RE.fullmatch(p.name)
        ),
        key=lambda p: (p.stat().st_mtime_ns, p.name),
        reverse=True,
    )
    if versioned:
        return versioned[0]
    unversioned = lang_dir / f"{lang}-core-v1.vpack"
    return unversioned if unversioned.is_file() else None


def find_lang_bloom_file(lang_dir: Path) -> Path | None:
    """Locate content-hashed `bloom-v1-{sha}.bin` or unversioned `bloom-v1.bin`."""
    if not lang_dir.is_dir():
        return None
    versioned = sorted(
        (
            p
            for p in lang_dir.glob("bloom-v1-*.bin")
            if p.is_file() and _VERSIONED_BLOOM_RE.fullmatch(p.name)
        ),
        key=lambda p: (p.stat().st_mtime_ns, p.name),
        reverse=True,
    )
    if versioned:
        return versioned[0]
    unversioned = lang_dir / "bloom-v1.bin"
    return unversioned if unversioned.is_file() else None


class CatalogValidationError(ValueError):
    """Raised when a catalog manifest or CDN asset tree fails client parity checks."""


def sanitize_cdn_relative_path(path: str) -> str:
    """Validate relative CDN path against both Android & iOS URL-safety rules."""
    if not isinstance(path, str):
        raise CatalogValidationError(f"CDN path must be string, got {type(path)}")
    trimmed = path.strip()
    if (
        not trimmed
        or trimmed.startswith("/")
        or ".." in trimmed
        or "\\" in trimmed
        or "?" in trimmed
        or "#" in trimmed
        or "://" in trimmed
        or "//" in trimmed
    ):
        raise CatalogValidationError(f"Unsafe CDN relative path: {path!r}")
    return trimmed


def _is_power_of_two(n: int) -> bool:
    return n > 0 and (n & (n - 1)) == 0


def _is_int_in(val: object, lo: int, hi: int) -> bool:
    return isinstance(val, int) and not isinstance(val, bool) and lo <= val <= hi


def validate_catalog_manifest_parity(
    manifest: dict[str, object],
    *,
    cdn_root: Path | None = None,
    verify_buckets: bool = True,
    allow_loopback_http: bool = False,
) -> dict[str, object]:
    """Validate `catalog-v1.json` against BOTH Android & iOS strict client parsers."""
    encoded = json.dumps(manifest, ensure_ascii=False).encode("utf-8")
    if len(encoded) > MAX_CATALOG_BYTES:
        raise CatalogValidationError(
            f"catalog-v1.json exceeds {MAX_CATALOG_BYTES} bytes ({len(encoded)} B)"
        )

    if manifest.get("schema_version") != 1:
        raise CatalogValidationError(
            f"Unsupported schema_version: {manifest.get('schema_version')!r}"
        )

    raw_cdn_base = manifest.get("cdn_base_url")
    if not isinstance(raw_cdn_base, str) or not raw_cdn_base.strip():
        raise CatalogValidationError(f"Missing or empty cdn_base_url: {raw_cdn_base!r}")
    cdn_base = raw_cdn_base.strip()
    is_loopback = cdn_base.startswith(
        ("http://127.0.0.1", "http://localhost", "http://[::1]")
    )
    if not (cdn_base.startswith("https://") or (allow_loopback_http and is_loopback)):
        raise CatalogValidationError(f"cdn_base_url must be HTTPS: {cdn_base!r}")

    languages = manifest.get("languages")
    if not isinstance(languages, list) or not languages:
        raise CatalogValidationError("languages must be a non-empty JSON array")

    seen_langs: set[str] = set()
    prev_lang = ""
    total_core_bytes = 0
    total_bucket_bytes = 0
    total_terms = 0
    total_clips = 0

    for item in languages:
        if not isinstance(item, dict):
            raise CatalogValidationError("Each language entry must be an object")
        lang = str(item.get("lang") or "").strip().lower()
        if not _LANG_CODE_RE.fullmatch(lang):
            raise CatalogValidationError(f"Invalid language code: {lang!r}")
        if lang in seen_langs:
            raise CatalogValidationError(f"Duplicate language entry: {lang!r}")
        if prev_lang and lang < prev_lang:
            raise CatalogValidationError(
                f"Languages must be sorted ascending: {lang!r} after {prev_lang!r}"
            )
        seen_langs.add(lang)
        prev_lang = lang

        pack_rev = item.get("pack_rev")
        if not _is_int_in(pack_rev, 1, 0xFFFFFFFF):
            raise CatalogValidationError(f"Invalid pack_rev for {lang}: {pack_rev!r}")

        core = item.get("core_pack")
        if not isinstance(core, dict):
            raise CatalogValidationError(f"Missing core_pack for {lang}")
        core_path = sanitize_cdn_relative_path(str(core.get("path") or ""))
        core_sha = str(core.get("sha256") or "").strip().lower()
        if not _SHA256_RE.fullmatch(core_sha):
            raise CatalogValidationError(f"Invalid core_pack sha256 for {lang}")
        core_ver_match = _VERSIONED_CORE_RE.fullmatch(Path(core_path).name)
        if core_ver_match and not core_sha.startswith(core_ver_match.group(1)):
            raise CatalogValidationError(
                f"Versioned core_pack filename hash mismatch for {lang}: {core_path}"
            )
        core_bytes = core.get("bytes")
        if not _is_int_in(core_bytes, MIN_CORE_PACK_BYTES, MAX_CORE_PACK_BYTES):
            raise CatalogValidationError(
                f"core_pack bytes out of bounds for {lang}: {core_bytes!r}"
            )
        assert isinstance(core_bytes, int)
        for field_name in ("terms", "clips", "speakers"):
            val = core.get(field_name)
            if not _is_int_in(val, 0, 10_000_000):
                raise CatalogValidationError(
                    f"core_pack.{field_name} invalid for {lang}: {val!r}"
                )

        buckets = item.get("buckets")
        if not isinstance(buckets, dict):
            raise CatalogValidationError(f"Missing buckets for {lang}")
        num_buckets = buckets.get("num_buckets")
        if not _is_int_in(num_buckets, 1, MAX_NUM_BUCKETS) or not _is_power_of_two(
            int(num_buckets)  # type: ignore[arg-type]
        ):
            raise CatalogValidationError(
                f"buckets.num_buckets must be power-of-2 in 1..65536 for {lang}: {num_buckets!r}"
            )
        assert isinstance(num_buckets, int)
        url_template = str(buckets.get("url_template") or "")
        sanitize_cdn_relative_path(url_template.replace("{bucket_hex}", "00"))

        # iOS PronunciationCatalogEntry declares `let bloom: PronunciationCatalogBloom` (NON-OPTIONAL!).
        bloom = item.get("bloom")
        if not isinstance(bloom, dict):
            raise CatalogValidationError(
                f"Missing required non-optional bloom spec for {lang}"
            )
        bloom_path = sanitize_cdn_relative_path(str(bloom.get("path") or ""))
        bloom_sha = str(bloom.get("sha256") or "").strip().lower()
        if not _SHA256_RE.fullmatch(bloom_sha):
            raise CatalogValidationError(f"Invalid bloom sha256 for {lang}")
        bloom_ver_match = _VERSIONED_BLOOM_RE.fullmatch(Path(bloom_path).name)
        if bloom_ver_match and not bloom_sha.startswith(bloom_ver_match.group(1)):
            raise CatalogValidationError(
                f"Versioned bloom filename hash mismatch for {lang}: {bloom_path}"
            )
        bloom_bytes = bloom.get("bytes")
        if not _is_int_in(bloom_bytes, MIN_BLOOM_BYTES, MAX_BLOOM_BYTES):
            raise CatalogValidationError(
                f"bloom bytes out of bounds for {lang}: {bloom_bytes!r}"
            )
        assert isinstance(bloom_bytes, int)

        notices_rel = item.get("notices")
        if notices_rel is not None:
            sanitize_cdn_relative_path(str(notices_rel))

        total_core_bytes += core_bytes
        total_terms += int(core["terms"])
        total_clips += int(core["clips"])
        b_bytes_val = buckets.get("total_bytes")
        if isinstance(b_bytes_val, int):
            total_bucket_bytes += b_bytes_val

        if cdn_root is not None:
            _verify_language_files_on_disk(
                cdn_root=cdn_root,
                lang=lang,
                core_path=core_path,
                core_bytes=core_bytes,
                core_sha=core_sha,
                core_terms=int(core["terms"]),
                core_clips=int(core["clips"]),
                core_speakers=int(core["speakers"]),
                bloom_path=bloom_path,
                bloom_bytes=bloom_bytes,
                bloom_sha=bloom_sha,
                num_buckets=num_buckets,
                notices_rel=str(notices_rel) if notices_rel else None,
                verify_buckets=verify_buckets,
            )

    return {
        "schema_version": 1,
        "languages_count": len(seen_langs),
        "catalog_bytes": len(encoded),
        "total_core_bytes": total_core_bytes,
        "total_bucket_bytes": total_bucket_bytes,
        "total_core_terms": total_terms,
        "total_core_clips": total_clips,
    }


def _verify_language_files_on_disk(
    *,
    cdn_root: Path,
    lang: str,
    core_path: str,
    core_bytes: int,
    core_sha: str,
    core_terms: int,
    core_clips: int,
    core_speakers: int,
    bloom_path: str,
    bloom_bytes: int,
    bloom_sha: str,
    num_buckets: int,
    notices_rel: str | None,
    verify_buckets: bool,
) -> None:
    core_file = cdn_root / core_path
    if not core_file.is_file():
        raise CatalogValidationError(f"Missing core pack file: {core_file}")
    if core_file.stat().st_size != core_bytes:
        raise CatalogValidationError(f"Core pack size mismatch for {lang}")
    if sha256_file(core_file) != core_sha:
        raise CatalogValidationError(f"Core pack SHA-256 mismatch for {lang}")
    core_v = VpackVerifier.from_file(core_file)
    if core_v.header.flags != PackFlags.CORE or core_v.header.lang != lang:
        raise CatalogValidationError(
            f"Core pack header mismatch for {lang}: flags={core_v.header.flags} lang={core_v.header.lang}"
        )
    if (
        core_v.header.term_cnt != core_terms
        or core_v.header.clip_cnt != core_clips
        or core_v.header.spk_cnt != core_speakers
    ):
        raise CatalogValidationError(f"Core pack counts mismatch for {lang}")

    bloom_file = cdn_root / bloom_path
    if not bloom_file.is_file():
        raise CatalogValidationError(f"Missing bloom file: {bloom_file}")
    if bloom_file.stat().st_size != bloom_bytes:
        raise CatalogValidationError(f"Bloom size mismatch for {lang}")
    if sha256_file(bloom_file) != bloom_sha:
        raise CatalogValidationError(f"Bloom SHA-256 mismatch for {lang}")
    bloom = LanguageBloomFilter.read(bloom_file, lang=lang)

    if verify_buckets:
        buckets_dir = cdn_root / "v1" / lang / "b"
        if buckets_dir.is_dir():
            for bpath in sorted(buckets_dir.glob("*.vpack")):
                bhex = bpath.stem
                if not _BUCKET_HEX_RE.fullmatch(bhex):
                    raise CatalogValidationError(
                        f"Invalid bucket filename {bpath.name} for {lang}"
                    )
                if bpath.stat().st_size > MAX_BUCKET_BYTES:
                    raise CatalogValidationError(
                        f"Bucket {bpath} exceeds MAX_BUCKET_BYTES ({MAX_BUCKET_BYTES})"
                    )
                bv = VpackVerifier.from_file(bpath)
                if bv.header.flags != PackFlags.BUCKET or bv.header.lang != lang:
                    raise CatalogValidationError(f"Bucket header mismatch on {bpath}")
                for term in bv.all_terms():
                    expected_hex = bucket_hex(
                        bucket_id_for_hash(
                            compute_key_hash64(lang, term.canonical_key), num_buckets
                        ),
                        num_buckets,
                    )
                    if expected_hex != bhex:
                        raise CatalogValidationError(
                            f"Term {term.canonical_key!r} routed to {expected_hex}, found in {bhex} ({lang})"
                        )
                    if not bloom.might_contain_canonical(term.canonical_key):
                        raise CatalogValidationError(
                            f"Bloom false negative on {term.canonical_key!r} ({lang})"
                        )

    if notices_rel:
        notices_file = cdn_root / notices_rel
        if not notices_file.is_file():
            raise CatalogValidationError(f"Missing notices file: {notices_file}")
        notices_data = json.loads(notices_file.read_text(encoding="utf-8"))
        if not isinstance(notices_data, dict):
            raise CatalogValidationError(f"Malformed notices JSON: {notices_file}")
        for lic_row in notices_data.get("license_summary", []):
            if isinstance(lic_row, dict):
                lic_id = lic_row.get("license_id")
                if not isinstance(lic_id, int) or not (
                    0 <= lic_id <= MAX_ALLOWED_LICENSE_ID
                ):
                    raise CatalogValidationError(
                        f"Disallowed license_id in {notices_file}: {lic_id!r}"
                    )
