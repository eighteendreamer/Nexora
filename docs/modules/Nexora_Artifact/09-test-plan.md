# Nexora_Artifact（M16）　09　测试计划

> 承接 `02`（不变式 / 20 码）、`03`（DDL 与预实测）、`04`（12 端点）、`05`（4 权限点）。
> ⚠️ **用例编号 16xx**（M15 占 15xx）。
> ⚠️ 本文档最后一节是**未覆盖项**——它比用例清单更重要（`MEMORY.md`：不用折衷冒充已覆盖）。

---

## 一、领域层单测（**不连库**，纯函数）

| # | 用例 | 断言 |
|---|---|---|
| 1601 | `RepositoryName` 形状 | 空 / 65 字符 / 含 `\n` → `ARTIFACT_NAME_INVALID`；首尾空格 → **trim 后通过** |
| 1602 | `ArtifactVersion` 形状 | `1.2.3` ✅；`1.2 3`（空格）❌；`v1.2.3` ✅（`v` 允许）；65 字符 ❌ |
| 1603 | `Checksum` **归一化** | 大写 hex → **转小写后通过**（不是拒绝）；63 位 / 含 `g` → ❌ |
| 1604 | `SizeBytes` 边界 | `0` ✅；`2147483648` ✅；`2147483649` ❌；负数 ❌ |
| 1605 | `OciCoordinate` 形状 | 4 段任一空 → ❌；含空格 → ❌；含 `..` → ❌ |
| 1606 | ⚠️ 载荷双向（FILE） | `fileType` 空 → ❌；`storageKey` 空 → ❌；带 `ociRegistry` → ❌ |
| 1607 | ⚠️ 载荷双向（OCI） | 四段任一空 → ❌；带 `storageKey` / `fileType` → ❌ |
| 1608 | ⚠️ `kind` 与仓库不一致 | `ARTIFACT_KIND_MISMATCH` |
| 1609 | 状态机：`AVAILABLE → DELETED` | 允许；`deletedAt` 置位 |
| 1610 | ⚠️ 状态机：`DELETED → 任何动作` | 全拒（`ARTIFACT_ALREADY_DELETED`） |
| 1611 | ⚠️ 过期**不是状态** | `ArtifactStatus` 只有 2 个值；断言 `values().length == 2`（防「顺手加 EXPIRED」） |
| 1612 | 过期派生计算 | `created_at + 0 天` → **永不过期**（`expiresAt == null`）；`created_at + 30 天 < now` → `expired=true` |
| 1613 | `artifactRef` 拼装（FILE） | `file:<id>` |
| 1614 | `artifactRef` 拼装（OCI） | `oci:<registry>/<project>/<repo>:<tag>` |
| 1615 | 仓库：`kind` 不可改 | `changeKind` **方法不存在**（反射断言，`MEMORY.md` 4.18 的形状保证） |
| 1616 | 仓库：保留期越界 | `-1` / `3651` → `ARTIFACT_RETENTION_INVALID` |
| 1617 | 仓库：停用幂等 | 已停用时 `setEnabled(false)` 返回**自身**（时间不推进） |

### 1.1 已落地：枚举 / 值对象与库层 `CHECK` 的一致性守卫（12 项）

> `ArtifactEnumConsistencyTest`（`domain/model` 包内）。本模块 **12 条唯一命名 `CHECK`**
> 逐条被引用（`grep` 反向核过）。首跑即绿 —— 守卫类测试的红只能由**变异**证明（见下表 28 条）。

