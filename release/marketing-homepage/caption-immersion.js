/* Site-wide Vipi Shallow Immersion — calm, zero-motion sequential dissolve (Roman Ch 0–6 -> Native Ch 7–13 -> English reveal on scroll) */

const VOCAB = {
  friend: { en: 'friend', ja: ['tomodachi', '友達'], es: ['amigo', 'amigo'], fr: ['ami', 'ami'], ar: ['ṣadīq', 'صديق'] },
  message: { en: 'message', ja: ['messēji', 'メッセージ'], es: ['mensaje', 'mensaje'], fr: ['message', 'message'], ar: ['risāla', 'رسالة'] },
  messages: { en: 'messages', ja: ['messēji', 'メッセージ'], es: ['mensajes', 'mensajes'], fr: ['messages', 'messages'], ar: ['rasāʾil', 'رسائل'] },
  chat: { en: 'chat', ja: ['chatto', 'チャット'], es: ['chat', 'chat'], fr: ['discussion', 'discussion'], ar: ['muḥādatha', 'محادثة'] },
  languages: { en: 'languages', ja: ['gengo', '言語'], es: ['idiomas', 'idiomas'], fr: ['langues', 'langues'], ar: ['lughāt', 'لغات'] },
  language: { en: 'language', ja: ['kotoba', '言葉'], es: ['idioma', 'idioma'], fr: ['langue', 'langue'], ar: ['lugha', 'لغة'] },
  world: { en: 'world', ja: ['sekai', '世界'], es: ['mundo', 'mundo'], fr: ['monde', 'monde'], ar: ['ʿālam', 'عالم'] },
  phone: { en: 'phone', ja: ['denwa', '電話'], es: ['teléfono', 'teléfono'], fr: ['téléphone', 'téléphone'], ar: ['hātif', 'هاتف'] },
  photos: { en: 'photos', ja: ['shashin', '写真'], es: ['fotos', 'fotos'], fr: ['photos', 'photos'], ar: ['ṣuwar', 'صور'] },
  photo: { en: 'photo', ja: ['shashin', '写真'], es: ['foto', 'foto'], fr: ['photo', 'photo'], ar: ['ṣūra', 'صورة'] },
  group: { en: 'group', ja: ['gurūpu', 'グループ'], es: ['grupo', 'grupo'], fr: ['groupe', 'groupe'], ar: ['majmūʿa', 'مجموعة'] },
  conversations: { en: 'conversations', ja: ['kaiwa', '会話'], es: ['charlas', 'charlas'], fr: ['discussions', 'discussions'], ar: ['ḥiwārāt', 'حوارات'] },
  objects: { en: 'objects', ja: ['mono', 'もの'], es: ['objetos', 'objetos'], fr: ['objets', 'objets'], ar: ['ashyāʾ', 'أشياء'] },
};

// One deliberate, calm Shallow Immersion word per chapter (no competing simultaneous flashes, no comma-gap awkwardness)
export const IMM_CAPTIONS = [
  ['', ''],
  ['Write a message to a [[friend]].', 'Open a chat in Vipi, type what you want to say, and press send.'],
  ['Vipi translates words right in your [[chat]].', 'Pick any of 55 learnable languages. Unfamiliar scripts start in readable transliteration, and double-tap shows native script.'],
  ['Every [[message]] is end-to-end encrypted.', 'Your message is encrypted on your phone and stays encrypted until it reaches your friend.'],
  ['55 learnable languages, all in one messaging app.', 'Message friends anywhere in the [[world]] and learn the language you want.'],
  ['Delivered straight to your friend\u2019s [[phone]].', 'Your message arrives in their chat in real time, wherever they are.'],
  ['Each person picks a [[language]] to learn.', 'Your friend set this chat to {lang}. You can pick any language for yours.'],
  ['Decrypted only on their [[phone]].', 'No server can read your messages. Vipi decrypts and translates them on the device.'],
  ['Learn by reading and hearing a new [[language]].', 'Shallow mode starts in transliteration. Double-tap for native script, or tap any word for human recordings and machine synthesis.'],
  ['Choose Shallow or Deep immersion.', 'Switch to Deep mode for full [[messages]] in transliteration or native script, and press and hold to see the original.'],
  ['Group chats, voice notes, reactions, and [[photos]].', 'Reply with a reaction, record a voice note, or share a photo in any group chat.'],
  ['Acquire a language through real [[conversations]].', 'Reading and hearing new words in messages from friends helps you remember them.'],
  ['Everyone in a [[group]] can learn a different language.', 'Each member picks a language to learn, and Vipi translates the chat for each of them.'],
  ['Encrypted separately for each [[friend]].', 'Each person in the group gets their own encrypted copy, translated on their device.'],
  ['Learn vocabulary from shared [[photos]] too.', 'When someone sends a photo in a chat, Vipi helps you learn the words inside it.'],
  ['Tap [[objects]] and text in any photo.', 'Vipi detects objects and text on your phone, translates them, and plays pronunciation.'],
  ['Use it in the real world.', ''],
];

