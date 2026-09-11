# Nexora_Tenant 参考项目

> 依据：实施文档 §53（开源项目参考规则）、§54（主要开源参考项目）、§9（M01 参考）
> 状态：设计稿

---

## 总则（§53）

参考项目**只用于**：产品交互、领域建模、数据结构、API 思路、架构思路、状态机、UI 信息架构。

**禁止无授权复制代码。** 本模块所有实现均为自研，
参考项目的作用是「验证我们的设计是否漏了什么」，不是「拿来改改就用」。

---

## 参考项目 1：Keycloak

```
项目：      Keycloak
模块：      Nexora_Tenant（M01）
参考项目：  Keycloak
GitHub：    https://github.com/keycloak/keycloak
License：   Apache-2.0（已通过 GitHub API 查证）
```

### 参考

| 维度 | 参考内容 |
|---|---|
| Domain | **Realm 的隔离语义**：Keycloak 用 Realm 作为租户边界，所有配置（用户、角色、客户端、会话策略）都挂在 Realm 下。这验证了「租户级配置必须归属于租户自身」这一设计（AGENTS.md 配置与租户规则） |
| Domain | Realm 的**生命周期状态**：enabled / disabled，以及禁用后的行为边界 |
| Data Model | Realm 与 User 的关系模型——用户可属于多个 Realm，与我们的 `tenant_member` 多对多归属一致 |
| API | Admin REST API 的资源组织方式（`/admin/realms/{realm}/...`），与我们 `/api/v1/tenants/{id}/settings` 的层级结构同构 |
| Workflow | Realm 创建时的**默认配置初始化**流程（创建即带一套可用的默认值） |
| UI | 租户（Realm）切换器在管理台中的位置与交互 |

### 不采用

1. **Realm-per-tenant 的存储隔离**
   原因：Keycloak 的 Realm 在数据库中是逻辑隔离（同一个库、不同 `realm_id`），
   但它的缓存与会话按 Realm 完全独立分区。我们的第一阶段不引入这种复杂度，
   统一走 `TenantContext` + 行级隔离。

2. **完整的 Realm 配置项体系**
   原因：Keycloak 的 Realm Settings 有上百个配置项，其中大量是身份认证协议相关
   （OIDC / SAML / Kerberos）。我们只保留与租户业务行为相关的配置，
   协议级配置属于 `Nexora_IAM`（M03）。

3. **Admin Console 的 UI 信息架构**
   原因：Keycloak 的管理台是「单 Realm 视角」的深层树形导航。
   Nexora 是平台 + 租户双视角，直接照搬会让平台管理员在租户间跳转时迷路。

4. **任何 Java 代码**
   原因：§53 禁止无授权复制；且 Keycloak 基于 Quarkus，技术栈不兼容。

---

## 参考项目 2：Casbin

```
项目：      Casbin
模块：      Nexora_Tenant（M01）
参考项目：  Casbin
GitHub：    https://github.com/casbin/casbin
License：   Apache-2.0（已通过仓库 LICENSE 文件查证）
```

### 参考

| 维度 | 参考内容 |
|---|---|
| Domain | **权限模型的分层表达**：`Tenant → Organization → Role → Permission → Resource → Action → Data Scope`（§13）与 Casbin 的 `sub, dom, obj, act` 四元组是同构的，`dom`（domain）即我们的 `tenant_id` |
| Domain | **Data Scope 的表达方式**：如何在不改变权限点定义的前提下附加数据范围约束 |
| API | 权限判定的接口形态（`enforce(...)` 返回布尔），与 `PermissionChecker.hasPermission()` 一致 |
| Architecture | 策略存储与判定引擎分离——验证了我们「`Nexora_IAM` 实现判定、其它模块只依赖端口」的分工 |

### 不采用

1. **Casbin 作为权限引擎依赖**
   原因：引入 Casbin 会把权限模型固化到它的 `model.conf` 语法里，
   而 §13 的权限模型还包含「角色继承」「项目级权限」「服务器级权限」等
   超出 RBAC 的语义。自研判定逻辑更可控，也避免多一层需要学习的 DSL。

