# M07 Requirement — 待查证项查证结论

> **本文档的性质**：它是 M07 九份设计文档中**所有「需查证」标注**的兑现记录。
> 写文档时**明确标注了「需查证」而没有编造**；本文档把这些标注逐条查实。
>
> **本文档不改动任何设计决策**——只回答「当时那句话有没有依据」。
> 若结论与设计文档的前提冲突，**在 §6 单列**，由评审决定怎么改。
>
> **核对日期**：2026-09-21
> **核对人**：AI 辅助核对（结论均可由读者按「查证来源」列独立复现）
> **参考项目（Plane）核对版本**：`makeplane/plane` 分支 `preview`，
> commit `02c19e1341d93141e8ad7b3278298adce208bafc`（2026-09-21T09:48:15Z）
> ——**一手来源为仓库源码本身**，未使用任何博客或二手总结。

---

## 0. 结论总览

### 0.1 分类计数

| 分类 | 数量 | 编号 |
|---|---|---|
| **项目已有明确规定（可引用，无需再查）** | 12 | P8、P9、P10、P11、R1、R2、R3、R4、R5、R7、R10、Q-S3 |
| **项目未规定 → 需给建议** | 7 | R6、R9、Q-S4、Q-A5、Q-D3、Q-D4、Q-P3 |
| **无法核对（未取得一手来源 / 项目无此文档）** | 3 | R11、P7-附、Q-A5-附 |
| **⚠️ 设计文档基于错误前提（优先处理）** | **4** | **E1（P7 引用的结构假设）、E2（M02 离职状态字段名）、E3（M06「项目可改归属」）、E4（`Result.failure` 不支持 `data`）** |
| **已解除的阻塞项（当时标为阻塞，现已修复）** | 2 | R1（`ProjectVisibilityFacade` 已交付）、R2（D103 子路由已可贡献） |

### 0.2 一句话结论

- **P7 的引用不成立**（Plane 无独立 Epic 实体）——这是本次查证**最重要的一条**，
  它使 `01-module-design.md:301` 的一句断言失效（**决策本身仍成立，理由必须改写**）。
- 另发现 **3 处设计文档引用了不存在的字段 / 不存在的能力**（E2 / E3 / E4）。
- **两个当时的「硬阻塞项」都已由 M06 修复**，相关文档段落已过期，应更新。
- **schema 归属（D43）判断成立**：`project` schema 在 `V1__init_schemas.sql` 中已明确覆盖 M06–M09。

---

## 1. 查证来源清单（可独立复现）

### 1.1 仓库内（一手）

| 代号 | 来源 |
|---|---|
| `S-SQL` | `backend/Nexora_App/src/main/resources/db/migration/V1__init_schemas.sql` |
| `S-VIS` | `backend/modules/Nexora_Project/src/main/java/com/nexora/project/api/ProjectVisibilityFacade.java` |
| `S-VISP` | `backend/modules/Nexora_Project/src/main/java/com/nexora/project/api/VisibleProjects.java` |
| `S-PQF` | `backend/modules/Nexora_Project/src/main/java/com/nexora/project/api/ProjectQueryFacade.java` |
| `S-PSN` | `backend/modules/Nexora_Project/src/main/java/com/nexora/project/api/ProjectSnapshot.java` |
| `S-EMP` | `backend/modules/Nexora_Organization/src/main/java/com/nexora/organization/api/EmployeeSnapshot.java` |
| `S-EMPS` | `backend/modules/Nexora_Organization/src/main/java/com/nexora/organization/domain/model/EmployeeStatus.java` |
| `S-DEP` | `backend/modules/Nexora_Organization/src/main/java/com/nexora/organization/api/DepartmentSnapshot.java` |
| `S-CF` | `backend/modules/Nexora_System/src/main/java/com/nexora/system/api/CustomFieldFacade.java` |
| `S-CFW` | `backend/modules/Nexora_System/src/main/java/com/nexora/system/api/CustomFieldWriteFacade.java` |
| `S-CVT` | `backend/modules/Nexora_System/src/main/java/com/nexora/system/domain/model/ConfigValueType.java` |
| `S-RES` | `backend/Nexora_Core/src/main/java/com/nexora/core/common/response/Result.java` |
| `S-MGI` | `backend/Nexora_Core/src/main/java/com/nexora/core/module/ModuleGuardInterceptor.java` |
| `S-CS` | `backend/Nexora_Core/src/main/java/com/nexora/core/command/CommandSupport.java` |
| `S-IPC` | `backend/modules/Nexora_IAM/src/main/java/com/nexora/iam/infrastructure/IamPermissionCatalog.java` |
| `S-IPCT` | `backend/Nexora_App/src/test/java/com/nexora/iam/IamPermissionCatalogTest.java` |
| `S-VMA` | `backend/modules/Nexora_IAM/src/main/java/com/nexora/iam/application/VisibleMenuAssembler.java` |
| `S-MENU` | `backend/modules/Nexora_System/src/main/java/com/nexora/system/adapter/output/persistence/entity/MenuEntity.java` |
| `S-PUE` | `backend/modules/Nexora_Project/src/main/java/com/nexora/project/domain/event/ProjectUpdatedEvent.java` |
| `S-PCS` | `backend/modules/Nexora_Project/src/main/java/com/nexora/project/application/ProjectCommandService.java` |
| `S-PCTL` | `backend/modules/Nexora_Project/src/main/java/com/nexora/project/adapter/input/web/ProjectController.java` |
| `S-PJ` | `backend/modules/Nexora_Project/src/main/java/com/nexora/project/domain/model/Project.java` |
| `S-V600` | `backend/modules/Nexora_Project/src/main/resources/db/migration/project/V600__project_core_tables.sql` |
| `S-AIT` | `backend/Nexora_App/src/test/java/com/nexora/core/AbstractIntegrationTest.java` |
| `S-VIT` | `backend/Nexora_App/src/test/java/com/nexora/project/ProjectVisibilityFacadeIntegrationTest.java` |
| `S-MR` | `frontend/src/app/module-registry.ts` |
| `S-PRT` | `frontend/src/modules/project/routes.tsx` |
| `S-PPSR` | `frontend/src/modules/project/project-routes.tsx` |
| `S-CAN` | `frontend/src/app/permissions/Can.tsx` |
| `S-PRG` | `frontend/src/modules/project/components/ProjectRoleGuard.tsx` |
| `S-PCX` | `frontend/src/modules/project/project-context.ts` |
| `S-PF` | `frontend/src/modules/project/components/ProjectFilters.tsx` |
| `S-PLP` | `frontend/src/modules/project/pages/ProjectListPage.tsx` |
| `S-DN` | `frontend/src/modules/project/components/DegradationNotice.tsx` |
| `S-PFMT` | `frontend/src/modules/project/lib/project-format.ts` |
| `S-FD` | `frontend/src/components/form/form-dialog.tsx` |
| `S-PKG` | `frontend/package.json` |
| `S-DOC17` | `企业研发与运维一体化SaaS_项目开发计划与工程实施文档_v1.0.md` §17 |
| `S-AGENTS` | `AGENTS.md` |

### 1.2 官方文档 / 一手源码（一手）

| 代号 | 来源 |
|---|---|
| `P-ISSUE` | https://raw.githubusercontent.com/makeplane/plane/preview/apps/api/plane/db/models/issue.py |
| `P-ITYPE` | https://raw.githubusercontent.com/makeplane/plane/preview/apps/api/plane/db/models/issue_type.py |
| `P-STATE` | https://raw.githubusercontent.com/makeplane/plane/preview/apps/api/plane/db/models/state.py |
| `P-ASSET` | https://raw.githubusercontent.com/makeplane/plane/preview/apps/api/plane/db/models/asset.py |
| `P-SER-API` | https://raw.githubusercontent.com/makeplane/plane/preview/apps/api/plane/api/serializers/issue.py |
| `P-SER-APP` | https://raw.githubusercontent.com/makeplane/plane/preview/apps/api/plane/app/serializers/issue.py |
| `P-VIEW-API` | https://raw.githubusercontent.com/makeplane/plane/preview/apps/api/plane/api/views/issue.py |
| `P-TREE` | https://api.github.com/repos/makeplane/plane/contents/apps/api/plane/db/models?ref=preview |
| `O-MODULITH` | https://docs.spring.io/spring-modulith/docs/current/api/org/springframework/modulith/events/ApplicationModuleListener.html |
| `O-ASYNC` | https://docs.spring.io/spring-framework/reference/integration/scheduling.html |

> **复现方式**：Plane 源码可直接用 `curl`/浏览器打开上表 URL（`raw.githubusercontent.com` 路径）。
> 本机 `git clone https://github.com/makeplane/plane` 在核对时**不可用**（GitHub 443 连不通），
> 改用 HTTP 直接取原始文件——**取到的仍是仓库源码本身，属一手来源**。

---

## 2. P7–P11：Plane 工作项（Issue）侧一手源码核对

> `08-reference-projects.md` §3.2 登记了 P7–P11，状态全部为【未核对】。
> 本节逐条兑现。**核对层次**：`db/models/`（模型）、`api/serializers/`、`app/serializers/`、
> `api/views/`（**这四层**）。未穷举 `utils/`、`bgtasks/`、`app/views/` 全文——凡涉及
> 「未见」的表述，都限定了核对范围。

### 2.1 P7 —— Plane 是否有独立 Epic 实体？【**结论：没有**】

| 项 | 内容 |
|---|---|
| **问题** | Plane 是否有**独立的 Epic 实体**，还是只有 `Issue.parent` 自引用 + 可配置 `IssueType`？ |
| **查证来源** | `P-TREE`（目录清单，31 项，**无 `epic.py`**）；`P-ISSUE`；`P-ITYPE` |
| **结论** | **Plane 没有独立 Epic 实体。** 「Epic」是**工作区级可配置 `IssueType` 上的一个布尔标记** `is_epic`，而不是一个实体、也不是一个固定类型值。工作项层级**只有一条机制**：`Issue.parent` 自引用外键 |
| **依据** | ① `P-TREE` 列出的 `db/models/` 31 个文件中**没有 `epic.py`**；② `P-ISSUE` 定义 17 个模型类（`Issue` / `IssueBlocker` / `IssueRelation` / `IssueMention` / `IssueAssignee` / `IssueLink` / `IssueAttachment` / `IssueActivity` / `IssueComment` / `IssueLabel` / `IssueSequence` / `IssueSubscriber` / `IssueReaction` / `CommentReaction` / `IssueVote` / `IssueVersion` / `IssueDescriptionVersion`），**无 `Epic`**；③ `Issue.parent = models.ForeignKey("self", on_delete=CASCADE, null=True, blank=True, related_name="parent_issue")`（自引用，无层级语义约束）；④ `Issue.type = models.ForeignKey("db.IssueType", on_delete=SET_NULL, null=True, blank=True, related_name="issue_type")`（**字段名是 `type`，不是 `issue_type`**）；⑤ `P-ITYPE`：`class IssueType(BaseModel)` 字段为 `workspace`（FK）、`name`、`description`、`logo_props`、**`is_epic = BooleanField(default=False)`**、`is_default`、`is_active`、**`level = FloatField(default=0)`**；另有 `class ProjectIssueType(ProjectBaseModel)` 带 `level = PositiveIntegerField(default=0)` |
| **对 M07 的影响** | **`01-module-design.md:301` 的「与 Plane 的 Epic/Issue 两级 + 子 Issue 一致」不成立**（详见 §6 E1）。<br>`08-reference-projects.md` §3.1 的 `IssueType` 行**成立**（Plane 确有 `IssueType`，且确实是**工作区级**——`BaseModel` + `workspace` FK）；但该行问的「其默认取值是否含 Epic」**问法不成立**：模型层没有「名称枚举」，Epic 由 `is_epic` 布尔标记表达 |
| **若项目未规定则给建议** | 改写 `01-module-design.md:301` 为「**与 Plane 的『工作项可自引用成树』这一机制一致；本项目把它收紧为 3 层——3 层是本项目的主动收缩，不是跟随 Plane**」。`08-reference-projects.md` §3.3 的第二行（「Plane **无** Epic」分支）**已经预先写好了改法**，直接采用即可 |

### 2.2 P7-附 —— `IssueType` 的默认种子数据是否含 Epic？【**无法核对**】

| 项 | 内容 |
|---|---|
| **问题** | Plane 创建工作区/项目时，是否会种下一批默认 `IssueType`（其中是否有 Epic）？ |
| **查证来源** | `P-ITYPE`（模型层，**无种子**）；`P-TREE`（`db/models/` 无 fixture）；`https://api.github.com/repos/makeplane/plane/contents/apps/api/plane/db/migrations?ref=preview`（84+ 个迁移，**未逐个人工核对**）；`db/models/workspace.py`（**无种子逻辑**） |
| **结论** | **无法核对**。在已核对的范围内（模型定义、`workspace.py`、`db/models/` 目录）**未见**任何 `IssueType` 种子数据；但 `db/migrations/` 有 84+ 个文件（目录清单本身被截断），**未穷举**，因此**不能断言「Plane 不种默认类型」** |
| **依据** | `IssueType` 模型的默认值是 `is_epic=False` / `is_default=False` / `level=0`——**即使种了默认类型，模型层也不表达「哪个是 Epic」的名称**。GitHub 代码搜索 API 需要鉴权，本次未使用 |
| **对 M07 的影响** | **无**。M07 的决策（不做可配置类型、用固定 3 值）不依赖这一点 |
| **若项目未规定则给建议** | **不需要再查**。建议在 `08-reference-projects.md` 中把该问法直接改写为「Plane 用 `IssueType.is_epic` 布尔标记表达 Epic（**已核对**），是否有默认种子**不影响本项目的决策**」 |

### 2.3 P8 —— `Issue.parent` 是否有深度限制？是否做环检测？【**结论：都没有**】

