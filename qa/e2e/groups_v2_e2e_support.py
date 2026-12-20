#!/usr/bin/env python3
"""Real-boundary Groups v2 scale (55 members) & 3rd-admin deletion support for live 2-phone E2E.

Generates genuine libsignal-client 0.105.0 Curve25519 + Kyber-1024 prekey bundles (including
last-resort Kyber-1024 fallback), seeds 53 real PG16 peers into the disposable PostgreSQL 16
cluster, injects 53 join_requested rows on admin promotion, runs a real HTTP + libsignal-client
3rd admin (`accounts["member"]`) that broadcasts `kind="message"` + `kind="control"` and executes
real FastAPI `DELETE /v1/me` against live PG16, and audits live PG16 state afterwards.
"""

from __future__ import annotations

import base64
from contextlib import ExitStack
from datetime import datetime, timezone
import hashlib
import json
import os
from pathlib import Path
import secrets
import subprocess
import threading
import time
from typing import Any
from urllib.error import HTTPError
from urllib.request import Request, urlopen
from uuid import uuid4
import zlib

LIBSIGNAL_JAVA_SOURCE = r"""
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.signal.libsignal.protocol.IdentityKey;
import org.signal.libsignal.protocol.IdentityKeyPair;
import org.signal.libsignal.protocol.SessionBuilder;
import org.signal.libsignal.protocol.SessionCipher;
import org.signal.libsignal.protocol.SignalProtocolAddress;
import org.signal.libsignal.protocol.ecc.ECKeyPair;
import org.signal.libsignal.protocol.ecc.ECPublicKey;
import org.signal.libsignal.protocol.groups.GroupCipher;
import org.signal.libsignal.protocol.groups.GroupSessionBuilder;
import org.signal.libsignal.protocol.kem.KEMKeyPair;
import org.signal.libsignal.protocol.kem.KEMKeyType;
import org.signal.libsignal.protocol.kem.KEMPublicKey;
import org.signal.libsignal.protocol.message.CiphertextMessage;
import org.signal.libsignal.protocol.message.PreKeySignalMessage;
import org.signal.libsignal.protocol.message.SenderKeyDistributionMessage;
import org.signal.libsignal.protocol.message.SignalMessage;
import org.signal.libsignal.protocol.state.KyberPreKeyRecord;
import org.signal.libsignal.protocol.state.PreKeyBundle;
import org.signal.libsignal.protocol.state.PreKeyRecord;
import org.signal.libsignal.protocol.state.SignedPreKeyRecord;
import org.signal.libsignal.protocol.state.impl.InMemorySignalProtocolStore;

public final class LibSignalE2EWorker {
    private static final Base64.Encoder B64E = Base64.getEncoder();
    private static final Base64.Decoder B64D = Base64.getDecoder();
    private static final SecureRandom RNG = new SecureRandom();

    private static InMemorySignalProtocolStore store = null;
    private static SignalProtocolAddress localAddr = null;

    private static String b64(byte[] raw) {
        return B64E.encodeToString(raw);
    }

    private static byte[] unb64(String s) {
        return B64D.decode(s);
    }

    private static String generateOneBundle(int oneTimeCount, boolean storeLocally) {
        IdentityKeyPair idPair = IdentityKeyPair.generate();
        int regId = 1 + RNG.nextInt(16379);
        long now = System.currentTimeMillis();

        ECKeyPair spk = ECKeyPair.generate();
        byte[] spkSig = idPair.getPrivateKey().calculateSignature(spk.getPublicKey().serialize());
        SignedPreKeyRecord spkRec = new SignedPreKeyRecord(1, now, spk, spkSig);

        KEMKeyPair lrKem = KEMKeyPair.generate(KEMKeyType.KYBER_1024);
        byte[] lrSig = idPair.getPrivateKey().calculateSignature(lrKem.getPublicKey().serialize());
        int lrId = 100001;
        KyberPreKeyRecord lrRec = new KyberPreKeyRecord(lrId, now, lrKem, lrSig);

        if (storeLocally) {
            store = new InMemorySignalProtocolStore(idPair, regId);
            store.storeSignedPreKey(1, spkRec);
            store.storeKyberPreKey(lrId, lrRec);
        }

        StringBuilder otks = new StringBuilder();
        for (int i = 1; i <= oneTimeCount; i++) {
            ECKeyPair ec = ECKeyPair.generate();
            KEMKeyPair kem = KEMKeyPair.generate(KEMKeyType.KYBER_1024);
            byte[] sig = idPair.getPrivateKey().calculateSignature(kem.getPublicKey().serialize());
            if (storeLocally) {
                store.storePreKey(i, new PreKeyRecord(i, ec));
                store.storeKyberPreKey(i, new KyberPreKeyRecord(i, now, kem, sig));
            }
            if (i > 1) otks.append(",");
            otks.append(i)
                .append(":")
                .append(b64(ec.getPublicKey().serialize()))
                .append(":")
                .append(b64(kem.getPublicKey().serialize()))
                .append(":")
                .append(b64(sig));
        }

        return regId
            + "\t" + b64(idPair.getPublicKey().serialize())
            + "\t1"
            + "\t" + b64(spk.getPublicKey().serialize())
            + "\t" + b64(spkSig)
            + "\t" + lrId
            + "\t" + b64(lrKem.getPublicKey().serialize())
            + "\t" + b64(lrSig)
            + "\t" + otks;
    }

    public static void main(String[] args) throws Exception {
        BufferedReader br = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        String line;
        while ((line = br.readLine()) != null) {
            if (line.isEmpty()) continue;
            String[] parts = line.split("\t", -1);
            String cmd = parts[0];
            try {
                switch (cmd) {
                    case "GEN_BUNDLES": {
                        String[] counts = parts[1].split(",");
                        for (String c : counts) {
                            System.out.println(generateOneBundle(Integer.parseInt(c.trim()), false));
                        }
                        System.out.println("END");
                        break;
                    }
                    case "INIT_MEMBER": {
                        String accountId = parts[1].trim().toLowerCase();
                        int otkCount = Integer.parseInt(parts[2].trim());
                        localAddr = new SignalProtocolAddress(accountId, 1);
                        String out = generateOneBundle(otkCount, true);
                        System.out.println("OK\t" + out);
                        break;
                    }
                    case "OPEN_PAIRWISE": {
                        String senderId = parts[1].trim().toLowerCase();
                        int cipherType = Integer.parseInt(parts[2].trim());
                        byte[] ct = unb64(parts[3]);
                        SignalProtocolAddress remote = new SignalProtocolAddress(senderId, 1);
                        SessionCipher cipher = new SessionCipher(store, localAddr, remote);
                        byte[] clear;
                        if (cipherType == 3) {
                            clear = cipher.decrypt(new PreKeySignalMessage(ct));
                        } else if (cipherType == 2) {
                            clear = cipher.decrypt(new SignalMessage(ct));
                        } else {
                            throw new IllegalArgumentException("Unsupported cipher type: " + cipherType);
                        }
                        System.out.println("OK\t" + b64(clear));
                        break;
                    }
                    case "PROCESS_SKDM": {
                        String senderId = parts[1].trim().toLowerCase();
                        byte[] skdmBytes = unb64(parts[2]);
                        SignalProtocolAddress remote = new SignalProtocolAddress(senderId, 1);
                        new GroupSessionBuilder(store).process(remote, new SenderKeyDistributionMessage(skdmBytes));
                        System.out.println("OK");
                        break;
                    }
                    case "DECRYPT_BROADCAST": {
                        String senderId = parts[1].trim().toLowerCase();
                        byte[] ct = unb64(parts[2]);
                        SignalProtocolAddress remote = new SignalProtocolAddress(senderId, 1);
                        byte[] clear = new GroupCipher(store, remote).decrypt(ct);
                        System.out.println("OK\t" + b64(clear));
                        break;
                    }
                    case "HAS_SESSION": {
                        String peerId = parts[1].trim().toLowerCase();
                        boolean has = store.containsSession(new SignalProtocolAddress(peerId, 1));
                        System.out.println("OK\t" + (has ? "1" : "0"));
                        break;
                    }
                    case "ESTABLISH_PEER": {
                        String peerId = parts[1].trim().toLowerCase();
                        int regId = Integer.parseInt(parts[2]);
                        IdentityKey idKey = new IdentityKey(unb64(parts[3]), 0);
                        int spkId = Integer.parseInt(parts[4]);
                        ECPublicKey spkPub = new ECPublicKey(unb64(parts[5]));
                        byte[] spkSig = unb64(parts[6]);
                        int otkId = Integer.parseInt(parts[7]);
                        ECPublicKey otkPub = otkId >= 0 ? new ECPublicKey(unb64(parts[8])) : null;
                        int effOtkId = otkId >= 0 ? otkId : PreKeyBundle.NULL_PRE_KEY_ID;
                        int kemId = Integer.parseInt(parts[9]);
                        KEMPublicKey kemPub = new KEMPublicKey(unb64(parts[10]));
                        byte[] kemSig = unb64(parts[11]);
                        PreKeyBundle bundle = new PreKeyBundle(
                            regId, 1, effOtkId, otkPub, spkId, spkPub, spkSig, idKey, kemId, kemPub, kemSig
                        );
                        new SessionBuilder(store, new SignalProtocolAddress(peerId, 1), localAddr).process(bundle);
                        System.out.println("OK");
                        break;
                    }
                    case "CREATE_SENDER_KEY": {
                        UUID groupId = UUID.fromString(parts[1].trim());
                        byte[] skdm = new GroupSessionBuilder(store).create(localAddr, groupId).serialize();
                        System.out.println("OK\t" + b64(skdm));
                        break;
                    }
                    case "SEAL_PAIRWISE": {
                        String peerId = parts[1].trim().toLowerCase();
                        byte[] plain = unb64(parts[2]);
                        CiphertextMessage msg =
                            new SessionCipher(store, localAddr, new SignalProtocolAddress(peerId, 1)).encrypt(plain);
                        System.out.println("OK\t" + msg.getType() + "\t" + b64(msg.serialize()));
                        break;
                    }
                    case "ENCRYPT_BROADCAST": {
                        UUID groupId = UUID.fromString(parts[1].trim());
                        byte[] plain = unb64(parts[2]);
                        CiphertextMessage msg = new GroupCipher(store, localAddr).encrypt(groupId, plain);
                        System.out.println("OK\t" + msg.getType() + "\t" + b64(msg.serialize()));
                        break;
                    }
                    case "ENCRYPT_TITLE": {
                        byte[] titleBytes = unb64(parts[1]);
                        byte[] key = unb64(parts[2]);
                        byte[] iv = new byte[12];
                        RNG.nextBytes(iv);
                        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
                        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
                        byte[] ct = c.doFinal(titleBytes);
                        byte[] combined = new byte[12 + ct.length];
                        System.arraycopy(iv, 0, combined, 0, 12);
                        System.arraycopy(ct, 0, combined, 12, ct.length);
                        System.out.println("OK\t" + b64(combined));
                        break;
                    }
                    case "QUIT":
                        System.out.println("BYE");
                        return;
                    default:
                        System.out.println("ERR\tUnknown command: " + cmd);
                }
            } catch (Throwable t) {
                String msg = t.getClass().getName() + ": " + String.valueOf(t.getMessage());
                System.out.println("ERR\t" + msg.replace('\n', ' ').replace('\r', ' '));
            }
            System.out.flush();
        }
    }
}
"""


