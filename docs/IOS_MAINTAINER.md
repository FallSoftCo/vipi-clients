# Maintaining and Releasing Vipi for iOS

Use this guide on macOS with Xcode to build, test, and package the native iOS
client (`ios/`). See [MAINTAINERS](../MAINTAINERS) for the 14-subsystem layout
and [CLIENT_SOURCE.md](../CLIENT_SOURCE.md) for pinned dependency hashes.

## Set up a development checkout

Vipi uses Swift 6 (`SWIFT_STRICT_CONCURRENCY = complete`), Xcode 26+, iOS/iPadOS
18.0 deployment target, XcodeGen 2.46+, and CocoaPods 1.17+. Use
`xcode-select -p`, `xcodebuild -version`, `swift --version`, `xcodegen --version`,
and `pod --version` to verify your toolchain.

From the repository root, check `df -h .` and `git status --short`. Keep source, DerivedData, the package cache, archives and results on disk with room for staging as well as final products. The two libsignal libraries alone occupy about 446 MB. Use two compiler jobs on the shared Mac. Treat a full disk as a recoverable disk-space issue. Inventory prior signed exports, active builds and retained test evidence before moving any generated output.

```zsh
export PATH="/opt/homebrew/bin:$PATH"
python3 ios/prepare-libsignal.py
zsh scripts/prepare-ios-project.sh
open ios/Vipi.xcworkspace
```

On a fresh checkout with missing pinned inputs, `python3 ios/prepare-libsignal.py --fetch` obtains and authenticates the existing public libsignal release. Then run preparation again. A hash or Git revision mismatch needs inspection before replacement. The preparation step verifies the shared reading data, generates the `.xcodeproj` from `ios/project.yml`, installs Pods using `--deployment` and copies the committed Swift package resolution into the workspace. Keep `ios/Podfile.lock`, `ios/Package.resolved` and the tracked Android `speech/espeak-ng-699e7969` asset tree. The Apple build verifies and packages shared speech data from that tree. The generated Pods workspace supplies the device ML Kit dependencies. To change a build setting, entitlement, test scheme or target membership, edit the source declaration and regenerate. Check the generated files before staging a commit. [Dependency hashes, notices and rebuild recipes](../ios/BUILDING.md) · [Project declaration](../ios/project.yml)

## Find the code and its regression tests

| Change | Start here | Verify before merge |
| --- | --- | --- |
| Cold start, tutorial, provider sign-in and recovery | `ios/Vipi/App/{VipiApp,OnboardingView,ConnectedChatRoot}.swift` and `ios/Vipi/Auth/AuthenticationManager.swift`. WorkOS OAuth returns through `co.fallsoft.vipi://auth/callback`. | Run `SignInProviderTests`, `IdentityLinkCoordinatorTests`, `ChatReauthenticationTests`, and `ImmersionTutorialTests`. |
| Inbox, direct/group navigation and one-row toolbar | `ios/Vipi/App/HomeView.swift`, `ios/Vipi/Chat/FriendConversationView.swift`, `ios/Vipi/Groups/GroupConversationView.swift`, and `ios/Vipi/Chat/ChatSession.swift`. | `ConversationStreakUITests`, `ChatConversationTests`, `ChatRecoveryTests`, and `IncrementalConversationTests`. |
| Encrypted sends, receipts, group membership, replies and reactions | `ios/Vipi/Chat/{MessageVault,MessageJournal}.swift`, `ios/Vipi/Crypto/DurableSignalStore.swift`, `ios/Vipi/Groups/{GroupsSession,GroupsMutation}.swift`, `ios/Vipi/Chat/MessageActionDraft.swift`. | `DurableMessagingTests`, `GroupsMembershipTests`, `GroupsRoutingTests`, `MessageActionTests`, then the paired native journey. [Wire contract](CHAT_FEATURES_RELAY.md) · [Group recovery](GROUPS_OPERATION_RECOVERY_WIRE.md) |
| Direct media and contact avatars | `ios/Vipi/Media/{AttachmentRepository,NativeMediaPicker,InlineVoiceComposer,PrivateProfileAvatar}.swift`, `ios/Vipi/Crypto/MediaCryptography.swift`. | `MediaOutboxTests`, `MediaAttachmentTests`, `PrivateProfileAvatarTests`. Photo, video, and voice composition is supported in **direct** chat. |
| Immersion, practice-language selection, romanization and local speech | `ios/Vipi/Immersion/ConversationImmersion.swift`, `StableImmersionText.swift`, `ios/Vipi/Speech/{LocalSpeechPair,BundledSpeech}.swift`, `ios/VipiCore/`, and `data/{readings,tutorial}/`. | `swift test --package-path ios/VipiCore --jobs 2`, `SentenceReadingsTests`, `LanguagePreparationTests`, `SpeechWordTimingTests`, `ChatAutoplayTests`. [Capability inventory](LOCAL_LANGUAGE_SUPPORT.md) |
| Notifications, privacy and destructive user actions | `ios/Vipi/Notifications/{PushNotifications,NotificationAccess}.swift`, `ios/VipiNotificationService/NotificationService.swift`, `ios/Vipi/Chat/HumanReport.swift`, `ios/Vipi/Auth/AccountDeletionView.swift`. | `NotificationEnvelopeTests`, `PushInboxHintTests`, `NotificationNavigationTests`, `HumanReportTests`, `AccountDeletionTests`. |

