# Nexora_Requirement 领域模型

> 依据：实施文档 §17（M07 Requirement）、§4（模块化原则）、§6（领域分层）
> 上游：`Nexora_Requirement/01-module-design.md`（模块定位与六个关键决策）
> 同层：`Nexora_Project/02-domain-model.md`（M06 的领域模型，本模块的格式与深度基准）
> 状态：设计稿

---

## 1. 聚合划分

| # | 聚合根 | 表 | 为什么是独立聚合 |
|---|---|---|---|
| 1 | `Requirement` | `project.requirement` | 主体。**层级结构（`parent_id` / `path`）在同一个聚合内**，见 §1.1 |
| 2 | `RequirementComment` | `project.requirement_comment` | 评论是**追加式**的协作痕迹，数量无上限，不能装进主体聚合（否则加载需求详情要拖出几千条评论） |
| 3 | `RequirementAttachment` | `project.requirement_attachment` | 同上；且附件的生命周期由上传状态机控制（`PENDING → READY/FAILED`） |
| 4 | `RequirementChangeLog` | `project.requirement_change_log` | **只追加、不可变**。与 M05 的审计记录同构：一旦写下就不再修改 |
| 5 | `RequirementTemplate` | `project.requirement_template` | 独立的生命周期（模板与需求没有「属于」关系，只是「用于创建」） |

### 1.1 为什么层级结构**不**独立成聚合

一个直觉方案是「`Requirement` 是节点，`RequirementTree` 是聚合根」。
**本稿否决它**，理由：

| 论点 | 内容 |
|---|---|
| 一致性边界会变得极大 | 若树是聚合根，则「加一个子需求」要加载整棵树。3 层 × 每层 100 个子需求 = 最多 1 万条记录，**每次写都全量加载** |
| 树的移动是**跨聚合**的操作，不是聚合内操作 | 「把需求 45 移到 78 下」要同时改 45 与它的全部后代。若它们是同一聚合，这没问题；但**每个后代可能同时被别的操作（改优先级、加评论）修改**，锁范围会波及整棵树 |
| 事务并发会退化 | 同一棵树下任何两个人的操作都会互相阻塞（乐观锁会频繁冲突） |
| **本稿的做法** | `Requirement` 是**独立聚合**，父子关系是**聚合间引用**（`parent_id`）。层级不变式（树深、环检测、同项目）由**领域服务** `RequirementHierarchyPolicy` 在**命令服务的事务内**强制，**跨聚合的批量更新在同一事务内完成**（`01-module-design.md` §4.2.4） |

**代价**：移动操作会锁多行（子树的所有后代）。**缓解**：树深限制 3 层（`01-module-design.md` §4.2.1）。

> **与 M06 的对比**：M06 的 `ProjectMember` 也是独立聚合（成员不属于项目聚合），
> 理由同构——「数量无上限的子实体」不应装进主体聚合。
> 但 M06 的成员**不构成树**，而 M07 的需求**构成树**，因此 M07 多了一个
> 「跨聚合的层级不变式」问题，需要领域服务兜住。

### 1.2 刻意**没有**的聚合

| 没有 | 为什么 |
|---|---|
| `RequirementTaskLink` / `RequirementTestCaseLink` | §17 有「需求关联任务/测试用例」，但**数据所有权在 M08/M09**（`01-module-design.md` §3）。M07 建这张表就等于「M07 认识任务」，违反依赖方向 |
| `RequirementStatusHistory`（独立的状态历史表） | 状态变更**已经是** `RequirementChangeLog` 的 `change_type = 'STATUS'` 行（§8.3）。再建一张表会有两套「状态变更历史」 |
| `RequirementPriority`（优先级实体） | 优先级是 M04 `PRIORITY` 字典的 item code，M07 只存 code，不建实体（§5.3） |
| `RequirementWorkflow`（可配置的工作流） | §17 给了固定 8 态。与 M06「项目角色不建表」同一取舍（M06-D9）：一旦可配置，就要回答「自定义流转规则由谁执行」，而答案只能是在领域层之外再造一套规则引擎 |
| `RequirementVersion`（需求的版本快照） | §17 有「需求变更记录」，不是「版本管理」。**变更记录是字段级 diff，版本是整体快照**——两者用途不同。第一阶段只做前者 |

---

## 2. 聚合：`Requirement`（主体）

### 2.1 属性

| 属性 | 类型 | 可空 | 说明 |
|---|---|:---:|---|
| `id` | `long` | ❌ | 主键（`bigserial`） |
| `tenantId` | `long` | ❌ | 租户隔离 |
| `projectId` | `Long` | ✅ | **`DRAFT` 时可为空**（`01-module-design.md` §5.2） |
| `code` | `RequirementCode` | ❌ | 需求编码，`(tenant_id, code)` 唯一 |
| `title` | `RequirementTitle` | ❌ | 标题，1–256 字符 |
| `description` | `String` | ✅ | Markdown 纯文本，≤ 20000 字符 |
| `requirementType` | `RequirementType` | ❌ | `EPIC` / `STORY` / `SUBTASK` |
| `status` | `RequirementStatus` | ❌ | 8 态（§3） |
| `priority` | `RequirementPriority` | ✅ | M04 `PRIORITY` 字典的 item code（§5.3） |
| `parentId` | `Long` | ✅ | 父需求；`null` = 根 |
| `path` | `RequirementPath` | ❌ | 物化路径 `/12/45/`（**首尾都有斜杠，末段是自身 id**） |
| `depth` | `int` | ❌ | 0 / 1 / 2（冗余存储，用于快速过滤与树深校验） |
| `ownerEmployeeId` | `Long` | ✅ | 负责人（**锚定员工**，与 M06 成员锚定一致） |
| `dueDate` | `LocalDate` | ✅ | 截止时间 |
| `createdByEmployeeId` | `Long` | ✅ | **创建者的员工标识**（四眼原则比对用，§3.4） |
| `submittedAt` | `Instant` | ✅ | 首次提交时间 |
| `approvedAt` | `Instant` | ✅ | 批准时间 |
| `rejectReason` | `String` | ✅ | 驳回理由，**驳回时必填**，≤ 1000 字符 |
| `completedAt` | `Instant` | ✅ | 完成时间 |
| `cancelledAt` | `Instant` | ✅ | 取消时间 |
| `cancelledReason` | `String` | ✅ | 取消理由，**取消时必填**，≤ 1000 字符 |
| `version` | `long` | ❌ | 乐观锁 |
| `createdAt` / `createdBy` | `Instant` / `String` | ❌ / ✅ | 审计字段（`createdBy` 是**账号标识字符串**，与 `createdByEmployeeId` 不同空间） |
| `updatedAt` / `updatedBy` | `Instant` / `String` | ❌ / ✅ | 审计字段 |

**为什么 `createdBy`（账号）与 `createdByEmployeeId`（员工）两个都存**：

| 字段 | 用途 | 标识空间 |
|---|---|---|
| `createdBy` | 审计、`SELF` 降级路径的匹配、变更记录的 `operator_id` | **账号标识**（`CurrentOperatorResolver` 产出，是 IAM 用户数字主键的字符串） |
| `createdByEmployeeId` | **四眼原则比对**（§3.4） | **员工标识**（M02 的 `employee.id`） |

**两者不能互相推导**（员工可能没有账号，账号可能不属于任何员工），且 M06 已经查证
「`created_by` 是用户数字主键的字符串」——与员工主键**不是同一空间**。
若只存 `createdBy` 并拿它与「当前操作人的员工 id」比对，**会永不相等或错误相等**，
而这类错误**不会报错**，只会表现为「四眼原则失效」。

> 这是 M06 的「`user_id` 可空 + 标识空间」问题的同构问题
> （M06 `03-database-design.md` §3.4）。**两个标识都存**是最省事的解法。

### 2.2 值对象：`RequirementCode`

```java
public record RequirementCode(String value) {
    private static final Pattern FORMAT = Pattern.compile("^[A-Z][A-Z0-9]{1,9}$");
    private static final int MAX_LENGTH = 10;

    public RequirementCode {
        Objects.requireNonNull(value, "需求编码不可为空");
        if (!FORMAT.matcher(value).matches()) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_CODE_INVALID,
                    "需求编码格式非法：" + value + "（应为 2–10 位大写字母与数字，首字符为字母）");
        }
    }
}
```

| 项 | 内容 |
|---|---|
| 格式 | `^[A-Z][A-Z0-9]{1,9}$`（**与 M06 的 `ProjectCode` 完全一致**） |
| 唯一性范围 | `(tenant_id, code)`——不同租户可以各有 `REQ001` |
| 谁生成 | **不由用户输入**（`01-module-design.md` §14 D19 需评审）。本稿建议：**由 `RequirementCodePolicy` 生成**，格式为 `REQ` + 租户内序号（如 `REQ001`、`REQ002`）。理由见 §9.5 |
| 为什么长度上限 10 | `varchar(16)` 的列，留出余量；且与项目编码同长，前端表单可以复用校验规则 |

**为什么需求编码**建议**由后端生成**（与 M06 的项目编码由用户输入**不同**）：

| 理由 | 说明 |
|---|---|
| 需求是**高频创建**的（一个团队每周几十条） | 让用户每次想一个唯一编码是**无谓的摩擦**，且会导致编码格式漂移（`REQ1` / `REQ-1` / `需求1`） |
| 项目是**低频创建**的（一个团队一年几个） | 让用户起一个有意义的编码（`NEX` / `PAY`）是**有价值的**——项目编码是给人看的标识 |
| 需求的「给人看的标识」是**标题** | 编码只需要「能引用」，不需要「有意义」 |

> **这是「同一个概念（业务编码）在两个模块里的正确设计相反」的第二例**
> （第一例是 M06 的「部门归属在审计里要冻结、在访问控制里要实时」，见 M06 `03-database-design.md` §3.4）。
> 判据是「创建频率」与「编码是否承载语义」。

### 2.3 值对象：`RequirementStatus`

```java
public enum RequirementStatus {
    DRAFT, SUBMITTED, REVIEWING, REJECTED, APPROVED, IN_PROGRESS, DONE, CANCELLED;

    /** 终态：不可再流转。 */
    public boolean isTerminal() {
        return this == CANCELLED;
    }

    /** 是否已进入评审流程（用于「提交后必须有关联项目」的判定）。 */
    public boolean isPostDraft() {
        return this != DRAFT;
    }
}
```

**状态机不在枚举里实现**（枚举只提供分类判断），完整流转表在 `RequirementStatusPolicy`（§9.1）。
理由：M06 的 `ProjectRole` 枚举带 `atLeast` 是因为它是**等级**（有序比较）；
而需求的 8 态是**图**（有分支），流转表放在枚举里会让枚举变成一个「规则表容器」，
既不便测试也不便阅读。

### 2.4 值对象：`RequirementType`

```java
public enum RequirementType {
    EPIC(0), STORY(1), SUBTASK(2);

    private final int expectedDepth;

    /** 该类型期望的层级深度。 */
    public int expectedDepth() { return expectedDepth; }
}
```

**`expectedDepth` 是「期望」不是「强制」**（这是一个刻意的宽松）：

| 若强制「`EPIC` 必须 `depth = 0`」 | 后果 |
|---|---|
| 用户想把一个 `STORY` 提升为 `EPIC`（不再有父） | 必须先改类型再移动，两步操作且中间态非法 |
| 用户想把 `SUBTASK` 直接创建在根下（「先建个执行项，回头再挂父」） | 被拒绝，用户只能用 `STORY` 建然后改类型 |

