/**
 * 优先级选项（来自 M04 的 `PRIORITY` 字典）。
 *
 * ## 为什么优先级不能在前端硬编码
 *
 * 优先级的合法值由**租户的 M04 字典**决定（后端
 * `RequirementPriorityValidator.DICTIONARY_TYPE = "PRIORITY"`），
 * 写入路径会校验取值是否在字典里，不在就返回 400 `REQUIREMENT_PRIORITY_INVALID`。
 * 因此前端**不能**写一份「低 / 中 / 高」的下拉：
 *
 * | 做法 | 后果 |
 * |---|---|
 * | 前端硬编码三个选项 | 租户改了字典（加了「紧急」、删了「低」）后，用户选不到合法值、或选中一个后端不认的值——而后端只会说「优先级不在字典中」 |
 * | **从字典读（本方案）** | 选项与后端校验同源 |
 *
 * ## 跨模块只读复用（不改 M04 的文件）
 *
 * 复用 `@/modules/system/hooks/use-dictionaries` 的 `useDictionaryTypes` /
 * `useDictionaryItems`：它们是**只读**的查询封装，复用它们让「字典怎么取」
 * 只有一份实现，并且**共享同一份缓存**（用户先访问过系统管理页的字典时，
 * 这里不会再发一次请求）。
 *
 * ## 字典不可用时
 *
 * 详情响应里的 `priorityLabel` 会是 `null`（后端在 M04 不可用时降级为
 * 「只给 code 不翻译」）。此时 {@link useRequirementPriorities} 的
 * `unavailable` 为 `true`，界面**禁用优先级选择器**并提示
 * 「字典服务不可用，暂时不能修改优先级」——而不是显示一个空下拉，
 * 让用户以为「这个租户没有优先级」。
 */
import { useDictionaryItems, useDictionaryTypes } from "@/modules/system/hooks/use-dictionaries";

import { REQUIREMENT_PRIORITY_DICTIONARY } from "../types";

/** 一个优先级选项。 */
export interface RequirementPriorityOption {
  /** 提交给后端的取值（字典项的 `code`）。 */
  code: string;
  /** 展示名（字典项的 `label`）。 */
  label: string;
}

/** {@link useRequirementPriorities} 的返回值。 */
export interface RequirementPriorities {
  /** 启用中的优先级选项（按字典的 `sortOrder`）。 */
  options: RequirementPriorityOption[];
  /** 是否仍在加载。 */
  isLoading: boolean;
  /**
   * 是否**拿不到**优先级字典（请求失败，或字典里没有 `PRIORITY` 类型）。
   *
   * 为真时界面必须禁用选择器并说明原因——**不能显示成「没有可选值」**，
   * 那会被理解成「这个租户不需要优先级」。
   */
  unavailable: boolean;
  /** 失败原因（用于展示追踪号）。 */
  error: unknown;
}

/**
 * 读取租户的优先级字典项。
 *
 * 两次链式查询（类型列表 → 该类型的字典项），因为后端只提供
 * `GET /platform/dictionaries` 与 `GET /platform/dictionaries/{typeId}/items`
 * 两个接口，没有「按编码直接取项」的入口。
 */
export function useRequirementPriorities(): RequirementPriorities {
  const typesQuery = useDictionaryTypes();
  const priorityType = typesQuery.data?.find(
    (type) => type.code === REQUIREMENT_PRIORITY_DICTIONARY,
  );
  const itemsQuery = useDictionaryItems(priorityType?.id ?? null);

  const options = (itemsQuery.data ?? [])
    .filter((item) => item.enabled)
    .slice()
    .sort((a, b) => a.sortOrder - b.sortOrder)
    .map((item) => ({ code: item.code, label: item.label }));

  // 「类型列表拿到了但没有 PRIORITY 类型」也是一种不可用：内置字典缺失
  // 说明 M04 的数据没初始化，此时空下拉同样是误导。
  const missingType = typesQuery.isSuccess && priorityType === undefined;

  return {
    options,
    isLoading: typesQuery.isLoading || (priorityType !== undefined && itemsQuery.isLoading),
    unavailable: typesQuery.isError || missingType || itemsQuery.isError,
    error: typesQuery.error ?? itemsQuery.error,
  };
}
