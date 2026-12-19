import react from "@vitejs/plugin-react";
import { defineConfig } from "vitest/config";

export default defineConfig({
  plugins: [react()],
  server: {
    // Same origin as in Docker: /api goes to the backend, so the session cookie just works
    proxy: {
      "/api": "http://localhost:8081",
    },
  },
  test: {
    environment: "jsdom",
    setupFiles: ["src/test/setup.ts"],
    css: false,
    // Several test files render the whole app at once, which can take longer than 5 seconds on a busy machine
    testTimeout: 15000,
  },
});
