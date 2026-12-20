package co.fallsoft.vipi.groups

import co.fallsoft.vipi.core.suspendRunCatching
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

internal data class GroupRefreshRequest(
    val account: UUID,
    val listing: GroupsAPI.Listing,
    val previousActiveIds: Set<UUID>,
    val previousDepartedIds: Set<UUID>,
    val previousById: Map<UUID, GroupSnapshot>,
    val serverProtocolVersion: Int,
    val nowMs: Long,
    val certNowMs: Long,
    val store: GroupsStore,
    val membership: GroupsMembership,
    val v2: GroupsV2Coordinator,
    val ioDispatcher: CoroutineDispatcher,
    val clearActiveAuthorizationInTransaction: (UUID) -> Unit,
    val decryptSealedTitle: (GroupInvitation, ByteArray, Long, Long) -> ByteArray,
    val isClosed: () -> Boolean,
)

internal data class GroupRefreshResult(
    val active: List<GroupSnapshot>,
    val departed: List<GroupSnapshot>,
    val invitations: List<GroupInvitation>,
)

/**
 * Offloads all SQLite transactions, authorization purges, departure detection, title AES-GCM
 * decryption, and sealed-sender invitation decryption for `GroupsSession.performRefreshBody` off
 * the main thread while keeping suspending v2 upgrade RPCs outside vault transactions.
 */
internal object GroupRefreshProcessor {
    suspend fun process(request: GroupRefreshRequest): GroupRefreshResult? {
        if (request.isClosed()) return null
        val prepared = withContext(request.ioDispatcher) { prepareGroupsAndInvitations(request) }
        if (request.isClosed()) return null
        val upgraded =
            if (request.serverProtocolVersion >= GroupProtocolNegotiation.PROTOCOL_V2) {
                prepared.groups.map { titled ->
                    if (!titled.isV2) {
                        suspendRunCatching {
                            request.v2.maybeUpgradeToV2(titled, request.serverProtocolVersion)
                        }
                            .getOrNull() ?: titled
                    } else titled
                }
            } else prepared.groups
        if (request.isClosed()) return null
        return withContext(request.ioDispatcher) {
            request.store.vault.transaction { upgraded.forEach(request.store::saveInTransaction) }
            val allSaved = request.store.snapshots()
            val savedById = allSaved.associateBy { it.id }
            val mergedActive = upgraded.map { savedById[it.id] ?: it }
            val activeIds = mergedActive.mapTo(HashSet()) { it.id }
            request.store.saveActiveIDs(activeIds)
            val departed = allSaved.filter { cached -> cached.id !in activeIds }
            GroupRefreshResult(
                active = mergedActive,
                departed = departed,
                invitations = prepared.invitations,
            )
        }
    }

    private data class PreparedRefreshBatch(
        val groups: List<GroupSnapshot>,
        val invitations: List<GroupInvitation>,
    )

    private fun prepareGroupsAndInvitations(request: GroupRefreshRequest): PreparedRefreshBatch {
        val listingIds = request.listing.groups.mapTo(HashSet()) { it.id }
        val newlyDepartedIds = request.previousActiveIds - listingIds
        val rejoinedIds = listingIds.intersect(request.previousDepartedIds)
        if (newlyDepartedIds.isNotEmpty() || rejoinedIds.isNotEmpty()) {
            request.store.vault.transaction {
                for (gid in newlyDepartedIds + rejoinedIds) {
                    request.clearActiveAuthorizationInTransaction(gid)
                }
            }
            for (gid in newlyDepartedIds + rejoinedIds) {
                request.v2.bootstrapRecovery.clearGroup(gid)
            }
        }
        val titledGroups =
            request.listing.groups.map { raw ->
                val previous = request.previousById[raw.id]
                val selfJoinedEpoch =
                    raw.members.firstOrNull { it.id == request.account }?.joinedEpoch
                if (selfJoinedEpoch != null) {
                    val cleared =
                        request.store.vault.transaction {
                            val storedEpoch = request.membership.storedEpochInTransaction(raw.id)
                            if (storedEpoch != null && selfJoinedEpoch > storedEpoch) {
                                request.clearActiveAuthorizationInTransaction(raw.id)
                                true
                            } else {
                                false
                            }
                        }
                    if (cleared) {
                        request.v2.bootstrapRecovery.clearGroup(raw.id)
                    }
                }
                request.v2.detectDepartureAndMarkRotation(previous, raw)
                val resolved = GroupTitleCrypto.resolve(raw, request.store.vault)
                if (resolved.title.isEmpty()) {
                    val cachedTitle = previous?.title?.takeIf { it.isNotEmpty() }
                    resolved.copy(title = cachedTitle ?: "Encrypted group")
                } else resolved
            }
        val resolvedInvitations =
            request.listing.invitations.map { inv ->
                resolveInvitationTitle(
                    inv,
                    request.nowMs,
                    request.certNowMs,
                    request.store,
                    request.decryptSealedTitle,
                )
            }
        return PreparedRefreshBatch(groups = titledGroups, invitations = resolvedInvitations)
    }

    private fun resolveInvitationTitle(
        inv: GroupInvitation,
        nowMs: Long,
        certNowMs: Long,
        store: GroupsStore,
        decryptSealedTitle: (GroupInvitation, ByteArray, Long, Long) -> ByteArray,
    ): GroupInvitation {
        val enc = inv.encryptedTitle
        return if (enc != null) {
            try {
                val clear = decryptSealedTitle(inv, enc, nowMs, certNowMs)
                val pkg = GroupInviteTitlePackage.parse(clear)
                if (pkg.groupId == inv.group) {
                    GroupTitleCrypto.saveKey(
                        pkg.titleKey,
                        maxOf(pkg.epoch, inv.epoch),
                        inv.group,
                        store.vault,
                    )
                    val latest =
                        inv.groupEncryptedTitle?.let { GroupTitleCrypto.decrypt(it, pkg.titleKey) }
                    inv.copy(title = latest ?: pkg.title)
                } else inv
            } catch (_: Exception) {
                if (inv.title.isEmpty()) inv.copy(title = "Group invitation") else inv
            }
        } else if (inv.title.isEmpty()) {
            inv.copy(title = "Group invitation")
        } else inv
    }
}
