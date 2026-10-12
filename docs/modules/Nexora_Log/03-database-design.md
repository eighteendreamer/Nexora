# Nexora_Log　M13　数据库设计

> 承接 `00-scope.md` / `01-module-design.md` / `02-domain-model.md`。
> ⚠️ **本模块只建 4 张<u>小表</u>**——日志正文在 **Loki**（`00` D1）；
> 且**没有分区、没有清理任务**（对照 V1200 的三张观测表——它们的清理是 M12 的 D9 专题）。

---

## 一、schema 与命名（**读权威注释，不猜**）

| 项 | 值 | 依据 |
|---|---|---|
| **schema** | **`observability`**（**与 M12 共用**） | `V1__init_schemas.sql` 逐字：`COMMENT ON SCHEMA observability IS '监控指标、告警、日志（M12、M13）';` |
| **表名前缀** | **`log_`** | ⚠️ `V1200` 的文件头**早已预警**：「否则将来 M13 的『日志规则』与本模块的『告警规则』会在同一个 schema 里撞名」——本模块的 `log_rule` vs M12 的 `alert_rule`、`log_alert` vs `alert` **真的会撞**，前缀是**必须**的 |
| **迁移文件** | `backend/modules/Nexora_Log/src/main/resources/db/migration/log/V1300__log_core.sql` | ✅ Flyway 的 `locations: classpath:db/migration` **递归发现子目录**（既有 `monitor/`、`notification/` 等就是这么被发现的）——**无需改配置** |
| **版本号段** | **V1300–V1399** | 每模块一段 100（M12 用 V1200–V1201） |

---

## 二、四张表

### 2.1 `log_source`（日志源）

**字段**：`id / tenant_id / server_id / name / kind / unit_name? / log_path? / container_name? /
interval_seconds / enabled / version / 审计四列`。

**关键约束与它们的「为什么」**：

| 约束 | 为什么 |
|---|---|
| ⚠️⚠️ `ck_log_source_shape`：**三列恰好一个**（`kind` 决定哪一个） | `02` §3.2 不变式 1 的库层落点：两个都填或都不填 → 「这个源到底读什么」**没有唯一答案**——而它**不报错**，只表现为「采回来的东西不对」（与 M12 `AlertRule.source` 同一条判据） |
| `ck_log_source_interval`：**30–3600** | 下限防「SSH 风暴」（`01` D108）；上限防「一天一次」失去意义 |
| `ck_log_source_unit_charset` / `_container_charset`：**正则白名单** | `02` §3.3 的值对象字符集**在库层再挡一道**（应用层是主判，这里是防绕过）；⚠️ 正则里**不含引号/反引号/美元符**——**转义是命令构造器的职责**（`01` D103），库层只管「什么字符能成为源配置」 |
| ⚠️ `ck_log_source_path_shape`：`LIKE '/%'` + `!~ '[[:cntrl:]]'` + `length ≤ 512` | **绝对路径** + **无控制字符**（换行能把一条命令变成两条——`01` D103 第 3 条）；⚠️ 空格与中文**允许**（真实路径会有；单引号包裹能处理） |
| `uk_log_source_name`：`(tenant_id, server_id, name)` | `02` §3.2 不变式 4：**同一服务器内**唯一——「web-01 的 nginx 日志」与「web-02 的 nginx 日志」**同名是正常的** |
| `idx_log_source_enabled`：`(server_id) WHERE enabled` | 调度查询「这台服务器有哪些启用的源」；⚠️ **部分索引**只覆盖启用行 |

### 2.2 `log_source_cursor`（游标与失败状态）

**字段**：`source_id(PK) / tenant_id / server_id / kind / cursor(text, 默认 '') /
last_success_at? / consecutive_failures / last_failure_kind? / updated_at`。

**⚠️⚠️ 它为什么是独立表**（`02` §4.2 的落点，库层面的理由也一样成立）：

- 游标**每轮采集都写**；若挂在 `log_source` 行上，会**每轮推高乐观锁 `version`** →
  用户正在编辑该源时**频繁 409**「而他什么都没做错」；
