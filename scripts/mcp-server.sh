#!/usr/bin/env bash
# Auto-approvable wrapper for launching the Apple headless MCP server (`macos` or `ios-sim`).
# Keeps DerivedData lookup, simctl container resolution, and SIMCTL_CHILD_* exports
# encapsulated inside scripts/ for stable command-prefix matching.

set -euo pipefail

BUNDLE_ID="com.example.imagefeed.iosApp"

usage() {
  cat <<'EOF' >&2
Usage:
  ./scripts/mcp-server.sh macos [--binary <path-to-macosApp-binary>]
  ./scripts/mcp-server.sh ios-sim [--udid <simulator-udid>] [--binary <path-to-iosApp-binary>]
EOF
  exit 2
}

find_latest_derived_binary() {
  local relative_pattern
  local candidate
  local latest=""
  local latest_mtime=0

  shopt -s nullglob
  for relative_pattern in "$@"; do
    for candidate in "$HOME"/Library/Developer/Xcode/DerivedData/iosApp-*/Build/Products/$relative_pattern; do
      if [[ -x "$candidate" ]]; then
        local mtime
        mtime="$(stat -f '%m' "$candidate" 2>/dev/null || echo 0)"
        if [[ "$mtime" -ge "$latest_mtime" ]]; then
          latest="$candidate"
          latest_mtime="$mtime"
        fi
      fi
    done
  done
  shopt -u nullglob

  if [[ -n "$latest" ]]; then
    printf '%s\n' "$latest"
  fi
}

find_booted_simulator_udid() {
  xcrun simctl list devices booted -j | python3 -c '
import json, sys
data = json.load(sys.stdin)
for runtime, devices in data.get("devices", {}).items():
    if not runtime.startswith("com.apple.CoreSimulator.SimRuntime.iOS-"):
        continue
    for dev in devices:
        if dev.get("state") == "Booted" and dev.get("udid"):
            print(dev["udid"])
            sys.exit(0)
sys.exit(1)
' 2>/dev/null || true
}

if [[ $# -lt 1 ]]; then
  usage
fi

subcommand="$1"
shift

binary_path=""
udid=""

while [[ $# -gt 0 ]]; do
  case "$1" in
    --binary)
      [[ $# -ge 2 ]] || usage
      binary_path="$2"
      shift 2
      ;;
    --udid)
      [[ $# -ge 2 ]] || usage
      udid="$2"
      shift 2
      ;;
    -h|--help)
      usage
      ;;
    *)
      echo "Unknown argument: $1" >&2
      usage
      ;;
  esac
done

case "$subcommand" in
  macos)
    if [[ -z "$binary_path" ]]; then
      binary_path="$(find_latest_derived_binary \
        "Debug/macosApp.app/Contents/MacOS/macosApp" \
        "Release/macosApp.app/Contents/MacOS/macosApp")"
    fi
    if [[ -z "$binary_path" || ! -x "$binary_path" ]]; then
      echo "Could not locate macosApp binary. Build macosApp first or pass --binary <path>." >&2
      exit 1
    fi
    exec "$binary_path" --mcp
    ;;

  ios-sim)
    if [[ -z "$udid" ]]; then
      udid="$(find_booted_simulator_udid)"
    fi
    if [[ -z "$udid" ]]; then
      echo "No booted iOS Simulator found. Boot a simulator or pass --udid <udid>." >&2
      exit 1
    fi

    if [[ -z "$binary_path" ]]; then
      app_bundle="$(xcrun simctl get_app_container "$udid" "$BUNDLE_ID" app 2>/dev/null || true)"
      if [[ -n "$app_bundle" && -x "$app_bundle/iosApp" ]]; then
        binary_path="$app_bundle/iosApp"
      fi
    fi
    if [[ -z "$binary_path" ]]; then
      binary_path="$(find_latest_derived_binary \
        "Debug-iphonesimulator/iosApp.app/iosApp" \
        "Release-iphonesimulator/iosApp.app/iosApp")"
    fi
    if [[ -z "$binary_path" || ! -x "$binary_path" ]]; then
      echo "Could not locate iosApp Simulator binary. Build/install iosApp or pass --binary <path>." >&2
      exit 1
    fi

    data_dir="$(xcrun simctl get_app_container "$udid" "$BUNDLE_ID" data 2>/dev/null || true)"
    if [[ -n "$data_dir" ]]; then
      export SIMCTL_CHILD_IMAGEFEED_DATA_DIR="$data_dir"
    fi

    exec xcrun simctl spawn "$udid" "$binary_path" --mcp
    ;;

  *)
    usage
    ;;
esac
