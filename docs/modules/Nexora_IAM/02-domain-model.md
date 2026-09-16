# Nexora_IAM 领域模型

> 依据：实施文档 §13（M03 IAM 权限模型）、§4.1（一个模块必须拥有自己的领域边界）
> 状态：设计稿

---

## 1. 聚合划分

本模块划分为 **8 个聚合**。

| 聚合根 | 标识 | 一致性边界内的不变式 |
|---|---|---|
| `User` | userId | 登录名在租户内唯一；状态流转合法；密码必须散列存储 |
| `Role` | roleId | 角色编码在租户内唯一；继承关系不得成环；作用域决定可授予范围 |
| `Permission` | permissionCode | 编码全局唯一；平台级元数据，不可被租户改写 |
| `Menu` | menuId | 编码全局唯一；树形结构；平台级元数据 |
| `UserRole` | (userId, roleId, scopeId) | 同一三元组不重复；作用域必须与角色作用域匹配 |
| `RolePermission` | (roleId, permissionCode) | 同一对不重复；权限点必须已注册 |
| `RoleMenu` | (roleId, menuId) | 同一对不重复 |
| `RoleInheritance` | (childRoleId, parentRoleId) | 不得成环；子角色作用域不得高于父角色 |

> **关系表单独成聚合**的理由与 M02 相同：一个用户可能被授予多个角色、
> 一个角色可能挂很多权限点，若塞进 `User` / `Role` 聚合，
> 每次调整一条关系都要加载并锁住整个聚合，在批量授权场景下冲突严重。

---

## 2. 聚合：User（用户账号）

### 2.1 属性

| 属性 | 类型 | 说明 |
|---|---|---|
| id | `UserId` | 主键 |
| tenantId | `TenantId` | 所属租户，**账号是租户级的** |
| username | `Username` | 登录名，租户内唯一 |
| displayName | `DisplayName` | 显示名 |
| passwordHash | `PasswordHash` | 密码散列（含算法与盐） |
| email | `Email` | 邮箱，可空 |
| phone | `Phone` | 手机号，可空 |
| status | `UserStatus` | ACTIVE / DISABLED / LOCKED |
| failedAttempts | `int` | 连续登录失败次数 |
| lockedUntil | `Instant` | 锁定到期时间，可空 |
| lastLoginAt | `Instant` | 最近登录时间，可空 |
| version | `long` | 乐观锁 |
| 审计字段 | — | createdAt / createdBy / updatedAt / updatedBy |

### 2.2 状态机

```
              disable()                 enable()
  ACTIVE ─────────────────► DISABLED ─────────────► ACTIVE
     │  ▲
     │  │ unlock() / 锁定到期自动解除
lock()│  │
     ▼  │
   LOCKED
```

| 当前状态 | 允许操作 | 目标状态 |
|---|---|---|
| ACTIVE | 禁用 | DISABLED |
| ACTIVE | 锁定（连续登录失败） | LOCKED |
| DISABLED | 启用 | ACTIVE |
| LOCKED | 解锁（管理员手动或到期） | ACTIVE |
| DISABLED | 锁定 | 拒绝（已禁用无需锁定） |

**`LOCKED` 与 `DISABLED` 的区别**：`LOCKED` 是**安全策略自动触发**（可自动解除），
`DISABLED` 是**管理动作**（需人工恢复）。两者语义不同，不能合并。

### 2.3 行为

```java
public class User {
    void changeDisplayName(DisplayName name, String operatorId);
    void updateContact(Email email, Phone phone, String operatorId);
    void changePassword(PasswordHash newHash, String operatorId);
    void disable(String reason, String operatorId);
    void enable(String operatorId);
    void recordLoginSuccess(Instant at);
    void recordLoginFailure(int maxAttempts, Duration lockDuration);
    void unlock(String operatorId);
    boolean canLogin();
    boolean isLocked();
}
```

### 2.4 登录判定

```java
boolean canLogin() {
    if (status == DISABLED) return false;
    if (status == LOCKED && lockedUntil != null && lockedUntil.isAfter(Instant.now())) return false;
    return true;
}
```

> 锁定到期后**自动解除**：不在数据库里跑定时任务，而是判定时比较时间。
> 这样避免「锁定到期了但没人解锁」的僵死状态。

### 2.5 密码

| 项 | 约定 |
|---|---|
| 存储 | 只存散列，**永不存明文**（AGENTS.md：Secrets 禁止明文进入代码、日志、审计） |
| 算法 | BCrypt（`PasswordHash` 内含算法标识与参数，便于将来升级） |
| 强度 | 长度 ≥ 12，且非纯数字 / 非纯字母 |
| 变更 | 重置他人密码为高危操作，需二次确认；用户自助改密需校验旧密码 |
| 日志 | 任何日志与审计**禁止输出密码或散列** |

