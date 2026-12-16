import SwiftUI
import VipiCore

/// Unified inline timeline card dispatcher for Wave 6B-2 `VipiCollab` kinds
/// (`trip`, `checklist`, `availability`, `decision`), backed by live `VipiCollabStore` CRDT state.
struct CollabPlanTimelineCard: View {
    let vault: MessageVault?
    let ref: ConversationRef
    let initialPayload: VipiCollabPayload
    let accountID: UUID
    let revision: Int
    let nowMs: Int64
    let onOpenTrip: (String) -> Void
    let onOpenChecklist: (String) -> Void
    let onOpenAvailability: (String) -> Void
    let onOpenDecision: (String) -> Void

    private var liveObject: VipiCollabObject? {
        _ = revision
        guard let vault else { return nil }
        guard VipiCollabStore.canReadScope(vault, ref: ref) else { return nil }
        return VipiCollabStore.load(vault, ref: ref, objectID: initialPayload.id)
    }

    var body: some View {
        if let object = liveObject {
            switch object.kind {
            case .trip:
                if let vm = TripCollabCodec.parseState(from: object) {
                    TripSummaryCard(vm: vm) { onOpenTrip(vm.tripID) }
                }
            case .checklist:
                if let vm = ChecklistCollabCodec.parseState(from: object) {
                    ChecklistSummaryCard(vm: vm, selfKey: accountID.uuidString.lowercased()) {
                        onOpenChecklist(vm.checklistID)
                    }
                }
            case .availability:
                if let vm = AvailabilityCollabCodec.parseState(from: object) {
                    AvailabilitySummaryCard(vm: vm) { onOpenAvailability(vm.availabilityID) }
                }
            case .decision:
                if let vm = DecisionCollabCodec.parseState(from: object) {
                    DecisionSummaryCard(vm: vm) { onOpenDecision(vm.decisionID) }
                }
            case .tabSplit:
                EmptyView()
            }
        }
    }
}

enum TripDateRangeFormatter {
    static func format(startISO: String, endISO: String, locale: Locale = .current) -> String {
        let start = startISO.trimmingCharacters(in: .whitespacesAndNewlines)
        let end = endISO.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let startDate = parseISO(start) else {
            if !start.isEmpty && !end.isEmpty { return start == end ? start : "\(start) – \(end)" }
            return !start.isEmpty ? start : end
        }
        guard let endDate = parseISO(end), !end.isEmpty else {
            return formatSingle(startDate, includeYear: false, locale: locale)
        }
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(secondsFromGMT: 0)!
        if cal.isDate(startDate, inSameDayAs: endDate) {
            return formatSingle(startDate, includeYear: false, locale: locale)
        }
        let crossYear = cal.component(.year, from: startDate) != cal.component(.year, from: endDate)
        let left = formatSingle(startDate, includeYear: crossYear, locale: locale)
        let right = formatSingle(endDate, includeYear: crossYear, locale: locale)
        return "\(left) – \(right)"
    }

    static func formatDateRangeString(_ raw: String, locale: Locale = .current) -> String {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return "" }
        let separators = [" – ", " - ", "–", " to "]
        for sep in separators {
            let parts = trimmed.components(separatedBy: sep)
            if parts.count == 2, parseISO(parts[0].trimmingCharacters(in: .whitespaces)) != nil {
                return format(startISO: parts[0], endISO: parts[1], locale: locale)
            }
        }
        if parseISO(trimmed) != nil {
            return format(startISO: trimmed, endISO: "", locale: locale)
        }
        return trimmed
    }

    private static func parseISO(_ value: String) -> Date? {
        let parts = value.split(separator: "-")
        guard parts.count == 3,
            let year = Int(parts[0]), parts[0].count == 4,
            let month = Int(parts[1]), (1...12).contains(month),
            let day = Int(parts[2]), (1...31).contains(day)
        else { return nil }
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(secondsFromGMT: 0)!
        return cal.date(from: DateComponents(year: year, month: month, day: day, hour: 12))
    }

    private static func formatSingle(_ date: Date, includeYear: Bool, locale: Locale) -> String {
        let formatter = DateFormatter()
        formatter.calendar = Calendar(identifier: .gregorian)
        formatter.timeZone = TimeZone(secondsFromGMT: 0)
        formatter.locale = locale
        formatter.setLocalizedDateFormatFromTemplate(includeYear ? "yMMMd" : "MMMd")
        return formatter.string(from: date)
    }
}

/// Compact inline timeline card for a live Trip / Itinerary (`kind = "trip"`).
struct TripSummaryCard: View {
    let vm: TripViewModel
    let onOpen: () -> Void

