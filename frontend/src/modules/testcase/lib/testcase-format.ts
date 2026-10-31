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

import { DEGRADATION_IMPACTS, type Degradation } from "../types";

/**
 * 用例的版本冲突错误码（与后端 `TestCaseErrorCode` 逐字一致）。
 *
 * ⚠️ 三个常量的**标识**由 `guard/error-code-constant-parity.test.ts` 守着
 * （后端改名会红）。此前只有注释里的「逐字一致」这句承诺，没人核对。
 */
export const TEST_CASE_VERSION_CONFLICT = "TEST_CASE_VERSION_CONFLICT";

/**
 * 用例不可写。后端**三条原因共用一个码**（`TestCaseErrorCode` 的类注释：
 * ① 用例已归档；② 所属 M06 项目已归档；③ 所属 M09 测试项目已归档），
 * 具体是哪条由后端 `message` 说明。
 *
 * ⚠️ 2026-10-31 更正：这里原写「容器已归档 / 角色不足」—— **两条都不对**：
 * 「角色不足」不在后端的三种原因里（那是 403 的另一条路径 `PERMISSION_DENIED`）。
 * 过期注释比没有注释更坏：它会让下一个人按「角色不足」去写文案。
 *
 * ⚠️ 本常量目前**零调用方**（与 `TEST_CASE_STEPS_REQUIRED` 同）：用户看到的是后端
 * `message`，本来就已经是可读中文。保留常量是为了「按码做分支」时有稳定的家，
 * 但**别以为它已经在用**。
 */
export const TEST_CASE_NOT_WRITABLE = "TEST_CASE_NOT_WRITABLE";

/** 提交生效时缺少步骤（0 步的草稿）。同上，当前零调用方。 */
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

/**
 * 把降级记录翻译成**给用户看的一句话**（`04-api-contract.md` §1.7）。
 *
 * ## 为什么不直接显示后端的 `hint`
 *
 * 后端的 `hint` 是写给**调用方开发者**的（「项目模块当前不可用，标签名称暂时无法显示」），
 * 里面全是「模块」「标签名称」这类内部词汇。用户真正需要知道的是
 * **「哪一列现在是原始值、为什么」** —— 例如「优先级显示成 `P1` 不是你的配置错了」。
 * 因此这里按 `impact` 给专属文案，`hint` 只在**认不出的影响**上兜底
 * （认得出时不拼接：拼了会把「任务」这类词说两遍，读起来像两件事）。
 *
 * ## 去重
 *
 * 同一次请求里，同一个依赖可能被解析多次（列表每一行都去查一次名字），
 * 适配器会记下**多条相同**的 `dependency|impact`。提示条只该说一次。
 *
 * @param degradations 响应信封里的降级记录（可能为 `undefined`）
 * @returns 一句话；无降级时返回 `null`（调用方据此不渲染提示条）
 */
export function describeDegradations(
  degradations: readonly Degradation[] | undefined,
): string | null {
  if (degradations === undefined || degradations.length === 0) {
    return null;
  }

  const seen = new Set<string>();
  const sentences: string[] = [];

  for (const item of degradations) {
    const key = `${item.dependency}|${item.impact}`;
    if (seen.has(key)) {
      continue;
    }
    seen.add(key);

    const text = sentenceOf(item);
    if (text !== null) {
      sentences.push(text);
    }
  }

  return sentences.length === 0 ? null : sentences.join(" ");
}

/**
 * 单条降级的文案。
 *
 * ⚠️ 文案里的关键词是**被测试钉住**的（`testcase-format.test.ts` 断言
 * 「每一类影响的文案互不相同，且各自含 姓名/标签/需求/任务/优先级/可见」）：
 * 若有人把两条合成一句通用文案，用户又会回到「不知道哪一列坏了」。
 */
function sentenceOf(item: Degradation): string | null {
  switch (item.impact) {
    case DEGRADATION_IMPACTS.VISIBLE_SCOPE_TRUNCATED:
      // ⚠️ 这句必须**如实描述本模块做过什么**：M09 只是拿 M06 给的**部分**项目集合
      //    做 `IN` 过滤，**没有**「只显示与我相关的用例」这一步（用例没有「分配给我」）。
      //    后端 `hint` 里那句「已按「与我相关」过滤」是照 M08 抄的，与本模块行为不符 ——
      //    这里刻意不复述它，改用「只覆盖其中一部分项目 + 怎么拿到完整结果」。
      return "你可见的项目过多，本次列表只覆盖其中一部分项目。请用「项目」筛选器缩小范围后查看完整结果。";
    case DEGRADATION_IMPACTS.EMPLOYEE_READ_FAILED:
      return "人员姓名暂时无法显示，当前显示的是用户标识。";
    case DEGRADATION_IMPACTS.LINK_METADATA_UNRESOLVED:
      return "标签名称暂时无法显示，当前显示的是标签标识。";
    case DEGRADATION_IMPACTS.PROJECT_READ_FAILED:
      return "项目名称暂时无法显示，当前显示的是项目标识。";
    case DEGRADATION_IMPACTS.PROJECT_ROLE_READ_FAILED:
      // `07-ui-pages.md` §6.3 第 2 条：**这一条刻意不提示**。
      // 角色只影响「能不能写」，而 `allowedActions` 已由后端按状态机 + 角色算出，
      // 前端再提示一遍「角色读取失败」只会让用户去查一个他无法处理的内部问题。
      // 真要写而被拒，后端会给 403，那时才有可操作的信息。
      return null;
    case DEGRADATION_IMPACTS.VISIBLE_SCOPE_UNAVAILABLE:
      return "可见项目范围暂时不可用，当前列表可能不完整。";
    case DEGRADATION_IMPACTS.REQUIREMENT_READ_FAILED:
      return "关联需求标题暂时无法显示，当前显示的是需求标识。";
    case DEGRADATION_IMPACTS.TASK_READ_FAILED:
      // ⚠️ 「任务」在本句里只能出现一次：去重用例断言两条相同降级合并后
      //    「任务」恰好出现 1 次。写成「关联任务标题…任务标识」会让它变成 2 次，
      //    看起来像两条不同的提示。
      return "关联任务的标题暂时无法显示，当前显示的是原始标识。";
    case DEGRADATION_IMPACTS.PRIORITY_LABEL_READ_FAILED:
      return "优先级名称暂时无法显示，当前显示的是原始编码。";
    default:
      // 认不出的影响：宁可显示后端 hint，也不要静默（静默降级是本模块反复踩过的坑）
      return item.hint === null || item.hint === "" ? "部分关联信息暂时无法显示。" : item.hint;
  }
}
