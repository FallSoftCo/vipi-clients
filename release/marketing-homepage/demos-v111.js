// Interactive v1.1.1 feature demos powered by verified Broadcast DSP v3 studio audio.

function escapeHtml(text) {
  return String(text)
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&#39;');
}

function createStudioAudioPlayer(studioClips) {
  const probe = typeof Audio === 'function' ? new Audio() : null;
  const supportsOpus = Boolean(
    probe &&
    typeof probe.canPlayType === 'function' &&
    (probe.canPlayType('audio/ogg; codecs="opus"') === 'probably' ||
      probe.canPlayType('audio/ogg; codecs="opus"') === 'maybe'),
  );

  let currentAudio = null;
  let activeToken = 0;
  let rafId = 0;
  let stepTimer = 0;
  let activeDone = null;
  let audioCtx = null;

  function cancelVisuals() {
    if (rafId) {
      cancelAnimationFrame(rafId);
      rafId = 0;
    }
    if (stepTimer) {
      clearTimeout(stepTimer);
      stepTimer = 0;
    }
  }

  function stop() {
    activeToken += 1;
    cancelVisuals();
    const done = activeDone;
    activeDone = null;
    if (currentAudio) {
      const a = currentAudio;
      currentAudio = null;
      a.onended = null;
      a.onerror = null;
      try {
        a.pause();
      } catch {
        // Ignore pause failures
      }
    }
    if (done) done();
  }

  function playFallbackTone(durationMs = 360) {
    try {
      const Ctx = window.AudioContext || window.webkitAudioContext;
      if (!Ctx) return;
      if (!audioCtx) audioCtx = new Ctx();
      if (audioCtx.state === 'suspended') audioCtx.resume().catch(() => {});
      const now = audioCtx.currentTime;
      const osc = audioCtx.createOscillator();
      const gain = audioCtx.createGain();
      osc.type = 'sine';
      osc.frequency.setValueAtTime(523.25, now);
      osc.frequency.exponentialRampToValueAtTime(659.25, now + 0.12);
      gain.gain.setValueAtTime(0.001, now);
      gain.gain.exponentialRampToValueAtTime(0.06, now + 0.03);
      gain.gain.exponentialRampToValueAtTime(0.0001, now + Math.min(0.45, durationMs / 1000));
      osc.connect(gain);
      gain.connect(audioCtx.destination);
      osc.start(now);
      osc.stop(now + Math.min(0.46, durationMs / 1000 + 0.02));
    } catch {
      // Silent fallback when Web Audio is unavailable
    }
  }

  function clipUrl(clip, preferMp3 = false) {
    if (!clip) return '';
    if (!preferMp3 && supportsOpus && clip.ogg) return clip.ogg;
    return clip.mp3 || clip.ogg || '';
  }

  function playSingleInternal(clip, { rate = 1.0, token, onProgress }) {
    return new Promise((resolve) => {
      if (token !== activeToken || !clip) {
        resolve(false);
        return;
      }

      const tryPlay = (preferMp3) => {
        if (token !== activeToken) {
          resolve(false);
          return;
        }
        const url = clipUrl(clip, preferMp3);
        if (!url) {
          playFallbackTone(clip.duration_ms || 500);
          onProgress?.(1);
          resolve(false);
          return;
        }
        const audio = new Audio();
        audio.preload = 'none';
        audio.src = url;
        audio.playbackRate = rate;
        if ('preservesPitch' in audio) audio.preservesPitch = true;
        if ('webkitPreservesPitch' in audio) audio.webkitPreservesPitch = true;
        currentAudio = audio;

        let settled = false;
        const finish = (ok) => {
          if (settled) return;
          settled = true;
          cancelVisuals();
          if (currentAudio === audio) currentAudio = null;
          audio.onended = null;
          audio.onerror = null;
          onProgress?.(ok ? 1 : 0);
          resolve(ok);
        };

        const tick = () => {
          if (settled || token !== activeToken) return;
          const dur =
            Number.isFinite(audio.duration) && audio.duration > 0
              ? audio.duration
              : (clip.duration_ms || 800) / 1000;
          const pct = Math.max(0, Math.min(1, audio.currentTime / dur));
          onProgress?.(pct);
          rafId = requestAnimationFrame(tick);
        };

        audio.onended = () => finish(true);
        audio.onerror = () => {
          if (!preferMp3 && clip.mp3 && url !== clip.mp3) {
            tryPlay(true);
            return;
          }
          playFallbackTone(clip.duration_ms || 500);
          finish(false);
        };

        const fallbackTimeout = setTimeout(
          () => finish(true),
          Math.max(2500, Math.round(((clip.duration_ms || 900) / rate) * 2.2) + 800),
        );

        const origFinish = finish;
        const wrappedFinish = (ok) => {
          clearTimeout(fallbackTimeout);
          origFinish(ok);
        };
        audio.onended = () => wrappedFinish(true);

        const p = audio.play();
        rafId = requestAnimationFrame(tick);
        if (p && typeof p.catch === 'function') {
          p.catch((err) => {
            clearTimeout(fallbackTimeout);
            if (err?.name === 'AbortError' || token !== activeToken) {
              origFinish(false);
              return;
            }
            if (!preferMp3 && clip.mp3 && url !== clip.mp3) {
              tryPlay(true);
              return;
            }
            // Simulated visual progression + gentle Web Audio chime if autoplay blocked
            playFallbackTone(clip.duration_ms || 500);
            const simMs = Math.max(380, Math.round((clip.duration_ms || 750) / rate));
            const t0 = performance.now();
            const simTick = () => {
              if (settled || token !== activeToken) return;
              const elapsed = performance.now() - t0;
              onProgress?.(Math.min(1, elapsed / simMs));
              if (elapsed >= simMs) origFinish(true);
              else rafId = requestAnimationFrame(simTick);
            };
            rafId = requestAnimationFrame(simTick);
          });
        }
      };

      tryPlay(false);
    });
  }

  async function playClip(clipId, { rate = 1.0, onStart, onProgress, onDone } = {}) {
    const clip = studioClips[clipId];
    if (!clip) return false;
    stop();
    const token = activeToken;
    activeDone = onDone || null;
    onStart?.(clip);
    const ok = await playSingleInternal(clip, { rate, token, onProgress });
    if (token === activeToken) {
      activeDone = null;
      onDone?.(clip);
    }
    return ok;
  }

  async function playSequence(
    clipIds,
    { rate = 1.0, gapMs = 95, onStep, onProgress, onDone } = {},
  ) {
    const list = clipIds.map((id) => studioClips[id]).filter(Boolean);
    if (!list.length) return false;
    stop();
    const token = activeToken;
    activeDone = onDone || null;
    const total = list.length;

    for (let i = 0; i < total; i++) {
      if (token !== activeToken) return false;
      const clip = list[i];
      onStep?.(i, clip);
      await playSingleInternal(clip, {
        rate,
        token,
        onProgress: (p) => {
          if (token === activeToken) onProgress?.((i + p) / total, i, p);
        },
      });
      if (token !== activeToken) return false;
      if (i < total - 1 && gapMs > 0) {
        await new Promise((r) => {
          stepTimer = setTimeout(r, gapMs);
        });
      }
    }

    if (token === activeToken) {
      activeDone = null;
      onProgress?.(1, total - 1, 1);
      onDone?.();
    }
    return true;
  }

  return { playClip, playSequence, stop, supportsOpus };
}

// ============================================================================
// 1. CHAT-NATIVE IMMERSION PLAYGROUND (Shallow <-> Medium <-> Deep)
// ============================================================================

