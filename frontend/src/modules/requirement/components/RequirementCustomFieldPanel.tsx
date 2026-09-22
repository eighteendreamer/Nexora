import { useState } from "react";

import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Can } from "@/app/permissions/Can";
import { ApiError } from "@/lib/api-client";

import {
  useReplaceCustomFieldValues,
  useRequirementCustomFields,
} from "../hooks/use-requirement-custom-fields";
import {
  describeRequirementError,
  isConcurrentModification,
  isDependencyUnavailable,
} from "../lib/requirement-format";
import { REQUIREMENT_PERMISSIONS } from "../permissions";
import type { CustomFieldDefinition, RequirementDetail } from "../types";

import { RequirementCustomFieldForm } from "./RequirementCustomFieldForm";
import { RequirementRoleGuard } from "./RequirementRoleGuard";

/**
 * 详情页的自定义字段区块（读 + 写 + **恢复路径**）。
 *
 * ## 数据来自详情响应，而不是独立接口
 *
 * `GET /requirements/{id}` 已经返回 `customFields`（取值）与
 * `customFieldDefinitions`（定义），与 `GET /requirements/{id}/custom-fields`
 * 是同一对字段。默认再调一次独立接口只是多发一次请求，因此本组件**默认不调它**。
 *
 * ## 「整块不渲染」与「显示成空」的区别
 *
 * M04 不可用时详情里的两者都是空数组 / 空对象。此时如果照常渲染一个「没有字段」
 * 的空区块，用户会理解成「这条需求没有自定义字段」——**而真实原因是字段服务挂了**。
 * 因此定义为空时**不渲染表单**，改为一行说明 + 「重新加载自定义字段」按钮。
 *
 * 那个按钮打开 `useRequirementCustomFields`（该 hook 的 `enabled` 默认 `false`），
 * 它是唯一的**恢复路径**：不刷新整页（刷新会丢掉当前的标签位置），
 * 只重读这一块，用来确认「M04 是否恢复了」。成功且拿到定义时，就地渲染表单。
 *
 * ## 写入是「整体替换」，因此必须带上全部字段
 *
 * `PUT /requirements/{id}/custom-fields` 会**清空未出现的字段**。因此保存时提交
 * 的是「所有定义对应的当前取值」的完整映射（含未改动的），而不是只有改动的那个
 * ——只发改动项会让其它字段被悄悄清空，而用户以为自己只改了一个。
 *
 * ## 只读状态与并发冲突
 *
 * - 需求处于 `DONE` / `CANCELLED`（`isReadOnlyRequirementStatus`）时后端拒绝写入，
 *   因此这里直接禁用编辑入口并说明原因（由调用方通过 `readOnly` 传入）。
 * - 乐观锁与基本信息共享同一个 `version`：冲突（409）时**不丢弃输入**，
 *   提示「刷新后重试」——刷新由调用方（详情页的 `refresh`）完成。
 */
export interface RequirementCustomFieldPanelProps {
  requirement: RequirementDetail;
  /** 是否只读（终态：`DONE` / `CANCELLED`）。 */
  readOnly: boolean;
  /** 刷新需求详情（并发冲突后由用户点击触发）。 */
  onRefresh?: () => void;
  refreshing?: boolean;
}

