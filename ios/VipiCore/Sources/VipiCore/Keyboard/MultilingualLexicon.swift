import Foundation

/// Built-in seed dual-language & romanized frequency lexicon shared with Android `:core`.
public struct MultilingualLexicon: Sendable, Equatable {
    public let languageWords: [String: [String: Int]]
    public let unambiguousDiacritics: [String: [String: String]]
    public let minimalPairDiacritics: [String: [String: String]]
    public let romanizedWords: [String: [String: Int]]
    public let chatSlangShield: Set<String>

    public init(
        languageWords: [String: [String: Int]],
        unambiguousDiacritics: [String: [String: String]],
        minimalPairDiacritics: [String: [String: String]],
        romanizedWords: [String: [String: Int]],
        chatSlangShield: Set<String>
    ) {
        self.languageWords = languageWords
        self.unambiguousDiacritics = unambiguousDiacritics
        self.minimalPairDiacritics = minimalPairDiacritics
        self.romanizedWords = romanizedWords
        self.chatSlangShield = chatSlangShield
    }

    public func words(for language: String) -> [String: Int] {
        languageWords[KeyboardTextNormalizer.canonicalLanguage(language)] ?? [:]
    }

    public func romanized(for language: String) -> [String: Int] {
        romanizedWords[KeyboardTextNormalizer.canonicalLanguage(language)] ?? [:]
    }

    public func unambiguousDiacritic(for language: String, asciiLower: String) -> String? {
        unambiguousDiacritics[KeyboardTextNormalizer.canonicalLanguage(language)]?[asciiLower]
    }

    public func minimalPairDiacritic(for language: String, asciiLower: String) -> String? {
        minimalPairDiacritics[KeyboardTextNormalizer.canonicalLanguage(language)]?[asciiLower]
    }

    public static let defaultSeed: MultilingualLexicon = buildDefaultSeed()

    private static func tieredWords(_ tiers: [(Int, [String])]) -> [String: Int] {
        var map: [String: Int] = [:]
        for (tier, chunks) in tiers {
            for chunk in chunks {
                for word in chunk.split(separator: " ") where !word.isEmpty {
                    map[String(word)] = tier
                }
            }
        }
        return map
    }

    private static func buildDefaultSeed() -> MultilingualLexicon {
        let slangChunks = [
            "tbh ngl idk imo imho omg lol lmao brb btw rn irl smh fyi nvm ikr plz pls",
            "thx ty gonna wanna gotta kinda sorta yall nah yep yup nope haha hahaha",
            "jaja jajaja mdr ptdr"
        ]
        var slangSet: Set<String> = []
        for chunk in slangChunks {
            for word in chunk.split(separator: " ") where !word.isEmpty {
                slangSet.insert(String(word))
            }
        }
        return MultilingualLexicon(
            languageWords: [
                "en": buildEnglishSeed(),
                "es": buildSpanishSeed(),
                "fr": buildFrenchSeed(),
                "de": buildGermanSeed()
            ],
            unambiguousDiacritics: [
                "es": [
                    "manana": "mañana", "cafe": "café", "espanol": "español",
                    "tambien": "también", "corazon": "corazón", "facil": "fácil",
                    "musica": "música", "numero": "número", "dias": "días",
                    "adios": "adiós", "cancion": "canción", "avion": "avión"
                ],
                "fr": [
                    "cafe": "café", "francais": "français", "deja": "déjà",
                    "apres": "après", "tres": "très", "etre": "être",
                    "ecole": "école", "garcon": "garçon", "cote": "côté", "meme": "même"
                ],
                "de": [
                    "uber": "über", "fur": "für", "mussen": "müssen",
                    "konnen": "können", "zuruck": "zurück", "naturlich": "natürlich",
                    "spater": "später", "strasse": "straße", "heissen": "heißen"
                ]
            ],
            minimalPairDiacritics: [
                "es": [
                    "ano": "año", "papa": "papá", "esta": "está", "hablo": "habló",
                    "si": "sí", "tu": "tú", "el": "él", "mas": "más",
                    "como": "cómo", "donde": "dónde", "cuando": "cuándo", "que": "qué"
                ],
                "fr": [
                    "ou": "où", "la": "là", "a": "à", "sur": "sûr", "du": "dû"
                ],
                "de": [
                    "schon": "schön"
                ]
            ],
            romanizedWords: buildRomanizedSeed(),
            chatSlangShield: slangSet
        )
    }

