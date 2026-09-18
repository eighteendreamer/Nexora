# Nexora_Project 领域模型

> 依据：实施文档 §16（M06 Project）、§13（权限模型）、§4.2（模块通信）、§56（数据隔离）
> 状态：设计稿

---

## 1. 聚合划分

本模块有 **7 个聚合**，分成两组：一个「主体」，六个「挂在主体上的协作要素」。

| 聚合根 | 标识 | 性质 | 变更频率 |
|---|---|---|---|
| `Project` | `(tenantId, projectId)` | **主体**：生命周期（ACTIVE / ARCHIVED）+ 归属（租户 + 企业） | 低 |
| `ProjectMember` | `(tenantId, projectId, employeeId)` | **参与关系**：项目内角色 + 部门归属快照 | 中（加入/退出/调角色） |
| `ProjectCycle` | `(tenantId, projectId, cycleId)` | 时间盒：迭代 | 中 |
| `ProjectMilestone` | `(tenantId, projectId, milestoneId)` | 目标节点：里程碑 | 中 |
| `ProjectLabel` | `(tenantId, projectId, labelId)` | 分类维度：标签 | 低 |
| `ProjectView` | `(tenantId, projectId, viewId)` | 保存的视图定义 | 低 |
| `ProjectDocLink` | `(tenantId, projectId, linkId)` | 外部文档入口 | 低 |

```text
Project（主体，生命周期）
   │
   ├── ProjectMember      （谁在项目里、什么角色、哪个部门）
   ├── ProjectCycle       （时间盒）
   ├── ProjectMilestone   （目标节点）
   ├── ProjectLabel       （分类维度）
   ├── ProjectView        （保存的视图）
   └── ProjectDocLink     （外部文档入口）
```

### 1.1 为什么是 7 个独立聚合而不是「一个 Project 聚合装下全部」

| 理由 | 说明 |
|---|---|
| 变更频率与并发冲突面不同 | 改一个标签不该与「加成员」争同一把锁。若全部塞进 `Project` 聚合，任何一次成员变更都要整体加载并写回，成员多的项目会显著变慢 |
| 一致性边界不同 | 「项目至少一个负责人」是**强一致**（必须与成员变更同事务）；「标签的颜色」是**弱一致**（改错不影响任何判定）。把弱一致的要素放进强一致边界是浪费 |
| 但**同项目内的成员变更必须强一致** | 见 §3.4 的不变式：最后一个负责人的移除必须与成员表变更在同一事务里判定，因此 `ProjectMember` 的「负责人数量」校验必须**带锁**（`SELECT ... FOR UPDATE` 或唯一部分索引 + 重试） |

### 1.2 刻意**没有**的聚合

| 没有的聚合 | 为什么 |
|---|---|
| `ProjectRole` | 项目角色是**固定枚举**（`OWNER` / `MEMBER` / `VIEWER`），不是实体。理由见 `01-module-design.md` §4.7 |
| `ProjectStatus`（自定义状态） | M04 的 `sys_custom_status` 无 Facade、无取值存储（`01-module-design.md` §4.4.3）。第一阶段只做生命周期状态 |
| `ProjectStatistics` | 统计是**派生视图**，不落库。落库的计数会与真实数据漂移，而漂移的计数比没有计数更糟 |
| `ProjectTemplate` | §16 未要求；且模板会引入「项目初始化的默认成员/标签/迭代」这一整套语义 |

---

## 2. 聚合：`Project`

### 2.1 属性

| 属性 | 类型 | 可空 | 说明 |
|---|---|---|---|
| `id` | `long` | 否 | 主键 |
| `tenantId` | `long` | 否 | 租户标识（隔离第一维） |
| `organizationId` | `long` | 否 | **归属企业**（隔离第二维；`> 0`，不支持平台级项目） |
| `code` | `ProjectCode` | 否 | 项目编码（租户内唯一，如 `NEX`） |
| `name` | `ProjectName` | 否 | 项目名称 |
| `description` | `String` | 是 | 描述（≤ 2000） |
| `status` | `ProjectStatus` | 否 | `ACTIVE` / `ARCHIVED` |
| `leadEmployeeId` | `Long` | 是 | 项目负责人（员工标识），展示与通知用；可为空（历史数据/离职未转移） |
| `startDate` | `LocalDate` | 是 | 计划开始 |
| `targetDate` | `LocalDate` | 是 | 计划完成 |
| `archivedAt` | `Instant` | 是 | 归档时间（`status = ARCHIVED` 时必有） |
| `archivedBy` | `String` | 是 | 归档人 |
| `createdAt` / `createdBy` | `Instant` / `String` | 否 / 是 | 创建 |
| `updatedAt` / `updatedBy` | `Instant` / `String` | 否 / 是 | 更新 |
| `version` | `long` | 否 | 乐观锁版本（`01-module-design.md` §9） |

**刻意不在 `Project` 上的字段**：

| 字段 | 为什么不在 |
|---|---|
| `memberCount` / `cycleCount` | 派生计数。落库会与真实数据漂移（且需要跨聚合事务更新）。列表页需要时用子查询或二次聚合 |
| `progress` | 进度来自 M08 的任务完成情况。M06 不得依赖 M08（`01-module-design.md` §1）。里程碑的完成率由 `ProjectMilestone` 聚合计算 |
| `customFields` | 取值存在 M04 的 `sys_custom_field_value`（`entityType = "project"`）。M06 **不复制**（否则两套真相） |
| `organizationName` | 企业名在 M02。M06 只在列表 DTO 里**按需解析**并缓存（`01-module-design.md` §8） |

### 2.2 `ProjectCode` 值对象

```java
/**
 * 项目编码。
 *
 * <p>格式 {@code ^[A-Z][A-Z0-9]{1,9}$}：大写字母开头、2–10 位、只含大写字母与数字。
 * 这是给人用的稳定短标识（"NEX-128" 里的 NEX），会出现在工单号、分支名、提交信息里。
 *
 * <p><strong>为什么强制大写且不含分隔符</strong>：编码会被拼进外部系统
 * （Git 分支名、CI 变量名、Jira 风格的工单号）。允许小写或 `-` 会让
 * 「同一个项目在不同系统里写法不同」，而这类不一致不会报错，只会让人对不上号。
 */
public record ProjectCode(String value) { /* 构造即校验 */ }
```