export function RequirementCustomFieldPanel({
  requirement,
  readOnly,
  onRefresh,
  refreshing = false,
}: RequirementCustomFieldPanelProps) {
  const [editing, setEditing] = useState(false);
  const [reloading, setReloading] = useState(false);
  const [draft, setDraft] = useState<Record<string, string>>({});

  const recovery = useRequirementCustomFields(requirement.id, reloading);
  const replace = useReplaceCustomFieldValues(requirement.id);

  // 恢复路径成功后就地改用接口返回的定义与取值
  const recovered = recovery.data;
  const definitions: CustomFieldDefinition[] =
    recovered?.definitions ?? requirement.customFieldDefinitions;
  const storedValues: Record<string, string> = recovered?.values ?? requirement.customFields;

  const concurrent = isConcurrentModification(replace.error);

  function startEditing() {
    // 草稿以**全部定义**为键初始化：替换语义下，未出现的字段会被清空，
    // 因此草稿必须是完整的而不是「只有改动」的。
    const initial: Record<string, string> = {};
    for (const definition of definitions) {
      initial[String(definition.id)] = storedValues[String(definition.id)] ?? "";
    }
    setDraft(initial);
    setEditing(true);
  }

  function save() {
    // 同样带上全部定义（含未改动的），保证不误清空其它字段。
    const values: Record<string, string> = {};
    for (const definition of definitions) {
      const key = String(definition.id);
      values[key] = draft[key] ?? storedValues[key] ?? "";
    }
    replace.mutate(
      { values, version: requirement.version },
      { onSuccess: () => setEditing(false) },
    );
  }

  if (definitions.length === 0) {
    return (
      <div className="space-y-2">
        <p className="text-xs text-muted-foreground">
          自定义字段当前不可用（字段定义由系统模块维护）。这不影响需求的其它信息。
        </p>
        <div className="flex items-center gap-2">
          <Button
            variant="outline"
            size="sm"
            disabled={recovery.isFetching}
            onClick={() => {
              setReloading(true);
              void recovery.refetch().finally(() => setReloading(false));
            }}
          >
            {recovery.isFetching ? "重新加载中…" : "重新加载自定义字段"}
          </Button>
          {recovery.isError ? (
            <span className="text-xs text-muted-foreground">
              仍不可用：{describeRequirementError(recovery.error)}
            </span>
          ) : null}
        </div>
        {recovery.isError ? (
          <p className="text-xs text-muted-foreground">
            {isDependencyUnavailable(recovery.error)
              ? "依赖服务暂时不可用，稍后重试即可。"
              : "若持续失败，请把下面的错误码与追踪号提供给管理员。"}
            {recovery.error instanceof ApiError
              ? `（${recovery.error.code}${recovery.error.traceId ? ` · ${recovery.error.traceId}` : ""}）`
              : ""}
          </p>
        ) : null}
      </div>
    );
  }

  return (
    <div className="space-y-3">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p className="text-sm text-muted-foreground">共 {definitions.length} 个自定义字段</p>

        {editing ? null : (
          <Can permission={REQUIREMENT_PERMISSIONS.CUSTOM_FIELD_MANAGE}>
            <RequirementRoleGuard
              atLeast="MEMBER"
              role={requirement.myRole}
              asGovernor={requirement.asGovernor}
            >
              {() => (
                <Button
                  size="sm"
                  variant="outline"
                  disabled={readOnly}
                  title={readOnly ? "需求已结束（已完成或已取消），不能修改自定义字段" : undefined}
                  onClick={startEditing}
                >
                  编辑自定义字段
                </Button>
              )}
            </RequirementRoleGuard>
          </Can>
        )}
      </div>

      {readOnly ? (
        <p className="text-xs text-muted-foreground">
          需求已结束（已完成或已取消），自定义字段为只读。
        </p>
      ) : null}

      {editing ? (
        <div className="space-y-3">
          <RequirementCustomFieldForm
            definitions={definitions}
            values={draft}
            onChange={(fieldId, value) =>
              setDraft((previous) => ({ ...previous, [fieldId]: value }))
            }
          />

          <p className="text-xs text-muted-foreground">
            保存是<strong>整体替换</strong>：提交的是全部字段的当前取值。
            空值会清空该字段，而不是「保持不变」。
          </p>

          {replace.error !== null && replace.error !== undefined ? (
            <Alert variant={concurrent ? "default" : "destructive"}>
              <AlertTitle>{concurrent ? "这条需求已被他人修改" : "保存失败"}</AlertTitle>
              <AlertDescription>
                {concurrent
                  ? "你的输入仍在表单里。请先刷新最新数据，确认没有覆盖别人的修改后再次保存。"
                  : describeRequirementError(replace.error)}
                {replace.error instanceof ApiError ? (
                  <span className="mt-1 block text-xs text-muted-foreground">
                    错误码 {replace.error.code}
                    {replace.error.traceId ? ` · 追踪号 ${replace.error.traceId}` : ""}
                  </span>
                ) : null}
              </AlertDescription>
            </Alert>
          ) : null}

          <div className="flex flex-wrap gap-2">
            <Button size="sm" disabled={replace.isPending} onClick={save}>
              {replace.isPending ? "保存中…" : "保存自定义字段"}
            </Button>
            <Button
              size="sm"
              variant="outline"
              disabled={replace.isPending}
              onClick={() => {
                replace.reset();
                setEditing(false);
              }}
            >
              取消
            </Button>
            {concurrent && onRefresh !== undefined ? (
              <Button size="sm" variant="secondary" disabled={refreshing} onClick={onRefresh}>
                {refreshing ? "刷新中…" : "刷新最新数据"}
              </Button>
            ) : null}
          </div>
        </div>
      ) : (
        <div className="grid gap-3 sm:grid-cols-2">
          {definitions.map((definition) => (
            <div key={definition.id} className="space-y-1">
              <p className="text-sm text-muted-foreground">
                {definition.name}
                {definition.required ? <span className="text-destructive">*</span> : null}
              </p>
              <p className="whitespace-pre-wrap text-sm">
                {storedValues[String(definition.id)] === undefined ||
                storedValues[String(definition.id)] === ""
                  ? "—"
                  : storedValues[String(definition.id)]}
              </p>
            </div>
          ))}
        </div>
      )}
    </div>
  );
}
