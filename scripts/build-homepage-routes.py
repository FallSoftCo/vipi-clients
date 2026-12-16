#!/usr/bin/env python3
"""Generate homepage routes (/), (/learn/<slug>/), (/learn/english/from/<slug>/), demo-conversation.js, and sitemap.xml."""

import html
import json
from pathlib import Path
import re

from i18n.any_pair import ANY_PAIR_UI
from i18n.availability import ANDROID_ONLY_TITLE, AVAILABILITY_UI
from i18n.name_origin import NAME_ORIGIN_COPY
from i18n.open_source import OPEN_SOURCE_COPY
from i18n.photo_vision import (
    PHOTO_VISION_COPY,
    PHOTO_VISION_LABELS,
    PHOTO_VISION_OBJECTS,
    PHOTO_VISION_READINGS,
)
from i18n.roles import ROLE_LABELS

ROOT = Path(__file__).resolve().parents[1]

# Release switches:
# - Flip IOS_AVAILABLE / ANDROID_AVAILABLE independently as each store launches.
# - While neither platform is live, WAITLIST_OPEN controls whether the launch mailing list is open.
IOS_AVAILABLE = True
ANDROID_AVAILABLE = True
WAITLIST_OPEN = False
IOS_APP_ID = "6832624092"
IOS_STORE_URL = f"https://apps.apple.com/app/id{IOS_APP_ID}"
ANDROID_STORE_URL = "https://play.google.com/store/apps/details?id=co.fallsoft.vipi"
CLIENT_SOURCE_REPO_URL = "https://github.com/FallSoftCo/vipi-clients"

SITE = ROOT / "release" / "marketing-homepage"
DATA = json.loads((ROOT / "data" / "marketing-languages.json").read_text())["languages"]
EN_DATA = json.loads((ROOT / "data" / "marketing-english-sources.json").read_text())
EN_SOURCES = EN_DATA["sources"]
FULL_LOCALES = EN_DATA["locales"]

BY_CODE = {lang["code"]: lang for lang in DATA}
EN_BY_CODE = {src["code"]: src for src in EN_SOURCES}
READING_CODES = ["ja", "zh", "ar", "ko", "ru", "hi"]
PHOTO_VISION_PRESET_CODES = ["es", "ja", "fr", "ar", "ko"]

WORD_READINGS = {
    "ar": [
        "al-ʿarabiyya",
        "at-tamarrun",
        "al-inglīziyya",
        "hātifī",
        "al-khubz",
        "risālatika",
        "taʿaththarta",
        "risālatika",
        "al-ʿashāʾ",
        "al-khubz",
    ],
    "be": [
        "bielaruskaja",
        "papraktykavacca",
        "anhlijsku",
        "telefon",
        "chlieb",
        "paviedamliennie",
        "zatrymaješsia",
        "paviedamliennie",
        "Viačera",
        "chlieb",
    ],
    "bn": [
        "Bangla",
        "onushilon",
        "Ingrejite",
        "foni",
        "ruti",
        "bartata",
        "atke",
        "bartata",
        "Rater khabar",
        "ruti",
    ],
    "bg": [
        "balgarskiyăt",
        "uprazhnyavam",
        "angliyski",
        "telefonăt",
        "hlyaba",
        "saobshtenieto",
        "zatrudnish",
        "saobshtenieto",
        "Vecheryata",
        "hlyaba",
    ],
    "zh": [
        "Zhōngwén",
        "liànxí",
        "Yīngyǔ",
        "shǒujī",
        "miànbāo",
        "xiāoxi",
        "kǎzhù",
        "xiāoxi",
        "Wǎnfàn",
        "miànbāo",
    ],
    "ka": [
        "kartuli",
        "varjishshi",
        "inglisurad",
        "telefoni",
        "purs",
        "shetyobineba",
        "gaichedi",
        "shetyobineba",
        "Vakhshami",
        "purs",
    ],
    "el": [
        "elliniká",
        "exaskithó",
        "angliká",
        "tiléfono",
        "psomí",
        "mýnima",
        "kollíseis",
        "mýnima",
        "To deípno",
        "psomí",
    ],
    "gu": [
        "Gujarātī",
        "prēkṭisa",
        "aṅgrējīmāṁ",
        "phōna",
        "brēḍa",
        "mēsēja",
        "aṭakō",
        "mēsēja",
        "Rātanuṁ jamavā",
        "brēḍa",
    ],
    "hi": [
        "Hindī",
        "abhyās",
        "aṅgrezī",
        "fon",
        "breḍ",
        "sandeś",
        "aṭak",
        "sandeś",
        "Rāt kā khānā",
        "breḍ",
    ],
    "ja": [
        "Nihongo",
        "renshū",
        "Eigo",
        "sumaho",
        "pan",
        "messēji",
        "tsumattara",
        "messēji",
        "Bangohan",
        "pan",
    ],
    "kn": [
        "Kannaḍa",
        "abhyāsa",
        "iṅgliṣnalli",
        "phōn",
        "breḍ",
        "sandēśavannu",
        "arthavāgadiddare",
        "sandēśavannu",
        "Rātriya ūṭa",
        "breḍ",
    ],
    "ko": [
        "Hangugeo",
        "yeonseup",
        "yeongeo",
        "hyudaepon",
        "ppang",
        "mesiji",
        "makhimyeon",
        "mesiji",
        "Jeonyeok",
        "ppang",
    ],
    "mk": [
        "makedonskiot",
        "vežbam",
        "angliski",
        "telefon",
        "leb",
        "porakata",
        "zaglaviš",
        "porakata",
        "Večerata",
        "leb",
    ],
    "mr": [
        "Marāṭhī",
        "sarāva",
        "iṅgrajīt",
        "phon",
        "breḍ",
        "sandeś",
        "aḍalāt",
        "sandeś",
        "Rātrīcaṁ jevaṇ",
        "breḍ",
    ],
    "ru": [
        "russkiy",
        "popraktikovatsya",
        "angliyski",
        "telefon",
        "khleb",
        "soobshcheniye",
        "zastryanesh",
        "soobshcheniye",
        "Uzhin",
        "khleb",
    ],
    "ta": [
        "Tamiḻ",
        "payiṟci",
        "āṅkilattil",
        "phōṉ",
        "pireṭ",
        "ceytiyai",
        "taṭumāṟiṉāl",
        "ceytiyai",
        "Iravu uṇavu",
        "pireṭ",
    ],
    "te": [
        "Telugu",
        "sādhana",
        "iṅglīṣulō",
        "phōn",
        "breḍ",
        "sandēśānni",
        "āgipōtē",
        "sandēśānni",
        "Rātri bhōjanaṁ",
        "breḍ",
    ],
    "uk": [
        "ukrainska",
        "popraktykuvatysia",
        "anhliiskoiu",
        "telefon",
        "khlib",
        "povidomlennia",
        "zapneshsia",
        "povidomlennia",
        "Vecheria",
        "khlib",
    ],
}

FEATURED_ENGLISH_SOURCES = [
    ("es", "spanish", "Español"),
    ("fr", "french", "Français"),
    ("pt", "portuguese", "Português"),
    ("de", "german", "Deutsch"),
    ("it", "italian", "Italiano"),
    ("ja", "japanese", "日本語"),
    ("ko", "korean", "한국어"),
    ("zh", "chinese", "中文"),
    ("ar", "arabic", "العربية"),
    ("hi", "hindi", "हिन्दी"),
    ("sw", "swahili", "Kiswahili"),
    ("uk", "ukrainian", "Українська"),
]


def esc(text):
    return html.escape(text, quote=True)


OG_IMAGE_URL = "https://mambovipi.app/assets/og-preview.jpg?v=000000000000"
OG_IMAGE_ALT = "Vipi — Fluency with friends. Learn a language in your everyday chats."


def render_social_meta(title, desc, canonical):
    return (
        f'<link rel="canonical" href="{esc(canonical)}" />'
        f'<meta property="og:site_name" content="Vipi" />'
        f'<meta property="og:title" content="{esc(title)}" />'
        f'<meta property="og:description" content="{esc(desc)}" />'
        f'<meta property="og:type" content="website" />'
        f'<meta property="og:url" content="{esc(canonical)}" />'
        f'<meta property="og:image" content="{OG_IMAGE_URL}" />'
        f'<meta property="og:image:secure_url" content="{OG_IMAGE_URL}" />'
        f'<meta property="og:image:type" content="image/jpeg" />'
        f'<meta property="og:image:width" content="1200" />'
        f'<meta property="og:image:height" content="630" />'
        f'<meta property="og:image:alt" content="{esc(OG_IMAGE_ALT)}" />'
        f'<meta name="twitter:card" content="summary_large_image" />'
        f'<meta name="twitter:title" content="{esc(title)}" />'
        f'<meta name="twitter:description" content="{esc(desc)}" />'
        f'<meta name="twitter:image" content="{OG_IMAGE_URL}" />'
        f'<meta name="twitter:image:alt" content="{esc(OG_IMAGE_ALT)}" />'
    )


def render_shallow_html(shallow, mark_lang, mark_rtl=False, base_rtl=False):
    before, word, after = shallow
    mark_dir = ' dir="rtl"' if mark_rtl else ' dir="ltr"'
    base_dir = ' dir="rtl"' if base_rtl else ""
    return (
        f"<span{base_dir}>{esc(before)}"
        f'<mark lang="{esc(mark_lang)}"{mark_dir}>{esc(word)}</mark>'
        f"{esc(after)}</span>"
    )


def gesture_hand_svg(variant_class):
    return (
        f'<svg class="gesture gesture--demo {variant_class}" viewBox="0 0 68 76" aria-hidden="true" focusable="false">'
        '<circle class="touch-ring" cx="17" cy="14" r="11" fill="none" stroke="#853656" stroke-width="2.2" />'
        '<use href="#i-hand" />'
        "</svg>"
    )


def render_reading_tabs(active_code):
    codes = list(READING_CODES)
    if active_code in BY_CODE and BY_CODE[active_code]["script"]:
        if active_code not in codes:
            codes = [active_code, *codes[:-1]]
        else:
            codes = [active_code, *[c for c in codes if c != active_code]]

    tabs = []
    for idx, code in enumerate(codes):
        lang = BY_CODE[code]
        selected = "true" if idx == 0 else "false"
        active_cls = " is-active" if idx == 0 else ""
        tabs.append(
            f'<button type="button" class="script-tab{active_cls}" '
            f'data-script-code="{esc(code)}" aria-pressed="{selected}">'
            f"{esc(lang['name'])}</button>"
        )
    first = BY_CODE[codes[0]]
    first_turn = first["thread"][4]
    dir_attr = ' dir="rtl"' if first["rtl"] else ""
    return "\n            ".join(tabs), first, first_turn, dir_attr


def _photo_vision_ui_dict(code):
    (
        title,
        body,
        detail,
        labels_btn,
        hint,
        hint_script,
        private_pill,
        reading_btn,
    ) = PHOTO_VISION_COPY.get(code, PHOTO_VISION_COPY["en"])
    return {
        "photoVisionTitle": title,
        "photoVisionBody": body,
        "photoVisionDetail": detail,
        "photoVisionLabelsBtn": labels_btn,
        "photoVisionHint": hint,
        "photoVisionHintScript": hint_script,
        "photoVisionPrivatePill": private_pill,
        "photoVisionReadingBtn": reading_btn,
    }


