package co.fallsoft.vipi.immersion

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoTextOverlayLayoutTest {

    @Test
    fun tweetScreenshotMergesParagraphsAndFiltersChromeMetadata() {
        val lines =
            listOf(
                OcrLineInput("l0", "14:32", 1.0f, OcrQuad.fromAxisAligned(49f, 25f, 124f, 38f)),
                OcrLineInput("l1", "5G 84%", 1.0f, OcrQuad.fromAxisAligned(863f, 23f, 961f, 38f)),
                OcrLineInput("l2", "Post", 1.0f, OcrQuad.fromAxisAligned(132f, 70f, 222f, 89f)),
                OcrLineInput("l3", "LF", 0.30f, OcrQuad.fromAxisAligned(75f, 141f, 119f, 158f)),
                OcrLineInput(
                    "l4",
                    "Lucía Fernández",
                    1.0f,
                    OcrQuad.fromAxisAligned(168f, 128f, 426f, 145f),
                ),
                OcrLineInput(
                    "l5",
                    "@lucia_madrid • 2h",
                    0.50f,
                    OcrQuad.fromAxisAligned(168f, 153f, 401f, 169f),
                ),
                OcrLineInput(
                    "p1_1",
                    "Acabo de probar la nueva cafetería cerca",
                    1.0f,
                    OcrQuad.fromAxisAligned(49f, 206f, 757f, 228f),
                ),
                OcrLineInput(
                    "p1_2",
                    "del Parque del Retiro. El espresso estaba",
                    1.0f,
                    OcrQuad.fromAxisAligned(52f, 237f, 755f, 259f),
                ),
                OcrLineInput(
                    "p1_3",
                    "increíble, aunque tuvimos que esperar",
                    1.0f,
                    OcrQuad.fromAxisAligned(47f, 267f, 721f, 289f),
                ),
                OcrLineInput(
                    "p1_4",
                    "veinte minutos en la fila.",
                    1.0f,
                    OcrQuad.fromAxisAligned(49f, 296f, 478f, 317f),
                ),
                OcrLineInput(
                    "p2_1",
                    "Si vais mañana por la tarde, pedid el",
                    1.0f,
                    OcrQuad.fromAxisAligned(49f, 340f, 685f, 364f),
                ),
                OcrLineInput(
                    "p2_2",
                    "bizcocho de almendra recién hecho.",
                    1.0f,
                    OcrQuad.fromAxisAligned(52f, 371f, 682f, 392f),
                ),
                OcrLineInput(
                    "q1_1",
                    "¿Vale la pena ir el domingo por la mañana",
                    1.0f,
                    OcrQuad.fromAxisAligned(78f, 478f, 700f, 499f),
                ),
                OcrLineInput(
                    "q1_2",
                    "o está demasiado lleno?",
                    1.0f,
                    OcrQuad.fromAxisAligned(80f, 504f, 437f, 520f),
                ),
                OcrLineInput(
                    "meta1",
                    "2:18 PM • Dec 12 • 4,820 Views",
                    1.0f,
                    OcrQuad.fromAxisAligned(49f, 583f, 416f, 601f),
                ),
                OcrLineInput(
                    "meta2",
                    "14 Replies 38 Reposts 418 Likes",
                    1.0f,
                    OcrQuad.fromAxisAligned(57f, 625f, 470f, 642f),
                ),
                OcrLineInput(
                    "comp",
                    "Post your reply",
                    0.50f,
                    OcrQuad.fromAxisAligned(88f, 953f, 284f, 969f),
                ),
            )

        val blocks = PhotoTextOverlayLayout.mergeLines(lines)
        val contentBlocks = blocks.filter { it.role == OcrTextRole.CONTENT }

        assertEquals(
            listOf(
                "Lucía Fernández",
                "Acabo de probar la nueva cafetería cerca del Parque del Retiro. El espresso estaba increíble, aunque tuvimos que esperar veinte minutos en la fila.",
                "Si vais mañana por la tarde, pedid el bizcocho de almendra recién hecho.",
                "¿Vale la pena ir el domingo por la mañana o está demasiado lleno?",
            ),
            contentBlocks.map { it.text },
        )
        assertEquals(4, contentBlocks[1].lineCount)
        assertEquals(2, contentBlocks[2].lineCount)
        assertEquals(2, contentBlocks[3].lineCount)

        // Clean dark screenshot routes to INLINE_OVERLAY with matched cards & WCAG AA contrast.
        val darkStats =
            PhotoTextOverlayLayout.analyzeBackgroundSamples(IntArray(24) { 0xFF15202B.toInt() })
        val plan =
            PhotoTextOverlayLayout.planScenePresentation(
                blocks = blocks,
                expansionRatios = contentBlocks.associate { it.id to 1.12f },
                backgroundStatsByBlockId = contentBlocks.associate { it.id to darkStats },
                viewportImageWidthPx = 1080f,
                viewportImageHeightPx = 1920f,
            )
        assertEquals(PhotoTextPresentationMode.INLINE_OVERLAY, plan.presentationMode)
        assertEquals(0, plan.overflowCount)
        assertTrue(
            plan.appearancesByBlockId.values.all {
                it.style == OverlayRenderStyle.IN_PLACE_MATCHED_CARD && it.contrastRatio >= 4.5f
            }
        )
    }

    @Test
    fun denseTwoColumnMenuPreservesColumnsPricesAndRoutesToSheetUnderExpansion() {
        val menuLines =
            listOf(
                OcrLineInput(
                    "l_sec",
                    "ENTRÉES",
                    1.0f,
                    OcrQuad.fromAxisAligned(62f, 164f, 184f, 186f),
                ),
                OcrLineInput(
                    "l_d1",
                    "Soupe à l'oignon gratinée",
                    1.0f,
                    OcrQuad.fromAxisAligned(64f, 203f, 322f, 221f),
                ),
                OcrLineInput(
                    "l_p1",
                    "12 €",
                    1.0f,
                    OcrQuad.fromAxisAligned(430f, 203f, 473f, 217f),
                ),
                OcrLineInput(
                    "l_s1",
                    "Pain grillé, comté affiné 18 mois",
                    1.0f,
                    OcrQuad.fromAxisAligned(64f, 224f, 304f, 238f),
                ),
                OcrLineInput(
                    "l_d2",
                    "Blanquette de veau à l'ancienne",
                    1.0f,
                    OcrQuad.fromAxisAligned(64f, 533f, 388f, 551f),
                ),
                OcrLineInput(
                    "l_p2",
                    "23 €",
                    1.0f,
                    OcrQuad.fromAxisAligned(430f, 533f, 473f, 547f),
                ),
                OcrLineInput(
                    "l_s2",
                    "Riz pilaf, champignons de Paris",
                    1.0f,
                    OcrQuad.fromAxisAligned(64f, 554f, 297f, 568f),
                ),
                OcrLineInput(
                    "r_sec",
                    "POISSONS",
                    1.0f,
                    OcrQuad.fromAxisAligned(527f, 167f, 659f, 185f),
                ),
                OcrLineInput(
                    "r_d1",
                    "Tartare de saumon frais",
                    1.0f,
                    OcrQuad.fromAxisAligned(525f, 203f, 773f, 218f),
                ),
                OcrLineInput(
                    "r_p1",
                    "16 €",
                    1.0f,
                    OcrQuad.fromAxisAligned(895f, 203f, 936f, 217f),
                ),
                OcrLineInput(
                    "r_s1",
                    "Avocat, citron vert, ciboulette",
                    1.0f,
                    OcrQuad.fromAxisAligned(529f, 224f, 746f, 237f),
                ),
            )

        val blocks = PhotoTextOverlayLayout.mergeLines(menuLines)
        assertEquals(menuLines.size, blocks.size)
        assertEquals(3, blocks.count { it.role == OcrTextRole.PRICE_OR_NUMBER })

        val blanquetteBlock = blocks.first { it.text.startsWith("Blanquette") }
        val paperStats =
            PhotoTextOverlayLayout.analyzeBackgroundSamples(IntArray(24) { 0xFFF5EEDE.toInt() })
        val plan =
            PhotoTextOverlayLayout.planScenePresentation(
                blocks = blocks,
                expansionRatios = mapOf(blanquetteBlock.id to 1.45f),
                backgroundStatsByBlockId =
                    blocks
                        .filter { it.role == OcrTextRole.CONTENT }
                        .associate { it.id to paperStats },
                viewportImageWidthPx = 1080f,
                viewportImageHeightPx = 1440f,
            )
        assertEquals(
            ExpansionFitStatus.OVERFLOW_COLLISION,
            plan.fitsByBlockId[blanquetteBlock.id]?.status,
        )
        // Dense overflowing menu MUST route to SHEET (never overlapping text boxes!).
        assertEquals(PhotoTextPresentationMode.SHEET, plan.presentationMode)
    }

    @Test
    fun tiltedStreetSignUsesOrientedQuadAndRoutesInlineWithTiltPreserved() {
        val q0 =
            OcrQuad(
                topLeft = NormPoint(166f, 250f),
                topRight = NormPoint(535f, 196f),
                bottomRight = NormPoint(541f, 260f),
                bottomLeft = NormPoint(172f, 318f),
            )
        val q1 =
            OcrQuad(
                topLeft = NormPoint(168f, 350f),
                topRight = NormPoint(540f, 295f),
                bottomRight = NormPoint(545f, 340f),
                bottomLeft = NormPoint(173f, 395f),
            )
        val q2 =
            OcrQuad(
                topLeft = NormPoint(165f, 428f),
                topRight = NormPoint(510f, 381f),
                bottomRight = NormPoint(513f, 422f),
                bottomLeft = NormPoint(168f, 465f),
            )

        assertTrue(q0.axisAlignedBounds.y2 > q1.axisAlignedBounds.y1)
        assertTrue(q0.perpendicularGapTo(q1) > 25f)
        assertTrue(q1.perpendicularGapTo(q2) > 25f)

        val blocks =
            PhotoTextOverlayLayout.mergeLines(
                listOf(
                    OcrLineInput("s0", "CALLE DE ALCALÁ", 1.0f, q0),
                    OcrLineInput("s1", "Estación Banco de España", 1.0f, q1),
                    OcrLineInput("s2", "SALIDA → Metro L2", 1.0f, q2),
                )
            )
        assertEquals(3, blocks.size)
        assertTrue(abs(blocks[0].quad.tiltAngleDegrees - (-8.3f)) < 2f)

        val signBg =
            PhotoTextOverlayLayout.analyzeBackgroundSamples(IntArray(24) { 0xFF1A4E8A.toInt() })
        val plan =
            PhotoTextOverlayLayout.planScenePresentation(
                blocks = blocks,
                expansionRatios = blocks.associate { it.id to 1.10f },
                backgroundStatsByBlockId = blocks.associate { it.id to signBg },
                viewportImageWidthPx = 1080f,
                viewportImageHeightPx = 810f,
            )
        assertEquals(PhotoTextPresentationMode.INLINE_OVERLAY, plan.presentationMode)
        assertTrue(plan.contentBlocks.all { abs(it.quad.tiltAngleDegrees) > 6f })
    }

    @Test
    fun ocrQuadPixelGeometryPreservesCornersAndFallsBackToBoundingBox() {
        val tiltedCorners = listOf(200f to 240f, 700f to 180f, 708f to 250f, 208f to 310f)
        val quad =
            OcrQuad.fromPixelGeometry(
                cornerPoints = tiltedCorners,
                fallbackBounds = floatArrayOf(200f, 180f, 708f, 310f),
                imageWidth = 1000,
                imageHeight = 1000,
            )
        assertNotNull(quad)
        assertTrue(quad!!.tiltAngleDegrees < -5f)
        assertEquals(200f, quad.topLeft.x, 0.01f)
        assertEquals(180f, quad.topRight.y, 0.01f)

        // Null cornerPoints falls back cleanly to axis-aligned boundingBox corners.
        val fallbackQuad =
            OcrQuad.fromPixelGeometry(
                cornerPoints = null,
                fallbackBounds = floatArrayOf(100f, 200f, 500f, 260f),
                imageWidth = 1000,
                imageHeight = 1000,
            )
        assertNotNull(fallbackQuad)
        assertEquals(0f, fallbackQuad!!.tiltAngleDegrees, 0.01f)
        assertEquals(PhotoVisionBox(100, 200, 500, 260), fallbackQuad.axisAlignedBounds)

        // Invalid dimensions return null safely.
        assertNull(OcrQuad.fromPixelGeometry(null, null, 0, 100))
    }

    @Test
    fun busyMemeRoutesToPeekCaptionWithMinimalNonPatchyStyle() {
        val memeLines =
            listOf(
                OcrLineInput(
                    "m0",
                    "WHEN YOU ORDER ESPRESSO",
                    1.0f,
                    OcrQuad.fromAxisAligned(67f, 31f, 931f, 98f),
                ),
                OcrLineInput(
                    "m1",
                    "IN ANOTHER COUNTRY",
                    1.0f,
                    OcrQuad.fromAxisAligned(172f, 113f, 826f, 178f),
                ),
                OcrLineInput(
                    "m2",
                    "AND THEY UNDERSTAND",
                    1.0f,
                    OcrQuad.fromAxisAligned(143f, 804f, 854f, 874f),
                ),
                OcrLineInput(
                    "m3",
                    "YOUR PRONUNCIATION",
                    1.0f,
                    OcrQuad.fromAxisAligned(171f, 887f, 829f, 950f),
                ),
            )
        val blocks = PhotoTextOverlayLayout.mergeLines(memeLines)
        val memeSamples =
            IntArray(40) { idx -> if (idx < 20) 0xFFFFF8E1.toInt() else 0xFF0C0A0E.toInt() }
        val memeStats = PhotoTextOverlayLayout.analyzeBackgroundSamples(memeSamples)
        assertTrue(memeStats.isHeterogeneous)

        val plan =
            PhotoTextOverlayLayout.planScenePresentation(
                blocks = blocks,
                expansionRatios = blocks.associate { it.id to 1.20f },
                backgroundStatsByBlockId = blocks.associate { it.id to memeStats },
                viewportImageWidthPx = 1080f,
                viewportImageHeightPx = 1080f,
            )
        assertEquals(PhotoSceneMode.MEME_OR_CAPTIONED_PHOTO, plan.sceneMode)
        assertEquals(PhotoTextPresentationMode.PEEK_CAPTION, plan.presentationMode)
        assertTrue(
            plan.appearancesByBlockId.values.all {
                it.style == OverlayRenderStyle.MINIMAL_OUTLINE_OR_PEEK && it.contrastRatio >= 15f
            }
        )

        // Centered caption over heterogeneous photographic split ALSO routes to PEEK_CAPTION.
        val centerCaption =
            PhotoTextOverlayLayout.mergeLines(
                listOf(
                    OcrLineInput(
                        "c0",
                        "HOLD MY COFFEE",
                        1.0f,
                        OcrQuad.fromAxisAligned(220f, 440f, 780f, 510f),
                    )
                )
            )
        val centerPlan =
            PhotoTextOverlayLayout.planScenePresentation(
                blocks = centerCaption,
                expansionRatios = centerCaption.associate { it.id to 1.10f },
                backgroundStatsByBlockId = centerCaption.associate { it.id to memeStats },
                viewportImageWidthPx = 1080f,
                viewportImageHeightPx = 1080f,
            )
        assertEquals(PhotoTextPresentationMode.PEEK_CAPTION, centerPlan.presentationMode)

        // Uniform-background top banner (clean screenshot/sign, NOT a busy meme) stays
        // INLINE_OVERLAY.
        val cleanTopBanner =
            PhotoTextOverlayLayout.mergeLines(
                listOf(
                    OcrLineInput(
                        "b0",
                        "Fresh coffee every morning",
                        1.0f,
                        OcrQuad.fromAxisAligned(100f, 200f, 700f, 250f),
                    )
                )
            )
        val uniformDark =
            PhotoTextOverlayLayout.analyzeBackgroundSamples(IntArray(20) { 0xFF15202B.toInt() })
        val cleanBannerPlan =
            PhotoTextOverlayLayout.planScenePresentation(
                blocks = cleanTopBanner,
                expansionRatios = cleanTopBanner.associate { it.id to 1.10f },
                backgroundStatsByBlockId = cleanTopBanner.associate { it.id to uniformDark },
                viewportImageWidthPx = 1080f,
                viewportImageHeightPx = 1920f,
            )
        assertEquals(PhotoTextPresentationMode.INLINE_OVERLAY, cleanBannerPlan.presentationMode)
    }

    @Test
    fun coexistenceSuppressesAllNamedContainerPinsAndNudgesConcretePinsClear() {
        val textLines =
            listOf(
                OcrLineInput(
                    "t0",
                    "CAFÉ EN GRAINS",
                    1.0f,
                    OcrQuad.fromAxisAligned(420f, 160f, 560f, 190f),
                ),
                OcrLineInput(
                    "t1",
                    "LE PETIT PRINCE",
                    1.0f,
                    OcrQuad.fromAxisAligned(650f, 730f, 830f, 765f),
                ),
            )
        val blocks = PhotoTextOverlayLayout.mergeLines(textLines)
        val containerLabels =
            listOf("document", "structure", "book", "sign", "paper", "poster", "menu")
        val objects =
            containerLabels.mapIndexed { idx, label ->
                PhotoVisionTag(
                    id = "cont-$idx",
                    kind = PhotoVisionKind.OBJECT,
                    label = label,
                    score = 88 - idx,
                    bbox = PhotoVisionBox(380, 120, 880, 820),
                    anchor = PhotoVisionAnchor(600, 450),
                )
            } +
                PhotoVisionTag(
                    id = "concrete-coffee",
                    kind = PhotoVisionKind.OBJECT,
                    label = "coffee",
                    score = 94,
                    bbox = PhotoVisionBox(400, 140, 580, 220),
                    anchor = PhotoVisionAnchor(490, 175), // sits directly on t0 to verify nudging!
                )

        val transform = PhotoViewportTransform(1080f, 1920f, 960, 720)
        val safe = ViewportRect(16f, 120f, 1064f, 1800f)
        val plan = PhotoTextOverlayLayout.resolveCoexistence(blocks, objects, transform, safe)

        assertEquals(PhotoSceneMode.MIXED_PHOTO, plan.sceneMode)
        // Every container label overlapping OCR quads MUST be suppressed.
        assertEquals(containerLabels.indices.map { "cont-$it" }.toSet(), plan.suppressedObjectIds)
        assertEquals(listOf("coffee"), plan.keptObjects.map { it.label })
        assertEquals(1, plan.resolvedPins.size)

        // Concrete "coffee" pin must be nudged clear of t0's mapped screen rect.
        val pin = plan.resolvedPins.single()
        val textRect = PhotoVisionLayout.mapBox(blocks[0].bounds, transform)
        val overlapsText =
            pin.left < textRect.right &&
                pin.right > textRect.left &&
                pin.top < textRect.bottom &&
                pin.bottom > textRect.top
        assertFalse("Concrete pin must be nudged clear of OCR quad", overlapsText)
        assertTrue(pin.nudged)
    }

    @Test
    fun mlKitScriptGatingSupportsLatinCjkDevanagariAndFlagsUnsupportedScriptsHonestly() {
        // Supported scripts: Latin, Chinese, Japanese, Korean, Devanagari
        for (lang in
            listOf("en", "es", "fr", "de", "sw", "vi", "tr", "zh", "ja", "ko", "hi", "mr", "ne")) {
            assertTrue(
                "Expected ML Kit OCR support for $lang",
                PhotoTextSceneRouter.isLanguageSupported(lang),
            )
        }
        // Unsupported scripts: Arabic, Cyrillic, Greek, Hebrew, Georgian, Thai, non-Devanagari
        // Indic
        for (lang in
            listOf(
                "ar",
                "fa",
                "ur",
                "ug",
                "ru",
                "uk",
                "be",
                "bg",
                "mk",
                "sr",
                "el",
                "ka",
                "he",
                "th",
                "bn",
                "gu",
                "kn",
                "ml",
                "ta",
                "te",
            )) {
            assertFalse(
                "Expected ML Kit OCR unsupported for $lang",
                PhotoTextSceneRouter.isLanguageSupported(lang),
            )
        }

        val jaPair =
            PhotoTextSceneRouter.evaluateLanguagePair(targetLanguage = "ja", knownLanguage = "en")
        assertEquals(OcrScriptSupportLevel.FULL, jaPair.level)
        assertEquals(listOf(MlKitOcrScript.JAPANESE, MlKitOcrScript.LATIN), jaPair.scriptsToTry)
        assertTrue(jaPair.unsupportedLanguages.isEmpty())

        val hiPair =
            PhotoTextSceneRouter.evaluateLanguagePair(targetLanguage = "hi", knownLanguage = "en")
        assertEquals(OcrScriptSupportLevel.FULL, hiPair.level)
        assertEquals(listOf(MlKitOcrScript.DEVANAGARI, MlKitOcrScript.LATIN), hiPair.scriptsToTry)

        val partialAr =
            PhotoTextSceneRouter.evaluateLanguagePair(targetLanguage = "ar", knownLanguage = "en")
        assertEquals(OcrScriptSupportLevel.PARTIAL, partialAr.level)
        assertEquals(listOf(MlKitOcrScript.LATIN), partialAr.scriptsToTry)
        assertEquals(listOf("ar"), partialAr.unsupportedLanguages)

        val unsupportedPair =
            PhotoTextSceneRouter.evaluateLanguagePair(targetLanguage = "ar", knownLanguage = "ru")
        assertEquals(OcrScriptSupportLevel.UNSUPPORTED, unsupportedPair.level)
        assertTrue(unsupportedPair.scriptsToTry.isEmpty())
        assertEquals(listOf("ar", "ru"), unsupportedPair.unsupportedLanguages)
    }

    @Test
    fun zoomReadabilityGuardHidesTinyTextAt1xAndRevealsOnZoom() {
        val tinyMenuDesc =
            MergedOcrBlock(
                id = "tiny",
                text = "Notes minérales et agrumes",
                role = OcrTextRole.CONTENT,
                lineCount = 1,
                confidence = 1f,
                quad = OcrQuad.fromAxisAligned(527f, 662f, 740f, 675f),
                bounds = PhotoVisionBox(527, 662, 740, 675),
                averageLineHeightNorm = 7f,
            )
        val at1x = PhotoViewportTransform(1080f, 1920f, 1200, 900, scale = 1f)
        val at25x = PhotoViewportTransform(1080f, 1920f, 1200, 900, scale = 2.5f)
        assertFalse(PhotoTextOverlayLayout.isBlockReadableAtZoom(tinyMenuDesc, at1x))
        assertTrue(PhotoTextOverlayLayout.isBlockReadableAtZoom(tinyMenuDesc, at25x))
    }
}
