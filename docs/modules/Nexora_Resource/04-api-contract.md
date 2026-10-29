# Nexora_Resource　M11　API 契约

> 承接前四份。依据：§44（API 规范）/ §45（API 返回规范）/ §40 / §21。
> **URL 前缀**：`/api/v1/`。**响应信封**：`{code, message, data, traceId}`。
> **分页**：`{records, page, pageSize, total}`（与 M06–M10 一致）。

---

## 一、⚠️ 先定一件影响全部端点的事：**发现是异步的，操作是同步的**

### 1.1 实测依据（2026-10-03，读 M10 的代码）

| 事实 | 出处 |
|---|---|
| **`SshTransport.execute` 每次调用都新建一条 SSH 会话** | `SshTransport.java:159-161`：`try (ClientSession session = openSession(spec)) { … }` |
| 连接超时 **10s** | `ServerConnectionSpec.DEFAULT_CONNECT_TIMEOUT` |
| 命令超时默认 **30s**，**硬上限 600s** | `CommandRequest.DEFAULT_TIMEOUT` / `MAX_TIMEOUT` |
| 输出上限默认 **256 KiB**，**硬上限 4 MiB** | `CommandRequest.DEFAULT_MAX_OUTPUT` / `MAX_OUTPUT_LIMIT` |

### 1.2 ⚠️⚠️ 因此发现**必须合成一条命令**（**不能 9 次调用**）

若按 §21 的 9 条命令各调一次 `execute`：

```
9 次 × (TCP + KEX + 认证) ≈ 9 × 200ms–1s  = 1.8s – 9s（顺利时）
最坏：9 × 连接超时 10s                     = 90s（机器半死不活时）
```

**而 M10 的 D7 已经为同一问题给出过答案**（指标采集）：

> **一条复合命令，而不是 N 次往返**。

**采用**：**一条复合发现脚本**（与 M10 的 `METRICS_SCRIPT` 同形），
用 `echo "== <section> =="` 分节，**并逐节回显退出码**。

```sh
echo "== containers =="; docker ps -a --no-trunc --format '…'; echo "rc=$?"
echo "== images ==";     docker images --no-trunc --format '{{json .}}'; echo "rc=$?"
…
```

> ⚠️ **`echo "rc=$?"` 是「逐条状态」的落点**：
> 合成一条命令后，**整条命令的退出码只有一个** ——
> 而 `PARTIAL` 语义（`02-domain-model` §4.2）需要**逐条**的成功/失败。
> 因此每节自己回显退出码，解析层据此判定**该节**的 `status` 与 `failureKind`。
>
> ⚠️ **退出码必须紧跟命令**：写成 `cmd; echo "rc=$?"` 而不是 `cmd\necho "rc=$?"`
> （两者等价，但**不要**在中间插入别的命令，否则 `$?` 变成上一条的）。

### 1.3 ⚠️ 发现**必须异步**（202 + 轮询）

| 理由 | 说明 |
|---|---|
| **超时可能超过代理的超时** | 发现脚本的超时设为 **120s**，而**反向代理的 `proxy_read_timeout` 默认是 60s**。同步请求会在 60s 被代理切断 → 前端看到 **504**，**而发现其实还在跑** |
| **那是最坏的一类失败** | 「请求超时但操作已完成」—— 用户重试会撞上 `uk_discovery_run_running`（409），而他**不知道第一次其实成功了** |
| 有天然的可轮询对象 | `RUNNING` 的轮次（`03-database-design` §3.7 的部分唯一索引）就是「进行中」的状态 |

**采用**：

```
① POST /servers/{serverId}/discovery-runs     → 202 { runId, status: "RUNNING" }
② GET  /discovery-runs/{runId}                → 轮询直到 status ≠ RUNNING
```

### 1.4 ⚠️ 而**容器操作是同步的**

| 判据 | 结论 |
|---|---|
| 一次操作 = **1 条命令**（`docker stop X`） | 1 次连接 + 1 条命令 ≈ 1–2s |
| 超时 | **30s**（M10 的默认值，足够） |
| 会不会超过代理超时 | **不会**（30s < 60s） |
| 用户期望 | 点了「停止」就想看到结果，而不是先去轮询 |

**采用**：**同步**，直接返回执行结果（`{exitCode, stdout, stderr}`）。

> ⚠️ **这个「异步 / 同步」的分界不是随意的**：
> **判据是「这个操作的耗时上限会不会超过基础设施的超时」。**
> 发现：120s > 60s（代理）→ **异步**；
> 操作：30s < 60s → **同步**。
> 与 M10 的 `restart`（202）同源 —— 那次是因为「机器不会立刻回来」，
> 这次是因为「耗时可能超过代理超时」。**理由不同，结论都是异步。**

---

## 二、端点清单（**17 个**）

### 2.1 发现（3 个）

| # | 方法 | 路径 | 权限点 |
|---|---|---|---|
| 1 | POST | `/api/v1/servers/{serverId}/discovery-runs` | `resource:discover` |
| 2 | GET | `/api/v1/servers/{serverId}/discovery-runs` | `resource:view` |
| 3 | GET | `/api/v1/discovery-runs/{runId}` | `resource:view` |

