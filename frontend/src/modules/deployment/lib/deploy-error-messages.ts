/**
 * Nexora_Deployment 的展示层错误文案（**只补「然后我该做什么」**）。
 *
 * ## ⚠️⚠️ 它不是后端文案的副本
 *
 * 与 M06–M20 同一纪律（`ROADMAP` §5.2 自检第 4 条）：后端 `DeployErrorCode` 的
 * `message` 已经是一句可读中文，而**它回答不了「我该改哪里」**。
 * 例如「健康检查参数越界」—— 用户需要知道「单次尝试按 30 秒算，重试 × (30+间隔) 不能超 300 秒」。
 *
 * ⚠️ **没有映射的码回落到后端 `message`**（**设计内行为**，不是缺口）。
 *
 * ⚠️ **20 个码里只映射 19 个**：`DEPLOY_STEP_DANGEROUS_COMMAND` **刻意不映射** ——
 * 它发生在**执行期**，那时 HTTP 响应早已是 202；页面上它是**阶段时间线里的一行文本**
 * （由后端写好的中文人话），**不是 API 错误码**。
 */
import { errorCodeOf, type Degradation } from "@/lib/api-client";

/** 环境不存在（404 —— 刻意不区分「不存在」与「跨租户」）。 */
export const DEPLOY_ENVIRONMENT_NOT_FOUND = "DEPLOY_ENVIRONMENT_NOT_FOUND";

/** 租户内环境重名（409）。 */
export const DEPLOY_ENVIRONMENT_NAME_DUPLICATE = "DEPLOY_ENVIRONMENT_NAME_DUPLICATE";

/** 目标不存在 / 已软删（404）。 */
export const DEPLOY_TARGET_NOT_FOUND = "DEPLOY_TARGET_NOT_FOUND";

/** 同环境内目标重名（409 —— 软删后名字释放）。 */
export const DEPLOY_TARGET_NAME_DUPLICATE = "DEPLOY_TARGET_NAME_DUPLICATE";

/** 对停用目标的发布（409）。 */
export const DEPLOY_TARGET_DISABLED = "DEPLOY_TARGET_DISABLED";

/** 名称形状非法（400）。 */
export const DEPLOY_NAME_INVALID = "DEPLOY_NAME_INVALID";

/** 部署目录形状非法（400）。 */
export const DEPLOY_TARGET_PATH_INVALID = "DEPLOY_TARGET_PATH_INVALID";

/** 命令形状非法（400 —— 空 / 超长 / 含 NUL）。 */
export const DEPLOY_TARGET_COMMAND_INVALID = "DEPLOY_TARGET_COMMAND_INVALID";

/** 健康检查参数越界（400）。 */
export const DEPLOY_TARGET_HEALTH_INVALID = "DEPLOY_TARGET_HEALTH_INVALID";

/** 发布不存在（404）。 */
export const DEPLOY_RELEASE_NOT_FOUND = "DEPLOY_RELEASE_NOT_FOUND";

/** 同目标已有活跃发布（409 —— 并发闸门）。 */
export const DEPLOY_RELEASE_ALREADY_ACTIVE = "DEPLOY_RELEASE_ALREADY_ACTIVE";

/** 状态机拒绝（409 —— 含「执行中不能取消」）。 */
export const DEPLOY_RELEASE_STATE_INVALID = "DEPLOY_RELEASE_STATE_INVALID";

/** 自批（409 —— 四眼原则）。 */
export const DEPLOY_SELF_APPROVAL = "DEPLOY_SELF_APPROVAL";

/** `PROTECTED` 环境缺备份命令（400 —— 发起时校验）。 */
export const DEPLOY_BACKUP_REQUIRED = "DEPLOY_BACKUP_REQUIRED";

/** 乐观锁冲突（409）。 */
export const DEPLOY_VERSION_CONFLICT = "DEPLOY_VERSION_CONFLICT";

/** 版本号形状非法（400）。 */
export const DEPLOY_VERSION_LABEL_INVALID = "DEPLOY_VERSION_LABEL_INVALID";

/** 制品引用形状非法（400）。 */
export const DEPLOY_ARTIFACT_REF_INVALID = "DEPLOY_ARTIFACT_REF_INVALID";

/** M10 里服务器不存在（404）。 */
export const DEPLOY_SERVER_NOT_FOUND = "DEPLOY_SERVER_NOT_FOUND";

/** 执行通道不可用（502 —— M10 模块缺失 / 不可达）。 */
export const DEPLOY_EXECUTOR_UNAVAILABLE = "DEPLOY_EXECUTOR_UNAVAILABLE";