const IMMERSION_SCENES = {
  es: {
    name: 'Spanish',
    nativeName: 'Español',
    rtl: false,
    hasReading: false,
    contact: 'Maya',
    avatar: 'M',
    streak: 14,
    turns: [
      {
        out: false,
        time: '4:11 PM',
        original: 'Still up for coffee before the movie?',
        shallow: ['Still up for ', { t: 'café', clip: 'es-cafe' }, ' before the movie?'],
        medium: ['Still up for ', { t: 'un café', clip: 'es-cafe' }, ' antes de la película?'],
        deep: ['¿Todavía quieres ', { t: 'café', clip: 'es-cafe' }, ' antes de la película?'],
      },
      {
        out: true,
        time: '4:12 PM',
        original: 'Yes! Grabbing my keys right now',
        shallow: ['Yes! Grabbing my ', { t: 'llaves', clip: 'es-llaves' }, ' right now'],
        medium: ['¡Sí! Agarrando mis ', { t: 'llaves', clip: 'es-llaves' }, ' ahora mismo'],
        deep: ['¡Sí! Agarro mis ', { t: 'llaves', clip: 'es-llaves' }, ' ahora mismo'],
      },
      {
        out: false,
        time: '4:13 PM',
        original: 'Meet me by the park at five!',
        shallow: ['Meet me by the ', { t: 'parque', clip: 'es-parque' }, ' at five!'],
        medium: ['Nos vemos en el ', { t: 'parque', clip: 'es-parque' }, ' at five!'],
        deep: ['¡Nos vemos junto al ', { t: 'parque', clip: 'es-parque' }, ' a las cinco!'],
      },
      {
        out: true,
        time: '4:14 PM',
        original: 'Can I bring fresh bread for dinner too?',
        shallow: [
          'Can I bring fresh ',
          { t: 'pan', clip: 'es-pan' },
          ' for ',
          { t: 'cena', clip: 'es-cena' },
          '?',
        ],
        medium: [
          '¿Llevo ',
          { t: 'pan', clip: 'es-pan' },
          ' fresco para la ',
          { t: 'cena', clip: 'es-cena' },
          '?',
        ],
        deep: [
          '¿Puedo llevar ',
          { t: 'pan', clip: 'es-pan' },
          ' recién hecho para la ',
          { t: 'cena', clip: 'es-cena' },
          '?',
        ],
      },
    ],
    replies: [
      {
        en: 'Bringing coffee & bread!',
        target: '¡Llevo café y pan!',
        clip: 'es-cafe',
      },
      {
        en: 'See you tomorrow at the park!',
        target: '¡Nos vemos mañana en el parque!',
        clip: 'es-manana',
      },
      {
        en: 'Thank you so much!',
        target: '¡Muchas gracias!',
        clip: 'es-gracias',
      },
    ],
  },
  ja: {
    name: 'Japanese',
    nativeName: '日本語',
    rtl: false,
    hasReading: true,
    contact: 'Kenji',
    avatar: 'K',
    streak: 9,
    turns: [
      {
        out: false,
        time: '5:18 PM',
        original: 'Good morning! Up for coffee near the station?',
        shallow: [
          'Good morning! Up for ',
          { t: 'コーヒー', ruby: 'コーヒー', r: 'kōhī', clip: 'ja-kohi' },
          ' near the station?',
        ],
        medium: [
          { t: 'おはよう', ruby: 'おはよう', r: 'ohayō', clip: 'ja-ohayou' },
          '! Up for ',
          { t: 'コーヒー', ruby: 'コーヒー', r: 'kōhī', clip: 'ja-kohi' },
          ' near ',
          { t: '駅', ruby: '駅<rt>えき</rt>', r: 'eki', clip: 'ja-eki' },
          '?',
        ],
        deep: [
          { t: 'おはよう', ruby: 'おはよう', r: 'ohayō', clip: 'ja-ohayou' },
          '！',
          { t: '駅', ruby: '駅<rt>えき</rt>', r: 'eki', clip: 'ja-eki' },
          'の近くで',
          { t: 'コーヒー', ruby: 'コーヒー', r: 'kōhī', clip: 'ja-kohi' },
          '飲まない？',
        ],
        deepReading: 'Ohayō! Eki no chikaku de kōhī nomanai?',
      },
      {
        out: true,
        time: '5:19 PM',
        original: 'Yes! I can grab fresh bread too',
        shallow: [
          'Yes! I can grab fresh ',
          { t: 'パン', ruby: 'パン', r: 'pan', clip: 'ja-pan' },
          ' too',
        ],
        medium: [
          'もちろん！焼きたての',
          { t: 'パン', ruby: 'パン', r: 'pan', clip: 'ja-pan' },
          'も買っていくよ',
        ],
        deep: [
          'もちろん！',
          { t: 'パン', ruby: 'パン', r: 'pan', clip: 'ja-pan' },
          'も買って',
          { t: '駅', ruby: '駅<rt>えき</rt>', r: 'eki', clip: 'ja-eki' },
          'へ行くよ',
        ],
        deepReading: 'Mochiron! Pan mo katte eki e iku yo',
      },
      {
        out: false,
        time: '5:20 PM',
        original: 'Awesome, let’s walk through the park before dinner',
        shallow: [
          'Awesome, let’s walk through the ',
          { t: '公園', ruby: '公園<rt>こうえん</rt>', r: 'kōen', clip: 'ja-koen' },
          ' before dinner',
        ],
        medium: [
          { t: '公園', ruby: '公園<rt>こうえん</rt>', r: 'kōen', clip: 'ja-koen' },
          'を散歩してから ',
          { t: '夕食', ruby: '夕食<rt>ゆうしょく</rt>', r: 'yūshoku', clip: 'ja-yushoku' },
          ' にしよう',
        ],
        deep: [
          { t: '夕食', ruby: '夕食<rt>ゆうしょく</rt>', r: 'yūshoku', clip: 'ja-yushoku' },
          'の前に',
          { t: '公園', ruby: '公園<rt>こうえん</rt>', r: 'kōen', clip: 'ja-koen' },
          'を散歩しよう！',
        ],
        deepReading: 'Yūshoku no mae ni kōen o sanpo shiyō!',
      },
      {
        out: true,
        time: '5:21 PM',
        original: 'Thank you! Bringing water too',
        shallow: [
          { t: 'ありがとう', ruby: 'ありがとう', r: 'arigatō', clip: 'ja-arigatou' },
          '! Bringing water too',
        ],
        medium: [
          { t: 'ありがとう', ruby: 'ありがとう', r: 'arigatō', clip: 'ja-arigatou' },
          '！',
          { t: '水', ruby: '水<rt>みず</rt>', r: 'mizu', clip: 'ja-mizu' },
          'も持っていくね',
        ],
        deep: [
          { t: 'ありがとう', ruby: 'ありがとう', r: 'arigatō', clip: 'ja-arigatou' },
          '！冷たい',
          { t: '水', ruby: '水<rt>みず</rt>', r: 'mizu', clip: 'ja-mizu' },
          'も持っていくよ',
        ],
        deepReading: 'Arigatō! Tsumetai mizu mo motte iku yo',
      },
    ],
    replies: [
      {
        en: 'See you at the station!',
        target: '駅で待ってるね！ (Eki de matteru ne!)',
        clip: 'ja-eki',
      },
      {
        en: 'Bringing fresh bread!',
        target: 'パン買っていくよ！ (Pan katte iku yo!)',
        clip: 'ja-pan',
      },
      {
        en: 'Thank you!',
        target: 'ありがとう！ (Arigatō!)',
        clip: 'ja-arigatou',
      },
    ],
  },
  fr: {
    name: 'French',
    nativeName: 'Français',
    rtl: false,
    hasReading: false,
    contact: 'Camille',
    avatar: 'C',
    streak: 19,
    turns: [
      {
        out: false,
        time: '4:11 PM',
        original: 'Hello! Still up for coffee before the walk?',
        shallow: ['Hello! Still up for ', { t: 'café', clip: 'fr-cafe' }, ' before the walk?'],
        medium: [
          { t: 'Bonjour', clip: 'fr-bonjour' },
          ' ! Toujours partant pour un ',
          { t: 'café', clip: 'fr-cafe' },
          ' ?',
        ],
        deep: [
          { t: 'Bonjour', clip: 'fr-bonjour' },
          ' ! On prend un ',
          { t: 'café', clip: 'fr-cafe' },
          ' avant la promenade ?',
        ],
      },
      {
        out: true,
        time: '4:12 PM',
        original: 'Yes! Just grabbing my keys now',
        shallow: ['Yes! Just grabbing my ', { t: 'clés', clip: 'fr-cles' }, ' now'],
        medium: ['Oui ! Je prends mes ', { t: 'clés', clip: 'fr-cles' }, ' right now'],
        deep: ['Oui ! Je prends mes ', { t: 'clés', clip: 'fr-cles' }, ' tout de suite'],
      },
      {
        out: false,
        time: '4:13 PM',
        original: 'Meet me by the park at five!',
        shallow: ['Meet me by the ', { t: 'parc', clip: 'fr-parc' }, ' at five!'],
        medium: ['Retrouve-moi près du ', { t: 'parc', clip: 'fr-parc' }, ' à cinq heures !'],
        deep: ['Retrouve-moi près du ', { t: 'parc', clip: 'fr-parc' }, ' à dix-sept heures !'],
      },
      {
        out: true,
        time: '4:14 PM',
        original: 'I’ll bring warm bread for dinner — thank you!',
        shallow: [
          'I’ll bring warm ',
          { t: 'pain', clip: 'fr-pain' },
          ' for ',
          { t: 'dîner', clip: 'fr-diner' },
          '!',
        ],
        medium: [
          'J’apporte du ',
          { t: 'pain', clip: 'fr-pain' },
          ' pour le ',
          { t: 'dîner', clip: 'fr-diner' },
          ' — ',
          { t: 'merci', clip: 'fr-merci' },
          ' !',
        ],
        deep: [
          'J’apporte du ',
          { t: 'pain', clip: 'fr-pain' },
          ' chaud pour le ',
          { t: 'dîner', clip: 'fr-diner' },
          ' — ',
          { t: 'merci', clip: 'fr-merci' },
          ' !',
        ],
      },
    ],
    replies: [
      { en: 'On my way with coffee!', target: 'J’arrive avec le café !', clip: 'fr-cafe' },
      { en: 'See you at the park!', target: 'À tout à l’heure au parc !', clip: 'fr-parc' },
      { en: 'Thank you!', target: 'Merci beaucoup !', clip: 'fr-merci' },
    ],
  },
  ar: {
    name: 'Arabic',
    nativeName: 'العربية',
    rtl: true,
    hasReading: true,
    contact: 'Layla',
    avatar: 'L',
    streak: 11,
    turns: [
      {
        out: false,
        time: '4:11 PM',
        original: 'Hello! Still up for coffee this afternoon?',
        shallow: [
          'Hello! Still up for ',
          { t: 'قهوة', r: 'qahwa', clip: 'ar-qahwa' },
          ' this afternoon?',
        ],
        medium: [
          { t: 'مرحبا', r: 'marḥaban', clip: 'ar-marhaba' },
          '! هل نلتقي لشرب ',
          { t: 'قهوة', r: 'qahwa', clip: 'ar-qahwa' },
          '?',
        ],
        deep: [
          { t: 'مرحبا', r: 'marḥaban', clip: 'ar-marhaba' },
          '، هل نلتقي لشرب ',
          { t: 'قهوة', r: 'qahwa', clip: 'ar-qahwa' },
          ' اليوم؟',
        ],
        deepReading: 'Marḥaban, hal naltaqī li-shurb qahwa al-yawm?',
      },
      {
        out: true,
        time: '4:12 PM',
        original: 'Yes! Grabbing my key right now',
        shallow: [
          'Yes! Grabbing my ',
          { t: 'مفتاح', r: 'miftāḥ', clip: 'ar-miftah' },
          ' right now',
        ],
        medium: ['نعم! آخذ ', { t: 'مفتاح', r: 'miftāḥ', clip: 'ar-miftah' }, ' البيت الآن'],
        deep: ['نعم! سآخذ ', { t: 'مفتاح', r: 'miftāḥ', clip: 'ar-miftah' }, ' المنزل وأخرج الآن'],
        deepReading: 'Naʿam! Sa-ākhudh miftāḥ al-manzil wa-akhruj al-ān',
      },
      {
        out: false,
        time: '4:13 PM',
        original: 'Meet me by the park before dinner!',
        shallow: [
          'Meet me by the ',
          { t: 'حديقة', r: 'ḥadīqa', clip: 'ar-hadiqa' },
          ' before dinner!',
        ],
        medium: [
          'نلتقي عند الـ',
          { t: 'حديقة', r: 'ḥadīqa', clip: 'ar-hadiqa' },
          ' قبل الـ',
          { t: 'عشاء', r: 'ʿashāʾ', clip: 'ar-asha' },
          '!',
        ],
        deep: [
          'لِنلتقي عند ',
          { t: 'حديقة', r: 'ḥadīqa', clip: 'ar-hadiqa' },
          ' الحي قبل ',
          { t: 'عشاء', r: 'ʿashāʾ', clip: 'ar-asha' },
          ' الليلة!',
        ],
        deepReading: 'Li-naltaqī ʿinda ḥadīqat al-ḥayy qabla ʿashāʾ al-layla!',
      },
      {
        out: true,
        time: '4:14 PM',
        original: 'Bringing warm bread too — thank you!',
        shallow: [
          'Bringing warm ',
          { t: 'خبز', r: 'khubz', clip: 'ar-khubz' },
          ' too — ',
          { t: 'شكرا', r: 'shukran', clip: 'ar-shukran' },
          '!',
        ],
        medium: [
          'سأحضر ',
          { t: 'خبز', r: 'khubz', clip: 'ar-khubz' },
          ' طازج معي — ',
          { t: 'شكرا', r: 'shukran', clip: 'ar-shukran' },
          '!',
        ],
        deep: [
          'سأُحضر معي ',
          { t: 'خبز', r: 'khubz', clip: 'ar-khubz' },
          ' طازج — ',
          { t: 'شكرا', r: 'shukran', clip: 'ar-shukran' },
          '!',
        ],
        deepReading: 'Sa-uḥḍir maʿī khubz ṭāzaj — shukran!',
      },
    ],
    replies: [
      { en: 'Bringing warm bread!', target: 'سأحضر خبز طازج! (khubz)', clip: 'ar-khubz' },
      { en: 'See you at the park!', target: 'أراك عند الحديقة! (ḥadīqa)', clip: 'ar-hadiqa' },
      { en: 'Thank you!', target: 'شكرا جزيلا! (shukran)', clip: 'ar-shukran' },
    ],
  },
  sw: {
    name: 'Swahili',
    nativeName: 'Kiswahili',
    rtl: false,
    hasReading: false,
    contact: 'Amina',
    avatar: 'A',
    streak: 22,
    turns: [
      {
        out: false,
        time: '4:11 PM',
        original: 'What’s up, friend? How are things?',
        shallow: [
          { t: 'Mambo', clip: 'sw-mambo' },
          ' ',
          { t: 'vipi', clip: 'sw-vipi' },
          ', friend?',
        ],
        medium: [
          { t: 'Mambo', clip: 'sw-mambo' },
          ' ',
          { t: 'vipi', clip: 'sw-vipi' },
          ', ',
          { t: 'rafiki', clip: 'sw-rafiki' },
          '?',
        ],
        deep: [
          { t: 'Mambo', clip: 'sw-mambo' },
          ' ',
          { t: 'vipi', clip: 'sw-vipi' },
          ' ',
          { t: 'rafiki', clip: 'sw-rafiki' },
          ' yangu?',
        ],
      },
      {
        out: true,
        time: '4:12 PM',
        original: 'All good! Want coffee this evening?',
        shallow: ['All good! Want ', { t: 'kahawa', clip: 'sw-kahawa' }, ' this evening?'],
        medium: [
          'Poa sana! Want ',
          { t: 'kahawa', clip: 'sw-kahawa' },
          ' hii ',
          { t: 'jioni', clip: 'sw-jioni' },
          '?',
        ],
        deep: [
          'Poa sana! Tunywe ',
          { t: 'kahawa', clip: 'sw-kahawa' },
          ' leo ',
          { t: 'jioni', clip: 'sw-jioni' },
          '?',
        ],
      },
      {
        out: false,
        time: '4:13 PM',
        original: 'Yes! I’m bringing fresh bread and that book',
        shallow: ['Yes! I’m bringing fresh ', { t: 'mkate', clip: 'sw-mkate' }, ' and that book'],
        medium: [
          'Ndiyo! Naleta ',
          { t: 'mkate', clip: 'sw-mkate' },
          ' na kile ',
          { t: 'kitabu', clip: 'sw-kitabu' },
        ],
        deep: [
          'Ndiyo! Nitaleta ',
          { t: 'mkate', clip: 'sw-mkate' },
          ' mpya na ',
          { t: 'kitabu', clip: 'sw-kitabu' },
          ' chako',
        ],
      },
      {
        out: true,
        time: '4:14 PM',
        original: 'Thank you so much, friend!',
        shallow: [{ t: 'Asante', clip: 'sw-asante' }, ' so much, friend!'],
        medium: [
          { t: 'Asante', clip: 'sw-asante' },
          ' sana, ',
          { t: 'rafiki', clip: 'sw-rafiki' },
          '!',
        ],
        deep: [
          { t: 'Asante', clip: 'sw-asante' },
          ' sana, ',
          { t: 'rafiki', clip: 'sw-rafiki' },
          ' yangu!',
        ],
      },
    ],
    replies: [
      { en: 'What’s up, friend!', target: 'Mambo vipi, rafiki!', clip: 'sw-vipi' },
      { en: 'Bringing coffee!', target: 'Naleta kahawa!', clip: 'sw-kahawa' },
      { en: 'Thank you!', target: 'Asante sana!', clip: 'sw-asante' },
    ],
  },
};

