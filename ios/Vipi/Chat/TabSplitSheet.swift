import CoreGraphics
import ImageIO
import SwiftUI
import VipiCore

/// Participant entry displayed inside `TabSplitSheet`.
struct TabSplitParticipant: Identifiable, Hashable, Sendable {
    let id: UUID
    let displayName: String
    let isSelf: Bool
}

/// Calm 3-mode Tab Splitting sheet (Equal, Custom, Receipt OCR) usable in both 1:1 and Group chats.
/// Emits a `collab_obj` (`kind = "tab_split"`) summary card and auto-dispatches E2EE 1:1
/// `payment_request` DM cards to non-creditor participants with positive shares.
struct TabSplitSheet: View {
    let chat: ChatSession
    let group: GroupSnapshot?
    let directPeer: UUID?
    let participants: [TabSplitParticipant]
    let initialReceipt: ReceiptParseResult?
    let onCompleted: (String) -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var mode: TabSplitMode
    @State private var title = ""
    @State private var currency: String
    @State private var totalText = ""
    @State private var selectedParticipants: Set<UUID>
    @State private var customAmountTexts: [UUID: String] = [:]
    @State private var receiptItems: [ReceiptLineItem] = []
    @State private var claimsByItemID: [String: Set<String>] = [:]
    @State private var taxText = ""
    @State private var tipText = ""
    @State private var newItemLabel = ""
    @State private var newItemPrice = ""
    @State private var showReceiptPicker = false
    @State private var scanningReceipt = false
    @State private var adHocKind: PaymentRailKind = .venmo
    @State private var adHocHandle = ""
    @State private var showAdHocHandle = false
    @State private var busy = false
    @State private var errorNotice: String?

    init(
        chat: ChatSession,
        group: GroupSnapshot? = nil,
        directPeer: UUID? = nil,
        participants: [TabSplitParticipant],
        initialReceipt: ReceiptParseResult? = nil,
        onCompleted: @escaping (String) -> Void
    ) {
        self.chat = chat
        self.group = group
        self.directPeer = directPeer
        self.participants = participants
        self.initialReceipt = initialReceipt
        self.onCompleted = onCompleted

        let ownProfile = chat.ownPaymentProfile()
        let defaultCur = initialReceipt?.currency ?? ownProfile.defaultCurrency
        _currency = State(initialValue: defaultCur)
        let cappedInitial = Array(
            participants.sorted { ($0.isSelf ? 0 : 1) < ($1.isSelf ? 0 : 1) }
                .prefix(GroupsV2Policy.maxTabSplitParticipants)
        )
        _selectedParticipants = State(initialValue: Set(cappedInitial.map(\.id)))
        if let receipt = initialReceipt, !receipt.items.isEmpty {
            _mode = State(initialValue: .receipt)
            _receiptItems = State(initialValue: receipt.items)
            var initialClaims: [String: Set<String>] = [:]
            let allKeys = Set(cappedInitial.map { $0.id.uuidString.lowercased() })
            for item in receipt.items {
                initialClaims[item.id] = allKeys
            }
            _claimsByItemID = State(initialValue: initialClaims)
            if receipt.taxMinor > 0 {
                _taxText = State(
                    initialValue: TabSplitCurrency.decimalString(minor: receipt.taxMinor, currency: defaultCur))
            }
            if receipt.tipMinor > 0 {
                _tipText = State(
                    initialValue: TabSplitCurrency.decimalString(minor: receipt.tipMinor, currency: defaultCur))
            }
            _title = State(initialValue: String(localized: "Receipt split"))
        } else {
            _mode = State(initialValue: .equal)
        }
    }

    private var selfID: UUID? { chat.profile?.id }

    private var savedCreditorRails: [PaymentRail] {
        PeerPaymentProfileStore.creditorRailsForSplit(in: chat.vault)
    }

