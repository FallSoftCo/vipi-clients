import SwiftUI
import VipiCore

/// Zero-idle-CPU SwiftUI `Canvas` illustrating Vipi's real Mirror characters across the 4 beats
/// (Sun & Moon stretch, starry blanket & drifting lantern, lantern-door knock, panoramic horizon).
struct CharacterEtiquetteArtworkCanvas: View {
    let beat: CharacterEtiquetteWizardPolicy.WizardBeat
    let mood: CharacterEtiquetteWizardPolicy.SkyMood
    let wakeMinute: Int
    let sleepMinute: Int
    let holdsEnabled: Bool
    let urgentKnockEnabled: Bool
    let gentleChimes: Bool
    let selfIdentity: MirrorIdentityDescriptor
    let darkMode: Bool
    let knockPulse: Int
    let reduceMotion: Bool

    var body: some View {
        Canvas { context, size in
            drawSkyBackdrop(context: &context, size: size)
            switch beat {
            case .sunAndMoon:
                drawSunAndMoonScene(context: &context, size: size)
            case .quietHolds:
                drawQuietHoldsScene(context: &context, size: size)
            case .whoCanKnock:
                drawWhoCanKnockScene(context: &context, size: size)
            case .horizonPreview:
                drawHorizonPreviewScene(context: &context, size: size)
            }
        }
        .accessibilityHidden(true)
    }

    private func drawSkyBackdrop(context: inout GraphicsContext, size: CGSize) {
        let grad = Gradient(stops: [
            .init(color: MeSpaceColorMath.color(fromHex: mood.topHex), location: 0.0),
            .init(color: MeSpaceColorMath.color(fromHex: mood.midHex), location: 0.56),
            .init(color: MeSpaceColorMath.color(fromHex: mood.horizonHex), location: 1.0)
        ])
        context.fill(
            Path(CGRect(origin: .zero, size: size)),
            with: .linearGradient(grad, startPoint: .zero, endPoint: CGPoint(x: 0, y: size.height))
        )
        let starAlpha = mood.isNightDominant ? 0.85 : 0.35
        let stars: [(CGFloat, CGFloat, CGFloat)] = [
            (0.14, 0.16, 1.5), (0.28, 0.24, 1.2), (0.48, 0.12, 1.8),
            (0.68, 0.20, 1.3), (0.82, 0.14, 1.7), (0.90, 0.28, 1.2), (0.60, 0.31, 1.1)
        ]
        for (fx, fy, r) in stars {
            let p = CGRect(x: size.width * fx - r, y: size.height * fy - r, width: r * 2, height: r * 2)
            context.fill(Path(ellipseIn: p), with: .color(Color.white.opacity(starAlpha)))
        }
    }

    private func drawSunAndMoonScene(context: inout GraphicsContext, size: CGSize) {
        let wakeT = CGFloat(wakeMinute - 240) / 420.0
        let sleepT = CGFloat(sleepMinute - 1_140) / 270.0
        let sunCenter = CGPoint(x: size.width * 0.22, y: size.height * (0.46 - 0.14 * wakeT))
        let moonCenter = CGPoint(x: size.width * 0.76, y: size.height * (0.44 - 0.08 * sleepT))

        drawOrb(center: sunCenter, radius: 26, core: Color(red: 1.0, green: 0.86, blue: 0.45), context: &context)
        drawCrescentMoon(center: moonCenter, radius: 20, context: &context)
        drawArcTrack(size: size, context: &context)
        drawRollingGround(y: size.height * 0.78, hex: 0x3D4C52, size: size, context: &context)
        drawMirrorCharacter(
            identity: selfIdentity,
            centerX: size.width * 0.36,
            footY: size.height * 0.89,
            height: 144,
            viewAngle: .threeQuarterRight,
            context: &context
        )
        drawWarmCup(at: CGPoint(x: size.width * 0.50, y: size.height * 0.66), context: &context)
    }

