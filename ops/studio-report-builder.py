#!/usr/bin/env python3
"""Build Vipi Studio's report.json with zero live PostgreSQL queries.

Data sources (all read-only, bounded, and off the primary Postgres hot path):
1. Incremental rowid cursor over waitlist.sqlite3 (WAL read-only, O(new rows)).
2. Off-host verified backup counts already materialized in fleet.json.
3. In-memory push worker gauges from /run/vipi-push/gauges.json.
"""

from __future__ import annotations

import argparse
from collections import defaultdict
from contextlib import closing
from datetime import UTC, datetime, timedelta
import hashlib
import json
import os
from pathlib import Path
import sqlite3
import tempfile
import time

WINDOW_DAYS = 30
BATCH_LIMIT = 5_000
MAX_ROWS_PER_TICK = 50_000
MAX_VISITORS_PER_DAY = 20_000

DEFAULT_WAITLIST_DB = Path("/var/lib/vipi-waitlist/waitlist.sqlite3")
DEFAULT_FLEET_JSON = Path("/var/lib/vipi-studio-fleet/fleet.json")
DEFAULT_PUSH_GAUGES = Path("/run/vipi-push/gauges.json")
DEFAULT_CURSOR_PATH = Path("/var/lib/vipi-studio-metrics/marketing-cursor.json")
DEFAULT_OUTPUT_PATH = Path("/var/lib/vipi-studio-metrics/report.json")

KNOWN_SOURCES = {
    "": "Direct",
    "direct": "Direct",
    "newsletter": "Newsletter",
    "instagram": "Instagram",
    "tiktok": "TikTok",
    "reddit": "Reddit",
    "youtube": "YouTube",
    "facebook": "Facebook",
    "linkedin": "LinkedIn",
    "threads": "Threads",
    "bluesky": "Bluesky",
    "x": "X",
    "twitter": "X",
    "partner": "Partner",
    "community": "Community",
}


def utc_label(value: datetime) -> str:
    return value.astimezone(UTC).isoformat(timespec="seconds").replace("+00:00", "Z")


def normalize_source(raw: str | None) -> str:
    cleaned = (raw or "").strip().lower()
    return KNOWN_SOURCES.get(cleaned, "Other")


def _empty_cursor() -> dict:
    return {
        "schemaVersion": 1,
        "lastEventId": 0,
        "lastSubscriberId": 0,
        "totalSubscribers": 0,
        "days": {},
    }


def _empty_day_bucket() -> dict:
    return {
        "websiteViews": 0,
        "signups": 0,
        "waitlistClicks": 0,
        "signupErrors": 0,
        "sources": {},
        "visitors": [],
    }


def load_cursor(path: Path) -> dict:
    try:
        raw = json.loads(path.read_text(encoding="utf-8"))
        if isinstance(raw, dict) and raw.get("schemaVersion") == 1:
            return raw
    except (OSError, ValueError):
        pass
    return _empty_cursor()


def _atomic_write_json(path: Path, payload: dict, *, mode: int = 0o640) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp_name: str | None = None
    try:
        with tempfile.NamedTemporaryFile(
            dir=path.parent, delete=False, mode="w", encoding="utf-8"
        ) as dest:
            tmp_name = dest.name
            json.dump(payload, dest, separators=(",", ":"))
            dest.flush()
            os.fchmod(dest.fileno(), mode)
            os.fsync(dest.fileno())
        os.replace(tmp_name, path)
        tmp_name = None
    finally:
        if tmp_name is not None:
            try:
                os.unlink(tmp_name)
            except OSError:
                pass


def _visitor_hash(visitor_id: str) -> str:
    return hashlib.sha256(visitor_id.encode("utf-8")).hexdigest()[:12]


