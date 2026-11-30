"""Bunny off-host upload ticket, storage DESCRIBE verification, and Token-Auth download tests."""

import base64
from datetime import timedelta
import hashlib
import hmac
import secrets
from urllib.parse import parse_qs, urlparse
from uuid import uuid4

import httpx
import pytest_asyncio

from conftest import NOW
from test_api import TestVerifier
from test_media import envelope, identity, seal
from vipi.api import create_app
from vipi.config import Settings
from vipi.media import (
    BunnyCiphertextStore,
    CiphertextStore,
    drain_cleanup,
    expire_media,
)


class InMemoryBunnyTransport(httpx.BaseTransport):
    def __init__(self, access_key):
        self.access_key = access_key
        self.objects = {}
        self.deleted = []

    def handle_request(self, request):
        if request.headers.get("AccessKey") != self.access_key:
            return httpx.Response(401)
        name = request.url.path.rsplit("/", 1)[-1]
        if request.method == "DESCRIBE":
            data = self.objects.get(name)
            if data is None:
                return httpx.Response(
                    404, json={"HttpCode": 404, "Message": "Not Found"}
                )
            return httpx.Response(
                200,
                json={
                    "ObjectName": name,
                    "Length": len(data),
                    "Checksum": hashlib.sha256(data).hexdigest().upper(),
                },
            )
        if request.method == "DELETE":
            self.deleted.append(name)
            existed = self.objects.pop(name, None) is not None
            return httpx.Response(200 if existed else 404)
        return httpx.Response(405)


@pytest_asyncio.fixture
async def bunny_media_api(db, monkeypatch):
    clock = {"now": NOW}
    storage_key = "bunny-storage-key-fixture"
    token_key = "bunny-pull-token-key-fixture"
    upload_secret = "bunny-upload-hmac-secret-fixture"
    transport = InMemoryBunnyTransport(storage_key)

    orig_configured = BunnyCiphertextStore.configured

    @classmethod
    def configured_with_transport(cls, settings):
        return orig_configured(settings, transport=transport)

    monkeypatch.setattr(BunnyCiphertextStore, "configured", configured_with_transport)

    settings = Settings(
        database_url="sqlite+aiosqlite://",
        workos_client_id="client_fixture",
        workos_issuer="https://api.workos.com",
        service_secret="a" * 43,
        environment="test",
        media_enabled=True,
        media_backend="bunny",
        bunny_storage_zone="vipi-test-media",
        bunny_storage_host="storage.bunnycdn.com",
        bunny_storage_access_key=storage_key,
        bunny_pull_zone_url="https://vipi-test-media.b-cdn.net",
        bunny_token_key=token_key,
        bunny_upload_origin="https://vipi-test-upload.bunny.run",
        media_upload_secret=upload_secret,
        bunny_url_ttl_seconds=120,
        media_max_bytes=512 * 1024,
        media_owner_bytes=1024 * 1024,
    )
    app = create_app(
        settings, database=db, verifier=TestVerifier(), clock=lambda: clock["now"]
    )
    async with httpx.AsyncClient(
        transport=httpx.ASGITransport(app=app), base_url="https://vipi.test"
    ) as client:
        yield client, clock, settings, transport


