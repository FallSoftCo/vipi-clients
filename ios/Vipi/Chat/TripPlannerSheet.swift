import SwiftUI
import VipiCore

/// Create or interactively edit a live CRDT Trip / Itinerary (`kind = "trip"`) backed offline-first
/// by `VipiCollabStore` in `MessageVault`.
struct TripPlannerSheet: View {
    let context: CollabConversationContext
    let tripID: String?
    var onCreated: ((String) -> Void)? = nil

    @Environment(\.dismiss) private var dismiss
    @Environment(\.openURL) private var openURL
    @Environment(\.openInImmersionBrowser) private var openInImmersionBrowser

    // Create-mode fields
    @State private var title = ""
    @State private var destination = ""
    @State private var startDate = Calendar.current.date(byAdding: .day, value: 1, to: Date()) ?? Date()
    @State private var endDate = Calendar.current.date(byAdding: .day, value: 3, to: Date()) ?? Date()
    @State private var busy = false

    // Live-detail fields
    @State private var selectedDay = 1
    @State private var extraDays = 0
    @State private var translateStops = false
    @State private var translatedTitles: [String: String] = [:]
    @State private var translatedNotes: [String: String] = [:]
    @State private var editingStop: TripStopEditorTarget? = nil

    private var liveObject: VipiCollabObject? {
        guard let tripID else { return nil }
        return context.loadObject(tripID)
    }

    private var model: TripViewModel? {
        liveObject.flatMap(TripCollabCodec.parseState(from:))
    }

    private var selfKey: String {
        context.accountID.uuidString.lowercased()
    }