| 规则 | 说明 |
|---|---|
| 格式 | `^[A-Z][A-Z0-9]{1,9}$` |
| 唯一性 | `(tenant_id, code)` 唯一（**租户内唯一**，不是全局——不同租户可以用同一个编码） |
| 大小写 | 存储前 `toUpperCase()` 归一；查重时也归一，避免 `nex` 与 `NEX` 并存 |
| 变更 | **不可变更**。编码一旦被外部系统引用，改名会断链。需要改时新建项目 |

### 2.3 `ProjectStatus` 值对象

```java
public enum ProjectStatus {
    /** 进行中：可读写。 */
    ACTIVE,
    /** 已归档：**内容只读**，成员/迭代/里程碑仍可查看；可恢复。 */
    ARCHIVED;
}
```

**为什么只有两态**（而 §16 的「项目状态」看起来像要多态）：

| 候选状态 | 为什么不做 |
|---|---|
| `PLANNED`（规划中） | 与 `ACTIVE` 的区别是「有没有开始」——这是一个**可以由 `startDate` 推导**的信息，不需要独立状态。多一个状态就多一组状态迁移要测 |
| `COMPLETED`（已完成） | 「完成」由里程碑与任务决定（在 M08），而不是项目自己的属性。用 `ARCHIVED` 表达「不再推进」更准确 |
| `SUSPENDED`（暂停） | 与 `ARCHIVED` 的区别是「会不会恢复」。第一阶段用 `ARCHIVED` + `unarchive` 覆盖 |
| 自定义状态 | 见 §1.2 |

### 2.4 不变式

1. `organizationId > 0`（不支持平台级项目，`01-module-design.md` §5）
2. `code` 格式合法且租户内唯一
3. `startDate <= targetDate`（两者都有值时）
4. `status = ARCHIVED` ⟺ `archivedAt != null`
5. `ARCHIVED` 状态下**不允许任何内容变更**（成员/迭代/里程碑/标签/视图/自定义字段全部拒绝 → `PROJECT_ARCHIVED`）
6. 更新必须带 `version`，不匹配则 `PROJECT_CONCURRENT_MODIFICATION`

### 2.5 状态机

```text
        create
          │
          ▼
      ┌────────┐   archive (高危, 二次确认)   ┌──────────┐
      │ ACTIVE │ ─────────────────────────────▶│ ARCHIVED │
      │        │ ◀───────────────────────────── │          │
      └────────┘        unarchive               └──────────┘
```

**归档是可逆的**（`01-module-design.md` §4.3）：误归档是常见操作，不可逆会把「误操作」
变成「必须找 DBA」。而恢复归档不会带来数据风险——它只是把只读改回可写。

**归档时不做任何数据变更**：不删成员、不关迭代、不冻结里程碑。
「归档时把进行中的迭代自动关闭」看起来贴心，但它会让「归档」这个动作带上**不可见的副作用**，
而恢复归档时无法还原（迭代已经关了，不知道原来哪个是进行中）。

---

## 3. 聚合：`ProjectMember`

### 3.1 属性

| 属性 | 类型 | 可空 | 说明 |
|---|---|---|---|
| `id` | `long` | 否 | 主键 |
| `tenantId` | `long` | 否 | 租户 |
| `projectId` | `long` | 否 | 所属项目 |
| `employeeId` | `long` | 否 | **员工标识**（成员身份锚定在员工上，见 §3.2） |
| `userId` | `String` | 是 | 关联账号标识（员工未建账号时为空；用于 `SELF` 数据范围与「我的项目」） |
| `role` | `ProjectRole` | 否 | 项目内角色 |
| `status` | `MemberStatus` | 否 | `ACTIVE` / `INACTIVE` |
| `departmentId` | `Long` | 是 | **加入时的主部门快照**（`SELF`/`DEPARTMENT` 数据范围依赖它） |
| `departmentPath` | `String` | 是 | **部门物化路径快照**（`DEPARTMENT_AND_SUB` 的前缀匹配依赖它） |
| `joinedAt` | `Instant` | 否 | 加入时间 |
| `leftAt` | `Instant` | 是 | 离开时间（`status = INACTIVE` 时必有） |
| `leftReason` | `String` | 是 | 离开原因（`RESIGNED` / `REMOVED` / `DISABLED`） |
| `createdAt` / `createdBy` | | 否 / 是 | 创建 |
| `updatedAt` / `updatedBy` | | 否 / 是 | 更新 |

### 3.2 为什么成员锚定在**员工**而不是账号

M02 的 `EmployeeResignedEvent` 载荷是 `employeeId`（不是 `userId`），且它的 Javadoc 明确写着
「M06 Project 回收项目成员」。若成员表只存 `userId`：

```text
员工离职 → EmployeeResignedEvent(employeeId = 88)
   → M06 需要把 employeeId 88 换成 userId 才能找到成员行
      → 调 M02 的 findEmployee(tenantId, 88) 取 userId
         → 但离职员工的账号可能已被 M03 停用、userId 可能已为空/变更
            → 找不到成员行 → **成员永远留在项目里**（静默失效）
```

**锚定 `employeeId` 就没有这个问题**：事件里的标识与成员表的主标识是同一个。

**代价**：`userId` 需要额外维护（员工建账号/换账号时要同步）。
**缓解**：`userId` 只在「按当前登录用户查我的项目」这一条路径上使用；
若为空，则回退为「按 `employeeId` 查」——而 `employeeId` 可以由 `OrganizationQueryFacade.findEmployeeByUserId(tenantId, userId)` 得到。

> **`user_id` 的类型不一致需要查证**：M02 的 `EmployeeSnapshot.userId` 是 `String`，
> 而 M03 的 `DataScopeSnapshot.selfUserId` 是 `Long`。本稿按「同一个标识空间」处理
> （都存为 `varchar` 字符串，比较时归一），但**这个假设必须由评审确认**——
> 若两者不是同一标识空间，SELF 数据范围会静默失效（查不到任何项目）。
> 记为决策 D21 与「~~需查证~~」项。**已查证（2026-09-18）：两者是同一标识空间（都是 IAM 用户主键）**——
> `core.employee.user_id varchar(64)` 存的就是 `iam_user.id`（`V200__organization_core_tables.sql:133,166-168`），
> M03 自己也把 `EmployeeSnapshot.userId` 当账号主键解析（`EmployeeResignedListener.java:73-80`）。
> 故「归一为字符串比较」的做法**成立**。见 `10-open-questions.md` Q2。

### 3.3 `ProjectRole` 值对象

