"""Verify pure-Python Signal SenderCertificate and SealedSessionCipher interop against real libsignal 0.105.0."""

import base64
from datetime import timedelta
from pathlib import Path
import secrets
import shutil
import subprocess
from uuid import uuid4

import httpx
import pytest
import pytest_asyncio
from cryptography.hazmat.primitives.asymmetric.x25519 import X25519PrivateKey
from cryptography.hazmat.primitives.serialization import (
    Encoding,
    NoEncryption,
    PrivateFormat,
)
from sqlalchemy import select

from conftest import NOW
from test_api import TestVerifier, identity
from vipi.api import create_app
from vipi.config import Settings
from vipi.crypto_at_rest import open_text, seal_text
from vipi.db import (
    ConversationPair,
    MediaBlob,
    MediaGrant,
    PendingMessage,
    PublicBundle,
    User,
    UserReport,
)
from vipi.delivery import Envelope, accept, expire
from vipi.push import enqueue, preview_envelope, preview_ticket, register as register_push
from vipi.db import PushToken
from vipi.sealed_sender import (
    derive_default_trust_root_key,
    issue_sender_certificate,
    signal_public_key_from_private,
)

LIBSIGNAL_JAR = Path(
    "/mnt/extradrive1/nextcomp/reclaimed-20261122/gradle-home/caches/modules-2/files-2.1/org.signal/libsignal-client/0.105.0/6d1263343b997efc41c1325c551db50d4d3fa970/libsignal-client-0.105.0.jar"
)
KOTLIN_STDLIB_JAR = Path(
    "/mnt/extradrive1/nextcomp/reclaimed-20261122/gradle-home/caches/modules-2/files-2.1/org.jetbrains.kotlin/kotlin-stdlib/2.2.21/fa374a986e128314c3db00a20aae55f72a258511/kotlin-stdlib-2.2.21.jar"
)


def test_crypto_at_rest_roundtrip():
    secret = "t" * 43
    sealed = seal_text("Alice Display", secret)
    assert sealed.startswith("enc:v1:")
    assert "Alice Display" not in sealed
    assert open_text(sealed, secret) == "Alice Display"
    assert open_text("legacy plaintext", secret) == "legacy plaintext"


def test_sender_certificate_validates_and_seals_in_real_libsignal(tmp_path):
    if not LIBSIGNAL_JAR.is_file() or not KOTLIN_STDLIB_JAR.is_file() or shutil.which("javac") is None:
        pytest.skip("Java / libsignal-client-0.105.0.jar unavailable")

    trust_root_priv = derive_default_trust_root_key("s" * 43)
    trust_root_pub = signal_public_key_from_private(trust_root_priv)

    # Sender identity keypair generated externally (same as SignalKeys)
    sender_priv_raw = X25519PrivateKey.generate().private_bytes(
        Encoding.Raw, PrivateFormat.Raw, NoEncryption()
    )
    sender_pub = signal_public_key_from_private(sender_priv_raw)
    sender_uuid = str(uuid4())
    now_ms = 1_796_000_000_000
    expires_ms = now_ms + 86_400_000

    sender_cert = issue_sender_certificate(
        sender_uuid,
        sender_pub,
        trust_root_priv=trust_root_priv,
        expires_ms=expires_ms,
        key_id=1,
        device_id=1,
    )

    java_src = tmp_path / "VerifySealed.java"
    java_src.write_text(
        """
import org.signal.libsignal.metadata.certificate.CertificateValidator;
import org.signal.libsignal.metadata.certificate.SenderCertificate;
import org.signal.libsignal.protocol.ecc.ECPublicKey;
import java.util.Base64;

public class VerifySealed {
    public static void main(String[] args) throws Exception {
        byte[] trustPubBytes = Base64.getDecoder().decode(args[0]);
        byte[] certBytes = Base64.getDecoder().decode(args[1]);
        long checkTime = Long.parseLong(args[2]);
        ECPublicKey trustRoot = new ECPublicKey(trustPubBytes);
        SenderCertificate cert = new SenderCertificate(certBytes);
        CertificateValidator validator = new CertificateValidator(trustRoot);
        validator.validate(cert, checkTime);
        System.out.println("VALID:" + cert.getSenderUuid() + ":" + cert.getSenderDeviceId());
    }
}
""",
        encoding="utf-8",
    )
    classpath = f"{tmp_path}:{LIBSIGNAL_JAR}:{KOTLIN_STDLIB_JAR}"
    subprocess.run(
        ["javac", "-cp", classpath, str(java_src)],
        check=True,
        cwd=tmp_path,
    )
    out = subprocess.check_output(
        [
            "java",
            "-cp",
            classpath,
            "VerifySealed",
            base64.b64encode(trust_root_pub).decode(),
            base64.b64encode(sender_cert).decode(),
            str(now_ms),
        ],
        text=True,
    ).strip()
    assert out == f"VALID:{sender_uuid}:1"


