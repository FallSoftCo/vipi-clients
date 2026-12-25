"""Mirror v4.0 biome-adaptive (rural | suburban | urban | universal) & cultural wardrobe + props.

Orchestrates modular v6.1 lineless editorial gouache wardrobe packs under `scripts/mirror_v3/wardrobe/`
so every module stays well below the 600 soft LOC cap (0 wireframe strokes, <=32 paths/part, <=512 cmds/part).
"""

from __future__ import annotations

from .schema import PartDef
from .wardrobe.helpers import compact_part
from .wardrobe.wave1_urban import build_wave1_urban
from .wardrobe.wave2_rural import build_wave2_rural
from .wardrobe.wave3_cultural import build_wave3_cultural
from .wardrobe.wave4_props import build_wave4_props


def build_v4_biome_wardrobe() -> list[PartDef]:
    """28 biome-tagged rural, suburban, urban & cultural garments, headwear, glasses, shoes, and props."""
    parts: list[PartDef] = []
    parts.extend(build_wave2_rural())      # Rural (#08..#14)
    parts.extend(build_wave3_cultural())   # Suburban & Cultural (#15..#21)
    parts.extend(build_wave1_urban())      # Urban (#01..#07)
    parts.extend(build_wave4_props())      # Headwear, Eyewear & Props (#22..#28)
    return [compact_part(p) for p in parts]
