/**
 * 用例标签编辑器（`PUT /test-cases/{id}/tags`，**整体替换**）。
 *
 * ## 数据源是 M06 的 `GET /projects/{id}/labels`
 *
 * 标签的**定义**属于 M06（`project.project_label`），M09 只存 `label_id`。
 * 因此这里直接复用 M06 的 `useLabelList`——**这是既有的跨模块约定**：
 * M08 的 `TaskLabelSelect` 也这么做。前端的模块边界不是「禁止 import」，
 * 而是「**只 import 对方公开的 hook，不 import 对方的内部实现**」。
 *
 * ## ⚠️ 悬空引用必须显示并可摘除
 *
 * M06 删标签时**不检查 M09 的引用**（依赖方向禁止 M06 读 M09 的数据），
 * 因此用例上可能挂着**已被删除**的 `label_id`。
 *
 * | 做法 | 后果 |
 * |---|---|
 * | 丢弃 | 用户看到「2 个标签」，但列表里只有 1 个可勾——无从理解 |
 * | **保留 + 标注「已删除」**（本实现） | 用户能摘掉它，也能理解为什么它显示成这样 |
 *
 * 详情响应的 `labelIds` 里就带着那些悬空 id，本组件把它们渲染成
 * 「未知标签 #123（已删除）」。
 *
 * ## 上限只提示不拦截
 *
 * 前端不知道租户的实际配置（`nexora.testcase.tag.max-count`），
 * 因此超出兜底值时给出提示但**不禁用**——真正的判定在后端。
 * 禁用会让「后端其实允许」的情况变成前端拦死。
 */
import { useState } from "react";

import { Button } from "@/components/ui/button";
import { useLabelList } from "@/modules/project/hooks/use-project-labels";

import { useReplaceTestCaseTags } from "../hooks/use-test-case-mutations";
import { conflictSnapshot } from "../lib/testcase-format";
import type { ProjectLabel } from "@/modules/project/types";

/** 前端兜底上限（后端配置可能不同，因此只提示不拦截）。 */
const TAG_MAX_HINT = 20;

/**
 * 标签编辑器。
 *
 * @param props.testCaseId 用例标识
 * @param props.projectId  所属 M06 项目（标签定义来自它）
 * @param props.version    乐观锁版本
 * @param props.labelIds   当前标签标识
 * @param props.disabled   是否只读
 */
export function TestCaseTagEditor({
  testCaseId,
  projectId,
  version,
  labelIds,
  disabled = false,
}: {
  testCaseId: number;
  projectId: number;
  version: number;
  labelIds: number[];
  disabled?: boolean;
}) {
  const [selected, setSelected] = useState<number[]>(labelIds);
  const [error, setError] = useState<string | null>(null);
  const labels = useLabelList(projectId);
  const replace = useReplaceTestCaseTags(testCaseId);

  const known: ProjectLabel[] = labels.data ?? [];
  const knownIds = new Set(known.map((label) => label.id));
  // 悬空引用：在用例上但不在标签定义里 —— 说明 M06 那边删掉了它
  const orphans = selected.filter((id) => !knownIds.has(id));

  const toggle = (id: number) => {
    setSelected((current) =>
      current.includes(id) ? current.filter((item) => item !== id) : [...current, id],
    );
  };

  const submit = async () => {
    setError(null);
    try {
      await replace.mutateAsync({ labelIds: selected, version });
    } catch (cause) {
      const snapshot = conflictSnapshot(cause);
      setError(
        snapshot
          ? `用例已被他人修改（服务端当前版本 ${snapshot.version}），请刷新后重试`
          : cause instanceof Error
            ? cause.message
            : "保存失败",
      );
    }
  };

  if (labels.isError) {
    return (
      <p className="text-sm text-muted-foreground">
        标签列表暂时不可用（依赖项目模块）。你仍然可以查看已保存的标签标识。
      </p>
    );
  }

  return (
    <div className="flex flex-col gap-2">
      {orphans.length > 0 && (
        <div className="rounded border border-amber-200 bg-amber-50 px-3 py-2 text-sm text-amber-800">
          以下标签在项目里已经不存在了（可能被删除）：
          <ul className="mt-1 flex flex-wrap gap-2">
            {orphans.map((id) => (
              <li key={id} className="flex items-center gap-1">
                <span>未知标签 #{id}</span>
                {!disabled && (
                  <button
                    type="button"
                    className="underline"
                    onClick={() => toggle(id)}
                  >
                    摘除
                  </button>
                )}
              </li>
            ))}
          </ul>
        </div>
      )}

      {labels.isPending && <p className="text-sm text-muted-foreground">加载标签…</p>}

      {known.length === 0 && !labels.isPending && (
        <p className="text-sm text-muted-foreground">
          这个项目还没有定义标签。标签在项目设置里维护。
        </p>
      )}

      <ul className="flex flex-wrap gap-2">
        {known.map((label) => {
          const checked = selected.includes(label.id);
          return (
            <li key={label.id}>
              <label className="flex cursor-pointer items-center gap-1 rounded border px-2 py-1 text-sm">
                <input
                  type="checkbox"
                  checked={checked}
                  disabled={disabled}
                  onChange={() => toggle(label.id)}
                />
                {label.name}
              </label>
            </li>
          );
        })}
      </ul>

      {selected.length > TAG_MAX_HINT && (
        <p className="text-xs text-amber-700">
          已选 {selected.length} 个标签，超过常见的上限 {TAG_MAX_HINT} 个。
          后端可能拒绝，请以保存结果为准。
        </p>
      )}

      {error && (
        <p className="text-sm text-destructive" role="alert">
          {error}
        </p>
      )}

      {!disabled && (
        <Button
          size="sm"
          className="self-start"
          disabled={replace.isPending}
          onClick={() => void submit()}
        >
          保存标签
        </Button>
      )}
    </div>
  );
}
