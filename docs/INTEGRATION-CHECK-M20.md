# Nexora_Notification（M20）前后端联调报告

> **日期**：2026-10-10
> **范围**：M20 后端 + 前端的**真实浏览器联调** —— 管理页渲染 / 写流程 / 顶栏收件箱 /
> 偏好对话框，以及「真实投递 → 红点 → 点掉」的闭环。
> **方式**：真实实例（`Nexora_App` fat jar，端口 `8086`）+ 真实前端（Vite dev，`5173`）+
> **headless Chrome（CDP 驱动）**。**每个接口先读 DTO 字段再发请求**。
> **代码改动**：**无**。本报告只记录，不改代码。
> **环境**：本机 PostgreSQL（容器 `bigdata-major`）+ Redis，库 `nexora_e2e`，租户 **1**（`e2e-notify`）。
> **用完已停**：后端与 Chrome 已停、`chrome-profile` 已删、无残留 `java` 进程、jar 未被锁。

---

## 一、结论摘要

| 项 | 数量 |
|---|---|
| 走通的路径 | **12 条**（6 个读端点 + 建模板 + 铃铛 + 偏好 + 发通知 + 点已读 + 派发） |
| **真问题** | **0 个** |
| 脚本自身的误报 | **2 个**（均已定位为**脚本**问题，非被测系统） |
| 未覆盖 | 见 §五 |

⚠️ **为什么这一轮值得做**：`AGENTS.md` §5.2 自检清单第 6 条
「**真实浏览器走一遍写操作**（不只是页面能渲染）」——
本项目**三个 P0 级缺陷全是浏览器里发现的**（O-23/O-24/O-25）。

---

## 二、逐条路径与结果

图例：✅ 成功且符合预期 · ❌ 成功但**不符预期**（问题）· ⛔ 被正确拒绝 · ⬜ 未走

### 2.1 环境准备（⬜ 不在被测范围）

| # | 动作 | 结果 |
|---|---|---|
| 1 | 启动后端（`NEXORA_DB_NAME=nexora_e2e` + 临时主密钥） | ✅ 8086 就绪（第 3 轮探测） |
| 2 | 启动前端 dev server | ✅ `[::1]:5173` |
| 3 | 启动 headless Chrome（`--remote-debugging-port=9333`） | ✅ Chrome/154 |
| 4 | 建租户 `e2e-notify`（**平台管理员经 API**，触发角色预置） | ✅ 201，id=1 |
| 5 | 在租户 1 建 owner 用户（SQL，密码哈希复用 `admin` 的） | ✅ id=2 `notify` |
| 6 | 授 `TENANT_OWNER`（SQL，role_id=2） | ✅ |

> ⚠️ **第 4–6 步为什么不能全走 API**：`createTenant` 的 `ownerUserId` **必须先存在**，
> 而用户又要属于新租户 —— **鸡生蛋**。集成测试用仓储直接落库绕开，
> 本轮用「API 建租户（拿到角色）+ SQL 建用户与授权」。

### 2.2 读端点（curl，6 条）

| # | 端点 | 结果 |
|---|---|---|
| 1 | `GET /notifications?page=1&pageSize=5` | ✅ 200 |
| 2 | `GET /notifications/unread-count` | ✅ 200 `{"unread":0}` |
| 3 | `GET /notification-templates` | ✅ 200 |
| 4 | `GET /notification-workflows` | ✅ 200 |
| 5 | `GET /notification-providers` | ✅ 200 |
| 6 | `GET /notification-preferences` | ✅ 200 |

⚠️ **与 M19 的对照**：M19 交付时 6 个端点**全 403**（`storage:*` 没在 M03 注册）。
**本轮全部 200** —— M20 的 5 个权限点确实注册了（`MEMORY.md` 2.19 的落点）。

### 2.3 真实浏览器（6 条）

