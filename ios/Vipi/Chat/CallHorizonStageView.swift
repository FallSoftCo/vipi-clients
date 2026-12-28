import SwiftUI
import VipiCore

/// Pure geometry & palette math for the shared Living Horizon call stage.
enum CallHorizonStageMath: Sendable {
    static let defaultFraction: CGFloat = 0.38
    static let minFraction: CGFloat = 0.18
    static let maxFraction: CGFloat = 0.72

    static func clampStageFraction(_ raw: CGFloat) -> CGFloat {
        min(maxFraction, max(minFraction, raw))
    }

    static func ribbonAmplitude(level: Double, maxAmplitude: CGFloat) -> CGFloat {
        let clamped = max(0.0, min(1.0, level))
        // Gentle floor so calm connected calls still show a whisper ribbon without dead stillness.
        let curved = pow(clamped, 0.72)
        return max(3.0, maxAmplitude * CGFloat(0.10 + 0.90 * curved))
    }

    /// Resolves blended RGB stops for left (local user) and right (friend) skies.
    static func skyStopRGB(minuteOfDay: Int) -> (top: (Double, Double, Double), bottom: (Double, Double, Double)) {
        let mod = ((minuteOfDay % 1440) + 1440) % 1440
        if (300..<540).contains(mod) {
            // Dawn: dusty rose & peach apricot
            return ((0.35, 0.25, 0.44), (0.94, 0.67, 0.56))
        } else if (540..<1020).contains(mod) {
            // Day: calm sky blue & warm cream mist
            return ((0.29, 0.50, 0.72), (0.95, 0.85, 0.72))
        } else if (1020..<1200).contains(mod) {
            // Golden hour: warm amber & terracotta twilight
            return ((0.40, 0.26, 0.45), (0.92, 0.56, 0.42))
        } else {
            // Night: deep plum indigo & lantern glow
            return ((0.12, 0.11, 0.22), (0.31, 0.23, 0.36))
        }
    }
}

/// Top Shared Living Horizon stage rendered inside `CallScreenView`.
///
/// Features:
/// - Blended sky combining your local Horizon sky with your friend's sky.
/// - Two warm gouache illustrated participants holding phones to their ears talking across the skyline.
/// - Live animated sound-wave ribbons arcing between them driven by real `localAudioLevel` & `remoteAudioLevel`.
/// - Compact floating glass status pill (`Connected · 04:12 · 🔒 <SAS>`).
/// - Smooth draggable resize handle separating the Horizon stage and live chat transcript.
struct CallHorizonStageView: View {
    let call: ActiveVoiceCall
    let chat: ChatSession?
    let localAudioLevel: Double
    let remoteAudioLevel: Double
    let ringSilencedBySanctuary: Bool
    @Binding var stageFraction: CGFloat
    let totalHeight: CGFloat
    var topSafeAreaInset: CGFloat = 0
    let reduceMotion: Bool

    @GestureState private var dragTranslationY: CGFloat? = nil
    @State private var dragStartFraction: CGFloat?

    private var localMinuteOfDay: Int {
        let comps = Calendar.current.dateComponents([.hour, .minute], from: Date())
        return (comps.hour ?? 10) * 60 + (comps.minute ?? 0)
    }

    private var peerMinuteOfDay: Int {
        // Subtle companion horizon offset when peer TZ is not explicitly shared.
        (localMinuteOfDay + 180) % 1440
    }

    private var localLabel: String {
        if let chat, !call.isOutgoing {
            let inputs = resolveDirectHorizonInputs(
                chat: chat, peer: call.peer, isMessageRequest: false, blocked: false
            )
            return inputs.selfDisplayName
        }
        return chat?.profile?.display_name ?? String(localized: "You")
    }

    private var effectiveLocalLevel: Double {
        call.isMuted ? 0.0 : max(0.0, min(1.0, localAudioLevel))
    }

    private var effectiveRemoteLevel: Double {
        max(0.0, min(1.0, remoteAudioLevel))
    }

