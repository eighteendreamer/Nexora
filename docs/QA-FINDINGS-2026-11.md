# 全面测试 · 发现清单（2026-11-03 起）

> **本文只记录，不改代码。** 统一修的时候按编号逐条处理。
> 判定与证据都在这里；探测器在 `scripts/qa/`，**探测器红 ≠ 缺陷**（见 §五）。

**状态**：第一轮已识别 5 项缺陷（SEC-01/02、PERF-01/02、BUG-01）均已于 2026-12-05 修复并补齐单测/架构守卫。

---

## 一、结论速览

| 类别 | 已测 | 缺陷（已修复） | 观察项 | 未测 |
|---|---|---|---|---|
| 安全（SEC） | 37 项 + 高危面 4 项 | **2 → ✅ 已修复**（SEC-01/02，`2823ed7a`） | 4 | 上传 / 细粒度越权 / 状态机 / 审计完整性 |
| 性能（PERF） | 9 端点 + 并发 | **2 → ✅ 已修复**（PERF-01/02，`6731c6e6`） | 1（对照组说明） | 长稳压测 / 万级数据 / 写路径 |
| 功能（BUG） | O-11 落地顺带 | **1 → ✅ 已修复**（BUG-01，`37ea30a3`） | 1（OBS-4） | 归档全流程 |
| UI 布局（UI） | P0/P1/P2 已落地 | — | — | 见 `docs/UI-LAYOUT-REDESIGN.md` |

**当前判断**：
- 安全：横向越权、凭据泄露、注入、路径穿越、登录锁定**六类 0 缺陷**；
  高危面实测后**命令注入不成立**（`shellQuote` 正确），但挖出 **SEC-01 受限 SSRF** 与
  **SEC-02 时间侧信道**（`elapsedMs` 能把 `reason: OTHER` 的统一抵消掉）。
- 性能有两个**确定的** N+1（项目列表 5 次/行、需求列表 3 次/行），
  且**有对照组**（服务器/用户列表 100 条只要 22ms）—— 不是框架问题。

---

## 二、安全（SEC）

### 2.1 已测通过（33 项）

探测器：`scripts/qa/security_probe.py`，命令
`NEXORA_E2E_PASSWORD=... python scripts/qa/security_probe.py`

| 组 | 项 | 结果 |
|---|---|---|
| A 认证 | 无 token / 伪造 token / 篡改 token 末位 / 空 token → 全 **401** | 4/4 |
| B 授权 | 租户身份建租户 / 读平台审计 / 跨租户建号 / 归档租户 0 → 全 **403**；读平台级 provider 列表 → 200（成对，读是租户级） | 5/5 |
| C 泄露 | 登录 / 用户列表 / 服务器 / 凭据 / 数据库连接 / AI provider / 租户详情 —— 键名无 `password`/`plaintext`/`secret`/`apiKey`；404 无堆栈 | 8/8 |
| D 注入 | 存储 key 路径穿越 ×3 → 400；`keyword` SQL 元字符 ×3 → 200 不报错；非数字 id → 400；数据库查询**多语句 → `DATABASE_SQL_NOT_ALLOWED`（只读检查器拦）**；`pg_shadow` → 无权限；跨 schema → 表不存在 | 11/11 |
| E 传输 | 无 CORS 头（不回显任意 Origin）；TRACE → 405；OPTIONS → 200；Server 头无版本 | 5/5 |
| F 登录 | 用户名枚举不可区分（同一个 `401 登录名或密码错误`）；**真实账号第 5 次失败 → 423 锁定** | 2/2 |

**最值得记的一条**：数据库查询端点的多语句被**只读检查器**在应用层拦掉
（`R2 只允许单条语句（实际 2 条）`），不是靠数据库权限兜底 —— 这是对的做法，
因为「靠数据库拒绝 DDL」在超级用户连接下会失效。

### 2.2 观察项（不是缺陷，但要么补要么写进部署清单）

| 编号 | 观察 | 影响 | 建议方向 |
|---|---|---|---|
| **OBS-1** | API 响应缺 `X-Content-Type-Options` / `X-Frame-Options` / `CSP` / `HSTS` | 后端是**纯 JSON API**（`Nexora_App` 无 `addResourceHandlers`，前端由 Vite 构建后单独托管）⇒ **不是后端缺陷**。但这些头该由**前端静态服务器 / Nginx** 加，目前没有部署清单要求 | 补一份「前端部署安全头清单」，或在 `docs/` 的部署章节写明 |
| **OBS-2** | 只有**账号维度**锁定（5 次 / 15 分钟），**没有 IP 维度限流** | 攻击者换账号名即可绕过（对不存在的用户名连打 6 次仍全 401）。真正的防护在网关/反代 | 明确「IP 限流是网关职责」，或加一个基于 IP 的计数 |
| **OBS-3** | 探测器在租户 1 留了一个 `qa-lock-probe` 账号（无角色、固定用户名、幂等） | 无害，但会出现在用户列表里 | 接受；或在 findings 结案时清理 |

