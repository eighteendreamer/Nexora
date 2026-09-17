# Nexora_System UI 页面设计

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

企业级、极简、高密度；黑白灰为主；禁止渐变与装饰性阴影；一律使用 shadcn/ui。

---

## 2. 前端模块结构（§6）

```text
frontend/src/modules/system/
├── api.ts
├── types.ts
├── routes.tsx
├── permissions.ts
├── pages/
│   ├── MenuPage.tsx              菜单树（左树右详情）
│   ├── ModulePage.tsx            模块启停
│   ├── ConfigPage.tsx            系统参数（两级）
│   ├── FeatureFlagPage.tsx       功能开关（两级）
│   ├── DictionaryPage.tsx        字典类型 + 字典项
│   ├── CustomFieldPage.tsx       自定义字段定义
│   └── ThemePage.tsx             主题
├── components/
│   ├── MenuTree.tsx              与 M03 的 DepartmentTree 同构
│   ├── ConfigOriginBadge.tsx     平台默认 / 租户覆盖 徽标
│   ├── ConfigValueEditor.tsx     按 valueType 切换输入控件
│   ├── FieldTypeEditor.tsx       按 fieldType 切换输入控件
│   └── ThemeVariableEditor.tsx   白名单变量的编辑器
└── hooks/
    ├── use-menus.ts
    ├── use-modules.ts
    ├── use-configs.ts
    ├── use-feature-flags.ts
    ├── use-dictionaries.ts
    └── use-custom-fields.ts
```

---

## 3. 页面清单

| 路由 | 页面 | 说明 |
|---|---|---|
| `/system/menus` | 菜单目录 | 左树右详情，与 M02 部门树同构 |
| `/system/modules` | 模块管理 | 启停，含高危确认 |
| `/system/configs` | 系统参数 | 两级，带来源标记 |
| `/system/feature-flags` | 功能开关 | 两级，显示 effective |
| `/system/dictionaries` | 字典 | 左类型右字典项 |
| `/system/custom-fields` | 自定义字段 | 按 entityType 分组 |
| `/system/themes` | 主题 | 白名单变量编辑 + 预览 |

---

## 4. 页面详细设计

### 4.1 菜单目录 `/system/menus`

左树右详情（复用 M02 部门树的交互形态，降低学习成本）。

- 节点显示：名称 + `code` + 类型徽标（目录/菜单/按钮）
- 操作：新建下级、修改、删除、调整排序
- **编码（`code`）创建后不可修改**：它是 M03 角色关联的引用键，改码会打断已有配置
- 删除前若「有子菜单」或「被角色引用」则拒绝，并说明原因

### 4.2 模块管理 `/system/modules`

表格：模块名、对外名称、显示名、状态、操作。

- 内置模块带「内置」标记，核心模块的停用按钮**禁用并提示原因**
- 停用走 `requireReason` 确认框，并在确认文案里写明**影响**：
  「停用后该模块的所有写操作将被拒绝」

### 4.3 系统参数 `/system/configs`（**本模块最核心的页面**）

表格列：配置键、值、来源、类型、说明、操作。

**来源列用 `ConfigOriginBadge` 区分三种状态**：

| 来源 | 徽标 | 值显示 |
|---|---|---|
| 租户覆盖 | 「租户覆盖」（实心） | 租户值，下方灰字显示平台默认值 |
| 继承默认 | 「平台默认」（描边） | 平台默认值 |

- 编辑弹窗里显示「当前继承的平台默认值：xxx」，并提供「恢复默认」按钮
  （对应 `DELETE` 接口）
- `editable = false` 的配置：输入框禁用并提示「该参数只允许通过配置文件注入」
- `sensitive = true` 的配置：值显示为 `******`，编辑时只能填 `vault://` 引用

**「恢复默认」是必须提供的操作**：没有它，管理员改错之后只能删掉再猜原值——
这正是后端返回 `platformValue` 要解决的问题，前端要把这个能力露出来。