def _find_gradle_jars() -> tuple[Path, Path]:
    gradle_home = Path(os.environ.get("GRADLE_USER_HOME", str(Path.home() / ".gradle")))
    modules_dir = gradle_home / "caches" / "modules-2" / "files-2.1"
    libsignal_jars = sorted(
        modules_dir.glob(
            "org.signal/libsignal-client/0.105.0/*/libsignal-client-0.105.0.jar"
        )
    )
    if not libsignal_jars:
        libsignal_jars = sorted(
            modules_dir.glob("org.signal/libsignal-client/*/*/libsignal-client-*.jar")
        )
    if not libsignal_jars:
        raise RuntimeError(f"Could not find libsignal-client JAR under {modules_dir}")
    kotlin_jars = sorted(
        modules_dir.glob(
            "org.jetbrains.kotlin/kotlin-stdlib/2.*/*/kotlin-stdlib-2.*.jar"
        )
    )
    if not kotlin_jars:
        kotlin_jars = sorted(
            modules_dir.glob(
                "org.jetbrains.kotlin/kotlin-stdlib/*/*/kotlin-stdlib-*.jar"
            )
        )
    if not kotlin_jars:
        raise RuntimeError(f"Could not find kotlin-stdlib JAR under {modules_dir}")
    return libsignal_jars[-1], kotlin_jars[-1]


