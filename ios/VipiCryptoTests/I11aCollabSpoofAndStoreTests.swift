import Foundation
import VipiCore
import XCTest

@testable import Vipi

/// Physical-device verification of I11a security & store invariants:
/// - `payment_request` creditor spoof enforcement across `PeerPaymentProfileStore` / `FriendConversationCollab` / `TabSplitCards`
/// - `VipiCollabStore.isApprovedGroupMemberInTransaction` `"group-active"` membership gate
/// - `VipiCollabStore` canonical 65th-actor eviction matching `wire-vectors-v1.json`
/// - `TabSplitCurrency` 3-decimal & 0-decimal currency catalog parity
@MainActor final class I11aCollabSpoofAndStoreTests: XCTestCase {
    private func makeVault() throws -> (account: UUID, root: URL, vault: MessageVault) {
        let account = UUID()
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("i11a-\(UUID())")
        let vault = try MessageVault(account: account, directory: root)
        return (account, root, vault)
    }

    private func cleanup(account: UUID, root: URL, vault: MessageVault) {
        try? vault.close()
        try? FileManager.default.removeItem(at: root)
        KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
    }

    private func loadBundledJSON(_ name: String) throws -> [String: Any] {
        let url = try XCTUnwrap(
            Bundle(for: Self.self).url(forResource: name, withExtension: "json"),
            "Missing bundled fixture \(name).json"
        )
        let data = try Data(contentsOf: url)
        return try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
    }

    func testPaymentRequestCreditorSpoofAuthorizationGuard() throws {
        let alice = UUID()
        let bob = UUID()
        let carol = UUID()
        let splitID = UUID().uuidString.lowercased()
        let rail = PaymentRail(kind: .venmo, handle: "maya-chen", currency: "USD", priority: 1)

        // Incoming from bob claiming bob (uppercase UUID) -> allowed (canonical case-insensitive match).
        let validIncoming = PaymentRequestPayload(
            splitID: splitID,
            title: "Dinner",
            amountMinor: 2500,
            currency: "USD",
            memo: "Dinner",
            creditorID: bob.uuidString.uppercased(),
            creditorRails: [rail]
        )
        XCTAssertTrue(
            PeerPaymentProfileStore.isAuthorizedPaymentRequest(
                validIncoming, outgoing: false, peer: bob, accountID: alice)
        )

        // Incoming from bob claiming carol -> REJECTED!
        let spoofedIncoming = PaymentRequestPayload(
            splitID: splitID,
            title: "Pay Carol",
            amountMinor: 5000,
            currency: "USD",
            memo: "Spoof",
            creditorID: carol.uuidString.lowercased(),
            creditorRails: [rail]
        )
        XCTAssertFalse(
            PeerPaymentProfileStore.isAuthorizedPaymentRequest(
                spoofedIncoming, outgoing: false, peer: bob, accountID: alice)
        )

        // Outgoing claiming bob instead of self (alice) -> REJECTED!
        let spoofedOutgoing = PaymentRequestPayload(
            splitID: splitID,
            title: "Wrong sender",
            amountMinor: 5000,
            currency: "USD",
            memo: "Spoof",
            creditorID: bob.uuidString.lowercased(),
            creditorRails: [rail]
        )
        XCTAssertFalse(
            PeerPaymentProfileStore.isAuthorizedPaymentRequest(
                spoofedOutgoing, outgoing: true, peer: bob, accountID: alice)
        )

        // Outgoing claiming self (uppercase) -> allowed!
        let validOutgoing = PaymentRequestPayload(
            splitID: splitID,
            title: "Dinner",
            amountMinor: 2500,
            currency: "USD",
            memo: "Dinner",
            creditorID: alice.uuidString.uppercased(),
            creditorRails: [rail]
        )
        XCTAssertTrue(
            PeerPaymentProfileStore.isAuthorizedPaymentRequest(
                validOutgoing, outgoing: true, peer: bob, accountID: alice)
        )

        // Invalid amount (exceeds maxAmountMinor) -> REJECTED even when creditor matches!
        let oversized = PaymentRequestPayload(
            splitID: splitID,
            title: "Huge",
            amountMinor: TabSplitCurrency.maxAmountMinor + 1,
            currency: "USD",
            memo: "Huge",
            creditorID: bob.uuidString.lowercased(),
            creditorRails: [rail]
        )
        XCTAssertFalse(
            PeerPaymentProfileStore.isAuthorizedPaymentRequest(
                oversized, outgoing: false, peer: bob, accountID: alice)
        )
    }

