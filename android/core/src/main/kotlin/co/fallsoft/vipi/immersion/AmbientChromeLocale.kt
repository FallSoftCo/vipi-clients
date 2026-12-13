package co.fallsoft.vipi.immersion

import java.util.Locale

/**
 * Pure JVM lookup tables for target-language ambient chrome (Deep-mode composer placeholder and
 * JVM-safe relative day labels fallback when Android ICU is unavailable in unit-test stubs).
 */
object AmbientChromeLocale {
    private val messageHintsByLanguage: Map<String, String> =
        mapOf(
            "af" to "Boodskap",
            "ar" to "رسالة",
            "az" to "Mesaj",
            "be" to "Паведамленне",
            "bg" to "Съобщение",
            "bn" to "বার্তা",
            "bs" to "Poruka",
            "ca" to "Missatge",
            "cs" to "Zpráva",
            "cy" to "Neges",
            "da" to "Besked",
            "de" to "Nachricht",
            "el" to "Μήνυμα",
            "en" to "Message",
            "eo" to "Mesaĝo",
            "es" to "Mensaje",
            "et" to "Sõnum",
            "eu" to "Mezua",
            "fa" to "پیام",
            "fi" to "Viesti",
            "fr" to "Message",
            "ga" to "Teachtaireacht",
            "gl" to "Mensaxe",
            "gu" to "સંદેશ",
            "he" to "הודעה",
            "hi" to "संदेश",
            "hr" to "Poruka",
            "ht" to "Mesaj",
            "hu" to "Üzenet",
            "id" to "Pesan",
            "is" to "Skilaboð",
            "it" to "Messaggio",
            "ja" to "メッセージ",
            "ka" to "შეტყობინება",
            "kn" to "ಸಂದೇಶ",
            "ko" to "메시지",
            "lt" to "Žinutė",
            "lv" to "Ziņa",
            "mk" to "Порака",
            "ml" to "സന്ദേശം",
            "mr" to "संदेश",
            "ms" to "Mesej",
            "mt" to "Messaġġ",
            "nl" to "Bericht",
            "no" to "Melding",
            "pl" to "Wiadomość",
            "pt" to "Mensagem",
            "ro" to "Mesaj",
            "ru" to "Сообщение",
            "sk" to "Správa",
            "sl" to "Sporočilo",
            "sq" to "Mesazh",
            "sr" to "Порука",
            "sv" to "Meddelande",
            "sw" to "Ujumbe",
            "ta" to "செய்தி",
            "te" to "సందేశం",
            "th" to "ข้อความ",
            "tl" to "Mensahe",
            "tr" to "Mesaj",
            "ug" to "ئۇچۇر",
            "uk" to "Повідомлення",
            "ur" to "پیغام",
            "vi" to "Tin nhắn",
            "zh" to "消息",
        )

    private val traditionalChineseTags = setOf("zh-tw", "zh-hk", "zh-mo", "zh-hant")

    private val relativeDayLabelsByLanguage: Map<String, Pair<String, String>> =
        mapOf(
            "ar" to ("اليوم" to "أمس"),
            "de" to ("Heute" to "Gestern"),
            "en" to ("Today" to "Yesterday"),
            "es" to ("Hoy" to "Ayer"),
            "fr" to ("Aujourd’hui" to "Hier"),
            "hi" to ("आज" to "कल"),
            "it" to ("Oggi" to "Ieri"),
            "ja" to ("今日" to "昨日"),
            "ko" to ("오늘" to "어제"),
            "nl" to ("Vandaag" to "Gisteren"),
            "pl" to ("Dzisiaj" to "Wczoraj"),
            "pt" to ("Hoje" to "Ontem"),
            "ru" to ("Сегодня" to "Вчера"),
            "sv" to ("I dag" to "I går"),
            "sw" to ("Leo" to "Jana"),
            "tr" to ("Bugün" to "Dün"),
            "uk" to ("Сьогодні" to "Учора"),
            "vi" to ("Hôm nay" to "Hôm qua"),
            "zh" to ("今天" to "昨天"),
        )

    /**
     * Returns the curated native `"Message"` composer placeholder for [targetLanguage], or `null`
     * when unmapped so callers can fall back cleanly to `R.string.message_hint`.
     */
    fun composerPlaceholder(targetLanguage: String?): String? {
        val raw = targetLanguage?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val lower = raw.lowercase(Locale.ROOT).replace('_', '-')
        if (lower in traditionalChineseTags || lower.startsWith("zh-hant-")) {
            return "訊息"
        }
        val canonical = canonicalLanguageTag(raw)
        return messageHintsByLanguage[canonical]
    }

    /**
     * Resolves the composer placeholder for [targetLanguage], applying it only in Deep mode
     * ([isDeepMode] == `true`) and otherwise returning [fallback].
     */
    fun resolveComposerPlaceholder(
        targetLanguage: String?,
        isDeepMode: Boolean,
        fallback: String,
    ): String {
        if (!isDeepMode) return fallback
        return composerPlaceholder(targetLanguage) ?: fallback
    }

    /**
     * Fallback relative day label (`Today` / `Yesterday`) used only when Android's ICU
     * `RelativeDateTimeFormatter` is unavailable (e.g., host JVM unit tests).
     */
    fun fallbackRelativeDayLabel(languageTag: String, daysAgo: Long): String? {
        val canonical = canonicalLanguageTag(languageTag)
        val pair = relativeDayLabelsByLanguage[canonical] ?: return null
        return when (daysAgo) {
            0L -> pair.first
            1L -> pair.second
            else -> null
        }
    }
}
