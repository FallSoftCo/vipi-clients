"""Dedicated 2260x1674 4-species cross-angle proof sheet for gold-standard Mirror wardrobe pieces."""

from __future__ import annotations

import gzip
import json
from pathlib import Path
import sys

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts"))

from mirror_v3.render_proof import load_font, render_character  # noqa: E402

OUT_DIR = Path("/home/ai/.gemini/antigravity-cli/brain/28031b9e-85e0-4e30-88df-d2c4d9891035")

ANGLES = [
    ("front", "FRONT"),
    ("three_quarter_right", "3/4 RIGHT"),
    ("profile_right", "PROFILE"),
    ("back", "BACK"),
]

STRESS_SPECIES = [
    ("red_fox", "Red Fox · Tall Ears & Bushy Tail"),
    ("capybara", "Capybara · Barrel Torso & Side Ears"),
    ("triceratops", "Triceratops · Armored Frill & Horns"),
    ("barn_owl", "Barn Owl · Avian Pear & Smooth Dome"),
]


def _card(draw: ImageDraw.ImageDraw, x: int, y: int, w: int, h: int, label: str, font) -> None:
    draw.rounded_rectangle([x, y, x + w, y + h], radius=14, fill="#FAF4EA", outline="#E2D5C5", width=2)
    draw.text((x + 14, y + h - 24), label, fill="#6F565E", font=font)


