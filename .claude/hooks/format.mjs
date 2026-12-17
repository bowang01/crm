// PostToolUse hook: after Claude edits or creates a frontend file, format it with Prettier.
// Runs with node, so it works on Windows, macOS and Linux. Skips silently until Prettier is installed.
// Java files are checked in the backend checks instead (too slow to run per edit).
import { execFileSync } from "node:child_process";
import { existsSync } from "node:fs";
import { join } from "node:path";

let input = "";
for await (const chunk of process.stdin) input += chunk;

let file;
try {
  file = JSON.parse(input)?.tool_input?.file_path;
} catch {
  process.exit(0);
}
if (!file || !/\.(ts|tsx|js|jsx|mjs|json|css|md)$/.test(file)) process.exit(0);

const root = process.env.CLAUDE_PROJECT_DIR ?? process.cwd();
const prettier = [
  join(root, "apps", "web", "node_modules", "prettier", "bin", "prettier.cjs"),
  join(root, "node_modules", "prettier", "bin", "prettier.cjs"),
].find(existsSync);
if (!prettier) process.exit(0);

try {
  execFileSync(process.execPath, [prettier, "--write", file], { stdio: "ignore" });
} catch {
  // A formatting failure must not block Claude
}
process.exit(0);
