# Nexora_Log　M13　API 契约

> 承接 `00-scope.md`（D1–D10）、`01-module-design.md`（D101–D111）、`02-domain-model.md`、`03-database-design.md`。
> 依据：实施文档 §23（业务与技术）、§44/§45（API 通用约定）、§34（页面）。

---

## 一、通用约定（与 M12 **同源**，逐条只在有差异处注明）

| 项 | 约定 |
|---|---|
| 前缀 | **`/api/v1/log`**（统一前缀） |
| 信封 | `Result<T>`（平台统一，**不另造**） |
| 分页 | `PageResult<T>`（源列表 / 规则列表）——⚠️ **检索结果不用它**（Loki 是游标分页，不是 offset 分页，见 §3.1） |
| 租户 | 从**服务端上下文**取（⚠️ 它也决定 **Loki 的 `X-Scope-OrgID`**——`01` D4：**前端永远传不了**） |
| 鉴权 | `@RequiresPermission`（v1 三个权限点，`00` §七） |
| 高危 | 源的增改、规则的增改 → 走 `CommandSupport.requireConfirmed`（缺 `confirmed` → **428**） |
| 乐观锁 | 走 `version`；冲突 → **409 `LOG_VERSION_CONFLICT`** |
| 时间 | ⚠️ 一律 **ISO-8601 带偏移**（`2026-10-12T04:05:00+08:00`）——**检索的 `from`/`to` 也是**（前端不做字符串拼接） |
| ⭐ **存储降级** | ⚠️⚠️ **Loki 不可达时检索返回 200 + `degradations`**（`impact = LOG_STORAGE_UNAVAILABLE`）——照 M12 容器页的判据（「没部署/挂了」不是「请求的问题」） |
| ⭐ **采集结果是结果** | ⚠️ 「采不到」**不是错误码**——`collect` 返回 **200 + `success:false` + `failureKind`**（照 M12 探测的判据：失败**正是它要回答的东西**） |
| ⭐ **实时跟随 = 轮询** | ⚠️ **不引入 SSE**（平台**没有 SSE 先例**——实测：全仓无 `SseEmitter`/`text/event-stream`；只有 M10 的 WebSocket）。跟随便用**同一个检索端点**：`direction=FORWARD` + `from=<上一批最后一行的时间戳>`，由前端定时器驱动（登记：SSE 是**将来**的增强，不是 v1） |

---

## 二、端点清单（**9 条**——⚠️ 端点 9 由 `07` 增补，编号**追加不重排**）

### 2.1 检索（**1 条**）

| # | 方法 | 路径 | 权限点 | 说明 |
|---|---|---|---|---|
| 1 | `GET` | `/log/search` | `log:view` | 日志检索（也是「实时跟随」的载体——见 §3.1 的 `direction`） |

### 2.2 日志源（**4 条**）

| # | 方法 | 路径 | 权限点 | 高危 | 说明 |
|---|---|---|---|---|---|
| 2 | `GET` | `/log/sources` | `log:view` | | 列表（⚠️ **每行带游标摘要**——否则「源还在、但采不动了」**看不见**） |
| 3 | `POST` | `/log/sources` | `log:source:manage` | **是** | 新建（⚠️ 它决定**平台去目标机读什么**） |
| 4 | `PATCH` | `/log/sources/{id}` | `log:source:manage` | **是** | 修改（含 `enabled` 停用；**`kind` 不可变**——见 §四 错误码 8） |
| 5 | `POST` | `/log/sources/{id}/collect` | `log:source:manage` | | **立即采集一次**（⚠️ **不要** `confirmed`——见 §2.4 的判据） |

⚠️ **没有 `DELETE`**：源**只停用不删除**（`02` §3.2 不变式 5——删了配置，过去的日志就**永远失去「它是什么」**）。
⚠️ **没有「按 id 单条 GET」**：编辑弹窗从**列表行**取（与 M12 同一取舍，如实登记）；
列表行因此**必须带全部配置字段 + 游标摘要**。

### 2.3 日志规则（**3 条**）