**本稿的规则**：

| 约束 | 是否强制 | 位置 |
|---|:---:|---|
| `depth` 必须与 `path` 的段数一致 | ✅ | 领域层（`RequirementPath` 构造时推导）+ 库层 CHECK |
| `depth ≤ maxDepth`（默认 2） | ✅ | 领域层（`RequirementHierarchyPolicy`）+ 库层 CHECK |
| `depth = 0` ⟺ `parent_id IS NULL` | ✅ | 领域层 + 库层 CHECK |
| `requirementType.expectedDepth == depth` | ❌ **不强制** | **仅作前端提示**（「史诗通常在最顶层」），后端不拒绝 |

> **「不强制」的理由**：类型是**语义标签**，深度是**结构事实**。
> 把两者绑死会让「把一个子需求提升为独立需求」这个合法操作变成两步。
> 但 `expectedDepth` 仍要保留——它是前端表单的**默认值来源**（选「史诗」时自动把层级设为顶层）。
> **记为决策 D24，需评审**。

### 2.5 值对象：`RequirementPriority`

```java
public record RequirementPriority(String code) {
    private static final int MAX_LENGTH = 32;
    private static final Pattern FORMAT = Pattern.compile("^[A-Za-z0-9_-]{1,32}$");

    public RequirementPriority {
        Objects.requireNonNull(code, "优先级编码不可为空");
        if (!FORMAT.matcher(code).matches()) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_PRIORITY_INVALID,
                    "优先级编码格式非法：" + code);
        }
    }
}
```

**只校验格式，不校验「是否在字典里」**——合法性由 `RequirementCustomFieldValidator`
的兄弟 `RequirementPriorityValidator` 在命令服务里查 M04 的字典（§9.6）。

| 为什么不把字典查询放进值对象 | 说明 |
|---|---|
| 值对象必须是**纯函数**（可单测、无 IO） | 与 M06 的 `ProjectVisibilityResolver` 保持纯函数同一原则 |
| 值对象在**反序列化**时会被构造 | 若它查库，则「从库里读出一条历史需求」也会触发字典查询（历史数据的优先级可能已被字典删除） |

> **最后一条是本设计的关键**：**历史数据必须能读出来**。
> 若值对象强制「优先级必须在字典里」，那么「租户删掉了『紧急』这个字典项」
> 之后，所有历史需求的读取都会失败。**校验只发生在写入路径**（§9.6）。

### 2.6 值对象：`RequirementPath`（**本模块最重要的值对象**）

```java
public record RequirementPath(String value) {
    private static final Pattern FORMAT = Pattern.compile("^/(\\d+/)+$");
    private static final int MAX_LENGTH = 512;

    public RequirementPath {
        Objects.requireNonNull(value, "路径不可为空");
        if (value.length() > MAX_LENGTH || !FORMAT.matcher(value).matches()) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_PATH_INVALID,
                    "物化路径格式非法：" + value + "（应为 /id/id/…/ 形式，首尾都有斜杠）");
        }
    }

    /** 根需求：path = "/{自己id}/"。 */
    public static RequirementPath root(long selfId) {
        return new RequirementPath("/" + selfId + "/");
    }

    /** 子需求：parentPath + 自己id + "/"。 */
    public static RequirementPath childOf(RequirementPath parentPath, long selfId) {
        return new RequirementPath(parentPath.value + selfId + "/");
    }

    /** 层级深度（段数 - 1）。 */
    public int depth() {
        return (int) value.chars().filter(c -> c == '/').count() - 1;
    }

    /** 父路径（去掉最后一段）。根返回 null。 */
    public RequirementPath parentPath() {
        int lastSlash = value.lastIndexOf('/', value.length() - 2);
        return lastSlash <= 0 ? null : new RequirementPath(value.substring(0, lastSlash + 1));
    }

    /** 自己是否是 other 的祖先（**带尾斜杠，不误判相邻编号**）。 */
    public boolean isAncestorOf(RequirementPath other) {
        return !this.equals(other) && other.value.startsWith(this.value);
    }

    /** 子树前缀（**就是自身**，因为格式保证以 `/` 结尾）。 */
    public String subtreePrefix() {
        return value;
    }

    /** 相对路径（用于前缀替换：newPrefix + relative）。 */
    public String relativeTo(RequirementPath ancestor) {
        if (!value.startsWith(ancestor.value)) {
            throw new IllegalArgumentException("不是祖先路径：" + ancestor.value + " → " + value);
        }
        return value.substring(ancestor.value.length());
    }
}
```

**`isAncestorOf` 的三个测试用例**（**这是最容易写错的地方**）：

| `this.value` | `other.value` | 期望 | 为什么 |
|---|---|:---:|---|
| `/12/45/` | `/12/45/78/` | ✅ `true` | 45 是 78 的祖先 |
| `/12/45/` | `/12/450/` | ✅ **`false`** | **编号相邻，不是祖先**。若没有尾斜杠（`/12/45` vs `/12/450`）会误判为 `true`，**把一个合法的移动拒绝掉**（方向是过严，但表现为「莫名其妙的报错」） |
| `/12/45/` | `/12/45/` | ✅ `false` | 自己不是自己的祖先（`!this.equals(other)` 保证） |

> **这条与 M06 的 `department_path` 前缀匹配是同一个坑**，但**后果方向相反**：
> M06 是**匹配数据行**（误判 → **越权**，看到不该看的项目）；
> M07 是**判定祖先关系**（误判 → **过严**，拒绝合法移动）。
> **同一个尾斜杠规则，在「过滤」与「判定」两个场景下的失败方向相反**——
> 这也是为什么两条都要有专门的测试（`09-test-plan.md` §2.3）。

### 2.7 不变式

| # | 不变式 | 强制位置 |
|---|---|---|
| 1 | `code` 在租户内唯一 | 库层 `uk_requirement_code` |
| 2 | `title` 非空白，≤ 256 字符 | 领域层（`RequirementTitle`）+ 库层 CHECK |
| 3 | `path` 格式为 `^/(\d+/)+$`，且**末段等于自身 `id`** | 领域层（`RequirementPath`）+ 库层 CHECK（末段无法在 CHECK 里表达，见 §2.8） |
| 4 | `depth` = `path` 的段数 − 1 | 领域层（构造时推导）；库层 CHECK 只能约束范围（§2.8） |
| 5 | `depth = 0` ⟺ `parent_id IS NULL` | 库层 CHECK（`(parent_id IS NULL) = (depth = 0)`） |
| 6 | `depth ≤ maxDepth`（默认 2） | 领域层 + 库层 CHECK `depth BETWEEN 0 AND 2` |
| 7 | **子需求的 `project_id` 必须等于父的 `project_id`** | 领域层（`RequirementHierarchyPolicy.requireSameProject`）——**库层无法表达**（CHECK 看不到另一行，§2.9） |
| 8 | **`status ≠ DRAFT` ⟹ `project_id IS NOT NULL`** | 库层 CHECK（`ck_requirement_project_required_after_draft`） |
| 9 | `status = REJECTED` ⟹ `reject_reason` 非空 | 库层 CHECK |
| 10 | `status = CANCELLED` ⟺ `cancelled_at IS NOT NULL` | 库层 CHECK |
| 11 | `status = DONE` ⟺ `completed_at IS NOT NULL` | 库层 CHECK |
| 12 | `status = APPROVED/IN_PROGRESS/DONE` ⟹ `approved_at IS NOT NULL` | 库层 CHECK（**单向蕴含**：批准过才可能在这些状态） |
| 13 | `due_date` 若存在，不得早于 `created_at` 的日期（**警告而非拒绝**） | **不强制**（见 §2.10） |
| 14 | 状态流转必须走 §3 的合法边 | 领域层（`RequirementStatusPolicy`）+ 领域对象自校验 |
| 15 | 需求是 `DONE` 时，所有子需求必须都是 `DONE` 或 `CANCELLED` | 领域层（`RequirementHierarchyPolicy.requireChildrenDone`）——**库层无法表达** |

### 2.8 `path` 的末段为什么无法在库层校验

`path` 的末段必须等于自身 `id`（例：`id = 45` → `path = '/12/45/'`）。
CHECK 约束**不能引用其它列之外的「自己」，更不能在字符串里做正则提取后与 `id` 比较**——
PostgreSQL 的 CHECK 里可以用 `substring(path FROM '/(\d+)/$')` 但**无法与 `id` 比较**
（CHECK 表达式可以引用本行的 `id` 列！所以理论上可以写）。

**本稿仍然不写这条 CHECK**，理由：

| 理由 | 说明 |
|---|---|
| 表达式脆弱 | `substring(path from '(\d+)/$')::bigint = id` 在 PostgreSQL 里可行，但**一旦 `path` 的格式约定变化**（例如改成不带首斜杠），这条 CHECK 会静默失效或误报 |
| 插入顺序问题 | 新需求的 `id` 在 `INSERT` 时才由序列生成，而 `path` 依赖 `id` → **必须「先插入拿到 id，再回填 path」**（两步）。若用 `DEFAULT` 生成 `path` 则拿不到 `id`；若用 `BEFORE INSERT` 触发器则又回到「触发器逻辑藏在迁移脚本里」（M06 已就此事否决触发器，见 M06 `03-database-design.md` §3.5） |
| **本稿的做法** | **两步插入**：① `INSERT` 时 `path` 先填一个占位（如 `/0/`）；② 拿到 `id` 后在同一事务内 `UPDATE path = '/{id}/'`。**或者**：仓储用 `INSERT ... RETURNING id` 后立即更新 |

**「两步插入」的替代方案（本稿推荐）**：

```sql
-- 单条 SQL 完成：先插入，再用 id 回填 path
INSERT INTO project.requirement (tenant_id, code, title, ..., path)
VALUES (?, ?, ?, ..., '/0/')      -- 占位
RETURNING id;
-- 然后（同一事务）：
UPDATE project.requirement
   SET path = '/' || id || '/'
 WHERE id = ?;
```

| 项 | 说明 |
|---|---|
| 为什么用 `/0/` 而不是 `NULL` | `path` 是 `NOT NULL`。且 `/0/` 是一个**格式合法但语义非法**的值（id 不会是 0），因此若第二步漏执行，`idx_requirement_path` 里会留下一个可被查询发现的异常值（`SELECT ... WHERE path = '/0/'`），而 `NULL` 会被索引跳过 |
| 为什么不用触发器 | 与 M06 同一理由：错误信息无法映射到友好错误码，且逻辑藏在迁移脚本里 |
| 代价 | 两次 SQL。**但都在同一事务内**，且需求创建是低频操作（相对查询） |

> **「两步插入」是本模块唯一一处「库层无法完整表达领域不变式」的地方**（另一处是 §2.9）。
> 记为决策 D25。

### 2.9 为什么「子需求与父同项目」无法用库层表达