async def test_bunny_upload_complete_signed_download_and_cleanup(bunny_media_api, db):
    api, clock, settings, transport = bunny_media_api
    alice, _, alice_h = await identity(api, "alice")
    bob, bob_dev, bob_h = await identity(api, "bob")
    _, _, eve_h = await identity(api, "eve")

    ident = str(uuid4())
    ciphertext = seal(
        b"encrypted video payload" * 10, secrets.token_bytes(32), ident, "original"
    )
    sha = hashlib.sha256(ciphertext).hexdigest()

    # 1. Create upload reservation -> receives Bunny upload_url, no local bytes
    created = await api.post(
        "/v1/media/uploads",
        headers=alice_h,
        json={
            "id": ident,
            "ciphertext_bytes": len(ciphertext),
            "ciphertext_sha256": sha,
        },
    )
    assert created.status_code == 200, created.text
    data = created.json()
    assert data["state"] == "uploading"
    assert data["upload_method"] == "PUT"
    parsed_up = urlparse(data["upload_url"])
    assert parsed_up.scheme == "https"
    assert parsed_up.netloc == "vipi-test-upload.bunny.run"
    assert parsed_up.path == f"/v1/media/{ident}/ciphertext"
    q = parse_qs(parsed_up.query)
    expected_msg = (
        f"PUT:{parsed_up.path}:{len(ciphertext)}:{sha}:{q['exp'][0]}".encode()
    )
    assert (
        q["sig"][0]
        == hmac.new(
            settings.media_upload_secret.get_secret_value().encode(),
            expected_msg,
            hashlib.sha256,
        ).hexdigest()
    )

    # Main host refuses raw ciphertext PUT/GET when Bunny backend is enabled
    direct_put = await api.put(
        f"/v1/media/{ident}/ciphertext", headers=alice_h, content=ciphertext
    )
    assert direct_put.status_code == 409
    assert direct_put.json()["error"] == "media_direct_upload_required"

    # Completing before object exists in Bunny Storage fails 409
    early = await api.post(f"/v1/media/uploads/{ident}/complete", headers=alice_h)
    assert early.status_code == 409
    assert early.json()["error"] == "media_upload_incomplete"

    # Tampered object in Bunny Storage fails 409
    transport.objects[f"{ident}.ciphertext"] = b"X" * len(ciphertext)
    tampered = await api.post(f"/v1/media/uploads/{ident}/complete", headers=alice_h)
    assert tampered.status_code == 409

    # Valid object in Bunny Storage completes cleanly
    transport.objects[f"{ident}.ciphertext"] = ciphertext
    done = await api.post(f"/v1/media/uploads/{ident}/complete", headers=alice_h)
    assert done.status_code == 200, done.text
    assert done.json()["state"] == "ready"
    assert "upload_url" not in done.json()

    # 2. Grant-protected download descriptor
    # Eve has no grant -> 404
    denied = await api.get(f"/v1/media/{ident}/download", headers=eve_h)
    assert denied.status_code == 404

    # Alice sends message with attachment to Bob -> grants Bob's device
    sent = await api.post(
        "/v1/messages", headers=alice_h, json=envelope(bob, bob_dev, [ident])
    )
    assert sent.status_code == 200, sent.text

    dl = await api.get(f"/v1/media/{ident}/download", headers=bob_h)
    assert dl.status_code == 200, dl.text
    dl_json = dl.json()
    assert dl_json["ciphertext_bytes"] == len(ciphertext)
    assert dl_json["ciphertext_sha256"] == sha
    parsed_dl = urlparse(dl_json["url"])
    assert parsed_dl.netloc == "vipi-test-media.b-cdn.net"
    assert parsed_dl.path == f"/{ident}.ciphertext"
    dq = parse_qs(parsed_dl.query)
    expected_tok = (
        base64.urlsafe_b64encode(
            hashlib.sha256(
                f"{settings.bunny_token_key.get_secret_value()}/{ident}.ciphertext{dq['expires'][0]}".encode()
            ).digest()
        )
        .decode()
        .rstrip("=")
    )
    assert dq["token"][0] == expected_tok

    # Blocking Alice revokes Bob's download access
    blk = await api.put(
        f"/v1/blocks/{alice['id']}", headers=bob_h, json={"blocked": True}
    )
    assert blk.status_code == 200
    assert (
        await api.get(f"/v1/media/{ident}/download", headers=bob_h)
    ).status_code == 404

    # Main host refuses raw ciphertext GET when Bunny backend is enabled
    direct_get = await api.get(f"/v1/media/{ident}/ciphertext", headers=alice_h)
    assert direct_get.status_code == 409
    assert direct_get.json()["error"] == "media_direct_download_required"

    # 3. Expiry and cleanup delete from Bunny Storage
    store = CiphertextStore.configured(settings)
    try:
        async with db.sessions.begin() as session:
            await expire_media(session, store, clock["now"] + timedelta(hours=73))
        removed = await drain_cleanup(db, store)
        assert removed == 1
        assert f"{ident}.ciphertext" in transport.deleted
        assert f"{ident}.ciphertext" not in transport.objects
    finally:
        await store.aclose()