def render_photo_vision_section(target_code, source_code, ui):
    active_target = (
        target_code
        if target_code in PHOTO_VISION_LABELS and target_code in BY_CODE
        else "es"
    )
    codes = [active_target]
    for preset in PHOTO_VISION_PRESET_CODES:
        if preset not in codes and preset != source_code:
            codes.append(preset)
        if len(codes) == 5:
            break
    if len(codes) < 5:
        for preset in ("es", "ja", "fr", "ar", "ko", "de"):
            if preset not in codes:
                codes.append(preset)
            if len(codes) == 5:
                break

    tabs_html = "\n            ".join(
        f'<button type="button" class="script-tab{" is-active" if idx == 0 else ""}" '
        f'data-vision-lang="{esc(c)}" aria-pressed="{"true" if idx == 0 else "false"}">'
        f"{esc(BY_CODE[c]['name'])}</button>"
        for idx, c in enumerate(codes)
    )

    target_labels = PHOTO_VISION_LABELS.get(active_target, PHOTO_VISION_LABELS["es"])
    target_readings = PHOTO_VISION_READINGS.get(active_target)
    source_labels = PHOTO_VISION_LABELS.get(source_code, PHOTO_VISION_LABELS["en"])
    target_rtl = bool(BY_CODE.get(active_target, {}).get("rtl"))
    source_rtl = bool(
        (EN_BY_CODE.get(source_code) or BY_CODE.get(source_code) or {}).get("rtl")
    )
    target_dir_attr = ' dir="rtl"' if target_rtl else ""
    source_dir_attr = ' dir="rtl"' if source_rtl else ""
    active_idx = 1  # Pre-highlight Coffee on initial render

    boxes_html = "\n                ".join(
        f'<div class="photo-box{" is-active" if idx == active_idx else ""}" '
        f'data-pv-box="{esc(obj["id"])}"></div>'
        for idx, obj in enumerate(PHOTO_VISION_OBJECTS)
    )

    pins_parts = []
    for idx, obj in enumerate(PHOTO_VISION_OBJECTS):
        is_active = idx == active_idx
        active_cls = " is-active" if is_active else ""
        pressed = "true" if is_active else "false"
        label = target_labels[idx]
        pins_parts.append(
            f'<button type="button" class="photo-pin{active_cls}" '
            f'data-pv-pin="{esc(obj["id"])}" data-pv-idx="{idx}" '
            f'aria-pressed="{pressed}">'
            '<span class="photo-pin-pill">'
            '<span class="photo-pin-speaker" aria-hidden="true">'
            '<svg viewBox="0 0 16 16" focusable="false">'
            '<path d="M2.5 6.2h2.7l3.3-2.8v9.2L5.2 9.8H2.5V6.2Z" fill="currentColor" />'
            '<path d="M11 5.6a3.4 3.4 0 0 1 0 4.8M12.9 3.8a6 6 0 0 1 0 8.4" '
            'fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" />'
            "</svg></span>"
            f'<span class="photo-pin-text" lang="{esc(active_target)}"{target_dir_attr}>'
            f"{esc(label)}</span>"
            "</span></button>"
        )
    pins_html = "\n                ".join(pins_parts)

    active_target_word = target_labels[active_idx]
    active_reading = target_readings[active_idx] if target_readings else ""
    active_source_word = source_labels[active_idx]
    reading_btn_hidden = "" if target_readings else " hidden"
    dock_reading_hidden = "" if active_reading else " hidden"
    hint_key = "photoVisionHintScript" if target_readings else "photoVisionHint"
    hint_text = ui.get(hint_key, EN_DEFAULT_UI[hint_key])

    return f"""      <section class="photo-vision shell" id="photo-vision" aria-labelledby="photo-vision-title">
        <div class="photo-vision-stage-wrap" id="photo-vision-demo" dir="ltr">
          <div class="script-tabs photo-vision-tabs" role="group" aria-label="Sample photo language">
            {tabs_html}
          </div>
          <div class="photo-viewer">
            <div class="photo-viewer-bar">
              <div class="photo-viewer-sender">
                <span class="avatar avatar-m" aria-hidden="true">M</span>
                <span class="photo-viewer-meta">
                  <strong>Maya</strong>
                  <span>2:08 PM</span>
                </span>
              </div>
              <div class="photo-viewer-actions">
                <button
                  type="button"
                  class="photo-viewer-pill photo-viewer-reading"
                  id="photo-vision-reading-toggle"
                  aria-pressed="false"{reading_btn_hidden}
                >
                  <span class="pv-pill-glyph" aria-hidden="true">Aa</span>
                  <span data-i18n="photoVisionReadingBtn">{esc(ui.get("photoVisionReadingBtn", EN_DEFAULT_UI["photoVisionReadingBtn"]))}</span>
                </button>
                <button
                  type="button"
                  class="photo-viewer-pill photo-viewer-labels is-on"
                  id="photo-vision-toggle"
                  aria-pressed="true"
                >
                  <svg class="pv-icon" viewBox="0 0 20 20" aria-hidden="true" focusable="false">
                    <path
                      d="M10.8 2.6H4.6a2 2 0 0 0-2 2v6.2a2 2 0 0 0 .59 1.41l5.6 5.6a2 2 0 0 0 2.82 0l5.2-5.2a2 2 0 0 0 0-2.82l-5.6-5.6a2 2 0 0 0-1.41-.59Z"
                      fill="none"
                      stroke="currentColor"
                      stroke-width="1.7"
                      stroke-linejoin="round"
                    />
                    <circle cx="6.75" cy="6.75" r="1.25" fill="currentColor" />
                  </svg>
                  <span data-i18n="photoVisionLabelsBtn">{esc(ui.get("photoVisionLabelsBtn", EN_DEFAULT_UI["photoVisionLabelsBtn"]))}</span>
                </button>
              </div>
            </div>
            <div class="photo-canvas" id="photo-vision-canvas" data-labels-on="true">
              <img
                class="photo-canvas-img"
                src="/assets/photo-vision-demo.webp?v=000000000000"
                alt="Sunlit wooden café table with a potted plant, cup of latte coffee, sliced sourdough bread, bowl of oranges, and an open book"
                width="960"
                height="720"
                loading="lazy"
                decoding="async"
              />
              <div class="photo-boxes" aria-hidden="true">
                {boxes_html}
              </div>
              <div class="photo-pins" role="group" aria-label="Detected objects in photo">
                {pins_html}
              </div>
              <div class="photo-peek-card" id="photo-vision-peek" hidden aria-live="polite">
                <span class="photo-peek-badge" data-i18n="originalBadge">{esc(ui.get("originalBadge", EN_DEFAULT_UI["originalBadge"]))}</span>
                <strong class="photo-peek-target" id="photo-peek-target"></strong>
                <span class="photo-peek-reading" id="photo-peek-reading" hidden></span>
                <span class="photo-peek-gloss" id="photo-peek-gloss"></span>
              </div>
            </div>
            <div class="photo-viewer-dock">
              <button
                type="button"
                class="photo-dock-main"
                id="photo-vision-speak"
                aria-label="Listen to {esc(active_target_word)}"
              >
                <span class="photo-dock-icon" aria-hidden="true">
                  <svg viewBox="0 0 16 16" focusable="false">
                    <path d="M2.5 6.2h2.7l3.3-2.8v9.2L5.2 9.8H2.5V6.2Z" fill="currentColor" />
                    <path
                      d="M11 5.6a3.4 3.4 0 0 1 0 4.8M12.9 3.8a6 6 0 0 1 0 8.4"
                      fill="none"
                      stroke="currentColor"
                      stroke-width="1.5"
                      stroke-linecap="round"
                    />
                  </svg>
                </span>
                <span class="photo-dock-words">
                  <strong class="photo-dock-target" id="photo-dock-target" lang="{esc(active_target)}"{target_dir_attr}>{esc(active_target_word)}</strong>
                  <span class="photo-dock-reading" id="photo-dock-reading"{dock_reading_hidden}>{esc(active_reading)}</span>
                  <span class="photo-dock-sep" aria-hidden="true">·</span>
                  <span class="photo-dock-gloss" id="photo-dock-gloss" lang="{esc(source_code)}"{source_dir_attr}>{esc(active_source_word)}</span>
                </span>
              </button>
              <span class="photo-dock-privacy" data-i18n="photoVisionPrivatePill">{esc(ui.get("photoVisionPrivatePill", EN_DEFAULT_UI["photoVisionPrivatePill"]))}</span>
            </div>
          </div>
          <div class="photo-vision-foot">
            <span class="gesture-hint" id="photo-vision-hint" data-i18n="{hint_key}">{esc(hint_text)}</span>
            <p class="audio-feedback" id="photo-vision-feedback" role="status" aria-live="polite"></p>
          </div>
        </div>
        <div class="photo-vision-copy">
          <h2 id="photo-vision-title" data-i18n="photoVisionTitle">{esc(ui.get("photoVisionTitle", EN_DEFAULT_UI["photoVisionTitle"]))}</h2>
          <p data-i18n="photoVisionBody">{esc(ui.get("photoVisionBody", EN_DEFAULT_UI["photoVisionBody"]))}</p>
          <p class="readings-detail" data-i18n="photoVisionDetail">{esc(ui.get("photoVisionDetail", EN_DEFAULT_UI["photoVisionDetail"]))}</p>
        </div>
      </section>"""


def _source_option_label(src):
    native = src["nativeName"]
    name = src["name"]
    return native if native.lower() == name.lower() else f"{native} ({name})"


def render_header_pair(
    known_code,
    target_code,
    from_label="Language you already speak",
    to_label="Language you are learning",
    ui_code="en",
):
    role_from, role_to = ROLE_LABELS.get(ui_code, ROLE_LABELS["en"])
    from_opts = [
        f'<option value="english"{" selected" if known_code == "en" else ""}>English</option>'
    ]
    for src in EN_SOURCES:
        sel = " selected" if src["code"] == known_code else ""
        from_opts.append(
            f'<option value="{esc(src["slug"])}"{sel}>{esc(_source_option_label(src))}</option>'
        )
    to_opts = []
    for lang in DATA:
        sel = " selected" if lang["code"] == target_code else ""
        to_opts.append(
            f'<option value="{esc(lang["slug"])}" data-code="{esc(lang["code"])}"{sel}>'
            f"{esc(lang['name'])}</option>"
        )
    return (
        '<div class="lang-pair" role="group" aria-label="Language pair">\n'
        '          <form class="lang-picker lang-picker--from" action="/learn/english/" method="get">\n'
        f'            <label class="picker-kicker" for="source-language-select" data-i18n="roleFrom">{esc(role_from)}</label>\n'
        '            <span class="select-wrap">\n'
        f'              <select id="source-language-select" name="from" aria-label="{esc(from_label)}">\n'
        f"                {' '.join(from_opts)}\n"
        "              </select>\n"
        '              <span class="lang-picker-chevron" aria-hidden="true">▾</span>\n'
        "            </span>\n"
        "          </form>\n"
        '          <form class="lang-picker lang-picker--to" action="/learn/" method="get">\n'
        f'            <label class="picker-kicker" for="header-language-select" data-i18n="roleTo">{esc(role_to)}</label>\n'
        '            <span class="select-wrap">\n'
        f'              <select id="header-language-select" name="lang" aria-label="{esc(to_label)}">\n'
        f"                {' '.join(to_opts)}\n"
        "              </select>\n"
        '              <span class="lang-picker-chevron" aria-hidden="true">▾</span>\n'
        "            </span>\n"
        "          </form>\n"
        "        </div>"
    )


def first_sentence(text):
    """Extract the opening sentence for localized platform descriptions."""
    match = re.match(r"(.+?[.。।۔])(?:\s|$)", text)
    if match:
        return match.group(1)
    # Thai uses spaces rather than periods between clauses.
    return text.split(" พิมพ์")[0]


def any_app_available():
    """Return True when at least one mobile store listing is live."""
    return IOS_AVAILABLE or ANDROID_AVAILABLE


def availability_ui(code):
    """Return store-availability copy keyed by IOS_AVAILABLE and ANDROID_AVAILABLE."""
    cta_coming, cta_live, title_coming, title_live, ios_live, android_live = (
        AVAILABILITY_UI.get(code, AVAILABILITY_UI["en"])
    )
    if IOS_AVAILABLE and ANDROID_AVAILABLE:
        download_title = title_live
    elif ANDROID_AVAILABLE:
        download_title = ANDROID_ONLY_TITLE.get(code, ANDROID_ONLY_TITLE["en"])
    elif IOS_AVAILABLE:
        download_title = title_live
    else:
        download_title = title_coming
    return {
        "cta": cta_live if any_app_available() else cta_coming,
        "downloadTitle": download_title,
        "iosMeta": ios_live if IOS_AVAILABLE else f"App Store · {cta_coming}",
        "androidMeta": android_live
        if ANDROID_AVAILABLE
        else f"Google Play · {cta_coming}",
    }


def render_platform_symbols():
    """Return inline SVG symbols for Apple iOS and Android icons."""
    return (
        '      <symbol id="i-ios" viewBox="0 0 24 24">\n'
        '        <path fill="currentColor" d="M16.365 1.43c0 1.14-.493 2.27-1.177 3.08-.744.9-1.99 1.57-2.987 1.57-.12 0-.23-.02-.3-.03-.01-.06-.04-.22-.04-.39 0-1.15.572-2.27 1.206-2.98.804-.94 2.142-1.64 3.248-1.68.03.13.05.28.05.43zm4.565 15.71c-.03.07-.463 1.58-1.518 3.12-.945 1.34-1.94 2.71-3.43 2.71-1.517 0-1.9-.88-3.63-.88-1.698 0-2.302.91-3.67.91-1.377 0-2.332-1.26-3.428-2.8-1.287-1.82-2.323-4.63-2.323-7.28 0-4.28 2.797-6.55 5.552-6.55 1.448 0 2.675.95 3.6.95.865 0 2.222-1.01 3.902-1.01.613 0 2.886.06 4.374 2.19-.13.09-2.383 1.37-2.383 4.19 0 3.26 2.854 4.42 2.955 4.45z" />\n'
        "      </symbol>\n"
        '      <symbol id="i-android" viewBox="0 0 24 24">\n'
        '        <path fill="currentColor" fill-rule="evenodd" d="M6.95 6.45a.7.7 0 0 1 1.2-.7l1.7 2.95a9.2 9.2 0 0 1 4.3 0l1.7-2.95a.7.7 0 0 1 1.2.7l-1.7 2.93A9.2 9.2 0 0 1 21 18c0 .83-.67 1.5-1.5 1.5h-15C3.67 19.5 3 18.83 3 18a9.2 9.2 0 0 1 5.65-8.62L6.95 6.45zM8.5 14.5a1.1 1.1 0 1 0 0 2.2 1.1 1.1 0 0 0 0-2.2zm7 0a1.1 1.1 0 1 0 0 2.2 1.1 1.1 0 0 0 0-2.2z" />\n'
        "      </symbol>\n"
    )


def is_waitlist_mode():
    """Return True when the pre-launch mailing list signup is active."""
    return (not any_app_available()) and WAITLIST_OPEN


def render_hero_cta(cta_label):
    """Render the hero CTA button pointing to the waitlist or platform availability section."""
    target = "#waitlist" if is_waitlist_mode() else "#download"
    if ANDROID_AVAILABLE and not IOS_AVAILABLE:
        icons = '<svg class="ui-icon" focusable="false"><use href="#i-android" /></svg>'
    elif IOS_AVAILABLE and not ANDROID_AVAILABLE:
        icons = '<svg class="ui-icon" focusable="false"><use href="#i-ios" /></svg>'
    else:
        icons = (
            '<svg class="ui-icon" focusable="false"><use href="#i-ios" /></svg>'
            '<svg class="ui-icon" focusable="false"><use href="#i-android" /></svg>'
        )
    return (
        f'          <a class="cta hero-cta" href="{target}"\n'
        f'            ><span class="cta-platforms" aria-hidden="true">{icons}</span\n'
        f'            ><span data-i18n="cta">{esc(cta_label)}</span>\n'
        '            <svg class="ui-icon" aria-hidden="true" focusable="false">\n'
        '              <use href="#i-arrow-right" /></svg\n'
        "          ></a>"
    )


def render_platform_card(platform_id, name, meta_key, meta_text, store_url, live):
    """Render a static coming-soon card or live store link depending on platform availability."""
    inner = (
        f'          <span class="platform-icon" aria-hidden="true">\n'
        f'            <svg class="ui-icon" focusable="false"><use href="#i-{platform_id}" /></svg>\n'
        f"          </span>\n"
        f'          <div class="platform-copy">\n'
        f'            <strong class="platform-name">{esc(name)}</strong>\n'
        f'            <span class="platform-meta" data-i18n="{meta_key}">{esc(meta_text)}</span>\n'
        f"          </div>"
    )
    if live:
        return (
            f'          <a class="platform-card platform-card--live" data-store-platform="{esc(platform_id)}" href="{esc(store_url)}" target="_blank" rel="noopener noreferrer">\n'
            f"{inner}\n"
            f'            <svg class="ui-icon platform-arrow" aria-hidden="true" focusable="false"><use href="#i-arrow-right" /></svg>\n'
            f"          </a>"
        )
    return f'          <div class="platform-card">\n{inner}\n          </div>'


def render_download_section(download_title, download_intro, ios_meta, android_meta):
    """Render the iOS & Android availability section toggled per platform."""
    available = "true" if any_app_available() else "false"
    ios_card = render_platform_card(
        "ios", "iOS", "iosMeta", ios_meta, IOS_STORE_URL, IOS_AVAILABLE
    )
    android_card = render_platform_card(
        "android",
        "Android",
        "androidMeta",
        android_meta,
        ANDROID_STORE_URL,
        ANDROID_AVAILABLE,
    )
    cards = (
        (android_card, ios_card)
        if (ANDROID_AVAILABLE and not IOS_AVAILABLE)
        else (ios_card, android_card)
    )
    return (
        f'      <section class="download shell" id="download" aria-labelledby="download-title" data-available="{available}">\n'
        f'        <div class="download-intro">\n'
        f'          <h2 id="download-title" data-i18n="downloadTitle">{esc(download_title)}</h2>\n'
        f'          <p data-i18n="downloadIntro">{esc(download_intro)}</p>\n'
        f"        </div>\n"
        f'        <div class="platform-grid">\n'
        f"{cards[0]}\n"
        f"{cards[1]}\n"
        f"        </div>\n"
        f"      </section>"
    )


