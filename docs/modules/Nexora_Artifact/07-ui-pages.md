# Nexora_Artifact（M16）　07　前端页面

> 承接 `00` §八（§34 缺口）、`04`（12 端点）、`05`（4 个权限点）。
> ⚠️ **本模块的页面全部是新增的** —— §34 的页面清单里**没有「制品」段**（`00` §八）。

---

## 一、⚠️ §34 的缺口（与 M14/M15 同型）

**事实**（2026-10-19 逐行核实）：§34 的段是
`工作台 / 企业 / 项目 / 测试 / 运维 / CI-CD / 部署 / 监控 / …`——「制品」只作为
CI/CD 段里的一句「Git → Build → Artifact → Deploy」出现，**没有页面条目**。

**处置**：新增 **3 页**（§二）；**回写 §34**（新增 `## 制品` 段）。

---

## 二、页面清单（**3 页**）与侧栏注册（**2 项**）

| # | 路由 | 页面 | 路由权限 | 端点（`04`） |
|---|---|---|---|---|
| 1 | `/artifacts` | **制品**（列表 + 登记入口 + 筛选） | `artifact:view` | 4 / 5 / 12 |
| 2 | `/artifacts/:id` | **制品详情**（元数据 + 下载 / 复制引用 / 核对字节 / 删除） | `artifact:view` | 6 / 7 / 8 / 9 / 10 |
| 3 | `/artifacts/repositories` | **制品仓库**（建 / 改 / 停用 / 保留期） | `artifact:view` | 1 / 2 / 3 |

⚠️ **3 页全挂 `artifact:view`**（读权限点单一 —— 与 M13/M14/M15/M17 同形）；
写能力在**按钮级**用 `Can` 逐点判（§六）。

### 2.1 侧栏注册 **2** 项

| `to` | `label` | `icon`（lucide-react —— **已逐个核实存在**，2026-10-19） |
|---|---|---|
| `/artifacts` | 制品 | `Package` |
| `/artifacts/repositories` | 制品仓库 | `Boxes` |

⚠️ 为什么是 2 项而不是 3：**制品详情是下钻**（从列表点进去）。

### 2.2 菜单归属与 order

- `order: 170`（**读自** `application.yml` 的 `nexora.modules.artifact.order: 170` —— 实测）；
  渲染在 M15（160）与 M17（180）之间；
- `name: "artifact"` / `artifact: "Nexora_Artifact"` / `displayName: "制品"` —— 与后端逐字一致。

⚠️ **菜单不按权限过滤**（平台现状 `O-52`）：本模块**按现状设计**。

---

## 三、制品列表 `/artifacts`

### 3.1 布局

```text
[标题行]  制品                          [＋登记制品]     ← Can artifact:manage
[筛选行]  仓库▾ 类型▾ 状态▾ [只看已过期] [搜索版本…]
[表格]    版本 | 仓库 | 类型 | 大小 | 来源构建 | 登记时间 | 状态 | 操作
[底部]    分页
```

### 3.2 表格列

| 列 | 内容 |
|---|---|
| 版本 | `version`（链接 → 详情）；`kind=OCI` 加 `OCI` 小 badge |
| 仓库 | 仓库名（⚠️ 需要 `repositories` 查询补齐 —— 列表接口只返回 `repositoryId`？**不**：`04` §2.2 返回 `repositoryName`，见下） |
| 类型 | `FILE` → `fileType`（JAR/ZIP/…）；`OCI` → `OCI` |
| 大小 | `sizeBytes` 人类可读（`1.2 MiB`）；⚠️ `OCI` 且 `sizeBytes=0` → 显示 `—`（不是 `0 B`） |
| 来源构建 | `sourceRunId`（有则链接到 `/ci/runs/{id}`；无 → `—`） |
| 登记时间 | **相对时间** + `title` 绝对时间 |
| 状态 | `AVAILABLE` 正常 / `EXPIRED`（**醒目**）/ `DELETED` 灰 |
| 操作 | 「查看」 |

