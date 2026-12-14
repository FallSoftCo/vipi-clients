import Foundation

/// Pure-Swift layout, line-merging, background-contrast, text-expansion overflow, scene-routing,
/// script-capability gating, and object-pin coexistence engine for on-demand photo OCR immersion.
public enum PhotoTextOverlayLayout {
    public static let minFontScale = 0.78
    public static let inlineFitScaleFloor = 0.85
    public static let minReadableScreenPx = 10.0
    public static let textHeavyBlockThreshold = 6
    public static let textHeavyCoverageThreshold = 0.14
    public static let sheetBlockCountThreshold = 8

    /// Empirically verified Apple Vision Revision 3 `.accurate` hard-fail scripts that either emit
    /// blank whitespace or Latin homoglyph gibberish. Gated honestly to avoid false promises.
    public static let appleVisionHardFailLanguages: Set<String> = [
        "bn", "el", "gu", "hi", "ka", "kn", "mr", "ta", "te", "he"
    ]

    /// Standard Apple Vision Revision 3 `.accurate` language tags used as reference defaults.
    public static let defaultAppleVisionRev3Languages: [String] = [
        "en-US", "fr-FR", "it-IT", "de-DE", "es-ES", "pt-BR",
        "zh-Hans", "zh-Hant", "yue-Hans", "yue-Hant",
        "ko-KR", "ja-JP", "ru-RU", "uk-UA", "th-TH", "vi-VT",
        "ar-SA", "ars-SA", "tr-TR", "id-ID", "cs-CZ", "da-DK",
        "nl-NL", "no-NO", "nn-NO", "nb-NO", "ms-MY", "pl-PL", "ro-RO", "sv-SE"
    ]

    private static let containerObjectLabels: Set<String> = [
        "document", "structure", "book", "notebook", "magazine", "newspaper",
        "paper", "poster", "sign", "street sign", "traffic sign", "stop sign", "neon sign",
        "billboard", "signboard", "menu", "menu board", "placard", "banner", "whiteboard",
        "chalkboard", "picture frame", "monitor", "computer monitor", "television",
        "smartphone", "tablet", "laptop", "text", "receipt", "card", "page", "label"
    ]

    private static let priceAllowedChars = CharacterSet(charactersIn: "0123456789.,:/+-–—€$£¥₩₹%° ")

    // MARK: - Apple Vision Script Gate & Scoped Language List

    public static func canonicalLanguageCode(_ identifier: String) -> String {
        let primary =
            identifier
            .replacingOccurrences(of: "_", with: "-")
            .lowercased()
            .split(separator: "-")
            .first
            .map(String.init) ?? identifier.lowercased()
        switch primary {
        case "nb", "nn": return "no"
        case "iw": return "he"
        case "in": return "id"
        case "fil": return "tl"
        default: return primary
        }
    }

    public static func isAppleVisionSupportedLanguage(_ code: String) -> Bool {
        let canonical = canonicalLanguageCode(code)
        guard !canonical.isEmpty else { return false }
        return !appleVisionHardFailLanguages.contains(canonical)
    }

    /// Evaluates Apple Vision Rev 3 `.accurate` support for `(practiceLanguage, nativeLanguage)` and
    /// computes a fast scoped `recognitionLanguages` list (`[practice, native, "en-US"]` intersected
    /// with `supportedVisionLanguages`), avoiding unconstrained 5-script auto-detect stalls.
    public static func assessScriptSupport(
        practiceLanguage: String,
        nativeLanguage: String,
        supportedVisionLanguages: [String] = defaultAppleVisionRev3Languages
    ) -> PhotoTextScriptSupport {
        let practice = canonicalLanguageCode(practiceLanguage)
        let native = canonicalLanguageCode(nativeLanguage)

        var unsupported: [String] = []
        for code in [practice, native] where !code.isEmpty {
            if appleVisionHardFailLanguages.contains(code), !unsupported.contains(code) {
                unsupported.append(code)
            }
        }

        let practiceUnsupported = appleVisionHardFailLanguages.contains(practice)
        let nativeUnsupported = appleVisionHardFailLanguages.contains(native)
        if practiceUnsupported && nativeUnsupported {
            return PhotoTextScriptSupport(
                status: .unsupported(unsupportedLanguages: unsupported),
                recognitionLanguages: [],
                unsupportedLanguages: unsupported)
        }

        let scoped = scopedRecognitionLanguages(
            practice: practiceUnsupported ? nil : practice,
            native: nativeUnsupported ? nil : native,
            supportedVisionLanguages: supportedVisionLanguages)

        if scoped.isEmpty {
            return PhotoTextScriptSupport(
                status: .unsupported(unsupportedLanguages: unsupported),
                recognitionLanguages: [],
                unsupportedLanguages: unsupported)
        }
        if !unsupported.isEmpty {
            return PhotoTextScriptSupport(
                status: .partial(unsupportedLanguages: unsupported),
                recognitionLanguages: scoped,
                unsupportedLanguages: unsupported)
        }
        return PhotoTextScriptSupport(
            status: .supported,
            recognitionLanguages: scoped,
            unsupportedLanguages: [])
    }

