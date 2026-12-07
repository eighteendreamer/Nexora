/**
 * Nexora_CICD 的展示层错误文案（**只补「然后我该做什么」**）。
 *
 * ## ⚠️⚠️ 它不是后端文案的副本
 *
 * 与 M06/M07/M08/M12/M13/M17/M20 同一纪律（`ROADMAP` §5.2 自检第 4 条）：
 * 后端 `CiErrorCode` 的 `message` 已经是一句可读中文，而**它回答不了「我该改哪里」**。
 * 例如「流水线定义不合法」—— 用户需要知道「至少要有一个 stage、每 stage 至少一个 step」。
 *
 * ⚠️ **没有映射的码回落到后端 `message`**（**设计内行为**，不是缺口）——
 * 见 {@link describeCiError}。
 *
 * ⚠️ **每一条与后端默认文案不同的差异都登记在
 * `frontend/src/guard/error-message-parity.test.ts` 的 `KNOWN_DIFFERENCES`** ——
 * 两侧的快照都被钉住（O-33 要防的「后端改了、界面没改」）。
 */
import { errorCodeOf, type Degradation } from "@/lib/api-client";

/** 仓库不存在 / 跨租户 / 已软删（404 —— 刻意不区分）。 */
export const CI_REPOSITORY_NOT_FOUND = "CI_REPOSITORY_NOT_FOUND";

/** 对停用仓库的操作（409；⚠️ webhook 外部侧是静默 202）。 */
export const CI_REPOSITORY_DISABLED = "CI_REPOSITORY_DISABLED";

/** 租户内仓库重名（409）。 */
export const CI_REPOSITORY_NAME_DUPLICATE = "CI_REPOSITORY_NAME_DUPLICATE";

/** 流水线不存在 / 跨租户 / 已软删（404）。 */
export const CI_PIPELINE_NOT_FOUND = "CI_PIPELINE_NOT_FOUND";

/** 同仓库内流水线重名（409）。 */
export const CI_PIPELINE_NAME_DUPLICATE = "CI_PIPELINE_NAME_DUPLICATE";

/** 对停用流水线的触发（409 —— 三种触发共用）。 */
export const CI_PIPELINE_DISABLED = "CI_PIPELINE_DISABLED";

/** YAML 解析失败（400 —— message 带行 / 列）。 */
export const CI_YAML_INVALID = "CI_YAML_INVALID";

/** 原文预检命中（400 —— 锚点 / 别名 / 类型标签）。 */
export const CI_YAML_FORBIDDEN_SYNTAX = "CI_YAML_FORBIDDEN_SYNTAX";

/** 语义校验未通过（400）。 */
export const CI_DEFINITION_INVALID = "CI_DEFINITION_INVALID";

/** 运行记录不存在（404）。 */
export const CI_RUN_NOT_FOUND = "CI_RUN_NOT_FOUND";

/** 并发闸门：同流水线已有活跃 run（409 —— message 带在跑 run 的 id）。 */
export const CI_RUN_ALREADY_RUNNING = "CI_RUN_ALREADY_RUNNING";

/** 对终态 run 的非法动作（409）。 */
export const CI_RUN_ALREADY_FINISHED = "CI_RUN_ALREADY_FINISHED";

/** 执行器服务器不存在（404 —— M10 里可能已被删除）。 */
export const CI_RUNNER_SERVER_NOT_FOUND = "CI_RUNNER_SERVER_NOT_FOUND";

/** 乐观锁冲突（409 —— pipeline / repository 的 PATCH 与 DELETE）。 */
export const CI_VERSION_CONFLICT = "CI_VERSION_CONFLICT";

/** 同键的 variable 与 secret 并存（409）。 */
export const CI_SECRET_KEY_CONFLICT = "CI_SECRET_KEY_CONFLICT";

/** 秘密非法（400 —— 键名形状 / 值含非法字符）。 */
export const CI_SECRET_INVALID = "CI_SECRET_INVALID";

/** 变量非法（400 —— 同形状约束）。 */
export const CI_VARIABLE_INVALID = "CI_VARIABLE_INVALID";

/**
 * 展示层文案（**只覆盖「后端 message 不够可操作」的那些**）。
 *
 * 键与 `CiErrorCode` 的枚举名**逐字一致**；
 * 值与后端默认文案的差异逐条登记在守卫测试里（见文件头注释）。
 */
