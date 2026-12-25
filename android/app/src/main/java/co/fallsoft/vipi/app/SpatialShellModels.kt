package co.fallsoft.vipi.app

/** Bounded live vertical altitudes of Vipi's Root Spatial Shell (`-1 ↔ 0 ↔ +0.5 ↔ +1`). */
internal enum class SpatialFloor(val wireId: String, val rank: Int, val altitude: Double) {
    MINUS_1_ME("floor_minus_1_me", -1, -1.0),
    ZERO_CHATS("floor_0_chats", 0, 0.0),
    PLUS_0_5_HORIZON("floor_plus_0_5_horizon", 1, 0.5),
    PLUS_1_BROADCASTS("floor_plus_1_broadcasts", 2, 1.0);

    companion object {
        const val MIN_RANK = -1
        const val MAX_RANK = 2

        fun fromRankClamped(rank: Int): SpatialFloor =
            when (rank.coerceIn(MIN_RANK, MAX_RANK)) {
                -1 -> MINUS_1_ME
                0 -> ZERO_CHATS
                1 -> PLUS_0_5_HORIZON
                else -> PLUS_1_BROADCASTS
            }
    }
}

/** Horizontal rooms on Floor `-1` (`[ Mirror Studio ] ← [ "Me" ] → [ Alone Time ]`). */
internal enum class FloorMinus1SideRoom(val wireId: String) {
    LEADING_MIRROR("mirror"),
    CENTER_ME("me"),
    TRAILING_ALONE_TIME("alone_time"),
}

/** Authentication tier governing guest-mode & signed-out spatial guards. */
internal enum class SpatialAuthTier(val wireId: String) {
    SIGNED_OUT("signed_out"),
    GUEST_STARTER("guest_starter"),
    FULL_ACCOUNT("full_account"),
}

/** Host screens/sheets triggered in 1 tap from `[ ⊞ ]` Capability Atlas, Omnibar, or `"Me"`. */
internal enum class SpatialAuxiliaryDestination(val wireId: String) {
    GRAMMAR("grammar"),
    CUSTOM_SOUNDS("custom_sounds"),
    ETIQUETTE("etiquette"),
    SHARE_TARGET("share_target"),
    SETTINGS("settings"),
    BACKUP("backup"),
    GUEST_CLAIM_ACCOUNT("guest_claim_account"),
    WAYFINDER("wayfinder"),
}