| # | 用例 | 覆盖的库层约束 / 交叉断言 |
|---|---|---|
| 1 | 仓库名形状：`btrim` 三件套 + trim 归一 | `ck_artifact_repo_name_shape` + `RepositoryName` 的控制字符 |
| 2 | 仓库类型两处 `IN` 都是 OCI / FILE | `ck_artifact_repo_kind` + `ck_artifact_kind` + `ArtifactKind` |
| 3 | 保留期 0–3650，**配置只能收紧** | `ck_artifact_repo_retention` + `MAX_RETENTION_DAYS` + `create(max=100)` |
| 4 | 版本号正则逐字一致 + 探针等价（**不 trim**） | `ck_artifact_version_shape` + `ArtifactVersion` |
| 5 | 校验和 64 位小写 hex；**大写是归一不是拒绝** | `ck_artifact_sha256` + `Checksum` 的 `toLowerCase` |
| 6 | 大小 0–2 GiB，配置只能收紧 | `ck_artifact_size` + `SizeBytes.HARD_MAX` + `requireWithin` |
| 7 | 状态两态（`EXPIRED` 不是状态） | `ck_artifact_status` + `isTerminal` + 迁移里**不含** `'EXPIRED'` |
| 8 | 文件类型 7 种 == `FileType` | `ck_artifact_file_type` + `parseOrNull` 大小写不敏感 |
| 9 | 存储键：无空白 / 无控制字符 / 非空白串 | `ck_artifact_storage_key_shape` |
| 10 | **★ 载荷矩阵：128 格穷举** | `ck_artifact_payload_shape` 解析成两个 `Clause` vs 领域层可产出集合 |
| 11 | **删除形状：四格穷举** | `ck_artifact_deleted_shape` + `softDelete` 幂等 |
| 12 | 结构：仓库不可删→普通唯一索引；制品软删→部分唯一索引；来源 run 无外键 | `uk_artifact_repo_name` / `uk_artifact_version` / `source_run_id` |

#### ⚠️ 本模块最重要的一条：载荷矩阵的镜像**必须从 SQL 解析**

`ck_artifact_payload_shape` 是「2 种类型 × 6 个可空列」：
`FILE` 要求「有文件类型 + 有存储键 + 四个 OCI 列**全空**」，`OCI` 恰好相反。
写成**单向**只挡住一半 —— 「FILE 记录带一个孤立 `oci_registry`」能落库，
而那个字段**永远不会被清理**（`02` §3.3 不变式 4）。

用例 10 把 SQL 的两个分支解析成 `Clause(kind, required, forbidden)`
（`IS NOT NULL` → 必填集，`IS NULL` → 必空集），再在 **2 × 2⁶ = 128 格**上与
「领域层可产出的行」逐格比对。**镜像必须从被测文本解析出来，不能手抄**（M18 的教训）。

#### 三处如实登记

| 位置 | 现状 | 方向 |
|---|---|---|
| `expired`（是否过期） | **派生值**（`created_at` + 保留期），库里没有列 | 不编守卫；用例 7 反过来断言迁移里**不含** `'EXPIRED'` |
| `source_run_id` | 指向 M14，跨模块不建外键 | 悬空引用由登记时的归属校验兜底 |
| 配置上限（保留期 / 单文件大小） | 库层只有硬上限，配置层只能收紧 | 领域层单侧；用例 3 / 6 断言收紧方向 |

#### 变异表（**28 次 28 红**；首轮 **27 红 + 1 假绿**，补断言后全红）

| # | 变异 | 结果 |
|---|---|---|
| 1–2 | 仓库类型少 `FILE` / 制品类型少 `FILE` | 各 1 红 |
| 3–4 | 保留期上限 3651 / 不允许 0（永久） | 各 1 红 |
| 5–6 | 版本号长度 65 / 校验和允许大写 | 各 1 红 |
| 7–8 | 大小上限 +1 / 状态少 `DELETED` | 各 1 红 |
| 9–10 | 文件类型少 `RPM` / 存储键不再禁空白 | 各 1 红 |
| 11–12 | **`FILE` 分支漏 `oci_tag IS NULL`** / **`OCI` 分支漏 `storage_key IS NULL`** | 各 1 红 |
| 13–14 | 删除形状改单向 / 仓库名不再要求规范形态 | 各 1 红 |
| 15–16 | 版本唯一索引不再部分索引 / 仓库名唯一索引被加上谓词 | 各 1 红 |
| 17–20 | 领域层：`RepositoryName` 不 trim / 名称上限 65 / 版本号长度 65 / `Checksum` 不归一 | 各 1 红 |
| 21–24 | `SizeBytes.HARD_MAX` +1 / 保留期硬上限 3651 / 不按配置收紧 / `FileType` 不转大写 | 各 1 红 |
| 25–28 | `isTerminal` 取反 / `softDelete` 不写删除时刻 / `FILE` 不拒 OCI / `OCI` 不拒文件类型 | 各 1 红 |