    private func drawQuietHoldsScene(context: inout GraphicsContext, size: CGSize) {
        let houseRect = CGRect(x: size.width * 0.08, y: size.height * 0.34, width: size.width * 0.54, height: 142)
        context.fill(
            Path(roundedRect: houseRect, cornerRadius: 16),
            with: .color(MeSpaceColorMath.color(fromHex: 0x3A2E3F))
        )
        let windowRect = CGRect(x: houseRect.minX + 28, y: houseRect.minY + 20, width: 122, height: 92)
        context.fill(
            Path(roundedRect: windowRect, cornerRadius: 14),
            with: .color(Color(red: 0.99, green: 0.84, blue: 0.60).opacity(0.30))
        )
        drawMirrorCharacter(
            identity: selfIdentity,
            centerX: windowRect.midX,
            footY: windowRect.maxY + 18,
            height: 108,
            viewAngle: .threeQuarterRight,
            context: &context
        )
        // Cozy woven blanket
        let blanket = CGRect(x: windowRect.minX + 10, y: windowRect.midY + 14, width: 102, height: 30)
        context.fill(
            Path(roundedRect: blanket, cornerRadius: 10),
            with: .color(MeSpaceColorMath.color(fromHex: 0x873852).opacity(0.90))
        )
        drawRollingGround(y: size.height * 0.84, hex: 0x202133, size: size, context: &context)
        // Drifting paper lantern outside the window representing a held message
        let lanternX = holdsEnabled ? size.width * 0.78 : size.width * 0.64
        let lanternY = size.height * 0.42
        drawPaperLantern(
            center: CGPoint(x: lanternX, y: lanternY),
            glowOpacity: holdsEnabled ? 0.38 : 0.76,
            context: &context
        )
    }

    private func drawWhoCanKnockScene(context: inout GraphicsContext, size: CGSize) {
        drawRollingGround(y: size.height * 0.78, hex: 0x2F222E, size: size, context: &context)
        let door = CGRect(x: size.width * 0.44, y: size.height * 0.32, width: size.width * 0.12, height: 96)
        context.fill(
            Path(roundedRect: door, cornerRadius: 16),
            with: .color(MeSpaceColorMath.color(fromHex: 0xE8B986).opacity(0.26))
        )
        context.stroke(
            Path(roundedRect: door, cornerRadius: 16),
            with: .color(Color(red: 1.0, green: 0.88, blue: 0.65).opacity(0.6)),
            lineWidth: 2
        )
        drawPaperLantern(
            center: CGPoint(x: door.midX, y: door.minY - 12),
            glowOpacity: urgentKnockEnabled ? 0.82 : 0.42,
            context: &context
        )
        if gentleChimes || urgentKnockEnabled || (knockPulse > 0 && !reduceMotion) {
            let pulseBoost: CGFloat = (!reduceMotion && knockPulse > 0) ? CGFloat((knockPulse % 3) + 1) * 5.0 : 0.0
            let pulseOpacity: Double = (!reduceMotion && knockPulse > 0) ? 0.14 : 0.0
            for ring in 1...2 {
                let r = CGFloat(22 + ring * 18) + pulseBoost * CGFloat(ring) * 0.5
                let rect = CGRect(x: door.midX - r, y: door.minY - 12 - r, width: r * 2, height: r * 2)
                let ringAlpha = min(0.85, (0.32 + pulseOpacity) / Double(ring))
                context.stroke(
                    Path(ellipseIn: rect),
                    with: .color(Color(red: 1.0, green: 0.90, blue: 0.68).opacity(ringAlpha)),
                    lineWidth: 1.6
                )
            }
        }
        drawMirrorCharacter(
            identity: selfIdentity,
            centerX: size.width * 0.27,
            footY: size.height * 0.89,
            height: 132,
            viewAngle: .threeQuarterRight,
            context: &context
        )
        let ensemble = HorizonFlattenedWorldPainter.promenadeEnsemble(forSlot: 2)
        let friendIdentity = MirrorIdentityDescriptor(
            revision: 1, speciesId: ensemble.speciesId, parts: ensemble.parts
        )
        drawMirrorCharacter(
            identity: friendIdentity,
            centerX: size.width * 0.73,
            footY: size.height * 0.89,
            height: 126,
            viewAngle: .threeQuarterLeft,
            context: &context
        )
    }

