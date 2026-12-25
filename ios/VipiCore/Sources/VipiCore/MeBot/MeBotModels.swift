import Foundation

/// Closed-ontology intents for `"Me"` (zero-LLM personal vault reflection, routine, custom sound,
/// profile mirror, practice sandbox, and capture-first journal & braindump).
public enum MeBotIntent: String, CaseIterable, Equatable, Hashable, Sendable {
    case journalCapture = "journal_capture"
    case setRoutineWindow = "set_routine_window"
    case pauseRoutine = "pause_routine"
    case setContactEtiquette = "set_contact_etiquette"
    case toggleRoutineSharing = "toggle_routine_sharing"
    case manageCustomSound = "manage_custom_sound"
    case muteContact = "mute_contact"
    case toggleMessagePreviews = "toggle_message_previews"
    case showProfileCard = "show_profile_card"
    case shareInviteLink = "share_invite_link"
    case switchPracticeLanguage = "switch_practice_language"
    case managePaymentHandle = "manage_payment_handle"
    case practiceSandbox = "practice_sandbox"
    case languageLookup = "language_lookup"
    case createChecklist = "create_checklist"
    case setReminder = "set_reminder"
    case filterJournal = "filter_journal"
    case inspectLearnedMemory = "inspect_learned_memory"
    case exportBackup = "export_backup"
    case helpOverview = "help_overview"
    case teachAlias = "teach_alias"
    case undoLast = "undo_last"
    case openDeleteAccountSheet = "open_delete_account_sheet"

    public var isDestructive: Bool {
        self == .openDeleteAccountSheet
    }

    public var ordinalIndex: Int {
        switch self {
        case .journalCapture: return 0
        case .setRoutineWindow: return 1
        case .pauseRoutine: return 2
        case .setContactEtiquette: return 3
        case .toggleRoutineSharing: return 4
        case .manageCustomSound: return 5
        case .muteContact: return 6
        case .toggleMessagePreviews: return 7
        case .showProfileCard: return 8
        case .shareInviteLink: return 9
        case .switchPracticeLanguage: return 10
        case .managePaymentHandle: return 11
        case .practiceSandbox: return 12
        case .languageLookup: return 13
        case .createChecklist: return 14
        case .setReminder: return 15
        case .filterJournal: return 16
        case .inspectLearnedMemory: return 17
        case .exportBackup: return 18
        case .helpOverview: return 19
        case .teachAlias: return 20
        case .undoLast: return 21
        case .openDeleteAccountSheet: return 22
        }
    }
}

public enum RoutineWindowKind: String, CaseIterable, Equatable, Hashable, Sendable {
    case downtime = "downtime"
    case focus = "focus"
    case lunch = "lunch"
    case afterWork = "after_work"
}

public enum ContactEtiquetteOverride: String, CaseIterable, Equatable, Hashable, Sendable {
    case standard = "default"
    case vip = "vip"
    case quiet = "quiet"
}

public enum MeBotDialogueState: String, Equatable, Hashable, Sendable {
    case idle = "idle"
    case awaitingDisambiguation = "awaiting_disambiguation"
    case awaitingSlot = "awaiting_slot"
    case awaitingConfirm = "awaiting_confirm"
    case executed = "executed"
}

public enum MeBotPresentationTier: String, Equatable, Hashable, Sendable {
    case tier1Inline = "tier_1_inline"
    case tier2Sheet = "tier_2_sheet"
}

public enum MeBotCueChipKind: String, Equatable, Hashable, Sendable {
    case makeChecklist = "make_checklist"
    case remindMe = "remind_me"
    case openChat = "open_chat"
    case languageLookup = "language_lookup"
}

public struct MeBotCueChip: Equatable, Hashable, Sendable {
    public let kind: MeBotCueChipKind
    public let label: String
    public let payload: String

    public init(kind: MeBotCueChipKind, label: String, payload: String = "") {
        self.kind = kind
        self.label = label
        self.payload = payload
    }
}

public struct MeBotContact: Equatable, Hashable, Sendable {
    public let id: String
    public let displayName: String
    public let handle: String
    public let trusted: Bool

    public init(id: String, displayName: String, handle: String, trusted: Bool = true) {
        self.id = id
        self.displayName = displayName
        self.handle = handle
        self.trusted = trusted
    }
}

public struct RoutineWindowSpec: Equatable, Hashable, Sendable {
    public static let allDaysMask = 127
    public static let weekdaysMask = 31
    public static let weekendsMask = 96