### 4.4 功能开关 `/system/feature-flags`

表格：编码、说明、平台值、租户值、**最终生效**、操作。

- 「最终生效」列独立显示（对应后端 `effective`）
- 平台硬关时，租户开关**禁用并提示**「平台已全局关闭，租户配置不生效」——
  比让管理员改完发现没用要好

### 4.5 字典 `/system/dictionaries`

左字典类型、右字典项。内置类型带标记且不提供删除；字典项支持排序与启用/停用。

### 4.6 自定义字段 `/system/custom-fields`

按 `entityType` 分组展示（`project` / `requirement` / `server` …）。

- 字段类型用 `FieldTypeEditor` 按类型切换输入控件（`select` 给选项编辑器，
  `number` 给范围校验）
- **删除字段定义必须弹影响行数**：「该字段已有 128 条取值，删除后一并丢失」
- 表单里说明「字段取值由各业务模块负责校验，本页只管定义」

### 4.7 主题 `/system/themes`

只提供**白名单变量**的编辑器（主色、圆角、字号档位），右侧实时预览。
**不提供任意 CSS 输入** —— 那是注入风险，且会让主题变成不可控的黑盒。

---

## 5. 状态处理（§52 要求）

复用 `DataState` 组件，每个数据视图实现 loading / error / empty / success 四态。

空状态文案：

- 菜单：「还没有菜单。菜单是导航与权限的载体，先建一个目录。」
- 模块：「模块列表为空，请检查应用启动是否正常。」
- 系统参数：「该范围下还没有配置项。」
- 功能开关：「还没有功能开关。」
- 字典：「还没有字典类型。」
- 自定义字段：「该对象还没有自定义字段。」
- 主题：「还没有主题。」

---

## 6. 权限路由

`permissions.ts` 声明 10 个权限点常量，与后端 `05-permission-matrix.md` 一一对应。

- 无 `system:menu:view` 时菜单管理入口不显示；直接访问返回 403
- 按钮级：`system:module:manage`、`system:config:manage`、
  `system:dictionary:manage`、`system:custom-field:manage` 分别控制对应写操作

**注意**：前端隐藏按钮只是体验优化，**真正的拦截在后端**。

---

## 7. 与后端契约的对齐点

| 前端行为 | 对应后端契约 |
|---|---|
| 来源徽标 | `GET /configs` 返回的 `origin` |
| 「恢复默认」按钮 | `DELETE /configs/{key}`（租户取自服务端上下文，不接受 `tenantId` 参数，见 `04-api-contract.md` §1.2） |
| 显示继承值 | 响应里的 `platformValue` |
| 开关的「最终生效」列 | `GET /feature-flags` 返回的 `effective` |
| 敏感配置只接受 vault 引用 | `SYS_CONFIG_SENSITIVE_NOT_ALLOWED` |
| 不可编辑配置禁用输入 | `editable = false` |
| 删除字段前显示影响行数 | `GET /custom-fields/{id}/impact` |
| 菜单编码不可改 | 后端不提供改码接口 |
| 核心模块停用按钮禁用 | `SYS_MODULE_CORE_IMMUTABLE` |

---

## 8. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D39 | 菜单页是否复用 M02 部门树的交互形态 | 复用（降低学习成本） | 独立设计 |
| D40 | 是否提供「恢复默认」按钮 | 提供（否则改错只能靠猜） | 只提供删除 |
| D41 | 平台硬关时租户开关是否禁用 | 禁用并提示 | 允许改（会让人误以为生效） |
| D42 | 主题是否支持任意 CSS | 不支持（注入风险） | 支持 |
| D43 | 自定义字段删除是否强制先看影响行数 | 强制（弹窗展示行数） | 不强制 |
| D44 | 配置页是否按前缀分组展示 | 按点分命名空间分组 | 平铺 |
