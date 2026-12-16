"""Reusable HTML section renderers for Vipi v1.1.1 interactive feature demos."""

from __future__ import annotations

import html


def _e(text: str) -> str:
    return html.escape(text, quote=True)


def render_masthead_nav(ui: dict[str, str], cta_target: str) -> str:
    """Render clean desktop anchor navigation and compact Download pill in masthead."""
    return f"""      <nav class="masthead-nav" aria-label="Page sections">
        <a href="#immersion" data-i18n="navDemos">{_e(ui["navDemos"])}</a>
        <a href="#voices" data-i18n="navVoices">{_e(ui["navVoices"])}</a>
        <a href="#photo-vision" data-i18n="navPhotoWeb">{_e(ui["navPhotoWeb"])}</a>
        <a href="#features" data-i18n="navMessenger">{_e(ui["navMessenger"])}</a>
        <a href="#privacy" data-i18n="navPrivacy">{_e(ui["navPrivacy"])}</a>
      </nav>
      <a class="masthead-cta" href="{_e(cta_target)}">
        <span data-i18n="cta">{_e(ui["cta"])}</span>
        <svg class="ui-icon" aria-hidden="true" focusable="false"><use href="#i-arrow-right" /></svg>
      </a>"""


def render_hero_store_actions(
    ui: dict[str, str],
    ios_url: str,
    android_url: str,
    ios_live: bool,
    android_live: bool,
) -> str:
    """Render direct App Store and Google Play conversion buttons inside the hero."""
    buttons: list[str] = []
    if ios_live:
        buttons.append(
            f'<a class="store-btn store-btn--primary" href="{_e(ios_url)}" '
            'target="_blank" rel="noopener noreferrer">'
            '<svg class="ui-icon" aria-hidden="true" focusable="false"><use href="#i-ios" /></svg>'
            '<span class="store-btn-copy">'
            '<span class="store-btn-kicker">App Store</span>'
            f'<strong data-i18n="iosMeta">{_e(ui["iosMeta"])}</strong>'
            "</span></a>"
        )
    if android_live:
        buttons.append(
            f'<a class="store-btn store-btn--secondary" href="{_e(android_url)}" '
            'target="_blank" rel="noopener noreferrer">'
            '<svg class="ui-icon" aria-hidden="true" focusable="false"><use href="#i-android" /></svg>'
            '<span class="store-btn-copy">'
            '<span class="store-btn-kicker">Google Play</span>'
            f'<strong data-i18n="androidMeta">{_e(ui["androidMeta"])}</strong>'
            "</span></a>"
        )
    if not buttons:
        return ""
    return (
        '          <div class="hero-store-row" role="group" aria-label="Download Vipi">\n'
        f"            {' '.join(buttons)}\n"
        "          </div>\n"
        f'          <p class="hero-trust" data-i18n="heroBadge">{_e(ui["heroBadge"])}</p>'
    )


