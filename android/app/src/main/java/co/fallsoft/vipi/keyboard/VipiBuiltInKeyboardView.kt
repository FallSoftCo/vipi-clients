package co.fallsoft.vipi.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import co.fallsoft.vipi.R
import co.fallsoft.vipi.immersion.KeyboardRoute
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiPalette
import co.fallsoft.vipi.ui.vipiPalette
import kotlinx.coroutines.awaitCancellation

internal val KEYBOARD_DECK_HEIGHT = 216.dp

internal data class KeyboardA11yStrings(
    val deckLabel: String,
    val shiftLower: String,
    val shiftActive: String,
    val capsLock: String,
    val backspace: String,
    val numbersLayer: String,
    val symbolsLayer: String,
    val lettersLayer: String,
    val emojiLayer: String,
    val languageToggleTemplate: String,
    val keyWithHintTemplate: String,
    val diacriticVariantsTemplate: String,
)

/**
 * Native Built-In Multilingual Keyboard surface for Android (`Chats` and `"Me"`).
 *
 * - Automatically yields completely (`0` height, zero intercepted focus) when
 *   [VipiKeyboardController.shouldYieldToSystemKeyboard] is `true` (password, OTP, auth autofill,
 *   email, URL, `@username` handle, or unsupported script).
 * - In [KeyboardRoute.HARDWARE_PASSTHROUGH], collapses the soft key rows while keeping the single
 *   unified [LiveComposerLensStrip] mounted.
 * - In [KeyboardRoute.VIPI_BUILTIN_KEYBOARD], mounts the single unified [LiveComposerLensStrip]
 *   directly above the low-allocation [VipiKeyboardDeckCanvasView] (`0` stacked dual toolbars).
 */
@Composable
internal fun VipiBuiltInKeyboardView(
    controller: VipiKeyboardController,
    onCommitReturn: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    if (controller.shouldYieldToSystemKeyboard) {
        return
    }
    val palette = vipiPalette()
    val a11y = rememberKeyboardA11yStrings()

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .background(palette.incoming)
                .semantics { contentDescription = a11y.deckLabel }
                .testTag("vipi-builtin-keyboard-surface")
    ) {
        LiveComposerLensStrip(
            stripState = controller.unifiedStripState,
            onToggleLanguage = controller::toggleLanguageMode,
            onTogglePhoneticHints = controller::togglePhoneticHints,
            onSelectCandidate = controller::onCandidateTapped,
            onTapLensPreview = controller::onLensPreviewTapped,
        )

        if (controller.fallbackDecision.route == KeyboardRoute.VIPI_BUILTIN_KEYBOARD) {
            Box(
                modifier =
                    Modifier.fillMaxWidth()
                        .height(KEYBOARD_DECK_HEIGHT)
                        .testTag("vipi-keyboard-key-deck")
            ) {
                AndroidView(
                    factory = { ctx ->
                        VipiKeyboardDeckCanvasView(ctx).apply {
                            bind(controller, palette, a11y, onCommitReturn)
                        }
                    },
                    update = { view ->
                        view.bind(controller, palette, a11y, onCommitReturn)
                    },
                    modifier = Modifier.fillMaxWidth().height(KEYBOARD_DECK_HEIGHT),
                )
            }
        }
    }
}

