"""Measure the real grouped HTTP write and cross-process WebSocket delivery.

Run only against a fresh local PostgreSQL cluster listening on a private socket.
Each application backend is a distinct process. Only synthetic identities and
opaque test ciphertext enter the database.
"""

import argparse
import asyncio
import base64
from collections import Counter
from datetime import UTC, datetime
import hashlib
import json
import math
import os
from pathlib import Path
import secrets
import sys
import time
from uuid import uuid4

import httpx
import jwt
from cryptography.hazmat.primitives.asymmetric import rsa
from sqlalchemy import insert, text
import websockets

from vipi.accounts import credential_hash
from vipi.api import create_app
from vipi.auth import WorkOSVerifier
from vipi.config import Settings
from vipi.db import ChatGroup, Database, Device, GroupMember, User


SERVICE_SECRET = "fixture." * 6
ISSUER = "https://fixture.invalid"
CLIENT_ID = "client_fixture"


def app():
    pg_path()
    key = json.loads(Path(os.environ["GROUP_FIXTURE"]).read_text())
    settings = Settings(
        database_url=os.environ["GROUP_TEST_DB"],
        workos_client_id=CLIENT_ID,
        workos_issuer=ISSUER,
        service_secret=SERVICE_SECRET,
        groups_enabled=True,
        foreground_connections_per_worker=10_000,
        delivery_stream_enabled=True,
    )
    transport = httpx.MockTransport(lambda _: httpx.Response(200, json={"keys": [key]}))
    return create_app(
        settings,
        verifier=WorkOSVerifier(settings, transport=transport),
        serving_role=os.environ["GROUP_ROLE"],
        store_providers={},
    )


def percentile(values):
    ordered = sorted(values)
    return {
        f"p{p}": round(1000 * ordered[math.ceil(len(ordered) * p / 100) - 1], 1)
        for p in (50, 95, 99)
    }


def pg_path():
    from sqlalchemy.engine import make_url

    url = make_url(os.environ["GROUP_TEST_DB"])
    socket = Path(url.query["host"])
    assert (
        not url.host
        and url.database == "vipi_group_load"
        and socket.is_absolute()
        and socket.name == "socket"
        and socket.parent.name.startswith("vipi-group-")
        and socket.parent.stat().st_uid == os.getuid()
        and socket.parent.stat().st_mode & 0o077 == 0
    )
    return socket.parent


async def insert_batches(session, model, values):
    for offset in range(0, len(values), 250):
        await session.execute(insert(model), values[offset : offset + 250])


async def seed(db, groups, peers):
    now = datetime.now(UTC)
    users, devices, memberships, rosters = [], [], [], []
    key = rsa.generate_private_key(public_exponent=65537, key_size=2048)
    jwk = json.loads(jwt.algorithms.RSAAlgorithm.to_jwk(key.public_key()))
    jwk["kid"] = "fanout-fixture"
    issued = int(now.timestamp())
    headers = {}
    for group_index in range(groups):
        group_id = str(uuid4())
        roster = []
        for member in range(peers):
            serial = group_index * peers + member
            user_id, device_id = str(uuid4()), str(uuid4())
            secret = secrets.token_urlsafe(32)
            subject = f"user_fanout_{serial}"
            token = jwt.encode(
                dict(
                    iss=ISSUER,
                    sub=subject,
                    client_id=CLIENT_ID,
                    sid="session_fixture",
                    iat=issued,
                    auth_time=issued,
                    exp=issued + 3600,
                ),
                key,
                algorithm="RS256",
                headers={"kid": jwk["kid"]},
            )
            users.append(
                dict(
                    id=user_id,
                    subject=subject,
                    username=f"load_{serial}",
                    display_name="Load",
                    created_at=now,
                )
            )
            devices.append(
                dict(
                    id=device_id,
                    user_id=user_id,
                    credential_hash=credential_hash(secret, SERVICE_SECRET),
                    created_at=now,
                )
            )
            memberships.append(
                dict(
                    group_id=group_id,
                    user_id=user_id,
                    role="member" if member else "owner",
                    joined_epoch=1,
                    joined_at=now,
                )
            )
            headers[device_id] = {
                "Authorization": "Bearer " + token,
                "X-Vipi-Device-ID": device_id,
                "X-Vipi-Device-Secret": secret,
                "X-Vipi-Group-Protocol": "1",
            }
            roster.append((user_id, device_id))
        rosters.append((group_id, roster))
    await db.create_for_test()
    async with db.sessions.begin() as session:
        await insert_batches(session, User, users)
        await insert_batches(session, Device, devices)
        await insert_batches(
            session,
            ChatGroup,
            [
                dict(
                    id=group_id,
                    creator_id=roster[0][0],
                    state="active",
                    title="Fixture",
                    epoch=1,
                    created_at=now,
                    creation_fingerprint="0" * 64,
                )
                for group_id, roster in rosters
            ],
        )
        await insert_batches(session, GroupMember, memberships)
    return jwk, headers, rosters


