package co.fallsoft.vipi.groups

import co.fallsoft.vipi.TestVaultStore
import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.EtiquetteHoldStore
import co.fallsoft.vipi.chat.EtiquetteSendSelection
import co.fallsoft.vipi.chat.LocalRoutineStore
import co.fallsoft.vipi.crypto.RoutedMessage
import co.fallsoft.vipi.etiquette.EtiquetteDecisionAction
import co.fallsoft.vipi.etiquette.EtiquetteMode
import co.fallsoft.vipi.etiquette.GroupEtiquettePreference
import co.fallsoft.vipi.etiquette.GroupEtiquettePreferenceMode
import co.fallsoft.vipi.etiquette.LocalRoutineBlock
import co.fallsoft.vipi.etiquette.LocalRoutineEngine
import co.fallsoft.vipi.etiquette.LocalRoutineSchedule
import co.fallsoft.vipi.etiquette.RoutineWindowKind
import co.fallsoft.vipi.etiquette.VipiTownVibe
import co.fallsoft.vipi.etiquette.VipiTownZone
import co.fallsoft.vipi.etiquette.WeekdayMask
import co.fallsoft.vipi.etiquette.WireDeliveryMode
import co.fallsoft.vipi.notifications.VipiMessagingService
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Real end-to-end Android `:app` integration tests for Phase 4 Group Etiquette (`hold_burst`
 * `90..180s` sliding coalescing, Groups v2 per-receiver `next_open`/`silent` wire parity with
 * backend `6dd65a6c`, device/group preference persistence, notification skip gates, and FCM wake
 * metadata parsing).
 */
class GroupEtiquetteAppTest {
    private data class RecordedCall(
        val method: String,
        val path: String,
        val body: JSONObject?,
        val query: Map<String, String>,
    )

    private class RecordingTransport(private val responder: (RecordedCall) -> JSONObject) :
        ChatTransport {
        val calls = mutableListOf<RecordedCall>()

        override suspend fun request(
            method: String,
            path: String,
            body: JSONObject?,
            device: DeviceCredential?,
            query: Map<String, String>,
        ): JSONObject {
            val call = RecordedCall(method, path, body, query)
            calls += call
            return responder(call)
        }
    }

    @Test
    fun directRoutedMessageAndBroadcastSendRequestSerializePhase4WireFields() {
        val nowMs = 1_768_450_200_000L
        val recipient = UUID.randomUUID()
        val routed =
            RoutedMessage(
                envelope =
                    ChatEnvelope(
                        id = UUID.randomUUID(),
                        sender = UUID.randomUUID(),
                        recipient = recipient,
                        createdAt = nowMs,
                        type = 4,
                        ciphertext = ByteArray(48) { 5 },
                    ),
                senderDevice = UUID.randomUUID(),
                recipientDevice = UUID.randomUUID(),
                silent = false,
                deliveryMode = WireDeliveryMode.HOLD_BURST,
                burstHoldSeconds = 120,
            )
        val directJson = routed.sendJSON()
        assertEquals("hold_burst", directJson.getString("delivery_mode"))
        assertEquals(120, directJson.getInt("burst_hold_seconds"))
        assertFalse(directJson.optBoolean("silent", false))
        assertFalse(directJson.has("wake_bucket_at"))

        val memberA = UUID.fromString("11111111-1111-4111-8111-111111111111")
        val memberB = UUID.fromString("22222222-2222-4222-8222-222222222222")
        val memberC = UUID.fromString("33333333-3333-4333-8333-333333333333")
        val wakeA = 1_768_480_200_000L
        val broadcastReq =
            BroadcastSendRequest(
                messageId = UUID.randomUUID(),
                expectedEpoch = 3,
                ciphertext = ByteArray(64) { 3 },
                silent = false,
                createdAtMs = nowMs,
                deliveryMode = WireDeliveryMode.NEXT_OPEN,
                memberWakeBucketsMs = mapOf(memberA to wakeA),
                memberDeliveryModes =
                    mapOf(
                        memberB to WireDeliveryMode.SILENT_NOW,
                        memberC to WireDeliveryMode.HOLD_BURST,
                    ),
                memberBurstHoldSeconds = mapOf(memberC to 150),
            )
        val bJson = broadcastReq.toJson()
        assertEquals("next_open", bJson.getString("delivery_mode"))
        assertFalse(bJson.has("wake_bucket_at"))
        assertFalse(bJson.has("burst_hold_seconds"))
        assertEquals(
            Instant.ofEpochMilli(wakeA).toString(),
            bJson.getJSONObject("member_wake_buckets").getString(memberA.toString()),
        )
        assertEquals(
            "silent_now",
            bJson.getJSONObject("member_delivery_modes").getString(memberB.toString()),
        )
        assertEquals(
            "hold_burst",
            bJson.getJSONObject("member_delivery_modes").getString(memberC.toString()),
        )
        assertEquals(
            150,
            bJson.getJSONObject("member_burst_hold_seconds").getInt(memberC.toString()),
        )
    }

