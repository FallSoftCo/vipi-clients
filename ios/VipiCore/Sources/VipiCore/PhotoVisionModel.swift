import Foundation

/// Kind of on-device photo tag detected by the receiver-side vision pipeline.
public enum PhotoVisionKind: String, Codable, Hashable, Sendable {
    case object
    case text
}

/// Normalized bounding box in `[0, 1000]` image coordinates (top-left origin),
/// guaranteed to satisfy `0 <= x1 < x2 <= 1000` and `0 <= y1 < y2 <= 1000`.
public struct PhotoVisionBox: Codable, Equatable, Hashable, Sendable {
    public let x1: Int
    public let y1: Int
    public let x2: Int
    public let y2: Int

    public init(x1: Int, y1: Int, x2: Int, y2: Int) {
        let clampedX1 = min(max(min(x1, x2), 0), 999)
        let clampedX2 = min(max(max(x1, x2), clampedX1 + 1), 1000)
        let clampedY1 = min(max(min(y1, y2), 0), 999)
        let clampedY2 = min(max(max(y1, y2), clampedY1 + 1), 1000)
        self.x1 = clampedX1
        self.y1 = clampedY1
        self.x2 = clampedX2
        self.y2 = clampedY2
    }

    public init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        let rawX1 = try container.decode(Int.self, forKey: .x1)
        let rawY1 = try container.decode(Int.self, forKey: .y1)
        let rawX2 = try container.decode(Int.self, forKey: .x2)
        let rawY2 = try container.decode(Int.self, forKey: .y2)
        self.init(x1: rawX1, y1: rawY1, x2: rawX2, y2: rawY2)
    }

    public var width: Int { x2 - x1 }
    public var height: Int { y2 - y1 }
    public var areaNormalized: Double { Double(width * height) / 1_000_000.0 }
    public var center: PhotoVisionAnchor { PhotoVisionAnchor(x: (x1 + x2) / 2, y: (y1 + y2) / 2) }

    private enum CodingKeys: String, CodingKey {
        case x1, y1, x2, y2
    }
}

/// Normalized anchor point in `[0, 1000]` image coordinates (top-left origin).
public struct PhotoVisionAnchor: Codable, Equatable, Hashable, Sendable {
    public let x: Int
    public let y: Int

    public init(x: Int, y: Int) {
        self.x = min(max(x, 0), 1000)
        self.y = min(max(y, 0), 1000)
    }

    public init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        let rawX = try container.decode(Int.self, forKey: .x)
        let rawY = try container.decode(Int.self, forKey: .y)
        self.init(x: rawX, y: rawY)
    }

    private enum CodingKeys: String, CodingKey {
        case x, y
    }
}

/// Single detected object or OCR text tag attached to a received photo.
public struct PhotoVisionTag: Codable, Equatable, Hashable, Identifiable, Sendable {
    public let id: String
    public let kind: PhotoVisionKind
    public let label: String
    public let score: Int
    public let bbox: PhotoVisionBox
    public let anchor: PhotoVisionAnchor
    public let pack: String?
    public let script: String?

    public init(
        id: String,
        kind: PhotoVisionKind,
        label: String,
        score: Int,
        bbox: PhotoVisionBox,
        anchor: PhotoVisionAnchor? = nil,
        pack: String? = nil,
        script: String? = nil
    ) {
        self.id = id
        self.kind = kind
        self.label = label
        self.score = min(max(score, 0), 100)
        self.bbox = bbox
        self.anchor = anchor ?? bbox.center
        self.pack = pack
        self.script = script
    }

    public init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        let id = try container.decode(String.self, forKey: .id)
        let kind = try container.decode(PhotoVisionKind.self, forKey: .kind)
        let label = try container.decode(String.self, forKey: .label)
        let score = try container.decode(Int.self, forKey: .score)
        let bbox = try container.decode(PhotoVisionBox.self, forKey: .bbox)
        let anchor = try container.decodeIfPresent(PhotoVisionAnchor.self, forKey: .anchor)
        let pack = try container.decodeIfPresent(String.self, forKey: .pack)
        let script = try container.decodeIfPresent(String.self, forKey: .script)
        self.init(
            id: id, kind: kind, label: label, score: score,
            bbox: bbox, anchor: anchor, pack: pack, script: script)
    }

    private enum CodingKeys: String, CodingKey {
        case id, kind, label, score, bbox, anchor, pack, script
    }
}

/// Encrypted-at-rest local metadata record describing on-device vision tags for one photo.
public struct PhotoVisionMetadata: Codable, Equatable, Sendable {
    public static let currentSchema = 1
    public static let appleVisionEngine = "apple-vision-v1"
    public static let coreMLDFineSigLIP2Engine = "dfine-siglip2-v1"

    public let schema: Int
    public let engine: String
    public let tags: [PhotoVisionTag]
    public let generatedAtEpochMs: Int64

    public init(
        schema: Int = PhotoVisionMetadata.currentSchema,
        engine: String,
        tags: [PhotoVisionTag],
        generatedAtEpochMs: Int64
    ) {
        self.schema = schema
        self.engine = engine
        self.tags = tags
        self.generatedAtEpochMs = generatedAtEpochMs
    }
}
