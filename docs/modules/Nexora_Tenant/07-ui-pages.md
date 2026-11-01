# Nexora_Tenant UI 页面设计

> 依据：实施文档 §7（UI 设计基线）、§34（前端页面规划）、§35（组件统一规则）、§52（DoD）
> 状态：设计稿

---

## 1. 设计基线遵循

| 项 | 取值（§7） |
|---|---|
| primaryColor | `#111827` |
| primaryColorHover | `#000000` |
| textColorBase | `#1F2937` |
| textColor2 | `#6B7280` |
| borderColor | `#E5E7EB` |

风格约束（§7）：

- 企业级、极简、高密度但不拥挤
- 黑 / 白 / 灰为主体，状态色仅用于成功、警告、错误、信息
- **禁止**渐变、无意义大阴影、五颜六色的 Dashboard
- **禁止**本模块自造 Button / Dialog / Table / Select，一律使用 shadcn/ui

---

## 2. 前端模块结构（§6）

```text
frontend/src/modules/tenant/
├── api.ts              接口调用（基于 TanStack Query）
├── types.ts            与后端 DTO 对齐的类型
├── routes.tsx          路由与权限路由注册
├── permissions.ts      权限点常量
├── pages/
│   ├── TenantListPage.tsx
│   └── TenantDetailPage.tsx
├── components/
│   ├── TenantCreateDialog.tsx
│   ├── TenantStatusBadge.tsx
│   ├── TenantSettingForm.tsx
│   ├── TenantFeatureSwitchList.tsx
│   ├── TenantMemberTable.tsx
│   └── TenantSwitcher.tsx
└── hooks/
    ├── useTenants.ts
    └── useCurrentTenant.ts
```

---

## 3. 页面清单

| 路由 | 页面 | 可见角色 |
|---|---|---|
| `/system/tenants` | 租户列表 | `PLATFORM_ADMIN` |
| `/system/tenants/:id` | 租户详情（4 个 Tab） | `PLATFORM_ADMIN` 或本租户成员 |
| —（顶栏组件） | 租户切换器 | 所有已登录用户 |

> §34 未单列「租户管理」页面。本模块将其归入**系统**分区，
> 因为它是平台级配置，与「Users / Roles / Modules / Settings」同级。

---

## 4. 页面详细设计

### 4.1 租户列表 `/system/tenants`

**布局**：页头（标题 + 新建按钮）→ 筛选栏 → 数据表格 → 分页。

**筛选栏**（单行，高密度）：

| 控件 | 类型 | 说明 |
|---|---|---|
| 关键字 | `Input` | 匹配 code 或 name，300ms 防抖 |
| 状态 | `Select` | 全部 / ACTIVE / DISABLED / ARCHIVED |
| 重置 | `Button` variant=ghost | 清空筛选 |

**表格列**：

| 列 | 内容 |
|---|---|
| 编码 | `code`，等宽字体 |
| 名称 | `name` |
| 状态 | `TenantStatusBadge` |
| 到期时间 | `expiredAt`，空显示「不过期」；已过期用 `--color-text-danger` |
| 创建时间 | `createdAt` |
| 操作 | 查看 / 禁用 / 启用 / 归档 |

**状态色映射**（仅用状态色，不引入装饰色）：

| 状态 | Badge 样式 |
|---|---|
| ACTIVE | 成功色 |
| DISABLED | 警告色 |
| ARCHIVED | 灰色（`--color-text-tertiary`） |
| 已过期 | 错误色 |

**交互**：

- 操作列按权限点显隐按钮，无权限直接不渲染（而非禁用后提示）
- 禁用 / 归档点击后弹出 `AlertDialog` 二次确认，要求填写原因（对应 API 的 `reason` + `confirmed`）

### 4.2 新建租户 `TenantCreateDialog`

使用 `Dialog` 而非独立页面（§35 优先 Dialog）。

表单字段（`React Hook Form` + `Zod`）：

| 字段 | 控件 | 校验 |
|---|---|---|
| 租户编码 | `Input` | 必填；`^[a-z][a-z0-9-]{2,31}$`；**提交后不可改**，旁注提示 |
| 租户名称 | `Input` | 必填；1–64 字符 |
| 所有者 | `Combobox`（用户选择） | 必填 |
| 到期时间 | `Calendar` + `Popover` | 可选 |

编码字段在失焦时异步校验唯一性，冲突时行内提示 `TENANT_CODE_DUPLICATED`。

### 4.3 租户详情 `/system/tenants/:id`

页头：租户名称 + 状态 Badge + 编码 + 操作按钮组。

内容区使用 `Tabs`，四个 Tab：

#### Tab 1：概览