    var body: some View {
        let readableDates = TripDateRangeFormatter.format(startISO: vm.startDate, endISO: vm.endDate)
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .top, spacing: 8) {
                Image(systemName: "map.fill")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VipiDesign.highlight)
                    .accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 2) {
                    Text(vm.title)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(VipiDesign.ink)
                        .lineLimit(2)
                    Text(vm.summaryLine)
                        .font(.caption)
                        .foregroundStyle(VipiDesign.secondary)
                        .lineLimit(1)
                }
                Spacer(minLength: 4)
            }

            if !readableDates.isEmpty {
                Label(readableDates, systemImage: "calendar")
                    .font(.caption2.weight(.medium))
                    .foregroundStyle(VipiDesign.secondary)
                    .lineLimit(1)
            }

            if !vm.stops.isEmpty {
                VStack(alignment: .leading, spacing: 5) {
                    ForEach(vm.stops.prefix(3)) { stop in
                        HStack(spacing: 6) {
                            Image(systemName: stop.category.symbolName)
                                .font(.caption2.weight(.semibold))
                                .foregroundStyle(VipiDesign.accent)
                                .frame(width: 14)
                            Text("D\(stop.day)")
                                .font(.caption2.weight(.bold))
                                .monospacedDigit()
                                .foregroundStyle(VipiDesign.secondary)
                            Text(stop.title)
                                .font(.caption)
                                .foregroundStyle(VipiDesign.ink)
                                .lineLimit(1)
                            Spacer(minLength: 4)
                            if stop.upvoteCount > 0 {
                                Label("\(stop.upvoteCount)", systemImage: "hand.thumbsup.fill")
                                    .font(.caption2.weight(.semibold))
                                    .foregroundStyle(VipiDesign.secondary)
                            }
                        }
                    }
                }
            }

            Button(action: onOpen) {
                Text("Open itinerary")
                    .font(.caption.weight(.semibold))
                    .frame(maxWidth: .infinity, minHeight: 34)
            }
            .buttonStyle(.borderedProminent)
            .tint(VipiDesign.highlight)
            .foregroundStyle(VipiDesign.onHighlight)
            .accessibilityIdentifier("trip-card-open-\(vm.tripID)")
        }
        .padding(12)
        .frame(maxWidth: 320, alignment: .leading)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
        )
        .accessibilityIdentifier("trip-summary-card-\(vm.tripID)")
    }
}

/// Compact inline timeline card for a live Shared Checklist / Claim List (`kind = "checklist"`).
struct ChecklistSummaryCard: View {
    let vm: ChecklistViewModel
    let selfKey: String
    let onOpen: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .firstTextBaseline, spacing: 8) {
                Image(systemName: vm.claimable ? "hand.raised.fill" : "checklist")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VipiDesign.highlight)
                    .accessibilityHidden(true)
                Text(vm.title)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VipiDesign.ink)
                    .lineLimit(2)
                Spacer(minLength: 4)
            }

            VStack(alignment: .leading, spacing: 4) {
                ProgressView(value: vm.progressFraction)
                    .tint(VipiDesign.highlight)
                HStack {
                    Text(vm.progressSummary)
                        .font(.caption.weight(.medium))
                        .foregroundStyle(VipiDesign.secondary)
                    Spacer(minLength: 4)
                    Text(vm.claimable ? "Who’s bringing what?" : "Checklist")
                        .font(.caption2.weight(.medium))
                        .foregroundStyle(VipiDesign.secondary)
                }
            }

            if !vm.items.isEmpty {
                VStack(alignment: .leading, spacing: 4) {
                    ForEach(vm.items.prefix(3)) { item in
                        HStack(spacing: 6) {
                            Image(systemName: item.done ? "checkmark.circle.fill" : "circle")
                                .font(.caption)
                                .foregroundStyle(item.done ? VipiDesign.highlight : VipiDesign.secondary)
                            Text(item.text)
                                .font(.caption)
                                .foregroundStyle(item.done ? VipiDesign.secondary : VipiDesign.ink)
                                .strikethrough(item.done, color: VipiDesign.secondary)
                                .lineLimit(1)
                            Spacer(minLength: 4)
                            if vm.claimable, item.isClaimed {
                                Text(item.isClaimed(by: selfKey) ? "You" : "\(item.claimedBy.count)")
                                    .font(.caption2.weight(.semibold))
                                    .foregroundStyle(VipiDesign.accent)
                            }
                        }
                    }
                    if vm.items.count > 3 {
                        Text("+\(vm.items.count - 3) more")
                            .font(.caption2)
                            .foregroundStyle(VipiDesign.secondary)
                    }
                }
            }

            Button(action: onOpen) {
                Text(vm.claimable ? "Open & claim items" : "Open checklist")
                    .font(.caption.weight(.semibold))
                    .frame(maxWidth: .infinity, minHeight: 34)
            }
            .buttonStyle(.borderedProminent)
            .tint(VipiDesign.highlight)
            .foregroundStyle(VipiDesign.onHighlight)
            .accessibilityIdentifier("checklist-card-open-\(vm.checklistID)")
        }
        .padding(12)
        .frame(maxWidth: 320, alignment: .leading)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
        )
        .accessibilityIdentifier("checklist-summary-card-\(vm.checklistID)")
    }
}

/// Compact inline timeline card for a Timezone-Projected Availability Finder (`kind = "availability"`).
struct AvailabilitySummaryCard: View {
    let vm: AvailabilityViewModel
    let onOpen: () -> Void

