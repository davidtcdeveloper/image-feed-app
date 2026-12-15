#!/usr/bin/env node
/** Shared utilities and Antigravity hook contract types. */

import { spawnSync } from "node:child_process";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

export type HookFormat = "antigravity" | "claude" | "codex";

export interface ToolCall {
  id?: string;
  name?: string;
  args?: Record<string, unknown>;
}

export interface HookPayload {
  // Antigravity fields
  conversationId?: string;
  workspacePaths?: string[];
  cwd?: string;
  toolCall?: ToolCall;
  continuationActive?: boolean;
  terminationReason?: string;
  // Claude Code / Codex CLI fields
  hook_event_name?: string;
  session_id?: string;
  tool_name?: string;
  tool_input?: Record<string, unknown>;
  stop_hook_active?: boolean;
}

export interface PreToolUseResult {
  decision: "allow" | "deny" | "ask" | "force_ask";
  reason?: string;
}

export interface SessionStartResult {
  injectSteps?: Array<{ systemMessage: { systemMessage: string } }>;
}

export interface StopResult {
  decision: "stop" | "continue";
  reason?: string;
}

const SPEC_FILENAME_RE = /^(\d+)_.*\.md$/;
const STEPS_LINK_RE = /specs\/(?:archive\/)?(\d+)_/g;
const STEPS_ROW_RE = /^\|\s*(\d+)\s*\|/gm;
const MD_LINK_RE = /\[[^\]]+\]\(([^)]+)\)/g;

export function readPayload(): HookPayload {
  try {
    const raw = fs.readFileSync(0, "utf8");
    if (!raw.trim()) {
      return {};
    }
    const parsed: unknown = JSON.parse(raw);
    return parsed && typeof parsed === "object" && !Array.isArray(parsed)
      ? (parsed as HookPayload)
      : {};
  } catch {
    return {};
  }
}

export function detectFormat(payload: HookPayload, argv: string[] = process.argv): HookFormat {
  for (let i = 0; i < argv.length; i += 1) {
    const arg = argv[i];
    if (arg.startsWith("--format=")) {
      const val = arg.slice("--format=".length);
      if (val === "antigravity" || val === "claude" || val === "codex") {
        return val;
      }
    } else if (arg === "--format" && i + 1 < argv.length) {
      const val = argv[i + 1];
      if (val === "antigravity" || val === "claude" || val === "codex") {
        return val;
      }
    }
  }
  if (
    "hook_event_name" in payload ||
    "tool_name" in payload ||
    "tool_input" in payload ||
    "stop_hook_active" in payload
  ) {
    return "claude";
  }
  return "antigravity";
}

export function extractToolName(payload: HookPayload): string {
  return payload.toolCall?.name ?? payload.tool_name ?? "";
}

export function extractToolArgs(payload: HookPayload): Record<string, unknown> {
  return payload.toolCall?.args ?? payload.tool_input ?? {};
}

export function emit(obj: Record<string, unknown>): never {
  process.stdout.write(`${JSON.stringify(obj)}\n`);
  process.exit(0);
}

export function emitSessionStart(format: HookFormat, message?: string): never {
  if (!message) {
    emit({});
  }
  if (format === "antigravity") {
    emit({ injectSteps: [{ systemMessage: { systemMessage: message } }] });
  }
  emit({
    hookSpecificOutput: {
      hookEventName: "SessionStart",
      additionalContext: message,
    },
  });
}

export function emitPreToolUse(
  format: HookFormat,
  decision: "allow" | "deny" | "ask",
  reason?: string,
): never {
  if (format === "antigravity") {
    if (decision === "allow") {
      emit({ decision: "allow" });
    }
    if (decision === "deny") {
      emit({ decision: "deny", reason });
    }
    emit({ decision: "force_ask", reason });
  }
  if (decision === "allow") {
    emit({});
  }
  emit({
    hookSpecificOutput: {
      hookEventName: "PreToolUse",
      permissionDecision: decision,
      permissionDecisionReason: reason,
    },
  });
}

export function emitStop(format: HookFormat, blockReason?: string): never {
  if (format === "antigravity") {
    if (!blockReason) {
      emit({ decision: "stop" });
    }
    emit({ decision: "continue", reason: blockReason });
  }
  if (!blockReason) {
    emit({});
  }
  emit({ decision: "block", reason: blockReason });
}

export function runGit(
  repoRoot: string,
  args: string[],
): { rc: number; stdout: string; stderr: string } {
  try {
    const res = spawnSync("git", ["-C", repoRoot, ...args], {
      encoding: "utf8",
      timeout: 5000,
    });
    return {
      rc: res.status ?? 1,
      stdout: res.stdout ?? "",
      stderr: res.stderr ?? "",
    };
  } catch (err) {
    return {
      rc: 1,
      stdout: "",
      stderr: err instanceof Error ? err.message : String(err),
    };
  }
}

export function resolveRepoRoot(payload: HookPayload): string {
  let candidate: string | null = null;
  if (typeof payload.cwd === "string" && payload.cwd.trim() && fs.existsSync(payload.cwd)) {
    candidate = payload.cwd;
  } else if (
    Array.isArray(payload.workspacePaths) &&
    payload.workspacePaths.length > 0 &&
    typeof payload.workspacePaths[0] === "string" &&
    fs.existsSync(payload.workspacePaths[0])
  ) {
    candidate = payload.workspacePaths[0];
  }

  if (candidate !== null) {
    const res = runGit(candidate, ["rev-parse", "--show-toplevel"]);
    if (res.rc === 0 && res.stdout.trim()) {
      return res.stdout.trim();
    }
    return candidate;
  }

  const here = path.dirname(fileURLToPath(import.meta.url));
  return path.resolve(here, "../..");
}

