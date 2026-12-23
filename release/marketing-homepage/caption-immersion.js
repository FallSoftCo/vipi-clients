/* Site-wide Vipi Shallow Immersion for Hero & Chapter Titles — exact natural-width Roman -> Native -> English scroll morph */

const VOCAB = {
  friend: { en: 'friend', ja: ['tomodachi', '友達'], es: ['amigo', 'amigo'], fr: ['ami', 'ami'], ar: ['ṣadīq', 'صديق'] },
  friends: { en: 'friends', ja: ['tomodachi', '友達'], es: ['amigos', 'amigos'], fr: ['amis', 'amis'], ar: ['aṣdiqāʾ', 'أصدقاء'] },
  message: { en: 'message', ja: ['messēji', 'メッセージ'], es: ['mensaje', 'mensaje'], fr: ['message', 'message'], ar: ['risāla', 'رسالة'] },
  messages: { en: 'messages', ja: ['messēji', 'メッセージ'], es: ['mensajes', 'mensajes'], fr: ['messages', 'messages'], ar: ['rasāʾil', 'رسائل'] },
  chat: { en: 'chat', ja: ['chatto', 'チャット'], es: ['chat', 'chat'], fr: ['discussion', 'discussion'], ar: ['muḥādatha', 'محادثة'] },
  languages: { en: 'languages', ja: ['gengo', '言語'], es: ['idiomas', 'idiomas'], fr: ['langues', 'langues'], ar: ['lughāt', 'لغات'] },
  language: { en: 'language', ja: ['kotoba', '言葉'], es: ['idioma', 'idioma'], fr: ['langue', 'langue'], ar: ['lugha', 'لغة'] },
  world: { en: 'world', ja: ['sekai', '世界'], es: ['mundo', 'mundo'], fr: ['monde', 'monde'], ar: ['ʿālam', 'عالم'] },
  phone: { en: 'phone', ja: ['denwa', '電話'], es: ['teléfono', 'teléfono'], fr: ['téléphone', 'téléphone'], ar: ['hātif', 'هاتف'] },
  word: { en: 'word', ja: ['tango', '単語'], es: ['palabra', 'palabra'], fr: ['mot', 'mot'], ar: ['kalima', 'كلمة'] },
  words: { en: 'words', ja: ['kotoba', '言葉'], es: ['palabras', 'palabras'], fr: ['mots', 'mots'], ar: ['kalimāt', 'كلمات'] },
  photos: { en: 'photos', ja: ['shashin', '写真'], es: ['fotos', 'fotos'], fr: ['photos', 'photos'], ar: ['ṣuwar', 'صور'] },
  photo: { en: 'photo', ja: ['shashin', '写真'], es: ['foto', 'foto'], fr: ['photo', 'photo'], ar: ['ṣūra', 'صورة'] },
  group: { en: 'group', ja: ['gurūpu', 'グループ'], es: ['grupo', 'grupo'], fr: ['groupe', 'groupe'], ar: ['majmūʿa', 'مجموعة'] },
  conversations: { en: 'conversations', ja: ['kaiwa', '会話'], es: ['charlas', 'charlas'], fr: ['discussions', 'discussions'], ar: ['ḥiwārāt', 'حوارات'] },
  objects: { en: 'objects', ja: ['mono', 'もの'], es: ['objetos', 'objetos'], fr: ['objets', 'objets'], ar: ['ashyāʾ', 'أشياء'] },
};

export const IMM_CAPTIONS = [
  ['', ''],
  ['Write a message to a [[friend]].', 'Open a chat in Vipi, type what you want to say, and press send.'],
  ['Vipi translates words right in your [[chat]].', 'Pick any of 55 learnable [[languages]]. Unfamiliar scripts start in readable transliteration, and double-tap shows native script.'],
  ['Every [[message]] is end-to-end encrypted.', 'Your message is encrypted on your [[phone]] and stays encrypted until it reaches your friend.'],
  ['55 learnable [[languages]], all in one messaging app.', 'Message friends anywhere in the [[world]] and learn the language you want.'],
  ['Delivered straight to your friend\u2019s [[phone]].', 'Your [[message]] arrives in their chat in real time, wherever they are.'],
  ['Each person picks a [[language]] to learn.', 'Your [[friend]] set this chat to {lang}. You can pick any language for yours.'],
  ['Decrypted only on their [[phone]].', 'No server can read your [[messages]]. Vipi decrypts and translates them on the device.'],
  ['Learn by reading and hearing a new [[language]].', 'Shallow mode starts in transliteration. Double-tap for native script, or tap any [[word]] for human recordings and machine synthesis.'],
  ['Choose Shallow or Deep immersion.', 'Switch to Deep mode for full [[messages]] in transliteration or native script, and press and hold to see the original.'],
  ['Group chats, voice notes, reactions, and [[photos]].', 'Reply with a reaction, record a voice note, or share a [[photo]] in any group chat.'],
  ['Acquire a language through real [[conversations]].', 'Reading and hearing new [[words]] in messages from friends helps you remember them.'],
  ['Everyone in a [[group]] can learn a different language.', 'Each member picks a [[language]] to learn, and Vipi translates the chat for each of them.'],
  ['Encrypted separately for each [[friend]].', 'Each person in the [[group]] gets their own encrypted copy, translated on their device.'],
  ['Learn vocabulary from shared [[photos]] too.', 'When someone sends a [[photo]] in a chat, Vipi helps you learn the words inside it.'],
  ['Tap [[objects]] and text in any [[photo]].', 'Vipi detects objects and text on your [[phone]], translates them, and plays pronunciation.'],
  ['Use it in the real world.', ''],
];

