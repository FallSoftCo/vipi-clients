import SwiftUI
import UIKit
import VipiCore
import XCTest

@testable import Vipi

@MainActor final class ChatMotionTests: XCTestCase {
    func testMotionTokensAndComponentsRenderInHostingController() {
        let now = Date()
        let account = UUID()
        let targetID = UUID()
        let voice = InlineVoiceComposer()
        let reactions = [
            MessageReactions.Entry(actor: account, device: UUID(), event: UUID(), sequence: 1, emoji: "👍"),
            MessageReactions.Entry(actor: UUID(), device: UUID(), event: UUID(), sequence: 1, emoji: "❤️")
        ]
        let host = UIHostingController(
            rootView: VStack(spacing: 12) {
                TimelineDayDivider(date: now)
                TypingIndicatorBubble()
                ScrollToLatestPill(unreadCount: 0, onTap: {})
                ScrollToLatestPill(unreadCount: 3, onTap: {})
                MessageDeliveryMark(state: "queued")
                MessageDeliveryMark(state: "accepted")
                MessageDeliveryMark(state: "delivered")
                MessageDeliveryMark(state: "read")
                MessageBubbleRow(
                    outgoing: true,
                    highlighted: false,
                    isActionTarget: true,
                    topOuterBadge: AnyView(
                        AppliedReactionsBadge(
                            targetID: targetID,
                            account: account,
                            entries: reactions,
                            allowReaction: true,
                            name: { _ in "Friend" },
                            onOpenBar: {}
                        )
                    )
                ) {
                    Text("Salama")
                        .padding(10)
                }
                .vipiMessageInsertionTransition(active: true, outgoing: true)
                ComposerTrailingAction(
                    showsSend: false,
                    canSend: false,
                    voice: voice,
                    micEnabled: true,
                    prepareMic: {},
                    onSend: {}
                )
                ComposerTrailingAction(
                    showsSend: true,
                    canSend: true,
                    voice: voice,
                    micEnabled: true,
                    prepareMic: {},
                    onSend: {}
                )
                .vipiAnimation(VipiMotion.gentle, value: true)
                .vipiAnimation(VipiMotion.exitFast, value: true)
            }
            .padding()
            .vipiAnimation(VipiMotion.snappy, value: true)
        )
        host.view.frame = CGRect(x: 0, y: 0, width: 390, height: 844)
        host.view.layoutIfNeeded()
        XCTAssertGreaterThan(host.view.bounds.height, 0)
    }

    func testDayDividerIDsIdentifyTransitionsAcrossTimestamps() {
        let calendar = Calendar(identifier: .gregorian)
        let base = Date(timeIntervalSince1970: 1_765_000_000)
        let sameDay = base.addingTimeInterval(3600)
        let nextDay = calendar.date(byAdding: .day, value: 1, to: base)!
        let ids = TimelineDayGrouping.dividerIDs(
            for: [(1, base), (2, sameDay), (3, nextDay)],
            id: \.0,
            date: \.1,
            calendar: calendar
        )
        XCTAssertEqual(ids, [1, 3])
    }
}
