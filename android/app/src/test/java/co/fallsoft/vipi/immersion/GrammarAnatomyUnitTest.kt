package co.fallsoft.vipi.immersion

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import co.fallsoft.vipi.ui.VipiPalettes
import kotlin.math.max
import kotlin.math.min
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GrammarAnatomyUnitTest {

    private fun contrastRatio(fg: Color, bg: Color): Float {
        val l1 = max(fg.luminance(), bg.luminance())
        val l2 = min(fg.luminance(), bg.luminance())
        return (l1 + 0.05f) / (l2 + 0.05f)
    }

    private fun entry(
        surface: String = "hablaste",
        lemma: String = "hablar",
        reading: String = "",
        pos: String = "verb",
        subpos: String = "",
        features: Map<String, String> = emptyMap(),
        dialectTag: String = "",
        registerTag: String = "",
    ) =
        UniversalEntry(
            surface = surface,
            reading = reading,
            shortGloss = "spoke",
            senses = listOf("to speak"),
            lemma = lemma,
            pos = pos,
            subpos = subpos,
            morphemes = emptyList(),
            features = features,
            paradigm = emptyMap(),
            chars = emptyList(),
            extraNote = "",
            cards = emptyList(),
            conceptIds = emptyList(),
            dialectTag = dialectTag,
            registerTag = registerTag,
        )

    @Test
    fun posRoleMappingCoversAllCanonicalFamiliesAndVariants() {
        assertEquals(GrammarPosRole.VERB, posRoleFor("VERB"))
        assertEquals(GrammarPosRole.VERB, posRoleFor("aux"))
        assertEquals(GrammarPosRole.VERB, posRoleFor("vb_past"))
        assertEquals(GrammarPosRole.VERB, posRoleFor("copula"))

        assertEquals(GrammarPosRole.NOUN, posRoleFor("noun"))
        assertEquals(GrammarPosRole.NOUN, posRoleFor("PRON"))
        assertEquals(GrammarPosRole.NOUN, posRoleFor("propn"))
        assertEquals(GrammarPosRole.NOUN, posRoleFor("proper noun"))

        assertEquals(GrammarPosRole.MODIFIER, posRoleFor("adj"))
        assertEquals(GrammarPosRole.MODIFIER, posRoleFor("adverb"))
        assertEquals(GrammarPosRole.MODIFIER, posRoleFor("jj"))

        assertEquals(GrammarPosRole.PARTICLE, posRoleFor("part"))
        assertEquals(GrammarPosRole.PARTICLE, posRoleFor("prep"))
        assertEquals(GrammarPosRole.PARTICLE, posRoleFor("ADP"))
        assertEquals(GrammarPosRole.PARTICLE, posRoleFor("cconj"))
        assertEquals(GrammarPosRole.PARTICLE, posRoleFor("sconj"))
        assertEquals(GrammarPosRole.PARTICLE, posRoleFor("det"))
        assertEquals(GrammarPosRole.PARTICLE, posRoleFor("classifier"))
        assertEquals(GrammarPosRole.PARTICLE, posRoleFor("unknown", subpos = "prt_neg"))

        assertEquals(GrammarPosRole.PHRASE, posRoleFor("phrase"))
        assertEquals(GrammarPosRole.PHRASE, posRoleFor("idiom"))
        assertEquals(GrammarPosRole.PHRASE, posRoleFor("construction"))

        assertEquals(GrammarPosRole.NEUTRAL, posRoleFor("punct"))
        assertEquals(GrammarPosRole.NEUTRAL, posRoleFor(""))
    }

    @Test
    fun posPaletteMatchesRefinedHexValuesAndMeetsWcagContrastOnAllSurfaces() {
        assertEquals(0xFF9E3C1CL, GrammarPosRole.VERB.lightHex)
        assertEquals(0xFFFFA687L, GrammarPosRole.VERB.darkHex)
        assertEquals(0xFF30527EL, GrammarPosRole.NOUN.lightHex)
        assertEquals(0xFF8FB8EEL, GrammarPosRole.NOUN.darkHex)
        assertEquals(0xFF2F6E4EL, GrammarPosRole.MODIFIER.lightHex)
        assertEquals(0xFF7ED0A4L, GrammarPosRole.MODIFIER.darkHex)
        assertEquals(0xFF7E540CL, GrammarPosRole.PARTICLE.lightHex)
        assertEquals(0xFFEBC066L, GrammarPosRole.PARTICLE.darkHex)
        assertEquals(0xFF723F70L, GrammarPosRole.PHRASE.lightHex)
        assertEquals(0xFFE4B0E1L, GrammarPosRole.PHRASE.darkHex)

        val lightCanvases =
            listOf(
                "white" to Color(0xFFFFFFFF),
                "canvas" to VipiPalettes.Light.canvas,
                "surface" to VipiPalettes.Light.surface,
            )
        val darkCanvases =
            listOf(
                "dark" to Color(0xFF14161A),
                "canvas" to VipiPalettes.Dark.canvas,
                "surface" to VipiPalettes.Dark.surface,
            )
        for (role in GrammarPosRole.entries) {
            for (active in listOf(false, true)) {
                for ((name, bg) in lightCanvases) {
                    val effectiveBg = role.tintSurface(isDark = false, active).compositeOver(bg)
                    val ratio = contrastRatio(role.accent(isDark = false), effectiveBg)
                    assertTrue(
                        "${role.name} light accent on $name (active=$active) contrast $ratio must be >= 4.5:1",
                        ratio >= 4.5f,
                    )
                    val resolved =
                        role.accessibleTextColor(
                            isDark = false,
                            backdrop = bg,
                            active = active,
                            fallbackInk = VipiPalettes.Light.ink,
                        )
                    assertEquals(role.accent(isDark = false), resolved)
                }
                for ((name, bg) in darkCanvases) {
                    val effectiveBg = role.tintSurface(isDark = true, active).compositeOver(bg)
                    val ratio = contrastRatio(role.accent(isDark = true), effectiveBg)
                    assertTrue(
                        "${role.name} dark accent on $name (active=$active) contrast $ratio must be >= 4.5:1",
                        ratio >= 4.5f,
                    )
                    val resolved =
                        role.accessibleTextColor(
                            isDark = true,
                            backdrop = bg,
                            active = active,
                            fallbackInk = VipiPalettes.Dark.ink,
                        )
                    assertEquals(role.accent(isDark = true), resolved)
                }
                // Outgoing bubble surfaces must also achieve >= 4.5:1 via accessibleTextColor.
                val lightOutBg =
                    role
                        .tintSurface(isDark = false, active)
                        .compositeOver(VipiPalettes.Light.outgoing)
                val lightOutFg =
                    role.accessibleTextColor(
                        isDark = false,
                        backdrop = VipiPalettes.Light.outgoing,
                        active = active,
                        fallbackInk = VipiPalettes.Light.outgoingInk,
                    )
                val lightOutRatio = contrastRatio(lightOutFg, lightOutBg)
                assertTrue(
                    "${role.name} light outgoing (active=$active) contrast $lightOutRatio must be >= 4.5:1",
                    lightOutRatio >= 4.5f,
                )
                val darkOutBg =
                    role
                        .tintSurface(isDark = true, active)
                        .compositeOver(VipiPalettes.Dark.outgoing)
                val darkOutFg =
                    role.accessibleTextColor(
                        isDark = true,
                        backdrop = VipiPalettes.Dark.outgoing,
                        active = active,
                        fallbackInk = VipiPalettes.Dark.outgoingInk,
                    )
                val darkOutRatio = contrastRatio(darkOutFg, darkOutBg)
                assertTrue(
                    "${role.name} dark outgoing (active=$active) contrast $darkOutRatio must be >= 4.5:1",
                    darkOutRatio >= 4.5f,
                )
            }
        }
    }

    @Test
    fun presentPosRolesIncludesOnlyRolesInMessage() {
        val message =
            UniversalMessage(
                lang = "es",
                isRtl = false,
                input = "Hablé rápido",
                registerStatus = "standard",
                registerFlags = emptyList(),
                phrases = emptyList(),
                constructions =
                    listOf(
                        ClauseBracket(
                            type = "adv",
                            shortLabel = "Adv",
                            label = "Adverbial",
                            surface = "rápido",
                            explanation = "Manner",
                        )
                    ),
                conceptOccurrences = emptyMap(),
                tokens =
                    listOf(
                        UniversalToken("word", "Hablé", 0, 5, true, primary = entry(pos = "verb")),
                        UniversalToken("word", "rápido", 6, 12, true, primary = entry(pos = "adv")),
                        UniversalToken("punct", ".", 12, 13, false),
                    ),
            )

        assertEquals(
            listOf(GrammarPosRole.VERB, GrammarPosRole.MODIFIER, GrammarPosRole.PHRASE),
            presentPosRoles(message),
        )
    }

    @Test
    fun formatFeatureChipsProducesHumanReadableCompactTags() {
        val verb =
            entry(
                pos = "verb",
                features =
                    mapOf(
                        "asp" to "p",
                        "per" to "2",
                        "num" to "s",
                        "gen" to "m",
                        "mod" to "i",
                        "vox" to "p",
                    ),
                dialectTag = "Levantine",
                registerTag = "colloquial",
            )
        val labels = formatFeatureChips(verb).map { it.label }
        assertTrue("Levantine" in labels)
        assertTrue("Colloquial" in labels)
        assertTrue("Past" in labels)
        assertTrue("Passive" in labels)
        assertTrue("2nd Sg" in labels)
        assertTrue("Masc" in labels)
        assertTrue("Indicative" in labels)
        assertTrue(labels.size <= 7)

        val noun =
            entry(
                surface = "الكتابَ",
                lemma = "كتاب",
                pos = "noun",
                features = mapOf("cas" to "a", "stt" to "d", "num" to "sg"),
            )
        val nounLabels = formatFeatureChips(noun).map { it.label }
        assertTrue("Acc" in nounLabels)
        assertTrue("Definite" in nounLabels)
        assertTrue("Singular" in nounLabels)
    }

    @Test
    fun shouldShowLemmaTransformOnlyWhenInflected() {
        assertTrue(shouldShowLemmaTransform(entry(surface = "hablaste", lemma = "hablar")))
        assertFalse(shouldShowLemmaTransform(entry(surface = "hablar", lemma = "hablar")))
        assertFalse(shouldShowLemmaTransform(entry(surface = "Casa", lemma = "casa")))
        assertFalse(
            shouldShowLemmaTransform(entry(surface = "كتاب", lemma = "كِتَاب", reading = "كِتَاب"))
        )
        assertFalse(shouldShowLemmaTransform(entry(surface = "ok", lemma = "")))
    }

    @Test
    fun grammarPacksStudioOrderingAndDemoSentences() {
        val all =
            listOf(
                "en",
                "es",
                "fr",
                "pt",
                "it",
                "de",
                "ja",
                "ko",
                "zh",
                "ar",
                "hi",
                "ru",
                "tr",
                "sw",
            )
        val ordered =
            orderGrammarPackLanguages(
                targetLanguage = "ja-JP",
                knownLanguage = "en-US",
                installedCodes = setOf("fr", "de"),
                allSupported = all,
                activeLanguage = "es-MX",
            )
        assertEquals(listOf("es", "ja", "de", "fr", "en"), ordered.take(5))
        assertEquals(all.size, ordered.size)

        val esDemo = grammarPackStudioDemoSentence("es-MX")
        assertTrue(esDemo.contains("último tren"))
        assertFalse(esDemo.equals("¿Café mañana?", ignoreCase = true))
        assertEquals(
            "Custom fallback phrase",
            grammarPackStudioDemoSentence("xx-ZZ", "Custom fallback phrase"),
        )
    }
}