const DEPTH_META = {
  shallow: { pct: 33, label: '1 new word per text' },
  medium: { pct: 66, label: 'Key phrases blended' },
  deep: { pct: 100, label: 'Full-sentence immersion' },
};

function initImmersionPlayground(studioAudio, studioClips) {
  const root = document.getElementById('immersion-playground');
  if (!root) return { setLanguage() {} };

  const langTabs = [...root.querySelectorAll('[data-pg-lang]')];
  const depthBtns = [...root.querySelectorAll('[data-pg-depth]')];
  const meterFill = root.querySelector('[data-pg-meter]');
  const meterCaption = root.querySelector('[data-pg-caption]');
  const avatarEl = root.querySelector('[data-pg-avatar]');
  const contactEl = root.querySelector('[data-pg-contact]');
  const streakEl = root.querySelector('[data-pg-streak]');
  const langChipEl = root.querySelector('[data-pg-lang-chip]');
  const readingToggle = root.querySelector('[data-pg-reading]');
  const peekToggle = root.querySelector('[data-pg-peek]');
  const threadEl = root.querySelector('[data-pg-thread]');
  const popover = root.querySelector('[data-pg-popover]');
  const popWord = root.querySelector('[data-pg-pop-word]');
  const popIpa = root.querySelector('[data-pg-pop-ipa]');
  const popGloss = root.querySelector('[data-pg-pop-gloss]');
  const popSpeaker = root.querySelector('[data-pg-pop-speaker]');
  const popPlay = root.querySelector('[data-pg-pop-play]');
  const popClose = root.querySelector('[data-pg-pop-close]');
  const replyChipsEl = root.querySelector('[data-pg-reply-chips]');
  const composePreviewEn = root.querySelector('[data-pg-compose-en]');
  const composePreviewTarget = root.querySelector('[data-pg-compose-target]');
  const composeHearBtn = root.querySelector('[data-pg-compose-hear]');
  const shallowDescEl = root.querySelector('[data-pg-shallow-desc]');
  const deepDescEl = root.querySelector('[data-pg-deep-desc]');

  if (!threadEl || !depthBtns.length) return { setLanguage() {} };

  let lang = 'es';
  let depth = 'shallow';
  let showReading = true;
  let peekingOriginal = false;
  let activeClipId = null;
  let selectedReplyIdx = 0;

  function renderTokens(parts, scene, isDeep) {
    const frag = document.createDocumentFragment();
    for (const part of parts) {
      if (typeof part === 'string') {
        frag.append(document.createTextNode(part));
      } else {
        const btn = document.createElement('button');
        btn.type = 'button';
        btn.className = 'pg-word-token';
        if (activeClipId === part.clip) btn.classList.add('is-selected');
        btn.dataset.clip = part.clip;
        btn.lang = lang;
        if (scene.rtl) btn.dir = 'rtl';
        if (lang === 'ja' && showReading && part.ruby && part.ruby.includes('<rt>')) {
          btn.innerHTML = `<ruby>${part.ruby}</ruby>`;
        } else {
          btn.textContent = part.t;
        }
        const clip = studioClips[part.clip];
        btn.setAttribute(
          'aria-label',
          `${part.t}${clip ? ` (${clip.gloss})` : ''} — tap to inspect and hear native voice`,
        );
        frag.append(btn);
        if (scene.hasReading && showReading && part.r && !isDeep && lang !== 'ja') {
          const rSpan = document.createElement('span');
          rSpan.className = 'pg-inline-reading';
          rSpan.dir = 'ltr';
          rSpan.textContent = ` (${part.r})`;
          frag.append(rSpan);
        }
      }
    }
    return frag;
  }

  function openWordPopover(clipId, autoPlay = true) {
    const clip = studioClips[clipId];
    if (!clip || !popover) return;
    activeClipId = clipId;
    if (popWord) {
      popWord.textContent = clip.word;
      popWord.lang = clip.lang;
      popWord.dir = IMMERSION_SCENES[clip.lang]?.rtl ? 'rtl' : 'ltr';
    }
    if (popIpa) {
      const parts = [];
      if (clip.reading) parts.push(clip.reading);
      if (clip.ipa) parts.push(clip.ipa);
      popIpa.textContent = parts.join(' · ');
      popIpa.hidden = !parts.length;
    }
    if (popGloss) popGloss.textContent = clip.gloss;
    if (popSpeaker) {
      popSpeaker.textContent = `Native · ${clip.speaker} · ${clip.license}`;
    }
    popover.hidden = false;
    highlightSelectedToken();

    if (autoPlay) {
      playPopoverClip();
    }
  }

  function highlightSelectedToken() {
    for (const tok of threadEl.querySelectorAll('.pg-word-token')) {
      tok.classList.toggle('is-selected', tok.dataset.clip === activeClipId);
    }
  }

  function playPopoverClip() {
    if (!activeClipId) return;
    studioAudio.playClip(activeClipId, {
      rate: 1.0,
      onStart: () => popPlay?.classList.add('is-playing'),
      onDone: () => popPlay?.classList.remove('is-playing'),
    });
  }

  function renderReplies(scene) {
    if (!replyChipsEl) return;
    const replies = scene.replies || [];
    if (selectedReplyIdx >= replies.length) selectedReplyIdx = 0;
    replyChipsEl.innerHTML = replies
      .map(
        (r, idx) =>
          `<button type="button" class="pg-reply-chip${idx === selectedReplyIdx ? ' is-active' : ''}" data-reply-idx="${idx}">${escapeHtml(r.en)}</button>`,
      )
      .join('');
    const active = replies[selectedReplyIdx];
    if (active) {
      if (composePreviewEn) composePreviewEn.textContent = `Typing: “${active.en}”`;
      if (composePreviewTarget) {
        composePreviewTarget.textContent = active.target;
        composePreviewTarget.lang = lang;
        composePreviewTarget.dir = scene.rtl ? 'rtl' : 'ltr';
      }
      if (composeHearBtn) {
        composeHearBtn.dataset.clip = active.clip;
        composeHearBtn.setAttribute('aria-label', `Hear ${active.target}`);
      }
    }
  }

  function render(animate = false) {
    const scene = IMMERSION_SCENES[lang] || IMMERSION_SCENES.es;
    const dMeta = DEPTH_META[depth] || DEPTH_META.shallow;

    for (const tab of langTabs) {
      const on = tab.dataset.pgLang === lang;
      tab.classList.toggle('is-active', on);
      tab.setAttribute('aria-pressed', String(on));
    }
    for (const btn of depthBtns) {
      const on = btn.dataset.pgDepth === depth;
      btn.classList.toggle('is-active', on);
      btn.setAttribute('aria-pressed', String(on));
    }
    if (meterFill) meterFill.style.width = `${dMeta.pct}%`;
    if (meterCaption) meterCaption.textContent = dMeta.label;
    if (avatarEl) avatarEl.textContent = scene.avatar;
    if (contactEl) contactEl.textContent = scene.contact;
    if (streakEl) streakEl.textContent = String(scene.streak);
    if (langChipEl) langChipEl.textContent = scene.nativeName;
    if (document.documentElement.lang === 'en') {
      if (shallowDescEl) {
        shallowDescEl.textContent = `Introduces at most one new ${scene.name} word per message while keeping the rest familiar, and repeats words you’ve already seen.`;
      }
      if (deepDescEl) {
        deepDescEl.textContent = `Read the whole message in ${scene.name}. Press and hold any bubble in the app to check the exact original wording.`;
      }
    }

    if (readingToggle) {
      readingToggle.hidden = !scene.hasReading;
      readingToggle.classList.toggle('is-on', showReading);
      readingToggle.setAttribute('aria-pressed', String(showReading));
    }
    if (peekToggle) {
      peekToggle.classList.toggle('is-on', peekingOriginal);
      peekToggle.setAttribute('aria-pressed', String(peekingOriginal));
    }

    threadEl.replaceChildren();
    for (const turn of scene.turns) {
      const row = document.createElement('div');
      row.className = `pg-turn ${turn.out ? 'pg-turn--out' : 'pg-turn--in'}`;

      const bubble = document.createElement('div');
      bubble.className = `pg-bubble${peekingOriginal ? ' is-peeking' : ''}`;
      if (scene.rtl && !peekingOriginal && depth !== 'shallow') {
        bubble.dir = 'rtl';
      } else {
        bubble.dir = 'ltr';
      }

      const body = document.createElement('div');
      body.className = 'pg-bubble-text';
      if (peekingOriginal) {
        body.textContent = turn.original;
        body.lang = 'en';
        body.dir = 'ltr';
      } else {
        body.append(renderTokens(turn[depth] || turn.shallow, scene, depth === 'deep'));
      }
      bubble.append(body);

      if (
        !peekingOriginal &&
        depth === 'deep' &&
        scene.hasReading &&
        showReading &&
        turn.deepReading
      ) {
        const rd = document.createElement('div');
        rd.className = 'pg-bubble-reading';
        rd.dir = 'ltr';
        rd.textContent = turn.deepReading;
        bubble.append(rd);
      }

      const meta = document.createElement('span');
      meta.className = 'pg-stamp';
      if (peekingOriginal) {
        const tag = document.createElement('span');
        tag.className = 'pg-orig-tag';
        tag.textContent = 'Original';
        meta.append(tag);
      }
      meta.append(document.createTextNode(turn.time));
      if (turn.out) {
        const chk = document.createElement('span');
        chk.className = 'checks';
        chk.textContent = '✓✓';
        meta.append(chk);
      }
      bubble.append(meta);
      row.append(bubble);
      threadEl.append(row);
    }

    if (animate && threadEl.animate && !matchMedia('(prefers-reduced-motion: reduce)').matches) {
      threadEl.animate(
        [
          { opacity: 0.45, transform: 'translateY(4px)' },
          { opacity: 1, transform: 'translateY(0)' },
        ],
        { duration: 220, easing: 'cubic-bezier(0.2, 0.7, 0.2, 1)' },
      );
    }

    renderReplies(scene);
  }

  for (const tab of langTabs) {
    tab.addEventListener('click', () => {
      const next = tab.dataset.pgLang;
      if (!next || next === lang) return;
      studioAudio.stop();
      lang = next;
      selectedReplyIdx = 0;
      peekingOriginal = false;
      activeClipId = null;
      if (popover) popover.hidden = true;
      render(true);
    });
  }

  for (const btn of depthBtns) {
    btn.addEventListener('click', () => {
      const next = btn.dataset.pgDepth;
      if (!next || next === depth) return;
      depth = next;
      peekingOriginal = false;
      render(true);
    });
  }

  readingToggle?.addEventListener('click', () => {
    showReading = !showReading;
    render(false);
  });

  peekToggle?.addEventListener('click', () => {
    peekingOriginal = !peekingOriginal;
    if (peekingOriginal && popover) popover.hidden = true;
    render(false);
  });

  threadEl.addEventListener('click', (event) => {
    const tok = event.target.closest?.('.pg-word-token');
    if (!tok) return;
    openWordPopover(tok.dataset.clip, true);
  });

  popPlay?.addEventListener('click', () => playPopoverClip());
  popClose?.addEventListener('click', () => {
    studioAudio.stop();
    activeClipId = null;
    if (popover) popover.hidden = true;
    highlightSelectedToken();
  });

  replyChipsEl?.addEventListener('click', (event) => {
    const chip = event.target.closest?.('[data-reply-idx]');
    if (!chip) return;
    selectedReplyIdx = Number(chip.dataset.replyIdx) || 0;
    const scene = IMMERSION_SCENES[lang] || IMMERSION_SCENES.es;
    renderReplies(scene);
    const active = scene.replies[selectedReplyIdx];
    if (active?.clip) {
      studioAudio.playClip(active.clip, {
        onStart: () => composeHearBtn?.classList.add('is-playing'),
        onDone: () => composeHearBtn?.classList.remove('is-playing'),
      });
    }
  });

  composeHearBtn?.addEventListener('click', () => {
    const cid = composeHearBtn.dataset.clip;
    if (!cid) return;
    studioAudio.playClip(cid, {
      onStart: () => composeHearBtn.classList.add('is-playing'),
      onDone: () => composeHearBtn.classList.remove('is-playing'),
    });
  });

  render(false);

  return {
    setLanguage(code) {
      if (IMMERSION_SCENES[code] && code !== lang) {
        studioAudio.stop();
        lang = code;
        selectedReplyIdx = 0;
        peekingOriginal = false;
        activeClipId = null;
        if (popover) popover.hidden = true;
        render(false);
      }
    },
  };
}

