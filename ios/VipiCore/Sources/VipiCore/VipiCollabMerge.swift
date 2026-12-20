import Foundation

#if canImport(CryptoKit)
import CryptoKit
#endif

/// Deterministic, commutative, associative, and idempotent CRDT reducer for `VipiCollab`.
public enum VipiCollabReducer: Sendable {
    private static let immutableTabSplitFields: Set<String> = [
        "creditor_id", "currency", "total_minor", "shares_minor"
    ]

    static func scalarSort(_ lhs: String, _ rhs: String) -> Bool {
        lhs.unicodeScalars.lexicographicallyPrecedes(rhs.unicodeScalars)
    }

    private static func clampPayloadHLC(_ payload: VipiCollabPayload, nowMs: Int64) -> VipiCollabPayload {
        guard nowMs > 0 else { return payload }
        let (sum, overflow) = nowMs.addingReportingOverflow(VipiCollabHLC.maxFutureSkewMs)
        let maxEpochMs = overflow ? Int64.max : sum
        let clampedHlc = VipiCollabHLC.clampEpoch(payload.hlc, maxEpochMs: maxEpochMs)
        let clampedFields = payload.fields.mapValues { reg in
            CollabRegister(v: reg.v, hlc: VipiCollabHLC.clampEpoch(reg.hlc, maxEpochMs: maxEpochMs))
        }
        let clampedItems = payload.items.mapValues { item in
            CollabItem(
                rank: item.rank,
                deleted: item.deleted,
                hlc: VipiCollabHLC.clampEpoch(item.hlc, maxEpochMs: maxEpochMs),
                data: item.data
            )
        }
        let clampedActors = payload.actorState.mapValues { entries in
            entries.mapValues { reg in
                CollabRegister(v: reg.v, hlc: VipiCollabHLC.clampEpoch(reg.hlc, maxEpochMs: maxEpochMs))
            }
        }
        return VipiCollabPayload(
            version: payload.version,
            id: payload.id,
            kind: payload.kind,
            op: payload.op,
            hlc: clampedHlc,
            title: payload.title,
            fields: clampedFields,
            items: clampedItems,
            actorState: clampedActors,
            digest: payload.digest
        )
    }