#### 三个坑

1. ⚠️ **分支必须是「纯合取」，否则解析结果不可信。** 变异 11 把
   `AND oci_tag IS NULL` 改成 `AND oci_tag IS NULL OR TRUE`（语义上放行一切），
   测试**全绿** —— 因为解析器只认 `IS NULL` / `IS NOT NULL` 两种子句，它照旧读到
   「oci_tag 必须为空」。修法：解析前断言每个分支**不含 ` OR `**。
   **判据：解析成功 ≠ 语义正确。解析器能识别的语法之外的东西，必须显式禁止，
   而不是「没识别到就当不存在」。**
2. **`IS NULL` 与 `IS NOT NULL` 的正则不会互相误配**，但**必须分开收集**：
   `(\w+)\s+IS NULL` 在 `col IS NOT NULL` 上**不会**命中（`IS ` 后面是 `NOT`），
   这一点与「形状约束统一解析」那次不同 —— 那里要显式区分，这里天然安全。
   仍然分开写，是因为**两边的失败信息不同**（缺必填 vs 多必空）。
3. **`uk_artifact_repo_name` 是普通唯一索引，不是部分索引**：仓库**不可删**（只停用），
   所以没有 `deleted_at` 可过滤。反过来 `uk_artifact_version` 必须带谓词。
   这两条一起断言，才能防「顺手统一写法」把其中一个改错。

---

## 二、应用层（命令服务的**顺序**与降级）

| # | 用例 | 断言 |
|---|---|---|
| 1620 | ⚠️ 登记的顺序 | 仓库不存在 → 404 **先于**形状校验（构造「仓库不存在 + 版本非法」，断言拿到 404） |
| 1621 | ⚠️ 登记的顺序 | 形状非法 → **先于**调 M19（用 `verify(never()).requireIssued`） |
| 1622 | ⚠️ **M19 缺失 → 写失败** | `ObjectProvider` 为空 → `ARTIFACT_STORAGE_UNAVAILABLE`（**502**），不是「跳过校验接受」 |
| 1623 | ⚠️ M19 的码**原样透出** | `requireIssued` 抛 `STORAGE_KEY_NOT_ISSUED` → 响应的 code 就是它（**不翻译**） |
| 1624 | ⚠️ 字节没到 → 400 | `findSnapshot` 返回 `status=PENDING`（`isReady()==false`）→ `ARTIFACT_STORAGE_NOT_READY` |
| 1625 | ⚠️ M14 缺失 → **跳过**校验 | `CiRunFacade` 为空 + 给了 `sourceRunId` → 登记成功 + WARN（溯源不是安全边界） |
| 1626 | `sourceRunId` 不存在 → 404 | M14 有、但 `findResult` 为空 → `ARTIFACT_SOURCE_RUN_NOT_FOUND` |
| 1627 | ⚠️ `sourceRunId` **不校验状态** | run 是 `FAILED` → 仍可登记（失败构建也要留产物） |
| 1628 | ⚠️ 删除的两段顺序 | 先 `softDelete`（事务内）后删字节；**字节删除抛错** → 记录仍是 `DELETED`（可接受）+ WARN |
| 1629 | 删除幂等性 | 第二次 → 409 `ARTIFACT_ALREADY_DELETED` |
| 1630 | ⚠️ `purge` 部分失败不报错 | 3 个过期、第 2 个删字节失败 → `{purged:2, failed:1}` + 200 |
| 1631 | `purge` 无可清理 | `{purged:0}` + 200（不是错误码） |
| 1632 | ⚠️ `purge` 只处理 `kind=FILE` | OCI 制品**不被 purge 动**（它没有字节）—— 断言 OCI 的 `status` 仍是 `AVAILABLE` |
| 1633 | 仓库停用 → 登记被拒 | 409 `ARTIFACT_REPOSITORY_DISABLED`；⚠️ 但**下载仍可用** |

