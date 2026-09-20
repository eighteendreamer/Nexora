import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";

import { PROJECT_STATUS_LABELS, PROJECT_STATUSES, type ProjectFilterDraft } from "../types";

/**
 * 项目列表筛选栏。
 *
 * 界面上**只有三个筛选项**，其中两个的取舍需要说清（否则会被当成漏做）：
 *
 * | 控件 | 规则 |
 * |---|---|
 * | 范围 | 全部项目 / 我的项目。**默认全部**；切换写进 URL 的 `?scope=`（决策 D108），因此链接可分享 |
 * | 关键字 | 匹配 `code` 与 `name`（服务端 `ILIKE`） |
 * | 状态 | **只有「活跃」与「已归档」，没有「全部」**——后端把 `null` 与 `ALL` 都归一为 `ACTIVE`，做成「全部」会让用户搜不到归档项目却以为项目被删了 |
 * | ~~企业~~ | **不做**（决策 D107）：M02 没有「当前用户可见的企业列表」接口，做成手输企业 id 的输入框不可用 |
 * | ~~负责人~~ | **不做**：后端接受该参数但**显式返回 400**（查询模型未暴露该维度），放上必然报错 |
 * | ~~标签~~ | **不做**：后端不接受该参数（决策 D59：标签项目内私有，跨项目无语义） |
 *
 * 「我的项目」下**禁用状态与关键字筛选**：那个接口（`GET /projects/my`）不接受任何
 * 筛选参数，禁用一个不起作用的控件比让它看起来能点更好——**也不在本地过滤**，
 * 那会让「筛选后的条数」与「接口返回的条数」对不上，用户无从判断哪个是真的。
 */
export interface ProjectFiltersProps {
  draft: ProjectFilterDraft;
  onChange: (draft: ProjectFilterDraft) => void;
  /** 提交查询（重置页码）。 */
  onQuery: () => void;
  /** 重置全部条件。 */
  onReset: () => void;
  /** 结果总数。 */
  total: number;
}

export function ProjectFilters({ draft, onChange, onQuery, onReset, total }: ProjectFiltersProps) {
  const isMyScope = draft.scope === "my";

  return (
    <div className="space-y-3 rounded-lg border p-3">
      <div className="flex flex-wrap items-end gap-3">
        <div className="space-y-2">
          <Label htmlFor="project-filter-scope">范围</Label>
          <Select
            value={draft.scope}
            onValueChange={(value) => onChange({ ...draft, scope: value as "all" | "my" })}
          >
            <SelectTrigger id="project-filter-scope" className="w-36">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="all">全部项目</SelectItem>
              <SelectItem value="my">我的项目</SelectItem>
            </SelectContent>
          </Select>
        </div>

        <div className="space-y-2">
          <Label htmlFor="project-filter-keyword">关键字</Label>
          <Input
            id="project-filter-keyword"
            value={draft.keyword}
            placeholder="项目编码或名称"
            className="w-64"
            disabled={isMyScope}
            onChange={(event) => onChange({ ...draft, keyword: event.target.value })}
            onKeyDown={(event) => {
              if (event.key === "Enter") {
                onQuery();
              }
            }}
          />
        </div>

        <div className="space-y-2">
          <Label htmlFor="project-filter-status">状态</Label>
          <Select
            value={draft.status}
            disabled={isMyScope}
            onValueChange={(value) =>
              onChange({ ...draft, status: value as ProjectFilterDraft["status"] })
            }
          >
            <SelectTrigger id="project-filter-status" className="w-32">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {PROJECT_STATUSES.map((status) => (
                <SelectItem key={status} value={status}>
                  {PROJECT_STATUS_LABELS[status]}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>

        <div className="flex gap-2">
          <Button onClick={onQuery} disabled={isMyScope}>
            查询
          </Button>
          <Button variant="outline" onClick={onReset}>
            重置
          </Button>
        </div>

        <span className="ml-auto text-sm text-muted-foreground">
          共 {total.toLocaleString("zh-CN")} 个项目
        </span>
      </div>

      <p className="text-xs text-muted-foreground">
        {isMyScope
          ? "「我的项目」= 你作为在职成员参与的项目。该接口不接收筛选参数，因此关键字与状态在「我的项目」下不可用（也不会在本地过滤）。"
          : "默认只显示活跃项目：要查看归档项目，请把状态切换为「已归档」（后端只支持活跃 / 已归档两种取值，没有「全部」）。"}
      </p>
    </div>
  );
}
