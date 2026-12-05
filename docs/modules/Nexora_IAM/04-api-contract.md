# Nexora_IAM API 契约

> 依据：实施文档 §44（API 规范）、§45（API 返回规范）、§13（权限模型与命名）、§57（安全）
> 前缀：`/api/v1/iam`
> 状态：设计稿

---

## 1. 通用约定

### 1.1 响应体（§45）

```json
{ "code": "SUCCESS", "message": "success", "data": {}, "traceId": "..." }
```

分页 `data`：`{ "records": [], "page": 1, "pageSize": 20, "total": 100 }`

### 1.2 通用规则

| 规则 | 说明 |
|---|---|
| DTO 与领域模型分离 | 请求/响应 DTO 在 `adapter/input/web/dto`，不暴露领域实体（§44） |
| **绝不返回密码** | 任何响应**都不含** `password` / `passwordHash`；登录响应只回令牌 |
| 认证方式 | 登录成功后返回令牌；后续请求带 `nexora-token` 请求头（Sa-Token 约定） |
| 校验 | 写接口使用 Jakarta Validation |
| 权限 | 每个接口声明所需权限，见 `05-permission-matrix.md` |
| 审计 | 登录成功/失败、登出、权限拒绝、角色与权限变更均审计（§15） |
| 布尔字段 | 一律用装箱类型 + `@NotNull`，避免客户端漏传被静默当作 false |
| 高危操作 | 需 `confirmed: true`，否则 `CONFIRMATION_REQUIRED`（§15、§58） |
| TraceId | 响应头 `X-Trace-Id` 与响应体 `traceId` 一致 |

### 1.3 本模块错误码

| 错误码 | HTTP | 说明 |
|---|---|---|
| `IAM_USER_NOT_FOUND` | 404 | 用户不存在 |
| `IAM_USERNAME_DUPLICATED` | 409 | 登录名已存在 |
| `IAM_USERNAME_INVALID` | 400 | 登录名格式不合法 |
| `IAM_INVALID_CREDENTIALS` | 401 | 登录名或密码错误 |
| `IAM_USER_DISABLED` | 403 | 账号已禁用 |
| `IAM_USER_LOCKED` | 423 | 账号已锁定（含解锁时间） |
| `IAM_PASSWORD_POLICY_VIOLATION` | 400 | 密码不满足强度要求 |
| `IAM_OLD_PASSWORD_MISMATCH` | 400 | 原密码不正确 |
| `IAM_ROLE_NOT_FOUND` | 404 | 角色不存在 |
| `IAM_ROLE_CODE_DUPLICATED` | 409 | 角色编码已存在 |
| `IAM_ROLE_BUILT_IN_IMMUTABLE` | 409 | 内置角色不可删除 / 不可改编码与作用域 |
| `IAM_ROLE_IN_USE` | 409 | 角色仍被用户引用，不可删除 |
| `IAM_ROLE_INHERITANCE_CYCLE` | 409 | 角色继承会成环 |
| `IAM_ROLE_SCOPE_VIOLATION` | 400 | 作用域越权（如企业角色继承平台角色） |
| `IAM_PERMISSION_NOT_FOUND` | 404 | 权限点未注册 |
| `IAM_PERMISSION_SCOPE_VIOLATION` | 400 | 权限点超出该角色作用域允许范围 |
| `IAM_MENU_NOT_FOUND` | 404 | 菜单不存在 |
| `IAM_DATA_SCOPE_INVALID` | 400 | 数据范围参数与类型不匹配 |
| `IAM_ASSIGNMENT_NOT_FOUND` | 404 | 角色分配不存在 |
| `IAM_ASSIGNMENT_DUPLICATED` | 409 | 同一作用域下该角色已授予 |
| `UNAUTHORIZED` / `FORBIDDEN` / `CONFIRMATION_REQUIRED` | 401 / 403 / 428 | 取自 `Nexora_Core.ErrorCode` |

---

## 2. 认证

### 2.1 登录

```
POST /api/v1/iam/auth/login
```

请求：

```json
{ "username": "admin", "password": "……" }
```

响应：

```json
{
  "token": "……",
  "tokenName": "nexora-token",
  "expiresIn": 2592000,
  "user": { "id": 1, "username": "admin", "displayName": "平台管理员" },
  "roles": ["PLATFORM_ADMIN"],
  "permissions": ["organization:view", "organization:create", "……"]
}
```

**说明**

- 登录成功返回令牌与**有效权限集合**，前端据此做按钮显隐（前端显隐只是体验优化，
  真正拦截在后端）
- 失败一律返回 `IAM_INVALID_CREDENTIALS`，**不区分「用户不存在」与「密码错误」**——
  区分会泄露账号是否存在
- 连续失败达阈值 → `IAM_USER_LOCKED`（423），响应含解锁时间
- **此接口不需要登录**，但需要租户上下文（登录名在租户内唯一）

### 2.2 登出