### 2.3 测过但**没有**覆盖到的（如实）

- **同租户内的细粒度越权**：只测了「租户 A vs 租户 B」，没测「同一租户里
  `PROJECT_MEMBER` 能不能改别人的项目 / 能不能绕过 `governor`」。这需要多角色夹具。
- **状态机跳过**：如需求「草稿 → 直接已发布」、审批自审（`*_SELF_REVIEW_FORBIDDEN` 已有单测，但没做端到端组合）。
- **审计日志的完整性**：高危操作是否**一定**留痕（不是「有没有审计表」，而是「漏没漏某条路径」）。

### 2.4 高危面：第一轮实测结果（2026-11-03，用 `vxcontrol/kali-linux` 镜像）

镜像本机已有（20.5GB），**没有拉新的**。nmap 需要 `--cap-add=NET_RAW`，
否则报 `exec: /usr/lib/nmap/nmap: Operation not permitted`。

#### 通过的两项（先说不成立的，免得被当成「还没测」）

| 项 | 结论 | 证据 |
|---|---|---|
| **命令注入** | ❌ **不成立** | `LogCommandBuilder.fileSection()` 第一行就是 `String path = shellQuote(source.logPath().value());`，`shellQuote` 是标准 POSIX 单引号转义（`'` → `'\''`）。`logPath` 塞 `; rm -rf /` 只会变成一个文件名 |
| **日志采集读本机文件** | ❌ **不成立** | 采集走 `ServerExecAdapter` → M10 的 `ServerExecutionFacade`，即**在目标服务器上执行**（SSH）。不是平台自己读本地文件 |

#### SEC-01　`host` 不限制内网/元数据地址 ⇒ 受限 SSRF · P2（✅ 已修复 `2823ed7a`）

> **修复落点（2026-12-05）**：新增 `ServerOutboundProperties`（`nexora.server.outbound.block-private-addresses=true` + 可配 `allowed-cidrs` 白名单）与 `ServerOutboundPolicy`（复用 Core `HostResolver` + `OutboundAddressPolicy`，一次解析并校验全部 IP，直连已校验 IP 阻断 DNS 重绑定），在 `SshTransport.openSession` 建立 TCP 连接前拦截；单测 `ServerOutboundPolicyTest` 覆盖 13 组场景。

`HostAddress` 只做格式校验（IPv4/IPv6/域名正则），**没有任何内网/元数据黑名单**。
设计注释里明确知道这个风险（`HostAddress.java:17`：「用户填 `169.254.169.254` 就能让平台去访问它」），
但采取的规避措施是「**不在构造器里做 DNS 解析**」—— 这只解决了「构造时解析」的问题，
**没有解决「填内网地址」的问题**。

实测（租户所有者身份，`POST /servers` + `POST /servers/{id}/connection-test`）：

| 目标 | 建服务器 | `elapsedMs` |
|---|---|---|
| `127.0.0.1:8086`（本系统自己） | ✅ 成功 | **5ms** |
| `127.0.0.1:22` | ✅ 成功 | 2025ms |
| `169.254.169.254:80`（云元数据） | ✅ 成功 | **1ms** |
| `10.255.255.1:22`（黑洞） | ✅ 成功 | **5002ms** |

**危害形态**：攻击面是**SSH 协议**（不是任意 HTTP），所以拿不到云元数据内容 ——
但足以做**内网主机/端口探测**（见 SEC-02）。前提是攻击者是**已认证的租户用户**。

#### SEC-02　`elapsedMs` 构成时间侧信道 · P2（✅ 已修复 `2823ed7a`）

> **修复落点（2026-12-05）**：`ServerConnectionService.testConnection` 对失败探测响应统一返回 `elapsedMs = 0L`（服务端审计日志仍保留真实耗时），前端 `ServerDetailPage.tsx` 在失败且 `elapsedMs <= 0` 时不渲染耗时；单测 `ServerConnectionTestReloadTest` 补齐断言。

`ConnectionTestResponse` 的 `reason` 字段**统一是 `OTHER`**（这是好设计 —— 不泄露具体错误类型），
但它同时返回 **`elapsedMs`**，而实测这个值能清楚区分三类结果：