| 手段 | 为什么不行 |
|---|---|
| `CHECK` | CHECK 只能看**当前行**，看不到 `parent_id` 指向的那一行 |
| 外键 + 复合唯一 | 理论上可以：给 `requirement` 加 `UNIQUE (id, project_id)`，然后 `FOREIGN KEY (parent_id, project_id) REFERENCES requirement (id, project_id)`。**这在 PostgreSQL 里可行**，且能强制「子与父同项目」 |
| **为什么本稿不用** | ① 它要求 `project_id` 参与外键，而 `project_id` **可空**（`DRAFT` 时）→ 复合外键对 `NULL` 的语义是「不检查」（MATCH SIMPLE），即**父无项目时子可以有任何项目**，这恰好符合需求但**也放过了「父有项目、子无项目」**；② 更重要的是：**外键会阻止「父需求先删」**，而本稿的删除策略是 `ON DELETE CASCADE`（父删则子删）——两者会冲突 |

**本稿的做法**：领域层 `RequirementHierarchyPolicy.requireSameProject(parent, child)` 在**同一事务内**校验。

**代价**：绕过应用层直连库可以插入跨项目父子。**缓解**：这是「运维直连库」级别的操作，
与 M06 的「至少一个负责人」同一处境（M06 `03-database-design.md` §3.5）。

### 2.10 `due_date` 为什么只是警告

「截止时间早于创建时间」显然是输入错误，但**不拒绝**的理由：

| 理由 | 说明 |
|---|---|
| 合法场景真实存在 | 「补录一条上个月就到期、但今天才录入系统的需求」——`due_date` 在过去是**正确的** |
| 拒绝会迫使绕过 | 用户会随便填一个未来日期，然后立刻改回——留下两条变更记录与两条审计 |
| **本稿的做法** | 前端提示（黄色警告），后端接受，但**变更记录里如实记录** |

> **判据**：「看起来不对」与「业务上不可能」是两回事。只有后者才应该拒绝。
> M06 的 `ck_project_date_order`（`start_date <= target_date`）是**同一个项目内两个日期的一致性**，
> 那种矛盾是真正的错误；而 M07 的 `due_date` 与 `created_at` 是**跨时间点**的关系，
> 补录场景下「过去」是合法的。

---

## 3. 状态机

### 3.1 流转图（与 `01-module-design.md` §4.3.1 一致）

```text
                  submit                start-review
   DRAFT ──────────────▶ SUBMITTED ──────────────▶ REVIEWING
                            │  │                     │  │
                            │  │  approve            │  │  approve
                            │  └──────────┐          │  │
                            │  reject     ▼          │  ▼
                            └────────▶ APPROVED ◀────┘
                                 │   ▲
                    start        │   │  reopen（二次确认）
                                 ▼   │
                           IN_PROGRESS
                                 │   ▲
                    complete     │   │  reopen（二次确认）
                                 ▼   │
                                DONE

   REJECTED ──resubmit──▶ SUBMITTED

   除 DONE / CANCELLED 外的六态 ──cancel（二次确认）──▶ CANCELLED（终态）
```

### 3.2 完整流转表（**唯一可信来源**）

| # | from | to | 动作 | 副作用 | 权限点 | 项目角色 |
|---|---|---|---|---|---|---|
| 1 | `DRAFT` | `SUBMITTED` | `submit` | 写 `submitted_at`；**要求 `project_id` 非空**；要求负责人或创建者存在 | `requirement:submit` | ≥ `MEMBER` |
| 2 | `SUBMITTED` | `REVIEWING` | `start-review` | 无（仅状态） | `requirement:review` | ≥ `MEMBER` |
| 3 | `SUBMITTED` | `APPROVED` | `approve` | 写 `approved_at`；**四眼原则** | `requirement:approve` | ≥ `MEMBER` |
| 4 | `SUBMITTED` | `REJECTED` | `reject` | 写 `reject_reason`（必填） | `requirement:reject` | ≥ `MEMBER` |
| 5 | `REVIEWING` | `APPROVED` | `approve` | 写 `approved_at`；**四眼原则** | `requirement:approve` | ≥ `MEMBER` |
| 6 | `REVIEWING` | `REJECTED` | `reject` | 写 `reject_reason`（必填） | `requirement:reject` | ≥ `MEMBER` |
| 7 | `REJECTED` | `SUBMITTED` | `resubmit` | 清空 `reject_reason`；**要求 `project_id` 非空** | `requirement:submit` | ≥ `MEMBER` |
| 8 | `APPROVED` | `IN_PROGRESS` | `start` | 无（仅状态） | `requirement:update` | ≥ `MEMBER` |
| 9 | `IN_PROGRESS` | `DONE` | `complete` | 写 `completed_at`；**要求所有子需求为 `DONE`/`CANCELLED`** | `requirement:update` | ≥ `MEMBER` |
| 10 | `DONE` | `IN_PROGRESS` | `reopen` | 清空 `completed_at`；**二次确认** | `requirement:update` | ≥ `MEMBER` |
| 11 | `DRAFT`/`SUBMITTED`/`REVIEWING`/`REJECTED`/`APPROVED`/`IN_PROGRESS` | `CANCELLED` | `cancel` | 写 `cancelled_at` + `cancelled_reason`（必填）；**二次确认**；可 `cascadeCancel` | `requirement:cancel` | ≥ `MEMBER` |

**表中没有的组合一律拒绝**：`REQUIREMENT_STATUS_TRANSITION_INVALID`（409）。

### 3.3 「先校验状态，再产生副作用」的实现约束

**命令服务的结构（不可调换）**：

```java
// 以 approve 为例（RequirementWorkflowCommandService）
@Transactional
public RequirementSnapshot approve(long requirementId, ApproveRequirementCommand cmd) {
    long tenantId = TenantContext.requireId();

    // ① 加载聚合 + 可见性判定（不可见 → 404）
    RequirementAccess access = accessGuard.requireVisible(requirementId);
    Requirement requirement = access.requirement();

    // ② 状态机校验（**在任何副作用之前**）
    requirement.getStatus().requireTransitionTo(APPROVED);

    // ③ 其它不变式校验（四眼原则 → 409）
    reviewPolicy.requireCanApprove(requirement, access.actor());

    // ④ 执行变更（改聚合；聚合内部返回 ChangeSet）
    ChangeSet changeSet = requirement.approve(access.actor(), Instant.now());

    // ⑤ 持久化（乐观锁）
    requirementRepository.update(requirement);

    // ⑥ 发布领域事件（AFTER_COMMIT）
    CommandSupport.publish(eventPublisher, requirement.pullEvents());

    // ⑦ 写审计（**持久化之后**）
    CommandSupport.audit(auditPublisher, "requirement", "requirement.approve",
            String.valueOf(requirementId), true, auditDetail(access));

    // ⑧ 写变更记录（同一事务）
    changeLogRepository.append(tenantId, requirementId, changeSet, access.auditRole());

    return RequirementSnapshot.from(requirement);
}
```

**每一步「如果顺序反了会怎样」**（这是本节的价值所在）：

| 若把某步提前 | 后果 |
|---|---|
| 把 ③ 提到 ② 之前 | 一个非法状态的需求会先做四眼校验——**错误码变成「四眼原则」而不是「状态非法」**，用户看到的提示是错的 |
| 把 ④ 提到 ② 之前 | **M05 踩过的坑**：跳步也能生效（`DRAFT` 的需求被改成 `APPROVED`，因为「改成 APPROVED」这一步执行了，只是后面抛异常——若异常被吞掉或事务边界写错，状态就落库了） |
| 把 ⑦ 提到 ⑤ 之前 | 事务回滚时审计已落库（**假审计**），而 M05 的审计是不可变的，无法撤销 |
| 把 ⑧ 提到 ⑤ 之前 | 同上，变更记录会出现「不存在」的变更 |
| 把 ⑥ 提到 ⑤ 之前 | 事件在事务提交前发布——`@ApplicationModuleListener` 是 `AFTER_COMMIT` 的，Spring 会缓冲它；但若事件被同步监听（非 `@ApplicationModuleListener`），监听方会读到**未提交的数据** |

### 3.4 四眼原则（`RequirementReviewPolicy`）

```java
public class RequirementReviewPolicy {

    /**
     * 校验「当前操作人可以批准/驳回这条需求」。
     *
     * <p>四眼原则：需求创建者不能批准自己创建的需求。
     *
     * @throws NexoraException 违反四眼原则
     */
    public void requireCanReview(Requirement requirement, RequirementActor actor) {
        Long creatorEmployeeId = requirement.getCreatedByEmployeeId();

        // 创建者无法判定（没有员工档案，例如平台管理员代建）→ 放行，但审计里已记 highRisk
        if (creatorEmployeeId == null) {
            return;
        }
        // 操作人没有员工档案 → 无法比对，放行（同上）
        if (actor.employeeId() == null) {
            return;
        }
        if (creatorEmployeeId.equals(actor.employeeId())) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_SELF_REVIEW_FORBIDDEN,
                    "不能评审自己创建的需求（创建者：员工 " + creatorEmployeeId + "）");
        }
    }
}
```

| 项 | 内容 |
|---|---|
| 适用动作 | `approve` / `reject`（**不含** `submit` / `start-review`——它们不是「批准」） |
| **治理者是否豁免** | **不豁免**（`01-module-design.md` §4.7）。四眼原则是**内控规则**，不是权限规则 |
| 唯一例外 | 创建者已离职（员工 `INACTIVE`）+ 无人可批 → 治理者代批，**必须二次确认 + `highRisk = true` 审计**（§3.5） |
| 豁免判定在哪 | **不在本类**，在命令服务（因为「创建者是否已离职」需要查 M02）。本类只回答「是不是同一个人」 |
| 为什么不用异常表达「例外」 | 「创建者已离职」是**业务状态**，不是「违反规则的例外」。命令服务用 `if` 判断后**走另一条命令路径**（`approveAsGovernor`），而不是在本类里开一个 `allowSelfReview` 开关——后者会让调用方有机会误传 |

### 3.5 治理者代批（唯一例外通道）

```text
条件（三者全部满足）：
  ① 操作人的数据范围为 ALL（治理者）—— 来自 ProjectVisibilityFacade.visibleProjects().unrestricted()
  ② 需求的 createdByEmployeeId 对应的员工**已离职**（M02 EmployeeSnapshot.status = "RESIGNED"）
     或 createdByEmployeeId 为 null 且 createdBy 对应的账号**已不存在**
  ③ 请求带 confirmed = true

动作：
  → 状态流转与普通 approve 相同
  → 审计：action = "requirement.approve-as-governor"，highRisk = true，detail.asRole = "GOVERNOR"
  → 变更记录：as_role = "GOVERNOR"
  → WARN 日志 + 指标 requirement.governor.approve
```

**为什么条件 ② 必须查 M02 而不能只靠「治理者说了算」**：

| 若治理者可以任意代批 | 后果 |
|---|---|
| 「创建者已离职」这个条件形同虚设 | 治理者可以代批任何人的需求，四眼原则彻底失效 |
| **必须有一个客观的、可验证的条件** | 「创建者已离职」是可查证的（M02 的 `EmployeeSnapshot.status`），且它确实会导致死锁（离职的人不可能来批） |

