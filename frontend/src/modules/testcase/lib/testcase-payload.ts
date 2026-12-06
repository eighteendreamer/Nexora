/**
 * 用例写请求体的构造（<strong>纯函数</strong>）。
 *
 * ## ⚠️ 本文件是 `clearXxx` 规则的**唯一实现**
 *
 * JSON 里「字段缺失」与「字段为 `null`」在后端反序列化后**无法区分**，
 * 因此后端用**显式的 `clearXxx` 标志**表达「清空」：
 *
 * | 用户动作 | 应该发什么 |
 * |---|---|
 * | 没动描述 | **不发** `description`，**不发** `clearDescription` |
 * | 把描述改成别的文字 | 发 `description: "新文字"` |
 * | 把描述清空 | 发 `clearDescription: true`（**不发** `description`） |
 *
 * **写错的后果**（两者都**不报错**）：
 * - 把「没动」当成「清空」→ 用户只改标题，描述被**静默删掉**
 * - 把「清空」当成「没动」→ 用户删掉描述后保存，描述**又回来了**
 *
 * 因此这条规则**不能**写在组件的提交回调里——「新建」与「编辑」
 * 两条路径各判一遍必然分叉，而分叉只会在某个特定操作序列下暴露。
 */

import type {
  TestCaseAutomationStatus,
  TestCaseDetail,
  TestCaseType,
  UpdateTestCasePayload,
} from "../types";

/** 表单里可编辑的文本与分类字段。 */
export interface TestCaseFormValues {
  title: string;
  description: string;
  precondition: string;
  expectedResult: string;
  caseType?: TestCaseType;
  automationStatus?: TestCaseAutomationStatus;
}

/** 可清空字段 → 对应的 `clearXxx` 键名。 */
const CLEAR_KEYS = {
  description: "clearDescription",
  precondition: "clearPrecondition",
  expectedResult: "clearExpectedResult",
} as const;

/**
 * 构造 `PATCH` 的请求体。
 *
 * 对每个可清空字段：
 * - 值**没变** → 不发该字段（也**不发** `clearXxx`）
 * - 值**变成非空** → 发新值
 * - 值**变成空** → 发 `clearXxx: true`
 *
 * ⚠️ `title` **不可清空**（库层 `NOT NULL`），因此它只有「没变 / 变了」两种；
 * 空标题由表单校验拦住，本函数不再判（判两遍会让错误码来源不一致）。
 *
 * ⚠️ **`version` 必须带上**：它是乐观锁的期望版本，缺了后端会跳过校验
 * （表现为「两个人同时改，后写的静默覆盖先写的」）。
 *
 * @param existing 现有用例（提供「原值」与 `version`）
 * @param values   表单值
 * @returns 请求体
 */
export function buildUpdatePayload(
  existing: TestCaseDetail,
  values: TestCaseFormValues,
): UpdateTestCasePayload {
  const payload: UpdateTestCasePayload = { version: existing.version };

  if (values.title !== existing.title) {
    payload.title = values.title;
  }
  applyText(payload, "description", existing.description, values.description);
  applyText(payload, "precondition", existing.precondition, values.precondition);
  applyText(payload, "expectedResult", existing.expectedResult, values.expectedResult);

  if (values.caseType && values.caseType !== (existing.caseType ?? "FUNCTIONAL")) {
    payload.caseType = values.caseType;
  }
  if (
    values.automationStatus &&
    values.automationStatus !== (existing.automationStatus ?? "MANUAL")
  ) {
    payload.automationStatus = values.automationStatus;
  }

  return payload;
}

/**
 * 按「没变 / 变非空 / 变空」三分支填 `PATCH` 请求体（就地修改）。
 *
 * ⚠️ 全空白与空串等价（都表示「用户清空了它」）：
 * 后端也会把全空白归一化为 `null`，因此「发一个全空白」与「发 clearXxx」
 * 结果相同——但**发 clearXxx 更明确**，且请求体里「用户做了什么」一目了然。
 *
 * @param payload  待填的请求体（就地修改）
 * @param field    字段名
 * @param original 原值（`null` 表示原本为空）
 * @param next     表单里的新值（全空白表示用户清空了它）
 */
function applyText(
  payload: UpdateTestCasePayload,
  field: keyof typeof CLEAR_KEYS,
  original: string | null,
  next: string,
): void {
  const normalizedNext = next.trim() === "" ? null : next;
  if (normalizedNext === original) {
    // 值没变：不发这个字段。发回去会让「我改了什么」在请求体里不可读
    return;
  }
  if (normalizedNext === null) {
    // 变空：**必须**用 clearXxx —— 发 `field: null` 后端会当成「不修改」
    payload[CLEAR_KEYS[field]] = true;
    return;
  }
  payload[field] = normalizedNext;
}
