#!/usr/bin/env python3
"""Generate homepage routes (/) and (/learn/<slug>/), demo-conversation.js, and sitemap.xml."""
import html
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SITE = ROOT / "release" / "marketing-homepage"
DATA = json.loads((ROOT / "data" / "marketing-languages.json").read_text())["languages"]

BY_CODE = {lang["code"]: lang for lang in DATA}
READING_CODES = ["ja", "zh", "ar", "ko", "ru", "hi"]


def esc(text):
    return html.escape(text, quote=True)


def render_shallow_html(shallow, code, rtl=False):
    before, word, after = shallow
    dir_attr = ' dir="rtl"' if rtl else ""
    return (
        f"{esc(before)}"
        f'<mark lang="{esc(code)}"{dir_attr}>{esc(word)}</mark>'
        f"{esc(after)}"
    )


def render_reading_tabs(active_lang):
    codes = list(READING_CODES)
    if active_lang["script"] and active_lang["code"] not in codes:
        codes = [active_lang["code"], *codes[:-1]]
    elif active_lang["script"] and active_lang["code"] in codes:
        codes = [active_lang["code"], *[c for c in codes if c != active_lang["code"]]]

    tabs = []
    for idx, code in enumerate(codes):
        lang = BY_CODE[code]
        turn = lang["thread"][4]
        selected = "true" if idx == 0 else "false"
        active_cls = " is-active" if idx == 0 else ""
        tabs.append(
            f'<button type="button" class="script-tab{active_cls}" '
            f'data-script-code="{esc(code)}" aria-pressed="{selected}">'
            f'{esc(lang["name"])}</button>'
        )
    first = BY_CODE[codes[0]]
    first_turn = first["thread"][4]
    dir_attr = ' dir="rtl"' if first["rtl"] else ""
    return "\n            ".join(tabs), first, first_turn, dir_attr


