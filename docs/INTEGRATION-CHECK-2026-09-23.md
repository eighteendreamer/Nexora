# Nexora 前后端联调报告（第二轮）

> **日期**：2026-09-23
> **范围**：在首轮修复（O-18 租户上下文、O-20 owner 丢失、O-21 平台级建账号）之后，
> **首次走通完整业务链路**
> **环境**：本机 PostgreSQL 18.6 + Redis，复用用户既有环境，未新起容器

---

## 一、结论摘要

| # | 链路 | 结果 |
|---|---|---|
| 1 | 平台管理员建租户 | ✅ |
| 2 | 平台级接口在该租户建 owner 账号 + 授 `TENANT_OWNER` | ✅ |
| 3 | 用该账号登录 | ✅ 拿到 `roles: ["TENANT_OWNER"]` |
| 4 | 在该租户内调业务接口（iam / projects / system） | ✅ 全部 200 |
| 5 | 建项目 | ✅ |
| 6 | **建需求** | ✅ `REQ000001`、`path=/1/`、**`depth=0`** |
| 7 | **需求状态机完整流转** | ✅ 5 步全通 |
| 8 | **跳步被拒 + 失败无副作用** | ✅ 4 种非法流转全被拒，聚合未变 |
| 9 | 审计留痕 | ✅ |

**这是本项目第一次端到端走通业务链路。** 首轮报告的 O-21 是唯一的硬阻塞，
按方案 A 实现后链路即打通。

---

## 二、状态机验证（M07 的核心）

```
DRAFT ─submit─▶ SUBMITTED ─start-review─▶ REVIEWING ─approve─▶ APPROVED
      ─start─▶ IN_PROGRESS ─complete─▶ DONE
```

实测每一步都成功，**乐观锁 version 正确递增**（0→1→2→3→4→5），
终态 `allowedActions: ["reopen"]`。

### 不变式：不允许跳步（逐条实测）

| 非法流转 | 结果 |
|---|---|
| `DRAFT → start` | ❌ `REQUIREMENT_STATUS_TRANSITION_INVALID`「不允许从 DRAFT 流转到 IN_PROGRESS」 |
| `DRAFT → approve` | ❌ 同上 |
| `DRAFT → complete` | ❌ 同上 |
| `DRAFT → reopen` | ❌ `CONFIRMATION_REQUIRED`（高危操作需二次确认） |

**且失败后聚合未变**：需求仍为 `DRAFT`、`version` 仍为 `0` ——
「**先校验状态再产生副作用**」这条设计意图在真实调用中得到验证。

> 这条正是 M05 归档批次踩过坑的地方（先执行 DDL 再过状态机，导致跳步也能生效）。
> M07 在设计阶段就把顺序写对，本轮实测确认。

---

## 三、几个值得记录的正面验证

| 观察 | 说明 |
|---|---|
| `allowedActions` 由后端返回 | 需求详情直接给出「当前状态下允许的流转」，**前端不必自己维护状态机副本** —— 这正是我在前端任务里要求的「只显示合法按钮」的支撑 |
| `code` 自动生成 `REQ000001` | 编号生成器工作正常（并发安全由唯一约束兜底） |
| `path=/1/` 且 **`depth=0`** | **确认上一轮修的 `depth()` 差 1 缺陷在真实运行中生效**（修复前根需求会是 depth=1，导致聚合无法重建） |
| 跨租户隔离 | 用别租户的 `organizationId` 建项目 → 404 `PROJECT_ORGANIZATION_NOT_FOUND` |
| 审计留痕 | `project.create` 记录 tenantId / operatorId / highRisk |

---

## 四、本轮踩到的两个「不是缺陷」的坑（值得记）

### 1. JSON 字段名写错会被静默忽略

调用平台建账号接口时我传了 `"roleCode"`（单数），而 DTO 字段是 **`roleCodes`（数组）**。
**Jackson 静默忽略了未知字段** —— 接口返回 201，但角色没授上，登录后 `roles: []`。

**差点误报成实现缺陷。** 教训：**调用新接口时字段名要对着 DTO 原文核一遍**；
且「静默忽略未知字段」是反序列化的默认行为，不会报错。

