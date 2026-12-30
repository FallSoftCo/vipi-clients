import SwiftUI
import UIKit
import VipiCore

/// Subtle press scale feedback matching Vipi's warm tactile motion feel.
struct ShareExtensionPressStyle: ButtonStyle {
    var scale: CGFloat = 0.97

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed ? scale : 1.0)
            .opacity(configuration.isPressed ? 0.92 : 1.0)
            .animation(.easeOut(duration: 0.14), value: configuration.isPressed)
    }
}

/// Editorial brand monogram rendered purely in SwiftUI (zero asset-catalog dependency in extension).
struct ShareExtensionBrandMark: View {
    var size: CGFloat = 36

    var body: some View {
        ZStack {
            LinearGradient(
                colors: [
                    ShareExtensionPalette.color(fromHex: 0x944061),
                    ShareExtensionPalette.color(fromHex: 0x7B314E)
                ],
                startPoint: .topLeading,
                endPoint: .bottomTrailing
            )
            RadialGradient(
                colors: [Color.white.opacity(0.24), Color.clear],
                center: UnitPoint(x: 0.28, y: 0.22),
                startRadius: 0,
                endRadius: size * 0.75
            )
            Text(verbatim: "V")
                .font(.system(size: size * 0.56, weight: .bold, design: .serif))
                .foregroundStyle(ShareExtensionPalette.badgeInk)
        }
        .frame(width: size, height: size)
        .clipShape(RoundedRectangle(cornerRadius: size * 0.30, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: size * 0.30, style: .continuous)
                .strokeBorder(Color.white.opacity(0.22), lineWidth: 0.75)
        )
        .accessibilityHidden(true)
    }
}

/// Top editorial header featuring Vipi brand mark, privacy subtitle, and 44pt warm close button.
struct ShareExtensionHeader: View {
    let onCancel: () -> Void

    var body: some View {
        HStack(spacing: 12) {
            ShareExtensionBrandMark(size: 36)
            VStack(alignment: .leading, spacing: 2) {
                Text(
                    VipiWordmarkTypography.formatWithVipiWordmark(
                        String(localized: "Send with Vipi"),
                        baseFontSize: 17,
                        brandColor: ShareExtensionPalette.ink
                    )
                )
                .font(.system(.headline, design: .serif).weight(.semibold))
                .foregroundStyle(ShareExtensionPalette.ink)
                HStack(spacing: 4) {
                    Image(systemName: "lock.fill")
                        .font(.system(size: 9.5, weight: .semibold))
                        .foregroundStyle(ShareExtensionPalette.accent)
                    Text("End-to-end encrypted")
                        .font(.caption)
                        .foregroundStyle(ShareExtensionPalette.secondaryInk)
                }
            }
            Spacer(minLength: 8)
            Button(action: onCancel) {
                Image(systemName: "xmark")
                    .font(.system(size: 13, weight: .bold))
                    .foregroundStyle(ShareExtensionPalette.ink)
                    .frame(width: 34, height: 34)
                    .background(ShareExtensionPalette.surfaceMuted, in: Circle())
                    .overlay(Circle().strokeBorder(ShareExtensionPalette.separator, lineWidth: 0.75))
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(ShareExtensionPressStyle(scale: 0.92))
            .accessibilityLabel("Cancel")
        }
    }
}

/// Horizontal warm capsule chips for switching between available Smart Destinations.
struct ShareExtensionDestinationBar: View {
    let destinations: [ShareRouteDestination]
    let selected: ShareRouteDestination?
    let onSelect: (ShareRouteDestination) -> Void

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(destinations, id: \.self) { dest in
                    let isActive = selected == dest
                    Button {
                        onSelect(dest)
                    } label: {
                        HStack(spacing: 6) {
                            Image(systemName: ShareExtensionFormatters.destinationSymbol(dest))
                                .font(.caption.weight(.semibold))
                            Text(verbatim: ShareExtensionFormatters.destinationTitle(dest))
                                .font(.caption.weight(.semibold))
                        }
                        .foregroundStyle(
                            isActive ? ShareExtensionPalette.onAccent : ShareExtensionPalette.ink
                        )
                        .padding(.horizontal, 14)
                        .frame(minHeight: 44)
                        .background(
                            isActive ? ShareExtensionPalette.accent : ShareExtensionPalette.surface,
                            in: Capsule()
                        )
                        .overlay(
                            Capsule().strokeBorder(
                                isActive ? ShareExtensionPalette.accent : ShareExtensionPalette.separator,
                                lineWidth: 1
                            )
                        )
                    }
                    .buttonStyle(ShareExtensionPressStyle(scale: 0.96))
                    .accessibilityAddTraits(isActive ? [.isSelected] : [])
                }
            }
            .padding(.vertical, 1)
        }
    }
}

