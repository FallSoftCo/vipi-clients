"""Exact PyCairo proof renderer for Mirror v3 core-pack-v3.json (matching Kotlin/Swift 1:1)."""

from __future__ import annotations

import json
import math
from pathlib import Path
import re
import sys
from typing import Any

import cairo
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[2]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from scripts.mirror_v3.schema import CANONICAL_SLOT_Z, shift_hex

OUT_DIR = Path("/home/ai/.gemini/antigravity-cli/brain/28031b9e-85e0-4e30-88df-d2c4d9891035")
PACK_PATH = ROOT / "data" / "mirror" / "core-pack-v3.json"

HEX_RE = re.compile(r"^#[0-9A-Fa-f]{6}$")
TOKEN_RE = re.compile(r"[A-Za-z]|[-+]?(?:\d+\.?\d*|\.\d+)(?:[eE][-+]?\d+)?")


def hex_to_rgb(hx: str) -> tuple[float, float, float]:
    h = hx.lstrip("#")
    return int(h[0:2], 16) / 255.0, int(h[2:4], 16) / 255.0, int(h[4:6], 16) / 255.0


def resolve_paint(ref: str | None, tints: dict[str, str], part_tints: dict[str, str]) -> str | None:
    if ref is None:
        return None
    shift = None
    base = ref
    if ":" in ref:
        b, suf = ref.split(":", 1)
        if suf.startswith(("+", "-")):
            try:
                shift = float(suf)
                base = b
            except ValueError:
                pass
    if HEX_RE.match(base):
        base_hex = base.upper()
    else:
        mapped = part_tints.get(base, base)
        if HEX_RE.match(mapped):
            base_hex = mapped.upper()
        else:
            base_hex = tints.get(mapped, "#33202E").upper()
    return base_hex if shift is None else shift_hex(base_hex, shift)


def mat_mul(m1: tuple[float, ...], m2: tuple[float, ...]) -> tuple[float, ...]:
    a1, b1, c1, d1, tx1, ty1 = m1
    a2, b2, c2, d2, tx2, ty2 = m2
    return (
        a1 * a2 + c1 * b2,
        b1 * a2 + d1 * b2,
        a1 * c2 + c1 * d2,
        b1 * c2 + d1 * d2,
        a1 * tx2 + c1 * ty2 + tx1,
        b1 * tx2 + d1 * ty2 + ty1,
    )


def mat_pivot(px: float, py: float, dx: float, dy: float, rot_deg: float, sx: float, sy: float) -> tuple[float, ...]:
    rad = math.radians(rot_deg)
    ca, sa = math.cos(rad), math.sin(rad)
    ma, mb, mc, md = ca * sx, sa * sx, -sa * sy, ca * sy
    mtx = px + dx - ma * px - mc * py
    mty = py + dy - mb * px - md * py
    return (ma, mb, mc, md, mtx, mty)


def easing_fn(name: str, u: float) -> float:
    u = max(0.0, min(1.0, u))
    if name == "step":
        return 1.0 if u >= 1.0 else 0.0
    if name == "easeInOutSine":
        return 0.5 * (1.0 - math.cos(math.pi * u))
    if name == "springSoft":
        if u <= 0.0:
            return 0.0
        if u >= 1.0:
            return 1.0
        return 1.0 - math.exp(-6.0 * u) * math.cos(2.5 * math.pi * u)
    return u


def sample_kfs(kfs: list[dict[str, Any]], t_ms: float) -> float:
    sk = sorted(kfs, key=lambda k: k["timeMs"])
    if t_ms <= sk[0]["timeMs"]:
        return float(sk[0]["value"])
    if t_ms >= sk[-1]["timeMs"]:
        return float(sk[-1]["value"])
    for i in range(len(sk) - 1):
        k0, k1 = sk[i], sk[i + 1]
        if k0["timeMs"] <= t_ms <= k1["timeMs"]:
            span = k1["timeMs"] - k0["timeMs"]
            if span <= 0:
                return float(k1["value"])
            u = (t_ms - k0["timeMs"]) / span
            e = easing_fn(k1.get("easing", "linear"), u)
            return float(k0["value"]) + (float(k1["value"]) - float(k0["value"])) * e
    return float(sk[-1]["value"])


