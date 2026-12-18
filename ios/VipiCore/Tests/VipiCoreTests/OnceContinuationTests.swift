import Foundation
import XCTest

@testable import VipiCore

final class OnceContinuationTests: XCTestCase {
    func testOnceContinuationResumesExactlyOnceUnderConcurrentDoubleResume() async {
        let wins = CounterBox()
        let result: Int = await withCheckedContinuation { continuation in
            let once = OnceContinuation(continuation)
            DispatchQueue.global(qos: .userInitiated).async {
                DispatchQueue.concurrentPerform(iterations: 32) { idx in
                    if once.resume(returning: idx + 1) {
                        wins.increment()
                    }
                }
            }
        }
        XCTAssertGreaterThanOrEqual(result, 1)
        XCTAssertLessThanOrEqual(result, 32)
        XCTAssertEqual(wins.value, 1, "Exactly one concurrent resume must succeed")
    }

    func testOnceThrowingContinuationResumesExactlyOnceOnConcurrentErrorAndSuccess() async {
        enum SampleError: Error, Equatable { case boom }
        let wins = CounterBox()
        do {
            let value: String = try await withCheckedThrowingContinuation { continuation in
                let once = OnceThrowingContinuation(continuation)
                DispatchQueue.global(qos: .userInitiated).async {
                    DispatchQueue.concurrentPerform(iterations: 32) { idx in
                        let didResume: Bool
                        if idx.isMultiple(of: 2) {
                            didResume = once.resume(throwing: SampleError.boom)
                        } else {
                            didResume = once.resume(returning: "ok-\(idx)")
                        }
                        if didResume { wins.increment() }
                    }
                }
            }
            XCTAssertTrue(value.hasPrefix("ok-"))
        } catch let err as SampleError {
            XCTAssertEqual(err, .boom)
        } catch {
            XCTFail("Unexpected error: \(error)")
        }
        XCTAssertEqual(wins.value, 1, "Exactly one concurrent throwing resume must succeed")
    }
}

private final class CounterBox: @unchecked Sendable {
    private let lock = NSLock()
    private var count = 0

    func increment() {
        lock.withLock { count += 1 }
    }

    var value: Int {
        lock.withLock { count }
    }
}
