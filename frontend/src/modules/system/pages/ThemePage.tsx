/**
 * 主题 `/system/themes`。
 *
 * <p>对应 {@code 07-ui-pages.md} §4.7：**只提供白名单变量的编辑器**（主色、文字颜色、
 * 边框颜色、圆角），右侧实时预览。刻意不提供任意 CSS 输入——那是注入风险，
 * 也会让主题变成不可控的黑盒（决策 D42）。
 *
 * <p>预览直接用编辑中的草稿值渲染，而不是等保存后刷新：管理员要的是「改完长什么样」
 * 的即时反馈，否则每次都得先保存再回滚。
 *
 * <p>后端已交付 `GET /system/themes`（平台默认主题 ∪ 租户覆盖，同码租户优先）与
 * `PUT /system/themes/{themeCode}`（契约 §9.1）。因此：
 *
 * - 新租户打开本页看到的是启动时写入的平台默认主题，不会是空列表；
 * - 保存写的是<strong>本租户的覆盖</strong>，平台默认主题不受影响；
 * - 变量键必须与后端 `ThemeVariables.ALLOWED_KEYS` 一致（本页取自 `types.ts` 的
 *   `THEME_VARIABLE_KEYS`），越界会被后端拒绝为 `SYS_THEME_VARIABLE_NOT_ALLOWED`。
 */
import { useState } from "react";

import { Can } from "@/app/permissions/Can";
import { DataState } from "@/components/data-state";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { ApiError } from "@/lib/api-client";
import { cn } from "@/lib/utils";

import { ThemeVariableEditor } from "../components/ThemeVariableEditor";
import { useThemeList, useUpdateTheme } from "../hooks/use-configs";
import { SYSTEM_PERMISSIONS } from "../permissions";
import {
  THEME_VARIABLE_FALLBACKS,
  THEME_VARIABLE_KEYS,
  type Theme,
  type ThemeVariableKey,
  type ThemeVariables,
} from "../types";

/** 只保留白名单内且非空的变量：空值意味着「沿用设计基线」，不该被写成空串。 */
function toPayloadVariables(draft: ThemeVariables): ThemeVariables {
  const variables: ThemeVariables = {};
  for (const key of THEME_VARIABLE_KEYS) {
    const value = draft[key]?.trim();
    if (value) {
      variables[key] = value;
    }
  }
  return variables;
}

function ThemeEditor({ theme }: { theme: Theme }) {
  const [draft, setDraft] = useState<ThemeVariables>(theme.variables);
  const updateTheme = useUpdateTheme();
  // 保存失败时展示错误码：SYS_THEME_VARIABLE_NOT_ALLOWED 与网络错误要能区分开。
  const updateError = updateTheme.error instanceof ApiError ? updateTheme.error : undefined;

  const valueOf = (key: ThemeVariableKey): string => draft[key] || THEME_VARIABLE_FALLBACKS[key];

  return (
    <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
      <Card>
        <CardHeader>
          <CardTitle className="text-sm">白名单变量</CardTitle>
        </CardHeader>
        <CardContent className="space-y-4">
          <ThemeVariableEditor variables={draft} onChange={setDraft} />

          <Can permission={SYSTEM_PERMISSIONS.CONFIG_MANAGE}>
            <div className="flex items-center gap-2">
              <Button
                size="sm"
                disabled={updateTheme.isPending}
                onClick={() =>
                  updateTheme.mutate({
                    themeCode: theme.themeCode,
                    payload: { name: theme.name, variables: toPayloadVariables(draft) },
                  })
                }
              >
                {updateTheme.isPending ? "保存中…" : "保存主题"}
              </Button>
              <Button variant="outline" size="sm" onClick={() => setDraft(theme.variables)}>
                撤销修改
              </Button>
            </div>
          </Can>

          {updateError ? (
            <p className="text-sm text-destructive">
              {updateError.message}
              {updateError.code ? `（${updateError.code}）` : ""}
            </p>
          ) : null}
        </CardContent>
      </Card>

      <Card>
        <CardHeader>
          <CardTitle className="text-sm">预览</CardTitle>
        </CardHeader>
        <CardContent>
          <div
            className="space-y-3 border p-4"
            style={{
              borderColor: valueOf("borderColor"),
              borderRadius: valueOf("borderRadius"),
              backgroundColor: "#FFFFFF",
            }}
          >
            <p className="text-sm font-semibold" style={{ color: valueOf("textColorBase") }}>
              正文示例：单文件上传上限 10 MB
            </p>
            <p className="text-xs" style={{ color: valueOf("textColor2") }}>
              次要文字示例：该参数只允许通过配置文件注入
            </p>
            <div className="flex items-center gap-2">
              <span
                className="inline-flex items-center px-3 py-1.5 text-sm text-white"
                style={{
                  backgroundColor: valueOf("primaryColor"),
                  borderRadius: valueOf("borderRadius"),
                }}
              >
                主按钮
              </span>
              <span
                className="inline-flex items-center border px-3 py-1.5 text-sm"
                style={{
                  borderColor: valueOf("borderColor"),
                  borderRadius: valueOf("borderRadius"),
                  color: valueOf("textColorBase"),
                }}
              >
                次按钮
              </span>
            </div>
          </div>
          <p className="pt-3 text-xs text-muted-foreground">
            预览使用当前编辑值（未填写的变量回落到设计基线）；保存后才会写入租户主题。
          </p>
        </CardContent>
      </Card>
    </div>
  );
}

export function ThemePage() {
  const { data, isLoading, error, refetch } = useThemeList();
  const [selectedCode, setSelectedCode] = useState<string | null>(null);

  const themes = data ?? [];
  const selected = themes.find((theme) => theme.themeCode === selectedCode) ?? themes[0] ?? null;

  return (
    <div className="space-y-4">
      <div>
        <h1 className="text-xl font-semibold tracking-tight">主题</h1>
        <p className="text-sm text-muted-foreground">
          只开放白名单变量，不支持任意 CSS —— 那是注入风险，也会让主题变成不可控的黑盒
        </p>
      </div>

      <DataState
        loading={isLoading}
        error={error}
        empty={themes.length === 0}
        emptyText="还没有主题。"
        onRetry={() => void refetch()}
      >
        {themes.length > 1 ? (
          <div className="flex flex-wrap items-center gap-2">
            {themes.map((theme) => (
              <button
                key={theme.themeCode}
                type="button"
                className={cn(
                  "flex items-center gap-2 rounded-md border px-3 py-1.5 text-sm",
                  theme.themeCode === selected?.themeCode
                    ? "bg-accent text-accent-foreground"
                    : "hover:bg-accent/50",
                )}
                onClick={() => setSelectedCode(theme.themeCode)}
              >
                {theme.name}
                <span className="font-mono text-xs text-muted-foreground">{theme.themeCode}</span>
                {theme.isDefault ? <Badge variant="outline">默认</Badge> : null}
              </button>
            ))}
          </div>
        ) : null}

        {selected ? (
          <div className="space-y-3">
            <div className="flex items-center gap-2">
              <span className="text-sm font-semibold">{selected.name}</span>
              <span className="font-mono text-xs text-muted-foreground">{selected.themeCode}</span>
              {selected.isDefault ? <Badge variant="outline">默认主题</Badge> : null}
            </div>
            {/* 按 themeCode 重新挂载：切换主题时草稿自然重置，不需要用 effect 同步。 */}
            <ThemeEditor key={selected.themeCode} theme={selected} />
          </div>
        ) : null}
      </DataState>
    </div>
  );
}
