# Nexora_Tenant API 契约

> 依据：实施文档 §44（API 规范）、§45（API 返回规范）、§13（权限命名）
> 前缀：`/api/v1/tenants`
> 状态：设计稿

---

## 1. 通用约定

### 1.1 响应体（§45）

成功：

```json
{ "code": "SUCCESS", "message": "success", "data": {}, "traceId": "..." }
```

失败：

```json
{ "code": "NOT_FOUND", "message": "租户不存在", "data": null, "traceId": "..." }
```

分页 `data`：

```json
{ "records": [], "page": 1, "pageSize": 20, "total": 100 }
```

### 1.2 通用规则

| 规则 | 说明 |
|---|---|
| DTO 与领域模型分离 | 请求/响应 DTO 定义在 `api` 包，**不暴露领域实体**（§44） |
| 校验 | 所有写接口使用 Jakarta Validation，失败返回 `VALIDATION_ERROR` |
| 权限 | 每个接口声明所需权限，见 `05-permission-matrix.md` |
| 审计 | 写接口全部审计；禁用/归档为高危操作需二次确认（§15） |
| TraceId | 响应头 `X-Trace-Id` 与响应体 `traceId` 一致（M00 已实现） |
| 幂等 | 创建接口以 `code` 保证幂等 |
| 分页参数 | `page` 从 1 开始，`pageSize` 默认 20、上限 100 |

### 1.3 本模块错误码

在 M00 的 `ErrorCode` 基础上，本模块新增：

| 错误码 | HTTP | 说明 |
|---|---|---|
| `TENANT_CODE_DUPLICATED` | 409 | 租户编码已存在 |
| `TENANT_NOT_FOUND` | 404 | 租户不存在 |
| `TENANT_ARCHIVED` | 409 | 租户已归档，不可再变更 |
| `TENANT_EXPIRED` | 403 | 租户已过期 |
| `TENANT_LAST_OWNER` | 409 | 不可移除最后一个所有者 |
| `TENANT_MEMBER_DUPLICATED` | 409 | 该用户已是租户成员 |
| `TENANT_NOT_ACCESSIBLE` | 403 | 当前用户不属于该租户 |
| `SETTING_KEY_INVALID` | 400 | 配置键格式非法 |
| `SETTING_VALUE_TYPE_MISMATCH` | 400 | 配置值与声明类型不符 |
| `FEATURE_KEY_INVALID` | 400 | 开关标识格式非法 |

> 实现方式：这些错误码加入 `Nexora_Core` 的 `ErrorCode` 枚举，
> 或由本模块定义 `TenantErrorCode` 并在 `NexoraException` 中携带。
> **倾向后者**：避免 `Nexora_Core` 被各业务模块的错误码持续污染（AGENTS.md：Common 不存业务）。

---

## 2. 租户生命周期

### 2.1 创建租户

```
POST /api/v1/tenants
```

请求：

```json
{
  "code": "acme",
  "name": "ACME 科技",
  "ownerUserId": "u-10086",
  "expiredAt": "2027-12-31T23:59:59Z"
}
```

| 字段 | 类型 | 必填 | 约束 |
|---|---|---|---|
| code | string | 是 | `^[a-z][a-z0-9-]{2,31}$`，全局唯一 |
| name | string | 是 | 1–64 字符 |
| ownerUserId | string | 是 | 创建时指定的所有者，写入 `tenant_member` 为 OWNER |
| expiredAt | string(ISO-8601) | 否 | 为空表示不过期 |

响应 `201`：

```json
{
  "code": "SUCCESS",
  "message": "success",
  "data": {
    "id": 1001,
    "code": "acme",
    "name": "ACME 科技",
    "status": "ACTIVE",
    "expiredAt": "2027-12-31T23:59:59Z",
    "createdAt": "2026-09-11T04:00:00Z"
  },
  "traceId": "..."
}
```

副作用：写入默认 `tenant_setting` 与默认 `tenant_feature`，发布 `TenantCreatedEvent`。

**幂等语义**：若 `code` 已存在且租户未归档，返回既有租户（`200`）而非报错；
若已归档，返回 `TENANT_CODE_DUPLICATED`。

### 2.2 查询租户列表

