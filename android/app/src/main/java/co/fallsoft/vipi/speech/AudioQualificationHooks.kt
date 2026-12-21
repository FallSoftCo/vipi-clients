package co.fallsoft.vipi.speech

import android.os.SystemClock
import org.json.JSONObject

/**
 * Layer-clean in-memory observer hook for message-audio QA instrumentation.
 *
 * Production builds keep [observer] permanently `null`; `debug/MessageAudioQualification` attaches
 * only inside allowlisted debug QA packages.
 */
internal object AudioQualificationHooks {
    @Volatile private var observer: ((JSONObject) -> Unit)? = null

    fun attach(value: ((JSONObject) -> Unit)?) {
        observer = value
    }

    fun emit(stage: String, id: String? = null, vararg fields: Pair<String, Any?>) {
        val sink = observer ?: return
        runCatching {
            val event =
                JSONObject()
                    .put("stage", stage)
                    .put("id", id ?: JSONObject.NULL)
                    .put("uptime_ms", SystemClock.uptimeMillis())
                    .put("thread", Thread.currentThread().name)
            fields.forEach { (key, value) -> event.put(key, value ?: JSONObject.NULL) }
            sink(event)
        }
    }
}