    var body: some View {
        let localZone = TimeZone.current
        let previewSlots = Array(vm.slots.prefix(3))

        return VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .top, spacing: 8) {
                Image(systemName: "calendar.badge.clock")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VipiDesign.highlight)
                    .accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 2) {
                    Text(vm.title)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(VipiDesign.ink)
                        .lineLimit(2)
                    Text(vm.summaryLine(timeZone: localZone))
                        .font(.caption)
                        .foregroundStyle(VipiDesign.secondary)
                        .lineLimit(2)
                }
                Spacer(minLength: 4)
            }

            VStack(alignment: .leading, spacing: 5) {
                ForEach(previewSlots) { slot in
                    let isLocked = vm.lockedSlotID == slot.id
                    let isBest = vm.lockedSlotID == nil && vm.bestSlotID == slot.id
                    HStack(spacing: 6) {
                        Image(systemName: isLocked ? "checkmark.seal.fill" : (isBest ? "star.fill" : "clock"))
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(isLocked || isBest ? VipiDesign.accent : VipiDesign.secondary)
                            .frame(width: 14)
                        Text(
                            AvailabilityTimeFormatter.projectedCompact(startMs: slot.startMs, timeZone: localZone)
                        )
                        .font(.caption.weight(isLocked || isBest ? .semibold : .regular))
                        .foregroundStyle(VipiDesign.ink)
                        .lineLimit(1)
                        if !slot.label.isEmpty {
                            Text("· \(slot.label)")
                                .font(.caption)
                                .foregroundStyle(VipiDesign.secondary)
                                .lineLimit(1)
                        }
                        Spacer(minLength: 4)
                        if slot.yesCount > 0 {
                            Text("\(slot.yesCount) yes")
                                .font(.caption2.weight(.semibold))
                                .monospacedDigit()
                                .foregroundStyle(VipiDesign.highlight)
                        }
                    }
                }
            }

            Button(action: onOpen) {
                Text(vm.lockedSlotID != nil ? "View locked time" : "Vote on times")
                    .font(.caption.weight(.semibold))
                    .frame(maxWidth: .infinity, minHeight: 34)
            }
            .buttonStyle(.borderedProminent)
            .tint(VipiDesign.highlight)
            .foregroundStyle(VipiDesign.onHighlight)
            .accessibilityIdentifier("availability-card-open-\(vm.availabilityID)")
        }
        .padding(12)
        .frame(maxWidth: 320, alignment: .leading)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
        )
        .accessibilityIdentifier("availability-summary-card-\(vm.availabilityID)")
    }
}

/// Compact inline timeline card for a pinned Decision (`kind = "decision"`).
struct DecisionSummaryCard: View {
    let vm: DecisionViewModel
    let onOpen: () -> Void

    var body: some View {
        Button(action: onOpen) {
            HStack(alignment: .center, spacing: 10) {
                Image(systemName: vm.archived ? "archivebox.fill" : "checkmark.seal.fill")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(vm.archived ? VipiDesign.secondary : VipiDesign.highlight)
                    .accessibilityHidden(true)

                VStack(alignment: .leading, spacing: 2) {
                    Text(vm.archived ? "Archived decision" : "Pinned decision")
                        .font(.caption2.weight(.bold))
                        .foregroundStyle(vm.archived ? VipiDesign.secondary : VipiDesign.accent)
                    Text(vm.summary)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(VipiDesign.ink)
                        .multilineTextAlignment(.leading)
                        .lineLimit(2)
                    if let eventMs = vm.eventDateMs {
                        Text(AvailabilityTimeFormatter.projectedSlotText(startMs: eventMs))
                            .font(.caption)
                            .foregroundStyle(VipiDesign.secondary)
                            .lineLimit(1)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)

                Image(systemName: "chevron.forward")
                    .font(.caption2.weight(.semibold))
                    .foregroundStyle(VipiDesign.secondary)
            }
            .padding(12)
            .frame(maxWidth: 320, alignment: .leading)
            .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 14, style: .continuous)
                    .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
            )
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("decision-summary-card-\(vm.decisionID)")
    }
}

/// Zero-burden 1-tap `+ Add to Trip` pill displayed beneath a `Places & Plans` link card
/// only when this conversation has an active Trip in `VipiCollabStore` (zero HTTP fetches).
struct AddPlaceToTripPill: View {
    let suggestion: TripPlaceSuggestion
    let activeTripTitle: String
    let onTap: () -> Void

    var body: some View {
        Button(action: onTap) {
            HStack(spacing: 5) {
                Image(systemName: "plus.circle.fill")
                    .font(.caption.weight(.semibold))
                Text("Add to Trip")
                    .font(.caption.weight(.semibold))
                if !activeTripTitle.isEmpty {
                    Text("· \(activeTripTitle)")
                        .font(.caption2)
                        .lineLimit(1)
                        .opacity(0.8)
                }
            }
            .foregroundStyle(VipiDesign.accent)
            .padding(.horizontal, 10)
            .padding(.vertical, 5)
            .background(VipiDesign.subdued, in: Capsule())
            .overlay(Capsule().strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75))
        }
        .buttonStyle(VipiPressStyle())
        .accessibilityIdentifier("place-add-to-trip-pill")
    }
}