class LibSignalE2EWorkerClient:
    """Persistent Java 21 process backed by real libsignal-client 0.105.0 JNI."""

    def __init__(self, run_dir: Path) -> None:
        self._lock = threading.Lock()
        libsignal_jar, kotlin_jar = _find_gradle_jars()
        src_path = run_dir / "LibSignalE2EWorker.java"
        src_path.write_text(LIBSIGNAL_JAVA_SOURCE, encoding="utf-8")
        classpath = f"{libsignal_jar}:{kotlin_jar}"
        self._proc = subprocess.Popen(
            ["java", "-cp", classpath, str(src_path)],
            stdin=subprocess.PIPE,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
            bufsize=1,
        )

    def close(self) -> None:
        if self._proc.poll() is None:
            try:
                assert self._proc.stdin is not None
                self._proc.stdin.write("QUIT\n")
                self._proc.stdin.flush()
                self._proc.wait(timeout=5)
            except Exception:
                self._proc.kill()
                self._proc.wait(timeout=5)

    def _call(self, line: str) -> list[str]:
        with self._lock:
            assert self._proc.stdin is not None and self._proc.stdout is not None
            self._proc.stdin.write(line + "\n")
            self._proc.stdin.flush()
            resp = self._proc.stdout.readline()
            if not resp:
                stderr_out = self._proc.stderr.read() if self._proc.stderr else ""
                raise RuntimeError(
                    f"LibSignalE2EWorker exited unexpectedly: {stderr_out[-2000:]}"
                )
            parts = resp.rstrip("\r\n").split("\t")
            if parts[0] != "OK":
                raise RuntimeError(
                    f"LibSignalE2EWorker error on '{line[:40]}': {resp.strip()}"
                )
            return parts[1:]

    @staticmethod
    def _parse_bundle_fields(fields: list[str]) -> dict[str, Any]:
        otks: list[dict[str, Any]] = []
        if len(fields) > 8 and fields[8]:
            for item in fields[8].split(","):
                kid, ec_b64, kem_b64, sig_b64 = item.split(":")
                otks.append(
                    {
                        "id": int(kid),
                        "ec_key": ec_b64,
                        "key": kem_b64,
                        "signature": sig_b64,
                    }
                )
        return {
            "registration_id": int(fields[0]),
            "identity_key": fields[1],
            "signed": {
                "id": int(fields[2]),
                "key": fields[3],
                "signature": fields[4],
            },
            "last_resort_kem": {
                "key_id": int(fields[5]),
                "public_key": fields[6],
                "signature": fields[7],
            },
            "one_time": otks,
        }

    def generate_bundles(self, one_time_counts: list[int]) -> list[dict[str, Any]]:
        with self._lock:
            assert self._proc.stdin is not None and self._proc.stdout is not None
            csv_counts = ",".join(str(c) for c in one_time_counts)
            self._proc.stdin.write(f"GEN_BUNDLES\t{csv_counts}\n")
            self._proc.stdin.flush()
            bundles: list[dict[str, Any]] = []
            while True:
                line = self._proc.stdout.readline()
                if not line:
                    stderr_out = self._proc.stderr.read() if self._proc.stderr else ""
                    raise RuntimeError(
                        f"LibSignalE2EWorker crashed during GEN_BUNDLES: {stderr_out[-2000:]}"
                    )
                stripped = line.rstrip("\r\n")
                if stripped == "END":
                    break
                if stripped.startswith("ERR\t"):
                    raise RuntimeError(f"GEN_BUNDLES failed: {stripped}")
                bundles.append(self._parse_bundle_fields(stripped.split("\t")))
            if len(bundles) != len(one_time_counts):
                raise RuntimeError(
                    f"Expected {len(one_time_counts)} bundles, got {len(bundles)}"
                )
            return bundles

    def init_member(self, account_id: str, one_time_count: int = 10) -> dict[str, Any]:
        fields = self._call(f"INIT_MEMBER\t{account_id}\t{one_time_count}")
        return self._parse_bundle_fields(fields)

    def open_pairwise(
        self, sender_id: str, cipher_type: int, ciphertext_b64: str
    ) -> bytes:
        (plain_b64,) = self._call(
            f"OPEN_PAIRWISE\t{sender_id}\t{cipher_type}\t{ciphertext_b64}"
        )
        return base64.b64decode(plain_b64)

    def process_skdm(self, sender_id: str, skdm_b64: str) -> None:
        self._call(f"PROCESS_SKDM\t{sender_id}\t{skdm_b64}")

    def decrypt_broadcast(self, sender_id: str, ciphertext_b64: str) -> bytes:
        (plain_b64,) = self._call(f"DECRYPT_BROADCAST\t{sender_id}\t{ciphertext_b64}")
        return base64.b64decode(plain_b64)

    def has_session(self, peer_id: str) -> bool:
        (flag,) = self._call(f"HAS_SESSION\t{peer_id}")
        return flag == "1"

    def establish_peer(self, bundle: dict[str, Any]) -> None:
        peer_id = bundle["user_id"]
        reg_id = bundle["registration_id"]
        id_pub = bundle["identity_key"]
        signed = bundle["signed"]
        otk = bundle.get("one_time")
        lr = bundle.get("last_resort_kem")
        if isinstance(otk, dict):
            otk_id = int(otk["id"])
            otk_ec = otk["ec_key"]
            kem_id = int(otk["id"])
            kem_pub = otk["key"]
            kem_sig = otk["signature"]
        elif isinstance(lr, dict):
            otk_id = -1
            otk_ec = ""
            kem_id = int(lr["key_id"])
            kem_pub = lr["public_key"]
            kem_sig = lr["signature"]
        else:
            raise RuntimeError(
                f"Claimed bundle missing both one_time and last_resort_kem: {bundle}"
            )
        self._call(
            "\t".join(
                [
                    "ESTABLISH_PEER",
                    peer_id,
                    str(reg_id),
                    id_pub,
                    str(signed["id"]),
                    signed["key"],
                    signed["signature"],
                    str(otk_id),
                    otk_ec,
                    str(kem_id),
                    kem_pub,
                    kem_sig,
                ]
            )
        )

    def create_sender_key(self, group_id: str) -> str:
        (skdm_b64,) = self._call(f"CREATE_SENDER_KEY\t{group_id}")
        return skdm_b64

    def seal_pairwise(self, peer_id: str, plaintext: bytes) -> tuple[int, str]:
        ctype, ct_b64 = self._call(
            f"SEAL_PAIRWISE\t{peer_id}\t{base64.b64encode(plaintext).decode('ascii')}"
        )
        return int(ctype), ct_b64

    def encrypt_broadcast(self, group_id: str, plaintext: bytes) -> tuple[int, str]:
        ctype, ct_b64 = self._call(
            f"ENCRYPT_BROADCAST\t{group_id}\t{base64.b64encode(plaintext).decode('ascii')}"
        )
        return int(ctype), ct_b64

    def encrypt_title(self, title: str, key_bytes: bytes) -> str:
        (ct_b64,) = self._call(
            f"ENCRYPT_TITLE\t{base64.b64encode(title.encode('utf-8')).decode('ascii')}\t"
            f"{base64.b64encode(key_bytes).decode('ascii')}"
        )
        return ct_b64


def compute_v2_roster_hash(
    group_id: str, revision: int, members: list[tuple[str, str]]
) -> str:
    """Canonical epoch-free GroupsV2RosterHash matching Kotlin & Swift byte-for-byte."""
    gid = group_id.strip().lower()
    ordered = sorted(
        (uid.strip().lower(), role.strip().lower()) for uid, role in members
    )
    lines = ["vipi-group-roster-v2", gid, str(revision)]
    lines.extend(f"{uid}:{role}" for uid, role in ordered)
    digest = hashlib.sha256(("\n".join(lines) + "\n").encode("utf-8")).digest()
    return base64.b64encode(digest).decode("ascii")


def _http_json(
    method: str,
    url: str,
    *,
    bearer: str,
    device_id: str | None = None,
    device_secret: str | None = None,
    body: dict[str, Any] | None = None,
    timeout: float = 20.0,
) -> tuple[int, dict[str, Any]]:
    raw_body = (
        json.dumps(body, separators=(",", ":")).encode("utf-8")
        if body is not None
        else None
    )
    headers = {
        "Authorization": f"Bearer {bearer}",
        "X-Vipi-Group-Protocol": "2",
    }
    if device_id and device_secret:
        headers["X-Vipi-Device-ID"] = device_id
        headers["X-Vipi-Device-Secret"] = device_secret
    if raw_body is not None:
        headers["Content-Type"] = "application/json"
    req = Request(url, data=raw_body, headers=headers, method=method)
    try:
        with urlopen(req, timeout=timeout) as resp:
            data = resp.read()
            parsed = json.loads(data.decode("utf-8")) if data else {}
            return resp.status, parsed
    except HTTPError as err:
        raw = err.read()
        try:
            parsed = json.loads(raw.decode("utf-8")) if raw else {}
        except Exception:
            parsed = {"raw": raw.decode("utf-8", errors="replace")}
        return err.code, parsed


def _run_pg_python(backend_dir: Path, code: str, *args: str, timeout: int = 45) -> str:
    venv_python = backend_dir / "backend/.venv/bin/python"
    proc = subprocess.run(
        [str(venv_python), "-c", code, *args],
        capture_output=True,
        text=True,
        timeout=timeout,
    )
    if proc.returncode != 0:
        raise RuntimeError(
            f"PG16 helper failed (rc={proc.returncode}):\n"
            f"--- stdout ---\n{proc.stdout[-3000:]}\n"
            f"--- stderr ---\n{proc.stderr[-3000:]}"
        )
    return proc.stdout.strip()


