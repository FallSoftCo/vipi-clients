package co.fallsoft.vipi.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceNoteTranscriptCoreTest {
    private val sampleSegments =
        listOf(
            VoiceTranscriptSegment(
                index = 0,
                text = "Hola",
                startMs = 100L,
                durationMs = 350L,
                confidence = 0.96f,
            ),
            VoiceTranscriptSegment(
                index = 1,
                text = "buenos",
                startMs = 460L,
                durationMs = 400L,
                confidence = 0.93f,
            ),
            VoiceTranscriptSegment(
                index = 2,
                text = "días",
                startMs = 880L,
                durationMs = 520L,
                confidence = 0.91f,
            ),
            VoiceTranscriptSegment(
                index = 3,
                text = "¿café?",
                startMs = 2_000L,
                durationMs = 600L,
                confidence = 0.89f,
            ),
        )

    @Test
    fun syncHighlightsExactSegmentsBridgesMicroGapsAndClearsOnLongSilence() {
        assertNull(VoiceTranscriptSync.activeSegmentIndex(sampleSegments, elapsedMs = 20L))
        assertEquals(0, VoiceTranscriptSync.activeSegmentIndex(sampleSegments, elapsedMs = 80L))
        assertEquals(0, VoiceTranscriptSync.activeSegmentIndex(sampleSegments, elapsedMs = 250L))
        assertEquals(1, VoiceTranscriptSync.activeSegmentIndex(sampleSegments, elapsedMs = 460L))
        assertEquals(1, VoiceTranscriptSync.activeSegmentIndex(sampleSegments, elapsedMs = 870L))
        assertEquals(2, VoiceTranscriptSync.activeSegmentIndex(sampleSegments, elapsedMs = 1_050L))
        // 1_480ms is 80ms after "días" ends (1400ms) -> bridged cleanly without flicker
        assertEquals(2, VoiceTranscriptSync.activeSegmentIndex(sampleSegments, elapsedMs = 1_480L))
        // 1_750ms is 350ms after "días" ends (> 140ms bridge) before "¿café?" -> no active
        // highlight
        assertNull(VoiceTranscriptSync.activeSegmentIndex(sampleSegments, elapsedMs = 1_750L))
        assertEquals(3, VoiceTranscriptSync.activeSegmentIndex(sampleSegments, elapsedMs = 2_300L))
        assertNull(VoiceTranscriptSync.activeSegmentIndex(sampleSegments, elapsedMs = 2_900L))
    }

    @Test
    fun syncPrefersLatestStartOnOverlappingSegments() {
        val overlapping =
            listOf(
                VoiceTranscriptSegment(0, "Coffee", startMs = 0L, durationMs = 500L),
                VoiceTranscriptSegment(1, "tomorrow", startMs = 450L, durationMs = 400L),
            )
        assertEquals(0, VoiceTranscriptSync.activeSegmentIndex(overlapping, elapsedMs = 300L))
        assertEquals(1, VoiceTranscriptSync.activeSegmentIndex(overlapping, elapsedMs = 480L))
    }

    @Test
    fun metadataJsonRoundTripAndRejectsCorruptInputs() {
        val meta =
            VoiceTranscriptMetadata(
                engine = VoiceTranscriptMetadata.ENGINE_ANDROID_ON_DEVICE,
                languageCode = "es",
                localeIdentifier = "es-ES",
                audioDurationMs = 5_200L,
                truncatedAtMs = null,
                segments = sampleSegments,
                fullText = "Hola buenos días ¿café?",
                generatedAtEpochMs = 1_765_500_000_000L,
            )
        val encoded = meta.encodeJson()
        val decoded = VoiceTranscriptMetadata.parseJson(encoded)
        assertEquals(meta, decoded)
        assertFalse(decoded.isTruncated)

        val truncatedMeta =
            meta.copy(
                engine = VoiceTranscriptMetadata.ENGINE_APPLE_SF_ON_DEVICE,
                audioDurationMs = 74_000L,
                truncatedAtMs = VoiceTranscriptMetadata.APPLE_SF_SPEECH_LIMIT_MS,
            )
        assertTrue(truncatedMeta.isTruncated)

        assertNull(VoiceTranscriptMetadata.parseJsonOrNull("{broken"))
        assertNull(
            VoiceTranscriptMetadata.parseJsonOrNull(
                encoded.replace("\"schema\":1", "\"schema\":99")
            )
        )
        assertNull(
            VoiceTranscriptMetadata.parseJsonOrNull(
                encoded.replace("\"start_ms\":100", "\"start_ms\":-5")
            )
        )
    }

    @Test
    fun androidCapabilityGateFailsClosedOnApiBelow33AndMissingOfflinePacks() {
        assertEquals(
            VoiceTranscriptCapability.Unavailable(VoiceTranscriptUnavailableReason.OS_UNSUPPORTED),
            VoiceTranscriptCatalog.evaluateAndroidCapability(
                apiLevel = 32,
                onDeviceServiceAvailable = true,
                languageCode = "es",
                installedOnDeviceLocales = listOf("es-ES", "en-US"),
            ),
        )
        assertEquals(
            VoiceTranscriptCapability.Unavailable(VoiceTranscriptUnavailableReason.ENGINE_DISABLED),
            VoiceTranscriptCatalog.evaluateAndroidCapability(
                apiLevel = 35,
                onDeviceServiceAvailable = false,
                languageCode = "es",
                installedOnDeviceLocales = listOf("es-ES", "en-US"),
            ),
        )
        assertEquals(
            VoiceTranscriptCapability.Unavailable(
                VoiceTranscriptUnavailableReason.OFFLINE_ASSET_MISSING
            ),
            VoiceTranscriptCatalog.evaluateAndroidCapability(
                apiLevel = 35,
                onDeviceServiceAvailable = true,
                languageCode = "sw",
                installedOnDeviceLocales = listOf("en-US", "es-ES"),
            ),
        )
        val ok =
            VoiceTranscriptCatalog.evaluateAndroidCapability(
                apiLevel = 33,
                onDeviceServiceAvailable = true,
                languageCode = "es",
                installedOnDeviceLocales = listOf("en-US", "es-MX", "es-ES"),
            )
        assertEquals(
            VoiceTranscriptCapability.AvailableOffline(
                engine = VoiceTranscriptMetadata.ENGINE_ANDROID_ON_DEVICE,
                localeIdentifier = "es-ES",
                maxAudioDurationMs = VoiceTranscriptMetadata.VIPI_MAX_VOICE_DURATION_MS,
            ),
            ok,
        )
    }

    @Test
    fun androidCandidateLanguagesPreferPracticeFallBackToNativeAndFailClosedWhenBothMissing() {
        val practicePreferred =
            VoiceTranscriptCatalog.evaluateAndroidCandidateLanguages(
                apiLevel = 34,
                onDeviceServiceAvailable = true,
                candidateLanguageCodes = listOf("es", "en"),
                installedOnDeviceLocales = listOf("en-US", "es-MX"),
            )
        assertEquals(
            VoiceTranscriptCapability.AvailableOffline(
                engine = VoiceTranscriptMetadata.ENGINE_ANDROID_ON_DEVICE,
                localeIdentifier = "es-MX",
                maxAudioDurationMs = VoiceTranscriptMetadata.VIPI_MAX_VOICE_DURATION_MS,
            ),
            practicePreferred,
        )

        val nativeFallback =
            VoiceTranscriptCatalog.evaluateAndroidCandidateLanguages(
                apiLevel = 34,
                onDeviceServiceAvailable = true,
                candidateLanguageCodes = listOf("sw", "en"),
                installedOnDeviceLocales = listOf("en-GB", "fr-FR"),
            )
        assertEquals(
            VoiceTranscriptCapability.AvailableOffline(
                engine = VoiceTranscriptMetadata.ENGINE_ANDROID_ON_DEVICE,
                localeIdentifier = "en-GB",
                maxAudioDurationMs = VoiceTranscriptMetadata.VIPI_MAX_VOICE_DURATION_MS,
            ),
            nativeFallback,
        )

        val bothMissing =
            VoiceTranscriptCatalog.evaluateAndroidCandidateLanguages(
                apiLevel = 34,
                onDeviceServiceAvailable = true,
                candidateLanguageCodes = listOf("sw", "ar"),
                installedOnDeviceLocales = listOf("en-US", "es-ES"),
            )
        assertEquals(
            VoiceTranscriptCapability.Unavailable(
                VoiceTranscriptUnavailableReason.OFFLINE_ASSET_MISSING
            ),
            bothMissing,
        )

        val matches =
            VoiceTranscriptCatalog.findMatchingCandidateLocales(
                candidateLanguageCodes = listOf("nb-NO", "en_US", "no"),
                locales = listOf("en-US", "nb-NO"),
            )
        assertEquals(
            listOf(
                VoiceTranscriptLocaleMatch("no", "nb-NO"),
                VoiceTranscriptLocaleMatch("en", "en-US"),
            ),
            matches,
        )
    }

    @Test
    fun androidCaptionGateEnforcesTrustApi33ServiceAndOptInOrder() {
        assertEquals(
            VoiceCaptionGateDecision.BLOCKED_UNTRUSTED,
            VoiceTranscriptCatalog.resolveAndroidCaptionGate(
                apiLevel = 35,
                onDeviceServiceAvailable = true,
                isPeerTrusted = false,
                optInEnabled = true,
            ),
        )
        assertEquals(
            VoiceCaptionGateDecision.HIDDEN_UNAVAILABLE,
            VoiceTranscriptCatalog.resolveAndroidCaptionGate(
                apiLevel = 32,
                onDeviceServiceAvailable = true,
                isPeerTrusted = true,
                optInEnabled = true,
            ),
        )
        assertEquals(
            VoiceCaptionGateDecision.HIDDEN_UNAVAILABLE,
            VoiceTranscriptCatalog.resolveAndroidCaptionGate(
                apiLevel = 35,
                onDeviceServiceAvailable = false,
                isPeerTrusted = true,
                optInEnabled = true,
            ),
        )
        assertEquals(
            VoiceCaptionGateDecision.PROMPT_OPT_IN,
            VoiceTranscriptCatalog.resolveAndroidCaptionGate(
                apiLevel = 33,
                onDeviceServiceAvailable = true,
                isPeerTrusted = true,
                optInEnabled = false,
            ),
        )
        assertEquals(
            VoiceCaptionGateDecision.READY,
            VoiceTranscriptCatalog.resolveAndroidCaptionGate(
                apiLevel = 33,
                onDeviceServiceAvailable = true,
                isPeerTrusted = true,
                optInEnabled = true,
            ),
        )
    }

    @Test
    fun appleSpeechTranscriberCapabilityGuardsUnsupportedLanguages() {
        val supported = listOf("en-US", "es-ES", "ja-JP", "fr-FR")
        assertEquals(
            VoiceTranscriptCapability.Unavailable(
                VoiceTranscriptUnavailableReason.LANGUAGE_UNSUPPORTED
            ),
            VoiceTranscriptCatalog.evaluateAppleSpeechTranscriberCapability(
                languageCode = "sw",
                isTranscriberAvailable = true,
                supportedLocales = supported,
                installedLocales = supported,
            ),
        )
        assertEquals(
            VoiceTranscriptCapability.Unavailable(
                VoiceTranscriptUnavailableReason.OFFLINE_ASSET_MISSING
            ),
            VoiceTranscriptCatalog.evaluateAppleSpeechTranscriberCapability(
                languageCode = "ja",
                isTranscriberAvailable = true,
                supportedLocales = supported,
                installedLocales = listOf("en-US"),
            ),
        )
        assertEquals(
            VoiceTranscriptCapability.AvailableOffline(
                engine = VoiceTranscriptMetadata.ENGINE_APPLE_SPEECH_TRANSCRIBER,
                localeIdentifier = "es-ES",
                maxAudioDurationMs = VoiceTranscriptMetadata.VIPI_MAX_VOICE_DURATION_MS,
            ),
            VoiceTranscriptCatalog.evaluateAppleSpeechTranscriberCapability(
                languageCode = "es",
                isTranscriberAvailable = true,
                supportedLocales = supported,
                installedLocales = listOf("es_ES"),
            ),
        )
    }

    @Test
    fun sanitizeTranscriptPreviewStripsBidiControlsCollapsesWhitespaceAndCapsCodePoints() {
        assertEquals(30_000L, SHORT_NOTIFICATION_TRANSCRIPT_MAX_DURATION_MS)
        assertEquals(2_800L, SENDER_TRANSCRIPT_BUDGET_MS)
        assertEquals(220, MAX_TRANSCRIPT_PREVIEW_CHARS)

        assertNull(sanitizeTranscriptPreview(null))
        assertNull(sanitizeTranscriptPreview(""))
        assertNull(sanitizeTranscriptPreview("   \n\r\t\u00A0  "))
        assertNull(
            sanitizeTranscriptPreview(
                "\u202A\u202B\u202C\u202D\u202E\u2066\u2067\u2068\u2069\u200E\u200F\u061C\u200B\uFEFF\u0000"
            )
        )

        assertEquals(
            "Meet at 5pm",
            sanitizeTranscriptPreview(
                "  \u202EMeet\n\r\t\u000B\u000C\u0085\u2028\u2029at   \u2066\u200E\u061C\u00075pm\u2069\u00A0 "
            ),
        )

        val exact = "a".repeat(MAX_TRANSCRIPT_PREVIEW_CHARS)
        assertEquals(exact, sanitizeTranscriptPreview(exact))

        val truncated = sanitizeTranscriptPreview("a".repeat(MAX_TRANSCRIPT_PREVIEW_CHARS + 10))
        assertEquals("a".repeat(MAX_TRANSCRIPT_PREVIEW_CHARS - 1) + "…", truncated)
        assertEquals(
            MAX_TRANSCRIPT_PREVIEW_CHARS,
            truncated?.codePointCount(0, truncated.length),
        )

        // Surrogate-pair emoji must never be split at the 220-code-point cap
        val emojiStream = "👋".repeat(MAX_TRANSCRIPT_PREVIEW_CHARS + 5)
        val truncatedEmoji = sanitizeTranscriptPreview(emojiStream)
        assertEquals("👋".repeat(MAX_TRANSCRIPT_PREVIEW_CHARS - 1) + "…", truncatedEmoji)
        assertEquals(
            MAX_TRANSCRIPT_PREVIEW_CHARS,
            truncatedEmoji?.codePointCount(0, truncatedEmoji.length),
        )

        // Language tag sanitizer (matches iOS ASCII [a-z0-9-]{2,16} contract)
        assertEquals("es-mx", sanitizeTranscriptLang("  ES_MX "))
        assertEquals("es-mx", sanitizeTranscriptLang("  ES-MX "))
        assertEquals("ja", sanitizeTranscriptLang("ja"))
        assertNull(sanitizeTranscriptLang(""))
        assertNull(sanitizeTranscriptLang("e"))
        assertNull(sanitizeTranscriptLang("en/../../evil"))
        assertNull(sanitizeTranscriptLang("a".repeat(17)))

        // Notification formatter
        assertEquals(
            "🎤 \"Meet at 5pm\"",
            formatVoiceNotificationBody(" \u202EMeet\nat 5pm ", "Voice message"),
        )
        assertEquals("Voice message", formatVoiceNotificationBody(null, "Voice message"))
        assertEquals("Voice message", formatVoiceNotificationBody(" \u200E\n ", "Voice message"))
    }
}