```java
/**
 * 项目内角色。
 *
 * <p><strong>这不是 M03 的租户级角色</strong>，也不产生任何权限点
 * （见 {@code 01-module-design.md} §4.2）。它只表达「在这个项目里是谁」，
 * 其能力判定只有一处实现：{@code ProjectMembershipPolicy}。
 *
 * <p>同一用户在不同项目里的角色互相独立：项目 A 是负责人不代表项目 B 也是。
 */
public enum ProjectRole {
    /** 负责人：管理成员与设置、归档项目、管理迭代/里程碑/标签/视图。 */
    OWNER(3),
    /** 成员：查看全部内容、维护自己负责的内容与自定义字段取值。 */
    MEMBER(2),
    /** 观察者：只读。 */
    VIEWER(1);

    private final int level;

    /** 等级越高权限越大。用于「至少负责人级别」这类比较。 */
    public boolean atLeast(ProjectRole required) {
        return this.level >= required.level;
    }
}
```

**等级语义的用途**：`atLeast` 让「需要负责人」写成 `requireAtLeast(OWNER)`，
而不是散落各处的 `role == OWNER || role == MEMBER`。**等级比较只有一处实现**，
避免「某个动作忘了把 MEMBER 算进去」这类错误。

### 3.4 不变式

1. `(tenantId, projectId, employeeId)` 唯一（同一员工在同一项目只有一条记录，`INACTIVE` 也占位）
2. **同一项目至少一个 `status = ACTIVE` 且 `role = OWNER` 的成员**
3. `status = INACTIVE` ⟺ `leftAt != null`
4. `INACTIVE` 成员**不参与任何权限判定**（`ProjectMembershipPolicy` 一律视为非成员）
5. 项目 `ARCHIVED` 时不允许新增成员（`PROJECT_ARCHIVED`）
6. `departmentId` / `departmentPath` 由 M02 事件刷新，**不参与业务校验**（它们只用于数据范围过滤）

**不变式 2 的实现必须防并发**（`01-module-design.md` §1.1）：

```text
并发场景：两个请求同时移除仅有的两个负责人
   请求 A：查当前 OWNER 数 = 2 → 允许移除 B
   请求 B：查当前 OWNER 数 = 2 → 允许移除 A
   结果：0 个负责人（不变式被破坏，且不报错）

实现要求：判定与写入必须在**同一事务**内，且查询带行锁
   （SELECT ... FOR UPDATE 或对 project 行加锁）。
```

**为什么不做「最后一个负责人自动转移给创建者」**：那是**猜测意图**。
如果创建者已离职，就会把一个项目交给一个已离职的人——问题被隐藏而不是解决。
拒绝操作并让人明确指定新负责人，是正确的方向。

### 3.5 离职与禁用：两种不同的处理

| 事件 | 处理 | 为什么不同 |
|---|---|---|
| `EmployeeResignedEvent`（离职） | 成员置 `INACTIVE`，`leftReason = RESIGNED`，**释放负责人约束**（若他是最后一个负责人，需要告警而不是拒绝——离职是既成事实，无法「拒绝」） | 离职后该员工**不应再有任何访问权**。但项目不能因此变成无人负责，所以：置 `INACTIVE` + 发告警（通知租户管理员去指定新负责人） |
| `EmployeeDisabledEvent`（禁用） | **不改变成员身份**，只在读取时校验账号可用性 | 禁用是**临时**的（如停职调查）。禁用期间账号登录不了（M03 已处理），但成员身份应保留——否则恢复时会丢掉所有项目角色 |

> **离职时「最后一个负责人」的处理是本模块唯一一处「不变式被外部事件打破」的地方**：
> 用户操作不能破坏不变式（拒绝），但外部事件可以（离职不可拒绝）。
> 因此不变式 2 的准确表述是：**「不允许通过项目成员操作把负责人减到 0」**，
> 而不是「负责人数量恒 ≥ 1」。这个区别必须在实现与测试里体现（`09-test-plan.md` §2.4）。

### 3.6 成员数量上限

| 项 | 值 | 理由 |
|---|---|---|
| 单项目成员上限 | **500** | 项目是**协作单元**而不是组织单元。超过 500 人的「项目」实际是部门，应该用数据范围而不是成员关系来表达可见性。上限同时也是「成员关系过滤」这条查询路径的性能护栏 |
| 超限错误码 | `PROJECT_MEMBER_LIMIT_EXCEEDED`（400） | — |

> **上限值需评审确认**（~~**需查证**：实施文档未规定成员上限~~ → **已查证（2026-09-18）：实施文档全文无任何成员上限条款（全文搜索 `上限`/`容量`/`数据量`/`规模` 仅命中审计检索语境）→ 500 确为「本稿建议值」**，见 `10-open-questions.md` Q20）。
> 本稿取 500 的依据是「与一页 200 的成员列表上限同量级、且远超真实研发项目规模」。

---

## 4. 聚合：`ProjectCycle`（迭代）

### 4.1 属性与状态机

| 属性 | 类型 | 说明 |
|---|---|---|
| `id` / `tenantId` / `projectId` | `long` | 标识 |
| `name` | `String` | 迭代名（≤ 128） |
| `goal` | `String` | 迭代目标（≤ 2000） |
| `status` | `CycleStatus` | `PLANNED` / `ACTIVE` / `COMPLETED` |
| `startDate` / `endDate` | `LocalDate` | 时间盒（必填） |
| `closedAt` | `Instant` | 关闭时间 |
| 审计四字段 | | 同其它表 |

```text
PLANNED ──▶ ACTIVE ──▶ COMPLETED
   │           │
   └───────────┴──▶ (可回退到 PLANNED，仅当 ACTIVE 且未关闭)
```

### 4.2 不变式

1. `startDate <= endDate`
2. **同一项目同时只有一个 `ACTIVE` 迭代**（部分唯一索引 `WHERE status = 'ACTIVE'` 强制）
3. `COMPLETED` 是终态，不可回退
4. **迭代时间不要求不重叠**：真实团队会并行多个时间盒（如「冲刺」与「维护窗口」）。
   「重叠检查」是产品偏好而非领域规则，因此**不做强制**，只在界面上提示
5. 关闭迭代时**不自动搬运未完成的任务**（那属 M08，M06 不得依赖它）

> **不变式 2 用部分唯一索引而不是应用层检查**：应用层「先查后写」在并发下会漏
> （两个请求同时激活两个迭代）。库层唯一索引是唯一可靠的手段，
> 且它的失败会明确报 `PROJECT_CYCLE_STATE_INVALID`（而不是静默产生两个 ACTIVE 迭代）。

### 4.3 关闭迭代为什么不搬运未完成任务

「关闭迭代时把未完成任务挪到下一个迭代」是看板工具的常见功能，但它：