def seed_53_pg16_peers(
    *,
    backend_dir: Path,
    pg_sock_dir: Path,
    run_dir: Path,
    run_id: str,
    worker: LibSignalE2EWorkerClient,
    count: int = 53,
    last_resort_only_count: int = 3,
) -> list[dict[str, str]]:
    """Seed 53 real PG16 users + active v2 devices + Curve25519/Kyber-1024 bundles & prekeys."""
    one_time_counts = [2] * (count - last_resort_only_count) + [
        0
    ] * last_resort_only_count
    bundles = worker.generate_bundles(one_time_counts)
    peers_payload: list[dict[str, Any]] = []
    for idx, bundle in enumerate(bundles):
        user_id = str(uuid4())
        device_id = str(uuid4())
        suffix = f"{run_id[:6]}_{idx:02d}"
        peers_payload.append(
            {
                "user_id": user_id,
                "device_id": device_id,
                "subject": f"user_scale55_{suffix}",
                "username": f"vsc_{suffix}",
                "display_name": f"Scale Peer {idx + 1:02d}",
                "credential_hash": hashlib.sha256(secrets.token_bytes(32)).hexdigest(),
                "fingerprint": hashlib.sha256(device_id.encode("ascii")).hexdigest(),
                "bundle": bundle,
            }
        )

    seed_json_path = run_dir / "seeded-53-peers.json"
    seed_json_path.write_text(json.dumps(peers_payload), encoding="utf-8")

    pg_code = """
import asyncio, base64, json, sys
from datetime import UTC, datetime
import asyncpg

async def main(sock_dir, json_path):
    peers = json.loads(open(json_path, "r", encoding="utf-8").read())
    now = datetime.now(UTC)
    conn = await asyncpg.connect(user="vipi", database="postgres", host=sock_dir)
    try:
        async with conn.transaction():
            for p in peers:
                b = p["bundle"]
                signed = b["signed"]
                lr = b["last_resort_kem"]
                otks = b["one_time"]
                high_key_id = max((k["id"] for k in otks), default=0)
                await conn.execute(
                    "INSERT INTO users (id, subject, minimum_auth_time, username, display_name, created_at, "
                    "cardless_trial_started_at, cardless_trial_ends_at, deleted, suspended) "
                    "VALUES ($1, $2, 0, $3, $4, $5, $5, $5, FALSE, FALSE)",
                    p["user_id"], p["subject"], p["username"], p["display_name"], now,
                )
                await conn.execute(
                    "INSERT INTO devices (id, user_id, credential_hash, chat_features_v1_until, "
                    "media_version, group_protocol_version, active, created_at) "
                    "VALUES ($1, $2, $3, NULL, 1, 2, TRUE, $4)",
                    p["device_id"], p["user_id"], p["credential_hash"], now,
                )
                await conn.execute(
                    "INSERT INTO public_bundles (device_id, registration_id, identity_key, signed_key_id, "
                    "signed_key, signed_signature, revision, fingerprint, high_key_id, "
                    "last_resort_kem_id, last_resort_kem_public, last_resort_kem_signature) "
                    "VALUES ($1, $2, $3, $4, $5, $6, 1, $7, $8, $9, $10, $11)",
                    p["device_id"],
                    int(b["registration_id"]),
                    base64.b64decode(b["identity_key"]),
                    int(signed["id"]),
                    base64.b64decode(signed["key"]),
                    base64.b64decode(signed["signature"]),
                    p["fingerprint"],
                    high_key_id,
                    int(lr["key_id"]),
                    base64.b64decode(lr["public_key"]),
                    base64.b64decode(lr["signature"]),
                )
                for otk in otks:
                    await conn.execute(
                        "INSERT INTO public_prekeys (device_id, key_id, ec_key, kem_key, kem_signature) "
                        "VALUES ($1, $2, $3, $4, $5)",
                        p["device_id"],
                        int(otk["id"]),
                        base64.b64decode(otk["ec_key"]),
                        base64.b64decode(otk["key"]),
                        base64.b64decode(otk["signature"]),
                    )
        print(len(peers))
    finally:
        await conn.close()

asyncio.run(main(sys.argv[1], sys.argv[2]))
"""
    inserted = int(
        _run_pg_python(backend_dir, pg_code, str(pg_sock_dir), str(seed_json_path))
    )
    if inserted != count:
        raise RuntimeError(f"Expected {count} seeded PG16 peers, inserted {inserted}")
    return [
        {
            "user_id": p["user_id"],
            "device_id": p["device_id"],
            "username": p["username"],
        }
        for p in peers_payload
    ]


def register_third_admin_account(
    *,
    relay_url: str,
    member_account: dict[str, str],
    worker: LibSignalE2EWorkerClient,
) -> dict[str, Any]:
    """Register the 3rd admin (`accounts['member']`) via REAL HTTP + real libsignal PQXDH keys."""
    bearer = member_account["access_token"]
    status, profile = _http_json(
        "PUT",
        f"{relay_url}/v1/me",
        bearer=bearer,
        body={"username": member_account["username"], "display_name": "Vipi 3rd Admin"},
    )
    if status not in (200, 201):
        raise RuntimeError(f"3rd admin PUT /v1/me failed ({status}): {profile}")
    account_id = str(profile["id"]).lower()

    device_id = str(uuid4()).lower()
    device_secret = (
        base64.urlsafe_b64encode(secrets.token_bytes(32)).decode("ascii").rstrip("=")
    )
    status, dev = _http_json(
        "POST",
        f"{relay_url}/v1/devices",
        bearer=bearer,
        body={
            "device_id": device_id,
            "secret": device_secret,
            "replace_active": False,
            "group_protocol_version": 2,
        },
    )
    if status not in (200, 201):
        raise RuntimeError(f"3rd admin POST /v1/devices failed ({status}): {dev}")

    bundle = worker.init_member(account_id, one_time_count=10)
    pub_body = {
        "revision": 1,
        "registration_id": bundle["registration_id"],
        "identity_key": bundle["identity_key"],
        "signed": bundle["signed"],
        "one_time": bundle["one_time"],
        "last_resort_kem": bundle["last_resort_kem"],
    }
    status, inv = _http_json(
        "PUT",
        f"{relay_url}/v1/keys",
        bearer=bearer,
        device_id=device_id,
        device_secret=device_secret,
        body=pub_body,
    )
    if status != 200 or inv.get("revision") != 1 or not inv.get("has_last_resort_kem"):
        raise RuntimeError(f"3rd admin PUT /v1/keys failed ({status}): {inv}")

    return {
        "account_id": account_id,
        "subject": member_account["subject"],
        "username": member_account["username"],
        "access_token": bearer,
        "device_id": device_id,
        "device_secret": device_secret,
    }


