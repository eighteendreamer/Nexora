# Nexora_Resource　M11　测试计划

> 承接前九份。依据：§49（测试策略）/ §50（CI 质量门禁）/ §52（DoD）/ §51。
> ⚠️ **本模块的测试重心与 M09/M10 不同** —— 见 §一。

---

## 一、⚠️ 本模块的测试重心：**解析器**

| 模块 | 测试重心 | 为什么 |
|---|---|---|
| M09 TestCase | 状态机（4 态 × 4 态全枚举） | 「同一条规则只能有一个实现」的典型 |
| M10 Server | 命令策略（§58 九条逐条） | 同上 |
| **M11 Resource** | ⚠️ **解析器**（外部命令的输出格式） | **它面对的是「会变的外部格式」** |

**为什么解析器是本模块最危险的代码**：

| # | 风险 | 后果 |
|---|---|---|
| 1 | **输出格式随版本变化** | `docker ps` 的列、`free` 的列名（M10 已记录）都变过 |
| 2 | **解析失败通常是「0 条」而不是异常** | 用户看到「这台机器上什么都没有」，而**实际是有** |
| 3 | **格式合法但语义不同** | 例如 `Ports` 里 `2222->22`（宿主端口 ≠ 容器端口）—— 只存一个就是**错的** |

> **判据**：**面对外部格式的解析器，必须用「真实样本」逐条断言，
> 而不是用「我构造的样本」。** 本稿 §二 的样本**全部来自本机实测**（Docker 29.3.1）。

---

## 二、⚠️ 真实样本（**本机实测，2026-10-03**）

**这些样本是测试夹具的**权威来源** —— 不允许用「看起来对」的编造样本。**

### 2.1 `docker ps` 的制表符行（**含末尾空字段**）

**命令**：

```bash
docker ps --no-trunc --format \
  '{{.ID}}\t{{.Names}}\t{{.Image}}\t{{.State}}\t{{.Ports}}\t{{.Label "com.docker.compose.project"}}\t{{.Label "com.docker.compose.service"}}\t{{.Label "com.docker.compose.project.working_dir"}}'
```

**真实输出**（本机，**已截断 Ports 字段**）：

```
e09812135a097e18c1272b9d41b3cd2e836f7aab11698e5c211b64b0dc36bd6d\tbigdata-major\teighteenyear/bigdata-pytorch:2.6.1\trunning\t0.0.0.0:2181-2182->2181-2182/tcp, …\t\t\t
```

**⚠️ 三条必须逐条断言的**：

| # | 断言 | 为什么 |
|---|---|---|
| 1 | **字段数 = 8，制表符 = 7** | ⚠️ 本稿的 `01-module-design` **初稿在这里数错过**（写成「8 制表符 → 9 字段」） |
| 2 | **行尾以制表符结束**（最后 3 个字段为空） | 因为本机容器**没有 Compose 标签** |
| 3 | **`split("\t")` 得到 5 个元素，`split("\t", -1)` 得到 8 个** | ⚠️ Java 的 `split` **默认删掉末尾空串** → 用不带 limit 的版本会 **`ArrayIndexOutOfBoundsException`** |

### 2.2 `{{.Ports}}` 的**三条文法**（**本机实测**）

```
0.0.0.0:2181-2182->2181-2182/tcp, [::]:2181-2182->2181-2182/tcp, 0.0.0.0:3306->3306/tcp, [::]:3306->3306/tcp, …, 0.0.0.0:2222->22/tcp
```

| 形式 | 真实样本 | 核实程度 |
|---|---|---|
| ① **宿主端口 ≠ 容器端口** | `0.0.0.0:2222->22/tcp` | ✅ **本机复现** |
| ② **端口范围** | `0.0.0.0:2181-2182->2181-2182/tcp` | ✅ **本机复现** |
| ③ **IPv6** | `[::]:3306->3306/tcp` | ✅ **本机复现** |
| ④ **仅暴露、未发布** | `443/tcp`（**没有 `->`**） | ⚠️ **文档确认，本机未复现**（用户容器都是 exited，`Ports` 列为空） |

> ⚠️ **④ 必须单独写一条用例**：若解析器假设「每个条目都有 `->`」，
> 遇到 `443/tcp` 会**抛异常或产出错误结果** —— 而它是 `Dockerfile` 里 `EXPOSE 443` 未配 `-p` 的**最常见形态**。
> ⚠️ **本机无法复现它**（复现要在用户环境里起容器）—— **因此这条用例的样本是「按文档构造的」，
> 必须在注释里写明它与其它三条的**不同来源**。

### 2.3 `docker compose ls -a --format json`（**本机实测，3 个真实项目**）

```json
[{"Name":"dify","Status":"exited(14)","ConfigFiles":"G:\\…\\docker-compose.yaml,G:\\…\\docker-compose.external.yaml,G:\\…\\docker-compose.override.yaml"}]
```

| # | 断言 | 为什么 |
|---|---|---|
| 1 | `ConfigFiles` **是逗号拼接的串** → 必须按「已知文件数」或**保留原串再拆分**，且**路径可含逗号** | 与 `Labels` 同一个坑 |
| 2 | `Status` 是 `exited(14)` 这种**带退出码的串** | 不是枚举值 |
| 3 | **不带 `-a` 时返回 `[]`** | ⚠️ M11 必须用 `-a`（否则「机器上有 compose 项目」会被漏掉） |

### 2.4 `docker images --no-trunc --format '{{json .}}'`

