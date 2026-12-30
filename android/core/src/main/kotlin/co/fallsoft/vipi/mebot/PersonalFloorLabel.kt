package co.fallsoft.vipi.mebot

/**
 * Resolves the user's condensed personal floor label (`#39`): replaces generic `"Me"` with the
 * user's trimmed first name, falling back cleanly to `"You"` when blank or unset.
 */
fun resolvePersonalFloorLabel(displayName: String?): String {
    val cleaned = displayName?.trim()?.removePrefix("@")?.trim().orEmpty()
    if (cleaned.isEmpty()) return "You"
    val firstToken = cleaned.split(Regex("\\s+")).firstOrNull { it.isNotEmpty() }.orEmpty()
    return firstToken.ifEmpty { "You" }
}