| # | 方法 | 路径 | 权限点 | 高危 | 说明 |
|---|---|---|---|---|---|
| 6 | `GET` | `/log/rules` | `log:view` | | 列表（⚠️ 每行**联告警状态**——「这条规则现在响没响」是页面的核心信息） |
| 7 | `POST` | `/log/rules` | `log:rule:manage` | **是** | 新建（⚠️ 静默改变告警行为） |
| 8 | `PATCH` | `/log/rules/{id}` | `log:rule:manage` | **是** | 修改（含 `enabled`） |

⚠️ **没有 `DELETE`**（同源：停用）；**没有行级「确认/静默」端点**（`02` §5.3：v1 不做行级 ack，
冷却在规则级——`00` §七 的权限点因此是 **3 个不是 4 个**）。

### 2.4 ⚠️ `collect` 为什么**不要** `confirmed`（与 M12 探测的差别）

| | M12 的「立即探测」 | **M13 的「立即采集」** |
|---|---|---|
| 风险面 | 对**用户当场输入的新地址**出站（扫描面） | 对**已经过确认的源配置**做一次读取——创建该源时**已经**二次确认过 |
| 判据 | `confirmed` 拦的是「**新**地址的即时出站」 | 同一动作的**重复**不需要每次再确认（照 M10 重启端点**是一次性确认**的同一判据） |

### 2.5 ⚠️ 元数据（**1 条**——`07` 增补，2026-10-12）

| # | 方法 | 路径 | 权限点 | 说明 |
|---|---|---|---|---|
| 9 | `GET` | `/log/limits` | `log:view` | **只读的有效上限**（前端**不硬编码**）：`{ retentionDays, maxSpanHours, maxLimit }` —— 供检索页的时间范围提示与预校验（`07` §7.1 的由来：页面要显示「保留 N 天」而上限在服务端配置里） |

⚠️ **编号<u>追加</u>不重排**：`05` 已引用「04 端点 1 / 2 / 6」——重排会制造两份互相指错的文档（同 M12 `09` 的用例号纪律）。
⚠️ **形状摘自 M12 的 `GET /monitor/metric-kinds`**（「前端不硬编码领域知识」的同一手法）；
三值都从 `LogSettings` 读（缺省 + 夹取纪律照 `02` §八）；⚠️ **M04 不可用 → 缺省值 + WARN**（查询绝不因此失败）。

---

## 三、请求与响应形状（关键端点）

### 3.1 `GET /log/search` —— ⭐ 本模块最核心的端点

**查询参数**：

| 参数 | 必填 | 默认 | 说明 |
|---|---|---|---|
| `serverId` | 否 | — | 按服务器过滤（标签 `server_id`） |
| `sourceId` | 否 | — | 按单个源过滤（标签 `source_id`） |
| `keyword` | 否 | — | 行过滤（`\|=` 或 `\|~`，见 `regex`） |
| `regex` | 否 | `false` | `true` 时 `keyword` 按**正则**解释（服务端 `Pattern` 编译校验——编不过 → 400） |
| `caseSensitive` | 否 | `false` | ⚠️ 大小写**默认不敏感**（运维查日志的常态）——`(?i)` 由**服务端**加 |
| `from` / `to` | **是** | — | ISO-8601 带偏移；⚠️ 校验规则**精确化（2026-10-12，`09` §3.4 的判据）**：**保留期 → 夹紧**（客观事实，用户不能决定它）；**超跨度 / `to < from` → 400**（用户可控的错——拒绝优于静默截断，否则「以为查全了」）；`limit` → **夹紧到 [1, 1000]**（资源边界） |
| `limit` | 否 | `100` | 服务端夹紧（**≤ 1000**） |
| `direction` | 否 | `BACKWARD` | `BACKWARD` = 由新到旧（浏览）；`FORWARD` = 由旧到新（**跟随**） |

⚠️ **三条红线**（`01` D106）：**前端永远传不了 LogQL**；**区间有上限**；**limit 由服务端夹紧**。

**响应**（`data` 部分）：

```json
{
  "lines": [
    {
      "timestamp": "2026-10-12T14:05:03.123456789+08:00",
      "line": "2026-10-12 ... ERROR ...",
      "sourceId": 7,
      "sourceName": "nginx-access"
    }
  ],
  "hasMore": true,
  "nextFrom": "2026-10-12T14:05:03.123456789+08:00"
}
```

