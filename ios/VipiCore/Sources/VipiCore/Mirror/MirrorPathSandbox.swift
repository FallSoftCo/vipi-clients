import Foundation

public struct MirrorPathParseResult: Equatable, Sendable {
    public let valid: Bool
    public let commands: [MirrorPathCommand]
    public let errorReason: String?

    public init(valid: Bool, commands: [MirrorPathCommand], errorReason: String?) {
        self.valid = valid
        self.commands = commands
        self.errorReason = errorReason
    }
}

public struct MirrorPartSandboxResult: Equatable, Sendable {
    public let valid: Bool
    public let parsedPaths: [[MirrorPathCommand]]
    public let totalCommandCount: Int
    public let errorReason: String?

    public init(
        valid: Bool,
        parsedPaths: [[MirrorPathCommand]],
        totalCommandCount: Int,
        errorReason: String?
    ) {
        self.valid = valid
        self.parsedPaths = parsedPaths
        self.totalCommandCount = totalCommandCount
        self.errorReason = errorReason
    }
}

/// Deterministic `O(n)` vector path & part sandbox enforcing `M/L/C/Q/Z` commands ONLY, finite
/// coordinates within `[-512, 768]`, `<= 512` commands/part, `<= 16 KiB` JSON/part, zero markup,
/// and zero network URLs before any platform graphics object is allocated.
public enum MirrorPathSandbox: Sendable {
    private static let forbiddenSubstrings: [String] = [
        "<script",
        "</script",
        "<svg",
        "<foreignobject",
        "<image",
        "<iframe",
        "<use",
        "javascript:",
        "data:",
        "http://",
        "https://",
        "file://",
        "ftp://",
        "ws://",
        "wss://",
        "url(",
        "onload=",
        "onerror="
    ]

    public static func containsForbiddenPayload(_ raw: String) -> String? {
        for scalar in raw.unicodeScalars {
            let v = scalar.value
            if v == 0x3C || v == 0x3E || (v < 0x20 && v != 0x0A && v != 0x0D && v != 0x09) {
                return "forbidden_markup_or_control_char"
            }
        }
        let lower = raw.lowercased()
        for token in forbiddenSubstrings where lower.contains(token) {
            if token.contains("://") || token.hasSuffix(":") || token == "url(" {
                return "forbidden_url_or_reference"
            }
            return "forbidden_markup_or_script"
        }
        return nil
    }

    public static func parsePathData(
        _ rawD: String,
        maxCommands: Int = MirrorPolicy.maxCommandsPerPart
    ) -> MirrorPathParseResult {
        if let reason = containsForbiddenPayload(rawD) {
            return MirrorPathParseResult(valid: false, commands: [], errorReason: reason)
        }
        let trimmed = rawD.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty {
            return MirrorPathParseResult(valid: false, commands: [], errorReason: "empty_path")
        }
        var cursor = PathCursor(src: Array(trimmed.utf8), maxCommands: maxCommands)
        return cursor.parseAll()
    }

    public static func validatePart(
        _ part: MirrorPartDefinition,
        serializedByteCount: Int? = nil
    ) -> MirrorPartSandboxResult {
        if let byteCount = serializedByteCount, byteCount > MirrorPolicy.maxPartBytes {
            return MirrorPartSandboxResult(
                valid: false,
                parsedPaths: [],
                totalCommandCount: 0,
                errorReason: "part_exceeds_16kib"
            )
        }
        if let metaIssue = validatePartMetadata(part) {
            return MirrorPartSandboxResult(
                valid: false,
                parsedPaths: [],
                totalCommandCount: 0,
                errorReason: metaIssue
            )
        }
        if part.paths.isEmpty || part.paths.count > MirrorPolicy.maxPathsPerPart {
            return MirrorPartSandboxResult(
                valid: false,
                parsedPaths: [],
                totalCommandCount: 0,
                errorReason: "invalid_path_count"
            )
        }
        var parsed: [[MirrorPathCommand]] = []
        parsed.reserveCapacity(part.paths.count)
        var totalCommands = 0
        for prim in part.paths {
            if let primIssue = validatePrimitiveAttributes(prim, partTintRoles: part.tintRoles) {
                return MirrorPartSandboxResult(
                    valid: false,
                    parsedPaths: [],
                    totalCommandCount: totalCommands,
                    errorReason: primIssue
                )
            }
            let remaining = MirrorPolicy.maxCommandsPerPart - totalCommands
            if remaining <= 0 {
                return MirrorPartSandboxResult(
                    valid: false,
                    parsedPaths: [],
                    totalCommandCount: totalCommands,
                    errorReason: "command_count_exceeded"
                )
            }
            let res = parsePathData(prim.d, maxCommands: remaining)
            if !res.valid {
                return MirrorPartSandboxResult(
                    valid: false,
                    parsedPaths: [],
                    totalCommandCount: totalCommands,
                    errorReason: res.errorReason
                )
            }
            totalCommands += res.commands.count
            parsed.append(res.commands)
        }
        return MirrorPartSandboxResult(
            valid: true,
            parsedPaths: parsed,
            totalCommandCount: totalCommands,
            errorReason: nil
        )
    }