def render_waitlist_section(
    *,
    waitlist_title,
    waitlist_intro,
    ios_meta,
    android_meta,
    email_label,
    consent,
    submit_label,
    waitlist_privacy,
    landing_path="/",
):
    """Render the pre-launch mailing list signup with iOS & Android coming-soon badges."""
    ios_card = render_platform_card(
        "ios", "iOS", "iosMeta", ios_meta, IOS_STORE_URL, IOS_AVAILABLE
    )
    android_card = render_platform_card(
        "android",
        "Android",
        "androidMeta",
        android_meta,
        ANDROID_STORE_URL,
        ANDROID_AVAILABLE,
    )
    return (
        '      <section class="waitlist shell" id="waitlist" aria-labelledby="waitlist-title">\n'
        '        <div class="waitlist-intro">\n'
        f'          <h2 id="waitlist-title" data-i18n="waitlistTitle">{esc(waitlist_title)}</h2>\n'
        f'          <p data-i18n="waitlistIntro">{esc(waitlist_intro)}</p>\n'
        '          <div class="platform-grid platform-grid--compact">\n'
        f"{ios_card}\n"
        f"{android_card}\n"
        "          </div>\n"
        "        </div>\n"
        '        <form class="waitlist-form" id="waitlist-form" action="/api/waitlist" method="post">\n'
        f'          <label for="waitlist-email" data-i18n="emailLabel">{esc(email_label)}</label>\n'
        "          <input\n"
        '            id="waitlist-email"\n'
        '            name="email"\n'
        '            type="email"\n'
        '            autocomplete="email"\n'
        '            inputmode="email"\n'
        '            maxlength="254"\n'
        "            required\n"
        "          />\n"
        '          <label class="waitlist-consent"\n'
        '            ><input id="waitlist-consent" name="consent" type="checkbox" value="yes" required />\n'
        f'            <span data-i18n="consent">{esc(consent)}</span></label\n'
        "          >\n"
        f'          <input type="hidden" name="landing_path" value="{esc(landing_path)}" />\n'
        '          <input type="hidden" name="referrer" value="" />\n'
        '          <input type="hidden" name="utm_source" value="" />\n'
        '          <input type="hidden" name="utm_medium" value="" />\n'
        '          <input type="hidden" name="utm_campaign" value="" />\n'
        '          <input type="hidden" name="utm_content" value="" />\n'
        '          <input type="hidden" name="utm_term" value="" />\n'
        '          <div class="waitlist-hp" aria-hidden="true"\n'
        "            ><label\n"
        "              >Leave this field empty\n"
        '              <input name="website" type="text" tabindex="-1" autocomplete="off" /></label\n'
        "          ></div>\n"
        f'          <button type="submit" data-i18n="submit">{esc(submit_label)}</button>\n'
        f'          <p class="waitlist-privacy" data-i18n-html="waitlistPrivacy">{waitlist_privacy}</p>\n'
        '          <p class="waitlist-status" id="waitlist-status" role="status" aria-live="polite"></p>\n'
        "        </form>\n"
        "      </section>"
    )


def render_cta_section(
    *,
    download_title,
    download_intro,
    waitlist_title,
    waitlist_intro,
    ios_meta,
    android_meta,
    email_label,
    consent,
    submit_label,
    waitlist_privacy,
    landing_path="/",
):
    """Render either the launch mailing list or the store-availability section."""
    if is_waitlist_mode():
        return render_waitlist_section(
            waitlist_title=waitlist_title,
            waitlist_intro=waitlist_intro,
            ios_meta=ios_meta,
            android_meta=android_meta,
            email_label=email_label,
            consent=consent,
            submit_label=submit_label,
            waitlist_privacy=waitlist_privacy,
            landing_path=landing_path,
        )
    return render_download_section(
        download_title, download_intro, ios_meta, android_meta
    )


EN_DEFAULT_UI = {
    "htmlLang": "en",
    "rtlUI": False,
    "roleFrom": ROLE_LABELS["en"][0],
    "roleTo": ROLE_LABELS["en"][1],
    "fromSelectLabel": "Language you already speak",
    "toSelectLabel": "Language you are learning",
    "skip": "Skip to content",
    "navJoin": "Join the launch list"
    if is_waitlist_mode()
    else availability_ui("en")["cta"],
    "cta": "Join the launch list"
    if is_waitlist_mode()
    else availability_ui("en")["cta"],
    "downloadTitle": availability_ui("en")["downloadTitle"],
    "iosMeta": availability_ui("en")["iosMeta"],
    "androidMeta": availability_ui("en")["androidMeta"],
    "headlineRoot": "Fluency with friends.",
    "headlineTpl": "Learn {target} as you chat.",
    "leadRoot": (
        "Learn a language for free in your everyday chats. Write in your own language — your phone "
        "translates and reads it aloud."
    ),
    "leadTpl": (
        "Learn {target} with friends, for free. Write in your own language — your phone "
        "translates the chat into {target} on your device and reads it aloud."
    ),
    "waitlistIntroRoot": "Join the launch list for iPhone and Android. Learn a language with friends, for free.",
    "waitlistIntroTpl": "Join the launch list for iPhone and Android. Learn {target} with friends, for free.",
    "downloadIntroRoot": "Learn a language with friends, for free.",
    "downloadIntroTpl": "Learn {target} with friends, for free.",
    "auntie": "Auntie",
    "friday": "Friday",
    "shallowName": "Shallow",
    "deepName": "Deep",
    "pause": "Pause animation",
    "resume": "Resume animation",
    "pauseAudio": "Pause audio",
    "typing": "Auntie is typing",
    "listenHint": "Listen",
    "draftWord": "Message",
    "immersionTitle": "Two ways to read every message.",
    "immersionLead": (
        "Switch between Shallow and Deep right in the chat header without losing your place or "
        "your draft."
    ),
    "shallowHeading": "Shallow Immersion",
    "shallowDescTpl": (
        "Introduces at most one new {target} word per message while keeping the rest familiar, "
        "and repeats words you’ve already seen."
    ),
    "deepHeading": "Deep Immersion",
    "deepDescTpl": (
        "Read the whole message in {target}. Press and hold any bubble in the app to check "
        "the exact original wording."
    ),
    "seeOriginal": "See what Auntie wrote",
    "hearWord": "Hear the word",
    "hearSentence": "Hear the sentence",
    "originalBadge": "Original",
    "playingBadge": "Playing",
    "gestureRoman": "Tap bubble to hear · Hold chat for original",
    "gestureScript": "Tap bubble to hear · 2× tap for script · Hold chat for original",
    "readingHint": "2× tap chat for reading guide · Hold for original",
    "unavailableVoiceTpl": "Browser speech is unavailable for {target} here — Vipi speaks all 55 languages locally on your phone (try Spanish here).",
    "hearNoteEn": "Tap any message in the app to hear English spoken locally on your phone.",
    "hearNoteDeepEn": (
        "On iPhone and Android, Vipi speaks English aloud locally without sending audio to a "
        "translation server."
    ),
    "hearNoteTpl": "Tap any message in the app to hear {target} spoken locally.",
    "hearNoteSample": "Hear Spanish sample",
    "hearNoteDeepTpl": (
        "On iPhone and Android, Vipi speaks {target} aloud on your phone without sending audio to a "
        "translation server."
    ),
    "readingsTitle": "Read any script with double-tap reading guides.",
    "readingsBody": (
        "Learning a language with another writing system? Double-tap a message in Vipi to "
        "switch between the native script and a Latin reading guide right inside the bubble, "
        "generated locally on your phone."
    ),
    "readingsDetail": (
        "Built-in reading guides support Japanese (Romaji), Chinese (Pinyin with tone marks), "
        "Korean (Romanization), Arabic, Cyrillic (Russian, Ukrainian, Bulgarian, Belarusian, "
        "Macedonian), Greek, Devanagari (Hindi, Marathi), Bengali, Gujarati, Georgian, Kannada, "
        "Tamil, and Telugu."
    ),
    "showGuide": "Show reading guide",
    "showScriptTpl": "Show {lang} script",
    **_photo_vision_ui_dict("en"),
    "featuresTitle": "Everything you expect from everyday chat.",
    "featuresLead": (
        "Streaks, group chats, quoted replies, emoji reactions, link previews, photos, videos, "
        "and voice notes, built around real conversations with friends."
    ),
    "feat1Title": "Daily streaks & per-chat languages",
    "feat1Body": (
        "A streak day counts once you and a friend each send a message. Switch your practice "
        "language in the Chats bar or set a different language per conversation."
    ),
    "feat2Title": "Group chats, replies & reactions",
    "feat2Body": (
        "Start a group from Chats and invite friends. Every message shows who sent it and "
        "supports quoted replies, emoji reactions, HTTPS link previews, and shared group "
        "streaks."
    ),
    "feat3Title": "Photos, video & voice notes",
    "feat3Body": (
        "Send photos or videos with the camera button, or hold the microphone to record a "
        "voice note. Media opens full-screen and is encrypted before leaving your phone."
    ),
    "privacyTitle": "Encrypted with the Signal Protocol. It stays between you.",
    "privacyBody": (
        "Messages, photos, videos, and voice notes are encrypted end to end on your phone using "
        'the <a href="https://signal.org/docs/">Signal Protocol</a> before reaching Vipi’s '
        "relay. The relay cannot read your conversations."
    ),
    "privacyBullets": [
        (
            "<strong>On-device translation &amp; speech:</strong> Translations, reading guides, "
            "and local voices run on your phone so messages never go to a cloud translator."
        ),
        (
            "<strong>No address-book upload:</strong> Connect by username or personal invite link. "
            "Picking a friend from contacts stays on your device."
        ),
        (
            "<strong>Zero-body push &amp; local backups:</strong> Push alerts carry no names or "
            "message text, and you can export password-protected encrypted history backups "
            "locally."
        ),
        OPEN_SOURCE_COPY["en"][0],
    ],
    "privacyLink": "Read the Vipi privacy notice",
    "sourceLink": OPEN_SOURCE_COPY["en"][1],
    "securityHead": "Auntie · Security number",
    "verified": "✓ Verified",
    "securityNote": (
        "Compare all 12 groups in person or over a trusted call to confirm your encryption "
        "keys match."
    ),
    "zuckerFree": (
        "<strong>Certified Zucker Free.</strong> No advertising pixels, no behavioral "
        "profiling, and no third-party analytics cookies."
    ),
    "langHeadingRoot": "All 55 languages you can learn",
    "langIntroRoot": (
        "Choose any language to see how everyday chats work on Vipi. "
        "Availability depends on your phone and the language you write in; some languages "
        "and voices need a download."
    ),
    "langHeadingHub": "Or learn any of 55 other languages",
    "langIntroHub": (
        "Vipi works both ways. Every account can practice English from 58 familiar languages "
        "or switch to learn any of these 55 languages anytime."
    ),
    "langHeadingTpl": "Practice {target}, or any of 55 languages",
    "langIntroTpl": (
        "Showing {target}. Every Vipi account can switch between all 55 supported "
        "languages anytime, or set a different language per chat — choose any language "
        "to explore it."
    ),
    "englishCalloutHead": "Learning English? Practice from any of 58 native languages",
    "englishCalloutLink": "Open the English hub",
    "fromTitle": "Learn English from 58 languages",
    "fromIntro": (
        "Choose the language you already speak to read this page in your language and "
        "see English chats translated for you."
    ),
    "otherLangsCta": "Learning another language?",
    "otherLangsAll": "All 55 target languages",
    "inspirationTitle": "What inspired Vipi",
    "inspirationP1": (
        "Research on second-language acquisition finds that people pick up vocabulary naturally "
        "when they read or listen for meaning and encounter the same words repeatedly in context. "
        "Everyday chats with the same friends and family give you that repetition without extra "
        "study sessions."
    ),
    "inspirationP2": (
        "Vipi also draws on Doug Engelbart’s 1962 idea of augmenting human intellect: software "
        "that assists you while you’re in the middle of a real task, rather than pulling you out "
        "into separate exercises."
    ),
    "inspirationP3": NAME_ORIGIN_COPY["en"],
    "waitlistTitle": "Get an email when Vipi launches",
    "emailLabel": "Email",
    "consent": "Send me the launch email and early-access details. Unsubscribe anytime.",
    "submit": "Email me at launch",
    "waitlistPrivacy": (
        "Your email is only for Vipi launch updates. We record the page and campaign source, "
        'with no advertising pixels or analytics cookies. <a href="/website-privacy.html">'
        "Website privacy</a>."
    ),
    "savingBtn": "Saving…",
    "savingStatus": "Saving your email…",
    "savedBtn": "You’re in",
    "savedStatus": "You’re in. We’ll email you when Vipi opens on iPhone and Android.",
    "errUnavailable": "Email signup is temporarily unavailable. Try again.",
    "errNetwork": "Couldn’t save your email. Check your connection and try again.",
    "footerHelp": "Help",
    "footerAppPrivacy": "App privacy",
    "footerWebPrivacy": "Website privacy",
    "footerTerms": "Terms",
    "footerSource": OPEN_SOURCE_COPY["en"][2],
    "footerDelete": "Delete account",
}


def render_demo_figure(
    *,
    auntie_label,
    shallow_label,
    friday_label,
    draft_word,
    turns_html,
    is_hero=True,
):
    figure_class = "conversation-example" if is_hero else "languages-preview-card"
    figure_attrs = (
        'aria-label="Example conversation with Auntie"'
        if is_hero
        else 'dir="ltr" aria-label="Live conversation preview"'
    )
    scene_html = (
        """          <div class="conversation-scene">
            <picture
              ><source media="(max-width: 50rem)" srcset="/assets/friends-430.webp?v=000000000000" /><img
                class="friends-art"
                src="/assets/friends-760.webp?v=000000000000"
                alt=""
                width="760"
                height="507"
                fetchpriority="high"
                decoding="async"
            /></picture>
          </div>
"""
        if is_hero
        else ""
    )
    section_attr = 'id="conversation"' if is_hero else 'data-demo-instance="languages"'
    title_id = "chat-title" if is_hero else "languages-chat-title"
    mode_toggle_attr = 'id="mode-toggle"' if is_hero else ""
    mode_name_attr = (
        'id="mode-name" class="demo-mode-name"' if is_hero else 'class="demo-mode-name"'
    )
    history_attr = 'id="history"' if is_hero else ""
    draft_attr = (
        'id="draft-words" class="demo-draft-words"'
        if is_hero
        else 'class="demo-draft-words"'
    )
    return f"""        <figure class="{figure_class}" {figure_attrs}>
{scene_html}          <div class="conversation-panel" dir="ltr"
            ><section class="native-demo" {section_attr} aria-labelledby="{title_id}">
              <header class="native-bar"
                ><span class="avatar" aria-hidden="true">A</span
                ><p class="chat-title" id="{title_id}" data-i18n="auntie">{esc(auntie_label)}</p>
                <div class="mode-pill" {mode_toggle_attr}
                  ><svg viewBox="0 0 24 24" aria-hidden="true" class="wave">
                    <path
                      d="M2 7q2-3 5 0t5 0 5 0 5 0M2 12q2-3 5 0t5 0 5 0 5 0M2 17q2-3 5 0t5 0 5 0 5 0"
                    /></svg
                  ><svg viewBox="0 0 24 24" aria-hidden="true" class="anchor">
                    <circle cx="12" cy="4" r="2" />
                    <path
                      d="M12 6v15M8 10h8M3 14q1 7 9 7t9-7m-18 0-1 4m1-4 4 2m14-2 1 4m-1-4-4 2"
                    /></svg
                  ><span {mode_name_attr}>{esc(shallow_label)}</span
                  ><svg class="gesture" viewBox="0 0 68 76" aria-hidden="true" focusable="false">
                    <circle
                      class="touch-ring"
                      cx="17"
                      cy="14"
                      r="11"
                      fill="none"
                      stroke="#853656"
                      stroke-width="2.2"
                    />
                    <g
                      transform="rotate(-21 22 30)"
                      stroke="#43233c"
                      stroke-width="2.7"
                      stroke-linejoin="round"
                    >
                      <path
                        d="M20 55 13 39q-2-6 2-7 3-1 5 3l4 6-2-26q0-5 4-5 4 0 4 5l2 19 2-5q2-4 6-2l3 5q1-6 6-5l4 5q2-4 5-2 4 1 4 8l-1 13q-1 7-4 12l-2 6-27-1-1-7z"
                        fill="#fff0cd"
                      />
                      <path d="m27 66 28 2-1 5-27-2z" fill="#eb9c86" />
                    </g></svg></div
              ></header>
              <div class="native-history" {history_attr}>
                <span class="chat-date">{esc(friday_label)}</span>
{turns_html}
              </div>
              <div class="compose-area" aria-hidden="true"
                ><div class="demo-composer"
                  ><span {draft_attr}>{esc(draft_word)}</span
                  ><span class="native-send"
                    ><svg viewBox="0 0 24 24"><path d="M12 20V4m-8 8 8-8 8 8" /></svg></span></div
              ></div> </section
          ></div>
        </figure>"""


