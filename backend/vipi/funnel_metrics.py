"""Privacy-safe aggregate funnel metrics for Vipi Studio and launch calibration.

Produces strictly content-free, PII-free integer aggregates over accounts,
invitations, delivery queues, off-host media state, and funding survey choices.
Never emits message bodies, usernames, user IDs, tokens, or contact graphs.
"""

import argparse
import asyncio
from datetime import UTC, datetime, timedelta
import json
import os
from pathlib import Path
import tempfile

from sqlalchemy import func, inspect, select

from .config import Settings
from .db import (
    Database,
    Device,
    FriendInvitation,
    MediaBlob,
    MediaCleanup,
    PendingMessage,
    SurveyDecision,
    User,
)

SURVEY_CHOICES = ("yes", "maybe", "no", "skip")


async def _has_table(session, tablename: str) -> bool:
    conn = await session.connection()
    return await conn.run_sync(lambda sync: inspect(sync).has_table(tablename))


async def collect_funnel_snapshot(session, now: datetime | None = None) -> dict:
    """Return content-free aggregate counters as of `now` (UTC)."""
    ts = (now or datetime.now(UTC)).astimezone(UTC)
    day_ago = ts - timedelta(hours=24)
    week_ago = ts - timedelta(days=7)

    total_users = int(
        await session.scalar(
            select(func.count())
            .select_from(User)
            .where(User.deleted.is_(False), User.suspended.is_(False))
        )
        or 0
    )
    new_users_24h = int(
        await session.scalar(
            select(func.count())
            .select_from(User)
            .where(User.deleted.is_(False), User.created_at >= day_ago)
        )
        or 0
    )
    new_users_7d = int(
        await session.scalar(
            select(func.count())
            .select_from(User)
            .where(User.deleted.is_(False), User.created_at >= week_ago)
        )
        or 0
    )
    active_devices = int(
        await session.scalar(
            select(func.count()).select_from(Device).where(Device.active.is_(True))
        )
        or 0
    )

    invitations = {
        "active_drafts_pending_activation": 0,
        "active_drafts_waiting_for_inviter": 0,
        "active_unclaimed": 0,
        "active_claimed": 0,
    }
    if await _has_table(session, FriendInvitation.__tablename__):
        invitations["active_drafts_pending_activation"] = int(
            await session.scalar(
                select(func.count())
                .select_from(FriendInvitation)
                .where(
                    FriendInvitation.expires_at > ts,
                    FriendInvitation.inviter_id.is_(None),
                    FriendInvitation.claimed_by.is_(None),
                )
            )
            or 0
        )
        invitations["active_drafts_waiting_for_inviter"] = int(
            await session.scalar(
                select(func.count())
                .select_from(FriendInvitation)
                .where(
                    FriendInvitation.expires_at > ts,
                    FriendInvitation.inviter_id.is_(None),
                    FriendInvitation.claimed_by.is_not(None),
                )
            )
            or 0
        )
        invitations["active_unclaimed"] = int(
            await session.scalar(
                select(func.count())
                .select_from(FriendInvitation)
                .where(
                    FriendInvitation.expires_at > ts,
                    FriendInvitation.inviter_id.is_not(None),
                    FriendInvitation.claimed_by.is_(None),
                )
            )
            or 0
        )
        invitations["active_claimed"] = int(
            await session.scalar(
                select(func.count())
                .select_from(FriendInvitation)
                .where(
                    FriendInvitation.expires_at > ts,
                    FriendInvitation.inviter_id.is_not(None),
                    FriendInvitation.claimed_by.is_not(None),
                )
            )
            or 0
        )

    pending_messages = int(
        await session.scalar(
            select(func.count())
            .select_from(PendingMessage)
            .where(PendingMessage.expires_at > ts)
        )
        or 0
    )
    active_senders_24h = int(
        await session.scalar(
            select(func.count(func.distinct(PendingMessage.sender_id))).where(
                PendingMessage.created_at >= day_ago
            )
        )
        or 0
    )
    active_recipients_24h = int(
        await session.scalar(
            select(func.count(func.distinct(PendingMessage.recipient_id))).where(
                PendingMessage.created_at >= day_ago
            )
        )
        or 0
    )

    media = {
        "uploading_blobs": 0,
        "ready_blobs": 0,
        "total_ciphertext_bytes": 0,
        "cleanup_backlog": 0,
    }
    if await _has_table(session, MediaBlob.__tablename__):
        media["uploading_blobs"] = int(
            await session.scalar(
                select(func.count())
                .select_from(MediaBlob)
                .where(MediaBlob.expires_at > ts, MediaBlob.state == "uploading")
            )
            or 0
        )
        media["ready_blobs"] = int(
            await session.scalar(
                select(func.count())
                .select_from(MediaBlob)
                .where(MediaBlob.expires_at > ts, MediaBlob.state == "ready")
            )
            or 0
        )
        media["total_ciphertext_bytes"] = int(
            await session.scalar(
                select(func.coalesce(func.sum(MediaBlob.ciphertext_bytes), 0)).where(
                    MediaBlob.expires_at > ts,
                    MediaBlob.state.in_(["uploading", "ready"]),
                )
            )
            or 0
        )
    if await _has_table(session, MediaCleanup.__tablename__):
        media["cleanup_backlog"] = int(
            await session.scalar(select(func.count()).select_from(MediaCleanup)) or 0
        )

    survey = {choice: 0 for choice in SURVEY_CHOICES}
    if await _has_table(session, SurveyDecision.__tablename__):
        rows = (
            await session.execute(
                select(SurveyDecision.choice, func.count()).group_by(
                    SurveyDecision.choice
                )
            )
        ).all()
        for choice, count in rows:
            if choice in survey:
                survey[choice] = int(count)

    return {
        "schemaVersion": 1,
        "generatedAt": ts.isoformat(timespec="seconds").replace("+00:00", "Z"),
        "accounts": {
            "total_active_users": total_users,
            "new_users_24h": new_users_24h,
            "new_users_7d": new_users_7d,
            "active_devices": active_devices,
        },
        "invitations": invitations,
        "delivery": {
            "pending_messages": pending_messages,
            "distinct_pending_senders_24h": active_senders_24h,
            "distinct_pending_recipients_24h": active_recipients_24h,
        },
        "media": media,
        "funding_survey": survey,
    }


def write_snapshot_atomic(path: Path, snapshot: dict) -> None:
    payload = json.dumps(snapshot, separators=(",", ":")).encode("utf-8")
    path.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(dir=path.parent, delete=False) as tmp:
        tmp.write(payload)
        tmp.flush()
        os.fsync(tmp.fileno())
        os.fchmod(tmp.fileno(), 0o644)
        tmp_name = tmp.name
    os.replace(tmp_name, path)


async def _run(output: str | None) -> None:
    settings = Settings()
    db = Database(settings.database_url)
    try:
        async with db.sessions() as session:
            snapshot = await collect_funnel_snapshot(session)
    finally:
        await db.close()
    if output:
        write_snapshot_atomic(Path(output), snapshot)
    else:
        print(json.dumps(snapshot, indent=2))


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        description="Emit privacy-safe Vipi aggregate funnel metrics."
    )
    parser.add_argument(
        "--output",
        help="Write JSON atomically to this path instead of stdout.",
    )
    args = parser.parse_args(argv)
    asyncio.run(_run(args.output))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