```
POST /api/v1/iam/auth/logout
```

响应：`data` 为 `null`。副作用：销毁会话，发 `UserLoggedOutEvent`。

### 2.3 当前用户

```
GET /api/v1/iam/auth/me
```

响应：

```json
{
  "tenantId": 0,
  "user": { "id": 1, "username": "admin", "displayName": "平台管理员", "status": "ACTIVE" },
  "roles": [{ "code": "PLATFORM_ADMIN", "scope": "PLATFORM", "scopeId": 0 }],
  "permissions": ["organization:view", "……"],
  "menus": [{ "code": "organization", "name": "组织人员", "path": "/organizations", "children": [] }]
}
```

> `menus` 是**裁剪结果**：底树来自 M04 的 `MenuCatalogFacade`（菜单目录的唯一权威来源），
> 本模块按用户的有效权限点与角色显式勾选的菜单编码过滤，并剪掉没有可见下级的目录。
> 不带菜单标识——跨模块与前后端引用菜单一律用 `code`。
```

**这是前端启动时的唯一引导接口**：一次拿到身份、权限与可见菜单。

`tenantId` 是服务端会话的当前租户；`0` 表示平台管理上下文，不是业务租户。前端不得用可访问租户列表首项或登录页回填值推断当前租户。登录和会话引导必须同步身份、租户、权限及菜单；引导失败时清理旧授权状态。跨租户需要重新登录目标租户账号，兼容切换端点拒绝改变账号所属租户。平台账号管理业务租户使用现有独立平台接口，不能仅通过成员关系改变账号归属或继承平台权限。

### 2.4 自助改密

```
POST /api/v1/iam/auth/password
```

请求：`{ "oldPassword": "……", "newPassword": "……" }`

副作用：改密后**强制失效该用户其它会话**（安全要求）。

---

## 3. 用户

```
GET    /api/v1/iam/users?status=ACTIVE&keyword=张&page=1&pageSize=20
POST   /api/v1/iam/users
GET    /api/v1/iam/users/{userId}
PATCH  /api/v1/iam/users/{userId}
POST   /api/v1/iam/users/{userId}/disable
POST   /api/v1/iam/users/{userId}/enable
POST   /api/v1/iam/users/{userId}/unlock
POST   /api/v1/iam/users/{userId}/reset-password
```

创建请求：

```json
{ "username": "zhangsan", "displayName": "张三", "password": "……", "email": "z@acme.com", "phone": "13800000000" }
```

修改请求（**不含 username 与 password**）：

```json
{ "displayName": "张三", "email": "z@acme.com", "phone": "13800000000" }
```

禁用请求：`{ "reason": "离职", "confirmed": true }`
重置密码请求（**高危**）：`{ "newPassword": "……", "confirmed": true }`

**说明**

- 登录名创建后不可修改（它是审计与排障的稳定标识）
- 重置他人密码需 `iam:user:reset-password` 且二次确认
- 响应**永不含密码散列**

---

## 4. 角色

```
GET    /api/v1/iam/roles?scope=ORGANIZATION
POST   /api/v1/iam/roles
GET    /api/v1/iam/roles/{roleId}
PATCH  /api/v1/iam/roles/{roleId}
DELETE /api/v1/iam/roles/{roleId}?confirmed=true
PUT    /api/v1/iam/roles/{roleId}/permissions
PUT    /api/v1/iam/roles/{roleId}/menus
POST   /api/v1/iam/roles/{roleId}/inherit/{parentRoleId}
DELETE /api/v1/iam/roles/{roleId}/inherit/{parentRoleId}
```

创建请求：

```json
{ "code": "PROJECT_LEAD", "name": "项目负责人", "scope": "ORGANIZATION", "description": "……" }
```

替换权限点请求：

```json
{ "permissions": ["project:view", "project:create", "project:update"] }
```

替换可见菜单请求（**全量替换**）：

```json
{ "menuCodes": ["system", "system:menus"] }
```

> 提交的是菜单**编码**而不是标识（M04 决策 D1）：菜单重建或换 id 不会打断已有角色配置。
> 编码取自 M04 的 `GET /api/v1/system/menus/tree`；提交不存在的编码返回
> `IAM_MENU_NOT_FOUND`。

**说明**

- `PUT .../permissions` 是**全量替换**而非增量：权限集合的正确性靠「一次提交一个完整集合」
  比「逐个增删」更容易审计与回滚
- 删除角色需二次确认；仍被用户引用时返回 `IAM_ROLE_IN_USE`
- 内置角色删除 / 改编码 / 改作用域 → `IAM_ROLE_BUILT_IN_IMMUTABLE`
- 建立继承会成环 → `IAM_ROLE_INHERITANCE_CYCLE`

---

## 5. 权限点

```
GET /api/v1/iam/permissions?resource=project
```

`GET /permissions` 响应（**只读**：权限点是代码契约，不提供写接口）：

```json
[
  { "code": "project:create", "resource": "project", "action": "create", "description": "创建项目", "highRisk": false }
]
```

> **菜单树不在本模块**（M04 决策 D1）：菜单是平台元数据，权威来源是 M04，
> 接口为 `GET /api/v1/system/menus/tree`（权限点 `system:menu:view`），
> 返回嵌套结构供角色配置界面选择。原先的 `GET /iam/menus/tree` 已删除——
> 转发一份只会让「菜单只有一个权威来源」重新变成两个入口。

---

## 6. 角色分配（含数据范围）

```
GET    /api/v1/iam/users/{userId}/roles
POST   /api/v1/iam/users/{userId}/roles
DELETE /api/v1/iam/users/{userId}/roles/{assignmentId}
```

授予请求：

```json
{
  "roleId": 12,
  "scopeType": "ORGANIZATION",
  "scopeId": 3,
  "dataScopeType": "DEPARTMENT_AND_SUB",
  "dataScopeValue": "[10, 11]"
}
```

**说明**

- `scopeType` 必须与角色作用域一致，否则 `IAM_ROLE_SCOPE_VIOLATION`
- `ORGANIZATION` / `DEPARTMENT` / `DEPARTMENT_AND_SUB` 必须给出 `dataScopeValue`，
  否则 `IAM_DATA_SCOPE_INVALID`
- 同一 `(userId, roleId, scopeId)` 重复授予 → `IAM_ASSIGNMENT_DUPLICATED`
- 授予 `PLATFORM_ADMIN` 为**高危**，需二次确认

---

## 7. 对外 Facade（非 HTTP）

供其它模块依赖，定义在 `com.nexora.iam.api`：

```java
public interface IamQueryFacade {
    Optional<UserSnapshot> findUser(long tenantId, long userId);
    Optional<UserSnapshot> findUserByUsername(long tenantId, String username);
    List<RoleSnapshot> listRoles(long tenantId, long userId, long organizationId);
    Set<String> effectivePermissions(long tenantId, long userId, long organizationId);
    Optional<DataScopeSnapshot> resolveDataScope(long tenantId, long userId, long organizationId);
    List<MenuSnapshot> visibleMenus(long tenantId, long userId);
}
```

`UserSnapshot` / `RoleSnapshot` / `DataScopeSnapshot` / `MenuSnapshot` 是**不可变只读快照**，
只含标识与必要标量，**不含密码散列**，不含领域实体（§4.2）。

**数据范围的消费方式**：业务模块取到 `DataScopeSnapshot` 后**自行拼查询条件**——
因为「哪些列是部门列」只有业务模块自己知道。IAM 不生成 SQL（见
`01-module-design.md` §8.3 的边界说明）。

---

## 8. 接口与权限对照

| 接口 | 权限 |
|---|---|
| `POST /auth/login`、`POST /auth/logout`、`GET /auth/me`、`POST /auth/password` | 仅需登录（登录本身除外） |
| `GET /users`、`GET /users/{id}` | `iam:user:view` |
| `POST /users`、`PATCH /users/{id}`、`/enable`、`/unlock` | `iam:user:manage` |
| `POST /users/{id}/disable` | `iam:user:manage` |
| `POST /users/{id}/reset-password` | `iam:user:reset-password`（高危） |
| `GET /roles`、`GET /roles/{id}` | `iam:role:view` |
| `POST/PATCH/DELETE /roles*`、`PUT .../permissions`、`PUT .../menus`、继承变更 | `iam:role:manage` |
| `GET /permissions` | `iam:role:view` |
| `GET /users/{id}/roles` | `iam:user:view` |
| `POST/DELETE /users/{id}/roles` | `iam:role:assign` |
| （菜单树 `GET /api/v1/system/menus/tree`，属 M04） | `system:menu:view` |

> 角色配置界面读菜单目录走 M04 的接口，因此需要 `system:menu:view`。
> 当前只有 `PLATFORM_ADMIN`（`system:` 前缀）与 `TENANT_OWNER`（显式配置）持有它，
> 而这两者正好是仅有的持有 `iam:role:manage` 的角色，保存路径不受影响；
> 仅具 `iam:role:view` 的角色打开该 Tab 会读不到目录，**待评审确认**处置方式
> （补权限点，或按 `iam:role:manage` 控制该 Tab 的显隐）。

---

## 9. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D25 | 登录失败是否区分原因 | 不区分（统一 401） | 区分 |
| D26 | 登录响应是否直接带权限与菜单 | 带（减少启动请求数） | 只回令牌，另调 `/me` |
| D27 | 角色权限是否全量替换 | 是 | 增量增删 |
| D28 | 权限点是否提供写接口 | 不提供（代码契约） | 提供（允许租户自定义） |
| D29 | 改密是否强制失效其它会话 | 是 | 否 |
| D30 | 数据范围是否支持多个企业 | 是（JSON 数组） | 单个 |
