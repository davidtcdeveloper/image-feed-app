/** Unit tests for Antigravity TypeScript lifecycle hook scripts. */

import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import test from "node:test";
import { fileURLToPath } from "node:url";

import { splitShellSegments, tokenizeShell } from "./shell_parser.ts";

const HOOKS_DIR = path.dirname(fileURLToPath(import.meta.url));

function runHook(
  scriptName: string,
  payload: Record<string, unknown>,
  extraArgs: string[] = [],
): Record<string, unknown> {
  const res = spawnSync(process.execPath, [path.join(HOOKS_DIR, scriptName), ...extraArgs], {
    input: JSON.stringify(payload),
    encoding: "utf8",
    timeout: 10000,
  });
  assert.equal(res.status, 0, `${scriptName} exited ${res.status}: ${res.stderr}`);
  assert.equal(res.stderr, "", `${scriptName} emitted unexpected stderr: ${res.stderr}`);
  return JSON.parse(res.stdout) as Record<string, unknown>;
}

function git(root: string, args: string[]): void {
  const res = spawnSync("git", ["-C", root, ...args], { encoding: "utf8" });
  assert.equal(res.status, 0, `git ${args.join(" ")} failed: ${res.stderr}`);
}

function initRepo(): string {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), "agy-hooks-test-"));
  git(root, ["init", "-b", "main"]);
  git(root, ["config", "user.email", "test@example.com"]);
  git(root, ["config", "user.name", "Test User"]);
  git(root, ["config", "commit.gpgsign", "false"]);
  fs.mkdirSync(path.join(root, "specs", "archive"), { recursive: true });
  fs.mkdirSync(path.join(root, "specs", "researches", "archive"), { recursive: true });
  fs.writeFileSync(
    path.join(root, "specs", "steps.md"),
    "| 10 | [Spec 10](archive/10_init.md) |\n",
  );
  fs.writeFileSync(
    path.join(root, "specs", "archive", "10_init.md"),
    "# Spec 10\n**Status:** Implemented (Final)\n## Verification Record\n- ok\n",
  );
  fs.writeFileSync(path.join(root, "AGENTS.md"), "# Agents\n");
  git(root, ["add", "."]);
  git(root, ["commit", "-m", "init"]);
  return root;
}

test("session_start warns when local.properties is missing and stays silent when present", () => {
  const root = initRepo();
  try {
    const res1 = runHook("session_start.ts", { cwd: root });
    assert.ok(Array.isArray(res1.injectSteps));

    fs.writeFileSync(path.join(root, "local.properties"), "sdk.dir=/tmp/sdk\n");
    const res2 = runHook("session_start.ts", { cwd: root });
    assert.deepEqual(res2, {});
  } finally {
    fs.rmSync(root, { recursive: true, force: true });
  }
});

test("guard_file_edit protects immutable archives and blocks colliding spec IDs", () => {
  const root = initRepo();
  try {
    const resEditArchive = runHook("guard_file_edit.ts", {
      cwd: root,
      toolCall: { name: "edit_file", args: { Path: path.join(root, "specs/archive/10_init.md") } },
    });
    assert.equal(resEditArchive.decision, "deny");

    const resNewArchive = runHook("guard_file_edit.ts", {
      cwd: root,
      toolCall: { name: "write_file", args: { Path: path.join(root, "specs/archive/11_new.md") } },
    });
    assert.equal(resNewArchive.decision, "allow");

    const resCollision = runHook("guard_file_edit.ts", {
      cwd: root,
      toolCall: { name: "write_file", args: { Path: path.join(root, "specs/10_dup.md") } },
    });
    assert.equal(resCollision.decision, "deny");
    assert.match(String(resCollision.reason), /11/);

    const resOk = runHook("guard_file_edit.ts", {
      cwd: root,
      toolCall: { name: "write_file", args: { Path: path.join(root, "specs/11_next.md") } },
    });
    assert.equal(resOk.decision, "allow");
  } finally {
    fs.rmSync(root, { recursive: true, force: true });
  }
});