/**
 * Wraps a Compose text input so the OS soft keyboard stays suppressed while Vipi's built-in
 * keyboard owns the field, and immediately passes focus through to the Android OS `InputMethod`
 * whenever [VipiKeyboardController.shouldYieldToSystemKeyboard] is `true`.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun VipiKeyboardInputInterceptor(
    controller: VipiKeyboardController,
    content: @Composable () -> Unit,
) {
    InterceptPlatformTextInput(
        interceptor = { request, nextHandler ->
            if (controller.shouldYieldToSystemKeyboard) {
                nextHandler.startInputMethod(request)
            } else {
                awaitCancellation()
            }
        },
        content = content,
    )
}

@Composable
private fun rememberKeyboardA11yStrings(): KeyboardA11yStrings {
    val deckLabel = stringResource(R.string.keyboard_a11y_deck_label)
    val shiftLower = stringResource(R.string.keyboard_a11y_shift_lower)
    val shiftActive = stringResource(R.string.keyboard_a11y_shift_active)
    val capsLock = stringResource(R.string.keyboard_a11y_caps_lock)
    val backspace = stringResource(R.string.keyboard_a11y_backspace)
    val numbersLayer = stringResource(R.string.keyboard_a11y_numbers_layer)
    val symbolsLayer = stringResource(R.string.keyboard_a11y_symbols_layer)
    val lettersLayer = stringResource(R.string.keyboard_a11y_letters_layer)
    val emojiLayer = stringResource(R.string.keyboard_a11y_emoji_layer)
    val langTpl = stringResource(R.string.keyboard_a11y_language_toggle, "%1\$s")
    val hintTpl = stringResource(R.string.keyboard_a11y_key_with_hint, "%1\$s", "%2\$s")
    val diacriticTpl = stringResource(R.string.keyboard_a11y_diacritic_variants, "%1\$s")
    return remember(
        deckLabel,
        shiftLower,
        shiftActive,
        capsLock,
        backspace,
        numbersLayer,
        symbolsLayer,
        lettersLayer,
        emojiLayer,
    ) {
        KeyboardA11yStrings(
            deckLabel = deckLabel,
            shiftLower = shiftLower,
            shiftActive = shiftActive,
            capsLock = capsLock,
            backspace = backspace,
            numbersLayer = numbersLayer,
            symbolsLayer = symbolsLayer,
            lettersLayer = lettersLayer,
            emojiLayer = emojiLayer,
            languageToggleTemplate = langTpl,
            keyWithHintTemplate = hintTpl,
            diacriticVariantsTemplate = diacriticTpl,
        )
    }
}

internal fun describeKeyForAccessibility(
    key: Wave1KeySpec,
    shiftState: Wave1ShiftState,
    phoneticHintsEnabled: Boolean,
    a11y: KeyboardA11yStrings,
): String =
    when (key.role) {
        Wave1KeyRole.CHAR -> {
            val glyph = key.activeLabel(shiftState)
            val hint = key.phoneticHint
            if (phoneticHintsEnabled && !hint.isNullOrBlank()) {
                a11y.keyWithHintTemplate.replace("%1\$s", glyph).replace("%2\$s", hint)
            } else if (key.longPressVariants.isNotEmpty()) {
                "$glyph (${a11y.diacriticVariantsTemplate.replace("%1\$s", glyph)})"
            } else {
                glyph
            }
        }
        Wave1KeyRole.SHIFT ->
            when (shiftState) {
                Wave1ShiftState.LOWER -> a11y.shiftLower
                Wave1ShiftState.SHIFTED_ONCE -> a11y.shiftActive
                Wave1ShiftState.CAPS_LOCK -> a11y.capsLock
            }
        Wave1KeyRole.BACKSPACE -> a11y.backspace
        Wave1KeyRole.LAYER_NUMBERS -> a11y.numbersLayer
        Wave1KeyRole.LAYER_SYMBOLS -> a11y.symbolsLayer
        Wave1KeyRole.LAYER_LETTERS -> a11y.lettersLayer
        Wave1KeyRole.LAYER_EMOJI -> a11y.emojiLayer
        Wave1KeyRole.LANGUAGE_TOGGLE -> a11y.languageToggleTemplate.replace("%1\$s", key.primary)
        Wave1KeyRole.SPACE,
        Wave1KeyRole.PUNCTUATION,
        Wave1KeyRole.DICTATE,
        Wave1KeyRole.RETURN -> key.primary
    }

/**
 * Low-allocation native Android `View`/`Canvas` renderer for all 12 Wave 1 layouts with 2-finger
 * rollover, tactile Guava & Ink parchment keycaps, Romanized phonetic learner hints, long-press
 * diacritic slide popover, spacebar trackpad scrub, and hold-to-repeat backspace.
 */
