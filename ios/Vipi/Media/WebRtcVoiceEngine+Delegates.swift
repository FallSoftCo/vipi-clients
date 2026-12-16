import Foundation
import VipiCore
import WebRTC

// MARK: - RTCPeerConnectionDelegate & RTCDataChannelDelegate

extension WebRtcVoiceEngine: RTCPeerConnectionDelegate, RTCDataChannelDelegate {
    nonisolated func peerConnection(_ peerConnection: RTCPeerConnection, didChange stateChanged: RTCSignalingState) {}
    nonisolated func peerConnection(_ peerConnection: RTCPeerConnection, didAdd stream: RTCMediaStream) {}
    nonisolated func peerConnection(_ peerConnection: RTCPeerConnection, didRemove stream: RTCMediaStream) {}
    nonisolated func peerConnectionShouldNegotiate(_ peerConnection: RTCPeerConnection) {}

    nonisolated func peerConnection(
        _ peerConnection: RTCPeerConnection, didChange newState: RTCIceConnectionState
    ) {
        let mapped: VoiceEngineConnectionState
        switch newState {
        case .connected, .completed: mapped = .connected
        case .disconnected: mapped = .disconnected
        case .failed: mapped = .failed
        case .closed: mapped = .closed
        default: mapped = .connecting
        }
        Task { @MainActor [weak self] in
            self?.onConnectionStateChanged?(mapped)
        }
    }

    nonisolated func peerConnection(_ peerConnection: RTCPeerConnection, didChange newState: RTCIceGatheringState) {}

    nonisolated func peerConnection(_ peerConnection: RTCPeerConnection, didGenerate candidate: RTCIceCandidate) {
        let payload = IceCandidatePayload(
            sdpMid: candidate.sdpMid,
            sdpMLineIndex: candidate.sdpMLineIndex,
            candidate: candidate.sdp
        )
        Task { @MainActor [weak self] in
            self?.onLocalIceCandidate?(payload)
        }
    }

    nonisolated func peerConnection(_ peerConnection: RTCPeerConnection, didRemove candidates: [RTCIceCandidate]) {}

    nonisolated func peerConnection(_ peerConnection: RTCPeerConnection, didOpen dataChannel: RTCDataChannel) {
        _ = peerConnection
        // Assign delegate synchronously on WebRTC's signaling thread so early packets or state
        // transitions cannot arrive before the MainActor hop completes.
        dataChannel.delegate = self
        let label = dataChannel.label
        final class ChannelBox: @unchecked Sendable {
            let channel: RTCDataChannel
            init(_ channel: RTCDataChannel) { self.channel = channel }
        }
        let box = ChannelBox(dataChannel)
        Task { @MainActor [weak self] in
            guard let self else { return }
            if label == Self.healthChannelLabel {
                self.healthChannel = box.channel
                self.isHealthChannelOpen = box.channel.readyState == .open
            } else if label == Self.clipsChannelLabel {
                self.clipsChannel = box.channel
                self.isClipsChannelOpen = box.channel.readyState == .open
            }
        }
    }

    nonisolated func dataChannelDidChangeState(_ dataChannel: RTCDataChannel) {
        let label = dataChannel.label
        let isOpen = dataChannel.readyState == .open
        Task { @MainActor [weak self] in
            guard let self else { return }
            if label == Self.healthChannelLabel {
                self.isHealthChannelOpen = isOpen
            } else if label == Self.clipsChannelLabel {
                self.isClipsChannelOpen = isOpen
            }
        }
    }

    nonisolated func dataChannel(_ dataChannel: RTCDataChannel, didReceiveMessageWith buffer: RTCDataBuffer) {
        let label = dataChannel.label
        let data = buffer.data
        Task { @MainActor [weak self] in
            guard let self else { return }
            if label == Self.healthChannelLabel, let packet = VipiHealthPacket.decode(data) {
                self.onRemoteHealthPacket?(packet)
            } else if label == Self.clipsChannelLabel,
                let clip = try? JSONDecoder().decode(InstantClipWirePacket.self, from: data)
            {
                self.onRemoteInstantClip?(clip)
            }
        }
    }
}