def eval_rig(catalog: dict[str, Any], species: dict[str, Any], clip_id: str | None, t_ms: float) -> tuple[dict[str, tuple[float, ...]], dict[str, str]]:
    pivots = species.get("bonePivots", {})
    bones_raw = catalog["skeleton"]
    by_id = {}
    for b in bones_raw:
        bid = b["boneId"]
        pv = pivots.get(bid, b["pivot"])
        by_id[bid] = (b["parentBoneId"], float(pv[0]), float(pv[1]))

    acc: dict[str, dict[str, float]] = {
        bid: {"tx": 0.0, "ty": 0.0, "rot": 0.0, "sx": 1.0, "sy": 1.0} for bid in by_id
    }
    overrides: dict[str, str] = {}

    if clip_id:
        clip = next((c for c in catalog["clips"] if c["clipId"] == clip_id), None)
        if clip and clip["durationMs"] > 0:
            dur = clip["durationMs"]
            local_t = t_ms % dur
            for tr in clip.get("boneTracks", []):
                bid = tr["boneId"]
                if bid not in acc or not tr.get("keyframes"):
                    continue
                v = sample_kfs(tr["keyframes"], local_t)
                prop = tr["property"]
                if prop == "tx":
                    acc[bid]["tx"] = v
                elif prop == "ty":
                    acc[bid]["ty"] = v
                elif prop == "rotationDeg":
                    acc[bid]["rot"] = v
                elif prop == "scaleX":
                    acc[bid]["sx"] = v
                elif prop == "scaleY":
                    acc[bid]["sy"] = v
            chan_map = {"eyeState": "eyes", "mouthState": "mouth", "browState": "eyebrows", "propOverride": "prop_hand"}
            for st in clip.get("slotOverrides", []):
                sk = sorted(st.get("keyframes", []), key=lambda k: k["timeMs"])
                active = [k for k in sk if k["timeMs"] <= local_t]
                if active:
                    pid = active[-1]["partId"]
                    slot = chan_map.get(st["channel"], st["channel"])
                    if pid is None:
                        overrides.pop(slot, None)
                    else:
                        overrides[slot] = pid

    # Forward kinematics in topological order
    world: dict[str, tuple[float, ...]] = {}

    def solve(bid: str) -> tuple[float, ...]:
        if bid in world:
            return world[bid]
        parent, px, py = by_id[bid]
        a = acc[bid]
        local = mat_pivot(px, py, a["tx"], a["ty"], a["rot"], a["sx"], a["sy"])
        w = local if parent is None else mat_mul(solve(parent), local)
        world[bid] = w
        return w

    for bid in by_id:
        solve(bid)
    return world, overrides


def trace_path(ctx: cairo.Context, d: str) -> None:
    ctx.new_path()
    tokens = TOKEN_RE.findall(d)
    i = 0
    cmd = ""
    cx, cy = 0.0, 0.0
    while i < len(tokens):
        t = tokens[i]
        if t.isalpha():
            cmd = t
            i += 1
            if cmd in ("Z", "z"):
                ctx.close_path()
            continue
        if cmd in ("M", "m"):
            x, y = float(tokens[i]), float(tokens[i + 1])
            i += 2
            if cmd == "m":
                x, y = cx + x, cy + y
            ctx.move_to(x, y)
            cx, cy = x, y
            cmd = "L" if cmd == "M" else "l"
        elif cmd in ("L", "l"):
            x, y = float(tokens[i]), float(tokens[i + 1])
            i += 2
            if cmd == "l":
                x, y = cx + x, cy + y
            ctx.line_to(x, y)
            cx, cy = x, y
        elif cmd in ("Q", "q"):
            qx, qy, x, y = map(float, tokens[i : i + 4])
            i += 4
            if cmd == "q":
                qx, qy, x, y = cx + qx, cy + qy, cx + x, cy + y
            c1x = cx + (2.0 / 3.0) * (qx - cx)
            c1y = cy + (2.0 / 3.0) * (qy - cy)
            c2x = x + (2.0 / 3.0) * (qx - x)
            c2y = y + (2.0 / 3.0) * (qy - y)
            ctx.curve_to(c1x, c1y, c2x, c2y, x, y)
            cx, cy = x, y
        elif cmd in ("C", "c"):
            x1, y1, x2, y2, x, y = map(float, tokens[i : i + 6])
            i += 6
            if cmd == "c":
                x1, y1, x2, y2, x, y = cx + x1, cy + y1, cx + x2, cy + y2, cx + x, cy + y
            ctx.curve_to(x1, y1, x2, y2, x, y)
            cx, cy = x, y
        else:
            break


