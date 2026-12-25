package co.fallsoft.vipi.mebot

/**
 * Closed-ontology intents for `"Me"` (zero-LLM personal vault reflection, routine, custom sound,
 * profile mirror, practice sandbox, and capture-first journal & braindump).
 */
enum class MeBotIntent(val wire: String, val destructive: Boolean = false) {
    JOURNAL_CAPTURE("journal_capture"),
    SET_ROUTINE_WINDOW("set_routine_window"),
    PAUSE_ROUTINE("pause_routine"),
    SET_CONTACT_ETIQUETTE("set_contact_etiquette"),
    TOGGLE_ROUTINE_SHARING("toggle_routine_sharing"),
    MANAGE_CUSTOM_SOUND("manage_custom_sound"),
    MUTE_CONTACT("mute_contact"),
    TOGGLE_MESSAGE_PREVIEWS("toggle_message_previews"),
    SHOW_PROFILE_CARD("show_profile_card"),
    SHARE_INVITE_LINK("share_invite_link"),
    SWITCH_PRACTICE_LANGUAGE("switch_practice_language"),
    MANAGE_PAYMENT_HANDLE("manage_payment_handle"),
    PRACTICE_SANDBOX("practice_sandbox"),
    LANGUAGE_LOOKUP("language_lookup"),
    CREATE_CHECKLIST("create_checklist"),
    SET_REMINDER("set_reminder"),
    FILTER_JOURNAL("filter_journal"),
    INSPECT_LEARNED_MEMORY("inspect_learned_memory"),
    EXPORT_BACKUP("export_backup"),
    HELP_OVERVIEW("help_overview"),
    TEACH_ALIAS("teach_alias"),
    UNDO_LAST("undo_last"),
    OPEN_DELETE_ACCOUNT_SHEET("open_delete_account_sheet", destructive = true);

    companion object {
        fun fromWire(raw: String?): MeBotIntent? = entries.firstOrNull { it.wire == raw }
    }
}

enum class RoutineWindowKind(val wire: String) {
    DOWNTIME("downtime"),
    FOCUS("focus"),
    LUNCH("lunch"),
    AFTER_WORK("after_work");

    companion object {
        fun fromWire(raw: String?): RoutineWindowKind? = entries.firstOrNull { it.wire == raw }
    }
}

enum class ContactEtiquetteOverride(val wire: String) {
    DEFAULT("default"),
    VIP("vip"),
    QUIET("quiet");

    companion object {
        fun fromWire(raw: String?): ContactEtiquetteOverride? = entries.firstOrNull {
            it.wire == raw
        }
    }
}

enum class MeBotDialogueState(val wire: String) {
    IDLE("idle"),
    AWAITING_DISAMBIGUATION("awaiting_disambiguation"),
    AWAITING_SLOT("awaiting_slot"),
    AWAITING_CONFIRM("awaiting_confirm"),
    EXECUTED("executed"),
}

enum class MeBotPresentationTier(val wire: String) {
    TIER_1_INLINE("tier_1_inline"),
    TIER_2_SHEET("tier_2_sheet"),
}

enum class MeBotCueChipKind(val wire: String) {
    MAKE_CHECKLIST("make_checklist"),
    REMIND_ME("remind_me"),
    OPEN_CHAT("open_chat"),
    LANGUAGE_LOOKUP("language_lookup"),
}

data class MeBotCueChip(
    val kind: MeBotCueChipKind,
    val label: String,
    val payload: String = "",
)

data class MeBotContact(
    val id: String,
    val displayName: String,
    val handle: String,
    val trusted: Boolean = true,
)

data class RoutineWindowSpec(
    val kind: RoutineWindowKind,
    val startMin: Int,
    val endMin: Int,
    val daysMask: Int = ALL_DAYS_MASK,
) {
    companion object {
        const val ALL_DAYS_MASK = 127
        const val WEEKDAYS_MASK = 31
        const val WEEKENDS_MASK = 96
    }
}

