import Foundation

/// Daily greeting ritual time-of-day kind (`morning` `05:00–11:30`, `goodnight` `20:00–02:00`).
public enum GreetingRitualKind: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case morning = "morning"
    case goodnight = "goodnight"

    public var defaultSceneId: String {
        switch self {
        case .morning: return "sunrise_bloom"
        case .goodnight: return "starry_window"
        }
    }

    public static func fromWire(_ raw: String?) -> GreetingRitualKind? {
        switch raw {
        case "morning", "good_morning": return .morning
        case "goodnight", "good_night": return .goodnight
        default: return nil
        }
    }
}

/// Local civil window status for Floor `+1` Daily Greeting Rituals.
public enum ActiveRitualWindow: String, Equatable, Hashable, Sendable {
    case morning = "morning"
    case goodnight = "goodnight"
    case dissolved = "dissolved"

    public var matchingKind: GreetingRitualKind? {
        switch self {
        case .morning: return .morning
        case .goodnight: return .goodnight
        case .dissolved: return nil
        }
    }

    public var isActive: Bool { matchingKind != nil }
}

/// 24h photo/moment share with audience subset ID & Sender-Key rotation epoch.
public struct CircleMomentPayload: Equatable, Hashable, Sendable {
    public let mediaBlobId: String
    public let mediaSha256: String
    public let mimeType: String
    public let widthPx: Int
    public let heightPx: Int
    public let caption: String?
    public let thumbnailRef: String?

    public init(
        mediaBlobId: String,
        mediaSha256: String,
        mimeType: String,
        widthPx: Int,
        heightPx: Int,
        caption: String?,
        thumbnailRef: String?
    ) {
        self.mediaBlobId = mediaBlobId
        self.mediaSha256 = mediaSha256
        self.mimeType = mimeType
        self.widthPx = widthPx
        self.heightPx = heightPx
        self.caption = caption
        self.thumbnailRef = thumbnailRef
    }
}

/// Short calm voice broadcast (`<= 60s`, normalized `0..100` waveform samples, `24h` expiry).
public struct VoicePostcardPayload: Equatable, Hashable, Sendable {
    public let mediaBlobId: String
    public let mediaSha256: String
    public let mimeType: String
    public let durationMs: Int64
    public let waveformSamples: [Int]
    public let transcriptHint: String?
    public let mediaKeyB64: String?
    public let mediaAttachmentId: String?
    public let mediaPlaintextBytes: Int64?

    public init(
        mediaBlobId: String,
        mediaSha256: String,
        mimeType: String,
        durationMs: Int64,
        waveformSamples: [Int],
        transcriptHint: String?,
        mediaKeyB64: String? = nil,
        mediaAttachmentId: String? = nil,
        mediaPlaintextBytes: Int64? = nil
    ) {
        self.mediaBlobId = mediaBlobId
        self.mediaSha256 = mediaSha256
        self.mimeType = mimeType
        self.durationMs = durationMs
        self.waveformSamples = waveformSamples
        self.transcriptHint = transcriptHint
        self.mediaKeyB64 = mediaKeyB64
        self.mediaAttachmentId = mediaAttachmentId
        self.mediaPlaintextBytes = mediaPlaintextBytes
    }
}

/// Ephemeral text note strictly `<= 60` Unicode extended grapheme clusters (`24h` expiry).
public struct StatusNotePayload: Equatable, Hashable, Sendable {
    public let text: String
    public let moodEmoji: String?

    public var graphemeCount: Int { BroadcastGraphemes.count(text) }

    public init(text: String, moodEmoji: String? = nil) {
        self.text = text
        self.moodEmoji = moodEmoji
    }
}

/// Silent time-windowed Morning / Goodnight collectible greeting ritual (`< 10 KB` scene).
public struct GreetingRitualPayload: Equatable, Hashable, Sendable {
    public let ritualKind: GreetingRitualKind
    public let sceneId: String
    public let mirrorPoseId: String?
    public let note: String?
    public let inReplyToBroadcastId: String?

    public init(
        ritualKind: GreetingRitualKind,
        sceneId: String,
        mirrorPoseId: String? = nil,
        note: String? = nil,
        inReplyToBroadcastId: String? = nil
    ) {
        self.ritualKind = ritualKind
        self.sceneId = sceneId
        self.mirrorPoseId = mirrorPoseId
        self.note = note
        self.inReplyToBroadcastId = inReplyToBroadcastId
    }
}

/// Calm weekly recap inside `+1 Broadcasts` (strictly `triggersPushAlert == false`).
public struct SundayDigestPayload: Equatable, Hashable, Sendable {
    public let weekStartIsoDate: String
    public let highlightsCount: Int
    public let friendDisplayNames: [String]
    public let summaryLine: String
    public let triggersPushAlert: Bool = false
    public let osBadgeDelta: Int = 0

    public init(
        weekStartIsoDate: String,
        highlightsCount: Int,
        friendDisplayNames: [String],
        summaryLine: String
    ) {
        self.weekStartIsoDate = weekStartIsoDate
        self.highlightsCount = highlightsCount
        self.friendDisplayNames = friendDisplayNames
        self.summaryLine = summaryLine
    }
}

