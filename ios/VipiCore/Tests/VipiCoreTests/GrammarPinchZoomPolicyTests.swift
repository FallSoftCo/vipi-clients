import Foundation
import Testing
@testable import VipiCore

@Suite("GrammarPinchZoomPolicy")
struct GrammarPinchZoomPolicyTests {
    @Test("Resting 0x deadzone ignores minor pinch and pinch-in")
    func restingDeadzone() {
        for sample in [0.5, 0.82, 0.99, 1.0, 1.04, 1.14, 1.1499] {
            #expect(
                GrammarPinchZoomPolicy.evaluateTransition(
                    from: .resting,
                    currentLevel: .resting,
                    magnification: sample,
                    isAvailable: true
                ) == nil
            )
            #expect(
                GrammarPinchZoomPolicy.resolveTarget(
                    current: .resting,
                    magnification: sample,
                    isAvailable: true
                ) == .resting
            )
        }
    }

    @Test("Resting 0x expands to 1x at 1.15 and jumps directly to 2x at 1.55")
    func restingExpansions() {
        #expect(
            GrammarPinchZoomPolicy.resolveTarget(
                current: .resting,
                magnification: 1.15,
                isAvailable: true
            ) == .inlineGloss
        )
        #expect(
            GrammarPinchZoomPolicy.resolveTarget(
                current: .resting,
                magnification: 1.5499,
                isAvailable: true
            ) == .inlineGloss
        )
        #expect(
            GrammarPinchZoomPolicy.resolveTarget(
                current: .resting,
                magnification: 1.55,
                isAvailable: true
            ) == .fullSheet
        )
        #expect(
            GrammarPinchZoomPolicy.resolveTarget(
                current: .resting,
                magnification: 2.4,
                isAvailable: true
            ) == .fullSheet
        )
    }

    @Test("Continuous deep pinch from 0x steps cleanly 0x -> 1x -> 2x with hysteresis")
    func continuousDeepPinchAndHysteresis() {
        let first = GrammarPinchZoomPolicy.evaluateTransition(
            from: .resting,
            currentLevel: .resting,
            magnification: 1.20,
            isAvailable: true
        )
        #expect(first == .inlineGloss)

        // Hovering slightly below 1.15 does not flicker back to 0x.
        #expect(
            GrammarPinchZoomPolicy.evaluateTransition(
                from: .resting,
                currentLevel: .inlineGloss,
                magnification: 1.10,
                isAvailable: true
            ) == nil
        )
        #expect(
            GrammarPinchZoomPolicy.evaluateTransition(
                from: .resting,
                currentLevel: .inlineGloss,
                magnification: 0.86,
                isAvailable: true
            ) == nil
        )
        // Continuing past 1.55 promotes directly to 2x in the same gesture.
        #expect(
            GrammarPinchZoomPolicy.evaluateTransition(
                from: .resting,
                currentLevel: .inlineGloss,
                magnification: 1.55,
                isAvailable: true
            ) == .fullSheet
        )
        // Reversing deeply past 0.85 collapses back to 0x.
        #expect(
            GrammarPinchZoomPolicy.evaluateTransition(
                from: .resting,
                currentLevel: .inlineGloss,
                magnification: 0.85,
                isAvailable: true
            ) == .resting
        )
        // Once at 2x in a resting-origin gesture, staying near 1.55 does not re-trigger.
        #expect(
            GrammarPinchZoomPolicy.evaluateTransition(
                from: .resting,
                currentLevel: .fullSheet,
                magnification: 1.40,
                isAvailable: true
            ) == nil
        )
    }

    @Test("Inline 1x deadzone, promote to 2x at 1.25, collapse to 0x at 0.85")
    func inlineTransitions() {
        for sample in [0.851, 0.90, 1.0, 1.15, 1.2499] {
            #expect(
                GrammarPinchZoomPolicy.evaluateTransition(
                    from: .inlineGloss,
                    currentLevel: .inlineGloss,
                    magnification: sample,
                    isAvailable: true
                ) == nil
            )
        }
        #expect(
            GrammarPinchZoomPolicy.resolveTarget(
                current: .inlineGloss,
                magnification: 1.25,
                isAvailable: true
            ) == .fullSheet
        )
        #expect(
            GrammarPinchZoomPolicy.resolveTarget(
                current: .inlineGloss,
                magnification: 0.85,
                isAvailable: true
            ) == .resting
        )
        #expect(
            GrammarPinchZoomPolicy.resolveTarget(
                current: .inlineGloss,
                magnification: 0.60,
                isAvailable: true
            ) == .resting
        )
    }

    @Test("Full sheet 2x deadzone and shrink to 1x at 0.82")
    func fullSheetTransitions() {
        for sample in [0.821, 0.90, 1.0, 1.25, 2.0] {
            #expect(
                GrammarPinchZoomPolicy.evaluateTransition(
                    from: .fullSheet,
                    currentLevel: .fullSheet,
                    magnification: sample,
                    isAvailable: true
                ) == nil
            )
        }
        #expect(
            GrammarPinchZoomPolicy.resolveTarget(
                current: .fullSheet,
                magnification: 0.82,
                isAvailable: true
            ) == .inlineGloss
        )
        #expect(
            GrammarPinchZoomPolicy.resolveTarget(
                current: .fullSheet,
                magnification: 0.50,
                isAvailable: true
            ) == .inlineGloss
        )
    }

    @Test("Unavailable grammar blocks expansion but always allows collapse")
    func unavailableBehavior() {
        #expect(
            GrammarPinchZoomPolicy.resolveTarget(
                current: .resting,
                magnification: 1.80,
                isAvailable: false
            ) == .resting
        )
        #expect(
            GrammarPinchZoomPolicy.resolveTarget(
                current: .inlineGloss,
                magnification: 1.40,
                isAvailable: false
            ) == .inlineGloss
        )
        #expect(
            GrammarPinchZoomPolicy.resolveTarget(
                current: .inlineGloss,
                magnification: 0.85,
                isAvailable: false
            ) == .resting
        )
        #expect(
            GrammarPinchZoomPolicy.resolveTarget(
                current: .fullSheet,
                magnification: 0.82,
                isAvailable: false
            ) == .inlineGloss
        )
    }

    @Test("Non-finite and non-positive magnifications are ignored safely")
    func invalidMagnifications() {
        for invalid in [Double.nan, .infinity, -.infinity, 0.0, -1.5] {
            #expect(
                GrammarPinchZoomPolicy.evaluateTransition(
                    from: .resting,
                    currentLevel: .resting,
                    magnification: invalid,
                    isAvailable: true
                ) == nil
            )
            #expect(
                GrammarPinchZoomPolicy.evaluateTransition(
                    from: .inlineGloss,
                    currentLevel: .inlineGloss,
                    magnification: invalid,
                    isAvailable: true
                ) == nil
            )
            #expect(
                GrammarPinchZoomPolicy.evaluateTransition(
                    from: .fullSheet,
                    currentLevel: .fullSheet,
                    magnification: invalid,
                    isAvailable: true
                ) == nil
            )
            #expect(
                GrammarPinchZoomPolicy.previewScale(
                    for: invalid,
                    current: .resting,
                    reduceMotion: false
                ) == 1.0
            )
        }
    }

    @Test("Preview scale clamps cleanly and honors reduceMotion")
    func previewScaleBehavior() {
        // Reduce motion always holds scale strictly at 1.0.
        for level in [GrammarZoomLevel.resting, .inlineGloss, .fullSheet] {
            for mag in [0.5, 1.0, 1.3, 2.5] {
                #expect(
                    GrammarPinchZoomPolicy.previewScale(
                        for: mag,
                        current: level,
                        reduceMotion: true
                    ) == 1.0
                )
            }
        }

        // Resting bubble only scales up gently within 1.0...1.06.
        #expect(GrammarPinchZoomPolicy.previewScale(for: 0.6, current: .resting, reduceMotion: false) == 1.0)
        #expect(GrammarPinchZoomPolicy.previewScale(for: 1.0, current: .resting, reduceMotion: false) == 1.0)
        let restingMid = GrammarPinchZoomPolicy.previewScale(for: 1.15, current: .resting, reduceMotion: false)
        #expect(restingMid > 1.0 && restingMid < GrammarPinchZoomPolicy.restingMaxPreviewScale)
        #expect(
            GrammarPinchZoomPolicy.previewScale(for: 3.0, current: .resting, reduceMotion: false)
                == GrammarPinchZoomPolicy.restingMaxPreviewScale
        )

        // Inline 1x scales within 0.95...1.05.
        #expect(
            GrammarPinchZoomPolicy.previewScale(for: 0.4, current: .inlineGloss, reduceMotion: false)
                == GrammarPinchZoomPolicy.inlineMinPreviewScale
        )
        #expect(
            GrammarPinchZoomPolicy.previewScale(for: 2.5, current: .inlineGloss, reduceMotion: false)
                == GrammarPinchZoomPolicy.inlineMaxPreviewScale
        )

        // Full sheet 2x only scales down within 0.92...1.0.
        #expect(GrammarPinchZoomPolicy.previewScale(for: 1.8, current: .fullSheet, reduceMotion: false) == 1.0)
        #expect(
            GrammarPinchZoomPolicy.previewScale(for: 0.2, current: .fullSheet, reduceMotion: false)
                == GrammarPinchZoomPolicy.fullMinPreviewScale
        )
    }
}