test("guard_command enforces push confirmation, wrappers, and stale xcodegen", () => {
  const root = initRepo();
  try {
    const resPush = runHook("guard_command.ts", {
      cwd: root,
      toolCall: { name: "run_command", args: { CommandLine: "git push origin main" } },
    });
    assert.equal(resPush.decision, "force_ask");

    const resAndroid = runHook("guard_command.ts", {
      cwd: root,
      toolCall: { name: "run_command", args: { CommandLine: "android preview render Foo" } },
    });
    assert.equal(resAndroid.decision, "deny");

    const resEnv = runHook("guard_command.ts", {
      cwd: root,
      toolCall: {
        name: "run_command",
        args: { CommandLine: "FOO=bar ./scripts/ui-snapshot.sh ios-simulators" },
      },
    });
    assert.equal(resEnv.decision, "deny");

    fs.mkdirSync(path.join(root, "iosApp", "iosApp.xcodeproj"), { recursive: true });
    const pbx = path.join(root, "iosApp", "iosApp.xcodeproj", "project.pbxproj");
    const yml = path.join(root, "iosApp", "project.yml");
    fs.writeFileSync(pbx, "old\n");
    fs.writeFileSync(yml, "new\n");
    const nowSec = Date.now() / 1000;
    fs.utimesSync(pbx, nowSec - 10, nowSec - 10);
    fs.utimesSync(yml, nowSec, nowSec);

    const resStale = runHook("guard_command.ts", {
      cwd: root,
      toolCall: { name: "run_command", args: { CommandLine: "xcodebuild -scheme iosApp build" } },
    });
    assert.equal(resStale.decision, "deny");

    const resFresh = runHook("guard_command.ts", {
      cwd: root,
      toolCall: {
        name: "run_command",
        args: {
          CommandLine: "xcodegen generate --spec iosApp/project.yml && xcodebuild -scheme iosApp build",
        },
      },
    });
    assert.equal(resFresh.decision, "allow");
  } finally {
    fs.rmSync(root, { recursive: true, force: true });
  }
});

test("guard_command enforces git add, commit trailers, secrets, archival, and merge collisions", () => {
  const root = initRepo();
  try {
    for (const bad of ["local.properties", "snap.png", ".agents/tmp.txt"]) {
      const target = path.join(root, bad);
      fs.mkdirSync(path.dirname(target), { recursive: true });
      fs.writeFileSync(target, "x");
      const res = runHook("guard_command.ts", {
        cwd: root,
        toolCall: { name: "run_command", args: { CommandLine: `git add ${bad}` } },
      });
      assert.equal(res.decision, "deny", `Expected deny for ${bad}`);
      fs.rmSync(target, { force: true });
    }

    fs.writeFileSync(path.join(root, "README.md"), "# Readme\n");
    git(root, ["add", "README.md"]);

    const resNoTrailer = runHook("guard_command.ts", {
      cwd: root,
      toolCall: { name: "run_command", args: { CommandLine: 'git commit -m "Add readme"' } },
    });
    assert.equal(resNoTrailer.decision, "deny");

    const resWithTrailer = runHook("guard_command.ts", {
      cwd: root,
      toolCall: {
        name: "run_command",
        args: {
          CommandLine: 'git commit -m "Add readme\n\nSpec: specs/archive/10_init.md\nModel: Gemini"',
        },
      },
    });
    assert.equal(resWithTrailer.decision, "allow");

    // Secret scan
    fs.writeFileSync(
      path.join(root, "secret.kt"),
      'val h = "Authorization: Client-ID abcdefghijklmnopqrstuvwxyz123"\n',
    );
    git(root, ["add", "secret.kt"]);
    const resSecret = runHook("guard_command.ts", {
      cwd: root,
      toolCall: {
        name: "run_command",
        args: { CommandLine: 'git commit -m "Test\n\nSpec: specs/archive/10_init.md\nModel: Gemini"' },
      },
    });
    assert.equal(resSecret.decision, "deny");
    git(root, ["reset", "HEAD", "secret.kt"]);
    fs.rmSync(path.join(root, "secret.kt"));

    // Archival completeness: missing specs/steps.md or unchecked criteria
    fs.writeFileSync(
      path.join(root, "specs", "archive", "11_done.md"),
      "# Spec 11\n**Status:** Implemented (Final)\n- [ ] Unchecked\n## Verification Record\n",
    );
    git(root, ["add", "specs/archive/11_done.md"]);
    const resIncompleteArch = runHook("guard_command.ts", {
      cwd: root,
      toolCall: {
        name: "run_command",
        args: { CommandLine: 'git commit -m "Archive\n\nSpec: specs/archive/11_done.md\nModel: Gemini"' },
      },
    });
    assert.equal(resIncompleteArch.decision, "deny");
    git(root, ["reset", "HEAD", "specs/archive/11_done.md"]);
    fs.rmSync(path.join(root, "specs", "archive", "11_done.md"));

    // Merge collision check
    git(root, ["checkout", "-b", "feat"]);
    fs.writeFileSync(path.join(root, "specs", "10_conflict.md"), "# Conflict\n");
    git(root, ["add", "specs/10_conflict.md"]);
    git(root, ["commit", "-m", "conflict"]);
    git(root, ["checkout", "main"]);

    const resMerge = runHook("guard_command.ts", {
      cwd: root,
      toolCall: { name: "run_command", args: { CommandLine: "git merge --no-edit feat" } },
    });
    assert.equal(resMerge.decision, "deny");
  } finally {
    fs.rmSync(root, { recursive: true, force: true });
  }
});

