import { ArchiveRestore, TriangleAlert } from "lucide-react";

import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";

/**
 * 归档横幅。
 *
 * 三条规则（`07-ui-pages.md` §5.2）：
 *
 * 1. 用 `Alert`（shadcn/ui），不自定义样式；
 * 2. **所有写操作按钮同时禁用**——不能只靠横幅提示（用户不会看横幅）。
 *    禁用由各页面通过 `useProjectContext().archived` 完成；
 * 3. **归档项目的页面仍可正常浏览**：只读不等于不可访问（决策 D17）。
 *
 * 「恢复归档」按钮只在有 `project:archive` 权限且 `myRole ≥ OWNER` 时出现
 * （由调用方通过 `canRestore` 传入，避免本组件同时依赖权限上下文与项目角色）。
 */
export interface ArchivedBannerProps {
  /** 是否允许当前用户恢复归档。 */
  canRestore: boolean;
  /** 恢复归档回调。 */
  onRestore: () => void;
  /** 恢复请求进行中。 */
  restoring?: boolean;
}

export function ArchivedBanner({ canRestore, onRestore, restoring = false }: ArchivedBannerProps) {
  return (
    <Alert>
      <TriangleAlert />
      <AlertTitle>本项目已归档，内容为只读</AlertTitle>
      <AlertDescription>
        <p>归档后本项目的所有内容（含任务、缺陷、需求、测试用例）均为只读。归档可恢复。</p>
        {canRestore ? (
          <Button variant="outline" size="sm" disabled={restoring} onClick={onRestore}>
            <ArchiveRestore />
            {restoring ? "恢复中…" : "恢复归档"}
          </Button>
        ) : (
          <p className="text-xs">恢复归档需要项目负责人角色与归档权限。</p>
        )}
      </AlertDescription>
    </Alert>
  );
}
