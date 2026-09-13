import js from "@eslint/js";
import globals from "globals";
import reactHooks from "eslint-plugin-react-hooks";
import reactRefresh from "eslint-plugin-react-refresh";
import tseslint from "typescript-eslint";
import prettier from "eslint-config-prettier";

/**
 * ESLint 扁平配置（flat config）。
 *
 * 设计取舍（见工程基座收口方案）：
 * - 不引入 eslint-plugin-react：React 19 下噪音大收益低，Vite 官方模板也不含。
 * - 不引入 prettier-plugin-tailwindcss：会对 15 个 shadcn 组件产生大范围类名重排 diff。
 * - eslint-config-prettier 放最后，关闭所有与 Prettier 冲突的格式类规则。
 */
export default tseslint.config(
  { ignores: ["dist", "node_modules", "coverage"] },
  {
    files: ["**/*.{ts,tsx}"],
    extends: [js.configs.recommended, ...tseslint.configs.recommended],
    languageOptions: {
      ecmaVersion: 2022,
      globals: globals.browser,
    },
    plugins: {
      "react-hooks": reactHooks,
      "react-refresh": reactRefresh,
    },
    rules: {
      "react-hooks/rules-of-hooks": "error",
      "react-hooks/exhaustive-deps": "warn",
      "react-refresh/only-export-components": ["warn", { allowConstantExport: true }],
      // 允许以 _ 前缀显式声明「有意不使用」的变量/参数（如为对齐 mock 签名而保留的占位参数）。
      "@typescript-eslint/no-unused-vars": [
        "error",
        {
          argsIgnorePattern: "^_",
          varsIgnorePattern: "^_",
          caughtErrorsIgnorePattern: "^_",
        },
      ],
    },
  },
  prettier,
);