```json
{"Containers":"1","CreatedAt":"2026-09-14 21:01:48 +0800 CST","CreatedSince":"2 weeks ago","Digest":"<none>","ID":"sha256:ac461f…","Repository":"grafana/grafana","SharedSize":"N/A","Size":"1.92GB","Tag":"latest","UniqueSize":"N/A"}
```

| # | 断言 | 为什么 |
|---|---|---|
| 1 | `ID` **带 `sha256:` 前缀** | 与 `docker ps` 的 `Image`（是**引用**不是 id）**不能混用** |
| 2 | `Size` 是 **`"1.92GB"`（人读串）**，且有 `SharedSize` / `UniqueSize` 三列 | ⚠️ 语义本身有歧义 → **原样存不解析**（`02-domain-model` §5.2） |
| 3 | `Digest` 是 `"<none>"`（**带尖括号**） | 不是空串 |

---

## 三、单元测试（用例 1–120）

### 3.1 解析器（**用例 1–50，本模块最重要的一组**）

| 用例 | 覆盖 |
|---|---|
| 1–10 | `ContainerParser`：**§2.1 的真实行**；字段数；末尾空字段；名字取第一个（逗号分隔）；`state` 的 7 个取值 |
| 11–20 | `PortParser`：**§2.2 的四种形式逐条**；④「仅暴露」**必须单独一条**；解析失败的单条被跳过但记 WARN；`protocol` 缺失默认 `tcp` |
| 21–28 | `ImageParser`：`sha256:` 前缀；`<none>` 标签；`Size` 原样 |
| 29–34 | `ComposeProjectParser`：**§2.3 的真实 JSON**；`ConfigFiles` 多文件；`Status` 的 `exited(N)` |
| 35–42 | `NginxConfigParser`：单个 `server` 块；**多个 `server_name`**；`listen` 多个；`_`（catch-all）；`*.example.com`；`# configuration file …` 注释行取 `configFile` |
| 43–46 | `VolumeParser` / `NetworkParser`：`{{json .}}` 形态 |
| 47–50 | `ProcessParser`：`ps` 的列；**`truncated` 标记** |

> ⚠️ **用例 11–20 的 ④ 与其它三条的来源不同**（本机未复现）——
> **必须在测试代码的注释里写明**，否则下一个人会以为它也被实测过。

### 3.2 值对象（用例 51–80）