---

## 三、持久化集成（真库 —— `-Dnexora.test.datasource=local`）

| # | 用例 | 断言 |
|---|---|---|
| 1640 | 仓库往返 | 建 → 查 → 字段一致；`kind` / `retentionDays` / `enabled` |
| 1641 | 重名仓库 → 409 | 库层唯一索引（**不是**「先查再插」） |
| 1642 | ⚠️ 乐观锁：过期 version | `updateWithVersion` 返回空（**0 行**）—— 断言 `version` 没被改 |
| 1643 | ⚠️ 同仓库同版本重复 → 409 | 部分唯一索引 `uk_artifact_version` |
| 1644 | ⚠️ **软删后同版本可重发** | 软删 → 再登记同版本 → 成功（部分索引的谓词生效） |
| 1645 | ⚠️ 条件更新（删除） | `transition` 用 `WHERE status='AVAILABLE'`；对已删的行 → 0 行 |
| 1646 | 双向载荷（库层兜底） | 直接 `INSERT` 一条「OCI 带 storage_key」→ 被 `ck_artifact_payload_shape` 拒 |
| 1647 | 过期派生（SQL 侧） | 用 `created_at` 手工改到 40 天前 + `retention_days=30` → 列表查询的 `expired` 为真 |
| 1648 | ⚠️ **一个用例最多一次数据库级失败且收尾** | 1641/1643 的冲突断言是**该用例最后一个数据库动作**（`MEMORY.md` 2.24⑥：PG 唯一冲突后事务已中止，后续语句报 25P02） |

---

## 四、API 集成（12 端点）

| # | 用例 | 断言 |
|---|---|---|
| 1650 | 未登录 | 401（**12 条全部**） |
| 1651 | 缺权限 | `artifact:view` 之外的角色：写端点 403 |
| 1652 | ⚠️ **越权（跨租户）** | 租户 A 的制品 id，用租户 B 的会话查 / 删 → **404**（不是 403 —— 不泄漏「存在」） |
| 1653 | 428（5 处） | 缺 `confirmed` → 428（**逐条**：建仓库 / 改仓库 / 登记 / 删除 / purge） |
| 1654 | 201 / 202 语义 | 建仓库 201、登记 201；**没有 202**（本模块无异步动作） |
| 1655 | ⚠️ `PATCH` 带 `kind` | **不改到** `kind`（Jackson 忽略未知字段 → 断言 `kind` 不变） |
| 1656 | ⚠️ `pageSize` 夹取 | `pageSize=100000` → 返回条数 ≤ `pageMaxSize`（**不是 400**） |
| 1657 | ⚠️ `expired` 筛选 | `expired=true` 只返回已过期的；`false` 只返回未过期的 |
| 1658 | ⚠️ `q` 不搜 `storageKey` | 用 `storageKey` 的一段去搜 → **查不到**（`04` §3.2） |
| 1659 | 下载：FILE 的 `downloadUrl` 为 null | 返回 `storageKey` + `hint`（**不代理字节**） |
| 1660 | 下载：OCI 给 Harbor 链接 | `downloadUrl` 含配置的 registry 基址；未配置 → `null` + `hint` |
| 1661 | ⚠️ 下载写审计 | `ARTIFACT_DOWNLOAD_ISSUED` 有一条（`detail` **不含** storageKey 全文） |
| 1662 | `verify`：OCI 不核对 | `ready: null` + `hint`（不报错） |
| 1663 | `verify`：M19 缺失 | 502 `ARTIFACT_STORAGE_UNAVAILABLE` |
| 1664 | ⚠️ 错误码**恰好 20 个** | 枚举 `values().length == 20` |
| 1665 | 错误码 HTTP 映射 | 逐条与 `04` §四 对账（20 条） |

