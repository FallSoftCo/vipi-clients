package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.pronunciation.PhraseStitchSegment
import co.fallsoft.vipi.pronunciation.PronunciationCapabilities
import co.fallsoft.vipi.pronunciation.PronunciationCycleDecision
import co.fallsoft.vipi.pronunciation.PronunciationPlaybackCyclePolicy
import co.fallsoft.vipi.pronunciation.PronunciationPlaybackMode
import co.fallsoft.vipi.pronunciation.PronunciationTextNormalizer
import co.fallsoft.vipi.pronunciation.PronunciationWordSpan
import co.fallsoft.vipi.pronunciation.StudioPhraseResolver
import co.fallsoft.vipi.speech.PcmWave
import co.fallsoft.vipi.speech.SpeechMark
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/*
 * HumanSpeechStitcher — Anchor-speaker DSP word stitching & whole-phrase / sub-phrase audio engine.
 *
 * - Prefers a consistent anchor speaker across all words of an utterance (and switches cleanly to
 *   an alternate accent/voice on `HUMAN_SLOW` / `STUDIO_VOICE_SLOW` when available).
 * - Resolves whole-utterance `2..6` word `studio-phrases-v1` clips AND offline punctuation-bounded
 *   greedy `6 -> 2` word conversational sub-phrases inside longer utterances without leaking
 *   N-gram queries over the network.
 * - Bridges missing rare words using Vipi's local Piper/TTS neural PCM normalized to match the
 *   -16 LUFS recordings; if ANY word cannot be rendered or exceeds [maxUtteranceSamples], aborts
 *   cleanly (`null`) so playback falls back to full Neural TTS.
 */
