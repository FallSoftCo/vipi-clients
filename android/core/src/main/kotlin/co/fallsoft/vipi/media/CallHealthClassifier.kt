package co.fallsoft.vipi.media

/**
 * Exact 24-byte big-endian `vipi-health` SCTP DataChannel binary packet codec and bidirectional
 * anti-`"Can you hear me?"` audio-path health classifier (matches iOS byte-for-byte).
 *
 * Wire layout (24 bytes, network byte order / big-endian):
 * - `[0..1]` uint16 magic `0x5648` (`"VH"`)
 * - `[2]` uint8 version `1`
 * - `[3]` uint8 flags (`bit0=local_vad`, `bit1=local_muted`, `bit2=bt_route`,
 *   `bit3=zero_pcm_fault`)
 * - `[4..7]` uint32 seq
 * - `[8..11]` uint32 echo_seq
 * - `[12..13]` uint16 rx_audio_pkts_500ms
 * - `[14..15]` uint16 rx_loss_permille
 * - `[16..17]` uint16 concealed_ms_500ms
 * - `[18..19]` uint16 rtt_ms
 * - `[20..23]` uint32 sent_mono_ms
 */
data class CallHealthPacket(
    val localVad: Boolean,
    val localMuted: Boolean,
    val btRoute: Boolean,
    val zeroPcmFault: Boolean,
    val seq: Long,
    val echoSeq: Long,
    val rxAudioPkts500ms: Int,
    val rxLossPermille: Int,
    val concealedMs500ms: Int,
    val rttMs: Int,
    val sentMonoMs: Long,
) {
    val flagsByte: Int
        get() {
            var f = 0
            if (localVad) f = f or FLAG_LOCAL_VAD
            if (localMuted) f = f or FLAG_LOCAL_MUTED
            if (btRoute) f = f or FLAG_BT_ROUTE
            if (zeroPcmFault) f = f or FLAG_ZERO_PCM_FAULT
            return f
        }

    fun encode(): ByteArray {
        val out = ByteArray(PACKET_SIZE_BYTES)
        putUint16Be(out, 0, MAGIC)
        out[2] = VERSION.toByte()
        out[3] = (flagsByte and 0xFF).toByte()
        putUint32Be(out, 4, seq)
        putUint32Be(out, 8, echoSeq)
        putUint16Be(out, 12, rxAudioPkts500ms.coerceIn(0, 0xFFFF))
        putUint16Be(out, 14, rxLossPermille.coerceIn(0, 1_000))
        putUint16Be(out, 16, concealedMs500ms.coerceIn(0, 0xFFFF))
        putUint16Be(out, 18, rttMs.coerceIn(0, 0xFFFF))
        putUint32Be(out, 20, sentMonoMs)
        return out
    }

    companion object {
        const val PACKET_SIZE_BYTES = 24
        const val MAGIC = 0x5648
        const val VERSION = 1
        const val DATA_CHANNEL_LABEL = "vipi-health"
        const val CLIPS_DATA_CHANNEL_LABEL = "vipi-clips"

        const val FLAG_LOCAL_VAD = 1 shl 0
        const val FLAG_LOCAL_MUTED = 1 shl 1
        const val FLAG_BT_ROUTE = 1 shl 2
        const val FLAG_ZERO_PCM_FAULT = 1 shl 3

        fun decode(bytes: ByteArray): CallHealthPacket? {
            if (bytes.size != PACKET_SIZE_BYTES) return null
            if (readUint16Be(bytes, 0) != MAGIC) return null
            if ((bytes[2].toInt() and 0xFF) != VERSION) return null
            val flags = bytes[3].toInt() and 0xFF
            return CallHealthPacket(
                localVad = (flags and FLAG_LOCAL_VAD) != 0,
                localMuted = (flags and FLAG_LOCAL_MUTED) != 0,
                btRoute = (flags and FLAG_BT_ROUTE) != 0,
                zeroPcmFault = (flags and FLAG_ZERO_PCM_FAULT) != 0,
                seq = readUint32Be(bytes, 4),
                echoSeq = readUint32Be(bytes, 8),
                rxAudioPkts500ms = readUint16Be(bytes, 12),
                rxLossPermille = readUint16Be(bytes, 14).coerceIn(0, 1_000),
                concealedMs500ms = readUint16Be(bytes, 16),
                rttMs = readUint16Be(bytes, 18),
                sentMonoMs = readUint32Be(bytes, 20),
            )
        }

        private fun putUint16Be(buf: ByteArray, offset: Int, value: Int) {
            buf[offset] = ((value ushr 8) and 0xFF).toByte()
            buf[offset + 1] = (value and 0xFF).toByte()
        }

        private fun putUint32Be(buf: ByteArray, offset: Int, value: Long) {
            val u = value and 0xFFFF_FFFFL
            buf[offset] = ((u ushr 24) and 0xFFL).toByte()
            buf[offset + 1] = ((u ushr 16) and 0xFFL).toByte()
            buf[offset + 2] = ((u ushr 8) and 0xFFL).toByte()
            buf[offset + 3] = (u and 0xFFL).toByte()
        }

        private fun readUint16Be(buf: ByteArray, offset: Int): Int =
            ((buf[offset].toInt() and 0xFF) shl 8) or (buf[offset + 1].toInt() and 0xFF)

        private fun readUint32Be(buf: ByteArray, offset: Int): Long =
            ((buf[offset].toLong() and 0xFFL) shl 24) or
                ((buf[offset + 1].toLong() and 0xFFL) shl 16) or
                ((buf[offset + 2].toLong() and 0xFFL) shl 8) or
                (buf[offset + 3].toLong() and 0xFFL)
    }
}