    public let kind: RoutineWindowKind
    public let startMin: Int
    public let endMin: Int
    public let daysMask: Int

    public init(
        kind: RoutineWindowKind,
        startMin: Int,
        endMin: Int,
        daysMask: Int = RoutineWindowSpec.allDaysMask
    ) {
        self.kind = kind
        self.startMin = startMin
        self.endMin = endMin
        self.daysMask = daysMask
    }
}

public struct MeBotSlots: Equatable, Hashable, Sendable {
    public var windowKind: RoutineWindowKind?
    public var startMin: Int?
    public var endMin: Int?
    public var daysMask: Int?
    public var durationMin: Int?
    public var contactId: String?
    public var ambiguousContactIds: [String]
    public var ambiguousTimeOptions: [String]
    public var etiquetteOverride: ContactEtiquetteOverride?
    public var enabled: Bool?
    public var soundAction: String?
    public var languageCode: String?
    public var lookupQuery: String?
    public var checklistItems: [String]
    public var reminderText: String?
    public var reminderWhenBucket: String?
    public var filterTag: String?
    public var filterFacet: String?
    public var sandboxMode: String?
    public var paymentRail: String?
    public var paymentHandle: String?
    public var taughtPhrase: String?
    public var taughtTargetPhrase: String?

    public init(
        windowKind: RoutineWindowKind? = nil,
        startMin: Int? = nil,
        endMin: Int? = nil,
        daysMask: Int? = nil,
        durationMin: Int? = nil,
        contactId: String? = nil,
        ambiguousContactIds: [String] = [],
        ambiguousTimeOptions: [String] = [],
        etiquetteOverride: ContactEtiquetteOverride? = nil,
        enabled: Bool? = nil,
        soundAction: String? = nil,
        languageCode: String? = nil,
        lookupQuery: String? = nil,
        checklistItems: [String] = [],
        reminderText: String? = nil,
        reminderWhenBucket: String? = nil,
        filterTag: String? = nil,
        filterFacet: String? = nil,
        sandboxMode: String? = nil,
        paymentRail: String? = nil,
        paymentHandle: String? = nil,
        taughtPhrase: String? = nil,
        taughtTargetPhrase: String? = nil
    ) {
        self.windowKind = windowKind
        self.startMin = startMin
        self.endMin = endMin
        self.daysMask = daysMask
        self.durationMin = durationMin
        self.contactId = contactId
        self.ambiguousContactIds = ambiguousContactIds
        self.ambiguousTimeOptions = ambiguousTimeOptions
        self.etiquetteOverride = etiquetteOverride
        self.enabled = enabled
        self.soundAction = soundAction
        self.languageCode = languageCode
        self.lookupQuery = lookupQuery
        self.checklistItems = checklistItems
        self.reminderText = reminderText
        self.reminderWhenBucket = reminderWhenBucket
        self.filterTag = filterTag
        self.filterFacet = filterFacet
        self.sandboxMode = sandboxMode
        self.paymentRail = paymentRail
        self.paymentHandle = paymentHandle
        self.taughtPhrase = taughtPhrase
        self.taughtTargetPhrase = taughtTargetPhrase
    }
}

public struct LearnedAlias: Equatable, Hashable, Sendable {
    public let phrase: String
    public let intent: MeBotIntent
    public let slots: MeBotSlots
    public var weightBp: Int
    public var confirmCount: Int
    public let explicit: Bool
    public var lastUsedMs: Int64

    public init(
        phrase: String,
        intent: MeBotIntent,
        slots: MeBotSlots = MeBotSlots(),
        weightBp: Int,
        confirmCount: Int,
        explicit: Bool,
        lastUsedMs: Int64
    ) {
        self.phrase = phrase
        self.intent = intent
        self.slots = slots
        self.weightBp = weightBp
        self.confirmCount = confirmCount
        self.explicit = explicit
        self.lastUsedMs = lastUsedMs
    }
}

public enum FrameSlotRole: String, Equatable, Hashable, Sendable {
    case timeStart = "time_start"
    case timeEnd = "time_end"
    case contact = "contact"
    case duration = "duration"
}

public struct InducedFrame: Equatable, Hashable, Sendable {
    public let patternTokens: [String]
    public let roles: [FrameSlotRole]
    public let intent: MeBotIntent
    public let defaultWindowKind: RoutineWindowKind?
    public let confirmCount: Int
    public let lastUsedMs: Int64

