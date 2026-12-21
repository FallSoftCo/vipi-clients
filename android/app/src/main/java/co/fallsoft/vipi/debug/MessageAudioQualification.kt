package co.fallsoft.vipi.debug

import co.fallsoft.vipi.BuildConfig
import co.fallsoft.vipi.speech.AudioQualificationHooks
import org.json.JSONObject

/**
 * In-memory native QA observation only. Release/production packages cannot attach or emit; this is
 * never product telemetry or persistent logging.
 */
internal object MessageAudioQualification {
    private val allowed: Boolean
        get() =
            BuildConfig.DEBUG &&
                BuildConfig.APPLICATION_ID in
                    setOf(
                        "co.fallsoft.vipi.sourcecontextqa",
                        "co.fallsoft.vipi.tutorialqa",
                        "co.fallsoft.vipi.groupsqa",
                    )

    fun attach(value: ((JSONObject) -> Unit)?) {
        check(allowed)
        AudioQualificationHooks.attach(value)
    }

    fun emit(stage: String, id: String? = null, vararg fields: Pair<String, Any?>) {
        if (!allowed) return
        AudioQualificationHooks.emit(stage, id, *fields)
    }
}