| 问题 | 说明 |
|---|---|
| 需要读 M08 的数据 | M06 不得依赖 M08（`01-module-design.md` §1） |
| 需要「哪个是下一个迭代」的猜测 | 若没有下一个迭代，任务去哪？若有两个候选，选哪个？ |
| 是**不可见的批量数据变更** | 一次点击改了上百条任务，用户很难察觉与回滚 |

**本稿的做法**：关闭迭代只改自己的状态，并在响应里返回「该迭代下还有 N 个未完成项」的提示
（N 由 M08 在**它自己的**关闭流程里统计，或由 M06 通过第二阶段的计数表读取）。

---

## 5. 聚合：`ProjectMilestone`（里程碑）

| 属性 | 类型 | 说明 |
|---|---|---|
| `id` / `tenantId` / `projectId` | `long` | 标识 |
| `name` | `String` | 名称（≤ 128） |
| `description` | `String` | 描述（≤ 2000） |
| `status` | `MilestoneStatus` | `OPEN` / `COMPLETED` |
| `targetDate` | `LocalDate` | 目标日期（可空） |
| `completedAt` | `Instant` | 完成时间 |
| `sortOrder` | `int` | 排序 |
| 审计四字段 | | |

**不变式**：

1. `status = COMPLETED` ⟺ `completedAt != null`
2. `COMPLETED` 可回退为 `OPEN`（**允许**）：里程碑常被「提前庆祝」后又发现没做完，
   禁止回退会让人不敢点完成
3. 里程碑**不携带进度百分比**：「进度」应由 M08 的任务完成度推导，或由人**手动**维护一个
   0–100 的整数。本稿选择**不提供进度字段**——手动进度会与真实情况脱节，
   而自动进度需要依赖 M08（`01-module-design.md` §4.6.4）

---

## 6. 聚合：`ProjectLabel`（标签）

| 属性 | 类型 | 说明 |
|---|---|---|
| `id` / `tenantId` / `projectId` | `long` | 标识 |
| `code` | `String` | 编码（`^[a-z][a-z0-9_-]{1,63}$`，项目内唯一） |
| `name` | `String` | 名称（≤ 64） |
| `color` | `String` | 颜色（`#RRGGBB` 或预定义色名，≤ 16） |
| `sortOrder` | `int` | 排序 |
| 审计四字段 | | |

**标签属于项目，不跨项目共享**：

| 方案 | 说明 |
|---|---|
| **A（本稿）**：`project_label` 带 `project_id`，项目内私有 | 与 Plane 的 Label 模型一致（Plane 的 Label 挂在 Project 下）；§16 的实体清单里**没有关联表**，说明标签本就是「项目的标签」 |
| B：租户级标签库 + `project_label_link` 关联表 | 可跨项目复用，但 §16 未列关联表，且引入「改一个标签影响多个项目」的隐性影响面 |

**代价**：跨项目统一标签（如「高优」）需要人工在各项目里各建一份。
**缓解**：这是**有意的**——「同一个标签名在不同项目里含义不同」是常态
（项目 A 的「紧急」是线上事故，项目 B 的「紧急」是客户投诉），强行共享会制造歧义。

> **M08 的标签与本模块的关系**：§18 的 Task 也有「标签」。M08 可以选择
> （a）复用本模块的 `project_label`（通过 `com.nexora.project.api`），
> 或（b）自建 Issue 标签。**这是 M08 的决策，不由 M06 决定**。
> M06 只保证 `ProjectLabelSnapshot` 可被外部读取。

---

## 7. 聚合：`ProjectView`（视图）

### 7.1 属性

| 属性 | 类型 | 说明 |
|---|---|---|
| `id` / `tenantId` / `projectId` | `long` | 标识 |
| `name` | `String` | 视图名（≤ 128） |
| `layout` | `ViewLayout` | `LIST` / `BOARD` / `CALENDAR` / `TIMELINE` / `TABLE` |
| `filter` | `ViewFilter` | 筛选条件（JSON 文本，**不解析**） |
| `groupBy` | `String` | 分组维度（如 `status` / `assignee` / `label`），≤ 64 |
| `sortSpec` | `String` | 排序规格（如 `priority:desc,updatedAt:desc`），≤ 256 |
| `shared` | `boolean` | 是否共享给项目成员（`false` = 仅创建者可见） |
| `ownerId` | `String` | 创建者标识 |
| 审计四字段 | | |

### 7.2 `ViewFilter` 为什么不解析

```java
/**
 * 视图筛选条件。
 *
 * <p>保持 JSON 文本形态，<strong>不在后端解析</strong>：筛选条件的字段来自
 * M08 的任务/缺陷模型，M06 解析它就等于依赖 M08 的字段语义
 * （{@code 01-module-design.md} §1）。
 *
 * <p>与 M04 的 {@code CustomFieldDefinitionSnapshot.options} 同一思路：
 * 「只负责存储与透传，解释规则是使用方的事」。
 */
public record ViewFilter(String json) { /* 只校验是合法 JSON 且长度受限 */ }
```

**代价与缓解**：

| 代价 | 缓解 |
|---|---|
| 后端无法对视图筛选条件做校验 | 只校验「是合法 JSON」+「长度 ≤ 4096」；语义校验由前端（它与后端共享 `types.ts`） |
| 后端无法按筛选条件检索视图 | 第一阶段不需要这个能力（视图是「保存的查询」，不是「查询的对象」） |

### 7.3 不变式

1. `shared = false` 的视图**只有 `ownerId` 能看到**（他人访问返回 404，不泄露存在性）
2. `shared = true` 的视图**项目内所有 `ACTIVE` 成员可见**，但只有 `ownerId` 或项目 `OWNER` 能改
3. `layout` 必须在枚举内
4. 单项目视图数量上限 **100**（防止视图列表本身变成需要分页的负担）

---

## 8. 聚合：`ProjectDocLink`（文档入口）

| 属性 | 类型 | 说明 |
|---|---|---|
| `id` / `tenantId` / `projectId` | `long` | 标识 |
| `title` | `String` | 链接标题（≤ 128） |
| `url` | `String` | 外部链接（`http` / `https`，≤ 1024） |
| `sortOrder` | `int` | 排序 |
| 审计四字段 | | |

**不变式**：

1. `url` 必须是 `http` / `https` 绝对 URL（拒绝 `javascript:` / `data:` —— **存储型 XSS 的常见入口**）
2. 单项目链接上限 **50**

