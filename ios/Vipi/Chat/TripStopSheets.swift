import SwiftUI
import VipiCore

/// Add or edit a single chronological stop inside a Trip.
struct TripStopEditorSheet: View {
    let dayCount: Int
    let initialDay: Int
    let existingStop: TripStop?
    let onSave: (TripStopInput) -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var day: Int
    @State private var category: TripStopCategory
    @State private var title: String
    @State private var time: String
    @State private var urlText: String
    @State private var notes: String

    init(dayCount: Int, initialDay: Int, existingStop: TripStop?, onSave: @escaping (TripStopInput) -> Void) {
        self.dayCount = max(1, dayCount)
        self.initialDay = max(1, initialDay)
        self.existingStop = existingStop
        self.onSave = onSave
        _day = State(initialValue: existingStop?.day ?? max(1, initialDay))
        _category = State(initialValue: existingStop?.category ?? .pin)
        _title = State(initialValue: existingStop?.title ?? "")
        _time = State(initialValue: existingStop?.time ?? "")
        _urlText = State(initialValue: existingStop?.url ?? "")
        _notes = State(initialValue: existingStop?.notes ?? "")
    }

    private var urlInvalid: Bool {
        let trimmed = urlText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return false }
        return TripCollabCodec.validatedPublicURL(trimmed) == nil
    }

    private var canSave: Bool {
        !title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && !urlInvalid
    }

    var body: some View {
        NavigationStack {
            Form {
                Section("Stop") {
                    TextField("Name (e.g. Osteria Mozza)", text: $title)
                        .accessibilityIdentifier("trip-stop-title-field")

                    Picker("Day", selection: $day) {
                        ForEach(1...max(dayCount, day), id: \.self) { num in
                            Text("Day \(num)").tag(num)
                        }
                    }

                    Picker("Category", selection: $category) {
                        ForEach(TripStopCategory.allCases) { item in
                            Label(item.localizedDisplayName, systemImage: item.symbolName).tag(item)
                        }
                    }

                    TextField("Time (optional, e.g. 19:30)", text: $time)
                        .keyboardType(.numbersAndPunctuation)
                        .accessibilityIdentifier("trip-stop-time-field")
                }

                Section("Link & notes") {
                    TextField("https://… (optional)", text: $urlText)
                        .keyboardType(.URL)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .accessibilityIdentifier("trip-stop-url-field")
                    if urlInvalid {
                        Text("Enter a valid public https:// link.")
                            .font(.caption)
                            .foregroundStyle(VipiDesign.destructive)
                    }
                    TextField("Notes (optional)", text: $notes, axis: .vertical)
                        .lineLimit(2...4)
                        .accessibilityIdentifier("trip-stop-notes-field")
                }
            }
            .navigationTitle(existingStop == nil ? String(localized: "Add stop") : String(localized: "Edit stop"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") {
                        let input = TripStopInput(
                            id: existingStop?.id ?? UUID().uuidString.lowercased(),
                            day: day,
                            category: category,
                            title: title,
                            time: time.isEmpty ? nil : time,
                            url: urlText.isEmpty ? nil : urlText,
                            notes: notes.isEmpty ? nil : notes
                        )
                        onSave(input)
                        dismiss()
                    }
                    .disabled(!canSave)
                    .accessibilityIdentifier("trip-stop-save")
                }
            }
        }
        .presentationDetents([.medium, .large])
    }
}

/// Quick day-picker sheet triggered by the zero-burden `+ Add to Trip` pill under `Places & Plans` links.
struct AddPlaceToTripSheet: View {
    let context: CollabConversationContext
    let suggestion: TripPlaceSuggestion

    @Environment(\.dismiss) private var dismiss
    @State private var selectedTripID: String = ""
    @State private var selectedDay = 1
    @State private var category: TripStopCategory
    @State private var title: String
    @State private var time = ""
    @State private var busy = false

