/**
 * 用例表单对话框（新建 / 编辑基本信息）。
 *
 * ## ⚠️ 编辑时的 `clearXxx` 标志是本组件最容易写错的地方
 *
 * JSON 里「字段缺失」与「字段为 `null`」在后端反序列化后**无法区分**，
 * 因此后端用**显式的 `clearXxx` 标志**表达「清空」：
 *
 * | 用户动作 | 应该发什么 |
 * |---|---|
 * | 没动描述 | **不发** `description`，**不发** `clearDescription` |
 * | 把描述改成别的文字 | 发 `description: "新文字"` |
 * | 把描述清空 | 发 `clearDescription: true`（**不发** `description`） |
 *
 * **写错的后果**：
 * - 把「没动」当成「清空」→ 用户只改标题，描述被**静默删掉**
 * - 把「清空」当成「没动」→ 用户删掉描述后保存，描述**又回来了**
 *
 * 两者都**不报错**。因此 {@link buildUpdatePayload}（在
 * `lib/testcase-payload.ts`）把这条规则收在一处，而不是在提交处临时判断——
 * 「新建」与「编辑」两条路径各判一遍必然分叉。
 *
 * ## 为什么编辑时**不**发未改动的字段
 *
 * 契约 §4.6 明确「值未变即使字段出现在请求体里也不触发版本」——
 * 但把未改动的字段**照原样发回去**仍会让后端做一次字符串比较。
 * 更重要的是：**「用户没碰过的字段不该出现在请求里」**这条纪律，
 * 让「我改了什么」这件事在请求体里一眼可见（排障时极有价值）。
 */
import { zodResolver } from "@hookform/resolvers/zod";
import { useEffect } from "react";
import { useForm } from "react-hook-form";
import { z } from "zod";

import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { useErrorToast } from "@/lib/use-error-toast";

import { useCreateTestCase, useUpdateTestCase } from "../hooks/use-test-case-mutations";
import { conflictSnapshot } from "../lib/testcase-format";
import { buildUpdatePayload } from "../lib/testcase-payload";
import {
  TEST_CASE_AUTOMATION_LABELS,
  TEST_CASE_AUTOMATION_STATUSES,
  TEST_CASE_TYPE_LABELS,
  TEST_CASE_TYPES,
  type TestCaseAutomationStatus,
  type TestCaseDetail,
  type TestCaseType,
} from "../types";

/** 表单字段。 */
const schema = z.object({
  title: z.string().trim().min(1, "标题不能为空").max(256, "标题不能超过 256 个字符"),
  description: z.string().max(20000, "描述不能超过 20000 个字符"),
  precondition: z.string().max(20000, "前置条件不能超过 20000 个字符"),
  expectedResult: z.string().max(20000, "预期结果不能超过 20000 个字符"),
  caseType: z.enum(TEST_CASE_TYPES),
  automationStatus: z.enum(TEST_CASE_AUTOMATION_STATUSES),
});

type FormValues = z.infer<typeof schema>;

/** 初始值（新建时全空）。 */
const EMPTY: FormValues = {
  title: "",
  description: "",
  precondition: "",
  expectedResult: "",
  caseType: "FUNCTIONAL",
  automationStatus: "MANUAL",
};

/**
 * 用例表单对话框。
 *
 * @param props.open        是否打开
 * @param props.onOpenChange 打开状态变化回调
 * @param props.testProjectId 所属测试项目（**新建时必填**）
 * @param props.testSuiteId  默认套件（新建时用）
 * @param props.existing     编辑时的现有用例（`null` 表示新建）
 * @param props.onCreated    创建成功回调（参数为新用例 id）
 */
