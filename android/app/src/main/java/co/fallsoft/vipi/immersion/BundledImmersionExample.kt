package co.fallsoft.vipi.immersion

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ConversationMessageRow
import co.fallsoft.vipi.speech.SpeechPlayback
import co.fallsoft.vipi.speech.SpeechState
import co.fallsoft.vipi.ui.vipiPalette
import org.json.JSONObject

internal data class OnboardingExchangeLine(
    val text: String,
    val highlight: String,
    val reply: String,
)

/**
 * Vivid, natural friend-texting exchange used in Onboarding Step 3 so Deep Immersion +
 * Hold-to-Peek + Shallow mode feel immediately warm and realistic instead of textbook cafe drills.
 */
internal object OnboardingFriendExchange {
    private val entries: Map<String, OnboardingExchangeLine> =
        mapOf(
            "en" to
                OnboardingExchangeLine(
                    text =
                        "Wait — did you actually make it onto the last train? Tell me everything when you get home, I saved you some warm dinner.",
                    highlight = "last train",
                    reply = "Barely made it! Still catching my breath — see you in ten minutes.",
                ),
            "es" to
                OnboardingExchangeLine(
                    text =
                        "Espera, ¿de verdad alcanzaste el último tren? Cuéntamelo todo cuando llegues a casa, te guardé cena caliente.",
                    highlight = "último tren",
                    reply = "¡Por los pelos! Todavía recupero el aliento, te veo en diez minutos.",
                ),
            "fr" to
                OnboardingExchangeLine(
                    text =
                        "Attends — t'as vraiment réussi à attraper le dernier train ? Raconte-moi tout quand tu rentres, je t'ai gardé un dîner bien chaud.",
                    highlight = "dernier train",
                    reply =
                        "De justesse ! Je reprends encore mon souffle, j'arrive dans dix minutes.",
                ),
            "de" to
                OnboardingExchangeLine(
                    text =
                        "Warte — hast du den letzten Zug wirklich noch erwischt? Erzähl mir alles, wenn du zu Hause bist, ich habe dir warmes Essen aufgehoben.",
                    highlight = "letzten Zug",
                    reply = "Gerade noch! Ich schnappe noch nach Luft — bis in zehn Minuten.",
                ),
            "it" to
                OnboardingExchangeLine(
                    text =
                        "Aspetta — sei davvero riuscito a prendere l'ultimo treno? Raccontami tutto quando torni a casa, ti ho tenuto la cena calda.",
                    highlight = "ultimo treno",
                    reply = "Per un soffio! Sto ancora riprendendo fiato, arrivo tra dieci minuti.",
                ),
            "pt" to
                OnboardingExchangeLine(
                    text =
                        "Espera — você conseguiu mesmo pegar o último trem? Me conta tudo quando chegar em casa, guardei um jantar quentinho para você.",
                    highlight = "último trem",
                    reply = "Por um triz! Ainda recuperando o fôlego — te vejo em dez minutos.",
                ),
            "ja" to
                OnboardingExchangeLine(
                    text = "ねえ、本当に終電に間に合ったの？家に帰ったら全部聞かせてね。温かいご飯取っておいたよ。",
                    highlight = "終電",
                    reply = "ギリギリセーフ！まだ息が上がってるけど、あと10分で着くよ。",
                ),
            "ko" to
                OnboardingExchangeLine(
                    text = "잠깐 — 정말 막차 탔어? 집에 오면 다 말해줘, 따뜻한 저녁 남겨 뒀어.",
                    highlight = "막차",
                    reply = "간신히 탔어! 아직 숨이 차 — 10분 뒤에 봐.",
                ),
            "zh" to
                OnboardingExchangeLine(
                    text = "等等——你真的赶上末班车了吗？回家后跟我说说，我给你留了热饭。",
                    highlight = "末班车",
                    reply = "险些没赶上！还在喘气呢——十分钟后见。",
                ),
            "ar" to
                OnboardingExchangeLine(
                    text =
                        "انتظر — هل لحقت حقًا بآخر قطار؟ احكِ لي كل شيء عندما تصل إلى البيت، لقد أبقيت لك عشاءً دافئًا.",
                    highlight = "آخر قطار",
                    reply = "بصعوبة! ما زلت ألتقط أنفاسي — أراك بعد عشر دقائق.",
                ),
            "sw" to
                OnboardingExchangeLine(
                    text =
                        "Subiri — je, uliiwahi kweli treni ya mwisho? Niambie yote ukifika nyumbani, nimekuwekea chakula cha jioni cha moto.",
                    highlight = "treni ya mwisho",
                    reply =
                        "Niliiwahi kwa chupuchupu! Bado napumua kwa kasi — tuonane baada ya dakika kumi.",
                ),
            "ru" to
                OnboardingExchangeLine(
                    text =
                        "Подожди — ты правда успел на последний поезд? Расскажи всё, когда придёшь домой, я оставил тебе тёплый ужин.",
                    highlight = "последний поезд",
                    reply = "Едва успел! Ещё отдышаться не могу — буду через десять минут.",
                ),
            "hi" to
                OnboardingExchangeLine(
                    text =
                        "रुको — क्या तुम सच में आखिरी ट्रेन पकड़ पाए? घर पहुँचकर सब बताना, मैंने तुम्हारे लिए गरम खाना रखा है।",
                    highlight = "आखिरी ट्रेन",
                    reply = "बड़ी मुश्किल से पकड़ी! अभी साँस फूल रही है — दस मिनट में मिलता हूँ।",
                ),
            "nl" to
                OnboardingExchangeLine(
                    text =
                        "Wacht — heb je de laatste trein echt gehaald? Vertel me alles als je thuis bent, ik heb warm eten voor je bewaard.",
                    highlight = "laatste trein",
                    reply = "Op het nippertje! Ik kom nog even op adem — tot over tien minuten.",
                ),
            "tr" to
                OnboardingExchangeLine(
                    text =
                        "Bekle — son trene gerçekten yetiştin mi? Eve gelince her şeyi anlat, sana sıcak yemek ayırdım.",
                    highlight = "son trene",
                    reply = "Ucu ucuna yetiştim! Hâlâ nefes nefeseyim — on dakikaya görüşürüz.",
                ),
            "pl" to
                OnboardingExchangeLine(
                    text =
                        "Czekaj — naprawdę zdążyłeś na ostatni pociąg? Opowiedz mi wszystko, jak wrócisz do domu, zostawiłem ci ciepłą kolację.",
                    highlight = "ostatni pociąg",
                    reply = "Ledwo zdążyłem! Wciąż łapię oddech — widzę cię za dziesięć minut.",
                ),
            "vi" to
                OnboardingExchangeLine(
                    text =
                        "Khoan đã — cậu thực sự kịp chuyến tàu cuối à? Về nhà kể hết cho tớ nghe nhé, tớ có để phần cơm nóng cho cậu.",
                    highlight = "chuyến tàu cuối",
                    reply = "Suýt nữa thì lỡ! Tớ vẫn đang thở dốc — mười phút nữa gặp nhé.",
                ),
            "id" to
                OnboardingExchangeLine(
                    text =
                        "Tunggu — kamu benar-benar keburu naik kereta terakhir? Ceritakan semuanya pas sampai rumah ya, aku sisain makan malam hangat buat kamu.",
                    highlight = "kereta terakhir",
                    reply =
                        "Nyaris nggak keburu! Masih ngos-ngosan nih — sampai ketemu sepuluh menit lagi.",
                ),
            "sv" to
                OnboardingExchangeLine(
                    text =
                        "Vänta — hann du verkligen med sista tåget? Berätta allt när du kommer hem, jag sparade varm middag åt dig.",
                    highlight = "sista tåget",
                    reply = "Med nöd och näppe! Hämtar fortfarande andan — ses om tio minuter.",
                ),
            "no" to
                OnboardingExchangeLine(
                    text =
                        "Vent — rakk du faktisk det siste toget? Fortell meg alt når du kommer hjem, jeg satte av varm middag til deg.",
                    highlight = "siste toget",
                    reply = "Så vidt! Puster fortsatt tungt — sees om ti minutter.",
                ),
            "th" to
                OnboardingExchangeLine(
                    text =
                        "เดี๋ยวก่อน — นายทันรถไฟขบวนสุดท้ายจริงเหรอ? ถึงบ้านแล้วเล่าให้ฟังให้หมดเลยนะ ฉันเก็บกับข้าวอุ่นๆ ไว้ให้แล้ว",
                    highlight = "รถไฟขบวนสุดท้าย",
                    reply = "ทันแบบหวุดหวิดเลย! ยังหอบอยู่เลย — อีกสิบนาทีเจอกันนะ",
                ),
        )

