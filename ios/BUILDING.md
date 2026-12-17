# Native Apple Source and Dependencies

Build on a native macOS host with Xcode 26+, Swift 6, and XcodeGen 2.46+ (zero
CocoaPods required). Use a clean worktree and keep at least 1 GiB disk headroom
in addition to build/dependency staging.

The qualified project uses Xcode 26.6, Swift 6, iOS deployment target 18.0, and
XcodeGen 2.46.0. Keep `Package.resolved` pinned; never update it as part of a
routine build. Both `ios-arm64` and `ios-arm64-simulator` link Vipi's vendored
`VipiBergamot.xcframework` (MPL-2.0 Bergamot + Apache-2.0 CLD3 + BSD-3-Clause
zstd) and Microsoft ONNX Runtime 1.20.0 via local Swift packages.

## libsignal source and native archive preparation

`python3 ios/prepare-libsignal.py` verifies the existing ignored vendor tree,
source HEAD and both native library hashes without changing files. On a fresh,
capacity-admitted checkout, `--fetch` obtains only missing pinned public files.
It refuses to overwrite another source HEAD, source edits or mismatching binary
files. This helper supplies the vendor paths already used by `project.yml`.

- Source: https://github.com/signalapp/libsignal/tree/4beb029d8a941f81e7d9c6d8af1ed25a677569a8
- Release: https://github.com/signalapp/libsignal/releases/tag/v0.105.0
- Published checksum: https://github.com/signalapp/libsignal/releases/download/v0.105.0/libsignal-client-ios-build-v0.105.0.tar.gz.sha256
- Upstream archive, as specified in its pinned `LibSignalClient.podspec`:
  https://build-artifacts.signal.org/libraries/libsignal-client-ios-build-v0.105.0.tar.gz
- Archive SHA-256: `556a82414b545490085a0e21d94990788bdcbee4d769043f7889397872443faf`.
- iOS arm64 static archive SHA-256:
  `296840c5af0ca4c2bccd638d19d19741d3f3433221846cd64eaa13100e0bacd2`.
- iOS Simulator arm64 static archive SHA-256:
  `6b1fc5f32ea114d9b01a761fb2c6ee26c741412a4b535b972825b4f0781a15c0`.

These are the exact upstream release files currently linked, independently
hashed in the development VM. They were not rebuilt during this qualification.
The checksum served by the official release matches the retained archive.

To modify and rebuild libsignal, retain its complete repository, `Cargo.lock`,
`rust-toolchain`, `bin/`, `rust/`, `swift/`, generated FFI headers and upstream
acknowledgments. Pinned upstream `.github/workflows/ios_artifacts.yml` is the
canonical build recipe. It requires Rust **1.98.1**, its `rust-src` component,
Apple iOS targets and `protoc` (protobuf). The pinned libsignal checkout has no
Git submodules. Reuse native tools and install any missing prerequisites only
after capacity review. A matching native Rust toolchain is not yet qualified.

From `vendor/libsignal/source`, after those prerequisites are installed:

```sh
export CARGO_BUILD_JOBS=2
export CARGO_TARGET_DIR="$(pwd)/../target"
cargo fetch --locked
export CARGO_NET_OFFLINE=true
CARGO_BUILD_TARGET=aarch64-apple-ios swift/build_ffi.sh --release
CARGO_BUILD_TARGET=aarch64-apple-ios-sim swift/build_ffi.sh --release
git diff --exit-code -- Cargo.lock
```

The upstream script supplies the ARM crypto/tokio configuration, iOS deployment
15, full LTO, small BoringSSL tables and INFO-only release logs. Preserve it
rather than reconstructing a subset of its flags. This documented rebuild path
has not been executed in this VM; independently rebuilt archives require fresh
hash receipts and native interoperability tests. Bit-for-bit reproducibility
across Xcode toolchains is not claimed.

## Remaining packages and notices

