#!/bin/zsh
set -eu
cd "${0:A:h}/../ios"
command -v xcodegen >/dev/null || { print -u2 'XcodeGen 2.46.0 is required in PATH.'; exit 1; }
python3 prepare-libsignal.py
python3 prepare-onnxruntime.py
python3 prepare-bergamot.py
python3 ../scripts/check-client-reading-data.py
xcodegen generate
# Retain the committed Swift package pins inside the generated Xcode project.
mkdir -p Vipi.xcodeproj/project.xcworkspace/xcshareddata/swiftpm
cp Package.resolved Vipi.xcodeproj/project.xcworkspace/xcshareddata/swiftpm/Package.resolved
