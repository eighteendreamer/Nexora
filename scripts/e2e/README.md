# scripts/e2e —— 真实前后端联调脚本

这些脚本**不是单测**。它们打真实 HTTP、真库（`nexora_e2e`）、真 Flyway 迁移、真对象存储，
有的还开真浏览器。单测证明不了「前后端真的接上了」，这里能。

> 迁入日期 2026-11-01。此前它们住在 `.workbuddy-ai/e2e/`，而 `.workbuddy-ai/` 被
> `.gitignore` 忽略 ⇒ **一个文件都没进过版本控制**，换台机器就全丢。
> 迁入前先删掉了 13 处明文口令回退值（见下「口令」）。
>
> **2026-11-02 补迁**：最后 **12 个浏览器脚本**（`e2e-all` / `e2e-m11` / `e2e-m12` /
> `e2e-m13` / `e2e-m17` / `e2e-m20` / `ui-check` / `ui-main` / `ui-nav` / `ui-sweep` /
> `ui-write` / `ui-write2`）+ 夹具 `cadvisor-stub.mjs` 也已迁入。
> ⚠️ 它们此前不能迁，是因为 `e2e-m12` / `e2e-m13` / `e2e-m17` **硬编码了明文口令** ——
> 已改为读 `NEXORA_E2E_PASSWORD`（与 Python 脚本同一个变量）。
> 现状：**20 py + 19 mjs + 8 sql = 47 个文件**。

## 一、前置（三条，缺一条脚本就会以「连不上」失败）

| # | 前置 | 说明 |
|---|---|---|
| 1 | 后端在 **8086**，连 `nexora_e2e` 库 | `BASE = http://127.0.0.1:8086/api/v1`。**不是** `nexora`（那是开发库，脚本会往里写测试数据） |
| 2 | 环境变量 `NEXORA_E2E_PASSWORD` | 见下节。**没有默认值**，缺了直接退出 |
| 3 | 从**仓库根目录**运行 | 脚本用相对路径（`.workbuddy-ai/e2e-state/`），换目录跑会找不到文件 |

浏览器类脚本（`*.mjs`）另需：前端在 **5173**、本机 Chrome 可被 CDP 驱动。

## 二、口令：只从环境变量读，**没有默认值**

```bash
export NEXORA_E2E_PASSWORD='...'      # 本机夹具口令见 .workbuddy-ai/e2e-credentials.md
python scripts/e2e/full_chain_smoke.py
```

缺了会**明确报错退出**，而不是回退到某个内置默认值：

```
缺少环境变量 NEXORA_E2E_PASSWORD —— 口令不再内置。
```

⚠️ 为什么这么严：本目录已纳入版本控制，任何回退默认值都等于把口令硬编码进仓库。
迁入前那 13 处 `os.environ.get("NEXORA_E2E_PASSWORD", "<明文>")` 就是这个问题 ——
`.gitignore` 曾把它们挡住了，而**移进版本控制的那一天，挡板就没了**。

例外：`--list` 不需要口令（它只打印段名、不连后端）。

### 另一处「口令」：本地 PG 超级用户 `postgres/postgres`

`concurrency_smoke.py` / `cross_tenant_smoke.py` / `full_chain_smoke.py` 里各有 1 处
`"password": "postgres"` —— 那是建 M17 数据库连接时用的**本地容器超级用户**，
与 `application.yml` 的 `${NEXORA_DB_PASSWORD:postgres}` 默认值、`scripts/m17-demo-fixture.sh`
的 `PGPASSWORD=postgres` 是同一个东西，**不是**上面那个应用口令。
若你本地 `bigdata-major` 改过 PG 口令，这 3 处要一起改。

## 三、运行态文件不在本目录

`token.txt`、`login.json`（登录响应里有**活 token**）、`fixtures.json`、`runners.json`、
`routes.txt`、`ui-nav-*.log` 都在 **`.workbuddy-ai/e2e-state/`**，不在 `scripts/e2e/`。

理由：`.gitignore` 是**能被 `git add -f` 绕过**的守卫；目录在版本控制树之外则绕不过。
所以 `scripts/e2e/` 里永远不会有凭据或运行态文件。

`token.txt` 由登录步骤写入（M15/M16/M18 与 `cicd_*.py` 读它）：

```bash
curl -s --noproxy '*' -X POST http://127.0.0.1:8086/api/v1/iam/auth/login \
  -H 'Content-Type: application/json' -H 'X-Tenant-Id: 1' \
  -d "{\"username\":\"notify\",\"password\":\"$NEXORA_E2E_PASSWORD\"}" \
  | python -c "import json,sys;print(json.load(sys.stdin)['data']['token'])" \
  > .workbuddy-ai/e2e-state/token.txt
```

## 四、脚本清单

### 跨模块 / 全链路