| 用例 | 值对象 | 覆盖 |
|---|---|---|
| 51–58 | `ContainerId` | 64 位通过；**12 位被拒**（`--no-trunc` 忘了加）；大写被拒；非十六进制被拒 |
| 59–66 | `ContainerName` | 白名单通过；**含空格被拒**（`a b`）；**含 `$` / `;` / `` ` `` 被拒**；以 `-` 开头被拒；255 通过、256 被拒 |
| 67–70 | `NginxServerName` | ⚠️ **`*.example.com` 通过**（**不能误拒**）；`~^www\d+\.` 通过；`_` 通过；空被拒 |
| 71–74 | `ImageId` | 带 `sha256:` 通过；不带被拒 |
| 75–78 | `PortNumber` | 1 / 65535 通过；0 / 65536 被拒 |
| 79–80 | `Protocol` | `tcp`/`udp`/`sctp` 通过；其它被拒 |

> ⚠️ **用例 67–70 是「白名单的边界」**：
> `NginxServerName` **刻意不做白名单**（`02-domain-model` §2.1）——
> 用白名单会把 `*.example.com` **误拒**，而它是最常见的写法之一。

### 3.3 `ResourceResolvePolicy`（用例 81–100）

| 用例 | 覆盖 |
|---|---|
| 81–85 | **规则 1–5 逐条**（每条一个用例，断言 `suggestedProjectId` + `confidence`） |
| 86–90 | **规则的顺序**：构造一个同时命中规则 1 与规则 2 的输入 → 返回**先匹配的那条** |
| 91–95 | **规范化**（规则 3）：`a-b` 与 `ab` 相同；`A_B` 与 `ab` 相同；**规则 1/2 不做规范化**（精确匹配） |
| 96–98 | **`confidence = NONE` 时不产出建议**（返回空 Optional，而不是一条 `projectId = null` 的建议） |
| 99–100 | **`reason` 必须非空且可读**（断言它包含项目名） |

### 3.4 `DiscoveryDiffPolicy`（用例 101–115）

| 用例 | 覆盖 |
|---|---|
| 101–106 | **关键字段逐类**：容器的 `imageRef`/`state`/`composeService` 变了 → `CHANGED` |
| 107–110 | ⚠️ **`statusText` / `createdSince` 变了 → <u>不算</u> `CHANGED`**（它们每天都在变） |
| 111–113 | `ADDED` / `REMOVED` 的判定（按自然键） |
| 114–115 | **容器重建**（名字相同、id 不同）→ **一条 `REMOVED` + 一条 `ADDED`**（**不是 `CHANGED`**） |

> ⚠️ **用例 114–115 是本组最重要的一条**：
> `docker compose up --force-recreate` 会建**新 id** 的容器。
> 若用**名字**做自然键，它会变成「同一个容器没变」—— 而用户最关心的恰恰是**它被重建了**。

### 3.5 命令拼装与注入防护（用例 116–120）

| 用例 | 覆盖 |
|---|---|
| 116–118 | `ContainerName` 被校验后才拼进命令；**含空格的名字在拼装前就被拒**（不是转义） |
| 119 | `docker stop <name>` 的命令串正确 |
| 120 | **非 Compose 容器调 `rebuild` → 抛 `RESOURCE_NOT_COMPOSE_MANAGED`** |

---

## 四、集成测试（用例 121–180）

### 4.1 持久化（用例 121–150）

| 用例 | 覆盖 | **静默故障类别** |
|---|---|---|
| 121–126 | 6 类资源的 `insert` **回填主键**；`findByServerId` 能查到 | 数据写不进 |
| 127–130 | **复合外键拦跨租户**：租户 A 的资源**不能**指向租户 B 的服务器 | 跨租户隔离 |
| 131–134 | **`ck_resource_container_id_format`**：插 12 位的 `container_id` **被拒** | 约束误拦/失效 |
| 135–138 | **`uk_discovery_run_running`**：同租户同服务器插第二条 `RUNNING` **被拒** | 并发 |
| 139–142 | **`ck_resource_app_link_shape`**：`projectId = null` + `confirmed_at` 非空 **被拒**；<br>`projectId` 非空 + `confirmed_at = null` **也被拒**（**双向**） | 约束 |
| 143–146 | **`ck_run_command_skipped_shape`**：`SKIPPED` 带退出码 **被拒** | 约束 |
| 147–150 | **jsonb 往返**：`published_ports` / `config_files` / `server_names` 用 `?::jsonb = ?::jsonb` 比 | jsonb |

> ⚠️ **147–150 必须用「让数据库自己比」**（`SELECT ?::jsonb = ?::jsonb`）——
> 直接比字符串会被**键序与空白**打败（MEMORY §2.14）。

### 4.2 发现流程（用例 151–168）

| 用例 | 覆盖 |
|---|---|
| 151–155 | **`409`**：已有 `RUNNING` 轮次时再次触发 → 409 且 **`data` 带 `runId`** |
| 156–160 | **`PARTIAL`**：9 条里 1 条失败（模拟 `docker` 不存在，退出码 127）→ 状态是 `PARTIAL` 且 `failureKind = NOT_INSTALLED` |
| 161–164 | **`SKIPPED`**：第一条就失败 → 剩下 8 条是 `SKIPPED`（**不是 `FAILED`**）且 **`exitCode` 为 null** |
| 165–168 | **`UNPARSEABLE`**：命令成功（退出码 0）但输出有内容却解析不出 → `UNPARSEABLE`；而**输出为空**时是 `OK` + 0 条 |

> ⚠️ **165–168 是本组最重要的一条**：
> 「0 条资源」有两个原因（**真的没有** vs **格式不认识**），
> 而用户要做的事**完全不同**（一个是正常，一个是 Docker 升级后要改解析器）。

### 4.3 关联与操作（用例 169–180）

| 用例 | 覆盖 |
|---|---|
| 169–172 | **确认关联**写 `projectId` + `confirmedAt`；**下一次发现不覆盖它**<br>⚠️ 且断言「**发现流程根本不会碰 `project_id`**」—— 这是**结构性保障**（建议不落库，发现没有机会改它） |
| 173–175 | **取消关联** → `projectId` 与 `confirmedAt` **一起清空**（不变式 3 要求二者同生共死） |
| 176–177 | **乐观锁**：用过期的 `version` 确认 → 409 且 `data` 带最新版本 |
| 178–180 | **操作失败是 502**：命令退出码非 0 → 502 + `data.exitCode` |

---

## 五、架构测试（用例 181–190）

| 用例 | 断言 | 抓什么 |
|---|---|---|
| 181–183 | M11 **不 import** M10 的 `adapter/output/transport` | 违反模块边界 |
| 184–186 | M11 **不 import** 任何模块的 `domain` / `application` | 同上 |
| **187–188** | ~~只有 `infrastructure/ServerExecutionAdapter` 能 import M10 的 `api`~~ → **改为**：**只能依赖对方模块的 `api` 包**（不得依赖其 `domain` / `application` / `adapter` / `infrastructure`） | ⚠️ **原描述过严，已回写**（见下） |
| 189–190 | M11 的解析器**不 import** `JdbcTemplate` / `RestClient`（它们是纯函数） | 纯函数被污染 |

> ⚠️⚠️ **用例 187–188 的原描述与<u>全项目</u>的既有约定不符（2026-10-05 回写）**：
> 原文要求「**只有 `ServerExecutionAdapter` 能 import M10 的 `api`**」，
> 而实测**全项目有 18 个文件**在 `application` 层 import 别的模块的 `api` 包
> （`Nexora_Task` 5 / `Nexora_Requirement` 7 / `Nexora_Project` 5 / `Nexora_TestCase` 1，
> 例如 M08 的 `TaskAccessGuard` 就在 `application` 里 import `project.api.VisibleProjects`）。
>
> **真正成立的那条规则**是 `AGENTS.md` 硬约束 ①：
> **「模块只通过 Public API / Facade、Domain Event、Infrastructure Adapter 通信」** ——
> 它约束的是**通信方式**（走 Facade），**不是调用的物理位置**。
> `ResourceArchitectureTest` 守的正是这一条（「只能依赖对方的 `api` 包」），因此**它是绿的**。
>
> ⚠️ **`infrastructure` 在本模块的真实职责**是「**执行类**调用的适配器」
> （`ServerExecutionAdapter` / `ProjectFacadeAdapter`）——
> 它们把外部形状翻译成本模块的领域语言。
> 而 `application` 层的 `ResourceAccessGuard` / `ResourceViewAssembler` 只是
> **组合外部判定**（「这台服务器在不在」「这个项目可不可见」），
> 那属于应用层编排，**不是防腐**。
>
> **判据：一条只在一个模块的文档里出现的「更严」规则，要先看全项目是不是都遵守它** ——
> 若只有本模块这么写，那多半是**文档过严**，而不是别人都违规。

---

## 六、守卫测试（**用例 191–200，回报最高的一组**）

| 用例 | 断言 | **漏了会怎样** |
|---|---|---|
| 191 | **契约里的 11 个权限点全部注册** | 漏登记 → 接口 403 且**不报错** |
| 192 | **每个已注册权限点至少被一个内置角色持有** | `TENANT_COMMON_CROSS` 漏改 |
| 193 | **`PLATFORM_ADMIN` 持有全部已注册权限点** | 同上（这条**会红**） |
| 194 | **`ORG_*` 持有 0 个 `resource:`** | 越权 |
| 195 | **每个权限点 2–3 段** | 四段（注册时抛错，但要在测试里更早发现） |
| 196 | ⚠️ **`TENANT_MEMBER` 恰好只持有 `resource:view`** | **权限放大 → 普通成员能停生产容器** |
| 197 | ⚠️ **不存在 `resource:container:terminal`** | 新造了重复的终端权限点（`05-permission-matrix` §二） |
| 198 | **路由注册**：17 个端点逐条 | 路径写错 → 404 |
| 199 | ⚠️ **`DiscoveryCommandCatalog` 只有一份定义**（不是各处拼命令） | 命令格式分叉 |
| 200 | ⚠️ **`DiscoveryCommandCatalog` 的每条命令都带 `--no-trunc` / `--no-pager` 等稳定选项** | 解析器绑在「默认输出」上（会随版本变） |

> ⚠️ **用例 196 与 197 是 M11 新增的守卫**（M09/M10 没有）：
> - 196：M11 的权限放大后果是「能停/删生产容器 + 能清空镜像卷」——**同级于 M10 的「能执行任意命令」**；
> - 197：M11 的初稿**真的**多写了一个 `resource:container:terminal`，是**写文档时发现的**；
>   这条守卫让**下一次**多写时**测试会红**。
>
> **判据：守卫测试的价值与「写错后的后果」成正比，而不是与「写错的概率」成正比。**

> ⚠️ **用例 200 是本模块特有的一条**：
> 它断言的是**命令串里有没有那些选项** —— 一个纯字符串断言。
> 看起来「太浅」，但它防的是「有人加了第 10 条命令却忘了加 `--no-pager`」，
> 而那会导致**命令挂死直到超时**（`01-module-design` D5）。

### 6.1 已落地：枚举 / 值对象与库层 `CHECK` 的一致性守卫（15 项）

> `ResourceEnumConsistencyTest`（`domain/model` 包内）。本模块 **14 条唯一命名 `CHECK`**
> 逐条被引用（`grep` 反向核过）。首跑即绿 —— 守卫类测试的红只能由**变异**证明（见下表 24 条）。

| # | 用例 | 覆盖的库层约束 / 交叉断言 |
|---|---|---|
| 1 | 容器状态：库层存**小写码**，枚举名是大写 | `ck_resource_container_state` + `ContainerState#code()` + `fromCode` 归一（`" Running "` / `"RUNNING"`） |
| 2 | 容器 id：64 位小写 hex | `ck_resource_container_id_format` + **归一**（大写输入 → 落库小写）+ 12 位截断值被拒 |
| 3 | 镜像 id：必须带 `sha256:` 前缀 | `ck_resource_image_id_format` + `ImageId` 前缀与 hex 双归一 |
| 4 | Nginx `site_key`：sha256 hex，且与 `server_name` **顺序无关** | `ck_resource_nginx_site_key` + `NginxConfigParser.siteKey` 的 `TreeSet` 排序 |
| 5 | 应用关联形状：`project_id` 与 `confirmed_at` **布尔等值** | `ck_resource_app_link_shape` + 四象限（`restore` 两个「只写一半」方向各一条 400） |
| 6 | 轮次状态 / 触发源 | `ck_discovery_run_status` + `ck_discovery_run_trigger` |
| 7 | 终态必须有 `finished_at`（`status <> 'RUNNING'` == `isTerminal()`） | `ck_discovery_run_finished_shape` + 四个状态逐个走一遍 `finish` |
| 8 | 并发闸门谓词 == 「未结束」 | `uk_discovery_run_running` 的 `WHERE status = 'RUNNING'` |
| 9 | 命令状态四态（`SKIPPED` ≠ `FAILED`） | `ck_run_command_status` + `FailureKind` 的**单侧**登记 |
| 10 | `SKIPPED` 必须没有退出码（`NOT (A AND B)`） | `ck_run_command_skipped_shape` |
| 11 | `OK` 必须 `exit_code = 0` | `ck_run_command_ok_shape` + 四态 × 三取值（`null`/0/1）矩阵 |
| 12 | 差异类型三态 / 资源类型六态 | `ck_change_type` + `ck_change_resource_type` |
| 13 | `CHANGED` 必须有 `changed_fields`，`ADDED`/`REMOVED` 必须没有 | `ck_change_fields_shape` + 三态穷举 |
| 14 | 六张表全部是**复合外键** `(tenant_id, server_id)` | 单列外键**挡不住跨租户引用**（见下） |
| 15 | 结构：`application_id` 已删、轮次表无 `version`、迁移无占位符 | `V1102` 的 `DROP COLUMN` / `DROP CONSTRAINT` |