    public init(
        patternTokens: [String],
        roles: [FrameSlotRole],
        intent: MeBotIntent,
        defaultWindowKind: RoutineWindowKind? = nil,
        confirmCount: Int = 1,
        lastUsedMs: Int64 = 0
    ) {
        self.patternTokens = patternTokens
        self.roles = roles
        self.intent = intent
        self.defaultWindowKind = defaultWindowKind
        self.confirmCount = confirmCount
        self.lastUsedMs = lastUsedMs
    }
}

public struct LearnedTypoEntry: Equatable, Hashable, Sendable {
    public let typo: String
    public let canonical: String
    public let count: Int
    public let explicit: Bool
    public let lastUsedMs: Int64

    public init(typo: String, canonical: String, count: Int, explicit: Bool, lastUsedMs: Int64) {
        self.typo = typo
        self.canonical = canonical
        self.count = count
        self.explicit = explicit
        self.lastUsedMs = lastUsedMs
    }
}

public struct MeBotReminderEntry: Equatable, Hashable, Sendable {
    public let text: String
    public let bucket: String

    public init(text: String, bucket: String) {
        self.text = text
        self.bucket = bucket
    }
}

public struct MeBotVaultState: Equatable, Sendable {
    public var routineWindows: [RoutineWindowKind: RoutineWindowSpec]
    public var routinePausedUntilMs: Int64?
    public var routineSharingEnabled: Bool
    public var messagePreviewsEnabled: Bool
    public var practiceLanguage: String
    public var customSoundMode: String
    public var contactEtiquette: [String: ContactEtiquetteOverride]
    public var mutedContactsUntilMs: [String: Int64]
    public var paymentHandles: [String: String]
    public var journalEntries: [String]
    public var checklists: [[String]]
    public var reminders: [MeBotReminderEntry]

    public init(
        routineWindows: [RoutineWindowKind: RoutineWindowSpec] = [:],
        routinePausedUntilMs: Int64? = nil,
        routineSharingEnabled: Bool = true,
        messagePreviewsEnabled: Bool = true,
        practiceLanguage: String = "es",
        customSoundMode: String = "default",
        contactEtiquette: [String: ContactEtiquetteOverride] = [:],
        mutedContactsUntilMs: [String: Int64] = [:],
        paymentHandles: [String: String] = [:],
        journalEntries: [String] = [],
        checklists: [[String]] = [],
        reminders: [MeBotReminderEntry] = []
    ) {
        self.routineWindows = routineWindows
        self.routinePausedUntilMs = routinePausedUntilMs
        self.routineSharingEnabled = routineSharingEnabled
        self.messagePreviewsEnabled = messagePreviewsEnabled
        self.practiceLanguage = practiceLanguage
        self.customSoundMode = customSoundMode
        self.contactEtiquette = contactEtiquette
        self.mutedContactsUntilMs = mutedContactsUntilMs
        self.paymentHandles = paymentHandles
        self.journalEntries = journalEntries
        self.checklists = checklists
        self.reminders = reminders
    }
}

public struct MeBotUndoEntry: Equatable, Sendable {
    public let stepId: Int
    public let summaryKey: String
    public let previousVault: MeBotVaultState
    public let triggeredAliasPhrase: String?
    public let residualIntent: MeBotIntent?
    public let residualFeatures: [String]
}

public struct MeBotTurnResult: Equatable, Sendable {
    public let intent: MeBotIntent
    public let confidenceBp: Int
    public let marginBp: Int
    public let dialogueState: MeBotDialogueState
    public let tier: MeBotPresentationTier
    public let slots: MeBotSlots
    public let cueChips: [MeBotCueChip]
    public let disambiguationOptions: [MeBotIntent]
    public let ambiguousSlotName: String?
    public let sheetId: String?
    public let requiresExplicitAuth: Bool
    public let mutatedVault: Bool
    public let undoDepth: Int
    public let narrativeCaptured: Bool
    public let normalizedTokens: [String]
    public let correctedTypos: [String: String]
}

public struct ReflectionSignals: Equatable, Sendable {
    public let isColdReEntry: Bool
    public let isInDowntime: Bool
    public let isGuestAccount: Bool
    public let nowMs: Int64
    public let lastReflectionShownAtMs: Int64?
    public let fridayLatePauseCount21d: Int
    public let lateDeferCountByPeer21d: [String: Int]