def render_immersion_playground(
    ui: dict[str, str],
    shallow_desc: str,
    deep_desc: str,
) -> str:
    """Render the interactive Shallow <-> Medium <-> Deep Chat-Native Immersion Playground."""
    return f"""      <section class="immersion shell" id="immersion" aria-labelledby="immersion-title">
        <div class="immersion-layout" id="immersion-playground">
          <div class="immersion-sidebar">
            <h2 id="immersion-title" data-i18n="immersionTitle">{_e(ui["immersionTitle"])}</h2>
            <p class="immersion-lead" data-i18n="immersionInteractiveLead">{_e(ui["immersionInteractiveLead"])}</p>

            <div class="pg-control-group">
              <div class="script-tabs pg-lang-tabs" role="group" aria-label="Interactive chat language">
                <button type="button" class="script-tab is-active" data-pg-lang="es" aria-pressed="true">Español</button>
                <button type="button" class="script-tab" data-pg-lang="ja" aria-pressed="false">日本語</button>
                <button type="button" class="script-tab" data-pg-lang="fr" aria-pressed="false">Français</button>
                <button type="button" class="script-tab" data-pg-lang="ar" aria-pressed="false">العربية</button>
                <button type="button" class="script-tab" data-pg-lang="sw" aria-pressed="false">Kiswahili</button>
              </div>
            </div>

            <div class="pg-depth-box" role="group" aria-label="Immersion depth">
              <div class="pg-depth-pills">
                <button type="button" class="pg-depth-btn is-active" data-pg-depth="shallow" aria-pressed="true">
                  <svg class="pg-depth-ico" viewBox="0 0 24 24" aria-hidden="true"><path d="M2 8q2.5-3 5 0t5 0 5 0 5 0M2 15q2.5-3 5 0t5 0 5 0 5 0"/></svg>
                  <span data-i18n="shallowName">{_e(ui["shallowName"])}</span>
                </button>
                <button type="button" class="pg-depth-btn" data-pg-depth="medium" aria-pressed="false">
                  <svg class="pg-depth-ico" viewBox="0 0 24 24" aria-hidden="true"><path d="M2 7q2.5-3 5 0t5 0 5 0 5 0M2 12q2.5-3 5 0t5 0 5 0 5 0M2 17q2.5-3 5 0t5 0 5 0 5 0"/></svg>
                  <span data-i18n="mediumName">{_e(ui["mediumName"])}</span>
                </button>
                <button type="button" class="pg-depth-btn" data-pg-depth="deep" aria-pressed="false">
                  <svg class="pg-depth-ico" viewBox="0 0 24 24" aria-hidden="true"><circle cx="12" cy="4.5" r="2"/><path d="M12 6.5v13.5M8 10.5h8M4 14.5q1 6 8 6t8-6"/></svg>
                  <span data-i18n="deepName">{_e(ui["deepName"])}</span>
                </button>
              </div>
              <div class="pg-meter-row">
                <div class="pg-meter-track" aria-hidden="true"><span class="pg-meter-fill" data-pg-meter style="width:33%"></span></div>
                <span class="pg-meter-caption" data-pg-caption>1 new word per text</span>
              </div>
            </div>
          </div>

          <div class="pg-phone-wrap" dir="ltr">
            <div class="pg-phone" role="region" aria-label="Interactive immersion chat demo">
              <div class="pg-phone-top">
                <span class="avatar avatar-m" data-pg-avatar aria-hidden="true">M</span>
                <div class="pg-contact-meta">
                  <strong data-pg-contact>Maya</strong>
                  <span class="pg-streak-pill" aria-label="Daily streak">🔥 <span data-pg-streak>14</span></span>
                </div>
                <span class="pg-lang-chip" data-pg-lang-chip>Español</span>
                <div class="pg-top-actions">
                  <button type="button" class="pg-mini-pill is-on" data-pg-reading aria-pressed="true" hidden>Aa</button>
                  <button type="button" class="pg-mini-pill" data-pg-peek aria-pressed="false" data-i18n="originalBadge">{_e(ui.get("originalBadge", "Original"))}</button>
                </div>
              </div>

              <div class="pg-thread" data-pg-thread aria-live="polite">
                <div class="pg-turn pg-turn--in">
                  <div class="pg-bubble">
                    <div class="pg-bubble-text">Still up for <button type="button" class="pg-word-token" data-clip="es-cafe" lang="es">café</button> before the movie?</div>
                    <span class="pg-stamp">4:11 PM</span>
                  </div>
                </div>
                <div class="pg-turn pg-turn--out">
                  <div class="pg-bubble">
                    <div class="pg-bubble-text">Yes! Grabbing my <button type="button" class="pg-word-token" data-clip="es-llaves" lang="es">llaves</button> right now</div>
                    <span class="pg-stamp">4:12 PM<span class="checks">✓✓</span></span>
                  </div>
                </div>
                <div class="pg-turn pg-turn--in">
                  <div class="pg-bubble">
                    <div class="pg-bubble-text">Meet me by the <button type="button" class="pg-word-token" data-clip="es-parque" lang="es">parque</button> at five!</div>
                    <span class="pg-stamp">4:13 PM</span>
                  </div>
                </div>
                <div class="pg-turn pg-turn--out">
                  <div class="pg-bubble">
                    <div class="pg-bubble-text">Can I bring fresh <button type="button" class="pg-word-token" data-clip="es-pan" lang="es">pan</button> for <button type="button" class="pg-word-token" data-clip="es-cena" lang="es">cena</button>?</div>
                    <span class="pg-stamp">4:14 PM<span class="checks">✓✓</span></span>
                  </div>
                </div>
              </div>

              <div class="pg-popover" data-pg-popover hidden role="region" aria-label="Word breakdown">
                <div class="pg-pop-head">
                  <div class="pg-pop-words">
                    <strong class="pg-pop-word" data-pg-pop-word>café</strong>
                    <span class="pg-pop-ipa" data-pg-pop-ipa>/kafe/</span>
                  </div>
                  <button type="button" class="pg-pop-close" data-pg-pop-close aria-label="Close word card">×</button>
                </div>
                <div class="pg-pop-body">
                  <span class="pg-pop-gloss" data-pg-pop-gloss>coffee</span>
                  <button type="button" class="pg-pop-play" data-pg-pop-play>
                    <svg viewBox="0 0 16 16" aria-hidden="true"><path d="M2.5 6.2h2.7l3.3-2.8v9.2L5.2 9.8H2.5V6.2Z" fill="currentColor"/><path d="M11 5.6a3.4 3.4 0 0 1 0 4.8M12.9 3.8a6 6 0 0 1 0 8.4" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round"/></svg>
                    <span>Hear native voice</span>
                  </button>
                </div>
                <span class="pg-pop-speaker" data-pg-pop-speaker>Native speaker · Studio</span>
              </div>

              <div class="pg-compose-dock">
                <div class="pg-reply-chips" data-pg-reply-chips role="group" aria-label="Try a live reply preview"></div>
                <div class="pg-live-preview">
                  <div class="pg-live-meta">
                    <span class="pg-live-kicker">✨ Live reply preview</span>
                    <span class="pg-live-en" data-pg-compose-en>Typing: “Bringing coffee &amp; bread!”</span>
                  </div>
                  <div class="pg-live-bar">
                    <span class="pg-live-target" data-pg-compose-target lang="es">¡Llevo café y pan!</span>
                    <button type="button" class="pg-live-hear" data-pg-compose-hear data-clip="es-cafe" aria-label="Hear live preview">
                      <svg viewBox="0 0 16 16" aria-hidden="true"><path d="M2.5 6.2h2.7l3.3-2.8v9.2L5.2 9.8H2.5V6.2Z" fill="currentColor"/><path d="M11 5.6a3.4 3.4 0 0 1 0 4.8" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round"/></svg>
                    </button>
                  </div>
                </div>
              </div>
            </div>
            <p class="pg-foot-hint">Tap any highlighted word above for instant gloss, IPA &amp; real studio voice</p>
          </div>

          <div class="pg-explain-grid">
            <article class="pg-explain-card" id="shallow">
              <h3 data-i18n="shallowHeading">{_e(ui["shallowHeading"])}</h3>
              <p data-i18n="shallowDesc" data-pg-shallow-desc>{_e(shallow_desc)}</p>
            </article>
            <article class="pg-explain-card" id="deep">
              <h3 data-i18n="deepHeading">{_e(ui["deepHeading"])}</h3>
              <p data-i18n="deepDesc" data-pg-deep-desc>{_e(deep_desc)}</p>
            </article>
          </div>
        </div>
      </section>"""


