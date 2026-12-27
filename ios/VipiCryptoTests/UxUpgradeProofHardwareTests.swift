import SwiftUI
import UIKit
import VipiCore
import XCTest

@testable import Vipi

/// Physical-hardware visual proof test running on Arjun's iPhone SE (`375x667 @2x`) capturing real
/// rendered screenshots of all 4 UX upgrade panels via real `UIHostingController` + `UIWindow`.
@MainActor
final class UxUpgradeProofHardwareTests: XCTestCase {
    private func renderAndSave<V: View>(_ view: V, name: String) throws -> URL {
        let size = CGSize(width: 375, height: 667)
        let scene = UIApplication.shared.connectedScenes
            .compactMap { $0 as? UIWindowScene }
            .first
        let host = UIHostingController(rootView: view)
        host.view.frame = CGRect(origin: .zero, size: size)
        let window: UIWindow
        if let scene {
            window = UIWindow(windowScene: scene)
            window.frame = CGRect(origin: .zero, size: size)
        } else {
            window = UIWindow(frame: CGRect(origin: .zero, size: size))
        }
        window.windowLevel = .alert + 10
        window.rootViewController = host
        window.isHidden = false
        window.makeKeyAndVisible()
        host.view.setNeedsLayout()
        host.view.layoutIfNeeded()
        RunLoop.main.run(until: Date().addingTimeInterval(0.65))
        let format = UIGraphicsImageRendererFormat()
        format.scale = 2.0
        format.opaque = true
        let renderer = UIGraphicsImageRenderer(size: size, format: format)
        let image = renderer.image { ctx in
            let ok = window.drawHierarchy(in: window.bounds, afterScreenUpdates: true)
            if !ok {
                window.layer.render(in: ctx.cgContext)
            }
        }
        window.isHidden = true
        let docs = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
        let url = docs.appendingPathComponent("\(name).png")
        let data = try XCTUnwrap(image.pngData())
        try data.write(to: url)
        print("SAVED_SE_PROOF \(name).png bytes=\(data.count) sceneAttached=\(scene != nil)")
        return url
    }

