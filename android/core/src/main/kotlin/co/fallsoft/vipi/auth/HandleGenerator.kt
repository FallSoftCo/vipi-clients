package co.fallsoft.vipi.auth

import java.security.SecureRandom
import kotlin.random.Random

/**
 * Generates human-readable, allowlisted Vipi handles matching the backend contract
 * (`^[a-z][a-z0-9_]{2,23}$`) without drawing from OAuth PII or requiring a blocklist.
 *
 * Keyspace: 535 adjectives x 996 nouns x 90,000 (5-digit suffix) =
 * 47,957,400,000 distinct handles, max length 23 <= 24.
 */
object HandleGenerator {
    val pattern = Regex("^[a-z][a-z0-9_]{2,23}$")

    private val reserved =
        setOf(
            "vipi", "vbot", "bot", "admin", "administrator",
            "support", "security", "fallsoft", "mambovipi", "system",
        )

    internal val adjectives: List<String> =
        listOf(
            "able", "active", "adept", "agile", "airy", "alert", "alpine", "amber",
            "amicable", "ample", "amused", "april", "aquatic", "arctic", "ardent", "artful",
            "astral", "astute", "auburn", "august", "autumn", "awake", "aware", "awesome",
            "azure", "balmy", "beaming", "blissful", "bold", "boreal", "bouncy", "brass",
            "brave", "breezy", "bright", "brisk", "bronze", "buoyant", "calm", "candid",
            "capable", "carefree", "caring", "casual", "cerulean", "charming", "cheerful", "cheery",
            "chilly", "chipper", "choice", "chrome", "citrus", "classic", "clean", "clear",
            "clever", "cloudy", "coastal", "cobalt", "comfy", "composed", "concise", "content",
            "cool", "copper", "coral", "cordial", "cosmic", "cozy", "crafty", "creative",
            "crimson", "crisp", "curious", "cyan", "dainty", "dapper", "daring", "dashing",
            "dawn", "dear", "deep", "deft", "deluxe", "devoted", "dewy", "diligent",
            "direct", "diverse", "dreamy", "dynamic", "eager", "early", "earnest", "earthy",
            "eastern", "easy", "eclectic", "elated", "electric", "elegant", "eloquent", "emerald",
            "eminent", "endless", "epic", "even", "excited", "expert", "fair", "faithful",
            "famed", "famous", "fancy", "fast", "fearless", "festive", "fine", "firm",
            "flaxen", "fleet", "flexible", "floral", "fluent", "fluffy", "flying", "fond",
            "forest", "frank", "free", "fresh", "friendly", "frisky", "frosty", "fruitful",
            "funny", "gallant", "genial", "gentle", "genuine", "gifted", "gilded", "glacial",
            "glad", "gleaming", "gleeful", "glinting", "glossy", "glowing", "golden", "good",
            "graceful", "gracious", "grand", "grassy", "grateful", "great", "green", "groovy",
            "grounded", "guided", "hale", "handsome", "handy", "happy", "harbor", "hardy",
            "harmonic", "hazel", "hearth", "hearty", "helpful", "heroic", "highland", "honest",
            "hopeful", "humble", "humorous", "icy", "ideal", "idyllic", "indigo", "inland",
            "inspired", "ivory", "jade", "jaunty", "jazzy", "jeweled", "jolly", "jovial",
            "joyful", "joyous", "jubilant", "june", "keen", "kind", "kindly", "kinetic",
            "knowing", "lasting", "lavender", "lavish", "leading", "leafy", "learned", "level",
            "lilac", "lilting", "limber", "limpid", "lithe", "lively", "local", "lofty",
            "logical", "loyal", "lucid", "lucky", "luminous", "lunar", "lush", "lyrical",
            "magenta", "magical", "magnetic", "majestic", "marine", "maroon", "meadow", "mellow",
            "melodic", "merry", "meteoric", "mild", "mindful", "minty", "mirthful", "misty",
            "modern", "modest", "moonlit", "morning", "mossy", "mountain", "moving", "musical",
            "mystic", "natural", "neat", "nice", "nifty", "nimble", "noble", "nomadic",
            "nordic", "northern", "notable", "novel", "oaken", "oceanic", "ochre", "olive",
            "onward", "opal", "open", "optimal", "opulent", "orange", "orbital", "orderly",
            "organic", "ornate", "outgoing", "pacific", "painted", "palmy", "pastel", "patient",
            "peaceful", "peachy", "pearly", "peppy", "perky", "pewter", "placid", "playful",
            "pleasant", "pliant", "plucky", "plum", "plush", "poetic", "poised", "polar",
            "polished", "polite", "popular", "positive", "prairie", "precise", "premier", "present",
            "pretty", "primal", "prime", "pristine", "prized", "prompt", "proper", "proud",
            "proven", "prudent", "pure", "purple", "quaint", "quick", "quiet", "radiant",
            "rainy", "rapid", "rare", "rational", "ready", "refined", "regal", "relaxed",
            "reliable", "resolute", "restful", "rich", "rippling", "rising", "riverine", "robust",
            "rocky", "romantic", "rosy", "roving", "royal", "ruby", "rugged", "rural",
            "russet", "rustic", "safe", "saffron", "sage", "sailing", "sandy", "satin",
            "satiny", "savvy", "scarlet", "scenic", "sculpted", "seafoam", "seasoned", "secure",
            "sedate", "select", "sepia", "serene", "shaded", "sharp", "sheer", "shining",
            "shiny", "sienna", "silent", "silken", "silky", "silvan", "silver", "silvery",
            "simple", "sincere", "singing", "slate", "sleek", "slender", "smart", "smiling",
            "smooth", "snappy", "snowy", "snug", "soaring", "sociable", "soft", "solar",
            "solid", "solo", "soothing", "sound", "southern", "spacious", "sparkly", "special",
            "speedy", "spicy", "spirited", "splendid", "sporty", "spotless", "spring", "springy",
            "spry", "stable", "starlit", "starry", "stately", "staunch", "steady", "steely",
            "stellar", "sterling", "still", "stoic", "stony", "storied", "stormy", "stout",
            "strong", "studious", "sturdy", "stylish", "suave", "subtle", "summery", "sunlit",
            "sunny", "super", "superb", "supple", "sure", "surging", "svelte", "sweet",
            "swift", "sylvan", "symbolic", "tactful", "tactile", "tailored", "talented", "tame",
            "tangy", "tawny", "teal", "tender", "terrific", "thankful", "thermal", "thrifty",
            "thriving", "tidal", "tidy", "timbered", "timely", "tinted", "tiny", "tireless",
            "tonal", "topaz", "tranquil", "trendy", "tropical", "true", "trusty", "truthful",
            "tuneful", "turbo", "twilight", "ultimate", "ultra", "umber", "upbeat", "upright",
            "upstream", "urbane", "utopian", "valiant", "valued", "vast", "vaulted", "velvet",
            "velvety", "verdant", "verified", "vernal", "versed", "vibrant", "vigorous", "vintage",
            "violet", "virtuous", "vital", "vivid", "vocal", "volcanic", "waking", "warm",
            "watchful", "wavy", "wealthy", "welcome", "western", "whimsy", "whole", "wide",
            "willing", "windy", "winged", "winning", "winsome", "wintery", "wintry", "wise",
            "wishful", "witty", "wooded", "wooden", "woodland", "woodsy", "woolen", "worthy",
            "woven", "yellow", "youthful", "zealous", "zestful", "zesty", "zippy",
        )

