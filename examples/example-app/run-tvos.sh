#!/bin/bash
set -e

cd "$(dirname "$0")"
source ./apple-simulator.sh

BUNDLE_ID=io.opentelemetry.kotlin.example.ExampleApp
APP_PATH=tvosApp/build/Build/Products/Debug-appletvsimulator/ExampleApp.app
MIN_TVOS_MAJOR=$(deployment_target tvosApp TVOS_DEPLOYMENT_TARGET)

check_xcode_version

echo "Finding available tvOS simulator..."
find_simulator tvOS "Apple TV" "$MIN_TVOS_MAJOR"
if [ -z "$SIMULATOR_ID" ]; then
    fail "No Apple TV simulator with tvOS $MIN_TVOS_MAJOR+ found. Install a tvOS runtime and create an Apple TV simulator in Xcode."
fi
echo "Using simulator: $SIMULATOR_NAME (ID: $SIMULATOR_ID)"

# Build the app for the same simulator
SIMULATOR_ID="$SIMULATOR_ID" SIMULATOR_NAME="$SIMULATOR_NAME" ./build-tvos.sh

echo ""
echo "Launching tvOS simulator..."
install_and_launch "$APP_PATH" "$BUNDLE_ID"