enum class CallHealthState {
    CALM,
    MIC_ROUTE_FAULT,
    HANDOFF_RECONNECTING,
    UPLINK_DEGRADED,
    DOWNLINK_DEGRADED,
    OFFER_INSTANT_CLIPS,
    RECOVERED,
}

data class CallHealthSample(
    val nowMs: Long,
    val localVad: Boolean = false,
    val localMuted: Boolean = false,
    val btRoute: Boolean = false,
    val zeroPcmFault: Boolean = false,
    val networkTransition: Boolean = false,
    val lastMediaOrHealthRxMs: Long = nowMs,
    val localRxAudioPkts500ms: Int = 25,
    val localRxLossPermille: Int = 0,
    val localConcealedMs500ms: Int = 0,
    val rttMs: Int = 40,
    val peerPacket: CallHealthPacket? = null,
)

data class CallHealthAssessment(
    val state: CallHealthState,
    val earcon: CallEarconKind? = null,
    val hapticTick: Boolean = false,
    val shouldEnableRed: Boolean = false,
    val shouldTriggerIceRestart: Boolean = false,
    val missedSpeechDurationMs: Long = 0L,
) {
    val showBanner: Boolean
        get() = state != CallHealthState.CALM
}

/**
 * Stateful bidirectional audio-path health classifier implementing §4.2:
 * - **Golden Calm Invariant:** Zero banners and zero earcons when `local_vad == 0 && remote_vad ==
 *   0` (unless hardware mic fault, hard disconnect `>= 1200ms`, or completing a post-stall
 *   recovery).
 * - Asymmetric speaker vs. listener fault detection (`UPLINK_DEGRADED` vs `DOWNLINK_DEGRADED`).
 * - Bluetooth HFP zero-PCM (`>= 800ms`) and silent unmuted BT (`> 6s` while remote speaks) guard.
 * - Tiered spotty-zone escalation to `OFFER_INSTANT_CLIPS` (`loss > 25%`, `RTT > 1500ms`, or `>= 3`
 *   stalls in 20s).
 * - Post-stall `RECOVERED` confirmation (`>= 2` consecutive clean 500ms intervals after stall `>=
 *   900ms`).
 */
class CallHealthClassifier {
    private var currentState: CallHealthState = CallHealthState.CALM
    private var zeroPcmStartMs: Long? = null
    private var btSilentStartMs: Long? = null
    private var remoteSpokeDuringBtSilence: Boolean = false
    private var uplinkBadStartMs: Long? = null
    private var downlinkBadStartMs: Long? = null
    private var severeBadStartMs: Long? = null

    private var activeStallStartMs: Long? = null
    private var activeStallHadLocalSpeech: Boolean = false
    private var stallNeedsRecoveryConfirm: Boolean = false
    private var lastStallDurationMs: Long = 0L
    private var cleanRecoveryIntervals: Int = 0
    private var recoveredShownAtMs: Long? = null

    private val recentStallTimestampsMs = ArrayDeque<Long>()

    fun state(): CallHealthState = currentState

