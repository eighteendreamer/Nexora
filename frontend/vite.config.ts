import path from "node:path";
import tailwindcss from "@tailwindcss/vite";
import react from "@vitejs/plugin-react";
import { defineConfig } from "vite";

/**
 * Vite 配置。
 *
 * 开发期通过 proxy 把 /api 与 /ws 转发到后端，避免跨域与额外的 CORS 配置。
 * 后端默认端口 8086（8080/8081 已被本机容器占用，见 docs/PROGRESS.md）。
 *
 * ## ⚠️ `/ws` 必须单独转发（M10 引入）
 *
 * 在线终端的 WebSocket 路径是 `/ws/servers/{id}/terminal`，
 * 它**不带 `/api/v1` 前缀** —— 只转发 `/api` 会让终端页在开发环境连不上。
 *
 * 而且它需要 `ws: true`：Vite 的 proxy 默认**不代理 WebSocket 升级请求**，
 * 漏掉它的表现是「HTTP 接口都正常，只有终端一直连不上」
 * （控制台报 `WebSocket connection failed`，而网络面板里看不到那条请求）。
 *
 * 生产环境两者**同源**，因此看不出这个问题 —— 它只在开发期出现。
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
      "/ws": {
        target: process.env.NEXORA_API_TARGET ?? "http://127.0.0.1:8086",
        changeOrigin: true,
        ws: true,
      },
    },
  },
});
