import { spawn } from "node:child_process";
import { createRequire } from "node:module";
import { fileURLToPath } from "node:url";

const require = createRequire(import.meta.url);
const child = spawn(process.execPath, [
  require.resolve("next/dist/bin/next"), "dev", "--hostname", "127.0.0.1",
  "--experimental-https", ...process.argv.slice(2),
], {
  cwd: fileURLToPath(new URL("../", import.meta.url)),
  stdio: "inherit",
  env: { ...process.env, QUINNBANK_SESSION_PILOT: "true", NEXT_TELEMETRY_DISABLED: "1" },
});

child.on("error", () => {
  console.error("Could not start the local session frontend.");
  process.exitCode = 1;
});
child.on("exit", (code) => { process.exitCode = code ?? 1; });
