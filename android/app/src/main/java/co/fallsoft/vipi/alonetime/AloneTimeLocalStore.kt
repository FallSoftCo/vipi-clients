package co.fallsoft.vipi.alonetime

import android.content.Context
import android.content.SharedPreferences
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import co.fallsoft.vipi.R
import co.fallsoft.vipi.etiquette.LocalRoutineEngine
import co.fallsoft.vipi.etiquette.LocalRoutineSchedule
import co.fallsoft.vipi.etiquette.VipiTownVibe
import co.fallsoft.vipi.etiquette.VipiTownZone
import java.io.File
import java.io.FileOutputStream
import java.lang.ref.WeakReference
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import org.json.JSONArray
import org.json.JSONObject

/** Tier 1 Alone Time duration presets (`25m`, `45m`, `90m`, `Until morning`). */
enum class AloneTimeDurationPreset(
    val wireId: String,
    @StringRes val labelRes: Int,
    private val fixedDurationMs: Long?,
) {
    MINUTES_25("25m", R.string.alone_time_preset_25m, 25L * 60_000L),
    MINUTES_45("45m", R.string.alone_time_preset_45m, 45L * 60_000L),
    MINUTES_90("90m", R.string.alone_time_preset_90m, 90L * 60_000L),
    UNTIL_MORNING("until_morning", R.string.alone_time_preset_until_morning, null);

    fun resolveDurationMs(nowMs: Long, zoneId: ZoneId = ZoneId.systemDefault()): Long {
        if (fixedDurationMs != null) return fixedDurationMs
        val zdt = Instant.ofEpochMilli(nowMs).atZone(zoneId)
        val localDate = zdt.toLocalDate()
        val morningTodayMs = LocalRoutineEngine.resolveLocalDateMinuteMs(localDate, 7 * 60, zoneId)
        val targetMorningMs =
            if (morningTodayMs > nowMs + AloneTimeConstants.MIN_SESSION_DURATION_MS) {
                morningTodayMs
            } else {
                LocalRoutineEngine.resolveLocalDateMinuteMs(localDate.plusDays(1), 7 * 60, zoneId)
            }
        return (targetMorningMs - nowMs).coerceIn(
            AloneTimeConstants.MIN_SESSION_DURATION_MS,
            AloneTimeConstants.MAX_SESSION_DURATION_MS,
        )
    }

    companion object {
        fun fromWire(raw: String?): AloneTimeDurationPreset =
            entries.firstOrNull { it.wireId == raw } ?: MINUTES_45
    }
}

/**
 * Local-only persistence and state coordinator for Floor `-1 →` **Alone Time** (Tier 1 zero-perm
 * restorative downtime guardian).
 *
 * Delegates 100% of state transitions, VIP cap validation (`<= 2`), restorative shelf validation
 * (`<= 3`), Sanctuary presentation projection, anti-habituation rotation, and non-punitive `Moments
 * Kept` accounting to `:core` (`co.fallsoft.vipi.alonetime.*`).
 */