    @Test
    fun groupsV2ApiSetGroupEtiquetteAndDetailDeltaRoundTripBackendContract() = runBlocking {
        val groupId = UUID.randomUUID()
        val transport = RecordingTransport { call ->
            when {
                call.method == "PUT" && call.path == "/v1/groups/$groupId/push-level" ->
                    JSONObject()
                        .put("group_id", groupId.toString())
                        .put(
                            "push_level",
                            call.body?.optString("push_level").orEmpty().ifEmpty { "all" },
                        )
                        .also { res ->
                            val mode = call.body?.optString("etiquette_mode")
                            if (!mode.isNullOrEmpty() && mode != "default") {
                                res.put("etiquette_mode", mode)
                                if (mode == "hold_burst" && call.body.has("burst_hold_seconds")) {
                                    res.put(
                                        "burst_hold_seconds",
                                        call.body.getInt("burst_hold_seconds"),
                                    )
                                }
                            }
                        }
                call.method == "GET" && call.path == "/v1/groups/$groupId" ->
                    JSONObject()
                        .put("id", groupId.toString())
                        .put("unchanged", true)
                        .put("epoch", 4)
                        .put("protocol_version", 2)
                        .put("broadcast_seq", 9)
                        .put("last_acked_seq", 8)
                        .put("push_level", "all")
                        .put("member_count", 12)
                        .put("etiquette_mode", "hold_burst")
                        .put("burst_hold_seconds", 150)
                else -> error("Unexpected call: $call")
            }
        }
        val api = GroupsV2Api(transport, DeviceCredential(UUID.randomUUID(), "dev-secret"))

        val holdRes =
            api.setGroupEtiquette(
                groupId = groupId,
                etiquette =
                    GroupEtiquettePreference(
                        mode = GroupEtiquettePreferenceMode.HOLD_BURST,
                        burstHoldSeconds = 150,
                    ),
            )
        assertEquals(GroupEtiquettePreferenceMode.HOLD_BURST, holdRes.etiquette.mode)
        assertEquals(150, holdRes.etiquette.effectiveBurstHoldSeconds)
        val putBody = requireNotNull(transport.calls[0].body)
        assertEquals("hold_burst", putBody.getString("etiquette_mode"))
        assertEquals(150, putBody.getInt("burst_hold_seconds"))
        assertFalse(putBody.has("push_level"))

        // Non-hold_burst modes must NOT serialize burst_hold_seconds on wire
        val silentRes =
            api.setGroupEtiquette(
                groupId = groupId,
                etiquette =
                    GroupEtiquettePreference(
                        mode = GroupEtiquettePreferenceMode.SILENT,
                        burstHoldSeconds = 120,
                    ),
            )
        assertEquals(GroupEtiquettePreferenceMode.SILENT, silentRes.etiquette.mode)
        assertNull(silentRes.etiquette.effectiveBurstHoldSeconds)
        val silentBody = requireNotNull(transport.calls[1].body)
        assertEquals("silent", silentBody.getString("etiquette_mode"))
        assertFalse(silentBody.has("burst_hold_seconds"))

        val delta = api.detailDelta(groupId, sinceEpoch = 4) as GroupDetailDeltaResult.Unchanged
        assertEquals(GroupEtiquettePreferenceMode.HOLD_BURST, delta.etiquetteMode)
        assertEquals(150, delta.burstHoldSeconds)
    }