- ⚠️ **`nextFrom` = 本批<u>最后一行</u>的时间戳（可能附 `|k` 后缀）**：
  `direction=FORWARD` 的「跟随」把它作为下一轮的 `from`；`BACKWARD` 的翻页把它作为下一轮的 `to`。
  这是 **Loki 的游标分页**在平台侧的形状（**不是 offset 分页**——Loki 不提供 offset）。
  - ⚠️⚠️ **`|k` 后缀（实现期精确化，2026-10-13）**：`k` = 该边界时间戳**已展示**的行数。
    为什么需要：同一纳秒可能有多行，而「丢 `ts==边界`」会**误丢兄弟行**、「全保留」会**重复**；
    `|k` 的语义 = 下一轮**跳过扫描序里前 k 条边界行**、保留其余 —— 两轮合起来恰好覆盖该纳秒的全部行。
    ⚠️ **它是平台内部格式：前端<u>原样回传</u>（不要解析、不要自己拼）**；
    无后缀（用户手填的普通 ISO 时间）= **全新请求**（不做边界跳过）。
  - ⚠️ 平台对外的承诺是**区间含两端**；Loki 的 `query_range` 实际是 **`start` 含、`end` 排他**
    （2026-10-13 实测）——由适配器用 `end = to + 1ns` 补偿（对调用方透明）。
- `sourceName` 由**服务端批量补齐**（一次查源表；不让前端 N+1，也不要求前端先加载全部源）。
- ⚠️ **空结果 = 200 + `lines: []`**（不是 404——「没有匹配的日志」是**世界的状态**）。
- ⚠️ Loki 不可达 → **200 + `lines: []` + `degradations`**（`impact = LOG_STORAGE_UNAVAILABLE`）。

### 3.2 「日志上下文」（**不新增端点**）

点开某一行的「上下文」= 用**同一个** `/log/search` 再查一次：
`sourceId`（锁定同一条流）+ `from = 命中时刻 − 5min` + `to = 命中时刻 + 5min` + `limit = 100`。
⚠️ 如实登记：这是**时间窗**的上下文，**不保证**与命中行「相邻 N 行」
（中间若有未采集/丢弃的时段，窗口内就没有那些行——`02` §九 同族的边界）。

### 3.3 `GET /log/sources` —— 列表（**带游标摘要**）

```json
{
  "records": [
    {
      "id": 7, "serverId": 11, "serverName": "web-01", "name": "nginx-unit", "kind": "SYSTEMD",
      "unitName": "nginx.service", "logPath": null, "containerName": null,
      "intervalSeconds": 60, "enabled": true, "version": 0,
      "cursor": {
        "lastSuccessAt": "2026-10-12T14:04:00+08:00",
        "consecutiveFailures": 0,
        "lastFailureKind": null
      }
    }
  ],
  "page": 1, "pageSize": 20, "total": 1
}
```

⚠️ **`cursor` 子对象**：① `lastSuccessAt` 为 `null` = **从未成功采集过**（不是「很久以前」）；
② `consecutiveFailures > 0` + `lastFailureKind` **成对出现**（`03` §2.2 的库层形状约束保证）。
⚠️ **不回显游标原文**（`__CURSOR` 是内部位置信息，UI 用不到——少一个外泄面，登记）。
⚠️ **`serverName` 由服务端批量补齐**（经 M10 的 `ServerQueryFacade.findByIds` —— 同 `sourceName` 的手法；
**`07` 增补（2026-10-12）**：检索页/源页的服务器下拉要显示**名字**而不是 id——前端**不**跨模块调 M10 的接口）。

### 3.4 `POST /log/sources` / `PATCH /log/sources/{id}`

**请求体**（⚠️ 三个配置字段**按 `kind` 恰好填一个**——`03` §2.1 的库层约束与应用层同源）：

```json
{
  "serverId": 11, "name": "nginx-unit", "kind": "SYSTEMD",
  "unitName": "nginx.service",
  "intervalSeconds": 60,
  "enabled": true,
  "version": 0,
  "confirmed": true
}
```