All debug-only UI harnesses live under `ios/Vipi/DebugQualification/` and begin
with `#if DEBUG` (enforced by `scripts/check-ios-structure.py`), so zero
qualification code compiles into Release binaries. Every app Swift file stays
under 700 LOC.

## Format Swift source

From the repository root on the native Mac, use the formatter shipped with the selected Xcode. The baseline uses `swift-format 6.3.0`. These commands cover the tracked Swift package, app, notification extension and test sources.

```zsh
xcrun swift-format --version
git ls-files -z -- 'ios/*.swift' | xargs -0 xcrun swift-format format --in-place --configuration ios/.swift-format
git ls-files -z -- 'ios/*.swift' | xargs -0 xcrun swift-format lint --strict --configuration ios/.swift-format
git diff --stat -- ios
```

Commit bulk formatting separately so a reviewer can inspect functional changes on their own. Update the formatting baseline deliberately when moving to another Xcode toolchain.

## Run the simulator tests

For the pure Swift library, run `swift test --package-path ios/VipiCore --jobs 2`. For interactive QA, choose **VipiSimulator** and the desired iPhone or iPad in Xcode, then Product → Test, or use `scripts/test-ios.sh`. Select the **Vipi** scheme for real-device and archive work.

For the free account lifecycle, run `DeviceRecoveryTests`, `AccountDeletionTests`, and `AccountDeletionPresentationTests`. The opt-in `ConnectedDeletionRootTests` launches a disposable account through the real app root. It cancels from Settings, confirms a deletion whose server response is lost, relaunches, checks the original capability, and verifies the unrelated account’s encrypted data and keys. The synthetic fixture requires the simulator-only bundle `co.fallsoft.vipi.uxqa` and `VIPI_STARTER_ROUTE_UI=true`.

For a reusable build and separate `.xcresult` files, choose an available simulator from `xcrun simctl list devices available`. Set `SIM_ID` to the exact simulator UUID. From the project root in zsh run the following commands in sequence. A fresh result directory keeps earlier failures inspectable.

```zsh
: "${SIM_ID:?Set SIM_ID to your dedicated simulator}"
mkdir -p build
OUT=$(mktemp -d "$PWD/build/ios-qa.XXXXXX")
DEST="platform=iOS Simulator,id=$SIM_ID"
xcodebuild -workspace ios/Vipi.xcworkspace -scheme VipiSimulator \
  -destination "$DEST" -derivedDataPath "$OUT/DerivedData" -jobs 2 \
  -disableAutomaticPackageResolution -onlyUsePackageVersionsFromResolvedFile \
  build-for-testing -resultBundlePath "$OUT/build.xcresult" ARCHS=arm64 EXCLUDED_ARCHS=
RUN=$(find "$OUT/DerivedData/Build/Products" -name '*.xctestrun' -print)
[[ -f "$RUN" ]] || { echo 'Inspect Products and select the single VipiSimulator xctestrun'; return 1; }
xcodebuild test-without-building -xctestrun "$RUN" -destination "$DEST" \
  -parallel-testing-enabled NO -only-testing:VipiCryptoTests/GroupsRoutingTests \
  -resultBundlePath "$OUT/groups.xcresult"
xcrun xcresulttool get test-results summary --path "$OUT/groups.xcresult"
open "$OUT/groups.xcresult"
```

