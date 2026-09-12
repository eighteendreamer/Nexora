# Nexora_Organization 领域模型

> 依据：实施文档 §12、§4.1（一个模块必须拥有自己的领域边界）
> 状态：设计稿

---

## 1. 聚合划分

本模块划分为 **7 个聚合**。

| 聚合根 | 标识 | 一致性边界内的不变式 |
|---|---|---|
| `Organization` | organizationId | 编码在租户内唯一；禁用后不可新增下级 |
| `Department` | departmentId | 编码在企业内唯一；父节点不能是自身或自身后代；`path` 与 `parent_id` 一致 |
| `Team` | teamId | 编码在企业内唯一 |
| `Position` | positionId | 编码在企业内唯一 |
| `Employee` | employeeId | 工号在租户内唯一；状态流转合法；离职后不可再变更部门 |
| `EmployeeDepartment` | (employeeId, departmentId) | 同一对关系不重复；主部门唯一 |
| `EmployeeTeam` | (employeeId, teamId) | 同一对关系不重复 |

> 关系表单独成聚合而非塞进 `Employee`：一名员工可能挂多个部门与团队，
> 若放进 `Employee` 聚合，每次调整一个部门归属都要加载并锁住整名员工，
> 在批量调岗场景下会产生大量无谓冲突。

---

## 2. 聚合：Organization（企业）

### 2.1 属性

| 属性 | 类型 | 说明 |
|---|---|---|
| id | `OrganizationId` | 主键 |
| tenantId | `TenantId` | 所属租户 |
| code | `OrganizationCode` | 企业编码，租户内唯一 |
| name | `OrganizationName` | 企业名称 |
| shortName | `OrganizationName` | 简称，可空 |
| logoUrl | `String` | Logo 对象地址（文件本体归 M19 Storage），可空 |
| industry | `String` | 行业，可空 |
| scale | `String` | 规模，可空 |
| status | `OrganizationStatus` | ACTIVE / DISABLED |
| version | `long` | 乐观锁 |
| 审计字段 | — | createdAt / createdBy / updatedAt / updatedBy |

### 2.2 行为

```java
public class Organization {
    void rename(OrganizationName name, OrganizationName shortName, String operatorId);
    void updateProfile(String logoUrl, String industry, String scale, String operatorId);
    void disable(String reason, String operatorId);
    void enable(String operatorId);
    boolean isActive();
}
```

### 2.3 状态机

```
ACTIVE ⇄ DISABLED
```

只有两个状态，且可双向流转。**不设终态**：企业停用是运营动作，
客户可能恢复使用，不应设计成不可逆。

**禁用后的约束**：不允许在该企业下新增部门、团队、员工；
已有数据仍可查询（便于数据导出与迁移）。

---

## 3. 聚合：Department（部门）

### 3.1 属性

| 属性 | 类型 | 说明 |
|---|---|---|
| id | `DepartmentId` | 主键 |
| tenantId | `TenantId` | 所属租户 |
| organizationId | `OrganizationId` | 所属企业 |
| parentId | `DepartmentId` | 上级部门，根部门为空 |
| path | `DepartmentPath` | 物化路径，形如 `/1/5/12/` |
| level | `int` | 层级，根为 1 |
| code | `DepartmentCode` | 部门编码，企业内唯一 |
| name | `DepartmentName` | 部门名称 |
| leaderEmployeeId | `EmployeeId` | 部门负责人，可空 |
| sortOrder | `int` | 同级排序 |
| status | `DepartmentStatus` | ACTIVE / DISABLED |
| version | `long` | 乐观锁 |
| 审计字段 | — | — |

### 3.2 行为与不变式

```java
public class Department {
    void rename(DepartmentName name, String operatorId);
    void changeLeader(EmployeeId leaderId, String operatorId);
    void changeSortOrder(int sortOrder, String operatorId);
    void moveTo(DepartmentId newParent, DepartmentPath newPath, int newLevel, String operatorId);
    void disable(String reason, String operatorId);
    boolean isRoot();
}
```

