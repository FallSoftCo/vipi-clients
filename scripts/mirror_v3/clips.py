"""Articulated full-body animation clips for Mirror v3."""

from __future__ import annotations

from typing import Any


def _kf(t: int, v: float, e: str = "easeInOutSine") -> dict[str, Any]:
    return {"easing": e, "timeMs": t, "value": v}


def _track(bone: str, prop: str, kfs: list[dict[str, Any]]) -> dict[str, Any]:
    return {"boneId": bone, "keyframes": kfs, "property": prop}


def _slot_track(channel: str, kfs: list[tuple[int, str | None]]) -> dict[str, Any]:
    return {
        "channel": channel,
        "keyframes": [{"partId": pid, "timeMs": t} for t, pid in kfs],
    }


def _clip(
    clip_id: str,
    duration_ms: int,
    bone_tracks: list[dict[str, Any]],
    slot_overrides: list[dict[str, Any]] | None = None,
    layer: int = 1,
    priority: int = 10,
    blend_mode: str = "override",
    playback_mode: str = "loop",
    static_hero_ms: int = 0,
    use_phase_offset: bool = False,
) -> dict[str, Any]:
    return {
        "blendMode": blend_mode,
        "boneTracks": bone_tracks,
        "clipId": clip_id,
        "durationMs": duration_ms,
        "layer": layer,
        "playbackMode": playback_mode,
        "priority": priority,
        "slotOverrides": slot_overrides or [],
        "staticHeroMs": static_hero_ms,
        "suppressWhenReducedMotion": False,
        "usePhaseOffset": use_phase_offset,
    }