```
GET /api/v1/tenants?status=ACTIVE&keyword=acme&page=1&pageSize=20
```

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| status | string | 否 | ACTIVE / DISABLED / ARCHIVED |
| keyword | string | 否 | 匹配 code 或 name（模糊） |
| page / pageSize | int | 否 | 分页 |

响应：分页结构，`records` 为租户摘要（`id` / `code` / `name` / `status` / `expiredAt` / `createdAt`）。

### 2.3 查询租户详情

```
GET /api/v1/tenants/{id}
```

响应 `data`：租户完整信息 + 成员数量 + 配置项数量。

### 2.4 修改租户

```
PATCH /api/v1/tenants/{id}
```

请求（**`code` 不可修改**，字段均可选）：

```json
{ "name": "ACME 科技（新）", "expiredAt": "2028-12-31T23:59:59Z" }
```

### 2.5 禁用租户（高危）

```
POST /api/v1/tenants/{id}/disable
```

请求：

```json
{ "reason": "合同到期", "confirmed": true }
```

| 字段 | 必填 | 说明 |
|---|---|---|
| reason | 是 | 禁用原因，写入审计 |
| confirmed | 是 | §58 高危操作二次确认；为 `false` 时返回 `CONFIRMATION_REQUIRED` |

响应 `200`，`data` 为变更后的租户状态。

副作用：失效 Redis 缓存，发布 `TenantDisabledEvent`。

### 2.6 启用租户

```
POST /api/v1/tenants/{id}/enable
```

请求：`{ "reason": "续约完成" }`

合法流转：仅 `DISABLED → ACTIVE`。其余状态返回 `CONFLICT`。

### 2.7 归档租户（高危）

```
POST /api/v1/tenants/{id}/archive
```

请求：`{ "reason": "客户流失", "confirmed": true }`

合法流转：`ACTIVE|DISABLED → ARCHIVED`。归档为终态，后续任何变更返回 `TENANT_ARCHIVED`。

---

## 3. 租户配置

### 3.1 查询全部配置

```
GET /api/v1/tenants/{id}/settings
```

响应 `data`：

```json
[
  { "key": "tenant.profile.timezone", "value": "Asia/Shanghai", "valueType": "STRING", "updatedAt": "..." }
]
```

### 3.2 写入配置（新增或覆盖）

```
PUT /api/v1/tenants/{id}/settings/{key}
```

请求：

```json
{ "value": "Asia/Tokyo", "valueType": "STRING" }
```

校验：`key` 符合点分命名；`value` 可按 `valueType` 解析，否则 `SETTING_VALUE_TYPE_MISMATCH`。

副作用：发布 `TenantSettingChangedEvent`（含旧值，供审计与缓存失效）。

### 3.3 删除配置

```
DELETE /api/v1/tenants/{id}/settings/{key}
```

删除后该配置回退到平台默认值。

### 3.4 解析配置（含默认值回退）

```
GET /api/v1/tenants/{id}/settings/{key}/resolved
```

响应 `data`：

```json
{ "key": "tenant.profile.timezone", "value": "Asia/Shanghai", "source": "TENANT" }
```

`source` 取值：`TENANT`（租户覆盖）/ `PLATFORM`（平台默认）/ `CODE`（代码默认）。

---

## 4. 租户功能开关

### 4.1 查询开关

```
GET /api/v1/tenants/{id}/features
```

响应 `data`：

```json
[
  { "featureKey": "server-terminal", "enabled": false, "config": null },
  { "featureKey": "database-readonly", "enabled": true, "config": null }
]
```

### 4.2 设置开关

```
PUT /api/v1/tenants/{id}/features/{featureKey}
```

请求：

```json
{ "enabled": true, "config": { "maxSessions": 5 } }
```

副作用：发布 `TenantFeatureChangedEvent`，失效 `FeatureFlagService` 相关缓存。

### 4.3 解析开关（含全局回退）

```
GET /api/v1/tenants/{id}/features/{featureKey}/resolved
```

响应：`{ "featureKey": "...", "enabled": true, "source": "TENANT" }`

---

## 5. 租户成员

### 5.1 查询成员

```
GET /api/v1/tenants/{id}/members?page=1&pageSize=20
```

### 5.2 添加成员

```
POST /api/v1/tenants/{id}/members
```

请求：

