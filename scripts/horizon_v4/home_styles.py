"""Aggregator for Horizon v6.2 Home Architectural Styles (#55–#70, category='home')."""

from __future__ import annotations

from typing import Any

from .home_styles_a import build_home_styles_a
from .home_styles_b import build_home_styles_b


def build_home_styles() -> list[dict[str, Any]]:
    return build_home_styles_a() + build_home_styles_b()
