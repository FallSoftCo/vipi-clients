import Foundation
import VipiCore
import XCTest
@testable import Vipi

@MainActor final class Wave6B2Tests: XCTestCase {
    private func cleanup(accounts: [UUID], root: URL, vaults: [MessageVault]) {
        for vault in vaults { try? vault.close() }
        try? FileManager.default.removeItem(at: root)
        for id in accounts {
            KeychainStore.delete(account: "messages-" + id.uuidString.lowercased())
        }
    }

    private func makePair(acceptPeers: Bool = true) throws -> (
        alice: UUID, bob: UUID, root: URL,
        aliceVault: MessageVault, bobVault: MessageVault,
        aliceCore: MessagingCore, bobCore: MessagingCore
    ) {
        let alice = UUID()
        let bob = UUID()
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("w6b2-\(UUID())")
        let aliceVault = try MessageVault(account: alice, directory: root.appendingPathComponent("a"))
        let bobVault = try MessageVault(account: bob, directory: root.appendingPathComponent("b"))
        let aliceCore = try MessagingCore(vault: aliceVault)
        let bobCore = try MessagingCore(vault: bobVault)
        let now = Int64(Date().timeIntervalSince1970 * 1000)

        let bobKeys = try bobCore.keys.publication(now: now, count: 1)
        let reqID = UUID()
        _ = try aliceCore.keys.establish(
            peer: bob,
            requestID: reqID,
            response: ClaimedKeys(
                request_id: reqID,
                user_id: bob,
                device_id: bobCore.device.id,
                signal_device_id: 1,
                registration_id: bobKeys.registration_id,
                identity_key: bobKeys.identity_key,
                signed: bobKeys.signed,
                one_time: try XCTUnwrap(bobKeys.one_time.first)
            )
        )
        if acceptPeers {
            try MessageRequests.accept(bobVault, peer: alice)
            try MessageRequests.accept(aliceVault, peer: bob)
        }
        return (alice, bob, root, aliceVault, bobVault, aliceCore, bobCore)
    }

    // MARK: - 1. Trip Persistence, Upvotes & Places "+ Add to Trip" Eligibility