The pinned simulator libsignal archive contains arm64 only. The explicit architecture settings select that slice on the Apple Silicon Mac. Keep the complete `Products` directory alongside the `.xctestrun` when moving test-without-building inputs. Xcode Test navigator or the HTML-independent `xcresulttool` summary shows **passed, failed and skipped** tests. Remove `-only-testing` for the full configured run, using a new result path. Device- and fixture-specific cases legitimately skip when their prerequisite is absent. Record which behavior actually ran. Existing isolation assumptions are visible in each test. For instance `CombinedLaunchTests/testThreeMemberMessagingAndPreview` needs a private per-stage config and a `Vipi Window Audit…` simulator is required for the window-resize test that changes the simulator's windowing setting.

### Reproduce the free deletion journey from Terminal

Use a separate checkout and a fresh disposable iPhone simulator. Prepare the workspace as above. Set `SIM_ID` to that simulator’s UUID. First point the **generated** app and extension at their dedicated qualification IDs. The guard checks the expected project before writing anything.

```zsh
python3 - <<'PY'
from pathlib import Path

p = Path("ios/Vipi.xcodeproj/project.pbxproj")
project = p.read_text()
for original, isolated in [
    ("co.fallsoft.vipi", "co.fallsoft.vipi.uxqa"),
    ("co.fallsoft.vipi.NotificationService", "co.fallsoft.vipi.uxqa.NotificationService"),
]:
    setting = f"PRODUCT_BUNDLE_IDENTIFIER = {original};"
    assert project.count(setting) == 3, "Inspect the generated target configurations"
    project = project.replace(setting, f"PRODUCT_BUNDLE_IDENTIFIER = {isolated};")
p.write_text(project)
PY

: "${SIM_ID:?Set SIM_ID to the fresh simulator}"
mkdir -p build
OUT=$(mktemp -d "$PWD/build/free-deletion.XXXXXX")
DEST="platform=iOS Simulator,id=$SIM_ID"
xcodebuild -workspace ios/Vipi.xcworkspace -scheme VipiSimulator -configuration Simulator \
  -sdk iphonesimulator -destination "$DEST" -derivedDataPath "$OUT/DerivedData" -jobs 2 \
  -disableAutomaticPackageResolution -onlyUsePackageVersionsFromResolvedFile \
  build-for-testing -resultBundlePath "$OUT/build.xcresult" ARCHS=arm64 EXCLUDED_ARCHS=
```

A Mac with a retained checkout of the exact resolved packages can add `-clonedSourcePackagesDirPath "$PACKAGES" -skipPackageUpdates` to the build. Set `PACKAGES` to the existing Xcode SourcePackages directory. After the build passes, copy its test plan beside the products and enable the synthetic fixture only on its UI-test target.

```zsh
PRODUCTS="$OUT/DerivedData/Build/Products"
python3 - "$PRODUCTS" <<'PY'
from pathlib import Path
import plistlib
import sys

products = Path(sys.argv[1])
(original,) = products.glob("VipiSimulator*.xctestrun")
plan = plistlib.loads(original.read_bytes())
targets = [
    target for config in plan.get("TestConfigurations", [])
    for target in config.get("TestTargets", [])
    if target.get("BlueprintName") == "VipiUITests"
]
if not targets and "VipiUITests" in plan:
    targets = [plan["VipiUITests"]]
(ui_runner,) = targets
ui_runner.setdefault("EnvironmentVariables", {})["VIPI_STARTER_ROUTE_UI"] = "true"
(products / "FreeLifecycleQA.xctestrun").write_bytes(plistlib.dumps(plan))
PY
xcodebuild test-without-building -xctestrun "$PRODUCTS/FreeLifecycleQA.xctestrun" \
  -destination "$DEST" -parallel-testing-enabled NO -only-testing:VipiUITests/ConnectedDeletionRootTests \
  -resultBundlePath "$OUT/deletion.xcresult"
xcrun xcresulttool get test-results summary --path "$OUT/deletion.xcresult"
```

Expect one passed UI case and zero skips. The JSON attachments show a ready chat, cancellation, a single accepted submission, the retained receipt, status recovery across relaunch and erasure of the first account’s storage. The other account’s private marker, key and profile must survive. Save `$OUT/deletion.xcresult` before regenerating the normal local project with `zsh scripts/prepare-ios-project.sh`.