| 文件 | 覆盖 |
|---|---|
| `full_chain_smoke.py` | 一条业务链走完 **24 个模块**的接缝（24 段 / 159 项断言，约 15–30 秒） |
| `concurrency_smoke.py` | **同时**发两个相同意图的请求，验证「只有一个能成功」这类防线（7 段 / 36 项） |
| `cross_tenant_smoke.py` | 别的租户的 id 必须一律 **404**，而不是 200 / 403 / 500（11 段 / 48 项；加 `--expect-reuse` 为 49 项） |
| `o68_owner_scope_regression.py` | O-68 回归：租户所有者的权限集里**不含任何** `模块:platform:动作`，且碰不到别的租户（6 段 / 17 项）。⚠️ 与 `cross_tenant_smoke` 的分工：后者验**运行期** 404，本脚本验**编码归属** —— O-68 的守卫逻辑本身没错，错的是「它判成了平台级」 |
| `pagination_and_size_smoke.py` | 大数据量与分页边界（8 段 / 29 项） |

### 单模块深链路

| 文件 | 覆盖 |
|---|---|
| `organization_deep_smoke.py` | M02/M03：部门移动 → 子树重建 → 数据范围（5 段 / 18 项） |
| `organization_event_smoke.py` | M02 事件链：停用企业 → 其下项目**仍然**可用（**O-60 结案口径**，5 段 / 12 项） |
| `iam_role_deep_smoke.py` | M03：角色写链（权限绑定 / 菜单绑定 / 继承）（6 段 / 28 项） |
| `audit_deep_smoke.py` | M05：归档生命周期 + 平台级审计 + 统计（**7 段 / 20 项**）。⚠️ 归档段需要**已过在线保留期**的分区 —— 默认保留期 180 天，而 e2e 库里最早分区只有 32 天 ⇒ 要用 `NEXORA_AUDIT_RETENTION_ONLINE_DAYS=20` 启动后端才能跑到（脚本读**同一个变量**，见坑 6） |
| `task_deep_smoke.py` | M08：评论 / 附件 / 树 / 字段 / 看板 / 变更（8 段 / 39 项） |
| `monitor_alert_smoke.py` | M12 → M20：规则 → 评估 → 告警实例 → 确认/静默 → 恢复（7 段 / 17 项，**要等两轮调度**，约 90–200 秒） |
| `notification_smoke.py` | 三个生产者（M12/M14/M15）→ M20 `sendByEvent`（7 段 / 28 项） |
| `m15_smoke.py` | M15 部署（重点：异步执行链） |
| `m16_smoke.py` | M16 制品（真 Flyway 实跑 `V1600`） |
| `m18_smoke.py` | M18 报表（M17 门面真连 `nexora_m17_demo`） |
| `m21_smoke.py` | M21 计费：商品→套餐→订阅→出账→用券→开单→支付→退款累计→用量→取消（31 项） |
| `m22_smoke.py` | M22 AI（**本地假上游**按 JSON Schema 属性名分辨三种用途，28 项） |

### M14 CI/CD 三段（有顺序）

| 文件 | 覆盖 |
|---|---|
| `cicd_fixtures.py` | 准备夹具（仓库 + 流水线 + 一次运行），**不清理** |
| `cicd_chain.py` | 真实调用主流程并断言可观察结果 |
| `cicd_cleanup.py` | 清理夹具（仓库 / 流水线 / 变量 / 秘密） |

### 浏览器（`*.mjs`，需前端 5173 + Chrome）

| 文件 | 覆盖 |
|---|---|
| `app_sweep.mjs` | 整站巡检：逐个导航路由打开页面，记录白屏与控制台 error |
| `m08_task_write.mjs` | 真实浏览器点「新建任务」并确认真的落库 |
| `m09_testcase_write.mjs` | 真实浏览器新建用例并确认真的落库 |
| `m22_ui_ai_draft.mjs` | M18「AI 起草」按钮 → 生成 → 表单被预填 |
| `m23_ui_chain.mjs` | M23 插件页：登记 → 校验 → 登记为可用 → 扩展点 +1 |
| `ui-repo-token.mjs` | M14 新建仓库 → webhook token 一次性回显 → 关闭后不再可见 |
| `e2e-all.mjs` | 通用全模块联调：登录 → 枚举侧栏**全部**链接 → 逐条导航 → 报告渲染/网络/文案问题 | 口令走 argv（会进 shell history） |
| `e2e-m11.mjs` | M11/M10 页面逐条导航 | 同上 |
| `e2e-m12.mjs` | M12 监控：总览 / 指标 / 探测项写流程 / 规则写流程 / 告警 / 容器（**分 phase 传参**） | **✅ 三阶段全绿（2026-11-03）**：`main` 21 项 / `alerts` 4 项 / `containers` 6 项。`containers` 需 `cadvisor-stub.mjs`（:18091）+ 租户配置 `nexora.monitor.cadvisor.port=18091` |
| `e2e-m13.mjs` | M13 日志：源 / 规则 / 检索 | — |
| `e2e-m17.mjs` | M17 数据库：连接 / 只读查询 | 需一个可用的只读库连接 |
| `e2e-m20.mjs` | M20 通知：管理页三 Tab / 铃铛 / 偏好 / 收件箱闭环 | — |
| `ui-check.mjs` | 通用联调：导航 + 渲染 + 网络 | 口令走 argv |
| `ui-nav.mjs` | 在已登录浏览器里导航到指定路径，dump 文本 + 网络问题 | — |
| `ui-sweep.mjs` | 逐条加载前端路由，报告渲染状态 / 异常 / 4xx-5xx / 页面签名 | 路由清单从文件读（默认 `/tmp/routes.txt`） |
| `ui-write.mjs` | 真实浏览器「新建需求」→ 提交 → 列表出现新行 | 口令走 argv |
| `ui-main.mjs` | 打印若干路由的「主内容区」文本（跳过侧栏），判断空页是否真坏了 | ✅ 2026-11-02 修：baseUrl 改成参数（默认 `localhost:5173`），并显式拦住 `127.0.0.1` |
| `ui-write2.mjs` | 真实浏览器「新建项目」 | ✅ 2026-11-02 修：同上；⚠️ 参数顺序因此变成 `(BASE, TENANT, USER, PASS)` |
| `cadvisor-stub.mjs` | M12 容器页的假 cadvisor 上游（:18091） | **夹具**，不是测试脚本 |

