#!/bin/bash
set -e

cd "$(dirname "$0")"
source ./apple-simulator.sh

check_xcode_version

# run-tvos.sh passes the simulator it picked; otherwise pick one here.
if [ -z "$SIMULATOR_ID" ]; then
    echo "Finding available tvOS simulator..."
    find_simulator tvOS "Apple TV" "$(deployment_target tvosApp TVOS_DEPLOYMENT_TARGET)"
fi

build_app tvosApp linkDebugFrameworkTvosSimulatorArm64 "tvOS Simulator"

echo ""
echo "Build complete! To run in simulator: ./run-tvos.sh"