/// Decrypted E2EE inner broadcast payload variants (`v1`) for Floor `+1 Broadcasts`.
public enum BroadcastInnerContent: Equatable, Hashable, Sendable {
    case circleMoment(CircleMomentPayload)
    case voicePostcard(VoicePostcardPayload)
    case statusNote(StatusNotePayload)
    case greetingRitual(GreetingRitualPayload)
    case sundayDigest(SundayDigestPayload)

    public var wireType: String {
        switch self {
        case .circleMoment: return "circle_moment"
        case .voicePostcard: return "voice_postcard"
        case .statusNote: return "status_note"
        case .greetingRitual: return "greeting_ritual"
        case .sundayDigest: return "sunday_digest"
        }
    }
}

/// Decrypted E2EE inner broadcast envelope (`v1`) after Signal Sender-Key authentication.
public struct BroadcastInnerEnvelope: Equatable, Hashable, Sendable {
    public let version: Int
    public let broadcastId: String
    public let sentAtMs: Int64
    public let expiresAtMs: Int64
    public let audienceSubsetId: String
    public let keyEpoch: Int
    public let content: BroadcastInnerContent

    public init(
        version: Int = BroadcastsPolicy.schemaVersion,
        broadcastId: String,
        sentAtMs: Int64,
        expiresAtMs: Int64,
        audienceSubsetId: String,
        keyEpoch: Int,
        content: BroadcastInnerContent
    ) {
        self.version = version
        self.broadcastId = broadcastId
        self.sentAtMs = sentAtMs
        self.expiresAtMs = expiresAtMs
        self.audienceSubsetId = audienceSubsetId
        self.keyEpoch = keyEpoch
        self.content = content
    }
}

/// Compact local reference stub (`<= 8,192` UTF-8 bytes) attaching a broadcast card preview to a
/// private 1:1 E2EE DM reply (zero public comments!).
public struct BroadcastDmReplyStub: Equatable, Hashable, Sendable {
    public let version: Int
    public let broadcastId: String
    public let recipientPeerId: String
    public let broadcastType: String
    public let previewSnippet: String
    public let mediaBlobId: String?
    public let thumbnailBase64: String?
    public let broadcastSentAtMs: Int64
    public let broadcastExpiresAtMs: Int64
    public let replyText: String
    public let createdAtMs: Int64
    public let targetThreadKind: String = "direct_1to1"
    public let allowsPublicComments: Bool = false

    public init(
        version: Int = BroadcastsPolicy.schemaVersion,
        broadcastId: String,
        recipientPeerId: String,
        broadcastType: String,
        previewSnippet: String,
        mediaBlobId: String?,
        thumbnailBase64: String?,
        broadcastSentAtMs: Int64,
        broadcastExpiresAtMs: Int64,
        replyText: String,
        createdAtMs: Int64
    ) {
        self.version = version
        self.broadcastId = broadcastId
        self.recipientPeerId = recipientPeerId
        self.broadcastType = broadcastType
        self.previewSnippet = previewSnippet
        self.mediaBlobId = mediaBlobId
        self.thumbnailBase64 = thumbnailBase64
        self.broadcastSentAtMs = broadcastSentAtMs
        self.broadcastExpiresAtMs = broadcastExpiresAtMs
        self.replyText = replyText
        self.createdAtMs = createdAtMs
    }

    public func toCanonicalJson() -> String {
        BroadcastsInnerCodec.encodeDmReplyStubJson(self)
    }

    public var utf8ByteLength: Int {
        toCanonicalJson().utf8.count
    }
}

/// Non-secret per-card widget item inside `WidgetBroadcastSnapshot`.
public struct WidgetBroadcastItem: Equatable, Hashable, Sendable {
    public let broadcastId: String
    public let senderDisplayName: String
    public let broadcastType: String
    public let captionPreview: String?
    public let sanitizedThumbnailFile: String?
    public let sentAtMs: Int64
    public let expiresAtMs: Int64

    public init(
        broadcastId: String,
        senderDisplayName: String,
        broadcastType: String,
        captionPreview: String?,
        sanitizedThumbnailFile: String?,
        sentAtMs: Int64,
        expiresAtMs: Int64
    ) {
        self.broadcastId = broadcastId
        self.senderDisplayName = senderDisplayName
        self.broadcastType = broadcastType
        self.captionPreview = captionPreview
        self.sanitizedThumbnailFile = sanitizedThumbnailFile
        self.sentAtMs = sentAtMs
        self.expiresAtMs = expiresAtMs
    }
}

/// Zero-vault-key snapshot written to App Group / Glance shared container.
public struct WidgetBroadcastSnapshot: Equatable, Hashable, Sendable {
    public let version: Int
    public let generatedAtMs: Int64
    public let nextExpiryAtMs: Int64?
    public let items: [WidgetBroadcastItem]
    public let containsVaultKeyMaterial: Bool = false

    public init(
        version: Int = BroadcastsPolicy.schemaVersion,
        generatedAtMs: Int64,
        nextExpiryAtMs: Int64?,
        items: [WidgetBroadcastItem]
    ) {
        self.version = version
        self.generatedAtMs = generatedAtMs
        self.nextExpiryAtMs = nextExpiryAtMs
        self.items = items
    }

