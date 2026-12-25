package co.fallsoft.vipi.mirror

import java.util.Locale

data class MirrorPathParseResult(
    val valid: Boolean,
    val commands: List<MirrorPathCommand>,
    val errorReason: String?,
)

data class MirrorPartSandboxResult(
    val valid: Boolean,
    val parsedPaths: List<List<MirrorPathCommand>>,
    val totalCommandCount: Int,
    val errorReason: String?,
)

/**
 * Deterministic `O(n)` vector path & part sandbox enforcing `M/L/C/Q/Z` commands ONLY, finite
 * coordinates within `[-512, 768]`, `<= 512` commands/part, `<= 16 KiB` JSON/part, zero markup, and
 * zero network URLs before any platform graphics object is allocated.
 */
object MirrorPathSandbox {
    private val FORBIDDEN_SUBSTRINGS: List<String> =
        listOf(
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
            "onerror=",
        )

    fun containsForbiddenPayload(raw: String): String? {
        if (
            raw.any {
                it == '<' || it == '>' || (it.code < 0x20 && it != '\n' && it != '\r' && it != '\t')
            }
        ) {
            return "forbidden_markup_or_control_char"
        }
        val lower = raw.lowercase(Locale.ROOT)
        for (token in FORBIDDEN_SUBSTRINGS) {
            if (lower.contains(token)) {
                return if (token.contains("://") || token.endsWith(":") || token == "url(") {
                    "forbidden_url_or_reference"
                } else {
                    "forbidden_markup_or_script"
                }
            }
        }
        return null
    }

    fun parsePathData(
        rawD: String,
        maxCommands: Int = MirrorPolicy.MAX_COMMANDS_PER_PART,
    ): MirrorPathParseResult {
        containsForbiddenPayload(rawD)?.let { reason ->
            return MirrorPathParseResult(false, emptyList(), reason)
        }
        val trimmed = rawD.trim()
        if (trimmed.isEmpty()) {
            return MirrorPathParseResult(false, emptyList(), "empty_path")
        }
        return PathCursor(trimmed, maxCommands).parseAll()
    }

    fun validatePart(
        part: MirrorPartDefinition,
        serializedByteCount: Int? = null,
    ): MirrorPartSandboxResult {
        if (serializedByteCount != null && serializedByteCount > MirrorPolicy.MAX_PART_BYTES) {
            return MirrorPartSandboxResult(false, emptyList(), 0, "part_exceeds_16kib")
        }
        val metaIssue = validatePartMetadata(part)
        if (metaIssue != null) {
            return MirrorPartSandboxResult(false, emptyList(), 0, metaIssue)
        }
        if (part.paths.isEmpty() || part.paths.size > MirrorPolicy.MAX_PATHS_PER_PART) {
            return MirrorPartSandboxResult(false, emptyList(), 0, "invalid_path_count")
        }

        val parsed = ArrayList<List<MirrorPathCommand>>(part.paths.size)
        var totalCommands = 0
        for (prim in part.paths) {
            val primIssue = validatePrimitiveAttributes(prim, part.tintRoles)
            if (primIssue != null) {
                return MirrorPartSandboxResult(false, emptyList(), totalCommands, primIssue)
            }
            val remainingBudget = MirrorPolicy.MAX_COMMANDS_PER_PART - totalCommands
            if (remainingBudget <= 0) {
                return MirrorPartSandboxResult(
                    false,
                    emptyList(),
                    totalCommands,
                    "command_count_exceeded",
                )
            }
            val res = parsePathData(prim.d, maxCommands = remainingBudget)
            if (!res.valid) {
                return MirrorPartSandboxResult(false, emptyList(), totalCommands, res.errorReason)
            }
            totalCommands += res.commands.size
            parsed.add(res.commands)
        }
        return MirrorPartSandboxResult(true, parsed, totalCommands, null)
    }