### 2.2 资源读（3 个）

| # | 方法 | 路径 | 权限点 |
|---|---|---|---|
| 4 | GET | `/api/v1/servers/{serverId}/resources` | `resource:view` |
| 5 | GET | `/api/v1/resources/containers?serverId=&state=&keyword=&pageNumber=&pageSize=` | `resource:view` |
| 6 | GET | `/api/v1/resources/applications?serverId=&projectId=&keyword=&pageNumber=&pageSize=` | `resource:view` |

> ⚠️ **`/resources/applications` 是<u>跨服务器</u>的**（与 `/resources/containers` 同形）——
> 「应用」页（§2.5）有一列**「来源（所属服务器）」**，这正说明它跨服务器。
> ⚠️ 与「进程」页（§2.4 明写「必须先选服务器」）刻意不同：
> 进程是**即时快照**、必须实时拉取；而应用是**已落库的观测结果**，可以一次列出。
>
> ⚠️ **`projectId` 非空时是「某个项目下的应用」** ——
> 供项目详情页的「应用」Tab 用（`07-ui-pages` §五 的 `projectTabs`），
> **不新增端点**（同一个端点覆盖两种用法）。
> ⚠️ 「某台服务器上的应用」由第 4 个端点一并返回（`ServerResourceView.applications`），
> 因此**没有** `/servers/{serverId}/applications` 这条路径。

### 2.3 应用与项目的关联（2 个）

| # | 方法 | 路径 | 权限点 |
|---|---|---|---|
| 7 | PUT | `/api/v1/resource-applications/{applicationId}/project` | `resource:link` |
| 8 | DELETE | `/api/v1/resource-applications/{applicationId}/project?version=` | `resource:link` |

### 2.4 容器操作（7 个）

| # | 方法 | 路径 | 权限点 |
|---|---|---|---|
| 9 | POST | `/api/v1/resource-containers/{containerId}/start` | `resource:container:start` |
| 10 | POST | `/api/v1/resource-containers/{containerId}/stop` | `resource:container:stop` |
| 11 | POST | `/api/v1/resource-containers/{containerId}/restart` | `resource:container:restart` |
| 12 | DELETE | `/api/v1/resource-containers/{containerId}?confirmed=` | `resource:container:remove` |
| 13 | POST | `/api/v1/resource-containers/{containerId}/rebuild` | `resource:container:rebuild` |
| 14 | GET | `/api/v1/resource-containers/{containerId}/logs?tail=` | `resource:container:logs` |
| 15 | GET | `/api/v1/resource-containers/{containerId}/inspect` | `resource:container:inspect` |

### 2.5 服务器级（2 个）

| # | 方法 | 路径 | 权限点 |
|---|---|---|---|
| 16 | POST | `/api/v1/servers/{serverId}/clean` | `resource:clean` |
| 17 | GET | `/api/v1/servers/{serverId}/processes?limit=` | `resource:view` |

> ⚠️ **`{containerId}` 是本模块的**行 id**，不是 Docker 的容器 id。**
> 理由：Docker 的 id 是 64 位十六进制，在 URL 里很长且**在审计里读不出是什么**；
> 而行 id 是短整数，且**能反查名字**。
> ⚠️ 这与 M10 的「容器名 vs id」取舍**不矛盾**：那里说的是**拼命令**用名字，
> 这里说的是**URL** 用行 id。**两个问题，两个答案。**

### 2.6 ⚠️ **没有「容器终端」端点**（刻意）

`00-scope.md` §五 第 9 条：`Terminal` 提供的是**宿主机终端**，不是 `docker exec`。
它**复用 M10 的终端页**（`/servers/{serverId}/terminal`），因此 M11 **不需要端点** ——
前端从容器详情页**跳转**过去即可。

> ⚠️ **不做的理由**：`docker exec` 会**绕过 M10 的命令审计** ——
> 审计只记「在宿主机上执行了 `docker exec …`」，**容器里做了什么完全没有记录**。
> 与 M10 的 D8「文件管理不做删除」同一判据：**不让操作绕过审计**。

---

## 三、请求与响应形状

### 3.1 触发发现

**请求**：`POST /servers/{serverId}/discovery-runs`（**无请求体**）

**响应**：**HTTP 202**

```json
{ "runId": 991, "status": "RUNNING", "startedAt": "2026-10-03T04:00:00Z" }
```

**并发时**：HTTP **409** `RESOURCE_DISCOVERY_IN_PROGRESS`

```json
{
  "code": "RESOURCE_DISCOVERY_IN_PROGRESS",
  "message": "这台服务器上已有一次发现在进行中（轮次 991）",
  "data": { "runId": 991, "startedAt": "2026-10-03T04:00:00Z" }
}
```

> ⚠️ **409 的 `data` 里带 `runId`**：前端可以**直接开始轮询那一次**，
> 而不是弹一个「请稍后再试」让用户干等。
> **判据：一个「已经在做了」的响应，应当能让人接着往下走，而不是只能重试。**

### 3.2 轮次详情

`GET /discovery-runs/{runId}`：