⚠️ **`repositoryName` 由后端补齐**（`04` §2.2 的返回列）—— 前端**不**自己 join
（列表里逐个查仓库 = N+1 次请求；而仓库是个位数，后端一次查完）。

⚠️ **「已过期」用醒目色**：它是「该清理了」的信号，而清理是**人的动作**（`01` D204）。

### 3.3 ⚠️ 三种「空」要分得开

| 状态 | 页面必须 |
|---|---|
| 列表空 + **仓库也空** | 「还没有制品仓库 —— 制品要先归到一个仓库（OCI 镜像 / 文件）」+ 按钮「去建仓库」→ `/artifacts/repositories` |
| 列表空 + 有仓库 | 「还没有制品 —— 每次构建产出一个制品，登记后可以下载与引用」+「登记制品」 |
| 筛选无结果 | 「没有符合条件的制品」+「清除筛选」 |
| 有数据 | 正常渲染 |

### 3.4 ⚠️⚠️ 登记对话框：**复用 M19 的上传编排**

```text
[仓库▾] [版本] [类型 FILE/OCI] [描述]
  FILE：文件选择（FileDropzone）→ 自动算 sha256 → 上传（uploadFile）→ 登记
  OCI ：registry / project / repository / tag / sha256 → 直接登记
```

⚠️⚠️ **FILE 的登记是四步**（`01` D202 的三段式 + 前端算校验和）：

| # | 动作 | 谁做 |
|---|---|---|
| ① | 预分配 key | `uploadFile`（内部调 `POST /storage/objects`） |
| ② | 直传对象存储 | `uploadFile`（原生 `fetch`，**不带平台令牌**） |
| ③ | 服务端核实字节 | `uploadFile`（`POST /storage/objects/{id}/verify`） |
| ④ | **登记** | 本模块 `POST /artifact/artifacts`（带 `storageKey`） |

⚠️ **绝不自己实现上传**：M19 的 `use-presigned-upload` 已经把「三步的顺序依赖」收在一处，
且它明确**只允许在那一步用原生 `fetch`**（打的是对象存储域名，带平台令牌会**凭据外泄**）。
→ 本模块直接 `import { uploadFile } from "@/modules/storage"`（跨模块 import 有先例：
`useServers` / `useAuthStore`）。

⚠️⚠️ **sha256 由前端算**（`crypto.subtle.digest("SHA-256", buffer)`）：
后端**拿不到字节**（字节在对象存储里），无法自己算。
→ 计算失败（非安全上下文等）时**阻止提交并明说**，不要提交一个假校验和。

⚠️⚠️ **单文件上限实际是 8 MiB，不是配置的 2 GiB**：
M19 的**分片上传尚未接通**（其 `use-presigned-upload` 在 `>8 MiB` 时**明确抛错**）。
→ 本模块**不掩盖**这个约束：文件超过 8 MiB 时对话框直接提示
「当前存储模块只支持 8 MiB 以内的单文件上传（分片上传未接通）」，
而不是让用户等 30 秒后看到一个后端错误（`00` §六 已登记）。

### 3.5 筛选

- `repositoryId` / `kind` / `status` / `expired` / `q` 全是**服务端参数**（`04` 端点 4）；
- ⚠️ **没有 `status=EXPIRED`**：过期是 `expired=true`（`02` §3.2）。

---

## 四、制品详情 `/artifacts/:id`（⭐ 主页面）

### 4.1 布局（三段）

```text
[头部]   版本 · 类型 badge · 仓库 · 大小 · 状态（含「已过期」）
[动作]   下载 / 复制 artifactRef / 核对字节 / 删除      ← 逐按钮 Can 判
[元数据] 校验和 / 存储键 / OCI 坐标 / 来源构建 / 描述 / 登记时间
```

### 4.2 ⚠️ 头部必须显示的事实

