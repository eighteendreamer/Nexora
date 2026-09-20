import { Check, Search } from "lucide-react";
import { useState } from "react";
import { useQuery } from "@tanstack/react-query";

import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { organizationApi } from "@/modules/organization/api";
import type { Department, Employee } from "@/modules/organization/types";

import { useAddMembers } from "../hooks/use-project-members";
import { describeProjectError } from "../lib/project-format";
import { PROJECT_LIMITS, PROJECT_ROLES, PROJECT_ROLE_LABELS, type ProjectRole } from "../types";

/**
 * 成员选择器（部门 + 员工两级选择）。
 *
 * 数据来源是 M02 的员工与部门接口（**只读复用，不改那个模块**）。
 * 设计文档 Q8 的结论是「M02 的后端 Facade 没有『按关键字搜员工』的能力」，
 * 但它的 **HTTP 接口**有（`GET /organizations/{id}/employees?keyword=&departmentId=`），
 * 因此本选择器可以做到「按部门收窄 + 关键字搜索」，不必退化成手工输员工 id。
 * 这一点与设计文档的降级结论不同，属于「按实现而不是按文档」的又一次应用。
 *
 * **必须说清的一件事**：批量添加是「整批生效或整批不生效」（决策 D63）。
 * 后端遇到第一个非法员工就返回 400 并**不给逐条明细**，因此提示文案必须写明
 * 「整批未生效，请逐个确认成员有效性」——否则用户会以为「前面几个加进去了」。
 */
export interface ProjectMemberPickerProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  projectId: number;
  /** 项目归属企业（员工与部门都从它下面取）。 */
  organizationId: number;
  /** 已在项目里的员工标识（用于标记「已在项目中」，避免白提交）。 */
  existingEmployeeIds: number[];
  /** 当前成员数（用于上限提示）。 */
  memberCount: number;
}

/**
 * 「全部部门」的哨兵值。
 *
 * 不能直接用空字符串：Radix 的 `SelectItem` **不接受空字符串作为 value**
 * （会在运行时抛错）。用哨兵值再映射回 `undefined`，是唯一稳妥的写法。
 */
const ALL_DEPARTMENTS = "__all__";

