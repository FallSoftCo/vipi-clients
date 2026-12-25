"""Central registry of all 18 distinct Mirror v3 Species Classes with anatomical landmarks."""

from __future__ import annotations

from dataclasses import dataclass, field


@dataclass
class SpeciesSpec:
    species_id: str
    display_name: str
    species_class: str  # canid, felid, ursid, rodent, owl, corvid, penguin, amphibian, marsupial, insectivore, mustelid, procyonid, lagomorph, ailurid
    # Palette (Guava & Ink editorial tones)
    fur_primary: str
    fur_secondary: str
    inner_ear: str
    eye_color: str
    accent_primary: str
    accent_secondary: str
    bg_hex: str
    nose_color: str = "#352233"
    paw_color: str | None = None
    # Cranium landmarks (canvas 256 x 340, ground y = 318)
    head_top_y: float = 62.0
    head_rx_top: float = 40.0
    head_y_upper: float = 92.0
    head_rx_cheek: float = 48.0
    head_y_cheek: float = 122.0
    head_rx_jaw: float = 38.0
    head_y_jaw: float = 144.0
    chin_y: float = 156.0
    cheek_tuft: float = 0.0
    crown_flat: float = 0.56
    # Face landmarks
    eye_dx: float = 20.0
    eye_y: float = 114.0
    eye_scale: float = 1.0
    eye_style: str = "almond_warm"
    brow_y: float = 96.0
    nose_y: float = 128.0
    muzzle_rx: float = 16.0
    muzzle_ry: float = 11.0
    mouth_y: float = 138.0
    # Ears
    ear_style: str = "pointed_tall"
    ear_base_x: float = 30.0
    ear_base_y: float = 78.0
    ear_w: float = 20.0
    ear_h: float = 34.0
    ear_tilt_deg: float = 16.0
    # Body landmarks (full-body)
    neck_y: float = 156.0
    neck_hw: float = 22.0
    shoulder_y: float = 172.0
    shoulder_hw: float = 35.0
    chest_y: float = 200.0
    waist_y: float = 220.0
    waist_hw: float = 32.0
    hip_y: float = 238.0
    hip_hw: float = 36.0
    crotch_y: float = 248.0
    arm_w_top: float = 11.5
    arm_w_end: float = 9.0
    arm_dx_end: float = 15.0
    arm_len: float = 54.0
    arm_bend_x: float = 7.0
    leg_dx: float = 16.5
    leg_top_y: float = 240.0
    leg_w_top: float = 12.5
    leg_w_end: float = 10.0
    ankle_y: float = 300.0
    foot_rx: float = 15.5
    foot_ry: float = 8.5
    foot_toe_out: float = 3.5
    # Optional default outfit & mood accents for showcase lineup
    default_outfit: str = "hoodie_cozy"
    default_outer: str | None = None
    default_scarf: str | None = None
    default_bottoms: str | None = "jeans_cuffed"
    default_shoes: str | None = "sneakers_canvas"
    default_headwear: str | None = None
    default_glasses: str | None = None
    default_prop: str | None = None
    outfit_color: str = "#7A4556"
    # Extra flags
    is_bird: bool = False
    has_whiskers: bool = False
    portrait_cy: float = 118.0
    portrait_size: float = 190.0
    family: str = "woodland"
    biome: str = "universal"
    extras: dict[str, float | str | bool] = field(default_factory=dict)

    @property
    def eff_paw(self) -> str:
        return self.paw_color or self.fur_primary

    def bone_pivots(self) -> dict[str, list[float]]:
        sh_l_x = 128.0 - self.shoulder_hw + 5.0
        sh_r_x = 128.0 + self.shoulder_hw - 5.0
        ear_l_x = 128.0 - self.ear_base_x
        ear_r_x = 128.0 + self.ear_base_x
        return {
            "root": [128.0, 318.0],
            "hips": [128.0, round(self.waist_y, 1)],
            "leg_l": [round(128.0 - self.leg_dx, 1), round(self.leg_top_y, 1)],
            "foot_l": [round(128.0 - self.leg_dx - 1.5, 1), round(self.ankle_y, 1)],
            "leg_r": [round(128.0 + self.leg_dx, 1), round(self.leg_top_y, 1)],
            "foot_r": [round(128.0 + self.leg_dx + 1.5, 1), round(self.ankle_y, 1)],
            "tail": [round(128.0 - self.hip_hw * 0.78, 1), round(self.hip_y - 10.0, 1)],
            "torso": [128.0, round(self.chest_y, 1)],
            "wings": [128.0, round(self.shoulder_y + 12.0, 1)],
            "arm_l": [round(sh_l_x, 1), round(self.shoulder_y + 4.0, 1)],
            "arm_r": [round(sh_r_x, 1), round(self.shoulder_y + 4.0, 1)],
            "prop_right": [round(sh_r_x + self.arm_dx_end, 1), round(self.shoulder_y + 4.0 + self.arm_len, 1)],
            "prop_left": [round(sh_l_x - self.arm_dx_end, 1), round(self.shoulder_y + 4.0 + self.arm_len, 1)],
            "scarf": [128.0, round(self.neck_y + 3.0, 1)],
            "head": [128.0, round(self.chin_y - 6.0, 1)],
            "ear_l": [round(ear_l_x, 1), round(self.ear_base_y, 1)],
            "ear_r": [round(ear_r_x, 1), round(self.ear_base_y, 1)],
            "eyes": [128.0, round(self.eye_y, 1)],
            "brows": [128.0, round(self.brow_y, 1)],
            "nose_muzzle": [128.0, round(self.nose_y, 1)],
            "mouth": [128.0, round(self.mouth_y, 1)],
            "glasses": [128.0, round(self.eye_y, 1)],
            "headwear": [128.0, round(self.head_top_y + 8.0, 1)],
        }