#### ⚠️ 三条「必须按这个姿势测」的判据

1. **`ContainerState` 的枚举名与存储码<u>不是同一个字面量</u> —— 必须用 `code()`。**
   枚举名是 `RUNNING`，库层 `ck_resource_container_state` 存 `'running'`（Docker 原样）。
   用 `Enum#name()` 去比会**全红**；用例同时断言 `names()` 里**有** `RUNNING` 且**没有** `running`，
   把这个陷阱本身钉住。**同一个写法在不同模块结论相反**（M19 的 `StorageStatus` 就是 `name()` 对），
   判据只能是「迁移文件里写的到底是什么」。
2. **`ContainerId` / `ImageId` 先归一再校验 —— 这是「归一」，不是「不对称」。**
   大写输入领域层接受、库层正则（只认小写）拒绝，因为**落库的是归一后的值**。
   探针必须断言「**归一后**的值满足库层正则」；拿原始入参去比会把正确实现判成 500 风险
   （`MEMORY.md` 的「探针等价先扣归一」）。
3. **复合外键 `(tenant_id, server_id)` 是租户隔离的库层保证。**
   单列 `FOREIGN KEY (server_id)` 挡不住「租户 A 的资源指向租户 B 的服务器」——
   那种坏数据**能存进去**，而按 `tenant_id` 过滤**永远查不出来**（表现为一批幽灵行）。
   用例对七张表逐个断言复合形态，并反向断言**不存在**单列形态。

