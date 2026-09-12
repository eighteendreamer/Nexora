# Nexora_Organization 参考项目

> 依据：实施文档 §53（开源项目参考规则）、§54（主要开源参考项目）、§12（M02 参考）
> 状态：设计稿

---

## 总则（§53）

参考项目**只用于**：产品交互、领域建模、数据结构、API 思路、架构思路、状态机、UI 信息架构。
**禁止无授权复制代码。** 本模块所有实现均为自研。

---

## 参考项目 1：Keycloak

```
项目：      Keycloak
模块：      Nexora_Organization（M02）
参考项目：  Keycloak
GitHub：    https://github.com/keycloak/keycloak
License：   Apache-2.0（已通过 GitHub API 查证）
```

### 参考

| 维度 | 参考内容 |
|---|---|
| Domain | **Organization 概念的引入**：Keycloak 在 Realm（租户）之下引入 Organization，用于表达「一个客户内部的多法人/多组织实体」。这验证了本模块「一租户多企业」的建模方向 |
| Domain | **用户与组织成员的分离**：Keycloak 的 User 是 Realm 级身份，Organization Membership 是组织级关系。与本模块「账号租户级、员工企业级」的划分一致 |
| Domain | Organization 的 **Domain 归属**：Keycloak 支持按邮箱域名自动归属组织，对「邀请加入企业」有直接借鉴价值 |
| Data Model | Organization → Members → Roles 的关系模型，验证了「关系表独立于实体表」的取舍 |
| API | Admin REST API 中 Organization 与 User 的资源组织方式 |
| UI | Admin Console 中组织成员管理的交互（列表 + 抽屉详情） |

### 不采用

1. **Keycloak 的 Realm-per-tenant 存储隔离**
   原因：M01 已确定共享库 + `tenant_id` 行级隔离（见 Nexora_Tenant 设计文档）。
   本模块沿用同一模型，不引入第二套隔离机制。

2. **身份协议相关能力**（OIDC / SAML / Identity Brokering / User Federation）
   原因：这些属于 M03 IAM 的范畴，且本项目第一阶段不做外部身份联邦。

3. **Organization 与 IdP 的绑定**
   原因：Keycloak 的 Organization 可绑定身份提供商实现 SSO。本项目第一阶段
   只做本地账号，不引入外部 IdP。

4. **任何 Java 代码**
   原因：§53 禁止无授权复制；且 Keycloak 基于 Quarkus，技术栈不兼容。

---

## 参考项目 2：Spring Modulith

```
项目：      Spring Modulith
模块：      Nexora_Organization（M02）
参考项目：  Spring Modulith
GitHub：    https://github.com/spring-projects/spring-modulith
License：   Apache-2.0（已通过 GitHub API 查证）
```

### 参考

| 维度 | 参考内容 |
|---|---|
| Architecture | 模块边界表达与验证（`@ApplicationModule` + `ApplicationModules.verify()`） |
| Workflow | `@ApplicationModuleListener` 事务提交后投递事件 |
| Workflow | 事件外部化能力，为未来拆分服务预留平滑路径 |

M01 已接入并验证，本模块沿用同一套机制，不重复设计。

### 不采用

1. **事件发布登记表（第一阶段）**：理由同 M01，所有订阅方都在同一进程内。

---

## 参考项目 3：Apache Syncope / 通用 HR 组织结构模型

```
项目：      Apache Syncope（仅参考领域概念，未采用其代码或依赖）
模块：      Nexora_Organization（M02）
GitHub：    https://github.com/apache/syncope
License：   Apache-2.0（已通过 GitHub API 与仓库 LICENSE 文件双重查证）
```

### 参考

| 维度 | 参考内容 |
|---|---|
| Domain | **组织树与用户的关系建模**：Syncope 将组织单元（OrgUnit）建为树，用户通过成员关系挂载。与本模块 department 树 + employee_department 的设计同构 |
| Domain | **组织单元与用户的分层**：验证了「树结构用物化路径 / 嵌套集加速读取」的必要性 |

### 不采用

1. **嵌套集（Nested Set）模型**
   原因：嵌套集读取极快但**写入代价高**——插入一个节点需要更新大量左右值。
   本模块的组织结构调整虽不频繁但确实会发生（组织架构调整），
   且部门数量级为百级而非百万级。物化路径在读写之间更平衡。

2. **Syncope 的完整同步引擎**
   原因：本项目第一阶段不需要与外部目录（LDAP / AD）同步。

3. **任何代码**
   原因：§53 禁止无授权复制。

---

## License Review 结论

| 项目 | License | 类型 | 是否可参考 | 是否可复制代码 |
|---|---|---|---|---|
| Keycloak | Apache-2.0 | 宽松 | 是 | 否（§53 禁止） |
| Spring Modulith | Apache-2.0 | 宽松 | 是 | 否（§53 禁止） |
| Apache Syncope | Apache-2.0 | 宽松 | 是 | 否（§53 禁止） |

**全部为 Apache-2.0 宽松许可**，不存在 AGPL / GPL 传染性风险。

> 对比说明：§54 中列出的 Plane、Spug、ToolJet 为 AGPL-3.0，1Panel 为 GPL-3.0。
> 本模块**未参考**这些项目，因此不涉及传染性许可的隔离问题。

---

## 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D41 | 是否参考 Keycloak 的域名自动归属 | 参考思路，第一阶段不做 | 直接实现 |
| D42 | 部门树存储模型 | 物化路径 | 嵌套集 / 仅邻接表 |
| D43 | 是否引入外部目录同步 | 不引入 | LDAP/AD 同步 |
