package co.fallsoft.vipi

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.lifecycle.SavedStateHandle
import co.fallsoft.vipi.app.VipiModel
import co.fallsoft.vipi.app.VipiWorkflowBoundary
import co.fallsoft.vipi.app.dismissInvitationErrorOnOutsideTap
import co.fallsoft.vipi.app.groupInvitePreviewDetailRes
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.DeletionTransport
import co.fallsoft.vipi.auth.PendingInvitation
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.computeSwipeReplyGeometry
import co.fallsoft.vipi.chat.dampedReplyTravelPx
import co.fallsoft.vipi.chat.logicalSwipeDeltaX
import co.fallsoft.vipi.chat.receiptSplitPillColors
import co.fallsoft.vipi.crypto.PrivateRecordKeyProvider
import co.fallsoft.vipi.crypto.PrivateRecordStorage
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.groups.GroupInviteLinkPreview
import co.fallsoft.vipi.groups.GroupJoinRequest
import co.fallsoft.vipi.groups.canCreateGroup
import co.fallsoft.vipi.groups.formatJoinRequestLabel
import co.fallsoft.vipi.groups.sanitizeJoinRequestText
import co.fallsoft.vipi.groups.sanitizeJoinRequestUsername
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.media.clampScrubFraction
import co.fallsoft.vipi.media.scrubFractionFromPointerX
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.ForegroundInboxEvents
import co.fallsoft.vipi.ui.VipiPalette
import co.fallsoft.vipi.ui.VipiPalettes
import java.io.File
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class A7DayOneUxUnitTest {

    private fun contrastRatio(a: Color, b: Color): Float {
        val la = a.luminance()
        val lb = b.luminance()
        return (max(la, lb) + 0.05f) / (min(la, lb) + 0.05f)
    }

    private fun joinRequest(
        displayName: String? = null,
        username: String? = null,
    ) =
        GroupJoinRequest(
            id = UUID.fromString("00000000-0000-0000-0000-000000000001"),
            userId = UUID.fromString("00000000-0000-0000-0000-000000000002"),
            createdAtMs = 1_700_000_000_000L,
            expiresAt = "2027-01-01T00:00:00Z",
            state = "join_requested",
            displayName = displayName,
            username = username,
        )

    @Test
    fun joinRequestLabelCoversAllFourCombinationsAndLtrIsolatesHandle() {
        val fallback = "Group member"

        // 1. Both display_name and username present
        assertEquals(
            "Maya Chen · \u2066@maya\u2069",
            formatJoinRequestLabel(joinRequest("Maya Chen", "maya"), fallback),
        )
        // Arabic RTL display name must keep @maya isolated as LTR
        assertEquals(
            "سارة · \u2066@maya\u2069",
            formatJoinRequestLabel(joinRequest("سارة", "maya"), fallback),
        )
        // 2. display_name only
        assertEquals(
            "Maya Chen",
            formatJoinRequestLabel(joinRequest("Maya Chen", null), fallback),
        )
        // 3. username only
        assertEquals(
            "\u2066@maya\u2069",
            formatJoinRequestLabel(joinRequest(null, "maya"), fallback),
        )
        // Leading @ on username is normalized cleanly (never @@maya)
        assertEquals(
            "\u2066@maya\u2069",
            formatJoinRequestLabel(joinRequest(null, "@maya"), fallback),
        )
        // 4. Both null
        assertEquals(fallback, formatJoinRequestLabel(joinRequest(null, null), fallback))
    }

    @Test
    fun joinRequestSanitizerStripsBidiAndControlsWhilePreservingZwnjAndZwj() {
        val persianZwnj = "مریم\u200Cجان"
        val zwjEmoji = "👩\u200D💻"
        val poisonedDisplay =
            "\u202E\u202A\u2066$persianZwnj $zwjEmoji\u0000\u0007\n\u200E\u200F\u061C\u200B\u2069"
        assertEquals("$persianZwnj $zwjEmoji", sanitizeJoinRequestText(poisonedDisplay))

        val poisonedUser = "  @\u202Emaya\u2069\u200B\n "
        assertEquals("maya", sanitizeJoinRequestUsername(poisonedUser))

        // BiDi/control-only or bare "@" values collapse to null and fall back cleanly
        assertNull(sanitizeJoinRequestText("\u202E\u2066\u2069\u0007"))
        assertNull(sanitizeJoinRequestUsername("@\u202E   "))
        assertEquals(
            "Group member",
            formatJoinRequestLabel(joinRequest("\u202E\u200B", "@\u2066\u2069"), "Group member"),
        )

        // JSON parse round-trip including explicit JSONObject.NULL fields
        val parsed =
            GroupJoinRequest.parse(
                JSONObject()
                    .put("id", "00000000-0000-0000-0000-000000000001")
                    .put("user_id", "00000000-0000-0000-0000-000000000002")
                    .put("created_at_ms", 1_700_000_000_000L)
                    .put("expires_at", "2027-01-01T00:00:00Z")
                    .put("display_name", poisonedDisplay)
                    .put("username", poisonedUser)
            )
        assertEquals("$persianZwnj $zwjEmoji", parsed.displayName)
        assertEquals("maya", parsed.username)
        val roundTrip = GroupJoinRequest.parse(parsed.json())
        assertEquals(parsed, roundTrip)

        val nullParsed =
            GroupJoinRequest.parse(
                JSONObject()
                    .put("id", "00000000-0000-0000-0000-000000000001")
                    .put("user_id", "00000000-0000-0000-0000-000000000002")
                    .put("expires_at", "2027-01-01T00:00:00Z")
                    .put("display_name", JSONObject.NULL)
                    .put("username", JSONObject.NULL)
            )
        assertNull(nullParsed.displayName)
        assertNull(nullParsed.username)
    }

    @Test
    fun soloGroupCreateAllowsValidNameWithZeroInvitees() {
        assertTrue(canCreateGroup(busy = false, name = "Weekend Trip"))
        assertTrue(canCreateGroup(busy = false, name = "  A  "))
        assertFalse(canCreateGroup(busy = false, name = ""))
        assertFalse(canCreateGroup(busy = false, name = "   "))
        assertFalse(canCreateGroup(busy = true, name = "Weekend Trip"))
    }

    @Test
    fun swipeToReplyMirrorsArrowOffsetAndTriggerDirectionInRtl() {
        // LTR: swipe right triggers positive delta, shifts right, indicator on left, arrow points
        // LEFT
        val ltrDelta = logicalSwipeDeltaX(currentX = 160f, downX = 100f, rtl = false)
        assertEquals(60f, ltrDelta, 0.001f)
        assertEquals(-60f, logicalSwipeDeltaX(currentX = 40f, downX = 100f, rtl = false), 0.001f)
        val ltrTravel = dampedReplyTravelPx(ltrDelta, outgoing = false, 44f, 76f)
        assertTrue(ltrTravel > 0f)
        val ltrGeo =
            computeSwipeReplyGeometry(
                visualTravelPx = ltrTravel,
                widthPx = 400f,
                indicatorInsetPx = 18f,
                arrowRadiusPx = 10f,
                rtl = false,
            )
        assertTrue(ltrGeo.physicalTranslationX > 0f)
        assertEquals(18f, ltrGeo.indicatorCenterX, 0.001f)
        assertTrue(ltrGeo.arrowTipX < ltrGeo.arrowTailX)
        assertTrue(ltrGeo.arrowWingX > ltrGeo.arrowTipX && ltrGeo.arrowWingX < ltrGeo.arrowTailX)

        // RTL: swipe left triggers positive delta, shifts left, indicator on right, arrow points
        // RIGHT
        val rtlDelta = logicalSwipeDeltaX(currentX = 40f, downX = 100f, rtl = true)
        assertEquals(60f, rtlDelta, 0.001f)
        assertEquals(-60f, logicalSwipeDeltaX(currentX = 160f, downX = 100f, rtl = true), 0.001f)
        val rtlTravel = dampedReplyTravelPx(rtlDelta, outgoing = false, 44f, 76f)
        assertEquals(ltrTravel, rtlTravel, 0.001f)
        val rtlGeo =
            computeSwipeReplyGeometry(
                visualTravelPx = rtlTravel,
                widthPx = 400f,
                indicatorInsetPx = 18f,
                arrowRadiusPx = 10f,
                rtl = true,
            )
        assertTrue(rtlGeo.physicalTranslationX < 0f)
        assertEquals(382f, rtlGeo.indicatorCenterX, 0.001f)
        assertTrue(rtlGeo.arrowTipX > rtlGeo.arrowTailX)
        assertTrue(rtlGeo.arrowWingX < rtlGeo.arrowTipX && rtlGeo.arrowWingX > rtlGeo.arrowTailX)
    }

    @Test
    fun invitePreviewDistinguishesInstantJoinFromApprovalAndFullGroup() {
        assertEquals(
            R.string.group_invite_link_join_instant_detail,
            groupInvitePreviewDetailRes(isFull = false, instantJoin = true),
        )
        assertEquals(
            R.string.group_invite_link_join_detail,
            groupInvitePreviewDetailRes(isFull = false, instantJoin = false),
        )
        assertEquals(
            R.string.group_invite_link_full,
            groupInvitePreviewDetailRes(isFull = true, instantJoin = true),
        )
        assertEquals(
            R.string.group_invite_link_full,
            groupInvitePreviewDetailRes(isFull = true, instantJoin = false),
        )

        val basePreview =
            JSONObject()
                .put("group_id", "00000000-0000-0000-0000-000000000010")
                .put("title", "Study Group")
                .put("member_count", 2)
                .put("expires_at", "2027-01-01T00:00:00Z")
                .put(
                    "inviter",
                    JSONObject()
                        .put("id", "00000000-0000-0000-0000-000000000020")
                        .put("username", "maya")
                        .put("display_name", "Maya"),
                )
        assertFalse(GroupInviteLinkPreview.parse(basePreview).instantJoin)
        assertTrue(
            GroupInviteLinkPreview.parse(
                    JSONObject(basePreview.toString()).put("instant_join", true)
                )
                .instantJoin
        )
    }

    @Test
    fun tabSplitViewerPillAndBusyPrimaryButtonsMeetWcagContrastAcrossAllPalettes() {
        val pill = receiptSplitPillColors()
        val backdrops =
            listOf(
                "BlackPhotoViewer" to Color.Black,
                "Light" to VipiPalettes.Light.canvas,
                "Dark" to VipiPalettes.Dark.canvas,
                "IncreasedContrastLight" to VipiPalettes.IncreasedContrastLight.canvas,
                "IncreasedContrastDark" to VipiPalettes.IncreasedContrastDark.canvas,
            )
        for ((name, backdrop) in backdrops) {
            val containerOnBackdrop = pill.container.compositeOver(backdrop)
            val borderOnContainer = pill.border.compositeOver(containerOnBackdrop)
            assertTrue(
                "Pill text contrast too low on $name",
                contrastRatio(pill.text, containerOnBackdrop) >= 4.5f,
            )
            assertTrue(
                "Pill icon contrast too low on $name",
                contrastRatio(pill.icon, containerOnBackdrop) >= 4.5f,
            )
            assertTrue(
                "Pill border contrast too low on $name",
                contrastRatio(borderOnContainer, containerOnBackdrop) >= 3.0f,
            )
        }

        // Guard against regression back to Light.action (#873852) on the dark pill (< 3:1).
        val blackPill = pill.container.compositeOver(Color.Black)
        assertTrue(contrastRatio(VipiPalettes.Light.action, blackPill) < 3.0f)

        // Verify busy primary button spinner (onPrimary on primary) passes WCAG AA/AAA everywhere.
        val palettes: List<Pair<String, VipiPalette>> =
            listOf(
                "Light" to VipiPalettes.Light,
                "Dark" to VipiPalettes.Dark,
                "IncreasedContrastLight" to VipiPalettes.IncreasedContrastLight,
                "IncreasedContrastDark" to VipiPalettes.IncreasedContrastDark,
            )
        for ((name, p) in palettes) {
            assertTrue(
                "onPrimary on primary contrast too low in $name",
                contrastRatio(p.onAction, p.action) >= 4.5f,
            )
            // Regression guard: onPrimary on default M3 disabled container (onSurface @ 12%) is
            // unreadable.
            val disabledBg = p.ink.copy(alpha = 0.12f).compositeOver(p.surface)
            assertTrue(
                "Expected default M3 disabled container to fail contrast with onPrimary in $name",
                contrastRatio(p.onAction, disabledBg) < 2.0f,
            )
        }
    }

    @Test
    fun voiceNoteScrubTrackClampsAndMirrorsRtlAndHandlesZeroWidth() {
        assertEquals(0f, clampScrubFraction(-0.5f), 0.001f)
        assertEquals(0.42f, clampScrubFraction(0.42f), 0.001f)
        assertEquals(1f, clampScrubFraction(1.7f), 0.001f)
        assertEquals(0f, clampScrubFraction(Float.NaN), 0.001f)
        assertEquals(0f, clampScrubFraction(Float.POSITIVE_INFINITY), 0.001f)
        assertEquals(0f, clampScrubFraction(Float.NEGATIVE_INFINITY), 0.001f)

        // LTR mapping
        assertEquals(0f, scrubFractionFromPointerX(0f, 200f, rtl = false), 0.001f)
        assertEquals(0.25f, scrubFractionFromPointerX(50f, 200f, rtl = false), 0.001f)
        assertEquals(1f, scrubFractionFromPointerX(200f, 200f, rtl = false), 0.001f)
        assertEquals(0f, scrubFractionFromPointerX(-20f, 200f, rtl = false), 0.001f)
        assertEquals(1f, scrubFractionFromPointerX(260f, 200f, rtl = false), 0.001f)

        // RTL mirrored mapping
        assertEquals(1f, scrubFractionFromPointerX(0f, 200f, rtl = true), 0.001f)
        assertEquals(0.75f, scrubFractionFromPointerX(50f, 200f, rtl = true), 0.001f)
        assertEquals(0f, scrubFractionFromPointerX(200f, 200f, rtl = true), 0.001f)

        // Zero / negative / NaN dimensions fail closed to 0f
        assertEquals(0f, scrubFractionFromPointerX(50f, 0f, rtl = false), 0.001f)
        assertEquals(0f, scrubFractionFromPointerX(50f, 0f, rtl = true), 0.001f)
        assertEquals(0f, scrubFractionFromPointerX(50f, -10f, rtl = false), 0.001f)
        assertEquals(0f, scrubFractionFromPointerX(Float.NaN, 200f, rtl = false), 0.001f)
        assertEquals(0f, scrubFractionFromPointerX(50f, Float.NaN, rtl = true), 0.001f)
    }

    @Test
    fun invitationErrorOutsideTapPreservesPendingInvitationAndDefersRetry() {
        val dir = Files.createTempDirectory("vipi-a7-invite").toFile()
        try {
            val prefs = InMemoryPrefs()
            val app =
                object : Application() {
                    override fun getApplicationContext(): Context = this

                    override fun getFilesDir(): File = File(dir, "files").apply { mkdirs() }

                    override fun getNoBackupFilesDir(): File =
                        File(dir, "no_backup").apply { mkdirs() }

                    override fun getCacheDir(): File = File(dir, "cache").apply { mkdirs() }

                    override fun getSystemService(name: String): Any? = null

                    override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences =
                        prefs
                }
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
            val translator =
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
                    ): String = text

                    override fun close() = Unit
                }
            val workflow =
                object : VipiWorkflowBoundary {
                    override fun transport(
                        authentication: Authentication,
                        userID: String,
                    ): ChatTransport =
                        object : ChatTransport {
                            override suspend fun request(
                                method: String,
                                path: String,
                                body: JSONObject?,
                                device: DeviceCredential?,
                                query: Map<String, String>,
                            ): JSONObject = JSONObject()
                        }

                    override fun requestPush(context: Context, registration: Boolean) = Unit

                    override fun cancelPush(context: Context) = Unit

                    override fun foregroundEvents(
                        scope: CoroutineScope,
                        authentication: Authentication,
                        chat: ChatSession,
                    ): ForegroundInboxEvents = error("unused")

                    override fun deletionTransport(
                        authentication: Authentication
                    ): DeletionTransport? = null
                }
            val model =
                VipiModel(
                    application = app,
                    savedStateHandle = SavedStateHandle(),
                    translator = translator,
                    workflow = workflow,
                    inviteRecords = invites,
                    authentication = auth,
                    tourStore = { error("unused") },
                )

            val pending = PendingInvitation(token = "tok123", owner = "user-1", isGroup = true)
            model.pendingInvitation = pending
            model.invitationError = R.string.invitation_try_again

            // Accidental outside tap / Back on retryable error must NOT discard pendingInvitation
            // and MUST defer auto-retry to avoid immediately re-popping the dialog offline.
            dismissInvitationErrorOnOutsideTap(model, isRetryable = true)
            assertNotNull(model.pendingInvitation)
            assertEquals("tok123", model.pendingInvitation?.token)
            assertNull(model.invitationError)
            assertTrue(model.invitationDeferred)

            // Explicit Retry clears invitationDeferred and increments invitationAttempt.
            val prevAttempt = model.invitationAttempt
            model.retryInvitation()
            assertFalse(model.invitationDeferred)
            assertEquals(prevAttempt + 1, model.invitationAttempt)

            // Explicit Cancel (discard = true) removes pendingInvitation intentionally.
            model.invitationError = R.string.invitation_try_again
            model.dismissInvitationError(discard = true)
            assertNull(model.pendingInvitation)
            assertNull(model.invitationError)
            assertFalse(model.invitationDeferred)
        } finally {
            dir.deleteRecursively()
        }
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
