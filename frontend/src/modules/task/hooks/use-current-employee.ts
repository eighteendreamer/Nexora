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
import { useAuthStore } from "@/modules/iam/auth/auth-store";
import { useMyEmployee } from "@/modules/organization/hooks/use-employees";
import { useMemberList } from "@/modules/project/hooks/use-project-members";

/** 成员候选集上限（与 `TaskAssigneeSelect` 一致，用于共享缓存）。 */
const MEMBER_LIMIT = 100;

/** {@link useCurrentEmployeeId} 的返回值。 */
export interface CurrentEmployee {
  /** 当前用户的员工标识；`null` 表示未知（尚未绑定或加载失败）。 */
  employeeId: number | null;
  /** 是否仍在解析。 */
  loading: boolean;
  /**
   * 是否**有能力**解析。
   *
   * 为 `false` 时调用方应禁用「我负责的 / 我提的」并显示 {@link reason}。
   */
  resolvable: boolean;
  /** 不可解析 / 未匹配到时的说明文案。 */
  reason: string;
}

/**
 * 解析当前登录用户的员工标识。
 *
 * 优先调用 `GET /organizations/employees/me` 直接按会话账号解析（跨项目任务池也可直接生效），
 * 若接口不可用且存在项目上下文则回退到项目成员列表匹配。
 *
 * @param projectId 可选项目标识，用作回退匹配上下文
 */
export function useCurrentEmployeeId(projectId: number | null): CurrentEmployee {
  const user = useAuthStore((state) => state.user);
  const userId = user === null ? null : String(user.id);

  const myEmployee = useMyEmployee(user !== null);

  const hasProject = projectId !== null && Number.isFinite(projectId) && projectId > 0;
  const members = useMemberList(hasProject ? projectId : 0, {
    status: "ACTIVE",
    page: 1,
    pageSize: MEMBER_LIMIT,
  });

  if (myEmployee.data !== undefined && myEmployee.data !== null) {
    return {
      employeeId: myEmployee.data.id,
      loading: false,
      resolvable: true,
      reason: "",
    };
  }

  if (hasProject) {
    const mine = (members.data?.records ?? []).find((member) => member.userId === userId);
    if (mine !== undefined) {
      return { employeeId: mine.employeeId, loading: false, resolvable: true, reason: "" };
    }
  }

  if (myEmployee.isLoading || (hasProject && members.isLoading)) {
    return { employeeId: null, loading: true, resolvable: true, reason: "正在解析你的员工身份…" };
  }

  if (myEmployee.isError && (!hasProject || members.isError)) {
    return {
      employeeId: null,
      loading: false,
      resolvable: false,
      reason: "员工身份解析失败，暂时无法使用「我负责的 / 我提的」。",
    };
  }

  return {
    employeeId: null,
    loading: false,
    resolvable: false,
    reason: "当前账号尚未在当前租户下绑定员工档案，请先完成入职或员工关联。",
  };
}