- 基本信息 `Card`：编码、名称、状态、到期时间、创建/更新时间
- 统计 `Card`：成员数、配置项数、已开启开关数
- 高危操作区（独立 `Card`，视觉上与常规操作分隔）：禁用 / 启用 / 归档

#### Tab 2：配置

- `TenantSettingForm`：以分组形式展示配置项
- 每项显示：键（等宽）、当前值、值来源（租户覆盖 / 平台默认 / 代码默认）
- 编辑为行内编辑，保存后即时反馈
- 来源为「平台默认」的项以次要色标注，提示「未覆盖」

#### Tab 3：功能开关

- `TenantFeatureSwitchList`：每行一个开关
- 使用 `Switch` 组件，切换后即时提交
- 高危开关（`server-terminal`、`server-command`、`ai-sql`）切换前弹二次确认，
  并在行内以警告色标注风险说明
- 开关状态旁显示来源（租户 / 全局默认）

#### Tab 4：成员

- `TenantMemberTable`：用户、类型、加入时间、操作
- 添加成员：`Dialog` + 用户 `Combobox`
- 移除成员：`AlertDialog` 确认
- 若目标是最后一个 OWNER，后端返回 `TENANT_LAST_OWNER`，
  前端在移除按钮上直接禁用并提示，避免无谓请求

### 4.4 租户切换器 `TenantSwitcher`

位置：顶栏右侧（`Sidebar` 折叠态时仍可见）。

- 当前租户以 `Button` + `ChevronDown` 展示
- 点击展开 `Command` 组件（支持键盘搜索）
- 列表来自 `GET /api/v1/tenants/mine`
- 选中后调用 `POST /api/v1/tenants/switch`，成功后**整页数据失效**
  （`queryClient.invalidateQueries()`），避免残留上一个租户的缓存数据
- 仅有一个租户时不展示切换器，直接显示租户名

---

## 5. 状态处理（§52 DoD 要求）

每个数据视图必须实现四种状态：

| 状态 | 表现 |
|---|---|
| Loading | `Skeleton` 骨架屏，不使用居中 spinner（保持布局稳定） |
| Error | `Alert` + 错误码 + traceId + 重试按钮 |
| Empty | 空状态插画/图标 + 说明文案 + 主操作按钮 |
| Success | 正常内容 |

**Empty 文案示例**：

- 租户列表为空：「还没有租户。创建第一个租户，开始使用 Nexora。」+「新建租户」
- 成员为空：「该租户暂无成员。」+「添加成员」
- 配置为空：不会出现（创建租户时已写入默认配置）

---

## 6. 权限路由

`permissions.ts` 声明本模块权限点常量，与后端 `05-permission-matrix.md` 一一对应：

```ts
export const TENANT_PERMISSIONS = {
  VIEW: 'tenant:view',
  CREATE: 'tenant:platform:create',
  UPDATE: 'tenant:update',
  DISABLE: 'tenant:platform:disable',
  ARCHIVE: 'tenant:platform:archive',
  SETTING_VIEW: 'tenant:setting:view',
  SETTING_UPDATE: 'tenant:setting:update',
  FEATURE_VIEW: 'tenant:feature:view',
  FEATURE_UPDATE: 'tenant:feature:update',
  MEMBER_VIEW: 'tenant:member:view',
  MEMBER_INVITE: 'tenant:member:invite',
  MEMBER_MANAGE: 'tenant:member:manage',
} as const;
```

路由守卫：无 `tenant:view` 的用户，`/system/tenants` 不出现在菜单中，
直接访问返回 403 页面。

---

## 7. 与后端契约的对齐点

| 前端行为 | 对应后端契约 |
|---|---|
| 禁用/归档需填原因 | `POST /disable`、`/archive` 的 `reason` + `confirmed` |
| 配置项显示来源 | `GET /settings/{key}/resolved` 的 `source` |
| 开关显示来源 | `GET /features/{featureKey}/resolved` 的 `source` |
| 编码不可修改 | `PATCH /tenants/{id}` 不接受 `code` 字段 |
| 切换租户后刷新数据 | `POST /tenants/switch` 后全局失效缓存 |
| 错误提示带 traceId | §45 响应体的 `traceId` |

---

## 8. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D29 | 新建租户形态 | Dialog | 独立页面 |
| D30 | 租户管理入口位置 | 系统分区 `/system/tenants` | 独立「平台管理」分区 |
| D31 | 无权限时按钮处理 | 不渲染 | 渲染但禁用并提示 |
| D32 | 切换租户后的数据刷新 | 全局失效 | 仅失效租户相关 query |
| D33 | 是否提供租户自助注册 | 不提供（平台创建） | 提供注册入口 |