    private static func buildEnglishSeed() -> [String: Int] {
        tieredWords([
            (10, ["the and for you that with this have from not"]),
            (
                9,
                [
                    "are was but all can out day get has him his how new now old",
                    "see two way who its let put say she too use"
                ]
            ),
            (
                8,
                [
                    "hello morning tomorrow today tonight thanks thank please coffee",
                    "lunch dinner work home time good great fine soon meet going",
                    "coming took called grab busy free here there where when what",
                    "about after before friend friends people message"
                ]
            ),
            (
                7,
                [
                    "hold hole come banana domain mercy morgan night bitten bitter",
                    "gracious arrogant ashtray okra chai cheek melted acres apes aver",
                    "sore may ten cat book music train airport downtown working",
                    "leaving invite many hilarious cute so at an in on to of is am be",
                    "my me we us it as by or if up go do hey welcome helpful one",
                    "definitely playing read ask"
                ]
            ),
            (6, ["cafe uber hotel taxi menu super no ok okay"])
        ])
    }

    private static func buildSpanishSeed() -> [String: Int] {
        tieredWords([
            (10, ["que de la el en es por con para una los las del al"]),
            (
                9,
                [
                    "hola gracias pero como cómo amigo amiga vamos ahora hasta luego",
                    "mañana café español también bien muy más mas nos vemos"
                ]
            ),
            (
                8,
                [
                    "buenos buenas días tardes noches tacos queso pan agua casa",
                    "tiempo día hoy ayer siempre nunca todo nada algo hablamos",
                    "quiero puedo tengo donde dónde cuando cuándo porque"
                ]
            ),
            (
                7,
                [
                    "corazón fácil música número adiós canción avión esta está este",
                    "esto papa papá ano año hablo habló si sí tu tú él qué sin"
                ]
            )
        ])
    }

    private static func buildFrenchSeed() -> [String: Int] {
        tieredWords([
            (10, ["de la le les des un une du au aux et est en que qui dans pour sur ou a"]),
            (
                9,
                [
                    "bonjour bonsoir salut merci beaucoup oui non avec sans demain",
                    "café français déjà après très être mais mois"
                ]
            ),
            (
                8,
                [
                    "boulangerie maison livre temps travail ami amie fais vais suis",
                    "sont nous vous ils elles aller allons allez voir viens ce"
                ]
            ),
            (
                7,
                ["école garçon côté même peut tout bien ici quoi je tu il elle on là dû où sûr à"]
            )
        ])
    }

    private static func buildGermanSeed() -> [String: Int] {
        tieredWords([
            (10, ["und der die das den dem ein eine ist sind nicht mit für auf"]),
            (
                9,
                [
                    "hallo guten morgen tag abend nacht danke bitte wichtig heute",
                    "gestern jetzt zeit weit über müssen können wir ihr sie ich du er"
                ]
            ),
            (
                8,
                [
                    "sprechen reden treffen gehen kommen sehen machen haben sein",
                    "buch musik haus arbeit freund gut viel alles bis"
                ]
            ),
            (7, ["zurück natürlich später groß straße heißen schon schön oder aber"])
        ])
    }

    private static func buildRomanizedSeed() -> [String: [String: Int]] {
        [
            "ja": tieredWords([
                (
                    9,
                    [
                        "konnichiwa konbanwa ohayo ohayou arigato arigatou gozaimasu",
                        "sumimasen ashita gomennasai sayonara kyou kinou genki desu",
                        "masu onegai onegaishimasu daijoubu daijobu watashi kawaii",
                        "oishii tanoshii yokatta ikimashou tabemashou ramen sushi",
                        "matcha hojicha sugoi hontou jaane mata"
                    ]
                )
            ]),
            "ar": tieredWords([
                (
                    9,
                    [
                        "marhaba mar7aba habibi 7abibi habibti yalla shukran shokran",
                        "ahlan sabah 9abah kheir khair bokra bukra wallah inshallah",
                        "mashallah hamdullah tamam kwayes tayeb khalas 5alas mafi",
                        "mushkila kifak keefak 3ala 3andi ta3al"
                    ]
                )
            ]),
            "hi": tieredWords([
                (
                    9,
                    [
                        "namaste dhanyavaad dhanyawad bhai yaar dost ghar bahut bohot",
                        "theek thik accha achha acha hai hain hoon kal aaj abhi haan",
                        "nahi nahin kya kaise kahan milte milna chalo baat zaroor",
                        "bilkul shayad aap mera tumhara"
                    ]
                )
            ]),
            "ko": tieredWords([
                (
                    9,
                    [
                        "annyeong annyeonghaseyo gamsahamnida gomawo mianhae saranghae",
                        "gwaenchana jinjja daebak naeil oneul oppa unnie hwaiting"
                    ]
                )
            ]),
            "ru": tieredWords([
                (
                    9,
                    [
                        "privet poka spasibo pozhaluysta khorosho horosho zavtra",
                        "segodnya davai davay ladno ochen"
                    ]
                )
            ]),
            "el": tieredWords([
                (
                    9,
                    [
                        "kalimera kalispera efxaristo efcharisto parakalo entaxei",
                        "entaxi avrio simera oraia"
                    ]
                )
            ]),
            "he": tieredWords([
                (
                    9,
                    [
                        "shalom toda bevakasha slicha boker tov mahar sababa beseder",
                        "lehitraot"
                    ]
                )
            ])
        ]
    }
}