def render_voices_studio(ui: dict[str, str]) -> str:
    """Render the Flagship Native Human Pronunciation Studio (Broadcast DSP v3)."""
    return f"""      <section class="voices-section shell" id="voices" aria-labelledby="voices-title">
        <div class="voices-stage" id="voices-studio">
          <div class="voices-head">
            <div class="voices-head-copy">
              <div class="voices-badges">
                <span class="voices-offline-pill" data-i18n="voicesOfflineBadge">{_e(ui["voicesOfflineBadge"])}</span>
                <span class="voices-dsp-pill">Broadcast DSP v3 · −16 LUFS</span>
              </div>
              <h2 id="voices-title" data-i18n="voicesTitle">{_e(ui["voicesTitle"])}</h2>
              <p data-i18n="voicesLead">{_e(ui["voicesLead"])}</p>
            </div>
            <button type="button" class="voices-credits-btn" data-open-credits data-i18n="voicesCreditsBtn">{_e(ui["voicesCreditsBtn"])}</button>
          </div>

          <div class="vs-lang-bar" dir="ltr" role="group" aria-label="Native voice pack language">
            <button type="button" class="vs-lang-pill is-active" data-vs-lang="es" aria-pressed="true">Español</button>
            <button type="button" class="vs-lang-pill" data-vs-lang="ja" aria-pressed="false">日本語</button>
            <button type="button" class="vs-lang-pill" data-vs-lang="fr" aria-pressed="false">Français</button>
            <button type="button" class="vs-lang-pill" data-vs-lang="ar" aria-pressed="false">العربية</button>
            <button type="button" class="vs-lang-pill" data-vs-lang="de" aria-pressed="false">Deutsch</button>
            <button type="button" class="vs-lang-pill" data-vs-lang="sw" aria-pressed="false">Kiswahili</button>
            <span class="vs-lang-more">+59 more</span>
          </div>

          <div class="vs-player-card" dir="ltr">
            <div class="vs-player-top">
              <span class="vs-region-tag"><i class="vs-dot" aria-hidden="true"></i><span data-vs-region>Spanish · Broadcast DSP v3</span></span>
              <span class="vs-pack-size" data-vs-pack-size>23.4 MB · 8,407 words · 100% offline</span>
            </div>

            <div class="vs-mode-row">
              <div class="vs-mode-pills" role="group" aria-label="Playback speed mode">
                <button type="button" class="vs-mode-btn is-active" data-vs-mode="normal" aria-pressed="true" data-i18n="voicesModeNormal">{_e(ui["voicesModeNormal"])}</button>
                <button type="button" class="vs-mode-btn" data-vs-mode="slow" aria-pressed="false" data-i18n="voicesModeSlow">{_e(ui["voicesModeSlow"])}</button>
                <button type="button" class="vs-mode-btn" data-vs-mode="words" aria-pressed="false" data-i18n="voicesModeWords">{_e(ui["voicesModeWords"])}</button>
              </div>
              <button type="button" class="vs-cycle-btn" data-vs-cycle>Tap to cycle · 1.0× Native</button>
            </div>

            <div class="vs-phrase-wrap" data-vs-phrase aria-label="Interactive phrase words"></div>
            <p class="vs-phrase-gloss" data-vs-gloss>“Hello! Coffee &amp; bread tomorrow at the park — thank you.”</p>

            <div class="vs-wave-row">
              <button type="button" class="vs-play-btn" data-vs-play aria-pressed="false" aria-label="Play native human phrase">
                <svg class="vs-ico-play" viewBox="0 0 24 24" aria-hidden="true"><path d="M7 5.5v13l11-6.5-11-6.5Z" fill="currentColor"/></svg>
                <svg class="vs-ico-stop" viewBox="0 0 24 24" aria-hidden="true"><rect x="6" y="6" width="4" height="12" rx="1" fill="currentColor"/><rect x="14" y="6" width="4" height="12" rx="1" fill="currentColor"/></svg>
              </button>
              <div class="vs-waveform" data-vs-waveform aria-hidden="true"></div>
            </div>

            <div class="vs-player-foot">
              <span class="vs-speaker-meta" data-vs-speaker>Speaker: Nicolas Lopez de Silanes WMFr · −16.0 LUFS · CC-BY-SA-4.0</span>
              <button type="button" class="vs-inline-credit" data-open-credits>CC attribution ↗</button>
            </div>
          </div>

          <div class="vs-word-grid" data-vs-cards dir="ltr" role="group" aria-label="Tap any word to hear native studio speaker"></div>
        </div>
      </section>"""


