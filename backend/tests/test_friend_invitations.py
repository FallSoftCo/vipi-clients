"""Friend invitation API contracts on synthetic accounts and a disposable schema."""

import asyncio
from datetime import timedelta
import hashlib
import secrets

import httpx
import pytest
import pytest_asyncio
from sqlalchemy import func, select, text

from conftest import NOW
from test_api import TestVerifier
from vipi.api import create_app
from vipi.config import Settings
from vipi.db import (
    Block,
    FriendInvitation,
    GlobalDeletionHold,
    PendingMessage,
    PushOutbox,
    User,
)
from vipi.eligibility import eligibility_hash
from vipi.invitations import INVITATION_HEAD, JOIN_ORIGIN, TOKEN, expire_invitations


@pytest_asyncio.fixture
async def invitations(db):
    async with db.engine.begin() as conn:
        await conn.execute(
            text("CREATE TABLE alembic_version (version_num VARCHAR(32) PRIMARY KEY)")
        )
        await conn.execute(
            text("INSERT INTO alembic_version VALUES (:head)"),
            {"head": INVITATION_HEAD},
        )
    settings = Settings(
        database_url="sqlite+aiosqlite://",
        workos_client_id="client_fixture",
        workos_issuer="https://api.workos.com",
        service_secret="a" * 43,
        invitations_enabled=True,
    )
    app = create_app(settings, database=db, verifier=TestVerifier(), clock=lambda: NOW)
    async with httpx.AsyncClient(
        transport=httpx.ASGITransport(app=app), base_url="https://vipi.test"
    ) as client:
        yield client


def auth(name):
    return {"Authorization": "Bearer " + name}


async def register(client, name):
    response = await client.put(
        "/v1/me",
        json={"username": "qa_" + name, "display_name": name.title()},
        headers=auth(name),
    )
    assert response.status_code == 200
    return response.json()


async def issue(client):
    response = await client.post("/v1/invitations", headers=auth("alice"))
    assert (
        response.status_code == 200
        and response.headers["Cache-Control"] == "private, no-store"
    )
    assert set(response.json()) == {"url", "expires_at"}
    assert response.json()["expires_at"] == (NOW + timedelta(days=7)).isoformat()
    url = response.json()["url"]
    assert url.startswith(JOIN_ORIGIN)
    token = url.removeprefix(JOIN_ORIGIN)
    assert TOKEN.fullmatch(token)
    return token


async def claim(client, name, token):
    return await client.post(
        "/v1/invitations/claim", headers=auth(name), json={"token": token}
    )


async def test_authenticated_issuance_and_single_account_claim(invitations, db):
    client = invitations
    assert (await client.post("/v1/invitations")).status_code == 401
    assert (await client.post("/v1/invitations", headers=auth("alice"))).json() == {
        "error": "profile_required"
    }
    body = await client.post(
        "/v1/invitations", headers=auth("alice"), json={"recipient": "ignored"}
    )
    assert body.status_code == 422
    alice = await register(client, "alice")
    token = await issue(client)
    digest = hashlib.sha256(token.encode()).hexdigest()
    assert (
        await client.post("/v1/invitations/claim", json={"token": token})
    ).status_code == 401
    assert (await claim(client, "bob", token)).json() == {"error": "profile_required"}
    await register(client, "bob")
    await register(client, "eve")
    for path in ("/invite/join/" + token, "/invite/join/" + secrets.token_urlsafe(32)):
        assert (await client.get(path)).status_code == 200
        assert (await client.head(path)).status_code == 200
    for name, bad in (
        ("alice", token),
        ("bob", "!!!"),
        ("eve", secrets.token_urlsafe(32)),
    ):
        result = await claim(client, name, bad)
        assert result.status_code == 404 and result.json() == {
            "error": "invite_unavailable"
        }
    async with db.sessions() as session:
        row = (await session.scalars(select(FriendInvitation))).one()
        assert row.token_hash == digest and row.claimed_by is None
    for _ in range(2):
        result = await claim(client, "bob", token)
        assert result.status_code == 200 and result.json() == {"inviter": alice}
        assert result.headers["Cache-Control"] == "private, no-store"
    assert (await claim(client, "eve", token)).json() == {"error": "invite_unavailable"}
    async with db.sessions() as session:
        for model in (PendingMessage, PushOutbox, Block):
            assert await session.scalar(select(func.count()).select_from(model)) == 0