def _execute_real_delete_me_on_live_pg16(
    *,
    backend_dir: Path,
    pg_sock_dir: Path,
    relay_url: str,
    relay_auth: dict[str, str],
    member_info: dict[str, Any],
) -> dict[str, Any]:
    """Execute REAL FastAPI `DELETE /v1/me` (routes_profile.py -> request_deletion -> revoke_memberships)
    against the exact live disposable PG16 cluster using the 3rd admin's signed RS256 JWT.
    """
    receipt_secret = secrets.token_urlsafe(32)[:43]
    while len(receipt_secret) < 43:
        receipt_secret += "a"

    code = """
import asyncio, json, secrets, sys
from pathlib import Path
import httpx

sys.path.insert(0, str(Path(sys.argv[1]) / "backend"))
from vipi.api import create_app
from vipi.auth import WorkOSVerifier
from vipi.config import Settings
from vipi.db import Database
from vipi.identity_authorities import FALLSOFT_VIPI, IdentityAuthority

async def main(backend_dir, sock_dir, relay_url, issuer, client_id, subject, account_id, bearer, receipt_secret):
    db_url = f"postgresql+asyncpg://vipi@/postgres?host={sock_dir}"
    authority = IdentityAuthority(
        "local-native-pair-test",
        client_id,
        issuer,
        relay_url.rstrip("/") + "/qa-auth/jwks",
    )
    settings = Settings(
        _env_file=None,
        _env_prefix="VIPI_PAIR_DISABLED_",
        database_url=db_url,
        workos_client_id=FALLSOFT_VIPI.client_id,
        workos_issuer=FALLSOFT_VIPI.issuer,
        shared_identity_transition_enabled=False,
        service_secret=secrets.token_urlsafe(32),
        environment="native-qa",
        allowed_subjects=frozenset([subject]),
        enforce_subscriptions=False,
        groups_enabled=True,
        chat_features_enabled=True,
        account_deletion_enabled=True,
        global_deletion_enabled=False,
    ).model_copy(
        update={
            "workos_client_id": client_id,
            "workos_issuer": issuer,
        }
    )
    db = Database(db_url)
    verifier = WorkOSVerifier(settings, authority=authority)
    try:
        app = create_app(settings, database=db, verifier=verifier)
        transport = httpx.ASGITransport(app=app)
        async with httpx.AsyncClient(transport=transport, base_url="http://127.0.0.1") as client:
            resp = await client.request(
                "DELETE",
                "/v1/me",
                headers={"Authorization": f"Bearer {bearer}"},
                json={"account_id": account_id, "receipt_secret": receipt_secret},
            )
            print(json.dumps({"status_code": resp.status_code, "body": resp.json()}))
    finally:
        await verifier.close()
        await db.close()

asyncio.run(main(*sys.argv[1:]))
"""
    raw = _run_pg_python(
        backend_dir,
        code,
        str(backend_dir),
        str(pg_sock_dir),
        relay_url,
        relay_auth["issuer"],
        relay_auth["client_id"],
        member_info["subject"],
        member_info["account_id"],
        member_info["access_token"],
        receipt_secret,
        timeout=30,
    )
    result = json.loads(raw)
    if (
        result.get("status_code") != 202
        or result.get("body", {}).get("status") != "deleted"
    ):
        raise RuntimeError(f"Real DELETE /v1/me failed: {result}")
    return result