---

## 3. 聚合：Role（角色）

### 3.1 属性

| 属性 | 类型 | 说明 |
|---|---|---|
| id | `RoleId` | 主键 |
| tenantId | `TenantId` | 所属租户；平台级角色为 `0`（平台保留） |
| code | `RoleCode` | 角色编码，租户内唯一 |
| name | `RoleName` | 角色名称 |
| scope | `RoleScope` | PLATFORM / TENANT / ORGANIZATION |
| description | `String` | 描述，可空 |
| builtIn | `boolean` | 内置角色不可删除 |
| status | `RoleStatus` | ACTIVE / DISABLED |
| version | `long` | 乐观锁 |
| 审计字段 | — | — |

### 3.2 作用域与内置角色

| 作用域 | 内置角色 | 可授予的权限点范围 |
|---|---|---|
| PLATFORM | `PLATFORM_ADMIN` | 全部权限点 |
| TENANT | `TENANT_OWNER` / `TENANT_ADMIN` / `TENANT_MEMBER` | 租户级与企业级权限点 |
| ORGANIZATION | `ORG_OWNER` / `ORG_ADMIN` / `ORG_MEMBER` | 企业级权限点 |

**内置角色 `builtIn = true`**：不可删除、不可改编码，但可调整其权限点（平台管理员可裁剪）。

### 3.3 行为与不变式

```java
public class Role {
    void rename(RoleName name, String operatorId);
    void changeDescription(String description, String operatorId);
    void disable(String reason, String operatorId);
    void enable(String operatorId);
    boolean isBuiltIn();
    boolean isPlatformScope();
}
```

**不变式**

1. `builtIn` 为真的角色不可删除、不可修改 `code` 与 `scope`
2. 角色被授予的权限点必须属于该角色的作用域允许范围（见 §3.2）
3. 角色被删除前必须无任何 `UserRole` 引用（由领域服务校验）

---

## 4. 聚合：Permission（权限点）

### 4.1 属性

| 属性 | 类型 | 说明 |
|---|---|---|
| code | `PermissionCode` | 主键，形如 `project:create` |
| resource | `String` | 资源，如 `project` |
| action | `String` | 动作，如 `create` |
| description | `String` | 说明 |
| highRisk | `boolean` | 是否高危权限（§15） |

### 4.2 平台级元数据（关键决策 D3）

`iam_permission` **不带 `tenant_id`**：权限点是**代码契约的一部分**，
由各业务模块声明、随发布更新，不由租户各自定义。

**权限点的注册**：各模块在自己的 `ModuleConfiguration` 或静态清单里声明所需权限点，
应用启动时汇总注册（未注册的权限点拒绝授予，见 §8 领域服务）。

**命名规范**（实施文档 §13，受控三级扩展）：

```text
资源:动作                      project:view / server:restart
资源:子资源:动作                organization:department:manage
```

---

## 5. 聚合：Menu（菜单）

### 5.1 属性

| 属性 | 类型 | 说明 |
|---|---|---|
| id | `MenuId` | 主键 |
| parentId | `MenuId` | 上级菜单，可空 |
| code | `MenuCode` | 编码，全局唯一 |
| name | `String` | 名称 |
| type | `MenuType` | DIRECTORY / MENU / BUTTON |
| path | `String` | 前端路由，可空 |
| permissionCode | `PermissionCode` | 关联权限点，可空（目录类无） |
| sortOrder | `int` | 同级排序 |

### 5.2 与权限的关系

菜单是**权限点的可视化载体**：

- `MENU` / `BUTTON` 类型必须有 `permissionCode`
- 用户能看到某菜单 ⟺ 其角色集合包含该菜单的 `permissionCode`

**本模块只管「谁能看见」，不管「长什么样」**——图标、排序展示、前端路由注册归 M04 System。

---

## 6. 聚合：UserRole（用户-角色分配）

| 属性 | 类型 | 说明 |
|---|---|---|
| id | — | 主键 |
| tenantId | `TenantId` | 归属 |
| userId | `UserId` | 用户 |
| roleId | `RoleId` | 角色 |
| scopeType | `RoleScope` | 作用域类型（冗余自角色，便于查询） |
| scopeId | `long` | 作用域标识：PLATFORM=0，TENANT=tenantId，ORGANIZATION=organizationId |
| dataScopeType | `DataScopeType` | 数据范围类型 |
| dataScopeValue | `String` | 数据范围参数（部门 id 列表 / 企业 id 列表），JSON |
| grantedAt | `Instant` | 授予时间 |
| grantedBy | `String` | 授予人 |