def render_photo_ocr_and_browser_panes() -> str:
    """Render the interactive Photo OCR and Sandboxed Immersion Browser panes inside #photo-vision."""
    return """          <div class="pw-pane" data-pw-pane="ocr" hidden>
            <div class="script-tabs pw-sub-tabs" role="group" aria-label="Photo OCR sample language">
              <button type="button" class="script-tab is-active" data-ocr-lang="es" aria-pressed="true">Español</button>
              <button type="button" class="script-tab" data-ocr-lang="ja" aria-pressed="false">日本語</button>
              <button type="button" class="script-tab" data-ocr-lang="fr" aria-pressed="false">Français</button>
              <button type="button" class="script-tab" data-ocr-lang="ar" aria-pressed="false">العربية</button>
            </div>
            <div class="photo-viewer ocr-viewer">
              <div class="photo-viewer-bar">
                <div class="photo-viewer-sender">
                  <span class="avatar avatar-m" aria-hidden="true">M</span>
                  <span class="photo-viewer-meta">
                    <strong>Maya · Café Sign</strong>
                    <span>On-device Vision OCR</span>
                  </span>
                </div>
                <span class="photo-dock-privacy">Zero cloud upload</span>
              </div>
              <div class="ocr-board">
                <div class="ocr-board-head">
                  <strong class="ocr-shop-title" data-ocr-shop lang="es">CAFETERÍA EL SOL</strong>
                  <span class="ocr-shop-sub" data-ocr-sub>Madrid · Abierto hoy 08:00</span>
                </div>
                <div class="ocr-hotspot-list" data-ocr-list role="group" aria-label="Detected text lines in photo"></div>
              </div>
              <div class="photo-viewer-dock ocr-dock">
                <button type="button" class="photo-dock-main" data-ocr-hear data-clip="es-cafe">
                  <span class="photo-dock-icon" aria-hidden="true">
                    <svg viewBox="0 0 16 16" focusable="false"><path d="M2.5 6.2h2.7l3.3-2.8v9.2L5.2 9.8H2.5V6.2Z" fill="currentColor"/><path d="M11 5.6a3.4 3.4 0 0 1 0 4.8M12.9 3.8a6 6 0 0 1 0 8.4" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round"/></svg>
                  </span>
                  <span class="photo-dock-words">
                    <strong class="photo-dock-target" data-ocr-res-word>Café con leche</strong>
                    <span class="photo-dock-reading" data-ocr-res-read hidden></span>
                    <span class="photo-dock-sep" aria-hidden="true">→</span>
                    <span class="photo-dock-gloss" data-ocr-res-gloss>Coffee with milk</span>
                  </span>
                </button>
                <span class="photo-dock-privacy">On-device OCR</span>
              </div>
            </div>
            <p class="gesture-hint pw-pane-hint">Tap any line on the sign to inspect OCR translation &amp; hear real native speech</p>
          </div>

          <div class="pw-pane" data-pw-pane="browser" hidden>
            <div class="pw-browser-controls">
              <div class="script-tabs pw-sub-tabs" role="group" aria-label="Immersion Browser language">
                <button type="button" class="script-tab is-active" data-br-lang="es" aria-pressed="true">Español</button>
                <button type="button" class="script-tab" data-br-lang="ja" aria-pressed="false">日本語</button>
                <button type="button" class="script-tab" data-br-lang="fr" aria-pressed="false">Français</button>
                <button type="button" class="script-tab" data-br-lang="ar" aria-pressed="false">العربية</button>
              </div>
              <div class="br-depth-toggle" role="group" aria-label="Reader immersion depth">
                <button type="button" class="br-depth-btn is-active" data-br-depth="shallow" aria-pressed="true">Shallow</button>
                <button type="button" class="br-depth-btn" data-br-depth="deep" aria-pressed="false">Deep</button>
              </div>
            </div>
            <div class="photo-viewer br-viewer">
              <div class="br-chrome">
                <span class="br-url-pill"><span aria-hidden="true">🔒</span> <span data-br-url>cafeteria-guia.es/manana</span></span>
                <span class="photo-dock-privacy">Sandboxed · No cookies</span>
              </div>
              <article class="br-article">
                <span class="br-kicker">IN-CHAT IMMERSION READER</span>
                <h3 class="br-title" data-br-title>A Morning Ritual: Fresh Coffee &amp; Warm Bread</h3>
                <p class="br-body" data-br-body></p>
              </article>
              <div class="photo-viewer-dock br-gloss-dock" data-br-gloss-bar>
                <button type="button" class="photo-dock-main" data-br-gloss-play data-clip="es-cafe">
                  <span class="photo-dock-icon" aria-hidden="true">
                    <svg viewBox="0 0 16 16" focusable="false"><path d="M2.5 6.2h2.7l3.3-2.8v9.2L5.2 9.8H2.5V6.2Z" fill="currentColor"/><path d="M11 5.6a3.4 3.4 0 0 1 0 4.8M12.9 3.8a6 6 0 0 1 0 8.4" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round"/></svg>
                  </span>
                  <span class="photo-dock-words">
                    <strong class="photo-dock-target" data-br-gloss-word>café</strong>
                    <span class="photo-dock-reading" data-br-gloss-ipa>/kafe/</span>
                    <span class="photo-dock-sep" aria-hidden="true">·</span>
                    <span class="photo-dock-gloss" data-br-gloss-meaning>coffee</span>
                  </span>
                </button>
                <span class="photo-dock-privacy">Isolated WebView</span>
              </div>
            </div>
            <p class="gesture-hint pw-pane-hint">Tap any highlighted word in the article for instant gloss &amp; native voice — zero trackers</p>
          </div>"""


