"""Mirror v4.3 — Single-Source-of-Truth Anatomical JawAnchor Mouth System
for ALL 36 Species (18 original v3 + 18 v4) across FRONT, THREE_QUARTER_RIGHT,
and PROFILE_RIGHT, supporting neutral + all 10 editorial expressions.

Rules enforced:
- Rule A (Profile Right): mouth seam starts EXACTLY at `lip_tip` on the outer
  front snout/beak silhouette edge — zero floating cheek strokes!
- Rule B (3/4 Right): wraps cleanly around the foreshortened front-to-side
  snout contour from `lip_tip` back to `jaw_hinge`.
- Rule C (Front): anchored precisely below each species' nose pad, philtrum,
  or lower jaw boundary; open expressions clamp cleanly above `chin_y`.
- Rule D (All 10 Expressions): drive real jaw opening / lip curve / beak split
  from the exact same `JawAnchor`.
- Rule E (Birds): mouth IS the beak commissure split between upper & lower
  mandible — zero redundant floating mouths underneath or beside the beak!
"""

from __future__ import annotations

from dataclasses import dataclass

from .geometry import cubic, ellipse_d, line, move, quad
from .negspace_jaws import front_cutpaper_cushion_mouth, hinged_jaw_mouth_wedge
from .schema import INK_LIGHT, Prim
from .species_registry import SPECIES_BY_ID, SPECIES_LIST
from .species_v4_extra import NEW_V4_SPECIES


@dataclass(frozen=True)
class JawAnchor:
    lip_tip: tuple[float, float]
    jaw_hinge: tuple[float, float]
    chin_y: float
    jaw_style: str
    ctrl_y_bias: float = 0.0
    front_half_w: float = 8.0
    nose_y: float = 128.0


def _v3_3q_head_front_x(species_id: str) -> float:
    s = SPECIES_BY_ID[species_id]
    rx = s.head_rx_cheek
    return 128.0 + rx * 0.90 + 10.0


def _v3_prof_snout_x(species_id: str) -> float:
    return 178.0 if species_id == "capybara" else 172.0