```json
{
  "id": 991,
  "serverId": 12,
  "serverName": "prod-web-01",
  "status": "PARTIAL",
  "startedAt": "2026-10-03T04:00:00Z",
  "finishedAt": "2026-10-03T04:00:03Z",
  "triggerSource": "MANUAL",
  "triggeredBy": "zhangsan",
  "counts": {
    "containers": 3, "images": 12, "volumes": 2,
    "networks": 4, "composeProjects": 1, "nginxSites": 2
  },
  "commands": [
    { "key": "containers", "status": "OK", "exitCode": 0, "itemCount": 3, "durationMs": 210 },
    { "key": "nginx", "status": "FAILED", "exitCode": 1, "itemCount": 0,
      "failureKind": "PERMISSION_DENIED",
      "stderrExcerpt": "nginx: [alert] could not open error log file: ..." },
    { "key": "processes", "status": "SKIPPED", "exitCode": null, "itemCount": 0 }
  ],
  "changes": [
    { "resourceType": "CONTAINER", "changeType": "ADDED",
      "naturalKey": "a1b2…", "displayName": "web-1" },
    { "resourceType": "CONTAINER", "changeType": "REMOVED",
      "naturalKey": "c3d4…", "displayName": "web-0" },
    { "resourceType": "CONTAINER", "changeType": "CHANGED",
      "naturalKey": "e5f6…", "displayName": "web-1",
      "changedFields": { "state": { "from": "exited", "to": "running" } } }
  ]
}
```

> ⚠️ **`commands` 里逐条给 `status` 与 `failureKind`**（`02-domain-model` §4.2）——
> 用户看到的不该只是「部分成功」，而是**哪一条失败、为什么**。
> 只给一个 `PARTIAL` 会让用户**无从下手**（「部分成功是什么意思？」）。

> ⚠️ **`changes` 直接内联**（不单独分页）：一轮的变更量是**单机级**的
> （通常几条到几十条）。分页会让「发现完还要再点一次」，
> 而它恰恰是用户最想看的东西。

### 3.3 服务器资源清单

`GET /servers/{serverId}/resources` —— **一次给全部类型**（不按类型分开请求）：

```json
{
  "serverId": 12,
  "lastRunId": 991,
  "lastRunStatus": "PARTIAL",
  "discoveredAt": "2026-10-03T04:00:03Z",
  "applications": [
    { "id": 5, "appKey": "compose:dify", "displayName": "dify",
      "serverId": 12, "serverName": "prod-web-01",
      "projectId": 7, "projectName": "Dify 平台", "confirmedAt": "2026-10-02T08:00:00Z",
      "suggestion": null,
      "containerCount": 9, "version": 4 },
    { "id": 6, "appKey": "container:redis-cache", "displayName": "redis-cache",
      "serverId": 12, "serverName": "prod-web-01",
      "projectId": null, "projectName": null, "confirmedAt": null,
      "suggestion": { "projectId": 9, "projectName": "缓存服务",
                      "reason": "容器名与项目编码 redis-cache 完全相同", "confidence": "HIGH" },
      "containerCount": 1, "version": 1 }
  ],
  "containers": [
    { "containerId": "a1b2…64位", "name": "dify-api-1",
      "imageRef": "langgenius/dify-api:0.15.3",
      "state": "RUNNING", "statusText": "Up 2 days",
      "composeProject": "dify", "composeService": "api",
      "composeWorkingDir": "/opt/dify",
      "publishedPorts": [
        { "hostIp": "0.0.0.0", "hostPort": 5001, "containerPort": 5001,
          "protocol": "tcp", "rawText": "0.0.0.0:5001->5001/tcp" }
      ] }
  ],
  "images": [ … ], "volumes": [ … ], "networks": [ … ],
  "composeProjects": [ … ], "nginxSites": [ … ]
}
```

> ⚠️ **一次给全部类型**（而不是 6 个端点）：详情页要**同时**展示它们，
> 分 6 次请求会让页面**逐块闪烁**，且**6 次请求之间数据可能不一致**
> （比如第 3 次请求时刚好又跑了一轮发现）。
> **判据：同一个页面同时展示的数据，应当来自同一次请求。**

> ⚠️ **`publishedPorts` 里 `hostPort` 与 `containerPort` 都给**（`02-domain-model` §5.5）：
> 实测 `2222->22` 两者**不相等**。只给一个会让用户看到「5001 端口」而不知道
> 「从外面连是哪个」。
>
> ⚠️ **`rawText` 也必须给**：端口范围（`0.0.0.0:2181-2182->2181-2182/tcp`）的
> 机器可读值只取第一个端口，**丢掉范围信息** —— 界面显示必须用 `rawText`。

### ⚠️⚠️ 3.3.1 三处**以实现为准**的形状修正（2026-10-04 回写）

