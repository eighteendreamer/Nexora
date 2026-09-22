# Nexora_Tenant 领域模型

> 依据：实施文档 §11、§4.1（一个模块必须拥有自己的领域边界）
> 状态：设计稿

---

## 1. 聚合划分

本模块划分为 **4 个聚合**。划分依据是「一致性边界」：能在一个事务内保证不变式的最小集合。

| 聚合根 | 标识 | 一致性边界内的不变式 |
|---|---|---|
| `Tenant` | tenantId | 编码唯一且不可变；状态流转合法；归档为终态 |
| `TenantMember` | (tenantId, userId) | 同一租户内用户不重复；租户至少保留一个 OWNER |
| `TenantSetting` | (tenantId, settingKey) | 同一租户内键唯一；值必须符合声明的类型 |
| `TenantFeature` | (tenantId, featureKey) | 同一租户内开关键唯一 |

> 为什么不把 Setting / Feature 放进 Tenant 聚合？
> 它们各自可独立高频变更（配置调优、灰度开关），放进同一聚合会造成
> 无谓的乐观锁冲突与加载开销。它们通过 `tenantId` 关联，属于「同一租户的多个聚合」。

---

## 2. 聚合：Tenant

### 2.1 属性

| 属性 | 类型 | 说明 | 可变 |
|---|---|---|---|
| id | `TenantId` | 租户主键 | 否 |
| code | `TenantCode` | 租户编码，全局唯一 | **否** |
| name | `TenantName` | 租户名称 | 是 |
| status | `TenantStatus` | 状态 | 经行为变更 |
| expiredAt | `Instant` | 到期时间，空表示不过期 | 是 |
| version | `long` | 乐观锁版本 | 框架维护 |
| createdAt / createdBy | `Instant` / `UserId` | 创建信息 | 否 |
| updatedAt / updatedBy | `Instant` / `UserId` | 最后修改信息 | 是 |

### 2.2 行为（充血模型）

```java
public class Tenant {
    void rename(TenantName newName);
    void activate();                    // DISABLED -> ACTIVE
    void disable(DisableReason reason); // ACTIVE  -> DISABLED
    void archive(ArchiveReason reason); // ACTIVE|DISABLED -> ARCHIVED
    void renew(Instant newExpiredAt);
    boolean isAccessible();             // ACTIVE 且未过期
}
```

**设计原则**：状态字段不对外暴露 setter。所有状态变更必须经过行为方法，
由聚合自身校验流转合法性。这是「同一规则、状态机只能有一个可信实现」的落地。

### 2.3 状态机

```
                    create()
                       │
                       ▼
                 ┌───────────┐
        enable() │   ACTIVE  │ disable()
      ┌──────────┤           ├──────────┐
      │          └─────┬─────┘          │
      │                │                ▼
      │                │          ┌───────────┐
      │                │          │ DISABLED  │
      │                │          └─────┬─────┘
      │                │    archive()   │
      │                │                │
      └────────────────┴────────┬───────┘
                                ▼
                          ┌───────────┐
                          │ ARCHIVED  │  终态，不可再流转
                          └───────────┘
```

合法流转表：

| 当前状态 | 允许的操作 | 目标状态 |
|---|---|---|
| ACTIVE | disable | DISABLED |
| ACTIVE | archive | ARCHIVED |
| DISABLED | enable | ACTIVE |
| DISABLED | archive | ARCHIVED |
| ARCHIVED | — | 拒绝所有变更，抛 `TENANT_ARCHIVED` |

非法流转一律抛出 `NexoraException`，错误信息须包含「当前状态 + 请求操作」。

### 2.4 过期语义

`expiredAt` 不改变 `status`，是**正交维度**：

- `status = ACTIVE` 且已过期 → `isAccessible()` 返回 `false`，访问时返回 `TENANT_EXPIRED`
- 过期不自动转 `DISABLED`（避免定时任务与状态机耦合），由显式操作或计费模块驱动

---

## 3. 聚合：TenantMember

### 3.1 属性

