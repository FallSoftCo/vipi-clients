import Foundation
import VipiCore
import XCTest

final class AuditRound3CoreParityTests: XCTestCase {

    // MARK: - A-P0-1: Groups v2 Title-Key & Envelope Epoch Binding

    func testGroupsV2RejectsTitleKeyOnRemoveRoleChangedAndNonAdmin() throws {
        let groupID = "11111111-1111-4111-8111-111111111111"
        let owner = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
        let admin = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
        let member = "cccccccc-cccc-4ccc-8ccc-cccccccccccc"
        let guest = "dddddddd-dddd-4ddd-8ddd-dddddddddddd"
        let fakeTitleKey = Data(repeating: 0x42, count: 32).base64EncodedString()

        let baseMembers = [
            GroupsV2Member(userID: owner, role: .owner),
            GroupsV2Member(userID: admin, role: .admin),
            GroupsV2Member(userID: member, role: .member)
        ]
        let base = GroupsV2Roster(groupID: groupID, epoch: 1, revision: 1, members: baseMembers)
        let baseHash = GroupsV2RosterHash.compute(roster: base)

        // 1. REMOVE with titleKeyB64 MUST fail even when sent by owner.
        let removedMembers = [
            GroupsV2Member(userID: owner, role: .owner),
            GroupsV2Member(userID: admin, role: .admin)
        ]
        let removeControl = CompactGroupControl(
            groupID: groupID,
            action: .remove,
            epoch: 2,
            fromRevision: 1,
            toRevision: 2,
            prevRosterHash: baseHash,
            nextRosterHash: GroupsV2RosterHash.compute(groupID: groupID, revision: 2, members: removedMembers),
            delta: CompactGroupControlDelta(removed: [member]),
            actorID: owner,
            titleKeyB64: fakeTitleKey,
            rotateSenderKey: true
        )
        XCTAssertThrowsError(
            try GroupsV2ControlValidator.applyCompactControl(
                currentRoster: base, control: removeControl, authenticatedSender: owner, envelopeEpoch: 2)
        ) { error in
            XCTAssertEqual(error as? GroupsV2ValidationError, .invalidTitleKey)
            XCTAssertEqual((error as? GroupsV2ValidationError)?.wireCode, "invalid_title_key")
        }

        // 2. ROLE_CHANGED with titleKeyB64 MUST fail even when sent by owner.
        let promotedMembers = [
            GroupsV2Member(userID: owner, role: .owner),
            GroupsV2Member(userID: admin, role: .admin),
            GroupsV2Member(userID: member, role: .admin)
        ]
        let roleControl = CompactGroupControl(
            groupID: groupID,
            action: .roleChanged,
            epoch: 1,
            fromRevision: 1,
            toRevision: 2,
            prevRosterHash: baseHash,
            nextRosterHash: GroupsV2RosterHash.compute(groupID: groupID, revision: 2, members: promotedMembers),
            delta: CompactGroupControlDelta(roleChanges: [GroupsV2RoleChange(userID: member, newRole: .admin)]),
            actorID: owner,
            titleKeyB64: fakeTitleKey
        )
        XCTAssertThrowsError(
            try GroupsV2ControlValidator.applyCompactControl(
                currentRoster: base, control: roleControl, authenticatedSender: owner, envelopeEpoch: 1)
        ) { error in
            XCTAssertEqual(error as? GroupsV2ValidationError, .invalidTitleKey)
        }

        // 3. Non-admin member injecting titleKeyB64 on RESYNC MUST fail with invalidTitleKey.
        let memberResync = CompactGroupControl(
            groupID: groupID,
            action: .resync,
            epoch: 1,
            fromRevision: 1,
            toRevision: 1,
            prevRosterHash: baseHash,
            nextRosterHash: baseHash,
            delta: CompactGroupControlDelta(resync: true),
            actorID: member,
            titleKeyB64: fakeTitleKey
        )
        XCTAssertThrowsError(
            try GroupsV2ControlValidator.applyCompactControl(
                currentRoster: base, control: memberResync, authenticatedSender: member, envelopeEpoch: 1)
        ) { error in
            XCTAssertEqual(error as? GroupsV2ValidationError, .invalidTitleKey)
        }

        // 4. Envelope epoch mismatch MUST fail with invalidEpoch (blocks non-admin epoch jump bricking).
        let addMembers = baseMembers + [GroupsV2Member(userID: guest, role: .member)]
        let validAdd = CompactGroupControl(
            groupID: groupID,
            action: .add,
            epoch: 1,
            fromRevision: 1,
            toRevision: 2,
            prevRosterHash: baseHash,
            nextRosterHash: GroupsV2RosterHash.compute(groupID: groupID, revision: 2, members: addMembers),
            delta: CompactGroupControlDelta(added: [GroupsV2Member(userID: guest, role: .member)]),
            actorID: admin,
            titleKeyB64: fakeTitleKey
        )
        XCTAssertThrowsError(
            try GroupsV2ControlValidator.applyCompactControl(
                currentRoster: base, control: validAdd, authenticatedSender: admin, envelopeEpoch: 2)
        ) { error in
            XCTAssertEqual(error as? GroupsV2ValidationError, .invalidEpoch)
            XCTAssertEqual((error as? GroupsV2ValidationError)?.wireCode, "invalid_epoch")
        }

        // 5. Admin ADD with titleKeyB64 and matching envelopeEpoch succeeds cleanly.
        let updated = try GroupsV2ControlValidator.applyCompactControl(
            currentRoster: base, control: validAdd, authenticatedSender: admin, envelopeEpoch: 1)
        XCTAssertEqual(updated.epoch, 1)
        XCTAssertEqual(updated.revision, 2)
        XCTAssertEqual(updated.members.count, 4)
    }