    func testVipiCollabStoreRequiresGroupActiveMembershipWhenPresent() throws {
        let env = try makeVault()
        defer { cleanup(account: env.account, root: env.root, vault: env.vault) }

        let peer = UUID()
        let groupID = UUID()
        let otherGroupID = UUID()
        let splitID = UUID()
        let now: Int64 = 1_765_670_400_000
        try MessageRequests.accept(env.vault, peer: peer)

        let selfMember = GroupMember(
            user_id: env.account, display_name: "Me", username: "me", role: .owner,
            joined_epoch: 1, device_id: UUID()
        )
        let ownerRoster = GroupSnapshot(
            id: groupID, title: "Trip", epoch: 1, state: "active",
            members: [selfMember], invitations: []
        )
        let membership = GroupsMembership(vault: env.vault)
        try membership.createdLocally(ownerRoster, expectedID: groupID)
        let addPeer = GroupRosterTransition(
            actor_id: env.account,
            action: .add,
            target_id: peer,
            from_revision: 1,
            to_revision: 2,
            server_epoch: 2,
            previous_members: [GroupApprovedPerson(user_id: env.account, role: .owner)],
            members: [
                GroupApprovedPerson(user_id: env.account, role: .owner),
                GroupApprovedPerson(user_id: peer, role: .member)
            ]
        )
        try env.vault.transaction {
            try membership.applyInTransaction(addPeer, group: groupID, authenticatedSender: env.account)
        }

        let split = TabSplitCollabCodec.makeCreatePayload(
            splitID: splitID,
            groupID: groupID,
            title: "Hotel",
            currency: "KWD",
            totalMinor: 10500,
            creditorID: env.account,
            mode: .equal,
            sharesMinor: [env.account.uuidString.lowercased(): 5250, peer.uuidString.lowercased(): 5250],
            creditorRails: [],
            nowMs: now
        )
        try env.vault.transaction {
            _ = try VipiCollabStore.applyOutgoingInTransaction(
                env.vault, ref: .group(groupID), payload: split, now: now)
        }

        // Group explicitly excluded from "group-active"/"ids" (even though "group-approved" is still cached) -> denied!
        try env.vault.transaction {
            try env.vault.put("group-active", "ids", JSONEncoder().encode([otherGroupID]))
            XCTAssertFalse(
                try VipiCollabStore.isApprovedGroupMemberInTransaction(env.vault, groupID: groupID, memberID: peer))
        }
        XCTAssertNil(
            VipiCollabStore.loadTabSplit(
                env.vault, primaryRef: .direct(peer), groupID: groupID, splitID: splitID.uuidString)
        )

        // Corrupt "group-active"/"ids" -> fail closed!
        try env.vault.transaction {
            try env.vault.put("group-active", "ids", Data("corrupt-json".utf8))
            XCTAssertFalse(
                try VipiCollabStore.isApprovedGroupMemberInTransaction(env.vault, groupID: groupID, memberID: peer))
        }

        // Empty "group-active"/"ids" (departed all groups) -> denied!
        try env.vault.transaction {
            try env.vault.put("group-active", "ids", JSONEncoder().encode([UUID]()))
            XCTAssertFalse(
                try VipiCollabStore.isApprovedGroupMemberInTransaction(env.vault, groupID: groupID, memberID: peer))
        }

        // Group restored in "group-active"/"ids" -> allowed!
        try env.vault.transaction {
            try env.vault.put("group-active", "ids", JSONEncoder().encode([groupID]))
            XCTAssertTrue(
                try VipiCollabStore.isApprovedGroupMemberInTransaction(env.vault, groupID: groupID, memberID: peer))
        }
        XCTAssertNotNil(
            VipiCollabStore.loadTabSplit(
                env.vault, primaryRef: .direct(peer), groupID: groupID, splitID: splitID.uuidString)
        )
    }