export const CI_ERROR_MESSAGES: Record<string, string> = {
  [CI_REPOSITORY_NOT_FOUND]:
    "仓库不存在（可能已被删除，或不属于当前租户）—— 刷新列表看看，不要反复重试。",
  [CI_REPOSITORY_DISABLED]:
    "这个仓库已停用 —— 到「仓库」页启用它。注意：外部 webhook 侧是静默忽略（返回 202 但不触发），所以「没反应」可能就是这个原因。",
  [CI_REPOSITORY_NAME_DUPLICATE]: "已有同名的仓库 —— 到列表里找到它改，而不是新建第二条。",
  [CI_PIPELINE_NOT_FOUND]: "流水线不存在（可能已被删除，或不属于当前租户）—— 刷新列表看看。",
  [CI_PIPELINE_NAME_DUPLICATE]: "这个仓库下已有同名流水线 —— 到列表里找到它改，而不是新建第二条。",
  [CI_PIPELINE_DISABLED]:
    "流水线已停用 —— 先在详情页启用再触发（手动 / Webhook / 定时三种触发都会被它挡住）。",
  [CI_YAML_INVALID]:
    "YAML 无法解析 —— 消息里带「第 N 行第 M 列」，按位置改；你的编辑内容没有被清空。",
  [CI_YAML_FORBIDDEN_SYNTAX]:
    "平台不支持 YAML 锚点（&）/ 别名（*）/ 类型标签（!!）—— 需要复用时请把写法展开。",
  [CI_DEFINITION_INVALID]:
    "定义不合法：至少要有一个 stage、每个 stage 至少一个 step；步骤名不能重复；触发至少要启用一种。",
  [CI_RUN_NOT_FOUND]: "运行记录不存在（可能已被保留期清理，或不属于当前租户）。",
  [CI_RUN_ALREADY_RUNNING]:
    "这条流水线已有运行中的 run（编号见后端消息）—— 到「运行」列表找到它，等它结束或先取消它。",
  [CI_RUN_ALREADY_FINISHED]:
    "这次运行已经结束了 —— 要再跑一次请用「重试」（它会创建一个新的运行）。",
  [CI_RUNNER_SERVER_NOT_FOUND]:
    "执行器服务器不存在了 —— 到「执行器」页确认它还在（M10 里可能已被删除），再改流水线的执行器。",
  [CI_VERSION_CONFLICT]:
    "这条记录已被他人修改，你的改动尚未保存 —— 点「重新载入」拉取最新定义（未保存的改动会丢失）。",
  [CI_SECRET_KEY_CONFLICT]:
    "这个名字已被变量或秘密占用 —— 两者不能同名（防写错名字的静默陷阱），换一个名字。",
  [CI_SECRET_INVALID]:
    "秘密不合法：键名须形如 ABC_1（大写字母开头，只含大写字母 / 数字 / 下划线）；值不能含换行或 NUL，且不超过上限。",
  [CI_VARIABLE_INVALID]:
    "变量不合法：键名须形如 ABC_1（大写字母开头，只含大写字母 / 数字 / 下划线）；值不能含换行或 NUL，且不超过上限。",
};

/**
 * 把错误转成可展示的文案。
 *
 * ⚠️ 优先用本模块维护的文案（{@link CI_ERROR_MESSAGES}），
 * 没有映射时**回落到后端 `message`** —— 后端是事实来源，前端只补「怎么办」。
 *
 * @param error 错误
 * @returns 展示文案
 */
const APPEND_BACKEND_DETAIL = new Set<string>([
  CI_YAML_INVALID,
  CI_DEFINITION_INVALID,
  CI_RUN_ALREADY_RUNNING,
]);

export function describeCiError(error: unknown): string {
  const code = errorCodeOf(error);
  if (code !== null) {
    const mapped = CI_ERROR_MESSAGES[code];
    if (mapped !== undefined) {
      if (
        APPEND_BACKEND_DETAIL.has(code) &&
        error instanceof Error &&
        error.message.trim() !== "" &&
        error.message !== mapped
      ) {
        return `${mapped}（详情：${error.message}）`;
      }
      return mapped;
    }
  }
  if (error instanceof Error) {
    return error.message;
  }
  return "请求未能完成，请稍后重试。";
}

/** 执行器页用到的降级标识（与后端 `CiRunnerController` 的 `impact` 逐字一致）。 */
export const CI_RUNNERS_UNAVAILABLE_IMPACT = "CI_RUNNERS_UNAVAILABLE";

/**
 * 流水线**列表**用到的降级标识（与后端 `CiPipelineController` 的 `impact` 逐字一致）。
 *
 * ⚠️ 它与 {@link CI_RUNNERS_UNAVAILABLE_IMPACT} 是**两个** impact，虽然同因（M10 不可用）：
 * 前者影响「执行器下拉框选不了」，后者影响「每行的执行器名称显示成 `#id（名称不可用）`」。
 * 2026-10-31 之前前端**连这个常量都没有** —— 后端发了一年，前端一个分支也没写。
 */
export const CI_RUNNER_NAME_UNAVAILABLE_IMPACT = "CI_RUNNER_NAME_UNAVAILABLE";

/**
 * 把「执行器列表取不到」的那条降级转成展示文案。
 *
 * ⚠️ 只认**本页用到**的 impact（不是「有降级就提示」）—— 与 M13 的
 * `describeStorageDegradation` 同一手法；不认识的 impact **静默跳过**。
 *
 * @param degradations 信封上的降级记录
 * @returns 文案；没有相关降级时 `null`
 */
export function describeRunnersDegradation(
  degradations: readonly Degradation[] | undefined | null,
): string | null {
  const found = degradations?.find(
    (degradation) => degradation.impact === CI_RUNNERS_UNAVAILABLE_IMPACT,
  );
  if (!found) {
    return null;
  }
  return found.hint ?? "服务器模块当前不可用——未取得执行器列表（这不代表 M10 里没有服务器）。";
}

/**
 * 把「流水线行的执行器名称取不到」的那条降级转成展示文案。
 *
 * 行内已经写了 `#id（名称不可用）`，但它只说**结果**不说**原因**；
 * 这条文案补的是原因（M10 不可用），与 M15 `describeServerNameDegradation` 同型。
 *
 * @param degradations 流水线列表信封上的降级记录
 * @returns 文案；没有相关降级时 `null`
 */
export function describeRunnerNameDegradation(
  degradations: readonly Degradation[] | undefined | null,
): string | null {
  const found = degradations?.find(
    (degradation) => degradation.impact === CI_RUNNER_NAME_UNAVAILABLE_IMPACT,
  );
  if (!found) {
    return null;
  }
  return found.hint ?? "服务器模块当前不可用——执行器名称未取得（不影响流水线本身）。";
}
