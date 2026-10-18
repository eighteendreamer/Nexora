# Nexora_Artifact（M16）　03　数据库设计

> 承接 `02`（2 聚合 / 20 码 / 3 键）。迁移文件：
> `backend/modules/Nexora_Artifact/src/main/resources/db/migration/artifact/V1600__artifact_core.sql`
> （⚠️ 版本段 **1600–1699**：M14 占 1400–1499、M15 占 1500–1599；`devops` schema ——
> 读自 `V1__init_schemas.sql` 的注释「CI/CD、部署、制品（M14-M16）」，**不是猜的**）。

---

## 一、两张表（与 `02` 的两个聚合一一对应）

| 表 | 聚合 | 行数量级 | 生命周期 |
|---|---|---|---|
| `devops.artifact_repository` | `ArtifactRepository` | 个位数–几十 | **不可删**、只停用 |
| `devops.artifact` | `Artifact` | 万级（每次构建一条） | 软删（`status=DELETED` + `deleted_at`） |

⚠️ **没有第三张表**：`Version` 是 `artifact.version` 字段；`Release` 归位到 M15（`00` §二 #9）。

---

## 二、索引清单（**每条都有消费它的查询**）

| 索引 | 表 | 服务的查询 |
|---|---|---|
| `uk_artifact_repo_name` | 仓库 | 重名判定 + 按名字查（**普通**唯一：仓库不可删） |
| `uk_artifact_version`（**部分**） | 制品 | `(tenant_id, repository_id, version) WHERE deleted_at IS NULL` —— 同版本不可重复，**软删后释放** |
| `idx_artifact_list` | 制品 | 列表页：`(tenant_id, repository_id, created_at DESC)` |
| `idx_artifact_source_run`（**部分**） | 制品 | 「这次构建产出了什么」：`(tenant_id, source_run_id) WHERE source_run_id IS NOT NULL` |

⚠️ **为什么版本唯一要部分索引**：`02` D205 允许「删掉重发」——若用普通唯一索引，
软删的那一行会永久占住版本号，用户会得到「版本已存在」却**看不到**它（`MEMORY.md` 3.1⑥ 同族）。

---

## 三、CHECK 清单（**双向成对**，逐条与 `02` §3.3 对账）

| 约束 | 内容 | 与领域层的关系 |
|---|---|---|
| `ck_artifact_repo_name_shape` | `btrim(name) <> '' AND btrim(name) = name AND name !~ '[[:cntrl:]]'` | 值对象 trim 后落库（**规范形态**） |
| `ck_artifact_repo_kind` | `kind IN ('OCI','FILE')` | 枚举值域 |
| `ck_artifact_repo_retention` | `retention_days BETWEEN 0 AND 3650` | 硬上限常量，配置只能收紧 |
| `ck_artifact_version_shape` | `version ~ '^[A-Za-z0-9._+-]{1,64}$'` | 与 `ArtifactVersion` 同源 |
| `ck_artifact_sha256` | `sha256 ~ '^[0-9a-f]{64}$'` | **小写** —— 值对象归一化（不是拒绝大写） |
| `ck_artifact_size` | `size_bytes BETWEEN 0 AND 2147483648` | 2 GiB 硬上限 |
| `ck_artifact_status` | `status IN ('AVAILABLE','DELETED')` | ⚠️ **两态**（`EXPIRED` 是派生值） |
| `ck_artifact_file_type` | 7 个值 或 `NULL` | 与 `FileType` 同源 |
| `ck_artifact_storage_key_shape` | 非空时：无空白 / 无控制字符 | M19 的对象键形状 |
| **`ck_artifact_payload_shape`** | ⚠️ **双向**：`FILE` → `file_type`+`storage_key` 非空 **且** 四个 `oci_*` 全空；`OCI` → 反过来 | `02` §3.3 不变式 4 |
| **`ck_artifact_deleted_shape`** | ⚠️ **双向**：`DELETED` ↔ `deleted_at` 非空 | 防「删了但没记时间」/「没删却有删除时间」 |

⚠️ **`ck_artifact_payload_shape` 是本表最重的一条**：只写「FILE 必须有 storage_key」
而漏「OCI 不能有 storage_key」，会让一条 OCI 记录带一个孤立的存储键 ——
那个键**永远不会被清理**（`purge` 只处理 `kind=FILE`），而它占着配额。

