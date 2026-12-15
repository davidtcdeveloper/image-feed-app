#!/usr/bin/env bash
# Auto-approvable verification entrypoint for Kotlin, Swift, Swift Export, MCP, and Docs.
# Usage:
#   ./scripts/verify.sh kotlin
#   ./scripts/verify.sh swift
#   ./scripts/verify.sh swift-export-audit
#   ./scripts/verify.sh mcp-smoke [macos|ios-sim]
#   ./scripts/verify.sh docs

set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT"

if [[ ! -f "$REPO_ROOT/local.properties" && -z "${ANDROID_HOME:-}" && -d "$HOME/Library/Android/sdk" ]]; then
  export ANDROID_HOME="$HOME/Library/Android/sdk"
fi

usage() {
  cat <<'EOF' >&2
Usage:
  ./scripts/verify.sh kotlin
  ./scripts/verify.sh swift
  ./scripts/verify.sh swift-export-audit
  ./scripts/verify.sh mcp-smoke [macos|ios-sim]
  ./scripts/verify.sh docs
EOF
  exit 2
}

find_ios_simulator_udid() {
  xcrun simctl list devices available -j | python3 -c '
import json, sys
data = json.load(sys.stdin)
for runtime, devices in data.get("devices", {}).items():
    if not runtime.startswith("com.apple.CoreSimulator.SimRuntime.iOS-"):
        continue
    for dev in devices:
        if dev.get("isAvailable", True) and dev.get("udid"):
            if dev.get("state") == "Booted":
                print(dev["udid"])
                sys.exit(0)
for runtime, devices in data.get("devices", {}).items():
    if not runtime.startswith("com.apple.CoreSimulator.SimRuntime.iOS-"):
        continue
    for dev in devices:
        if dev.get("isAvailable", True) and dev.get("udid"):
            print(dev["udid"])
            sys.exit(0)
sys.exit(1)
' 2>/dev/null || true
}

run_kotlin() {
  ./gradlew allTests testDebugUnitTest ktlintCheck detekt detektMetadataCommonMain :androidApp:lintDebug :androidApp:assembleDebug
  ./gradlew -p build-logic :convention:ktlintCheck :convention:test
}

run_swift() {
  ./scripts/ui-snapshot.sh xcodegen
  swiftformat --lint iosApp/iosApp iosApp/iosAppTests iosApp/iosAppUITests iosApp/WidgetExtension
  swiftlint lint --strict iosApp/iosApp iosApp/iosAppTests iosApp/iosAppUITests iosApp/WidgetExtension

  xcodebuild -project iosApp/iosApp.xcodeproj -scheme macosApp \
    -destination 'platform=macOS,arch=arm64' test CODE_SIGNING_ALLOWED=NO

  local udid
  udid="$(find_ios_simulator_udid)"
  if [[ -n "$udid" ]]; then
    xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp \
      -destination "platform=iOS Simulator,id=$udid" test CODE_SIGNING_ALLOWED=NO
  else
    xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp \
      -destination 'generic/platform=iOS Simulator' build CODE_SIGNING_ALLOWED=NO
  fi
}