> ⚠️ **口令一律从 `NEXORA_E2E_PASSWORD` 读**（2026-11-02 起）。
> 此前 `e2e-m12` / `e2e-m13` / `e2e-m17` **硬编码了明文口令** —— 这正是它们长期
> 留在 `.workbuddy-ai/`（被 gitignore）**不能纳管**的原因。现在与 Python 脚本
> **同一个变量**，缺失即 `exit 2` 并打印怎么设。
>
> ⚠️ 这些脚本**都不进 CI**：要「后端 + 真库 + 前端 dev server + headless Chrome」四件套，
> 且 `baseUrl` 必须用 `localhost`（Vite 只监听 IPv6，写 `127.0.0.1` 会 `ERR_CONNECTION_REFUSED`）。

### 浏览器脚本：实跑基线（2026-11-02，**首次全量实跑**）

起法（三个常驻进程，跑完即停）：

```bash
# 1) 后端 8086（配齐 storage + 审计保留期）
# 2) 前端 npm run dev（5173）
# 3) Chrome：chrome.exe --headless=new --remote-debugging-port=9333 \
#      --user-data-dir=<repo>/.workbuddy-ai/chrome-profile --window-size=1600,1000 about:blank
# 4) M12 另需桩：node scripts/e2e/cadvisor-stub.mjs（18091）
```

| 脚本 | 结果 | 说明 |
|---|---|---|
| `ui-check.mjs` | **✅ 通过** | 登录 + 60+ 导航项；仅 `favicon.ico` 404（无害） |
| `app_sweep.mjs` | **✅ 57 个路由 0 问题** | 全部渲染正常、无 4xx/5xx、无 console error |
| `e2e-all.mjs` | **✅ 80 条路由全部无问题** | BFS 含页内链接 |
| `ui-main.mjs` | **✅ 跑通** | 3 个路由的主内容区文本；⚠️ `projects/1/*` 是 404（项目 1 不在库里，属数据假设） |
| `ui-sweep.mjs` | **✅ 15 / 15** | ⚠️ 修了 `/tmp/routes.txt` 默认值（Windows 上被转成 `G:\tmp\...`，`ENOENT`） |
| `ui-write.mjs` | **✅ 通过** | 新需求出现、无异常、无 4xx/5xx |
| `ui-write2.mjs` | **✅ 通过** | 项目 156 → 157；⚠️ 2 条 React「受控/非受控切换」console.error（**真实前端缺陷，未修**） |
| `e2e-m11.mjs` | **✅ 全部通过** | M11/M10 页面逐条导航 |
| `e2e-m20.mjs` | **✅ 全部通过** | 管理页三 Tab / 铃铛 / 偏好 / 收件箱 |
| `e2e-m13.mjs` | **✅ 全部通过** | ① 6 条 + ② 8 条 + ③ 2 条 + ④ 4 条。修了 4 处（见下），③ 的红根因是 **radix 下拉在滚动容器里坐标失效** |
| `e2e-m17.mjs` | **✅ 全部通过** | ①–⑦ 全绿。修了 3 处：分页假设、radix 下拉坐标、**连接下拉只取 20 条**（真缺陷，见下） |
| `e2e-m12.mjs` | **⚠️ ③ 绿；①② 红 + 中断** | ①② 依赖「在线且有采样的服务器」（当前库里服务器全离线）；③ 网络有 `409 /monitor/probes` |

### ⚠️ 实跑挖出并修掉的（5 处，都在脚本侧，除第 1 条）

1. **`useLatestSample` 返回 `undefined` ⇒ React Query 抛错**（**这是真缺陷，已修**）：
   后端「没有任何采样」时信封里**没有 `data` 字段**，而 `api.get` 直接取 `payload.data`
   ⇒ `undefined` ⇒ 浏览器 `console.error: Query data cannot be undefined`。
   ⇒ queryFn 兜底 `?? null`（「没有采样」是**有效答案**）；补 2 条测试 + 变异验证
   （去掉兜底 → 报错文本与浏览器里一致）。
2. **`ui-sweep` 的 `/tmp/routes.txt` 默认值**：Git Bash 把 `/tmp` 转成 `G:\tmp` ⇒ `ENOENT`。
   ⇒ 改成**不给默认值**（坏默认值比没有默认值更糟）。
