import { Check, Pencil, X } from "lucide-react";
import { useState } from "react";
import { Link } from "react-router-dom";

import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Separator } from "@/components/ui/separator";

import { useReplaceTaskLabels, useReplaceTaskRequirements } from "../hooks/use-task-links";
import { describeTaskError } from "../lib/task-format";
import { TASK_PERMISSIONS } from "../permissions";
import type { TaskDetail, TaskLabel, TaskRequirement } from "../types";

import { TaskLabelSelect } from "./TaskLabelSelect";
import { TaskRequirementSelect } from "./TaskRequirementSelect";

/**
 * 关联区块（**关联需求 + 标签**，两个「挂 / 摘」语义的关联）。
 *
 * ## 为什么两组关联在一个组件里
 *
 * 后端用**一个** `task:link:manage` 覆盖四个端点（`GET`/`PUT` 各两组，决策 D65：
 * 「它们都是『挂/摘』语义，且权限人群相同」）。前端也照这个边界组织——
 * 分成两个组件会让「同一个权限点控制的两块内容」出现两套禁用逻辑。
 *
 * ## 读用详情内联的数据，写用独立接口
 *
 * `TaskDetail` **已经内联** `labels` 与 `requirements`，因此展示**不需要**额外请求。
 * 独立接口（`GET .../labels`、`GET .../requirements`）只在**编辑**时用来拿
 * 「当前选中的集合」。这样详情页在「详情」标签下只发一个请求。
 *
 * ## 整体替换：保存时必须带上**全部**要保留的 id
 *
 * `PUT .../requirements` 与 `PUT .../labels` 都会**清空未出现的 id**。
 * 因此编辑态从详情内联的集合初始化，提交时提交整份集合
 * ——只带改动的那一个会让其它关联被悄悄解除，而用户以为自己只加了一个。
 *
 * ## 反馈用**行内结果行**，不用 Toast
 *
 * `07-ui-pages.md` §8 对齐点 5 要求「Toast 提示『已关联 1 条、已解除 1 条』」，
 * 但**平台没有 Toast 组件**（`src/components/ui/` 里没有，`package.json` 也没有
 * 任何 toast 库）。本次交付不新增依赖，因此改用**行内结果行**：
 * 它同样是「如实反馈影响面」，而且比 Toast 更容易被截图留档。
 * 这是一处**如实记录的偏差**。
 *
 * ## 已删除的标签必须显示而不是丢弃
 *
 * M06 删标签时**不检查 M08 的引用**（依赖方向禁止 M06 读 M08 的数据），
 * 因此任务上可能挂着 `deleted: true` 的标签。直接丢弃会让用户
 * 「看到 2 个标签、编辑时只有 1 个可选」而无从理解。
 */
export interface TaskLinkPanelProps {
  task: TaskDetail;
  /** 编辑入口是否禁用（如项目已归档）。 */
  disabled?: boolean;
  /** 禁用原因。 */
  disabledReason?: string;
}

