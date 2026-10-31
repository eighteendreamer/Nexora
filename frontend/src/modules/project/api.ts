/**
 * Nexora_Project 接口调用。
 *
 * 与后端 9 个 Controller（`ProjectController` / `ProjectMemberController` /
 * `ProjectCycleController` / `ProjectMilestoneController` / `ProjectLabelController` /
 * `ProjectViewController` / `ProjectCustomFieldController` / `ProjectDocLinkController` /
 * `ProjectStatisticsController`）及 `docs/modules/Nexora_Project/04-api-contract.md` 对应。
 * 本文件只做「路径 + 入参 + 返回类型」映射，不含业务判断。
 *
 * **租户一律取自服务端上下文**（契约 §1.2）：本文件所有调用都不传 `tenantId`，
 * 查询参数与请求体都不传。做成可传入的参数会让任何持有 `project:view` 的用户
 * 读到别的租户的项目，而这类越权不会报错，只会静默串数据。
 *
 * **契约与实现的已知差异**（以**实现**为准，因为前端必须与真实响应对齐）：
 *
 * | 契约文档 | 后端实现 | 本文件的处理 |
 * |---|---|---|
 * | `GET /projects` 接受 `labelCode` | **不接受**该参数 | 不传（界面也没有该筛选项） |
 * | `GET /projects` 接受 `leadEmployeeId` | 接受但**显式抛 400**（查询模型未暴露该维度） | 不传（界面也没有该筛选项） |
 * | `GET /projects` 的 `status` 默认只返回 `ACTIVE` | `null` 与 `ALL` **都归一为 `ACTIVE`** | 只传 `ACTIVE` / `ARCHIVED`，界面不提供「全部」 |
 * | `GET /projects/{id}` 含 `limits` / `governor` | `governor` **已补齐**（缺陷 O-25 的修复）；`limits` **仍没有** | 治理者由 `governor` 驱动各页面的角色门禁；上限仍硬编码 |
 * | `POST /projects/{id}/members` 部分失败返回失败明细 | **遇到第一个非法员工即抛异常**（400 + 该员工错误码），**不给逐条明细** | 提示文案写明「整批未生效，请逐个确认成员有效性」 |
 * | `PUT /projects/{id}/custom-fields` | 「取值非空」时返回 **503**（M04 未交付 `CustomFieldWriteFacade`） | 由调用点识别并给出可读提示，见 `lib/project-format.ts` |
 *
 * ## 哪几个读接口会带 `degradations`（逐字核对控制器）
 *
 * | 端点 | 带 `degradations` | 本文件用的方法 |
 * |---|---|---|
 * | `GET /projects`（列表） | ✅ `queryService.degradations()` | `api.getEnvelope` |
 * | `GET /projects/my` | ✅ `queryService.degradations()` | `api.getEnvelope` |
 * | `GET /projects/{id}`（详情） | ✅ `queryService.degradations()` | `api.getEnvelope` |
 * | `GET /projects/{id}/members` | ✅ `queryService.degradations()` | `api.get`（**刻意**，见下） |
 *
 * 其余读接口（迭代 / 里程碑 / 标签 / 视图 / 自定义字段 / 文档链接 / 统计）
 * 控制器**没有**传 `degradations()`，保持 `api.get`。
 *
 * ### ★ 本文件此前 4 个端点全用 `api.get`，理由是错的（2026-10-31 修正）
 *
 * `types.ts` 与 `lib/project-format.ts` 都写着「本模块的分页响应统一用 Core 的
 * `PageResult`（`records/page/pageSize/total`），**没有承载 `degradations` 的位置**」。
 *
 * 这句话把两个层次搞混了：`degradations` 挂在 **`Result` 信封的顶层**，
 * 与 `data` 的形状（`PageResult` 还是数组）**毫无关系**。
 * 于是整条通道在客户端第一层就断了，而界面只能由「名称为 `null`」**反推**降级 ——
 * 把「企业本来没填名字」与「组织模块挂了」混为一谈。
 *
 * 判据：**「某个字段有没有」要去后端看 `Result.success(...)` 的第二个参数，
 * 不要从 `data` 的 DTO 形状去推。**
 *
 * ### 为什么成员列表保持 `api.get`
 *
 * `GET /projects/{id}/members` 的降级与详情**同源**（都是 M02 解析姓名），
 * 而成员页是 `ProjectLayout` 的一个 Tab —— 外壳的详情请求必然先到，
 * 提示条已经在页头渲染过一次。这里再读一遍只会让同一件事提示两次。
 * 这与 M08 把 `change-logs` 留在 `api.get` 是同一条判断：
 * **同一页最多一条降级提示**。
 */
import { api, type PageResult } from "@/lib/api-client";