| Native presentation check | Observable pass |
| --- | --- |
| Compact, standard and large iPhone | Check signed-out setup, empty/populated Inbox, New, direct/group history, language choices, settings, invitation and cancellation. Retained portrait sizes were 375×667, 402×874 and 440×956 points. Inspect 320-point constrained RTL, large Dynamic Type, dark mode and VoiceOver order separately. Action labels, underlying targets and actual taps matter. |
| Landscape with keyboard | On the compact iPhone, type a draft, open the practice language selector, select a language and send or cancel in the fixture. The keyboard, visible Send and recoverable draft are independent assertions. |
| iPad and resized window | Check full 13-inch portrait/landscape and a genuinely resized 375-point window, group title/info, the one-row toolbar, Inbox New and practice language. Inspect native window controls at the leading edge. Reopen Settings and verify back/focus. `ConversationStreakUITests` contains the dedicated resize and landscape paths. |
| Captures | Keep original PNGs and `.xcresult` attachments, source revision, runtime, simulator model, viewport in points, direction and Dynamic Type. Use synthetic test content for screenshots. For store screenshots, check the current required pixel sizes in App Store Connect. A resized review image has a different purpose from a native store original. |

## Test on an actual iPhone

1. Have the phone owner identify the test device and its intended QA account. On the Mac open Xcode → Window → Devices and Simulators or run `xcrun devicectl list devices`. Use the exact device identifier for subsequent commands. A connected device can still be locked or awaiting trust. Resolve that through the normal device UI with its owner. The attached iPad was reserved during the November qualification.
2. Inspect the installed bundle and build first. On the Mac, `xcrun devicectl device info apps --device "$DEVICE_ID" --include-all-apps --bundle-id co.fallsoft.vipi` is read-only. Check the tester identity, data ownership and install channel with the human holding the phone. An existing messaging vault may contain the only copy of received material. Keep it and any personal Apple Account intact.
3. **Private synthetic protocol or sensor QA.** The companion work is in the private local ref `ios/physical-qualification-20261127-r01`, commit `0f4965bc1fcc450c80fd28255187b3cf96150830`. Use `git show 0f4965bc:qa/ios-hardware/README.md` or open that ref in a separate worktree. Its `stage_scratch.py` makes an isolated project with a distinct bundle/keychain and one explicit private LAN relay origin. Build the development target for the registered QA phone. Keep relay tokens, device IDs and per-stage results private. The production target's signing and push entitlement are exercised separately through TestFlight.
4. In a synthetic pair, use a dedicated subject and fresh profile sign-in. The service checks authentication freshness independently of token expiry. Preserve the same account, device, vault and ratchets through invitation, acceptance, approval, text, media, group membership and reactions. Put the per-stage JSON where the fixture README specifies, use one unique receipt name for an action and check both sender acceptance and recipient decode. On a timeout or interruption inspect the original stage receipt and the receiver before considering another send. A queued row or acceptance alone does not prove recipient delivery.
5. Use neutral fixtures for camera, microphone and video. In the isolated build allow/deny the exact app prompt normally, test denial recovery, and grant access for the intended test. Capture non-sensitive dimensions, sample counts and playback callbacks. For the local model test use the approved Wi-Fi download option and check the actual translated phrase in both directions. For backgrounding, type a draft, press Home and reopen, then inspect the same draft and return to the same thread. A process lifecycle observation and an actual locked-device push are different results.
6. **Signed production two-device QA.** Choose one owned internal TestFlight tester on the iPhone and a separate dedicated partner phone and app identity. Use the normal app sign-in and confirm the expected Vipi account, production callback and no device-replacement prompt. If another active device is associated, use a different dedicated QA identity. Enable notifications through Vipi and iOS. Exchange harmless unique test text in both directions. At foreground, background and locked states record sender acceptance, receiver notification, tap destination, actual content, duplication and read state separately. Repeat outside-preview off/on only with the test subject's consent, checking for generic lock-screen content while outside previews are disabled. Check direct attachments, decryption, playback and membership permissions only for features already available on the live service. Record an unavailable route or a missing token path as its own finding. Production account and provider effects require the release owner's ordinary test coordination.
7. For upgrade coverage, use a compatible existing TestFlight install on the dedicated tester, create a synthetic thread/draft first, update through TestFlight and reopen. Check retained identity, messages, unread state, preferences and local downloads. If the test phone has no earlier install, report clean-install coverage and reserve update proof for an actual update. Use Xcode Organizer / TestFlight feedback to capture crashes with the matching archive and dSYMs. Keep account details and message payloads out of shared logs.