    /// Merges an incoming `VipiCollabPayload` into an optional local `VipiCollabObject`.
    /// When `authenticatedSenderID` is provided, `actor_state` ownership is strictly enforced across
    /// ALL ops (`.create`, `.patch`, and `.snapshot`), and `tab_split` creator/creditor field
    /// authority prevents non-creditors from altering totals, shares, currency, or creditor identity.
    /// Once a `tab_split` exists locally (`local != nil`), core financial terms (`creditor_id`,
    /// `currency`, `total_minor`, `shares_minor`, `share:*` items) and non-empty `title` are frozen
    /// even on creditor-authored `.patch` and `.snapshot` messages.
    public static func merge(
        local: VipiCollabObject?,
        incoming rawIncoming: VipiCollabPayload,
        authenticatedSenderID: String? = nil,
        nowMs: Int64 = 0
    ) -> VipiCollabObject? {
        guard let validated = rawIncoming.validated() else { return local }
        let incoming = clampPayloadHLC(validated, nowMs: nowMs)
        if let local, (local.id != incoming.id || local.kind != incoming.kind) {
            return local
        }

        let normalizedAuthSender = authenticatedSenderID?.lowercased()
        let existingCreditor = local?.fields["creditor_id"]?.v.stringValue?.lowercased()
        if incoming.kind == .tabSplit {
            // Reject PATCH-before-CREATE for tab_split so attackers cannot seed a creditor-less stub.
            if local == nil, incoming.op == .patch {
                return nil
            }
            if local == nil {
                guard let claimedCreditor = incoming.fields["creditor_id"]?.v.stringValue?.lowercased(),
                    UUID(uuidString: claimedCreditor) != nil
                else { return nil }
                if let normalizedAuthSender, claimedCreditor != normalizedAuthSender {
                    return nil
                }
            }
        }
        let nonCreditorTabSplitMutation: Bool = {
            guard incoming.kind == .tabSplit, let normalizedAuthSender else { return false }
            if let existingCreditor {
                return normalizedAuthSender != existingCreditor
            }
            // Initial `.create`/`.snapshot` already verified `claimedCreditor == normalizedAuthSender` above.
            return local != nil
        }()
        let freezeTabSplitTerms = incoming.kind == .tabSplit && local != nil

        let previousHlc = local?.hlc
        var merged =
            local
            ?? VipiCollabObject(
                version: incoming.version,
                id: incoming.id,
                kind: incoming.kind,
                hlc: incoming.hlc,
                title: nil,
                fields: [:],
                items: [:],
                actorState: [:],
                digest: "00000000",
                updatedAtMs: nowMs
            )

        // Advance object-level max HLC.
        if VipiCollabHLC.compare(incoming.hlc, merged.hlc) == .orderedDescending {
            merged.hlc = incoming.hlc
        }

        // LWW title merge unified strictly on `obj.hlc` with Unicode scalar tie-breaking.
        // Freeze non-empty tab_split title after CREATE on both PATCH and SNAPSHOT.
        mergeTitle(
            incoming: incoming,
            previousHlc: previousHlc,
            nonCreditorTabSplitMutation: nonCreditorTabSplitMutation,
            freezeTabSplitTerms: freezeTabSplitTerms,
            into: &merged
        )

        // 1. LWW scalar registers (`fields`) & 2. Fractional-indexed tombstone items (`items`).
        if !nonCreditorTabSplitMutation {
            mergeFieldsAndItems(
                from: incoming,
                into: &merged,
                freezeTabSplitTerms: freezeTabSplitTerms
            )
        }

        // 3. Conflict-free per-actor registers (`actor_state`) with strict ownership & canonical eviction.
        mergeActorStates(from: incoming, into: &merged, normalizedAuthSender: normalizedAuthSender)

        merged.updatedAtMs = max(merged.updatedAtMs, nowMs)
        merged.digest = computeDigest(for: merged)
        guard let encoded = try? JSONEncoder().encode(merged),
            encoded.count <= VipiCollabPayload.maxSerializedBytes
        else {
            return local
        }
        return merged
    }

    private static func mergeTitle(
        incoming: VipiCollabPayload,
        previousHlc: String?,
        nonCreditorTabSplitMutation: Bool,
        freezeTabSplitTerms: Bool,
        into merged: inout VipiCollabObject
    ) {
        let currentTitle = merged.title ?? ""
        let canUpdateTitle = !nonCreditorTabSplitMutation && (!freezeTabSplitTerms || currentTitle.isEmpty)
        guard canUpdateTitle, let incomingTitle = incoming.title, !incomingTitle.isEmpty else { return }
        if currentTitle.isEmpty {
            merged.title = incomingTitle
            return
        }
        guard let previousHlc else {
            merged.title = incomingTitle
            return
        }
        let cmp = VipiCollabHLC.compare(incoming.hlc, previousHlc)
        if cmp == .orderedDescending || (cmp == .orderedSame && !scalarSort(incomingTitle, currentTitle)) {
            merged.title = incomingTitle
        }
    }