def draw_prim(ctx: cairo.Context, prim: dict[str, Any], tints: dict[str, str], part_tints: dict[str, str]) -> None:
    op = float(prim.get("opacity", 1.0))
    if op <= 0.0:
        return
    fill_rule = cairo.FILL_RULE_EVEN_ODD if prim.get("fillRule") == "evenodd" else cairo.FILL_RULE_WINDING
    cap = prim.get("lineCap", "round")
    cairo_cap = cairo.LINE_CAP_BUTT if cap == "butt" else cairo.LINE_CAP_SQUARE if cap == "square" else cairo.LINE_CAP_ROUND

    # Soft multi-tap contact shadow
    sh = prim.get("shadow")
    if sh:
        sh_hex = resolve_paint(sh.get("c", "line_ink"), tints, part_tints) or "#33202E"
        sr, sg, sb = hex_to_rgb(sh_hex)
        base_a = float(sh.get("op", 0.2)) * op
        dx, dy, blur = float(sh.get("dx", 0)), float(sh.get("dy", 0)), float(sh.get("b", 0))
        for i in range(3):
            fac = 0.55 + i * 0.45
            a = min(1.0, max(0.0, base_a * (0.48 / 3.0) * (1.2 - i * 0.28)))
            ctx.save()
            ctx.translate(dx * fac, dy * fac)
            trace_path(ctx, prim["d"])
            ctx.set_fill_rule(fill_rule)
            ctx.set_source_rgba(sr, sg, sb, a)
            ctx.fill_preserve()
            if blur > 0.5:
                ctx.set_source_rgba(sr, sg, sb, a * 0.55)
                ctx.set_line_width(blur * 0.55 * fac)
                ctx.set_line_join(cairo.LINE_JOIN_ROUND)
                ctx.stroke()
            else:
                ctx.new_path()
            ctx.restore()

    # Fill (gradient or solid)
    grad = prim.get("fillGradient")
    if grad:
        if grad["kind"] == "linear":
            pat = cairo.LinearGradient(grad["x0"], grad["y0"], grad["x1"], grad["y1"])
        else:
            pat = cairo.RadialGradient(grad["x0"], grad["y0"], 0.0, grad["x0"], grad["y0"], max(0.5, grad["r"]))
        for st in sorted(grad["stops"], key=lambda s: s["o"]):
            ch = resolve_paint(st["c"], tints, part_tints) or "#33202E"
            cr, cg, cb = hex_to_rgb(ch)
            pat.add_color_stop_rgba(st["o"], cr, cg, cb, float(st.get("op", 1.0)) * op)
        trace_path(ctx, prim["d"])
        ctx.set_fill_rule(fill_rule)
        ctx.set_source(pat)
        ctx.fill()
    elif prim.get("fillRole"):
        fh = resolve_paint(prim["fillRole"], tints, part_tints)
        if fh:
            fr, fg, fb = hex_to_rgb(fh)
            trace_path(ctx, prim["d"])
            ctx.set_fill_rule(fill_rule)
            ctx.set_source_rgba(fr, fg, fb, op)
            ctx.fill()

    # Stroke
    sw = float(prim.get("strokeWidth", 0.0))
    if prim.get("strokeRole") and sw > 0.0:
        sh_hex = resolve_paint(prim["strokeRole"], tints, part_tints)
        if sh_hex:
            sr, sg, sb = hex_to_rgb(sh_hex)
            trace_path(ctx, prim["d"])
            ctx.set_source_rgba(sr, sg, sb, op)
            ctx.set_line_width(sw)
            ctx.set_line_cap(cairo_cap)
            ctx.set_line_join(cairo.LINE_JOIN_ROUND)
            ctx.stroke()