    func testCaptureAllFourUxUpgradeProofPanelsOnIphoneSE() throws {
        let mayaId = UUID(uuidString: "11111111-1111-4111-8111-111111111111")!
        let kyotoId = UUID(uuidString: "22222222-2222-4222-8222-222222222222")!
        let kenjiId = UUID(uuidString: "33333333-3333-4333-8333-333333333333")!

        // Panel 1: 1:1 Chat with Horizon-as-Header ("Maya Chen")
        let panel1 = ZStack {
            VipiDesign.canvas.ignoresSafeArea()
            VStack(spacing: 0) {
                ParticipantChatHorizonHeaderView(
                    selfUserId: "self-arjun",
                    selfDisplayName: "Arjun",
                    selfPlaceId: "us/nyc/brooklyn/williamsburg",
                    selfActiveBuildingId: "home",
                    selfMirrorIdentity: nil,
                    participants: [
                        ParticipantHorizonMember(
                            userId: mayaId.uuidString.lowercased(),
                            displayName: "Maya Chen",
                            explicitPlaceId: "jp/kyoto/higashiyama/gion"
                        )
                    ]
                ) {
                    HorizonFloatingBackButton {}
                } identityControl: {
                    HorizonFloatingIdentityPill {
                    } content: {
                        ContactAvatar(peer: mayaId, name: "Maya Chen", size: 28, jpeg: nil)
                        Text("Maya Chen")
                            .font(.system(size: 15, weight: .semibold))
                            .foregroundStyle(VipiDesign.ink)
                            .lineLimit(1)
                    }
                } trailingControls: {
                    HStack(spacing: 0) {
                        Text("JA")
                            .font(.system(size: 11, weight: .bold))
                            .foregroundStyle(VipiDesign.ink)
                            .frame(width: 28, height: 32)
                        Image(systemName: "phone.fill")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(VipiDesign.ink)
                            .frame(width: 28, height: 32)
                        Image(systemName: "ellipsis")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(VipiDesign.ink)
                            .frame(width: 28, height: 32)
                    }
                }
                sampleTimeline([
                    (false, "Just landed in Kyoto — the light along Kamo River is unreal right now."),
                    (true, "Send a photo when you reach Gion! Did the rain clear up?"),
                    (false, "Completely clear. Grabbed matcha near Ninenzaka and waiting for sunset.")
                ])
                Spacer(minLength: 0)
            }
        }
        _ = try renderAndSave(panel1, name: "ux_proof_iphonese_panel1_dm")

        // Panel 2: Group Chat ("KT Kyoto Trip") with Horizon-as-Header + transient notice BELOW Horizon
        let panel2 = ZStack {
            VipiDesign.canvas.ignoresSafeArea()
            VStack(spacing: 0) {
                ParticipantChatHorizonHeaderView(
                    selfUserId: "self-arjun",
                    selfDisplayName: "Arjun",
                    selfPlaceId: "us/nyc/brooklyn/williamsburg",
                    selfActiveBuildingId: "cafe",
                    selfMirrorIdentity: nil,
                    participants: [
                        ParticipantHorizonMember(
                            userId: mayaId.uuidString.lowercased(),
                            displayName: "Maya Chen",
                            explicitPlaceId: "jp/kyoto/higashiyama/gion"
                        ),
                        ParticipantHorizonMember(
                            userId: kenjiId.uuidString.lowercased(),
                            displayName: "Kenji Sato",
                            explicitPlaceId: "ch/bernese_oberland/lauterbrunnen"
                        )
                    ]
                ) {
                    HorizonFloatingBackButton {}
                } identityControl: {
                    HorizonFloatingIdentityPill(hasSubtitle: true) {
                    } content: {
                        ContactAvatar(peer: kyotoId, name: "Kyoto Trip", size: 28, jpeg: nil)
                        VStack(alignment: .leading, spacing: -1) {
                            Text("Kyoto Trip")
                                .font(.system(size: 15, weight: .semibold))
                                .foregroundStyle(VipiDesign.ink)
                                .lineLimit(1)
                            Text("3 members · 2 langs")
                                .font(.system(size: 10.5))
                                .foregroundStyle(VipiDesign.secondary)
                                .lineLimit(1)
                        }
                    }
                } trailingControls: {
                    HStack(spacing: 0) {
                        Text("JA")
                            .font(.system(size: 11, weight: .bold))
                            .foregroundStyle(VipiDesign.ink)
                            .frame(width: 28, height: 32)
                        Image(systemName: "person.3")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(VipiDesign.ink)
                            .frame(width: 28, height: 32)
                    }
                }
                HStack(spacing: 8) {
                    Image(systemName: "arrow.triangle.2.circlepath")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(VipiDesign.highlight)
                    Text("Reconnecting · Messages will send when back online")
                        .font(.caption.weight(.medium))
                        .foregroundStyle(VipiDesign.ink)
                        .lineLimit(1)
                    Spacer(minLength: 0)
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 9)
                .background(VipiDesign.surface.opacity(0.95), in: RoundedRectangle(cornerRadius: 12))
                .padding(.horizontal, 12)
                .padding(.vertical, 8)

                sampleTimeline([
                    (false, "Maya: Dinner reservation confirmed for 7:30pm near Pontocho Alley!"),
                    (false, "Kenji: I'll grab train passes for Arashiyama tomorrow morning."),
                    (true, "Love this plan. Counting down the days!")
                ])
                Spacer(minLength: 0)
            }
        }
        _ = try renderAndSave(panel2, name: "ux_proof_iphonese_panel2_group")

        // Panel 3: Floor 0 Chat List settled open on "Call me" (tap-confirm, NOT auto-triggered!)
        let coordinator = WalkieFlowSessionCoordinator()
        let controller = WalkieSwipeRowController(coordinator: coordinator)
        let mayaState = WalkieSwipeRowUiState(
            threadId: "peer-maya",
            displayName: "Maya Chen",
            threadKind: .direct,
            isTrusted: true,
            isGuest: false,
            liveAudioLevel: 0.78,
            supportsCallMe: true
        )
        let mayaCfg = mayaState.toSwipeConfig(isRtl: false, reduceMotion: false)
        controller.onDragBegan(config: mayaCfg, startXInRowDp: 80, rowWidthDp: 375, nowMs: 1_000)
        controller.onDragDelta(config: mayaCfg, rawDxDp: 82, rawDyDp: 0, nowMs: 1_080)
        let settled = controller.onDragEnded(config: mayaCfg, nowMs: 1_150)
        XCTAssertEqual(settled.kind, .settledCallMeOpen)
        XCTAssertEqual(controller.settledLogicalOffsetDp, 92)

        let panel3 = sampleInboxPanel(
            subtitle: "Slide right on Maya Chen → \"Call me\" settles open (tap to confirm)",
            state: mayaState,
            controller: controller
        )
        _ = try renderAndSave(panel3, name: "ux_proof_iphonese_panel3_callme")

        // Panel 4: Floor 0 Chat List pulled past "Call me" into live Walkie PTT!
        let liveNowMs = Int64((Date().timeIntervalSince1970 * 1_000.0).rounded())
        controller.closeSettledTray()
        controller.onDragBegan(config: mayaCfg, startXInRowDp: 80, rowWidthDp: 375, nowMs: liveNowMs - 1_450)
        controller.onDragDelta(config: mayaCfg, rawDxDp: 136, rawDyDp: 0, nowMs: liveNowMs - 1_400)
        _ = controller.onTimerTick(config: mayaCfg, nowMs: liveNowMs)
        XCTAssertEqual(controller.gestureState.phase, .expressWalkiePtt)

        let panel4 = sampleInboxPanel(
            subtitle: "Pull past \"Call me\" → live Walkie PTT (waveform + timer + pulse)",
            state: mayaState,
            controller: controller
        )
        _ = try renderAndSave(panel4, name: "ux_proof_iphonese_panel4_walkie")
    }

