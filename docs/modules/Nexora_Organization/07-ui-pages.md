# Nexora_Organization UI 页面设计

> 依据：实施文档 §7（UI 设计基线）、§34（前端页面规划）、§35（组件统一规则）、§52（DoD）
> 状态：设计稿

---

## 1. 设计基线遵循

| 项 | 取值（§7） |
|---|---|
| primaryColor | `#111827` |
| textColorBase | `#1F2937` |
| textColor2 | `#6B7280` |
| borderColor | `#E5E7EB` |

企业级、极简、高密度；黑白灰为主，状态色仅用于成功/警告/错误/信息；
禁止渐变与装饰性阴影；一律使用 shadcn/ui，不自造基础组件。

---

## 2. 前端模块结构（§6）

```text
frontend/src/modules/organization/
├── api.ts
├── types.ts
├── routes.tsx
├── permissions.ts
├── pages/
│   ├── OrganizationListPage.tsx
│   ├── OrganizationDetailPage.tsx
│   ├── DepartmentPage.tsx
│   └── EmployeePage.tsx
├── components/
│   ├── OrganizationStatusBadge.tsx
│   ├── DepartmentTree.tsx
│   ├── DepartmentFormDialog.tsx
│   ├── DepartmentMoveDialog.tsx
│   ├── EmployeeFormDialog.tsx
│   ├── EmployeeStatusActions.tsx
│   ├── EmployeeDepartmentPanel.tsx
│   └── InvitationDialog.tsx
└── hooks/
    ├── use-organizations.ts
    ├── use-departments.ts
    ├── use-employees.ts
    └── use-invitations.ts
```

---

## 3. 页面清单

| 路由 | 页面 | 说明 |
|---|---|---|
| `/organizations` | 企业列表 | 平台管理员视角 |
| `/organizations/:orgId` | 企业详情 | 概览 / 部门 / 团队 / 岗位 / 角色 / 邀请 |
| `/organizations/:orgId/departments` | 部门树 | 左树右详情 |
| `/organizations/:orgId/employees` | 员工列表 | 支持按部门/团队/状态筛选 |
| `/organizations/:orgId/employees/:id` | 员工详情 | 档案 + 部门 + 团队 |
| `/invitations/:token` | 接受邀请 | 独立页面，不套后台外壳 |

---

## 4. 页面详细设计

### 4.1 企业列表 `/organizations`

页头 + 筛选（关键字、状态）+ 表格（编码、名称、简称、状态、部门数、在职人数、操作）+ 分页。

状态色映射：`ACTIVE` 成功色、`DISABLED` 警告色。

### 4.2 企业详情 `/organizations/:orgId`

六个 Tab：概览 / 部门 / 团队 / 岗位 / 角色 / 邀请。

- **角色**：按「成员 → 角色 → 数据范围」展示当前企业的组织级角色分配；角色定义由 IAM 统一管理，入口跳转到 `/system/iam/roles?scope=ORGANIZATION&organizationId=:orgId`。

- **概览**：基本信息卡片、统计卡片（部门数、团队数、岗位数、在职员工数）、
  高危操作区（停用/启用企业）
- **部门**：内嵌部门树（左树右详情），支持新建、改名、移动、停用
- **团队**：表格 + 新建对话框
- **岗位**：表格 + 新建对话框

### 4.3 部门树 `/organizations/:orgId/departments`

**左侧部门树 + 右侧部门详情**的双栏布局，是企业后台的经典形态，
比「表格 + 展开行」更能表达层级。

部门树组件要求：

- 支持展开/折叠、键盘导航
- 显示部门名称 + 员工数徽标
- 节点右键/悬浮菜单：新建下级、改名、移动、停用
- **移动部门必须弹确认框**，且要求填写原因（对应后端 `confirmed` + `reason`）
- 拖拽移动**本阶段不做**——拖拽容易误操作，而移动部门会重建整棵子树路径，
  风险与收益不匹配。先提供显式的「移动到…」对话框

### 4.4 员工列表 `/organizations/:orgId/employees`

筛选栏：部门（树选择器）、团队、状态、关键字（姓名/工号/邮箱）。

表格列：工号、姓名、部门（主部门加粗）、岗位、状态、入职日期、操作。

状态色：`ACTIVE` 成功、`PENDING` 信息、`DISABLED` 警告、`RESIGNED` 中性灰。

### 4.5 员工详情 `/organizations/:orgId/employees/:id`

三个 Tab：档案 / 部门归属 / 团队归属。

- **档案**：基本信息、岗位、入职离职时间；离职后档案只读（除联系方式）
- **部门归属**：列表 + 添加/移除 + 设为主部门；主部门以徽标标注
- **团队归属**：列表 + 添加/移除

状态操作区：入职 / 离职 / 禁用 / 启用，按当前状态显隐。
**离职必须弹确认框并填写日期与原因**。

### 4.6 接受邀请 `/invitations/:token`

独立页面，不套后台外壳（用户此时可能还没有账号）。

展示企业名称、邀请人、过期时间，提供「接受」按钮。
令牌无效或已过期时展示明确原因，不显示模糊的「操作失败」。

---

## 5. 状态处理（§52 要求）

复用 M01 建立的 `DataState` 组件，每个数据视图实现 loading / error / empty / success 四态。

空状态文案：

- 企业列表为空：「还没有企业。创建第一个企业，开始搭建组织结构。」+「新建企业」
- 部门树为空：「该企业还没有部门。」+「新建根部门」
- 员工列表为空：「没有符合条件的员工。」+「新增员工」
- 邀请列表为空：「暂无待处理的邀请。」

---

## 6. 权限路由

`permissions.ts` 声明 14 个权限点常量，与后端 `05-permission-matrix.md` 一一对应。

无 `organization:view` 时，菜单不显示；直接访问返回 403 页面。

**注意**：前端隐藏按钮只是体验优化，**真正的拦截在后端**。

---

## 7. 与后端契约的对齐点

| 前端行为 | 对应后端契约 |
|---|---|
| 移动部门需填原因 | `POST /departments/{id}/move` 的 `reason` + `confirmed` |
| 停用部门需填原因 | `POST /departments/{id}/disable` 的 `reason` + `confirmed` |
| 离职需填日期与原因 | `POST /employees/{id}/resign` 的 `resignedAt` + `reason` |
| 企业编码不可修改 | `PATCH /organizations/{id}` 不接受 `code` |
| 邀请令牌只显示一次 | `POST /invitations` 的响应含 `token`，列表接口不含 |
| 部门树一次拿到嵌套结构 | `GET /departments/tree` 返回嵌套 JSON |
| 设置主部门自动清旧标记 | 后端保证唯一，前端无需自行清理 |

---

## 8. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D37 | 部门树是否支持拖拽移动 | 不做，用显式对话框 | 支持拖拽 |
| D38 | 接受邀请是否独立页面 | 独立，不套外壳 | 套外壳 |
| D39 | 员工详情是否独立页面 | 独立页面 | 侧滑抽屉 |
| D40 | 部门树是否显示员工数 | 显示 | 不显示 |
