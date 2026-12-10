package co.fallsoft.vipi

import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.immersion.MessageTranslationLanguage
import co.fallsoft.vipi.immersion.PhotoTagImmersion
import co.fallsoft.vipi.immersion.PhotoVisionAnchor
import co.fallsoft.vipi.immersion.PhotoVisionBox
import co.fallsoft.vipi.immersion.PhotoVisionKind
import co.fallsoft.vipi.immersion.PhotoVisionStore
import co.fallsoft.vipi.immersion.PhotoVisionTag
import co.fallsoft.vipi.readings.FullMessageReading
import co.fallsoft.vipi.readings.FullMessageReadings
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoTagImmersionAndReadingsTest {
    private val sampleBox = PhotoVisionBox(100, 100, 500, 500)
    private val sampleAnchor = PhotoVisionAnchor(300, 300)

    @Test
    fun photoTagImmersionPassesSpeakLanguageInsteadOfTargetWhenUntranslated() = runBlocking {
        val observedReadingCalls = mutableListOf<Pair<String, String>>()
        val notReadyTranslator =
            object : LanguageTranslation {
                override suspend fun prepare(
                    source: String,
                    target: String,
                    cellularAllowed: Boolean,
                ) = Unit

                override suspend fun translate(
                    text: String,
                    source: String,
                    target: String,
                ): String = error("Should not translate when isReady is false")

                override suspend fun isReady(source: String, target: String): Boolean = false

                override fun close() = Unit
            }
        val russianDetector =
            object : MessageTranslationLanguage {
                override suspend fun identify(text: String): String = "ru"

                override fun close() = Unit
            }

        val tags =
            listOf(
                PhotoVisionTag(
                    "obj-1",
                    PhotoVisionKind.OBJECT,
                    "coffee",
                    90,
                    sampleBox,
                    sampleAnchor,
                ),
                PhotoVisionTag(
                    "txt-1",
                    PhotoVisionKind.TEXT,
                    "Привет",
                    95,
                    sampleBox,
                    sampleAnchor,
                ),
            )
        val resolved =
            PhotoTagImmersion.resolveInternal(
                tags = tags,
                targetLanguage = "ja",
                knownLanguage = "en",
                translator = notReadyTranslator,
                languageDetector = russianDetector,
                readingProvider = { text, lang ->
                    observedReadingCalls += text to lang
                    if (lang == "ru") FullMessageReading.available("Privet")
                    else FullMessageReading.notNeeded()
                },
            )

        assertEquals(2, resolved.size)
        assertFalse(resolved[0].targetTranslated)
        assertFalse(resolved[1].targetTranslated)
        // Untranslated labels must request readings using their actual source/speak language, NOT
        // "ja".
        assertEquals(listOf("coffee" to "en", "Привет" to "ru"), observedReadingCalls)
        assertEquals("Privet", resolved[1].readingText)
    }

    @Test
    fun photoTagImmersionPassesTargetLanguageWhenTranslated() = runBlocking {
        val observedReadingCalls = mutableListOf<Pair<String, String>>()
        val readyTranslator =
            object : LanguageTranslation {
                override suspend fun prepare(
                    source: String,
                    target: String,
                    cellularAllowed: Boolean,
                ) = Unit

                override suspend fun translate(
                    text: String,
                    source: String,
                    target: String,
                ): String = "コーヒー"

                override suspend fun isReady(source: String, target: String): Boolean = true

                override fun close() = Unit
            }
        val tags =
            listOf(
                PhotoVisionTag(
                    "obj-1",
                    PhotoVisionKind.OBJECT,
                    "coffee",
                    90,
                    sampleBox,
                    sampleAnchor,
                )
            )
        val resolved =
            PhotoTagImmersion.resolveInternal(
                tags = tags,
                targetLanguage = "ja",
                knownLanguage = "en",
                translator = readyTranslator,
                readingProvider = { text, lang ->
                    observedReadingCalls += text to lang
                    FullMessageReading.available("kōhī")
                },
            )

        assertTrue(resolved.single().targetTranslated)
        assertEquals(listOf("コーヒー" to "ja"), observedReadingCalls)
        assertEquals("kōhī", resolved.single().readingText)
    }

    @Test
    fun fullMessageReadingsSupportsSerbianMalayalamAndUyghur() {
        assertTrue(FullMessageReadings.supports("sr"))
        assertTrue(FullMessageReadings.supports("ml"))
        assertTrue(FullMessageReadings.supports("ug"))
        assertEquals("Serbian-Latin/BGN", FullMessageReadings.scriptTransforms["sr"])
        assertEquals("Malayalam-Latin", FullMessageReadings.scriptTransforms["ml"])
        assertTrue(FullMessageReadings.scriptTransforms["ug"]!!.contains("Arabic-Latin"))
    }

    @Test
    fun photoVisionHttpClientBlocksSslDowngradeRedirects() {
        val client = PhotoVisionStore.buildHttpClient()
        assertTrue(client.followRedirects)
        assertFalse(client.followSslRedirects)
        assertTrue(client.networkInterceptors.isNotEmpty())
    }
}
