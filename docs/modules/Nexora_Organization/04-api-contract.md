# Nexora_Organization API 契约

> 依据：实施文档 §44（API 规范）、§45（API 返回规范）、§13（权限命名）
> 前缀：`/api/v1/organizations`
> 状态：设计稿

---

## 1. 通用约定

### 1.1 响应体（§45）

成功：

```json
{ "code": "SUCCESS", "message": "success", "data": {}, "traceId": "..." }
```

分页 `data`：

```json
{ "records": [], "page": 1, "pageSize": 20, "total": 100 }
```

### 1.2 通用规则

| 规则 | 说明 |
|---|---|
| DTO 与领域模型分离 | 请求/响应 DTO 定义在 `adapter/input/web/dto`，不暴露领域实体（§44） |
| 企业维度 | 除企业本身的接口外，**所有接口都挂在 `/organizations/{organizationId}` 下**，使双层隔离在 URL 上可见 |
| 校验 | 写接口使用 Jakarta Validation |
| 权限 | 每个接口声明所需权限，见 `05-permission-matrix.md` |
| 审计 | 写接口全部审计（27 处，由 `OrganizationAuditCoverageTest` 守门）；**高危**= 需二次确认的 4 个：`department.move` / `department.disable` / `organization.enable` / `organization.disable`（同一方法的两个动作） / `employee.resign`。⚠️ 原写「删除部门、批量停用员工」——**这两个接口不存在**（见下方端点清单），2026-10-21 按实测改写 |
| 布尔字段 | **一律用装箱类型 + `@NotNull`**，避免客户端漏传被静默当作 false（M01 教训） |
| TraceId | 响应头 `X-Trace-Id` 与响应体 `traceId` 一致 |

### 1.3 本模块错误码

| 错误码 | HTTP | 说明 |
|---|---|---|
| `ORGANIZATION_NOT_FOUND` | 404 | 企业不存在 |
| `ORGANIZATION_CODE_DUPLICATED` | 409 | 企业编码已存在 |
| `ORGANIZATION_DISABLED` | 409 | 企业已停用，不可新增下级 |
| `DEPARTMENT_NOT_FOUND` | 404 | 部门不存在 |
| `DEPARTMENT_CODE_DUPLICATED` | 409 | 部门编码已存在 |
| `DEPARTMENT_CYCLE` | 409 | 不能把部门移动到自身或自身后代之下 |
| `DEPARTMENT_HAS_CHILDREN` | 409 | 部门存在下级，需先处理 |
| `DEPARTMENT_NOT_EMPTY` | 409 | 部门下仍有员工 |
| `DEPARTMENT_LEADER_INVALID` | 400 | 部门负责人不是本部门员工 |
| `TEAM_NOT_FOUND` / `TEAM_CODE_DUPLICATED` | 404 / 409 | 团队 |
| `POSITION_NOT_FOUND` / `POSITION_CODE_DUPLICATED` | 404 / 409 | 岗位 |
| `EMPLOYEE_NOT_FOUND` | 404 | 员工不存在 |
| `EMPLOYEE_NO_DUPLICATED` | 409 | 工号已存在 |
| `EMPLOYEE_RESIGNED` | 409 | 员工已离职，不可变更归属 |
| `EMPLOYEE_ALREADY_BOUND` | 409 | 该员工已绑定账号 |
| `EMPLOYEE_NOT_ACTIVE` | 409 | 员工非在职状态 |
| `INVITATION_NOT_FOUND` | 404 | 邀请不存在 |
| `INVITATION_EXPIRED` | 409 | 邀请已过期 |
| `INVITATION_ALREADY_ACCEPTED` | 409 | 邀请已被接受 |

---

## 2. 企业

### 2.1 创建企业

```
POST /api/v1/organizations
```

请求：

```json
{ "code": "acme-hq", "name": "ACME 集团总部", "shortName": "总部", "industry": "互联网", "scale": "500-1000" }
```

响应 `201`：企业信息。

**幂等**：编码已存在且未停用时返回既有企业。

### 2.2 查询企业列表

```
GET /api/v1/organizations?status=ACTIVE&keyword=acme&page=1&pageSize=20
```

### 2.3 查询企业详情

```
GET /api/v1/organizations/{id}
```

响应附带统计：部门数、团队数、岗位数、在职员工数。

### 2.4 修改企业

```
PATCH /api/v1/organizations/{id}
```

请求（编码不可修改）：

```json
{ "name": "ACME 集团", "shortName": "集团", "logoUrl": "...", "industry": "...", "scale": "..." }
```

### 2.5 停用 / 启用企业（高危）

```
POST /api/v1/organizations/{id}/disable
POST /api/v1/organizations/{id}/enable
```

请求：`{ "reason": "业务调整", "confirmed": true }`

停用后该企业下不可新增部门、团队、员工；已有数据仍可查询。

---

## 3. 部门

### 3.1 查询部门树

```
GET /api/v1/organizations/{organizationId}/departments/tree
```