⚠️ 三处刻意的形状（都照 M12 的教训）：
- **`enabled` 可空**（`PATCH` 时 `null` = **不改**，不是「停用」——`Probe` 的同款）；
- **`version` 仅 `PATCH` 必填**（`POST` 不带）；
- **`confirmed` 缺省 → 428**（不是 400——两者对前端的含义不同）。

### 3.5 `POST /log/sources/{id}/collect` —— 立即采集一次（⚠️ **结果不是错误**）

**响应**（**恒 200**，源不存在才是 404）：

```json
{
  "success": false,
  "linesRead": 0,
  "linesPushed": 0,
  "failureKind": "UNREACHABLE",
  "detail": "服务器不可达（M10: SERVER_UNREACHABLE）"
}
```

| `failureKind` | 何时 |
|---|---|
| `UNREACHABLE` | M10 抛 `SERVER_UNREACHABLE`（502） |
| `TIMEOUT` | M10 抛超时（504） |
| `NO_CREDENTIAL` | M10 抛 `SERVER_CREDENTIAL_NOT_FOUND`（400） |
| `BLOCKED` | M10 抛「命令被拒」（403） |
| `STORAGE_DOWN` | 读到了，但推 Loki 失败（重试后仍失败） |
| `SERVER_GONE` | 服务器不存在（含已软删除）—— ⚠️ 实现期补充（`06` §四 的「空返回」映射） |
| `READ_FAILED` | 命令执行了（拿到了 rc）但该节失败（文件不存在 / journalctl 报错等）—— ⚠️ 实现期补充 |

⚠️ **映射在 M13 侧完成**（把 M10 的异常**收敛成结果**）——`D110` 的落点；
⚠️ 这样做的理由与 M12 探测**逐字相同**：「服务器不存在」是**请求的问题**（404），
而「连不上」是**结果**（`success:false`）——两者**必须分得开**。

### 3.6 `GET /log/rules` —— 列表（**联告警状态**）

```json
{
  "records": [
    {
      "id": 3, "name": "oom-keyword", "sourceId": 7, "sourceName": "nginx-unit",
      "conditionKind": "KEYWORD", "pattern": "OutOfMemory",
      "windowSeconds": 300, "threshold": 3, "severity": "CRITICAL",
      "silenceMinutes": 30, "channels": ["email"],
      "enabled": true, "version": 2,
      "alert": { "state": "FIRING", "firedAt": "2026-10-12T13:50:00+08:00",
                 "resolvedAt": null, "hitCount": 7, "lastNotifiedAt": "2026-10-12T13:50:05+08:00" }
    }
  ],
  "page": 1, "pageSize": 20, "total": 1
}
```

⚠️ **`alert` 为 `null` = 这条规则从未触发过**（`log_alert` 表里没有行）——
不是「已恢复」（已恢复是 `state: "RESOLVED"` + `resolvedAt` 非空）；三者**必须分得开**。

---

## 四、错误码清单（**`LogErrorCode`，14 个**——新建模块从第一天就完整）

| # | 错误码 | HTTP | 触发 |
|---|---|---|---|
| 1 | `LOG_SOURCE_NOT_FOUND` | 404 | 源不存在**或不属于本租户**（⚠️ 刻意不区分） |
| 2 | `LOG_RULE_NOT_FOUND` | 404 | 同上（规则） |
| 3 | `LOG_SOURCE_NAME_DUPLICATE` | 409 | **同一服务器内**源名重复 |
| 4 | `LOG_RULE_NAME_DUPLICATE` | 409 | **租户内**规则名重复 |
| 5 | `LOG_SOURCE_KIND_MISMATCH` | 400 | `kind` 与三个配置字段**不恰好匹配**（`02` §3.2 不变式 1） |
| 6 | `LOG_SOURCE_TARGET_INVALID` | 400 | unit / 路径 / 容器名的**形状或字符集**非法（`02` §3.3 的三个值对象） |
| 7 | `LOG_SOURCE_INTERVAL_INVALID` | 400 | 采集间隔越界（30–3600） |
| 8 | `LOG_SOURCE_KIND_IMMUTABLE` | 400 | ⚠️ **改类型**——**从第一天就有**（M12 的联调教训：`kind` 不可变要**显式拒绝**，不静默忽略） |
| 9 | `LOG_RULE_CONDITION_MISMATCH` | 400 | `conditionKind` 与 `pattern` 不恰好匹配 |
| 10 | `LOG_RULE_PATTERN_INVALID` | 400 | 正则**编译不过** / 超长（512）——⚠️ 存进库会让**每轮评估都崩**（`02` §5.2 不变式 2） |
| 11 | `LOG_RULE_PARAM_INVALID` | 400 | window / threshold / silence 越界（`02` §5.2 的取值表） |
| 12 | `LOG_RULE_CHANNEL_INVALID` | 400 | 渠道为空 / 重复 / 超长 |
| 13 | `LOG_QUERY_INVALID` | 400 | 区间非法（`to < from`）/ 超跨度 / `limit` 越界 / 正则编不过 |
| 14 | `LOG_VERSION_CONFLICT` | 409 | 乐观锁 |