> **⚠️ 2026-09-21 查证修正（字段名写错了）**：本节原写 `EmployeeSnapshot.status = INACTIVE`，
> **该取值不存在**。核对结果（一手来源）：
>
> | 项 | 事实 | 来源 |
> |---|---|---|
> | 员工状态枚举 | **`PENDING` / `ACTIVE` / `RESIGNED` / `DISABLED`** —— **没有 `INACTIVE`** | `backend/modules/Nexora_Organization/src/main/java/com/nexora/organization/domain/model/EmployeeStatus.java:23-34` |
> | `EmployeeSnapshot` 字段 | `id, tenantId, organizationId, userId, employeeNo, name, email, phone, positionId, **status**, **active**, hiredAt, **resignedAt**, primaryDepartmentId, primaryDepartmentPath` —— **没有 `resigned` 字段** | `.../organization/api/EmployeeSnapshot.java:38-53` |
> | 语义 | `status` 是 `String`（**不是枚举**，所以写错字符串**不会编译失败**）；`active` = 「当前是否在职（状态为 `ACTIVE`）」 | `EmployeeSnapshot.java:30-31`、`:48-49` |
>
> **因此条件 ② 必须写为 `status == "RESIGNED"`**（或语义更直接的 **`!active`**）。
> **注意这是「静默失效」型缺陷**：`"INACTIVE"` 与 `"RESIGNED"` 类型上等价，
> 写错**编译通过、测试若不断言也通过**，运行时例外通道**永远不触发**，需求被永久卡在评审环节且**无任何报错**。
> 完整核对记录见 `10-open-questions.md` §6 E2。

**M02 不可用时代批怎么办**：**拒绝**（`REQUIREMENT_ORGANIZATION_UNAVAILABLE`，503）。
理由：无法验证条件 ② 就不能开例外通道。**「宁可需求卡住，也不能让内控静默失效」**。

> **这条与「读可降级、写必须失败」一致**：代批是**写**，且是**开例外通道的写**。

---

## 4. 聚合：`RequirementComment`

### 4.1 属性

| 属性 | 类型 | 可空 | 说明 |
|---|---|:---:|---|
| `id` | `long` | ❌ | 主键 |
| `tenantId` | `long` | ❌ | 租户隔离 |
| `requirementId` | `long` | ❌ | 所属需求 |
| `content` | `String` | ❌ | Markdown 纯文本，1–4000 字符 |
| `parentCommentId` | `Long` | ✅ | 回复的评论（**只支持一级回复**，见 §4.3） |
| `createdAt` / `createdBy` | `Instant` / `String` | ❌ / ✅ | |
| `deletedAt` / `deletedBy` | `Instant` / `String` | ✅ / ✅ | **软删除**（见 §4.2） |

### 4.2 评论为什么软删除

| 理由 | 说明 |
|---|---|
| 讨论的上下文会断裂 | 「@张三 这个方案我不同意」被删后，后面「同意张三」的回复会变得莫名其妙 |
| 审计与变更记录可对照 | 审计里记了 `requirement.comment.delete`，若评论行被物理删除，审计指向一个不存在的 id |
| 与 M05 的「不可变」思路一致 | 但评论**是业务内容**（用户有权撤回），所以用**软删除**而不是「不可变」 |

**软删除的表现**：列表里显示为「该评论已删除」（占位），内容不返回。

### 4.3 为什么只支持一级回复

| 方案 | 问题 |
|---|---|
| 无限嵌套 | 前端渲染复杂度爆炸；且深层回复在移动端几乎不可读 |
| 一级回复（本稿） | `parentCommentId` 只能指向**顶层评论**（`parent_comment_id IS NULL` 的行）。回复的回复**仍然挂在同一个顶层评论下**，按时间排序 |
| 库层如何表达 | CHECK 无法表达「父的父必须为 NULL」。应用层校验 + **查询时按 `COALESCE(parent_comment_id, id)` 分组** |

```sql
-- 评论列表（按顶层评论分组，回复跟在后面）
SELECT * FROM project.requirement_comment
 WHERE tenant_id = ? AND requirement_id = ? AND deleted_at IS NULL
 ORDER BY COALESCE(parent_comment_id, id), created_at;
```

> **`COALESCE(parent_comment_id, id)` 是「一级回复」的关键**：
> 顶层评论的 `parent_comment_id` 为 `NULL`，用自身 `id` 作为分组键；
> 回复用它指向的顶层评论 `id` 作为分组键。**同一个分组键的评论按时间排序**，
> 于是「顶层评论 + 它的所有回复」自然相邻。

---

## 5. 聚合：`RequirementAttachment`

### 5.1 属性与状态机

| 属性 | 类型 | 可空 | 说明 |
|---|---|:---:|---|
| `id` | `long` | ❌ | 主键 |
| `tenantId` | `long` | ❌ | |
| `requirementId` | `long` | ❌ | |
| `fileName` | `String` | ❌ | 文件名（**不允许路径分隔符**） |
| `fileSize` | `long` | ❌ | 字节，`1 .. 104857600`（100MB） |
| `contentType` | `String` | ✅ | MIME 类型 |
| `storageKey` | `String` | ❌ | 外部对象键（**不是 URL**） |
| `uploadStatus` | `AttachmentStatus` | ❌ | `PENDING` / `READY` / `FAILED` |
| `createdAt` / `createdBy` | `Instant` / `String` | ❌ / ✅ | |

```text
PENDING ──confirm──▶ READY
   │
   └──fail──▶ FAILED ──retry──▶ PENDING
```

| 流转 | 谁触发 | 说明 |
|---|---|---|
| `PENDING → READY` | 前端直传完成后回调 `PATCH /attachments/{id}` 带 `uploadStatus = READY` | **M07 不校验对象是否真的存在**（那需要 M19）。这是一个**已知的信任缺口** |
| `PENDING → FAILED` | 同上，带 `FAILED` | |
| `FAILED → PENDING` | 重试（前端重新走上传流程） | |

**「不校验对象存在」的诚实标注**：

| 项 | 说明 |
|---|---|
| 缺口 | 前端可以回调 `READY` 但实际没上传。此时列表显示「可下载」，点击后 404 |
| 为什么接受 | ① M19 Storage 未交付，M07 **没有能力**校验；② 这个缺口的影响是「某个附件下载失败」，不是安全问题（`storage_key` 是随机生成的，猜不到） |
| 缓解 | `upload_status = 'PENDING'` 超过 24 小时（配置项）的附件，定时任务（若存在）标记为 `FAILED`。**第一阶段不做定时任务**，前端对 `PENDING` 显示「处理中」 |

### 5.2 `storage_key` 的约束（**不允许是 URL**）

```sql
CONSTRAINT ck_requirement_attachment_key_format
    CHECK (storage_key ~ '^[A-Za-z0-9][A-Za-z0-9/_.-]{0,510}$')
```

| 项 | 说明 |
|---|---|
| 为什么禁止 `:` | 含 `:` 的字符串可能是 `https://...`（带签名）或 `file://...`（本地路径）。前者是**凭据持久化**（§57），后者是**路径穿越** |
| 为什么允许 `/` | 对象存储的键通常是分层路径（`tenant/12/req/45/uuid.pdf`） |
| 为什么不允许 `..` | 正则里没有 `..` 的显式禁止，但 `^[A-Za-z0-9]` 开头 + 字符集限定使得 `..` **可以**出现在中间（如 `a/../b`）。**应用层额外校验**（值对象构造时拒绝包含 `..` 的段） |

> **与 M06 的 `project_doc_link.url` 的对比**：M06 用 `CHECK (url ~* '^https?://')` **要求**它是 URL；
> M07 用 `CHECK (storage_key !~ ':')`（通过字符集）**禁止**它是 URL。
> **同一个「外部资源引用」的概念，两个模块的约束方向相反**——因为
> M06 的链接**是**用户提供的 URL（要点击跳转），M07 的键**是**对象存储的内部标识（要拼接后使用）。
> 这是「约束要跟着语义走，不能照抄」的又一处实例。

---

## 6. 聚合：`RequirementChangeLog`（**只追加、不可变**）

### 6.1 属性

| 属性 | 类型 | 可空 | 说明 |
|---|---|:---:|---|
| `id` | `long` | ❌ | 主键 |
| `tenantId` | `long` | ❌ | |
| `requirementId` | `long` | ❌ | |
| `changeType` | `ChangeType` | ❌ | `FIELD` / `STATUS` / `HIERARCHY` / `LINK` |
| `fieldName` | `String` | ✅ | `changeType = FIELD` 时必填 |
| `oldValue` | `String` | ✅ | ≤ 512 字符 |
| `newValue` | `String` | ✅ | ≤ 512 字符 |
| `operatorId` | `String` | ❌ | **账号标识**（与 `created_by` 同空间） |
| `operatorEmployeeId` | `Long` | ✅ | **员工标识**（可为空） |
| `asRole` | `String` | ❌ | `OWNER` / `MEMBER` / `VIEWER` / `GOVERNOR` / `SYSTEM` |
| `changedAt` | `Instant` | ❌ | |

### 6.2 为什么是**只追加**（没有任何 `update` / `delete` 方法）

| 理由 | 说明 |
|---|---|
| 它是「历史」，历史不能被改写 | 与 M05 的审计记录同一思路 |
| 仓储接口**不提供** `update` / `delete` | 与 M05 的 `AuditLogRepository` 同一做法：**用接口形状强制不可变** |
| 需求的物理删除会级联删除它 | `ON DELETE CASCADE`——因为「需求不存在了，它的历史也不存在了」是合理的（与审计**不同**：审计必须在被审计对象消失后仍然存在） |

> **「审计要留存、变更记录可随需求删除」是一个容易被质疑的取舍**：
> 判据是**「记录服务于谁」**。审计服务于**合规**（「谁在什么时候做了什么」必须可查，
> 即使对象已删除）；变更记录服务于**业务用户**（在需求详情页看历史），
> 需求被物理删除后，没有页面能展示这些记录。
> 而且本稿**不提供物理删除**（`01-module-design.md` §14 D11），
> 所以 `ON DELETE CASCADE` 在正常路径下**永远不会触发**——它是给「运维直连库」准备的兜底。

### 6.3 `ChangeSet`（值对象，由聚合产生）

```java
/**
 * 一次命令产生的字段级变更集合。
 *
 * <p>由<strong>聚合自己</strong>产生，而不是命令服务对比新旧对象——
 * 后者需要再查一次旧值（两次读之间可能被改），且容易漏字段。
 */
public record ChangeSet(List<FieldChange> changes) {

    public record FieldChange(
            String fieldName,
            String oldValue,     // 已脱敏：正文与自定义字段的值不写
            String newValue) {
    }

    public static ChangeSet empty() { return new ChangeSet(List.of()); }
    public boolean isEmpty() { return changes.isEmpty(); }
}
```

**聚合产生 `ChangeSet` 的方式**（不依赖反射，不依赖「新旧对象对比」）：

```java
public ChangeSet updateBasicInfo(RequirementEditor editor) {
    List<FieldChange> changes = new ArrayList<>();
    if (editor.title() != null && !editor.title().equals(this.title.value())) {
        changes.add(new FieldChange("title", this.title.value(), editor.title()));
        this.title = new RequirementTitle(editor.title());
    }
    if (editor.priority() != null) {
        String old = this.priority == null ? null : this.priority.code();
        if (!editor.priority().equals(old)) {
            changes.add(new FieldChange("priority", old, editor.priority()));
            this.priority = new RequirementPriority(editor.priority());
        }
    }
    if (editor.description() != null) {
        // **正文不进变更记录**（01-module-design.md §4.6.2）
        changes.add(new FieldChange("description", null, null));
        this.description = editor.description();
    }
    ...
    return new ChangeSet(changes);
}
```