    internal val nouns: List<String> =
        listOf(
            "abalone", "acacia", "acorn", "agate", "airship", "alder", "almond", "alpaca",
            "amaranth", "amethyst", "anchor", "anemone", "anise", "antelope", "antler", "apple",
            "apricot", "arch", "archway", "aria", "arrow", "arroyo", "aspen", "aster",
            "atlas", "atoll", "aurora", "avocado", "avocet", "axolotl", "azalea", "badger",
            "balcony", "ballad", "balloon", "bamboo", "banana", "banjo", "banyan", "baobab",
            "barberry", "barge", "barley", "basalt", "basil", "basket", "bassoon", "bayberry",
            "bayou", "beach", "beacon", "beagle", "bear", "beaver", "beech", "beetle",
            "begonia", "belfry", "bellbird", "beluga", "bergamot", "berry", "beryl", "bicycle",
            "bighorn", "bilberry", "birch", "bison", "bistro", "blanket", "bloom", "blossom",
            "bluebell", "bluebird", "bluefin", "bluejay", "bluff", "bobcat", "bobolink", "bonsai",
            "boulder", "bower", "boxwood", "bramble", "branch", "breeze", "bridge", "brioche",
            "bronco", "brook", "brownie", "buckeye", "budgie", "buffalo", "bugle", "bungalow",
            "bunting", "buoy", "cabana", "cabin", "caboose", "cacao", "cactus", "cadence",
            "cairn", "caldera", "calico", "calla", "camel", "camellia", "cameo", "campfire",
            "canal", "canary", "candle", "canopy", "cantata", "canteen", "canvas", "canyon",
            "cape", "capybara", "carafe", "caramel", "caravan", "caravel", "caraway", "cardamom",
            "cardinal", "caribou", "carillon", "carnival", "carob", "carol", "carriage", "cascade",
            "cashew", "cassia", "castle", "catbird", "catnip", "cattail", "cavern", "cayenne",
            "cedar", "celesta", "cello", "chalet", "chapel", "chariot", "charm", "chateau",
            "cheetah", "cherry", "chestnut", "chicory", "chime", "chimney", "chipmunk", "chive",
            "choir", "chord", "chorus", "cicada", "cider", "cilantro", "cinnamon", "citadel",
            "citrine", "citron", "clam", "clarinet", "clearing", "clef", "cliff", "clipper",
            "cloud", "clover", "coaster", "cobble", "cocoa", "coconut", "coffee", "collage",
            "collie", "comet", "compass", "concerto", "conch", "condor", "conifer", "cookie",
            "coracle", "corgi", "cornet", "corona", "cosmos", "cottage", "cotton", "cougar",
            "courier", "cove", "cowslip", "coyote", "crab", "cradle", "crag", "crane",
            "crater", "crayon", "creek", "crescent", "crest", "cricket", "crocus", "crow",
            "crown", "cruiser", "crumpet", "crystal", "cuckoo", "cupola", "curio", "curlew",
            "currant", "current", "cushion", "custard", "cyclamen", "cyclone", "cygnet", "cymbal",
            "cypress", "daffodil", "dahlia", "daisy", "dale", "damson", "daylight", "deer",
            "delta", "denim", "desert", "dewberry", "dewdrop", "diadem", "diamond", "diary",
            "dinghy", "dingo", "diorama", "dipper", "dogwood", "dolphin", "dome", "domino",
            "doodle", "dormouse", "dory", "dove", "drake", "drift", "droplet", "duckling",
            "dulcimer", "dune", "dusk", "dynamo", "eagle", "eaglet", "easel", "echo",
            "eclipse", "egret", "eider", "elder", "elephant", "elk", "elm", "ember",
            "emblem", "emu", "enamel", "enclave", "encore", "enigma", "ensign", "epoch",
            "equinox", "ermine", "espresso", "estuary", "etude", "explorer", "fable", "facet",
            "fairway", "falcon", "fanfare", "fathom", "fawn", "feather", "feldspar", "felucca",
            "fennel", "fern", "ferret", "ferry", "festival", "ficus", "fiddle", "fiesta",
            "fife", "fig", "filbert", "filigree", "finch", "fircone", "firefly", "fireside",
            "fjord", "flagship", "flamenco", "flamingo", "flannel", "flapjack", "flare", "flask",
            "flax", "flicker", "flight", "flint", "flora", "floret", "flounder", "flourish",
            "flower", "flume", "flurry", "flute", "flutist", "foal", "focaccia", "foliage",
            "folio", "folksong", "fondue", "foothill", "footpath", "ford", "forge", "fortress",
            "fountain", "fox", "foxglove", "foyer", "freesia", "fresco", "frigate", "frisbee",
            "frog", "frolic", "frond", "frontier", "frost", "fuchsia", "fugue", "fullmoon",
            "gable", "gala", "galaxy", "gale", "galette", "galleon", "gallery", "galley",
            "gannet", "garden", "gardenia", "garland", "garnet", "gateway", "gazebo", "gazelle",
            "gecko", "gelato", "gemstone", "genie", "gentian", "geode", "geranium", "gerbil",
            "geyser", "gibbon", "ginger", "gingham", "ginkgo", "ginseng", "giraffe", "glacier",
            "glade", "gleam", "glen", "glider", "glimmer", "glint", "globe", "goblet",
            "goldfish", "gondola", "gong", "goose", "gopher", "gorse", "goshawk", "gosling",
            "gossamer", "gourd", "gourmet", "grackle", "grail", "granite", "granola", "grape",
            "grayling", "grebe", "griddle", "griffin", "grizzly", "grosbeak", "grotto", "grouse",
            "grove", "gryphon", "guava", "guitar", "gulch", "gulf", "gull", "gumbo",
            "gumdrop", "guppy", "gust", "gyre", "hacienda", "haiku", "halcyon", "halibut",
            "halo", "hamlet", "hammock", "hamster", "handbell", "handloom", "hare", "harebell",
            "harp", "harper", "harrier", "harvest", "hatchway", "haven", "hawk", "hawthorn",
            "hazelnut", "headland", "heather", "hedgehog", "heirloom", "helix", "helm", "herald",
            "heritage", "heron", "herring", "hexagon", "heyday", "hibiscus", "hickory", "hideaway",
            "hiker", "hill", "hillock", "hillside", "hilltop", "hippo", "hive", "holiday",
            "holly", "homespun", "honey", "honeybee", "honeydew", "hoopoe", "horizon", "hornbeam",
            "hornbill", "hornpipe", "horse", "hotcake", "hound", "hula", "husky", "hyacinth",
            "hymnal", "hyssop", "ibex", "ibis", "iceberg", "iceboat", "icecap", "icicle",
            "idyll", "igloo", "iguana", "impala", "incense", "ingot", "inkling", "inkwell",
            "inlet", "iris", "ironwood", "island", "isle", "islet", "isthmus", "ivy",
            "jackdaw", "jaguar", "jamboree", "jasmine", "jasper", "jay", "jaybird", "jazz",
            "jetty", "jewel", "jigsaw", "jingle", "jonquil", "journal", "journey", "jubilee",
            "jujube", "jukebox", "junco", "jungle", "juniper", "kalimba", "kangaroo", "katydid",
            "kauri", "kayak", "kayaker", "kazoo", "keel", "keelboat", "keepsake", "kelp",
            "kerchief", "kestrel", "ketch", "kettle", "keynote", "keystone", "kiln", "kilt",
            "kimono", "kindred", "kingdom", "kinglet", "kiosk", "kismet", "kite", "kitten",
            "kiwi", "knoll", "koala", "kodiak", "koi", "kora", "koto", "krill",
            "kudos", "kudu", "kumquat", "lace", "lacewing", "lacquer", "ladybird", "ladybug",
            "lagoon", "lake", "lakeside", "lamb", "landfall", "landmark", "lantern", "lapis",
            "lapwing", "larch", "lark", "larkspur", "lattice", "laurel", "leaf", "ledge",
            "legacy", "legend", "lemon", "lemonade", "lemur", "leopard", "lexicon", "libretto",
            "lichen", "lifeboat", "lifebuoy", "lilt", "lily", "lime", "limeade", "limerick",
            "linden", "linen", "linnet", "lion", "lizard", "llama", "lobster", "loch",
            "locket", "lodestar", "lodge", "loft", "logbook", "longboat", "longbow", "longship",
            "lookout", "loom", "loon", "loquat", "lorikeet", "lotus", "lovebird", "lowland",
            "luau", "lullaby", "lumen", "luminary", "lupine", "luster", "lute", "lutist",
            "lychee", "lynx", "lyre", "lyrebird", "lyric", "macaw", "mackerel", "magnolia",
            "magpie", "mahogany", "maize", "mallard", "mallow", "manatee", "mandarin", "mango",
            "mantis", "maple", "marigold", "marjoram", "marlin", "marmot", "marsh", "marten",
            "martin", "meerkat", "melon", "merlin", "mesa", "mesquite", "meteor", "mica",
            "millet", "mimosa", "mink", "minnow", "mint", "mirage", "mist", "monarch",
            "monolith", "monsoon", "moon", "moonbeam", "moor", "moorland", "moose", "moraine",
            "mulberry", "mussel", "mustang", "myna", "myrtle", "narwhal", "nautilus", "nebula",
            "nectar", "newt", "nova", "nuthatch", "nutmeg", "oak", "oasis", "obsidian",
            "ocean", "ocelot", "octopus", "okapi", "oleander", "onyx", "orbit", "orca",
            "orchid", "oregano", "oriole", "oryx", "osprey", "ostrich", "otter", "outcrop",
            "overlook", "owl", "owlet", "oyster", "palm", "palmetto", "panda", "pansy",
            "panther", "papaya", "paprika", "parakeet", "parrot", "parsley", "pasture", "pathway",
            "peach", "peak", "peanut", "pear", "pebble", "pecan", "pelican", "penguin",
            "peony", "pepper", "perch", "peridot", "petal", "petrel", "petunia", "pheasant",
            "phlox", "phoebe", "phoenix", "pigeon", "pika", "pike", "pine", "pinecone",
            "pinnacle", "pintail", "pinyon", "pipit", "pippin", "planet", "plateau", "platypus",
            "plover", "plumeria", "pomelo", "pond", "pony", "poplar", "poppy", "porpoise",
            "prawn", "primrose", "prism", "puffin", "pulsar", "puma", "pumice", "pumpkin",
            "puppy", "pyrite", "quail", "quartz", "quasar", "quetzal", "quince", "quokka",
            "rabbit", "raccoon", "rainbow", "raindrop", "raisin", "rambutan", "rapids", "raven",
            "ravine", "redbud", "redstart", "redwing", "redwood", "reed", "reef", "reindeer",
            "rhubarb", "ridge", "riffle", "rift", "rill", "ripple", "river", "rivulet",
            "robin", "rook", "rosemary", "rowan", "sable", "saguaro", "sailfish", "salmon",
            "sandbar", "sapling", "sapphire", "sardine", "savanna", "scallop", "seaboard", "seacoast",
            "seahorse", "seal", "seashore", "seaside", "sedge", "seedling", "sequoia", "serval",
            "sesame", "shamrock", "sheep", "shingle", "shoal", "shore", "shrimp", "siskin",
            "skylark", "skyline", "slope", "sloth", "snapper", "snowfall", "solstice", "sorrel",
            "spaniel", "spark", "sparkle", "sparrow", "spire", "spirea", "sprout", "spruce",
            "squall", "squid", "squirrel", "stag", "star", "starbeam", "starfish", "starling",
            "steppe", "stone", "stork", "strand", "stream", "sturgeon", "sumac", "summit",
            "sunbeam", "sunbird", "sunburst", "sundew", "sundial", "sunfish", "sunray", "sunrise",
            "sunset", "sunshine", "surf", "swallow", "swan", "sweetpea", "swell", "swiftlet",
            "sycamore", "tadpole", "tamarack", "tamarin", "tamarind", "tanager", "tangelo", "tansy",
            "tapir", "tarn", "tarpon", "tarragon", "teak", "tern", "terrace", "terrapin",
            "terrier", "thicket", "thistle", "thrasher", "thrush", "thunder", "thyme", "tide",
            "tidepool", "tiger", "timber", "torrent", "tortoise", "toucan", "trail", "trefoil",
            "trillium", "trout", "truffle", "tulip", "tuna", "tundra", "tupelo", "turtle",
            "upland", "urchin", "vale", "valley", "vanilla", "verbena", "viburnum", "vine",
            "vineyard", "vireo", "vista", "volcano", "vortex", "wagtail", "wallaby", "walleye",
            "walnut", "walrus", "warbler", "wattle", "wave", "wavelet", "waxwing", "wetland",
            "whale", "wheat", "whippet", "willow", "wind", "wisp", "wisteria", "wolf",
            "wombat", "woodbine", "wren", "yak", "yarrow", "yew", "yucca", "zebra",
            "zenith", "zephyr", "zinnia", "zircon",
        )

    private val secure = SecureRandom()

    fun generate(excluding: String? = null): String =
        generate(excluding) { bound -> secure.nextInt(bound) }

    fun generate(excluding: String? = null, random: Random): String =
        generate(excluding) { bound -> random.nextInt(bound) }

    private fun generate(excluding: String?, nextInt: (Int) -> Int): String {
        val avoided = excluding?.trim()?.lowercase()
        repeat(16) {
            val adjective = adjectives[nextInt(adjectives.size)]
            val noun = nouns[nextInt(nouns.size)]
            if (adjective == noun) return@repeat
            val number = 10000 + nextInt(90000)
            val candidate = "${adjective}_${noun}_$number"
            if (isValid(candidate) && candidate != avoided) return candidate
        }
        return "${adjectives[0]}_${nouns[0]}_${10000 + nextInt(90000)}"
    }

    fun isValid(value: String): Boolean = pattern.matches(value) && value !in reserved
}
