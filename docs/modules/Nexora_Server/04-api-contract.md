# Nexora_Server　M10　API 契约

> 承接前三份。依据：§44（API 规范）/ §45（API 返回规范）/ §40（Agent API）/ §57 / §58。
> **URL 前缀**：`/api/v1/`（§44）。
> **响应信封**：`{code, message, data, traceId}`（§45）。
> **分页**：`{records, page, pageSize, total}`（§45，与实现一致）。

---

## 一、端点清单（**32 个**）

### 1.1 服务器（14 个）

| # | 方法 | 路径 | 权限点 |
|---|---|---|---|
| 1 | GET | `/api/v1/servers` | `server:view` |
| 2 | POST | `/api/v1/servers` | `server:create` |
| 3 | GET | `/api/v1/servers/{serverId}` | `server:view` |
| 4 | PATCH | `/api/v1/servers/{serverId}` | `server:update` |
| 5 | DELETE | `/api/v1/servers/{serverId}?confirmed=` | `server:delete` |
| 6 | POST | `/api/v1/servers/{serverId}/connection-test` | `server:test` |
| 7 | PUT | `/api/v1/servers/{serverId}/credential` | `server:credential:assign` |
| 8 | PUT | `/api/v1/servers/{serverId}/group` | `server:update` |
| 9 | GET | `/api/v1/servers/{serverId}/tags` | `server:view` |
| 10 | PUT | `/api/v1/servers/{serverId}/tags` | `server:tag:replace` |
| 11 | GET | `/api/v1/servers/{serverId}/ports` | `server:view` |
| 12 | GET | `/api/v1/servers/{serverId}/metrics` | `server:view` |
| 13 | POST | `/api/v1/servers/{serverId}/host-key/confirm` | `server:hostkey:confirm` |
| 14 | POST | `/api/v1/servers/{serverId}/restart` | **`server:restart`**（§13 明列） |

### 1.2 凭据（4 个）—— **没有任何「读凭据内容」的端点**

| # | 方法 | 路径 | 权限点 |
|---|---|---|---|
| 15 | GET | `/api/v1/server-credentials` | `server:credential:view` |
| 16 | POST | `/api/v1/server-credentials` | `server:credential:create` |
| 17 | POST | `/api/v1/server-credentials/{id}/rotate` | `server:credential:rotate` |
| 18 | POST | `/api/v1/server-credentials/{id}/retire` | `server:credential:retire` |

> ⚠️ **没有 `GET /server-credentials/{id}`**（也没有 `secret` 子路径）。
> `00-scope` §2.2 的判据：**「不存在」比「置空」强**。
> 列表端点只返回 `{id, name, type, fingerprint, rotationNo, status, updatedAt}` ——
> **不含任何密文或明文**。
>
> 这条在实现上有一个**结构性的保障**：`ServerCredentialView` 这个 record
> **根本没有承载密钥的字段**，因此「某条路径忘了脱敏」在**类型层面不可能**。

### 1.3 分组与标签（8 个）

| # | 方法 | 路径 | 权限点 |
|---|---|---|---|
| 19 | GET | `/api/v1/server-groups` | `server:view` |
| 20 | POST | `/api/v1/server-groups` | `server:group:create` |
| 21 | PATCH | `/api/v1/server-groups/{id}` | `server:group:update` |
| 22 | DELETE | `/api/v1/server-groups/{id}?confirmed=` | `server:group:delete` |
| 23 | GET | `/api/v1/server-tags` | `server:view` |
| 24 | POST | `/api/v1/server-tags` | `server:tag:create` |
| 25 | PATCH | `/api/v1/server-tags/{id}` | `server:tag:update` |
| 26 | DELETE | `/api/v1/server-tags/{id}?confirmed=` | `server:tag:delete` |

### 1.4 命令执行与终端（6 个）