#### ⚠️ 两处「库层单侧 / 无可比对象」，如实登记（不编假守卫）

| 位置 | 现状 | 方向 |
|---|---|---|
| `RunCommandOutcome.FailureKind` | 只有 `COMMENT` 里的清单，库层**没有** `CHECK` | 领域层单侧；用例只断言取值集合，不假装库层也在管 |
| `ResourceApplication#confirmedBy` | 纯审计字段，库层只有 `IS NOT NULL` | 用例断言形状块里**不含** `confirmed_by` —— 它进了不变式会让「取消关联」被「谁确认的」挡住 |

#### 变异表（**24 次 24 红**；首轮 **23 红 + 1 假绿**，补齐探针后全红）

| # | 变异 | 结果 |
|---|---|---|
| 1–4 | 容器状态少 `dead` / 容器 id 允许 12 位 / 镜像 id 去掉 `sha256:` / `site_key` 允许大写 | 各 1 红 |
| 5–6 | 应用关联形状改单向 / 改成看 `confirmed_by` | 各 1 红 |
| 7 | 复合外键退化成单列（跨租户引用面打开） | 1 红 |
| 8–9 | 轮次状态少 `PARTIAL` / 触发源多 `WEBHOOK` | 各 1 红 |
| 10 | 终态形状改单向 | 1 红 |
| 11 | 并发闸门放宽到两个状态 | 1 红 |
| 12 | 命令状态少 `UNPARSEABLE` | 1 红 |
| 13–14 | 跳过形状退化成恒真 / `OK` 不再要求退出码为 0 | 各 1 红 |
| 15–17 | 差异类型少 `REMOVED` / 资源类型多 `PROCESS` / 差异字段形状改单向 | 各 1 红 |
| 18–24 | 领域层与适配器：`ContainerState` 少一个码 / `ContainerId` 不归一 / `ImageId` 允许无前缀 / `ResourceApplication` 形状放过一半 / `DiscoveryRun.finish` 不写 `finishedAt` / `isTerminal` 恒真 / `siteKey` 不再排序 | 各 1 红 |

#### 四个坑

1. **`siteKey` 的顺序无关性只能靠真实现证明**：`NginxConfigParser.siteKey` 用 `TreeSet` 排序后
   做 SHA-256。若改成 `LinkedHashSet`，`nginx -T` 里 `server_name` 换个顺序就会产生**假 `CHANGED`**
   —— 每轮发现都报「站点被改了」。变异 24 专门打这一处。
2. **`DiffableResource` 的 `keyFields` 不含 `displayName`**：构造差异夹具时只改显示名**不会**产生
   `CHANGED` 行（三个变更期望实际只有两个）。要让 `CHANGED` 真的出现，必须改参与 `keyFields` 的字段
   （本例是 `image`）。
3. **`assertThatThrownBy` 不能用 `restore` 造夹具**：`ResourceApplication.restore` 走
   `requireLinkShape`（会校验），但 `DiscoveryRun` / `RunCommandOutcome` 的读路径工厂不校验 ——
   探针一律走 `create` / `finish` 这类**写路径**方法。
4. ⚠️ **「长度对但前缀错」是独立的一格，不能省。** 变异 20 把 `ImageId` 的前缀校验改成
   `if (false)`，测试**全绿** —— 因为裸 `hex`（64 位）与 `"md5:" + hex`（68 位）都会被
   **下游的长度校验**兜住：`substring(7)` 之后都不是 64 位。
   只有 `"abcdefg" + hex`（7+64=71 位，第 8 位起正好 64 个 hex）才能穿过长度校验、
   暴露「前缀没人管」。
   **判据：一条「必须拒绝」的断言，要问「它还能被哪条别的规则拒掉」——
   被别的规则兜住的拒绝，证明不了这条规则存在。**（与「桩同时满足两条候选路径」同族）

---

## 七、前端测试（用例 201–240）