3. **`e2e-m13` 的 `e2e-container-01` 是一个未声明的隐藏夹具**（库里不存在）⇒
   下拉选不中 → 表单校验不过 → 点「创建」没反应 →
   **看起来像前端缺二次确认**。⇒ 改成「取第一个可用服务器」，一个都没有时明确报错。
4. **新建的行在最后一页**（`m13` / `m17`）：各模块列表普遍按 **id 升序**（`ID.asc()` 是
   项目的一致选择，Task 4:1 / Server 3:1 / Notification 6:2 / Monitor 3:3）⇒
   **新建的在最后一页**，第一页里看不到。⇒ 加 `gotoLastPage()` 翻过去再判。
5. **`e2e-m13` 的 `mainText` 截断到 6000 字符**：列表变长后新行落在截断外 ⇒
   「行未出现」判红，**而库里明明已建成**（实测 id=52 存在）。⇒ 放到 20000。

> ⚠️ **这 5 条的共同形态**：「脚本的红」有三种来源 —— **真缺陷**（第 1 条）、
> **坏默认值**（第 2 条）、**未声明的夹具/分页假设**（第 3–5 条）。
> 判红之前先问「它假设了什么」，比直接读产品代码快得多。

### 第二轮（2026-11-02 晚）：把 `m13` / `m17` 从「中断」推到全绿

两个脚本各修了 3–4 处，根因是**两个新的**形态：

| # | 形态 | 表现 | 修法 |
|---|---|---|---|
| 6 | **radix 下拉在滚动容器里坐标失效** | `selectRadix` 用真实鼠标坐标点选项；目标在列表底部、需 `scrollIntoView`，而「先算坐标、再点」在滚动后必然偏 ⇒ **点了但没选中** ⇒ 表单校验不过 ⇒ 点「创建」没反应 ⇒ **看起来像前端缺二次确认** | 改成对目标 option **直接派发指针事件**，并**验证选中**（trigger 文本要变成选项名） |
| 7 | **下拉复用列表页查询（只取 20 条）** | `Schema 浏览 / SQL 查询 / 查询历史` 三个页面的连接下拉都 `useDatabaseConnections(1)` ⇒ 列表按 id 升序、**新建的在最后一页** ⇒ 下拉里看不到 | 新增 `useConnectionOptions()`（`pageSize: 100`，与 M13 规则页同一手法） |
| 8 | **堆叠弹窗的 DOM 顺序不保证** | `clickInLastDialog` 取「最后一个 dialog」，而确认框可能渲染在表单框**之前** ⇒ 找不到「确认创建」 | 找不到时**回退到「所有 dialog」** |

⚠️ 第 6 条的红因最会骗人：它让 `m13` 的 ③ 段报「找不到弹窗按钮『确认创建』」，
**指向的是前端二次确认**，而真正的原因是「下拉没选中」。

### 库层探针（`*.sql`，不经后端）

用 `psql` 直接跑：把迁移里的 DDL 复制到**临时 schema**（`m15probe` / `plgprobe` / …），
逐条验「合法插入必须成功 / 非法插入必须被拒」，最后断言 `mismatches = 0`。

```bash
docker exec -i bigdata-major psql -U postgres -d nexora_e2e -f - < scripts/e2e/m22_probe.sql
```

| 文件 | 覆盖 |
|---|---|
| `m15_probe.sql` + `m15_probe_body.sql` | M15 核心表闸门（body 是被 `\i` 引入的片段） |
| `m16_probe.sql` | M16 核心表 |
| `m18_probe.sql` | M18 核心表 |
| `m21_probe.sql` | M21 核心表 |
| `m22_probe.sql` | M22 的 5 条库层闸门 + 反向用例 |
| `m23_probe.sql` | M23 的 8 条库层闸门 + 反向用例 |
| `m21_grant.sql` | M21 冒烟的**前置诊断 / 补授权**（先跑诊断，按提示决定要不要补） |

## 五、通用参数

| 参数 | 说明 | 哪些脚本支持 |
|---|---|---|
| `--list` | 列出所有段名与一句话说明，**不连后端、不需要口令** | 11 个：`full_chain` / `concurrency` / `cross_tenant` / `pagination_and_size` / `organization_deep` / `organization_event` / `iam_role_deep` / `audit_deep` / `task_deep` / `monitor_alert` / `notification` |
| `--only S4,S5` | 只跑指定段（逗号分隔） | 同上 11 个 |
| `--expect-reuse` | **幂等判据**：断言「本轮新建 0 项」。第二次跑必带 —— 跑一次永远证明不了幂等 | 仅 `cross_tenant` |

`m15` / `m16` / `m18` / `m21` / `m22` 与 `cicd_*` **不支持** `--list` / `--only`（整条链一次跑完）。

## 六、新增脚本的约定

1. 口令只从 `NEXORA_E2E_PASSWORD` 读，**不写默认值**；缺失即 `raise SystemExit(...)`，
   `--list` 走例外分支。
2. 支持 `--list`（段名 + **一句话**），否则「跑一半才发现段名写错」。
   ⚠️ 实现上必须写成 `{f.__doc__.splitlines()[0] if f.__doc__ else ''}` ——
   段函数的多行 docstring 会把列表撑开（2026-11-01 实测：5 个段打出 8 行）。
   判据：**`--list` 的输出行数 == 该文件 `@section` 的数量**。
