package co.fallsoft.vipi.immersion

import java.text.Normalizer
import java.util.Locale

/**
 * Thai Character Cluster (TCC) boundary rules, Royal Institute RTGS romanization, and closed-class
 * tables (`th`).
 */
internal object ThGrammarRules {
    const val TH_ATTRIBUTION =
        "Kaikki/Wiktionary (CC BY-SA 4.0) · FrequencyWords (MIT) · Vipi Thai RTGS Reading Lexicon (CC0-1.0 / Apache-2.0 / Unicode-3.0)"

    data class ThClosedSpec(
        val pos: String,
        val rtgs: String,
        val gloss: String,
        val subpos: String,
        val cardId: String,
    )

    data class ThClassifierSpec(val rtgs: String, val desc: String)

    val TH_SCRIPT_CHUNK_RE =
        Regex(
            """ฯลฯ|[\u0E01-\u0E2E\u0E30-\u0E45\u0E47-\u0E4E]++|ๆ|ฯ|[\u0E50-\u0E59]++|[A-Za-z0-9\+]++|[.,!?;:()\[\]{}"'«»“”‘’—–\-…]++|\s++|.""",
            RegexOption.DOT_MATCHES_ALL,
        )
    val TH_PUNCT_RE = Regex("""^[ฯ.,!?;:()\[\]{}"'«»“”‘’—–\-…]+$""")
    private val WS_RE = Regex("""\s+""")
    private val SILENT_THANTHAKHAT_RE = Regex("""[\u0E01-\u0E2E][\u0E34-\u0E3A]?\u0E4C""")
    private val TONE_MARKS_RE = Regex("""[\u0E48-\u0E4B\u0E4E]""")

    private val LEAD_VOWELS = setOf('\u0E40', '\u0E41', '\u0E42', '\u0E43', '\u0E44')
    private val COMBINING_MARKS =
        setOf(
            '\u0E31',
            '\u0E34',
            '\u0E35',
            '\u0E36',
            '\u0E37',
            '\u0E38',
            '\u0E39',
            '\u0E3A',
            '\u0E47',
            '\u0E48',
            '\u0E49',
            '\u0E4A',
            '\u0E4B',
            '\u0E4C',
            '\u0E4D',
            '\u0E4E',
        )
    private val POST_VOWEL_DEP = setOf('\u0E30', '\u0E32', '\u0E33', '\u0E45')
    private val SONORANTS = setOf('ง', 'ญ', 'น', 'ม', 'ย', 'ร', 'ล', 'ว')
    private val CLUSTER_MEDIALS = setOf('ร', 'ล', 'ว')
    private val CLUSTER_INITIALS = setOf('ก', 'ข', 'ค', 'ต', 'ป', 'ผ', 'พ', 'ฟ', 'บ')

    private val INIT_CONS_RTGS: Map<Char, String> =
        mapOf(
            'ก' to "k",
            'ข' to "kh",
            'ฃ' to "kh",
            'ค' to "kh",
            'ฅ' to "kh",
            'ฆ' to "kh",
            'ง' to "ng",
            'จ' to "ch",
            'ฉ' to "ch",
            'ช' to "ch",
            'ซ' to "s",
            'ฌ' to "ch",
            'ญ' to "y",
            'ฎ' to "d",
            'ฏ' to "t",
            'ฐ' to "th",
            'ฑ' to "th",
            'ฒ' to "th",
            'ณ' to "n",
            'ด' to "d",
            'ต' to "t",
            'ถ' to "th",
            'ท' to "th",
            'ธ' to "th",
            'น' to "n",
            'บ' to "b",
            'ป' to "p",
            'ผ' to "ph",
            'ฝ' to "f",
            'พ' to "ph",
            'ฟ' to "f",
            'ภ' to "ph",
            'ม' to "m",
            'ย' to "y",
            'ร' to "r",
            'ฤ' to "rue",
            'ล' to "l",
            'ฦ' to "lue",
            'ว' to "w",
            'ศ' to "s",
            'ษ' to "s",
            'ส' to "s",
            'ห' to "h",
            'ฬ' to "l",
            'อ' to "",
            'ฮ' to "h",
        )

