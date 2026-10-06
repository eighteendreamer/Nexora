# Nexora_Server　M10　权限矩阵

> 承接前四份。依据：§13（权限命名）/ §40（命令必须权限验证）/ §57 / §58 / §52（DoD）。
> 参考：M03 的 `IamPermissionCatalog` 与 `IamPermissionCatalogTest`（**实测**，2026-10-01）。

---

## 一、⚠️ 先定编码的硬约束：**2–3 段**

实测 `Nexora_IAM/domain/model/PermissionCode.java`：

```java
/** 小写字母开头，用连字符分词，用冒号分层，层次为 2–3 段。 */
private static final Pattern PATTERN =
        Pattern.compile("^[a-z][a-z0-9-]*(:[a-z][a-z0-9-]*){1,2}$");
```

**库层同源**：`V300__iam_core_tables.sql:80` 的 `ck_iam_permission_code_format`。

**`{1,2}` 的含义**：冒号后再接 **1 或 2** 段 → 总段数 **2 或 3**。

| 写法 | 段数 | 是否合法 |
|---|---|---|
| `server:view` | 2 | ✅ |
| `server:command:execute` | 3 | ✅ |
| `server:credential:rotate` | 3 | ✅ |
| `server:file:read:all` | 4 | ❌ **注册会抛 `IAM_PERMISSION_CODE_INVALID`** |

> ⚠️ **这条约束在 M09 已被记录**（它的 `iam:platform:manage` 注释里写了
> 「四段无法注册」）。M10 的 23 个权限点**全部在 2–3 段内**，**无需为此改设计**。
> 但它是一个**必须在写权限点前先查**的约束 —— 若先写了四段的，
> 报错发生在**应用启动注册权限点时**（而不是编译期）。

---

## 二、§13 明列的三个（**不能改名**）

§13「权限命名」的示例清单里**直接给了 M10 的三个**：

```
server:view
server:terminal
server:restart
```

| 权限点 | 为什么不能改名 |
|---|---|
| `server:view` | §13 原文 |
| `server:terminal` | §13 原文。⚠️ **注意它不是 `server:terminal:connect`** —— §13 给的就是 2 段 |
| `server:restart` | §13 原文 |

> ⚠️ **`server:restart` 的存在说明「重启服务器」是一个一等动作**，
> 而不是「让用户自己敲 `reboot`」。
> 因此 `04-api-contract.md` **需要补一个端点**：
> `POST /api/v1/servers/{serverId}/restart`（见 §六）。

---

## 三、完整权限点清单（**23 个**）

| # | 权限点 | 高危 | 说明 |
|---|---|:---:|---|
| 1 | `server:view` | | 查看服务器列表与详情（**唯一读权限点**） |
| 2 | `server:create` | | 登记服务器 |
| 3 | `server:update` | | 修改服务器（名称 / 地址 / 用户 / 环境 / 描述 / 分组） |
| 4 | `server:delete` | ⚠️ | 删除服务器 |
| 5 | `server:test` | | 连接测试（**只读探测，不执行命令**） |
| 6 | `server:terminal` | ⚠️ | **在线终端**（§13） |
| 7 | `server:restart` | ⚠️ | **重启服务器**（§13） |
| 8 | `server:command:execute` | ⚠️ | 执行任意命令 |
| 9 | `server:file:read` | | 列目录 / 读文件 |
| 10 | `server:file:write` | ⚠️ | 上传文件（限白名单目录） |
| 11 | `server:credential:view` | | 查看凭据**元数据**（**不含密钥**） |
| 12 | `server:credential:create` | ⚠️ | 新建凭据 |
| 13 | `server:credential:rotate` | ⚠️ | 轮换凭据 |
| 14 | `server:credential:retire` | ⚠️ | 退役凭据（**不可逆**） |
| 15 | `server:credential:assign` | | 把凭据绑定到服务器 |
| 16 | `server:group:create` | | 新建分组 |
| 17 | `server:group:update` | | 修改分组 |
| 18 | `server:group:delete` | ⚠️ | 删除分组 |
| 19 | `server:tag:create` | | 新建标签 |
| 20 | `server:tag:update` | | 修改标签 |
| 21 | `server:tag:delete` | ⚠️ | 删除标签 |
| 22 | `server:tag:replace` | | 整体替换某服务器的标签 |
| 23 | `server:hostkey:confirm` | ⚠️ | **确认主机密钥变更**（`02-domain-model` D3） |