    func testTripPersistenceConvergenceAndPlacesAddToTripEligibility() throws {
        let env = try makePair()
        defer { cleanup(accounts: [env.alice, env.bob], root: env.root, vaults: [env.aliceVault, env.bobVault]) }
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        let bobHistory = try ConversationHistory(vault: env.bobVault)

        let startDate = TripCollabCodec.formatISODate(Date(timeIntervalSince1970: Double(now) / 1000.0 + 86_400))
        let endDate = TripCollabCodec.formatISODate(Date(timeIntervalSince1970: Double(now) / 1000.0 + 4 * 86_400))

        // Before any trip exists, Places links are NOT eligible for "+ Add to Trip".
        XCTAssertTrue(
            TripCollabCodec.activeTrips(
                from: VipiCollabStore.list(env.bobVault, ref: .direct(env.alice), kind: .trip),
                nowMs: now
            ).isEmpty
        )

        // Alice creates a Trip and sends to Bob.
        let tripID = UUID()
        let createTrip = TripCollabCodec.makeCreatePayload(
            tripID: tripID,
            title: "Kyoto Food Tour",
            destination: "Kyoto",
            startDate: startDate,
            endDate: endDate,
            timeZoneID: "Asia/Tokyo",
            stops: [
                TripStopInput(
                    id: "stop-1",
                    day: 1,
                    category: .stay,
                    title: "Hotel Check-in",
                    time: "15:00",
                    url: "https://www.airbnb.com/rooms/99887766",
                    notes: nil
                )
            ],
            actorID: env.alice,
            nowMs: now
        )
        let env1 = try env.aliceCore.queue(
            id: UUID(),
            peer: env.bob,
            text: TripCollabCodec.fallbackCreateText(
                title: "Kyoto Food Tour", destination: "Kyoto", startDate: startDate, endDate: endDate, stopCount: 1),
            createdAt: now,
            now: now,
            collabObj: createTrip
        )
        XCTAssertFalse(env1.requiresChatFeatures)
        _ = try env.bobCore.receive(env1, now: now)

        // Now Bob has an active Trip; a Places link becomes eligible for "+ Add to Trip" with zero HTTP fetches.
        let activeTrips = TripCollabCodec.activeTrips(
            from: VipiCollabStore.list(env.bobVault, ref: .direct(env.alice), kind: .trip),
            nowMs: now
        )
        XCTAssertEqual(activeTrips.count, 1)
        let place = try XCTUnwrap(
            TripPlaceSuggestion.detect(
                previewURL: "https://maps.google.com/maps/place/Nishiki+Market",
                previewTitle: "Nishiki Market"
            )
        )
        XCTAssertEqual(place.suggestedCategory, .pin)
        // Articles remain ineligible even with an active Trip.
        XCTAssertNil(
            TripPlaceSuggestion.detect(
                previewURL: "https://en.wikipedia.org/wiki/Kyoto",
                previewTitle: "Kyoto"
            )
        )

        // Bob appends the Places link into Day 1 at 12:00 and upvotes it via silent patches.
        let bobTrip1 = try XCTUnwrap(
            VipiCollabStore.load(env.bobVault, ref: .direct(env.alice), objectID: tripID.uuidString))
        let addPlacePatch = TripCollabCodec.makeUpsertStopPatch(
            tripID: bobTrip1.id,
            stop: TripStopInput(
                id: "stop-nishiki",
                day: 1,
                category: place.suggestedCategory,
                title: place.title,
                time: "12:00",
                url: place.url,
                notes: nil
            ),
            existingRank: nil,
            existingItems: bobTrip1.items,
            actorID: env.bob,
            lastHlc: bobTrip1.hlc,
            nowMs: now + 500
        )
        let env2 = try env.bobCore.queue(
            id: UUID(),
            peer: env.alice,
            text: "Added Nishiki Market to Day 1",
            createdAt: now + 500,
            now: now + 500,
            silent: true,
            collabObj: addPlacePatch
        )
        XCTAssertTrue(env2.silent)
        _ = try env.aliceCore.receive(env2, now: now + 500)

        let bobTrip2 = try XCTUnwrap(
            VipiCollabStore.load(env.bobVault, ref: .direct(env.alice), objectID: tripID.uuidString))
        let votePatch = TripCollabCodec.makeToggleVotePatch(
            tripID: bobTrip2.id,
            stopID: "stop-nishiki",
            upvote: true,
            actorID: env.bob,
            lastHlc: bobTrip2.hlc,
            nowMs: now + 1000
        )
        let env3 = try env.bobCore.queue(
            id: UUID(),
            peer: env.alice,
            text: "Upvoted Nishiki Market",
            createdAt: now + 1000,
            now: now + 1000,
            silent: true,
            collabObj: votePatch
        )
        _ = try env.aliceCore.receive(env3, now: now + 1000)

        // Both sides converge to identical digest, chronological order (12:00 before 15:00), and 1 timeline row.
        let aliceFinal = try XCTUnwrap(
            VipiCollabStore.load(env.aliceVault, ref: .direct(env.bob), objectID: tripID.uuidString))
        let bobFinal = try XCTUnwrap(
            VipiCollabStore.load(env.bobVault, ref: .direct(env.alice), objectID: tripID.uuidString))
        XCTAssertEqual(aliceFinal.digest, bobFinal.digest)
        XCTAssertEqual(try bobHistory.messages(peer: env.alice).count, 1)

        let parsed = try XCTUnwrap(TripCollabCodec.parseState(from: aliceFinal))
        XCTAssertEqual(parsed.stops.map(\.id), ["stop-nishiki", "stop-1"])
        XCTAssertEqual(parsed.stops.first?.upvoteCount, 1)
    }

    // MARK: - 2. Checklist, Availability -> Lock as Decision, Plans Drawer & Atomic Purge

