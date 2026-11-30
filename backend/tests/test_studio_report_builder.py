"""Unit tests for ops/studio-report-builder.py (zero-live-Postgres analytics)."""

from datetime import UTC, datetime
import importlib.util
import json
from pathlib import Path
import sqlite3
import sys

MODULE_PATH = Path(__file__).resolve().parents[2] / "ops/studio-report-builder.py"
SPEC = importlib.util.spec_from_file_location("studio_report_builder", MODULE_PATH)
assert SPEC is not None and SPEC.loader is not None
BUILDER = importlib.util.module_from_spec(SPEC)
sys.modules[SPEC.name] = BUILDER
SPEC.loader.exec_module(BUILDER)


def _seed_waitlist_db(path: Path) -> None:
    db = sqlite3.connect(path)
    db.executescript(
        """
        CREATE TABLE subscribers (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            email TEXT NOT NULL UNIQUE,
            created_at TEXT NOT NULL,
            utm_source TEXT NOT NULL DEFAULT ''
        );
        CREATE TABLE events (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            event TEXT NOT NULL,
            created_at TEXT NOT NULL,
            visitor_id TEXT NOT NULL DEFAULT '',
            utm_source TEXT NOT NULL DEFAULT ''
        );
        """
    )
    db.execute(
        "INSERT INTO events (event, created_at, visitor_id, utm_source) VALUES (?, ?, ?, ?)",
        ("page_view", "2026-11-29T10:00:00Z", "raw-visitor-secret-1", ""),
    )
    db.execute(
        "INSERT INTO events (event, created_at, visitor_id, utm_source) VALUES (?, ?, ?, ?)",
        ("page_view", "2026-11-30T11:00:00Z", "raw-visitor-secret-1", "instagram"),
    )
    db.execute(
        "INSERT INTO events (event, created_at, visitor_id, utm_source) VALUES (?, ?, ?, ?)",
        ("waitlist_click", "2026-11-30T11:01:00Z", "raw-visitor-secret-1", "instagram"),
    )
    db.execute(
        "INSERT INTO subscribers (email, created_at, utm_source) VALUES (?, ?, ?)",
        ("alice@example.com", "2026-11-30T11:02:00Z", "instagram"),
    )
    db.commit()
    db.close()


def test_incremental_cursor_and_zero_postgres_report(tmp_path):
    waitlist_db = tmp_path / "waitlist.sqlite3"
    _seed_waitlist_db(waitlist_db)
    fleet_path = tmp_path / "fleet.json"
    fleet_path.write_text(
        json.dumps(
            {
                "asOf": "2026-11-30T14:00:00+00:00",
                "backup": {
                    "asOf": "2026-11-30T08:31:50+00:00",
                    "storedProfileRows": 15,
                    "storedDeviceRows": 25,
                },
            }
        ),
        encoding="utf-8",
    )
    gauges_path = tmp_path / "gauges.json"
    gauges_path.write_text(
        json.dumps(
            {
                "asOf": "2026-11-30T14:50:00Z",
                "lastCycle": {"sent": 2, "invalid": 0, "retry": 1, "discarded": 0},
            }
        ),
        encoding="utf-8",
    )
    cursor_path = tmp_path / "cursor.json"
    now = datetime(2026, 11, 30, 15, 0, 0, tzinfo=UTC)

    state1, ok1 = BUILDER.advance_marketing_cursor(
        waitlist_db, BUILDER.load_cursor(cursor_path), now
    )
    assert ok1 is True
    assert state1["lastEventId"] == 3
    assert state1["lastSubscriberId"] == 1
    assert "raw-visitor-secret-1" not in json.dumps(state1)

    report1 = BUILDER.build_report(
        marketing_state=state1,
        marketing_ok=ok1,
        fleet=BUILDER.read_json_optional(fleet_path),
        push_gauges=BUILDER.read_json_optional(gauges_path),
        now=now,
    )
    assert report1["schemaVersion"] == 2
    assert report1["overview"] == {
        "websiteViews": 2,
        "waitlistSubscribers": 1,
        "newWaitlistSubscribers": 1,
        "registeredProfiles": 15,
        "registeredDevices": 25,
        "pendingDeliveries": 0,
    }
    assert report1["operations"] == {
        "uniqueBrowsers": 1,
        "waitlistClicks": 1,
        "signupErrors": 0,
        "queuedPush": 3,
        "retryPush": 1,
        "oldestDeliverySeconds": None,
    }
    assert len(report1["days"]) == 30
    assert report1["days"][-1] == {
        "date": "2026-11-30",
        "websiteViews": 1,
        "signups": 1,
    }

    # Append 1 new event and verify incremental advance only processes the new row.
    db = sqlite3.connect(waitlist_db)
    db.execute(
        "INSERT INTO events (event, created_at, visitor_id, utm_source) VALUES (?, ?, ?, ?)",
        ("page_view", "2026-11-30T14:55:00Z", "raw-visitor-secret-2", "reddit"),
    )
    db.commit()
    db.close()

    state2, ok2 = BUILDER.advance_marketing_cursor(waitlist_db, state1, now)
    assert ok2 is True
    assert state2["lastEventId"] == 4
    report2 = BUILDER.build_report(
        marketing_state=state2,
        marketing_ok=ok2,
        fleet=BUILDER.read_json_optional(fleet_path),
        push_gauges=BUILDER.read_json_optional(gauges_path),
        now=now,
    )
    assert report2["overview"]["websiteViews"] == 3
    assert report2["operations"]["uniqueBrowsers"] == 2
    assert {s["source"] for s in report2["sources"]} == {
        "Direct",
        "Instagram",
        "Reddit",
    }


def test_visitor_cap_bounds_cursor_size(tmp_path, monkeypatch):
    monkeypatch.setattr(BUILDER, "MAX_VISITORS_PER_DAY", 3)
    waitlist_db = tmp_path / "waitlist.sqlite3"
    _seed_waitlist_db(waitlist_db)
    db = sqlite3.connect(waitlist_db)
    for idx in range(10):
        db.execute(
            "INSERT INTO events (event, created_at, visitor_id, utm_source) VALUES (?, ?, ?, ?)",
            ("page_view", "2026-11-30T12:00:00Z", f"bot-visitor-{idx}", ""),
        )
    db.commit()
    db.close()

    now = datetime(2026, 11, 30, 15, 0, 0, tzinfo=UTC)
    state, ok = BUILDER.advance_marketing_cursor(
        waitlist_db, BUILDER._empty_cursor(), now
    )
    assert ok is True
    assert state["days"]["2026-11-30"]["websiteViews"] == 11
    assert len(state["days"]["2026-11-30"]["visitors"]) == 3
