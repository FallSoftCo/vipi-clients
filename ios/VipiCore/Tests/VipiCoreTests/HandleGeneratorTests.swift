import Foundation
import VipiCore
import XCTest

private struct SeededGenerator: RandomNumberGenerator {
    var state: UInt64
    mutating func next() -> UInt64 {
        state = state &* 6364136223846793005 &+ 1442695040888963407
        return state
    }
}

final class HandleGeneratorTests: XCTestCase {
    func testAllowlistsMatchBackendUsernameContract() {
        let maxAdj = HandleGenerator.adjectives.map(\.count).max() ?? 0
        let maxNoun = HandleGenerator.nouns.map(\.count).max() ?? 0
        XCTAssertLessThanOrEqual(maxAdj + 1 + maxNoun + 6, 24)
        XCTAssertEqual(HandleGenerator.adjectives.count, Set(HandleGenerator.adjectives).count)
        XCTAssertEqual(HandleGenerator.nouns.count, Set(HandleGenerator.nouns).count)
        XCTAssertTrue(Set(HandleGenerator.adjectives).isDisjoint(with: Set(HandleGenerator.nouns)))
        let keyspace = Int64(HandleGenerator.adjectives.count) * Int64(HandleGenerator.nouns.count) * 90_000
        XCTAssertGreaterThanOrEqual(keyspace, 20_000_000_000)
        for word in HandleGenerator.adjectives + HandleGenerator.nouns {
            XCTAssertNotNil(word.range(of: "^[a-z]{3,8}$", options: .regularExpression), word)
        }
    }

    func testGeneratedHandlesAreValidDistinctAndAvoidPreviousValue() {
        var rng = SeededGenerator(state: 42)
        var generated = Set<String>()
        var previous: String?
        for _ in 0..<200 {
            let next = HandleGenerator.generate(excluding: previous, using: &rng)
            XCTAssertTrue(HandleGenerator.isValid(next), next)
            XCTAssertNotEqual(previous, next)
            let parts = next.split(separator: "_")
            XCTAssertEqual(parts.count, 3)
            XCTAssertNotEqual(parts[0], parts[1])
            let number = Int(parts[2])
            XCTAssertNotNil(number)
            if let number { XCTAssertTrue((10000...99999).contains(number)) }
            generated.insert(next)
            previous = next
        }
        XCTAssertGreaterThanOrEqual(generated.count, 195)
    }
}