The November 27 SE (3rd generation, iOS 27) qualified the side-by-side development app. Its camera returned 15 frames at 192×144, the microphone yielded 48,576 samples, and a subsequent lifecycle-only run recorded active → background → active with the same process. Local English/Swahili model translation and device-side speech were exercised. The private iPhone/Pixel pair delivered encrypted messages, direct media and group membership/action changes. TestFlight and the production Vipi bundle were absent on that SE when inventoried. Production APNs, real lock-screen delivery and a store-installed update on that phone remain open. The receipt paths below distinguish the original sensor run from its later foreground-return check.

## Archive and export locally

In Xcode → Settings → Accounts, select the company's authorized account and team. Check **Signing & Capabilities** for both **Vipi** and **VipiNotificationService**. Use the approved release configuration for the production **public** WorkOS client identifier. A private WorkOS API key, Apple password or APNs signing key has no place in the app or build command. The build rejects its known staging client and requires `VIPI_PUSH_ENVIRONMENT=production`. Verify the actual expected public ID out of band as well. In `ios/project.yml` check the marketing version/build and increment the project version for a new, uploadable change. Both targets inherit it. Keep the agreed version/build for reproducing an existing archive.

For the Xcode GUI, supply those release settings to the Release build configuration in the prepared local workspace, select scheme **Vipi** and a generic iOS device, then Product → Archive. Organizer → Distribute App → App Store Connect can export a local package. Review the destination before completing the wizard. The following native Terminal equivalent preserves the exact version and exports to disk. Start from a clean, approved worktree with the dependencies prepared above. Supply the proper public ID via the release owner's local configuration. Use the prior export only if its digest and release scope match.

```zsh
: "${WORKOS_CLIENT_ID:?Provide the approved production public client ID}"
mkdir -p build
umask 077
OUT=$(mktemp -d "$PWD/build/ios-release.XXXXXX")
git rev-parse HEAD HEAD:ios > "$OUT/source-revisions.txt"
xcodebuild -workspace ios/Vipi.xcworkspace -scheme Vipi -configuration Release \
  -sdk iphoneos -destination 'generic/platform=iOS' -jobs 2 \
  -derivedDataPath "$OUT/DerivedData" -disableAutomaticPackageResolution \
  -onlyUsePackageVersionsFromResolvedFile -skipPackageUpdates \
  -archivePath "$OUT/Vipi.xcarchive" -resultBundlePath "$OUT/archive.xcresult" \
  archive WORKOS_CLIENT_ID="$WORKOS_CLIENT_ID" VIPI_PUSH_ENVIRONMENT=production
```

The preserved Mac build also set `-clonedSourcePackagesDirPath build/native-qualification/SourcePackages` to use its existing pinned cache. In a fresh checkout, let Xcode resolve the versions in the copied lockfile and inspect the resulting revision list. Check the archive command's exit status and Organizer entry before the local export.

```zsh
python3 - "$OUT/export.plist" <<'PY'
import plistlib, sys
with open(sys.argv[1], "xb") as destination:
    plistlib.dump({
        "method": "app-store-connect", "destination": "export",
        "teamID": "3TNL2455JT", "signingStyle": "automatic",
        "manageAppVersionAndBuildNumber": False,
        "stripSwiftSymbols": True, "uploadSymbols": False,
    }, destination)
PY
xcodebuild -exportArchive -archivePath "$OUT/Vipi.xcarchive" \
  -exportOptionsPlist "$OUT/export.plist" -exportPath "$OUT/export"
shasum -a 256 "$OUT/export/Vipi.ipa"
```

Keep the archive including dSYMs, build result, export log/options, IPA, SHA and source pointer together in private retained storage. For an SDK upgrade use the local `xcodebuild -help` export options and check the app's SDK availability and current App Store submission requirements. A provisioning error should identify which of the two targets, capabilities, profile expiration, distribution certificate or private key is missing. Use the team's normal Xcode/Developer account management to resolve the specific problem.

### Inspect the actual IPA without sending it to Apple

Build 11 demonstrates why the final IPA matters. Its archive was signed for development with `get-task-allow=true` and a development APS entitlement while the main Info.plist selected production. The **exported** IPA was re-signed for Apple Distribution and both push environments agree. The steps below run locally on the Mac against an owned IPA. Use a private scratch directory on disk. Display only the selected fields, since raw provisioning profiles can include a device list.