    private static func mergeFieldsAndItems(
        from incoming: VipiCollabPayload,
        into merged: inout VipiCollabObject,
        freezeTabSplitTerms: Bool
    ) {
        for key in incoming.fields.keys.sorted(by: scalarSort) {
            if freezeTabSplitTerms && immutableTabSplitFields.contains(key) {
                continue
            }
            guard let candidate = incoming.fields[key] else { continue }
            if let existing = merged.fields[key] {
                merged.fields[key] = mergeRegister(existing, candidate)
            } else if merged.fields.count < VipiCollabPayload.maxFieldsCount {
                merged.fields[key] = candidate
            }
        }
        for itemID in incoming.items.keys.sorted(by: scalarSort) {
            guard let candidate = incoming.items[itemID] else { continue }
            if freezeTabSplitTerms
                && (itemID.hasPrefix("share:")
                    || candidate.data["participant_id"] != nil
                    || merged.items[itemID]?.data["participant_id"] != nil)
            {
                continue
            }
            if let existing = merged.items[itemID] {
                merged.items[itemID] = mergeItem(existing, candidate)
            } else if merged.items.count < VipiCollabPayload.maxItemsCount {
                merged.items[itemID] = candidate
            }
        }
    }

    private static func actorMaxHlc(_ entries: [String: CollabRegister]) -> String {
        entries.values.reduce("") { currentMax, reg in
            if currentMax.isEmpty { return reg.hlc }
            return VipiCollabHLC.compare(reg.hlc, currentMax) == .orderedDescending ? reg.hlc : currentMax
        }
    }

    private static func mergeActorStates(
        from incoming: VipiCollabPayload,
        into merged: inout VipiCollabObject,
        normalizedAuthSender: String?
    ) {
        let maxActors = VipiCollabPayload.maxActorsCount(for: incoming.kind)
        for actorID in incoming.actorState.keys.sorted(by: scalarSort) {
            guard let incomingEntries = incoming.actorState[actorID] else { continue }
            let normalizedActor = actorID.lowercased()
            if let normalizedAuthSender, normalizedActor != normalizedAuthSender {
                continue
            }
            var actorMap = merged.actorState[normalizedActor] ?? [:]
            for key in incomingEntries.keys.sorted(by: scalarSort) {
                guard let candidate = incomingEntries[key] else { continue }
                if let existing = actorMap[key] {
                    actorMap[key] = mergeRegister(existing, candidate)
                } else if actorMap.count < 64 {
                    actorMap[key] = candidate
                }
            }
            merged.actorState[normalizedActor] = actorMap
        }
        // Canonical eviction when actor count exceeds per-kind cap: keep top `maxActors`
        // sorted by (maxHlc desc, actorId asc by Unicode scalar order).
        if merged.actorState.count > maxActors {
            let ranked = merged.actorState.map { (id: $0.key, maxHlc: actorMaxHlc($0.value)) }
                .sorted { lhs, rhs in
                    let cmp = VipiCollabHLC.compare(lhs.maxHlc, rhs.maxHlc)
                    if cmp != .orderedSame {
                        return cmp == .orderedDescending
                    }
                    return scalarSort(lhs.id, rhs.id)
                }
            let keep = Set(ranked.prefix(maxActors).map(\.id))
            merged.actorState = merged.actorState.filter { keep.contains($0.key) }
        }
    }

    public static func mergeRegister(_ lhs: CollabRegister, _ rhs: CollabRegister) -> CollabRegister {
        let cmp = VipiCollabHLC.compare(rhs.hlc, lhs.hlc)
        if cmp == .orderedDescending { return rhs }
        if cmp == .orderedAscending { return lhs }
        return !scalarSort(rhs.v.canonicalJSONString, lhs.v.canonicalJSONString) ? rhs : lhs
    }

    public static func mergeItem(_ lhs: CollabItem, _ rhs: CollabItem) -> CollabItem {
        let cmp = VipiCollabHLC.compare(rhs.hlc, lhs.hlc)
        if cmp == .orderedDescending { return rhs }
        if cmp == .orderedAscending { return lhs }
        if rhs.deleted != lhs.deleted {
            return rhs.deleted ? rhs : lhs
        }
        if rhs.rank != lhs.rank {
            return scalarSort(lhs.rank, rhs.rank) ? rhs : lhs
        }
        let lhsCanon = CollabJsonValue.object(lhs.data).canonicalJSONString
        let rhsCanon = CollabJsonValue.object(rhs.data).canonicalJSONString
        return !scalarSort(rhsCanon, lhsCanon) ? rhs : lhs
    }