def build_all_clips() -> list[dict[str, Any]]:
    return [
        # 1. Idle gentle full-body breathe + blink + ear flick + tail sway
        _clip(
            "idle_alive",
            4000,
            [
                _track("torso", "ty", [_kf(0, 0), _kf(2000, -2.2), _kf(4000, 0)]),
                _track("hips", "ty", [_kf(0, 0), _kf(2000, -0.8), _kf(4000, 0)]),
                _track("head", "rotationDeg", [_kf(0, -1.0), _kf(2000, 1.4), _kf(4000, -1.0)]),
                _track("arm_l", "rotationDeg", [_kf(0, 1.0), _kf(2000, -2.0), _kf(4000, 1.0)]),
                _track("arm_r", "rotationDeg", [_kf(0, -1.0), _kf(2000, 2.0), _kf(4000, -1.0)]),
                _track("ear_l", "rotationDeg", [_kf(0, 0), _kf(1400, 0), _kf(1560, -6.5, "springSoft"), _kf(1760, 0), _kf(4000, 0)]),
                _track("tail", "rotationDeg", [_kf(0, -5.0), _kf(2000, 7.0), _kf(4000, -5.0)]),
            ],
            [_slot_track("eyeState", [(0, None), (2600, "eyes_blink_line"), (2780, None)])],
            layer=0,
            priority=0,
            blend_mode="additive",
            use_phase_offset=True,
        ),
        # 2. Full-body walking stroll — HYBRID pre-baked 8-frame 3/4 RIGHT stride cycle + counter-phase arm swing + scarf/tail follow-through!
        _clip(
            "walking_stroll",
            1000,
            [
                _track("hips", "ty", [
                    _kf(0, -1.2), _kf(125, 2.6), _kf(250, -0.4), _kf(375, -2.6),
                    _kf(500, -1.2), _kf(625, 2.6), _kf(750, -0.4), _kf(875, -2.6),
                    _kf(1000, -1.2),
                ]),
                _track("torso", "rotationDeg", [_kf(0, 2.0), _kf(250, 0.2), _kf(500, -2.0), _kf(750, -0.2), _kf(1000, 2.0)]),
                _track("head", "ty", [
                    _kf(0, -0.8), _kf(125, 1.8), _kf(250, -0.2), _kf(375, -1.6),
                    _kf(500, -0.8), _kf(625, 1.8), _kf(750, -0.2), _kf(875, -1.6),
                    _kf(1000, -0.8),
                ]),
                _track("head", "rotationDeg", [_kf(0, -1.4), _kf(500, 1.6), _kf(1000, -1.4)]),
                _track("arm_l", "rotationDeg", [_kf(0, -16.0), _kf(250, 0.0), _kf(500, 15.0), _kf(750, 0.0), _kf(1000, -16.0)]),
                _track("arm_r", "rotationDeg", [_kf(0, 14.0), _kf(250, 0.0), _kf(500, -14.0), _kf(750, 0.0), _kf(1000, 14.0)]),
                _track("ear_l", "rotationDeg", [_kf(0, 3.8), _kf(250, -2.8), _kf(500, 4.0), _kf(750, -3.2), _kf(1000, 3.8)]),
                _track("ear_r", "rotationDeg", [_kf(0, -3.8), _kf(250, 2.8), _kf(500, -4.0), _kf(750, 3.2), _kf(1000, -3.8)]),
                _track("tail", "rotationDeg", [_kf(0, -9.0), _kf(250, 2.0), _kf(500, 10.0), _kf(750, -2.0), _kf(1000, -9.0)]),
                _track("scarf", "rotationDeg", [_kf(0, 3.2), _kf(180, -3.8), _kf(500, 3.5), _kf(680, -3.8), _kf(1000, 3.2)]),
            ],
            [
                _slot_track("leg_l", [(0, "none")]),
                _slot_track("leg_r", [(0, "none")]),
                _slot_track("foot_l", [(0, "none")]),
                _slot_track("foot_r", [(0, "none")]),
                _slot_track("bottoms", [(0, "none")]),
                _slot_track("shoes", [(0, "none")]),
                _slot_track("pose_legs", [
                    (0, "pose_stride_0"),
                    (125, "pose_stride_1"),
                    (250, "pose_stride_2"),
                    (375, "pose_stride_3"),
                    (500, "pose_stride_4"),
                    (625, "pose_stride_5"),
                    (750, "pose_stride_6"),
                    (875, "pose_stride_7"),
                ]),
            ],
            static_hero_ms=0,
        ),
        # 3. Wave hi! — 5-frame pre-baked perspective-reconciled raised waving arm (ZERO deformation!)
        _clip(
            "wave_hi",
            1250,
            [
                _track("head", "rotationDeg", [_kf(0, 1.5), _kf(250, 4.5), _kf(500, 2.0), _kf(750, 4.8), _kf(1000, 1.8), _kf(1250, 1.5)]),
                _track("ear_r", "rotationDeg", [_kf(0, 0), _kf(250, -5.0), _kf(750, -5.0), _kf(1250, 0)]),
                _track("arm_l", "rotationDeg", [_kf(0, 2.5), _kf(625, 6.0), _kf(1250, 2.5)]),
                _track("tail", "rotationDeg", [_kf(0, -6), _kf(310, 10), _kf(625, -6), _kf(940, 10), _kf(1250, -6)]),
            ],
            [
                _slot_track("eyeState", [(0, "expr_eyes_joyful_smile")]),
                _slot_track("browState", [(0, "expr_brows_joyful_smile")]),
                _slot_track("arm_r", [(0, "none")]),
                _slot_track("hand_r", [(0, "none")]),
                _slot_track("prop_hand", [(0, "none")]),
                _slot_track("pose_arms", [
                    (0, "pose_wave_0"),
                    (250, "pose_wave_1"),
                    (500, "pose_wave_2"),
                    (750, "pose_wave_3"),
                    (1000, "pose_wave_4"),
                ]),
            ],
            static_hero_ms=250,
        ),
        # 4. Sip coffee — 4-frame pre-baked folded elbow lifting warm ceramic mug with rising steam!
        _clip(
            "sip_coffee",
            2800,
            [
                _track("torso", "ty", [_kf(0, 0), _kf(1400, -1.6), _kf(2800, 0)]),
                _track("head", "rotationDeg", [_kf(0, 0), _kf(700, -2.5), _kf(1400, -5.2), _kf(2100, -2.0), _kf(2800, 0)]),
                _track("tail", "rotationDeg", [_kf(0, -3), _kf(1400, 5), _kf(2800, -3)]),
            ],
            [
                _slot_track("eyeState", [(0, "expr_eyes_calm_warm"), (1200, "expr_eyes_sleepy_cozy"), (2150, "expr_eyes_joyful_smile")]),
                _slot_track("arm_r", [(0, "none")]),
                _slot_track("hand_r", [(0, "none")]),
                _slot_track("prop_hand", [(0, "none")]),
                _slot_track("pose_arms", [(0, "pose_sip_0"), (700, "pose_sip_1"), (1400, "pose_sip_2"), (2100, "pose_sip_3")]),
            ],
            static_hero_ms=1400,
        ),
        # 5. Reading book — 4-frame pre-baked both arms cradling book + page flutter + eye scan!
        _clip(
            "reading_book",
            3200,
            [
                _track("torso", "ty", [_kf(0, 0), _kf(1600, -1.2), _kf(3200, 0)]),
                _track("head", "rotationDeg", [_kf(0, -2.8), _kf(800, 0.5), _kf(1600, 2.8), _kf(2400, 0.0), _kf(3200, -2.8)]),
                _track("head", "ty", [_kf(0, 1.5), _kf(1600, 2.5), _kf(3200, 1.5)]),
                _track("ear_l", "rotationDeg", [_kf(0, -2.5), _kf(800, 3.0), _kf(1600, -1.0), _kf(3200, -2.5)]),
            ],
            [
                _slot_track("eyeState", [(0, "expr_eyes_focused_reading")]),
                _slot_track("arm_l", [(0, "none")]),
                _slot_track("arm_r", [(0, "none")]),
                _slot_track("hand_l", [(0, "none")]),
                _slot_track("hand_r", [(0, "none")]),
                _slot_track("prop_hand", [(0, "none")]),
                _slot_track("pose_arms", [(0, "pose_read_0"), (800, "pose_read_1"), (1600, "pose_read_2"), (2400, "pose_read_3")]),
            ],
            static_hero_ms=800,
        ),
        # 6. Listening to music
        _clip(
            "listening_music",
            1200,
            [
                _track("hips", "ty", [_kf(0, 0), _kf(300, 3.0), _kf(600, 0), _kf(900, 3.0), _kf(1200, 0)]),
                _track("head", "rotationDeg", [_kf(0, -7.0), _kf(600, 7.0), _kf(1200, -7.0)]),
                _track("arm_l", "rotationDeg", [_kf(0, 8.0), _kf(600, -8.0), _kf(1200, 8.0)]),
                _track("arm_r", "rotationDeg", [_kf(0, -18.0), _kf(600, 4.0), _kf(1200, -18.0)]),
                _track("ear_l", "rotationDeg", [_kf(0, 5.0), _kf(600, -5.0), _kf(1200, 5.0)]),
                _track("ear_r", "rotationDeg", [_kf(0, -5.0), _kf(600, 5.0), _kf(1200, -5.0)]),
                _track("tail", "rotationDeg", [_kf(0, -9.0), _kf(600, 9.0), _kf(1200, -9.0)]),
            ],
            [_slot_track("eyeState", [(0, "eyes_happy_arc")])],
            static_hero_ms=300,
        ),
        # 7. Stargaze
        _clip(
            "stargaze",
            3600,
            [
                _track("torso", "ty", [_kf(0, 0), _kf(1800, -2.0), _kf(3600, 0)]),
                _track("head", "ty", [_kf(0, -2.0), _kf(1800, -4.0), _kf(3600, -2.0)]),
                _track("head", "rotationDeg", [_kf(0, -4.0), _kf(1800, 4.0), _kf(3600, -4.0)]),
                _track("arm_l", "rotationDeg", [_kf(0, 10.0), _kf(1800, 16.0), _kf(3600, 10.0)]),
                _track("arm_r", "rotationDeg", [_kf(0, -10.0), _kf(1800, -16.0), _kf(3600, -10.0)]),
                _track("tail", "rotationDeg", [_kf(0, -6.0), _kf(1800, 6.0), _kf(3600, -6.0)]),
            ],
            [_slot_track("eyeState", [(0, "eyes_dreamy")])],
            static_hero_ms=1200,
        ),
        # 8. Celebrate jump! — FRONT-view joyful jump with pre-baked front-facing legs & shoes!
        _clip(
            "celebrate",
            900,
            [
                _track("hips", "ty", [_kf(0, 2.0), _kf(260, -14.0, "springSoft"), _kf(560, 1.5), _kf(900, 2.0)]),
                _track("hips", "scaleY", [_kf(0, 0.96), _kf(260, 1.04, "springSoft"), _kf(560, 0.97), _kf(900, 1.0)]),
                _track("arm_l", "rotationDeg", [_kf(0, 20.0), _kf(260, 128.0, "springSoft"), _kf(600, 110.0), _kf(900, 20.0)]),
                _track("arm_r", "rotationDeg", [_kf(0, -20.0), _kf(260, -128.0, "springSoft"), _kf(600, -110.0), _kf(900, -20.0)]),
                _track("head", "rotationDeg", [_kf(0, -3.0), _kf(260, 5.0, "springSoft"), _kf(900, -3.0)]),
                _track("tail", "rotationDeg", [_kf(0, -14.0), _kf(225, 16.0), _kf(450, -14.0), _kf(675, 16.0), _kf(900, -14.0)]),
            ],
            [
                _slot_track("eyeState", [(0, "eyes_happy_arc")]),
                _slot_track("leg_l", [(0, "none")]),
                _slot_track("leg_r", [(0, "none")]),
                _slot_track("foot_l", [(0, "none")]),
                _slot_track("foot_r", [(0, "none")]),
                _slot_track("bottoms", [(0, "none")]),
                _slot_track("shoes", [(0, "none")]),
                _slot_track("pose_legs", [(0, "pose_celebrate_legs")]),
            ],
            static_hero_ms=260,
        ),
        # 9. Idle breathe (4-phase alias/upgrade alongside idle_alive)
        _clip(
            "idle_breathe",
            4000,
            [
                _track("torso", "ty", [_kf(0, 0), _kf(1000, -1.6), _kf(2000, -2.6), _kf(3000, -1.0), _kf(4000, 0)]),
                _track("hips", "ty", [_kf(0, 0), _kf(2000, -0.8), _kf(4000, 0)]),
                _track("head", "rotationDeg", [_kf(0, -1.2), _kf(2000, 1.4), _kf(4000, -1.2)]),
                _track("ear_l", "rotationDeg", [_kf(0, 0), _kf(1000, -4.5, "springSoft"), _kf(1600, 0), _kf(4000, 0)]),
                _track("tail", "rotationDeg", [_kf(0, -6.0), _kf(2000, 7.5), _kf(4000, -6.0)]),
            ],
            [_slot_track("eyeState", [(0, "expr_eyes_calm_warm"), (2000, "eyes_blink_line"), (2400, "expr_eyes_calm_warm")])],
            layer=0,
            priority=0,
            blend_mode="additive",
            use_phase_offset=True,
        ),
        # 10. Happy hop! — 5-frame squash -> launch -> apex -> descend -> landing settle!
        _clip(
            "happy_hop",
            1000,
            [
                _track("hips", "ty", [_kf(0, 3.6), _kf(200, -8.5, "springSoft"), _kf(450, -16.5, "springSoft"), _kf(700, -6.0), _kf(900, 2.2), _kf(1000, 3.6)]),
                _track("hips", "scaleY", [_kf(0, 0.93), _kf(200, 1.05, "springSoft"), _kf(450, 1.02), _kf(700, 1.03), _kf(900, 0.95), _kf(1000, 0.93)]),
                _track("arm_l", "rotationDeg", [_kf(0, 14.0), _kf(200, 96.0), _kf(450, 132.0, "springSoft"), _kf(700, 82.0), _kf(1000, 14.0)]),
                _track("arm_r", "rotationDeg", [_kf(0, -14.0), _kf(200, -96.0), _kf(450, -132.0, "springSoft"), _kf(700, -82.0), _kf(1000, -14.0)]),
                _track("ear_l", "rotationDeg", [_kf(0, 6.0), _kf(200, -8.0), _kf(450, -10.0), _kf(900, 8.0), _kf(1000, 6.0)]),
                _track("ear_r", "rotationDeg", [_kf(0, -6.0), _kf(200, 8.0), _kf(450, 10.0), _kf(900, -8.0), _kf(1000, -6.0)]),
            ],
            [
                _slot_track("eyeState", [(0, "expr_eyes_joyful_smile"), (380, "expr_eyes_laughing_crinkle"), (760, "expr_eyes_joyful_smile")]),
                _slot_track("mouthState", [(0, "expr_mouth_joyful_smile"), (380, "expr_mouth_laughing_crinkle"), (760, "expr_mouth_joyful_smile")]),
                _slot_track("leg_l", [(0, "none")]),
                _slot_track("leg_r", [(0, "none")]),
                _slot_track("foot_l", [(0, "none")]),
                _slot_track("foot_r", [(0, "none")]),
                _slot_track("bottoms", [(0, "none")]),
                _slot_track("shoes", [(0, "none")]),
                _slot_track("pose_legs", [(0, "pose_celebrate_legs")]),
            ],
            static_hero_ms=450,
        ),
    ]