| 项 | 本稿原写 | **实现（以它为准）** | 理由 |
|---|---|---|---|
| 容器的 `id` / `applicationId` | 有 | **没有** | 本模块**直接返回领域读模型** `DiscoveredContainer` —— 它是**观测记录**，身份由 Docker 的 64 位 `containerId` 决定，与「我们库里的行 id」无关。行 id 只在 `GET /resources/containers` 的 `ResourceContainerRef` 里给（操作端点要它） |
| 容器 `state` | `"running"`（小写） | **`"RUNNING"`（大写枚举名）** | `ContainerState` **刻意没有** `@JsonValue`，并有 `ValueObjectJsonShapeTest` 的 `"state":"RUNNING"` 断言守着。⚠️ 而其余枚举（`RunStatus` / `CommandStatus` / …）由后端用 `.code()` 拼成**大写**字符串下发 —— 本来就只有一种形态 |
| 应用 | 无 `serverId` / `serverName` / `version` | **有** | 「应用」页（§2.5）有一列**「来源（所属服务器）」**；`version` 是乐观锁（§3.5 的响应里本来就有它） |

> ⚠️ **`serverName` 在服务器被删掉时是空串而不是 `null`** ——
> 一台机器在两次请求之间消失，不该让整页打不开。
>
> ⚠️ **`projectName` 在 `projectId` 非空时必须有值**：
> 后端为此**按 id 直查项目**，而不是用「可见项目候选集」解析 ——
> 后者有 500 上限且按可见性过滤，会让「别人确认的关联」或「第 501 个项目」
> 表现为「界面显示已确认、但没有项目名」，而那是这一页最要紧的一列。

### 3.4 跨服务器的容器列表

`GET /resources/containers?projectId=&serverId=&state=&keyword=&pageNumber=&pageSize=`

**与 M06–M10 一致的分页参数名**（`pageNumber` **不是** `page`）。
`state` 是**单值**（与 M08/M09/M10 同一处理 —— 多值会被判非法并 400）。

### 3.5 确认 / 取消应用与项目的关联

`PUT /resource-applications/{applicationId}/project`：

```json
{ "projectId": 7, "version": 3 }
```

**响应**：`{ "id": 5, "projectId": 7, "projectName": "Dify 平台", "confirmedAt": "…", "version": 4 }`

`DELETE /resource-applications/{applicationId}/project?version=3`

**响应**：`{ "id": 5, "projectId": null, "projectName": null, "confirmedAt": null, "version": 5 }`

> ⚠️⚠️ **「建议」<u>不出现在这两个端点的响应里</u>** —— 因为它**不落库**
> （`02-domain-model` §3.1：建议是读时现算的纯函数结果）。
> **这两个端点只写「用户的决定」。**
>
> ⚠️ **`suggestion` 只在「未确认」的应用上出现**（`projectId == null` 时）——
> 已确认的应用**不再给建议**（那会是冗余信息，且可能让用户以为「平台想改我的选择」）。
> **判据：一个已经做了决定的字段，不该再显示「建议值」。**
>
> ⚠️ **`DELETE` 也是一个「用户的决定」**（「我确认了它**不属于任何项目**」）——
> 它同样写 `confirmedAt`（而不是把它清空）。
> ⚠️ 但**这与不变式 3 冲突**（`projectId` 非空 ⟺ `confirmedAt` 非空）——
> **修正**：`DELETE` 的语义是「**取消关联**」，它把 `project_id` 与 `confirmed_at`
> **一起清空**（回到「未关联」）。「我确认它不属于任何项目」这个语义
> **在 v1 不表达**（要表达它需要额外一列，见 `02-domain-model` §3.1 的代价表）。

> ⚠️ **`version` 是必须的**（乐观锁）：`ResourceApplication` 是**真聚合**，
> 两个用户同时确认不同项目时，后一个应当收到 409 而不是**静默覆盖**。

### 3.6 容器操作

`POST /resource-containers/{containerId}/start`（无请求体）→ **HTTP 200**

```json
{ "containerId": 101, "action": "START", "exitCode": 0,
  "stdout": "dify-api-1\n", "stderr": "", "durationMs": 812 }
```

**失败**（命令退出码非 0）：**HTTP 502** `RESOURCE_OPERATION_FAILED`

```json
{
  "code": "RESOURCE_OPERATION_FAILED",
  "message": "docker start 失败（退出码 1）",
  "data": { "exitCode": 1, "stderrExcerpt": "Error response from daemon: No such container: …" }
}
```

> ⚠️ **命令失败为什么是 502 而不是 500**：
> 失败的是**被管的机器**（上游），不是平台自己 ——
> 与 M10 的 `SERVER_UNREACHABLE`（502）同源。
> **500 会让用户以为「平台坏了」，而实际是「那台机器上那个容器不见了」。**

#### `DELETE /resource-containers/{containerId}?confirmed=`

⚠️ **必须二次确认**（`confirmed=true`），否则 **428**。

> ⚠️ **`confirmed` 走 query**（与 M10 的删除同源：部分客户端与代理**会丢弃 `DELETE` 的 body**）。

#### `POST /resource-containers/{containerId}/rebuild?confirmed=true`

**它只对来自 Compose 的容器有效**。

⚠️ **`confirmed` 走 query，不是请求体**（2026-10-04 回写）——
本稿原写「`POST` 用请求体字段」，但**实现用的是 query**，与 `DELETE` 一致。
理由同 §五：**把确认标志放在一个位置，前端才不会写两套分支**。

