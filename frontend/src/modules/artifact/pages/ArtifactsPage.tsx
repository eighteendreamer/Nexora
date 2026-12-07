/**
 * 制品列表（`/artifacts`）—— `07` §三。
 *
 * ## ⚠️ 三种「空」要分得开（`07` §3.3）
 *
 * | 状态 | 文案与出口 |
 * |---|---|
 * | 没有仓库 | 「还没有制品仓库」+ 去建仓库 |
 * | 有仓库但没有制品 | 「还没有制品」+ 登记 |
 * | 筛选无结果 | 「没有符合条件的制品」+ 清除筛选 |
 *
 * 三者混成一个「暂无数据」会让用户不知道下一步该做什么。
 *
 * ## ⚠️⚠️ 登记文件是**四步**，且**不自己实现上传**
 *
 * 文件类制品：`FileDropzone`（M19）内部完成「预分配 → 直传 → 核实」三步，
 * 本页只做第 ④ 步「登记」。⚠️ 因此本模块**没有**任何原生 `fetch`。
 *
 * ## ⚠️⚠️ 单文件上限实际是 **8 MiB**
 *
 * M19 的分片上传尚未接通（其 `use-presigned-upload` 在 `>8 MiB` 时明确抛错）。
 * 这里**不掩盖**：文件超过 8 MiB 时对话框直接说明原因，
 * 而不是让用户等 30 秒后看到一个后端错误（`00` §六 #9 已登记）。
 */
import { Package, Plus } from "lucide-react";
import { useState } from "react";
import { z } from "zod";

import { Can } from "@/app/permissions/Can";
import { DataTable } from "@/components/data-table";
import { FormDialog } from "@/components/form/form-dialog";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { formatAbsoluteTime, formatRelativeTime } from "@/lib/time-format";
import { useRuns } from "@/modules/cicd/hooks/use-cicd";
import { FileDropzone } from "@/modules/storage";
import type { StorageObjectView } from "@/modules/storage/types";

import { ArtifactStatusBadge, ArtifactTypeBadge } from "../components/ArtifactTypeBadge";
import {
  ARTIFACT_PAGE_SIZE,
  useArtifacts,
  useRegisterArtifact,
  useRepositories,
} from "../hooks/use-artifact";
import { formatSize, shortChecksum } from "../lib/artifact-display";
import { describeArtifactError } from "../lib/artifact-error-messages";
import { sha256OfFile } from "../lib/sha256";
import { ARTIFACT_PERMISSIONS } from "../permissions";
import type { Artifact, ArtifactFileType, ArtifactFilters, ArtifactKind } from "../types";

/** 文件类型下拉（与后端 `FileType` 的 7 个值一致）。 */
const FILE_TYPES: ArtifactFileType[] = ["JAR", "ZIP", "TAR", "BINARY", "APK", "DEB", "RPM"];

/**
 * 登记表单的**文本字段**。
 *
 * ⚠️ 仓库 / 类型 / 文件这些「选择型 + 需要副作用（上传）」的字段留在组件 state：
 * 把它们塞进 RHF 会让「上传进度」变成一个表单字段，而它并不是用户输入。
 */
const registerSchema = z.object({
  version: z
    .string()
    .min(1, "请填写版本号")
    .max(64, "版本号不能超过 64 个字符")
    .regex(/^[A-Za-z0-9._+-]+$/, "只允许字母 / 数字 / `.` `_` `+` `-`"),
  sha256: z.string().optional(),
  ociRegistry: z.string().optional(),
  ociProject: z.string().optional(),
  ociRepository: z.string().optional(),
  ociTag: z.string().optional(),
  sourceRunId: z.string().optional(),
  description: z.string().max(200, "描述不能超过 200 个字符").optional(),
});

type RegisterValues = z.infer<typeof registerSchema>;

const EMPTY_VALUES: RegisterValues = {
  version: "",
  sha256: "",
  ociRegistry: "",
  ociProject: "",
  ociRepository: "",
  ociTag: "",
  sourceRunId: "",
  description: "",
};