> **`url` 的协议白名单是本模块唯一一处「输出到前端会形成可点击链接」的数据**，
> 因此它必须在**写入时**校验，而不是在渲染时（渲染时的转义是前端的责任，
> 但「存一个 `javascript:` URL」这件事本身就该被拒绝）。与 M04 的主题变量白名单同一思路：
> **把安全约定变成构造即校验**。

---

## 9. 领域服务

### 9.1 `ProjectMembershipPolicy`（**项目角色的唯一实现**）

```java
/**
 * 项目成员策略。
 *
 * <p><strong>这是项目角色语义的唯一实现处</strong>：任何「什么角色能做什么」的判定
 * 都必须经过本类，禁止在应用服务或控制器里写 {@code role == OWNER} 这类判断。
 * 理由：项目角色的能力定义会随版本演进（例如将来允许 MEMBER 归档），
 * 散落各处的判断会只改到一部分，而漏掉的那一处**不会报错**，
 * 只会表现为「某个入口忘了拦」。
 */
public class ProjectMembershipPolicy {

    /** 断言当前员工在项目内至少具备指定角色；非成员或角色不足时抛异常。 */
    void requireAtLeast(Project project, ProjectMember member, ProjectRole required);

    /** 断言「移除/降级后仍有负责人」——必须在事务内、带锁判定。 */
    void requireNotLastOwner(Project project, ProjectMember target, long activeOwnerCount);

    /** 判定角色变更是否合法（例如不允许把自己降级为 VIEWER 当自己是唯一负责人）。 */
    boolean canChangeRole(ProjectRole from, ProjectRole to);
}
```

| 方法 | 判定的动作 |
|---|---|
| `requireAtLeast(OWNER)` | 管理成员、改项目设置、归档、转移负责人、管理迭代/里程碑/标签/视图、维护文档链接 |
| `requireAtLeast(MEMBER)` | 更新自定义字段取值 |
| `requireAtLeast(VIEWER)` | 读取项目内容、读取成员、读取视图 |

> **「读」为什么也要过策略**：因为「是不是成员」这件事不能只看数据范围——
> 数据范围是**收窄**（决定能看见哪些项目），而「不是成员却能看到项目」在某些数据范围下是**允许**的
> （如 `ALL` 范围的租户管理员、`ORGANIZATION` 范围的企业管理者）。
> 因此 `VIEWER` 级别只是「读」，不额外要求成员身份——**判定的入口统一，但阈值可以是「无要求」**。

### 9.2 `ProjectVisibilityResolver`（数据范围 → 项目查询条件）

```java
/**
 * 项目可见性解析器：把 M03 的数据范围快照翻译成项目查询的附加条件。
 *
 * <p>这是「业务模块自行拼查询条件」的落地处（M03 明确不生成 SQL 条件，
 * 因为「哪些列是部门列」只有业务模块知道）。
 */
public class ProjectVisibilityResolver {

    /** 解析成值对象，供仓储拼条件。 */
    ProjectVisibility resolve(long tenantId, long userId, DataScopeSnapshot scope);
}
```

**`ProjectVisibility` 值对象**（让「拼条件」这件事可测试、可断言）：

```java
/**
 * 项目可见性条件。
 *
 * <p>用值对象而不是「拼一个 SQL 片段」：值对象可以被单元测试直接断言，
 * 而 SQL 片段只能靠集成测试。可见性判定的错误是**越权读取**，
 * 必须能在最快的测试层被发现。
 *
 * @param mode              可见性模式
 * @param organizationIds   企业标识列表（{@code ORGANIZATION} 模式使用）
 * @param departmentIds     部门标识列表（{@code DEPARTMENT} 模式使用）
 * @param departmentPaths   部门路径前缀列表（{@code DEPARTMENT_AND_SUB} 未展开时使用）
 * @param selfUserId        本人账号标识（{@code SELF} 模式使用）
 */
public record ProjectVisibility(
        VisibilityMode mode,
        List<Long> organizationIds,
        List<Long> departmentIds,
        List<String> departmentPaths,
        String selfUserId) { }

public enum VisibilityMode {
    /** 本租户全部项目。 */
    ALL,
    /** 按项目归属企业过滤。 */
    ORGANIZATION,
    /** 按成员所属部门过滤。 */
    DEPARTMENT,
    /** 按部门子树（路径前缀）过滤。 */
    DEPARTMENT_PATH,
    /** 按本人（成员或创建者）过滤。 */
    SELF;
}
```

**映射规则**（与 `01-module-design.md` §4.1.3 一一对应）：

| `DataScopeType` | `VisibilityMode` | 条件 |
|---|---|---|
| `ALL` | `ALL` | 无附加条件 |
| `ORGANIZATION`（`organizationIds` 非空） | `ORGANIZATION` | `project.organization_id IN (...)` |
| `ORGANIZATION`（`organizationIds` **为空**） | `ALL` | 见 `01-module-design.md` §5 与决策 D8（**需评审确认**） |
| `DEPARTMENT` | `DEPARTMENT` | `EXISTS (project_member WHERE department_id IN (...) AND status = 'ACTIVE')` |
| `DEPARTMENT_AND_SUB`（已展开） | `DEPARTMENT` | 同上（M03 已展开子树） |
| `DEPARTMENT_AND_SUB`（未展开，租户级分配） | `DEPARTMENT_PATH` | `EXISTS (project_member WHERE department_path LIKE ANY (prefixes) AND status = 'ACTIVE')` |
| `SELF` | `SELF` | `EXISTS (project_member WHERE user_id = :self) OR project.created_by = :self` |
| `CUSTOM` | — | **不支持** → `PROJECT_DATA_SCOPE_UNSUPPORTED`（403） |

**`SELF` 为什么包含 `created_by`**：创建者可能还没来得及把自己加成成员（或被误移除），
此时「我自己创建的项目看不见」是明显错误。包含 `created_by` 让创建者**始终**能看到自己的项目。

> **`created_by` 是字符串**（`varchar(64)`，与其它模块一致），而 `selfUserId` 是 `Long`。
> 比较时必须归一为字符串（`String.valueOf(selfUserId)`）。这个转换只在 `ProjectVisibilityResolver`
> 里做一次，不散落各处。

### 9.3 `ProjectLifecyclePolicy`（生命周期判定）

| 方法 | 语义 |
|---|---|
| `requireWritable(Project)` | `ARCHIVED` → `PROJECT_ARCHIVED`（409） |
| `canArchive(Project)` | 只有 `ACTIVE` 可归档 |
| `canUnarchive(Project)` | 只有 `ARCHIVED` 可恢复 |
| `requireVersionMatch(Project, long expectedVersion)` | 乐观锁校验 → `PROJECT_CONCURRENT_MODIFICATION` |