    @Test
    fun etiquetteHoldStoreCoalescesSlidingHoldBurstAndEnforces180sCeilingAndGroupSilent() {
        val self = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val groupId = UUID.randomUUID()
        val vault = TestVaultStore(self)
        val store = GroupsStore(vault)

        val holdGroup =
            GroupSnapshot(
                id = groupId,
                title = "Design Crit",
                epoch = 2,
                state = "active",
                members =
                    listOf(
                        GroupMember(self, "Me", "me", GroupRole.OWNER, 1, UUID.randomUUID()),
                        GroupMember(peer, "Maya", "maya", GroupRole.MEMBER, 1, UUID.randomUUID()),
                    ),
                invitations = emptyList(),
                protocolVersion = 2,
                pushLevel = GroupPushLevel.ALL,
                etiquetteMode = GroupEtiquettePreferenceMode.HOLD_BURST,
                burstHoldSeconds = 90,
            )
        val roundTripped = GroupSnapshot.parse(JSONObject(holdGroup.json().toString()))
        assertEquals(GroupEtiquettePreferenceMode.HOLD_BURST, roundTripped.etiquetteMode)
        assertEquals(90, roundTripped.burstHoldSeconds)
        store.save(holdGroup)
        val reloaded = store.snapshots().first { it.id == groupId }
        assertEquals(GroupEtiquettePreferenceMode.HOLD_BURST, reloaded.etiquetteMode)
        assertEquals(90, reloaded.burstHoldSeconds)

        val t0 = 1_768_478_400_000L
        val m1 = UUID.randomUUID()
        val m2 = UUID.randomUUID()
        val m3 = UUID.randomUUID()

        val out1 = vault.transaction {
            EtiquetteHoldStore.evaluateIncomingGroupInTransaction(
                vault = vault,
                groupId = groupId,
                sender = peer,
                messageId = m1,
                createdAtMs = t0,
                nowMs = t0,
                etiquette = null,
                currentZoneId = "UTC",
            )
        }
        assertTrue(out1.isHeld)
        assertEquals(EtiquetteDecisionAction.DEFER, out1.decision.action)
        assertEquals("receiver_hold_burst", out1.decision.reason)
        assertFalse(out1.decision.senderSeesHoldStatus)
        assertEquals(t0 + 90_000L, out1.releaseAtMs)

        // Second bubble +50s later slides both m1 and m2 together to t0 + 140s
        val out2 = vault.transaction {
            EtiquetteHoldStore.evaluateIncomingGroupInTransaction(
                vault = vault,
                groupId = groupId,
                sender = peer,
                messageId = m2,
                createdAtMs = t0 + 50_000L,
                nowMs = t0 + 50_000L,
                etiquette = null,
                currentZoneId = "UTC",
            )
        }
        assertTrue(out2.isHeld)
        assertEquals(t0 + 140_000L, out2.releaseAtMs)

        // Third bubble +120s later caps strictly at t0 + 180s ceiling (not t0 + 210s)
        val out3 = vault.transaction {
            EtiquetteHoldStore.evaluateIncomingGroupInTransaction(
                vault = vault,
                groupId = groupId,
                sender = peer,
                messageId = m3,
                createdAtMs = t0 + 120_000L,
                nowMs = t0 + 120_000L,
                etiquette = null,
                currentZoneId = "UTC",
            )
        }
        assertTrue(out3.isHeld)
        assertEquals(t0 + 180_000L, out3.releaseAtMs)

        val records = EtiquetteHoldStore.heldRecordsForConversation(vault, groupId, isGroup = true)
        assertEquals(3, records.size)
        assertTrue(records.all { it.releaseAtMs == t0 + 180_000L })

        val meta = vault.transaction {
            EtiquetteHoldStore.conversationMetaInTransaction(vault, groupId, isGroup = true)
        }
        assertNotNull(meta)
        assertEquals(t0, meta?.burstStartedAtMs)
        assertEquals(t0 + 180_000L, meta?.burstCapAtMs)
        assertEquals(t0 + 180_000L, meta?.nextReleaseAtMs)

        // Switching group to SILENT suppresses incoming alerts and GroupNotificationSupport skips
        val silentGroup =
            holdGroup.copy(
                etiquetteMode = GroupEtiquettePreferenceMode.SILENT,
                burstHoldSeconds = null,
            )
        store.save(silentGroup)
        val outSilent = vault.transaction {
            EtiquetteHoldStore.evaluateIncomingGroupInTransaction(
                vault = vault,
                groupId = groupId,
                sender = peer,
                messageId = UUID.randomUUID(),
                createdAtMs = t0 + 200_000L,
                nowMs = t0 + 200_000L,
                etiquette = null,
                currentZoneId = "UTC",
            )
        }
        assertFalse(outSilent.isHeld)
        assertTrue(outSilent.isSilent)
        assertEquals("receiver_etiquette_silent", outSilent.decision.reason)
        assertFalse(outSilent.decision.senderSeesHoldStatus)

        val sampleMsg =
            GroupMessage(
                id = UUID.randomUUID(),
                group = groupId,
                epoch = 2,
                membershipRevision = 1,
                sender = peer,
                text = "Hello",
                createdAt = t0 + 200_000L,
                delivery = GroupDelivery.RECEIVED,
            )
        assertEquals(
            GroupAlertSkipReason.ETIQUETTE_SILENT,
            GroupNotificationSupport.alertSkipReason(
                group = silentGroup,
                prefs = GroupPreferences(),
                message = sampleMsg,
                account = self,
                selfUsername = "me",
                blockedPeers = emptySet(),
            ),
        )
    }