---

## 五、架构守卫（`DeploymentArchitectureTest` 同款，新建 `ArtifactArchitectureTest`）

| # | 规则 | 说明 |
|---|---|---|
| 1670 | **分析范围非空** | 本模块类数 > 25 + 一个已知类型存在（防包名写错 = 空匹配全绿） |
| 1671 | 领域层不得依赖外层 | `domain..` 不依赖 `application/adapter/infrastructure` |
| 1672 | 领域层不得依赖 Spring 容器 | 只禁 `stereotype/context/transaction`（`ArtifactErrorCode` 用 `HttpStatus` 是纯数据） |
| 1673 | 不得依赖其它模块的非 `api` 包 | 只能走 `storage.api` / `cicd.api` |
| 1674 | 控制器必须在 `adapter.input.web` | —— |
| 1675 | **没有 `api` 包** | `01` D212（零调用方的契约不预先声明） |
| 1676 | **没有 `events` 包** | `06`（0 事件） |
| 1677 | ⚠️ **审计动作恰好 5 个** | 反射读 `ArtifactWriteSupport` 的常量（`MEMORY.md` 4.11 同族：数量守卫逼你解释） |
| 1678 | ⚠️ 仓库聚合**没有** `changeKind` 方法 | 反射断言（D207「建时定死」的形状保证） |

---

## 六、前端（`frontend/src/modules/artifact/`）

| # | 用例 | 断言 |
|---|---|---|
| 1680 | `formatSize` | `0` → `0 B`；`1024` → `1.0 KiB`；`1048576` → `1.0 MiB`；⚠️ OCI 的 `sizeBytes=0` 在**页面**显示 `—`（由 `formatSize` 的调用点判，不在函数里判） |
| 1681 | `formatFileType` / `formatKind` | 7 种全有中文；`OCI` 显示 `OCI` |
| 1682 | `isExpired` | `expiresAt=null` → false（永久）；过去 → true；未来 → false |
| 1683 | `describeRetention` | `0` → 「永久」；`30` → 「30 天」 |
| 1684 | 状态下拉与 formatter 同源 | —— |
| 1685 | `artifactModule` 三处一致 | `name`/`artifact`/`order=170` + navItems **恰好 2 项** + label 不与他人重名 |
| 1686 | 路由装配 | 3 页都能解析 + 每条带 `RequirePermission` + navItem 都指向真实路由 |
| 1687 | ⚠️ 路由守卫**红验证** | 临时删一条路由 → 断言变红 → 复原 |
| 1688 | 错误文案 parity（O-33） | `MODULE_PREFIXES` 加 `ARTIFACT_`；**20 个码里映射 19 个**（`STORAGE_KEY_REQUIRED` 不映射 —— 前端漏传是程序错误）；差异逐条登记 |

---

## 七、⚠️ 端到端冒烟（真 HTTP + 真 S3）

| # | 场景 | 说明 |
|---|---|---|
| 1690 | 建仓库（FILE / OCI） | 201 + 428 缺确认 |
| 1691 | **FILE 登记的完整四步** | 用 M19 的 `POST /storage/objects` 预分配 → **`curl -X PUT` 直传 S3** → `verify` → 登记 201 |
| 1692 | ⚠️ **未签发 key 被拒** | 手工编一个 key → 400（M19 的码） |
| 1693 | ⚠️ **字节没到被拒** | 预分配但不 PUT → 400 `ARTIFACT_STORAGE_NOT_READY` |
| 1694 | 下载 | FILE → `storageKey` → 调 M19 `download-url` → 拿到预签名地址（**不下载字节**，只验能签发） |
| 1695 | 同版本重发 → 409 | —— |
| 1696 | 软删后重发 → 201 | —— |
| 1697 | 过期 + purge | 把 `retention_days` 改成 0 前先造一条老数据（SQL 改 `created_at`）→ `expired=true` → purge → `{purged:1}` |