**「归档后只读」的检查必须放在领域服务而不是控制器**：控制器上的检查会被
「未来新增的写接口」遗漏，而领域服务的检查是**所有写路径的必经之路**。

### 9.4 `ProjectCustomFieldValidator`（自定义字段取值校验）

M04 明确声明「取值语义不由本模块校验」（`CustomFieldFacade` 的 Javadoc），因此 M06 必须自己校验。

| 校验项 | 规则 | 失败错误码 |
|---|---|---|
| 字段定义存在 | 取值的 `fieldId` 必须在 `CustomFieldFacade.definitions(tenantId, "project")` 里 | `PROJECT_CUSTOM_FIELD_UNKNOWN` |
| 定义已启用 | `enabled = true` 的字段才能写 | `PROJECT_CUSTOM_FIELD_DISABLED` |
| 必填 | `required = true` 且值为空 → 拒绝 | `PROJECT_CUSTOM_FIELD_REQUIRED_MISSING` |
| 类型 | 按 `fieldType` 校验（见下表） | `PROJECT_CUSTOM_FIELD_TYPE_MISMATCH` |
| 引用完整性 | `user` / `department` / `project` 类型的值必须是本租户的有效对象 | `PROJECT_CUSTOM_FIELD_REFERENCE_INVALID` |
| 敏感值形态 | `string` / `text` 类型的值不得匹配凭据形态（见 `01-module-design.md` §9） | `PROJECT_CUSTOM_FIELD_SENSITIVE_VALUE` |
| 长度 | 单个值 ≤ 4096（与 M04 的列定义一致） | `PROJECT_CUSTOM_FIELD_TYPE_MISMATCH` |

**按类型的校验规则**：

| `fieldType` | 校验 |
|---|---|
| `string` / `text` | 长度；敏感值形态检测 |
| `number` | 整数（`Long.parseLong`） |
| `decimal` | 十进制（`BigDecimal`），且符合 `validation` 的 `min` / `max`（若给出） |
| `boolean` | `true` / `false` |
| `date` | `yyyy-MM-dd` |
| `datetime` | ISO-8601 瞬时时间 |
| `select` | 值必须在 `options` 声明的取值集合内 |
| `multi_select` | 逗号分隔，每一项都在 `options` 内 |
| `user` | **M03 校验**：`IamQueryFacade.findUser(tenantId, userId)` 存在 |
| `department` | **M02 校验**：`OrganizationQueryFacade.listSubtree` 或 `findOrganization` 能定位 |
| `project` | **M06 自校验**：`ProjectRepository.findById(tenantId, projectId)` 存在且未归档 |
| `server` | **不支持**（M10 未交付）→ 拒绝并提示「该字段类型依赖尚未交付的模块」 |

> **`server` 类型必须显式拒绝而不是静默通过**：静默通过会让一个「指向服务器的字段」
> 存进任意数字，等 M10 交付后这些数据全是脏的。**拒绝会让人立刻发现，
> 静默通过只会在半年后被发现。**

### 9.5 `ProjectCodePolicy`（编码策略）

| 方法 | 语义 |
|---|---|
| `normalize(String raw)` | 去空格 + 转大写 |
| `validate(ProjectCode)` | 格式校验（值对象构造器已做） |
| `requireUnique(tenantId, code)` | 唯一性（**库层唯一索引兜底**，应用层检查只为给出友好错误码） |

**唯一性检查不能只靠应用层**：并发创建同名编码时，应用层「先查后插」会漏。
库层的 `uk_project_code` 是唯一可靠手段；应用层的检查只是为了让错误信息更友好
（「编码 NEX 已被占用」而不是「违反唯一约束」）。

---

## 10. 仓储接口

```java
/**
 * 项目仓储。
 *
 * <p>所有查询方法<strong>必须显式带 {@code tenantId}</strong>，不提供
 * 「不带租户查全部」的重载——否则调用方很容易写出跨租户查询，
 * 而这类越权不会报错，只会静默读到别人的数据。
 *
 * <p>列表查询额外要求 {@link ProjectVisibility}：可见性是项目查询的
 * <strong>必经条件</strong>，把它做成参数而不是「可选条件」，
 * 可以让「忘了带可见性」在编译期就失败。
 */
public interface ProjectRepository {

    Optional<Project> findById(long tenantId, long projectId);

    Optional<Project> findByCode(long tenantId, ProjectCode code);

    /** 按可见性 + 条件分页查询。visibility 不可缺省。 */
    List<Project> query(long tenantId, ProjectVisibility visibility, ProjectQuery query);

    long count(long tenantId, ProjectVisibility visibility, ProjectQuery query);

    /** 判定某项目是否在可见范围内（用于详情接口返回 404 而不是 403）。 */
    boolean isVisible(long tenantId, long projectId, ProjectVisibility visibility);

    Project save(Project project);

    /** 乐观锁更新：version 不匹配时返回 false。 */
    boolean update(Project project, long expectedVersion);

    boolean existsByCode(long tenantId, ProjectCode code, Long excludeProjectId);

    /** 统计某企业的项目数（供企业停用前的引用检查）。 */
    long countByOrganization(long tenantId, long organizationId, ProjectStatus status);
}

public interface ProjectMemberRepository {

    List<ProjectMember> findByProject(long tenantId, long projectId, MemberStatus status);

    Optional<ProjectMember> find(long tenantId, long projectId, long employeeId);

    /** 「我参与的项目」：按账号标识查（SELF 数据范围）。 */
    List<ProjectMember> findByUser(long tenantId, String userId, MemberStatus status);

    /** 「我负责的项目」：按员工标识查。 */
    List<ProjectMember> findByEmployee(long tenantId, long employeeId, MemberStatus status);

    /** 统计某项目的负责人数量（带行锁，用于「最后一个负责人」判定）。 */
    long countActiveOwnersForUpdate(long tenantId, long projectId);

    long countByProject(long tenantId, long projectId, MemberStatus status);

    ProjectMember save(ProjectMember member);

    /** 按 (项目, 员工) 刷新部门快照（供 M02 事件订阅使用）。 */
    int refreshDepartmentSnapshot(long tenantId, long projectId, long employeeId,
                                  Long departmentId, String departmentPath);

    /** 按员工刷新其在所有项目里的部门快照（员工换部门时）。 */
    int refreshDepartmentSnapshotByEmployee(long tenantId, long employeeId,
                                            Long departmentId, String departmentPath);

    /** 按部门前缀刷新路径快照（部门移动时，影响整棵子树）。 */
    int refreshDepartmentPathByPrefix(long tenantId, String oldPrefix, String newPrefix);
}
```