def render_target_page(active_lang, is_root=False):
    ui = EN_DEFAULT_UI
    code = active_lang["code"]
    name = active_lang["name"]
    slug = active_lang["slug"]
    rtl = active_lang["rtl"]
    dir_attr = ' dir="rtl"' if rtl else ""
    is_english_hub = (not is_root) and code == "en"

    if is_root:
        title = "Vipi — Fluency with friends."
        desc = (
            "Learn a language in your everyday chats. Vipi encrypts your messages end to end "
            "with the Signal Protocol and translates and reads them aloud on your phone."
        )
        canonical = "https://mambovipi.app/"
        landing_path = "/"
        headline = "Fluency with friends."
        lead = (
            "Learn a language for free in your everyday chats. Write in your own language — your phone "
            "translates and reads it aloud."
        )
        waitlist_intro = "Join the launch list for iPhone and Android. Learn a language with friends, for free."
        download_intro = "Learn a language with friends, for free."
        lang_heading = "All 55 languages you can learn"
        lang_intro = (
            "Choose any language to see how everyday chats work on Vipi. "
            "Availability depends on your phone and the language you write in; some languages "
            "and voices need a download."
        )
    elif is_english_hub:
        title = "Vipi — Learn English from any of 58 languages as you chat."
        desc = (
            "Learn English in your everyday chats from Spanish, French, Portuguese, Japanese, "
            "Arabic, Korean, Chinese, Hindi, Swahili, or any of 58 supported native languages."
        )
        canonical = "https://mambovipi.app/learn/english/"
        landing_path = "/learn/english/"
        headline = "Learn English as you chat."
        lead = (
            "Learn English with friends, for free. Write in the language you already speak — your "
            "phone translates the chat into English on your device and reads it aloud."
        )
        waitlist_intro = "Join the launch list for iPhone and Android. Learn English with friends, for free."
        download_intro = "Learn English with friends, for free."
        lang_heading = "Or learn any of 55 other languages"
        lang_intro = (
            "Vipi works both ways. Every account can practice English from 58 familiar languages "
            "or switch to learn any of these 55 languages anytime."
        )
    else:
        title = f"Vipi — Learn {name} as you chat."
        desc = (
            f"Practice {name} in your everyday chats with friends and family. Vipi encrypts "
            f"messages end to end with the Signal Protocol and translates {name} on your phone."
        )
        canonical = f"https://mambovipi.app/learn/{slug}/"
        landing_path = f"/learn/{slug}/"
        headline = f"Learn {name} as you chat."
        lead = (
            f"Learn {name} with friends, for free. Write in your own language — your phone "
            f"translates the chat into {name} on your device and reads it aloud."
        )
        waitlist_intro = f"Join the launch list for iPhone and Android. Learn {name} with friends, for free."
        download_intro = f"Learn {name} with friends, for free."
        lang_heading = f"Practice {name}, or any of 55 languages"
        lang_intro = (
            f"Showing {name}. Every Vipi account can switch between all 55 supported "
            f"languages anytime, or set a different language per chat — choose any language "
            f"to explore it."
        )

    known_code = "es" if is_english_hub else "en"
    header_pair_html = render_header_pair(known_code, code)

    t0, t1, t2 = (
        active_lang["thread"][0],
        active_lang["thread"][1],
        active_lang["thread"][2],
    )
    bread = active_lang["thread"][4]
    wr = WORD_READINGS.get(code)
    bread_shallow = (
        [bread["shallow"][0], wr[4], bread["shallow"][2]] if wr else bread["shallow"]
    )
    shallow_html = render_shallow_html(
        bread_shallow, "en" if wr else code, False if wr else rtl
    )
    deep_has_reading = bool(bread.get("reading"))
    deep_initial_text = bread["reading"] if deep_has_reading else bread["deep"]
    deep_initial_lang = "en" if deep_has_reading else code
    deep_initial_dir = ' dir="ltr"' if (deep_has_reading or not rtl) else ' dir="rtl"'
    shallow_hint = (
        "Tap bubble to hear · 2× tap for script · Hold chat for original"
        if wr
        else "Tap bubble to hear · Hold chat for original"
    )
    deep_hint = (
        "Tap bubble to hear · 2× tap for script · Hold chat for original"
        if deep_has_reading
        else "Tap bubble to hear · Hold chat for original"
    )

    tabs_html, first_script_lang, first_script_turn, first_script_dir = (
        render_reading_tabs(code)
    )

    lang_links = []
    for lang in DATA:
        current_attr = (
            ' aria-current="page"' if (not is_root and lang["code"] == code) else ""
        )
        lang_links.append(
            f'<li data-language="{esc(lang["code"])}">'
            f'<a href="/learn/{esc(lang["slug"])}/"{current_attr}>{esc(lang["name"])}</a></li>'
        )
    lang_links_html = "\n          ".join(lang_links)

    s0 = [t0["shallow"][0], wr[0], t0["shallow"][2]] if wr else t0["shallow"]
    s1 = [t1["shallow"][0], wr[1], t1["shallow"][2]] if wr else t1["shallow"]
    s2 = [t2["shallow"][0], wr[2], t2["shallow"][2]] if wr else t2["shallow"]
    s_lang = "en" if wr else code
    s_rtl = False if wr else rtl
    hero_turns_html = f"""                <div class="screen-turn incoming">
                  <div class="native-bubble" data-message="check-in">
                    <span class="sr-only">Auntie wrote, </span>
                    <span class="message-text">{render_shallow_html(s0, s_lang, s_rtl)}</span>
                    <span class="stamp" aria-hidden="true">4:12 PM</span>
                  </div>
                </div>
                <div class="screen-turn outgoing">
                  <div class="native-bubble" data-message="practice-here">
                    <span class="sr-only">You wrote, </span>
                    <span class="message-text">{render_shallow_html(s1, s_lang, s_rtl)}</span>
                    <span class="stamp" aria-hidden="true"
                      >4:12 PM<span class="checks">✓✓</span></span
                    >
                  </div>
                </div>
                <div class="screen-turn incoming">
                  <div class="native-bubble" data-message="still-english">
                    <span class="sr-only">Auntie wrote, </span>
                    <span class="message-text">{render_shallow_html(s2, s_lang, s_rtl)}</span>
                    <span class="stamp" aria-hidden="true">4:13 PM</span>
                  </div>
                </div>"""
    hero_demo_html = render_demo_figure(
        auntie_label=ui["auntie"],
        shallow_label=ui["shallowName"],
        friday_label="Friday",
        draft_word=ui.get("draftWord", "Message"),
        turns_html=hero_turns_html,
        is_hero=True,
    )
    languages_preview_html = render_demo_figure(
        auntie_label=ui["auntie"],
        shallow_label=ui["shallowName"],
        friday_label="Friday",
        draft_word=ui.get("draftWord", "Message"),
        turns_html=hero_turns_html,
        is_hero=False,
    )

    # English-from-any-language block
    if is_english_hub:
        from_links_html = "\n          ".join(
            f'<li><a href="/learn/english/from/{esc(src["slug"])}/">'
            f'{esc(src["nativeName"])} <span class="en-sub">({esc(src["name"])})</span></a></li>'
            for src in EN_SOURCES
        )
        english_band = f"""      <section class="english-hub shell" id="from-languages" aria-labelledby="from-title">
        <h2 id="from-title" data-i18n="fromTitle">Learn English from 58 languages</h2>
        <p data-i18n-html="fromIntro"
          >Choose the language you already speak to open a localized English learning page and
          share its link.</p
        >
        <div class="languages-workbench">
          <ul class="language-list language-list--from" role="list">
            {from_links_html}
          </ul>
{languages_preview_html}
        </div>
      </section>"""
    else:
        featured_links = "\n          ".join(
            f'<li data-source-language="{esc(c)}"><a href="/learn/english/from/{esc(sl)}/">English from {esc(label)}</a></li>'
            for c, sl, label in FEATURED_ENGLISH_SOURCES
        )
        english_band = f"""      <div class="english-callout">
        <div class="english-callout-head">
          <h3 data-i18n="calloutHeading">Learning English? Practice from any of 58 native languages</h3>
          <a class="text-link" href="/learn/english/"
            ><span data-i18n="calloutLink">Open the English hub</span>
            <svg class="ui-icon" aria-hidden="true" focusable="false">
              <use href="#i-arrow-right" /></svg
            ></a>
        </div>
        <ul class="english-chips" role="list">
          {featured_links}
          <li><a href="/learn/english/#from-languages">All 58 source languages →</a></li>
        </ul>
      </div>"""

    target_languages_body = (
        f"""        <ul class="language-list" role="list">
          {lang_links_html}
        </ul>"""
        if is_english_hub
        else f"""        <div class="languages-workbench">
          <ul class="language-list" role="list">
            {lang_links_html}
          </ul>
{languages_preview_html}
        </div>"""
    )

    photo_caption = active_lang["photoCaption"]
    photo_reading_html = (
        f'<span class="bubble-reading">{esc(active_lang["photoReading"])}</span>'
        if active_lang.get("photoReading")
        else ""
    )

    languages_section_english_callout = "" if is_english_hub else english_band
    extra_english_section = english_band if is_english_hub else ""

    return f"""<!doctype html>
<html lang="en" data-lang="{esc(code)}" data-source="{
        esc(known_code)
    }" data-mode="target" data-route="{"root" if is_root else slug}">
  <head>
    <meta charset="utf-8" /><meta
      name="viewport"
      content="width=device-width,initial-scale=1"
    /><meta name="theme-color" content="#fff8ed" media="(prefers-color-scheme: light)" /><meta
      name="theme-color"
      content="#211921"
      media="(prefers-color-scheme: dark)"
    />
    <title>{esc(title)}</title>
    <meta name="description" content="{esc(desc)}" />{
        f'<meta name="apple-itunes-app" content="app-id={IOS_APP_ID}" />'
        if IOS_AVAILABLE
        else ""
    }
    {render_social_meta(title, desc, canonical)}
    <link rel="icon" type="image/png" href="/assets/icon.png?v=000000000000" /><link
      rel="apple-touch-icon"
      href="/assets/icon.png?v=000000000000"
    /><link
      rel="stylesheet"
      href="/style.css?v=000000000000"
    /><link
      rel="modulepreload"
      href="/demo-conversation.js?v=000000000000"
    /><link
      rel="modulepreload"
      href="/waitlist.js?v=000000000000"
    /><script type="module" src="/app.js?v=000000000000"></script>
  </head>
  <body>
    <svg class="ui-sprite" aria-hidden="true" focusable="false">
      <symbol id="i-arrow-right" viewBox="0 0 24 24">
        <path d="M4 12h16m-6-6 6 6-6 6"></path>
      </symbol>
{render_platform_symbols()}      <symbol id="i-hand" viewBox="0 0 68 76">
        <g
          transform="rotate(-21 22 30)"
          stroke="#43233c"
          stroke-width="2.7"
          stroke-linejoin="round"
        >
          <path
            d="M20 55 13 39q-2-6 2-7 3-1 5 3l4 6-2-26q0-5 4-5 4 0 4 5l2 19 2-5q2-4 6-2l3 5q1-6 6-5l4 5q2-4 5-2 4 1 4 8l-1 13q-1 7-4 12l-2 6-27-1-1-7z"
            fill="#fff0cd"
          />
          <path d="m27 66 28 2-1 5-27-2z" fill="#eb9c86" />
        </g>
      </symbol>
    </svg>

    <a class="skip" href="#main" data-i18n="skip">Skip to content</a>
    <header class="masthead shell">
      <a class="brand" href="/" aria-label="Vipi home"
        ><img src="/assets/vipi.svg?v=000000000000" alt="" width="56" height="56" decoding="async"
      /></a>
    </header>
    <main id="main">
      <section class="hero shell" aria-labelledby="headline">
        <div class="hero-copy" id="type">
          <h1 id="headline" data-i18n="headline">{esc(headline)}</h1>
          <p class="hero-lead" data-i18n="heroLead">{esc(lead)}</p>
          {header_pair_html}
        </div>
        <div class="hero-stage">
{hero_demo_html}
{render_hero_cta(EN_DEFAULT_UI["cta"])}
        </div>
      </section>

      <section class="immersion shell" id="immersion" aria-labelledby="immersion-title">
        <div class="section-intro">
          <h2 id="immersion-title" data-i18n="immersionTitle">Two ways to read every message.</h2>
          <p data-i18n="immersionLead"
            >Switch between Shallow and Deep right in the chat header without losing your place or
            your draft.</p
          >
        </div>
        <div class="mode-grid">
          <article class="mode-card shallow" id="shallow">
            <div class="mode-phone" dir="ltr">
              <div class="mode-phone-bar">
                <span class="avatar" aria-hidden="true">A</span>
                <span class="mode-phone-name" data-i18n="auntie">Auntie</span>
                <span class="mode-badge"
                  ><svg viewBox="0 0 24 24" aria-hidden="true">
                    <path
                      d="M2 7q2-3 5 0t5 0 5 0 5 0M2 12q2-3 5 0t5 0 5 0 5 0M2 17q2-3 5 0t5 0 5 0 5 0"
                    /></svg
                  ><span data-i18n="shallowName">Shallow</span></span
                >
              </div>
              <div class="mode-phone-body">
                <div
                  class="app-bubble immersion-bubble"
                  id="shallow-bubble"
                  data-immersion-bubble="shallow"
                  tabindex="0"
                  role="button"
                  aria-label="Tap to hear the practiced word, press and hold for original wording"
                >
                  <span class="bubble-copy" data-preview="bread-shallow">{
        shallow_html
    }</span>
                  <span class="stamp" aria-hidden="true"
                    ><span class="bubble-state-badge" data-bubble-state hidden></span>4:14 PM</span
                  >
                  {gesture_hand_svg("gesture--tap")}
                </div>
                <p class="gesture-hint" data-gesture-hint="shallow">{
        esc(shallow_hint)
    }</p>
                <p class="audio-feedback" data-bubble-feedback="shallow" role="status" aria-live="polite"></p>
              </div>
            </div>
            <h3 data-i18n="shallowHeading">Shallow Immersion</h3>
            <p data-i18n="shallowDesc"
              >Introduces at most one new {
        esc(name)
    } word per message while keeping the rest
              familiar, and repeats words you’ve already seen.</p
            >
          </article>
          <article class="mode-card deep" id="deep">
            <div class="mode-phone" dir="ltr">
              <div class="mode-phone-bar">
                <span class="avatar" aria-hidden="true">A</span>
                <span class="mode-phone-name" data-i18n="auntie">Auntie</span>
                <span class="mode-badge"
                  ><svg viewBox="0 0 24 24" aria-hidden="true">
                    <circle cx="12" cy="4" r="2" />
                    <path
                      d="M12 6v15M8 10h8M3 14q1 7 9 7t9-7m-18 0-1 4m1-4 4 2m14-2 1 4m-1-4-4 2"
                    /></svg
                  ><span data-i18n="deepName">Deep</span></span
                >
              </div>
              <div class="mode-phone-body">
                <div
                  class="app-bubble immersion-bubble"
                  id="deep-bubble"
                  data-immersion-bubble="deep"
                  data-preview="bread-deep-wrap"
                  tabindex="0"
                  role="button"
                  aria-label="Tap to hear the message, press and hold for original wording"
                  lang="{esc(deep_initial_lang)}"{deep_initial_dir}
                >
                  <span class="bubble-copy" data-preview="bread-deep">{
        esc(deep_initial_text)
    }</span>
                  <span class="stamp" aria-hidden="true"
                    ><span class="bubble-state-badge" data-bubble-state hidden></span>4:14 PM</span
                  >
                </div>
                {gesture_hand_svg("gesture--hold")}
                <p class="gesture-hint" data-gesture-hint="deep">{esc(deep_hint)}</p>
                <p class="audio-feedback" data-bubble-feedback="deep" role="status" aria-live="polite"></p>
              </div>
            </div>
            <h3 data-i18n="deepHeading">Deep Immersion</h3>
            <p data-i18n="deepDesc"
              >Read the whole message in {
        esc(name)
    }. Press and hold any bubble in the app to check
              the exact original wording.</p
            >
          </article>
        </div>
      </section>

      <section class="readings shell" id="readings" aria-labelledby="readings-title">
        <div class="readings-copy">
          <h2 id="readings-title" data-i18n="readingsTitle">Read any script with double-tap reading guides.</h2>
          <p data-i18n="readingsBody"
            >Learning a language with another writing system? Double-tap a message in Vipi to
            switch between the native script and a Latin reading guide right inside the bubble,
            generated locally on your phone.</p
          >
          <p class="readings-detail" data-i18n="readingsDetail"
            >Built-in reading guides support Japanese (Romaji), Chinese (Pinyin with tone marks),
            Korean (Romanization), Arabic, Cyrillic (Russian, Ukrainian, Bulgarian, Belarusian,
            Macedonian), Greek, Devanagari (Hindi, Marathi), Bengali, Gujarati, Georgian, Kannada,
            Tamil, and Telugu.</p
          >
        </div>
        <div class="readings-preview" id="reading-demo" dir="ltr">
          <div class="script-tabs" role="group" aria-label="Sample script">
            {tabs_html}
          </div>
          <div class="mode-phone reading-phone">
            <div class="mode-phone-bar">
              <span class="avatar" aria-hidden="true">A</span>
              <span class="mode-phone-name" data-i18n="auntie">{
        esc(ui["auntie"])
    }</span>
              <span class="reading-pill" id="reading-script-label"
                >{esc(first_script_lang["script"])}</span
              >
            </div>
            <div class="mode-phone-body">
              <div
                class="app-bubble immersion-bubble reading-bubble"
                id="reading-bubble"
                tabindex="0"
                role="button"
                aria-pressed="false"
                aria-label="Double-tap to toggle reading guide, press and hold for original wording"
              >
                <span
                  class="bubble-copy"
                  id="reading-text"
                  lang="{esc(first_script_lang["code"])}"
                  {first_script_dir}
                  >{esc(first_script_turn["deep"])}</span
                >
                <span class="stamp" aria-hidden="true"
                  ><span class="bubble-state-badge" data-reading-badge hidden></span>4:14 PM</span
                >
                {gesture_hand_svg("gesture--double")}
              </div>
              <div class="reading-controls">
                <span class="gesture-hint" data-i18n="readingHint">2× tap chat for reading guide · Hold for original</span>
                <span class="reading-meaning" id="reading-meaning"
                  >“{esc(first_script_turn["original"])}”</span
                >
              </div>
            </div>
          </div>
        </div>
      </section>

{render_photo_vision_section(code, "es" if is_english_hub else "en", ui)}

      <section class="features shell" id="features" aria-labelledby="features-title">
        <div class="section-intro">
          <h2 id="features-title" data-i18n="featuresTitle">Everything you expect from everyday chat.</h2>
          <p data-i18n="featuresLead"
            >Streaks, group chats, quoted replies, emoji reactions, link previews, photos, videos,
            and voice notes, built around real conversations with friends.</p
          >
        </div>
        <div class="feature-grid">
          <article class="feature-card">
            <div class="app-mock inbox-mock" dir="ltr" aria-hidden="true">
              <img class="inbox-fish" src="/assets/mackerel.svg?v=000000000000" alt="" width="240" height="64" loading="lazy" decoding="async" />
              <div class="inbox-bar">
                <img class="inbox-mark" src="/assets/vipi.svg?v=000000000000" alt="" width="28" height="28" loading="lazy" decoding="async" />
                <span class="inbox-lang" data-preview="inbox-lang">{esc(name)} ▾</span>
                <img class="inbox-spot" src="/assets/new-chat.svg?v=000000000000" alt="" width="44" height="26" loading="lazy" decoding="async" />
              </div>
              <div class="inbox-rows">
                <div class="inbox-row">
                  <span class="avatar avatar-a">A</span>
                  <div class="inbox-meta">
                    <strong
                      ><span data-i18n="auntie">Auntie</span>
                      <span class="streak-chip"
                        ><img
                          src="/assets/friend-streak-wave.svg?v=000000000000"
                          alt=""
                          width="13"
                          height="13"
                          loading="lazy"
                          decoding="async"
                        />12</span
                      ></strong
                    >
                    <span class="inbox-snippet" data-preview="inbox-snippet">✓✓ {
        esc(bread["original"])
    }</span>
                  </div>
                  <span class="inbox-time">4:14 PM</span>
                </div>
                <div class="inbox-row">
                  <span class="avatar avatar-m">M</span>
                  <div class="inbox-meta">
                    <strong
                      >Maya
                      <span class="streak-chip"
                        ><img
                          src="/assets/friend-streak-wave.svg?v=000000000000"
                          alt=""
                          width="13"
                          height="13"
                          loading="lazy"
                          decoding="async"
                        />7</span
                      ></strong
                    >
                    <span class="inbox-snippet" data-preview="photo-snippet">{
        esc(photo_caption)
    }</span>
                  </div>
                  <span class="inbox-time">2:08 PM</span>
                </div>
              </div>
            </div>
            <h3 data-i18n="feat1Title">Daily streaks &amp; per-chat languages</h3>
            <p data-i18n="feat1Body"
              >A streak day counts once you and a friend each send a message. Switch your practice
              language in the Chats bar or set a different language per conversation.</p
            >
          </article>

          <article class="feature-card">
            <div class="app-mock group-mock" dir="ltr" aria-hidden="true">
              <div class="mode-phone-bar">
                <img
                  class="group-spot"
                  src="/assets/new-group.svg?v=000000000000"
                  alt=""
                  width="46"
                  height="28"
                  loading="lazy"
                  decoding="async"
                />
                <div class="group-head-text">
                  <strong>Sunday Dinner</strong>
                  <span>3 members · 5 day streak</span>
                </div>
              </div>
              <div class="group-body">
                <div class="app-bubble group-bubble">
                  <span class="sender-tag" data-i18n="auntie">Auntie</span>
                  <span class="bubble-copy" data-preview="group-q" lang="{esc(code)}"{
        dir_attr
    }>{esc(bread["deep"])}</span>
                </div>
                <div class="app-bubble app-bubble--out group-bubble">
                  <span class="quote-bar" data-preview="group-quote">Auntie: {
        esc(bread["original"])
    }</span>
                  <span class="bubble-copy" data-preview="group-a" lang="{esc(code)}"{
        dir_attr
    }>{esc(active_lang["thread"][9]["deep"])}</span>
                  <span class="reaction-chip">❤️ 2</span>
                </div>
              </div>
            </div>
            <h3 data-i18n="feat2Title">Group chats, replies &amp; reactions</h3>
            <p data-i18n="feat2Body"
              >Start a group from Chats and invite friends. Every message shows who sent it and
              supports quoted replies, emoji reactions, HTTPS link previews, and shared group
              streaks.</p
            >
          </article>

          <article class="feature-card">
            <div class="app-mock media-mock" dir="ltr" aria-hidden="true">
              <div class="media-body">
                <div class="app-bubble media-bubble">
                  <img
                    class="chat-photo"
                    src="/assets/photo-for-maya.webp?v=000000000000"
                    alt=""
                    width="640"
                    height="360"
                    loading="lazy"
                    decoding="async"
                  />
                  <span class="bubble-copy" data-preview="media-caption" lang="{
        esc(code)
    }"{dir_attr}>{esc(photo_caption)}</span>
                  {photo_reading_html}
                  <span class="stamp">2:08 PM</span>
                </div>
                <div class="app-bubble app-bubble--out voice-bubble">
                  <span class="voice-play">▶</span>
                  <span class="voice-bars"><i></i><i></i><i></i><i></i><i></i><i></i><i></i></span>
                  <span class="voice-time">0:08</span>
                </div>
              </div>
            </div>
            <h3 data-i18n="feat3Title">Photos, video &amp; voice notes</h3>
            <p data-i18n="feat3Body"
              >Send photos or videos with the camera button, or hold the microphone to record a
              voice note. Media opens full-screen and is encrypted before leaving your phone.</p
            >
          </article>
        </div>
      </section>

      <section class="privacy shell" id="privacy" aria-labelledby="privacy-title">
        <div class="privacy-copy">
          <h2 id="privacy-title" data-i18n="privacyTitle">Encrypted with the Signal Protocol. It stays between you.</h2>
          <p data-i18n-html="privacyBody"
            >Messages, photos, videos, and voice notes are encrypted end to end on your phone using
            the <a href="https://signal.org/docs/">Signal Protocol</a> before reaching Vipi’s
            relay. The relay cannot read your conversations.</p
          >
          <ul class="privacy-list" data-i18n-bullets="privacyBullets">
            <li
              ><strong>On-device translation &amp; speech:</strong> Translations, reading guides,
              and local voices run on your phone so messages never go to a cloud translator.</li
            >
            <li
              ><strong>No address-book upload:</strong> Connect by username or personal invite link.
              Picking a friend from contacts stays on your device.</li
            >
            <li
              ><strong>Zero-body push &amp; local backups:</strong> Push alerts carry no names or
              message text, and you can export password-protected encrypted history backups
              locally.</li
            >
            <li>{EN_DEFAULT_UI["privacyBullets"][3]}</li>
          </ul>
          <div class="privacy-links">
            <a class="text-link" href="/privacy.html"
              ><span data-i18n="privacyLink">Read the Vipi privacy notice</span>
              <svg class="ui-icon" aria-hidden="true" focusable="false">
                <use href="#i-arrow-right" /></svg
            ></a>
            <a
              class="text-link"
              href="{CLIENT_SOURCE_REPO_URL}"
              target="_blank"
              rel="noopener noreferrer"
              ><span data-i18n="sourceLink">{esc(EN_DEFAULT_UI["sourceLink"])}</span>
              <svg class="ui-icon" aria-hidden="true" focusable="false">
                <use href="#i-arrow-right" /></svg
            ></a>
          </div>
        </div>
        <div class="privacy-visual" dir="ltr">
          <div class="security-card" aria-label="Example encryption security number verification">
            <div class="security-head">
              <strong data-i18n="securityHead">Auntie · Security number</strong>
              <span class="verified-pill" data-i18n="verified">✓ Verified</span>
            </div>
            <p class="security-digits" aria-hidden="true"
              >48219 73041 19504 88213<br />61047 29485 50318 14762<br />92630 47182 83519 20496</p
            >
            <p class="security-note" data-i18n="securityNote"
              >Compare all 12 groups in person or over a trusted call to confirm your encryption
              keys match.</p
            >
          </div>
          <div class="zucker-free">
            <img
              src="/assets/zucker-free-plug-light.svg?v=000000000000"
              alt="Certified Zucker Free — zero Meta trackers or ad SDKs"
              width="140"
              height="98"
              loading="lazy"
              decoding="async"
            />
            <p data-i18n-html="zuckerFree"
              ><strong>Certified Zucker Free.</strong> No advertising pixels, no behavioral
              profiling, and no third-party analytics cookies.</p
            >
          </div>
        </div>
      </section>

{extra_english_section}
      <section class="languages shell" id="languages" aria-labelledby="languages-title">
        <h2 id="languages-title" data-i18n="langHeading">{esc(lang_heading)}</h2>
        <p data-i18n="langIntro">{esc(lang_intro)}</p>
{target_languages_body}
{languages_section_english_callout}
      </section>

      <section class="inspiration shell" id="inspiration" aria-labelledby="inspiration-title">
        <div class="inspiration-head">
          <img
            class="inspiration-spot"
            src="/assets/settings.svg?v=000000000000"
            alt=""
            width="96"
            height="58"
            loading="lazy"
            decoding="async"
          />
          <h2 id="inspiration-title" data-i18n="inspirationTitle">What inspired Vipi</h2>
        </div>
        <div class="inspiration-copy">
          <p data-i18n="inspirationP1"
            >Research on second-language acquisition finds that people pick up vocabulary naturally
            when they read or listen for meaning and encounter the same words repeatedly in context.
            Everyday chats with the same friends and family give you that repetition without extra
            study sessions.</p
          >
          <p data-i18n="inspirationP2"
            >Vipi also draws on Doug Engelbart’s 1962 idea of augmenting human intellect: software
            that assists you while you’re in the middle of a real task, rather than pulling you out
            into separate exercises.</p
          >
          <p data-i18n="inspirationP3">{esc(EN_DEFAULT_UI["inspirationP3"])}</p>
          <ul class="inspiration-links">
            <li
              ><a href="https://doi.org/10.1017/S0261444822000507"
                >Webb and colleagues on learning words in context</a
              ></li
            >
            <li
              ><a href="https://www.dougengelbart.org/content/view/138/"
                >Engelbart’s 1962 report on augmenting human intellect</a
              ></li
            >
          </ul>
        </div>
      </section>

{
        render_cta_section(
            download_title=EN_DEFAULT_UI["downloadTitle"],
            download_intro=download_intro,
            waitlist_title=EN_DEFAULT_UI["waitlistTitle"],
            waitlist_intro=waitlist_intro,
            ios_meta=EN_DEFAULT_UI["iosMeta"],
            android_meta=EN_DEFAULT_UI["androidMeta"],
            email_label=EN_DEFAULT_UI["emailLabel"],
            consent=EN_DEFAULT_UI["consent"],
            submit_label=EN_DEFAULT_UI["submit"],
            waitlist_privacy=EN_DEFAULT_UI["waitlistPrivacy"],
            landing_path=landing_path,
        )
    }
    </main>
    <footer class="shell"
      ><span>© 2026 <a href="https://fallsoft.co">Fallible Software, Co.</a></span
      ><nav aria-label="Legal and support"
        ><a href="https://api.mambovipi.app/help" data-i18n="footerHelp">{
        esc(ui.get("footerHelp", "Help"))
    }</a><a href="/privacy.html" data-i18n="footerAppPrivacy">{
        esc(ui.get("footerAppPrivacy", "App privacy"))
    }</a
        ><a href="/website-privacy.html" data-i18n="footerWebPrivacy">{
        esc(ui.get("footerWebPrivacy", "Website privacy"))
    }</a><a href="/terms.html" data-i18n="footerTerms">{
        esc(ui.get("footerTerms", "Terms"))
    }</a
        ><a href="{
        CLIENT_SOURCE_REPO_URL
    }" target="_blank" rel="noopener noreferrer" data-i18n="footerSource">{
        esc(ui.get("footerSource", EN_DEFAULT_UI["footerSource"]))
    }</a
        ><a href="https://api.mambovipi.app/delete-account" data-i18n="footerDelete">{
        esc(ui.get("footerDelete", "Delete account"))
    }</a></nav
      ></footer
    >
  </body>
</html>
"""


