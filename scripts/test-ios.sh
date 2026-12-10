#!/usr/bin/env bash
set -euo pipefail

# Parameterized iOS build & test runner replacing the legacy per-device wrappers.
# Never hardcodes home paths or personal device UDIDs; configure via flags or
# VIPI_IOS_DESTINATION.

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
IOS_DIR="$REPO_ROOT/ios"

SCHEME="VipiSimulator"
CONFIGURATION=""
ACTION="test"
DESTINATION="${VIPI_IOS_DESTINATION:-}"
DERIVED_DATA=""
RESULT_BUNDLE=""
LOG_PATH=""
JOBS="2"
SKIP_PREPARE=0
SWAHILI_DOWNLOAD=0
SWAHILI_CORPUS=0
ONLY_TESTING=()

usage() {
  cat <<'EOF'
Usage: scripts/test-ios.sh [options]

Options:
  --scheme <name>           Xcode scheme (VipiSimulator, Vipi, VipiInvitationClip). Default: VipiSimulator
  --configuration <cfg>     Build configuration (Simulator, Debug, Release). Default: derived from scheme
  --action <act>            xcodebuild action (build, build-for-testing, test, test-without-building). Default: test
  --destination <dest>      xcodebuild -destination value (or set VIPI_IOS_DESTINATION)
  --only-testing <spec>     Filter test target/class/method (repeatable)
  --derived-data <path>     Custom DerivedData path
  --result-bundle <path>    Write .xcresult bundle to path
  --log <path>              Tee output to log file
  --jobs <n>                Concurrent build jobs. Default: 2
  --skip-prepare            Skip scripts/prepare-ios-project.sh
  --swahili-download        Set TEST_RUNNER_VIPI_SWAHILI_MODEL_DOWNLOAD=1
  --swahili-corpus          Set TEST_RUNNER_VIPI_SWAHILI_CORPUS=1
  -h, --help                Show this help
EOF
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --scheme) SCHEME="${2:?missing --scheme value}"; shift 2 ;;
    --configuration) CONFIGURATION="${2:?missing --configuration value}"; shift 2 ;;
    --action) ACTION="${2:?missing --action value}"; shift 2 ;;
    --destination) DESTINATION="${2:?missing --destination value}"; shift 2 ;;
    --only-testing) ONLY_TESTING+=("-only-testing:${2:?missing --only-testing value}"); shift 2 ;;
    --derived-data) DERIVED_DATA="${2:?missing --derived-data value}"; shift 2 ;;
    --result-bundle) RESULT_BUNDLE="${2:?missing --result-bundle value}"; shift 2 ;;
    --log) LOG_PATH="${2:?missing --log value}"; shift 2 ;;
    --jobs) JOBS="${2:?missing --jobs value}"; shift 2 ;;
    --skip-prepare) SKIP_PREPARE=1; shift ;;
    --swahili-download) SWAHILI_DOWNLOAD=1; shift ;;
    --swahili-corpus) SWAHILI_CORPUS=1; shift ;;
    -h|--help) usage; exit 0 ;;
    *) echo "error: unknown argument: $1" >&2; usage >&2; exit 2 ;;
  esac
done

case "$ACTION" in
  build|build-for-testing|test|test-without-building) ;;
  *) echo "error: unsupported --action '$ACTION'" >&2; exit 2 ;;
esac

if [[ -z "$CONFIGURATION" ]]; then
  if [[ "$SCHEME" == "Vipi" ]]; then
    CONFIGURATION="Debug"
  else
    CONFIGURATION="Simulator"
  fi
fi

if [[ -z "$DESTINATION" ]]; then
  if [[ "$CONFIGURATION" == "Simulator" ]]; then
    if [[ "$ACTION" == "build" || "$ACTION" == "build-for-testing" ]]; then
      DESTINATION="generic/platform=iOS Simulator"
    else
      echo "error: set --destination or VIPI_IOS_DESTINATION for simulator test execution" >&2
      exit 2
    fi
  else
    if [[ "$ACTION" == "build" || "$ACTION" == "build-for-testing" ]]; then
      DESTINATION="generic/platform=iOS"
    else
      echo "error: set --destination or VIPI_IOS_DESTINATION for device test execution" >&2
      exit 2
    fi
  fi
fi

if [[ "$SKIP_PREPARE" -eq 0 ]]; then
  LANG=en_US.UTF-8 LC_ALL=en_US.UTF-8 "$SCRIPT_DIR/prepare-ios-project.sh"
fi

ARGS=(
  -workspace "$IOS_DIR/Vipi.xcworkspace"
  -scheme "$SCHEME"
  -configuration "$CONFIGURATION"
  -destination "$DESTINATION"
  -jobs "$JOBS"
)

if [[ -n "$DERIVED_DATA" ]]; then
  ARGS+=(-derivedDataPath "$DERIVED_DATA")
fi
if [[ -n "$RESULT_BUNDLE" ]]; then
  ARGS+=(-resultBundlePath "$RESULT_BUNDLE")
fi
if [[ "$ACTION" == "test" || "$ACTION" == "test-without-building" ]]; then
  ARGS+=(-parallel-testing-enabled NO -collect-test-diagnostics never)
fi
if [[ ${#ONLY_TESTING[@]} -gt 0 ]]; then
  ARGS+=("${ONLY_TESTING[@]}")
fi

if [[ "$CONFIGURATION" == "Simulator" || "$DESTINATION" == *"iOS Simulator"* ]]; then
  ARGS+=(-sdk iphonesimulator ARCHS=arm64 EXCLUDED_ARCHS= CODE_SIGNING_ALLOWED=YES CODE_SIGN_IDENTITY=-)
elif [[ "$DESTINATION" == "generic/platform=iOS" ]]; then
  ARGS+=(-sdk iphoneos CODE_SIGNING_ALLOWED=NO)
else
  ARGS+=(-allowProvisioningUpdates)
fi

ARGS+=("$ACTION")

ENV_VARS=()
if [[ "$SWAHILI_DOWNLOAD" -eq 1 ]]; then
  ENV_VARS+=(TEST_RUNNER_VIPI_SWAHILI_MODEL_DOWNLOAD=1)
fi
if [[ "$SWAHILI_CORPUS" -eq 1 ]]; then
  ENV_VARS+=(TEST_RUNNER_VIPI_SWAHILI_CORPUS=1)
fi

CMD=(xcodebuild "${ARGS[@]}")
if [[ ${#ENV_VARS[@]} -gt 0 ]]; then
  CMD=(env "${ENV_VARS[@]}" "${CMD[@]}")
fi

if [[ -n "$LOG_PATH" ]]; then
  mkdir -p "$(dirname "$LOG_PATH")"
  "${CMD[@]}" 2>&1 | tee "$LOG_PATH"
else
  "${CMD[@]}"
fi
