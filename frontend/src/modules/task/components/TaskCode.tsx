import { Link } from "react-router-dom";

import { taskDetailPath } from "../lib/task-paths";

/**
 * 任务编码（等宽字体）。
 *
 * `07-ui-pages.md` §1.2 的硬要求：「编码用等宽字体——`TASK000042` 这类编码
 * 在表格里要对齐」。等宽还有一个更实际的用处：`TASK000042` 与 `TASKOO0042`
 * 在比例字体下几乎一样，而它们是完全不同的任务。
 *
 * `linked` 为真时渲染成跳转详情页的链接；表格里编码与标题都跳同一个地址，
 * 因此标题列用 `linked={false}`，避免同一行两个可点区域让用户猜「点哪个」。
 *
 * **缺陷没有独立的详情页**（决策 D90）：缺陷就是任务，因此本组件对两类任务
 * 都指向 `/tasks/:taskId`——**不存在第二个编码组件**。
 */
export interface TaskCodeProps {
  id: number;
  code: string;
  /** 是否渲染为跳转详情页的链接（默认 `true`）。 */
  linked?: boolean;
}

export function TaskCode({ id, code, linked = true }: TaskCodeProps) {
  if (!linked) {
    return (
      <span className="font-mono text-xs" title={`任务编码：${code}（创建后不可修改）`}>
        {code}
      </span>
    );
  }

  return (
    <Link
      to={taskDetailPath(id)}
      className="font-mono text-xs hover:underline"
      title={`任务编码：${code}（创建后不可修改）`}
    >
      {code}
    </Link>
  );
}
