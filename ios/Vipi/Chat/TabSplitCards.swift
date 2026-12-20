import SwiftUI
import UIKit
import VipiCore

/// Group & 1:1 Tab Split Summary Card backed by live `VipiCollabStore` CRDT state.
/// Shows calm aggregate progress by default (`"1 of 3 settled"`) with expandable per-person controls.
struct TabSplitSummaryCard: View {
    let vault: MessageVault?
    let ref: ConversationRef
    let initialPayload: VipiCollabPayload
    let accountID: UUID
    let outgoing: Bool
    let revision: Int
    let nameForID: (UUID) -> String
    let onCreditorConfirmPaid: (String, String, String?) -> Void
    let onDebtorMarkSent: (String, String?, String?) -> Void

    @State private var expanded = false

    private var liveObject: VipiCollabObject? {
        _ = revision
        guard let vault else { return nil }
        guard VipiCollabStore.canReadScope(vault, ref: ref) else { return nil }
        return VipiCollabStore.load(vault, ref: ref, objectID: initialPayload.id)
    }

    private var model: TabSplitViewModel? {
        liveObject.flatMap(TabSplitCollabCodec.parseState(from:))
    }

    var body: some View {
        if let vm = model {
            let isCreditor = vm.creditorID == accountID.uuidString.lowercased()
            let selfKey = accountID.uuidString.lowercased()
            let myShare = vm.sharesMinor[selfKey] ?? 0
            let myStatus = vm.statusByParticipant[selfKey] ?? .unpaid
            let progress = vm.totalDebtorCount > 0 ? Double(vm.settledDebtorCount) / Double(vm.totalDebtorCount) : 1.0

            VStack(alignment: .leading, spacing: 10) {
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    Image(systemName: "divide.circle.fill")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(VipiDesign.highlight)
                        .accessibilityHidden(true)
                    Text(vm.title)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(VipiDesign.ink)
                        .lineLimit(2)
                    Spacer(minLength: 8)
                    Text(TabSplitCurrency.format(minor: vm.totalMinor, currency: vm.currency))
                        .font(.subheadline.weight(.bold))
                        .monospacedDigit()
                        .foregroundStyle(VipiDesign.ink)
                }

                VStack(alignment: .leading, spacing: 4) {
                    ProgressView(value: progress)
                        .tint(VipiDesign.highlight)
                    HStack {
                        Text(vm.progressSummary)
                            .font(.caption.weight(.medium))
                            .foregroundStyle(VipiDesign.secondary)
                        Spacer(minLength: 4)
                        if !isCreditor && myShare > 0 {
                            Text("Your share: \(TabSplitCurrency.format(minor: myShare, currency: vm.currency))")
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(VipiDesign.ink)
                        }
                    }
                }

                if !isCreditor && myShare > 0 && myStatus == .unpaid {
                    Button {
                        onDebtorMarkSent(vm.splitID, nil, vm.groupID)
                    } label: {
                        Text("Mark sent")
                            .font(.caption.weight(.semibold))
                            .frame(maxWidth: .infinity, minHeight: 34)
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(VipiDesign.highlight)
                    .foregroundStyle(VipiDesign.onHighlight)
                    .accessibilityIdentifier("tabsplit-summary-marksent-" + vm.splitID)
                }

                Button {
                    expanded.toggle()
                } label: {
                    HStack(spacing: 4) {
                        Text(expanded ? "Hide details" : "Show details")
                            .font(.caption.weight(.semibold))
                        Image(systemName: expanded ? "chevron.up" : "chevron.down")
                            .font(.caption2.weight(.semibold))
                    }
                    .foregroundStyle(VipiDesign.highlight)
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("tabsplit-summary-toggle-" + vm.splitID)

                if expanded {
                    Divider()
                    VStack(alignment: .leading, spacing: 8) {
                        ForEach(vm.debtorIDs, id: \.self) { debtorKey in
                            let share = vm.sharesMinor[debtorKey] ?? 0
                            let status = vm.statusByParticipant[debtorKey] ?? .unpaid
                            let personName =
                                UUID(uuidString: debtorKey).map(nameForID) ?? String(localized: "Participant")
                            HStack(spacing: 8) {
                                VStack(alignment: .leading, spacing: 1) {
                                    Text(personName)
                                        .font(.caption.weight(.medium))
                                        .foregroundStyle(VipiDesign.ink)
                                    Text(statusLabel(status))
                                        .font(.caption2)
                                        .foregroundStyle(
                                            status == .confirmed ? VipiDesign.highlight : VipiDesign.secondary)
                                }
                                Spacer(minLength: 4)
                                Text(TabSplitCurrency.format(minor: share, currency: vm.currency))
                                    .font(.caption.weight(.semibold))
                                    .monospacedDigit()
                                    .foregroundStyle(VipiDesign.ink)
                                if isCreditor && status != .confirmed {
                                    Button(status == .claimedPaid ? "Confirm paid" : "Mark paid") {
                                        onCreditorConfirmPaid(vm.splitID, debtorKey, vm.groupID)
                                    }
                                    .font(.caption2.weight(.semibold))
                                    .buttonStyle(.borderedProminent)
                                    .tint(VipiDesign.highlight)
                                    .foregroundStyle(VipiDesign.onHighlight)
                                    .accessibilityIdentifier("tabsplit-confirm-\(debtorKey)")
                                }
                            }
                        }
                    }
                }
            }
            .padding(12)
            .frame(maxWidth: 320, alignment: .leading)
            .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 14, style: .continuous)
                    .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
            )
            .accessibilityElement(children: .contain)
            .accessibilityIdentifier("tabsplit-summary-card-" + vm.splitID)
        }
    }

    private func statusLabel(_ status: TabSplitSettlementStatus) -> String {
        switch status {
        case .unpaid: return String(localized: "Unpaid")
        case .claimedPaid: return String(localized: "Marked sent")
        case .confirmed: return String(localized: "Settled ✓")
        }
    }
}