def ui_for_source(src):
    code = src["code"]
    name = src["name"]
    native = src["nativeName"]
    avail = availability_ui(code)
    pv_ui = _photo_vision_ui_dict(code)
    os_bullet, os_link, os_footer = OPEN_SOURCE_COPY.get(code, OPEN_SOURCE_COPY["en"])
    if code in FULL_LOCALES:
        ui = dict(FULL_LOCALES[code])
        ui.update(avail)
        ui.update(pv_ui)
        ui["privacyBullets"] = [*ui["privacyBullets"], os_bullet]
        ui["sourceLink"] = os_link
        ui["footerSource"] = os_footer
        ui["inspirationP3"] = NAME_ORIGIN_COPY.get(code, NAME_ORIGIN_COPY["en"])
        if is_waitlist_mode():
            ui["cta"] = FULL_LOCALES[code]["cta"]
        ui["navJoin"] = ui["cta"]
        ui["downloadIntro"] = first_sentence(ui["lead"])
        return ui
    cta_label = "Join the launch list" if is_waitlist_mode() else avail["cta"]
    return {
        "nameNative": native,
        "rtlUI": False,
        "headline": f"Learn English from {name} as you chat.",
        "lead": f"Learn English with friends, for free. Write in {name} — your phone translates the chat into English on your device and reads it aloud.",
        "cta": cta_label,
        "routeNote": f'Showing <strong>{esc(native)} → English</strong>. Choose any of 58 native languages above, or <a href="/#languages">learn another language</a>.',
        "navHow": "How it works",
        "navFeatures": "Features",
        "navPrivacy": "Privacy",
        "navLanguages": "Languages",
        "navJoin": cta_label,
        "skip": "Skip to content",
        "auntie": "Auntie",
        "friday": "Friday",
        "caption": f"Auntie writes in {name}. You see English.",
        "pause": "Pause animation",
        "resume": "Resume animation",
        "shallowName": "Shallow",
        "deepName": "Deep",
        "immersionTitle": "Two ways to read every message.",
        "immersionLead": "Switch between Shallow and Deep right in the chat header without losing your place or your draft.",
        "shallowHeading": "Shallow Immersion",
        "shallowDesc": f"Keeps the message in {name} while introducing at most one new English word per message, repeating words you’ve already seen.",
        "deepHeading": "Deep Immersion",
        "deepDesc": f"Read the whole message in English. Press and hold any bubble in the app to see the original {name}.",
        "seeOriginal": "See what Auntie wrote",
        "hearWord": "Hear the word",
        "hearSentence": "Hear the sentence",
        "hearNote": "Tap any message in the app to hear English spoken locally on your phone.",
        "readingsTitle": "Read any script with double-tap reading guides.",
        "readingsBody": "Learning another non-Latin language too? Double-tap a message in Vipi to switch between the native script and a Latin reading guide on your phone.",
        "readingsDetail": "Built-in reading guides support Japanese, Chinese, Korean, Arabic, Cyrillic, Greek, Devanagari, Bengali, Gujarati, Georgian, Kannada, Tamil, and Telugu.",
        **pv_ui,
        "featuresTitle": "Everything you expect from everyday chat.",
        "featuresLead": "Streaks, group chats, quoted replies, emoji reactions, link previews, photos, videos, and voice notes.",
        "feat1Title": "Daily streaks & per-chat languages",
        "feat1Body": "A streak day counts once you and a friend each send a message. Switch languages in Chats or set a different language per conversation.",
        "feat2Title": "Group chats, replies & reactions",
        "feat2Body": "Start a group from Chats with sender names, quoted replies, emoji reactions, HTTPS link previews, and shared group streaks.",
        "feat3Title": "Photos, video & voice notes",
        "feat3Body": "Send encrypted photos, videos, or voice notes that open full-screen on your phone.",
        "privacyTitle": "Encrypted with the Signal Protocol. It stays between you.",
        "privacyBody": 'Messages, photos, videos, and voice notes are encrypted end to end on your phone using the <a href="https://signal.org/docs/">Signal Protocol</a> before reaching Vipi’s relay.',
        "privacyBullets": [
            "<strong>On-device translation &amp; speech:</strong> Translations and English voices run on your phone so messages never go to a cloud translator.",
            "<strong>No address-book upload:</strong> Connect by username or personal invite link; picking a friend from contacts stays on your device.",
            "<strong>Zero-body push &amp; local backups:</strong> Push alerts carry no names or text, and you can export password-protected encrypted backups locally.",
            os_bullet,
        ],
        "privacyLink": "Read the Vipi privacy notice",
        "sourceLink": os_link,
        "footerSource": os_footer,
        "securityNote": "Compare all 12 groups in person or over a trusted call to confirm your encryption keys match.",
        "verified": "✓ Verified",
        "zuckerFree": "<strong>Certified Zucker Free.</strong> No advertising pixels, no behavioral profiling, and no third-party analytics cookies.",
        "fromTitle": "Learn English from 58 languages",
        "fromIntro": 'Choose the language you already speak to read this page in your language, or explore <a href="/#languages">all 55 languages you can learn on Vipi</a>.',
        "inspirationTitle": "What inspired Vipi",
        "inspirationP1": "Research on second-language acquisition finds that people pick up vocabulary naturally when they read or listen for meaning and encounter words repeatedly in context.",
        "inspirationP2": "Vipi also draws on Doug Engelbart’s 1962 idea of augmenting human intellect: software that assists you while you’re in the middle of a real task.",
        "inspirationP3": NAME_ORIGIN_COPY.get(code, NAME_ORIGIN_COPY["en"]),
        "waitlistTitle": "Get an email when Vipi launches",
        "waitlistIntro": "Join the launch list for iPhone and Android. Learn English with friends, for free.",
        "emailLabel": "Email",
        "consent": "Send me the launch email and early-access details. Unsubscribe anytime.",
        "submit": "Email me at launch",
        "waitlistPrivacy": 'Your email is only for Vipi launch updates, with no advertising pixels or analytics cookies. <a href="/website-privacy.html">Website privacy</a>.',
        "downloadTitle": avail["downloadTitle"],
        "downloadIntro": "Learn English with friends, for free.",
        "iosMeta": avail["iosMeta"],
        "androidMeta": avail["androidMeta"],
        "otherLangsCta": "Learning another language?",
    }