test("stop_hygiene catches broken links and AGENTS.md line cap while respecting continuationActive", () => {
  const root = initRepo();
  try {
    fs.mkdirSync(path.join(root, "wiki"), { recursive: true });
    fs.writeFileSync(path.join(root, "wiki", "test.md"), "[Broken](missing.md)\n");
    const resBroken = runHook("stop_hygiene.ts", { cwd: root, continuationActive: false });
    assert.equal(resBroken.decision, "continue");

    fs.rmSync(path.join(root, "wiki", "test.md"));
    fs.writeFileSync(path.join(root, "AGENTS.md"), Array(76).fill("line").join("\n") + "\n");
    const resTooLong = runHook("stop_hygiene.ts", { cwd: root, continuationActive: false });
    assert.equal(resTooLong.decision, "continue");
    assert.match(String(resTooLong.reason), /76 lines/);

    const resCont = runHook("stop_hygiene.ts", { cwd: root, continuationActive: true });
    assert.equal(resCont.decision, "stop");
  } finally {
    fs.rmSync(root, { recursive: true, force: true });
  }
});

test("claude and codex formats: SessionStart, Edit/Write, apply_patch, Bash, Stop, and auto-detect", () => {
  const root = initRepo();
  try {
    // SessionStart (claude explicit flag)
    const ssMissing = runHook("session_start.ts", { cwd: root }, ["--format=claude"]);
    const ssOut = ssMissing.hookSpecificOutput as Record<string, unknown>;
    assert.equal(ssOut.hookEventName, "SessionStart");
    assert.match(String(ssOut.additionalContext), /local\.properties/);

    fs.writeFileSync(path.join(root, "local.properties"), "sdk.dir=/tmp/sdk\n");
    const ssPresent = runHook("session_start.ts", { cwd: root }, ["--format=codex"]);
    assert.deepEqual(ssPresent, {});

    // PreToolUse Edit/Write (auto-detected snake_case payload without --format)
    const editArchive = runHook("guard_file_edit.ts", {
      hook_event_name: "PreToolUse",
      cwd: root,
      tool_name: "Edit",
      tool_input: { file_path: path.join(root, "specs/archive/10_init.md") },
    });
    const editOut = editArchive.hookSpecificOutput as Record<string, unknown>;
    assert.equal(editOut.permissionDecision, "deny");

    const writeCollision = runHook("guard_file_edit.ts", {
      cwd: root,
      tool_name: "Write",
      tool_input: { file_path: path.join(root, "specs/10_dup.md") },
    });
    assert.equal(
      (writeCollision.hookSpecificOutput as Record<string, unknown>).permissionDecision,
      "deny",
    );

    const validEdit = runHook(
      "guard_file_edit.ts",
      {
        cwd: root,
        tool_name: "Edit",
        tool_input: { file_path: path.join(root, "README.md") },
      },
      ["--format=claude"],
    );
    assert.deepEqual(validEdit, {});

    // Codex apply_patch: *** Update File: archive deny & *** Add File: collision deny
    const patchArchive = runHook(
      "guard_file_edit.ts",
      {
        cwd: root,
        tool_name: "apply_patch",
        tool_input: {
          patch: "*** Begin Patch\n*** Update File: specs/archive/10_init.md\n@@\n*** End Patch\n",
        },
      },
      ["--format=codex"],
    );
    assert.equal(
      (patchArchive.hookSpecificOutput as Record<string, unknown>).permissionDecision,
      "deny",
    );

    const patchCollision = runHook(
      "guard_file_edit.ts",
      {
        cwd: root,
        tool_name: "apply_patch",
        tool_input: {
          patch: "*** Begin Patch\n*** Add File: specs/10_dup.md\n+# Hi\n*** End Patch\n",
        },
      },
      ["--format=codex"],
    );
    assert.equal(
      (patchCollision.hookSpecificOutput as Record<string, unknown>).permissionDecision,
      "deny",
    );

    // PreToolUse Bash (git push -> ask, git commit missing trailers -> deny, safe -> {})
    const bashPush = runHook(
      "guard_command.ts",
      {
        cwd: root,
        tool_name: "Bash",
        tool_input: { command: "git push origin main" },
      },
      ["--format=claude"],
    );
    assert.equal(
      (bashPush.hookSpecificOutput as Record<string, unknown>).permissionDecision,
      "ask",
    );

    const bashCommit = runHook(
      "guard_command.ts",
      {
        cwd: root,
        tool_name: "shell_command",
        tool_input: { command: 'git commit -m "Missing trailers"' },
      },
      ["--format=codex"],
    );
    assert.equal(
      (bashCommit.hookSpecificOutput as Record<string, unknown>).permissionDecision,
      "deny",
    );

    const bashSafe = runHook(
      "guard_command.ts",
      {
        cwd: root,
        tool_name: "Bash",
        tool_input: { command: "git status" },
      },
      ["--format=claude"],
    );
    assert.deepEqual(bashSafe, {});

    // Stop (stop_hook_active false with broken link -> block; stop_hook_active true -> {})
    fs.mkdirSync(path.join(root, "wiki"), { recursive: true });
    fs.writeFileSync(path.join(root, "wiki", "broken.md"), "[Broken](missing.md)\n");
    const stopBlock = runHook("stop_hygiene.ts", {
      hook_event_name: "Stop",
      cwd: root,
      stop_hook_active: false,
    });
    assert.equal(stopBlock.decision, "block");
    assert.match(String(stopBlock.reason), /broken relative link/);

    const stopActive = runHook("stop_hygiene.ts", {
      hook_event_name: "Stop",
      cwd: root,
      stop_hook_active: true,
    });
    assert.deepEqual(stopActive, {});
  } finally {
    fs.rmSync(root, { recursive: true, force: true });
  }
});

test("shell_parser splits unquoted chains and tokenizes quotes/escapes", () => {
  const segs = splitShellSegments('echo "a && b; c" && git commit -m "Title\\n\\nSpec: s\nModel: m"');
  assert.equal(segs.length, 2);
  assert.deepEqual(tokenizeShell(segs[0]), ["echo", "a && b; c"]);
  assert.deepEqual(tokenizeShell('git commit -m "hello \\"world\\""'), [
    "git",
    "commit",
    "-m",
    'hello "world"',
  ]);
});