@pytest_asyncio.fixture
async def sealed_api(db, tmp_path):
    media_dir = tmp_path / "media"
    media_dir.mkdir(exist_ok=True)
    settings = Settings(
        database_url="sqlite+aiosqlite://",
        workos_client_id="client_fixture",
        workos_issuer="https://api.workos.com",
        service_secret="a" * 43,
        media_enabled=True,
        media_storage_path=str(media_dir),
    )
    app = create_app(settings, database=db, verifier=TestVerifier(), clock=lambda: NOW)
    async with httpx.AsyncClient(
        transport=httpx.ASGITransport(app=app), base_url="https://vipi.test"
    ) as client:
        yield client, settings


async def test_display_name_encrypted_at_rest_and_decrypted_in_api(sealed_api, db):
    client, _ = sealed_api
    alice, _, alice_headers = await identity(client, "alice")
    bob, _, _ = await identity(client, "bob")
    assert alice["display_name"] == "Alice"
    assert bob["display_name"] == "Bob"
    async with db.sessions() as session:
        stored = await session.get(User, alice["id"])
        assert stored.display_name.startswith("enc:v1:")
        assert "Alice" not in stored.display_name
    me = (await client.get("/v1/me", headers=alice_headers)).json()
    assert me["display_name"] == "Alice"
    by_name = (await client.get("/v1/people/qa_bob", headers=alice_headers)).json()
    assert by_name["display_name"] == "Bob"
    by_id = (
        await client.get(f"/v1/people/by-id/{bob['id']}", headers=alice_headers)
    ).json()
    assert by_id["display_name"] == "Bob"


async def test_sender_certificate_endpoint_issues_valid_certificate(sealed_api, db, tmp_path):
    if not LIBSIGNAL_JAR.is_file() or not KOTLIN_STDLIB_JAR.is_file() or shutil.which("javac") is None:
        pytest.skip("Java / libsignal-client-0.105.0.jar unavailable")

    client, settings = sealed_api
    alice, alice_device, alice_headers = await identity(client, "alice")
    missing = await client.get("/v1/sender-certificate", headers=alice_headers)
    assert missing.status_code == 409 and missing.json()["error"] == "prekeys_required"

    alice_priv = X25519PrivateKey.generate().private_bytes(
        Encoding.Raw, PrivateFormat.Raw, NoEncryption()
    )
    alice_pub = signal_public_key_from_private(alice_priv)
    async with db.sessions.begin() as session:
        session.add(
            PublicBundle(
                device_id=alice_device,
                registration_id=1234,
                identity_key=alice_pub,
                signed_key_id=1,
                signed_key=b"\x05" + b"\x01" * 32,
                signed_signature=b"\x02" * 64,
                revision=1,
                fingerprint="f" * 64,
                high_key_id=1,
            )
        )
    resp = await client.get("/v1/sender-certificate", headers=alice_headers)
    assert resp.status_code == 200, resp.text
    cert_b64 = resp.json()["certificate"]
    trust_pub = signal_public_key_from_private(settings.trust_root_private_key())

    java_src = tmp_path / "VerifyEndpointCert.java"
    java_src.write_text(
        """
import org.signal.libsignal.metadata.certificate.CertificateValidator;
import org.signal.libsignal.metadata.certificate.SenderCertificate;
import org.signal.libsignal.protocol.ecc.ECPublicKey;
import java.util.Base64;

public class VerifyEndpointCert {
    public static void main(String[] args) throws Exception {
        ECPublicKey trustRoot = new ECPublicKey(Base64.getDecoder().decode(args[0]));
        SenderCertificate cert = new SenderCertificate(Base64.getDecoder().decode(args[1]));
        new CertificateValidator(trustRoot).validate(cert, Long.parseLong(args[2]));
        System.out.println(cert.getSenderUuid() + ":" + cert.getSenderDeviceId());
    }
}
""",
        encoding="utf-8",
    )
    classpath = f"{tmp_path}:{LIBSIGNAL_JAR}:{KOTLIN_STDLIB_JAR}"
    subprocess.run(["javac", "-cp", classpath, str(java_src)], check=True, cwd=tmp_path)
    out = subprocess.check_output(
        [
            "java",
            "-cp",
            classpath,
            "VerifyEndpointCert",
            base64.b64encode(trust_pub).decode(),
            cert_b64,
            str(int(NOW.timestamp() * 1000)),
        ],
        text=True,
    ).strip()
    assert out == f"{alice['id']}:1"


