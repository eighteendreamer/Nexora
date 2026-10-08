import { Input } from "@/components/ui/input";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { useMemberList } from "@/modules/project/hooks/use-project-members";

import { displayEmployeeName } from "../lib/task-format";

/**
 * 负责人选择器（**数据源是 M06 的项目成员，不是 M02 的员工**）。
 *
 * ## 为什么用成员而不是员工
 *
 * 后端 `TaskAssignGuard` 会校验「负责人必须是项目成员」，否则返回 409
 * `TASK_ASSIGNEE_NOT_PROJECT_MEMBER`。若这里列的是**企业全体在职员工**
 * （M02 的接口），用户会看到一个必然失败的列表，并在提交后收到 409
 * ——那是最没必要的一次往返。
 *
 * 因此候选集来自 `GET /projects/{projectId}/members`（M06）。
 * **M08 不提供「项目成员列表」接口**（那是 M06 的，`07-ui-pages.md` §5.3 已写明），
 * 这里只是复用它的查询封装，因而**共享同一份缓存**。
 *
 * ## 为什么没有「按姓名搜索」输入框
 *
 * M06 的成员接口支持 `keyword`（服务端解析姓名后在内存里过滤，决策 D60），
 * 但成员上限 500、一页可取全，且这里的候选集是「项目成员」而非「全公司员工」。
 * 再加一个搜索框会让单选选择器多一层交互（两个控件才能选一个人），
 * 而收益很小。因此只取第一页（100 条）并在超出时**如实提示**
 * ——不静默截断。
 *
 * ## 负责人已被移出项目时
 *
 * 详情响应带 `assigneeActive`。为 `false` 时调用方把该员工标识传给
 * `inactiveAssigneeId`，本组件会**保留该选项**并标注「已不在项目内」：
 * 直接丢弃会让「取消负责人」这个操作无从下手（下拉里找不到当前值）。
 */
export interface TaskAssigneeSelectProps {
  /** 项目标识；`null` 时选择器禁用（拿不到成员列表）。 */
  projectId: number | null;
  /** 当前负责人的员工标识。 */
  value: number | null;
  onChange: (employeeId: number | null) => void;
  /** 额外的禁用条件（如项目已归档、无 `task:assign` 权限）。 */
  disabled?: boolean;
  /** 触发器的 id（供 `Label` 关联）。 */
  id?: string;
  /** 「不设置」选项的文案；传 `undefined` 时不提供该选项。 */
  emptyOptionLabel?: string;
  /** 当前负责人已不在项目内时传入其员工标识（用于保留选项并标注）。 */
  inactiveAssigneeId?: number | null;
}

/**
 * 「不设置」的哨兵值。
 *
 * 不能直接用空字符串：Radix 的 `SelectItem` **不接受空字符串作为 value**
 * （会在运行时抛错）。这与 M06 的成员选择器处理「全部」是同一做法。
 */
const NO_ASSIGNEE = "__none__";

/** 成员候选集上限（后端 `pageSize` 上限 100）。 */
const MEMBER_LIMIT = 100;

export function TaskAssigneeSelect({
  projectId,
  value,
  onChange,
  disabled = false,
  id,
  emptyOptionLabel,
  inactiveAssigneeId = null,
}: TaskAssigneeSelectProps) {
  const enabled = projectId !== null && Number.isFinite(projectId) && projectId > 0;

  const members = useMemberList(projectId ?? 0, {
    status: "ACTIVE",
    page: 1,
    pageSize: MEMBER_LIMIT,
  });

  if (!enabled) {
    return (
      <div className="space-y-2">
        <Input
          id={id}
          disabled
          placeholder="请先选择项目"
          title="负责人从项目成员中选择，因此需要先确定项目"
        />
        <p className="text-xs text-muted-foreground">
          先确定「项目」，才能列出该项目的成员——负责人必须是项目成员，否则后端会拒绝。
        </p>
      </div>
    );
  }

  const rows = members.data?.records ?? [];
  const total = members.data?.total ?? 0;
  const possiblyTruncated = total > rows.length;

  /** 当前值是否在候选集里（决定是否要额外渲染一行「当前值」）。 */
  const valueInList = value !== null && rows.some((member) => member.employeeId === value);
  const valueIsInactive = value !== null && !valueInList && inactiveAssigneeId === value;

  return (
    <div className="space-y-2">
      <Select
        value={value === null ? NO_ASSIGNEE : String(value)}
        disabled={disabled || members.isLoading}
        onValueChange={(next) => onChange(next === NO_ASSIGNEE ? null : Number(next))}
      >
        <SelectTrigger id={id} className="w-full">
          <SelectValue placeholder="选择负责人" />
        </SelectTrigger>
        <SelectContent className="max-h-72">
          {emptyOptionLabel !== undefined ? (
            <SelectItem value={NO_ASSIGNEE}>{emptyOptionLabel}</SelectItem>
          ) : null}

          {/* 当前值不在候选集里：保留它，否则用户无法「保持现状」或「改成别人」 */}
          {value !== null && !valueInList ? (
            <SelectItem value={String(value)}>
              <span className="font-mono text-xs">员工 #{value}</span>
              <span className="ml-2 text-xs text-muted-foreground">
                {valueIsInactive ? "（已不在项目内）" : "（不在当前候选列表里）"}
              </span>
            </SelectItem>
          ) : null}

          {rows.map((member) => (
            <SelectItem key={member.id} value={String(member.employeeId)}>
              {displayEmployeeName(member.employeeId)}
              <span className="ml-2 text-xs text-muted-foreground">{member.role}</span>
              {member.departmentName === null ? null : (
                <span className="ml-2 text-xs text-muted-foreground">{member.departmentName}</span>
              )}
            </SelectItem>
          ))}

          {rows.length === 0 && !members.isLoading ? (
            <div className="px-2 py-1.5 text-xs text-muted-foreground">
              这个项目还没有在职成员，因此无法指定负责人
            </div>
          ) : null}
        </SelectContent>
      </Select>

      {valueIsInactive ? (
        <p className="text-xs text-destructive">
          当前负责人已不在项目内（后端 <code className="font-mono">assigneeActive = false</code>
          ）。任务仍然可以推进， 但建议改派给在职成员——被移出项目的人通常不会再处理它。
        </p>
      ) : null}

      {members.isError ? (
        <p className="text-xs text-muted-foreground">
          项目成员加载失败（M06 可能不可用），暂时无法列出候选人。这不影响任务的其它字段。
        </p>
      ) : null}

      {possiblyTruncated ? (
        <p className="text-xs text-muted-foreground">
          项目成员超过 {MEMBER_LIMIT} 人，列表只显示前 {rows.length} 人。若找不到目标成员，
          请先到项目页面确认其成员身份。
        </p>
      ) : null}
    </div>
  );
}
