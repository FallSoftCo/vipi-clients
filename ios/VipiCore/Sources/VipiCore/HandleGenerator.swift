import Foundation

/// Generates human-readable, allowlisted Vipi handles matching the backend contract
/// (`^[a-z][a-z0-9_]{2,23}$`) without drawing from OAuth PII or requiring a blocklist.
public enum HandleGenerator: Sendable {
    private static let reserved: Set<String> = [
        "vipi", "vbot", "bot", "admin", "administrator",
        "support", "security", "fallsoft", "mambovipi", "system"
    ]

    public static let adjectives: [String] = [
        "amber", "april", "azure", "breezy", "bright", "brisk", "calm", "candid",
        "chilly", "citrus", "clear", "clever", "cloudy", "cobalt", "copper", "coral",
        "cozy", "crisp", "dapper", "dawn", "dewy", "early", "easy", "emerald",
        "even", "fair", "festive", "fleet", "fluent", "fond", "forest", "fresh",
        "frosty", "gentle", "glad", "gleam", "golden", "good", "grand", "green",
        "harbor", "hazel", "hearth", "honest", "humble", "indigo", "ivory", "jade",
        "jolly", "keen", "kind", "lively", "lofty", "loyal", "lucid", "lucky",
        "lunar", "mellow", "merry", "mild", "minty", "misty", "modern", "mossy",
        "neat", "nimble", "noble", "nordic", "ochre", "olive", "open", "opal",
        "pacific", "pastel", "perky", "placid", "playful", "plum", "polite", "proud",
        "quick", "quiet", "radiant", "rainy", "ready", "rosy", "russet", "rustic",
        "sage", "sandy", "savvy", "serene", "shiny", "sienna", "silver", "simple",
        "sleek", "smart", "smooth", "snowy", "solar", "solid", "spry", "starry",
        "steady", "sunny", "swift", "teal", "tidy", "timely", "topaz", "true",
        "velvet", "verdant", "vivid", "warm", "wavy", "windy", "wise", "witty",
        "wooden", "zesty", "alpine", "arctic", "autumn", "coastal", "meadow", "spring"
    ]

    public static let nouns: [String] = [
        "acorn", "alder", "alpaca", "anchor", "antler", "apple", "apricot", "arch",
        "aspen", "aster", "atoll", "aurora", "badger", "bamboo", "banyan", "barley",
        "basalt", "beacon", "beaver", "birch", "bison", "bloom", "breeze", "bridge",
        "brook", "canyon", "caribou", "cedar", "cinder", "cliff", "clover", "comet",
        "compass", "condor", "cosmos", "cove", "crane", "creek", "crocus", "cypress",
        "dahlia", "delta", "dolphin", "dove", "dune", "eagle", "echo", "egret",
        "elm", "ember", "falcon", "fennel", "fern", "finch", "fjord", "flint",
        "flora", "fox", "gazelle", "gecko", "geyser", "ginger", "glacier", "glade",
        "grove", "hawk", "heather", "heron", "hill", "holly", "horizon", "ibis",
        "island", "ivy", "jasper", "jay", "juniper", "kayak", "kestrel", "kiwi",
        "koala", "lagoon", "lantern", "larch", "lark", "laurel", "lemur", "lilac",
        "linden", "linnet", "lotus", "lynx", "magpie", "mango", "maple", "marlin",
        "marmot", "mesa", "mint", "monarch", "myrtle", "narwhal", "nebula", "nectar",
        "newt", "nutmeg", "oak", "oasis", "ocelot", "onyx", "orchid", "oriole",
        "osprey", "otter", "owl", "panda", "panther", "papaya", "pebble", "pelican",
        "pepper", "petal", "phoenix", "pine", "plover", "poplar", "puffin", "quail",
        "quartz", "quince", "raven", "redwood", "reef", "ridge", "river", "robin",
        "rowan", "saffron", "salmon", "sequoia", "shore", "sparrow", "spruce", "stone",
        "stream", "summit", "swallow", "terrace", "thistle", "thrush", "thyme", "tide",
        "timber", "toucan", "trail", "tulip", "tundra", "turtle", "valley", "violet",
        "walnut", "warbler", "wave", "willow", "wren", "yarrow", "zephyr"
    ]

    public static func generate(excluding: String? = nil) -> String {
        var generator = SystemRandomNumberGenerator()
        return generate(excluding: excluding, using: &generator)
    }

    public static func generate<G: RandomNumberGenerator>(
        excluding: String? = nil, using generator: inout G
    ) -> String {
        let avoided = excluding?.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        for _ in 0..<16 {
            let adjective = adjectives[Int.random(in: 0..<adjectives.count, using: &generator)]
            let noun = nouns[Int.random(in: 0..<nouns.count, using: &generator)]
            if adjective == noun { continue }
            let number = Int.random(in: 1000...9999, using: &generator)
            let candidate = "\(adjective)_\(noun)_\(number)"
            if isValid(candidate), candidate != avoided { return candidate }
        }
        return "\(adjectives[0])_\(nouns[0])_\(Int.random(in: 1000...9999, using: &generator))"
    }

    public static func isValid(_ value: String) -> Bool {
        value.range(of: "^[a-z][a-z0-9_]{2,23}$", options: .regularExpression) != nil
            && !reserved.contains(value)
    }
}
