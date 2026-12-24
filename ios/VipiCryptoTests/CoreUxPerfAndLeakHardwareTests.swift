import Darwin
import Foundation
import VipiCore
import XCTest
@testable import Vipi

/// Physical arm64 (`iPhone SE`) core-UX performance, RAM (`phys_footprint`), CPU (`getrusage`),
/// and open-FD leak regression suite:
/// 1. Multi-script normalization, tokenization, reading lookup & playback-cycle policy throughput,
///    CPU ms, and `phys_footprint` stability across 120 messages.
/// 2. Live `studio-v1/es` (~22.8 MB) + `v1/es` zero-copy `.mappedIfSafe` `phys_footprint` delta,
///    40-tap CoreAudio arm64 `OggOpusDecoder` + `HumanSpeechStitcher` p50/p95 latency, CPU budget,
///    memory-warning eviction, and `/dev/fd` zero-FD-leak check.
@MainActor final class CoreUxPerfAndLeakHardwareTests: XCTestCase {

    private struct RuntimeSnapshot {
        let physFootprintBytes: UInt64
        let cpuUserPlusSysMs: Double
        let openFds: Int
    }

    private func captureSnapshot() -> RuntimeSnapshot {
        var vmInfo = task_vm_info_data_t()
        var count = mach_msg_type_number_t(
            MemoryLayout<task_vm_info_data_t>.size / MemoryLayout<natural_t>.size)
        let kr: kern_return_t = withUnsafeMutablePointer(to: &vmInfo) { ptr in
            ptr.withMemoryRebound(to: integer_t.self, capacity: Int(count)) { intPtr in
                task_info(mach_task_self_, task_flavor_t(TASK_VM_INFO), intPtr, &count)
            }
        }
        let footprint = kr == KERN_SUCCESS ? vmInfo.phys_footprint : 0

        var ru = rusage()
        getrusage(RUSAGE_SELF, &ru)
        let userMs = Double(ru.ru_utime.tv_sec) * 1000.0 + Double(ru.ru_utime.tv_usec) / 1000.0
        let sysMs = Double(ru.ru_stime.tv_sec) * 1000.0 + Double(ru.ru_stime.tv_usec) / 1000.0

        var fdCount = 0
        for fd in Int32(0)..<Int32(1024) {
            if fcntl(fd, F_GETFD) != -1 { fdCount += 1 }
        }
        return RuntimeSnapshot(
            physFootprintBytes: footprint,
            cpuUserPlusSysMs: userMs + sysMs,
            openFds: fdCount)
    }

    private func percentile(_ sorted: [Double], _ p: Double) -> Double {
        guard !sorted.isEmpty else { return 0 }
        let idx = min(max(Int(Double(sorted.count - 1) * p), 0), sorted.count - 1)
        return sorted[idx]
    }