| 用例 | 覆盖 |
|---|---|
| 201–206 | `module.test.ts`：`name`/`artifact`/`order`（**120**）与后端一致；`REGISTERED_MODULES` 里有它；**有 `projectTabs`**（与 M10 **不同**） |
| 207–214 | `api.test.ts`：17 个端点的路径与参数名（`pageNumber` 不是 `page`）；`state` 单值；**路径前缀只加一次** |
| 215–222 | `ApplicationTable.test.tsx`：⚠️ **三种状态逐条**（`X` + 已确认徽章 / `建议：X` + reason / `未关联`）；<br>⚠️ 并断言「**已确认的应用不再显示建议**」（`04-api-contract` §3.5） | ✅ **2026-10-05 已补**（8 用例） |
| 223–228 | `ContainerActions.test.tsx`：按权限点显隐；**非 Compose 容器「重建」置灰**（不是隐藏） | ✅ **2026-10-05 已补**（7 用例） |
| 229–233 | `DiscoveryPanel.test.tsx`：**409 时不弹错误**（直接用 `runId` 轮询）；`PARTIAL` 用**黄色**；轮询**上限** | ✅ **2026-10-05 已补**（6 用例；⚠️ 轮询上限落在 hook 上，见 §11.3） |
| 234–237 | `PortList.test.tsx`：⚠️ **宿主端口与容器端口都显示**（`2222->22` 不能只显示一个） | ✅ **由 `lib/resource-format.test.ts` 覆盖**（端口是 `formatPorts` 渲染的，没有独立组件） |
| 238–240 | `server-format` 类：**`null` 渲染成「—」**（与 M10 同源） | ✅ `lib/resource-format.test.ts` |

> ⚠️ **用例 215–222 是本模块最要紧的前端用例**：
> 「建议 vs 已确认」的区分错了**不会有任何报错** ——
> 只表现为「用户以为已经定好了，而它还会变」。

---

## 八、⚠️ 本模块**不做**的测试（**如实登记，不冒充已覆盖**）

| # | 不做 | 为什么 |
|---|---|---|
| 1 | **真实 Docker 的端到端** | 需要一台装了 Docker 的被管机器。CI 里没有 —— **不做**，不假装用 mock 覆盖了 |
| 2 | **真实 SSH 的传输层** | 那是 M10 的范围（假 SSH 服务器），M11 **不重复测** |
| 3 | **`nginx -T` 的真实输出** | 本机没有 nginx。**用例 35–42 的样本是「按文档构造的」** —— ⚠️ **必须在测试代码里标注** |
| 4 | **`443/tcp`（仅暴露未发布）的真实复现** | 复现要在用户环境里起容器（`02.2` ④） |
| 5 | **E2E** | 全仓无 playwright / cypress（与 M09/M10 同一判断） |
| 6 | **前后端真实联调** | 与 M02–M10 同一状态 |

> ⚠️ **第 3 条要特别说明**：
> `nginx -T` 的样本**没有本机实测**（这台机器没装 nginx）。
> 因此 **`NginxConfigParser` 的正确性在本阶段是「按文档实现」而不是「按实测实现」** ——
> 这与 `ContainerParser`（有真实样本）**不是一个可信度等级**。
> **本稿把它如实标出**，而不是让两者看起来一样可靠。

---

## 九、⚠️ 本模块已知的「坑」（**逐条，供实现时对照**）

| # | 坑 | 依据 |
|---|---|---|
| 1 | **`{{json .}}` 的 `Labels` 是逗号拼接的串**（值可含逗号）→ 用 `{{.Label "x"}}` | `01-module-design` D3（实测） |
| 2 | **Java 的 `split("\t")` 删掉末尾空串** → 必须 `split("\t", -1)` | 实测 |
| 3 | **`--no-trunc` 不加则容器 id 是 12 位**（不唯一） | 实测 |
| 4 | **`--no-pager` 不加则 `systemctl` 可能挂死** | `01-module-design` D5 |
| 5 | **`ss -lntp` 的 `-p` 非 root 时不报错，只是进程列全空** | `01-module-design` D5 |
| 6 | **`CreatedAt` 不是 ISO-8601**（两种格式还不一样） | 实测 |
| 7 | **`docker compose ls` 不带 `-a` 返回 `[]`** | 实测 |
| 8 | **`docker images` 的 `Size` 有 `Size`/`SharedSize`/`UniqueSize` 三列**（语义有歧义） | 实测 |
| 9 | **容器的自然键是 id 不是名字**（重建会换 id） | `00-scope` D4 |
| 10 | **`resource_nginx_site` 的自然键是哈希**（jsonb 数组顺序无关） | `03-database-design` §3.6 |
| 11 | **差异判定排除相对时间字段** | `02-domain-model` §七 |
| 12 | **命令注入：白名单而不是转义** | `01-module-design` D7 |
| 13 | **`SKIPPED` ≠ `FAILED`** | `02-domain-model` §4.3 |
| 14 | **`UNPARSEABLE` ≠ 「真的没有资源」** | `02-domain-model` §4.2 |
| 15 | **`PARTIAL` 是常态** | `01-module-design` D10 |
| 16 | **发现异步、操作同步**（判据是「会不会超过代理超时」） | `04-api-contract` §1 |
| 17 | **M11 不发实时状态变化事件** | `06-event-contract` §2.2 |
| 18 | **M10 的门面不再检查 `server:command:execute`** | `05-permission-matrix` §五 |
| 19 | **`TENANT_MEMBER` 只给 `resource:view`** | `05-permission-matrix` §6.1 |
| 20 | **`LIKE 'v%:'` 的教训** —— 本模块的 CHECK 一律用正则 | M10 的 V1003 |

---

## 十、下一步

| # | 文件 | 状态 |
|---|---|---|
| 1–9 | `00`–`08` | ✅ |
| 10 | `09-test-plan.md` | ✅ **本稿** |

### 10.1 编码前的检查（**照 M09 的先例**）