    /// Computes a deterministic 8-hex-character SHA-256 state digest matching Android `VipiCollabCore.computeDigest`
    /// byte-for-byte over canonical sorted CRDT state.
    public static func computeDigest(for object: VipiCollabObject) -> String {
        var canonical = ""
        canonical.reserveCapacity(256)
        canonical += "v\(object.version)\n"
        canonical += "\(object.id)\n"
        canonical += "\(object.kind.rawValue)\n"
        canonical += "\(object.title ?? "")\n"
        for key in object.fields.keys.sorted(by: scalarSort) {
            if let reg = object.fields[key] {
                let normHlc = VipiCollabHLC.canonicalize(reg.hlc)
                canonical += "F:\(key)=\(normHlc):\(reg.v.canonicalJSONString)\n"
            }
        }
        for itemID in object.items.keys.sorted(by: scalarSort) {
            if let item = object.items[itemID] {
                let dataCanon = CollabJsonValue.object(item.data).canonicalJSONString
                let deletedStr = item.deleted ? "true" : "false"
                let normHlc = VipiCollabHLC.canonicalize(item.hlc)
                canonical += "I:\(itemID)=\(normHlc):\(item.rank):\(deletedStr):\(dataCanon)\n"
            }
        }
        for actorID in object.actorState.keys.sorted(by: scalarSort) {
            if let entries = object.actorState[actorID] {
                for key in entries.keys.sorted(by: scalarSort) {
                    if let reg = entries[key] {
                        let normHlc = VipiCollabHLC.canonicalize(reg.hlc)
                        canonical += "A:\(actorID):\(key)=\(normHlc):\(reg.v.canonicalJSONString)\n"
                    }
                }
            }
        }
        return sha256Prefix8Hex(Data(canonical.utf8))
    }

    /// Builds a validated `VipiCollabPayload` with its computed 8-hex digest.
    public static func makePayload(
        id: String,
        kind: VipiCollabKind,
        op: VipiCollabOp,
        hlc: String,
        title: String? = nil,
        fields: [String: CollabRegister] = [:],
        items: [String: CollabItem] = [:],
        actorState: [String: [String: CollabRegister]] = [:]
    ) -> VipiCollabPayload {
        let tempObject = VipiCollabObject(
            id: id,
            kind: kind,
            hlc: hlc,
            title: title,
            fields: fields,
            items: items,
            actorState: actorState
        )
        return VipiCollabPayload(
            version: VipiCollabPayload.currentVersion,
            id: id,
            kind: kind,
            op: op,
            hlc: hlc,
            title: title,
            fields: fields,
            items: items,
            actorState: actorState,
            digest: computeDigest(for: tempObject)
        )
    }

    private static func sha256Prefix8Hex(_ data: Data) -> String {
        #if canImport(CryptoKit)
        let digest = SHA256.hash(data: data)
        return digest.prefix(4).map { String(format: "%02x", $0) }.joined()
        #else
        return pureSHA256Prefix8Hex(data)
        #endif
    }

