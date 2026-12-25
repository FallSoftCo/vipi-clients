"""Canonical schema, dataclasses, and deterministic JSON codec for Mirror v3."""

from __future__ import annotations

from dataclasses import dataclass, field
import gzip
import hashlib
import json
import math
from typing import Any

VIEWBOX_WIDTH = 256.0
VIEWBOX_HEIGHT = 340.0
GROUND_Y = 318.0
PORTRAIT_SIZE = 256.0
MIN_COORD = -512.0
MAX_COORD = 768.0
MAX_STROKE_WIDTH = 24.0
MAX_PATHS_PER_PART = 48
MAX_COMMANDS_PER_PART = 768

INK_LIGHT = "#33202E"
INK_SOFT = "#4F3546"
CREAM_HI = "#FFF9F0"
BLUSH_WARM = "#EA8A7B"
BLUSH_SOFT = "#F5B8AA"

CANONICAL_SLOT_Z: dict[str, int] = {
    "shadow_ground": 5,
    "bg_shape": 10,
    "aura_back": 15,
    "tail": 25,
    "wings": 28,
    "hair_back": 30,
    "leg_l": 34,
    "leg_r": 35,
    "foot_l": 36,
    "foot_r": 37,
    "bottoms": 38,
    "shoes": 39,
    "pose_legs": 39,
    "torso": 40,
    "arm_l": 44,
    "arm_r": 46,
    "outfit_base": 50,
    "outfit_outer": 54,
    "hand_l": 56,
    "hand_r": 56,
    "pose_arms": 57,
    "scarf": 58,
    "head": 60,
    "ears_back": 65,
    "ears_front": 75,
    "markings": 80,
    "eyes": 90,
    "eyebrows": 100,
    "nose_muzzle": 110,
    "mouth": 120,
    "glasses": 130,
    "hair_front": 140,
    "headwear": 150,
    "prop_hand": 160,
    "fx_overlay": 170,
}

FULL_BODY_SKELETON: list[dict[str, Any]] = [
    {"boneId": "root", "parentBoneId": None, "pivot": [128.0, 318.0]},
    {"boneId": "hips", "parentBoneId": "root", "pivot": [128.0, 224.0]},
    {"boneId": "leg_l", "parentBoneId": "hips", "pivot": [110.0, 228.0]},
    {"boneId": "foot_l", "parentBoneId": "leg_l", "pivot": [107.0, 298.0]},
    {"boneId": "leg_r", "parentBoneId": "hips", "pivot": [146.0, 228.0]},
    {"boneId": "foot_r", "parentBoneId": "leg_r", "pivot": [149.0, 298.0]},
    {"boneId": "tail", "parentBoneId": "hips", "pivot": [98.0, 214.0]},
    {"boneId": "torso", "parentBoneId": "hips", "pivot": [128.0, 200.0]},
    {"boneId": "wings", "parentBoneId": "torso", "pivot": [128.0, 180.0]},
    {"boneId": "arm_l", "parentBoneId": "torso", "pivot": [92.0, 166.0]},
    {"boneId": "arm_r", "parentBoneId": "torso", "pivot": [164.0, 166.0]},
    {"boneId": "prop_right", "parentBoneId": "arm_r", "pivot": [182.0, 214.0]},
    {"boneId": "prop_left", "parentBoneId": "arm_l", "pivot": [74.0, 214.0]},
    {"boneId": "scarf", "parentBoneId": "torso", "pivot": [128.0, 152.0]},
    {"boneId": "head", "parentBoneId": "torso", "pivot": [128.0, 134.0]},
    {"boneId": "ear_l", "parentBoneId": "head", "pivot": [96.0, 78.0]},
    {"boneId": "ear_r", "parentBoneId": "head", "pivot": [160.0, 78.0]},
    {"boneId": "eyes", "parentBoneId": "head", "pivot": [128.0, 108.0]},
    {"boneId": "brows", "parentBoneId": "head", "pivot": [128.0, 92.0]},
    {"boneId": "nose_muzzle", "parentBoneId": "head", "pivot": [128.0, 122.0]},
    {"boneId": "mouth", "parentBoneId": "head", "pivot": [128.0, 134.0]},
    {"boneId": "glasses", "parentBoneId": "head", "pivot": [128.0, 108.0]},
    {"boneId": "headwear", "parentBoneId": "head", "pivot": [128.0, 68.0]},
]