run_swift_export_audit() {
  python3 -c '
import json, pathlib, sys

shared_allowed = {
    "ExportedKotlinPackages",
    "KotlinRuntimeSupport",
    "KotlinCoroutineSupport",
    "KotlinStdlib",
    "CoreModel",
    "CoreMvi",
    "CoreNetwork",
    "CoreDatabase",
    "FeatureFeed",
    "FeatureDetails",
    "FeatureFavorites",
    "FeatureSearch",
    "FeatureCollections",
    "FeatureProfile",
    "Shared",
    "AndroidxLifecycleLifecycleViewmodel",
    "OrgJetbrainsKotlinxKotlinxCoroutinesCore",
    "OrgJetbrainsKotlinxKotlinxSerializationCore",
}

widget_allowed = {
    "ExportedKotlinPackages",
    "KotlinRuntimeSupport",
    "KotlinCoroutineSupport",
    "KotlinStdlib",
    "CoreModel",
    "WidgetShared",
    "OrgJetbrainsKotlinxKotlinxSerializationCore",
}

def audit_manifest(path_str: str, allowed: set[str]) -> list[str]:
    p = pathlib.Path(path_str)
    if not p.is_file():
        return [f"Missing Swift Export manifest: {path_str}"]
    data = json.loads(p.read_text(encoding="utf-8"))
    names = {m.get("name", "") for m in data.get("modules", [])}
    unexpected = sorted(n for n in names if n and n not in allowed)
    return [f"{path_str}: unexpected Swift Export module(s): {unexpected}"] if unexpected else []

errors = []
for arch in ("macosArm64", "iosSimulatorArm64"):
    shared_manifest = f"shared/build/SwiftExport/{arch}/modules.json"
    widget_manifest = f"shared-widget/build/SwiftExport/{arch}/modules.json"
    if pathlib.Path(shared_manifest).is_file():
        errors.extend(audit_manifest(shared_manifest, shared_allowed))
        shared_swift = pathlib.Path(f"shared/build/SwiftExport/{arch}/files/Shared/Shared.swift")
        if shared_swift.is_file():
            shared_text = shared_swift.read_text(encoding="utf-8")
            for forbidden in ("AgentGraph", "AppGraph"):
                if forbidden in shared_text:
                    errors.append(f"{shared_swift}: disallowed internal symbol {forbidden} exported")
        ser_swift = pathlib.Path(
            f"shared/build/SwiftExport/{arch}/files/OrgJetbrainsKotlinxKotlinxSerializationCore/OrgJetbrainsKotlinxKotlinxSerializationCore.swift"
        )
        if ser_swift.is_file():
            ser_text = ser_swift.read_text(encoding="utf-8")
            for forbidden in ("protocol SerialDescriptor", "protocol Encoder", "protocol Decoder"):
                if forbidden in ser_text:
                    errors.append(f"{ser_swift}: disallowed kotlinx-serialization-core symbol {forbidden!r} leaked")
    if pathlib.Path(widget_manifest).is_file():
        errors.extend(audit_manifest(widget_manifest, widget_allowed))
        widget_swift = pathlib.Path(f"shared-widget/build/SwiftExport/{arch}/files/WidgetShared/WidgetShared.swift")
        if widget_swift.is_file():
            text = widget_swift.read_text(encoding="utf-8")
            for forbidden in ("DailyPhotoCoordinator", "WidgetScope"):
                if forbidden in text:
                    errors.append(f"{widget_swift}: disallowed internal symbol {forbidden} exported")
        widget_ser_swift = pathlib.Path(
            f"shared-widget/build/SwiftExport/{arch}/files/OrgJetbrainsKotlinxKotlinxSerializationCore/OrgJetbrainsKotlinxKotlinxSerializationCore.swift"
        )
        if widget_ser_swift.is_file():
            widget_ser_text = widget_ser_swift.read_text(encoding="utf-8")
            for forbidden in ("protocol SerialDescriptor", "protocol Encoder", "protocol Decoder"):
                if forbidden in widget_ser_text:
                    errors.append(f"{widget_ser_swift}: disallowed kotlinx-serialization-core symbol {forbidden!r} leaked")

if not any(pathlib.Path(f"shared/build/SwiftExport/{a}/modules.json").is_file() for a in ("macosArm64", "iosSimulatorArm64")):
    errors.append("No shared Swift Export modules.json found. Run ./scripts/verify.sh swift first.")
if not any(pathlib.Path(f"shared-widget/build/SwiftExport/{a}/modules.json").is_file() for a in ("macosArm64", "iosSimulatorArm64")):
    errors.append("No shared-widget Swift Export modules.json found. Run ./scripts/verify.sh swift first.")

if errors:
    print("\n".join(errors), file=sys.stderr)
    sys.exit(1)
print("Swift Export surface audit passed.")
'
}

