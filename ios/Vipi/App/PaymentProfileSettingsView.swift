import SwiftUI
import VipiCore

/// Entry row inside `SettingsView` navigating to E2EE Payment Handles settings.
struct PaymentProfileSettingsRow: View {
    let chat: ChatSession

    private var record: OwnPaymentProfileRecord {
        chat.ownPaymentProfile()
    }

    var body: some View {
        NavigationLink {
            PaymentProfileSettingsView(chat: chat)
        } label: {
            LabeledContent("Payment handles") {
                Text(summaryText)
                    .foregroundStyle(VipiDesign.secondary)
            }
        }
        .accessibilityIdentifier("settings-payment-handles")
    }

    private var summaryText: String {
        if record.rails.isEmpty {
            return record.scope.localizedTitle
        }
        return "\(record.scope.localizedTitle) · \(record.rails.count)"
    }
}

/// Settings → Payment Handles: configures zero-knowledge E2EE payment rails, default currency,
/// and 3-tier visibility scope (`.off`, `.onSplitOnly`, `.trustedContacts`).
struct PaymentProfileSettingsView: View {
    let chat: ChatSession

    @State private var scope: PaymentProfileVisibilityScope = .off
    @State private var defaultCurrency = "USD"
    @State private var rails: [PaymentRail] = []
    @State private var confirmedPiiKinds: Set<PaymentRailKind> = []
    @State private var showAddSheet = false
    @State private var errorNotice: String?
    @State private var hasLoaded = false
    @State private var lastSavedCurrency = "USD"

    var body: some View {
        Form {
            Section {
                VipiBrandText(
                    "Your payment handles stay encrypted on this device and are shared end-to-end encrypted only according to your visibility setting. Vipi servers never see or index them.",
                    font: .footnote,
                    baseFontSize: 13,
                    foregroundColor: VipiDesign.secondary
                )
            }

            Section("Visibility") {
                ForEach(PaymentProfileVisibilityScope.allCases) { option in
                    Button {
                        scope = option
                        persist()
                    } label: {
                        HStack(alignment: .top, spacing: 12) {
                            Image(systemName: scope == option ? "checkmark.circle.fill" : "circle")
                                .foregroundStyle(scope == option ? VipiDesign.highlight : VipiDesign.secondary)
                                .padding(.top, 2)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(option.localizedTitle)
                                    .font(.body.weight(.medium))
                                    .foregroundStyle(VipiDesign.ink)
                                Text(option.localizedSubtitle)
                                    .font(.caption)
                                    .foregroundStyle(VipiDesign.secondary)
                            }
                            Spacer(minLength: 0)
                        }
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityIdentifier("payment-scope-" + option.rawValue)
                }
            }

            Section("Default currency") {
                Picker("Currency", selection: $defaultCurrency) {
                    ForEach(TabSplitCurrency.supportedCurrencies, id: \.self) { code in
                        Text(TabSplitCurrency.pickerLabel(for: code))
                            .tag(code)
                    }
                }
                .onChange(of: defaultCurrency) { _, next in
                    guard hasLoaded, next != lastSavedCurrency else { return }
                    persist()
                }
                .accessibilityIdentifier("payment-default-currency")
            }

            Section {
                if rails.isEmpty {
                    Text("No payment handles added yet.")
                        .font(.subheadline)
                        .foregroundStyle(VipiDesign.secondary)
                } else {
                    ForEach(rails) { rail in
                        HStack(spacing: 12) {
                            Image(systemName: rail.kind.systemImage)
                                .foregroundStyle(VipiDesign.highlight)
                                .frame(width: 24)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(rail.kind.displayName)
                                    .font(.body.weight(.medium))
                                    .foregroundStyle(VipiDesign.ink)
                                Text(verbatim: rail.handle)
                                    .font(.caption)
                                    .foregroundStyle(VipiDesign.secondary)
                            }
                            Spacer(minLength: 8)
                            Text(rail.currency)
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(VipiDesign.secondary)
                                .padding(.horizontal, 8)
                                .padding(.vertical, 3)
                                .background(VipiDesign.subdued, in: Capsule())
                        }
                    }
                    .onDelete(perform: deleteRails)
                }

                if rails.count < PeerPaymentProfile.maxRails {
                    Button {
                        showAddSheet = true
                    } label: {
                        Label("Add payment handle", systemImage: "plus.circle.fill")
                            .foregroundStyle(VipiDesign.highlight)
                    }
                    .accessibilityIdentifier("payment-add-rail")
                }

                if !rails.isEmpty {
                    Button("Clear all handles", role: .destructive) {
                        rails = []
                        persist()
                    }
                    .accessibilityIdentifier("payment-clear-rails")
                }
            } header: {
                Text("Saved handles")
            } footer: {
                Text(
                    "Clearing handles or turning visibility off removes cached handles from trusted contacts on your next message."
                )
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
        .navigationTitle("Payment handles")
        .navigationBarTitleDisplayMode(.inline)
        .onAppear(perform: load)
        .sheet(isPresented: $showAddSheet) {
            AddPaymentRailSheet(defaultCurrency: defaultCurrency) { newRail, piiConfirmed in
                if piiConfirmed { confirmedPiiKinds.insert(newRail.kind) }
                if !rails.contains(where: { $0.kind == newRail.kind && $0.handle == newRail.handle }) {
                    rails.append(newRail)
                    if scope == .off {
                        scope = .onSplitOnly
                    }
                    persist()
                }
            }
        }
    }

    private func load() {
        let current = chat.ownPaymentProfile()
        scope = current.scope
        defaultCurrency = current.defaultCurrency
        lastSavedCurrency = current.defaultCurrency
        rails = current.rails
        confirmedPiiKinds = current.confirmedPiiRailKinds
        hasLoaded = true
    }

    private func deleteRails(at offsets: IndexSet) {
        rails.remove(atOffsets: offsets)
        persist()
    }

    private func persist() {
        guard let vault = chat.vault else { return }
        do {
            let saved = try PeerPaymentProfileStore.saveOwn(
                in: vault,
                scope: scope,
                defaultCurrency: defaultCurrency,
                rails: rails,
                confirmedPiiRailKinds: confirmedPiiKinds,
                now: chat.now
            )
            rails = saved.rails
            lastSavedCurrency = saved.defaultCurrency
            errorNotice = nil
            chat.revision += 1
        } catch {
            errorNotice = String(localized: "Couldn’t save payment handles. Check handle format and try again.")
        }
    }
}

private struct AddPaymentRailSheet: View {
    let defaultCurrency: String
    let onAdd: (PaymentRail, Bool) -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var kind: PaymentRailKind = .venmo
    @State private var handle = ""
    @State private var currency: String
    @State private var piiConfirmed = false

