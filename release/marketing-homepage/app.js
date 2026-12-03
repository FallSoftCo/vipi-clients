import {
  activeLanguage as initialPair,
  allLangs,
  buildPairConversation,
  langBySlug,
  languages,
  localeUI,
  localeUrls,
  pathForPair,
  uiStrings as initialUiStrings,
} from './demo-conversation.js?v=5f921fee6de7';
import { initializeWaitlist } from './waitlist.js?v=b633e88bfdcc';

function escapeHtml(text) {
  return String(text)
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&#39;');
}

function pairFromUrl(pathname, search) {
  const cleanPath = pathname.replace(/\/+$/, '') || '/';
  const params = new URLSearchParams(search || '');
  const fromParam = params.get('from');
  let fromCode = 'en';
  let toCode = 'es';
  let isRoot = false;

  if (cleanPath === '/') {
    isRoot = true;
  } else if (cleanPath === '/learn/english') {
    fromCode = 'es';
    toCode = 'en';
  } else if (cleanPath.startsWith('/learn/english/from/')) {
    const slug = cleanPath.slice('/learn/english/from/'.length);
    const meta = langBySlug(slug);
    if (meta && meta.src && meta.c !== 'en') fromCode = meta.c;
    else fromCode = 'es';
    toCode = 'en';
  } else if (cleanPath.startsWith('/learn/')) {
    const slug = cleanPath.slice('/learn/'.length);
    const meta = langBySlug(slug);
    if (meta && meta.tgt) toCode = meta.c;
  } else {
    toCode = document.documentElement.dataset.lang || 'es';
    fromCode = document.documentElement.dataset.source || 'en';
  }

  if (fromParam) {
    const resolved = langBySlug(fromParam);
    if (resolved && resolved.src) {
      fromCode = resolved.c;
      isRoot = false;
    }
  }
  if (fromCode === toCode) {
    fromCode = toCode === 'es' ? 'en' : 'es';
    isRoot = false;
  }
  return { fromCode, toCode, isRoot: isRoot && fromCode === 'en' && toCode === 'es' };
}