    public func purgeExpired(nowMs: Int64) -> WidgetBroadcastSnapshot {
        let surviving = items.filter { nowMs < $0.expiresAtMs }
        return WidgetBroadcastSnapshot(
            version: version,
            generatedAtMs: nowMs,
            nextExpiryAtMs: surviving.map(\.expiresAtMs).min(),
            items: surviving
        )
    }

    public func toCanonicalJson() -> String {
        BroadcastsInnerCodec.encodeWidgetSnapshotJson(self)
    }

    public static func empty(nowMs: Int64) -> WidgetBroadcastSnapshot {
        WidgetBroadcastSnapshot(
            version: BroadcastsPolicy.schemaVersion,
            generatedAtMs: nowMs,
            nextExpiryAtMs: nil,
            items: []
        )
    }
}

/// Pure-core codec and validator for decrypted inner payloads, 1:1 DM reply stubs, and widgets.
public enum BroadcastsInnerCodec: Sendable {
    private static let allowedImageMimes: Set<String> = [
        "image/jpeg", "image/png", "image/webp", "image/heic", "image/avif"
    ]
    private static let allowedAudioMimes: Set<String> = [
        "audio/ogg", "audio/opus", "audio/mp4", "audio/x-m4a", "audio/aac", "audio/x-caf"
    ]
    private static let curatedRitualScenes: Set<String> = [
        "sunrise_bloom", "steaming_matcha", "gentle_rain",
        "paper_lanterns", "starry_window", "fireflies"
    ]
    private static let forbiddenWidgetSecretKeys: Set<String> = [
        "vault_key", "sqlcipher_key", "sender_key", "distribution_key",
        "chain_key", "private_key", "identity_key", "ciphertext",
        "sealed_header", "access_token", "refresh_token",
        "sender_id", "sender_device_id", "media_sha256"
    ]
    private static let allowedWidgetRootKeys: Set<String> = [
        "version", "generated_at_ms", "next_expiry_at_ms",
        "contains_vault_key_material", "items"
    ]
    private static let allowedWidgetItemKeys: Set<String> = [
        "broadcast_id", "sender_display_name", "broadcast_type",
        "caption_preview", "sanitized_thumbnail_file", "sent_at_ms", "expires_at_ms"
    ]

    /// Live keystroke cap for a Status Note draft: replaces newlines/tabs with spaces and caps
    /// length at `maxStatusNoteGraphemes` WITHOUT trimming trailing spaces while typing.
    /// Submit paths must still run `truncateStatusNote` / `validateStatusNote` (`sanitizeSingleLine`).
    public static func truncateStatusNoteDraft(_ raw: String) -> String {
        let clean = BroadcastGraphemes.sanitizeSingleLineDraft(raw)
        return BroadcastGraphemes.truncate(clean, maxGraphemes: BroadcastsPolicy.maxStatusNoteGraphemes)
    }

    public static func truncateStatusNote(_ raw: String) -> String {
        let clean = BroadcastGraphemes.sanitizeSingleLine(raw)
        return BroadcastGraphemes.truncate(clean, maxGraphemes: BroadcastsPolicy.maxStatusNoteGraphemes)
    }

    public static func validateStatusNote(
        _ rawText: String,
        moodEmoji: String? = nil
    ) -> BroadcastCodecResult<StatusNotePayload> {
        let clean = BroadcastGraphemes.sanitizeSingleLine(rawText)
        if clean.isEmpty { return .err("empty_status_note") }
        if BroadcastGraphemes.count(clean) > BroadcastsPolicy.maxStatusNoteGraphemes {
            return .err("status_note_too_long")
        }
        var cleanEmoji: String?
        if let moodEmoji {
            let trimmed = BroadcastGraphemes.sanitizeSingleLine(moodEmoji)
            if trimmed.isEmpty || BroadcastGraphemes.count(trimmed) != 1 {
                return .err("invalid_mood_emoji")
            }
            cleanEmoji = trimmed
        }
        return .ok(StatusNotePayload(text: clean, moodEmoji: cleanEmoji))
    }

    public static func sanitizeThumbnailFilename(_ raw: String?) -> String? {
        guard let raw else { return nil }
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        let bytes = Array(trimmed.utf8)
        guard !bytes.isEmpty && bytes.count <= 128 else { return nil }
        if trimmed == "." || trimmed == ".." || trimmed.contains("..") { return nil }
        let ok = bytes.allSatisfy { b in
            (b >= 0x41 && b <= 0x5A)
                || (b >= 0x61 && b <= 0x7A)
                || (b >= 0x30 && b <= 0x39)
                || b == 0x5F
                || b == 0x2E
                || b == 0x2D
        }
        return ok ? trimmed : nil
    }