def render_character(
    catalog: dict[str, Any],
    species_id: str,
    width: int,
    height: int,
    framing: str = "full_body",  # "full_body" | "portrait"
    slot_overrides: dict[str, str | None] | None = None,
    clip_id: str | None = None,
    time_ms: float = 0.0,
    include_bg: bool = False,
    view_angle: str = "front",  # "front" | "three_quarter_right" | "three_quarter_left" | "profile_right" | "back"
) -> Image.Image:
    surface = cairo.ImageSurface(cairo.FORMAT_ARGB32, width, height)
    ctx = cairo.Context(surface)
    ctx.set_antialias(cairo.ANTIALIAS_SUBPIXEL)

    species = catalog["species"][species_id]
    parts_by_id = {p["partId"]: p for p in catalog["parts"]}
    tints = dict(species["defaultTints"])

    mirror_h = view_angle == "three_quarter_left"
    eff_angle = "three_quarter_right" if mirror_h else view_angle
    angle_map = species.get("defaultPartsByAngle", {}).get(eff_angle)
    resolved_angle = eff_angle if (angle_map is not None or eff_angle == "front") else "front"

    world_bones, rig_overrides = eval_rig(catalog, species, clip_id, time_ms)
    base_slots = angle_map if angle_map is not None else species["defaultParts"]
    slots = dict(base_slots)
    if slot_overrides:
        for k, v in slot_overrides.items():
            if v is None:
                slots.pop(k, None)
            else:
                slots[k] = v
    for k, v in rig_overrides.items():
        if resolved_angle == "back" and k in ("eyes", "eyebrows", "mouth", "nose_muzzle", "glasses"):
            continue
        if resolved_angle != "front" and k in ("eyes", "eyebrows", "mouth"):
            base_id = base_slots.get(k) or ""
            if base_id.endswith("_3q") or base_id.endswith("_prof"):
                continue
        if v == "none":
            slots.pop(k, None)
        else:
            slots[k] = v

    if framing == "portrait":
        # Circle medallion crop centered on species' head/shoulders!
        crop = species.get("portraitCrop", {"centerX": 128.0, "centerY": 116.0, "size": 192.0})
        scale = min(width, height) / float(crop["size"])
        cx_out, cy_out = width * 0.5, height * 0.5
        r_med = min(width, height) * 0.468
        ctx.save()
        ctx.arc(cx_out, cy_out, r_med, 0, math.tau)
        ctx.clip()
        bg_hex = tints.get("bg", "#FBE1C8")
        br, bg, bb = hex_to_rgb(bg_hex)
        hr, hg, hb = hex_to_rgb(shift_hex(bg_hex, 0.35))
        dr, dg, db = hex_to_rgb(shift_hex(bg_hex, -0.09))
        pat = cairo.RadialGradient(cx_out - r_med * 0.25, cy_out - r_med * 0.28, 0, cx_out, cy_out, r_med * 1.4)
        pat.add_color_stop_rgba(0.0, hr, hg, hb, 1.0)
        pat.add_color_stop_rgba(0.68, br, bg, bb, 1.0)
        pat.add_color_stop_rgba(1.0, dr, dg, db, 1.0)
        ctx.set_source(pat)
        ctx.paint()
        ctx.translate(cx_out - float(crop["centerX"]) * scale, cy_out - float(crop["centerY"]) * scale)
        ctx.scale(scale, scale)
        if mirror_h:
            ctx.translate(256.0, 0.0)
            ctx.scale(-1.0, 1.0)
        slots.pop("bg_shape", None)
        slots.pop("shadow_ground", None)
    else:
        scale = min(width / 256.0, height / 340.0)
        ox = (width - 256.0 * scale) * 0.5
        oy = (height - 340.0 * scale) * 0.5
        ctx.save()
        ctx.translate(ox, oy)
        ctx.scale(scale, scale)
        if mirror_h:
            ctx.translate(256.0, 0.0)
            ctx.scale(-1.0, 1.0)
        if not include_bg:
            slots.pop("bg_shape", None)

    # Sort layers by effectiveZ then slot name then partId
    angle_part_suffix = {
        "three_quarter_right": "__3q",
        "profile_right": "__prof",
        "back": "__back",
    }.get(resolved_angle, "")
    layer_items = []
    for slot, pid in slots.items():
        part = None
        if angle_part_suffix and not pid.endswith(angle_part_suffix):
            cand = parts_by_id.get(f"{pid}{angle_part_suffix}")
            if cand and cand.get("slot") == slot:
                part = cand
        if part is None:
            part = parts_by_id.get(pid)
        if not part:
            continue
        s_fits = part.get("speciesFits", {})
        fit = s_fits.get(f"{species_id}@{resolved_angle}") or s_fits.get(species_id)
        if fit and fit.get("hidden"):
            continue
        base_z = part.get("baseZIndex", CANONICAL_SLOT_Z.get(slot, 155))
        z_off = fit["zOffset"] if fit and "zOffset" in fit else part.get("zOffset", 0)
        eff_z = max(0, min(1000, int(base_z) + int(z_off)))
        layer_items.append((eff_z, slot, part, fit))
    layer_items.sort(key=lambda it: (it[0], it[1], it[2]["partId"]))

    # Suppress sleeve/limb sub-primitives whose bone is explicitly hidden ("none") by clip slotOverrides!
    hidden_bones = {b for b in ("arm_l", "arm_r", "leg_l", "leg_r", "foot_l", "foot_r") if rig_overrides.get(b) == "none"}
    for _, slot, part, fit in layer_items:
        prims = fit["paths"] if fit and "paths" in fit else part["paths"]
        default_bone = fit.get("boneId", part["boneId"]) if fit else part["boneId"]
        part_tints = part.get("tintRoles", {})

        for prim in prims:
            bid = prim.get("boneId") or default_bone
            if bid in hidden_bones:
                continue
            wt = world_bones.get(bid, (1, 0, 0, 1, 0, 0))
            ctx.save()
            ctx.transform(cairo.Matrix(*wt))
            draw_prim(ctx, prim, tints, part_tints)
            ctx.restore()

    ctx.restore()

    # Crisp cream medallion rim light in portrait mode
    if framing == "portrait":
        cx_out, cy_out = width * 0.5, height * 0.5
        r_med = min(width, height) * 0.468
        ctx.save()
        ctx.arc(cx_out, cy_out, r_med, 0, math.tau)
        ctx.set_source_rgba(1.0, 0.992, 0.973, 0.92)
        ctx.set_line_width(max(2.0, width * 0.018))
        ctx.stroke()
        ctx.restore()

    # Convert Cairo BGRA premultiplied to PIL RGBA
    buf = bytes(surface.get_data())
    img = Image.frombuffer("RGBA", (width, height), buf, "raw", "BGRA", 0, 1).copy()
    return img