def render_page(active_lang, is_root=False):
    code = active_lang["code"]
    name = active_lang["name"]
    slug = active_lang["slug"]
    counterpart = active_lang["counterpart"]
    rtl = active_lang["rtl"]
    dir_attr = ' dir="rtl"' if rtl else ""

    if is_root:
        title = "Vipi — Learn a language as you chat."
        desc = (
            "Learn a language in your everyday chats. Vipi encrypts your messages end to end "
            "with the Signal Protocol and translates and reads them aloud on your phone."
        )
        canonical = "https://mambovipi.app/"
        headline = "Learn a language as you chat."
        lead = (
            "Write to friends and family in your own language. Your phone translates the chat "
            "into the language you’re learning and reads it aloud."
        )
        route_note = (
            '<p class="route-note">Previewing Spanish below. Pick any of '
            '<a href="#languages">55 languages</a> above to switch or share a link.</p>'
        )
        lang_heading = "All 55 languages you can learn"
        lang_intro = (
            "Pick any language to preview its conversation demo and share its link. "
            "Availability depends on your phone and the language you write in; some languages "
            "and voices need a download."
        )
    else:
        title = f"Vipi — Learn {name} as you chat."
        desc = (
            f"Practice {name} in your everyday chats with friends and family. Vipi encrypts "
            f"messages end to end with the Signal Protocol and translates {name} on your phone."
        )
        canonical = f"https://mambovipi.app/learn/{slug}/"
        headline = f"Learn {name} as you chat."
        lead = (
            f"Write to friends and family in your own language. Your phone translates the chat "
            f"into {name} on your device and reads it aloud."
        )
        route_note = (
            f'<p class="route-note">Showing <strong>{esc(name)}</strong>. Switch in the header '
            f'or <a href="#languages">choose any of Vipi’s other 54 languages</a>.</p>'
        )
        lang_heading = f"Practice {name}, or any of 55 languages"
        lang_intro = (
            f"You’re previewing {name}. Every Vipi account can switch between all 55 supported "
            f"languages anytime, or set a different language per chat. Pick another language "
            f"below to preview it."
        )

    # Header language options
    options = []
    for lang in DATA:
        sel = " selected" if lang["code"] == code else ""
        options.append(
            f'<option value="{esc(lang["slug"])}" data-code="{esc(lang["code"])}"{sel}>'
            f'{esc(lang["name"])}</option>'
        )
    options_html = "\n          ".join(options)

    # Hero fallback first 3 turns in the active language
    t0, t1, t2 = active_lang["thread"][0], active_lang["thread"][1], active_lang["thread"][2]

    # Immersion comparison turn (bring-bread, index 4)
    bread = active_lang["thread"][4]
    shallow_html = render_shallow_html(bread["shallow"], code, rtl)
    deep_reading_html = (
        f'<span class="bubble-reading">{esc(bread["reading"])}</span>'
        if bread.get("reading")
        else ""
    )

    if code == "es":
        shallow_audio = """<div class="pronunciation" data-pronunciation>
              <button class="audio-toggle" type="button" hidden>
                <svg class="ui-icon" aria-hidden="true"><use href="#i-play" /></svg>
                <span>Hear the word</span>
              </button>
              <audio controls preload="none" aria-label="Spanish pronunciation of pan">
                <source src="/assets/voice/pan-8d37837e74.mp3" type="audio/mpeg" />
                <a href="/assets/voice/pan-8d37837e74.mp3">Hear the word</a>
              </audio>
              <span class="audio-feedback" role="status"></span>
            </div>"""
        deep_audio = """<div class="pronunciation" data-pronunciation>
              <button class="audio-toggle" type="button" hidden>
                <svg class="ui-icon" aria-hidden="true"><use href="#i-play" /></svg>
                <span>Hear the sentence</span>
              </button>
              <audio controls preload="none" aria-label="Spanish pronunciation of the full message">
                <source src="/assets/voice/bread-request-3ec8fb0d4a.mp3" type="audio/mpeg" />
                <a href="/assets/voice/bread-request-3ec8fb0d4a.mp3">Hear the sentence</a>
              </audio>
              <span class="audio-feedback" role="status"></span>
            </div>"""
    else:
        shallow_audio = (
            f'<p class="voice-note">Tap any message in the app to hear '
            f'{esc(name)} spoken locally. <a href="/learn/spanish/#immersion">Hear Spanish sample</a>.</p>'
        )
        deep_audio = (
            f'<p class="voice-note">On iPhone and Android, Vipi speaks {esc(name)} aloud '
            f'on your phone without sending audio to a translation server.</p>'
        )

    tabs_html, first_script_lang, first_script_turn, first_script_dir = render_reading_tabs(active_lang)

    # All 55 language links
    lang_links = []
    for lang in DATA:
        current_attr = ' aria-current="page"' if (not is_root and lang["code"] == code) else ""
        lang_links.append(
            f'<li data-language="{esc(lang["code"])}">'
            f'<a href="/learn/{esc(lang["slug"])}/"{current_attr}>{esc(lang["name"])}</a></li>'
        )
    lang_links_html = "\n          ".join(lang_links)

    # Feature preview strings
    caption_text = (
        f"Auntie texts in {counterpart}. You see {name}."
        if code != "en"
        else "Auntie texts in Spanish. You see English."
    )
    photo_caption = active_lang["photoCaption"]
    photo_reading_html = (
        f'<span class="bubble-reading">{esc(active_lang["photoReading"])}</span>'
        if active_lang.get("photoReading")
        else ""
    )

    return f"""<!doctype html>
<html lang="en" data-lang="{esc(code)}" data-route="{"root" if is_root else slug}">
  <head>
    <meta charset="utf-8" /><meta
      name="viewport"
      content="width=device-width,initial-scale=1"
    /><meta name="theme-color" content="#fff8ed" />
    <title>{esc(title)}</title>
    <meta name="description" content="{esc(desc)}" />
    <link rel="canonical" href="{esc(canonical)}" /><meta
      property="og:title"
      content="{esc(title)}"
    /><meta property="og:description" content="{esc(desc)}" /><meta
      property="og:type"
      content="website"
    /><meta property="og:url" content="{esc(canonical)}" />
    <link rel="icon" href="/assets/icon.png" /><link
      rel="stylesheet"
      href="/style.css?v=000000000000"
    /><script type="module" src="/app.js?v=000000000000"></script>
  </head>
  <body>
    <svg class="ui-sprite" aria-hidden="true" focusable="false">
      <symbol id="i-arrow-right" viewBox="0 0 24 24">
        <path d="M4 12h16m-6-6 6 6-6 6"></path>
      </symbol>
      <symbol id="i-play" viewBox="0 0 24 24"><path d="m8 5 11 7-11 7z"></path></symbol>
      <symbol id="i-pause" viewBox="0 0 24 24"><path d="M8 5v14M16 5v14"></path></symbol>
    </svg>

    <a class="skip" href="#main">Skip to content</a>
    <header class="masthead shell">
      <div class="masthead-start">
        <a class="brand" href="/" aria-label="Vipi home"
          ><img src="/assets/vipi.svg" alt="" width="56" height="56"
        /></a>
        <form class="lang-picker" action="/learn/" method="get">
          <label class="sr-only" for="header-language-select">Choose a language to learn</label>
          <select id="header-language-select" name="lang" aria-label="Language to learn">
            {options_html}
          </select>
          <span class="lang-picker-chevron" aria-hidden="true">▾</span>
        </form>
      </div>
      <nav aria-label="Main navigation"
        ><a href="#immersion">How it works</a><a href="#features">Features</a
        ><a href="#privacy">Privacy</a><a href="#languages">Languages</a
        ><a class="nav-join" href="#waitlist"
          >Join the launch list
          <svg class="ui-icon" aria-hidden="true" focusable="false">
            <use href="#i-arrow-right" /></svg></a
      ></nav>
    </header>
    <main id="main">
      <section class="hero shell" aria-labelledby="headline">
        <div class="hero-copy" id="type">
          <h1 id="headline">{esc(headline)}</h1>
          <p class="hero-lead">{esc(lead)}</p>
          <a class="cta" href="#waitlist"
            >Join the launch list
            <svg class="ui-icon" aria-hidden="true" focusable="false">
              <use href="#i-arrow-right" /></svg
          ></a>
          {route_note}
        </div>
        <figure class="conversation-example" aria-label="Example conversation with Auntie">
          <div class="conversation-scene">
            <img
              class="friends-art"
              src="/assets/friends.webp?v=000000000000"
              alt=""
              width="1120"
              height="747"
              fetchpriority="high"
            />
          </div>
          <div class="conversation-panel"
            ><section class="native-demo" id="conversation" aria-labelledby="chat-title">
              <header class="native-bar"
                ><span class="avatar" aria-hidden="true">A</span
                ><p class="chat-title" id="chat-title">Auntie</p>
                <div class="mode-pill" id="mode-toggle"
                  ><svg viewBox="0 0 24 24" aria-hidden="true" class="wave">
                    <path
                      d="M2 7q2-3 5 0t5 0 5 0 5 0M2 12q2-3 5 0t5 0 5 0 5 0M2 17q2-3 5 0t5 0 5 0 5 0"
                    /></svg
                  ><svg viewBox="0 0 24 24" aria-hidden="true" class="anchor">
                    <circle cx="12" cy="4" r="2" />
                    <path
                      d="M12 6v15M8 10h8M3 14q1 7 9 7t9-7m-18 0-1 4m1-4 4 2m14-2 1 4m-1-4-4 2"
                    /></svg
                  ><span id="mode-name">Shallow</span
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
              <div class="native-history" id="history">
                <span class="chat-date">Friday</span>
                <div class="screen-turn incoming">
                  <div class="native-bubble" data-message="check-in">
                    <span class="sr-only">Auntie wrote, </span>
                    <span class="message-text">{render_shallow_html(t0["shallow"], code, rtl)}</span>
                    <span class="stamp" aria-hidden="true">4:12 PM</span>
                  </div>
                </div>
                <div class="screen-turn outgoing">
                  <div class="native-bubble" data-message="practice-here">
                    <span class="sr-only">You wrote, </span>
                    <span class="message-text">{render_shallow_html(t1["shallow"], code, rtl)}</span>
                    <span class="stamp" aria-hidden="true"
                      >4:12 PM<span class="checks">✓✓</span></span
                    >
                  </div>
                </div>
                <div class="screen-turn incoming">
                  <div class="native-bubble" data-message="still-english">
                    <span class="sr-only">Auntie wrote, </span>
                    <span class="message-text">{render_shallow_html(t2["shallow"], code, rtl)}</span>
                    <span class="stamp" aria-hidden="true">4:13 PM</span>
                  </div>
                </div>
              </div>
              <div class="compose-area" aria-hidden="true"
                ><div class="demo-composer"
                  ><span id="draft-words">Message</span
                  ><span class="native-send"
                    ><svg viewBox="0 0 24 24"><path d="M12 20V4m-8 8 8-8 8 8" /></svg></span></div
              ></div> </section
          ></div>
          <figcaption
            ><span>{esc(caption_text)}</span
            ><button id="demo-playback" type="button" hidden
              ><svg class="ui-icon" aria-hidden="true" focusable="false">
                <use href="#i-pause" />
              </svg>
              <span>Pause animation</span></button
            ></figcaption
          >
        </figure>
      </section>

      <section class="immersion shell" id="immersion" aria-labelledby="immersion-title">
        <div class="section-intro">
          <h2 id="immersion-title">Two ways to read every message.</h2>
          <p
            >Switch between Shallow and Deep right in the chat header without losing your place or
            your draft.</p
          >
        </div>
        <div class="mode-grid">
          <article class="mode-card shallow" id="shallow">
            <div class="mode-phone">
              <div class="mode-phone-bar">
                <span class="avatar" aria-hidden="true">A</span>
                <span class="mode-phone-name">Auntie</span>
                <span class="mode-badge"
                  ><svg viewBox="0 0 24 24" aria-hidden="true">
                    <path
                      d="M2 7q2-3 5 0t5 0 5 0 5 0M2 12q2-3 5 0t5 0 5 0 5 0M2 17q2-3 5 0t5 0 5 0 5 0"
                    /></svg
                  >Shallow</span
                >
              </div>
              <div class="mode-phone-body">
                <blockquote class="app-bubble">
                  <span class="bubble-copy">{shallow_html}</span>
                  <span class="stamp" aria-hidden="true">4:14 PM</span>
                </blockquote>
                {shallow_audio}
              </div>
            </div>
            <h3>Shallow Immersion</h3>
            <p
              >Introduces at most one new {esc(name)} word per message while keeping the rest
              familiar, and repeats words you’ve already seen.</p
            >
          </article>
          <article class="mode-card deep" id="deep">
            <div class="mode-phone">
              <div class="mode-phone-bar">
                <span class="avatar" aria-hidden="true">A</span>
                <span class="mode-phone-name">Auntie</span>
                <span class="mode-badge"
                  ><svg viewBox="0 0 24 24" aria-hidden="true">
                    <circle cx="12" cy="4" r="2" />
                    <path
                      d="M12 6v15M8 10h8M3 14q1 7 9 7t9-7m-18 0-1 4m1-4 4 2m14-2 1 4m-1-4-4 2"
                    /></svg
                  >Deep</span
                >
              </div>
              <div class="mode-phone-body">
                <blockquote class="app-bubble" lang="{esc(code)}"{dir_attr}>
                  <span class="bubble-copy">{esc(bread["deep"])}</span>
                  {deep_reading_html}
                  <span class="stamp" aria-hidden="true">4:14 PM</span>
                </blockquote>
                {deep_audio}
                <details class="original-message">
                  <summary>See what Auntie wrote</summary>
                  <p>{esc(bread["original"])}</p>
                </details>
              </div>
            </div>
            <h3>Deep Immersion</h3>
            <p
              >Read the whole message in {esc(name)}. Press and hold any bubble in the app to check
              the exact original wording.</p
            >
          </article>
        </div>
      </section>

      <section class="readings shell" id="readings" aria-labelledby="readings-title">
        <div class="readings-copy">
          <h2 id="readings-title">Read any script with double-tap reading guides.</h2>
          <p
            >Learning a language with another writing system? Double-tap a message in Vipi to
            switch between the native script and a Latin reading guide right inside the bubble,
            generated locally on your phone.</p
          >
          <p class="readings-detail"
            >Built-in reading guides support Japanese (Romaji), Chinese (Pinyin with tone marks),
            Korean (Romanization), Arabic, Cyrillic (Russian, Ukrainian, Bulgarian, Belarusian,
            Macedonian), Greek, Devanagari (Hindi, Marathi), Bengali, Gujarati, Georgian, Kannada,
            Tamil, and Telugu.</p
          >
        </div>
        <div class="readings-preview" id="reading-demo">
          <div class="script-tabs" role="group" aria-label="Sample script">
            {tabs_html}
          </div>
          <div class="mode-phone reading-phone">
            <div class="mode-phone-bar">
              <span class="avatar" aria-hidden="true">A</span>
              <span class="mode-phone-name">Auntie</span>
              <span class="reading-pill" id="reading-script-label"
                >{esc(first_script_lang["script"])}</span
              >
            </div>
            <div class="mode-phone-body">
              <div
                class="app-bubble reading-bubble"
                id="reading-bubble"
                tabindex="0"
                role="button"
                aria-pressed="false"
                aria-label="Double-tap or click to toggle reading guide"
              >
                <span
                  class="bubble-copy"
                  id="reading-text"
                  lang="{esc(first_script_lang["code"])}"
                  {first_script_dir}
                  >{esc(first_script_turn["deep"])}</span
                >
                <span class="stamp" aria-hidden="true">4:14 PM</span>
              </div>
              <div class="reading-controls">
                <button type="button" class="audio-toggle" id="reading-toggle">
                  <span>Show reading guide</span>
                </button>
                <span class="reading-meaning" id="reading-meaning"
                  >“{esc(first_script_turn["original"])}”</span
                >
              </div>
            </div>
          </div>
        </div>
      </section>

      <section class="features shell" id="features" aria-labelledby="features-title">
        <div class="section-intro">
          <h2 id="features-title">Everything you expect from everyday chat.</h2>
          <p
            >Streaks, group chats, quoted replies, emoji reactions, link previews, photos, videos,
            and voice notes, built around real conversations with friends.</p
          >
        </div>
        <div class="feature-grid">
          <article class="feature-card">
            <div class="app-mock inbox-mock" aria-hidden="true">
              <img class="inbox-fish" src="/assets/mackerel.svg" alt="" width="240" height="64" />
              <div class="inbox-bar">
                <img class="inbox-mark" src="/assets/vipi.svg" alt="" width="28" height="28" />
                <span class="inbox-lang">{esc(name)} ▾</span>
                <img class="inbox-spot" src="/assets/new-chat.svg" alt="" width="44" height="26" />
              </div>
              <div class="inbox-rows">
                <div class="inbox-row">
                  <span class="avatar avatar-a">A</span>
                  <div class="inbox-meta">
                    <strong
                      >Auntie
                      <span class="streak-chip"
                        ><img
                          src="/assets/friend-streak-wave.svg"
                          alt=""
                          width="13"
                          height="13"
                        />12</span
                      ></strong
                    >
                    <span class="inbox-snippet">✓✓ {esc(bread["original"])}</span>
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
                          src="/assets/friend-streak-wave.svg"
                          alt=""
                          width="13"
                          height="13"
                        />7</span
                      ></strong
                    >
                    <span class="inbox-snippet">{esc(photo_caption)}</span>
                  </div>
                  <span class="inbox-time">2:08 PM</span>
                </div>
              </div>
            </div>
            <h3>Daily streaks &amp; per-chat languages</h3>
            <p
              >A streak day counts once you and a friend each send a message. Switch your practice
              language in the Chats bar or set a different language per conversation.</p
            >
          </article>

          <article class="feature-card">
            <div class="app-mock group-mock" aria-hidden="true">
              <div class="mode-phone-bar">
                <img
                  class="group-spot"
                  src="/assets/new-group.svg"
                  alt=""
                  width="46"
                  height="28"
                />
                <div class="group-head-text">
                  <strong>Sunday Dinner</strong>
                  <span>3 members · 5 day streak</span>
                </div>
              </div>
              <div class="group-body">
                <div class="app-bubble group-bubble">
                  <span class="sender-tag">Auntie</span>
                  <span class="bubble-copy">{esc(bread["deep"])}</span>
                </div>
                <div class="app-bubble app-bubble--out group-bubble">
                  <span class="quote-bar">Auntie: {esc(bread["original"])}</span>
                  <span class="bubble-copy">{esc(active_lang["thread"][9]["deep"])}</span>
                  <span class="reaction-chip">❤️ 2</span>
                </div>
              </div>
            </div>
            <h3>Group chats, replies &amp; reactions</h3>
            <p
              >Start a group from Chats and invite friends. Every message shows who sent it and
              supports quoted replies, emoji reactions, HTTPS link previews, and shared group
              streaks.</p
            >
          </article>

          <article class="feature-card">
            <div class="app-mock media-mock" aria-hidden="true">
              <div class="media-body">
                <div class="app-bubble media-bubble">
                  <img
                    class="chat-photo"
                    src="/assets/photo-for-maya.webp"
                    alt=""
                    width="640"
                    height="360"
                  />
                  <span class="bubble-copy" lang="{esc(code)}"{dir_attr}>{esc(photo_caption)}</span>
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
            <h3>Photos, video &amp; voice notes</h3>
            <p
              >Send photos or videos with the camera button, or hold the microphone to record a
              voice note. Media opens full-screen and is encrypted before leaving your phone.</p
            >
          </article>
        </div>
      </section>

      <section class="privacy shell" id="privacy" aria-labelledby="privacy-title">
        <div class="privacy-copy">
          <h2 id="privacy-title">Encrypted with the Signal Protocol. It stays between you.</h2>
          <p
            >Messages, photos, videos, and voice notes are encrypted end to end on your phone using
            the <a href="https://signal.org/docs/">Signal Protocol</a> before reaching Vipi’s
            relay. The relay cannot read your conversations.</p
          >
          <ul class="privacy-list">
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
          </ul>
          <div class="privacy-links">
            <a class="text-link" href="/privacy.html"
              >Read the Vipi privacy notice
              <svg class="ui-icon" aria-hidden="true" focusable="false">
                <use href="#i-arrow-right" /></svg
            ></a>
          </div>
        </div>
        <div class="privacy-visual">
          <div class="security-card" aria-label="Example encryption security number verification">
            <div class="security-head">
              <strong>Auntie · Security number</strong>
              <span class="verified-pill">✓ Verified</span>
            </div>
            <p class="security-digits" aria-hidden="true"
              >48219 73041 19504 88213<br />61047 29485 50318 14762<br />92630 47182 83519 20496</p
            >
            <p class="security-note"
              >Compare all 12 groups in person or over a trusted call to confirm your encryption
              keys match.</p
            >
          </div>
          <div class="zucker-free">
            <img
              src="/assets/zucker-free-plug-light.svg"
              alt="Certified Zucker Free — zero Meta trackers or ad SDKs"
              width="140"
              height="98"
            />
            <p
              ><strong>Certified Zucker Free.</strong> No advertising pixels, no behavioral
              profiling, and no third-party analytics cookies.</p
            >
          </div>
        </div>
      </section>

      <section class="languages shell" id="languages" aria-labelledby="languages-title">
        <h2 id="languages-title">{esc(lang_heading)}</h2>
        <p>{esc(lang_intro)}</p>
        <ul class="language-list" role="list">
          {lang_links_html}
        </ul>
      </section>

      <section class="inspiration shell" id="inspiration" aria-labelledby="inspiration-title">
        <div class="inspiration-head">
          <img
            class="inspiration-spot"
            src="/assets/settings.svg"
            alt=""
            width="96"
            height="58"
          />
          <h2 id="inspiration-title">What inspired Vipi</h2>
        </div>
        <div class="inspiration-copy">
          <p
            >Research on second-language acquisition finds that people pick up vocabulary naturally
            when they read or listen for meaning and encounter the same words repeatedly in context.
            Everyday chats with the same friends and family give you that repetition without extra
            study sessions.</p
          >
          <p
            >Vipi also draws on Doug Engelbart’s 1962 idea of augmenting human intellect: software
            that assists you while you’re in the middle of a real task, rather than pulling you out
            into separate exercises.</p
          >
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

      <section class="waitlist shell" id="waitlist" aria-labelledby="waitlist-title">
        <div class="waitlist-intro">
          <h2 id="waitlist-title">Get an email when Vipi launches</h2>
          <p>Join the launch list for iPhone and Android.</p>
        </div>
        <form class="waitlist-form" id="waitlist-form" action="/api/waitlist" method="post">
          <label for="waitlist-email">Email</label>
          <input
            id="waitlist-email"
            name="email"
            type="email"
            autocomplete="email"
            inputmode="email"
            maxlength="254"
            required
          />
          <label class="waitlist-consent"
            ><input id="waitlist-consent" name="consent" type="checkbox" value="yes" required />
            <span
              >Send me the launch email and early-access details. Unsubscribe anytime.</span
            ></label
          >
          <input type="hidden" name="landing_path" value="/" />
          <input type="hidden" name="referrer" value="" />
          <input type="hidden" name="utm_source" value="" />
          <input type="hidden" name="utm_medium" value="" />
          <input type="hidden" name="utm_campaign" value="" />
          <input type="hidden" name="utm_content" value="" />
          <input type="hidden" name="utm_term" value="" />
          <div class="waitlist-hp" aria-hidden="true"
            ><label
              >Leave this field empty
              <input name="website" type="text" tabindex="-1" autocomplete="off" /></label
          ></div>
          <button type="submit">Email me at launch</button>
          <p class="waitlist-privacy"
            >Your email is only for Vipi launch updates. We record the page and campaign source,
            with no advertising pixels or analytics cookies.
            <a href="/website-privacy.html">Website privacy</a>.</p
          >
          <p class="waitlist-status" id="waitlist-status" role="status" aria-live="polite"></p>
        </form>
      </section>
    </main>
    <footer class="shell"
      ><span>© 2026 <a href="https://fallsoft.co">Fallible Software, Co.</a></span
      ><nav aria-label="Legal and support"
        ><a href="https://api.mambovipi.app/help">Help</a><a href="/privacy.html">App privacy</a
        ><a href="/website-privacy.html">Website privacy</a><a href="/terms.html">Terms</a
        ><a href="https://api.mambovipi.app/delete-account">Delete account</a></nav
      ></footer
    >
  </body>
</html>
"""