    public static func validateEnvelope(
        _ envelope: BroadcastInnerEnvelope
    ) -> BroadcastCodecResult<BroadcastInnerEnvelope> {
        if envelope.version != BroadcastsPolicy.schemaVersion {
            return .err("unsupported_inner_version")
        }
        guard let cleanBid = BroadcastsPolicy.canonicalUuid(envelope.broadcastId) else {
            return .err("invalid_broadcast_id")
        }
        if envelope.sentAtMs <= 0 { return .err("invalid_sent_at") }
        let ttlMs = envelope.expiresAtMs - envelope.sentAtMs
        if ttlMs < BroadcastsPolicy.minBroadcastTtlMs || ttlMs > BroadcastsPolicy.maxBroadcastTtlMs {
            return .err("invalid_inner_expiry")
        }
        if !BroadcastsPolicy.isValidDistributionId(envelope.audienceSubsetId) {
            return .err("invalid_audience_subset_id")
        }
        if envelope.keyEpoch < 1 { return .err("invalid_key_epoch") }
        switch validateContent(envelope.content) {
        case .err(let code):
            return .err(code)
        case .ok(let validContent):
            return .ok(
                BroadcastInnerEnvelope(
                    version: envelope.version,
                    broadcastId: cleanBid,
                    sentAtMs: envelope.sentAtMs,
                    expiresAtMs: envelope.expiresAtMs,
                    audienceSubsetId: envelope.audienceSubsetId,
                    keyEpoch: envelope.keyEpoch,
                    content: validContent
                )
            )
        }
    }

    private static func validateContent(
        _ content: BroadcastInnerContent
    ) -> BroadcastCodecResult<BroadcastInnerContent> {
        switch content {
        case .circleMoment(let m):
            return validateCircleMoment(m).mapContent(BroadcastInnerContent.circleMoment)
        case .voicePostcard(let v):
            return validateVoicePostcard(v).mapContent(BroadcastInnerContent.voicePostcard)
        case .statusNote(let s):
            return validateStatusNote(s.text, moodEmoji: s.moodEmoji)
                .mapContent(BroadcastInnerContent.statusNote)
        case .greetingRitual(let g):
            return validateGreetingRitual(g).mapContent(BroadcastInnerContent.greetingRitual)
        case .sundayDigest(let d):
            return validateSundayDigest(d).mapContent(BroadcastInnerContent.sundayDigest)
        }
    }

    private static func validateCircleMoment(
        _ m: CircleMomentPayload
    ) -> BroadcastCodecResult<CircleMomentPayload> {
        guard let blobId = BroadcastsPolicy.canonicalUuid(m.mediaBlobId) else {
            return .err("invalid_media_blob_id")
        }
        let sha = m.mediaSha256.lowercased()
        if !BroadcastsPolicy.isValidSha256Hex(sha) { return .err("invalid_media_sha256") }
        let mime = m.mimeType.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        if !allowedImageMimes.contains(mime) { return .err("invalid_moment_mime") }
        if !(1...8_192).contains(m.widthPx) || !(1...8_192).contains(m.heightPx) {
            return .err("invalid_moment_dimensions")
        }
        var cleanCaption: String?
        if let raw = m.caption {
            let c = BroadcastGraphemes.sanitizeSingleLine(raw)
            if BroadcastGraphemes.count(c) > BroadcastsPolicy.maxCaptionGraphemes {
                return .err("moment_caption_too_long")
            }
            cleanCaption = c.isEmpty ? nil : c
        }
        var cleanThumb: String?
        if let rawThumb = m.thumbnailRef {
            guard let t = sanitizeThumbnailFilename(rawThumb) else {
                return .err("invalid_thumbnail_ref")
            }
            cleanThumb = t
        }
        return .ok(
            CircleMomentPayload(
                mediaBlobId: blobId,
                mediaSha256: sha,
                mimeType: mime,
                widthPx: m.widthPx,
                heightPx: m.heightPx,
                caption: cleanCaption,
                thumbnailRef: cleanThumb
            )
        )
    }