def render_messenger_studio(ui: dict[str, str]) -> str:
    """Render the interactive Private Messenger Studio (Groups 250, Voice Notes, Calls, Replies & Shared Plans)."""
    return f"""      <section class="features shell" id="features" aria-labelledby="features-title">
        <div class="section-intro">
          <h2 id="features-title" data-i18n="featuresTitle">{_e(ui["featuresTitle"])}</h2>
          <p data-i18n="featuresLead">{_e(ui["featuresLead"])}</p>
        </div>

        <div class="messenger-studio" id="messenger-studio">
          <div class="ms-tabs" role="group" aria-label="Messenger feature demos">
            <button type="button" class="script-tab is-active" data-ms-tab="groups" aria-pressed="true" data-i18n="messengerTabGroups">{_e(ui["messengerTabGroups"])}</button>
            <button type="button" class="script-tab" data-ms-tab="voice" aria-pressed="false" data-i18n="messengerTabVoice">{_e(ui["messengerTabVoice"])}</button>
            <button type="button" class="script-tab" data-ms-tab="calls" aria-pressed="false" data-i18n="messengerTabCalls">{_e(ui["messengerTabCalls"])}</button>
            <button type="button" class="script-tab" data-ms-tab="replies" aria-pressed="false" data-i18n="messengerTabReplies">{_e(ui["messengerTabReplies"])}</button>
          </div>

          <div class="ms-grid">
            <div class="ms-stage" dir="ltr">
              <div class="ms-pane" data-ms-pane="groups">
                <div class="ms-phone">
                  <div class="ms-phone-bar">
                    <span class="avatar avatar-a" aria-hidden="true">SD</span>
                    <div class="ms-bar-meta">
                      <strong>Sunday Dinner <span class="pg-streak-pill">🔥 12</span></strong>
                      <span>6 members · Up to 250 · Signal E2EE</span>
                    </div>
                    <button type="button" class="ms-mode-pill" data-grp-mode aria-pressed="true">⚓ Deep</button>
                  </div>
                  <div class="ms-chat-body">
                    <div class="app-bubble group-bubble" data-grp-quote-target>
                      <span class="sender-tag">Maya</span>
                      <span class="bubble-copy" data-grp-shallow="What time are we meeting for cena tonight?" data-grp-deep="¿A qué hora nos vemos para la cena hoy?">¿A qué hora nos vemos para la cena hoy?</span>
                    </div>
                    <div class="app-bubble app-bubble--out group-bubble">
                      <button type="button" class="quote-bar ms-quote-btn" data-grp-quote-jump>Maya: What time are we meeting for dinner tonight?</button>
                      <span class="bubble-copy" data-grp-shallow="Heading out with fresh pan right now!" data-grp-deep="¡Ya voy saliendo con el pan recién hecho!">¡Ya voy saliendo con el pan recién hecho!</span>
                      <div class="ms-rx-row">
                        <button type="button" class="reaction-chip ms-rx-btn" data-rx-btn data-rx-emoji="❤️" data-rx-count="3" aria-pressed="false">❤️ 3</button>
                        <button type="button" class="reaction-chip ms-rx-btn" data-rx-btn data-rx-emoji="🙌" data-rx-count="2" aria-pressed="false">🙌 2</button>
                        <button type="button" class="reaction-chip ms-rx-btn" data-rx-btn data-rx-emoji="☕" data-rx-count="1" aria-pressed="false">☕ 1</button>
                      </div>
                    </div>
                    <div class="app-bubble group-bubble">
                      <span class="sender-tag">Leo</span>
                      <span class="bubble-copy" data-grp-shallow="Save me a seat by the parque!" data-grp-deep="¡Guárdame sitio cerca del parque!">¡Guárdame sitio cerca del parque!</span>
                    </div>
                  </div>
                  <p class="ms-phone-foot">Tap reactions to react · Tap quoted reply to highlight · Toggle Shallow/Deep</p>
                </div>
              </div>

              <div class="ms-pane" data-ms-pane="voice" hidden>
                <div class="ms-phone">
                  <div class="ms-phone-bar">
                    <span class="avatar avatar-m" aria-hidden="true">L</span>
                    <div class="ms-bar-meta">
                      <strong data-vn-sender>Leo</strong>
                      <span>Encrypted voice note · On-device captions</span>
                    </div>
                    <div class="ms-mini-langs" role="group" aria-label="Voice note language">
                      <button type="button" class="ms-lang-dot is-active" data-vn-lang="es" aria-pressed="true">ES</button>
                      <button type="button" class="ms-lang-dot" data-vn-lang="ja" aria-pressed="false">JA</button>
                      <button type="button" class="ms-lang-dot" data-vn-lang="fr" aria-pressed="false">FR</button>
                    </div>
                  </div>
                  <div class="ms-chat-body">
                    <div class="ms-vn-card">
                      <div class="ms-vn-row">
                        <button type="button" class="ms-vn-play" data-vn-play aria-label="Play encrypted voice note">▶</button>
                        <span class="ms-vn-bars" data-vn-bars aria-hidden="true"><i></i><i></i><i></i><i></i><i></i><i></i><i></i><i></i><i></i><i></i><i></i><i></i><i></i><i></i><i></i><i></i><i></i><i></i><i></i><i></i><i></i><i></i><i></i><i></i><i></i><i></i><i></i><i></i></span>
                        <span class="voice-time">0:04</span>
                      </div>
                      <div class="ms-vn-actions">
                        <button type="button" class="ms-caption-pill is-on" data-vn-caption-toggle aria-pressed="true">CC Live captions &amp; translation</button>
                        <span class="ms-local-badge">On-device · E2EE</span>
                      </div>
                      <div class="ms-vn-captions" data-vn-caption-box>
                        <p class="ms-vn-orig" data-vn-orig lang="es">“¡Hola! Traigo café y pan para el parque.”</p>
                        <p class="ms-vn-trans" data-vn-trans>“Hi! I’m bringing coffee and bread for the park.”</p>
                      </div>
                    </div>
                  </div>
                  <p class="ms-phone-foot">Tap play to hear studio voice note audio with synchronized progress</p>
                </div>
              </div>

              <div class="ms-pane" data-ms-pane="calls" hidden>
                <div class="ms-phone ms-phone--call">
                  <div class="ms-call-top">
                    <span class="ms-call-pill">🔒 Signal E2EE Voice Call</span>
                    <span class="ms-call-codec">DTLS-SRTP · Opus</span>
                  </div>
                  <div class="ms-call-center">
                    <div class="ms-call-avatar-ring">
                      <span class="avatar avatar-m ms-call-avatar" aria-hidden="true">M</span>
                    </div>
                    <strong class="ms-call-name">Maya</strong>
                    <span class="ms-call-status" data-call-status>04:18 · Signal DTLS-SRTP encrypted</span>
                    <div class="ms-call-fingerprint" data-call-fingerprint hidden>
                      <span>Verified keys:</span>
                      <code>48219 · 73041 · 19504 · 88213</code>
                    </div>
                  </div>
                  <div class="ms-call-controls">
                    <button type="button" class="ms-call-btn" data-call-mute aria-pressed="false">🎙 Mute</button>
                    <button type="button" class="ms-call-btn is-on" data-call-speaker aria-pressed="true">🔊 Speaker</button>
                    <button type="button" class="ms-call-btn" data-call-verify aria-pressed="false">🛡 Verify</button>
                  </div>
                </div>
              </div>

              <div class="ms-pane" data-ms-pane="replies" hidden>
                <div class="ms-phone">
                  <div class="ms-phone-bar">
                    <span class="avatar avatar-a" aria-hidden="true">LW</span>
                    <div class="ms-bar-meta">
                      <strong>Lisbon Weekend</strong>
                      <span>Replies, reactions &amp; shared plans · E2EE</span>
                    </div>
                  </div>
                  <div class="ms-plan-pills" role="group" aria-label="Collaborative plan types">
                    <button type="button" class="ms-plan-pill is-active" data-plan-kind="poll" aria-pressed="true">Poll</button>
                    <button type="button" class="ms-plan-pill" data-plan-kind="split" aria-pressed="false">Split-a-Tab</button>
                    <button type="button" class="ms-plan-pill" data-plan-kind="trip" aria-pressed="false">Trip</button>
                    <button type="button" class="ms-plan-pill" data-plan-kind="checklist" aria-pressed="false">Checklist</button>
                  </div>
                  <div class="ms-chat-body">
                    <div class="ms-plan-card" data-plan-card>
                      <div class="ms-plan-head">
                        <strong data-plan-title>Saturday brunch spot?</strong>
                        <span class="ms-plan-meta" data-plan-meta>Live poll · 7 votes</span>
                      </div>
                      <div class="ms-plan-items" data-plan-items>
                        <button type="button" class="ms-plan-opt is-picked" data-plan-opt="0" aria-pressed="true"><span class="ms-plan-fill" style="width: 57%"></span><span class="ms-plan-row"><span>✓ Café Fabrica</span><strong>4</strong></span></button>
                        <button type="button" class="ms-plan-opt" data-plan-opt="1" aria-pressed="false"><span class="ms-plan-fill" style="width: 29%"></span><span class="ms-plan-row"><span>Pastéis de Belém</span><strong>2</strong></span></button>
                        <button type="button" class="ms-plan-opt" data-plan-opt="2" aria-pressed="false"><span class="ms-plan-fill" style="width: 14%"></span><span class="ms-plan-row"><span>Mercado da Ribeira</span><strong>1</strong></span></button>
                      </div>
                    </div>
                    <div class="app-bubble app-bubble--out group-bubble">
                      <button type="button" class="quote-bar ms-quote-btn" data-plan-quote-jump data-plan-quote>Poll: Saturday brunch spot? — Café Fabrica leads</button>
                      <span class="bubble-copy" data-plan-reply>Count me in — grabbing <mark lang="es">café</mark> at 10!</span>
                      <div class="ms-rx-row">
                        <button type="button" class="reaction-chip ms-rx-btn" data-rx-btn data-rx-emoji="🔥" data-rx-count="3" aria-pressed="false">🔥 3</button>
                        <button type="button" class="reaction-chip ms-rx-btn" data-rx-btn data-rx-emoji="🙌" data-rx-count="2" aria-pressed="false">🙌 2</button>
                        <button type="button" class="reaction-chip ms-rx-btn" data-rx-btn data-rx-emoji="❤️" data-rx-count="4" aria-pressed="false">❤️ 4</button>
                      </div>
                    </div>
                  </div>
                  <p class="ms-phone-foot" data-plan-foot>Tap any option to vote, split, upvote stops, or check off items</p>
                </div>
              </div>
            </div>

            <div class="ms-highlights">
              <article class="ms-highlight-card">
                <h3 data-i18n="feat1Title">{_e(ui["feat1Title"])}</h3>
                <p data-i18n="feat1Body">{_e(ui["feat1Body"])}</p>
              </article>
              <article class="ms-highlight-card">
                <h3 data-i18n="feat2Title">{_e(ui["feat2Title"])}</h3>
                <p data-i18n="feat2Body">{_e(ui["feat2Body"])}</p>
              </article>
              <article class="ms-highlight-card">
                <h3 data-i18n="feat3Title">{_e(ui["feat3Title"])}</h3>
                <p data-i18n="feat3Body">{_e(ui["feat3Body"])}</p>
              </article>
            </div>
          </div>
        </div>
      </section>"""


