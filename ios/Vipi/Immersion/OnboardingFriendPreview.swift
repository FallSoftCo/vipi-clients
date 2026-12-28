import Foundation
import VipiCore

/// Vivid, idiomatic 2-bubble friend texting exchange for Onboarding Step 1 (Hero) and Step 3
/// (Interactive Deep/Shallow + Hold-to-Peek Preview). Replaces weak textbook café phrases.
enum OnboardingFriendPreview {
    struct Entry: Sendable {
        let incomingText: String
        let incomingPhrase: String
        let outgoingText: String
        let outgoingPhrase: String
    }

    struct Exchange: Sendable {
        let incoming: ImmersionPresentation
        let outgoing: ImmersionPresentation
        let speechSample: String
    }

    static let entries: [String: Entry] = [
        "en": .init(
            incomingText:
                "Wait — did you actually make it onto the last train? Tell me everything when you get home, I saved you some warm dinner.",
            incomingPhrase: "warm dinner",
            outgoingText: "Barely made it! Still catching my breath — see you in ten minutes.",
            outgoingPhrase: "ten minutes"
        ),
        "es": .init(
            incomingText:
                "Espera, ¿de verdad alcanzaste el último tren? Cuéntame todo cuando llegues a casa, te guardé cena caliente.",
            incomingPhrase: "cena caliente",
            outgoingText: "¡Casi no llego! Todavía recuperando el aliento — nos vemos en diez minutos.",
            outgoingPhrase: "diez minutos"
        ),
        "fr": .init(
            incomingText:
                "Attends — tu as vraiment eu le dernier train ? Raconte-moi tout en rentrant, je t’ai gardé un dîner chaud.",
            incomingPhrase: "dîner chaud",
            outgoingText: "De justesse ! Je reprends encore mon souffle — à dans dix minutes.",
            outgoingPhrase: "dix minutes"
        ),
        "de": .init(
            incomingText:
                "Warte mal — hast du den letzten Zug wirklich noch erwischt? Erzähl mir alles, wenn du zu Hause bist, ich habe dir warmes Abendessen aufgehoben.",
            incomingPhrase: "warmes Abendessen",
            outgoingText: "Gerade so geschafft! Ich hole noch kurz Luft — bis in zehn Minuten.",
            outgoingPhrase: "zehn Minuten"
        ),
        "it": .init(
            incomingText:
                "Aspetta — sei davvero riuscito a prendere l’ultimo treno? Raccontami tutto quando torni a casa, ti ho tenuto la cena calda.",
            incomingPhrase: "cena calda",
            outgoingText: "Per un pelo! Sto ancora riprendendo fiato — ci vediamo tra dieci minuti.",
            outgoingPhrase: "dieci minuti"
        ),
        "pt": .init(
            incomingText:
                "Espera — você conseguiu mesmo pegar o último trem? Me conta tudo quando chegar em casa, guardei um jantar quentinho pra você.",
            incomingPhrase: "jantar quentinho",
            outgoingText: "Por pouco! Ainda recuperando o fôlego — te vejo em dez minutos.",
            outgoingPhrase: "dez minutos"
        ),
        "ja": .init(
            incomingText: "待って、終電に本当に間に合った？帰ったら全部聞かせてね、温かいごはん取っておいたよ。",
            incomingPhrase: "温かいごはん",
            outgoingText: "ギリギリ間に合った！まだ息切れしてるよ、あと10分で着くね。",
            outgoingPhrase: "10分"
        ),
        "ko": .init(
            incomingText: "잠깐, 막차 진짜 탔어? 집에 오면 다 얘기해 줘, 따뜻한 저녁 남겨 뒀어.",
            incomingPhrase: "따뜻한 저녁",
            outgoingText: "겨우 탔어! 아직 숨 좀 돌리는 중이야 — 10분 뒤에 봐.",
            outgoingPhrase: "10분"
        ),
        "zh": .init(
            incomingText: "等等，你真的赶上末班车了吗？回家跟我说说，我给你留了热晚饭。",
            incomingPhrase: "热晚饭",
            outgoingText: "差点没赶上！我还在喘气呢——十分钟后见。",
            outgoingPhrase: "十分钟"
        ),
        "ar": .init(
            incomingText: "انتظر — هل لحقت فعلًا بآخر قطار؟ احكِ لي كل شيء عندما تصل إلى البيت، لقد تركت لك عشاءً دافئًا.",
            incomingPhrase: "عشاءً دافئًا",
            outgoingText: "لحقت بصعوبة! ما زلت ألتقط أنفاسي — أراك بعد عشر دقائق.",
            outgoingPhrase: "عشر دقائق"
        ),
        "hi": .init(
            incomingText: "रुको — क्या तुम सच में आखिरी ट्रेन पकड़ पाए? घर पहुँचकर सब बताना, मैंने तुम्हारे लिए गरम खाना रखा है।",
            incomingPhrase: "गरम खाना",
            outgoingText: "मुश्किल से पकड़ पाया! अभी साँस फूल रही है — दस मिनट में मिलते हैं।",
            outgoingPhrase: "दस मिनट"
        ),
        "ru": .init(
            incomingText:
                "Погоди — ты правда успел на последний поезд? Расскажешь всё, когда придёшь домой, я оставила тебе тёплый ужин.",
            incomingPhrase: "тёплый ужин",
            outgoingText: "Еле успел! Всё ещё перевожу дух — увидимся через десять минут.",
            outgoingPhrase: "десять минут"
        ),
        "sw": .init(
            incomingText:
                "Subiri — kweli uliiwahi treni ya mwisho? Niambie yote ukifika nyumbani, nimekuwekea chakula cha jioni cha moto.",
            incomingPhrase: "chakula cha jioni cha moto",
            outgoingText: "Niliwahi kwa shida! Bado ninapumua kwa haraka — tutaonana baada ya dakika kumi.",
            outgoingPhrase: "dakika kumi"
        ),
        "nl": .init(
            incomingText:
                "Wacht — heb je de laatste trein echt nog gehaald? Vertel me alles als je thuis bent, ik heb warm eten voor je bewaard.",
            incomingPhrase: "warm eten",
            outgoingText: "Maar net gehaald! Even op adem komen — tot over tien minuten.",
            outgoingPhrase: "tien minuten"
        ),
        "pl": .init(
            incomingText:
                "Czekaj — naprawdę zdążyłeś na ostatni pociąg? Opowiesz mi wszystko, jak wrócisz do domu, zostawiłem ci ciepłą kolację.",
            incomingPhrase: "ciepłą kolację",
            outgoingText: "Ledwo zdążyłem! Wciąż łapię oddech — widzimy się za dziesięć minut.",
            outgoingPhrase: "dziesięć minut"
        ),
        "tr": .init(
            incomingText:
                "Dur — son trene gerçekten yetişebildin mi? Eve gelince her şeyi anlat, sana sıcak yemek ayırdım.",
            incomingPhrase: "sıcak yemek",
            outgoingText: "Zor yetiştim! Hâlâ nefes nefeseyim — on dakika sonra görüşürüz.",
            outgoingPhrase: "on dakika"
        ),
        "vi": .init(
            incomingText:
                "Khoan đã — bạn kịp chuyến tàu cuối thật à? Về nhà kể hết mình nghe nhé, mình để sẵn bữa tối nóng rồi.",
            incomingPhrase: "bữa tối nóng",
            outgoingText: "Kịp sát nút! Vẫn đang thở hồng hộc đây — mười phút nữa gặp nhé.",
            outgoingPhrase: "mười phút"
        ),
        "id": .init(
            incomingText:
                "Tunggu — kamu beneran keburu naik kereta terakhir? Cerita semuanya pas sampai rumah ya, aku simpenin makan malam hangat buat kamu.",
            incomingPhrase: "makan malam hangat",
            outgoingText: "Nyaris nggak keburu! Masih ngos-ngosan nih — ketemu sepuluh menit lagi ya.",
            outgoingPhrase: "sepuluh menit"
        ),
        "sv": .init(
            incomingText:
                "Vänta — hann du verkligen med sista tåget? Berätta allt när du kommer hem, jag har sparat varm middag åt dig.",
            incomingPhrase: "varm middag",
            outgoingText: "Precis! Hämtar fortfarande andan — ses om tio minuter.",
            outgoingPhrase: "tio minuter"
        ),
        "el": .init(
            incomingText:
                "Περίμενε — πρόλαβες όντως το τελευταίο τρένο; Πες μου τα όλα όταν φτάσεις σπίτι, σου κράτησα ζεστό δείπνο.",
            incomingPhrase: "ζεστό δείπνο",
            outgoingText: "Ίσα που το πρόλαβα! Ακόμα παίρνω ανάσα — τα λέμε σε δέκα λεπτά.",
            outgoingPhrase: "δέκα λεπτά"
        ),
        "he": .init(
            incomingText: "רגע — באמת הספקת לרכבת האחרונה? ספר לי הכול כשתגיע הביתה, שמרתי לך ארוחת ערב חמה.",
            incomingPhrase: "ארוחת ערב חמה",
            outgoingText: "בקושי הספקתי! עוד מסדיר נשימה — נתראה בעוד עשר דקות.",
            outgoingPhrase: "עשר דקות"
        ),
        "uk": .init(
            incomingText:
                "Зачекай — ти справді встиг на останній потяг? Розкажеш усе, коли прийдеш додому, я залишила тобі теплу вечерю.",
            incomingPhrase: "теплу вечерю",
            outgoingText: "Ледве встиг! Досі переводжу подих — побачимося за десять хвилин.",
            outgoingPhrase: "десять хвилин"
        ),
        "ro": .init(
            incomingText:
                "Stai — chiar ai prins ultimul tren? Îmi povestești tot când ajungi acasă, ți-am păstrat cină caldă.",
            incomingPhrase: "cină caldă",
            outgoingText: "La limită! Încă îmi trag sufletul — ne vedem în zece minute.",
            outgoingPhrase: "zece minute"
        ),
        "cs": .init(
            incomingText:
                "Počkej — fakt jsi stihl poslední vlak? Pověz mi všechno, až přijdeš domů, nechal jsem ti teplou večeři.",
            incomingPhrase: "teplou večeři",
            outgoingText: "Jen tak tak! Pořád popadám dech — uvidíme se za deset minut.",
            outgoingPhrase: "deset minut"
        ),
        "hu": .init(
            incomingText:
                "Várj — tényleg elérted az utolsó vonatot? Mesélj el mindent, ha hazaértél, tettem félre neked meleg vacsorát.",
            incomingPhrase: "meleg vacsorát",
            outgoingText: "Épp csak elértem! Még fújom magam — tíz perc múlva találkozunk.",
            outgoingPhrase: "tíz perc"
        ),
        "fi": .init(
            incomingText:
                "Odota — ehditkö oikeasti viimeiseen junaan? Kerro kaikki kun pääset kotiin, säästin sinulle lämmintä ruokaa.",
            incomingPhrase: "lämmintä ruokaa",
            outgoingText: "Tuskin ehdin! Hengästyttää vielä — nähdään kymmenen minuutin päästä.",
            outgoingPhrase: "kymmenen minuutin"
        ),
        "da": .init(
            incomingText:
                "Vent — nåede du virkelig det sidste tog? Fortæl mig alt, når du kommer hjem, jeg har gemt varm aftensmad til dig.",
            incomingPhrase: "varm aftensmad",
            outgoingText: "Lige akkurat! Får stadig pusten igen — ses om ti minutter.",
            outgoingPhrase: "ti minutter"
        ),
        "no": .init(
            incomingText:
                "Vent — rakk du virkelig det siste toget? Fortell meg alt når du kommer hjem, jeg har spart varm middag til deg.",
            incomingPhrase: "varm middag",
            outgoingText: "Så vidt! Prøver fortsatt å få igjen pusten — sees om ti minutter.",
            outgoingPhrase: "ti minutter"
        ),
        "ca": .init(
            incomingText:
                "Espera — de veritat vas agafar l’últim tren? Explica-m’ho tot quan arribis a casa, t’he guardat sopar calent.",
            incomingPhrase: "sopar calent",
            outgoingText: "Pels pèls! Encara agafo aire — ens veiem d’aquí a deu minuts.",
            outgoingPhrase: "deu minuts"
        ),
        "ms": .init(
            incomingText:
                "Tunggu — awak betul-betul sempat naik kereta api terakhir? Cerita semua bila sampai rumah nanti, saya simpankan makan malam panas.",
            incomingPhrase: "makan malam panas",
            outgoingText: "Nyaris tak sempat! Masih termengah-mengah — jumpa dalam sepuluh minit.",
            outgoingPhrase: "sepuluh minit"
        )
    ]

