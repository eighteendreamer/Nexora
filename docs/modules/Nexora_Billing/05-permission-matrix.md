# Nexora_Billing（M21）　05　权限矩阵

> 权威来源：`01` D2111 + `IamPermissionCatalog` 的**实测内容**。
> ⚠️ 本模块是 M03 的**第 10 次**注册。

---

## 一、4 个权限点（`billing:` 前缀）

| 点 | 高危 | 危险面 | 为什么这个粒度 |
|---|---|---|---|
| `billing:view` | 否 | 看商品 / 套餐 / 订阅 / 账单 / 支付 / 用量 / 券 | 只读，不含钱的动作 |
| `billing:manage` | ✅ | 建改商品与套餐、建订阅、改订、取消 | ⚠️ **改套餐 = 改卖什么价**；取消订阅 = 停掉一个客户的续费 |
| `billing:invoice` | ✅ | **出账 / 作废账单 / 用券** | ⚠️ 动钱的第一步（出单 + 折扣） |
| `billing:payment` | ✅ | **确认支付 / 发起退款** | ⚠️ 真的动钱 |

### 1.1 ⚠️⚠️ 为什么 `invoice` 与 `payment` 必须分开

这是**岗位分离**，不是过度设计：

| 角色 | invoice | payment | 现实对应 |
|---|---|---|---|
| 财务（出单） | ✅ | ❌ | 出账单、给折扣、作废错单 |
| 出纳（收付） | ❌ | ✅ | 确认到账、退款 |

合并成一个点 = **同一个人可以「开一张 1 块钱的账单然后自己确认已付」** ——
四眼原则在这一层直接失效。

⚠️ 这条与 M15 的「发起 / 审批 / 执行」三点分开同一思路（`MEMORY.md` 4.9）。

### 1.2 ⚠️ `MANUAL` 渠道让 `payment` 更敏感

`MANUAL` 的 `confirm` **没有任何外部凭据**（没有支付网关的流水号可核）——
它等于「操作人说收到钱了」。→ 这是本模块**唯一**能凭空改变「钱已到账」状态的动作，
必须高危 + 审计（`01` D2112）。

---

## 二、M03 的**四处**注册（第 10 次）

| # | 位置 | 内容 | 漏掉的后果 |
|---|---|---|---|
| 1 | `PERMISSION_POINTS` | 4 个点（`view` 非高危，其余 3 个高危） | ⚠️ **高危不弹二次确认** |
| 2 | `TENANT_COMMON_CROSS` | 加前缀 `"billing:"` | ⚠️ **租户所有者/管理员全 403，且无从排查** |
| 3 | `TENANT_MEMBER` | **只加 `"billing:view"`** | 给前缀 = 成员默认能改价 + 出账 + 确认收款 |
| 4 | 排除清单（`IamPermissionCatalogTest`） | 加 `code.startsWith("billing:")` | 不列**不报错**，只是企业级角色（HR/行政）拿到计费权限 |

⚠️ **这是第 10 次**（M11/M12/M19/M13/M17/M14/M15/M16/M18 之后）。
⚠️ **第 4 处**仍是唯一「漏了不报错、也没有现象」的一处。

---

## 三、端点 ↔ 权限点（**23 条全覆盖**）

| 端点 | 权限 |
|---|---|
| `GET /billing/products`、`GET /billing/plans`、`GET /billing/subscription(s)`、`GET /billing/invoices`、`GET /billing/payments`、`GET /billing/payments/{id}/refunds`、`GET /billing/usage`、`GET /billing/coupons`、`GET /billing/limits` | `billing:view` |
| `POST /billing/products`、`POST/PATCH /billing/plans…`、`POST/PATCH /billing/subscriptions…`、`POST /billing/usage`、**`POST /billing/coupons`** | `billing:manage` |
| `POST /billing/subscriptions/{id}/invoices`、`PATCH /billing/invoices/{id}`、`POST /billing/invoices/{id}/coupon` | **`billing:invoice`** |
| `POST /billing/invoices/{id}/payments`、`PATCH /billing/payments/{id}`、`POST /billing/payments/{id}/refunds` | **`billing:payment`** |

⚠️ **没有一条端点无权限点**（`09` 有反射守卫逐条核对，与 M18 同款）。

---

## 四、`TENANT_MEMBER` 拿到什么

| 点 | 给？ | 理由 |
|---|---|---|
| `billing:view` | ✅ | 成员要能看「我们的套餐是什么、账单多少、什么时候到期」—— 这是**账单透明**，不是管理权 |
| `billing:manage` / `invoice` / `payment` | ❌ | 全部动钱或改商业条款 |

⚠️ 因此成员的计费页是**只读的**：能看订阅与账单，**看不到任何写按钮**（`07` §六）。

---

## 五、⚠️ 与「功能开关」的边界（再说一次）

本模块**不实现**「没付钱就锁功能」（`01` §十三）。
→ 因此**没有任何模块会因为 `billing:*` 而 403**。
⚠️ 若将来要做「按套餐放功能」，正确做法是 **M04 的功能开关**由计费**写入**（而不是让每个模块读计费）——
那会是一条**新的跨模块契约**，需要单独设计。

---

## 六、下一步

`06-event-contract.md`：0 事件 / **1 类通知**（逾期，走 M20 的 `sendByEvent`）/ 6 审计动作。
