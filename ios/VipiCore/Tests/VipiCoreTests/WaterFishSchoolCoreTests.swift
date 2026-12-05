import Foundation
import VipiCore
import XCTest

final class WaterFishSchoolCoreTests: XCTestCase {
    func testSchoolProducesDeterministicBoundedPassesPerSeedAndCycle() throws {
        let schoolA = WaterFishSchool(seed: 42)
        let schoolB = WaterFishSchool(seed: 43)
        let cycle0 = schoolA.passes(cycle: 0)
        XCTAssertEqual(cycle0, schoolA.passes(cycle: 0))
        XCTAssertNotEqual(cycle0, schoolA.passes(cycle: 1))
        XCTAssertNotEqual(cycle0, schoolB.passes(cycle: 0))
        XCTAssertEqual(cycle0.count, 7)
        XCTAssertEqual(cycle0[0].heading, -cycle0[1].heading)

        for pass in cycle0 {
            let mid = try XCTUnwrap(pass.pose(at: pass.start + pass.duration / 2, width: 400, height: 800))
            XCTAssertLessThanOrEqual(mid.width, 350)
            XCTAssertGreaterThanOrEqual(mid.tilt, -0.07)
            XCTAssertLessThanOrEqual(mid.tilt, 0.07)
            XCTAssertNil(pass.pose(at: pass.start - 0.1, width: 400, height: 800))
            XCTAssertNil(pass.pose(at: pass.start + pass.duration + 0.1, width: 400, height: 800))
        }
    }

    @MainActor func testWaterClockReferenceCountsSharedForegroundConsumers() {
        let clock = ConversationWaterClock(seed: 99)
        XCTAssertEqual(clock.time(at: 100), 8.0, accuracy: 0.001)
        clock.join(at: 100)
        clock.join(at: 105)
        XCTAssertEqual(clock.time(at: 110), 18.0, accuracy: 0.001)
        clock.leave(at: 110)
        // Still one active consumer, so time keeps advancing.
        XCTAssertEqual(clock.time(at: 115), 23.0, accuracy: 0.001)
        clock.leave(at: 115)
        // Zero consumers: frozen at accumulated time.
        XCTAssertEqual(clock.time(at: 140), 23.0, accuracy: 0.001)
        let frame = clock.frame(at: WaterFishSchool.cycleLength + 5.0)
        XCTAssertEqual(frame.time, 5.0, accuracy: 0.001)
        XCTAssertEqual(frame.passes.count, 7)
    }
}
