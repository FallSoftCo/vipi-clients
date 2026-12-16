import SwiftUI
import VipiCore

extension ChatMediaDrawerModel {
    var displayedPlans: [CollabPlanDrawerItem] {
        guard isSearching else { return planItems }
        return CollabPlansDrawerProjector.filter(planItems, query: searchQuery)
    }

    func reloadPlans(nowMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000)) {
        let objects = VipiCollabStore.list(vault, ref: ref)
        planItems = CollabPlansDrawerProjector.project(objects: objects, nowMs: nowMs)
    }

    func selectPlans() {
        showingPlans = true
        showingSaved = false
        selectedBucket = nil
        reloadPlans()
    }
}

/// Renders the `"Plans"` surface inside `ChatMediaDrawerView`, listing all active Trips,
/// Checklists, Availability Finders, Tab Splits, and Decisions with 1-tap interactive open.
struct DrawerPlansSection: View {
    let items: [CollabPlanDrawerItem]
    let isSearching: Bool
    let searchQuery: String
    let collabContext: CollabConversationContext?
    let onReload: () -> Void

    @State private var selectedPlan: CollabPlanDrawerItem?

    var body: some View {
        Group {
            if items.isEmpty {
                VStack(spacing: 10) {
                    Image(systemName: isSearching ? "magnifyingglass" : "calendar.badge.checkmark")
                        .font(.title2)
                        .foregroundStyle(VipiDesign.secondary)
                    if isSearching {
                        Text("No plans match “\(searchQuery.trimmingCharacters(in: .whitespacesAndNewlines))”")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(VipiDesign.ink)
                            .multilineTextAlignment(.center)
                    } else {
                        Text("No active plans yet")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(VipiDesign.ink)
                        Text(
                            "Trips, shared lists, availability polls, tab splits, and pinned decisions appear here privately on your device."
                        )
                        .font(.footnote)
                        .foregroundStyle(VipiDesign.secondary)
                        .multilineTextAlignment(.center)
                    }
                }
                .padding(.horizontal, 24)
                .padding(.vertical, 48)
                .frame(maxWidth: .infinity)
                .accessibilityIdentifier("drawer-plans-empty")
            } else {
                ForEach(items) { item in
                    DrawerPlanCard(item: item) {
                        if collabContext != nil {
                            selectedPlan = item
                        }
                    }
                }
            }
        }
        .sheet(
            item: $selectedPlan,
            onDismiss: {
                onReload()
            }
        ) { plan in
            if let context = collabContext {
                switch plan.kind {
                case .trip:
                    TripPlannerSheet(context: context, tripID: plan.id)
                case .checklist:
                    SharedChecklistSheet(context: context, checklistID: plan.id)
                case .availability:
                    AvailabilityFinderSheet(context: context, availabilityID: plan.id)
                case .decision:
                    DecisionDetailSheet(context: context, decisionID: plan.id)
                case .tabSplit:
                    DrawerTabSplitDetailSheet(context: context, splitID: plan.id)
                }
            }
        }
    }
}

private struct DrawerPlanCard: View {
    let item: CollabPlanDrawerItem
    let onOpen: () -> Void

    var body: some View {
        Button(action: onOpen) {
            HStack(alignment: .center, spacing: 12) {
                Image(systemName: item.symbolName)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VipiDesign.accent)
                    .frame(width: 36, height: 36)
                    .background(VipiDesign.subdued, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                    .accessibilityHidden(true)

                VStack(alignment: .leading, spacing: 3) {
                    HStack(spacing: 6) {
                        Text(item.title)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(VipiDesign.ink)
                            .lineLimit(1)
                        Spacer(minLength: 4)
                        let badgeText =
                            item.kind == .trip
                            ? TripDateRangeFormatter.formatDateRangeString(item.badge)
                            : item.badge
                        Text(badgeText)
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(VipiDesign.accent)
                            .lineLimit(1)
                            .fixedSize(horizontal: true, vertical: false)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background(VipiDesign.subdued, in: Capsule())
                    }
                    Text(item.subtitle)
                        .font(.caption)
                        .foregroundStyle(VipiDesign.secondary)
                        .lineLimit(2)
                        .multilineTextAlignment(.leading)
                }
                .frame(maxWidth: .infinity, alignment: .leading)

                Image(systemName: "chevron.forward")
                    .font(.caption2.weight(.semibold))
                    .foregroundStyle(VipiDesign.secondary)
                    .accessibilityHidden(true)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 12)
            .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
            )
            .contentShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("drawer-plan-card-\(item.kind.rawValue)-\(item.id)")
    }
}

/// Interactive detail sheet for opening a `tab_split` directly from the `"Plans"` drawer surface.
private struct DrawerTabSplitDetailSheet: View {
    let context: CollabConversationContext
    let splitID: String

    @Environment(\.dismiss) private var dismiss

    private var liveObject: VipiCollabObject? {
        context.loadObject(splitID)
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                if let obj = liveObject {
                    TabSplitSummaryCard(
                        vault: context.vault,
                        ref: context.ref,
                        initialPayload: obj.toSnapshotPayload(),
                        accountID: context.accountID,
                        outgoing: true,
                        revision: context.revision,
                        nameForID: context.nameForID,
                        onCreditorConfirmPaid: { splitID, debtorID, groupID in
                            sendConfirmPaid(splitID: splitID, debtorID: debtorID, groupID: groupID, lastHlc: obj.hlc)
                        },
                        onDebtorMarkSent: { splitID, railKind, groupID in
                            sendMarkSent(splitID: splitID, railKind: railKind, groupID: groupID, lastHlc: obj.hlc)
                        }
                    )
                    .frame(maxWidth: .infinity)
                    .padding(16)
                } else {
                    ContentUnavailableView(
                        "Tab split unavailable",
                        systemImage: "divide.circle",
                        description: Text("This tab split couldn’t be loaded from encrypted storage.")
                    )
                }
            }
            .background(VipiDesign.canvas)
            .navigationTitle("Tab split")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
            }
        }
        .presentationDetents([.medium, .large])
    }

    private func sendConfirmPaid(splitID: String, debtorID: String, groupID: String?, lastHlc: String?) {
        let patch = TabSplitCollabCodec.makeCreditorConfirmPaidPatch(
            splitID: splitID,
            groupID: groupID,
            creditorID: context.accountID,
            debtorID: debtorID,
            lastHlc: lastHlc,
            nowMs: context.nowMs
        )
        Task { @MainActor in
            let ok = await context.sendCollab(text: "Confirmed payment received", payload: patch, silent: true)
            if ok { context.onToast(String(localized: "Payment confirmed")) }
        }
    }

    private func sendMarkSent(splitID: String, railKind: String?, groupID: String?, lastHlc: String?) {
        let patch = TabSplitCollabCodec.makeDebtorMarkSentPatch(
            splitID: splitID,
            groupID: groupID,
            debtorID: context.accountID,
            railKind: railKind,
            lastHlc: lastHlc,
            nowMs: context.nowMs
        )
        Task { @MainActor in
            let ok = await context.sendCollab(text: "Marked payment sent", payload: patch, silent: true)
            if ok { context.onToast(String(localized: "Marked as sent")) }
        }
    }
}