    private fun validatePartMetadata(part: MirrorPartDefinition): String? {
        if (!MirrorPolicy.isValidIdentifier(part.partId, minLen = 3, maxLen = 72)) {
            return "invalid_part_id"
        }
        val trimmedName = part.name.trim()
        if (trimmedName.isEmpty() || trimmedName.length > 80) return "invalid_part_name"
        containsForbiddenPayload(part.name)?.let {
            return it
        }
        if (!MirrorPolicy.isValidOpenSlotName(part.slot)) return "invalid_slot_name"
        if (!MirrorPolicy.isValidIdentifier(part.boneId, minLen = 2, maxLen = 40)) {
            return "invalid_bone_id"
        }
        if (part.zOffset !in MirrorPolicy.MIN_Z_OFFSET..MirrorPolicy.MAX_Z_OFFSET) {
            return "z_offset_out_of_bounds"
        }
        if (
            part.baseZIndex != null &&
                part.baseZIndex !in MirrorPolicy.MIN_Z_INDEX..MirrorPolicy.MAX_Z_INDEX
        ) {
            return "base_z_out_of_bounds"
        }
        if (!part.anchorPoint.isFiniteAndInBounds()) return "anchor_out_of_bounds"
        for (maskId in part.clipMaskIds) {
            if (!MirrorPolicy.isValidIdentifier(maskId, minLen = 3, maxLen = 48)) {
                return "invalid_clip_mask_id"
            }
        }
        if (
            part.fallbackPartId != null &&
                !MirrorPolicy.isValidIdentifier(part.fallbackPartId, minLen = 3, maxLen = 72)
        ) {
            return "invalid_fallback_part_id"
        }
        for ((roleKey, target) in part.tintRoles) {
            if (!MirrorPolicy.isValidIdentifier(roleKey, minLen = 2, maxLen = 32)) {
                return "invalid_tint_role_key"
            }
            if (
                target !in MirrorPolicy.CANONICAL_TINT_ROLES &&
                    MirrorGuavaPalette.normalizeHexColor(target) == null &&
                    !MirrorPolicy.isValidIdentifier(target, minLen = 2, maxLen = 32)
            ) {
                return "invalid_tint_role_target"
            }
        }
        return null
    }

    private fun validatePrimitiveAttributes(
        prim: MirrorVectorPrimitive,
        partTintRoles: Map<String, String>,
    ): String? {
        if (
            !prim.strokeWidth.isFinite() || prim.strokeWidth !in 0.0..MirrorPolicy.MAX_STROKE_WIDTH
        ) {
            return "invalid_stroke_width"
        }
        if (!prim.opacity.isFinite() || prim.opacity !in 0.0..1.0) {
            return "invalid_opacity"
        }
        if (prim.fillRole == null && prim.strokeRole == null && prim.fillGradient == null) {
            return "invisible_primitive_missing_fill_and_stroke"
        }
        if (prim.fillRole != null && !isValidPaintReference(prim.fillRole, partTintRoles)) {
            return "invalid_fill_role"
        }
        if (prim.strokeRole != null && !isValidPaintReference(prim.strokeRole, partTintRoles)) {
            return "invalid_stroke_role"
        }
        if (prim.boneId != null && !MirrorPolicy.isValidIdentifier(prim.boneId, 2, 40)) {
            return "invalid_primitive_bone_id"
        }
        prim.fillGradient?.let { grad ->
            validateGradient(grad, partTintRoles)?.let {
                return it
            }
        }
        prim.shadow?.let { sh ->
            validateShadow(sh, partTintRoles)?.let {
                return it
            }
        }
        return null
    }

    private fun validateGradient(
        grad: MirrorGradientSpec,
        partTintRoles: Map<String, String>,
    ): String? {
        if (
            !grad.x0.isFinite() ||
                !grad.y0.isFinite() ||
                !grad.x1.isFinite() ||
                !grad.y1.isFinite() ||
                !grad.radius.isFinite()
        ) {
            return "invalid_gradient_geometry"
        }
        val coordRange = MirrorPolicy.MIN_COORDINATE..MirrorPolicy.MAX_COORDINATE
        if (
            grad.x0 !in coordRange ||
                grad.y0 !in coordRange ||
                grad.x1 !in coordRange ||
                grad.y1 !in coordRange
        ) {
            return "invalid_gradient_geometry"
        }
        if (grad.kind == MirrorGradientKind.RADIAL && grad.radius !in 0.5..256.0) {
            return "invalid_gradient_radius"
        }
        if (grad.stops.size !in 2..6) {
            return "invalid_gradient_stop_count"
        }
        for (stop in grad.stops) {
            if (!stop.offset.isFinite() || stop.offset !in 0.0..1.0) {
                return "invalid_gradient_stop_offset"
            }
            if (!stop.opacity.isFinite() || stop.opacity !in 0.0..1.0) {
                return "invalid_gradient_stop_opacity"
            }
            if (!isValidPaintReference(stop.colorRef, partTintRoles)) {
                return "invalid_gradient_stop_color"
            }
        }
        return null
    }