**非 Compose 容器** → **400** `RESOURCE_NOT_COMPOSE_MANAGED`

> ⚠️ **「重建」对非 Compose 容器没有意义**：
> 它需要 `docker compose up -d --force-recreate`，而那需要
> **compose 文件 + 工作目录**（`com.docker.compose.project.working_dir`）。
> 一个 `docker run` 起来的容器**没有这些** —— 对它能做的只有 `docker restart`。
> **给一个做不到的操作返回 400，比让它失败在一个看不懂的 docker 报错上好。**

#### `GET /resource-containers/{containerId}/logs?tail=200`

```json
{ "containerId": 101, "tail": 200, "stdout": "…", "stderr": "", "truncated": false }
```

⚠️ **`tail` 默认 200，上限 2000**（`docker logs --tail N`）。
⚠️ **日志内容可能含敏感信息** → **不进审计**（`01-module-design` D9）。

> ⚠️ **日志不做任何脱敏**（与 M10 的 `stdout`/`stderr` 同源）：
> 那是**用户自己服务的日志**，脱敏会让「看日志」这个功能失效。
> **「日志里不留」与「不还给本人」是两件事。**

#### `GET /resource-containers/{containerId}/inspect`

返回 `docker inspect` 的**原始 JSON**（原样透传）。

> ⚠️ **原样透传而不是解析成结构**：`docker inspect` 的输出有**上百个字段**，
> 且**随版本增删**。解析成结构意味着「每次 Docker 升级都要改代码」，
> 而**用户想看的就是原始输出**（那是他们熟悉的）。
> ⚠️ 但它**可能含环境变量**（`Config.Env`）—— 而环境变量里**可能有密码**。
> **采用**：原样返回（用户自己设的），但**截断到 256 KiB**，且**不进审计**。

### 3.7 服务器级

`POST /servers/{serverId}/clean?confirmed=true`：

⚠️ **`confirmed` 走 query，且<u>没有</u> `targets` 字段**（2026-10-04 回写）——
本稿原写请求体 `{ "confirmed": true, "targets": [...] }`，但**实现不接收它**：
清理执行的是 `docker system prune -f`（**一次清掉未使用的容器 / 网络 / 镜像**），
而不是按 `targets` 分四次调用。

**响应**（与其它操作同形 —— 都是 `OperationOutcome`）：

```json
{ "containerRowId": null, "action": "CLEAN", "exitCode": 0,
  "stdout": "…", "stderr": "", "durationMs": 1234 }
```

> ⚠️ **没有 `reclaimedBytes`**（本稿原写有它）：
> `docker system prune` 的「回收了多少空间」在 **stdout 的自由文本里**
> （`Total reclaimed space: 1.234GB`），而不是一个结构化字段。
> 解析它意味着把界面绑在 Docker 的**文案**上 —— 而那会随版本变。
> **采用**：原样返回 `stdout`，界面按文本展示。

> ⚠️ **`docker system prune` 已经在 M10 的 `CommandPolicy` 里**
> （§58 明列，`CONFIRM`）—— 因此它**自动获得**二次确认，
> **M11 一行策略代码都不用写**（`01-module-design` D6）。
> ⚠️ 但**业务层仍然要求 `confirmed`**：策略层的确认是「防手滑」，
> 业务层的确认是「让用户明确知道要删什么」。

`GET /servers/{serverId}/processes?limit=100`：

```json
{ "serverId": 12, "limit": 100, "truncated": true,
  "processes": [ { "pid": 1234, "user": "root", "command": "/usr/bin/dockerd", "cpuPct": 2.1, "memPct": 3.4 } ] }
```

> ⚠️ **进程不落库**（`00-scope` D6）：它是**按需拉取**的，
> 因为 pid 会复用 + 输出可达数百 KB。
> ⚠️ **`truncated` 必须给**：`ps` 的输出被 `head N` 截断时，
> 用户必须知道「这不是全部」。

#### ⚠️⚠️ 本端点的三处**实现说明**（2026-10-04 补齐）

| # | 说明 |
|---|---|
| 1 | **返回的是结构化的快照，不是 `ps` 的原始文本**。本稿原本就写了这个形状，但**初版实现返回的是原始 `stdout`**（`OperationOutcome`）—— 那样界面上的「CPU% / 内存%」两列**永远填不上**（而界面不报错）。现已按本稿实现（`ProcessParser`）。 |
| 2 | **`cpuPct` / `memPct` 可为 `null`**。`ps` 的某一列缺失或格式不认识时是 `null`，**不是 0** —— 与 `01-module-design` D2「采不到 ≠ 0」同源：`0%` 与「不知道」在界面上是两件事。 |
| 3 | **`truncated` 的判定方式是「多取 1 条」**：实际下发 `head (limit+1)` —— 「正好取到 `limit` 条」**无法区分**「只有这么多」与「被截断了」。那多出来的一条**只用于判断**，不返回给调用方。 |

> ⚠️ **它不是分页结果**：进程不落库，每拉一次都是一份**新的即时快照**，页码没有意义。
> 用 `PageResult` 包装会暗示「可以翻页」，而那是做不到的。