    var body: some View {
        let leftSky = CallHorizonStageMath.skyStopRGB(minuteOfDay: localMinuteOfDay)
        let rightSky = CallHorizonStageMath.skyStopRGB(minuteOfDay: peerMinuteOfDay)

        ZStack(alignment: .top) {
            LinearGradient(
                stops: [
                    .init(color: Color(red: leftSky.top.0, green: leftSky.top.1, blue: leftSky.top.2), location: 0.0),
                    .init(color: Color(red: rightSky.top.0, green: rightSky.top.1, blue: rightSky.top.2), location: 1.0)
                ],
                startPoint: .leading,
                endPoint: .trailing
            )
            .overlay(
                LinearGradient(
                    stops: [
                        .init(color: .clear, location: 0.15),
                        .init(
                            color: Color(red: leftSky.bottom.0, green: leftSky.bottom.1, blue: leftSky.bottom.2)
                                .opacity(0.75),
                            location: 0.72
                        ),
                        .init(
                            color: Color(red: rightSky.bottom.0, green: rightSky.bottom.1, blue: rightSky.bottom.2)
                                .opacity(0.88),
                            location: 1.0
                        )
                    ],
                    startPoint: .top,
                    endPoint: .bottom
                )
            )

            // Illustrated skyline + two callers holding phones + live sound-wave ribbons.
            if !reduceMotion
                && (call.state == .connected || call.state == .outgoingDialing || call.state == .incomingRinging)
            {
                TimelineView(.animation(minimumInterval: 1.0 / 30.0)) { context in
                    illustratedStageCanvas(phase: context.date.timeIntervalSinceReferenceDate)
                }
            } else {
                illustratedStageCanvas(phase: 0)
            }

            VStack(spacing: 0) {
                floatingStatusPill
                    .padding(.top, max(12, topSafeAreaInset + 6))
                    .padding(.horizontal, 16)

                Spacer(minLength: 0)

                participantLabelsRow
                    .padding(.horizontal, 22)
                    .padding(.bottom, 12)

                resizeHandleBar
            }
        }
        .clipShape(
            UnevenRoundedRectangle(
                topLeadingRadius: 0,
                bottomLeadingRadius: 28,
                bottomTrailingRadius: 28,
                topTrailingRadius: 0,
                style: .continuous
            )
        )
        .shadow(color: Color.black.opacity(0.14), radius: 14, y: 6)
    }

