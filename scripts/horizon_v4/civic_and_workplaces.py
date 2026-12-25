"""18 Civic, Sacred & Workplace buildings for Horizon v4.5+ (modularized under 600 LOC)."""

from __future__ import annotations

from typing import Any

from .civic_places import build_civic_places
from .sacred_places import build_sacred_places
from .workplaces_a import build_workplaces_a
from .workplaces_b import build_workplaces_b


def build_civic_and_workplaces() -> list[dict[str, Any]]:
    return build_civic_places() + build_sacred_places() + build_workplaces_a() + build_workplaces_b()
