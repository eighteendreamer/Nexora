import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { z } from "zod";

import { FormDialog } from "@/components/form/form-dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { useAuthStore } from "@/modules/iam/auth/auth-store";
import { organizationApi } from "@/modules/organization/api";
import type { Organization } from "@/modules/organization/types";

import { useCreateProject, useUpdateProject } from "../hooks/use-projects";
import {
  PROJECT_CODE_HINT,
  PROJECT_CODE_PATTERN,
  PROJECT_HEALTH_STATUSES,
  PROJECT_HEALTH_STATUS_LABELS,
  PROJECT_TYPES,
  PROJECT_TYPE_LABELS,
  type CreateProjectPayload,
  type ProjectDetail,
  type ProjectHealthStatus,
  type ProjectType,
} from "../types";

import { ProjectCodeInput } from "./ProjectCodeInput";
import { ProjectLeadPicker } from "./ProjectLeadPicker";

/**
 * 创建 / 编辑项目对话框。
 *
 * 三个刻意的取舍：
 *
 * 1. **编辑时编码只读展示**：编码创建后不可修改（后端收到非空 `code` 直接返回
 *    `PROJECT_CODE_INVALID`）。界面上把它显示为等宽只读文本并说明原因，
 *    比「输入框禁用」更清楚——禁用的输入框会让人以为「可能有权限就能改」；
 * 2. **编辑时没有「负责人」字段**：改 `leadEmployeeId` 等价于**转移负责人**，
 *    是独立的高危动作（需要独立审计动作名 + 二次确认，决策 D66）。
 *    把它混进「保存」里会让用户以为只是改了个字段，而实际发生了控制权转移。
 *    转移走设置页的专用对话框；
 * 3. **创建时没有自定义字段输入**：M04 尚未交付 `CustomFieldWriteFacade`，
 *    后端在「取值非空」时返回 503。让用户填完一屏字段才失败是最差的体验
 *    ——因此创建表单里不提供这些输入，并如实说明原因。
 *
 * 归属企业从当前租户的企业列表按名称 / 编码搜索并选择，内部 ID 只用于提交。
 * 项目创建的企业可见范围仍由后端校验，不将列表候选视为写入授权。
 * 更换企业时清空负责人；平台会话不能创建租户项目。
 */
const projectFormSchema = z.object({
  organizationId: z.string().regex(/^[1-9]\d*$/, "请选择归属企业"),
  leadEmployeeId: z.number().nullable(),
  code: z.string().regex(PROJECT_CODE_PATTERN, PROJECT_CODE_HINT),
  name: z.string().min(1, "请填写项目名称").max(128, "项目名称不能超过 128 个字符"),
  description: z.string().max(2000, "项目描述不能超过 2000 个字符"),
  startDate: z.string(),
  targetDate: z.string(),
  projectType: z.enum(PROJECT_TYPES),
  healthStatus: z.enum(PROJECT_HEALTH_STATUSES),
  repoUrl: z.string().max(512, "代码仓库地址不能超过 512 个字符"),
});

type ProjectFormValues = z.infer<typeof projectFormSchema>;

function ProjectOrganizationPicker({
  tenantId,
  value,
  onChange,
}: {
  tenantId: number | null;
  value: number | null;
  onChange: (id: number) => void;
}) {
  const [keyword, setKeyword] = useState("");
  const [selected, setSelected] = useState<Organization | null>(null);
  const query = useQuery({
    queryKey: ["project", "organization-picker", tenantId, keyword.trim()],
    queryFn: () =>
      organizationApi.list({
        status: "ACTIVE",
        keyword: keyword.trim() || undefined,
        page: 1,
        pageSize: 100,
      }),
    enabled: tenantId != null && tenantId > 0,
  });
  const rows = (query.data?.records ?? []).filter((row) => row.status === "ACTIVE");
  const options =
    selected && selected.id === value && !rows.some((row) => row.id === value)
      ? [selected, ...rows]
      : rows;

  return (
    <div className="space-y-2">
      <Input
        aria-label="搜索企业"
        placeholder="按名称 / 编码搜索"
        value={keyword}
        onChange={(event) => setKeyword(event.target.value)}
      />
      <select
        id="project-organization"
        className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm"
        value={value === null ? "" : String(value)}
        disabled={query.isPending || query.isError || options.length === 0}
        onChange={(event) => {
          const organization = options.find((row) => String(row.id) === event.target.value);
          if (organization) {
            setSelected(organization);
            onChange(organization.id);
          }
        }}
      >
        <option value="" disabled>
          请选择归属企业
        </option>
        {options.map((row) => (
          <option key={row.id} value={row.id}>
            {row.name}（{row.code}）
          </option>
        ))}
      </select>
      {query.isPending ? <p className="text-xs text-muted-foreground">正在加载企业…</p> : null}
      {query.isError ? (
        <div className="flex items-center gap-2 text-xs text-destructive">
          企业列表加载失败
          <Button type="button" variant="outline" size="sm" onClick={() => void query.refetch()}>
            重试
          </Button>
        </div>
      ) : query.isSuccess && rows.length === 0 ? (
        <p className="text-xs text-muted-foreground">
          {keyword.trim() ? "没有匹配的正常企业" : "当前租户没有正常企业，请联系管理员"}
        </p>
      ) : null}
      {(query.data?.total ?? 0) > 100 ? (
        <p className="text-xs text-muted-foreground">请按名称或编码进一步搜索。</p>
      ) : null}
    </div>
  );
}

