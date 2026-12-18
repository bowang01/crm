import react from "@vitejs/plugin-react";
import { defineConfig } from "vite";

export default defineConfig({
  plugins: [react()],
  // The component library makes the bundle larger than the default limit; load time does not matter for a prototype.
  build: { chunkSizeWarningLimit: 2500 },
});