- 「定时任务写游标」与「用户写配置」是**两种写入者**——同一行会让「谁改的」不可追溯。

**关键约束**：

| 约束 | 为什么 |
|---|---|
| `cursor text NOT NULL DEFAULT ''` | ⚠️ **空串 = 从未成功采集**（不用 `NULL`）：少一档语义、少一类判断——与 V1200 的 `dimension` 用 `''` 是**同一条纪律**（`MEMORY.md` 3.1 ⑥） |
| ⚠️ `ck_log_cursor_failure_shape`：**双向**（=0 ⇔ 无原因） | 「有失败次数却没原因」与「没失败却带着原因」都自相矛盾（与 `ck_probe_result_shape` 同一判据） |
| `kind` 冗余存 | 解析游标形态时**不必回查源表**（采样路径上少一次 join） |

### 2.3 `log_rule`（日志规则）

**字段**：`id / tenant_id / name / source_id / condition_kind / pattern? / window_seconds /
threshold / severity / silence_minutes / channels(varchar(16)[]) / enabled / version / 审计四列`。

**关键约束**：

| 约束 | 为什么 |
|---|---|
| ⚠️⚠️ `ck_log_rule_shape`：`VOLUME ⇔ pattern IS NULL`（**双向**） | `02` §5.2 不变式 1：「VOLUME 却带正则」= 没人知道它在判什么 |
| `ck_log_rule_channels_not_empty`：`cardinality(channels) > 0` | 空渠道 = 「告警发了但没人收」，**不报错**；⚠️ 用 `cardinality` 而不是比较数组字面量（语义 = 元素个数） |
| `channels varchar(16)[]` | ⚠️ **复用 Core 的 `StringArrayTypeHandler`**（TD-13 已上提的那一份——**不许写第二份**） |
| ⚠️ 「数组元素不重复」**库层管不了** | `MEMORY.md` 3.6：库层 CHECK 无法表达「无重复」→ 由**领域层 + 守卫测试**保证（JSONB/数组列的家族） |
| `ck_log_rule_window`：**60–3600** | 下限 = 评估周期（更短没有意义） |
| `uk_log_rule_name`：`(tenant_id, name)` | 规则是**租户级**资产（与源的「服务器内唯一」刻意不同） |

### 2.4 `log_alert`（告警：**每规则一条的状态行**）

**字段**：`id / tenant_id / rule_id / state / fired_at? / resolved_at? / last_notified_at? /
hit_count / version / 时间戳`。

**关键约束**：

| 约束 | 为什么 |
|---|---|
| ⚠️⚠️ `ck_log_alert_state_shape`：**双向**（`FIRING` ⇔ 有 `fired_at` 无 `resolved_at`；`RESOLVED` ⇔ 两者都有） | 照 `ck_alert_state_shape` 的判据：「这条规则现在响没响」必须**唯一答案** |
| `ck_log_alert_time_order`：`resolved_at ≥ fired_at` | ⚠️ **跨列比较**——ORM 表达不了，**只能靠库层**（同 V1200 的登记） |
| `uk_log_alert_rule`：`(tenant_id, rule_id)` | v1 的规则作用域 = 一个源 ⇒ 对象键就是规则本身（`02` §5.1）；**重新触发时覆写 `fired_at` 并清空 `resolved_at`**（形状约束与之一致） |

⚠️⚠️ **它不是「历史」**：`(tenant_id, rule_id)` 唯一 ⇒ **每次 FIRING/RESOLVED 的迁移不落库**
（与 M12 的 `alert`「一对象一条」**同一取舍**——两者的迁移历史都不保存）。
→ 「告警历史列表页」若将来要做，需加一张 `log_alert_event` 表（**第二阶段**，登记进 `02` §九）。

---

## 三、索引与量级