> ⚠️ **命令必须输出 `%cpu` 与 `%mem` 两列**：
> `07-ui-pages` §2.4 的表格是 **PID / 用户 / 命令 / CPU% / 内存%**。
> ⚠️ 初版的命令是 `ps -eo pid,user,comm,args --sort=-%cpu` ——
> 它**按 CPU 排序却不输出 CPU**，因此那两列永远填不上。
> 现行命令：`ps -eo pid,user,%cpu,%mem,args --sort=-%cpu --no-headers | head N`，
> 且**列的顺序即协议**（`ProcessParser` 按位置取值，有守卫测试守着）。

---

## 四、错误码清单

| 错误码 | HTTP | 说明 |
|---|---|---|
| `RESOURCE_NOT_FOUND` | 404 | 资源不存在 |
| `RESOURCE_APPLICATION_NOT_FOUND` | 404 | 应用不存在 |
| `RESOURCE_DISCOVERY_NOT_FOUND` | 404 | 轮次不存在 |
| `RESOURCE_DISCOVERY_IN_PROGRESS` | 409 | **已有一次发现在跑**（`data` 带 `runId`） |
| `RESOURCE_DISCOVERY_FAILED` | 502 | 发现整体失败（0 条命令成功） |
| `RESOURCE_SERVER_UNREACHABLE` | 502 | 服务器不可达（复用 M10 的分类） |
| `RESOURCE_NOT_COMPOSE_MANAGED` | 400 | 非 Compose 容器不能重建 |
| `RESOURCE_OPERATION_FAILED` | 502 | 命令退出码非 0（`data` 带 `exitCode` 与 `stderrExcerpt`） |
| `RESOURCE_OPERATION_TIMEOUT` | 504 | 操作超时 |
| `RESOURCE_UNSAFE_NAME` | 400 | **容器名不匹配白名单**（`01-module-design` D7） |
| `RESOURCE_VERSION_CONFLICT` | 409 | 乐观锁（`data` 带 `{version}`） |
| `RESOURCE_PROJECT_NOT_FOUND` | 400 | 关联的目标项目不存在 |
| `RESOURCE_SERVER_NOT_FOUND` | 404 | 服务器不存在（由 M10 的门面给出） |
| `RESOURCE_DEPENDENCY_UNAVAILABLE` | 503 | **依赖模块运行期故障**（2026-10-29 新增，见 §5.2） |
| `CONFIRMATION_REQUIRED` | 428 | **平台统一码**（`Nexora_Core.ErrorCode`） |

> ⚠️ **最后一行用平台的 `CONFIRMATION_REQUIRED`，不新造 `RESOURCE_` 前缀的版本** ——
> M10 在这一处**踩过**（我新造了 `SERVER_CONFIRMATION_REQUIRED`，
> 而平台早有 `CONFIRMATION_REQUIRED`）。**同一个 428 两个 `code` 会让前端写两套分支。**
> **判据：平台已有同义 code → 复用；没有 → 模块自建。**

### 5.2 M06 适配器的运行期故障处理（2026-10-29，第九十八轮）

**「不可用」有两种**：门面 Bean **缺失**（装配期），以及门面存在但
**调用抛 `DataAccessException`**（运行期）。M06 的
`ProjectQueryFacadeImpl` / `ProjectVisibilityFacadeImpl` **不做异常翻译** ⇒
后者**可达**。此前本模块的 `ProjectFacadeAdapter` **零捕获**，
于是它一路冒到 `GlobalExceptionHandler` 的兜底分支变成 **500**。

| 用途 | 方法 | 失败时 |
|---|---|---|
| **读**：列表页建议候选 | `visibleProjects` | 空列表 + WARN 日志 |
| **读**：已确认关联的项目名 | `projectsByIds` | 空列表 + WARN 日志（界面显示 `#12`） |
| **写判定**：确认关联前校验目标项目 | `requireVisibleProject` | **503** `RESOURCE_DEPENDENCY_UNAVAILABLE`，保留 `cause` |

**为什么写判定必须 503**：`confirmLink` 原本从 `candidates()`（**读路径**）里
捞目标项目。读路径在查询失败时降级为空列表 ⇒「项目模块挂了」被翻成
`RESOURCE_PROJECT_NOT_FOUND`（**400**「关联的目标项目不存在」），
用户会去核对一个本来正确的项目 id，或怀疑自己没有权限。
这与 M08 的 `isTaskWritable`、M09 的 `isRequirementWritable` 是同一条：
**判定入口不能降级**。

**为什么读路径不返回 `degradations`**：本模块的读接口在契约里
**没有**该字段（前端 `api.ts` 亦声明「一个都不带」），设计 §2.10 规定的表现是
「项目名显示 `#12`」。补降级提示属**契约变更**（前端要加渲染位），未做。

**降级方向不越权**：读降级返回**空**候选集（「不给建议」），
绝不放宽为「全部项目」——否则会建议一个用户打不开的项目。

---

## 五、二次确认（`confirmed`）的统一约定

与 M08/M09/M10 一致：

| 项 | 约定 |
|---|---|
| 位置 | `DELETE` 用 **query**；`POST` 用**请求体字段** |
| 缺失或 `false` | HTTP **428** + `CONFIRMATION_REQUIRED` |

