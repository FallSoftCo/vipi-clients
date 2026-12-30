package co.fallsoft.vipi

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.lifecycle.SavedStateHandle
import co.fallsoft.vipi.app.Screen
import co.fallsoft.vipi.app.VipiModel
import co.fallsoft.vipi.app.VipiWorkflowBoundary
import co.fallsoft.vipi.app.shouldClearPendingDeveloperChatOnOpen
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.DeletionTransport
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.DeveloperContactPolicy
import co.fallsoft.vipi.chat.consumePendingDeveloperChat
import co.fallsoft.vipi.chat.parseImportedPeerFields
import co.fallsoft.vipi.chat.shouldShowPopulatedDeveloperError
import co.fallsoft.vipi.chat.shouldStackModeSegment
import co.fallsoft.vipi.crypto.PrivateRecordKeyProvider
import co.fallsoft.vipi.crypto.PrivateRecordStorage
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.groups.GroupInviteLinkSummary
import co.fallsoft.vipi.groups.GroupJoinRequest
import co.fallsoft.vipi.groups.formatJoinRequestLabel
import co.fallsoft.vipi.groups.sanitizeJoinRequestUsername
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.immersion.VipiLanguage
import co.fallsoft.vipi.immersion.filterLanguages
import co.fallsoft.vipi.media.VoiceNotePlaybackController
import co.fallsoft.vipi.media.VoiceNoteProximityAdapter
import co.fallsoft.vipi.media.canSeekVoiceAttachment
import co.fallsoft.vipi.notifications.OemBatteryOptimization
import co.fallsoft.vipi.notifications.OemBatteryRecoveryTracker
import co.fallsoft.vipi.notifications.OemBatteryStore
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.ForegroundInboxEvents
import co.fallsoft.vipi.transport.ServiceFailure
import co.fallsoft.vipi.ui.VipiPalettes
import co.fallsoft.vipi.ui.mackerelOpacity
import co.fallsoft.vipi.ui.vipiDestructiveTextColor
import java.io.File
import java.lang.reflect.Proxy
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class A8PhaseBPolishUnitTest {

    // -------------------------------------------------------------------------
    // 1. DeveloperContactPolicy auto-hide, BiDi handle, error copy & lifecycle
    // -------------------------------------------------------------------------

    @Test
    fun developerContactHandleFormattingSeparatesDisplayAndClipboard() {
        assertEquals("@rjuniyer", DeveloperContactPolicy.copyableHandle("rjuniyer"))
        assertEquals("@rjuniyer", DeveloperContactPolicy.copyableHandle("  @rjuniyer\u00A0 "))
        assertEquals("@Maya", DeveloperContactPolicy.copyableHandle("@Maya"))
        assertNull(DeveloperContactPolicy.copyableHandle("   "))
        assertNull(DeveloperContactPolicy.copyableHandle("@"))
        assertNull(DeveloperContactPolicy.copyableHandle(null))

        val display = DeveloperContactPolicy.displayHandle("@rjuniyer")
        assertEquals("\u2066@rjuniyer\u2069", display)
        val copied =
            DeveloperContactPolicy.copyableHandle(
                display.replace("\u2066", "").replace("\u2069", "")
            )
        assertEquals("@rjuniyer", copied)
        assertFalse(DeveloperContactPolicy.copyableHandle("alice")!!.contains('\u2066'))
        assertFalse(DeveloperContactPolicy.copyableHandle("alice")!!.contains('\u2069'))
    }

    @Test
    fun developerContactAutoHideMatrixCoversSelfContactsBlockedImportedAndPendingInvite() {
        val friendId = UUID.randomUUID()
        val devId = UUID.randomUUID()
        val unrelatedContact = ChatProfile(friendId, "maya", "Maya")
        val devContact = ChatProfile(devId, "RJUNIYER", "Arjun")

        // Default healthy signed-in user with unrelated friend -> shown.
        assertTrue(
            DeveloperContactPolicy.shouldShow(
                ownUsername = "maya",
                contacts = listOf(unrelatedContact),
                threadPeerIDs = setOf(friendId),
                blockedPeers = emptySet(),
                importedPeers = emptyMap(),
                hasPendingInvitation = false,
            )
        )

        // Own username variations -> hidden.
        for (own in listOf("rjuniyer", "RJUNIYER", "@rjuniyer", "  @RjuNiyer\u00A0")) {
            assertFalse(
                "Must auto-hide when ownUsername=$own",
                DeveloperContactPolicy.shouldShow(ownUsername = own, contacts = emptyList()),
            )
        }

        // Existing contact -> hidden.
        assertFalse(
            DeveloperContactPolicy.shouldShow(
                ownUsername = "maya",
                contacts = listOf(unrelatedContact, devContact),
            )
        )

        // Pending friend invitation on Onboarding Screen 4 -> hidden.
        assertFalse(
            DeveloperContactPolicy.shouldShow(
                ownUsername = "maya",
                contacts = emptyList(),
                hasPendingInvitation = true,
            )
        )

        // Imported peer matching rjuniyer ONLY hides when referenced by a thread or block.
        assertTrue(
            DeveloperContactPolicy.shouldShow(
                ownUsername = "maya",
                contacts = emptyList(),
                threadPeerIDs = emptySet(),
                blockedPeers = emptySet(),
                importedPeers = mapOf(devId to "rjuniyer"),
            )
        )
        assertFalse(
            DeveloperContactPolicy.shouldShow(
                ownUsername = "maya",
                contacts = emptyList(),
                threadPeerIDs = setOf(devId),
                blockedPeers = emptySet(),
                importedPeers = mapOf(devId to "rjuniyer"),
            )
        )
        assertFalse(
            DeveloperContactPolicy.shouldShow(
                ownUsername = "maya",
                contacts = emptyList(),
                threadPeerIDs = emptySet(),
                blockedPeers = setOf(devId),
                importedPeers = mapOf(devId to "@RjuNiyer"),
            )
        )
    }

    @Test
    fun developerContactErrorCopyHandlesKnownCodesAndOffline() {
        val notFound = DeveloperContactPolicy.errorMessage(null, ServiceFailure(404, "other"))
        val personNotFound =
            DeveloperContactPolicy.errorMessage(null, ServiceFailure(400, "person_not_found"))
        assertEquals(notFound, personNotFound)
        assertTrue(notFound.contains("developer account", ignoreCase = true))

        val own = DeveloperContactPolicy.errorMessage(null, ServiceFailure(400, "own_username"))
        assertTrue(own.contains("own account", ignoreCase = true))

        val blocked =
            DeveloperContactPolicy.errorMessage(null, ServiceFailure(403, "contact_blocked"))
        assertFalse(blocked.contains("@rjuniyer"))
        assertTrue(blocked.contains("developer", ignoreCase = true))

        val offline = DeveloperContactPolicy.errorMessage(null, RuntimeException("network down"))
        assertTrue(offline.contains("offline", ignoreCase = true))
    }

    @Test
    fun pendingDeveloperChatLifecycleClearsOnSignOutSwitchAndGuestDismissButSurvivesGuestSignIn() {
        // Guest null -> A sign-in MUST preserve pendingDeveloperChat!
        assertFalse(shouldClearPendingDeveloperChatOnOpen(previousUser = null, nextUser = "user-a"))
        // Same account reopen preserves it.
        assertFalse(
            shouldClearPendingDeveloperChatOnOpen(previousUser = "user-a", nextUser = "user-a")
        )
        // A -> B account switch MUST clear it!
        assertTrue(
            shouldClearPendingDeveloperChatOnOpen(previousUser = "user-a", nextUser = "user-b")
        )

        val dir = createTempDirectory(prefix = "vipi-a8-model-").toFile()
        try {
            val prefs = InMemoryPrefs()
            val app = fakeApp(dir, prefs)
            val model = makeModel(app)

            model.pendingDeveloperChat = true
            model.continueWithoutAccount()
            assertFalse(model.pendingDeveloperChat)

            model.pendingDeveloperChat = true
            model.clearAccountUiState("user-a")
            assertFalse(model.pendingDeveloperChat)

            // Active friend invitation suppresses consumePendingDeveloperChat so it cannot race
            // drivePendingInvitation().
            model.screen = Screen.HOME
            model.pendingDeveloperChat = true
            var launched = false
            consumePendingDeveloperChat(
                model = model,
                chat = null,
                readyToConsume = true,
                hasPendingInvitation = true,
                startLookup = { launched = true },
            )
            assertFalse(model.pendingDeveloperChat)
            assertFalse(launched)

            // Healthy HOME without invitation launches lookup once and clears flag.
            model.pendingDeveloperChat = true
            consumePendingDeveloperChat(
                model = model,
                chat = null,
                readyToConsume = true,
                hasPendingInvitation = false,
                startLookup = { launched = true },
            )
            assertFalse(model.pendingDeveloperChat)
            assertTrue(launched)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun populatedInboxDeveloperErrorPolicyAndImportedPeerParsing() {
        assertFalse(shouldShowPopulatedDeveloperError(hasRows = false, developerError = "Offline"))
        assertFalse(shouldShowPopulatedDeveloperError(hasRows = true, developerError = null))
        assertFalse(shouldShowPopulatedDeveloperError(hasRows = true, developerError = "  "))
        assertTrue(shouldShowPopulatedDeveloperError(hasRows = true, developerError = "Offline"))

        val (name1, user1) =
            parseImportedPeerFields(
                JSONObject().put("display_name", "Arjun").put("username", "rjuniyer")
            )
        assertEquals("Arjun", name1)
        assertEquals("rjuniyer", user1)

        val (name2, user2) =
            parseImportedPeerFields(
                JSONObject().put("display_name", JSONObject.NULL).put("username", JSONObject.NULL)
            )
        assertNull(name2)
        assertNull(user2)

        val (name3, user3) =
            parseImportedPeerFields(JSONObject().put("display_name", "Blank").put("username", "  "))
        assertEquals("Blank", name3)
        assertNull(user3)

        val devId = UUID.randomUUID()
        assertFalse(
            DeveloperContactPolicy.shouldShow(
                ownUsername = "maya",
                contacts = emptyList(),
                threadPeerIDs = setOf(devId),
                blockedPeers = emptySet(),
                importedPeers = mapOf(devId to user1),
            )
        )
    }

    // -------------------------------------------------------------------------
    // 2. WCAG 2.1 AA destructive text contrast across all 4 palettes x 4 surfaces
    // -------------------------------------------------------------------------

    @Test
    fun destructiveTextMeetsWcagAaAcrossAllFourPalettesAndFourSurfaces() {
        val palettes =
            listOf(
                "Light" to VipiPalettes.Light,
                "Dark" to VipiPalettes.Dark,
                "IncreasedContrastLight" to VipiPalettes.IncreasedContrastLight,
                "IncreasedContrastDark" to VipiPalettes.IncreasedContrastDark,
            )
        for ((name, palette) in palettes) {
            val fg = vipiDestructiveTextColor(palette)
            val surfaces =
                listOf(
                    "canvas" to palette.canvas,
                    "surface" to palette.surface,
                    "incoming" to palette.incoming,
                    "subdued" to palette.subdued,
                )
            for ((surfaceName, bg) in surfaces) {
                val ratio = wcagContrast(fg, bg)
                assertTrue(
                    "Palette $name on $surfaceName must be >= 4.5:1, got $ratio",
                    ratio >= 4.5,
                )
            }
        }
        // Dark mode destructive text must stay clearly distinct from primary soft rose accent.
        assertTrue(vipiDestructiveTextColor(VipiPalettes.Dark) != VipiPalettes.Dark.action)
    }

    // -------------------------------------------------------------------------
    // 3. Searchable 59-language picker filter
    // -------------------------------------------------------------------------

    @Test
    fun languageFilterMatchesLocalizedNativeEnglishAndIsoCodeWithDeterministicRanking() {
        val options =
            listOf(
                VipiLanguage("en", "English", "English"),
                VipiLanguage("es", "Spanish", "Español"),
                VipiLanguage("et", "Estonian", "Eesti"),
                VipiLanguage("fr", "French", "Français"),
                VipiLanguage("ja", "Japanese", "日本語"),
                VipiLanguage("ar", "Arabic", "العربية"),
                VipiLanguage("zh", "Chinese", "中文"),
            )
        val localized =
            mapOf(
                "en" to "English",
                "es" to "Spanisch",
                "et" to "Estnisch",
                "fr" to "Französisch",
                "ja" to "Japanisch",
                "ar" to "Arabisch",
                "zh" to "Chinesisch",
            )
        val display: (String) -> String = { code -> localized[code] ?: code }

        assertEquals(options, filterLanguages(options, "   ", display))
        // Exact ISO code "es" ranks ahead of prefix/substring matches.
        assertEquals("es", filterLanguages(options, " ES ", display).first().code)
        // Localized German name match (incl. diacritic folding).
        assertEquals(listOf("fr"), filterLanguages(options, "franzö", display).map { it.code })
        assertEquals(listOf("fr"), filterLanguages(options, "franzosisch", display).map { it.code })
        // Diacritic folding on native names.
        assertEquals(listOf("fr"), filterLanguages(options, "francais", display).map { it.code })
        assertEquals(listOf("es"), filterLanguages(options, "espanol", display).map { it.code })
        // Native script match.
        assertEquals(listOf("ja"), filterLanguages(options, "日本語", display).map { it.code })
        assertEquals(listOf("ar"), filterLanguages(options, "العربية", display).map { it.code })
        // English canonical name match.
        assertEquals(listOf("zh"), filterLanguages(options, "chinese", display).map { it.code })
        // Unmatched query -> empty.
        assertTrue(filterLanguages(options, "klingon", display).isEmpty())
    }

    // -------------------------------------------------------------------------
    // 4. Calm onboarding mackerel watermark & ChatFooterModeBar large-font wrap
    // -------------------------------------------------------------------------

    @Test
    fun onboardingMackerelWatermarkStaysCalmAndLeavesConversationsUnchanged() {
        assertTrue(
            mackerelOpacity(
                listSurface = false,
                calmWatermark = true,
                deep = false,
                dark = false,
            ) <= 0.15f
        )
        assertTrue(
            mackerelOpacity(listSurface = false, calmWatermark = true, deep = true, dark = false) <=
                0.15f
        )
        assertTrue(
            mackerelOpacity(listSurface = false, calmWatermark = true, deep = false, dark = true) <=
                0.15f
        )
        assertTrue(
            mackerelOpacity(listSurface = false, calmWatermark = true, deep = true, dark = true) <=
                0.15f
        )
        // Regular conversation surfaces remain unchanged.
        assertEquals(
            0.27f,
            mackerelOpacity(listSurface = false, calmWatermark = false, deep = false, dark = false),
            0.0001f,
        )
        assertEquals(
            0.29f,
            mackerelOpacity(listSurface = false, calmWatermark = false, deep = false, dark = true),
            0.0001f,
        )
        assertEquals(
            0.36f,
            mackerelOpacity(listSurface = false, calmWatermark = false, deep = true, dark = true),
            0.0001f,
        )
    }

    @Test
    fun modeBarStacksUnderLargeFontOrNarrowCompactSegment() {
        assertFalse(shouldStackModeSegment(fontScale = 1.0f, segmentWidthDp = 120f))
        assertTrue(shouldStackModeSegment(fontScale = 1.3f, segmentWidthDp = 140f))
        assertTrue(shouldStackModeSegment(fontScale = 1.5f, segmentWidthDp = 140f))
        assertTrue(shouldStackModeSegment(fontScale = 2.0f, segmentWidthDp = 140f))
        assertTrue(shouldStackModeSegment(fontScale = 1.0f, segmentWidthDp = 104f))
    }

    // -------------------------------------------------------------------------
    // 5. OEM battery-killer banner threshold (>= 3 aged recoveries across >= 24h)
    // -------------------------------------------------------------------------

    @Test
    fun oemBatteryRecoveryTrackerEnforcesThreeAgedRecoveriesAcrossTwentyFourHours() {
        var now = 1_700_000_000_000L
        val hour = 60L * 60 * 1000L
        val store = InMemoryOemBatteryStore()
        val tracker = OemBatteryRecoveryTracker(store, nowMs = { now })

        // Healthy / no notification permission / already exempted -> ignored and hidden.
        assertFalse(
            tracker.recordAgedRecovery(
                notificationsAllowed = false,
                ignoringBatteryOptimizations = false,
            )
        )
        assertFalse(
            tracker.recordAgedRecovery(
                notificationsAllowed = true,
                ignoringBatteryOptimizations = true,
            )
        )
        assertFalse(
            tracker.shouldShow(notificationsAllowed = true, ignoringBatteryOptimizations = false)
        )

        // Recovery 1 at t=0h.
        assertTrue(tracker.recordAgedRecovery(true, false))
        // Burst within 1h is deduplicated so tunnel trips never inflate count.
        now += 15 * 60 * 1000L
        assertFalse(tracker.recordAgedRecovery(true, false))
        assertFalse(tracker.shouldShow(true, false))

        // Recovery 2 at t=6h -> still < 3.
        now += 6 * hour
        assertTrue(tracker.recordAgedRecovery(true, false))
        assertFalse(tracker.shouldShow(true, false))

        // Recovery 3 at t=12h -> 3 recoveries but span < 24h -> still hidden!
        now += 6 * hour
        assertTrue(tracker.recordAgedRecovery(true, false))
        assertFalse(tracker.shouldShow(true, false))

        // Recovery 4 at t=26h -> >= 3 recoveries spanning >= 24h -> shown!
        now += 14 * hour
        assertTrue(tracker.recordAgedRecovery(true, false))
        assertTrue(tracker.shouldShow(true, false))

        // Already ignoring battery optimizations -> hidden even with history.
        assertFalse(tracker.shouldShow(true, true))
        // Notifications off -> hidden.
        assertFalse(tracker.shouldShow(false, false))

        // Dismissed -> hidden until 30d cooldown passes.
        tracker.dismiss()
        assertFalse(tracker.shouldShow(true, false))

        // Negative clock skew does not lock out forever.
        val skewedNow = now - hour
        val skewedTracker = OemBatteryRecoveryTracker(store, nowMs = { skewedNow })
        assertFalse(skewedTracker.shouldShow(true, false)) // timestamps past skewedNow pruned
        // Advance past 30d cooldown + record fresh cycle -> recovers cleanly.
        now += OemBatteryRecoveryTracker.DISMISS_COOLDOWN_MS + hour
        assertFalse(tracker.shouldShow(true, false)) // old timestamps expired (> 7d window)
        assertTrue(tracker.recordAgedRecovery(true, false))
        now += 12 * hour
        assertTrue(tracker.recordAgedRecovery(true, false))
        now += 13 * hour
        assertTrue(tracker.recordAgedRecovery(true, false))
        assertTrue(tracker.shouldShow(true, false))
    }

    @Test
    fun shouldRecordAgedBatteryRecoveryRequiresRealDelayOrSystemRestriction() {
        val base = 1_700_000_000_000L
        val tenMin = OemBatteryOptimization.AGED_ENQUEUE_DELAY_MS
        // Transient 2-minute subway/airplane/502 retry WITHOUT restriction must NOT trigger.
        assertFalse(
            OemBatteryOptimization.shouldRecordAgedBatteryRecovery(
                hasTestConfig = false,
                outcomeComplete = true,
                isOutboxRetry = false,
                notificationsAllowed = true,
                ignoringBatteryOptimizations = false,
                enqueuedAtMs = base,
                completedAtMs = base + 120_000L,
                systemBackgroundRestricted = false,
                runAttemptCount = 2,
            )
        )
        // Real >= 10m queue delay triggers.
        assertTrue(
            OemBatteryOptimization.shouldRecordAgedBatteryRecovery(
                hasTestConfig = false,
                outcomeComplete = true,
                isOutboxRetry = false,
                notificationsAllowed = true,
                ignoringBatteryOptimizations = false,
                enqueuedAtMs = base,
                completedAtMs = base + tenMin,
                systemBackgroundRestricted = false,
                runAttemptCount = 0,
            )
        )
        // System background-restricted + retried run triggers even with short queue age.
        assertTrue(
            OemBatteryOptimization.shouldRecordAgedBatteryRecovery(
                hasTestConfig = false,
                outcomeComplete = true,
                isOutboxRetry = false,
                notificationsAllowed = true,
                ignoringBatteryOptimizations = false,
                enqueuedAtMs = base,
                completedAtMs = base + 60_000L,
                systemBackgroundRestricted = true,
                runAttemptCount = 1,
            )
        )
        // Test config, outbox retry, incomplete outcome, exempt, or notifications off never record.
        assertFalse(
            OemBatteryOptimization.shouldRecordAgedBatteryRecovery(
                true,
                true,
                false,
                true,
                false,
                base,
                base + tenMin,
                true,
                2,
            )
        )
        assertFalse(
            OemBatteryOptimization.shouldRecordAgedBatteryRecovery(
                false,
                true,
                true,
                true,
                false,
                base,
                base + tenMin,
                true,
                2,
            )
        )
        assertFalse(
            OemBatteryOptimization.shouldRecordAgedBatteryRecovery(
                false,
                false,
                false,
                true,
                false,
                base,
                base + tenMin,
                true,
                2,
            )
        )
        assertFalse(
            OemBatteryOptimization.shouldRecordAgedBatteryRecovery(
                false,
                true,
                false,
                false,
                false,
                base,
                base + tenMin,
                true,
                2,
            )
        )
        assertFalse(
            OemBatteryOptimization.shouldRecordAgedBatteryRecovery(
                false,
                true,
                false,
                true,
                true,
                base,
                base + tenMin,
                true,
                2,
            )
        )
    }

    // -------------------------------------------------------------------------
    // 6. A7 follow-up nits (NBSP username, poisoned fallback, UUID JSON, setProgress)
    // -------------------------------------------------------------------------

    @Test
    fun a7FollowUpNitsStripNbspSanitizeFallbackAndSerializeUuidStrings() {
        assertEquals("mayachen", sanitizeJoinRequestUsername("@maya\u00A0chen\u202F\u2007"))

        val emptyReq =
            GroupJoinRequest(
                id = UUID.randomUUID(),
                userId = UUID.randomUUID(),
                createdAtMs = 1_000L,
                expiresAt = "2026-12-31T00:00:00Z",
                state = "join_requested",
                displayName = null,
                username = null,
            )
        // Poisoned BiDi/control-only fallback must NEVER be returned raw.
        assertEquals("", formatJoinRequestLabel(emptyReq, "\u202E\u2066\u200B\u0007"))
        assertEquals("Group member", formatJoinRequestLabel(emptyReq, "\u202EGroup member\u2069"))

        val id = UUID.randomUUID()
        val groupId = UUID.randomUUID()
        val creator = UUID.randomUUID()
        val json =
            GroupInviteLinkSummary(
                    id = id,
                    groupId = groupId,
                    createdBy = creator,
                    createdAt = "2026-12-20T00:00:00Z",
                    expiresAt = "2026-12-27T00:00:00Z",
                    useCount = 2,
                    instantJoin = true,
                )
                .json()
        assertTrue(json.get("id") is String)
        assertTrue(json.get("group_id") is String)
        assertTrue(json.get("created_by") is String)
        assertEquals(id.toString(), json.getString("id"))
        assertEquals(groupId.toString(), json.getString("group_id"))
        assertEquals(creator.toString(), json.getString("created_by"))
    }

    @Test
    fun voiceSeekToFractionReturnsFalseWhenAttachmentIsInactive() {
        val dir = createTempDirectory(prefix = "vipi-a8-voice-").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val app = fakeApp(dir, InMemoryPrefs())
            val noProximity =
                object : VoiceNoteProximityAdapter {
                    override val hasProximitySensor: Boolean = false

                    override fun hasExternalAudioOutput(): Boolean = false

                    override fun startMonitoring(onNearChanged: (Boolean) -> Unit) = Unit

                    override fun stopMonitoring() = Unit

                    override fun applyRoute(earpiece: Boolean) = Unit
                }
            val controller = VoiceNotePlaybackController(app, scope, noProximity)
            assertFalse(controller.seekToFraction("other-id", 0.5f, 10_000L))
            assertFalse(canSeekVoiceAttachment(null, "active-id", 10_000L))
            assertFalse(canSeekVoiceAttachment("active-id", "different-id", 10_000L))
            assertFalse(canSeekVoiceAttachment("active-id", "active-id", 0L))
            assertTrue(canSeekVoiceAttachment("active-id", "active-id", 10_000L))
        } finally {
            scope.cancel()
            dir.deleteRecursively()
        }
    }

    private fun wcagContrast(foreground: Color, background: Color): Double {
        val l1 = foreground.luminance().toDouble()
        val l2 = background.luminance().toDouble()
        val lighter = maxOf(l1, l2)
        val darker = minOf(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private class InMemoryOemBatteryStore : OemBatteryStore {
        private val strings = mutableMapOf<String, String>()
        private val longs = mutableMapOf<String, Long>()

        override fun getString(key: String): String? = strings[key]

        override fun putString(key: String, value: String) {
            strings[key] = value
        }

        override fun getLong(key: String, defaultValue: Long): Long = longs[key] ?: defaultValue

        override fun putLong(key: String, value: Long) {
            longs[key] = value
        }
    }

    private fun makeModel(app: Application): VipiModel {
        val dir = app.noBackupFilesDir
        val diskStore =
            object : PrivateRecordStorage {
                override fun readAtomic(baseFile: File): ByteArray = baseFile.readBytes()

                override fun writeAtomic(
                    baseFile: File,
                    bytes: ByteArray,
                    syncDirectory: () -> Unit,
                ) {
                    baseFile.parentFile?.mkdirs()
                    baseFile.writeBytes(bytes)
                }

                override fun syncDirectory(directory: File) = Unit
            }
        val keyProvider =
            object : PrivateRecordKeyProvider {
                private val keys = ConcurrentHashMap<String, SecretKey>()

                override fun getKey(alias: String): SecretKey? = keys[alias]

                override fun generateKey(alias: String): SecretKey =
                    KeyGenerator.getInstance("AES")
                        .apply { init(256) }
                        .generateKey()
                        .also { keys[alias] = it }
            }
        val records = PrivateRecords(File(dir, "auth"), keyProvider, diskStore)
        val invites = PrivateRecords(File(dir, "invites"), keyProvider, diskStore)
        val auth = Authentication(app, records, Dispatchers.IO)
        val workflow =
            object : VipiWorkflowBoundary {
                override fun transport(
                    authentication: Authentication,
                    userID: String,
                ): ChatTransport = error("Unused in A8 unit test")

                override fun requestPush(context: Context, registration: Boolean) = Unit

                override fun cancelPush(context: Context) = Unit

                override fun foregroundEvents(
                    scope: CoroutineScope,
                    authentication: Authentication,
                    chat: ChatSession,
                ): ForegroundInboxEvents = error("Unused in A8 unit test")

                override fun deletionTransport(authentication: Authentication): DeletionTransport? =
                    null

                override fun translationClient(): LanguageTranslation =
                    Proxy.newProxyInstance(
                        LanguageTranslation::class.java.classLoader,
                        arrayOf(LanguageTranslation::class.java),
                    ) { _, method, _ ->
                        when (method.name) {
                            "close" -> Unit
                            "toString" -> "NoopTranslator"
                            else -> null
                        }
                    } as LanguageTranslation
            }
        return VipiModel(
            application = app,
            savedStateHandle = SavedStateHandle(),
            translator = workflow.translationClient(),
            workflow = workflow,
            inviteRecords = invites,
            authentication = auth,
        )
    }

    private fun fakeApp(dir: File, prefs: InMemoryPrefs): Application =
        object : Application() {
            override fun getApplicationContext(): Context = this

            override fun getPackageName(): String = "co.fallsoft.vipi"

            override fun getNoBackupFilesDir(): File = dir

            override fun getFilesDir(): File = dir

            override fun getCacheDir(): File = dir

            override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = prefs

            override fun getSystemService(name: String): Any? = null
        }

    private class InMemoryPrefs : SharedPreferences {
        private val data = mutableMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = data.toMutableMap()

        override fun getString(key: String?, defValue: String?): String? =
            data[key] as? String ?: defValue

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(
            key: String?,
            defValues: MutableSet<String>?,
        ): MutableSet<String>? = (data[key] as? Set<String>)?.toMutableSet() ?: defValues

        override fun getInt(key: String?, defValue: Int): Int = data[key] as? Int ?: defValue

        override fun getLong(key: String?, defValue: Long): Long = data[key] as? Long ?: defValue

        override fun getFloat(key: String?, defValue: Float): Float =
            data[key] as? Float ?: defValue

        override fun getBoolean(key: String?, defValue: Boolean): Boolean =
            data[key] as? Boolean ?: defValue

        override fun contains(key: String?): Boolean = data.containsKey(key)

        override fun edit(): SharedPreferences.Editor =
            object : SharedPreferences.Editor {
                private val updates = mutableMapOf<String, Any?>()
                private var clear = false

                override fun putString(k: String?, v: String?) = apply { updates[k!!] = v }

                override fun putStringSet(k: String?, v: MutableSet<String>?) = apply {
                    updates[k!!] = v?.toSet()
                }

                override fun putInt(k: String?, v: Int) = apply { updates[k!!] = v }

                override fun putLong(k: String?, v: Long) = apply { updates[k!!] = v }

                override fun putFloat(k: String?, v: Float) = apply { updates[k!!] = v }

                override fun putBoolean(k: String?, v: Boolean) = apply { updates[k!!] = v }

                override fun remove(k: String?) = apply { updates[k!!] = null }

                override fun clear() = apply { clear = true }

                override fun commit(): Boolean {
                    apply()
                    return true
                }

                override fun apply() {
                    if (clear) data.clear()
                    for ((k, v) in updates) {
                        if (v == null) data.remove(k) else data[k] = v
                    }
                }
            }

        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit
    }
}