    private fun validateShadow(
        sh: MirrorShadowSpec,
        partTintRoles: Map<String, String>,
    ): String? {
        if (!sh.dx.isFinite() || !sh.dy.isFinite() || !sh.blur.isFinite()) {
            return "invalid_shadow_geometry"
        }
        if (sh.dx !in -48.0..48.0 || sh.dy !in -48.0..48.0 || sh.blur !in 0.0..32.0) {
            return "invalid_shadow_geometry"
        }
        if (!sh.opacity.isFinite() || sh.opacity !in 0.0..1.0) {
            return "invalid_shadow_opacity"
        }
        if (!isValidPaintReference(sh.colorRef, partTintRoles)) {
            return "invalid_shadow_color"
        }
        return null
    }

    internal fun splitPaintShift(ref: String): Pair<String, Double?> {
        val colonIdx = ref.indexOf(':')
        if (colonIdx <= 0) return ref to null
        val base = ref.substring(0, colonIdx)
        val suffix = ref.substring(colonIdx + 1)
        if (!suffix.startsWith("+") && !suffix.startsWith("-")) return ref to null
        val parsed = suffix.toDoubleOrNull() ?: return ref to null
        if (!parsed.isFinite() || parsed !in -0.85..0.85) return ref to null
        return base to parsed
    }

    private fun isValidPaintReference(ref: String, partTintRoles: Map<String, String>): Boolean {
        val (base, _) = splitPaintShift(ref)
        return base in MirrorPolicy.CANONICAL_TINT_ROLES ||
            base == "outfit_tint" ||
            base in partTintRoles ||
            MirrorGuavaPalette.normalizeHexColor(base) != null
    }
}

private class PathCursor(private val src: String, private val maxCommands: Int) {
    private var pos: Int = 0
    private var curX: Double = 0.0
    private var curY: Double = 0.0
    private var subStartX: Double = 0.0
    private var subStartY: Double = 0.0
    private var hasSubpath: Boolean = false
    private val out = ArrayList<MirrorPathCommand>()

    fun parseAll(): MirrorPathParseResult {
        skipSeparators()
        while (pos < src.length) {
            val ch = src[pos]
            if (!ch.isLetter()) {
                return MirrorPathParseResult(false, emptyList(), "unexpected_token_in_path")
            }
            pos++
            val err = executeCommandGroup(ch)
            if (err != null) return MirrorPathParseResult(false, emptyList(), err)
            skipSeparators()
        }
        return if (out.isEmpty()) {
            MirrorPathParseResult(false, emptyList(), "empty_path")
        } else {
            MirrorPathParseResult(true, out, null)
        }
    }

    private fun executeCommandGroup(cmd: Char): String? {
        if (!hasSubpath && cmd != 'M' && cmd != 'm') {
            return "path_must_start_with_moveto"
        }
        return when (cmd) {
            'M',
            'm' -> parseMoveGroup(relative = cmd == 'm')
            'L',
            'l' -> parseLineGroup(relative = cmd == 'l')
            'Q',
            'q' -> parseQuadGroup(relative = cmd == 'q')
            'C',
            'c' -> parseCubicGroup(relative = cmd == 'c')
            'Z',
            'z' -> appendClose()
            else -> "forbidden_path_command"
        }
    }

    private fun appendClose(): String? {
        if (out.size >= maxCommands) return "command_count_exceeded"
        out.add(MirrorPathCommand.Close)
        curX = subStartX
        curY = subStartY
        return null
    }

    private fun parseMoveGroup(relative: Boolean): String? {
        var first = true
        do {
            val nums =
                readNumbers(2) ?: return if (first) "invalid_moveto_args" else "invalid_lineto_args"
            val x = if (relative && hasSubpath) curX + nums[0] else nums[0]
            val y = if (relative && hasSubpath) curY + nums[1] else nums[1]
            if (!inBounds(x) || !inBounds(y)) return "coordinate_out_of_bounds"
            if (out.size >= maxCommands) return "command_count_exceeded"
            if (first) {
                out.add(MirrorPathCommand.MoveTo(x, y))
                subStartX = x
                subStartY = y
                hasSubpath = true
                first = false
            } else {
                out.add(MirrorPathCommand.LineTo(x, y))
            }
            curX = x
            curY = y
        } while (hasNextNumber())
        return null
    }

