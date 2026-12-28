package co.fallsoft.vipi.chat

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import co.fallsoft.vipi.immersion.FullMessageGestures
import java.util.UUID

/**
 * Progressive core gesture discovery steps anchored beneath the latest eligible foreign message
 * bubble in DM and Group chats.
 */
internal enum class GestureDiscoveryStep(val stepNumber: Int) {
    TAP_TO_HEAR(1),
    HOLD_TO_PEEK(2),
    PINCH_FOR_GRAMMAR(3),
}

/** Injectable preference backend so [GestureDiscoveryCoach] is 100% unit-testable on the JVM. */
internal interface GesturePrefsBackend {
    fun getBoolean(key: String, default: Boolean): Boolean

    fun putBoolean(key: String, value: Boolean)

    fun getInt(key: String, default: Int): Int

    fun putInt(key: String, value: Int)

    fun remove(key: String)
}

internal class SharedPrefsGestureBackend(private val prefs: SharedPreferences) :
    GesturePrefsBackend {
    override fun getBoolean(key: String, default: Boolean): Boolean = prefs.getBoolean(key, default)

    override fun putBoolean(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
    }

    override fun getInt(key: String, default: Int): Int = prefs.getInt(key, default)

    override fun putInt(key: String, value: Int) {
        prefs.edit().putInt(key, value).apply()
    }

    override fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }
}

/**
 * Persists progressive gesture discovery state and hold-to-peek disambiguation impressions in the
 * shared `"preferences"` file (matching `DeepImmersionTooltipStore` and iOS parity keys).
 */
internal object ChatGestureDiscoveryStore {
    const val PREFS_NAME = "preferences"
    const val KEY_LEARNED_TAP_TO_HEAR = "gesture-coach-v1-learned-tap-to-hear"
    const val KEY_LEARNED_HOLD_TO_PEEK = "gesture-coach-v1-learned-hold-to-reveal"
    const val KEY_LEARNED_PINCH_FOR_GRAMMAR = "gesture-coach-v1-learned-pinch-for-grammar"
    const val KEY_DISMISSED = "gesture-coach-v1-dismissed"
    const val KEY_HOLD_DISAMBIGUATION_COUNT = "gesture-coach-v1-hold-disambiguation-count"
    const val MAX_HOLD_DISAMBIGUATION_COUNT = 3

    private fun backend(context: Context): GesturePrefsBackend =
        SharedPrefsGestureBackend(
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        )

    fun isLearnedTapToHear(backend: GesturePrefsBackend): Boolean =
        backend.getBoolean(KEY_LEARNED_TAP_TO_HEAR, false)

    fun isLearnedHoldToPeek(backend: GesturePrefsBackend): Boolean =
        backend.getBoolean(KEY_LEARNED_HOLD_TO_PEEK, false)

    fun isLearnedPinchForGrammar(backend: GesturePrefsBackend): Boolean =
        backend.getBoolean(KEY_LEARNED_PINCH_FOR_GRAMMAR, false)

    fun isDismissed(backend: GesturePrefsBackend): Boolean =
        backend.getBoolean(KEY_DISMISSED, false)

    fun holdDisambiguationShownCount(backend: GesturePrefsBackend): Int =
        backend.getInt(KEY_HOLD_DISAMBIGUATION_COUNT, 0).coerceIn(0, MAX_HOLD_DISAMBIGUATION_COUNT)

    fun markLearnedTapToHear(backend: GesturePrefsBackend) {
        backend.putBoolean(KEY_LEARNED_TAP_TO_HEAR, true)
    }

    fun markLearnedHoldToPeek(backend: GesturePrefsBackend) {
        backend.putBoolean(KEY_LEARNED_HOLD_TO_PEEK, true)
    }

    fun markLearnedPinchForGrammar(backend: GesturePrefsBackend) {
        backend.putBoolean(KEY_LEARNED_PINCH_FOR_GRAMMAR, true)
    }