def render_wardrobe_proof(
    *,
    title: str,
    subtitle: str,
    out_filename: str,
    slot_overrides: dict[str, str | None],
    species_list: list[tuple[str, str]] | None = None,
    zoom_crop: tuple[str, str, tuple[int, int, int, int]] | None = None,
) -> Path:
    pack_gz = ROOT / "data" / "mirror" / "core-pack-v3.json.gz"
    catalog = json.loads(gzip.decompress(pack_gz.read_bytes()).decode("utf-8"))
    species = species_list or STRESS_SPECIES

    # Exact 2260x1674 editorial 4-species x 4-angle sheet
    pad, gap, cw, ch = 36, 20, 532, 352
    canvas_w = pad * 2 + 4 * cw + 3 * gap  # 2260
    top_h, row_label_h, row_gap, bot_pad = 84, 24, 18, 32
    canvas_h = top_h + 4 * (row_label_h + ch) + 3 * row_gap + bot_pad  # 1674
    assert (canvas_w, canvas_h) == (2260, 1674), f"Unexpected size {(canvas_w, canvas_h)}"

    img = Image.new("RGBA", (canvas_w, canvas_h), "#F4ECE0")
    draw = ImageDraw.Draw(img)
    f_title = load_font(30, bold=True)
    f_sub = load_font(15, bold=False)
    f_row = load_font(16, bold=True)
    f_lbl = load_font(13, bold=True)

    draw.text((pad, 20), title, fill="#33202E", font=f_title)
    draw.text((pad, 56), subtitle, fill="#6D545C", font=f_sub)

    y = top_h
    for sid, sname in species:
        draw.text((pad, y), sname.upper(), fill="#3E2735", font=f_row)
        yc = y + row_label_h
        for i, (ang, albl) in enumerate(ANGLES):
            x = pad + i * (cw + gap)
            _card(draw, x, yc, cw, ch, f"{sid} · {albl}", f_lbl)
            char = render_character(
                catalog,
                sid,
                width=244,
                height=324,
                clip_id="idle_breathe",
                time_ms=0,
                framing="full_body",
                include_bg=False,
                slot_overrides=slot_overrides,
                view_angle=ang,
            )
            img.alpha_composite(char, (x + (cw - 244) // 2, yc + 6))
        y = yc + ch + row_gap

    out_path = OUT_DIR / out_filename
    img.save(out_path)
    print(f"Wrote {out_path} ({canvas_w}x{canvas_h})")

    if zoom_crop:
        z_sid, z_name, box = zoom_crop
        z_dir = Path("/tmp/vipi-wardrobe-zoom")
        z_dir.mkdir(parents=True, exist_ok=True)
        strips = []
        for ang, albl in ANGLES:
            hi = render_character(
                catalog,
                z_sid,
                width=512,
                height=680,
                clip_id="idle_breathe",
                time_ms=0,
                framing="full_body",
                include_bg=False,
                slot_overrides=slot_overrides,
                view_angle=ang,
            )
            crop = hi.crop(box)
            bg = Image.new("RGBA", crop.size, "#FAF4EA")
            bg.alpha_composite(crop)
            d = ImageDraw.Draw(bg)
            d.text((10, crop.height - 22), f"{z_sid} {albl}", fill="#3E2735", font=load_font(14, bold=True))
            strips.append(bg)
        zw = sum(im.width for im in strips) + 3 * 12 + 24
        zh = strips[0].height + 24
        zm = Image.new("RGBA", (zw, zh), "#F4ECE0")
        ox = 12
        for im in strips:
            zm.alpha_composite(im, (ox, 12))
            ox += im.width + 12
        zp = z_dir / z_name
        zm.save(zp)
        print(f"Wrote zoom {zp} ({zw}x{zh})")
    return out_path


if __name__ == "__main__":
    mode = sys.argv[1] if len(sys.argv) > 1 else "blazer"
    if mode == "blazer":
        render_wardrobe_proof(
            title="Wardrobe #01 · Turtleneck & Blazer — Multi-Angle Tailoring Sheet",
            subtitle="Structured plum wool blazer, ribbed cream turtleneck, notched lapels, terracotta pocket square, cream cuff peek, brass buttons & species paws (0 strokes)",
            out_filename="mirror_wardrobe_01_blazer_proof.png",
            slot_overrides={
                "outfit_outer": "turtleneck_blazer",
                "headwear": "beret_guava",
                "scarf": None,
                "glasses": "glasses_round",
                "shoes": "hiking_boots",
                "prop_hand": "coffee_cup",
            },
            zoom_crop=("red_fox", "blazer_red_fox_zoom.png", (110, 265, 405, 575)),
        )
    elif mode == "kimono":
        render_wardrobe_proof(
            title="Wardrobe #02 · Kimono Haori — Multi-Angle Draped Sode Sheet",
            subtitle="Aizome indigo haori, wide draped sode sleeves, ivory eri collar (left-over-right), haori-himo tie cord, seigaiha hem waves & kamon crests (0 strokes)",
            out_filename="mirror_wardrobe_02_kimono_proof.png",
            slot_overrides={
                "outfit_outer": "kimono_haori",
                "headwear": None,
                "scarf": None,
                "glasses": None,
                "shoes": "hiking_boots",
                "prop_hand": None,
            },
            species_list=[
                ("red_fox", "Red Fox · Tall Ears & Bushy Tail"),
                ("capybara", "Capybara · Barrel Torso & Side Ears"),
                ("triceratops", "Triceratops · Armored Frill & Horns"),
                ("octopus", "Octopus · Domed Mantle & Tentacles"),
            ],
            zoom_crop=("red_fox", "kimono_red_fox_zoom.png", (85, 255, 425, 585)),
        )
    elif mode == "beanie":
        render_wardrobe_proof(
            title="Wardrobe #03 · Knit Ribbed Beanie — 3D Ear/Horn Occlusion Sheet",
            subtitle="Chunky ribbed cuff, paneled knit dome, tufted pom-pom & exact 3D z-order parity with beret_guava across all 36 species (0 ear slicing, 0 strokes)",
            out_filename="mirror_wardrobe_03_beanie_proof.png",
            slot_overrides={
                "outfit_outer": "trench_editorial",
                "headwear": "beanie_knit",
                "scarf": "scarf_knit",
                "glasses": "glasses_round",
                "shoes": "hiking_boots",
                "prop_hand": None,
            },
            zoom_crop=("red_fox", "beanie_red_fox_zoom.png", (100, 35, 412, 290)),
        )
    elif mode == "cateye":
        render_wardrobe_proof(
            title="Wardrobe #04 · Cat-Eye Glasses — Crimson Tortoiseshell Turnaround Sheet",
            subtitle="Upswept crimson-tortoiseshell acetate frames, keyhole bridge behind snout (z=104), warm tapered temple bars & foreshortened 3/4 far wing (0 strokes)",
            out_filename="mirror_wardrobe_04_cateye_proof.png",
            slot_overrides={
                "outfit_outer": "trench_editorial",
                "headwear": "beret_guava",
                "scarf": None,
                "glasses": "cat_eye_glasses",
                "shoes": "hiking_boots",
                "prop_hand": None,
            },
            zoom_crop=("red_fox", "cateye_red_fox_zoom.png", (110, 120, 405, 315)),
        )
