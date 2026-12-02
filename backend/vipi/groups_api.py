"""Disabled-by-default Groups API, separate from launch chat admission."""

import base64
import binascii
from typing import Annotated, Literal
from uuid import UUID

from fastapi import APIRouter, Depends, Request
from pydantic import AwareDatetime, BaseModel, ConfigDict, Field, model_validator
from sqlalchemy import select
from sqlalchemy.exc import IntegrityError

from .db import User

from . import groups
from .delivery import DeliveryError, Envelope


def decode_optional_bytes(value: str | None, *, code: str = "invalid_group_title") -> bytes | None:
    if value is None:
        return None
    try:
        return base64.b64decode(value, validate=True)
    except (ValueError, binascii.Error):
        raise DeliveryError(code) from None


class Input(BaseModel):
    model_config = ConfigDict(extra="forbid")


class CreateInput(Input):
    id: UUID
    title: str | None = Field(default=None, min_length=1, max_length=80)
    encrypted_title: str | None = Field(
        default=None, min_length=36, max_length=4096, repr=False
    )

    @model_validator(mode="after")
    def require_title_variant(self):
        if (self.title is not None) == (self.encrypted_title is not None):
            raise ValueError("Provide exactly one of title or encrypted_title")
        return self


class CipherInput(Input):
    id: UUID
    recipient_id: UUID
    recipient_device_id: UUID
    cipher_type: Literal[2, 3, 4]
    ciphertext: str = Field(min_length=44, max_length=87384, repr=False)


class MessageInput(Input):
    id: UUID
    epoch: int = Field(ge=1)
    created_at: AwareDatetime
    envelopes: list[CipherInput] = Field(max_length=16)


class ChatMessageInput(MessageInput):
    required_chat_features_version: int = Field(default=0, strict=True, ge=0, le=1)


class ControlInput(MessageInput):
    invited_user_id: UUID | None = None


class MutationInput(Input):
    request_id: UUID
    expected_epoch: int = Field(ge=1)
    control: MessageInput | None = None


class RenameInput(MutationInput):
    title: str | None = Field(default=None, min_length=1, max_length=80)
    encrypted_title: str | None = Field(
        default=None, min_length=36, max_length=4096, repr=False
    )

    @model_validator(mode="after")
    def require_title_variant(self):
        if (self.title is not None) == (self.encrypted_title is not None):
            raise ValueError("Provide exactly one of title or encrypted_title")
        return self


class InviteInput(MutationInput):
    user_id: UUID
    encrypted_title: str | None = Field(
        default=None, min_length=36, max_length=87_384, repr=False
    )


class RoleInput(MutationInput):
    role: Literal["owner", "admin", "member"]


class CancelOperationInput(Input):
    action: Literal[
        "rename",
        "invite",
        "accept",
        "decline",
        "cancel-invite",
        "role",
        "remove",
        "leave",
        "control",
    ]
    expected_epoch: int = Field(ge=1)
    original_device_id: UUID
    target_id: UUID | None = None
    title: str | None = Field(default=None, min_length=1, max_length=80)
    encrypted_title: str | None = Field(
        default=None, min_length=36, max_length=87_384, repr=False
    )
    role: Literal["owner", "admin", "member"] | None = None
    invite_id: UUID | None = None
    control: ControlInput | None = None


