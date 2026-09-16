# Nexora_System 权限矩阵

> 依据：实施文档 §14（M04 业务）、§13（权限命名）
> 状态：设计稿

---

## 1. 与 M03 的分工

| 职责 | 归属 |
|---|---|
| 声明本模块的权限点 | M04（在控制器上写 `@RequiresPermission`） |
| 注册权限点（落库） | M03（启动时扫描 `@RequiresPermission`，**本模块无需额外动作**） |
| 判定权限 | M03（`PermissionCheckerImpl` 唯一实现） |
| 内置角色的默认权限点 | M03 的 `IamPermissionCatalog`（**需要同步扩一项，见 §4**） |

---

## 2. 权限点定义

| 权限点 | 说明 | 风险 |
|---|---|---|
| `system:menu:view` | 查看菜单目录 | 低 |
| `system:menu:manage` | 创建 / 修改 / 删除菜单 | **中**（改错会影响所有用户导航） |
| `system:module:view` | 查看模块列表与启停状态 | 低 |
| `system:module:manage` | 启用 / 停用模块 | **高**（停用会让整个模块的写操作被拒） |
| `system:config:view` | 查看系统参数、开关、主题、国际化、文件配置 | 低 |
| `system:config:manage` | 修改上述配置 | **高**（配置影响全局行为） |
| `system:dictionary:view` | 查看字典 | 低 |
| `system:dictionary:manage` | 管理字典与字典项 | 中 |
| `system:custom-field:view` | 查看自定义字段定义与取值 | 低 |
| `system:custom-field:manage` | 管理自定义字段定义与取值 | **中高**（删定义会丢取值） |

**高危说明**

- `system:module:manage`：停用一个模块会让它的**所有写操作**被拒。
  这是运维级动作，且影响面是「整个模块」而不是「一条数据」。
- `system:config:manage`：系统参数与开关影响全局行为。例如改错上传限额会让所有上传失败。
  变更必须二次确认并留审计。
- `system:custom-field:manage`：删除字段定义会**连带删除该字段的所有取值**
  （外键 CASCADE）。因此删除前必须查影响行数并二次确认。

---

## 3. 权限矩阵

| 权限点 | PLATFORM_ADMIN | TENANT_OWNER | TENANT_ADMIN | TENANT_MEMBER | ORG_* |
|---|:---:|:---:|:---:|:---:|:---:|
| `system:menu:view` | ✅ | ✅ | ✅ | ❌ | ❌ |
| `system:menu:manage` | ✅ | ❌ | ❌ | ❌ | ❌ |
| `system:module:view` | ✅ | ❌ | ❌ | ❌ | ❌ |
| `system:module:manage` | ✅ | ❌ | ❌ | ❌ | ❌ |
| `system:config:view` | ✅ | ✅ | ✅ | ❌ | ❌ |
| `system:config:manage` | ✅ | ✅ | ✅ | ❌ | ❌ |
| `system:dictionary:view` | ✅ | ✅ | ✅ | ❌ | ❌ |
| `system:dictionary:manage` | ✅ | ✅ | ✅ | ❌ | ❌ |
| `system:custom-field:view` | ✅ | ✅ | ✅ | ❌ | ❌ |
| `system:custom-field:manage` | ✅ | ✅ | ✅ | ❌ | ❌ |

**设计取舍**

- **菜单与模块只给平台方**：菜单结构是平台元数据（所有租户共用一份），
  模块启停是运维动作。租户能改菜单会直接影响其它租户（同一份 `sys_menu`）。
- **配置与字典下放给租户所有者/管理员**：这些是**两级配置**，租户改的是自己那份覆盖值，
  不影响别人。不下放的话租户连自己的上传限额都改不了。
- **`ORG_*` 全部不给**：企业级角色管的是「本企业的人员与数据」，
  系统配置是租户级概念，企业管理员不该碰。
- **`system:menu:view` 给租户**：租户需要看到菜单以便配置角色可见性（M03 的角色页要用）。

---

## 4. 需要同步修改 M03 的一处（**必做**）

M03 的 `IamPermissionCatalog` 里，内置角色的默认权限点是按**跨模块前缀**授予的：

```java
PLATFORM_ADMIN      → 前缀 ["tenant:", "organization:", "iam:"]
TENANT_OWNER/ADMIN  → 前缀 ["tenant:", "organization:"]
ORG_OWNER/ADMIN     → 前缀 ["organization:"]
```

**当前不含 `system:`**，因此 M04 交付后：

- `PLATFORM_ADMIN` 拿不到任何 `system:*` 权限 → **平台管理员进不去系统管理页**
- `TENANT_OWNER` / `TENANT_ADMIN` 拿不到 `system:config:*` 等 → 租户改不了自己的配置

修复方式（属 M03 改动，M04 编码时一并做）：

| 角色 | 需补充的前缀 |
|---|---|
| `PLATFORM_ADMIN` | `system:` |
| `TENANT_OWNER` / `TENANT_ADMIN` | `system:config:`、`system:dictionary:`、`system:custom-field:`、`system:menu:view` |

> **这是一类容易被漏掉的问题**：权限点由各模块声明、由 M03 统一注册，
> 但「哪些角色默认拿到它」是 M03 的事。新模块交付时如果只加了自己的
> `@RequiresPermission` 而没同步 M03 的角色默认值，就会出现
> 「权限点注册了、但没人有」——表现为「管理员也点不进去」，且不报错。
>
> 建议在 M03 的测试里加一条：**每个已注册的权限点至少被一个内置角色持有**，
> 让这类遗漏在 CI 里暴露而不是等人工发现。

---

## 5. 数据范围的适用性

本模块的数据**不适用** M03 的数据范围（ALL / ORGANIZATION / DEPARTMENT / SELF）：

- 平台元数据（菜单、模块）无租户维度
- 两级配置与字典按 `tenant_id` 隔离，粒度就是租户，不需要再细分到企业/部门
- 自定义字段是租户级扩展，同样不需要

因此本模块只做**租户级隔离**，不接入 `DataScopeSnapshot`。
这是刻意的：给不需要数据范围的模块硬套一层，只会增加复杂度而没有收益。

---

## 6. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D30 | 菜单管理是否下放租户 | 不下放（菜单是平台级共用数据） | 下放（会导致租户互相影响） |
| D31 | 配置管理是否下放租户管理员 | 下放 | 只给租户所有者 |
| D32 | 是否给 M03 加「权限点至少被一个角色持有」的测试 | 建议加 | 不加 |
| D33 | 本模块是否接入数据范围 | 不接入（无适用场景） | 接入 |