    func testMultiScriptCoreTextPipelineCpuRamAndZeroLeakBudgets() {
        let samples: [(String, String)] = [
            ("es", "¿Nos vemos mañana en la cafetería cerca de la estación central?"),
            ("fr", "D'accord, j'arrive à l'heure au rendez-vous devant le musée."),
            ("de", "Können wir später noch einen Kaffee trinken und über die Reise sprechen?"),
            ("ja", "明日の朝、駅前の喫茶店で九時に待ち合わせしましょう。"),
            ("ar", "هل يمكنك إرسال العنوان الكامل قبل أن أخرج من المنزل؟"),
            ("zh", "我们明天上午九点在地铁站旁边的咖啡馆见面吧。"),
            ("hi", "क्या हम कल सुबह स्टेशन के पास वाली कॉफी शॉप में मिल सकते हैं?"),
            ("ru", "Давай встретимся завтра утром возле станции и выпьем кофе."),
            ("th", "พรุ่งนี้เช้าเจอกันที่ร้านกาแฟใกล้สถานีรถไฟเวลาเก้าโมงนะ"),
            ("ko", "내일 아침 아홉 시에 역 앞 카페에서 같이 커피 마실래요?")
        ]

        // Warm up lexicons & tokenizers once so steady-state UX is measured honestly.
        for (lang, text) in samples {
            _ = PronunciationTokenizer.tokenize(text, language: lang)
            _ = PronunciationTextNormalizer.lookupCandidates(text, language: lang)
            _ = LexiconReadings.shared(for: lang)?.resolve(text)
        }

        let before = captureSnapshot()
        var latenciesMs: [Double] = []
        latenciesMs.reserveCapacity(120)

        autoreleasepool {
            for _ in 0..<12 {
                for (lang, text) in samples {
                    let t0 = ProcessInfo.processInfo.systemUptime
                    let tokens = PronunciationTokenizer.tokenize(text, language: lang)
                    var candidateCount = 0
                    for tok in tokens {
                        candidateCount +=
                            PronunciationTextNormalizer.lookupCandidates(tok.token, language: lang).count
                    }
                    if let readings = LexiconReadings.shared(for: lang) {
                        _ = readings.resolve(text)
                    }
                    let caps = PronunciationCapabilities(
                        totalWordCount: tokens.count,
                        matchedHumanWordCount: tokens.count,
                        hasNeuralTts: true,
                        matchedStudioWordCount: tokens.count,
                        matchedMixedWordCount: tokens.count
                    )
                    let decisions = PronunciationPlaybackCyclePolicy.availableDecisions(for: caps)
                    XCTAssertFalse(tokens.isEmpty)
                    XCTAssertGreaterThan(candidateCount, 0)
                    XCTAssertFalse(decisions.isEmpty)
                    latenciesMs.append((ProcessInfo.processInfo.systemUptime - t0) * 1000.0)
                }
            }
        }

        let after = captureSnapshot()
        let sorted = latenciesMs.sorted()
        let p50 = percentile(sorted, 0.50)
        let p95 = percentile(sorted, 0.95)
        let p99 = percentile(sorted, 0.99)
        let cpuDeltaMs = after.cpuUserPlusSysMs - before.cpuUserPlusSysMs
        let ramDeltaKb = Int64(after.physFootprintBytes) / 1024 - Int64(before.physFootprintBytes) / 1024
        let fdDelta = after.openFds - before.openFds

        print(
            String(
                format:
                    "VIPI_PERF_TEXT platform=ios msgs=%d p50Ms=%.3f p95Ms=%.3f p99Ms=%.3f cpuTotalMs=%.2f "
                    + "footprintBeforeKb=%llu footprintAfterKb=%llu ramDeltaKb=%lld fdDelta=%d",
                latenciesMs.count, p50, p95, p99, cpuDeltaMs,
                before.physFootprintBytes / 1024, after.physFootprintBytes / 1024, ramDeltaKb, fdDelta))

        XCTAssertLessThan(p95, 20.0, "Multi-script core text p95 (\(p95) ms) must be < 20 ms")
        XCTAssertLessThan(cpuDeltaMs, 1500.0, "120-msg total CPU (\(cpuDeltaMs) ms) must be < 1500 ms")
        XCTAssertLessThan(ramDeltaKb, 16_384, "Core text RAM delta (\(ramDeltaKb) KB) must be < 16 MB")
        XCTAssertLessThanOrEqual(fdDelta, 4, "Zero FD leak in core text pipeline (delta=\(fdDelta))")
    }

    func testStudioAndHumanVpackMmapFootprintTapLatencyEvictionAndZeroFdLeak() async throws {
        let workDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-perf-studio-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: workDir, withIntermediateDirectories: true)
        let suiteName = "co.fallsoft.vipi.perf-studio.\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suiteName))
        defer {
            UserDefaults.standard.removePersistentDomain(forName: suiteName)
            try? FileManager.default.removeItem(at: workDir)
        }

        let studioClient = PronunciationCdnClient.studio(requestTimeout: 60)
        let humanClient = PronunciationCdnClient(requestTimeout: 60)
        let studioCatalog = try await studioClient.fetchCatalog()
        let humanCatalog = try await humanClient.fetchCatalog()
        let studioEsEntry = try XCTUnwrap(studioCatalog.entry(for: "es"))
        let humanEsEntry = try XCTUnwrap(humanCatalog.entry(for: "es"))

        let studioCoreURL = workDir.appendingPathComponent("es-studio-core.vpack")
        let humanCoreURL = workDir.appendingPathComponent("es-human-core.vpack")
        try await studioClient.downloadCorePack(
            relativePath: studioEsEntry.corePack.path,
            to: studioCoreURL,
            expectedBytes: studioEsEntry.corePack.bytes,
            expectedSha256: studioEsEntry.corePack.sha256,
            onProgress: { _ in })
        try await humanClient.downloadCorePack(
            relativePath: humanEsEntry.corePack.path,
            to: humanCoreURL,
            expectedBytes: humanEsEntry.corePack.bytes,
            expectedSha256: humanEsEntry.corePack.sha256,
            onProgress: { _ in })
        let combinedDiskBytes = studioEsEntry.corePack.bytes + humanEsEntry.corePack.bytes

        let studioStorage = NativePronunciationStorage(
            corePacksDirectory: workDir.appendingPathComponent("StudioVoicePacks", isDirectory: true),
            bucketCacheDirectory: workDir.appendingPathComponent("StudioVoiceBuckets", isDirectory: true),
            allowStudio: true)
        let humanStorage = NativePronunciationStorage(
            corePacksDirectory: workDir.appendingPathComponent("PronunciationPacks", isDirectory: true),
            bucketCacheDirectory: workDir.appendingPathComponent("PronunciationBuckets", isDirectory: true),
            allowStudio: false)
        let studioStore = NativePronunciationStore(
            storage: studioStorage, cdnClient: studioClient, defaults: defaults)
        let humanStore = NativePronunciationStore(
            storage: humanStorage, cdnClient: humanClient, defaults: defaults)
        humanStore.companionStudioStore = studioStore