data class MeBotSlots(
    val windowKind: RoutineWindowKind? = null,
    val startMin: Int? = null,
    val endMin: Int? = null,
    val daysMask: Int? = null,
    val durationMin: Int? = null,
    val contactId: String? = null,
    val ambiguousContactIds: List<String> = emptyList(),
    val ambiguousTimeOptions: List<String> = emptyList(),
    val etiquetteOverride: ContactEtiquetteOverride? = null,
    val enabled: Boolean? = null,
    val soundAction: String? = null,
    val languageCode: String? = null,
    val lookupQuery: String? = null,
    val checklistItems: List<String> = emptyList(),
    val reminderText: String? = null,
    val reminderWhenBucket: String? = null,
    val filterTag: String? = null,
    val filterFacet: String? = null,
    val sandboxMode: String? = null,
    val paymentRail: String? = null,
    val paymentHandle: String? = null,
    val taughtPhrase: String? = null,
    val taughtTargetPhrase: String? = null,
) {
    companion object {
        fun detectEtiquetteOverride(tokens: List<String>): ContactEtiquetteOverride? {
            if ("vip" in tokens || "allow" in tokens) return ContactEtiquetteOverride.VIP
            if ("quiet" in tokens || "silent" in tokens) return ContactEtiquetteOverride.QUIET
            if ("default" in tokens) return ContactEtiquetteOverride.DEFAULT
            return null
        }

        fun detectSoundAction(tokens: List<String>): String {
            if ("record" in tokens) return "record"
            if ("play" in tokens || "preview" in tokens) return "play"
            if ("presets" in tokens || "preset" in tokens) return "presets"
            if ("default" in tokens || "reset" in tokens) return "reset_default"
            return "overview"
        }

        fun detectSandboxMode(tokens: List<String>): String {
            if ("shallow" in tokens) return "shallow"
            if ("deep" in tokens) return "deep"
            if ("quiet" in tokens) return "quiet_send"
            if ("photo" in tokens || "ocr" in tokens) return "photo_ocr"
            return "gestures"
        }

        fun detectFilterFacet(tokens: List<String>): String? {
            if ("voice" in tokens) return "voice"
            if ("checklist" in tokens || "checklists" in tokens) return "checklists"
            if ("saved" in tokens) return "saved"
            if ("week" in tokens) return "this_week"
            return null
        }
    }
}

data class LearnedAlias(
    val phrase: String,
    val intent: MeBotIntent,
    val slots: MeBotSlots = MeBotSlots(),
    val weightBp: Int,
    val confirmCount: Int,
    val explicit: Boolean,
    val lastUsedMs: Long,
)

enum class FrameSlotRole(val wire: String) {
    TIME_START("time_start"),
    TIME_END("time_end"),
    CONTACT("contact"),
    DURATION("duration"),
}

data class InducedFrame(
    val patternTokens: List<String>,
    val roles: List<FrameSlotRole>,
    val intent: MeBotIntent,
    val defaultWindowKind: RoutineWindowKind? = null,
    val confirmCount: Int = 1,
    val lastUsedMs: Long = 0L,
)

data class LearnedTypoEntry(
    val typo: String,
    val canonical: String,
    val count: Int,
    val explicit: Boolean,
    val lastUsedMs: Long,
)

data class MeBotVaultState(
    val routineWindows: Map<RoutineWindowKind, RoutineWindowSpec> = emptyMap(),
    val routinePausedUntilMs: Long? = null,
    val routineSharingEnabled: Boolean = true,
    val messagePreviewsEnabled: Boolean = true,
    val practiceLanguage: String = "es",
    val customSoundMode: String = "default",
    val contactEtiquette: Map<String, ContactEtiquetteOverride> = emptyMap(),
    val mutedContactsUntilMs: Map<String, Long> = emptyMap(),
    val paymentHandles: Map<String, String> = emptyMap(),
    val journalEntries: List<String> = emptyList(),
    val checklists: List<List<String>> = emptyList(),
    val reminders: List<Pair<String, String>> = emptyList(),
)

data class MeBotUndoEntry(
    val stepId: Int,
    val summaryKey: String,
    val previousVault: MeBotVaultState,
    val triggeredAliasPhrase: String? = null,
    val residualIntent: MeBotIntent? = null,
    val residualFeatures: List<String> = emptyList(),
)

data class MeBotTurnResult(
    val intent: MeBotIntent,
    val confidenceBp: Int,
    val marginBp: Int,
    val dialogueState: MeBotDialogueState,
    val tier: MeBotPresentationTier,
    val slots: MeBotSlots,
    val cueChips: List<MeBotCueChip> = emptyList(),
    val disambiguationOptions: List<MeBotIntent> = emptyList(),
    val ambiguousSlotName: String? = null,
    val sheetId: String? = null,
    val requiresExplicitAuth: Boolean = false,
    val mutatedVault: Boolean = false,
    val undoDepth: Int = 0,
    val narrativeCaptured: Boolean = false,
    val normalizedTokens: List<String> = emptyList(),
    val correctedTypos: Map<String, String> = emptyMap(),
)