export interface ProjectFormDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /**
   * 编辑时传入；不传表示创建。
   *
   * 类型刻意是 `ProjectDetail` 而不是 `ProjectListItem`：更新接口**必须**带
   * `version`（乐观锁），而 `version` 只有详情接口返回。若允许传列表项，
   * 就只能编造一个版本号——那会让乐观锁静默失效。
   */
  project?: ProjectDetail | null;
}

export function ProjectFormDialog({ open, onOpenChange, project = null }: ProjectFormDialogProps) {
  const isEdit = project !== null;
  const createProject = useCreateProject();
  const updateProject = useUpdateProject();
  const mutation = isEdit ? updateProject : createProject;

  const [duplicate, setDuplicate] = useState(false);
  const [localError, setLocalError] = useState<string | null>(null);

  const tenantId = useAuthStore((state) => state.tenantId);

  if (!isEdit && !(tenantId != null && tenantId > 0)) {
    return (
      <Dialog open={open} onOpenChange={onOpenChange}>
        <DialogContent>
          <DialogHeader>
            <DialogTitle>创建项目需要业务租户</DialogTitle>
            <DialogDescription>
              请使用目标租户中有项目创建权限的账号登录，再选择归属企业。
            </DialogDescription>
          </DialogHeader>
        </DialogContent>
      </Dialog>
    );
  }

  return (
    <FormDialog<ProjectFormValues>
      open={open}
      onOpenChange={onOpenChange}
      title={isEdit ? "编辑项目" : "创建项目"}
      schema={projectFormSchema}
      defaultValues={{
        organizationId: project === null ? "" : String(project.organizationId),
        leadEmployeeId: null,
        code: project?.code ?? "",
        name: project?.name ?? "",
        description: project?.description ?? "",
        startDate: project?.startDate ?? "",
        targetDate: project?.targetDate ?? "",
        projectType: (project?.projectType ?? "SCRUM") as ProjectType,
        healthStatus: (project?.healthStatus ?? "ON_TRACK") as ProjectHealthStatus,
        repoUrl: project?.repoUrl ?? "",
      }}
      submitText={isEdit ? "保存" : "创建"}
      submitting={mutation.isPending}
      error={mutation.error}
      onSubmit={(values) => {
        setLocalError(null);

        const startDate = values.startDate.trim();
        const targetDate = values.targetDate.trim();
        if (startDate !== "" && targetDate !== "" && startDate > targetDate) {
          setLocalError("开始日期不能晚于目标日期。");
          return;
        }
        if (!isEdit && duplicate) {
          setLocalError("该编码在本租户内已被占用，请换一个。");
          return;
        }

        if (isEdit && project !== null) {
          updateProject.mutate(
            {
              projectId: project.id,
              payload: {
                name: values.name,
                description: values.description,
                startDate: startDate === "" ? undefined : startDate,
                targetDate: targetDate === "" ? undefined : targetDate,
                projectType: values.projectType,
                healthStatus: values.healthStatus,
                repoUrl: values.repoUrl.trim(),
                // 详情接口返回的 version：乐观锁必填，不匹配返回 409
                version: project.version,
              },
            },
            { onSuccess: () => onOpenChange(false) },
          );
          return;
        }

        const payload: CreateProjectPayload = {
          organizationId: Number(values.organizationId),
          code: values.code.trim().toUpperCase(),
          name: values.name,
          description: values.description.trim() === "" ? undefined : values.description,
          // 不设负责人时字段**整个不传**（而不是传 null）：后端以「字段缺省」
          // 表达「不指定」，此时创建人自己成为负责人。
          leadEmployeeId: values.leadEmployeeId === null ? undefined : values.leadEmployeeId,
          startDate: startDate === "" ? undefined : startDate,
          targetDate: targetDate === "" ? undefined : targetDate,
          projectType: values.projectType,
          healthStatus: values.healthStatus,
          repoUrl: values.repoUrl.trim() === "" ? undefined : values.repoUrl.trim(),
        };
        createProject.mutate(payload, { onSuccess: () => onOpenChange(false) });
      }}
    >
      {(form) => {
        // 只有选中的企业 ID 才用于加载负责人候选。
        const rawOrganizationId = form.watch("organizationId");
        const organizationIdValue =
          /^\d+$/.test(rawOrganizationId) && Number(rawOrganizationId) > 0
            ? Number(rawOrganizationId)
            : null;

        return (
          <>
            {isEdit ? (
              <div className="space-y-2">
                <Label htmlFor="project-code-readonly">项目编码</Label>
                <p
                  id="project-code-readonly"
                  className="font-mono text-sm"
                  title="编码创建后不可修改：它会被外部系统引用，改了会让所有引用失效"
                >
                  {project?.code}
                </p>
              </div>
            ) : (
              <div className="space-y-2">
                <Label htmlFor="project-code">项目编码</Label>
                <ProjectCodeInput
                  id="project-code"
                  value={form.watch("code")}
                  onChange={(value) => form.setValue("code", value, { shouldValidate: true })}
                  onDuplicateChange={setDuplicate}
                />
              </div>
            )}

            <div className="space-y-2">
              <Label htmlFor="project-name">项目名称</Label>
              <Input id="project-name" placeholder="Nexora 平台建设" {...form.register("name")} />
              {form.formState.errors.name ? (
                <p className="text-xs text-destructive">{form.formState.errors.name.message}</p>
              ) : null}
            </div>

            {isEdit ? null : (
              <div className="grid grid-cols-2 gap-4">
                <div className="space-y-2">
                  <Label htmlFor="project-organization">归属企业</Label>
                  <ProjectOrganizationPicker
                    tenantId={tenantId}
                    value={organizationIdValue}
                    onChange={(id) => {
                      form.setValue("organizationId", String(id), { shouldValidate: true });
                      form.setValue("leadEmployeeId", null);
                    }}
                  />
                  {form.formState.errors.organizationId ? (
                    <p className="text-xs text-destructive">
                      {form.formState.errors.organizationId.message}
                    </p>
                  ) : null}
                </div>
                <div className="space-y-2">
                  <Label htmlFor="project-lead">负责人（可空）</Label>
                  <ProjectLeadPicker
                    key={organizationIdValue ?? "unselected"}
                    id="project-lead"
                    organizationId={organizationIdValue}
                    value={form.watch("leadEmployeeId")}
                    onChange={(id) => form.setValue("leadEmployeeId", id)}
                    emptyOptionLabel="不指定（由我担任）"
                  />
                </div>
              </div>
            )}

            <div className="space-y-2">
              <Label htmlFor="project-description">项目描述</Label>
              <Input
                id="project-description"
                placeholder="可空，最多 2000 字"
                {...form.register("description")}
              />
              {form.formState.errors.description ? (
                <p className="text-xs text-destructive">
                  {form.formState.errors.description.message}
                </p>
              ) : null}
            </div>

            <div className="grid grid-cols-2 gap-4">
              <div className="space-y-2">
                <Label htmlFor="project-start">开始日期</Label>
                <Input id="project-start" type="date" {...form.register("startDate")} />
              </div>
              <div className="space-y-2">
                <Label htmlFor="project-target">目标日期</Label>
                <Input id="project-target" type="date" {...form.register("targetDate")} />
              </div>
            </div>

            <div className="grid grid-cols-2 gap-4">
              <div className="space-y-2">
                <Label htmlFor="project-type">研发模式</Label>
                <select
                  id="project-type"
                  className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm"
                  {...form.register("projectType")}
                >
                  {PROJECT_TYPES.map((t) => (
                    <option key={t} value={t}>
                      {PROJECT_TYPE_LABELS[t]}
                    </option>
                  ))}
                </select>
              </div>
              <div className="space-y-2">
                <Label htmlFor="project-health">健康度</Label>
                <select
                  id="project-health"
                  className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm"
                  {...form.register("healthStatus")}
                >
                  {PROJECT_HEALTH_STATUSES.map((s) => (
                    <option key={s} value={s}>
                      {PROJECT_HEALTH_STATUS_LABELS[s]}
                    </option>
                  ))}
                </select>
              </div>
            </div>

            <div className="space-y-2">
              <Label htmlFor="project-repo-url">代码仓库地址</Label>
              <Input
                id="project-repo-url"
                placeholder="https://git.example.com/org/repo.git"
                {...form.register("repoUrl")}
              />
              {form.formState.errors.repoUrl ? (
                <p className="text-xs text-destructive">{form.formState.errors.repoUrl.message}</p>
              ) : null}
            </div>

            {localError ? <p className="text-sm text-destructive">{localError}</p> : null}
          </>
        );
      }}
    </FormDialog>
  );
}
