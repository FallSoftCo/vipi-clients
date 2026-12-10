package co.fallsoft.vipi.immersion

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BergamotCatalogTest {
    private val mlKitSampleCodes =
        setOf(
            "en",
            "es",
            "fr",
            "de",
            "ja",
            "ko",
            "zh",
            "sw",
            "cy",
            "eo",
            "ga",
            "ht",
            "ka",
            "mk",
            "mt",
        )

    @Test
    fun supportedCodesMatchPinnedManifestExactly() {
        assertEquals(56, BergamotCatalog.SUPPORTED_CODES.size)
        assertEquals(setOf("az", "bs", "eu", "ml", "sr", "ug"), BergamotCatalog.BERGAMOT_ONLY_CODES)
        assertTrue(BergamotCatalog.SUPPORTED_CODES.containsAll(BergamotCatalog.BERGAMOT_ONLY_CODES))
        assertFalse("en" in BergamotCatalog.SUPPORTED_CODES)
        assertFalse("sw" in BergamotCatalog.SUPPORTED_CODES)
        assertEquals("bergamot_fr", BergamotCatalog.packNameFor("fr"))
        assertEquals("bergamot_no", BergamotCatalog.packNameFor("nb"))
        assertEquals("bergamot_zh", BergamotCatalog.packNameFor("cmn"))

        val manifestFile =
            listOf(
                    File("../data/translation/bergamot-v3-manifest.json"),
                    File("../../data/translation/bergamot-v3-manifest.json"),
                    File("data/translation/bergamot-v3-manifest.json"),
                )
                .firstOrNull { it.isFile }
        assertNotNull("Expected pinned bergamot-v3-manifest.json in repo", manifestFile)
        val raw = manifestFile!!.readText()
        val manifestCodes =
            Regex("\"vipi_code\"\\s*:\\s*\"([^\"]+)\"")
                .findAll(raw)
                .map { it.groupValues[1] }
                .toSet()
        assertEquals(BergamotCatalog.SUPPORTED_CODES, manifestCodes)
    }

    @Test
    fun planRouteCoversDirectPivotCrossEngineFallbackAnd32Bit() {
        // Same language is empty no-op plan.
        assertEquals(
            BergamotRoutePlan(emptyList()),
            BergamotCatalog.planRoute("fr", "fr", emptySet(), emptySet(), true, mlKitSampleCodes),
        )

        // Direct en -> fr prefers Bergamot when installed.
        assertEquals(
            BergamotRoutePlan(listOf(BergamotRouteHop("en", "fr", BergamotRouteEngine.BERGAMOT))),
            BergamotCatalog.planRoute("en", "fr", setOf("fr"), setOf("fr"), true, mlKitSampleCodes),
        )

        // Direct en -> fr falls back to pre-installed ML Kit if Bergamot not installed.
        assertEquals(
            BergamotRoutePlan(listOf(BergamotRouteHop("en", "fr", BergamotRouteEngine.ML_KIT))),
            BergamotCatalog.planRoute("en", "fr", emptySet(), setOf("fr"), true, mlKitSampleCodes),
        )

        // 32-bit device (bergamotSupported = false) routes through ML Kit even if files exist.
        assertEquals(
            BergamotRoutePlan(listOf(BergamotRouteHop("en", "fr", BergamotRouteEngine.ML_KIT))),
            BergamotCatalog.planRoute(
                "en",
                "fr",
                setOf("fr"),
                setOf("fr"),
                false,
                mlKitSampleCodes,
            ),
        )

        // 2-hop Bergamot pivot es -> en -> fr.
        assertEquals(
            BergamotRoutePlan(
                listOf(
                    BergamotRouteHop("es", "en", BergamotRouteEngine.BERGAMOT),
                    BergamotRouteHop("en", "fr", BergamotRouteEngine.BERGAMOT),
                )
            ),
            BergamotCatalog.planRoute(
                "es",
                "fr",
                setOf("es", "fr"),
                emptySet(),
                true,
                mlKitSampleCodes,
            ),
        )

        // Cross-engine pivot sw (ML Kit) -> en -> fr (Bergamot).
        assertEquals(
            BergamotRoutePlan(
                listOf(
                    BergamotRouteHop("sw", "en", BergamotRouteEngine.ML_KIT),
                    BergamotRouteHop("en", "fr", BergamotRouteEngine.BERGAMOT),
                )
            ),
            BergamotCatalog.planRoute(
                "sw",
                "fr",
                setOf("fr"),
                setOf("sw"),
                true,
                mlKitSampleCodes,
            ),
        )

        // Two ML Kit-only languages collapse into a single direct ML Kit hop.
        assertEquals(
            BergamotRoutePlan(listOf(BergamotRouteHop("sw", "cy", BergamotRouteEngine.ML_KIT))),
            BergamotCatalog.planRoute(
                "sw",
                "cy",
                emptySet(),
                setOf("sw", "cy"),
                true,
                mlKitSampleCodes,
            ),
        )

        // Bergamot-only language (az) works on 64-bit, returns null on 32-bit or when missing.
        assertEquals(
            BergamotRoutePlan(listOf(BergamotRouteHop("en", "az", BergamotRouteEngine.BERGAMOT))),
            BergamotCatalog.planRoute("en", "az", setOf("az"), emptySet(), true, mlKitSampleCodes),
        )
        assertNull(
            BergamotCatalog.planRoute("en", "az", setOf("az"), emptySet(), false, mlKitSampleCodes)
        )
        assertNull(
            BergamotCatalog.planRoute("en", "az", emptySet(), setOf("az"), true, mlKitSampleCodes)
        )
    }

    @Test
    fun buildMarianConfigYamlQuotesPathsAndSupportsSplitVocabs() {
        val yaml =
            BergamotCatalog.buildMarianConfigYaml(
                modelPath = "/data/user/0/co.fallsoft.vipi/it's/model.enja.intgemm.alphas.bin",
                srcVocabPath = "/data/srcvocab.enja.spm",
                trgVocabPath = "/data/trgvocab.enja.spm",
                lexPath = "/data/lex.50.50.enja.s2t.bin",
            )
        assertTrue(
            yaml.contains("'/data/user/0/co.fallsoft.vipi/it''s/model.enja.intgemm.alphas.bin'")
        )
        assertTrue(yaml.contains("'/data/srcvocab.enja.spm'"))
        assertTrue(yaml.contains("'/data/trgvocab.enja.spm'"))
        assertTrue(yaml.contains("'/data/lex.50.50.enja.s2t.bin'"))
        assertTrue(yaml.contains("gemm-precision: int8shiftAlphaAll"))
        assertTrue(yaml.contains("cpu-threads: 0"))

        val noLex =
            BergamotCatalog.buildMarianConfigYaml(
                modelPath = "/a/model.bin",
                srcVocabPath = "/a/vocab.spm",
                trgVocabPath = "/a/vocab.spm",
                lexPath = null,
            )
        assertFalse(noLex.contains("shortlist:"))
    }

    @Test
    fun textGuardPreservesInlineCodeFencedCodeUrlsHandlesAndNewlines() {
        val input =
            "Run `git pull --rebase` now!\n\n```\nval x = 1\n```\n  Check https://mambovipi.app/docs. @alice 👀\r\n12345"
        val masked = BergamotTextGuard.maskLiterals(input)
        assertEquals(4, masked.placeholders.size)
        assertFalse(masked.masked.contains("git pull --rebase"))
        assertFalse(masked.masked.contains("val x = 1"))
        assertFalse(masked.masked.contains("https://mambovipi.app/docs"))
        assertFalse(masked.masked.contains("@alice"))

        val segments = BergamotTextGuard.splitPreservingLayout(masked.masked, masked.placeholders)
        assertEquals(5, segments.size)
        assertTrue(segments[0].needsTranslation)
        assertFalse(segments[1].needsTranslation) // blank line
        assertFalse(segments[2].needsTranslation) // fenced code placeholder only
        assertTrue(segments[3].needsTranslation)
        assertEquals("  ", segments[3].prefixWhitespace)
        assertEquals("\r\n", segments[3].lineBreakAfter)
        assertFalse(segments[4].needsTranslation) // digits only

        // Simulate Bergamot lowercasing one token and inserting spaces in another.
        val translatedCores = segments.mapIndexed { idx, seg ->
            when (idx) {
                0 -> seg.core.replace("Run", "Exécutez").replace("VCOD1V", "vcod1v")
                3 -> seg.core.replace("Check", "Vérifiez").replace("VURL0V", "VURL 0 V")
                else -> seg.core
            }
        }
        val reassembled = BergamotTextGuard.reassemble(segments, translatedCores)
        val restored = BergamotTextGuard.restoreLiterals(reassembled, masked.placeholders)
        assertEquals(
            "Exécutez `git pull --rebase` now!\n\n```\nval x = 1\n```\n  Vérifiez https://mambovipi.app/docs. @alice 👀\r\n12345",
            restored,
        )
    }

    @Test
    fun textGuardUrlRegexStopsBeforeCjkAndHandlesCollisionSafeTokens() {
        val input = "VCOD0V https://vipi.appを見て `echo hi`"
        val masked = BergamotTextGuard.maskLiterals(input)
        assertEquals(2, masked.placeholders.size)
        assertTrue(masked.placeholders.any { it.original == "`echo hi`" && it.token == "VCOD1V" })
        assertTrue(masked.placeholders.any { it.original == "https://vipi.app" })
        assertTrue(masked.masked.contains("を見て"))
        assertEquals(input, BergamotTextGuard.restoreLiterals(masked.masked, masked.placeholders))
    }

    @Test
    fun textGuardReturnsNullWhenPlaceholderDroppedOrDuplicated() {
        val masked = BergamotTextGuard.maskLiterals("Run `git status`")
        assertNull(BergamotTextGuard.restoreLiterals("Run nothing", masked.placeholders))
        assertNull(BergamotTextGuard.restoreLiterals("Run VCOD0V VCOD0V", masked.placeholders))
    }

    @Test
    fun textGuardHandlesAdversarial65KbInputsInLinearTime() {
        val parensUrl = "https://vipi.app" + ")".repeat(65_000)
        val start = System.nanoTime()
        val masked = BergamotTextGuard.maskLiterals(parensUrl)
        val elapsedMs = (System.nanoTime() - start) / 1_000_000L
        assertEquals(1, masked.placeholders.size)
        assertEquals("https://vipi.app", masked.placeholders[0].original)
        assertTrue(
            "Expected linear-time masking (< 2000 ms), took ${elapsedMs}ms",
            elapsedMs < 2_000L,
        )

        val manyHandles = (1..16_000).joinToString("\n") { "@a" }
        val multiStart = System.nanoTime()
        val maskedHandles = BergamotTextGuard.maskLiterals(manyHandles)
        assertEquals(16_000, maskedHandles.placeholders.size)
        val segments =
            BergamotTextGuard.splitPreservingLayout(
                maskedHandles.masked,
                maskedHandles.placeholders,
            )
        assertEquals(16_000, segments.size)
        assertTrue(segments.none { it.needsTranslation })
        val reassembled = BergamotTextGuard.reassemble(segments, segments.map { it.core })
        val restored = BergamotTextGuard.restoreLiterals(reassembled, maskedHandles.placeholders)
        val multiElapsedMs = (System.nanoTime() - multiStart) / 1_000_000L
        assertEquals(manyHandles, restored)
        assertTrue(
            "Expected linear-time multi-line guard (< 2000 ms), took ${multiElapsedMs}ms",
            multiElapsedMs < 2_000L,
        )
    }

    @Test
    fun messageSegmentationRecognizesAllSixBergamotOnlyLanguagesAndScripts() {
        assertEquals(ScriptFamily.MALAYALAM, MessageSegmentation.primaryScript("ml"))
        assertEquals(ScriptFamily.ARABIC, MessageSegmentation.primaryScript("ug"))
        assertEquals(ScriptFamily.CYRILLIC, MessageSegmentation.primaryScript("sr"))
        assertEquals(ScriptFamily.LATIN, MessageSegmentation.primaryScript("az"))
        assertEquals(ScriptFamily.LATIN, MessageSegmentation.primaryScript("bs"))
        assertEquals(ScriptFamily.LATIN, MessageSegmentation.primaryScript("eu"))

        assertTrue(MessageSegmentation.hasDistinctScripts("en", "ml"))
        assertTrue(MessageSegmentation.hasDistinctScripts("en", "ug"))
        assertTrue(MessageSegmentation.hasDistinctScripts("en", "sr"))
        assertTrue(MessageSegmentation.containsLetters("നാളെ കാപ്പി കുടിക്കാമോ?", "ml"))
        assertTrue(MessageSegmentation.containsLetters("ئەتە قەھۋە ئىچەمدۇق؟", "ug"))
        assertTrue(MessageSegmentation.containsLetters("Кафа сутра?", "sr"))
    }
}