    private static func validateVoicePostcard(
        _ v: VoicePostcardPayload
    ) -> BroadcastCodecResult<VoicePostcardPayload> {
        guard let blobId = BroadcastsPolicy.canonicalUuid(v.mediaBlobId) else {
            return .err("invalid_media_blob_id")
        }
        let sha = v.mediaSha256.lowercased()
        if !BroadcastsPolicy.isValidSha256Hex(sha) { return .err("invalid_media_sha256") }
        let mime = v.mimeType.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        if !allowedAudioMimes.contains(mime) { return .err("invalid_voice_mime") }
        if v.durationMs < 1 { return .err("invalid_voice_duration") }
        if v.durationMs > BroadcastsPolicy.maxVoicePostcardDurationMs {
            return .err("voice_postcard_duration_exceeded")
        }
        if v.waveformSamples.isEmpty
            || v.waveformSamples.count > BroadcastsPolicy.maxVoiceWaveformSamples
            || v.waveformSamples.contains(where: { $0 < 0 || $0 > 100 })
        {
            return .err("invalid_waveform_samples")
        }
        var cleanHint: String?
        if let raw = v.transcriptHint {
            let c = BroadcastGraphemes.sanitizeSingleLine(raw)
            if BroadcastGraphemes.count(c) > BroadcastsPolicy.maxVoiceTranscriptGraphemes {
                return .err("voice_transcript_too_long")
            }
            cleanHint = c.isEmpty ? nil : c
        }
        var cleanKeyB64: String?
        if let rawKey = v.mediaKeyB64?.trimmingCharacters(in: .whitespacesAndNewlines), !rawKey.isEmpty {
            guard let decoded = BroadcastsPolicy.decodeStrictBase64(rawKey), decoded.count == 32 else {
                return .err("invalid_media_key")
            }
            cleanKeyB64 = rawKey
        }
        var cleanAttachmentId: String?
        if let rawAtt = v.mediaAttachmentId?.trimmingCharacters(in: .whitespacesAndNewlines), !rawAtt.isEmpty {
            guard let canonical = BroadcastsPolicy.canonicalUuid(rawAtt) else {
                return .err("invalid_media_attachment_id")
            }
            cleanAttachmentId = canonical
        }
        var cleanPlaintextBytes: Int64?
        if let bytes = v.mediaPlaintextBytes {
            guard (1...33_554_432).contains(bytes) else {
                return .err("invalid_media_plaintext_bytes")
            }
            cleanPlaintextBytes = bytes
        }
        return .ok(
            VoicePostcardPayload(
                mediaBlobId: blobId,
                mediaSha256: sha,
                mimeType: mime,
                durationMs: v.durationMs,
                waveformSamples: v.waveformSamples,
                transcriptHint: cleanHint,
                mediaKeyB64: cleanKeyB64,
                mediaAttachmentId: cleanAttachmentId,
                mediaPlaintextBytes: cleanPlaintextBytes
            )
        )
    }

    private static func validateGreetingRitual(
        _ g: GreetingRitualPayload
    ) -> BroadcastCodecResult<GreetingRitualPayload> {
        let rawScene = g.sceneId.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        if rawScene.isEmpty { return .err("invalid_ritual_scene") }
        let resolvedScene =
            curatedRitualScenes.contains(rawScene) ? rawScene : g.ritualKind.defaultSceneId
        if let pose = g.mirrorPoseId, !BroadcastsPolicy.isValidKindSlug(pose) {
            return .err("invalid_mirror_pose_id")
        }
        var cleanNote: String?
        if let rawNote = g.note {
            let c = BroadcastGraphemes.sanitizeSingleLine(rawNote)
            let lower = c.lowercased()
            if lower.contains("http://") || lower.contains("https://") || lower.contains("www.") {
                return .err("ritual_note_url_forbidden")
            }
            if BroadcastGraphemes.count(c) > BroadcastsPolicy.maxStatusNoteGraphemes {
                return .err("ritual_note_too_long")
            }
            cleanNote = c.isEmpty ? nil : c
        }
        var cleanReply: String?
        if let rawReply = g.inReplyToBroadcastId {
            guard let u = BroadcastsPolicy.canonicalUuid(rawReply) else {
                return .err("invalid_reply_to_broadcast_id")
            }
            cleanReply = u
        }
        return .ok(
            GreetingRitualPayload(
                ritualKind: g.ritualKind,
                sceneId: resolvedScene,
                mirrorPoseId: g.mirrorPoseId,
                note: cleanNote,
                inReplyToBroadcastId: cleanReply
            )
        )
    }

    private static func validateSundayDigest(
        _ d: SundayDigestPayload
    ) -> BroadcastCodecResult<SundayDigestPayload> {
        if !isIsoDate(d.weekStartIsoDate) { return .err("invalid_digest_week") }
        if !(0...100).contains(d.highlightsCount) {
            return .err("invalid_digest_highlights_count")
        }
        if d.friendDisplayNames.count > 12 { return .err("too_many_digest_friends") }
        let cleanNames = d.friendDisplayNames.compactMap { raw -> String? in
            let s = BroadcastGraphemes.truncate(
                BroadcastGraphemes.sanitizeSingleLine(raw), maxGraphemes: 32
            )
            return s.isEmpty ? nil : s
        }
        let cleanSummary = BroadcastGraphemes.sanitizeSingleLine(d.summaryLine)
        if cleanSummary.isEmpty
            || BroadcastGraphemes.count(cleanSummary) > BroadcastsPolicy.maxVoiceTranscriptGraphemes
        {
            return .err("invalid_digest_summary")
        }
        return .ok(
            SundayDigestPayload(
                weekStartIsoDate: d.weekStartIsoDate,
                highlightsCount: d.highlightsCount,
                friendDisplayNames: cleanNames,
                summaryLine: cleanSummary
            )
        )
    }

    private static func isIsoDate(_ raw: String) -> Bool {
        let b = Array(raw.utf8)
        guard b.count == 10, b[4] == 0x2D, b[7] == 0x2D else { return false }
        for i in [0, 1, 2, 3, 5, 6, 8, 9] where b[i] < 0x30 || b[i] > 0x39 {
            return false
        }
        return true
    }