    private func drawHorizonPreviewScene(context: inout GraphicsContext, size: CGSize) {
        let wakePt = CGPoint(x: size.width * 0.24, y: size.height * 0.38)
        let sleepPt = CGPoint(x: size.width * 0.76, y: size.height * 0.34)
        drawArcTrack(size: size, context: &context)
        drawOrb(center: wakePt, radius: 19, core: Color(red: 1.0, green: 0.84, blue: 0.44), context: &context)
        drawCrescentMoon(center: sleepPt, radius: 15, context: &context)
        drawRollingGround(y: size.height * 0.75, hex: 0x3F4654, size: size, context: &context)
        let home = CGRect(x: size.width * 0.58, y: size.height * 0.48, width: 78, height: 68)
        context.fill(
            Path(roundedRect: home, cornerRadius: 8),
            with: .color(MeSpaceColorMath.color(fromHex: 0x4A3844))
        )
        let win = CGRect(x: home.midX - 12, y: home.midY - 11, width: 24, height: 24)
        context.fill(
            Path(roundedRect: win, cornerRadius: 4),
            with: .color(Color(red: 1.0, green: 0.86, blue: 0.52).opacity(0.92))
        )
        drawMirrorCharacter(
            identity: selfIdentity,
            centerX: size.width * 0.36,
            footY: size.height * 0.89,
            height: 142,
            viewAngle: .threeQuarterRight,
            context: &context
        )
    }

    private func drawOrb(center: CGPoint, radius: CGFloat, core: Color, context: inout GraphicsContext) {
        let glowR = radius * 2.2
        context.fill(
            Path(ellipseIn: CGRect(x: center.x - glowR, y: center.y - glowR, width: glowR * 2, height: glowR * 2)),
            with: .radialGradient(
                Gradient(colors: [core.opacity(0.55), .clear]),
                center: center, startRadius: radius * 0.3, endRadius: glowR
            )
        )
        context.fill(
            Path(ellipseIn: CGRect(x: center.x - radius, y: center.y - radius, width: radius * 2, height: radius * 2)),
            with: .color(core)
        )
    }

    private func drawCrescentMoon(center: CGPoint, radius: CGFloat, context: inout GraphicsContext) {
        let glowR = radius * 2.0
        context.fill(
            Path(ellipseIn: CGRect(x: center.x - glowR, y: center.y - glowR, width: glowR * 2, height: glowR * 2)),
            with: .radialGradient(
                Gradient(colors: [Color(red: 0.96, green: 0.92, blue: 0.78).opacity(0.35), .clear]),
                center: center, startRadius: radius * 0.2, endRadius: glowR
            )
        )
        let moonRect = CGRect(x: center.x - radius, y: center.y - radius, width: radius * 2, height: radius * 2)
        context.fill(Path(ellipseIn: moonRect), with: .color(Color(red: 0.99, green: 0.95, blue: 0.82)))
        let cutout = CGRect(
            x: center.x - radius * 0.52,
            y: center.y - radius * 1.12,
            width: radius * 1.9,
            height: radius * 1.9
        )
        context.fill(Path(ellipseIn: cutout), with: .color(MeSpaceColorMath.color(fromHex: mood.topHex)))
    }

    private func drawArcTrack(size: CGSize, context: inout GraphicsContext) {
        var arc = Path()
        arc.move(to: CGPoint(x: size.width * 0.14, y: size.height * 0.66))
        arc.addQuadCurve(
            to: CGPoint(x: size.width * 0.86, y: size.height * 0.66),
            control: CGPoint(x: size.width * 0.50, y: size.height * 0.08)
        )
        context.stroke(
            arc,
            with: .color(Color.white.opacity(0.36)),
            style: StrokeStyle(lineWidth: 2, lineCap: .round, dash: [5, 6])
        )
    }

    private func drawRollingGround(y: CGFloat, hex: UInt32, size: CGSize, context: inout GraphicsContext) {
        var hill = Path()
        hill.move(to: CGPoint(x: 0, y: size.height))
        hill.addLine(to: CGPoint(x: 0, y: y))
        hill.addQuadCurve(
            to: CGPoint(x: size.width, y: y + 4),
            control: CGPoint(x: size.width * 0.48, y: y - 22)
        )
        hill.addLine(to: CGPoint(x: size.width, y: size.height))
        hill.closeSubpath()
        context.fill(hill, with: .color(MeSpaceColorMath.color(fromHex: hex)))
    }