| # | 检查 | 为什么 |
|---|---|---|
| 1 | 实测 M06 的 `project-tabs.ts` 现有 `order` 取值 | ⚠️ **不能猜** —— M09 在这一处推错过（`07-ui-pages` §五） |
| 2 | 实测 `@/components/ui/` 有没有 `Drawer` | 本稿已查：**没有** → 用 Radix Dialog 实现 |
| 3 | 实测 `application.yml` 的 `nexora.modules.resource.order` | 本稿已查：**120** |
| 4 | 实测 `V1__init_schemas.sql` 的 `infra` 注释 | 本稿已查：**已覆盖 M11** |
| 5 | 实测 M10 的 `ServerQueryFacade` 现有方法 | 本稿已查：**只读，无执行** → 需要新增门面 |

---

## 十一、⚠️ 覆盖率对照（**2026-10-05 回写：逐组核对「用例有没有落点」**）

> 回写动机：契约审计（`04-api-contract.md` §八）发现了 7 处静默缺口 ——
> 于是对**测试计划**做了同一件事：**逐条问「这一组用例落在哪个测试文件里」**。
> ⚠️ 结果：**有 26 个用例（21–46）当时<u>没有任何落点</u>**。

| 用例组 | 落点 | 状态 |
|---|---|---|
| 1–20 容器 / 端口 | `DiscoveryParserTest.PortParserTest` / `ContainerSectionParserTest` | ✅ |
| **21–28 `ImageParser`** | `DiscoveryParserTest.ImageSectionParserTest` | ✅ **2026-10-05 补** |
| **29–34 `ComposeProjectParser`** | `DiscoveryParserTest.ComposeProjectParserTest` | ✅ **2026-10-05 补** |
| **35–42 `NginxConfigParser`** | `DiscoveryParserTest.NginxConfigParserTest` | ✅ **2026-10-05 补**（⚠️ 样本是**按文档构造**的，见 §八 第 3 条） |
| **43–46 `VolumeParser` / `NetworkParser`** | `DiscoveryParserTest.JsonSectionParsersTest` | ✅ **2026-10-05 补** |
| 47–50 `ProcessParser` | `DiscoveryParserTest.ProcessParserTest` | ✅ |
| 51–74 值对象 | `ResourceValueObjectTest` | ✅ |
| **75–80 `PortNumber` / `Protocol`** | ⚠️ **无落点 —— 这两个类型不存在** | ⚠️ **见下** |
| 81–100 `ResourceResolvePolicy` | `ResourcePolicyTest` | ⚠️ 部分（规则 1–5 + 顺序 + 规范化有；`reason` 可读性等未逐条） |
| 101–115 `DiscoveryDiffPolicy` | `ResourcePolicyTest.DiscoveryDiffPolicy` | ⚠️ 部分（7 条 / 计划 15 条） |
| 116–118 命令拼装与注入防护 | `ResourceValueObjectTest.DockerName 白名单` | ✅ |
| **119 `docker stop <name>` 命令串** | `OperationCommandCatalogTest` | ✅ **2026-10-05 补**（命令的**唯一定义处**现在可测了） |
| **120 非 Compose 容器调 `rebuild` → 400** | `ResourceOperationServiceRebuildTest` | ✅ **2026-10-05 补**（含**两条命令注入防线**的逐条断言） |
| 121–150 持久化 | `ResourcePersistenceIntegrationTest` | ✅ 大部分 |
| **127–130 复合外键拦跨租户** | `ResourcePersistenceIntegrationTest.复合外键拦跨租户写入` | ✅ **2026-10-05 补**（原来只覆盖了「读不到」，没覆盖「**写**被拒」） |
| **151–168 发现流程** | `DiscoveryOutcomeMapperTest` | ✅ **2026-10-05 补**（16 用例，⚠️ **纯函数，不需要 SSH**） |
| 169–180 关联与操作 | `ResourceApiIntegrationTest` + `ResourcePersistenceIntegrationTest` | ✅ 大部分 |
| 181–190 架构 | `ResourceArchitectureTest` | ✅（⚠️ 187–188 的实现与计划有出入，见下） |
| 191–200 守卫 | `IamPermissionCatalogTest` + `RouteRegistrationTest` + `DiscoveryParserTest.CatalogTest` | ✅ |
| **事件清单（`06-event-contract` §一）** | `ResourceEventContractTest` + `ResourceApplicationLinkedEventPublishTest` | ✅ **2026-10-05 补**（⚠️ 原来**只有 1 个事件实现了，契约写了 3 个**） |
| **201–240 前端** | `module.test.ts` / `api.test.ts` / `lib/resource-format.test.ts` /<br>`components/ApplicationTable.test.tsx` / `components/ContainerActions.test.tsx` | ✅ 大部分（229–233 见 §11.3） |

### 11.1 ⚠️ 三处**如实登记**（未用「大概测到了」冒充）

1. **用例 75–80（`PortNumber` / `Protocol`）无落点 —— 因为这两个类型<u>不存在</u>**：
   实现里 `PublishedPort` 用的是 `int containerPort` + `String protocol`。
   ⚠️⚠️ **我最初把这里判成「计划与实现的出入」——那是错的**：
   回去查 `02-domain-model.md` §二 发现**设计里确实列了它们**
   （设计列 **12 个**值对象，实现只有 **8 个**，缺 `DomainName` / `ServiceName` /
   `PortNumber` / `Protocol`）→ 是**实现少做了**，不是计划写多了。
   <p>⚠️ 但**不能机械补齐**：其中 3 个要先定语义
   （**未知协议 / 越界端口是丢该条还是保留** —— 而「丢弃」会与
   `ContainerState` 的「不认识的取值不丢弃」**方向相反**）。
   **已登记为 `docs/OPEN-DECISIONS.md` 的 O-42**，等定夺后再动。