def load_font(size: int, bold: bool = False) -> ImageFont.FreeTypeFont | ImageFont.ImageFont:
    candidates = [
        "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf" if bold else "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
        "/usr/share/fonts/truetype/liberation/LiberationSans-Bold.ttf" if bold else "/usr/share/fonts/truetype/liberation/LiberationSans-Regular.ttf",
    ]
    for p in candidates:
        if Path(p).is_file():
            return ImageFont.truetype(p, size)
    return ImageFont.load_default()


def make_rounded_card(draw: ImageDraw.ImageDraw, xy: tuple[int, int, int, int], r: int = 20, fill: str = "#FFFDF9", outline: str = "#E6D8CE", width: int = 2) -> None:
    draw.rounded_rectangle(xy, radius=r, fill=fill, outline=outline, width=width)


def generate_hero_closeup(catalog: dict[str, Any]) -> Path:
    heroes = [
        ("red_fox", "Red Fox"),
        ("capybara", "Capybara"),
        ("barn_owl", "Barn Owl"),
        ("red_panda", "Red Panda"),
    ]
    cw, ch = 512, 680
    pad = 40
    header_h = 80
    W = cw * 2 + pad * 3
    H = header_h + (ch + 52) * 2 + pad * 3
    canvas = Image.new("RGBA", (W, H), "#F8F2EC")
    draw = ImageDraw.Draw(canvas)
    f_title = load_font(30, bold=True)
    f_name = load_font(24, bold=True)

    draw.text((pad, 28), "Mirror v3 — Four Flagship Species", font=f_title, fill="#33202E")

    for idx, (sid, name) in enumerate(heroes):
        col, row = idx % 2, idx // 2
        x0 = pad + col * (cw + pad)
        y0 = header_h + pad + row * (ch + 52 + pad)
        sp_bg = catalog["species"][sid]["defaultTints"]["bg"]
        draw.rounded_rectangle((x0, y0, x0 + cw, y0 + ch), radius=24, fill=shift_hex(sp_bg, 0.44))
        char_img = render_character(catalog, sid, cw, ch, framing="full_body")
        canvas.alpha_composite(char_img, (x0, y0))
        p_img = render_character(catalog, sid, 124, 124, framing="portrait")
        canvas.alpha_composite(p_img, (x0 + cw - 142, y0 + 22))
        draw.text((x0 + 6, y0 + ch + 14), name, font=f_name, fill="#33202E")

    out = OUT_DIR / "mirror_v3_hero_closeup_proof.png"
    canvas.convert("RGB").save(out)
    return out