    private func sampleTimeline(_ bubbles: [(Bool, String)]) -> some View {
        VStack(spacing: 10) {
            ForEach(Array(bubbles.enumerated()), id: \.offset) { _, pair in
                HStack {
                    if pair.0 { Spacer(minLength: 36) }
                    Text(pair.1)
                        .font(.system(size: 15))
                        .foregroundStyle(VipiDesign.messageInk(pair.0))
                        .padding(.horizontal, 14)
                        .padding(.vertical, 10)
                        .background(
                            pair.0 ? VipiDesign.outgoingBubble : VipiDesign.surface,
                            in: RoundedRectangle(cornerRadius: 18)
                        )
                    if !pair.0 { Spacer(minLength: 36) }
                }
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 14)
    }

    private func sampleInboxPanel(
        subtitle: String,
        state: WalkieSwipeRowUiState,
        controller: WalkieSwipeRowController
    ) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            Text("Chats")
                .font(.title2.weight(.bold))
                .foregroundStyle(VipiDesign.ink)
                .padding(.horizontal, 16)
                .padding(.top, 28)
                .padding(.bottom, 6)
            Text(subtitle)
                .font(.caption)
                .foregroundStyle(VipiDesign.secondary)
                .padding(.horizontal, 16)
                .padding(.bottom, 10)
            Divider()
            WalkieSwipeChatRowView(
                state: state,
                actions: WalkieSwipeRowActions(),
                controller: controller,
                openRowId: .constant("peer-maya")
            ) {
                self.sampleRow(
                    initials: "MC",
                    name: "Maya Chen",
                    preview: "Completely clear. Grabbed matcha near Ninenzaka!",
                    time: "2m",
                    color: Color(red: 0.31, green: 0.49, blue: 0.67)
                )
            }
            Divider()
            sampleRow(
                initials: "KT",
                name: "Kyoto Trip",
                preview: "Kenji: I'll grab train passes for tomorrow morning.",
                time: "14m",
                color: Color(red: 0.79, green: 0.48, blue: 0.29)
            )
            Divider()
            sampleRow(
                initials: "KS",
                name: "Kenji Sato",
                preview: "See you at Shibuya station at 6?",
                time: "1h",
                color: Color(red: 0.36, green: 0.54, blue: 0.45)
            )
            Spacer(minLength: 0)
        }
        .background(VipiDesign.canvas)
    }

    private func sampleRow(
        initials: String,
        name: String,
        preview: String,
        time: String,
        color: Color
    ) -> some View {
        HStack(spacing: 12) {
            Circle()
                .fill(color)
                .frame(width: 48, height: 48)
                .overlay(
                    Text(initials)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.white)
                )
            VStack(alignment: .leading, spacing: 2) {
                HStack {
                    Text(name)
                        .font(.body.weight(.semibold))
                        .foregroundStyle(VipiDesign.ink)
                    Spacer()
                    Text(time)
                        .font(.caption)
                        .foregroundStyle(VipiDesign.secondary)
                }
                Text(preview)
                    .font(.subheadline)
                    .foregroundStyle(VipiDesign.secondary)
                    .lineLimit(1)
            }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 12)
        .background(VipiDesign.surface)
    }
}
