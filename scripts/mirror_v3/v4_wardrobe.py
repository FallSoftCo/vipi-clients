"""Mirror v4.0 biome-adaptive (rural | suburban | urban | universal) & cultural wardrobe + props."""

from __future__ import annotations

from .geometry import cubic, ellipse_d, line, move, quad, rounded_rect_d, tilted_ellipse_d
from .pose_frames import draw_shoe_front
from .schema import CREAM_HI, INK_LIGHT, PartDef, Prim, lin_grad


def _rect_garment(hi: str, mid: str, lo: str, hem_y: float = 248.0, hw: float = 35.0) -> list[Prim]:
    cx = 128.0
    return [
        Prim(
            d=f"{move(cx - 21, 156)} {cubic(cx - hw - 4, 170, cx - hw - 2, 214, cx - hw, hem_y)} {quad(cx, hem_y + 8, cx + hw, hem_y)} {cubic(cx + hw + 2, 214, cx + hw + 4, 170, cx + 21, 156)} Z",
            grad=lin_grad(cx - hw, 156, cx + hw, hem_y, hi, mid, lo),
        ),
        Prim(d=f"{move(cx - 18, 156)} {quad(cx, 170, cx + 18, 156)} Z", fill="#3E2735", opacity=0.20),
    ]


def build_v4_biome_wardrobe() -> list[PartDef]:
    """28 biome-tagged rural, suburban, urban & cultural garments, headwear, glasses, shoes, and props."""
    parts: list[PartDef] = []
    cx = 128.0

    # --- RURAL ---
    parts.append(PartDef("fisherman_cable_knit", "Fisherman Cable Knit", "outfit_base", "torso", (128, 200), _rect_garment("#F7EFE2", "#EAE0CE", "#D4C6AF") + [
        Prim(d=f"{move(cx - 18, 168)} {line(cx - 18, 240)} {move(cx - 6, 168)} {line(cx - 6, 240)} {move(cx + 6, 168)} {line(cx + 6, 240)} {move(cx + 18, 168)} {line(cx + 18, 240)}", stroke="#C4B39A", sw=3.0, opacity=0.62),
    ], base_z=50, biome="rural"))
    parts.append(PartDef("waxed_rain_slicker", "Waxed Rain Slicker", "outfit_outer", "torso", (128, 205), _rect_garment("#DFAF4D", "#C89336", "#9E6E24", hem_y=264, hw=37) + [
        Prim(d=rounded_rect_d(cx - 3, 166, 6, 98, 2), fill="#7A541C"),
        Prim(d=rounded_rect_d(cx - 28, 214, 18, 12, 3), fill="#9E6E24"),
        Prim(d=rounded_rect_d(cx + 10, 214, 18, 12, 3), fill="#9E6E24"),
    ], base_z=54, biome="rural"))
    parts.append(PartDef("denim_overalls", "Denim Overalls", "outfit_base", "torso", (128, 210), _rect_garment("#5B7898", "#465E7D", "#334761", hem_y=252, hw=34) + [
        Prim(d=rounded_rect_d(cx - 18, 174, 36, 48, 6), fill="#526C8C"),
        Prim(d=ellipse_d(cx - 12, 180, 3.0, 3.0), fill="#DFAE62"),
        Prim(d=ellipse_d(cx + 12, 180, 3.0, 3.0), fill="#DFAE62"),
    ], base_z=50, biome="rural"))
    parts.append(PartDef("plaid_flannel", "Plaid Flannel", "outfit_base", "torso", (128, 200), _rect_garment("#C96254", "#9E4642", "#753132") + [
        Prim(d=rounded_rect_d(cx - 33, 182, 66, 6, 2), fill="#3E2735", opacity=0.35),
        Prim(d=rounded_rect_d(cx - 33, 210, 66, 6, 2), fill="#DFAE62", opacity=0.45),
        Prim(d=rounded_rect_d(cx - 18, 162, 6, 84, 2), fill="#3E2735", opacity=0.30),
        Prim(d=rounded_rect_d(cx + 12, 162, 6, 84, 2), fill="#3E2735", opacity=0.30),
    ], base_z=50, biome="rural"))
    parts.append(PartDef("straw_sunhat", "Straw Sunhat", "headwear", "headwear", (128, 72), [
        Prim(d=ellipse_d(cx, 72, 62, 12), grad=lin_grad(66, 64, 190, 80, "#F2DC9F", "#D9BA73")),
        Prim(d=f"{move(cx - 34, 72)} {cubic(cx - 32, 34, cx + 32, 34, cx + 34, 72)} Z", grad=lin_grad(94, 34, 162, 72, "#F6E2AE", "#D4B166")),
        Prim(d=rounded_rect_d(cx - 35, 62, 70, 8, 4), fill="#4D7A6C"),
    ], base_z=150, biome="rural"))
    parts.append(PartDef("rubber_wellies", "Rubber Wellies", "shoes", "hips", (128, 306), [
        Prim(d=rounded_rect_d(101, 286, 24, 26, 7), fill="#4D7A6C"),
        Prim(d=rounded_rect_d(131, 286, 24, 26, 7), fill="#4D7A6C"),
        *draw_shoe_front(113, 318, 13.5, 11.5, "#3E6659", sole_col="#DFAE62"),
        *draw_shoe_front(143, 318, 13.5, 11.5, "#3E6659", sole_col="#DFAE62"),
    ], base_z=39, biome="rural"))
    parts.append(PartDef("hiking_boots", "Hiking Boots", "shoes", "hips", (128, 306), [
        *draw_shoe_front(113, 318, 14.5, 15.0, "#7C4E38", sole_col="#3E2735", foxing_col="#DFAE62"),
        *draw_shoe_front(143, 318, 14.5, 15.0, "#7C4E38", sole_col="#3E2735", foxing_col="#DFAE62"),
    ], base_z=39, biome="rural"))

    # --- SUBURBAN ---
    parts.append(PartDef("cozy_cardigan", "Cozy Cardigan", "outfit_base", "torso", (128, 200), _rect_garment("#EAE0CF", "#D9CCB8", "#BFAEA0") + [
        Prim(d=f"{move(cx - 12, 156)} {line(cx, 198)} {line(cx + 12, 156)} Z", fill="#F9F4EA"),
        *[Prim(d=ellipse_d(cx, py, 2.8, 2.8), fill="#6E5348") for py in (204, 218, 232)],
    ], base_z=50, biome="suburban"))
    parts.append(PartDef("quilted_vest", "Quilted Vest", "outfit_outer", "torso", (128, 200), _rect_garment("#D67A5E", "#C26046", "#9E4634", hem_y=242, hw=35) + [
        Prim(d=f"{move(cx - 28, 178)} {line(cx + 28, 224)} {move(cx - 28, 224)} {line(cx + 28, 178)}", stroke="#8C392A", sw=1.6, opacity=0.35),
    ], base_z=54, biome="suburban"))
    parts.append(PartDef("linen_tunic", "Linen Tunic", "outfit_base", "torso", (128, 205), _rect_garment("#F2EBDE", "#E2D7C5", "#C8B8A2", hem_y=258, hw=36) + [
        Prim(d=rounded_rect_d(cx - 24, 216, 48, 5, 2.5), fill="#BFA88E"),
    ], base_z=50, biome="suburban"))
    parts.append(PartDef("breton_tee", "Breton Striped Tee", "outfit_base", "torso", (128, 200), _rect_garment("#F7F1E6", "#EAE2D3", "#CFC5B4", hem_y=244, hw=33) + [
        *[Prim(d=rounded_rect_d(cx - 31, sy, 62, 6, 2), fill="#47536A") for sy in (172, 190, 208, 226)],
    ], base_z=50, biome="suburban"))

    # --- URBAN ---
    parts.append(PartDef("tailored_overcoat", "Tailored Overcoat", "outfit_outer", "torso", (128, 215), _rect_garment("#5A627A", "#47536A", "#333D52", hem_y=276, hw=38) + [
        Prim(d=f"{move(cx - 12, 158)} {line(cx - 4, 206)} {line(cx + 4, 206)} {line(cx + 12, 158)} Z", fill="#F2E7D5"),
        Prim(d=ellipse_d(cx - 6, 222, 3.0, 3.0), fill="#2B3242"),
        Prim(d=ellipse_d(cx - 6, 240, 3.0, 3.0), fill="#2B3242"),
    ], base_z=54, biome="urban"))
    parts.append(PartDef("cropped_bomber", "Cropped Bomber", "outfit_outer", "torso", (128, 196), _rect_garment("#5B4B4E", "#46383C", "#32262A", hem_y=234, hw=37) + [
        Prim(d=rounded_rect_d(cx - 35, 226, 70, 9, 4), fill="#2B1F24"),
        Prim(d=rounded_rect_d(cx - 2, 160, 4, 72, 1.5), fill="#DFAE62"),
    ], base_z=54, biome="urban"))
    parts.append(PartDef("turtleneck_blazer", "Turtleneck & Blazer", "outfit_outer", "torso", (128, 205), _rect_garment("#584C66", "#463A54", "#332940", hem_y=252, hw=36) + [
        Prim(d=rounded_rect_d(cx - 12, 154, 24, 58, 4), fill="#F2E7D5"),
    ], base_z=54, biome="urban"))
    parts.append(PartDef("wide_trousers", "Wide Trousers", "bottoms", "hips", (128, 274), [
        Prim(d=rounded_rect_d(100, 240, 27, 68, 7), fill="#3E3C4C"),
        Prim(d=rounded_rect_d(129, 240, 27, 68, 7), fill="#3E3C4C"),
    ], base_z=38, biome="urban"))
    parts.append(PartDef("chunky_sneakers", "Chunky Sneakers", "shoes", "hips", (128, 308), [
        *draw_shoe_front(113, 318, 15.5, 14.5, "#EAE2D3", sole_col="#3E2735", foxing_col="#C9674E"),
        *draw_shoe_front(143, 318, 15.5, 14.5, "#EAE2D3", sole_col="#3E2735", foxing_col="#C9674E"),
    ], base_z=39, biome="urban"))
    parts.append(PartDef("bucket_hat", "Bucket Hat", "headwear", "headwear", (128, 70), [
        Prim(d=f"{move(cx - 42, 74)} {cubic(cx - 38, 44, cx + 38, 44, cx + 42, 74)} Z", grad=lin_grad(86, 44, 170, 74, "#5E8B7C", "#4D7A6C")),
        Prim(d=f"{move(cx - 52, 82)} {quad(cx, 72, cx + 52, 82)} {quad(cx, 88, cx - 52, 82)} Z", fill="#3F665A"),
    ], base_z=150, biome="urban"))
    parts.append(PartDef("crossbody_messenger", "Crossbody Messenger", "outfit_outer", "torso", (128, 210), [
        Prim(d=f"{move(cx - 28, 162)} {line(cx + 28, 232)}", stroke="#6E4634", sw=5.5),
        Prim(d=rounded_rect_d(cx + 12, 224, 30, 24, 6), fill="#8C5942"),
    ], base_z=56, biome="urban"))

    # --- CULTURAL & PROPS ---
    parts.append(PartDef("kimono_haori", "Kimono Haori", "outfit_outer", "torso", (128, 210), _rect_garment("#58627E", "#424B66", "#2E354C", hem_y=266, hw=40) + [
        Prim(d=f"{move(cx - 12, 156)} {line(cx + 12, 266)}", stroke="#DFAE62", sw=5.0),
        Prim(d=f"{move(cx - 8, 200)} {line(cx + 8, 200)}", stroke="#C9674E", sw=3.5),
    ], base_z=54, biome="universal"))
    parts.append(PartDef("serape_poncho", "Serape Poncho", "outfit_outer", "torso", (128, 208), [
        Prim(d=f"{move(cx - 18, 158)} {line(cx - 48, 242)} {quad(cx, 262, cx + 48, 242)} {line(cx + 18, 158)} Z", grad=lin_grad(80, 158, 176, 260, "#D46E52", "#B9503A", "#8C3828")),
        Prim(d=rounded_rect_d(cx - 40, 216, 80, 8, 3), fill="#DFAE62"),
        Prim(d=rounded_rect_d(cx - 44, 228, 88, 7, 3), fill="#4D7A6C"),
        Prim(d=rounded_rect_d(cx - 38, 239, 76, 5, 2), fill="#F2E7D5"),
    ], base_z=54, biome="universal"))
    # Hijab with true EVENODD face cutout!
    parts.append(PartDef("hijab", "Hijab Wrap", "headwear", "head", (128, 118), [
        Prim(
            d=(
                f"{move(cx - 50, 114)} {cubic(cx - 50, 56, cx + 50, 56, cx + 50, 114)} "
                f"{cubic(cx + 50, 158, cx + 38, 176, cx, 178)} {cubic(cx - 38, 176, cx - 50, 158, cx - 50, 114)} Z "
                f"{move(cx - 36, 118)} {cubic(cx - 36, 82, cx + 36, 82, cx + 36, 118)} "
                f"{cubic(cx + 36, 152, cx - 36, 152, cx - 36, 118)} Z"
            ),
            fill_rule="evenodd",
            grad=lin_grad(78, 58, 178, 178, "#6E8582", "#4D6D6A", "#385250"),
        ),
    ], base_z=148, biome="universal"))
    parts.append(PartDef("dastar_turban", "Dastar Turban", "headwear", "headwear", (128, 72), [
        Prim(d=f"{move(cx - 44, 86)} {cubic(cx - 46, 40, cx + 46, 40, cx + 44, 86)} Z", grad=lin_grad(84, 42, 172, 86, "#E3A85A", "#C98536", "#9E6424")),
        Prim(d=f"{move(cx - 42, 74)} {quad(cx, 54, cx + 42, 74)}", stroke="#F2D08C", sw=4.0, opacity=0.72),
    ], base_z=150, biome="universal"))
    parts.append(PartDef("cat_eye_glasses", "Cat-Eye Glasses", "glasses", "glasses", (128, 114), [
        Prim(d=f"{move(92, 110)} {quad(108, 102, 122, 114)} {quad(108, 128, 94, 118)} Z", stroke="#873852", sw=2.4),
        Prim(d=f"{move(164, 110)} {quad(148, 102, 134, 114)} {quad(148, 128, 162, 118)} Z", stroke="#873852", sw=2.4),
        Prim(d=f"{move(122, 114)} {quad(128, 110, 134, 114)}", stroke="#873852", sw=2.2),
    ], base_z=130, biome="urban"))
    parts.append(PartDef("acoustic_guitar", "Acoustic Guitar", "prop_hand", "torso", (156, 224), [
        Prim(d=f"{move(146, 174)} {line(180, 214)}", stroke="#57392E", sw=5.5),
        Prim(d=tilted_ellipse_d(172, 222, 16, 22, -26), grad=lin_grad(158, 202, 188, 242, "#DF9B56", "#B36A34")),
        Prim(d=ellipse_d(170, 220, 5.2, 5.2), fill="#3E2735"),
    ], base_z=160, biome="universal"))
    parts.append(PartDef("film_camera", "Film Camera", "prop_hand", "torso", (166, 214), [
        Prim(d=rounded_rect_d(152, 204, 30, 20, 4), fill="#3E3C4C"),
        Prim(d=rounded_rect_d(158, 199, 10, 5, 2), fill="#D9D2C5"),
        Prim(d=ellipse_d(167, 214, 7.5, 7.5), fill="#7A8699"),
        Prim(d=ellipse_d(167, 214, 4.2, 4.2), fill="#2B2F3B"),
    ], base_z=160, biome="urban"))
    parts.append(PartDef("boba_tea", "Boba Milk Tea", "prop_hand", "prop_right", (174, 216), [
        Prim(d=f"{move(174, 194)} {line(174, 206)}", stroke="#4D7A6C", sw=3.2),
        Prim(d=f"{move(164, 206)} {line(184, 206)} {line(181, 232)} {line(167, 232)} Z", fill="#F2DEC2"),
        *[Prim(d=ellipse_d(170 + i * 4, 228, 2.2, 2.2), fill="#3E2735") for i in range(3)],
    ], base_z=160, biome="urban"))
    parts.append(PartDef("umbrella", "Paper Umbrella", "prop_hand", "prop_right", (174, 180), [
        Prim(d=f"{move(174, 134)} {line(174, 218)}", stroke="#57392E", sw=3.0),
        Prim(d=f"{move(132, 136)} {cubic(144, 96, 204, 96, 216, 136)} Z", grad=lin_grad(132, 98, 216, 136, "#D9785E", "#B84E3E")),
    ], base_z=160, biome="rural"))
    parts.append(PartDef("canvas_tote", "Canvas Tote", "prop_hand", "prop_right", (178, 236), [
        Prim(d=f"{move(168, 220)} {cubic(168, 200, 188, 200, 188, 220)}", stroke="#8C7B68", sw=3.0),
        Prim(d=rounded_rect_d(162, 220, 32, 30, 4), fill="#EFE6D6"),
        Prim(d=ellipse_d(178, 235, 6.0, 6.0), fill="#C9674E", opacity=0.75),
    ], base_z=160, biome="suburban"))
    return parts
