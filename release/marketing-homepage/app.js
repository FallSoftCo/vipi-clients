import {
  activeLanguage as initialPair,
  allLangs,
  buildPairConversation,
  langBySlug,
  languages,
  localeUI,
  localeUrls,
  pathForPair,
  photoVisionAudioLangs,
  photoVisionLabels,
  photoVisionObjects,
  photoVisionReadings,
  studioVoiceData,
  uiStrings as initialUiStrings,
} from './demo-conversation.js?v=7cb23c1c3fbf';
import { initializeV111Demos } from './demos-v111.js?v=a07bf8ffbf90';
import { initializeWaitlist } from './waitlist.js?v=479ccfe41269';

function escapeHtml(text) {
  return String(text)
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&#39;');
}

const VIPI_WORDMARK_INLINE =
  '<span class="vipi-wm"><svg class="vipi-wm-svg" viewBox="4 29 119 84" aria-hidden="true" focusable="false">' +
  '<g class="wm-letter"><path d="M6 58C6 53 11 49 17 48C18 54 18 65 20 71C25 66 32 55 34 49C34 47 34 45 33 43C38 40 46 41 45 48C43 58 30 76 21 84C18 87 12 85 11 82C8 75 7 66 6 58Z"/>' +
  '<path d="M41 58C44 54 49 52 54 52C51 62 48 74 49 77C51 77 54 75 57 72L59 76C53 83 47 87 42 85C36 83 36 77 38 70Z"/>' +
  '<path fill-rule="evenodd" d="M58 59C59 54 63 50 69 49L68 55C72 51 76 49 82 49C91 49 96 56 93 66C90 77 80 84 69 83L62 81L58 97C56 105 51 110 43 112C47 96 52 79 58 59Z M65 73C71 78 80 74 83 66C85 61 83 58 79 58C73 58 68 64 65 73Z"/>' +
  '<path d="M99 57C102 53 107 51 112 52C108 62 105 72 105 75C106 79 113 75 119 71L121 76C114 84 106 89 99 87C91 85 92 77 94 70Z"/></g>' +
  '<g class="wm-curve"><path d="M46 45C43 41 46 34 50 32C54 30 59 31 59 35C60 39 56 44 52 46C49 47 48 47 46 45Z"/>' +
  '<path d="M103 45C100 42 102 35 107 32C111 30 116 30 117 35C118 39 113 45 109 46C106 47 104 47 103 45Z"/></g>' +
  '</svg><span class="sr-only">Vipi</span></span>';

const VIPI_MARK_INLINE =
  '<svg class="vipi-brand-svg" viewBox="10 9 112 107" width="56" height="54" aria-hidden="true" focusable="false"><g transform="translate(64 64) scale(.945) translate(-64 -64)">' +
  '<path class="wm-curve" d="M9.5 47.8C10.8 35 19.9 23.5 34.7 16.1C51.1 8 75 6.2 94.8 11.8C113.4 17.1 123.6 30 122.7 46.6C121.7 63.9 111.5 78.4 94.2 86.4L85 90.6C78.6 93.6 75.8 96.8 75.3 100.2C75.1 102.1 72.7 103 70.4 102.4C67.7 101.7 66.6 99.7 67.1 96.9C68.3 89.4 75.7 84.9 83.5 81.2L92.2 77.3C105.8 70.9 114.1 59.7 115.1 45.6C116.2 32.7 107 22.9 92.6 18.3C75.5 12.9 53.4 14.1 37.6 21.3C23.4 27.8 15.4 36.9 11 47.1C10.6 48.3 9.7 49 9.5 47.8Z"/>' +
  '<path class="wm-dot" d="M64.9 113.9C63.8 111.3 65.3 107.2 68.1 105.8C71.1 104.1 74.3 104.6 75 107C75.9 110.1 73.4 114.2 70.4 115.4C68 116.5 65.7 116 64.9 113.9Z"/>' +
  '<g transform="translate(9.8 8.9) scale(.83)"><g transform="translate(3 -1) rotate(-9 64 64) translate(3 1) scale(.92)">' +
  '<g class="wm-letter"><path d="M6 58C6 53 11 49 17 48C18 54 18 65 20 71C25 66 32 55 34 49C34 47 34 45 33 43C38 40 46 41 45 48C43 58 30 76 21 84C18 87 12 85 11 82C8 75 7 66 6 58Z"/>' +
  '<path d="M41 58C44 54 49 52 54 52C51 62 48 74 49 77C51 77 54 75 57 72L59 76C53 83 47 87 42 85C36 83 36 77 38 70Z"/>' +
  '<path fill-rule="evenodd" d="M58 59C59 54 63 50 69 49L68 55C72 51 76 49 82 49C91 49 96 56 93 66C90 77 80 84 69 83L62 81L58 97C56 105 51 110 43 112C47 96 52 79 58 59Z M65 73C71 78 80 74 83 66C85 61 83 58 79 58C73 58 68 64 65 73Z"/>' +
  '<path d="M99 57C102 53 107 51 112 52C108 62 105 72 105 75C106 79 113 75 119 71L121 76C114 84 106 89 99 87C91 85 92 77 94 70Z"/></g>' +
  '<g class="wm-curve"><path d="M46 45C43 41 46 34 50 32C54 30 59 31 59 35C60 39 56 44 52 46C49 47 48 47 46 45Z"/>' +
  '<path d="M103 45C100 42 102 35 107 32C111 30 116 30 117 35C118 39 113 45 109 46C106 47 104 47 103 45Z"/></g>' +
  '</g></g></g></svg>';

const WORDMARK_TITLE_KEYS = new Set(['heroEyebrow', 'inspirationTitle']);