**不变式（由聚合自身保证）**

1. `parentId` 不能等于自身
2. `path` 必须以 `parent.path + parent.id + "/"` 开头
3. `level` 必须等于 `parent.level + 1`
4. 根部门的 `parentId` 为空且 `level = 1`，`path = "/{id}/"`

> 不变式 2、3 需要父节点信息，因此 `moveTo` 由**领域服务** `DepartmentTreeService`
> 计算好新的 `path` / `level` 后传入，聚合只负责校验与落值。

### 3.3 为什么把 `path` 放在聚合内

`path` 是**派生数据**，理论上可从 `parent_id` 递归算出。放进聚合的理由是：
它是读路径的性能关键，且必须与 `parent_id` 保持强一致——两者一旦不一致，
「查子树」会静默返回错误结果（不报错，只是少数据），这类问题极难发现。
把它纳入聚合由不变式强制，比事后写修复脚本可靠。

---

## 4. 聚合：Team（团队）

| 属性 | 类型 | 说明 |
|---|---|---|
| id | `TeamId` | 主键 |
| tenantId / organizationId | — | 归属 |
| code | `TeamCode` | 团队编码，企业内唯一 |
| name | `TeamName` | 团队名称 |
| description | `String` | 描述，可空 |
| status | `TeamStatus` | ACTIVE / DISABLED |
| 审计字段 | — | — |

**团队是扁平的，不构成树。** 理由：团队的本质是「为某个目标临时或长期聚在一起的人」，
层级化会与部门树职责重叠，反而让「这个人在哪个组织单元」变得含糊。
需要嵌套协作时用多个团队 + 项目（M06）表达。

---

## 5. 聚合：Position（岗位）

| 属性 | 类型 | 说明 |
|---|---|---|
| id | `PositionId` | 主键 |
| tenantId / organizationId | — | 归属 |
| code | `PositionCode` | 岗位编码，企业内唯一 |
| name | `PositionName` | 岗位名称 |
| level | `int` | 职级，可空 |
| description | `String` | 描述，可空 |
| status | `PositionStatus` | ACTIVE / DISABLED |
| 审计字段 | — | — |

**岗位与角色是两回事**：岗位是 HR 概念（「高级后端工程师」），
角色是权限概念（「项目管理员」）。前者归本模块，后者归 M03 IAM，
两者不建立强制映射——现实中同岗位的人权限常常不同。

---

## 6. 聚合：Employee（员工）

### 6.1 属性

| 属性 | 类型 | 说明 |
|---|---|---|
| id | `EmployeeId` | 主键 |
| tenantId / organizationId | — | 归属 |
| userId | `String` | 关联的账号标识，**可空**（档案可先于账号存在） |
| employeeNo | `EmployeeNo` | 工号，租户内唯一 |
| name | `EmployeeName` | 姓名 |
| email | `Email` | 邮箱，可空 |
| phone | `Phone` | 手机号，可空 |
| positionId | `PositionId` | 岗位，可空 |
| status | `EmployeeStatus` | PENDING / ACTIVE / RESIGNED / DISABLED |
| hiredAt | `LocalDate` | 入职日期 |
| resignedAt | `LocalDate` | 离职日期，状态为 RESIGNED 时必填 |
| 审计字段 | — | — |

### 6.2 状态机

```
             onboard()                resign()
  PENDING ──────────────► ACTIVE ──────────────► RESIGNED
                             │  ▲
                    disable()│  │enable()
                             ▼  │
                          DISABLED
```

| 当前状态 | 允许操作 | 目标状态 |
|---|---|---|
| PENDING | 入职 | ACTIVE |
| ACTIVE | 离职 | RESIGNED |
| ACTIVE | 禁用 | DISABLED |
| DISABLED | 启用 | ACTIVE |
| DISABLED | 离职 | RESIGNED |
| RESIGNED | — | 终态，拒绝所有变更 |