| 项 | 说明 |
|---|---|
| 为什么不用反射自动 diff | 反射 diff 会**无法区分「未传」与「传了 null」**，且会把自定义字段的值也 diff 出来（而那是被禁止的） |
| 为什么 `description` 的 `oldValue`/`newValue` 都是 `null` | 正文可能几千字，写进 `varchar(512)` 会被截断，截断后的「旧值」比没有更误导（`01-module-design.md` §4.6.2） |
| 空变更怎么办 | `ChangeSet.isEmpty()` → **不写任何变更记录行**。否则每次「打开详情页再保存」都会产生一堆空记录 |

### 6.4 状态变更的记录方式

```java
public ChangeSet transitionTo(RequirementStatus target, Instant now) {
    RequirementStatus from = this.status;
    this.status.requireTransitionTo(target);      // ← 先校验
    this.status = target;                          // ← 再改
    applyStatusTimestamps(target, now);
    return new ChangeSet(List.of(
            new FieldChange("status", from.name(), target.name())));
}
```

**`changeType = STATUS`** 的行由命令服务从 `ChangeSet` 里的 `fieldName = "status"` 识别并改写类型：

| `ChangeSet` 里的字段 | 写入 `change_type` |
|---|---|
| `fieldName = "status"` | `STATUS` |
| `fieldName = "parentId"` / `"path"` / `"depth"` | `HIERARCHY` |
| `fieldName = "projectId"` | `LINK` |
| 其它 | `FIELD` |

> **为什么不让聚合直接产生 `changeType`**：`changeType` 是**展示分类**（前端「历史」标签页按类型分组），
> 而聚合只应该知道「哪个字段变了」。分类规则放在**一处**（命令服务里的映射函数），
> 避免每个聚合方法都要记得传对类型。

---

## 7. 聚合：`RequirementTemplate`

### 7.1 属性

| 属性 | 类型 | 可空 | 说明 |
|---|---|:---:|---|
| `id` | `long` | ❌ | 主键 |
| `tenantId` | `long` | ❌ | |
| `projectId` | `Long` | ✅ | **`NULL` = 租户级模板**（全租户可用） |
| `name` | `String` | ❌ | 模板名，1–128 字符 |
| `description` | `String` | ✅ | 模板说明（**不是需求的正文模板**，见 §7.3） |
| `defaultType` | `RequirementType` | ✅ | 默认类型 |
| `defaultPriority` | `String` | ✅ | 默认优先级（M04 `PRIORITY` code） |
| `defaultOwnerEmployeeId` | `Long` | ✅ | 默认负责人 |
| `defaultDueOffsetDays` | `Integer` | ✅ | **相对创建日的偏移**（0–365），不是绝对日期 |
| `defaultCustomFields` | `Map<Long, String>` | ✅ | `{定义id: 值}`，存为 `jsonb` |
| `enabled` | `boolean` | ❌ | 停用后不出现在「从模板创建」的下拉里 |
| `version` | `long` | ❌ | 乐观锁 |
| 审计字段 | | | |

### 7.2 唯一性：`project_id` 为 `NULL` 时的部分唯一索引

```sql
-- 项目级模板：同项目内名字唯一
CREATE UNIQUE INDEX uk_requirement_template_project
    ON project.requirement_template (tenant_id, project_id, name)
    WHERE project_id IS NOT NULL;

-- 租户级模板：同租户内名字唯一
CREATE UNIQUE INDEX uk_requirement_template_tenant
    ON project.requirement_template (tenant_id, name)
    WHERE project_id IS NULL;
```

**为什么必须用两个部分唯一索引而不是一个复合唯一约束**：

| 若用 `UNIQUE (tenant_id, project_id, name)` | 后果 |
|---|---|
| `project_id` 为 `NULL` 时 | SQL 标准里 **`NULL` 不等于 `NULL`**，因此 `(1, NULL, '默认模板')` 可以插入**任意多条**。复合唯一约束对租户级模板**完全失效** |
| **这是 SQL 三值逻辑的经典陷阱** | 「唯一约束里的 NULL 不参与比较」这件事**不会报错**，只会表现为「租户级模板可以重名」 |

> **本模块有两个地方要处理「可空列参与唯一性」**：
> ① 模板（本节）；② 需求编码（`(tenant_id, code)`，`code` 非空，无此问题）。
> `09-test-plan.md` §3.9 用一条专门的用例锁住本节的部分唯一索引。

### 7.3 模板**不存**正文模板（`01-module-design.md` §4.4.1）

| 存 | 不存 |
|---|---|
| 类型 / 优先级 / 负责人 / 截止偏移 / 自定义字段默认值 | 需求正文（`description`）的 Markdown 骨架 |

**理由**：正文骨架是**内容规范**，属知识库范畴（实施文档未规划文档模块，M06 已查证）。
若把骨架存进模板，就会引出「骨架里的占位符怎么替换」「骨架怎么版本化」等一串问题，
而这些问题没有对应的模块来承接。

**`defaultDueOffsetDays` 为什么是偏移而不是绝对日期**：

| 方案 | 问题 |
|---|---|
| 绝对日期（`dueDate`） | 模板会「过期」——一个 2026 年建的模板，2027 年用它创建的需求截止日期还是 2026 年 |
| **相对偏移（本稿）** | 「提交后 14 天内完成」这样的规则可以表达 |

---

## 8. 层级结构（跨聚合的领域规则）

### 8.1 树的操作清单与它们的一致性边界

| 操作 | 影响的聚合 | 事务边界 |
|---|---|---|
| 创建根需求 | 1（自己） | 单聚合 |
| 创建子需求 | 2（自己 + 父的「子计数」？**没有子计数**） | 单聚合（只需读父校验） |
| 移动需求 | **1 + N（自己 + 全部后代）** | **同一事务**，`01-module-design.md` §4.2.4 |
| 完成需求 | 1 + 读全部直接子需求 | 单聚合（只读子需求做校验） |
| 取消需求（级联） | 1 + N（自己 + 未终态的后代） | 同一事务 |
| 删除需求 | 1 + N（级联删除，`ON DELETE CASCADE`） | 同一事务（库层级联） |

**「没有子计数列」是刻意的**：与 M06 的「没有 `member_count`」同一理由
（M06 `03-database-design.md` §3.2）——派生计数会与真实数据漂移，
且需要跨聚合事务更新。列表页需要「子需求数」时用**子查询**。

### 8.2 `RequirementHierarchyPolicy`（**层级规则的唯一实现**）

```java
public class RequirementHierarchyPolicy {

    private final int maxDepth;             // 配置项 requirement.tree.max-depth，默认 2
    private final int maxChildren;          // 配置项 requirement.children.max-count，默认 100

    /**
     * 校验「把 moving 移到 newParent 下」是否合法。
     *
     * <p><strong>不抛异常</strong>：返回失败原因，由命令服务翻译成错误码。
     * 理由：本方法有 4 种失败原因，而它们对应<strong>不同的错误码</strong>
     * （环检测 409 / 树深 409 / 跨项目 409 / 子数超限 409），
     * 用异常表达会让调用方只能拿到一个笼统的码。
     *
     * @return 校验结果
     */
    public HierarchyCheckResult checkMove(
            Requirement moving, Long newParentId, Requirement newParent) {

        // ① 不能成为自己的父
        if (newParentId != null && newParentId.equals(moving.getId())) {
            return HierarchyCheckResult.fail(
                    RequirementErrorCode.REQUIREMENT_HIERARCHY_SELF_PARENT,
                    "不能把需求移到自己下面");
        }

        // ② 新父不能在自己的子树内（环检测）
        if (newParent != null && moving.getPath().isAncestorOf(newParent.getPath())) {
            return HierarchyCheckResult.fail(
                    RequirementErrorCode.REQUIREMENT_HIERARCHY_CYCLE,
                    "不能把需求移到自己的子需求下面（会形成环）");
        }

        // ③ 树深不超过上限
        int newDepth = newParent == null ? 0 : newParent.getDepth() + 1;
        if (newDepth > maxDepth) {
            return HierarchyCheckResult.fail(
                    RequirementErrorCode.REQUIREMENT_TREE_DEPTH_EXCEEDED,
                    "树深超过上限 " + maxDepth);
        }

        // ④ 移动后的子树最深层不能超过上限
        //    （moving 自己可能是浅的，但它的后代会被一并下移）
        int subtreeHeight = moving.getSubtreeHeight();   // 由 path 与后代的 path 推导，或单独查询
        if (newDepth + subtreeHeight > maxDepth) {
            return HierarchyCheckResult.fail(
                    RequirementErrorCode.REQUIREMENT_TREE_DEPTH_EXCEEDED,
                    "移动后子树最深层将超过上限 " + maxDepth);
        }

        // ⑤ 跨项目移动禁止（01-module-design.md §14 D5）
        if (newParent != null && !Objects.equals(moving.getProjectId(), newParent.getProjectId())) {
            return HierarchyCheckResult.fail(
                    RequirementErrorCode.REQUIREMENT_HIERARCHY_CROSS_PROJECT,
                    "子需求必须与父需求属于同一项目");
        }

        // ⑥ 新父的子需求数不超上限
        if (newParent != null && newParent.getChildCount() >= maxChildren) {
            return HierarchyCheckResult.fail(
                    RequirementErrorCode.REQUIREMENT_CHILDREN_LIMIT_EXCEEDED,
                    "父需求的子需求数已达上限 " + maxChildren);
        }

        return HierarchyCheckResult.ok(newDepth);
    }

    /**
     * 校验「完成父需求」时所有子需求是否都已终态。
     */
    public void requireChildrenDone(List<Requirement> children) {
        List<Requirement> notDone = children.stream()
                .filter(c -> c.getStatus() != DONE && c.getStatus() != CANCELLED)
                .toList();
        if (!notDone.isEmpty()) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_CHILDREN_NOT_DONE,
                    "还有 " + notDone.size() + " 个子需求未完成或未取消");
        }
    }
}
```

**③ 与 ④ 的区别（一个容易漏的点）**：

```text
场景：maxDepth = 2
  A (depth 0)
   └─ B (depth 1)
       └─ C (depth 2)

  把 A 移到 B 下：
    ③ newDepth = B.depth + 1 = 2 ≤ 2 → 通过 ✅
    ④ subtreeHeight(A) = 2（A 到 C 的距离）
       newDepth + subtreeHeight = 2 + 2 = 4 > 2 → 拒绝 ✅
    → 只检查 ③ 会让 C 变成 depth 4，**静默突破树深上限**
```

> **这是「只校验被移动节点本身、忘了校验子树」的典型缺陷**。
> 它在手工测试里**看不出来**（手工测试通常只建一层就移），
> 只在「深层子树被移到深层位置」时暴露。`09-test-plan.md` §2.3 用专门用例锁住。

### 8.3 子需求的 `path` 更新（**前缀替换**）

```sql
-- 移动需求 45（旧前缀 '/12/45/'）到需求 78 下（新前缀 '/12/7/78/45/'）
-- ② 改所有后代（**带尾斜杠，不误伤 '/12/450/'**）
UPDATE project.requirement
   SET path  = :newPrefix || substring(path FROM length(:oldPrefix) + 1),
       depth = depth + :depthDelta,
       version = version + 1          -- ← 乐观锁也要递增（否则并发检测失效）
 WHERE tenant_id = :tenantId
   AND path LIKE :oldPrefix || '%'
   AND id <> :movingId;
```