    init(context: CollabConversationContext, suggestion: TripPlaceSuggestion) {
        self.context = context
        self.suggestion = suggestion
        _category = State(initialValue: suggestion.suggestedCategory)
        _title = State(initialValue: suggestion.title)
    }

    private var activeTrips: [TripViewModel] {
        context.activeTrips()
    }

    private var chosenTrip: TripViewModel? {
        activeTrips.first { $0.tripID == selectedTripID } ?? activeTrips.first
    }

    var body: some View {
        NavigationStack {
            Form {
                if let trip = chosenTrip {
                    if activeTrips.count > 1 {
                        Section("Trip") {
                            Picker("Itinerary", selection: $selectedTripID) {
                                ForEach(activeTrips) { item in
                                    Text(item.title).tag(item.tripID)
                                }
                            }
                        }
                    }

                    Section("Place") {
                        TextField("Stop name", text: $title)
                        HStack {
                            Text(suggestion.serviceLabel)
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(VipiDesign.accent)
                            Spacer()
                            Text(URL(string: suggestion.url)?.host ?? "")
                                .font(.caption)
                                .foregroundStyle(VipiDesign.secondary)
                        }
                        Picker("Category", selection: $category) {
                            ForEach(TripStopCategory.allCases) { item in
                                Label(item.localizedDisplayName, systemImage: item.symbolName).tag(item)
                            }
                        }
                        TextField("Time (optional, e.g. 19:30)", text: $time)
                    }

                    Section("Choose day") {
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 8) {
                                ForEach(1...trip.dayCount, id: \.self) { day in
                                    let isSelected = day == selectedDay
                                    Button {
                                        selectedDay = day
                                    } label: {
                                        VStack(spacing: 2) {
                                            Text("Day \(day)")
                                                .font(.caption.weight(.semibold))
                                            if let label = trip.dateLabel(forDay: day) {
                                                Text(label).font(.caption2).opacity(0.8)
                                            }
                                        }
                                        .foregroundStyle(isSelected ? VipiDesign.onHighlight : VipiDesign.ink)
                                        .padding(.horizontal, 12)
                                        .padding(.vertical, 8)
                                        .background(
                                            isSelected ? VipiDesign.accent : VipiDesign.subdued,
                                            in: RoundedRectangle(cornerRadius: 10, style: .continuous)
                                        )
                                    }
                                    .buttonStyle(.plain)
                                    .accessibilityIdentifier("add-place-day-\(day)")
                                }
                            }
                            .padding(.vertical, 4)
                        }
                    }
                } else {
                    Text("No active trip in this chat.")
                        .foregroundStyle(VipiDesign.secondary)
                }
            }
            .navigationTitle("Add to Trip")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Add to Day \(selectedDay)") {
                        appendStop()
                    }
                    .disabled(
                        busy || chosenTrip == nil || title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                    )
                    .accessibilityIdentifier("add-place-confirm")
                }
            }
            .onAppear {
                if selectedTripID.isEmpty, let first = activeTrips.first {
                    selectedTripID = first.tripID
                }
            }
        }
        .presentationDetents([.medium, .large])
    }

    private func appendStop() {
        guard !busy, let trip = chosenTrip, let rawObj = context.loadObject(trip.tripID) else { return }
        busy = true
        let stop = TripStopInput(
            day: min(max(1, selectedDay), trip.dayCount),
            category: category,
            title: title,
            time: time.isEmpty ? nil : time,
            url: suggestion.url,
            notes: nil
        )
        let patch = TripCollabCodec.makeUpsertStopPatch(
            tripID: trip.tripID,
            stop: stop,
            existingRank: nil,
            existingItems: rawObj.items,
            actorID: context.accountID,
            lastHlc: rawObj.hlc,
            nowMs: context.nowMs
        )
        Task { @MainActor in
            defer { busy = false }
            let ok = await context.sendCollab(
                text: "Added \(stop.title) to Day \(stop.day)",
                payload: patch,
                silent: true
            )
            if ok {
                context.onToast(String(localized: "Added to Day \(stop.day) of \(trip.title)"))
                dismiss()
            }
        }
    }
}