    #if !canImport(CryptoKit)
    private static func pureSHA256Prefix8Hex(_ data: Data) -> String {
        let k: [UInt32] = [
            0x428a_2f98, 0x7137_4491, 0xb5c0_fbcf, 0xe9b5_dba5, 0x3956_c25b, 0x59f1_11f1, 0x923f_82a4, 0xab1c_5ed5,
            0xd807_aa98, 0x1283_5b01, 0x2431_85be, 0x550c_7dc3, 0x72be_5d74, 0x80de_b1fe, 0x9bdc_06a7, 0xc19b_f174,
            0xe49b_69c1, 0xefbe_4786, 0x0fc1_9dc6, 0x240c_a1cc, 0x2de9_2c6f, 0x4a74_84aa, 0x5cb0_a9dc, 0x76f9_88da,
            0x983e_5152, 0xa831_c66d, 0xb003_27c8, 0xbf59_7fc7, 0xc6e0_0bf3, 0xd5a7_9147, 0x06ca_6351, 0x1429_2967,
            0x27b7_0a85, 0x2e1b_2138, 0x4d2c_6dfc, 0x5338_0d13, 0x650a_7354, 0x766a_0abb, 0x81c2_c92e, 0x9272_2c85,
            0xa2bf_e8a1, 0xa81a_664b, 0xc24b_8b70, 0xc76c_51a3, 0xd192_e819, 0xd699_0624, 0xf40e_3585, 0x106a_a070,
            0x19a4_c116, 0x1e37_6c08, 0x2748_774c, 0x34b0_bcb5, 0x391c_0cb3, 0x4ed8_aa4a, 0x5b9c_ca4f, 0x682e_6ff3,
            0x748f_82ee, 0x78a5_636f, 0x84c8_7814, 0x8cc7_0208, 0x90be_fffa, 0xa450_6ceb, 0xbef9_a3f7, 0xc671_78f2
        ]
        var bytes = [UInt8](data)
        let bitLen = UInt64(bytes.count) * 8
        bytes.append(0x80)
        while bytes.count % 64 != 56 { bytes.append(0) }
        for shift in stride(from: 56, through: 0, by: -8) {
            bytes.append(UInt8((bitLen >> UInt64(shift)) & 0xFF))
        }
        var h0: UInt32 = 0x6a09_e667
        var h1: UInt32 = 0xbb67_ae85
        var h2: UInt32 = 0x3c6e_f372
        var h3: UInt32 = 0xa54f_f53a
        var h4: UInt32 = 0x510e_527f
        var h5: UInt32 = 0x9b05_688c
        var h6: UInt32 = 0x1f83_d9ab
        var h7: UInt32 = 0x5be0_cd19
        func rotr(_ x: UInt32, _ n: UInt32) -> UInt32 { (x >> n) | (x << (32 - n)) }
        for chunkStart in stride(from: 0, to: bytes.count, by: 64) {
            var w = [UInt32](repeating: 0, count: 64)
            for i in 0..<16 {
                let base = chunkStart + i * 4
                w[i] =
                    (UInt32(bytes[base]) << 24) | (UInt32(bytes[base + 1]) << 16)
                    | (UInt32(bytes[base + 2]) << 8) | UInt32(bytes[base + 3])
            }
            for i in 16..<64 {
                let s0 = rotr(w[i - 15], 7) ^ rotr(w[i - 15], 18) ^ (w[i - 15] >> 3)
                let s1 = rotr(w[i - 2], 17) ^ rotr(w[i - 2], 19) ^ (w[i - 2] >> 10)
                w[i] = w[i - 16] &+ s0 &+ w[i - 7] &+ s1
            }
            var a = h0
            var b = h1
            var c = h2
            var d = h3
            var e = h4
            var f = h5
            var g = h6
            var h = h7
            for i in 0..<64 {
                let s1 = rotr(e, 6) ^ rotr(e, 11) ^ rotr(e, 25)
                let ch = (e & f) ^ ((~e) & g)
                let temp1 = h &+ s1 &+ ch &+ k[i] &+ w[i]
                let s0 = rotr(a, 2) ^ rotr(a, 13) ^ rotr(a, 22)
                let maj = (a & b) ^ (a & c) ^ (b & c)
                let temp2 = s0 &+ maj
                h = g
                g = f
                f = e
                e = d &+ temp1
                d = c
                c = b
                b = a
                a = temp1 &+ temp2
            }
            h0 = h0 &+ a
            h1 = h1 &+ b
            h2 = h2 &+ c
            h3 = h3 &+ d
            h4 = h4 &+ e
            h5 = h5 &+ f
            h6 = h6 &+ g
            h7 = h7 &+ h
        }
        return String(format: "%08x", h0)
    }
    #endif
}