```zsh
: "${IPA:?Set IPA to the exact store export}"
CHECK=$(mktemp -d)
chmod 700 "$CHECK"
ditto -x -k "$IPA" "$CHECK"
APP="$CHECK/Payload/Vipi.app"
EXT="$APP/PlugIns/VipiNotificationService.appex"
for ITEM in "$APP" "$EXT"; do
  codesign --verify --deep --strict "$ITEM" || return 1
  codesign -dv --verbose=4 "$ITEM" 2>&1 | grep -E '^(Identifier|Authority|TeamIdentifier)='
  /usr/libexec/PlistBuddy -c 'Print CFBundleShortVersionString' "$ITEM/Info.plist"
  /usr/libexec/PlistBuddy -c 'Print CFBundleVersion' "$ITEM/Info.plist"
done
python3 - "$APP" "$EXT" <<'PY'
import plistlib, subprocess, sys
from pathlib import Path
for path in map(Path, sys.argv[1:]):
    signed = plistlib.loads(subprocess.check_output(
        ["codesign", "-d", "--entitlements", ":-", str(path)], stderr=subprocess.DEVNULL))
    profile = plistlib.loads(subprocess.check_output(
        ["security", "cms", "-D", "-i", str(path / "embedded.mobileprovision")]))
    info = plistlib.loads((path / "Info.plist").read_bytes())
    print(info["CFBundleIdentifier"], info["CFBundleShortVersionString"], info["CFBundleVersion"])
    for key in ("application-identifier", "com.apple.developer.team-identifier",
                "get-task-allow", "aps-environment", "com.apple.developer.associated-domains",
                "com.apple.security.application-groups", "keychain-access-groups"):
        print("  ", key, signed.get(key))
    print("   registration environment", info.get("VipiPushEnvironment"))
    print("   profile expiration UTC", profile["ExpirationDate"])
    print("   device list", "ProvisionedDevices" in profile,
          "enterprise", profile.get("ProvisionsAllDevices", False),
          "beta", profile["Entitlements"].get("beta-reports-active", False))
PY
```

Compare both bundle IDs (`co.fallsoft.vipi`, `co.fallsoft.vipi.NotificationService`), version/build, signing authorities, team `3TNL2455JT`, profile validity, no debugger allowance, no device list, no enterprise distribution, and beta eligibility. Both signatures must include app group `group.co.fallsoft.vipi.notifications` and shared keychain group `3TNL2455JT.co.fallsoft.vipi.notification-access`. The main app needs signed `aps-environment=production`, Info.plist `VipiPushEnvironment=production`, production WorkOS ID and `applinks:api.mambovipi.app`. The notification extension does not declare its own APS registration. Inspect the privacy manifests, Settings → Licenses and notices, the speech manifest and native device behavior for any dependency update. Remove only your temporary extraction after recording the selected values. Use the release archive for symbolication.

## TestFlight and App Review from the human console

On **November 27, 2026**, the authenticated company console showed app **Vipi: Immersive Chat**, Apple ID **6832624092**, version **1.0**. Build **9** was the latest listed upload and had status Ready to Submit. Distribution 1.0 showed Developer Rejected. App Review history showed the previous submission as Removed. Uploaded/processing lists contained no build 11. The internal group **Vipi Release QA** had one existing tester and builds 6, 3 and 2. Apple's native Transporter showed the company's account and older deliveries. This snapshot predates any future operator action.

