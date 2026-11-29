"""The negotiated stream shares the committed inbox with every worker."""

import base64
import json
import os
from dataclasses import replace
from uuid import uuid4

import httpx
import pytest
from sqlalchemy import update

from conftest import NOW
from test_api import TestVerifier, identity
from test_events import Socket
from test_groups_api import create, invite_join, settings
from vipi.api import create_app
from vipi.db import Device


class StreamVerifier(TestVerifier):
    async def verify(self, token):
        return replace(
            await super().verify(token), expires_at=int(NOW.timestamp()) + 300
        )


def application(db, *, serving_role="combined", **options):
    return create_app(
        settings(**options),
        database=db,
        verifier=StreamVerifier(),
        clock=lambda: NOW,
        serving_role=serving_role,
    )


def stream_headers(headers, *, groups=False):
    return headers | {
        "X-Vipi-Delivery-Stream": "1",
        "X-Vipi-Chat-Features": "1",
        "X-Vipi-Group-Protocol": str(int(groups)),
    }


def message(recipient, device):
    return {
        "id": str(uuid4()),
        "recipient_id": recipient["id"],
        "recipient_device_id": device,
        "created_at": NOW.isoformat(),
        "cipher_type": 3,
        "ciphertext": base64.b64encode(b"synthetic transport fixture" * 4).decode(),
    }


async def frame(socket):
    return json.loads((await socket.next())["text"])


async def command(socket, request):
    await socket.incoming.put(
        {"type": "websocket.receive", "text": json.dumps(request)}
    )


async def test_stream_is_opt_in_and_revocation_prevents_delivery(db):
    disabled = application(db)
    gateway = application(db, delivery_stream_enabled=True)
    async with (
        disabled.router.lifespan_context(disabled),
        gateway.router.lifespan_context(gateway),
    ):
        async with httpx.AsyncClient(
            transport=httpx.ASGITransport(app=disabled),
            base_url="https://vipi.test",
        ) as api:
            _, _, alice = await identity(api, "alice")
            bob, device, bob_headers = await identity(api, "bob")
            async with Socket(disabled, stream_headers(bob_headers)) as socket:
                assert await frame(socket) == {"event": "inbox_changed"}
            async with Socket(gateway, stream_headers(bob_headers)) as socket:
                assert await frame(socket) == {"event": "delivery_ready", "version": 1}
                # Run the same batch used for idle device revocation without waiting 25 seconds.
                async with db.sessions.begin() as session:
                    await session.execute(
                        update(Device).where(Device.id == device).values(active=False)
                    )
                streams = gateway.state.events.streams
                await streams.revalidate(list(streams.connections))
                assert (await socket.next())["code"] in (4401, 1013)
            async with Socket(gateway, stream_headers(alice)) as socket:
                await frame(socket)
                await command(socket, {"type": "send", "message": message(bob, device)})
                result = await frame(socket)
                assert result["event"] == "send_error" and result["status"] == 409


@pytest.mark.skipif(
    not os.environ.get("VIPI_TEST_POSTGRES_URL"),
    reason="requires real cross-worker transaction notifications",
)
async def test_cross_worker_direct_replay_batch_ack_and_group_delivery(db):
    options = {"delivery_stream_enabled": True, "groups_enabled": True}
    api_app = application(db, serving_role="http", **options)
    sender_gateway = application(db, serving_role="foreground", **options)
    gateway = application(db, serving_role="foreground", **options)
    async with (
        api_app.router.lifespan_context(api_app),
        sender_gateway.router.lifespan_context(sender_gateway),
        gateway.router.lifespan_context(gateway),
    ):
        async with httpx.AsyncClient(
            transport=httpx.ASGITransport(app=api_app),
            base_url="https://vipi.test",
        ) as api:
            _, _, alice = await identity(api, "alice")
            bob, device, bob_headers = await identity(api, "bob")
            carol, carol_device, carol_headers = await identity(api, "eve")
            group = await create(api, alice)
            group = await invite_join(api, group, alice, bob, bob_headers)
            group = await invite_join(api, group, alice, carol, carol_headers)
            first, second = (message(bob, device) for _ in range(2))
            async with Socket(
                sender_gateway, stream_headers(alice, groups=True)
            ) as sender:
                assert await frame(sender) == {"event": "delivery_ready", "version": 1}
                async with Socket(
                    gateway, stream_headers(bob_headers, groups=True)
                ) as recipient:
                    await frame(recipient)
                    await command(sender, {"type": "send", "message": first})
                    accepted = await frame(sender)
                    assert (
                        accepted["event"] == "send_ack"
                        and accepted["id"] == first["id"]
                    )
                    delivery = (await frame(recipient))["messages"][0]
                    assert (
                        delivery["id"] == first["id"]
                        and delivery["ciphertext"] == first["ciphertext"]
                    )
                    # Recipient connection disappears before acknowledgement.
                await command(sender, {"type": "send", "message": second})
                assert (await frame(sender))["state"] == "accepted"
                async with Socket(
                    sender_gateway, stream_headers(bob_headers, groups=True)
                ) as recovered:
                    await frame(recovered)
                    replay = (await frame(recovered))["messages"]
                    assert {value["id"] for value in replay} == {
                        first["id"],
                        second["id"],
                    }
                    ids = [first["id"], second["id"]]
                    await command(recovered, {"type": "ack", "ids": ids})
                    assert await frame(recovered) == {
                        "event": "delivery_ack",
                        "receipts": [
                            {"id": item, "state": "delivered"} for item in ids
                        ],
                    }
                    assert {(await frame(sender))["message_id"] for _ in ids} == set(
                        ids
                    )
                    await command(recovered, {"type": "ack", "ids": ids})
                    assert [
                        item["state"] for item in (await frame(recovered))["receipts"]
                    ] == ["delivered"] * 2
                    await command(recovered, {"type": "status", "ids": ids})
                    assert await frame(recovered) == {
                        "event": "delivery_status_batch",
                        "statuses": [],
                    }
                    await command(sender, {"type": "status", "ids": ids})
                    assert {
                        item["id"] for item in (await frame(sender))["statuses"]
                    } == set(ids)
                    assert (
                        await api.get("/v1/messages/pending", headers=bob_headers)
                    ).json()["messages"] == []

                    wire = [message(bob, device), message(carol, carol_device)]
                    group_id = str(uuid4())
                    async with Socket(
                        gateway, stream_headers(carol_headers, groups=True)
                    ) as second_recipient:
                        await frame(second_recipient)
                        response = await api.post(
                            f"/v1/groups/{group['id']}/messages",
                            headers=alice,
                            json={
                                "id": group_id,
                                "epoch": group["epoch"],
                                "created_at": NOW.isoformat(),
                                "envelopes": [
                                    {
                                        key: item
                                        for key, item in value.items()
                                        if key != "created_at"
                                    }
                                    for value in wire
                                ],
                            },
                        )
                        assert response.status_code == 200, response.text
                        for socket, expected in zip(
                            (recovered, second_recipient), wire, strict=True
                        ):
                            delivered = (await frame(socket))["messages"][0]
                            assert delivered["group_id"] == group["id"]
                            assert delivered["group_message_id"] == group_id
                            assert delivered["id"] == expected["id"]
                            assert delivered["ciphertext"] == expected["ciphertext"]
                            await command(
                                socket, {"type": "ack", "ids": [delivered["id"]]}
                            )
                            assert (await frame(socket))["receipts"][0][
                                "state"
                            ] == "delivered"
                        assert {(await frame(sender))["message_id"] for _ in wire} == {
                            value["id"] for value in wire
                        }
