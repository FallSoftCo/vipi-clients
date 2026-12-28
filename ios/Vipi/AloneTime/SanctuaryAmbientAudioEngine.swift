import AVFoundation
import Foundation
import Observation
import Synchronization

/// Synthesized ambient soundscapes rendered locally with `AVAudioEngine` + `AVAudioSourceNode`.
/// Zero bundled audio assets and zero network traffic.
enum SanctuarySoundscape: String, CaseIterable, Identifiable, Sendable {
    case stillSilence = "silence"
    case rainOnRoof = "rain"
    case warmHearth = "hearth"
    case nightBreeze = "breeze"

    var id: String { rawValue }

    var shortLabel: String {
        switch self {
        case .stillSilence: return String(localized: "Silence")
        case .rainOnRoof: return String(localized: "Rain")
        case .warmHearth: return String(localized: "Hearth")
        case .nightBreeze: return String(localized: "Breeze")
        }
    }

    var title: String {
        switch self {
        case .stillSilence: return String(localized: "Still Silence")
        case .rainOnRoof: return String(localized: "Rain on Paper Roof")
        case .warmHearth: return String(localized: "Warm Hearth")
        case .nightBreeze: return String(localized: "Night Breeze")
        }
    }

    var systemImage: String {
        switch self {
        case .stillSilence: return "moon.stars.fill"
        case .rainOnRoof: return "cloud.rain.fill"
        case .warmHearth: return "flame.fill"
        case .nightBreeze: return "wind"
        }
    }
}

/// Lock-free atomic DSP parameter snapshot read safely from the real-time audio render callback.
private final class SanctuaryDspState: @unchecked Sendable {
    private let packedParams = Atomic<UInt64>(0)
    private let resetEpoch = Atomic<UInt64>(0)
    // Render-thread-only DSP state below; never touched off the audio IO thread.
    private var observedResetEpoch: UInt64 = 0
    private var rngState: UInt64 = 0x9E37_79B9_7F4A_7C15
    private var pinkB0: Float = 0
    private var pinkB1: Float = 0
    private var pinkB2: Float = 0
    private var brown: Float = 0
    private var windPhase: Double = 0
    private var windLp1: Float = 0
    private var windLp2: Float = 0
    private var dropletEnv: Float = 0
    private var dropletLp: Float = 0
    private var crackleEnv: Float = 0
    private var crackleHp: Float = 0
    private var currentGain: Float = 0

    func update(mode: SanctuarySoundscape, targetGain: Float) {
        let rawMode: UInt32
        switch mode {
        case .stillSilence: rawMode = 0
        case .rainOnRoof: rawMode = 1
        case .warmHearth: rawMode = 2
        case .nightBreeze: rawMode = 3
        }
        let clampedGain = max(0, min(1, targetGain))
        let packed = (UInt64(rawMode) << 32) | UInt64(clampedGain.bitPattern)
        packedParams.store(packed, ordering: .relaxed)
    }

    func resetFilters() {
        _ = resetEpoch.wrappingAdd(1, ordering: .relaxed)
    }

    private func clearFilterState() {
        pinkB0 = 0
        pinkB1 = 0
        pinkB2 = 0
        brown = 0
        windPhase = 0
        windLp1 = 0
        windLp2 = 0
        dropletEnv = 0
        dropletLp = 0
        crackleEnv = 0
        crackleHp = 0
        currentGain = 0
    }

    private func nextWhite() -> Float {
        // SplitMix64 fast deterministic PRNG (allocation-free for real-time audio thread).
        rngState &+= 0x9E37_79B9_7F4A_7C15
        var z = rngState
        z = (z ^ (z >> 30)) &* 0xBF58_476D_1CE4_E5B9
        z = (z ^ (z >> 27)) &* 0x94D0_49BB_1331_11EB
        z = z ^ (z >> 31)
        let norm = Float(Double(z >> 40) / Double(1 << 24))
        return norm * 2.0 - 1.0
    }

