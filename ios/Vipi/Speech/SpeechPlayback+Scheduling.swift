import AVFoundation
import Foundation

/// Audio-engine graph, session handoff, and PCM/file chunk scheduling helpers for `SpeechPlayback`.
extension SpeechPlayback {
    static func rebasedScheduledFrames(
        scheduledFrames: Int64, liveSampleTime: Int64?, isPlaying: Bool, hasScheduledBuffers: Bool
    ) -> Int64 {
        guard isPlaying, let liveSampleTime else { return scheduledFrames }
        // On real AVAudioEngine + AVAudioUnitTimePitch hardware, `.dataPlayedBack` fires after
        // the pitch-unit tail (~150-300ms) even though the player node already ran dry and
        // emitted silence past `scheduledFrames` (`liveSampleTime > scheduledFrames`).
        if !hasScheduledBuffers || liveSampleTime > scheduledFrames {
            return max(scheduledFrames, liveSampleTime)
        }
        return scheduledFrames
    }

    func resetAudioEngineGraph(releaseSessionOwner: Bool = true) {
        player?.stop()
        player?.reset()
        timePitch?.reset()
        engine?.stop()
        engine?.reset()
        player = nil
        timePitch = nil
        engine = nil
        engineFormat = nil
        resetWordSchedule()
        if releaseSessionOwner, Self.sessionOwner === self {
            AudioSessionCoordinator.deactivateNonCallAudioSessionIfSafe()
            Self.sessionOwner = nil
        }
    }

    #if DEBUG
    private static var _audioEngineStartForTesting: ((AVAudioEngine) throws -> Void)?
    static var audioEngineStartForTesting: ((AVAudioEngine) throws -> Void)? {
        get { _audioEngineStartForTesting }
        set { _audioEngineStartForTesting = newValue }
    }
    #endif

    private func prepareAudioEngineAndSession(
        format: AVAudioFormat, selectedRate: Double
    ) throws -> AVAudioPlayerNode {
        let session = AVAudioSession.sharedInstance()
        do {
            if Self.sessionOwner !== self {
                VoiceAudioHandoff.claim(self) { [weak self] in self?.stop() }
                Self.sessionOwner?.stop()
                try session.setCategory(.playback, mode: .spokenAudio, options: .duckOthers)
                AudioSessionCoordinator.markNonCallAudioActivated()
                try session.setActive(true)
                Self.sessionOwner = self
            }
            if engine == nil || player == nil || timePitch == nil || engineFormat != format {
                player?.stop()
                engine?.stop()
                resetWordSchedule()
                let engine = AVAudioEngine()
                let playerNode = AVAudioPlayerNode()
                let pitchUnit = AVAudioUnitTimePitch()
                pitchUnit.pitch = 0
                pitchUnit.rate = Float(selectedRate)
                engine.attach(playerNode)
                engine.attach(pitchUnit)
                engine.connect(playerNode, to: pitchUnit, format: format)
                engine.connect(pitchUnit, to: engine.mainMixerNode, format: format)
                self.engine = engine
                self.player = playerNode
                self.timePitch = pitchUnit
                self.engineFormat = format
                engine.prepare()
            }
            timePitch?.pitch = 0
            timePitch?.rate = Float(selectedRate)
            if let engine, !engine.isRunning {
                #if DEBUG
                if let startEngine = Self.audioEngineStartForTesting {
                    try startEngine(engine)
                } else {
                    try engine.start()
                }
                #else
                try engine.start()
                #endif
            }
            guard let activeNode = player else { throw LocalSpeechError.unavailable }
            return activeNode
        } catch is CancellationError {
            throw CancellationError()
        } catch {
            Self.logPlaybackError(stage: "schedule_chunk", error: error)
            resetAudioEngineGraph()
            throw error
        }
    }