// ============================================================================
// 2. FLAGSHIP NATIVE HUMAN PRONUNCIATION STUDIO (Broadcast DSP v3)
// ============================================================================

const VOICE_SHOWCASE = {
  es: {
    nativeLabel: 'Español',
    regionLabel: 'Spanish · Broadcast DSP v3',
    rtl: false,
    phraseEnglish: '“Hello! Coffee & bread tomorrow at the park — thank you.”',
    phraseClips: ['es-hola', 'es-cafe', 'es-pan', 'es-manana', 'es-parque', 'es-gracias'],
    cards: ['es-cafe', 'es-llaves', 'es-parque', 'es-pan', 'es-manana', 'es-gracias'],
  },
  ja: {
    nativeLabel: '日本語',
    regionLabel: 'Japanese · Broadcast DSP v3',
    rtl: false,
    phraseEnglish: '“Good morning! Coffee, bread, park — thank you.”',
    phraseClips: ['ja-ohayou', 'ja-kohi', 'ja-pan', 'ja-koen', 'ja-arigatou'],
    cards: ['ja-ohayou', 'ja-kohi', 'ja-pan', 'ja-eki', 'ja-koen', 'ja-arigatou'],
  },
  fr: {
    nativeLabel: 'Français',
    regionLabel: 'French · Broadcast DSP v3',
    rtl: false,
    phraseEnglish: '“Hello! Coffee & bread at the park — thank you.”',
    phraseClips: ['fr-bonjour', 'fr-cafe', 'fr-pain', 'fr-parc', 'fr-merci'],
    cards: ['fr-bonjour', 'fr-cafe', 'fr-cles', 'fr-parc', 'fr-pain', 'fr-merci'],
  },
  ar: {
    nativeLabel: 'العربية',
    regionLabel: 'Arabic · Broadcast DSP v3',
    rtl: true,
    phraseEnglish: '“Hello! Coffee, bread, park — thank you.”',
    phraseClips: ['ar-marhaba', 'ar-qahwa', 'ar-khubz', 'ar-hadiqa', 'ar-shukran'],
    cards: ['ar-marhaba', 'ar-qahwa', 'ar-miftah', 'ar-hadiqa', 'ar-khubz', 'ar-shukran'],
  },
  de: {
    nativeLabel: 'Deutsch',
    regionLabel: 'German · Broadcast DSP v3',
    rtl: false,
    phraseEnglish: '“Hello! Coffee & bread at the park — thank you.”',
    phraseClips: ['de-hallo', 'de-kaffee', 'de-brot', 'de-park', 'de-danke'],
    cards: ['de-hallo', 'de-kaffee', 'de-brot', 'de-park', 'de-abendessen', 'de-danke'],
  },
  sw: {
    nativeLabel: 'Kiswahili',
    regionLabel: 'Swahili · Broadcast DSP v3',
    rtl: false,
    phraseEnglish: '“Mambo vipi, friend! Coffee & bread — thank you.”',
    phraseClips: ['sw-mambo', 'sw-vipi', 'sw-rafiki', 'sw-kahawa', 'sw-mkate', 'sw-asante'],
    cards: ['sw-mambo', 'sw-vipi', 'sw-rafiki', 'sw-kahawa', 'sw-mkate', 'sw-asante'],
  },
};

const PLAYBACK_MODES = [
  { id: 'normal', rate: 1.0, gapMs: 75, badge: '1.0× Native' },
  { id: 'slow', rate: 0.72, gapMs: 165, badge: '0.72× Slow' },
  { id: 'words', rate: 0.92, gapMs: 420, badge: 'Word-by-Word' },
];

function initVoicesStudio(studioAudio, studioData) {
  const root = document.getElementById('voices-studio');
  if (!root || !studioData?.clips) return { setLanguage() {} };

  const clips = studioData.clips;
  const packMeta = studioData.pack_meta || {};

  const langBtns = [...root.querySelectorAll('[data-vs-lang]')];
  const modeBtns = [...root.querySelectorAll('[data-vs-mode]')];
  const cycleBtn = root.querySelector('[data-vs-cycle]');
  const playBtn = root.querySelector('[data-vs-play]');
  const regionEl = root.querySelector('[data-vs-region]');
  const packBadgeEl = root.querySelector('[data-vs-pack-size]');
  const phraseEl = root.querySelector('[data-vs-phrase]');
  const phraseGlossEl = root.querySelector('[data-vs-gloss]');
  const waveformEl = root.querySelector('[data-vs-waveform]');
  const metaSpeakerEl = root.querySelector('[data-vs-speaker]');
  const cardsEl = root.querySelector('[data-vs-cards]');

  let lang = 'es';
  let modeIdx = 0;
  let isPlaying = false;
  let activeCardClipId = null;
  let activeWordIndex = -1;

  function currentMode() {
    return PLAYBACK_MODES[modeIdx] || PLAYBACK_MODES[0];
  }

  function drawWaveform(peaks, progress = 0) {
    if (!waveformEl) return;
    const bars = waveformEl.children;
    const list = peaks && peaks.length ? peaks : Array(24).fill(36);
    if (bars.length !== list.length) {
      waveformEl.innerHTML = list
        .map(
          (h) => `<span class="vs-bar" style="height:${Math.max(16, Math.min(100, h))}%"></span>`,
        )
        .join('');
    } else {
      for (let i = 0; i < list.length; i++) {
        bars[i].style.height = `${Math.max(16, Math.min(100, list[i]))}%`;
      }
    }
    const litCount = Math.round(progress * list.length);
    for (let i = 0; i < waveformEl.children.length; i++) {
      waveformEl.children[i].classList.toggle('is-lit', i < litCount);
    }
  }

  function combinedPhrasePeaks(clipIds) {
    const merged = [];
    const targetBars = 48;
    const raw = [];
    for (const id of clipIds) {
      const p = clips[id]?.peaks || [];
      raw.push(...p);
    }
    if (!raw.length) return Array(targetBars).fill(40);
    const step = raw.length / targetBars;
    for (let i = 0; i < targetBars; i++) {
      const start = Math.floor(i * step);
      const end = Math.max(start + 1, Math.floor((i + 1) * step));
      let peak = 18;
      for (let j = start; j < end && j < raw.length; j++) {
        if (raw[j] > peak) peak = raw[j];
      }
      merged.push(peak);
    }
    return merged;
  }

  function setSpeakerMeta(clip) {
    if (!metaSpeakerEl || !clip) return;
    metaSpeakerEl.textContent = `Speaker: ${clip.speaker} · ${clip.lufs.toFixed(1)} LUFS · ${clip.license}`;
  }

  function render() {
    const spec = VOICE_SHOWCASE[lang] || VOICE_SHOWCASE.es;
    const meta = packMeta[lang];
    const mode = currentMode();

    for (const btn of langBtns) {
      const on = btn.dataset.vsLang === lang;
      btn.classList.toggle('is-active', on);
      btn.setAttribute('aria-pressed', String(on));
    }
    for (const btn of modeBtns) {
      const on = btn.dataset.vsMode === mode.id;
      btn.classList.toggle('is-active', on);
      btn.setAttribute('aria-pressed', String(on));
    }
    if (cycleBtn) {
      cycleBtn.textContent = `Tap to cycle · ${mode.badge}`;
    }
    if (regionEl) regionEl.textContent = spec.regionLabel;
    if (packBadgeEl && meta) {
      packBadgeEl.textContent = `${meta.pack_mb} MB · ${meta.term_count.toLocaleString()} words · 100% offline`;
    }
    if (phraseGlossEl) phraseGlossEl.textContent = spec.phraseEnglish;
    if (playBtn) {
      playBtn.classList.toggle('is-playing', isPlaying && !activeCardClipId);
      playBtn.setAttribute('aria-pressed', String(isPlaying && !activeCardClipId));
    }

    if (phraseEl) {
      phraseEl.dir = spec.rtl ? 'rtl' : 'ltr';
      phraseEl.innerHTML = spec.phraseClips
        .map((cid, idx) => {
          const c = clips[cid];
          if (!c) return '';
          const active = activeWordIndex === idx;
          const rTag = c.reading ? `<span class="vs-tok-read">${escapeHtml(c.reading)}</span>` : '';
          return `<button type="button" class="vs-phrase-token${active ? ' is-active' : ''}" data-vs-token="${escapeHtml(cid)}" data-vs-idx="${idx}" lang="${escapeHtml(lang)}"><span class="vs-tok-word">${escapeHtml(c.word)}</span>${rTag}</button>`;
        })
        .join('');
    }

    const firstClip = clips[spec.phraseClips[0]];
    if (firstClip && !isPlaying) {
      setSpeakerMeta(firstClip);
      drawWaveform(combinedPhrasePeaks(spec.phraseClips), 0);
    }

    if (cardsEl) {
      cardsEl.innerHTML = spec.cards
        .map((cid) => {
          const c = clips[cid];
          if (!c) return '';
          const playing = activeCardClipId === cid;
          const sub = [c.reading, c.ipa].filter(Boolean).join(' · ');
          return (
            `<button type="button" class="vs-word-card${playing ? ' is-playing' : ''}" data-vs-card="${escapeHtml(cid)}" aria-pressed="${playing}">` +
            `<span class="vs-card-top">` +
            `<strong class="vs-card-word" lang="${escapeHtml(c.lang)}" dir="${spec.rtl ? 'rtl' : 'ltr'}">${escapeHtml(c.word)}</strong>` +
            `<span class="vs-card-icon" aria-hidden="true"><svg viewBox="0 0 16 16"><path d="M2.5 6.2h2.7l3.3-2.8v9.2L5.2 9.8H2.5V6.2Z" fill="currentColor"/><path d="M11 5.6a3.4 3.4 0 0 1 0 4.8M12.9 3.8a6 6 0 0 1 0 8.4" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round"/></svg></span>` +
            `</span>` +
            `<span class="vs-card-gloss">${escapeHtml(c.gloss)}</span>` +
            (sub ? `<span class="vs-card-ipa">${escapeHtml(sub)}</span>` : '') +
            `<span class="vs-card-meta">${escapeHtml(c.license)} · ${(c.duration_ms / 1000).toFixed(2)}s</span>` +
            `</button>`
          );
        })
        .join('');
    }
  }

  function updatePhraseHighlight(idx) {
    activeWordIndex = idx;
    if (!phraseEl) return;
    for (const tok of phraseEl.querySelectorAll('.vs-phrase-token')) {
      tok.classList.toggle('is-active', Number(tok.dataset.vsIdx) === idx);
    }
  }

  function updateCardHighlight() {
    if (!cardsEl) return;
    for (const card of cardsEl.querySelectorAll('.vs-word-card')) {
      const on = card.dataset.vsCard === activeCardClipId;
      card.classList.toggle('is-playing', on);
      card.setAttribute('aria-pressed', String(on));
    }
  }

  async function playPhrase() {
    if (isPlaying && !activeCardClipId) {
      studioAudio.stop();
      return;
    }
    const spec = VOICE_SHOWCASE[lang] || VOICE_SHOWCASE.es;
    const mode = currentMode();
    const peaks = combinedPhrasePeaks(spec.phraseClips);
    activeCardClipId = null;
    updateCardHighlight();
    isPlaying = true;
    playBtn?.classList.add('is-playing');
    playBtn?.setAttribute('aria-pressed', 'true');

    await studioAudio.playSequence(spec.phraseClips, {
      rate: mode.rate,
      gapMs: mode.gapMs,
      onStep: (idx, clip) => {
        updatePhraseHighlight(idx);
        setSpeakerMeta(clip);
      },
      onProgress: (overall) => drawWaveform(peaks, overall),
      onDone: () => {
        isPlaying = false;
        updatePhraseHighlight(-1);
        playBtn?.classList.remove('is-playing');
        playBtn?.setAttribute('aria-pressed', 'false');
        drawWaveform(peaks, 0);
      },
    });
  }

  async function playWordCard(clipId, idxInPhrase = -1) {
    const clip = clips[clipId];
    if (!clip) return;
    const mode = currentMode();
    const rate = mode.id === 'slow' ? 0.72 : 1.0;
    activeCardClipId = clipId;
    isPlaying = true;
    playBtn?.classList.remove('is-playing');
    updateCardHighlight();
    if (idxInPhrase >= 0) updatePhraseHighlight(idxInPhrase);
    setSpeakerMeta(clip);
    drawWaveform(clip.peaks, 0);

    await studioAudio.playClip(clipId, {
      rate,
      onProgress: (p) => drawWaveform(clip.peaks, p),
      onDone: () => {
        isPlaying = false;
        activeCardClipId = null;
        updateCardHighlight();
        updatePhraseHighlight(-1);
        const spec = VOICE_SHOWCASE[lang] || VOICE_SHOWCASE.es;
        drawWaveform(combinedPhrasePeaks(spec.phraseClips), 0);
      },
    });
  }

  for (const btn of langBtns) {
    btn.addEventListener('click', () => {
      const next = btn.dataset.vsLang;
      if (!next || next === lang) return;
      studioAudio.stop();
      lang = next;
      isPlaying = false;
      activeCardClipId = null;
      activeWordIndex = -1;
      render();
    });
  }

  for (const btn of modeBtns) {
    btn.addEventListener('click', () => {
      const idx = PLAYBACK_MODES.findIndex((m) => m.id === btn.dataset.vsMode);
      if (idx >= 0) {
        studioAudio.stop();
        modeIdx = idx;
        render();
      }
    });
  }

  cycleBtn?.addEventListener('click', () => {
    studioAudio.stop();
    modeIdx = (modeIdx + 1) % PLAYBACK_MODES.length;
    render();
    playPhrase();
  });

  playBtn?.addEventListener('click', () => playPhrase());

  phraseEl?.addEventListener('click', (event) => {
    const tok = event.target.closest?.('[data-vs-token]');
    if (!tok) return;
    playWordCard(tok.dataset.vsToken, Number(tok.dataset.vsIdx));
  });

  cardsEl?.addEventListener('click', (event) => {
    const card = event.target.closest?.('[data-vs-card]');
    if (!card) return;
    playWordCard(card.dataset.vsCard, -1);
  });

  render();

  return {
    setLanguage(code) {
      if (VOICE_SHOWCASE[code] && code !== lang) {
        studioAudio.stop();
        lang = code;
        isPlaying = false;
        activeCardClipId = null;
        activeWordIndex = -1;
        render();
      }
    },
  };
}

