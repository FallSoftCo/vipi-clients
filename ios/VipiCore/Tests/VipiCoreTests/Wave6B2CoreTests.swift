import Foundation
import XCTest
@testable import VipiCore

final class Wave6B2CoreTests: XCTestCase {
    private let alice = UUID(uuidString: "11111111-1111-1111-1111-111111111111")!
    private let bob = UUID(uuidString: "22222222-2222-2222-2222-222222222222")!
    private let carol = UUID(uuidString: "33333333-3333-3333-3333-333333333333")!
    private let baseNowMs: Int64 = 1_780_000_000_000  // 2026-05-27T21:46:40Z

    // MARK: - 1. Trip / Itinerary Planner

    func testTripSortingUpvotesURLValidationAndWireSchema() throws {
        let tripID = UUID()
        let stopLate = TripStopInput(
            id: "stop-dinner",
            day: 1,
            category: .food,
            title: "Osteria Dinner",
            time: "19:30",
            url: "https://maps.google.com/?q=Osteria",
            notes: "Ask for patio"
        )
        let stopEarly = TripStopInput(
            id: "stop-train",
            day: 1,
            category: .transit,
            title: "Shinkansen Arrival",
            time: "9:05",
            url: "http://insecure.example.com/train",  // Must be stripped!
            notes: nil
        )
        let stopUntimed = TripStopInput(
            id: "stop-walk",
            day: 1,
            category: .activity,
            title: "Gion Evening Stroll",
            time: nil,
            url: "javascript:alert(1)",  // Must be stripped!
            notes: nil
        )
        let stopDay2 = TripStopInput(
            id: "stop-stay",
            day: 2,
            category: .stay,
            title: "Ryokan Check-in",
            time: "15:00",
            url: "https://127.0.0.1/internal",  // Must be stripped!
            notes: nil
        )

        let create = TripCollabCodec.makeCreatePayload(
            tripID: tripID,
            title: "Kyoto Weekend",
            destination: "Kyoto",
            startDate: "2026-06-12",
            endDate: "2026-06-14",
            timeZoneID: "Asia/Tokyo",
            stops: [stopLate, stopUntimed, stopEarly, stopDay2],
            actorID: alice,
            nowMs: baseNowMs
        )

        // Verify exact wire schema keys via JSON round-trip.
        let encoded = try JSONEncoder().encode(create)
        let rawObj = try XCTUnwrap(JSONSerialization.jsonObject(with: encoded) as? [String: Any])
        XCTAssertEqual(rawObj["kind"] as? String, "trip")
        let rawFields = try XCTUnwrap(rawObj["fields"] as? [String: [String: Any]])
        XCTAssertEqual(rawFields["destination"]?["v"] as? String, "Kyoto")
        XCTAssertEqual(rawFields["start_date"]?["v"] as? String, "2026-06-12")
        XCTAssertEqual(rawFields["end_date"]?["v"] as? String, "2026-06-14")
        XCTAssertEqual(rawFields["tz"]?["v"] as? String, "Asia/Tokyo")

        var merged = try XCTUnwrap(VipiCollabReducer.merge(local: nil, incoming: create, nowMs: baseNowMs))

        // Alice and Bob upvote stop-dinner; Bob later removes his upvote (`null`).
        let voteAlice = TripCollabCodec.makeToggleVotePatch(
            tripID: merged.id,
            stopID: "stop-dinner",
            upvote: true,
            actorID: alice,
            lastHlc: merged.hlc,
            nowMs: baseNowMs + 100
        )
        let voteBob = TripCollabCodec.makeToggleVotePatch(
            tripID: merged.id,
            stopID: "stop-dinner",
            upvote: true,
            actorID: bob,
            lastHlc: merged.hlc,
            nowMs: baseNowMs + 200
        )
        merged = try XCTUnwrap(
            VipiCollabReducer.merge(
                local: merged, incoming: voteAlice, authenticatedSenderID: alice.uuidString, nowMs: baseNowMs + 100))
        merged = try XCTUnwrap(
            VipiCollabReducer.merge(
                local: merged, incoming: voteBob, authenticatedSenderID: bob.uuidString, nowMs: baseNowMs + 200))

        let vm1 = try XCTUnwrap(TripCollabCodec.parseState(from: merged))
        XCTAssertEqual(vm1.dayCount, 3)
        XCTAssertEqual(vm1.stops.map(\.id), ["stop-train", "stop-dinner", "stop-walk", "stop-stay"])
        XCTAssertEqual(vm1.stops[0].time, "09:05")
        XCTAssertNil(vm1.stops[0].url)
        XCTAssertEqual(vm1.stops[1].url, "https://maps.google.com/?q=Osteria")
        XCTAssertEqual(vm1.stops[1].upvoteCount, 2)
        XCTAssertTrue(vm1.stops[1].isUpvoted(by: alice.uuidString))
        XCTAssertNil(vm1.stops[2].url)
        XCTAssertNil(vm1.stops[3].url)

        // Bob toggles upvote off -> `vote:stop-dinner` becomes `.null` and upvoteCount drops to 1.
        let unvoteBob = TripCollabCodec.makeToggleVotePatch(
            tripID: merged.id,
            stopID: "stop-dinner",
            upvote: false,
            actorID: bob,
            lastHlc: merged.hlc,
            nowMs: baseNowMs + 300
        )
        XCTAssertEqual(unvoteBob.actorState[bob.uuidString.lowercased()]?["vote:stop-dinner"]?.v, .null)
        merged = try XCTUnwrap(
            VipiCollabReducer.merge(
                local: merged, incoming: unvoteBob, authenticatedSenderID: bob.uuidString, nowMs: baseNowMs + 300))

        let vm2 = try XCTUnwrap(TripCollabCodec.parseState(from: merged))
        XCTAssertEqual(vm2.stops[1].upvoteCount, 1)
        XCTAssertFalse(vm2.stops[1].isUpvoted(by: bob.uuidString))

        // Delete a stop via tombstone patch.
        let walkItem = try XCTUnwrap(merged.items["stop-walk"])
        let deletePatch = TripCollabCodec.makeDeleteStopPatch(
            tripID: merged.id,
            stopID: "stop-walk",
            existingItem: walkItem,
            actorID: alice,
            lastHlc: merged.hlc,
            nowMs: baseNowMs + 400
        )
        merged = try XCTUnwrap(
            VipiCollabReducer.merge(
                local: merged, incoming: deletePatch, authenticatedSenderID: alice.uuidString, nowMs: baseNowMs + 400))
        let vm3 = try XCTUnwrap(TripCollabCodec.parseState(from: merged))
        XCTAssertEqual(vm3.stops.map(\.id), ["stop-train", "stop-dinner", "stop-stay"])
    }