data class ReflectionSignals(
    val isColdReEntry: Boolean,
    val isInDowntime: Boolean,
    val isGuestAccount: Boolean,
    val nowMs: Long,
    val lastReflectionShownAtMs: Long?,
    val fridayLatePauseCount21d: Int = 0,
    val lateDeferCountByPeer21d: Map<String, Int> = emptyMap(),
)

data class ReflectionSuggestion(
    val kind: String,
    val targetPeerId: String? = null,
    val suggestedIntent: MeBotIntent,
)

/**
 * Curated Day-1 14-locale chrome & literal-safe zero-separation immersion renderer for `"Me"`.
 *
 * Ensures prompts, 1-line receipts, cue chips, and composer placeholders all render uniformly in
 * `targetLanguage` while preserving `#tags`, `@handles`, URLs, and clock ranges intact, and
 * atomically reveals `knownLanguage` everywhere while `isHoldingToReveal == true`.
 */
object MeBotImmersionRenderer {
    val SUPPORTED_DAY1_LOCALES: Set<String> =
        setOf("en", "es", "fr", "de", "it", "pt", "ja", "ko", "zh", "ar", "hi", "ru", "tr", "sw")

    private val stringsByLocale: Map<String, Map<String, String>> =
        mapOf(
            "en" to
                mapOf(
                    "composer" to "Write a note or adjust Vipi…",
                    "undo" to "Undo",
                    "save" to "Save",
                    "make_checklist" to "Make checklist",
                    "remind_me" to "Remind me",
                    "open_chat" to "Open chat",
                    "language_lookup" to "Grammar & meaning",
                    "downtime_saved" to "✓ Downtime set to {0}",
                ),
            "es" to
                mapOf(
                    "composer" to "Escribe una nota o ajusta Vipi…",
                    "undo" to "Deshacer",
                    "save" to "Guardar",
                    "make_checklist" to "Crear lista",
                    "remind_me" to "Recordarme",
                    "open_chat" to "Abrir chat",
                    "language_lookup" to "Gramática y sentido",
                    "downtime_saved" to "✓ Descanso ajustado a {0}",
                ),
            "fr" to
                mapOf(
                    "composer" to "Écrire une note ou régler Vipi…",
                    "undo" to "Annuler",
                    "save" to "Enregistrer",
                    "make_checklist" to "Créer une liste",
                    "remind_me" to "Me rappeler",
                    "open_chat" to "Ouvrir le chat",
                    "language_lookup" to "Grammaire et sens",
                    "downtime_saved" to "✓ Repos réglé sur {0}",
                ),
            "de" to
                mapOf(
                    "composer" to "Notiz schreiben oder Vipi anpassen…",
                    "undo" to "Rückgängig",
                    "save" to "Speichern",
                    "make_checklist" to "Checkliste erstellen",
                    "remind_me" to "Erinnern",
                    "open_chat" to "Chat öffnen",
                    "language_lookup" to "Grammatik & Bedeutung",
                    "downtime_saved" to "✓ Ruhezeit auf {0} gesetzt",
                ),
            "it" to
                mapOf(
                    "composer" to "Scrivi una nota o regola Vipi…",
                    "undo" to "Annulla",
                    "save" to "Salva",
                    "make_checklist" to "Crea elenco",
                    "remind_me" to "Ricordamelo",
                    "open_chat" to "Apri chat",
                    "language_lookup" to "Grammatica e senso",
                    "downtime_saved" to "✓ Pausa impostata su {0}",
                ),
            "pt" to
                mapOf(
                    "composer" to "Escreva uma nota ou ajuste o Vipi…",
                    "undo" to "Desfazer",
                    "save" to "Salvar",
                    "make_checklist" to "Criar lista",
                    "remind_me" to "Lembrar-me",
                    "open_chat" to "Abrir conversa",
                    "language_lookup" to "Gramática e sentido",
                    "downtime_saved" to "✓ Descanso definido para {0}",
                ),
            "ja" to
                mapOf(
                    "composer" to "メモを書くかVipiを調整…",
                    "undo" to "元に戻す",
                    "save" to "保存",
                    "make_checklist" to "チェックリスト作成",
                    "remind_me" to "リマインド",
                    "open_chat" to "チャットを開く",
                    "language_lookup" to "文法と意味",
                    "downtime_saved" to "✓ おやすみ時間を {0} に設定",
                ),
            "ko" to
                mapOf(
                    "composer" to "메모 작성 또는 Vipi 설정…",
                    "undo" to "실행 취소",
                    "save" to "저장",
                    "make_checklist" to "체크리스트 만들기",
                    "remind_me" to "알림 설정",
                    "open_chat" to "채팅 열기",
                    "language_lookup" to "문법 및 의미",
                    "downtime_saved" to "✓ 휴식 시간 {0} 설정됨",
                ),
            "zh" to
                mapOf(
                    "composer" to "写下笔记或调整 Vipi…",
                    "undo" to "撤销",
                    "save" to "保存",
                    "make_checklist" to "转为清单",
                    "remind_me" to "提醒我",
                    "open_chat" to "打开聊天",
                    "language_lookup" to "语法与释义",
                    "downtime_saved" to "✓ 免打扰已设为 {0}",
                ),
            "ar" to
                mapOf(
                    "composer" to "اكتب ملاحظة أو اضبط Vipi…",
                    "undo" to "تراجع",
                    "save" to "حفظ",
                    "make_checklist" to "إنشاء قائمة",
                    "remind_me" to "ذكّرني",
                    "open_chat" to "فتح الدردشة",
                    "language_lookup" to "القواعد والمعنى",
                    "downtime_saved" to "✓ تم ضبط وقت الهدوء على {0}",
                ),
            "hi" to
                mapOf(
                    "composer" to "नोट लिखें या Vipi समायोजित करें…",
                    "undo" to "पूर्ववत करें",
                    "save" to "सहेजें",
                    "make_checklist" to "सूची बनाएँ",
                    "remind_me" to "याद दिलाएँ",
                    "open_chat" to "चैट खोलें",
                    "language_lookup" to "व्याकरण और अर्थ",
                    "downtime_saved" to "✓ शांत समय {0} पर सेट",
                ),
            "ru" to
                mapOf(
                    "composer" to "Заметка или настройка Vipi…",
                    "undo" to "Отменить",
                    "save" to "Сохранить",
                    "make_checklist" to "Создать список",
                    "remind_me" to "Напомнить",
                    "open_chat" to "Открыть чат",
                    "language_lookup" to "Грамматика и смысл",
                    "downtime_saved" to "✓ Тихие часы: {0}",
                ),
            "tr" to
                mapOf(
                    "composer" to "Not yaz veya Vipi'yi ayarla…",
                    "undo" to "Geri al",
                    "save" to "Kaydet",
                    "make_checklist" to "Liste yap",
                    "remind_me" to "Hatırlat",
                    "open_chat" to "Sohbeti aç",
                    "language_lookup" to "Dilbilgisi ve anlam",
                    "downtime_saved" to "✓ Sessiz saatler {0} oldu",
                ),
            "sw" to
                mapOf(
                    "composer" to "Andika dokezo au rekebisha Vipi…",
                    "undo" to "Tendua",
                    "save" to "Hifadhi",
                    "make_checklist" to "Tengeneza orodha",
                    "remind_me" to "Nikumbushe",
                    "open_chat" to "Fungua gumzo",
                    "language_lookup" to "Sarufi na maana",
                    "downtime_saved" to "✓ Muda wa utulivu umewekwa {0}",
                ),
        )