// ============================================================================
// 3. VOICE CREDITS & CC ATTRIBUTION DIALOG
// ============================================================================

function initCreditsDialog(studioData) {
  const dialog = document.getElementById('voice-credits-dialog');
  if (!dialog || !studioData?.attributions) return;

  const listEl = dialog.querySelector('[data-credits-list]');
  const noticesEl = dialog.querySelector('[data-credits-notices]');
  const closeBtn = dialog.querySelector('[data-credits-close]');

  let populated = false;
  function populate() {
    if (populated) return;
    populated = true;
    const byLang = new Map();
    for (const item of studioData.attributions) {
      if (!byLang.has(item.lang)) byLang.set(item.lang, []);
      byLang.get(item.lang).push(item);
    }
    const langNames = {
      es: 'Spanish (Español)',
      ja: 'Japanese (日本語)',
      fr: 'French (Français)',
      ar: 'Arabic (العربية)',
      de: 'German (Deutsch)',
      sw: 'Swahili (Kiswahili)',
    };
    if (listEl) {
      const blocks = [];
      for (const [code, items] of byLang) {
        const rows = items
          .map(
            (it) =>
              `<li>` +
              `<strong lang="${escapeHtml(it.lang)}">${escapeHtml(it.word)}</strong> — ` +
              `<span>${escapeHtml(it.speaker)}</span> · ` +
              `<a href="${escapeHtml(it.license_url)}" target="_blank" rel="noopener noreferrer">${escapeHtml(it.license)}</a> · ` +
              `<a href="${escapeHtml(it.source_url)}" target="_blank" rel="noopener noreferrer">Source</a>` +
              `</li>`,
          )
          .join('');
        blocks.push(
          `<div class="credits-group"><h4>${escapeHtml(langNames[code] || code)}</h4><ul>${rows}</ul></div>`,
        );
      }
      listEl.innerHTML = blocks.join('');
    }
    if (noticesEl && studioData.notices) {
      noticesEl.innerHTML =
        `<p><strong>Audio processing notice:</strong> ${escapeHtml(studioData.notices.modification)}</p>` +
        `<p><strong>ShareAlike notice:</strong> ${escapeHtml(studioData.notices.share_alike)}</p>` +
        `<p><strong>Disclaimer:</strong> ${escapeHtml(studioData.notices.warranty)}</p>`;
    }
  }

  function openDialog() {
    populate();
    if (typeof dialog.showModal === 'function') dialog.showModal();
    else dialog.setAttribute('open', '');
  }

  for (const trigger of document.querySelectorAll('[data-open-credits]')) {
    trigger.addEventListener('click', (event) => {
      event.preventDefault();
      openDialog();
    });
  }

  closeBtn?.addEventListener('click', () => {
    if (typeof dialog.close === 'function') dialog.close();
    else dialog.removeAttribute('open');
  });

  dialog.addEventListener('click', (event) => {
    if (event.target === dialog && typeof dialog.close === 'function') {
      dialog.close();
    }
  });
}

// ============================================================================
// 4. PHOTO OCR & SANDBOXED IMMERSION BROWSER SWITCHER (inside #photo-vision)
// ============================================================================

const OCR_MENUS = {
  es: {
    shop: 'CAFETERÍA EL SOL',
    sub: 'Madrid · Abierto hoy 08:00',
    rtl: false,
    items: [
      {
        id: 'cafe',
        text: 'Café con leche',
        gloss: 'Coffee with milk',
        reading: '',
        price: '€2.80',
        clip: 'es-cafe',
      },
      {
        id: 'pan',
        text: 'Pan recién horneado',
        gloss: 'Freshly baked bread',
        reading: '',
        price: '€3.20',
        clip: 'es-pan',
      },
      {
        id: 'naranja',
        text: 'Jugo de naranja',
        gloss: 'Fresh orange juice',
        reading: '',
        price: '€3.50',
        clip: 'es-naranja',
      },
      {
        id: 'leche',
        text: 'Leche de avena',
        gloss: 'Oat milk',
        reading: '',
        price: '+€0.40',
        clip: 'es-leche',
      },
      {
        id: 'gracias',
        text: '¡Gracias por su visita!',
        gloss: 'Thank you for visiting!',
        reading: '',
        price: '★',
        clip: 'es-gracias',
      },
    ],
  },
  ja: {
    shop: '喫茶 太陽',
    sub: '東京・本日営業 08:00',
    rtl: false,
    items: [
      {
        id: 'kohi',
        text: '挽きたてコーヒー',
        gloss: 'Freshly ground coffee',
        reading: 'hikitake kōhī',
        price: '¥480',
        clip: 'ja-kohi',
      },
      {
        id: 'pan',
        text: '焼きたてパン',
        gloss: 'Freshly baked bread',
        reading: 'yakitake pan',
        price: '¥360',
        clip: 'ja-pan',
      },
      {
        id: 'mizu',
        text: '冷たいお水',
        gloss: 'Chilled water',
        reading: 'tsumetai omizu',
        price: '無料',
        clip: 'ja-mizu',
      },
      {
        id: 'eki',
        text: '駅まえ通り 2分',
        gloss: '2 min from Station St.',
        reading: 'ekimae-dōri',
        price: '→',
        clip: 'ja-eki',
      },
      {
        id: 'arigatou',
        text: 'ありがとうございます',
        gloss: 'Thank you very much',
        reading: 'arigatō gozaimasu',
        price: '★',
        clip: 'ja-arigatou',
      },
    ],
  },
  fr: {
    shop: 'BOULANGERIE SOLEIL',
    sub: 'Lyon · Ouvert dès 07h30',
    rtl: false,
    items: [
      {
        id: 'cafe',
        text: 'Café crème',
        gloss: 'Espresso with steamed milk',
        reading: '',
        price: '3,20 €',
        clip: 'fr-cafe',
      },
      {
        id: 'pain',
        text: 'Pain au levain',
        gloss: 'Sourdough bread',
        reading: '',
        price: '4,10 €',
        clip: 'fr-pain',
      },
      {
        id: 'lait',
        text: 'Lait chaud au miel',
        gloss: 'Warm milk with honey',
        reading: '',
        price: '3,40 €',
        clip: 'fr-lait',
      },
      {
        id: 'bonjour',
        text: 'Bonjour & bienvenue',
        gloss: 'Hello & welcome',
        reading: '',
        price: '☀',
        clip: 'fr-bonjour',
      },
      {
        id: 'merci',
        text: 'Merci et à demain !',
        gloss: 'Thank you & see you tomorrow!',
        reading: '',
        price: '★',
        clip: 'fr-merci',
      },
    ],
  },
  ar: {
    shop: 'مقهى الشمس',
    sub: 'عمّان · مفتوح اليوم ٠٨:٠٠',
    rtl: true,
    items: [
      {
        id: 'qahwa',
        text: 'قهوة عربية طازجة',
        gloss: 'Fresh Arabic coffee',
        reading: 'qahwa ʿarabiyya',
        price: '٢.٥٠ د',
        clip: 'ar-qahwa',
      },
      {
        id: 'khubz',
        text: 'خبز ساخن من الفرن',
        gloss: 'Warm oven-baked bread',
        reading: 'khubz sākhin',
        price: '١.٨٠ د',
        clip: 'ar-khubz',
      },
      {
        id: 'halib',
        text: 'حليب بالهيل',
        gloss: 'Cardamom milk',
        reading: 'ḥalīb bil-hāl',
        price: '٢.٠٠ د',
        clip: 'ar-halib',
      },
      {
        id: 'marhaba',
        text: 'مرحبا بكم في مقهانا',
        gloss: 'Welcome to our café',
        reading: 'marḥaban bikum',
        price: '☀',
        clip: 'ar-marhaba',
      },
      {
        id: 'shukran',
        text: 'شكرا لزيارتكم',
        gloss: 'Thank you for visiting',
        reading: 'shukran',
        price: '★',
        clip: 'ar-shukran',
      },
    ],
  },
};

