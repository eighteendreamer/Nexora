# Nexora_Billing（M21）　03　数据库设计

> 迁移：`backend/modules/Nexora_Billing/src/main/resources/db/migration/billing/V2100__billing_core.sql`
> （版本段 **2100–2199**；schema **`platform`** —— 读自 `V1__init_schemas.sql` 的
> 「通知、对象存储、**计费**、AI、插件（M19-M23）」）。

---

## 一、9 张表

| 表 | 聚合 | 行数量级 | 生命周期 |
|---|---|---|---|
| `billing_product` | `Product` | 十 | 只停用（不删） |
| `billing_plan` | `Plan` | 十–百 | 只停用（**价格不可改**） |
| `billing_subscription` | `Subscription` | 租户数 | 状态机 5 态 |
| `billing_invoice` | `Invoice` | 订阅 × 周期 | 状态机 4 态 |
| `billing_payment` | `Payment` | 账单 × 尝试 | 状态机 4 态 |
| `billing_refund` | `Refund` | 支付 × 退款 | 状态机 3 态 |
| `billing_usage_record` | `UsageRecord` | **大**（每租户每天可能上万） | **append-only** |
| `billing_coupon` | `Coupon` | 十 | 只停用 |
| `billing_coupon_redemption` | （核销记录） | 券 × 账单 | append-only |

⚠️ **没有 `invoice_line` 表**：明细是账单的**组成部分**（jsonb），从不单独编辑（`02` §一）。

---

## 二、⚠️⚠️ 五条「只有库层能保证」的约束

| # | 约束 | 为什么必须在库层 |
|---|---|---|
| 1 | **`uk_billing_subscription_active`**（部分唯一索引：一个租户至多一个活跃订阅） | 应用层「先查后插」在两个并发请求之间**必然**漏；而「两个活跃订阅」会让「该按哪个计费」变成无法回答的问题 |
| 2 | **`ck_billing_invoice_amounts`**（`total = subtotal - discount` 且全非负且折扣 ≤ 小计） | 金额三件套一旦不自洽，**报表与对账永远对不上**；而应用层有 4 个地方会写这三列 |
| 3 | **`uk_billing_payment_external`**（同渠道同外部 id 唯一） | 支付回调**会重复**（`01` D2105）；唯一索引是幂等的**最后一道** |
| 4 | **`uk_billing_invoice_period`**（同订阅同周期一张账单） | 重复点「生成」不该产生两张账单 —— 那会让「这个周期该收多少」出现两个答案 |
| 5 | **`uk_billing_redemption`**（同券同账单一次） | 券超发是**钱**的损失；应用层的计数与写入之间必然有窗口 |

⚠️ **`ck_billing_product_platform` / `ck_billing_plan_platform` / `ck_billing_coupon_platform`**
（`tenant_id = 0`）：商品 / 套餐 / 券是**平台资产**，租户不能自建。
⚠️ **`ck_billing_subscription_tenant`**（`tenant_id <> 0`）：平台租户**不订阅**（`00` §八 #6）。

---

## 三、索引（每条都有消费它的查询）

| 索引 | 服务的查询 |
|---|---|
| `uk_billing_product_code` / `uk_billing_plan_code` / `uk_billing_coupon_code` | 按 code 查（后台配置页） |
| `idx_billing_plan_product` | 「这个商品下有哪些套餐」 |
| `uk_billing_subscription_active` | **并发闸门** + 「当前订阅」（按租户查活跃） |
| `idx_billing_subscription_list` | 订阅列表（租户 + 时间倒序） |
| `uk_billing_invoice_period` | **出账幂等** |
| `idx_billing_invoice_list` | 账单列表 |
| `uk_billing_payment_external` | **回调幂等** |
| `idx_billing_payment_invoice` | 「这张账单的支付尝试」 |
| `idx_billing_refund_payment` | 「这笔支付的退款记录」（累计校验的读侧） |
| `idx_billing_usage_tenant_time` | 用量查询（租户 + 时间倒序） |
| `uk_billing_redemption` | **核销幂等** |