| # | 检查 | 结果 | 证据 |
|---|---|---|---|
| 1 | 侧栏出现「通知」 | ✅ | `ui-check.mjs` 的侧栏导航项里含「通知」 |
| 2 | 管理页渲染 | ✅ | 标题 + 副标题 + **三个 Tab**（模板/工作流/Provider）+「新建模板」 |
| 3 | **建模板（写流程）** | ✅ | 真实鼠标事件 + 受控输入；列表出现新行，**变量提示 `taskName` 来自服务端** |
| 4 | 铃铛下拉 | ✅ | 「我的通知 / 全部已读 / 通知设置」 |
| 5 | 偏好对话框 | ✅ | 「通知设置」+ **「默认开启」的说明** + 渠道×分类矩阵 |
| 6 | **收件箱闭环** | ✅ | 见 §三 |

⚠️ **第 3 条的两处刻意的做法**：
- 用 `Input.dispatchMouseEvent`（**真实鼠标**）而不是 `el.click()` ——
  radix 的 `DropdownMenuTrigger` 监听 `pointerdown`，`el.click()` 打不开；
- 填受控输入走**原生 setter + `input` 事件**（React 的 `value` 是受控的）。

---

## 三、⭐ 收件箱闭环（本轮最有价值的一段）

**链路**：API 发通知 → 派发任务投递 → 铃铛显示红点 → 点掉 → 红点消失。

| # | 检查 | 结果 |
|---|---|---|
| 1 | `POST /notifications/send`（`channels:["IN_APP"]`，recipient=2） | ✅ 200，`status: PENDING` |
| 2 | `GET /notifications/unread-count` | ✅ `{"unread":1}` |
| 3 | 浏览器：铃铛红点 | ✅ **红点 = 1** |
| 4 | 浏览器：下拉内容 | ✅ 「任务已分配 / 「登录优化」已分配给你 / **已送达** / 2026/10/10 12:43」 |
| 5 | 浏览器：点那条通知 | ✅ **红点消失** |
| 6 | 网络/页面异常 | ✅ **无** |

**数据库侧的确认**（⚠️ 界面说「已送达」不算证据，要查库）：

```
notification:          id=1, status=DELIVERED, suppressed_count=0, read_at IS NOT NULL
notification_delivery: channel=IN_APP, status=DELIVERED, attempt_count=1
```

⚠️⚠️ **`attempt_count=1` 是这段最有价值的一条** —— 它证明
**`NotificationDispatchJob` 在真实应用里真的跑过**：
认领（`PENDING → SENDING`）→ 调用端口 → 记账（`SENDING → DELIVERED`）→ 重算通知状态。
**整条投递链路在真实运行时闭环。**

> ⚠️ 这正是**单测与集成测试覆盖不到的那一段**：集成测试用桩发送器 + 手工调 `run()`；
> 而这里是**真的定时任务在真的应用里、按真的调度间隔跑起来的**。

---

## 四、⚠️ 两个脚本自身的误报（如实登记）

| # | 现象 | 定位 |
|---|---|---|
| 1 | `找不到按钮「通知设置」` | ⚠️ **脚本**问题：radix 的 `DropdownMenuItem` 渲染成 `[role="menuitem"]`（**div，不是 button**），而脚本只查 `button` |
| 2 | 重跑时报 `[HTTP 409] /notification-templates` | ⚠️ **不是缺陷**：那是**「模板码重复」的正常守卫**（`NOTIFICATION_TEMPLATE_CODE_DUPLICATE`）。脚本用了固定模板码，重跑必然 409 → 改为**唯一码** |

> ⚠️ **判据（skill 的 (d)）：自动化脚本失败时，先怀疑脚本，再怀疑被测系统。**
> 本轮两条都是脚本问题 —— 而**第 2 条尤其容易误报成「接口坏了」**。

---

## 五、⬜ 未覆盖（**如实登记，不冒充已覆盖**）

