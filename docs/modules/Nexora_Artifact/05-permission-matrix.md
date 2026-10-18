# Nexora_Artifact（M16）　05　权限矩阵

> 承接 `00` D206、`04` 的 12 个端点。权威来源：`IamPermissionCatalog` 的**实测内容**
> （角色清单 + 前缀机制，2026-10-19 读出），不是推断。

---

## 一、4 个权限点（逐条论证「租户有没有理由收紧它」）

| # | 点 | 能力 | 高危 | 端点 |
|---|---|---|---|---|
| 1 | **`artifact:view`** | 看仓库 / 制品 / 元数据 / 校验和 / 限额 | 否 | 1 / 4 / 6 / 9 / 10 / 12 |
| 2 | **`artifact:manage`** | 建 / 改仓库，**登记** / 删除制品 | ⚠️ **是** | 2 / 3 / 5 / 7 |
| 3 | **`artifact:download`** | **签发下载跳转**（外带字节） | ⚠️ **是** | 8 |
| 4 | **`artifact:purge`** | **批量清理过期**（不可逆） | ⚠️ **是** | 11 |

### 1.1 ⚠️ 为什么 `download` 与 `view` **必须分开**

- 「看清单」与「把字节拿走」是两个危险面（`MEMORY.md` 1.8②：形状相同 ≠ 语义不同）；
- M19 已经这么做了（`storage:download` 是独立点）—— 本模块跟它对齐，
  否则同一个动作在两层里有两套粒度；
- 租户的**真实需求**：审计/合规角色要能「看有什么制品」，但不该能把产物拖走。

### 1.2 ⚠️ 为什么 `purge` 与 `manage` **必须分开**

- `manage` 是「日常动作」（登记今天的构建产物）；
- `purge` 是「**一次删一批**」，且**不可逆**（字节真的没了）——
  它应该只在「发布窗口之外、有人负责」的时候由少数人做；
- 合并两点 = 让每个能登记制品的人都能**批量删历史**（`MEMORY.md` 4.5 的方向判据：
  拿到 403 的人应该去找谁 —— 合并后他会去找「制品管理员」，而那个人其实也不该批）。

### 1.3 ⚠️ 为什么**没有** `artifact:repository:manage` 这类更细的点

- 仓库的写（建/改）与制品的写（登记/删）**危险面相同**（都是「让平台里多/少一个可下载的东西」）；
- 拆开会得到 4 个点变 5 个，而**租户没有理由**只给其中一个（`MEMORY.md` 4.11 的判据：
  「租户有没有理由收紧它」—— 没有就不拆）。

---

## 二、角色归属

### 2.1 `TENANT_MEMBER`（普通成员）：**只给 `artifact:view`**

| 给 | 不给 | 理由 |
|---|---|---|
| `artifact:view` | `artifact:manage` / `artifact:download` / `artifact:purge` | 与 `ci:pipeline:view` / `deployment:view` 同款：**研发过程数据可读，动作权一个都不给** |

⚠️⚠️ **为什么不给 `artifact:download`**（这条容易被想当然）：
下载是**两道门**（`01` D211）—— 本模块的 `artifact:download` **加** M19 的 `storage:download`。
而 `TENANT_MEMBER` **没有** `storage:download`（实测：成员清单里没有它）。
→ 给了 `artifact:download` 只会让成员看到一个**点了就 403** 的按钮（`MEMORY.md` 5.9：
「权限不足不渲染」比「禁用 + 说明」好，而这里连「说明」都给不出准确原因）。

⚠️ **如实登记的能力缺口**：普通成员**看不到产物字节**（只能看清单与校验和）。
租户若需要「研发能下载自己的构建产物」，要自建一个角色（`artifact:view` + `artifact:download`
+ `storage:download`）—— 这是**能力**，不是缺陷，但必须写在文档里而不是让人猜。

### 2.2 `TENANT_OWNER` / `TENANT_ADMIN`：全 4 个点（走 `TENANT_COMMON_CROSS` 的 `"artifact:"` 前缀）