| 项 | 内容 |
|---|---|
| **问题** | Plane 的 `Issue.parent` 是否有**深度限制**？是否做**环检测**？ |
| **查证来源** | `P-ISSUE`（模型 `Issue.save()`）；`P-SER-API`（`IssueSerializer.validate()`）；`P-SER-APP`（`IssueCreateSerializer.validate()`）；`P-VIEW-API`（视图层） |
| **结论** | **在已核对的四层内，Plane 既无深度限制，也无环检测。** `parent` 只做「引用有效性」校验：父工作项必须存在于**同一个项目**（`api` 序列化器另加同 `workspace`） |
| **依据** | ① **模型层**：`Issue.save()` 只做 `_ensure_default_state()` / `_sync_completed_at()` / `strip_tags()` / `sequence_id` / `sort_order`，**无 parent 相关逻辑**，`Issue` 模型**无 `depth` 字段**；② **`api/serializers/issue.py`**：`validate()` 内仅 `Issue.objects.filter(workspace_id=..., project_id=..., pk=data.get("parent").id).exists()`，失败信息为 `"Parent is not valid issue_id please pass a valid issue_id"`；③ **`app/serializers/issue.py`**：`IssueCreateSerializer.validate()` 内仅 `Issue.objects.filter(project_id=..., pk=attrs.get("parent").id).exists()`；④ **`api/views/issue.py`**：`parent` 只出现在 `Issue.issue_objects.filter(parent=OuterRef("id"))`（子项计数）与 `select_related("parent")`，**无写入校验** |
| **对 M07 的影响** | M07 的 **3 层上限 + `path.isAncestorOf` 环检测**是**主动收缩 / 主动加固**，**不是「与 Plane 一致」**。`08-reference-projects.md` D115 已预先写明「理由是主动收缩，不是跟随 Plane」——**这一表述现在有依据了**；`02-domain-model.md` 的环检测设计是**本项目独有的加固**，应作为「比参考项目更严」的正面理由写明 |
| **若项目未规定则给建议** | 在 `02-domain-model.md` / `03-database-design.md` 的环检测段落补一句「Plane 不做环检测（一手源码：`api/serializers/issue.py` 的 `validate()` 仅校验父项归属），本项目的 `path.isAncestorOf` 是**主动加固**」——否则后续评审者会以为「参考项目也没做，是不是多余」 |
| **核对边界（诚实声明）** | 未检查 `apps/api/plane/utils/`、`apps/api/plane/bgtasks/`、`apps/api/plane/app/views/issue/` 的**全文**。若存在环检测，最可能在这些位置。**建议编码前用 `grep -rn "ancestor\\|depth" apps/api/plane/` 全仓确认一次** |

### 2.4 P9 —— `State.group` 取值集合？状态可否跨 group 直接跳转？【**6 值；可任意跳转**】

| 项 | 内容 |
|---|---|
| **问题** | Plane 的 `State` 的 **`group` 取值集合**是什么？「状态是否可跨 group 直接跳转」？ |
| **查证来源** | `P-STATE`；`P-SER-API`；`P-SER-APP` |
| **结论** | **取值集合是 6 个**：`backlog` / `unstarted` / `started` / `completed` / `cancelled` / `triage`。**Plane 不校验状态跨 group 跳转**——任意状态可直改（只校验目标状态属于当前项目） |
| **依据** | ① `P-STATE`：`class StateGroup(models.TextChoices)` 恰为上述 6 个；`State.group = models.CharField(choices=StateGroup.choices, default=StateGroup.BACKLOG, max_length=20)`；默认状态列表 `DEFAULT_STATES` 为 Backlog / Todo / In Progress / Done / Cancelled / Triage，**逐一对应该 6 个 group**；② 序列化器侧仅 `State.objects.filter(project_id=..., pk=...).exists()` 的**归属校验**，**无 `state.group` 的读取与比较**，**无流转规则** |
| **对 M07 的影响** | M07「**不允许跳步但允许 `SUBMITTED → APPROVED`**」这一判断**在 Plane 处没有先例**——Plane 根本不校验流转。因此它是**本项目的主动收缩**（理由已在 `01-module-design.md` D5 / §3.5 第 3 条写明「状态机要可穷举测试」）。<br>**不要**把它写成「与 Plane 一致」或「参考 Plane 的做法」 |
| **若项目未规定则给建议** | 在 `02-domain-model.md` 的状态流转表旁补一句「Plane 的 `State.group` 有 6 个取值（一手源码 `db/models/state.py`），但 Plane **不校验**跨 group 跳转；本项目的状态机是**主动加固**，理由是「流转正确性可被测试穷举」」 |

### 2.5 P10 —— `IssueComment` 是否支持多级嵌套？是否有编辑历史？【**支持嵌套；无独立历史模型**】

| 项 | 内容 |
|---|---|
| **问题** | Plane 的 `IssueComment` 是否支持**多级嵌套**？是否有编辑历史？ |
| **查证来源** | `P-ISSUE`（`IssueComment` 定义） |
| **结论** | **支持嵌套**：`IssueComment` 有 `parent` 自引用外键，模型层**无层级限制**。<br>**编辑历史**：只有 `edited_at` 时间戳 + `ChangeTrackerMixin` 的变更追踪，**没有独立的历史版本模型**（对比：`Issue` 有 `IssueDescriptionVersion`，`IssueComment` **没有**对应的 CommentVersion） |
| **依据** | `class IssueComment(ChangeTrackerMixin, ProjectBaseModel)`，字段含 `parent = models.ForeignKey("self", on_delete=CASCADE, null=True, blank=True, related_name="parent_issue_comment")`、`edited_at = models.DateTimeField(null=True, blank=True)`、`TRACKED_FIELDS = ["comment_stripped", "comment_json", "comment_html"]`；另 `attachments = ArrayField(models.URLField(), size=10, blank=True, default=list)`（**评论内附件是 URL 数组**，与 `IssueAttachment` 的 `FileField` 机制不同） |
| **对 M07 的影响** | M07 的「**一级回复**」（`COALESCE(parent_comment_id, id)` 聚合）是**收缩**，不是跟随。`08-reference-projects.md` §3.1 的 IssueComment 行与 D118 的理由（「多级嵌套 UI 无法表达」）**成立**，但需把措辞从「Plane 的嵌套层级需查证」改为「**Plane 支持嵌套（一手源码），本项目主动收缩为一级回复**」 |
| **若项目未规定则给建议** | ① 措辞改写如上；② 若 M07 将来要「评论编辑历史」，注意 Plane **没有**可借鉴的实现——M07 的 `requirement_change_log` 若覆盖评论编辑，那是本项目独有的设计 |

### 2.6 P11 —— `IssueAttachment` 存文件还是存链接？有 `storage_key` 吗？【**存文件；无独立 storage_key 列**】

| 项 | 内容 |
|---|---|
| **问题** | Plane 的 `IssueAttachment` 是**存文件还是存链接**？是否有类似 `storage_key` 的概念？ |
| **查证来源** | `P-ISSUE`（`IssueAttachment` 定义）；`P-ASSET`（`FileAsset` 定义） |
| **结论** | **存文件本身**（Django `FileField`），**不存 URL**。「存储键」由 `upload_to` 回调**隐式生成**，**没有独立的 `storage_key` 列** |
| **依据** | ① `IssueAttachment(ProjectBaseModel)`：`attributes = JSONField(default=dict)`、**`asset = models.FileField(upload_to=get_upload_path, validators=[file_size])`**、`issue` FK；`get_upload_path` 返回 `f"{instance.workspace.id}/{uuid4().hex}-{filename}"`；② `P-ASSET` 的 `FileAsset(BaseModel)` 同为 `asset = FileField(upload_to=get_upload_path, max_length=800)`，另有 `entity_type` / `entity_identifier` / `size` / `is_uploaded` / `storage_metadata = JSONField(...)`，并提供**动态生成的 `asset_url` 属性**（按 `entity_type` 拼出 `/api/assets/v2/...` 路径），**该 URL 不落库** |
| **对 M07 的影响** | **M07 的做法与 Plane 同向，不是差异。** `08-reference-projects.md` §3.1 把这一条列为「**差异**：本项目不存 URL」——**这个「差异」的定性需要修正**：Plane 也**不存 URL**（库里是 `FileField`，URL 是运行时拼的）。真正的差异只是**表达方式**：Plane 用 Django 存储后端 + `FileField`，M07 用显式的 `storage_key` 字符串列 |
| **若项目未规定则给建议** | 把 §3.1 该行的「差异」改为「**机制借鉴，实现不同**」：两者都「库里不存 URL」；M07 用显式 `storage_key` 而 Plane 用 `FileField` 的隐式路径。`§3.5 第 8 条`（不照搬「附件直传 URL」）的理由**仍然成立**，但**不能再说「Plane 存 URL」** |

### 2.7 P7–P11 结论对照（回填用）

| # | 原标注 | 查证结论 | 需改什么 |
|---|---|---|---|
| **P7** | 【未核对】 | **Plane 无独立 Epic 实体**；Epic 是 `IssueType.is_epic` 布尔标记；层级只有 `Issue.parent` 自引用 | **必须改写** `01-module-design.md:301`（见 §6 E1） |
| **P8** | 【未核对】 | 无深度限制、无环检测（四层内未见） | 措辞：确认「主动收缩 / 主动加固」 |
| **P9** | 【未核对】 | `group` 6 值；不校验跨 group 跳转 | 措辞：M07 状态机是主动加固，无先例 |
| **P10** | 【未核对】 | **支持嵌套**；有 `edited_at`，无独立历史模型 | 措辞：改为「Plane 支持嵌套，本项目主动收缩」 |
| **P11** | 【未核对】 | **存文件（`FileField`）**；无独立 `storage_key` 列 | 措辞：由「差异」改为「机制借鉴，实现不同」 |

---

## 3. R 系列：M07 引用其它模块既有事实的核对

> 这些是「M07 设计文档声称别的模块有某能力」的断言。
> **两个当时的硬阻塞项（R1 / R2）已由 M06 修复**，对应文档段落已过期。

### R1 —— M06 的 `ProjectVisibilityFacade`（**已交付**，提交 `07d3404`）【**一致**】

| 项 | 内容 |
|---|---|
| **M07 的断言** | `01-module-design.md:183-216`（§4.1.3）给出了期望的接口形状；`:1215` 把它列为 M07 的**硬前置**；`04-api-contract.md:1524` / `05-permission-matrix.md:1135` / `09-test-plan.md:768` 都登记为 Q 项 |
| **查证来源** | `S-VIS`、`S-VISP`；`git show --stat 07d3404` |
| **结论** | **已交付，且与 M07 文档的假设逐项一致**（接口名、方法名、参数名、参数顺序、返回类型、record 组件名与顺序、语义说明全部吻合）。**M07 的可见性方案不需要重做** |
| **依据** | ① `S-VIS:63` `VisibleProjects visibleProjects(long tenantId, long userId, int limit);` ←→ M07 `01-module-design.md:196` **逐字一致**；② `S-VIS:77` `boolean isProjectVisible(long tenantId, long userId, long projectId);` ←→ M07 `:203` **逐字一致**；③ `S-VISP:39` `record VisibleProjects(boolean unrestricted, List<Long> projectIds, boolean truncated)` ←→ M07 `:215` **逐字一致**；④ `S-VISP:46-48` 构造器做防御性拷贝（`null → List.of()`），`S-VISP:58-71` 另有 `all()` / `none()` 工厂——**实现比设计多，不冲突**；⑤ 实现类 `ProjectVisibilityFacadeImpl.java` 与测试 `ProjectVisibilityFacadeIntegrationTest.java` 同提交交付 |
| **对 M07 的影响** | **Q1（04-api-contract §15）/ Q1（05-permission-matrix §14）/ Q4（09-test-plan §10 的 Q5）全部可关闭**。`01-module-design.md:1215` 的「这是 M07 交付的硬前置」→ 改为「**已交付**（提交 `07d3404`）」 |
| **`truncated` 语义（09-test-plan Q5 的另一半）** | **已明确**：`S-VISP:29-32` 写明「`truncated = true` 时调用方**必须降级**，而不是当作完整集合」；`:21-26` 给出三形态表（不受限 / 受限 / 受限且被截断）与各自应生成的条件。M07 `01-module-design.md:230-232` 的三种分支与之**一致** |
| **⚠️ 遗留（M06 侧未做）** | M07 `01-module-design.md:1217` 要求 M06「在 `04-api-contract.md` §10 补契约，并在 `ProjectQueryFacade` 的『不做可见性过滤』旁加指引」。**核对结果：M06 的 `04-api-contract.md` 中 `grep "ProjectVisibilityFacade\\|VisibleProjects"` 命中 0 处**——**代码已交付、文档未同步**。这不阻塞 M07，但应作为 M06 的待办继续登记 |

### R2 —— M06 的项目详情页子路由可贡献（D103，**已修复**，提交 `599ab1c`）【**已解除阻塞**】

| 项 | 内容 |
|---|---|
| **M07 的断言** | `07-ui-pages.md:897`、`:902-912` 把 D103 记为**阻塞项**：「`routes.tsx` 里的子路由**是硬编码的**……**M07 交付时必然要改 M06 的 `routes.tsx`，除非先引入『路由贡献』机制」；并称「Tab 能贡献、路由不能，是一个**不对称**」 |
| **查证来源** | `S-PRT`、`S-PPSR`、`S-MR`；`git show --stat 599ab1c` |
| **结论** | **阻塞已解除。** 子路由现在通过 `FrontendModule.projectRoutes` 贡献，由 `resolveProjectSubRoutes()` 收集。**M07 只需在自己的 `module.ts` 里加 `projectRoutes`，不需要改 M06 的任何文件** |
| **依据** | ① `S-PRT`（`frontend/src/modules/project/routes.tsx`）：`<Route path="projects/:id" element={<ProjectLayout />}>` 下只剩 `<Route index .../>` 与 `{projectDetailRoutes()}`——**六条硬编码子路由已删除**；`projectDetailRoutes()` 调 `resolveProjectSubRoutes(modules)`；文件头注释明确写「**`/projects/:id` 的子路由是可贡献的**（决策 D103）……**新增一个项目内页面时不需要改本文件**」；② `S-PPSR`：M06 **自己的 6 个页面也改为走贡献机制**（`PROJECT_SUB_ROUTES: ProjectSubRoute[]`），注释写明理由「只有一条装配路径，就不会出现『M06 用自己的写法、M07 用贡献机制』的第二套约定」；③ `S-MR` 新增 `projectRoutes` 与 `resolveProjectSubRoutes`；④ 提交 `599ab1c` 含 `module-registry.test.ts`（51 行）与 `routes.test.tsx`（70 行）——**贡献机制有测试保护** |
| **对 M07 的影响** | `07-ui-pages.md:897` 的「**已确认：是硬编码的**」与 `:902-912` 的整段「阻塞项」说明**已过期**，必须更新为「**已修复（提交 `599ab1c`）**」。`08-reference-projects.md:283` 的「本稿记录的阻塞项 D103」同样过期 |
| **若项目未规定则给建议** | M07 的 `07-ui-pages.md` §7.1 应补一句实现指引：**在 M07 的 `module.ts` 中导出 `projectRoutes`**（形态照 `S-PPSR`），并把权限守卫写在各自的 `element` 里（`S-PPSR` 的注释说明「守卫写在 `element` 里，因此贡献方永远自己掌控这一条路由的门槛」） |

### R3 —— M04 的 `CustomFieldFacade` / `CustomFieldWriteFacade`【**都存在，签名一致**】

