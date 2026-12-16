import Foundation

// MARK: - 2. Shared Checklists & Claim Lists (`kind = "checklist"`)

public struct ChecklistItem: Identifiable, Equatable, Hashable, Sendable {
    public let id: String
    public let rank: String
    public let text: String
    public let done: Bool
    public let claimedBy: [String]

    public var isClaimed: Bool { !claimedBy.isEmpty }

    public func isClaimed(by actorID: String) -> Bool {
        claimedBy.contains(actorID.lowercased())
    }
}

public struct ChecklistViewModel: Identifiable, Equatable, Hashable, Sendable {
    public var id: String { checklistID }
    public let checklistID: String
    public let title: String
    public let claimable: Bool
    public let items: [ChecklistItem]
    public let updatedAtMs: Int64

    public var totalCount: Int { items.count }
    public var doneCount: Int { items.filter(\.done).count }
    public var claimedCount: Int { items.filter(\.isClaimed).count }

    public var progressFraction: Double {
        guard totalCount > 0 else { return 0 }
        return Double(claimable ? claimedCount : doneCount) / Double(totalCount)
    }

    public var progressSummary: String {
        if claimable {
            return "\(claimedCount) of \(totalCount) claimed"
        }
        return "\(doneCount) of \(totalCount) done"
    }
}

public enum ChecklistCollabCodec: Sendable {
    public static let maxTitleLength = 140
    public static let maxItemTextLength = 200

    public static func makeCreatePayload(
        checklistID: UUID = UUID(),
        title: String,
        claimable: Bool,
        items rawItems: [String],
        actorID: UUID,
        nowMs: Int64
    ) -> VipiCollabPayload {
        let actorKey = actorID.uuidString.lowercased()
        let hlc = VipiCollabHLC.next(nowMs: nowMs, last: nil, actorID: actorKey).rawValue
        let cleanTitle = CollabTextSanitizer.clean(title, maxLength: maxTitleLength)
        let finalTitle = cleanTitle.isEmpty ? (claimable ? "Who’s bringing what?" : "Shared list") : cleanTitle

        let fields: [String: CollabRegister] = [
            "claimable": CollabRegister(v: .bool(claimable), hlc: hlc)
        ]

        var items: [String: CollabItem] = [:]
        var prevRank: String?
        for rawText in rawItems {
            let text = CollabTextSanitizer.clean(rawText, maxLength: maxItemTextLength)
            guard !text.isEmpty else { continue }
            let rank = FractionalIndex.between(prevRank, nil)
            prevRank = rank
            let itemID = UUID().uuidString.lowercased()
            items[itemID] = CollabItem(
                rank: rank,
                deleted: false,
                hlc: hlc,
                data: [
                    "text": .string(text),
                    "done": .bool(false)
                ]
            )
        }

        return VipiCollabReducer.makePayload(
            id: checklistID.uuidString.lowercased(),
            kind: .checklist,
            op: .create,
            hlc: hlc,
            title: finalTitle,
            fields: fields,
            items: items,
            actorState: [:]
        )
    }

    public static func makeAddItemPatch(
        checklistID: String,
        itemID: String = UUID().uuidString.lowercased(),
        text rawText: String,
        existingItems: [String: CollabItem],
        actorID: UUID,
        lastHlc: String?,
        nowMs: Int64
    ) -> VipiCollabPayload {
        let actorKey = actorID.uuidString.lowercased()
        let hlc = VipiCollabHLC.next(
            nowMs: nowMs,
            last: lastHlc.flatMap(VipiCollabHLC.parse),
            actorID: actorKey
        ).rawValue
        let cleanText = CollabTextSanitizer.clean(rawText, maxLength: maxItemTextLength)
        let finalText = cleanText.isEmpty ? "Item" : cleanText
        let rank = CollabTextSanitizer.nextRank(in: existingItems)
        let item = CollabItem(
            rank: rank,
            deleted: false,
            hlc: hlc,
            data: [
                "text": .string(finalText),
                "done": .bool(false)
            ]
        )
        return VipiCollabReducer.makePayload(
            id: checklistID.lowercased(),
            kind: .checklist,
            op: .patch,
            hlc: hlc,
            title: nil,
            fields: [:],
            items: [itemID.lowercased(): item],
            actorState: [:]
        )
    }