    fun resolveChromeString(
        key: String,
        knownLanguage: String,
        targetLanguage: String,
        isHoldingToReveal: Boolean,
        literalArg: String? = null,
    ): String {
        val activeLang = canonicalLang(if (isHoldingToReveal) knownLanguage else targetLanguage)
        val table = stringsByLocale[activeLang] ?: stringsByLocale.getValue("en")
        val template = table[key] ?: stringsByLocale.getValue("en")[key] ?: key
        return if (literalArg != null) template.replace("{0}", literalArg) else template
    }

    fun extractProtectedLiterals(text: String): List<String> {
        val regex =
            Regex(
                "https?://[^\\s<>\"']+|(?<![A-Za-z0-9_])@[A-Za-z0-9_]+|#[^\\s#,.;:!?()\\[\\]{}]+|\\b\\d{1,2}:\\d{2}(?:\\s*(?:AM|PM|am|pm))?(?:\\s*[–-]\\s*\\d{1,2}:\\d{2}(?:\\s*(?:AM|PM|am|pm))?)?"
            )
        return regex
            .findAll(text)
            .map { match ->
                match.value.trimEnd('.', ',', '!', '?', ';', ':')
            }
            .toList()
    }

    fun canonicalLang(raw: String): String {
        val base = raw.trim().replace('_', '-').lowercase().substringBefore('-')
        return when (base) {
            "iw" -> "he"
            "in" -> "id"
            "nb",
            "nn" -> "no"
            "cmn" -> "zh"
            else -> base.ifEmpty { "en" }
        }
    }
}