    public static func encodeInnerEnvelopeJson(_ envelope: BroadcastInnerEnvelope) -> String {
        let contentObj: BroadcastJson
        switch envelope.content {
        case .circleMoment(let c):
            contentObj = .objVal([
                "type": .strVal("circle_moment"),
                "media_blob_id": .strVal(c.mediaBlobId),
                "media_sha256": .strVal(c.mediaSha256),
                "mime_type": .strVal(c.mimeType),
                "width_px": .intVal(Int64(c.widthPx)),
                "height_px": .intVal(Int64(c.heightPx)),
                "caption": c.caption.map(BroadcastJson.strVal) ?? .null,
                "thumbnail_ref": c.thumbnailRef.map(BroadcastJson.strVal) ?? .null
            ])
        case .voicePostcard(let c):
            var map: [String: BroadcastJson] = [
                "type": .strVal("voice_postcard"),
                "media_blob_id": .strVal(c.mediaBlobId),
                "media_sha256": .strVal(c.mediaSha256),
                "mime_type": .strVal(c.mimeType),
                "duration_ms": .intVal(c.durationMs),
                "waveform_samples": .arrVal(c.waveformSamples.map { .intVal(Int64($0)) }),
                "transcript_hint": c.transcriptHint.map(BroadcastJson.strVal) ?? .null
            ]
            if let k = c.mediaKeyB64 { map["media_key_b64"] = .strVal(k) }
            if let att = c.mediaAttachmentId { map["media_attachment_id"] = .strVal(att) }
            if let bytes = c.mediaPlaintextBytes { map["media_plaintext_bytes"] = .intVal(bytes) }
            contentObj = .objVal(map)
        case .statusNote(let c):
            contentObj = .objVal([
                "type": .strVal("status_note"),
                "text": .strVal(c.text),
                "mood_emoji": c.moodEmoji.map(BroadcastJson.strVal) ?? .null
            ])
        case .greetingRitual(let c):
            contentObj = .objVal([
                "type": .strVal("greeting_ritual"),
                "ritual_kind": .strVal(c.ritualKind.rawValue),
                "scene_id": .strVal(c.sceneId),
                "mirror_pose_id": c.mirrorPoseId.map(BroadcastJson.strVal) ?? .null,
                "note": c.note.map(BroadcastJson.strVal) ?? .null,
                "in_reply_to_broadcast_id": c.inReplyToBroadcastId.map(BroadcastJson.strVal) ?? .null
            ])
        case .sundayDigest(let c):
            contentObj = .objVal([
                "type": .strVal("sunday_digest"),
                "week_start_iso_date": .strVal(c.weekStartIsoDate),
                "highlights_count": .intVal(Int64(c.highlightsCount)),
                "friend_display_names": .arrVal(c.friendDisplayNames.map(BroadcastJson.strVal)),
                "summary_line": .strVal(c.summaryLine),
                "triggers_push_alert": .boolVal(false)
            ])
        }
        return BroadcastJson.objVal([
            "version": .intVal(Int64(envelope.version)),
            "broadcast_id": .strVal(envelope.broadcastId),
            "sent_at_ms": .intVal(envelope.sentAtMs),
            "expires_at_ms": .intVal(envelope.expiresAtMs),
            "audience_subset_id": .strVal(envelope.audienceSubsetId),
            "key_epoch": .intVal(Int64(envelope.keyEpoch)),
            "content": contentObj
        ]).toCanonicalJson()
    }

    public static func decodeInnerEnvelopeJson(
        _ rawJson: String
    ) -> BroadcastCodecResult<BroadcastInnerEnvelope> {
        guard case .objVal(let entries) = BroadcastJson.parse(rawJson) else {
            return .err("malformed_json")
        }
        guard let version = entries["version"]?.strictInt(),
            version == BroadcastsPolicy.schemaVersion
        else {
            return .err("unsupported_inner_version")
        }
        guard let bid = entries["broadcast_id"]?.strictString() else {
            return .err("invalid_broadcast_id")
        }
        guard let sentAt = entries["sent_at_ms"]?.strictInt64() else {
            return .err("invalid_sent_at")
        }
        guard let expiresAt = entries["expires_at_ms"]?.strictInt64() else {
            return .err("invalid_inner_expiry")
        }
        guard let subsetId = entries["audience_subset_id"]?.strictString() else {
            return .err("invalid_audience_subset_id")
        }
        guard let epoch = entries["key_epoch"]?.strictInt() else {
            return .err("invalid_key_epoch")
        }
        guard case .objVal(let contentEntries) = entries["content"] else {
            return .err("invalid_inner_content")
        }
        switch decodeInnerContent(contentEntries) {
        case .err(let code):
            return .err(code)
        case .ok(let content):
            return validateEnvelope(
                BroadcastInnerEnvelope(
                    version: version,
                    broadcastId: bid,
                    sentAtMs: sentAt,
                    expiresAtMs: expiresAt,
                    audienceSubsetId: subsetId,
                    keyEpoch: epoch,
                    content: content
                )
            )
        }
    }

    private static func decodeInnerContent(
        _ entries: [String: BroadcastJson]
    ) -> BroadcastCodecResult<BroadcastInnerContent> {
        switch entries["type"]?.strictString() {
        case "circle_moment": return decodeMomentContent(entries)
        case "voice_postcard": return decodeVoiceContent(entries)
        case "status_note": return decodeStatusContent(entries)
        case "greeting_ritual": return decodeRitualContent(entries)
        case "sunday_digest": return decodeDigestContent(entries)
        default: return .err("unknown_inner_content_type")
        }
    }