    fun dismiss(backend: GesturePrefsBackend) {
        backend.putBoolean(KEY_DISMISSED, true)
    }

    fun incrementHoldDisambiguationShownCount(backend: GesturePrefsBackend): Int {
        val next =
            (holdDisambiguationShownCount(backend) + 1).coerceAtMost(MAX_HOLD_DISAMBIGUATION_COUNT)
        backend.putInt(KEY_HOLD_DISAMBIGUATION_COUNT, next)
        return next
    }

    fun currentStep(backend: GesturePrefsBackend): GestureDiscoveryStep? {
        if (isDismissed(backend)) return null
        if (!isLearnedTapToHear(backend)) return GestureDiscoveryStep.TAP_TO_HEAR
        if (!isLearnedHoldToPeek(backend)) return GestureDiscoveryStep.HOLD_TO_PEEK
        if (!isLearnedPinchForGrammar(backend)) return GestureDiscoveryStep.PINCH_FOR_GRAMMAR
        return null
    }

    fun shouldShowHoldDisambiguation(backend: GesturePrefsBackend): Boolean =
        holdDisambiguationShownCount(backend) < MAX_HOLD_DISAMBIGUATION_COUNT

    fun resetAll(backend: GesturePrefsBackend) {
        backend.remove(KEY_LEARNED_TAP_TO_HEAR)
        backend.remove(KEY_LEARNED_HOLD_TO_PEEK)
        backend.remove(KEY_LEARNED_PINCH_FOR_GRAMMAR)
        backend.remove(KEY_DISMISSED)
        backend.remove(KEY_HOLD_DISAMBIGUATION_COUNT)
    }

    fun resetAll(context: Context) {
        resetAll(backend(context))
        ChatGestureDiscoveryRuntime.resetInMemoryIfInitialized()
    }

    internal fun createCoach(context: Context): GestureDiscoveryCoach =
        GestureDiscoveryCoach(backend(context))
}

/**
 * Shared in-memory runtime instance so DM and Group chats observe immediate step transitions
 * without stale snapshots while remaining backed by `"preferences"` SharedPreferences.
 */
internal object ChatGestureDiscoveryRuntime {
    @Volatile private var instance: GestureDiscoveryCoach? = null

    fun coach(context: Context): GestureDiscoveryCoach {
        instance?.let {
            return it
        }
        return synchronized(this) {
            instance ?: ChatGestureDiscoveryStore.createCoach(context).also { instance = it }
        }
    }

    fun resetInMemoryIfInitialized() {
        instance?.resetInMemoryOnly()
    }
}

/** Observable coordinator bridging [FullMessageGestures] events to [ChatGestureDiscoveryStore]. */
@Stable
internal class GestureDiscoveryCoach(private val backend: GesturePrefsBackend) {
    var learnedTapToHear by mutableStateOf(ChatGestureDiscoveryStore.isLearnedTapToHear(backend))
        private set

    var learnedHoldToPeek by mutableStateOf(ChatGestureDiscoveryStore.isLearnedHoldToPeek(backend))
        private set

    var learnedPinchForGrammar by
        mutableStateOf(ChatGestureDiscoveryStore.isLearnedPinchForGrammar(backend))
        private set

    var dismissed by mutableStateOf(ChatGestureDiscoveryStore.isDismissed(backend))
        private set

    var holdDisambiguationShownCount by
        mutableIntStateOf(ChatGestureDiscoveryStore.holdDisambiguationShownCount(backend))
        private set

    var isDisambiguationActiveForCurrentHold by mutableStateOf(false)
        private set

    val currentStep: GestureDiscoveryStep?
        get() {
            if (dismissed) return null
            if (!learnedTapToHear) return GestureDiscoveryStep.TAP_TO_HEAR
            if (!learnedHoldToPeek) return GestureDiscoveryStep.HOLD_TO_PEEK
            if (!learnedPinchForGrammar) return GestureDiscoveryStep.PINCH_FOR_GRAMMAR
            return null
        }