**不变式**

1. `(tenantId, userId, roleId, scopeId)` 唯一
2. `scopeType` 必须与 `role.scope` 一致
3. `ORGANIZATION` 作用域必须提供 `scopeId`（具体企业）
4. `dataScopeType` 与 `dataScopeValue` 必须匹配（如 `DEPARTMENT` 必须给出部门 id）

**为什么数据范围挂在 `UserRole` 而不是 `Role`**：同一个 `ORG_ADMIN` 角色，
A 企业的人可能只能看本部门，B 企业的人能看全企业——范围是**分配时的上下文**，
不是角色自身的属性。

---

## 7. 聚合：RolePermission / RoleMenu / RoleInheritance

### 7.1 RolePermission

| 属性 | 说明 |
|---|---|
| tenantId | 归属 |
| roleId | 角色 |
| permissionCode | 权限点 |

**不变式**：`(tenantId, roleId, permissionCode)` 唯一；权限点必须已注册。

### 7.2 RoleMenu

| 属性 | 说明 |
|---|---|
| tenantId | 归属 |
| roleId | 角色 |
| menuId | 菜单 |

### 7.3 RoleInheritance

| 属性 | 说明 |
|---|---|
| tenantId | 归属 |
| childRoleId | 子角色 |
| parentRoleId | 父角色 |

**不变式**

1. `(tenantId, childRoleId, parentRoleId)` 唯一
2. **不得成环**（`childRoleId == parentRoleId` 直接拒绝；间接成环由领域服务校验）
3. 子角色作用域不得高于父角色（`ORG_*` 不能继承 `PLATFORM_ADMIN`）

> 成环不会立即报错，而是让权限展开陷入死循环或静默返回错误集合——
> 与 M02 的部门树成环同类问题，必须显式防护。

---

## 8. 值对象

| 值对象 | 约束 |
|---|---|
| `Username` | `^[a-zA-Z][a-zA-Z0-9_.-]{3,31}$`，租户内唯一 |
| `DisplayName` | 去空白后 1–32 字符 |
| `PasswordHash` | 非空，且必须带算法标识前缀（如 `$2a$…`） |
| `Email` | 标准邮箱格式，可空 |
| `Phone` | 中国大陆手机号或带国际区号，可空 |
| `RoleCode` | `^[A-Z][A-Z0-9_]{1,31}$`（角色编码用大写下划线，与内置角色一致） |
| `RoleName` | 去空白后 1–32 字符 |
| `PermissionCode` | `^[a-z][a-z0-9-]*(:[a-z][a-z0-9-]*){1,2}$` |
| `MenuCode` | `^[a-z][a-z0-9-]*(:[a-z][a-z0-9-]*)*$` |
| 各 `*Status` / `*Scope` / `*Type` | 枚举 |

**设计原则**：值对象构造即校验，非法值无法被构造出来。

---

## 9. 枚举

| 枚举 | 取值 |
|---|---|
| `UserStatus` | ACTIVE / DISABLED / LOCKED |
| `RoleScope` | PLATFORM / TENANT / ORGANIZATION |
| `RoleStatus` | ACTIVE / DISABLED |
| `MenuType` | DIRECTORY / MENU / BUTTON |
| `DataScopeType` | ALL / ORGANIZATION / DEPARTMENT_AND_SUB / DEPARTMENT / SELF / CUSTOM |

---

## 10. 领域事件

| 事件 | 触发时机 | 关键载荷 |
|---|---|---|
| `UserCreatedEvent` | 账号创建 | tenantId, userId, username |
| `UserDisabledEvent` / `UserEnabledEvent` | 状态变更 | tenantId, userId, reason |
| `UserPasswordChangedEvent` | 改密/重置 | tenantId, userId, operatorId |
| `UserLoggedInEvent` | 登录成功 | tenantId, userId, username, occurredAt |
| `UserLoginFailedEvent` | 登录失败 | tenantId, username, reason |
| `UserLoggedOutEvent` | 登出 | tenantId, userId |
| `RoleCreatedEvent` / `RoleUpdatedEvent` / `RoleDeletedEvent` | 角色变更 | tenantId, roleId, code |
| `RoleAssignedEvent` / `RoleRevokedEvent` | 角色分配变更 | tenantId, userId, roleId, scopeId |
| `RolePermissionChangedEvent` | 角色权限点变更 | tenantId, roleId |
| `RoleInheritanceChangedEvent` | 继承关系变更 | tenantId, childRoleId, parentRoleId |
| `PermissionDeniedEvent` | 权限判定失败 | tenantId, userId, permission, occurredAt |
| `DataScopeChangedEvent` | 数据范围变更 | tenantId, userId, scopeId |