def render_privacy_flow() -> str:
    """Render the interactive Zero-Knowledge On-Device Privacy Architecture Flow."""
    return """          <div class="privacy-flow" id="privacy-flow" role="region" aria-label="Zero-knowledge architecture explorer">
            <div class="priv-nodes" role="group" aria-label="Inspect privacy hops">
              <button type="button" class="priv-node is-active" data-priv-node="device" aria-pressed="true">
                <span class="priv-node-num">1</span>
                <strong>Your Phone</strong>
                <span>Signal + Bergamot / ML Kit / .vpack</span>
              </button>
              <span class="priv-arrow" aria-hidden="true">→</span>
              <button type="button" class="priv-node" data-priv-node="relay" aria-pressed="false">
                <span class="priv-node-num">2</span>
                <strong>Vipi Relay</strong>
                <span>Ciphertext only · 0 B plaintext</span>
              </button>
              <span class="priv-arrow" aria-hidden="true">→</span>
              <button type="button" class="priv-node" data-priv-node="friend" aria-pressed="false">
                <span class="priv-node-num">3</span>
                <strong>Friend’s Phone</strong>
                <span>Verified E2EE decryption</span>
              </button>
            </div>
            <div class="priv-detail-card" aria-live="polite">
              <div class="priv-detail-head">
                <strong data-priv-detail-title>Your Phone — Full Plaintext &amp; On-Device AI</strong>
                <span class="verified-pill" data-priv-detail-badge>100% Local</span>
              </div>
              <p data-priv-detail-body>Messages are encrypted via Signal Protocol (X3DH + Double Ratchet) before leaving your phone. Translation (Bergamot / ML Kit), photo labels &amp; OCR, reading guides, and .vpack native voice packs all execute locally — zero cloud translation calls.</p>
            </div>
          </div>"""