| # | 方法 | 路径 | 权限点 |
|---|---|---|---|
| 27 | POST | `/api/v1/servers/{serverId}/commands` | `server:command:execute` |
| 28 | GET | `/api/v1/servers/{serverId}/commands` | `server:view` |
| 29 | POST | `/api/v1/servers/{serverId}/terminal-ticket` | `server:terminal` |
| 30 | GET | `/api/v1/servers/{serverId}/files?path=` | `server:file:read` |
| 31 | GET | `/api/v1/servers/{serverId}/files/content?path=` | `server:file:read` |
| 32 | POST | `/api/v1/servers/{serverId}/files/upload` | `server:file:write` |

**加上 WebSocket 端点**：

| # | 协议 | 路径 | 鉴权 |
|---|---|---|---|
| W1 | WS | `/ws/servers/{serverId}/terminal?ticket=` | **一次性票据**（见 §四） |

> ⚠️ **文件管理的「写」只有上传，没有删除/移动/改权限**（`00-scope` D8）：
> 那些操作**绕过命令审计**。要删文件请走命令执行（那样有 `CommandPolicy` 与审计）。

---

## 二、请求与响应形状

### 2.1 列表查询参数（**与 M06–M09 的约定一致**）

| 参数 | 类型 | 说明 |
|---|---|---|
| `pageNumber` | int | **不是 `page`** —— 与 M06–M09 的实现一致 |
| `pageSize` | int | 默认 20，上限 100 |
| `keyword` | string | 按 `name` 模糊 |
| `groupId` | long | 按组筛 |
| `environment` | string | **单值**（`DEV` / `STAGING` / `PROD`） |
| `onlineStatus` | string | **单值**（`ONLINE` / `OFFLINE` / `UNKNOWN`） |
| `tagIds` | long[] | 多值，**逗号分隔** |

> ⚠️ **`environment` / `onlineStatus` 是单值**（与 M08 的 `status` 一致）。
> 多值会被判非法并返回 400 —— 这与 M09 的 `status` 同一处理，
> **前端不得发逗号分隔的多值**（`07-ui-pages.md` 会写进界面约束）。

### 2.2 `ServerSummaryResponse`（列表项）

```json
{
  "id": 12,
  "name": "prod-web-01",
  "host": "10.0.0.11",
  "port": 22,
  "sshUser": "deploy",
  "environment": "PROD",
  "onlineStatus": "ONLINE",
  "lastSeenAt": "2026-10-01T05:00:00Z",
  "groupId": 3,
  "groupName": "生产 Web",
  "credentialId": 7,
  "credentialName": "prod-deploy-key",
  "tagIds": [1, 4],
  "hostKeyFingerprint": "SHA256:AbCd...",
  "version": 5,
  "updatedAt": "2026-10-01T04:12:00Z"
}
```

> ⚠️ **`hostKeyFingerprint` 出现在列表里**（`02-domain-model` D3 的「指纹可见」）。
> 让用户能**随时比对**，而不是只在详情页。

### 2.3 `ServerDetailResponse`（详情）

在 summary 之上增加：

```json
{
  "description": "主站前端集群",
  "osInfo": {
    "id": "ubuntu", "versionId": "24.04", "prettyName": "Ubuntu 24.04.2 LTS",
    "kernel": "Linux 6.8.0-45-generic x86_64", "hostname": "prod-web-01",
    "ips": ["10.0.0.11"], "uptimeSeconds": 1234567
  },
  "hostKey": {
    "algorithm": "ssh-ed25519",
    "sha256": "AbCd...",
    "firstSeenAt": "2026-09-01T02:00:00Z",
    "changed": false
  },
  "ports": [
    { "port": 22, "protocol": "tcp", "bindAddress": "0.0.0.0", "processName": "sshd" },
    { "port": 443, "protocol": "tcp", "bindAddress": "0.0.0.0", "processName": "nginx" }
  ],
  "latestMetrics": {
    "sampledAt": "2026-10-01T05:00:00Z",
    "cpuUsagePct": 12.5, "load1": 0.42, "load5": 0.38, "load15": 0.31,
    "memTotalKb": 8192000, "memAvailableKb": 5242880,
    "disks": [{ "mount": "/", "totalKb": 41943040, "usedKb": 12582912 }],
    "net": [{ "iface": "eth0", "rxBytes": 123456789, "txBytes": 98765432 }]
  }
}
```