/// 1:1 E2EE Payment Request DM Card featuring smart rail intersection, local deep-link synthesis,
/// copy-only PII rail instructions, bidirectional settlement, and hard Identity-Change Safety Lock.
struct PaymentRequestDMCard: View {
    let request: PaymentRequestPayload
    let outgoing: Bool
    let peer: UUID
    let peerName: String
    let accountID: UUID
    let vault: MessageVault?
    let identityChangeLocked: Bool
    let revision: Int
    let onVerifyIdentity: () -> Void
    let onMarkSent: (String?) -> Void
    let onConfirmPaid: () -> Void

    @Environment(\.openURL) private var openURL
    @State private var selectedRailIndex = 0
    @State private var copiedNotice = false
    @State private var launchedPaymentApp = false

    private var isAuthorizedCreditor: Bool {
        PeerPaymentProfileStore.isAuthorizedPaymentRequest(
            request, outgoing: outgoing, peer: peer, accountID: accountID)
    }

    static func resolveLiveStatus(
        request: PaymentRequestPayload,
        outgoing: Bool,
        peer: UUID,
        accountID: UUID,
        vault: MessageVault?
    ) -> TabSplitSettlementStatus {
        guard
            PeerPaymentProfileStore.isAuthorizedPaymentRequest(
                request, outgoing: outgoing, peer: peer, accountID: accountID),
            let vault
        else { return .unpaid }
        let expectedCreditor = outgoing ? accountID : peer
        let debtorKey = outgoing ? peer.uuidString.lowercased() : accountID.uuidString.lowercased()
        let groupUUID = request.groupID.flatMap(UUID.init)
        guard
            let obj = VipiCollabStore.loadTabSplit(
                vault,
                primaryRef: .direct(peer),
                groupID: groupUUID,
                splitID: request.splitID
            ),
            let vm = TabSplitCollabCodec.parseState(from: obj),
            UUID(uuidString: vm.creditorID) == expectedCreditor,
            vm.currency == request.currency,
            vm.sharesMinor[debtorKey] == request.amountMinor
        else { return .unpaid }
        return vm.statusByParticipant[debtorKey] ?? .unpaid
    }

    private var liveStatus: TabSplitSettlementStatus {
        _ = revision
        return Self.resolveLiveStatus(
            request: request, outgoing: outgoing, peer: peer, accountID: accountID, vault: vault)
    }

    private var prioritizedRails: [PaymentRail] {
        let ownRails = PeerPaymentProfileStore.loadOwn(in: vault).rails
        return PaymentDeepLinkBuilder.prioritizedRails(
            creditorRails: request.creditorRails,
            debtorRails: ownRails,
            currency: request.currency
        )
    }

    private var activeRail: PaymentRail? {
        guard !prioritizedRails.isEmpty else { return nil }
        let clamped = min(selectedRailIndex, prioritizedRails.count - 1)
        return prioritizedRails[clamped]
    }

    private var formattedAmount: String {
        TabSplitCurrency.format(minor: request.amountMinor, currency: request.currency)
    }