    private val FINAL_CONS_RTGS: Map<Char, String> =
        mapOf(
            'ก' to "k",
            'ข' to "k",
            'ค' to "k",
            'ฆ' to "k",
            'ง' to "ng",
            'จ' to "t",
            'ช' to "t",
            'ซ' to "t",
            'ฎ' to "t",
            'ฏ' to "t",
            'ฐ' to "t",
            'ฑ' to "t",
            'ฒ' to "t",
            'ด' to "t",
            'ต' to "t",
            'ถ' to "t",
            'ท' to "t",
            'ธ' to "t",
            'ศ' to "t",
            'ษ' to "t",
            'ส' to "t",
            'ญ' to "n",
            'ณ' to "n",
            'น' to "n",
            'ร' to "n",
            'ล' to "n",
            'ฬ' to "n",
            'บ' to "p",
            'ป' to "p",
            'พ' to "p",
            'ฟ' to "p",
            'ภ' to "p",
            'ม' to "m",
            'ย' to "i",
            'ว' to "o",
        )

    private val VOWEL_MARKS_RTGS: Map<Char, String> =
        mapOf(
            'ะ' to "a",
            'ั' to "a",
            'า' to "a",
            'ำ' to "am",
            'ิ' to "i",
            'ี' to "i",
            'ึ' to "ue",
            'ื' to "ue",
            'ุ' to "u",
            'ู' to "u",
            'เ' to "e",
            'แ' to "ae",
            'โ' to "o",
            'ใ' to "ai",
            'ไ' to "ai",
            '็' to "o",
        )

    fun normTh(s: String): String = Normalizer.normalize(s.trim(), Normalizer.Form.NFC)

    fun foldTh(s: String): String = WS_RE.replace(normTh(s).lowercase(Locale.ROOT), "")

    fun translateThaiDigits(raw: String): String =
        buildString(raw.length) {
            for (c in raw) {
                if (c in '๐'..'๙') append(('0'.code + (c.code - '๐'.code)).toChar()) else append(c)
            }
        }

    fun isThaiOrAsciiDigits(raw: String): Boolean {
        if (raw.isEmpty()) return false
        return raw.all { it in '0'..'9' || it in '๐'..'๙' }
    }

    fun tccBoundaries(chunk: String): BooleanArray {
        val n = chunk.length
        val valid = BooleanArray(n + 1) { true }
        for (i in 1 until n) {
            val ch = chunk[i]
            val prev = chunk[i - 1]
            if (ch in COMBINING_MARKS || ch in POST_VOWEL_DEP) {
                valid[i] = false
            } else if (prev in LEAD_VOWELS || prev == '\u0E31') {
                valid[i] = false
            }
        }
        return valid
    }

    fun romanizeThRtgs(word: String): String {
        if (word.isEmpty()) return ""
        if (word == "ๆ") return "mai yamok"
        if (word == "ฯลฯ") return "la"
        val ascNum = translateThaiDigits(word)
        if (V2GrammarPackEngine.isAsciiDigits(ascNum)) return ascNum
        val s = TONE_MARKS_RE.replace(SILENT_THANTHAKHAT_RE.replace(normTh(word), ""), "")
        val out = ArrayList<String>(s.length)
        var i = 0
        val n = s.length
        while (i < n) {
            val ch = s[i]
            i =
                when {
                    ch in LEAD_VOWELS && i + 1 < n && s[i + 1] in INIT_CONS_RTGS ->
                        consumeLeadVowel(s, i, out)
                    ch in INIT_CONS_RTGS -> consumeInitCons(s, i, out)
                    ch in VOWEL_MARKS_RTGS -> {
                        out += VOWEL_MARKS_RTGS.getValue(ch)
                        i + 1
                    }
                    ch.code < 128 -> {
                        out += ch.lowercaseChar().toString()
                        i + 1
                    }
                    else -> i + 1
                }
        }
        return out.joinToString("").ifEmpty { word }
    }