DEFAULT_CLIP_MASKS: list[dict[str, Any]] = [
    {
        "maskId": "crop_top_hair",
        "targetSlots": ["hair_front", "hair_back"],
        "clipPathD": "M 30 76 Q 128 60 226 76 L 226 330 L 30 330 Z",
    },
    {
        "maskId": "tuck_collar",
        "targetSlots": ["hair_back"],
        "clipPathD": "M 36 30 L 220 30 L 220 164 L 36 164 Z",
    },
]


def _clean_num(val: float) -> int | float:
    r = round(float(val), 2)
    if abs(r) < 1e-9:
        return 0
    if r == int(r):
        return int(r)
    return r


@dataclass
class GradStop:
    offset: float
    color: str
    opacity: float = 1.0

    def to_obj(self) -> dict[str, Any]:
        m: dict[str, Any] = {
            "c": self.color,
            "o": _clean_num(self.offset),
        }
        if abs(self.opacity - 1.0) > 1e-6:
            m["op"] = _clean_num(self.opacity)
        return m


@dataclass
class GradientSpec:
    kind: str  # "linear" | "radial"
    x0: float
    y0: float
    x1: float = 0.0
    y1: float = 0.0
    radius: float = 0.0
    stops: list[GradStop] = field(default_factory=list)

    def to_obj(self) -> dict[str, Any]:
        m: dict[str, Any] = {
            "kind": self.kind,
            "stops": [s.to_obj() for s in self.stops],
            "x0": _clean_num(self.x0),
            "y0": _clean_num(self.y0),
        }
        if self.kind == "radial":
            m["r"] = _clean_num(self.radius)
        else:
            m["x1"] = _clean_num(self.x1)
            m["y1"] = _clean_num(self.y1)
        return m


@dataclass
class ShadowSpec:
    dx: float
    dy: float
    blur: float
    color: str = "line_ink"
    opacity: float = 0.22

    def to_obj(self) -> dict[str, Any]:
        return {
            "b": _clean_num(self.blur),
            "c": self.color,
            "dx": _clean_num(self.dx),
            "dy": _clean_num(self.dy),
            "op": _clean_num(self.opacity),
        }


@dataclass
class Prim:
    d: str
    fill: str | None = None
    stroke: str | None = None
    sw: float = 0.0
    fill_rule: str = "nonzero"
    line_cap: str = "round"
    opacity: float = 1.0
    grad: GradientSpec | None = None
    shadow: ShadowSpec | None = None
    bone_id: str | None = None

    def to_obj(self) -> dict[str, Any]:
        m: dict[str, Any] = {"d": self.d}
        if self.fill is not None:
            m["fillRole"] = self.fill
        if self.fill_rule != "nonzero":
            m["fillRule"] = self.fill_rule
        if self.line_cap != "round":
            m["lineCap"] = self.line_cap
        if abs(self.opacity - 1.0) > 1e-6:
            m["opacity"] = _clean_num(self.opacity)
        if self.stroke is not None:
            m["strokeRole"] = self.stroke
            m["strokeWidth"] = _clean_num(self.sw)
        if self.bone_id is not None:
            m["boneId"] = self.bone_id
        if self.grad is not None:
            m["fillGradient"] = self.grad.to_obj()
        if self.shadow is not None:
            m["shadow"] = self.shadow.to_obj()
        return m


@dataclass
class SpeciesFit:
    paths: list[Prim] | None = None
    bone_id: str | None = None
    z_offset: int | None = None
    tx: float = 0.0
    ty: float = 0.0
    scale_x: float = 1.0
    scale_y: float = 1.0
    rotation_deg: float = 0.0
    hidden: bool = False
    clip_mask_ids: list[str] | None = None

    def to_obj(self) -> dict[str, Any]:
        m: dict[str, Any] = {}
        if self.bone_id is not None:
            m["boneId"] = self.bone_id
        if self.clip_mask_ids is not None:
            m["clipMaskIds"] = self.clip_mask_ids
        if self.hidden:
            m["hidden"] = True
        if self.paths is not None:
            m["paths"] = [p.to_obj() for p in self.paths]
        if abs(self.rotation_deg) > 1e-6:
            m["rotationDeg"] = _clean_num(self.rotation_deg)
        if abs(self.scale_x - 1.0) > 1e-6:
            m["scaleX"] = _clean_num(self.scale_x)
        if abs(self.scale_y - 1.0) > 1e-6:
            m["scaleY"] = _clean_num(self.scale_y)
        if abs(self.tx) > 1e-6:
            m["tx"] = _clean_num(self.tx)
        if abs(self.ty) > 1e-6:
            m["ty"] = _clean_num(self.ty)
        if self.z_offset is not None:
            m["zOffset"] = int(self.z_offset)
        return m