    func testTripPlaceSuggestionAndActiveTripEligibility() throws {
        let maps = try XCTUnwrap(
            TripPlaceSuggestion.detect(
                previewURL: "https://maps.google.com/maps/place/Nishiki+Market",
                previewTitle: "Nishiki Market"
            ))
        XCTAssertEqual(maps.suggestedCategory, .pin)
        XCTAssertEqual(maps.title, "Nishiki Market")

        let resy = try XCTUnwrap(
            TripPlaceSuggestion.detect(
                previewURL: "https://resy.com/cities/nyc/venues/via-carota",
                previewTitle: nil
            ))
        XCTAssertEqual(resy.suggestedCategory, .food)

        let airbnbStay = try XCTUnwrap(
            TripPlaceSuggestion.detect(
                previewURL: "https://www.airbnb.com/rooms/12345678",
                previewTitle: "Machiyaya Townhouse"
            ))
        XCTAssertEqual(airbnbStay.suggestedCategory, .stay)

        // Non-places links (articles, spotify, private URLs) must NOT show "+ Add to Trip".
        XCTAssertNil(
            TripPlaceSuggestion.detect(
                previewURL: "https://www.nytimes.com/2026/06/01/travel/kyoto.html",
                previewTitle: "Kyoto Guide"
            ))
        XCTAssertNil(
            TripPlaceSuggestion.detect(
                previewURL: "https://open.spotify.com/track/4cOdK2wGLETKBW3PvgPWqT",
                previewTitle: "Song"
            ))
        XCTAssertNil(
            TripPlaceSuggestion.detect(
                previewURL: "http://maps.google.com/?q=Paris",
                previewTitle: "Paris"
            ))

        // Active trip filtering by end_date vs nowMs.
        let upcomingPayload = TripCollabCodec.makeCreatePayload(
            title: "Future Trip",
            destination: "Kyoto",
            startDate: "2026-06-12",
            endDate: "2026-06-15",
            actorID: alice,
            nowMs: baseNowMs
        )
        let pastPayload = TripCollabCodec.makeCreatePayload(
            title: "Past Trip",
            destination: "Lisbon",
            startDate: "2025-01-01",
            endDate: "2025-01-05",
            actorID: alice,
            nowMs: baseNowMs
        )
        let upcomingObj = try XCTUnwrap(
            VipiCollabReducer.merge(local: nil, incoming: upcomingPayload, nowMs: baseNowMs))
        let pastObj = try XCTUnwrap(VipiCollabReducer.merge(local: nil, incoming: pastPayload, nowMs: baseNowMs))
        let active = TripCollabCodec.activeTrips(from: [upcomingObj, pastObj], nowMs: baseNowMs)
        XCTAssertEqual(active.map(\.title), ["Future Trip"])
    }