def advance_marketing_cursor(
    waitlist_db: Path, cursor: dict, now: datetime
) -> tuple[dict, bool]:
    """Incrementally advance marketing counters using PRIMARY KEY > last_id seeks."""
    first_day_str = (
        (now.astimezone(UTC) - timedelta(days=WINDOW_DAYS - 1)).date().isoformat()
    )
    state = {
        "schemaVersion": 1,
        "lastEventId": int(cursor.get("lastEventId", 0)),
        "lastSubscriberId": int(cursor.get("lastSubscriberId", 0)),
        "totalSubscribers": int(cursor.get("totalSubscribers", 0)),
        "days": dict(cursor.get("days", {})),
    }

    uri = waitlist_db.resolve().as_uri() + "?mode=ro"
    deadline = time.monotonic() + 2.5
    try:
        with closing(sqlite3.connect(uri, uri=True, timeout=0.5)) as db:
            db.set_progress_handler(lambda: int(time.monotonic() >= deadline), 2_000)
            db.execute("PRAGMA query_only = ON")

            # Reset cleanly if the SQLite database was ever recreated/truncated.
            max_event_id = (
                db.execute("SELECT coalesce(max(id), 0) FROM events").fetchone()[0] or 0
            )
            max_sub_id = (
                db.execute("SELECT coalesce(max(id), 0) FROM subscribers").fetchone()[0]
                or 0
            )
            if (
                max_event_id < state["lastEventId"]
                or max_sub_id < state["lastSubscriberId"]
            ):
                state = _empty_cursor()

            visitor_sets: dict[str, set[str]] = {
                day: set(bucket.get("visitors", ()))
                for day, bucket in state["days"].items()
            }

            # Read only newly appended events (O(new rows), 0 rows when idle).
            processed = 0
            while processed < MAX_ROWS_PER_TICK:
                rows = db.execute(
                    "SELECT id, event, substr(created_at, 1, 10), visitor_id, utm_source "
                    "FROM events WHERE id > ? ORDER BY id ASC LIMIT ?",
                    (state["lastEventId"], BATCH_LIMIT),
                ).fetchall()
                if not rows:
                    break
                for row_id, event_name, day_str, visitor_id, utm_source in rows:
                    state["lastEventId"] = row_id
                    if not day_str or day_str < first_day_str:
                        continue
                    bucket = state["days"].setdefault(day_str, _empty_day_bucket())
                    source = normalize_source(utm_source)
                    if event_name == "page_view":
                        bucket["websiteViews"] += 1
                        src = bucket["sources"].setdefault(
                            source, {"websiteViews": 0, "signups": 0}
                        )
                        src["websiteViews"] += 1
                        cleaned_visitor = (visitor_id or "").strip()
                        if cleaned_visitor:
                            day_visitors = visitor_sets.setdefault(day_str, set())
                            if len(day_visitors) < MAX_VISITORS_PER_DAY:
                                day_visitors.add(_visitor_hash(cleaned_visitor))
                    elif event_name == "waitlist_click":
                        bucket["waitlistClicks"] += 1
                    elif event_name == "waitlist_submit_error":
                        bucket["signupErrors"] += 1
                processed += len(rows)
                if len(rows) < BATCH_LIMIT:
                    break

            for day_str, day_visitors in visitor_sets.items():
                if day_str in state["days"]:
                    state["days"][day_str]["visitors"] = sorted(day_visitors)

            # Read only newly appended subscribers.
            processed = 0
            while processed < MAX_ROWS_PER_TICK:
                rows = db.execute(
                    "SELECT id, substr(created_at, 1, 10), utm_source "
                    "FROM subscribers WHERE id > ? ORDER BY id ASC LIMIT ?",
                    (state["lastSubscriberId"], BATCH_LIMIT),
                ).fetchall()
                if not rows:
                    break
                for row_id, day_str, utm_source in rows:
                    state["lastSubscriberId"] = row_id
                    state["totalSubscribers"] += 1
                    if not day_str or day_str < first_day_str:
                        continue
                    bucket = state["days"].setdefault(day_str, _empty_day_bucket())
                    bucket["signups"] += 1
                    source = normalize_source(utm_source)
                    src = bucket["sources"].setdefault(
                        source, {"websiteViews": 0, "signups": 0}
                    )
                    src["signups"] += 1
                processed += len(rows)
                if len(rows) < BATCH_LIMIT:
                    break
    except (OSError, sqlite3.Error):
        return state, False

    # Prune days outside the 30-day window so cursor state stays compact forever.
    state["days"] = {
        day: bucket for day, bucket in state["days"].items() if day >= first_day_str
    }
    return state, True


def read_json_optional(path: Path | None) -> dict | None:
    if path is None:
        return None
    try:
        data = json.loads(path.read_text(encoding="utf-8"))
        return data if isinstance(data, dict) else None
    except (OSError, ValueError):
        return None


