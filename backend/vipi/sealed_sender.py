"""Pure-Python Signal Sealed Sender XEdDSA signing and certificate issuance.

Implements Signal's ServerCertificate and SenderCertificate protobuf formats
and XEdDSA Curve25519 signatures (matching libsignal v0.105.0) without requiring
native Rust FFI bindings in the Python server runtime.
"""

from __future__ import annotations

import hashlib
import hmac
import os

from cryptography.hazmat.primitives.asymmetric.x25519 import X25519PrivateKey
from cryptography.hazmat.primitives.serialization import (
    Encoding,
    NoEncryption,
    PrivateFormat,
    PublicFormat,
)

_P = (1 << 255) - 19
_L = (1 << 252) + 27742317777372353535851937790883648493
_D = -121665 * pow(121666, _P - 2, _P) % _P
_I = pow(2, (_P - 1) // 4, _P)
_BY = 4 * pow(5, _P - 2, _P) % _P
_BX = None
_HASH_PREFIX = b"\xfe" + (b"\xff" * 31)


def _xrecover(y: int) -> int:
    xx = (y * y - 1) * pow(_D * y * y + 1, _P - 2, _P) % _P
    x = pow(xx, (_P + 3) // 8, _P)
    if (x * x - xx) % _P != 0:
        x = (x * _I) % _P
    if x % 2 != 0:
        x = _P - x
    return x


def _base_point() -> tuple[int, int, int, int]:
    global _BX
    if _BX is None:
        _BX = _xrecover(_BY)
        if _BX & 1:
            _BX = _P - _BX
    return (_BX, _BY, 1, (_BX * _BY) % _P)


def _edwards_add(
    p1: tuple[int, int, int, int], p2: tuple[int, int, int, int]
) -> tuple[int, int, int, int]:
    x1, y1, z1, t1 = p1
    x2, y2, z2, t2 = p2
    a = ((y1 - x1) * (y2 - x2)) % _P
    b = ((y1 + x1) * (y2 + x2)) % _P
    c = (t1 * 2 * _D * t2) % _P
    d = (z1 * 2 * z2) % _P
    e = (b - a) % _P
    f = (d - c) % _P
    g = (d + c) % _P
    h = (b + a) % _P
    return ((e * f) % _P, (g * h) % _P, (f * g) % _P, (e * h) % _P)


def _edwards_double(p: tuple[int, int, int, int]) -> tuple[int, int, int, int]:
    x1, y1, z1, _ = p
    a = (x1 * x1) % _P
    b = (y1 * y1) % _P
    c = (2 * z1 * z1) % _P
    d = (-a) % _P
    e = ((x1 + y1) * (x1 + y1) - a - b) % _P
    g = (d + b) % _P
    f = (g - c) % _P
    h = (d - b) % _P
    return ((e * f) % _P, (g * h) % _P, (f * g) % _P, (e * h) % _P)


def _scalar_mult(e: int) -> tuple[int, int, int, int]:
    acc = (0, 1, 1, 0)
    addend = _base_point()
    k = e % _L
    while k:
        if k & 1:
            acc = _edwards_add(acc, addend)
        addend = _edwards_double(addend)
        k >>= 1
    return acc


def _encode_point(p: tuple[int, int, int, int]) -> bytes:
    x, y, z, _ = p
    inv_z = pow(z, _P - 2, _P)
    x = (x * inv_z) % _P
    y = (y * inv_z) % _P
    encoded = bytearray(y.to_bytes(32, "little"))
    if x & 1:
        encoded[31] |= 0x80
    return bytes(encoded)


def clamp_curve25519(raw: bytes) -> bytes:
    if len(raw) != 32:
        raise ValueError("Curve25519 private key must be 32 bytes")
    buf = bytearray(raw)
    buf[0] &= 248
    buf[31] &= 127
    buf[31] |= 64
    return bytes(buf)


def signal_public_key_from_private(priv32: bytes) -> bytes:
    """Return Signal's 33-byte (0x05-prefixed) Curve25519 public key."""
    clamped = clamp_curve25519(priv32)
    key = X25519PrivateKey.from_private_bytes(clamped)
    pub = key.public_key().public_bytes(Encoding.Raw, PublicFormat.Raw)
    return b"\x05" + pub


def sign_xeddsa(priv32: bytes, message: bytes) -> bytes:
    """Sign message with Signal's Curve25519 XEdDSA format (64 bytes)."""
    key_data = clamp_curve25519(priv32)
    a = int.from_bytes(key_data, "little") % _L
    ed_pub = _encode_point(_scalar_mult(a))
    sign_bit = ed_pub[31] & 0x80

    nonce_hash = hashlib.sha512(
        _HASH_PREFIX + key_data + message + os.urandom(64)
    ).digest()
    r = int.from_bytes(nonce_hash, "little") % _L
    cap_r = _encode_point(_scalar_mult(r))

    challenge_hash = hashlib.sha512(cap_r + ed_pub + message).digest()
    h = int.from_bytes(challenge_hash, "little") % _L
    s = (h * a + r) % _L

    sig = bytearray(cap_r + s.to_bytes(32, "little"))
    sig[63] = (sig[63] & 0x7F) | sign_bit
    return bytes(sig)


def _varint(value: int) -> bytes:
    if value < 0:
        raise ValueError("varint must be non-negative")
    out = bytearray()
    while True:
        byte = value & 0x7F
        value >>= 7
        if value:
            out.append(byte | 0x80)
        else:
            out.append(byte)
            return bytes(out)


def _pb_varint(field_num: int, value: int) -> bytes:
    return _varint((field_num << 3) | 0) + _varint(value)


def _pb_fixed64(field_num: int, value: int) -> bytes:
    return _varint((field_num << 3) | 1) + int(value).to_bytes(8, "little")


def _pb_bytes(field_num: int, data: bytes) -> bytes:
    return _varint((field_num << 3) | 2) + _varint(len(data)) + data


def derive_default_trust_root_key(service_secret: str) -> bytes:
    """Deterministic test/dev Curve25519 trust root derived from service_secret."""
    return clamp_curve25519(
        hmac.digest(
            service_secret.encode("utf-8"),
            b"vipi-sealed-sender-trust-root-v1",
            hashlib.sha256,
        )
    )


def derive_server_signing_key(trust_root_priv: bytes, key_id: int = 1) -> bytes:
    return clamp_curve25519(
        hmac.digest(
            trust_root_priv,
            f"vipi-sealed-sender-server-key-v1:{key_id}".encode("ascii"),
            hashlib.sha256,
        )
    )


def issue_server_certificate(
    trust_root_priv: bytes, key_id: int, server_priv: bytes
) -> bytes:
    server_pub = signal_public_key_from_private(server_priv)
    cert_bytes = _pb_varint(1, key_id) + _pb_bytes(2, server_pub)
    sig = sign_xeddsa(trust_root_priv, cert_bytes)
    return _pb_bytes(1, cert_bytes) + _pb_bytes(2, sig)


def issue_sender_certificate(
    sender_uuid: str,
    identity_key: bytes,
    *,
    trust_root_priv: bytes,
    expires_ms: int,
    key_id: int = 1,
    device_id: int = 1,
) -> bytes:
    """Build and sign a libsignal-compatible SenderCertificate."""
    if len(identity_key) != 33 or identity_key[0] != 0x05:
        raise ValueError("identity_key must be 33-byte 0x05-prefixed Curve25519 key")
    server_priv = derive_server_signing_key(trust_root_priv, key_id=key_id)
    server_cert = issue_server_certificate(trust_root_priv, key_id, server_priv)

    cert_bytes = (
        _pb_varint(2, device_id)
        + _pb_fixed64(3, expires_ms)
        + _pb_bytes(4, identity_key)
        + _pb_bytes(5, server_cert)
        + _pb_bytes(6, sender_uuid.lower().encode("utf-8"))
    )
    sig = sign_xeddsa(server_priv, cert_bytes)
    return _pb_bytes(1, cert_bytes) + _pb_bytes(2, sig)


def generate_trust_root_keypair() -> tuple[bytes, bytes]:
    priv = X25519PrivateKey.generate().private_bytes(
        Encoding.Raw, PrivateFormat.Raw, NoEncryption()
    )
    priv = clamp_curve25519(priv)
    return priv, signal_public_key_from_private(priv)
