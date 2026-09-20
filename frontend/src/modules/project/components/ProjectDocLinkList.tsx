import { ExternalLink, Plus } from "lucide-react";
import { useState } from "react";
import { z } from "zod";

import { Can } from "@/app/permissions/Can";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { FormDialog } from "@/components/form/form-dialog";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

import {
  useCreateDocLink,
  useDeleteDocLink,
  useUpdateDocLink,
} from "../hooks/use-project-doc-links";
import { PROJECT_PERMISSIONS } from "../permissions";
import { DOC_LINK_URL_PATTERN, PROJECT_LIMITS, type ProjectDocLink } from "../types";

/**
 * 文档链接列表。
 *
 * 四条规则（`07-ui-pages.md` §4.2、§4.7）：
 *
 * 1. **只存链接，不存文档内容**（决策 D6）：M06 不抓取 URL 内容，因此没有出网请求，
 *    也就没有 SSRF 面；
 * 2. **只渲染可安全打开的链接**：只有匹配 `http` / `https` 的地址才渲染成 `<a>`。
 *    后端已经校验过协议，但渲染侧再判一次的成本极低，而「把一个 `javascript:` 地址
 *    渲染成可点链接」的后果极高——这是纵深防御，不是不信任后端；
 * 3. **`rel="noopener noreferrer"`**：新窗口打开外链时，不给目标页 `window.opener`
 *    的控制权（`noopener`）也不泄露来源（`noreferrer`）；
 * 4. **上限提示**：文档链接上限 50。达到上限时禁用「添加」并说明原因，
 *    而不是让用户填完表单才收到 400。
 *
 * 写权限复用 `project:update`（没有独立的 `project:doc-link:manage`，
 * 文档链接与「改项目描述」同级）。
 */
const docLinkFormSchema = z.object({
  title: z.string().min(1, "请填写标题").max(128, "标题不能超过 128 个字符"),
  url: z
    .string()
    .min(1, "请填写地址")
    .max(1024, "地址不能超过 1024 个字符")
    .refine(
      (value) => DOC_LINK_URL_PATTERN.test(value),
      "必须是 http / https 绝对地址（只支持这两种协议）",
    ),
  sortOrder: z.string().regex(/^\d*$/, "排序号必须是非负整数"),
});

type DocLinkFormValues = z.infer<typeof docLinkFormSchema>;

function DocLinkFormDialog({
  open,
  onOpenChange,
  projectId,
  link,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  projectId: number;
  link?: ProjectDocLink | null;
}) {
  const isEdit = link !== null && link !== undefined;
  const createLink = useCreateDocLink(projectId);
  const updateLink = useUpdateDocLink(projectId);
  const mutation = isEdit ? updateLink : createLink;

  return (
    <FormDialog<DocLinkFormValues>
      open={open}
      onOpenChange={onOpenChange}
      title={isEdit ? "编辑文档链接" : "添加文档链接"}
      description="只保存链接，不保存文档内容；协议仅支持 http / https。"
      schema={docLinkFormSchema}
      defaultValues={{
        title: link?.title ?? "",
        url: link?.url ?? "",
        sortOrder: String(link?.sortOrder ?? 10),
      }}
      submitText={isEdit ? "保存" : "添加"}
      submitting={mutation.isPending}
      error={mutation.error}
      onSubmit={(values) => {
        const sortOrder = values.sortOrder.trim() === "" ? undefined : Number(values.sortOrder);
        const payload = { title: values.title, url: values.url.trim(), sortOrder };

        if (isEdit && link !== null && link !== undefined) {
          updateLink.mutate({ linkId: link.id, payload }, { onSuccess: () => onOpenChange(false) });
          return;
        }
        createLink.mutate(payload, { onSuccess: () => onOpenChange(false) });
      }}
    >
      {(form) => (
        <>
          <div className="space-y-2">
            <Label htmlFor="doc-link-title">标题</Label>
            <Input id="doc-link-title" placeholder="技术方案" {...form.register("title")} />
            {form.formState.errors.title ? (
              <p className="text-xs text-destructive">{form.formState.errors.title.message}</p>
            ) : null}
          </div>

          <div className="space-y-2">
            <Label htmlFor="doc-link-url">地址</Label>
            <Input
              id="doc-link-url"
              placeholder="https://example.com/doc"
              className="font-mono text-xs"
              {...form.register("url")}
            />
            {form.formState.errors.url ? (
              <p className="text-xs text-destructive">{form.formState.errors.url.message}</p>
            ) : null}
          </div>

          <div className="space-y-2">
            <Label htmlFor="doc-link-sort">排序值</Label>
            <Input
              id="doc-link-sort"
              inputMode="numeric"
              placeholder="越小越靠前"
              className="w-40"
              {...form.register("sortOrder")}
            />
            {form.formState.errors.sortOrder ? (
              <p className="text-xs text-destructive">{form.formState.errors.sortOrder.message}</p>
            ) : null}
          </div>
        </>
      )}
    </FormDialog>
  );
}

