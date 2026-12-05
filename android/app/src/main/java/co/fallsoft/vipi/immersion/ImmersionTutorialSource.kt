package co.fallsoft.vipi.immersion

/**
 * Authored source-language UI inputs; never model outputs or lookup translations. Generated from
 * data/tutorial/source-messages.json. Linguistic review pending.
 */
internal object ImmersionTutorialSource {
    val messages =
        mapOf(
            "en" to "Coffee tomorrow?",
            "es" to "¿Café mañana?",
            "fr" to "Café demain ?",
            "de" to "Morgen Kaffee?",
            "it" to "Caffè domani?",
            "pt" to "Café amanhã?",
            "ja" to "明日、コーヒーでも？",
            "ko" to "내일 커피 마실까요?",
            "zh" to "明天喝咖啡吗？",
            "ar" to "قهوة غدًا؟",
            "sw" to "Kahawa kesho?",
            "af" to "Koffie môre?",
            "be" to "Кава заўтра?",
            "bg" to "Кафе утре?",
            "bn" to "আগামীকাল কফি খাবেন?",
            "ca" to "Cafè demà?",
            "cs" to "Zítra káva?",
            "cy" to "Coffi yfory?",
            "da" to "Kaffe i morgen?",
            "el" to "Καφέ αύριο;",
            "eo" to "Kafon morgaŭ?",
            "et" to "Homme kohvile?",
            "fa" to "فردا قهوه بخوریم؟",
            "fi" to "Huomenna kahville?",
            "ga" to "Caife amárach?",
            "gl" to "Café mañá?",
            "gu" to "કાલે કોફી પીશું?",
            "he" to "קפה מחר?",
            "hi" to "कल कॉफ़ी पिएँ?",
            "hr" to "Kava sutra?",
            "ht" to "Kafe demen?",
            "hu" to "Holnap kávé?",
            "id" to "Minum kopi besok?",
            "is" to "Kaffi á morgun?",
            "ka" to "ხვალ ყავა დავლიოთ?",
            "kn" to "ನಾಳೆ ಕಾಫಿ ಕುಡಿಯೋಣವೇ?",
            "lt" to "Rytoj kavos?",
            "lv" to "Rīt uz kafiju?",
            "mk" to "Кафе утре?",
            "mr" to "उद्या कॉफी पिऊया?",
            "ms" to "Minum kopi esok?",
            "mt" to "Kafè għada?",
            "nl" to "Morgen koffie?",
            "no" to "Kaffe i morgen?",
            "pl" to "Jutro kawa?",
            "ro" to "O cafea mâine?",
            "ru" to "Кофе завтра?",
            "sk" to "Zajtra káva?",
            "sl" to "Jutri kava?",
            "sq" to "Kafe nesër?",
            "sv" to "Kaffe i morgon?",
            "ta" to "நாளை காபி குடிக்கலாமா?",
            "te" to "రేపు కాఫీ తాగుదామా?",
            "th" to "พรุ่งนี้ดื่มกาแฟกันไหม",
            "tl" to "Kape bukas?",
            "tr" to "Yarın kahve içelim mi?",
            "uk" to "Кава завтра?",
            "ur" to "کل کافی پیئیں؟",
            "vi" to "Mai uống cà phê nhé?",
        )

    fun text(source: String): String = messages.getValue(source)

    fun messageID(source: String, target: String) = "immersion-tutorial-v2-$source-$target"
}