async def test_bunny_skips_local_global_cap_and_recovers_concurrently(db, monkeypatch):
    import asyncio

    clock = {"now": NOW}
    storage_key = "bunny-storage-key-scale"
    transport = InMemoryBunnyTransport(storage_key)
    orig_configured = BunnyCiphertextStore.configured

    @classmethod
    def configured_with_transport(cls, settings):
        return orig_configured(settings, transport=transport)

    monkeypatch.setattr(BunnyCiphertextStore, "configured", configured_with_transport)

    # Deliberately set tiny local global limits; Bunny mode must not serialize on
    # or cap against single-host local disk quotas.
    settings = Settings(
        database_url="sqlite+aiosqlite://",
        workos_client_id="client_fixture",
        workos_issuer="https://api.workos.com",
        service_secret="a" * 43,
        environment="test",
        media_enabled=True,
        media_backend="bunny",
        bunny_storage_zone="vipi-test-media",
        bunny_storage_host="storage.bunnycdn.com",
        bunny_storage_access_key=storage_key,
        bunny_pull_zone_url="https://vipi-test-media.b-cdn.net",
        bunny_token_key="token-key",
        bunny_upload_origin="https://vipi-test-upload.bunny.run",
        media_upload_secret="upload-secret",
        media_global_bytes=1024,
        media_global_blobs=1,
        media_owner_bytes=1024 * 1024,
    )
    app = create_app(
        settings, database=db, verifier=TestVerifier(), clock=lambda: clock["now"]
    )
    async with httpx.AsyncClient(
        transport=httpx.ASGITransport(app=app), base_url="https://vipi.test"
    ) as api:
        _, _, alice_h = await identity(api, "alice")
        _, _, bob_h = await identity(api, "bob")
        blobs = []
        for idx, hdr in enumerate((alice_h, bob_h, alice_h)):
            ident = str(uuid4())
            ct = seal(
                f"payload-{idx}".encode() * 20,
                secrets.token_bytes(32),
                ident,
                "original",
            )
            sha = hashlib.sha256(ct).hexdigest()
            res = await api.post(
                "/v1/media/uploads",
                headers=hdr,
                json={
                    "id": ident,
                    "ciphertext_bytes": len(ct),
                    "ciphertext_sha256": sha,
                },
            )
            assert res.status_code == 200, res.text
            blobs.append((ident, ct, sha, hdr))

        # Populate Bunny Storage and complete concurrently without DB lock held on HTTP
        for ident, ct, _, _ in blobs:
            transport.objects[f"{ident}.ciphertext"] = ct
        completions = await asyncio.gather(
            api.post(f"/v1/media/uploads/{blobs[0][0]}/complete", headers=alice_h),
            api.post(f"/v1/media/uploads/{blobs[1][0]}/complete", headers=bob_h),
            api.get(f"/v1/media/uploads/{blobs[2][0]}", headers=alice_h),
        )
        for comp in completions:
            assert comp.status_code == 200, comp.text
            assert comp.json()["state"] == "ready"
        # Retry create_upload for already-ready blob returns ready metadata
        retry = await api.post(
            "/v1/media/uploads",
            headers=alice_h,
            json={
                "id": blobs[0][0],
                "ciphertext_bytes": len(blobs[0][1]),
                "ciphertext_sha256": blobs[0][2],
            },
        )
        assert retry.status_code == 200 and retry.json()["state"] == "ready"
        await app.state.media_store.aclose()