事件载荷只含标识与必要标量，**不含密码、散列、令牌**（§57：凭据类信息禁止进事件）。

---

## 11. 仓储接口

```java
public interface UserRepository {
    User save(User user);
    Optional<User> findById(long tenantId, long userId);
    Optional<User> findByUsername(long tenantId, Username username);
    boolean existsByUsername(long tenantId, Username username);
    PageSlice<User> page(long tenantId, UserStatus status, String keyword, int pageNumber, int pageSize);
}

public interface RoleRepository {
    Role save(Role role);
    Optional<Role> findById(long tenantId, long roleId);
    Optional<Role> findByCode(long tenantId, RoleCode code);
    boolean existsByCode(long tenantId, RoleCode code);
    List<Role> findAll(long tenantId, RoleScope scope);
    List<Role> findByIds(long tenantId, Collection<Long> roleIds);
}

public interface UserRoleRepository {
    UserRole save(UserRole userRole);
    List<UserRole> findByUser(long tenantId, long userId);
    List<UserRole> findByUserAndScope(long tenantId, long userId, RoleScope scope, long scopeId);
    boolean existsByUserAndRole(long tenantId, long userId, long roleId, long scopeId);
    long countByRole(long tenantId, long roleId);
    void delete(long tenantId, long id);
}

public interface RolePermissionRepository {
    void replace(long tenantId, long roleId, Collection<PermissionCode> permissions);
    List<PermissionCode> findByRole(long tenantId, long roleId);
    long countByPermission(String permissionCode);
}

public interface RoleInheritanceRepository {
    void save(long tenantId, long childRoleId, long parentRoleId);
    List<Long> findParents(long tenantId, long childRoleId);
    List<Long> findChildren(long tenantId, long parentRoleId);
    void delete(long tenantId, long childRoleId, long parentRoleId);
}

public interface PermissionRepository {
    Optional<Permission> findByCode(PermissionCode code);
    List<Permission> findAll();
    boolean existsByCode(PermissionCode code);
    void register(Collection<Permission> permissions);
}

public interface MenuRepository {
    Optional<Menu> findById(long menuId);
    List<Menu> findAll();
    List<Menu> findByCodes(Collection<MenuCode> codes);
}
```

**注意所有租户级仓储方法都带 `tenantId`**；平台级元数据（`Permission`、`Menu`）不带，
因为它们是代码契约（见 §4.2）。

---

## 12. 领域服务

| 服务 | 职责 | 为什么不能放在聚合内 |
|---|---|---|
| `RoleInheritancePolicy` | 校验继承不成环、作用域不越级 | 需要遍历继承图 |
| `PermissionGrantPolicy` | 未注册权限点不可授予；作用域越权不可授予 | 需要权限点注册表 |
| `LoginAttemptPolicy` | 连续失败计数与锁定判定 | 需要配置（阈值、锁定时长） |
| `PasswordPolicy` | 强度校验 | 需要配置 |
| `DataScopeResolver` | 展开角色的数据范围（含继承），产出快照 | 跨聚合，且需要部门子树 |
| `EffectivePermissionResolver` | 展开用户在某作用域下的有效权限集合 | 跨聚合（用户-角色-继承-权限） |

**`EffectivePermissionResolver` 是本模块最核心的读逻辑**：

```text
用户 → UserRole（按 scope 过滤）→ Role 集合
     → 递归展开继承（RoleInheritance）
     → RolePermission 并集
     → 有效权限集合
```

结果进 Redis 缓存，任何角色/权限/继承/分配变更时主动失效。

---

## 13. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D11 | 角色继承是否限制层数 | 不限制，禁止成环 | 限制 3 层 |
| D12 | 数据范围是否支持自定义表达式 | 第一阶段不支持（预留 CUSTOM） | 支持 |
| D13 | 密码散列算法 | BCrypt | PBKDF2 / Argon2 |
| D14 | 登录失败锁定阈值 | 5 次 / 锁 15 分钟 | 可配置 |
| D15 | 权限点是否支持通配符（`project:*`） | 不支持，必须显式 | 支持 |
| D16 | 内置角色权限是否可裁剪 | 可裁剪 | 不可改 |
| D17 | 菜单是否需要前端路由字段 | 需要（`path`） | 只存 code，路由归 M04 |
| D18 | 有效权限集合缓存位置 | Redis | 本地 Caffeine |