| 字段 | 为什么 |
|---|---|
| `sha256` | **校验和是制品的身份** —— 用户复制它去比对目标机上的文件 |
| `expiresAt` | 过期**时间**（不是「已过期」三个字）—— 用户要判断「还能留多久」 |
| `sourceRunId` | 「这个版本是哪次构建出来的」—— 出问题时的第一条线索 |
| `kind` | 决定下面显示「存储键」还是「OCI 坐标」 |

### 4.3 ⚠️ 动作区（逐按钮 `Can`）

| 动作 | 权限 | 说明 |
|---|---|---|
| **下载** | `artifact:download` | FILE → 用 `storageKey` 调 M19 的 `download-url` 拿预签名地址再 `location.href`；OCI → **显示 `docker pull <pullReference>`**（⚠️ `downloadUrl` 恒为 null —— `04` §3.4 的实现期修正） |
| **复制 artifactRef** | `artifact:view` | 调端点 9 拿字符串 → `navigator.clipboard`；⚠️ 失败时**回落到显示文本供手选**（不要静默） |
| **核对字节** | `artifact:view` | 调端点 10 → 显示「对象状态：READY / 不存在」；⚠️ **OCI 不核对**（无凭据）→ 显示说明 |
| **删除** | `artifact:manage` | ConfirmDialog（destructive）：「发布历史会保留引用字符串，但**字节不会在这里被删除** —— 需在「存储」页按 `storage:delete` 清理」（⚠️ `02` §3.6 的实现期修正） |

⚠️⚠️ **下载的两道门要在文案里说清**：
「下载需要 `artifact:download`（本模块）**与** `storage:download`（存储模块）——
缺一个都会被拒」。⚠️ 否则用户拿到 403 会以为是本模块的问题。

⚠️ **删除的确认文案必须写「字节会被删」**：软删记录 + 删对象是**两个动作**
（`02` §3.5），用户以为「删记录」和「删文件」是同一件事 —— 这里要说明。

### 4.4 ⚠️ 过期 ≠ 不可用

`EXPIRED` 的制品**仍可下载**（`01` D204）。页面在「已过期」badge 旁给一行小字：
「已过期只表示「该清理了」—— 制品仍可下载，清理由管理员手动执行」。

---

## 五、制品仓库 `/artifacts/repositories`

### 5.1 列表

| 列 | 内容 |
|---|---|
| **类型** | ⚠️ **第一列**：`OCI` / `FILE` —— 它决定这个仓库里能放什么，且**建后不可改** |
| 名称 | `name`（点开编辑） |
| 制品数 | `artifactCount` |
| 已过期 | `expiredCount`（>0 时醒目） |
| 保留期 | `retentionDays`（`0` → 「永久」） |
| 启用 | 启用 / 停用 badge |
| 操作 | 编辑（`Can artifact:manage`）+ **清理过期**（`Can artifact:purge`） |

⚠️ **没有删除**（仓库不可删 —— `02` §2.2 不变式 4）。

### 5.2 新建 / 编辑

| 字段 | 规则 |
|---|---|
| 名称 | 租户内唯一 |
| **类型** | **新建时可选；编辑时禁用 + 说明**「仓库类型建后不可改（一个仓库里混 OCI 与文件会让「怎么下载」没有统一答案）」 |
| 保留期（天） | `0` = 永久；上限见限额 |
| 描述 | 可空 |
| 启用 | Switch |

⚠️ **缩短保留期的确认文案**（这是本模块最需要强调的一处）：
「缩短到 N 天后，**已登记的 M 个制品会立刻变成「已过期」**（仍可下载，但会出现在待清理列表里）。
清理是另一个动作，不会自动发生。」

### 5.3 清理过期（`artifact:purge`）

- 按钮在**仓库行**上（不是列表顶部）：清理是**按仓库**的语义（`04` 端点 11 的 `repositoryId`）；
- ConfirmDialog（destructive + `requireReason`? 否 —— 确认位够）：
  「将删除「仓库名」下**所有已过期**的制品（**含对象存储里的字节，不可逆**）」；
- 结果提示：「已清理 N 个，失败 M 个」（⚠️ 部分失败**如实显示**，不合并成「完成」）。

