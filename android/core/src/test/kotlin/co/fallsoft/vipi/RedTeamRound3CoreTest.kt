package co.fallsoft.vipi

import co.fallsoft.vipi.chat.CollabHlc
import co.fallsoft.vipi.chat.CollabItem
import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.chat.CollabKind
import co.fallsoft.vipi.chat.CollabLwwRegister
import co.fallsoft.vipi.chat.CollabOp
import co.fallsoft.vipi.chat.CollabWireObject
import co.fallsoft.vipi.media.CallSessionStateMachine
import co.fallsoft.vipi.media.CallSignalPayload
import co.fallsoft.vipi.media.CallSignalType
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Round-3 Red-Team regression tests for pure `:core` signaling and CRDT wire parity. */
class RedTeamRound3CoreTest {

    @Test
    fun resumeLiveSignalWireRoundTripAndPolitePeerTiebreaker() {
        val callId = UUID.randomUUID().toString()
        val payload =
            CallSignalPayload(
                callId = callId,
                type = CallSignalType.RESUME_LIVE,
                sentAtMs = 1_700_000_000_000L,
            )
        val encoded = payload.encodeJson()
        assertTrue(encoded.contains("\"type\":\"resume_live\""))
        val decoded = CallSignalPayload.parseJson(encoded)
        assertNotNull(decoded)
        assertEquals(CallSignalType.RESUME_LIVE, decoded!!.type)
        assertEquals(callId, decoded.callId)
        assertEquals(1_700_000_000_000L, decoded.sentAtMs)

        // RFC 8829 tiebreaker: antisymmetric & case-insensitive for distinct UUIDs.
        val low = "00000000-0000-4000-8000-000000000001"
        val high = "FFFFFFFF-FFFF-4FFF-8FFF-FFFFFFFFFFFF"
        assertTrue(CallSessionStateMachine.isPolitePeer(low, high))
        assertFalse(CallSessionStateMachine.isPolitePeer(high, low))
        assertTrue(CallSessionStateMachine.isPolitePeer(low.uppercase(), high.lowercase()))
        assertFalse(CallSessionStateMachine.isPolitePeer(low, low))
    }