    func testPlansDrawerListingChecklistAvailabilityDecisionAndAtomicPurge() throws {
        let env = try makePair()
        defer { cleanup(accounts: [env.alice, env.bob], root: env.root, vaults: [env.aliceVault, env.bobVault]) }
        let now = Int64(Date().timeIntervalSince1970 * 1000)

        // 1. Persist a Trip, Claimable Checklist, Availability Finder, Tab Split, and Decision in Alice's vault.
        let startDate = TripCollabCodec.formatISODate(Date(timeIntervalSince1970: Double(now) / 1000.0 + 86_400))
        let endDate = TripCollabCodec.formatISODate(Date(timeIntervalSince1970: Double(now) / 1000.0 + 3 * 86_400))

        let tripPayload = TripCollabCodec.makeCreatePayload(
            title: "Kyoto Escape",
            destination: "Kyoto",
            startDate: startDate,
            endDate: endDate,
            actorID: env.alice,
            nowMs: now + 1
        )
        _ = try env.aliceCore.queue(
            id: UUID(), peer: env.bob, text: "Trip: Kyoto Escape", createdAt: now + 1, now: now + 1,
            collabObj: tripPayload)

        let checklistID = UUID()
        let checklistPayload = ChecklistCollabCodec.makeCreatePayload(
            checklistID: checklistID,
            title: "Picnic Supplies",
            claimable: true,
            items: ["Blanket", "Drinks", "Fruit"],
            actorID: env.alice,
            nowMs: now + 2
        )
        let mCheck = try env.aliceCore.queue(
            id: UUID(), peer: env.bob, text: "Claim list: Picnic Supplies · 0 of 3 claimed",
            createdAt: now + 2, now: now + 2, collabObj: checklistPayload)
        _ = try env.bobCore.receive(mCheck, now: now + 2)

        // Bob claims item 0 via silent patch -> converges cleanly on Alice's side.
        let bobChecklist = try XCTUnwrap(
            VipiCollabStore.load(env.bobVault, ref: .direct(env.alice), objectID: checklistID.uuidString))
        let firstItemID = try XCTUnwrap(ChecklistCollabCodec.parseState(from: bobChecklist)?.items.first?.id)
        let claimPatch = ChecklistCollabCodec.makeToggleClaimPatch(
            checklistID: bobChecklist.id,
            itemID: firstItemID,
            claimed: true,
            actorID: env.bob,
            lastHlc: bobChecklist.hlc,
            nowMs: now + 3
        )
        let mClaim = try env.bobCore.queue(
            id: UUID(), peer: env.alice, text: "Claimed Blanket",
            createdAt: now + 3, now: now + 3, silent: true, collabObj: claimPatch)
        _ = try env.aliceCore.receive(mClaim, now: now + 3)

        let aliceChecklist = try XCTUnwrap(
            VipiCollabStore.load(env.aliceVault, ref: .direct(env.bob), objectID: checklistID.uuidString))
        XCTAssertEqual(ChecklistCollabCodec.parseState(from: aliceChecklist)?.progressSummary, "1 of 3 claimed")

        // Availability Finder -> RSVP -> Lock as Decision (sets locked_slot_id AND creates decision collab_obj).
        let slot1Ms = now + 24 * 3_600_000
        let slot2Ms = now + 48 * 3_600_000
        let availID = UUID()
        let availPayload = AvailabilityCollabCodec.makeCreatePayload(
            availabilityID: availID,
            title: "Fri Dinner",
            slots: [
                AvailabilitySlotInput(id: "s1", startMs: slot1Ms, label: "Osteria 7:30 PM"),
                AvailabilitySlotInput(id: "s2", startMs: slot2Ms, label: "Ramen 8:00 PM")
            ],
            actorID: env.alice,
            nowMs: now + 4
        )
        _ = try env.aliceCore.queue(
            id: UUID(), peer: env.bob, text: "Availability: Fri Dinner · 2 options",
            createdAt: now + 4, now: now + 4, collabObj: availPayload)

        let availObj = try XCTUnwrap(
            VipiCollabStore.load(env.aliceVault, ref: .direct(env.bob), objectID: availID.uuidString))
        let lockPatch = AvailabilityCollabCodec.makeLockSlotPatch(
            availabilityID: availObj.id,
            slotID: "s1",
            actorID: env.alice,
            lastHlc: availObj.hlc,
            nowMs: now + 5
        )
        _ = try env.aliceCore.queue(
            id: UUID(), peer: env.bob, text: "Locked time", createdAt: now + 5, now: now + 5,
            silent: true, collabObj: lockPatch)

        let decisionID = UUID()
        let decisionPayload = DecisionCollabCodec.makeCreatePayload(
            decisionID: decisionID,
            summary: "Fri Dinner · Osteria @ 7:30 PM",
            eventDateMs: slot1Ms,
            actorID: env.alice,
            nowMs: now + 6
        )
        _ = try env.aliceCore.queue(
            id: UUID(), peer: env.bob, text: "Decision: Fri Dinner · Osteria @ 7:30 PM",
            createdAt: now + 6, now: now + 6, collabObj: decisionPayload)

        let tabSplitPayload = TabSplitCollabCodec.makeCreatePayload(
            title: "Coffee Run",
            currency: "USD",
            totalMinor: 1800,
            creditorID: env.alice,
            mode: .equal,
            sharesMinor: [env.alice.uuidString.lowercased(): 900, env.bob.uuidString.lowercased(): 900],
            creditorRails: [],
            nowMs: now + 7
        )
        _ = try env.aliceCore.queue(
            id: UUID(), peer: env.bob, text: "Tab split: Coffee Run · $18.00",
            createdAt: now + 7, now: now + 7, collabObj: tabSplitPayload)

        // Verify Plans drawer model lists all 5 active collab objects and supports search!
        let drawer = ChatMediaDrawerModel(vault: env.aliceVault, ref: .direct(env.bob))
        drawer.selectPlans()
        XCTAssertTrue(drawer.showingPlans)
        XCTAssertEqual(drawer.displayedPlans.count, 5)
        XCTAssertEqual(
            Set(drawer.displayedPlans.map(\.kind)),
            [.trip, .checklist, .availability, .decision, .tabSplit]
        )

        drawer.searchQuery = "Osteria"
        XCTAssertEqual(Set(drawer.displayedPlans.map(\.kind)), [.availability, .decision])
        drawer.searchQuery = ""

        // Archive the decision -> hides from active decisions and Plans drawer!
        let decObj = try XCTUnwrap(
            VipiCollabStore.load(env.aliceVault, ref: .direct(env.bob), objectID: decisionID.uuidString))
        let archivePatch = DecisionCollabCodec.makeArchivePatch(
            decisionID: decObj.id,
            archived: true,
            actorID: env.alice,
            lastHlc: decObj.hlc,
            nowMs: now + 8
        )
        _ = try env.aliceCore.queue(
            id: UUID(), peer: env.bob, text: "Archived decision", createdAt: now + 8, now: now + 8,
            silent: true, collabObj: archivePatch)
        drawer.reloadPlans(nowMs: now + 9)
        XCTAssertEqual(drawer.displayedPlans.count, 4)
        XCTAssertFalse(drawer.displayedPlans.contains { $0.kind == .decision })

        // Atomic purge wipes every Wave 6B-1 & 6B-2 collab object cleanly.
        try env.aliceCore.journal.deleteConversation(peer: env.bob)
        XCTAssertTrue(VipiCollabStore.list(env.aliceVault, ref: .direct(env.bob)).isEmpty)
    }