    private fun canonical(code: String): String {
        val base = code.lowercase().substringBefore('-').substringBefore('_')
        return if (base == "nb" || base == "nn") "no" else base
    }

    fun lineFor(code: String): OnboardingExchangeLine? = entries[canonical(code)]

    fun replyFor(code: String): String = lineFor(code)?.reply ?: entries.getValue("en").reply
}

/** Exact authored slots belong only to this lesson. Personal messages use ML Kit. */
internal class CoffeeLesson(context: Context) {
    private val languages =
        context.assets.open("tutorial/coffee-lesson.json").bufferedReader().use {
            JSONObject(it.readText()).getJSONObject("languages")
        }

    fun face(source: String, target: String, mode: ImmersionMode): FullMessageTranslation {
        val richFrom = OnboardingFriendExchange.lineFor(source)
        val richTo = OnboardingFriendExchange.lineFor(target)
        if (richFrom != null && richTo != null) {
            if (mode == ImmersionMode.FULL_MESSAGES) {
                return FullMessageTranslation(
                    richFrom.text,
                    richTo.text,
                    richFrom.text,
                    source,
                    target,
                    source,
                    mode = mode,
                )
            }
            val start = richFrom.text.indexOf(richFrom.highlight)
            if (start >= 0) {
                val words =
                    listOf(
                        WordReplacement(
                            start,
                            richFrom.highlight.length,
                            richFrom.highlight,
                            richTo.highlight,
                        )
                    )
                return FullMessageTranslation(
                    richFrom.text,
                    WordReplacement.compose(richFrom.text, words, false),
                    richFrom.text,
                    source,
                    target,
                    source,
                    words = words,
                    mode = mode,
                )
            }
        }
        val from = languages.getJSONObject(source)
        val to = languages.getJSONObject(target)
        val original = from.getString("text")
        if (mode == ImmersionMode.FULL_MESSAGES)
            return FullMessageTranslation(
                original,
                to.getString("text"),
                original,
                source,
                target,
                source,
                mode = mode,
            )
        val slot =
            if (from.getString("coffee").equals(to.getString("coffee"), ignoreCase = true))
                "tomorrow"
            else "coffee"
        val sourceWord = from.getString(slot)
        val replacement =
            WordReplacement(
                original.indexOf(sourceWord),
                sourceWord.length,
                sourceWord,
                to.getString(slot),
            )
        val words = listOf(replacement)
        return FullMessageTranslation(
            original,
            WordReplacement.compose(original, words, false),
            original,
            source,
            target,
            source,
            words = words,
            mode = mode,
        )
    }
}