```json
{ "userId": "u-10087", "memberType": "MEMBER" }
```

校验：用户是否存在（通过 IAM Facade）、是否已是成员。
已是 `REMOVED` 状态时复用记录并恢复为 `ACTIVE`。

### 5.3 修改成员类型

```
PATCH /api/v1/tenants/{id}/members/{userId}
```

请求：`{ "memberType": "ADMIN" }`

### 5.4 移除成员

```
DELETE /api/v1/tenants/{id}/members/{userId}?reason=离职
```

校验：若目标为最后一个 `ACTIVE` 的 OWNER，返回 `TENANT_LAST_OWNER`。

---

## 6. 租户上下文

### 6.1 查询当前租户

```
GET /api/v1/tenants/current
```

响应：当前会话绑定的租户信息；未绑定时返回 `TENANT_REQUIRED`。

### 6.2 查询我可访问的租户

```
GET /api/v1/tenants/mine
```

响应 `data`：当前账号有生效成员关系且租户可访问的业务租户列表。该列表不是当前租户，也不是可切换的身份列表。顶栏以 `GET /api/v1/iam/auth/me` 的 `tenantId` 判断上下文，业务租户名称来自 `/tenants/current`。

### 6.3 切换租户

```
POST /api/v1/tenants/switch
```

请求：`{ "tenantId": 1001 }`

当前账号和角色按租户归属，本接口作为兼容端点只允许确认已经绑定的同一业务租户：

1. 目标与会话当前租户不同，返回 `403 TENANT_NOT_ACCESSIBLE`，不修改会话；已有成员关系也不能替代目标租户账号。
2. 同租户仍须校验目标 `ACTIVE`、未过期且当前账号为生效成员。
3. 成功返回当前租户信息，不变更会话，不产生虚假的跨租户切换事件。

访问其他租户需要使用目标租户账号重新登录；平台代办使用独立平台接口。

---

## 7. 对外 Facade（非 HTTP）

供其它模块依赖，定义在 `com.nexora.tenant.api`：

```java
public interface TenantQueryFacade {
    Optional<TenantSnapshot> findById(long tenantId);
    boolean isAccessible(long tenantId);
    Optional<String> findSetting(long tenantId, String key);
    boolean isFeatureEnabled(long tenantId, String featureKey);
}

public interface TenantContextResolver {
    long requireCurrentTenantId();
    Optional<Long> currentTenantId();
}
```

`TenantSnapshot` 是**不可变的只读快照**，只含标识与状态，
不含领域实体——满足 §4.2「模块之间只允许通过 Public API / Facade 通信」。

---

## 8. 接口与权限对照

| 接口 | 权限 |
|---|---|
| `POST /tenants` | `tenant:platform:create` |
| `GET /tenants`、`GET /tenants/{id}` | `tenant:view` |
| `PATCH /tenants/{id}` | `tenant:update` |
| `POST /tenants/{id}/disable`、`/enable` | `tenant:platform:disable` |
| `POST /tenants/{id}/archive` | `tenant:platform:archive` |
| `GET /tenants/{id}/settings` | `tenant:setting:view` |
| `PUT/DELETE /tenants/{id}/settings/{key}` | `tenant:setting:update` |
| `GET /tenants/{id}/features` | `tenant:feature:view` |
| `PUT /tenants/{id}/features/{key}` | `tenant:feature:update` |
| `GET /tenants/{id}/members` | `tenant:member:view` |
| `POST /tenants/{id}/members` | `tenant:member:invite` |
| `PATCH/DELETE /tenants/{id}/members/{userId}` | `tenant:member:manage` |
| `GET /tenants/current`、`/mine`、`POST /tenants/switch` | 仅需登录 |

---

## 9. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D15 | 错误码归属 | 本模块自定义 `TenantErrorCode` | 全部塞进 `Nexora_Core.ErrorCode` |
| D16 | 创建幂等语义 | 返回既有租户（200） | 直接返回 409 |
| D17 | 高危操作确认方式 | 请求体 `confirmed` 字段 | 独立确认令牌接口 |
| D18 | 成员类型是否支持自定义 | 固定三种 | 可配置 |
| D19 | 是否提供 `/settings/{key}/resolved` | 提供 | 由前端自行回退 |