---

## 八、⚠️ 未覆盖项（如实登记 —— 这一节不许写「已覆盖」）

| # | 未覆盖 | 为什么 | 风险 |
|---|---|---|---|
| 1 | **OCI 坐标的真实性** | 平台没有 Harbor 凭据（D203）→ 不核对 digest 存在 | 写错 digest 不会被拦（`00` §六 #1）。**由用户负责**，页面 `hint` 已说明 |
| 2 | **Harbor 实例可达性** | 同 #1 | 平台**不拼 Harbor 页面地址**（`04` §3.4 的实现期修正：`downloadUrl` 恒为 null，只给 `docker pull` 命令）—— 命令本身由坐标逐字拼成，**不会错**；但它指向的实例是否可达仍由用户负责 |
| 3 | **>8 MiB 文件上传** | M19 的分片上传**未接通**（其 hook 明确抛错） | ⚠️ **本模块的实际单文件上限是 8 MiB**，不是配置的 2 GiB。`07` §3.4 已在对话框里明说 |
| 4 | **字节的删除** | ⚠️ **本模块根本不删字节**（`02` §3.6 的实现期修正）：M19 门面没有删除方法，且「按 key 删」会让 `artifact:manage` 绕过 `storage:delete` | 残留字节占配额 —— **已知且显式告知**（`purge` 返回 `bytesRetained: true` + `hint`，删除确认文案也写明） |
| 5 | **`storageKey` 被 M19 侧删除后的自愈** | 只能靠 `verify` 手动核对 | 列表会显示「可用」而下载 404 —— `verify` 是用户的核对手段 |
| 6 | **`artifact.kind = repository.kind` 的库层保证** | 跨表规则，CHECK 表达不了（`03` §四 #1） | 绕过应用层直接插库可违反 |
| 7 | **多租户并发登记的竞态** | 唯一索引是最终闸门，但 409 的 message 不带「已有那条的 id」 | 与 M15 的并发闸门不同（那里能带 id，因为能安全地再查一次；这里唯一冲突后事务已中止） |

⚠️ **第 3 条最要紧**：它是**跨模块的真实约束**（M19 的分片未接通），
而不是本模块的疏漏。→ 必须在 `00` §六 与 `07` §3.4 都写明（**已写**）。

---

## 九、下一步：开工顺序

```text
① M03 第 8 次四处注册（4 点 / 3 高危 / member 恰好 14）
② V1600 迁移（已「真插一条」25/25）
③ 领域层（值对象 → 聚合 → 引用拼装）+ 单测
④ 持久化（实体 / Mapper / 仓储）+ 集成测试
⑤ 应用层（写支持 / 命令 / 查询）+ M19 缺失路径
⑥ Web 层（12 端点）+ API 集成
⑦ 架构守卫（含「恰好 5 个审计动作」）+ 红验证
⑧ 前端 3 页 + 2 菜单 + 4 个测试文件
⑨ 端到端冒烟（真 S3）+ 清理
```

---

## 十、⚠️ 实现结果（2026-10-20）

| 层 | 用例数 | 结果 |
|---|---|---|
| 领域单测（`ArtifactTest` 13 / `ArtifactRepositoryTest` 9 / `ArtifactErrorCodeTest` 5） | **27** | 全绿 |
| 架构守卫（`ArtifactArchitectureTest`） | **9** | 全绿（含「审计动作恰好 5 个」+「仓储无 update」+「没有 api / events 包」） |
| 持久化集成（真库 `ArtifactRepositoryIntegrationTest`） | **8** | 全绿（部分唯一索引的软删释放 / 条件更新 0 行 / 过期窗口按仓库保留期 / 大小写不敏感搜索 / 乐观锁 0 行） |
| IAM 权限守卫（`IamPermissionCatalogTest`） | **29** | 全绿（member 全集 13 → **14**；artifact 恰好 4 点 / 高危恰好 3） |
| 前端（`artifact` 模块 3 个测试文件） | **22** | 全绿（描述符 6 / 路由装配 6 / 展示格式化 10） |
| 前端全量 | **589** | 全绿（含 O-33 文案守卫：M16 的 19 条差异已登记） |

