"""Tests for privacy-safe aggregate funnel metrics."""

from datetime import timedelta
import json
from uuid import uuid4

from conftest import NOW
from vipi.db import (
    Database,
    Device,
    FriendInvitation,
    MediaBlob,
    MediaCleanup,
    PendingMessage,
    SurveyDecision,
    User,
)
from vipi.funnel_metrics import collect_funnel_snapshot, write_snapshot_atomic


async def test_funnel_snapshot_aggregates_without_pii(tmp_path):
    db = Database(f"sqlite+aiosqlite:///{tmp_path}/funnel.sqlite")
    await db.create_for_test()
    try:
        alice_id = str(uuid4())
        bob_id = str(uuid4())
        old_id = str(uuid4())
        deleted_id = str(uuid4())
        secret_token_hash = "a" * 64

        async with db.sessions.begin() as session:
            session.add_all(
                [
                    User(
                        id=alice_id,
                        subject="sub-alice-secret",
                        username="alice_private",
                        display_name="Alice Private",
                        created_at=NOW - timedelta(hours=2),
                    ),
                    User(
                        id=bob_id,
                        subject="sub-bob-secret",
                        username="bob_private",
                        display_name="Bob Private",
                        created_at=NOW - timedelta(days=3),
                    ),
                    User(
                        id=old_id,
                        subject="sub-old-secret",
                        username="old_user",
                        display_name="Old User",
                        created_at=NOW - timedelta(days=20),
                    ),
                    User(
                        id=deleted_id,
                        subject="sub-del-secret",
                        username="deleted_user",
                        display_name="Deleted User",
                        created_at=NOW - timedelta(hours=1),
                        deleted=True,
                    ),
                ]
            )
            session.add_all(
                [
                    Device(
                        id=str(uuid4()),
                        user_id=alice_id,
                        credential_hash="c" * 64,
                        active=True,
                        created_at=NOW - timedelta(hours=2),
                    ),
                    Device(
                        id=str(uuid4()),
                        user_id=bob_id,
                        credential_hash="d" * 64,
                        active=False,
                        created_at=NOW - timedelta(days=3),
                    ),
                ]
            )
            session.add_all(
                [
                    # Active unactivated draft
                    FriendInvitation(
                        token_hash=secret_token_hash,
                        owner_hash="1" * 64,
                        expires_at=NOW + timedelta(days=2),
                    ),
                    # Draft already reserved by recipient before inviter activated
                    FriendInvitation(
                        token_hash="b" * 64,
                        owner_hash="2" * 64,
                        claimed_by=bob_id,
                        expires_at=NOW + timedelta(days=2),
                    ),
                    # Active activated invitation awaiting claim
                    FriendInvitation(
                        token_hash="e" * 64,
                        inviter_id=alice_id,
                        expires_at=NOW + timedelta(days=5),
                    ),
                    # Claimed invitation
                    FriendInvitation(
                        token_hash="f" * 64,
                        inviter_id=alice_id,
                        claimed_by=bob_id,
                        expires_at=NOW + timedelta(days=5),
                    ),
                    # Expired invitation (must be excluded)
                    FriendInvitation(
                        token_hash="9" * 64,
                        inviter_id=alice_id,
                        expires_at=NOW - timedelta(minutes=1),
                    ),
                ]
            )
            session.add(
                PendingMessage(
                    id=str(uuid4()),
                    sender_id=alice_id,
                    recipient_id=bob_id,
                    sender_device_id=str(uuid4()),
                    recipient_device_id=str(uuid4()),
                    created_at=NOW - timedelta(minutes=10),
                    accepted_at=NOW - timedelta(minutes=10),
                    expires_at=NOW + timedelta(hours=72),
                    ciphertext=b"opaque-bytes",
                    cipher_type=3,
                    fingerprint="0" * 64,
                )
            )
            session.add_all(
                [
                    MediaBlob(
                        id=str(uuid4()),
                        owner_id=alice_id,
                        owner_device_id=str(uuid4()),
                        ciphertext_bytes=4096,
                        ciphertext_sha256="3" * 64,
                        state="ready",
                        created_at=NOW - timedelta(minutes=5),
                        expires_at=NOW + timedelta(hours=72),
                    ),
                    MediaBlob(
                        id=str(uuid4()),
                        owner_id=alice_id,
                        owner_device_id=str(uuid4()),
                        ciphertext_bytes=1024,
                        ciphertext_sha256="4" * 64,
                        state="uploading",
                        created_at=NOW - timedelta(minutes=2),
                        expires_at=NOW + timedelta(hours=72),
                    ),
                    MediaCleanup(blob_id=str(uuid4()), created_at=NOW),
                ]
            )
            session.add_all(
                [
                    SurveyDecision(user_id=alice_id, campaign="launch", choice="yes"),
                    SurveyDecision(user_id=bob_id, campaign="launch", choice="maybe"),
                ]
            )

        async with db.sessions() as session:
            snapshot = await collect_funnel_snapshot(session, now=NOW)

        assert snapshot["accounts"] == {
            "total_active_users": 3,
            "new_users_24h": 1,
            "new_users_7d": 2,
            "active_devices": 1,
        }
        assert snapshot["invitations"] == {
            "active_drafts_pending_activation": 1,
            "active_drafts_waiting_for_inviter": 1,
            "active_unclaimed": 1,
            "active_claimed": 1,
        }
        assert snapshot["delivery"] == {
            "pending_messages": 1,
            "distinct_pending_senders_24h": 1,
            "distinct_pending_recipients_24h": 1,
        }
        assert snapshot["media"] == {
            "uploading_blobs": 1,
            "ready_blobs": 1,
            "total_ciphertext_bytes": 5120,
            "cleanup_backlog": 1,
        }
        assert snapshot["funding_survey"] == {"yes": 1, "maybe": 1, "no": 0, "skip": 0}

        serialized = json.dumps(snapshot)
        for forbidden in (
            alice_id,
            bob_id,
            "alice_private",
            "bob_private",
            "sub-alice-secret",
            secret_token_hash,
            "opaque-bytes",
        ):
            assert forbidden not in serialized

        out_path = tmp_path / "funnel.json"
        write_snapshot_atomic(out_path, snapshot)
        assert json.loads(out_path.read_text()) == snapshot
    finally:
        await db.close()
