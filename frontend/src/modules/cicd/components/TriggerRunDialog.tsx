/**
 * 触发运行对话框（Manual）—— ⚠️ 模块内组件，**两处共用**（流水线列表 / 详情页）。
 *
 * ## ⚠️ 它就是「二次确认」的那一面（428 的 `confirmed` 由它给出）
 *
 * 触发是**高危**动作（「触发 = 放出去」）—— 但确认**不另开一层弹窗**：
 * 用户在这里已经看到了「在哪个执行器上、按哪个修订跑」，点「触发」即确认
 * （`04` §一 的「有正文的走 body」）。
 *
 * ## ⚠️ 变量覆盖的文案必须如实（`04` §3.2 逐字）
 *
 * 「覆盖值**只对本次运行生效**、不落库、不写进审计」—— 不写清这一点，
 * 用户会以为它改了流水线的配置（下一次运行还带着旧值）。
 *
 * ## ⚠️ 409 `CI_RUN_ALREADY_RUNNING` **不解析消息取 id 做跳转**
 *
 * 后端 message 里带在跑的 run id，但**用字符串解析去猜结构化信息是脆弱的**
 * （`07-ui-pages.md` §3.5）—— 只把后端原文展示出来，并给一个去「运行」列表的入口。
 */
import { Plus, Trash2 } from "lucide-react";
import { useState } from "react";
import { Link } from "react-router-dom";

import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

import { useTriggerRun } from "../hooks/use-cicd";
import { describeCiError } from "../lib/ci-error-messages";

/** 触发目标的最小形状（列表页与详情页都能给出）。 */
export interface TriggerTarget {
  id: number;
  name: string;
  revisionNo: number;
  runnerServerName: string | null;
  runnerServerId: number;
}

export interface TriggerRunDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** 触发目标（null = 未选择，对话框不渲染内容）。 */
  target: TriggerTarget | null;
  /** 202 后回调（调用方 `navigate("/ci/runs/" + runId)`）。 */
  onTriggered: (runId: number) => void;
}

/** 一行变量覆盖。 */
interface OverrideRow {
  key: string;
  value: string;
}

/**
 * 手动触发对话框。
 *
 * @param props 见 {@link TriggerRunDialogProps}
 * @returns 对话框
 */
export function TriggerRunDialog({
  open,
  onOpenChange,
  target,
  onTriggered,
}: TriggerRunDialogProps) {
  const [rows, setRows] = useState<OverrideRow[]>([]);
  const [gitBranch, setGitBranch] = useState("");
  const [commitSha, setCommitSha] = useState("");
  const triggerRun = useTriggerRun();

  /** 关闭时清空覆盖行（下次打开是干净的 —— 覆盖值不落库，界面也不该留）。 */
  function handleOpenChange(next: boolean) {
    if (!next) {
      setRows([]);
      setGitBranch("");
      setCommitSha("");
    }
    onOpenChange(next);
  }

  async function submit() {
    if (target === null) {
      return;
    }
    const override: Record<string, string> = {};
    for (const row of rows) {
      const key = row.key.trim();
      if (key !== "") {
        override[key] = row.value;
      }
    }
    const trimmedBranch = gitBranch.trim();
    const trimmedSha = commitSha.trim();
    const result = await triggerRun.mutateAsync({
      pipelineId: target.id,
      payload: {
        variablesOverride: Object.keys(override).length === 0 ? undefined : override,
        gitBranch: trimmedBranch === "" ? undefined : trimmedBranch,
        commitSha: trimmedSha === "" ? undefined : trimmedSha,
        confirmed: true,
      },
    });
    setRows([]);
    setGitBranch("");
    setCommitSha("");
    onOpenChange(false);
    onTriggered(result.runId);
  }

  const runnerLabel =
    target === null ? "" : (target.runnerServerName ?? `#${target.runnerServerId}（名称不可用）`);

  return (
    <Dialog open={open} onOpenChange={handleOpenChange}>
      <DialogContent className="max-w-lg">
        <DialogHeader>
          <DialogTitle>触发运行：{target?.name ?? ""}</DialogTitle>
          <DialogDescription>
            将在执行器「{runnerLabel}」上按 <strong>修订 #{target?.revisionNo ?? 0}</strong>{" "}
            的定义执行。
          </DialogDescription>
        </DialogHeader>

        <div className="space-y-3">
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1">
              <Label htmlFor="trigger-git-branch">Git 分支（可选）</Label>
              <Input
                id="trigger-git-branch"
                placeholder="留空使用仓库默认分支"
                value={gitBranch}
                onChange={(event) => setGitBranch(event.target.value)}
              />
            </div>
            <div className="space-y-1">
              <Label htmlFor="trigger-commit-sha">提交 SHA（可选）</Label>
              <Input
                id="trigger-commit-sha"
                placeholder="例如 a1b2c3d4"
                value={commitSha}
                onChange={(event) => setCommitSha(event.target.value)}
              />
            </div>
          </div>

          <div className="flex items-center justify-between">
            <Label>变量覆盖（可留空）</Label>
            <Button
              type="button"
              size="sm"
              variant="outline"
              onClick={() => setRows([...rows, { key: "", value: "" }])}
            >
              <Plus className="mr-1 size-3.5" />
              添加一行
            </Button>
          </div>

          {rows.length > 0 ? (
            <div className="space-y-2">
              {rows.map((row, index) => (
                <div key={index} className="flex items-center gap-2">
                  <Input
                    aria-label={`覆盖变量名 ${index + 1}`}
                    placeholder="BRANCH"
                    value={row.key}
                    onChange={(event) => {
                      const next = [...rows];
                      next[index] = { ...row, key: event.target.value };
                      setRows(next);
                    }}
                  />
                  <Input
                    aria-label={`覆盖变量值 ${index + 1}`}
                    placeholder="hotfix"
                    value={row.value}
                    onChange={(event) => {
                      const next = [...rows];
                      next[index] = { ...row, value: event.target.value };
                      setRows(next);
                    }}
                  />
                  <Button
                    type="button"
                    size="sm"
                    variant="outline"
                    aria-label={`移除第 ${index + 1} 行`}
                    onClick={() => setRows(rows.filter((_, position) => position !== index))}
                  >
                    <Trash2 className="size-3.5" />
                  </Button>
                </div>
              ))}
            </div>
          ) : null}

          {triggerRun.isError ? (
            <Alert variant="destructive">
              <AlertDescription className="space-y-2">
                <p>{describeCiError(triggerRun.error)}</p>
                <Link className="text-xs underline" to="/ci/runs">
                  去「运行」列表看看
                </Link>
              </AlertDescription>
            </Alert>
          ) : null}
        </div>

        <DialogFooter>
          <Button variant="outline" onClick={() => handleOpenChange(false)}>
            取消
          </Button>
          <Button disabled={triggerRun.isPending || target === null} onClick={() => void submit()}>
            {triggerRun.isPending ? "提交中…" : "触发"}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