| 属性 | 类型 | 说明 |
|---|---|---|
| id | `TenantMemberId` | 主键 |
| tenantId | `TenantId` | 所属租户 |
| userId | `UserId` | 用户标识（来自 M03 IAM，仅存 ID，不建外键） |
| memberType | `MemberType` | OWNER / ADMIN / MEMBER |
| status | `MemberStatus` | ACTIVE / REMOVED |
| joinedAt | `Instant` | 加入时间 |

### 3.2 成员类型

| 类型 | 含义 | 权限来源 |
|---|---|---|
| `OWNER` | 租户所有者，创建时自动产生 | 全部租户级权限 |
| `ADMIN` | 租户管理员 | 除转让所有权外的租户级权限 |
| `MEMBER` | 普通成员 | 由 M03 IAM 的角色决定 |

> **「权限来源」一列的实现口径（`docs/OPEN-DECISIONS.md` O-20 修复时澄清）**：
> `TenantMember` 只承载**成员治理**（成员类型、状态，以及「至少一个 OWNER」不变式），
> **不参与权限判定**。`EffectivePermissionResolver` 也**刻意不读** `TenantMember`——
> 权限的唯一来源是 M03 IAM 的 `UserRole` / `Role` / `RolePermission`。
> 上表「权限来源」的落地方式是：租户创建时发布 `TenantCreatedEvent(ownerUserId)`，
> M03 订阅后为该用户分配内置角色 `TENANT_OWNER`（其默认权限点覆盖各租户级前缀）。
> 这条链一旦断开，「OWNER 自动获得全部租户级权限」就是空的（正是 O-20）。

### 3.3 不变式

1. 同一 `(tenantId, userId)` 只能有一条 `ACTIVE` 记录
2. 任何时刻租户必须**至少有一个 `ACTIVE` 的 OWNER**
3. 移除最后一个 OWNER 必须被拒绝（`TENANT_LAST_OWNER`）
4. 移除成员为软删除（`status = REMOVED`），保留历史

> 不变式 2、3 的校验需要跨多条记录，由领域服务 `TenantOwnershipPolicy` 承担，
> 而非放在单个聚合内——这是领域服务的正当用途。

---

## 4. 聚合：TenantSetting

### 4.1 属性

| 属性 | 类型 | 说明 |
|---|---|---|
| id | `TenantSettingId` | 主键 |
| tenantId | `TenantId` | 所属租户 |
| key | `SettingKey` | 配置键 |
| value | `SettingValue` | 配置值（按类型解析） |
| valueType | `SettingValueType` | STRING / NUMBER / BOOLEAN / JSON |
| updatedAt / updatedBy | `Instant` / `UserId` | 修改信息 |

### 4.2 配置键命名

采用**点分命名空间**，与本模块的职责对齐：

```
tenant.profile.timezone          # 租户默认时区
tenant.profile.locale            # 默认语言
tenant.security.session.timeout  # 会话超时
tenant.security.password.policy  # 密码策略
tenant.notification.sender       # 通知发件人
```

### 4.3 与全局配置的关系

依据 AGENTS.md「只要配置会影响租户业务行为，就必须支持按租户维度生效」：

- 本表是**租户维度的覆盖层**
- 读取顺序：租户配置 → 平台默认值 → 代码默认值
- 平台默认值由 M04 System 管理，本模块只负责租户层

---

## 5. 聚合：TenantFeature

### 5.1 属性

| 属性 | 类型 | 说明 |
|---|---|---|
| id | `TenantFeatureId` | 主键 |
| tenantId | `TenantId` | 所属租户 |
| featureKey | `FeatureKey` | 开关标识 |
| enabled | `boolean` | 是否启用 |
| config | `FeatureConfig` | 开关附加配置（JSON，可空） |
| updatedAt / updatedBy | `Instant` / `UserId` | 修改信息 |

### 5.2 与 `Nexora_Core.FeatureFlagService` 的关系

M00 已提供 `FeatureFlagService` 端口，其默认实现读配置文件。
本模块交付后，将以**数据库实现替换**该默认实现，解析顺序不变：

