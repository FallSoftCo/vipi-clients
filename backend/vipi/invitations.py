"""Expiring invitation capabilities. Only authenticated claims resolve a profile."""

from datetime import timedelta
import hashlib
import hmac
from ipaddress import ip_address
import re
import secrets
from typing import Annotated

from fastapi import Depends, Request
from pydantic import Field, SecretStr
from sqlalchemy import delete, inspect, or_, select, text, update
from starlette.responses import JSONResponse

from .api_inputs import Input
from .auth import Principal
from .db import Block, FriendInvitation, User
from .delivery import DeliveryError
from .global_deletion import provision_blocked
from .rates import consume


SEALED_METADATA_HEAD = "20261201_01"
INVITATION_HEAD = "20261129_01"
PRE_INVITATION_HEAD = "20261126_01"
INVITATION_LIFETIME = timedelta(days=7)
DRAFT_LIFETIME = timedelta(days=3)
JOIN_ORIGIN = "https://api.mambovipi.app/invite/join/"
TOKEN = re.compile(r"[a-zA-Z0-9_-]{43}")


def ready_for_schema(revisions, *, invitations_enabled):
    return revisions in ([SEALED_METADATA_HEAD], [INVITATION_HEAD]) or (
        not invitations_enabled and revisions == [PRE_INVITATION_HEAD]
    )


class ClaimInvitation(Input):
    token: SecretStr = Field(repr=False)


class ActivateInvitation(ClaimInvitation):
    owner_secret: SecretStr = Field(repr=False)


def token_hash(value):
    if not TOKEN.fullmatch(value):
        raise DeliveryError("invite_unavailable", 404)
    return hashlib.sha256(value.encode("ascii")).hexdigest()


async def purge_invitations(session, *conditions):
    # Cleanup also runs on the predecessor schema. Restores never resurrect
    # capabilities, and cleanup must work with issuance switched off.
    conn = await session.connection()
    if await conn.run_sync(
        lambda sync: inspect(sync).has_table(FriendInvitation.__tablename__)
    ):
        await session.execute(delete(FriendInvitation).where(*conditions))


async def expire_invitations(session, now):
    await purge_invitations(session, FriendInvitation.expires_at <= now)