    private var effectiveCreditorRails: [PaymentRail] {
        var rails = savedCreditorRails
        if let clean = PaymentHandleValidator.normalizeAndValidate(adHocHandle, kind: adHocKind) {
            let adHoc = PaymentRail(
                kind: adHocKind,
                handle: clean,
                currency: currency,
                priority: rails.count + 1
            )
            if !rails.contains(where: { $0.kind == adHoc.kind && $0.handle == adHoc.handle }) {
                rails.append(adHoc)
            }
        }
        return rails
    }

    private var computedShares: [String: Int64] {
        guard let selfID else { return [:] }
        switch mode {
        case .equal:
            guard let total = TabSplitCurrency.parseUserAmount(totalText, currency: currency), total > 0 else {
                return [:]
            }
            let ids = participants.filter { selectedParticipants.contains($0.id) }.map { $0.id.uuidString.lowercased() }
            return TabSplitCalculator.splitEqual(
                totalMinor: total,
                participantIDs: ids,
                remainderRecipientID: selfID.uuidString.lowercased()
            )
        case .custom:
            var map: [String: Int64] = [:]
            for p in participants {
                if let amt = TabSplitCurrency.parseUserAmount(customAmountTexts[p.id] ?? "", currency: currency),
                    amt > 0
                {
                    map[p.id.uuidString.lowercased()] = amt
                }
            }
            return map
        case .receipt:
            let tax = TabSplitCurrency.parseUserAmount(taxText, currency: currency) ?? 0
            let tip = TabSplitCurrency.parseUserAmount(tipText, currency: currency) ?? 0
            return TabSplitCalculator.splitReceipt(
                items: receiptItems,
                claimsByItemID: claimsByItemID,
                taxMinor: tax,
                tipMinor: tip,
                creditorID: selfID.uuidString.lowercased()
            )
        }
    }

    private var computedTotalMinor: Int64 {
        computedShares.values.reduce(0, +)
    }

    private var nonCreditorDebtorCount: Int {
        guard let selfKey = selfID?.uuidString.lowercased() else { return 0 }
        return computedShares.filter { $0.key != selfKey && $0.value > 0 }.count
    }

    private var canSubmit: Bool {
        !busy && computedTotalMinor > 0 && nonCreditorDebtorCount > 0 && selfID != nil
            && computedShares.count <= GroupsV2Policy.maxTabSplitParticipants
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Picker("Mode", selection: $mode) {
                        ForEach(TabSplitMode.allCases) { option in
                            Text(option.localizedTitle).tag(option)
                        }
                    }
                    .pickerStyle(.segmented)
                    .accessibilityIdentifier("tabsplit-mode-picker")

                    TextField("What’s this for? (e.g. Dinner at Osteria)", text: $title)
                        .accessibilityIdentifier("tabsplit-title-field")

                    Picker("Currency", selection: $currency) {
                        ForEach(TabSplitCurrency.supportedCurrencies, id: \.self) { code in
                            Text("\(TabSplitCurrency.symbol(for: code).trimmingCharacters(in: .whitespaces)) \(code)")
                                .tag(code)
                        }
                    }
                }

                switch mode {
                case .equal:
                    equalModeSection
                case .custom:
                    customModeSection
                case .receipt:
                    receiptModeSection
                }

                creditorHandleSection

                if computedTotalMinor > 0 {
                    Section("Breakdown") {
                        ForEach(participants) { person in
                            let share = computedShares[person.id.uuidString.lowercased()] ?? 0
                            if share > 0 {
                                HStack {
                                    Text(person.isSelf ? "You (paid)" : person.displayName)
                                        .font(.subheadline)
                                    Spacer()
                                    Text(TabSplitCurrency.format(minor: share, currency: currency))
                                        .font(.subheadline.weight(.semibold))
                                        .monospacedDigit()
                                }
                            }
                        }
                    }
                }