| 项 | 内容 |
|---|---|
| **M07 的断言** | `01-module-design.md:72`（`CustomFieldFacade` 只读：`definitions` / `values`）、`:73`（`CustomFieldWriteFacade.replaceValues(...)`，**整体替换而非增量**，且「M07 无需再要求 M04 改动」）、`:1221`（M04 无需改动） |
| **查证来源** | `S-CF`、`S-CFW` |
| **结论** | **两个门面都存在，签名与 M07 的引用一致** |
| **依据** | ① `S-CF:27` `List<CustomFieldDefinitionSnapshot> definitions(long tenantId, String entityType);`；`S-CF:40` `Map<Long, String> values(long tenantId, String entityType, long entityId);` ←→ M07 `01-module-design.md:72` 的「`definitions` / `values`」✓；② `S-CFW:52` `void replaceValues(long tenantId, String entityType, long entityId, Map<Long, String> values);` ←→ M07 `:73` 与 `04-api-contract.md:1155` 的「`Map<Long, String>`（整体替换）」✓；③ `S-CFW:13-16` 的类注释明确「整体替换而不是逐条 upsert」「清空与『这次没提交』在增量下无法区分」——**与 M07 `04-api-contract.md:1155` 的表述完全同源** |
| **对 M07 的影响** | **无需改动**。M07 的 `01-module-design.md:1221`（M04 无需改动）**成立** |
| **顺带核对（M07 的一个隐患）** | `S-PFMT:195-197` 的 `isCustomFieldWriteUnavailable` 注释仍写着「**M04 未交付 `CustomFieldWriteFacade`**」——那是 **M06 交付时的历史状态**，现已过期。M07 若照抄该注释会传递错误事实。**建议 M07 不引用该注释**，并在 `04-api-contract.md` 的 503 `REQUIREMENT_CUSTOM_FIELD_UNAVAILABLE` 处明确「M04 门面**已交付**」 |

### R4 —— M03 的权限点命名规范【**成立**】

| 项 | 内容 |
|---|---|
| **M07 的断言** | `05-permission-matrix.md:128`：「延续 M03 的受控三级扩展 `资源:子资源:动作`（`Nexora_IAM/05-permission-matrix.md` §2）」 |
| **查证来源** | `docs/modules/Nexora_IAM/05-permission-matrix.md`；`S-IPC` |
| **结论** | **成立。** 该表述确实在 M03 文档的 **§2**，措辞与 M07 的引用一致 |
| **依据** | ① `docs/modules/Nexora_IAM/05-permission-matrix.md:24` = `## 2. 权限点定义（本模块自己的）`，`:25` = 「延续受控三级扩展（`资源:子资源:动作`）：」——**§2 定位与措辞均正确**；② M03 自身权限点为 `iam:user:view` / `iam:user:manage` / `iam:user:reset-password` / `iam:role:view` / `iam:role:manage` / `iam:role:assign`——**确为 `资源:子资源:动作` 三段** |
| **对 M07 的影响** | **无需改动** |
| **顺带核对（M07 §4.4 的依赖）** | M07 `05-permission-matrix.md:297` 要求 `IamPermissionCatalog.ORG_LEVEL_CROSS` **保持** `List.of("organization:")`、**不加** `"requirement:"`。核对：`S-IPC:96` = `private static final List<String> ORG_LEVEL_CROSS = List.of("organization:");` —— **与要求一致，当前无需 M03 改动** |

### R5 —— M02 的员工/部门快照字段【**字段存在，但 M07 引用了 2 个不存在的字段名**】

| 项 | 内容 |
|---|---|
| **M07 的断言** | ① `01-module-design.md:312`「路径格式与 M02 的 `DepartmentSnapshot.path` 完全一致（`^/(\\d+/)+$`）」；② `01-module-design.md:700` M02 提供 `OrganizationQueryFacade.findEmployee`（在职、主部门）；③ `02-domain-model.md:518` / `:534`、`05-permission-matrix.md:583`「`EmployeeSnapshot.status = INACTIVE`」；④ `09-test-plan.md:159`「`EmployeeSnapshot.resigned = true`」；⑤ `09-test-plan.md:767`（Q4）问「`findEmployee` 是否返回离职状态」 |
| **查证来源** | `S-EMP`、`S-EMPS`、`S-DEP`、`OrganizationQueryFacade.java` |
| **结论** | **①②⑤ 成立；③④ 不成立**（引用了不存在的取值 / 字段名）。详见 §6 **E2** |
| **依据** | ① `S-DEP:14` `@param path 物化路径，形如 {@code /1/5/}`，`:27` `String path`——**与 M07 `01-module-design.md:312` 的 `^/(\\d+/)+$` 一致** ✓；② `OrganizationQueryFacade.java:41` `Optional<EmployeeSnapshot> findEmployee(long tenantId, long employeeId);`、`:52` `findEmployeeByUserId(...)` ✓；③ **`S-EMPS:23-34` 的 `EmployeeStatus` 只有 `PENDING` / `ACTIVE` / `RESIGNED` / `DISABLED` —— 没有 `INACTIVE`**；④ **`S-EMP:38-53` 的 `EmployeeSnapshot` 字段为** `id, tenantId, organizationId, userId, employeeNo, name, email, phone, positionId, status, active, hiredAt, resignedAt, primaryDepartmentId, primaryDepartmentPath` —— **没有 `resigned` 字段**；⑤ 因为 `EmployeeSnapshot` **含 `status`（String）与 `active`（boolean）**，所以 `findEmployee` **确实返回离职状态** → `09-test-plan.md` Q4 的答案是「**是**」 |
| **对 M07 的影响** | **③④ 是错的前提，必须改**（见 §6 E2）。用例 35/38（四眼原则的例外通道）**可以实现**——只要把判定条件写对 |
| **`primaryDepartmentPath` 的新增（本次特别核对项）** | **已新增**：`S-EMP:53` `String primaryDepartmentPath`，Javadoc（`:13-19`）写明「它是主部门的**物化路径快照**（形如 `/1/5/`，与本模块部门表同一份数据）……调用方需要『某部门及其子树』这类判定时，用路径前缀匹配即可，**不必为每个员工再回查本模块——那会退化成 N+1**」；并说明主部门为空或不可解析时为 `null`，「调用方应退化为『只按部门 id』，**方向是可见性收窄而不是放大**」 |
| **若项目未规定则给建议** | M07 `01-module-design.md:700` 目前写的是「`findEmployee`（在职、主部门）+ `DepartmentSnapshot.path`（部门路径，用于**展示**需求负责人的部门）」——**那是两次调用**。既然 `EmployeeSnapshot.primaryDepartmentPath` 已交付，**建议改为单次 `findEmployee`** 即可拿到主部门路径，省掉一次 `findDepartment`。注意 M07 明确「**不用于可见性**」，因此这个优化只影响展示路径，不改变权限语义 |

### R6 —— M06 是否有「项目改归属」的能力？【**没有**；M07 的前提错误】

| 项 | 内容 |
|---|---|
| **M07 的断言** | `08-reference-projects.md:334`：「若需求也存一份 `organization_id`，就必须保证它与项目的 `organization_id` 始终一致——而**项目是可以改归属的（M06 有该能力）**，届时两份数据会不一致」；`01-module-design.md:903` 把「`organizationId` 的变化」记为**需查证事项** |
| **查证来源** | `S-PCTL`、`S-PJ`、`S-PCS`、`S-PUE` |
| **结论** | **M06 没有「项目改归属」的能力。** 该断言不成立（详见 §6 **E3**） |
| **依据** | ① `S-PCTL` 的全部端点：`GET /projects`、`GET /projects/my`、`GET /projects/{id}`、`POST /projects`、`PATCH /projects/{id}`、`POST /projects/{id}/transfer-lead`、`POST /projects/{id}/archive`、`POST /projects/{id}/unarchive` —— **无「改归属」端点**；② `S-PJ` 中 `organizationId` 只出现在**构造/重建**路径（`:58` record 组件、`:90-94` 校验、`:135-147` / `:180` / `:201` / `:224` 重建），**没有任何变更 `organizationId` 的方法**；③ `S-PCS:132-160` 只在**创建**时读取并校验 `organizationId`；④ `S-PUE` 的 `changedFields` 是「字段名集合」，而 `S-PCS:225-255` 只会往里加 `name` / `description` / `startDate` / `targetDate` / `leadEmployeeId` —— **`organizationId` 从不出现** |
| **对 M07 的影响** | ① `08-reference-projects.md:334` 的「M06 有该能力」**必须删除或改写**；② `01-module-design.md:903` 的需查证项**有答案了**：`ProjectUpdatedEvent` **不携带** `organizationId` 的变化（连字段名都不带）——因此**B 方案的快照刷新机制没有触发源**；③ **D17（选 A：不存 `organization_id`）的结论不变，且理由更强**：不只是「单一真相更好」，而是「B 方案要依赖的事件在 M06 不存在」。但同时要诚实：**B 方案的动机（企业级单表筛选）依然存在**，若评审选 B，需要**先让 M06 增加改归属能力与事件**，成本比本稿估计的更高 |
| **若项目未规定则给建议** | 把 `01-module-design.md` §5.1 的方案 B 缺点补一条：「**M06 当前无『改归属』能力，也无对应事件**（`ProjectController` 端点清单 + `ProjectUpdatedEvent.changedFields` 取值集合，一手核对 2026-09-21）→ 选 B 需先扩展 M06」。`08-reference-projects.md:334` 的类比段落相应改写为「项目归属**创建后不可变**（M06 现状），因此两份数据不一致的风险**当前不存在**；但一旦 M06 开放改归属，风险立即出现——这才是『不存冗余列』的真实理由」 |

### R7 —— `Result.failure(NexoraError, String)` 是否支持携带 `data`？【**不支持**】

| 项 | 内容 |
|---|---|
| **M07 的断言/疑问** | `04-api-contract.md:799` 与 `:1508`（D68）希望 `REQUIREMENT_CHILDREN_NOT_DONE` 返回「哪几个子需求没完成」；`04-api-contract.md:1521`（Q1）、`09-test-plan.md:764`（Q1）登记为需查证；`09-test-plan.md:475`（用例 243）断言错误响应的 `data` 为 `null` |
| **查证来源** | `S-RES` |
| **结论** | **不支持。`failure` 硬编码 `null` 作为 `data`**（详见 §6 **E4**） |
| **依据** | `S-RES:133-137`：`public static <T> Result<T> failure(NexoraError errorCode, String message) { ... return new Result<>(errorCode.code(), resolved, **null**, TraceContext.currentTraceId(), List.of()); }` —— 第 3 个构造参数（`data`）**写死为 `null`**；另一个重载 `:146-148` `failure(NexoraError)` 委托给它。**类中没有带 `data` 的 `failure` 重载** |
| **对 M07 的影响** | **D68 的「带 data」方案当前无法实现**。三种出路（`04-api-contract.md:1521` 已列出两种，本次补第三种）：<br>① **在 Core 新增重载** `failure(NexoraError, String, T data)`——最小改动，但属 **Core 的平台级改动**，需 M00 评审；<br>② 把未完成子需求列表塞进 `message`——**可读性差**，前端无法结构化处理（M07 明确希望前端可操作）；<br>③ 改用 `Result.success(data, degradations)` 表达「业务上的不完整结果」——**M07 自己已判为「语义滥用」**（`:1521`），不建议；<br>④ 把「未完成子需求列表」改为**一次单独的读接口**（例如 `GET /requirements/{id}/unfinished-children`），错误响应只给码 + 计数——**不动 Core**，但多一次请求 |
| **若项目未规定则给建议** | **项目未规定**（Core 的 `Result` 只有两个 `failure` 重载）。**建议选 ④**：它不动平台代码、不滥用语义、前端仍能拿到结构化列表；把「失败 + 附带数据」这个需求留在 M07 内部解决。若评审认为必须选 ①，则应作为**平台级契约变更**统一登记（M05/M06 可能有同样需求），而不是 M07 单独要求 |
| **对 09-test-plan 的影响** | 用例 243 的断言「`data` 为 `null`」**当前成立**，可直接作为正式断言（不再是「需查证」）。若采纳建议 ④，该用例需同步改写 |

### R8 —— `ModuleGuardInterceptor` 把哪些方法视为「写」？【**非安全方法即写**】

| 项 | 内容 |
|---|---|
| **M07 的疑问** | `04-api-contract.md:1522`（Q2）、`05-permission-matrix.md:1136`（Q2）：「`PUT` / `PATCH` / `DELETE` 必须都被视为写」 |
| **查证来源** | `S-MGI` |
| **结论** | **成立。** 采用「非安全方法即写」的白名单判定，`PUT` / `PATCH` / `DELETE` / `POST` 全部视为写 |
| **依据** | `S-MGI:79-85`：`private boolean isWriteRequest(HttpServletRequest request) { String method = request.getMethod(); return !("GET".equals(method) || "HEAD".equals(method) || "OPTIONS".equals(method) || "TRACE".equals(method)); }`；Javadoc（`:70-78`）明确「用白名单而非黑名单，避免新增 HTTP 方法时漏判」；`:61-68` 在模块禁用且为写请求时抛 `MODULE_DISABLED` |
| **对 M07 的影响** | **Q2 可关闭。** M07 的模块守卫假设成立 |
| **顺带核对** | `S-MGI:30-35` 说明「模块短名由调用方传入」，且 `:37-40` 要求「注册方必须把范围限定在本模块的 API 前缀上」。M07 注册 `ModuleGuardInterceptor("requirement", ...)` 时**必须限定在 `/api/v1/requirements/**`**，否则会误伤其它模块的写操作 |

### R9 —— M06 是否已有 `ProjectArchivedEvent`？【**有**】

| 项 | 内容 |
|---|---|
| **M07 的疑问** | `06-event-contract.md:655`（Q2）：「§4.2.2 的分析假设『即使有，M07 也不订阅』。若 M06 没有这个事件，该节的分析是**防御性**的」 |
| **查证来源** | `backend/modules/Nexora_Project/src/main/java/com/nexora/project/domain/event/` |
| **结论** | **M06 有 `ProjectArchivedEvent`**（同包共 12 个事件）。因此 `06-event-contract.md` §4.2.2 的分析是**防御性的**（如该节所述）——**这是正确的表述**，不需要改 |
| **依据** | 该目录下有 `ProjectArchivedEvent.java` / `ProjectUnarchivedEvent.java` / `ProjectCreatedEvent.java` / `ProjectUpdatedEvent.java` / `ProjectCycleStatusChangedEvent.java` / `ProjectLabelChangedEvent.java` / `ProjectLeadChangedEvent.java` / `ProjectMemberAddedEvent.java` / `ProjectMemberRemovedEvent.java` / `ProjectMemberRoleChangedEvent.java` / `ProjectMilestoneCompletedEvent.java` / `ProjectViewChangedEvent.java`（共 12 个） |
| **对 M07 的影响** | **无需改动**。M07 不订阅归档事件的理由（需求归档由项目可见性传递，不需要额外同步）仍成立 |
| **若项目未规定则给建议** | 无。可在 §4.2.2 补一句「已核对：M06 确有该事件（`domain/event/ProjectArchivedEvent.java`），M07 选择不订阅的理由与它是否存在无关」 |

### R10 —— M06 的测试基建（`@MockitoBean` / `RouteRegistrationTest` / 租户上下文）【**均可沿用**】