    private fun consumeLeadVowel(s: String, start: Int, out: MutableList<String>): Int {
        val n = s.length
        val lv = s[start]
        val c1 = s[start + 1]
        var init: String
        var i: Int
        if (c1 == 'ห' && start + 2 < n && s[start + 2] in SONORANTS) {
            init = INIT_CONS_RTGS.getValue(s[start + 2])
            i = start + 3
        } else {
            init = INIT_CONS_RTGS.getValue(c1)
            i = start + 2
            if (i < n && s[i] in CLUSTER_MEDIALS && c1 in CLUSTER_INITIALS) {
                init += INIT_CONS_RTGS.getValue(s[i])
                i += 1
            }
        }
        return appendLeadVowelFrame(s, lv, init, i, out)
    }

    private fun appendLeadVowelFrame(
        s: String,
        lv: Char,
        init: String,
        start: Int,
        out: MutableList<String>,
    ): Int {
        val n = s.length
        var i = start
        when {
            lv == 'เ' && i + 1 < n && s[i] == 'ี' && s[i + 1] == 'ย' -> {
                out += "${init}ia"
                i += 2
            }
            lv == 'เ' && i + 1 < n && (s[i] == 'ื' || s[i] == 'ึ') && s[i + 1] == 'อ' -> {
                out += "${init}uea"
                i += 2
            }
            lv == 'เ' && i < n && s[i] == 'า' -> {
                out += "${init}ao"
                i += 1
            }
            lv == 'เ' && i < n && (s[i] == 'ิ' || s[i] == 'อ') -> {
                out += "${init}oe"
                i += 1
            }
            else -> {
                out += init + VOWEL_MARKS_RTGS.getValue(lv)
                if (i < n && s[i] == 'ะ') i += 1
            }
        }
        return i
    }

    private fun consumeInitCons(s: String, start: Int, out: MutableList<String>): Int {
        val n = s.length
        val ch = s[start]
        val init: String
        var i: Int
        if (ch == 'ห' && start + 1 < n && s[start + 1] in SONORANTS) {
            init = INIT_CONS_RTGS.getValue(s[start + 1])
            i = start + 2
        } else {
            init = INIT_CONS_RTGS.getValue(ch)
            i = start + 1
        }
        if (i + 1 < n && s[i] == 'ร' && s[i + 1] == 'ร') {
            out += "${init}an"
            return i + 2
        }
        val afterNucleus = consumeInitNucleus(s, init, i, out)
        if (afterNucleus < 0) return -afterNucleus
        return consumeOptionalCoda(s, afterNucleus, out)
    }

    private fun consumeInitNucleus(
        s: String,
        init: String,
        start: Int,
        out: MutableList<String>,
    ): Int {
        val n = s.length
        var i = start
        when {
            i < n && s[i] in VOWEL_MARKS_RTGS -> {
                val vm = s[i]
                i += 1
                if (vm == 'ั' && i < n && s[i] == 'ว') {
                    out += "${init}ua"
                    i += 1
                } else {
                    val vStr = VOWEL_MARKS_RTGS.getValue(vm)
                    if (vm == 'ื' && i < n && s[i] == 'อ') i += 1
                    out += init + vStr
                }
            }
            i < n && s[i] == 'อ' && (i + 1 == n || s[i + 1] in FINAL_CONS_RTGS) -> {
                out += "${init}o"
                i += 1
            }
            i + 1 < n && s[i] == 'ว' && s[i + 1] in FINAL_CONS_RTGS -> {
                out += init + "ua" + FINAL_CONS_RTGS.getValue(s[i + 1])
                return -(i + 2)
            }
            else -> {
                if (
                    i < n &&
                        s[i] in FINAL_CONS_RTGS &&
                        (i + 1 == n || (s[i + 1] !in VOWEL_MARKS_RTGS && s[i + 1] !in LEAD_VOWELS))
                ) {
                    out += init + "o" + FINAL_CONS_RTGS.getValue(s[i])
                    return -(i + 1)
                }
                out += if (init.isEmpty()) "o" else "${init}a"
            }
        }
        return i
    }

