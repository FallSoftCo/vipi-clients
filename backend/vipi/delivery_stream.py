"""Opt-in foreground delivery. The database inbox is the replay source."""

import asyncio
import hmac
import json
import logging
import time
from dataclasses import dataclass, field
from uuid import UUID

from pydantic import ValidationError
from sqlalchemy import select

from .accounts import credential_hash
from .api_inputs import SendInput
from .auth import AuthenticationError, Principal
from .chat_events import event_visible
from .db import Device, GlobalDeletionHold, PendingMessage, User
from .delivery import DeliveryError, acknowledge_locked, utc
from .eligibility import eligibility_hash
from .inbox import inbox_message, message_status, pending_query
from .messages_api import accept_message, decode_ciphertext, validate_attachments
from .rates import consume

logger = logging.getLogger(__name__)
MAX_COMMAND_BYTES = 96 * 1024
MAX_CIPHERTEXT_BYTES_PER_FRAME = 64 * 1024
MAX_BATCH = 8
MAX_IN_FLIGHT = 16
ACK_TIMEOUT = 30
AUTH_INTERVAL = 25
AUTH_BATCH = 128


@dataclass(eq=False)
class Connection:
    principal: Principal
    user_id: str
    device_id: str
    credential: str = field(repr=False)
    deletion_hash: str = field(repr=False)
    reads_groups: bool
    reads_chat_features: bool
    queue: object = field(repr=False)
    next_check: float = field(default_factory=lambda: time.monotonic() + AUTH_INTERVAL)
    in_flight: dict[str, float] = field(default_factory=dict)
    has_more: bool = False

    def require_valid_token(self, now):
        if self.principal.expires_at is None or now >= self.principal.expires_at:
            raise AuthenticationError()

    def matches(self, user, device):
        return (
            user.id == self.user_id
            and user.subject == self.principal.subject
            and self.principal.authenticated_at >= user.minimum_auth_time
            and hmac.compare_digest(device.credential_hash, self.credential)
        )


def active_devices():
    return (
        select(User, Device)
        .join(Device, Device.user_id == User.id)
        .where(
            Device.active.is_(True), User.deleted.is_(False), User.suspended.is_(False)
        )
    )


def command_ids(ids):
    if not isinstance(ids, list) or not 1 <= len(ids) <= MAX_BATCH:
        raise ValueError("invalid delivery batch")
    if any(not isinstance(item, str) or str(UUID(item)) != item for item in ids):
        raise ValueError("invalid delivery ID")
    if len(set(ids)) != len(ids):
        raise ValueError("duplicate delivery ID")
    return ids