function initializeConversation(firstPair, firstUi) {
  const byId = (id) => document.getElementById(id);
  const panel = byId('conversation');
  const history = byId('history');
  const modePill = byId('mode-toggle');
  const hand = modePill.querySelector('.gesture');
  const draftWords = byId('draft-words');
  const playback = byId('demo-playback');
  let activePair = firstPair;
  let thread = firstPair.thread;
  let ui = firstUi;
  let userPaused = false;
  const reduced = matchMedia('(prefers-reduced-motion: reduce)');
  const stream = document.createElement('div');
  stream.className = 'chat-stream';
  const rows = new Map();
  for (const button of history.querySelectorAll('[data-message]')) {
    rows.set(button.dataset.message, button.closest('.screen-turn'));
  }
  stream.append(...Array.from(history.children));
  history.append(stream);

  let frames = [];
  function buildFrames() {
    frames = [];
    const modeExample = thread.findIndex((message) => message.id === 'bring-bread');
    function frame(position, phase, deep, delay, words = '') {
      frames.push({ position, phase, deep, delay, words });
    }
    for (let position = 0; position < thread.length; position++) {
      const message = thread[position];
      const next = thread[position + 1];
      const deep = position > modeExample;
      frame(
        position,
        message.sender === 'You' ? 'send' : 'receive',
        deep,
        position < 3 ? 1500 : 2300,
      );
      if (position === modeExample) {
        frame(position, 'mode', true, 1800);
        frame(position, 'hear', true, 2100);
        frame(position, 'original', true, 2400);
        frame(position, 'read', true, 1200);
      }
      if (!next) {
        frame(position, 'read', deep, 4200);
        continue;
      }
      const replyIsDeep = position >= modeExample;
      if (next.sender === 'Auntie') {
        frame(position, 'typing', replyIsDeep, 1450);
        continue;
      }
      let typed = '';
      for (const character of next.original) {
        typed += character;
        const pause = /[,?.!]/.test(character)
          ? 145
          : character === ' '
            ? 75
            : 40 + (character.codePointAt(0) % 26);
        frame(position, 'compose', replyIsDeep, typed === next.original ? 560 : pause, typed);
      }
    }
  }
  buildFrames();

  let step = 0;
  let visible = false;
  let timer = 0;
  let started = 0;
  let remaining = frames[0].delay;
  let position = 2;
  let modeDeep = false;
  let phase = 'read';

  function drawText(el, message, force = false) {
    const original = phase === 'original' && message === thread[position];
    const face = original ? 'original' : modeDeep ? 'deep' : 'shallow';
    if (!force && el.dataset.face === face) return;
    el.dataset.face = face;
    el.lang = face === 'deep' ? activePair.code : activePair.baseCode;
    el.dir =
      face === 'deep' ? (activePair.rtl ? 'rtl' : 'ltr') : activePair.baseRtl ? 'rtl' : 'ltr';
    if (face !== 'shallow') {
      el.textContent = message[face];
      return;
    }
    const [before, word, after] = message.shallow;
    if (!word) {
      el.textContent = before + after;
      return;
    }
    const mark = document.createElement('mark');
    mark.lang = activePair.code;
    mark.dir = activePair.rtl ? 'rtl' : 'ltr';
    mark.textContent = word;
    if (/^\p{L}+$/u.test(word)) mark.className = 'single-word';
    el.replaceChildren(before, mark, after);
  }

  function bubble(m) {
    const out = m.sender === 'You';
    const row = document.createElement('div');
    const b = document.createElement('div');
    row.className = 'screen-turn ' + (out ? 'outgoing' : 'incoming');
    row.dataset.sender = m.sender;
    b.className = 'native-bubble';
    b.dataset.message = m.id;
    const txt = document.createElement('span');
    txt.className = 'message-text';
    const stamp = document.createElement('span');
    stamp.className = 'stamp';
    stamp.setAttribute('aria-hidden', 'true');
    stamp.append(m.clock);
    if (out) {
      const checks = document.createElement('span');
      checks.className = 'checks';
      checks.textContent = '✓✓';
      stamp.append(checks);
    }
    const sender = document.createElement('span');
    sender.className = 'sr-only';
    sender.textContent = m.sender + ' wrote, ';
    b.append(sender, txt, stamp);
    row.append(b);
    drawText(txt, m, true);
    return row;
  }

  const typing = document.createElement('div');
  typing.className = 'typing';
  typing.setAttribute('aria-hidden', 'true');
  const typingText = document.createTextNode(ui.typing || 'Auntie is typing');
  typing.append(typingText, document.createElement('i'));
  const gesture = hand.cloneNode(true);
  const soundHint = document.createElement('span');
  soundHint.className = 'sound-hint';
  soundHint.setAttribute('aria-hidden', 'true');
  soundHint.textContent = ui.listenHint || 'Listen';
  const dates = new Map();
  const initialDate = stream.querySelector('.chat-date');
  if (initialDate) dates.set(thread[0].day, initialDate);

  function renderRows() {
    // Keep enough preceding turns to fill the clipped illustration at every supported width.
    const selected = thread.slice(Math.max(0, position - 9), position + 1);
    const keep = new Set(selected.map((message) => message.id));
    for (const [id, row] of rows) {
      if (!keep.has(id)) {
        row.remove();
        rows.delete(id);
      }
    }
    const days = new Set(selected.map((message) => message.day));
    for (const [day, date] of dates) {
      if (!days.has(day)) {
        date.remove();
        dates.delete(day);
      }
    }
    for (const message of selected) {
      if (!dates.has(message.day)) {
        const date = document.createElement('span');
        date.className = 'chat-date';
        date.textContent = message.day;
        dates.set(message.day, date);
        stream.append(date);
      }
      if (rows.has(message.id)) continue;
      const row = bubble(message);
      rows.set(message.id, row);
      stream.append(row);
    }
    panel.dataset.turn = String(position + 1);
  }

  function draw(force = false) {
    panel.dataset.stage = phase;
    panel.classList.toggle('deep-view', modeDeep);
    byId('mode-name').textContent = modeDeep ? ui.deepName || 'Deep' : ui.shallowName || 'Shallow';
    for (const message of thread.slice(Math.max(0, position - 9), position + 1)) {
      const el = rows.get(message.id)?.querySelector('.message-text');
      if (el) drawText(el, message, force);
    }
  }

  let modeTransition = null;
  function finishModeTransition() {
    if (!modeTransition) return;
    const { animations, ghosts, buttons } = modeTransition;
    modeTransition = null;
    for (const animation of animations) animation.cancel();
    for (const ghost of ghosts) ghost.remove();
    for (const button of buttons) button.classList.remove('changing-face');
  }

  function measureFace(el) {
    const button = el.closest('.native-bubble');
    return {
      width: button.offsetWidth,
      height: button.offsetHeight,
      x: el.offsetLeft,
      y: el.offsetTop,
      textWidth: el.offsetWidth,
    };
  }

  function drawModeChange() {
    finishModeTransition();
    const phrases = [...history.querySelectorAll('.message-text')];
    if (!phrases.length || !phrases[0].animate || reduced.matches) {
      draw();
      return;
    }
    const viewport = history.getBoundingClientRect();
    const previous = phrases.map((el) => {
      const bounds = el.getBoundingClientRect();
      const onscreen = bounds.bottom >= viewport.top - 64 && bounds.top <= viewport.bottom + 64;
      return {
        el,
        old: measureFace(el),
        face: el.dataset.face,
        copy: onscreen ? el.cloneNode(true) : null,
      };
    });
    draw();
    const next = previous.map(({ el }) => measureFace(el));
    const state = { animations: [], ghosts: [], buttons: [] };
    modeTransition = state;
    const timing = { duration: 340, easing: 'cubic-bezier(.28,.04,.22,1)', fill: 'both' };
    function animate(el, keyFrames) {
      state.animations.push(el.animate(keyFrames, timing));
    }
    for (const [i, { el, old, face, copy }] of previous.entries()) {
      if (face === el.dataset.face) continue;
      const end = next[i];
      const button = el.closest('.native-bubble');
      button.classList.add('changing-face');
      state.buttons.push(button);
      const size = (metrics) => ({ width: metrics.width + 'px', height: metrics.height + 'px' });
      animate(button, [size(old), size(end)]);
      if (!copy) continue;
      copy.classList.add('departing-face');
      copy.setAttribute('aria-hidden', 'true');
      copy.removeAttribute('id');
      button.append(copy);
      state.ghosts.push(copy);
      const handoff = 0.4;
      function faceTrack(firstFace, box) {
        function at(fraction, firstVisible, offset) {
          const distance = firstFace ? fraction / handoff : (1 - fraction) / (1 - handoff);
          const nearSwitch = Math.min(1, Math.max(0, distance));
          const visibleSide = firstFace === firstVisible;
          return {
            ...box,
            offset,
            opacity: visibleSide ? 1 - 0.22 * nearSwitch : 0,
            transform: 'translateY(' + (firstFace ? -1 : 1) * nearSwitch * 2 + 'px)',
          };
        }
        return [
          at(0, true, 0),
          at(handoff, true, handoff),
          at(handoff, false, handoff),
          at(1, false, 1),
        ];
      }
      animate(
        copy,
        faceTrack(true, { left: old.x + 'px', top: old.y + 'px', width: old.textWidth + 'px' }),
      );
      animate(el, faceTrack(false, { width: end.textWidth + 'px' }));
    }
    Promise.allSettled(state.animations.map((animation) => animation.finished)).then(() => {
      if (modeTransition === state) finishModeTransition();
    });
  }

  function snapshot() {
    const top = history.getBoundingClientRect().top;
    return new Map(
      [...stream.children]
        .filter((el) => el.getBoundingClientRect().bottom >= top)
        .map((el) => [el, el.getBoundingClientRect().top]),
    );
  }

  function settle(before, arrival) {
    for (const [el, y] of before) {
      if (!el.isConnected) continue;
      const delta = y - el.getBoundingClientRect().top;
      if (Math.abs(delta) > 1 && el.animate)
        el.animate([{ transform: 'translateY(' + delta + 'px)' }, { transform: 'translateY(0)' }], {
          duration: 370,
          easing: 'cubic-bezier(.2,.72,.25,1)',
        });
    }
    if (arrival && arrival.animate)
      arrival.animate([{ transform: 'translateY(12px) scale(.985)' }, { transform: 'none' }], {
        duration: 320,
        easing: 'cubic-bezier(.18,.8,.23,1)',
      });
  }

  function clearCues() {
    typing.remove();
    gesture.remove();
    soundHint.remove();
    draftWords.textContent = ui.draftWord || 'Message';
    const pending = stream.querySelector('.checks[data-pending]');
    if (pending) {
      pending.textContent = '✓✓';
      delete pending.dataset.pending;
    }
  }

  function displayFrame() {
    const next = frames[step];
    const changed = position !== next.position;
    const wasPhase = phase;
    const changesMode = next.deep !== modeDeep;
    if (next.phase === 'compose' && wasPhase === 'compose' && !changed) {
      draftWords.textContent = next.words;
      return;
    }
    const before = snapshot();
    position = next.position;
    modeDeep = next.deep;
    phase = next.phase;
    clearCues();
    if (changed) renderRows();
    if (changesMode) drawModeChange();
    else draw();
    const row = rows.get(thread[position].id);
    const target = row.querySelector('.native-bubble');
    if (phase === 'typing') stream.append(typing);
    if (phase === 'compose') {
      draftWords.textContent = next.words;
    }
    if (phase === 'send') {
      const check = target.querySelector('.checks');
      if (check) {
        check.textContent = '✓';
        check.dataset.pending = 'true';
      }
    }
    if (phase === 'original') target.append(gesture);
    if (phase === 'hear') row.append(soundHint);
    if (
      changed ||
      phase === 'typing' ||
      wasPhase === 'typing' ||
      phase === 'mode' ||
      phase === 'original' ||
      wasPhase === 'original'
    ) {
      if (!changesMode) settle(before, changed ? row : phase === 'typing' ? typing : null);
    }
  }

  function cancelTick() {
    if (!timer) return;
    clearTimeout(timer);
    remaining = Math.max(10, remaining - (performance.now() - started));
    timer = 0;
  }

  function schedule() {
    const active = visible && !document.hidden && !reduced.matches && !userPaused;
    panel.classList.toggle('running', active);
    if (!active) {
      cancelTick();
      return;
    }
    if (timer) return;
    started = performance.now();
    timer = setTimeout(() => {
      timer = 0;
      step = (step + 1) % frames.length;
      remaining = frames[step].delay;
      displayFrame();
      schedule();
    }, remaining);
  }

  function reset() {
    cancelTick();
    finishModeTransition();
    clearCues();
    step = frames.findIndex((frame) => frame.position === 2);
    remaining = 5000;
    position = 2;
    playback.hidden = reduced.matches;
    phase = 'read';
    modeDeep = false;
    renderRows();
    panel.classList.toggle('enhanced', !reduced.matches);
    if (reduced.matches) draw(true);
    else displayFrame();
    schedule();
  }

  function updatePlaybackLabel() {
    const span = playback.querySelector('span');
    if (span) {
      span.textContent = userPaused
        ? ui.resume || 'Resume animation'
        : ui.pause || 'Pause animation';
    }
    const useEl = playback.querySelector('use');
    if (useEl) useEl.setAttribute('href', userPaused ? '#i-play' : '#i-pause');
  }

  if ('IntersectionObserver' in window) {
    playback.addEventListener('click', () => {
      userPaused = !userPaused;
      updatePlaybackLabel();
      schedule();
    });
    reset();
    new IntersectionObserver(([entry]) => {
      visible = entry.isIntersecting;
      schedule();
    }).observe(panel);
    reduced.addEventListener('change', reset);
    document.addEventListener('visibilitychange', schedule);
    window.addEventListener('pagehide', cancelTick);
    window.addEventListener('pageshow', schedule);
  }

  return {
    setPair(nextPair, nextUi) {
      activePair = nextPair;
      thread = nextPair.thread;
      ui = nextUi;
      typingText.data = ui.typing || 'Auntie is typing';
      soundHint.textContent = ui.listenHint || 'Listen';
      cancelTick();
      finishModeTransition();
      rows.clear();
      dates.clear();
      stream.replaceChildren();
      buildFrames();
      updatePlaybackLabel();
      reset();
    },
    setUi(nextUi) {
      ui = nextUi;
      typingText.data = ui.typing || 'Auntie is typing';
      soundHint.textContent = ui.listenHint || 'Listen';
      if (phase !== 'compose') draftWords.textContent = ui.draftWord || 'Message';
      byId('mode-name').textContent = modeDeep
        ? ui.deepName || 'Deep'
        : ui.shallowName || 'Shallow';
      updatePlaybackLabel();
    },
  };
}