| 表 | 量级（上界） | 索引 |
|---|---|---|
| `log_source` | 「租户数 × 服务器数 × 每机源数」——**配置级**（几百到几千行） | `uk_log_source_name` / `idx_log_source_enabled`（部分） |
| `log_source_cursor` | **= 源数**（1:1） | PK `source_id` / `idx_log_cursor_server` |
| `log_rule` | 租户数 × 规则数——**配置级** | `uk_log_rule_name` / `idx_log_rule_enabled`（部分） |
| `log_alert` | **= 规则数**（每规则一条） | `uk_log_alert_rule` / `idx_log_alert_state` |

⚠️ **四张表都不会随时间增长**（日志正文在 Loki）——**这是与 V1200 最本质的区别**。

---

## 四、清理策略

| 数据 | 清理 |
|---|---|
| 日志正文 | **Loki** 的 compactor（`limits_config.retention_period`；✅ E1 实测生效）——`00` §60 的三档按 `00` D7 分阶段 |
| 本模块的四张表 | ⚠️ **不需要清理**（配置 + 每源/每规则一行；没有时间序列） |
| ⚠️ **但 M10 的命令日志需要** | 采集会持续写 M10 的命令日志 → 「**M10 的命令日志清理从未被调用**」这个缺口从「观察项」升级为**本模块的运行前提**（`01` §3.4/§四 第 2 条已登记——**建议本次一并补上 M10 的清理驱动任务**） |

---

## 五、与 V1200 的约定对齐（逐条）

| 约定 | 本迁移的做法 |
|---|---|
| **表间软引用（不建外键）** | ✅ 同（引用可能跨模块；本模块**没有删除路径** ⇒ 不会产生孤儿行） |
| `ck_<表>_<what>` / `uk_*` / `idx_*` 命名 | ✅ 同 |
| **形状约束写双向**（当两者真等价时） | ✅ `cursor` 失败形状 / `log_rule` 条件形状 / `log_alert` 状态形状 |
| **「空」用 `''` 或显式默认而不是 `NULL`** | ✅ `cursor` 空串 = 从未采集 |
| **无需分区** | ✅（本模块无时间序列） |
| ⚠️ 迁移文件**不许出现**「美元符紧跟左花括号」 | ✅ 本文件用不到（PL/pgSQL 块只存在于**测试脚本**，不在迁移里） |

---

## 六、✅ 实测：「真插一条」**27 项**（2026-10-12，临时 schema）

**方法**（照 M12 `03` 的手法；技能 §二 第 3 条）：
把 `V1300` 的 `observability.` 替换为临时 schema `m13_ddl_probe` 后应用到 `nexora_test`，
然后跑测试电池（PL/pgSQL 的 `EXCEPTION` 捕获**被拒项**；**意外成功**会以 `P0001` 冒出让脚本失败），
最后断言行数并 `DROP SCHEMA ... CASCADE`。✅ **测试脚本跑完即清，库中无残留**。

| 组 | 项数 | 结果 |
|---|---|---|
| **合法插入**（三类源各一 / 初始与失败游标 / 三种规则 / 两态告警） | **9** | ✅ 9/9 `INSERT 0 1` |
| **非法插入**（形状三例 / 字符集注入 / 相对路径 / 换行路径 / 名重复 / 游标失败形状双向 / 规则形状双向 / 空渠道 / 窗口越界 / 名重复 / 告警状态形状双向 / 时间倒序 / 一规则两条） | **18** | ✅ **18/18 全部被拒**（`check_violation` / `unique_violation` 均符合预期） |
| **行数断言** | 1 | ✅ `source=3 cursor=2 rule=3 alert=2` |

⚠️ **其中三例是「防注入的库层第二道」的直接证据**：`web;rm -rf /`（unit 名）、
相对路径、**换行路径**都被库层拒绝——即使应用层的值对象哪天被绕过，库层仍然拦得住。

---

## 七、下一步

`04-api-contract.md`（端点清单：检索（含 tail）/ 源 CRUD / 规则 CRUD —— 与 `00` D9 的 3 页对齐）；
之后 `05`–`09`。