export function ArtifactsPage() {
  const [filters, setFilters] = useState<ArtifactFilters>({});
  const [page, setPage] = useState(1);
  const artifacts = useArtifacts(filters, page);
  const repositories = useRepositories();
  const runs = useRuns({}, 1);
  const register = useRegisterArtifact();

  const [dialogOpen, setDialogOpen] = useState(false);
  const [repositoryId, setRepositoryId] = useState<number | null>(null);
  const [kind, setKind] = useState<ArtifactKind>("FILE");
  const [fileType, setFileType] = useState<ArtifactFileType>("JAR");
  const [storageKey, setStorageKey] = useState("");
  const [sizeBytes, setSizeBytes] = useState(0);
  const [computedSha256, setComputedSha256] = useState("");
  const [uploadedName, setUploadedName] = useState("");
  const [fileError, setFileError] = useState<string | null>(null);

  const repositoryOptions = repositories.data ?? [];
  const records = artifacts.data?.records ?? [];
  const hasFilter =
    filters.repositoryId != null ||
    filters.kind != null ||
    filters.status != null ||
    filters.expired != null ||
    (filters.q != null && filters.q !== "");

  const resetDialog = () => {
    setRepositoryId(null);
    setKind("FILE");
    setFileType("JAR");
    setStorageKey("");
    setSizeBytes(0);
    setComputedSha256("");
    setUploadedName("");
    setFileError(null);
  };

  const openDialog = () => {
    resetDialog();
    setDialogOpen(true);
  };

  /**
   * 上传完成（M19 的三步已经跑完）→ 算校验和。
   *
   * ⚠️ 算不出来时**清空 sha256 并报错**（阻止提交）—— 绝不提交一个假校验和。
   */
  const handleUploaded = async (object: StorageObjectView, file: File) => {
    setFileError(null);
    setStorageKey(object.key);
    setSizeBytes(file.size);
    setUploadedName(file.name);
    try {
      setComputedSha256(await sha256OfFile(file));
    } catch (error) {
      setComputedSha256("");
      setFileError(error instanceof Error ? error.message : "无法计算校验和");
    }
  };

  const submit = (values: RegisterValues) => {
    if (repositoryId === null) {
      return;
    }
    const isFile = kind === "FILE";
    register.mutate(
      {
        repositoryId,
        version: values.version,
        kind,
        fileType: isFile ? fileType : null,
        storageKey: isFile ? storageKey : null,
        sha256: (isFile ? computedSha256 : (values.sha256 ?? "")).trim(),
        sizeBytes: isFile ? sizeBytes : 0,
        ociRegistry: isFile ? null : (values.ociRegistry ?? ""),
        ociProject: isFile ? null : (values.ociProject ?? ""),
        ociRepository: isFile ? null : (values.ociRepository ?? ""),
        ociTag: isFile ? null : (values.ociTag ?? ""),
        sourceRunId:
          values.sourceRunId === undefined || values.sourceRunId === ""
            ? null
            : Number(values.sourceRunId),
        description:
          values.description === undefined || values.description === "" ? null : values.description,
        confirmed: true,
      },
      { onSuccess: () => setDialogOpen(false) },
    );
  };

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <h1 className="text-xl font-semibold tracking-tight">制品</h1>
        <Can permission={ARTIFACT_PERMISSIONS.MANAGE}>
          <Button onClick={openDialog} disabled={repositoryOptions.length === 0}>
            <Plus />
            登记制品
          </Button>
        </Can>
      </div>

      <div className="flex flex-wrap items-center gap-2">
        <Select
          value={filters.repositoryId == null ? "all" : String(filters.repositoryId)}
          onValueChange={(value) => {
            setFilters((prev) => ({
              ...prev,
              repositoryId: value === "all" ? null : Number(value),
            }));
            setPage(1);
          }}
        >
          <SelectTrigger className="w-44">
            <SelectValue placeholder="仓库" />
          </SelectTrigger>
          <SelectContent>
            <SelectItem value="all">全部仓库</SelectItem>
            {repositoryOptions.map((repository) => (
              <SelectItem key={repository.id} value={String(repository.id)}>
                {repository.name}
              </SelectItem>
            ))}
          </SelectContent>
        </Select>

        <Select
          value={filters.kind ?? "all"}
          onValueChange={(value) => {
            setFilters((prev) => ({
              ...prev,
              kind: value === "all" ? null : (value as ArtifactKind),
            }));
            setPage(1);
          }}
        >
          <SelectTrigger className="w-32">
            <SelectValue placeholder="类型" />
          </SelectTrigger>
          <SelectContent>
            <SelectItem value="all">全部类型</SelectItem>
            <SelectItem value="FILE">文件</SelectItem>
            <SelectItem value="OCI">OCI 镜像</SelectItem>
          </SelectContent>
        </Select>

        <Select
          value={filters.status ?? "all"}
          onValueChange={(value) => {
            setFilters((prev) => ({
              ...prev,
              status: value === "all" ? null : (value as "AVAILABLE" | "DELETED"),
            }));
            setPage(1);
          }}
        >
          <SelectTrigger className="w-32">
            <SelectValue placeholder="状态" />
          </SelectTrigger>
          <SelectContent>
            <SelectItem value="all">全部状态</SelectItem>
            <SelectItem value="AVAILABLE">正常</SelectItem>
            <SelectItem value="DELETED">已删除</SelectItem>
          </SelectContent>
        </Select>

        {/* ⚠️ 过期是**独立条件**，不是状态（02 §3.2） */}
        <Button
          variant={filters.expired === true ? "default" : "outline"}
          size="sm"
          onClick={() => {
            setFilters((prev) => ({ ...prev, expired: prev.expired === true ? null : true }));
            setPage(1);
          }}
        >
          只看已过期
        </Button>

        <Input
          className="w-52"
          placeholder="搜索版本…"
          value={filters.q ?? ""}
          onChange={(event) => {
            setFilters((prev) => ({
              ...prev,
              q: event.target.value === "" ? null : event.target.value,
            }));
            setPage(1);
          }}
        />

        {hasFilter ? (
          <Button
            variant="ghost"
            size="sm"
            onClick={() => {
              setFilters({});
              setPage(1);
            }}
          >
            清除筛选
          </Button>
        ) : null}
      </div>

      <DataTable
        columns={[
          {
            key: "version",
            header: "版本",
            cell: (artifact: Artifact) => (
              <a
                className="font-medium underline-offset-4 hover:underline"
                href={`/artifacts/${artifact.id}`}
              >
                {artifact.version}
              </a>
            ),
          },
          {
            key: "repository",
            header: "仓库",
            cell: (artifact) => <span className="text-sm">{artifact.repositoryName ?? "—"}</span>,
          },
          {
            key: "type",
            header: "类型",
            cell: (artifact) => (
              <ArtifactTypeBadge kind={artifact.kind} fileType={artifact.fileType} />
            ),
          },
          {
            key: "size",
            header: "大小",
            cell: (artifact) => (
              <span className="text-sm">{formatSize(artifact.sizeBytes, artifact.kind)}</span>
            ),
          },
          {
            key: "checksum",
            header: "校验和",
            cell: (artifact) => (
              <span className="font-mono text-xs" title={artifact.sha256}>
                {shortChecksum(artifact.sha256)}
              </span>
            ),
          },
          {
            key: "sourceRun",
            header: "来源构建",
            cell: (artifact) =>
              artifact.sourceRunId === null ? (
                <span className="text-muted-foreground text-sm">—</span>
              ) : (
                <a
                  className="text-sm underline-offset-4 hover:underline"
                  href={`/ci/runs/${artifact.sourceRunId}`}
                >
                  #{artifact.sourceRunId}
                </a>
              ),
          },
          {
            key: "createdAt",
            header: "登记时间",
            cell: (artifact) => (
              <span
                className="text-muted-foreground text-xs"
                title={formatAbsoluteTime(artifact.createdAt)}
              >
                {formatRelativeTime(artifact.createdAt)}
              </span>
            ),
          },
          {
            key: "status",
            header: "状态",
            cell: (artifact) => (
              <ArtifactStatusBadge status={artifact.status} expired={artifact.expired} />
            ),
          },
        ]}
        rows={records}
        rowKey={(artifact) => artifact.id}
        loading={artifacts.isLoading}
        error={artifacts.error}
        emptyText={
          repositoryOptions.length === 0 ? "暂无制品仓库" : hasFilter ? "无匹配制品" : "暂无制品"
        }
        emptyAction={
          repositoryOptions.length === 0 ? (
            <Button
              variant="outline"
              onClick={() => {
                window.location.href = "/artifacts/repositories";
              }}
            >
              <Package />
              去建仓库
            </Button>
          ) : hasFilter ? (
            <Button
              variant="outline"
              onClick={() => {
                setFilters({});
                setPage(1);
              }}
            >
              清除筛选
            </Button>
          ) : null
        }
        onRetry={() => void artifacts.refetch()}
        pagination={{
          page,
          pageSize: ARTIFACT_PAGE_SIZE,
          total: artifacts.data?.total ?? 0,
          onPageChange: setPage,
        }}
      />

      <FormDialog
        open={dialogOpen}
        onOpenChange={setDialogOpen}
        title="登记制品"
        schema={registerSchema}
        defaultValues={EMPTY_VALUES}
        submitting={register.isPending}
        error={register.error}
        submitText="登记"
        onSubmit={submit}
      >
        {(form) => (
          <>
            <div className="space-y-2">
              <Label htmlFor="artifact-repository">仓库</Label>
              <Select
                value={repositoryId === null ? "" : String(repositoryId)}
                onValueChange={(value) => {
                  const nextId = Number(value);
                  setRepositoryId(nextId);
                  const chosen = repositoryOptions.find((item) => item.id === nextId);
                  if (chosen) {
                    setKind(chosen.kind);
                  }
                }}
              >
                <SelectTrigger id="artifact-repository">
                  <SelectValue placeholder="选择仓库" />
                </SelectTrigger>
                <SelectContent>
                  {repositoryOptions.map((repository) => (
                    <SelectItem
                      key={repository.id}
                      value={String(repository.id)}
                      disabled={!repository.enabled}
                    >
                      {repository.name}（{repository.kind}
                      {repository.enabled ? "" : " · 已停用"}）
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>

            <div className="space-y-2">
              <Label htmlFor="artifact-version">版本</Label>
              <Input id="artifact-version" placeholder="1.2.3" {...form.register("version")} />
              {form.formState.errors.version ? (
                <p className="text-destructive text-xs">{form.formState.errors.version.message}</p>
              ) : null}
            </div>

            <div className="space-y-2">
              <Label htmlFor="artifact-kind">类型（随所选仓库自动匹配）</Label>
              <Select
                value={kind}
                disabled={repositoryId !== null}
                onValueChange={(value) => setKind(value as ArtifactKind)}
              >
                <SelectTrigger id="artifact-kind">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="FILE">文件（上传到对象存储）</SelectItem>
                  <SelectItem value="OCI">OCI 镜像（只登记坐标）</SelectItem>
                </SelectContent>
              </Select>
            </div>

            {kind === "FILE" ? (
              <>
                <div className="space-y-2">
                  <Label htmlFor="artifact-file-type">文件类型</Label>
                  <Select
                    value={fileType}
                    onValueChange={(value) => setFileType(value as ArtifactFileType)}
                  >
                    <SelectTrigger id="artifact-file-type">
                      <SelectValue />
                    </SelectTrigger>
                    <SelectContent>
                      {FILE_TYPES.map((type) => (
                        <SelectItem key={type} value={type}>
                          {type}
                        </SelectItem>
                      ))}
                    </SelectContent>
                  </Select>
                </div>

                <div className="space-y-2">
                  <Label>文件</Label>
                  <FileDropzone onUploaded={(object, file) => void handleUploaded(object, file)} />
                  {uploadedName !== "" ? (
                    <p className="text-xs">
                      已上传：{uploadedName}（{formatSize(sizeBytes, "FILE")}）
                    </p>
                  ) : null}
                  {fileError !== null ? (
                    <Alert variant="destructive">
                      <AlertDescription>{fileError}</AlertDescription>
                    </Alert>
                  ) : null}
                  <p className="text-muted-foreground text-xs">
                    sha256：{computedSha256 === "" ? "上传后自动计算" : computedSha256}
                  </p>
                </div>
              </>
            ) : (
              <div className="grid grid-cols-2 gap-2">
                <div className="space-y-2">
                  <Label htmlFor="oci-registry">registry</Label>
                  <Input
                    id="oci-registry"
                    placeholder="harbor.example.com"
                    {...form.register("ociRegistry")}
                  />
                </div>
                <div className="space-y-2">
                  <Label htmlFor="oci-project">project</Label>
                  <Input id="oci-project" placeholder="app" {...form.register("ociProject")} />
                </div>
                <div className="space-y-2">
                  <Label htmlFor="oci-repository">repository</Label>
                  <Input
                    id="oci-repository"
                    placeholder="web"
                    {...form.register("ociRepository")}
                  />
                </div>
                <div className="space-y-2">
                  <Label htmlFor="oci-tag">tag</Label>
                  <Input id="oci-tag" placeholder="1.2.3" {...form.register("ociTag")} />
                </div>
                <div className="col-span-2 space-y-2">
                  <Label htmlFor="oci-sha256">sha256（镜像 digest 的 sha256 部分）</Label>
                  <Input
                    id="oci-sha256"
                    className="font-mono text-xs"
                    {...form.register("sha256")}
                  />
                </div>
              </div>
            )}

            <div className="space-y-2">
              <Label htmlFor="artifact-source-run">来源构建（可空）</Label>
              <Select
                value={form.watch("sourceRunId") || "__none__"}
                onValueChange={(value) =>
                  form.setValue("sourceRunId", value === "__none__" ? "" : value)
                }
              >
                <SelectTrigger id="artifact-source-run">
                  <SelectValue placeholder="不关联构建" />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="__none__">不关联构建</SelectItem>
                  {(runs.data?.records ?? []).map((run) => (
                    <SelectItem key={run.id} value={String(run.id)}>
                      #{run.id} · {run.pipelineNameSnapshot}（{run.status}）
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>

            <div className="space-y-2">
              <Label htmlFor="artifact-description">描述（可空）</Label>
              <Input id="artifact-description" {...form.register("description")} />
            </div>

            {repositoryId === null ? (
              <p className="text-muted-foreground text-xs">请选择仓库</p>
            ) : null}
            {kind === "FILE" && storageKey === "" ? (
              <p className="text-muted-foreground text-xs">请先上传文件</p>
            ) : null}
            {register.error ? (
              <Alert variant="destructive">
                <AlertDescription>{describeArtifactError(register.error)}</AlertDescription>
              </Alert>
            ) : null}
          </>
        )}
      </FormDialog>
    </div>
  );
}