WorkOS 0.8.0 is pinned at `388a4bf903f53747887eeba55a79a7d2fdf64ee2`.
The local VipiCore package and all Vipi Swift files are app source.
Offline neural speech uses Microsoft ONNX Runtime 1.20.0 (`vendor/onnxruntime`
local Swift package prepared via `python3 ios/prepare-onnxruntime.py --fetch`)
with on-demand Piper VITS voices pinned in `data/speech/neural-voices.json` and
Vipi's clean-room `PermissiveIpaPhonemizer` (zero bundled eSpeak NG / GPLv3
dependency).

`Vipi/ThirdPartyNotices/index.json` maps each bundled complete notice text to its
SHA-256 and upstream component. It includes libsignal's complete iOS Rust
dependency acknowledgments, WorkOS license texts, Mozilla Bergamot (MPL-2.0),
Marian/Ruy/cpuinfo/SentencePiece/protobuf-lite/yaml-cpp/pathie-cpp, Google CLD3
(Apache-2.0), Facebook zstd (BSD-3-Clause), Helsinki-NLP OPUS-MT (CC-BY-4.0),
and Microsoft ONNX Runtime (MIT). They are visible under Settings → Licenses and
notices. Zero Google ML Kit or CocoaPods dependencies are linked on iOS.

The public release closure must include this app's complete source and build
inputs, the exact corresponding upstream sources and transitive dependency
locks/notices. A dependency URL alone is not the retained source closure. Public
publication and final licensing compatibility remain release gates owned by the
integrating release session.

After vendor preparation (`prepare-libsignal.py`, `prepare-onnxruntime.py`, and
`prepare-bergamot.py`), run `scripts/prepare-ios-project.sh` on the native Mac
and build `ios/Vipi.xcodeproj` with `-jobs 2 -disableAutomaticPackageResolution
-onlyUsePackageVersionsFromResolvedFile`. The preparation script copies the
source-controlled `ios/Package.resolved` into the generated Xcode project.
StoreKit/provider credentials, production WorkOS configuration and signing are
separate release configuration. Inspect the migrated signing wrapper and native
Xcode account readiness before signed exports; a guest wrapper receipt does not
qualify its native replacement. Never upload the old qualification build 63.


## Free edition tests

The `Vipi` and `VipiSimulator` schemes cover free encrypted direct and group
chat, on-device immersion, and account lifecycle testing.

## Swahili conversation qualification

The standard VipiCryptoTests run exercises the Shallow word request and Deep
sentence request with controlled local SDK responses. To evaluate the frozen
AfriWOZ corpus on an owned physical iPad, place the output of
`qa/immersion/prepare_afriwoz_probe.py` in the test host's Documents directory
as `afriwoz-probe-001.json`. Prepare the ten local language pairs first.
`scripts/test-ios.sh --scheme Vipi --destination "platform=iOS,id=<UDID>" --swahili-download --only-testing VipiCryptoTests/SwahiliTranslationTests --only-testing VipiCryptoTests/SwahiliSpeechTests` explicitly enables Bergamot model downloads.
`scripts/test-ios.sh --scheme Vipi --destination "platform=iOS,id=<UDID>" --swahili-corpus --only-testing VipiCryptoTests/SwahiliConversationCoverageTests` enables the corpus test, which uses
the app's installed provider and records the actual practice and authored text
for both modes. Archive the existing receipt before reusing the same container.

Evaluate the exported receipt with the original frozen corpus:

```sh
python3 qa/immersion/evaluate_swahili_coverage.py \
  --report swahili-conversation-modes-001.json --corpus afriwoz-probe-001.json \
  --output swahili-summary.json
```

## First-run immersion checks

The first-run tour and Help render the selected language pair from the shared
`data/tutorial/coffee-lesson.json` asset. Each row marks the coffee and tomorrow
phrases so Shallow replaces one meaningful span and Deep shows the full
target-language message. The example works before the model is installed.
Audio uses the selected language's local speech engine.

Choosing the practice language starts setup through the normal translation
provider. The app keeps its download presenter mounted throughout the tour.
Run `VipiUITests/ImmersionTutorialTests`,
`VipiCryptoTests/ImmersionTutorialCoreTests` and
`VipiCryptoTests/LanguagePreparationTests` on a fresh simulator.
Test a successful provider download separately on a supported physical iPhone.