    private var floatingStatusPill: some View {
        HStack(spacing: 6) {
            Image(systemName: ringSilencedBySanctuary ? "moon.zzz.fill" : "lock.fill")
                .font(.caption2.weight(.semibold))
                .foregroundStyle(Color(red: 0.97, green: 0.84, blue: 0.62))
                .accessibilityHidden(true)

            statusLabel
                .font(.caption.weight(.semibold).monospacedDigit())
                .foregroundStyle(Color(red: 1.0, green: 0.97, blue: 0.93))
                .lineLimit(1)
                .accessibilityIdentifier("call-status-label")

            if let prefix = call.dtlsFingerprintPrefix, !prefix.isEmpty {
                Text("·")
                    .font(.caption2)
                    .foregroundStyle(Color.white.opacity(0.6))
                Text(verbatim: prefix)
                    .font(.caption2.monospaced())
                    .foregroundStyle(Color.white.opacity(0.85))
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 7)
        .background(.ultraThinMaterial, in: Capsule())
        .background(Color.black.opacity(0.24), in: Capsule())
        .overlay(Capsule().strokeBorder(Color.white.opacity(0.24), lineWidth: 0.8))
        .accessibilityElement(children: .combine)
        .accessibilityIdentifier("call-e2ee-badge")
    }

    @ViewBuilder
    private var statusLabel: some View {
        switch call.state {
        case .outgoingDialing:
            Text(call.statusHint ?? String(localized: "Calling…"))
        case .incomingRinging:
            if ringSilencedBySanctuary {
                Text("Quiet · Held by Alone Time")
            } else {
                Text(call.isPreRingWarm ? String(localized: "Incoming · Ready") : String(localized: "Incoming call"))
            }
        case .connecting:
            Text("Connecting…")
        case .reconnecting:
            Text("Reconnecting…")
        case .instantClips:
            Text("Instant Clips")
        case .connected:
            if let connectedAtMs = call.connectedAtMs {
                let startDate = Date(timeIntervalSince1970: Double(connectedAtMs) / 1_000.0)
                TimelineView(.periodic(from: .now, by: 1.0)) { context in
                    Text(
                        verbatim:
                            "\(String(localized: "Connected")) · \(Self.formatDuration(from: startDate, to: context.date))"
                    )
                }
            } else {
                Text("Connected")
            }
        case .idle, .ended:
            Text("Call ended")
        }
    }

    private var participantLabelsRow: some View {
        HStack {
            Text(verbatim: shortName(localLabel))
                .font(.caption2.weight(.semibold))
                .foregroundStyle(Color.white.opacity(0.92))
                .padding(.horizontal, 9)
                .padding(.vertical, 3)
                .background(Color.black.opacity(0.22), in: Capsule())

            Spacer()

            Text(verbatim: call.peerName)
                .font(.caption2.weight(.semibold))
                .foregroundStyle(Color.white.opacity(0.92))
                .padding(.horizontal, 9)
                .padding(.vertical, 3)
                .background(Color.black.opacity(0.22), in: Capsule())
                .accessibilityIdentifier("call-peer-name")
        }
    }

    private var resizeHandleBar: some View {
        VStack(spacing: 0) {
            Capsule()
                .fill(Color.white.opacity(0.70))
                .frame(width: 44, height: 5)
        }
        .frame(maxWidth: .infinity, minHeight: 44)
        .contentShape(Rectangle())
        .gesture(
            DragGesture(minimumDistance: 2, coordinateSpace: .global)
                .updating($dragTranslationY) { value, state, _ in
                    state = value.translation.height
                }
                .onChanged { value in
                    let base = dragStartFraction ?? stageFraction
                    if dragStartFraction == nil { dragStartFraction = base }
                    let denom = max(320, totalHeight)
                    stageFraction = CallHorizonStageMath.clampStageFraction(base + value.translation.height / denom)
                }
                .onEnded { _ in
                    dragStartFraction = nil
                    VipiHaptics.selectionChanged()
                }
        )
        .onChange(of: dragTranslationY) { oldVal, newVal in
            // Gesture cancelled by system (e.g. incoming banner / edge pan) without calling onEnded.
            if oldVal != nil && newVal == nil {
                dragStartFraction = nil
            }
        }
        .accessibilityLabel(String(localized: "Resize horizon call stage"))
        .accessibilityAddTraits(.isButton)
        .accessibilityAction {
            withAnimation(reduceMotion ? nil : .spring(response: 0.3, dampingFraction: 0.86)) {
                stageFraction = stageFraction > 0.50 ? CallHorizonStageMath.defaultFraction : 0.64
            }
        }
        .accessibilityIdentifier("call-horizon-resize-handle")
    }

    private func illustratedStageCanvas(phase: Double) -> some View {
        Canvas { ctx, size in
            let w = size.width
            let h = size.height

            // Soft sun / moon orb bridging the shared sky.
            let orbCenter = CGPoint(x: w * 0.5, y: h * 0.38)
            let orbR = min(w, h) * 0.24
            ctx.fill(
                Path(
                    ellipseIn: CGRect(
                        x: orbCenter.x - orbR, y: orbCenter.y - orbR,
                        width: orbR * 2, height: orbR * 2
                    )
                ),
                with: .radialGradient(
                    Gradient(colors: [
                        Color(red: 1.0, green: 0.92, blue: 0.72).opacity(0.55),
                        Color(red: 0.98, green: 0.72, blue: 0.52).opacity(0.18),
                        .clear
                    ]),
                    center: orbCenter,
                    startRadius: 4,
                    endRadius: orbR
                )
            )

            // Distant warm gouache hills & rooftops skyline.
            var farHill = Path()
            farHill.move(to: CGPoint(x: 0, y: h))
            farHill.addLine(to: CGPoint(x: 0, y: h * 0.68))
            farHill.addQuadCurve(to: CGPoint(x: w * 0.52, y: h * 0.64), control: CGPoint(x: w * 0.25, y: h * 0.54))
            farHill.addQuadCurve(to: CGPoint(x: w, y: h * 0.67), control: CGPoint(x: w * 0.78, y: h * 0.74))
            farHill.addLine(to: CGPoint(x: w, y: h))
            farHill.closeSubpath()
            ctx.fill(farHill, with: .color(Color(red: 0.28, green: 0.20, blue: 0.29).opacity(0.50)))

            var skyline = Path()
            skyline.move(to: CGPoint(x: 0, y: h))
            skyline.addLine(to: CGPoint(x: 0, y: h * 0.78))
            let roofs: [(CGFloat, CGFloat)] = [
                (0.12, 0.74), (0.18, 0.74), (0.22, 0.66), (0.30, 0.66),
                (0.34, 0.75), (0.44, 0.75), (0.48, 0.70), (0.54, 0.70),
                (0.58, 0.77), (0.68, 0.73), (0.74, 0.65), (0.82, 0.65),
                (0.88, 0.76), (1.0, 0.76)
            ]
            for (fx, fy) in roofs {
                skyline.addLine(to: CGPoint(x: w * fx, y: h * fy))
            }
            skyline.addLine(to: CGPoint(x: w, y: h))
            skyline.closeSubpath()
            ctx.fill(skyline, with: .color(Color(red: 0.17, green: 0.12, blue: 0.20).opacity(0.76)))

            // Sound-wave ribbons arcing between the two callers driven by real live audio levels.
            let leftMouth = CGPoint(x: w * 0.28, y: h * 0.56)
            let rightMouth = CGPoint(x: w * 0.72, y: h * 0.56)
            let localAmp = CallHorizonStageMath.ribbonAmplitude(level: effectiveLocalLevel, maxAmplitude: h * 0.14)
            let remoteAmp = CallHorizonStageMath.ribbonAmplitude(level: effectiveRemoteLevel, maxAmplitude: h * 0.14)
            drawWaveRibbon(
                in: &ctx, from: leftMouth, to: rightMouth,
                amp: localAmp, freq: 2.2, phase: phase * 3.8,
                color: Color(red: 1.0, green: 0.87, blue: 0.62).opacity(0.78),
                lineWidth: 2.6 + CGFloat(effectiveLocalLevel) * 2.4
            )
            drawWaveRibbon(
                in: &ctx, from: rightMouth, to: leftMouth,
                amp: remoteAmp, freq: 2.8, phase: phase * 3.1 + 1.6,
                color: Color(red: 0.98, green: 0.69, blue: 0.58).opacity(0.72),
                lineWidth: 2.2 + CGFloat(effectiveRemoteLevel) * 2.4
            )

            // Two warm gouache illustrated callers holding phones to their ears.
            let scale = max(0.65, min(1.18, h / 250.0))
            drawCallerSilhouette(
                in: &ctx,
                center: CGPoint(x: w * 0.20, y: h * 0.66),
                scale: scale,
                facingRight: true,
                coatColor: Color(red: 0.77, green: 0.36, blue: 0.29),
                hairColor: Color(red: 0.18, green: 0.12, blue: 0.14),
                skinColor: Color(red: 0.95, green: 0.78, blue: 0.66),
                isSpeaking: effectiveLocalLevel > 0.08
            )
            drawCallerSilhouette(
                in: &ctx,
                center: CGPoint(x: w * 0.80, y: h * 0.66),
                scale: scale,
                facingRight: false,
                coatColor: Color(red: 0.31, green: 0.53, blue: 0.56),
                hairColor: Color(red: 0.25, green: 0.15, blue: 0.13),
                skinColor: Color(red: 0.88, green: 0.68, blue: 0.56),
                isSpeaking: effectiveRemoteLevel > 0.08
            )
        }
        .allowsHitTesting(false)
    }

    private func drawWaveRibbon(
        in ctx: inout GraphicsContext,
        from start: CGPoint,
        to end: CGPoint,
        amp: CGFloat,
        freq: Double,
        phase: Double,
        color: Color,
        lineWidth: CGFloat
    ) {
        var path = Path()
        let steps = 40
        for i in 0...steps {
            let t = Double(i) / Double(steps)
            let x = start.x + (end.x - start.x) * CGFloat(t)
            let baseArcY = start.y + (end.y - start.y) * CGFloat(t) - CGFloat(sin(t * .pi)) * 26.0
            let envelope = sin(t * .pi)
            let ripple = sin(t * .pi * freq * 2.0 - phase) * envelope
            let y = baseArcY + CGFloat(ripple) * amp
            if i == 0 {
                path.move(to: CGPoint(x: x, y: y))
            } else {
                path.addLine(to: CGPoint(x: x, y: y))
            }
        }
        ctx.stroke(
            path,
            with: .color(color),
            style: StrokeStyle(lineWidth: lineWidth, lineCap: .round, lineJoin: .round)
        )
    }

    private func drawCallerSilhouette(
        in ctx: inout GraphicsContext,
        center: CGPoint,
        scale: CGFloat,
        facingRight: Bool,
        coatColor: Color,
        hairColor: Color,
        skinColor: Color,
        isSpeaking: Bool
    ) {
        let dir: CGFloat = facingRight ? 1 : -1
        let s = scale

        if isSpeaking {
            let glowR = 38 * s
            ctx.fill(
                Path(
                    ellipseIn: CGRect(
                        x: center.x - glowR, y: center.y - 26 * s - glowR * 0.6,
                        width: glowR * 2, height: glowR * 2
                    )
                ),
                with: .radialGradient(
                    Gradient(colors: [Color(red: 1.0, green: 0.90, blue: 0.68).opacity(0.32), .clear]),
                    center: CGPoint(x: center.x, y: center.y - 16 * s),
                    startRadius: 6 * s,
                    endRadius: glowR
                )
            )
        }

        // Warm shoulders / sweater bust.
        let bodyRect = CGRect(x: center.x - 32 * s, y: center.y + 8 * s, width: 64 * s, height: 56 * s)
        ctx.fill(Path(roundedRect: bodyRect, cornerRadius: 24 * s), with: .color(coatColor))

        // Hair back volume.
        let hairBack = CGRect(x: center.x - 21 * s, y: center.y - 34 * s, width: 42 * s, height: 42 * s)
        ctx.fill(Path(ellipseIn: hairBack), with: .color(hairColor))

        // Head.
        let headRect = CGRect(x: center.x - 16 * s, y: center.y - 28 * s, width: 32 * s, height: 34 * s)
        ctx.fill(Path(ellipseIn: headRect), with: .color(skinColor))

        // Hair fringe.
        var bangs = Path()
        bangs.addArc(
            center: CGPoint(x: center.x - 2 * dir * s, y: center.y - 15 * s),
            radius: 17 * s,
            startAngle: .degrees(190),
            endAngle: .degrees(350),
            clockwise: false
        )
        bangs.closeSubpath()
        ctx.fill(bangs, with: .color(hairColor))

        // Arm & phone held cozy to the ear.
        var arm = Path()
        arm.move(to: CGPoint(x: center.x - 16 * dir * s, y: center.y + 24 * s))
        arm.addQuadCurve(
            to: CGPoint(x: center.x - 14 * dir * s, y: center.y - 6 * s),
            control: CGPoint(x: center.x - 29 * dir * s, y: center.y + 10 * s)
        )
        ctx.stroke(arm, with: .color(coatColor), style: StrokeStyle(lineWidth: 11 * s, lineCap: .round))

        let phoneRect = CGRect(
            x: center.x - 18 * dir * s - 4.5 * s,
            y: center.y - 17 * s,
            width: 9 * s,
            height: 20 * s
        )
        ctx.fill(
            Path(roundedRect: phoneRect, cornerRadius: 3 * s),
            with: .color(Color(red: 0.14, green: 0.13, blue: 0.17))
        )
        let handRect = CGRect(
            x: center.x - 15 * dir * s - 5 * s,
            y: center.y - 8 * s,
            width: 10 * s,
            height: 9 * s
        )
        ctx.fill(Path(ellipseIn: handRect), with: .color(skinColor))
    }

    private func shortName(_ name: String) -> String {
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty { return String(localized: "You") }
        return String(trimmed.split(separator: " ").first ?? Substring(trimmed))
    }

    private static func formatDuration(from start: Date, to now: Date) -> String {
        let elapsed = max(0, Int(now.timeIntervalSince(start)))
        let hours = elapsed / 3_600
        let minutes = (elapsed % 3_600) / 60
        let seconds = elapsed % 60
        if hours > 0 {
            return String(format: "%d:%02d:%02d", hours, minutes, seconds)
        }
        return String(format: "%02d:%02d", minutes, seconds)
    }
}