import type {
  AddMembersPayload,
  ChangeMemberRolePayload,
  CreateLabelPayload,
  CreateProjectPayload,
  CycleCloseResult,
  IdResult,
  MemberListParams,
  ProjectCustomField,
  ProjectCycle,
  ProjectDetail,
  ProjectDocLink,
  ProjectLabel,
  ProjectListItem,
  ProjectListParams,
  ProjectMember,
  ProjectMilestone,
  ProjectSavedView,
  ProjectStatistics,
  ReplaceCustomFieldValuesPayload,
  SaveCyclePayload,
  SaveDocLinkPayload,
  SaveMilestonePayload,
  SaveViewPayload,
  TransferLeadPayload,
  UpdateLabelPayload,
  UpdateProjectPayload,
} from "./types";

const BASE = "/projects";

export const projectApi = {
  // ---------------------------------------------------------------- 项目主体

  /**
   * 项目列表。
   *
   * 可见范围由后端按数据范围计算，**前端不做任何过滤**。
   * `status` 不传时后端只返回 `ACTIVE`（实现把 `null` 与 `ALL` 都归一为 `ACTIVE`），
   * 因此调用方必须显式传 `ACTIVE` / `ARCHIVED`，不要指望「不传 = 全部」。
   */
  list: (params: ProjectListParams) =>
    api.getEnvelope<PageResult<ProjectListItem>>(BASE, {
      query: {
        organizationId: params.organizationId,
        status: params.status,
        memberEmployeeId: params.memberEmployeeId,
        keyword: params.keyword,
        page: params.page,
        pageSize: params.pageSize,
      },
    }),

  /**
   * 「我的项目」：当前登录用户作为 `ACTIVE` 成员参与的项目。
   *
   * **与列表接口不是同一个接口，语义也不同**（契约 §3.5）：
   * 它不受数据范围收窄（自己参与的项目必然可见），且**返回数组而不是分页**。
   * 无账号 / 无员工档案时返回**空数组**而不是报错（平台管理员可能没有员工档案）。
   *
   * 返回**信封**（`degradations` 在 `Result` 顶层）：它同样可能因 M02 不可用而降级，
   * 只是降级的是姓名而不是条目本身。
   */
  myProjects: () => api.getEnvelope<ProjectListItem[]>(`${BASE}/my`),

  /**
   * 项目详情。
   *
   * 返回 `version` 供更新接口做乐观锁。不可见时返回 404——**不区分「不存在」与
   * 「不可见」**（决策 D58），以免被用来枚举项目 id 空间。
   *
   * @param id 项目标识
   * @param includeInactive 是否包含已离职成员（「历史成员」视角）
   */
  detail: (id: number, includeInactive = false) =>
    api.getEnvelope<ProjectDetail>(`${BASE}/${id}`, { query: { includeInactive } }),

  /** 创建项目；创建者与指定负责人自动成为 `OWNER` 成员。 */
  create: (payload: CreateProjectPayload) => api.post<IdResult>(BASE, { body: payload }),

  /**
   * 更新项目（局部更新）。
   *
   * **不传 `code`**：编码不可修改，后端收到非空 `code` 直接返回 `PROJECT_CODE_INVALID`。
   * `version` 必填（乐观锁），不匹配返回 `PROJECT_CONCURRENT_MODIFICATION`。
   */
  update: (id: number, payload: UpdateProjectPayload) =>
    api.patch<void>(`${BASE}/${id}`, { body: payload }),

  /**
   * 转移负责人（**高危**，`confirmed` 必填）。
   *
   * 独立接口而不是 `PATCH` 的一个字段（决策 D66）：它需要独立的高危审计动作名，
   * 混在 `PATCH` 里会让「改个名字」与「换负责人」走同一条审计动作。
   */
  transferLead: (id: number, payload: TransferLeadPayload) =>
    api.post<void>(`${BASE}/${id}/transfer-lead`, { body: payload }),

  /**
   * 归档项目（**高危**，`confirmed` 必填）。
   *
   * **归档不做任何数据变更**：不关迭代、不动成员。归档后写操作一律 409
   * `PROJECT_ARCHIVED`，读操作正常（200）。
   */
  archive: (id: number, confirmed: boolean) =>
    api.post<void>(`${BASE}/${id}/archive`, { body: { confirmed } }),

  /** 恢复归档（**不**需要二次确认，决策 D69：恢复无破坏性，加确认是噪音）。 */
  unarchive: (id: number) => api.post<void>(`${BASE}/${id}/unarchive`),

  /**
   * 项目统计。
   *
   * **只含 M06 自有数据**（决策 D68）：刻意没有 `taskCount` / `doneRate`。
   * 界面必须同时显示这条免责说明。
   */
  statistics: (id: number) => api.get<ProjectStatistics>(`${BASE}/${id}/statistics`),

  // ---------------------------------------------------------------- 成员

  /**
   * 成员列表。`keyword` 由服务端解析姓名后在内存里过滤（决策 D60）。
   *
   * 控制器**带** `degradations()`，但这里**刻意**用 `api.get`：它的降级与详情
   * 同源（M02 解析姓名），而成员页是 `ProjectLayout` 的 Tab —— 外壳的详情请求
   * 必然先到，提示条已在页头渲染过一次。理由见文件头「为什么成员列表保持 `api.get`」。
   */
  members: (projectId: number, params: MemberListParams) =>
    api.get<PageResult<ProjectMember>>(`${BASE}/${projectId}/members`, {
      query: {
        status: params.status,
        role: params.role,
        keyword: params.keyword,
        page: params.page,
        pageSize: params.pageSize,
      },
    }),

  /**
   * 批量添加成员。
   *
   * **整批成功或整批失败**（决策 D63）：同一事务，任一条校验不过则不写任何一条。
   * 实现上后端遇到第一个非法员工就抛异常（400 + 该员工的错误码），
   * **不给逐条明细**——因此界面必须说清「整批未生效，请逐个确认成员有效性」。
   */
  addMembers: (projectId: number, payload: AddMembersPayload) =>
    api.post<void>(`${BASE}/${projectId}/members`, { body: payload }),

  /** 变更成员项目角色（高危审计）。已离职成员不参与角色变更，后端返回 `PROJECT_MEMBER_NOT_FOUND`。 */
  changeMemberRole: (projectId: number, memberId: number, payload: ChangeMemberRolePayload) =>
    api.patch<void>(`${BASE}/${projectId}/members/${memberId}`, { body: payload }),

  /**
   * 移除成员（**高危**，`confirmed` 必填）。
   *
   * 行为是「置为 `INACTIVE` + 记录离开时间与原因」，**不删行**——
   * 「谁曾经在这个项目里」是审计需要回答的问题。**不做任何跨模块副作用**。
   */
  removeMember: (projectId: number, memberId: number, confirmed: boolean) =>
    api.delete<void>(`${BASE}/${projectId}/members/${memberId}`, { query: { confirmed } }),

  // ---------------------------------------------------------------- 迭代

  /** 迭代列表（按开始日期倒序）；返回数组而不是分页。 */
  cycles: (projectId: number, status?: string) =>
    api.get<ProjectCycle[]>(`${BASE}/${projectId}/cycles`, { query: { status } }),

  /** 新建迭代（初始状态为 `PLANNED`）。 */
  createCycle: (projectId: number, payload: SaveCyclePayload) =>
    api.post<IdResult>(`${BASE}/${projectId}/cycles`, { body: payload }),

  /** 修改迭代。`COMPLETED` 迭代不可修改（后端返回 `PROJECT_CYCLE_STATE_INVALID`）。 */
  updateCycle: (projectId: number, cycleId: number, payload: SaveCyclePayload) =>
    api.patch<void>(`${BASE}/${projectId}/cycles/${cycleId}`, { body: payload }),

  /** 激活迭代（`PLANNED → ACTIVE`）。已有进行中迭代时返回 409。 */
  activateCycle: (projectId: number, cycleId: number) =>
    api.post<void>(`${BASE}/${projectId}/cycles/${cycleId}/activate`),

  /**
   * 关闭迭代（`ACTIVE → COMPLETED`，**不可重新激活**）。
   *
   * 响应里的 `unfinishedHint` 是纯文本提示——M06 不知道有多少未完成项（那在 M08），
   * 给提示是为了让用户知道**我们没有搬**，而不是以为「关了就自动搬好了」。
   */
  closeCycle: (projectId: number, cycleId: number) =>
    api.post<CycleCloseResult>(`${BASE}/${projectId}/cycles/${cycleId}/close`),

  /** 删除迭代（**只允许 `PLANNED`**：删掉已关闭的迭代会丢失历史事实）。 */
  deleteCycle: (projectId: number, cycleId: number) =>
    api.delete<void>(`${BASE}/${projectId}/cycles/${cycleId}`),

  // ---------------------------------------------------------------- 里程碑

  /** 里程碑列表（按序号 + 目标日期）；返回数组而不是分页。 */
  milestones: (projectId: number, status?: string) =>
    api.get<ProjectMilestone[]>(`${BASE}/${projectId}/milestones`, { query: { status } }),

  /** 新建里程碑。**没有 `progress` 字段**（进度在 M08 由任务推导）。 */
  createMilestone: (projectId: number, payload: SaveMilestonePayload) =>
    api.post<IdResult>(`${BASE}/${projectId}/milestones`, { body: payload }),

  /** 修改里程碑。 */
  updateMilestone: (projectId: number, milestoneId: number, payload: SaveMilestonePayload) =>
    api.patch<void>(`${BASE}/${projectId}/milestones/${milestoneId}`, { body: payload }),

  /** 完成里程碑（`OPEN → COMPLETED`）。 */
  completeMilestone: (projectId: number, milestoneId: number) =>
    api.post<void>(`${BASE}/${projectId}/milestones/${milestoneId}/complete`),

  /** 重开里程碑（`COMPLETED → OPEN`，**允许回退**：「误标完成」是常见操作）。 */
  reopenMilestone: (projectId: number, milestoneId: number) =>
    api.post<void>(`${BASE}/${projectId}/milestones/${milestoneId}/reopen`),

  /** 删除里程碑（允许：它不承载业务数据）。 */
  deleteMilestone: (projectId: number, milestoneId: number) =>
    api.delete<void>(`${BASE}/${projectId}/milestones/${milestoneId}`),

  // ---------------------------------------------------------------- 标签

  /** 标签列表（项目内私有，按序号 + 编码）。 */
  labels: (projectId: number) => api.get<ProjectLabel[]>(`${BASE}/${projectId}/labels`),

  /** 新建标签（编码项目内唯一且创建后不可改）。 */
  createLabel: (projectId: number, payload: CreateLabelPayload) =>
    api.post<IdResult>(`${BASE}/${projectId}/labels`, { body: payload }),

  /** 修改标签（**请求体不含编码**，类型上就成立）。 */
  updateLabel: (projectId: number, labelId: number, payload: UpdateLabelPayload) =>
    api.patch<void>(`${BASE}/${projectId}/labels/${labelId}`, { body: payload }),

  /** 删除标签。M06 不检查 M08 的引用（依赖方向禁止），由 M08 订阅事件自行告警。 */
  deleteLabel: (projectId: number, labelId: number) =>
    api.delete<void>(`${BASE}/${projectId}/labels/${labelId}`),

  // ---------------------------------------------------------------- 视图

  /** 视图列表（共享视图 + 自己的私有视图；项目 `OWNER` 也会看到他人的私有视图）。 */
  views: (projectId: number) => api.get<ProjectSavedView[]>(`${BASE}/${projectId}/views`),

  /** 新建视图（归属为当前用户，`ownerId` 不可转移）。 */
  createView: (projectId: number, payload: SaveViewPayload) =>
    api.post<IdResult>(`${BASE}/${projectId}/views`, { body: payload }),

  /** 修改视图（`ownerId` 本人或项目 `OWNER`）。 */
  updateView: (projectId: number, viewId: number, payload: SaveViewPayload) =>
    api.patch<void>(`${BASE}/${projectId}/views/${viewId}`, { body: payload }),

  /** 删除视图（`ownerId` 本人或项目 `OWNER`）。 */
  deleteView: (projectId: number, viewId: number) =>
    api.delete<void>(`${BASE}/${projectId}/views/${viewId}`),

  // ---------------------------------------------------------------- 自定义字段

  /** 读取项目自定义字段（定义 + 取值；只返回启用中的定义）。 */
  customFields: (projectId: number) =>
    api.get<ProjectCustomField[]>(`${BASE}/${projectId}/custom-fields`),

  /**
   * 整体替换项目自定义字段取值（**不是增量**：未出现的字段被清空，`null` 表示清空）。
   *
   * **已知实现缺口**：M04 尚未交付 `CustomFieldWriteFacade`，因此**取值非空**时
   * 后端返回 503（`PROJECT_DEPENDENCY_UNAVAILABLE`）而不是落库。
   * 校验先做（让可修正的问题先得到正确的 400），这是如实记录的设计缺口。
   */
  replaceCustomFieldValues: (projectId: number, payload: ReplaceCustomFieldValuesPayload) =>
    api.put<void>(`${BASE}/${projectId}/custom-fields`, { body: payload }),

  // ---------------------------------------------------------------- 文档链接

  /** 文档链接列表（只存链接，不存文档内容）。 */
  docLinks: (projectId: number) => api.get<ProjectDocLink[]>(`${BASE}/${projectId}/doc-links`),

  /** 新建文档链接（协议限 http / https）。 */
  createDocLink: (projectId: number, payload: SaveDocLinkPayload) =>
    api.post<IdResult>(`${BASE}/${projectId}/doc-links`, { body: payload }),

  /** 修改文档链接。 */
  updateDocLink: (projectId: number, linkId: number, payload: SaveDocLinkPayload) =>
    api.patch<void>(`${BASE}/${projectId}/doc-links/${linkId}`, { body: payload }),

  /** 删除文档链接。 */
  deleteDocLink: (projectId: number, linkId: number) =>
    api.delete<void>(`${BASE}/${projectId}/doc-links/${linkId}`),
};