| 项 | 内容 |
|---|---|
| **M07 的疑问** | `09-test-plan.md:765-770`（Q2 / Q3 / Q7）：`@MockitoBean` 还是 `@MockBean`？M06 的 `RouteRegistrationTest` 怎么写的？`TenantContext` 与 `CurrentOperator` 怎么设置？ |
| **查证来源** | `S-VIT`、`S-AIT`、`RouteRegistrationTest.java`（M06/M04/M05 各一份） |
| **结论** | ① **`@MockitoBean`**（Spring Boot 4 / Spring Framework 7 的写法）；② `RouteRegistrationTest` 存在，**三个模块各一份同构实现**（M04 `Nexora_System` / M05 `Nexora_Audit` / M06 `Nexora_Project`），M07 应照抄同一形态；③ 租户上下文用 **`TenantContext.set(String.valueOf(TENANT_ID))` + `try/finally` 中 `TenantContext.clear()`**，`CurrentOperator` 经 **`@MockitoBean CurrentOperatorResolver`** 注入 |
| **依据** | ① 全仓 `grep -rl "MockitoBean"` 命中**仅 1 个文件**：`backend/Nexora_App/src/test/java/com/nexora/project/ProjectVisibilityFacadeIntegrationTest.java`（提交 `07d3404` 新增）；**全仓 `@MockBean` 命中 0 处** → M06 用的是 `@MockitoBean`；② `RouteRegistrationTest.java` 位于 `backend/modules/Nexora_Project/src/test/java/com/nexora/project/adapter/input/web/`（另有 `Nexora_Audit` / `Nexora_System` 的同名文件）；③ `S-VIT:78` `@MockitoBean private CurrentOperatorResolver operatorResolver;`、`:134` / `:155` / `:174` / `:194` `TenantContext.set(String.valueOf(TENANT_ID));`，每处配 `:144` / `:162` / `:183` / `:202` `TenantContext.clear();`（`finally` 中）；`S-AIT` 是纯注解基类（`@SpringBootTest` + `@ActiveProfiles("integration")` + `@Import(TestcontainersConfiguration.class)` + `@Tag("integration")`），**不提供租户上下文设置** |
| **对 M07 的影响** | **Q2 / Q3 / Q7 可关闭**，M07 直接沿用。注意 `S-AIT` 的 Javadoc 提到「二者原有的 `@Transactional` 继续保留在子类上」——M07 的集成测试应照此把 `@Transactional` 写在子类 |
| **若项目未规定则给建议** | 无（这是「沿用既有做法」，不是新规定） |

### R11 —— `@EnableAsync` 是否已生效？【**未生效**；M06 已查证过，本次复核一致】

| 项 | 内容 |
|---|---|
| **M07 的疑问** | `06-event-contract.md:654`（Q1）：「若未生效，事件会**同步**投递……§6.1 的『订阅方读不到未提交数据』的前提会变」。M07 已注明「**M06 已查证过该项**（M06 的 `10-open-questions.md` Q5）→ **直接引用 M06 的结论**，不重复查证」 |
| **查证来源** | `docs/modules/Nexora_Project/10-open-questions.md:142-150`（M06 的 Q5）；本次复核：全仓 `grep -rn "@EnableAsync"`（含 `src/test`）→ **0 处**；`backend/Nexora_App/src/main/resources/application*.yml` 无相关配置 |
| **结论** | **复核一致：仓库无 `@EnableAsync` → `@Async` 是 no-op → 监听器在发布方的事务线程内同步执行。** M07 引用 M06 结论的做法**正确**，无需重复查证 |
| **依据** | M06 `10-open-questions.md:149` 的结论：「注解确实 meta-annotate 了 `@Async`，但仓库无 `@EnableAsync` → `@Async` 是 no-op → 监听器在『原请求线程』同步执行 → `TenantContext`（ThreadLocal）仍在」；一手来源为 `O-MODULITH`（`ApplicationModuleListener` Javadoc 的注解摘要列出 `@Async` / `@Transactional(REQUIRES_NEW)` / `@TransactionalEventListener`）与 `O-ASYNC`（Spring Framework 参考文档：「To enable support for `@Scheduled` and `@Async` annotations, you can add `@EnableScheduling` and `@EnableAsync`…」）。**本次复核：`@EnableAsync` 全仓 0 处，与 M06 结论一致** |
| **对 M07 的影响** | **无需改动**。M07 的「订阅方只操作仓储、不调命令服务」这一防御（D89）在当前线程模型下**依然正确**（一旦有人加 `@EnableAsync`，缺陷立即出现） |
| **⚠️ 顺带核对（M06 已记录的一处错误事实）** | M06 的 Q5 建议里指出 `06-event-contract.md:630` 与 `PROGRESS.md:774` 曾错称「也未引入 `spring-modulith-starter-core`」。**M07 引用 M06 结论时不要连带引用那句错误表述** |

### R12 —— 前端既有组件与机制（`Can` / `ProjectRoleGuard` / `ProjectContext` / `ProjectFilters` / `DegradationNotice` / 表单 409 / Markdown 库）

> 这一组是 `07-ui-pages.md` §10 与 `04-api-contract.md` / `05-permission-matrix.md` 的 Q 项。
> **其中 3 项的结论与 M07 文档的假设不符**，逐条列出。

#### R12.1 `Can` 是否支持「非权限点」条件？【**不支持**】

| 项 | 内容 |
|---|---|
| **M07 的疑问** | `04-api-contract.md:1523`（Q3）、`05-permission-matrix.md:1139`（Q5）、`07-ui-pages.md:898`（Q5）：`Can` 是否支持「项目角色」/「非权限点」维度？ |
| **查证来源** | `S-CAN` |
| **结论** | **不支持。** `Can` 只接受一个权限点字符串 |
| **依据** | `S-CAN:5-11`：`export interface CanProps { permission: string; children: ReactNode; fallback?: ReactNode; }`；`:19-21` 实现为 `const { can } = usePermission(); return <>{can(permission) ? children : fallback}</>;` —— **无角色、无回调、无多条件** |
| **对 M07 的影响** | M07 `05-permission-matrix.md:1139` 的「按钮需要同时看权限点、`allowedActions`、`myRole`、`asGovernor` 四个来源」**无法只靠 `Can` 表达**。**M07 需要自己的 `RequirementRoleGuard`**——这与 `04-api-contract.md:1523` 的预案一致 |
| **若项目未规定则给建议** | 建议 M07 采用 **`Can`（横向能力）+ `RequirementRoleGuard`（纵向身份/治理者）嵌套**的形态，**完全照 `S-PRG` 的形态**（见 R12.2）：外层 `Can` 管权限点，内层角色守卫管身份。这样「四个来源」被拆成两层，每层只有一个判定，避免出现一个「什么都判」的组件 |

#### R12.2 `ProjectRoleGuard` 是否从 `ProjectContext` 取 `myRole`？【**不是——它从 prop 取**】

| 项 | 内容 |
|---|---|
| **M07 的疑问** | `07-ui-pages.md:900`（Q7）：「`ProjectRoleGuard` 是否真的从 `ProjectContext` 取 `myRole`？」（该行已自行推测「应基于 `permissions.ts` 的 `roleAtLeast`」） |
| **查证来源** | `S-PRG`、`S-PCX` |
| **结论** | **不是。** `ProjectRoleGuard` 是**纯展示组件**：`role` 由**调用方作为 prop 传入**（通常来自 `useProjectContext().myRole`），它自己不读 context。**它的判定逻辑确实是 `permissions.ts` 的 `roleAtLeast`**（M07 的推测部分正确） |
| **依据** | ① `S-PRG:36-40`：`export interface ProjectRoleGuardProps { atLeast: "OWNER" \| "MEMBER"; role: string \| null; children: (allowed: boolean) => ReactNode; }`；`:42` `const allowed = roleAtLeast(role, atLeast);`；② `S-PRG:3` `import { PROJECT_ROLE_TOOLTIP, roleAtLeast } from "../permissions";` ✓ 与 M07 的推测一致；③ `S-PCX:30` `myRole: string \| null;`（在 `ProjectContextValue` 中）——context **提供** `myRole`，但由调用方取出后传给守卫 |
| **⚠️ 对 M07 的关键影响** | `S-PCX:31-36` 明确：`myRole`「**不含『治理者』**：数据范围为 `ALL` 的调用方在后端被视作隐式 `OWNER`（决策 D78），但 `ProjectDetailResponse` **没有返回 `governor` 字段，前端无从判断**」。<br>→ **M07 的 `asGovernor` 无法从 M06 的 `ProjectContext` 取得**。M07 的详情页若依赖 `asGovernor` 驱动按钮，**必须由 M07 自己的接口返回该字段**（M07 的需求详情响应自带 `allowedActions`，见 `05-permission-matrix.md` D88） |
| **若项目未规定则给建议** | ① M07 写 `RequirementRoleGuard` 时**照 `S-PRG` 的 props 形态**（`atLeast` + `role` + 渲染函数 `children`），**不要**让它自己读 context（否则会与 M06 的第二套写法分叉）；② `asGovernor` 应作为 **M07 自己的 context / props** 提供（因为 M07 的响应里才有它），**不要试图从 M06 的 context 取**；③ 注意 `S-PRG` 对 `≥ OWNER` 用 `fieldset[disabled]` 强制禁用、对 `≥ MEMBER` 直接不渲染（D122）——M07 若沿用这个「两档行为」需在文档里写明，否则会出现「同一个组件在两个模块里行为不同」 |

#### R12.3 `ProjectFilters` 是否用 `useSearchParams` 把筛选放进 URL？【**是，但状态在页面层**】

| 项 | 内容 |
|---|---|
| **M07 的疑问** | `07-ui-pages.md:894`（Q1）、`:881`（D105）：「M06 的 `ProjectFilters` 是否用 `useSearchParams` 把筛选状态放进 URL？」（要求 M07 与 M06 一致） |
| **查证来源** | `S-PF`、`S-PLP` |
| **结论** | **M06 确实把筛选状态放进 URL，但持有者是页面（`ProjectListPage`）而不是筛选组件** |
| **依据** | ① `S-PF`（`ProjectFilters.tsx`）中 `grep "useSearchParams\\|useState"` → **0 处**（纯展示组件）；② `S-PLP:22` `import { useSearchParams } from "react-router-dom";`、`:59` `const [searchParams, setSearchParams] = useSearchParams();`、`:135` `<ProjectFilters .../>`（把状态与回调作为 props 传入） |
| **对 M07 的影响** | D105（「筛选状态进 URL」）的**决策成立**，且与 M06 一致。但 M07 要注意**实现位置**：URL 状态应放在**页面组件**（如 `RequirementListPage`）里，筛选组件保持**无状态**——否则会出现「M06 页面持有、M07 组件持有」的第二套约定 |
| **若项目未规定则给建议** | 在 `07-ui-pages.md` D105 旁补一句实现指引：「状态持有在**页面**（对齐 `S-PLP:59`），筛选组件只接收 props（对齐 `S-PF`）」 |

#### R12.4 `DegradationNotice` 的 props 形状是否允许 M07 复用？【**组件可复用；文案映射必须自己写**】

| 项 | 内容 |
|---|---|
| **M07 的疑问** | `07-ui-pages.md:895`（Q2）、`:616-620`：假设「若它的 props 是 `degradations: Degradation[]` 且文案映射在组件内」则可复用；否则 M07 需要自己的映射 |
| **查证来源** | `S-DN`、`S-PFMT`、`S-PLP`（`ProjectLayout` 的用法） |
| **结论** | **假设的前半不成立、后半成立**：组件的 props **不是** `degradations: Degradation[]`，而是 **`text: string \| null`**；**文案映射确实在组件外**（M06 的 `project-format.ts`），因此 **M07 必须自己写映射**。但组件本身是通用的，**可以直接复用** |
| **依据** | ① `S-DN:22` `export function DegradationNotice({ text }: { text: string \| null })`；`:23-25` `if (text === null) return null;`；组件只负责渲染一个中性 `Alert`；② `S-DN:13` 注释：「**只提示当前页面用到的降级项**（由调用方用 `describeDegradations` 过滤后传入）」——但 **`grep "describeDegradations" frontend/src` 命中 0 处实现**（只有这一句注释引用它）→ **该函数不存在**，注释已过期；③ 实际的映射函数是 `S-PFMT:145` `describeNameDegradation(missing: { organization?: boolean; employee?: boolean; department?: boolean }): string \| null`，`:163` 返回拼接后的中文文案——**M06 专用**，且其 Javadoc（`:132-136`）说明 M06 的数据源是「**字段为 `null`**」而不是 `degradations[]`（因为 M06 用 Core 的 `PageResult`，**没有承载 `degradations` 的位置**）；④ 调用点：`ProjectLayout.tsx:138` 构造 `degradationText`、`:211` `<DegradationNotice text={degradationText} />` |
| **对 M07 的影响** | ① **复用方式变了**：M07 不需要 `degradations: Degradation[]` 形态的组件，只需要把**自己算好的文案字符串**传进去；② **M07 的输入形态比 M06 好**：M07 的响应走 Core 的 `Result`，**有 `degradations` 字段**（`S-RES:68` `List<Degradation> degradations`，`@JsonInclude(NON_EMPTY)`）——M06 恰恰**没有**。因此 M07 可以**真正基于 `degradations[]` 做映射**，比 M06 的「按字段为 null 猜」更准确。这一点**值得在文档里写明**（它是 M07 相对 M06 的一个实质改进，且理由是客观的：M07 的响应形状支持） |
| **若项目未规定则给建议** | ① **跨模块引用 M06 的组件文件（`frontend/src/modules/project/components/DegradationNotice.tsx`）是否需要许可——项目未规定**。`AGENTS.md` 只规定了**后端**模块边界（Public API / Domain Event / Infrastructure Adapter），**前端没有对应规则**（`S-AGENTS` 的「模块边界规则」节）。**建议**：在前端也确立一条约定——「跨模块复用**无业务语义的展示组件**（如 `DegradationNotice`）允许；复用**带业务映射的函数**（如 `describeNameDegradation`）不允许，各模块自己写」。若评审认为前端也要严格隔离，则 M07 应复制一个同形态组件（成本很低，但会产生两份渲染逻辑）——**这需要评审裁决**；② 若复用，建议顺手把 `S-DN:13` 那句指向不存在函数的注释修正（属 M06 文件，需 M06 同意） |

#### R12.5 `ProjectFormDialog` 如何处理 409 并发冲突？【**未特殊处理——按普通错误渲染**】

