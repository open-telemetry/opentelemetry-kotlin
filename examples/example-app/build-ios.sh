#!/bin/bash
set -e

cd "$(dirname "$0")"
source ./apple-simulator.sh

check_xcode_version

# run-ios.sh passes the simulator it picked; otherwise pick one here.
if [ -z "$SIMULATOR_ID" ]; then
    echo "Finding available iOS simulator..."
    find_simulator iOS iPhone "$(deployment_target iosApp IPHONEOS_DEPLOYMENT_TARGET)"
fi

build_app iosApp linkDebugFrameworkIosSimulatorArm64 "iOS Simulator"

echo ""
echo "Build complete! To run in simulator: ./run-ios.sh"
