#!/usr/bin/env node
/** PreToolUse hook for file edits/writes: immutable archive & spec ID collision guards. */

import fs from "node:fs";
import path from "node:path";

import {
  detectFormat,
  emitPreToolUse,
  existingSpecIds,
  extractToolArgs,
  extractToolName,
  readPayload,
  resolveRepoRoot,
  runGit,
} from "./hook_utils.ts";

const NEW_SPEC_RE = /^specs\/(\d+)_[^/]+\.md$/;
const PATCH_FILE_RE = /^\*\*\* (Update|Add|Delete) File:\s*(.+)$/gm;

function canonicalize(p: string): string {
  const abs = path.resolve(p);
  if (fs.existsSync(abs)) {
    return fs.realpathSync.native(abs);
  }
  const parent = path.dirname(abs);
  if (parent === abs) {
    return abs;
  }
  return path.join(canonicalize(parent), path.basename(abs));
}

interface FileOp {
  rawPath: string;
  isNewWrite: boolean;
}

function collectFileOps(toolName: string, args: Record<string, unknown>): FileOp[] {
  const ops: FileOp[] = [];
  const rawPath =
    (typeof args.Path === "string" && args.Path) ||
    (typeof args.TargetFile === "string" && args.TargetFile) ||
    (typeof args.file_path === "string" && args.file_path) ||
    (typeof args.path === "string" && args.path) ||
    "";

  if (rawPath.trim()) {
    const isNewWrite =
      toolName === "write_file" || toolName === "write_to_file" || toolName === "Write";
    ops.push({ rawPath, isNewWrite });
  }

  const patchText =
    (typeof args.patch === "string" && args.patch) ||
    (typeof args.input === "string" && args.input) ||
    "";
  if (patchText.includes("*** ")) {
    for (const m of patchText.matchAll(PATCH_FILE_RE)) {
      const action = m[1];
      const filePath = m[2].trim();
      if (filePath) {
        ops.push({ rawPath: filePath, isNewWrite: action === "Add" });
      }
    }
  }

  return ops;
}

const payload = readPayload();
const format = detectFormat(payload);
const repoRoot = canonicalize(resolveRepoRoot(payload));
const toolName = extractToolName(payload);
const args = extractToolArgs(payload);

const ops = collectFileOps(toolName, args);
if (ops.length === 0) {
  emitPreToolUse(format, "allow");
}

for (const op of ops) {
  const candidate = path.isAbsolute(op.rawPath) ? op.rawPath : path.join(repoRoot, op.rawPath);
  const target = canonicalize(candidate);
  const relNative = path.relative(repoRoot, target);
  if (relNative.startsWith("..") || path.isAbsolute(relNative)) {
    continue;
  }

  const relPath = relNative.split(path.sep).join("/");

  // Rule A: Immutable Archive Guard
  if (relPath.startsWith("specs/archive/") || relPath.startsWith("specs/researches/archive/")) {
    const tracked = runGit(repoRoot, ["ls-files", "--error-unmatch", relPath]);
    if (fs.existsSync(target) || tracked.rc === 0) {
      emitPreToolUse(
        format,
        "deny",
        `Immutable archive policy: '${relPath}' is frozen and must never be modified (see specs/README.md).`,
      );
    }
    continue;
  }

  // Rule B: Spec ID Collision Guard
  if (op.isNewWrite) {
    const m = NEW_SPEC_RE.exec(relPath);
    if (m && !fs.existsSync(target)) {
      const nn = Number.parseInt(m[1], 10);
      const used = existingSpecIds(repoRoot);
      if (used.has(nn)) {
        const nextId = Math.max(...used) + 1;
        emitPreToolUse(
          format,
          "deny",
          `Spec ID collision: NN=${nn} is already allocated. Use next safe ID: ${nextId}.`,
        );
      }
    }
  }
}

emitPreToolUse(format, "allow");