    var body: some View {
        if isAuthorizedCreditor {
            VStack(alignment: .leading, spacing: 10) {
                HStack(alignment: .top, spacing: 8) {
                    Image(systemName: liveStatus == .confirmed ? "checkmark.seal.fill" : "creditcard.fill")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(VipiDesign.highlight)
                        .accessibilityHidden(true)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(request.title)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(VipiDesign.ink)
                            .lineLimit(2)
                        Text(
                            outgoing
                                ? String(localized: "Requested from \(peerName)")
                                : String(localized: "Payment request from \(peerName)")
                        )
                        .font(.caption)
                        .foregroundStyle(VipiDesign.secondary)
                    }
                    Spacer(minLength: 6)
                    Text(formattedAmount)
                        .font(.headline.weight(.bold))
                        .monospacedDigit()
                        .foregroundStyle(VipiDesign.ink)
                }

                if !request.memo.isEmpty && request.memo != request.title {
                    Text(request.memo)
                        .font(.caption)
                        .foregroundStyle(VipiDesign.secondary)
                        .lineLimit(2)
                }

                if liveStatus == .confirmed {
                    Label("Settled", systemImage: "checkmark.circle.fill")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(VipiDesign.highlight)
                        .accessibilityIdentifier("payment-card-settled-" + request.splitID)
                } else if outgoing {
                    creditorControls
                } else if identityChangeLocked {
                    identityLockedWarning
                } else {
                    debtorControls
                }
            }
            .padding(12)
            .frame(maxWidth: 320, alignment: .leading)
            .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 14, style: .continuous)
                    .strokeBorder(
                        identityChangeLocked && !outgoing
                            ? VipiDesign.destructive.opacity(0.6) : VipiDesign.bubbleBorder,
                        lineWidth: identityChangeLocked && !outgoing ? 1.25 : 0.75
                    )
            )
            .accessibilityElement(children: .contain)
            .accessibilityIdentifier("payment-request-card-" + request.splitID)
        }
    }

    private var identityLockedWarning: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .top, spacing: 8) {
                Image(systemName: "lock.trianglebadge.exclamationmark")
                    .foregroundStyle(VipiDesign.destructiveText)
                    .accessibilityLabel("Security number changed")
                Text(
                    "\(peerName)’s security number changed. Verify their encryption keys before sending money."
                )
                .font(.caption.weight(.medium))
                .foregroundStyle(VipiDesign.ink)
                .fixedSize(horizontal: false, vertical: true)
            }
            Button {
                onVerifyIdentity()
            } label: {
                Label("Verify encryption", systemImage: "lock.shield")
                    .font(.caption.weight(.semibold))
                    .frame(maxWidth: .infinity, minHeight: 36)
            }
            .buttonStyle(.borderedProminent)
            .tint(VipiDesign.destructive)
            .foregroundStyle(VipiDesign.onHighlight)
            .accessibilityIdentifier("payment-identity-lock-verify-" + request.splitID)
        }
        .padding(10)
        .background(VipiDesign.destructive.opacity(0.08), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
        .accessibilityIdentifier("payment-identity-locked-" + request.splitID)
    }

    @ViewBuilder private var debtorControls: some View {
        if liveStatus == .claimedPaid {
            Label("Marked sent · Waiting for \(peerName) to confirm", systemImage: "clock")
                .font(.caption.weight(.medium))
                .foregroundStyle(VipiDesign.secondary)
        } else {
            if let rail = activeRail,
                let action = PaymentDeepLinkBuilder.buildAction(
                    rail: rail,
                    amountMinor: request.amountMinor,
                    currency: request.currency,
                    memo: request.memo
                )
            {
                if action.isCopyOnly {
                    VStack(alignment: .leading, spacing: 6) {
                        Text(action.instructionSummary)
                            .font(.caption)
                            .foregroundStyle(VipiDesign.secondary)
                            .fixedSize(horizontal: false, vertical: true)
                        Button {
                            UIPasteboard.general.string = action.copyText
                            copiedNotice = true
                            launchedPaymentApp = true
                        } label: {
                            Label(
                                copiedNotice
                                    ? String(localized: "Copied \(rail.kind.displayName) handle")
                                    : String(localized: "Copy \(rail.kind.displayName) handle"),
                                systemImage: copiedNotice ? "checkmark" : "doc.on.doc"
                            )
                            .font(.caption.weight(.semibold))
                            .frame(maxWidth: .infinity, minHeight: 38)
                        }
                        .buttonStyle(.borderedProminent)
                        .tint(VipiDesign.highlight)
                        .foregroundStyle(VipiDesign.onHighlight)
                        .accessibilityIdentifier("payment-copy-handle-" + request.splitID)
                    }
                } else if let url = action.url {
                    Button {
                        launchedPaymentApp = true
                        openURL(url) { accepted in
                            if !accepted, let fallback = action.fallbackWebURL {
                                openURL(fallback)
                            }
                        }
                    } label: {
                        Label(
                            "Pay \(formattedAmount) on \(rail.kind.displayName)", systemImage: "arrow.up.right.square"
                        )
                        .font(.caption.weight(.semibold))
                        .frame(maxWidth: .infinity, minHeight: 38)
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(VipiDesign.highlight)
                    .foregroundStyle(VipiDesign.onHighlight)
                    .accessibilityIdentifier("payment-pay-button-" + request.splitID)
                }

                if prioritizedRails.count > 1 {
                    Menu("Other payment ways") {
                        ForEach(Array(prioritizedRails.enumerated()), id: \.offset) { idx, candidate in
                            Button(candidate.kind.displayName) {
                                selectedRailIndex = idx
                                copiedNotice = false
                            }
                        }
                    }
                    .font(.caption.weight(.medium))
                    .foregroundStyle(VipiDesign.highlight)
                }
            } else {
                Text("Pay \(peerName) in person or via bank transfer.")
                    .font(.caption)
                    .foregroundStyle(VipiDesign.secondary)
            }

            Button {
                onMarkSent(activeRail?.kind.rawValue)
            } label: {
                Text(launchedPaymentApp ? "Yes, mark sent" : "Mark sent")
                    .font(.caption.weight(.semibold))
                    .frame(maxWidth: .infinity, minHeight: 34)
            }
            .buttonStyle(.bordered)
            .tint(VipiDesign.highlight)
            .accessibilityIdentifier("payment-mark-sent-" + request.splitID)
        }
    }

    @ViewBuilder private var creditorControls: some View {
        if liveStatus == .claimedPaid {
            VStack(alignment: .leading, spacing: 6) {
                Text("\(peerName) marked \(formattedAmount) sent")
                    .font(.caption.weight(.medium))
                    .foregroundStyle(VipiDesign.ink)
                Button {
                    onConfirmPaid()
                } label: {
                    Label("Confirm paid", systemImage: "checkmark.circle.fill")
                        .font(.caption.weight(.semibold))
                        .frame(maxWidth: .infinity, minHeight: 36)
                }
                .buttonStyle(.borderedProminent)
                .tint(VipiDesign.highlight)
                .foregroundStyle(VipiDesign.onHighlight)
                .accessibilityIdentifier("payment-confirm-paid-" + request.splitID)
            }
        } else {
            HStack {
                Text("Waiting for payment")
                    .font(.caption)
                    .foregroundStyle(VipiDesign.secondary)
                Spacer(minLength: 4)
                Button("Mark paid") {
                    onConfirmPaid()
                }
                .font(.caption.weight(.semibold))
                .buttonStyle(.bordered)
                .tint(VipiDesign.highlight)
                .accessibilityIdentifier("payment-mark-paid-" + request.splitID)
            }
        }
    }
}