    private static func decodeMomentContent(
        _ entries: [String: BroadcastJson]
    ) -> BroadcastCodecResult<BroadcastInnerContent> {
        guard let blobId = entries["media_blob_id"]?.strictString() else {
            return .err("invalid_media_blob_id")
        }
        guard let sha = entries["media_sha256"]?.strictString() else {
            return .err("invalid_media_sha256")
        }
        guard let mime = entries["mime_type"]?.strictString() else {
            return .err("invalid_moment_mime")
        }
        guard let w = entries["width_px"]?.strictInt(),
            let h = entries["height_px"]?.strictInt()
        else {
            return .err("invalid_moment_dimensions")
        }
        guard case .ok(let caption) = optStr(entries, key: "caption", err: "invalid_caption"),
            case .ok(let thumb) = optStr(entries, key: "thumbnail_ref", err: "invalid_thumbnail_ref")
        else {
            return .err("invalid_thumbnail_ref")
        }
        return .ok(
            .circleMoment(
                CircleMomentPayload(
                    mediaBlobId: blobId,
                    mediaSha256: sha,
                    mimeType: mime,
                    widthPx: w,
                    heightPx: h,
                    caption: caption,
                    thumbnailRef: thumb
                )
            )
        )
    }

    private static func decodeVoiceContent(
        _ entries: [String: BroadcastJson]
    ) -> BroadcastCodecResult<BroadcastInnerContent> {
        guard let blobId = entries["media_blob_id"]?.strictString() else {
            return .err("invalid_media_blob_id")
        }
        guard let sha = entries["media_sha256"]?.strictString() else {
            return .err("invalid_media_sha256")
        }
        guard let mime = entries["mime_type"]?.strictString() else {
            return .err("invalid_voice_mime")
        }
        guard let dur = entries["duration_ms"]?.strictInt64() else {
            return .err("invalid_voice_duration")
        }
        guard case .arrVal(let arr) = entries["waveform_samples"] else {
            return .err("invalid_waveform_samples")
        }
        var samples: [Int] = []
        samples.reserveCapacity(arr.count)
        for s in arr {
            guard let v = s.strictInt() else { return .err("invalid_waveform_samples") }
            samples.append(v)
        }
        guard
            case .ok(let hint) = optStr(
                entries, key: "transcript_hint", err: "invalid_voice_transcript"
            )
        else {
            return .err("invalid_voice_transcript")
        }
        guard case .ok(let mediaKey) = optStr(entries, key: "media_key_b64", err: "invalid_media_key") else {
            return .err("invalid_media_key")
        }
        guard
            case .ok(let mediaAttachmentId) = optStr(
                entries, key: "media_attachment_id", err: "invalid_media_attachment_id"
            )
        else {
            return .err("invalid_media_attachment_id")
        }
        let mediaPlaintextBytes: Int64?
        if let rawBytes = entries["media_plaintext_bytes"], rawBytes != .null {
            guard let parsed = rawBytes.strictInt64() else {
                return .err("invalid_media_plaintext_bytes")
            }
            mediaPlaintextBytes = parsed
        } else {
            mediaPlaintextBytes = nil
        }
        return .ok(
            .voicePostcard(
                VoicePostcardPayload(
                    mediaBlobId: blobId,
                    mediaSha256: sha,
                    mimeType: mime,
                    durationMs: dur,
                    waveformSamples: samples,
                    transcriptHint: hint,
                    mediaKeyB64: mediaKey,
                    mediaAttachmentId: mediaAttachmentId,
                    mediaPlaintextBytes: mediaPlaintextBytes
                )
            )
        )
    }

    private static func decodeStatusContent(
        _ entries: [String: BroadcastJson]
    ) -> BroadcastCodecResult<BroadcastInnerContent> {
        guard let text = entries["text"]?.strictString() else {
            return .err("empty_status_note")
        }
        guard case .ok(let emoji) = optStr(entries, key: "mood_emoji", err: "invalid_mood_emoji")
        else {
            return .err("invalid_mood_emoji")
        }
        return validateStatusNote(text, moodEmoji: emoji)
            .mapContent(BroadcastInnerContent.statusNote)
    }

    private static func decodeRitualContent(
        _ entries: [String: BroadcastJson]
    ) -> BroadcastCodecResult<BroadcastInnerContent> {
        guard let kind = GreetingRitualKind.fromWire(entries["ritual_kind"]?.strictString()) else {
            return .err("invalid_ritual_kind")
        }
        guard let scene = entries["scene_id"]?.strictString() else {
            return .err("invalid_ritual_scene")
        }
        guard
            case .ok(let pose) = optStr(
                entries, key: "mirror_pose_id", err: "invalid_mirror_pose_id"
            )
        else {
            return .err("invalid_mirror_pose_id")
        }
        guard case .ok(let note) = optStr(entries, key: "note", err: "invalid_ritual_note") else {
            return .err("invalid_ritual_note")
        }
        guard
            case .ok(let replyTo) = optStr(
                entries, key: "in_reply_to_broadcast_id", err: "invalid_reply_to_broadcast_id"
            )
        else {
            return .err("invalid_reply_to_broadcast_id")
        }
        return .ok(
            .greetingRitual(
                GreetingRitualPayload(
                    ritualKind: kind,
                    sceneId: scene,
                    mirrorPoseId: pose,
                    note: note,
                    inReplyToBroadcastId: replyTo
                )
            )
        )
    }

