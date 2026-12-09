import Foundation

/// Pure-Swift 2D point in viewport logical points.
public struct PhotoVisionPoint: Equatable, Hashable, Sendable {
    public let x: Double
    public let y: Double

    public static let zero = PhotoVisionPoint(x: 0, y: 0)

    public init(x: Double, y: Double) {
        self.x = x
        self.y = y
    }
}

/// Pure-Swift 2D size in viewport logical points.
public struct PhotoVisionSize: Equatable, Hashable, Sendable {
    public let width: Double
    public let height: Double

    public static let zero = PhotoVisionSize(width: 0, height: 0)

    public init(width: Double, height: Double) {
        self.width = max(0, width)
        self.height = max(0, height)
    }
}

/// Pure-Swift 2D rectangle in viewport logical points.
public struct PhotoVisionRect: Equatable, Hashable, Sendable {
    public let x: Double
    public let y: Double
    public let width: Double
    public let height: Double

    public static let zero = PhotoVisionRect(x: 0, y: 0, width: 0, height: 0)

    public init(x: Double, y: Double, width: Double, height: Double) {
        self.x = x
        self.y = y
        self.width = max(0, width)
        self.height = max(0, height)
    }

    public var minX: Double { x }
    public var minY: Double { y }
    public var maxX: Double { x + width }
    public var maxY: Double { y + height }
    public var midX: Double { x + width * 0.5 }
    public var midY: Double { y + height * 0.5 }

    public func intersects(_ other: PhotoVisionRect) -> Bool {
        minX < other.maxX && maxX > other.minX && minY < other.maxY && maxY > other.minY
    }

    public func contains(_ point: PhotoVisionPoint) -> Bool {
        point.x >= minX && point.x <= maxX && point.y >= minY && point.y <= maxY
    }
}

/// Live zoom, pan, and vertical swipe-to-dismiss transform applied to the full-screen photo.
public struct PhotoVisionViewportTransform: Equatable, Sendable {
    public let scale: Double
    public let offsetX: Double
    public let offsetY: Double
    public let dismissDragY: Double

    public static let identity = PhotoVisionViewportTransform(scale: 1, offsetX: 0, offsetY: 0, dismissDragY: 0)

    public init(scale: Double = 1, offsetX: Double = 0, offsetY: Double = 0, dismissDragY: Double = 0) {
        self.scale = scale
        self.offsetX = offsetX
        self.offsetY = offsetY
        self.dismissDragY = dismissDragY
    }
}

/// Input pin descriptor for 2D pill collision resolution.
public struct PhotoVisionPinInput: Equatable, Sendable {
    public let id: String
    public let anchor: PhotoVisionPoint
    public let pillSize: PhotoVisionSize
    public let priority: Int

    public init(id: String, anchor: PhotoVisionPoint, pillSize: PhotoVisionSize, priority: Int = 0) {
        self.id = id
        self.anchor = anchor
        self.pillSize = pillSize
        self.priority = priority
    }
}

/// Resolved viewport placement returning both true image anchor and collision-free pill center.
public struct PhotoVisionPinPlacement: Equatable, Sendable {
    public let id: String
    public let anchor: PhotoVisionPoint
    public let pillCenter: PhotoVisionPoint
    public let pillRect: PhotoVisionRect
    public let isNudged: Bool
    public let isVisibleInViewport: Bool

    public init(
        id: String,
        anchor: PhotoVisionPoint,
        pillCenter: PhotoVisionPoint,
        pillRect: PhotoVisionRect,
        isNudged: Bool,
        isVisibleInViewport: Bool
    ) {
        self.id = id
        self.anchor = anchor
        self.pillCenter = pillCenter
        self.pillRect = pillRect
        self.isNudged = isNudged
        self.isVisibleInViewport = isVisibleInViewport
    }
}

/// Geometry utilities mapping normalized `0...1000` photo vision coordinates onto live
/// scaled/panned viewport coordinates and resolving 2D pill collisions.
public enum PhotoVisionLayout {
    /// Calculates the `scaledToFit` rectangle of `imageSize` centered within `containerSize`.
    public static func fittedImageRect(
        imageSize: PhotoVisionSize,
        containerSize: PhotoVisionSize
    ) -> PhotoVisionRect {
        guard imageSize.width > 0, imageSize.height > 0,
            containerSize.width > 0, containerSize.height > 0
        else { return .zero }
        let scale = min(containerSize.width / imageSize.width, containerSize.height / imageSize.height)
        let width = imageSize.width * scale
        let height = imageSize.height * scale
        return PhotoVisionRect(
            x: (containerSize.width - width) * 0.5,
            y: (containerSize.height - height) * 0.5,
            width: width,
            height: height)
    }

    /// Maps a normalized `0...1000` anchor into live viewport coordinates matching SwiftUI's
    /// `.scaleEffect(scale, anchor: .center).offset(x: offsetX, y: offsetY + dismissDragY)`.
    public static func viewportPoint(
        for anchor: PhotoVisionAnchor,
        imageSize: PhotoVisionSize,
        containerSize: PhotoVisionSize,
        transform: PhotoVisionViewportTransform = .identity
    ) -> PhotoVisionPoint {
        let fitted = fittedImageRect(imageSize: imageSize, containerSize: containerSize)
        let baseX = fitted.x + (Double(anchor.x) / 1000.0) * fitted.width
        let baseY = fitted.y + (Double(anchor.y) / 1000.0) * fitted.height
        let centerX = containerSize.width * 0.5
        let centerY = containerSize.height * 0.5
        return PhotoVisionPoint(
            x: centerX + (baseX - centerX) * transform.scale + transform.offsetX,
            y: centerY + (baseY - centerY) * transform.scale + transform.offsetY + transform.dismissDragY)
    }