    fun reset() {
        currentState = CallHealthState.CALM
        zeroPcmStartMs = null
        btSilentStartMs = null
        remoteSpokeDuringBtSilence = false
        uplinkBadStartMs = null
        downlinkBadStartMs = null
        severeBadStartMs = null
        activeStallStartMs = null
        activeStallHadLocalSpeech = false
        stallNeedsRecoveryConfirm = false
        lastStallDurationMs = 0L
        cleanRecoveryIntervals = 0
        recoveredShownAtMs = null
        recentStallTimestampsMs.clear()
    }

    fun evaluate(sample: CallHealthSample): CallHealthAssessment {
        val now = sample.nowMs
        val peer = sample.peerPacket
        val remoteVad = peer?.localVad == true
        val effectiveLossPermille = maxOf(sample.localRxLossPermille, peer?.rxLossPermille ?: 0)
        val effectiveRttMs = maxOf(sample.rttMs, peer?.rttMs ?: 0)
        val shouldEnableRed = SdpAudioPolicy.shouldEnableRedPermille(effectiveLossPermille)

        pruneStalls(now)

        // 1. Hardware Audio Route / Zero-PCM Mic Fault Guard
        val micFault = evaluateMicRouteFault(sample, remoteVad)
        if (micFault) {
            return transitionTo(
                next = CallHealthState.MIC_ROUTE_FAULT,
                nowMs = now,
                shouldEnableRed = shouldEnableRed,
                earconOnEnter = CallEarconKind.MIC_FAULT,
                hapticOnEnter = true,
            )
        }

        // 2. Link / Network Handoff Check (no RTP or health >= 1200ms or OS network transition)
        val linkSilenceMs = (now - sample.lastMediaOrHealthRxMs).coerceAtLeast(0L)
        if (sample.networkTransition || linkSilenceMs >= HANDOFF_SILENCE_MS) {
            beginOrExtendStall(now, sample.localVad)
            if (recentStallTimestampsMs.size >= SEVERE_STALL_COUNT) {
                return transitionTo(
                    next = CallHealthState.OFFER_INSTANT_CLIPS,
                    nowMs = now,
                    shouldEnableRed = shouldEnableRed,
                    earconOnEnter = null,
                    hapticOnEnter = false,
                    iceRestartOnEnter = sample.networkTransition,
                )
            }
            return transitionTo(
                next = CallHealthState.HANDOFF_RECONNECTING,
                nowMs = now,
                shouldEnableRed = shouldEnableRed,
                earconOnEnter = CallEarconKind.LINK_PAUSED,
                hapticOnEnter = true,
                iceRestartOnEnter = true,
            )
        }

        // Track clean intervals for post-stall recovery (even if speaker paused while waiting).
        val isCleanInterval =
            effectiveLossPermille < RECOVERY_MAX_LOSS_PERMILLE &&
                sample.localConcealedMs500ms == 0 &&
                (peer == null || peer.concealedMs500ms == 0)

        // 3. Evaluate speech-colliding asymmetric uplink / downlink stalls & severe conditions.
        val uplinkBad =
            sample.localVad &&
                peer != null &&
                (peer.rxAudioPkts500ms == 0 ||
                    peer.concealedMs500ms >= CONCEALED_STALL_THRESHOLD_MS)
        if (uplinkBad) {
            if (uplinkBadStartMs == null) uplinkBadStartMs = now
        } else {
            uplinkBadStartMs = null
        }

        val downlinkBad =
            remoteVad &&
                (sample.localConcealedMs500ms >= CONCEALED_STALL_THRESHOLD_MS ||
                    sample.localRxAudioPkts500ms == 0)
        if (downlinkBad) {
            if (downlinkBadStartMs == null) downlinkBadStartMs = now
        } else {
            downlinkBadStartMs = null
        }

        val severeNow =
            effectiveLossPermille > SEVERE_LOSS_PERMILLE || effectiveRttMs > SEVERE_RTT_MS
        if (severeNow && (sample.localVad || remoteVad)) {
            if (severeBadStartMs == null) severeBadStartMs = now
        } else if (!severeNow) {
            severeBadStartMs = null
        }

        val uplinkStalled = uplinkBadStartMs != null && now - uplinkBadStartMs!! >= SPEECH_STALL_MS
        val downlinkStalled =
            downlinkBadStartMs != null && now - downlinkBadStartMs!! >= SPEECH_STALL_MS
        val sustainedSevere =
            severeBadStartMs != null && now - severeBadStartMs!! >= SEVERE_SUSTAINED_MS

        // Golden Calm Invariant: when neither peer is speaking, never emit new stall banners or
        // earcons; only complete a pending post-stall recovery once >=2 clean intervals pass.
        if (!sample.localVad && !remoteVad) {
            if (stallNeedsRecoveryConfirm) {
                return evaluateRecoveryOrCalm(now, isCleanInterval, shouldEnableRed)
            }
            if (
                currentState == CallHealthState.RECOVERED &&
                    recoveredShownAtMs != null &&
                    now - recoveredShownAtMs!! < RECOVERY_WHISPER_MS
            ) {
                return CallHealthAssessment(
                    state = CallHealthState.RECOVERED,
                    earcon = null,
                    shouldEnableRed = shouldEnableRed,
                    missedSpeechDurationMs =
                        if (activeStallHadLocalSpeech) lastStallDurationMs else 0L,
                )
            }
            return transitionTo(CallHealthState.CALM, now, shouldEnableRed)
        }

        // Active speech path checks:
        if (uplinkStalled) {
            beginOrExtendStall(now, hadLocalSpeech = true, preElapsedMs = SPEECH_STALL_MS)
            if (recentStallTimestampsMs.size >= SEVERE_STALL_COUNT) {
                return transitionTo(CallHealthState.OFFER_INSTANT_CLIPS, now, shouldEnableRed)
            }
            return transitionTo(
                next = CallHealthState.UPLINK_DEGRADED,
                nowMs = now,
                shouldEnableRed = shouldEnableRed,
                earconOnEnter = CallEarconKind.LINK_PAUSED,
                hapticOnEnter = true,
            )
        }

        if (downlinkStalled) {
            beginOrExtendStall(
                now,
                hadLocalSpeech = sample.localVad,
                preElapsedMs = SPEECH_STALL_MS,
            )
            if (recentStallTimestampsMs.size >= SEVERE_STALL_COUNT) {
                return transitionTo(CallHealthState.OFFER_INSTANT_CLIPS, now, shouldEnableRed)
            }
            return transitionTo(
                next = CallHealthState.DOWNLINK_DEGRADED,
                nowMs = now,
                shouldEnableRed = shouldEnableRed,
            )
        }

        if (sustainedSevere || recentStallTimestampsMs.size >= SEVERE_STALL_COUNT) {
            beginOrExtendStall(now, hadLocalSpeech = sample.localVad)
            return transitionTo(CallHealthState.OFFER_INSTANT_CLIPS, now, shouldEnableRed)
        }

        // Clean / healthy path — check if we are recovering from a prior >=900ms stall.
        if (stallNeedsRecoveryConfirm) {
            return evaluateRecoveryOrCalm(now, isCleanInterval, shouldEnableRed)
        }

        if (
            currentState == CallHealthState.RECOVERED &&
                recoveredShownAtMs != null &&
                now - recoveredShownAtMs!! < RECOVERY_WHISPER_MS
        ) {
            return CallHealthAssessment(
                state = CallHealthState.RECOVERED,
                earcon = null,
                shouldEnableRed = shouldEnableRed,
                missedSpeechDurationMs = if (activeStallHadLocalSpeech) lastStallDurationMs else 0L,
            )
        }

        return transitionTo(CallHealthState.CALM, now, shouldEnableRed)
    }