3. 自己建 `urllib.request.build_opener(ProxyHandler({}))` —— 本机有 HTTP 代理时，
   不加这个会把 `127.0.0.1` 也送进代理，症状是莫名其妙的 502。
4. 数据带时间戳后缀，**不删共享数据**（平台级商品/套餐删了会影响别的手工验证）。
5. 脚本写清楚**前置**与**它证明什么**：本目录的脚本是「唯一能证明前后端接上了」的资产，
   读者拿到它时没有上下文。

## 七、最近一次实测（2026-11-01，后端 8086 + `nexora_e2e`）

### 库层探针：6/6 全绿（173 条闸门判定，0 不匹配）

| 探针 | 用例数 | 不匹配 |
|---|---|---|
| `m15_probe.sql` | 52 | 0 |
| `m16_probe.sql` | 25 | 0 |
| `m18_probe.sql` | 26 | 0 |
| `m21_probe.sql` | 29 | 0 |
| `m22_probe.sql` | 24 | 0 |
| `m23_probe.sql` | 17 | 0 |

跑法：`docker exec -i bigdata-major psql -U postgres -d nexora_e2e -f - < scripts/e2e/<file>.sql`
（每个探针开头 `DROP SCHEMA IF EXISTS`，可反复跑）。

### HTTP 脚本：**配齐环境（对象存储 + Loki + 审计保留期）后 17 个全绿**

| 脚本 | 结果 | 说明 |
|---|---|---|
| `organization_deep_smoke.py` | **18 / 0** | 全绿 |
| `organization_event_smoke.py` | **13 / 0** | 全绿（**口径已于 2026-11-01 翻转**：O-60 结案为「停用只挡新开通、不冻结存量」⇒ E2 从「应当不可用」的 GAP 改为「仍然可用」的硬断言，`known_gap()` 通道已删。**13 = 原 12 + 原 GAP 那一条**） |
| `pagination_and_size_smoke.py` | **29 / 0** | 全绿 |
| `notification_smoke.py` | **31 / 0** | 全绿 |
| `m16_smoke.py` | **47 / 47** | 全绿 |
| `m18_smoke.py` | **26 / 26** | 全绿 |
| `m15_smoke.py` | **36 / 36** | 全绿（需先刷新 `token.txt`，见下「坑 1」） |
| `monitor_alert_smoke.py` | **22 / 0** | 全绿，112 秒（等两轮调度） |
| `iam_role_deep_smoke.py` | **28 / 0** | 全绿 |
| `o68_owner_scope_regression.py` | **17 / 0** | 全绿（2026-11-01 数据补齐后复跑）。**反向验证过**：给模板塞一个 `tenant:platform:manage` → 红 2，权限数 177→178 |
| `cross_tenant_smoke.py` | **48 / 0** | **全绿（2026-11-03，全量幂等改造后）**。原 44/4 → 48/1（O-68 修完）→ 50/0（配好对象存储）→ **48/0**（改造后少 2 项：所有者复用路径不再走「新账号能登录」那条）。其中「B 建 AI provider」已按 O-58 翻成 **403** 断言 + 「仍可读」的成对断言。⚠️ 加 `--expect-reuse` 多 1 项（幂等断言）⇒ **49 / 0** |
| `audit_deep_smoke.py` | **20 / 0** | **全绿（2026-11-02）**。原 12/2 的两条红是**环境**：① 归档要求分区「已过在线保留期」（默认 180 天），而库里最早分区只有 32 天；② 由 ① 级联。用 `NEXORA_AUDIT_RETENTION_ONLINE_DAYS=20` 启动后即全绿 —— 见坑 6（**两个同源变量**：保留期 + 归档根，脚本侧原本两处都猜错） |
| `task_deep_smoke.py` | **39 / 0** | **全绿（2026-11-02，配齐对象存储后）**。原 33/1 的那条 `STORAGE_UNAVAILABLE` 修好后，**露出另一条一直红着的断言**：「响应里**不含** storageKey」—— 那是 **O-47 之前的旧口径**（`04-api-contract.md` §7.2 已改为「响应**新增** storageKey，三模块统一」）⇒ 已翻成「响应**带回** storageKey」 |
| `concurrency_smoke.py` | **36 / 0** | 全绿（2026-11-02）。此前 27/3 的 3 条红**已逐条消掉**：① `ai:platform:manage` 403 是过期断言（已翻成「租户建 provider → 403」的正向守卫）；② 自审被禁是**夹具缺失**（已加第二审批人，见坑 3）；③ 主密钥轮换那条随 C6 切平台身份后不再触发 |
| `m22_smoke.py` | **28 / 0** | 全绿（2026-11-02）。此前「中止于过期常量 `ai:manage`」已修：权限断言 `4 → 3` 个，建 provider 切平台身份，**新增 3 条**（租户建 → 403 / 平台建 → 201 / 平台建的租户读得到） |
| `full_chain_smoke.py` | **159 / 0** | **全绿（2026-11-02，原 122/13）**。13 条红逐条归因：**过期断言 1 条**（provider 切平台身份）、**夹具缺失 1 条**（approve 需第二审批人）、**断言把环境写死 1 条**（Loki 那轮恰好不可达，起来后永远红 ⇒ 改成按可达性分支）、**环境 1 条 + 级联 9 条**（对象存储未配置）。配好 `NEXORA_STORAGE_*` 后 → **159/0**；未配时 → **137/6** 且 6 条红因**全部指向同一个根因**（见坑 5） |
| `m21_smoke.py` | **31 / 0** | **全绿（2026-11-02）**。此前「中止于 `409 BILLING_SUBSCRIPTION_EXISTS`」**不是环境问题，是脚本不自清理**：它最后一步「取消 → 重新订阅」会留下一个活跃订阅 ⇒ 下一次跑必然 409，而第一版用 `expect=201` 直接抛异常**中断整段**（后面 10 个段全部消失）。现在开头先**清场**（取消上一跑遗留的活跃订阅），已实测**连跑两次都 31/0** |

