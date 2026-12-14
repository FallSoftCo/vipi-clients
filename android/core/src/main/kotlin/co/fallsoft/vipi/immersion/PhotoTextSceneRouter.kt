package co.fallsoft.vipi.immersion

import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Pure-JVM Android ML Kit Text Recognition v2 script-support oracle, scene-to-presentation router,
 * and object-pin coexistence resolver for on-demand photo text immersion.
 *
 * Android ML Kit Text Recognition v2 strictly supports five scripts: Latin (`Latn`), Chinese
 * (`Hans`/`Hant`), Japanese (`Jpan`), Korean (`Kore`), and Devanagari (`Deva`). Non-supported
 * scripts (Arabic, Cyrillic, Greek, Hebrew, Thai, Georgian, non-Devanagari Indic, etc.) are
 * surfaced honestly so callers present a calm non-blocking status notice instead of silently
 * returning empty results.
 */
object PhotoTextSceneRouter {
    const val DENSE_SHEET_BLOCK_THRESHOLD = 8
    const val BUSY_PHOTO_HETEROGENEOUS_FRACTION = 0.60f
    const val UNREADABLE_SHEET_FRACTION = 0.40f
    const val OVERFLOW_SHEET_FRACTION = 0.25f

    /** Generic container/surface object labels suppressed when they wrap detected OCR quads. */
    val CONTAINER_OBJECT_LABELS: Set<String> =
        setOf(
            "document",
            "structure",
            "book",
            "notebook",
            "magazine",
            "newspaper",
            "paper",
            "poster",
            "sign",
            "street sign",
            "traffic sign",
            "stop sign",
            "neon sign",
            "billboard",
            "signboard",
            "menu",
            "menu board",
            "placard",
            "banner",
            "whiteboard",
            "chalkboard",
            "picture frame",
            "monitor",
            "computer monitor",
            "television",
            "smartphone",
            "tablet",
            "laptop",
            "text",
        )

    /** Canonical base language codes whose native script is NOT supported by ML Kit OCR v2. */
    val UNSUPPORTED_MLKIT_OCR_LANGUAGES: Set<String> =
        setOf(
            // Arabic script
            "ar",
            "fa",
            "ur",
            "ug",
            "ps",
            "sd",
            // Cyrillic script
            "be",
            "bg",
            "kk",
            "ky",
            "mk",
            "mn",
            "ru",
            "sr",
            "tg",
            "uk",
            // Greek, Georgian, Armenian, Hebrew
            "el",
            "ka",
            "hy",
            "he",
            "iw",
            "yi",
            // Southeast Asian non-Latin scripts
            "km",
            "lo",
            "my",
            "th",
            // Non-Devanagari Indic & Sinhala scripts
            "bn",
            "gu",
            "kn",
            "ml",
            "or",
            "pa",
            "si",
            "ta",
            "te",
            // Ethiopic
            "am",
            "ti",
        )

    fun scriptForLanguage(language: String): MlKitOcrScript? {
        val canonical = canonicalLanguageTag(language)
        if (canonical.isEmpty()) return MlKitOcrScript.LATIN
        if (canonical in UNSUPPORTED_MLKIT_OCR_LANGUAGES) return null
        return when (canonical) {
            "zh" -> MlKitOcrScript.CHINESE
            "ja" -> MlKitOcrScript.JAPANESE
            "ko" -> MlKitOcrScript.KOREAN
            "hi",
            "mr",
            "ne" -> MlKitOcrScript.DEVANAGARI
            else -> MlKitOcrScript.LATIN
        }
    }

    fun isLanguageSupported(language: String): Boolean = scriptForLanguage(language) != null