| 项 | 内容 |
|---|---|
| **M07 的疑问** | `07-ui-pages.md:896`（Q3）、`:674`：「M06 的 `ProjectFormDialog` 是否这样处理需查证」（M07 的 D106 认为「并发冲突不是用户的错」，应给中性提示） |
| **查证来源** | `S-PFD`（`ProjectFormDialog.tsx`）、`S-FD`（`FormDialog` 组件）、`S-PFMT` |
| **结论** | **M06 没有对 409 做特殊处理**：任何 `ApiError` 都按**同一种 `destructive`（红字）**渲染，并直接显示后端 `message` + `code`。**M07 的 D106 若照此实现，会与 M06 分叉** |
| **依据** | ① `ProjectFormDialog.tsx:118` 提交时带 `version: project.version`（注释「乐观锁必填，不匹配返回 409」）；`:94` `error={mutation.error}` 把错误交给通用表单组件；② `S-FD:74` `const apiError = error instanceof ApiError ? error : undefined;`，`:90-94` 渲染为 `<p className="text-sm text-destructive">{apiError.message}（{apiError.code}）</p>` —— **无按错误码分支**，409 与 400 的呈现完全相同；③ M06 的 `describeProjectError`（`S-PFMT:206`）虽存在，但**该对话框并未使用它**（用的是 `apiError.message` 直出） |
| **对 M07 的影响** | `07-ui-pages.md:881` 的 D106（并发冲突给中性提示）**是对 M06 的偏离**，不是「与 M06 一致」。M07 必须**显式裁决**：<br>（a）**跟随 M06**：409 也用 `destructive` —— 一致，但用户体验差（用户没做错事却看到红字）；<br>（b）**偏离 M06**：给中性提示 + 「刷新后重试」—— 更好，但两模块不一致；<br>（c）**推动 M06 一起改**：把「409 走中性提示」提为**平台级前端约定**，两边同时改 |
| **若项目未规定则给建议** | **项目未规定**（既无平台级前端错误呈现约定，M06 也未特殊处理 409）。**建议选 (c)**：理由与 M07 文档的判断一致——「并发冲突不是用户的错」，且这是**同一个问题**（乐观锁冲突的呈现），按 `AGENTS.md` 的「同一规则只能有一个可信实现」精神，应统一而非各写一套。若短期内 M06 无法改，则选 (b) 并在 M07 文档中**明确记录这是一处有意的不一致**及其理由（不要写成「与 M06 一致」） |

#### R12.6 前端是否已有 Markdown 渲染库？【**没有**】

| 项 | 内容 |
|---|---|
| **M07 的疑问** | `07-ui-pages.md:899`（Q6）：「§1.2 的『正文必须转义』依赖一个安全的渲染方案」 |
| **查证来源** | `S-PKG` |
| **结论** | **没有。** `dependencies` 与 `devDependencies` 中**均无** `react-markdown` / `marked` / `remark` / `rehype` / `dompurify` / `sanitize-html` 等任何 Markdown 或 HTML 净化库 |
| **依据** | `S-PKG` 的 `dependencies`：`@fontsource-variable/geist`、`@hookform/resolvers`、`@tanstack/react-query`、`class-variance-authority`、`clsx`、`cn`、`lucide-react`、`radix-ui`、`react`、`react-dom`、`react-hook-form`、`react-router-dom`、`tailwind-merge`、`tw-animate-css`、`zod`、`zustand`；`devDependencies` 为构建/测试工具链（`vite` / `vitest` / `eslint` / `prettier` / `tailwindcss` / `typescript` 等）—— **无任何 Markdown / 净化库** |
| **对 M07 的影响** | M07 的需求正文若要求 Markdown 渲染，**当前没有任何实现基础**。三个选项：<br>（a）**纯文本 + 转义**（`textContent` 而非 `innerHTML`）——**零新增依赖、零 XSS 风险**，但富文本表达力受限；<br>（b）**新增一个 Markdown 库 + 净化库**——需评审（引入第三方依赖、AGENTS.md 的前端技术栈清单中未列 Markdown 库）；<br>（c）**沿用 M06 的做法**——需先查 M06 是否有正文渲染（本次未核对 M06 的正文渲染实现） |
| **若项目未规定则给建议** | **项目未规定**。**建议选 (a)**：`07-ui-pages.md` §1.2 的原始要求是「**正文必须转义**」，(a) 用 `textContent` 天然满足，且不需要引入任何依赖；等到确有富文本需求时再引入库，**并把「引入哪个库 + 如何净化」作为一次独立决策**记录。若选 (b)，注意必须**同时**引入净化（`rehype-sanitize` 或 `dompurify`），只引入渲染库等于开了 XSS 面 |

#### R12.7 M06 是否已修正 M02/M04 的事件契约文档？【**M04 已修正；M02 无该表述**】

| 项 | 内容 |
|---|---|
| **M07 的疑问** | `06-event-contract.md:656`（Q3）：「§8.2 里『M04/M02 的 `06-event-contract.md` §4 需修正』是 M06 提出的，**若 M06 已做，M07 只需引用**」 |
| **查证来源** | `docs/modules/Nexora_System/06-event-contract.md`；`docs/modules/Nexora_Organization/06-event-contract.md` |
| **结论** | ① **M04（Nexora_System）已修正**：原文「M05 订阅本模块全部事件」处已改为带说明的修正文本；② **M02（Nexora_Organization）文档中没有该表述**（`grep "M05 订阅\\|订阅本模块全部事件"` 命中 0 处），其 `## 4.` 章节标题为「**待评审确认**」 |
| **依据** | ① `docs/modules/Nexora_System/06-event-contract.md:116`：「> 上表原先写『M05 订阅本模块全部事件』，**这与实现不符，且照做会出错**。」`:127`：「而不是『M05 订阅了这个事件』。真正订阅 M05 的只有需要跨模块联动的场景，」；② `docs/modules/Nexora_Organization/06-event-contract.md:107` = `## 4. 待评审确认`，**全文无「M05 订阅」相关表述** |
| **对 M07 的影响** | `06-event-contract.md` §8.2 的「需要同步修改的其它模块文档」清单中，**M04 一项可标记为已完成，M02 一项可删除**（该表述本就不存在） |
| **若项目未规定则给建议** | 无（属文档同步，非规定缺失） |

#### R12.8 M05 是否已有「业务模块审计走端口」的平台级结论？【**有（以指导流程形式）**】

| 项 | 内容 |
|---|---|
| **M07 的疑问** | `06-event-contract.md:657`（Q4）：「§8.3 的建议依赖它（查 M05 的 `06-event-contract.md` §3 是否有该结论）」 |
| **查证来源** | `docs/modules/Nexora_Audit/06-event-contract.md`；`S-CS` |
| **结论** | **有。** M05 的 §3.3 以「决策流程」形式给出了平台级指导：命令服务里用 `CommandSupport.audit`（机制 A，默认），拦截器/异步链路/Agent 回调里才发事件让 M05 订阅（机制 B） |
| **依据** | ① `docs/modules/Nexora_Audit/06-event-contract.md:129` = `### 3.3 未来模块的判定流程（给 M06+ 的指导）`，决策树写明「动作发生在命令服务 / 应用服务里？→ 用机制 A：`CommandSupport.audit(auditPublisher, ...)` ✅ **默认**」；「动作发生在拦截器 / Filter / 异步链路 / Agent 回调里？→ 用机制 B：发领域事件，M05 订阅 → **必须先在 06-event-contract.md 登记**」；`:104` = `### 3.2 明确**不**订阅的事件（**这一节比上面那节更重要**）`；② 代码侧：`S-CS:94` `public static void audit(AuditEventPublisher publisher, ...)` —— 端口调用形态存在 |
| **对 M07 的影响** | M07 `06-event-contract.md` §8.3 的「建议上升为平台级约定」**已被 M05 以流程形式覆盖**。M07 的引用成立 |
| **若项目未规定则给建议** | 无。可在 §8.3 把「**建议**上升为平台级约定」改为「**M05 §3.3 已是平台级指导**（一手来源：`Nexora_Audit/06-event-contract.md:129`），M07 按机制 A 执行」 |

#### R12.9 `CommandSupport.publish` 的签名【**与 M07 引用一致**】

| 项 | 内容 |
|---|---|
| **M07 的疑问** | `06-event-contract.md:658`（Q5）：「§3.5 依赖它（`publish(ApplicationEventPublisher publisher, List<Object> events)`）」（M07 已注明「已在 M06 的文档里确认 → 直接引用」） |
| **查证来源** | `S-CS` |
| **结论** | **签名一致** |
| **依据** | `S-CS:72-73`：`public static void publish(ApplicationEventPublisher publisher, List<Object> events) { events.forEach(publisher::publishEvent); }` —— 与 M07 `06-event-contract.md` §3.5 引用的签名**逐字一致** |
| **对 M07 的影响** | **无需改动**。另注：`S-CS` 还有 `requireConfirmed(boolean confirmed, String action)`（`:56`）——M07 的「高危操作二次确认」可直接复用，不必自建 |

#### R12.10 M06 的高危审计调用（`audit` 第 5 参数为 `true`）【**6 处**】

| 项 | 内容 |
|---|---|
| **M07 的疑问** | `09-test-plan.md:769`（Q6）：「审计的 `CommandSupport.audit` 的第 5 个参数（`highRisk`）在 M06 的实际调用里是 `true` 的**数量与动作名**」 |
| **查证来源** | `S-PCS`、`ProjectMemberCommandService.java`、`ProjectOwnershipManager.java` |
| **结论** | **共 6 处**把 `highRisk` 传为 `true` |
| **依据** | `ProjectCommandService.java:278`（归档）、`:339`、`:374`（`ProjectCommandService` 内另两处高危）；`ProjectMemberCommandService.java:182`、`:217`（成员相关）；`ProjectOwnershipManager.java:182`（负责人转移）。**注：本次只统计了「参数值为 `true`」的出现次数（6），未逐条抄录动作名**——用例 299 若要断言具体动作名，需按上列行号逐一读取 |
| **对 M07 的影响** | M07 可以据此**校准自己的高危动作数量级**，但**不要照抄 6 这个数字**（M07 的动作集不同）。用例 299 的断言值应以 M07 自己的 `audit(..., true, ...)` 调用点为准 |
| **若项目未规定则给建议** | **项目未规定**「哪些动作算高危」。**建议**：M07 在 `01-module-design.md` 的高危动作表里**显式列出**动作名清单，并让用例 299 断言「调用点集合 == 文档列出的集合」（而不是断言一个数字）——这样新增高危动作时测试会失败，形成真正的护栏 |

#### R12.11 M06 的 `RouteRegistrationTest`【**存在，可直接沿用**】

| 项 | 内容 |
|---|---|
| **M07 的疑问** | `09-test-plan.md:766`（Q3）：「M06 的 `RouteRegistrationTest` 是怎么写的？用例 246 要沿用同一形态」 |
| **查证来源** | `backend/modules/Nexora_Project/src/test/java/com/nexora/project/adapter/input/web/RouteRegistrationTest.java`（另有 M04 / M05 同名文件） |
| **结论** | **存在，且 M04 / M05 / M06 三个模块各有一份同构实现**——说明这已是**跨模块的既有测试形态**，M07 照抄即可 |
| **依据** | 路径与文件名核对；「三份同名文件」这一事实本身即证明它是既定形态（不是 M06 的一次性写法） |
| **对 M07 的影响** | 用例 246 直接沿用。**本次未逐行阅读该测试内容**（只核对了存在性与「三模块同构」）——M07 编码时应实际打开 M06 的那一份照抄 |
| **若项目未规定则给建议** | 无 |

---

## 4. Q 系列：M07 各文档「需查证事项」章节的逐条结论

> 以下按文档归类。**已在 §2 / §3 查实的，这里只给结论与交叉引用**，不重复依据。

### 4.1 `03-database-design.md` §12

| # | 问题 | 查证来源 | 结论 | 依据 / 交叉引用 | 若项目未规定则给建议 |
|---|---|---|---|---|---|
| **Q1** | M06 的 `JsonbStringTypeHandler` 是否已上提到 Core（`com.nexora.core.persistence`）？ | `find backend -name "JsonbStringTypeHandler.java" -not -path "*/target/*"` | **没有上提到 Core** | 命中**两处**：`backend/modules/Nexora_Project/src/main/java/com/nexora/project/adapter/output/persistence/JsonbStringTypeHandler.java`、`backend/modules/Nexora_System/src/main/java/com/nexora/system/adapter/output/persistence/JsonbStringTypeHandler.java`——**都在各模块的 `adapter` 包内，Core 的 `com.nexora.core.persistence` 下不存在** | M07 的 `default_custom_fields jsonb` 需要它。**三个选项**：(a) **M07 自建一份**（与 M06/M04 的第三份——**会形成第三处重复，违背 AGENTS.md「同一逻辑只能有一个可信实现」**）；(b) **推动上提到 Core**（正确做法，但属平台级改动，需 M00 评审；上提后 M06/M04 的副本应删除——`S-MGI` 的类注释正好记录了「上提后副本已删除」的先例）；(c) 不使用 `jsonb`，改用 `text` 存 JSON 字符串（规避问题，但失去 PG 的 jsonb 查询能力）。**建议 (b)**：这是**平台级的基础设施**，不是模块业务逻辑；且仓库已有「上提到 Core 并删除副本」的先例（`ModuleGuardInterceptor`）。**该建议应同时提给 M04/M06**（它们也各有一份） |
| **Q2** | M06 是否已提供「按项目 id 批量查组织归属」？`ProjectSnapshot` 是否含 `organizationId`？ | `S-PQF`、`S-PSN` | **可用（文档已自行确认，本次复核一致）** | ① `S-PQF:57` `List<ProjectSnapshot> findAllByIds(long tenantId, Collection<Long> projectIds);` ✓；② `S-PSN:51` `long organizationId,` ✓ —— **`ProjectSnapshot` 确实含 `organizationId`** | 无（结论已成立） |
| **Q3** | 附件上传的实际流程（前端直传对象存储）是否已确定？ | `S-DOC17`；`docs/modules/` 目录清单；`企业研发与运维一体化SaaS_..._v1.0.md` | **项目未规定（仅有模块级规划）** | ① `S-DOC17`（实施文档 §17）**只列业务能力**（含「附件」一项），**无上传流程**；② 实施文档的模块清单第 385 行有「`M19 \| Storage \| P2 \| Bucket、Object、上传下载 \| S3/MinIO`」——**只登记了模块与选型**，未规定「直传 / 中转」；③ 全仓 `grep "上传\\|直传\\|presign\\|签名"` 在实施文档中**只命中模块清单那一行**；④ `docs/modules/` 下**没有 `Nexora_Storage`**（M19 设计文档不存在） | **项目未规定**。M07 §4.2 的 `upload_status` 状态机**假设了「前端直传 + 回调登记」**，但该假设**没有依据**。**建议**：(a) M07 在文档中把该状态机的**前提显式标注为假设**，并写明「M19 设计文档交付后必须复核」；(b) 同时把「附件上传流程（直传 vs 中转）」作为**一条待 M19 裁决的接口需求**登记（因为 M07 的 `requirement_attachment` 表结构与 `storage_key` 的生成方（前端 vs 后端）直接取决于此）；(c) **不要把 `storage_key` 由前端生成写成既定事实**（`04-api-contract.md` §7.1 目前如此假设） |
| **Q4** | `requirement.tree.max-depth` 是否有业务上界？ | `S-DOC17`；`03-database-design.md:1101`（D43） | **项目未规定** | `S-DOC17` 的「业务」清单含「需求拆解」，**未规定拆几层**；`03-database-design.md:1128` 已自行记录「实施文档 §17 未规定 → **本稿的 3 层是设计选择**」 | **项目未规定**。M07 的 3 层是**设计选择**（`01-module-design.md` D3），理由三条已写清且**不依赖 Plane**（`08-reference-projects.md` §3.3）。**建议**：把「3 层」从「需评审确认」升级为**显式决策**（评审记录一句「§17 未规定，取 3 层」），并保留「库层 CHECK 写死 `depth BETWEEN 0 AND 2`」——这样将来要放开时，**改 CHECK 的迁移是显式的**（这正是 `03-database-design.md` 的设计意图） |
| **Q5** | M04 的 `sys_config` 是否支持 `NUMBER` 类型？ | `S-CVT` | **支持（文档已自行确认，本次复核一致）** | `backend/modules/Nexora_System/src/main/java/com/nexora/system/domain/model/ConfigValueType.java:18` `NUMBER,`（枚举含 `NUMBER`；`:44` / `:90` 有 `case NUMBER ->` 的解析分支，返回 `BigDecimal`）；另 `SetSystemConfigRequest.java:24` 的正则 `"STRING\|NUMBER\|BOOLEAN\|JSON"` 进一步佐证取值集合 | 无（结论已成立）。M07 §9 的 6 个 `NUMBER` 配置项**可用** |
| **§10** | 数据量与容量估算（实施文档是否规定租户规模） | `企业研发与运维一体化SaaS_..._v1.0.md` | **项目未规定** | 全仓 `grep "租户数\\|用户数\\|并发\\|数据量\\|万级\\|百万"` 在实施文档中**只命中第 442 行的「租户数据范围」**（指数据范围概念，**不是规模**）——**实施文档未给出任何租户/用户/数据量规模指标** | **项目未规定**。**建议**：M07 的容量估算段落**明确标注「本文档的规模假设为假设，非项目规定」**，并把估算参数（每租户需求数、每需求附件数等）提为**可运行时调整的配置项**（符合 AGENTS.md「配置项默认应设计为可运行时调整，不把可管理参数硬编码进代码」），而不是写死在文档里。同时建议把「目标租户规模」**上提给 M00** 作为一条平台级缺失登记——它不只影响 M07 |

