import Foundation

/// Normalized `0...1000` 2D point in top-left image coordinates.
public struct NormPoint: Equatable, Hashable, Sendable {
    public let x: Double
    public let y: Double

    public init(x: Double, y: Double) {
        self.x = x
        self.y = y
    }
}

/// Oriented quadrilateral bounding a recognized OCR text line in `0...1000` top-left image
/// coordinates. Preserves perspective tilt on angled street signs where axis-aligned boxes inflate
/// and overlap adjacent lines.
public struct OcrQuad: Equatable, Hashable, Sendable {
    public let topLeft: NormPoint
    public let topRight: NormPoint
    public let bottomRight: NormPoint
    public let bottomLeft: NormPoint

    public init(topLeft: NormPoint, topRight: NormPoint, bottomRight: NormPoint, bottomLeft: NormPoint) {
        self.topLeft = topLeft
        self.topRight = topRight
        self.bottomRight = bottomRight
        self.bottomLeft = bottomLeft
    }

    public static func fromAxisAligned(x1: Double, y1: Double, x2: Double, y2: Double) -> OcrQuad {
        OcrQuad(
            topLeft: NormPoint(x: x1, y: y1),
            topRight: NormPoint(x: x2, y: y1),
            bottomRight: NormPoint(x: x2, y: y2),
            bottomLeft: NormPoint(x: x1, y: y2))
    }

    public var lineWidth: Double {
        hypot(topRight.x - topLeft.x, topRight.y - topLeft.y)
    }

    public var lineHeight: Double {
        max(1.0, hypot(bottomLeft.x - topLeft.x, bottomLeft.y - topLeft.y))
    }

    public var center: NormPoint {
        NormPoint(
            x: (topLeft.x + topRight.x + bottomRight.x + bottomLeft.x) * 0.25,
            y: (topLeft.y + topRight.y + bottomRight.y + bottomLeft.y) * 0.25)
    }

    public var tiltAngleDegrees: Double {
        atan2(topRight.y - topLeft.y, topRight.x - topLeft.x) * 180.0 / Double.pi
    }

    public var axisAlignedBounds: PhotoVisionBox {
        let minX = min(topLeft.x, topRight.x, bottomRight.x, bottomLeft.x)
        let maxX = max(topLeft.x, topRight.x, bottomRight.x, bottomLeft.x)
        let minY = min(topLeft.y, topRight.y, bottomRight.y, bottomLeft.y)
        let maxY = max(topLeft.y, topRight.y, bottomRight.y, bottomLeft.y)
        return PhotoVisionBox(
            x1: Int(minX.rounded()),
            y1: Int(minY.rounded()),
            x2: Int(maxX.rounded()),
            y2: Int(maxY.rounded()))
    }

    /// Computes signed vertical gap along this line's normal vector (`> 0` means separated below,
    /// `< 0` means true vertical overlap). Eliminates false overlaps on tilted signs.
    public func perpendicularGap(to other: OcrQuad) -> Double {
        let len = max(1e-3, lineWidth)
        let ux = (topRight.x - topLeft.x) / len
        let uy = (topRight.y - topLeft.y) / len
        let nx = -uy
        let ny = ux
        let selfProj = [topLeft, topRight, bottomRight, bottomLeft].map { $0.x * nx + $0.y * ny }
        let otherProj = [other.topLeft, other.topRight, other.bottomRight, other.bottomLeft].map {
            $0.x * nx + $0.y * ny
        }
        return (otherProj.min() ?? 0) - (selfProj.max() ?? 0)
    }
}

/// Live viewport quadrilateral in logical points mapped from an `OcrQuad`.
public struct PhotoVisionViewportQuad: Equatable, Hashable, Sendable {
    public let topLeft: PhotoVisionPoint
    public let topRight: PhotoVisionPoint
    public let bottomRight: PhotoVisionPoint
    public let bottomLeft: PhotoVisionPoint

