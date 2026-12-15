#!/usr/bin/env node
/** SessionStart hook: warn if local.properties is missing (e.g., fresh git worktree). */

import fs from "node:fs";
import path from "node:path";

import { detectFormat, emitSessionStart, readPayload, resolveRepoRoot } from "./hook_utils.ts";

const payload = readPayload();
const format = detectFormat(payload);
const repoRoot = resolveRepoRoot(payload);

if (fs.existsSync(path.join(repoRoot, "local.properties"))) {
  emitSessionStart(format);
}

const msg =
  `Worktree environment notice: \`local.properties\` is missing in ${repoRoot}. ` +
  'Export `ANDROID_HOME="$HOME/Library/Android/sdk"` or copy/symlink ' +
  "`local.properties` before running `./gradlew` or `xcodebuild` " +
  "(see `.agents/skills/verification-and-linting/SKILL.md`).";

emitSessionStart(format, msg);