    func testVipiCollabStoreCanonical65thActorEvictionMatchesWireVector() throws {
        let env = try makeVault()
        defer { cleanup(account: env.account, root: env.root, vault: env.vault) }

        let root = try loadBundledJSON("wire-vectors-v1")
        let boundary = try XCTUnwrap((root["collab_obj"] as? [String: Any])?["boundary_cases"] as? [String: Any])
        let evCase = try XCTUnwrap(
            (boundary["actor_eviction_max_cap_cases"] as? [String: Any])?["eviction_case"] as? [String: Any])
        let decoder = JSONDecoder()
        let localPayload = try decoder.decode(
            VipiCollabPayload.self, from: Data(try XCTUnwrap(evCase["local_wire_json"] as? String).utf8))
        let remotePayload = try decoder.decode(
            VipiCollabPayload.self, from: Data(try XCTUnwrap(evCase["remote_patch_wire_json"] as? String).utf8))
        let actor65 = try XCTUnwrap(UUID(uuidString: try XCTUnwrap(evCase["newest_retained_actor_id"] as? String)))
        let actor1 = try XCTUnwrap(evCase["oldest_evicted_actor_id"] as? String)
        let groupID = UUID()

        let merged = try env.vault.transaction { () -> VipiCollabObject? in
            // Seed 64-actor snapshot directly (unauthenticated historical sync) then receive 65th actor patch.
            guard let seeded = VipiCollabReducer.merge(local: nil, incoming: localPayload) else { return nil }
            let key = VipiCollabStore.recordKey(ref: .group(groupID), objectID: seeded.id)
            try env.vault.put(VipiCollabStore.objectKind, key, JSONEncoder().encode(seeded))
            return try VipiCollabStore.applyIncomingInTransaction(
                env.vault, ref: .group(groupID), payload: remotePayload, sender: actor65, now: 1_765_670_400_065)
        }
        let result = try XCTUnwrap(merged)
        XCTAssertEqual(result.actorState.count, 64)
        XCTAssertNil(result.actorState[actor1])
        XCTAssertNotNil(result.actorState[actor65.uuidString.lowercased()])
        XCTAssertEqual(result.digest, evCase["expected_evicted_merged_digest"] as? String)
    }

    func testSupportedCurrenciesIncludesThreeDecimalAndZeroDecimalISO4217() {
        for code in ["BHD", "IQD", "JOD", "KWD", "LYD", "OMR", "TND"] {
            XCTAssertTrue(TabSplitCurrency.supportedCurrencies.contains(code), "Missing 3-dec currency \(code)")
            XCTAssertEqual(TabSplitCurrency.minorExponent(for: code), 3, code)
            XCTAssertEqual(TabSplitCurrency.parseUserAmount("10.500", currency: code), 10500, code)
            XCTAssertEqual(TabSplitCurrency.format(minor: 10500, currency: code), "10.500 \(code)", code)
        }
        for code in ["JPY", "KRW", "VND", "CLP", "ISK"] {
            XCTAssertTrue(TabSplitCurrency.supportedCurrencies.contains(code), "Missing 0-dec currency \(code)")
            XCTAssertEqual(TabSplitCurrency.minorExponent(for: code), 0, code)
        }
        XCTAssertTrue(TabSplitCurrency.supportedCurrencies.contains("SAR"))
    }

    func testVipiCollabStoreEnforces32CapOnNonSharePrefixItemsAndSharesMinorField() throws {
        let env = try makeVault()
        defer { cleanup(account: env.account, root: env.root, vault: env.vault) }
        let now: Int64 = 1_765_670_400_000
        let hlc = VipiCollabHLC.next(nowMs: now, last: nil, actorID: env.account.uuidString.lowercased()).rawValue
        let creditorKey = env.account.uuidString.lowercased()

        // 33 non-`share:` items carrying `participant_id` -> rejected by 32-participant cap!
        var aliasItems: [String: CollabItem] = [:]
        for i in 1...33 {
            let pid = String(format: "00000000-0000-4000-8000-%012d", i)
            aliasItems["z:\(pid)"] = CollabItem(
                rank: "a\(i)", deleted: false, hlc: hlc,
                data: ["participant_id": .string(pid), "amount_minor": .int(100)]
            )
        }
        let aliasPayload = VipiCollabReducer.makePayload(
            id: UUID().uuidString.lowercased(),
            kind: .tabSplit,
            op: .create,
            hlc: hlc,
            title: "Bypass",
            fields: [
                "creditor_id": CollabRegister(v: .string(creditorKey), hlc: hlc),
                "currency": CollabRegister(v: .string("USD"), hlc: hlc),
                "total_minor": CollabRegister(v: .int(3300), hlc: hlc)
            ],
            items: aliasItems
        )
        let aliasResult = try env.vault.transaction {
            try VipiCollabStore.applyOutgoingInTransaction(
                env.vault, ref: .group(UUID()), payload: aliasPayload, now: now)
        }
        XCTAssertNil(aliasResult)

        // 33 entries in `fields["shares_minor"]` with no `share:*` items -> rejected!
        var sharesMap: [String: CollabJsonValue] = [:]
        for i in 1...33 {
            sharesMap[String(format: "00000000-0000-4000-8000-%012d", i)] = .int(100)
        }
        let fieldCapPayload = VipiCollabReducer.makePayload(
            id: UUID().uuidString.lowercased(),
            kind: .tabSplit,
            op: .create,
            hlc: hlc,
            title: "FieldCap",
            fields: [
                "creditor_id": CollabRegister(v: .string(creditorKey), hlc: hlc),
                "currency": CollabRegister(v: .string("USD"), hlc: hlc),
                "total_minor": CollabRegister(v: .int(3300), hlc: hlc),
                "shares_minor": CollabRegister(v: .object(sharesMap), hlc: hlc)
            ]
        )
        let fieldResult = try env.vault.transaction {
            try VipiCollabStore.applyOutgoingInTransaction(
                env.vault, ref: .group(UUID()), payload: fieldCapPayload, now: now)
        }
        XCTAssertNil(fieldResult)
    }

