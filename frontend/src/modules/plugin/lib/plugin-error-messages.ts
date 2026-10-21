import { errorCodeOf } from "@/lib/api-client";

/**
 * M23 的展示层错误文案（**只补「然后我该做什么」**）。
 *
 * ⚠️ 没有映射的码回落后端 `message`（设计内行为）。
 * ⚠️ 这 11 条与后端 `PluginErrorCode` 逐条对应，由
 * `src/guard/error-message-parity.test.ts` 的 `PLUGIN_` 前缀守着（`O-33` 纪律）。
 */
export const PLUGIN_ERROR_MESSAGES: Record<string, string> = {
  PLUGIN_INVALID_METADATA:
    "插件元数据不合法（编码小写字母开头、版本以数字开头、实现类要带包名、权限写成 资源:动作）。",
  PLUGIN_NOT_FOUND: "插件登记不存在。刷新列表；它可能已被删除。",
  PLUGIN_EXTENSION_POINT_NOT_FOUND: "扩展点不存在。从下拉里选一个（扩展点不能手填）。",
  PLUGIN_ID_DUPLICATE: "已存在同 pluginId 的登记。换个 id，或编辑已有的那个。",
  PLUGIN_ILLEGAL_STATE: "有启用的插件依赖它。先把那些依赖方停用，再来停用/删除它。",
  PLUGIN_VERSION_CONFLICT: "数据已被他人修改。刷新页面拿到最新版本号后重试。",
  PLUGIN_NOT_VALIDATED: "还没校验通过。先点「校验」，通过后才能登记为可用。",
  PLUGIN_API_VERSION_UNSUPPORTED: "不支持的契约版本（当前只支持 1）。",
  PLUGIN_IMPLEMENTATION_NOT_FOUND:
    "实现类不在 classpath 上。核对全限定名（含包名），或先把这个类部署上来。",
  PLUGIN_DEPENDENCY_MISSING: "有依赖的插件还没登记。先登记被依赖的那个。",
  PLUGIN_DEPENDENCY_DISABLED: "有依赖的插件未登记为可用。先把被依赖的那个登记为可用。",
};

/**
 * 把任意错误翻成可操作的中文。
 *
 * @param error 错误
 * @returns 文案
 */
export function describePluginError(error: unknown): string {
  const code = errorCodeOf(error);
  if (code !== null) {
    const mapped = PLUGIN_ERROR_MESSAGES[code];
    if (mapped !== undefined) {
      return mapped;
    }
  }
  if (error instanceof Error) {
    return error.message;
  }
  return "请求未能完成，请稍后重试。";
}