internal class VipiKeyboardDeckCanvasView(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val scaledDensity =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 1f, resources.displayMetrics)

    private val deckPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val keyFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val keyEdgePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val primaryTextPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
    private val hintTextPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.RIGHT
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
    private val popupFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val popupStrokePaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1f * density
        }
    private val scratchRect = RectF()
    private val edgeRect = RectF()

    private var controller: VipiKeyboardController? = null
    private var palette: VipiPalette? = null
    private var a11yStrings: KeyboardA11yStrings? = null
    private var onReturnCallback: () -> Unit = {}
    private var hitRects: List<Wave1KeyHitRect> = emptyList()

    private var activeLongPressPointerId: Int = -1
    private var backspaceHoldStartMs: Long = 0L
    private var isHoldingBackspace: Boolean = false

    private val longPressRunnable = Runnable {
        val ctrl = controller ?: return@Runnable
        if (
            activeLongPressPointerId >= 0 &&
                ctrl.onLongPressThresholdReached(activeLongPressPointerId)
        ) {
            VipiHaptics.reactionMenuOpen(this)
            invalidate()
        }
    }

    private val backspaceRepeatRunnable =
        object : Runnable {
            override fun run() {
                if (!isHoldingBackspace) return
                val ctrl = controller ?: return
                val elapsed = SystemClock.uptimeMillis() - backspaceHoldStartMs
                ctrl.onHoldBackspaceTick(elapsed)
                VipiHaptics.selectionTick(this@VipiKeyboardDeckCanvasView)
                invalidate()
                postDelayed(this, Wave1KeyboardEngine.HOLD_BACKSPACE_REPEAT_MS)
            }
        }

    fun bind(
        controller: VipiKeyboardController,
        palette: VipiPalette,
        a11y: KeyboardA11yStrings,
        onReturn: () -> Unit,
    ) {
        this.controller = controller
        this.palette = palette
        this.a11yStrings = a11y
        this.onReturnCallback = onReturn
        contentDescription = a11y.deckLabel
        rebuildKeyGeometry(width, height)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildKeyGeometry(w, h)
    }

    override fun onDetachedFromWindow() {
        cancelTimers()
        super.onDetachedFromWindow()
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun rebuildKeyGeometry(w: Int, h: Int) {
        val ctrl = controller ?: return
        if (w <= 0 || h <= 0) return
        val rows = ctrl.activeRows
        val vPad = 6f * density
        val rowGap = 7f * density
        val hPad = 5f * density
        val keyGap = 5f * density
        val rowCount = rows.size.coerceAtLeast(1)
        val usableH = (h - vPad * 2f - rowGap * (rowCount - 1)).coerceAtLeast(1f)
        val rowH = usableH / rowCount
        hitRects =
            Wave1KeyboardEngine.layoutDeckRects(
                rows = rows,
                deckWidthPx = w.toFloat(),
                deckTopPx = vPad,
                rowHeightPx = rowH,
                rowGapPx = rowGap,
                horizontalPadPx = hPad,
                keyGapPx = keyGap,
            )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val ctrl = controller ?: return
        val pal = palette ?: return
        if (hitRects.isEmpty()) rebuildKeyGeometry(width, height)

        deckPaint.color = pal.incoming.toArgb()
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), deckPaint)

        val corner = 8f * density
        val lipOffset = 1.3f * density
        val shift = ctrl.shiftState
        val showHints = ctrl.phoneticHintsEnabled
        val pressedId = ctrl.activePressedKeyId

        for (rect in hitRects) {
            drawKeycap(
                canvas = canvas,
                rect = rect,
                pal = pal,
                shift = shift,
                showHints = showHints,
                isPressed = rect.key.id == pressedId,
                corner = corner,
                lipOffset = lipOffset,
            )
        }

        ctrl.activeDiacriticPopup?.let { popup ->
            drawDiacriticPopover(canvas, popup, pal)
        }
    }

    private fun drawKeycap(
        canvas: Canvas,
        rect: Wave1KeyHitRect,
        pal: VipiPalette,
        shift: Wave1ShiftState,
        showHints: Boolean,
        isPressed: Boolean,
        corner: Float,
        lipOffset: Float,
    ) {
        val key = rect.key
        edgeRect.set(rect.left, rect.top + lipOffset, rect.right, rect.bottom + lipOffset)
        keyEdgePaint.color = pal.incomingOutline.toArgb()
        canvas.drawRoundRect(edgeRect, corner, corner, keyEdgePaint)

        scratchRect.set(rect.left, rect.top, rect.right, rect.bottom)
        keyFillPaint.color = resolveKeyFillArgb(key, shift, isPressed, pal)
        canvas.drawRoundRect(scratchRect, corner, corner, keyFillPaint)

        val label =
            if (key.role == Wave1KeyRole.SHIFT && shift == Wave1ShiftState.CAPS_LOCK) "⇪"
            else key.activeLabel(shift)
        primaryTextPaint.color = resolveKeyInkArgb(key, shift, pal)
        primaryTextPaint.textSize =
            when (key.role) {
                Wave1KeyRole.CHAR -> 19f * scaledDensity
                Wave1KeyRole.SPACE,
                Wave1KeyRole.RETURN -> 13.5f * scaledDensity
                else -> 14f * scaledDensity
            }
        val fm = primaryTextPaint.fontMetrics
        val baseline =
            rect.centerY - (fm.ascent + fm.descent) * 0.5f +
                (if (showHints && !key.phoneticHint.isNullOrEmpty()) 2f * density else 0f)
        canvas.drawText(label, rect.centerX, baseline, primaryTextPaint)

        val hint = key.phoneticHint
        if (showHints && !hint.isNullOrEmpty() && key.role == Wave1KeyRole.CHAR) {
            hintTextPaint.color = pal.secondary.toArgb()
            hintTextPaint.textSize = 9.2f * scaledDensity
            canvas.drawText(
                hint,
                rect.right - 4.5f * density,
                rect.top + 10.5f * density,
                hintTextPaint,
            )
        }
    }

    private fun resolveKeyFillArgb(
        key: Wave1KeySpec,
        shift: Wave1ShiftState,
        isPressed: Boolean,
        pal: VipiPalette,
    ): Int {
        if (key.role == Wave1KeyRole.RETURN) {
            return if (isPressed) pal.focus.toArgb() else pal.action.toArgb()
        }
        if (key.role == Wave1KeyRole.SHIFT && shift.isUppercaseActive) {
            return pal.practiceFill.toArgb()
        }
        if (isPressed) {
            return pal.subdued.toArgb()
        }
        return when (key.role) {
            Wave1KeyRole.CHAR,
            Wave1KeyRole.SPACE,
            Wave1KeyRole.PUNCTUATION -> pal.surface.toArgb()
            else -> pal.subdued.toArgb()
        }
    }

    private fun resolveKeyInkArgb(
        key: Wave1KeySpec,
        shift: Wave1ShiftState,
        pal: VipiPalette,
    ): Int {
        if (key.role == Wave1KeyRole.RETURN) return pal.onAction.toArgb()
        if (key.role == Wave1KeyRole.SHIFT && shift.isUppercaseActive) {
            return pal.practiceInk.toArgb()
        }
        return pal.ink.toArgb()
    }

    private fun drawDiacriticPopover(
        canvas: Canvas,
        popup: DiacriticPopupState,
        pal: VipiPalette,
    ) {
        val cellW = 40f * density
        val cellH = 42f * density
        val stripW = popup.variants.size * cellW
        val left =
            (popup.anchorRect.centerX - stripW * 0.5f).coerceIn(
                4f * density,
                (width - stripW - 4f * density).coerceAtLeast(4f * density),
            )
        val top = (popup.anchorRect.top - cellH - 6f * density).coerceAtLeast(2f * density)
        val corner = 10f * density

        scratchRect.set(left, top, left + stripW, top + cellH)
        popupFillPaint.color = pal.surface.toArgb()
        popupStrokePaint.color = pal.outline.toArgb()
        canvas.drawRoundRect(scratchRect, corner, corner, popupFillPaint)
        canvas.drawRoundRect(scratchRect, corner, corner, popupStrokePaint)

        primaryTextPaint.textSize = 18f * scaledDensity
        val fm = primaryTextPaint.fontMetrics
        popup.variants.forEachIndexed { idx, variant ->
            val cellLeft = left + idx * cellW
            if (idx == popup.selectedIndex) {
                edgeRect.set(
                    cellLeft + 3f * density,
                    top + 3f * density,
                    cellLeft + cellW - 3f * density,
                    top + cellH - 3f * density,
                )
                keyFillPaint.color = pal.action.toArgb()
                canvas.drawRoundRect(edgeRect, 7f * density, 7f * density, keyFillPaint)
                primaryTextPaint.color = pal.onAction.toArgb()
            } else {
                primaryTextPaint.color = pal.ink.toArgb()
            }
            val cx = cellLeft + cellW * 0.5f
            val by = top + cellH * 0.5f - (fm.ascent + fm.descent) * 0.5f
            canvas.drawText(variant, cx, by, primaryTextPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val ctrl = controller ?: return false
        if (ctrl.shouldYieldToSystemKeyboard) return false
        if (hitRects.isEmpty()) rebuildKeyGeometry(width, height)
        val nowMs = event.eventTime

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN,
            MotionEvent.ACTION_POINTER_DOWN -> {
                val idx = event.actionIndex
                val pid = event.getPointerId(idx)
                val hit =
                    Wave1KeyboardEngine.resolveHitKey(
                        touchX = event.getX(idx),
                        touchY = event.getY(idx),
                        rects = hitRects,
                        shiftState = ctrl.shiftState,
                        bigramExpandPx = 2.5f * density,
                    ) ?: return true
                cancelTimers()
                ctrl.onKeyDown(hit.key, hit, pointerId = pid, nowMs = nowMs)
                VipiHaptics.selectionTick(this)
                a11yStrings?.let { a11y ->
                    contentDescription =
                        describeKeyForAccessibility(
                            hit.key,
                            ctrl.shiftState,
                            ctrl.phoneticHintsEnabled,
                            a11y,
                        )
                }
                if (hit.key.role == Wave1KeyRole.BACKSPACE) {
                    isHoldingBackspace = true
                    backspaceHoldStartMs = SystemClock.uptimeMillis()
                    postDelayed(
                        backspaceRepeatRunnable,
                        Wave1KeyboardEngine.HOLD_BACKSPACE_INITIAL_MS,
                    )
                } else if (hit.key.longPressVariants.isNotEmpty()) {
                    activeLongPressPointerId = pid
                    postDelayed(longPressRunnable, Wave1KeyboardEngine.LONG_PRESS_DIACRITIC_MS)
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until event.pointerCount) {
                    ctrl.onPointerMove(
                        pointerId = event.getPointerId(i),
                        touchX = event.getX(i),
                        touchY = event.getY(i),
                        variantCellWidthPx = 40f * density,
                        maxVerticalDriftPx = 68f * density,
                        scrubStepPx = 14f * density,
                    )
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_POINTER_UP,
            MotionEvent.ACTION_UP -> {
                val idx = event.actionIndex
                val pid = event.getPointerId(idx)
                cancelTimers()
                val prevRows = ctrl.activeRows
                ctrl.onKeyUp(pointerId = pid, nowMs = nowMs, onReturnAction = onReturnCallback)
                if (ctrl.activeRows != prevRows) rebuildKeyGeometry(width, height)
                performClick()
                invalidate()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                cancelTimers()
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun cancelTimers() {
        activeLongPressPointerId = -1
        isHoldingBackspace = false
        removeCallbacks(longPressRunnable)
        removeCallbacks(backspaceRepeatRunnable)
    }
}
