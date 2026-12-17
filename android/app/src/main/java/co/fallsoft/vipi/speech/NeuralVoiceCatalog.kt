package co.fallsoft.vipi.speech

import org.json.JSONObject

/**
 * Verified, commercially permissible (CC0 / Public Domain / Unlicense / CC-BY / CC-BY-SA /
 * Apache-2.0 / MIT / Open RAIL-D 1.0) Piper VITS neural ONNX voice specification with pinned
 * SHA-256 digests. Supports single-speaker and multi-speaker (`speakerId`) voices as well as custom
 * HTTPS `baseUrl` mirrors.
 */
internal data class NeuralVoiceSpec(
    val language: String,
    val id: String,
    val phonemeType: String,
    val sampleRate: Int,
    val onnxPath: String,
    val onnxBytes: Long,
    val onnxSha256: String,
    val configPath: String,
    val configBytes: Long,
    val configSha256: String,
    val license: String,
    val speakerId: Int? = null,
    val baseUrl: String? = null,
) {
    val totalBytes: Long
        get() = onnxBytes + configBytes

    val onnxUrl: String
        get() = resolveUrl(onnxPath)

    val configUrl: String
        get() = resolveUrl(configPath)

    val approximateMegabytes: Int
        get() = ((totalBytes + 500_000L) / 1_000_000L).toInt().coerceAtLeast(1)

    private fun resolveUrl(path: String): String {
        val root = (baseUrl ?: BASE_URL).trimEnd('/')
        return "$root/${path.trimStart('/')}"
    }

    companion object {
        const val BASE_URL = "https://huggingface.co/rhasspy/piper-voices/resolve/main/"
    }
}

/**
 * Curated catalog of high-quality offline neural VITS voices (22.05 kHz) loaded from the shared
 * canonical manifest `data/speech/neural-voices.json` packaged on the classpath at
 * `speech/neural-voices.json`. Every entry is pinned by SHA-256 and verified to carry a
 * commercially permissible license.
 */
internal object NeuralVoiceCatalog {
    internal const val MANIFEST_RESOURCE = "speech/neural-voices.json"

    val all: List<NeuralVoiceSpec> by lazy { loadBundledManifest() }

    private val byLanguage: Map<String, NeuralVoiceSpec> by lazy { all.associateBy { it.language } }

    val availableLanguages: Set<String>
        get() = byLanguage.keys

    fun forLanguage(language: String): NeuralVoiceSpec? = byLanguage[language]

    private fun loadBundledManifest(): List<NeuralVoiceSpec> {
        val stream =
            NeuralVoiceCatalog::class.java.classLoader?.getResourceAsStream(MANIFEST_RESOURCE)
                ?: throw IllegalStateException(
                    "Missing bundled neural voice catalog resource: $MANIFEST_RESOURCE"
                )
        val jsonText = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        return parse(jsonText)
    }

    internal fun parse(jsonText: String): List<NeuralVoiceSpec> {
        val root = JSONObject(jsonText)
        val version = root.getInt("version")
        require(version == 1) { "Unsupported neural-voices.json schema version: $version" }
        val defaultBaseUrl = root.getString("defaultBaseUrl")
        val voicesArray = root.getJSONArray("voices")
        return List(voicesArray.length()) { index ->
            val item = voicesArray.getJSONObject(index)
            val entryBaseUrl =
                if (item.has("baseUrl") && !item.isNull("baseUrl")) {
                    item.getString("baseUrl").takeIf { it.isNotBlank() }
                } else null
            val effectiveBaseUrl =
                entryBaseUrl ?: defaultBaseUrl.takeIf { it != NeuralVoiceSpec.BASE_URL }
            val speakerId =
                if (item.has("speakerId") && !item.isNull("speakerId")) {
                    item.getInt("speakerId")
                } else null
            NeuralVoiceSpec(
                language = item.getString("language"),
                id = item.getString("id"),
                phonemeType = item.getString("phonemeType").trim().lowercase(),
                sampleRate = item.getInt("sampleRate"),
                onnxPath = item.getString("onnxPath"),
                onnxBytes = item.getLong("onnxBytes"),
                onnxSha256 = item.getString("onnxSha256"),
                configPath = item.getString("configPath"),
                configBytes = item.getLong("configBytes"),
                configSha256 = item.getString("configSha256"),
                license = item.getString("license"),
                speakerId = speakerId,
                baseUrl = effectiveBaseUrl,
            )
        }
    }
}