                if let errorNotice {
                    Section {
                        Text(errorNotice)
                            .font(.footnote)
                            .foregroundStyle(VipiDesign.destructive)
                    }
                }
            }
            .scrollContentBackground(.hidden)
            .background(VipiDesign.canvas)
            .navigationTitle("Split a tab")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                        .disabled(busy)
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Split") {
                        Task { await submitSplit() }
                    }
                    .fontWeight(.semibold)
                    .disabled(!canSubmit)
                    .accessibilityIdentifier("tabsplit-submit-button")
                }
            }
            .sheet(isPresented: $showReceiptPicker) {
                NativeMediaPicker(camera: false, photosOnly: true) { result in
                    showReceiptPicker = false
                    if case .success(let media?) = result {
                        Task { await scanReceiptMedia(media) }
                    }
                }
            }
        }
        .presentationDetents([.large])
    }

    @ViewBuilder private var equalModeSection: some View {
        Section("Total amount") {
            TextField("0.00", text: $totalText)
                .keyboardType(.decimalPad)
                .accessibilityIdentifier("tabsplit-total-field")
        }

        Section {
            ForEach(participants) { person in
                let included = selectedParticipants.contains(person.id)
                Button {
                    if included {
                        if selectedParticipants.count > 1 {
                            selectedParticipants.remove(person.id)
                            errorNotice = nil
                        }
                    } else if selectedParticipants.count >= GroupsV2Policy.maxTabSplitParticipants {
                        errorNotice = String(
                            localized:
                                "Split a tab with up to \(GroupsV2Policy.maxTabSplitParticipants) people at a time.")
                    } else {
                        selectedParticipants.insert(person.id)
                        errorNotice = nil
                    }
                } label: {
                    HStack {
                        Image(systemName: included ? "checkmark.circle.fill" : "circle")
                            .foregroundStyle(included ? VipiDesign.highlight : VipiDesign.secondary)
                        Text(person.isSelf ? String(localized: "You") : person.displayName)
                            .foregroundStyle(VipiDesign.ink)
                        Spacer()
                        if let share = computedShares[person.id.uuidString.lowercased()], share > 0 {
                            Text(TabSplitCurrency.format(minor: share, currency: currency))
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(VipiDesign.secondary)
                        }
                    }
                }
                .buttonStyle(.plain)
            }
        } header: {
            Text("Split between")
        } footer: {
            if participants.count > GroupsV2Policy.maxTabSplitParticipants {
                Text(
                    "Select up to \(GroupsV2Policy.maxTabSplitParticipants) people (\(selectedParticipants.count) selected)."
                )
            }
        }
    }

    @ViewBuilder private var customModeSection: some View {
        Section {
            ForEach(participants) { person in
                HStack {
                    Text(person.isSelf ? String(localized: "You") : person.displayName)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    TextField(
                        "0.00",
                        text: Binding(
                            get: { customAmountTexts[person.id] ?? "" },
                            set: { customAmountTexts[person.id] = $0 }
                        )
                    )
                    .keyboardType(.decimalPad)
                    .multilineTextAlignment(.trailing)
                    .frame(width: 110)
                }
            }
        } header: {
            Text("Amount per person")
        } footer: {
            Text("Total: \(TabSplitCurrency.format(minor: computedTotalMinor, currency: currency))")
        }
    }

    @ViewBuilder private var receiptModeSection: some View {
        Section {
            Button {
                showReceiptPicker = true
            } label: {
                HStack {
                    if scanningReceipt {
                        ProgressView().controlSize(.small)
                    } else {
                        Image(systemName: "doc.text.viewfinder")
                            .foregroundStyle(VipiDesign.highlight)
                    }
                    Text(scanningReceipt ? "Scanning receipt on device…" : "Scan receipt photo")
                        .foregroundStyle(VipiDesign.highlight)
                }
            }
            .disabled(scanningReceipt)
            .accessibilityIdentifier("tabsplit-scan-receipt")

            ForEach(receiptItems) { item in
                VStack(alignment: .leading, spacing: 6) {
                    HStack {
                        Text(item.label)
                            .font(.subheadline.weight(.medium))
                        Spacer()
                        Text(TabSplitCurrency.format(minor: item.amountMinor, currency: currency))
                            .font(.subheadline.weight(.semibold))
                            .monospacedDigit()
                    }
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 6) {
                            ForEach(participants) { person in
                                let key = person.id.uuidString.lowercased()
                                let claimed = claimsByItemID[item.id]?.contains(key) == true
                                Button {
                                    var set = claimsByItemID[item.id] ?? []
                                    if claimed { set.remove(key) } else { set.insert(key) }
                                    claimsByItemID[item.id] = set
                                } label: {
                                    Text(person.isSelf ? String(localized: "You") : person.displayName)
                                        .font(.caption.weight(.medium))
                                        .padding(.horizontal, 10)
                                        .padding(.vertical, 4)
                                        .foregroundStyle(claimed ? VipiDesign.onHighlight : VipiDesign.ink)
                                        .background(
                                            claimed ? VipiDesign.highlight : VipiDesign.subdued,
                                            in: Capsule()
                                        )
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }
                }
                .padding(.vertical, 2)
            }
            .onDelete { offsets in
                for idx in offsets {
                    claimsByItemID.removeValue(forKey: receiptItems[idx].id)
                }
                receiptItems.remove(atOffsets: offsets)
            }

            HStack(spacing: 8) {
                TextField("Item", text: $newItemLabel)
                TextField("Price", text: $newItemPrice)
                    .keyboardType(.decimalPad)
                    .multilineTextAlignment(.trailing)
                    .frame(width: 76)
                Button("Add") {
                    guard let minor = TabSplitCurrency.parseUserAmount(newItemPrice, currency: currency), minor > 0
                    else { return }
                    let label = newItemLabel.trimmingCharacters(in: .whitespacesAndNewlines)
                    let item = ReceiptLineItem(label: label.isEmpty ? "Item" : label, amountMinor: minor)
                    receiptItems.append(item)
                    claimsByItemID[item.id] = Set(participants.map { $0.id.uuidString.lowercased() })
                    newItemLabel = ""
                    newItemPrice = ""
                }
                .disabled(TabSplitCurrency.parseUserAmount(newItemPrice, currency: currency) == nil)
            }
        } header: {
            Text("Receipt items")
        }

        Section("Tax & tip (split proportionally)") {
            HStack {
                Text("Tax")
                Spacer()
                TextField("0.00", text: $taxText)
                    .keyboardType(.decimalPad)
                    .multilineTextAlignment(.trailing)
                    .frame(width: 110)
            }
            HStack {
                Text("Tip")
                Spacer()
                TextField("0.00", text: $tipText)
                    .keyboardType(.decimalPad)
                    .multilineTextAlignment(.trailing)
                    .frame(width: 110)
            }
        }
    }

    @ViewBuilder private var creditorHandleSection: some View {
        Section {
            if !savedCreditorRails.isEmpty {
                ForEach(savedCreditorRails) { rail in
                    HStack {
                        Text(rail.kind.displayName)
                        Spacer()
                        Text(verbatim: rail.handle)
                            .font(.caption)
                            .foregroundStyle(VipiDesign.secondary)
                    }
                }
            } else {
                Toggle("Include a payment handle for this split", isOn: $showAdHocHandle)
                if showAdHocHandle {
                    Picker("Service", selection: $adHocKind) {
                        ForEach(PaymentRailKind.allCases) { kind in
                            Text(kind.displayName).tag(kind)
                        }
                    }
                    TextField(adHocKind.handlePlaceholder, text: $adHocHandle)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                }
            }
        } header: {
            Text("Payment link in DM requests")
        } footer: {
            Text(
                savedCreditorRails.isEmpty
                    ? "Optional — configure saved handles anytime in Settings → Payment handles."
                    : "Sent end-to-end encrypted inside each participant’s 1:1 payment request."
            )
        }
    }

    private func scanReceiptMedia(_ media: ChosenMedia) async {
        defer { media.discard() }
        scanningReceipt = true
        defer { scanningReceipt = false }
        guard
            let source = CGImageSourceCreateWithURL(
                media.url as CFURL, [kCGImageSourceShouldCache: false] as CFDictionary),
            let cgImage = AttachmentRepository.decodeSafeThumbnail(source: source, maxPixelSize: 2048)
        else {
            errorNotice = String(localized: "Couldn’t open that receipt image.")
            return
        }
        let snapshot = await LocalPhotoVision.shared.recognizeSceneText(
            in: cgImage,
            attachmentID: "receipt-\(UUID().uuidString.lowercased())",
            practiceLanguage: "en",
            nativeLanguage: "en"
        )
        let parsed = ReceiptLayoutParser.parse(lines: snapshot.lines, fallbackCurrency: currency)
        if parsed.items.isEmpty {
            errorNotice = String(localized: "No line items detected on that photo. You can add items manually.")
            return
        }
        errorNotice = nil
        currency = parsed.currency
        receiptItems = parsed.items
        let allKeys = Set(participants.map { $0.id.uuidString.lowercased() })
        var nextClaims: [String: Set<String>] = [:]
        for item in parsed.items {
            nextClaims[item.id] = allKeys
        }
        claimsByItemID = nextClaims
        taxText =
            parsed.taxMinor > 0 ? TabSplitCurrency.decimalString(minor: parsed.taxMinor, currency: parsed.currency) : ""
        tipText =
            parsed.tipMinor > 0 ? TabSplitCurrency.decimalString(minor: parsed.tipMinor, currency: parsed.currency) : ""
        if title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            title = String(localized: "Receipt split")
        }
    }

    private func submitSplit() async {
        guard let selfID, canSubmit else { return }
        busy = true
        errorNotice = nil
        defer { busy = false }

        let splitID = UUID()
        let finalTitle =
            title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            ? String(localized: "Tab split")
            : title.trimmingCharacters(in: .whitespacesAndNewlines)
        let shares = computedShares
        let total = computedTotalMinor
        let rails = effectiveCreditorRails
        let nowMs = chat.now

        let createPayload = TabSplitCollabCodec.makeCreatePayload(
            splitID: splitID,
            groupID: group?.id,
            title: finalTitle,
            currency: currency,
            totalMinor: total,
            creditorID: selfID,
            mode: mode,
            sharesMinor: shares,
            creditorRails: rails,
            receiptItems: mode == .receipt ? receiptItems : [],
            nowMs: nowMs
        )
        let summaryText = TabSplitCollabCodec.fallbackSummaryText(
            title: finalTitle,
            totalMinor: total,
            currency: currency,
            debtorCount: nonCreditorDebtorCount
        )

        // 1. Post the Tab Split Summary Card (`collab_obj`) into the current conversation.
        if let group, let groupsSession = chat.groups {
            let sent = await groupsSession.send(group, text: summaryText, collabObj: createPayload)
            guard sent else {
                errorNotice = groupsSession.notice ?? String(localized: "Couldn’t post split to group.")
                return
            }
        } else if let directPeer {
            do {
                _ = try chat.send(summaryText, peer: directPeer, collabObj: createPayload)
            } catch {
                errorNotice = ChatSession.explanation(error)
                return
            }
        }

        // 2. Auto-dispatch 1:1 E2EE Payment Request DM cards to each non-creditor participant.
        var sentDMCount = 0
        var skippedCount = 0
        for person in participants where !person.isSelf {
            let share = shares[person.id.uuidString.lowercased()] ?? 0
            guard share > 0 else { continue }
            guard !chat.blockedPeers.contains(person.id), !chat.changedIdentities.contains(person.id) else {
                skippedCount += 1
                continue
            }
            let dmPayload = PaymentRequestPayload(
                splitID: splitID.uuidString.lowercased(),
                groupID: group?.id.uuidString.lowercased(),
                title: finalTitle,
                amountMinor: share,
                currency: currency,
                memo: finalTitle,
                creditorID: selfID.uuidString.lowercased(),
                creditorRails: rails
            )
            if let _ = try? chat.send(dmPayload.fallbackText(), peer: person.id, paymentRequest: dmPayload) {
                sentDMCount += 1
            } else {
                skippedCount += 1
            }
        }

        Task { await chat.synchronize() }
        let toast =
            skippedCount > 0
            ? String(localized: "Split posted · Sent \(sentDMCount) payment request(s), \(skippedCount) skipped")
            : String(localized: "Split posted · Sent \(sentDMCount) payment request(s)")
        onCompleted(toast)
        dismiss()
    }
}
