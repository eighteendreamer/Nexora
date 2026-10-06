/**
 * 用例模块的格式化与错误识别辅助。
 *
 * ## 为什么版本冲突的判定放在这里而不是 hook 里
 *
 * 与 M08 的 `lib/task-format.ts` 同一取舍：`isVersionConflict` /
 * `conflictSnapshot` 会被**多个**写操作的错误处理共用，
 * 放在某一个 hook 里会让别处 import 那个 hook 只为拿两个纯函数
 * （而 hook 文件 import 了 TanStack Query，形成不必要的依赖）。
 *
 * ## ⚠️ 为什么不用 `ERROR_CODE`
 *
 * `@/lib/api-client` 的 `ERROR_CODE` 是**平台通用**的那一组
 * （`UNAUTHORIZED` / `FORBIDDEN` / `CONFLICT` / `CONFIRMATION_REQUIRED` …），
 * 里面**没有**模块级的错误码。M09 的 `TEST_CASE_VERSION_CONFLICT`
 * 属于本模块，因此比对**字面量**——与 M08 的 `TASK_VERSION_CONFLICT` 同一做法。
 *
 * ## ⚠️ 为什么必须校验快照的**形状**
 *
 * 跨进程契约的边界上**不能用类型断言**（`as {version: number; status: string}`）：
 * 后端改了形状前端会静默拿到坏值，而坏值**不会报错**——
 * 只表现为「重试一直失败」，排查时先怀疑乐观锁，方向完全错。
 * 因此 {@link conflictSnapshot} 逐字段校验类型，任何一项不符即返回 `null`
 * （调用方退回「刷新详情」这条更保守的路径）。
 */

import { ApiError } from "@/lib/api-client";

/** 用例的版本冲突错误码（与后端 `TestCaseErrorCode` 逐字一致）。 */
export const TEST_CASE_VERSION_CONFLICT = "TEST_CASE_VERSION_CONFLICT";

/** 用例不可写（容器已归档 / 角色不足，后端**共用同一个码**但文案区分）。 */
export const TEST_CASE_NOT_WRITABLE = "TEST_CASE_NOT_WRITABLE";

/** 提交生效时缺少步骤（0 步的草稿）。 */
export const TEST_CASE_STEPS_REQUIRED = "TEST_CASE_STEPS_REQUIRED";

/** 版本冲突时服务端带回的现状快照。 */
export interface ConflictSnapshot {
  version: number;
  status: string;
}

/**
 * 判断一个错误是否为用例的版本冲突（409）。
 *
 * @param error 捕获到的错误
 * @returns 是版本冲突返回 `true`
 */
export function isVersionConflict(error: unknown): boolean {
  return error instanceof ApiError && error.code === TEST_CASE_VERSION_CONFLICT;
}

/**
 * 从错误里取服务端带回的版本冲突快照（**逐字段校验形状**）。
 *
 * 后端的 409 响应 `data` 里带 `{version, status}`——**只含这两个字段**：
 * 失败响应不该把整个用例（含描述、前置条件等调用方可能无权读的字段）交出去。
 *
 * 两条路径**拿不到快照**，此时返回 `null`：
 * 1. 后端的 `concurrent()`（不带数据的那条）——版本条件 UPDATE 影响 0 行时，
 *    冲突行已被别人改成什么样，本连接并不知道。**编一个比不给更糟**：
 *    前端会拿它重试，然后再次失败。
 * 2. 快照形状不符（后端改了契约）——**不能用类型断言硬读**，
 *    否则坏值会被当成版本号。
 *
 * @param error 捕获到的错误
 * @returns 快照；不是版本冲突、没有 `data`、或形状不符时返回 `null`
 */
export function conflictSnapshot(error: unknown): ConflictSnapshot | null {
  if (!isVersionConflict(error)) {
    return null;
  }
  const data = (error as ApiError).data;
  if (typeof data !== "object" || data === null) {
    return null;
  }
  const candidate = data as Record<string, unknown>;
  const version = candidate.version;
  const status = candidate.status;
  if (typeof version !== "number" || typeof status !== "string") {
    return null;
  }
  return { version, status };
}

/**
 * 字节数 → 人类可读。
 *
 * ⚠️ **用 1024 进制**（KiB / MiB），与操作系统和对象存储的显示一致。
 * 用 1000 进制会让「文件管理器显示 1.0 MB、本页显示 1.05 MB」，
 * 而用户会认为其中一个是 Bug。
 *
 * @param bytes 字节数
 * @returns 形如 `1.5 MiB` 的文本
 */
export function formatFileSize(bytes: number): string {
  if (!Number.isFinite(bytes) || bytes < 0) {
    return "—";
  }
  if (bytes < 1024) {
    return `${bytes} B`;
  }
  const units = ["KiB", "MiB", "GiB", "TiB"];
  let value = bytes / 1024;
  let unitIndex = 0;
  while (value >= 1024 && unitIndex < units.length - 1) {
    value /= 1024;
    unitIndex += 1;
  }
  return `${value.toFixed(1)} ${units[unitIndex]}`;
}

/**
 * ISO 时间 → 本地可读文本。
 *
 * @param iso ISO 8601 时间串
 * @returns 形如 `2026-10-01 10:23` 的文本；入参不可解析时返回原值
 */
export function formatDateTime(iso: string | null | undefined): string {
  if (!iso) {
    return "—";
  }
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return iso;
  }
  const pad = (value: number) => String(value).padStart(2, "0");
  return (
    `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}` +
    ` ${pad(date.getHours())}:${pad(date.getMinutes())}`
  );
}

/**
 * 变更记录的一行 → 可读描述。
 *
 * ⚠️ **`oldValue` / `newValue` 是已脱敏的摘要**：后端**不**把用例正文
 * （描述 / 前置条件 / 预期结果）、步骤内容、附件 `storageKey`、版本 `snapshot`
 * 写进变更记录。因此这里直接展示，**不需要**再做一次脱敏
 * （重复脱敏会把「3 个」这类正常值也改掉）。
 *
 * @param changeType 变更分类
 * @param fieldName  字段名（可为 `null`）
 * @param oldValue   旧值（已脱敏）
 * @param newValue   新值（已脱敏）
 * @returns 可读描述
 */
export function describeChange(
  changeType: string,
  fieldName: string | null,
  oldValue: string | null,
  newValue: string | null,
): string {
  if (changeType === "CREATED") {
    return "创建了用例";
  }
  const label = FIELD_LABELS[fieldName ?? ""] ?? fieldName ?? "内容";
  if (oldValue === null && newValue === null) {
    return `${label} 发生了变化`;
  }
  if (oldValue === null) {
    return `${label}：设置为 ${newValue ?? "空"}`;
  }
  if (newValue === null) {
    return `${label}：从 ${oldValue} 清空`;
  }
  return `${label}：${oldValue} → ${newValue}`;
}

/** 字段名 → 中文标签。 */
const FIELD_LABELS: Record<string, string> = {
  title: "标题",
  description: "描述",
  precondition: "前置条件",
  expectedResult: "预期结果",
  priority: "优先级",
  status: "状态",
  steps: "测试步骤",
  testSuiteId: "所属套件",
  requirementId: "关联需求",
  taskId: "关联任务",
  tagIds: "标签",
  linkIds: "外部链接",
  versionNo: "版本号",
};