async def start(role, port, case, workers):
    log = (case / f"{role}-{port}.log").open("x")
    try:
        return await asyncio.create_subprocess_exec(
            sys.executable,
            "-m",
            "uvicorn",
            Path(__file__).stem + ":app",
            "--factory",
            "--app-dir",
            str(Path(__file__).resolve().parent),
            "--host",
            "127.0.0.1",
            "--port",
            str(port),
            "--workers",
            str(workers),
            "--ws",
            "websockets-sansio",
            "--no-access-log",
            "--log-level",
            "warning",
            env={
                **os.environ,
                "GROUP_ROLE": role,
                "GROUP_FIXTURE": str(case / "fixture.json"),
            },
            stdout=log,
            stderr=log,
        )
    finally:
        log.close()


async def health(client, port, process):
    async with asyncio.timeout(20):
        while process.returncode is None:
            try:
                response = await client.get(f"http://127.0.0.1:{port}/health/ready")
                if response.status_code == 200:
                    return
            except httpx.TransportError:
                pass
            await asyncio.sleep(0.1)
        raise RuntimeError(f"backend {port} exited during startup")


async def run(args, db, case):
    jwk, headers, groups = await seed(db, args.groups, args.members)
    (case / "fixture.json").write_text(json.dumps(jwk))
    http_ports, gateways = args.port[:2], args.port[2:]
    processes, sockets, receivers = [], {}, []
    group_latency, deliveries, accepts, scheduled_lag = [], [], [], []
    pending, confirmed = {}, {}
    handled = Counter()
    wake = asyncio.Condition()
    legacy_http = httpx.AsyncClient(
        trust_env=False,
        timeout=15,
        limits=httpx.Limits(max_connections=128, keepalive_expiry=2),
    )

    async def receive(device, ws, gateway, legacy):
        async for payload in ws:
            frame = json.loads(payload)
            event = frame["event"]
            if event == "inbox_changed" and legacy:
                response = await legacy_http.get(
                    f"http://127.0.0.1:{http_ports[gateway]}/v1/messages/pending",
                    headers=headers[device],
                )
                response.raise_for_status()
                messages = response.json()["messages"]
                if not messages:
                    continue
                for item in messages:
                    check_delivery(item, device)
                    ack = await legacy_http.post(
                        f"http://127.0.0.1:{http_ports[gateway]}/v1/messages/{item['id']}/receipt",
                        headers=headers[device],
                    )
                    assert ack.status_code == 200 and ack.json()["state"] == "delivered"
                handled[f"legacy_gateway_{gateway}"] += len(messages)
            elif event == "delivery":
                assert not legacy
                ids = [check_delivery(item, device) for item in frame["messages"]]
                await ws.send(json.dumps({"type": "ack", "ids": ids}))
                handled[f"stream_gateway_{gateway}"] += len(ids)
            elif event == "delivery_ack":
                assert all(r["state"] == "delivered" for r in frame["receipts"])
                handled["stream_ack"] += len(frame["receipts"])
            elif event == "delivery_status":
                mid = frame["message_id"]
                source, target, _, _, _, scheduled = pending[mid]
                assert source == device and frame["state"] == "delivered"
                async with wake:
                    assert mid not in confirmed
                    confirmed[mid] = time.monotonic() - scheduled
                    wake.notify_all()
            else:
                assert event in ("inbox_changed", "typing"), frame

    def check_delivery(item, device):
        mid = item["id"]
        _, target, gid, batch, wire, scheduled = pending[mid]
        assert item["group_kind"] == "message"
        assert (
            device,
            item["recipient_device_id"],
            item["group_id"],
            item["group_message_id"],
            item["ciphertext"],
        ) == (target, target, gid, batch, wire)
        deliveries.append(time.monotonic() - scheduled)
        return mid

    async def connect(device, gateway, legacy):
        extra = {} if legacy else {"X-Vipi-Delivery-Stream": "1"}
        socket = await websockets.connect(
            f"ws://127.0.0.1:{gateways[gateway]}/v1/events",
            additional_headers=headers[device] | extra,
            open_timeout=40,
            ping_interval=None,
            close_timeout=2,
            compression=None,
        )
        sockets[device] = socket
        ready = json.loads(await asyncio.wait_for(socket.recv(), 40))
        assert ready["event"] == ("inbox_changed" if legacy else "delivery_ready"), (
            ready
        )
        receivers.append(asyncio.create_task(receive(device, socket, gateway, legacy)))

    async def send(client, seq, scheduled):
        gid, roster = groups[seq % len(groups)]
        _, sender = roster[0]
        batch = str(uuid4())
        envs = []
        for pos, (recipient, device) in enumerate(roster[1:]):
            mid = str(uuid4())
            data = hashlib.shake_256(f"{seq}:{pos}".encode()).digest(args.bytes)
            wire = base64.b64encode(data).decode()
            pending[mid] = (sender, device, gid, batch, wire, scheduled)
            envs.append(
                dict(
                    id=mid,
                    recipient_id=recipient,
                    recipient_device_id=device,
                    cipher_type=3,
                    ciphertext=wire,
                )
            )
        body = dict(
            id=batch, epoch=1, created_at=datetime.now(UTC).isoformat(), envelopes=envs
        )
        port = http_ports[(seq // len(groups) + seq) % 2]
        url = f"http://127.0.0.1:{port}/v1/groups/{gid}/messages"
        response = await client.post(url, headers=headers[sender], json=body)
        assert response.status_code == 200, (response.status_code, response.text[:300])
        payload = response.json()
        assert {row["id"] for row in payload["deliveries"]} == {e["id"] for e in envs}
        accepts.append(time.monotonic() - scheduled)
        handled[f"http_{port}"] += 1
        ids = [row["id"] for row in envs]
        async with wake:
            await asyncio.wait_for(
                wake.wait_for(lambda: all(i in confirmed for i in ids)), 45
            )
        group_latency.append(max(confirmed[i] for i in ids))
        if seq % 100 == 0:
            replay = await client.post(url, headers=headers[sender], json=body)
            assert replay.status_code == 200, replay.text[:300]
            assert {row["id"] for row in replay.json()["deliveries"]} == set(ids)
            handled["verified_replays"] += 1

    try:
        async with httpx.AsyncClient(
            trust_env=False,
            timeout=30,
            limits=httpx.Limits(max_connections=256, keepalive_expiry=2),
        ) as client:
            for port in http_ports + gateways:
                role = "http" if port in http_ports else "foreground"
                workers = args.gateway_workers if role == "foreground" else 1
                processes.append(await start(role, port, case, workers))
            await asyncio.gather(
                *(
                    health(client, p, child)
                    for p, child in zip(http_ports + gateways, processes, strict=True)
                )
            )
            clients = [
                (
                    device,
                    (row + col) % 2,
                    args.legacy_every > 0 and col > 0 and col % args.legacy_every == 0,
                )
                for row, (_, roster) in enumerate(groups)
                for col, (_, device) in enumerate(roster)
            ]
            for offset in range(0, len(clients), 100):
                await asyncio.gather(
                    *(connect(*entry) for entry in clients[offset : offset + 100])
                )
            begin = time.monotonic() + 0.1
            async with asyncio.TaskGroup() as tasks:
                for seq in range(args.rate * args.seconds):
                    planned = begin + seq / args.rate
                    await asyncio.sleep(max(0, planned - time.monotonic()))
                    scheduled_lag.append(max(0, time.monotonic() - planned))
                    tasks.create_task(send(client, seq, planned))
            assert not any(t.done() for t in receivers)
            assert all(process.returncode is None for process in processes)
            assert len(confirmed) == len(pending) == len(deliveries)
            async with db.engine.connect() as connection:
                ledger = (
                    await connection.execute(
                        text(
                            "SELECT count(*), count(*) FILTER (WHERE state='delivered' AND ciphertext IS NULL) "
                            "FROM pending_messages"
                        )
                    )
                ).one()
                manifests = await connection.scalar(
                    text("SELECT count(*) FROM group_messages")
                )
            assert list(ledger) == [len(pending), len(pending)] and manifests == len(
                accepts
            )
            report = dict(
                devices=len(sockets),
                group_count=len(groups),
                members=args.members,
                offer_seconds=args.seconds,
                offered_group_sends=len(accepts),
                delivered_envelopes=len(deliveries),
                durable_delivered=ledger[1],
                backend_pids=[p.pid for p in processes],
                gateway_worker_count=2 * args.gateway_workers,
                counts=handled,
                accept_ms=percentile(accepts),
                recipient_ms=percentile(deliveries),
                last_confirmation_ms=percentile(group_latency),
                generator_lag_ms=percentile(scheduled_lag),
            )
            (case / "result.json").write_text(json.dumps(report, indent=2) + "\n")
            print(json.dumps(report, indent=2))
    finally:
        for task in receivers:
            if task.done() and not task.cancelled() and task.exception() is not None:
                print(
                    type(task.exception()).__name__,
                    str(task.exception()),
                    file=sys.stderr,
                )
            task.cancel()
        await asyncio.gather(*receivers, return_exceptions=True)
        await legacy_http.aclose()
        await asyncio.gather(
            *(ws.close() for ws in sockets.values()), return_exceptions=True
        )
        for child in processes:
            if child.returncode is None:
                child.terminate()
        await asyncio.gather(*(child.wait() for child in processes))


async def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--groups", type=int, required=True)
    parser.add_argument("--members", type=int, choices=range(3, 17), required=True)
    parser.add_argument("--rate", type=int, required=True)
    parser.add_argument("--seconds", type=int, required=True)
    parser.add_argument("--legacy-every", type=int, default=0)
    parser.add_argument("--gateway-workers", type=int, choices=(1, 2, 3), default=1)
    parser.add_argument("--bytes", type=int, default=1024)
    parser.add_argument(
        "--port", type=int, nargs=4, default=[45533, 45534, 45535, 45536]
    )
    args = parser.parse_args()
    assert 0 < args.groups * args.members <= 10_000 and 0 < args.rate <= 200
    assert 0 < args.seconds <= 600 and 32 <= args.bytes <= 4096
    assert len(set(args.port)) == 4 and all(
        45_000 <= port <= 46_000 for port in args.port
    )
    case = (
        pg_path()
        / f"{args.groups}-{args.members}-{args.rate}-{args.seconds}-{args.legacy_every}"
    )
    case.mkdir(mode=0o700)
    db = Database(os.environ["GROUP_TEST_DB"])
    try:
        await run(args, db, case)
    finally:
        (case / "fixture.json").unlink(missing_ok=True)
        await db.close()


if __name__ == "__main__":
    asyncio.run(main())
