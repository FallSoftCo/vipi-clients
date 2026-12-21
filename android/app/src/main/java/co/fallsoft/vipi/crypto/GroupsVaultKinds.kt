package co.fallsoft.vipi.crypto

/**
 * Canonical vault kind names for Groups v2 sender-key and broadcast state, shared between
 * `groups/GroupsV2SenderKeys` and `auth/DeviceRecovery` without introducing an `auth -> groups`
 * dependency edge.
 */
internal object GroupsVaultKinds {
    const val SENDER_KEY = "sender-key"
    const val SK_META = "group-sk-meta"
    const val SK_COUNT = "group-sk-count"
    const val SK_PEER = "group-sk-peer"
    const val SK_PEER_GEN = "group-sk-peer-gen"
    const val SK_SKIP = "group-sk-skip"
    const val SKDM_ENVELOPE = "group-skdm-envelope"
    const val V2_QUARANTINE = "group-broadcast-quarantine"
    const val V2_CONTROL_OUTBOX = "group-control-outbox"
    const val V2_PENDING_BROADCAST = "group-broadcast-pending"
    const val PENDING_BOOTSTRAP = "group-pending-bootstrap"
    const val V2_CURSOR = "group-broadcast-cursor"
    const val BROADCAST_ACKED_CURSOR = "group-broadcast-acked-cursor"

    val ALL: List<String> =
        listOf(
            SENDER_KEY,
            SK_META,
            SK_COUNT,
            SK_PEER,
            SK_PEER_GEN,
            SK_SKIP,
            SKDM_ENVELOPE,
            V2_QUARANTINE,
            V2_CONTROL_OUTBOX,
            V2_PENDING_BROADCAST,
            PENDING_BOOTSTRAP,
            V2_CURSOR,
            BROADCAST_ACKED_CURSOR,
        )
}