    private fun evaluateMicRouteFault(sample: CallHealthSample, remoteVad: Boolean): Boolean {
        val now = sample.nowMs
        if (!sample.localMuted && sample.zeroPcmFault) {
            if (zeroPcmStartMs == null) zeroPcmStartMs = now
        } else {
            zeroPcmStartMs = null
        }
        val zeroPcmTriggered = zeroPcmStartMs != null && now - zeroPcmStartMs!! >= ZERO_PCM_FAULT_MS

        if (!sample.localMuted && sample.btRoute && !sample.localVad) {
            if (btSilentStartMs == null) {
                btSilentStartMs = now
                remoteSpokeDuringBtSilence = remoteVad
            } else if (remoteVad) {
                remoteSpokeDuringBtSilence = true
            }
        } else {
            btSilentStartMs = null
            remoteSpokeDuringBtSilence = false
        }
        val btAnomalyTriggered =
            btSilentStartMs != null &&
                remoteSpokeDuringBtSilence &&
                now - btSilentStartMs!! > BT_SILENT_ANOMALY_MS

        return zeroPcmTriggered || btAnomalyTriggered
    }

    private fun beginOrExtendStall(
        nowMs: Long,
        hadLocalSpeech: Boolean,
        preElapsedMs: Long = 0L,
    ) {
        cleanRecoveryIntervals = 0
        if (activeStallStartMs == null) {
            activeStallStartMs = (nowMs - preElapsedMs).coerceAtLeast(0L)
            activeStallHadLocalSpeech = hadLocalSpeech
            recentStallTimestampsMs.addLast(nowMs)
        } else if (hadLocalSpeech) {
            activeStallHadLocalSpeech = true
        }
        val duration = (nowMs - activeStallStartMs!!).coerceAtLeast(preElapsedMs)
        lastStallDurationMs = duration
        if (duration >= SPEECH_STALL_MS) {
            stallNeedsRecoveryConfirm = true
        }
    }

