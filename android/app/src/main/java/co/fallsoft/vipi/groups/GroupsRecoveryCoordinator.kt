package co.fallsoft.vipi.groups

import java.util.UUID
import org.json.JSONObject

/**
 * Reconciles uncertain group mutations against signed server recovery receipts. Admitted mutations
 * commit their saved original outcome; cancelled mutations require explicit user review before
 * archiving the original journal so ratchets never roll back or diverge silently.
 */
internal suspend fun GroupsSession.checkSavedGroupChange(group: UUID) {
    perform {
        val entry =
            recovery.entries(group).singleOrNull()
                ?: error(
                    "This earlier change has no safely captured original device. Retry its exact operation; it cannot be discarded automatically."
                )
        val outcome =
            entry.receipt?.let { entry.original.resolution(JSONObject(it)) }
                ?: api.resolve(entry.original)
        recovery.record(entry, outcome)
        revision++
        when (outcome) {
            is GroupOperationResolution.Cancelled -> {
                val current = api.detail(group)
                if (!closed)
                    recoveryReview = GroupRecoveryReview(recovery.entries(group).single(), current)
            }
            is GroupOperationResolution.Admitted -> {
                val result = JSONObject(outcome.originalResult)
                val link = entry.links.first()
                when (link.kind) {
                    "group-mutation" -> {
                        val plan =
                            store.vault.transaction {
                                GroupMutationPlan.parse(
                                    GroupsStore.json(
                                        requireNotNull(store.vault.get(link.kind, link.id))
                                    )
                                )
                            }
                        require(plan.group.id == group && plan.request == entry.original.request)
                        val fanout =
                            entry.links
                                .firstOrNull { it.kind == "group-control-outgoing" }
                                ?.let { control ->
                                    store.vault.transaction {
                                        GroupFanout.parse(
                                            GroupsStore.json(
                                                requireNotNull(
                                                    store.vault.get(control.kind, control.id)
                                                )
                                            )
                                        )
                                    }
                                }
                        if (plan.suffix == "/leave") {
                            require(result.getBoolean("left"))
                            completeMutation(
                                plan,
                                link.id,
                                fanout,
                                null,
                                result.optJSONObject("control_acceptance"),
                            )
                        } else
                            completeMutation(
                                plan,
                                link.id,
                                fanout,
                                GroupSnapshot.parse(result),
                                result.optJSONObject("control_acceptance"),
                            )
                    }
                    "group-join-plan" -> {
                        val plan =
                            store.vault.transaction {
                                GroupJoinApprovalPlan.parse(
                                    GroupsStore.json(
                                        requireNotNull(store.vault.get(link.kind, link.id))
                                    )
                                )
                            }
                        require(plan.group.id == group && plan.id == entry.original.request)
                        val control = entry.links.single { it.kind == "group-control-outgoing" }
                        val fanout =
                            store.vault.transaction {
                                GroupFanout.parse(
                                    GroupsStore.json(
                                        requireNotNull(store.vault.get(control.kind, control.id))
                                    )
                                )
                            }
                        completeJoin(plan, link.id, fanout, result)
                    }
                    else -> error("Unrecognized original group change. Its journal is retained.")
                }
                notice =
                    "Vipi had already applied this exact saved change. Its original outcome is now reconciled."
            }
        }
        true
    }
}

internal suspend fun GroupsSession.confirmCancelledGroupChange() {
    perform {
        val review = requireNotNull(recoveryReview)
        val current = api.detail(review.current.id)
        if (current != review.current) {
            recoveryReview = GroupRecoveryReview(review.entry, current)
            error(
                "The group changed again. Review the updated people before closing the saved change."
            )
        }
        recovery.archiveCancelled(review.entry, current) {
            val resolved =
                GroupTitleCrypto.resolveInTransaction(current, store.vault).let {
                    if (it.title.isEmpty()) {
                        it.copy(
                            title =
                                group(current.id)?.title?.takeIf { t -> t.isNotEmpty() }
                                    ?: "Encrypted group"
                        )
                    } else it
                }
            store.saveInTransaction(resolved)
        }
        recoveryReview = null
        reloadSavedGroups()
        notice =
            "The earlier change was cancelled and saved privately. You can now choose a new change with a new request."
        true
    }
}