/**
 * 错误码 → 展示文案（**19 个**；`DEPLOY_STEP_DANGEROUS_COMMAND` 刻意不在此）。
 *
 * ⚠️ 每条与后端默认文案不同的差异都登记在
 * `frontend/src/guard/error-message-parity.test.ts` 的 `KNOWN_DIFFERENCES`。
 */
export const DEPLOY_ERROR_MESSAGES: Readonly<Record<string, string>> = {
  [DEPLOY_ENVIRONMENT_NOT_FOUND]: "这个部署环境不存在（可能已被删除）—— 刷新页面看看。",
  [DEPLOY_ENVIRONMENT_NAME_DUPLICATE]: "已存在同名环境 —— 换一个名字。",
  [DEPLOY_TARGET_NOT_FOUND]: "这个部署目标不存在（可能已被删除）—— 刷新页面看看。",
  [DEPLOY_TARGET_NAME_DUPLICATE]: "这个环境下已有同名目标 —— 换一个名字。",
  [DEPLOY_TARGET_DISABLED]: "这个部署目标已停用 —— 先启用它再发布。",
  [DEPLOY_NAME_INVALID]: "名称不合法：不能为空、不超过 64 个字符、不能含换行或控制字符。",
  [DEPLOY_TARGET_PATH_INVALID]:
    "部署目录不合法：必须是绝对路径（以 `/` 开头）、不能含 `..`、不能含换行、不超过 512 字符。",
  [DEPLOY_TARGET_COMMAND_INVALID]:
    "命令不合法：部署命令不能为空、所有命令都不能含 NUL 字符、长度不超过配置上限。",
  [DEPLOY_TARGET_HEALTH_INVALID]:
    "健康检查参数越界：重试 1–10 次、间隔 1–60 秒，且「重试 × (30 秒 + 间隔)」不能超过总时长上限。",
  [DEPLOY_RELEASE_NOT_FOUND]: "这条发布不存在 —— 刷新页面看看。",
  [DEPLOY_RELEASE_ALREADY_ACTIVE]:
    "这个目标已有一条未结束的发布（编号见下方消息）—— 先处理它（取消或等它结束）。",
  [DEPLOY_RELEASE_STATE_INVALID]:
    "当前状态不允许这个操作 —— 刷新页面看最新状态（执行中的发布不能取消，结束后可发起回滚）。",
  [DEPLOY_SELF_APPROVAL]: "不能审批自己发起的发布（四眼原则）—— 请让其他人处理。",
  [DEPLOY_BACKUP_REQUIRED]:
    "受保护环境的发布必须先配置备份命令 —— 到「部署目标」页补上备份命令再发起。",
  [DEPLOY_VERSION_CONFLICT]: "这条记录已被他人修改，你的操作尚未生效 —— 刷新后重试。",
  [DEPLOY_VERSION_LABEL_INVALID]: "版本号只允许字母 / 数字 / `.` `_` `+` `-`，且不超过 64 个字符。",
  [DEPLOY_ARTIFACT_REF_INVALID]: "制品引用不能包含空格，且不超过 512 个字符。",
  [DEPLOY_SERVER_NOT_FOUND]:
    "部署目标指向的服务器不存在（可能已在服务器模块里被删除）—— 到「部署目标」页改指向。",
  [DEPLOY_EXECUTOR_UNAVAILABLE]:
    "执行通道当前不可用（服务器模块缺失或不可达）—— 这是平台侧问题，请联系管理员。",
};

/**
 * 把错误转成展示文案（**没有映射时回落后端 `message`**）。
 *
 * @param error 任意错误
 * @returns 文案
 */
export function describeDeployError(error: unknown): string {
  const code = errorCodeOf(error);
  if (code !== null) {
    const mapped = DEPLOY_ERROR_MESSAGES[code];
    if (mapped !== undefined) {
      if (
        code === DEPLOY_RELEASE_ALREADY_ACTIVE &&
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

/** 目标列表用到的降级标识（与后端 `DeployTargetController` 的 `impact` 逐字一致）。 */
export const DEPLOY_SERVER_NAME_UNAVAILABLE_IMPACT = "DEPLOY_SERVER_NAME_UNAVAILABLE";

/**
 * 把「服务器名取不到」的那条降级转成展示文案。
 *
 * ⚠️ 只认**本页用到**的 impact（不是「有降级就提示」）；不认识的 impact **静默跳过**。
 *
 * @param degradations 信封上的降级记录
 * @returns 文案；没有相关降级时 `null`
 */
export function describeServerNameDegradation(
  degradations: readonly Degradation[] | undefined | null,
): string | null {
  const found = degradations?.find(
    (degradation) => degradation.impact === DEPLOY_SERVER_NAME_UNAVAILABLE_IMPACT,
  );
  if (!found) {
    return null;
  }
  return found.hint ?? "服务器模块当前不可用——未取得服务器名称（这不代表服务器不存在）。";
}