def build():
    # 1. Generate demo-conversation.js containing all 55 language threads + reading samples
    js_payload = {
        lang["code"]: {
            "code": lang["code"],
            "slug": lang["slug"],
            "name": lang["name"],
            "rtl": lang["rtl"],
            "script": lang["script"],
            "thread": lang["thread"],
        }
        for lang in DATA
    }
    demo_js = (
        "// Generated from data/marketing-languages.json by scripts/build-homepage-routes.py\n"
        f"export const languages = {json.dumps(js_payload, ensure_ascii=False, separators=(',', ':'))};\n"
        "const activeCode = document.documentElement.dataset.lang || 'es';\n"
        "export const activeLanguage = languages[activeCode] || languages.es;\n"
        "export const thread = activeLanguage.thread;\n"
    )
    (SITE / "demo-conversation.js").write_text(demo_js)

    # 2. Generate root index.html (Spanish default) and 55 /learn/<slug>/index.html pages
    (SITE / "index.html").write_text(render_page(BY_CODE["es"], is_root=True))
    learn_dir = SITE / "learn"
    learn_dir.mkdir(exist_ok=True)
    for lang in DATA:
        dest = learn_dir / lang["slug"]
        dest.mkdir(parents=True, exist_ok=True)
        (dest / "index.html").write_text(render_page(lang, is_root=False))

    # 3. Generate sitemap.xml
    urls = ["https://mambovipi.app/"] + [
        f"https://mambovipi.app/learn/{lang['slug']}/" for lang in DATA
    ]
    sitemap = (
        '<?xml version="1.0" encoding="UTF-8"?>\n'
        '<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">\n'
        + "\n".join(f"  <url><loc>{u}</loc></url>" for u in urls)
        + "\n</urlset>\n"
    )
    (SITE / "sitemap.xml").write_text(sitemap)
    print(f"Built root index.html, {len(DATA)} /learn/<slug>/index.html pages, demo-conversation.js, and sitemap.xml")


if __name__ == "__main__":
    build()