function createAudioController() {
  let currentAudio = null;
  let lastRenderKey = `${initialPair.code}|${initialUiStrings.hearWord || ''}|${initialUiStrings.hearSentence || ''}`;

  function bindMp3(container, ui) {
    const audio = container.querySelector('audio');
    const button = container.querySelector('button');
    if (!audio || !button) return;
    const label = button.querySelector('span');
    const playLabel = label.textContent.trim();
    const feedback = container.querySelector('.audio-feedback');
    if (!audio.canPlayType('audio/mpeg')) return;

    audio.hidden = true;
    button.hidden = false;
    function updateButton() {
      label.textContent = audio.paused ? playLabel : ui.pauseAudio || 'Pause audio';
      button.querySelector('use').setAttribute('href', audio.paused ? '#i-play' : '#i-pause');
    }
    audio.addEventListener('play', () => {
      if (currentAudio && currentAudio !== audio) currentAudio.pause();
      currentAudio = audio;
      updateButton();
    });
    audio.addEventListener('pause', updateButton);
    audio.addEventListener('ended', updateButton);
    button.addEventListener('click', async () => {
      if (!audio.paused) {
        audio.pause();
        return;
      }
      feedback.textContent = '';
      try {
        await audio.play();
      } catch (error) {
        if (error.name !== 'AbortError')
          feedback.textContent = 'Couldn’t play the sample. Try again.';
      }
    });
  }

  function bindSpeech(wrap) {
    if (!('speechSynthesis' in window)) return;
    const btn = wrap.querySelector('[data-speak]');
    const fallback = wrap.querySelector('[data-speak-fallback]');
    if (!btn) return;
    btn.hidden = false;
    if (fallback) fallback.hidden = true;
    btn.addEventListener('click', () => {
      window.speechSynthesis.cancel();
      const utterance = new SpeechSynthesisUtterance(btn.dataset.speak);
      utterance.lang = 'en-US';
      window.speechSynthesis.speak(utterance);
    });
  }

  for (const sample of document.querySelectorAll('[data-pronunciation]'))
    bindMp3(sample, initialUiStrings);
  for (const wrap of document.querySelectorAll('[data-speak-wrap]')) bindSpeech(wrap);

  function mountSlot(slotId, toCode, toName, isSentence, ui) {
    const slot = document.getElementById(slotId);
    if (!slot) return;
    if (toCode === 'es') {
      const mp3 = isSentence
        ? '/assets/voice/bread-request-3ec8fb0d4a.mp3'
        : '/assets/voice/pan-8d37837e74.mp3';
      const aria = isSentence
        ? 'Spanish pronunciation of the full message'
        : 'Spanish pronunciation of pan';
      const btnText = isSentence
        ? ui.hearSentence || 'Hear the sentence'
        : ui.hearWord || 'Hear the word';
      slot.innerHTML =
        `<div class="pronunciation" data-pronunciation>` +
        `<button class="audio-toggle" type="button" hidden>` +
        `<svg class="ui-icon" aria-hidden="true"><use href="#i-play" /></svg>` +
        `<span>${escapeHtml(btnText)}</span>` +
        `</button>` +
        `<audio controls preload="none" aria-label="${escapeHtml(aria)}">` +
        `<source src="${mp3}" type="audio/mpeg" />` +
        `<a href="${mp3}">${escapeHtml(btnText)}</a>` +
        `</audio>` +
        `<span class="audio-feedback" role="status"></span>` +
        `</div>`;
      bindMp3(slot.firstElementChild, ui);
    } else if (toCode === 'en') {
      const text = isSentence ? 'Can you bring the bread for dinner?' : 'bread';
      const btnText = isSentence
        ? ui.hearSentence || 'Hear the sentence'
        : ui.hearWord || 'Hear the word';
      const note = isSentence
        ? ui.hearNoteDeepEn ||
          'On iPhone and Android, Vipi speaks English aloud locally without sending audio to a translation server.'
        : ui.hearNoteEn ||
          ui.hearNote ||
          'Tap any message in the app to hear English spoken locally on your phone.';
      slot.innerHTML =
        `<div class="pronunciation" data-speak-wrap>` +
        `<button class="audio-toggle" type="button" data-speak="${escapeHtml(text)}" hidden>` +
        `<svg class="ui-icon" aria-hidden="true"><use href="#i-play" /></svg>` +
        `<span>${escapeHtml(btnText)}</span>` +
        `</button>` +
        `<span class="voice-note" data-speak-fallback>${escapeHtml(note)}</span>` +
        `</div>`;
      bindSpeech(slot.firstElementChild);
    } else if (!isSentence) {
      const note = (
        ui.hearNoteTpl || 'Tap any message in the app to hear {target} spoken locally.'
      ).replace('{target}', toName);
      const sampleLabel = ui.hearNoteSample || 'Hear Spanish sample';
      slot.innerHTML =
        `<p class="voice-note">${escapeHtml(note)} ` +
        `<a href="/learn/spanish/#immersion">${escapeHtml(sampleLabel)}</a>.</p>`;
    } else {
      const note = (
        ui.hearNoteDeepTpl ||
        'On iPhone and Android, Vipi speaks {target} aloud on your phone without sending audio to a translation server.'
      ).replace('{target}', toName);
      slot.innerHTML = `<p class="voice-note">${escapeHtml(note)}</p>`;
    }
  }

  return {
    refresh(toCode, toName, ui) {
      const renderKey = `${toCode}|${ui.hearWord || ''}|${ui.hearSentence || ''}|${ui.hearNoteSample || ''}`;
      if (renderKey === lastRenderKey) return;
      lastRenderKey = renderKey;
      if (currentAudio) {
        currentAudio.pause();
        currentAudio = null;
      }
      if ('speechSynthesis' in window) window.speechSynthesis.cancel();
      mountSlot('shallow-audio-slot', toCode, toName, false, ui);
      mountSlot('deep-audio-slot', toCode, toName, true, ui);
    },
  };
}