    func scheduleAudioChunk(
        audio: RenderedSpeech, chunkLength: Int, textOffset: Int, spokenText: NSString,
        pauseBetweenSpans: Bool, pauseOffsets: Set<Int>, selectedRate: Double,
        message: String, request: Int
    ) throws {
        let buffer = audio.pcm?.makePCMBuffer()
        let file: AVAudioFile?
        do {
            file = buffer == nil ? try AVAudioFile(forReading: audio.file) : nil
        } catch {
            Self.logPlaybackError(stage: "schedule_chunk.open_file", error: error)
            throw error
        }
        let format = buffer?.format ?? file!.processingFormat
        let frameLength = buffer.map { Int64($0.frameLength) } ?? file!.length
        let bytesPerFrame = max(1, Int(format.streamDescription.pointee.mBytesPerFrame))
        guard AudioSessionCoordinator.canStartNonCallAudio(), VoiceAudioHandoff.owns(self) else {
            throw CancellationError()
        }
        let node = try prepareAudioEngineAndSession(format: format, selectedRate: selectedRate)
        if node.isPlaying {
            let liveSample = node.lastRenderTime.flatMap { node.playerTime(forNodeTime: $0)?.sampleTime }
            scheduledFrames = Self.rebasedScheduledFrames(
                scheduledFrames: scheduledFrames,
                liveSampleTime: liveSample,
                isPlaying: true,
                hasScheduledBuffers: !scheduled.isEmpty)
        }
        if pauseBetweenSpans, pauseOffsets.contains(textOffset),
            let silence = AVAudioPCMBuffer(
                pcmFormat: format, frameCapacity: AVAudioFrameCount(format.sampleRate * 0.16))
        {
            silence.frameLength = silence.frameCapacity
            for buf in UnsafeMutableAudioBufferListPointer(silence.mutableAudioBufferList) {
                if let bytes = buf.mData { memset(bytes, 0, Int(buf.mDataByteSize)) }
            }
            Self.scheduleWithoutWaiting(silence, on: node)
            scheduledFrames += Int64(silence.frameLength)
        }
        registerTimedWords(
            marks: audio.marks, chunkLength: chunkLength, textOffset: textOffset,
            spokenText: spokenText, bytesPerFrame: bytesPerFrame, frameLength: frameLength)
        scheduledFrames += frameLength
        let id = UUID()
        scheduled.insert(id)
        QualificationHooks.recordSpeechFileScheduled(
            messageID: message, fileName: audio.file.lastPathComponent,
            frames: frameLength, sampleRate: format.sampleRate)
        let finishChunk: @Sendable (AVAudioPlayerNodeCompletionCallbackType) -> Void = { [weak self] _ in
            Task { @MainActor [weak self] in
                guard let self, request == self.epoch else { return }
                #if DEBUG
                let sampleTime =
                    self.player.flatMap { node in
                        node.lastRenderTime.flatMap { node.playerTime(forNodeTime: $0)?.sampleTime }
                    } ?? 0
                QualificationHooks.recordSpeechFilePlayedBack(
                    messageID: message, fileName: audio.file.lastPathComponent,
                    frames: frameLength, sampleRate: format.sampleRate,
                    sampleTime: sampleTime, engineRunning: self.engine?.isRunning == true)
                #endif
                self.scheduled.remove(id)
                if self.scheduled.isEmpty {
                    if self.schedulingFinished {
                        self.completed(message, succeeded: true)
                    } else {
                        self.outputUnderruns += 1
                    }
                }
            }
        }
        if let buffer {
            node.scheduleBuffer(buffer, completionCallbackType: .dataPlayedBack, completionHandler: finishChunk)
        } else if let file {
            node.scheduleFile(file, at: nil, completionCallbackType: .dataPlayedBack, completionHandler: finishChunk)
        }
        if !node.isPlaying {
            node.play()
            state = .playing
            trackWords(request: request)
        }
    }

    private static func scheduleWithoutWaiting(_ buffer: AVAudioPCMBuffer, on node: AVAudioPlayerNode) {
        node.scheduleBuffer(buffer, at: nil, options: [])
    }
}
