package co.fallsoft.vipi.chat

import android.content.Context
import co.fallsoft.vipi.R
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.languageName
import java.util.Locale
import java.util.UUID

internal enum class LearningRelationship {
    TANDEM,
    SHARED_TARGET,
    ONE_WAY,
    UNSHARED,
}

internal fun classifyLearningRelationship(
    youKnown: String,
    youPractice: String,
    peer: LearningContextPayload?,
): LearningRelationship {
    val peerPractice = peer?.practice ?: return LearningRelationship.UNSHARED
    return when {
        peer.known != null && youKnown == peerPractice && youPractice == peer.known ->
            LearningRelationship.TANDEM
        youPractice == peerPractice -> LearningRelationship.SHARED_TARGET
        else -> LearningRelationship.ONE_WAY
    }
}

internal data class HeaderLearningSubtitle(val full: String, val compact: String)

internal fun learningModeLabel(mode: ImmersionMode?): String? =
    when (mode) {
        ImmersionMode.NEW_WORD -> "Shallow"
        ImmersionMode.FULL_MESSAGES -> "Deep"
        null -> null
    }

internal fun learningModeLabel(context: Context, mode: ImmersionMode?): String? =
    when (mode) {
        ImmersionMode.NEW_WORD -> context.getString(R.string.learning_mode_shallow)
        ImmersionMode.FULL_MESSAGES -> context.getString(R.string.learning_mode_deep)
        null -> null
    }

internal fun formatDirectHeaderSubtitle(
    youKnown: String,
    youPractice: String,
    peer: LearningContextPayload?,
    modeLabelProvider: (ImmersionMode?) -> String? = ::learningModeLabel,
    tandemFormatter: (String, String, String) -> String = { k, p, name ->
        "$k ⇄ $p · Learning $name"
    },
    modeSubtitleFormatter: (String, String) -> String = { name, m -> "Learning $name · $m" },
    plainSubtitleFormatter: (String) -> String = { name -> "Learning $name" },
): HeaderLearningSubtitle? {
    val practice = peer?.practice ?: return null
    val peerLangName = languageName(practice)
    val peerCode = practice.uppercase(Locale.ROOT)
    val modeText = modeLabelProvider(peer.mode)
    return if (
        classifyLearningRelationship(youKnown, youPractice, peer) == LearningRelationship.TANDEM
    ) {
        val knownUpper = youKnown.uppercase(Locale.ROOT)
        val practiceUpper = youPractice.uppercase(Locale.ROOT)
        HeaderLearningSubtitle(
            full = tandemFormatter(knownUpper, practiceUpper, peerLangName),
            compact = "$knownUpper ⇄ $practiceUpper",
        )
    } else {
        HeaderLearningSubtitle(
            full =
                if (modeText != null) modeSubtitleFormatter(peerLangName, modeText)
                else plainSubtitleFormatter(peerLangName),
            compact = if (modeText != null) "$peerCode · $modeText" else peerCode,
        )
    }
}

internal fun formatDirectHeaderSubtitle(
    context: Context,
    youKnown: String,
    youPractice: String,
    peer: LearningContextPayload?,
): HeaderLearningSubtitle? =
    formatDirectHeaderSubtitle(
        youKnown = youKnown,
        youPractice = youPractice,
        peer = peer,
        modeLabelProvider = { learningModeLabel(context, it) },
        tandemFormatter = { k, p, name ->
            context.getString(R.string.learning_subtitle_tandem, k, p, name)
        },
        modeSubtitleFormatter = { name, m ->
            context.getString(R.string.learning_subtitle_mode, name, m)
        },
        plainSubtitleFormatter = { name -> context.getString(R.string.learning_subtitle, name) },
    )

internal fun formatGroupHeaderSubtitle(
    memberCount: Int,
    sharedLanguageCount: Int,
): HeaderLearningSubtitle? {
    if (sharedLanguageCount <= 0) return null
    val peopleText = if (memberCount == 1) "$memberCount person" else "$memberCount people"
    val langText =
        if (sharedLanguageCount == 1) "$sharedLanguageCount language"
        else "$sharedLanguageCount languages"
    return HeaderLearningSubtitle(full = "$peopleText · $langText", compact = langText)
}