export const HERO_SUB_TEMPLATE = 'A free, end-to-end encrypted messaging app with built-in immersion across 55 learnable [[languages]].';

const esc = (s) => String(s).replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;');
const clamp01 = (v) => (v < 0 ? 0 : v > 1 ? 1 : v);
const seg = (v, a, b) => clamp01((v - a) / Math.max(0.0001, b - a));
const lerp = (a, b, t) => a + (b - a) * t;

export function buildImmHtml(template, langCode, langName, hasAltScript = false, langDir = 'ltr') {
  const raw = String(template || '').replaceAll('{lang}', langName);
  if (!raw.includes('[[')) return esc(raw);
  const parts = raw.split(/(\[\[[a-z]+\]\])/g);
  return parts.map((part) => {
    const m = part.match(/^\[\[([a-z]+)\]\]$/);
    if (!m) return esc(part);
    const entry = VOCAB[m[1]];
    if (!entry) return esc(m[1]);
    const pair = entry[langCode] || entry.ja;
    const roman = pair[0];
    const nat = pair[1];
    const natSpan = hasAltScript ? `<mark class="cap-imm-n" lang="${langCode}" dir="${langDir}" aria-hidden="true">${esc(nat)}</mark>` : '';
    return `<span class="cap-imm" data-imm-key="${m[1]}"><mark class="cap-imm-t" lang="${langCode}" dir="ltr">${esc(roman)}</mark>${natSpan}<span class="cap-imm-e" aria-hidden="true">${esc(entry.en)}</span></span>`;
  }).join('');
}

export function measureImmTokens(container) {
  if (!container) return;
  const tokens = container.querySelectorAll('.cap-imm');
  for (let i = 0; i < tokens.length; i += 1) {
    const tok = tokens[i];
    const tEl = tok.querySelector('.cap-imm-t');
    const nEl = tok.querySelector('.cap-imm-n');
    const eEl = tok.querySelector('.cap-imm-e');
    const wt = tEl ? tEl.getBoundingClientRect().width : 0;
    const wn = nEl ? nEl.getBoundingClientRect().width : wt;
    const we = eEl ? eEl.getBoundingClientRect().width : wt;
    tok.dataset.wt = wt.toFixed(1);
    tok.dataset.wn = wn.toFixed(1);
    tok.dataset.we = we.toFixed(1);
    if (wt > 0) tok.style.width = `${wt.toFixed(1)}px`;
  }
}

// Smoothly scrub every .cap-imm token across Roman transliteration -> Native script (ja/ar) -> Underlying English!
// Always sets exact interpolated width so punctuation (, .) hugs the active word with zero dead space.
export function applyImmStage(container, u, hasAltScript, forceTarget = false) {
  if (!container) return;
  const tokens = container.querySelectorAll('.cap-imm');
  if (!tokens.length) return;
  let opT = 1, opN = 0, opE = 0, dyT = 0, dyN = 4, dyE = 4;
  if (!forceTarget) {
    if (hasAltScript) {
      // Non-Latin (ja, ar): 0.00..0.30 Roman -> 0.30..0.40 morph to Native -> 0.40..0.66 Native -> 0.66..0.76 morph to English reveal -> 0.76..1.00 English
      const toNat = seg(u, 0.28, 0.38);
      const toEn = seg(u, 0.62, 0.72);
      opT = 1 - toNat;
      opN = toNat * (1 - toEn);
      opE = toEn;
      dyT = -4 * toNat;
      dyN = 4 * (1 - toNat) - 4 * toEn;
      dyE = 4 * (1 - toEn);
    } else {
      // Latin (es, fr): 0.00..0.46 Target -> 0.46..0.58 morph to English reveal -> 0.58..1.00 English
      const toEn = seg(u, 0.46, 0.58);
      opT = 1 - toEn;
      opE = toEn;
      dyT = -4 * toEn;
      dyE = 4 * (1 - toEn);
    }
  }
  for (let i = 0; i < tokens.length; i += 1) {
    const tok = tokens[i];
    const wt = Number(tok.dataset.wt) || 0;
    const wn = Number(tok.dataset.wn) || wt;
    const we = Number(tok.dataset.we) || wt;
    if (wt > 0) {
      const w = opT * wt + opN * wn + opE * we;
      tok.style.width = `${w.toFixed(1)}px`;
    }
    const tEl = tok.querySelector('.cap-imm-t');
    const nEl = tok.querySelector('.cap-imm-n');
    const eEl = tok.querySelector('.cap-imm-e');
    if (tEl) {
      tEl.style.opacity = opT.toFixed(3);
      tEl.style.transform = Math.abs(dyT) > 0.05 ? `translate3d(-50%, ${dyT.toFixed(1)}px, 0)` : 'translate3d(-50%, 0, 0)';
    }
    if (nEl) {
      nEl.style.opacity = opN.toFixed(3);
      nEl.style.transform = Math.abs(dyN) > 0.05 ? `translate3d(-50%, ${dyN.toFixed(1)}px, 0)` : 'translate3d(-50%, 0, 0)';
    }
    if (eEl) {
      eEl.style.opacity = opE.toFixed(3);
      eEl.style.transform = Math.abs(dyE) > 0.05 ? `translate3d(-50%, ${dyE.toFixed(1)}px, 0)` : 'translate3d(-50%, 0, 0)';
    }
  }
}