### 2.3 企业级角色（`ORG_OWNER` / `ORG_ADMIN`）：**一个都不给**

制品是**租户的工程资产**（研发视角）；企业级角色（HR / 行政）没有理由看到它
→ 必须进**排除清单**（见 §三 第 4 处）。

---

## 三、⚠️⚠️ M03 的**四处**注册（**第 8 次** —— 漏一处都不报错）

| # | 位置 | 内容 | 漏掉的后果 |
|---|---|---|---|
| 1 | `PERMISSION_POINTS` | 新增 **4 个点**（3 高危） | 权限点不存在 → 所有端点 403；⚠️ 高危标记漏了 → **不弹二次确认** |
| 2 | `TENANT_COMMON_CROSS` | **`"artifact:"`** 前缀 | `TENANT_OWNER` / `TENANT_ADMIN` **全 403 静默**（第 8 次踩坑位） |
| 3 | `TENANT_MEMBER` 的**精确编码**清单 | **`"artifact:view"`**（只这一个，**绝不给前缀**） | 给前缀 = 成员默认获得「登记 + 下载 + 批量清理」 |
| 4 | `IamPermissionCatalogTest.企业级角色不持有系统权限` 的排除清单 | **`code.startsWith("artifact:")`** | 没列**不报错** —— 企业级角色会默认拿到（已 **7** 次） |

⚠️ **`artifact:` 的编码最多三段**（`artifact:purge` 是两段）——
`PermissionCode` 正则与 `ck_iam_permission_code_format` 都限制 ≤ 3 段。

### 3.1 守卫测试（`09` §六 的落点）

| 守卫 | 断言 |
|---|---|
| 成员全集 | `TENANT_MEMBER` 的默认权限集**恰好是那 14 个**（M15 后 13 → **14**） |
| 成员逐点 | 对 `artifact:` 的 4 个点**逐点断言**：`view` ✅ / 其余 3 个 ❌（**单向**，不写「空集」） |
| 权限点数量 | `artifact:*` **恰好 5 个？不 —— 恰好 4 个**（⚠️ 写清楚，别抄 M15 的 5） |
| 高危数量 | `artifact:*` 里高危**恰好 3 个**（view 之外全部） |
| 段数 | 不存在四段的 `artifact:*` |

⚠️ **红验证（照 M13/M14/M15 纪律）**：临时把 `artifact:download` 塞进成员清单 →
「逐点断言」必须变红 → 复原。

---

## 四、端点 ↔ 权限点逐条映射（12 条全覆盖）

| # | 方法 | 路径 | 权限 |
|---|---|---|---|
| 1 | GET | `/artifact/repositories` | `artifact:view` |
| 2 | POST | `/artifact/repositories` | `artifact:manage` |
| 3 | PATCH | `/artifact/repositories/{id}` | `artifact:manage` |
| 4 | GET | `/artifact/artifacts` | `artifact:view` |
| 5 | POST | `/artifact/artifacts` | `artifact:manage` |
| 6 | GET | `/artifact/artifacts/{id}` | `artifact:view` |
| 7 | DELETE | `/artifact/artifacts/{id}` | `artifact:manage` |
| 8 | GET | `/artifact/artifacts/{id}/download` | **`artifact:download`** |
| 9 | GET | `/artifact/artifacts/{id}/reference` | `artifact:view` |
| 10 | POST | `/artifact/artifacts/{id}/verify` | `artifact:view` |
| 11 | POST | `/artifact/artifacts/purge` | **`artifact:purge`** |
| 12 | GET | `/artifact/limits` | `artifact:view` |

⚠️ **没有一条端点无权限点**（`MEMORY.md` 4.9：没有权限点的端点要独立写越权防线）。
⚠️ **越权防线**：所有读写都带 `tenant_id`（仓储层强制），跨租户一律 **404**（不区分）。

---

## 五、下一步

`06-event-contract.md`：⚠️ **0 个领域事件** + **1 个通知码**（`artifact.purged`？—— 见下）
+ 5 个审计动作。
