/**
 * 应用表格（「应用」页与项目详情页的「应用」Tab **共用**）。
 *
 * ## ⚠️⚠️ 为什么必须抽出来（而不是两页各写一遍）
 *
 * 「所属项目」列的**三种状态**（已确认 / 有建议 / 未关联）是本模块最要紧的一处交互
 * （`07-ui-pages` §2.5）—— 而它**很容易在两处走样**：
 * 一页把「建议：X」渲染成和「X」一样，用户就分不清
 * 「平台推的」与「我确认的」，而**建议会随项目列表变化**。
 *
 * ⚠️ 这类走样**不报错**，只表现为「两个页面的说法不一致」。
 * <p><strong>判据：同一规则只能有一处实现</strong>（{@code AGENTS.md} 硬约束 ②）。
 *
 * ## ⚠️ `showServer` 只有「应用」页需要
 *
 * 项目详情页里的应用**天然都属于那个项目**，而来源服务器仍然有用
 * （同一个项目可能跑在多台机器上）—— 因此默认也显示，只有调用方明确要求时才隐藏。
 */
import { useState } from "react";

import { Can } from "@/app/permissions/Can";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table";

import { RESOURCE_PERMISSIONS } from "../permissions";
import type { ApplicationView } from "../types";
import { LinkProjectDialog } from "./LinkProjectDialog";

/**
 * 渲染「所属项目」列（**三种状态**）。
 *
 * @param props.application 应用
 * @param props.onLink      打开关联对话框
 * @returns 单元格内容
 */
function ProjectCell({
  application,
  onLink,
}: {
  application: ApplicationView;
  onLink: () => void;
}) {
  // ① 已确认 —— **用户做的决定**
  if (application.projectId !== null) {
    return (
      <div className="flex items-center gap-2">
        <span className="font-medium">{application.projectName ?? "（项目已不存在）"}</span>
        <Badge variant="secondary">已确认</Badge>
        <Can permission={RESOURCE_PERMISSIONS.LINK}>
          <Button size="sm" variant="ghost" onClick={onLink}>
            更改
          </Button>
        </Can>
      </div>
    );
  }

  // ② 有建议 —— **平台推的**（必须与「已确认」看起来不同）
  if (application.suggestion !== null) {
    return (
      <div className="flex items-center gap-2">
        <span className="text-muted-foreground">
          建议：
          {/* ⚠️ reason 是用户能否信任这条建议的唯一依据 —— 必须能看见 */}
          <span className="font-medium text-foreground" title={application.suggestion.reason}>
            {application.suggestion.projectName}
          </span>
        </span>
        <Can permission={RESOURCE_PERMISSIONS.LINK}>
          <Button size="sm" variant="outline" onClick={onLink}>
            确认
          </Button>
        </Can>
      </div>
    );
  }

  // ③ 未关联 —— 也没有建议
  return (
    <div className="flex items-center gap-2">
      <span className="text-muted-foreground">未关联</span>
      <Can permission={RESOURCE_PERMISSIONS.LINK}>
        <Button size="sm" variant="outline" onClick={onLink}>
          选择项目
        </Button>
      </Can>
    </div>
  );
}

/**
 * 应用表格。
 *
 * @param props.applications 应用列表
 * @param props.showServer   是否显示「来源」列（默认显示）
 */
export function ApplicationTable({
  applications,
  showServer = true,
}: {
  applications: ApplicationView[];
  showServer?: boolean;
}) {
  const [linking, setLinking] = useState<ApplicationView | null>(null);

  return (
    <>
      <Table>
        <TableHeader>
          <TableRow>
            <TableHead>应用名</TableHead>
            <TableHead>身份</TableHead>
            <TableHead className="w-20">容器数</TableHead>
            <TableHead>所属项目</TableHead>
            {showServer && <TableHead>来源</TableHead>}
          </TableRow>
        </TableHeader>
        <TableBody>
          {applications.map((application) => (
            <TableRow key={application.id}>
              <TableCell className="font-medium">{application.displayName}</TableCell>
              <TableCell className="font-mono text-xs">{application.appKey}</TableCell>
              <TableCell>{application.containerCount}</TableCell>
              <TableCell>
                <ProjectCell application={application} onLink={() => setLinking(application)} />
              </TableCell>
              {showServer && (
                <TableCell className="text-muted-foreground">
                  {application.serverName || "—"}
                </TableCell>
              )}
            </TableRow>
          ))}
        </TableBody>
      </Table>

      {linking !== null && (
        <LinkProjectDialog
          application={linking}
          open
          onOpenChange={(open) => {
            if (!open) {
              setLinking(null);
            }
          }}
        />
      )}
    </>
  );
}