internal fun formatGroupHeaderSubtitle(
    context: Context,
    memberCount: Int,
    sharedLanguageCount: Int,
): HeaderLearningSubtitle? {
    if (sharedLanguageCount <= 0) return null
    val peopleText =
        context.resources.getQuantityString(R.plurals.group_header_people, memberCount, memberCount)
    val langText =
        context.resources.getQuantityString(
            R.plurals.group_header_languages,
            sharedLanguageCount,
            sharedLanguageCount,
        )
    return HeaderLearningSubtitle(full = "$peopleText · $langText", compact = langText)
}

internal fun formatMemberPracticingTag(
    context: Context,
    payload: LearningContextPayload?,
): String? {
    val practice = payload?.practice ?: return null
    val lang = languageName(practice)
    val modeText = learningModeLabel(context, payload.mode)
    return if (modeText != null) {
        context.getString(R.string.group_member_practicing_mode, lang, modeText)
    } else {
        context.getString(R.string.group_member_practicing, lang)
    }
}

internal fun ChatSession.peerLearningContext(peer: UUID): LearningContextPayload? {
    revision
    if (!isTrustedLive(peer) || peer in blockedPeers || peer in peersNeedingRecovery) return null
    val store = sessionVault ?: return null
    return PeerLearningContextStore.peerContext(store, ConversationRef.Direct(peer), peer)
}

internal fun ChatSession.groupPeerLearningContext(
    groupId: UUID,
    peer: UUID,
): LearningContextPayload? {
    revision
    if (peer in blockedPeers || peer in peersNeedingRecovery) return null
    val store = sessionVault ?: return null
    return PeerLearningContextStore.peerContext(store, ConversationRef.Group(groupId), peer)
}

internal fun ChatSession.ownEffectiveLearningContext(
    ref: ConversationRef
): LearningContextPayload? {
    revision
    val store = sessionVault ?: return null
    return PeerLearningContextStore.effectiveLocalPayload(store, ref)?.takeIf {
        it.practice != null
    }
}

internal fun ChatSession.groupMemberLanguageContexts(
    groupId: UUID,
    group: GroupSnapshot?,
    includeSelf: Boolean,
): Map<UUID, LearningContextPayload> {
    revision
    val account = profile?.id
    val members = group?.members ?: return emptyMap()
    val peerMap = linkedMapOf<UUID, LearningContextPayload>()
    for (member in members) {
        if (member.id == account) continue
        groupPeerLearningContext(groupId, member.id)?.let { peerMap[member.id] = it }
    }
    if (includeSelf && account != null && peerMap.isNotEmpty()) {
        ownEffectiveLearningContext(ConversationRef.Group(groupId))?.let { peerMap[account] = it }
    }
    return peerMap
}

internal fun ChatSession.isGlobalLanguageSharingEnabled(): Boolean {
    revision
    val store = sessionVault ?: return true
    return PeerLearningContextStore.isGlobalSharingEnabled(store)
}

internal fun ChatSession.setGlobalLanguageSharingEnabled(enabled: Boolean) {
    val store = sessionVault ?: return
    PeerLearningContextStore.setGlobalSharingEnabled(store, enabled)
    bumpRevision()
}

internal fun ChatSession.isChatLanguageSharingEnabled(ref: ConversationRef): Boolean {
    revision
    val store = sessionVault ?: return true
    return PeerLearningContextStore.isChatSharingEnabled(store, ref)
}

internal fun ChatSession.setChatLanguageSharingEnabled(ref: ConversationRef, enabled: Boolean) {
    val store = sessionVault ?: return
    PeerLearningContextStore.setChatSharingEnabled(store, ref, enabled)
    bumpRevision()
}

internal fun readChatGentleRecastsAllowed(chat: ChatSession, ref: ConversationRef): Boolean {
    chat.revision
    val store = chat.sessionVault ?: return false
    return PeerLearningContextStore.isGentleRecastsAllowed(store, ref)
}

internal fun updateChatGentleRecastsAllowed(
    chat: ChatSession,
    ref: ConversationRef,
    enabled: Boolean,
) {
    val store = chat.sessionVault ?: return
    PeerLearningContextStore.setGentleRecastsAllowed(store, ref, enabled)
    chat.bumpRevision()
}