### 七个必须知道的坑

1. **`token.txt` 会被踢**：Sa-Token 是单端登录，`m21` / `m22` 脚本内部会自己登录，
   于是 `token.txt` 里的旧 token 立刻失效，之后 `m15` / `m16` / `m18` 全部 401。
   → **跑完 `m21` / `m22` 后要重新生成 `token.txt`**，或把它们放到最后跑。
2. **`ai:platform:manage` 不是租户权限**（✅ **本坑已全部处置，2026-11-02 收口**）：
   `cross_tenant` / `concurrency` / `m22` / `full_chain` 都曾用 `TENANT_OWNER` 建 provider，
   而该点按设计是**平台级**（只有 `PLATFORM_ADMIN` 持有）。
   → **四个脚本已全部改完**（O-58 结案口径）：
   - `cross_tenant`（2026-11-01）：断言翻成「租户建 provider → **403**」+「仍可读 → 200」成对断言；
   - `m22`（2026-11-02）：权限断言 `4 个 → **3 个**`（`ai:manage` 已改名且不再给租户），
     建 provider 切到平台管理员身份，并**新增 3 条**：租户建 → 403、平台建 → 201、
     **平台建的租户读得到**（只读可见、不可改的成对语义）；
   - `concurrency`（2026-11-02）：C6 同样切平台身份 + 一条「租户建 → 403」正向守卫；
   - `full_chain`（2026-11-02）：S22 同上。
   ⚠️ **只改常量不改身份**会让脚本在下一处继续 403 —— 两处必须一起改（本轮已一起改）。
   ⚠️ 平台管理员账号由 `NEXORA_E2E_PLATFORM_USER` / `NEXORA_E2E_PLATFORM_TENANT` 指定
   （默认 `admin` / `0`），**口令复用同一把** `NEXORA_E2E_PASSWORD`（实测两者同口令）。
3. **并发审批 / 需求审批需要**两个**账号**：`REQUIREMENT_SELF_REVIEW_FORBIDDEN` 禁止审批自己
   创建的需求，所以 `concurrency` 的 C3 与 `full_chain` 的 S4 若用同一账号，
   请求都在**业务规则**层被 403 挡住 —— C3 走不到乐观锁（测出来的是「自审被禁」，
   不是「并发只能成功一次」），S4 则因 `version` 取到 `None` 让下一句 `start` 再报 400
   （**一条真红拖出两条假红**）。
   → 用 `NEXORA_E2E_REVIEWER_USER` 指定一个**同租户、同口令**的已有账号（默认 `notify223034`）。
   脚本会**照抄 notify 自己的角色分配**给该账号（幂等，已绑则跳过）。
   ⚠️ **绝不能**按 code 去 `/iam/roles` 里找 `TENANT_OWNER`：那份列表**同时**返回
   平台模板（`tenant_id=0`）和本租户副本，且响应里**没有 `tenantId` 字段可区分**
   ⇒ 按 code 取第一个可能绑到模板角色，那正是 O-68 的形态（重新引入跨租户）。
   ⚠️ 找不到该账号时脚本**明确报 FAIL**（红因写着「夹具缺失，不是产品缺陷」），不静默跳过。
4. **主密钥要固定**：`NEXORA_SECRET_MASTER_KEY` 一换，库里已有的 provider 密钥就解不开
   （`502 AI_PROVIDER_UNAVAILABLE`）。本地跑测请用 `.workbuddy-ai/e2e-credentials.md` 里那把。
   ⚠️ **它必须是合法 Base64**（`AesGcmSecretCipher` 直接 `Base64.decode`）——
   随手写一句 `local-dev-master-key-...` 会在**启动期**就抛
   「主密钥不是合法的 Base64」并退出（2026-11-01 实测踩到）。
   ⚠️ 另：Git Bash 会把以 `/` 开头的 env 值当**路径**转换，需 `MSYS_NO_PATHCONV=1` 或加引号。
   ⚠️⚠️ **真要换主密钥时**（2026-11-03 起，O-70）：把旧密钥配到
   `nexora.secret.previous-keys.<原版本号>`，**不要只改 `master-key`** ——
   只改的话所有旧密文都会解不开（GCM 认证失败），而旧版报错「旧密钥需保留以便解密」
   在当时**无处可配**，照着做只会更困惑。这正是 e2e 库里 106 台服务器
   全部 OFFLINE 的真实原因（凭据全是旧主密钥加密的）。