internal class HumanSpeechStitcher(
    private val store: PronunciationStoreInstance,
    private val decoder: OpusAudioDecoder = OggOpusDecoder,
    private val wordRangeSplitter: ((String, String) -> List<IntRange>)? = null,
    private val maxUtteranceSamples: Int = MAX_UTTERANCE_SAMPLES,
) {
    suspend fun planUtterance(
        text: String,
        language: String,
        hasNeuralTts: Boolean = true,
        allowNetwork: Boolean = true,
    ): UtterancePronunciationPlan {
        val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        val spans = PronunciationWordTokenizer.tokenize(text, baseLang, wordRangeSplitter)
        if (spans.isEmpty()) {
            return UtterancePronunciationPlan(
                text = text,
                language = baseLang,
                spans = emptyList(),
                phraseTerm = null,
                wordTerms = emptyList(),
                spanResolutions = emptyList(),
                capabilities = PronunciationCapabilities(hasNeuralTts = hasNeuralTts),
                primaryAnchorSpeakerKey = null,
                alternateAnchorSpeakerKey = null,
            )
        }

        val phraseTerm = store.lookupTerm(baseLang, text, allowNetwork = allowNetwork)
        val spanResolutions = spans.map { span ->
            val exact = store.lookupTerm(baseLang, span.token, allowNetwork = allowNetwork)
            if (
                exact != null && HumanSpeechClipSelector.hasPlausibleClip(exact.clips, span.token)
            ) {
                ResolvedSpanAudio.Exact(exact)
            } else {
                val parts = PronunciationTextNormalizer.splitCompoundFallback(span.token, baseLang)
                if (parts.size >= 2) {
                    val resolvedParts = parts.map { part ->
                        part to store.lookupCanonical(baseLang, part, allowNetwork = allowNetwork)
                    }
                    if (
                        resolvedParts.all { (part, term) ->
                            term != null &&
                                HumanSpeechClipSelector.hasPlausibleClip(term.clips, part)
                        }
                    ) {
                        ResolvedSpanAudio.CompoundParts(resolvedParts.mapNotNull { it.second })
                    } else ResolvedSpanAudio.Missing
                } else ResolvedSpanAudio.Missing
            }
        }
        val wordTerms = spanResolutions.map { (it as? ResolvedSpanAudio.Exact)?.term }

        val localStudioSubPhraseTerms = HashMap<String, ResolvedPronunciationTerm>()
        val studioSubPhraseSegments =
            if (spans.size > PronunciationTextNormalizer.MIN_STUDIO_PHRASE_WORDS) {
                StudioPhraseResolver.planGreedySubPhraseSpans(spans) { canonicalPhraseKey ->
                    if (canonicalPhraseKey in localStudioSubPhraseTerms) {
                        true
                    } else {
                        val hit = store.lookupOffline(baseLang, canonicalPhraseKey)
                        val studioClips = hit?.clips?.filter { it.isStudioVoice }.orEmpty()
                        val valid =
                            hit != null &&
                                HumanSpeechClipSelector.hasPlausibleClip(
                                    studioClips,
                                    canonicalPhraseKey,
                                )
                        if (valid && hit != null) {
                            localStudioSubPhraseTerms[canonicalPhraseKey] = hit
                        }
                        valid
                    }
                }
            } else {
                emptyList()
            }

        val (caps, primaryAnchorKey, alternateAnchorKey) =
            HumanSpeechClipSelector.buildCapabilities(
                text = text,
                phraseTerm = phraseTerm,
                spans = spans,
                spanResolutions = spanResolutions,
                studioSubPhraseSegments = studioSubPhraseSegments,
                studioSubPhraseTerms = localStudioSubPhraseTerms,
                hasNeuralTts = hasNeuralTts,
            )

        return UtterancePronunciationPlan(
            text = text,
            language = baseLang,
            spans = spans,
            phraseTerm = phraseTerm,
            wordTerms = wordTerms,
            spanResolutions = spanResolutions,
            capabilities = caps,
            primaryAnchorSpeakerKey = primaryAnchorKey,
            alternateAnchorSpeakerKey = alternateAnchorKey,
            studioSubPhraseSegments = studioSubPhraseSegments,
            studioSubPhraseTerms = localStudioSubPhraseTerms,
        )
    }

    suspend fun synthesize(
        plan: UtterancePronunciationPlan,
        decision: PronunciationCycleDecision,
        neuralWordFallback: suspend (wordText: String, language: String) -> ShortArray? = { _, _ ->
            null
        },
    ): StitchedHumanSpeech? {
        if (plan.spans.isEmpty()) return null
        val slow =
            decision.mode == PronunciationPlaybackMode.HUMAN_SLOW ||
                decision.mode == PronunciationPlaybackMode.STUDIO_VOICE_SLOW
        val preferStudio =
            decision.mode == PronunciationPlaybackMode.STUDIO_VOICE_NORMAL ||
                decision.mode == PronunciationPlaybackMode.STUDIO_VOICE_SLOW
        val canUseStudioPiecePhrase =
            preferStudio &&
                plan.spans.size >= PronunciationTextNormalizer.MIN_STUDIO_PHRASE_WORDS &&
                plan.phraseTerm?.clips?.any {
                    it.isStudioVoice &&
                        isClipSpeechDurationPlausible(
                            plan.text,
                            it.clip.vadStartMs,
                            it.clip.vadEndMs,
                        )
                } == true
        if ((decision.usesWholePhraseClip && plan.phraseTerm != null) || canUseStudioPiecePhrase) {
            synthesizeWholePhrase(plan, decision)?.let {
                return it
            }
        }
        return synthesizeStitchedWords(plan, decision, slow, neuralWordFallback)
    }

    private suspend fun synthesizeWholePhrase(
        plan: UtterancePronunciationPlan,
        decision: PronunciationCycleDecision,
    ): StitchedHumanSpeech? {
        currentCoroutineContext().ensureActive()
        val term = plan.phraseTerm ?: return null
        val preferStudio =
            decision.mode == PronunciationPlaybackMode.STUDIO_VOICE_NORMAL ||
                decision.mode == PronunciationPlaybackMode.STUDIO_VOICE_SLOW
        val pool =
            if (preferStudio) {
                term.clips.filter { it.isStudioVoice }.ifEmpty { term.clips }
            } else {
                term.clips.filter { !it.isStudioVoice }.ifEmpty { term.clips }
            }
        val primary =
            HumanSpeechClipSelector.selectBestClip(pool, null, null, null, plan.text) ?: return null
        val chosen =
            if (decision.preferAlternateAccent) {
                (if (preferStudio)
                    HumanSpeechClipSelector.selectAlternateStudioClip(pool, primary, plan.text)
                else
                    HumanSpeechClipSelector.selectAlternateAccentClip(
                        pool,
                        primary.clip.accentCode,
                        plan.text,
                    )) ?: primary
            } else {
                primary
            }
        val decoded =
            try {
                decoder.decodeToPcm24kCancellable(chosen.audioBytes)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return null
            }
        if (decoded.isEmpty()) return null

        val trimmed =
            trimClipByVadWithPadding(
                decoded,
                chosen.clip.vadStartMs,
                chosen.clip.vadEndMs,
                WHOLE_PHRASE_PRE_PAD_MS,
                WHOLE_PHRASE_POST_PAD_MS,
            )
        if (trimmed.pcm.isEmpty()) return null

        val leadFrames = msToSamples(LEAD_PAD_MS)
        val tailFrames = msToSamples(TAIL_PAD_MS)
        val totalFrames = leadFrames + trimmed.pcm.size + tailFrames
        if (totalFrames > maxUtteranceSamples) return null
        val output =
            generateFilteredRoomTone(
                totalFrames,
                seed = HumanSpeechClipSelector.seedFor(plan.text, decision.mode),
            )
        blendClipWithHannCrossfade(
            destination = output,
            offset = leadFrames,
            clip = trimmed.pcm,
            fadeInSamples = trimmed.fadeInSamples,
            fadeOutSamples = trimmed.fadeOutSamples,
        )

        val timedWords =
            HumanSpeechClipSelector.buildProportionalTimedWords(
                spans = plan.spans,
                baseFrameOffset = leadFrames,
                trimmed = trimmed,
                chosen = chosen,
            )
        val chosenIsStudio = chosen.isStudioVoice
        val marks = timedWords.map { SpeechMark(it.startUtf16, it.endUtf16, it.startFrame) }
        val wave = PcmWave(SAMPLE_RATE, 1, OggOpusDecoder.pcm16ShortsToBytes(output), marks)
        return StitchedHumanSpeech(
            wave = wave,
            timedWords = timedWords,
            mode = decision.mode,
            accentCode = chosen.clip.accentCode.ifBlank { null },
            speakerName = chosen.speaker.name.ifBlank { null },
            humanWordCount = if (chosenIsStudio) 0 else plan.spans.size,
            neuralFallbackCount = 0,
            studioWordCount = if (chosenIsStudio) plan.spans.size else 0,
        )
    }

    private data class DecodedWordAudio(
        val pcm: ShortArray,
        val fadeInSamples: Int,
        val fadeOutSamples: Int,
        val speakerName: String?,
        val accentCode: String?,
        val isStudioVoice: Boolean,
        val trimmed: HumanSpeechDsp.VadTrimResult? = null,
        val chosenClip: ResolvedPronunciationClip? = null,
    )

    private suspend fun decodeStudioSubPhrase(
        term: ResolvedPronunciationTerm,
        expectedPhraseKey: String,
        preferAlternate: Boolean,
    ): DecodedWordAudio? {
        val studioPool = term.clips.filter { it.isStudioVoice }
        val primary =
            HumanSpeechClipSelector.selectBestClip(
                studioPool,
                null,
                null,
                null,
                expectedPhraseKey,
                preferStudio = true,
            ) ?: return null
        val chosen =
            if (preferAlternate) {
                HumanSpeechClipSelector.selectAlternateStudioClip(
                    studioPool,
                    primary,
                    expectedPhraseKey,
                ) ?: primary
            } else {
                primary
            }
        val decoded =
            try {
                decoder.decodeToPcm24kCancellable(chosen.audioBytes)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        if (decoded == null || decoded.isEmpty()) return null
        val trimmed =
            trimClipByVadWithPadding(
                decoded,
                chosen.clip.vadStartMs,
                chosen.clip.vadEndMs,
                WHOLE_PHRASE_PRE_PAD_MS,
                WHOLE_PHRASE_POST_PAD_MS,
            )
        if (trimmed.pcm.isEmpty()) return null
        return DecodedWordAudio(
            pcm = trimmed.pcm,
            fadeInSamples = trimmed.fadeInSamples,
            fadeOutSamples = trimmed.fadeOutSamples,
            speakerName = chosen.speaker.name.ifBlank { null },
            accentCode = chosen.clip.accentCode.ifBlank { null },
            isStudioVoice = true,
            trimmed = trimmed,
            chosenClip = chosen,
        )
    }

    private suspend fun decodeSpan(
        res: ResolvedSpanAudio,
        token: String,
        text: String,
        idx: Int,
        speaker: String?,
        accent: String?,
        f0: Int?,
        slow: Boolean,
        mode: PronunciationPlaybackMode,
        preferStudio: Boolean,
    ): DecodedWordAudio? =
        when (res) {
            is ResolvedSpanAudio.Exact ->
                decodeSingleClip(res.term, speaker, accent, f0, token, preferStudio)
            is ResolvedSpanAudio.CompoundParts ->
                decodeCompoundParts(
                    res.terms,
                    speaker,
                    accent,
                    f0,
                    slow,
                    HumanSpeechClipSelector.seedFor("$text#$idx", mode),
                    preferStudio,
                )
            ResolvedSpanAudio.Missing -> null
        }

    private suspend fun decodeSingleClip(
        term: ResolvedPronunciationTerm,
        anchorSpeaker: String?,
        anchorAccent: String?,
        anchorF0: Int?,
        token: String = term.term.canonicalKey,
        preferStudio: Boolean = false,
    ): DecodedWordAudio? {
        val chosenClip =
            HumanSpeechClipSelector.selectBestClip(
                term.clips,
                anchorSpeaker,
                anchorAccent,
                anchorF0,
                token,
                preferStudio,
            ) ?: return null
        val decoded =
            try {
                decoder.decodeToPcm24kCancellable(chosenClip.audioBytes)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        if (decoded == null || decoded.isEmpty()) return null
        val trimmed =
            trimClipByVadWithPadding(
                decoded,
                chosenClip.clip.vadStartMs,
                chosenClip.clip.vadEndMs,
                VAD_PRE_PAD_MS,
                VAD_POST_PAD_MS,
            )
        if (trimmed.pcm.isEmpty()) return null
        return DecodedWordAudio(
            pcm = trimmed.pcm,
            fadeInSamples = trimmed.fadeInSamples,
            fadeOutSamples = trimmed.fadeOutSamples,
            speakerName = chosenClip.speaker.name.ifBlank { null },
            accentCode = chosenClip.clip.accentCode.ifBlank { null },
            isStudioVoice = chosenClip.isStudioVoice,
        )
    }

    private suspend fun decodeCompoundParts(
        terms: List<ResolvedPronunciationTerm>,
        anchorSpeaker: String?,
        anchorAccent: String?,
        anchorF0: Int?,
        slow: Boolean,
        seed: Long,
        preferStudio: Boolean,
    ): DecodedWordAudio? {
        val decodedParts = ArrayList<DecodedWordAudio>(terms.size)
        for (partTerm in terms) {
            currentCoroutineContext().ensureActive()
            val part =
                decodeSingleClip(
                    partTerm,
                    anchorSpeaker,
                    anchorAccent,
                    anchorF0,
                    preferStudio = preferStudio,
                ) ?: return null
            decodedParts.add(part)
        }
        val gapFrames = msToSamples(if (slow) COMPOUND_GAP_SLOW_MS else COMPOUND_GAP_NORMAL_MS)
        val total =
            decodedParts.sumOf { it.pcm.size } +
                gapFrames * (decodedParts.size - 1).coerceAtLeast(0)
        if (total <= 0 || total > maxUtteranceSamples) return null
        val combined = generateFilteredRoomTone(total, seed = seed)
        var cursor = 0
        for (idx in decodedParts.indices) {
            val part = decodedParts[idx]
            blendClipWithHannCrossfade(
                combined,
                cursor,
                part.pcm,
                part.fadeInSamples,
                part.fadeOutSamples,
            )
            cursor += part.pcm.size
            if (idx < decodedParts.lastIndex) cursor += gapFrames
        }
        return DecodedWordAudio(
            pcm = combined,
            fadeInSamples = decodedParts.first().fadeInSamples,
            fadeOutSamples = decodedParts.last().fadeOutSamples,
            speakerName = decodedParts.firstNotNullOfOrNull { it.speakerName },
            accentCode = decodedParts.firstNotNullOfOrNull { it.accentCode },
            isStudioVoice = decodedParts.any { it.isStudioVoice },
        )
    }

    private class PreparedStitchChunk(
        val spans: List<PronunciationWordSpan>,
        val pcm: ShortArray,
        val fadeInSamples: Int,
        val fadeOutSamples: Int,
        val isHuman: Boolean,
        val speakerName: String?,
        val accentCode: String?,
        val pauseAfterMs: Int,
        val phraseTrimmed: HumanSpeechDsp.VadTrimResult? = null,
        val phraseChosen: ResolvedPronunciationClip? = null,
    )

    private fun renderPreparedStitchChunks(
        planText: String,
        mode: PronunciationPlaybackMode,
        totalSpans: Int,
        accumulatedFrames: Int,
        leadFrames: Int,
        prepared: List<PreparedStitchChunk>,
    ): Pair<PcmWave, List<TimedWord>> {
        val output =
            generateFilteredRoomTone(
                accumulatedFrames,
                seed = HumanSpeechClipSelector.seedFor(planText, mode),
            )
        val timedWords = ArrayList<TimedWord>(totalSpans)
        var cursor = leadFrames
        for (idx in prepared.indices) {
            val chunk = prepared[idx]
            val startFrame = cursor
            blendClipWithHannCrossfade(
                output,
                cursor,
                chunk.pcm,
                chunk.fadeInSamples,
                chunk.fadeOutSamples,
            )
            val endFrame = cursor + chunk.pcm.size
            if (chunk.spans.size > 1 && chunk.phraseTrimmed != null && chunk.phraseChosen != null) {
                timedWords.addAll(
                    HumanSpeechClipSelector.buildProportionalTimedWords(
                        spans = chunk.spans,
                        baseFrameOffset = startFrame,
                        trimmed = chunk.phraseTrimmed,
                        chosen = chunk.phraseChosen,
                    )
                )
            } else {
                val span = chunk.spans.first()
                timedWords.add(
                    TimedWord(
                        token = span.token,
                        canonicalKey = span.canonicalKey,
                        startUtf16 = span.startUtf16,
                        endUtf16 = span.endUtf16,
                        startFrame = startFrame,
                        endFrame = endFrame,
                        isHuman = chunk.isHuman,
                        speakerName = chunk.speakerName,
                        accentCode = chunk.accentCode,
                    )
                )
            }
            cursor = endFrame
            if (idx < prepared.lastIndex) {
                cursor += msToSamples(chunk.pauseAfterMs)
            }
        }
        HumanSpeechClipSelector.applySmoothTailFadeOut(output, msToSamples(TAIL_FADE_OUT_MS))
        val marks = timedWords.map { SpeechMark(it.startUtf16, it.endUtf16, it.startFrame) }
        return PcmWave(SAMPLE_RATE, 1, OggOpusDecoder.pcm16ShortsToBytes(output), marks) to
            timedWords
    }

    private suspend fun buildStudioPhraseStitchChunk(
        plan: UtterancePronunciationPlan,
        seg: PhraseStitchSegment.Phrase,
        preferAlternate: Boolean,
        slow: Boolean,
    ): PreparedStitchChunk? {
        val term = plan.studioSubPhraseTerms[seg.canonicalKey] ?: return null
        val decoded = decodeStudioSubPhrase(term, seg.canonicalKey, preferAlternate) ?: return null
        val lastIdx = seg.endSpanIndexExclusive - 1
        val lastSpan = plan.spans[lastIdx]
        val pauseMs =
            if (lastIdx == plan.spans.lastIndex) 0
            else if (slow) lastSpan.pauseSlowMs else lastSpan.pauseNormalMs
        return PreparedStitchChunk(
            spans = plan.spans.subList(seg.startSpanIndex, seg.endSpanIndexExclusive),
            pcm = decoded.pcm,
            fadeInSamples = decoded.fadeInSamples,
            fadeOutSamples = decoded.fadeOutSamples,
            isHuman = false,
            speakerName = decoded.speakerName,
            accentCode = decoded.accentCode,
            pauseAfterMs = pauseMs,
            phraseTrimmed = decoded.trimmed,
            phraseChosen = decoded.chosenClip,
        )
    }

    private suspend fun synthesizeStitchedWords(
        plan: UtterancePronunciationPlan,
        decision: PronunciationCycleDecision,
        slow: Boolean,
        neuralWordFallback: suspend (wordText: String, language: String) -> ShortArray?,
    ): StitchedHumanSpeech? {
        val (preferStudio, anchorSpeaker, anchorAccent, anchorF0) =
            HumanSpeechClipSelector.resolveStitchedAnchor(plan, decision)
        val leadFrames = msToSamples(LEAD_PAD_MS)
        val tailFrames = msToSamples(TAIL_PAD_MS)
        val prepared = ArrayList<PreparedStitchChunk>(plan.spans.size)
        var humanCount = 0
        var studioCount = 0
        var neuralCount = 0
        var accumulatedFrames = leadFrames + tailFrames

        suspend fun appendSingleWordAt(i: Int): Boolean {
            currentCoroutineContext().ensureActive()
            if (accumulatedFrames >= maxUtteranceSamples) return false
            val span = plan.spans[i]
            val resolution = plan.spanResolutions.getOrNull(i) ?: ResolvedSpanAudio.Missing
            val decodedHuman =
                decodeSpan(
                    resolution,
                    span.token,
                    plan.text,
                    i,
                    anchorSpeaker,
                    anchorAccent,
                    anchorF0,
                    slow,
                    decision.mode,
                    preferStudio,
                )
            val wordPcm: ShortArray
            val fadeIn: Int
            val fadeOut: Int
            val isHuman: Boolean
            val isStudio: Boolean
            val spkName: String?
            val accCode: String?
            if (decodedHuman != null) {
                wordPcm = decodedHuman.pcm
                fadeIn = decodedHuman.fadeInSamples
                fadeOut = decodedHuman.fadeOutSamples
                isHuman = !decodedHuman.isStudioVoice
                isStudio = decodedHuman.isStudioVoice
                spkName = decodedHuman.speakerName
                accCode = decodedHuman.accentCode
            } else {
                val fallback = neuralWordFallback(span.token, plan.language)
                val conditioned =
                    conditionBoundedNeuralBridgeWord(span.token, fallback) ?: return false
                wordPcm = conditioned
                val neuralFade = boundedFadeSamples(msToSamples(NEURAL_BRIDGE_PAD_MS))
                fadeIn = neuralFade
                fadeOut = neuralFade
                isHuman = false
                isStudio = false
                spkName = null
                accCode = null
            }
            val pauseMs =
                if (i == plan.spans.lastIndex) 0
                else if (slow) span.pauseSlowMs else span.pauseNormalMs
            val priorPause =
                if (prepared.isNotEmpty()) msToSamples(prepared.last().pauseAfterMs) else 0
            val projected = accumulatedFrames + priorPause + wordPcm.size
            if (projected > maxUtteranceSamples) return false
            accumulatedFrames = projected
            when {
                isStudio -> studioCount++
                isHuman -> humanCount++
                else -> neuralCount++
            }
            prepared.add(
                PreparedStitchChunk(
                    spans = listOf(span),
                    pcm = wordPcm,
                    fadeInSamples = fadeIn,
                    fadeOutSamples = fadeOut,
                    isHuman = isHuman,
                    speakerName = spkName,
                    accentCode = accCode,
                    pauseAfterMs = pauseMs,
                )
            )
            return true
        }

        suspend fun tryAppendStudioPhrase(seg: PhraseStitchSegment.Phrase): Boolean {
            val chunk =
                buildStudioPhraseStitchChunk(plan, seg, decision.preferAlternateAccent, slow)
                    ?: return false
            val priorPause =
                if (prepared.isNotEmpty()) msToSamples(prepared.last().pauseAfterMs) else 0
            val projected = accumulatedFrames + priorPause + chunk.pcm.size
            if (projected > maxUtteranceSamples) return false
            accumulatedFrames = projected
            studioCount += seg.wordCount
            prepared.add(chunk)
            return true
        }

        val activeSegments =
            if (preferStudio && plan.studioSubPhraseSegments.isNotEmpty()) {
                plan.studioSubPhraseSegments
            } else {
                plan.spans.indices.map { PhraseStitchSegment.SingleWord(it) }
            }

        for (seg in activeSegments) {
            if (seg is PhraseStitchSegment.Phrase && tryAppendStudioPhrase(seg)) continue
            val range =
                when (seg) {
                    is PhraseStitchSegment.Phrase ->
                        seg.startSpanIndex until seg.endSpanIndexExclusive
                    is PhraseStitchSegment.SingleWord -> seg.spanIndex..seg.spanIndex
                }
            for (i in range) {
                if (!appendSingleWordAt(i)) return null
            }
        }

        val emittedSpansCount = prepared.sumOf { it.spans.size }
        val recordedCount = humanCount + studioCount
        if (emittedSpansCount != plan.spans.size || recordedCount == 0) return null
        val achievedCoverage =
            PronunciationPlaybackCyclePolicy.meetsMixedWordCoverageThreshold(
                PronunciationCapabilities(
                    totalWordCount = plan.spans.size,
                    matchedHumanWordCount = humanCount,
                    matchedStudioWordCount = studioCount,
                    matchedMixedWordCount = recordedCount,
                    hasNeuralTts = plan.capabilities.hasNeuralTts,
                )
            )
        if (!achievedCoverage) return null

        val (wave, timedWords) =
            renderPreparedStitchChunks(
                planText = plan.text,
                mode = decision.mode,
                totalSpans = plan.spans.size,
                accumulatedFrames = accumulatedFrames,
                leadFrames = leadFrames,
                prepared = prepared,
            )
        return StitchedHumanSpeech(
            wave = wave,
            timedWords = timedWords,
            mode = decision.mode,
            accentCode =
                anchorAccent?.ifBlank { null } ?: timedWords.firstNotNullOfOrNull { it.accentCode },
            speakerName =
                anchorSpeaker?.ifBlank { null }
                    ?: timedWords.firstNotNullOfOrNull { it.speakerName },
            humanWordCount = humanCount,
            neuralFallbackCount = neuralCount,
            studioWordCount = studioCount,
        )
    }

    companion object {
        const val SAMPLE_RATE = HumanSpeechDsp.SAMPLE_RATE
        const val MAX_UTTERANCE_SAMPLES = SAMPLE_RATE * 120
        const val CROSSFADE_MS = HumanSpeechDsp.CROSSFADE_MS
        const val CROSSFADE_SAMPLES = HumanSpeechDsp.CROSSFADE_SAMPLES
        const val ROOM_TONE_DBFS = HumanSpeechDsp.ROOM_TONE_DBFS
        const val LEAD_PAD_MS = 12
        const val TAIL_PAD_MS = 160
        const val TAIL_FADE_OUT_MS = 20
        const val MIN_NEURAL_BRIDGE_WORD_MS = 45
        const val COMPOUND_GAP_NORMAL_MS = 20
        const val COMPOUND_GAP_SLOW_MS = 50

        internal const val VAD_PRE_PAD_MS = HumanSpeechDsp.VAD_PRE_PAD_MS
        internal const val VAD_POST_PAD_MS = HumanSpeechDsp.VAD_POST_PAD_MS
        internal const val WHOLE_PHRASE_PRE_PAD_MS = HumanSpeechDsp.WHOLE_PHRASE_PRE_PAD_MS
        internal const val WHOLE_PHRASE_POST_PAD_MS = HumanSpeechDsp.WHOLE_PHRASE_POST_PAD_MS
        private const val NEURAL_BRIDGE_PAD_MS = HumanSpeechDsp.NEURAL_BRIDGE_PAD_MS

        fun msToSamples(ms: Int): Int = HumanSpeechDsp.msToSamples(ms)

        internal fun boundedFadeSamples(availablePadSamples: Int): Int =
            HumanSpeechDsp.boundedFadeSamples(availablePadSamples)

        fun generateFilteredRoomTone(
            sampleCount: Int,
            seed: Long = 0x56495049524F4F4DL,
        ): ShortArray = HumanSpeechDsp.generateFilteredRoomTone(sampleCount, seed)

        fun blendClipWithHannCrossfade(
            destination: ShortArray,
            offset: Int,
            clip: ShortArray,
            fadeInSamples: Int = CROSSFADE_SAMPLES,
            fadeOutSamples: Int = CROSSFADE_SAMPLES,
        ) =
            HumanSpeechDsp.blendClipWithHannCrossfade(
                destination,
                offset,
                clip,
                fadeInSamples,
                fadeOutSamples,
            )

        internal fun trimClipByVadWithPadding(
            pcm: ShortArray,
            vadStartMs: Int,
            vadEndMs: Int,
            prePadMs: Int,
            postPadMs: Int,
        ): HumanSpeechDsp.VadTrimResult =
            HumanSpeechDsp.trimClipByVadWithPadding(pcm, vadStartMs, vadEndMs, prePadMs, postPadMs)

        internal fun trimHumanClipByVad(
            pcm: ShortArray,
            vadStartMs: Int,
            vadEndMs: Int,
        ): ShortArray =
            trimClipByVadWithPadding(pcm, vadStartMs, vadEndMs, VAD_PRE_PAD_MS, VAD_POST_PAD_MS).pcm

        internal fun conditionNeuralBridgeWord(pcm: ShortArray): ShortArray =
            HumanSpeechDsp.conditionNeuralBridgeWord(pcm)

        internal fun maxNeuralBridgeWordSamples(token: String): Int =
            HumanSpeechClipSelector.maxNeuralBridgeWordSamples(token)

        internal fun conditionBoundedNeuralBridgeWord(
            token: String,
            fallback: ShortArray?,
        ): ShortArray? = HumanSpeechClipSelector.conditionBoundedNeuralBridgeWord(token, fallback)

        internal fun isClipSpeechDurationPlausible(
            token: String,
            vadStartMs: Int,
            vadEndMs: Int,
        ): Boolean =
            HumanSpeechClipSelector.isClipSpeechDurationPlausible(token, vadStartMs, vadEndMs)

        internal fun applySmoothTailFadeOut(pcm: ShortArray, fadeSamples: Int) =
            HumanSpeechClipSelector.applySmoothTailFadeOut(pcm, fadeSamples)
    }
}
