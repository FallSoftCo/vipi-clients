import XCTest
import UIKit
@testable import Vipi

@MainActor final class PushInboxHintTests: XCTestCase {
    func testBackendPayloadSynchronizesAndReturnsFetchResult() async throws {
        // backend/tests/test_push.py verifies this same fixture against the
        // actual APNs provider request body in both provider environments.
        let url = try XCTUnwrap(Bundle(for: Self.self).url(forResource: "APNsInboxChanged", withExtension: "json"))
        let payload = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(contentsOf: url)) as? [String: Any])
        let aps = try XCTUnwrap(payload["aps"] as? [String: Any])
        XCTAssertNil(aps["content-available"], "APNs alert fixture must omit content-available (RC6-B15)")
        var calls = 0
        var expected: UIBackgroundFetchResult = .newData
        let delegate = VipiAppDelegate(backgroundInboxSync: {
            calls += 1
            return expected
        })
        for result in [UIBackgroundFetchResult.newData, .noData, .failed] {
            expected = result
            let actual = await delegate.application(.shared, didReceiveRemoteNotification: payload)
            XCTAssertEqual(actual, result)
        }
        XCTAssertEqual(calls, 3)
    }

    func testUnrelatedPayloadDoesNotFetchInbox() async {
        var calls = 0
        let delegate = VipiAppDelegate(backgroundInboxSync: {
            calls += 1
            return .newData
        })
        let payloads: [[String: Any]] = [[:], ["type": "inbox_changed"], ["kind": "another_event"], ["kind": 1]]
        for payload in payloads {
            let actual = await delegate.application(.shared, didReceiveRemoteNotification: payload)
            XCTAssertEqual(actual, .noData)
        }
        XCTAssertEqual(calls, 0)
    }

    func testSilentSKDMSyncPushTriggersBackgroundInboxSync() async {
        var calls = 0
        let delegate = VipiAppDelegate(backgroundInboxSync: {
            calls += 1
            return .newData
        })
        let payloads: [[String: Any]] = [
            ["kind": "skdm_sync"],
            ["kind": "inbox_changed", "urgency": "skdm_sync"]
        ]
        for payload in payloads {
            let actual = await delegate.application(.shared, didReceiveRemoteNotification: payload)
            XCTAssertEqual(actual, .newData)
        }
        XCTAssertEqual(calls, 2)
    }

    func testAPNsLocKeyExistsForAllShippedLocales() throws {
        let url = try XCTUnwrap(Bundle(for: Self.self).url(forResource: "APNsInboxChanged", withExtension: "json"))
        let payload = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(contentsOf: url)) as? [String: Any])
        let aps = try XCTUnwrap(payload["aps"] as? [String: Any])
        let alert = try XCTUnwrap(aps["alert"] as? [String: Any])
        let locKey = try XCTUnwrap(alert["loc-key"] as? String)
        XCTAssertFalse(locKey.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)

        let shippedLocales = [
            "en", "ar", "de", "es", "fr", "it", "ja", "ko", "pt", "pt-PT", "sw", "zh-Hans", "zh-Hant"
        ]
        let missingSentinel = "__VIPI_MISSING_LOCALIZATION__"
        for locale in shippedLocales {
            let lprojPath = try XCTUnwrap(
                Bundle.main.path(forResource: locale, ofType: "lproj"),
                "Missing .lproj bundle for shipped locale \(locale)")
            let localeBundle = try XCTUnwrap(
                Bundle(path: lprojPath),
                "Could not load .lproj bundle for shipped locale \(locale)")
            let localized = localeBundle.localizedString(forKey: locKey, value: missingSentinel, table: "Localizable")
            XCTAssertNotEqual(localized, missingSentinel, "Missing APNs loc-key '\(locKey)' in locale \(locale)")
            XCTAssertFalse(
                localized.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
                "Blank APNs loc-key translation in locale \(locale)")
        }
    }

    func testThirdPartyNoticesIndexHasNoBlankTitlesOrMissingFiles() throws {
        struct NoticeEntry: Decodable {
            let id: String
            let title: String
            let file: String
            let sha256: String
            let origin: String
        }
        let indexURL = try XCTUnwrap(
            Bundle.main.url(forResource: "index", withExtension: "json", subdirectory: "ThirdPartyNotices"),
            "ThirdPartyNotices/index.json missing from app bundle")
        let entries = try JSONDecoder().decode([NoticeEntry].self, from: Data(contentsOf: indexURL))
        XCTAssertFalse(entries.isEmpty)
        for entry in entries {
            let trimmedTitle = entry.title.trimmingCharacters(in: .whitespacesAndNewlines)
            XCTAssertFalse(trimmedTitle.isEmpty, "Notice id '\(entry.id)' has an empty title")
            let lowered = (entry.id + " " + entry.title + " " + entry.origin).lowercased()
            XCTAssertFalse(lowered.contains("cld2"), "Retired CLD2 entry still present: \(entry.id)")
            XCTAssertFalse(
                lowered.contains("immersion-starter"),
                "Retired immersion-starter entry still present: \(entry.id)")
            let fileURL = try XCTUnwrap(
                Bundle.main.url(forResource: entry.file, withExtension: nil, subdirectory: "ThirdPartyNotices"),
                "Missing notice file '\(entry.file)' for id '\(entry.id)'")
            let contents = try String(contentsOf: fileURL, encoding: .utf8)
            XCTAssertFalse(
                contents.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
                "Empty notice file '\(entry.file)'")
        }
    }
}