    static func exchange(for pair: TranslationPair) -> Exchange? {
        guard let source = entries[pair.source], let target = entries[pair.target],
            let incoming = makePresentation(
                original: source.incomingText,
                originalPhrase: source.incomingPhrase,
                translation: target.incomingText,
                translatedPhrase: target.incomingPhrase
            ),
            let outgoing = makePresentation(
                original: source.outgoingText,
                originalPhrase: source.outgoingPhrase,
                translation: target.outgoingText,
                translatedPhrase: target.outgoingPhrase
            )
        else { return nil }
        return Exchange(incoming: incoming, outgoing: outgoing, speechSample: target.incomingPhrase)
    }

    private static func makePresentation(
        original: String,
        originalPhrase: String,
        translation: String,
        translatedPhrase: String
    ) -> ImmersionPresentation? {
        let range = (original as NSString).range(of: originalPhrase)
        let targetRange = (translation as NSString).range(of: translatedPhrase)
        guard range.location != NSNotFound, targetRange.location != NSNotFound else { return nil }
        return .complete(
            .init(
                original: original,
                translation: translation,
                spans: [
                    .init(
                        range: range,
                        original: originalPhrase,
                        translated: translatedPhrase,
                        targetRange: targetRange
                    )
                ]
            )
        )
    }
}