    private static func validatePartMetadata(_ part: MirrorPartDefinition) -> String? {
        if !MirrorPolicy.isValidIdentifier(part.partId, minLen: 3, maxLen: 72) {
            return "invalid_part_id"
        }
        let trimmedName = part.name.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmedName.isEmpty || trimmedName.count > 80 { return "invalid_part_name" }
        if let issue = containsForbiddenPayload(part.name) { return issue }
        if !MirrorPolicy.isValidOpenSlotName(part.slot) { return "invalid_slot_name" }
        if !MirrorPolicy.isValidIdentifier(part.boneId, minLen: 2, maxLen: 40) {
            return "invalid_bone_id"
        }
        if !(MirrorPolicy.minZOffset...MirrorPolicy.maxZOffset).contains(part.zOffset) {
            return "z_offset_out_of_bounds"
        }
        if let baseZ = part.baseZIndex,
            !(MirrorPolicy.minZIndex...MirrorPolicy.maxZIndex).contains(baseZ)
        {
            return "base_z_out_of_bounds"
        }
        if !part.anchorPoint.isFiniteAndInBounds { return "anchor_out_of_bounds" }
        return validatePartReferences(part)
    }

    private static func validatePartReferences(_ part: MirrorPartDefinition) -> String? {
        for maskId in part.clipMaskIds
        where !MirrorPolicy.isValidIdentifier(maskId, minLen: 3, maxLen: 48) {
            return "invalid_clip_mask_id"
        }
        if let fb = part.fallbackPartId,
            !MirrorPolicy.isValidIdentifier(fb, minLen: 3, maxLen: 72)
        {
            return "invalid_fallback_part_id"
        }
        for (roleKey, target) in part.tintRoles {
            if !MirrorPolicy.isValidIdentifier(roleKey, minLen: 2, maxLen: 32) {
                return "invalid_tint_role_key"
            }
            let validTarget =
                MirrorPolicy.canonicalTintRoles.contains(target)
                || MirrorGuavaPalette.normalizeHexColor(target) != nil
                || MirrorPolicy.isValidIdentifier(target, minLen: 2, maxLen: 32)
            if !validTarget { return "invalid_tint_role_target" }
        }
        return nil
    }

    private static func validatePrimitiveAttributes(
        _ prim: MirrorVectorPrimitive,
        partTintRoles: [String: String]
    ) -> String? {
        if !prim.strokeWidth.isFinite
            || !(0.0...MirrorPolicy.maxStrokeWidth).contains(prim.strokeWidth)
        {
            return "invalid_stroke_width"
        }
        if !prim.opacity.isFinite || !(0.0...1.0).contains(prim.opacity) {
            return "invalid_opacity"
        }
        if prim.fillRole == nil && prim.strokeRole == nil {
            return "invisible_primitive_missing_fill_and_stroke"
        }
        if let fill = prim.fillRole, !isValidPaintReference(fill, partTintRoles: partTintRoles) {
            return "invalid_fill_role"
        }
        if let stroke = prim.strokeRole,
            !isValidPaintReference(stroke, partTintRoles: partTintRoles)
        {
            return "invalid_stroke_role"
        }
        return nil
    }

