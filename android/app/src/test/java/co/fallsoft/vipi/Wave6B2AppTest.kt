package co.fallsoft.vipi

import co.fallsoft.vipi.chat.AvailabilityRsvp
import co.fallsoft.vipi.chat.AvailabilitySlotInput
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.CollabKind
import co.fallsoft.vipi.chat.CollabPlansCodec
import co.fallsoft.vipi.chat.LinkSnapshot
import co.fallsoft.vipi.chat.MessageRequests
import co.fallsoft.vipi.chat.TabSplitCollabCodec
import co.fallsoft.vipi.chat.TripStopCategory
import co.fallsoft.vipi.chat.TripStopDraft
import co.fallsoft.vipi.chat.VipiCollabStore
import co.fallsoft.vipi.chat.collectConversationPlansForDrawer
import co.fallsoft.vipi.chat.findPlacesAddToTripCandidate
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.groups.GroupsStore
import co.fallsoft.vipi.immersion.ConversationRef
import java.util.UUID
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Wave6B2AppTest {
    private class InMemoryVaultStore(override val account: UUID = UUID.randomUUID()) : VaultStore {
        private val records =
            sortedMapOf<Pair<String, String>, ByteArray>(
                compareBy<Pair<String, String>> { it.first }.thenBy { it.second }
            )
        private var inTx = false

        fun rawKeys(kind: String): List<String> =
            records.keys.filter { it.first == kind }.map { it.second }.sorted()

        override fun <T> transaction(block: () -> T): T {
            check(!inTx) { "Nested transaction" }
            val snapshot = records.entries.associate { it.key to it.value.copyOf() }
            inTx = true
            return try {
                block()
            } catch (error: Throwable) {
                records.clear()
                records.putAll(snapshot)
                throw error
            } finally {
                inTx = false
            }
        }

        private fun checkTx() {
            check(inTx) { "Vault requires an atomic transaction" }
        }

        override fun get(kind: String, id: String): ByteArray? {
            checkTx()
            return records[kind to id]?.copyOf()
        }

        override fun put(kind: String, id: String, value: ByteArray) {
            checkTx()
            require(kind.matches(Regex("[a-z-]{1,48}")) && id.length in 1..512 && '\u0000' !in id)
            records[kind to id] = value.copyOf()
        }

        override fun remove(kind: String, id: String) {
            checkTx()
            records.remove(kind to id)
        }

        override fun ids(kind: String): List<String> {
            checkTx()
            return records.keys.filter { it.first == kind }.map { it.second }.sorted()
        }

        override fun pageIDs(
            kind: String,
            prefix: String,
            before: String?,
            limit: Int,
        ): List<String> {
            checkTx()
            require(limit in 1..100)
            val upper = prefix + '\uFFFF'
            val bound = before ?: upper
            return records.keys
                .asSequence()
                .filter { it.first == kind }
                .map { it.second }
                .filter { it >= prefix && it < upper && it < bound }
                .sortedDescending()
                .take(limit)
                .toList()
        }
    }

    @Test
    fun tripChecklistAvailabilityAndDecisionPersistMergeAndRoundTripWireFeatures() {
        val vault = InMemoryVaultStore()
        val peer = UUID.randomUUID()
        val ref = ConversationRef.Direct(peer)
        val selfId = vault.account.toString()
        val peerId = peer.toString()

        // Untrusted DM fails closed on incoming Trip
        val tripId = UUID.randomUUID().toString()
        val incomingTrip =
            CollabPlansCodec.createTrip(
                tripId = tripId,
                title = "Kyoto Autumn",
                destination = "Kyoto",
                startDate = "2026-11-01",
                endDate = "2026-11-04",
                tz = "Asia/Tokyo",
                actorId = peerId,
                nowMs = 10_000L,
            )
        val rejected = vault.transaction {
            VipiCollabStore.receiveInTransaction(vault, ref, peer, incomingTrip)
        }
        assertNull(rejected)

        // Accept Message Request -> receive + local patch merge
        MessageRequests.accept(vault, peer)
        val savedTrip = vault.transaction {
            VipiCollabStore.receiveInTransaction(vault, ref, peer, incomingTrip)
        }
        assertNotNull(savedTrip)

        val addStop =
            CollabPlansCodec.buildUpsertTripStopPatch(
                existing = savedTrip!!,
                stopId = "stop-1",
                draft =
                    TripStopDraft(
                        day = 2,
                        category = TripStopCategory.FOOD,
                        title = "Nishiki Market",
                        time = "12:30",
                        url = "https://maps.google.com/?q=Nishiki+Market",
                    ),
                actorId = selfId,
                nowMs = 11_000L,
            )
        // Verify ChatFeatures wire serialization round-trip
        val wireJson = JSONObject().put("text", "Added Nishiki Market")
        ChatFeatures(collabObj = addStop).writeWire(wireJson)
        val parsedFeatures = ChatFeatures.parse(wireJson, "Added Nishiki Market")
        assertNotNull(parsedFeatures.collabObj)
        assertEquals(CollabKind.TRIP, parsedFeatures.collabObj!!.kind)

        VipiCollabStore.applyLocal(vault, ref, parsedFeatures.collabObj!!)
        val peerVote =
            CollabPlansCodec.buildToggleTripVotePatch(
                existing = VipiCollabStore.get(vault, ref, tripId)!!,
                stopId = "stop-1",
                actorId = peerId,
                nowMs = 12_000L,
            )
        vault.transaction { VipiCollabStore.receiveInTransaction(vault, ref, peer, peerVote) }
        val mergedTrip = CollabPlansCodec.parseTrip(VipiCollabStore.get(vault, ref, tripId)!!)!!
        assertEquals(1, mergedTrip.stops.size)
        assertEquals(1, mergedTrip.stops.single().upvotes)

        // Checklist claim merge + forged actor_state protection
        val listId = UUID.randomUUID().toString()
        val checklist =
            CollabPlansCodec.createChecklist(
                checklistId = listId,
                title = "Cabin Supplies",
                claimable = true,
                initialItems = listOf("c1" to "Coffee beans", "c2" to "Marshmallows"),
                actorId = selfId,
                nowMs = 20_000L,
            )
        VipiCollabStore.applyLocal(vault, ref, checklist)
        val peerClaim =
            CollabPlansCodec.buildToggleChecklistClaimPatch(checklist, "c1", peerId, 21_000L)
        // Forge a claim for selfId inside peer's PATCH -> must be stripped by receiveInTransaction
        val forgedClaim =
            peerClaim.copy(
                actorState =
                    peerClaim.actorState +
                        (selfId.lowercase() to peerClaim.actorState.getValue(peerId.lowercase()))
            )
        vault.transaction { VipiCollabStore.receiveInTransaction(vault, ref, peer, forgedClaim) }
        val mergedChecklist =
            CollabPlansCodec.parseChecklist(VipiCollabStore.get(vault, ref, listId)!!)!!
        assertEquals(
            setOf(peerId.lowercase()),
            mergedChecklist.items.first { it.id == "c1" }.claimedBy,
        )

        // Availability RSVP + Lock as Decision
        val availId = UUID.randomUUID().toString()
        val slotStart = 1_800_000_000_000L
        val avail =
            CollabPlansCodec.createAvailability(
                availabilityId = availId,
                title = "Ramen Night",
                slots =
                    listOf(
                        AvailabilitySlotInput("a1", slotStart, slotStart + 3_600_000L, "Fri 7pm"),
                        AvailabilitySlotInput("a2", slotStart + 86_400_000L, null, "Sat 7pm"),
                    ),
                actorId = selfId,
                nowMs = 30_000L,
            )
        VipiCollabStore.applyLocal(vault, ref, avail)
        val peerYes =
            CollabPlansCodec.buildAvailabilityRsvpPatch(
                avail,
                "a1",
                AvailabilityRsvp.YES,
                peerId,
                31_000L,
            )
        vault.transaction { VipiCollabStore.receiveInTransaction(vault, ref, peer, peerYes) }
        val lockPatch =
            CollabPlansCodec.buildLockAvailabilitySlotPatch(
                VipiCollabStore.get(vault, ref, availId)!!,
                "a1",
                selfId,
                32_000L,
            )
        val decision =
            CollabPlansCodec.createDecision(
                decisionId = UUID.randomUUID().toString(),
                summary = "Ramen Night · Fri 7pm",
                eventDateMs = slotStart,
                actorId = selfId,
                nowMs = 32_001L,
            )
        VipiCollabStore.applyLocal(vault, ref, lockPatch)
        VipiCollabStore.applyLocal(vault, ref, decision)

        val lockedAvail =
            CollabPlansCodec.parseAvailability(VipiCollabStore.get(vault, ref, availId)!!)!!
        assertEquals("a1", lockedAvail.lockedSlotId)
        val banner =
            CollabPlansCodec.activeBannerDecision(
                VipiCollabStore.listForConversation(vault, ref, CollabKind.DECISION),
                nowMs = slotStart,
            )
        assertNotNull(banner)
        assertEquals("Ramen Night · Fri 7pm", banner!!.summary)
    }

    @Test
    fun placesLinkAddToTripEligibilityRequiresActiveTripAndPlacesBucket() {
        val vault = InMemoryVaultStore()
        val peer = UUID.randomUUID()
        val ref = ConversationRef.Direct(peer)
        MessageRequests.accept(vault, peer)

        val mapsPreview =
            LinkSnapshot(
                url = "https://maps.google.com/?q=Osteria+Mozza",
                title = "Osteria Mozza",
            )
        // No active Trip yet -> NOT eligible
        assertNull(findPlacesAddToTripCandidate(vault, ref, "Check this out", mapsPreview))

        // Add an active Trip in VipiCollabStore -> NOW eligible for Places links (both preview &
        // bare URL)
        val trip =
            CollabPlansCodec.createTrip(
                tripId = UUID.randomUUID().toString(),
                title = "LA Weekend",
                destination = "Los Angeles",
                startDate = "2026-08-01",
                endDate = "2026-08-03",
                actorId = vault.account.toString(),
                nowMs = 5_000L,
            )
        VipiCollabStore.applyLocal(vault, ref, trip)

        val fromPreview = findPlacesAddToTripCandidate(vault, ref, mapsPreview.url, mapsPreview)
        assertNotNull(fromPreview)
        assertEquals("Osteria Mozza", fromPreview!!.title)
        assertEquals(mapsPreview.url, fromPreview.url)

        val fromBareYelp =
            findPlacesAddToTripCandidate(
                vault,
                ref,
                "Dinner here? https://www.yelp.com/biz/bestia-los-angeles",
                preview = null,
            )
        assertNotNull(fromBareYelp)
        assertEquals(TripStopCategory.FOOD, fromBareYelp!!.category)

        // Non-places links (Spotify / Wikipedia) remain ineligible even with active Trip
        assertNull(
            findPlacesAddToTripCandidate(
                vault,
                ref,
                "Great song https://open.spotify.com/track/42",
                preview = null,
            )
        )
        assertNull(
            findPlacesAddToTripCandidate(
                vault,
                ref,
                "History https://en.wikipedia.org/wiki/Los_Angeles",
                preview = null,
            )
        )

        // Blocked peer fails closed -> NOT eligible
        vault.transaction { vault.put("blocked", peer.toString(), ByteArray(1)) }
        assertNull(findPlacesAddToTripCandidate(vault, ref, mapsPreview.url, mapsPreview))
    }

    @Test
    fun plansDrawerListsAllActivePlansFiltersArchivedExpiredAndSupportsSearch() {
        val vault = InMemoryVaultStore()
        val groupId = UUID.randomUUID()
        val ref = ConversationRef.Group(groupId)
        val selfId = vault.account.toString()
        val peerId = UUID.randomUUID().toString()
        val nowMs = 1_800_000_000_000L

        val trip =
            CollabPlansCodec.createTrip(
                tripId = UUID.randomUUID().toString(),
                title = "Amalfi Coast",
                destination = "Positano",
                startDate = "2026-09-10",
                endDate = "2026-09-14",
                actorId = selfId,
                nowMs = nowMs - 5_000L,
            )
        val checklist =
            CollabPlansCodec.createChecklist(
                checklistId = UUID.randomUUID().toString(),
                title = "Boat Day Gear",
                claimable = true,
                initialItems = listOf("i1" to "Sunscreen"),
                actorId = selfId,
                nowMs = nowMs - 4_000L,
            )
        val availability =
            CollabPlansCodec.createAvailability(
                availabilityId = UUID.randomUUID().toString(),
                title = "Ferry Departure",
                slots =
                    listOf(AvailabilitySlotInput("s1", nowMs + 86_400_000L, null, "Morning ferry")),
                actorId = selfId,
                nowMs = nowMs - 3_000L,
            )
        val tabSplit =
            TabSplitCollabCodec.createSplitObject(
                splitId = UUID.randomUUID().toString(),
                title = "Villa Deposit",
                currency = "EUR",
                totalMinor = 40_000L,
                creditorId = selfId,
                sharesMinor = mapOf(selfId to 20_000L, peerId to 20_000L),
                groupId = groupId.toString(),
                nowMs = nowMs - 2_000L,
            )
        val activeDecision =
            CollabPlansCodec.createDecision(
                decisionId = UUID.randomUUID().toString(),
                summary = "Meet at Positano Pier",
                eventDateMs = nowMs + 3_600_000L,
                actorId = selfId,
                nowMs = nowMs - 1_000L,
            )
        val expiredDecision =
            CollabPlansCodec.createDecision(
                decisionId = UUID.randomUUID().toString(),
                summary = "Old Flight Check-in",
                eventDateMs = nowMs - CollabPlansCodec.DECISION_AUTO_HIDE_GRACE_MS - 1_000L,
                actorId = selfId,
                nowMs = nowMs - 10_000L,
            )
        val archivedDecisionBase =
            CollabPlansCodec.createDecision(
                decisionId = UUID.randomUUID().toString(),
                summary = "Canceled Scooter Rental",
                eventDateMs = nowMs + 7_200_000L,
                actorId = selfId,
                nowMs = nowMs - 9_000L,
            )
        val archivedDecision =
            CollabPlansCodec.buildArchiveDecisionPatch(
                archivedDecisionBase,
                archived = true,
                actorId = selfId,
                nowMs = nowMs - 500L,
            )

        listOf(
                trip,
                checklist,
                availability,
                tabSplit,
                activeDecision,
                expiredDecision,
                archivedDecisionBase,
                archivedDecision,
            )
            .forEach { VipiCollabStore.applyLocal(vault, ref, it) }

        val allPlans = collectConversationPlansForDrawer(vault, ref, nowMs = nowMs)
        assertEquals(5, allPlans.size)
        assertEquals(
            setOf(
                CollabKind.TRIP,
                CollabKind.CHECKLIST,
                CollabKind.AVAILABILITY,
                CollabKind.TAB_SPLIT,
                CollabKind.DECISION,
            ),
            allPlans.map { it.kind }.toSet(),
        )
        assertFalse(allPlans.any { it.id == expiredDecision.id })
        assertFalse(allPlans.any { it.id == archivedDecisionBase.id })

        // Offline search query matches destination, checklist items, and decision summary
        val positanoHits =
            collectConversationPlansForDrawer(vault, ref, nowMs = nowMs, searchQuery = "positano")
        assertEquals(setOf(trip.id, activeDecision.id), positanoHits.map { it.id }.toSet())
        val sunscreenHits =
            collectConversationPlansForDrawer(vault, ref, nowMs = nowMs, searchQuery = "sunscreen")
        assertEquals(listOf(checklist.id), sunscreenHits.map { it.id })
    }

    @Test
    fun atomicPurgeRemovesAllPlanKindsOnDirectDeleteAndGroupLeave() {
        val vault = InMemoryVaultStore()
        val peer = UUID.randomUUID()
        val directRef = ConversationRef.Direct(peer)
        val groupId = UUID.randomUUID()
        val groupRef = ConversationRef.Group(groupId)
        val selfId = vault.account.toString()
        MessageRequests.accept(vault, peer)

        val dmTrip =
            CollabPlansCodec.createTrip(
                UUID.randomUUID().toString(),
                "DM Trip",
                "Paris",
                "2026-10-01",
                "2026-10-03",
                actorId = selfId,
                nowMs = 1_000L,
            )
        val dmChecklist =
            CollabPlansCodec.createChecklist(
                UUID.randomUUID().toString(),
                "DM List",
                false,
                listOf("1" to "Tickets"),
                selfId,
                1_100L,
            )
        val dmAvail =
            CollabPlansCodec.createAvailability(
                UUID.randomUUID().toString(),
                "DM Time",
                slots = listOf(AvailabilitySlotInput("s1", 2_000_000L, null, "Tue")),
                actorId = selfId,
                nowMs = 1_200L,
            )
        val dmDecision =
            CollabPlansCodec.createDecision(
                UUID.randomUUID().toString(),
                "DM Decision",
                actorId = selfId,
                nowMs = 1_300L,
            )
        listOf(dmTrip, dmChecklist, dmAvail, dmDecision).forEach {
            VipiCollabStore.applyLocal(vault, directRef, it)
        }

        val grpTrip =
            CollabPlansCodec.createTrip(
                UUID.randomUUID().toString(),
                "Group Trip",
                "Tokyo",
                "2026-11-01",
                "2026-11-05",
                actorId = selfId,
                nowMs = 2_000L,
            )
        val grpDecision =
            CollabPlansCodec.createDecision(
                UUID.randomUUID().toString(),
                "Group Decision",
                actorId = selfId,
                nowMs = 2_100L,
            )
        VipiCollabStore.applyLocal(vault, groupRef, grpTrip)
        VipiCollabStore.applyLocal(vault, groupRef, grpDecision)

        assertEquals(4, VipiCollabStore.listForConversation(vault, directRef).size)
        assertEquals(2, VipiCollabStore.listForConversation(vault, groupRef).size)

        // Delete 1:1 conversation -> atomically purges all 4 DM plans while preserving Group plans
        MessageRequests.deleteConversation(vault, peer)
        assertTrue(VipiCollabStore.listForConversation(vault, directRef).isEmpty())
        assertEquals(2, VipiCollabStore.listForConversation(vault, groupRef).size)

        // Leave/purge Group -> atomically purges all Group plans leaving zero collab records
        vault.transaction { GroupsStore.purgeGroupDerivedIndexesInTransaction(vault, groupId) }
        assertTrue(VipiCollabStore.listForConversation(vault, groupRef).isEmpty())
        assertTrue(vault.rawKeys(VipiCollabStore.KIND_OBJECT).isEmpty())
    }
}