1. **Reconcile first.** Visit Apps → Vipi → TestFlight → iOS builds and build uploads, Distribution → iOS version, and App Review → submission history. Compare the exact version/build, recent delivery receipts and existing group assignments. Read current agreements, roles and version ownership in the console. Record UTC, observed state, SHA and intended operation privately. Someone else may already have delivered the candidate.
2. **Internal beta delivery, when the release owner chooses it.** Use Apple's Transporter signed in to the correct provider. Add the exact verified IPA, confirm title, version, build and destination, then Deliver once. Preserve its receipt, delivery ID, timestamp and any warning. Return to the original upload entry and wait for processing before making a distribution decision. Use the offline inspection above for local package checks. Transporter validation can contact Apple. Read the original status before retrying after an interruption. [Apple's build upload procedure](https://developer.apple.com/help/app-store-connect/manage-builds/upload-builds/)
3. **Make the processed build available to the intended tester.** Address any actual processing or encryption-compliance question using the reviewed product declarations. In TestFlight → Internal Testing → Vipi Release QA, check existing tester membership and distribution settings, then add the processed build if needed. Record the assigned build and tester acceptance. Use the Apple Account already authorized for that group on the dedicated SE. Install Apple's TestFlight through the ordinary App Store, accept the intended beta if necessary, choose the exact version/build, and verify it in TestFlight after installation. Record tester installation and the physical QA separately. Internal beta, external beta review and public release use distinct controls. [Apple's internal testing steps](https://developer.apple.com/help/app-store-connect/test-a-beta-version/add-internal-testers/) · [TestFlight for testers](https://testflight.apple.com/)
4. **Prepare public review after the approved release scope passes.** Review store copy, release availability, pricing/free-access claims, categories, age rating, rights, privacy disclosures, encryption declarations and required storefront documents against the current product and account records. Verify the actual support and privacy URLs, screenshots on supported device families and the current healthy reviewer journey. Use the approved dedicated reviewer credentials through the ASC review-information fields. Supply clear steps for the free account, second test contact and optional permissions. Test the instructions from a fresh approved install. Keep the demo working throughout review. Reconcile the historical draft and removed submissions before choosing the build. [Store metadata](../release/store-metadata-en-US.json) · [Privacy inventory](../release/privacy-data-inventory.json) · [Submission history example](../release/apple-review-submission-20261124-r01.json)
5. **Submit and release are separate decisions.** An authorized human chooses the intended version and processed build, checks the release timing, and selects Add for Review. Inspect the draft and included items, then use Submit for Review only for the intended scope. Record the submission ID and resulting status. Read messages and rejection details in that submission. A fix to the binary needs a uniquely numbered build. A metadata request may use the same binary when Apple permits it. Follow the selected manual/automatic release setting after approval. [Apple's submission instructions](https://developer.apple.com/help/app-store-connect/manage-submissions-to-app-review/submit-an-app)

## Diagnosing an interrupted release

| Symptom | Next observation and recovery |
| --- | --- |
| Xcode cannot find libsignal, ML Kit or a package | Run the pinned verifier, inspect workspace/lockfiles and free disk. Open the generated workspace and select the intended scheme. Simulator-only ML Kit absence is expected. Retain an existing signed package while repairing a fresh checkout. |
| Auth browser cancelled, stale login, unexpected profile or device replacement | Record the stage and expected QA subject without the bearer. Check callback and the production public client setting. Return via normal sign-in for the same identity. Reconcile the original registration before a second attempt. Preserve the existing device vault. |
| Message missing, repeated or undecryptable | Save sanitized sender/receiver build, time, event/receipt references and lifecycle. Distinguish queued, accepted, delivered, read and expired. Check membership, account binding and per-device key state. Recover original durable work before issuing a distinct operation. |
| Push arrives generic, is absent or opens a wrong thread | Compare package APS, registration environment, consent, OS delivery settings, app/extension team and shared groups. Test a foreground fetch, then background and locked delivery separately. Identify server acceptance and provider response with the authorized service owner. A valid entitlement or simulator injection alone gives no evidence of provider delivery. |
| Apple shows “Processing”, duplicate build, removed submission, or the upload client disconnected | Retain the initial Transporter delivery log, version/build and SHA. Examine build uploads, processing details, submission history and Apple's status. Wait for the original upload to resolve. A confirmed rejection goes through the specific remedy Apple reports. A replacement binary receives a new build number. |
| Crash after upgrade, bad beta or rollout | Preserve crash reports and matching dSYMs, reproduce using a designated tester and a compatible retained vault. Limit further exposure through the appropriate TestFlight or public release controls, coordinated by the release owner. People who installed the build may retain it. Prepare and test a forward fix that reads existing state. Distribution controls cannot undo accepted messages, restore a device's private keys or roll back the service database. |

## Leave evidence the next person can use

Keep a private release folder with source commit, shared resource revisions, app/extension versions, archive and IPA checksums, Xcode and OS versions, signing summary, `.xcresult` summaries and original captures with synthetic content, physical model/build/channel, actual sender and receiver observations, known gaps, and the Apple delivery/submission IDs if issued. Record separate statuses for local export, Apple processing, tester install, physical production E2E, App Review, and public availability. A skipped test, signed package, or HTTP 200 cannot substitute for the next stage's observation.