5. **对象存储不配 ⇒ M19/M16/M15 整条链连不上，且是**级联**的**：
   不配 `NEXORA_STORAGE_*` 时 `POST /storage/objects` 返 **503 STORAGE_UNAVAILABLE**，
   于是 S5 中断、S11 拿不到 `storageKey`、S12 拿不到 `artifactRef`、
   S23 的 `storage.*` / `artifact.*` / `deployment.*` 审计也必然缺失 ——
   **6 条红，根因只有一个**。
   → 本机可用 bigdata-major 里的 S3（`:9000`，桶 `nexora-e2e`）：

   ```bash
   NEXORA_STORAGE_ENABLED=true \
   NEXORA_STORAGE_ENDPOINT=http://127.0.0.1:9000 \
   NEXORA_STORAGE_BUCKET=nexora-e2e \
   NEXORA_STORAGE_ACCESS_KEY=... NEXORA_STORAGE_SECRET_KEY=...   # 见 .workbuddy-ai/e2e-credentials.md
   ```

   配上 → `full_chain` **159/0**；不配 → **137/6** 且 6 条红因都指向这一条。
   ⚠️ **凭据不进仓库**：只走环境变量，写进 `application.yml` 的默认值等于提交凭据。
   ⚠️ 脚本对这一段的处理是「**不崩、不中断**」：503 时 S5 明确 FAIL 并设
   `ctx["storageAvailable"]=False`，后续段据此给出「前置缺失」的红因 ——
   第一版用 `expect=200` 会抛异常**中断整段**，后面 18 个模块的断言全部消失，
   汇总里只看得到一条红（**一条环境缺失掩盖了整条链**）。
6. **审计归档要「两个同源变量」，缺一个就 400/404**：
   `audit_deep` 的 A2 段（创建归档批次）受两道约束，**两处都必须与后端一致**：

   | 变量 | 后端侧 | 脚本侧 | 不一致的症状 |
   |---|---|---|---|
   | `NEXORA_AUDIT_RETENTION_ONLINE_DAYS` | `nexora.audit.retention-online-days`（默认 **180**） | 同读这个变量 | 默认 180 天而 e2e 库里最早分区只有 32 天 ⇒ **没有可归档分区** |
   | `NEXORA_AUDIT_ARCHIVE_ROOT` | `nexora.audit.archive-root`（默认 `data/audit-archive`，**相对进程 cwd**） | 同读这个变量 | 两边不是同一个目录 ⇒ `400 AUDIT_ARCHIVE_TARGET_INVALID`（「归档目标必须落在归档根目录」） |

   本机要跑通：

   ```bash
   NEXORA_AUDIT_RETENTION_ONLINE_DAYS=20 NEXORA_AUDIT_ARCHIVE_ROOT="<repo>/data/audit-archive"
   ```

   ⚠️ **脚本侧原本两处都写死/猜错了**：保留期写死 `180`（后端调成 20 天它仍按 180 算 ⇒
   永远 `None`）；归档根默认取**系统 temp**，而后端默认是 **`data/audit-archive`**（相对 cwd）
   ⇒ 天然不一致。**同一事实不能有两份来源** —— 要测的配置项，脚本必须读**同一个变量**。
   ⚠️ 还要**交叉 `pg_tables` 确认分区真的存在**：只按保留期算会得到 `audit_log_2026_04`，
   而 Flyway 只预建到 `2026_09` ⇒ `404 AUDIT_ARCHIVE_PARTITION_MISSING`（实测踩到）。