    func testPaymentRequestDMCardLiveStatusChecksCreditorCurrencyAndAmount() throws {
        let env = try makeVault()
        defer { cleanup(account: env.account, root: env.root, vault: env.vault) }
        let peer = UUID()
        let splitID = UUID()
        let now: Int64 = 1_765_670_400_000
        try MessageRequests.accept(env.vault, peer: peer)

        let peerKey = peer.uuidString.lowercased()
        let selfKey = env.account.uuidString.lowercased()
        let create = TabSplitCollabCodec.makeCreatePayload(
            splitID: splitID,
            title: "Sushi",
            currency: "USD",
            totalMinor: 10000,
            creditorID: peer,
            mode: .equal,
            sharesMinor: [peerKey: 5000, selfKey: 5000],
            creditorRails: [],
            nowMs: now
        )
        let confirm = TabSplitCollabCodec.makeCreditorConfirmPaidPatch(
            splitID: splitID.uuidString.lowercased(),
            creditorID: peer,
            debtorID: selfKey,
            confirmed: true,
            lastHlc: create.hlc,
            nowMs: now + 1000
        )
        try env.vault.transaction {
            _ = try VipiCollabStore.applyIncomingInTransaction(
                env.vault, ref: .direct(peer), payload: create, sender: peer, now: now)
            _ = try VipiCollabStore.applyIncomingInTransaction(
                env.vault, ref: .direct(peer), payload: confirm, sender: peer, now: now + 1000)
        }

        func req(creditor: UUID, currency: String, amount: Int64) -> PaymentRequestPayload {
            PaymentRequestPayload(
                splitID: splitID.uuidString.lowercased(),
                title: "Sushi",
                amountMinor: amount,
                currency: currency,
                memo: "Sushi",
                creditorID: creditor.uuidString.lowercased(),
                creditorRails: []
            )
        }

        // Exact match (creditor + currency + amount) -> .confirmed.
        XCTAssertEqual(
            PaymentRequestDMCard.resolveLiveStatus(
                request: req(creditor: peer, currency: "USD", amount: 5000),
                outgoing: false, peer: peer, accountID: env.account, vault: env.vault),
            .confirmed
        )
        // Reused splitID with mismatched currency -> .unpaid!
        XCTAssertEqual(
            PaymentRequestDMCard.resolveLiveStatus(
                request: req(creditor: peer, currency: "KWD", amount: 5000),
                outgoing: false, peer: peer, accountID: env.account, vault: env.vault),
            .unpaid
        )
        // Reused splitID with mismatched amount -> .unpaid!
        XCTAssertEqual(
            PaymentRequestDMCard.resolveLiveStatus(
                request: req(creditor: peer, currency: "USD", amount: 4999),
                outgoing: false, peer: peer, accountID: env.account, vault: env.vault),
            .unpaid
        )
        // Mismatched creditor -> .unpaid!
        XCTAssertEqual(
            PaymentRequestDMCard.resolveLiveStatus(
                request: req(creditor: UUID(), currency: "USD", amount: 5000),
                outgoing: false, peer: peer, accountID: env.account, vault: env.vault),
            .unpaid
        )
    }
}