| 项 | 说明 |
|---|---|
| **必须带尾斜杠** | `LIKE '/12/45/%'`。不带尾斜杠（`'/12/45%'`）会误伤 `/12/450/` 的子树——**把无关的需求的 path 改坏**，而这类损坏**不报错**，只在后续查询时表现为「某些需求从树里消失了」 |
| **`version` 必须递增** | 前缀替换是**批量写**。若不递增 `version`，一个并发的「改这个子需求标题」请求会带着旧的 `version` 更新成功（**乐观锁失效**） |
| **`id <> :movingId`** | 被移动的节点自己单独更新（它的 `parent_id` 也要改） |
| **`depth` 的增量** | `:depthDelta = newDepth - oldDepth`。所有后代加同一个增量 |
| **为什么不用 `SET path = replace(path, oldPrefix, newPrefix)`** | `replace` 会**替换所有出现**（不只前缀）。虽然路径里出现两次同一子串的概率极低，但「极低」不是「不可能」——**用前缀拼接是精确的** |

**「为什么不在 SQL 里拼 `LIKE` 的通配符」**（与 M06 的同一纪律）：

> 前缀字符串（含尾斜杠）由 `RequirementPath.subtreePrefix()` 在 **Java 里**给出，
> SQL 只做 `LIKE :prefix || '%'`。**「必须带尾斜杠」这条规则留在 Java 里可以写单测**，
> 放在 SQL 拼接里则只能靠集成测试发现（而集成测试的数据往往不包含「编号相邻」的边界）。

---

## 9. 领域服务

### 9.1 `RequirementStatusPolicy`（**状态机的唯一实现**）

```java
public class RequirementStatusPolicy {

    /**
     * 合法流转表（**唯一可信来源**，与 01-module-design.md §4.3.2 逐行对应）。
     *
     * <p>用 Set 而不是 Map&lt;Status, Set&lt;Status&gt;&gt;：一张平铺的边集
     * 更容易与文档表格逐行对照（文档表格的每一行就是这里的一个元素）。
     */
    private static final Set<Transition> ALLOWED = Set.of(
            new Transition(DRAFT,       SUBMITTED,   "submit"),
            new Transition(SUBMITTED,   REVIEWING,   "start-review"),
            new Transition(SUBMITTED,   APPROVED,    "approve"),
            new Transition(SUBMITTED,   REJECTED,    "reject"),
            new Transition(REVIEWING,   APPROVED,    "approve"),
            new Transition(REVIEWING,   REJECTED,    "reject"),
            new Transition(REJECTED,    SUBMITTED,   "resubmit"),
            new Transition(APPROVED,    IN_PROGRESS, "start"),
            new Transition(IN_PROGRESS, DONE,        "complete"),
            new Transition(DONE,        IN_PROGRESS, "reopen"),
            new Transition(DRAFT,       CANCELLED,   "cancel"),
            new Transition(SUBMITTED,   CANCELLED,   "cancel"),
            new Transition(REVIEWING,   CANCELLED,   "cancel"),
            new Transition(REJECTED,    CANCELLED,   "cancel"),
            new Transition(APPROVED,    CANCELLED,   "cancel"),
            new Transition(IN_PROGRESS, CANCELLED,   "cancel"));

    /**
     * 校验流转合法。
     *
     * @throws NexoraException 流转非法
     */
    public void requireTransition(RequirementStatus from, RequirementStatus to) {
        if (!ALLOWED.contains(new Transition(from, to, null))) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_STATUS_TRANSITION_INVALID,
                    "不允许从 " + from + " 流转到 " + to);
        }
    }

    /** 某状态下允许的动作清单（供前端渲染按钮，**唯一的动作清单来源**）。 */
    public Set<String> allowedActions(RequirementStatus status) {
        return ALLOWED.stream()
                .filter(t -> t.from() == status)
                .map(Transition::action)
                .collect(Collectors.toUnmodifiableSet());
    }
}
```

**`Transition` 的相等性**：`record Transition(RequirementStatus from, RequirementStatus to, String action)`
的默认 `equals` **包含 `action`**，因此 `Set.contains(new Transition(from, to, null))` **永远返回 false**。

**这是一个真实的实现陷阱**，必须在 `Transition` 里显式重写：

```java
public record Transition(RequirementStatus from, RequirementStatus to, String action) {
    /** 只按 (from, to) 比较——action 是附带的说明，不参与相等性。 */
    @Override
    public boolean equals(Object o) {
        return o instanceof Transition other
                && from == other.from && to == other.to;
    }

    @Override
    public int hashCode() {
        return Objects.hash(from, to);
    }
}
```

> **若不重写会怎样**：`requireTransition` 会**拒绝所有流转**（因为 `contains` 恒为 `false`）。
> 这是「失败方向指向更严」——不会造成越权，但会让功能完全不可用，
> 且**错误信息是「不允许从 DRAFT 流转到 SUBMITTED」**，看起来像流转表配错了，
> 而实际上是 `equals` 的问题。**这类 bug 的排查成本极高**，因此写进文档。

**`allowedActions` 为什么放在领域服务里**：

| 项 | 说明 |
|---|---|
| 前端需要「当前状态下有哪些按钮」 | 若前端自己维护一份流转表，就会与后端漂移（M06 已就「菜单与路由守卫必须同源」立过规矩） |
| **接口** | `GET /api/v1/requirements/{id}` 的响应里带 `allowedActions: ["approve", "reject", "cancel"]` |
| **唯一来源** | 后端从 `ALLOWED` 推导，前端直接用。**前端不判断状态** |

### 9.2 `RequirementHierarchyPolicy`（**层级规则的唯一实现**）

见 §8.2。要点：

| 规则 | 失败错误码 |
|---|---|
| 不能成为自己的父 | `REQUIREMENT_HIERARCHY_SELF_PARENT` |
| 新父不能在自己的子树内（环） | `REQUIREMENT_HIERARCHY_CYCLE` |
| 树深不超过上限（含子树最深层） | `REQUIREMENT_TREE_DEPTH_EXCEEDED` |
| 子需求必须与父同项目 | `REQUIREMENT_HIERARCHY_CROSS_PROJECT` |
| 子需求数不超过上限 | `REQUIREMENT_CHILDREN_LIMIT_EXCEEDED` |
| 完成父需求时子需求必须终态 | `REQUIREMENT_CHILDREN_NOT_DONE` |

**为什么返回结果对象而不是抛异常**：§8.2 的注释已说明——6 种失败原因对应 6 个错误码，
异常只能表达一个。**这是「领域服务返回结果、应用层翻译错误」的典型形态**。

### 9.3 `RequirementReviewPolicy`（**四眼原则的唯一实现**）

见 §3.4。要点：

| 规则 | 失败错误码 |
|---|---|
| 创建者不能批准/驳回自己创建的需求 | `REQUIREMENT_SELF_REVIEW_FORBIDDEN` |

**「创建者已离职」的例外不在本类**（§3.5）——它需要查 M02，属于**应用层编排**。

### 9.4 `RequirementAccessPolicy`（**项目角色 + 治理者判定的唯一实现**）

```java
/**
 * 需求访问策略：项目角色与治理者的判定。
 *
 * <p><strong>本类不做可见性判定</strong>——可见性由 M06 的
 * {@code ProjectVisibilityFacade} 决定（01-module-design.md §4.1）。
 * 本类只回答「在一个<b>已经可见</b>的项目里，这个人能不能做这件事」。
 *
 * <p><strong>治理者规则继承自 M06</strong>（M06 的决策 D78）：
 * 数据范围为 {@code ALL} 的调用方在项目内等同 {@code OWNER}。
 * 唯一的例外是四眼原则（{@link RequirementReviewPolicy}）——
 * 治理者<b>不豁免</b>内控规则（01-module-design.md §4.7）。
 */
public class RequirementAccessPolicy {

    public void requireAtLeast(RequirementActor actor, ProjectRole required) {
        if (actor.governor() || actor.projectRole().atLeast(required)) {
            return;
        }
        throw new NexoraException(
                RequirementErrorCode.REQUIREMENT_PROJECT_ROLE_INSUFFICIENT,
                "需要项目角色 " + required + "，当前为 " + actor.projectRole());
    }
}
```

**`ProjectRole` 从哪来**：M06 的 `ProjectQueryFacade.projectRoleOf(tenantId, projectId, employeeId)`
返回 `String`（**不是枚举**，M06 的决策 D61）。

**M07 必须自己处理「未知角色值」**：

```java
// 把 M06 返回的 String 转成 M07 自己的枚举（**不在 api 包之间共享枚举**）
private ProjectRole parseRole(String role) {
    if (role == null) return ProjectRole.NONE;         // 不是成员
    return switch (role) {
        case "OWNER"  -> ProjectRole.OWNER;
        case "MEMBER" -> ProjectRole.MEMBER;
        case "VIEWER" -> ProjectRole.VIEWER;
        default -> ProjectRole.NONE;                    // ← 未知值当作「不是成员」
    };
}
```

| 项 | 说明 |
|---|---|
| **为什么 M07 有自己的 `ProjectRole` 枚举** | M06 的 `com.nexora.project.api.ProjectRole` **是**对外契约（M06 文档 §7.1 列了它），理论上可以引用。但 M06 的 `projectRoleOf` **刻意返回 `String`**（决策 D61，理由：「M08 因为 M06 加了一个角色值而编译失败是不必要的耦合」）。**M07 尊重这个决定**：自己定义枚举，未知值 fail-closed |
| **未知值为什么是 `NONE` 而不是 `MEMBER`** | 失败方向必须指向更严。若 M06 将来加了 `GUEST` 角色，M07 把 `GUEST` 当作 `MEMBER` 会**越权**；当作 `NONE` 只是「GUEST 不能操作需求」（过严，且会立刻被发现） |
| **`governor` 从哪来** | `ProjectVisibilityFacade.visibleProjects(...).unrestricted()`——即数据范围为 `ALL` |

### 9.5 `RequirementCodePolicy`（**编码生成**）

```java
public class RequirementCodePolicy {

    private static final String PREFIX = "REQ";
    private static final int SEQUENCE_WIDTH = 6;      // REQ000001

    /**
     * 生成下一个需求编码。
     *
     * <p><strong>不用「查最大值 + 1」</strong>：并发下会产生重复（两个请求同时读到 REQ000042）。
     * 本方法用<strong>租户内的数据库序列</strong>（见 03-database-design.md §3.4）。
     *
     * @return 形如 {@code REQ000042}
     */
    public RequirementCode next(long tenantId) {
        long seq = sequencePort.nextRequirementSeq(tenantId);
        return new RequirementCode(PREFIX + String.format("%0" + SEQUENCE_WIDTH + "d", seq));
    }
}
```

| 项 | 说明 |
|---|---|
| 格式 | `REQ` + 6 位序号（`REQ000001`） |
| 为什么不用「查最大值 + 1」 | 并发下会重复。`uk_requirement_code` 会拒绝第二条（**报错**而不是静默重复），但用户会看到「编码冲突」这种莫名其妙的错误 |
| 序列的实现 | 见 `03-database-design.md` §3.4（用 `INSERT ... ON CONFLICT DO UPDATE ... RETURNING` 的计数表，**不用 PostgreSQL 的 `CREATE SEQUENCE`**——后者需要为每个租户建一个序列，运维成本高） |
| **是否允许用户自定义编码** | 本稿**不允许**（§2.2）。若评审要求允许，则 `RequirementCodePolicy` 增加一个「校验用户输入」的分支，且要处理「用户输入与自动生成冲突」 |

