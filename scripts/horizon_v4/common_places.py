"""12 Common Classes of Places for Horizon v4.0+ (split into Wave 1 & Wave 2 modules)."""

from __future__ import annotations

from typing import Any

from .common_places_a import build_common_places_a
from .common_places_b import build_common_places_b


def build_common_places() -> list[dict[str, Any]]:
    return build_common_places_a() + build_common_places_b()
