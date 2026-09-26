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

import { displayEmployeeName } from "../lib/project-format";

/**
 * 负责人选择器（按关键字搜员工 + 下拉选择）。
 *
 * ## 为什么需要 `organizationId`，而它可能拿不到（O-28）
 *
 * M02 的员工接口是 `GET /organizations/{organizationId}/employees`——**必须给出企业**。
 * 创建项目时企业栏由用户手工填写，**在它填成之前拿不到 `organizationId`**，
 * 因此选择器必须能表达「暂时不可用」——禁用并说明原因，而不是列出空列表。
 *
 * ## 为什么不复用 M06 已有的两个选择器
 *
 * | 组件 | 为什么不能用于「创建时选负责人」 |
 * |---|---|
 * | `ProjectMemberPicker` | 它是「部门 + 员工两级 + 多选」的批量添加器，且**要求项目已存在**（它调的是 `POST /projects/{id}/members`） |
 * | `ProjectTransferLeadDialog` | 它的候选被限定为「**该项目的在职成员**」（后端要求 `newLeadEmployeeId` 是项目 `ACTIVE` 成员）；创建时项目还没有成员 |
 *
 * 三者**共用同一个 M02 接口**（`organizationApi.employees`），因此数据来源只有一处。
 * 交互形态各自适配各自的约束，不是三份实现。
 *
 * ## 归属企业为什么仍是手输（O-28 的另一半，**刻意不做**）
 *
 * O-28 原文建议「归属企业：下拉（当前租户的企业列表）」。经查证**这一条不可行**：
 * `OrganizationQueryFacade` 的 7 个方法全部要求显式传入 `organizationId` 或
 * `departmentId`，**没有「当前用户可见的企业列表」接口**
 * （`docs/modules/Nexora_Project/10-open-questions.md` Q9 结论 `【现状】没有`）。
 * Q9 同时评估过补该接口会「引入 M02 对 M03 数据范围的依赖，代价远大于收益，
 * **不建议在第一阶段做**」。因此本组件只解决问题可解的那一半。
 *
 * ## 权限前提（已核实，无需降级）
 *
 * M02 员工接口要求 `organization:view`。能创建项目的三个角色全部持有它：
 * `PLATFORM_ADMIN`（`List.of("organization:", ...)`）、`TENANT_OWNER` 与
 * `TENANT_ADMIN`（共用 `TENANT_COMMON_CROSS`，其首项即 `"organization:"` 前缀）
 * ——见 `IamPermissionCatalog`。`TENANT_MEMBER` 没有 `organization:view`，
 * 但它也只有 `project:view`，本就进不到创建表单。故不做「403 降级为手输」的双轨。
 */
export interface ProjectLeadPickerProps {
  /** 归属企业标识；为 `null` 时选择器禁用（拿不到员工列表）。 */
  organizationId: number | null;
  /** 当前选中的员工标识。 */
  value: number | null;
  onChange: (employeeId: number | null) => void;
  /** 额外的禁用条件。 */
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
 * （会在运行时抛错）。与 `ProjectMemberPicker` 的 `ALL_DEPARTMENTS`
 * 和 `RequirementOwnerPicker` 的 `NO_OWNER` 是同一做法。
 */
const NO_LEAD = "__none__";

export function ProjectLeadPicker({
  organizationId,
  value,
  onChange,
  disabled = false,
  id,
  emptyOptionLabel,
}: ProjectLeadPickerProps) {
  const [keyword, setKeyword] = useState("");

  const enabled = organizationId !== null && Number.isFinite(organizationId) && organizationId > 0;

  const employees = useQuery({
    queryKey: ["project", "lead-picker", organizationId, keyword],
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
          placeholder="请先填写归属企业标识"
          title="负责人从项目所属企业的员工中选择，因此需要先确定归属企业"
        />
        <p className="text-xs text-muted-foreground">
          先填写「归属企业标识」，才能列出该企业下的员工——M02 的员工接口必须指定企业。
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
        value={value === null ? NO_LEAD : String(value)}
        disabled={disabled || employees.isLoading}
        onValueChange={(next) => onChange(next === NO_LEAD ? null : Number(next))}
      >
        <SelectTrigger id={id} className="w-full">
          <SelectValue placeholder="选择负责人" />
        </SelectTrigger>
        <SelectContent>
          {emptyOptionLabel !== undefined ? (
            <SelectItem value={NO_LEAD}>{emptyOptionLabel}</SelectItem>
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
          员工列表加载失败（组织模块可能不可用）。这不影响项目的其它字段。
        </p>
      ) : null}

      {value !== null && !rows.some((employee) => employee.id === value) ? (
        <p className="text-xs text-muted-foreground">
          当前负责人（员工 #{value}）不在本次搜索结果里——它仍然被保留，除非你改成别人或清空。
        </p>
      ) : null}

      {emptyOptionLabel !== undefined ? (
        <Label className="text-xs font-normal text-muted-foreground">
          「{emptyOptionLabel}」会清空负责人；此时项目创建后由你（创建人）单独充当负责人。
        </Label>
      ) : null}
    </div>
  );
}