- **1-5ms** ⇒ 端口有响应但立刻拒绝（RST）
- **~2000ms** ⇒ 端口开放、但对方不是 SSH
- **~5000ms** ⇒ 被过滤 / 无路由（超时）

⇒ 攻击者可以逐 IP/端口调用 `connection-test`，按 `elapsedMs` 画出内网拓扑。
`reason` 的统一被 `elapsedMs` 完全抵消了。

**建议方向**（不改，先记）：
- 最直接：`elapsedMs` 对**失败**结果做**量化/加噪声**（如按 500ms 取整），或干脆不返回；
- 更根本：`HostAddress` 加内网/元数据黑名单（`127.0.0.0/8`、`10/8`、`172.16/12`、
  `192.168/16`、`169.254/16`、`::1`、`fc00::/7`），并允许部署时配置白名单放行；
- ⚠️ 注意「加黑名单」会破坏「管理本机服务器」这种真实场景（e2e 自己就在用
  `127.0.0.1:2222`）⇒ 更合理的是**可配置**：默认拒绝 + 运维显式放行。

#### SEC-03　`logPath` 可读任意路径 · P3（设计权衡，不是缺陷）

`logPath` 不做路径白名单，理论上可以填 `/etc/shadow`。但：
- 命令已正确转义（无注入）；
- 执行位置是**用户自己的服务器**，SSH 凭据也是用户自己的 ⇒ 等价于「用户对自己的机器有 root」；
- 跨租户已被 `cross_tenant` 的 404 断言挡住。

⇒ 这属于**功能允许**，但建议在产品层加一句提示（「请确认路径不含敏感文件」），
而不是加技术限制 —— 技术限制会让「采集 `/var/log/secure`」这类正当用途也被拦。

#### 仍未测

- **文件上传**（M19）：content-type 伪造、`declaredSize` 与实际不符、超大文件；
- **同租户内细粒度越权**（需要多角色夹具）；
- **状态机跳过**与**审计完整性**（高危操作是否一定留痕）。

---

## 三、性能（PERF）

探测器：`scripts/qa/perf_probe.py`（每项 15 次，丢弃 3 次预热；单机单进程，无并发干扰）

### 3.1 基线（2026-11-03，e2e 库 **百级行**）

| 端点 | P50 | P95 | 判断 |
|---|---|---|---|
| 项目列表 `pageSize=1` | 35ms | 54ms | 正常 |
| 项目列表 `pageSize=20` | **177ms** | **720ms** | ⚠️ 慢 |
| 项目列表 `pageSize=100` | **791ms** | **1271ms** | ⚠️ 很慢 |
| 需求列表 `pageSize=20` | 132ms | 154ms | ⚠️ 偏慢 |
| 需求列表 `pageSize=100` | **428ms** | 496ms | ⚠️ 慢 |
| 服务器列表 `pageSize=100` | 24ms | 69ms | 正常（**对照组**） |
| 用户列表 `pageSize=100` | 22ms | 45ms | 正常（**对照组**） |
| 租户详情 / 当前 | 22ms / 12ms | 86ms / 80ms | 正常 |

并发（10 线程 × 5 请求，项目列表 20 条）：50/50 成功，P50 280ms / P95 657ms，
吞吐 ≈ 27.7 req/s —— 没有错误，但**并发下的 P95 与串行 P95 接近**，
说明瓶颈是单请求本身的查询次数，不是连接池。

**关键对照**：服务器/用户列表 100 条只要 22-24ms，而项目列表 100 条要 791ms。
同一个框架、同一个库、同一台机器 ⇒ **不是框架或数据库的问题，是这两个列表的实现问题**。

### 3.1.1 k6 阶梯压测（真并发，与上面的单请求基线互补）

`scripts/qa/k6_load.js`，本机已有镜像 `grafana/k6`（**没有拉新镜像**）。
阶梯：0→10 VU（25s 稳态）→50 VU（25s 稳态）→0，每个迭代打 3 个列表。

| 指标 | 结果 |
|---|---|
| 请求总数 / 失败率 | 7525 / **0.00%** |
| 吞吐 | **90.3 req/s** |
| 迭代完成 | 2508（30.1 iter/s），0 interrupted |
| `projects`（20 条） | avg 266ms / med 287ms / **P95 456ms** / max 911ms |
| 整体 `http_req_duration` | avg 222ms / **P95 428ms** |

**怎么读这个数字**：
- **50 VU 下没有错误、没有超时**，连接池与线程模型是够的 —— 这一条可以放心。
- 但 `projects` 的 **avg 266ms** 说明 PERF-01 的代价是**稳定的高延迟**，不是「并发才暴露」。
  50 VU 的 P95（456ms）甚至**低于**单请求基线的 P95（720ms）——
  因为单请求基线里混着冷连接与首查，而 k6 复用连接。