---

## 六、权限与页面可见性

| 位置 | 权限 | 处置 |
|---|---|---|
| 登记制品 / 删制品 / 改仓库 | `artifact:manage` | **不渲染** |
| 下载 | `artifact:download` | **不渲染** |
| 清理过期 | `artifact:purge` | **不渲染** |
| 复制 artifactRef / 核对字节 | `artifact:view` | 渲染 |

⚠️ `TENANT_MEMBER`（只有 `artifact:view`）看到的：2 个菜单项 + 全部列表 + 详情（含校验和与坐标）
+ **每一个写按钮与下载按钮都不渲染**。

---

## 七、组件复用与模块内组件

### 7.1 复用

| 组件 / 函数 | 来源 | 用途 |
|---|---|---|
| `Can` / `RequirePermission` | `@/app/permissions` | 权限 |
| `DataTable` / `DataState` | `@/components/` | 列表 / 四态 |
| **`uploadFile` / `FileDropzone`** | **`@/modules/storage`** | ⚠️ 上传编排（§3.4） |
| `ConfirmDialog` / `FormDialog` / `Badge` / `Switch` / `Select` / `Input` / `Button` / `Alert` | `@/components/` | 直接复用 |

⚠️ **不新增 `components/ui/` 组件**。

### 7.2 模块内组件

| 组件 | 用在哪 | 说明 |
|---|---|---|
| `ArtifactTypeBadge` | 列表 / 详情 | `FILE` + `fileType` / `OCI` → badge；**两处以上**出现才抽 |

⚠️ **登记对话框不抽**：只有列表页一处。
⚠️ **上传进度条不抽**：直接用 M19 的 `UploadProgress`。

### 7.3 lib 三件（各带测试）

| 文件 | 内容 |
|---|---|
| `lib/artifact-keys.ts` | 查询 key（⚠️ 参数进 key） |
| `lib/artifact-display.ts` | `formatKind` / `formatFileType` / `formatSize`（B/KiB/MiB/GiB）/ `formatArtifactStatus` / `isExpired` / `formatRelativeTime` / `formatDeployTime` / `describeRetention` |
| `lib/artifact-error-messages.ts` | `describeArtifactError()`（**没有映射时回落后端 `message`**）+ 覆盖 **19 个** |

⚠️ **20 个码里只映射 19 个**：`ARTIFACT_STORAGE_UNAVAILABLE`（502）**不映射**？
—— 不，**它要映射**（用户需要知道「这是平台问题，不是你填错了」）。
**不映射的是 `ARTIFACT_VERSION_CONFLICT`**？—— 也要映射。
→ 重新数：20 个码里，**`ARTIFACT_STORAGE_KEY_REQUIRED` 不映射**（它只可能来自「前端漏传」——
那是程序错误，不是用户错误；映射它等于给一个用户永远看不到的码写文案）。
→ **覆盖 19 个**，如实登记这条差异。

⚠️ **O-33 守卫纳入**：`MODULE_PREFIXES` 加 **`"ARTIFACT_"`**（第 10 个前缀）、
`BACKEND_ENUMS` 加 `ArtifactErrorCode.java`；每条差异逐条登记 `KNOWN_DIFFERENCES`。

---

## 八、本稿对上游文档的回写清单

| # | 对象 | 回写内容 | 状态 |
|---|---|---|---|
| 1 | §34（权威文档） | 新增 **`## 制品`** 段（制品 / 制品仓库 2 项 + 详情为下钻） | ⏳ 实现期前执行 |
| 2 | `00-scope.md` §八 | 「§34 无段落」的发现与 3 页的由来 | ✅（`00` 已写） |
| 3 | `ROADMAP.md` | M16 块（设计完成）+ 新增 `TD-19`（若发现新债） | ⏳ |

---

## 九、下一步

`08-reference-projects.md`：Harbor（**Apache-2.0，一手 LICENSE 已核**）+ 参考什么 / 不参考什么。