const BROWSER_ARTICLES = {
  es: {
    url: 'cafeteria-guia.es/manana',
    rtl: false,
    titleShallow: 'A Morning Ritual: Fresh Coffee & Warm Bread',
    titleDeep: 'Un ritual de mañana: café recién hecho y pan tibio',
    shallow: [
      'Start early by the ',
      { t: 'parque', clip: 'es-parque' },
      ' with a hot cup of ',
      { t: 'café', clip: 'es-cafe' },
      ' and sliced sourdough ',
      { t: 'pan', clip: 'es-pan' },
      '. Bring a favorite ',
      { t: 'libro', clip: 'es-libro' },
      ' and enjoy fresh ',
      { t: 'naranja', clip: 'es-naranja' },
      ' before heading home for ',
      { t: 'cena', clip: 'es-cena' },
      '.',
    ],
    deep: [
      'Empieza temprano junto al ',
      { t: 'parque', clip: 'es-parque' },
      ' con una taza de ',
      { t: 'café', clip: 'es-cafe' },
      ' y ',
      { t: 'pan', clip: 'es-pan' },
      ' recién horneado. Lleva tu ',
      { t: 'libro', clip: 'es-libro' },
      ' favorito y jugo de ',
      { t: 'naranja', clip: 'es-naranja' },
      ' antes de volver para la ',
      { t: 'cena', clip: 'es-cena' },
      '.',
    ],
  },
  ja: {
    url: 'tokyo-kissa.jp/morning',
    rtl: false,
    titleShallow: 'Morning Walk Near the Station',
    titleDeep: '朝の散歩：駅前コーヒーと焼きたてパン',
    shallow: [
      'Stop by the shop two minutes from ',
      { t: '駅', ruby: '駅<rt>えき</rt>', clip: 'ja-eki' },
      ' for hand-poured ',
      { t: 'コーヒー', ruby: 'コーヒー', clip: 'ja-kohi' },
      ' and warm ',
      { t: 'パン', ruby: 'パン', clip: 'ja-pan' },
      '. Read a ',
      { t: '本', ruby: '本<rt>ほん</rt>', clip: 'ja-hon' },
      ' beside the ',
      { t: '公園', ruby: '公園<rt>こうえん</rt>', clip: 'ja-koen' },
      ' with cold ',
      { t: '水', ruby: '水<rt>みず</rt>', clip: 'ja-mizu' },
      '.',
    ],
    deep: [
      { t: '駅', ruby: '駅<rt>えき</rt>', clip: 'ja-eki' },
      'から二分のお店で香り豊かな',
      { t: 'コーヒー', ruby: 'コーヒー', clip: 'ja-kohi' },
      'と焼きたての',
      { t: 'パン', ruby: 'パン', clip: 'ja-pan' },
      'を楽しもう。静かな',
      { t: '公園', ruby: '公園<rt>こうえん</rt>', clip: 'ja-koen' },
      'で',
      { t: '本', ruby: '本<rt>ほん</rt>', clip: 'ja-hon' },
      'を開き、冷たい',
      { t: '水', ruby: '水<rt>みず</rt>', clip: 'ja-mizu' },
      'をひと口。',
    ],
  },
  fr: {
    url: 'carnets-lyon.fr/matin',
    rtl: false,
    titleShallow: 'A Quiet Morning by the Park',
    titleDeep: 'Un matin calme près du parc',
    shallow: [
      'Begin the day near the ',
      { t: 'parc', clip: 'fr-parc' },
      ' with a hot ',
      { t: 'café', clip: 'fr-cafe' },
      ', warm ',
      { t: 'lait', clip: 'fr-lait' },
      ', and crusty ',
      { t: 'pain', clip: 'fr-pain' },
      '. Open your favorite ',
      { t: 'livre', clip: 'fr-livre' },
      ' before planning ',
      { t: 'dîner', clip: 'fr-diner' },
      '.',
    ],
    deep: [
      'Commencez la matinée près du ',
      { t: 'parc', clip: 'fr-parc' },
      ' avec un ',
      { t: 'café', clip: 'fr-cafe' },
      ', un peu de ',
      { t: 'lait', clip: 'fr-lait' },
      ' chaud et du ',
      { t: 'pain', clip: 'fr-pain' },
      ' croustillant. Ouvrez votre ',
      { t: 'livre', clip: 'fr-livre' },
      ' avant de préparer le ',
      { t: 'dîner', clip: 'fr-diner' },
      '.',
    ],
  },
  ar: {
    url: 'amman-guide.ar/sabah',
    rtl: true,
    titleShallow: 'Morning Coffee & Reading in the Park',
    titleDeep: 'صباح هادئ: قهوة دافئة وكتاب في الحديقة',
    shallow: [
      'Enjoy a peaceful morning in the ',
      { t: 'حديقة', clip: 'ar-hadiqa' },
      ' with fresh ',
      { t: 'قهوة', clip: 'ar-qahwa' },
      ' and warm ',
      { t: 'خبز', clip: 'ar-khubz' },
      '. Bring a ',
      { t: 'كتاب', clip: 'ar-kitab' },
      ' before meeting friends for ',
      { t: 'عشاء', clip: 'ar-asha' },
      '.',
    ],
    deep: [
      'استمتع بصباح هادئ في ',
      { t: 'حديقة', clip: 'ar-hadiqa' },
      ' الحي مع فنجان ',
      { t: 'قهوة', clip: 'ar-qahwa' },
      ' و',
      { t: 'خبز', clip: 'ar-khubz' },
      ' دافئ. افتح ',
      { t: 'كتاب', clip: 'ar-kitab' },
      ' قبل لقاء الأصدقاء على ',
      { t: 'عشاء', clip: 'ar-asha' },
      '.',
    ],
  },
};

function initPhotoOcrAndBrowser(studioAudio, studioClips) {
  const section = document.getElementById('photo-vision');
  if (!section) return { setLanguage() {} };

  const modeTabs = [...section.querySelectorAll('[data-pw-mode]')];
  const labelsPane = section.querySelector('[data-pw-pane="labels"]');
  const ocrPane = section.querySelector('[data-pw-pane="ocr"]');
  const browserPane = section.querySelector('[data-pw-pane="browser"]');
  const ocrLangBtns = [...section.querySelectorAll('[data-ocr-lang]')];
  const ocrShopEl = section.querySelector('[data-ocr-shop]');
  const ocrSubEl = section.querySelector('[data-ocr-sub]');
  const ocrListEl = section.querySelector('[data-ocr-list]');
  const ocrResultWord = section.querySelector('[data-ocr-res-word]');
  const ocrResultGloss = section.querySelector('[data-ocr-res-gloss]');
  const ocrResultRead = section.querySelector('[data-ocr-res-read]');
  const ocrHearBtn = section.querySelector('[data-ocr-hear]');

  const brLangBtns = [...section.querySelectorAll('[data-br-lang]')];
  const brDepthBtns = [...section.querySelectorAll('[data-br-depth]')];
  const brUrlEl = section.querySelector('[data-br-url]');
  const brTitleEl = section.querySelector('[data-br-title]');
  const brBodyEl = section.querySelector('[data-br-body]');
  const brGlossBar = section.querySelector('[data-br-gloss-bar]');
  const brGlossWord = section.querySelector('[data-br-gloss-word]');
  const brGlossMeaning = section.querySelector('[data-br-gloss-meaning]');
  const brGlossIpa = section.querySelector('[data-br-gloss-ipa]');
  const brGlossPlay = section.querySelector('[data-br-gloss-play]');

  if (!modeTabs.length) return { setLanguage() {} };

  let activeMode = 'labels';
  let ocrLang = 'es';
  let ocrIdx = 0;
  let brLang = 'es';
  let brDepth = 'shallow';
  let brActiveClip = 'es-cafe';

  function renderMode() {
    for (const tab of modeTabs) {
      const on = tab.dataset.pwMode === activeMode;
      tab.classList.toggle('is-active', on);
      tab.setAttribute('aria-pressed', String(on));
    }
    if (labelsPane) labelsPane.hidden = activeMode !== 'labels';
    if (ocrPane) ocrPane.hidden = activeMode !== 'ocr';
    if (browserPane) browserPane.hidden = activeMode !== 'browser';
  }

  function renderOcr() {
    const menu = OCR_MENUS[ocrLang] || OCR_MENUS.es;
    if (ocrIdx >= menu.items.length) ocrIdx = 0;
    for (const btn of ocrLangBtns) {
      const on = btn.dataset.ocrLang === ocrLang;
      btn.classList.toggle('is-active', on);
      btn.setAttribute('aria-pressed', String(on));
    }
    if (ocrShopEl) {
      ocrShopEl.textContent = menu.shop;
      ocrShopEl.lang = ocrLang;
    }
    if (ocrSubEl) ocrSubEl.textContent = menu.sub;
    if (ocrListEl) {
      ocrListEl.dir = menu.rtl ? 'rtl' : 'ltr';
      ocrListEl.innerHTML = menu.items
        .map(
          (item, idx) =>
            `<button type="button" class="ocr-hotspot${idx === ocrIdx ? ' is-active' : ''}" data-ocr-idx="${idx}" aria-pressed="${idx === ocrIdx}">` +
            `<span class="ocr-line-text" lang="${escapeHtml(ocrLang)}">${escapeHtml(item.text)}</span>` +
            `<span class="ocr-line-price">${escapeHtml(item.price)}</span>` +
            `</button>`,
        )
        .join('');
    }
    const active = menu.items[ocrIdx];
    if (active) {
      if (ocrResultWord) {
        ocrResultWord.textContent = active.text;
        ocrResultWord.lang = ocrLang;
        ocrResultWord.dir = menu.rtl ? 'rtl' : 'ltr';
      }
      if (ocrResultGloss) ocrResultGloss.textContent = active.gloss;
      if (ocrResultRead) {
        ocrResultRead.textContent = active.reading;
        ocrResultRead.hidden = !active.reading;
      }
      if (ocrHearBtn) ocrHearBtn.dataset.clip = active.clip;
    }
  }

  function renderBrowser() {
    const art = BROWSER_ARTICLES[brLang] || BROWSER_ARTICLES.es;
    for (const btn of brLangBtns) {
      const on = btn.dataset.brLang === brLang;
      btn.classList.toggle('is-active', on);
      btn.setAttribute('aria-pressed', String(on));
    }
    for (const btn of brDepthBtns) {
      const on = btn.dataset.brDepth === brDepth;
      btn.classList.toggle('is-active', on);
      btn.setAttribute('aria-pressed', String(on));
    }
    if (brUrlEl) brUrlEl.textContent = art.url;
    if (brTitleEl) {
      brTitleEl.textContent = brDepth === 'deep' ? art.titleDeep : art.titleShallow;
      brTitleEl.dir = brDepth === 'deep' && art.rtl ? 'rtl' : 'ltr';
      brTitleEl.lang = brDepth === 'deep' ? brLang : 'en';
    }
    if (brBodyEl) {
      brBodyEl.dir = brDepth === 'deep' && art.rtl ? 'rtl' : 'ltr';
      brBodyEl.replaceChildren();
      const parts = brDepth === 'deep' ? art.deep : art.shallow;
      for (const part of parts) {
        if (typeof part === 'string') {
          brBodyEl.append(document.createTextNode(part));
        } else {
          const b = document.createElement('button');
          b.type = 'button';
          b.className = `br-word-chip${brActiveClip === part.clip ? ' is-selected' : ''}`;
          b.dataset.brClip = part.clip;
          b.lang = brLang;
          if (part.ruby && part.ruby.includes('<rt>')) {
            b.innerHTML = `<ruby>${part.ruby}</ruby>`;
          } else {
            b.textContent = part.t;
          }
          brBodyEl.append(b);
        }
      }
    }
    updateBrowserGloss(brActiveClip);
  }

  function updateBrowserGloss(clipId) {
    const clip = studioClips[clipId];
    if (!clip || !brGlossBar) return;
    brActiveClip = clipId;
    if (brGlossWord) {
      brGlossWord.textContent = clip.word;
      brGlossWord.lang = clip.lang;
      brGlossWord.dir = BROWSER_ARTICLES[clip.lang]?.rtl ? 'rtl' : 'ltr';
    }
    if (brGlossMeaning) brGlossMeaning.textContent = clip.gloss;
    if (brGlossIpa) {
      const info = [clip.reading, clip.ipa].filter(Boolean).join(' · ');
      brGlossIpa.textContent = info;
      brGlossIpa.hidden = !info;
    }
    if (brGlossPlay) brGlossPlay.dataset.clip = clipId;
    if (brBodyEl) {
      for (const chip of brBodyEl.querySelectorAll('.br-word-chip')) {
        chip.classList.toggle('is-selected', chip.dataset.brClip === clipId);
      }
    }
  }

  for (const tab of modeTabs) {
    tab.addEventListener('click', () => {
      studioAudio.stop();
      activeMode = tab.dataset.pwMode;
      renderMode();
    });
  }

  for (const btn of ocrLangBtns) {
    btn.addEventListener('click', () => {
      studioAudio.stop();
      ocrLang = btn.dataset.ocrLang;
      ocrIdx = 0;
      renderOcr();
    });
  }

  ocrListEl?.addEventListener('click', (event) => {
    const row = event.target.closest?.('[data-ocr-idx]');
    if (!row) return;
    ocrIdx = Number(row.dataset.ocrIdx) || 0;
    renderOcr();
    const item = (OCR_MENUS[ocrLang] || OCR_MENUS.es).items[ocrIdx];
    if (item?.clip) {
      studioAudio.playClip(item.clip, {
        onStart: () => ocrHearBtn?.classList.add('is-playing'),
        onDone: () => ocrHearBtn?.classList.remove('is-playing'),
      });
    }
  });

  ocrHearBtn?.addEventListener('click', () => {
    const cid = ocrHearBtn.dataset.clip;
    if (!cid) return;
    studioAudio.playClip(cid, {
      onStart: () => ocrHearBtn.classList.add('is-playing'),
      onDone: () => ocrHearBtn.classList.remove('is-playing'),
    });
  });

  for (const btn of brLangBtns) {
    btn.addEventListener('click', () => {
      studioAudio.stop();
      brLang = btn.dataset.brLang;
      const firstTok = (BROWSER_ARTICLES[brLang] || BROWSER_ARTICLES.es).shallow.find(
        (x) => typeof x !== 'string',
      );
      if (firstTok) brActiveClip = firstTok.clip;
      renderBrowser();
    });
  }

  for (const btn of brDepthBtns) {
    btn.addEventListener('click', () => {
      brDepth = btn.dataset.brDepth;
      renderBrowser();
    });
  }

  brBodyEl?.addEventListener('click', (event) => {
    const chip = event.target.closest?.('[data-br-clip]');
    if (!chip) return;
    const cid = chip.dataset.brClip;
    updateBrowserGloss(cid);
    studioAudio.playClip(cid, {
      onStart: () => brGlossPlay?.classList.add('is-playing'),
      onDone: () => brGlossPlay?.classList.remove('is-playing'),
    });
  });

  brGlossPlay?.addEventListener('click', () => {
    const cid = brGlossPlay.dataset.clip;
    if (!cid) return;
    studioAudio.playClip(cid, {
      onStart: () => brGlossPlay.classList.add('is-playing'),
      onDone: () => brGlossPlay.classList.remove('is-playing'),
    });
  });

  renderMode();
  renderOcr();
  renderBrowser();

  return {
    setLanguage(code) {
      if (OCR_MENUS[code]) {
        ocrLang = code;
        ocrIdx = 0;
        renderOcr();
      }
      if (BROWSER_ARTICLES[code]) {
        brLang = code;
        const firstTok = BROWSER_ARTICLES[code].shallow.find((x) => typeof x !== 'string');
        if (firstTok) brActiveClip = firstTok.clip;
        renderBrowser();
      }
    },
  };
}

