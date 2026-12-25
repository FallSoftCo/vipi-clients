package co.fallsoft.vipi.quota

import co.fallsoft.vipi.chat.CollabJsonValue

internal object QuotaPersistentCodec {
    fun encode(state: QuotaPersistentState): String {
        val ringEntries =
            state.ringState.entries.map { e ->
                CollabJsonValue.Obj(
                    mapOf(
                        "immersedAtMs" to CollabJsonValue.IntNum(e.immersedAtMs),
                        "itemId" to CollabJsonValue.Str(e.itemId),
                        "surface" to CollabJsonValue.Str(e.surface.wireName),
                    )
                )
            }
        val aggs =
            state.dailyAggregates.map { d ->
                CollabJsonValue.Obj(
                    mapOf(
                        "audioTapCount" to CollabJsonValue.IntNum(d.audioTapCount.toLong()),
                        "dayIndex" to CollabJsonValue.IntNum(d.dayIndex),
                        "distinctSurfaceCount" to
                            CollabJsonValue.IntNum(d.distinctSurfaceCount.toLong()),
                        "holdRevealCount" to CollabJsonValue.IntNum(d.holdRevealCount.toLong()),
                        "immersedCount" to CollabJsonValue.IntNum(d.immersedCount.toLong()),
                        "ocrOrBrowserCount" to CollabJsonValue.IntNum(d.ocrOrBrowserCount.toLong()),
                        "scriptOrDepthToggleCount" to
                            CollabJsonValue.IntNum(d.scriptOrDepthToggleCount.toLong()),
                    )
                )
            }
        val b = state.trendBackoff
        val backoffObj =
            CollabJsonValue.Obj(
                mapOf(
                    "cooldownUntilMs" to
                        (b.cooldownUntilMs?.let(CollabJsonValue::IntNum) ?: CollabJsonValue.Null),
                    "dismissalCount" to CollabJsonValue.IntNum(b.dismissalCount.toLong()),
                    "lastPromptShownAtMs" to
                        (b.lastPromptShownAtMs?.let(CollabJsonValue::IntNum)
                            ?: CollabJsonValue.Null),
                    "lastPromptShownSessionId" to
                        (b.lastPromptShownSessionId?.let(CollabJsonValue::Str)
                            ?: CollabJsonValue.Null),
                    "permanentlySilenced" to CollabJsonValue.Bool(b.permanentlySilenced),
                    "stage" to CollabJsonValue.Str(b.stage.wireName),
                )
            )
        val ringObj =
            CollabJsonValue.Obj(
                mapOf(
                    "checkoutDismissedInPauseWave" to
                        CollabJsonValue.Bool(state.ringState.checkoutDismissedInPauseWave),
                    "entries" to CollabJsonValue.Arr(ringEntries),
                    "lastObservedServerMs" to
                        CollabJsonValue.IntNum(state.ringState.lastObservedServerMs),
                    "lastTappedPausedItemId" to
                        (state.ringState.lastTappedPausedItemId?.let(CollabJsonValue::Str)
                            ?: CollabJsonValue.Null),
                    "pausedBacklogItemIds" to
                        CollabJsonValue.Arr(
                            state.ringState.pausedBacklogItemIds.map(CollabJsonValue::Str)
                        ),
                )
            )
        return CollabJsonValue.Obj(
                mapOf(
                    "dailyAggregates" to CollabJsonValue.Arr(aggs),
                    "ringState" to ringObj,
                    "trendBackoff" to backoffObj,
                    "version" to CollabJsonValue.IntNum(state.version.toLong()),
                )
            )
            .toCanonicalJson()
    }

    fun decode(rawJson: String): QuotaPersistentStateDecodeResult {
        val root =
            (CollabJsonValue.parse(rawJson) as? CollabJsonValue.Obj)?.entries
                ?: return QuotaPersistentStateDecodeResult(null, "malformed_json")
        val ver =
            root["version"]?.asLongOrNull()
                ?: return QuotaPersistentStateDecodeResult(null, "missing_version")
        if (ver != ImmersionQuotaPolicy.SCHEMA_VERSION.toLong()) {
            return QuotaPersistentStateDecodeResult(null, "unsupported_version")
        }
        val ringObj =
            (root["ringState"] as? CollabJsonValue.Obj)?.entries
                ?: return QuotaPersistentStateDecodeResult(null, "missing_ring_state")
        val aggsArr =
            (root["dailyAggregates"] as? CollabJsonValue.Arr)?.items
                ?: return QuotaPersistentStateDecodeResult(null, "missing_daily_aggregates")
        val backoffObj =
            (root["trendBackoff"] as? CollabJsonValue.Obj)?.entries
                ?: return QuotaPersistentStateDecodeResult(null, "missing_trend_backoff")
        val ringState =
            decodeRingState(ringObj)
                ?: return QuotaPersistentStateDecodeResult(null, "invalid_ring_state")
        val aggs =
            decodeAggregates(aggsArr)
                ?: return QuotaPersistentStateDecodeResult(null, "invalid_daily_aggregates")
        val backoff =
            decodeBackoff(backoffObj)
                ?: return QuotaPersistentStateDecodeResult(null, "invalid_trend_backoff")
        return QuotaPersistentStateDecodeResult(
            QuotaPersistentState(ver.toInt(), ringState, aggs, backoff),
            null,
        )
    }