    /**
     * Evaluates ML Kit OCR support across the conversation's `(targetLanguage, knownLanguage)`
     * pair. Every non-Latin ML Kit v2 recognizer also recognizes Latin text in the same pass, so
     * non-Latin supported scripts are ordered before Latin fallback.
     */
    fun evaluateLanguagePair(
        targetLanguage: String,
        knownLanguage: String,
    ): OcrLanguagePairSupport {
        val targetCanon = canonicalLanguageTag(targetLanguage)
        val knownCanon = canonicalLanguageTag(knownLanguage)
        val targetScript = scriptForLanguage(targetCanon)
        val knownScript = scriptForLanguage(knownCanon)

        val unsupported = buildList {
            if (targetScript == null && targetCanon.isNotEmpty()) add(targetCanon)
            if (knownScript == null && knownCanon.isNotEmpty() && knownCanon != targetCanon) {
                add(knownCanon)
            }
        }
        val scriptsToTry = buildList {
            if (targetScript != null && targetScript != MlKitOcrScript.LATIN) add(targetScript)
            if (
                knownScript != null && knownScript != MlKitOcrScript.LATIN && knownScript !in this
            ) {
                add(knownScript)
            }
            if ((targetScript != null || knownScript != null) && MlKitOcrScript.LATIN !in this) {
                add(MlKitOcrScript.LATIN)
            }
        }
        val level =
            when {
                unsupported.isEmpty() -> OcrScriptSupportLevel.FULL
                scriptsToTry.isNotEmpty() -> OcrScriptSupportLevel.PARTIAL
                else -> OcrScriptSupportLevel.UNSUPPORTED
            }
        return OcrLanguagePairSupport(
            level = level,
            scriptsToTry = scriptsToTry,
            unsupportedLanguages = unsupported,
        )
    }

    /**
     * Routes recognized content blocks to the least-intrusive presentation mode:
     * - Busy memes / heterogeneous photo captions -> [PhotoTextPresentationMode.PEEK_CAPTION]
     * - Dense menus, overflowing docs, or mostly sub-readable micro-text ->
     *   [PhotoTextPresentationMode.SHEET]
     * - Clean screenshots, simple angled signs, and readable mixed photos ->
     *   [PhotoTextPresentationMode.INLINE_OVERLAY]
     */
    fun routePresentationMode(
        sceneMode: PhotoSceneMode,
        contentBlocks: List<MergedOcrBlock>,
        fits: List<ExpansionFitResult>,
        backgroundStatsByBlockId: Map<String, BackgroundSampleStats>,
    ): PhotoTextPresentationMode {
        if (contentBlocks.isEmpty()) return PhotoTextPresentationMode.INLINE_OVERLAY
        val overflowCount = fits.count { it.status == ExpansionFitStatus.OVERFLOW_COLLISION }
        val unreadableCount = fits.count { !it.readableOnScreen }
        val heterogeneousCount = contentBlocks.count {
            backgroundStatsByBlockId[it.id]?.isHeterogeneous == true
        }
        val blockCount = contentBlocks.size
        val fitCount = fits.size.coerceAtLeast(1)
        val heterogeneousFraction = heterogeneousCount.toFloat() / blockCount.toFloat()
        val overflowFraction = overflowCount.toFloat() / fitCount.toFloat()
        val unreadableFraction = unreadableCount.toFloat() / fitCount.toFloat()

        val hasTopEdge = contentBlocks.any { it.bounds.y2 <= 280 }
        val hasBottomEdge = contentBlocks.any { it.bounds.y1 >= 720 }
        val isBusyMeme =
            (sceneMode == PhotoSceneMode.MEME_OR_CAPTIONED_PHOTO &&
                (heterogeneousCount > 0 || (hasTopEdge && hasBottomEdge))) ||
                (blockCount in 1..4 &&
                    heterogeneousFraction >= BUSY_PHOTO_HETEROGENEOUS_FRACTION &&
                    overflowCount == 0)
        if (isBusyMeme) {
            return PhotoTextPresentationMode.PEEK_CAPTION
        }

        val isDenseDocument = blockCount >= DENSE_SHEET_BLOCK_THRESHOLD
        val hasSignificantOverflow =
            overflowCount >= 2 ||
                (overflowCount >= 1 &&
                    (blockCount >= 3 || overflowFraction >= OVERFLOW_SHEET_FRACTION))
        val mostlyUnreadableAt1x =
            (fits.isNotEmpty() && unreadableCount == fits.size) ||
                (blockCount >= 4 && unreadableFraction >= UNREADABLE_SHEET_FRACTION)
        if (isDenseDocument || hasSignificantOverflow || mostlyUnreadableAt1x) {
            return PhotoTextPresentationMode.SHEET
        }
        return PhotoTextPresentationMode.INLINE_OVERLAY
    }