    // MARK: - 3. Fail-Closed Trust Gate on Unaccepted Message Requests & Group Purge

    func testUnacceptedMessageRequestBlocksPlansAndGroupPurgeClearsAll() throws {
        let env = try makePair(acceptPeers: false)
        defer { cleanup(accounts: [env.alice, env.bob], root: env.root, vaults: [env.aliceVault, env.bobVault]) }
        let now = Int64(Date().timeIntervalSince1970 * 1000)

        let decisionPayload = DecisionCollabCodec.makeCreatePayload(
            summary: "Untrusted Pin",
            actorID: env.alice,
            nowMs: now
        )
        let msg = try env.aliceCore.queue(
            id: UUID(), peer: env.bob, text: "Decision: Untrusted Pin", createdAt: now, now: now,
            collabObj: decisionPayload)
        _ = try env.bobCore.receive(msg, now: now)

        // Fail-closed: Bob's VipiCollabStore MUST NOT store or list objects from unaccepted message request peers.
        XCTAssertTrue(VipiCollabStore.list(env.bobVault, ref: .direct(env.alice)).isEmpty)

        // Group atomic purge cleans all Wave 6B-2 kinds cleanly.
        let groupID = UUID()
        let groupTrip = TripCollabCodec.makeCreatePayload(
            title: "Group Ski Trip", destination: "Zermatt", startDate: "2027-01-10", endDate: "2027-01-14",
            actorID: env.alice, nowMs: now)
        try env.aliceVault.transaction {
            _ = try VipiCollabStore.applyOutgoingInTransaction(
                env.aliceVault, ref: .group(groupID), payload: groupTrip, now: now)
        }
        XCTAssertEqual(VipiCollabStore.list(env.aliceVault, ref: .group(groupID)).count, 1)
        try env.aliceVault.transaction {
            try VipiCollabStore.purgeGroupInTransaction(env.aliceVault, group: groupID)
        }
        XCTAssertTrue(VipiCollabStore.list(env.aliceVault, ref: .group(groupID)).isEmpty)
    }
}
