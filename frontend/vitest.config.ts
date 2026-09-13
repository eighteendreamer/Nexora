import { defineConfig, mergeConfig } from "vitest/config";

import viteConfig from "./vite.config.ts";

/**
 * Vitest 配置。
 *
 * 用 mergeConfig 复用 vite.config.ts，保证 @ alias 与 React 插件与开发/构建完全一致，
 * 避免「测试环境与运行环境解析路径不同」造成的假绿或假红。
 *
 * css: false —— 单元测试不处理样式，避免 Tailwind 插件在测试环境做无谓工作。
 */
export default mergeConfig(
  viteConfig,
  defineConfig({
    test: {
      environment: "jsdom",
      setupFiles: ["./src/test/setup.ts"],
      css: false,
      include: ["src/**/*.{test,spec}.{ts,tsx}"],
    },
  }),
);