> ⚠️ **`latestMetrics` 的字段可为 `null`** —— 采集失败时是 `null` 而不是 `0`
> （`03-database-design` §3.6 的同一判据）。前端必须把 `null` 渲染成「—」，
> **不能渲染成 `0%`**。

### 2.4 `ServerCredentialView`（**注意它没有密钥字段**）

```json
{
  "id": 7,
  "name": "prod-deploy-key",
  "type": "SSH_KEY",
  "fingerprint": "SHA256:XyZ9...",
  "rotationNo": 2,
  "status": "ACTIVE",
  "keyVersion": "v1",
  "referencedByCount": 3,
  "updatedAt": "2026-09-20T08:00:00Z"
}
```

> ⚠️ **`keyVersion` 可以给前端**（它只是版本号，不是密钥材料）——
> 让用户能看到「这个凭据用的是哪一版主密钥」，便于规划轮换。
>
> ⚠️ **`referencedByCount`** 是给「退役」用的：
> 退役的前置条件是「无 `ACTIVE` 引用」（`02-domain-model` §3.3），
> 前端据此**提前禁用**退役按钮，而不是让用户点了才 409。

### 2.5 创建 / 更新服务器

**创建**（`POST /servers`）：

```json
{
  "name": "prod-web-01",
  "host": "10.0.0.11",
  "port": 22,
  "sshUser": "deploy",
  "credentialId": 7,
  "groupId": 3,
  "environment": "PROD",
  "description": "主站前端集群",
  "tagIds": [1, 4]
}
```

**更新**（`PATCH /servers/{serverId}`）—— **`PATCH` 语义**（与 M09 同形）：

| 项 | 表达 |
|---|---|
| 字段缺失 | **不改** |
| 字段有值 | 改成该值 |
| 清空（`description` / `groupId`） | `clearDescription: true` / `clearGroup: true` |

> ⚠️ **`host` 可改，但改了会重置主机密钥信任**：
> 新地址的指纹大概率不同 → 服务端把 `host_key_*` **清空**并把
> `onlineStatus` 打回 `UNKNOWN`，下一次连接走**首次接受**流程。
> **这是刻意的**：沿用旧指纹去连一个新地址，等于**跳过了主机密钥校验**。
> 响应里带 `hostKeyReset: true` 让前端提示用户。

### 2.6 命令执行

**请求**（`POST /servers/{serverId}/commands`）：

```json
{
  "command": "systemctl status nginx",
  "timeoutSeconds": 30,
  "maxOutputBytes": 262144,
  "confirmed": false
}
```

**响应**：

```json
{
  "commandLogId": 991,
  "exitCode": 0,
  "stdout": "● nginx.service - A high performance web server...\n",
  "stderr": "",
  "durationMs": 412,
  "outputBytes": 1832,
  "truncated": false,
  "denied": false
}
```

**被拦截时**（HTTP **403** —— ⚠️ **只在策略被收紧后可达**，见下）：

```json
{
  "code": "SERVER_COMMAND_DENIED",
  "message": "命令命中危险规则 [NO_RM]，已拒绝执行",
  "data": { "ruleId": "NO_RM", "mode": "DENY", "digest": "rm -rf /var/***" },
  "traceId": "..."
}
```

