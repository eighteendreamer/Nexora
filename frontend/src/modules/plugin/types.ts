/**
 * M23 的数据形状（与后端 `PluginViews` / `PluginRequests` 逐字对应）。
 *
 * ⚠️ 字段叫 `declaredPermissions` 而不是 `permissions` —— 名字里带 `declared`
 * 是为了让人**不必先读文档**就知道它不强制（`01` D2304）。
 */

/** 扩展点（含统计）。 */
export interface ExtensionPoint {
  code: string;
  name: string;
  description: string;
  builtin: boolean;
  pluginCount: number;
  enabledCount: number;
}

/** 插件登记。 */
export interface PluginRegistration {
  id: number;
  pluginId: string;
  name: string;
  version: string;
  author: string;
  apiVersion: string;
  extensionPoint: string;
  implementationClass: string;
  dependencies: string[];
  /** ⚠️ **声明**的权限（不强制） */
  declaredPermissions: string[];
  enabled: boolean;
  validatedAt: string | null;
  validationMessage: string | null;
  lockVersion: number;
  createdAt: string;
}

/** 校验结果（⚠️ 不通过也是 200）。 */
export interface ValidationResult {
  passed: boolean;
  message: string | null;
  checkedAt: string | null;
}
