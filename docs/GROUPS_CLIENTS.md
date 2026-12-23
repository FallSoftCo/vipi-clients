# Groups native clients — current state

> **Status:** Wired and active in both iOS (`ios/Vipi/Groups/`) and Android
> (`android/app/src/main/java/co/fallsoft/vipi/groups/`) as of v1.1.2 RC10/RC11
> and v1.1.3. Backend protocol defaults in `deploy/env/features.env.example`
> enable `VIPI_GROUPS_ENABLED=true` and `VIPI_GROUPS_V2_ENABLED=true`. See
> [GROUPS_PROTOCOL.md](GROUPS_PROTOCOL.md),
> [GROUPS_CONTROL_RECOVERY_WIRE.md](GROUPS_CONTROL_RECOVERY_WIRE.md), and
> [GROUPS_OPERATION_RECOVERY_WIRE.md](GROUPS_OPERATION_RECOVERY_WIRE.md) for
> server contracts and recovery guarantees.

## Implemented native capabilities

- **Groups v1 (pairwise Signal, cap 16):** Separate group models, encrypted
  account-vault storage, contract HTTP adapter, pairwise Signal message fanout,
  authenticated roster history, control fanout/decryption/bootstrap, durable
  immutable member mutation plans, create/select/name/invite/admin/owner/remove/
  leave flows, and group mute delivery (`muteDeliveryQualified = true` on both
  `GroupsUpgrade.swift` and `GroupsModels.kt`).
- **Groups v2 (Sender Keys, default 250 / max 500):** Both platforms include
  Sender Key storage and quarantine (`GroupsV2SenderKeys+Quarantine.swift` /
  `GroupsV2SenderKeys.kt`, `GroupsV2BootstrapRecovery.kt`,
  `GroupsV2SkdmDistributor.kt`), broadcast codecs (`GroupsV2BroadcastCodec.*`),
  coordinators (`GroupsV2Coordinator.*`), invite links and join-request
  approvals (`GroupInviteLink*`), Group Info v2 sections (`GroupInfoV2Sections.swift`
  / `GroupV2InfoSections.kt`), and large-room guards (`GroupsV2LargeRoomGuard.kt`).
- **Durable operation recovery:** Both platforms wire
  `POST /v1/groups/{id}/operations/{request}/cancel` via
  `GroupsOperationRecovery.swift` / `GroupsAPI.swift` (iOS) and
  `GroupsRecoveryCoordinator.kt` / `GroupsAPI.kt` (Android), preserving
  immutable pending journals until an admitted receipt is recorded or a
  cancelled operation is explicitly reviewed.
- **Immersion & collaboration:** Conversation rows attribute the sender and
  reuse the existing immersion renderer with stable
  `group:<group UUID>:<logical UUID>` IDs, original text, audio/reading owners,
  and `VipiCollab` cards inside group threads (`GroupConversationCollab.swift`,
  `GroupConversationQoL.kt`).

## Core security invariants

A relay snapshot never authorizes a recipient on its own. Creator-only genesis
is seeded from local create intent, and membership changes require pinned
Signal identity continuity, valid single-step deltas, and atomic control
admission where applicable. Fresh sends freeze on roster mismatch or pending
mutation; unknown/changed identities hold immutable ciphertext until explicit
encryption review. Recovery admission and quarantined controls remain bounded
per account and per group without silent eviction. Blocking leaves shared
groups for the blocker with ownership transfer semantics.

The relay still observes names, rosters, roles, invitations, and routing
metadata; this is not Signal Private Groups or MLS metadata privacy.

## Remaining qualification & follow-up gates

- **Returning-member control-chain recovery:** Providing clear verified recovery
  when an unavailable member returns after missing an original author's control
  chain (no silent trust of newer server rosters).
- **Large-room & multi-hour soak:** End-to-end physical-device cross-platform
  soak testing across larger Groups v2 rooms (offline catch-up, SKDM rotation,
  push coalescing, reconnect storms, and history paging performance).
- **Ongoing UX/a11y/locale checks:** Large Dynamic Type, VoiceOver/TalkBack,
  RTL, full 14-locale string coverage, and narrow/compact screen layouts.