function initializeReadingDemo(firstUi) {
  const root = document.getElementById('reading-demo');
  if (!root) return { setUi() {} };
  const tabs = [...root.querySelectorAll('.script-tab')];
  const bubble = document.getElementById('reading-bubble');
  const text = document.getElementById('reading-text');
  const scriptLabel = document.getElementById('reading-script-label');
  const toggle = document.getElementById('reading-toggle');
  const meaning = document.getElementById('reading-meaning');
  if (!tabs.length || !bubble || !text || !scriptLabel || !toggle || !meaning) {
    return { setUi() {} };
  }

  let ui = firstUi;
  let currentCode = tabs.find((t) => t.classList.contains('is-active'))?.dataset.scriptCode || 'ja';
  let showReading = false;

  function render() {
    const lang = languages[currentCode] || languages.ja;
    const turn = lang.thread[4];
    scriptLabel.textContent = lang.script || lang.name;
    meaning.textContent = '“' + turn.original + '”';
    if (showReading && turn.reading) {
      text.textContent = turn.reading;
      text.lang = 'en';
      text.dir = 'ltr';
      toggle.querySelector('span').textContent = (ui.showScriptTpl || 'Show {lang} script').replace(
        '{lang}',
        lang.name,
      );
    } else {
      text.textContent = turn.deep;
      text.lang = lang.code;
      text.dir = lang.rtl ? 'rtl' : 'ltr';
      toggle.querySelector('span').textContent = ui.showGuide || 'Show reading guide';
    }
    bubble.setAttribute('aria-pressed', String(showReading));
    for (const tab of tabs) {
      const active = tab.dataset.scriptCode === currentCode;
      tab.classList.toggle('is-active', active);
      tab.setAttribute('aria-pressed', String(active));
    }
  }

  for (const tab of tabs) {
    tab.addEventListener('click', () => {
      currentCode = tab.dataset.scriptCode;
      showReading = false;
      render();
    });
  }

  function flip() {
    showReading = !showReading;
    render();
  }

  toggle.addEventListener('click', flip);
  bubble.addEventListener('click', flip);
  bubble.addEventListener('keydown', (event) => {
    if (event.key === 'Enter' || event.key === ' ') {
      event.preventDefault();
      flip();
    }
  });

  return {
    setUi(nextUi) {
      ui = nextUi;
      render();
    },
  };
}