⚠️ **实现期发现并回写的三处设计缺陷**（都不是笔误，是「设计稿没算到」）：
1. `02` §七 的单文件上限键**默认值读不出来**（`Integer.MAX_VALUE` 比 2 GiB 小 1，而 M04 只有 `findInt`）
   → 单位改为 **MiB**；
2. `04` §3.4 的 OCI `downloadUrl` 是**猜的**（Harbor 的 project 段既可能是名字也可能是 id）
   → 改为恒 `null` + 精确的 `docker pull` 命令；
3. `02` §3.5 的「删存储对象」**做不到**（门面无删除方法；给了就是跨模块提权）
   → 只删登记记录 + 显式告知字节仍在（`02` §3.6）。

### 10.1 真实 HTTP 冒烟（`nexora_e2e` 真库 + Flyway 实跑 `V1600`）—— **47/47**

脚本 `.workbuddy-ai/e2e/m16_smoke.py`。覆盖并实测通过：

- **限额**：三个字段齐全、`maxFileSizeBytes == 2048 × 1024 × 1024`（⚠️ 验证 MiB 换算真的对）；
- **仓库**：428（缺 `confirmed`）/ 201（`version=0`、计数为 0）/ 409 重名 / 409 过期 `version` /
  400 保留期越界 / 400 空名称 / 改仓库后 `version` 涨到 1；
- **登记（OCI 全链）**：201 + `artifactRef` 拼装 + `repositoryName` 后端补齐 +
  **永久仓库 `expiresAt = null`**（不是 1970）+ 同版本 409；
- **形状拒绝 5 类**：类型不一致 / FILE 缺 `storageKey` / OCI 缺坐标 / sha256 63 位 / 版本号带空格；
- **404 两类**：仓库不存在 / 来源 run 不存在；
- ⚠️ **`status=EXPIRED` → 400**（实测确认：不静默返回全部）与 `kind=OCL` → 400；
- **列表筛选**：`repositoryId` / `expired=true`（0 条）/ `expired=false`（1 条）/ `q` 模糊 /
  `pageSize=9999` **夹取**（不是 400）；
- **详情 / 引用 / 下载 / 核对**：sha256 回显；`artifactRef`；**OCI `downloadUrl = null` +
  `pullReference`**；**核对 `ready = null`**（核不了 ≠ false）；
- **删除**：428 → 200（`DELETED` + `deletedAt`）→ 再删 404 → 详情 404 → `status=DELETED` 查得到；
- **软删后同版本重发 201**（部分唯一索引的谓词真的生效）；
- **清理**：无可清理 → `200 purged=0`（不是错误）+ `bytesRetained: true` + 缺确认 428。

⚠️ 登录账号的 `artifact:*` **4 个权限点运行时可见** —— M03 第 8 次注册真的生效
（不只是测试里的静态断言）。
⚠️ 冒烟数据已清（2 表归零），后端已停（避免锁 jar）。

⚠️ **本轮仍未做**：
- **真 S3 端到端冒烟**（FILE 制品的 登记 → 下载预签名 → 核对 → 清理）—— 需要真实上传，
  且 M19 的分片未接通（>8 MiB 必失败）。**未跑**，如实登记；
  ⚠️ 因此 `requireIssued` / `requireBytesReady` 的**运行时**路径只有单测覆盖；
- `ARTIFACT_STORAGE_UNAVAILABLE`（502）的运行时路径只由单测覆盖（缺 M19 的上下文）——
  真机验证需要「禁用 M19 启动一次」，本轮未做。
