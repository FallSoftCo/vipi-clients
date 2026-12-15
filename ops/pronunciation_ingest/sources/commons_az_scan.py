"""Phase 1 fast title-only Wikimedia Commons A–Z category & prefix scanner with disk cache.

Queries `list=categorymembers&cmlimit=500&cmprop=title` (10x more titles/call than `imageinfo`,
tiny JSON) across entire categories A–Z, and stratifies evenly across `'a'..'z'` via
`cmstartsortkeyprefix`/`cmendsortkeyprefix` when mega-categories (e.g. `nl` 881K) exceed
`max_title_scan`.
"""

from __future__ import annotations

import json
from pathlib import Path

from ops.pronunciation_ingest.dsp_cache import atomic_write_text
from ops.pronunciation_ingest.sources.http_client import PoliteHttpClient
from ops.pronunciation_ingest.sources.lingualibre import COMMONS_API_URL

DEFAULT_MAX_TITLE_SCAN = 500_000
_AZ_LETTERS: tuple[str, ...] = tuple("abcdefghijklmnopqrstuvwxyz")


def fetch_category_file_counts(
    categories: list[str],
    *,
    client: PoliteHttpClient,
) -> dict[str, int]:
    """Batch-fetch `categoryinfo` file counts (50 categories per API call)."""
    counts: dict[str, int] = {}
    normalized_cats = [
        c if c.startswith("Category:") else f"Category:{c}" for c in categories if c
    ]
    for start in range(0, len(normalized_cats), 50):
        chunk = normalized_cats[start : start + 50]
        try:
            data = client.get_json(
                COMMONS_API_URL,
                params={
                    "action": "query",
                    "format": "json",
                    "titles": "|".join(chunk),
                    "prop": "categoryinfo",
                },
            )
        except RuntimeError:
            continue
        query = data.get("query")
        if not isinstance(query, dict):
            continue
        pages = query.get("pages")
        if not isinstance(pages, dict):
            continue
        for page in pages.values():
            if not isinstance(page, dict):
                continue
            title = str(page.get("title") or "").strip()
            cat_info = page.get("categoryinfo")
            if title and isinstance(cat_info, dict):
                counts[title] = int(cat_info.get("files") or 0)
            elif title and "missing" in page:
                counts[title] = 0
    return counts


def _scan_category_slice(
    category_title: str,
    *,
    client: PoliteHttpClient,
    limit: int,
    start_prefix: str | None = None,
    end_prefix: str | None = None,
) -> list[str]:
    titles: list[str] = []
    seen: set[str] = set()
    cm_continue: str | None = None
    while len(titles) < limit:
        params: dict[str, str | int] = {
            "action": "query",
            "format": "json",
            "list": "categorymembers",
            "cmtitle": category_title,
            "cmnamespace": 6,
            "cmtype": "file",
            "cmlimit": min(500, limit - len(titles)),
            "cmprop": "title",
        }
        if start_prefix is not None:
            params["cmstartsortkeyprefix"] = start_prefix
        if end_prefix is not None:
            params["cmendsortkeyprefix"] = end_prefix
        if cm_continue:
            params["cmcontinue"] = cm_continue
        data = client.get_json(COMMONS_API_URL, params=params)
        query = data.get("query")
        members = query.get("categorymembers") if isinstance(query, dict) else None
        if isinstance(members, list):
            for item in members:
                if not isinstance(item, dict):
                    continue
                t = str(item.get("title") or "").strip()
                if t and t not in seen:
                    seen.add(t)
                    titles.append(t)
                    if len(titles) >= limit:
                        break
        cont = data.get("continue")
        if isinstance(cont, dict) and cont.get("cmcontinue"):
            cm_continue = str(cont["cmcontinue"])
        else:
            break
    return titles