function setShallowElement(el, shallow, pair) {
  const [before, word, after] = shallow;
  el.lang = pair.baseCode;
  el.dir = pair.baseRtl ? 'rtl' : 'ltr';
  if (!word) {
    el.textContent = before + after;
    return;
  }
  const mark = document.createElement('mark');
  mark.lang = pair.code;
  mark.dir = pair.rtl ? 'rtl' : 'ltr';
  mark.textContent = word;
  el.replaceChildren(before, mark, after);
}

function setBubbleReading(bubbleEl, readingText) {
  let readingEl = bubbleEl.querySelector('.bubble-reading');
  if (!readingText) {
    if (readingEl) readingEl.remove();
    return;
  }
  if (!readingEl) {
    readingEl = document.createElement('span');
    readingEl.className = 'bubble-reading';
    const stamp = bubbleEl.querySelector('.stamp');
    if (stamp) bubbleEl.insertBefore(readingEl, stamp);
    else bubbleEl.append(readingEl);
  }
  readingEl.textContent = readingText;
}

function computeCopy(pair, loc, isRoot) {
  const from = pair.from;
  const to = pair.to;
  const auntie = loc.auntie || 'Auntie';
  const toIsEn = to.c === 'en';
  const fromIsEn = from.c === 'en';

  let headline;
  let heroLead;
  let waitlistIntro;
  let shallowDesc;
  let deepDesc;
  let heroCaption;
  let routeNote;
  let pageTitle;

  if (fromIsEn && !toIsEn) {
    headline = isRoot
      ? loc.headlineRoot || 'Learn a language as you chat.'
      : (loc.headlineTpl || 'Learn {target} as you chat.').replace('{target}', to.n);
    heroLead = isRoot ? loc.leadRoot : (loc.leadTpl || '').replaceAll('{target}', to.n);
    waitlistIntro = isRoot
      ? loc.waitlistIntroRoot
      : (loc.waitlistIntroTpl || '').replace('{target}', to.n);
    shallowDesc = (loc.shallowDescTpl || '').replace('{target}', to.n);
    deepDesc = (loc.deepDescTpl || '').replaceAll('{target}', to.n);
    heroCaption = isRoot
      ? 'Auntie texts in Spanish. You see English.'
      : `Auntie texts in ${to.cp}. You see ${to.n}.`;
    routeNote = isRoot
      ? 'Previewing Spanish below. Pick any of <a href="#languages">55 languages</a> above, or <a href="/learn/english/">learn English from any of 58 native languages</a>.'
      : `Showing <strong>${escapeHtml(to.n)}</strong>. Switch in the header, <a href="#languages">choose any of Vipi’s other 54 languages</a>, or <a href="/learn/english/">learn English from ${escapeHtml(to.n)}</a>.`;
    pageTitle = isRoot ? 'Vipi — Learn a language as you chat.' : `Vipi — ${headline}`;
  } else if (toIsEn) {
    headline = loc.headlineEn || `Learn English from ${from.n} as you chat.`;
    heroLead = loc.leadEn || '';
    waitlistIntro = loc.waitlistIntroEn || '';
    shallowDesc = loc.shallowDescEn || '';
    deepDesc = loc.deepDescEn || '';
    heroCaption = loc.captionEn || `Auntie writes in ${from.n}. You see English.`;
    routeNote = loc.routeNoteEn || '';
    pageTitle = loc.pageTitle || `Vipi — ${headline} (${from.nn} → English)`;
  } else {
    headline = loc.headlineAny || `Learn ${to.n} as you chat.`;
    heroLead = loc.leadAny || '';
    waitlistIntro = loc.waitlistIntroAny || '';
    shallowDesc = loc.shallowDescAny || '';
    deepDesc = loc.deepDescAny || '';
    heroCaption = `${auntie} · ${from.nn} → ${to.n}`;
    const allTargetsLabel = loc.otherLangsAll || 'All 55 target languages';
    const targetAnchor = document.getElementById('languages') ? '#languages' : '#from-languages';
    routeNote = `<strong>${escapeHtml(from.nn)} → ${escapeHtml(to.n)}</strong> · <a href="${targetAnchor}">${escapeHtml(allTargetsLabel)}</a>`;
    pageTitle = `Vipi — ${headline} (${from.nn} → ${to.n})`;
  }

  let langHeading = '';
  let langIntro = '';
  if (document.getElementById('languages')) {
    if (isRoot) {
      langHeading = loc.langHeadingRoot || '';
      langIntro = loc.langIntroRoot || '';
    } else if (toIsEn) {
      langHeading = loc.langHeadingHub || '';
      langIntro = loc.langIntroHub || '';
    } else {
      langHeading = (loc.langHeadingTpl || 'Practice {target}, or any of 55 languages').replace(
        '{target}',
        to.n,
      );
      langIntro = (loc.langIntroTpl || '').replaceAll('{target}', to.n);
    }
  }

  return {
    ...loc,
    headline,
    heroLead,
    waitlistIntro,
    shallowDesc,
    deepDesc,
    heroCaption,
    routeNote,
    langHeading,
    langIntro,
    calloutHeading: loc.englishCalloutHead || loc.otherLangsCta,
    calloutLink: loc.englishCalloutLink || loc.otherLangsAll,
    pageTitle,
  };
}