---

## 四、⚠️⚠️ 「真插一条」预实测（2026-10-19）

在临时 schema `m16probe` 里建同结构的两张表（把 `devops.` 替换掉），
用 `DO $$ … EXCEPTION WHEN others … $$` 逐条试插并记录实际结果。

```text
 total | matched | mismatched
-------+---------+------------
    25 |      25 |          0
```

25 项全部符合预期。**分四组**：

| 组 | 用例 | 结果 |
|---|---|---|
| **合法**（5） | FILE 仓库 / OCI 仓库 / FILE 制品 / OCI 制品 / 跨租户同名仓库 | 全部插入成功 |
| **形状**（8） | 仓库名带前导空格 / 类型 `DOCKER` / 保留期 `-1` / 保留期 `3651` / sha256 大写 / sha256 长度 63 / 版本号带空格 / `fileType=EXE` | 全部被拒 |
| **双向载荷**（4） | FILE 缺 `storage_key` / FILE 带 `oci_registry` / OCI 带 `storage_key` / OCI 缺 `oci_tag` | 全部被拒 |
| **状态与唯一**（8） | 同租户重名仓库 / 同仓库同版本（未删）/ `DELETED` 无 `deleted_at` / `AVAILABLE` 有 `deleted_at` / 大小 > 2 GiB / `storage_key` 含空格 / **软删后同版本重发** / 仓库类型与制品类型不一致（库层不管） | 前 6 被拒、后 2 成功 |

⚠️ **第 25 条是刻意的「库层不管」**：`artifact.kind` 必须等于 `repository.kind`（`02` §3.3 不变式 5）
是**跨表**规则 —— CHECK 不能比另一个表的列，触发器又不该为一条规则引入。
→ 由**应用层**在登记时校验（`400 ARTIFACT_KIND_MISMATCH`），并由 `09` 的用例覆盖。
**如实登记**：绕过应用层直接插库可以违反它。

⚠️ 顺带验过的「我不确定」的写法：
- `version ~ '^[A-Za-z0-9._+-]{1,64}$'` —— PG 的 `{n}` 上限 255，64 没问题（`MEMORY.md` 3.1⑦）；
- `sha256 CHAR(64)` + 正则：`CHAR` 会用空格补齐，但**长度恰好 64 时无补齐**，
  正则按原值匹配 → 大写被拒、63 位被拒（实测两条都 PASS）；
- `[[:space:][:cntrl:]]` 组合字符类：`storage_key` 里的空格确实被拒（第 22 条）。

---

## 五、⚠️ 迁移的四条既有约定（逐条核对）

| 约定 | 本迁移的落点 |
|---|---|
| **不得出现「美元符紧跟左花括号」**（Flyway 占位符） | 本文件**没有** `DO $$` 块（那是探针，不进迁移）—— ✅ |
| **`LIKE` 是整串匹配 → 优先用 `~ '^…'`** | 全部用 `~ '^…$'` ✅ |
| **可空列进唯一索引 → 去重失效** | `uk_artifact_version` 的谓词是 `deleted_at IS NULL`（不是把可空列放进键）✅ |
| **`timestamptz` 判定用 `epoch` 算术** | 本表没有时间区间 CHECK ✅ |

---

## 六、⚠️ 本表**不做**的约束（如实登记）

| # | 不做 | 理由 |
|---|---|---|
| 1 | `artifact.kind = repository.kind` | 跨表规则，CHECK 表达不了（§四 第 25 条） |
| 2 | `source_run_id` 的 FK | 跨模块（M14）—— 只存 id（AGENTS.md：模块自持数据库对象） |
| 3 | `storage_key` 的唯一性 | M19 已保证 key 唯一（它是 M19 的主键之一）；本模块重复登记同一个 key **是合法的**（同一字节发布到两个版本） |
| 4 | 「过期」的持久化 | 派生值（`created_at + retention_days`），不落库 —— 落了就要有人去更新（D209） |

---

## 七、下一步

`04-api-contract.md`：**14 条端点**（仓库 3 / 制品 7 / 引用 2 / 限额 1 / 清理 1），
9 处二次确认，错误码 HTTP 映射（20 个）。
