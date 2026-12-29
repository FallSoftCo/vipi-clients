#!/usr/bin/env python3
"""Linguistic register profiles, script validators, and formal-leakage detectors for all 65 Vipi languages.

Used by the 5,000-phrase casual conversational VSL1 pack generator and automated QA linter.
"""

from __future__ import annotations

from dataclasses import dataclass
import re


@dataclass(frozen=True, slots=True)
class LangProfile:
    lang: str
    name: str
    script: str
    accent_fold_safe: bool
    question_mark: str
    tier: int
    register_guide: str
    banned_formal_patterns: tuple[str, ...] = ()
    allow_latin_ratio: float = 0.0  # >0 only for Latin-script languages


# Unicode script character matchers for non-Latin languages.
SCRIPT_CHAR_REGEX: dict[str, re.Pattern[str]] = {
    "latin": re.compile(r"[A-Za-zÀ-ÖØ-öø-ÿĀ-žƠ-ưẠ-ỹ]"),
    "tamil": re.compile(r"[\u0B80-\u0BFF]"),
    "devanagari": re.compile(r"[\u0900-\u097F]"),
    "bengali": re.compile(r"[\u0980-\u09FF]"),
    "gujarati": re.compile(r"[\u0A80-\u0AFF]"),
    "telugu": re.compile(r"[\u0C00-\u0C7F]"),
    "kannada": re.compile(r"[\u0C80-\u0CFF]"),
    "malayalam": re.compile(r"[\u0D00-\u0D7F]"),
    "arabic": re.compile(r"[\u0600-\u06FF\u0750-\u077F\uFB50-\uFDFF\uFE70-\uFEFF]"),
    "hebrew": re.compile(r"[\u0590-\u05FF]"),
    "cyrillic": re.compile(r"[\u0400-\u04FF]"),
    "greek": re.compile(r"[\u0370-\u03FF\u1F00-\u1FFF]"),
    "georgian": re.compile(r"[\u10A0-\u10FF\u2D00-\u2D2F]"),
    "thai": re.compile(r"[\u0E00-\u0E7F]"),
    "cjk_ja": re.compile(r"[\u3040-\u309F\u30A0-\u30FF\u4E00-\u9FFF]"),
    "cjk_zh": re.compile(r"[\u4E00-\u9FFF]"),
    "hangul": re.compile(r"[\uAC00-\uD7AF\u3130-\u318F]"),
}

# Tamil formal/literary செந்தமிழ் markers that MUST NEVER appear in casual friend-to-friend texting.
TA_BANNED_FORMAL: tuple[str, ...] = (
    r"கிறீர்கள்",
    r"கொண்டிருக்கிறேன்",
    r"கொண்டிருக்கிறாய்",
    r"கொண்டிருக்கிறார்கள்",
    r"கொண்டிருக்கிறார்",
    r"செய்கிறேன்",
    r"செய்கிறாய்",
    r"செய்கிறீர்கள்",
    r"செல்கிறேன்",
    r"செல்கிறாய்",
    r"செல்கிறீர்கள்",
    r"தெரியவில்லை",
    r"முடியவில்லை",
    r"புரியவில்லை",
    r"வரவில்லை",
    r"போகவில்லை",
    r"செய்யவில்லை",
    r"நன்றாக(?:\s|$)",
    r"மிகவும்(?:\s|$)",
    r"\bநீங்கள்\b",
    r"உங்களுக்கு",
    r"உங்களை",
    r"உங்கள்(?:\s|$)",
    r"அவர்கள்(?:\s|$)",
    r"இப்போது(?:\s|$)",
    r"எப்போது(?:\s|$)",
    r"விரைவில்(?:\s|$)",
    r"சற்று(?:\s|$)",
    r"வேண்டாம்(?:\s|$)",
    r"வேண்டும்(?:\s|$)",
    r"இருக்கிறது(?:\s|$)",
    r"இருக்கிறேன்(?:\s|$)",
    r"இருக்கிறாய்(?:\s|$)",
    r"ஆகிவிட்டது",
    r"தயவுசெய்து",
    r"மன்னிக்கவும்",
    r"நல்ல கனவுகள் காணுங்க",
    r"இனிய இரவு",
)