@Composable
internal fun rememberCoffeeFace(
    source: String,
    target: String,
    mode: ImmersionMode,
): FullMessageTranslation {
    val context = LocalContext.current.applicationContext
    val lesson = remember(context) { CoffeeLesson(context) }
    return remember(lesson, source, target, mode) { lesson.face(source, target, mode) }
}

internal fun shouldShowOnboardingSpeechHelp(
    showOnlyAfterTap: Boolean,
    userRequestedPlayback: Boolean,
): Boolean = !showOnlyAfterTap || userRequestedPlayback

@Composable
internal fun BundledImmersionExample(
    source: String,
    target: String,
    mode: ImmersionMode,
    downloadsEnabled: Boolean = true,
    gestures: FullMessageGestures? = null,
    showSpeechHelpOnlyAfterTap: Boolean = false,
    minimalDemo: Boolean = false,
) {
    val face = rememberCoffeeFace(source, target, mode)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val localGestures = remember(face) { FullMessageGestures() }
    val activeGestures = gestures ?: localGestures
    LaunchedEffect(activeGestures, mode) {
        activeGestures.mode = mode
        activeGestures.held = false
        activeGestures.accessibilityMeaning = false
    }
    val speech =
        remember(target, downloadsEnabled) {
            SpeechPlayback(
                context,
                target,
                scope,
                autoDownloadNeuralVoice = downloadsEnabled,
                allowCellularNeuralVoice = false,
            )
        }
    val warmup = remember(target) { mapOf(target to "1") }
    RememberNeuralVoiceHotReload(target, speech, warmup)
    LaunchedEffect(speech) { speech.prepare(warmup) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        speech.stop()
        activeGestures.endTouchHold()
    }
    DisposableEffect(speech) { onDispose { speech.close() } }
    val sampleId = "bundled-friend-exchange-$source-$target-${mode.name}"
    DisposableEffect(activeGestures, sampleId) {
        activeGestures.translated(sampleId, true)
        activeGestures.visible(sampleId, true)
        onDispose {
            activeGestures.translated(sampleId, false)
            activeGestures.visible(sampleId, false)
            activeGestures.remove(sampleId)
        }
    }
    var userRequestedPlayback by remember(source, target, mode) { mutableStateOf(false) }
    val canPlay =
        speech.state in setOf(SpeechState.READY, SpeechState.PLAYING, SpeechState.RENDERING)
    fun play() {
        userRequestedPlayback = true
        if (speech.state in setOf(SpeechState.READY, SpeechState.PLAYING, SpeechState.RENDERING)) {
            speech.showMutedVolumeControl()
            speech.toggleTranslation(sampleId, face)
        }
    }
    Column(
        modifier = if (gestures == null) Modifier.fullMessageGestures(activeGestures) else Modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (!minimalDemo) {
            Text(
                stringResource(
                    R.string.mambo_bundled_example,
                    languageName(source),
                    languageName(target),
                ),
                style = MaterialTheme.typography.labelLarge,
            )
        }
        val listen = stringResource(R.string.mambo_listen_heading)
        val hasRichExchange =
            remember(source, target) {
                OnboardingFriendExchange.lineFor(source) != null &&
                    OnboardingFriendExchange.lineFor(target) != null
            }
        val showTargetReply = mode == ImmersionMode.FULL_MESSAGES && !activeGestures.meaning
        val richReply =
            remember(source, target, hasRichExchange, showTargetReply) {
                if (!hasRichExchange) null
                else if (showTargetReply) {
                    OnboardingFriendExchange.lineFor(target)?.reply?.takeIf { it.isNotBlank() }
                        ?: OnboardingFriendExchange.replyFor(source)
                } else {
                    OnboardingFriendExchange.replyFor(source)
                }
            }
        ConversationMessageRow(
            outgoing = false,
            bubbleModifier =
                Modifier.onGloballyPositioned {
                        activeGestures.register(sampleId, it.boundsInWindow(), ::play)
                    }
                    .semantics {
                        if (canPlay)
                            onClick(label = listen) {
                                play()
                                true
                            }
                    }
                    .testTag("mambo-bundled-example"),
        ) {
            val palette = vipiPalette()
            val word = face.words?.singleOrNull()
            val bodyBase = MaterialTheme.typography.bodyLarge
            val bodyStyle =
                when {
                    activeGestures.meaning ->
                        ArabicTypography.scaledTextStyle(bodyBase, face.original, source)
                    word == null ->
                        ArabicTypography.scaledTextStyle(bodyBase, face.practiceText, target)
                    else ->
                        ArabicTypography.inlineHeadroomStyle(bodyBase, face.practiceText, target)
                }
            val displayed = buildAnnotatedString {
                if (activeGestures.meaning) append(face.original)
                else if (word == null) append(face.practiceText)
                else {
                    val wordScale = ArabicTypography.opticalFontScale(word.target, target)
                    append(face.original.substring(0, word.start))
                    withStyle(
                        SpanStyle(
                            color = palette.practiceInk,
                            background = palette.practiceFill,
                            fontSize =
                                if (wordScale > ArabicTypography.STANDARD_SCALE) wordScale.em
                                else androidx.compose.ui.unit.TextUnit.Unspecified,
                        )
                    ) {
                        append(word.target)
                    }
                    append(face.original.substring(word.start + word.length))
                }
            }
            Text(displayed, Modifier.padding(16.dp), style = bodyStyle)
        }
        if (richReply != null) {
            val replyLang = if (showTargetReply) target else source
            ConversationMessageRow(outgoing = true) {
                Text(
                    text = richReply,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    style =
                        ArabicTypography.scaledTextStyle(
                            MaterialTheme.typography.bodyMedium,
                            richReply,
                            replyLang,
                        ),
                )
            }
        }
        if (minimalDemo) {
            Text(
                text = stringResource(R.string.mambo_demo_cue),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp).testTag("mambo-demo-cue"),
            )
        } else {
            BundledImmersionExampleCues(target = target, canPlay = canPlay)
            ConversationVoiceUpgradeBanner(target, speech, compact = false, downloadsEnabled)
            if (shouldShowOnboardingSpeechHelp(showSpeechHelpOnlyAfterTap, userRequestedPlayback)) {
                SpeechPreparationHelp(
                    speech.state,
                    speech.error,
                    target = target,
                    downloadsEnabled = downloadsEnabled,
                ) {
                    speech.prepare(warmup)
                }
            }
        }
    }
}

@Composable
private fun BundledImmersionExampleCues(target: String, canPlay: Boolean) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                Icons.Outlined.TouchApp,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(15.dp),
            )
            Text(
                stringResource(R.string.tutorial_hold),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (canPlay) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    Icons.AutoMirrored.Outlined.VolumeUp,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    stringResource(R.string.tutorial_tap),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (MessageSegmentation.primaryScript(target) != ScriptFamily.LATIN) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.testTag("mambo-reading-guide-cue"),
            ) {
                Icon(
                    Icons.Outlined.Translate,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    stringResource(R.string.mambo_double_tap_reading_guide),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