export function ProjectMemberPicker({
  open,
  onOpenChange,
  projectId,
  organizationId,
  existingEmployeeIds,
  memberCount,
}: ProjectMemberPickerProps) {
  const addMembers = useAddMembers(projectId);
  const [departmentId, setDepartmentId] = useState(ALL_DEPARTMENTS);
  const [keyword, setKeyword] = useState("");
  const [role, setRole] = useState<ProjectRole>("MEMBER");
  const [selected, setSelected] = useState<number[]>([]);

  const enabled = open && Number.isFinite(organizationId) && organizationId > 0;

  const departments = useQuery({
    queryKey: ["project", "member-picker", "departments", organizationId],
    queryFn: () => organizationApi.departments(organizationId, "ACTIVE"),
    enabled,
  });

  const employees = useQuery({
    queryKey: ["project", "member-picker", "employees", organizationId, departmentId, keyword],
    queryFn: () =>
      organizationApi.employees(organizationId, {
        status: "ACTIVE",
        departmentId: departmentId === ALL_DEPARTMENTS ? undefined : Number(departmentId),
        keyword: keyword.trim() === "" ? undefined : keyword.trim(),
        page: 1,
        pageSize: 50,
      }),
    enabled,
  });

  const candidates: Employee[] = employees.data?.records ?? [];
  const departmentList: Department[] = departments.data ?? [];
  const existing = new Set(existingEmployeeIds);

  const reset = () => {
    setDepartmentId(ALL_DEPARTMENTS);
    setKeyword("");
    setRole("MEMBER");
    setSelected([]);
  };

  const overLimit = memberCount + selected.length > PROJECT_LIMITS.MEMBER_MAX_COUNT;

  return (
    <Dialog
      open={open}
      onOpenChange={(next) => {
        if (!next) {
          reset();
        }
        onOpenChange(next);
      }}
    >
      <DialogContent>
        <DialogHeader>
          <DialogTitle>添加项目成员</DialogTitle>
          <DialogDescription>
            成员数 {memberCount} / 上限 {PROJECT_LIMITS.MEMBER_MAX_COUNT}。批量添加是
            「整批生效或整批不生效」：若其中任何一名员工无效（不存在、已离职、已在项目中），
            则一条都不会加入——请逐个确认成员有效性。
          </DialogDescription>
        </DialogHeader>

        <div className="grid grid-cols-2 gap-3">
          <div className="space-y-2">
            <Label htmlFor="member-picker-department">部门</Label>
            <Select
              value={departmentId}
              onValueChange={(value) => {
                setDepartmentId(value);
                setSelected([]);
              }}
            >
              <SelectTrigger id="member-picker-department">
                <SelectValue placeholder="全部部门" />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value={ALL_DEPARTMENTS}>全部部门</SelectItem>
                {departmentList.map((department) => (
                  <SelectItem key={department.id} value={String(department.id)}>
                    {"　".repeat(Math.max(0, department.level - 1))}
                    {department.name}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
            {departments.isError ? (
              <p className="text-xs text-destructive">部门列表加载失败，可改用关键字搜索。</p>
            ) : null}
          </div>

          <div className="space-y-2">
            <Label htmlFor="member-picker-keyword">关键字</Label>
            <div className="flex items-center gap-2">
              <Input
                id="member-picker-keyword"
                value={keyword}
                placeholder="姓名或工号"
                onChange={(event) => setKeyword(event.target.value)}
              />
              <Search className="size-4 shrink-0 text-muted-foreground" aria-hidden />
            </div>
          </div>
        </div>

        <div className="max-h-64 space-y-1 overflow-auto rounded-lg border p-2">
          {employees.isLoading ? (
            <p className="p-2 text-sm text-muted-foreground">正在加载员工…</p>
          ) : null}
          {employees.isError ? (
            <p className="p-2 text-sm text-destructive">{describeProjectError(employees.error)}</p>
          ) : null}
          {!employees.isLoading && !employees.isError && candidates.length === 0 ? (
            <p className="p-2 text-sm text-muted-foreground">
              没有匹配的在职员工。只能添加在职员工——已离职员工不可加入项目。
            </p>
          ) : null}
          {candidates.map((employee) => {
            const alreadyMember = existing.has(employee.id);
            const checked = selected.includes(employee.id);
            return (
              <button
                key={employee.id}
                type="button"
                role="checkbox"
                aria-checked={checked}
                disabled={alreadyMember}
                className="flex w-full items-center gap-2 rounded px-2 py-1.5 text-left text-sm hover:bg-accent disabled:cursor-not-allowed disabled:opacity-50"
                onClick={() =>
                  setSelected((current) =>
                    current.includes(employee.id)
                      ? current.filter((id) => id !== employee.id)
                      : [...current, employee.id],
                  )
                }
              >
                <span
                  className={
                    checked
                      ? "flex size-4 shrink-0 items-center justify-center rounded border bg-primary text-primary-foreground"
                      : "flex size-4 shrink-0 items-center justify-center rounded border"
                  }
                  aria-hidden
                >
                  {checked ? <Check className="size-3" /> : null}
                </span>
                <span className="flex-1">
                  {employee.name}
                  <span className="ml-2 font-mono text-xs text-muted-foreground">
                    {employee.employeeNo}
                  </span>
                </span>
                {alreadyMember ? (
                  <span className="text-xs text-muted-foreground">已在项目中</span>
                ) : null}
              </button>
            );
          })}
        </div>

        <div className="flex items-end justify-between gap-3">
          <div className="space-y-2">
            <Label htmlFor="member-picker-role">项目角色</Label>
            <Select value={role} onValueChange={(value) => setRole(value as ProjectRole)}>
              <SelectTrigger id="member-picker-role" className="w-40">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                {PROJECT_ROLES.map((item) => (
                  <SelectItem key={item} value={item}>
                    {PROJECT_ROLE_LABELS[item]}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
          <p className="text-sm text-muted-foreground">已选择 {selected.length} 人</p>
        </div>

        {overLimit ? (
          <p className="text-sm text-destructive">
            加上本次选择会超过成员上限 {PROJECT_LIMITS.MEMBER_MAX_COUNT}，请减少选择。
          </p>
        ) : null}

        {addMembers.isError ? (
          <div className="space-y-1">
            <p className="text-sm text-destructive">{describeProjectError(addMembers.error)}</p>
            <p className="text-xs text-muted-foreground">
              整批未生效：没有任何成员被加入。请逐个确认成员有效性（是否存在、是否在职、是否已在项目中）后重试。
            </p>
          </div>
        ) : null}

        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>
            取消
          </Button>
          <Button
            disabled={selected.length === 0 || overLimit || addMembers.isPending}
            onClick={() =>
              addMembers.mutate(
                { employeeIds: selected, role },
                {
                  onSuccess: () => {
                    reset();
                    onOpenChange(false);
                  },
                },
              )
            }
          >
            {addMembers.isPending ? "提交中…" : `添加 ${selected.length} 名成员`}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