    public init(
        topLeft: PhotoVisionPoint,
        topRight: PhotoVisionPoint,
        bottomRight: PhotoVisionPoint,
        bottomLeft: PhotoVisionPoint
    ) {
        self.topLeft = topLeft
        self.topRight = topRight
        self.bottomRight = bottomRight
        self.bottomLeft = bottomLeft
    }

    public var center: PhotoVisionPoint {
        PhotoVisionPoint(
            x: (topLeft.x + topRight.x + bottomRight.x + bottomLeft.x) * 0.25,
            y: (topLeft.y + topRight.y + bottomRight.y + bottomLeft.y) * 0.25)
    }

    public var edgeWidth: Double {
        hypot(topRight.x - topLeft.x, topRight.y - topLeft.y)
    }

    public var edgeHeight: Double {
        hypot(bottomLeft.x - topLeft.x, bottomLeft.y - topLeft.y)
    }

    public var angleRadians: Double {
        atan2(topRight.y - topLeft.y, topRight.x - topLeft.x)
    }
}

public enum OcrTextRole: String, Equatable, Hashable, Sendable {
    case content
    case priceOrNumber
    case chromeMetadata
}

public struct OcrLineInput: Equatable, Hashable, Sendable {
    public let id: String
    public let text: String
    public let confidence: Double
    public let quad: OcrQuad
    public let script: String?

    public var box: PhotoVisionBox { quad.axisAlignedBounds }

    public init(id: String, text: String, confidence: Double, quad: OcrQuad, script: String? = nil) {
        self.id = id
        self.text = text
        self.confidence = confidence
        self.quad = quad
        self.script = script
    }
}

public struct MergedOcrBlock: Equatable, Hashable, Sendable {
    public let id: String
    public let text: String
    public let role: OcrTextRole
    public let lineCount: Int
    public let confidence: Double
    public let quad: OcrQuad
    public let bounds: PhotoVisionBox
    public let averageLineHeightNorm: Double
    public let script: String?

    public init(
        id: String,
        text: String,
        role: OcrTextRole,
        lineCount: Int,
        confidence: Double,
        quad: OcrQuad,
        bounds: PhotoVisionBox,
        averageLineHeightNorm: Double,
        script: String? = nil
    ) {
        self.id = id
        self.text = text
        self.role = role
        self.lineCount = lineCount
        self.confidence = confidence
        self.quad = quad
        self.bounds = bounds
        self.averageLineHeightNorm = averageLineHeightNorm
        self.script = script
    }
}

public struct BackgroundSampleStats: Equatable, Sendable {
    public let medianRgb: UInt32
    public let medianLuminance: Double
    public let luminanceStdDev: Double
    public let luminanceIqr: Double
    public let luminanceRange: Double

    public var isHeterogeneous: Bool {
        luminanceStdDev > 0.12 || (luminanceIqr > 0.14 && luminanceRange > 0.40)
    }

    public init(
        medianRgb: UInt32,
        medianLuminance: Double,
        luminanceStdDev: Double,
        luminanceIqr: Double,
        luminanceRange: Double
    ) {
        self.medianRgb = medianRgb
        self.medianLuminance = medianLuminance
        self.luminanceStdDev = luminanceStdDev
        self.luminanceIqr = luminanceIqr
        self.luminanceRange = luminanceRange
    }
}

public enum OverlayRenderStyle: String, Equatable, Sendable {
    case inPlaceMatchedCard
    case frostedTranslucentPill
    case minimalOutlineOrPeek
}

public struct OverlayAppearance: Equatable, Sendable {
    public let style: OverlayRenderStyle
    public let backdropArgb: UInt32
    public let inkArgb: UInt32
    public let contrastRatio: Double

    public init(style: OverlayRenderStyle, backdropArgb: UInt32, inkArgb: UInt32, contrastRatio: Double) {
        self.style = style
        self.backdropArgb = backdropArgb
        self.inkArgb = inkArgb
        self.contrastRatio = contrastRatio
    }
}