**`ProjectCycleRepository` / `ProjectMilestoneRepository` / `ProjectLabelRepository` /
`ProjectViewRepository` / `ProjectDocLinkRepository`** 均为「按项目聚合」的标准 CRUD
（`findByProject` / `findById(tenantId, projectId, id)` / `save` / `delete`），
且 `findById` **必须同时给出 `projectId`**（与 M04 的「字典项操作必须带 `typeId`」同一思路）：
顺带确认这个要素确实属于该项目与当前租户，避免拿着别的租户的 id 来改。

> **刻意不提供的仓储方法**：
> - `deleteByProject(projectId)`：本模块不提供物理删除项目（`01-module-design.md` §4.3），
>   也不提供「批量清空项目内容」的路径。清理只能通过归档 + 未来的人工数据治理。
> - `findAll()`：任何「查全部项目」的方法都不该存在。

---

## 11. 领域事件

### 11.1 本模块发布

| 事件 | 触发 | 载荷 | 预期订阅方 |
|---|---|---|---|
| `ProjectCreatedEvent` | 项目创建成功 | tenantId, projectId, organizationId, code, leadEmployeeId, occurredAt | M07/M08/M09（初始化项目上下文） |
| `ProjectUpdatedEvent` | 基本信息变更 | tenantId, projectId, changedFields, occurredAt | M07/M08（缓存失效） |
| `ProjectArchivedEvent` | 归档 | tenantId, projectId, occurredAt | **M07/M08/M09**（进入只读）、M20 通知 |
| `ProjectUnarchivedEvent` | 恢复归档 | tenantId, projectId, occurredAt | M07/M08/M09 |
| `ProjectLeadChangedEvent` | 负责人变更 | tenantId, projectId, oldLeadEmployeeId, newLeadEmployeeId, occurredAt | M20 通知 |
| `ProjectMemberAddedEvent` | 成员加入 | tenantId, projectId, employeeId, role, occurredAt | M20 通知 |
| `ProjectMemberRemovedEvent` | 成员移除/离职回收 | tenantId, projectId, employeeId, reason, occurredAt | M20 通知 |
| `ProjectMemberRoleChangedEvent` | 项目角色变更 | tenantId, projectId, employeeId, oldRole, newRole, occurredAt | M20 通知 |
| `ProjectCycleStatusChangedEvent` | 迭代状态变更 | tenantId, projectId, cycleId, status, occurredAt | M08（迭代看板） |
| `ProjectMilestoneCompletedEvent` | 里程碑完成 | tenantId, projectId, milestoneId, occurredAt | M08、M20 |
| `ProjectLabelChangedEvent` | 标签增删改 | tenantId, projectId, labelId, action, occurredAt | M08（标签引用校验） |
| `ProjectViewChangedEvent` | 视图增删改 | tenantId, projectId, viewId, action, occurredAt | （第一阶段无） |

**载荷设计纪律**：

| 纪律 | 理由 |
|---|---|
| **不含实体对象** | §4.2 要求事件只含标识与必要标量 |
| **不含 `description` / `goal` 等长文本** | 长文本会让事件在日志与审计里膨胀，且订阅方极少需要它 |
| **不含自定义字段取值** | 取值由 M04 权威持有，事件里带一份会造成两套真相（与 M04 的 `ConfigChangedEvent` 不带配置值同一思路） |
| **`ProjectArchivedEvent` 必须在载荷里带 `projectId` 与 `tenantId`** | M07/M08 收到后要把「这个项目下的一切」转为只读，两个标识缺一不可 |

**`ProjectArchivedEvent` 是本模块最重要的对外事件**：它是 M07/M08/M09
「项目归档后内容只读」这条规则的**唯一触发源**。若该事件丢失，
M07/M08 的数据会在项目归档后仍可写——而 M06 的守卫管不到它们。

> **这是本模块唯一一处「跨模块一致性依赖事件」的地方**，因此：
> 事件必须在**事务提交后**发布（Spring Modulith 的 `@ApplicationModuleListener` 默认 AFTER_COMMIT），
> 且 M07/M08 的订阅方必须**幂等**（重复收到只是重复设只读，无害）。

### 11.2 本模块订阅

| 事件 | 来源 | 处理 | 幂等策略 |
|---|---|---|---|
| `EmployeeResignedEvent` | M02 | 把该员工在所有项目里的成员置 `INACTIVE`（`leftReason = RESIGNED`）；若某项目因此失去最后一个负责人 → 记 WARN + 指标（**不拒绝**，离职不可拒绝） | 按 `(projectId, employeeId)` 更新，已是 `INACTIVE` 则跳过（天然幂等） |
| `EmployeeDepartmentChangedEvent` | M02 | 刷新该员工在**所有项目**里的 `department_id` / `department_path` 快照 | 按 `(employeeId, projectId)` 覆盖写（幂等） |
| `DepartmentMovedEvent` | M02 | 按旧前缀 → 新前缀刷新所有相关成员的 `department_path` 快照 | 前缀替换（幂等）；**需要先查 M02 取新路径** |
| `OrganizationDisabledEvent` | M02 | 失效企业可用性缓存（`nexora:project:org:{tenantId}:{orgId}`） | 删缓存（幂等） |

**为什么订阅这四个**（M02 的事件契约明确要求 M06 订阅前两个）：

| 事件 | 不订阅的后果 |
|---|---|
| `EmployeeResignedEvent` | 离职员工的成员身份永久保留 → 他仍出现在成员列表、仍占成员数、**若他是负责人则项目永远有一个无法履职的负责人**。M02 的契约 Javadoc 明确写了「M06 Project 回收项目成员」，**这是既有约定** |
| `EmployeeDepartmentChangedEvent` | `department_id` 快照过期 → 员工换部门后，**新部门的成员看不见他参与的项目**、旧部门的成员**仍能看见**（越权） |
| `DepartmentMovedEvent` | `department_path` 前缀失效 → 部门移动后，子树内所有成员的项目可见性**全部错位**（可能扩大也可能缩小） |
| `OrganizationDisabledEvent` | 企业名与可用状态缓存不失效 → 已停用企业仍显示为正常 |

**明确不订阅的事件**：