def generate_species_sheet(catalog: dict[str, Any]) -> Path:
    sids = sorted(catalog["species"].keys())
    cols = 6
    rows = 3
    cw, ch = 268, 356
    pad = 24
    header_h = 78
    card_h = ch + 38
    W = cols * cw + (cols + 1) * pad
    H = header_h + rows * card_h + (rows + 1) * pad
    canvas = Image.new("RGBA", (W, H), "#F8F2EC")
    draw = ImageDraw.Draw(canvas)
    f_title = load_font(30, bold=True)
    f_name = load_font(18, bold=True)

    draw.text((pad, 28), "Mirror v3 — 18 Species Classes", font=f_title, fill="#33202E")

    for i, sid in enumerate(sids):
        col, row = i % cols, i // cols
        x0 = pad + col * (cw + pad)
        y0 = header_h + pad + row * (card_h + pad)
        sp = catalog["species"][sid]
        draw.rounded_rectangle((x0, y0, x0 + cw, y0 + ch), radius=18, fill=shift_hex(sp["defaultTints"]["bg"], 0.45))
        img = render_character(catalog, sid, cw, ch, framing="full_body")
        canvas.alpha_composite(img, (x0, y0))
        pimg = render_character(catalog, sid, 68, 68, framing="portrait")
        canvas.alpha_composite(pimg, (x0 + cw - 78, y0 + 14))
        draw.text((x0 + 4, y0 + ch + 10), sp["displayName"], font=f_name, fill="#33202E")

    out = OUT_DIR / "mirror_v3_fullbody_species_sheet.png"
    canvas.convert("RGB").save(out)
    return out


def generate_wardrobe_fit_proof(catalog: dict[str, Any]) -> Path:
    test_species = ["red_fox", "capybara", "barn_owl", "cottontail_rabbit", "grizzly_bear", "tree_frog"]
    same_wardrobe = {
        "headwear": "beanie_knit",
        "glasses": "glasses_round",
        "scarf": "scarf_knit",
        "outfit_base": "hoodie_cozy",
        "outfit_outer": "trench_editorial",
        "bottoms": "jeans_cuffed",
        "shoes": "sneakers_canvas",
        "prop_hand": "coffee_cup",
    }
    cw, ch = 268, 356
    pad = 22
    header_h = 78
    W = 6 * cw + 7 * pad
    H = header_h + (ch + 38) + 46 + (ch + 38) + 3 * pad
    canvas = Image.new("RGBA", (W, H), "#F8F2EC")
    draw = ImageDraw.Draw(canvas)
    f_title = load_font(28, bold=True)
    f_sec = load_font(20, bold=True)
    f_name = load_font(17, bold=True)

    draw.text((pad, 26), "Shared Wardrobe Fitted to Six Anatomies", font=f_title, fill="#33202E")

    y_row1 = header_h + pad
    for i, sid in enumerate(test_species):
        x0 = pad + i * (cw + pad)
        sp = catalog["species"][sid]
        draw.rounded_rectangle((x0, y_row1, x0 + cw, y_row1 + ch), radius=18, fill=shift_hex(sp["defaultTints"]["bg"], 0.45))
        img = render_character(catalog, sid, cw, ch, framing="full_body", slot_overrides=same_wardrobe)
        canvas.alpha_composite(img, (x0, y_row1))
        draw.text((x0 + 4, y_row1 + ch + 10), sp["displayName"], font=f_name, fill="#33202E")

    y_sec2 = y_row1 + ch + 38 + pad + 8
    draw.text((pad, y_sec2), "Walk Cycle & Expressions", font=f_sec, fill="#33202E")
    y_row2 = y_sec2 + 34
    frames = [
        ("red_fox", "walking_stroll", 0, "Stride 0"),
        ("red_fox", "walking_stroll", 250, "Stride 1"),
        ("red_fox", "walking_stroll", 500, "Stride 2"),
        ("red_fox", "walking_stroll", 750, "Stride 3"),
        ("red_fox", "wave_hi", 650, "Wave"),
        ("red_panda", "celebrate", 260, "Celebrate"),
    ]
    for i, (sid, cid, t_ms, label) in enumerate(frames):
        x0 = pad + i * (cw + pad)
        draw.rounded_rectangle((x0, y_row2, x0 + cw, y_row2 + ch), radius=18, fill="#F1E8DF")
        ovr = None if cid != "wave_hi" else {"prop_hand": None}
        img = render_character(
            catalog,
            sid,
            cw,
            ch,
            framing="full_body",
            slot_overrides=ovr,
            clip_id=cid,
            time_ms=t_ms,
            view_angle="three_quarter_right" if cid == "walking_stroll" else "front",
        )
        canvas.alpha_composite(img, (x0, y_row2))
        draw.text((x0 + 4, y_row2 + ch + 10), label, font=f_name, fill="#33202E")

    out = OUT_DIR / "mirror_v3_fullbody_wardrobe_fit_proof.png"
    canvas.convert("RGB").save(out)
    return out