### 4.2 `04-api-contract.md` §15

| # | 问题 | 查证来源 | 结论 | 依据 / 交叉引用 | 若项目未规定则给建议 |
|---|---|---|---|---|---|
| **Q1** | `Result.failure(NexoraError, String)` 是否支持携带 `data`？ | `S-RES:133-137` | **不支持** | 见 §6 **E4** / R7 | 见 R7（建议「改用独立的读接口」） |
| **Q2** | `ModuleGuardInterceptor` 对 `PUT`/`PATCH` 的「是否安全方法」判定 | `S-MGI:79-85` | **非安全方法即写（含 `PUT`/`PATCH`/`DELETE`/`POST`）** | 见 R8 | 无（另注意注册范围必须限定在 M07 的 API 前缀） |
| **Q3** | 前端 `Can` 组件是否支持「项目角色」维度 | `S-CAN:5-11` | **不支持** | 见 R12.1 | 见 R12.1（`Can` + `RequirementRoleGuard` 嵌套） |
| **Q4** | M06 的 `ProjectVisibilityFacade` 是否已被接受？ | `S-VIS`、`S-VISP` | **已交付，与假设一致** | 见 R1 | 无（另：M06 的 `04-api-contract.md` **尚未补契约**，属 M06 待办） |
| **Q5** | 附件上传的实际流程 | 同 4.1 Q3 | **项目未规定** | 见 4.1 Q3 | 见 4.1 Q3 |

### 4.3 `05-permission-matrix.md` §14

| # | 问题 | 查证来源 | 结论 | 依据 / 交叉引用 | 若项目未规定则给建议 |
|---|---|---|---|---|---|
| **Q1** | M06 是否接受新增 `ProjectVisibilityFacade`？ | `S-VIS` | **已交付** | 见 R1 | 无 |
| **Q2** | `ModuleGuardInterceptor` 把哪些方法视为「写」？ | `S-MGI:79-85` | **非安全方法即写** | 见 R8 | 无 |
| **Q3** | `IamPermissionCatalogTest` 的第四个测试是否已扩展？ | `S-IPCT:112-130` | **测试存在，但未扩展——仍只断言 `system:` 前缀** | `S-IPCT:112-130`：`@Test @DisplayName("企业级角色不持有任何系统管理权限") void 企业级角色不持有系统权限()`，断言为 `assertThat(permissions).as(...).noneMatch(code -> code.startsWith("system:"))` —— **只覆盖 `system:`**。这与 M06 `05-permission-matrix.md` §8.4 的判断一致（M06 已明确记录「**不检查 `project:`**——即这条测试**不会**拦住『给 `ORG_*` 加了 `project:`』。因此 §4.4 的约束**没有测试保护**」） | **项目未规定**「第四个测试要不要覆盖本模块前缀」。**建议**：把 M07 的诉求**并入 M06 已登记的那条待排期需求**——把第四个测试扩展为「企业级角色不持有 `system:*` 与 `requirement:*`（含 `project:*`）」，或更彻底地改为「企业级角色只持有 `organization:*`」（与 `S-IPC:96` 的 `ORG_LEVEL_CROSS = List.of("organization:")` **同源**，且**新增模块时自动覆盖**）。**后一种写法更好**：它把约束从「枚举禁止清单」变成「白名单」，将来 M08/M09 等新模块不需要再改测试 |
| **Q4** | M03 的 `VisibleMenuAssembler` 是否支持「顶级菜单 + 无子菜单」？ | `S-VMA:69-87`、`S-MENU:29-30` | **支持**（前提是该菜单的 `type` 不是 `DIRECTORY`） | ① `S-MENU:29-30`：`/** {@code DIRECTORY} / {@code MENU} / {@code BUTTON}，由数据库 CHECK 约束限定。 */ private String type;` —— **`MENU` 是合法取值**；② `S-VMA:69-87`：`filterNode` 中 `boolean directory = DIRECTORY.equals(node.type()); if (directory) { return children.isEmpty() ? null : new MenuTreeNode(...); }` —— **只有 `DIRECTORY` 类型才会因「无可见子级」而被丢弃**；非目录类型走 `boolean granted = grantedMenuCodes.contains(node.code()) \|\| (node.permissionCode() != null && permissions.contains(node.permissionCode())); return granted ? new MenuTreeNode(node.code(), node.name(), node.path(), children) : null;` —— **`children` 为空也照常返回** | 无（结论：**支持**）。M07 的 `requirement` 顶级菜单**只要 `type = 'MENU'` 即可**，与 M06 的 `project`（`type='DIRECTORY'` + 两个子菜单）形态不同但**都被支持**。**建议**：M07 的菜单注册 SQL 中把 `type` 显式写为 `'MENU'`，并在 `05-permission-matrix.md` §11.2 注明「顶级无子菜单依赖 `type != 'DIRECTORY'`（一手来源 `VisibleMenuAssembler.filterNode`）」——否则后来者可能误以为「顶级必须建目录」 |
| **Q5** | 前端 `Can` 组件是否支持「非权限点」的条件？ | `S-CAN` | **不支持** | 见 R12.1 | 见 R12.1 |

### 4.4 `06-event-contract.md` §10

| # | 问题 | 查证来源 | 结论 | 依据 / 交叉引用 | 若项目未规定则给建议 |
|---|---|---|---|---|---|
| **Q1** | `@EnableAsync` 是否已生效？ | M06 `10-open-questions.md:142-150`；全仓 `@EnableAsync` 搜索 | **未生效（M06 已查证，本次复核一致）** | 见 R11 | 无（M07 引用 M06 结论的做法正确） |
| **Q2** | M06 是否有 `ProjectArchivedEvent`？ | `domain/event/` 目录 | **有** | 见 R9 | 无 |
| **Q3** | M06 是否已落实「M02/M04 的文档修正」？ | M04 / M02 的 `06-event-contract.md` | **M04 已修正；M02 无该表述** | 见 R12.7 | 无 |
| **Q4** | M05 是否已有「业务模块审计走端口」的平台级结论？ | `docs/modules/Nexora_Audit/06-event-contract.md:129` | **有（以 §3.3 决策流程形式）** | 见 R12.8 | 无 |
| **Q5** | `CommandSupport.publish` 的具体签名 | `S-CS:72-73` | **一致** | 见 R12.9 | 无 |

### 4.5 `07-ui-pages.md` §10

| # | 问题 | 查证来源 | 结论 | 依据 / 交叉引用 | 若项目未规定则给建议 |
|---|---|---|---|---|---|
| **Q1** | M06 的 `ProjectFilters` 是否用 `useSearchParams`？ | `S-PF`、`S-PLP:59` | **是，但状态在页面层** | 见 R12.3 | 见 R12.3（状态放页面，组件保持无状态） |
| **Q2** | `DegradationNotice` 的 props 是否允许复用？ | `S-DN:22`、`S-PFMT:145` | **组件可复用；文案映射必须自己写**（props 是 `text: string \| null`，不是 `degradations[]`） | 见 R12.4 | 见 R12.4（前端跨模块复用规则项目未规定，需裁决） |
| **Q3** | `ProjectFormDialog` 如何处理 409？ | `S-FD:74`、`:90-94` | **未特殊处理——按普通 `destructive` 错误渲染** | 见 R12.5 | 见 R12.5（建议提为平台级前端约定） |
| **Q4** | M06 的 `routes.tsx` 子路由是否硬编码？ | `S-PRT`、`S-PPSR`、`S-MR` | **已修复为可贡献（提交 `599ab1c`）** | 见 R2 | 见 R2（在 M07 的 `module.ts` 导出 `projectRoutes`） |
| **Q5** | `Can` 是否支持「非权限点」条件？ | `S-CAN` | **不支持** | 见 R12.1 | 见 R12.1 |
| **Q6** | 前端是否已有 Markdown 渲染库？ | `S-PKG` | **没有** | 见 R12.6 | 见 R12.6（建议先纯文本 + `textContent`） |
| **Q7** | `ProjectRoleGuard` 是否从 `ProjectContext` 取 `myRole`？ | `S-PRG:36-42`、`S-PCX:30-36` | **不是——从 prop 取；且 M06 的 context 不含 `governor`** | 见 R12.2 | 见 R12.2（`asGovernor` 必须由 M07 自己提供） |

### 4.6 `09-test-plan.md` §10

| # | 问题 | 查证来源 | 结论 | 依据 / 交叉引用 | 若项目未规定则给建议 |
|---|---|---|---|---|---|
| **Q1** | `Result.failure` 是否支持携带 `data`？ | `S-RES:133-137` | **不支持** | 见 §6 E4 / R7 | 见 R7（用例 243 的「`data` 为 `null`」断言**当前成立**，可转为正式断言） |
| **Q2** | `@MockitoBean` 还是 `@MockBean`？ | 全仓搜索 | **`@MockitoBean`**（`@MockBean` 命中 0 处） | 见 R10 | 无 |
| **Q3** | M06 的 `RouteRegistrationTest` 怎么写的？ | 三模块同名文件 | **存在，M04/M05/M06 各一份同构实现** | 见 R12.11 | 无（编码时照抄 M06 那份） |
| **Q4** | `findEmployee` 是否返回离职状态？ | `S-EMP`、`S-EMPS` | **返回**（`EmployeeSnapshot` 含 `status` 与 `active`）——但 **M07 引用的字段名错误** | 见 §6 **E2** / R5 | 用例 35/38 **可实现**；判定条件须改为 `status == "RESIGNED"` 或 `active == false` |
| **Q5** | `ProjectVisibilityFacade` 是否会新增？`VisibleProjects.truncated` 的语义？ | `S-VIS`、`S-VISP:21-32` | **已新增（提交 `07d3404`）；`truncated` 语义已明确** | 见 R1 | 无 |
| **Q6** | M06 的 `highRisk = true` 调用数量与动作名 | `S-PCS` 等 | **6 处**（未逐条抄录动作名） | 见 R12.10 | 见 R12.10（建议 M07 断言「调用点集合 == 文档列出的集合」而非数字） |
| **Q7** | M06 集成测试里 `TenantContext` 与 `CurrentOperator` 怎么设置？ | `S-VIT`、`S-AIT` | **`TenantContext.set(...)` + `finally { TenantContext.clear(); }`；`CurrentOperator` 用 `@MockitoBean CurrentOperatorResolver`** | 见 R10 | 无 |

### 4.7 `09-test-plan.md` 正文中的另两处「需查证」

| 位置 | 问题 | 结论 | 依据 | 若项目未规定则给建议 |
|---|---|---|---|---|
| `09-test-plan.md:227`（用例 81） | 序号超过 999999 时的行为（`REQ-1000000` 为 7 位）——**本稿未定义该边界** | **项目未规定** | `S-DOC17` 的「业务」清单**未涉及编码格式**；全仓 `grep "需求编码\\|REQ-\\|编码规则"` 在实施文档中**命中 0 处** | **项目未规定**。**建议**：① 在 `02-domain-model.md` 明确「需求编码的位数上限与溢出行为」——三种可选：(a) 超过 999999 时**扩展位数**（`REQ-1000000` 合法，编码不再是定长）；(b) **抛错**（写满即拒绝新建，需人工介入）；(c) 编码分段（按项目前缀 + 序号，避免全局序号耗尽）。**建议 (a)**：定长编码不是任何文档的要求，而「写满即拒绝新建」在生产上是**不可接受的**（一个租户达到 100 万需求就彻底不能用了，且没有自助恢复路径）。② 无论选哪个，用例 81 都必须在**编码阶段前**从「调查型测试」改为**正式断言**（`09-test-plan.md` D140 已要求） |
| `09-test-plan.md:475`（用例 243） | 错误响应的 `data` 是否为 `null` | **是（当前成立）** | `S-RES:136` 第 3 个构造参数写死 `null` | 见 R7。**该断言可从「需查证」转为「正式断言」**；但若采纳 R7 的建议 ④（改用独立读接口），需同步改写 |

---

## 5. Schema 归属（决策 D43）：`project` schema【**判断成立**】

| 项 | 内容 |
|---|---|
| **M07 的判断** | `03-database-design.md:1101`（D43）：**Schema 归属 = `project`**，理由是「§36 示例 + `V1` 注释明确覆盖 M06–M09 + 无需改已应用迁移 + `requirement` schema 根本不存在」。该行同时把它标为**阻塞项，需裁决** |
| **查证来源** | `S-SQL`、`S-V600` |
| **结论** | **判断成立，四条理由全部核实通过。** 且**不需要新增 `CREATE SCHEMA` 迁移**，M06 的既有迁移已经在用 `project` schema |
| **依据** | ① `S-SQL:11-12`：`CREATE SCHEMA IF NOT EXISTS project;` + `COMMENT ON SCHEMA project IS '项目、需求、任务、缺陷、测试用例（M06-M09）';` —— **注释逐字覆盖了「需求」（M07）**，这是**最直接的依据**；② `S-SQL` 全文（30 行）**没有 `requirement` schema** —— M07 文档「`requirement` schema 根本不存在」的判断**成立**；③ `S-SQL:4-6` 的说明：「§36 明确『是否最终物理拆 Schema，由实际迁移成本决定；逻辑模块边界必须先建立』」—— 支持「先按逻辑分区落位」；④ `S-V600:22` `CREATE TABLE project.project (...)`、`:109` `CREATE TABLE project.project_member (...)`、`:75` / `:79` / `:83` / `:128` / `:156` / `:160` 均为 `project.` 前缀 —— **M06 已交付的迁移确实落在 `project` schema**；⑤ 因此 M07 建 `project.requirement` 等表**与 M06 同 schema、同迁移目录约定**（`backend/modules/Nexora_Project/src/main/resources/db/migration/project/` 的版本号从 `V600` 起，M07 应续用 `project` 目录并取 `V603+`） |
| **对 M07 的影响** | **D43 的「阻塞项」标记可以降级**：它不是「需要评审裁决的开放问题」，而是**已有明确依据的判断**。建议把该行改为「**已查证：`project` schema（依据 `V1__init_schemas.sql:11-12` 的 schema 注释覆盖 M06–M09 + M06 迁移已落位 `project.` 前缀）**」 |
| **若项目未规定则给建议** | **一处仍需注意**：M07 与 M06 **同 schema** 意味着**数据库层面没有隔离**——M07 的 SQL 可以（技术上）直接 JOIN `project.project`。`03-database-design.md:31` 已把 D43 记为阻塞项，M07 §4.2 的模块边界规则禁止跨模块读表。**建议**：在同 schema 这一事实旁**显式写一句**「同 schema **不**构成跨模块读表的许可；模块边界由代码层（只依赖 `api` 包）与评审保证，不由 schema 保证」——否则「反正都在 `project` schema 里」会成为一次越界的借口 |

