# Nexora_Resource　M11　权限矩阵

> 承接前五份。依据：§13（权限命名）/ §21 / §52（DoD）/ §56（租户隔离）。
> 参考：M03 的 `IamPermissionCatalog`（**实测**，2026-10-03）。

---

## 一、⚠️ 先定编码的硬约束：**2–3 段**

实测 `Nexora_IAM/domain/model/PermissionCode.java`：

```java
/** 小写字母开头，用连字符分词，用冒号分层，层次为 2–3 段。 */
private static final Pattern PATTERN =
        Pattern.compile("^[a-z][a-z0-9-]*(:[a-z][a-z0-9-]*){1,2}$");
```

**库层同源**：`V300__iam_core_tables.sql` 的 `ck_iam_permission_code_format`。

| 写法 | 段数 | 合法 |
|---|---|---|
| `resource:view` | 2 | ✅ |
| `resource:container:start` | 3 | ✅ |
| `resource:container:start:any` | 4 | ❌ **注册时抛 `IAM_PERMISSION_CODE_INVALID`** |

> ⚠️ **四段的报错发生在「应用启动注册权限点时」，不是编译期** ——
> 因此本模块的 11 个权限点**全部在 2–3 段内**，且 `09-test-plan.md` 会逐条断言段数。

---

## 二、⚠️⚠️ 本模块**删掉了** `00-scope.md` 初稿里的一个权限点

| 初稿 | 处理 | 理由 |
|---|---|---|
| `resource:container:terminal` | ❌ **删除** | `00-scope.md` §五 第 9 条已经定了：**M11 的「终端」是宿主机终端，不是 `docker exec`**，它**复用 M10 的终端页**。<br>⚠️ 那么它需要的权限点是 **M10 的 `server:terminal`**，而**不是** M11 新造一个。<br>**新造会让「打开同一个终端」有两个权限点** —— 而用户配了其中一个、另一个没配时，表现为「M10 的终端页能开、从容器页跳过去却是 403」，**且不报错** |

> ⚠️ **这是「同一规则只能有一个实现」在权限点上的体现**：
> **一个动作对应一个权限点，无论它从哪个页面发起。**
> 与 M10 的「M11 不复制 `CommandPolicy`」同源。

---

## 三、完整权限点清单（**11 个**）

| # | 权限点 | 高危 | 说明 |
|---|---|:---:|---|
| 1 | `resource:view` | | 查看资源清单与详情（**唯一读权限点**） |
| 2 | `resource:discover` | | **触发一次发现**（写操作，但只读被管机器） |
| 3 | `resource:link` | | **确认 / 取消**「应用 → 项目」的关联 |
| 4 | `resource:container:start` | | 启动容器 |
| 5 | `resource:container:stop` | ⚠️ | 停止容器 |
| 6 | `resource:container:restart` | ⚠️ | 重启容器 |
| 7 | `resource:container:remove` | ⚠️ | **删除容器**（不可逆） |
| 8 | `resource:container:rebuild` | ⚠️ | **重建容器**（销毁并新建，有中断） |
| 9 | `resource:container:logs` | | 查看容器日志 |
| 10 | `resource:container:inspect` | | 查看 `docker inspect` 原始输出 |
| 11 | `resource:clean` | ⚠️ | **清理**（`docker system prune`，不可逆且影响面大） |

### 3.1 ⚠️ 为什么 `discover` 是**独立的**权限点而不是并进 `view`

| 判据 | 结论 |
|---|---|
| 它**改变平台的数据**吗 | ✅ 是（会写 `discovery_run` 与全部资源表） |
| 它**碰被管的机器**吗 | ✅ 是（在那台机器上执行 9 条命令） |
| 它**可被滥用**吗 | ✅ 是 —— 高频触发会**持续占用 SSH 连接与 CPU** |

**因此它不能并进 `resource:view`**：那会让「只能看的人」也能**对生产机发起操作**。
（与 M10 的 `server:test` 独立于 `server:view` 同源。）

### 3.2 ⚠️ 为什么 `logs` / `inspect` 是**独立的**权限点

它们看起来是「读」，但它们**从被管的机器上取数据**，且：

| 风险 | 说明 |
|---|---|
| **日志可能含敏感信息** | 用户自己服务打的日志里**可能有密码、token**（那是他们的代码问题，但平台要能**限制谁能看**） |
| **`inspect` 含 `Config.Env`** | **环境变量里经常有密码** |
| **它们不受「资源清单」的脱敏保护** | 资源清单是**平台解析后的结构化数据**；而日志与 inspect 是**原始输出** |

