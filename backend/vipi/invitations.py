"""Expiring invitation capabilities. Only authenticated claims resolve a profile."""

from datetime import timedelta
import hashlib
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


INVITATION_HEAD = "20261129_01"
PRE_INVITATION_HEAD = "20261126_01"
INVITATION_LIFETIME = timedelta(days=7)
JOIN_ORIGIN = "https://api.mambovipi.app/invite/join/"
TOKEN = re.compile(r"[a-zA-Z0-9_-]{43}")


class ClaimInvitation(Input):
    token: SecretStr = Field(repr=False)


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
    async def authorise_request(p, scope, limit):
        if not settings.invitations_enabled:
            raise DeliveryError("invitations_unavailable", 503)
        await rate(p, scope, limit)

    async def check_schema(session):
        if (
            await session.scalars(text("SELECT version_num FROM alembic_version"))
        ).all() != [INVITATION_HEAD]:
            raise DeliveryError("invitations_unavailable", 503)

    def unavailable():
        return DeliveryError("invite_unavailable", 404)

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
            await session.execute(
                select(User.id).where(User.subject == p.subject).with_for_update()
            )
            sender = await user_for(session, p)
            token = secrets.token_urlsafe(32)
            expires_at = now() + INVITATION_LIFETIME
            session.add(
                FriendInvitation(
                    token_hash=hashlib.sha256(token.encode("ascii")).hexdigest(),
                    inviter_id=sender.id,
                    expires_at=expires_at,
                )
            )
        return JSONResponse(
            {"url": JOIN_ORIGIN + token, "expires_at": expires_at.isoformat()},
            headers={"Cache-Control": "private, no-store"},
        )

    @app.post("/v1/invitations/claim")
    async def claim_invitation(
        body: ClaimInvitation, p: Annotated[Principal, Depends(principal)]
    ):
        await authorise_request(p, "invitation-claim", 30)
        async with db.sessions.begin() as session:
            await check_schema(session)
            recipient = await user_for(session, p)
            token = body.token.get_secret_value()
            if not TOKEN.fullmatch(token):
                raise unavailable()
            digest = hashlib.sha256(token.encode("ascii")).hexdigest()
            sender_id = await session.scalar(
                select(FriendInvitation.inviter_id).where(
                    FriendInvitation.token_hash == digest
                )
            )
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
        return JSONResponse(
            {"inviter": inviter}, headers={"Cache-Control": "private, no-store"}
        )