- ⚠️ 所以「并发没劣化」**不能**读成「性能没问题」：它只说明没有锁竞争，
  N+1 的固定开销仍然在每个请求上付一次。

⚠️ 本轮的 `login_ms` 恒为 0，是脚本瑕疵（登录在 `setup()` 里、`Trend.add()` 只能在
default 里调）。已改为 `console.log` 输出，**不复用这轮的 0 值**。


### 3.2 PERF-01　项目列表 N+1（每行 5 次查询）· P1（✅ 已修复 `6731c6e6`）

> **修复落点（2026-12-05）**：`OrganizationQueryFacade` 新增企业/员工名称批量解析（`findOrganizationNamesByIds` / `findEmployeeNamesByIds`）；`ProjectMemberRepository` / `ProjectCycleRepository` / `ProjectMilestoneRepository` 新增 `GROUP BY project_id` 批量计数；`ProjectAccessGuard.actualRoles()` 单次查出角色映射；`ProjectQueryService.toViews` 全量切为批量查询，单测 `ProjectQueryServiceBatchTest` 验证不触发逐行查询。

`backend/modules/Nexora_Project/src/main/java/com/nexora/project/application/ProjectQueryService.java`
`toViews()`（约 297-315 行）在 `for (Project project : projects)` 里逐行调用：

| # | 调用 | 每行开销 |
|---|---|---|
| 1 | `resolveOrganizationName(...)` → `organizationAdapter.findOrganizationQuietly` | 1 次查询（**无缓存**） |
| 2 | `resolveEmployeeName(...)` → `organizationAdapter.findEmployeeQuietly` | 1 次查询（**无缓存**） |
| 3 | `memberRepository.countByProject(...)` | 1 次 COUNT |
| 4 | `cycleRepository.findByProject(...).size()` | **查出全部实体再取 size** |
| 5 | `milestoneRepository.findByProject(...).size()` | **查出全部实体再取 size** |

⇒ 100 行 = **500 次查询**，且第 4/5 项传回的是实体全集（对象创建 + 网络传输）——
这解释了为什么 100 条要 791ms 而不是几十毫秒。

**建议方向**（不改，先记）：
- 第 3/4/5 项合并成 3 条 `group by project_id` 的批量 COUNT（`Map<Long, Long>`）；
- 第 1/2 项按 `organizationId` / `employeeId` 去重后批量取（同一企业/同一负责人
  在列表里通常重复），或加请求级缓存；
- `findByProject(...).size()` 一律换成 `countByProject(...)` —— 即使不做批量，
  这一步也能省掉「查全量」。

### 3.3 PERF-02　需求列表 N+1（每行 3 次查询）· P1（✅ 已修复 `6731c6e6`）

> **修复落点（2026-12-05）**：`RequirementRepository.countChildrenByParents` 与 `RequirementCommentRepository.countByRequirements` 新增 `GROUP BY` 批量计数，`RequirementQueryService.page` 复用 M02 批量员工姓名接口，单测 `RequirementQueryServiceBatchTest` 验证不触发逐行查询。

`backend/modules/Nexora_Requirement/.../RequirementQueryService.java` `page()`（约 356-372 行）：

- `projectNames` **是批量的**（`projectAdapter.projectNames(tenantId, projectIds)`）—— 这一点做对了，可作为修 PERF-01 的范式；
- 但 `nameOfEmployee(...)`、`requirementRepository.countChildren(...)`、
  `commentRepository.listByRequirement(..., 1, 1).total()` **都在循环里**，每行 3 次。

⇒ 100 行 = **300 次查询**（428ms）。

**建议方向**：与 PERF-01 同构 —— 员工名按 id 去重批量；子需求数与评论数用
`group by requirement_id` 一次拿回。

### 3.4 未测（别把上面的绿当成性能没问题）

- **大数据量**：e2e 库只有百级行。万级行时索引与分页的真实表现未知；
- **长稳压测**：分钟级以上的内存/连接泄漏、GC 行为；
- **前端首屏**：构建体积、路由懒加载、首屏 TTI（属 UI 轮）；
- **写路径**：批量导入、大批量状态流转。

---

## 四、UI 布局合理性（UI）

⏳ 待跑。需要 Vite（5173）+ headless Chrome（CDP 9333）。

计划：对 `docs/UI-PAGE-INVENTORY.md` 里的页面逐个截图，按四条判：
① 表格列过多导致横向滚动/挤压；② 固定宽度在 1280 / 1920 下的溢出；
③ 空态 / 加载态 / 错误态是否都有；④ 表单在窄屏下的换行与按钮可达性。