    private static func isValidPaintReference(
        _ ref: String,
        partTintRoles: [String: String]
    ) -> Bool {
        MirrorPolicy.canonicalTintRoles.contains(ref)
            || partTintRoles[ref] != nil
            || MirrorGuavaPalette.normalizeHexColor(ref) != nil
    }
}

private struct PathCursor {
    let src: [UInt8]
    let maxCommands: Int
    var pos: Int = 0
    var curX: Double = 0.0
    var curY: Double = 0.0
    var subStartX: Double = 0.0
    var subStartY: Double = 0.0
    var hasSubpath: Bool = false
    var out: [MirrorPathCommand] = []

    mutating func parseAll() -> MirrorPathParseResult {
        skipSeparators()
        while pos < src.count {
            let b = src[pos]
            guard isAsciiLetter(b) else {
                return MirrorPathParseResult(
                    valid: false,
                    commands: [],
                    errorReason: "unexpected_token_in_path"
                )
            }
            pos += 1
            if let err = executeCommandGroup(b) {
                return MirrorPathParseResult(valid: false, commands: [], errorReason: err)
            }
            skipSeparators()
        }
        if out.isEmpty {
            return MirrorPathParseResult(valid: false, commands: [], errorReason: "empty_path")
        }
        return MirrorPathParseResult(valid: true, commands: out, errorReason: nil)
    }

    private mutating func executeCommandGroup(_ cmd: UInt8) -> String? {
        if !hasSubpath && cmd != 0x4D && cmd != 0x6D {
            return "path_must_start_with_moveto"
        }
        switch cmd {
        case 0x4D, 0x6D:
            return parseMoveGroup(relative: cmd == 0x6D)
        case 0x4C, 0x6C:
            return parseLineGroup(relative: cmd == 0x6C)
        case 0x51, 0x71:
            return parseQuadGroup(relative: cmd == 0x71)
        case 0x43, 0x63:
            return parseCubicGroup(relative: cmd == 0x63)
        case 0x5A, 0x7A:
            return appendClose()
        default:
            return "forbidden_path_command"
        }
    }

    private mutating func appendClose() -> String? {
        if out.count >= maxCommands { return "command_count_exceeded" }
        out.append(.close)
        curX = subStartX
        curY = subStartY
        return nil
    }

    private mutating func parseMoveGroup(relative: Bool) -> String? {
        var first = true
        repeat {
            guard let nums = readNumbers(2) else {
                return first ? "invalid_moveto_args" : "invalid_lineto_args"
            }
            let x = (relative && hasSubpath) ? (curX + nums[0]) : nums[0]
            let y = (relative && hasSubpath) ? (curY + nums[1]) : nums[1]
            if !inBounds(x) || !inBounds(y) { return "coordinate_out_of_bounds" }
            if out.count >= maxCommands { return "command_count_exceeded" }
            if first {
                out.append(.moveTo(x: x, y: y))
                subStartX = x
                subStartY = y
                hasSubpath = true
                first = false
            } else {
                out.append(.lineTo(x: x, y: y))
            }
            curX = x
            curY = y
        } while hasNextNumber()
        return nil
    }

    private mutating func parseLineGroup(relative: Bool) -> String? {
        var any = false
        while !any || hasNextNumber() {
            guard let nums = readNumbers(2) else { return "invalid_lineto_args" }
            let x = relative ? (curX + nums[0]) : nums[0]
            let y = relative ? (curY + nums[1]) : nums[1]
            if !inBounds(x) || !inBounds(y) { return "coordinate_out_of_bounds" }
            if out.count >= maxCommands { return "command_count_exceeded" }
            out.append(.lineTo(x: x, y: y))
            curX = x
            curY = y
            any = true
        }
        return nil
    }

