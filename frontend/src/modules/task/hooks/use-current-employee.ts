/**
 * 当前用户在本项目里的**员工标识**（M08 特有的一处缺口）。
 *
 * ## 为什么需要它，而它可能拿不到
 *
 * `07-ui-pages.md` §4.1 要求任务池提供「我负责的」「我提的」两个快捷筛选按钮
 * （决策 D88），而后端 `GET /tasks` 只有 `assigneeEmployeeId` / `reporterEmployeeId`
 * **两个员工标识参数**——**没有** M07 那样的 `mine: boolean`
 * （M07 的「仅看我相关的」是后端算的）。
 *
 * 因此前端必须自己回答「我是哪个员工」。而：
 *
 * | 事实 | 后果 |
 * |---|---|
 * | 会话里只有 IAM 的 `user.id`（`UserProfile` 没有 `employeeId` 字段） | 需要一次「用户 → 员工」的映射 |
 * | M02 **没有**「当前员工的档案」接口（只有 `GET /organizations/{id}/employees`，必须指定企业） | 无法做「一次请求拿到自己」 |
 * | M06 的 `ProjectMember` **同时带 `userId` 与 `employeeId`** | **在项目上下文里**可以本地匹配出来 |
 *
 * ## 因此本 hook 的结论分两种
 *
 * | 调用位置 | `resolvable` | 表现 |
 * |---|---|---|
 * | 项目内页面（有 `projectId`） | `true` | 从项目成员列表里匹配 `member.userId === String(user.id)` |
 * | 任务池（无 `projectId`） | `false` | **禁用那两个快捷筛选**，并说明原因 |
 *
 * **禁用而不是「点了没反应」，也不是「假装能筛」**：后者会让用户以为
 * 「我名下确实没有任务」，而真相是前端不知道自己是谁。
 *
 * ## 复用 M06 的查询，因此不会多出一次请求
 *
 * 本 hook 的查询参数与 `TaskAssigneeSelect` **逐字相同**
 * （`status: "ACTIVE"`、`page: 1`、`pageSize: 100`），TanStack Query 会复用
 * 同一份缓存——同一个页面上两者不会各发一次请求。
 */
import { useMemberList } from "@/modules/project/hooks/use-project-members";

import { useAuthStore } from "@/modules/iam/auth/auth-store";

/** 成员候选集上限（与 `TaskAssigneeSelect` 一致，用于共享缓存）。 */
const MEMBER_LIMIT = 100;

/** {@link useCurrentEmployeeId} 的返回值。 */
export interface CurrentEmployee {
  /** 当前用户在本项目里的员工标识；`null` 表示未知（不可解析或不在成员里）。 */
  employeeId: number | null;
  /** 是否仍在解析。 */
  loading: boolean;
  /**
   * 是否**有能力**解析。
   *
   * 为 `false` 时调用方应禁用「我负责的 / 我提的」并显示 {@link reason}
   * ——而不是把它们渲染成可点但永远筛不出东西的按钮。
   */
  resolvable: boolean;
  /** 不可解析 / 未匹配到时的说明文案。 */
  reason: string;
}

/**
 * 解析「我是这个项目里的哪个员工」。
 *
 * @param projectId 项目标识；`null` 表示没有项目上下文（任务池），此时不可解析
 */
export function useCurrentEmployeeId(projectId: number | null): CurrentEmployee {
  const user = useAuthStore((state) => state.user);
  const userId = user === null ? null : String(user.id);

  const enabled = projectId !== null && Number.isFinite(projectId) && projectId > 0;

  const members = useMemberList(projectId ?? 0, {
    status: "ACTIVE",
    page: 1,
    pageSize: MEMBER_LIMIT,
  });

  if (!enabled) {
    return {
      employeeId: null,
      loading: false,
      resolvable: false,
      reason:
        "「我负责的 / 我提的」需要先知道你是哪个员工，而任务池跨多个项目、无法一次确定。" +
        "请先按「项目」筛选，或改用「负责人」选择器。",
    };
  }

  if (members.isLoading) {
    return { employeeId: null, loading: true, resolvable: true, reason: "正在解析你的员工身份…" };
  }

  if (members.isError) {
    return {
      employeeId: null,
      loading: false,
      resolvable: false,
      reason: "项目成员加载失败（M06 可能不可用），暂时无法确定你的员工身份。",
    };
  }

  const rows = members.data?.records ?? [];
  const mine = rows.find((member) => member.userId === userId);

  if (mine === undefined) {
    return {
      employeeId: null,
      loading: false,
      resolvable: false,
      reason:
        "你不在这个项目的成员列表里（或账号尚未绑定员工），因此「我负责的 / 我提的」无法使用。",
    };
  }

  return { employeeId: mine.employeeId, loading: false, resolvable: true, reason: "" };
}
