"""Symmetric at-rest column sealing using HKDF + Fernet."""

from __future__ import annotations

import base64
import hashlib
import hmac

from cryptography.fernet import Fernet, InvalidToken
from cryptography.hazmat.primitives import hashes
from cryptography.hazmat.primitives.kdf.hkdf import HKDF

PREFIX = "enc:v1:"


def _cipher(secret: str) -> Fernet:
    key = HKDF(
        algorithm=hashes.SHA256(),
        length=32,
        salt=None,
        info=b"vipi-at-rest-columns-v1",
    ).derive(secret.encode("utf-8"))
    return Fernet(base64.urlsafe_b64encode(key))


def seal_text(value: str, secret: str) -> str:
    if value.startswith(PREFIX):
        return value
    token = _cipher(secret).encrypt(value.encode("utf-8")).decode("ascii")
    return PREFIX + token


def open_text(value: str, secret: str) -> str:
    if not value.startswith(PREFIX):
        return value
    token = value[len(PREFIX) :].encode("ascii")
    try:
        return _cipher(secret).decrypt(token).decode("utf-8")
    except InvalidToken as error:
        raise ValueError("Unable to decrypt sealed column value") from error


def conversation_pair_hash(first_id: str, second_id: str, secret: str) -> str:
    """Compute a keyed unordered blind index for an active 1:1 conversation pair."""
    low, high = sorted((first_id, second_id))
    return hmac.digest(
        secret.encode("utf-8"),
        f"vipi-conversation-pair-v1:{low}\x1f{high}".encode("utf-8"),
        hashlib.sha256,
    ).hex()