    private static func scopedRecognitionLanguages(
        practice: String?,
        native: String?,
        supportedVisionLanguages: [String]
    ) -> [String] {
        guard !supportedVisionLanguages.isEmpty else { return [] }
        var out: [String] = []

        func appendIfSupported(_ tag: String) {
            if let exact = supportedVisionLanguages.first(where: { $0.caseInsensitiveCompare(tag) == .orderedSame }),
                !out.contains(exact)
            {
                out.append(exact)
            }
        }

        func appendMatches(for code: String) {
            guard !code.isEmpty else { return }
            switch code {
            case "zh":
                appendIfSupported("zh-Hans")
                appendIfSupported("zh-Hant")
            case "no":
                if let match = supportedVisionLanguages.first(where: {
                    let prefix = $0.lowercased().split(separator: "-").first.map(String.init)
                    return prefix == "no" || prefix == "nb"
                }) {
                    appendIfSupported(match)
                }
            case "be", "bg", "mk":
                // Cyrillic languages without dedicated Vision tags recognize cleanly via ru-RU / uk-UA.
                appendIfSupported("ru-RU")
                if code == "be" { appendIfSupported("uk-UA") }
            case "fa", "ur":
                // Perso-Arabic script fallback through ar-SA.
                appendIfSupported("ar-SA")
            default:
                if let match = supportedVisionLanguages.first(where: {
                    $0.lowercased().split(separator: "-").first.map(String.init) == code
                }) {
                    appendIfSupported(match)
                }
            }
        }

        if let practice { appendMatches(for: practice) }
        if let native, native != practice { appendMatches(for: native) }
        appendIfSupported("en-US")
        if out.isEmpty {
            appendMatches(for: "en")
        }
        return out
    }

    // MARK: - Line Role Classification & Paragraph Merging