    @Test
    fun deviceEtiquetteQuietWindowPayloadFcmWakeV1AndHoldBurstSelectionWorkEndToEnd() {
        val self = UUID.randomUUID()
        val vault = TestVaultStore(self)
        val nowMs = 1_768_478_400_000L
        LocalRoutineStore.saveSchedule(
            vault = vault,
            schedule =
                LocalRoutineSchedule(
                    tz = "UTC",
                    blocks =
                        listOf(
                            LocalRoutineBlock(
                                id = "sleep",
                                kind = RoutineWindowKind.DOWNTIME,
                                zone = VipiTownZone.SLEEPING,
                                vibe = VipiTownVibe.QUIET,
                                days = WeekdayMask.ALL_DAYS,
                                startMin = 1380,
                                endMin = 420,
                            )
                        ),
                    serverQuietWindowEnabled = true,
                ),
            nowMs = nowMs,
        )
        val (savedCfg, window) =
            LocalRoutineStore.setDeviceEtiquettePreference(
                vault = vault,
                preference =
                    GroupEtiquettePreference(
                        mode = GroupEtiquettePreferenceMode.HOLD_BURST,
                        burstHoldSeconds = 120,
                    ),
                nowMs = nowMs,
                currentZoneId = "UTC",
            )
        assertEquals(GroupEtiquettePreferenceMode.HOLD_BURST, savedCfg.deviceEtiquette.mode)
        assertEquals(120, savedCfg.deviceEtiquette.effectiveBurstHoldSeconds)
        assertEquals(
            savedCfg.deviceEtiquette,
            LocalRoutineStore.readConfig(vault, "UTC").deviceEtiquette,
        )

        val payload =
            LocalRoutineStore.buildServerQuietWindowPayload(
                window = window,
                deviceEtiquette = savedCfg.deviceEtiquette,
            )
        assertEquals("hold_burst", payload.getString("etiquette_mode"))
        assertEquals(120, payload.getInt("burst_hold_seconds"))

        val resetPayload =
            LocalRoutineStore.buildServerQuietWindowPayload(
                window = LocalRoutineEngine.deriveServerQuietWindow(savedCfg.schedule, nowMs),
                deviceEtiquette = GroupEtiquettePreference.DEFAULT,
                includeDefaultEtiquette = true,
            )
        assertEquals("default", resetPayload.getString("etiquette_mode"))
        assertFalse(resetPayload.has("burst_hold_seconds"))

        // Backend 6dd65a6c sends `wake: wake-v1` + `burst_count: "4"` in FCM data map
        assertTrue(
            VipiMessagingService.shouldHandlePushData(
                mapOf("kind" to "inbox_changed", "wake" to "wake-v1", "burst_count" to "4")
            )
        )
        assertTrue(VipiMessagingService.shouldHandlePushData(mapOf("wake" to "wake-v1")))

        val selection = EtiquetteSendSelection.HoldBurst(holdSeconds = 150)
        assertFalse(selection.isSilent)
        val applied = selection.applyToFeatures(ChatFeatures.EMPTY)
        assertEquals(EtiquetteMode.HOLD_BURST, applied.etiquette?.mode)
        assertEquals(150, applied.etiquette?.burstHoldSec)
        assertNotNull(applied.etiquette?.burstGroupId)
    }
}