@pytest.mark.parametrize(("blocker", "blocked"), (("alice", "bob"), ("bob", "alice")))
async def test_both_block_directions_unavailable_even_for_retries(
    invitations, db, blocker, blocked
):
    client = invitations
    ids = {name: (await register(client, name))["id"] for name in ("alice", "bob")}
    token = await issue(client)
    assert (await claim(client, "bob", token)).status_code == 200
    async with db.sessions.begin() as session:
        session.add(Block(blocker_id=ids[blocker], blocked_id=ids[blocked]))
    assert (await claim(client, "bob", token)).json() == {"error": "invite_unavailable"}


@pytest.mark.parametrize("state", ("deleted", "suspended"))
async def test_ineligible_sender_cannot_be_resolved(invitations, db, state):
    alice = await register(invitations, "alice")
    await register(invitations, "bob")
    token = await issue(invitations)
    async with db.sessions.begin() as session:
        user = await session.get(User, alice["id"])
        setattr(user, state, True)
    assert (await claim(invitations, "bob", token)).json() == {
        "error": "invite_unavailable"
    }


async def test_expiry_and_purge(invitations, db):
    await register(invitations, "alice")
    await register(invitations, "bob")
    token = await issue(invitations)
    active = await issue(invitations)
    async with db.sessions.begin() as session:
        row = await session.get(
            FriendInvitation, hashlib.sha256(token.encode()).hexdigest()
        )
        row.expires_at = NOW
    assert (await claim(invitations, "bob", token)).json() == {
        "error": "invite_unavailable"
    }
    async with db.sessions.begin() as session:
        await expire_invitations(session, NOW)
        assert (await session.scalars(select(FriendInvitation.token_hash))).all() == [
            hashlib.sha256(active.encode()).hexdigest()
        ]


@pytest.mark.parametrize("deleted", ("alice", "bob"))
async def test_deleting_either_account_erases_invitation(invitations, db, deleted):
    ids = {
        name: (await register(invitations, name))["id"]
        for name in ("alice", "bob", "eve")
    }
    token = await issue(invitations)
    assert (await claim(invitations, "bob", token)).status_code == 200
    async with db.sessions.begin() as session:
        from vipi.deletion import request_deletion

        await request_deletion(
            session,
            subject="user_qa_" + deleted,
            account_id=ids[deleted],
            receipt_secret=secrets.token_urlsafe(32),
            service_secret="a" * 43,
            now=NOW,
        )
        await session.flush()
        assert (
            await session.scalar(select(func.count()).select_from(FriendInvitation))
            == 0
        )
    assert (await claim(invitations, "eve", token)).json() == {
        "error": "invite_unavailable"
    }


async def test_parallel_claims_bind_one_recipient(invitations, db):
    if db.engine.dialect.name != "postgresql":
        pytest.skip("Production transaction concurrency")
    alice = await register(invitations, "alice")
    await register(invitations, "bob")
    await register(invitations, "eve")
    token = await issue(invitations)
    names = ["bob", "eve"] * 6
    results = await asyncio.gather(*(claim(invitations, name, token) for name in names))
    winners = {
        name
        for name, response in zip(names, results, strict=True)
        if response.status_code == 200
    }
    assert len(winners) == 1
    for name, response in zip(names, results, strict=True):
        assert response.json() == (
            {"inviter": alice} if name in winners else {"error": "invite_unavailable"}
        )


async def test_old_schema_does_not_attempt_invitation_table(invitations, db):
    async with db.engine.begin() as conn:
        await conn.execute(text("UPDATE alembic_version SET version_num='20261126_01'"))
        await conn.execute(text("DROP TABLE friend_invitations"))
    for response in (
        await invitations.post("/v1/invitations", headers=auth("alice")),
        await claim(invitations, "bob", secrets.token_urlsafe(32)),
    ):
        assert response.status_code == 503 and response.json() == {
            "error": "invitations_unavailable"
        }
    async with db.sessions.begin() as session:
        await expire_invitations(session, NOW)


async def test_disabled_api_preserves_existing_auth_and_profile_routes(db):
    settings = Settings(
        database_url="sqlite+aiosqlite://",
        workos_client_id="client_fixture",
        workos_issuer="https://api.workos.com",
        service_secret="a" * 43,
    )
    app = create_app(settings, database=db, verifier=TestVerifier(), clock=lambda: NOW)
    async with httpx.AsyncClient(
        transport=httpx.ASGITransport(app=app), base_url="https://vipi.test"
    ) as client:
        assert (await client.post("/v1/invitations")).status_code == 401
        await register(client, "alice")
        assert (await client.get("/v1/me", headers=auth("alice"))).status_code == 200
        result = await client.post("/v1/invitations", headers=auth("alice"))
        assert result.status_code == 503 and result.json() == {
            "error": "invitations_unavailable"
        }
        assert (await claim(client, "alice", "malformed")).status_code == 503