def render_download_qr_card(ui: dict[str, str]) -> str:
    """Render the self-hosted iOS / Android scannable QR handoff card."""
    return f"""        <div class="download-qr-card" id="download-qr" dir="ltr">
          <div class="qr-tabs" role="group" aria-label="QR store platform">
            <button type="button" class="qr-tab is-active" data-qr-platform="ios" aria-pressed="true">iOS</button>
            <button type="button" class="qr-tab" data-qr-platform="android" aria-pressed="false">Android</button>
          </div>
          <div class="qr-frame">
            <img
              data-qr-img
              src="/assets/qr-ios.svg?v=000000000000"
              data-src-ios="/assets/qr-ios.svg?v=000000000000"
              data-src-android="/assets/qr-android.svg?v=000000000000"
              alt="QR code for iOS App Store"
              width="132"
              height="132"
              loading="lazy"
              decoding="async"
            />
          </div>
          <p class="qr-label" data-i18n="downloadQrLabel">{_e(ui["downloadQrLabel"])}</p>
          <span class="qr-caption" data-qr-caption>App Store · iPhone &amp; iPad</span>
        </div>"""


def render_voice_credits_dialog() -> str:
    """Render accessible native <dialog> for CC-BY / CC0 / CC-BY-SA voice attributions."""
    return """    <dialog class="credits-dialog" id="voice-credits-dialog" aria-labelledby="credits-dialog-title">
      <div class="credits-dialog-head">
        <div>
          <h2 id="credits-dialog-title">Native Voice Credits &amp; Licenses</h2>
          <p>Every interactive pronunciation sample on this page uses verified open-licensed recordings from real human speakers, normalized via Vipi’s Broadcast DSP v3 pipeline.</p>
        </div>
        <button type="button" class="credits-close-btn" data-credits-close aria-label="Close voice credits">×</button>
      </div>
      <div class="credits-dialog-body">
        <div class="credits-notices" data-credits-notices></div>
        <div class="credits-list" data-credits-list></div>
      </div>
    </dialog>"""