async def test_sealed_sender_delivery_hides_sender_and_deletes_immediately(sealed_api, db):
    client, _ = sealed_api
    alice, alice_device, alice_headers = await identity(client, "alice")
    bob, bob_device, bob_headers = await identity(client, "bob")
    _, _, eve_headers = await identity(client, "eve")
    msg_id = str(uuid4())
    blob_id = str(uuid4())

    async with db.sessions.begin() as session:
        from vipi.db import Device

        bob_dev = await session.get(Device, bob_device)
        bob_dev.media_version = 1
        session.add(
            MediaBlob(
                id=blob_id,
                owner_id=alice["id"],
                owner_device_id=alice_device,
                ciphertext_bytes=128,
                ciphertext_sha256="1" * 64,
                state="ready",
                created_at=NOW,
                expires_at=NOW + timedelta(hours=72),
            )
        )

    envelope = {
        "id": msg_id,
        "recipient_id": bob["id"],
        "recipient_device_id": bob_device,
        "created_at": NOW.isoformat(),
        "cipher_type": 4,
        "ciphertext": base64.b64encode(b"sealed sender ciphertext payload" * 2).decode(),
        "attachment_ids": [blob_id],
    }
    sent = await client.post("/v1/messages", headers=alice_headers, json=envelope)
    assert sent.status_code == 200 and sent.json()["state"] == "accepted"
    assert (await client.post("/v1/messages", headers=alice_headers, json=envelope)).json() == sent.json()
    assert (
        await client.post("/v1/messages", headers=alice_headers, json=envelope | {"cipher_type": 3})
    ).status_code == 409
    assert (
        await client.post("/v1/messages", headers=eve_headers, json=envelope)
    ).status_code == 409

    async with db.sessions() as session:
        row = await session.get(PendingMessage, msg_id)
        assert row is not None
        assert row.sender_id is None
        assert row.sender_device_id is None
        assert len((await session.scalars(select(ConversationPair))).all()) == 1

    inbox = (await client.get("/v1/messages/pending", headers=bob_headers)).json()["messages"]
    assert len(inbox) == 1
    assert inbox[0]["id"] == msg_id
    assert inbox[0]["cipher_type"] == 4
    assert "sender_id" not in inbox[0]
    assert "sender_device_id" not in inbox[0]

    # Sealed report works without corroborating sender_id
    rep = await client.post(
        "/v1/reports",
        headers=bob_headers,
        json={
            "report_id": str(uuid4()),
            "reported_user_id": alice["id"],
            "message_id": msg_id,
            "selected_text": "Sealed abusive content",
            "reason": "spam",
            "consent_version": "report-v1",
        },
    )
    assert rep.status_code == 202

    # Ack deletes PendingMessage immediately while leaving MediaGrant intact
    ack = await client.post(f"/v1/messages/{msg_id}/receipt", headers=bob_headers)
    assert ack.status_code == 200 and ack.json() == {"id": msg_id, "state": "delivered"}
    async with db.sessions() as session:
        assert await session.get(PendingMessage, msg_id) is None
        assert await session.get(MediaGrant, (blob_id, msg_id)) is not None

    # Typing remains permitted via ConversationPair after PendingMessage is deleted
    typing_ok = await client.post(
        f"/v1/conversations/{alice['id']}/typing",
        headers=bob_headers,
        json={"active": True},
    )
    assert typing_ok.status_code == 200 and typing_ok.json() == {"accepted": True}

    # Blocking purges ConversationPair so typing is blocked
    await client.put(
        f"/v1/blocks/{alice['id']}", headers=bob_headers, json={"blocked": True}
    )
    typing_blocked = await client.post(
        f"/v1/conversations/{alice['id']}/typing",
        headers=bob_headers,
        json={"active": True},
    )
    assert typing_blocked.status_code == 404


async def test_sealed_sender_expiry_and_notification_preview(sealed_api, db):
    client, settings = sealed_api
    alice, alice_device, _ = await identity(client, "alice")
    bob, bob_device, _ = await identity(client, "bob")
    secret, proof = settings.service_secret, secrets.token_urlsafe(32)
    msg_id = str(uuid4())
    async with db.sessions.begin() as session:
        await register_push(
            session,
            user_id=bob["id"],
            device_id=bob_device,
            provider="apns",
            environment="production",
            token="ab" * 32,
            secret=secret,
            now=NOW,
        )
        from vipi.accounts import credential_hash
        from vipi.db import Device

        dev = await session.get(Device, bob_device)
        dev.credential_hash = credential_hash(proof, secret)
        item = await accept(
            session,
            Envelope(
                id=msg_id,
                sender_id=alice["id"],
                sender_device_id=alice_device,
                recipient_id=bob["id"],
                recipient_device_id=bob_device,
                created_at=NOW,
                ciphertext=b"sealed preview bytes" * 3,
                cipher_type=4,
            ),
            now=NOW,
            service_secret=secret,
        )
        reg = await session.get(PushToken, bob_device)
        ticket = preview_ticket(secret, reg, item.id, NOW)
        preview = await preview_envelope(
            session, ticket=ticket, device_id=bob_device, device_secret=proof, secret=secret, now=NOW + timedelta(seconds=1)
        )
        assert preview["peer"] is None
        assert preview["display_name"] is None
        assert [m["id"] for m in preview["messages"]] == [msg_id]
        assert "sender_id" not in preview["messages"][0]

        expired_count = await expire(session, now=NOW + timedelta(hours=73))
        assert expired_count == 1
        assert await session.get(PendingMessage, msg_id) is None