def _build_all_jaw_anchors() -> dict[tuple[str, str], JawAnchor]:
    """Explicitly derived from exact head/snout/beak path coordinates for ALL 36 species."""
    a: dict[tuple[str, str], JawAnchor] = {}

    # ------------------------------------------------------------------
    # PART 1: ALL 18 ORIGINAL v3 SPECIES (front, 3/4 R, + 4 flagships profile R)
    # ------------------------------------------------------------------
    v3_styles: dict[str, tuple[str, float]] = {
        "red_fox": ("pointed_snout_jaw", 8.0),
        "fennec_fox": ("pointed_snout_jaw", 7.2),
        "shiba_inu": ("pointed_snout_jaw", 8.6),
        "corgi": ("pointed_snout_jaw", 8.6),
        "tuxedo_cat": ("feline_w_muzzle", 7.4),
        "snow_leopard": ("feline_w_muzzle", 7.8),
        "red_panda": ("feline_w_muzzle", 7.8),
        "grizzly_bear": ("ursid_snout", 9.0),
        "koala": ("ursid_snout", 7.2),
        "capybara": ("rodent_philtrum", 11.0),
        "cottontail_rabbit": ("rodent_philtrum", 7.2),
        "sea_otter": ("rodent_philtrum", 8.8),
        "hedgehog": ("rodent_philtrum", 7.2),
        "tanuki": ("rodent_philtrum", 7.8),
        "barn_owl": ("bird_beak_split", 7.0),
        "emperor_penguin": ("bird_beak_split", 8.0),
        "raven": ("bird_beak_split", 9.0),
        "tree_frog": ("amphibian_wide", 23.0),
    }
    for s in SPECIES_LIST:
        sid = s.species_id
        style, hw = v3_styles[sid]
        ny = s.nose_y
        my = s.mouth_y
        cy = s.chin_y

        # FRONT (nest Barn Owl, Emperor Penguin & Raven chirp openings inside beak!)
        if sid in ("barn_owl", "emperor_penguin", "raven"):
            cy_b = ny + (11.0 if sid == "raven" else 10.0)
            a[(sid, "front")] = JawAnchor((128.0, ny + (1.0 if sid == "raven" else 0.5)), (128.0 - hw, ny - 0.5), cy_b, style, front_half_w=hw, nose_y=ny)
        else:
            a[(sid, "front")] = JawAnchor(
                lip_tip=(128.0, my),
                jaw_hinge=(128.0 - hw, my - 2.0),
                chin_y=cy,
                jaw_style=style,
                front_half_w=hw,
                nose_y=ny,
            )

        # THREE_QUARTER_RIGHT — anchored directly to actual snout/muzzle/beak edge!
        fx = _v3_3q_head_front_x(sid)
        if sid == "raven":
            # Beak path: M 150,ny-9 C 170,ny-6 180,ny+3 173,ny+11 Q 158,ny+12 149,ny+9
            a[(sid, "three_quarter_right")] = JawAnchor((171.0, ny + 4.0), (149.5, ny + 3.0), ny + 12.0, style, nose_y=ny)
        elif sid == "barn_owl":
            # Beak path: M 150,ny-6 C 166,ny-2 170,ny+4 160,ny+12 Q 148,ny+10 150,ny-6
            a[(sid, "three_quarter_right")] = JawAnchor((162.5, ny + 4.5), (149.0, ny + 4.0), ny + 11.5, style, nose_y=ny)
        elif sid == "emperor_penguin":
            a[(sid, "three_quarter_right")] = JawAnchor((164.0, ny + 4.0), (149.5, ny + 3.5), ny + 11.5, style, nose_y=ny)
        elif sid == "capybara":
            # Broad rectangular box: x=136..174, y=ny-14..ny+22 -> mouth hits right front edge 174!
            a[(sid, "three_quarter_right")] = JawAnchor((174.0, ny + 10.5), (150.0, ny + 9.5), ny + 22.0, style, ctrl_y_bias=2.2, nose_y=ny)
        elif sid == "tree_frog":
            # Wide frog silhouette edge: right ~172
            a[(sid, "three_quarter_right")] = JawAnchor((169.0, my - 1.5), (132.0, my - 1.0), cy, style, ctrl_y_bias=6.5, nose_y=ny)
        elif sid == "koala":
            # Big koala nose sits at cx+22=150, edge of head contour at fx
            a[(sid, "three_quarter_right")] = JawAnchor((160.0, ny + 11.5), (144.0, ny + 9.5), cy, style, ctrl_y_bias=2.2, nose_y=ny)
        else:
            # Mammal muzzle ellipse centered at cx+18=146, nose at (154, ny); hug cream edge cleanly!
            is_narrow = sid in ("tuxedo_cat", "cottontail_rabbit", "hedgehog", "fennec_fox", "tanuki", "snow_leopard")
            edge_x = min(fx - 4.0, 158.0 if is_narrow else 160.0)
            a[(sid, "three_quarter_right")] = JawAnchor((edge_x, ny + 6.5), (140.0, ny + 8.0), cy, style, ctrl_y_bias=2.4, nose_y=ny)

        # PROFILE_RIGHT for ALL 18 v3 base species!
        if sid in ("red_fox", "capybara", "barn_owl", "tuxedo_cat", "cottontail_rabbit", "grizzly_bear", "red_panda", "shiba_inu", "sea_otter", "hedgehog", "emperor_penguin", "tanuki", "snow_leopard", "koala", "corgi", "raven", "fennec_fox", "tree_frog"):
            px = _v3_prof_snout_x(sid)
            if sid in ("barn_owl", "emperor_penguin", "raven"):
                # Beak path: M 159/160,ny ... tip
                bx_tip = 185.0 if sid == "raven" else 177.0 if sid == "emperor_penguin" else 174.0
                a[(sid, "profile_right")] = JawAnchor((bx_tip, ny + 3.0), (159.0, ny + 3.5), ny + 10.5, style, nose_y=ny)
            elif sid == "capybara":
                a[(sid, "profile_right")] = JawAnchor((px - 3.5, ny + 9.5), (150.0, ny + 10.5), cy, style, ctrl_y_bias=2.0, nose_y=ny)
            elif sid == "tree_frog":
                a[(sid, "profile_right")] = JawAnchor((167.0, my - 1.5), (136.0, my - 1.0), cy, style, ctrl_y_bias=5.5, nose_y=ny)
            elif sid == "koala":
                # Big oval koala nose sits at x=164, y=ny+1 -> mouth tucks right underneath!
                a[(sid, "profile_right")] = JawAnchor((162.5, ny + 12.2), (144.0, ny + 10.5), cy, style, ctrl_y_bias=2.2, nose_y=ny)
            elif sid == "grizzly_bear":
                # Broad projecting ursid muzzle pad edge (~x=174)
                a[(sid, "profile_right")] = JawAnchor((170.5, ny + 8.5), (148.0, ny + 9.2), cy, style, ctrl_y_bias=2.2, nose_y=ny)
            else:
                # red_fox / tuxedo_cat / cottontail_rabbit / red_panda pointed/rounded snout edge right under nose at x=166
                a[(sid, "profile_right")] = JawAnchor((163.5, ny + 6.8), (145.0, ny + 8.2), cy, style, ctrl_y_bias=2.2, nose_y=ny)

    # ------------------------------------------------------------------
    # PART 2: ALL 18 NEW v4 SPECIES (front, 3/4 R, profile R — derived 1:1 from v4_heads.py!)
    # ------------------------------------------------------------------
    # Alpaca — camelid_cleft: ext=46 (3Q), 56 (Prof) -> tip_x = 128 + ext
    a[("alpaca", "front")] = JawAnchor((128.0, 144.0), (120.0, 148.0), 158.0, "camelid_cleft", front_half_w=8.0, nose_y=134.0)
    a[("alpaca", "three_quarter_right")] = JawAnchor((175.0, 139.0), (156.0, 143.0), 154.0, "camelid_cleft", ctrl_y_bias=2.2, nose_y=131.0)
    a[("alpaca", "profile_right")] = JawAnchor((185.0, 139.0), (165.0, 143.0), 154.0, "camelid_cleft", ctrl_y_bias=2.2, nose_y=131.0)

    # T-Rex — theropod_jaw: boxy snout ext=46 (3Q), 58 (Prof), jaw seam y~134..136
    a[("t_rex", "front")] = JawAnchor((128.0, 140.0), (114.0, 138.0), 157.0, "theropod_jaw", front_half_w=14.0, nose_y=122.0)
    a[("t_rex", "three_quarter_right")] = JawAnchor((175.5, 132.5), (142.0, 134.5), 156.0, "theropod_jaw", ctrl_y_bias=3.2, nose_y=102.0)
    a[("t_rex", "profile_right")] = JawAnchor((187.5, 132.5), (144.0, 134.5), 156.0, "theropod_jaw", ctrl_y_bias=3.2, nose_y=102.0)

    # Triceratops — ceratopsian_beak: hooked parrot beak tx=128+ext (ext=44 3Q, 56 Prof)
    a[("triceratops", "front")] = JawAnchor((128.0, 144.0), (118.0, 144.0), 160.0, "ceratopsian_beak", front_half_w=10.0, nose_y=134.0)
    a[("triceratops", "three_quarter_right")] = JawAnchor((176.5, 141.0), (156.0, 142.0), 156.0, "ceratopsian_beak", ctrl_y_bias=2.0, nose_y=128.0)
    a[("triceratops", "profile_right")] = JawAnchor((188.5, 141.0), (168.0, 142.0), 156.0, "ceratopsian_beak", ctrl_y_bias=2.0, nose_y=128.0)

    # Stegosaurus — narrow_herbivore_beak: slim snout ext=42 (3Q), 52 (Prof)
    a[("stegosaurus", "front")] = JawAnchor((128.0, 143.0), (121.0, 143.0), 156.0, "narrow_herbivore_beak", front_half_w=7.0, nose_y=134.0)
    a[("stegosaurus", "three_quarter_right")] = JawAnchor((170.5, 135.5), (146.0, 137.0), 152.0, "narrow_herbivore_beak", ctrl_y_bias=2.4, nose_y=126.0)
    a[("stegosaurus", "profile_right")] = JawAnchor((180.5, 135.5), (154.0, 137.0), 152.0, "narrow_herbivore_beak", ctrl_y_bias=2.4, nose_y=126.0)

    # Brachiosaurus — sauropod_jaw: broad muzzle ext=44 (3Q), 56 (Prof)
    a[("brachiosaurus", "front")] = JawAnchor((128.0, 136.0), (118.0, 136.0), 152.0, "sauropod_jaw", front_half_w=10.0, nose_y=98.0)
    a[("brachiosaurus", "three_quarter_right")] = JawAnchor((173.0, 134.0), (146.0, 134.5), 152.0, "sauropod_jaw", ctrl_y_bias=2.4, nose_y=86.0)
    a[("brachiosaurus", "profile_right")] = JawAnchor((185.0, 134.0), (152.0, 134.5), 152.0, "sauropod_jaw", ctrl_y_bias=2.4, nose_y=86.0)

    # Ankylosaurus — armored_beak: low wedge skull ext=42 (3Q), 52 (Prof)
    a[("ankylosaurus", "front")] = JawAnchor((128.0, 146.0), (119.0, 146.0), 160.0, "armored_beak", front_half_w=9.0, nose_y=136.0)
    a[("ankylosaurus", "three_quarter_right")] = JawAnchor((170.5, 139.0), (148.0, 140.5), 156.0, "armored_beak", ctrl_y_bias=2.0, nose_y=126.0)
    a[("ankylosaurus", "profile_right")] = JawAnchor((180.5, 139.0), (156.0, 140.5), 156.0, "armored_beak", ctrl_y_bias=2.0, nose_y=126.0)

    # Parasaurolophus — hadrosaur_duckbill: flared duck-bill ext=46 (3Q), 58 (Prof)
    a[("parasaurolophus", "front")] = JawAnchor((128.0, 144.0), (116.0, 144.0), 158.0, "hadrosaur_duckbill", front_half_w=12.0, nose_y=134.0)
    a[("parasaurolophus", "three_quarter_right")] = JawAnchor((176.5, 137.5), (150.0, 139.0), 154.0, "hadrosaur_duckbill", ctrl_y_bias=2.4, nose_y=128.0)
    a[("parasaurolophus", "profile_right")] = JawAnchor((188.5, 137.5), (154.0, 139.0), 154.0, "hadrosaur_duckbill", ctrl_y_bias=2.4, nose_y=128.0)

    # Narwhal — cetacean_sweep: plump melon brow curving right to x~177
    a[("narwhal", "front")] = JawAnchor((128.0, 138.0), (114.0, 138.0), 162.0, "cetacean_sweep", front_half_w=14.0, nose_y=128.0)
    a[("narwhal", "three_quarter_right")] = JawAnchor((174.5, 135.5), (138.0, 137.0), 160.0, "cetacean_sweep", ctrl_y_bias=4.2, nose_y=128.0)
    a[("narwhal", "profile_right")] = JawAnchor((174.5, 135.5), (138.0, 137.0), 160.0, "cetacean_sweep", ctrl_y_bias=4.2, nose_y=128.0)

    # Blue Whale — cetacean_sweep: long flat-topped rostrum ext=48 (3Q), 60 (Prof)
    a[("blue_whale", "front")] = JawAnchor((128.0, 134.0), (106.0, 134.0), 162.0, "cetacean_sweep", front_half_w=22.0, nose_y=124.0)
    a[("blue_whale", "three_quarter_right")] = JawAnchor((179.0, 132.5), (124.0, 131.5), 160.0, "cetacean_sweep", ctrl_y_bias=5.5, nose_y=122.0)
    a[("blue_whale", "profile_right")] = JawAnchor((191.0, 132.5), (126.0, 131.5), 160.0, "cetacean_sweep", ctrl_y_bias=5.5, nose_y=122.0)

    # Atlantic Puffin — bird_beak_split: beak bx=150 (3Q)/160 (Prof), tip btip=178 (3Q)/194 (Prof)
    a[("atlantic_puffin", "front")] = JawAnchor((128.0, 127.0), (115.0, 127.0), 136.0, "bird_beak_split", front_half_w=13.0, nose_y=124.0)
    a[("atlantic_puffin", "three_quarter_right")] = JawAnchor((178.0, 126.5), (144.0, 128.5), 138.5, "bird_beak_split", nose_y=124.0)
    a[("atlantic_puffin", "profile_right")] = JawAnchor((194.0, 126.5), (154.0, 128.5), 138.5, "bird_beak_split", nose_y=124.0)

    # Sea Turtle — chelonian_beak: ext=42 (3Q), 52 (Prof)
    a[("sea_turtle", "front")] = JawAnchor((128.0, 136.0), (116.0, 136.0), 158.0, "chelonian_beak", front_half_w=12.0, nose_y=129.0)
    a[("sea_turtle", "three_quarter_right")] = JawAnchor((171.0, 135.5), (146.0, 136.0), 152.0, "chelonian_beak", ctrl_y_bias=3.0, nose_y=123.0)
    a[("sea_turtle", "profile_right")] = JawAnchor((181.0, 135.5), (152.0, 136.0), 152.0, "chelonian_beak", ctrl_y_bias=3.0, nose_y=123.0)

    # Axolotl — salamander_wide: ext=44 (3Q), 52 (Prof)
    a[("axolotl", "front")] = JawAnchor((128.0, 138.0), (110.0, 138.0), 156.0, "salamander_wide", front_half_w=18.0, nose_y=130.0)
    a[("axolotl", "three_quarter_right")] = JawAnchor((171.5, 134.5), (138.0, 136.5), 154.0, "salamander_wide", ctrl_y_bias=5.0, nose_y=126.0)
    a[("axolotl", "profile_right")] = JawAnchor((179.5, 134.5), (142.0, 136.5), 154.0, "salamander_wide", ctrl_y_bias=5.0, nose_y=126.0)

    # Octopus — cephalopod_subtle: tilted bulbous mantle edge ~164 in 3Q/Prof
    a[("octopus", "front")] = JawAnchor((128.0, 138.0), (120.0, 138.0), 158.0, "cephalopod_subtle", front_half_w=8.0, nose_y=130.0)
    a[("octopus", "three_quarter_right")] = JawAnchor((156.0, 136.0), (142.0, 137.0), 156.0, "cephalopod_subtle", ctrl_y_bias=3.2, nose_y=130.0)
    a[("octopus", "profile_right")] = JawAnchor((162.0, 136.0), (148.0, 137.0), 156.0, "cephalopod_subtle", ctrl_y_bias=3.2, nose_y=130.0)

    # Flamingo — bird_beak_split: curved bent filter-feeder bill following the pink-to-black kink!
    a[("flamingo", "front")] = JawAnchor((128.0, 124.0), (122.0, 122.0), 140.0, "bird_beak_split", front_half_w=6.0, nose_y=122.0)
    a[("flamingo", "three_quarter_right")] = JawAnchor((168.0, 134.0), (145.0, 121.0), 148.0, "bird_beak_split", ctrl_y_bias=-7.5, nose_y=122.0)
    a[("flamingo", "profile_right")] = JawAnchor((180.0, 134.0), (153.0, 121.0), 148.0, "bird_beak_split", ctrl_y_bias=-7.5, nose_y=122.0)

    # Kingfisher — bird_beak_split: dagger bill bx=150 (3Q)/158 (Prof), btip=194 (3Q)/212 (Prof)
    a[("kingfisher", "front")] = JawAnchor((128.0, 124.0), (120.0, 124.0), 130.0, "bird_beak_split", front_half_w=8.0, nose_y=122.0)
    a[("kingfisher", "three_quarter_right")] = JawAnchor((194.0, 123.0), (142.0, 123.5), 131.0, "bird_beak_split", nose_y=122.0)
    a[("kingfisher", "profile_right")] = JawAnchor((212.0, 123.0), (150.0, 123.5), 131.0, "bird_beak_split", nose_y=122.0)

    # Highland Cow — bovine_lip: broad flat rectangular muzzle ext=44 (3Q), 56 (Prof)
    a[("highland_cow", "front")] = JawAnchor((128.0, 150.0), (116.0, 150.0), 159.0, "bovine_lip", front_half_w=12.0, nose_y=138.0)
    a[("highland_cow", "three_quarter_right")] = JawAnchor((174.0, 144.0), (154.0, 145.0), 156.0, "bovine_lip", ctrl_y_bias=2.0, nose_y=132.0)
    a[("highland_cow", "profile_right")] = JawAnchor((186.0, 144.0), (166.0, 145.0), 156.0, "bovine_lip", ctrl_y_bias=2.0, nose_y=132.0)

    # Raccoon — pointed_snout_jaw: triangular snout ext=44 (3Q), 56 (Prof)
    a[("raccoon", "front")] = JawAnchor((128.0, 140.0), (121.0, 140.0), 152.0, "pointed_snout_jaw", front_half_w=7.0, nose_y=128.0)
    a[("raccoon", "three_quarter_right")] = JawAnchor((171.5, 136.5), (150.0, 139.0), 152.0, "pointed_snout_jaw", ctrl_y_bias=2.4, nose_y=126.0)
    a[("raccoon", "profile_right")] = JawAnchor((183.5, 136.5), (160.0, 139.0), 152.0, "pointed_snout_jaw", ctrl_y_bias=2.4, nose_y=126.0)

    # Pangolin — conical_under_mouth: long downward-tapered conical snout ext=48 (3Q), 60 (Prof)
    a[("pangolin", "front")] = JawAnchor((128.0, 144.0), (122.0, 144.0), 158.0, "conical_under_mouth", front_half_w=6.0, nose_y=136.0)
    a[("pangolin", "three_quarter_right")] = JawAnchor((174.5, 143.5), (158.0, 144.5), 154.0, "conical_under_mouth", ctrl_y_bias=2.0, nose_y=138.0)
    a[("pangolin", "profile_right")] = JawAnchor((186.5, 143.5), (170.0, 144.5), 154.0, "conical_under_mouth", ctrl_y_bias=2.0, nose_y=138.0)

    return a


