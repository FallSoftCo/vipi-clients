package co.fallsoft.vipi.alonetime

import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.etiquette.LocalRoutineEngine
import co.fallsoft.vipi.etiquette.LocalRoutineSchedule
import co.fallsoft.vipi.etiquette.VipiTownVibe
import co.fallsoft.vipi.etiquette.VipiTownZone
import kotlin.math.max

/** Thread metadata evaluated when folding non-urgent chats in Sanctuary Mode. */
data class SanctuaryChatCandidate(
    val threadId: String,
    val peerId: String? = null,
    val isMeThread: Boolean = false,
    val hasUrgentBreakthrough: Boolean = false,
)

/** Input bundle for computing Living Horizon Sanctuary Mode presentation and VipiTown presence. */
data class SanctuaryPresentationInput(
    val nowMs: Long,
    val sessionState: AloneTimeSessionState,
    val schedule: LocalRoutineSchedule,
    val validatedVipPeerIds: List<String>,
    val threads: List<SanctuaryChatCandidate>,
    val shareAmbientStatus: Boolean = true,
    val ambientPreset: AloneTimeAmbientPreset = AloneTimeAmbientPreset.QUIETLY_ALONE,
    val rounding: AloneTimeRoundingGranularity = AloneTimeRoundingGranularity.THIRTY_MIN,
)

/** Resolved Sanctuary Mode UI flags and coarse privacy-rounded VipiTown status. */
data class SanctuaryPresentationState(
    val isSanctuaryActive: Boolean,
    val useWarmDesaturatedPalette: Boolean,
    val hideUnreadBadgeCounts: Boolean,
    val foldNonUrgentChats: Boolean,
    val visibleThreadIds: List<String>,
    val foldedNonUrgentChatCount: Int,
    val vipiTownZone: VipiTownZone,
    val vipiTownVibe: VipiTownVibe,
    val emittedAmbientPreset: AloneTimeAmbientPreset,
    val aloneTimeUntilMs: Long?,
)

/** Pure projector for Sanctuary Mode UI presentation and coarse VipiTown `"alone_time_until"`. */
object SanctuaryPresentationProjector {
    fun roundAloneTimeUntilMs(
        nowMs: Long,
        rawEndsAtMs: Long,
        granularity: AloneTimeRoundingGranularity,
    ): Long {
        val quantum = granularity.quantumMs
        val halfUp = ((rawEndsAtMs + (quantum / 2L)) / quantum) * quantum
        return if (halfUp <= nowMs) ((nowMs / quantum) + 1L) * quantum else halfUp
    }

    fun project(input: SanctuaryPresentationInput): SanctuaryPresentationState {
        val syncedSchedule =
            AloneTimeSessionEngine.projectOntoRoutineSchedule(
                schedule = input.schedule,
                state = input.sessionState,
                nowMs = input.nowMs,
            )
        val routineEval = LocalRoutineEngine.evaluate(syncedSchedule, input.nowMs)
        if (!input.sessionState.phase.isSanctuaryActive) {
            return SanctuaryPresentationState(
                isSanctuaryActive = false,
                useWarmDesaturatedPalette = false,
                hideUnreadBadgeCounts = false,
                foldNonUrgentChats = false,
                visibleThreadIds = input.threads.map { it.threadId },
                foldedNonUrgentChatCount = 0,
                vipiTownZone = routineEval.zone,
                vipiTownVibe = routineEval.vibe,
                emittedAmbientPreset = AloneTimeAmbientPreset.NONE,
                aloneTimeUntilMs = null,
            )
        }
        val activeVips = input.validatedVipPeerIds.take(AloneTimeConstants.MAX_VIP_PEERS).toSet()
        val visibleIds =
            input.threads
                .filter { thread ->
                    thread.isMeThread ||
                        thread.hasUrgentBreakthrough ||
                        (thread.peerId != null && thread.peerId in activeVips)
                }
                .map { it.threadId }
        val foldedCount = input.threads.size - visibleIds.size
        val sessionEnd = input.sessionState.sessionEndsAtMs
        val shouldEmitPresence =
            input.shareAmbientStatus &&
                input.ambientPreset != AloneTimeAmbientPreset.NONE &&
                sessionEnd != null &&
                sessionEnd > input.nowMs
        val rawHoldEnd =
            if (sessionEnd != null && routineEval.holdEndsAtMs != null) {
                max(sessionEnd, routineEval.holdEndsAtMs)
            } else {
                sessionEnd
            }
        val roundedUntil =
            if (shouldEmitPresence && rawHoldEnd != null) {
                roundAloneTimeUntilMs(input.nowMs, rawHoldEnd, input.rounding)
            } else {
                null
            }
        return SanctuaryPresentationState(
            isSanctuaryActive = true,
            useWarmDesaturatedPalette = true,
            hideUnreadBadgeCounts = true,
            foldNonUrgentChats = true,
            visibleThreadIds = visibleIds,
            foldedNonUrgentChatCount = foldedCount,
            vipiTownZone = routineEval.zone,
            vipiTownVibe = routineEval.vibe,
            emittedAmbientPreset =
                if (shouldEmitPresence) input.ambientPreset else AloneTimeAmbientPreset.NONE,
            aloneTimeUntilMs = roundedUntil,
        )
    }
}

