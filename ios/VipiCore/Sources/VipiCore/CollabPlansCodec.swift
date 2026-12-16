import Foundation

// MARK: - Shared Sanitization Helpers

enum CollabTextSanitizer {
    static func clean(_ raw: String?, maxLength: Int) -> String {
        guard let raw else { return "" }
        let stripped = String(raw.unicodeScalars.filter { !CharacterSet.controlCharacters.contains($0) })
            .trimmingCharacters(in: .whitespacesAndNewlines)
        guard !stripped.isEmpty else { return "" }
        if stripped.count <= maxLength { return stripped }
        return String(stripped.prefix(maxLength))
    }

    static func cleanOptional(_ raw: String?, maxLength: Int) -> String? {
        let value = clean(raw, maxLength: maxLength)
        return value.isEmpty ? nil : value
    }

    static func nextRank(in items: [String: CollabItem]) -> String {
        let maxRank = items.values.filter { !$0.deleted }.map(\.rank).max()
        return FractionalIndex.between(maxRank, nil)
    }
}

// MARK: - 5. Unified `"Plans"` Drawer Projection

public struct CollabPlanDrawerItem: Identifiable, Equatable, Hashable, Sendable {
    public let id: String
    public let kind: VipiCollabKind
    public let title: String
    public let subtitle: String
    public let badge: String
    public let updatedAtMs: Int64
    public let searchableText: String

    public var kindLabel: String {
        switch kind {
        case .trip: return "Trip"
        case .checklist: return "List"
        case .availability: return "Find a time"
        case .decision: return "Decision"
        case .tabSplit: return "Tab split"
        }
    }

    public var symbolName: String {
        switch kind {
        case .trip: return "map.fill"
        case .checklist: return "checklist"
        case .availability: return "calendar.badge.clock"
        case .decision: return "checkmark.seal.fill"
        case .tabSplit: return "divide.circle.fill"
        }
    }
}

public enum CollabPlansDrawerProjector: Sendable {
    public static func project(
        objects: [VipiCollabObject],
        nowMs: Int64,
        timeZone: TimeZone = .current,
        locale: Locale = .current
    ) -> [CollabPlanDrawerItem] {
        var items: [CollabPlanDrawerItem] = []
        for object in objects {
            switch object.kind {
            case .decision:
                guard let vm = DecisionCollabCodec.parseState(from: object), vm.isActive(nowMs: nowMs) else {
                    continue
                }
                let subtitle: String
                if let dateMs = vm.eventDateMs {
                    subtitle = AvailabilityTimeFormatter.projectedSlotText(
                        startMs: dateMs, timeZone: timeZone, locale: locale)
                } else {
                    subtitle = "Pinned decision"
                }
                items.append(
                    CollabPlanDrawerItem(
                        id: vm.decisionID,
                        kind: .decision,
                        title: vm.summary,
                        subtitle: subtitle,
                        badge: "Pinned",
                        updatedAtMs: vm.updatedAtMs,
                        searchableText: "\(vm.title) \(vm.summary) \(subtitle)"
                    )
                )

            case .trip:
                guard let vm = TripCollabCodec.parseState(from: object) else { continue }
                if object.fields["archived"]?.v.boolValue == true { continue }
                let stopTitles = vm.stops.map(\.title).joined(separator: " ")
                items.append(
                    CollabPlanDrawerItem(
                        id: vm.tripID,
                        kind: .trip,
                        title: vm.title,
                        subtitle: vm.summaryLine,
                        badge: vm.dateRangeText.isEmpty ? "\(vm.dayCount)d" : vm.dateRangeText,
                        updatedAtMs: vm.updatedAtMs,
                        searchableText: "\(vm.title) \(vm.destination) \(stopTitles)"
                    )
                )

            case .checklist:
                guard let vm = ChecklistCollabCodec.parseState(from: object) else { continue }
                let itemTexts = vm.items.map(\.text).joined(separator: " ")
                items.append(
                    CollabPlanDrawerItem(
                        id: vm.checklistID,
                        kind: .checklist,
                        title: vm.title,
                        subtitle: vm.progressSummary,
                        badge: vm.claimable ? "Claims" : "Checklist",
                        updatedAtMs: vm.updatedAtMs,
                        searchableText: "\(vm.title) \(itemTexts)"
                    )
                )

            case .availability:
                guard let vm = AvailabilityCollabCodec.parseState(from: object) else { continue }
                let labels = vm.slots.map(\.label).joined(separator: " ")
                items.append(
                    CollabPlanDrawerItem(
                        id: vm.availabilityID,
                        kind: .availability,
                        title: vm.title,
                        subtitle: vm.summaryLine(timeZone: timeZone, locale: locale),
                        badge: vm.lockedSlotID != nil ? "Locked" : "Open",
                        updatedAtMs: vm.updatedAtMs,
                        searchableText: "\(vm.title) \(vm.note ?? "") \(labels)"
                    )
                )

            case .tabSplit:
                guard let vm = TabSplitCollabCodec.parseState(from: object) else { continue }
                let amount = TabSplitCurrency.format(minor: vm.totalMinor, currency: vm.currency)
                items.append(
                    CollabPlanDrawerItem(
                        id: vm.splitID,
                        kind: .tabSplit,
                        title: vm.title,
                        subtitle: "\(amount) · \(vm.progressSummary)",
                        badge: vm.settledDebtorCount == vm.totalDebtorCount && vm.totalDebtorCount > 0
                            ? "Settled" : "Split",
                        updatedAtMs: object.updatedAtMs,
                        searchableText: "\(vm.title) \(vm.currency) \(amount)"
                    )
                )
            }
        }
        return items.sorted { ($0.updatedAtMs, $0.id) > ($1.updatedAtMs, $1.id) }
    }

    public static func filter(_ items: [CollabPlanDrawerItem], query: String) -> [CollabPlanDrawerItem] {
        let trimmed = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return items }
        return items.filter { item in
            BilingualSearchMatcher.matches(
                query: trimmed,
                original: "\(item.title) \(item.subtitle) \(item.kindLabel) \(item.searchableText)",
                translated: nil
            )
        }
    }
}