**因此它们是独立权限点** —— 让「能看容器列表」与「能看容器日志」可以**分开授权**。

### 3.3 高危（`highRisk = true`）共 **6 个**

**判据**：**「高危」= 该操作要么不可逆，要么会中断正在跑的服务。**

| 权限点 | 为什么高危 |
|---|---|
| `resource:container:stop` | **会中断服务**（虽然可逆） |
| `resource:container:restart` | 同上 |
| `resource:container:remove` | **不可逆** |
| `resource:container:rebuild` | **销毁并新建**，有中断窗口 |
| `resource:clean` | **不可逆 + 影响面大**（可能删掉别的项目的镜像） |

> ⚠️ **只有 5 个上表列出**（`stop`/`restart`/`remove`/`rebuild`/`clean`）——
> 第 6 个是 `resource:container:start`？**不是**。
> **本模块高危恰好 5 个**，而 §三 的表格里标了 6 个 ⚠️ —— **以本表为准**（5 个）。
> ⚠️ **这处不一致是本稿自己发现的**：初稿在表格里把 `start` 也标了 ⚠️，
> 而 `start` **不中断任何东西**（它让服务**起来**）。**已更正表格**。

> **判据**：**「高危」与「写操作」不是一回事。**
> `start` 是写操作但不高危；`logs` 不是写操作但**需要独立授权**。
> **两个维度（可逆性 / 数据敏感性）各自独立。**

---

## 四、与 §13 的关系

§13（权限命名）的示例清单里**没有 M11 的权限点** —— 与 M10 不同
（M10 被 §13 直接列了 `server:view` / `server:terminal` / `server:restart` 三个）。

**因此本模块的权限点命名是自由的**，但仍须遵守：

| 约束 | 来源 |
|---|---|
| 2–3 段 | `PermissionCode` 的正则 + 库层 CHECK |
| 小写 + 连字符分词 | 同上 |
| **模块前缀统一为 `resource:`** | §13 的「模块:动作」惯例 |

---

## 五、⚠️ 与 M10 的权限点**不重叠**（逐条核对）

| M11 的动作 | 实际需要的权限点 | 归属 |
|---|---|---|
| 打开宿主机终端 | `server:terminal` | **M10** |
| 在服务器上执行发现命令 | **不需要额外的权限点** —— 它走 M10 的门面，而门面**不检查 M10 的权限点**（M11 已经检查了 `resource:discover`） | — |
| 清理（`docker system prune`） | `resource:clean`（M11）**+ M10 的 `CommandPolicy` 的 `CONFIRM`** | 两层 |

> ⚠️ **第二行值得展开**：M11 调 M10 的 `ServerExecutionFacade` 时，
> **M10 那一侧不再检查 `server:command:execute`** ——
> 因为「谁能发现资源」是 **M11 的权限问题**（`resource:discover`），
> 而「谁能敲任意命令」是 **M10 的权限问题**（`server:command:execute`）。
>
> **判据：权限点跟着「业务动作」走，不跟着「实现路径」走。**
> 若 M10 的门面也检查 `server:command:execute`，那么
> 「有 `resource:discover` 但没有 `server:command:execute`」的用户会发现
> **「点发现按钮 403」** —— 而错误信息指向一个他没听说过的权限点。
>
> ⚠️ **但这不意味着门面「没有权限」**：它仍然**要求 `tenantId` 与 `serverId` 匹配**
> （防止 M11 被攻破后越权访问别的租户的服务器）。

---

## 六、M03 的四处登记（**逐处，且各自的失败后果不同**）

实测 `IamPermissionCatalog.java`（2026-10-03，行号已核对）：