2. **Casbin 的 RBAC with Domains 直接套用**
   原因：我们的租户隔离不只是权限判定问题，还涉及数据过滤、缓存分区、后台任务归属。
   只在权限层做 domain 隔离，会漏掉这些面。

3. **任何代码**
   原因：§53 禁止无授权复制。

---

## 参考项目 3：Spring Modulith

```
项目：      Spring Modulith
模块：      Nexora_Tenant（M01）
参考项目：  Spring Modulith
GitHub：    https://github.com/spring-projects/spring-modulith
License：   Apache-2.0（已通过 GitHub API 查证）
```

### 参考

| 维度 | 参考内容 |
|---|---|
| Architecture | 模块边界表达方式：`@ApplicationModule` + `package-info.java` 声明模块与命名接口 |
| Architecture | 模块验证：`ApplicationModules.verify()` 检查依赖与循环 |
| Workflow | 领域事件机制：`@ApplicationModuleListener` 在事务提交后投递，订阅方解耦 |
| Workflow | 事件外部化：`@Externalized` 让事件在拆分服务后可平滑迁移到消息中间件 |
| Data Model | 事件发布登记表（event publication registry）的设计思路 |

### 不采用

1. **事件发布登记表（第一阶段）**
   原因：需要额外的表和清理任务，而当前所有订阅方都在同一进程内、
   事件丢失概率极低。等出现跨进程投递需求时再启用（见 `06-event-contract.md` D28）。

2. **模块文档生成（javadoc 聚合）**
   原因：M00 构建时已自动生成 `generated-spring-modulith/javadoc.json`，
   但当前没有消费方。待模块数量稳定后再接入文档站点。

---

## 参考项目 4：Spring Data / JPA 的聚合与仓储模式

```
项目：      Spring Data
模块：      Nexora_Tenant（M01）
参考项目：  Spring Data 文档中的聚合与仓储概念
GitHub：    https://github.com/spring-projects/spring-data-commons
License：   Apache-2.0
```

### 参考

| 维度 | 参考内容 |
|---|---|
| Domain | 聚合根（Aggregate Root）与仓储（Repository）的职责划分——仓储只对聚合根提供，非聚合根实体通过聚合访问 |
| Domain | 仓储接口定义在领域层、实现放在基础设施层的依赖倒置做法 |

### 不采用

1. **Spring Data JPA 作为持久层**
   原因：§2.1 已确认持久层为 **MyBatis-Flex**。这里只参考概念，不引入依赖。
   我们的仓储接口定义在 `domain/repository`，实现用 MyBatis-Flex 放在
   `adapter/output/persistence`，概念一致而技术栈不同。

---

## License Review 结论

| 项目 | License | 类型 | 是否可参考 | 是否可复制代码 |
|---|---|---|---|---|
| Keycloak | Apache-2.0 | 宽松 | 是 | 否（§53 禁止，且技术栈不兼容） |
| Casbin | Apache-2.0 | 宽松 | 是 | 否（§53 禁止） |
| Spring Modulith | Apache-2.0 | 宽松 | 是 | 否（§53 禁止） |
| Spring Data | Apache-2.0 | 宽松 | 是 | 否（§53 禁止） |

**全部为 Apache-2.0 宽松许可**，不存在 AGPL / GPL 传染性风险。

> 对比说明：§54 中列出的 Plane、Spug 为 AGPL-3.0，1Panel 为 GPL-3.0，ToolJet 社区版为 AGPL-3.0。
> 本模块**未参考**这些项目，因此不涉及传染性许可的隔离问题。
> 后续模块（如 M06 Project 参考 Plane）必须严格按 §53 执行：只参考产品与架构，不引入代码。

---

## 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D34 | 是否引入 Casbin 作为权限引擎 | 不引入，自研 | 引入 |
| D35 | 是否启用 Modulith 事件登记表 | 第一阶段不启用 | 启用 |
| D36 | 是否参考 Keycloak 的 Realm 配置体系 | 只取最小子集 | 完整对齐 |