export function TestCaseFormDialog({
  open,
  onOpenChange,
  testProjectId,
  testSuiteId = null,
  existing = null,
  onCreated,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  testProjectId: number;
  testSuiteId?: number | null;
  existing?: TestCaseDetail | null;
  onCreated?: (id: number) => void;
}) {
  const create = useCreateTestCase(testProjectId);
  const update = useUpdateTestCase(existing?.id ?? 0);

  const form = useForm<FormValues>({
    resolver: zodResolver(schema),
    defaultValues: EMPTY,
  });

  // 每次打开时把表单重置成「现有用例」或「空」，同时清掉上一次提交残留的错误
  useEffect(() => {
    if (!open) {
      return;
    }
    create.reset();
    update.reset();
    form.reset(
      existing
        ? {
            title: existing.title,
            description: existing.description ?? "",
            precondition: existing.precondition ?? "",
            expectedResult: existing.expectedResult ?? "",
            caseType: (existing.caseType ?? "FUNCTIONAL") as TestCaseType,
            automationStatus: (existing.automationStatus ?? "MANUAL") as TestCaseAutomationStatus,
          }
        : EMPTY,
    );
    // form 是稳定引用，不需要进依赖
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open, existing]);

  const busy = create.isPending || update.isPending;
  const mutationError = create.error ?? update.error;

  // 提交失败走消息提示（对话框里不留红字）；字段级校验仍留在各输入框下方
  useErrorToast(mutationError, mutationError ? describeMutationError(mutationError) : undefined);

  const onSubmit = form.handleSubmit(async (values) => {
    try {
      if (existing) {
        await update.mutateAsync(buildUpdatePayload(existing, values));
        onOpenChange(false);
        return;
      }
      const id = await create.mutateAsync({
        testSuiteId,
        title: values.title,
        description: values.description.trim() === "" ? null : values.description,
        precondition: values.precondition.trim() === "" ? null : values.precondition,
        expectedResult: values.expectedResult.trim() === "" ? null : values.expectedResult,
        priority: null,
        steps: null,
        caseType: values.caseType,
        automationStatus: values.automationStatus,
      });
      onOpenChange(false);
      onCreated?.(id);
    } catch {
      // 错误已写入 mutation.error，由上方的 useErrorToast 提示
    }
  });

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[90vh] max-w-2xl overflow-y-auto">
        <DialogHeader>
          <DialogTitle>{existing ? "编辑用例" : "新建用例"}</DialogTitle>
        </DialogHeader>

        <form className="grid gap-3" onSubmit={(event) => void onSubmit(event)}>
          <div className="grid gap-1">
            <Label htmlFor="tc-title">标题</Label>
            <Input id="tc-title" {...form.register("title")} />
            <FieldError message={form.formState.errors.title?.message} />
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div className="grid gap-1">
              <Label htmlFor="tc-case-type">用例类型</Label>
              <select
                id="tc-case-type"
                className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm"
                {...form.register("caseType")}
              >
                {TEST_CASE_TYPES.map((t) => (
                  <option key={t} value={t}>
                    {TEST_CASE_TYPE_LABELS[t]}
                  </option>
                ))}
              </select>
            </div>
            <div className="grid gap-1">
              <Label htmlFor="tc-automation-status">自动化状态</Label>
              <select
                id="tc-automation-status"
                className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm"
                {...form.register("automationStatus")}
              >
                {TEST_CASE_AUTOMATION_STATUSES.map((s) => (
                  <option key={s} value={s}>
                    {TEST_CASE_AUTOMATION_LABELS[s]}
                  </option>
                ))}
              </select>
            </div>
          </div>

          <div className="grid gap-1">
            <Label htmlFor="tc-description">描述</Label>
            <textarea
              id="tc-description"
              className="min-h-20 rounded-md border border-input bg-transparent px-3 py-2 text-sm"
              {...form.register("description")}
            />
            <FieldError message={form.formState.errors.description?.message} />
          </div>

          <div className="grid gap-1">
            <Label htmlFor="tc-precondition">前置条件</Label>
            <textarea
              id="tc-precondition"
              className="min-h-20 rounded-md border border-input bg-transparent px-3 py-2 text-sm"
              {...form.register("precondition")}
            />
            <FieldError message={form.formState.errors.precondition?.message} />
          </div>

          <div className="grid gap-1">
            <Label htmlFor="tc-expected">用例级预期结果</Label>
            <textarea
              id="tc-expected"
              className="min-h-20 rounded-md border border-input bg-transparent px-3 py-2 text-sm"
              {...form.register("expectedResult")}
            />
            <FieldError message={form.formState.errors.expectedResult?.message} />
          </div>

          <DialogFooter>
            <Button type="submit" disabled={busy}>
              {existing ? "保存" : "创建"}
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  );
}

/**
 * 把写操作的失败翻译成可读提示。
 *
 * @param cause 捕获到的错误
 * @returns 可读提示
 */
function describeMutationError(cause: unknown): string {
  const snapshot = conflictSnapshot(cause);
  if (snapshot) {
    return `用例已被他人修改（服务端当前版本 ${snapshot.version}），请刷新后重试`;
  }
  return cause instanceof Error ? cause.message : "保存失败，请稍后重试";
}

/**
 * 字段级错误提示。
 *
 * @param props.message 错误消息，无错误时 `undefined`
 */
function FieldError({ message }: { message?: string }) {
  if (!message) {
    return null;
  }
  return (
    <p className="text-xs text-destructive" role="alert">
      {message}
    </p>
  );
}
