import path from "node:path";
import tailwindcss from "@tailwindcss/vite";
import react from "@vitejs/plugin-react";
import { defineConfig } from "vite";

/**
 * Vite 配置。
 *
 * 开发期通过 proxy 把 /api 转发到后端，避免跨域与额外的 CORS 配置。
 * 后端默认端口 8086（8080/8081 已被本机容器占用，见 docs/PROGRESS.md）。
 */
export default defineConfig({
  plugins: [react(), tailwindcss()],
  resolve: {
    alias: {
      "@": path.resolve(import.meta.dirname, "./src"),
    },
  },
  server: {
    port: 5173,
    proxy: {
      "/api": {
        target: process.env.NEXORA_API_TARGET ?? "http://127.0.0.1:8086",
        changeOrigin: true,
      },
    },
  },
});