def generate_animation_perspective_proof(catalog: dict[str, Any]) -> Path:
    cw, ch = 304, 404
    pad = 22
    header_h = 78
    W = 5 * cw + 6 * pad
    H = header_h + (ch + 38) + 46 + (ch + 38) + 3 * pad
    canvas = Image.new("RGBA", (W, H), "#F8F2EC")
    draw = ImageDraw.Draw(canvas)
    f_title = load_font(28, bold=True)
    f_sec = load_font(20, bold=True)
    f_name = load_font(17, bold=True)

    draw.text((pad, 26), "Idle, Wave, Sip Coffee & Reading", font=f_title, fill="#33202E")

    row1 = [
        ("red_fox", "idle_alive", 0, "Idle", None),
        ("red_fox", "wave_hi", 0, "Wave 0", None),
        ("red_fox", "wave_hi", 400, "Wave 1", None),
        ("red_fox", "wave_hi", 800, "Wave 2", None),
        ("red_fox", "sip_coffee", 1100, "Sip Coffee", None),
    ]
    y1 = header_h + pad
    for i, (sid, cid, t_ms, title, ovr) in enumerate(row1):
        x0 = pad + i * (cw + pad)
        draw.rounded_rectangle((x0, y1, x0 + cw, y1 + ch), radius=18, fill="#F3EAE0")
        img = render_character(
            catalog,
            sid,
            cw,
            ch,
            framing="full_body",
            slot_overrides=ovr,
            clip_id=cid,
            time_ms=t_ms,
            view_angle="three_quarter_right" if cid == "walking_stroll" else "front",
        )
        canvas.alpha_composite(img, (x0, y1))
        draw.text((x0 + 4, y1 + ch + 10), title, font=f_name, fill="#33202E")

    y_sec2 = y1 + ch + 38 + pad + 8
    draw.text((pad, y_sec2), "Three-Quarter Walk Cycle & Reading", font=f_sec, fill="#33202E")
    y2 = y_sec2 + 34
    row2 = [
        ("red_fox", "walking_stroll", 0, "Contact R", "three_quarter_right"),
        ("red_fox", "walking_stroll", 250, "Passing A", "three_quarter_right"),
        ("red_fox", "walking_stroll", 500, "Contact L", "three_quarter_right"),
        ("red_fox", "walking_stroll", 750, "Passing B", "three_quarter_right"),
        ("red_panda", "reading_book", 1000, "Reading", "front"),
    ]
    for i, (sid, cid, t_ms, title, ang) in enumerate(row2):
        x0 = pad + i * (cw + pad)
        draw.rounded_rectangle((x0, y2, x0 + cw, y2 + ch), radius=18, fill="#EEE5DC")
        img = render_character(catalog, sid, cw, ch, framing="full_body", clip_id=cid, time_ms=t_ms, view_angle=ang)
        canvas.alpha_composite(img, (x0, y2))
        draw.text((x0 + 4, y2 + ch + 10), title, font=f_name, fill="#33202E")

    out = OUT_DIR / "mirror_v3_animation_perspective_proof.png"
    canvas.convert("RGB").save(out)
    return out