    /**
     * Resolves object-pin vs OCR-text coexistence:
     * - On `TEXT_DOCUMENT_OR_SCREENSHOT`: suppresses all object pins to eliminate noisy
     *   `"document"` / `"structure"` clutter over screenshots, menus, and boards.
     * - On `MIXED_PHOTO`: suppresses generic container object tags (`document`, `structure`,
     *   `book`, `sign`, `paper`, `poster`, `menu`, etc.) overlapping OCR quads, and nudges
     *   remaining concrete object pins clear of readable text.
     */
    fun resolveCoexistence(
        blocks: List<MergedOcrBlock>,
        objectTags: List<PhotoVisionTag>,
        transform: PhotoViewportTransform,
        safeBounds: ViewportRect,
        pinSpacing: Float = 8f,
        measuredSizes: Map<String, Pair<Float, Float>> = emptyMap(),
    ): CoexistencePlan {
        val sceneMode = PhotoTextOverlayLayout.classifyPhotoScene(blocks, objectTags)
        val contentBlocks = blocks.filter { it.role == OcrTextRole.CONTENT }

        if (sceneMode == PhotoSceneMode.TEXT_DOCUMENT_OR_SCREENSHOT) {
            return CoexistencePlan(
                sceneMode = sceneMode,
                keptObjects = emptyList(),
                suppressedObjectIds = objectTags.mapTo(mutableSetOf()) { it.id },
                resolvedPins = emptyList(),
                activeTextBlocks = contentBlocks,
            )
        }

        val suppressed = HashSet<String>()
        val keptObjects = ArrayList<PhotoVisionTag>()
        for (obj in objectTags) {
            val lower = obj.label.trim().lowercase(Locale.ROOT)
            val isContainer = lower in CONTAINER_OBJECT_LABELS
            val containsOcrText = contentBlocks.any { blk ->
                overlapFractionOfSecond(obj.bbox, blk.bounds) >= 0.50f
            }
            if (isContainer && containsOcrText) {
                suppressed.add(obj.id)
            } else {
                keptObjects.add(obj)
            }
        }

        val textRects = contentBlocks.map { blk ->
            val r = PhotoVisionLayout.mapBox(blk.bounds, transform)
            ViewportRect(
                left = r.left - pinSpacing * 0.5f,
                top = r.top - pinSpacing * 0.5f,
                right = r.right + pinSpacing * 0.5f,
                bottom = r.bottom + pinSpacing * 0.5f,
            )
        }
        val objectPins = keptObjects.map { obj ->
            val anchor = PhotoVisionLayout.mapAnchor(obj.anchor, transform)
            val adjustedAnchor = nudgePointOutsideObstacles(anchor, textRects, safeBounds)
            val measured = measuredSizes[obj.id]
            val w =
                measured?.first?.takeIf { it > 0f }
                    ?: (obj.label.length * 8f + 36f).coerceIn(76f, 184f)
            val h = measured?.second?.takeIf { it > 0f } ?: 44f
            PinLayoutInput(
                id = obj.id,
                anchorX = adjustedAnchor.x,
                anchorY = adjustedAnchor.y,
                width = w,
                height = h,
                priority = obj.score,
            )
        }
        val placed =
            PhotoVisionLayout.resolvePinLayout(
                items = objectPins,
                safeBounds = safeBounds,
                spacing = pinSpacing,
                excludeOffscreen = transform.scale > 1.05f,
                offscreenMargin = 72f,
            )
        val anchorById = keptObjects.associate {
            it.id to PhotoVisionLayout.mapAnchor(it.anchor, transform)
        }
        val finalPins = placed.map { pin ->
            val trueAnchor = anchorById[pin.id] ?: ViewportPoint(pin.anchorX, pin.anchorY)
            val cleared = pushPinOutsideObstacles(pin, textRects, safeBounds, pinSpacing)
            val dist = hypot(cleared.centerX - trueAnchor.x, cleared.centerY - trueAnchor.y)
            cleared.copy(
                anchorX = trueAnchor.x,
                anchorY = trueAnchor.y,
                nudged = dist > 8f,
            )
        }
        return CoexistencePlan(
            sceneMode = sceneMode,
            keptObjects = keptObjects,
            suppressedObjectIds = suppressed,
            resolvedPins = finalPins,
            activeTextBlocks = contentBlocks,
        )
    }