| # | 未覆盖 | 原因 |
|---|---|---|
| 1 | **真实 EMAIL / WEBHOOK 投递** | ⚠️ **平台缺口**：`credential_ref` 被设计成「密钥管理里的键名」，而平台**没有这个存储** —— `SmtpChannelTransport` 见到它就 fail-closed，而 `findUsableByChannel` 又要求它非空 ⇒ **两个条件互相锁死**。**待拍板**（见 §六） |
| 2 | **真实短信** | `00-scope` D2：第一阶段只留端口，无凭据 |
| 3 | **多实例并发跑定时任务** | `01` D108：第一阶段单实例（**前提**，不是缺口） |
| 4 | **前端生产构建**（`npm run build`） | 本轮验的是 dev server；`typecheck` / `lint` / `format:check` / `test` 四条已绿 |
| 5 | **响应式 / 深色主题下的观感** | 需要人工目视 |
| 6 | **跨租户越权**（用租户 A 的 token 读租户 B 的通知） | 已有集成测试覆盖（`NotificationPersistenceIntegrationTest` §4.2）；本轮只走了租户 1 |

---

## 六、⚠️ 唯一阻塞项（**待拍板**）

`notification_provider.credential_ref` 被设计成「**密钥管理里的键名**」（`02` §四 第 4 条），
而**平台没有这个存储**：`Nexora_Core` 只有 `SecretCipher`（一个**加解密器**），
而 **M10 的既有约定**是「**加密后存在实体自己的列里**」（`ServerCredential.encryptedSecret`）。

**两个条件互相锁死**：
- `SmtpChannelTransport` 见到 `credentialRef` 就 **fail-closed**（无法解析凭据）；
- 而 `findUsableByChannel` 又要求 `credential_ref IS NOT NULL` 才算「可用」。

⇒ **EMAIL / WEBHOOK 的真实投递<u>永远发不出去</u>**。

**两个选项**：(a) 补一个平台级密钥库；(b) 改用 M10 的「加密后存在实体自己的列里」。
⚠️ 本轮**没有**在测试里偷偷绕过它（那等于把冲突藏起来），
而是用桩发送器验证编排 + 把冲突登记在 `09-test-plan` §八 第 12 条。

---

## 七、验证命令（可复现）

```bash
# 后端
cd backend && KEY=$(python -c "import os,base64;print(base64.b64encode(os.urandom(32)).decode())") \
  && env -u SERVER__PORT -u SERVER__HOST NEXORA_DB_NAME=nexora_e2e \
     NEXORA_SECRET_MASTER_KEY="$KEY" java -jar Nexora_App/target/Nexora_App-0.0.1-SNAPSHOT.jar

# 前端
cd frontend && npm run dev

# 浏览器（headless + 调试端口）
chrome --headless=new --disable-gpu --no-sandbox --remote-debugging-port=9333 \
       --user-data-dir=<临时目录> about:blank

# 联调（脚本在 .workbuddy-ai/ 下，不入库）
node .workbuddy-ai/e2e-m20.mjs http://localhost:5173
```

⚠️ **Git Bash 的坑**：`node ui-nav.mjs <base> /system/notifications` 会把 `/system/...`
**转成 Windows 路径**（`A:/Ai_IDE/...`）→ 必须 `MSYS_NO_PATHCONV=1` 前缀，
否则报 `Cannot navigate to invalid URL`。

---

## 八、结论

**M20 前后端在真实浏览器里可用**（除 §六 的真实渠道投递）。
管理页三个 Tab、顶栏收件箱、偏好对话框全部走通；
**收件箱闭环（发 → 投 → 显示 → 已读）在真实运行时验证通过**，且 `attempt_count=1`
证明**定时任务真的跑过**。

**本轮 0 个真问题** —— 与 M08 的 3 个、M19 的 6 个 403 形成对照。
⚠️ 但这**不等于「没有缺陷」**：它说明**已有的门禁（290 单测 + 44 集成 + 12 架构 + 19 守卫
+ 429 前端测试）在这一轮起了作用**。