type DialogState =
  | { kind: "create" }
  | { kind: "edit"; link: ProjectDocLink }
  | { kind: "delete"; link: ProjectDocLink }
  | null;

export interface ProjectDocLinkListProps {
  projectId: number;
  links: ProjectDocLink[];
  /** 是否允许写（归档项目应为 false）。 */
  writable: boolean;
}

export function ProjectDocLinkList({ projectId, links, writable }: ProjectDocLinkListProps) {
  const deleteLink = useDeleteDocLink(projectId);
  const [dialog, setDialog] = useState<DialogState>(null);
  const limitReached = links.length >= PROJECT_LIMITS.DOC_LINK_MAX_COUNT;

  return (
    <div className="space-y-3 rounded-lg border p-4">
      <div className="flex items-center justify-between">
        <div>
          <h2 className="text-sm font-medium">文档链接</h2>
          <p className="text-xs text-muted-foreground">
            {links.length} / 上限 {PROJECT_LIMITS.DOC_LINK_MAX_COUNT}。只保存链接，不抓取内容。
          </p>
        </div>
        <Can permission={PROJECT_PERMISSIONS.UPDATE}>
          <Button
            variant="outline"
            size="sm"
            disabled={!writable || limitReached}
            title={
              writable
                ? limitReached
                  ? "文档链接数已达上限，请先删除不再使用的链接"
                  : undefined
                : "项目已归档，内容为只读"
            }
            onClick={() => setDialog({ kind: "create" })}
          >
            <Plus />
            添加链接
          </Button>
        </Can>
      </div>

      {links.length === 0 ? (
        <p className="text-sm text-muted-foreground">还没有文档链接。</p>
      ) : (
        <ul className="space-y-1">
          {links.map((link) => (
            <li key={link.id} className="flex items-center gap-2 text-sm">
              {DOC_LINK_URL_PATTERN.test(link.url) ? (
                <a
                  href={link.url}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="flex items-center gap-1 hover:underline"
                >
                  {link.title}
                  <ExternalLink className="size-3" aria-hidden />
                </a>
              ) : (
                <span title="地址不是 http / https，出于安全考虑不渲染为可点击链接">
                  {link.title}（地址协议不受支持，已禁用点击）
                </span>
              )}
              <span className="truncate font-mono text-xs text-muted-foreground">{link.url}</span>
              <Can permission={PROJECT_PERMISSIONS.UPDATE}>
                <span className="ml-auto flex shrink-0 items-center gap-2">
                  <button
                    type="button"
                    className="text-xs text-muted-foreground hover:underline disabled:opacity-50"
                    disabled={!writable}
                    onClick={() => setDialog({ kind: "edit", link })}
                  >
                    编辑
                  </button>
                  <button
                    type="button"
                    className="text-xs text-destructive hover:underline disabled:opacity-50"
                    disabled={!writable}
                    onClick={() => setDialog({ kind: "delete", link })}
                  >
                    删除
                  </button>
                </span>
              </Can>
            </li>
          ))}
        </ul>
      )}

      {dialog?.kind === "create" ? (
        <DocLinkFormDialog
          key="doc-link-create"
          open
          projectId={projectId}
          onOpenChange={(open) => {
            if (!open) {
              setDialog(null);
            }
          }}
        />
      ) : null}

      {dialog?.kind === "edit" ? (
        <DocLinkFormDialog
          key={`doc-link-edit-${dialog.link.id}`}
          open
          projectId={projectId}
          link={dialog.link}
          onOpenChange={(open) => {
            if (!open) {
              setDialog(null);
            }
          }}
        />
      ) : null}

      <ConfirmDialog
        open={dialog?.kind === "delete"}
        onOpenChange={(open) => {
          if (!open) {
            setDialog(null);
          }
        }}
        title="删除文档链接"
        description={dialog?.kind === "delete" ? `链接「${dialog.link.title}」将被删除。` : ""}
        destructive
        confirmText="确认删除"
        submitting={deleteLink.isPending}
        error={deleteLink.error}
        onConfirm={() => {
          if (dialog?.kind === "delete") {
            deleteLink.mutate(dialog.link.id, { onSuccess: () => setDialog(null) });
          }
        }}
      />
    </div>
  );
}