    private fun nudgePointOutsideObstacles(
        pt: ViewportPoint,
        obstacles: List<ViewportRect>,
        safeBounds: ViewportRect,
    ): ViewportPoint {
        val x = pt.x
        var y = pt.y
        for (rect in obstacles) {
            if (x in rect.left..rect.right && y in rect.top..rect.bottom) {
                val upY = rect.top - 26f
                val downY = rect.bottom + 26f
                y =
                    when {
                        upY >= safeBounds.top &&
                            (abs(y - upY) <= abs(downY - y) || downY > safeBounds.bottom) -> upY
                        downY <= safeBounds.bottom -> downY
                        else -> upY.coerceIn(safeBounds.top, safeBounds.bottom)
                    }
            }
        }
        return ViewportPoint(
            x.coerceIn(safeBounds.left, safeBounds.right),
            y.coerceIn(safeBounds.top, safeBounds.bottom),
        )
    }

    private fun pushPinOutsideObstacles(
        pin: ResolvedPinLayout,
        obstacles: List<ViewportRect>,
        safeBounds: ViewportRect,
        spacing: Float,
    ): ResolvedPinLayout {
        val cx = pin.centerX
        var cy = pin.centerY
        val halfW = pin.width * 0.5f
        val halfH = pin.height * 0.5f
        for (rect in obstacles) {
            val left = cx - halfW
            val right = cx + halfW
            val top = cy - halfH
            val bottom = cy + halfH
            if (left < rect.right && right > rect.left && top < rect.bottom && bottom > rect.top) {
                val upCy = (rect.top - spacing - halfH).coerceAtLeast(safeBounds.top + halfH)
                val downCy = (rect.bottom + spacing + halfH).coerceAtMost(safeBounds.bottom - halfH)
                val upClear = upCy + halfH <= rect.top
                val downClear = downCy - halfH >= rect.bottom
                cy =
                    when {
                        upClear && (!downClear || abs(cy - upCy) <= abs(downCy - cy)) -> upCy
                        downClear -> downCy
                        else -> cy
                    }
            }
        }
        return pin.copy(centerX = cx, centerY = cy)
    }

    private fun overlapFractionOfSecond(a: PhotoVisionBox, b: PhotoVisionBox): Float {
        val ix1 = max(a.x1, b.x1)
        val iy1 = max(a.y1, b.y1)
        val ix2 = min(a.x2, b.x2)
        val iy2 = min(a.y2, b.y2)
        if (ix2 <= ix1 || iy2 <= iy1) return 0f
        val inter = (ix2 - ix1).toFloat() * (iy2 - iy1).toFloat()
        val areaB = b.area.toFloat().coerceAtLeast(1f)
        return inter / areaB
    }
}