---

## 四、⚠️⚠️ 「真插一条」预实测（2026-10-20）—— **29/29**

在临时 schema `m21probe` 里建同结构的 9 张表（`platform.` → `m21probe.`），
用 `DO $$ … EXCEPTION WHEN others … $$` 逐条试插。

```text
 total | matched | mismatched
-------+---------+------------
    29 |      29 |          0
```

**分七组**：

| 组 | 用例 | 结果 |
|---|---|---|
| product（3） | 合法 / code 含大写 / **tenant_id=1** | 1 成 2 拒 |
| plan（5） | 合法 / 负价 / 币种小写 / 周期 `WEEK` / 试用 91 天 | 1 成 4 拒 |
| **subscription（6）** | 合法 TRIALING / ★**同租户第二个活跃** / ★**第二个已取消（不在部分索引里）** / tenant_id=0 / 周期反序 / CANCELLED 无时间戳 | 2 成 4 拒 |
| **invoice（5）** | 合法 / total 不自洽 / 折扣>小计 / ★**同周期重复** / PAID 无 `paid_at` | 1 成 4 拒 |
| payment（3） | 合法 / ★**同渠道同 external_id 重复** / 金额 0 | 1 成 2 拒 |
| refund（2） | 合法 / 金额 0 | 1 成 1 拒 |
| usage（2） | 合法 / quantity 0 | 1 成 1 拒 |
| coupon（2）+ 核销（1） | PERCENT 10001 / FIXED 合法 / ★同券同账单重复核销 | 1 成 2 拒 |

⚠️ **第 10/11 条是本轮最要紧的一对**：它们证明部分唯一索引**只挡活跃态**
（`TRIALING/ACTIVE/PAST_DUE`），而**已取消的历史订阅可以有多条** ——
这正是「取消后重新订阅」必须能工作的前提。只测「第二条被拒」会漏掉后半句。

⚠️ **第 21 条**证明 `(provider, external_id)` 唯一索引真的生效（回调幂等的库层闸门）。
⚠️ **第 18 条**证明同订阅同周期只能一张账单。

### 4.1 顺带验过的「我不确定」的写法

| 写法 | 结论 |
|---|---|
| `currency CHAR(3)` + `~ '^[A-Z]{3}$'` | ✅ 小写被拒；`CHAR` 的补齐空格**不影响**正则（PG 的 `~` 在 `bpchar` 上按去空格后比） |
| `status IN (...)` + 时间戳**双向** CHECK | ✅ 「PAID 无 paid_at」与「非 PAID 有 paid_at」都被拒 |
| 部分唯一索引 `WHERE status IN (...)` | ✅ 谓词里可以用 `IN` |
| `jsonb_typeof(lines) = 'array'` | ✅ `'[]'::jsonb` 通过；**元素形状**仍只在应用层（CHECK 不能带子查询） |
| `max_redemptions IS NULL OR (max > 0 AND redeemed_count <= max)` | ✅ 可空上限 + 不超发的组合表达得出来 |

---

## 五、迁移的四条既有约定（逐条核对）

| 约定 | 落点 |
|---|---|
| 不得出现「美元符紧跟左花括号」 | 本文件没有 `DO $$`（探针不进迁移）✅ |
| `LIKE` 是整串匹配 → 优先 `~ '^…'` | 全部用 `~`（code / currency / metric）✅ |
| 可空列进唯一索引 → 去重失效 | `uk_billing_redemption` 的两列都 NOT NULL；`coupon_id` 可空但**不在唯一索引里** ✅ |
| `timestamptz` 判定用 `epoch` 算术 | 本表没有时间区间 CHECK（只有 `>` 比较）✅ |

---

## 六、下一步

`04-api-contract.md`：**18 条端点**（商品+套餐 4 / 订阅 4 / 账单 3 / 支付 3 / 退款 1 / 用量 1 / 券 2）、
二次确认 9 处、22 个错误码的 HTTP 映射。
