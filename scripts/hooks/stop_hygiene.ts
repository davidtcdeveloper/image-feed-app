#!/usr/bin/env node
/** Stop hook: verify AGENTS.md line cap, markdown links, and .agents/ / PNG hygiene. */

import {
  detectFormat,
  emitStop,
  readPayload,
  resolveRepoRoot,
  runGit,
  validateMarkdownFiles,
} from "./hook_utils.ts";

const SKIP_REASONS = new Set([
  "USER_CANCELED",
  "ERROR",
  "MAX_INVOCATIONS",
  "MAX_FORCED_INVOCATIONS",
  "MAX_TOKEN_BUDGET_EXCEEDED",
]);

const payload = readPayload();
const format = detectFormat(payload);

if (payload.continuationActive || payload.stop_hook_active) {
  emitStop(format);
}
if (payload.terminationReason && SKIP_REASONS.has(payload.terminationReason)) {
  emitStop(format);
}

const repoRoot = resolveRepoRoot(payload);
const statusRes = runGit(repoRoot, ["status", "--porcelain", "-uall"]);
if (statusRes.rc !== 0 || !statusRes.stdout.trim()) {
  emitStop(format);
}

const mdFiles: string[] = [];
const issues: string[] = [];

for (const line of statusRes.stdout.split(/\r?\n/)) {
  if (line.length < 4) {
    continue;
  }
  const xy = line.slice(0, 2);
  let filePath = line.slice(3).trim().replace(/^"|"$/g, "");
  if (filePath.includes(" -> ")) {
    filePath = filePath.split(" -> ", 2)[1].replace(/^"|"$/g, "");
  }

  if (filePath.endsWith(".md") && !xy.includes("D")) {
    mdFiles.push(filePath);
  }

  if (xy === "??") {
    if (
      filePath.startsWith(".agents/") &&
      filePath !== ".agents/hooks.json" &&
      !filePath.startsWith(".agents/skills/") &&
      !filePath.startsWith(".agents/rules/")
    ) {
      issues.push(`Remove temporary untracked '.agents/' file: ${filePath}`);
    }
    if (
      filePath.toLowerCase().endsWith(".png") &&
      !(`/${filePath}`).includes("/res/") &&
      !filePath.startsWith("iosApp/iosApp/Assets.xcassets/")
    ) {
      issues.push(`Remove untracked PNG outside res/ or Assets.xcassets/: ${filePath}`);
    }
  }
}

issues.push(...validateMarkdownFiles(repoRoot, mdFiles));

if (issues.length > 0) {
  emitStop(
    format,
    `Before finishing, please fix these repository hygiene issues:\n- ${issues.join("\n- ")}`,
  );
}

emitStop(format);