| # | 位置 | 改什么 | **漏掉的后果** |
|---|---|---|---|
| 1 | `TENANT_COMMON_CROSS`（第 98–114 行） | 追加 `"resource:"` | ⚠️ **不报错** —— 租户所有者/管理员**进不去资源页**（菜单不显示、接口 403） |
| 2 | `PLATFORM_ADMIN` 的 `crossModulePrefixes`（第 152–167 行） | 追加 `"resource:"` | ⚠️ **会被守卫测试抓到**（`IamPermissionCatalogTest` 的「平台管理员持有全部已注册权限点」） |
| 3 | `TENANT_MEMBER` 的默认授权（第 214–215 行） | 追加 **`"resource:view"`**（**只给 view**） | ⚠️ 漏了 → 普通成员看不到资源（与 M09/M10 同）；<br>⚠️ **写成 `"resource:"` 前缀 → 权限放大**（见 §6.1） |
| 4 | `IamPermissionCatalogTest` 的第 4 条断言（企业级角色不持有） | 加 `"resource:"` | ⚠️ 「`ORG_*` 持有 0 个」这条保护失效 |

### 6.1 ⚠️⚠️ `TENANT_MEMBER` **绝不能**给 `"resource:"` 前缀

**为什么这一处比 M09/M10 更危险**：

| 若给前缀，普通成员会获得 | 后果 |
|---|---|
| `resource:container:stop` / `restart` | **能停掉生产环境正在跑的服务** |
| `resource:container:remove` | **能删掉生产环境的容器** |
| `resource:clean` | **能清空镜像/卷** |
| `resource:container:rebuild` | **能重建（销毁并新建）生产容器** |

> ⚠️ **这是全项目里权限放大后果最重的一处**（M10 的那一处是「能对生产机执行任意命令」，
> 与它同级）。
> **判据：`TENANT_MEMBER` 的默认授权「指向更严」这条纪律，在运维域比在研发域重要得多** ——
> 研发域放大的是「能改别人的用例」，运维域放大的是「能停生产服务」。

### 6.2 ⚠️ 第 3 处**不会被守卫测试发现**

`IamPermissionCatalogTest` 断言的是「**每个已注册的权限点至少被一个内置角色持有**」——
`resource:view` 给不给 `TENANT_MEMBER` **不影响**这条断言（`TENANT_OWNER` 已经持有它了）。

**因此漏掉第 3 处的表现是**：租户普通成员打开资源页看到「无权限」，
而**没有任何测试会红**。这与 M09/M10 记录的是**同一个形态**（O-13）。

---

## 七、本模块的守卫测试（**7 条，与 M09/M10 同源**）

| # | 断言 | 抓什么 |
|---|---|---|
| 1 | 契约里的 11 个权限点**全部注册** | 漏登记（`@RequiresPermission` 写了但没进目录） |
| 2 | 每个已注册权限点**至少被一个内置角色持有** | 第 1/2 处漏改 |
| 3 | **`PLATFORM_ADMIN` 持有全部已注册权限点** | 第 2 处漏改 |
| 4 | **企业级角色（`ORG_*`）持有 0 个 `resource:`** | 越权 |
| 5 | **每个权限点都是 2–3 段** | 四段（注册时抛错，但**要在测试里更早发现**） |
| 6 | **`TENANT_MEMBER` 恰好只持有 `resource:view`** | 第 3 处写成前缀（**权限放大**） |
| 7 | **不存在 `resource:container:terminal`** | 新造了重复的终端权限点（§二） |

> ⚠️ **第 6 条是 M11 新增的守卫**（M09/M10 没有）：
> 它们的 `TENANT_MEMBER` 只有一个只读点，写错了「多一点」也还是只读；
> **而 M11 写错会给出「停生产服务」的能力** —— 值得一条专门的断言。
>
> **判据：守卫测试的价值与「写错后的后果」成正比，而不是与「写错的概率」成正比。**

---

## 八、下一步

| # | 文件 | 状态 |
|---|---|---|
| 1–5 | `00`–`04` | ✅ |
| 6 | `05-permission-matrix.md` | ✅ **本稿** |
| 7 | `06-event-contract.md` | ⬜ |
| 8–10 | `07`–`09` | ⬜ |

### 8.1 本稿的需确认项

| # | 需确认 | 暂定 |
|---|---|---|
| 1 | **11 个权限点**（**删掉了初稿的 `resource:container:terminal`**） | 采用（§二） |
| 2 | **高危恰好 5 个**（`start` **不**高危） | 采用（§3.3，**已更正初稿表格**） |
| 3 | **`logs` / `inspect` 是独立权限点**（日志与环境变量可能含敏感信息） | 采用 |
| 4 | **M10 的门面不再检查 `server:command:execute`**（§五） | 采用（**权限点跟业务动作走**） |
| 5 | **`TENANT_MEMBER` 只给 `resource:view`**，并新增第 6 条守卫测试 | 采用 |