/// Warm bespoke 3-way etiquette pill bar replacing the generic iOS gray segmented control.
struct ShareExtensionEtiquetteBar: View {
    @Binding var selection: ShareEtiquetteMode
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    private let modes: [ShareEtiquetteMode] = [.sendNow, .sendQuietly, .nextOpenWindow]

    var body: some View {
        HStack(spacing: 4) {
            ForEach(modes, id: \.self) { mode in
                let isActive = selection == mode
                Button {
                    if reduceMotion {
                        selection = mode
                    } else {
                        withAnimation(.spring(response: 0.28, dampingFraction: 0.84)) {
                            selection = mode
                        }
                    }
                } label: {
                    HStack(spacing: 5) {
                        Image(systemName: ShareExtensionFormatters.etiquetteSymbol(mode))
                            .font(.system(size: 11, weight: .semibold))
                            .foregroundStyle(
                                isActive ? ShareExtensionPalette.accent : ShareExtensionPalette.secondaryInk
                            )
                        Text(verbatim: ShareExtensionFormatters.etiquetteTitle(mode))
                            .font(.caption.weight(isActive ? .semibold : .medium))
                            .foregroundStyle(
                                isActive ? ShareExtensionPalette.ink : ShareExtensionPalette.secondaryInk
                            )
                            .lineLimit(1)
                            .minimumScaleFactor(0.85)
                    }
                    .frame(maxWidth: .infinity, minHeight: 40)
                    .background {
                        if isActive {
                            RoundedRectangle(cornerRadius: 11, style: .continuous)
                                .fill(ShareExtensionPalette.surface)
                                .overlay(
                                    RoundedRectangle(cornerRadius: 11, style: .continuous)
                                        .strokeBorder(ShareExtensionPalette.separator, lineWidth: 0.75)
                                )
                                .shadow(color: Color.black.opacity(0.06), radius: 3, y: 1)
                        }
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(isActive ? [.isSelected] : [])
            }
        }
        .padding(4)
        .background(
            ShareExtensionPalette.surfaceMuted,
            in: RoundedRectangle(cornerRadius: 14, style: .continuous)
        )
        .accessibilityElement(children: .contain)
        .accessibilityLabel("Delivery timing")
    }
}

/// Interactive recipient picker with real avatars, warm monograms, group badges, and search.
struct ShareExtensionRecipientList: View {
    let choices: [ShareTargetEntry]
    let avatarsByID: [String: Data]
    let selectedID: String
    @Binding var searchText: String
    let onSelect: (ShareTargetEntry) -> Void

    private var filtered: [ShareTargetEntry] {
        let query = searchText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !query.isEmpty else { return choices }
        return choices.filter { entry in
            entry.displayName.localizedCaseInsensitiveContains(query)
                || (entry.handle?.localizedCaseInsensitiveContains(query) == true)
        }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text("SEND TO")
                    .font(.caption2.weight(.bold))
                    .tracking(0.8)
                    .foregroundStyle(ShareExtensionPalette.secondaryInk)
                Spacer()
                if choices.count > 1 {
                    Text(verbatim: "\(choices.count)")
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(ShareExtensionPalette.secondaryInk)
                        .padding(.horizontal, 7)
                        .padding(.vertical, 2)
                        .background(ShareExtensionPalette.surfaceMuted, in: Capsule())
                }
            }
            .padding(.horizontal, 2)

            if choices.count > 5 {
                HStack(spacing: 8) {
                    Image(systemName: "magnifyingglass")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(ShareExtensionPalette.secondaryInk)
                    TextField("Filter people or groups", text: $searchText)
                        .font(.subheadline)
                        .foregroundStyle(ShareExtensionPalette.ink)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    if !searchText.isEmpty {
                        Button {
                            searchText = ""
                        } label: {
                            Image(systemName: "xmark.circle.fill")
                                .font(.caption)
                                .foregroundStyle(ShareExtensionPalette.secondaryInk)
                                .frame(width: 28, height: 28)
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("Clear search")
                    }
                }
                .padding(.horizontal, 12)
                .frame(minHeight: 40)
                .background(
                    ShareExtensionPalette.surface,
                    in: RoundedRectangle(cornerRadius: 12, style: .continuous)
                )
                .overlay(
                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                        .strokeBorder(ShareExtensionPalette.separator, lineWidth: 1)
                )
            }

            if filtered.isEmpty {
                Text("No matching people or groups.")
                    .font(.footnote)
                    .foregroundStyle(ShareExtensionPalette.secondaryInk)
                    .frame(maxWidth: .infinity, alignment: .center)
                    .padding(.vertical, 16)
                    .background(
                        ShareExtensionPalette.surface,
                        in: RoundedRectangle(cornerRadius: 14, style: .continuous)
                    )
            } else {
                VStack(spacing: 6) {
                    ForEach(filtered) { target in
                        recipientRow(target)
                    }
                }
            }
        }
    }

    private func recipientRow(_ target: ShareTargetEntry) -> some View {
        let isSelected = target.id == selectedID
        return Button {
            onSelect(target)
        } label: {
            HStack(spacing: 12) {
                ShareExtensionAvatarView(
                    target: target,
                    imageData: avatarsByID[target.id],
                    size: 42,
                    isSelected: isSelected
                )
                VStack(alignment: .leading, spacing: 2) {
                    HStack(spacing: 6) {
                        Text(verbatim: target.displayName)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(ShareExtensionPalette.ink)
                            .lineLimit(1)
                        if target.isGroup {
                            Text("Group")
                                .font(.caption2.weight(.semibold))
                                .foregroundStyle(ShareExtensionPalette.accent)
                                .padding(.horizontal, 6)
                                .padding(.vertical, 2)
                                .background(ShareExtensionPalette.selectionWash, in: Capsule())
                        }
                    }
                    if let subtitle = recipientSubtitle(target) {
                        Text(verbatim: subtitle)
                            .font(.caption)
                            .foregroundStyle(ShareExtensionPalette.secondaryInk)
                            .lineLimit(1)
                    }
                }
                Spacer(minLength: 8)
                Image(systemName: isSelected ? "checkmark.circle.fill" : "circle")
                    .font(.system(size: 21, weight: isSelected ? .semibold : .regular))
                    .foregroundStyle(
                        isSelected ? ShareExtensionPalette.accent : ShareExtensionPalette.separator
                    )
                    .accessibilityHidden(true)
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 9)
            .frame(maxWidth: .infinity, minHeight: 56, alignment: .leading)
            .background(
                isSelected ? ShareExtensionPalette.selectionWash : ShareExtensionPalette.surface,
                in: RoundedRectangle(cornerRadius: 15, style: .continuous)
            )
            .overlay(
                RoundedRectangle(cornerRadius: 15, style: .continuous)
                    .strokeBorder(
                        isSelected ? ShareExtensionPalette.accent : ShareExtensionPalette.separator,
                        lineWidth: isSelected ? 1.5 : 1
                    )
            )
            .contentShape(Rectangle())
        }
        .buttonStyle(ShareExtensionPressStyle(scale: 0.985))
        .accessibilityAddTraits(isSelected ? [.isSelected] : [])
        .accessibilityLabel(recipientAccessibilityLabel(target, isSelected: isSelected))
    }

    private func recipientSubtitle(_ target: ShareTargetEntry) -> String? {
        if target.isMe { return String(localized: "Personal notes & tools") }
        if let handle = target.handle?.trimmingCharacters(in: .whitespacesAndNewlines), !handle.isEmpty {
            return "@\(handle)"
        }
        if target.isGroup { return String(localized: "Encrypted group") }
        return nil
    }

    private func recipientAccessibilityLabel(_ target: ShareTargetEntry, isSelected: Bool) -> String {
        var parts = [target.displayName]
        if target.isGroup { parts.append(String(localized: "Group")) }
        if isSelected { parts.append(String(localized: "Selected")) }
        return parts.joined(separator: ", ")
    }
}

/// Pinned primary plum send button with dynamic destination label and sending spinner.
struct ShareExtensionSendButton: View {
    let title: String
    let symbol: String
    let isBusy: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 8) {
                if isBusy {
                    ProgressView()
                        .tint(ShareExtensionPalette.onAccent)
                } else {
                    Image(systemName: symbol)
                        .font(.subheadline.weight(.semibold))
                }
                Text(verbatim: title)
                    .font(.subheadline.weight(.semibold))
                    .lineLimit(1)
            }
            .foregroundStyle(ShareExtensionPalette.onAccent)
            .frame(maxWidth: .infinity, minHeight: 52)
            .background(
                ShareExtensionPalette.accent,
                in: RoundedRectangle(cornerRadius: 16, style: .continuous)
            )
        }
        .buttonStyle(ShareExtensionPressStyle(scale: 0.975))
        .disabled(isBusy)
    }
}

