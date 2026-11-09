import {defineConfig} from "vitest/config";

// Both suites talk to one shared emulator, so files run one at a time.
export default defineConfig({
  test: {
    fileParallelism: false,
    testTimeout: 20_000,
    hookTimeout: 30_000,
    setupFiles: ["test/setup.ts"],
  },
});
