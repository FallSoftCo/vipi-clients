import {
  thread,
  activeLanguage,
  languages,
  uiStrings,
} from './demo-conversation.js?v=157063b188c9';
import { initializeWaitlist } from './waitlist.js?v=abbba027767c';

function initializeConversation() {
  const byId = (id) => document.getElementById(id);
  const panel = byId('conversation'),
    history = byId('history');
  const modePill = byId('mode-toggle');
  const hand = modePill.querySelector('.gesture');
  const draftWords = byId('draft-words');
  const playback = byId('demo-playback');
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

  const frames = [];
  const modeExample = thread.findIndex((message) => message.id === 'bring-bread');
  function frame(position, phase, deep, delay, words = '') {
    frames.push({ position, phase, deep, delay, words });
  }
  for (let position = 0; position < thread.length; position++) {
    const message = thread[position],
      next = thread[position + 1];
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
  let step = 0,
    visible = false,
    timer = 0,
    started = 0,
    remaining = frames[0].delay;
  let position = 2,
    modeDeep = false,
    phase = 'read';
  function drawText(el, message) {
    const original = phase === 'original' && message === thread[position];
    const face = original ? 'original' : modeDeep ? 'deep' : 'shallow';
    if (el.dataset.face === face) return;
    el.dataset.face = face;
    const isEnFrom = document.documentElement.dataset.mode === 'english-from';
    const baseLang = isEnFrom
      ? activeLanguage.source.code
      : activeLanguage.code === 'en'
        ? 'es'
        : 'en';
    const baseRtl = isEnFrom ? activeLanguage.source.rtl : false;
    el.lang = face === 'deep' ? activeLanguage.code : baseLang;
    el.dir = face === 'deep' ? (activeLanguage.rtl ? 'rtl' : 'ltr') : baseRtl ? 'rtl' : 'ltr';
    if (face !== 'shallow') {
      el.textContent = message[face];
      return;
    }
    const [before, word, after] = message.shallow;
    const mark = document.createElement('mark');
    mark.lang = activeLanguage.code;
    mark.dir = activeLanguage.rtl ? 'rtl' : 'ltr';
    mark.textContent = word;
    if (/^\p{L}+$/u.test(word)) mark.className = 'single-word';
    el.replaceChildren(before, mark, after);
  }
  function bubble(m) {
    const out = m.sender === 'You',
      row = document.createElement('div'),
      b = document.createElement('div');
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
    drawText(txt, m);
    return row;
  }
  const typing = document.createElement('div');
  typing.className = 'typing';
  typing.setAttribute('aria-hidden', 'true');
  typing.append(uiStrings.typing || 'Auntie is typing', document.createElement('i'));
  const gesture = hand.cloneNode(true);
  const soundHint = document.createElement('span');
  soundHint.className = 'sound-hint';
  soundHint.setAttribute('aria-hidden', 'true');
  soundHint.textContent = uiStrings.listenHint || 'Listen';
  const dates = new Map();
  const initialDate = stream.querySelector('.chat-date');
  if (initialDate) dates.set(thread[0].day, initialDate);

  function renderRows() {
    // Keep enough preceding turns to fill the clipped illustration at every supported width.
    const selected = thread.slice(Math.max(0, position - 9), position + 1);
    const keep = new Set(selected.map((message) => message.id));
    for (const [id, row] of rows)
      if (!keep.has(id)) {
        row.remove();
        rows.delete(id);
      }
    const days = new Set(selected.map((message) => message.day));
    for (const [day, date] of dates)
      if (!days.has(day)) {
        date.remove();
        dates.delete(day);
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
  function draw() {
    panel.dataset.stage = phase;
    panel.classList.toggle('deep-view', modeDeep);
    byId('mode-name').textContent = modeDeep ? 'Deep' : 'Shallow';
    for (const message of thread.slice(Math.max(0, position - 9), position + 1)) {
      drawText(rows.get(message.id).querySelector('.message-text'), message);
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
    function animate(el, frames) {
      state.animations.push(el.animate(frames, timing));
    }
    for (const [i, { el, old, face, copy }] of previous.entries()) {
      if (face === el.dataset.face) continue;
      const end = next[i],
        button = el.closest('.native-bubble');
      button.classList.add('changing-face');
      state.buttons.push(button);
      const size = (metrics) => ({ width: metrics.width + 'px', height: metrics.height + 'px' });
      animate(button, [size(old), size(end)]);
      if (!copy) continue;
      // Keep each wrapped phrase intact. Only one complete face paints at any instant.
      copy.classList.add('departing-face');
      copy.setAttribute('aria-hidden', 'true');
      copy.removeAttribute('id');
      button.append(copy);
      state.ghosts.push(copy);
      const handoff = 0.4;
      // Both tracks switch at the same offset. The visible side retains reading contrast.
      function faceTrack(firstFace, box) {
        function at(fraction, firstVisible, offset) {
          const distance = firstFace ? fraction / handoff : (1 - fraction) / (1 - handoff);
          const nearSwitch = Math.min(1, Math.max(0, distance));
          const visible = firstFace === firstVisible;
          return {
            ...box,
            offset,
            opacity: visible ? 1 - 0.22 * nearSwitch : 0,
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
    draftWords.textContent = uiStrings.draftWord || 'Message';
    const pending = stream.querySelector('.checks[data-pending]');
    if (pending) {
      pending.textContent = '✓✓';
      delete pending.dataset.pending;
    }
  }
  function displayFrame() {
    const next = frames[step],
      changed = position !== next.position,
      wasPhase = phase;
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
    const row = rows.get(thread[position].id),
      target = row.querySelector('.native-bubble');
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
    if (reduced.matches) draw();
    else displayFrame();
    schedule();
  }
  if ('IntersectionObserver' in window) {
    playback.addEventListener('click', () => {
      userPaused = !userPaused;
      playback.querySelector('span').textContent = userPaused
        ? uiStrings.resume || 'Resume animation'
        : uiStrings.pause || 'Pause animation';
      playback.querySelector('use').setAttribute('href', userPaused ? '#i-play' : '#i-pause');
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
}

function initializePronunciation() {
  let currentAudio;
  for (const sample of document.querySelectorAll('[data-pronunciation]')) {
    const audio = sample.querySelector('audio');
    const button = sample.querySelector('button');
    const label = button.querySelector('span');
    const playLabel = label.textContent.trim();
    const feedback = sample.querySelector('.audio-feedback');
    if (!audio.canPlayType('audio/mpeg')) continue;

    audio.hidden = true;
    button.hidden = false;
    function updateButton() {
      label.textContent = audio.paused ? playLabel : uiStrings.pauseAudio || 'Pause audio';
      button.querySelector('use').setAttribute('href', audio.paused ? '#i-play' : '#i-pause');
    }
    audio.addEventListener('play', () => {
      if (currentAudio !== audio) currentAudio?.pause();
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
}

function initializeLanguagePicker() {
  const targetSelect = document.getElementById('header-language-select');
  const sourceSelect = document.getElementById('source-language-select');
  if (targetSelect) {
    targetSelect.addEventListener('change', () => {
      const slug = targetSelect.value;
      if (!slug) return;
      if (slug === 'english') {
        const src = sourceSelect?.value;
        window.location.assign(
          src && src !== 'english' && window.location.pathname !== '/learn/english/'
            ? '/learn/english/from/' + src + '/'
            : '/learn/english/',
        );
        return;
      }
      window.location.assign('/learn/' + slug + '/');
    });
  }
  if (sourceSelect) {
    sourceSelect.addEventListener('change', () => {
      const slug = sourceSelect.value;
      if (!slug) return;
      if (slug === 'english') {
        const tgt = targetSelect?.value;
        window.location.assign(tgt && tgt !== 'english' ? '/learn/' + tgt + '/' : '/');
        return;
      }
      window.location.assign('/learn/english/from/' + slug + '/');
    });
  }
}

function initializeSpeechPreview() {
  if (!('speechSynthesis' in window)) return;
  for (const wrap of document.querySelectorAll('[data-speak-wrap]')) {
    const btn = wrap.querySelector('[data-speak]');
    const fallback = wrap.querySelector('[data-speak-fallback]');
    if (!btn) continue;
    btn.hidden = false;
    if (fallback) fallback.hidden = true;
    btn.addEventListener('click', () => {
      window.speechSynthesis.cancel();
      const utterance = new SpeechSynthesisUtterance(btn.dataset.speak);
      utterance.lang = 'en-US';
      window.speechSynthesis.speak(utterance);
    });
  }
}

function initializeReadingDemo() {
  const root = document.getElementById('reading-demo');
  if (!root) return;
  const tabs = [...root.querySelectorAll('.script-tab')];
  const bubble = document.getElementById('reading-bubble');
  const text = document.getElementById('reading-text');
  const scriptLabel = document.getElementById('reading-script-label');
  const toggle = document.getElementById('reading-toggle');
  const meaning = document.getElementById('reading-meaning');
  if (!tabs.length || !bubble || !text || !scriptLabel || !toggle || !meaning) return;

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
      toggle.querySelector('span').textContent = (
        uiStrings.showScriptTpl || 'Show {lang} script'
      ).replace('{lang}', lang.name);
    } else {
      text.textContent = turn.deep;
      text.lang = lang.code;
      text.dir = lang.rtl ? 'rtl' : 'ltr';
      toggle.querySelector('span').textContent = uiStrings.showGuide || 'Show reading guide';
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
}

initializeLanguagePicker();
initializeConversation();
initializePronunciation();
initializeSpeechPreview();
initializeReadingDemo();
initializeWaitlist(uiStrings);