> ⚠️⚠️ **本示例原写的是 `RM_RECURSIVE_ROOT` + `DENY`，那是错的**（2026-10-02 更正）。
> 依据：`09-test-plan.md` §2.1 **逐条枚举**了 §58 的九条危险命令，
> 期望值**全部是 `CONFIRM`**；`01-module-design.md` §2.4 的概述也写「默认 `CONFIRM`」。
> **按「以逐字列出取值的那份为准」的判据**（枚举 > 概述），
> **内置策略里没有任何 `DENY` 规则** ——
> 因此 `rm -rf /` 在默认配置下走的是 **428**，不是 403。
>
> **`DENY` 为什么仍然存在**：`00-scope.md` §2.3 允许平台 / Agent 下发
> 一份「**只收紧不放宽**」的策略 —— 收紧后的规则可以是 `DENY`。
> 即：**`DENY` 是「被收紧后」的取值，不是内置默认值。**
> 上面示例里的 `NO_RM` 就是一个假想的收紧规则。

**需要确认时**（HTTP **428**）：

```json
{
  "code": "CONFIRMATION_REQUIRED",
  "message": "命令命中危险规则 [RM_RECURSIVE_ROOT]，需要二次确认",
  "data": { "ruleId": "RM_RECURSIVE_ROOT", "mode": "CONFIRM", "digest": "rm -rf /var/***" },
  "traceId": "..."
}
```

```json
{
  "code": "CONFIRMATION_REQUIRED",
  "message": "命令命中危险规则 [SHUTDOWN]，需要二次确认",
  "data": { "ruleId": "SHUTDOWN", "mode": "CONFIRM" },
  "traceId": "..."
}
```

> ⚠️⚠️ **428 的 `code` 是平台统一的 `CONFIRMATION_REQUIRED`，<u>不是</u> `SERVER_CONFIRMATION_REQUIRED`**
> —— 本稿原先两处都写成了后者，**已于 2026-10-03 更正**。
>
> **依据**（三条独立证据，方向一致）：
> 1. `Nexora_Core` 的 `ErrorCode.CONFIRMATION_REQUIRED` 就是这个串，
>    而 `CommandSupport.requireConfirmed(...)` —— **全平台高危操作二次确认的唯一实现** ——
>    抛的就是它（M08 的删除、M09 的归档都走它）；
> 2. 其它模块的契约**逐字**写着「取自 `Nexora_Core.ErrorCode`」
>    （`Nexora_IAM` / `Nexora_Audit` / `Nexora_Project` 的 §错误码表）；
> 3. `Nexora_TestCase/04-api-contract.md` §188 原文：
>    「`confirmed` 不为 `true` → 428（`CONFIRMATION_REQUIRED`），**实现走 `CommandSupport`**」。
>
> ⚠️ **我当时新造 `SERVER_CONFIRMATION_REQUIRED` 是一个真错误**：
> 同一个 428 出现两个 `code`，前端就得为同一件事写两套分支 ——
> 而它违反的是硬约束「**同一规则只能有一个实现**」。
> 已在 `ServerErrorCode` 里**删除**该常量，实现改为引用 `ErrorCode.CONFIRMATION_REQUIRED`
> （仍带 `data`，因为 `CommandSupport` 不带 data）。
>
> ⚠️ 这与 §2.6 上半段的 `SERVER_COMMAND_DENIED`（403）**不冲突**：
> 那个 code 是**本模块特有的语义**（「命中危险命令规则」），平台没有对应项，
> 因此它**该**带 `SERVER_` 前缀。判据：
> <em>平台已有同义 code → 复用；没有 → 模块自建。</em>

### 2.7 ⚠️ `stderr` 与 `stdout` **不做脱敏**

这与「命令的**审计**只存摘要」**不矛盾**：

| 位置 | 处理 | 理由 |
|---|---|---|
| **审计 / 命令日志** | 只存 SHA-256 + 脱敏摘要 | §57「不写审计明文」；命令里可能含 `-p密码` |
| **本次响应** | **原样返回** | 用户**刚刚输入**了这条命令，它对他不是秘密；而截断/脱敏会让「看输出」这个功能失效 |

