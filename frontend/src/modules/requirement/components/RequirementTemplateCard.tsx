import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Can } from "@/app/permissions/Can";

import { displayPriority } from "../lib/requirement-format";
import { REQUIREMENT_PERMISSIONS } from "../permissions";
import type { RequirementTemplate } from "../types";

import { RequirementTypeBadge } from "./RequirementTypeBadge";

/**
 * 模板卡片（`07-ui-pages.md` §4.3，决策 D109：**卡片而不是表格**）。
 *
 * ## 作用域徽标是本组件最重要的信息
 *
 * 同名模板可能一个是租户级、一个是项目级，而它们对「哪些项目能用」的影响完全不同。
 * 因此徽标必须**始终可见**，且项目级要显示项目名而不是「项目级」三个字
 * ——「项目级」不能回答「是哪个项目」。
 *
 * 项目名不在模板响应里（`RequirementTemplateResponse` 只有 `projectId`），
 * 由页面用可见项目列表解析后传入；解析不到时显示 `项目 #id` 并加 `title` 说明
 * **这是降级**，而不是让用户以为项目真的叫「#12」。
 *
 * ## 已停用模板理论上不会出现在这里
 *
 * `GET /requirement-templates` 的仓储恒定过滤 `enabled = TRUE`，因此列表里
 * 正常不会有 `enabled = false` 的模板。但本组件仍然渲染「已停用」徽标：
 * 删除/停用后缓存里的旧数据可能短暂残留，静默展示一个「看起来正常」的模板
 * 会让用户误以为停用没生效。
 *
 * ## 默认负责人只显示 `员工 #id`
 *
 * 模板响应里只有 `defaultOwnerEmployeeId`，没有姓名（与需求详情的
 * `ownerName` 不同）。这里如实显示 id 并说明原因，不去猜一个名字。
 */
export interface RequirementTemplateCardProps {
  template: RequirementTemplate;
  /** 项目名（由页面用可见项目列表解析）；项目级模板解析不到时为 `null`。 */
  projectName?: string | null;
  /** 优先级中文标签（由页面用 M04 字典解析）；解析不到时为 `null`。 */
  priorityLabel?: string | null;
  /** 打开编辑对话框。 */
  onEdit: (template: RequirementTemplate) => void;
  /** 请求删除（二次确认由页面统一处理）。 */
  onDelete: (template: RequirementTemplate) => void;
}

export function RequirementTemplateCard({
  template,
  projectName = null,
  priorityLabel = null,
  onEdit,
  onDelete,
}: RequirementTemplateCardProps) {
  const tenantLevel = template.projectId === null;
  const customFieldCount = Object.keys(template.defaultCustomFields).length;

  return (
    <Card>
      <CardHeader className="pb-3">
        <div className="flex flex-wrap items-center gap-2">
          <CardTitle className="text-base">{template.name}</CardTitle>
          {tenantLevel ? (
            <Badge variant="secondary" title="所有项目都可以使用这个模板">
              租户级
            </Badge>
          ) : (
            <Badge
              variant="outline"
              title={
                projectName === null
                  ? `这个模板只对项目 #${template.projectId} 可见；项目名当前取不到（项目模块不可用或该项目不可见）`
                  : `这个模板只对「${projectName}」可见`
              }
            >
              项目：{projectName ?? `#${template.projectId}`}
            </Badge>
          )}
          {template.enabled ? null : (
            <Badge variant="destructive" title="已停用的模板不会出现在可选列表里">
              已停用
            </Badge>
          )}
        </div>
        {template.description === null || template.description === "" ? null : (
          <p className="text-sm text-muted-foreground">{template.description}</p>
        )}
      </CardHeader>

      <CardContent className="space-y-3">
        <dl className="grid grid-cols-2 gap-x-4 gap-y-2 text-sm">
          <div className="flex items-center gap-2">
            <dt className="text-muted-foreground">类型</dt>
            <dd>
              {template.defaultType === null ? (
                <span className="text-muted-foreground">不预设</span>
              ) : (
                // 不认识的取值由徽标自己原样展示（并说明前端不认识），
                // 因此这里不需要先判「是否认识」——两处判断会分叉。
                <RequirementTypeBadge requirementType={template.defaultType} />
              )}
            </dd>
          </div>

          <div className="flex items-center gap-2">
            <dt className="text-muted-foreground">优先级</dt>
            <dd>
              {template.defaultPriority === null ? (
                <span className="text-muted-foreground">不预设</span>
              ) : (
                <span title={priorityLabel === null ? "字典不可用，显示原始取值" : undefined}>
                  {displayPriority(template.defaultPriority, priorityLabel)}
                </span>
              )}
            </dd>
          </div>

          <div className="flex items-center gap-2">
            <dt className="text-muted-foreground">截止</dt>
            <dd>
              {template.defaultDueOffsetDays === null ? (
                <span className="text-muted-foreground">不预设</span>
              ) : (
                `创建后 ${template.defaultDueOffsetDays} 天`
              )}
            </dd>
          </div>

          <div className="flex items-center gap-2">
            <dt className="text-muted-foreground">默认负责人</dt>
            <dd>
              {template.defaultOwnerEmployeeId === null ? (
                <span className="text-muted-foreground">不预设</span>
              ) : (
                <span
                  className="cursor-help underline decoration-dotted underline-offset-2"
                  title="模板响应里只有员工标识，没有姓名"
                >
                  员工 #{template.defaultOwnerEmployeeId}
                </span>
              )}
            </dd>
          </div>

          <div className="flex items-center gap-2">
            <dt className="text-muted-foreground">自定义字段</dt>
            <dd>
              {customFieldCount === 0 ? (
                <span className="text-muted-foreground">无默认值</span>
              ) : (
                `${customFieldCount} 项默认值`
              )}
            </dd>
          </div>
        </dl>

        <Can permission={REQUIREMENT_PERMISSIONS.TEMPLATE_MANAGE}>
          <div className="flex gap-2">
            <Button variant="outline" size="sm" onClick={() => onEdit(template)}>
              编辑
            </Button>
            <Button variant="destructive" size="sm" onClick={() => onDelete(template)}>
              删除
            </Button>
          </div>
        </Can>
      </CardContent>
    </Card>
  );
}