### 3.1 高危（`highRisk = true`）共 13 个

**判据**：**「高危」= 该操作要么不可逆，要么能影响生产机，要么是安全决策。**

| 类别 | 权限点 |
|---|---|
| **能操作生产机** | `terminal` / `restart` / `command:execute` / `file:write` |
| **不可逆** | `delete` / `credential:retire` / `group:delete` / `tag:delete` |
| **凭据管理** | `credential:create` / `credential:rotate` |
| **安全决策** | `hostkey:confirm` |

> ⚠️ **`server:test` 不是高危**：它只做一次**只读探测**（`uptime` / `/etc/os-release`），
> 不执行用户提供的任何内容。
> 把它标成高危会让「新加服务器时连一下看看通不通」这个**必做动作**变得可疑。

> ⚠️ **`server:restart` 与 `server:command:execute` 是**两个**权限点，不是包含关系**：
> 前者是「重启这台机器」这一件**明确的事**，后者是「执行任意命令」。
> **若重启能被 `command:execute` 覆盖，那么「只给重启权限、不给任意命令权限」
> 这个真实需求就无法表达** —— 而它恰恰是「值班同学能重启、不能乱敲」的场景。

### 3.2 ⚠️ 没有的权限点（**明确列出，避免被「顺手加」**）

| 候选 | 为什么没有 |
|---|---|
| `server:credential:read` | **不存在「读凭据内容」的能力**（`00-scope` §2.2）。有 `credential:view` 看**元数据**，够了 |
| `server:file:delete` / `:move` | 文件管理的写操作**只有上传**（`00-scope` D8）—— 删除/移动**绕过命令审计** |
| `server:metric:view` | 指标随服务器详情一起给，**不需要独立权限点**（拆开会让「能看服务器但看不到 CPU」成为一个无意义的中间态） |
| `server:port:view` | 同上 |
| `server:agent:*` | Agent 是**可选增强**（`00-scope` D9），第一阶段的权限模型**不包含它**。将来加是**加法** |

---

## 四、内置角色的持有关系（**四处登记**）

### 4.1 登记位置（实测 `IamPermissionCatalog.java` 的结构）

| # | 位置 | 常量 | 加什么 |
|---|---|---|---|
| 1 | 租户通用跨模块 | `TENANT_COMMON_CROSS` | `"server:"` |
| 2 | 平台管理员 | `PLATFORM_ADMIN.crossModulePrefixes` | `"server:"` |
| 3 | 租户成员（**普通成员**） | `TENANT_MEMBER` 的 `List.of(...)` | `"server:view"`（**只给 view**） |
| 4 | 守卫测试 | `IamPermissionCatalogTest` 的 `企业级角色不持有系统权限` | 断言里加 `server:` |

### 4.2 ⚠️ 四处的后果**各不相同**（与 M09 逐字同形）

| # | 漏掉的后果 | 会不会报错 |
|---|---|---|
| 1 | 租户所有者 / 管理员**进不去服务器页** | ❌ **不报错**，无从排查 |
| 2 | 平台管理员拿不到 `server:*` | ✅ **守卫测试直接红**（`每个权限点至少被一个内置角色持有` + `平台管理员持有全部权限点`） |
| 3 | 普通成员看不到服务器 | ❌ 不报错 |
| 4 | 企业级角色可能被无效授予 `server:*` | ❌ 不报错（**没有测试保护**） |

> ⚠️ **第 2 处是四处里唯一会主动报错的** —— M09 交付时**确实被它抓到过**
> （Web 层交付后全量构建红了 2 条）。
> **这说明了守卫测试的价值：四处里只有一处有测试，而它恰好抓住了。**

### 4.3 ⚠️ 第 3 处为什么**只给 `server:view`**