> **判据**：**「日志里不留」与「不还给本人」是两件事。**
> 前者是防「事后泄漏」，后者会破坏功能。
> （与 M09 的「附件响应不含 `storageKey`」不同 —— 那个是**平台自己产生**的敏感值，
> 用户从未输入过它。）

### 2.8 ⚠️ 重启服务器（**一等端点，不走通用命令执行**）

**请求**（`POST /servers/{serverId}/restart`）：

```json
{ "confirmed": true, "graceful": true }
```

| 字段 | 说明 |
|---|---|
| `confirmed` | **必填 `true`**（缺则 428） |
| `graceful` | `true` = `systemctl reboot`；`false` = `reboot -f` |

**响应**：`{ "accepted": true, "serverId": 12 }`（**202 Accepted**，不等待机器回来）

> ⚠️ **为什么它是一等端点**（`05-permission-matrix.md` §六）：
> ① §13 明列了 `server:restart` 权限点 —— **没有端点就没有它的落点**；
> ② `reboot` 在 §58 的危险清单里，走通用命令会让用户**必须知道该敲什么**；
> ③ 一等端点能给出**更精确的确认文案**。
>
> ⚠️ **它仍然过 `CommandPolicy`**（最终执行的就是 `reboot`）——
> **两条路径共用同一个策略**，不是绕过。

> ⚠️ **202 而不是 200**：重启是**异步**的，机器不会立刻回来。
> 返回 200 会让前端以为「已经重启完了」。

---

## 三、错误码清单

| 错误码 | HTTP | 说明 |
|---|---|---|
| `SERVER_NOT_FOUND` | 404 | |
| `SERVER_NAME_REQUIRED` | 400 | |
| `SERVER_NAME_TOO_LONG` | 400 | |
| `SERVER_NAME_DUPLICATED` | 409 | |
| `SERVER_HOST_INVALID` | 400 | |
| `SERVER_SSH_USER_INVALID` | 400 | |
| `SERVER_PORT_INVALID` | 400 | |
| `SERVER_GROUP_NOT_FOUND` | 400 | |
| `SERVER_GROUP_NAME_DUPLICATED` | 409 | |
| `SERVER_GROUP_NOT_EMPTY` | 409 | 组内有服务器 |
| `SERVER_TAG_NOT_FOUND` | 400 | |
| `SERVER_CREDENTIAL_NOT_FOUND` | 400 | |
| `SERVER_CREDENTIAL_IN_USE` | 409 | 退役时仍有引用（**响应 `data` 列出服务器名**） |
| `SERVER_CREDENTIAL_RETIRED` | 409 | 用一个已退役的凭据 |
| `SERVER_UNREACHABLE` | 502 | 连接失败（**`data` 带失败分类**） |
| `SERVER_AUTH_FAILED` | 502 | 认证失败 |
| `SERVER_HOST_KEY_CHANGED` | 409 | **指纹变更，拒绝连接**（`02-domain-model` D3） |
| `SERVER_HOST_KEY_UNKNOWN` | 409 | 严格模式下未见过的主机 |
| `SERVER_COMMAND_DENIED` | 403 | 危险命令被拒 |
| `SERVER_COMMAND_TIMEOUT` | 504 | |
| `SERVER_COMMAND_OUTPUT_TOO_LARGE` | 502 | 超出硬上限（**仍返回已截断的部分**） |
| `SERVER_FILE_PATH_INVALID` | 400 | 路径非法（含 `..` 或不在白名单） |
| `SERVER_FILE_NOT_FOUND` | 404 | |
| `SERVER_TERMINAL_TICKET_INVALID` | 401 | 票据无效 / 过期 / 已用 |
| `CONFIRMATION_REQUIRED` | 428 | **取自 `Nexora_Core.ErrorCode`** —— 与 M08 / M09 的高危操作同一个 code，**本模块不新造** |
| `SERVER_VERSION_CONFLICT` | 409 | **版本不匹配**（`data` 带 `{version, status}`）—— ⚠️ **只用于「确实过期」，不用于「缺少 `version`」** |
| `BAD_REQUEST` | 400 | **取自 `Nexora_Core.ErrorCode`** —— 缺 `version`（走 query 参数的端点） |
| `VALIDATION_ERROR` | 400 | **取自 `Nexora_Core.ErrorCode`** —— 缺 `version`（走请求体的端点） |

