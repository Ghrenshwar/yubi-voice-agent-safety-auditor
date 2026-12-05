import { defineConfig } from "vite";

const isVercelBuild = process.env.VERCEL === "1";

export default defineConfig({
  esbuild: { jsx: "automatic" },
  build: {
    outDir: isVercelBuild ? "dist" : "../src/main/resources/static",
    emptyOutDir: true,
    sourcemap: false,
  },
  server: {
    proxy: {
      "/api": "http://localhost:8080",
      "/actuator": "http://localhost:8080",
    },
  },
});