    // MARK: - A-P2-6: VipiCollabCore Unicode Scalar Key Ordering

    func testCollabCanonicalJsonSortsKeysByUnicodeScalarCodePoint() throws {
        // Decomposed "a\u{0300}" (starts with U+0061) MUST sort BEFORE "b" (U+0062) under Unicode scalar
        // order (whereas Swift String.< uses canonical equivalence where U+00E0 > U+0062!).
        // Also BMP U+E000 MUST sort BEFORE supplementary U+1F600.
        let raw: CollabJsonValue = .object([
            "b": .int(2),
            "a\u{0300}": .int(1),
            "\u{1F600}": .int(4),
            "\u{E000}": .int(3)
        ])
        XCTAssertEqual(raw.canonicalJSONString, "{\"a\u{0300}\":1,\"b\":2,\"\u{E000}\":3,\"\u{1F600}\":4}")
    }

    // MARK: - C-P1-3: ImmersionBrowserUrlPolicy ASCII & External URL Guard

    func testImmersionBrowserUrlPolicyBlocksUnicodeFullwidthAndLocalDomains() {
        let blocked = [
            "https://127\u{3002}0\u{3002}0\u{3002}1/",
            "https://\u{FF11}\u{FF12}\u{FF17}.\u{FF10}.\u{FF10}.\u{FF11}/",
            "https://printer.localdomain/",
            "https://intranet.corp/login",
            "https://a..b.example.com/",
            "https://-bad.example.com/",
            "https://bad-.example.com/",
            "https://%6cocalhost.example.com/",
            "javascript:alert(1)",
            "file:///etc/passwd",
            "tel:+15551234567",
            "co.fallsoft.vipi://auth/callback"
        ]
        for url in blocked {
            XCTAssertFalse(ImmersionBrowserUrlPolicy.isAllowedHttpsUrl(url), "HTTPS must block \(url)")
            XCTAssertFalse(ImmersionBrowserUrlPolicy.isAllowedExternalWebUrl(url), "External must block \(url)")
        }
        XCTAssertFalse(ImmersionBrowserUrlPolicy.isAllowedHttpsUrl("http://example.com/page"))
        XCTAssertTrue(ImmersionBrowserUrlPolicy.isAllowedExternalWebUrl("http://example.com/page"))
        XCTAssertTrue(ImmersionBrowserUrlPolicy.isAllowedHttpsUrl("https://Example.COM/path?q=1"))
        XCTAssertTrue(ImmersionBrowserUrlPolicy.isAllowedExternalWebUrl("https://Example.COM/path?q=1"))
    }

    // MARK: - B-P1-5: SDP DTLS Fingerprint Validation