    private fun decodeRingState(e: Map<String, CollabJsonValue>): QuotaRingBufferState? {
        val rawEntries = (e["entries"] as? CollabJsonValue.Arr)?.items ?: return null
        val entries = mutableListOf<QuotaRingEntry>()
        for (item in rawEntries) {
            val m = (item as? CollabJsonValue.Obj)?.entries ?: return null
            val id = m["itemId"]?.asStringOrNull() ?: return null
            val surf =
                m["surface"]?.asStringOrNull()?.let(ImmersionCountableSurface::fromWireName)
                    ?: return null
            val atMs = m["immersedAtMs"]?.asLongOrNull() ?: return null
            entries.add(QuotaRingEntry(id, surf, atMs))
        }
        val serverMs = e["lastObservedServerMs"]?.asLongOrNull() ?: return null
        val backlogArr = (e["pausedBacklogItemIds"] as? CollabJsonValue.Arr)?.items ?: return null
        val backlog = backlogArr.map { it.asStringOrNull() ?: return null }
        val tapped =
            when (val v = e["lastTappedPausedItemId"]) {
                null,
                CollabJsonValue.Null -> null
                is CollabJsonValue.Str -> v.value
                else -> return null
            }
        val dismissed = e["checkoutDismissedInPauseWave"]?.asBoolOrNull() ?: return null
        return QuotaRingBufferState(entries, serverMs, backlog, tapped, dismissed)
    }

    private fun decodeAggregates(items: List<CollabJsonValue>): List<DailyImmersionAggregate>? {
        val out = mutableListOf<DailyImmersionAggregate>()
        for (raw in items) {
            val m = (raw as? CollabJsonValue.Obj)?.entries ?: return null
            val day = m["dayIndex"]?.asLongOrNull() ?: return null
            val imm = m["immersedCount"]?.asLongOrNull()?.toInt() ?: return null
            val aud = m["audioTapCount"]?.asLongOrNull()?.toInt() ?: return null
            val hold = m["holdRevealCount"]?.asLongOrNull()?.toInt() ?: return null
            val scr = m["scriptOrDepthToggleCount"]?.asLongOrNull()?.toInt() ?: return null
            val ocr = m["ocrOrBrowserCount"]?.asLongOrNull()?.toInt() ?: return null
            val dist = m["distinctSurfaceCount"]?.asLongOrNull()?.toInt() ?: return null
            out.add(DailyImmersionAggregate(day, imm, aud, hold, scr, ocr, dist))
        }
        return out
    }

    private fun decodeBackoff(e: Map<String, CollabJsonValue>): TrendBackoffState? {
        val stage =
            e["stage"]?.asStringOrNull()?.let(TrendBackoffStage::fromWireName) ?: return null
        val count = e["dismissalCount"]?.asLongOrNull()?.toInt() ?: return null
        val perm = e["permanentlySilenced"]?.asBoolOrNull() ?: return null
        val cooldown = optLongField(e, "cooldownUntilMs") ?: return null
        val lastAt = optLongField(e, "lastPromptShownAtMs") ?: return null
        val lastSess =
            when (val v = e["lastPromptShownSessionId"]) {
                null,
                CollabJsonValue.Null -> null
                is CollabJsonValue.Str -> v.value
                else -> return null
            }
        return TrendBackoffState(stage, count, cooldown.value, perm, lastAt.value, lastSess)
    }

    private data class BoxedOptLong(val value: Long?)

    private fun optLongField(e: Map<String, CollabJsonValue>, key: String): BoxedOptLong? =
        when (val v = e[key]) {
            null,
            CollabJsonValue.Null -> BoxedOptLong(null)
            else -> v.asLongOrNull()?.let(::BoxedOptLong)
        }
}