// ============================================================================
// 5. PRIVATE MESSENGER STUDIO (Groups 250, Voice Notes, Calls, Replies & Shared Plans)
// ============================================================================

const VOICE_NOTE_SAMPLES = {
  es: {
    sender: 'Leo',
    duration: '0:04',
    clips: ['es-hola', 'es-cafe', 'es-pan', 'es-parque'],
    original: '“¡Hola! Traigo café y pan para el parque.”',
    translated: '“Hi! I’m bringing coffee and bread for the park.”',
  },
  ja: {
    sender: 'Kenji',
    duration: '0:04',
    clips: ['ja-ohayou', 'ja-kohi', 'ja-pan', 'ja-arigatou'],
    original: '「おはよう！コーヒーとパン、ありがとう。」',
    translated: '“Good morning! Coffee and bread — thank you.”',
  },
  fr: {
    sender: 'Camille',
    duration: '0:04',
    clips: ['fr-bonjour', 'fr-cafe', 'fr-pain', 'fr-merci'],
    original: '« Bonjour ! Café et pain, merci ! »',
    translated: '“Hello! Coffee and bread, thank you!”',
  },
};

function initMessengerStudio(studioAudio) {
  const root = document.getElementById('messenger-studio');
  if (!root) return;

  const tabs = [...root.querySelectorAll('[data-ms-tab]')];
  const panes = [...root.querySelectorAll('[data-ms-pane]')];

  function selectTab(id) {
    studioAudio.stop();
    for (const t of tabs) {
      const on = t.dataset.msTab === id;
      t.classList.toggle('is-active', on);
      t.setAttribute('aria-pressed', String(on));
    }
    for (const p of panes) {
      p.hidden = p.dataset.msPane !== id;
    }
  }

  for (const t of tabs) {
    t.addEventListener('click', () => selectTab(t.dataset.msTab));
  }

  // Pane 1: Groups — interactive reactions + quote jump + immersion toggle
  const grpModeBtn = root.querySelector('[data-grp-mode]');
  const grpMsgs = [...root.querySelectorAll('[data-grp-shallow]')];
  let grpDeep = true;
  grpModeBtn?.addEventListener('click', () => {
    grpDeep = !grpDeep;
    grpModeBtn.textContent = grpDeep ? '⚓ Deep' : '≈ Shallow';
    grpModeBtn.setAttribute('aria-pressed', String(grpDeep));
    for (const el of grpMsgs) {
      el.textContent = grpDeep ? el.dataset.grpDeep : el.dataset.grpShallow;
    }
  });

  for (const rx of root.querySelectorAll('[data-rx-btn]')) {
    rx.addEventListener('click', () => {
      const active = rx.classList.toggle('is-reacted');
      const base = Number(rx.dataset.rxCount) || 1;
      const emoji = rx.dataset.rxEmoji || '❤️';
      rx.textContent = `${emoji} ${active ? base + 1 : base}`;
      rx.setAttribute('aria-pressed', String(active));
    });
  }

  const quoteBtn = root.querySelector('[data-grp-quote-jump]');
  const quoteTarget = root.querySelector('[data-grp-quote-target]');
  quoteBtn?.addEventListener('click', () => {
    if (!quoteTarget) return;
    quoteTarget.classList.remove('is-pulsed');
    void quoteTarget.offsetWidth;
    quoteTarget.classList.add('is-pulsed');
  });

  // Pane 2: Voice Notes with real studio playback & live on-device captions
  const vnLangBtns = [...root.querySelectorAll('[data-vn-lang]')];
  const vnPlayBtn = root.querySelector('[data-vn-play]');
  const vnBars = [...root.querySelectorAll('[data-vn-bars] i')];
  const vnCaptionToggle = root.querySelector('[data-vn-caption-toggle]');
  const vnCaptionBox = root.querySelector('[data-vn-caption-box]');
  const vnOrigEl = root.querySelector('[data-vn-orig]');
  const vnTransEl = root.querySelector('[data-vn-trans]');
  const vnSenderEl = root.querySelector('[data-vn-sender]');
  let vnLang = 'es';
  let vnPlaying = false;
  let vnCaptionsOn = true;

  function renderVoiceNote() {
    const sample = VOICE_NOTE_SAMPLES[vnLang] || VOICE_NOTE_SAMPLES.es;
    for (const b of vnLangBtns) {
      const on = b.dataset.vnLang === vnLang;
      b.classList.toggle('is-active', on);
      b.setAttribute('aria-pressed', String(on));
    }
    if (vnSenderEl) vnSenderEl.textContent = sample.sender;
    if (vnOrigEl) {
      vnOrigEl.textContent = sample.original;
      vnOrigEl.lang = vnLang;
    }
    if (vnTransEl) vnTransEl.textContent = sample.translated;
    if (vnCaptionBox) vnCaptionBox.hidden = !vnCaptionsOn;
    if (vnCaptionToggle) {
      vnCaptionToggle.classList.toggle('is-on', vnCaptionsOn);
      vnCaptionToggle.setAttribute('aria-pressed', String(vnCaptionsOn));
    }
    if (vnPlayBtn) {
      vnPlayBtn.classList.toggle('is-playing', vnPlaying);
      vnPlayBtn.textContent = vnPlaying ? '❚❚' : '▶';
    }
  }

  for (const b of vnLangBtns) {
    b.addEventListener('click', () => {
      studioAudio.stop();
      vnPlaying = false;
      vnLang = b.dataset.vnLang;
      vnBars.forEach((bar) => bar.classList.remove('is-lit'));
      renderVoiceNote();
    });
  }

  vnCaptionToggle?.addEventListener('click', () => {
    vnCaptionsOn = !vnCaptionsOn;
    renderVoiceNote();
  });

  vnPlayBtn?.addEventListener('click', async () => {
    if (vnPlaying) {
      studioAudio.stop();
      return;
    }
    const sample = VOICE_NOTE_SAMPLES[vnLang] || VOICE_NOTE_SAMPLES.es;
    vnPlaying = true;
    renderVoiceNote();
    await studioAudio.playSequence(sample.clips, {
      rate: 0.96,
      gapMs: 110,
      onProgress: (pct) => {
        const lit = Math.round(pct * vnBars.length);
        vnBars.forEach((bar, i) => bar.classList.toggle('is-lit', i < lit));
      },
      onDone: () => {
        vnPlaying = false;
        vnBars.forEach((bar) => bar.classList.remove('is-lit'));
        renderVoiceNote();
      },
    });
  });
  renderVoiceNote();

  // Pane 3: Encrypted Voice Call interactive controls
  const callMute = root.querySelector('[data-call-mute]');
  const callSpeaker = root.querySelector('[data-call-speaker]');
  const callVerify = root.querySelector('[data-call-verify]');
  const callStatus = root.querySelector('[data-call-status]');
  const callFinger = root.querySelector('[data-call-fingerprint]');

  callMute?.addEventListener('click', () => {
    const on = callMute.classList.toggle('is-on');
    callMute.setAttribute('aria-pressed', String(on));
    if (callStatus) {
      callStatus.textContent = on
        ? 'Microphone muted · Signal DTLS-SRTP encrypted'
        : '04:18 · Signal DTLS-SRTP encrypted';
    }
  });
  callSpeaker?.addEventListener('click', () => {
    const on = callSpeaker.classList.toggle('is-on');
    callSpeaker.setAttribute('aria-pressed', String(on));
  });
  callVerify?.addEventListener('click', () => {
    const on = callVerify.classList.toggle('is-on');
    callVerify.setAttribute('aria-pressed', String(on));
    if (callFinger) callFinger.hidden = !on;
  });

  // Pane 4: Replies, Reactions & Shared Plans (Poll, Split-a-Tab, Trip Planner, Shared Checklist)
  const planBtns = [...root.querySelectorAll('[data-plan-kind]')];
  const planCard = root.querySelector('[data-plan-card]');
  const planTitle = root.querySelector('[data-plan-title]');
  const planMeta = root.querySelector('[data-plan-meta]');
  const planItemsEl = root.querySelector('[data-plan-items]');
  const planQuoteEl = root.querySelector('[data-plan-quote]');
  const planReplyEl = root.querySelector('[data-plan-reply]');
  const planFootEl = root.querySelector('[data-plan-foot]');
  const planQuoteJump = root.querySelector('[data-plan-quote-jump]');

  planQuoteJump?.addEventListener('click', () => {
    if (!planCard) return;
    planCard.classList.remove('is-pulsed');
    void planCard.offsetWidth;
    planCard.classList.add('is-pulsed');
  });

  const PLAN_STATE = {
    active: 'poll',
    pollPicked: 0,
    pollOptions: [
      { label: 'Café Fabrica', base: 3 },
      { label: 'Pastéis de Belém', base: 2 },
      { label: 'Mercado da Ribeira', base: 1 },
    ],
    splitSettled: [true, true, false],
    splitMembers: [
      { name: 'Maya', share: '€28.00' },
      { name: 'Leo', share: '€28.00' },
      { name: 'You', share: '€28.00' },
    ],
    tripUpvoted: [true, false],
    tripStops: [
      { time: '09:30', title: 'Tram 28 Scenic Loop', tag: 'Transit', base: 2 },
      { time: '13:00', title: 'Mercado da Ribeira', tag: 'Food', base: 3 },
    ],
    checkDone: [true, false, false],
    checkItems: [
      { label: 'Espresso beans', claim: 'Claimed · Maya' },
      { label: 'Portable charger', claim: 'Claimed · You' },
      { label: 'Train tickets', claim: 'Unclaimed' },
    ],
  };

  function renderPlan() {
    const kind = PLAN_STATE.active;
    for (const b of planBtns) {
      const on = b.dataset.planKind === kind;
      b.classList.toggle('is-active', on);
      b.setAttribute('aria-pressed', String(on));
    }
    if (!planItemsEl) return;
    planItemsEl.innerHTML = '';

    if (kind === 'poll') {
      const counts = PLAN_STATE.pollOptions.map(
        (opt, i) => opt.base + (PLAN_STATE.pollPicked === i ? 1 : 0),
      );
      const total = counts.reduce((sum, n) => sum + n, 0);
      const leaderIdx = counts.indexOf(Math.max(...counts));
      if (planTitle) planTitle.textContent = 'Saturday brunch spot?';
      if (planMeta) planMeta.textContent = `Live poll · ${total} votes`;
      if (planQuoteEl) {
        planQuoteEl.textContent = `Poll: Saturday brunch spot? — ${PLAN_STATE.pollOptions[leaderIdx].label} leads`;
      }
      if (planReplyEl) {
        planReplyEl.innerHTML = 'Count me in — grabbing <mark lang="es">café</mark> at 10!';
      }
      if (planFootEl) {
        planFootEl.textContent = 'Tap any option to move your vote · Tap quote or reactions below';
      }
      PLAN_STATE.pollOptions.forEach((opt, i) => {
        const count = counts[i];
        const pct = total > 0 ? Math.round((count / total) * 100) : 0;
        const picked = PLAN_STATE.pollPicked === i;
        const btn = document.createElement('button');
        btn.type = 'button';
        btn.className = `ms-plan-opt${picked ? ' is-picked' : ''}`;
        btn.setAttribute('aria-pressed', String(picked));
        btn.innerHTML = `<span class="ms-plan-fill" style="width:${pct}%"></span><span class="ms-plan-row"><span>${picked ? '✓ ' : ''}${opt.label}</span><strong>${count}</strong></span>`;
        btn.addEventListener('click', () => {
          PLAN_STATE.pollPicked = i;
          renderPlan();
        });
        planItemsEl.appendChild(btn);
      });
    } else if (kind === 'split') {
      const settledCount = PLAN_STATE.splitSettled.filter(Boolean).length;
      if (planTitle) planTitle.textContent = 'Dinner at Taberna · €84.00';
      if (planMeta) {
        planMeta.textContent =
          settledCount === PLAN_STATE.splitMembers.length
            ? '3 of 3 settled · All clear'
            : `${settledCount} of 3 settled · Equal split`;
      }
      if (planQuoteEl) {
        planQuoteEl.textContent = `Split-a-Tab: Dinner at Taberna (€84.00) — ${settledCount}/3 settled`;
      }
      if (planReplyEl) {
        planReplyEl.innerHTML = 'Sending my share for the <mark lang="es">cena</mark> now!';
      }
      if (planFootEl) {
        planFootEl.textContent = 'Tap any member row to mark paid or unpaid live';
      }
      PLAN_STATE.splitMembers.forEach((member, i) => {
        const paid = PLAN_STATE.splitSettled[i];
        const btn = document.createElement('button');
        btn.type = 'button';
        btn.className = `ms-plan-opt${paid ? ' is-picked' : ''}`;
        btn.setAttribute('aria-pressed', String(paid));
        btn.innerHTML = `<span class="ms-plan-row"><span>${member.name} · ${member.share}</span><strong class="ms-plan-badge${paid ? ' is-done' : ''}">${paid ? 'Paid ✓' : 'Mark paid'}</strong></span>`;
        btn.addEventListener('click', () => {
          PLAN_STATE.splitSettled[i] = !PLAN_STATE.splitSettled[i];
          renderPlan();
        });
        planItemsEl.appendChild(btn);
      });
    } else if (kind === 'trip') {
      if (planTitle) planTitle.textContent = 'Lisbon · May 15–17';
      if (planMeta) planMeta.textContent = 'Day 1 itinerary · 2 stops';
      if (planQuoteEl) {
        planQuoteEl.textContent = 'Trip Planner: Lisbon Day 1 — 09:30 Tram 28 & Mercado';
      }
      if (planReplyEl) {
        planReplyEl.innerHTML = 'Upvoted the morning stop near the <mark lang="es">parque</mark>!';
      }
      if (planFootEl) {
        planFootEl.textContent = 'Tap any itinerary stop to upvote it for the group';
      }
      PLAN_STATE.tripStops.forEach((stop, i) => {
        const up = PLAN_STATE.tripUpvoted[i];
        const votes = stop.base + (up ? 1 : 0);
        const btn = document.createElement('button');
        btn.type = 'button';
        btn.className = `ms-plan-opt${up ? ' is-picked' : ''}`;
        btn.setAttribute('aria-pressed', String(up));
        btn.innerHTML = `<span class="ms-plan-row"><span><strong>${stop.time}</strong> ${stop.title} <em class="ms-plan-tag">${stop.tag}</em></span><strong class="ms-plan-badge${up ? ' is-done' : ''}">▲ ${votes}</strong></span>`;
        btn.addEventListener('click', () => {
          PLAN_STATE.tripUpvoted[i] = !PLAN_STATE.tripUpvoted[i];
          renderPlan();
        });
        planItemsEl.appendChild(btn);
      });
    } else {
      const doneCount = PLAN_STATE.checkDone.filter(Boolean).length;
      if (planTitle) planTitle.textContent = 'Weekend Packing & Café List';
      if (planMeta) {
        planMeta.textContent = `${doneCount} of ${PLAN_STATE.checkItems.length} done · Shared`;
      }
      if (planQuoteEl) {
        planQuoteEl.textContent = `Shared Checklist: ${doneCount} of ${PLAN_STATE.checkItems.length} items ready`;
      }
      if (planReplyEl) {
        planReplyEl.innerHTML = 'Bringing fresh <mark lang="es">pan</mark> and the charger!';
      }
      if (planFootEl) {
        planFootEl.textContent = 'Tap any checklist item to check or uncheck it live';
      }
      PLAN_STATE.checkItems.forEach((item, i) => {
        const done = PLAN_STATE.checkDone[i];
        const btn = document.createElement('button');
        btn.type = 'button';
        btn.className = `ms-plan-opt${done ? ' is-picked' : ''}`;
        btn.setAttribute('aria-pressed', String(done));
        btn.innerHTML = `<span class="ms-plan-row"><span class="${done ? 'ms-check-done' : ''}">${done ? '☑' : '☐'} ${item.label}</span><em class="ms-plan-tag">${item.claim}</em></span>`;
        btn.addEventListener('click', () => {
          PLAN_STATE.checkDone[i] = !PLAN_STATE.checkDone[i];
          renderPlan();
        });
        planItemsEl.appendChild(btn);
      });
    }
  }

  for (const btn of planBtns) {
    btn.addEventListener('click', () => {
      PLAN_STATE.active = btn.dataset.planKind || 'poll';
      renderPlan();
    });
  }
  renderPlan();
}