    func testSdpAudioPolicyRequiresValidDtlsFingerprint() {
        let validSdp = """
            v=0\r\n\
            o=- 1 2 IN IP4 127.0.0.1\r\n\
            s=-\r\n\
            t=0 0\r\n\
            m=audio 9 UDP/TLS/RTP/SAVPF 111\r\n\
            a=ice-ufrag:ufrag1234\r\n\
            a=ice-pwd:password12345678901234\r\n\
            a=fingerprint:sha-256 01:23:45:67:89:AB:CD:EF:01:23:45:67:89:AB:CD:EF:01:23:45:67:89:AB:CD:EF:01:23:45:67:89:AB:CD:EF\r\n\
            a=rtpmap:111 opus/48000/2\r\n
            """
        let missingFp = """
            v=0\r\n\
            o=- 1 2 IN IP4 127.0.0.1\r\n\
            s=-\r\n\
            t=0 0\r\n\
            m=audio 9 UDP/TLS/RTP/SAVPF 111\r\n\
            a=rtpmap:111 opus/48000/2\r\n
            """
        XCTAssertTrue(SdpAudioPolicy.hasValidDtlsFingerprint(in: validSdp))
        XCTAssertFalse(SdpAudioPolicy.hasValidDtlsFingerprint(in: missingFp))
        XCTAssertFalse(SdpAudioPolicy.hasValidDtlsFingerprint(in: "a=fingerprint:sha-256 bad"))
    }

    // MARK: - F-P0-2, F-P1-1, F-P1-3, F-P2-1: 3-Way Pronunciation Normalizer Parity

    func testPronunciationNormalizerLanguageAliases() {
        let cases: [(String, String)] = [
            ("iw", "he"), ("iw-IL", "he"), ("heb", "he"),
            ("in", "id"), ("in-ID", "id"), ("ind", "id"),
            ("nb", "no"), ("nb-NO", "no"), ("nn", "no"), ("nn_NO", "no"),
            ("fil", "tl"), ("fil-PH", "tl"), ("tgl", "tl"),
            ("mo", "ro"), ("mol", "ro"), ("ron", "ro"),
            ("cmn", "zh"), ("cmn-Hans-CN", "zh"), ("yue", "zh"), ("wuu", "zh"),
            ("fra", "fr"), ("deu", "de"), ("tur", "tr"), ("ell", "el"),
            ("rus", "ru"), ("fas", "fa"), ("urd", "ur"), ("mal", "ml"), ("aze", "az")
        ]
        for (input, expected) in cases {
            XCTAssertEqual(PronunciationTextNormalizer.canonicalizeLanguage(input), expected, "alias \(input)")
        }
    }

    func testPronunciationNormalizerTurkicCaseFolding() {
        for lang in ["tr", "az"] {
            XCTAssertEqual(PronunciationTextNormalizer.normalize("İçin", language: lang), "için")
            XCTAssertEqual(PronunciationTextNormalizer.normalize("Işık", language: lang), "ışık")
            XCTAssertEqual(PronunciationTextNormalizer.normalize("Ilık", language: lang), "ılık")
            XCTAssertEqual(PronunciationTextNormalizer.normalize("ilik", language: lang), "ilik")
            XCTAssertNotEqual(
                PronunciationTextNormalizer.normalize("Ilık", language: lang),
                PronunciationTextNormalizer.normalize("ilik", language: lang))
            XCTAssertEqual(PronunciationTextNormalizer.normalize("İSTANBUL", language: lang), "istanbul")
            XCTAssertEqual(PronunciationTextNormalizer.normalize("i\u{0307}ngilizce", language: lang), "ingilizce")
            XCTAssertEqual(PronunciationTextNormalizer.normalize("I\u{0307}zmir", language: lang), "izmir")
        }
    }

    func testPronunciationNormalizerGreekFinalSigma() {
        let cases: [(String, String)] = [
            ("ΚΟΣΜΟΣ", "κοσμος"),
            ("ΟΔΟΣ", "οδος"),
            ("ΟΔΟΣ.", "οδος"),
            ("ΣΕΙΣΜΟΣ", "σεισμος"),
            ("ΟΔΌΣ", "οδός"),
            ("ΜΆΗΣ", "μάης"),
            ("ΜΙΣΟΣ", "μισος"),
            ("ΟΔΟ'Σ", "οδο'ς"),
            ("ΟΔΟΣ-Α", "οδος-α"),
            ("Α\u{03F9}", "ας"),
            ("\u{03F9}", "σ"),
            ("Σ", "σ"),
            ("Σ-Σ", "σ-σ")
        ]
        for (raw, expected) in cases {
            XCTAssertEqual(
                PronunciationTextNormalizer.normalize(raw, language: "el"),
                expected,
                "Greek final sigma mismatch for \(raw)")
        }
    }