public enum ExpansionFitStatus: String, Equatable, Sendable {
    case fitsInline
    case shrunkToFit
    case wrappedInSlack
    case overflowCollision
}

public struct ExpansionFitResult: Equatable, Sendable {
    public let blockId: String
    public let status: ExpansionFitStatus
    public let fontScale: Double
    public let renderedLines: Int
    public let availableWidthNorm: Double
    public let availableHeightNorm: Double
    public let requiredWidthAtUnity: Double
    public let readableOnScreen: Bool

    public init(
        blockId: String,
        status: ExpansionFitStatus,
        fontScale: Double,
        renderedLines: Int,
        availableWidthNorm: Double,
        availableHeightNorm: Double,
        requiredWidthAtUnity: Double,
        readableOnScreen: Bool
    ) {
        self.blockId = blockId
        self.status = status
        self.fontScale = fontScale
        self.renderedLines = renderedLines
        self.availableWidthNorm = availableWidthNorm
        self.availableHeightNorm = availableHeightNorm
        self.requiredWidthAtUnity = requiredWidthAtUnity
        self.readableOnScreen = readableOnScreen
    }
}

public enum PhotoSceneMode: String, Equatable, Sendable {
    case textDocumentOrScreenshot
    case memeOrCaptionedPhoto
    case mixedPhoto
    case objectOnly
}

/// Scene-routed presentation strategy for on-demand photo OCR immersion.
public enum PhotoTextPresentationMode: String, Equatable, Hashable, Sendable {
    /// Clean screenshots and simple signs: oriented matched-backdrop cards with Hold-to-Reveal.
    case inlineOverlay
    /// Dense menus and overflowing documents: subtle highlight outlines + calm reading-order sheet.
    case sheet
    /// Busy memes and heterogeneous focal photos: translucent caption card / tap-to-peek only.
    case peekCaption
}

public struct CoexistencePlan: Equatable, Sendable {
    public let sceneMode: PhotoSceneMode
    public let keptObjects: [PhotoVisionTag]
    public let suppressedObjectIds: Set<String>
    public let resolvedPins: [PhotoVisionPinPlacement]
    public let activeTextBlocks: [MergedOcrBlock]

    public init(
        sceneMode: PhotoSceneMode,
        keptObjects: [PhotoVisionTag],
        suppressedObjectIds: Set<String>,
        resolvedPins: [PhotoVisionPinPlacement],
        activeTextBlocks: [MergedOcrBlock]
    ) {
        self.sceneMode = sceneMode
        self.keptObjects = keptObjects
        self.suppressedObjectIds = suppressedObjectIds
        self.resolvedPins = resolvedPins
        self.activeTextBlocks = activeTextBlocks
    }
}

/// Honest Apple Vision Rev 3 `.accurate` script capability status for a language pair.
public enum PhotoTextScriptSupportStatus: Equatable, Hashable, Sendable {
    case supported
    case partial(unsupportedLanguages: [String])
    case unsupported(unsupportedLanguages: [String])
}

/// Evaluated on-device OCR capability and scoped `recognitionLanguages` list.
public struct PhotoTextScriptSupport: Equatable, Hashable, Sendable {
    public let status: PhotoTextScriptSupportStatus
    public let recognitionLanguages: [String]
    public let unsupportedLanguages: [String]

    public var canRunOcr: Bool {
        switch status {
        case .supported, .partial:
            return !recognitionLanguages.isEmpty
        case .unsupported:
            return false
        }
    }

    public var isFullySupported: Bool {
        status == .supported && !recognitionLanguages.isEmpty
    }

    public init(
        status: PhotoTextScriptSupportStatus,
        recognitionLanguages: [String],
        unsupportedLanguages: [String]
    ) {
        self.status = status
        self.recognitionLanguages = recognitionLanguages
        self.unsupportedLanguages = unsupportedLanguages
    }
}