def render_english_from_page(src):
    code = src["code"]
    native = src["nativeName"]
    slug = src["slug"]
    src_rtl = src["rtl"]
    ui = ui_for_source(src)
    ui_rtl = bool(ui.get("rtlUI"))
    html_lang = code if code in FULL_LOCALES else "en"
    html_dir = ' dir="rtl"' if ui_rtl else ""

    title = ui.get("pageTitle") or f"Vipi — {ui['headline']} ({native} → English)"
    desc = ui.get("pageDesc") or ui["lead"]
    canonical = f"https://mambovipi.app/learn/english/from/{slug}/"

    header_pair_html = render_header_pair(
        code,
        "en",
        from_label=ui.get("fromSelectLabel", "Language you already speak"),
        to_label=ui.get("toSelectLabel", "Language you are learning"),
        ui_code=code,
    )

    t0, t1, t2 = src["thread"][0], src["thread"][1], src["thread"][2]
    bread = src["thread"][4]
    shallow_html = render_shallow_html(
        bread["shallow"], "en", mark_rtl=False, base_rtl=src_rtl
    )

    tabs_html, first_script_lang, first_script_turn, first_script_dir = (
        render_reading_tabs("ja")
    )

    from_links_html = "\n          ".join(
        f'<li data-source-language="{esc(s["code"])}">'
        f'<a href="/learn/english/from/{esc(s["slug"])}/"'
        f"{' aria-current="page"' if s['code'] == code else ''}>"
        f'{esc(s["nativeName"])} <span class="en-sub">({esc(s["name"])})</span></a></li>'
        for s in EN_SOURCES
    )
    target_links_html = "\n          ".join(
        f'<li data-language="{esc(lang["code"])}">'
        f'<a href="/learn/{esc(lang["slug"])}/">{esc(lang["name"])}</a></li>'
        for lang in DATA
    )

    src_dir_attr = ' dir="rtl"' if src_rtl else ""
    photo_caption = src["photoCaption"]
    bullets_html = "\n            ".join(f"<li>{b}</li>" for b in ui["privacyBullets"])

    en_turns_html = f"""                <div class="screen-turn incoming">
                  <div class="native-bubble" data-message="check-in">
                    <span class="message-text" lang="{esc(code)}"{src_dir_attr}>{render_shallow_html(t0["shallow"], "en", False, src_rtl)}</span>
                    <span class="stamp" aria-hidden="true">4:12 PM</span>
                  </div>
                </div>
                <div class="screen-turn outgoing">
                  <div class="native-bubble" data-message="practice-here">
                    <span class="message-text" lang="{esc(code)}"{src_dir_attr}>{render_shallow_html(t1["shallow"], "en", False, src_rtl)}</span>
                    <span class="stamp" aria-hidden="true"
                      >4:12 PM<span class="checks">✓✓</span></span
                    >
                  </div>
                </div>
                <div class="screen-turn incoming">
                  <div class="native-bubble" data-message="still-english">
                    <span class="message-text" lang="{esc(code)}"{src_dir_attr}>{render_shallow_html(t2["shallow"], "en", False, src_rtl)}</span>
                    <span class="stamp" aria-hidden="true">4:13 PM</span>
                  </div>
                </div>"""
    en_hero_demo_html = render_demo_figure(
        auntie_label=ui["auntie"],
        shallow_label=ui["shallowName"],
        friday_label=ui["friday"],
        draft_word=ui.get("draftWord", "Message"),
        turns_html=en_turns_html,
        is_hero=True,
    )
    en_languages_demo_html = render_demo_figure(
        auntie_label=ui["auntie"],
        shallow_label=ui["shallowName"],
        friday_label=ui["friday"],
        draft_word=ui.get("draftWord", "Message"),
        turns_html=en_turns_html,
        is_hero=False,
    )

    return f"""<!doctype html>
<html lang="{esc(html_lang)}"{html_dir} data-lang="en" data-source="{
        esc(code)
    }" data-mode="english-from" data-route="english-from-{esc(slug)}">
  <head>
    <meta charset="utf-8" /><meta
      name="viewport"
      content="width=device-width,initial-scale=1"
    /><meta name="theme-color" content="#fff8ed" media="(prefers-color-scheme: light)" /><meta
      name="theme-color"
      content="#211921"
      media="(prefers-color-scheme: dark)"
    />
    <title>{esc(title)}</title>
    <meta name="description" content="{esc(desc)}" />{
        f'<meta name="apple-itunes-app" content="app-id={IOS_APP_ID}" />'
        if IOS_AVAILABLE
        else ""
    }
    {render_social_meta(title, desc, canonical)}
    <link rel="icon" type="image/png" href="/assets/icon.png?v=000000000000" /><link
      rel="apple-touch-icon"
      href="/assets/icon.png?v=000000000000"
    /><link
      rel="stylesheet"
      href="/style.css?v=000000000000"
    /><link
      rel="modulepreload"
      href="/demo-conversation.js?v=000000000000"
    /><link
      rel="modulepreload"
      href="/waitlist.js?v=000000000000"
    /><script type="module" src="/app.js?v=000000000000"></script>
  </head>
  <body>
    <svg class="ui-sprite" aria-hidden="true" focusable="false">
      <symbol id="i-arrow-right" viewBox="0 0 24 24">
        <path d="M4 12h16m-6-6 6 6-6 6"></path>
      </symbol>
{render_platform_symbols()}      <symbol id="i-hand" viewBox="0 0 68 76">
        <g
          transform="rotate(-21 22 30)"
          stroke="#43233c"
          stroke-width="2.7"
          stroke-linejoin="round"
        >
          <path
            d="M20 55 13 39q-2-6 2-7 3-1 5 3l4 6-2-26q0-5 4-5 4 0 4 5l2 19 2-5q2-4 6-2l3 5q1-6 6-5l4 5q2-4 5-2 4 1 4 8l-1 13q-1 7-4 12l-2 6-27-1-1-7z"
            fill="#fff0cd"
          />
          <path d="m27 66 28 2-1 5-27-2z" fill="#eb9c86" />
        </g>
      </symbol>
    </svg>

    <a class="skip" href="#main" data-i18n="skip">{esc(ui["skip"])}</a>
    <header class="masthead shell">
      <a class="brand" href="/" aria-label="Vipi home"
        ><img src="/assets/vipi.svg?v=000000000000" alt="" width="56" height="56" decoding="async"
      /></a>
    </header>
    <main id="main">
      <section class="hero shell" aria-labelledby="headline">
        <div class="hero-copy" id="type">
          <h1 id="headline" data-i18n="headline">{esc(ui["headline"])}</h1>
          <p class="hero-lead" data-i18n="heroLead">{esc(ui["lead"])}</p>
          {header_pair_html}
        </div>
        <div class="hero-stage">
{en_hero_demo_html}
{render_hero_cta(ui["cta"])}
        </div>
      </section>

      <section class="immersion shell" id="immersion" aria-labelledby="immersion-title">
        <div class="section-intro">
          <h2 id="immersion-title" data-i18n="immersionTitle">{
        esc(ui["immersionTitle"])
    }</h2>
          <p data-i18n="immersionLead">{esc(ui["immersionLead"])}</p>
        </div>
        <div class="mode-grid">
          <article class="mode-card shallow" id="shallow">
            <div class="mode-phone" dir="ltr">
              <div class="mode-phone-bar">
                <span class="avatar" aria-hidden="true">A</span>
                <span class="mode-phone-name" data-i18n="auntie">{
        esc(ui["auntie"])
    }</span>
                <span class="mode-badge"
                  ><svg viewBox="0 0 24 24" aria-hidden="true">
                    <path
                      d="M2 7q2-3 5 0t5 0 5 0 5 0M2 12q2-3 5 0t5 0 5 0 5 0M2 17q2-3 5 0t5 0 5 0 5 0"
                    /></svg
                  ><span data-i18n="shallowName">{esc(ui["shallowName"])}</span></span
                >
              </div>
              <div class="mode-phone-body">
                <div
                  class="app-bubble immersion-bubble"
                  id="shallow-bubble"
                  data-immersion-bubble="shallow"
                  tabindex="0"
                  role="button"
                  aria-label="Tap to hear the practiced word, press and hold for original wording"
                  lang="{esc(code)}"{src_dir_attr}
                >
                  <span class="bubble-copy" data-preview="bread-shallow">{
        shallow_html
    }</span>
                  <span class="stamp" aria-hidden="true"
                    ><span class="bubble-state-badge" data-bubble-state hidden></span>4:14 PM</span
                  >
                  {gesture_hand_svg("gesture--tap")}
                </div>
                <p class="gesture-hint" data-gesture-hint="shallow">{
        esc(ui.get("gestureRoman", "Tap bubble to hear · Hold chat for original"))
    }</p>
                <p class="audio-feedback" data-bubble-feedback="shallow" role="status" aria-live="polite"></p>
              </div>
            </div>
            <h3 data-i18n="shallowHeading">{esc(ui["shallowHeading"])}</h3>
            <p data-i18n="shallowDesc">{esc(ui["shallowDesc"])}</p>
          </article>
          <article class="mode-card deep" id="deep">
            <div class="mode-phone" dir="ltr">
              <div class="mode-phone-bar">
                <span class="avatar" aria-hidden="true">A</span>
                <span class="mode-phone-name" data-i18n="auntie">{
        esc(ui["auntie"])
    }</span>
                <span class="mode-badge"
                  ><svg viewBox="0 0 24 24" aria-hidden="true">
                    <circle cx="12" cy="4" r="2" />
                    <path
                      d="M12 6v15M8 10h8M3 14q1 7 9 7t9-7m-18 0-1 4m1-4 4 2m14-2 1 4m-1-4-4 2"
                    /></svg
                  ><span data-i18n="deepName">{esc(ui["deepName"])}</span></span
                >
              </div>
              <div class="mode-phone-body">
                <div
                  class="app-bubble immersion-bubble"
                  id="deep-bubble"
                  data-immersion-bubble="deep"
                  data-preview="bread-deep-wrap"
                  tabindex="0"
                  role="button"
                  aria-label="Tap to hear the message, press and hold for original wording"
                  lang="en"
                  dir="ltr"
                >
                  <span class="bubble-copy" data-preview="bread-deep">{
        esc(bread["deep"])
    }</span>
                  <span class="stamp" aria-hidden="true"
                    ><span class="bubble-state-badge" data-bubble-state hidden></span>4:14 PM</span
                  >
                </div>
                {gesture_hand_svg("gesture--hold")}
                <p class="gesture-hint" data-gesture-hint="deep">{
        esc(ui.get("gestureRoman", "Tap bubble to hear · Hold chat for original"))
    }</p>
                <p class="audio-feedback" data-bubble-feedback="deep" role="status" aria-live="polite"></p>
              </div>
            </div>
            <h3 data-i18n="deepHeading">{esc(ui["deepHeading"])}</h3>
            <p data-i18n="deepDesc">{esc(ui["deepDesc"])}</p>
          </article>
        </div>
      </section>

      <section class="readings shell" id="readings" aria-labelledby="readings-title">
        <div class="readings-copy">
          <h2 id="readings-title" data-i18n="readingsTitle">{
        esc(ui["readingsTitle"])
    }</h2>
          <p data-i18n="readingsBody">{esc(ui["readingsBody"])}</p>
          <p class="readings-detail" data-i18n="readingsDetail">{
        esc(ui["readingsDetail"])
    }</p>
        </div>
        <div class="readings-preview" id="reading-demo" dir="ltr">
          <div class="script-tabs" role="group" aria-label="Sample script">
            {tabs_html}
          </div>
          <div class="mode-phone reading-phone">
            <div class="mode-phone-bar">
              <span class="avatar" aria-hidden="true">A</span>
              <span class="mode-phone-name" data-i18n="auntie">{
        esc(ui["auntie"])
    }</span>
              <span class="reading-pill" id="reading-script-label"
                >{esc(first_script_lang["script"])}</span
              >
            </div>
            <div class="mode-phone-body">
              <div
                class="app-bubble immersion-bubble reading-bubble"
                id="reading-bubble"
                tabindex="0"
                role="button"
                aria-pressed="false"
                aria-label="Double-tap to toggle reading guide, press and hold for original wording"
              >
                <span
                  class="bubble-copy"
                  id="reading-text"
                  lang="{esc(first_script_lang["code"])}"
                  {first_script_dir}
                  >{esc(first_script_turn["deep"])}</span
                >
                <span class="stamp" aria-hidden="true"
                  ><span class="bubble-state-badge" data-reading-badge hidden></span>4:14 PM</span
                >
                {gesture_hand_svg("gesture--double")}
              </div>
              <div class="reading-controls">
                <span class="gesture-hint" data-i18n="readingHint">2× tap chat for reading guide · Hold for original</span>
                <span class="reading-meaning" id="reading-meaning"
                  >“{esc(first_script_turn["original"])}”</span
                >
              </div>
            </div>
          </div>
        </div>
      </section>

{render_photo_vision_section("en", code, ui)}

      <section class="features shell" id="features" aria-labelledby="features-title">
        <div class="section-intro">
          <h2 id="features-title" data-i18n="featuresTitle">{
        esc(ui["featuresTitle"])
    }</h2>
          <p data-i18n="featuresLead">{esc(ui["featuresLead"])}</p>
        </div>
        <div class="feature-grid">
          <article class="feature-card">
            <div class="app-mock inbox-mock" dir="ltr" aria-hidden="true">
              <img class="inbox-fish" src="/assets/mackerel.svg?v=000000000000" alt="" width="240" height="64" loading="lazy" decoding="async" />
              <div class="inbox-bar">
                <img class="inbox-mark" src="/assets/vipi.svg?v=000000000000" alt="" width="28" height="28" loading="lazy" decoding="async" />
                <span class="inbox-lang" data-preview="inbox-lang">English ▾</span>
                <img class="inbox-spot" src="/assets/new-chat.svg?v=000000000000" alt="" width="44" height="26" loading="lazy" decoding="async" />
              </div>
              <div class="inbox-rows">
                <div class="inbox-row">
                  <span class="avatar avatar-a">A</span>
                  <div class="inbox-meta">
                    <strong
                      ><span data-i18n="auntie">{esc(ui["auntie"])}</span>
                      <span class="streak-chip"
                        ><img
                          src="/assets/friend-streak-wave.svg?v=000000000000"
                          alt=""
                          width="13"
                          height="13"
                          loading="lazy"
                          decoding="async"
                        />12</span
                      ></strong
                    >
                    <span class="inbox-snippet" data-preview="inbox-snippet" lang="{
        esc(code)
    }"{src_dir_attr}>✓✓ {esc(bread["original"])}</span>
                  </div>
                  <span class="inbox-time">4:14 PM</span>
                </div>
                <div class="inbox-row">
                  <span class="avatar avatar-m">M</span>
                  <div class="inbox-meta">
                    <strong
                      >Maya
                      <span class="streak-chip"
                        ><img
                          src="/assets/friend-streak-wave.svg?v=000000000000"
                          alt=""
                          width="13"
                          height="13"
                          loading="lazy"
                          decoding="async"
                        />7</span
                      ></strong
                    >
                    <span class="inbox-snippet" data-preview="photo-snippet" lang="{
        esc(code)
    }"{src_dir_attr}>{esc(photo_caption)}</span>
                  </div>
                  <span class="inbox-time">2:08 PM</span>
                </div>
              </div>
            </div>
            <h3 data-i18n="feat1Title">{esc(ui["feat1Title"])}</h3>
            <p data-i18n="feat1Body">{esc(ui["feat1Body"])}</p>
          </article>

          <article class="feature-card">
            <div class="app-mock group-mock" dir="ltr" aria-hidden="true">
              <div class="mode-phone-bar">
                <img
                  class="group-spot"
                  src="/assets/new-group.svg?v=000000000000"
                  alt=""
                  width="46"
                  height="28"
                  loading="lazy"
                  decoding="async"
                />
                <div class="group-head-text">
                  <strong>Sunday Dinner</strong>
                  <span>3 members · 5 day streak</span>
                </div>
              </div>
              <div class="group-body">
                <div class="app-bubble group-bubble">
                  <span class="sender-tag" data-i18n="auntie">{esc(ui["auntie"])}</span>
                  <span class="bubble-copy" data-preview="group-q" lang="en">{
        esc(bread["deep"])
    }</span>
                </div>
                <div class="app-bubble app-bubble--out group-bubble">
                  <span class="quote-bar" data-preview="group-quote" lang="{esc(code)}"{
        src_dir_attr
    }>{esc(ui["auntie"])}: {esc(bread["original"])}</span>
                  <span class="bubble-copy" data-preview="group-a" lang="en">{
        esc(src["thread"][9]["deep"])
    }</span>
                  <span class="reaction-chip">❤️ 2</span>
                </div>
              </div>
            </div>
            <h3 data-i18n="feat2Title">{esc(ui["feat2Title"])}</h3>
            <p data-i18n="feat2Body">{esc(ui["feat2Body"])}</p>
          </article>

          <article class="feature-card">
            <div class="app-mock media-mock" dir="ltr" aria-hidden="true">
              <div class="media-body">
                <div class="app-bubble media-bubble">
                  <img
                    class="chat-photo"
                    src="/assets/photo-for-maya.webp?v=000000000000"
                    alt=""
                    width="640"
                    height="360"
                    loading="lazy"
                    decoding="async"
                  />
                  <span class="bubble-copy" data-preview="media-caption" lang="en">Look at this lake!</span>
                  <span class="stamp">2:08 PM</span>
                </div>
                <div class="app-bubble app-bubble--out voice-bubble">
                  <span class="voice-play">▶</span>
                  <span class="voice-bars"><i></i><i></i><i></i><i></i><i></i><i></i><i></i></span>
                  <span class="voice-time">0:08</span>
                </div>
              </div>
            </div>
            <h3 data-i18n="feat3Title">{esc(ui["feat3Title"])}</h3>
            <p data-i18n="feat3Body">{esc(ui["feat3Body"])}</p>
          </article>
        </div>
      </section>

      <section class="privacy shell" id="privacy" aria-labelledby="privacy-title">
        <div class="privacy-copy">
          <h2 id="privacy-title" data-i18n="privacyTitle">{esc(ui["privacyTitle"])}</h2>
          <p data-i18n-html="privacyBody">{ui["privacyBody"]}</p>
          <ul class="privacy-list" data-i18n-bullets="privacyBullets">
            {bullets_html}
          </ul>
          <div class="privacy-links">
            <a class="text-link" href="/privacy.html"
              ><span data-i18n="privacyLink">{esc(ui["privacyLink"])}</span>
              <svg class="ui-icon" aria-hidden="true" focusable="false">
                <use href="#i-arrow-right" /></svg
            ></a>
            <a
              class="text-link"
              href="{CLIENT_SOURCE_REPO_URL}"
              target="_blank"
              rel="noopener noreferrer"
              ><span data-i18n="sourceLink">{
        esc(ui.get("sourceLink", EN_DEFAULT_UI["sourceLink"]))
    }</span>
              <svg class="ui-icon" aria-hidden="true" focusable="false">
                <use href="#i-arrow-right" /></svg
            ></a>
          </div>
        </div>
        <div class="privacy-visual" dir="ltr">
          <div class="security-card" aria-label="Example encryption security number verification">
            <div class="security-head">
              <strong data-i18n="securityHead">{
        esc(ui["auntie"])
    } · Security number</strong>
              <span class="verified-pill" data-i18n="verified">{
        esc(ui["verified"])
    }</span>
            </div>
            <p class="security-digits" aria-hidden="true"
              >48219 73041 19504 88213<br />61047 29485 50318 14762<br />92630 47182 83519 20496</p
            >
            <p class="security-note" data-i18n="securityNote">{
        esc(ui["securityNote"])
    }</p>
          </div>
          <div class="zucker-free">
            <img
              src="/assets/zucker-free-plug-light.svg?v=000000000000"
              alt="Certified Zucker Free"
              width="140"
              height="98"
              loading="lazy"
              decoding="async"
            />
            <p data-i18n-html="zuckerFree">{ui["zuckerFree"]}</p>
          </div>
        </div>
      </section>

      <section class="english-hub shell" id="from-languages" aria-labelledby="from-title">
        <h2 id="from-title" data-i18n="fromTitle">{esc(ui["fromTitle"])}</h2>
        <p data-i18n-html="fromIntro">{ui["fromIntro"]}</p>
        <div class="languages-workbench">
          <ul class="language-list language-list--from" role="list">
            {from_links_html}
          </ul>
{en_languages_demo_html}
        </div>
        <div class="english-callout">
          <div class="english-callout-head">
            <h3 data-i18n="otherLangsCta">{esc(ui["otherLangsCta"])}</h3>
            <a class="text-link" href="/#languages"
              ><span data-i18n="otherLangsAll">{
        esc(ui.get("otherLangsAll", "All 55 target languages"))
    }</span>
              <svg class="ui-icon" aria-hidden="true" focusable="false">
                <use href="#i-arrow-right" /></svg
            ></a>
          </div>
          <ul class="language-list" role="list">
            {target_links_html}
          </ul>
        </div>
      </section>

      <section class="inspiration shell" id="inspiration" aria-labelledby="inspiration-title">
        <div class="inspiration-head">
          <img
            class="inspiration-spot"
            src="/assets/settings.svg?v=000000000000"
            alt=""
            width="96"
            height="58"
            loading="lazy"
            decoding="async"
          />
          <h2 id="inspiration-title" data-i18n="inspirationTitle">{
        esc(ui["inspirationTitle"])
    }</h2>
        </div>
        <div class="inspiration-copy">
          <p data-i18n="inspirationP1">{esc(ui["inspirationP1"])}</p>
          <p data-i18n="inspirationP2">{esc(ui["inspirationP2"])}</p>
          <p data-i18n="inspirationP3">{esc(ui["inspirationP3"])}</p>
          <ul class="inspiration-links">
            <li
              ><a href="https://doi.org/10.1017/S0261444822000507"
                >Webb and colleagues on learning words in context</a
              ></li
            >
            <li
              ><a href="https://www.dougengelbart.org/content/view/138/"
                >Engelbart’s 1962 report on augmenting human intellect</a
              ></li
            >
          </ul>
        </div>
      </section>

{
        render_cta_section(
            download_title=ui["downloadTitle"],
            download_intro=ui["downloadIntro"],
            waitlist_title=ui["waitlistTitle"],
            waitlist_intro=ui["waitlistIntro"],
            ios_meta=ui["iosMeta"],
            android_meta=ui["androidMeta"],
            email_label=ui["emailLabel"],
            consent=ui["consent"],
            submit_label=ui["submit"],
            waitlist_privacy=ui["waitlistPrivacy"],
            landing_path=f"/learn/english/from/{slug}/",
        )
    }
    </main>
    <footer class="shell"
      ><span>© 2026 <a href="https://fallsoft.co">Fallible Software, Co.</a></span
      ><nav aria-label="Legal and support"
        ><a href="https://api.mambovipi.app/help" data-i18n="footerHelp">{
        esc(ui.get("footerHelp", "Help"))
    }</a><a href="/privacy.html" data-i18n="footerAppPrivacy">{
        esc(ui.get("footerAppPrivacy", "App privacy"))
    }</a
        ><a href="/website-privacy.html" data-i18n="footerWebPrivacy">{
        esc(ui.get("footerWebPrivacy", "Website privacy"))
    }</a><a href="/terms.html" data-i18n="footerTerms">{
        esc(ui.get("footerTerms", "Terms"))
    }</a
        ><a href="{
        CLIENT_SOURCE_REPO_URL
    }" target="_blank" rel="noopener noreferrer" data-i18n="footerSource">{
        esc(ui.get("footerSource", EN_DEFAULT_UI["footerSource"]))
    }</a
        ><a href="https://api.mambovipi.app/delete-account" data-i18n="footerDelete">{
        esc(ui.get("footerDelete", "Delete account"))
    }</a></nav
      ></footer
    >
  </body>
</html>
"""