响应为嵌套结构（后端按 `path` 一次查出后组装，不让前端自己拼树）：

```json
[
  {
    "id": 1, "code": "tech", "name": "技术中心", "level": 1, "parentId": null,
    "leader": { "employeeId": 10, "name": "张三" },
    "children": [
      { "id": 2, "code": "backend", "name": "后端组", "level": 2, "parentId": 1, "children": [] }
    ]
  }
]
```

### 3.2 查询部门列表（扁平）

```
GET /api/v1/organizations/{organizationId}/departments?status=ACTIVE
```

### 3.3 创建部门

```
POST /api/v1/organizations/{organizationId}/departments
```

请求：

```json
{ "parentId": 1, "code": "backend", "name": "后端组", "leaderEmployeeId": 10, "sortOrder": 10 }
```

`parentId` 为空表示创建根部门。

### 3.4 修改部门

```
PATCH /api/v1/organizations/{organizationId}/departments/{departmentId}
```

请求：`{ "name": "后端开发组", "leaderEmployeeId": 10, "sortOrder": 20 }`

### 3.5 移动部门（高危）

```
POST /api/v1/organizations/{organizationId}/departments/{departmentId}/move
```

请求：

```json
{ "newParentId": 3, "reason": "组织架构调整", "confirmed": true }
```

**副作用**：整棵子树的 `path` 与 `level` 会被重建（事务内完成）。
不能把部门移动到自身或自身后代之下，否则部门树会成环、查子树会死循环。

### 3.6 停用部门（高危）

```
POST /api/v1/organizations/{organizationId}/departments/{departmentId}/disable
```

请求：`{ "reason": "部门撤销", "confirmed": true }`

若部门仍有下级或仍有在职员工，返回 `DEPARTMENT_HAS_CHILDREN` / `DEPARTMENT_NOT_EMPTY`，
**不自动级联**——如何处置由使用者决定。

---

## 4. 团队

```
GET    /api/v1/organizations/{organizationId}/teams
POST   /api/v1/organizations/{organizationId}/teams
GET    /api/v1/organizations/{organizationId}/teams/{teamId}
PATCH  /api/v1/organizations/{organizationId}/teams/{teamId}
POST   /api/v1/organizations/{organizationId}/teams/{teamId}/disable
```

创建请求：`{ "code": "infra", "name": "基础设施组", "description": "..." }`

---

## 5. 岗位

```
GET    /api/v1/organizations/{organizationId}/positions
POST   /api/v1/organizations/{organizationId}/positions
PATCH  /api/v1/organizations/{organizationId}/positions/{positionId}
POST   /api/v1/organizations/{organizationId}/positions/{positionId}/disable
```

创建请求：`{ "code": "p-backend-senior", "name": "高级后端工程师", "level": 5, "description": "..." }`

---

## 6. 员工

### 6.1 查询员工列表

```
GET /api/v1/organizations/{organizationId}/employees
    ?status=ACTIVE&departmentId=2&teamId=3&keyword=张&page=1&pageSize=20
```

### 6.2 查询员工详情

```
GET /api/v1/organizations/{organizationId}/employees/{employeeId}
```

响应包含所属部门列表（含主部门标记）、团队列表、岗位信息。

### 6.3 创建员工档案

```
POST /api/v1/organizations/{organizationId}/employees
```

请求：

```json
{ "employeeNo": "E1001", "name": "张三", "email": "zhangsan@acme.com", "phone": "13800000000", "positionId": 5 }
```

初始状态为 `PENDING`（待入职）。

### 6.4 入职 / 离职 / 禁用 / 启用

```
POST /api/v1/organizations/{organizationId}/employees/{employeeId}/onboard
POST /api/v1/organizations/{organizationId}/employees/{employeeId}/resign
POST /api/v1/organizations/{organizationId}/employees/{employeeId}/disable
POST /api/v1/organizations/{organizationId}/employees/{employeeId}/enable
```

离职请求：`{ "resignedAt": "2026-09-30", "reason": "个人原因" }`

> **`resignedAt` 与 `reason` 均必填**。离职是有历史意义的事件，
> 不记录原因与时间会让后续的离职率统计与合规追溯无从下手。

### 6.5 员工-部门关系

```
GET    /api/v1/organizations/{organizationId}/employees/{employeeId}/departments
POST   /api/v1/organizations/{organizationId}/employees/{employeeId}/departments
PUT    /api/v1/organizations/{organizationId}/employees/{employeeId}/departments/{departmentId}/primary
DELETE /api/v1/organizations/{organizationId}/employees/{employeeId}/departments/{departmentId}
```

添加请求：`{ "departmentId": 2, "isPrimary": true, "joinedAt": "2026-01-01" }`

把某部门设为主部门时，后端会自动清除该员工其它部门的主部门标记
（数据库有部分唯一索引兜底）。

### 6.6 员工-团队关系