**`RESIGNED` 是终态**。员工回流应当新建档案（工号可复用或新建），
而不是把离职状态改回在职——否则「离职-复职-再离职」的历史会被覆盖，
无法追溯。

**`PENDING` 的用途**：邀请发出但对方尚未接受时，员工档案处于待入职状态。
这样 HR 可以提前录入信息，接受邀请后再转 `ACTIVE`。

### 6.3 行为

```java
public class Employee {
    void onboard(LocalDate hiredAt, String operatorId);
    void resign(LocalDate resignedAt, String reason, String operatorId);
    void disable(String reason, String operatorId);
    void enable(String operatorId);
    void updateProfile(EmployeeName name, Email email, Phone phone, String operatorId);
    void changePosition(PositionId positionId, String operatorId);
    void bindUser(String userId, String operatorId);
    boolean isActive();
}
```

### 6.4 离职后的约束

- 不可再变更部门 / 团队归属（关系表操作前需校验员工状态）
- 不可再变更岗位
- 档案本身可修改（联系方式等留档信息）
- 账号由 M03 IAM 通过事件停用

---

## 7. 聚合：EmployeeDepartment（员工-部门关系）

| 属性 | 类型 | 说明 |
|---|---|---|
| id | — | 主键 |
| tenantId | — | 归属 |
| employeeId | `EmployeeId` | 员工 |
| departmentId | `DepartmentId` | 部门 |
| isPrimary | `boolean` | 是否主部门 |
| joinedAt | `LocalDate` | 加入该部门的日期 |
| 审计字段 | — | — |

**不变式**

1. `(tenantId, employeeId, departmentId)` 唯一
2. **一名员工最多有一个主部门**（跨记录约束，由领域服务 `PrimaryDepartmentPolicy` 保证）
3. 员工与部门必须同属一个租户与企业（由应用层在加载时校验）

---

## 8. 聚合：EmployeeTeam（员工-团队关系）

| 属性 | 类型 | 说明 |
|---|---|---|
| id | — | 主键 |
| tenantId | — | 归属 |
| employeeId | `EmployeeId` | 员工 |
| teamId | `TeamId` | 团队 |
| teamRole | `String` | 团队内角色描述，可空 |
| joinedAt | `LocalDate` | 加入日期 |

**不变式**：`(tenantId, employeeId, teamId)` 唯一。团队角色是自由文本，
**不是权限角色**——权限仍归 M03。

---

## 9. 值对象

| 值对象 | 约束 |
|---|---|
| `OrganizationCode` | `^[a-z][a-z0-9-]{1,31}$` |
| `OrganizationName` | 去空白后 1–64 字符 |
| `DepartmentCode` | `^[A-Za-z0-9_-]{1,32}$`（部门编码允许大写，便于与 HR 系统对接） |
| `DepartmentName` | 去空白后 1–64 字符 |
| `DepartmentPath` | `^/(\d+/)+$`，必须以 `/` 开头结尾 |
| `TeamCode` / `PositionCode` | `^[A-Za-z0-9_-]{1,32}$` |
| `EmployeeNo` | `^[A-Za-z0-9_-]{1,32}$` |
| `EmployeeName` | 去空白后 1–32 字符 |
| `Email` | 标准邮箱格式，可空 |
| `Phone` | 中国大陆手机号或带国际区号，可空 |
| 各 `*Status` | 枚举 |

**设计原则**：值对象构造即校验，非法值无法被构造出来。

---

## 10. 领域事件