async def test_sender_global_deletion_hold_and_claimant_auth_errors(invitations, db):
    await register(invitations, "alice")
    bob = await register(invitations, "bob")
    token = await issue(invitations)
    async with db.sessions.begin() as s:
        sender_hold = eligibility_hash("user_qa_alice", "a" * 43)
        s.add(GlobalDeletionHold(subject_hash=sender_hold, created_at=NOW))
    denied = await claim(invitations, "bob", token)
    assert denied.status_code == 404 and denied.json() == {
        "error": "invite_unavailable"
    }
    async with db.sessions.begin() as s:
        recipient = await s.get(User, bob["id"])
        recipient.suspended = True
    denied = await claim(invitations, "bob", token)
    assert denied.status_code == 403 and denied.json() == {
        "error": "account_restricted"
    }
    async with db.sessions.begin() as s:
        recipient = await s.get(User, bob["id"])
        recipient.suspended = False
        recipient.minimum_auth_time = int(NOW.timestamp()) + 1
    denied = await claim(invitations, "bob", token)
    assert denied.status_code == 401 and denied.json() == {
        "error": "recent_sign_in_required"
    }
    async with db.sessions() as s:
        assert (await s.scalars(select(FriendInvitation.claimed_by))).one() is None


async def issue_draft(client):
    response = await client.post("/v1/invitations/draft")
    assert response.status_code == 200, response.json()
    result = response.json()
    return {
        "token": result["url"].removeprefix(JOIN_ORIGIN),
        "owner_secret": result["owner_secret"],
    }


async def activate_draft(client, account, draft):
    return await client.post(
        "/v1/invitations/activate", headers=auth(account), json=draft
    )


async def test_draft_accepts_recipient_and_inviter_in_either_order(invitations, db):
    client = invitations
    first = await issue_draft(client)
    second = await issue_draft(client)
    assert first["token"] != first["owner_secret"]
    assert (await claim(client, "bob", first["token"])).json() == {
        "error": "profile_required"
    }
    assert (await activate_draft(client, "alice", first)).json() == {
        "error": "profile_required"
    }
    await register(client, "bob")
    await register(client, "eve")
    pending = await claim(client, "bob", first["token"])
    assert pending.status_code == 202
    assert pending.json() == {"status": "awaiting_inviter"}
    assert (await claim(client, "eve", first["token"])).status_code == 404
    assert (
        await activate_draft(client, "eve", first | {"owner_secret": first["token"]})
    ).status_code == 404
    alice = await register(client, "alice")
    for draft in (first, second):
        assert (await activate_draft(client, "alice", draft)).json() == {
            "activated": True
        }
        assert (await activate_draft(client, "alice", draft)).json() == {
            "activated": True
        }
        assert (await activate_draft(client, "eve", draft)).status_code == 404
        assert (await claim(client, "alice", draft["token"])).status_code == 404
        final = await claim(client, "bob", draft["token"])
        assert final.status_code == 200 and final.json() == {"inviter": alice}
    async with db.sessions() as session:
        rows = (await session.scalars(select(FriendInvitation))).all()
        assert {row.token_hash for row in rows} == {
            hashlib.sha256(draft["token"].encode()).hexdigest()
            for draft in (first, second)
        }
        assert {row.owner_hash for row in rows} == {
            hashlib.sha256(draft["owner_secret"].encode()).hexdigest()
            for draft in (first, second)
        }
        assert not await session.scalar(
            select(func.count()).select_from(PendingMessage)
        )


async def test_pre_signup_drafts_are_bounded_and_expire(invitations, db):
    client = invitations
    first = await issue_draft(client)
    for _ in range(3):
        await issue_draft(client)
    assert (await client.post("/v1/invitations/draft")).status_code == 429
    assert (
        await client.post("/v1/invitations/draft", json={"key": "unexpected"})
    ).status_code == 422
    await register(client, "alice")
    async with db.sessions.begin() as session:
        await expire_invitations(session, NOW + timedelta(days=3))
    assert (await activate_draft(client, "alice", first)).status_code == 404


async def test_self_reservation_does_not_consume_draft(invitations):
    client = invitations
    draft = await issue_draft(client)
    alice = await register(client, "alice")
    await register(client, "bob")
    assert (await claim(client, "alice", draft["token"])).status_code == 202
    assert (await activate_draft(client, "alice", draft)).status_code == 200
    assert (await claim(client, "bob", draft["token"])).json() == {"inviter": alice}