**需要二次确认的操作**：

| 操作 | 理由 |
|---|---|
| 删除容器 | 不可逆 |
| 重建容器 | 会**销毁并新建**（有短暂中断） |
| **清理**（clean） | **不可逆且影响面大**（可能删掉别的项目的镜像） |
| **确认主机密钥变更** | ⚠️ **不在这里** —— 那是 M10 的操作 |

---

## 六、⚠️ 本模块**没有**的端点（逐条说明为什么）

| 没有的端点 | 为什么 |
|---|---|
| `POST /servers/{id}/processes/collect` | 进程是**按需拉取**的（GET 即可），不需要「触发采集」 |
| `POST /resource-containers/{id}/exec` | `docker exec` **绕过命令审计**（§2.6） |
| `POST /resource-containers/{id}/terminal` | 同上；终端**复用 M10 的宿主机终端** |
| `POST /resource-containers/{id}/deploy` | **归 M15**（`00-scope` D8） |
| `GET /resources/ports` | 端口**复用 M10 的 `server_port`**（`00-scope` D6），不另开端点 |
| `POST /resource-applications/{id}/auto-link` | 关联**必须人工确认**（`00-scope` D3）—— 一个「自动关联」端点会把它变回「平台替你决定」 |
| `POST /discovery-runs/{id}/cancel` | ⚠️ **做不到**：命令已经在远端跑了，取消只意味着「不等结果」。**给一个做不到的按钮比不给更坏** |

> ⚠️ **最后一行的判据值得记**：
> **「取消」在「已经把请求发出去了」的场景下是一个幻觉** ——
> 我们能做的是「不等它」，而用户会以为「它停了」。
> **宁可没有这个按钮。**

---

## 七、下一步

| # | 文件 | 状态 |
|---|---|---|
| 1–4 | `00`–`03` | ✅ |
| 5 | `04-api-contract.md` | ✅ **本稿** |
| 6 | `05-permission-matrix.md` | ⬜ |
| 7–9 | `06`–`09` | ⬜ |

### 7.1 本稿的需确认项

| # | 需确认 | 暂定 |
|---|---|---|
| 1 | **发现合成一条复合脚本**（§1.2，依据：M10 每次 `execute` 新建连接） | 采用 |
| 2 | **发现异步 202 + 轮询**（§1.3，依据：120s 超时 > 代理 60s） | 采用 |
| 3 | **容器操作同步**（§1.4，依据：30s < 60s） | 采用 |
| 4 | **URL 里的 `{containerId}` 是行 id 而不是 Docker id**（§2.5） | 采用 |
| 5 | **没有「容器终端」与 `docker exec`**（§2.6 / §六） | 采用 |
| 6 | **没有「取消发现」端点**（§六） | 采用 |
| 7 | **409 的 `data` 带 `runId`**（§3.1） | 采用 |
| 8 | **`inspect` 原样透传**（§3.6） | 采用 |

---

## 八、⚠️ 2026-10-04 回写：契约与实现的差异（**逐条已修**）

> 回写依据：**AGENTS.md 信源优先级第 1 条 = 仓库现有代码/配置/测试/脚本**。
> ⚠️ 但**不是「一律以实现为准」** —— 下面区分了两种情况：
> **① 实现是对的、文档错了** → 改文档；
> **② 文档是对的、实现缺了** → 补实现。
> 判反方向会制造新错误（M10 在错误码那一处就判反过）。

### 8.1 文档错了 → 已改文档

| # | 位置 | 原写 | 改为 | 依据 |
|---|---|---|---|---|
| 1 | §3.3 容器的 `id` / `applicationId` | 有 | **没有** | 实现直接返回 `DiscoveredContainer`（观测记录），行 id 只在 `ResourceContainerRef` 里给 |
| 2 | §3.3 容器 `state` | `"running"` | **`"RUNNING"`** | `ContainerState` 无 `@JsonValue`，且 `ValueObjectJsonShapeTest` 已有 `"state":"RUNNING"` 断言 —— **实现是对的，文档错了** |
| 3 | §2.2 #6 应用路径 | `/resources/applications` | 同左，但**补上 `serverId` / `projectId` 参数** | 参数是实现里真实存在的筛选 |
| 4 | §3.6 `rebuild` 的 `confirmed` | 请求体 | **query** | 实现用 query（与 `DELETE` 一致） |
| 5 | §3.7 `clean` 的请求 | 体 `{confirmed, targets}` | **query `confirmed`，无 `targets`** | 实现执行 `docker system prune -f`（一次清三类），不按 targets 分次 |
| 6 | §3.7 `clean` 的响应 | 带 `reclaimedBytes` | **`OperationOutcome`**（无该字段） | 「回收了多少空间」在 stdout 的自由文本里，解析它会绑在 Docker 的**文案**上 |
| 7 | §3.3 应用 | 无 `serverId` / `serverName` | **有**（另补 `version`） | §2.5 的「来源（所属服务器）」列需要它 |
| 8 | §3.4 `ResourceContainerRef` | 多一个 `name` 字段 | **移除** | 它是 `container.name()` 的**转发**（给 Java 拼命令用），不是数据 —— 不加 `@JsonIgnore` 会让响应里同时出现两个同值字段 |