    // MARK: - 2. Shared Checklists & Claim Lists

    func testChecklistClaimsConvergenceAndProgressSummaries() throws {
        let create = ChecklistCollabCodec.makeCreatePayload(
            title: "Saturday Picnic",
            claimable: true,
            items: ["Blanket", "Sparkling water", "Sandwiches", "Speaker"],
            actorID: alice,
            nowMs: baseNowMs
        )
        var obj = try XCTUnwrap(VipiCollabReducer.merge(local: nil, incoming: create, nowMs: baseNowMs))
        let vmInitial = try XCTUnwrap(ChecklistCollabCodec.parseState(from: obj))
        XCTAssertTrue(vmInitial.claimable)
        XCTAssertEqual(vmInitial.progressSummary, "0 of 4 claimed")

        let item0 = vmInitial.items[0]
        let item1 = vmInitial.items[1]

        // Concurrent claims by Alice and Bob merge conflict-free in actor_state.
        let aliceClaim = ChecklistCollabCodec.makeToggleClaimPatch(
            checklistID: obj.id,
            itemID: item0.id,
            claimed: true,
            actorID: alice,
            lastHlc: obj.hlc,
            nowMs: baseNowMs + 50
        )
        let bobClaim = ChecklistCollabCodec.makeToggleClaimPatch(
            checklistID: obj.id,
            itemID: item1.id,
            claimed: true,
            actorID: bob,
            lastHlc: obj.hlc,
            nowMs: baseNowMs + 50
        )
        // Verify exact schema key `claim:<item_id>`.
        XCTAssertEqual(aliceClaim.actorState[alice.uuidString.lowercased()]?["claim:\(item0.id)"]?.v, .bool(true))

        // Out-of-order convergence check (A then B vs B then A -> identical digest).
        let ab = try XCTUnwrap(
            VipiCollabReducer.merge(
                local: VipiCollabReducer.merge(
                    local: obj, incoming: aliceClaim, authenticatedSenderID: alice.uuidString, nowMs: baseNowMs + 50),
                incoming: bobClaim,
                authenticatedSenderID: bob.uuidString,
                nowMs: baseNowMs + 60
            ))
        let ba = try XCTUnwrap(
            VipiCollabReducer.merge(
                local: VipiCollabReducer.merge(
                    local: obj, incoming: bobClaim, authenticatedSenderID: bob.uuidString, nowMs: baseNowMs + 50),
                incoming: aliceClaim,
                authenticatedSenderID: alice.uuidString,
                nowMs: baseNowMs + 60
            ))
        XCTAssertEqual(ab.digest, ba.digest)

        let vmClaimed = try XCTUnwrap(ChecklistCollabCodec.parseState(from: ab))
        XCTAssertEqual(vmClaimed.progressSummary, "2 of 4 claimed")
        XCTAssertTrue(vmClaimed.items[0].isClaimed(by: alice.uuidString))
        XCTAssertTrue(vmClaimed.items[1].isClaimed(by: bob.uuidString))

        // Regular non-claimable checklist progress summary ("1 of 2 done").
        let regularCreate = ChecklistCollabCodec.makeCreatePayload(
            title: "Packing",
            claimable: false,
            items: ["Passport", "Charger"],
            actorID: alice,
            nowMs: baseNowMs
        )
        obj = try XCTUnwrap(VipiCollabReducer.merge(local: nil, incoming: regularCreate, nowMs: baseNowMs))
        let firstID = try XCTUnwrap(ChecklistCollabCodec.parseState(from: obj)?.items.first?.id)
        let firstRaw = try XCTUnwrap(obj.items[firstID])
        let toggleDone = ChecklistCollabCodec.makeToggleDonePatch(
            checklistID: obj.id,
            itemID: firstID,
            existingItem: firstRaw,
            done: true,
            actorID: bob,
            lastHlc: obj.hlc,
            nowMs: baseNowMs + 100
        )
        obj = try XCTUnwrap(VipiCollabReducer.merge(local: obj, incoming: toggleDone, nowMs: baseNowMs + 100))
        let vmRegular = try XCTUnwrap(ChecklistCollabCodec.parseState(from: obj))
        XCTAssertFalse(vmRegular.claimable)
        XCTAssertEqual(vmRegular.progressSummary, "1 of 2 done")
    }