JAW_ANCHORS: dict[tuple[str, str], JawAnchor] = _build_all_jaw_anchors()


def get_jaw_anchor(species_id: str, angle: str = "front") -> JawAnchor:
    if (species_id, angle) in JAW_ANCHORS:
        return JAW_ANCHORS[(species_id, angle)]
    return JAW_ANCHORS[(species_id, "front")]


def validate_jaw_anchors() -> None:
    """Assert every single one of all 36 species has valid geometric jaw anchors."""
    all_sids = [s.species_id for s in SPECIES_LIST] + [s.species_id for s in NEW_V4_SPECIES]
    assert len(all_sids) == 36, f"Expected 36 species, got {len(all_sids)}"
    for sid in all_sids:
        for ang in ("front", "three_quarter_right"):
            key = (sid, ang)
            assert key in JAW_ANCHORS, f"Missing JawAnchor {key}"
            anc = JAW_ANCHORS[key]
            lx, ly = anc.lip_tip
            hx, hy = anc.jaw_hinge
            assert 80.0 <= lx <= 220.0 and 100.0 <= ly <= 162.0, f"Out-of-bounds lip_tip {key}: {anc.lip_tip}"
            assert 80.0 <= hx <= 220.0 and 100.0 <= hy <= 162.0, f"Out-of-bounds jaw_hinge {key}: {anc.jaw_hinge}"
            assert ly < anc.chin_y, f"lip_tip below chin_y {key}: {ly} >= {anc.chin_y}"
            if ang == "three_quarter_right":
                assert lx > hx, f"3Q lip_tip must lie ahead of jaw_hinge {key}: {lx} <= {hx}"
        if (sid, "profile_right") in JAW_ANCHORS:
            anc = JAW_ANCHORS[(sid, "profile_right")]
            assert anc.lip_tip[0] > anc.jaw_hinge[0], f"Profile lip_tip behind hinge {sid}"
            assert anc.lip_tip[1] < anc.chin_y, f"Profile lip_tip below chin {sid}"