def install(app, settings, db, now, principal, user_for, phone_for, rate):
    async def enabled():
        if not settings.groups_enabled:
            raise DeliveryError("groups_not_available", 404)

    def require_group_account(user_id):
        if settings.group_protocol_for(str(user_id)) is None:
            raise DeliveryError("groups_not_available", 404)

    async def group_user_for(session, p):
        user = await user_for(session, p)
        require_group_account(user.id)
        return user

    def check_recipients(message):
        for envelope in message.envelopes:
            require_group_account(envelope.recipient_id)

    router = APIRouter(prefix="/v1/groups", dependencies=[Depends(enabled)])

    @router.get("")
    async def listing(request: Request, p=Depends(principal)):
        await rate(p, "groups-list", 60)
        async with db.sessions.begin() as session:
            user = await group_user_for(session, p)
            await session.execute(
                select(User)
                .where(User.id == user.id)
                .with_for_update()
                .execution_options(populate_existing=True)
            )
            user = await group_user_for(session, p)
            await phone_for(session, request, user)
            return await groups.list_groups(
                session,
                user.id,
                now=now(),
                chat_features_enabled=settings.chat_features_enabled,
                service_secret=settings.service_secret,
            )

    @router.post("")
    async def create(body: CreateInput, request: Request, p=Depends(principal)):
        await rate(p, "groups-create", 10)
        try:
            async with db.sessions.begin() as session:
                user = await group_user_for(session, p)
                await phone_for(session, request, user)
                result = await groups.create(
                    session,
                    actor_id=user.id,
                    group_id=str(body.id),
                    title=body.title,
                    encrypted_title=decode_optional_bytes(body.encrypted_title),
                    now=now(),
                    service_secret=settings.service_secret,
                )
                await group_user_for(session, p)
                await phone_for(session, request, user)
                return result
        except IntegrityError:
            raise DeliveryError("group_request_conflict", 409) from None

    @router.get("/{group_id}")
    async def detail(group_id: UUID, request: Request, p=Depends(principal)):
        await rate(p, "groups-detail", 120)
        async with db.sessions.begin() as session:
            user = await group_user_for(session, p)
            await phone_for(session, request, user)
            group, roster, _ = await groups.lock_group(session, str(group_id), user.id)
            groups.member_for(roster, user.id)
            await group_user_for(session, p)
            await phone_for(session, request, user)
            return await groups.snapshot(
                session,
                group,
                roster,
                actor_id=user.id,
                capability_time=now() if settings.chat_features_enabled else None,
                service_secret=settings.service_secret,
            )

    async def mutation(group_id, body, request, p, action, **extra):
        await rate(p, "groups-mutate", 60)
        try:
            async with db.sessions.begin() as session:
                user = await group_user_for(session, p)
                device = await phone_for(session, request, user)
                if action == "invite":
                    require_group_account(extra["target_id"])
                control = None
                if body.control is not None:
                    check_recipients(body.control)
                    try:
                        envelopes = tuple(
                            Envelope(
                                str(e.id),
                                user.id,
                                device.id,
                                str(e.recipient_id),
                                str(e.recipient_device_id),
                                body.control.created_at,
                                base64.b64decode(e.ciphertext, validate=True),
                                e.cipher_type,
                            )
                            for e in body.control.envelopes
                        )
                    except (ValueError, binascii.Error):
                        raise DeliveryError("invalid_ciphertext") from None
                    control = groups.Fanout(
                        str(body.control.id),
                        body.control.epoch,
                        body.control.created_at,
                        envelopes,
                        "control",
                    )
                result = await groups.mutate(
                    session,
                    group_id=str(group_id),
                    actor_id=user.id,
                    request_id=str(body.request_id),
                    expected_epoch=body.expected_epoch,
                    action=action,
                    now=now(),
                    control=control,
                    device_id=device.id,
                    max_bytes=settings.max_message_bytes,
                    max_pending=settings.max_pending_per_recipient,
                    service_secret=settings.service_secret,
                    **extra,
                )
                await group_user_for(session, p)
                await phone_for(session, request, user)
                return result
        except IntegrityError:
            raise DeliveryError("group_request_conflict", 409) from None

    @router.post("/{group_id}/operations/{request_id}/cancel")
    async def cancel_operation(
        group_id: UUID,
        request_id: UUID,
        body: CancelOperationInput,
        request: Request,
        p=Depends(principal),
    ):
        await rate(p, "groups-cancel-operation", 30)
        try:
            async with db.sessions.begin() as session:
                user = await group_user_for(session, p)
                device = await phone_for(session, request, user)
                control = None
                if body.control is not None:
                    try:
                        envelopes = tuple(
                            Envelope(
                                str(e.id),
                                user.id,
                                str(body.original_device_id),
                                str(e.recipient_id),
                                str(e.recipient_device_id),
                                body.control.created_at,
                                base64.b64decode(e.ciphertext, validate=True),
                                e.cipher_type,
                            )
                            for e in body.control.envelopes
                        )
                    except (ValueError, binascii.Error):
                        raise DeliveryError("invalid_ciphertext") from None
                    control = groups.Fanout(
                        str(body.control.id),
                        body.control.epoch,
                        body.control.created_at,
                        envelopes,
                        "control",
                        str(body.control.invited_user_id)
                        if body.control.invited_user_id
                        else None,
                    )
                result = await groups.cancel_operation(
                    session,
                    group_id=str(group_id),
                    actor_id=user.id,
                    request_id=str(request_id),
                    action=body.action,
                    expected_epoch=body.expected_epoch,
                    original_device_id=str(body.original_device_id),
                    device_id=device.id,
                    now=now(),
                    target_id=str(body.target_id) if body.target_id else None,
                    title=body.title,
                    encrypted_title=decode_optional_bytes(
                        body.encrypted_title, code="invalid_group_operation_descriptor"
                    ),
                    role=body.role,
                    invite_id=str(body.invite_id) if body.invite_id else None,
                    control=control,
                )
                await group_user_for(session, p)
                await phone_for(session, request, user)
                return result
        except IntegrityError:
            raise DeliveryError("group_request_conflict", 409) from None

    @router.patch("/{group_id}")
    async def rename(
        group_id: UUID, body: RenameInput, request: Request, p=Depends(principal)
    ):
        return await mutation(
            group_id,
            body,
            request,
            p,
            "rename",
            title=body.title,
            encrypted_title=decode_optional_bytes(body.encrypted_title),
        )

    @router.post("/{group_id}/invitations")
    async def invite(
        group_id: UUID, body: InviteInput, request: Request, p=Depends(principal)
    ):
        return await mutation(
            group_id,
            body,
            request,
            p,
            "invite",
            target_id=str(body.user_id),
            encrypted_title=decode_optional_bytes(
                body.encrypted_title, code="invalid_ciphertext"
            ),
        )

    @router.post("/{group_id}/invitations/{invite_id}/accept")
    async def accept_invite(
        group_id: UUID,
        invite_id: UUID,
        body: MutationInput,
        request: Request,
        p=Depends(principal),
    ):
        return await mutation(
            group_id, body, request, p, "accept", invite_id=str(invite_id)
        )

    @router.post("/{group_id}/invitations/{invite_id}/decline")
    async def decline_invite(
        group_id: UUID,
        invite_id: UUID,
        body: MutationInput,
        request: Request,
        p=Depends(principal),
    ):
        return await mutation(
            group_id, body, request, p, "decline", invite_id=str(invite_id)
        )

    @router.delete("/{group_id}/invitations/{invite_id}")
    async def cancel_invite(
        group_id: UUID,
        invite_id: UUID,
        body: MutationInput,
        request: Request,
        p=Depends(principal),
    ):
        return await mutation(
            group_id, body, request, p, "cancel-invite", invite_id=str(invite_id)
        )

    @router.patch("/{group_id}/members/{user_id}")
    async def role(
        group_id: UUID,
        user_id: UUID,
        body: RoleInput,
        request: Request,
        p=Depends(principal),
    ):
        return await mutation(
            group_id, body, request, p, "role", target_id=str(user_id), role=body.role
        )

    @router.delete("/{group_id}/members/{user_id}")
    async def remove(
        group_id: UUID,
        user_id: UUID,
        body: MutationInput,
        request: Request,
        p=Depends(principal),
    ):
        return await mutation(
            group_id, body, request, p, "remove", target_id=str(user_id)
        )

    @router.post("/{group_id}/leave")
    async def leave(
        group_id: UUID, body: MutationInput, request: Request, p=Depends(principal)
    ):
        return await mutation(group_id, body, request, p, "leave")

    async def fanout(group_id, body, request, p, *, kind="message"):
        await rate(p, "groups-send", 120)
        try:
            decoded = [
                base64.b64decode(e.ciphertext, validate=True) for e in body.envelopes
            ]
        except (ValueError, binascii.Error):
            raise DeliveryError("invalid_ciphertext") from None
        try:
            async with db.sessions.begin() as session:
                user = await group_user_for(session, p)
                device = await phone_for(session, request, user)
                check_recipients(body)
                if isinstance(body, ControlInput) and body.invited_user_id is not None:
                    require_group_account(body.invited_user_id)
                envelopes = tuple(
                    Envelope(
                        str(e.id),
                        user.id,
                        device.id,
                        str(e.recipient_id),
                        str(e.recipient_device_id),
                        body.created_at,
                        raw,
                        e.cipher_type,
                    )
                    for e, raw in zip(body.envelopes, decoded, strict=True)
                )
                result = await groups.send(
                    session,
                    group_id=str(group_id),
                    actor_id=user.id,
                    device_id=device.id,
                    fanout=groups.Fanout(
                        str(body.id),
                        body.epoch,
                        body.created_at,
                        envelopes,
                        kind,
                        str(body.invited_user_id)
                        if isinstance(body, ControlInput) and body.invited_user_id
                        else None,
                        body.required_chat_features_version
                        if isinstance(body, ChatMessageInput)
                        else 0,
                    ),
                    now=now(),
                    chat_features_enabled=settings.chat_features_enabled,
                    max_bytes=settings.max_message_bytes,
                    max_pending=settings.max_pending_per_recipient,
                    service_secret=settings.service_secret,
                )
                await group_user_for(session, p)
                await phone_for(session, request, user)
                return result
        except IntegrityError:
            raise DeliveryError("group_request_conflict", 409) from None

    @router.post("/{group_id}/messages")
    async def send(
        group_id: UUID, body: ChatMessageInput, request: Request, p=Depends(principal)
    ):
        return await fanout(group_id, body, request, p)

    @router.post("/{group_id}/controls")
    async def control(
        group_id: UUID, body: ControlInput, request: Request, p=Depends(principal)
    ):
        return await fanout(group_id, body, request, p, kind="control")

    app.include_router(router)