    // MARK: - 3. Timezone-Projected Availability Finder

    func testAvailabilityWinnerTieBreakersLockAndTimezoneProjection() throws {
        // 2026-07-03T23:30:00Z = Fri 7:30 PM EDT (America/New_York) = Sat 8:30 AM JST (Asia/Tokyo)
        let slot1Ms: Int64 = 1_783_121_400_000
        let slot2Ms: Int64 = slot1Ms + 24 * 3_600_000
        let slot3Ms: Int64 = slot1Ms + 48 * 3_600_000

        let create = AvailabilityCollabCodec.makeCreatePayload(
            title: "Team Dinner",
            note: "Pick what works best",
            slots: [
                AvailabilitySlotInput(
                    id: "slot-fri", startMs: slot1Ms, endMs: slot1Ms + 5_400_000, label: "Fri dinner"),
                AvailabilitySlotInput(id: "slot-sat", startMs: slot2Ms, endMs: nil, label: "Sat dinner"),
                AvailabilitySlotInput(id: "slot-sun", startMs: slot3Ms, endMs: nil, label: "Sun dinner")
            ],
            actorID: alice,
            nowMs: baseNowMs
        )
        var obj = try XCTUnwrap(VipiCollabReducer.merge(local: nil, incoming: create, nowMs: baseNowMs))
        XCTAssertNil(AvailabilityCollabCodec.parseState(from: obj)?.bestSlotID)

        // Slot-fri: 2 yes, 1 no. Slot-sat: 2 yes, 0 no, 1 maybe -> Slot-sat MUST win tie-break (fewest no)!
        let patches: [(UUID, String, AvailabilityRSVP)] = [
            (alice, "slot-fri", .yes),
            (bob, "slot-fri", .yes),
            (carol, "slot-fri", .no),
            (alice, "slot-sat", .yes),
            (bob, "slot-sat", .yes),
            (carol, "slot-sat", .maybe),
            (alice, "slot-sun", .yes)
        ]
        var tick = baseNowMs + 100
        for (actor, slotID, rsvp) in patches {
            let patch = AvailabilityCollabCodec.makeRSVPPatch(
                availabilityID: obj.id,
                slotID: slotID,
                rsvp: rsvp,
                actorID: actor,
                lastHlc: obj.hlc,
                nowMs: tick
            )
            obj = try XCTUnwrap(
                VipiCollabReducer.merge(
                    local: obj, incoming: patch, authenticatedSenderID: actor.uuidString, nowMs: tick))
            tick += 10
        }

        let vm = try XCTUnwrap(AvailabilityCollabCodec.parseState(from: obj))
        XCTAssertEqual(vm.bestSlotID, "slot-sat")
        XCTAssertEqual(vm.slots.first(where: { $0.id == "slot-fri" })?.noCount, 1)
        XCTAssertEqual(vm.slots.first(where: { $0.id == "slot-sat" })?.maybeCount, 1)

        // Lock slot-sat -> sets `locked_slot_id`.
        let lockPatch = AvailabilityCollabCodec.makeLockSlotPatch(
            availabilityID: obj.id,
            slotID: "slot-sat",
            actorID: alice,
            lastHlc: obj.hlc,
            nowMs: tick + 10
        )
        obj = try XCTUnwrap(VipiCollabReducer.merge(local: obj, incoming: lockPatch, nowMs: tick + 10))
        let lockedVM = try XCTUnwrap(AvailabilityCollabCodec.parseState(from: obj))
        XCTAssertEqual(lockedVM.lockedSlotID, "slot-sat")
        XCTAssertEqual(lockedVM.lockedSlot?.label, "Sat dinner")

        // Timezone projection produces distinct local wall-clock projections for NYC vs Tokyo.
        let nyc = try XCTUnwrap(TimeZone(identifier: "America/New_York"))
        let tokyo = try XCTUnwrap(TimeZone(identifier: "Asia/Tokyo"))
        let enUS = Locale(identifier: "en_US_POSIX")
        let nycText = AvailabilityTimeFormatter.projectedSlotText(
            startMs: slot1Ms, endMs: slot1Ms + 5_400_000, timeZone: nyc, locale: enUS)
        let tokyoText = AvailabilityTimeFormatter.projectedSlotText(
            startMs: slot1Ms, endMs: slot1Ms + 5_400_000, timeZone: tokyo, locale: enUS)
        XCTAssertTrue(nycText.contains("7:30"), "Expected 7:30 PM EDT, got \(nycText)")
        XCTAssertTrue(tokyoText.contains("8:30"), "Expected 8:30 AM JST, got \(tokyoText)")
        XCTAssertNotEqual(nycText, tokyoText)
    }