def generate_turnaround_proof(catalog: dict[str, Any]) -> Path:
    flagships = ["red_fox", "capybara", "barn_owl", "red_panda"]
    angles = [
        ("front", "Front"),
        ("three_quarter_right", "3/4 Right"),
        ("three_quarter_left", "3/4 Left"),
        ("profile_right", "Profile Right"),
        ("back", "Back"),
    ]
    cw, ch = 264, 350
    pad = 20
    header_h = 84
    row_label_h = 34
    W = len(angles) * cw + (len(angles) + 1) * pad
    H = header_h + len(flagships) * (ch + row_label_h + pad) + pad
    canvas = Image.new("RGBA", (W, H), "#F8F2EC")
    draw = ImageDraw.Draw(canvas)
    f_title = load_font(30, bold=True)
    f_col = load_font(17, bold=True)
    f_name = load_font(18, bold=True)

    draw.text((pad, 22), "Mirror v3.1 — Five-Angle Turnaround", font=f_title, fill="#33202E")
    for j, (_, col_name) in enumerate(angles):
        draw.text((pad + j * (cw + pad) + 6, 58), col_name, font=f_col, fill="#6E535D")

    for i, sid in enumerate(flagships):
        sp = catalog["species"][sid]
        y0 = header_h + i * (ch + row_label_h + pad)
        bg_soft = shift_hex(sp["defaultTints"]["bg"], 0.45)
        for j, (ang, _) in enumerate(angles):
            x0 = pad + j * (cw + pad)
            draw.rounded_rectangle((x0, y0, x0 + cw, y0 + ch), radius=18, fill=bg_soft)
            img = render_character(catalog, sid, cw, ch, framing="full_body", view_angle=ang)
            canvas.alpha_composite(img, (x0, y0))
        draw.text((pad + 4, y0 + ch + 6), sp["displayName"], font=f_name, fill="#33202E")

    out = OUT_DIR / "mirror_v3_perspectives_turnaround_proof.png"
    canvas.convert("RGB").save(out)
    return out


def generate_species_audit_grids(catalog: dict[str, Any]) -> tuple[Path, Path]:
    sids = sorted(catalog["species"].keys())
    out_paths: list[Path] = []
    for batch_idx, chunk in enumerate((sids[:9], sids[9:])):
        cw, ch = 220, 292
        pad = 16
        cols = 3  # 3 species per row x (Front + 3/4R pair!)
        rows = 3
        pair_w = cw * 2 + 8
        W = cols * pair_w + (cols + 1) * pad
        H = 66 + rows * (ch + 32 + pad) + pad
        canvas = Image.new("RGBA", (W, H), "#F8F2EC")
        draw = ImageDraw.Draw(canvas)
        f_title = load_font(26, bold=True)
        f_name = load_font(16, bold=True)
        draw.text((pad, 20), f"Species Audit {batch_idx * 9 + 1}–{batch_idx * 9 + len(chunk)} (Front + 3/4 Right)", font=f_title, fill="#33202E")
        for idx, sid in enumerate(chunk):
            c, r = idx % cols, idx // cols
            x0 = pad + c * (pair_w + pad)
            y0 = 66 + r * (ch + 32 + pad)
            sp = catalog["species"][sid]
            bg_soft = shift_hex(sp["defaultTints"]["bg"], 0.45)
            for k, ang in enumerate(("front", "three_quarter_right")):
                px = x0 + k * (cw + 8)
                draw.rounded_rectangle((px, y0, px + cw, y0 + ch), radius=14, fill=bg_soft)
                img = render_character(catalog, sid, cw, ch, framing="full_body", view_angle=ang)
                canvas.alpha_composite(img, (px, y0))
            draw.text((x0 + 4, y0 + ch + 6), f"{sp['displayName']}", font=f_name, fill="#33202E")
        out = OUT_DIR / f"mirror_v3_audit_grid_{batch_idx + 1}.png"
        canvas.convert("RGB").save(out)
        out_paths.append(out)
    return out_paths[0], out_paths[1]


def main() -> None:
    catalog = json.loads(PACK_PATH.read_text(encoding="utf-8"))
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    p1 = generate_hero_closeup(catalog)
    p2 = generate_species_sheet(catalog)
    p3 = generate_wardrobe_fit_proof(catalog)
    p4 = generate_animation_perspective_proof(catalog)
    p5 = generate_turnaround_proof(catalog)
    a1, a2 = generate_species_audit_grids(catalog)
    print(f"Rendered:\n  {p1}\n  {p2}\n  {p3}\n  {p4}\n  {p5}\n  {a1}\n  {a2}")


if __name__ == "__main__":
    main()