`TENANT_MEMBER` 是**普通成员**（非管理员）。给它 `"server:"` 前缀会让
**每个成员默认能开终端、能执行命令、能重启生产机** ——
这是**权限放大**，而且**不会报错**。

**依据（与 M08 / M09 同一决策）**：「普通成员默认能做高危操作」是不可接受的默认值；
**放宽是租户可以自己做的**（用自定义角色），而收紧不是。

**登记为「需确认项」**：M10 的默认值比 M09 更敏感（M09 是「能改用例」，
M10 是「能操作生产机」）。若你希望普通成员连 `server:view` 都没有，**告诉我即可**。

---

## 五、权限点与端点的对照（**逐端点**）

| 端点 | 权限点 | 备注 |
|---|---|---|
| `GET /servers` | `server:view` | |
| `POST /servers` | `server:create` | |
| `GET /servers/{id}` | `server:view` | |
| `PATCH /servers/{id}` | `server:update` | |
| `DELETE /servers/{id}` | `server:delete` | + 二次确认（`PROD`） |
| `POST /servers/{id}/connection-test` | `server:test` | |
| `POST /servers/{id}/restart` | `server:restart` | ⚠️ **本稿新增**（见 §六）+ 二次确认 |
| `PUT /servers/{id}/credential` | `server:credential:assign` | |
| `PUT /servers/{id}/group` | `server:update` | |
| `GET /servers/{id}/tags` | `server:view` | |
| `PUT /servers/{id}/tags` | `server:tag:replace` | |
| `GET /servers/{id}/ports` | `server:view` | |
| `GET /servers/{id}/metrics` | `server:view` | |
| `POST /servers/{id}/host-key/confirm` | `server:hostkey:confirm` | + 二次确认 + **指纹比对** |
| `GET /server-credentials` | `server:credential:view` | |
| `POST /server-credentials` | `server:credential:create` | |
| `POST /server-credentials/{id}/rotate` | `server:credential:rotate` | |
| `POST /server-credentials/{id}/retire` | `server:credential:retire` | + 二次确认 |
| `GET /server-groups` | `server:view` | |
| `POST /server-groups` | `server:group:create` | |
| `PATCH /server-groups/{id}` | `server:group:update` | |
| `DELETE /server-groups/{id}` | `server:group:delete` | + 二次确认 |
| `GET /server-tags` | `server:view` | |
| `POST /server-tags` | `server:tag:create` | |
| `PATCH /server-tags/{id}` | `server:tag:update` | |
| `DELETE /server-tags/{id}` | `server:tag:delete` | + 二次确认 |
| `POST /servers/{id}/commands` | `server:command:execute` | + 可能的二次确认（`CONFIRM` 规则） |
| `GET /servers/{id}/commands` | `server:view` | |
| `POST /servers/{id}/terminal-ticket` | `server:terminal` | |
| `WS /ws/servers/{id}/terminal` | `server:terminal` | **票据里带权限快照**（见 §5.1） |
| `GET /servers/{id}/files` | `server:file:read` | |
| `GET /servers/{id}/files/content` | `server:file:read` | |
| `POST /servers/{id}/files/upload` | `server:file:write` | |

### 5.1 ⚠️ WS 端点的权限怎么判

**WebSocket 握手不经过 `@RequiresPermission`**（它不是 Spring MVC 的请求）。
因此权限判定必须**在签发票据时做**：

| 步骤 | 判定 |
|---|---|
| ① `POST /terminal-ticket` | `@RequiresPermission("server:terminal")` + `ServerAccessGuard` |
| ② 票据里存 | `(tenantId, serverId, userId, permissionSnapshot, expiresAt)` |
| ③ WS 握手 | 校验票据（**不再查权限**） |

> ⚠️ **为什么不「在 WS 握手时查权限」**：
> 那需要在 WS 的 `HandshakeInterceptor` 里调 M03 的权限判定 ——
> 而那条路径**没有 `@RequiresPermission` 的统一切面**，
> 容易出现「这里忘了判」而**不报错**。
> **把判定集中在签发票据那一步**，WS 只验票据。
>
> ⚠️ **`permissionSnapshot` 存进票据**（而不是只存 userId）：
> 让「签发票据时有的权限」成为**票据自身的一部分** ——
> 这样即使中途权限被撤销，**已签发的票据也不会被追溯扩大**（它只有签发时的那一份）。
> **这是「最小惊讶」**：用户点「打开终端」时有权，就能打开。