> ⚠️ 第 8 条与下面 8.2 的第 7 条是**同一条规则**：
> **进 JSON 的形状必须<u>恰好</u>是 record 的分量** —— 派生出来的 getter 是「给 Java 调用方用的」，不是数据。

### 8.3 ⚠️ 与 M10 **不一致**的一处：乐观锁「缺 `version` 参数」的状态码

**2026-10-05 由 `ResourceApiIntegrationTest` 发现**（不是缺陷，是**跨模块语义不一致**）：

| 模块 | 实现 | 缺 `version` 时 |
|---|---|---|
| **M10** | `@RequestParam(required = false) Long version` | **409** `SERVER_VERSION_CONFLICT`（落到 `requireVersion(null, …)`，消息「缺少版本号，乐观锁需要它」） |
| **M11** | `@RequestParam Long version`（必填）+ `ConfirmLinkRequest.version` 带 `@NotNull` | **400**（Spring 判「请求不完整」，还没进控制器） |

> ⚠️ **两者各自都自洽** —— M11 的取舍在 `ConfirmLinkRequest` 的 javadoc 里写明
> （「`Long` + `@NotNull` 给的是 **400** 而不是 500」）。
> <p>但**同一个语义给出两个状态码**：前端要为同一件事写两套分支。
> **这是 M10 §4.7 那条教训的同一个形状**（同一语义两处实现）。
>
> **建议**：统一到 **400** —— 「请求不完整」≠「状态冲突」，且它是更严的默认值。
> **本期不改**：改 M10 会动到已交付模块的契约。**已登记 `ROADMAP.md` 的 TD-9。**
>
> ⚠️ **本节只登记，不宣称哪边「错」** —— 判反方向会制造新错误（M10 在错误码那一处就判反过）。

### 8.2 实现缺了 → 已补实现

| # | 缺口 | 症状（**都不报错**） | 修法 |
|---|---|---|---|
| 1 | **`ProcessParser` 不存在** | 进程页的「CPU% / 内存%」两列**永远填不上**（后端返回原始文本）；且 `09-test-plan` 用例 47–50 无对应实现 | 新增 `ProcessParser` + `ProcessEntry` + `ProcessListView`；命令补 `%cpu,%mem` 两列 |
| 2 | **`GET /resources/applications` 不存在** | 「应用」页（本模块最有价值的一页）无法跨服务器展示；契约 §2.2 承诺的端点缺失 | 新增该端点（`listByTenant` + `countByTenant`），并支持 `projectId` 供项目 Tab 用 |
| 3 | **409 的 `data` 不带 `{version}`** | 前端只能整页重载，无法就地重试（契约 §四承诺了它） | `ResourceWriteSupport.requireVersion` 带上 `ConflictSnapshot`；⚠️ 它此前是**死代码**，而调用方自己写了一份**不带 data** 的 |
| 4 | **`ps` 命令有两份定义** | 改了其中一份另一份不跟着变 → 「发现里跑的命令与进程页跑的不是同一条」 | 抽成 `DiscoveryCommandCatalog.processesCommand(int)` |
| 5 | **`ApplicationView.projectName` 恒为 `null`** | 「所属项目」列**显示不出项目名**（只能显示一个 id） | 装配时填上；⚠️ 已确认的关联走 `projectsByIds` **按 id 直查**（候选集有 500 上限且按可见性过滤） |
| 6 | **`confirmLink` / `unlink` 返回 `containerCount: 0`** | 确认关联后那一行**被擦成 0 个容器** | 返回前重新算容器数 |
| 7 | **`published_ports` 的 jsonb 往返<u>永远失败</u>**（2026-10-05 由集成测试抓到） | `PublishedPort.isExposedOnly()` 被 Jackson 当成属性 → 序列化多出 `exposedOnly` → **record 反序列化不认它** → 仓储 catch 成空列表 → **所有容器的端口列在界面上永远是空的**，且日志里一个字都没有 | 给派生 getter 加 `@JsonIgnore`（`PublishedPort` / `DiscoveredContainer` / `ResourceContainerRef`）；`fromJsonList` 失败时**记 WARN**；补 `ValueObjectJsonShapeTest` 断言「JSON 键恰好等于 record 分量」 |

> ⚠️ **这一节的共同教训**：上面 7 条**全部通过了构建、Checkstyle 与单测** ——
> 它们是**静默缺陷**（`01-module-design` 的 D1/D2 之外的另一类）。
> **判据（已写入项目记忆）：构建通过 + 抽查代码不足以判定功能可用；
> 必须补「真实调用一次主流程并断言可观察结果」的集成测试。**
>
> ⚠️ **第 7 条是最好的例证**：它**只能**由「写进去 → 读出来 → 断言内容」的集成测试发现 ——
> 纯函数单测（{@code PortParser}）全绿，因为它根本不经过 jsonb 列。
> **它属于 M04「jsonb 列用 varchar 写」同一家族：约束/类型层面的缺陷，只有真写一条才暴露。**