    @Test
    fun collabWireObjectEnforcesIosParityCapsAndRejectsMalformedDigest() {
        val id = UUID.randomUUID().toString()
        val hlc = CollabHlc(1_700_000_000_000L, 0, "a1b2c3d4")
        val reg = CollabLwwRegister(CollabJsonValue.Str("v"), hlc)

        // Exact boundaries accepted: 128 fields, 256 items, 64 actors, 64 actor entries, 64 data
        // keys, 64-char keys.
        val okKey = "k".repeat(64)
        val okFields = (0 until 128).associate { "f$it" to reg }
        val okItems =
            (0 until 256).associate {
                "i$it" to
                    CollabItem(
                        rank = "a0",
                        deleted = false,
                        hlc = hlc,
                        data =
                            (0 until 64).associate { d ->
                                "d$d" to CollabJsonValue.IntNum(d.toLong())
                            },
                    )
            }
        val okActors =
            (0 until 64).associate { a ->
                "actor$a" to (0 until 64).associate { k -> "e$k" to reg }
            }
        val validObj =
            CollabWireObject(
                    id = id,
                    kind = CollabKind.CHECKLIST,
                    op = CollabOp.CREATE,
                    hlc = hlc,
                    title = "Boundary Test",
                    fields = okFields,
                    items = okItems,
                    actorState = okActors,
                )
                .withComputedDigest()
        val reparsed = CollabWireObject.parseJson(validObj.encodeJson())
        assertNotNull("Exact iOS boundary caps must be accepted", reparsed)
        assertEquals(128, reparsed!!.fields.size)
        assertEquals(256, reparsed.items.size)
        assertEquals(64, reparsed.actorState.size)
        assertEquals(64, reparsed.items.values.first().data.size)

        // 64-char key accepted; 65-char key rejected.
        val objWith64Key =
            CollabWireObject(
                    id = id,
                    kind = CollabKind.CHECKLIST,
                    op = CollabOp.CREATE,
                    hlc = hlc,
                    title = "T",
                    fields = mapOf(okKey to reg),
                )
                .withComputedDigest()
        assertNotNull(CollabWireObject.parseJson(objWith64Key.encodeJson()))

        val tooLongKey = "k".repeat(65)
        assertNull(
            "Field key > 64 chars must be rejected",
            CollabWireObject.parseJson(
                CollabWireObject(
                        id = id,
                        kind = CollabKind.CHECKLIST,
                        op = CollabOp.CREATE,
                        hlc = hlc,
                        title = "T",
                        fields = mapOf(tooLongKey to reg),
                    )
                    .withComputedDigest()
                    .encodeJson()
            ),
        )
        assertNull(
            "Empty field key must be rejected",
            CollabWireObject.parseJson(
                CollabWireObject(
                        id = id,
                        kind = CollabKind.CHECKLIST,
                        op = CollabOp.CREATE,
                        hlc = hlc,
                        title = "T",
                        fields = mapOf("" to reg),
                    )
                    .withComputedDigest()
                    .encodeJson()
            ),
        )

        // Over-cap fields (129), items (257), actors (65), actor entries (65), item data (65)
        // rejected.
        assertNull(
            "fields > 128 must be rejected",
            CollabWireObject.parseJson(
                CollabWireObject(
                        id = id,
                        kind = CollabKind.CHECKLIST,
                        op = CollabOp.CREATE,
                        hlc = hlc,
                        title = "T",
                        fields = (0 until 129).associate { "f$it" to reg },
                    )
                    .withComputedDigest()
                    .encodeJson()
            ),
        )
        assertNull(
            "items > 256 must be rejected",
            CollabWireObject.parseJson(
                CollabWireObject(
                        id = id,
                        kind = CollabKind.CHECKLIST,
                        op = CollabOp.CREATE,
                        hlc = hlc,
                        title = "T",
                        items =
                            (0 until 257).associate {
                                "i$it" to CollabItem(rank = "a0", deleted = false, hlc = hlc)
                            },
                    )
                    .withComputedDigest()
                    .encodeJson()
            ),
        )
        assertNull(
            "actor_state > 64 actors must be rejected",
            CollabWireObject.parseJson(
                CollabWireObject(
                        id = id,
                        kind = CollabKind.CHECKLIST,
                        op = CollabOp.CREATE,
                        hlc = hlc,
                        title = "T",
                        actorState = (0 until 65).associate { "a$it" to mapOf("k" to reg) },
                    )
                    .withComputedDigest()
                    .encodeJson()
            ),
        )
        assertNull(
            "actor_state[actor] > 64 entries must be rejected",
            CollabWireObject.parseJson(
                CollabWireObject(
                        id = id,
                        kind = CollabKind.CHECKLIST,
                        op = CollabOp.CREATE,
                        hlc = hlc,
                        title = "T",
                        actorState = mapOf("a0" to (0 until 65).associate { "k$it" to reg }),
                    )
                    .withComputedDigest()
                    .encodeJson()
            ),
        )
        assertNull(
            "item.data > 64 keys must be rejected",
            CollabWireObject.parseJson(
                CollabWireObject(
                        id = id,
                        kind = CollabKind.CHECKLIST,
                        op = CollabOp.CREATE,
                        hlc = hlc,
                        title = "T",
                        items =
                            mapOf(
                                "i0" to
                                    CollabItem(
                                        rank = "a0",
                                        deleted = false,
                                        hlc = hlc,
                                        data =
                                            (0 until 65).associate {
                                                "d$it" to CollabJsonValue.IntNum(it.toLong())
                                            },
                                    )
                            ),
                    )
                    .withComputedDigest()
                    .encodeJson()
            ),
        )
        assertNull(
            "itemId > 64 chars must be rejected",
            CollabWireObject.parseJson(
                CollabWireObject(
                        id = id,
                        kind = CollabKind.CHECKLIST,
                        op = CollabOp.CREATE,
                        hlc = hlc,
                        title = "T",
                        items =
                            mapOf(
                                tooLongKey to CollabItem(rank = "a0", deleted = false, hlc = hlc)
                            ),
                    )
                    .withComputedDigest()
                    .encodeJson()
            ),
        )
        assertNull(
            "actorId > 64 chars must be rejected",
            CollabWireObject.parseJson(
                CollabWireObject(
                        id = id,
                        kind = CollabKind.CHECKLIST,
                        op = CollabOp.CREATE,
                        hlc = hlc,
                        title = "T",
                        actorState = mapOf(tooLongKey to mapOf("k" to reg)),
                    )
                    .withComputedDigest()
                    .encodeJson()
            ),
        )

        // Malformed non-empty digest rejected; empty digest recomputed.
        val badDigestJson =
            """{"version":1,"id":"$id","kind":"checklist","op":"create","hlc":"${hlc.format()}","title":"T","fields":{},"items":{},"actor_state":{},"digest":"not-hex!"}"""
        assertNull(
            "Non-hex 8-char digest must be rejected",
            CollabWireObject.parseJson(badDigestJson),
        )

        val emptyDigestJson =
            """{"version":1,"id":"$id","kind":"checklist","op":"create","hlc":"${hlc.format()}","title":"T","fields":{},"items":{},"actor_state":{},"digest":""}"""
        val recomputed = CollabWireObject.parseJson(emptyDigestJson)
        assertNotNull(recomputed)
        assertEquals(8, recomputed!!.digest.length)
    }
}