---

## 6. ⚠️ 设计文档基于**错误前提**的条目（**优先处理**）

> 本节是本次查证**最值得优先报告**的部分。
> 判定标准：设计文档把某件事**当作已知事实**写进了推理链，而该事实**不成立**。
> 四条中，**E1 影响一处已写下的结构假设**，E2/E3/E4 影响决策的理由表述或接口形状。

### E1 —— P7：`01-module-design.md:301` 的「与 Plane 的 Epic/Issue 两级一致」**不成立**

| 项 | 内容 |
|---|---|
| **位置** | `01-module-design.md:301`（原文）：「3 层已经能表达『方向 → 需求 → 执行项』\| 与 Plane 的 Epic/Issue 两级 + 子 Issue 一致（`08-reference-projects.md` §3.3）」 |
| **文档的表述** | 把「3 层」与「Plane 的 Epic/Issue 两级 + 子 Issue」对齐，暗示**Plane 有 Epic 实体、且是两级结构** |
| **实际事实（一手来源）** | **Plane 没有独立 Epic 实体。**「Epic」只是工作区级可配置 `IssueType` 上的布尔标记 `is_epic`；工作项层级**只有一条机制**：`Issue.parent` 自引用外键，**无层级数语义**。来源：`P-TREE`（31 个模型文件无 `epic.py`）、`P-ISSUE`（17 个模型类无 `Epic`；`parent` 自引用）、`P-ITYPE`（`is_epic = BooleanField(default=False)`） |
| **后果** | ① **该引用是错的**，不能作为「3 层」的理由；② 更危险的后果（`08-reference-projects.md` §3.3 已预判）：「如果理由是『Plane 也是 3 层』，而 Plane 实际上是**无限层**，那么将来评审者会认为『放开到 4 层是偏离参考项目』——**理由是错的，决策就会被误锁死**」。核对结果正是这一情形：Plane 的 `parent` **无深度限制**（见 §2.3 P8），即**无限层** |
| **建议处理** | 按 `08-reference-projects.md` §3.3 第二行（「Plane **无** Epic」分支）执行，两处改动：<br>① **改 `01-module-design.md:301` 的措辞**为：「**与 Plane 的『工作项可自引用成树』这一机制一致；本项目把它收紧为 3 层——3 层是本项目的主动收缩，不是跟随 Plane**」；<br>② **把「3 层」的理由从「与 Plane 一致」改为「本项目的主动收缩」**——`08-reference-projects.md` §3.3 已给出三条**不依赖 Plane** 的真实理由（无限层的树会被当任务列表用 / 移动时子树更新代价 / 3 层表达力已够），直接采用。<br>**决策本身不变**（D115 的「3 层 + 物化路径 + `depth`」成立）——`08-reference-projects.md:402`（D115）已自行标注「~~`01-module-design.md:301` 的『与 Plane 一致』表述待 P7 核对后改写~~ **已标记为待改写**」，现在**可以执行该改写了** |
| **同类先例** | 这正是 M06 的 **E6** 同类错误（`04-api-contract.md` D59 把「主动收缩」错写为「与 Plane 一致」）。M06 的 P5 也证明过「公开资料称」会出错——**本次是同一类问题的第二次出现**，说明「凡引用参考项目，都要能被『如果参考项目其实不是这样』这个问题检验」（`08-reference-projects.md` §3.3 的方法论）是有效的，应继续执行 |

### E2 —— M07 引用了 M02 **不存在**的员工状态取值与字段名

| 项 | 内容 |
|---|---|
| **位置** | ① `02-domain-model.md:518`：「需求的 `createdByEmployeeId` 对应的员工**已离职**（M02 `EmployeeSnapshot.status = INACTIVE`）」<br>② `02-domain-model.md:534`：「『创建者已离职』是可查证的（M02 的 `EmployeeSnapshot.status`）」<br>③ `05-permission-matrix.md:583`：「例外条件的验证 \| **必须查 M02**（`EmployeeSnapshot.status = INACTIVE`）」<br>④ `09-test-plan.md:159`（用例 35）：「创建者的员工档案已离职（`EmployeeSnapshot.resigned = true`）+ `confirmed = true` + `asGovernor` → 允许」 |
| **文档的表述** | 用 `status = INACTIVE` 与 `resigned = true` 判定「员工已离职」 |
| **实际事实（一手来源）** | ① `S-EMPS:23-34`：`public enum EmployeeStatus { PENDING, ACTIVE, RESIGNED, DISABLED }` —— **没有 `INACTIVE`**；`:16-17` 的 Javadoc 明确「`RESIGNED` 是**终态**」；② `S-EMP:38-53`：`EmployeeSnapshot` 的字段是 `id, tenantId, organizationId, userId, employeeNo, name, email, phone, positionId, **status**, **active**, hiredAt, **resignedAt**, primaryDepartmentId, primaryDepartmentPath` —— **没有 `resigned` 字段**；③ `S-EMP:30-31` 的 Javadoc：`@param status 员工状态`、`@param active 当前是否在职（状态为 ACTIVE）` |
| **后果** | ① **四眼原则的例外通道（用例 35/38）若照文档实现，会编译失败或判定恒为 false**——`EmployeeSnapshot.resigned` 在 Java 里不存在（编译期即失败），`status == "INACTIVE"` 则**永远为 false**（该取值不存在），导致「创建者已离职」这一例外条件**永远不会触发**，需求被永久卡在评审环节且**没有任何错误提示**；② 这是**静默的**：`status` 是 `String` 类型（不是枚举），写错字符串**不会编译失败**——`"INACTIVE"` 与 `"RESIGNED"` 在类型上等价 |
| **建议处理** | 把四处判定条件统一改为 **`EmployeeSnapshot.status == "RESIGNED"`**（或语义更直接的 **`!EmployeeSnapshot.active`**）：<br>① `02-domain-model.md:518` / `:534`、`05-permission-matrix.md:583`：`status = INACTIVE` → **`status = RESIGNED`**；<br>② `09-test-plan.md:159`：`EmployeeSnapshot.resigned = true` → **`status = RESIGNED`**（或 `active = false`）；<br>③ **建议在 `02-domain-model.md` 的例外条件旁列出 M02 的完整状态枚举**（`PENDING` / `ACTIVE` / `RESIGNED` / `DISABLED`）并注明「**无 `INACTIVE`**」，避免后来者再写错；<br>④ **建议用例 35/38 增加一条「取值来自 M02 的 `EmployeeStatus` 枚举」的断言说明**——由于 `status` 是 `String` 而非枚举（`S-EMP:48` `String status`），这类拼写错误**只能靠测试或文档发现**，不能靠编译器 |
| **顺带（R5 的结论）** | `findEmployee` **确实返回离职状态**（`EmployeeSnapshot` 含 `status` 与 `active`），因此 `09-test-plan.md` Q4 的答案是「**是**」——**用例 35/38 是可实现的**，只需把条件写对 |

### E3 —— `08-reference-projects.md:334` 声称「M06 有项目改归属的能力」**不成立**

| 项 | 内容 |
|---|---|
| **位置** | `08-reference-projects.md:334`（§3.5 第 1 条的「代价」列）：「若需求也存一份 `organization_id`，就必须保证它与项目的 `organization_id` 始终一致——而项目是可以**改归属**的（**M06 有该能力**），届时两份数据会不一致，且**不报错**」 |
| **文档的表述** | 把「项目可改归属」当作**已存在的 M06 能力**，作为「不存冗余列」的主要论据之一 |
| **实际事实（一手来源）** | **M06 没有改归属能力。** ① `S-PCTL` 的端点全集为 `GET /projects`、`GET /projects/my`、`GET /projects/{id}`、`POST /projects`、`PATCH /projects/{id}`、`POST /projects/{id}/transfer-lead`、`POST /projects/{id}/archive`、`POST /projects/{id}/unarchive` —— **无改归属端点**；② `S-PJ` 中 `organizationId` 只在**构造/重建**路径出现（`:90-94` 校验、`:135-147` / `:180` / `:201` / `:224` 重建），**无任何变更方法**；③ `S-PCS:132-160` 只在**创建**时读取 `organizationId`；④ `S-PUE` 的 `changedFields`（`S-PCS:225-255` 只会加 `name` / `description` / `startDate` / `targetDate` / `leadEmployeeId`）**从不包含 `organizationId`** |
| **后果** | ① 论据是**假的**——「两份数据会不一致」的风险**当前不存在**（因为归属不可变）；② 但**结论（选 A：不存 `organization_id`）依然正确**，只是**理由要换**；③ 更值得注意：`01-module-design.md:903` 的需查证项（「M06 的 `ProjectUpdatedEvent` 是否携带 `organizationId` 的变化」）**现在有答案了——不携带**。这意味着**B 方案的快照刷新机制没有触发源**（`01-module-design.md:900` 的方案 B 缺点①「必须靠事件刷新（项目换企业 → M06 发事件 → M07 更新）」**在 M06 现状下无法实现**） |
| **建议处理** | ① **改 `08-reference-projects.md:334`**：把「而项目是可以改归属的（M06 有该能力）」改为「**项目归属创建后不可变**（M06 现状：`ProjectController` 无改归属端点、`ProjectUpdatedEvent.changedFields` 不含 `organizationId`）——因此两份数据不一致的风险**当前不存在**；但一旦 M06 开放改归属，风险立即出现，这才是『不存冗余列』的真实理由」；<br>② **改 `01-module-design.md` §5.1 的方案 B 缺点**：补一条「**M06 当前无『改归属』能力，也无对应事件**（一手核对 2026-09-21）→ 选 B 需**先扩展 M06**（新增改归属命令 + 在 `ProjectUpdatedEvent.changedFields` 中登记该字段），成本高于本稿估计」；<br>③ `01-module-design.md:903` 的需查证标注 → **改为已查证**（答案：不携带）；<br>④ **D17 的结论不变**（选 A），理由从「M06 会改归属」改为「单一真相 + 归属本就不可变」 |
| **性质说明** | 这条与 E1 不同：E1 使**决策的理由**失效，E3 使**论据**失效但**结论仍成立**。二者都属「理由写错比结论写错更危险」——因为理由错了会让后续评审者在错误的前提下做新决策（例如「既然 M06 能改归属，那我们也应该支持需求改归属」） |

### E4 —— `Result.failure` **不支持**携带 `data`，D68 的接口形状无法实现

| 项 | 内容 |
|---|---|
| **位置** | ① `04-api-contract.md:1508`（D68）：「错误响应是否带 `data` \| **带**（`REQUIREMENT_CHILDREN_NOT_DONE` 返回未完成的子需求列表）——**需查证 Core 的 `Result.failure` 是否支持**」；② `04-api-contract.md:799`；③ `04-api-contract.md:1521`（Q1）；④ `09-test-plan.md:764`（Q1）与 `:475`（用例 243 断言 `data` 为 `null`——**与 D68 矛盾**） |
| **文档的表述** | D68 决定「**带** `data`」，并把它标为需查证；同时用例 243 断言 `data` 为 `null` |
| **实际事实（一手来源）** | `S-RES:133-137`：`failure(NexoraError, String)` 的第 3 个构造参数（`data`）**硬编码为 `null`**；类中**没有**带 `data` 的 `failure` 重载（另一个重载 `:146-148` 委托给它）。另：`S-RES:124-127` 的 Javadoc 明确「失败响应**不带降级记录**」，`:59` `@param data 业务数据，可为 null`（但 `failure` 从不传入） |
| **后果** | ① D68 的「带 `data`」**当前无法实现**；② **文档内部矛盾**：D68 说「带」，用例 243 断言「为 `null`」——两者只能有一个成立；③ 若不处理，编码时会发现「想做 D68 但做不到」，可能被迫临时改用 `Result.success` 包装（**语义滥用**，`04-api-contract.md:1521` 已自我警示） |
| **建议处理** | 四条出路见 **R7** 的「若项目未规定则给建议」：**建议选 ④（把「未完成子需求列表」改为一次独立的读接口）**——不动 Core、不滥用语义、前端仍能拿到结构化列表。相应地：<br>① **改 D68** 的结论为「**不带** `data`；未完成子需求列表由独立接口 `GET /api/v1/requirements/{id}/unfinished-children` 提供」；<br>② **用例 243 的断言保持「`data` 为 `null`」**，并从「需查证」转为**正式断言**（现在有依据了）；<br>③ 若评审坚持要 `failure` 带 `data`，则应作为**平台级契约变更**（Core 的 `Result`）统一登记——**不要 M07 单独要求**，因为 M05/M06 很可能有同样需求（`S-RES` 是 Core 的共享类型） |

### 6.5 错误前提清单（汇总，供快速扫读）

| 编号 | 位置 | 错误的前提 | 事实 | 决策是否受影响 |
|---|---|---|---|---|
| **E1** | `01-module-design.md:301` | Plane 有 Epic/Issue 两级结构 | Plane **无独立 Epic 实体**；只有 `Issue.parent` 自引用 + `IssueType.is_epic` 标记；`parent` **无深度限制** | **决策不变**（D115 的 3 层成立），**理由与措辞必须改** |
| **E2** | `02-domain-model.md:518`、`:534`；`05-permission-matrix.md:583`；`09-test-plan.md:159` | `EmployeeSnapshot.status = INACTIVE`；`EmployeeSnapshot.resigned` 字段 | 枚举只有 `PENDING/ACTIVE/RESIGNED/DISABLED`；**无 `resigned` 字段**（有 `resignedAt` 与 `active`） | **用例 35/38 可实现**，但**条件写法必须改**（否则静默失效） |
| **E3** | `08-reference-projects.md:334` | M06 有「项目改归属」能力 | `ProjectController` **无该端点**；`Project` 无变更方法；`ProjectUpdatedEvent.changedFields` **不含 `organizationId`** | **决策不变**（D17 选 A 仍成立），**论据必须换**；且 B 方案的可行性需重新评估 |
| **E4** | `04-api-contract.md:1508`（D68） | 错误响应可带 `data`（待查证） | `Result.failure` **硬编码 `data = null`**，无带 `data` 的重载 | **接口形状受影响**：D68 需改为「不带 `data`」+ 独立读接口；用例 243 的断言可转正式 |

