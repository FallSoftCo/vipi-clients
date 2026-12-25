"""12 Regional Specifics for Horizon v4.0+ (split under 600 soft LOC cap)."""

from __future__ import annotations

from typing import Any

from .regional_places_a import build_regional_places_a
from .regional_places_b import build_regional_places_b
from .regional_places_c import build_regional_places_c


def build_regional_places() -> list[dict[str, Any]]:
    return build_regional_places_a() + build_regional_places_b() + build_regional_places_c()