def build_locale_payload(code):
    if code == "en":
        return dict(EN_DEFAULT_UI)
    src = EN_BY_CODE[code]
    ui = ui_for_source(src)
    role_from, role_to = ROLE_LABELS.get(code, ROLE_LABELS["en"])
    h_any, l_any, w_any, s_any, d_any = ANY_PAIR_UI[code]
    payload = dict(EN_DEFAULT_UI)
    payload.update(ui)
    payload["htmlLang"] = code if code in FULL_LOCALES else "en"
    payload["rtlUI"] = bool(ui.get("rtlUI"))
    payload["roleFrom"] = role_from
    payload["roleTo"] = role_to
    payload["fromSelectLabel"] = ui.get(
        "fromSelectLabel", EN_DEFAULT_UI["fromSelectLabel"]
    )
    payload["toSelectLabel"] = ui.get("toSelectLabel", EN_DEFAULT_UI["toSelectLabel"])
    payload["headlineEn"] = ui["headline"]
    payload["leadEn"] = ui["lead"]
    payload["waitlistIntroEn"] = ui["waitlistIntro"]
    payload["downloadIntroEn"] = ui["downloadIntro"]
    payload["shallowDescEn"] = ui["shallowDesc"]
    payload["deepDescEn"] = ui["deepDesc"]
    payload["headlineAny"] = h_any
    payload["leadAny"] = l_any
    payload["waitlistIntroAny"] = w_any
    payload["downloadIntroAny"] = first_sentence(l_any)
    payload["shallowDescAny"] = s_any
    payload["deepDescAny"] = d_any
    payload["securityHead"] = f"{ui['auntie']} · Security number"
    payload["otherLangsAll"] = ui.get("otherLangsAll", EN_DEFAULT_UI["otherLangsAll"])
    for key in (
        "headline",
        "lead",
        "waitlistIntro",
        "downloadIntro",
        "shallowDesc",
        "deepDesc",
        "routeNote",
        "caption",
    ):
        payload.pop(key, None)
    return payload