def build_report(
    *,
    marketing_state: dict,
    marketing_ok: bool,
    fleet: dict | None,
    push_gauges: dict | None,
    now: datetime,
) -> dict:
    now_utc = now.astimezone(UTC)
    first_day = (now_utc - timedelta(days=WINDOW_DAYS - 1)).date()
    day_keys = [
        (first_day + timedelta(days=offset)).isoformat()
        for offset in range(WINDOW_DAYS)
    ]

    overview = dict.fromkeys(
        (
            "websiteViews",
            "waitlistSubscribers",
            "newWaitlistSubscribers",
            "registeredProfiles",
            "registeredDevices",
            "pendingDeliveries",
        )
    )
    operations = dict.fromkeys(
        (
            "uniqueBrowsers",
            "waitlistClicks",
            "signupErrors",
            "queuedPush",
            "retryPush",
            "oldestDeliverySeconds",
        )
    )
    days_out: list[dict] = []
    sources_agg: dict[str, dict[str, int]] = defaultdict(
        lambda: {"websiteViews": 0, "signups": 0}
    )

    if marketing_ok or marketing_state.get("days"):
        unique_visitors: set[str] = set()
        total_views = 0
        new_signups = 0
        clicks = 0
        errors = 0
        for day_key in day_keys:
            bucket = marketing_state.get("days", {}).get(day_key)
            if bucket:
                views = int(bucket.get("websiteViews", 0))
                signups = int(bucket.get("signups", 0))
                clicks += int(bucket.get("waitlistClicks", 0))
                errors += int(bucket.get("signupErrors", 0))
                unique_visitors.update(bucket.get("visitors", ()))
                for src_name, counts in bucket.get("sources", {}).items():
                    sources_agg[src_name]["websiteViews"] += int(
                        counts.get("websiteViews", 0)
                    )
                    sources_agg[src_name]["signups"] += int(counts.get("signups", 0))
            else:
                views = 0
                signups = 0
            total_views += views
            new_signups += signups
            days_out.append(
                {"date": day_key, "websiteViews": views, "signups": signups}
            )
        overview.update(
            websiteViews=total_views,
            waitlistSubscribers=int(marketing_state.get("totalSubscribers", 0)),
            newWaitlistSubscribers=new_signups,
        )
        operations.update(
            uniqueBrowsers=len(unique_visitors),
            waitlistClicks=clicks,
            signupErrors=errors,
        )

    backup = fleet.get("backup") if isinstance(fleet, dict) else None
    if isinstance(backup, dict):
        profiles = backup.get("storedProfileRows")
        devices = backup.get("activeDeviceRows", backup.get("storedDeviceRows"))
        if isinstance(profiles, int):
            overview["registeredProfiles"] = profiles
        if isinstance(devices, int):
            overview["registeredDevices"] = devices
        pending = backup.get("pendingDeliveries")
        overview["pendingDeliveries"] = int(pending) if isinstance(pending, int) else 0

    if isinstance(push_gauges, dict):
        cycle = push_gauges.get("lastCycle")
        if isinstance(cycle, dict):
            retry = int(cycle.get("retry", 0))
            sent = int(cycle.get("sent", 0))
            operations["retryPush"] = retry
            operations["queuedPush"] = sent + retry

    sources_out = [
        {"source": src_name, **counts}
        for src_name, counts in sorted(
            sources_agg.items(),
            key=lambda item: (-item[1]["signups"], -item[1]["websiteViews"], item[0]),
        )
    ]

    return {
        "schemaVersion": 2,
        "operations": operations,
        "generatedAt": utc_label(now_utc),
        "windowDays": WINDOW_DAYS,
        "overview": overview,
        "days": days_out,
        "sources": sources_out,
    }


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--waitlist-db", type=Path, default=DEFAULT_WAITLIST_DB)
    parser.add_argument("--fleet-json", type=Path, default=DEFAULT_FLEET_JSON)
    parser.add_argument("--push-gauges", type=Path, default=DEFAULT_PUSH_GAUGES)
    parser.add_argument("--cursor", type=Path, default=DEFAULT_CURSOR_PATH)
    parser.add_argument("--output", type=Path, default=DEFAULT_OUTPUT_PATH)
    args = parser.parse_args(argv)

    now = datetime.now(UTC)
    cursor = load_cursor(args.cursor)
    new_cursor, marketing_ok = advance_marketing_cursor(args.waitlist_db, cursor, now)
    if marketing_ok:
        _atomic_write_json(args.cursor, new_cursor, mode=0o640)

    fleet = read_json_optional(args.fleet_json)
    push_gauges = read_json_optional(args.push_gauges)
    report = build_report(
        marketing_state=new_cursor,
        marketing_ok=marketing_ok,
        fleet=fleet,
        push_gauges=push_gauges,
        now=now,
    )
    if all(value is None for value in report["overview"].values()):
        raise SystemExit("All analytics sources unavailable; retaining previous report")
    _atomic_write_json(args.output, report, mode=0o640)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