    var body: some View {
        NavigationStack {
            Group {
                if tripID != nil {
                    if let vm = model, let rawObj = liveObject {
                        liveDetailBody(vm: vm, rawObj: rawObj)
                    } else {
                        ContentUnavailableView(
                            "Trip unavailable",
                            systemImage: "map",
                            description: Text("This itinerary couldn’t be loaded from encrypted storage.")
                        )
                    }
                } else {
                    createBody
                }
            }
            .navigationTitle(
                tripID == nil ? String(localized: "Plan a trip") : (model?.title ?? String(localized: "Trip"))
            )
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(tripID == nil ? "Cancel" : "Done") { dismiss() }
                        .accessibilityIdentifier("trip-sheet-close")
                }
                if tripID == nil {
                    ToolbarItem(placement: .confirmationAction) {
                        Button("Create") { createTrip() }
                            .disabled(busy || !canCreate)
                            .accessibilityIdentifier("trip-create-submit")
                    }
                } else if let vm = model, let rawObj = liveObject {
                    ToolbarItem(placement: .primaryAction) {
                        Button {
                            editingStop = TripStopEditorTarget(day: selectedDay, existing: nil)
                        } label: {
                            Label("Add stop", systemImage: "plus")
                        }
                        .accessibilityIdentifier("trip-add-stop")
                        .disabled(rawObj.id.isEmpty || vm.tripID.isEmpty)
                    }
                }
            }
            .sheet(item: $editingStop) { target in
                if let vm = model, let rawObj = liveObject {
                    TripStopEditorSheet(
                        dayCount: max(vm.dayCount, selectedDay) + extraDays,
                        initialDay: target.day,
                        existingStop: target.existing
                    ) { input in
                        upsertStop(input, in: rawObj)
                    }
                }
            }
        }
        .presentationDetents([.large])
    }

    private var canCreate: Bool {
        !destination.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            || !title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    private var createBody: some View {
        Form {
            Section("Trip details") {
                TextField("Trip name (e.g. Kyoto Weekend)", text: $title)
                    .accessibilityIdentifier("trip-title-field")
                TextField("Destination (e.g. Kyoto, Japan)", text: $destination)
                    .accessibilityIdentifier("trip-destination-field")
            }

            Section("Dates") {
                DatePicker("Start date", selection: $startDate, displayedComponents: .date)
                    .onChange(of: startDate) { _, newStart in
                        if endDate < newStart { endDate = newStart }
                    }
                DatePicker("End date", selection: $endDate, in: startDate..., displayedComponents: .date)
            }

            Section {
                Label(
                    "Everyone in this chat can add stops, upvote favorites, and open places offline.",
                    systemImage: "lock.shield"
                )
                .font(.footnote)
                .foregroundStyle(VipiDesign.secondary)
            }
        }
    }

    private func liveDetailBody(vm: TripViewModel, rawObj: VipiCollabObject) -> some View {
        let totalDays = min(TripCollabCodec.maxDays, max(vm.dayCount, selectedDay) + extraDays)
        let activeDay = min(max(1, selectedDay), totalDays)
        let dayStops = vm.stops(forDay: activeDay)

        return VStack(spacing: 0) {
            tripHeader(vm: vm)
            dayPillStrip(vm: vm, totalDays: totalDays, activeDay: activeDay)
            Divider().overlay(VipiDesign.separator)

            ScrollView {
                LazyVStack(spacing: 10) {
                    if dayStops.isEmpty {
                        VStack(spacing: 10) {
                            Image(systemName: "mappin.and.ellipse")
                                .font(.title2)
                                .foregroundStyle(VipiDesign.secondary)
                            Text("No stops on Day \(activeDay) yet")
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(VipiDesign.ink)
                            Button {
                                editingStop = TripStopEditorTarget(day: activeDay, existing: nil)
                            } label: {
                                Label("Add a stop", systemImage: "plus")
                                    .font(.subheadline.weight(.semibold))
                            }
                            .buttonStyle(.borderedProminent)
                            .tint(VipiDesign.highlight)
                            .foregroundStyle(VipiDesign.onHighlight)
                            .accessibilityIdentifier("trip-empty-add-stop")
                        }
                        .padding(.vertical, 44)
                        .frame(maxWidth: .infinity)
                    } else {
                        ForEach(dayStops) { stop in
                            stopRow(stop: stop, rawObj: rawObj)
                        }
                    }
                }
                .padding(16)
            }
            .background(VipiDesign.canvas)
        }
        .background(VipiDesign.canvas)
        .task(id: "\(translateStops)-\(vm.stops.map { "\($0.id):\($0.title):\($0.notes ?? "")" }.joined())") {
            guard translateStops, let immersion = context.immersion else { return }
            await translateVisibleStops(vm.stops, tripID: vm.tripID, immersion: immersion)
        }
    }

    private func tripHeader(vm: TripViewModel) -> some View {
        HStack(alignment: .center, spacing: 10) {
            VStack(alignment: .leading, spacing: 3) {
                if !vm.destination.isEmpty {
                    Text(vm.destination)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(VipiDesign.ink)
                }
                let readableDates = TripDateRangeFormatter.format(startISO: vm.startDate, endISO: vm.endDate)
                HStack(spacing: 6) {
                    if !readableDates.isEmpty {
                        Text(readableDates)
                    }
                    Text("·")
                    Text(vm.stops.count == 1 ? "1 stop" : "\(vm.stops.count) stops")
                }
                .font(.caption)
                .foregroundStyle(VipiDesign.secondary)
            }
            Spacer(minLength: 8)
            if context.immersion != nil {
                Button {
                    translateStops.toggle()
                } label: {
                    Label(
                        translateStops ? "Original" : "Translate",
                        systemImage: translateStops ? "textformat" : "character.book.closed"
                    )
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(translateStops ? VipiDesign.onHighlight : VipiDesign.ink)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 6)
                    .background(translateStops ? VipiDesign.accent : VipiDesign.surface, in: Capsule())
                    .overlay(Capsule().strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75))
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("trip-immersion-translate-toggle")
            }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 10)
    }

    private func dayPillStrip(vm: TripViewModel, totalDays: Int, activeDay: Int) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(1...totalDays, id: \.self) { day in
                    let isSelected = day == activeDay
                    let count = vm.stops(forDay: day).count
                    let dateSub = vm.dateLabel(forDay: day)
                    Button {
                        selectedDay = day
                    } label: {
                        HStack(spacing: 4) {
                            Text("Day \(day)")
                                .font(.caption.weight(.semibold))
                            if let dateSub {
                                Text(dateSub)
                                    .font(.caption2)
                                    .opacity(0.8)
                            }
                            if count > 0 {
                                Text("\(count)")
                                    .font(.caption2.weight(.bold))
                                    .monospacedDigit()
                                    .padding(.horizontal, 5)
                                    .padding(.vertical, 1)
                                    .background(
                                        (isSelected ? Color.white.opacity(0.22) : VipiDesign.subdued),
                                        in: Capsule()
                                    )
                            }
                        }
                        .foregroundStyle(isSelected ? VipiDesign.onHighlight : VipiDesign.ink)
                        .padding(.horizontal, 12)
                        .frame(minHeight: 34)
                        .background(isSelected ? VipiDesign.accent : VipiDesign.surface, in: Capsule())
                        .overlay(
                            Capsule().strokeBorder(isSelected ? Color.clear : VipiDesign.bubbleBorder, lineWidth: 0.75)
                        )
                    }
                    .buttonStyle(.plain)
                    .accessibilityIdentifier("trip-day-tab-\(day)")
                }

                if totalDays < TripCollabCodec.maxDays {
                    Button {
                        extraDays += 1
                        selectedDay = totalDays + 1
                    } label: {
                        Label("Day", systemImage: "plus")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(VipiDesign.secondary)
                            .padding(.horizontal, 10)
                            .frame(minHeight: 34)
                            .background(VipiDesign.surface, in: Capsule())
                            .overlay(Capsule().strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75))
                    }
                    .buttonStyle(.plain)
                    .accessibilityIdentifier("trip-add-day")
                }
            }
            .padding(.horizontal, 16)
            .padding(.bottom, 10)
        }
    }

    private func stopRow(stop: TripStop, rawObj: VipiCollabObject) -> some View {
        let upvoted = stop.isUpvoted(by: selfKey)
        let shownTitle = (translateStops ? translatedTitles[stop.id] : nil) ?? stop.title
        let shownNotes = (translateStops ? translatedNotes[stop.id] : nil) ?? stop.notes

        return VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .top, spacing: 10) {
                Image(systemName: stop.category.symbolName)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VipiDesign.accent)
                    .frame(width: 34, height: 34)
                    .background(VipiDesign.subdued, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                    .accessibilityHidden(true)

                VStack(alignment: .leading, spacing: 3) {
                    HStack(alignment: .firstTextBaseline, spacing: 6) {
                        if let time = stop.time {
                            Text(time)
                                .font(.caption.weight(.bold))
                                .monospacedDigit()
                                .foregroundStyle(VipiDesign.accent)
                        }
                        Text(shownTitle)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(VipiDesign.ink)
                    }

                    if let shownNotes, !shownNotes.isEmpty {
                        Text(shownNotes)
                            .font(.footnote)
                            .foregroundStyle(VipiDesign.secondary)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)

                Menu {
                    Button("Edit stop", systemImage: "pencil") {
                        editingStop = TripStopEditorTarget(day: stop.day, existing: stop)
                    }
                    Button("Delete stop", systemImage: "trash", role: .destructive) {
                        deleteStop(stop, in: rawObj)
                    }
                } label: {
                    Image(systemName: "ellipsis")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(VipiDesign.secondary)
                        .frame(minWidth: 44, minHeight: 44)
                        .contentShape(Rectangle())
                }
                .accessibilityLabel("Stop actions")
            }

            HStack(spacing: 8) {
                Button {
                    toggleVote(stop: stop, currentlyUpvoted: upvoted, in: rawObj)
                } label: {
                    HStack(spacing: 4) {
                        Image(systemName: upvoted ? "hand.thumbsup.fill" : "hand.thumbsup")
                            .font(.caption.weight(.semibold))
                        Text(stop.upvoteCount > 0 ? "\(stop.upvoteCount)" : "Vote")
                            .font(.caption.weight(.semibold))
                            .monospacedDigit()
                    }
                    .foregroundStyle(upvoted ? VipiDesign.onHighlight : VipiDesign.ink)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 5)
                    .background(upvoted ? VipiDesign.accent : VipiDesign.subdued, in: Capsule())
                }
                .buttonStyle(VipiPressStyle())
                .accessibilityIdentifier("trip-stop-vote-\(stop.id)")

                if let urlString = stop.url, let url = URL(string: urlString) {
                    Button {
                        let bucket = SmartLinkClassifier.classify(url: urlString)?.bucket
                        if bucket?.opensInImmersionBrowser == true, let openInImmersionBrowser {
                            openInImmersionBrowser(url)
                        } else {
                            openURL(url)
                        }
                    } label: {
                        Label("Open link", systemImage: "arrow.up.right.square")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(VipiDesign.highlight)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 5)
                            .background(VipiDesign.subdued, in: Capsule())
                    }
                    .buttonStyle(VipiPressStyle())
                    .accessibilityIdentifier("trip-stop-open-\(stop.id)")
                }

                Spacer(minLength: 0)

                Text(stop.category.localizedDisplayName)
                    .font(.caption2.weight(.medium))
                    .foregroundStyle(VipiDesign.secondary)
            }
        }
        .padding(12)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
        )
        .accessibilityIdentifier("trip-stop-row-\(stop.id)")
    }

    private func createTrip() {
        guard !busy, canCreate else { return }
        busy = true
        let startStr = TripCollabCodec.formatISODate(startDate)
        let endStr = TripCollabCodec.formatISODate(max(startDate, endDate))
        let newID = UUID()
        let payload = TripCollabCodec.makeCreatePayload(
            tripID: newID,
            title: title,
            destination: destination,
            startDate: startStr,
            endDate: endStr,
            timeZoneID: TimeZone.current.identifier,
            stops: [],
            actorID: context.accountID,
            nowMs: context.nowMs
        )
        let fallback = TripCollabCodec.fallbackCreateText(
            title: title,
            destination: destination,
            startDate: startStr,
            endDate: endStr,
            stopCount: 0
        )
        Task { @MainActor in
            defer { busy = false }
            let ok = await context.sendCollab(text: fallback, payload: payload, silent: false)
            if ok {
                context.onToast(String(localized: "Trip created"))
                onCreated?(newID.uuidString.lowercased())
                dismiss()
            }
        }
    }

    private func upsertStop(_ input: TripStopInput, in rawObj: VipiCollabObject) {
        let existingRank = rawObj.items[input.id]?.rank
        let patch = TripCollabCodec.makeUpsertStopPatch(
            tripID: rawObj.id,
            stop: input,
            existingRank: existingRank,
            existingItems: rawObj.items,
            actorID: context.accountID,
            lastHlc: rawObj.hlc,
            nowMs: context.nowMs
        )
        selectedDay = input.day
        Task { @MainActor in
            _ = await context.sendCollab(text: "Updated trip stop: \(input.title)", payload: patch, silent: true)
        }
    }

    private func deleteStop(_ stop: TripStop, in rawObj: VipiCollabObject) {
        guard let rawItem = rawObj.items[stop.id] else { return }
        let patch = TripCollabCodec.makeDeleteStopPatch(
            tripID: rawObj.id,
            stopID: stop.id,
            existingItem: rawItem,
            actorID: context.accountID,
            lastHlc: rawObj.hlc,
            nowMs: context.nowMs
        )
        Task { @MainActor in
            _ = await context.sendCollab(text: "Removed trip stop: \(stop.title)", payload: patch, silent: true)
        }
    }

    private func toggleVote(stop: TripStop, currentlyUpvoted: Bool, in rawObj: VipiCollabObject) {
        let patch = TripCollabCodec.makeToggleVotePatch(
            tripID: rawObj.id,
            stopID: stop.id,
            upvote: !currentlyUpvoted,
            actorID: context.accountID,
            lastHlc: rawObj.hlc,
            nowMs: context.nowMs
        )
        Task { @MainActor in
            _ = await context.sendCollab(
                text: currentlyUpvoted ? "Removed upvote" : "Upvoted \(stop.title)",
                payload: patch,
                silent: true
            )
        }
    }

    private func translateVisibleStops(
        _ stops: [TripStop],
        tripID: String,
        immersion: ConversationImmersion
    ) async {
        for stop in stops {
            if Task.isCancelled { return }
            if let result = await immersion.prepareLinkTitle(
                messageID: "trip-title-\(tripID)-\(stop.id)", title: stop.title)
            {
                translatedTitles[stop.id] = result.practiceText
            }
            if let notes = stop.notes, !notes.isEmpty,
                let result = await immersion.prepareLinkTitle(
                    messageID: "trip-notes-\(tripID)-\(stop.id)", title: notes)
            {
                translatedNotes[stop.id] = result.practiceText
            }
        }
    }
}

private struct TripStopEditorTarget: Identifiable {
    let id = UUID()
    let day: Int
    let existing: TripStop?
}