export const HERO_SUB_TEMPLATE = 'A free, end-to-end encrypted messaging app with built-in immersion across 55 learnable [[languages]].';

const esc = (s) => String(s).replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;');
const WORDMARK_HTML = '<span class="vipi-wm"><svg class="vipi-wm-svg" viewBox="0 0 119 84" aria-hidden="true" focusable="false"><use href="#i-vipi-wordmark"/></svg><span class="sr-only">Vipi</span></span>';
const brandify = (s) => esc(s).replace(/\bVipi\b/g, WORDMARK_HTML);
const clamp01 = (v) => (v < 0 ? 0 : v > 1 ? 1 : v);
const seg = (v, a, b) => clamp01((v - a) / Math.max(0.0001, b - a));
const smooth = (t) => t * t * (3 - 2 * t);

// Chapters 0–7 (beats 0..7) use Roman transliteration; starting at Beat 8 (Ch 7 where Vipi introduces native script), non-Latin scripts graduate naturally to Native script!
export function useNativeForBeat(beat, hasAltScript) {
  return Boolean(hasAltScript && beat >= 8);
}

export function buildImmHtml(template, langCode, langName, useNative = false, langDir = 'ltr') {
  const raw = String(template || '').replaceAll('{lang}', langName);
  if (!raw.includes('[[')) return brandify(raw);
  return raw.split(/(\[\[[a-z]+\]\])/g).map((part) => {
    const m = part.match(/^\[\[([a-z]+)\]\]$/);
    if (!m) return brandify(part);
    const entry = VOCAB[m[1]];
    if (!entry) return esc(m[1]);
    const pair = entry[langCode] || entry.ja;
    const word = useNative ? pair[1] : pair[0];
    const dir = useNative ? langDir : 'ltr';
    return `<span class="cap-imm" data-imm-key="${m[1]}"><mark class="cap-imm-t" lang="${langCode}" dir="${dir}">${esc(word)}</mark><span class="cap-imm-e" aria-hidden="true">${esc(entry.en)}</span></span>`;
  }).join('');
}

// Pure calm, sequential in-place dissolve (zero vertical bobbing, zero horizontal line-shoving, zero overlapping ghost letters!)
export function applyImmStage(container, u, forceTarget = false) {
  if (!container) return;
  const tokens = container.querySelectorAll('.cap-imm');
  if (!tokens.length) return;
  const t = forceTarget ? 0 : seg(u, 0.36, 0.62);
  // Sequential dissolve: target cleanly fades out (0.00 -> 0.44), brief calm breath, underlying English cleanly fades in (0.54 -> 1.00)
  const opT = 1 - smooth(seg(t, 0.00, 0.44));
  const opE = smooth(seg(t, 0.54, 1.00));
  for (let i = 0; i < tokens.length; i += 1) {
    const tEl = tokens[i].querySelector('.cap-imm-t');
    const eEl = tokens[i].querySelector('.cap-imm-e');
    if (tEl) tEl.style.opacity = opT.toFixed(3);
    if (eEl) eEl.style.opacity = opE.toFixed(3);
  }
}
