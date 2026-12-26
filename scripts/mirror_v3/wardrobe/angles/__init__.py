"""True 3D multi-angle shared wardrobe builders (__3q, __prof, __back) for Mirror v3."""

from __future__ import annotations

from ...schema import PartDef
from .props_angles import build_props_angle_parts
from .shoes_hats_scarf_angles import build_shoes_hats_scarf_angle_parts
from .tops_outer_angles import build_tops_outer_angle_parts


def build_all_angle_wardrobe_parts() -> list[PartDef]:
    """Build zero-stroke __3q, __prof, and __back variants for all 36 non-glasses wardrobe items.

    Glasses (glasses_round, cat_eye_glasses) use per-angle @speciesFits at z=104 via glasses_angles.py.
    """
    return (
        build_tops_outer_angle_parts()
        + build_shoes_hats_scarf_angle_parts()
        + build_props_angle_parts()
    )