> ### ⚠️ 缺 `version` 是 **400**，不是 409（2026-10-06 修正，原为 TD-9）
>
> **同一语义曾经给出两个状态码**：M10 给 409 `SERVER_VERSION_CONFLICT`，
> 而 M11 给 400 —— 前端要为同一件事写两套分支（这正是硬约束 ②「同一规则只能有一个实现」要防的）。
>
> **统一到 400，理由是标准与平台都已定过**：
> - `409 Conflict` 的语义是「请求与目标资源的**当前状态**冲突」——
>   而缺 `version` 时服务器**还没有机会看资源状态**，它是「请求不完整」，属客户端错误；
> - 平台的 `GlobalExceptionHandler` **早就**把「缺必填参数」映射成
>   `400 BAD_REQUEST`（`MissingServletRequestParameterException`），
>   把「请求体校验失败」映射成 `400 VALIDATION_ERROR`；
> - Spring 对必填 `@RequestParam` 的默认行为也是 400。
>
> **实现方式（不留第二份实现）**：
> - 走 query 参数的端点（`DELETE /servers/{id}`、`DELETE /server-groups/{id}`、
>   `POST /server-credentials/{id}/retire`）→ `version` 改为**必填**；
> - 走请求体的端点（`PATCH /servers/{id}`、`PATCH /server-groups/{id}`、
>   `PUT /servers/{id}/credential`、`PUT /servers/{id}/group`、
>   `POST /server-credentials/{id}/rotate`）→ `version` 加 `@NotNull`。
>
> ⚠️ **请求体那 5 个端点尤其要紧**：它们的命令对象里 `version` 是**原始类型 `long`**
> （`UpdateServerCommand` / `UpdateServerGroupCommand`），
> 不加 `@NotNull` 的话，JSON 缺字段会被 Jackson **静默填成 0**，
> 再走「版本不匹配」报 409 并提示「服务器已被他人修改，请刷新后重试」——
> **而根本没有人修改过**。
>
> `ServerWriteSupport.requireVersion` 里的 `null` 分支保留为**兜底**（绕过 web 层的调用方），
> 它现在抛的也是 400。

> ⚠️ **`SERVER_UNREACHABLE` 的 `data` 带「失败分类」**：
> `{ "reason": "CONNECTION_REFUSED" | "TIMEOUT" | "DNS_FAILURE" | "NO_ROUTE" }`。
> **分类而不是原始报错**（`00-scope` D9 的审计清单：不含服务端原始报错）——
> 原始报错可能含 IP、端口、甚至认证细节，而分类足够用户定位问题。

---

## 四、⚠️ WebSocket 协议（**本项目第一个 WS 端点**）

### 4.1 为什么不直接用 `@xterm/addon-attach`

**读了它的源码**（2026-10-01，`addons/addon-attach/src/AttachAddon.ts`）：

```ts
private _sendData(data: string): void { this._socket.send(data); }        // 原样发
private _sendBinary(data: string): void { ... this._socket.send(buffer); } // 二进制帧
// activate() 里：
this._disposables.push(addSocketListener(this._socket, 'message', ev => {
    const data: ArrayBuffer | string = ev.data;
    terminal.write(typeof data === 'string' ? data : new Uint8Array(data));
}));
this._disposables.push(terminal.onData(data => this._sendData(data)));
this._disposables.push(terminal.onBinary(data => this._sendBinary(data)));
```

**三个事实**：