```
GET    /api/v1/organizations/{organizationId}/employees/{employeeId}/teams
POST   /api/v1/organizations/{organizationId}/employees/{employeeId}/teams
DELETE /api/v1/organizations/{organizationId}/employees/{employeeId}/teams/{teamId}
```

添加请求：`{ "teamId": 3, "teamRole": "负责人", "joinedAt": "2026-01-01" }`

---

## 7. 邀请加入企业

### 7.1 发出邀请

```
POST /api/v1/organizations/{organizationId}/invitations
```

请求：

```json
{ "email": "lisi@acme.com", "employeeId": 20, "expiresInDays": 7 }
```

`employeeId` 可空——允许先邀请再补档案。
响应含邀请令牌与过期时间。**令牌只在此处返回一次**，不提供查询接口。

### 7.2 查询邀请列表

```
GET /api/v1/organizations/{organizationId}/invitations?status=PENDING
```

响应**不含令牌**，只有状态与邮箱。

### 7.3 撤销邀请

```
POST /api/v1/organizations/{organizationId}/invitations/{invitationId}/revoke
```

### 7.4 接受邀请

```
POST /api/v1/invitations/{token}/accept
```

**此接口不在 `/organizations` 前缀下**：接受邀请时用户尚未归属任何企业，
不应要求他先知道企业标识。由令牌本身确定企业。

**请求体：无**。

> ⚠️ **契约变更（2026-10-24，O-57）**：原先要求请求体 `{"userId": "..."}`，
> 现已**删除该字段**。绑定到哪个账号<strong>必须取自会话</strong>
> （`CurrentOperatorResolver.userId()`，平台唯一实现）—— 由调用方自报意味着
> 「持有令牌者即可把员工绑到<strong>任意</strong>账号（含他人账号）」，且**没有任何现象**。
> 本端点需要登录（不在 `PUBLIC_ENDPOINTS`），会话身份本来就是现成的；
> 未登录时返回 **401**（而不是拿 `"anonymous"` 去绑定）。

副作用：员工状态 `PENDING -> ACTIVE`，回填 `user_id`（**取当前登录账号**），
发布 `InvitationAcceptedEvent`。

---

## 8. 对外 Facade（非 HTTP）

供其它模块依赖，定义在 `com.nexora.organization.api`：

```java
public interface OrganizationQueryFacade {
    Optional<OrganizationSnapshot> findOrganization(long tenantId, long organizationId);
    Optional<EmployeeSnapshot> findEmployee(long tenantId, long employeeId);
    Optional<EmployeeSnapshot> findEmployeeByUserId(long tenantId, String userId);
    List<DepartmentSnapshot> listDepartments(long tenantId, long organizationId);
    List<DepartmentSnapshot> listSubtree(long tenantId, long organizationId, long departmentId);
    List<Long> listEmployeeIdsByDepartment(long tenantId, long departmentId);
    boolean isActiveEmployee(long tenantId, long employeeId);
}
```

`EmployeeSnapshot` / `DepartmentSnapshot` / `OrganizationSnapshot` 是**不可变只读快照**，
只含标识与必要标量，不含领域实体（§4.2）。

---

## 9. 接口与权限对照

| 接口 | 权限 |
|---|---|
| `GET /organizations`、`/organizations/{id}` | `organization:view` |
| `POST /organizations` | `organization:create` |
| `PATCH /organizations/{id}` | `organization:update` |
| `POST /organizations/{id}/disable`、`/enable` | `organization:disable` |
| `GET .../departments*` | `organization:department:view` |
| `POST/PATCH .../departments` | `organization:department:manage` |
| `POST .../departments/{id}/move`、`/disable` | `organization:department:manage`（高危，需二次确认） |
| `GET .../teams*` | `organization:team:view` |
| `POST/PATCH .../teams` | `organization:team:manage` |
| `GET .../positions*` | `organization:position:view` |
| `POST/PATCH .../positions` | `organization:position:manage` |
| `GET .../employees*` | `organization:employee:view` |
| `POST/PATCH .../employees` | `organization:employee:manage` |
| `POST .../employees/{id}/resign` | `organization:employee:offboard`（高危） |
| `POST .../invitations`、`/revoke` | `organization:invitation:manage` |
| `POST /invitations/{token}/accept` | 仅需登录 |

---

## 10. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D23 | 企业维度是否进 URL | 进（`/organizations/{organizationId}/...`） | 走请求头 `X-Organization-Id` |
| D24 | 部门树是否后端组装 | 后端组装嵌套结构 | 返回扁平列表由前端拼 |
| D25 | 停用部门是否级联 | 不级联，有下级则拒绝 | 级联停用子树 |
| D26 | 离职是否必填原因与时间 | 必填 | 选填 |
| D27 | 邀请令牌是否可再次查看 | 不可，仅创建时返回一次 | 可查询 |
| D28 | 接受邀请接口是否在企业前缀下 | 不在，走全局 `/invitations/{token}` | 在企业前缀下 |