    private fun evaluateRecoveryOrCalm(
        nowMs: Long,
        isCleanInterval: Boolean,
        shouldEnableRed: Boolean,
    ): CallHealthAssessment {
        if (isCleanInterval) {
            cleanRecoveryIntervals++
        } else {
            cleanRecoveryIntervals = 0
        }
        if (cleanRecoveryIntervals >= RECOVERY_CLEAN_INTERVALS) {
            val missed = if (activeStallHadLocalSpeech) lastStallDurationMs else 0L
            activeStallStartMs = null
            stallNeedsRecoveryConfirm = false
            cleanRecoveryIntervals = 0
            recoveredShownAtMs = nowMs
            currentState = CallHealthState.RECOVERED
            return CallHealthAssessment(
                state = CallHealthState.RECOVERED,
                earcon = CallEarconKind.BACK_ONLINE,
                hapticTick = false,
                shouldEnableRed = shouldEnableRed,
                missedSpeechDurationMs = missed,
            )
        }
        // Hold current degraded/reconnecting state silently until 2 consecutive clean intervals.
        return CallHealthAssessment(
            state = currentState,
            earcon = null,
            shouldEnableRed = shouldEnableRed,
        )
    }

    private fun transitionTo(
        next: CallHealthState,
        nowMs: Long,
        shouldEnableRed: Boolean,
        earconOnEnter: CallEarconKind? = null,
        hapticOnEnter: Boolean = false,
        iceRestartOnEnter: Boolean = false,
    ): CallHealthAssessment {
        val entering = currentState != next
        if (next == CallHealthState.CALM) {
            activeStallStartMs = null
            activeStallHadLocalSpeech = false
            recoveredShownAtMs = null
        }
        currentState = next
        return CallHealthAssessment(
            state = next,
            earcon = if (entering) earconOnEnter else null,
            hapticTick = entering && hapticOnEnter,
            shouldEnableRed = shouldEnableRed,
            shouldTriggerIceRestart = entering && iceRestartOnEnter,
            missedSpeechDurationMs =
                if (next == CallHealthState.RECOVERED && activeStallHadLocalSpeech) {
                    lastStallDurationMs
                } else 0L,
        )
    }

    private fun pruneStalls(nowMs: Long) {
        while (
            recentStallTimestampsMs.isNotEmpty() &&
                nowMs - recentStallTimestampsMs.first() > SEVERE_STALL_WINDOW_MS
        ) {
            recentStallTimestampsMs.removeFirst()
        }
    }

    companion object {
        const val ZERO_PCM_FAULT_MS = 800L
        const val BT_SILENT_ANOMALY_MS = 6_000L
        const val HANDOFF_SILENCE_MS = 1_200L
        const val SPEECH_STALL_MS = 900L
        const val CONCEALED_STALL_THRESHOLD_MS = 350
        const val SEVERE_LOSS_PERMILLE = 250
        const val SEVERE_RTT_MS = 1_500
        const val SEVERE_SUSTAINED_MS = 1_000L
        const val SEVERE_STALL_WINDOW_MS = 20_000L
        const val SEVERE_STALL_COUNT = 3
        const val RECOVERY_MAX_LOSS_PERMILLE = 50
        const val RECOVERY_CLEAN_INTERVALS = 2
        const val RECOVERY_WHISPER_MS = 3_000L
    }
}