| 事实 | 后果 |
|---|---|
| 它把收到的**任何**字符串**直接写进终端** | 控制消息（如 resize）**会被当成终端输出显示出来** |
| `activate()` 里**没有 `onResize`** | **它完全不支持 resize** —— 浏览器窗口变了，远端 PTY 仍是旧的列宽 |
| 它是**纯字节管道** | 没有地方放「消息类型」 |

> **结论：不用 `addon-attach`，自己写 WS 消息处理。**
> 它适合「把 xterm 接到一个已有的裸字节流」这个窄场景，
> 而 M10 需要 resize 与生命周期控制。
>
> ⚠️ **这是一处「不用现成库」的决定**，理由必须写清：
> **不是「自己写更好」，而是「那个库的能力边界不含我们要的功能」。**
> 代价是我们要自己处理 UTF-8 边界与断线重连（见 4.4）。

### 4.2 帧类型约定：**用 WebSocket 自带的 binary / text 区分**

| 帧类型 | 方向 | 内容 |
|---|---|---|
| **binary** | 双向 | **终端原始字节**（用户按键 / PTY 输出） |
| **text** | 双向 | **控制消息**（JSON） |

**为什么用帧类型而不是「在 payload 里加类型前缀」**：
WebSocket **本来就区分 binary 与 text**（`opcode 0x1` vs `0x2`）。
在 payload 里再加一层前缀等于**把已有的能力重新实现一遍**，
且会让「终端输出恰好以某个字节开头」变成一个歧义。

**为什么终端数据走 binary 而不是 JSON 字符串**：
PTY 输出是**字节流**，一个 UTF-8 字符可能**跨两个 WS 帧**。
若用 JSON 字符串承载，**半个字符无法编码**（JSON 字符串必须是合法 UTF-16）——
这会导致**中文输出偶发乱码**，且**只在特定分包下复现**。
**二进制帧承载原始字节，从根上避开这个问题。**

### 4.3 控制消息（text 帧）

**客户端 → 服务端**：

| `type` | 载荷 | 说明 |
|---|---|---|
| `resize` | `{cols: int, rows: int}` | 终端尺寸变化（xterm 的 `onResize`） |
| `ping` | `{}` | 保活（可选；WS 自带 ping/pong，但浏览器的 `WebSocket` **不暴露 ping**，故应用层补一个） |

**服务端 → 客户端**：

| `type` | 载荷 | 说明 |
|---|---|---|
| `ready` | `{serverName, cols, rows, shell}` | 连接建立、PTY 就绪 |
| `exit` | `{exitCode, signal}` | shell 退出（随后服务端关闭 WS） |
| `error` | `{code, message}` | 错误（**随后关闭**） |
| `pong` | `{}` | 对 `ping` 的应答 |

**示例**：

```json
{"type":"ready","serverName":"prod-web-01","cols":120,"rows":30,"shell":"/bin/bash"}
```

### 4.4 三个必须处理的边界（**都是「不做就会偶发」的那一类**）

| # | 边界 | 处理 |
|---|---|---|
| 1 | **UTF-8 字符跨帧** | 因为终端数据走 **binary 帧**，这个问题**不存在**（字节流原样转发）。**这是选 binary 的主要收益。** |
| 2 | **`resize` 在 PTY 就绪前到达** | 服务端**缓存**最后一次 resize，`ready` 时应用。**丢弃**会让初始尺寸永远是默认值 |
| 3 | **客户端断线时远端 shell 变孤儿** | WS `onClose` **先关 shell 再关 WS**；并设 **30 min 空闲上限**（`00-scope` §2.4）。**反过来做会留下孤儿进程** |

### 4.5 鉴权：一次性票据（`00-scope` D7 / `01-module-design` D6）

```
① POST /api/v1/servers/{id}/terminal-ticket   →  { "ticket": "...", "expiresAt": "..." }
② WS  /ws/servers/{id}/terminal?ticket=...
```