    func render(frameCount: Int, sampleRate: Double, output: UnsafeMutablePointer<Float>) {
        let epoch = resetEpoch.load(ordering: .relaxed)
        if epoch != observedResetEpoch {
            observedResetEpoch = epoch
            clearFilterState()
        }
        let packed = packedParams.load(ordering: .relaxed)
        let mode = UInt32(truncatingIfNeeded: packed >> 32)
        let targetGain = Float(bitPattern: UInt32(truncatingIfNeeded: packed))

        let sr = max(8_000.0, sampleRate)
        let gainStep = Float(1.0 / (sr * 0.35))
        let windInc = (2.0 * Double.pi * 0.11) / sr

        for i in 0..<frameCount {
            if currentGain < targetGain {
                currentGain = min(targetGain, currentGain + gainStep)
            } else if currentGain > targetGain {
                currentGain = max(targetGain, currentGain - gainStep)
            }

            let white = nextWhite()
            var sample: Float = 0

            switch mode {
            case 1:
                // Rain on Paper Roof: warm pink-filtered bed + soft paper droplets.
                pinkB0 = 0.997 * pinkB0 + white * 0.029
                pinkB1 = 0.985 * pinkB1 + white * 0.032
                pinkB2 = 0.950 * pinkB2 + white * 0.048
                let bed = (pinkB0 + pinkB1 + pinkB2 + white * 0.015) * 0.42
                if nextWhite() > 0.9985 {
                    dropletEnv = 0.24 + abs(nextWhite()) * 0.22
                }
                dropletEnv *= 0.9965
                dropletLp = dropletLp * 0.86 + (white * dropletEnv) * 0.14
                sample = (bed + dropletLp * 0.85) * 0.55

            case 2:
                // Warm Hearth: deep cozy brown rumble + occasional soft ember crackle.
                brown = (brown + white * 0.018) * 0.992
                if brown > 0.6 { brown = 0.6 }
                if brown < -0.6 { brown = -0.6 }
                if nextWhite() > 0.99925 {
                    crackleEnv = 0.28 + abs(nextWhite()) * 0.28
                }
                crackleEnv *= 0.988
                let rawPop = white * crackleEnv
                let pop = rawPop - crackleHp
                crackleHp = rawPop * 0.72 + crackleHp * 0.28
                sample = (brown * 0.95 + pop * 0.42) * 0.60

            case 3:
                // Night Breeze: slowly modulated dual-stage resonant low-pass wind.
                windPhase += windInc
                if windPhase > 2.0 * Double.pi { windPhase -= 2.0 * Double.pi }
                let mod = Float(0.06 + 0.055 * (sin(windPhase) * 0.5 + 0.5))
                windLp1 += mod * (white - windLp1)
                windLp2 += (mod * 0.75) * (windLp1 - windLp2)
                sample = windLp2 * 0.68

            default:
                sample = 0
            }

            output[i] = max(-0.85, min(0.85, sample * currentGain))
        }
    }

    func makeSourceNode(format: AVAudioFormat, sampleRate: Double) -> AVAudioSourceNode {
        AVAudioSourceNode(format: format) { [self] _, _, frameCount, audioBufferList -> OSStatus in
            let ablPointer = UnsafeMutableAudioBufferListPointer(audioBufferList)
            guard let firstBuffer = ablPointer.first,
                let ptr = firstBuffer.mData?.assumingMemoryBound(to: Float.self)
            else {
                return noErr
            }
            self.render(frameCount: Int(frameCount), sampleRate: sampleRate, output: ptr)
            return noErr
        }
    }
}

/// Real-time synthesized ambient soundscape engine using `AVAudioEngine` + `AVAudioSourceNode`.
///
/// Guarantees:
/// - Completely stopped (`0.0%` CPU) when `.stillSilence` is selected, paused, dismissed, or deinitialized.
/// - Respects `NonCallAudioSessionBridge` (`AudioSessionCoordinator`) so active voice calls always take priority.
/// - Stops cleanly on audio session interruptions and releases audio resources promptly.
@MainActor
@Observable
final class SanctuaryAmbientAudioEngine {
    private(set) var activeSoundscape: SanctuarySoundscape = .stillSilence
    private(set) var isPlaying = false
    var volume: Double = 0.55 {
        didSet {
            let clamped = max(0.0, min(1.0, volume))
            if volume != clamped { volume = clamped }
            dsp.update(mode: activeSoundscape, targetGain: isPlaying ? Float(clamped) : 0)
        }
    }

