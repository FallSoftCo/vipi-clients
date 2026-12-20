import Foundation
import XCTest

@testable import VipiCore

final class Rc4CoreReliabilityTests: XCTestCase {
    func testSdpAudioPolicyExtractIceUfrag() {
        let crlfSdp = "v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\na=ice-ufrag:AbCd1234\r\na=ice-pwd:secret\r\n"
        XCTAssertEqual(SdpAudioPolicy.extractIceUfrag(from: crlfSdp), "AbCd1234")

        let lfSdp = "v=0\nm=audio 9 UDP/TLS/RTP/SAVPF 111\na=ice-ufrag:  trimmed99  \n"
        XCTAssertEqual(SdpAudioPolicy.extractIceUfrag(from: lfSdp), "trimmed99")

        let noUfragSdp = "v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\na=rtpmap:111 opus/48000/2\r\n"
        XCTAssertNil(SdpAudioPolicy.extractIceUfrag(from: noUfragSdp))

        let emptyUfragSdp = "v=0\r\na=ice-ufrag:   \r\n"
        XCTAssertNil(SdpAudioPolicy.extractIceUfrag(from: emptyUfragSdp))
    }

    func testCallHealthClassifierTimeoutConstantsAndDeadPeerThreshold() {
        XCTAssertEqual(CallHealthClassifier.connectingTimeoutMs, 30_000)
        XCTAssertEqual(CallHealthClassifier.reconnectingDeadPeerTimeoutMs, 40_000)
        XCTAssertFalse(CallHealthClassifier.isDeadPeerTimeoutReached(remoteSilenceMs: nil))
        XCTAssertFalse(CallHealthClassifier.isDeadPeerTimeoutReached(remoteSilenceMs: 0))
        XCTAssertFalse(CallHealthClassifier.isDeadPeerTimeoutReached(remoteSilenceMs: 39_999))
        XCTAssertTrue(CallHealthClassifier.isDeadPeerTimeoutReached(remoteSilenceMs: 40_000))
        XCTAssertTrue(CallHealthClassifier.isDeadPeerTimeoutReached(remoteSilenceMs: 60_000))
    }
}