| 项 | 值 |
|---|---|
| 票据有效期 | **60 秒** |
| 一次性 | **取用即删**（Redis `GETDEL`，**原子**） |
| 绑定 | `(tenantId, serverId, userId)` —— **三者全对才有效** |

> ⚠️ **为什么不用 `nexora-token` 直接连 WS**：浏览器的 WebSocket API
> **不能自定义请求头**，因此令牌只能进 query string ——
> 而 query 会进**访问日志、浏览器历史、Referer**（`00-scope` D7）。
> 一次性票据的泄漏窗口是 **60 秒且只能用一次**，代价可接受。
>
> ⚠️ **「取用即删」必须与「校验通过」原子**（`GETDEL`）：
> 若先校验再删，两个并发的 WS 连接可以**同时**通过校验 —— 那就不是一次性了。

---

## 五、二次确认（`confirmed`）

**统一约定**（与 M08 / M09 一致）：

| 项 | 约定 |
|---|---|
| 位置 | **query 参数**（`DELETE` 用）/ **请求体字段**（`POST` 用） |
| 缺失或 `false` | HTTP **428** + `CONFIRMATION_REQUIRED` |
| 为什么 `DELETE` 走 query | 部分客户端与代理**会丢弃 `DELETE` 的 body**（M09 已记录同一取舍） |

**需要二次确认的操作**：

| 操作 | 理由 |
|---|---|
| 删除服务器（**`PROD` 环境**） | 不可逆 |
| 删除分组 / 标签 | 会影响多台服务器 |
| **退役凭据** | 不可逆（`02-domain-model` §3.3） |
| 命令执行（命中 `CONFIRM` 规则） | §58 |
| **确认主机密钥变更** | 这是**安全决策**，不是普通编辑 |

> ⚠️ **「确认主机密钥变更」是上表里唯一「确认的是一个安全判断」的操作**。
> 它的 `confirmed` 语义不是「我知道后果」，而是「**我核对过指纹**」——
> 因此它的请求体要求一个额外的 `fingerprint` 字段，
> 且服务端**校验它与当前看到的指纹一致**（防止「无脑点确认」）。

---

## 六、`ServerTransport` 与 API 的对应

| API | `ServerTransport` 方法 |
|---|---|
| `POST /servers/{id}/connection-test` | `probe()` |
| `POST /servers/{id}/commands` | `execute()` |
| `WS /ws/servers/{id}/terminal` | `openShell()` |
| `GET/POST /servers/{id}/files*` | `openSftp()` |
| （心跳任务，无 API） | `collectMetrics()` |

> ⚠️ **`collectMetrics()` 没有对应的 API** —— 它由**心跳任务**调用，
> 结果落到 `server_metric_sample` 与 `server_port`，通过
> `GET /servers/{id}/metrics` 与 `GET /servers/{id}/ports` 读出来。
> **不提供「手动触发采集」的端点**：那会让「谁在什么时候采的」变得模糊，
> 而指标的价值在于**等间隔**。

---

## 七、下一步

| # | 文件 | 状态 |
|---|---|---|
| 1–4 | `00`–`03` | ✅ |
| 5 | `04-api-contract.md` | ✅ **本稿** |
| 6 | `05-permission-matrix.md` | ⬜（18 个 `server:*` 权限点 + M03 登记清单） |
| 7–10 | `06`–`09` | ⬜ |

### 7.1 本稿的需确认项

| # | 需确认 | 暂定 |
|---|---|---|
| 1 | **WS 用 binary/text 帧区分**（不用 `addon-attach`） | 采用（§四，附源码依据） |
| 2 | **`stderr`/`stdout` 本次响应不脱敏**（审计仍只存摘要） | 采用（§2.7） |
| 3 | **改 `host` 会重置主机密钥信任** | 采用（§2.5） |
| 4 | **确认主机密钥变更需要 `fingerprint` 字段** | 采用（§五） |
