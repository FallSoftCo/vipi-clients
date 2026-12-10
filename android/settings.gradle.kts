pluginManagement {
    // Retain the reviewed Kotlin 2.4-compatible D8/R8 override during this migration.
    buildscript {
        repositories {
            google()
            mavenCentral()
        }
        dependencies { classpath("com.android.tools:r8:9.5.28") }
    }
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven {
            url = uri("https://build-artifacts.signal.org/libraries/maven/")
            content { includeGroup("org.signal") }
        }
    }
}

rootProject.name = "Vipi"

include(":app", ":core")

// Opt-in Play Asset Delivery language packs (-PvipiBergamotPacks=all or comma-separated Vipi codes
// such as -PvipiBergamotPacks=fr,es). Omitted in default debug builds for fast local iteration.
val requestedBergamotPacks = providers.gradleProperty("vipiBergamotPacks").orNull?.trim().orEmpty()

if (requestedBergamotPacks.isNotEmpty()) {
    val manifestFile = file("../data/translation/bergamot-v3-manifest.json")
    require(manifestFile.isFile) {
        "Missing Bergamot manifest required for vipiBergamotPacks: ${manifestFile.path}"
    }
    @Suppress("UNCHECKED_CAST")
    val manifest = groovy.json.JsonSlurper().parse(manifestFile) as Map<String, Any>
    @Suppress("UNCHECKED_CAST") val entries = manifest["languages"] as List<Map<String, Any>>
    val packByCode = entries.associate { it["vipi_code"].toString() to it["pack_name"].toString() }
    val selectedCodes =
        if (requestedBergamotPacks.equals("all", ignoreCase = true)) {
            packByCode.keys.sorted()
        } else {
            requestedBergamotPacks
                .split(",")
                .map { it.trim().lowercase() }
                .filter { it.isNotEmpty() }
                .distinct()
        }
    for (code in selectedCodes) {
        val packName =
            packByCode[code]
                ?: error(
                    "Unknown vipiBergamotPacks language code '$code'. " +
                        "Valid codes: ${packByCode.keys.sorted().joinToString(",")}"
                )
        include(":assetpacks:$packName")
    }
}