// ============================================================================
// 6. ZERO-KNOWLEDGE PRIVACY ARCHITECTURE INSPECTOR & QR HANDOFF
// ============================================================================

const PRIVACY_NODES = {
  device: {
    title: 'Your Phone — Full Plaintext & On-Device AI',
    badge: '100% Local',
    detail:
      'Messages are encrypted via Signal Protocol (X3DH + Double Ratchet) before leaving your phone. Translation (Bergamot / ML Kit), photo labels & OCR, reading guides, and .vpack native voice packs all execute locally — zero cloud translation calls.',
  },
  relay: {
    title: 'Vipi Relay — Strictly Blind Ciphertext',
    badge: '0 Bytes Plaintext',
    detail:
      'Vipi’s relay routes opaque Signal ciphertext envelopes and sends zero-body push alerts (no sender name, no message preview on lock screens). Vipi cannot read your chats, photos, translations, or voice calls.',
  },
  friend: {
    title: 'Friend’s Phone — Verified E2EE Decryption',
    badge: 'Verifiable Keys',
    detail:
      'Only your friend’s device holds the Signal ratchet keys to decrypt the message, blend words in their own practice language, and verify your 60-digit security number. Both iOS and Android apps are AGPL-3.0 open source.',
  },
};

function initPrivacyInspector() {
  const root = document.getElementById('privacy-flow');
  if (!root) return;
  const nodes = [...root.querySelectorAll('[data-priv-node]')];
  const titleEl = root.querySelector('[data-priv-detail-title]');
  const badgeEl = root.querySelector('[data-priv-detail-badge]');
  const bodyEl = root.querySelector('[data-priv-detail-body]');

  function select(id) {
    const info = PRIVACY_NODES[id] || PRIVACY_NODES.device;
    for (const n of nodes) {
      const on = n.dataset.privNode === id;
      n.classList.toggle('is-active', on);
      n.setAttribute('aria-pressed', String(on));
    }
    if (titleEl) titleEl.textContent = info.title;
    if (badgeEl) badgeEl.textContent = info.badge;
    if (bodyEl) bodyEl.textContent = info.detail;
  }

  for (const n of nodes) {
    n.addEventListener('click', () => select(n.dataset.privNode));
  }
  select('device');
}

function initDownloadQr() {
  const root = document.getElementById('download-qr');
  if (!root) return;
  const tabs = [...root.querySelectorAll('[data-qr-platform]')];
  const img = root.querySelector('[data-qr-img]');
  const caption = root.querySelector('[data-qr-caption]');
  if (!tabs.length || !img) return;

  for (const t of tabs) {
    t.addEventListener('click', () => {
      const p = t.dataset.qrPlatform;
      for (const b of tabs) {
        const on = b.dataset.qrPlatform === p;
        b.classList.toggle('is-active', on);
        b.setAttribute('aria-pressed', String(on));
      }
      const src = p === 'android' ? img.dataset.srcAndroid : img.dataset.srcIos;
      if (src) img.src = src;
      img.alt = p === 'android' ? 'QR code for Google Play' : 'QR code for iOS App Store';
      if (caption) {
        caption.textContent =
          p === 'android' ? 'Google Play · Android' : 'App Store · iPhone & iPad';
      }
    });
  }
}

export function initializeV111Demos(studioData) {
  const studioClips = studioData?.clips || {};
  const studioAudio = createStudioAudioPlayer(studioClips);

  const playgroundCtrl = initImmersionPlayground(studioAudio, studioClips);
  const voicesCtrl = initVoicesStudio(studioAudio, studioData);
  const photoOcrCtrl = initPhotoOcrAndBrowser(studioAudio, studioClips);
  initMessengerStudio(studioAudio);
  initPrivacyInspector();
  initDownloadQr();
  initCreditsDialog(studioData);

  return {
    studioAudio,
    setTargetLanguage(code) {
      playgroundCtrl.setLanguage(code);
      voicesCtrl.setLanguage(code);
      photoOcrCtrl.setLanguage(code);
    },
  };
}
