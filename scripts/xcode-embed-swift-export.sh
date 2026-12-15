#!/usr/bin/env bash
# Shared Xcode pre-build script for embedding Kotlin Swift Export frameworks.
# Usage: scripts/xcode-embed-swift-export.sh <gradle-task> <guard-env-var>

set -euo pipefail

if [[ $# -ne 2 ]]; then
  echo "Usage: $0 <gradle-task> <guard-env-var>" >&2
  exit 2
fi

gradle_task="$1"
guard_var="$2"

if [[ "${OVERRIDE_KOTLIN_BUILD_IDE_SUPPORTED:-}" == "YES" ]]; then
  echo "Skipping Gradle build task invocation due to OVERRIDE_KOTLIN_BUILD_IDE_SUPPORTED environment variable set to \"YES\""
  exit 0
fi

if [[ -z "${JAVA_HOME:-}" ]] || [[ ! -d "${JAVA_HOME}" ]]; then
  USER_JDK="$(find "$HOME/Library/Java/JavaVirtualMachines" -maxdepth 4 -name "Home" 2>/dev/null | head -n 1 || true)"
  if [[ -n "$USER_JDK" ]] && [[ -d "$USER_JDK" ]]; then
    export JAVA_HOME="$USER_JDK"
  elif [[ -x "/usr/libexec/java_home" ]]; then
    export JAVA_HOME="$(/usr/libexec/java_home 2>/dev/null || true)"
  fi
fi

if [[ -z "${JAVA_HOME:-}" ]] || [[ ! -d "${JAVA_HOME}" ]]; then
  for BREW_JDK in \
    "/opt/homebrew/opt/openjdk/libexec/openjdk.jdk/Contents/Home" \
    "/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home" \
    "/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home"; do
    if [[ -d "$BREW_JDK" ]]; then
      export JAVA_HOME="$BREW_JDK"
      break
    fi
  done
fi

if [[ -n "${JAVA_HOME:-}" ]]; then
  export PATH="$JAVA_HOME/bin:$PATH:/opt/homebrew/bin:/usr/local/bin"
fi

if [[ -z "${!guard_var:-}" ]]; then
  export "${guard_var}=1"
  "$SRCROOT/../gradlew" -p "$SRCROOT/.." "$gradle_task"
fi