def start_groups_v2_e2e_sidecar(
    *,
    backend_dir: Path,
    pg_sock_dir: Path,
    relay_url: str,
    relay_auth: dict[str, str],
    seeded_peers: list[dict[str, str]],
    member_info: dict[str, Any],
    ios_username: str,
    android_username: str,
    deleted_admin_title: str,
    worker: LibSignalE2EWorkerClient,
    log_fn,
    stack: ExitStack,
) -> dict[str, Any]:
    """Run live PG16 sidecar orchestrating:
    1. Injecting 53 real `join_requested` rows when iPhone SE becomes admin in the v2 group.
    2. Running the real 3rd Admin (`accounts['member']`): accept invite -> open Pixel 6 SKDM +
       BootstrapRosterPacket -> sync ROLE_CHANGED -> distribute member's own SKDM to Pixel 6 &
       iPhone SE -> wait for `E2E_S6_FIRE_ADMIN_DELETE` trigger -> rename title -> broadcast
       `kind="message"` + `kind="control"` -> call REAL `DELETE /v1/me` on live PG16!
    """
    stop_event = threading.Event()
    state: dict[str, Any] = {
        "join_requests_injected": False,
        "join_requests_group_id": None,
        "join_requests_count": 0,
        "third_admin_joined": False,
        "third_admin_skdm_delivered": False,
        "third_admin_deleted": False,
        "third_admin_non_control_seq": None,
        "third_admin_control_seq": None,
        "third_admin_control_to_revision": None,
        "third_admin_delete_http_status": None,
        "error": None,
    }

    def inject_53_join_requests_if_ready() -> tuple[str | None, str | None, str | None]:
        pg_code = """
import asyncio, json, sys
from datetime import UTC, datetime, timedelta
from uuid import uuid4
import asyncpg

async def main(sock_dir, ios_username, android_username, peer_ids_json):
    peer_ids = json.loads(peer_ids_json)
    conn = await asyncpg.connect(user="vipi", database="postgres", host=sock_dir)
    try:
        ios_id = await conn.fetchval("SELECT id FROM users WHERE username = $1", ios_username)
        android_id = await conn.fetchval("SELECT id FROM users WHERE username = $1", android_username)
        if not ios_id or not android_id:
            print(json.dumps({"ready": False}))
            return
        row = await conn.fetchrow(
            "SELECT cg.id FROM chat_groups cg "
            "JOIN group_members gm ON gm.group_id = cg.id "
            "WHERE cg.state = 'active' AND cg.protocol_version = 2 "
            "AND gm.user_id = $1 AND gm.role = 'admin' "
            "ORDER BY cg.created_at DESC LIMIT 1",
            ios_id,
        )
        if not row:
            print(json.dumps({"ready": False}))
            return
        group_id = row["id"]
        now = datetime.now(UTC)
        exp = now + timedelta(days=7)
        async with conn.transaction():
            for pid in peer_ids:
                await conn.execute(
                    "INSERT INTO group_invitations "
                    "(id, group_id, user_id, invited_by, state, encrypted_title, created_at, expires_at) "
                    "VALUES ($1, $2, $3, $4, 'join_requested', NULL, $5, $6)",
                    str(uuid4()), group_id, pid, android_id, now, exp,
                )
        print(json.dumps({"ready": True, "group_id": group_id, "ios_id": ios_id, "android_id": android_id}))
    finally:
        await conn.close()

asyncio.run(main(sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4]))
"""
        peer_ids = [p["user_id"] for p in seeded_peers]
        out = json.loads(
            _run_pg_python(
                backend_dir,
                pg_code,
                str(pg_sock_dir),
                ios_username,
                android_username,
                json.dumps(peer_ids),
            )
        )
        if out.get("ready"):
            return out["group_id"], out["android_id"], out["ios_id"]
        return None, None, None

    def query_pg16_trigger_ready(
        group_id: str, member_id: str, member_device_id: str
    ) -> bool:
        pg_code = """
import asyncio, json, sys
import asyncpg

async def main(sock_dir, group_id, member_id, member_device_id):
    conn = await asyncpg.connect(user="vipi", database="postgres", host=sock_dir)
    try:
        skdm_pending = await conn.fetchval(
            "SELECT COUNT(*) FROM pending_messages "
            "WHERE group_id = $1 AND sender_id = $2 AND group_kind = 'skdm' AND state = 'accepted'",
            group_id, member_id,
        )
        direct_trigger = await conn.fetchval(
            "SELECT COUNT(*) FROM pending_messages "
            "WHERE recipient_device_id = $1 AND group_id IS NULL AND state = 'accepted'",
            member_device_id,
        )
        print(json.dumps({"skdm_pending": int(skdm_pending), "direct_trigger": int(direct_trigger)}))
    finally:
        await conn.close()

asyncio.run(main(sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4]))
"""
        res = json.loads(
            _run_pg_python(
                backend_dir,
                pg_code,
                str(pg_sock_dir),
                group_id,
                member_id,
                member_device_id,
            )
        )
        return res["skdm_pending"] == 0 and res["direct_trigger"] > 0

    def loop() -> None:
        try:
            group_id: str | None = None
            android_id: str | None = None
            ios_id: str | None = None

            # Phase 1: Wait for iPhone SE to be promoted to admin in Scenario 6, then inject 53 join_requests.
            while not stop_event.is_set() and group_id is None:
                group_id, android_id, ios_id = inject_53_join_requests_if_ready()
                if group_id is None:
                    stop_event.wait(0.35)
            if stop_event.is_set() or group_id is None:
                return
            assert android_id is not None and ios_id is not None
            state["join_requests_injected"] = True
            state["join_requests_group_id"] = group_id
            state["join_requests_count"] = len(seeded_peers)
            log_fn(
                f"[Sidecar] Injected {len(seeded_peers)} real join_requested rows into v2 group {group_id}"
            )

            # Phase 2: Wait for Pixel 6 to invite 3rd Admin (`member`) into `group_id`.
            bearer = member_info["access_token"]
            m_id = member_info["account_id"]
            m_dev = member_info["device_id"]
            m_sec = member_info["device_secret"]

            invite_obj: dict[str, Any] | None = None
            while not stop_event.is_set() and invite_obj is None:
                st, listing = _http_json(
                    "GET",
                    f"{relay_url}/v1/groups",
                    bearer=bearer,
                    device_id=m_dev,
                    device_secret=m_sec,
                )
                if st == 200:
                    for inv in listing.get("invitations", []):
                        if str(inv.get("group_id", "")).lower() == group_id.lower():
                            invite_obj = inv
                            break
                if invite_obj is None:
                    stop_event.wait(0.4)
            if stop_event.is_set() or invite_obj is None:
                return

            inv_id = str(invite_obj["id"]).lower()
            inv_epoch = int(invite_obj["epoch"])
            st, accepted = _http_json(
                "POST",
                f"{relay_url}/v1/groups/{group_id}/invitations/{inv_id}/accept",
                bearer=bearer,
                device_id=m_dev,
                device_secret=m_sec,
                body={"request_id": str(uuid4()), "expected_epoch": inv_epoch},
            )
            if st != 200:
                raise RuntimeError(f"3rd admin accept invite failed ({st}): {accepted}")
            state["third_admin_joined"] = True
            log_fn(f"[Sidecar] 3rd Admin ({m_id}) accepted invite into {group_id}")

            # Wait for Pixel 6 to approve join & promote 3rd Admin to role == "admin".
            detail_snap: dict[str, Any] | None = None
            while not stop_event.is_set():
                st, snap = _http_json(
                    "GET",
                    f"{relay_url}/v1/groups/{group_id}",
                    bearer=bearer,
                    device_id=m_dev,
                    device_secret=m_sec,
                )
                if st == 200:
                    me_member = next(
                        (
                            m
                            for m in snap.get("members", [])
                            if str(m["user_id"]).lower() == m_id
                        ),
                        None,
                    )
                    if me_member and me_member.get("role") == "admin":
                        detail_snap = snap
                        break
                stop_event.wait(0.35)
            if stop_event.is_set() or detail_snap is None:
                return

            # Open Pixel 6's incoming pairwise SKDM + BootstrapRosterPacket from /v1/messages/pending!
            bootstrap_pkt: dict[str, Any] | None = None
            while not stop_event.is_set() and bootstrap_pkt is None:
                st, pending_resp = _http_json(
                    "GET",
                    f"{relay_url}/v1/messages/pending",
                    bearer=bearer,
                    device_id=m_dev,
                    device_secret=m_sec,
                )
                if st == 200:
                    ack_ids: list[str] = []
                    for msg in pending_resp.get("messages", []):
                        if (
                            str(msg.get("group_id") or "").lower() == group_id.lower()
                            and msg.get("group_kind") == "skdm"
                            and str(msg.get("sender_id") or "").lower()
                            == android_id.lower()
                        ):
                            clear = worker.open_pairwise(
                                android_id, int(msg["cipher_type"]), msg["ciphertext"]
                            )
                            skdm_payload = json.loads(clear.decode("utf-8"))
                            worker.process_skdm(android_id, skdm_payload["skdm_b64"])
                            if skdm_payload.get("bootstrap_roster_zlib"):
                                raw_zlib = base64.b64decode(
                                    skdm_payload["bootstrap_roster_zlib"]
                                )
                                bootstrap_pkt = json.loads(
                                    zlib.decompress(raw_zlib).decode("utf-8")
                                )
                            ack_ids.append(str(msg["id"]))
                    if ack_ids:
                        _http_json(
                            "POST",
                            f"{relay_url}/v1/messages/ack",
                            bearer=bearer,
                            device_id=m_dev,
                            device_secret=m_sec,
                            body={"message_ids": ack_ids},
                        )
                if bootstrap_pkt is None:
                    stop_event.wait(0.35)
            if stop_event.is_set() or bootstrap_pkt is None:
                return

            # Sync Pixel 6's ROLE_CHANGED control from /v1/groups/{id}/broadcast so we have the exact
            # current revision (rev_after_role) and roster hash before broadcasting TITLE_ROTATED!
            current_rev = int(bootstrap_pkt["revision"])
            current_members: dict[str, str] = {
                str(m["user_id"]).lower(): str(m["role"]).lower()
                for m in bootstrap_pkt["members"]
            }
            while not stop_event.is_set() and current_members.get(m_id) != "admin":
                st, bcast_page = _http_json(
                    "GET",
                    f"{relay_url}/v1/groups/{group_id}/broadcast?after_seq=0&limit=100",
                    bearer=bearer,
                    device_id=m_dev,
                    device_secret=m_sec,
                )
                if st == 200:
                    for item in bcast_page.get("messages", []):
                        if (
                            item.get("kind") == "control"
                            and str(item.get("sender_id", "")).lower()
                            == android_id.lower()
                        ):
                            try:
                                clear = worker.decrypt_broadcast(
                                    android_id, item["ciphertext"]
                                )
                                ctrl = json.loads(clear.decode("utf-8"))
                            except Exception:
                                continue
                            if (
                                ctrl.get("action") == "role_changed"
                                and int(ctrl.get("from_revision", -1)) == current_rev
                            ):
                                for rc in ctrl.get("delta", {}).get("role_changed", []):
                                    current_members[str(rc["user_id"]).lower()] = str(
                                        rc["role"]
                                    ).lower()
                                current_rev = int(ctrl["to_revision"])
                if current_members.get(m_id) != "admin":
                    stop_event.wait(0.35)
            if stop_event.is_set():
                return

            log_fn(
                f"[Sidecar] 3rd Admin synced ROLE_CHANGED (rev={current_rev}, members={len(current_members)}). "
                "Distributing 3rd Admin SKDM to Pixel 6 and iPhone SE"
            )

            # Refresh detail snapshot to get exact current epoch & device IDs for Pixel 6 and iPhone SE.
            st, detail_snap = _http_json(
                "GET",
                f"{relay_url}/v1/groups/{group_id}",
                bearer=bearer,
                device_id=m_dev,
                device_secret=m_sec,
            )
            if st != 200:
                raise RuntimeError(
                    f"3rd admin GET /v1/groups/{group_id} failed ({st}): {detail_snap}"
                )
            current_epoch = int(detail_snap["epoch"])
            dev_by_uid = {
                str(m["user_id"]).lower(): str(m["device_id"]).lower()
                for m in detail_snap["members"]
                if m.get("device_id")
            }

            # Establish pairwise session with iPhone SE (and Pixel 6 only if not already established via open_pairwise).
            need_claim = [
                uid
                for uid in (android_id.lower(), ios_id.lower())
                if not worker.has_session(uid)
            ]
            if need_claim:
                claims = [
                    {"user_id": uid, "request_id": str(uuid4())} for uid in need_claim
                ]
                st, claim_resp = _http_json(
                    "POST",
                    f"{relay_url}/v1/groups/{group_id}/keys/claim",
                    bearer=bearer,
                    device_id=m_dev,
                    device_secret=m_sec,
                    body={"claims": claims},
                )
                if st != 200 or len(claim_resp.get("bundles", [])) != len(need_claim):
                    raise RuntimeError(
                        f"3rd admin /keys/claim failed ({st}): {claim_resp}"
                    )
                for bundle in claim_resp["bundles"]:
                    worker.establish_peer(bundle)

            skdm_b64 = worker.create_sender_key(group_id)
            skdm_payload_bytes = json.dumps(
                {
                    "distribution_id": group_id.lower(),
                    "group_id": group_id.lower(),
                    "key_generation": 1,
                    "kind": "group-v2-skdm",
                    "sender_device_id": m_dev,
                    "sender_id": m_id,
                    "skdm_b64": skdm_b64,
                },
                sort_keys=True,
                separators=(",", ":"),
            ).encode("utf-8")
            envelopes = []
            for target_uid in (android_id.lower(), ios_id.lower()):
                ctype, ct_b64 = worker.seal_pairwise(target_uid, skdm_payload_bytes)
                envelopes.append(
                    {
                        "id": str(uuid4()),
                        "recipient_id": target_uid,
                        "recipient_device_id": dev_by_uid[target_uid],
                        "cipher_type": ctype,
                        "ciphertext": ct_b64,
                    }
                )
            st, skdm_res = _http_json(
                "POST",
                f"{relay_url}/v1/groups/{group_id}/skdm",
                bearer=bearer,
                device_id=m_dev,
                device_secret=m_sec,
                body={"epoch": current_epoch, "envelopes": envelopes},
            )
            if st != 200 or len(skdm_res.get("delivered", [])) != 2:
                raise RuntimeError(f"3rd admin /skdm failed ({st}): {skdm_res}")
            state["third_admin_skdm_delivered"] = True
            log_fn(
                "[Sidecar] 3rd Admin SKDM delivered to Pixel 6 and iPhone SE; waiting for offline trigger"
            )

            # Wait until BOTH phones have fetched/ACKed 3rd Admin's SKDM AND Pixel 6 fired the direct trigger
            # (after iPhone SE signaled it paused syncing broadcasts to simulate an offline member).
            while not stop_event.is_set():
                if query_pg16_trigger_ready(group_id, m_id, m_dev):
                    break
                stop_event.wait(0.3)
            if stop_event.is_set():
                return

            # Execute Part D atomically while iPhone SE is offline:
            # 1) PATCH /v1/groups/{id} with new AES-256-GCM encrypted_title
            st, snap_now = _http_json(
                "GET",
                f"{relay_url}/v1/groups/{group_id}",
                bearer=bearer,
                device_id=m_dev,
                device_secret=m_sec,
            )
            if st != 200:
                raise RuntimeError(
                    f"3rd admin pre-rename GET failed ({st}): {snap_now}"
                )
            pre_rename_epoch = int(snap_now["epoch"])
            new_title_key = secrets.token_bytes(32)
            new_title_key_b64 = base64.b64encode(new_title_key).decode("ascii")
            enc_title_b64 = worker.encrypt_title(deleted_admin_title, new_title_key)

            st, renamed_snap = _http_json(
                "PATCH",
                f"{relay_url}/v1/groups/{group_id}",
                bearer=bearer,
                device_id=m_dev,
                device_secret=m_sec,
                body={
                    "request_id": str(uuid4()),
                    "expected_epoch": pre_rename_epoch,
                    "encrypted_title": enc_title_b64,
                },
            )
            if st != 200:
                raise RuntimeError(
                    f"3rd admin PATCH rename failed ({st}): {renamed_snap}"
                )
            renamed_epoch = int(renamed_snap["epoch"])

            # 2) Broadcast a non-control `kind="message"` row (MUST be deleted upon DELETE /v1/me!)
            now_ms = int(time.time() * 1000)
            now_iso = datetime.fromtimestamp(
                now_ms / 1000.0, tz=timezone.utc
            ).isoformat()
            non_ctrl_id = str(uuid4())
            msg_payload = json.dumps(
                {
                    "created_at_ms": now_ms,
                    "epoch": renamed_epoch,
                    "group_id": group_id.lower(),
                    "kind": "group-v2-message",
                    "membership_revision": current_rev,
                    "message_id": non_ctrl_id,
                    "sender_device_id": m_dev,
                    "sender_id": m_id,
                    "text": "E2E_S6_DELETED_ADMIN_NON_CONTROL_MSG",
                },
                sort_keys=True,
                separators=(",", ":"),
            ).encode("utf-8")
            msg_ctype, msg_ct_b64 = worker.encrypt_broadcast(group_id, msg_payload)
            st, msg_receipt = _http_json(
                "POST",
                f"{relay_url}/v1/groups/{group_id}/broadcast",
                bearer=bearer,
                device_id=m_dev,
                device_secret=m_sec,
                body={
                    "message_id": non_ctrl_id,
                    "expected_epoch": renamed_epoch,
                    "kind": "message",
                    "cipher_type": msg_ctype,
                    "ciphertext": msg_ct_b64,
                    "attachment_ids": [],
                    "mention_user_ids": [],
                    "silent": True,
                    "created_at": now_iso,
                },
            )
            if st != 200:
                raise RuntimeError(
                    f"3rd admin kind=message broadcast failed ({st}): {msg_receipt}"
                )
            state["third_admin_non_control_seq"] = int(msg_receipt["seq"])

            # 3) Broadcast hash-chained `kind="control"` (TITLE_ROTATED, rev -> rev+1)
            #    (MUST be RETAINED in PG16 upon DELETE /v1/me per A-P1-2!)
            member_pairs = list(current_members.items())
            prev_hash = compute_v2_roster_hash(group_id, current_rev, member_pairs)
            next_rev = current_rev + 1
            next_hash = compute_v2_roster_hash(group_id, next_rev, member_pairs)
            ctrl_obj = {
                "action": "title_rotated",
                "actor_id": m_id,
                "delta": {
                    "added": [],
                    "removed": [],
                    "resync": False,
                    "role_changed": [],
                    "title_rotated": True,
                },
                "epoch": renamed_epoch,
                "from_revision": current_rev,
                "group_id": group_id.lower(),
                "next_roster_hash": next_hash,
                "prev_roster_hash": prev_hash,
                "rotate_sender_key": False,
                "title_key_b64": new_title_key_b64,
                "to_revision": next_rev,
                "version": 2,
            }
            ctrl_bytes = json.dumps(
                ctrl_obj, sort_keys=True, separators=(",", ":")
            ).encode("utf-8")
            ctrl_ctype, ctrl_ct_b64 = worker.encrypt_broadcast(group_id, ctrl_bytes)
            ctrl_id = str(uuid4())
            st, ctrl_receipt = _http_json(
                "POST",
                f"{relay_url}/v1/groups/{group_id}/broadcast",
                bearer=bearer,
                device_id=m_dev,
                device_secret=m_sec,
                body={
                    "message_id": ctrl_id,
                    "expected_epoch": renamed_epoch,
                    "kind": "control",
                    "cipher_type": ctrl_ctype,
                    "ciphertext": ctrl_ct_b64,
                    "attachment_ids": [],
                    "mention_user_ids": [],
                    "silent": True,
                    "created_at": now_iso,
                },
            )
            if st != 200:
                raise RuntimeError(
                    f"3rd admin kind=control broadcast failed ({st}): {ctrl_receipt}"
                )
            state["third_admin_control_seq"] = int(ctrl_receipt["seq"])
            state["third_admin_control_to_revision"] = next_rev

            # 4) Execute REAL FastAPI `DELETE /v1/me` on live PG16!
            del_res = _execute_real_delete_me_on_live_pg16(
                backend_dir=backend_dir,
                pg_sock_dir=pg_sock_dir,
                relay_url=relay_url,
                relay_auth=relay_auth,
                member_info=member_info,
            )
            state["third_admin_delete_http_status"] = del_res["status_code"]
            state["third_admin_deleted"] = True
            log_fn(
                f"[Sidecar] 3rd Admin DELETE /v1/me SUCCEEDED (HTTP {del_res['status_code']}): "
                f"non_control_seq={state['third_admin_non_control_seq']} deleted, "
                f"control_seq={state['third_admin_control_seq']} (rev={current_rev}->{next_rev}) retained!"
            )
        except Exception as exc:
            state["error"] = f"{type(exc).__name__}: {exc}"
            log_fn(f"[Sidecar] ERROR: {state['error']}")

    thread = threading.Thread(target=loop, daemon=True)
    thread.start()

    def stop_sidecar() -> None:
        stop_event.set()
        thread.join(timeout=10.0)

    stack.callback(stop_sidecar)
    return state


