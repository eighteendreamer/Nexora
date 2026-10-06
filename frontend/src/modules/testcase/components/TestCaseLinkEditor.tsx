/**
 * 用例外部链接编辑器（`PUT /test-cases/{id}/links`，**整体替换**）。
 *
 * ⚠️ **本组件的「链接」是外部 URL**（脑图 / 设计稿 / 外部平台的用例页），
 * **不是**需求 / 任务关联——那两项在详情页的独立区块里，走各自的端点。
 * 两者在界面上都叫「关联」，但一个只做 URL 格式校验、
 * 另一个要做跨模块判定（存在 + 同项目 + 可写）——合成一个控件会让
 * 「为什么这个关联报 400、那个报 409」无法解释。
 *
 * ## ⚠️ scheme 校验**只在前端做提示，判定在后端**
 *
 * 后端 `TestCaseLink.requireHttpUrl` 是**安全边界**（防 `javascript:` 存储型 XSS），
 * 且它会把 scheme 归一化为小写。前端在这里给一个**可读的提前提示**
 * （让用户不必等一次往返），但**不做最终判定**——
 * 在前端也写一份正则会让两处判定分叉，而分叉的表现是
 * 「前端放行了、后端拒绝」或反过来。
 */
import { useState } from "react";

import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table";

import { useReplaceTestCaseLinks } from "../hooks/use-test-case-mutations";
import { conflictSnapshot } from "../lib/testcase-format";
import type { TestCaseLink } from "../types";

/** 编辑中的一行（`key` 用于 React 列表，不提交）。 */
interface DraftLink {
  key: string;
  title: string;
  url: string;
}

/**
 * 外部链接编辑器。
 *
 * @param props.testCaseId 用例标识
 * @param props.version    乐观锁版本
 * @param props.links      现有链接
 * @param props.disabled   是否只读
 */
export function TestCaseLinkEditor({
  testCaseId,
  version,
  links,
  disabled = false,
}: {
  testCaseId: number;
  version: number;
  links: TestCaseLink[];
  disabled?: boolean;
}) {
  const [draft, setDraft] = useState<DraftLink[]>(() =>
    links.map((link, index) => ({
      key: `existing-${index}`,
      title: link.title,
      url: link.url,
    })),
  );
  const [error, setError] = useState<string | null>(null);
  const replace = useReplaceTestCaseLinks(testCaseId);

  const update = (index: number, patch: Partial<DraftLink>) => {
    setDraft((current) =>
      current.map((row, i) => (i === index ? { ...row, ...patch } : row)),
    );
  };

  const submit = async () => {
    setError(null);
    const payload = draft.map((row) => ({ title: row.title.trim(), url: row.url.trim() }));
    const badIndex = payload.findIndex(
      (link) => link.title === "" || !/^https?:\/\//i.test(link.url),
    );
    if (badIndex >= 0) {
      setError(
        `第 ${badIndex + 1} 条链接的标题不能为空，且地址必须以 http:// 或 https:// 开头。`,
      );
      return;
    }
    try {
      await replace.mutateAsync({ links: payload, version });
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

  return (
    <div className="flex flex-col gap-2">
      {draft.length === 0 ? (
        <p className="text-sm text-muted-foreground">还没有外部链接。</p>
      ) : (
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead className="w-48">标题</TableHead>
              <TableHead>地址</TableHead>
              {!disabled && <TableHead className="w-16" />}
            </TableRow>
          </TableHeader>
          <TableBody>
            {draft.map((row, index) => (
              <TableRow key={row.key}>
                <TableCell>
                  <Input
                    aria-label={`第 ${index + 1} 条链接的标题`}
                    disabled={disabled}
                    value={row.title}
                    onChange={(event) => update(index, { title: event.target.value })}
                  />
                </TableCell>
                <TableCell>
                  <Input
                    aria-label={`第 ${index + 1} 条链接的地址`}
                    disabled={disabled}
                    value={row.url}
                    onChange={(event) => update(index, { url: event.target.value })}
                  />
                </TableCell>
                {!disabled && (
                  <TableCell>
                    <Button
                      variant="ghost"
                      size="sm"
                      onClick={() =>
                        setDraft((current) => current.filter((_, i) => i !== index))
                      }
                    >
                      删除
                    </Button>
                  </TableCell>
                )}
              </TableRow>
            ))}
          </TableBody>
        </Table>
      )}

      {error && (
        <p className="text-sm text-destructive" role="alert">
          {error}
        </p>
      )}

      {!disabled && (
        <div className="flex items-center gap-2">
          <Button
            variant="outline"
            size="sm"
            onClick={() =>
              setDraft((current) => [
                ...current,
                { key: `new-${Date.now()}-${current.length}`, title: "", url: "" },
              ])
            }
          >
            添加链接
          </Button>
          <Button size="sm" disabled={replace.isPending} onClick={() => void submit()}>
            保存链接
          </Button>
          <span className="text-xs text-muted-foreground">
            保存会<strong>整体替换</strong>全部链接。
          </span>
        </div>
      )}
    </div>
  );
}