| 事件 | 触发时机 | 关键载荷 |
|---|---|---|
| `OrganizationCreatedEvent` | 企业创建（含租户创建时自动建） | organizationId, tenantId, code, name |
| `OrganizationUpdatedEvent` | 企业信息变更 | organizationId |
| `OrganizationDisabledEvent` / `EnabledEvent` | 状态变更 | organizationId, reason |
| `DepartmentCreatedEvent` | 部门创建 | departmentId, organizationId, parentId |
| `DepartmentMovedEvent` | 部门移动 | departmentId, oldParentId, newParentId |
| `DepartmentDisabledEvent` | 部门禁用 | departmentId, reason |
| `TeamCreatedEvent` / `TeamDisabledEvent` | 团队变更 | teamId |
| `PositionCreatedEvent` / `PositionDisabledEvent` | 岗位变更 | positionId |
| `EmployeeCreatedEvent` | 员工档案创建 | employeeId, employeeNo, status |
| `EmployeeOnboardedEvent` | 转为在职 | employeeId, hiredAt |
| `EmployeeResignedEvent` | 离职 | employeeId, resignedAt, reason |
| `EmployeeDisabledEvent` | 禁用 | employeeId, reason |
| `EmployeeDepartmentChangedEvent` | 部门归属变化 | employeeId, departmentId, action |
| `EmployeeTeamChangedEvent` | 团队归属变化 | employeeId, teamId, action |
| `InvitationSentEvent` | 发出邀请 | invitationId, employeeId, email |
| `InvitationAcceptedEvent` | 接受邀请 | invitationId, employeeId, userId |

事件载荷只含标识与必要标量，不含实体对象。

---

## 11. 仓储接口

```java
public interface OrganizationRepository {
    Organization save(Organization organization);
    Optional<Organization> findById(long tenantId, long organizationId);
    Optional<Organization> findByCode(long tenantId, OrganizationCode code);
    boolean existsByCode(long tenantId, OrganizationCode code);
    PageSlice<Organization> page(long tenantId, OrganizationStatus status, int pageNumber, int pageSize);
}

public interface DepartmentRepository {
    Department save(Department department);
    Optional<Department> findById(long tenantId, long organizationId, long departmentId);
    boolean existsByCode(long tenantId, long organizationId, DepartmentCode code);
    List<Department> findByOrganization(long tenantId, long organizationId);
    List<Department> findSubtree(long tenantId, long organizationId, DepartmentPath pathPrefix);
    List<Department> findChildren(long tenantId, long organizationId, Long parentId);
    long countByOrganization(long tenantId, long organizationId);
}

public interface EmployeeRepository {
    Employee save(Employee employee);
    Optional<Employee> findById(long tenantId, long organizationId, long employeeId);
    Optional<Employee> findByUserId(long tenantId, String userId);
    boolean existsByEmployeeNo(long tenantId, EmployeeNo employeeNo);
    PageSlice<Employee> page(long tenantId, long organizationId, EmployeeQuery query, int pageNumber, int pageSize);
}
```

**注意所有方法都带 `tenantId` 与 `organizationId`**——这是 §6 所述双层隔离的落地。

---

## 12. 领域服务

| 服务 | 职责 | 为什么不能放在聚合内 |
|---|---|---|
| `DepartmentTreeService` | 计算移动后的新 `path` / `level`，重建子树路径 | 需要访问整棵子树，跨聚合 |
| `DepartmentCyclePolicy` | 校验新父节点不是自身或自身后代 | 需要查询后代集合 |
| `EmployeeNoUniquenessPolicy` | 工号租户内唯一 | 需查询仓储 |
| `PrimaryDepartmentPolicy` | 保证一名员工只有一个主部门 | 需统计同一员工的其它关系记录 |
| `EmployeeStatusGuard` | 离职员工不可变更归属 | 跨聚合（员工状态 + 关系记录） |

---

## 13. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D10 | 团队是否层级化 | 扁平 | 支持父子团队 |
| D11 | 岗位与角色是否映射 | 不映射 | 岗位绑定默认角色 |
| D12 | 离职员工能否复用工号 | 不可复用（工号唯一约束保留） | 允许复用 |
| D13 | 员工是否可挂多岗位 | 否，单 `position_id` | 多岗位关联表 |
| D14 | 部门负责人是否必须是本部门员工 | 是，校验归属 | 不校验 |
| D15 | 主部门是否强制 | 不强制（可为空） | 必须有主部门 |
| D16 | 邀请记录是否独立聚合 | 是 | 并入 Employee |