def _open_cavity(
    x_back: float,
    y_back: float,
    x_front: float,
    y_front: float,
    open_h: float,
    chin_y: float,
    curve_bias: float = 0.0,
) -> list[Prim]:
    """Sculpted anatomical parted-jaw mouth cavity (ZERO floating dot!).

    Layers:
      1. Deep plum-wine mouth interior shape strictly clamped above `chin_y`
      2. Warm guava-coral nested tongue crescent tucked at bottom inside cavity
      3. Tapered upper-lip overhang contour shape along top seam
    """
    mx, my = (x_back + x_front) * 0.5, (y_back + y_front) * 0.5
    h = max(3.6, min(open_h, chin_y - max(y_back, y_front) - 1.5))
    y_bot = min(chin_y - 1.0, my + h)
    y_top = my + curve_bias * 0.25
    dx = x_front - x_back
    cavity_d = (
        f"{move(x_back, y_back)} "
        f"{cubic(x_back + dx * 0.30, y_bot, x_back + dx * 0.78, y_bot - 0.5, x_front, y_front)} "
        f"{quad(mx, y_top, x_back, y_back)} Z"
    )
    # Nested warm coral tongue resting cleanly on lower floor of mouth cavity
    tx0 = x_back + dx * 0.22
    tx1 = x_back + dx * 0.78
    ty_base = min(chin_y - 1.2, y_bot - 0.4)
    ty_arch = max(y_top + 1.4, ty_base - h * 0.52)
    tongue_d = f"{move(tx0, ty_base - 0.6)} {quad((tx0 + tx1) * 0.5, ty_arch, tx1, ty_base - 0.8)} {quad((tx0 + tx1) * 0.5, ty_base + 0.3, tx0, ty_base - 0.6)} Z"
    return [
        Prim(d=cavity_d, fill="#5A2535"),
        Prim(d=tongue_d, fill="#DC7674"),
        Prim(d=f"{move(x_back, y_back)} {quad(mx, y_top, x_front, y_front)}", stroke=INK_LIGHT, sw=1.75),
    ]