export function TaskLinkPanel({ task, disabled = false, disabledReason }: TaskLinkPanelProps) {
  const [editingRequirements, setEditingRequirements] = useState(false);
  const [editingLabels, setEditingLabels] = useState(false);

  const [requirementIds, setRequirementIds] = useState<number[]>([]);
  const [labelIds, setLabelIds] = useState<number[]>([]);

  const [requirementResult, setRequirementResult] = useState<string | null>(null);
  const [labelResult, setLabelResult] = useState<string | null>(null);

  const replaceRequirements = useReplaceTaskRequirements(task.id, task.version);
  const replaceLabels = useReplaceTaskLabels(task.id, task.version);

  const startEditingRequirements = () => {
    // 从详情内联的集合初始化（**不是空集**）：否则一保存就会解除全部关联
    setRequirementIds(task.requirements.map((item) => item.id));
    setRequirementResult(null);
    replaceRequirements.reset();
    setEditingRequirements(true);
  };

  const startEditingLabels = () => {
    setLabelIds(task.labels.map((item) => item.id));
    setLabelResult(null);
    replaceLabels.reset();
    setEditingLabels(true);
  };

  return (
    <div className="space-y-5">
      {/* ---------------------------------------------------------- 关联需求 */}
      <section className="space-y-3">
        <div className="flex flex-wrap items-center gap-2">
          <h4 className="text-sm font-medium">
            关联需求
            <span className="ml-2 text-xs font-normal text-muted-foreground">
              {task.requirements.length} 条
            </span>
          </h4>

          {editingRequirements ? (
            <span className="ml-auto flex items-center gap-2">
              <Button
                size="sm"
                variant="ghost"
                disabled={replaceRequirements.isPending}
                onClick={() => setEditingRequirements(false)}
              >
                <X />
                取消
              </Button>
              <Button
                size="sm"
                disabled={replaceRequirements.isPending}
                onClick={() => {
                  replaceRequirements.mutate(requirementIds, {
                    onSuccess: (result) => {
                      setRequirementResult(
                        describeReplaceResult("需求", result.added.length, result.removed.length),
                      );
                      setEditingRequirements(false);
                    },
                  });
                }}
              >
                <Check />
                {replaceRequirements.isPending ? "保存中…" : "保存关联"}
              </Button>
            </span>
          ) : (
            <Button
              size="sm"
              variant="outline"
              className="ml-auto"
              disabled={disabled}
              title={disabledReason ?? "编辑关联需求（整体替换）"}
              onClick={startEditingRequirements}
            >
              <Pencil />
              编辑关联
            </Button>
          )}
        </div>

        {editingRequirements ? (
          <div className="space-y-2">
            <TaskRequirementSelect
              projectId={task.projectId}
              selectedIds={requirementIds}
              extraRequirements={task.requirements}
              onChange={setRequirementIds}
            />
            {replaceRequirements.error !== null && replaceRequirements.error !== undefined ? (
              <p className="text-sm text-destructive">
                {describeTaskError(replaceRequirements.error)}
              </p>
            ) : null}
          </div>
        ) : task.requirements.length === 0 ? (
          <p className="text-sm text-muted-foreground">
            没有关联需求。关联后可以从需求侧追溯「为它做了哪些开发工作」。
          </p>
        ) : (
          <ul className="space-y-2">
            {task.requirements.map((item) => (
              <RequirementRow key={item.id} requirement={item} />
            ))}
          </ul>
        )}

        {requirementResult === null ? null : (
          <p className="text-xs text-muted-foreground">{requirementResult}</p>
        )}

        {editingRequirements ? null : (
          <p className="text-xs text-muted-foreground">
            关联需求要求「同一项目 + 未结束 + 非草稿」；保存时按整体替换提交，
            未出现的需求会被解除关联。需要权限「{TASK_PERMISSIONS.LINK_MANAGE}」。
          </p>
        )}
      </section>

      <Separator />

      {/* ---------------------------------------------------------------- 标签 */}
      <section className="space-y-3">
        <div className="flex flex-wrap items-center gap-2">
          <h4 className="text-sm font-medium">
            标签
            <span className="ml-2 text-xs font-normal text-muted-foreground">
              {task.labels.length} 个
            </span>
          </h4>

          {editingLabels ? (
            <span className="ml-auto flex items-center gap-2">
              <Button
                size="sm"
                variant="ghost"
                disabled={replaceLabels.isPending}
                onClick={() => setEditingLabels(false)}
              >
                <X />
                取消
              </Button>
              <Button
                size="sm"
                disabled={replaceLabels.isPending}
                onClick={() => {
                  replaceLabels.mutate(labelIds, {
                    onSuccess: (result) => {
                      setLabelResult(
                        describeReplaceResult("标签", result.added.length, result.removed.length),
                      );
                      setEditingLabels(false);
                    },
                  });
                }}
              >
                <Check />
                {replaceLabels.isPending ? "保存中…" : "保存标签"}
              </Button>
            </span>
          ) : (
            <Button
              size="sm"
              variant="outline"
              className="ml-auto"
              disabled={disabled}
              title={disabledReason ?? "编辑标签（整体替换）"}
              onClick={startEditingLabels}
            >
              <Pencil />
              编辑标签
            </Button>
          )}
        </div>

        {editingLabels ? (
          <div className="space-y-2">
            <TaskLabelSelect
              projectId={task.projectId}
              selectedIds={labelIds}
              extraLabels={task.labels}
              onChange={setLabelIds}
            />
            {replaceLabels.error !== null && replaceLabels.error !== undefined ? (
              <p className="text-sm text-destructive">{describeTaskError(replaceLabels.error)}</p>
            ) : null}
          </div>
        ) : task.labels.length === 0 ? (
          <p className="text-sm text-muted-foreground">没有标签。</p>
        ) : (
          <ul className="flex flex-wrap gap-2">
            {task.labels.map((label) => (
              <li key={label.id}>
                <LabelChip label={label} />
              </li>
            ))}
          </ul>
        )}

        {labelResult === null ? null : (
          <p className="text-xs text-muted-foreground">{labelResult}</p>
        )}
      </section>
    </div>
  );
}

/** 关联需求的一行（编码 + 标题 + 状态）。 */
function RequirementRow({ requirement }: { requirement: TaskRequirement }) {
  return (
    <li className="flex flex-wrap items-center gap-2 rounded-lg border p-2 text-sm">
      <Link
        to={`/requirements/${requirement.id}`}
        className="font-mono text-xs hover:underline"
        title={`需求编码：${requirement.code}`}
      >
        {requirement.code}
      </Link>
      <Link
        to={`/requirements/${requirement.id}`}
        className="max-w-[22rem] truncate hover:underline"
        title={requirement.title}
      >
        {requirement.title}
      </Link>
      <Badge variant="outline" className="border-border bg-muted text-muted-foreground">
        {requirement.status}
      </Badge>
      <span className="text-xs text-muted-foreground">{requirement.requirementType}</span>
    </li>
  );
}

/**
 * 标签徽标。
 *
 * `deleted` 为真时用破坏性配色并注明「标签已删除」——**不丢弃**：
 * 用户需要看到它，也需要知道为什么它没有颜色 / 不在候选列表里。
 */
function LabelChip({ label }: { label: TaskLabel }) {
  if (label.deleted) {
    return (
      <Badge
        variant="outline"
        className="border-destructive/20 bg-destructive/10 text-destructive"
        title="标签定义已被删除（M06 删标签时不检查本模块的引用），它仍挂在任务上，可在编辑时摘除"
      >
        {label.name}（标签已删除）
      </Badge>
    );
  }

  return (
    <Badge
      variant="outline"
      className="border-border bg-muted text-muted-foreground"
      title={`标签编码：${label.code}`}
    >
      {label.name}
    </Badge>
  );
}

/**
 * 整体替换的结果文案。
 *
 * 用**两个数字**而不是一句「已保存」：`added` / `removed` 是后端算的，
 * 用户需要知道这次改动到底影响了几条（`07-ui-pages.md` §8 对齐点 5）。
 * 零改动时说「没有变化」而不是「已保存 0 条」。
 */
function describeReplaceResult(noun: string, added: number, removed: number): string {
  if (added === 0 && removed === 0) {
    return `${noun}没有变化。`;
  }
  const parts: string[] = [];
  if (added > 0) {
    parts.push(`已新增 ${added} 条`);
  }
  if (removed > 0) {
    parts.push(`已解除 ${removed} 条`);
  }
  return `${noun}${parts.join("、")}。`;
}
