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
} from './demo-conversation.js?v=3ba19f4cbd99';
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

function initializeConversation(panel, playback, firstPair, firstUi) {
  const history = panel.querySelector('.native-history');
  const modePill = panel.querySelector('.mode-pill');
  const modeName = panel.querySelector('.demo-mode-name');
  const draftWords = panel.querySelector('.demo-draft-words');
  if (!history || !modePill || !modeName || !draftWords || !playback) {
    return { setPair() {}, setUi() {} };
  }
  const hand = modePill.querySelector('.gesture');
  let activePair = firstPair;
  let thread = firstPair.thread;
  let hasReading = thread.some((message) => Boolean(message.reading || message.wordReading));
  let userNative = false;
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
        if (hasReading) frame(position, 'native', true, 2400);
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
    const activeTurn = message === thread[position];
    const original = phase === 'original' && activeTurn;
    const showNative = hasReading && (userNative || (phase === 'native' && activeTurn));
    let face;
    if (original) {
      face = 'original';
    } else if (modeDeep) {
      face = hasReading && !showNative && message.reading ? 'reading' : 'deep';
    } else {
      face = hasReading && !showNative && message.wordReading ? 'shallow-reading' : 'shallow';
    }
    if (!force && el.dataset.face === face) return;
    el.dataset.face = face;
    if (face === 'original') {
      el.lang = activePair.baseCode;
      el.dir = activePair.baseRtl ? 'rtl' : 'ltr';
      el.textContent = message.original;
      return;
    }
    if (face === 'reading') {
      el.lang = 'en';
      el.dir = 'ltr';
      el.textContent = message.reading;
      return;
    }
    if (face === 'deep') {
      el.lang = activePair.code;
      el.dir = activePair.rtl ? 'rtl' : 'ltr';
      el.textContent = message.deep;
      return;
    }
    el.lang = activePair.baseCode;
    el.dir = activePair.baseRtl ? 'rtl' : 'ltr';
    renderShallowContent(
      el,
      message.shallow,
      activePair,
      face === 'shallow-reading',
      message.wordReading,
    );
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
  const scriptHint = document.createElement('span');
  scriptHint.className = 'sound-hint script-hint';
  scriptHint.setAttribute('aria-hidden', 'true');
  scriptHint.textContent = ui.nativeScriptHint || '2× tap';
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
    modeName.textContent = modeDeep ? ui.deepName || 'Deep' : ui.shallowName || 'Shallow';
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

  function drawModeChange() {
    finishModeTransition();
    draw();
    const phrases = [...history.querySelectorAll('.message-text')];
    if (!phrases.length || !phrases[0].animate || reduced.matches) return;
    const state = { animations: [], ghosts: [], buttons: [] };
    modeTransition = state;
    const timing = { duration: 240, easing: 'cubic-bezier(.28,.04,.22,1)', fill: 'both' };
    for (const el of phrases) {
      state.animations.push(
        el.animate(
          [
            { opacity: 0.28, transform: 'translateY(3px)' },
            { opacity: 1, transform: 'translateY(0)' },
          ],
          timing,
        ),
      );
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
    scriptHint.remove();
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
    if (phase === 'native') {
      target.append(gesture);
      row.append(scriptHint);
    }
    if (phase === 'hear') row.append(soundHint);
    if (
      changed ||
      phase === 'typing' ||
      wasPhase === 'typing' ||
      phase === 'mode' ||
      phase === 'native' ||
      wasPhase === 'native' ||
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

  function reset(initialHold = 6500) {
    cancelTick();
    finishModeTransition();
    clearCues();
    step = frames.findIndex((frame) => frame.position === 2);
    remaining = initialHold;
    position = 2;
    playback.hidden = reduced.matches;
    phase = 'read';
    modeDeep = false;
    renderRows();
    panel.classList.toggle('enhanced', !reduced.matches);
    draw(true);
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
    history.addEventListener('dblclick', (event) => {
      if (!hasReading) return;
      if (!event.target.closest('.native-bubble')) return;
      userNative = !userNative;
      draw(true);
    });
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
    reduced.addEventListener('change', () => reset(6500));
    document.addEventListener('visibilitychange', schedule);
    window.addEventListener('pagehide', cancelTick);
    window.addEventListener('pageshow', schedule);
  }

  return {
    setPair(nextPair, nextUi) {
      activePair = nextPair;
      thread = nextPair.thread;
      hasReading = thread.some((message) => Boolean(message.reading || message.wordReading));
      userNative = false;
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
      reset(900);
    },
    setUi(nextUi) {
      ui = nextUi;
      typingText.data = ui.typing || 'Auntie is typing';
      soundHint.textContent = ui.listenHint || 'Listen';
      if (phase !== 'compose') draftWords.textContent = ui.draftWord || 'Message';
      modeName.textContent = modeDeep ? ui.deepName || 'Deep' : ui.shallowName || 'Shallow';
      updatePlaybackLabel();
    },
  };
}

function renderShallowContent(el, shallow, pair, useReadingWord = false, wordReading = '') {
  const [before, word, after] = shallow;
  el.lang = pair.baseCode;
  el.dir = pair.baseRtl ? 'rtl' : 'ltr';
  if (!word) {
    el.textContent = before + after;
    return null;
  }
  const displayWord = useReadingWord && wordReading ? wordReading : word;
  const mark = document.createElement('mark');
  mark.lang = useReadingWord && wordReading ? 'en' : pair.code;
  mark.dir = useReadingWord && wordReading ? 'ltr' : pair.rtl ? 'rtl' : 'ltr';
  mark.textContent = displayWord;
  if (/^\p{L}+$/u.test(displayWord)) mark.className = 'single-word';
  el.replaceChildren(before, mark, after);
  return mark;
}

function initializeImmersionDemos(firstPair, firstUi) {
  const cards = ['shallow', 'deep']
    .map((mode) => {
      const bubble = document.querySelector(`[data-immersion-bubble="${mode}"]`);
      if (!bubble) return null;
      return {
        mode,
        bubble,
        copyEl: bubble.querySelector('.bubble-copy'),
        badgeEl: bubble.querySelector('[data-bubble-state]'),
        hintEl: document.querySelector(`[data-gesture-hint="${mode}"]`),
        feedbackEl: document.querySelector(`[data-bubble-feedback="${mode}"]`),
      };
    })
    .filter(Boolean);

  if (!cards.length) {
    return { setPair() {}, setUi() {} };
  }

  let pair = firstPair;
  let ui = firstUi;
  let currentAudio = null;
  let playingMode = null;
  let speechTimer = 0;

  const stateByMode = {
    shallow: { showNative: false, holding: false },
    deep: { showNative: false, holding: false },
  };

  function hasScript(mode) {
    const bread = pair.thread[4];
    return mode === 'shallow' ? Boolean(bread.wordReading) : Boolean(bread.reading);
  }

  function renderCard(card) {
    const { mode, bubble, copyEl, badgeEl, hintEl } = card;
    const state = stateByMode[mode];
    const bread = pair.thread[4];
    const scriptAvailable = hasScript(mode);
    const playing = playingMode === mode;

    bubble.classList.toggle('is-holding', state.holding);
    bubble.classList.toggle('is-playing', playing);
    bubble.classList.toggle('has-script', scriptAvailable);

    if (copyEl) {
      if (state.holding) {
        bubble.lang = pair.baseCode;
        bubble.dir = pair.baseRtl ? 'rtl' : 'ltr';
        copyEl.lang = pair.baseCode;
        copyEl.dir = pair.baseRtl ? 'rtl' : 'ltr';
        copyEl.textContent = bread.original;
      } else if (mode === 'shallow') {
        bubble.removeAttribute('lang');
        bubble.removeAttribute('dir');
        const mark = renderShallowContent(
          copyEl,
          bread.shallow,
          pair,
          scriptAvailable && !state.showNative,
          bread.wordReading,
        );
        if (mark && playing) mark.classList.add('is-speaking');
      } else {
        const useReading = scriptAvailable && !state.showNative;
        const lang = useReading ? 'en' : pair.code;
        const dir = useReading ? 'ltr' : pair.rtl ? 'rtl' : 'ltr';
        bubble.lang = lang;
        bubble.dir = dir;
        copyEl.lang = lang;
        copyEl.dir = dir;
        copyEl.textContent = useReading ? bread.reading : bread.deep;
      }
    }

    if (badgeEl) {
      if (state.holding) {
        badgeEl.textContent = ui.originalBadge || 'Original';
        badgeEl.hidden = false;
      } else if (playing) {
        badgeEl.textContent = ui.playingBadge || 'Playing';
        badgeEl.hidden = false;
      } else if (scriptAvailable && state.showNative) {
        badgeEl.textContent = pair.to.n;
        badgeEl.hidden = false;
      } else {
        badgeEl.textContent = '';
        badgeEl.hidden = true;
      }
    }

    if (hintEl) {
      hintEl.textContent = scriptAvailable
        ? ui.gestureScript || 'Tap bubble to hear · 2× tap for script · Hold for original'
        : ui.gestureRoman || 'Tap bubble to hear · Hold for original';
    }

    const baseDesc =
      mode === 'shallow'
        ? 'Tap to hear the practiced word, press and hold for original wording'
        : 'Tap to hear the message, press and hold for original wording';
    bubble.setAttribute(
      'aria-label',
      scriptAvailable ? `${baseDesc}, double-tap to switch script` : baseDesc,
    );
  }

  function renderAll() {
    for (const card of cards) renderCard(card);
  }

  function clearFeedback(mode) {
    for (const card of cards) {
      if (!mode || card.mode === mode) {
        if (card.feedbackEl) card.feedbackEl.textContent = '';
      }
    }
  }

  function stopPlayback() {
    if (speechTimer) {
      clearTimeout(speechTimer);
      speechTimer = 0;
    }
    if (currentAudio) {
      currentAudio.pause();
      currentAudio = null;
    }
    if ('speechSynthesis' in window) window.speechSynthesis.cancel();
    if (playingMode) {
      playingMode = null;
      renderAll();
    }
  }

  async function togglePlay(card) {
    const { mode, feedbackEl } = card;
    const wasSame = playingMode === mode;
    stopPlayback();
    clearFeedback();
    if (wasSame) return;

    const bread = pair.thread[4];
    if (pair.code === 'es') {
      const mp3 =
        mode === 'deep'
          ? '/assets/voice/bread-request-3ec8fb0d4a.mp3'
          : '/assets/voice/pan-8d37837e74.mp3';
      const audio = new Audio(mp3);
      currentAudio = audio;
      playingMode = mode;
      renderCard(card);
      const finish = () => {
        if (currentAudio === audio) {
          currentAudio = null;
          if (playingMode === mode) playingMode = null;
          renderCard(card);
        }
      };
      audio.addEventListener('pause', finish);
      audio.addEventListener('ended', finish);
      try {
        await audio.play();
      } catch (error) {
        finish();
        if (error.name !== 'AbortError' && feedbackEl) {
          feedbackEl.textContent = 'Couldn’t play the sample. Try again.';
        }
      }
      return;
    }

    if ('speechSynthesis' in window) {
      const spoken = mode === 'shallow' ? bread.shallow[1] || bread.deep : bread.deep;
      const voices = window.speechSynthesis.getVoices();
      const targetCode = pair.code.toLowerCase();
      const match = voices.find((v) => v.lang && v.lang.toLowerCase().startsWith(targetCode));
      if (targetCode === 'en' || match || voices.length === 0) {
        const utterance = new SpeechSynthesisUtterance(spoken);
        if (match) utterance.voice = match;
        utterance.lang = match?.lang || (targetCode === 'en' ? 'en-US' : pair.code);
        playingMode = mode;
        renderCard(card);
        const done = () => {
          if (speechTimer) {
            clearTimeout(speechTimer);
            speechTimer = 0;
          }
          if (playingMode === mode) {
            playingMode = null;
            renderCard(card);
          }
        };
        utterance.onend = done;
        utterance.onerror = done;
        window.speechSynthesis.speak(utterance);
        // Clear playing indicator cleanly if the browser never fires onend (e.g., muted headless TTS).
        speechTimer = setTimeout(() => {
          if (!window.speechSynthesis.speaking) done();
        }, 2800);
        return;
      }
    }

    if (feedbackEl) {
      feedbackEl.textContent = (
        ui.unavailableVoiceTpl ||
        'Browser speech is unavailable for {target} here — Vipi speaks all 55 languages locally on your phone (try Spanish here).'
      ).replace('{target}', pair.to.n);
    }
  }

  const HOLD_MS = 320;
  const DOUBLE_TAP_MS = 270;
  const MOVE_PX = 14;

  for (const card of cards) {
    const { mode, bubble } = card;
    const state = stateByMode[mode];
    let holdTimer = 0;
    let tapTimer = 0;
    let keyHoldTimer = 0;
    let lastTapAt = 0;
    let suppressDblUntil = 0;
    let didHold = false;
    let moved = false;
    let pressing = false;
    let downX = 0;
    let downY = 0;

    function startHold() {
      holdTimer = 0;
      if (tapTimer) {
        clearTimeout(tapTimer);
        tapTimer = 0;
      }
      lastTapAt = 0;
      didHold = true;
      state.holding = true;
      renderCard(card);
    }

    function endHold() {
      if (state.holding) {
        state.holding = false;
        renderCard(card);
      }
    }

    function cleanupWindowListeners() {
      window.removeEventListener('pointerup', onPointerEnd);
      window.removeEventListener('pointercancel', onPointerCancel);
    }

    function onPointerEnd(event) {
      cleanupWindowListeners();
      if (!pressing) return;
      pressing = false;
      if (holdTimer) {
        clearTimeout(holdTimer);
        holdTimer = 0;
      }
      if (didHold) {
        endHold();
        return;
      }
      if (moved) return;

      const now = performance.now();
      if (hasScript(mode) && lastTapAt && now - lastTapAt < DOUBLE_TAP_MS) {
        lastTapAt = 0;
        if (tapTimer) {
          clearTimeout(tapTimer);
          tapTimer = 0;
        }
        suppressDblUntil = now + 220;
        state.showNative = !state.showNative;
        renderCard(card);
        return;
      }

      if (hasScript(mode)) {
        lastTapAt = now;
        if (tapTimer) clearTimeout(tapTimer);
        tapTimer = setTimeout(() => {
          tapTimer = 0;
          lastTapAt = 0;
          togglePlay(card);
        }, DOUBLE_TAP_MS);
      } else {
        // Still allow crisp double-click / double-tap window avoidance only when needed; otherwise play immediately.
        lastTapAt = 0;
        togglePlay(card);
      }
    }

    function onPointerCancel() {
      cleanupWindowListeners();
      pressing = false;
      if (holdTimer) {
        clearTimeout(holdTimer);
        holdTimer = 0;
      }
      endHold();
    }

    bubble.addEventListener('pointerdown', (event) => {
      if (event.pointerType === 'mouse' && event.button !== 0) return;
      clearFeedback(mode);
      pressing = true;
      didHold = false;
      moved = false;
      downX = event.clientX;
      downY = event.clientY;
      if (holdTimer) clearTimeout(holdTimer);
      holdTimer = setTimeout(startHold, HOLD_MS);
      window.addEventListener('pointerup', onPointerEnd);
      window.addEventListener('pointercancel', onPointerCancel);
    });

    bubble.addEventListener('pointermove', (event) => {
      if (!pressing || moved) return;
      if (Math.hypot(event.clientX - downX, event.clientY - downY) > MOVE_PX) {
        moved = true;
        if (holdTimer) {
          clearTimeout(holdTimer);
          holdTimer = 0;
        }
        endHold();
      }
    });

    bubble.addEventListener('dblclick', (event) => {
      event.preventDefault();
      if (performance.now() < suppressDblUntil || !hasScript(mode)) return;
      if (tapTimer) {
        clearTimeout(tapTimer);
        tapTimer = 0;
      }
      lastTapAt = 0;
      state.showNative = !state.showNative;
      renderCard(card);
    });

    bubble.addEventListener('contextmenu', (event) => {
      if (pressing || state.holding) event.preventDefault();
    });

    bubble.addEventListener('keydown', (event) => {
      if (event.key === 's' || event.key === 'S') {
        if (!event.repeat && hasScript(mode)) {
          event.preventDefault();
          state.showNative = !state.showNative;
          renderCard(card);
        }
        return;
      }
      if (event.key !== 'Enter' && event.key !== ' ') return;
      event.preventDefault();
      if (event.repeat || keyHoldTimer || state.holding) return;
      clearFeedback(mode);
      keyHoldTimer = setTimeout(() => {
        keyHoldTimer = 0;
        state.holding = true;
        renderCard(card);
      }, HOLD_MS);
    });

    bubble.addEventListener('keyup', (event) => {
      if (event.key !== 'Enter' && event.key !== ' ') return;
      if (keyHoldTimer) {
        clearTimeout(keyHoldTimer);
        keyHoldTimer = 0;
        togglePlay(card);
      } else if (state.holding) {
        state.holding = false;
        renderCard(card);
      }
    });

    bubble.addEventListener('blur', () => {
      if (holdTimer) {
        clearTimeout(holdTimer);
        holdTimer = 0;
      }
      if (keyHoldTimer) {
        clearTimeout(keyHoldTimer);
        keyHoldTimer = 0;
      }
      pressing = false;
      endHold();
    });
  }

  renderAll();

  return {
    setPair(nextPair, nextUi) {
      stopPlayback();
      clearFeedback();
      pair = nextPair;
      ui = nextUi;
      stateByMode.shallow.showNative = false;
      stateByMode.shallow.holding = false;
      stateByMode.deep.showNative = false;
      stateByMode.deep.holding = false;
      renderAll();
    },
    setUi(nextUi) {
      ui = nextUi;
      renderAll();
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
      ? 'Showing Spanish. Pick any of <a href="#languages">55 languages</a>, or <a href="/learn/english/">learn English from any of 58 native languages</a>.'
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

  // Update preview cards across Chats mock, Sunday Dinner, and Photo card
  const bread = pair.thread[4];
  const lastTurn = pair.thread[9];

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

const conversationCtrls = [...document.querySelectorAll('.native-demo')].map((panel) => {
  const figure = panel.closest('figure');
  const playback = figure ? figure.querySelector('.demo-playback') : null;
  return initializeConversation(panel, playback, initialPair, initialUiStrings);
});
const immersionCtrl = initializeImmersionDemos(initialPair, initialUiStrings);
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

  for (const ctrl of conversationCtrls) ctrl.setPair(pair, immediateUi);
  immersionCtrl.setPair(pair, immediateUi);
  readingCtrl.setUi(immediateUi);
  waitlistCtrl?.setI18n?.(immediateUi);

  if (hash) {
    const target = document.getElementById(hash);
    if (target) target.scrollIntoView({ behavior: 'smooth' });
  }

  const fullLocale = await fetchLocale(nextFrom);
  if (token !== activeSwitchToken || !fullLocale) return;

  applyLocaleAndPreviews(pair, fullLocale, currentIsRoot);
  for (const ctrl of conversationCtrls) ctrl.setUi(fullLocale);
  immersionCtrl.setUi(fullLocale);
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

function maybeScrollLanguagePreview(link) {
  const section = link.closest('#languages, #from-languages');
  if (!section) return;
  const card = section.querySelector('.languages-preview-card');
  if (!card) return;
  const rect = card.getBoundingClientRect();
  if (rect.top < 0 || rect.bottom > window.innerHeight) {
    card.scrollIntoView({ behavior: 'smooth', block: 'start' });
  }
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
    if (!hash) maybeScrollLanguagePreview(link);
    return;
  }
  if (cleanPath === '/learn/english') {
    event.preventDefault();
    const nextFrom = currentFrom === 'en' ? 'es' : currentFrom;
    applyPair(nextFrom, 'en', false, { push: true, hash });
    if (!hash) maybeScrollLanguagePreview(link);
    return;
  }
  if (cleanPath.startsWith('/learn/english/from/')) {
    const meta = langBySlug(cleanPath.slice('/learn/english/from/'.length));
    if (meta && meta.src && meta.c !== 'en') {
      event.preventDefault();
      applyPair(meta.c, 'en', false, { push: true, hash });
      if (!hash) maybeScrollLanguagePreview(link);
    }
    return;
  }
  if (cleanPath.startsWith('/learn/')) {
    const meta = langBySlug(cleanPath.slice('/learn/'.length));
    if (meta && meta.tgt) {
      event.preventDefault();
      const nextFrom = meta.c === currentFrom ? currentTo : currentFrom;
      applyPair(nextFrom, meta.c, false, { push: true, hash });
      if (!hash) maybeScrollLanguagePreview(link);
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