    val canShowHoldDisambiguation: Boolean
        get() =
            isDisambiguationActiveForCurrentHold ||
                holdDisambiguationShownCount <
                    ChatGestureDiscoveryStore.MAX_HOLD_DISAMBIGUATION_COUNT

    fun shouldShowLongPressDisambiguation(revealing: Boolean): Boolean =
        revealing && isDisambiguationActiveForCurrentHold

    fun activeAnchoredStep(
        deepImmersionTooltipVisible: Boolean,
        composing: Boolean,
        voiceActive: Boolean,
        revealing: Boolean,
        hasEligibleForeignMessage: Boolean,
    ): GestureDiscoveryStep? {
        if (
            deepImmersionTooltipVisible ||
                composing ||
                voiceActive ||
                revealing ||
                !hasEligibleForeignMessage
        ) {
            return null
        }
        return currentStep
    }

    fun markLearnedTapToHear() {
        if (learnedTapToHear) return
        learnedTapToHear = true
        ChatGestureDiscoveryStore.markLearnedTapToHear(backend)
    }

    fun markLearnedHoldToPeek() {
        if (learnedHoldToPeek) return
        learnedHoldToPeek = true
        ChatGestureDiscoveryStore.markLearnedHoldToPeek(backend)
    }

    fun markLearnedPinchForGrammar() {
        if (learnedPinchForGrammar) return
        learnedPinchForGrammar = true
        ChatGestureDiscoveryStore.markLearnedPinchForGrammar(backend)
    }

    fun dismiss() {
        if (dismissed) return
        dismissed = true
        ChatGestureDiscoveryStore.dismiss(backend)
    }

    fun beginHoldToRevealSession() {
        markLearnedHoldToPeek()
        isDisambiguationActiveForCurrentHold =
            holdDisambiguationShownCount < ChatGestureDiscoveryStore.MAX_HOLD_DISAMBIGUATION_COUNT
    }

    fun endHoldToRevealSession() {
        if (!isDisambiguationActiveForCurrentHold) return
        isDisambiguationActiveForCurrentHold = false
        holdDisambiguationShownCount =
            ChatGestureDiscoveryStore.incrementHoldDisambiguationShownCount(backend)
    }

    fun reloadFromBackend() {
        learnedTapToHear = ChatGestureDiscoveryStore.isLearnedTapToHear(backend)
        learnedHoldToPeek = ChatGestureDiscoveryStore.isLearnedHoldToPeek(backend)
        learnedPinchForGrammar = ChatGestureDiscoveryStore.isLearnedPinchForGrammar(backend)
        dismissed = ChatGestureDiscoveryStore.isDismissed(backend)
        holdDisambiguationShownCount =
            ChatGestureDiscoveryStore.holdDisambiguationShownCount(backend)
        isDisambiguationActiveForCurrentHold = false
    }

    fun resetAll() {
        ChatGestureDiscoveryStore.resetAll(backend)
        resetInMemoryOnly()
    }

    internal fun resetInMemoryOnly() {
        learnedTapToHear = false
        learnedHoldToPeek = false
        learnedPinchForGrammar = false
        dismissed = false
        holdDisambiguationShownCount = 0
        isDisambiguationActiveForCurrentHold = false
    }
}

/**
 * Pure caret horizontal offset computation, symmetric across LTR and RTL and for both incoming and
 * outgoing message bubbles.
 */
internal fun computeTooltipCaretOffsetPx(
    tooltipWidthPx: Float,
    insetPx: Float,
    isRtl: Boolean,
    outgoing: Boolean = false,
    minEdgePx: Float = 0f,
): Float {
    if (tooltipWidthPx <= 0f) return insetPx.coerceAtLeast(minEdgePx)
    val anchorOnRight = isRtl xor outgoing
    val raw = if (anchorOnRight) tooltipWidthPx - insetPx else insetPx
    val maxEdge = (tooltipWidthPx - minEdgePx).coerceAtLeast(minEdgePx)
    return raw.coerceIn(minEdgePx, maxEdge)
}