run_mcp_smoke() {
  local target="${1:-macos}"
  if [[ "$target" != "macos" && "$target" != "ios-sim" ]]; then
    echo "Invalid mcp-smoke target: $target (expected macos or ios-sim)" >&2
    exit 2
  fi

  local output
  output="$(printf '%s\n' \
    '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-03-26","capabilities":{},"clientInfo":{"name":"verify-smoke","version":"1.0"}}}' \
    '{"jsonrpc":"2.0","method":"notifications/initialized"}' \
    '{"jsonrpc":"2.0","id":2,"method":"tools/list"}' \
    '{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"list_favorites","arguments":{}}}' \
    | ./scripts/mcp-server.sh "$target")"

  python3 -c '
import json, sys
lines = [l for l in sys.stdin.read().splitlines() if l.strip()]
if len(lines) < 3:
    print(f"Expected >= 3 NDJSON responses, got {len(lines)}", file=sys.stderr)
    sys.exit(1)
ids = set()
for line in lines:
    obj = json.loads(line)
    if "error" in obj:
        print(f"Unexpected JSON-RPC error: {obj}", file=sys.stderr)
        sys.exit(1)
    if "id" in obj:
        ids.add(obj["id"])
if not {1, 2, 3}.issubset(ids):
    print(f"Missing expected response ids {{1, 2, 3}}, got {ids}", file=sys.stderr)
    sys.exit(1)
print("MCP smoke check passed.")
' <<<"$output"
}

run_docs() {
  local agents_lines
  agents_lines="$(wc -l < AGENTS.md | tr -d ' ')"
  if [[ "$agents_lines" -ge 75 ]]; then
    echo "AGENTS.md has $agents_lines lines (must be < 75)" >&2
    exit 1
  fi

  local script_file
  for script_file in scripts/*.sh; do
    bash -n "$script_file"
  done

  python3 -c '
import pathlib, re, sys

root = pathlib.Path(".").resolve()
link_re = re.compile(r"\[[^\]]+\]\(([^)#]+)(?:#[^)]*)?\)")
doc_files = (
    list(pathlib.Path("wiki").glob("*.md"))
    + list(pathlib.Path(".agents/skills").glob("*/SKILL.md"))
    + [pathlib.Path("README.md"), pathlib.Path("AGENTS.md"), pathlib.Path("specs/README.md")]
    + [p for p in pathlib.Path("specs").glob("[0-9]*_*.md")]
)

errors = []
for doc in doc_files:
    if not doc.is_file():
        continue
    text = doc.read_text(encoding="utf-8")
    for raw_target in link_re.findall(text):
        if raw_target.startswith(("http://", "https://", "mailto:", "file://")):
            continue
        resolved = (doc.parent / raw_target).resolve()
        if not resolved.exists():
            errors.append(f"{doc}: broken relative link {raw_target!r}")

stale_tokens = ("iOS 17", "macOS 14", "WidgetShared.framework", "shared.framework", "KSP 2.3.6", "Metro 1.6.0")
living_docs = [
    pathlib.Path("wiki/architecture-and-modules.md"),
    pathlib.Path("wiki/business-rules.md"),
    pathlib.Path("wiki/design-systems-and-navigation.md"),
    pathlib.Path("wiki/performance-and-memory.md"),
    pathlib.Path("README.md"),
] + list(pathlib.Path(".agents/skills").glob("*/SKILL.md"))

for doc in living_docs:
    if not doc.is_file():
        continue
    text = doc.read_text(encoding="utf-8")
    for tok in stale_tokens:
        if tok in text:
            errors.append(f"{doc}: stale token {tok!r}")

if errors:
    print("\n".join(errors), file=sys.stderr)
    sys.exit(1)
agents_count = len(pathlib.Path("AGENTS.md").read_text(encoding="utf-8").splitlines())
print(f"Docs check passed (AGENTS.md={agents_count} lines).")
'
}

if [[ $# -lt 1 ]]; then
  usage
fi

subcommand="$1"
shift

case "$subcommand" in
  kotlin)
    run_kotlin
    ;;
  swift)
    run_swift
    ;;
  swift-export-audit)
    run_swift_export_audit
    ;;
  mcp-smoke)
    run_mcp_smoke "$@"
    ;;
  docs)
    run_docs
    ;;
  *)
    usage
    ;;
esac