    private fun parseLineGroup(relative: Boolean): String? {
        var any = false
        while (!any || hasNextNumber()) {
            val nums = readNumbers(2) ?: return "invalid_lineto_args"
            val x = if (relative) curX + nums[0] else nums[0]
            val y = if (relative) curY + nums[1] else nums[1]
            if (!inBounds(x) || !inBounds(y)) return "coordinate_out_of_bounds"
            if (out.size >= maxCommands) return "command_count_exceeded"
            out.add(MirrorPathCommand.LineTo(x, y))
            curX = x
            curY = y
            any = true
        }
        return null
    }

    private fun parseQuadGroup(relative: Boolean): String? {
        var any = false
        while (!any || hasNextNumber()) {
            val nums = readNumbers(4) ?: return "invalid_quadto_args"
            val x1 = if (relative) curX + nums[0] else nums[0]
            val y1 = if (relative) curY + nums[1] else nums[1]
            val x = if (relative) curX + nums[2] else nums[2]
            val y = if (relative) curY + nums[3] else nums[3]
            if (!inBounds(x1) || !inBounds(y1) || !inBounds(x) || !inBounds(y)) {
                return "coordinate_out_of_bounds"
            }
            if (out.size >= maxCommands) return "command_count_exceeded"
            out.add(MirrorPathCommand.QuadTo(x1, y1, x, y))
            curX = x
            curY = y
            any = true
        }
        return null
    }

    private fun parseCubicGroup(relative: Boolean): String? {
        var any = false
        while (!any || hasNextNumber()) {
            val nums = readNumbers(6) ?: return "invalid_cubicto_args"
            val x1 = if (relative) curX + nums[0] else nums[0]
            val y1 = if (relative) curY + nums[1] else nums[1]
            val x2 = if (relative) curX + nums[2] else nums[2]
            val y2 = if (relative) curY + nums[3] else nums[3]
            val x = if (relative) curX + nums[4] else nums[4]
            val y = if (relative) curY + nums[5] else nums[5]
            if (
                !inBounds(x1) ||
                    !inBounds(y1) ||
                    !inBounds(x2) ||
                    !inBounds(y2) ||
                    !inBounds(x) ||
                    !inBounds(y)
            ) {
                return "coordinate_out_of_bounds"
            }
            if (out.size >= maxCommands) return "command_count_exceeded"
            out.add(MirrorPathCommand.CubicTo(x1, y1, x2, y2, x, y))
            curX = x
            curY = y
            any = true
        }
        return null
    }

    private fun skipSeparators() {
        while (pos < src.length && (src[pos].isWhitespace() || src[pos] == ',')) {
            pos++
        }
    }

    private fun hasNextNumber(): Boolean {
        skipSeparators()
        if (pos >= src.length) return false
        val c = src[pos]
        return c in '0'..'9' || c == '+' || c == '-' || c == '.'
    }

    private fun readNumbers(count: Int): DoubleArray? {
        val res = DoubleArray(count)
        for (i in 0 until count) {
            val v = readSingleNumber() ?: return null
            res[i] = v
        }
        return res
    }

    private fun readSingleNumber(): Double? {
        skipSeparators()
        if (pos >= src.length) return null
        val start = pos
        if (src[pos] == '+' || src[pos] == '-') pos++
        var hasDigits = false
        while (pos < src.length && src[pos] in '0'..'9') {
            hasDigits = true
            pos++
        }
        if (pos < src.length && src[pos] == '.') {
            pos++
            while (pos < src.length && src[pos] in '0'..'9') {
                hasDigits = true
                pos++
            }
        }
        if (!hasDigits) return null
        if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
            pos++
            if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
            val expStart = pos
            while (pos < src.length && src[pos] in '0'..'9') pos++
            if (pos == expStart) return null
        }
        val parsed = src.substring(start, pos).toDoubleOrNull() ?: return null
        if (!parsed.isFinite() || !inBounds(parsed)) return null
        return parsed
    }

    private fun inBounds(v: Double): Boolean =
        v.isFinite() && v in MirrorPolicy.MIN_COORDINATE..MirrorPolicy.MAX_COORDINATE
}