function applyLocaleAndPreviews(pair, loc, isRoot) {
  const copy = computeCopy(pair, loc, isRoot);
  const rootEl = document.documentElement;
  const toIsEn = pair.to.c === 'en';
  rootEl.lang = copy.htmlLang || 'en';
  rootEl.dir = copy.rtlUI ? 'rtl' : 'ltr';
  rootEl.dataset.source = pair.from.c;
  rootEl.dataset.lang = pair.to.c;
  rootEl.dataset.mode = toIsEn ? 'english-from' : 'target';
  rootEl.dataset.route = isRoot ? 'root' : toIsEn ? 'english-from-' + pair.from.s : pair.to.s;

  document.title = copy.pageTitle;
  const metaDesc = document.querySelector('meta[name="description"]');
  if (metaDesc && copy.heroLead) metaDesc.setAttribute('content', copy.heroLead);
  const canonical = document.querySelector('link[rel="canonical"]');
  if (canonical) {
    const cleanUrl = 'https://mambovipi.app' + pathForPair(pair.from.c, pair.to.c, isRoot);
    canonical.setAttribute('href', cleanUrl);
  }

  const sourceSelect = document.getElementById('source-language-select');
  const targetSelect = document.getElementById('header-language-select');
  if (sourceSelect) {
    sourceSelect.value = pair.from.s;
    if (copy.fromSelectLabel) sourceSelect.setAttribute('aria-label', copy.fromSelectLabel);
  }
  if (targetSelect) {
    targetSelect.value = pair.to.s;
    if (copy.toSelectLabel) targetSelect.setAttribute('aria-label', copy.toSelectLabel);
  }

  for (const el of document.querySelectorAll('[data-i18n]')) {
    const key = el.dataset.i18n;
    if (copy[key] !== undefined && copy[key] !== '') el.textContent = copy[key];
  }
  for (const el of document.querySelectorAll('[data-i18n-html]')) {
    const key = el.dataset.i18nHtml;
    if (copy[key] !== undefined && copy[key] !== '') el.innerHTML = copy[key];
  }
  for (const listEl of document.querySelectorAll('[data-i18n-bullets="privacyBullets"]')) {
    const bullets = copy.privacyBullets;
    if (Array.isArray(bullets) && bullets.length) {
      const items = listEl.querySelectorAll('li');
      bullets.forEach((htmlText, idx) => {
        if (items[idx]) items[idx].innerHTML = htmlText;
      });
    }
  }

  // Update preview cards across Shallow, Deep, Chats mock, Sunday Dinner, and Photo card
  const bread = pair.thread[4];
  const lastTurn = pair.thread[9];
  const shallowCopy = document.querySelector('[data-preview="bread-shallow"]');
  if (shallowCopy) setShallowElement(shallowCopy, bread.shallow, pair);

  const deepWrap = document.querySelector('[data-preview="bread-deep-wrap"]');
  const deepCopy = document.querySelector('[data-preview="bread-deep"]');
  if (deepWrap && deepCopy) {
    deepWrap.lang = pair.code;
    deepWrap.dir = pair.rtl ? 'rtl' : 'ltr';
    deepCopy.textContent = bread.deep;
    setBubbleReading(deepWrap, bread.reading || '');
  }

  const origEl = document.querySelector('[data-preview="bread-original"]');
  if (origEl) {
    origEl.lang = pair.baseCode;
    origEl.dir = pair.baseRtl ? 'rtl' : 'ltr';
    origEl.textContent = bread.original;
  }

  const inboxLang = document.querySelector('[data-preview="inbox-lang"]');
  if (inboxLang) inboxLang.textContent = pair.to.n + ' ▾';

  const inboxSnippet = document.querySelector('[data-preview="inbox-snippet"]');
  if (inboxSnippet) {
    inboxSnippet.lang = pair.baseCode;
    inboxSnippet.dir = pair.baseRtl ? 'rtl' : 'ltr';
    inboxSnippet.textContent = '✓✓ ' + bread.original;
  }

  const photoSnippet = document.querySelector('[data-preview="photo-snippet"]');
  if (photoSnippet) {
    if (toIsEn) {
      photoSnippet.lang = pair.baseCode;
      photoSnippet.dir = pair.baseRtl ? 'rtl' : 'ltr';
      photoSnippet.textContent = pair.sourcePhotoCaption;
    } else {
      photoSnippet.lang = pair.code;
      photoSnippet.dir = pair.rtl ? 'rtl' : 'ltr';
      photoSnippet.textContent = pair.photoCaption;
    }
  }

  const groupQ = document.querySelector('[data-preview="group-q"]');
  if (groupQ) {
    groupQ.lang = pair.code;
    groupQ.dir = pair.rtl ? 'rtl' : 'ltr';
    groupQ.textContent = bread.deep;
  }

  const groupQuote = document.querySelector('[data-preview="group-quote"]');
  if (groupQuote) {
    groupQuote.lang = pair.baseCode;
    groupQuote.dir = pair.baseRtl ? 'rtl' : 'ltr';
    groupQuote.textContent = (copy.auntie || 'Auntie') + ': ' + bread.original;
  }

  const groupA = document.querySelector('[data-preview="group-a"]');
  if (groupA) {
    groupA.lang = pair.code;
    groupA.dir = pair.rtl ? 'rtl' : 'ltr';
    groupA.textContent = lastTurn.deep;
  }

  const mediaCap = document.querySelector('[data-preview="media-caption"]');
  if (mediaCap) {
    mediaCap.lang = pair.code;
    mediaCap.dir = pair.rtl ? 'rtl' : 'ltr';
    mediaCap.textContent = pair.photoCaption;
    const mediaBubble = mediaCap.closest('.media-bubble');
    if (mediaBubble) setBubbleReading(mediaBubble, pair.photoReading || '');
  }

  // Update aria-current markers in bottom language grids
  for (const li of document.querySelectorAll(
    '#languages [data-language] a, #from-languages [data-language] a',
  )) {
    const code = li.parentElement.dataset.language;
    if (!isRoot && code === pair.to.c) li.setAttribute('aria-current', 'page');
    else li.removeAttribute('aria-current');
  }
  for (const li of document.querySelectorAll('[data-source-language] a')) {
    const code = li.parentElement.dataset.sourceLanguage;
    if (code === pair.from.c) li.setAttribute('aria-current', 'page');
    else li.removeAttribute('aria-current');
  }
}

