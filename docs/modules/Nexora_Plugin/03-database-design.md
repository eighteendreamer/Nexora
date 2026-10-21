# Nexora_Plugin（M23）　03　数据库设计

> 迁移：`backend/plugins/Nexora_Plugin_API/src/main/resources/db/migration/plugin/V2300__plugin_core.sql`
> **版本段 2300–2399**（M22 占 2200–2299 —— 实测 `find … | sort -V` 的下一段）。
> **Schema `platform`**（`V1__init_schemas.sql` 注释原文含「插件（M19-M23）」）。

---

## 一、2 张表

| # | 表 | 归属 | 行数预期 |
|---|---|---|---|
| 1 | `platform.plugin_extension_point` | 只读目录 | **恒 7**（v1 无新增路径） |
| 2 | `platform.plugin_registration` | 平台级（`tenant_id = 0`，有 CHECK 钉住） | 十位数 |

⚠️ **没有 `plugin_artifact` / `plugin_signature` 表**：v1 不存 jar 字节、不存签名（`01` D2301/D2302）。

---

## 二、8 条库层闸门（每条都在探针里**正反各验**）

| # | 闸门 | 约束 | 为什么放在库层 |
|---|---|---|---|
| ① | 扩展点 code 形状 | `ck_plugin_ext_code CHECK (code ~ '^[a-z][a-z0-9-]*\.[a-z][a-z0-9-]*$')` | `payment.provider` 形态是**对外契约**（插件登记要引用它） |
| ② | `plugin_id` 形状 | `ck_plugin_registration_pid` | 它是插件的**身份**，任何写入路径都要过 |
| ③ | 版本形状 | `ck_plugin_registration_ver`（`^\d+(\.\d+){0,3}([-+][A-Za-z0-9.]+)?$`） | 防止 `v1.0` / `latest` 这类**无法比较**的版本进库 |
| ④ | `apiVersion` 白名单 | `ck_plugin_registration_api CHECK (api_version IN ('1'))` | ⚠️ 加版本时必须**同时**改 `01` D2309 与本行（两处提醒） |
| ⑤ | 实现类全限定名 | `ck_plugin_registration_impl` | 类名写错在 `validate` 才被发现，而库层能更早拦住形状错误 |
| ⑥ | 两个 jsonb 是数组 | `ck_plugin_registration_deps` / `_perms` | 「没填」与「没有」必须可区分（`02` §4.2） |
| ⑦ | **未校验不能启用** | `ck_plugin_registration_enabled CHECK (NOT enabled OR validated_at IS NOT NULL)` | ⚠️ 这是本模块**最重要的**一条：它让「启用」在数据层就等价于「校验过」 |
| ⑧ | 平台级 | `ck_plugin_registration_platform CHECK (tenant_id = 0)` | 租户级插件是另一套模型（`01` D2307） |

**外加一条外键**（不是 CHECK —— 库层能表达的就不该放领域层）：

```sql
CONSTRAINT fk_plugin_registration_ext
    FOREIGN KEY (extension_point_code) REFERENCES platform.plugin_extension_point (code)
```

⚠️ **`dependencies` 里的 pluginId 无法做外键**（jsonb 数组内元素）→
靠 `PluginValidator` 逐个查（`02` §五 #6/#7）+ 一条集成用例守住。

---

## 三、⚠️ 两个列名冲突的处理

| 冲突 | 处理 |
|---|---|
| 「插件的业务版本」vs「乐观锁版本」 | `plugin_version`（业务） / `lock_version`（乐观锁）—— ⚠️ **不能都叫 version**，否则「version 不匹配」会指向错误的那个 |
| 「插件 id」vs「行主键」 | `id`（主键） / `plugin_id`（业务唯一键）—— ⚠️ 业务键唯一约束是 `uk_plugin_registration_id`（名字容易误读，已在迁移里注释） |

---

## 四、DDL 探针（**17/17**，2026-10-20 实测）

`.workbuddy-ai/e2e/m23_probe.sql` —— 把 `V2300` 复制到临时 schema `plgprobe`，逐条跑正反用例。

```
=== 断言：不匹配数必须为 0 ===
 mismatches
------------
          0
=== 断言：用例数必须为 17 ===
 total
-------
    17
```

17 条分布：

| 组 | 用例 | 覆盖 |
|---|---|---|
| ① 种子 + 扩展点 code | E01 / E02 | 7 个内置已种入 / 无点号的 code 被拒 |
| ② plugin_id | P01–P03 | 合法 / 大写 / 重复 |
| ③ 版本 + apiVersion + 实现类 | P04–P06 | `v1.0` 被拒 / `api_version=2` 被拒 / 无包名被拒 |
| ④ jsonb | P07–P08 | 对象被拒 / 字符串被拒 |
| ⑤ enabled × validated | P09–P10 | 未校验启用被拒 / 已校验可启用 |
| ⑥ 外键 + 平台级 | P11–P12 | 扩展点不存在 / `tenant_id=7` |
| ⑦ 默认值 | P13–P15 | 默认空数组 / 显式空数组 / `2.0.0-rc.1` |

⚠️ **探针本身踩了一个坑（值得记）**：`try(label, expect, stmt)` 的 `stmt` 是 `$$...$$`，
而里面再写一个 `DO $do$ ... END $do$` 会出现 `$$$$` 连写 → **引号被提前闭合**、语法错误。
→ 断言「数量等于 N」这类**不需要捕获异常**的用例，直接 `INSERT INTO result SELECT ...` 就好。

---

## 五、下一步

`04-api-contract.md`：9 端点 / 3 处二次确认 / 0 幂等键。