        let beforeInstall = captureSnapshot()

        // Install both Core Packs + resolve live Stage 2 bucket word ("peleó") inside autoreleasepool.
        try autoreleasepool {
            let sData = try Data(contentsOf: studioCoreURL, options: .mappedIfSafe)
            let hData = try Data(contentsOf: humanCoreURL, options: .mappedIfSafe)
            try studioStore.installCorePackData(sData, language: "es")
            try humanStore.installCorePackData(hData, language: "es")
        }
        let stage2Match = await studioStore.lookupTerm(rawText: "peleó", language: "es", allowNetwork: true)
        XCTAssertNotNil(stage2Match)
        let afterMmap = captureSnapshot()

        // 40 rapid tap-to-PCM cycles across shared core word ("cabina") + Stage 2 word ("peleó")
        // exercising real CoreAudio arm64 OggOpusDecoder + HumanSpeechStitcher.
        var tapLatenciesMs: [Double] = []
        tapLatenciesMs.reserveCapacity(40)
        let cpuBeforeTaps = captureSnapshot().cpuUserPlusSysMs

        for idx in 0..<40 {
            let word = (idx % 2 == 0) ? "cabina" : "peleó"
            let t0 = ProcessInfo.processInfo.systemUptime
            let caps = humanStore.cachedCapabilities(for: [(text: word, language: "es")], hasNeuralTts: false)
            let decisions = PronunciationPlaybackCyclePolicy.availableDecisions(for: caps)
            let decision = try XCTUnwrap(decisions[idx % decisions.count])
            let stitched = try await HumanSpeechStitcher.renderSpan(
                text: word,
                language: "es",
                decision: decision,
                store: humanStore,
                allowNetwork: false,
                ttsWordBridge: { _, _ in nil })
            let rendered = try XCTUnwrap(stitched)
            let pcm = try XCTUnwrap(rendered.rendered.pcm)
            XCTAssertFalse(pcm.samples.isEmpty)
            tapLatenciesMs.append((ProcessInfo.processInfo.systemUptime - t0) * 1000.0)
        }

        let afterTaps = captureSnapshot()
        let cpuTapTotalMs = afterTaps.cpuUserPlusSysMs - cpuBeforeTaps

        // Verify memory-warning eviction + core pack deletion release RAM and FDs cleanly.
        humanStore.evictInMemoryBucketReaders()
        studioStore.resetForAccountDeletion()
        await studioStore.deleteCorePack(for: "es")
        await humanStore.deleteCorePack(for: "es")
        let afterEvict = captureSnapshot()

        let sorted = tapLatenciesMs.sorted()
        let p50 = percentile(sorted, 0.50)
        let p95 = percentile(sorted, 0.95)
        let mmapDeltaKb = Int64(afterMmap.physFootprintBytes) / 1024 - Int64(beforeInstall.physFootprintBytes) / 1024
        let postEvictDeltaKb =
            Int64(afterEvict.physFootprintBytes) / 1024 - Int64(beforeInstall.physFootprintBytes) / 1024
        let fdDeltaAfterEvict = afterEvict.openFds - beforeInstall.openFds

        print(
            String(
                format:
                    "VIPI_PERF_AUDIO platform=ios combinedDiskKb=%lld taps=%d p50Ms=%.2f p95Ms=%.2f "
                    + "cpuTotalMs=%.2f footprintBeforeKb=%llu footprintMmapKb=%llu "
                    + "footprintTapsKb=%llu footprintAfterEvictKb=%llu "
                    + "fdsBefore=%d fdsMmap=%d fdsAfterEvict=%d",
                combinedDiskBytes / 1024, tapLatenciesMs.count, p50, p95, cpuTapTotalMs,
                beforeInstall.physFootprintBytes / 1024, afterMmap.physFootprintBytes / 1024,
                afterTaps.physFootprintBytes / 1024, afterEvict.physFootprintBytes / 1024,
                beforeInstall.openFds, afterMmap.openFds, afterEvict.openFds))

        // Zero-copy .mappedIfSafe must NOT dirty-copy ~40 MB of Core Packs into phys_footprint.
        XCTAssertLessThan(
            mmapDeltaKb, 20_480,
            "Zero-copy mmap phys_footprint delta (\(mmapDeltaKb) KB) must stay < 20 MB")
        XCTAssertLessThan(p95, 100.0, "Tap-to-PCM p95 latency (\(p95) ms) must stay < 100 ms on iPhone SE")
        XCTAssertLessThan(
            postEvictDeltaKb, 20_480,
            "Post-eviction phys_footprint delta (\(postEvictDeltaKb) KB) must stay < 20 MB")
        XCTAssertLessThanOrEqual(
            fdDeltaAfterEvict, 6,
            "Zero FD leak after mmap open/evict/delete (before=\(beforeInstall.openFds), after=\(afterEvict.openFds))")
    }
}