    public init(
        isColdReEntry: Bool,
        isInDowntime: Bool,
        isGuestAccount: Bool,
        nowMs: Int64,
        lastReflectionShownAtMs: Int64?,
        fridayLatePauseCount21d: Int = 0,
        lateDeferCountByPeer21d: [String: Int] = [:]
    ) {
        self.isColdReEntry = isColdReEntry
        self.isInDowntime = isInDowntime
        self.isGuestAccount = isGuestAccount
        self.nowMs = nowMs
        self.lastReflectionShownAtMs = lastReflectionShownAtMs
        self.fridayLatePauseCount21d = fridayLatePauseCount21d
        self.lateDeferCountByPeer21d = lateDeferCountByPeer21d
    }
}

public struct ReflectionSuggestion: Equatable, Sendable {
    public let kind: String
    public let targetPeerId: String?
    public let suggestedIntent: MeBotIntent
}

/// Curated Day-1 14-locale chrome & literal-safe zero-separation immersion renderer for `"Me"`.
public enum MeBotImmersionRenderer: Sendable {
    public static let supportedDay1Locales: Set<String> = [
        "en", "es", "fr", "de", "it", "pt", "ja", "ko", "zh", "ar", "hi", "ru", "tr", "sw"
    ]

    private static let stringsByLocale: [String: [String: String]] = [
        "en": [
            "composer": "Write a note or adjust Vipi…",
            "undo": "Undo",
            "save": "Save",
            "make_checklist": "Make checklist",
            "remind_me": "Remind me",
            "open_chat": "Open chat",
            "language_lookup": "Grammar & meaning",
            "downtime_saved": "✓ Downtime set to {0}"
        ],
        "es": [
            "composer": "Escribe una nota o ajusta Vipi…",
            "undo": "Deshacer",
            "save": "Guardar",
            "make_checklist": "Crear lista",
            "remind_me": "Recordarme",
            "open_chat": "Abrir chat",
            "language_lookup": "Gramática y sentido",
            "downtime_saved": "✓ Descanso ajustado a {0}"
        ],
        "fr": [
            "composer": "Écrire une note ou régler Vipi…",
            "undo": "Annuler",
            "save": "Enregistrer",
            "make_checklist": "Créer une liste",
            "remind_me": "Me rappeler",
            "open_chat": "Ouvrir le chat",
            "language_lookup": "Grammaire et sens",
            "downtime_saved": "✓ Repos réglé sur {0}"
        ],
        "de": [
            "composer": "Notiz schreiben oder Vipi anpassen…",
            "undo": "Rückgängig",
            "save": "Speichern",
            "make_checklist": "Checkliste erstellen",
            "remind_me": "Erinnern",
            "open_chat": "Chat öffnen",
            "language_lookup": "Grammatik & Bedeutung",
            "downtime_saved": "✓ Ruhezeit auf {0} gesetzt"
        ],
        "it": [
            "composer": "Scrivi una nota o regola Vipi…",
            "undo": "Annulla",
            "save": "Salva",
            "make_checklist": "Crea elenco",
            "remind_me": "Ricordamelo",
            "open_chat": "Apri chat",
            "language_lookup": "Grammatica e senso",
            "downtime_saved": "✓ Pausa impostata su {0}"
        ],
        "pt": [
            "composer": "Escreva uma nota ou ajuste o Vipi…",
            "undo": "Desfazer",
            "save": "Salvar",
            "make_checklist": "Criar lista",
            "remind_me": "Lembrar-me",
            "open_chat": "Abrir conversa",
            "language_lookup": "Gramática e sentido",
            "downtime_saved": "✓ Descanso definido para {0}"
        ],
        "ja": [
            "composer": "メモを書くかVipiを調整…",
            "undo": "元に戻す",
            "save": "保存",
            "make_checklist": "チェックリスト作成",
            "remind_me": "リマインド",
            "open_chat": "チャットを開く",
            "language_lookup": "文法と意味",
            "downtime_saved": "✓ おやすみ時間を {0} に設定"
        ],
        "ko": [
            "composer": "메모 작성 또는 Vipi 설정…",
            "undo": "실행 취소",
            "save": "저장",
            "make_checklist": "체크리스트 만들기",
            "remind_me": "알림 설정",
            "open_chat": "채팅 열기",
            "language_lookup": "문법 및 의미",
            "downtime_saved": "✓ 휴식 시간 {0} 설정됨"
        ],
        "zh": [
            "composer": "写下笔记或调整 Vipi…",
            "undo": "撤销",
            "save": "保存",
            "make_checklist": "转为清单",
            "remind_me": "提醒我",
            "open_chat": "打开聊天",
            "language_lookup": "语法与释义",
            "downtime_saved": "✓ 免打扰已设为 {0}"
        ],
        "ar": [
            "composer": "اكتب ملاحظة أو اضبط Vipi…",
            "undo": "تراجع",
            "save": "حفظ",
            "make_checklist": "إنشاء قائمة",
            "remind_me": "ذكّرني",
            "open_chat": "فتح الدردشة",
            "language_lookup": "القواعد والمعنى",
            "downtime_saved": "✓ تم ضبط وقت الهدوء على {0}"
        ],
        "hi": [
            "composer": "नोट लिखें या Vipi समायोजित करें…",
            "undo": "पूर्ववत करें",
            "save": "सहेजें",
            "make_checklist": "सूची बनाएँ",
            "remind_me": "याद दिलाएँ",
            "open_chat": "चैट खोलें",
            "language_lookup": "व्याकरण और अर्थ",
            "downtime_saved": "✓ शांत समय {0} पर सेट"
        ],
        "ru": [
            "composer": "Заметка или настройка Vipi…",
            "undo": "Отменить",
            "save": "Сохранить",
            "make_checklist": "Создать список",
            "remind_me": "Напомнить",
            "open_chat": "Открыть чат",
            "language_lookup": "Грамматика и смысл",
            "downtime_saved": "✓ Тихие часы: {0}"
        ],
        "tr": [
            "composer": "Not yaz veya Vipi'yi ayarla…",
            "undo": "Geri al",
            "save": "Kaydet",
            "make_checklist": "Liste yap",
            "remind_me": "Hatırlat",
            "open_chat": "Sohbeti aç",
            "language_lookup": "Dilbilgisi ve anlam",
            "downtime_saved": "✓ Sessiz saatler {0} oldu"
        ],
        "sw": [
            "composer": "Andika dokezo au rekebisha Vipi…",
            "undo": "Tendua",
            "save": "Hifadhi",
            "make_checklist": "Tengeneza orodha",
            "remind_me": "Nikumbushe",
            "open_chat": "Fungua gumzo",
            "language_lookup": "Sarufi na maana",
            "downtime_saved": "✓ Muda wa utulivu umewekwa {0}"
        ]
    ]