```
租户覆盖（tenant_feature） → 全局配置（nexora.features.global） → default-enabled
```

替换方式：本模块提供 `FeatureFlagService` 的新 Bean，
`Nexora_Core` 的默认实现标注 `@ConditionalOnMissingBean`，会自动让位。

---

## 6. 值对象

| 值对象 | 约束 | 校验时机 |
|---|---|---|
| `TenantCode` | `^[a-z][a-z0-9-]{2,31}$`，全局唯一，不可变 | 创建时 |
| `TenantName` | 去空白后 1–64 字符 | 创建/改名时 |
| `SettingKey` | `^[a-z][a-z0-9]*(\.[a-z][a-z0-9]*)+$`（至少一段点分） | 写入时 |
| `SettingValue` | 按 `valueType` 解析，解析失败即拒绝 | 写入时 |
| `FeatureKey` | `^[a-z][a-z0-9-]*$` | 写入时 |
| `TenantStatus` | 枚举 | — |
| `MemberType` / `MemberStatus` | 枚举 | — |

**设计原则**：值对象在构造时即完成校验，非法值无法被构造出来。
这样业务代码里不会出现「以为已经校验过」的假设。

---

## 7. 领域事件

| 事件 | 触发时机 | 关键载荷 |
|---|---|---|
| `TenantCreatedEvent` | 租户创建成功 | tenantId, code, name |
| `TenantActivatedEvent` | DISABLED → ACTIVE | tenantId |
| `TenantDisabledEvent` | ACTIVE → DISABLED | tenantId, reason |
| `TenantArchivedEvent` | → ARCHIVED | tenantId, reason |
| `TenantRenamedEvent` | 名称变更 | tenantId, oldName, newName |
| `TenantSettingChangedEvent` | 配置写入/删除 | tenantId, key, oldValue, newValue |
| `TenantFeatureChangedEvent` | 开关变更 | tenantId, featureKey, enabled |
| `TenantMemberAddedEvent` | 成员加入 | tenantId, userId, memberType |
| `TenantMemberRemovedEvent` | 成员移除 | tenantId, userId |

事件载荷只包含**标识与必要标量**，不携带实体对象——避免订阅方依赖本模块内部模型。

---

## 8. 仓储接口（领域层定义，不含实现）

```java
public interface TenantRepository {
    Tenant save(Tenant tenant);
    Optional<Tenant> findById(TenantId id);
    Optional<Tenant> findByCode(TenantCode code);
    boolean existsByCode(TenantCode code);
    Page<Tenant> page(TenantQuery query);
}

public interface TenantMemberRepository {
    TenantMember save(TenantMember member);
    Optional<TenantMember> findByTenantAndUser(TenantId tenantId, UserId userId);
    List<TenantMember> findActiveByTenant(TenantId tenantId);
    long countActiveOwners(TenantId tenantId);
}

public interface TenantSettingRepository { ... }
public interface TenantFeatureRepository { ... }
```

仓储接口定义在 `domain/repository`，实现放在 `adapter/output/persistence`——
这是依赖倒置，保证领域层不依赖 MyBatis-Flex。

---

## 9. 领域服务

| 服务 | 职责 | 为什么不能放在聚合内 |
|---|---|---|
| `TenantCodeUniquenessPolicy` | 校验编码全局唯一 | 需要查询仓储，跨聚合 |
| `TenantOwnershipPolicy` | 保证至少一个 OWNER | 需要统计多条成员记录 |
| `TenantStatusTransitionPolicy` | 状态流转校验 | 纯函数，可独立测试 |

---

## 10. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D6 | 聚合粒度 | Tenant / Member / Setting / Feature 四聚合 | 合并为单一 Tenant 聚合 |
| D7 | 成员软删除 | 保留记录，`status = REMOVED` | 物理删除 |
| D8 | 过期是否自动转 DISABLED | 否，正交维度 | 是，定时任务驱动 |
| D9 | 配置值类型 | 显式声明 `valueType` | 只存字符串，由消费方自行解析 |