### 4.1 ⚠️ **不做成错误码的四件事**（容易想当然）

| 情形 | 处置 | 为什么 |
|---|---|---|
| **Loki 不可达（检索）** | ✅ 200 + `degradations`（`LOG_STORAGE_UNAVAILABLE`） | 「日志存储挂了」是**世界的状态**——报 4xx/5xx 会让页面把「存储挂了」与「查询写错了」混起来（M12 容器页同一判据） |
| **采集失败**（含服务器不可达/无凭据/命令被拒/推库失败） | ✅ `collect` 的 **`success:false` + `failureKind`** | 「连不上」**正是采集要测的东西**（M12 探测的判据逐字） |
| **没有匹配的日志** | ✅ 200 + `lines: []` | 「没有数据」是**正常结果** |
| **`confirmed` 缺失** | ✅ **428 `CONFIRMATION_REQUIRED`**（**平台码，不新造**） | `MEMORY.md` 4.5：平台已有同义错误码不得新造 |

⚠️ **不定义 `LOG_STORAGE_UNAVAILABLE` 错误码**（它是 `degradations` 的 `impact`——**稳定标识**，前端按它做提示）。

---

## 五、与前端页面的对应（`00` D9 的 3 页）

| 页面 | 端点 | 说明 |
|---|---|---|
| **日志检索** `/logs` | 1 + 2 + **9**（做源/服务器下拉与上限提示） | 时间范围 + 关键字/正则 + 方向；**跟随 = 轮询端点 1**；上限来自端点 9 |
| **日志源** `/logs/sources` | 2 / 3 / 4 / 5 | 列表带**游标摘要**；「立即采集」的结果是**信息条**（不是错误） |
| **日志规则** `/logs/rules` | 6 / 7 / 8 | 列表带**告警状态**；增改走二次确认 |

⚠️ **每个页面必须在 `module.ts` 的 `navItems` 里加一条入口**（`order: 140`，`application.yml` 已注册）——
M12 的教训（4 个页面无入口）已写进记忆，`07` 落地时照做。

---

## 六、与 M12 契约的对照（**复用哪些、刻意不同哪些**）

| 项 | 结论 |
|---|---|
| 信封 / 分页 / 租户 / 鉴权 / 乐观锁 / 时间格式 | ✅ **完全复用**（同一平台约定） |
| 「外部依赖不可用 → 200 + `degradations`」 | ✅ 复用形状（M12 的 cAdvisor → M13 的 Loki） |
| 「动作失败是结果」 | ✅ 复用判据（M12 探测 → M13 采集） |
| **检索的分页** | ⚠️ **不同**：M12 是 offset 分页（PG），M13 是**游标分页**（Loki）——形状在 §3.1 |
| **`confirmed` 的范围** | ⚠️ **不同**：M12 连「立即探测」都要（新地址出站）；M13 的 `collect` **不要**（配置已确认过） |
| **实时跟随** | ⚠️ M12 无此需求；M13 用**轮询**（不引 SSE——平台无先例） |

---

## 七、下一步

`05-permission-matrix.md`（**3 个权限点 × 角色 × M03 四处注册**——照 M12 的清单）→ `06`–`09`。