    @ObservationIgnored private let dsp = SanctuaryDspState()
    @ObservationIgnored private let resources = EngineResourceBox()

    private final class EngineResourceBox: @unchecked Sendable {
        var engine: AVAudioEngine?
        var sourceNode: AVAudioSourceNode?
        var interruptionObserver: NSObjectProtocol?
        var ownsSession = false
        var sessionGeneration: UInt64?

        func teardown() {
            if let engine {
                engine.stop()
                if let sourceNode {
                    engine.detach(sourceNode)
                }
                self.engine = nil
                self.sourceNode = nil
            }
            if ownsSession {
                NonCallAudioSessionBridge.deactivateFromAnyThread(
                    expectedGeneration: sessionGeneration
                )
                ownsSession = false
                sessionGeneration = nil
            }
        }

        deinit {
            if let observer = interruptionObserver {
                NotificationCenter.default.removeObserver(observer)
            }
            teardown()
        }
    }

    init() {
        resources.interruptionObserver = NotificationCenter.default.addObserver(
            forName: AVAudioSession.interruptionNotification,
            object: nil,
            queue: .main
        ) { [weak self] note in
            let typeRaw = note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt
            let type = typeRaw.flatMap(AVAudioSession.InterruptionType.init(rawValue:))
            Task { @MainActor [weak self] in
                guard let self else { return }
                if type == .began {
                    self.stop()
                }
            }
        }
    }

    deinit {
        resources.teardown()
    }

    func select(_ soundscape: SanctuarySoundscape) {
        if soundscape == .stillSilence {
            activeSoundscape = .stillSilence
            stop()
            return
        }
        if activeSoundscape == soundscape && isPlaying {
            activeSoundscape = .stillSilence
            stop()
            return
        }
        activeSoundscape = soundscape
        startEngineIfNeeded()
        dsp.update(mode: soundscape, targetGain: Float(volume))
    }

    func toggle(preferred: SanctuarySoundscape = .rainOnRoof) {
        if isPlaying && activeSoundscape != .stillSilence {
            activeSoundscape = .stillSilence
            stop()
        } else {
            select(preferred == .stillSilence ? .rainOnRoof : preferred)
        }
    }

    func stop() {
        dsp.update(mode: .stillSilence, targetGain: 0)
        resources.teardown()
        dsp.resetFilters()
        isPlaying = false
    }

    private func startEngineIfNeeded() {
        if let existing = resources.engine, existing.isRunning {
            isPlaying = true
            return
        }
        guard NonCallAudioSessionBridge.canStartNonCallAudio() else {
            stop()
            return
        }
        do {
            let session = AVAudioSession.sharedInstance()
            try session.setCategory(
                .playback,
                mode: .default,
                options: [.mixWithOthers]
            )
            resources.sessionGeneration = NonCallAudioSessionBridge.markNonCallAudioActivated()
            try session.setActive(true)
            resources.ownsSession = true

            let engine = AVAudioEngine()
            let outputFormat = engine.outputNode.outputFormat(forBus: 0)
            let sampleRate = outputFormat.sampleRate > 0 ? outputFormat.sampleRate : 44_100
            guard
                let monoFormat = AVAudioFormat(
                    standardFormatWithSampleRate: sampleRate,
                    channels: 1
                )
            else {
                resources.teardown()
                return
            }

            let node = dsp.makeSourceNode(format: monoFormat, sampleRate: sampleRate)

            engine.attach(node)
            engine.connect(node, to: engine.mainMixerNode, format: monoFormat)
            engine.prepare()
            try engine.start()

            resources.sourceNode = node
            resources.engine = engine
            isPlaying = true
        } catch {
            resources.teardown()
            isPlaying = false
        }
    }
}