function brandifyTitle(text) {
  return escapeHtml(text).replace(/\bVipi\b/g, VIPI_WORDMARK_INLINE);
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

function bindChatGestures(
  surface,
  focusEl,
  { hasDoubleTap, onTap, onDoubleTap, onHoldStart, onHoldEnd, keyShortAction = 'tap' },
) {
  const HOLD_MS = 320;
  const DOUBLE_TAP_MS = 270;
  const MOVE_PX = 14;

  let holdTimer = 0;
  let tapTimer = 0;
  let keyHoldTimer = 0;
  let lastTapAt = 0;
  let suppressDblUntil = 0;
  let didHold = false;
  let holding = false;
  let moved = false;
  let pressing = false;
  let downX = 0;
  let downY = 0;
  let downTarget = null;

  function stopHold() {
    if (holding) {
      holding = false;
      onHoldEnd?.();
    }
  }

  function startHold() {
    holdTimer = 0;
    if (tapTimer) {
      clearTimeout(tapTimer);
      tapTimer = 0;
    }
    lastTapAt = 0;
    didHold = true;
    holding = true;
    onHoldStart?.();
  }

  function cleanupWindowListeners() {
    window.removeEventListener('pointerup', onPointerEnd);
    window.removeEventListener('pointercancel', onPointerCancel);
  }

  function onPointerEnd() {
    cleanupWindowListeners();
    if (!pressing) return;
    pressing = false;
    if (holdTimer) {
      clearTimeout(holdTimer);
      holdTimer = 0;
    }
    if (didHold) {
      stopHold();
      return;
    }
    if (moved) return;

    const target = downTarget;
    const now = performance.now();
    if (hasDoubleTap() && lastTapAt && now - lastTapAt < DOUBLE_TAP_MS) {
      lastTapAt = 0;
      if (tapTimer) {
        clearTimeout(tapTimer);
        tapTimer = 0;
      }
      suppressDblUntil = now + 220;
      onDoubleTap?.(target);
      return;
    }

    if (hasDoubleTap()) {
      lastTapAt = now;
      if (tapTimer) clearTimeout(tapTimer);
      tapTimer = setTimeout(() => {
        tapTimer = 0;
        lastTapAt = 0;
        onTap?.(target);
      }, DOUBLE_TAP_MS);
    } else {
      lastTapAt = 0;
      onTap?.(target);
    }
  }

  function onPointerCancel() {
    cleanupWindowListeners();
    pressing = false;
    if (holdTimer) {
      clearTimeout(holdTimer);
      holdTimer = 0;
    }
    stopHold();
  }

  surface.addEventListener('pointerdown', (event) => {
    if (event.pointerType === 'mouse' && event.button !== 0) return;
    const interactiveAncestor = event.target.closest?.('a, button, audio, summary, input, select');
    if (interactiveAncestor && interactiveAncestor !== focusEl) return;
    pressing = true;
    didHold = false;
    moved = false;
    downX = event.clientX;
    downY = event.clientY;
    downTarget = event.target;
    if (holdTimer) clearTimeout(holdTimer);
    holdTimer = setTimeout(startHold, HOLD_MS);
    window.addEventListener('pointerup', onPointerEnd);
    window.addEventListener('pointercancel', onPointerCancel);
  });

  surface.addEventListener('pointermove', (event) => {
    if (!pressing || moved) return;
    if (Math.hypot(event.clientX - downX, event.clientY - downY) > MOVE_PX) {
      moved = true;
      if (holdTimer) {
        clearTimeout(holdTimer);
        holdTimer = 0;
      }
      stopHold();
    }
  });

  surface.addEventListener('dblclick', (event) => {
    if (!hasDoubleTap()) return;
    event.preventDefault();
    if (performance.now() < suppressDblUntil) return;
    if (tapTimer) {
      clearTimeout(tapTimer);
      tapTimer = 0;
    }
    lastTapAt = 0;
    onDoubleTap?.(event.target);
  });

  surface.addEventListener('contextmenu', (event) => {
    if (pressing || holding) event.preventDefault();
  });

  if (focusEl) {
    focusEl.addEventListener('keydown', (event) => {
      if (event.key === 's' || event.key === 'S') {
        if (!event.repeat && hasDoubleTap()) {
          event.preventDefault();
          onDoubleTap?.(focusEl);
        }
        return;
      }
      if (event.key !== 'Enter' && event.key !== ' ') return;
      event.preventDefault();
      if (event.repeat || keyHoldTimer || holding) return;
      keyHoldTimer = setTimeout(() => {
        keyHoldTimer = 0;
        holding = true;
        onHoldStart?.();
      }, HOLD_MS);
    });

    focusEl.addEventListener('keyup', (event) => {
      if (event.key !== 'Enter' && event.key !== ' ') return;
      if (keyHoldTimer) {
        clearTimeout(keyHoldTimer);
        keyHoldTimer = 0;
        if (keyShortAction === 'doubleTap' && hasDoubleTap()) onDoubleTap?.(focusEl);
        else onTap?.(focusEl);
      } else {
        stopHold();
      }
    });

    focusEl.addEventListener('blur', () => {
      if (holdTimer) {
        clearTimeout(holdTimer);
        holdTimer = 0;
      }
      if (keyHoldTimer) {
        clearTimeout(keyHoldTimer);
        keyHoldTimer = 0;
      }
      pressing = false;
      stopHold();
    });
  }
}

function initializeConversation(panel, firstPair, firstUi) {
  const history = panel.querySelector('.native-history');
  const modePill = panel.querySelector('.mode-pill');
  const modeName = panel.querySelector('.demo-mode-name');
  const draftWords = panel.querySelector('.demo-draft-words');
  if (!history || !modePill || !modeName || !draftWords) {
    return { setPair() {}, setUi() {} };
  }
  const hand = modePill.querySelector('.gesture');
  let activePair = firstPair;
  let thread = firstPair.thread;
  let hasReading = thread.some((message) => Boolean(message.reading || message.wordReading));
  let userNative = false;
  let userHolding = false;
  let ui = firstUi;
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
    const original = userHolding || (phase === 'original' && activeTurn);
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
    const active = visible && !document.hidden && !reduced.matches && !userHolding;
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
    phase = 'read';
    modeDeep = false;
    renderRows();
    panel.classList.toggle('enhanced', !reduced.matches);
    draw(true);
    schedule();
  }

  if ('IntersectionObserver' in window) {
    bindChatGestures(history, null, {
      hasDoubleTap: () => hasReading,
      onDoubleTap: () => {
        userNative = !userNative;
        draw(true);
      },
      onHoldStart: () => {
        userHolding = true;
        draw(true);
        schedule();
      },
      onHoldEnd: () => {
        userHolding = false;
        draw(true);
        schedule();
      },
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
      userHolding = false;
      ui = nextUi;
      typingText.data = ui.typing || 'Auntie is typing';
      soundHint.textContent = ui.listenHint || 'Listen';
      cancelTick();
      finishModeTransition();
      rows.clear();
      dates.clear();
      stream.replaceChildren();
      buildFrames();
      reset(900);
    },
    setUi(nextUi) {
      ui = nextUi;
      typingText.data = ui.typing || 'Auntie is typing';
      soundHint.textContent = ui.listenHint || 'Listen';
      if (phase !== 'compose') draftWords.textContent = ui.draftWord || 'Message';
      modeName.textContent = modeDeep ? ui.deepName || 'Deep' : ui.shallowName || 'Shallow';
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

const VOICE_ALIASES = {
  no: ['nb', 'nn', 'no'],
  tl: ['fil', 'tl'],
  he: ['he', 'iw'],
  id: ['id', 'in'],
  zh: ['zh', 'cmn'],
};

const DEFAULT_SPEECH_LANG = {
  en: 'en-US',
  es: 'es-ES',
  fr: 'fr-FR',
  de: 'de-DE',
  it: 'it-IT',
  pt: 'pt-BR',
  ja: 'ja-JP',
  ko: 'ko-KR',
  zh: 'zh-CN',
  ar: 'ar-SA',
  ru: 'ru-RU',
  hi: 'hi-IN',
  el: 'el-GR',
  tr: 'tr-TR',
  nl: 'nl-NL',
  pl: 'pl-PL',
  sv: 'sv-SE',
  da: 'da-DK',
  fi: 'fi-FI',
  no: 'nb-NO',
  he: 'he-IL',
  th: 'th-TH',
  vi: 'vi-VN',
  id: 'id-ID',
  uk: 'uk-UA',
};

function createSpeechPlayer() {
  let cachedVoices = [];
  let currentAudio = null;
  let activeUtterance = null;
  let activeToken = 0;
  let activeDone = null;
  let startTimer = 0;
  let safetyTimer = 0;

  function refreshVoices() {
    if (!('speechSynthesis' in window)) return;
    try {
      const next = window.speechSynthesis.getVoices();
      if (next && next.length) cachedVoices = next;
    } catch {
      // Ignore browser voice enumeration errors
    }
  }

  if ('speechSynthesis' in window) {
    refreshVoices();
    window.speechSynthesis.addEventListener?.('voiceschanged', refreshVoices);
  }

  function findVoice(code) {
    refreshVoices();
    const base = String(code || '').toLowerCase();
    const prefixes = VOICE_ALIASES[base] || [base];
    const matches = cachedVoices.filter((v) => {
      if (!v.lang) return false;
      const norm = v.lang.toLowerCase().replaceAll('_', '-');
      return prefixes.some((p) => norm === p || norm.startsWith(p + '-'));
    });
    if (!matches.length) return null;
    return matches.find((v) => v.localService) || matches[0];
  }

  function clearTimers() {
    if (startTimer) {
      clearTimeout(startTimer);
      startTimer = 0;
    }
    if (safetyTimer) {
      clearTimeout(safetyTimer);
      safetyTimer = 0;
    }
  }

  function stop({ cancelSynth = true } = {}) {
    activeToken += 1;
    clearTimers();
    const prevDone = activeDone;
    activeDone = null;
    activeUtterance = null;
    if (currentAudio) {
      const prevAudio = currentAudio;
      currentAudio = null;
      prevAudio.onended = null;
      prevAudio.onerror = null;
      try {
        prevAudio.pause();
      } catch {
        // Ignore pause errors
      }
    }
    let wasSynthBusy = false;
    if (cancelSynth && 'speechSynthesis' in window) {
      const synth = window.speechSynthesis;
      if (synth.speaking || synth.pending || synth.paused) {
        wasSynthBusy = true;
        try {
          synth.cancel();
        } catch {
          // Ignore cancel errors
        }
      }
    }
    if (prevDone) prevDone();
    return wasSynthBusy;
  }

  async function playMp3(url, { onStart, onDone, onError }) {
    stop({ cancelSynth: true });
    const token = activeToken;
    activeDone = onDone;
    const audio = new Audio(url);
    audio.preload = 'auto';
    currentAudio = audio;
    const finish = () => {
      if (token !== activeToken) return;
      clearTimers();
      activeDone = null;
      if (currentAudio === audio) currentAudio = null;
      audio.onended = null;
      audio.onerror = null;
      onDone?.();
    };
    audio.onended = finish;
    audio.onerror = () => {
      finish();
      onError?.(new Error('Audio failed to load'));
    };
    onStart?.();
    safetyTimer = setTimeout(finish, 5000);
    try {
      await audio.play();
    } catch (error) {
      finish();
      if (error?.name !== 'AbortError') onError?.(error);
    }
  }

  function speakText(text, code, { maxMs = 2600, onStart, onDone, onUnavailable }) {
    const targetCode = String(code || 'en').toLowerCase();
    const voice = findVoice(targetCode);
    const hasSynth = 'speechSynthesis' in window && typeof SpeechSynthesisUtterance === 'function';
    if (!hasSynth || !(targetCode === 'en' || voice || cachedVoices.length === 0)) {
      stop({ cancelSynth: true });
      onUnavailable?.();
      return false;
    }

    const wasBusy = stop({ cancelSynth: true });
    const token = activeToken;
    activeDone = onDone;

    const synth = window.speechSynthesis;
    const utterance = new SpeechSynthesisUtterance(text);
    if (voice) {
      utterance.voice = voice;
      utterance.lang = voice.lang;
      if (voice.voiceURI) utterance.voiceURI = voice.voiceURI;
    } else {
      utterance.lang = DEFAULT_SPEECH_LANG[targetCode] || targetCode;
    }

    const finish = () => {
      if (token !== activeToken) return;
      clearTimers();
      activeDone = null;
      activeUtterance = null;
      onDone?.();
    };

    utterance.onend = finish;
    utterance.onerror = (event) => {
      if (token !== activeToken) return;
      if (event?.error === 'interrupted' || event?.error === 'canceled') {
        finish();
        return;
      }
      finish();
    };

    onStart?.();

    const launch = () => {
      if (token !== activeToken) return;
      activeUtterance = utterance;
      try {
        if (synth.paused) synth.resume();
        synth.speak(utterance);
      } catch {
        finish();
        return;
      }
      // Always clear speaking UI even if a mobile browser drops onend.
      safetyTimer = setTimeout(finish, maxMs);
    };

    // Mobile browsers process cancel() asynchronously across the native TTS bridge and
    // can silently drop a speak() queued in the same tick; only pause briefly when
    // interrupting an active utterance, keeping idle taps synchronous inside click.
    if (wasBusy) {
      startTimer = setTimeout(launch, 65);
    } else {
      launch();
    }
    return true;
  }

  return { findVoice, playMp3, speakText, stop };
}

const speechPlayer = createSpeechPlayer();

function initializeImmersionDemos(firstPair, firstUi) {
  const cards = ['shallow', 'deep']
    .map((mode) => {
      const bubble = document.querySelector(`[data-immersion-bubble="${mode}"]`);
      if (!bubble) return null;
      return {
        mode,
        bubble,
        surface: bubble.closest('.mode-phone-body') || bubble,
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
  let playingMode = null;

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
        ? ui.gestureScript || 'Tap bubble to hear · 2× tap for script · Hold chat for original'
        : ui.gestureRoman || 'Tap bubble to hear · Hold chat for original';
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
    speechPlayer.stop();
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
      await speechPlayer.playMp3(mp3, {
        onStart: () => {
          playingMode = mode;
          renderCard(card);
        },
        onDone: () => {
          if (playingMode === mode) {
            playingMode = null;
            renderCard(card);
          }
        },
        onError: () => {
          if (feedbackEl) feedbackEl.textContent = 'Couldn’t play the sample. Try again.';
        },
      });
      return;
    }

    const spoken = mode === 'shallow' ? bread.shallow[1] || bread.deep : bread.deep;
    speechPlayer.speakText(spoken, pair.code, {
      maxMs: mode === 'deep' ? 5200 : 2600,
      onStart: () => {
        playingMode = mode;
        renderCard(card);
      },
      onDone: () => {
        if (playingMode === mode) {
          playingMode = null;
          renderCard(card);
        }
      },
      onUnavailable: () => {
        if (feedbackEl) {
          feedbackEl.textContent = (
            ui.unavailableVoiceTpl ||
            'Browser speech is unavailable for {target} here — Vipi speaks all 55 languages locally on your phone (try Spanish here).'
          ).replace('{target}', pair.to.n);
        }
      },
    });
  }

  for (const card of cards) {
    const { mode, bubble, surface } = card;
    const state = stateByMode[mode];
    bindChatGestures(surface, bubble, {
      hasDoubleTap: () => hasScript(mode),
      onTap: (target) => {
        clearFeedback(mode);
        if (target?.closest?.('.immersion-bubble') || target === bubble) {
          togglePlay(card);
        }
      },
      onDoubleTap: () => {
        clearFeedback(mode);
        state.showNative = !state.showNative;
        renderCard(card);
      },
      onHoldStart: () => {
        clearFeedback(mode);
        state.holding = true;
        renderCard(card);
      },
      onHoldEnd: () => {
        if (state.holding) {
          state.holding = false;
          renderCard(card);
        }
      },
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
  const meaning = document.getElementById('reading-meaning');
  const surface = bubble?.closest('.mode-phone-body') || bubble;
  const badge = bubble?.querySelector('[data-reading-badge]');
  if (!tabs.length || !bubble || !text || !scriptLabel || !meaning || !surface) {
    return { setUi() {} };
  }

  let ui = firstUi;
  let currentCode = tabs.find((t) => t.classList.contains('is-active'))?.dataset.scriptCode || 'ja';
  let showReading = false;
  let holding = false;

  function render() {
    const lang = languages[currentCode] || languages.ja;
    const turn = lang.thread[4];
    scriptLabel.textContent = lang.script || lang.name;
    meaning.textContent = '“' + turn.original + '”';
    bubble.classList.toggle('is-holding', holding);

    if (holding) {
      text.textContent = turn.original;
      text.lang = 'en';
      text.dir = 'ltr';
      if (badge) {
        badge.textContent = ui.originalBadge || 'Original';
        badge.hidden = false;
      }
    } else if (showReading && turn.reading) {
      text.textContent = turn.reading;
      text.lang = 'en';
      text.dir = 'ltr';
      if (badge) {
        badge.textContent = '';
        badge.hidden = true;
      }
    } else {
      text.textContent = turn.deep;
      text.lang = lang.code;
      text.dir = lang.rtl ? 'rtl' : 'ltr';
      if (badge) {
        badge.textContent = '';
        badge.hidden = true;
      }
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
      holding = false;
      render();
    });
  }

  function flip() {
    showReading = !showReading;
    render();
  }

  bindChatGestures(surface, bubble, {
    hasDoubleTap: () => true,
    keyShortAction: 'doubleTap',
    onDoubleTap: flip,
    onHoldStart: () => {
      holding = true;
      render();
    },
    onHoldEnd: () => {
      if (holding) {
        holding = false;
        render();
      }
    },
  });

  return {
    setUi(nextUi) {
      ui = nextUi;
      render();
    },
  };
}

const STUDIO_PV_MAP = {
  es: {
    plant: 'es-planta',
    coffee: 'es-cafe',
    bread: 'es-pan',
    orange: 'es-naranja',
    book: 'es-libro',
  },
  ja: { plant: 'ja-shokubutsu', coffee: 'ja-kohi', bread: 'ja-pan', book: 'ja-hon' },
  fr: { plant: 'fr-plante', coffee: 'fr-cafe', bread: 'fr-pain', book: 'fr-livre' },
  ar: { plant: 'ar-nabta', coffee: 'ar-qahwa', bread: 'ar-khubz', book: 'ar-kitab' },
  de: { coffee: 'de-kaffee', bread: 'de-brot' },
  sw: { coffee: 'sw-kahawa', bread: 'sw-mkate', book: 'sw-kitabu' },
};

function initializePhotoVisionDemo(firstPair, firstUi, studioAudio) {
  const root = document.getElementById('photo-vision-demo');
  if (!root) return { setPair() {}, setUi() {} };

  const tabsWrap = root.querySelector('.photo-vision-tabs');
  const canvas = document.getElementById('photo-vision-canvas');
  const toggleBtn = document.getElementById('photo-vision-toggle');
  const readingToggleBtn = document.getElementById('photo-vision-reading-toggle');
  const speakBtn = document.getElementById('photo-vision-speak');
  const dockTarget = document.getElementById('photo-dock-target');
  const dockReading = document.getElementById('photo-dock-reading');
  const dockGloss = document.getElementById('photo-dock-gloss');
  const peekCard = document.getElementById('photo-vision-peek');
  const peekTarget = document.getElementById('photo-peek-target');
  const peekReading = document.getElementById('photo-peek-reading');
  const peekGloss = document.getElementById('photo-peek-gloss');
  const hintEl = document.getElementById('photo-vision-hint');
  const feedbackEl = document.getElementById('photo-vision-feedback');
  const boxes = [...root.querySelectorAll('[data-pv-box]')];
  const pins = [...root.querySelectorAll('[data-pv-pin]')];

  if (!canvas || !toggleBtn || !pins.length || !dockTarget || !dockGloss) {
    return { setPair() {}, setUi() {} };
  }

  const PRESETS = ['es', 'ja', 'fr', 'ar', 'ko', 'de'];

  let pair = firstPair;
  let ui = firstUi;
  let sampleCode = photoVisionLabels[pair.to.c] ? pair.to.c : 'es';
  let labelsOn = true;
  let activeIdx = 1;
  let hoveredIdx = null;
  let peekingIdx = null;
  let speakingIdx = null;
  const readingSet = new Set();

  function knownCode() {
    const fromCode = pair.from?.c || 'en';
    if (fromCode !== sampleCode && photoVisionLabels[fromCode]) return fromCode;
    return sampleCode === 'en' ? 'es' : 'en';
  }

  function hasReading() {
    return Boolean(photoVisionReadings[sampleCode]);
  }

  function clearFeedback() {
    if (feedbackEl) feedbackEl.textContent = '';
  }

  function stopPlayback() {
    speechPlayer.stop();
    if (speakingIdx !== null) {
      speakingIdx = null;
      render();
    }
  }

  function rebuildTabs() {
    if (!tabsWrap) return;
    const fromCode = pair.from?.c || 'en';
    const primary = photoVisionLabels[pair.to.c] ? pair.to.c : 'es';
    const codes = [primary];
    for (const c of PRESETS) {
      if (!codes.includes(c) && c !== fromCode && allLangs[c]) codes.push(c);
      if (codes.length === 5) break;
    }
    if (codes.length < 5) {
      for (const c of PRESETS) {
        if (!codes.includes(c) && allLangs[c]) codes.push(c);
        if (codes.length === 5) break;
      }
    }
    tabsWrap.innerHTML = codes
      .map((c) => {
        const active = c === sampleCode;
        const name = allLangs[c]?.n || c;
        return `<button type="button" class="script-tab${active ? ' is-active' : ''}" data-vision-lang="${escapeHtml(c)}" aria-pressed="${active}">${escapeHtml(name)}</button>`;
      })
      .join('');
    for (const btn of tabsWrap.querySelectorAll('[data-vision-lang]')) {
      btn.addEventListener('click', () => {
        const nextCode = btn.dataset.visionLang;
        if (!nextCode || nextCode === sampleCode) return;
        stopPlayback();
        clearFeedback();
        sampleCode = nextCode;
        peekingIdx = null;
        readingSet.clear();
        if (!labelsOn) labelsOn = true;
        render();
      });
    }
  }

  function render() {
    const targetLabels = photoVisionLabels[sampleCode] || photoVisionLabels.es;
    const targetReadings = photoVisionReadings[sampleCode] || null;
    const srcCode = knownCode();
    const sourceLabels = photoVisionLabels[srcCode] || photoVisionLabels.en;
    const targetRtl = Boolean(allLangs[sampleCode]?.rt);
    const sourceRtl = Boolean(allLangs[srcCode]?.rt);
    const allReadingOn =
      Boolean(targetReadings) && photoVisionObjects.every((_, idx) => readingSet.has(idx));

    canvas.dataset.labelsOn = String(labelsOn);
    toggleBtn.classList.toggle('is-on', labelsOn);
    toggleBtn.setAttribute('aria-pressed', String(labelsOn));

    if (readingToggleBtn) {
      readingToggleBtn.hidden = !targetReadings || !labelsOn;
      readingToggleBtn.classList.toggle('is-on', allReadingOn);
      readingToggleBtn.setAttribute('aria-pressed', String(allReadingOn));
    }

    if (tabsWrap) {
      for (const btn of tabsWrap.querySelectorAll('[data-vision-lang]')) {
        const active = btn.dataset.visionLang === sampleCode;
        btn.classList.toggle('is-active', active);
        btn.setAttribute('aria-pressed', String(active));
      }
    }

    pins.forEach((pin, idx) => {
      const isActive = labelsOn && activeIdx === idx;
      const isPeeking = labelsOn && peekingIdx === idx;
      const isSpeaking = labelsOn && speakingIdx === idx;
      const showReading = Boolean(targetReadings) && readingSet.has(idx);
      const textEl = pin.querySelector('.photo-pin-text');
      if (textEl) {
        if (isPeeking) {
          textEl.textContent = sourceLabels[idx];
          textEl.lang = srcCode;
          textEl.dir = sourceRtl ? 'rtl' : 'ltr';
        } else if (showReading) {
          textEl.textContent = targetReadings[idx];
          textEl.lang = 'en';
          textEl.dir = 'ltr';
        } else {
          textEl.textContent = targetLabels[idx];
          textEl.lang = sampleCode;
          textEl.dir = targetRtl ? 'rtl' : 'ltr';
        }
      }
      pin.classList.toggle('is-active', isActive);
      pin.classList.toggle('is-peeking', isPeeking);
      pin.classList.toggle('is-speaking', isSpeaking);
      pin.setAttribute('aria-pressed', String(isActive));
      pin.tabIndex = labelsOn ? 0 : -1;
      const desc = `${targetLabels[idx]} (${sourceLabels[idx]})`;
      pin.setAttribute('aria-label', desc);
    });

    boxes.forEach((box, idx) => {
      box.classList.toggle('is-active', labelsOn && activeIdx === idx);
      box.classList.toggle('is-hovered', labelsOn && hoveredIdx === idx);
      box.classList.toggle('is-peeking', labelsOn && peekingIdx === idx);
      box.classList.toggle('is-speaking', labelsOn && speakingIdx === idx);
    });

    const shownIdx = activeIdx !== null ? activeIdx : 1;
    const activeTargetWord = targetLabels[shownIdx];
    const activeReading = targetReadings ? targetReadings[shownIdx] : '';
    const activeGloss = sourceLabels[shownIdx];

    dockTarget.textContent = activeTargetWord;
    dockTarget.lang = sampleCode;
    dockTarget.dir = targetRtl ? 'rtl' : 'ltr';
    if (dockReading) {
      dockReading.textContent = activeReading;
      dockReading.hidden = !activeReading;
    }
    dockGloss.textContent = activeGloss;
    dockGloss.lang = srcCode;
    dockGloss.dir = sourceRtl ? 'rtl' : 'ltr';

    if (speakBtn) {
      speakBtn.classList.toggle('is-speaking', speakingIdx === shownIdx);
      speakBtn.setAttribute('aria-label', `Listen to ${activeTargetWord}`);
    }

    if (peekCard && peekTarget && peekGloss) {
      if (labelsOn && peekingIdx !== null) {
        const pIdx = peekingIdx;
        peekTarget.textContent = targetLabels[pIdx];
        peekTarget.lang = sampleCode;
        peekTarget.dir = targetRtl ? 'rtl' : 'ltr';
        if (peekReading) {
          const r = targetReadings ? targetReadings[pIdx] : '';
          peekReading.textContent = r;
          peekReading.hidden = !r;
        }
        peekGloss.textContent = `= ${sourceLabels[pIdx]}`;
        peekGloss.lang = srcCode;
        peekGloss.dir = sourceRtl ? 'rtl' : 'ltr';
        peekCard.hidden = false;
      } else {
        peekCard.hidden = true;
      }
    }

    if (hintEl) {
      const hintKey = targetReadings ? 'photoVisionHintScript' : 'photoVisionHint';
      hintEl.dataset.i18n = hintKey;
      hintEl.textContent = targetReadings
        ? ui.photoVisionHintScript || 'Tap a label to hear · 2× tap for script · Hold to peek'
        : ui.photoVisionHint || 'Tap a label to hear · Hold to peek';
    }
  }

  async function speakPin(idx) {
    clearFeedback();
    activeIdx = idx;

    const targetLabels = photoVisionLabels[sampleCode] || photoVisionLabels.es;
    const spoken = targetLabels[idx];
    const targetCode = sampleCode.toLowerCase();
    const objId = photoVisionObjects[idx]?.id;

    const studioClipId = objId && STUDIO_PV_MAP[targetCode]?.[objId];
    if (studioClipId && studioAudio && studioVoiceData?.clips?.[studioClipId]) {
      await studioAudio.playClip(studioClipId, {
        rate: 1.0,
        onStart: () => {
          speakingIdx = idx;
          render();
        },
        onDone: () => {
          if (speakingIdx === idx) {
            speakingIdx = null;
            render();
          }
        },
      });
      return;
    }

    if (objId && photoVisionAudioLangs.has(targetCode)) {
      const mp3Url = `/assets/voice/pv/${targetCode}-${objId}.mp3`;
      await speechPlayer.playMp3(mp3Url, {
        onStart: () => {
          speakingIdx = idx;
          render();
        },
        onDone: () => {
          if (speakingIdx === idx) {
            speakingIdx = null;
            render();
          }
        },
        onError: () => {
          if (feedbackEl) feedbackEl.textContent = 'Couldn’t play the sample. Try again.';
        },
      });
      return;
    }

    speechPlayer.speakText(spoken, targetCode, {
      maxMs: 2400,
      onStart: () => {
        speakingIdx = idx;
        render();
      },
      onDone: () => {
        if (speakingIdx === idx) {
          speakingIdx = null;
          render();
        }
      },
      onUnavailable: () => {
        render();
        if (feedbackEl) {
          const targetName = allLangs[sampleCode]?.n || sampleCode;
          feedbackEl.textContent = (
            ui.unavailableVoiceTpl ||
            'Browser speech is unavailable for {target} here — Vipi speaks all 55 languages locally on your phone (try Spanish here).'
          ).replace('{target}', targetName);
        }
      },
    });
  }

  toggleBtn.addEventListener('click', () => {
    labelsOn = !labelsOn;
    if (!labelsOn) {
      peekingIdx = null;
      hoveredIdx = null;
      stopPlayback();
      clearFeedback();
    }
    render();
  });

  if (readingToggleBtn) {
    readingToggleBtn.addEventListener('click', () => {
      if (!hasReading()) return;
      const allOn = photoVisionObjects.every((_, idx) => readingSet.has(idx));
      readingSet.clear();
      if (!allOn) {
        photoVisionObjects.forEach((_, idx) => readingSet.add(idx));
      }
      peekingIdx = null;
      render();
    });
  }

  if (speakBtn) {
    speakBtn.addEventListener('click', () => {
      const idx = activeIdx !== null ? activeIdx : 1;
      if (!labelsOn) labelsOn = true;
      speakPin(idx);
    });
  }

  const HOLD_MS = 320;
  const DOUBLE_TAP_MS = 320;
  const MOVE_PX = 14;
  let lastTapAt = 0;
  let lastTapIdx = -1;

  pins.forEach((pin, idx) => {
    let holdTimer = 0;
    let keyHoldTimer = 0;
    let pressing = false;
    let didHold = false;
    let moved = false;
    let downX = 0;
    let downY = 0;
    let suppressClickUntil = 0;

    function clearHoldTimer() {
      if (holdTimer) {
        clearTimeout(holdTimer);
        holdTimer = 0;
      }
    }

    function endPeek() {
      if (peekingIdx === idx) {
        peekingIdx = null;
        render();
      }
    }

    function cleanupWindowPointer() {
      window.removeEventListener('pointerup', onPointerEnd);
      window.removeEventListener('pointercancel', onPointerCancel);
    }

    function onPointerEnd() {
      cleanupWindowPointer();
      clearHoldTimer();
      pressing = false;
      if (didHold) {
        didHold = false;
        suppressClickUntil = performance.now() + 450;
        endPeek();
      }
    }

    function onPointerCancel() {
      cleanupWindowPointer();
      clearHoldTimer();
      pressing = false;
      didHold = false;
      endPeek();
    }

    pin.addEventListener('pointerenter', (event) => {
      if (event.pointerType === 'touch') return;
      hoveredIdx = idx;
      render();
    });
    pin.addEventListener('pointerleave', (event) => {
      if (event.pointerType === 'touch') return;
      if (hoveredIdx === idx) {
        hoveredIdx = null;
        render();
      }
    });
    pin.addEventListener('focus', () => {
      if (pin.matches(':focus-visible')) {
        hoveredIdx = idx;
        render();
      }
    });
    pin.addEventListener('blur', () => {
      clearHoldTimer();
      if (keyHoldTimer) {
        clearTimeout(keyHoldTimer);
        keyHoldTimer = 0;
      }
      pressing = false;
      didHold = false;
      if (hoveredIdx === idx) hoveredIdx = null;
      if (peekingIdx === idx) peekingIdx = null;
      render();
    });

    pin.addEventListener('pointerdown', (event) => {
      if (event.pointerType === 'mouse' && event.button !== 0) return;
      pressing = true;
      didHold = false;
      moved = false;
      downX = event.clientX;
      downY = event.clientY;
      clearHoldTimer();
      holdTimer = setTimeout(() => {
        holdTimer = 0;
        if (!pressing || moved) return;
        didHold = true;
        suppressClickUntil = performance.now() + 450;
        clearFeedback();
        activeIdx = idx;
        peekingIdx = idx;
        render();
      }, HOLD_MS);
      window.addEventListener('pointerup', onPointerEnd);
      window.addEventListener('pointercancel', onPointerCancel);
    });

    pin.addEventListener('pointermove', (event) => {
      if (!pressing || moved) return;
      if (Math.hypot(event.clientX - downX, event.clientY - downY) > MOVE_PX) {
        moved = true;
        clearHoldTimer();
        if (didHold) {
          didHold = false;
          endPeek();
        }
      }
    });

    pin.addEventListener('contextmenu', (event) => {
      if (pressing || didHold || peekingIdx === idx) event.preventDefault();
    });

    // Trigger speech synchronously inside native `click` so iOS Safari and Android Chrome
    // always preserve user activation across every subsequent label tap.
    pin.addEventListener('click', () => {
      if (performance.now() < suppressClickUntil) return;
      const now = performance.now();
      if (hasReading() && lastTapIdx === idx && now - lastTapAt < DOUBLE_TAP_MS) {
        lastTapAt = 0;
        lastTapIdx = -1;
        stopPlayback();
        clearFeedback();
        peekingIdx = null;
        activeIdx = idx;
        if (readingSet.has(idx)) readingSet.delete(idx);
        else readingSet.add(idx);
        render();
        return;
      }
      lastTapAt = now;
      lastTapIdx = idx;
      peekingIdx = null;
      speakPin(idx);
    });

    pin.addEventListener('keydown', (event) => {
      if ((event.key === 's' || event.key === 'S') && !event.repeat && hasReading()) {
        event.preventDefault();
        stopPlayback();
        clearFeedback();
        peekingIdx = null;
        activeIdx = idx;
        if (readingSet.has(idx)) readingSet.delete(idx);
        else readingSet.add(idx);
        render();
        return;
      }
      if ((event.key === 'Enter' || event.key === ' ') && !event.repeat && !keyHoldTimer) {
        keyHoldTimer = setTimeout(() => {
          keyHoldTimer = 0;
          suppressClickUntil = performance.now() + 450;
          clearFeedback();
          activeIdx = idx;
          peekingIdx = idx;
          render();
        }, HOLD_MS);
      }
    });

    pin.addEventListener('keyup', (event) => {
      if (event.key !== 'Enter' && event.key !== ' ') return;
      if (keyHoldTimer) {
        clearTimeout(keyHoldTimer);
        keyHoldTimer = 0;
      } else if (peekingIdx === idx) {
        suppressClickUntil = performance.now() + 450;
        endPeek();
      }
    });
  });

  rebuildTabs();
  render();

  return {
    setPair(nextPair, nextUi) {
      stopPlayback();
      clearFeedback();
      pair = nextPair;
      ui = nextUi;
      sampleCode = photoVisionLabels[pair.to.c] ? pair.to.c : 'es';
      peekingIdx = null;
      hoveredIdx = null;
      readingSet.clear();
      rebuildTabs();
      render();
    },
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
  const toIsEn = to.c === 'en';
  const fromIsEn = from.c === 'en';

  let headline;
  let heroLead;
  let waitlistIntro;
  let downloadIntro;
  let shallowDesc;
  let deepDesc;
  let pageTitle;

  if (fromIsEn && !toIsEn) {
    headline = isRoot
      ? loc.headlineRoot || 'Fluency with friends.'
      : (loc.headlineTpl || 'Learn {target} as you chat.').replace('{target}', to.n);
    heroLead = isRoot ? loc.leadRoot : (loc.leadTpl || '').replaceAll('{target}', to.n);
    waitlistIntro = isRoot
      ? loc.waitlistIntroRoot
      : (loc.waitlistIntroTpl || '').replace('{target}', to.n);
    downloadIntro = isRoot
      ? loc.downloadIntroRoot
      : (loc.downloadIntroTpl || '').replace('{target}', to.n);
    shallowDesc = (loc.shallowDescTpl || '').replace('{target}', to.n);
    deepDesc = (loc.deepDescTpl || '').replaceAll('{target}', to.n);
    pageTitle = isRoot ? 'Vipi — Fluency with friends.' : `Vipi — ${headline}`;
  } else if (toIsEn) {
    headline = loc.headlineEn || `Learn English from ${from.n} as you chat.`;
    heroLead = loc.leadEn || '';
    waitlistIntro = loc.waitlistIntroEn || '';
    downloadIntro = loc.downloadIntroEn || '';
    shallowDesc = loc.shallowDescEn || '';
    deepDesc = loc.deepDescEn || '';
    pageTitle = loc.pageTitle || `Vipi — ${headline} (${from.nn} → English)`;
  } else {
    headline = loc.headlineAny || `Learn ${to.n} as you chat.`;
    heroLead = loc.leadAny || '';
    waitlistIntro = loc.waitlistIntroAny || '';
    downloadIntro = loc.downloadIntroAny || '';
    shallowDesc = loc.shallowDescAny || '';
    deepDesc = loc.deepDescAny || '';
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
    downloadIntro,
    shallowDesc,
    deepDesc,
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

  const brandLink = document.querySelector('.masthead .brand');
  if (brandLink && brandLink.querySelector('img')) {
    brandLink.innerHTML = VIPI_MARK_INLINE;
  }

  for (const el of document.querySelectorAll('[data-i18n]')) {
    const key = el.dataset.i18n;
    if (copy[key] !== undefined && copy[key] !== '') {
      if (WORDMARK_TITLE_KEYS.has(key)) el.innerHTML = brandifyTitle(copy[key]);
      else el.textContent = copy[key];
    }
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

const v111Demos = initializeV111Demos(studioVoiceData);
const conversationCtrls = [...document.querySelectorAll('.native-demo')].map((panel) =>
  initializeConversation(panel, initialPair, initialUiStrings),
);
const immersionCtrl = initializeImmersionDemos(initialPair, initialUiStrings);
const readingCtrl = initializeReadingDemo(initialUiStrings);
const photoVisionCtrl = initializePhotoVisionDemo(
  initialPair,
  initialUiStrings,
  v111Demos.studioAudio,
);
const waitlistCtrl = initializeWaitlist(initialUiStrings);
v111Demos.setTargetLanguage(currentTo);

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
  photoVisionCtrl.setPair(pair, immediateUi);
  v111Demos.setTargetLanguage(pair.to.c);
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
  photoVisionCtrl.setUi(fullLocale);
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

(function upgradeInitialBrandWordmarks() {
  const brandLink = document.querySelector('.masthead .brand');
  if (brandLink && brandLink.querySelector('img')) {
    brandLink.innerHTML = VIPI_MARK_INLINE;
  }
  for (const key of WORDMARK_TITLE_KEYS) {
    for (const el of document.querySelectorAll(`[data-i18n="${key}"]`)) {
      if (!el.querySelector('.vipi-wm') && /\bVipi\b/.test(el.textContent || '')) {
        el.innerHTML = brandifyTitle(el.textContent);
      }
    }
  }
})();