    public static func resolveChromeString(
        key: String,
        knownLanguage: String,
        targetLanguage: String,
        isHoldingToReveal: Bool,
        literalArg: String? = nil
    ) -> String {
        let activeLang = canonicalLang(isHoldingToReveal ? knownLanguage : targetLanguage)
        let table = stringsByLocale[activeLang] ?? stringsByLocale["en"] ?? [:]
        let template = table[key] ?? stringsByLocale["en"]?[key] ?? key
        guard let literalArg else { return template }
        return template.replacingOccurrences(of: "{0}", with: literalArg)
    }

    public static func extractProtectedLiterals(_ text: String) -> [String] {
        let pattern =
            #"https?://[^\s<>"']+|(?<![A-Za-z0-9_])@[A-Za-z0-9_]+|#[^\s#,.;:!?()\[\]{}]+"#
            + #"|\b\d{1,2}:\d{2}(?:\s*(?:AM|PM|am|pm))?(?:\s*[–-]\s*\d{1,2}:\d{2}(?:\s*(?:AM|PM|am|pm))?)?"#
        guard let regex = try? NSRegularExpression(pattern: pattern) else { return [] }
        let nsRange = NSRange(text.startIndex..<text.endIndex, in: text)
        let trimChars = CharacterSet(charactersIn: ".,!?;:")
        return regex.matches(in: text, range: nsRange).compactMap { match in
            guard let range = Range(match.range, in: text) else { return nil }
            return String(text[range]).trimmingCharacters(in: trimChars)
        }
    }

    public static func canonicalLang(_ raw: String) -> String {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "_", with: "-")
            .lowercased()
        let base = trimmed.split(separator: "-").first.map(String.init) ?? ""
        switch base {
        case "iw": return "he"
        case "in": return "id"
        case "nb", "nn": return "no"
        case "cmn": return "zh"
        case "": return "en"
        default: return base
        }
    }
}
