#!/usr/bin/env node
/** PreToolUse hook for run_command: git safety, trailers, secrets, archives, XcodeGen, wrappers. */

import fs from "node:fs";
import path from "node:path";

import {
  detectFormat,
  emitPreToolUse,
  extractToolArgs,
  readPayload,
  resolveRepoRoot,
  runGit,
  stripCodeFences,
  validateMarkdownFiles,
} from "./hook_utils.ts";
import type { HookFormat } from "./hook_utils.ts";
import { splitShellSegments, tokenizeShell } from "./shell_parser.ts";

const ENV_ASSIGN_RE = /^[A-Za-z_][A-Za-z0-9_]*=.*$/;
const WRAPPER_SCRIPTS = new Set([
  "./scripts/ui-snapshot.sh",
  "scripts/ui-snapshot.sh",
  "./scripts/mcp-server.sh",
  "scripts/mcp-server.sh",
]);
const SPEC_TRAILER_RE = /^Spec:\s+\S+/m;
const MODEL_TRAILER_RE = /^Model:\s+\S+/m;
const SPEC_ARCHIVE_RE = /^specs\/archive\/(\d+)_.*\.md$/;
const RESEARCH_ARCHIVE_RE = /^specs\/researches\/archive\/.*\.md$/;
const SPEC_NAME_NN_RE = /^(\d+)_.*\.md$/;