    public static func classifyLineRole(_ line: OcrLineInput) -> OcrTextRole {
        let trimmed =
            line.text
            .components(separatedBy: .whitespacesAndNewlines)
            .filter { !$0.isEmpty }
            .joined(separator: " ")
        if trimmed.isEmpty { return .chromeMetadata }
        let hasLetter = trimmed.unicodeScalars.contains { CharacterSet.letters.contains($0) }
        if !hasLetter || trimmed.unicodeScalars.allSatisfy({ priceAllowedChars.contains($0) }) {
            return .priceOrNumber
        }
        let lower = trimmed.lowercased()
        if trimmed.hasPrefix("@") || lower == "post" || lower == "post your reply"
            || (lower.contains("replies") && lower.contains("likes"))
            || (lower.contains("views") && trimmed.contains("•"))
            || (trimmed.range(of: #"^\d{1,2}:\d{2}(\s?[AP]M)?$"#, options: [.regularExpression, .caseInsensitive])
                != nil)
            || (trimmed.range(of: #"^\d+G\s+\d+%$"#, options: [.regularExpression, .caseInsensitive]) != nil)
        {
            return .chromeMetadata
        }
        if trimmed.count <= 2 && trimmed == trimmed.uppercased() && line.confidence < 0.75 {
            return .chromeMetadata
        }
        if trimmed.contains("•") && trimmed.contains(where: { $0 == "@" || $0.isNumber })
            && line.quad.lineHeight < 22.0
        {
            return .chromeMetadata
        }
        return .content
    }

    public static func mergeLines(_ lines: [OcrLineInput]) -> [MergedOcrBlock] {
        guard !lines.isEmpty else { return [] }
        let roles = lines.map(classifyLineRole)
        let sortedIndices = lines.indices.sorted { a, b in
            let rowA = Int((lines[a].quad.topLeft.y / 25.0).rounded())
            let rowB = Int((lines[b].quad.topLeft.y / 25.0).rounded())
            return rowA != rowB ? rowA < rowB : lines[a].quad.topLeft.x < lines[b].quad.topLeft.x
        }
        let priceRows = lines.indices.filter { roles[$0] == .priceOrNumber }.map { lines[$0] }

        func hasPriceOnSameRow(_ line: OcrLineInput) -> Bool {
            let cy = line.quad.center.y
            let halfH = line.quad.lineHeight * 0.9
            return priceRows.contains { price in
                abs(price.quad.center.y - cy) <= halfH && price.quad.topLeft.x > line.quad.topRight.x
            }
        }

        var used = [Bool](repeating: false, count: lines.count)
        var out: [MergedOcrBlock] = []
        var blockIdx = 0

        for i in sortedIndices {
            if used[i] { continue }
            used[i] = true
            let first = lines[i]
            let role = roles[i]
            var group = [first]

            if role == .content {
                var currentRightEdge = first.quad.lineWidth
                while true {
                    let last = group.last!
                    let lastH = last.quad.lineHeight
                    let lastHasPrice = hasPriceOnSameRow(last)
                    var mergedNext = false

                    for j in sortedIndices {
                        if used[j] || roles[j] != .content { continue }
                        let cand = lines[j]
                        if hasPriceOnSameRow(cand) { continue }

                        let perpGap = last.quad.perpendicularGap(to: cand.quad)
                        let heightRatio = cand.quad.lineHeight / lastH
                        let angleDiff = abs(cand.quad.tiltAngleDegrees - last.quad.tiltAngleDegrees)
                        let leftDiff = abs(cand.quad.topLeft.x - group[0].quad.topLeft.x)
                        let rightDiff = abs(cand.quad.topRight.x - group[0].quad.topRight.x)
                        let xOverlap =
                            min(last.quad.axisAlignedBounds.x2, cand.quad.axisAlignedBounds.x2)
                            - max(last.quad.axisAlignedBounds.x1, cand.quad.axisAlignedBounds.x1)
                        let minW = min(last.quad.lineWidth, cand.quad.lineWidth)

                        let tightWrap = perpGap <= lastH * 0.35
                        let heightOk =
                            tightWrap
                            ? (heightRatio >= 0.72 && heightRatio <= 1.38)
                            : (heightRatio >= 0.78 && heightRatio <= 1.28)
                        let geometryOk =
                            perpGap >= -lastH * 0.15 && perpGap <= lastH * 0.65
                            && heightOk
                            && angleDiff <= 8.0
                            && (leftDiff <= 38.0 || rightDiff <= 38.0)
                            && Double(xOverlap) >= minW * 0.30

                        guard geometryOk else { continue }

                        let lastTrim = last.text.trimmingCharacters(in: .whitespacesAndNewlines)
                        let terminalPunct = lastTrim.last.map { ".!?。！？".contains($0) } ?? false
                        if terminalPunct && perpGap > lastH * 0.35 { continue }
                        if lastHasPrice { continue }
                        if last.quad.lineWidth < cand.quad.lineWidth * 0.85 && heightRatio < 0.94 { continue }

                        let candTrim = cand.text.trimmingCharacters(in: .whitespacesAndNewlines)
                        let firstWordLen = max(2, candTrim.prefix(while: { !$0.isWhitespace }).count)
                        let estCharW = cand.quad.lineWidth / Double(max(1, candTrim.count))
                        let estFirstWordW = Double(firstWordLen) * estCharW
                        if group.count >= 2 && last.quad.lineWidth + estFirstWordW * 1.15 < currentRightEdge * 0.90 {
                            continue
                        }

                        group.append(cand)
                        used[j] = true
                        currentRightEdge = max(currentRightEdge, cand.quad.lineWidth)
                        mergedNext = true
                        break
                    }
                    if !mergedNext { break }
                }
            }

            let minX = group.map(\.box.x1).min() ?? 0
            let minY = group.map(\.box.y1).min() ?? 0
            let maxX = group.map(\.box.x2).max() ?? 1
            let maxY = group.map(\.box.y2).max() ?? 1
            let combinedQuad: OcrQuad =
                group.count == 1
                ? group[0].quad
                : OcrQuad.fromAxisAligned(
                    x1: Double(minX), y1: Double(minY), x2: Double(maxX), y2: Double(maxY))
            let joinedText = group.map { $0.text.trimmingCharacters(in: .whitespacesAndNewlines) }.joined(
                separator: " ")
            let avgConf = group.map(\.confidence).reduce(0, +) / Double(group.count)
            let avgH = group.map(\.quad.lineHeight).reduce(0, +) / Double(group.count)
            out.append(
                MergedOcrBlock(
                    id: "ocr-blk-\(blockIdx)",
                    text: joinedText,
                    role: role,
                    lineCount: group.count,
                    confidence: avgConf,
                    quad: combinedQuad,
                    bounds: PhotoVisionBox(x1: minX, y1: minY, x2: maxX, y2: maxY),
                    averageLineHeightNorm: avgH,
                    script: group.compactMap(\.script).first))
            blockIdx += 1
        }
        return out
    }

    // MARK: - Background Sampling & WCAG AA Overlay Appearance

    public static func analyzeBackgroundSamples(_ argbSamples: [UInt32]) -> BackgroundSampleStats {
        guard !argbSamples.isEmpty else {
            return BackgroundSampleStats(
                medianRgb: 0xFF14_1418, medianLuminance: 0.01,
                luminanceStdDev: 0, luminanceIqr: 0, luminanceRange: 0)
        }
        var rs: [Int] = []
        var gs: [Int] = []
        var bs: [Int] = []
        var lums: [Double] = []
        rs.reserveCapacity(argbSamples.count)
        gs.reserveCapacity(argbSamples.count)
        bs.reserveCapacity(argbSamples.count)
        lums.reserveCapacity(argbSamples.count)

        for c in argbSamples {
            let r = Int((c >> 16) & 0xFF)
            let g = Int((c >> 8) & 0xFF)
            let b = Int(c & 0xFF)
            rs.append(r)
            gs.append(g)
            bs.append(b)
            lums.append(relativeLuminance(r: r, g: g, b: b))
        }
        rs.sort()
        gs.sort()
        bs.sort()
        lums.sort()
        let mid = argbSamples.count / 2
        let medR = rs[mid]
        let medG = gs[mid]
        let medB = bs[mid]
        let medLum = relativeLuminance(r: medR, g: medG, b: medB)
        let q25 = lums[min(lums.count - 1, max(0, Int(Double(lums.count) * 0.25)))]
        let q75 = lums[min(lums.count - 1, max(0, Int(Double(lums.count) * 0.75)))]
        let mean = lums.reduce(0, +) / Double(lums.count)
        let variance = lums.reduce(0.0) { $0 + ($1 - mean) * ($1 - mean) } / Double(lums.count)
        let rgb: UInt32 = (0xFF << 24) | (UInt32(medR) << 16) | (UInt32(medG) << 8) | UInt32(medB)
        return BackgroundSampleStats(
            medianRgb: rgb,
            medianLuminance: medLum,
            luminanceStdDev: sqrt(variance),
            luminanceIqr: q75 - q25,
            luminanceRange: (lums.last ?? 0) - (lums.first ?? 0))
    }

    public static func chooseOverlayStyle(
        stats: BackgroundSampleStats,
        isMemeCaption: Bool = false
    ) -> OverlayAppearance {
        if isMemeCaption && stats.isHeterogeneous {
            return OverlayAppearance(
                style: .minimalOutlineOrPeek,
                backdropArgb: 0xCF14_1418,
                inkArgb: 0xFFFF_FFFF,
                contrastRatio: contrastRatio(0.01, 1.0))
        }
        if stats.isHeterogeneous {
            return OverlayAppearance(
                style: .frostedTranslucentPill,
                backdropArgb: 0xD114_1418,
                inkArgb: 0xFFFF_FFFF,
                contrastRatio: contrastRatio(0.01, 1.0))
        }
        var r = Int((stats.medianRgb >> 16) & 0xFF)
        var g = Int((stats.medianRgb >> 8) & 0xFF)
        var b = Int(stats.medianRgb & 0xFF)
        var lum = stats.medianLuminance

        let darkInkLum = relativeLuminance(r: 0x10, g: 0x10, b: 0x14)
        let whiteContrast = contrastRatio(lum, 1.0)
        let darkContrast = contrastRatio(lum, darkInkLum)
        let useWhiteInk = whiteContrast >= darkContrast
        let ink: UInt32 = useWhiteInk ? 0xFFFF_FFFF : 0xFF10_1014
        let inkLum = useWhiteInk ? 1.0 : darkInkLum
        var ratio = max(whiteContrast, darkContrast)

        // Guarantee WCAG AA (>= 4.5:1) even on mid-gray backdrops by nudging backdrop lightness slightly.
        var attempts = 0
        while ratio < 4.5 && attempts < 12 {
            if useWhiteInk {
                r = max(0, r - 12)
                g = max(0, g - 12)
                b = max(0, b - 12)
            } else {
                r = min(255, r + 12)
                g = min(255, g + 12)
                b = min(255, b + 12)
            }
            lum = relativeLuminance(r: r, g: g, b: b)
            ratio = contrastRatio(lum, inkLum)
            attempts += 1
        }

        let matchedBackdrop: UInt32 = (0xF2 << 24) | (UInt32(r) << 16) | (UInt32(g) << 8) | UInt32(b)
        return OverlayAppearance(
            style: .inPlaceMatchedCard,
            backdropArgb: matchedBackdrop,
            inkArgb: ink,
            contrastRatio: ratio)
    }

    // MARK: - Text Expansion & Scene Routing

    public static func solveTextExpansionLayout(
        blocks: [MergedOcrBlock],
        expansionRatios: [String: Double],
        viewportImageHeightPx: Double,
        minFontScale: Double = minFontScale,
        minReadablePx: Double = minReadableScreenPx
    ) -> [ExpansionFitResult] {
        let contentBlocks = blocks.filter { $0.role == .content }
        return contentBlocks.map { block in
            let ratio = expansionRatios[block.id] ?? 1.0
            let bw = max(1.0, Double(block.bounds.width))
            let bh = max(1.0, Double(block.bounds.height))
            let lineH = max(1.0, block.averageLineHeightNorm)
            let lineCount = max(1, block.lineCount)

            var rightLimit = 980.0
            for other in blocks where other.id != block.id {
                let yOverlap = min(block.bounds.y2, other.bounds.y2) - max(block.bounds.y1, other.bounds.y1)
                if yOverlap > 0 && other.bounds.x1 > block.bounds.x1 {
                    rightLimit = min(rightLimit, Double(other.bounds.x1) - 8.0)
                }
            }
            let availW = max(bw, rightLimit - Double(block.bounds.x1))

            var bottomLimit = 980.0
            for other in blocks where other.id != block.id {
                let xOverlap =
                    min(Double(block.bounds.x1) + availW, Double(other.bounds.x2))
                    - max(Double(block.bounds.x1), Double(other.bounds.x1))
                if xOverlap > 0 && other.bounds.y1 >= block.bounds.y2 - 4 {
                    bottomLimit = min(bottomLimit, Double(other.bounds.y1) - 4.0)
                }
            }
            let availH = max(bh, bottomLimit - Double(block.bounds.y1))

            let requiredW = bw * ratio
            let exactScale = min(1.0, availW / requiredW)
            func renderedPx(_ s: Double) -> Double { (lineH / 1000.0) * viewportImageHeightPx * s }

            if exactScale >= inlineFitScaleFloor {
                return ExpansionFitResult(
                    blockId: block.id,
                    status: .fitsInline,
                    fontScale: exactScale,
                    renderedLines: lineCount,
                    availableWidthNorm: availW,
                    availableHeightNorm: availH,
                    requiredWidthAtUnity: requiredW,
                    readableOnScreen: renderedPx(exactScale) >= minReadablePx)
            } else if exactScale >= minFontScale {
                return ExpansionFitResult(
                    blockId: block.id,
                    status: .shrunkToFit,
                    fontScale: exactScale,
                    renderedLines: lineCount,
                    availableWidthNorm: availW,
                    availableHeightNorm: availH,
                    requiredWidthAtUnity: requiredW,
                    readableOnScreen: renderedPx(exactScale) >= minReadablePx)
            } else {
                let totalLinearW = bw * Double(lineCount) * ratio * minFontScale
                let neededLines = max(lineCount, Int(ceil(totalLinearW / availW)))
                let neededH = Double(neededLines) * lineH * minFontScale * 1.05
                let readable = renderedPx(minFontScale) >= minReadablePx
                let status: ExpansionFitStatus =
                    (neededH <= availH + 1.0 && readable) ? .wrappedInSlack : .overflowCollision
                return ExpansionFitResult(
                    blockId: block.id,
                    status: status,
                    fontScale: minFontScale,
                    renderedLines: neededLines,
                    availableWidthNorm: availW,
                    availableHeightNorm: availH,
                    requiredWidthAtUnity: requiredW,
                    readableOnScreen: readable)
            }
        }
    }

    public static func classifyPhotoScene(
        blocks: [MergedOcrBlock],
        objectTags: [PhotoVisionTag]
    ) -> PhotoSceneMode {
        let contentBlocks = blocks.filter { $0.role == .content }
        if contentBlocks.isEmpty { return .objectOnly }

        let totalCoverage = contentBlocks.reduce(0.0) { $0 + $1.bounds.areaNormalized }
        let allEdgeCaptions =
            (1...4).contains(contentBlocks.count)
            && contentBlocks.allSatisfy { $0.bounds.width >= 350 && ($0.bounds.y2 <= 280 || $0.bounds.y1 >= 720) }
        if allEdgeCaptions { return .memeOrCaptionedPhoto }

        if contentBlocks.count >= textHeavyBlockThreshold || totalCoverage >= textHeavyCoverageThreshold {
            return .textDocumentOrScreenshot
        }
        return objectTags.isEmpty ? .textDocumentOrScreenshot : .mixedPhoto
    }

    /// Routes on-demand photo OCR into the optimal zero-burden UX surface:
    /// - `.sheet` for dense menus or overflowing documents (zero overlapping inline cards).
    /// - `.peekCaption` for busy memes / heterogeneous captioned photos (never opaque patches).
    /// - `.inlineOverlay` for clean screenshots and simple signs.
    public static func routePresentationMode(
        blocks: [MergedOcrBlock],
        objectTags: [PhotoVisionTag] = [],
        fits: [ExpansionFitResult],
        backgroundStats: [String: BackgroundSampleStats] = [:]
    ) -> PhotoTextPresentationMode {
        let contentBlocks = blocks.filter { $0.role == .content }
        guard !contentBlocks.isEmpty else { return .inlineOverlay }

        let sceneMode = classifyPhotoScene(blocks: blocks, objectTags: objectTags)
        let hasOverflow = fits.contains { $0.status == .overflowCollision }
        let unreadableCount = fits.filter { !$0.readableOnScreen }.count

        if hasOverflow
            || contentBlocks.count >= sheetBlockCountThreshold
            || (contentBlocks.count >= textHeavyBlockThreshold && unreadableCount >= max(2, contentBlocks.count / 2))
        {
            return .sheet
        }

        if sceneMode == .memeOrCaptionedPhoto {
            return .peekCaption
        }

        let sampled = contentBlocks.compactMap { backgroundStats[$0.id] }
        let wideBlocks = contentBlocks.allSatisfy { $0.bounds.width >= 300 }
        if (1...4).contains(contentBlocks.count), wideBlocks, !sampled.isEmpty,
            sampled.allSatisfy({ $0.isHeterogeneous && $0.luminanceRange > 0.42 })
        {
            return .peekCaption
        }

        return .inlineOverlay
    }

    // MARK: - Viewport Quad Mapping & Pin Coexistence

    /// Maps an oriented `OcrQuad` (`0...1000` top-left normalized) into live viewport coordinates
    /// with sub-pixel precision matching `FullScreenPhotoViewer`'s zoom, pan, and dismiss transforms.
    public static func viewportQuad(
        for quad: OcrQuad,
        imageSize: PhotoVisionSize,
        containerSize: PhotoVisionSize,
        transform: PhotoVisionViewportTransform = .identity
    ) -> PhotoVisionViewportQuad {
        let fitted = PhotoVisionLayout.fittedImageRect(imageSize: imageSize, containerSize: containerSize)
        let centerX = containerSize.width * 0.5
        let centerY = containerSize.height * 0.5

        func map(_ pt: NormPoint) -> PhotoVisionPoint {
            let baseX = fitted.x + (pt.x / 1000.0) * fitted.width
            let baseY = fitted.y + (pt.y / 1000.0) * fitted.height
            return PhotoVisionPoint(
                x: centerX + (baseX - centerX) * transform.scale + transform.offsetX,
                y: centerY + (baseY - centerY) * transform.scale + transform.offsetY + transform.dismissDragY)
        }

        return PhotoVisionViewportQuad(
            topLeft: map(quad.topLeft),
            topRight: map(quad.topRight),
            bottomRight: map(quad.bottomRight),
            bottomLeft: map(quad.bottomLeft))
    }

    public static func resolveCoexistence(
        blocks: [MergedOcrBlock],
        objectTags: [PhotoVisionTag],
        imageSize: PhotoVisionSize,
        containerSize: PhotoVisionSize,
        transform: PhotoVisionViewportTransform,
        safeBounds: PhotoVisionRect,
        pinSpacing: Double = 8.0,
        pillSizesByID: [String: PhotoVisionSize] = [:]
    ) -> CoexistencePlan {
        let sceneMode = classifyPhotoScene(blocks: blocks, objectTags: objectTags)
        let contentBlocks = blocks.filter { $0.role == .content }
        if sceneMode == .textDocumentOrScreenshot {
            return CoexistencePlan(
                sceneMode: sceneMode,
                keptObjects: [],
                suppressedObjectIds: Set(objectTags.map(\.id)),
                resolvedPins: [],
                activeTextBlocks: contentBlocks)
        }

        var suppressed: Set<String> = []
        var kept: [PhotoVisionTag] = []
        for obj in objectTags {
            let lower = obj.label.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
            let isContainer = containerObjectLabels.contains(lower)
            let overlapsOcr = contentBlocks.contains {
                overlapFractionOfSecond(obj.bbox, $0.bounds) >= 0.45
                    || overlapFractionOfSecond($0.bounds, obj.bbox) >= 0.45
            }
            if isContainer && overlapsOcr {
                suppressed.insert(obj.id)
            } else {
                kept.append(obj)
            }
        }

        let textRects: [PhotoVisionRect] = contentBlocks.map { blk in
            let r = PhotoVisionLayout.viewportRect(
                for: blk.bounds, imageSize: imageSize, containerSize: containerSize, transform: transform)
            return PhotoVisionRect(
                x: r.x - pinSpacing * 0.5,
                y: r.y - pinSpacing * 0.5,
                width: r.width + pinSpacing,
                height: r.height + pinSpacing)
        }

        let pins: [PhotoVisionPinInput] = kept.map { obj in
            let anchor = PhotoVisionLayout.viewportPoint(
                for: obj.anchor, imageSize: imageSize, containerSize: containerSize, transform: transform)
            let nudged = nudgePointOutsideObstacles(anchor, obstacles: textRects, safeBounds: safeBounds)
            let estW = min(184.0, max(76.0, Double(obj.label.count) * 8.0 + 36.0))
            let pillSize = pillSizesByID[obj.id] ?? PhotoVisionSize(width: estW, height: 44.0)
            return PhotoVisionPinInput(
                id: obj.id, anchor: nudged, pillSize: pillSize, priority: obj.score)
        }
        let placed = PhotoVisionLayout.resolvePinLayout(pins: pins, safeBounds: safeBounds, spacing: pinSpacing)
        let anchorByID = Dictionary(
            uniqueKeysWithValues: kept.map {
                (
                    $0.id,
                    PhotoVisionLayout.viewportPoint(
                        for: $0.anchor, imageSize: imageSize, containerSize: containerSize, transform: transform)
                )
            })
        let finalPins: [PhotoVisionPinPlacement] = placed.map { placement in
            let trueAnchor = anchorByID[placement.id] ?? placement.anchor
            let cleared = pushPinOutsideObstacles(
                placement, obstacles: textRects, safeBounds: safeBounds, spacing: pinSpacing)
            let dist = hypot(cleared.pillCenter.x - trueAnchor.x, cleared.pillCenter.y - trueAnchor.y)
            return PhotoVisionPinPlacement(
                id: cleared.id,
                anchor: trueAnchor,
                pillCenter: cleared.pillCenter,
                pillRect: cleared.pillRect,
                isNudged: dist > 10.0,
                isVisibleInViewport: cleared.isVisibleInViewport)
        }

        return CoexistencePlan(
            sceneMode: sceneMode,
            keptObjects: kept,
            suppressedObjectIds: suppressed,
            resolvedPins: finalPins,
            activeTextBlocks: contentBlocks)
    }

    public static func isBlockReadableAtZoom(
        _ block: MergedOcrBlock,
        imageSize: PhotoVisionSize,
        containerSize: PhotoVisionSize,
        transform: PhotoVisionViewportTransform,
        minScreenLineHeightPx: Double = minReadableScreenPx
    ) -> Bool {
        let fitted = PhotoVisionLayout.fittedImageRect(imageSize: imageSize, containerSize: containerSize)
        guard fitted.height > 0 else { return false }
        let renderedPx = (block.averageLineHeightNorm / 1000.0) * fitted.height * transform.scale
        return renderedPx >= minScreenLineHeightPx
    }

    private static func nudgePointOutsideObstacles(
        _ pt: PhotoVisionPoint,
        obstacles: [PhotoVisionRect],
        safeBounds: PhotoVisionRect
    ) -> PhotoVisionPoint {
        var x = pt.x
        var y = pt.y
        for rect in obstacles where rect.contains(PhotoVisionPoint(x: x, y: y)) {
            let upY = rect.minY - 26.0
            let downY = rect.maxY + 26.0
            if upY >= safeBounds.minY && (abs(y - upY) <= abs(downY - y) || downY > safeBounds.maxY) {
                y = upY
            } else if downY <= safeBounds.maxY {
                y = downY
            } else {
                y = min(max(upY, safeBounds.minY), safeBounds.maxY)
            }
        }
        x = min(max(x, safeBounds.minX), safeBounds.maxX)
        y = min(max(y, safeBounds.minY), safeBounds.maxY)
        return PhotoVisionPoint(x: x, y: y)
    }

    private static func pushPinOutsideObstacles(
        _ pin: PhotoVisionPinPlacement,
        obstacles: [PhotoVisionRect],
        safeBounds: PhotoVisionRect,
        spacing: Double
    ) -> PhotoVisionPinPlacement {
        var cx = pin.pillCenter.x
        let halfW = pin.pillRect.width * 0.5
        let halfH = pin.pillRect.height * 0.5
        var cy = pin.pillCenter.y
        for rect in obstacles {
            let currentRect = PhotoVisionRect(
                x: cx - halfW, y: cy - halfH, width: pin.pillRect.width, height: pin.pillRect.height)
            if currentRect.intersects(rect) {
                let upCy = max(safeBounds.minY + halfH, rect.minY - spacing - halfH)
                let downCy = min(safeBounds.maxY - halfH, rect.maxY + spacing + halfH)
                let upClear = upCy + halfH <= rect.minY
                let downClear = downCy - halfH >= rect.maxY
                if upClear && (!downClear || abs(cy - upCy) <= abs(downCy - cy)) {
                    cy = upCy
                } else if downClear {
                    cy = downCy
                }
            }
        }
        cx = min(max(cx, safeBounds.minX + halfW), safeBounds.maxX - halfW)
        let newRect = PhotoVisionRect(
            x: cx - halfW, y: cy - halfH, width: pin.pillRect.width, height: pin.pillRect.height)
        return PhotoVisionPinPlacement(
            id: pin.id,
            anchor: pin.anchor,
            pillCenter: PhotoVisionPoint(x: cx, y: cy),
            pillRect: newRect,
            isNudged: pin.isNudged,
            isVisibleInViewport: pin.isVisibleInViewport)
    }

    private static func overlapFractionOfSecond(_ a: PhotoVisionBox, _ b: PhotoVisionBox) -> Double {
        let ix1 = max(a.x1, b.x1)
        let iy1 = max(a.y1, b.y1)
        let ix2 = min(a.x2, b.x2)
        let iy2 = min(a.y2, b.y2)
        guard ix2 > ix1, iy2 > iy1 else { return 0 }
        let inter = Double((ix2 - ix1) * (iy2 - iy1))
        let areaB = max(1.0, Double(b.width * b.height))
        return inter / areaB
    }

    private static func relativeLuminance(r: Int, g: Int, b: Int) -> Double {
        func lin(_ c: Int) -> Double {
            let s = Double(c) / 255.0
            return s <= 0.03928 ? s / 12.92 : pow((s + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b)
    }

    private static func contrastRatio(_ l1: Double, _ l2: Double) -> Double {
        let hi = max(l1, l2)
        let lo = min(l1, l2)
        return (hi + 0.05) / (lo + 0.05)
    }
}