### 9.6 `RequirementPriorityValidator`（**写入路径的字典校验**）

```java
/**
 * 优先级的合法性校验（**只在写入路径调用**）。
 *
 * <p><strong>为什么不在 {@link RequirementPriority} 值对象里校验</strong>：
 * 值对象在反序列化（从库里读）时也会被构造。若它查字典，
 * 那么「租户删掉了『紧急』这个字典项」之后，
 * <b>所有历史需求的读取都会失败</b>。
 * 校验必须只在写入路径发生。
 */
public class RequirementPriorityValidator {

    public void requireValid(long tenantId, RequirementPriority priority) {
        if (priority == null) {
            return;                                  // 优先级可空
        }
        List<DictionaryItemSnapshot> items = dictionaryFacade.items(tenantId, "PRIORITY");
        boolean exists = items.stream().anyMatch(i -> i.code().equals(priority.code()));
        if (!exists) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_PRIORITY_INVALID,
                    "优先级 " + priority.code() + " 不在字典 PRIORITY 中");
        }
    }
}
```

**M04 不可用时的行为**（`01-module-design.md` §4.5.4）：

| 场景 | 行为 |
|---|---|
| 写需求时 M04 不可用 | **拒绝**（`REQUIREMENT_DICTIONARY_UNAVAILABLE`，503）——不能假装写成功 |
| 读需求时 M04 不可用 | **降级**：优先级显示原始 code（不翻译成中文），并带 `degradations` |

### 9.7 `RequirementCustomFieldValidator`（**自定义字段取值校验**）

```java
public class RequirementCustomFieldValidator {

    /**
     * 校验并规范化自定义字段取值。
     *
     * <p>M04 的 {@code CustomFieldWriteFacade.replaceValues} <b>明确不做业务语义校验</b>
     * （其 Javadoc：「只提供机制，不校验业务语义」）。
     * 因此「{@code user} / {@code department} 引用是否有效」「必填是否填了」
     * <b>必须由本类校验</b>。
     */
    public Map<Long, String> validateAndNormalize(
            long tenantId, Map<Long, String> values) {
        List<CustomFieldDefinitionSnapshot> definitions =
                customFieldFacade.definitions(tenantId, ENTITY_TYPE);   // "requirement"

        // ① 未知字段 id → 拒绝
        // ② 未提供的必填字段 → 拒绝
        // ③ 类型校验（number / date / boolean / select 的取值合法性）
        // ④ 引用校验（user → M03 findUser；department → M02 findDepartment）
        // ⑤ 敏感值形态检测（text / string 类型）→ 拒绝
        ...
    }
}
```

**`ENTITY_TYPE = "requirement"`**（决策，见 `01-module-design.md` §14 与本文档 §13）。
**为什么是 `requirement` 而不是 `Requirement` / `nexora_requirement`**：
M04 的 `entityType` 是**小写单数模块短名**，与 `nexora.modules.requirement` 的短名一致
（M06 用 `"project"`，M04 自己用 `"system"` 的约定类推）。

---

## 10. 仓储接口

```java
public interface RequirementRepository {

    // ── 写 ───────────────────────────────────────────────
    /** 插入需求（**两步**：先插入拿 id，再回填 path，见 §2.8）。 */
    void insert(Requirement requirement);

    /** 乐观锁更新；影响行数为 0 时抛 REQUIREMENT_CONCURRENT_MODIFICATION。 */
    void update(Requirement requirement);

    /**
     * 批量前缀替换（移动时更新后代）。
     *
     * @return 受影响行数
     */
    int updatePathPrefix(long tenantId, String oldPrefix, String newPrefix,
                         int depthDelta, long excludeId);

    /** 批量改状态（级联取消时用）。 */
    int updateStatusBatch(long tenantId, Collection<Long> ids,
                          RequirementStatus from, RequirementStatus to, Instant at);

    // ── 读（**可见性必传**，见 §10.1）──────────────────────
    /** 按 (tenantId, id) + 可见性加载；不可见返回空（→ 404）。 */
    Optional<Requirement> findByIdVisible(long tenantId, long id, RequirementVisibility visibility);

    /** 分页列表（可见性过滤进 SQL）。 */
    PageSlice<Requirement> listVisible(long tenantId, RequirementQuery query,
                                       RequirementVisibility visibility);

    /** 子树（按 path 前缀，**带尾斜杠**）。 */
    List<Requirement> findSubtree(long tenantId, String pathPrefix, boolean includeSelf);

    /** 直接子需求。 */
    List<Requirement> findChildren(long tenantId, long parentId);

    /** 子需求计数（用于上限校验）。 */
    int countChildren(long tenantId, long parentId);

    /** 完成父需求前的子需求终态校验用。 */
    List<Requirement> findNotDoneChildren(long tenantId, long parentId);

    /** 编码是否已存在。 */
    boolean existsByCode(long tenantId, String code);

    // ── 跨模块（api 包用，**不做可见性过滤**）───────────────
    Optional<Requirement> findById(long tenantId, long id);
    List<Requirement> findAllByIds(long tenantId, Collection<Long> ids);
}

public interface RequirementCommentRepository {
    void insert(RequirementComment comment);
    void softDelete(long tenantId, long id, String operatorId, Instant at);
    Optional<RequirementComment> findById(long tenantId, long id);
    PageSlice<RequirementComment> listByRequirement(long tenantId, long requirementId,
                                                    int pageNumber, int pageSize);
}

public interface RequirementAttachmentRepository {
    void insert(RequirementAttachment attachment);
    void updateStatus(long tenantId, long id, AttachmentStatus status);
    void delete(long tenantId, long id);
    Optional<RequirementAttachment> findById(long tenantId, long id);
    List<RequirementAttachment> listByRequirement(long tenantId, long requirementId);
    int countByRequirement(long tenantId, long requirementId);
}

public interface RequirementChangeLogRepository {
    /** **只追加**，没有 update / delete（§6.2）。 */
    void append(long tenantId, long requirementId, ChangeSet changeSet,
                String operatorId, Long operatorEmployeeId, String asRole, Instant at);
    PageSlice<RequirementChangeLog> listByRequirement(long tenantId, long requirementId,
                                                      int pageNumber, int pageSize);
}

public interface RequirementTemplateRepository {
    void insert(RequirementTemplate template);
    void update(RequirementTemplate template);
    void delete(long tenantId, long id);
    Optional<RequirementTemplate> findById(long tenantId, long id);
    /** 可用的模板：项目级（该项目）+ 租户级（projectId 为空）。 */
    List<RequirementTemplate> listAvailable(long tenantId, Long projectId);
}
```

### 10.1 可见性必传（**本模块的仓储纪律**）

```java
/**
 * 需求可见性条件（**由 M06 给出，M07 不自己算**）。
 *
 * @param unrestricted {@code true} 表示不加项目过滤（数据范围 ALL）
 * @param projectIds   可见项目 id（{@code unrestricted = false} 时有效）
 * @param selfUserId   当前账号标识（用于「我提的草稿」分支）
 * @param selfEmployeeId 当前员工标识（用于「我负责的」分支），可为 null
 */
public record RequirementVisibility(
        boolean unrestricted,
        List<Long> projectIds,
        String selfUserId,
        Long selfEmployeeId) {

    /** 生成的 SQL 条件（MyBatis-Flex 伪代码，见 03-database-design.md §8.1）。 */
}
```

| 纪律 | 理由 |
|---|---|
| **可见性条件必须进 SQL**，禁止「先查全量再在 Java 里 `if (!visible)`」 | ① 分页会错（`total` 与实际条目不一致）；② 两次调用之间可见范围可能变化；③ 极易漏写。**与 M06 的规则 1 完全一致**（M06 `05-permission-matrix.md` §7.5） |
| **`tenantId` 由仓储方法签名强制**，可见性由调用方显式传入（不提供「不带可见性」的重载） | 不给「忘记过滤」的机会 |
| **跨模块的 `findById` / `findAllByIds` 不带可见性** | 与 M06 的 Facade 同一原则：M08/M09 的「这个任务属于哪条需求」是**内部调用**，不是用户请求 |

### 10.2 可见性的三分支（**必须都实现**）

```sql
-- 分支 A：unrestricted（数据范围 ALL）——不加项目过滤
SELECT * FROM project.requirement
 WHERE tenant_id = :tenantId AND status = :status
 ORDER BY updated_at DESC LIMIT :limit OFFSET :offset;

-- 分支 B：有可见项目集合
SELECT * FROM project.requirement
 WHERE tenant_id = :tenantId
   AND (project_id IN (:projectIds)                     -- 可见项目下的需求
        OR created_by = :selfUserId                     -- 我提的（含无项目的草稿）
        OR owner_employee_id = :selfEmployeeId)         -- 我负责的
   AND status = :status
 ORDER BY updated_at DESC LIMIT :limit OFFSET :offset;

-- 分支 C：truncated（可见项目过多，降级）
SELECT * FROM project.requirement
 WHERE tenant_id = :tenantId
   AND (created_by = :selfUserId OR owner_employee_id = :selfEmployeeId)
   AND status = :status
 ORDER BY updated_at DESC LIMIT :limit OFFSET :offset;
-- 并在响应里带 degradations
```

| 分支 | 触发条件 | 是否需要 `degradations` |
|---|---|---|
| A | `unrestricted = true` | ❌ |
| B | `unrestricted = false AND truncated = false` | ❌ |
| C | `truncated = true` | ✅ **必须带**（`01-module-design.md` §4.1.4） |

**分支 B 的两个 `OR` 分支为什么必须存在**：

| 分支 | 若缺失会怎样 |
|---|---|
| `created_by = :selfUserId` | 「我提的草稿还没选项目」在列表里消失——用户会以为**自己刚提的需求丢了** |
| `owner_employee_id = :selfEmployeeId` | 「我是负责人但不在项目里」（跨部门协作）的需求消失 |

**`selfEmployeeId` 为 `null` 时怎么办**：**跳过** `owner_employee_id` 分支。
**不能**把 `owner_employee_id = NULL` 写进条件——SQL 的三值逻辑下它恒为 `UNKNOWN`，
会让整个 `OR` 条件**部分失效**（`OR` 里只要有一个 `TRUE` 就通过，但 `UNKNOWN` 不等于 `TRUE`）。

> **这是 M06 的 `SELF` 数据范围踩过的同一处细节**（M06 `05-permission-matrix.md` §7.2 的注脚：
> 「`lead_employee_id` 分支需 `selfEmployeeId`，解析不到则**跳过**（不能把 `lead_employee_id = NULL`
> 写进条件——那会让整个 `OR` 失效）」）。**M07 直接复用这条结论。**

---

## 11. 领域事件

### 11.1 本模块发布

