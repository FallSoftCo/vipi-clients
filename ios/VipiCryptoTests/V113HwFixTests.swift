import SwiftUI
import UIKit
import XCTest
@testable import Vipi

final class V113HwFixTests: XCTestCase {
    @MainActor
    private static var allAppearances: [UITraitCollection] {
        [
            UITraitCollection {
                $0.userInterfaceStyle = .light
                $0.accessibilityContrast = .normal
            },
            UITraitCollection {
                $0.userInterfaceStyle = .dark
                $0.accessibilityContrast = .normal
            },
            UITraitCollection {
                $0.userInterfaceStyle = .light
                $0.accessibilityContrast = .high
            },
            UITraitCollection {
                $0.userInterfaceStyle = .dark
                $0.accessibilityContrast = .high
            }
        ]
    }

    private func wcagContrast(_ first: UIColor, _ second: UIColor) -> Double {
        func luminance(_ color: UIColor) -> Double {
            var r: CGFloat = 0
            var g: CGFloat = 0
            var b: CGFloat = 0
            var a: CGFloat = 0
            color.getRed(&r, green: &g, blue: &b, alpha: &a)
            func channel(_ value: CGFloat) -> Double {
                let c = Double(value)
                return c <= 0.04045 ? c / 12.92 : pow((c + 0.055) / 1.055, 2.4)
            }
            return 0.2126 * channel(r) + 0.7152 * channel(g) + 0.0722 * channel(b)
        }
        let l1 = luminance(first)
        let l2 = luminance(second)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    @MainActor
    func testMuteAndAllSwipeTilesMeetContrastAcrossAllAppearances() {
        let pairs: [(String, UIColor, UIColor)] = [
            ("Pin", VipiPalette.uiColor(.onAction), VipiPalette.uiColor(.action)),
            (
                "Read/Unread",
                HomeInboxSwipeRow<EmptyView>.readUnreadTileForegroundUI,
                HomeInboxSwipeRow<EmptyView>.readUnreadTileBackgroundUI
            ),
            (
                "Mute",
                HomeInboxSwipeRow<EmptyView>.muteTileForegroundUI,
                HomeInboxSwipeRow<EmptyView>.muteTileBackgroundUI
            ),
            ("Archive", VipiPalette.uiColor(.onAction), VipiPalette.uiColor(.focus))
        ]
        for (name, fgToken, bgToken) in pairs {
            for trait in Self.allAppearances {
                let fg = fgToken.resolvedColor(with: trait)
                let bg = bgToken.resolvedColor(with: trait)
                let ratio = wcagContrast(fg, bg)
                XCTAssertGreaterThanOrEqual(
                    ratio, 4.5,
                    "\(name) swipe tile must meet WCAG AA >= 4.5:1 (got \(ratio) for \(trait))"
                )
            }
        }
    }

    @MainActor
    func testMessageRequestBulkActionBarDisabledContrastAcrossAllAppearances() {
        for trait in Self.allAppearances {
            let acceptEnabledBg = MessageRequestBulkActionStyle.acceptBackgroundUI(enabled: true)
                .resolvedColor(with: trait)
            let acceptDisabledBg = MessageRequestBulkActionStyle.acceptBackgroundUI(enabled: false)
                .resolvedColor(with: trait)
            let acceptDisabledFg = MessageRequestBulkActionStyle.acceptForegroundUI(enabled: false)
                .resolvedColor(with: trait)
            XCTAssertNotEqual(
                acceptEnabledBg, acceptDisabledBg,
                "Disabled Accept button must remain visually distinct from enabled Accept"
            )
            let acceptRatio = wcagContrast(acceptDisabledFg, acceptDisabledBg)
            XCTAssertGreaterThanOrEqual(
                acceptRatio, 4.5,
                "Disabled Accept label must remain legible >= 4.5:1 (got \(acceptRatio) for \(trait))"
            )

            let destructiveBg = MessageRequestBulkActionStyle.destructiveBackgroundUI()
                .resolvedColor(with: trait)
            let destructiveDisabledFg = MessageRequestBulkActionStyle.destructiveDisabledForegroundUI()
                .resolvedColor(with: trait)
            let destructiveRatio = wcagContrast(destructiveDisabledFg, destructiveBg)
            XCTAssertGreaterThanOrEqual(
                destructiveRatio, 4.5,
                "Disabled Delete / Block & Delete labels must remain legible >= 4.5:1 (got \(destructiveRatio) for \(trait))"
            )
        }
    }

    func testMessageRequestConfirmationSingularAndPlural() throws {
        XCTAssertEqual(String(localized: "Delete \(1) requests?"), "Delete 1 request?")
        XCTAssertEqual(String(localized: "Delete \(2) requests?"), "Delete 2 requests?")
        XCTAssertEqual(String(localized: "Block & delete \(1) requests?"), "Block & delete 1 request?")
        XCTAssertEqual(String(localized: "Block & delete \(3) requests?"), "Block & delete 3 requests?")

        // Confirm compiled Arabic plural catalog entries load cleanly with distinct singular/plural forms.
        let arPath = try XCTUnwrap(Bundle.main.path(forResource: "ar", ofType: "lproj"))
        let arBundle = try XCTUnwrap(Bundle(path: arPath))
        let arOne = String.localizedStringWithFormat(
            arBundle.localizedString(forKey: "Delete %lld requests?", value: nil, table: nil), 1
        )
        let arTwo = String.localizedStringWithFormat(
            arBundle.localizedString(forKey: "Delete %lld requests?", value: nil, table: nil), 2
        )
        let arBlockOne = String.localizedStringWithFormat(
            arBundle.localizedString(forKey: "Block & delete %lld requests?", value: nil, table: nil), 1
        )
        XCTAssertNotEqual(arOne, arTwo, "Arabic Delete plural forms must distinguish 1 vs 2")
        XCTAssertFalse(arOne.contains("%lld"))
        XCTAssertFalse(arBlockOne.contains("%lld"))
        XCTAssertFalse(arOne.isEmpty)
        XCTAssertFalse(arBlockOne.isEmpty)
    }

    func testBlockedPeopleCopyFallback() {
        XCTAssertEqual(
            BlockedPeopleCopy.unblockConfirmationTitle(contactName: nil, importedName: nil),
            String(localized: "Unblock this person?")
        )
        XCTAssertEqual(
            BlockedPeopleCopy.unblockConfirmationTitle(contactName: "", importedName: "   "),
            String(localized: "Unblock this person?")
        )
        XCTAssertEqual(
            BlockedPeopleCopy.unblockConfirmationTitle(contactName: "Blocked person", importedName: nil),
            String(localized: "Unblock this person?")
        )
        XCTAssertEqual(
            BlockedPeopleCopy.unblockConfirmationTitle(contactName: nil, importedName: "Blocked person"),
            String(localized: "Unblock this person?")
        )
        XCTAssertEqual(
            BlockedPeopleCopy.unblockConfirmationTitle(contactName: "  ", importedName: "Mateo"),
            String(localized: "Unblock Mateo?")
        )
        XCTAssertEqual(
            BlockedPeopleCopy.unblockConfirmationTitle(contactName: "Elena", importedName: "Ignored"),
            String(localized: "Unblock Elena?")
        )
        XCTAssertEqual(
            BlockedPeopleCopy.rowTitle(contactName: nil, importedName: nil),
            String(localized: "Blocked person")
        )
        XCTAssertEqual(
            BlockedPeopleCopy.rowTitle(contactName: "Blocked person", importedName: "Sofia"),
            "Sofia"
        )
    }
}