SPECIES_LIST: list[SpeciesSpec] = [
    # 1. Red Fox — sleek clever silhouette, tall rust ears w/ dark tips, fluffy cheek ruffs, bushy white-tipped tail
    SpeciesSpec(
        species_id="red_fox", display_name="Red Fox", species_class="canid",
        fur_primary="#C9674E", fur_secondary="#F6EBDA", inner_ear="#E8B9A6",
        eye_color="#57392E", accent_primary="#6E3548", accent_secondary="#DFAE62",
        bg_hex="#E5E4DC", nose_color="#3E2735", paw_color="#4B343E",
        head_top_y=70, head_rx_top=37, head_y_upper=98, head_rx_cheek=47, head_y_cheek=126,
        head_rx_jaw=34, head_y_jaw=147, chin_y=157, cheek_tuft=7.5, crown_flat=0.52,
        eye_dx=19.5, eye_y=117, eye_scale=1.0, eye_style="almond_warm",
        brow_y=99, nose_y=131, muzzle_rx=18, muzzle_ry=12, mouth_y=141,
        ear_style="fox_tall", ear_base_x=24, ear_base_y=84, ear_w=24, ear_h=44, ear_tilt_deg=18,
        neck_y=157, neck_hw=18, shoulder_y=172, shoulder_hw=31, chest_y=198,
        waist_y=218, waist_hw=28, hip_y=236, hip_hw=32, crotch_y=246,
        arm_w_top=10.0, arm_w_end=8.0, arm_dx_end=21, arm_len=50, arm_bend_x=9.0,
        leg_dx=14.5, leg_top_y=238, leg_w_top=11.0, leg_w_end=8.5, ankle_y=299,
        foot_rx=15.5, foot_ry=8.2, default_headwear="beret_guava", default_glasses="glasses_round",
        default_outer="trench_editorial", default_scarf="scarf_knit", default_prop="coffee_cup",
        outfit_color="#6E3B4B", portrait_cy=114, portrait_size=196,
    ),
    # 2. Capybara — iconic chill square-snout silhouette, tiny round ears, zen half-lidded eyes, pear body
    SpeciesSpec(
        species_id="capybara", display_name="Capybara", species_class="rodent",
        fur_primary="#996244", fur_secondary="#E5CBAE", inner_ear="#BD8D72",
        eye_color="#3E2735", accent_primary="#4D7A6C", accent_secondary="#E69F45",
        bg_hex="#E2E6DB", nose_color="#4E3128", paw_color="#6B4230",
        head_top_y=70, head_rx_top=44, head_y_upper=96, head_rx_cheek=48, head_y_cheek=132,
        head_rx_jaw=42, head_y_jaw=152, chin_y=160, cheek_tuft=0.0, crown_flat=0.68,
        eye_dx=22.5, eye_y=112, eye_scale=0.92, eye_style="zen_oval",
        brow_y=97, nose_y=132, muzzle_rx=24, muzzle_ry=17, mouth_y=146,
        ear_style="tiny_round", ear_base_x=34, ear_base_y=79, ear_w=13, ear_h=14, ear_tilt_deg=26,
        neck_y=160, neck_hw=29, shoulder_y=172, shoulder_hw=37, chest_y=200,
        waist_y=224, waist_hw=40, hip_y=244, hip_hw=42, crotch_y=252,
        arm_w_top=11.5, arm_w_end=9.0, arm_dx_end=19, arm_len=48, arm_bend_x=7.5,
        leg_dx=17.5, leg_top_y=246, leg_w_top=13.5, leg_w_end=10.5, ankle_y=299,
        foot_rx=16.5, foot_ry=8.5, default_scarf="scarf_knit", default_prop="coffee_cup",
        outfit_color="#4D7A6C", portrait_cy=120, portrait_size=186, extras={"yuzu_hat": True},
    ),
    # 3. Barn Owl — heart-shaped facial disc, luminous amber-dark eyes, hooked beak, scalloped wings & feathered ankles
    SpeciesSpec(
        species_id="barn_owl", display_name="Barn Owl", species_class="owl",
        fur_primary="#B98B60", fur_secondary="#F7EFE2", inner_ear="#E2C2A2",
        eye_color="#3E2735", accent_primary="#5D5570", accent_secondary="#DFAE62",
        bg_hex="#E3E5DB", nose_color="#DFAE62", paw_color="#C4934E",
        head_top_y=64, head_rx_top=43, head_y_upper=96, head_rx_cheek=47, head_y_cheek=124,
        head_rx_jaw=37, head_y_jaw=148, chin_y=158, cheek_tuft=3.0, crown_flat=0.60,
        eye_dx=20.0, eye_y=114, eye_scale=1.18, eye_style="owl_disc",
        brow_y=94, nose_y=124, muzzle_rx=12, muzzle_ry=10, mouth_y=138,
        ear_style="owl_tufts", ear_base_x=31, ear_base_y=76, ear_w=17, ear_h=20, ear_tilt_deg=34,
        neck_y=158, neck_hw=24, shoulder_y=172, shoulder_hw=35, chest_y=200,
        waist_y=222, waist_hw=35, hip_y=240, hip_hw=35, crotch_y=252,
        arm_w_top=12.0, arm_w_end=8.5, arm_dx_end=15, arm_len=56, arm_bend_x=9.0,
        leg_dx=14.0, leg_top_y=248, leg_w_top=9.5, leg_w_end=6.5, ankle_y=302,
        foot_rx=14.5, foot_ry=7.0, is_bird=True, default_glasses="glasses_round",
        default_prop="open_book", default_outer="trench_editorial",
        portrait_cy=116, portrait_size=190,
    ),
    # 4. Tuxedo Cat — crisp plum-charcoal coat, white chest bib & socks, sage almond eyes, delicate whiskers
    SpeciesSpec(
        species_id="tuxedo_cat", display_name="Tuxedo Cat", species_class="felid",
        fur_primary="#423A52", fur_secondary="#F6EFE4", inner_ear="#E5ADB4",
        eye_color="#5A8C7D", accent_primary="#9E4858", accent_secondary="#DFAE62",
        bg_hex="#E6E1E8", nose_color="#C9808E", paw_color="#F6EFE4",
        head_top_y=70, head_rx_top=40, head_y_upper=98, head_rx_cheek=46, head_y_cheek=124,
        head_rx_jaw=35, head_y_jaw=146, chin_y=156, cheek_tuft=5.0, crown_flat=0.58,
        eye_dx=19.5, eye_y=115, eye_scale=1.06, eye_style="cat_bright",
        brow_y=97, nose_y=127, muzzle_rx=15, muzzle_ry=10, mouth_y=137,
        ear_style="cat_pointed", ear_base_x=27, ear_base_y=84, ear_w=21, ear_h=33, ear_tilt_deg=18,
        neck_y=156, neck_hw=18, shoulder_y=172, shoulder_hw=30, chest_y=198,
        waist_y=218, waist_hw=27, hip_y=236, hip_hw=31, crotch_y=246,
        arm_w_top=9.8, arm_w_end=7.8, arm_dx_end=20, arm_len=50, arm_bend_x=8.5,
        leg_dx=14.0, leg_top_y=238, leg_w_top=10.8, leg_w_end=8.5, ankle_y=299,
        foot_rx=15.0, foot_ry=8.2, has_whiskers=True, default_headwear="beret_guava",
        default_scarf="scarf_knit", outfit_color="#944757", portrait_cy=114, portrait_size=192,
    ),
    # 5. Cottontail Rabbit — tall expressive slightly-tilted ears, fluffy cheeks, cotton tail, springy feet
    SpeciesSpec(
        species_id="cottontail_rabbit", display_name="Cottontail Rabbit", species_class="lagomorph",
        fur_primary="#D9C2B4", fur_secondary="#F7EFE5", inner_ear="#E8B2B6",
        eye_color="#493132", accent_primary="#C46A5E", accent_secondary="#E3C174",
        bg_hex="#EDE0DC", nose_color="#C9808A", paw_color="#EFE6DD",
        head_top_y=76, head_rx_top=39, head_y_upper=102, head_rx_cheek=47, head_y_cheek=130,
        head_rx_jaw=38, head_y_jaw=150, chin_y=159, cheek_tuft=4.5, crown_flat=0.56,
        eye_dx=19.5, eye_y=120, eye_scale=1.08, eye_style="dewy_round",
        brow_y=102, nose_y=132, muzzle_rx=15, muzzle_ry=10, mouth_y=142,
        ear_style="rabbit_tall", ear_base_x=18, ear_base_y=80, ear_w=17, ear_h=56, ear_tilt_deg=11,
        neck_y=159, neck_hw=19, shoulder_y=173, shoulder_hw=30, chest_y=199,
        waist_y=220, waist_hw=30, hip_y=238, hip_hw=35, crotch_y=248,
        arm_w_top=10.0, arm_w_end=8.0, arm_dx_end=19, arm_len=48, arm_bend_x=8.0,
        leg_dx=15.0, leg_top_y=240, leg_w_top=12.0, leg_w_end=9.2, ankle_y=299,
        foot_rx=18.0, foot_ry=8.0, default_headwear="beanie_knit",
        outfit_color="#C46A5E", portrait_cy=108, portrait_size=212,
    ),
    # 6. Grizzly Bear — broad powerful shoulders, stout rounded ears, rich coffee-umber coat, warm tan muzzle
    SpeciesSpec(
        species_id="grizzly_bear", display_name="Grizzly Bear", species_class="ursid",
        fur_primary="#6E4634", fur_secondary="#E0C3A2", inner_ear="#B38262",
        eye_color="#3E2735", accent_primary="#3F695B", accent_secondary="#DFAE62",
        bg_hex="#E8DFD5", nose_color="#3E2735", paw_color="#573628",
        head_top_y=64, head_rx_top=44, head_y_upper=94, head_rx_cheek=50, head_y_cheek=126,
        head_rx_jaw=42, head_y_jaw=148, chin_y=158, cheek_tuft=3.5, crown_flat=0.60,
        eye_dx=21.0, eye_y=114, eye_scale=0.92, eye_style="dewy_round",
        brow_y=96, nose_y=128, muzzle_rx=20, muzzle_ry=14, mouth_y=142,
        ear_style="bear_round", ear_base_x=34, ear_base_y=76, ear_w=17, ear_h=17, ear_tilt_deg=24,
        neck_y=158, neck_hw=29, shoulder_y=170, shoulder_hw=41, chest_y=200,
        waist_y=222, waist_hw=39, hip_y=242, hip_hw=40, crotch_y=250,
        arm_w_top=14.0, arm_w_end=11.0, arm_dx_end=21, arm_len=52, arm_bend_x=8.5,
        leg_dx=18.5, leg_top_y=242, leg_w_top=15.0, leg_w_end=11.8, ankle_y=298,
        foot_rx=18.0, foot_ry=9.0, default_scarf="scarf_knit", default_outer="trench_editorial",
        outfit_color="#3F695B", portrait_cy=116, portrait_size=192,
    ),
    # 7. Red Panda — cream brow spots, chestnut eye mask, white ear rims, russet coat, dark espresso legs, lush ringed tail!
    SpeciesSpec(
        species_id="red_panda", display_name="Red Panda", species_class="ailurid",
        fur_primary="#B94F38", fur_secondary="#F5EBDD", inner_ear="#EBD1BA",
        eye_color="#3E2735", accent_primary="#3D6E68", accent_secondary="#E6BE6A",
        bg_hex="#EBE1D6", nose_color="#3E2735", paw_color="#4B3034",
        head_top_y=68, head_rx_top=41, head_y_upper=96, head_rx_cheek=50, head_y_cheek=126,
        head_rx_jaw=39, head_y_jaw=148, chin_y=157, cheek_tuft=7.5, crown_flat=0.58,
        eye_dx=20.0, eye_y=116, eye_scale=1.0, eye_style="dewy_round",
        brow_y=97, nose_y=129, muzzle_rx=18, muzzle_ry=12, mouth_y=140,
        ear_style="panda_round", ear_base_x=31, ear_base_y=79, ear_w=20, ear_h=24, ear_tilt_deg=28,
        neck_y=157, neck_hw=21, shoulder_y=172, shoulder_hw=33, chest_y=198,
        waist_y=220, waist_hw=32, hip_y=238, hip_hw=35, crotch_y=248,
        arm_w_top=11.0, arm_w_end=8.8, arm_dx_end=21, arm_len=50, arm_bend_x=8.5,
        leg_dx=15.5, leg_top_y=240, leg_w_top=12.5, leg_w_end=9.8, ankle_y=299,
        foot_rx=15.5, foot_ry=8.5, default_headwear="beanie_knit", default_scarf="scarf_knit",
        outfit_color="#3D6E68", portrait_cy=114, portrait_size=192,
    ),
    # 8. Shiba Inu — plush round cheeks, tan eyebrow dots, crisp dark triangle ears, curled donut tail
    SpeciesSpec(
        species_id="shiba_inu", display_name="Shiba Inu", species_class="canid",
        fur_primary="#D9934E", fur_secondary="#F7EEE0", inner_ear="#EBC1A0",
        eye_color="#422B28", accent_primary="#8C3E4F", accent_secondary="#4D7A6C",
        bg_hex="#ECE3D5", nose_color="#3E2735", paw_color="#F2E4D0",
        head_top_y=69, head_rx_top=41, head_y_upper=98, head_rx_cheek=49, head_y_cheek=126,
        head_rx_jaw=39, head_y_jaw=148, chin_y=158, cheek_tuft=5.5, crown_flat=0.58,
        eye_dx=20.0, eye_y=115, eye_scale=0.98, eye_style="almond_warm",
        brow_y=97, nose_y=129, muzzle_rx=19, muzzle_ry=13, mouth_y=140,
        ear_style="shiba_tri", ear_base_x=29, ear_base_y=84, ear_w=20, ear_h=30, ear_tilt_deg=22,
        neck_y=158, neck_hw=22, shoulder_y=172, shoulder_hw=33, chest_y=198,
        waist_y=218, waist_hw=31, hip_y=237, hip_hw=34, crotch_y=246,
        arm_w_top=11.0, arm_w_end=8.5, arm_dx_end=20, arm_len=50, arm_bend_x=8.5,
        leg_dx=15.0, leg_top_y=238, leg_w_top=12.0, leg_w_end=9.2, ankle_y=299,
        foot_rx=15.5, foot_ry=8.2, default_scarf="scarf_knit",
        outfit_color="#47536A", portrait_cy=115, portrait_size=192,
    ),
    # 9. Sea Otter — velvety cocoa head, cream face mask, tiny low ears, whiskered muzzle, sleek tail
    SpeciesSpec(
        species_id="sea_otter", display_name="Sea Otter", species_class="mustelid",
        fur_primary="#75513E", fur_secondary="#EFE0CE", inner_ear="#BA8D74",
        eye_color="#3E2735", accent_primary="#4B6F7E", accent_secondary="#E2B96A",
        bg_hex="#DAE4E4", nose_color="#3E2735", paw_color="#573B2E",
        head_top_y=69, head_rx_top=41, head_y_upper=96, head_rx_cheek=47, head_y_cheek=126,
        head_rx_jaw=40, head_y_jaw=148, chin_y=158, cheek_tuft=2.5, crown_flat=0.62,
        eye_dx=19.5, eye_y=114, eye_scale=0.95, eye_style="dewy_round",
        brow_y=98, nose_y=128, muzzle_rx=20, muzzle_ry=14, mouth_y=141,
        ear_style="tiny_round", ear_base_x=37, ear_base_y=96, ear_w=11, ear_h=12, ear_tilt_deg=42,
        neck_y=158, neck_hw=24, shoulder_y=172, shoulder_hw=33, chest_y=200,
        waist_y=222, waist_hw=33, hip_y=242, hip_hw=36, crotch_y=252,
        arm_w_top=10.5, arm_w_end=8.5, arm_dx_end=19, arm_len=46, arm_bend_x=8.0,
        leg_dx=15.0, leg_top_y=244, leg_w_top=11.8, leg_w_end=9.2, ankle_y=300,
        foot_rx=16.5, foot_ry=8.0, has_whiskers=True, default_scarf="scarf_knit",
        outfit_color="#4B6F7E", portrait_cy=118, portrait_size=186,
    ),
    # 10. Hedgehog — layered scalloped quill crest behind head & back, cream soft belly & pointed snout
    SpeciesSpec(
        species_id="hedgehog", display_name="Hedgehog", species_class="insectivore",
        fur_primary="#6E4B3B", fur_secondary="#F2E4D3", inner_ear="#E5A8A4",
        eye_color="#3E2735", accent_primary="#AD584D", accent_secondary="#DEC06F",
        bg_hex="#ECE0D4", nose_color="#3E2735", paw_color="#E4CBB4",
        head_top_y=70, head_rx_top=40, head_y_upper=98, head_rx_cheek=46, head_y_cheek=126,
        head_rx_jaw=38, head_y_jaw=148, chin_y=158, cheek_tuft=2.5, crown_flat=0.58,
        eye_dx=19.0, eye_y=117, eye_scale=1.02, eye_style="dewy_round",
        brow_y=99, nose_y=131, muzzle_rx=17, muzzle_ry=12, mouth_y=142,
        ear_style="tiny_round", ear_base_x=31, ear_base_y=84, ear_w=13, ear_h=14, ear_tilt_deg=24,
        neck_y=158, neck_hw=24, shoulder_y=172, shoulder_hw=34, chest_y=200,
        waist_y=222, waist_hw=35, hip_y=242, hip_hw=36, crotch_y=252,
        arm_w_top=10.5, arm_w_end=8.0, arm_dx_end=19, arm_len=44, arm_bend_x=7.5,
        leg_dx=15.0, leg_top_y=244, leg_w_top=11.0, leg_w_end=8.5, ankle_y=300,
        foot_rx=14.8, foot_ry=8.0, default_headwear="beanie_knit",
        outfit_color="#AD584D", portrait_cy=118, portrait_size=192,
    ),
    # 11. Emperor Penguin — sleek midnight-slate back & flippers, golden-apricot neck glow, bright orange webbed feet!
    SpeciesSpec(
        species_id="emperor_penguin", display_name="Emperor Penguin", species_class="penguin",
        fur_primary="#34425E", fur_secondary="#F7F1E6", inner_ear="#E8B052",
        eye_color="#2B2434", accent_primary="#DF9646", accent_secondary="#EECA72",
        bg_hex="#D9E2E8", nose_color="#34425E", paw_color="#34425E",
        head_top_y=64, head_rx_top=38, head_y_upper=94, head_rx_cheek=43, head_y_cheek=124,
        head_rx_jaw=37, head_y_jaw=146, chin_y=156, cheek_tuft=0.0, crown_flat=0.58,
        eye_dx=18.5, eye_y=110, eye_scale=0.98, eye_style="avian_sharp",
        brow_y=94, nose_y=124, muzzle_rx=11, muzzle_ry=8, mouth_y=136,
        ear_style="none", ear_base_x=34, ear_base_y=102, ear_w=8, ear_h=8, ear_tilt_deg=0,
        neck_y=156, neck_hw=26, shoulder_y=170, shoulder_hw=35, chest_y=202,
        waist_y=226, waist_hw=38, hip_y=248, hip_hw=39, crotch_y=260,
        arm_w_top=10.5, arm_w_end=6.0, arm_dx_end=15, arm_len=60, arm_bend_x=8.5,
        leg_dx=15.0, leg_top_y=254, leg_w_top=11.0, leg_w_end=8.5, ankle_y=302,
        foot_rx=17.5, foot_ry=7.5, is_bird=True, default_scarf="scarf_knit",
        default_headwear="beanie_knit", default_bottoms=None, default_shoes=None,
        outfit_color="#47536A", portrait_cy=116, portrait_size=186,
    ),
    # 12. Tanuki — cozy Japanese raccoon-dog, dark bandit mask, plump cream cheeks, round ears, striped tail
    SpeciesSpec(
        species_id="tanuki", display_name="Tanuki", species_class="procyonid",
        fur_primary="#87684E", fur_secondary="#F2E7D5", inner_ear="#D3AD8F",
        eye_color="#3E2735", accent_primary="#4F7558", accent_secondary="#E3C26E",
        bg_hex="#E5E1D4", nose_color="#3E2735", paw_color="#4F3834",
        head_top_y=69, head_rx_top=41, head_y_upper=96, head_rx_cheek=50, head_y_cheek=126,
        head_rx_jaw=40, head_y_jaw=148, chin_y=158, cheek_tuft=7.0, crown_flat=0.58,
        eye_dx=20.0, eye_y=115, eye_scale=1.0, eye_style="dewy_round",
        brow_y=97, nose_y=129, muzzle_rx=19, muzzle_ry=12, mouth_y=140,
        ear_style="panda_round", ear_base_x=31, ear_base_y=79, ear_w=18, ear_h=20, ear_tilt_deg=26,
        neck_y=158, neck_hw=24, shoulder_y=172, shoulder_hw=36, chest_y=200,
        waist_y=222, waist_hw=38, hip_y=240, hip_hw=39, crotch_y=250,
        arm_w_top=11.5, arm_w_end=8.8, arm_dx_end=20, arm_len=48, arm_bend_x=8.5,
        leg_dx=16.5, leg_top_y=242, leg_w_top=13.0, leg_w_end=9.8, ankle_y=299,
        foot_rx=15.5, foot_ry=8.5, default_scarf="scarf_knit", default_prop="coffee_cup",
        outfit_color="#4F7558", portrait_cy=116, portrait_size=190,
    ),
    # 13. Snow Leopard — silver-cream coat, delicate charcoal rosettes, wide fluffy cheeks, thick long tail
    SpeciesSpec(
        species_id="snow_leopard", display_name="Snow Leopard", species_class="felid",
        fur_primary="#DBD9D4", fur_secondary="#F7F3EC", inner_ear="#E5C1C2",
        eye_color="#5C8694", accent_primary="#47536A", accent_secondary="#D9C3B0",
        bg_hex="#E2E4E9", nose_color="#A87880", paw_color="#EAE7E2",
        head_top_y=69, head_rx_top=41, head_y_upper=96, head_rx_cheek=48, head_y_cheek=126,
        head_rx_jaw=38, head_y_jaw=148, chin_y=157, cheek_tuft=6.0, crown_flat=0.60,
        eye_dx=20.0, eye_y=115, eye_scale=1.04, eye_style="cat_bright",
        brow_y=97, nose_y=128, muzzle_rx=17, muzzle_ry=12, mouth_y=139,
        ear_style="bear_round", ear_base_x=31, ear_base_y=79, ear_w=17, ear_h=19, ear_tilt_deg=26,
        neck_y=157, neck_hw=20, shoulder_y=172, shoulder_hw=33, chest_y=198,
        waist_y=218, waist_hw=30, hip_y=236, hip_hw=33, crotch_y=246,
        arm_w_top=11.0, arm_w_end=8.8, arm_dx_end=20, arm_len=52, arm_bend_x=8.5,
        leg_dx=15.0, leg_top_y=238, leg_w_top=12.0, leg_w_end=9.5, ankle_y=299,
        foot_rx=16.0, foot_ry=8.5, has_whiskers=True, default_outer="trench_editorial",
        default_scarf="scarf_knit", outfit_color="#47536A", portrait_cy=115, portrait_size=192,
    ),
    # 14. Koala — huge fuzzy tufted round ears, big oval charcoal nose, silver-sage plush coat
    SpeciesSpec(
        species_id="koala", display_name="Koala", species_class="marsupial",
        fur_primary="#829092", fur_secondary="#F3EEE5", inner_ear="#E9D7CE",
        eye_color="#3E2735", accent_primary="#4E7A65", accent_secondary="#E0BF6E",
        bg_hex="#DDE6E0", nose_color="#3C3742", paw_color="#6E7C7E",
        head_top_y=68, head_rx_top=41, head_y_upper=96, head_rx_cheek=47, head_y_cheek=126,
        head_rx_jaw=40, head_y_jaw=148, chin_y=158, cheek_tuft=3.5, crown_flat=0.58,
        eye_dx=21.0, eye_y=114, eye_scale=0.92, eye_style="dewy_round",
        brow_y=97, nose_y=124, muzzle_rx=15, muzzle_ry=17, mouth_y=143,
        ear_style="koala_fuzzy", ear_base_x=38, ear_base_y=86, ear_w=27, ear_h=28, ear_tilt_deg=24,
        neck_y=158, neck_hw=25, shoulder_y=172, shoulder_hw=35, chest_y=200,
        waist_y=222, waist_hw=36, hip_y=242, hip_hw=37, crotch_y=252,
        arm_w_top=12.0, arm_w_end=9.2, arm_dx_end=20, arm_len=48, arm_bend_x=8.0,
        leg_dx=16.0, leg_top_y=244, leg_w_top=12.8, leg_w_end=10.0, ankle_y=300,
        foot_rx=15.5, foot_ry=8.5, default_scarf="scarf_knit",
        outfit_color="#4E7A65", portrait_cy=116, portrait_size=204,
    ),
    # 15. Corgi — extra-wide upright satellite ears, golden apricot & cream, short stout loaf legs!
    SpeciesSpec(
        species_id="corgi", display_name="Corgi", species_class="canid",
        fur_primary="#D9974A", fur_secondary="#F8F0E4", inner_ear="#ECBDA8",
        eye_color="#3E2735", accent_primary="#873852", accent_secondary="#4D7A6C",
        bg_hex="#EDE4D5", nose_color="#3E2735", paw_color="#F8F0E4",
        head_top_y=76, head_rx_top=41, head_y_upper=104, head_rx_cheek=49, head_y_cheek=132,
        head_rx_jaw=39, head_y_jaw=154, chin_y=163, cheek_tuft=5.5, crown_flat=0.60,
        eye_dx=20.0, eye_y=122, eye_scale=1.0, eye_style="almond_warm",
        brow_y=104, nose_y=135, muzzle_rx=19, muzzle_ry=13, mouth_y=146,
        ear_style="corgi_wide", ear_base_x=31, ear_base_y=92, ear_w=26, ear_h=38, ear_tilt_deg=30,
        neck_y=163, neck_hw=24, shoulder_y=177, shoulder_hw=35, chest_y=206,
        waist_y=232, waist_hw=36, hip_y=252, hip_hw=39, crotch_y=266,
        arm_w_top=11.0, arm_w_end=8.5, arm_dx_end=19, arm_len=44, arm_bend_x=8.0,
        leg_dx=16.5, leg_top_y=260, leg_w_top=12.5, leg_w_end=9.2, ankle_y=302,
        foot_rx=16.5, foot_ry=7.8, default_headwear="beret_guava",
        outfit_color="#C48238", portrait_cy=120, portrait_size=204,
    ),
    # 16. Raven — glossy deep indigo-plum plumage, feathered crown tuft, sleek pointed beak, slender avian legs
    SpeciesSpec(
        species_id="raven", display_name="Raven", species_class="corvid",
        fur_primary="#3E4160", fur_secondary="#5D5E82", inner_ear="#7B7B9E",
        eye_color="#2A2134", accent_primary="#873852", accent_secondary="#D5AF63",
        bg_hex="#E1E0E8", nose_color="#32314A", paw_color="#4D4E6E",
        head_top_y=64, head_rx_top=37, head_y_upper=94, head_rx_cheek=41, head_y_cheek=122,
        head_rx_jaw=34, head_y_jaw=144, chin_y=154, cheek_tuft=2.0, crown_flat=0.52,
        eye_dx=17.5, eye_y=108, eye_scale=0.98, eye_style="avian_sharp",
        brow_y=92, nose_y=121, muzzle_rx=12, muzzle_ry=9, mouth_y=134,
        ear_style="raven_crest", ear_base_x=10, ear_base_y=64, ear_w=16, ear_h=16, ear_tilt_deg=0,
        neck_y=154, neck_hw=18, shoulder_y=170, shoulder_hw=30, chest_y=198,
        waist_y=220, waist_hw=28, hip_y=238, hip_hw=28, crotch_y=252,
        arm_w_top=10.5, arm_w_end=6.0, arm_dx_end=15, arm_len=60, arm_bend_x=9.5,
        leg_dx=12.5, leg_top_y=248, leg_w_top=6.5, leg_w_end=4.5, ankle_y=302,
        foot_rx=14.5, foot_ry=6.5, is_bird=True, default_glasses="glasses_round",
        default_outer="trench_editorial", default_scarf="scarf_knit",
        outfit_color="#5D4759", portrait_cy=114, portrait_size=186,
    ),
    # 17. Fennec Fox — iconic oversized scalloped desert ears, delicate sandy-cream face, lithe slim body
    SpeciesSpec(
        species_id="fennec_fox", display_name="Fennec Fox", species_class="canid",
        fur_primary="#E6C69C", fur_secondary="#F9F2E8", inner_ear="#EBBAA4",
        eye_color="#47302E", accent_primary="#BD6550", accent_secondary="#4D7E7A",
        bg_hex="#EEE5D6", nose_color="#3E2735", paw_color="#D9B68A",
        head_top_y=76, head_rx_top=36, head_y_upper=102, head_rx_cheek=44, head_y_cheek=128,
        head_rx_jaw=31, head_y_jaw=148, chin_y=157, cheek_tuft=5.0, crown_flat=0.52,
        eye_dx=18.5, eye_y=120, eye_scale=1.10, eye_style="dewy_round",
        brow_y=102, nose_y=133, muzzle_rx=15, muzzle_ry=10, mouth_y=142,
        ear_style="fennec_giant", ear_base_x=24, ear_base_y=92, ear_w=34, ear_h=60, ear_tilt_deg=26,
        neck_y=157, neck_hw=16, shoulder_y=172, shoulder_hw=28, chest_y=198,
        waist_y=218, waist_hw=25, hip_y=236, hip_hw=29, crotch_y=246,
        arm_w_top=8.8, arm_w_end=7.0, arm_dx_end=20, arm_len=50, arm_bend_x=8.5,
        leg_dx=13.5, leg_top_y=238, leg_w_top=9.8, leg_w_end=7.5, ankle_y=300,
        foot_rx=14.5, foot_ry=7.5, default_scarf="scarf_knit",
        outfit_color="#BD6550", portrait_cy=108, portrait_size=224,
    ),
    # 18. Tree Frog — smooth moss-leaf silhouette, adorable perched golden-rimmed eyes on top, rosy cheeks, webbed coral toes
    SpeciesSpec(
        species_id="tree_frog", display_name="Tree Frog", species_class="amphibian",
        fur_primary="#5C8D64", fur_secondary="#F0E8CA", inner_ear="#E09474",
        eye_color="#3E2735", accent_primary="#D47552", accent_secondary="#E3C168",
        bg_hex="#DDE7DC", nose_color="#487050", paw_color="#D47552",
        head_top_y=84, head_rx_top=44, head_y_upper=106, head_rx_cheek=50, head_y_cheek=132,
        head_rx_jaw=44, head_y_jaw=152, chin_y=160, cheek_tuft=0.0, crown_flat=0.68,
        eye_dx=28.0, eye_y=92, eye_scale=1.12, eye_style="frog_perched",
        brow_y=76, nose_y=124, muzzle_rx=18, muzzle_ry=10, mouth_y=137,
        ear_style="none", ear_base_x=36, ear_base_y=98, ear_w=10, ear_h=10, ear_tilt_deg=0,
        neck_y=160, neck_hw=24, shoulder_y=174, shoulder_hw=31, chest_y=200,
        waist_y=222, waist_hw=33, hip_y=242, hip_hw=36, crotch_y=254,
        arm_w_top=8.8, arm_w_end=7.0, arm_dx_end=19, arm_len=46, arm_bend_x=8.5,
        leg_dx=16.5, leg_top_y=246, leg_w_top=10.5, leg_w_end=7.8, ankle_y=302,
        foot_rx=17.0, foot_ry=7.0, default_glasses="glasses_round",
        default_scarf="scarf_knit", default_bottoms=None, default_shoes=None,
        outfit_color="#D47552", portrait_cy=120, portrait_size=186,
    ),
]

SPECIES_BY_ID: dict[str, SpeciesSpec] = {s.species_id: s for s in SPECIES_LIST}
