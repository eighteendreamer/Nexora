import { useEffect, useState } from "react";
import { useQuery } from "@tanstack/react-query";

import { Input } from "@/components/ui/input";

import { projectApi } from "../api";
import { projectKeys } from "../hooks/use-projects";
import { PROJECT_CODE_HINT, PROJECT_CODE_PATTERN } from "../types";

/**
 * 项目编码输入。
 *
 * 两层校验（决策 D114）：
 *
 * 1. **即时正则**：`^[A-Za-z][A-Za-z0-9]{1,9}$`（与后端 `@Pattern` 逐字一致）；
 * 2. **失焦查重**：调列表接口按 `keyword` 过滤后**在本地做精确匹配**。
 *    为什么要本地再判一次：后端的 `keyword` 是 `ILIKE '%kw%'`，`NE` 会命中 `NEX`，
 *    直接相信「有结果 = 重复」会误报。
 *
 * 前端校验只是**体验**——后端必须重复校验，且它是权威（并发创建时只有唯一索引可靠）。
 *
 * 为什么查重放在失焦而不是每次输入：每敲一个字符发一次请求，既浪费又会在
 * 「输入 `N` 时提示重复」这种噪音里失去可信度。
 */
export interface ProjectCodeInputProps {
  id: string;
  value: string;
  onChange: (value: string) => void;
  /** 查重结果变化时回调（父组件据此禁用提交）。 */
  onDuplicateChange: (duplicate: boolean) => void;
  disabled?: boolean;
}

export function ProjectCodeInput({
  id,
  value,
  onChange,
  onDuplicateChange,
  disabled = false,
}: ProjectCodeInputProps) {
  const trimmed = value.trim();
  const formatValid = PROJECT_CODE_PATTERN.test(trimmed);
  const [checkEnabled, setCheckEnabled] = useState(false);

  const query = useQuery({
    queryKey: projectKeys.list({ keyword: trimmed, page: 1, pageSize: 20 }),
    queryFn: () => projectApi.list({ keyword: trimmed, page: 1, pageSize: 20 }),
    enabled: checkEnabled && formatValid,
  });

  const duplicate = (query.data?.data?.records ?? []).some(
    (item) => item.code.toUpperCase() === trimmed.toUpperCase(),
  );

  useEffect(() => {
    onDuplicateChange(duplicate);
  }, [duplicate, onDuplicateChange]);

  return (
    <div className="space-y-2">
      <Input
        id={id}
        // ⚠️ 2026-11-02 修：`value` 兜底成 `""` ——
        //    调用方传的是 `form.watch("code")`，而 react-hook-form 在**首次渲染**
        //    （以及 `reset()` 之后）可能给 `undefined`。
        //    原生 `<input>` 从 `undefined` 变成 `""` 会让 React 报
        //    「A component is changing an uncontrolled input to be controlled」
        //    （反向则是 controlled → uncontrolled）—— 功能不受影响，但
        //    浏览器 console 有 error，`ui-write2` 这类脚本会把它算成问题。
        value={value ?? ""}
        disabled={disabled}
        placeholder="PRJ"
        autoComplete="off"
        className="font-mono uppercase"
        onChange={(event) => {
          setCheckEnabled(false);
          onChange(event.target.value);
        }}
        onBlur={() => setCheckEnabled(true)}
      />
      {trimmed !== "" && !formatValid ? (
        <p className="text-xs text-destructive">{PROJECT_CODE_HINT}</p>
      ) : null}
      {formatValid && duplicate ? (
        <p className="text-xs text-destructive">该编码在本租户内已被占用，请换一个。</p>
      ) : null}
      {formatValid && !duplicate && query.isFetching ? (
        <p className="text-xs text-muted-foreground">正在检查编码是否已被占用…</p>
      ) : null}
      {formatValid && !duplicate && !query.isFetching ? (
        <p className="text-xs text-muted-foreground">{PROJECT_CODE_HINT}</p>
      ) : null}
    </div>
  );
}
