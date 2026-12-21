package co.fallsoft.vipi.crypto

import org.json.JSONArray
import org.json.JSONObject

/** Per-account encrypted launch-usage counter. No text, recipient, or counters leave the device. */
internal object ChatUsageCounter {
    const val DAY = 86_400_000L

    fun directAccepted(vault: VaultStore, id: String, authoredAt: Long) =
        record(vault, "d/$id", authoredAt)

    fun groupAccepted(vault: VaultStore, id: String, authoredAt: Long) =
        record(vault, "g/$id", authoredAt)

    private fun record(vault: VaultStore, id: String, authoredAt: Long) {
        // The first forty distinct messages suffice even when the fourteenth day arrives later.
        if (vault.get("local", "chat-usage-complete") != null) return
        val bytes = vault.get("local", "chat-usage")
        val usage = bytes?.let { JSONObject(it.toString(Charsets.UTF_8)) } ?: JSONObject()
        val ids = usage.optJSONArray("ids") ?: JSONArray()
        val days = usage.optJSONArray("days") ?: JSONArray()
        val day = Math.floorDiv(authoredAt, DAY)
        val newId = ids.length() < 40 && (0 until ids.length()).none { ids.getString(it) == id }
        val newDay = days.length() < 14 && (0 until days.length()).none { days.getLong(it) == day }
        if (!newId && !newDay) return
        if (newId) ids.put(id)
        if (newDay) days.put(day)
        if (ids.length() == 40 && days.length() == 14) {
            vault.put("local", "chat-usage-complete", byteArrayOf(1))
            vault.remove("local", "chat-usage")
        } else
            vault.put(
                "local",
                "chat-usage",
                usage.put("ids", ids).put("days", days).toString().toByteArray(),
            )
    }
}