    // MARK: - 4. Decision Pin Auto-Expiry & Plans Drawer Projection

    func testDecisionAutoExpiryAndPlansDrawerProjection() throws {
        let eventMs = baseNowMs + 2 * 3_600_000  // 2 hours in the future
        let sourceID = UUID().uuidString.lowercased()
        let create = DecisionCollabCodec.makeCreatePayload(
            summary: "Fri Dinner · Osteria @ 7:30 PM",
            eventDateMs: eventMs,
            sourceMsgID: sourceID,
            actorID: alice,
            nowMs: baseNowMs
        )
        var decisionObj = try XCTUnwrap(VipiCollabReducer.merge(local: nil, incoming: create, nowMs: baseNowMs))
        let vm = try XCTUnwrap(DecisionCollabCodec.parseState(from: decisionObj))
        XCTAssertEqual(vm.sourceMsgID, sourceID)
        XCTAssertFalse(vm.archived)

        // Active at event time and at exact +6h boundary; auto-hides at +6h + 1ms!
        XCTAssertTrue(vm.isActive(nowMs: eventMs))
        XCTAssertTrue(vm.isActive(nowMs: eventMs + DecisionCollabCodec.expiryGraceMs))
        XCTAssertFalse(vm.isActive(nowMs: eventMs + DecisionCollabCodec.expiryGraceMs + 1))

        // Archive patch hides it immediately even before event time.
        let archivePatch = DecisionCollabCodec.makeArchivePatch(
            decisionID: decisionObj.id,
            archived: true,
            actorID: alice,
            lastHlc: decisionObj.hlc,
            nowMs: baseNowMs + 100
        )
        decisionObj = try XCTUnwrap(
            VipiCollabReducer.merge(local: decisionObj, incoming: archivePatch, nowMs: baseNowMs + 100))
        let archivedVM = try XCTUnwrap(DecisionCollabCodec.parseState(from: decisionObj))
        XCTAssertTrue(archivedVM.archived)
        XCTAssertFalse(archivedVM.isActive(nowMs: baseNowMs + 200))

        // Unified Plans drawer projection across all 5 kinds excludes archived decisions and supports search.
        let activeDecision = try XCTUnwrap(
            VipiCollabReducer.merge(
                local: nil,
                incoming: DecisionCollabCodec.makeCreatePayload(
                    summary: "Book Hakone Ryokan",
                    eventDateMs: nil,
                    actorID: alice,
                    nowMs: baseNowMs + 1
                ),
                nowMs: baseNowMs + 1
            ))
        let trip = try XCTUnwrap(
            VipiCollabReducer.merge(
                local: nil,
                incoming: TripCollabCodec.makeCreatePayload(
                    title: "Japan Autumn",
                    destination: "Kyoto",
                    startDate: "2026-10-10",
                    endDate: "2026-10-15",
                    actorID: alice,
                    nowMs: baseNowMs + 2
                ),
                nowMs: baseNowMs + 2
            ))
        let checklist = try XCTUnwrap(
            VipiCollabReducer.merge(
                local: nil,
                incoming: ChecklistCollabCodec.makeCreatePayload(
                    title: "Camp Gear",
                    claimable: true,
                    items: ["Tent"],
                    actorID: alice,
                    nowMs: baseNowMs + 3
                ),
                nowMs: baseNowMs + 3
            ))
        let availability = try XCTUnwrap(
            VipiCollabReducer.merge(
                local: nil,
                incoming: AvailabilityCollabCodec.makeCreatePayload(
                    title: "Flight sync",
                    slots: [
                        AvailabilitySlotInput(startMs: eventMs, label: "Mon"),
                        AvailabilitySlotInput(startMs: eventMs + 86_400_000, label: "Tue")
                    ],
                    actorID: alice,
                    nowMs: baseNowMs + 4
                ),
                nowMs: baseNowMs + 4
            ))
        let tabSplit = try XCTUnwrap(
            VipiCollabReducer.merge(
                local: nil,
                incoming: TabSplitCollabCodec.makeCreatePayload(
                    title: "Ramen lunch",
                    currency: "USD",
                    totalMinor: 4200,
                    creditorID: alice,
                    mode: .equal,
                    sharesMinor: [alice.uuidString.lowercased(): 2100, bob.uuidString.lowercased(): 2100],
                    creditorRails: [],
                    nowMs: baseNowMs + 5
                ),
                nowMs: baseNowMs + 5
            ))

        let projected = CollabPlansDrawerProjector.project(
            objects: [decisionObj, activeDecision, trip, checklist, availability, tabSplit],
            nowMs: baseNowMs + 10
        )
        XCTAssertEqual(projected.count, 5)
        XCTAssertEqual(Set(projected.map(\.kind)), [.decision, .trip, .checklist, .availability, .tabSplit])

        let filtered = CollabPlansDrawerProjector.filter(projected, query: "kyoto")
        XCTAssertEqual(filtered.map(\.kind), [.trip])
    }
}
