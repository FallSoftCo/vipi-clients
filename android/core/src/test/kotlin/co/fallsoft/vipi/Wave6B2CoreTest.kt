package co.fallsoft.vipi

import co.fallsoft.vipi.chat.AvailabilityRsvp
import co.fallsoft.vipi.chat.AvailabilitySlotInput
import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.chat.CollabKind
import co.fallsoft.vipi.chat.CollabOp
import co.fallsoft.vipi.chat.CollabPlansCodec
import co.fallsoft.vipi.chat.CollabPlansFormatting
import co.fallsoft.vipi.chat.CollabWireObject
import co.fallsoft.vipi.chat.TripStopCategory
import co.fallsoft.vipi.chat.TripStopDraft
import co.fallsoft.vipi.chat.VipiCollabCore
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Wave6B2CoreTest {
    private val alice = "11111111-1111-4111-8111-111111111111"
    private val bob = "22222222-2222-4222-8222-222222222222"
    private val carol = "33333333-3333-4333-8333-333333333333"

    @Test
    fun tripSortingUpvotesUrlValidationAndWireSchemaRoundTrip() {
        val tripId = UUID.randomUUID().toString()
        val created =
            CollabPlansCodec.createTrip(
                tripId = tripId,
                title = "Lisbon Weekend",
                destination = "Lisbon, Portugal",
                startDate = "2026-06-12",
                endDate = "2026-06-14",
                tz = "Europe/Lisbon",
                actorId = alice,
                nowMs = 1_000_000L,
                initialStops =
                    listOf(
                        "stop-dinner" to
                            TripStopDraft(
                                day = 1,
                                category = TripStopCategory.FOOD,
                                title = "Osteria Lisboa",
                                time = "19:30",
                                url = "https://maps.google.com/?q=Osteria+Lisboa",
                                notes = "Book patio table",
                            ),
                        "stop-untimed" to
                            TripStopDraft(
                                day = 1,
                                category = TripStopCategory.PIN,
                                title = "Alfama Walk",
                                time = null,
                            ),
                        "stop-morning" to
                            TripStopDraft(
                                day = 1,
                                category = TripStopCategory.TRANSIT,
                                title = "Airport Express",
                                time = "9:15",
                            ),
                        "stop-day2" to
                            TripStopDraft(
                                day = 2,
                                category = TripStopCategory.STAY,
                                title = "Bairro Alto Hotel",
                                time = "14:00",
                                url = "https://www.airbnb.com/rooms/12345",
                            ),
                    ),
            )

        // Verify exact wire schema fields & JSON round-trip
        val json = created.encodeJson()
        val reparsed = requireNotNull(CollabWireObject.parseJson(json))
        assertEquals(CollabKind.TRIP, reparsed.kind)
        assertEquals("Lisbon, Portugal", reparsed.fields["destination"]?.value?.asStringOrNull())
        assertEquals("2026-06-12", reparsed.fields["start_date"]?.value?.asStringOrNull())
        assertEquals("2026-06-14", reparsed.fields["end_date"]?.value?.asStringOrNull())
        assertEquals("Europe/Lisbon", reparsed.fields["tz"]?.value?.asStringOrNull())

        val parsed = CollabPlansCodec.parseTrip(reparsed)!!
        assertEquals(3, parsed.dayCount)
        // Sorting: (day, time ascending with untimed last, rank)
        assertEquals(
            listOf("stop-morning", "stop-dinner", "stop-untimed", "stop-day2"),
            parsed.stops.map { it.id },
        )
        assertEquals("09:15", parsed.stops[0].time)
        assertEquals("19:30", parsed.stops[1].time)
        assertNull(parsed.stops[2].time)

        // Concurrent upvotes from Alice and Bob merge conflict-free
        val aliceUp =
            CollabPlansCodec.buildToggleTripVotePatch(reparsed, "stop-dinner", alice, 1_001_000L)
        val bobUp =
            CollabPlansCodec.buildToggleTripVotePatch(reparsed, "stop-dinner", bob, 1_001_000L)
        assertEquals(
            "up",
            aliceUp.actorState[alice]?.get("vote:stop-dinner")?.value?.asStringOrNull(),
        )

        val merged1 = VipiCollabCore.merge(VipiCollabCore.merge(reparsed, aliceUp), bobUp)
        val merged2 = VipiCollabCore.merge(VipiCollabCore.merge(reparsed, bobUp), aliceUp)
        assertEquals(merged1.digest, merged2.digest)
        val afterUpvotes = CollabPlansCodec.parseTrip(merged1)!!
        val dinnerStop = afterUpvotes.stops.first { it.id == "stop-dinner" }
        assertEquals(2, dinnerStop.upvotes)
        assertEquals(setOf(alice, bob), dinnerStop.upvotedBy)

        // Alice removes upvote -> value becomes JSON null and count drops to 1
        val aliceDown =
            CollabPlansCodec.buildToggleTripVotePatch(merged1, "stop-dinner", alice, 1_002_000L)
        assertEquals(
            CollabJsonValue.Null,
            aliceDown.actorState[alice]?.get("vote:stop-dinner")?.value,
        )
        val afterUnvote = CollabPlansCodec.parseTrip(VipiCollabCore.merge(merged1, aliceDown))!!
        assertEquals(1, afterUnvote.stops.first { it.id == "stop-dinner" }.upvotes)
        assertEquals(setOf(bob), afterUnvote.stops.first { it.id == "stop-dinner" }.upvotedBy)

        // Delete stop tombstones cleanly
        val delPatch =
            CollabPlansCodec.buildDeleteTripStopPatch(merged1, "stop-untimed", alice, 1_003_000L)
        val afterDel = CollabPlansCodec.parseTrip(VipiCollabCore.merge(merged1, delPatch))!!
        assertFalse(afterDel.stops.any { it.id == "stop-untimed" })
    }

    @Test
    fun tripUrlValidationBlocksHostileAndPrivateUrlsViaImmersionPolicy() {
        assertNotNull(CollabPlansCodec.validateStopUrl("https://maps.google.com/?q=Tokyo+Tower"))
        assertNotNull(CollabPlansCodec.validateStopUrl("https://www.yelp.com/biz/osteria-mozza"))
        assertNull(CollabPlansCodec.validateStopUrl("http://example.com/place"))
        assertNull(CollabPlansCodec.validateStopUrl("javascript:alert(1)"))
        assertNull(CollabPlansCodec.validateStopUrl("file:///etc/passwd"))
        assertNull(CollabPlansCodec.validateStopUrl("https://localhost/admin"))
        assertNull(CollabPlansCodec.validateStopUrl("https://192.168.1.10/map"))
        assertNull(CollabPlansCodec.validateStopUrl("https://10.0.0.5/internal"))
        assertNull(CollabPlansCodec.validateStopUrl("https://user:pass@maps.google.com/"))
        assertNull(CollabPlansCodec.validateStopUrl("https://maps.google.com:8443/place"))

        // Malicious URLs in draft are stripped out during stop creation
        val trip =
            CollabPlansCodec.createTrip(
                tripId = UUID.randomUUID().toString(),
                title = "Safe Trip",
                destination = "Rome",
                startDate = "2026-07-01",
                endDate = "2026-07-02",
                actorId = alice,
                nowMs = 1_000L,
                initialStops =
                    listOf(
                        "s1" to
                            TripStopDraft(
                                day = 1,
                                category = TripStopCategory.FOOD,
                                title = "Trattoria",
                                url = "javascript:alert(1)",
                            )
                    ),
            )
        assertNull(CollabPlansCodec.parseTrip(trip)!!.stops.single().url)
    }

    @Test
    fun placesLinkAutoExtractionSuggestsStopsZeroNetwork() {
        val yelp =
            requireNotNull(
                CollabPlansCodec.extractPlacesLinkCandidate(
                    "Let's try https://www.yelp.com/biz/osteria-mozza-los-angeles tonight!"
                )
            )
        assertEquals(TripStopCategory.FOOD, yelp.category)
        assertEquals("https://www.yelp.com/biz/osteria-mozza-los-angeles", yelp.url)

        val airbnb =
            requireNotNull(
                CollabPlansCodec.suggestStopFromPlacesLink(
                    "https://www.airbnb.com/rooms/998877",
                    snapshotTitle = "Alfama Terrace Loft",
                )
            )
        assertEquals(TripStopCategory.STAY, airbnb.category)
        assertEquals("Alfama Terrace Loft", airbnb.title)

        val eventbrite =
            requireNotNull(
                CollabPlansCodec.suggestStopFromPlacesLink(
                    "https://www.eventbrite.com/e/fado-live-night-tickets-12345"
                )
            )
        assertEquals(TripStopCategory.ACTIVITY, eventbrite.category)

        // Non-places links (music, video, article) must NOT trigger + Add to Trip
        assertNull(
            CollabPlansCodec.extractPlacesLinkCandidate(
                "Listen https://open.spotify.com/track/abc123"
            )
        )
        assertNull(
            CollabPlansCodec.extractPlacesLinkCandidate("Read https://en.wikipedia.org/wiki/Lisbon")
        )
    }

    @Test
    fun checklistClaimAndDoneCrdtMergesAreConflictFree() {
        val listId = UUID.randomUUID().toString()
        val created =
            CollabPlansCodec.createChecklist(
                checklistId = listId,
                title = "Saturday Picnic",
                claimable = true,
                initialItems = listOf("i1" to "Blanket", "i2" to "Drinks", "i3" to "Sandwiches"),
                actorId = alice,
                nowMs = 2_000_000L,
            )

        assertEquals(true, created.fields["claimable"]?.value?.asBoolOrNull())

        // Alice claims i1, Bob claims i2 & i1 concurrently, Carol checks off i3 and adds i4
        val aliceClaim =
            CollabPlansCodec.buildToggleChecklistClaimPatch(created, "i1", alice, 2_001_000L)
        val bobClaim1 =
            CollabPlansCodec.buildToggleChecklistClaimPatch(created, "i1", bob, 2_001_000L)
        val bobClaim2 =
            CollabPlansCodec.buildToggleChecklistClaimPatch(created, "i2", bob, 2_001_500L)
        val carolDone =
            CollabPlansCodec.buildToggleChecklistDonePatch(created, "i3", true, carol, 2_002_000L)
        val carolAdd =
            CollabPlansCodec.buildAddChecklistItemPatch(created, "i4", "Ice", carol, 2_002_500L)

        // Verify wire keys match spec byte-for-byte
        assertEquals(true, aliceClaim.actorState[alice]?.get("claim:i1")?.value?.asBoolOrNull())
        assertEquals(true, carolDone.items["i3"]?.data?.get("done")?.asBoolOrNull())

        // Merge in two different orders -> identical CRDT state & digest
        val orderA =
            listOf(aliceClaim, bobClaim1, bobClaim2, carolDone, carolAdd)
                .fold(created, VipiCollabCore::merge)
        val orderB =
            listOf(carolAdd, bobClaim2, carolDone, bobClaim1, aliceClaim)
                .fold(created, VipiCollabCore::merge)
        assertEquals(orderA.digest, orderB.digest)

        val state = CollabPlansCodec.parseChecklist(orderA)!!
        assertTrue(state.claimable)
        assertEquals(4, state.totalCount)
        assertEquals(2, state.claimedCount) // i1 (alice+bob) and i2 (bob)
        assertEquals(1, state.doneCount) // i3
        assertEquals("2 of 4 claimed", state.progressSummary())
        assertEquals(setOf(alice, bob), state.items.first { it.id == "i1" }.claimedBy)

        // Alice unclaims i1 -> actor_state[alice]["claim:i1"] = false, Bob's claim remains intact
        val aliceUnclaim =
            CollabPlansCodec.buildToggleChecklistClaimPatch(orderA, "i1", alice, 2_003_000L)
        assertEquals(false, aliceUnclaim.actorState[alice]?.get("claim:i1")?.value?.asBoolOrNull())
        val afterUnclaim =
            CollabPlansCodec.parseChecklist(VipiCollabCore.merge(orderA, aliceUnclaim))!!
        assertEquals(setOf(bob), afterUnclaim.items.first { it.id == "i1" }.claimedBy)

        // Regular checklist (claimable = false) formats "done" summary
        val regular =
            CollabPlansCodec.createChecklist(
                checklistId = UUID.randomUUID().toString(),
                title = "Packing",
                claimable = false,
                initialItems = listOf("p1" to "Passport", "p2" to "Charger"),
                actorId = alice,
                nowMs = 3_000L,
            )
        val p1Done =
            CollabPlansCodec.buildToggleChecklistDonePatch(regular, "p1", true, alice, 3_500L)
        val regState = CollabPlansCodec.parseChecklist(VipiCollabCore.merge(regular, p1Done))!!
        assertEquals("1 of 2 done", regState.progressSummary())
    }

    @Test
    fun availabilityWinnerSelectionTieBreaksAndTimezoneProjection() {
        // 2026-12-19T00:30:00Z -> Dec 18 7:30 PM EST (America/New_York), Dec 19 9:30 AM JST
        // (Asia/Tokyo)
        val slot1Start = Instant.parse("2026-12-19T00:30:00Z").toEpochMilli()
        val slot1End = Instant.parse("2026-12-19T02:30:00Z").toEpochMilli()
        val slot2Start = Instant.parse("2026-12-20T00:30:00Z").toEpochMilli()
        val slot3Start = Instant.parse("2026-12-21T00:30:00Z").toEpochMilli()

        val avail =
            CollabPlansCodec.createAvailability(
                availabilityId = UUID.randomUUID().toString(),
                title = "Team Dinner",
                note = "Pick a night",
                slots =
                    listOf(
                        AvailabilitySlotInput("s1", slot1Start, slot1End, "Fri dinner"),
                        AvailabilitySlotInput("s2", slot2Start, null, "Sat dinner"),
                        AvailabilitySlotInput("s3", slot3Start, null, "Sun dinner"),
                    ),
                actorId = alice,
                nowMs = 4_000_000L,
            )

        // Initially no votes -> no winner
        assertNull(CollabPlansCodec.parseAvailability(avail)!!.bestSlotId)

        // s1: 2 yes, 1 no; s2: 2 yes, 0 no, 0 maybe; s3: 2 yes, 0 no, 1 maybe -> s3 wins tie-break!
        val patches =
            listOf(
                CollabPlansCodec.buildAvailabilityRsvpPatch(
                    avail,
                    "s1",
                    AvailabilityRsvp.YES,
                    alice,
                    4_001_000L,
                ),
                CollabPlansCodec.buildAvailabilityRsvpPatch(
                    avail,
                    "s1",
                    AvailabilityRsvp.YES,
                    bob,
                    4_001_000L,
                ),
                CollabPlansCodec.buildAvailabilityRsvpPatch(
                    avail,
                    "s1",
                    AvailabilityRsvp.NO,
                    carol,
                    4_001_000L,
                ),
                CollabPlansCodec.buildAvailabilityRsvpPatch(
                    avail,
                    "s2",
                    AvailabilityRsvp.YES,
                    alice,
                    4_002_000L,
                ),
                CollabPlansCodec.buildAvailabilityRsvpPatch(
                    avail,
                    "s2",
                    AvailabilityRsvp.YES,
                    bob,
                    4_002_000L,
                ),
                CollabPlansCodec.buildAvailabilityRsvpPatch(
                    avail,
                    "s3",
                    AvailabilityRsvp.YES,
                    alice,
                    4_003_000L,
                ),
                CollabPlansCodec.buildAvailabilityRsvpPatch(
                    avail,
                    "s3",
                    AvailabilityRsvp.YES,
                    bob,
                    4_003_000L,
                ),
                CollabPlansCodec.buildAvailabilityRsvpPatch(
                    avail,
                    "s3",
                    AvailabilityRsvp.MAYBE,
                    carol,
                    4_003_000L,
                ),
            )
        val merged = patches.fold(avail, VipiCollabCore::merge)
        val parsed = CollabPlansCodec.parseAvailability(merged)!!
        assertEquals("s3", parsed.bestSlotId)
        assertTrue(parsed.slots.first { it.id == "s3" }.isWinner)
        assertFalse(parsed.slots.first { it.id == "s1" }.isWinner)

        // If Carol changes s1 from NO to YES -> s1 has 3 yes and becomes the new winner
        val carolYesS1 =
            CollabPlansCodec.buildAvailabilityRsvpPatch(
                merged,
                "s1",
                AvailabilityRsvp.YES,
                carol,
                4_004_000L,
            )
        val mergedAfterFlip = VipiCollabCore.merge(merged, carolYesS1)
        assertEquals("s1", CollabPlansCodec.parseAvailability(mergedAfterFlip)!!.bestSlotId)

        // Lock slot sets locked_slot_id
        val lockPatch =
            CollabPlansCodec.buildLockAvailabilitySlotPatch(
                mergedAfterFlip,
                "s1",
                alice,
                4_005_000L,
            )
        val lockedState =
            CollabPlansCodec.parseAvailability(VipiCollabCore.merge(mergedAfterFlip, lockPatch))!!
        assertEquals("s1", lockedState.lockedSlotId)
        assertTrue(lockedState.lockedSlot!!.isLocked)

        // Timezone projection: same UTC epoch projects accurately into NY vs Tokyo
        val nyText =
            CollabPlansCodec.formatProjectedSlotTime(
                slot1Start,
                slot1End,
                ZoneId.of("America/New_York"),
                Locale.US,
            )
        val tokyoText =
            CollabPlansCodec.formatProjectedSlotTime(
                slot1Start,
                slot1End,
                ZoneId.of("Asia/Tokyo"),
                Locale.US,
            )
        assertTrue(
            "Unexpected NY: $nyText",
            nyText.contains("Dec 18") && nyText.contains("7:30 PM") && nyText.contains("9:30 PM"),
        )
        assertTrue(
            "Unexpected Tokyo: $tokyoText",
            tokyoText.contains("Dec 19") &&
                tokyoText.contains("9:30 AM") &&
                tokyoText.contains("11:30 AM"),
        )
    }

    @Test
    fun decisionAutoExpiryArchiveAndBannerSelection() {
        val eventMs = 1_800_000_000_000L
        val sixHoursMs = CollabPlansCodec.DECISION_AUTO_HIDE_GRACE_MS
        val srcMsgId = UUID.randomUUID().toString()
        val dec =
            CollabPlansCodec.createDecision(
                decisionId = UUID.randomUUID().toString(),
                summary = "Fri Dinner · Osteria",
                eventDateMs = eventMs,
                sourceMsgId = srcMsgId,
                actorId = alice,
                nowMs = eventMs - 10_000L,
            )

        assertEquals(CollabKind.DECISION, dec.kind)
        assertEquals(CollabOp.CREATE, dec.op)
        assertEquals("Fri Dinner · Osteria", dec.fields["summary"]?.value?.asStringOrNull())
        assertEquals(eventMs, dec.fields["event_date_ms"]?.value?.asLongOrNull())
        assertEquals(srcMsgId, dec.fields["source_msg_id"]?.value?.asStringOrNull())
        assertEquals(false, dec.fields["archived"]?.value?.asBoolOrNull())

        val parsed = CollabPlansCodec.parseDecision(dec)!!
        // Active before event, at event, and exactly at event + 6h
        assertTrue(parsed.isActiveAt(eventMs - 1_000L))
        assertTrue(parsed.isActiveAt(eventMs))
        assertTrue(parsed.isActiveAt(eventMs + sixHoursMs))
        // Auto-hides strictly once event_date_ms + 6h < now
        assertFalse(parsed.isActiveAt(eventMs + sixHoursMs + 1L))
        assertNotNull(CollabPlansCodec.activeBannerDecision(listOf(dec), eventMs + sixHoursMs))
        assertNull(CollabPlansCodec.activeBannerDecision(listOf(dec), eventMs + sixHoursMs + 1L))

        // Session dismissal hides banner locally
        assertNull(
            CollabPlansCodec.activeBannerDecision(
                listOf(dec),
                eventMs,
                dismissedIds = setOf(dec.id),
            )
        )

        // Archiving hides immediately even before event
        val archivePatch =
            CollabPlansCodec.buildArchiveDecisionPatch(
                dec,
                archived = true,
                actorId = bob,
                nowMs = eventMs - 5_000L,
            )
        val archived = VipiCollabCore.merge(dec, archivePatch)
        assertFalse(CollabPlansCodec.parseDecision(archived)!!.isActiveAt(eventMs - 1_000L))
        assertNull(CollabPlansCodec.activeBannerDecision(listOf(archived), eventMs - 1_000L))

        // Undated decision stays active until archived
        val undated =
            CollabPlansCodec.createDecision(
                decisionId = UUID.randomUUID().toString(),
                summary = "Book Airbnb in Alfama",
                eventDateMs = null,
                actorId = alice,
                nowMs = 10_000L,
            )
        assertTrue(CollabPlansCodec.parseDecision(undated)!!.isActiveAt(eventMs + 999_999_999L))

        // Strip label formats cleanly in viewer zone
        val nyLabel =
            CollabPlansCodec.formatDecisionStripLabel(
                parsed.copy(eventDateMs = Instant.parse("2026-12-19T00:30:00Z").toEpochMilli()),
                ZoneId.of("America/New_York"),
                Locale.US,
            )
        assertEquals("Fri Dinner · Osteria @ 7:30 PM", nyLabel)
        assertEquals(
            Instant.parse("2026-12-19T00:30:00Z").toEpochMilli(),
            CollabPlansFormatting.parseLocalDateTimeToEpochMs(
                "2026-12-18",
                "19:30",
                ZoneId.of("America/New_York"),
            ),
        )
    }
}
