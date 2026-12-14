import SwiftUI
import VipiCore

enum PhotoVisionStyle {
    static let pillFill = Color(red: 0.08, green: 0.08, blue: 0.09, opacity: 0.80)
    static let peekTint = Color(red: 0.08, green: 0.08, blue: 0.09, opacity: 0.72)
    static let pillBorder = Color.white.opacity(0.18)
    static let warmAccent = Color(red: 0.96, green: 0.86, blue: 0.55)
}

struct PhotoTagBoundingBoxView: View {
    let rect: PhotoVisionRect

    var body: some View {
        RoundedRectangle(cornerRadius: 12, style: .continuous)
            .fill(PhotoVisionStyle.warmAccent.opacity(0.10))
            .overlay(
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .strokeBorder(PhotoVisionStyle.warmAccent.opacity(0.88), lineWidth: 1.75)
            )
            .shadow(color: .black.opacity(0.5), radius: 3)
            .frame(width: CGFloat(max(20.0, rect.width)), height: CGFloat(max(20.0, rect.height)))
            .position(x: CGFloat(rect.midX), y: CGFloat(rect.midY))
            .allowsHitTesting(false)
            .accessibilityHidden(true)
    }
}

struct PhotoTagLeaderView: View {
    let anchor: PhotoVisionPoint
    let pillCenter: PhotoVisionPoint
    let pillRect: PhotoVisionRect
    let staggerIndex: Int

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var appeared = false

    /// Terminates the leader line cleanly at the outer edge of the pill capsule so it never
    /// bleeds through the translucent pill fill.
    private var pillEdgePoint: CGPoint? {
        let dx = pillCenter.x - anchor.x
        let dy = pillCenter.y - anchor.y
        guard hypot(dx, dy) > 1.0 else { return nil }
        let expanded = PhotoVisionRect(
            x: pillRect.x - 1.0,
            y: pillRect.y - 1.0,
            width: pillRect.width + 2.0,
            height: pillRect.height + 2.0)
        guard !expanded.contains(anchor) else { return nil }
        let halfW = expanded.width * 0.5
        let halfH = expanded.height * 0.5
        let tx = abs(dx) > 1e-4 ? halfW / abs(dx) : .infinity
        let ty = abs(dy) > 1e-4 ? halfH / abs(dy) : .infinity
        let tExit = min(1.0, min(tx, ty))
        return CGPoint(x: pillCenter.x - dx * tExit, y: pillCenter.y - dy * tExit)
    }

    var body: some View {
        ZStack {
            if let endPoint = pillEdgePoint {
                let startPoint = CGPoint(x: anchor.x, y: anchor.y)
                Path { path in
                    path.move(to: startPoint)
                    path.addLine(to: endPoint)
                }
                .stroke(Color.black.opacity(0.45), style: StrokeStyle(lineWidth: 2.5, lineCap: .round))

                Path { path in
                    path.move(to: startPoint)
                    path.addLine(to: endPoint)
                }
                .stroke(Color.white.opacity(0.48), style: StrokeStyle(lineWidth: 1.0, lineCap: .round))
            }

            Circle()
                .fill(Color.white.opacity(0.92))
                .frame(width: 6, height: 6)
                .overlay(Circle().strokeBorder(Color.black.opacity(0.55), lineWidth: 1))
                .position(x: CGFloat(anchor.x), y: CGFloat(anchor.y))
        }
        .opacity(appeared ? 1 : 0)
        .allowsHitTesting(false)
        .accessibilityHidden(true)
        .task(id: staggerIndex) {
            if reduceMotion {
                withAnimation(VipiMotion.reducedFade) { appeared = true }
                return
            }
            appeared = false
            let delay = PhotoVisionPinStagger.delaySeconds(forIndex: staggerIndex, reduceMotion: false)
            if delay > 0 {
                do { try await Task.sleep(for: .seconds(delay)) } catch { return }
            }
            guard !Task.isCancelled else { return }
            withAnimation(VipiMotion.snappy) {
                appeared = true
            }
        }
    }
}

struct PhotoTagPeekCard: View {
    let resolved: ResolvedPhotoTag
    let pillPlacement: PhotoVisionPinPlacement
    let safeBounds: PhotoVisionRect

    @State private var measuredSize = CGSize(width: 200, height: 72)

    private var cardPosition: CGPoint {
        let cardW = Double(measuredSize.width)
        let cardH = Double(measuredSize.height)
        let halfW = cardW * 0.5
        let halfH = cardH * 0.5
        let minX = safeBounds.minX + halfW
        let maxX = safeBounds.maxX - halfW
        let clampedX = minX <= maxX ? min(max(pillPlacement.pillCenter.x, minX), maxX) : safeBounds.midX
        let spaceAbove = pillPlacement.pillRect.minY - safeBounds.minY
        let showAbove = spaceAbove >= cardH + 18.0
        let preferredY =
            showAbove
            ? (pillPlacement.pillRect.minY - halfH - 14.0)
            : (pillPlacement.pillRect.maxY + halfH + 14.0)
        let minY = safeBounds.minY + halfH
        let maxY = safeBounds.maxY - halfH
        let clampedY = minY <= maxY ? min(max(preferredY, minY), maxY) : safeBounds.midY
        return CGPoint(x: clampedX, y: clampedY)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(verbatim: resolved.targetText)
                .font(.headline.weight(.semibold))
                .foregroundStyle(.white)
                .lineLimit(2)

            if let reading = resolved.reading, !reading.isEmpty {
                Text(verbatim: reading)
                    .font(.footnote.weight(.medium))
                    .foregroundStyle(PhotoVisionStyle.warmAccent)
                    .lineLimit(2)
            }

            if let known = resolved.knownText, !known.isEmpty {
                Text(verbatim: known)
                    .font(.subheadline)
                    .foregroundStyle(.white.opacity(0.86))
                    .lineLimit(2)
            } else if resolved.reading == nil {
                Text(
                    resolved.tag.kind == .text
                        ? String(localized: "Text in photo")
                        : String(localized: "Detected object")
                )
                .font(.caption)
                .foregroundStyle(.white.opacity(0.68))
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
        .frame(
            minWidth: 140,
            maxWidth: CGFloat(min(260.0, max(160.0, safeBounds.width - 24.0))),
            alignment: .leading
        )
        .background {
            ZStack {
                RoundedRectangle(cornerRadius: 14, style: .continuous).fill(.ultraThinMaterial)
                RoundedRectangle(cornerRadius: 14, style: .continuous).fill(PhotoVisionStyle.peekTint)
            }
        }
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(Color.white.opacity(0.22), lineWidth: 0.75)
        )
        .shadow(color: Color.black.opacity(0.42), radius: 12, y: 4)
        .onGeometryChange(for: CGSize.self) {
            $0.size
        } action: { newSize in
            if abs(measuredSize.width - newSize.width) > 0.5 || abs(measuredSize.height - newSize.height) > 0.5 {
                measuredSize = newSize
            }
        }
        .position(cardPosition)
        .allowsHitTesting(false)
        .accessibilityElement(children: .combine)
    }
}
