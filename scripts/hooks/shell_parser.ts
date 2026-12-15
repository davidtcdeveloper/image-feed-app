/** Quote-aware shell command segmenter and POSIX-style tokenizer. */

export function splitShellSegments(cmd: string): string[] {
  const segments: string[] = [];
  let buf = "";
  let inSingle = false;
  let inDouble = false;
  let i = 0;

  while (i < cmd.length) {
    const ch = cmd[i];
    if (ch === "\\" && !inSingle) {
      buf += ch;
      if (i + 1 < cmd.length) {
        buf += cmd[i + 1];
        i += 2;
        continue;
      }
      i += 1;
      continue;
    }
    if (ch === "'" && !inDouble) {
      inSingle = !inSingle;
      buf += ch;
      i += 1;
      continue;
    }
    if (ch === '"' && !inSingle) {
      inDouble = !inDouble;
      buf += ch;
      i += 1;
      continue;
    }
    if (!inSingle && !inDouble) {
      if (ch === ";" || ch === "\n") {
        const seg = buf.trim();
        if (seg) {
          segments.push(seg);
        }
        buf = "";
        i += 1;
        continue;
      }
      const two = cmd.slice(i, i + 2);
      if (two === "&&" || two === "||") {
        const seg = buf.trim();
        if (seg) {
          segments.push(seg);
        }
        buf = "";
        i += 2;
        continue;
      }
    }
    buf += ch;
    i += 1;
  }

  const tail = buf.trim();
  if (tail) {
    segments.push(tail);
  }
  return segments;
}

export function tokenizeShell(segment: string): string[] {
  const tokens: string[] = [];
  let cur = "";
  let hasToken = false;
  let inSingle = false;
  let inDouble = false;
  let i = 0;

  while (i < segment.length) {
    const ch = segment[i];
    if (inSingle) {
      if (ch === "'") {
        inSingle = false;
      } else {
        cur += ch;
      }
      hasToken = true;
      i += 1;
      continue;
    }
    if (inDouble) {
      if (ch === "\\") {
        if (i + 1 < segment.length) {
          const next = segment[i + 1];
          if (next === '"' || next === "\\" || next === "$" || next === "`" || next === "\n") {
            if (next !== "\n") {
              cur += next;
            }
            i += 2;
            hasToken = true;
            continue;
          }
        }
        cur += ch;
        hasToken = true;
        i += 1;
        continue;
      }
      if (ch === '"') {
        inDouble = false;
      } else {
        cur += ch;
      }
      hasToken = true;
      i += 1;
      continue;
    }

    if (ch === "\\") {
      if (i + 1 < segment.length) {
        if (segment[i + 1] !== "\n") {
          cur += segment[i + 1];
          hasToken = true;
        }
        i += 2;
        continue;
      }
      i += 1;
      continue;
    }
    if (ch === "'") {
      inSingle = true;
      hasToken = true;
      i += 1;
      continue;
    }
    if (ch === '"') {
      inDouble = true;
      hasToken = true;
      i += 1;
      continue;
    }
    if (ch === " " || ch === "\t" || ch === "\n" || ch === "\r") {
      if (hasToken) {
        tokens.push(cur);
        cur = "";
        hasToken = false;
      }
      i += 1;
      continue;
    }

    cur += ch;
    hasToken = true;
    i += 1;
  }

  if (hasToken) {
    tokens.push(cur);
  }
  return tokens;
}