    func testPronunciationNormalizerHebrewSlavicPersianUrduAndIndic() {
        // Hebrew: strip niqqud, keep geresh/gershayim word-internally.
        XCTAssertEqual(PronunciationTextNormalizer.normalize("שָׁלוֹם", language: "he"), "שלום")
        XCTAssertEqual(PronunciationTextNormalizer.normalize("צ׳יפס", language: "he"), "צ׳יפס")
        XCTAssertEqual(PronunciationTextNormalizer.normalize("צה״ל", language: "he"), "צה״ל")

        // Cyrillic Slavic: strip combining acute U+0301 after Cyrillic while keeping Macedonian ѓ/ќ.
        for lang in ["ru", "uk", "be", "bg", "sr", "mk"] {
            XCTAssertEqual(PronunciationTextNormalizer.normalize("молоко\u{0301}", language: lang), "молоко")
            XCTAssertEqual(PronunciationTextNormalizer.normalize("приве\u{0301}т", language: lang), "привет")
        }
        XCTAssertEqual(PronunciationTextNormalizer.normalize("ѓубре ќерка", language: "mk"), "ѓубре ќерка")

        // Persian & Urdu: strip tashkeel/tatweel, fold ي->ی & ك->ک, keep ZWNJ word-internally, preserve آب.
        for lang in ["fa", "ur"] {
            XCTAssertEqual(PronunciationTextNormalizer.normalize("می\u{200C}روم", language: lang), "می\u{200C}روم")
            XCTAssertEqual(PronunciationTextNormalizer.normalize("آن\u{200C}ها", language: lang), "آن\u{200C}ها")
            XCTAssertEqual(PronunciationTextNormalizer.normalize("كِتابي", language: lang), "کتابی")
            XCTAssertEqual(PronunciationTextNormalizer.normalize("آب", language: lang), "آب")
        }

        // Malayalam / Indic: keep internal ZWJ/ZWNJ, preserve trailing ZWJ ONLY after virama, strip stray ZWJ.
        XCTAssertEqual(
            PronunciationTextNormalizer.normalize("അവന്\u{200D}", language: "ml"),
            "അവന്\u{200D}")
        XCTAssertEqual(
            PronunciationTextNormalizer.normalize("അവന്\u{200D}റെ", language: "ml"),
            "അവന്\u{200D}റെ")
        XCTAssertEqual(
            PronunciationTextNormalizer.normalize("അവൻ\u{200D}", language: "ml"),
            "അവൻ")
        XCTAssertEqual(
            PronunciationTextNormalizer.normalize("\u{200D}അവ", language: "ml"),
            "അവ")
    }

    // MARK: - F-P1-2: Catalog Parser Accepts Legacy & Content-Hashed/Revisioned URLs

    func testCatalogParserAcceptsLegacyAndContentHashedPackAndBloomURLs() throws {
        let sha = String(repeating: "a", count: 64)
        let json = """
            {
              "schema_version": 1,
              "cdn_base_url": "https://voices.mambovipi.app",
              "languages": [
                {
                  "lang": "es",
                  "pack_rev": 1,
                  "core_pack": {"path": "v1/es/es-core-v1.vpack", "bytes": 1024, "sha256": "\(sha)"},
                  "buckets": {"num_buckets": 64, "url_template": "v1/es/b/{bucket_hex}.vpack"},
                  "bloom": {"path": "v1/es/bloom-v1.bin", "bytes": 64, "sha256": "\(sha)"}
                },
                {
                  "lang": "tr",
                  "pack_rev": 3,
                  "core_pack": {"path": "v1/tr/tr-core-v1-r3-deadbeef.vpack", "bytes": 2048, "sha256": "\(sha)"},
                  "buckets": {"num_buckets": 128, "url_template": "v1/tr/b-r3/{bucket_hex}.vpack"},
                  "bloom": {"path": "v1/tr/bloom-v1-deadbeef.bin", "bytes": 128, "sha256": "\(sha)"}
                }
              ]
            }
            """
        let manifest = try PronunciationCatalogParser.parse(json)
        XCTAssertEqual(manifest.entry(for: "es")?.corePack.path, "v1/es/es-core-v1.vpack")
        XCTAssertEqual(manifest.entry(for: "tr")?.packRevision, 3)
        XCTAssertEqual(manifest.entry(for: "tr")?.corePack.path, "v1/tr/tr-core-v1-r3-deadbeef.vpack")
        XCTAssertEqual(manifest.entry(for: "tr")?.bloom?.path, "v1/tr/bloom-v1-deadbeef.bin")
        XCTAssertEqual(try manifest.entry(for: "tr")?.buckets.resolveBucketPath(bucketHex: "0a"), "v1/tr/b-r3/0a.vpack")
    }
}
