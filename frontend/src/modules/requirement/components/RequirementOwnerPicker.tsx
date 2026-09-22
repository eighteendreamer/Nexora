import { useQuery } from "@tanstack/react-query";
import { useState } from "react";

import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { organizationApi } from "@/modules/organization/api";

import { displayEmployeeName } from "../lib/requirement-format";

/**
 * 负责人选择器（按关键字搜员工 + 下拉选择）。
 *
 * ## 为什么需要 `organizationId`，而它可能拿不到
 *
 * M02 的员工接口是 `GET /organizations/{organizationId}/employees`——**必须给出企业**。
 * 而需求本身只带 `projectId`，**不带 `organizationId`**。因此：
 *
 * | 场景 | 企业从哪来 |
 * |---|---|
 * | 项目内需求页 | M06 的 `ProjectContext.project.organizationId`（免费拿到） |
 * | 需求池页 | 用户选中的那个项目（`ProjectListItem.organizationId`，来自可见项目列表） |
 * | 需求池页且未选项目 | **拿不到** → 选择器禁用并说明原因 |
 *
 * 禁用而不是退化成「手输员工 id」：让用户输入一个数字 id 等于要求他知道
 * 数据库主键，而他没有任何途径查到它——那不是「降级」，是「不可用」。
 *
 * ## 与 M06 的 `ProjectMemberPicker` 的关系
 *
 * 那个组件是「部门 + 员工两级 + 多选」的批量添加器；这里是「单选一个负责人」。
 * 复用它的交互形态会让单选用上两层面板与多选框，反而更慢。
 * 但它**共用同一个 M02 接口**（`organizationApi.employees`），因此数据来源只有一处。
 */
export interface RequirementOwnerPickerProps {
  /** 归属企业标识；为 `null` 时选择器禁用（拿不到员工列表）。 */
  organizationId: number | null;
  /** 当前选中的员工标识。 */
  value: number | null;
  onChange: (employeeId: number | null) => void;
  /** 额外的禁用条件（如项目已归档）。 */
  disabled?: boolean;
  /** 触发器的 id（供 `Label` 关联）。 */
  id?: string;
  /** 「不设置」选项的文案；传 `undefined` 时不提供「不设置」选项。 */
  emptyOptionLabel?: string;
}

/**
 * 「不设置」的哨兵值。
 *
 * 不能直接用空字符串：Radix 的 `SelectItem` **不接受空字符串作为 value**
 * （会在运行时抛错）。这与 M06 的 `ProjectMemberPicker` 处理「全部部门」是同一做法。
 */
const NO_OWNER = "__none__";

export function RequirementOwnerPicker({
  organizationId,
  value,
  onChange,
  disabled = false,
  id,
  emptyOptionLabel,
}: RequirementOwnerPickerProps) {
  const [keyword, setKeyword] = useState("");

  const enabled = organizationId !== null && Number.isFinite(organizationId) && organizationId > 0;

  const employees = useQuery({
    queryKey: ["requirement", "owner-picker", organizationId, keyword],
    queryFn: () =>
      organizationApi.employees(organizationId as number, {
        status: "ACTIVE",
        keyword: keyword.trim() === "" ? undefined : keyword.trim(),
        page: 1,
        pageSize: 50,
      }),
    enabled,
  });

  if (!enabled) {
    return (
      <div className="space-y-2">
        <Input
          id={id}
          disabled
          placeholder="请先选择项目"
          title="负责人从项目所属企业的员工中选择，因此需要先确定项目"
        />
        <p className="text-xs text-muted-foreground">
          先选择「项目」，才能列出该企业下的员工——M02 的员工接口必须指定企业，
          而需求本身只带项目标识。
        </p>
      </div>
    );
  }

  const rows = employees.data?.records ?? [];

  return (
    <div className="space-y-2">
      <Input
        value={keyword}
        placeholder="按姓名 / 工号搜索员工"
        disabled={disabled}
        onChange={(event) => setKeyword(event.target.value)}
      />

      <Select
        value={value === null ? NO_OWNER : String(value)}
        disabled={disabled || employees.isLoading}
        onValueChange={(next) => onChange(next === NO_OWNER ? null : Number(next))}
      >
        <SelectTrigger id={id} className="w-full">
          <SelectValue placeholder="选择负责人" />
        </SelectTrigger>
        <SelectContent>
          {emptyOptionLabel !== undefined ? (
            <SelectItem value={NO_OWNER}>{emptyOptionLabel}</SelectItem>
          ) : null}
          {rows.map((employee) => (
            <SelectItem key={employee.id} value={String(employee.id)}>
              {displayEmployeeName(employee.id, employee.name)}
            </SelectItem>
          ))}
          {rows.length === 0 && !employees.isLoading ? (
            <div className="px-2 py-1.5 text-xs text-muted-foreground">没有匹配的在职员工</div>
          ) : null}
        </SelectContent>
      </Select>

      {employees.isError ? (
        <p className="text-xs text-muted-foreground">
          员工列表加载失败（组织模块可能不可用）。这不影响需求的其它字段。
        </p>
      ) : null}

      {value !== null && !rows.some((employee) => employee.id === value) ? (
        <p className="text-xs text-muted-foreground">
          当前负责人（员工 #{value}）不在本次搜索结果里——它仍然被保留，除非你改成别人或清空。
        </p>
      ) : null}

      {emptyOptionLabel !== undefined ? (
        <Label className="text-xs font-normal text-muted-foreground">
          「{emptyOptionLabel}」会清空负责人（后端用 clear 标志表达，与「不修改」不同）。
        </Label>
      ) : null}
    </div>
  );
}