def build():
    turn_meta = [
        {
            "id": t["id"],
            "sender": t["sender"],
            "day": t["day"],
            "clock": t["clock"],
        }
        for t in DATA[0]["thread"]
    ]
    en_shallow_tpls = [
        [t["shallow"][0], t["shallow"][2]]
        if i != 5
        else ["Yep. I just played your ", " in {name}."]
        for i, t in enumerate(BY_CODE["es"]["thread"])
    ]
    en_originals = [
        t["original"]
        if i not in (0, 5)
        else (
            "How’s the {name} going?"
            if i == 0
            else "Yep. I just played your message in {name}."
        )
        for i, t in enumerate(BY_CODE["es"]["thread"])
    ]
    en_deep_tpls = [
        t["deep"] if i != 2 else "Sure. Can I still text in {name}?"
        for i, t in enumerate(EN_BY_CODE["es"]["thread"])
    ]

    # Verify lossless compression invariants against raw datasets before writing bundles
    for lang in DATA:
        if lang["code"] == "en":
            continue
        for i, t in enumerate(lang["thread"]):
            exp_before = en_shallow_tpls[i][0]
            exp_after = en_shallow_tpls[i][1].replace("{name}", lang["name"])
            assert t["shallow"][0] == exp_before and t["shallow"][2] == exp_after, (
                f"Shallow template mismatch in {lang['code']} slot {i}: {t['shallow']}"
            )
            exp_orig = en_originals[i].replace("{name}", lang["name"])
            assert t["original"] == exp_orig, (
                f"Original mismatch in {lang['code']} slot {i}: {t['original']} != {exp_orig}"
            )
    for src in EN_SOURCES:
        for i, t in enumerate(src["thread"]):
            exp_deep = en_deep_tpls[i].replace("{name}", src["name"])
            assert t["deep"] == exp_deep, (
                f"EN deep mismatch in {src['code']} slot {i}: {t['deep']} != {exp_deep}"
            )

    all_langs = {
        "en": {
            "c": "en",
            "s": "english",
            "n": "English",
            "nn": "English",
            "cp": BY_CODE["en"].get("counterpart", "Spanish"),
            "rt": False,
            "sc": "",
            "tgt": True,
            "src": True,
        }
    }
    for lang in DATA:
        if lang["code"] == "en":
            continue
        src_entry = EN_BY_CODE.get(lang["code"])
        all_langs[lang["code"]] = {
            "c": lang["code"],
            "s": lang["slug"],
            "n": lang["name"],
            "nn": src_entry["nativeName"] if src_entry else lang["name"],
            "cp": lang.get("counterpart", "English"),
            "rt": bool(lang["rtl"]),
            "sc": lang.get("script", ""),
            "tgt": True,
            "src": lang["code"] in EN_BY_CODE,
        }
    for src in EN_SOURCES:
        if src["code"] not in all_langs:
            all_langs[src["code"]] = {
                "c": src["code"],
                "s": src["slug"],
                "n": src["name"],
                "nn": src["nativeName"],
                "cp": "English",
                "rt": bool(src["rtl"]),
                "sc": "",
                "tgt": False,
                "src": True,
            }

    target_data = {}
    for lang in DATA:
        if lang["code"] == "en":
            continue
        entry = {
            "w": [t["shallow"][1] for t in lang["thread"]],
            "t": [t["deep"] for t in lang["thread"]],
            "p": [lang["photoCaption"]]
            + ([lang["photoReading"]] if lang.get("photoReading") else []),
        }
        readings = [t.get("reading", "") for t in lang["thread"]]
        if any(readings):
            entry["r"] = readings
        if lang["code"] in WORD_READINGS:
            entry["wr"] = WORD_READINGS[lang["code"]]
        target_data[lang["code"]] = entry

    source_data = {
        src["code"]: {
            "s": [[t["shallow"][0], t["shallow"][2]] for t in src["thread"]],
            "s2w": src["thread"][2]["shallow"][1],
            "o": [t["original"] for t in src["thread"]],
            "pc": src["photoCaption"],
        }
        for src in EN_SOURCES
    }

    locales_dir = SITE / "locales"
    locales_dir.mkdir(exist_ok=True)
    locale_urls = {}
    for code in ["en", *[src["code"] for src in EN_SOURCES]]:
        loc_payload = build_locale_payload(code)
        (locales_dir / f"{code}.json").write_text(
            json.dumps(loc_payload, ensure_ascii=False, separators=(",", ":"))
        )
        locale_urls[code] = f"/locales/{code}.json?v=000000000000"

    ui_keys = (
        "typing",
        "listenHint",
        "draftWord",
        "originalBadge",
        "playingBadge",
        "gestureRoman",
        "gestureScript",
        "unavailableVoiceTpl",
        "savingBtn",
        "savingStatus",
        "savedBtn",
        "savedStatus",
        "errUnavailable",
        "errNetwork",
        "cta",
        "downloadTitle",
        "iosMeta",
        "androidMeta",
        "photoVisionLabelsBtn",
        "photoVisionHint",
        "photoVisionHintScript",
        "photoVisionPrivatePill",
        "photoVisionReadingBtn",
    )
    locale_ui_payload = {
        "en": {k: EN_DEFAULT_UI[k] for k in ui_keys if k in EN_DEFAULT_UI}
    }
    for code, loc in FULL_LOCALES.items():
        merged = {**loc, **availability_ui(code), **_photo_vision_ui_dict(code)}
        if is_waitlist_mode():
            merged["cta"] = loc["cta"]
        locale_ui_payload[code] = {k: merged[k] for k in ui_keys if k in merged}

    pv_voice_dir = SITE / "assets" / "voice" / "pv"
    pv_audio_langs = sorted(
        code
        for code in PHOTO_VISION_LABELS
        if all(
            (pv_voice_dir / f"{code}-{obj['id']}.mp3").is_file()
            for obj in PHOTO_VISION_OBJECTS
        )
    )

    demo_js = "\n".join(
        [
            "// Generated by scripts/build-homepage-routes.py",
            f"export const TURN_META = {json.dumps(turn_meta, ensure_ascii=False, separators=(',', ':'))};",
            f"export const EN_SHALLOW_TPLS = {json.dumps(en_shallow_tpls, ensure_ascii=False, separators=(',', ':'))};",
            f"export const EN_ORIGINALS = {json.dumps(en_originals, ensure_ascii=False, separators=(',', ':'))};",
            f"export const EN_DEEP_TPLS = {json.dumps(en_deep_tpls, ensure_ascii=False, separators=(',', ':'))};",
            f"export const allLangs = {json.dumps(all_langs, ensure_ascii=False, separators=(',', ':'))};",
            f"export const targetData = {json.dumps(target_data, ensure_ascii=False, separators=(',', ':'))};",
            f"export const sourceData = {json.dumps(source_data, ensure_ascii=False, separators=(',', ':'))};",
            f"export const photoVisionObjects = {json.dumps(PHOTO_VISION_OBJECTS, ensure_ascii=False, separators=(',', ':'))};",
            f"export const photoVisionLabels = {json.dumps(PHOTO_VISION_LABELS, ensure_ascii=False, separators=(',', ':'))};",
            f"export const photoVisionReadings = {json.dumps(PHOTO_VISION_READINGS, ensure_ascii=False, separators=(',', ':'))};",
            f"export const photoVisionAudioLangs = new Set({json.dumps(pv_audio_langs, ensure_ascii=False, separators=(',', ':'))});",
            f"export const localeUrls = {json.dumps(locale_urls, ensure_ascii=False, separators=(',', ':'))};",
            f"export const localeUI = {json.dumps(locale_ui_payload, ensure_ascii=False, separators=(',', ':'))};",
            """const slugIndex = Object.fromEntries(Object.values(allLangs).map((l) => [l.s, l.c]));

export function langBySlug(slug) {
  return allLangs[slugIndex[slug]] || null;
}

export function buildLanguagePreview(code) {
  if (code === 'en') {
    const src = sourceData.es;
    return {
      code: 'en',
      slug: 'english',
      name: 'English',
      rtl: false,
      script: '',
      photoCaption: 'Look at this lake!',
      thread: TURN_META.map((m, i) => ({
        ...m,
        original: src.o[i],
        shallow: [src.s[i][0], i === 2 ? src.s2w : targetData.es.w[i] || '', src.s[i][1]],
        deep: EN_DEEP_TPLS[i].replace('{name}', 'Spanish'),
      })),
    };
  }
  const meta = allLangs[code] || allLangs.es;
  const td = targetData[meta.c] || targetData.es;
  return {
    code: meta.c,
    slug: meta.s,
    name: meta.n,
    rtl: meta.rt,
    script: meta.sc,
    photoCaption: td.p[0],
    photoReading: td.p[1] || '',
    thread: TURN_META.map((m, i) => ({
      ...m,
      original: EN_ORIGINALS[i].replace('{name}', meta.n),
      shallow: [EN_SHALLOW_TPLS[i][0], td.w[i], EN_SHALLOW_TPLS[i][1].replace('{name}', meta.n)],
      deep: td.t[i],
      ...(td.r && td.r[i] ? { reading: td.r[i] } : {}),
      ...(td.wr && td.wr[i] ? { wordReading: td.wr[i] } : {}),
    })),
  };
}

export const languages = Object.fromEntries(
  Object.values(allLangs)
    .filter((l) => l.tgt)
    .map((l) => [l.c, buildLanguagePreview(l.c)]),
);

export function buildPairConversation(fromCode, toCode) {
  const fromMeta = allLangs[fromCode] || allLangs.en;
  const toMeta = allLangs[toCode] && allLangs[toCode].tgt ? allLangs[toCode] : allLangs.es;
  const toIsEn = toMeta.c === 'en';
  const fromIsEn = fromMeta.c === 'en';
  const src = sourceData[fromIsEn ? 'es' : fromMeta.c] || sourceData.es;
  const td = toIsEn ? null : targetData[toMeta.c] || targetData.es;

  const threadList = TURN_META.map((m, i) => {
    const deep = toIsEn ? EN_DEEP_TPLS[i].replace('{name}', fromMeta.n) : td.t[i];
    const original = fromIsEn ? EN_ORIGINALS[i].replace('{name}', toMeta.n) : src.o[i];
    let shallow;
    if (fromIsEn) {
      shallow = toIsEn
        ? [src.s[i][0], i === 2 ? src.s2w : '', src.s[i][1]]
        : [EN_SHALLOW_TPLS[i][0], td.w[i], EN_SHALLOW_TPLS[i][1].replace('{name}', toMeta.n)];
    } else if (toIsEn) {
      shallow = [src.s[i][0], i === 2 ? src.s2w : EN_ENGLISH_WORDS[i], src.s[i][1]];
    } else if (i === 2) {
      shallow = [src.o[2], '', ''];
    } else {
      shallow = [src.s[i][0], td.w[i], src.s[i][1]];
    }
    return {
      ...m,
      original,
      shallow,
      deep,
      ...(td && td.r && td.r[i] ? { reading: td.r[i] } : {}),
      ...(td && td.wr && td.wr[i] ? { wordReading: td.wr[i] } : {}),
    };
  });

  return {
    from: fromMeta,
    to: toMeta,
    code: toMeta.c,
    rtl: toMeta.rt,
    baseCode: fromMeta.c,
    baseRtl: fromMeta.rt,
    photoCaption: toIsEn ? 'Look at this lake!' : td.p[0],
    photoReading: toIsEn ? '' : td.p[1] || '',
    sourcePhotoCaption: src.pc,
    thread: threadList,
  };
}

const EN_ENGLISH_WORDS = [
  'English',
  'practice',
  'English',
  'phone',
  'bread',
  'message',
  'stuck',
  'message',
  'Dinner',
  'bread',
];

export function resolveInitialPair() {
  const rootEl = document.documentElement;
  const mode = rootEl.dataset.mode || 'target';
  const isRoot = rootEl.dataset.route === 'root';
  const params = new URLSearchParams(location.search);
  const fromParam = params.get('from');
  let fromCode = rootEl.dataset.source || 'en';
  let toCode = rootEl.dataset.lang || 'es';
  if (mode === 'english-from') {
    toCode = 'en';
  }
  if (fromParam) {
    const resolved = langBySlug(fromParam);
    if (resolved && resolved.src && resolved.c !== toCode) {
      fromCode = resolved.c;
    }
  }
  if (fromCode === toCode) {
    fromCode = toCode === 'es' ? 'en' : 'es';
  }
  return { fromCode, toCode, isRoot: isRoot && fromCode === 'en' && toCode === 'es' };
}

export function pathForPair(fromCode, toCode, isRoot = false) {
  const fromMeta = allLangs[fromCode] || allLangs.en;
  const toMeta = allLangs[toCode] || allLangs.es;
  if (isRoot && fromMeta.c === 'en' && toMeta.c === 'es') return '/';
  if (toMeta.c === 'en') {
    if (fromMeta.c === 'en') return '/learn/english/';
    return '/learn/english/from/' + fromMeta.s + '/';
  }
  const base = '/learn/' + toMeta.s + '/';
  return fromMeta.c === 'en' ? base : base + '?from=' + fromMeta.s;
}

const initial = resolveInitialPair();
export const activeLanguage = buildPairConversation(initial.fromCode, initial.toCode);
export const thread = activeLanguage.thread;
export const uiStrings = localeUI[initial.fromCode] || localeUI.en;
""",
        ]
    )
    (SITE / "demo-conversation.js").write_text(demo_js)

    def clean_html(content):
        return "\n".join(line.rstrip() for line in content.splitlines()) + "\n"

    # Root index + 55 /learn/<slug>/ pages
    (SITE / "index.html").write_text(
        clean_html(render_target_page(BY_CODE["es"], is_root=True))
    )
    learn_dir = SITE / "learn"
    learn_dir.mkdir(exist_ok=True)
    for lang in DATA:
        dest = learn_dir / lang["slug"]
        dest.mkdir(parents=True, exist_ok=True)
        (dest / "index.html").write_text(
            clean_html(render_target_page(lang, is_root=False))
        )

    # 58 /learn/english/from/<slug>/ pages
    en_from_dir = learn_dir / "english" / "from"
    en_from_dir.mkdir(parents=True, exist_ok=True)
    for src in EN_SOURCES:
        dest = en_from_dir / src["slug"]
        dest.mkdir(parents=True, exist_ok=True)
        (dest / "index.html").write_text(clean_html(render_english_from_page(src)))

    urls = (
        ["https://mambovipi.app/"]
        + [f"https://mambovipi.app/learn/{lang['slug']}/" for lang in DATA]
        + [
            f"https://mambovipi.app/learn/english/from/{src['slug']}/"
            for src in EN_SOURCES
        ]
    )
    sitemap = (
        '<?xml version="1.0" encoding="UTF-8"?>\n'
        '<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">\n'
        + "\n".join(f"  <url><loc>{u}</loc></url>" for u in urls)
        + "\n</urlset>\n"
    )
    (SITE / "sitemap.xml").write_text(sitemap)
    print(
        f"Built root, {len(DATA)} /learn/<slug>/ pages, {len(EN_SOURCES)} /learn/english/from/<slug>/ pages, "
        f"{len(locale_urls)} /locales/*.json files, demo-conversation.js, and sitemap.xml"
    )


if __name__ == "__main__":
    build()