    public static func makeToggleDonePatch(
        checklistID: String,
        itemID: String,
        existingItem: CollabItem,
        done: Bool,
        actorID: UUID,
        lastHlc: String?,
        nowMs: Int64
    ) -> VipiCollabPayload {
        let actorKey = actorID.uuidString.lowercased()
        let hlc = VipiCollabHLC.next(
            nowMs: nowMs,
            last: lastHlc.flatMap(VipiCollabHLC.parse),
            actorID: actorKey
        ).rawValue
        var updatedData = existingItem.data
        updatedData["done"] = .bool(done)
        let updatedItem = CollabItem(
            rank: existingItem.rank,
            deleted: false,
            hlc: hlc,
            data: updatedData
        )
        return VipiCollabReducer.makePayload(
            id: checklistID.lowercased(),
            kind: .checklist,
            op: .patch,
            hlc: hlc,
            title: nil,
            fields: [:],
            items: [itemID: updatedItem],
            actorState: [:]
        )
    }

    public static func makeDeleteItemPatch(
        checklistID: String,
        itemID: String,
        existingItem: CollabItem,
        actorID: UUID,
        lastHlc: String?,
        nowMs: Int64
    ) -> VipiCollabPayload {
        let actorKey = actorID.uuidString.lowercased()
        let hlc = VipiCollabHLC.next(
            nowMs: nowMs,
            last: lastHlc.flatMap(VipiCollabHLC.parse),
            actorID: actorKey
        ).rawValue
        let tombstoned = CollabItem(
            rank: existingItem.rank,
            deleted: true,
            hlc: hlc,
            data: existingItem.data
        )
        return VipiCollabReducer.makePayload(
            id: checklistID.lowercased(),
            kind: .checklist,
            op: .patch,
            hlc: hlc,
            title: nil,
            fields: [:],
            items: [itemID: tombstoned],
            actorState: [:]
        )
    }

    public static func makeToggleClaimPatch(
        checklistID: String,
        itemID: String,
        claimed: Bool,
        actorID: UUID,
        lastHlc: String?,
        nowMs: Int64
    ) -> VipiCollabPayload {
        let actorKey = actorID.uuidString.lowercased()
        let hlc = VipiCollabHLC.next(
            nowMs: nowMs,
            last: lastHlc.flatMap(VipiCollabHLC.parse),
            actorID: actorKey
        ).rawValue
        let claimKey = "claim:\(itemID)"
        return VipiCollabReducer.makePayload(
            id: checklistID.lowercased(),
            kind: .checklist,
            op: .patch,
            hlc: hlc,
            title: nil,
            fields: [:],
            items: [:],
            actorState: [actorKey: [claimKey: CollabRegister(v: .bool(claimed), hlc: hlc)]]
        )
    }

    public static func parseState(from object: VipiCollabObject) -> ChecklistViewModel? {
        guard object.kind == .checklist else { return nil }
        let claimable = object.fields["claimable"]?.v.boolValue ?? false
        let cleanTitle = CollabTextSanitizer.clean(object.title, maxLength: maxTitleLength)
        let title = cleanTitle.isEmpty ? (claimable ? "Who’s bringing what?" : "Shared list") : cleanTitle

        var parsedItems: [ChecklistItem] = []
        for (itemID, item) in object.orderedActiveItems() {
            let text = CollabTextSanitizer.clean(item.data["text"]?.stringValue, maxLength: maxItemTextLength)
            guard !text.isEmpty else { continue }
            let done = item.data["done"]?.boolValue ?? false
            let claimKey = "claim:\(itemID)"
            var claimers: [String] = []
            for (actorID, entries) in object.actorState {
                if entries[claimKey]?.v.boolValue == true {
                    claimers.append(actorID.lowercased())
                }
            }
            claimers.sort()
            parsedItems.append(
                ChecklistItem(
                    id: itemID,
                    rank: item.rank,
                    text: text,
                    done: done,
                    claimedBy: claimers
                )
            )
        }

        return ChecklistViewModel(
            checklistID: object.id,
            title: title,
            claimable: claimable,
            items: parsedItems,
            updatedAtMs: object.updatedAtMs
        )
    }

    public static func fallbackCreateText(title: String, claimable: Bool, itemCount: Int) -> String {
        let cleanTitle = CollabTextSanitizer.clean(title, maxLength: maxTitleLength)
        let label = cleanTitle.isEmpty ? (claimable ? "Who’s bringing what?" : "Shared list") : cleanTitle
        let progress = claimable ? "0 of \(itemCount) claimed" : "0 of \(itemCount) done"
        return "\(claimable ? "Claim list" : "Checklist"): \(label) · \(progress)"
    }
}
