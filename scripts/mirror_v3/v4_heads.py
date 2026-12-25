"""Mirror v4 modular zoological head dispatcher.

Routes each v4 species cleanly to scripts/mirror_v3/heads/{dino,sea,land_sky}_heads.py
while applying the shared two-plane negative-space JawAnchor mouth pass.
"""

from __future__ import annotations

from .heads.common import _stego_plate
from .heads.dino_heads import add_dino_head_layers
from .heads.land_sky_heads import add_land_sky_head_layers
from .heads.sea_heads import add_sea_head_layers
from .jaw_anchors import get_jaw_anchor, render_jaw_mouth
from .schema import Prim
from .species_registry import SpeciesSpec

__all__ = ["_stego_plate", "build_v4_head_layers"]


def build_v4_head_layers(s: SpeciesSpec, angle: str, expr: str = "calm_warm") -> dict[str, list[Prim]]:
    """Return bespoke zoological prims keyed by slot: ears_back, head, markings, eyes, nose_muzzle."""
    sid = s.species_id
    cx = 128.0
    is_f = angle == "front"
    is_3q = angle == "three_quarter_right"
    is_p = angle == "profile_right"
    is_b = angle == "back"

    back: list[Prim] = []
    head: list[Prim] = []
    mark: list[Prim] = []
    eyes: list[Prim] = []
    muzzle: list[Prim] = []

    for builder in (add_dino_head_layers, add_sea_head_layers, add_land_sky_head_layers):
        if builder(s, angle, expr, cx, is_f, is_3q, is_p, is_b, back, head, mark, eyes, muzzle):
            break

    # Single-source-of-truth TWO-PLANE NEGATIVE-SPACE JawAnchor mouth!
    if not is_b:
        jcol = (
            "#CA988B" if sid == "highland_cow"
            else s.fur_primary if sid in ("axolotl", "octopus", "narwhal", "blue_whale", "sea_turtle", "stegosaurus", "pangolin")
            else s.fur_secondary
        )
        muzzle.extend(render_jaw_mouth(get_jaw_anchor(sid, angle), expr, angle, jaw_col=jcol))

    return {
        "ears_back": back,
        "head": head,
        "markings": mark,
        "eyes": eyes,
        "nose_muzzle": muzzle,
    }
