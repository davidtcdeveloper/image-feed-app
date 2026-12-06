#!/usr/bin/env bash
# Wrapper for UI visual review captures (Android Compose Preview Sidecar + Apple xcodebuild).
# Keeps dynamic env vars, sidecar JSON parsing, and multi-flag invocations inside this script
# so callers can invoke `./scripts/ui-snapshot.sh <subcommand> ...` with a stable prefix
# for Antigravity "Always Allow" / Command Allowlist matching.

set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT"

if [[ ! -f "$REPO_ROOT/local.properties" && -z "${ANDROID_HOME:-}" && -d "$HOME/Library/Android/sdk" ]]; then
  export ANDROID_HOME="$HOME/Library/Android/sdk"
fi

sidecar_info_path() {
  local android_home="${ANDROID_USER_HOME:-$HOME/.android}"
  echo "$android_home/cli/sidecars/compose-preview.json"
}

sidecar_url() {
  local info_file
  info_file="$(sidecar_info_path)"
  if [[ ! -f "$info_file" ]]; then
    echo "Compose Preview sidecar info not found at: $info_file" >&2
    echo "Open the Android Compose Preview pane to start the sidecar." >&2
    exit 1
  fi
  python3 -c '
import json, sys
with open(sys.argv[1], "r", encoding="utf-8") as f:
    data = json.load(f)
port = data.get("port")
url = data.get("url") or f"http://127.0.0.1:{port}"
print(url.rstrip("/"))
' "$info_file"
}

usage() {
  cat <<'EOF' >&2
Usage:
  ./scripts/ui-snapshot.sh android-status
  ./scripts/ui-snapshot.sh android-retry
  ./scripts/ui-snapshot.sh android-render <conversation-id> <output-dir> <fqn1> [fqn2 ...]
  ./scripts/ui-snapshot.sh xcodegen
  ./scripts/ui-snapshot.sh ios-simulators
  ./scripts/ui-snapshot.sh ios-mode-a <output-dir> <simulator-udid> [only-testing]
  ./scripts/ui-snapshot.sh macos-mode-a <output-dir> [only-testing]
  ./scripts/ui-snapshot.sh ios-mode-b <output-dir> <simulator-udid> [only-testing]
EOF
  exit 2
}

if [[ $# -lt 1 ]]; then
  usage
fi

subcommand="$1"
shift

case "$subcommand" in
  android-status)
    url="$(sidecar_url)"
    curl -sS "$url/api/status"
    echo
    ;;

  android-retry)
    url="$(sidecar_url)"
    curl -sS -X POST "$url/__launcher/retry"
    echo
    ;;

  android-render)
    if [[ $# -lt 3 ]]; then
      usage
    fi
    conversation_id="$1"
    output_dir="$2"
    shift 2
    mkdir -p "$output_dir"
    url="$(sidecar_url)"
    payload="$(python3 -c '
import json, sys
print(json.dumps({
    "project_dir": sys.argv[1],
    "reference": "gradle://.?:androidApp@debug",
    "fqns": sys.argv[3:],
    "output_dir": sys.argv[2],
    "wait": True,
}))
' "$REPO_ROOT" "$output_dir" "$@")"
    curl -sS -X POST "$url/api/session" \
      -H "Content-Type: application/json" \
      -H "X-Sidecar-Conversation: $conversation_id" \
      -d "$payload"
    echo
    ;;

  xcodegen)
    xcodegen generate --spec iosApp/project.yml
    ;;

  ios-simulators)
    xcrun simctl list devices available
    ;;

  ios-mode-a)
    if [[ $# -lt 2 || $# -gt 3 ]]; then
      usage
    fi
    output_dir="$1"
    simulator_udid="$2"
    only_testing="${3:-iosAppTests/UIVisualSnapshotTests}"
    mkdir -p "$output_dir"
    TEST_RUNNER_SNAPSHOT_OUTPUT_DIR="$output_dir" \
      SIMCTL_CHILD_SNAPSHOT_OUTPUT_DIR="$output_dir" \
      xcodebuild test \
      -project iosApp/iosApp.xcodeproj \
      -scheme iosApp \
      -destination "platform=iOS Simulator,id=$simulator_udid" \
      -only-testing:"$only_testing" \
      CODE_SIGNING_ALLOWED=NO
    ;;

  macos-mode-a)
    if [[ $# -lt 1 || $# -gt 2 ]]; then
      usage
    fi
    output_dir="$1"
    only_testing="${2:-macosAppTests/UIVisualSnapshotTests}"
    mkdir -p "$output_dir"
    TEST_RUNNER_SNAPSHOT_OUTPUT_DIR="$output_dir" \
      xcodebuild test \
      -project iosApp/iosApp.xcodeproj \
      -scheme macosApp \
      -destination 'platform=macOS,arch=arm64' \
      -only-testing:"$only_testing" \
      CODE_SIGNING_ALLOWED=NO
    ;;

  ios-mode-b)
    if [[ $# -lt 2 || $# -gt 3 ]]; then
      usage
    fi
    output_dir="$1"
    simulator_udid="$2"
    only_testing="${3:-iosAppUITests/UIWindowServerSnapshotUITests}"
    mkdir -p "$output_dir"
    TEST_RUNNER_SNAPSHOT_OUTPUT_DIR="$output_dir" \
      SIMCTL_CHILD_SNAPSHOT_OUTPUT_DIR="$output_dir" \
      xcodebuild test \
      -project iosApp/iosApp.xcodeproj \
      -scheme iosApp \
      -destination "platform=iOS Simulator,id=$simulator_udid" \
      -only-testing:"$only_testing" \
      CODE_SIGNING_ALLOWED=NO
    ;;

  *)
    usage
    ;;
esac
