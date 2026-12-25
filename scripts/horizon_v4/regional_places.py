"""12 Regional Specifics for Horizon v4.0+ (split into Wave 3 & Wave 4 modules)."""

from __future__ import annotations

from typing import Any

from .regional_places_a import build_regional_places_a
from .regional_places_b import build_regional_places_b


def build_regional_places() -> list[dict[str, Any]]:
    return build_regional_places_a() + build_regional_places_b()