| 事件 | 触发时机 | 载荷要点 |
|---|---|---|
| `RequirementCreatedEvent` | 需求创建后 | `tenantId` / `requirementId` / `projectId` / `code` / `title` / `requirementType` / `status` / `ownerEmployeeId` / `createdBy` |
| `RequirementUpdatedEvent` | 基本信息更新后 | `tenantId` / `requirementId` / `changedFields`（**只记字段名**，不记值） |
| `RequirementSubmittedEvent` | `DRAFT → SUBMITTED` | `tenantId` / `requirementId` / `projectId` / `submittedAt` |
| `RequirementApprovedEvent` | `→ APPROVED` | `tenantId` / `requirementId` / `projectId` / `approvedAt` / `asGovernor` |
| `RequirementRejectedEvent` | `→ REJECTED` | `tenantId` / `requirementId` / `rejectedAt`（**不含驳回理由全文**） |
| `RequirementStartedEvent` | `APPROVED → IN_PROGRESS` | `tenantId` / `requirementId` / `projectId` |
| `RequirementCompletedEvent` | `IN_PROGRESS → DONE` | `tenantId` / `requirementId` / `projectId` / `completedAt` |
| `RequirementCancelledEvent` | `→ CANCELLED` | `tenantId` / `requirementId` / `cancelledAt` / `cascadeCount` |
| `RequirementMovedEvent` | 层级变更后 | `tenantId` / `requirementId` / `oldParentId` / `newParentId` / `affectedDescendants` |
| `RequirementOwnerChangedEvent` | 负责人变更后 | `tenantId` / `requirementId` / `oldOwnerEmployeeId` / `newOwnerEmployeeId` |
| `RequirementCommentAddedEvent` | 评论添加后 | `tenantId` / `requirementId` / `commentId` / `parentCommentId` / `mentionedUserIds` |
| `RequirementAttachmentAddedEvent` | 附件元数据登记后 | `tenantId` / `requirementId` / `attachmentId` / `fileName` |

### 11.2 载荷设计的四条禁令（与 M06 同构）

| # | 禁令 | 原因 |
|---|---|---|
| 1 | **不放需求正文** | 事件可能被投递到消息中间件/日志，正文可能含敏感信息 |
| 2 | **不放自定义字段的值** | 同上，且自定义字段由租户自由定义 |
| 3 | **不放驳回理由 / 取消理由全文** | 可能含对个人的评价（`01-module-design.md` §10） |
| 4 | **不放附件内容与 `storage_key`** | `storage_key` 是内部标识，泄露后配合其它漏洞可能被利用 |

### 11.3 本模块订阅（**0 个**）

**M07 不订阅任何跨模块事件。**

| 潜在订阅方 | 为什么不订阅 |
|---|---|
| M02 `EmployeeResignedEvent`（离职） | **需求不因负责人离职而改变**。与 M06 的「离职回收项目成员」不同——需求没有「成员」概念，负责人的离职只是「这个人不在了」，需求本身仍然有效。**若订阅并清空负责人，会丢失「原本是谁负责」的信息** |
| M02 `DepartmentMovedEvent` | M07 不存部门路径快照（`01-module-design.md` §5.1），没有需要刷新的东西 |
| M06 的 `ProjectArchivedEvent`（若存在） | **需求不需要因项目归档而改变状态**。项目归档后需求的**写操作**会被 M06 的 `isProjectWritable` 拒绝（§9.4 的守卫会检查），但需求**状态**不应被级联改动 |

> **这是 M07 与 M06 的一个显著差异**：M06 订阅 4 个 M02 事件（因为成员表有部门快照），
> **M07 订阅 0 个**。理由：M07 **不存任何跨模块快照**（无 `organization_id`、无 `department_path`、
> 无员工姓名）——所有跨模块信息都是**查询时实时取**（走 Facade）。
> **「不存快照」的代价是每次查询要调 Facade，收益是「永远不会有陈旧快照」。**
> 记为决策 D33。

**防环检查**：

```text
M07 发布 12 个事件，订阅 0 个
  → 不存在环路
  → 也不存在「事件风暴」（M07 的事件不会触发任何 M07 的处理逻辑）
```

**「几乎没有人订阅」的诚实说明**（与 M06 的 §3.3 同一坦白）：

| 事件 | 当前订阅方 | 将来可能的订阅方 |
|---|---|---|
| `RequirementCreatedEvent` | **无** | M08（自动创建关联任务）？M19（通知）？ |
| `RequirementApprovedEvent` | **无** | M19（通知负责人）、M08（自动建任务） |
| `RequirementCompletedEvent` | **无** | M09（触发回归测试）、M18（报表） |
| `RequirementMovedEvent` | **无** | 无（纯内部） |
| 其余 | **无** | 主要是 M19（通知） |

**为什么仍然要发布**：① 事件契约是**模块间解耦的唯一手段**（M08/M09/M19 交付时不需要改 M07）；
② 发布事件的成本很低（`AFTER_COMMIT` 的内存事件，无 MQ）。
**但必须诚实标注「当前没有订阅方」**，否则会有人以为「需求审批已经会发通知了」。

---

## 12. 值对象约束汇总

| 值对象 | 约束 | 强制位置 |
|---|---|---|
| `RequirementCode` | `^[A-Z][A-Z0-9]{1,9}$`；`(tenant_id, code)` 唯一 | 值对象 + 库层 `uk_requirement_code` |
| `RequirementTitle` | 非空白；≤ 256 字符 | 值对象 + 库层 CHECK |
| `RequirementPath` | `^/(\d+/)+$`；≤ 512 字符；末段 = 自身 `id` | 值对象 + 库层 CHECK（格式）；末段靠「两步插入」（§2.8） |
| `RequirementPriority` | `^[A-Za-z0-9_-]{1,32}$`；**写入时**须在 M04 `PRIORITY` 字典中 | 值对象（格式）+ `RequirementPriorityValidator`（字典） |
| `RequirementType` | `EPIC` / `STORY` / `SUBTASK` | 枚举 + 库层 CHECK |
| `RequirementStatus` | 8 值 | 枚举 + 库层 CHECK |
| `AttachmentStatus` | `PENDING` / `READY` / `FAILED` | 枚举 + 库层 CHECK |
| `AttachmentFileName` | 非空白；≤ 256 字符；**不含路径分隔符与 `..`** | 值对象 + 库层 CHECK |
| `StorageKey` | `^[A-Za-z0-9][A-Za-z0-9/_.-]{0,510}$`；**不含 `..` 段** | 值对象 + 库层 CHECK（字符集） |
| `CommentContent` | 非空白；≤ 4000 字符 | 值对象 + 库层 CHECK |
| `RejectReason` | 驳回时必填；≤ 1000 字符 | 值对象 + 库层 CHECK（与 status 联合） |
| `CancelReason` | 取消时必填；≤ 1000 字符 | 值对象 + 库层 CHECK（与 status 联合） |
| `DueDate` | `date`；**不校验是否过去**（§2.10） | 值对象（仅类型） |

---

## 13. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D21 | 层级结构是否独立成聚合 | **不独立**：`Requirement` 是独立聚合，父子是聚合间引用；层级不变式由领域服务在事务内强制（§1.1） | `RequirementTree` 作为聚合根（每次写要加载整棵树，最多 1 万条记录） |
| D22 | 需求编码由谁生成 | **后端生成**（`REQ` + 6 位序号，租户内序列）（§2.2、§9.5） | 用户输入（与 M06 的项目编码一致，但需求是高频创建，会造成格式漂移） |
| D23 | 需求编码的序号机制 | **租户内的计数表 + `ON CONFLICT DO UPDATE ... RETURNING`**（`03-database-design.md` §3.4） | 每租户一个 PostgreSQL `SEQUENCE`（运维成本高）／「查最大值 + 1」（并发下重复） |
| D24 | `requirementType` 与 `depth` 是否强绑定 | **不绑定**（`expectedDepth` 只作前端默认值提示）（§2.4） | 强绑定（「把子需求提升为独立需求」会变成两步操作） |
| D25 | `path` 的末段 = 自身 id 如何保证 | **两步插入**（先插入拿 id，再回填 `path`）（§2.8） | 库层 CHECK 表达式（脆弱）／`BEFORE INSERT` 触发器（逻辑藏在迁移脚本，M06 已否决） |
| D26 | 「子需求与父同项目」如何强制 | **领域层**（`RequirementHierarchyPolicy`）；**不用复合外键**（§2.9） | 复合外键 `(parent_id, project_id) → (id, project_id)`（与 `ON DELETE CASCADE` 冲突，且对 `NULL` 语义特殊） |
| D27 | 需求是否提供物理删除 | **不提供**，只提供 `CANCELLED`（`01-module-design.md` §14 D11） | 提供（会连带删除评论/附件/变更记录，且 M08 的任务失去关联目标） |
| D28 | `due_date` 早于创建日是否拒绝 | **不拒绝**（补录场景合法），前端警告（§2.10） | 拒绝（用户会随便填一个未来日期再改回） |
| D29 | 评论是否支持多级回复 | **只支持一级**（回复的回复仍挂在同一顶层评论下）（§4.3） | 无限嵌套（前端渲染复杂度爆炸）／不支持回复（讨论无法聚焦） |
| D30 | 评论删除方式 | **软删除**（列表显示「该评论已删除」）（§4.2） | 物理删除（讨论上下文断裂，审计指向不存在的 id） |
| D31 | 附件是否校验对象存在 | **不校验**（M19 未交付，无能力校验）（§5.1） | 校验（需要 M19 的 `exists` 接口） |
| D32 | 附件的 `storage_key` 是否允许是 URL | **禁止**（字符集不含 `:`）（§5.2） | 允许（预签名 URL 会持久化凭据，§57） |
| D33 | M07 是否订阅 M02/M06 的事件 | **0 个**（M07 不存任何跨模块快照，所有跨模块信息实时取）（§11.3） | 订阅离职事件并清空负责人（会丢失「原本是谁负责」的信息） |
| D34 | 变更记录是否随需求物理删除 | **是**（`ON DELETE CASCADE`）（§6.2） | 否（与审计同构；但本稿不提供物理删除，正常路径下永不触发） |
| D35 | `ChangeSet` 由谁产生 | **聚合自己**（方法返回 `ChangeSet`）（§6.3） | 命令服务对比新旧对象（需再查一次旧值，且容易漏字段） |
| D36 | `changeType` 由谁决定 | **命令服务**从 `fieldName` 映射（§6.4） | 聚合直接产生（每个方法都要记得传对类型） |
| D37 | 模板的租户级/项目级唯一性 | **两个部分唯一索引**（`WHERE project_id IS NOT NULL` / `IS NULL`）（§7.2） | 复合唯一约束（`NULL != NULL`，对租户级模板完全失效） |
| D38 | `defaultDueOffsetDays` 用偏移还是绝对日期 | **偏移**（§7.3） | 绝对日期（模板会「过期」） |
| D39 | `RequirementStatusPolicy` 的流转表形态 | **平铺的 `Set<Transition>`**（与文档表格逐行对应）（§9.1） | `Map<Status, Set<Status>>`（嵌套，与表格对照困难） |
| D40 | M06 返回的未知项目角色如何处理 | **当作 `NONE`**（fail-closed）（§9.4） | 当作 `MEMBER`（M06 将来加 `GUEST` 时会越权） |
| D41 | 自定义字段校验的位置 | **写入路径**（`RequirementCustomFieldValidator`），**值对象不查字典**（§9.6） | 值对象构造时校验（历史数据读取会因字典项被删而失败） |
| D42 | `entityType` 的取值 | **`"requirement"`**（小写单数模块短名，与 M06 的 `"project"` 同构）（§9.7） | `Requirement` / `nexora_requirement`（与 M04 既有约定不一致） |