2. ~~用例 127–130（复合外键拦跨租户）只覆盖了「读」~~ → **2026-10-05 已补写路径的用例。**
3. ~~用例 151–168（`PARTIAL` / `SKIPPED` / `UNPARSEABLE`）无直接落点~~
   → **2026-10-05 已补 `DiscoveryOutcomeMapperTest`（16 用例）。**
4. ~~用例 120（非 Compose 容器调 `rebuild` → 400）仍无直接落点~~
   → **2026-10-05 已补 `ResourceOperationServiceRebuildTest`（7 用例）**：
   含**两条命令注入防线**的逐条断言（容器名白名单 / Compose 工作目录的元字符与 `..`）。
5. ~~`ResourceOperationExecutedEvent` 的「真的发出来了」未验证~~
   → **2026-10-05 已补 `OperationExecutorTest`（6 用例）**。

> ⚠️⚠️ **上面第 4、5 条当时的判断都<u>只对了一半</u>，值得记下来**：
> 我写的是「集成测试做不到（需要 SSH / 需要造容器）」——
> 而**那两段逻辑的边界外都可以换成桩**：
> `ServerExecutionAdapter` 换成「返回一个成功结果」的桩就能**直接走到发布点**；
> `ResourceInventoryRepository` 换成桩就能**直接走到重建的前置校验**。
> <p><strong>判据：验不了「整条链路」时，先问「我要验证的那一段的边界在哪」——
> 把边界外的部分替换成桩，往往就够了。</strong>
> 与「发现流程要 SSH，但分类映射是纯函数」是**同一条判断**。

> ⚠️ **第 3 条当时的判断值得记下来**：
> 我一度以为「发现流程需要一台真实被管机器，所以测不了」——
> 而 `DiscoveryOutcomeMapper` 是**纯函数**（只吃「分节结果」，不碰网络与数据库），
> **完全不需要 SSH**。
> **判据：「测不了」之前先问「被测的那一层到底是什么」** ——
> 「流程要 SSH」不等于「流程里的每一段都要 SSH」。

### 11.2 ~~⚠️ 用例 187–188 的实现与计划有出入~~ → **✅ 已解决：是<u>计划过严</u>，已回写计划**

计划原写「**只有 `infrastructure/ServerExecutionAdapter` 能 import M10 的 `api`**」，
而实现里 `application/ResourceAccessGuard` 用 M10 的 `ServerQueryFacade`、
`application/query/ResourceViewAssembler` 用 M06 的 `ProjectSnapshot` —— **两处都在 `application`**。

⚠️ **我最初把它记成「实现与计划有出入」—— 那个方向是错的。**
实测**全项目有 18 个文件**在 `application` 层 import 别的模块的 `api` 包
（`Task` 5 / `Requirement` 7 / `Project` 5 / `TestCase` 1），
**M11 的两处是全项目的常态，不是特例**。

→ **结论：计划的措辞过严，已回写**（见 §五 用例 187–188 的更正）。
**真正成立的规则是 `AGENTS.md` 硬约束 ①**（只通过 Facade 通信），
它约束**通信方式**而不是**物理位置**；`ResourceArchitectureTest` 守的正是这一条。

> ⚠️ **判据（值得记）：一条只在一个模块的文档里出现的「更严」规则，
> 要先看全项目是不是都遵守它** —— 若只有本模块这么写，那多半是**文档过严**，
> 而不是「别人都违规」。

### 11.3 ⚠️ 用例 229–233 的三条，落在**不同的层**上

| 断言 | 落点 | 说明 |
|---|---|---|
| **409 时不弹错误**（直接用 `runId` 轮询） | `DiscoveryPanel.test.tsx` + `lib/resource-format.test.ts` 的 `discoveryInProgressData` | 组件级断言「提示语是『正在跟踪那一次』**且真的用 data 里的 `runId` 轮询**」；判据逻辑在格式化层 |
| `PARTIAL` 用**黄色** | `DiscoveryPanel.test.tsx` + `RUN_STATUS_META` 清单断言 | 组件级断言「逐条给出失败原因」（只给「部分成功」会让用户无从下手） |
| **轮询上限** | `hooks/use-resources.ts` 的 `DISCOVERY_POLL_MAX_MS` | ⚠️ **原实现<u>没有</u>上限** —— 见下 |

> ⚠️⚠️ **「轮询上限」这一条原实现缺失，且计划里的取值是错的**：
> 计划写「上限 **120 秒**」，而后端发现脚本的超时**也是 120 秒**
> （`DiscoveryService.DISCOVERY_TIMEOUT`）——
> 也就是说**终态恰好可能在 120 秒才到达**。
> 上限设成 120 秒会让前端在**答案到达的那一刻停止轮询**，
> 表现为「转了一分多钟然后什么都没显示」。
> <p>**已改为 150 秒**（120 秒超时 + 30 秒余量），并写进 hook 的注释。
> <p>⚠️ 而没有上限则更坏：某个轮次若因异常**卡在 `RUNNING`**（僵尸行），
> 页面会**永远每 1.5 秒打一次接口**。
> <p><strong>判据：轮询的上限必须<u>大于</u>被轮询操作自身的超时，且必须存在。</strong>

### 11.4 前端组件级用例（215–228）已补

`components/ApplicationTable.test.tsx`（8 用例）+ `components/ContainerActions.test.tsx`（7 用例）。
⚠️ 这两组守的都是**「错了也不报错」**的规则：
三种「所属项目」状态混淆（用户以为定好了，而建议还会变）、
以及「非 Compose 容器把重建按钮**隐藏**而不是**置灰**」（有权限的人看不出为什么不能点）。
