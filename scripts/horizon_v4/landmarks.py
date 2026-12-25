"""12 Major Landmarks for Horizon v4.0+ (split into Wave 5 & Wave 6 modules)."""

from __future__ import annotations

from typing import Any

from .landmarks_a import build_landmarks_a
from .landmarks_b import build_landmarks_b


def build_landmarks() -> list[dict[str, Any]]:
    return build_landmarks_a() + build_landmarks_b()