---

## 六、`04-api-contract.md` 需要补的一个端点

| # | 方法 | 路径 | 权限点 |
|---|---|---|---|
| 32 | POST | `/api/v1/servers/{serverId}/restart` | `server:restart` |

**请求**：

```json
{ "confirmed": true, "graceful": true }
```

**语义**：执行 `systemctl reboot`（`graceful = true`）或 `reboot -f`（`false`）。

> ⚠️ **为什么它是一等端点而不是「让用户执行 `reboot` 命令」**：
> ① §13 明列了 `server:restart` 这个权限点 —— **没有端点就没有它的落点**；
> ② `reboot` 在 §58 的危险命令清单里（`CONFIRM` 模式），
> 走命令执行会让用户**必须知道该敲什么**，而重启是运维的**日常动作**；
> ③ 一等端点能给出**更精确的确认文案**（「将重启 prod-web-01，其上 3 个服务会中断」），
> 而通用命令确认框只能说「这条命令命中了危险规则」。
>
> ⚠️ **它仍然要过 `CommandPolicy`**（因为最终执行的是 `reboot`）——
> **两条路径共用同一个策略**，不是绕过。

---

## 七、权限自动化测试清单（`09-test-plan.md` 的落点）

| # | 测试 | 断言什么 |
|---|---|---|
| 1 | **每个权限点至少被一个内置角色持有** | **M03 的既有守卫测试**（不用改，加了权限点它自动覆盖） |
| 2 | **平台管理员持有全部权限点** | 同上 |
| 3 | **企业级角色不持有 `server:*`** | ⚠️ **需要改 `IamPermissionCatalogTest`**（第 4 处登记） |
| 4 | **每个 `server:*` 权限点都被至少一个端点使用** | **本模块新增** —— 防「注册了但没用的权限点」（那会让管理员看到一个永远无用的授权项） |
| 5 | **每个 `server:*` 端点都有 `@RequiresPermission`** | **本模块新增** —— 防「漏加注解」（`RouteRegistrationTest` 的扩展） |
| 6 | **`server:view` 之外的高危权限点不出现在 `TENANT_MEMBER`** | 防权限放大 |
| 7 | **权限点编码全部 2–3 段** | 防四段（注册时会抛，但**早发现比启动时发现好**） |

> ⚠️ **第 4 条与第 5 条是本模块新增的两条守卫测试**，M01–M09 没有。
> 理由：M10 的权限点**数量最多**（23 个），且**高危占比最高**（13/23）。
> 「注册了没用」与「用了没注册」在这两个方向上**都不会报错**：
> - 注册了没用 → 管理员看到一个无用的授权项，**授予它什么也不会发生**
> - 用了没注册 → `@RequiresPermission` 引用的编码**不在目录里**，
>   于是**任何人都没有它** → 端点对所有人 403（**看起来像权限配置错了**）

---

## 八、下一步

| # | 文件 | 状态 |
|---|---|---|
| 1–5 | `00`–`04` | ✅（`04` 需补 §六 的端点） |
| 6 | `05-permission-matrix.md` | ✅ **本稿** |
| 7 | `06-event-contract.md` | ⬜ |
| 8–10 | `07`–`09` | ⬜ |

### 8.1 本稿的需确认项

| # | 需确认 | 暂定 |
|---|---|---|
| 1 | **`TENANT_MEMBER` 只给 `server:view`**（不给任何写） | 采用。⚠️ 若你希望普通成员**连 view 都没有**，请告知 |
| 2 | **`server:restart` 做成一等端点**（而非走命令执行） | 采用（§六） |
| 3 | **13 个权限点标 `highRisk`** | 采用（§3.1 的判据） |
| 4 | **`server:test` 不标高危** | 采用（只读探测） |
