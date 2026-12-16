import AVFoundation
import Foundation

/// Audio-engine graph, session handoff, and PCM/file chunk scheduling helpers for `SpeechPlayback`.
extension SpeechPlayback {
    func scheduleAudioChunk(
        audio: RenderedSpeech, chunkLength: Int, textOffset: Int, spokenText: NSString,
        pauseBetweenSpans: Bool, pauseOffsets: Set<Int>, selectedRate: Double,
        message: String, request: Int
    ) throws {
        let buffer = audio.pcm?.makePCMBuffer()
        let file = buffer == nil ? try AVAudioFile(forReading: audio.file) : nil
        let format = buffer?.format ?? file!.processingFormat
        let frameLength = buffer.map { Int64($0.frameLength) } ?? file!.length
        let bytesPerFrame = max(1, Int(format.streamDescription.pointee.mBytesPerFrame))
        guard AudioSessionCoordinator.canStartNonCallAudio(), VoiceAudioHandoff.owns(self) else {
            throw CancellationError()
        }
        let session = AVAudioSession.sharedInstance()
        if Self.sessionOwner !== self {
            VoiceAudioHandoff.claim(self) { [weak self] in self?.stop() }
            Self.sessionOwner?.stop()
            try session.setCategory(.playback, mode: .spokenAudio, options: .duckOthers)
            try session.setActive(true)
            Self.sessionOwner = self
        }
        if engine == nil || player == nil || timePitch == nil || engineFormat != format {
            player?.stop()
            engine?.stop()
            let engine = AVAudioEngine()
            let node = AVAudioPlayerNode()
            let pitchUnit = AVAudioUnitTimePitch()
            pitchUnit.pitch = 0
            pitchUnit.rate = Float(selectedRate)
            engine.attach(node)
            engine.attach(pitchUnit)
            engine.connect(node, to: pitchUnit, format: format)
            engine.connect(pitchUnit, to: engine.mainMixerNode, format: format)
            self.engine = engine
            self.player = node
            self.timePitch = pitchUnit
            self.engineFormat = format
            engine.prepare()
        }
        timePitch?.pitch = 0
        timePitch?.rate = Float(selectedRate)
        if let engine, !engine.isRunning { try engine.start() }
        guard let node = player else { throw LocalSpeechError.unavailable }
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
        LiveImmersionQualification.recordSpeechFileScheduled(
            messageID: message, fileName: audio.file.lastPathComponent,
            frames: frameLength, sampleRate: format.sampleRate)
        let finishChunk: @Sendable (AVAudioPlayerNodeCompletionCallbackType) -> Void = { [weak self] _ in
            Task { @MainActor [weak self] in
                guard let self, request == self.epoch else { return }
                LiveImmersionQualification.recordSpeechFilePlayedBack(
                    messageID: message, fileName: audio.file.lastPathComponent,
                    frames: frameLength, sampleRate: format.sampleRate,
                    player: self.player, engineRunning: self.engine?.isRunning == true)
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