/**
 * Pure eligibility rule for anchoring the progressive gesture tooltip beneath a message bubble.
 * Requires a foreign-language pair (`sourceLanguage != targetLanguage`) and excludes self-journal
 * ("Me"), message requests, blocked threads, withheld items, and media-only placeholders.
 */
internal fun isEligibleForGestureTooltip(
    outgoing: Boolean,
    hasMediaOnlyPlaceholder: Boolean,
    sourceLanguage: String,
    targetLanguage: String,
    isMessageRequest: Boolean = false,
    blocked: Boolean = false,
    withheld: Boolean = false,
    isSelfJournal: Boolean = false,
): Boolean {
    if (
        outgoing ||
            hasMediaOnlyPlaceholder ||
            isMessageRequest ||
            blocked ||
            withheld ||
            isSelfJournal
    ) {
        return false
    }
    val src = sourceLanguage.trim().lowercase()
    val dst = targetLanguage.trim().lowercase()
    return src.isNotEmpty() && dst.isNotEmpty() && src != dst
}

internal fun findLatestDirectGestureTooltipMessageId(
    messages: List<ChatItem>,
    sourceLanguage: String,
    targetLanguage: String,
    isMessageRequest: Boolean,
    blocked: Boolean,
    isSelfJournal: Boolean = false,
): UUID? =
    messages
        .lastOrNull { item ->
            isEligibleForGestureTooltip(
                outgoing = item.outgoing,
                hasMediaOnlyPlaceholder =
                    item.hasMediaOnlyPlaceholder || shouldBypassImmersionForCallMe(item.features),
                sourceLanguage = sourceLanguage,
                targetLanguage = targetLanguage,
                isMessageRequest = isMessageRequest,
                blocked = blocked,
                withheld = false,
                isSelfJournal = isSelfJournal,
            )
        }
        ?.id

/**
 * Carries anchored gesture tooltip context down from `FriendConversationScreen` into
 * `FriendConversationRow` without modifying `FriendConversationChrome.kt`.
 */
internal data class DirectGestureTooltipHost(
    val coach: GestureDiscoveryCoach,
    val targetMessageId: UUID?,
    val gestures: FullMessageGestures,
    val nativeLanguageCode: String,
    val deepTooltipVisible: Boolean,
    val composing: Boolean,
    val voiceActive: Boolean,
    val onOpenGuide: () -> Unit,
)

internal val LocalDirectGestureTooltipHost = compositionLocalOf<DirectGestureTooltipHost?> { null }

@Composable
internal fun rememberBoundGestureDiscoveryCoach(
    gestures: FullMessageGestures
): GestureDiscoveryCoach {
    val context = LocalContext.current
    val coach = remember(context) { ChatGestureDiscoveryRuntime.coach(context) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(coach, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) {
                coach.reloadFromBackend()
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    DisposableEffect(coach, gestures) {
        val onTap: () -> Unit = { coach.markLearnedTapToHear() }
        val onHoldStart: () -> Unit = { coach.beginHoldToRevealSession() }
        val onHoldEnd: () -> Unit = { coach.endHoldToRevealSession() }
        val onPinch: () -> Unit = { coach.markLearnedPinchForGrammar() }
        gestures.onTapToHearLearned = onTap
        gestures.onHoldToRevealStarted = onHoldStart
        gestures.onHoldToRevealEnded = onHoldEnd
        gestures.onPinchForGrammarLearned = onPinch
        onDispose {
            if (gestures.onTapToHearLearned === onTap) gestures.onTapToHearLearned = null
            if (gestures.onHoldToRevealStarted === onHoldStart)
                gestures.onHoldToRevealStarted = null
            if (gestures.onHoldToRevealEnded === onHoldEnd) gestures.onHoldToRevealEnded = null
            if (gestures.onPinchForGrammarLearned === onPinch) {
                gestures.onPinchForGrammarLearned = null
            }
            coach.endHoldToRevealSession()
        }
    }
    return coach
}