    private func drawPaperLantern(center: CGPoint, glowOpacity: Double, context: inout GraphicsContext) {
        let glowR: CGFloat = 34
        context.fill(
            Path(ellipseIn: CGRect(x: center.x - glowR, y: center.y - glowR, width: glowR * 2, height: glowR * 2)),
            with: .radialGradient(
                Gradient(colors: [Color(red: 1.0, green: 0.78, blue: 0.36).opacity(glowOpacity), .clear]),
                center: center, startRadius: 4, endRadius: glowR
            )
        )
        let body = CGRect(x: center.x - 10, y: center.y - 14, width: 20, height: 28)
        context.fill(
            Path(roundedRect: body, cornerRadius: 9),
            with: .color(Color(red: 1.0, green: 0.87, blue: 0.56))
        )
    }

    private func drawWarmCup(at pt: CGPoint, context: inout GraphicsContext) {
        let cup = CGRect(x: pt.x - 7, y: pt.y - 6, width: 14, height: 12)
        context.fill(Path(roundedRect: cup, cornerRadius: 3), with: .color(Color(red: 0.99, green: 0.94, blue: 0.86)))
        var steam = Path()
        steam.move(to: CGPoint(x: pt.x - 2, y: pt.y - 10))
        steam.addQuadCurve(
            to: CGPoint(x: pt.x + 2, y: pt.y - 22),
            control: CGPoint(x: pt.x - 6, y: pt.y - 16)
        )
        context.stroke(
            steam, with: .color(Color.white.opacity(0.65)), style: StrokeStyle(lineWidth: 1.5, lineCap: .round)
        )
    }

    private func drawMirrorCharacter(
        identity: MirrorIdentityDescriptor,
        centerX: CGFloat,
        footY: CGFloat,
        height: CGFloat,
        viewAngle: MirrorViewAngle,
        context: inout GraphicsContext
    ) {
        let scene = HorizonRenderCache.shared.resolvePromenadeScene(
            identity: identity,
            appearance: darkMode ? .dark : .light,
            isWalking: false,
            quantizedMs: 0,
            reduceMotion: true,
            viewAngle: viewAngle
        )
        context.fill(
            Path(ellipseIn: CGRect(x: centerX - height * 0.28, y: footY - 4, width: height * 0.56, height: 8)),
            with: .color(Color.black.opacity(0.24))
        )
        if scene.valid {
            let vbW = max(1.0, CGFloat(scene.viewBoxWidth))
            let vbH = max(1.0, CGFloat(scene.viewBoxHeight))
            let visFrac = CGFloat((MirrorPolicy.fullBodyGroundY - 18.0) / Double(vbH))
            let sc = (height / visFrac) / vbH
            let groundOff = CGFloat(MirrorPolicy.fullBodyGroundY) * sc
            var charCtx = context
            charCtx.translateBy(x: centerX - vbW * sc * 0.5, y: footY - groundOff)
            charCtx.scaleBy(x: sc, y: sc)
            if scene.mirrorHorizontal {
                charCtx.translateBy(x: vbW, y: 0)
                charCtx.scaleBy(x: -1, y: 1)
            }
            for layer in scene.layers where layer.slot != "bg_shape" && layer.slot != "shadow_ground" {
                MirrorCompiledSceneCanvasView.drawLayer(layer, into: charCtx)
            }
        } else {
            let headR = height * 0.22
            let bodyRect = CGRect(x: centerX - headR, y: footY - height * 0.58, width: headR * 2, height: height * 0.44)
            context.fill(
                Path(roundedRect: bodyRect, cornerRadius: headR * 0.8),
                with: .color(Color(red: 0.94, green: 0.85, blue: 0.72)))
            let headRect = CGRect(
                x: centerX - headR, y: footY - height * 0.96, width: headR * 2, height: headR * 2
            )
            context.fill(Path(ellipseIn: headRect), with: .color(Color(red: 0.98, green: 0.88, blue: 0.78)))
        }
    }
}