7. **跑测会累积服务器夹具，把心跳拖垮**（2026-11-03 清理）：
   每个建服务器的脚本（`full_chain` / `concurrency` / `cross_tenant` / `monitor_alert` /
   `notification` / `m22`）**每次跑都新建一台、从不删**。实测 e2e 库积到 **110 台**，
   其中 107 台口令失效或密文解不开 ⇒ 心跳每 60 秒对它们各试一次 ⇒ **一轮 7 分钟**，
   而且每次失败都会占住目标机的 sshd 连接槽位（`MaxStartups` 只增不减）。

   已软删 107 台，**保留 3 台**（它们是 `m12` 的夹具，不能一起删）：

   | 保留 | 为什么 |
   |---|---|
   | `e2e-web-01` | `m12` ⑬ 段要一台「不可达」的验证降级 |
   | `e2e-container-01` | `m12` ⑫ 段要它配 cadvisor 桩 |
   | `e2e-live-*` | 唯一真能连的（心跳真采集） |

   ⇒ SSH 尝试从 **36 次/150 秒降到 2 次/100 秒**。

   ✅ **根因已修（2026-11-03）**：建服务器的脚本改成「**固定名字 + 存在则复用**」：

   | 脚本 | 固定名字 | 备注 |
   |---|---|---|
   | `full_chain` | `e2e-full-chain-cred` / `e2e-full-chain-srv` | S9 的探测项也改成先查再建（目标唯一，第二次跑会 409） |
   | `concurrency` | `e2e-race-cred` / `e2e-race-srv` | C1 加了「等上一轮发现结束」的前置 |
   | `monitor_alert` / `notification` | — | **本来就是幂等的**（`if servers: 复用`），未动 |

   ⚠️ **幂等的判据只能是「跑两次，数量不变」** —— 跑一次永远证明不了。
   实测：`full_chain` 第 2 次跑暴露了 S9 的 409（第 1 次全绿），
   `concurrency` 第 2 次跑暴露了 C1 的前置（复用后上一轮的发现还在跑）。

   ✅ **`cross_tenant` 也已处理（2026-11-03）**：它此前每跑一次建一个**新租户**
   （实测 13 台服务器分属 13 个租户）—— 这比服务器累积更严重，因为 O-68 修复后
   **每个租户还会复制 6 个内置角色副本**（平台角色按规则跳过），而 A 侧的企业/项目/需求
   落在长期存在的租户 1 里，跑 N 次就多 N 份，**且每次都是全绿**。

   改法与上面的服务器同构，只是幂等键换成了租户/账号/企业/项目：

   | 对象 | 幂等键 | 怎么判存在 |
   |---|---|---|
   | 租户 B | `code = xt-e2e` | `POST /tenants` **本身幂等**（D16：编码已存在且未归档 ⇒ 返回既有），另用 `GET /tenants?keyword=` 记「新建/复用」 |
   | 所有者 B | `username = xt-owner` | **先登录**：登录成功即证明存在且口令正确（`provision` 不幂等，建号撞唯一键会抛） |
   | 企业 A / B | `xtorg-a-e2e` / `xtorg-b-e2e` | `GET /organizations?keyword=` |
   | 项目 A / B | `XTAE2E` / `XTBE2E` | `GET /projects?organizationId=`（⚠️ 编码规则是**字母开头、仅字母数字、2–10 位**，`XTA-E2E` 会被 400 拦掉） |
   | 需求 A / B | 标题（服务端生成 code） | `GET /requirements?projectId=` |
   | T4b 七类资源 | 各自固定 code / name | 各自列表接口 |

   ⚠️ **实测判据（2026-11-03）**：连跑三次，第 2、3 次都是「新建 0 项 / 复用 15 项」，
   且**12 张表的行数逐项一致**，唯一变化是 `platform.storage_object` +1 ——
   那一处**做不到复用**（key 由服务端预分配、没有「列出我的对象」的接口），
   脚本把它单独打进 `UNREUSABLE` 打印，以免「做不到」被当成「没做到」。

   ✅ **存量已清理（2026-11-03）**：20 个历史 `xt<时间戳>` 租户连同其数据一并删除
   —— 共 **8729 行子表数据 + 20 个租户**，其中 `iam_role` 120 行（20 × 6 个内置副本）、
   `iam_role_permission` 8080 行。做法：整库 `pg_dump` 备份 → 对**所有带 `tenant_id`
   的 157 张表**做「迭代删除」（每轮删一轮，`foreign_key_violation` 捕获后下一轮再试，
   直到一轮删不动）→ 最后删 `core.tenant`，全程一个事务。

   ⚠️ **不能**用 `SET session_replication_role = replica` 一把梭 —— 那会跳过全部外键校验，
   留下孤儿行且事后无法发现。迭代删除的代价只是多跑几轮（实测 3 轮收敛）。

   删后回归：`cross_tenant` **49/0**（新建 0 / 复用 15）、`o68_owner_scope` **17/0**、
   `iam_role_deep` **28/0**；`iam_permission` 188 未动、租户 1 的 5 个用户完好。

   ⚠️ **仍未处理**：`concurrency` 仍会累积**项目/需求**（`<STAMP>` 命名，不影响心跳）。

### ⚠️ 这一轮实跑挖出的真缺陷：O-68（✅ **已修复，实跑确认**）

`cross_tenant_smoke.py` 报「A 读 B 的功能开关 → 200」，追下去是：
**新租户从来没有自己的内置角色副本**，用户被绑到平台模板（`tenant_id = 0`）的 `TENANT_OWNER`，
于是每个租户所有者都持有 `tenant:platform:manage`，可跨租户读 / 写 / 停用。
完整证据链与修法见 `docs/OPEN-DECISIONS.md` **O-68**。

**修复后的实测（2026-11-01）**：`cross_tenant_smoke.py` 从 **44/4 → 48/1**，
O-68 的那 2 条跨租户断言已转绿；唯一剩下的 1 条是对象存储未配置（环境）。

## 八、遗留缺口（已登记，未解决）

- **浏览器脚本里还有 6 个留在 `.workbuddy-ai/` 下**（`e2e-all.mjs`、`e2e-m11.mjs`、
  `e2e-m12.mjs`、`e2e-m13.mjs`、`e2e-m17.mjs`、`e2e-m20.mjs`）。它们依赖
  `.workbuddy-ai/chrome-profile-*` 目录，可移植性差，本轮没动；docs 里仍有引用指向它们。
- **浏览器脚本本轮未跑**：需要前端 dev server（5173）+ Chrome/CDP，本轮只起了后端。
- **`m21` 需要干净租户**（无活跃订阅），`audit_deep` 需要「足够老」的审计记录 ——
  两者在累积了多轮跑测数据的库上会失败，属脚本对库状态的假设，不是产品缺陷。