---

## 7. 「无法核对」清单（**不编造**）

> 按任务约束：**查不到就写「无法核对」，不用二手资料充当结论**。

| # | 事项 | 为什么无法核对 | 已尝试的路径 | 对 M07 的影响 |
|---|---|---|---|---|
| **1** | Plane `IssueType` 的**默认种子数据**是否含 Epic | `db/migrations/` 有 84+ 个文件（目录清单本身在 `0084` 处被截断），**未穷举**；`db/models/` 与 `workspace.py` 中未见种子逻辑；GitHub 代码搜索 API 需鉴权 | `P-ITYPE`、`P-TREE`、`db/models/workspace.py`、`db/migrations/` 目录清单 | **无**（M07 的决策不依赖它）。见 §2.2 |
| **2** | Plane 是否在**其它位置**（`utils/` / `bgtasks/` / `app/views/issue/`）做 parent 的深度或环校验 | 上述三层已核对（模型 / api 序列化器 / app 序列化器 / api 视图），**未穷举全仓**；`api/views/issue.py` 的抓取内容在末尾被截断 | `P-ISSUE`、`P-SER-API`、`P-SER-APP`、`P-VIEW-API` | **低**（P8 的结论「主动收缩 / 主动加固」不依赖「Plane 绝对没有」）。**建议编码前用 `grep -rn "ancestor\|depth" apps/api/plane/` 全仓确认一次** |
| **3** | M06 的 `RouteRegistrationTest` **具体内容** | 只核对了「文件存在 + 三模块同构」，**未逐行阅读** | 文件路径与文件名核对 | **低**（编码时照抄 M06 那份即可）。见 R12.11 |
| **4** | M06 的 `highRisk = true` 调用对应的**动作名** | 只统计了参数值为 `true` 的出现次数（6 处），**未逐条抄录动作名** | `grep -A8 "CommandSupport.audit"` 于 M06 的 `application` 包 | **低**（用例 299 应以 M07 自己的调用点为准）。见 R12.10 |
| **5** | M19（Storage）的**附件上传流程** | `docs/modules/` 下**没有 M19 设计文档**；实施文档只登记了模块与选型（`M19 \| Storage \| P2 \| Bucket、Object、上传下载 \| S3/MinIO`），**未规定直传 / 中转** | `docs/modules/` 目录清单；实施文档全文搜索「上传 / 直传 / presign / 签名」 | **中**（M07 §4.2 的 `upload_status` 状态机与 `storage_key` 的生成方依赖它）。见 §4.1 Q3 |
| **6** | M06 是否在**前端**有需求正文的渲染实现（供 M07 参考 Markdown 方案） | 本次**未核对** M06 的正文渲染（`07-ui-pages.md` 的正文渲染部分） | 未尝试（超出本次查证范围） | **低**（R12.6 已给出「先纯文本 + `textContent`」的零依赖建议） |
| **7** | Plane 前端的项目内导航形态（顶部 Tab vs 侧边菜单，即 M06 的 **P6**） | **未核对 `apps/web`**（与 M06 的 P6 同一结论）。M06 已给出**一手间接证据**（`Project.get_default_preferences()` 的 `{"navigation": {"default_tab": "work_items", "hide_in_more_menu": []}}`），但**未证实** | 未尝试（M07 不核对前端） | **无**（M07 `07-ui-pages.md` D106 的理由与 Plane 无关，M06 已说明） |

---

## 8. 「项目未规定」项的建议汇总

> 按任务要求区分「项目规定」/「官方文档」/「业界建议」。
> **本节全部为「项目未规定」→ 建议**，且每条都标注了建议的**性质**。

| # | 事项 | 项目规定情况 | 建议 | 建议的性质 |
|---|---|---|---|---|
| **A1** | `JsonbStringTypeHandler` 的归属（`03-database-design.md` Q1） | **未规定**（Core 无此类；M04/M06 各有一份） | 推动**上提到 Core**（`com.nexora.core.persistence`）并删除 M04/M06 的副本——先例：`ModuleGuardInterceptor` 上提后副本已删除（`S-MGI:26-28` 的类注释） | 项目内一致性要求（`AGENTS.md`「同一逻辑只能有一个可信实现」） |
| **A2** | 附件上传流程（`03-database-design.md` Q3 / `04-api-contract.md` Q5） | **未规定**（M19 设计文档不存在） | 把 `upload_status` 状态机的「前端直传」前提**显式标注为假设**；把「直传 vs 中转」登记为**待 M19 裁决的接口需求**；**不要**把 `storage_key` 由前端生成写成既定事实 | 风险登记（不是设计建议） |
| **A3** | 需求编码的位数上限与溢出行为（用例 81） | **未规定** | 选 **(a) 扩展位数**（`REQ-1000000` 合法）；理由：定长不是任何文档的要求，而「写满即拒绝新建」在生产上不可接受且无自助恢复路径 | 业界实践（可扩展标识符优于定长耗尽） |
| **A4** | 错误响应携带结构化数据（D68 / `Result.failure`） | **未规定**（Core 的 `Result` 只有两个 `failure` 重载） | 改为**独立读接口**（`GET .../unfinished-children`），不动 Core、不滥用 `success` 语义 | 架构边界（避免 M07 单独改平台共享类型） |
| **A5** | 前端跨模块复用规则（`DegradationNotice` 等） | **未规定**（`AGENTS.md` 只规定后端模块边界，**前端无对应规则**） | 确立前端约定：**复用无业务语义的展示组件**允许；**复用带业务映射的函数**不允许（各模块自写） | 架构约定（与后端「只通过 Public API 通信」同精神） |
| **A6** | 409 并发冲突的前端呈现（`07-ui-pages.md` Q3） | **未规定**（M06 未特殊处理，按 `destructive` 渲染） | 提为**平台级前端约定**（409 走中性提示 + 「刷新后重试」），M06/M07 同时改；若短期不可行，M07 单独偏离并**显式记录这是有意的不一致** | 一致性优先（`AGENTS.md`「同一规则只能有一个可信实现」）+ 用户体验 |
| **A7** | 需求正文的 Markdown 渲染方案（`07-ui-pages.md` Q6） | **未规定**（前端无任何 Markdown / 净化库） | 先选**纯文本 + `textContent` 转义**（零依赖、零 XSS 面）；确有富文本需求时再引入渲染库**并同时引入净化** | 安全优先（AGENTS.md「默认不信任外部输入，必须做校验、限制与转义」） |
| **A8** | 哪些动作算「高危」审计（`09-test-plan.md` Q6） | **未规定** | M07 在文档中**显式列出高危动作名清单**，用例 299 断言「调用点集合 == 文档列出的集合」（而非断言数字） | 可执行护栏（数字会漂移，集合不会） |
| **A9** | `IamPermissionCatalogTest` 第四个测试的覆盖范围（`05-permission-matrix.md` Q3） | **未规定** | 把断言从「`noneMatch(startsWith("system:"))`」改为「**企业级角色只持有 `organization:*`**」——与 `ORG_LEVEL_CROSS` 同源，**新增模块时自动覆盖** | 测试设计（白名单优于黑名单枚举） |
| **A10** | 目标租户规模（`03-database-design.md` §10） | **未规定**（实施文档无任何规模指标） | 容量估算段落**标注为假设**；估算参数提为**可运行时调整的配置项**；把「目标租户规模」上提 M00 作为平台级缺失登记 | 平台级缺失登记 + `AGENTS.md`「配置项默认应设计为可运行时调整」 |
| **A11** | 监听器线程模型与租户上下文传递（M06 Q5 已提出） | **未规定** | 把「跨模块事件订阅**不得依赖 ThreadLocal 上下文**」写成**平台级约定**（`CommandSupport.audit` 只取 ThreadLocal，不提供显式 `tenantId`——`S-CS:94-101`） | 平台级约定（M06 已提出，M07 沿用） |
| **A12** | 同 schema 是否构成跨模块读表的许可 | **未规定**（`V1` 的注释说明「逻辑模块边界必须先建立」） | 在 D43 旁显式写「**同 schema 不构成跨模块读表的许可**；模块边界由代码层（只依赖 `api` 包）与评审保证」 | 架构边界（防止「反正都在 `project` schema 里」成为越界借口） |

---

## 9. 回写记录（改了哪些「需查证」标注处）

> **只改标注处，不改正文**。以下为本次对 `docs/modules/Nexora_Requirement/` 的改动清单。

| 文件 | 位置 | 改动 |
|---|---|---|
| `01-module-design.md` | `:301`（§4.2.1 层级表的理由列） | 按 **E1** 改写措辞（「与 Plane 一致」→「本项目的主动收缩」） |
| `01-module-design.md` | `:903`（§5.1 方案 B 的需查证标注） | 标注结论：`ProjectUpdatedEvent` **不携带** `organizationId`（**E3**） |
| `01-module-design.md` | `:1215` / `:1199`（§12 硬前置表） | 标注 `ProjectVisibilityFacade` **已交付**（提交 `07d3404`）（**R1**） |
| `02-domain-model.md` | `:518` / `:534` | `status = INACTIVE` → `status = RESIGNED`，并注明 M02 的完整状态枚举（**E2**） |
| `03-database-design.md` | `:1101`（D43） | 标注**已查证**：`project` schema（依据 `V1__init_schemas.sql:11-12`）（**§5**） |
| `03-database-design.md` | `:1125` / `:1127` / `:1128`（§12 Q1 / Q3 / Q4） | 标注结论（Q1 未上提 Core；Q3 项目未规定；Q4 项目未规定）（**§4.1**） |
| `04-api-contract.md` | `:799` / `:1508`（D68）/ `:1517`（§15 Q1） | 标注结论：`failure` **不支持** `data`（**E4**） |
| `04-api-contract.md` | `:1522` / `:1523` / `:1524` / `:1525`（§15 Q2–Q5） | 标注结论（Q2 已查实；Q3 不支持；Q4 已交付；Q5 项目未规定） |
| `05-permission-matrix.md` | `:583` | `status = INACTIVE` → `status = RESIGNED`（**E2**） |
| `05-permission-matrix.md` | `:1135`–`:1139`（§14 Q1–Q5） | 标注结论 |
| `06-event-contract.md` | `:654`–`:658`（§10 Q1–Q5） | 标注结论 |
| `07-ui-pages.md` | `:293` / `:616-620` / `:674` / `:881` / `:894`–`:900`（§10 Q1–Q7） | 标注结论（Q1 是但状态在页面；Q2 props 形状不同；Q3 未特殊处理；**Q4 已修复**） |
| `07-ui-pages.md` | `:897` / `:902-912`（D103 阻塞项段） | 标注**已修复**（提交 `599ab1c`）（**R2**） |
| `08-reference-projects.md` | `:206`–`:210`（§3.2 的 P7–P11 表） | 填入结论与一手来源（**§2**） |
| `08-reference-projects.md` | `:185`–`:189`（§3.1 的 IssueType / IssueComment / IssueAttachment 行） | 按 P7 / P10 / P11 修正措辞（**§2.1 / §2.5 / §2.6**） |
| `08-reference-projects.md` | `:239`–`:248`（§3.3 P7 的两种可能） | 标注**已确定为「Plane 无 Epic」分支**，执行对应改写（**E1**） |
| `08-reference-projects.md` | `:334`（§3.5 第 1 条的代价列） | 按 **E3** 改写（M06 无改归属能力） |
| `09-test-plan.md` | `:159`（用例 35） | `EmployeeSnapshot.resigned = true` → `status = RESIGNED`（**E2**） |
| `09-test-plan.md` | `:475`（用例 243） | 标注：断言**当前成立**，可转为正式断言（**E4**） |
| `09-test-plan.md` | `:764`–`:770`（§10 Q1–Q7） | 标注结论 |
| `docs/PROGRESS.md` | 文末 | **追加一行**（见 §9.2） |

### 9.1 未改动的文档

- `02-domain-model.md` 除 `:518` / `:534` 的字段名外**未改**（该文档没有「需查证」章节，只有这两处错误引用）。
- 所有文档的**正文、决策表、状态机、表结构**均未改动——本次只处理标注与错误事实引用。

### 9.2 `docs/PROGRESS.md` 追加行

见该文件文末本次追加的一行（格式与既有行一致）。

---

## 10. 复现与维护

### 10.1 如何复现本次结论

```bash
# 1) Plane 一手源码（本次核对版本：preview @ 02c19e1341d93141e8ad7b3278298adce208bafc）
curl -s https://raw.githubusercontent.com/makeplane/plane/preview/apps/api/plane/db/models/issue.py
curl -s https://raw.githubusercontent.com/makeplane/plane/preview/apps/api/plane/db/models/issue_type.py
curl -s https://raw.githubusercontent.com/makeplane/plane/preview/apps/api/plane/db/models/state.py
curl -s https://raw.githubusercontent.com/makeplane/plane/preview/apps/api/plane/db/models/asset.py
curl -s https://raw.githubusercontent.com/makeplane/plane/preview/apps/api/plane/api/serializers/issue.py

# 2) 仓库内事实
grep -n "CREATE SCHEMA\|COMMENT ON SCHEMA" backend/Nexora_App/src/main/resources/db/migration/V1__init_schemas.sql
sed -n '38,54p' backend/modules/Nexora_Organization/src/main/java/com/nexora/organization/api/EmployeeSnapshot.java
cat backend/modules/Nexora_Organization/src/main/java/com/nexora/organization/domain/model/EmployeeStatus.java
sed -n '130,150p' backend/Nexora_Core/src/main/java/com/nexora/core/common/response/Result.java
sed -n '75,86p' backend/Nexora_Core/src/main/java/com/nexora/core/module/ModuleGuardInterceptor.java
grep -n "Mapping" backend/modules/Nexora_Project/src/main/java/com/nexora/project/adapter/input/web/ProjectController.java
grep -rn "changedFields.add" backend/modules/Nexora_Project/src/main/java/com/nexora/project/application/ProjectCommandService.java

# 3) 两个已修复的阻塞项
git show --stat 07d3404   # ProjectVisibilityFacade
git show --stat 599ab1c   # 子路由可贡献（D103）
```

### 10.2 后续维护

- **Plane 侧**：本次核对的是 `preview` 分支的**移动 HEAD**。`08-reference-projects.md:164` 已提醒「Plane 的默认分支与目录结构会变，建议后续核对时以 **tag/commit 固定版本**」——**本次已固定 commit `02c19e1`**，后续核对应在此基础上 diff。
- **M06 侧**：`ProjectVisibilityFacade` 的**文档契约尚未补**（见 R1 的遗留项）；`DegradationNotice` 的注释引用了不存在的 `describeDegradations`（见 R12.4）。这两条应作为 **M06 的待办**继续跟踪。
- **本次遗留的「无法核对」项**：§7 的 7 条。其中 **第 2 条（Plane 是否在其它位置做环校验）** 与 **第 5 条（M19 附件上传流程）** 建议在**编码前**用一次全仓搜索确认。