---

## 四之二、功能缺陷（BUG）—— O-11 落地时顺带挖到的

### BUG-01　归档批次把「操作被拒绝」记成 `FAILED`，丢掉了「已 detach」这个事实 · P1（✅ 已修复 `37ea30a3`）

> **修复落点（2026-12-05）**：`AuditArchiveService.verify` 将状态机校验 `batch.verified(operator)` 前置到文件 I/O 与 `try/catch` 之前（与 `detach`/`purge` 同序），非 `EXPORTED` 批次被拒时不触达存储、不改写原状态；单测 `AuditArchiveServiceTest` 覆盖 `DETACHED`/`PENDING`/`VERIFIED` 拒绝与 `EXPORTED` 真实校验失败记 `FAILED`。

**怎么发现的**：O-11 的 Q9 要放宽 `ck_audit_log_time_order`，V510 只对父表做了
`DROP + ADD CONSTRAINT`，结果发现 `audit.audit_log_2026_09` 仍是 5 分钟。
追下去才看到它不是分区，而是归档残留表；再追归档批次表，看到 4 条 `FAILED`。

**证据**（`audit.audit_archive_batch`）：

| id | status | row_count | failure_reason |
|---|---|---|---|
| 19 | FAILED | 0 | `批次状态为 DETACHED，不允许执行「校验」（要求 EXPORTED）` |
| 18 | FAILED | 0 | 同上 |
| 17 | FAILED | — | `归档目标必须落在归档根目录 … 之内，实际：C:\Users\...\Temp\...` |
| 16 | FAILED | 0 | 同 19 |

**问题**：批次已经处于 `DETACHED`（分区已被摘掉），此时再执行「校验」被状态机拒绝，
而**拒绝被记成了 `FAILED`**。后果有两层：

1. **信息丢失**：`FAILED` 掩盖了「这张表已经 detach 了」这一不可逆事实。
   运维看到 `FAILED` 会去重试归档 —— 而重试必然失败（它已经不是分区了）。
2. **状态机语义混淆**：「业务操作失败（导出/校验不通过）」与「调用顺序不对（状态机拒绝）」
   是两类完全不同的错误，现在都落到 `FAILED`，无法区分。

**当前数据影响**：`audit.audit_log_2026_09` 是 **0 行 / 40 kB**，
`row_count=0` ⇒ **没有丢数据**（当时分区就是空的）。所以这是**语义缺陷**，不是数据事故。

**建议方向**（不改，先记）：
- 状态机拒绝**不应该**改写批次状态 —— 抛异常即可，批次保持 `DETACHED`；
- 若确实需要记「有人试图对 DETACHED 批次执行 verify」，应写**审计日志**而不是改批次状态；
- 顺带：`FAILED` 应该再分一层 `rejected`（调用顺序错）vs `failed`（执行失败），
  否则「哪些批次真的需要人工介入」看不出来。

### OBS-4　归档 detach 后的残留表与分区同名，极易误认

`audit.audit_log_2026_09` 名字和分区一模一样，但 `relkind=r` 且**没有 `inhparent`**
（不是分区）。排查时我第一反应是「ALTER 父表约束没同步到分区」，写了一条 V511 去遍历分区修它 ——
结果修了 0 个，因为**它根本不在分区集合里**。

⇒ **判据**：看到 `audit_log_YYYY_MM` 不能假定它是分区，必须查 `pg_inherits`。
建议归档表改名（如 `audit_archived_2026_09`）或加注释，避免下一个人再踩。

---

## 五、方法说明（为什么这些数字不能过度解读）

1. **探测器 `PASS` 只说明「这一条假设没被推翻」**。第一版 `security_probe.py`
   有三处判据本身是错的，修完才得到上面的数字：
   - 用「不存在的用户名」连打 6 次测限流 ⇒ 锁定是按**账号**累加的，不存在的账号
     永远 401 ⇒ 差点得出「无限流」的错误结论；
   - 把 `hasApiKey` 这个**布尔元信息**判成密钥泄露（按关键词判定）；
   - 把「API 响应没有 CSP」判成后端缺陷（后端根本不托管前端）。
2. **`SKIP` 要能区分「不该测」与「没测到」**。本清单里 OBS-1 是「不该由后端负责」，
   §2.4 是「该测但还没测」—— 两者都不算通过。
3. **0 缺陷不等于安全**。已测的 37 项集中在「横向越权 + 凭据泄露 + 注入」，
   而 §2.4 的 SSRF / 上传 / 命令注入一条都还没碰。