/** Events updating the local-only guilt-free `"Moments Kept"` reflection ledger. */
sealed interface MomentsKeptEvent {
    data class SessionEnded(val elapsedDurationMs: Long, val epochDay: Int) : MomentsKeptEvent

    data class ShelfOffRampEnjoyed(val kind: AloneTimeShelfKind, val epochDay: Int) :
        MomentsKeptEvent

    data class UnwindJournalSaved(val epochDay: Int) : MomentsKeptEvent

    data object AccountDeletedOrErased : MomentsKeptEvent
}

/** Atomic local wipe specification executed on `AccountDeletion` or primary device sign-out. */
data class AloneTimeErasurePlan(
    val vaultKindsToWipe: Set<String> = AloneTimeConstants.ALL_LOCAL_VAULT_KINDS,
    val appGroupKeysToRemove: Set<String> = AloneTimeConstants.APP_GROUP_SNAPSHOT_KEYS,
    val stopOsDeviceActivityMonitors: Boolean = true,
    val stopAndroidSpecialUseFgs: Boolean = true,
    val clearManagedSettingsShields: Boolean = true,
)

/**
 * Local-only non-punitive `"Moments Kept"` reflection ledger.
 *
 * Strictly forbids streaks, broken-streak shame counters, missed-day tracking, or server telemetry.
 */