def install(app, settings, db, principal, user_for, profile, rate, now):
    def require_enabled():
        if not settings.invitations_enabled:
            raise DeliveryError("invitations_unavailable", 503)

    async def authorise_request(p, scope, limit):
        require_enabled()
        await rate(p, scope, limit)

    async def check_schema(session):
        if (
            await session.scalars(text("SELECT version_num FROM alembic_version"))
        ).all() not in ([SEALED_METADATA_HEAD], [INVITATION_HEAD]):
            raise DeliveryError("invitations_unavailable", 503)

    def unavailable():
        return DeliveryError("invite_unavailable", 404)

    def private(payload, status=200):
        return JSONResponse(
            payload, status_code=status, headers={"Cache-Control": "private, no-store"}
        )

    async def locked_user(session, p):
        await session.execute(
            select(User.id).where(User.subject == p.subject).with_for_update()
        )
        return await user_for(session, p)

    @app.post("/v1/invitations/draft")
    async def draft_invitation(request: Request):
        require_enabled()
        if await request.body():
            raise DeliveryError("invalid_request", 422)
        try:
            address = ip_address(request.client.host)
        except (AttributeError, ValueError):
            # All requests from non-IP transports share one budget.
            network = "unknown"
        else:
            network = str(int(address) >> 64) if address.version == 6 else str(address)
        key = hmac.digest(
            settings.service_secret.encode(),
            ("invitation-draft:" + network).encode(),
            "sha256",
        ).hex()
        token = secrets.token_urlsafe(32)
        owner_secret = secrets.token_urlsafe(32)
        issued = now()
        expires = issued + DRAFT_LIFETIME
        async with db.sessions.begin() as session:
            await check_schema(session)
            # Take the global window first so any rejected transaction cannot
            # add an unbounded cardinality of per-network window rows.
            for subject, limit in (("shared", 30), (key, 4)):
                await consume(
                    session,
                    subject=subject,
                    scope="invitation-draft",
                    now=issued.timestamp(),
                    limit=limit,
                )
            session.add(
                FriendInvitation(
                    token_hash=token_hash(token),
                    owner_hash=token_hash(owner_secret),
                    expires_at=expires,
                )
            )
        return private(
            {
                "url": JOIN_ORIGIN + token,
                "owner_secret": owner_secret,
                "expires_at": expires.isoformat(),
            }
        )

    @app.post("/v1/invitations/activate")
    async def activate_invitation(
        body: ActivateInvitation,
        p: Annotated[Principal, Depends(principal)],
    ):
        await authorise_request(p, "invitation-activate", 20)
        digest = token_hash(body.token.get_secret_value())
        owner = token_hash(body.owner_secret.get_secret_value())
        async with db.sessions.begin() as session:
            await check_schema(session)
            sender = await locked_user(session, p)
            row = (
                await session.execute(
                    select(FriendInvitation)
                    .where(
                        FriendInvitation.token_hash == digest,
                        FriendInvitation.expires_at > now(),
                    )
                    .with_for_update()
                )
            ).scalar_one_or_none()
            if (
                row is None
                or row.owner_hash is None
                or not hmac.compare_digest(row.owner_hash, owner)
                or row.inviter_id not in (None, sender.id)
            ):
                raise unavailable()
            row.inviter_id = sender.id
            if row.claimed_by == sender.id:
                row.claimed_by = None
        return private({"activated": True})

    @app.post("/v1/invitations")
    async def create_invitation(
        request: Request, p: Annotated[Principal, Depends(principal)]
    ):
        if await request.body():
            raise DeliveryError("invalid_request", 422)
        await authorise_request(p, "invitation-create", 10)
        async with db.sessions.begin() as session:
            await check_schema(session)
            # Serialize account erasure and suspension with issuance.
            sender = await locked_user(session, p)
            token = secrets.token_urlsafe(32)
            expires_at = now() + INVITATION_LIFETIME
            session.add(
                FriendInvitation(
                    token_hash=token_hash(token),
                    inviter_id=sender.id,
                    expires_at=expires_at,
                )
            )
        return private(
            {"url": JOIN_ORIGIN + token, "expires_at": expires_at.isoformat()}
        )

    @app.post("/v1/invitations/claim")
    async def claim_invitation(
        body: ClaimInvitation, p: Annotated[Principal, Depends(principal)]
    ):
        await authorise_request(p, "invitation-claim", 30)
        async with db.sessions.begin() as session:
            await check_schema(session)
            recipient = await user_for(session, p)
            digest = token_hash(body.token.get_secret_value())
            invitation = (
                await session.execute(
                    select(
                        FriendInvitation.inviter_id, FriendInvitation.owner_hash
                    ).where(
                        FriendInvitation.token_hash == digest,
                        FriendInvitation.expires_at > now(),
                    )
                )
            ).one_or_none()
            if invitation is None:
                raise unavailable()
            sender_id, owner_hash = invitation
            if sender_id is None and owner_hash is not None:
                # A recipient may reserve an actual draft while the inviter is
                # still signed out. One user can reserve it, and no profile is
                # returned until the normal two-account authorization passes.
                recipient = await locked_user(session, p)
                row = (
                    await session.execute(
                        select(FriendInvitation)
                        .where(
                            FriendInvitation.token_hash == digest,
                            FriendInvitation.expires_at > now(),
                        )
                        .with_for_update()
                    )
                ).scalar_one_or_none()
                if row is None or row.claimed_by not in (None, recipient.id):
                    raise unavailable()
                if row.inviter_id is None:
                    row.claimed_by = recipient.id
                # Concurrent activation may have added an inviter after the
                # first read. Retry outside this lock order to enforce both
                # accounts' current block and deletion state.
                return private({"status": "awaiting_inviter"}, 202)
            if sender_id is None or sender_id == recipient.id:
                raise unavailable()
            # Same user-lock order as blocking. Lock users BEFORE the invitation
            # to avoid a cycle with deletion's FK cascade; refresh cached state.
            original_recipient_id = recipient.id
            pair = (
                await session.scalars(
                    select(User)
                    .where(User.id.in_((sender_id, recipient.id)))
                    .order_by(User.id)
                    .with_for_update()
                    .execution_options(populate_existing=True)
                )
            ).all()
            recipient = await user_for(session, p)
            if recipient.id != original_recipient_id:
                raise unavailable()
            sender = next((user for user in pair if user.id == sender_id), None)
            if (
                sender is None
                or sender.deleted
                or sender.suspended
                or await provision_blocked(
                    session, sender.subject, settings.service_secret
                )
                or await Block.exists_between(session, sender_id, recipient.id)
            ):
                raise unavailable()
            claimed = await session.scalar(
                update(FriendInvitation)
                .where(
                    FriendInvitation.token_hash == digest,
                    FriendInvitation.expires_at > now(),
                    or_(
                        FriendInvitation.claimed_by.is_(None),
                        FriendInvitation.claimed_by == recipient.id,
                    ),
                )
                .values(claimed_by=recipient.id)
                .returning(FriendInvitation.inviter_id)
            )
            if claimed is None:
                raise unavailable()
            inviter = profile(sender)
        return private({"inviter": inviter})
