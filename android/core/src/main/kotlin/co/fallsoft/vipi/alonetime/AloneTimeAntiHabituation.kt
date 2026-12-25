package co.fallsoft.vipi.alonetime

import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.min

/**
 * Escalating soft waiting room (`3s -> 5s -> 8s` capped at `8s`, reset on cooldown/session end).
 */
object EscalatingWaitingRoom {
    fun waitDurationSeconds(driftIndexOneBased: Int): Int {
        if (driftIndexOneBased <= 0) return 0
        val idx = min(driftIndexOneBased - 1, AloneTimeConstants.ESCALATING_WAIT_SECONDS.lastIndex)
        return AloneTimeConstants.ESCALATING_WAIT_SECONDS[idx]
    }
}

/** Variable anti-habituation micro-interrupt modalities. */
enum class MicroInterruptKind(val wireName: String) {
    HAPTIC_BREATH_4_6("haptic_breath_4_6"),
    REFLECTION_QUESTION("reflection_question"),
    FRONT_CAMERA_MIRROR("front_camera_mirror");

    companion object {
        fun fromWire(raw: String?): MicroInterruptKind? = entries.firstOrNull { it.wireName == raw }
    }
}

/** Haptic breath pacing (`4s` inhale / `6s` exhale). */
data class HapticBreathCadence(
    val inhaleSec: Int = AloneTimeConstants.HAPTIC_BREATH_INHALE_SEC,
    val exhaleSec: Int = AloneTimeConstants.HAPTIC_BREATH_EXHALE_SEC,
) {
    val totalCycleSec: Int
        get() = inhaleSec + exhaleSec
}

/** Input for deterministic anti-habituation micro-interrupt selection. */
data class MicroInterruptSelectionInput(
    val sessionSeed: String,
    val driftIndexOneBased: Int,
    val mirrorOptInEnabled: Boolean = false,
    val cameraPermissionGranted: Boolean = false,
    val previousKind: MicroInterruptKind? = null,
    val previousPromptId: String? = null,
    val previousShelfItemId: String? = null,
    val shelf: AloneTimeShelf = AloneTimeShelf(),
)

/** Deterministic micro-interrupt choice guaranteeing zero back-to-back kind or prompt repeats. */
data class MicroInterruptDecision(
    val effectiveDriftIndex: Int,
    val waitingRoomSeconds: Int,
    val kind: MicroInterruptKind,
    val breathCadence: HapticBreathCadence?,
    val reflectionPromptId: String?,
    val nextTrackedPromptId: String?,
    val suggestedShelfItemId: String?,
)

/** Seeded SHA-256 anti-habituation micro-interrupt selector matching Swift byte-for-byte. */
object AntiHabituationSelector {
    val CURATED_REFLECTION_PROMPT_IDS: List<String> =
        listOf(
            "prompt_connection_rest_or_habit",
            "prompt_body_check_shoulders",
            "prompt_shelf_off_ramp",
            "prompt_what_would_feel_restorative",
            "prompt_quick_check_intention",
            "prompt_stillness_permission",
        )

    fun select(input: MicroInterruptSelectionInput): MicroInterruptDecision {
        val effectiveDrift = max(1, input.driftIndexOneBased)
        val digest =
            MessageDigest.getInstance("SHA-256")
                .digest(
                    "vipi-alone-time-v1:${input.sessionSeed}:$effectiveDrift"
                        .toByteArray(Charsets.UTF_8)
                )

        val baseKinds = buildList {
            add(MicroInterruptKind.HAPTIC_BREATH_4_6)
            add(MicroInterruptKind.REFLECTION_QUESTION)
            if (input.mirrorOptInEnabled && input.cameraPermissionGranted) {
                add(MicroInterruptKind.FRONT_CAMERA_MIRROR)
            }
        }
        val eligibleKinds =
            if (input.previousKind != null && baseKinds.size > 1) {
                baseKinds.filter { it != input.previousKind }
            } else {
                baseKinds
            }
        val chosenKind =
            eligibleKinds[(readUInt32BE(digest, 0) % eligibleKinds.size.toLong()).toInt()]

        val eligiblePrompts =
            if (input.previousPromptId != null) {
                CURATED_REFLECTION_PROMPT_IDS.filter { it != input.previousPromptId }
            } else {
                CURATED_REFLECTION_PROMPT_IDS
            }
        val chosenPrompt =
            if (chosenKind == MicroInterruptKind.REFLECTION_QUESTION) {
                eligiblePrompts[(readUInt32BE(digest, 4) % eligiblePrompts.size.toLong()).toInt()]
            } else {
                null
            }

        val shelfItems = input.shelf.items
        val eligibleShelf =
            if (input.previousShelfItemId != null && shelfItems.size > 1) {
                shelfItems.filter { it.id != input.previousShelfItemId }
            } else {
                shelfItems
            }
        val chosenShelfId =
            if (eligibleShelf.isEmpty()) {
                null
            } else {
                eligibleShelf[(readUInt32BE(digest, 8) % eligibleShelf.size.toLong()).toInt()].id
            }

        return MicroInterruptDecision(
            effectiveDriftIndex = effectiveDrift,
            waitingRoomSeconds = EscalatingWaitingRoom.waitDurationSeconds(effectiveDrift),
            kind = chosenKind,
            breathCadence =
                if (chosenKind == MicroInterruptKind.HAPTIC_BREATH_4_6) {
                    HapticBreathCadence()
                } else {
                    null
                },
            reflectionPromptId = chosenPrompt,
            nextTrackedPromptId = chosenPrompt ?: input.previousPromptId,
            suggestedShelfItemId = chosenShelfId,
        )
    }

    private fun readUInt32BE(bytes: ByteArray, offset: Int): Long =
        ((bytes[offset].toLong() and 0xFFL) shl 24) or
            ((bytes[offset + 1].toLong() and 0xFFL) shl 16) or
            ((bytes[offset + 2].toLong() and 0xFFL) shl 8) or
            (bytes[offset + 3].toLong() and 0xFFL)
}