def audit_pg16_groups_v2_slice2(
    *,
    backend_dir: Path,
    pg_sock_dir: Path,
    group_id: str,
    android_device_id: str,
    ios_device_id: str,
    member_account_id: str,
    sidecar_state: dict[str, Any],
) -> dict[str, Any]:
    """Audit live PG16 rows proving 55-member `/keys/claim` chunking, `/skdm` fan-out, large-group
    `push_level='mentions'`, AND `A-P1-2` control retention on 3rd-admin `DELETE /v1/me`."""
    if sidecar_state.get("error"):
        raise RuntimeError(f"Groups v2 sidecar failed: {sidecar_state['error']}")
    if not sidecar_state.get("third_admin_deleted"):
        raise RuntimeError(f"3rd Admin DELETE /v1/me did not complete: {sidecar_state}")

    pg_code = """
import asyncio, json, sys
import asyncpg

async def main(sock_dir, group_id, android_dev, ios_dev, member_id, non_ctrl_seq, ctrl_seq):
    conn = await asyncpg.connect(user="vipi", database="postgres", host=sock_dir)
    try:
        active_members = await conn.fetchval(
            "SELECT COUNT(*) FROM group_members WHERE group_id = $1", group_id
        )
        mentions_cursors = await conn.fetchval(
            "SELECT COUNT(*) FROM group_member_cursors WHERE group_id = $1 AND push_level = 'mentions'",
            group_id,
        )
        android_claims = await conn.fetchval(
            "SELECT COUNT(*) FROM key_claims WHERE requester_device_id = $1", android_dev
        )
        ios_claims = await conn.fetchval(
            "SELECT COUNT(*) FROM key_claims WHERE requester_device_id = $1", ios_dev
        )
        skdm_rows_total = await conn.fetchval(
            "SELECT COUNT(*) FROM pending_messages WHERE group_id = $1 AND group_kind = 'skdm'",
            group_id,
        )
        member_user_exists = await conn.fetchval(
            "SELECT COUNT(*) FROM users WHERE id = $1", member_id
        )
        member_in_group = await conn.fetchval(
            "SELECT COUNT(*) FROM group_members WHERE group_id = $1 AND user_id = $2",
            group_id, member_id,
        )
        deleted_admin_msg_rows = await conn.fetchval(
            "SELECT COUNT(*) FROM group_broadcast_messages "
            "WHERE group_id = $1 AND sender_id = $2 AND kind != 'control'",
            group_id, member_id,
        )
        deleted_admin_non_ctrl_seq_exists = await conn.fetchval(
            "SELECT COUNT(*) FROM group_broadcast_messages WHERE group_id = $1 AND seq = $2",
            group_id, int(non_ctrl_seq),
        )
        retained_ctrl_row = await conn.fetchrow(
            "SELECT seq, sender_id, kind, expired, ciphertext IS NOT NULL AS has_ciphertext "
            "FROM group_broadcast_messages WHERE group_id = $1 AND seq = $2",
            group_id, int(ctrl_seq),
        )
        print(json.dumps({
            "active_members": int(active_members),
            "mentions_cursors": int(mentions_cursors),
            "android_key_claims": int(android_claims),
            "ios_key_claims": int(ios_claims),
            "skdm_rows_total": int(skdm_rows_total),
            "member_user_exists": int(member_user_exists),
            "member_in_group": int(member_in_group),
            "deleted_admin_non_control_rows": int(deleted_admin_msg_rows),
            "deleted_admin_non_ctrl_seq_exists": int(deleted_admin_non_ctrl_seq_exists),
            "retained_control_row": dict(retained_ctrl_row) if retained_ctrl_row else None,
        }))
    finally:
        await conn.close()

asyncio.run(main(*sys.argv[1:]))
"""
    raw = _run_pg_python(
        backend_dir,
        pg_code,
        str(pg_sock_dir),
        group_id,
        android_device_id,
        ios_device_id,
        member_account_id,
        str(sidecar_state["third_admin_non_control_seq"]),
        str(sidecar_state["third_admin_control_seq"]),
    )
    audit = json.loads(raw)
    if audit["active_members"] != 55:
        raise RuntimeError(
            f"Expected 55 active members in PG16 after 3rd-admin deletion, got {audit}"
        )
    if audit["mentions_cursors"] < 53:
        raise RuntimeError(
            f"Expected >= 53 large-group 'mentions' cursors in PG16, got {audit}"
        )
    if audit["android_key_claims"] < 53:
        raise RuntimeError(
            f"Expected >= 53 PG16 key_claims from Pixel 6 (>50 chunk boundary), got {audit}"
        )
    if audit["ios_key_claims"] < 53:
        raise RuntimeError(
            f"Expected >= 53 PG16 key_claims from iPhone SE (>50 chunk boundary), got {audit}"
        )
    if audit["skdm_rows_total"] < 106:
        raise RuntimeError(
            f"Expected >= 106 SKDM pending_messages rows in PG16, got {audit}"
        )
    if audit["member_user_exists"] != 0 or audit["member_in_group"] != 0:
        raise RuntimeError(
            f"Deleted 3rd admin still present in users/group_members: {audit}"
        )
    if (
        audit["deleted_admin_non_control_rows"] != 0
        or audit["deleted_admin_non_ctrl_seq_exists"] != 0
    ):
        raise RuntimeError(
            f"Deleted 3rd admin non-control broadcast rows were NOT deleted: {audit}"
        )
    rc = audit["retained_control_row"]
    if (
        not rc
        or rc["kind"] != "control"
        or rc["sender_id"].lower() != member_account_id.lower()
        or rc["expired"] is not False
        or rc["has_ciphertext"] is not True
    ):
        raise RuntimeError(
            f"A-P1-2 violated: kind='control' row was NOT retained with sender_id preserved: {audit}"
        )
    audit["third_admin_delete_http_status"] = sidecar_state[
        "third_admin_delete_http_status"
    ]
    audit["third_admin_non_control_seq"] = sidecar_state["third_admin_non_control_seq"]
    audit["third_admin_control_seq"] = sidecar_state["third_admin_control_seq"]
    audit["third_admin_control_to_revision"] = sidecar_state[
        "third_admin_control_to_revision"
    ]
    return audit