export function existingSpecIds(repoRoot: string): Set<number> {
  const ids = new Set<number>();

  // 1. Working tree specs/ and specs/archive/
  for (const folder of ["specs", "specs/archive"]) {
    const dir = path.join(repoRoot, folder);
    if (fs.existsSync(dir) && fs.statSync(dir).isDirectory()) {
      for (const entry of fs.readdirSync(dir)) {
        const m = SPEC_FILENAME_RE.exec(entry);
        if (m) {
          ids.add(Number.parseInt(m[1], 10));
        }
      }
    }
  }

  // 2. main specs/ and specs/archive/
  const mainTree = runGit(repoRoot, ["ls-tree", "--name-only", "main", "specs/", "specs/archive/"]);
  if (mainTree.rc === 0) {
    for (const line of mainTree.stdout.split(/\r?\n/)) {
      const name = path.posix.basename(line.trim());
      const m = SPEC_FILENAME_RE.exec(name);
      if (m) {
        ids.add(Number.parseInt(m[1], 10));
      }
    }
  }

  // 3. main:specs/steps.md
  const stepsRes = runGit(repoRoot, ["show", "main:specs/steps.md"]);
  if (stepsRes.rc === 0) {
    for (const m of stepsRes.stdout.matchAll(STEPS_LINK_RE)) {
      ids.add(Number.parseInt(m[1], 10));
    }
    for (const m of stepsRes.stdout.matchAll(STEPS_ROW_RE)) {
      ids.add(Number.parseInt(m[1], 10));
    }
  }

  // 4. All local branches' specs/
  const branchesRes = runGit(repoRoot, [
    "for-each-ref",
    "--format=%(refname:short)",
    "refs/heads",
  ]);
  if (branchesRes.rc === 0) {
    for (const rawBranch of branchesRes.stdout.split(/\r?\n/)) {
      const branch = rawBranch.trim();
      if (!branch) {
        continue;
      }
      const bRes = runGit(repoRoot, ["ls-tree", "--name-only", branch, "specs/"]);
      if (bRes.rc === 0) {
        for (const line of bRes.stdout.split(/\r?\n/)) {
          const name = path.posix.basename(line.trim());
          const m = SPEC_FILENAME_RE.exec(name);
          if (m) {
            ids.add(Number.parseInt(m[1], 10));
          }
        }
      }
    }
  }

  return ids;
}

export function stripCodeFences(text: string): string {
  const outLines: string[] = [];
  let inFence = false;
  let fenceChar = "";

  for (const line of text.split(/\r?\n/)) {
    const trimmed = line.trimStart();
    if (!inFence) {
      if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
        inFence = true;
        fenceChar = trimmed.slice(0, 3);
        continue;
      }
      outLines.push(line);
    } else if (trimmed.startsWith(fenceChar)) {
      inFence = false;
      fenceChar = "";
    }
  }
  return outLines.join("\n");
}

export function validateMarkdownFiles(repoRoot: string, relPaths: string[]): string[] {
  const issues: string[] = [];
  const seen = new Set<string>();

  for (const rawRel of relPaths) {
    const rel = rawRel.trim();
    if (!rel || seen.has(rel)) {
      continue;
    }
    seen.add(rel);

    const full = path.join(repoRoot, rel);
    if (!fs.existsSync(full) || !fs.statSync(full).isFile()) {
      continue;
    }

    let text = "";
    try {
      text = fs.readFileSync(full, "utf8");
    } catch {
      continue;
    }

    if (rel === "AGENTS.md") {
      const trimmedEnd = text.replace(/\r?\n$/, "");
      const lineCount = trimmedEnd === "" ? 0 : trimmedEnd.split(/\r?\n/).length;
      if (lineCount > 75) {
        issues.push(`AGENTS.md has ${lineCount} lines (max 75 allowed).`);
      }
    }

    const isGoverned =
      rel === "AGENTS.md" ||
      rel === "README.md" ||
      rel.startsWith("wiki/") ||
      rel.startsWith("specs/") ||
      rel.startsWith(".agents/skills/");
    if (!(isGoverned && rel.endsWith(".md"))) {
      continue;
    }

    const cleaned = stripCodeFences(text);
    if (cleaned.includes("file:///Users/")) {
      issues.push(`${rel} contains machine-specific 'file:///Users/' link.`);
    }

    const mdDir = path.dirname(full);
    for (const m of cleaned.matchAll(MD_LINK_RE)) {
      const rawTarget = m[1].trim();
      if (!rawTarget) {
        continue;
      }
      if (
        rawTarget.startsWith("http://") ||
        rawTarget.startsWith("https://") ||
        rawTarget.startsWith("mailto:") ||
        rawTarget.startsWith("#") ||
        rawTarget.startsWith("conversation://")
      ) {
        continue;
      }
      if (rawTarget.includes("<") || rawTarget.includes(">") || rawTarget.includes("*")) {
        continue;
      }
      const hashIdx = rawTarget.indexOf("#");
      const targetNoAnchor = (hashIdx >= 0 ? rawTarget.slice(0, hashIdx) : rawTarget).trim();
      if (!targetNoAnchor) {
        continue;
      }
      let decoded = targetNoAnchor;
      try {
        decoded = decodeURIComponent(targetNoAnchor);
      } catch {
        // Keep raw target if malformed percent encoding
      }
      const resolved = path.resolve(mdDir, decoded);
      if (!fs.existsSync(resolved)) {
        issues.push(`${rel} has broken relative link: '${rawTarget}'.`);
      }
    }
  }

  return issues;
}