@dataclass
class PartDef:
    part_id: str
    name: str
    slot: str
    bone_id: str = "head"
    anchor: tuple[float, float] = (128.0, 128.0)
    paths: list[Prim] = field(default_factory=list)
    base_z: int | None = None
    z_offset: int = 0
    clip_mask_ids: list[str] = field(default_factory=list)
    tint_roles: dict[str, str] = field(default_factory=dict)
    species_compat: list[str] = field(default_factory=list)
    biome: str = "universal"
    species_fits: dict[str, SpeciesFit] = field(default_factory=dict)

    def to_obj(self) -> dict[str, Any]:
        m: dict[str, Any] = {
            "anchorPoint": [_clean_num(self.anchor[0]), _clean_num(self.anchor[1])],
            "boneId": self.bone_id,
            "name": self.name,
            "partId": self.part_id,
            "paths": [p.to_obj() for p in self.paths],
            "slot": self.slot,
        }
        if self.clip_mask_ids:
            m["clipMaskIds"] = list(self.clip_mask_ids)
        if self.tint_roles:
            m["tintRoles"] = dict(sorted(self.tint_roles.items()))
        if self.z_offset != 0:
            m["zOffset"] = int(self.z_offset)
        if self.base_z is not None:
            m["baseZIndex"] = int(self.base_z)
        if self.species_compat:
            m["speciesCompatibility"] = sorted(self.species_compat)
        if self.biome != "universal":
            m["biome"] = self.biome
        if self.species_fits:
            m["speciesFits"] = {
                sid: fit.to_obj() for sid, fit in sorted(self.species_fits.items())
            }
        return m


def lin_grad(
    x0: float,
    y0: float,
    x1: float,
    y1: float,
    *stops: str | tuple[float, str] | tuple[float, str, float],
) -> GradientSpec:
    parsed: list[GradStop] = []
    n = len(stops)
    for i, item in enumerate(stops):
        if isinstance(item, str):
            off = 0.0 if n == 1 else i / (n - 1)
            parsed.append(GradStop(off, item, 1.0))
        elif len(item) == 2:
            parsed.append(GradStop(item[0], item[1], 1.0))
        else:
            parsed.append(GradStop(item[0], item[1], item[2]))
    return GradientSpec("linear", x0, y0, x1, y1, 0.0, parsed)


def rad_grad(
    cx: float,
    cy: float,
    r: float,
    *stops: tuple[float, str] | tuple[float, str, float],
) -> GradientSpec:
    parsed: list[GradStop] = []
    for item in stops:
        if len(item) == 2:
            parsed.append(GradStop(item[0], item[1], 1.0))
        else:
            parsed.append(GradStop(item[0], item[1], item[2]))
    return GradientSpec("radial", cx, cy, 0.0, 0.0, r, parsed)


def soft_shadow(dx: float = 0.0, dy: float = 3.0, blur: float = 4.5, op: float = 0.18) -> ShadowSpec:
    return ShadowSpec(dx=dx, dy=dy, blur=blur, color="line_ink", opacity=op)


def canonical_json(obj: Any) -> str:
    return json.dumps(obj, sort_keys=True, separators=(",", ":"), ensure_ascii=False)


def sha256_hex(text: str) -> str:
    return hashlib.sha256(text.encode("utf-8")).hexdigest()


def gzip_size(text: str) -> int:
    return len(gzip.compress(text.encode("utf-8"), compresslevel=9, mtime=0))


def shift_hex(base_hex: str, shift: float) -> str:
    """Exact match to Kotlin/Swift watercolor temperature shift."""
    h = base_hex.lstrip("#")
    r, g, b = int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16)
    t = min(0.85, max(0.0, abs(shift)))
    tr, tg, tb = (255.0, 247.0, 236.0) if shift >= 0 else (46.0, 28.0, 38.0)
    nr = max(0, min(255, int(math.floor(r + (tr - r) * t + 0.5))))
    ng = max(0, min(255, int(math.floor(g + (tg - g) * t + 0.5))))
    nb = max(0, min(255, int(math.floor(b + (tb - b) * t + 0.5))))
    return f"#{nr:02X}{ng:02X}{nb:02X}"