### 2. 状态流转需要乐观锁 version

第一次传 `{}` 全部返回 `VALIDATION_ERROR`（缺 `version`）。
这是**设计正确**的（防并发覆盖），不是缺陷。

---

## 五、复现步骤

```bash
# 后端
cd backend && JAVA_HOME=E:/Jdk/jdk21 mvn -B -pl Nexora_App spring-boot:run \
  -Dspring-boot.run.arguments="--server.port=8086"

# 1) 平台管理员登录（凭据见启动日志的引导输出，或由 NEXORA 配置项提供）
# 2) 建租户 → 3) 平台接口建 owner 账号 → 4) owner 登录 → 5) 建项目 → 6) 建需求 → 7) 走状态流转
```

**关键接口**：
```
POST /api/v1/tenants                                        （平台管理员）
POST /api/v1/iam/platform/tenants/{tenantId}/users          （平台管理员，需 confirmed）
POST /api/v1/iam/auth/login                                 （owner）
POST /api/v1/projects                                       （owner）
POST /api/v1/requirements                                   （owner）
POST /api/v1/requirements/{id}/{submit|start-review|approve|start|complete}  （需 version）
```

---

## 六、仍未验证的部分

| 项 | 说明 |
|---|---|
| **项目成员管理** | 该租户尚无员工（M02），加成员需先建员工 —— 本轮未做 |
| 需求父子层级与移动 | `move` 接口未走 |
| 评论 / 附件 / 变更记录 | 未走 |
| 前端联调 | 本轮全部用 curl；**前端页面尚未在浏览器里真正跑过** |
| 自定义字段 | 未走 |

**下一步建议**：先补「建员工 → 加项目成员」，再走需求层级与评论 ——
那几步会碰到 M02/M04 的跨模块协作，是下一个可能藏问题的接缝。

---

## 七、第三轮补充：跨 M02/M04 的接缝（同日晚些时候）

在第一轮链路之外，继续走了「建员工 → 加项目成员 → 需求层级 → 评论」——
这几步会碰到 **M02/M04 的跨模块协作**，是下一个可能藏问题的接缝。

| 步骤 | 结果 |
|---|---|
| 建员工（M02） | ✅ 201，初始状态 **`PENDING`** |
| 员工入职（`/onboard`） | ✅ `PENDING` → `ACTIVE`，`hiredAt` 被设置 |
| 加为项目成员（M06） | ✅ 201（**需先入职**，见下） |
| 项目成员列表 | ✅ 可见，含 `employeeName`、`departmentId`、`joinedAt` |
| 建子需求（`parentId`） | ✅ `path=/1/3/`、**`depth=1`** |
| 项目需求树 | ✅ 返回父子结构（`childCount` + `children`） |
| 加评论（M07） | ✅ 201 |

### 一个会误导排查的错误消息（已记为 O-22）

**未入职（`PENDING`）的员工加项目成员时**：

```
409 PROJECT_MEMBER_EMPLOYEE_INACTIVE
    「员工已离职或已禁用，不可加入项目：1」
```

**但真实状态是 `PENDING`（尚未入职）** —— 既不是离职，也不是禁用。

根因：M06 用 `employee.active()` 做**布尔**判定，而 M02 的 `EmployeeStatus` 有
**4 个**取值（`PENDING` / `ACTIVE` / `RESIGNED` / `DISABLED`）——
`active()` 为 false 的原因有**三种**，消息只列了两种。

**而 `PENDING` 恰恰是最常见的失败原因**（新建员工默认就是它）。
排查的人会去查离职与禁用记录，方向被引偏。

### 另一处小问题：调用新接口时字段名要对着 DTO 核

本轮我又一次先发了请求才发现字段名不对（`members` → 实际是 `employeeIds` + `role`）。
接口**正确报了 `VALIDATION_ERROR`**（这点比静默忽略好），但也浪费了一轮。

> 与上一轮 `roleCode`/`roleCodes` 的教训合起来：
> **调新接口前先把 DTO 的字段名读出来**，不要凭语义猜。
> 更危险的是「字段名对但拼错」——**Jackson 会静默忽略未知字段，接口照样 200/201**。
