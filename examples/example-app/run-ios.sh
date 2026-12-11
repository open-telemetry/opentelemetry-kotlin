#!/bin/bash
set -e

cd "$(dirname "$0")"
source ./apple-simulator.sh

BUNDLE_ID=io.opentelemetry.kotlin.example.ExampleApp
APP_PATH=iosApp/build/Build/Products/Debug-iphonesimulator/ExampleApp.app
MIN_IOS_MAJOR=$(deployment_target iosApp IPHONEOS_DEPLOYMENT_TARGET)

check_xcode_version

echo "Finding available iOS simulator..."
find_simulator iOS iPhone "$MIN_IOS_MAJOR"
if [ -z "$SIMULATOR_ID" ]; then
    fail "No iPhone simulator with iOS $MIN_IOS_MAJOR+ found. Install an iOS runtime and create an iPhone simulator in Xcode."
fi
echo "Using simulator: $SIMULATOR_NAME (ID: $SIMULATOR_ID)"

# Build the app for the same simulator
SIMULATOR_ID="$SIMULATOR_ID" SIMULATOR_NAME="$SIMULATOR_NAME" ./build-ios.sh

echo ""
echo "Launching iOS simulator..."
install_and_launch "$APP_PATH" "$BUNDLE_ID"