def _surprised_parted_jaw(
    x_back: float,
    y_back: float,
    x_front: float,
    y_front: float,
    chin_y: float,
    is_conical: bool = False,
) -> list[Prim]:
    """Sculpted surprised 'oh' parted-jaw oval nested along the jaw seam (NO snout-tip dot!)."""
    span = abs(x_front - x_back)
    cx_m = x_back + (x_front - x_back) * (0.64 if not is_conical else 0.72)
    rx = max(3.6, min(6.2, span * 0.24))
    max_ry = max(3.2, min(5.8, (chin_y - max(y_back, y_front)) * 0.42))
    cy_m = min(chin_y - max_ry - 1.5, (y_back + y_front) * 0.5 + max_ry * 0.48)
    # Soft recessed lip border + deep plum-wine interior + tiny warm tongue glimpse
    return [
        Prim(d=ellipse_d(cx_m, cy_m, rx + 0.9, max_ry + 0.9), fill="#33202E", opacity=0.28),
        Prim(d=ellipse_d(cx_m, cy_m, rx, max_ry), fill="#5A2535"),
        Prim(d=ellipse_d(cx_m, cy_m + max_ry * 0.36, rx * 0.66, max_ry * 0.36), fill="#DC7674"),
    ]


def render_jaw_mouth(
    anchor: JawAnchor,
    expr: str = "calm_warm",
    angle: str = "front",
    jaw_col: str | None = None,
) -> list[Prim]:
    """Render Mirror v4.5 NEGATIVE-SPACE & TWO-PLANE sculpted mouth anchored to `anchor`!"""
    lx, ly = anchor.lip_tip
    hx, hy = anchor.jaw_hinge
    cy = anchor.chin_y
    st = anchor.jaw_style
    sw = anchor.front_half_w
    col = jaw_col or ("#CA988B" if st == "bovine_lip" else "#F4EDE1")

    # ------------------------------------------------------------
    # RULE E: Birds — beak split handled by two_plane_split_beak() in 3/4 & Prof!
    # ------------------------------------------------------------
    if st == "bird_beak_split":
        if angle == "front":
            if expr == "laughing_crinkle":
                return _open_cavity(128 - sw * 0.52, ly + 0.8, 128 + sw * 0.52, ly + 0.8, 6.2, cy)
            if expr == "surprised_oh":
                return _surprised_parted_jaw(128 - 6.0, ly + 0.6, 128 + 6.0, ly + 0.6, cy)
            return []
        # Beak polygon itself is already split into two separate mandibles with real negative space!
        return []

    # ------------------------------------------------------------
    # RULE A & B: 3/4 RIGHT & PROFILE RIGHT — TRUE TWO-PLANE HINGED NEGATIVE-SPACE JAW!
    # ------------------------------------------------------------
    if angle in ("three_quarter_right", "profile_right"):
        return hinged_jaw_mouth_wedge(
            hx=hx,
            hy=hy,
            lx=lx,
            ly=ly,
            chin_y=cy,
            jaw_col=col,
            expr=expr,
            ctrl_bias=anchor.ctrl_y_bias,
        )

    # ------------------------------------------------------------
    # RULE C: FRONT — Scandinavian cut-paper twin upper-lip cushions + shaded chin!
    # ------------------------------------------------------------
    if st == "camelid_cleft":
        return front_cutpaper_cushion_mouth(128.0, ly, cy, max(9.0, sw), col, expr=expr, cleft=True)
    if st in ("feline_w_muzzle", "pointed_snout_jaw", "rodent_philtrum"):
        return front_cutpaper_cushion_mouth(128.0, ly, cy, max(8.5, sw), col, expr=expr, cleft=True)
    if st in ("amphibian_wide", "salamander_wide", "cetacean_sweep"):
        return front_cutpaper_cushion_mouth(128.0, ly, cy, sw, col, expr=expr, cleft=False)
    if st == "theropod_jaw":
        out = front_cutpaper_cushion_mouth(128.0, ly, cy, sw, col, expr=expr, cleft=False)
        if expr in ("calm_warm", "joyful_smile"):
            out.append(Prim(d=f"{move(118, ly - 0.5)} {quad(120, ly + 4.4, 122, ly - 0.5)} Z", fill="#FBF8F0"))
            out.append(Prim(d=f"{move(134, ly - 0.5)} {quad(136, ly + 4.4, 138, ly - 0.5)} Z", fill="#FBF8F0"))
        return out
    return front_cutpaper_cushion_mouth(128.0, ly, cy, sw, col, expr=expr, cleft=False)
