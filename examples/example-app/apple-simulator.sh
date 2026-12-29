#!/bin/bash
# Shared helpers for the iOS and tvOS build/run scripts. Source this file from the example-app directory.

# Oldest Xcode supported by the Kotlin version in gradle/libs.versions.toml. See
# https://kotlinlang.org/docs/multiplatform/multiplatform-compatibility-guide.html#version-compatibility
MIN_XCODE_MAJOR=26

fail() {
    echo "Error: $1" >&2
    exit 1
}

check_xcode_version() {
    XCODE_VERSION=$(xcodebuild -version 2>/dev/null | awk 'NR == 1 {print $2}')
    if [ -z "$XCODE_VERSION" ]; then
        fail "xcodebuild not found. Install Xcode and run 'sudo xcode-select -s /Applications/Xcode.app'."
    fi
    if [ "${XCODE_VERSION%%.*}" -lt "$MIN_XCODE_MAJOR" ]; then
        fail "Xcode $XCODE_VERSION is too old. Xcode $MIN_XCODE_MAJOR or newer is required."
    fi
    echo "Using Xcode $XCODE_VERSION"
}

# Prints the major version of a deployment target setting in an Xcode project.
# Usage: deployment_target <app dir> <setting>, e.g. deployment_target iosApp IPHONEOS_DEPLOYMENT_TARGET
deployment_target() {
    grep -m1 -oE "$2 = [0-9]+" "$1/ExampleApp.xcodeproj/project.pbxproj" | awk '{print $3}'
}

# Sets SIMULATOR_ID and SIMULATOR_NAME to an available device on the newest runtime that satisfies
# the deployment target. Leaves both empty if there is none.
# Usage: find_simulator <runtime> <device> <min major>, e.g. find_simulator iOS iPhone 15
find_simulator() {
    local device_line
    device_line=$(xcrun simctl list devices available | awk -v os="$1" -v device="$2" -v min="$3" '
        $1 == "--" && $2 == os { split($3, version, "."); usable = (version[1] + 0 >= min); next }
        /^--/ { usable = 0; next }
        usable && index($0, device) { line = $0 }
        END { print line }')
    SIMULATOR_ID=$(echo "$device_line" | sed -nE 's/.*\(([A-F0-9-]{36})\).*/\1/p')
    SIMULATOR_NAME=$(echo "$device_line" | sed -nE 's/^[[:space:]]*(.*) \([A-F0-9-]{36}\).*/\1/p')
}

# Opens the simulator UI: Simulator.app up to Xcode 26, DeviceHub.app from Xcode 27.
open_simulator_ui() {
    local developer_dir="${DEVELOPER_DIR:-$(xcode-select -p)}"
    local app
    for app in "$developer_dir/Applications/Simulator.app" "$developer_dir/../Applications/DeviceHub.app"; do
        if [ -d "$app" ] && open -a "$app"; then
            return 0
        fi
    done
    echo "Warning: neither Simulator.app nor DeviceHub.app was found in $developer_dir, so the simulator is running headless and the app won't be visible." >&2
}

# Boots the simulator, installs the app and launches it, then checks it is still running.
# Usage: install_and_launch <app path> <bundle id>
install_and_launch() {
    local app_path="$1" bundle_id="$2" launch_output app_pid

    # Boots the device if needed and blocks until boot completes; non-zero on failure.
    xcrun simctl bootstatus "$SIMULATOR_ID" -b || fail "Simulator $SIMULATOR_NAME ($SIMULATOR_ID) failed to boot."

    open_simulator_ui

    xcrun simctl install "$SIMULATOR_ID" "$app_path" || fail "Failed to install $app_path on $SIMULATOR_NAME."

    launch_output=$(xcrun simctl launch "$SIMULATOR_ID" "$bundle_id") || fail "Failed to launch $bundle_id: $launch_output"
    app_pid=$(echo "$launch_output" | awk '{print $NF}')
    case "$app_pid" in
        ''|*[!0-9]*) fail "Unexpected output from simctl launch: $launch_output" ;;
    esac

    # Catch apps that crash on startup, e.g. an unsupported SdkMode in AppConfig.
    sleep 3
    if ! xcrun simctl spawn "$SIMULATOR_ID" launchctl list | grep "UIKitApplication:$bundle_id" >/dev/null; then
        fail "App exited shortly after launch (PID $app_pid). Check crash logs in ~/Library/Logs/DiagnosticReports."
    fi

    echo "App launched successfully on $SIMULATOR_NAME (PID: $app_pid)"
}

# Builds the Kotlin framework and the Xcode app for the simulator in SIMULATOR_ID, or for a generic
# simulator if it is empty.
# Usage: build_app <app dir> <gradle link task> <xcodebuild platform>
build_app() {
    local app_dir="$1" link_task="$2" platform="$3" destination archs=()

    echo "Building Kotlin framework..."
    ../../gradlew ":examples:example-app:$link_task"

    if [ -z "$SIMULATOR_ID" ]; then
        echo "No suitable simulator found, using generic target"
        destination="generic/platform=$platform"
        # A generic destination builds every simulator architecture, but the Kotlin framework is arm64 only.
        archs=(ARCHS=arm64)
    else
        echo "Using simulator: $SIMULATOR_NAME (ID: $SIMULATOR_ID)"
        destination="platform=$platform,id=$SIMULATOR_ID"
    fi

    echo "Building app..."
    (cd "$app_dir" && xcodebuild -project ExampleApp.xcodeproj \
        -scheme ExampleApp \
        -configuration Debug \
        -destination "$destination" \
        -derivedDataPath build \
        "${archs[@]}" \
        build)
}