    init(defaultCurrency: String, onAdd: @escaping (PaymentRail, Bool) -> Void) {
        self.defaultCurrency = defaultCurrency
        self.onAdd = onAdd
        _currency = State(initialValue: defaultCurrency)
    }

    private var normalizedHandle: String? {
        PaymentHandleValidator.normalizeAndValidate(handle, kind: kind)
    }

    private var canSave: Bool {
        normalizedHandle != nil && (!kind.isCopyOnly || piiConfirmed)
    }

    var body: some View {
        NavigationStack {
            Form {
                Section("Payment service") {
                    Picker("Service", selection: $kind) {
                        ForEach(PaymentRailKind.allCases) { option in
                            Text(option.displayName).tag(option)
                        }
                    }
                    .onChange(of: kind) { _, next in
                        currency = next.defaultCurrency
                        piiConfirmed = false
                    }
                    .accessibilityIdentifier("add-rail-kind-picker")

                    Picker("Currency", selection: $currency) {
                        ForEach(TabSplitCurrency.supportedCurrencies, id: \.self) { code in
                            Text(code).tag(code)
                        }
                    }
                }

                Section {
                    TextField(kind.handlePlaceholder, text: $handle)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .accessibilityIdentifier("add-rail-handle-field")
                } header: {
                    Text("Handle")
                } footer: {
                    if !handle.isEmpty && normalizedHandle == nil {
                        Text(
                            "Enter only your plain handle (no links, spaces, or special characters)."
                        )
                        .foregroundStyle(VipiDesign.destructive)
                    } else if kind.isCopyOnly {
                        VipiBrandText(
                            verbatim: String(
                                localized:
                                    "Copy-only handle: recipients tap to copy your handle inside splits. Vipi never generates external links for \(kind.displayName)."
                            ),
                            font: .footnote,
                            baseFontSize: 13,
                            foregroundColor: VipiDesign.secondary
                        )
                    } else {
                        VipiBrandText(
                            "Vipi validates your handle locally and never transmits raw payment URLs.",
                            font: .footnote,
                            baseFontSize: 13,
                            foregroundColor: VipiDesign.secondary
                        )
                    }
                }

                if kind.isCopyOnly {
                    Section {
                        Toggle(
                            "Shared end-to-end encrypted only with people in my splits",
                            isOn: $piiConfirmed
                        )
                        .accessibilityIdentifier("add-rail-pii-confirm")
                    }
                }
            }
            .scrollContentBackground(.hidden)
            .background(VipiDesign.canvas)
            .navigationTitle("Add payment handle")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") {
                        guard let clean = normalizedHandle else { return }
                        let rail = PaymentRail(kind: kind, handle: clean, currency: currency, priority: 1)
                        onAdd(rail, piiConfirmed)
                        dismiss()
                    }
                    .disabled(!canSave)
                    .fontWeight(.semibold)
                    .accessibilityIdentifier("add-rail-save-button")
                }
            }
        }
        .presentationDetents([.medium, .large])
    }
}