    private static func decodeDigestContent(
        _ entries: [String: BroadcastJson]
    ) -> BroadcastCodecResult<BroadcastInnerContent> {
        if let pushVal = entries["triggers_push_alert"] {
            guard let push = pushVal.strictBool(), !push else {
                return .err("sunday_digest_push_forbidden")
            }
        }
        guard let week = entries["week_start_iso_date"]?.strictString() else {
            return .err("invalid_digest_week")
        }
        guard let count = entries["highlights_count"]?.strictInt() else {
            return .err("invalid_digest_highlights_count")
        }
        guard case .arrVal(let arr) = entries["friend_display_names"] else {
            return .err("invalid_digest_friends")
        }
        var names: [String] = []
        names.reserveCapacity(arr.count)
        for item in arr {
            guard let s = item.strictString() else { return .err("invalid_digest_friends") }
            names.append(s)
        }
        guard let summary = entries["summary_line"]?.strictString() else {
            return .err("invalid_digest_summary")
        }
        return .ok(
            .sundayDigest(
                SundayDigestPayload(
                    weekStartIsoDate: week,
                    highlightsCount: count,
                    friendDisplayNames: names,
                    summaryLine: summary
                )
            )
        )
    }

    public static func encodeDmReplyStubJson(_ stub: BroadcastDmReplyStub) -> String {
        BroadcastJson.objVal([
            "version": .intVal(Int64(stub.version)),
            "target_thread_kind": .strVal(stub.targetThreadKind),
            "allows_public_comments": .boolVal(false),
            "broadcast_id": .strVal(stub.broadcastId),
            "recipient_peer_id": .strVal(stub.recipientPeerId),
            "broadcast_type": .strVal(stub.broadcastType),
            "preview_snippet": .strVal(stub.previewSnippet),
            "media_blob_id": stub.mediaBlobId.map(BroadcastJson.strVal) ?? .null,
            "thumbnail_base64": stub.thumbnailBase64.map(BroadcastJson.strVal) ?? .null,
            "broadcast_sent_at_ms": .intVal(stub.broadcastSentAtMs),
            "broadcast_expires_at_ms": .intVal(stub.broadcastExpiresAtMs),
            "reply_text": .strVal(stub.replyText),
            "created_at_ms": .intVal(stub.createdAtMs)
        ]).toCanonicalJson()
    }

    public static func encodeWidgetSnapshotJson(_ snapshot: WidgetBroadcastSnapshot) -> String {
        let itemsArr: [BroadcastJson] = snapshot.items.map { item in
            .objVal([
                "broadcast_id": .strVal(item.broadcastId),
                "sender_display_name": .strVal(item.senderDisplayName),
                "broadcast_type": .strVal(item.broadcastType),
                "caption_preview": item.captionPreview.map(BroadcastJson.strVal) ?? .null,
                "sanitized_thumbnail_file": item.sanitizedThumbnailFile.map(BroadcastJson.strVal)
                    ?? .null,
                "sent_at_ms": .intVal(item.sentAtMs),
                "expires_at_ms": .intVal(item.expiresAtMs)
            ])
        }
        return BroadcastJson.objVal([
            "version": .intVal(Int64(snapshot.version)),
            "generated_at_ms": .intVal(snapshot.generatedAtMs),
            "next_expiry_at_ms": snapshot.nextExpiryAtMs.map(BroadcastJson.intVal) ?? .null,
            "contains_vault_key_material": .boolVal(false),
            "items": .arrVal(itemsArr)
        ]).toCanonicalJson()
    }

    static func checkWidgetJsonSafety(
        _ entries: [String: BroadcastJson],
        isRoot: Bool
    ) -> String? {
        let allowed = isRoot ? allowedWidgetRootKeys : allowedWidgetItemKeys
        for key in entries.keys {
            if forbiddenWidgetSecretKeys.contains(key.lowercased()) {
                return "widget_secret_material_forbidden"
            }
            if !allowed.contains(key) { return "unexpected_widget_field" }
        }
        return nil
    }

    private static func optStr(
        _ entries: [String: BroadcastJson],
        key: String,
        err: String
    ) -> BroadcastCodecResult<String?> {
        guard let v = entries[key] else { return .ok(nil) }
        if v == .null { return .ok(nil) }
        guard let s = v.strictString() else { return .err(err) }
        return .ok(s)
    }
}

private extension BroadcastCodecResult {
    func mapContent<U: Sendable>(_ transform: (T) -> U) -> BroadcastCodecResult<U> {
        switch self {
        case .ok(let v): return .ok(transform(v))
        case .err(let code): return .err(code)
        }
    }
}