PROFILES: dict[str, LangProfile] = {
    # === FLAGSHIP ===
    "ta": LangProfile(
        lang="ta",
        name="Tamil",
        script="tamil",
        accent_fold_safe=False,
        question_mark="?",
        tier=0,
        register_guide=(
            "FLAGSHIP SPOKEN TAMIL (பேச்சுத்தமிழ்) — Authentic everyday friend-to-friend WhatsApp Tamil as actually spoken in Tamil Nadu!\n"
            "STRICT REGISTER LAW — NEVER write stiff literary/written செந்தமிழ்:\n"
            "- ALWAYS use spoken present/progressive contractions: பண்றேன், பண்ற, போறேன், வரேன், வந்துட்டு இருக்கேன், சாப்பிட்டுட்டு இருக்கேன், பாத்துட்டு இருக்கேன், பேசிக்கிட்டு இருக்கேன் (NEVER செய்கிறேன், செல்கிறேன், வருகிறேன், வந்து கொண்டிருக்கிறேன்).\n"
            "- ALWAYS use spoken friendly informal address (நீ / dropped pronoun / -ஆ / -யே): எப்படி இருக்க?, என்ன பண்ற?, சாப்பிட்டியா?, எங்க இருக்க?, வந்துட்டியா?, ஃப்ரீயா இருக்கியா? (NEVER நீங்கள் எப்படி இருக்கிறீர்கள்?, உங்களுக்கு, நீங்கள்).\n"
            "- ALWAYS use spoken negatives: இல்ல (except fixed பரவாயில்ல/பரவாயில்லை), தெரியல, முடியல, புரியல, வேணாம், வரல, போகல, பண்ணல, காணோம் (NEVER இல்லை, தெரியவில்லை, முடியவில்லை, புரியவில்லை, வேண்டாம்).\n"
            "- ALWAYS use spoken adverbs & time words: ரொம்ப (not மிகவும்), நல்லா (not நன்றாக), இப்போ (not இப்போது), எப்போ (not எப்போது), அப்புறம் (not பிறகு), கொஞ்சம் (not சற்று), சீக்கிரம் (not விரைவில்), இன்னிக்கு (not இன்று), நாளைக்கு (not நாளை), நேத்து (not நேற்று), இங்க/அங்க/எங்க, வேணும் (not வேண்டும்), இருக்கு (not இருக்கிறது), இருக்கேன் (not இருக்கிறேன்), ஆயிடுச்சு (not ஆகிவிட்டது).\n"
            "- ALWAYS use natural spoken Tamil-script loanwords that real Tamil friends text: டயர்டா இருக்கு, பிஸியா இருக்கேன், வெயிட் பண்ணு, கால் பண்றேன், மெசேஜ் பண்ணு, ரெடி, லேட் ஆயிடுச்சு, போர் அடிக்குது, சாரி, தேங்க்ஸ்/ரொம்ப தேங்க்ஸ், ப்ளான், டிராஃபிக்ல மாட்டிக்கிட்டேன், சார்ஜ் இல்ல, சான்ஸே இல்ல, ஓகே, சூப்பர், செம.\n"
            "- ALWAYS write 100% in Tamil script (never raw ASCII English words!).\n"
            "- Output ONE single crisp natural Tamil phrase per English input — NEVER join two synonyms with commas or slashes."
        ),
        banned_formal_patterns=TA_BANNED_FORMAL,
    ),
    # === TIER 1: Major Global & High-Diglossia Languages ===
    "es": LangProfile(
        lang="es", name="Spanish", script="latin", accent_fold_safe=True, question_mark="?", tier=1, allow_latin_ratio=1.0,
        register_guide=(
            "Natural pan-Hispanic casual friend-to-friend texting Spanish (tú register, universally understood across LATAM and Spain).\n"
            "DO: ¿qué tal?, ¿cómo estás?, ¿qué haces?, ya voy en camino, espera un segundo, no te preocupes, ¿comiste?, estoy cansado, qué buena onda, me parece bien, ¿estás libre hoy?\n"
            "DON'T: stiff formal usted (¿cómo está usted?, discúlpeme, le informo), overly archaic/textbook phrasing, or hyper-obscure local slang that breaks mutual intelligibility. Use ¿...? on questions."
        ),
        banned_formal_patterns=(r"\busted\b", r"\bustedes\b", r"\bdiscúlpeme\b", r"\ble agradezco\b"),
    ),
    "fr": LangProfile(
        lang="fr", name="French", script="latin", accent_fold_safe=True, question_mark="?", tier=1, allow_latin_ratio=1.0,
        register_guide=(
            "Natural casual everyday texting French between close friends (tu register, drop formal 'ne' where natural in real texting!).\n"
            "DO: ça va ?, tu fais quoi ?, j'arrive, attends une sec, t'inquiète, pas de souci, t'as mangé ?, je suis crevé, trop bien, ça marche, t'es dispo ce soir ?, je sais pas, c'est pas grave.\n"
            "DON'T: stiff formal vous (comment allez-vous, veuillez, je vous prie, ne vous inquiétez pas), literary inversion (avez-vous mangé)."
        ),
        banned_formal_patterns=(r"\bveuillez\b", r"\bje vous prie\b", r"\bcomment allez-vous\b", r"\bexcusez-moi\b"),
    ),
    "de": LangProfile(
        lang="de", name="German", script="latin", accent_fold_safe=True, question_mark="?", tier=1, allow_latin_ratio=1.0,
        register_guide=(
            "Natural casual friend-to-friend texting German (du register, everyday spoken phrasing).\n"
            "DO: wie geht's?, was machst du gerade?, bin unterwegs, warte kurz, kein Problem, alles gut, hast du schon gegessen?, bin total müde, klingt gut, hast du heute Zeit?, keine Ahnung.\n"
            "DON'T: formal Sie (Wie geht es Ihnen?, Bitte warten Sie, Entschuldigen Sie), stiff bureaucracy language."
        ),
        banned_formal_patterns=(r"\bIhnen\b", r"\bEntschuldigen Sie\b", r"\bBitte warten Sie\b"),
    ),
    "pt": LangProfile(
        lang="pt", name="Portuguese", script="latin", accent_fold_safe=True, question_mark="?", tier=1, allow_latin_ratio=1.0,
        register_guide=(
            "Natural everyday casual Brazilian/pan-Lusophone texting Portuguese (você casual spoken register).\n"
            "DO: tudo bem?, o que tá fazendo?, tô indo, espera um segundo, sem problema, tranquilo, já comeu?, tô morto de cansaço, beleza, bora, tá livre hoje?, não faço ideia.\n"
            "DON'T: stiff formal o senhor/a senhora, literary enclisis (diga-me, informe-me), or robotic textbook translations."
        ),
        banned_formal_patterns=(r"\bo senhor\b", r"\ba senhora\b", r"\binforme-me\b"),
    ),
    "it": LangProfile(
        lang="it", name="Italian", script="latin", accent_fold_safe=True, question_mark="?", tier=1, allow_latin_ratio=1.0,
        register_guide=(
            "Natural casual friend-to-friend texting Italian (tu register).\n"
            "DO: come va?, che fai?, sto arrivando, aspetta un attimo, tranquillo, nessun problema, hai già mangiato?, sono distrutto, ci sta, sei libero stasera?, boh non lo so.\n"
            "DON'T: formal Lei (come sta?, mi scusi, La prego), stiff bureaucratic prose."
        ),
        banned_formal_patterns=(r"\bmi scusi\b", r"\bLa prego\b", r"\bcome sta Lei\b"),
    ),
    "ar": LangProfile(
        lang="ar", name="Arabic", script="arabic", accent_fold_safe=False, question_mark="؟", tier=1,
        register_guide=(
            "Natural warm pan-Levantine/everyday spoken texting Arabic (عامية مفهومة للجميع) — NEVER stiff classical/newsreader MSA (فصحى)!\n"
            "DO: كيفك؟, شو عم تعمل؟, أنا بالطريق, استنى شوي, ما في مشكلة, ولا يهمك, أكلت؟, تعبان كتير, تمام, يلا, فاضي اليوم؟, عن جد؟, معلش, ما بعرف, اشتقتلك.\n"
            "DON'T: stiff MSA like كيف حالك الآن؟, أنا في طريقي إليك, هل تناولت طعامك؟, لا بأس بذلك, أعتذر عن التأخير, سوف أذهب."
        ),
        banned_formal_patterns=(r"كيف حالك الآن", r"هل تناولت", r"أعتذر عن", r"سوف أذهب", r"لا بأس بذلك", r"من فضلك انتظر"),
    ),
    "ja": LangProfile(
        lang="ja", name="Japanese", script="cjk_ja", accent_fold_safe=False, question_mark="？", tier=1,
        register_guide=(
            "Natural casual friend-to-friend Japanese texting (タメ口 / plain form) — NEVER stiff keigo/desu-masu!\n"
            "DO: 元気？, 何してる？, 今向かってる, ちょっと待って, 大丈夫だよ, 気にしないで, ご飯食べた？, めっちゃ疲れた, いいよ, 今日暇？, マジで？, わかんない, またね, ごめん.\n"
            "DON'T: stiff polite/formal です/ます/いたします/ございます/いただけますか/申し訳ありません (only keep naturally universal set expressions like おはよう, ありがとう, よろしく, お疲れ)."
        ),
        banned_formal_patterns=(r"いたします", r"ございます", r"申し訳ありません", r"いただけますか", r"でしょうか？", r"ませんか？", r"ています$", r"しました$", r"ですか？$"),
    ),
    "ko": LangProfile(
        lang="ko", name="Korean", script="hangul", accent_fold_safe=False, question_mark="?", tier=1,
        register_guide=(
            "Natural casual friend-to-friend Korean texting (반말) — NEVER stiff formal 하십시오체!\n"
            "DO: 잘 지내?, 뭐 해?, 지금 가고 있어, 잠깐만, 괜찮아, 신경 쓰지 마, 밥 먹었어?, 너무 피곤해, 좋아, 오늘 시간 돼?, 진짜?, 몰라, 나중에 봐, 미안, 고마워.\n"
            "DON'T: stiff formal -습니다/-습니까/-하십시오/-시겠습니까 or overly distant 해요체 when simple warm 반말 is natural between friends."
        ),
        banned_formal_patterns=(r"습니다$", r"습니까\?$", r"십시오$", r"죄송합니다", r"감사합니다", r"안녕하십니까"),
    ),
    "zh": LangProfile(
        lang="zh", name="Chinese (Mandarin)", script="cjk_zh", accent_fold_safe=False, question_mark="？", tier=1,
        register_guide=(
            "Natural everyday casual Mainland/pan-Mandarin Simplified Chinese WeChat texting.\n"
            "DO: 最近怎么样？, 在干嘛呢？, 在路上了, 等我一下, 没事儿, 别客气, 吃了吗？, 累死了, 行啊, 今晚有空吗？, 真的假的？, 不知道, 回头聊, 抱歉啊.\n"
            "DON'T: stiff written/officialese prose (请问您, 非常抱歉, 敬请谅解, 祝您愉快)."
        ),
        banned_formal_patterns=(r"请问您", r"敬请", r"非常抱歉", r"您好"),
    ),
    "hi": LangProfile(
        lang="hi", name="Hindi", script="devanagari", accent_fold_safe=False, question_mark="?", tier=1,
        register_guide=(
            "Natural everyday spoken WhatsApp Hindi in Devanagari (casual tum/yaar friend register, natural spoken vocabulary).\n"
            "DO: कैसे हो?, क्या कर रहे हो?, बस आ रहा हूँ, एक सेकंड रुक, कोई बात नहीं, खाना खाया?, बहुत थक गया हूँ, बढ़िया, आज फ्री हो?, सच में?, पता नहीं, बाद में मिलते हैं, सॉरी यार.\n"
            "DON'T: stiff Sanskritized Shuddh Hindi (आप कैसे हैं?, कृपया प्रतीक्षा करें, मुझे अत्यधिक क्षुधा लगी है, क्षमा कीजिए, धन्यवाद महोदय). No trailing Devanagari danda (।)."
        ),
        banned_formal_patterns=(r"कृपया", r"प्रतीक्षा", r"क्षमा कीजिए", r"अत्यधिक", r"महोदय", r"आप कैसे हैं"),
    ),
    "ru": LangProfile(
        lang="ru", name="Russian", script="cyrillic", accent_fold_safe=False, question_mark="?", tier=1,
        register_guide=(
            "Natural casual friend-to-friend texting Russian (ты register).\n"
            "DO: как дела?, чем занимаешься?, уже еду, подожди секунду, без проблем, не переживай, ты поел?, жутко устал, договорились, свободен сегодня?, серьёзно?, без понятия, пока.\n"
            "DON'T: formal Вы (как Ваши дела?, извините пожалуйста, будьте добры)."
        ),
        banned_formal_patterns=(r"\bВаши\b", r"\bбудьте добры\b", r"\bкак вы поживаете\b"),
    ),
    "tr": LangProfile(
        lang="tr", name="Turkish", script="latin", accent_fold_safe=True, question_mark="?", tier=1, allow_latin_ratio=1.0,
        register_guide=(
            "Natural casual friend-to-friend texting Turkish (sen register, spoken contractions).\n"
            "DO: naber?, ne yapıyorsun?, yoldayım, bir saniye bekle, sorun değil, boşver, yemek yedin mi?, çok yorgunum, tamam olur, bugün müsait misin?, cidden mi?, hiç fikrim yok, görüşürüz.\n"
            "DON'T: formal siz (nasılsınız efendim, lütfen bekleyiniz, özür dilerim beyefendi)."
        ),
        banned_formal_patterns=(r"\befendim\b", r"\bbekleyiniz\b", r"\blütfen bekleyiniz\b"),
    ),
    "vi": LangProfile(
        lang="vi", name="Vietnamese", script="latin", accent_fold_safe=False, question_mark="?", tier=1, allow_latin_ratio=1.0,
        register_guide=(
            "Natural casual friend-to-friend texting Vietnamese (natural informal pronouns like mình/bạn or cậu/tớ or dropped subject).\n"
            "DO: khỏe không?, đang làm gì thế?, đang trên đường nè, đợi xíu nha, không sao đâu, ăn cơm chưa?, mệt quá trời, ok luôn, tối nay rảnh không?, thiệt hả?, chịu thôi, lát gặp nha.\n"
            "DON'T: stiff formal quý khách / xin vui lòng / trân trọng."
        ),
        banned_formal_patterns=(r"\bquý khách\b", r"\bxin vui lòng\b", r"\btrân trọng\b"),
    ),
    "th": LangProfile(
        lang="th", name="Thai", script="thai", accent_fold_safe=False, question_mark="?", tier=1,
        register_guide=(
            "Natural casual friend-to-friend texting Thai (friendly informal spoken Thai, warm particles นะ/อะ/เลย/สิ where natural).\n"
            "DO: เป็นไงบ้าง?, ทำไรอยู่?, กำลังไป, รอแป๊บนะ, ไม่เป็นไร, กินข้าวยัง?, เหนื่อยมาก, โอเคเลย, คืนนี้ว่างมั้ย?, จริงดิ?, ไม่รู้เหมือนกัน, เดี๋ยวเจอกัน.\n"
            "DON'T: stiff formal/royal/newsreader Thai (กรุณารอสักครู่, ขออภัยเป็นอย่างสูง, รับประทานอาหารแล้วหรือยัง)."
        ),
        banned_formal_patterns=(r"กรุณารอสักครู่", r"ขออภัยเป็นอย่างสูง", r"รับประทาน"),
    ),
    "id": LangProfile(
        lang="id", name="Indonesian", script="latin", accent_fold_safe=True, question_mark="?", tier=1, allow_latin_ratio=1.0,
        register_guide=(
            "Natural casual everyday texting Indonesian (bahasa sehari-hari / santai: aku/kamu or gue/lo-neutral friendly casual).\n"
            "DO: apa kabar?, lagi ngapain?, lagi di jalan, tunggu bentar, santai aja, nggak apa-apa, udah makan?, capek banget, oke gas, malam ini free nggak?, seriusan?, nggak tau.\n"
            "DON'T: stiff formal KBBI/officialese (mohon tunggu sebentar, apakah Anda sudah makan, terima kasih banyak Bapak/Ibu)."
        ),
        banned_formal_patterns=(r"\bmohon tunggu\b", r"\bapakah Anda\b", r"\bBapak/Ibu\b"),
    ),
    "tl": LangProfile(
        lang="tl", name="Tagalog (Filipino)", script="latin", accent_fold_safe=True, question_mark="?", tier=1, allow_latin_ratio=1.0,
        register_guide=(
            "Natural casual everyday Filipino/Tagalog texting (friendly Tagalog/natural conversational Taglish as actually texted in Manila).\n"
            "DO: kumusta?, anong ginagawa mo?, papunta na ako, sandali lang, walang anuman, okay lang, kumain ka na?, pagod na pagod ako, sige tara, free ka mamaya?, totoo ba?, ewan ko.\n"
            "DON'T: archaic deep literary Tagalog or overly stiff formal po-everywhere office prose."
        ),
    ),
    # === TIER 2: South Asian Diglossic & Major European/Middle Eastern ===
    "te": LangProfile(
        lang="te", name="Telugu", script="telugu", accent_fold_safe=False, question_mark="?", tier=2,
        register_guide=(
            "Natural casual spoken friend-to-friend Telugu (వ్యావహారిక తెలుగు) — NEVER stiff literary/bookish గ్రాంథిక తెలుగు or formal మీరు!\n"
            "DO: ఎలా ఉన్నావ్?, ఏం చేస్తున్నావ్?, వస్తున్నా, ఒక్క నిమిషం ఆగు, పర్లేదు, తిన్నావా?, చాలా అలసిపోయాను, సరే ఓకే, ఈరోజు ఫ్రీగా ఉన్నావా?, నిజంగా?, తెలియదు.\n"
            "DON'T: formal మీరు ఎలా ఉన్నారు?, దయచేసి వేచి ఉండండి, భోజనం చేశారా?"
        ),
        banned_formal_patterns=(r"దయచేసి", r"ఉన్నారు\?$", r"చేశారా\?$"),
    ),
    "ml": LangProfile(
        lang="ml", name="Malayalam", script="malayalam", accent_fold_safe=False, question_mark="?", tier=2,
        register_guide=(
            "Natural casual spoken friend-to-friend Malayalam (സംസാര മലയാളം) — NEVER stiff literary/newsreader Malayalam!\n"
            "DO: എന്തുണ്ട് വിശേഷം?, എന്താ ചെയ്യുന്നേ?, ഇതാ വരുന്നു, ഒന്ന് വെയിറ്റ് ചെയ്യ്, സാരമില്ല, കഴിച്ചോ?, ഭയങ്കര ക്ഷീണം, ശരി ഓക്കേ, ഇന്ന് ഫ്രീയാണോ?, സത്യമാണോ?, അറിയില്ല.\n"
            "DON'T: stiff formal ദയവായി കാത്തിരിക്കുക, നിങ്ങൾക്ക് സുഖമാണോ, ക്ഷമിക്കണം."
        ),
        banned_formal_patterns=(r"ദയവായി", r"കാത്തിരിക്കുക"),
    ),
    "kn": LangProfile(
        lang="kn", name="Kannada", script="kannada", accent_fold_safe=False, question_mark="?", tier=2,
        register_guide=(
            "Natural casual spoken friend-to-friend Kannada (ಆಡುಮಾತಿನ ಕನ್ನಡ) — NEVER stiff formal ನೀವು or bookish Kannada!\n"
            "DO: ಹೇಗಿದ್ದೀಯ?, ಏನ್ ಮಾಡ್ತಿದ್ದೀಯ?, ಬರ್ತಿದ್ದೀನಿ, ಒಂದ್ ನಿಮಿಷ ಇರು, ಪರವಾಗಿಲ್ಲ, ಊಟ ಆಯ್ತಾ?, ತುಂಬಾ ಸುಸ್ತಾಗಿದೆ, ಸರಿ ಓಕೆ, ಇವತ್ತು ಫ್ರೀ ಇದ್ದೀಯಾ?, ನಿಜವಾಗ್ಲೂ?, ಗೊತ್ತಿಲ್ಲ.\n"
            "DON'T: formal ನೀವು ಹೇಗಿದ್ದೀರಿ?, ದಯವಿಟ್ಟು ಕಾಯಿರಿ, ಕ್ಷಮಿಸಿ."
        ),
        banned_formal_patterns=(r"ದಯವಿಟ್ಟು", r"ಹೇಗಿದ್ದೀರಿ", r"ಕಾಯಿರಿ"),
    ),
    "bn": LangProfile(
        lang="bn", name="Bengali", script="bengali", accent_fold_safe=False, question_mark="?", tier=2,
        register_guide=(
            "Natural casual spoken friend-to-friend Bengali (চলিত ভাষা, tumi/tui friendly register) — NEVER stiff Sadhu Bhasha or formal apni!\n"
            "DO: কেমন আছো?, কী করছো?, আসছি, এক সেকেন্ড দাঁড়াও, কোনো ব্যাপার না, খেয়েছো?, খুব ক্লান্ত লাগছে, ঠিক আছে, আজ ফ্রি আছো?, সত্যি নাকি?, জানি না.\n"
            "DON'T: formal আপনি কেমন আছেন?, অনুগ্রহ করে অপেক্ষা করুন."
        ),
        banned_formal_patterns=(r"অনুগ্রহ করে", r"আপনি কেমন আছেন"),
    ),
    "mr": LangProfile(
        lang="mr", name="Marathi", script="devanagari", accent_fold_safe=False, question_mark="?", tier=2,
        register_guide=(
            "Natural casual spoken friend-to-friend Marathi (तू register) — NEVER stiff formal तुम्ही or bookish Marathi!\n"
            "DO: कसा आहेस?, काय करतोयस?, येतोय, एक सेकंद थांब, काही हरकत नाही, जेवलास का?, खूप दमलोय, चालेल, आज फ्री आहेस का?, खरंच?, माहित नाही.\n"
            "DON'T: formal कृपया प्रतीक्षा करा, तुम्ही कसे आहात?."
        ),
        banned_formal_patterns=(r"कृपया प्रतीक्षा", r"तुम्ही कसे आहात"),
    ),
    "gu": LangProfile(
        lang="gu", name="Gujarati", script="gujarati", accent_fold_safe=False, question_mark="?", tier=2,
        register_guide=(
            "Natural casual spoken friend-to-friend Gujarati (તું/friendly everyday texting register).\n"
            "DO: કેમ છે?, શું કરે છે?, આવું છું, એક સેકન્ડ ઊભો રહે, વાંધો નહીં, જમી લીધું?, બહુ થાકી ગયો છું, સારું ચાલશે, આજે ફ્રી છે?, સાચે?, ખબર નહીં.\n"
            "DON'T: stiff formal કૃપા કરીને રાહ જુઓ, આપ કેમ છો?."
        ),
        banned_formal_patterns=(r"કૃપા કરીને", r"આપ કેમ છો"),
    ),
    "ur": LangProfile(
        lang="ur", name="Urdu", script="arabic", accent_fold_safe=False, question_mark="؟", tier=2,
        register_guide=(
            "Natural everyday spoken friend-to-friend Urdu (تم casual register, warm conversational phrasing) in Urdu script.\n"
            "DO: کیسے ہو؟, کیا کر رہے ہو؟, بس آ رہا ہوں, ایک سیکنڈ رکو, کوئی بات نہیں, کھانا کھایا؟, بہت تھک گیا ہوں, ٹھیک ہے, آج فری ہو؟, سچ میں؟, پتا نہیں.\n"
            "DON'T: stiff formal براہ کرم انتظار فرمائیں, مزاج گرامی."
        ),
        banned_formal_patterns=(r"براہ کرم", r"انتظار فرمائیں", r"مزاج گرامی"),
    ),
    "fa": LangProfile(
        lang="fa", name="Persian", script="arabic", accent_fold_safe=False, question_mark="؟", tier=2,
        register_guide=(
            "Natural casual spoken friend-to-friend Persian (محاوره‌ای / Tehrani everyday texting, تو register) — NEVER stiff literary کتابی!\n"
            "DO: چطوری؟, چیکار می‌کنی؟, تو راهم, یه لحظه صبر کن, اشکالی نداره, غذا خوردی؟, خیلی خسته‌ام, باشه عالیه, امشب بیکاری؟, جدی میگی؟, نمی‌دونم.\n"
            "DON'T: stiff literary چگونه هستید؟, لطفاً منتظر بمانید, در راه هستم (prefer تو راهم), نمی‌دانم (prefer نمی‌دونم)."
        ),
        banned_formal_patterns=(r"لطفاً منتظر بمانید", r"چگونه هستید"),
    ),
    "he": LangProfile(
        lang="he", name="Hebrew", script="hebrew", accent_fold_safe=False, question_mark="?", tier=2,
        register_guide=(
            "Natural casual everyday Israeli texting Hebrew.\n"
            "DO: מה קורה?, מה נשמע?, אני בדרך, חכה שנייה, אין בעיה, בקטנה, אכלת כבר?, אני גמור, סבבה, פנוי היום?, ברצינות?, אין לי מושג, נדבר.\n"
            "DON'T: archaic biblical or stiff bureaucratic Hebrew (האם אכלת, אנא המתן)."
        ),
        banned_formal_patterns=(r"אנא המתן", r"האם תוכל"),
    ),
    "pl": LangProfile(
        lang="pl", name="Polish", script="latin", accent_fold_safe=True, question_mark="?", tier=2, allow_latin_ratio=1.0,
        register_guide=(
            "Natural casual friend-to-friend texting Polish (ty register).\n"
            "DO: jak leci?, co robisz?, już jadę, poczekaj chwilę, spoko, nie ma problemu, jadłeś już?, padam ze zmęczenia, brzmi super, masz dziś czas?, serio?, nie mam pojęcia.\n"
            "DON'T: formal Pan/Pani (jak się Pan ma, proszę poczekać)."
        ),
        banned_formal_patterns=(r"\bPan\b", r"\bPani\b"),
    ),
    "nl": LangProfile(
        lang="nl", name="Dutch", script="latin", accent_fold_safe=True, question_mark="?", tier=2, allow_latin_ratio=1.0,
        register_guide=(
            "Natural casual friend-to-friend texting Dutch (je/jij register).\n"
            "DO: hoe gaat het?, wat ben je aan het doen?, ben onderweg, wacht ff, geen probleem, maakt niet uit, heb je al gegeten?, ben kapot, klinkt goed, ben je vanavond vrij?, echt waar?, geen idee.\n"
            "DON'T: formal u (hoe maakt u het?, een ogenblik geduld alstublieft)."
        ),
        banned_formal_patterns=(r"\bhoe maakt u het\b", r"\balstublieft\b"),
    ),
    "uk": LangProfile(
        lang="uk", name="Ukrainian", script="cyrillic", accent_fold_safe=False, question_mark="?", tier=2,
        register_guide=(
            "Natural casual friend-to-friend texting Ukrainian (ти register).\n"
            "DO: як справи?, що робиш?, вже їду, почекай секунду, без проблем, не хвилюйся, ти вже поїв?, дуже втомився, домовились, вільний сьогодні?, серйозно?, без поняття.\n"
            "DON'T: formal Ви (як Ваші справи?, будь ласка зачекайте)."
        ),
        banned_formal_patterns=(r"\bВаші\b",),
    ),
    "el": LangProfile(
        lang="el", name="Greek", script="greek", accent_fold_safe=True, question_mark="?", tier=2,
        register_guide=(
            "Natural casual friend-to-friend texting Modern Greek (εσύ register). IMPORTANT: use '?' (NOT ';') on questions so it pairs cleanly with international punctuation reattachment.\n"
            "DO: τι κάνεις?, τι παίζει?, έρχομαι, περίμενε λίγο, κανένα πρόβλημα, μη σκας, έφαγες?, είμαι πτώμα, μέσα, είσαι ελεύθερος σήμερα?, σοβαρά?, ιδέα δεν έχω.\n"
            "DON'T: stiff Katharevousa or formal εσείς (παρακαλώ περιμένετε, πώς είστε)."
        ),
        banned_formal_patterns=(r"παρακαλώ περιμένετε",),
    ),
    "ms": LangProfile(
        lang="ms", name="Malay", script="latin", accent_fold_safe=True, question_mark="?", tier=2, allow_latin_ratio=1.0,
        register_guide=(
            "Natural casual everyday texting Malay (Bahasa Melayu santai: aku/kau or saya/awak casual).\n"
            "DO: apa khabar?, tengah buat apa?, on the way / tengah jalan, tunggu jap, takpe, takde hal, dah makan?, penat gila, okay cun, malam ni free tak?, biar betul?, tak tahu lah.\n"
            "DON'T: stiff official Bahasa Baku (sila tunggu sebentar, adakah anda sudah makan)."
        ),
        banned_formal_patterns=(r"\bsila tunggu\b", r"\badakah anda\b"),
    ),
    "sw": LangProfile(
        lang="sw", name="Swahili", script="latin", accent_fold_safe=True, question_mark="?", tier=2, allow_latin_ratio=1.0,
        register_guide=(
            "Natural casual everyday East African texting Swahili.\n"
            "DO: mambo?, vipi?, unafanya nini?, niko njiani, subiri kidogo, hamna shida, usijali, umekula?, nimechoka sana, sawa poa, uko free leo?, kweli?, sijui.\n"
            "DON'T: overly stiff formal/official prose."
        ),
    ),
    # === TIER 3: European, Nordic, Baltic, Slavic, Romance ===
    "sv": LangProfile("sv", "Swedish", "latin", True, "?", 3, "Natural casual friend-to-friend texting Swedish (du). DO: hur är läget?, vad gör du?, är på väg, vänta lite, lugnt, ingen fara, har du ätit?, sjukt trött, låter bra, ledig ikväll?, på riktigt?, ingen aning.", allow_latin_ratio=1.0),
    "nb": LangProfile("nb", "Norwegian Bokmål", "latin", True, "?", 3, "Natural casual friend-to-friend texting Norwegian Bokmål (du). DO: hvordan går det?, hva gjør du?, er på vei, vent litt, null stress, går fint, har du spist?, helt utslitt, høres bra ut, ledig i kveld?, seriøst?, aner ikke.", allow_latin_ratio=1.0),
    "da": LangProfile("da", "Danish", "latin", True, "?", 3, "Natural casual friend-to-friend texting Danish (du). DO: hvordan går det?, hvad laver du?, er på vej, vent lige lidt, intet problem, helt fint, har du spist?, mega træt, lyder godt, fri i aften?, seriøst?, aner det ikke.", allow_latin_ratio=1.0),
    "fi": LangProfile("fi", "Finnish", "latin", True, "?", 3, "Natural casual spoken/texting Finnish (puhekieli: mä/sä/oot, NOT stiff kirjakieli minä/sinä/olet!). DO: mitä kuuluu?, mitä teet?, oon matkalla, oota hetki, ei mitään hätää, ootko syöny?, ihan poikki, kuulostaa hyvältä, ootko vapaa tänään?, oikeesti?, en tiiä.", allow_latin_ratio=1.0),
    "cs": LangProfile("cs", "Czech", "latin", True, "?", 3, "Natural casual friend-to-friend texting Czech (ty, everyday obecná čeština where natural). DO: jak se máš?, co děláš?, už jedu, počkej chvilku, v pohodě, nevadí, už jsi jedl?, jsem úplně vyřízený, zní to super, máš dneska čas?, fakt?, nemám tušení.", allow_latin_ratio=1.0),
    "sk": LangProfile("sk", "Slovak", "latin", True, "?", 3, "Natural casual friend-to-friend texting Slovak (ty). DO: ako sa máš?, čo robíš?, už idem, počkaj chvíľku, v pohode, nevadí, už si jedol?, som úplne unavený, znie to super, máš dnes čas?, fakt?, netuším.", allow_latin_ratio=1.0),
    "hu": LangProfile("hu", "Hungarian", "latin", True, "?", 3, "Natural casual friend-to-friend texting Hungarian (tegeződés, NEVER magázódás!). DO: hogy vagy?, mit csinálsz?, úton vagyok, várj egy pillanatot, semmi baj, nyugodtan, ettél már?, nagyon fáradt vagyok, jól hangzik, ráérsz ma?, komolyan?, fogalmam sincs.", allow_latin_ratio=1.0),
    "ro": LangProfile("ro", "Romanian", "latin", True, "?", 3, "Natural casual friend-to-friend texting Romanian (tu, NEVER dumneavoastră). DO: ce faci?, cum ești?, sunt pe drum, stai o secundă, nicio problemă, liniștit, ai mâncat?, sunt rupt de oboseală, sună bine, ești liber azi?, pe bune?, habar n-am.", allow_latin_ratio=1.0),
    "bg": LangProfile("bg", "Bulgarian", "cyrillic", False, "?", 3, "Natural casual friend-to-friend texting Bulgarian (ти, NEVER Вие). DO: как си?, какво правиш?, идвам, чакай секунда, няма проблем, спокойно, яде ли?, много съм изморен, супер звучи, свободен ли си днес?, сериозно?, нямам идея."),
    "hr": LangProfile("hr", "Croatian", "latin", True, "?", 3, "Natural casual friend-to-friend texting Croatian (ti, NEVER Vi). DO: kako si?, šta radiš?, na putu sam, čekaj sekundu, nema problema, sve ok, jesi jeo?, mrtav sam umoran, zvuči super, jesi slobodan danas?, ozbiljno?, nemam pojma.", allow_latin_ratio=1.0),
    "sr": LangProfile("sr", "Serbian", "cyrillic", False, "?", 3, "Natural casual friend-to-friend texting Serbian in Cyrillic (ти, NEVER Ви). DO: како си?, шта радиш?, на путу сам, чекај секунду, нема проблема, опуштено, јеси јео?, мртав сам уморан, звучи супер, јеси слободан данас?, озбиљно?, немам појма."),
    "bs": LangProfile("bs", "Bosnian", "latin", True, "?", 3, "Natural casual friend-to-friend texting Bosnian (ti, NEVER Vi). DO: kako si?, šta radiš?, na putu sam, sačekaj sekundu, nema problema, sve u redu, jesi li jeo?, preumoran sam, zvuči super, jesi li slobodan danas?, ozbiljno?, nemam pojma.", allow_latin_ratio=1.0),
    "sl": LangProfile("sl", "Slovenian", "latin", True, "?", 3, "Natural casual friend-to-friend texting Slovenian (ti, NEVER Vi). DO: kako si?, kaj delaš?, sem na poti, počakaj sekundo, ni problema, vse kul, si že jedel?, čisto sem zmatran, super se sliši, imaš danes čas?, resno?, nimam pojma.", allow_latin_ratio=1.0),
    "ca": LangProfile("ca", "Catalan", "latin", True, "?", 3, "Natural casual friend-to-friend texting Catalan (tu, NEVER vostè). DO: com estàs?, què fas?, ja vinc, espera un segon, cap problema, tranquil, ja has dinat?, estic rebentat, sona bé, estàs lliure avui?, de debò?, ni idea.", allow_latin_ratio=1.0),
    "gl": LangProfile("gl", "Galician", "latin", True, "?", 3, "Natural casual friend-to-friend texting Galician (ti, NEVER vostede). DO: que tal?, que fas?, xa vou de camiño, espera un segundo, sen problema, tranquilo, xa comiches?, estou esgotado, soa ben, estás libre hoxe?, en serio?, nin idea.", allow_latin_ratio=1.0),
    "af": LangProfile("af", "Afrikaans", "latin", True, "?", 3, "Natural casual friend-to-friend texting Afrikaans (jy). DO: hoe gaan dit?, wat maak jy?, ek's op pad, wag gou, geen probleem, dis reg, het jy geëet?, ek's doodmoeg, klink goed, is jy vanaand vry?, ernstig?, geen idee.", allow_latin_ratio=1.0),
    # === TIER 4: Remaining 17 Languages ===
    "az": LangProfile("az", "Azerbaijani", "latin", True, "?", 4, "Natural casual friend-to-friend texting Azerbaijani (sən). DO: necəsən?, nə edirsən?, yoldayam, bir saniyə gözlə, problem deyil, eybi yox, yemək yemisən?, çox yorğunam, əla olar, bu gün boşsan?, doğrudan?, bilmirəm.", allow_latin_ratio=1.0),
    "be": LangProfile("be", "Belarusian", "cyrillic", False, "?", 4, "Natural casual friend-to-friend texting Belarusian (ты). DO: як справы?, што робіш?, ужо еду, пачакай хвілінку, без праблем, не хвалюйся, ты ўжо паеў?, вельмі стаміўся, гучыць добра, вольны сёння?, сур'ёзна?, паняцця не маю."),
    "cy": LangProfile("cy", "Welsh", "latin", True, "?", 4, "Natural casual spoken/texting Welsh (ti, colloquial spoken Welsh — NOT stiff literary Welsh!). DO: sut wyt ti?, be wyt ti'n wneud?, dw i ar y ffordd, aros eiliad, dim problem, mae'n iawn, wyt ti wedi bwyta?, dw i wedi blino'n lân, swnio'n wych, wyt ti'n rhydd heno?, go iawn?, dim syniad.", allow_latin_ratio=1.0),
    "eo": LangProfile("eo", "Esperanto", "latin", True, "?", 4, "Natural warm casual texting Esperanto. DO: kiel vi fartas?, kion vi faras?, mi estas survoje, atendu momenton, neniu problemo, ne zorgu, ĉu vi jam manĝis?, mi estas tre laca, bonege, ĉu vi liberus hodiaŭ?, vere?, mi ne scias.", allow_latin_ratio=1.0),
    "et": LangProfile("et", "Estonian", "latin", True, "?", 4, "Natural casual friend-to-friend texting Estonian (sa/sina, NEVER Teie). DO: kuidas läheb?, mis teed?, olen teel, oota korra, pole probleemi, pole hullu, kas oled söönud?, olen nii väsinud, kõlab hästi, kas oled täna vaba?, päriselt?, pole aimugi.", allow_latin_ratio=1.0),
    "eu": LangProfile("eu", "Basque", "latin", True, "?", 4, "Natural casual friend-to-friend texting Basque (zu/hi natural everyday spoken Basque). DO: zer moduz?, zertan zabiltza?, bidean nago, itxaron segundo bat, lasai, arazorik ez, bazkaldu duzu?, oso nekatuta nago, ondo iruditzen zait, libre zaude gaur?, benetan?, ez dakit.", allow_latin_ratio=1.0),
    "ga": LangProfile("ga", "Irish", "latin", True, "?", 4, "Natural casual everyday texting Irish (Gaeilge). DO: conas atá tú?, cad atá ar siúl agat?, ar mo bhealach, fan soicind, gan fadhb, ná buair do cheann, ar ith tú?, táim tuirseach traochta, go hiontach, an bhfuil tú saor anocht?, dáiríre?, níl a fhios agam.", allow_latin_ratio=1.0),
    "ht": LangProfile("ht", "Haitian Creole", "latin", True, "?", 4, "Natural casual everyday texting Haitian Creole (Kreyòl ayisyen). DO: sak pase?, kòman ou ye?, kisa w ap fè?, mwen sou wout mwen, tann yon ti segonn, pa gen pwoblèm, pa enkyete w, ou manje deja?, mwen fatige anpil, sa bon, ou lib aswè a?, tout bon?, mwen pa konnen.", allow_latin_ratio=1.0),
    "is": LangProfile("is", "Icelandic", "latin", True, "?", 4, "Natural casual friend-to-friend texting Icelandic (þú). DO: hvernig hefurðu það?, hvað ertu að gera?, er á leiðinni, bíddu aðeins, ekkert mál, allt í góðu, ertu búinn að borða?, er dauðþreyttur, hljómar vel, ertu laus í kvöld?, í alvöru?, ekki hugmynd.", allow_latin_ratio=1.0),
    "ka": LangProfile("ka", "Georgian", "georgian", False, "?", 4, "Natural casual friend-to-friend texting Georgian (შენ, NEVER თქვენ!). DO: როგორ ხარ?, რას შვები?, გზაში ვარ, ერთი წამით, არაა პრობლემა, არ ინერვიულო, ჭამე?, ძაან დავიღალე, კაია, დღეს თავისუფალი ხარ?, მართლა?, აზრზე არ ვარ."),
    "lt": LangProfile("lt", "Lithuanian", "latin", True, "?", 4, "Natural casual friend-to-friend texting Lithuanian (tu, NEVER Jūs). DO: kaip sekasi?, ką veiki?, jau važiuoju, palauk sekundę, nėra problemų, nesijaudink, ar jau valgei?, labai pavargau, skamba gerai, ar šiandien laisvas?, rimtai?, neįsivaizduoju.", allow_latin_ratio=1.0),
    "lv": LangProfile("lv", "Latvian", "latin", True, "?", 4, "Natural casual friend-to-friend texting Latvian (tu, NEVER Jūs). DO: kā iet?, ko dari?, esmu ceļā, pagaidi mirkli, nav problēmu, neuztraucies, vai jau paēdi?, esmu ļoti noguris, izklausās labi, vai šovakar esi brīvs?, nopietni?, nav ne jausmas.", allow_latin_ratio=1.0),
    "mk": LangProfile("mk", "Macedonian", "cyrillic", False, "?", 4, "Natural casual friend-to-friend texting Macedonian (ти). DO: како си?, што правиш?, на пат сум, чекај секунда, нема проблем, опуштено, јадеше ли?, многу сум уморен, супер звучи, слободен ли си денес?, сериозно?, немам поим."),
    "mt": LangProfile("mt", "Maltese", "latin", True, "?", 4, "Natural casual friend-to-friend texting Maltese. DO: kif int?, x'qed tagħmel?, ġej fit-triq, stenna sekonda, mhux problema, tinkwetax, kilt?, għajjien ħafna, tajjeb ħafna, liberu llejla?, bis-serjetà?, m'għandix idea.", allow_latin_ratio=1.0),
    "sq": LangProfile("sq", "Albanian", "latin", True, "?", 4, "Natural casual friend-to-friend texting Albanian (ti, NEVER ju). DO: si je?, çfarë po bën?, jam rrugës, prit një sekondë, s'ka problem, mos u shqetëso, a ke ngrënë?, jam shumë i lodhur, tingëllon mirë, a je i lirë sonte?, seriozisht?, s'kam ide.", allow_latin_ratio=1.0),
    "ug": LangProfile("ug", "Uyghur", "arabic", False, "؟", 4, "Natural casual everyday texting Uyghur in standard Perso-Arabic Uyghur script (سەن casual register). DO: ياخشىمۇسەن؟, نېمە قىلىۋاتىسەن؟, يولدا كېلىۋاتىمەن, بىر سېكۇنت ساقلا, ھېچقىسى يوق, تاماق يېدىڭمۇ؟, بەك چارچاپ كەتتىم, بولىدۇ, بۈگۈن بىكارمۇسەن؟, راستمۇ؟, بىلمىدىم."),
    "en": LangProfile("en", "English", "latin", True, "?", 4, "Identity / canonical casual English.", allow_latin_ratio=1.0),
}

assert len(PROFILES) == 65, f"Expected 65 profiles, got {len(PROFILES)}"