| 不订阅 | 原因 |
|---|---|
| M03 的任何业务事件 | 权限与数据范围**必须实时读**（`01-module-design.md` §8）：缓存或订阅都会引入「权限变更后旧范围仍生效」的窗口 |
| M04 的 `CustomFieldDefinitionChangedEvent` | 字段定义**不缓存**（走 M04 的缓存链路），订阅是空转 |
| **M05 不订阅本模块事件** | 审计走端口（`CommandSupport.audit`），订阅会重复落库（M05 的 `06-event-contract.md` §3.2） |
| M07 / M08 / M09 的事件 | 依赖方向禁止（`01-module-design.md` §1） |

### 11.3 防环检查

```text
M02 EmployeeResignedEvent
   → M06 置成员 INACTIVE
      → M06 是否发布事件？
          ProjectMemberRemovedEvent(reason = RESIGNED)  ← 会发（供 M20 通知）
             → M20 发通知
                → 通知动作是否产生 M06 的事件？否 → 环断开
```

| 潜在环 | 检查结果 |
|---|---|
| M02 → M06 → M02 | ❌ 无环：M06 处理离职时**不写 M02**（不调 M02 的写接口，M02 的 api 包也只有读） |
| M06 → M20 → M06 | ❌ 无环：通知动作不改项目 |
| M06 → M07/M08 → M06 | ❌ 无环：M07/M08 只订阅，M06 不订阅它们 |

> **一条需要显式写下的规则**：M06 的事件订阅方（`OrganizationEventListener`）
> **不得调用 M06 自己的命令服务**（那会再发一次事件、再走一次审计，
> 且订阅方本身不在用户请求上下文里，审计会记成 `SYSTEM`）。
> 它只能直接操作仓储。**这条约束由架构测试守住**（`09-test-plan.md` §4）。

---

## 12. 值对象约束汇总

| 值对象 | 约束 |
|---|---|
| `ProjectCode` | `^[A-Z][A-Z0-9]{1,9}$`，租户内唯一，不可变更 |
| `ProjectName` | 1–128 字符，去首尾空白后非空 |
| `ProjectStatus` | `ACTIVE` / `ARCHIVED` |
| `ProjectRole` | `OWNER`(3) / `MEMBER`(2) / `VIEWER`(1)，带 `atLeast` 比较 |
| `MemberStatus` | `ACTIVE` / `INACTIVE` |
| `CycleStatus` | `PLANNED` / `ACTIVE` / `COMPLETED` |
| `MilestoneStatus` | `OPEN` / `COMPLETED` |
| `ViewLayout` | `LIST` / `BOARD` / `CALENDAR` / `TIMELINE` / `TABLE` |
| `ViewFilter` | 合法 JSON，长度 ≤ 4096 |
| `LabelCode` | `^[a-z][a-z0-9_-]{1,63}$`，项目内唯一 |
| `LabelColor` | `^#[0-9A-Fa-f]{6}$`，或预定义色名 |
| `DepartmentRef` | `(departmentId > 0, path)`；path 形如 `/1/5/` |
| `DateRange` | `start <= end`（两者都有值时） |
| `DocLinkUrl` | 绝对 URL，**协议限 `http` / `https`** |
| `ProjectVisibility` | 各模式与列表的对应关系由构造器保证（如 `ORGANIZATION` 模式必须非空列表） |

---

## 13. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D21 | `EmployeeSnapshot.userId`（`String`）与 `DataScopeSnapshot.selfUserId`（`Long`）是否同一标识空间 | **假设是**（归一为字符串比较） | 不是同一空间（则 SELF 数据范围会静默失效，**必须查证**） |
| D22 | 成员锚定员工还是账号 | **员工**（`employee_id NOT NULL` + `user_id` 可空） | 只存账号（离职事件按 `employeeId` 发布，会静默失效） |
| D23 | `ProjectStatus` 是否只有两态 | **两态**（`ACTIVE` / `ARCHIVED`） | 加 `PLANNED` / `SUSPENDED`（可由字段推导，多一组迁移要测） |
| D24 | 归档是否可逆 | **可逆**（`unarchive`） | 不可逆（误归档只能找 DBA） |
| D25 | 归档时是否自动关闭进行中的迭代 | **不关闭**（不做不可见副作用） | 关闭（恢复归档时无法还原） |
| D26 | 迭代时间是否禁止重叠 | **不禁止**（只在界面提示） | 禁止（真实团队会并行时间盒） |
| D27 | 关闭迭代是否搬运未完成任务 | **不搬运**（属 M08，且是不可见批量变更） | 搬运（需依赖 M08） |
| D28 | 里程碑是否有进度百分比 | **没有** | 手动进度（会与真实脱节）／自动进度（需依赖 M08） |
| D29 | 标签是否跨项目共享 | **不共享**（项目内私有，与 Plane 一致） | 租户级标签库 + 关联表（§16 未列关联表） |
| D30 | `ViewFilter` 是否在后端解析 | **不解析**（只校验 JSON 合法性） | 解析（需了解 M08 的字段语义） |
| D31 | 视图是否支持共享 | 支持（`shared`），私有视图仅创建者可见 | 全部共享（无法保存个人视图） |
| D32 | 文档链接是否限制协议 | **限制 `http` / `https`** | 不限制（存储型 XSS 入口） |
| D33 | 自定义字段 `server` 类型如何处理 | **显式拒绝**（M10 未交付） | 静默通过（M10 交付后全是脏数据） |
| D34 | 最后一个负责人被移除时 | **拒绝**（`PROJECT_LAST_OWNER_REMOVAL`） | 自动转移给创建者（可能转给已离职者） |
| D35 | 离职导致负责人为 0 时 | **不拒绝**（离职不可拒绝），置 `INACTIVE` + 告警 | 保留成员身份（离职员工永久占用负责人） |
| D36 | 员工被禁用时是否回收项目成员 | **不回收**（禁用是临时的，恢复时不该丢角色） | 回收（恢复后角色丢失） |
| D37 | 单项目成员上限 | **500**（~~**需查证**：实施文档未规定~~ → **已查证：实施文档确未规定，500 为本稿建议值**，见 `10-open-questions.md` Q20） | 不设上限（成员关系过滤的性能护栏消失） |
| D38 | 单项目视图 / 文档链接上限 | 视图 100 / 链接 50 | 不设上限 |
| D39 | 项目并发更新是否用乐观锁 | **用**（`version` 列） | 不用（静默覆盖） |
| D40 | 项目详情不可见时返回 | **404**（不泄露存在性） | 403（可枚举项目数量） |
| D41 | 事件订阅方是否可调本模块命令服务 | **不可**（只能直接操作仓储） | 可（重复发事件 + 审计记成 SYSTEM） |