    /// Maps a normalized `0...1000` bounding box into a live viewport rectangle.
    public static func viewportRect(
        for box: PhotoVisionBox,
        imageSize: PhotoVisionSize,
        containerSize: PhotoVisionSize,
        transform: PhotoVisionViewportTransform = .identity
    ) -> PhotoVisionRect {
        let topLeft = viewportPoint(
            for: PhotoVisionAnchor(x: box.x1, y: box.y1),
            imageSize: imageSize, containerSize: containerSize, transform: transform)
        let bottomRight = viewportPoint(
            for: PhotoVisionAnchor(x: box.x2, y: box.y2),
            imageSize: imageSize, containerSize: containerSize, transform: transform)
        return PhotoVisionRect(
            x: min(topLeft.x, bottomRight.x),
            y: min(topLeft.y, bottomRight.y),
            width: abs(bottomRight.x - topLeft.x),
            height: abs(bottomRight.y - topLeft.y))
    }

    /// Resolves 2D floating-pill collisions inside `safeBounds`, returning both true anchors
    /// and nudged pill centers while keeping every pill strictly inside `safeBounds`.
    public static func resolvePinLayout(
        pins: [PhotoVisionPinInput],
        safeBounds: PhotoVisionRect,
        spacing: Double = 8.0,
        maxIterations: Int = 28
    ) -> [PhotoVisionPinPlacement] {
        guard !pins.isEmpty else { return [] }
        let visibilityBounds = PhotoVisionRect(
            x: safeBounds.x - 48,
            y: safeBounds.y - 48,
            width: safeBounds.width + 96,
            height: safeBounds.height + 96)

        let isVisible = pins.map { visibilityBounds.contains($0.anchor) }
        var centers = pins.map { clampCenter($0.anchor, size: $0.pillSize, inside: safeBounds) }

        for _ in 0..<max(1, maxIterations) {
            var movedAny = false
            for i in 0..<pins.count {
                guard isVisible[i] else { continue }
                for j in (i + 1)..<pins.count {
                    guard isVisible[j] else { continue }
                    let sizeA = pins[i].pillSize
                    let sizeB = pins[j].pillSize
                    let dx = centers[j].x - centers[i].x
                    let dy = centers[j].y - centers[i].y
                    let minSepX = (sizeA.width + sizeB.width) * 0.5 + spacing
                    let minSepY = (sizeA.height + sizeB.height) * 0.5 + spacing
                    let overlapX = minSepX - abs(dx)
                    let overlapY = minSepY - abs(dy)
                    guard overlapX > 0.01 && overlapY > 0.01 else { continue }

                    movedAny = true
                    let weightA: Double
                    let weightB: Double
                    if pins[i].priority > pins[j].priority {
                        weightA = 0.35
                        weightB = 0.65
                    } else if pins[j].priority > pins[i].priority {
                        weightA = 0.65
                        weightB = 0.35
                    } else {
                        weightA = 0.5
                        weightB = 0.5
                    }

                    // Prefer vertical separation when close because pills are wider than tall.
                    if overlapY <= overlapX * 1.15 {
                        let signY: Double = abs(dy) > 0.001 ? (dy > 0 ? 1.0 : -1.0) : 1.0
                        let push = overlapY + 0.5
                        let nextAy = centers[i].y - signY * push * weightA
                        let nextBy = centers[j].y + signY * push * weightB
                        centers[i] = clampCenter(
                            PhotoVisionPoint(x: centers[i].x, y: nextAy), size: sizeA, inside: safeBounds)
                        centers[j] = clampCenter(
                            PhotoVisionPoint(x: centers[j].x, y: nextBy), size: sizeB, inside: safeBounds)
                    } else {
                        let signX: Double = abs(dx) > 0.001 ? (dx > 0 ? 1.0 : -1.0) : 1.0
                        let push = overlapX + 0.5
                        let nextAx = centers[i].x - signX * push * weightA
                        let nextBx = centers[j].x + signX * push * weightB
                        centers[i] = clampCenter(
                            PhotoVisionPoint(x: nextAx, y: centers[i].y), size: sizeA, inside: safeBounds)
                        centers[j] = clampCenter(
                            PhotoVisionPoint(x: nextBx, y: centers[j].y), size: sizeB, inside: safeBounds)
                    }
                }
            }
            if !movedAny { break }
        }

        return pins.indices.map { idx in
            let pin = pins[idx]
            let center = centers[idx]
            let rect = PhotoVisionRect(
                x: center.x - pin.pillSize.width * 0.5,
                y: center.y - pin.pillSize.height * 0.5,
                width: pin.pillSize.width,
                height: pin.pillSize.height)
            let distance = hypot(center.x - pin.anchor.x, center.y - pin.anchor.y)
            return PhotoVisionPinPlacement(
                id: pin.id,
                anchor: pin.anchor,
                pillCenter: center,
                pillRect: rect,
                isNudged: distance > 10.0,
                isVisibleInViewport: isVisible[idx])
        }
    }

    private static func clampCenter(
        _ point: PhotoVisionPoint,
        size: PhotoVisionSize,
        inside bounds: PhotoVisionRect
    ) -> PhotoVisionPoint {
        let halfW = size.width * 0.5
        let halfH = size.height * 0.5
        let clampedX: Double
        if bounds.width <= size.width {
            clampedX = bounds.midX
        } else {
            clampedX = min(max(point.x, bounds.minX + halfW), bounds.maxX - halfW)
        }
        let clampedY: Double
        if bounds.height <= size.height {
            clampedY = bounds.midY
        } else {
            clampedY = min(max(point.y, bounds.minY + halfH), bounds.maxY - halfH)
        }
        return PhotoVisionPoint(x: clampedX, y: clampedY)
    }
}
