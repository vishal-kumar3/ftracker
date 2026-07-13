import { defineConfig, loadEnv } from "vite";
import { svelte } from "@sveltejs/vite-plugin-svelte";

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), "");
  const syncOrigin = env.VITE_SYNC_ORIGIN || "http://127.0.0.1:8080";
  return {
    plugins: [svelte()],
    server: {
      port: 5173,
      proxy: {
        "/api": { target: syncOrigin, changeOrigin: true },
      },
    },
    build: { outDir: "dist", emptyOutDir: true },
    test: {
      environment: "node",
    },
  };
});