data class MomentsKeptLedger(
    val version: Int = VERSION,
    val quietWindowsKept: Int = 0,
    val mediaOffRampsEnjoyed: Int = 0,
    val offlineHobbiesEnjoyed: Int = 0,
    val immersionBitesEnjoyed: Int = 0,
    val unwindJournalNotesSaved: Int = 0,
    val lastUpdatedEpochDay: Int? = null,
) {
    fun apply(event: MomentsKeptEvent): MomentsKeptLedger =
        when (event) {
            is MomentsKeptEvent.SessionEnded -> {
                if (event.elapsedDurationMs >= AloneTimeConstants.MIN_MEANINGFUL_MOMENT_MS) {
                    copy(
                        quietWindowsKept = quietWindowsKept + 1,
                        lastUpdatedEpochDay = nextEpochDay(event.epochDay),
                    )
                } else {
                    this
                }
            }
            is MomentsKeptEvent.ShelfOffRampEnjoyed ->
                when (event.kind) {
                    AloneTimeShelfKind.MEDIA_QUEUE ->
                        copy(
                            mediaOffRampsEnjoyed = mediaOffRampsEnjoyed + 1,
                            lastUpdatedEpochDay = nextEpochDay(event.epochDay),
                        )
                    AloneTimeShelfKind.OFFLINE_HOBBY ->
                        copy(
                            offlineHobbiesEnjoyed = offlineHobbiesEnjoyed + 1,
                            lastUpdatedEpochDay = nextEpochDay(event.epochDay),
                        )
                    AloneTimeShelfKind.IMMERSION_BITE ->
                        copy(
                            immersionBitesEnjoyed = immersionBitesEnjoyed + 1,
                            lastUpdatedEpochDay = nextEpochDay(event.epochDay),
                        )
                }
            is MomentsKeptEvent.UnwindJournalSaved ->
                copy(
                    unwindJournalNotesSaved = unwindJournalNotesSaved + 1,
                    lastUpdatedEpochDay = nextEpochDay(event.epochDay),
                )
            MomentsKeptEvent.AccountDeletedOrErased -> EMPTY
        }

    private fun nextEpochDay(candidate: Int): Int =
        lastUpdatedEpochDay?.let { max(it, candidate) } ?: candidate

    fun toCanonicalJson(): String =
        CollabJsonValue.Obj(
                mapOf(
                    "version" to CollabJsonValue.IntNum(version.toLong()),
                    "quiet_windows_kept" to CollabJsonValue.IntNum(quietWindowsKept.toLong()),
                    "media_off_ramps_enjoyed" to
                        CollabJsonValue.IntNum(mediaOffRampsEnjoyed.toLong()),
                    "offline_hobbies_enjoyed" to
                        CollabJsonValue.IntNum(offlineHobbiesEnjoyed.toLong()),
                    "immersion_bites_enjoyed" to
                        CollabJsonValue.IntNum(immersionBitesEnjoyed.toLong()),
                    "unwind_journal_notes_saved" to
                        CollabJsonValue.IntNum(unwindJournalNotesSaved.toLong()),
                    "last_updated_epoch_day" to
                        (lastUpdatedEpochDay?.let { CollabJsonValue.IntNum(it.toLong()) }
                            ?: CollabJsonValue.Null),
                )
            )
            .toCanonicalJson()

    companion object {
        const val VERSION = 1
        val EMPTY = MomentsKeptLedger()

        private val ALLOWED_KEYS: Set<String> =
            setOf(
                "version",
                "quiet_windows_kept",
                "media_off_ramps_enjoyed",
                "offline_hobbies_enjoyed",
                "immersion_bites_enjoyed",
                "unwind_journal_notes_saved",
                "last_updated_epoch_day",
            )

        fun buildErasurePlan(): AloneTimeErasurePlan = AloneTimeErasurePlan()

        /** Parses local ledger JSON, failing closed on any punitive streak or telemetry key. */
        fun parseLocalJson(json: String): MomentsKeptLedger? {
            val obj = CollabJsonValue.parse(json) as? CollabJsonValue.Obj ?: return null
            if (!ALLOWED_KEYS.containsAll(obj.entries.keys)) return null
            val version = obj.entries["version"]?.asLongOrNull()?.toInt() ?: return null
            if (version != VERSION) return null
            val quiet = obj.entries["quiet_windows_kept"]?.asLongOrNull()?.toInt() ?: return null
            val media =
                obj.entries["media_off_ramps_enjoyed"]?.asLongOrNull()?.toInt() ?: return null
            val hobbies =
                obj.entries["offline_hobbies_enjoyed"]?.asLongOrNull()?.toInt() ?: return null
            val immersion =
                obj.entries["immersion_bites_enjoyed"]?.asLongOrNull()?.toInt() ?: return null
            val unwind =
                obj.entries["unwind_journal_notes_saved"]?.asLongOrNull()?.toInt() ?: return null
            if (quiet < 0 || media < 0 || hobbies < 0 || immersion < 0 || unwind < 0) return null
            val dayEntry = obj.entries["last_updated_epoch_day"]
            val lastDay: Int? =
                when (dayEntry) {
                    null,
                    CollabJsonValue.Null -> null
                    else -> dayEntry.asLongOrNull()?.toInt() ?: return null
                }
            return MomentsKeptLedger(
                version = version,
                quietWindowsKept = quiet,
                mediaOffRampsEnjoyed = media,
                offlineHobbiesEnjoyed = hobbies,
                immersionBitesEnjoyed = immersion,
                unwindJournalNotesSaved = unwind,
                lastUpdatedEpochDay = lastDay,
            )
        }
    }
}
