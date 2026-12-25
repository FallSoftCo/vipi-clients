"""Parametric per-species wardrobe fitter orchestrating all 10 v6.1 lineless gouache default items.

All 10 default wardrobe items (`beanie_knit`, `beret_guava`, `glasses_round`, `scarf_knit`,
`hoodie_cozy`, `trench_editorial`, `jeans_cuffed`, `sneakers_canvas`, `coffee_cup`, `open_book`)
now live in `scripts/mirror_v3/wardrobe/wave5_v3_defaults.py` and `wave5b_v3_garments.py`
with 0 wireframe strokes and 36/36 species fits.
"""

from __future__ import annotations

from .schema import PartDef
from .wardrobe.helpers import compact_part
from .wardrobe.wave5_v3_defaults import build_wave5_overrides
from .wardrobe.wave5b_v3_garments import build_wave5b_overrides

_PART_ORDER: tuple[str, ...] = (
    "beanie_knit",
    "beret_guava",
    "glasses_round",
    "scarf_knit",
    "hoodie_cozy",
    "trench_editorial",
    "jeans_cuffed",
    "sneakers_canvas",
    "coffee_cup",
    "open_book",
)


def build_all_wardrobe_parts() -> list[PartDef]:
    """Return all 10 core default wardrobe items in canonical z-order."""
    registry = {**build_wave5_overrides(), **build_wave5b_overrides()}
    return [compact_part(registry[pid]) for pid in _PART_ORDER]