def scan_category_titles(
    category_title: str,
    *,
    client: PoliteHttpClient,
    max_titles: int = DEFAULT_MAX_TITLE_SCAN,
    known_file_count: int | None = None,
) -> list[str]:
    """Scan all `File:` titles in `category_title`, stratifying A–Z if `files > max_titles`."""
    cat = (
        category_title
        if category_title.startswith("Category:")
        else f"Category:{category_title}"
    )
    if known_file_count == 0 or max_titles <= 0:
        return []
    if known_file_count is None or known_file_count <= max_titles:
        return _scan_category_slice(cat, client=client, limit=max_titles)

    # Mega-category (> max_titles, e.g. nl 881K): stratify evenly across all 26 letters a..z!
    per_letter = max(200, max_titles // len(_AZ_LETTERS))
    merged: list[str] = []
    seen: set[str] = set()
    for idx, letter in enumerate(_AZ_LETTERS):
        end_letter = _AZ_LETTERS[idx + 1] if idx + 1 < len(_AZ_LETTERS) else None
        try:
            slice_titles = _scan_category_slice(
                cat,
                client=client,
                limit=per_letter,
                start_prefix=letter,
                end_prefix=end_letter,
            )
        except RuntimeError:
            continue
        for t in slice_titles:
            if t not in seen:
                seen.add(t)
                merged.append(t)
    return merged


def scan_allpages_prefix_titles(
    prefix: str,
    *,
    client: PoliteHttpClient,
    max_titles: int = DEFAULT_MAX_TITLE_SCAN,
) -> list[str]:
    """Fast title-only `list=allpages` scan (500 titles/call) for studio prefixes."""
    titles: list[str] = []
    seen: set[str] = set()
    ap_continue: str | None = None
    while len(titles) < max_titles:
        params: dict[str, str | int] = {
            "action": "query",
            "format": "json",
            "list": "allpages",
            "apnamespace": 6,
            "apprefix": prefix,
            "aplimit": min(500, max_titles - len(titles)),
        }
        if ap_continue:
            params["apcontinue"] = ap_continue
        data = client.get_json(COMMONS_API_URL, params=params)
        query = data.get("query")
        pages = query.get("allpages") if isinstance(query, dict) else None
        if isinstance(pages, list):
            for item in pages:
                if not isinstance(item, dict):
                    continue
                t = str(item.get("title") or "").strip()
                if t and t not in seen:
                    seen.add(t)
                    titles.append(t)
                    if len(titles) >= max_titles:
                        break
        cont = data.get("continue")
        if isinstance(cont, dict) and cont.get("apcontinue"):
            ap_continue = str(cont["apcontinue"])
        else:
            break
    return titles


def load_or_scan_titles_cache(
    cache_path: Path | None,
    *,
    categories: list[str],
    prefixes: tuple[str, ...] = (),
    max_title_scan: int = DEFAULT_MAX_TITLE_SCAN,
    refresh: bool = False,
    client: PoliteHttpClient,
) -> list[str]:
    """Load cached A–Z title list from disk when fresh, otherwise run fast Phase 1 scan."""
    state_path = cache_path.with_suffix(".state.json") if cache_path else None
    if (
        cache_path is not None
        and state_path is not None
        and not refresh
        and cache_path.is_file()
        and state_path.is_file()
    ):
        try:
            state = json.loads(state_path.read_text(encoding="utf-8"))
            same_sources = state.get("categories") == categories and state.get(
                "prefixes"
            ) == list(prefixes)
            cached_cap = int(state.get("max_title_scan", 0))
            if same_sources and (
                bool(state.get("complete", False)) or cached_cap >= max_title_scan
            ):
                return [
                    ln.strip()
                    for ln in cache_path.read_text(encoding="utf-8").splitlines()
                    if ln.strip()
                ]
        except (OSError, ValueError):
            pass

    counts = fetch_category_file_counts(categories, client=client)
    all_titles: list[str] = []
    seen: set[str] = set()
    complete = True

    for prefix in prefixes:
        try:
            batch = scan_allpages_prefix_titles(
                prefix, client=client, max_titles=max_title_scan
            )
        except RuntimeError:
            complete = False
            continue
        if len(batch) >= max_title_scan:
            complete = False
        for t in batch:
            if t not in seen:
                seen.add(t)
                all_titles.append(t)

    for cat in categories:
        norm_cat = cat if cat.startswith("Category:") else f"Category:{cat}"
        known_files = counts.get(norm_cat)
        if known_files is not None and known_files > max_title_scan:
            complete = False
        try:
            batch = scan_category_titles(
                norm_cat,
                client=client,
                max_titles=max_title_scan,
                known_file_count=known_files,
            )
        except RuntimeError:
            complete = False
            continue
        for t in batch:
            if t not in seen:
                seen.add(t)
                all_titles.append(t)

    if (
        cache_path is not None
        and state_path is not None
        and (complete or all_titles)
    ):
        payload = ("\n".join(all_titles) + "\n") if all_titles else ""
        atomic_write_text(cache_path, payload)
        atomic_write_text(
            state_path,
            json.dumps(
                {
                    "categories": categories,
                    "prefixes": list(prefixes),
                    "max_title_scan": max_title_scan,
                    "count": len(all_titles),
                    "complete": complete,
                },
                sort_keys=True,
            )
            + "\n",
        )
    return all_titles