class AloneTimeLocalStore(
    private val noBackupFilesDir: File,
    private val prefs: SharedPreferences? = null,
    private val selfPeerId: String = "self",
    private val zoneIdProvider: () -> ZoneId = ZoneId::systemDefault,
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val persistExecutor: Executor = defaultPersistExecutor,
) {
    var selectedPreset by mutableStateOf(AloneTimeDurationPreset.MINUTES_45)
        private set

    var sessionState by mutableStateOf(AloneTimeSessionState())
        private set

    var vipPeerIds by mutableStateOf<List<String>>(emptyList())
        private set

    var lastVipRejections by mutableStateOf<List<AloneTimeVipRejection>>(emptyList())
        private set

    var shelf by mutableStateOf(defaultRestorativeShelf())
        private set

    var momentsLedger by mutableStateOf(MomentsKeptLedger.EMPTY)
        private set

    var activeMicroInterrupt by mutableStateOf<MicroInterruptDecision?>(null)
        private set

    var ambientPreset by mutableStateOf(AloneTimeAmbientPreset.QUIETLY_ALONE)
        private set

    var shareAmbientStatus by mutableStateOf(true)
        private set

    private var trackedPromptId: String? = null
    private var trackedInterruptKind: MicroInterruptKind? = null
    private var trackedShelfItemId: String? = null
    private var accountedSessionStartMs: Long? = null
    private var shortOverrideEndsAtMs: Long? = null

    init {
        registerInstance(this)
        loadFromDisk()
    }

    fun selectPreset(preset: AloneTimeDurationPreset) {
        selectedPreset = preset
    }

    fun startSession(
        preset: AloneTimeDurationPreset = selectedPreset,
        nowMs: Long = clockMs(),
    ): AloneTimeSessionState {
        selectedPreset = preset
        return startSessionWithDuration(
            durationMs = preset.resolveDurationMs(nowMs, zoneIdProvider()),
            nowMs = nowMs,
        )
    }

    fun startSessionWithDuration(
        durationMs: Long,
        nowMs: Long = clockMs(),
    ): AloneTimeSessionState {
        val safeRequestedMs =
            durationMs.coerceIn(60_000L, AloneTimeConstants.MAX_SESSION_DURATION_MS)
        shortOverrideEndsAtMs =
            if (safeRequestedMs < AloneTimeConstants.MIN_SESSION_DURATION_MS) {
                nowMs + safeRequestedMs
            } else {
                null
            }
        val engineDurationMs =
            safeRequestedMs.coerceIn(
                AloneTimeConstants.MIN_SESSION_DURATION_MS,
                AloneTimeConstants.MAX_SESSION_DURATION_MS,
            )
        accountedSessionStartMs = null
        activeMicroInterrupt = null
        sessionState =
            AloneTimeSessionEngine.step(
                state = sessionState,
                event =
                    AloneTimeSessionEvent.ManualStart(
                        nowMs = nowMs,
                        durationMs = engineDurationMs,
                        zone = VipiTownZone.HOME,
                        vibe = VipiTownVibe.QUIET,
                    ),
            )
        persistVaultKind(KIND_SESSION, serializeSessionJson())
        publishGateSnapshot()
        return sessionState
    }

    fun gateSnapshot(): AloneTimeSanctuaryGateSnapshot =
        AloneTimeSanctuaryGateSnapshot(
            isActive = sessionState.phase.isSanctuaryActive,
            vipPeerIds =
                vipPeerIds.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet(),
            expiresAtMs = shortOverrideEndsAtMs ?: sessionState.sessionEndsAtMs,
        )

    private fun publishGateSnapshot() {
        AloneTimeSanctuaryGate.publish(gateSnapshot(), prefs)
    }

    fun earlyExitOneTap(nowMs: Long = clockMs()): AloneTimeSessionState {
        recordMeaningfulWindowIfEligible(nowMs)
        activeMicroInterrupt = null
        shortOverrideEndsAtMs = null
        sessionState =
            AloneTimeSessionEngine.step(
                state = sessionState,
                event =
                    AloneTimeSessionEvent.EarlyExitOneTap(
                        nowMs = nowMs,
                        cooldownDurationMs = AloneTimeConstants.EARLY_EXIT_AUTO_COOLDOWN_MS,
                    ),
            )
        persistVaultKind(KIND_SESSION, serializeSessionJson())
        persistVaultKind(KIND_COOLDOWN, serializeCooldownJson())
        publishGateSnapshot()
        return sessionState
    }

    fun requestQuickCheckPass(nowMs: Long = clockMs()): AloneTimeSessionState {
        sessionState =
            AloneTimeSessionEngine.step(
                state = sessionState,
                event = AloneTimeSessionEvent.RequestQuickCheckPass(nowMs = nowMs),
            )
        if (sessionState.phase == AloneTimePhase.RE_ENTRY_REFLECTION) {
            selectNextMicroInterrupt(nowMs)
        }
        persistVaultKind(KIND_SESSION, serializeSessionJson())
        return sessionState
    }

    fun recordDriftAndSelectInterrupt(
        nowMs: Long = clockMs(),
        mirrorOptInEnabled: Boolean = false,
        cameraPermissionGranted: Boolean = false,
    ): MicroInterruptDecision? {
        sessionState =
            AloneTimeSessionEngine.step(
                state = sessionState,
                event = AloneTimeSessionEvent.RecordDriftDetected(nowMs = nowMs),
            )
        if (sessionState.phase != AloneTimePhase.ACTIVE) return null
        persistVaultKind(KIND_SESSION, serializeSessionJson())
        return selectNextMicroInterrupt(
            nowMs = nowMs,
            mirrorOptInEnabled = mirrorOptInEnabled,
            cameraPermissionGranted = cameraPermissionGranted,
        )
    }

    fun advanceClock(
        nowMs: Long = clockMs(),
        enableEndWindowReflection: Boolean = true,
    ): AloneTimeSessionState {
        val prevState = sessionState
        val prevShortEnd = shortOverrideEndsAtMs
        val wasActive = sessionState.phase.isSanctuaryActive
        val shortEnd = shortOverrideEndsAtMs
        val endedTarget = shortEnd ?: sessionState.sessionEndsAtMs
        val shortExpired = wasActive && shortEnd != null && nowMs >= shortEnd
        if (wasActive && endedTarget != null && nowMs >= endedTarget) {
            recordMeaningfulWindowIfEligible(endedTarget)
        }
        val engineNowMs =
            if (shortExpired) {
                shortOverrideEndsAtMs = null
                sessionState.sessionEndsAtMs ?: nowMs
            } else {
                nowMs
            }
        sessionState =
            AloneTimeSessionEngine.step(
                state = sessionState,
                event =
                    AloneTimeSessionEvent.AdvanceClock(
                        nowMs = engineNowMs,
                        enableEndWindowReflection = enableEndWindowReflection,
                    ),
            )
        if (!sessionState.phase.isSanctuaryActive) {
            shortOverrideEndsAtMs = null
        }
        if (sessionState != prevState || shortOverrideEndsAtMs != prevShortEnd) {
            persistVaultKind(KIND_SESSION, serializeSessionJson())
            persistVaultKind(KIND_COOLDOWN, serializeCooldownJson())
            publishGateSnapshot()
        }
        return sessionState
    }

    fun syncWithRoutine(
        schedule: LocalRoutineSchedule,
        nowMs: Long = clockMs(),
        autoActivateOnAlertHold: Boolean = true,
    ): AloneTimeSessionState {
        sessionState =
            AloneTimeSessionEngine.step(
                state = sessionState,
                event =
                    AloneTimeSessionEvent.SyncWithLocalRoutine(
                        nowMs = nowMs,
                        schedule = schedule,
                        autoActivateOnAlertHold = autoActivateOnAlertHold,
                    ),
            )
        persistVaultKind(KIND_SESSION, serializeSessionJson())
        publishGateSnapshot()
        return sessionState
    }

    fun configureVipPeers(candidates: List<AloneTimeVipCandidate>): AloneTimeVipValidationResult {
        val validated = AloneTimeVipPolicy.validateCandidates(selfPeerId, candidates)
        vipPeerIds = validated.acceptedPeerIds
        lastVipRejections = validated.rejected
        val json = JSONObject().put("vip_peer_ids", JSONArray(vipPeerIds))
        persistVaultKind(KIND_VIP_PEERS, json)
        publishGateSnapshot()
        return validated
    }

    fun configureShelf(candidates: List<AloneTimeShelfItem>): AloneTimeShelfValidationResult {
        val validated = AloneTimeShelfValidator.buildShelf(candidates)
        shelf = validated.shelf
        persistVaultKind(KIND_SHELF, serializeShelfJson())
        return validated
    }

    fun recordShelfOffRampEnjoyed(kind: AloneTimeShelfKind, nowMs: Long = clockMs()) {
        val epochDay = epochDayAt(nowMs)
        momentsLedger = momentsLedger.apply(MomentsKeptEvent.ShelfOffRampEnjoyed(kind, epochDay))
        persistMomentsLedger()
    }

    fun completeReflectionAndSaveUnwindNote(
        noteText: String,
        nowMs: Long = clockMs(),
        onForwardNoteToMe: (String) -> Unit = {},
    ) {
        val cleaned = noteText.trim()
        if (cleaned.isNotEmpty()) {
            momentsLedger =
                momentsLedger.apply(MomentsKeptEvent.UnwindJournalSaved(epochDayAt(nowMs)))
            persistMomentsLedger()
            onForwardNoteToMe(cleaned)
        }
        if (sessionState.phase == AloneTimePhase.RE_ENTRY_REFLECTION) {
            shortOverrideEndsAtMs = null
            sessionState =
                AloneTimeSessionEngine.step(
                    state = sessionState,
                    event = AloneTimeSessionEvent.CompleteReflection(nowMs = nowMs),
                )
            persistVaultKind(KIND_SESSION, serializeSessionJson())
        }
        activeMicroInterrupt = null
        publishGateSnapshot()
    }

    fun projectSanctuary(
        schedule: LocalRoutineSchedule,
        threads: List<SanctuaryChatCandidate> = emptyList(),
        nowMs: Long = clockMs(),
    ): SanctuaryPresentationState =
        SanctuaryPresentationProjector.project(
            SanctuaryPresentationInput(
                nowMs = nowMs,
                sessionState = sessionState,
                schedule = schedule,
                validatedVipPeerIds = vipPeerIds,
                threads = threads,
                shareAmbientStatus = shareAmbientStatus,
                ambientPreset = ambientPreset,
                rounding = AloneTimeRoundingGranularity.THIRTY_MIN,
            )
        )

    fun activeSessionEndsAtMs(): Long? = shortOverrideEndsAtMs ?: sessionState.sessionEndsAtMs

    fun remainingSessionMinutes(nowMs: Long = clockMs()): Int {
        val endMs = activeSessionEndsAtMs() ?: return 0
        val remMs = (endMs - nowMs).coerceAtLeast(0L)
        return ((remMs + 59_999L) / 60_000L).toInt()
    }

    fun remainingSessionSeconds(nowMs: Long = clockMs()): Int {
        val endMs = activeSessionEndsAtMs() ?: return 0
        val remMs = (endMs - nowMs).coerceAtLeast(0L)
        return ((remMs + 999L) / 1_000L).toInt()
    }

    fun remainingSessionFraction(nowMs: Long = clockMs()): Float {
        if (!sessionState.phase.isSanctuaryActive) return 1f
        val startMs = sessionState.sessionStartedAtMs ?: return 1f
        val endMs = activeSessionEndsAtMs() ?: return 1f
        val totalMs = (endMs - startMs).coerceAtLeast(1L)
        return ((endMs - nowMs).toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
    }

    fun remainingCooldownMinutes(nowMs: Long = clockMs()): Int {
        val endMs = sessionState.cooldownEndsAtMs ?: return 0
        val remMs = (endMs - nowMs).coerceAtLeast(0L)
        return ((remMs + 59_999L) / 60_000L).toInt()
    }

    private fun selectNextMicroInterrupt(
        nowMs: Long,
        mirrorOptInEnabled: Boolean = false,
        cameraPermissionGranted: Boolean = false,
    ): MicroInterruptDecision {
        val seed = "${sessionState.sessionStartedAtMs ?: nowMs}"
        val decision =
            AntiHabituationSelector.select(
                MicroInterruptSelectionInput(
                    sessionSeed = seed,
                    driftIndexOneBased = sessionState.driftCountInWindow.coerceAtLeast(1),
                    mirrorOptInEnabled = mirrorOptInEnabled,
                    cameraPermissionGranted = cameraPermissionGranted,
                    previousKind = trackedInterruptKind,
                    previousPromptId = trackedPromptId,
                    previousShelfItemId = trackedShelfItemId,
                    shelf = shelf,
                )
            )
        trackedInterruptKind = decision.kind
        trackedPromptId = decision.nextTrackedPromptId
        trackedShelfItemId = decision.suggestedShelfItemId ?: trackedShelfItemId
        activeMicroInterrupt = decision
        return decision
    }

    private fun recordMeaningfulWindowIfEligible(endTimestampMs: Long) {
        val started = sessionState.sessionStartedAtMs ?: return
        if (!sessionState.phase.isSanctuaryActive) return
        if (accountedSessionStartMs == started) return
        accountedSessionStartMs = started
        val elapsed = (endTimestampMs - started).coerceAtLeast(0L)
        val updated =
            momentsLedger.apply(
                MomentsKeptEvent.SessionEnded(
                    elapsedDurationMs = elapsed,
                    epochDay = epochDayAt(endTimestampMs),
                )
            )
        if (updated != momentsLedger) {
            momentsLedger = updated
            persistMomentsLedger()
        }
    }

    private fun epochDayAt(nowMs: Long): Int =
        Instant.ofEpochMilli(nowMs).atZone(zoneIdProvider()).toLocalDate().toEpochDay().toInt()

    internal fun resetInMemoryForErasure() {
        sessionState =
            AloneTimeSessionEngine.step(
                sessionState,
                AloneTimeSessionEvent.AccountSignedOutOrErased,
            )
        momentsLedger = momentsLedger.apply(MomentsKeptEvent.AccountDeletedOrErased)
        vipPeerIds = emptyList()
        lastVipRejections = emptyList()
        shelf = defaultRestorativeShelf()
        activeMicroInterrupt = null
        selectedPreset = AloneTimeDurationPreset.MINUTES_45
        trackedPromptId = null
        trackedInterruptKind = null
        trackedShelfItemId = null
        accountedSessionStartMs = null
        shortOverrideEndsAtMs = null
        AloneTimeSanctuaryGate.clearInMemory()
    }

    private fun storeDir(): File = File(noBackupFilesDir, DIR_NAME)

    private fun fileForKind(vaultKind: String): File = File(storeDir(), "$vaultKind.json")

    private fun persistVaultKind(vaultKind: String, json: JSONObject) {
        writeAtomicText(fileForKind(vaultKind), json.toString())
    }

    private fun persistMomentsLedger() {
        writeAtomicText(fileForKind(KIND_LEDGER), momentsLedger.toCanonicalJson())
    }

    private fun writeAtomicText(target: File, content: String) {
        val dirKey = dirKeyFor(noBackupFilesDir)
        val capturedEpoch = erasureEpochFor(dirKey)
        persistExecutor.execute {
            synchronized(diskWriteLock) {
                if (erasureEpochFor(dirKey) != capturedEpoch) return@execute
                writeAtomicTextSync(target, content)
            }
        }
    }

    internal fun flushPendingWrites(timeoutMs: Long = 2_000L) {
        val latch = CountDownLatch(1)
        persistExecutor.execute { latch.countDown() }
        runCatching { latch.await(timeoutMs, TimeUnit.MILLISECONDS) }
    }

    private fun loadFromDisk() {
        val ledgerFile = fileForKind(KIND_LEDGER)
        if (ledgerFile.isFile) {
            val parsed =
                try {
                    MomentsKeptLedger.parseLocalJson(ledgerFile.readText(Charsets.UTF_8))
                } catch (err: Exception) {
                    null
                }
            if (parsed != null) momentsLedger = parsed
        }
        val vipFile = fileForKind(KIND_VIP_PEERS)
        if (vipFile.isFile) {
            try {
                val arr = JSONObject(vipFile.readText(Charsets.UTF_8)).optJSONArray("vip_peer_ids")
                if (arr != null) {
                    val loaded = ArrayList<String>()
                    for (i in 0 until minOf(arr.length(), AloneTimeConstants.MAX_VIP_PEERS)) {
                        val id = arr.optString(i, "").trim()
                        if (id.isNotEmpty() && id != selfPeerId && id !in loaded) loaded += id
                    }
                    vipPeerIds = loaded
                }
            } catch (err: Exception) {
                vipPeerIds = emptyList()
            }
        }
        val shelfFile = fileForKind(KIND_SHELF)
        if (shelfFile.isFile) {
            restoreShelfFromFile(shelfFile)
        }
        val sessionFile = fileForKind(KIND_SESSION)
        if (sessionFile.isFile) {
            restoreSessionFromFile(sessionFile)
        }
        publishGateSnapshot()
    }

    private fun restoreShelfFromFile(file: File) {
        try {
            val arr = JSONObject(file.readText(Charsets.UTF_8)).optJSONArray("items") ?: return
            val items = ArrayList<AloneTimeShelfItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val kind = AloneTimeShelfKind.fromWire(obj.optString("kind", "")) ?: continue
                items +=
                    AloneTimeShelfItem(
                        id = obj.optString("id", ""),
                        kind = kind,
                        targetRef = obj.optString("target_ref", ""),
                        durationMinutes = obj.optInt("duration_min", 15),
                    )
            }
            val validated = AloneTimeShelfValidator.buildShelf(items)
            if (validated.shelf.items.isNotEmpty()) shelf = validated.shelf
        } catch (err: Exception) {
            shelf = defaultRestorativeShelf()
        }
    }

    private fun restoreSessionFromFile(file: File) {
        try {
            val obj = JSONObject(file.readText(Charsets.UTF_8))
            val phase = AloneTimePhase.fromWire(obj.optString("phase", "")) ?: return
            val source =
                AloneTimeActivationSource.fromWire(obj.optString("source", ""))
                    ?: AloneTimeActivationSource.NONE
            selectedPreset = AloneTimeDurationPreset.fromWire(obj.optString("preset", ""))
            shortOverrideEndsAtMs = obj.optLong("short_override_ends_ms", -1L).takeIf { it > 0L }
            sessionState =
                AloneTimeSessionState(
                    phase = phase,
                    source = source,
                    zone = VipiTownZone.fromWire(obj.optString("zone", "")) ?: VipiTownZone.HOME,
                    vibe = VipiTownVibe.fromWire(obj.optString("vibe", "")) ?: VipiTownVibe.QUIET,
                    sessionStartedAtMs = obj.optLong("started_ms", -1L).takeIf { it >= 0L },
                    sessionEndsAtMs = obj.optLong("ends_ms", -1L).takeIf { it >= 0L },
                    quickCheckEndsAtMs =
                        obj.optLong("quick_check_ends_ms", -1L).takeIf { it >= 0L },
                    quickChecksUsedInWindow = obj.optInt("quick_checks_used", 0),
                    cooldownEndsAtMs = obj.optLong("cooldown_ends_ms", -1L).takeIf { it >= 0L },
                    dismissedRoutineHoldEndsAtMs =
                        obj.optLong("dismissed_hold_ends_ms", -1L).takeIf { it >= 0L },
                    driftCountInWindow = obj.optInt("drift_count", 0),
                    pendingUnwindJournalOffer = obj.optBoolean("pending_unwind", false),
                )
        } catch (err: Exception) {
            sessionState = AloneTimeSessionState()
        }
    }

    private fun serializeSessionJson(): JSONObject =
        JSONObject()
            .put("phase", sessionState.phase.wireName)
            .put("source", sessionState.source.wireName)
            .put("preset", selectedPreset.wireId)
            .put("zone", sessionState.zone.wireName)
            .put("vibe", sessionState.vibe.wireName)
            .put("started_ms", sessionState.sessionStartedAtMs ?: -1L)
            .put("ends_ms", sessionState.sessionEndsAtMs ?: -1L)
            .put("short_override_ends_ms", shortOverrideEndsAtMs ?: -1L)
            .put("quick_check_ends_ms", sessionState.quickCheckEndsAtMs ?: -1L)
            .put("quick_checks_used", sessionState.quickChecksUsedInWindow)
            .put("cooldown_ends_ms", sessionState.cooldownEndsAtMs ?: -1L)
            .put("dismissed_hold_ends_ms", sessionState.dismissedRoutineHoldEndsAtMs ?: -1L)
            .put("drift_count", sessionState.driftCountInWindow)
            .put("pending_unwind", sessionState.pendingUnwindJournalOffer)

    private fun serializeCooldownJson(): JSONObject =
        JSONObject()
            .put("cooldown_ends_ms", sessionState.cooldownEndsAtMs ?: -1L)
            .put("dismissed_hold_ends_ms", sessionState.dismissedRoutineHoldEndsAtMs ?: -1L)

    private fun serializeShelfJson(): JSONObject {
        val arr = JSONArray()
        for (item in shelf.items) {
            arr.put(
                JSONObject()
                    .put("id", item.id)
                    .put("kind", item.kind.wireName)
                    .put("target_ref", item.targetRef)
                    .put("duration_min", item.durationMinutes)
            )
        }
        return JSONObject().put("items", arr)
    }

    companion object {
        const val DIR_NAME = "alone-time"
        const val PREFS_NAME = "alone_time_prefs"
        private const val KIND_SESSION = "alone-time-session"
        private const val KIND_COOLDOWN = "alone-time-cooldown"
        private const val KIND_SHELF = "alone-time-shelf"
        private const val KIND_VIP_PEERS = "alone-time-vip-peers"
        private const val KIND_LEDGER = "alone-time-moments-ledger"

        private val registryLock = Any()
        private val diskWriteLock = Any()
        private val dirErasureEpochs = HashMap<String, AtomicLong>()
        private val liveStores = ArrayList<WeakReference<AloneTimeLocalStore>>()
        private val defaultPersistExecutor: Executor =
            Executors.newSingleThreadExecutor { runnable ->
                Thread(runnable, "vipi-alone-time-io").apply { isDaemon = true }
            }

        private fun dirKeyFor(noBackupFilesDir: File): String = runCatching {
            noBackupFilesDir.canonicalPath
        }
            .getOrElse { noBackupFilesDir.path }

        private fun erasureEpochFor(dirKey: String): Long =
            synchronized(diskWriteLock) {
                dirErasureEpochs.getOrPut(dirKey) { AtomicLong(0L) }.get()
            }

        private fun bumpErasureEpoch(dirKey: String) {
            synchronized(diskWriteLock) {
                dirErasureEpochs.getOrPut(dirKey) { AtomicLong(0L) }.incrementAndGet()
            }
        }

        private fun writeAtomicTextSync(target: File, content: String) {
            val dir = target.parentFile ?: return
            if (!dir.exists() && !dir.mkdirs()) return
            val tmp = File(dir, "${target.name}.tmp")
            try {
                FileOutputStream(tmp).use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                    out.flush()
                    out.fd.sync()
                }
                if (target.exists() && !target.delete()) {
                    tmp.delete()
                    return
                }
                if (!tmp.renameTo(target)) {
                    tmp.delete()
                }
            } catch (err: Exception) {
                tmp.delete()
            }
        }

        fun defaultRestorativeShelf(): AloneTimeShelf =
            AloneTimeShelfValidator.buildShelf(
                    listOf(
                        AloneTimeShelfItem(
                            id = "queued_tracks",
                            kind = AloneTimeShelfKind.MEDIA_QUEUE,
                            targetRef = "saved_queue",
                            durationMinutes = 20,
                        ),
                        AloneTimeShelfItem(
                            id = "read_offline",
                            kind = AloneTimeShelfKind.OFFLINE_HOBBY,
                            targetRef = "read_book",
                            durationMinutes = 25,
                        ),
                        AloneTimeShelfItem(
                            id = "calm_grammar_bite",
                            kind = AloneTimeShelfKind.IMMERSION_BITE,
                            targetRef = "es",
                            durationMinutes = 3,
                        ),
                    )
                )
                .shelf

        fun fromContext(
            context: Context,
            selfPeerId: String = "self",
            clockMs: () -> Long = System::currentTimeMillis,
        ): AloneTimeLocalStore {
            val appCtx = context.applicationContext
            return AloneTimeLocalStore(
                noBackupFilesDir = appCtx.noBackupFilesDir,
                prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
                selfPeerId = selfPeerId,
                clockMs = clockMs,
            )
        }

        private fun registerInstance(store: AloneTimeLocalStore) {
            synchronized(registryLock) {
                liveStores.removeAll { it.get() == null }
                liveStores.add(WeakReference(store))
            }
        }

        fun clearForAccountDeletion(context: Context) {
            val appCtx = context.applicationContext
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            clearForAccountDeletion(appCtx.noBackupFilesDir, prefs)
            val dataDir = appCtx.filesDir?.parentFile
            if (dataDir != null) {
                val sharedPrefsXml = File(dataDir, "shared_prefs/$PREFS_NAME.xml")
                if (sharedPrefsXml.exists()) {
                    sharedPrefsXml.delete()
                }
            }
        }

        private fun flushDefaultPersistExecutor(timeoutMs: Long = 2_000L) {
            val latch = CountDownLatch(1)
            defaultPersistExecutor.execute { latch.countDown() }
            runCatching { latch.await(timeoutMs, TimeUnit.MILLISECONDS) }
        }

        fun clearForAccountDeletion(noBackupFilesDir: File, prefs: SharedPreferences?) {
            val plan = MomentsKeptLedger.buildErasurePlan()
            val dirKey = dirKeyFor(noBackupFilesDir)
            bumpErasureEpoch(dirKey)
            val active =
                synchronized(registryLock) {
                    val list = liveStores.mapNotNull { it.get() }
                    liveStores.removeAll { it.get() == null }
                    list
                }
            var drainedAny = false
            for (store in active) {
                if (dirKeyFor(store.noBackupFilesDir) == dirKey) {
                    store.resetInMemoryForErasure()
                    store.flushPendingWrites()
                    drainedAny = true
                }
            }
            if (!drainedAny) {
                flushDefaultPersistExecutor()
            }
            AloneTimeSanctuaryGate.clearInMemory()
            synchronized(diskWriteLock) {
                if (prefs != null) {
                    val editor = prefs.edit()
                    for (key in plan.appGroupKeysToRemove) editor.remove(key)
                    for (kind in plan.vaultKindsToWipe) editor.remove(kind)
                    editor.clear().commit()
                }
                val dir = File(noBackupFilesDir, DIR_NAME)
                if (dir.exists()) {
                    for (kind in plan.vaultKindsToWipe) {
                        File(dir, "$kind.json").delete()
                    }
                    check(dir.deleteRecursively()) {
                        "AloneTimeLocalStore local cleanup incomplete"
                    }
                }
                bumpErasureEpoch(dirKey)
            }
        }
    }
}
