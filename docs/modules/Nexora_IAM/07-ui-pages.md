# Nexora_IAM UI 页面设计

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
frontend/src/modules/iam/
├── api.ts
├── types.ts
├── routes.tsx
├── permissions.ts
├── auth/
│   ├── auth-store.ts            会话状态（Zustand）
│   └── use-current-user.ts      当前用户 / 权限 / 菜单
├── pages/
│   ├── LoginPage.tsx
│   ├── UserListPage.tsx
│   ├── UserDetailPage.tsx
│   ├── RoleListPage.tsx
│   ├── RoleDetailPage.tsx       权限点 / 菜单 / 继承配置
│   └── ProfilePage.tsx          我的资料与改密
└── components/
    ├── UserStatusBadge.tsx
    ├── RoleScopeBadge.tsx
    ├── RoleAssignDialog.tsx     含数据范围配置
    ├── PasswordResetDialog.tsx
    ├── PermissionTree.tsx       权限点按资源分组的多选树
    └── MenuPermissionTree.tsx
```

---

## 3. 页面清单

| 路由 | 页面 | 说明 |
|---|---|---|
| `/login` | 登录 | **独立页面，不套后台外壳** |
| `/system/iam/users` | 用户列表 | 平台/租户管理员视角 |
| `/system/iam/users/:userId` | 用户详情 | 档案 + 角色分配 + 状态操作 |
| `/system/iam/roles` | 角色列表 | 按作用域分组 |
| `/system/iam/roles/:roleId` | 角色详情 | 权限点 / 菜单 / 继承 |
| `/profile` | 我的资料 | 个人信息 + 自助改密 |

---

## 4. 页面详细设计

### 4.1 登录 `/login`

独立页面（居中卡片，无侧栏）。字段：登录名、密码。提交后：

- 成功：写入会话状态（令牌 + 用户 + 权限 + 菜单），跳转到登录前想去的页面（`redirect` 参数）
- 失败：显示 `IAM_INVALID_CREDENTIALS` 的统一文案「登录名或密码错误」，
  **不区分账号是否存在**（与后端契约一致）
- 锁定：显示 `IAM_USER_LOCKED` 的解锁时间
- 令牌存储位置：**内存 + 会话存储**（不用 localStorage 长期驻留，降低 XSS 风险）

**登录态引导**：应用启动时若无令牌 → 跳 `/login`；有令牌 → 调 `GET /auth/me`
拿身份、权限与菜单，失败（401）则清会话回登录页。

### 4.2 用户列表 `/system/iam/users`

页头 + 筛选（状态、关键字）+ 表格 + 分页。

表格列：登录名、显示名、邮箱、状态、最近登录、操作。

状态色：`ACTIVE` 成功、`DISABLED` 警告、`LOCKED` 错误。

操作列按状态显隐：禁用 / 启用 / 解锁 / 重置密码 / 详情。

空状态：「还没有用户。」+「新建用户」。

### 4.3 用户详情 `/system/iam/users/:userId`

两个 Tab：档案 / 角色分配。

- **档案**：登录名（只读）、显示名、邮箱、手机号、状态、最近登录时间；
  状态操作区（禁用 / 启用 / 解锁）；重置密码入口
- **角色分配**：列表（角色、作用域、数据范围）+ 授予 / 撤销；
  授予时弹 `RoleAssignDialog`，按角色作用域动态展示「作用域选择」与「数据范围选择」

**重置密码必须弹确认框**并提示「重置后该用户其它会话将失效」；表单里
**不回显、不记录**新密码到任何日志。

### 4.4 角色列表 `/system/iam/roles`

按作用域分组的表格（平台 / 租户 / 企业），列：编码、名称、作用域、内置标记、
已授权限点数、操作（详情 / 删除）。

内置角色不显示删除按钮，只显示「内置」徽标。

### 4.5 角色详情 `/system/iam/roles/:roleId`

四个 Tab：

- **基本信息**：编码（内置角色只读）、名称、作用域、描述
- **权限点**：`PermissionTree`（按 `resource` 分组的多选树），**全量替换提交**；
  高危权限点用警示色标注
- **菜单权限**：仅对同时拥有 `iam:role:manage` 与 `system:menu:view` 的用户显示该 Tab；`MenuPermissionTree` 用于勾选该角色可见的菜单，**全量替换提交**。
  树来自 M04 的 `GET /api/v1/system/menus/tree`（需 `system:menu:view`），只有同时具备以上两项权限时才发起查询；
  提交的是菜单**编码**（`menuCodes`）而不是标识——菜单重建不会打断已有配置。前端显隐不代替后端权限校验。
- **继承**：父角色列表 + 添加 / 移除；候选父角色**排除自身与自身后代**
  （与 M02 部门树的防成环同理）

**保存权限点前的确认**：若角色含高危权限点，或角色为内置角色，
弹确认框说明「该变更会影响所有持有此角色的用户」。

### 4.6 我的资料 `/profile`

- 基本信息（登录名只读、显示名、邮箱、手机号）
- 修改显示名与联系方式
- 自助改密：原密码 + 新密码 + 确认新密码；成功后提示「其它会话已失效，请重新登录」

---

## 5. 状态处理（§52 要求）

复用 M01 建立的 `DataState` 组件，每个数据视图实现 loading / error / empty / success 四态。

空状态文案：

- 用户列表：「还没有用户。」+「新建用户」
- 角色列表：「还没有自定义角色。」+「新建角色」
- 角色分配为空：「该用户暂无角色分配。」
- 权限点为空：「权限点尚未注册，请检查模块启动是否正常。」

---

## 6. 权限路由

`permissions.ts` 声明 6 个权限点常量，与后端 `05-permission-matrix.md` 一一对应。

- 无 `iam:user:view` 时，用户管理菜单不显示；直接访问返回 403
- 无 `iam:role:view` 时，角色管理菜单不显示
- 按钮级：`iam:user:manage`、`iam:user:reset-password`、`iam:role:manage`、
  `iam:role:assign` 分别控制对应按钮

**注意**：前端隐藏按钮只是体验优化，**真正的拦截在后端**。

---

## 7. 与后端契约的对齐点

| 前端行为 | 对应后端契约 |
|---|---|
| 登录失败不区分原因 | 统一 `IAM_INVALID_CREDENTIALS` |
| 角色权限点全量提交 | `PUT /roles/{id}/permissions` 是替换语义 |
| 重置密码需二次确认 | `confirmed: true` + `iam:user:reset-password` |
| 授予 `PLATFORM_ADMIN` 需二次确认 | `confirmed: true` |
| 数据范围按类型动态展示 | `dataScopeType` 与 `dataScopeValue` 必须匹配 |
| 权限点只读 | 后端不提供权限点写接口 |
| 菜单可见性来自 `/auth/me` | 一次拿到身份 + 权限 + 菜单 |

---

## 8. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D41 | 令牌存储位置 | 内存 + sessionStorage | localStorage |
| D42 | 登录后跳转 | 支持 `redirect` 参数 | 固定跳首页 |
| D43 | 角色继承是否在 UI 暴露 | 暴露（独立 Tab） | 只在 API 层支持 |
| D44 | 权限点树是否支持按资源搜索 | 支持 | 不支持 |
| D45 | 用户详情是否独立页面 | 独立页面 | 侧滑抽屉 |
| D46 | 是否提供「以某角色预览菜单」 | 第一阶段不做 | 提供 |