    private fun consumeOptionalCoda(s: String, start: Int, out: MutableList<String>): Int {
        val n = s.length
        if (start >= n || s[start] !in FINAL_CONS_RTGS) return start
        val nxtHasV =
            (start + 1 < n) &&
                (s[start + 1] in VOWEL_MARKS_RTGS || (s[start + 1] == 'อ' && start + 2 < n))
        if (nxtHasV) return start
        val coda = FINAL_CONS_RTGS.getValue(s[start])
        if (out.isNotEmpty() && !(out.last().endsWith("ai") && coda == "i")) {
            out[out.lastIndex] = out.last() + coda
        }
        return start + 1
    }

    val CLOSED_TH: Map<String, ThClosedSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
            ครับ|part|khrap|polite particle (male)|polite_m|th:polite:khrap_kha
            ค่ะ|part|kha|polite particle (fem. statement)|polite_f_decl|th:polite:khrap_kha
            คะ|part|kha|polite particle (fem. Q / นะคะ)|polite_f_q|th:polite:khrap_kha
            นะครับ|part|nakhrap|gentle polite tag (male)|polite_m|th:polite:khrap_kha
            นะคะ|part|nakha|gentle polite tag (female)|polite_f|th:polite:khrap_kha
            นะ|part|na|softener (‘okay? / kindly’)|sfp|th:sfp:na_cha_loei
            จ้า|part|cha|warm cheerful particle|sfp|th:sfp:na_cha_loei
            จ้ะ|part|cha|warm friendly particle|sfp|th:sfp:na_cha_loei
            สิ|part|si|emphatic nudge (‘do / sure!’)|sfp|th:sfp:na_cha_loei
            เถอะ|part|thoe|hortative (‘let’s! / come on’)|sfp|th:sfp:na_cha_loei
            เลย|adv|loei|at all / right away / totally|intens|th:sfp:na_cha_loei
            หรอก|part|rok|reassuring counter-expectation|sfp|th:sfp:na_cha_loei
            ผม|pron|phom|I / me (male polite)|1sg_m|th:pron:register
            ฉัน|pron|chan|I / me (female / general)|1sg_f|th:pron:register
            ดิฉัน|pron|dichan|I / me (female formal)|1sg_f_form|th:pron:register
            คุณ|pron|khun|you (polite) / Mr.·Ms.|2_polite|th:pron:register
            เรา|pron|rao|we / us (or casual I)|1pl|th:pron:register
            เขา|pron|khao|he / she / they|3|th:pron:register
            พวกเขา|pron|phuakkhao|they / them|3pl|th:pron:register
            เค้า|pron|khao|he/she · cute I (spoken)|colloq|th:pron:register
            เธอ|pron|thoe|you (peer) / she|2_3|th:pron:register
            กำลัง|aux|kamlang|currently ~ing|prog|th:aspect:kamlang_yu
            อยู่|verb|yu|is at / ongoing (~ing)|loc_prog|th:aspect:kamlang_yu
            จะ|aux|cha|will / going to|fut_irr|th:aspect:cha
            เคย|aux|khoei|have ever (experiential)|exp|th:aspect:laeo_khoei
            เพิ่ง|aux|phoeng|just moments ago|recent|th:aspect:laeo_khoei
            แล้ว|aux|laeo|already / now / and then|pfv|th:aspect:laeo_khoei
            ยัง|aux|yang|still / yet|aspect|th:aspect:laeo_khoei
            ไม่|part|mai|not / no|neg|th:neg:mai_ya
            ไม่ใช่|aux|maichai|is not (noun negator)|neg_cop|th:neg:mai_ya
            ใช่|aux|chai|yes / right / is|cop_affirm|th:neg:mai_ya
            อย่า|part|ya|don’t! (prohibitive)|prohib|th:neg:mai_ya
            ไหม|part|mai|yes/no question?|q_sfp|th:q:mai_rue_yang
            มั้ย|part|mai|yes/no Q? (spoken ไหม)|q_sfp|th:q:mai_rue_yang
            เหรอ|part|roe|really? / is that so?|q_sfp|th:q:mai_rue_yang
            หรือ|conj|rue|or / yes-no Q?|coord_q|th:q:mai_rue_yang
            หรือยัง|part|rueyang|…or not yet?|q_pfv|th:q:mai_rue_yang
            อะไร|pron|arai|what?|interrog|th:q:mai_rue_yang
            ใคร|pron|khrai|who?|interrog|th:q:mai_rue_yang
            ที่ไหน|pron|thinai|where?|interrog|th:q:mai_rue_yang
            เมื่อไหร่|adv|muearai|when?|interrog|th:q:mai_rue_yang
            ทำไม|adv|thammai|why?|interrog|th:q:mai_rue_yang
            ยังไง|adv|yangngai|how? (spoken)|interrog|th:q:mai_rue_yang
            อย่างไร|adv|yangrai|how? (standard)|interrog|th:q:mai_rue_yang
            เท่าไหร่|pron|thaorai|how much?|interrog|th:q:mai_rue_yang
            เท่าไร|pron|thaorai|how much?|interrog|th:q:mai_rue_yang
            ได้|aux|dai|can / got to / okay|modal|th:modal:dai_tong
            ต้อง|aux|tong|must / have to|modal|th:modal:dai_tong
            ควร|aux|khuan|should / ought to|modal|th:modal:dai_tong
            อยาก|aux|yak|want to|desire|th:modal:dai_tong
            เป็น|aux|pen|be (role) / know how to|copula|th:copula:pen_khue_mi
            คือ|aux|khue|is / namely (definition)|copula|th:copula:pen_khue_mi
            มี|verb|mi|have / there is|exist|th:copula:pen_khue_mi
            ถูก|aux|thuk|passive marker / right / cheap|passive|th:voice:thuk_don
            โดน|aux|don|passive (‘got hit with’)|passive_colloq|th:voice:thuk_don
            ไป|part|pai|go / away (directional)|dir_away|th:serial:pai_ma_hai
            มา|part|ma|come / toward (directional)|dir_here|th:serial:pai_ma_hai
            ให้|verb|hai|give / for / let (causative)|ben_caus|th:serial:pai_ma_hai
            ที่|det|thi|that/who · at · -th|rel_loc|th:syntax:thi_khong
            ของ|prep|khong|of / belonging to|poss|th:syntax:thi_khong
            ใน|prep|nai|in / inside|loc|th:prep:core
            บน|prep|bon|on / above|loc|th:prep:core
            จาก|prep|chak|from|abl|th:prep:core
            กับ|prep|kap|with|com|th:prep:core
            เพื่อ|prep|phuea|for / in order to|purp|th:prep:core
            สำหรับ|prep|samrap|for (recipient)|ben|th:prep:core
            โดย|prep|doi|by (agent / means)|agent|th:prep:core
            ถึง|prep|thueng|to / reach / about|dir|th:prep:core
            ก็|adv|ko|then / also / well|linker|th:conj:ko_lae
            และ|conj|lae|and|coord|th:conj:ko_lae
            แต่|conj|tae|but|coord|th:conj:ko_lae
            เพราะ|conj_sub|phro|because|cause|th:conj:ko_lae
            ถ้า|conj_sub|tha|if|cond|th:conj:ko_lae
            ว่า|prep|wa|that (complementizer) / say|comp|th:conj:ko_lae
            แม้|prep|mae|even though / although|conc|th:conj:ko_lae
            มาก|adv|mak|very / much|deg|th:adv:degree
            จัง|adv|chang|so very ~! (colloquial)|deg|th:adv:degree
            กว่า|adv|kwa|more than / -er|comp|th:adv:degree
            ที่สุด|adv|thisut|most / -est|super|th:adv:degree
            เกินไป|adv|koenpai|too (excessive)|deg|th:adv:degree
            หน่อย|part|noi|a little / please (softener)|req|th:req:chuai_noi
            กรุณา|adv|karuna|please / kindly (formal)|polite|th:req:chuai_noi
            นี้|det|ni|this|dem_prox|th:cl:core
            นั้น|det|nan|that|dem_med|th:cl:core
            โน้น|det|non|that over there|dem_dist|th:cl:core
            ทุก|det|thuk|every / each|quant|th:cl:core
            หลาย|det|lai|many / several|quant|th:cl:core
            บาง|det|bang|some|quant|th:cl:core
            ซึ่ง|det|sueng|which / who (formal rel.)|rel|th:syntax:thi_khong
            เมื่อ|prep|muea|when / at (past time)|temp|th:prep:core
            ด้วย|prep|duai|with / by / also|ins|th:prep:core
            ต่อ|prep|to|toward / per / continue|prep|th:prep:core
            หนึ่ง|num|nueng|one (1)|cardinal|th:pos:adv_num
            สอง|num|song|two (2)|cardinal|th:pos:adv_num
            สาม|num|sam|three (3)|cardinal|th:pos:adv_num
            สี่|num|si|four (4)|cardinal|th:pos:adv_num
            ห้า|num|ha|five (5)|cardinal|th:pos:adv_num
            หก|num|hok|six (6)|cardinal|th:pos:adv_num
            เจ็ด|num|chet|seven (7)|cardinal|th:pos:adv_num
            แปด|num|paet|eight (8)|cardinal|th:pos:adv_num
            เก้า|num|kao|nine (9)|cardinal|th:pos:adv_num
            สิบ|num|sip|ten (10)|cardinal|th:pos:adv_num
            ยี่สิบ|num|yisip|twenty (20)|cardinal|th:pos:adv_num
            ร้อย|num|roi|hundred (100)|cardinal|th:pos:adv_num
            พัน|num|phan|thousand (1,000)|cardinal|th:pos:adv_num
            หมื่น|num|muen|ten thousand (10,000)|cardinal|th:pos:adv_num
            แสน|num|saen|hundred thousand|cardinal|th:pos:adv_num
            ล้าน|num|lan|million|cardinal|th:pos:adv_num
            ๆ|part|mai yamok|repeat previous word (2×)|redup|th:part:yamok
            """
            )
            .associate { c -> c[0] to ThClosedSpec(c[1], c[2], c[3], c[4], c[5]) }

    val CLASSIFIERS_TH: Map<String, ThClassifierSpec> =
        V2GrammarPackEngine.parseTableRows(
                """
            คน|khon|people / human classifier
            ตัว|tua|animals / clothes / furniture / letters classifier
            อัน|an|general small object classifier
            เล่ม|lem|books / notebooks / knives / carts classifier
            ใบ|bai|leaves / cups / tickets / bags / hats classifier
            คัน|khan|vehicles / umbrellas / spoons classifier
            หลัง|lang|houses / buildings / roofs classifier
            เครื่อง|khrueang|machines / electronics / engines classifier
            แก้ว|kaeo|glasses / cups of drink classifier
            จาน|chan|plates / dishes of food classifier
            ขวด|khuat|bottles classifier
            ชิ้น|chin|pieces / slices classifier
            แห่ง|haeng|places / institutions classifier
            ครั้ง|khrang|times / occasions counter
            """
            )
            .associate { c -> c[0] to ThClassifierSpec(c[1], c[2]) }

    val NUMERALS_TH: Set<String> =
        setOf(
            "หนึ่ง",
            "สอง",
            "สาม",
            "สี่",
            "ห้า",
            "หก",
            "เจ็ด",
            "แปด",
            "เก้า",
            "สิบ",
            "เอ็ด",
            "ยี่สิบ",
            "ร้อย",
            "พัน",
            "หมื่น",
            "แสน",
            "ล้าน",
            "กี่",
            "หลาย",
            "บาง",
        )
}