class DeliveryStreams:
    def __init__(self, db, settings, now):
        self.db = db
        self.settings = settings
        self.now = now
        self.connections: set[Connection] = set()
        self.revalidator = None

    async def close(self):
        if self.revalidator:
            self.revalidator.cancel()
            await asyncio.gather(self.revalidator, return_exceptions=True)
            self.revalidator = None

    async def revalidate(self, connections):
        async with self.db.sessions() as session:
            rows = await session.execute(
                active_devices().where(
                    Device.id.in_(item.device_id for item in connections)
                )
            )
            devices = {device.id: (user, device) for user, device in rows}
            holds = set(
                await session.scalars(
                    select(GlobalDeletionHold.subject_hash).where(
                        GlobalDeletionHold.subject_hash.in_(
                            item.deletion_hash for item in connections
                        )
                    )
                )
            )
        now = self.now().timestamp()
        for connection in connections:
            pair = devices.get(connection.device_id)
            if (
                connection.principal.expires_at is None
                or now >= connection.principal.expires_at
            ):
                connection.queue.put_nowait(None)
            elif (
                connection.deletion_hash in holds
                or not pair
                or not connection.matches(*pair)
            ):
                connection.queue.put_nowait(None)
            else:
                connection.next_check = time.monotonic() + AUTH_INTERVAL - 1

    async def revalidate_forever(self):
        while True:
            await asyncio.sleep(1)
            now = time.monotonic()
            due = [
                connection
                for connection in self.connections
                if connection.next_check <= now
            ]
            for offset in range(0, len(due), AUTH_BATCH):
                batch = due[offset : offset + AUTH_BATCH]
                try:
                    await self.revalidate(batch)
                except Exception as error:
                    logger.warning(
                        "Stream authorization batch closed: %s", type(error).__name__
                    )
                    for connection in batch:
                        connection.queue.put_nowait(None)

    async def authorize(self, session, connection, *, lock=False):
        connection.require_valid_token(self.now().timestamp())
        deleted = (
            select(GlobalDeletionHold.subject_hash)
            .where(GlobalDeletionHold.subject_hash == connection.deletion_hash)
            .exists()
        )
        query = active_devices().where(Device.id == connection.device_id, ~deleted)
        if lock:
            # Device changes and blocks take this lock. Read eligibility after
            # acquiring it, so a concurrent rotation cannot leave a stale join.
            await session.execute(
                select(User.id).where(User.id == connection.user_id).with_for_update()
            )
        row = (await session.execute(query)).one_or_none()
        if row is None or not connection.matches(*row):
            raise AuthenticationError()
        return row[1]

    async def fill(self, socket, connection):
        room = MAX_IN_FLIGHT - len(connection.in_flight)
        if room == 0:
            connection.has_more = True
            return
        limit = min(room, MAX_BATCH)
        async with self.db.sessions.begin() as session:
            device = await self.authorize(session, connection, lock=True)
            if not connection.reads_chat_features:
                device.chat_features_v1_until = None
            query = pending_query(
                device.id,
                self.now(),
                connection.reads_chat_features,
                connection.reads_groups,
            )
            if connection.in_flight:
                query = query.where(PendingMessage.id.not_in(connection.in_flight))
            rows = (
                await session.scalars(
                    query.order_by(PendingMessage.accepted_at, PendingMessage.id).limit(
                        limit + 1
                    )
                )
            ).all()
            messages, total_bytes = [], 0
            for row in rows[:limit]:
                total_bytes += len(row.ciphertext)
                if messages and total_bytes > MAX_CIPHERTEXT_BYTES_PER_FRAME:
                    break
                messages.append(inbox_message(row))
        connection.has_more = len(rows) > len(messages)
        if messages:
            deadline = time.monotonic() + ACK_TIMEOUT
            connection.in_flight.update(
                (message["id"], deadline) for message in messages
            )
            await self.write(
                socket, connection, {"event": "delivery", "messages": messages}
            )

    async def acknowledge(self, connection, ids):
        now = self.now()
        async with self.db.sessions.begin() as session:
            await self.authorize(session, connection, lock=True)
            await consume(
                session,
                subject=connection.principal.subject,
                scope="receipt",
                now=now.timestamp(),
                limit=240,
                cost=len(ids),
            )
            states = await acknowledge_locked(
                session,
                ids,
                connection.user_id,
                connection.device_id,
                now=now,
                allow_groups=connection.reads_groups,
                stream_status=True,
            )
        for message_id in ids:
            connection.in_flight.pop(message_id, None)
        return {
            "event": "delivery_ack",
            "receipts": [
                {"id": message_id, "state": states[message_id]} for message_id in ids
            ],
        }

    async def statuses(self, connection, ids, *, charge=False):
        now = self.now()
        async with self.db.sessions.begin() as session:
            await self.authorize(session, connection)
            if charge:
                await consume(
                    session,
                    subject=connection.principal.subject,
                    scope="status",
                    now=now.timestamp(),
                    limit=120,
                    cost=len(ids),
                )
            query = select(PendingMessage).where(
                PendingMessage.id.in_(ids),
                PendingMessage.sender_id == connection.user_id,
                PendingMessage.sender_device_id == connection.device_id,
            )
            if not connection.reads_groups:
                query = query.where(PendingMessage.is_direct)
            result = []
            for item in await session.scalars(query):
                status = message_status(item)
                if item.state == "accepted" and utc(item.expires_at) <= now:
                    status["state"] = "expired"
                result.append(status)
        return result

    async def send(self, connection, value):
        body = SendInput.model_validate(value)
        now = self.now()
        try:
            # Keep a separate committed send budget, including rejected sends.
            async with self.db.sessions.begin() as session:
                await consume(
                    session,
                    subject=connection.principal.subject,
                    scope="send",
                    now=now.timestamp(),
                    limit=120,
                )
            validate_attachments(body, self.settings)
            ciphertext = decode_ciphertext(body)
            async with self.db.sessions.begin() as session:
                await self.authorize(session, connection)
                status = await accept_message(
                    session,
                    body,
                    ciphertext,
                    connection.user_id,
                    connection.device_id,
                    self.settings,
                    now,
                )
        except DeliveryError as error:
            return {
                "event": "send_error",
                "id": str(body.id),
                "code": error.code,
                "status": error.status,
            }
        return {"event": "send_ack", **status}

    async def write(self, socket, connection, payload):
        connection.require_valid_token(self.now().timestamp())
        await asyncio.wait_for(socket.send_json(payload), 5)

    async def handle_command(self, socket, connection, event):
        text = event.get("text")
        try:
            if not isinstance(text, str) or len(text.encode()) > MAX_COMMAND_BYTES:
                raise ValueError("invalid delivery frame")
            value = json.loads(text)
            if not isinstance(value, dict):
                raise ValueError("invalid delivery frame")
            kind = value.get("type")
            if kind == "send" and set(value) == {"type", "message"}:
                reply = await self.send(connection, value["message"])
            elif kind in ("ack", "status") and set(value) == {"type", "ids"}:
                ids = command_ids(value["ids"])
                if kind == "ack":
                    reply = await self.acknowledge(connection, ids)
                else:
                    reply = {
                        "event": "delivery_status_batch",
                        "statuses": await self.statuses(connection, ids, charge=True),
                    }
            else:
                raise ValueError("invalid delivery command")
        except (ValueError, ValidationError, RecursionError):
            await socket.close(code=1008)
            return False
        await self.write(socket, connection, reply)
        if kind == "ack" and connection.has_more:
            await self.fill(socket, connection)
        return True

    async def handle_notice(self, socket, connection, notice):
        if notice == "inbox_changed":
            await self.fill(socket, connection)
        elif notice["event"] == "delivery_status":
            ids = [
                notice["message_id"],
                *connection.queue.take_status_ids(MAX_BATCH - 1),
            ]
            statuses = await self.statuses(connection, ids)
            for status in statuses:
                await self.write(
                    socket,
                    connection,
                    {
                        "event": "delivery_status",
                        "message_id": status["id"],
                        "state": status["state"],
                    },
                )
        else:
            async with self.db.sessions() as session:
                await self.authorize(session, connection)
                visible = await event_visible(
                    session,
                    connection.user_id,
                    connection.device_id,
                    notice,
                    now=self.now(),
                    service_secret=self.settings.service_secret,
                )
            if visible:
                await self.write(socket, connection, notice)

    async def serve(self, socket, principal, user_id, device_id, queue):
        secret = self.settings.service_secret
        connection = Connection(
            principal,
            user_id,
            device_id,
            credential_hash(socket.headers.get("X-Vipi-Device-Secret", ""), secret),
            eligibility_hash(principal.subject, secret),
            socket.headers.get("X-Vipi-Group-Protocol") == "1"
            and self.settings.group_protocol_for(user_id) == 1,
            socket.headers.get("X-Vipi-Chat-Features") == "1",
            queue,
        )
        await self.write(socket, connection, {"event": "delivery_ready", "version": 1})
        self.connections.add(connection)
        if not self.revalidator:
            self.revalidator = asyncio.create_task(self.revalidate_forever())
        incoming = asyncio.create_task(socket.receive())
        pending = asyncio.create_task(queue.get())
        try:
            while True:
                remaining = (
                    min(connection.in_flight.values(), default=float("inf"))
                    - time.monotonic()
                )
                token_remaining = principal.expires_at - self.now().timestamp()
                ready, _ = await asyncio.wait(
                    (incoming, pending),
                    timeout=max(0, min(remaining, token_remaining)),
                    return_when=asyncio.FIRST_COMPLETED,
                )
                connection.require_valid_token(self.now().timestamp())
                if pending in ready and pending.result() is None:
                    await socket.close(code=1013)
                    return
                if incoming in ready:
                    event = incoming.result()
                    if event[
                        "type"
                    ] == "websocket.disconnect" or not await self.handle_command(
                        socket, connection, event
                    ):
                        return
                    incoming = asyncio.create_task(socket.receive())
                if (
                    min(connection.in_flight.values(), default=float("inf"))
                    <= time.monotonic()
                ):
                    await socket.close(code=1013)
                    return
                if pending in ready:
                    await self.handle_notice(socket, connection, pending.result())
                    pending = asyncio.create_task(queue.get())
        finally:
            self.connections.discard(connection)
            for task in (incoming, pending):
                task.cancel()
            await asyncio.gather(incoming, pending, return_exceptions=True)
