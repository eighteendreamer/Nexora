import { ChevronDown } from "lucide-react";

import { FilterBar, FilterField } from "@/components/filter-bar";
import { Button } from "@/components/ui/button";
import {
  DropdownMenu,
  DropdownMenuCheckboxItem,
  DropdownMenuContent,
  DropdownMenuLabel,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { Switch } from "@/components/ui/switch";

import type { RequirementPriorityOption } from "../hooks/use-requirement-priorities";
import type { ProjectListItem } from "@/modules/project/types";

import { requirementStatusLabel, requirementTypeLabel } from "../lib/requirement-format";
import { REQUIREMENT_STATUSES, REQUIREMENT_TYPES, type RequirementFilterDraft } from "../types";

import { RequirementOwnerPicker } from "./RequirementOwnerPicker";

/**
 * 需求列表筛选栏（**纯展示组件**，无 `useState` / `useSearchParams`）。
 *
 * ## 为什么它没有状态（决策 D105 的实现指引）
 *
 * `07-ui-pages.md` §10 Q1 的查证结论：M06 **确实把筛选状态放进 URL**，
 * 但**持有者是页面**（`ProjectListPage` 用 `useSearchParams`），
 * 筛选组件本身是纯展示的（`grep "useSearchParams\|useState"` 命中 0 处）。
 *
 * M07 **对齐同一做法**：URL 状态由页面持有，本组件只接收 `draft` 与回调。
 * 若这里自己读 URL，就会出现「M06 页面持有、M07 组件持有」的第二套约定——
 * 而一致性优先于「更好」。
 *
 * ## 刻意**不做**的筛选项
 *
 * | 不做 | 理由 |
 * |---|---|
 * | 变更分类 | 那是变更记录列表的维度，后端传 `changeType` 直接 400 |
 * | 「包含已停用模板」 | 模板列表传 `enabled=false` 直接 400 |
 * | 排序 | 后端固定 `updated_at DESC`，没有排序参数（契约 §1.5） |
 *
 * 「筛了但没筛干净」比「明确不支持」更难排查（后端注释的取舍），因此宁可少放控件。
 *
 * ## 多选筛选用下拉复选而不是标签云
 *
 * 状态 8 个、类型 3 个、优先级（字典项数量不定）——把它们平铺成复选标签会占掉
 * 半屏，而筛选栏是「想清楚再查」的地方，不是主操作。下拉复选把默认占用压到一行，
 * 同时保留多选能力（后端支持逗号分隔的多值）。
 *
 * ## ⚠️ 2026-11-03 布局改造
 *
 * 改造前是「两行字段 + 一行负责人 + 一行提示」，label 上下堆叠，实测约 200px。
 * 现在：**主区 4 个高频字段**（状态 / 类型 / 优先级 / 关键字）+ **其余进「更多筛选」**，
 * 字段改横排（{@link FilterField}）。负责人选择器仍在折叠区 ——
 * 它本身是「关键字 + 下拉」两个控件，塞进主行会把整行撑高。
 */
export interface RequirementFiltersProps {
  draft: RequirementFilterDraft;
  onChange: (draft: RequirementFilterDraft) => void;
  /** 提交查询（重置页码）。 */
  onQuery: () => void;
  /** 重置全部条件。 */
  onReset: () => void;
  /** 结果总数。 */
  total: number;
  /** 是否显示「项目」筛选（需求池为真；项目内列表的项目由路径决定）。 */
  showProject?: boolean;
  /** 可见项目（项目筛选器的候选集）。 */
  projects?: ProjectListItem[];
  /** 优先级选项（来自 M04 字典）。 */
  priorityOptions?: RequirementPriorityOption[];
  /** 优先级字典是否不可用。 */
  priorityUnavailable?: boolean;
  /**
   * 负责人筛选可用的企业标识。
   *
   * 需求池下由「选中的项目」决定（未选项目时为 `null`，选择器禁用并说明原因）；
   * 项目内列表由 M06 的 `ProjectContext.project.organizationId` 提供。
   */
  ownerOrganizationId?: number | null;
}

export function RequirementFilters({
  draft,
  onChange,
  onQuery,
  onReset,
  total,
  showProject = false,
  projects = [],
  priorityOptions = [],
  priorityUnavailable = false,
  ownerOrganizationId = null,
}: RequirementFiltersProps) {
  return (
    <div className="space-y-1">
      <FilterBar
        summary={`共 ${total.toLocaleString("zh-CN")} 条需求`}
        actions={
          <>
            <Button size="sm" onClick={onQuery}>
              查询
            </Button>
            <Button size="sm" variant="outline" onClick={onReset}>
              重置
            </Button>
          </>
        }
        more={
          <>
            {showProject ? (
              <FilterField label="项目" htmlFor="requirement-filter-project">
                <Select
                  value={draft.projectId === undefined ? ALL_PROJECTS : String(draft.projectId)}
                  onValueChange={(next) =>
                    onChange({
                      ...draft,
                      projectId: next === ALL_PROJECTS ? undefined : Number(next),
                    })
                  }
                >
                  <SelectTrigger id="requirement-filter-project" className="h-8 w-44">
                    <SelectValue />
                  </SelectTrigger>
                  <SelectContent>
                    <SelectItem value={ALL_PROJECTS}>全部可见项目</SelectItem>
                    {projects.map((project) => (
                      <SelectItem key={project.id} value={String(project.id)}>
                        {project.code} · {project.name}
                      </SelectItem>
                    ))}
                  </SelectContent>
                </Select>
              </FilterField>
            ) : null}

            <FilterField label="截止日期" htmlFor="requirement-filter-due-after">
              <div className="flex items-center gap-1">
                <Input
                  id="requirement-filter-due-after"
                  type="date"
                  value={draft.dueAfter}
                  className="h-8 w-36"
                  aria-label="截止日期下界"
                  onChange={(event) => onChange({ ...draft, dueAfter: event.target.value })}
                />
                <span className="text-xs text-muted-foreground">至</span>
                <Input
                  type="date"
                  value={draft.dueBefore}
                  className="h-8 w-36"
                  aria-label="截止日期上界"
                  onChange={(event) => onChange({ ...draft, dueBefore: event.target.value })}
                />
              </div>
            </FilterField>

            <FilterField label="仅看我相关的" htmlFor="requirement-filter-mine">
              <div className="flex items-center gap-2">
                <Switch
                  id="requirement-filter-mine"
                  checked={draft.mine}
                  onCheckedChange={(checked) => onChange({ ...draft, mine: checked })}
                />
                <span className="text-xs text-muted-foreground">我提的 + 我负责的</span>
              </div>
            </FilterField>

            <FilterField label="负责人" htmlFor="requirement-filter-owner">
              <RequirementOwnerPicker
                id="requirement-filter-owner"
                organizationId={ownerOrganizationId}
                value={draft.ownerEmployeeId ?? null}
                onChange={(employeeId) =>
                  onChange({ ...draft, ownerEmployeeId: employeeId ?? undefined })
                }
                emptyOptionLabel="全部负责人"
              />
            </FilterField>
          </>
        }
      >
        <MultiSelectFilter
          id="requirement-filter-status"
          label="状态"
          options={REQUIREMENT_STATUSES.map((status) => ({
            value: status,
            label: requirementStatusLabel(status),
          }))}
          selected={draft.statuses}
          onChange={(statuses) => onChange({ ...draft, statuses })}
        />

        <MultiSelectFilter
          id="requirement-filter-type"
          label="类型"
          options={REQUIREMENT_TYPES.map((type) => ({
            value: type,
            label: requirementTypeLabel(type),
          }))}
          selected={draft.types}
          onChange={(types) => onChange({ ...draft, types })}
        />

        <MultiSelectFilter
          id="requirement-filter-priority"
          label="优先级"
          options={priorityOptions.map((option) => ({
            value: option.code,
            label: option.label,
          }))}
          selected={draft.priorities}
          onChange={(priorities) => onChange({ ...draft, priorities })}
          disabled={priorityUnavailable}
          disabledHint="字典服务不可用，暂时无法按优先级筛选"
          emptyHint="租户的 PRIORITY 字典里没有启用中的字典项"
        />

        <FilterField label="关键字" htmlFor="requirement-filter-keyword">
          <Input
            id="requirement-filter-keyword"
            value={draft.keyword}
            placeholder="标题关键字"
            className="h-8 w-48"
            onChange={(event) => onChange({ ...draft, keyword: event.target.value })}
            onKeyDown={(event) => {
              if (event.key === "Enter") {
                onQuery();
              }
            }}
          />
        </FilterField>
      </FilterBar>

      {ownerOrganizationId === null && draft.ownerEmployeeId === undefined ? (
        <p className="text-xs text-muted-foreground">
          按「负责人」筛选需要先选定项目：员工接口必须指定企业，而需求只带项目标识。
        </p>
      ) : null}
    </div>
  );
}

/** 「全部项目」的哨兵值（`SelectItem` 不接受空字符串 value）。 */
const ALL_PROJECTS = "__all__";

interface MultiSelectFilterProps {
  id: string;
  label: string;
  options: { value: string; label: string }[];
  selected: string[];
  onChange: (selected: string[]) => void;
  disabled?: boolean;
  disabledHint?: string;
  emptyHint?: string;
}

/**
 * 多选筛选（下拉 + 复选）。
 *
 * 触发器上显示「已选 N 项」而不是把选中的值拼出来：状态与优先级的值可能很长，
 * 拼接会让筛选栏宽度随选择变化而跳动。
 *
 * ⚠️ 标签与控件**横排**（2026-11-03 布局改造）：上下堆叠时每个字段占 56px，
 * 三个多选字段就 168px，单行约束立刻失效。
 */
function MultiSelectFilter({
  id,
  label,
  options,
  selected,
  onChange,
  disabled = false,
  disabledHint,
  emptyHint,
}: MultiSelectFilterProps) {
  const toggle = (value: string, checked: boolean) => {
    onChange(checked ? [...selected, value] : selected.filter((item) => item !== value));
  };

  return (
    <div className="flex items-center gap-1.5">
      <Label htmlFor={id} className="text-xs text-muted-foreground">
        {label}
      </Label>
      <DropdownMenu>
        <DropdownMenuTrigger asChild>
          <Button
            id={id}
            variant="outline"
            size="sm"
            className="h-8 w-32 justify-between font-normal"
            disabled={disabled}
            title={disabled ? disabledHint : undefined}
          >
            {selected.length === 0 ? "全部" : `已选 ${selected.length} 项`}
            <ChevronDown />
          </Button>
        </DropdownMenuTrigger>
        <DropdownMenuContent align="start" className="max-h-72 overflow-y-auto">
          <DropdownMenuLabel>{label}</DropdownMenuLabel>
          <DropdownMenuSeparator />
          {options.length === 0 ? (
            <div className="px-2 py-1.5 text-xs text-muted-foreground">
              {emptyHint ?? "没有可选项"}
            </div>
          ) : (
            options.map((option) => (
              <DropdownMenuCheckboxItem
                key={option.value}
                checked={selected.includes(option.value)}
                onCheckedChange={(checked) => toggle(option.value, checked === true)}
                onSelect={(event) => event.preventDefault()}
              >
                {option.label}
              </DropdownMenuCheckboxItem>
            ))
          )}
          {selected.length > 0 ? (
            <>
              <DropdownMenuSeparator />
              <DropdownMenuCheckboxItem
                checked={false}
                onCheckedChange={() => onChange([])}
                onSelect={(event) => event.preventDefault()}
              >
                清空选择
              </DropdownMenuCheckboxItem>
            </>
          ) : null}
        </DropdownMenuContent>
      </DropdownMenu>
    </div>
  );
}