const SECRET_PATTERNS = [
  /unsplash\.api\.key\s*=\s*["']?[A-Za-z0-9_-]{20,}/,
  /google\.maps\.api\.key\s*=\s*["']?AIza[0-9A-Za-z_-]{20,}/,
  /Authorization:\s*Client-ID\s+(?!.*[\$\\(])(?!(?:YOUR_|TEST|FAKE|DUMMY|REDACTED|PLACEHOLDER))[A-Za-z0-9_-]{20,}/,
];

function deny(format: HookFormat, reason: string): never {
  emitPreToolUse(format, "deny", reason);
}

function stripDotSlash(p: string): string {
  return p.startsWith("./") ? p.slice(2) : p;
}

function isForbiddenPng(filePath: string): boolean {
  return (
    filePath.toLowerCase().endsWith(".png") &&
    !(`/${filePath}`).includes("/res/") &&
    !filePath.startsWith("iosApp/iosApp/Assets.xcassets/")
  );
}

function isForbiddenAgentsScratch(filePath: string): boolean {
  if (!filePath.startsWith(".agents/")) {
    return false;
  }
  if (filePath === ".agents/hooks.json") {
    return false;
  }
  if (filePath.startsWith(".agents/skills/") || filePath.startsWith(".agents/rules/")) {
    return false;
  }
  return true;
}

function isLocalProperties(filePath: string): boolean {
  const norm = stripDotSlash(filePath);
  return norm === "local.properties" || norm.endsWith("/local.properties");
}

function checkGitAdd(format: HookFormat, repoRoot: string, tokens: string[]): void {
  const addArgs = tokens.slice(2);
  const paths: string[] = [];
  let scanAll = false;

  for (const tok of addArgs) {
    if (tok === "-A" || tok === "--all" || tok === ".") {
      scanAll = true;
    } else if (tok.startsWith("-")) {
      continue;
    } else {
      paths.push(stripDotSlash(tok));
    }
  }

  if (scanAll) {
    const statusRes = runGit(repoRoot, ["status", "--porcelain", "-uall"]);
    if (statusRes.rc === 0) {
      for (const line of statusRes.stdout.split(/\r?\n/)) {
        if (line.length < 4) {
          continue;
        }
        let p = line.slice(3).trim().replace(/^"|"$/g, "");
        if (p.includes(" -> ")) {
          p = p.split(" -> ", 2)[1].replace(/^"|"$/g, "");
        }
        paths.push(p);
      }
    }
  }

  for (const p of paths) {
    if (isLocalProperties(p)) {
      deny(format, `Secret protection: refusing to stage '${p}'.`);
    }
    if (isForbiddenPng(p)) {
      deny(format, `Zero Git PNGs policy: refusing to stage '${p}' outside res/ or Assets.xcassets/.`);
    }
    if (isForbiddenAgentsScratch(p)) {
      deny(format, `Workspace hygiene: refusing to stage temporary '.agents/' file '${p}'.`);
    }
  }
}

function extractCommitMessage(
  repoRoot: string,
  tokens: string[],
): { msg: string | null; hasNoEdit: boolean } {
  const messages: string[] = [];
  let hasNoEdit = false;
  let i = 2;

  while (i < tokens.length) {
    const tok = tokens[i];
    if (tok === "--no-edit") {
      hasNoEdit = true;
    } else if ((tok === "-m" || tok === "--message") && i + 1 < tokens.length) {
      messages.push(tokens[i + 1]);
      i += 2;
      continue;
    } else if (tok.startsWith("--message=")) {
      messages.push(tok.slice("--message=".length));
    } else if (tok.startsWith("-m") && tok.length > 2) {
      messages.push(tok.slice(2));
    } else if ((tok === "-F" || tok === "--file") && i + 1 < tokens.length) {
      const rawFile = tokens[i + 1];
      const fpath = path.isAbsolute(rawFile) ? rawFile : path.join(repoRoot, rawFile);
      if (fs.existsSync(fpath) && fs.statSync(fpath).isFile()) {
        messages.push(fs.readFileSync(fpath, "utf8"));
      }
      i += 2;
      continue;
    }
    i += 1;
  }

  return {
    msg: messages.length > 0 ? messages.join("\n\n") : null,
    hasNoEdit,
  };
}

function checkGitCommit(format: HookFormat, repoRoot: string, tokens: string[]): void {
  const { msg, hasNoEdit } = extractCommitMessage(repoRoot, tokens);
  if (msg !== null && !hasNoEdit) {
    if (!SPEC_TRAILER_RE.test(msg) || !MODEL_TRAILER_RE.test(msg)) {
      deny(
        format,
        "Commit message must include `Spec: specs/[archive/]<file>.md` and " +
          "`Model: <human-readable model name>` trailers (see AGENTS.md).",
      );
    }
  }

  const statusRes = runGit(repoRoot, ["diff", "--cached", "--name-status"]);
  if (statusRes.rc !== 0) {
    return;
  }

  const stagedFiles: Array<{ st: string; filePath: string }> = [];
  const stagedPaths = new Set<string>();

  for (const line of statusRes.stdout.split(/\r?\n/)) {
    const parts = line.split("\t");
    if (parts.length < 2) {
      continue;
    }
    const st = parts[0];
    const filePath = parts[parts.length - 1];
    stagedFiles.push({ st, filePath });
    stagedPaths.add(filePath);
  }

  const mdToValidate: string[] = [];
  for (const { st, filePath } of stagedFiles) {
    if (isLocalProperties(filePath)) {
      deny(format, `Secret protection: '${filePath}' must never be committed.`);
    }
    if (st.startsWith("A") || st.startsWith("M") || st.startsWith("R")) {
      if (isForbiddenPng(filePath)) {
        deny(format, `Zero Git PNGs policy: '${filePath}' cannot be committed.`);
      }
      if (isForbiddenAgentsScratch(filePath)) {
        deny(format, `Workspace hygiene: temporary '${filePath}' under .agents/ cannot be committed.`);
      }
      if (filePath.endsWith(".md")) {
        mdToValidate.push(filePath);
      }
    }

    if (
      (filePath.startsWith("specs/archive/") || filePath.startsWith("specs/researches/archive/")) &&
      (st.startsWith("M") || st.startsWith("D"))
    ) {
      deny(format, `Immutable archive policy: cannot modify/delete archived file '${filePath}'.`);
    }

    if (
      (st.startsWith("A") || st.startsWith("R")) &&
      (SPEC_ARCHIVE_RE.test(filePath) || RESEARCH_ARCHIVE_RE.test(filePath))
    ) {
      if (!stagedPaths.has("specs/steps.md")) {
        deny(
          format,
          `Archival completeness: '${filePath}' is archived without staging 'specs/steps.md'.`,
        );
      }
      const full = path.join(repoRoot, filePath);
      if (fs.existsSync(full) && fs.statSync(full).isFile()) {
        const text = fs.readFileSync(full, "utf8");
        const cleaned = stripCodeFences(text);
        if (SPEC_ARCHIVE_RE.test(filePath)) {
          const mStatus = /\*\*Status:\*\*\s*(Implemented \(Final\)|Superseded|Rejected)/.exec(text);
          if (!mStatus) {
            deny(
              format,
              `Archival completeness: '${filePath}' must have ` +
                "**Status:** Implemented (Final) | Superseded | Rejected.",
            );
          }
          if (mStatus[1] === "Implemented (Final)") {
            if (/^\s*-\s+\[\s\]\s+/m.test(cleaned)) {
              deny(
                format,
                `Archival completeness: '${filePath}' still has unchecked '- [ ]' criteria.`,
              );
            }
            if (!cleaned.includes("## Verification Record")) {
              deny(format, `Archival completeness: '${filePath}' is missing '## Verification Record'.`);
            }
          }
        } else if (!/\*\*Status:\*\*\s*(Completed|Superseded|Rejected)/.test(text)) {
          deny(
            format,
            `Archival completeness: '${filePath}' must have ` +
              "**Status:** Completed | Superseded | Rejected.",
          );
        }
      }
    }
  }

  const diffRes = runGit(repoRoot, ["diff", "--cached", "-U0"]);
  if (diffRes.rc === 0) {
    for (const line of diffRes.stdout.split(/\r?\n/)) {
      if (line.startsWith("+") && !line.startsWith("+++")) {
        for (const pat of SECRET_PATTERNS) {
          if (pat.test(line)) {
            deny(
              format,
              "Secret protection: staged diff appears to contain an API key or Client-ID literal.",
            );
          }
        }
      }
    }
  }

  if (mdToValidate.length > 0) {
    const issues = validateMarkdownFiles(repoRoot, mdToValidate);
    if (issues.length > 0) {
      deny(format, `Markdown/doc hygiene check failed:\n- ${issues.join("\n- ")}`);
    }
  }
}

function checkGitMerge(format: HookFormat, repoRoot: string, tokens: string[]): void {
  const curBranch = runGit(repoRoot, ["branch", "--show-current"]);
  if (curBranch.rc !== 0 || curBranch.stdout.trim() !== "main") {
    return;
  }

  let ref = "";
  for (const tok of tokens.slice(2)) {
    if (tok === "--abort" || tok === "--continue" || tok === "--quit") {
      return;
    }
    if (!tok.startsWith("-")) {
      ref = tok;
      break;
    }
  }
  if (!ref) {
    return;
  }

  const addedRes = runGit(repoRoot, [
    "diff",
    "--name-only",
    "--diff-filter=A",
    `main...${ref}`,
    "--",
    "specs/",
    "specs/archive/",
  ]);
  if (addedRes.rc !== 0 || !addedRes.stdout.trim()) {
    return;
  }

  const mainRes = runGit(repoRoot, ["ls-tree", "--name-only", "main", "specs/", "specs/archive/"]);
  if (mainRes.rc !== 0) {
    return;
  }

  const mainByNn = new Map<number, Set<string>>();
  for (const line of mainRes.stdout.split(/\r?\n/)) {
    const name = path.posix.basename(line.trim());
    const m = SPEC_NAME_NN_RE.exec(name);
    if (m) {
      const nn = Number.parseInt(m[1], 10);
      const set = mainByNn.get(nn) ?? new Set<string>();
      set.add(name);
      mainByNn.set(nn, set);
    }
  }

  for (const rawLine of addedRes.stdout.split(/\r?\n/)) {
    const p = rawLine.trim();
    if (!p) {
      continue;
    }
    const name = path.posix.basename(p);
    const m = SPEC_NAME_NN_RE.exec(name);
    if (!m) {
      continue;
    }
    const nn = Number.parseInt(m[1], 10);
    const existing = mainByNn.get(nn);
    if (existing && !existing.has(name)) {
      deny(
        format,
        `Spec ID collision on merge: '${p}' uses NN=${nn}, which is already claimed on main ` +
          `by ${JSON.stringify([...existing].sort())}. Renumber before merging.`,
      );
    }
  }
}

function checkXcodebuild(format: HookFormat, repoRoot: string): void {
  const yml = path.join(repoRoot, "iosApp", "project.yml");
  const pbx = path.join(repoRoot, "iosApp", "iosApp.xcodeproj", "project.pbxproj");
  if (!fs.existsSync(yml) || !fs.existsSync(pbx)) {
    return;
  }
  const st = runGit(repoRoot, ["status", "--porcelain", "--", "iosApp/project.yml"]);
  if (st.rc === 0 && st.stdout.trim()) {
    if (fs.statSync(yml).mtimeMs > fs.statSync(pbx).mtimeMs) {
      deny(
        format,
        "Stale XcodeGen project: `iosApp/project.yml` was modified more recently than " +
          "`project.pbxproj`. Run `xcodegen generate --spec iosApp/project.yml` first.",
      );
    }
  }
}

function extractCommandString(args: Record<string, unknown>): string {
  const raw = args.CommandLine ?? args.command ?? args.cmd;
  if (typeof raw === "string") {
    return raw;
  }
  if (Array.isArray(raw)) {
    return raw
      .map((part) => {
        const s = String(part);
        return /\s/.test(s) ? JSON.stringify(s) : s;
      })
      .join(" ");
  }
  return "";
}

const payload = readPayload();
const format = detectFormat(payload);
const repoRoot = resolveRepoRoot(payload);
const args = extractToolArgs(payload);
const cmd = extractCommandString(args);

if (!cmd.trim()) {
  emitPreToolUse(format, "allow");
}

let sawXcodegen = false;
for (const segment of splitShellSegments(cmd)) {
  const tokens = tokenizeShell(segment);
  if (tokens.length === 0) {
    continue;
  }

  let idx = 0;
  while (idx < tokens.length && ENV_ASSIGN_RE.test(tokens[idx])) {
    idx += 1;
  }
  if (idx > 0 && idx < tokens.length && WRAPPER_SCRIPTS.has(tokens[idx])) {
    deny(
      format,
      `Do not prefix \`${tokens[idx]}\` with inline \`VAR=...\` env vars; pass positional ` +
        "arguments so terminal prefix auto-approval works (AGENTS.md / ui-visual-review).",
    );
  }

  const cmdTokens = idx < tokens.length ? tokens.slice(idx) : tokens;
  const head = path.posix.basename(cmdTokens[0]);

  if (
    head === "android" &&
    cmdTokens.length >= 3 &&
    cmdTokens[1] === "preview" &&
    cmdTokens[2] === "render"
  ) {
    deny(
      format,
      "Never invoke `android preview render` directly; use " +
        "`./scripts/ui-snapshot.sh android-render <conversation-id> <output-dir> <fqn...>` " +
        "(see .agents/skills/ui-visual-review/SKILL.md).",
    );
  }

  if (head === "xcodegen") {
    sawXcodegen = true;
  } else if (head === "xcodebuild" && !sawXcodegen) {
    checkXcodebuild(format, repoRoot);
  } else if (head === "git" && cmdTokens.length >= 2) {
    const sub = cmdTokens[1];
    if (sub === "push") {
      emitPreToolUse(
        format,
        "ask",
        "Remote git push requires explicit user confirmation (AGENTS.md / spec-complete policy).",
      );
    } else if (sub === "add") {
      checkGitAdd(format, repoRoot, cmdTokens);
    } else if (sub === "commit") {
      checkGitCommit(format, repoRoot, cmdTokens);
    } else if (sub === "merge") {
      checkGitMerge(format, repoRoot, cmdTokens);
    }
  }
}

emitPreToolUse(format, "allow");