const initialState = pairFromUrl(location.pathname, location.search);
let currentFrom = initialState.fromCode;
let currentTo = initialState.toCode;
let currentIsRoot = initialState.isRoot;

const conversationCtrl = initializeConversation(initialPair, initialUiStrings);
const audioCtrl = createAudioController();
const readingCtrl = initializeReadingDemo(initialUiStrings);
const waitlistCtrl = initializeWaitlist(initialUiStrings);

const localeCache = new Map();
let activeSwitchToken = 0;

async function fetchLocale(code) {
  const key = localeUrls[code] ? code : 'en';
  if (localeCache.has(key)) return localeCache.get(key);
  const url = localeUrls[key];
  const promise = fetch(url, { credentials: 'same-origin' })
    .then((res) => (res.ok ? res.json() : null))
    .catch(() => null);
  localeCache.set(key, promise);
  const data = await promise;
  if (!data) localeCache.delete(key);
  return data;
}

async function applyPair(nextFrom, nextTo, nextRoot, options = {}) {
  const { push = false, hash = '' } = options;
  if (nextFrom === nextTo) {
    nextFrom = nextTo === 'es' ? 'en' : 'es';
    nextRoot = false;
  }
  const token = ++activeSwitchToken;
  currentFrom = nextFrom;
  currentTo = nextTo;
  currentIsRoot = Boolean(nextRoot && nextFrom === 'en' && nextTo === 'es');

  const pair = buildPairConversation(nextFrom, nextTo);
  const immediateUi = localeUI[nextFrom] || localeUI.en;

  if (push) {
    const nextPath = pathForPair(nextFrom, nextTo, currentIsRoot) + (hash ? '#' + hash : '');
    const currPath = location.pathname + location.search + location.hash;
    if (currPath !== nextPath) {
      history.pushState({ from: nextFrom, to: nextTo, isRoot: currentIsRoot }, '', nextPath);
    }
    window.dispatchEvent(
      new CustomEvent('vipi:routechange', {
        detail: { from: nextFrom, to: nextTo, path: nextPath },
      }),
    );
  }

  conversationCtrl.setPair(pair, immediateUi);
  audioCtrl.refresh(pair.code, pair.to.n, immediateUi);
  readingCtrl.setUi(immediateUi);
  waitlistCtrl?.setI18n?.(immediateUi);

  if (hash) {
    const target = document.getElementById(hash);
    if (target) target.scrollIntoView({ behavior: 'smooth' });
  }

  const fullLocale = await fetchLocale(nextFrom);
  if (token !== activeSwitchToken || !fullLocale) return;

  applyLocaleAndPreviews(pair, fullLocale, currentIsRoot);
  conversationCtrl.setUi(fullLocale);
  audioCtrl.refresh(pair.code, pair.to.n, fullLocale);
  readingCtrl.setUi(fullLocale);
  waitlistCtrl?.setI18n?.(fullLocale);
}