/// Quiet Guava pill surfaced inside `FullScreenPhotoViewer` when Wave 5B-2 OCR detects a receipt
/// (`>= 2` prices + subtotal/tax/tip/total anchor).
struct PhotoReceiptSplitPill: View {
    let receipt: ReceiptParseResult
    let onSplit: () -> Void
    let onDismiss: () -> Void

    var body: some View {
        HStack(spacing: 8) {
            Button(action: onSplit) {
                HStack(spacing: 6) {
                    Image(systemName: "divide.circle.fill")
                        .font(.subheadline.weight(.semibold))
                    Text("Split receipt?")
                        .font(.subheadline.weight(.semibold))
                    if receipt.effectiveTotalMinor > 0 {
                        Text(TabSplitCurrency.format(minor: receipt.effectiveTotalMinor, currency: receipt.currency))
                            .font(.caption.weight(.bold))
                            .monospacedDigit()
                            .padding(.horizontal, 7)
                            .padding(.vertical, 2)
                            .background(Color.white.opacity(0.22), in: Capsule())
                    }
                }
                .foregroundStyle(VipiDesign.onHighlight)
                .padding(.leading, 14)
                .padding(.trailing, 8)
                .frame(minHeight: 44)
            }
            .buttonStyle(VipiPressStyle())
            .accessibilityIdentifier("photo-split-receipt-pill")

            Button(action: onDismiss) {
                Image(systemName: "xmark")
                    .font(.caption.weight(.bold))
                    .foregroundStyle(VipiDesign.onHighlight.opacity(0.85))
                    .frame(minWidth: 44, minHeight: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Dismiss receipt split suggestion")
        }
        .padding(.trailing, 4)
        .background(VipiDesign.highlight, in: Capsule())
        .shadow(color: .black.opacity(0.32), radius: 10, y: 4)
    }
}
