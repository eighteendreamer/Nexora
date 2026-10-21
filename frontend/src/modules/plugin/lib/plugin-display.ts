/**
 * M23 的展示层格式化（`07` §六）。
 *
 * ⚠️ 这里**没有**「状态机」相关的函数：本模块的两个维度（`enabled` / `validated`）
 * 都是布尔，不是状态（`02` §三）。
 */
import type { PluginRegistration } from "../types";

/** 色调（与页面里的 TONE_CLASS 对齐）。 */
export type Tone = "info" | "success" | "danger" | "warning" | "muted";

/** 校验状态（三态）。 */
export type ValidationState = "NEVER" | "PASSED" | "FAILED";

/**
 * 校验状态。
 *
 * @param plugin 登记
 * @returns 状态
 */
export function validationStateOf(plugin: PluginRegistration): ValidationState {
  if (plugin.validatedAt !== null && plugin.validatedAt !== "") {
    return "PASSED";
  }
  return plugin.validationMessage === null ? "NEVER" : "FAILED";
}

/**
 * 校验状态文案（`07` §3.1）。
 *
 * @param state 状态
 * @returns 文案与色调
 */
export function describeValidation(state: ValidationState): { label: string; tone: Tone } {
  switch (state) {
    case "PASSED":
      return { label: "通过", tone: "success" };
    case "FAILED":
      return { label: "不通过", tone: "danger" };
    default:
      return { label: "未校验", tone: "muted" };
  }
}

/**
 * 登记状态文案。
 *
 * ⚠️ 文案用「已登记为可用」而不是「已启用」：后者会让人以为「点一下插件就跑起来了」
 * （`01` D2308：v1 的启用是治理标记）。
 *
 * @param enabled 是否登记为可用
 * @returns 文案与色调
 */
export function describeRegistrationState(enabled: boolean): { label: string; tone: Tone } {
  return enabled
    ? { label: "已登记为可用", tone: "success" }
    : { label: "未登记为可用", tone: "muted" };
}

/**
 * 依赖文案。
 *
 * @param dependencies 依赖
 * @returns 文本（空 → 「无」）
 */
export function describeDependencies(dependencies: string[]): string {
  return dependencies.length === 0 ? "无" : dependencies.join("、");
}

/**
 * ⚠️ 声明的权限文案 —— **必须带限定**。
 *
 * <p>把 `permissions` 显示成「权限」而不加限定，会让用户把它当成运行时边界
 * （`01` D2304：JDK 21 无法强制）。那比不显示更危险。
 *
 * @param declared 声明的权限
 * @returns 文本
 */
export function describeDeclaredPermissions(declared: string[]): string {
  return declared.length === 0 ? "未声明" : declared.join("、");
}

/**
 * apiVersion 文案。
 *
 * @param apiVersion 契约版本
 * @returns 文本
 */
export function describeApiVersion(apiVersion: string): string {
  return `契约 v${apiVersion}`;
}

/**
 * 扩展点统计文案。
 *
 * @param pluginCount  已登记数
 * @param enabledCount 其中可用数
 * @returns 文本
 */
export function describeExtensionPointUsage(pluginCount: number, enabledCount: number): string {
  return pluginCount === 0
    ? "还没有插件登记到这个扩展点"
    : `已登记 ${pluginCount} 个（其中可用 ${enabledCount} 个）`;
}