/// Crafted status surface for preparing, queued, error, and rejection states.
struct ShareExtensionStatusCard: View {
    let symbol: String
    let title: LocalizedStringKey
    let detail: LocalizedStringKey
    var isDestructive: Bool = false
    var showSpinner: Bool = false
    var actionTitle: LocalizedStringKey?
    var action: (() -> Void)?

    var body: some View {
        VStack(spacing: 12) {
            ZStack {
                Circle()
                    .fill(
                        isDestructive
                            ? ShareExtensionPalette.destructiveWash
                            : ShareExtensionPalette.selectionWash
                    )
                    .frame(width: 52, height: 52)
                if showSpinner {
                    ProgressView()
                        .tint(ShareExtensionPalette.accent)
                } else {
                    Image(systemName: symbol)
                        .font(.system(size: 22, weight: .semibold))
                        .foregroundStyle(
                            isDestructive ? ShareExtensionPalette.destructive : ShareExtensionPalette.accent
                        )
                }
            }
            VStack(spacing: 4) {
                Text(title)
                    .font(.system(.headline, design: .serif).weight(.semibold))
                    .foregroundStyle(ShareExtensionPalette.ink)
                    .multilineTextAlignment(.center)
                Text(detail)
                    .font(.footnote)
                    .foregroundStyle(ShareExtensionPalette.secondaryInk)
                    .multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)
            }
            if let actionTitle, let action {
                Button(action: action) {
                    Text(actionTitle)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(ShareExtensionPalette.onAccent)
                        .frame(maxWidth: .infinity, minHeight: 46)
                        .background(
                            ShareExtensionPalette.accent,
                            in: RoundedRectangle(cornerRadius: 14, style: .continuous)
                        )
                }
                .buttonStyle(ShareExtensionPressStyle())
                .padding(.top, 4)
            }
        }
        .padding(.horizontal, 18)
        .padding(.vertical, 22)
        .frame(maxWidth: .infinity)
        .background(
            ShareExtensionPalette.surface,
            in: RoundedRectangle(cornerRadius: 18, style: .continuous)
        )
        .overlay(
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .strokeBorder(ShareExtensionPalette.separator, lineWidth: 1)
        )
    }
}