// If initial page loaded with ?from=<slug> (e.g. /learn/japanese/?from=spanish), hydrate prose & previews immediately without pushing history
const ssrMode = document.documentElement.dataset.mode || 'target';
const ssrSource = document.documentElement.dataset.source || 'en';
const ssrLang = document.documentElement.dataset.lang || 'es';
if (currentFrom !== ssrSource || currentTo !== (ssrMode === 'english-from' ? 'en' : ssrLang)) {
  applyPair(currentFrom, currentTo, currentIsRoot, { push: false });
} else if (currentFrom === 'en' && localeCache.size === 0) {
  // Keep EN dropdown aria/selection crisp without blocking paint
  const srcSelect = document.getElementById('source-language-select');
  const tgtSelect = document.getElementById('header-language-select');
  if (srcSelect) srcSelect.value = allLangs[currentFrom]?.s || 'english';
  if (tgtSelect) tgtSelect.value = allLangs[currentTo]?.s || 'spanish';
}

const targetSelect = document.getElementById('header-language-select');
const sourceSelect = document.getElementById('source-language-select');

if (targetSelect) {
  targetSelect.addEventListener('change', () => {
    const meta = langBySlug(targetSelect.value);
    if (!meta || !meta.tgt) return;
    const nextTo = meta.c;
    const nextFrom = nextTo === currentFrom ? currentTo : currentFrom;
    applyPair(nextFrom, nextTo, false, { push: true });
  });
}

if (sourceSelect) {
  sourceSelect.addEventListener('change', () => {
    const meta = langBySlug(sourceSelect.value);
    if (!meta || !meta.src) return;
    const nextFrom = meta.c;
    const nextTo =
      nextFrom === currentFrom ? currentTo : nextFrom === currentTo ? currentFrom : currentTo;
    applyPair(nextFrom, nextTo, false, { push: true });
  });
}

document.addEventListener('click', (event) => {
  if (event.defaultPrevented || event.button !== 0) return;
  if (event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
  const link = event.target.closest && event.target.closest('a[href]');
  if (!link || link.target) return;
  const url = new URL(link.href, location.origin);
  if (url.origin !== location.origin) return;
  const cleanPath = url.pathname.replace(/\/+$/, '') || '/';
  const hash = url.hash ? url.hash.slice(1) : '';

  // Only intercept language/brand routes, not legal docs or hash-only links
  if (cleanPath === location.pathname.replace(/\/+$/, '') && !url.search && hash) return;
  if (cleanPath === '/') {
    event.preventDefault();
    applyPair('en', 'es', true, { push: true, hash });
    return;
  }
  if (cleanPath === '/learn/english') {
    event.preventDefault();
    const nextFrom = currentFrom === 'en' ? 'es' : currentFrom;
    applyPair(nextFrom, 'en', false, { push: true, hash });
    return;
  }
  if (cleanPath.startsWith('/learn/english/from/')) {
    const meta = langBySlug(cleanPath.slice('/learn/english/from/'.length));
    if (meta && meta.src && meta.c !== 'en') {
      event.preventDefault();
      applyPair(meta.c, 'en', false, { push: true, hash });
    }
    return;
  }
  if (cleanPath.startsWith('/learn/')) {
    const meta = langBySlug(cleanPath.slice('/learn/'.length));
    if (meta && meta.tgt) {
      event.preventDefault();
      const nextFrom = meta.c === currentFrom ? currentTo : currentFrom;
      applyPair(nextFrom, meta.c, false, { push: true, hash });
    }
  }
});

window.addEventListener('popstate', () => {
  const { fromCode, toCode, isRoot } = pairFromUrl(location.pathname, location.search);
  applyPair(fromCode, toCode, isRoot, { push: false }).then(() => {
    window.dispatchEvent(
      new CustomEvent('vipi:routechange', {
        detail: { from: fromCode, to: toCode, path: location.pathname + location.search },
      }),
    );
  });
});
