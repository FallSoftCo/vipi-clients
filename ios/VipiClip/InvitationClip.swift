import SwiftUI
import StoreKit

@main
struct InvitationClip: App {
    var body: some Scene { WindowGroup { InvitationClipView() } }
}

struct InvitationClipView: View {
    @State private var token: String?
    @State private var kind: InvitationContinuation.Kind = .friend
    @State private var saved = false
    @State private var failed = false
    @State private var showStore = false

    var body: some View {
        VStack(alignment: .leading, spacing: 18) {
            Image("VipiWordmark").resizable().scaledToFit().frame(width: 88, height: 75)
                .accessibilityLabel("Vipi")
            Spacer()
            Image(systemName: saved ? "checkmark.circle.fill" : (kind == .group ? "person.3.fill" : "person.2.fill"))
                .font(.largeTitle).foregroundStyle(.tint).accessibilityHidden(true)
            Text(saved ? "Invitation saved" : (kind == .group ? "Join group on Vipi" : "Chat on Vipi"))
                .font(.largeTitle.bold())
            if saved {
                Text(
                    kind == .group
                        ? "Install Vipi on this device and sign in to review and join the group."
                        : "Install Vipi on this device and sign in to open your conversation."
                )
            } else if token != nil {
                Text(
                    kind == .group
                        ? "Save this group invitation, then install Vipi to join the group. You can write in your own language."
                        : "Save this invitation, then install Vipi to chat with your friend. You can write in your own language."
                )
            } else {
                Text("Open the invitation link your friend shared.")
            }
            if failed {
                Text("Couldn’t save the invitation. Try again or reopen the original link after installing Vipi.")
            }
            Spacer()
            if let token {
                Button {
                    if !saved {
                        do {
                            try ClipInvitationHandoff.save(token: token, kind: kind)
                            saved = true
                            failed = false
                        } catch {
                            failed = true
                            return
                        }
                    }
                    showStore = true
                } label: {
                    Text(saved ? "Get Vipi" : "Save invitation").font(.headline)
                        .frame(maxWidth: .infinity, minHeight: 44)
                }
                .buttonStyle(.borderedProminent).foregroundStyle(VipiPalette.color(.onAction))
                .buttonBorderShape(.capsule)
            }
        }
        .frame(maxWidth: 500, maxHeight: .infinity, alignment: .leading)
        .padding(28)
        .frame(maxWidth: .infinity)
        .foregroundStyle(VipiPalette.color(.ink))
        .tint(VipiPalette.color(.action))
        .background(VipiPalette.color(.canvas).ignoresSafeArea())
        .onContinueUserActivity(NSUserActivityTypeBrowsingWeb) { receive($0.webpageURL) }
        .onOpenURL { receive($0) }
        .appStoreOverlay(isPresented: $showStore) { SKOverlay.AppClipConfiguration(position: .bottom) }
    }

    private func receive(_ url: URL?) {
        let incomingGroup = url.flatMap(InvitationContinuation.groupToken)
        let incomingFriend = incomingGroup == nil ? url.flatMap(InvitationContinuation.token) : nil
        let incomingToken = incomingGroup ?? incomingFriend
        let incomingKind: InvitationContinuation.Kind = incomingGroup != nil ? .group : .friend
        if token != incomingToken || kind != incomingKind {
            token = incomingToken
            kind = incomingKind
            saved = false
            failed = false
            showStore = false
        }
    }
}