    private mutating func parseQuadGroup(relative: Bool) -> String? {
        var any = false
        while !any || hasNextNumber() {
            guard let nums = readNumbers(4) else { return "invalid_quadto_args" }
            let x1 = relative ? (curX + nums[0]) : nums[0]
            let y1 = relative ? (curY + nums[1]) : nums[1]
            let x = relative ? (curX + nums[2]) : nums[2]
            let y = relative ? (curY + nums[3]) : nums[3]
            if !inBounds(x1) || !inBounds(y1) || !inBounds(x) || !inBounds(y) {
                return "coordinate_out_of_bounds"
            }
            if out.count >= maxCommands { return "command_count_exceeded" }
            out.append(.quadTo(x1: x1, y1: y1, x: x, y: y))
            curX = x
            curY = y
            any = true
        }
        return nil
    }

    private mutating func parseCubicGroup(relative: Bool) -> String? {
        var any = false
        while !any || hasNextNumber() {
            guard let nums = readNumbers(6) else { return "invalid_cubicto_args" }
            let x1 = relative ? (curX + nums[0]) : nums[0]
            let y1 = relative ? (curY + nums[1]) : nums[1]
            let x2 = relative ? (curX + nums[2]) : nums[2]
            let y2 = relative ? (curY + nums[3]) : nums[3]
            let x = relative ? (curX + nums[4]) : nums[4]
            let y = relative ? (curY + nums[5]) : nums[5]
            let allOk =
                inBounds(x1) && inBounds(y1) && inBounds(x2) && inBounds(y2)
                && inBounds(x) && inBounds(y)
            if !allOk { return "coordinate_out_of_bounds" }
            if out.count >= maxCommands { return "command_count_exceeded" }
            out.append(.cubicTo(x1: x1, y1: y1, x2: x2, y2: y2, x: x, y: y))
            curX = x
            curY = y
            any = true
        }
        return nil
    }

    private mutating func skipSeparators() {
        while pos < src.count {
            let b = src[pos]
            if b == 0x20 || b == 0x09 || b == 0x0A || b == 0x0D || b == 0x2C {
                pos += 1
            } else {
                break
            }
        }
    }

    private mutating func hasNextNumber() -> Bool {
        skipSeparators()
        guard pos < src.count else { return false }
        let b = src[pos]
        return (b >= 0x30 && b <= 0x39) || b == 0x2B || b == 0x2D || b == 0x2E
    }

    private mutating func readNumbers(_ count: Int) -> [Double]? {
        var res: [Double] = []
        res.reserveCapacity(count)
        for _ in 0..<count {
            guard let v = readSingleNumber() else { return nil }
            res.append(v)
        }
        return res
    }

    private mutating func readSingleNumber() -> Double? {
        skipSeparators()
        guard pos < src.count else { return nil }
        let start = pos
        if src[pos] == 0x2B || src[pos] == 0x2D { pos += 1 }
        var hasDigits = false
        while pos < src.count && src[pos] >= 0x30 && src[pos] <= 0x39 {
            hasDigits = true
            pos += 1
        }
        if pos < src.count && src[pos] == 0x2E {
            pos += 1
            while pos < src.count && src[pos] >= 0x30 && src[pos] <= 0x39 {
                hasDigits = true
                pos += 1
            }
        }
        guard hasDigits else { return nil }
        if pos < src.count && (src[pos] == 0x65 || src[pos] == 0x45) {
            pos += 1
            if pos < src.count && (src[pos] == 0x2B || src[pos] == 0x2D) { pos += 1 }
            let expStart = pos
            while pos < src.count && src[pos] >= 0x30 && src[pos] <= 0x39 { pos += 1 }
            if pos == expStart { return nil }
        }
        let token = String(decoding: src[start..<pos], as: UTF8.self)
        guard let parsed = Double(token), inBounds(parsed) else { return nil }
        return parsed
    }

    private func isAsciiLetter(_ b: UInt8) -> Bool {
        (b >= 0x41 && b <= 0x5A) || (b >= 0x61 && b <= 0x7A)
    }

    private func inBounds(_ v: Double) -> Bool {
        v.isFinite && (MirrorPolicy.minCoordinate...MirrorPolicy.maxCoordinate).contains(v)
    }
}
