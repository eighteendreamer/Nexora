# 待拍板事项：逐条建议（2026-10-31）

> **用途**：把散在 `OPEN-DECISIONS.md` / `PENDING-DECISIONS-COST.md` 里挂着「需要你定」的 **12 条**
> 收成一张可一次性拍板的单子。每条给出**明确推荐**、**理由**、**代价**、**拍板后我会做什么**。
>
> **本文不改任何代码。** 逐条的「现状」都**当场核实过**（`grep` / `psql` / 读源码），
> 与 `PENDING-DECISIONS-COST.md` 的既有描述一致的部分不重复论证，只标「同上」。
>
> 关联：`OPEN-DECISIONS.md`（完整背景）、`PENDING-DECISIONS-COST.md`（O-58~O-62 的方案对照）、
> `HANDOFF.md`（联调深度）、`PROGRESS.md`（交付记录）。

---

## 零、一句话总览（照这个表拍就行）

| 编号 | 一句话问题 | 我的推荐 | 代价 | 阻塞上线？ |
|---|---|---|---|---|
| **O-58** | 租户所有者能改**全平台** AI 模型配置（实测 201 写进去了） | **① 新增平台级权限点**，并删 `IamPermissionCatalog:412` 的 `"ai:"` 前缀 | 中 | ⚠️ **是**（越权） |
| **O-49** | `notification_provider.credential_ref` 指向一个**不存在的密钥管理** → 真实 SMTP/Webhook 投递**永远发不出** | **① 复用 M10 既有约定**：加 `encrypted_secret` 列，用 `SecretCipher` | 中 | ⚠️ **是**（功能空壳） |
| **O-47** | 附件 `storageKey`：M07 返回（能下载）、M08/M09 不返回（下载接不上） | **① 三模块统一返回 `storageKey`** | 低 | ⚠️ 是（M08/M09 下载不可用） |
| **O-60** | 停用企业**不影响**其下项目（事件零订阅） | **② 写明「停用只挡新开通、不冻结存量数据」**（并顺带说明租户级同此） | 零 | 否（但要写明） |
| **O-59** | 告警响了但**开箱不通知任何人**（无预置模板/工作流） | **① 预置模板 + 工作流**（收件人取「租户所有者」角色） | 中 | 否（配置后可用） |
| **O-50** | 「被偏好拦掉的渠道」不建投递行 → 查不到「为什么没发」 | **① 建投递行**（`SUPPRESSED` 态） | 低 | 否 |
| **O-67** | M07 的「截断」两个来源共用一个 `impact`，文案只说了其中一种 | **① 拆成两个 `impact`** | 中低 | 否 |
| **O-66** | M10 上传白名单前缀配成根 `/` 时不匹配任何路径 | **① 保持现状 + 写明「前缀不得为根」** | 零 | 否（方向安全） |
| **O-62** | §42 的 `HTTP requests` / `Application traffic` 零实现 | **① 不做并写明**（与 M12 D2「不引入 Prometheus」冲突） | 零 | 否 |
| **O-61** | 「工作台」整段无人认领（3 项零落点） | **② 不做并写明**（4/7 项内容别处已可达） | 零 | 否 |
| **O-5** | M04 契约有 `/system/i18n`、`/system/file-configs`，但**没有 Controller** | **② 从契约删除并标「后续交付」** | 低 | 否 |
| **O-7** | 部门移动/停用事件订阅未接线（M03 无缓存，订阅是空转） | **③ 明确「不做缓存，因此不需要订阅」并结案** | 零 | 否 |
| **e2e** | 33 个验证脚本在 `.gitignore` 里，docs 引用 65 行 | **① 移到 `scripts/e2e/` 纳入版本控制**（先删 13 处明文口令） | 中 | 否 |

**建议的拍板批次**（按风险，不按编号）：

1. **第一批（安全/功能，建议立刻做）**：O-58、O-49、O-47。
2. **第二批（写明即可，零代价，可以一次全批）**：O-60、O-66、O-62、O-61、O-5、O-7。
3. **第三批（体验与卫生）**：O-59、O-50、O-67、e2e。

---

## 零之二、拍板与执行状态（2026-10-31）

> 用户已**一次拍完整批**（12 条全部按推荐），执行按第一批 → 第二批 → 第三批推进。

| 编号 | 状态 | 提交 / 证据 |
|---|---|---|
| **O-58** | ✅ **已交付** | 见下「O-58 落地记录」 |
| **O-49** | ✅ **已交付** | 见下「O-49 落地记录」 |
| **O-47** | ✅ **已交付** | 见下「O-47 落地记录」 |
| O-60 / O-66 / O-62 / O-61 / O-5 / O-7 | ✅ **已交付（纯文档）** | 见下「第二批落地记录」 |
| **O-67 / O-50** | ✅ **已交付（代码 + 文档）** | 见下「第三批（前两条）落地记录」 |
| **O-59** | ✅ **已交付（代码 + 文档）** | 见下「O-59 落地记录」 |
| **e2e** | ✅ **已交付（脚本迁入版本控制 + 13 处口令清零）** | 见下「附：e2e 资产归属」 |

### 第二批落地记录（O-60 / O-66 / O-62 / O-61 / O-5 / O-7，纯文档）

六条**全部只改文档、零代码改动**，所以没有「红验证」可做；取而代之的是**每条都给了一个
「将来谁要改它，第一步会让哪条判据变红」**——否则这类结案就只是「写了一句话」。

| 编号 | 改了哪几处 | 判据 / 钉子 |
|---|---|---|
| **O-60** | `Nexora_Project/06-event-contract.md` §4.1 第 4 行 + §4.2.4；`Nexora_Tenant/01-module-design.md` §6.3、§8.2 | `OrganizationDisabledEvent` 只挡**新开通**；存量项目可见性**不翻转**。⚠️ 顺带更正 §6.3 一句**从未成立**的话（「`TenantContext` 有缓存」—— 全仓不存在 `nexora:tenant:{tenantId}`） |
| **O-66** | `Nexora_Server/00-scope.md` §3.8 后加 O-66 段；`09-test-plan.md` 新增 §7.2 | 「前缀不得为根」+ `normalizePrefix("/")` 仍是 `/`（fail-closed 方向安全） |
| **O-62** | `docs/TRAFFIC-CONTRACT-INVENTORY.md` §1.1 前置拍板段、§1.3 结案段 | 两项**不采集**；与 M12 **D2「不引入 Prometheus」**的冲突写明；§42 的 **8 档展示不受影响** |
| **O-61** | `docs/UI-PAGE-INVENTORY.md` §一 拍板小节 + §八 + 结论总览两处 | `ui-page-inventory.test.ts` **6 条守卫原样保留**（其中一条钉死「未实现」恰好这 3 条） |
| **O-5** | `Nexora_System/04-api-contract.md` §9 拆出 §9.2 + §11 两行；`09-test-plan.md` 新增 §7.1 | `grep -rn "i18n\|file-config"` 在 `adapter/input/web/` **零命中** —— 谁补端点，第一步就是让这条判据变红 |
| **O-7** | `Nexora_IAM/06-event-contract.md` §3.0 + §4 一行（**§3.0 与守卫 `DepartmentScopeCacheGuardTest` 3 项已于更早提交 `74a5522` 落地，本轮只补 §4 那行不一致**） | 成对不变式：无缓存 ⇒ 不订阅 / 有缓存 ⇒ **必须**订阅 |

> ⚠️ **本轮唯一发现的真不一致**：`Nexora_IAM/06-event-contract.md` §4「订阅关系总览」
> 仍把 `DepartmentMovedEvent` / `DepartmentDisabledEvent` 列为本模块订阅的事件，
> 而 §3.0 已写明不订阅 —— **同一份文档里两处相反**。已改 §4。
> 这类「正文改了、总览表没改」是文档型改动最常见的残留，**总览表必须与正文一起改**。

### O-58 落地记录（含一处**原建议漏掉**的必要改动）

按推荐①执行，但**比原建议多两件事**，都来自实测：

1. **不是「新增」而是「改名」**：原建议写「新增平台级权限点」，而真做的时候发现
   若保留 `ai:manage` 不动，它会变成**没人持有的死点**（没有端点要它、没有角色有它），
   `IamPermissionCatalogTest`《每个已注册的权限点至少被一个内置角色持有》直接红。
   ⇒ 直接改名 `ai:manage` → `ai:platform:manage`，权限点总数仍是 4 个。
2. **⚠️⚠️ 必须配一条迁移删旧行**：权限点注册是 **upsert-only**
   （`PermissionRepositoryImpl.register` 只插/改，**从不删**），所以改名在
   **已经跑过的库**里会留下一条 `ai:manage` 旧行 ⇒ 上述守卫**一直红**（实测 34 项里 3 项红），
   且角色编辑页会列出一个「能勾但没用」的点。
   ⇒ `V302__iam_drop_legacy_ai_manage_permission.sql`：先删 `iam_role_permission` 授权行（外键），
   再删 `iam_permission` 那一行。**只删这一个编码**，不做「删所有不在目录里的点」的通用清理
   （灰度期会把新版本刚注册的点删掉）。
3. **租户不是「只剩只读」**：原建议写「`ai:view` 保留给租户角色」，
   但把 `"ai:"` 整块摘掉会让 `ai:invoke` / `ai:sql:execute` 一起消失 ——
   那等于把租户的 AI 功能砍掉（与 O-55 同型的「全 403 且不报错」）。
   ⇒ 换成**三个精确编码**：`ai:view` / `ai:invoke` / `ai:sql:execute`。
   判据是「这个动作改的是谁的资源」：provider 是平台资源，`invoke`/`sql:execute` 是
   「用平台配好的模型处理自己的数据」。

**验证**：
- `TenantRolePlatformScopeTest`（`modules/Nexora_IAM`，5 项）：平台级点非空 / 租户角色 ∩ `ai:platform:*` = ∅ /
  租户仍有 `ai:view` / 租户仍有 `ai:invoke`+`ai:sql:execute` / 旧码 `ai:manage` 已下线。
  **变异成对**：①把 `ai:platform:manage` 加回租户清单 → 红；②摘掉租户的 `ai:view` → 红（反向对照）。
- `AiApiIntegrationTest` 12/12（新增 2233：租户所有者建/改 provider → **403**，
  换平台管理员同一请求 → **201**，租户仍可读列表）。⚠️ 夹具身份也一并改了：
  原夹具用 `TENANT_OWNER` 建 provider（那正是漏洞本身），改权限后必须先换平台管理员。
- `IamPermissionCatalogTest` 34/34；`AiArchitectureTest` 9/9；`Nexora_IAM` 全模块 83 项。
- 前端：`AiOverviewPage.test.tsx` 3 项（管理员见按钮 / 租户见「由平台管理员维护，此处只读」/ 租户仍看得到列表）；
  `permission-code-parity` 与 `ai` 模块 33 项；`tsc` 与 `eslint` 干净。

### O-49 落地记录（三处**原建议没写**的必要细节）

按推荐①（复用 M10 约定：`encrypted_secret` + `SecretCipher`）执行，落地时多出三件事：

1. **形状约束不能写 `LIKE 'v%:'`**：PG 的 `LIKE` 是**整串匹配**（「以 v 开头**且以冒号结尾**」），
   真实密文 `v1:<base64>` **永不满足** —— 这正是 M10 V1003 的真实事故。改用 `~ '^v[0-9]+:'`。
2. **`update(entity, false)` 的 `false` = 不忽略 null**：聚合不持有凭据 ⇒ 映射出来是 null ⇒
   若不显式把库中现值搬回 `encrypted_secret`，**「改个端口」就会静默清空凭据**。
   变异验证：删掉那行 `setEncryptedSecret(...)` → `编辑provider不清掉凭据` 立刻红。
3. **凭据必须走独立通道，不能塞进 `ProviderConfig`**：那个 record 的分量被反射守卫钉死为 2 个
   （`settings` + `credentialRef`）。新增 `ProviderSecret`（`toString()` 只输出「已配置/无」）
   + 端口三参重载，聚合只带 `hasSecret` 布尔。

**验证**：`Nexora_Notification` 全模块 **323 项**；
`NotificationApiIntegrationTest` **31 项** / `NotificationDeliveryIntegrationTest` **11 项** /
`NotificationPersistenceIntegrationTest` **46 项**（含新增 ⑰-b「明文形态被拒」）；
前端 `src/modules/notification` **45 项**（新增 `ProviderTab.test.tsx` 3 项）；`tsc` / `eslint` / `prettier` 干净。
**变异成对**：①去掉 `encrypted_secret IS NOT NULL` → 「不可用的两条分支」红；
②不搬回现值 → 「编辑provider不清掉凭据」红；③留空也发 `secret: ""` → 前端用例红；
④口令框改 `type="text"` → 前端用例红。

---

## 一、第一批：安全 / 功能（建议立刻做）

### O-58　租户所有者能改全平台 AI 模型配置

**现状（已核实，不是推断）**：租户 1 的 `TENANT_OWNER` 调 `POST /ai/providers`（带 `confirmed`）
→ **201，真的写进平台级表（`tenant_id=0`）**。根因是 `IamPermissionCatalog:412` 在
`TENANT_COMMON_CROSS` 段加了 `"ai:"` 前缀，而同一文件 `:649` 逐字写着
「**绝不能给 `"ai:"` 前缀**（给前缀 = 成员默认能发数据给第三方 + 花钱 + 执行 SQL）」。

**推荐：① 新增平台级权限点**

| 项 | 内容 |
|---|---|
| 改动 | `AiProviderController` 的 `ai:manage` → `ai:platform:manage`（只注册进 `PLATFORM_ADMIN`）；`IamPermissionCatalog:412` **删掉 `"ai:"` 前缀**；`ai:view` 保留给租户角色 |
| 前端 | AI 设置页对租户角色变**只读**（保留查看） |
| 文档 | `Nexora_AI/05-permission-matrix.md` §二 |
| 测试 | 一条越权用例：租户所有者 `POST /ai/providers` → **403**；平台管理员 → 201 |
| 代价 | **中**（2 处注解 + 目录 1 行 + 矩阵 + 前端只读态 + 1 用例） |

**为什么选①**：这不是「权限设计偏好」，是**同一文件里两个相反结论**，必须选一个。
② 把 `ai_provider` 下沉租户级要回答「已有 43 条平台 provider 归谁」，没有自然答案；
③ 维持现状 + 写明等于「文档说禁止、代码默认授予」，比不改更糟。

**拍板后我会做**：改 2 处注解 + 删前缀 → 跑 `permission-code-parity` 与 `AI` 架构守卫
（端点条数与权限点映射）→ 补越权用例（红验证：改回 `ai:manage` 必须红）→ 回写权限矩阵。

---

### O-49　`credential_ref` 指向不存在的「密钥管理」，真实渠道投递发不出

**现状（已核实）**：`notification_provider.credential_ref` 被定义为「密钥管理里的键名」，
但平台**没有这个存储**——`Nexora_Core` 只有 `SecretCipher`（加解密器），
而 **M10 的既有约定**是「加密后存在实体自己的列里」（`ServerCredential.encryptedSecret`）。
两个条件互相锁死：`SmtpChannelTransport` 见到 `credentialRef` 就 fail-closed，
而 `findUsableByChannel` 又要求 `credential_ref IS NOT NULL` 才算可用。

**推荐：① 复用 M10 既有约定（加 `encrypted_secret` 列）**

| 项 | 内容 |
|---|---|
| 迁移 | `V2003__notification_provider_encrypted_secret.sql`：加 `encrypted_secret text`，`credential_ref` 保留但**废弃**（nullable，不再要求） |
| 领域/适配器 | `findUsableByChannel` 改判 `encrypted_secret IS NOT NULL`；`SmtpChannelTransport` 用 `SecretCipher` 解密 |
| 前端 | 渠道编辑框从「密钥引用键名」改为「口令输入」（写后不回显，只显示「已配置」） |
| 测试 | ① 加密写入后能解密并投递（桩 SMTP）；② `encrypted_secret` 为空时 fail-closed；③ 密文列里**没有明文**（断言前缀 `v1:`） |
| 代价 | **中**（1 迁移 + 3 处代码 + 1 输入框 + 3 用例） |

**为什么选①**：②「v1 只支持 IN_APP」代价低，但等于承认「通知渠道」这个已交付的页面是空壳；
而 ① 不需要新基础设施，**M10 已经把路铺好了**（同一把 `SecretCipher`、同一种存法）。

**拍板后我会做**：迁移 → 领域/适配器 → 前端输入框 → 3 条用例（含「密文无明文」守卫）→
把 `09-test-plan` §八 第 12 条的冲突标记为「已解除」。

---

### O-47　附件 `storageKey`：三个模块三个答案，M08/M09 下载接不上

**现状（已核实）**：`grep storageKey` → **M07 返回**且前端已接
`storageApi.downloadUrlByKey(attachment.storageKey, fileName)`（下载**能**用）；
**M08/M09 不返回**（M08 理由「会暴露存储布局」、M09 理由「敏感值」）⇒ 前端拿不到 key，
**下载按钮做不了**。另实测：**三个模块都没有 `download` 端点**。

**推荐：① 三模块统一返回 `storageKey`**

| 项 | 内容 |
|---|---|
| 改动 | M08 `TaskAttachmentResponse`、M09 附件响应各加 `storageKey`（1 字段）；前端两处接 `downloadUrlByKey` |
| 契约 | 三份 `04-api-contract.md` 统一口径：「`storageKey` 是 **M19 服务端预分配的 opaque 标识**，不含存储布局语义」 |
| 测试 | M08/M09 各一条：响应含 `storageKey`；页面点下载会调 `downloadUrlByKey` |
| 代价 | **低**（2 字段 + 2 处前端 + 2 用例 + 3 处契约措辞） |

**为什么选①**：M08 的顾虑（暴露存储布局）**在事实层面不成立** —— key 由 M19 服务端预分配
（`RequirementAttachmentList.tsx:47` 逐字写着「`storageKey` 不再是前端生成的」），
是 opaque 字符串，不泄漏布局。而 ②（三模块都改成后端下载端点、302 到签名 URL）更干净，
但要多 3 个端点 + 3 份契约 + 3 组用例，**收益不抵代价**，可作为后续优化登记。

**拍板后我会做**：加 2 个字段 → 前端接下载 → 2 条用例（红验证：删字段必须红）→ 统一契约措辞。

### O-47 落地记录（一处**原建议没说**的接线细节）

按推荐①执行：M08 `TaskAttachmentView`/`TaskAttachmentResponse`、M09
`TestCaseAttachmentView`/`TestCaseAttachmentResponse` 各加 `storageKey`；
前端 `TaskAttachmentList` / `TestCaseAttachmentList` 接
`storageApi.downloadUrlByKey(key, fileName)` → `window.open(url, "_blank", "noopener,noreferrer")`。

⚠️ **按钮的出现条件不是「有 key」，而是「`downloadable` / `READY` **且** key 非空」**：
未核实/未上传时点它必然失败，而那个失败发生在存储层（404/403），排查方向完全错 ——
决策 D85「不做一个假的下载按钮」仍然成立。

**验证**：
- 后端 `Nexora_Task` **231 项** / `Nexora_TestCase` **190 项**（新增 `TestCaseAttachmentResponseTest` 3 项）；
  `TaskApiIntegrationTest` 里「登记 + 列表」两处都断言 `storageKey` 原样返回。
- 前端 `task` + `testcase` **152 项**（新增 `TaskAttachmentList.test.tsx` 3 项：
  点下载真的用 key 换地址 / 未核实不给按钮 / 失败有提示）。
- 变异：删掉 `TaskAttachmentView.storageKey` → M08 集成断言红；
  删掉 `handleDownload` 里那一行 → 前端「点下载」用例红（反向对照：去掉按钮条件 → 第二条红）。

---

### 第三批（前两条）落地记录（O-67 / O-50，2026-10-31）

| 编号 | 结果 | 关键偏差 / 判据 |
|---|---|---|
| **O-67** | ✅ 已交付 | 按①拆成 `TREE_TRUNCATED` 与 `VISIBLE_SCOPE_TRUNCATED`。⚠️ **文案与本文件原建议不同**：原建议写「用**项目筛选器**收窄」，但需求树页**已经在一个项目内**，「按项目筛选」在该页**没有指涉对象** —— 改为「请逐层展开查看，或用更深一层的子树接口按需加载」 |
| **O-50** | ✅ 已交付 | 按①建行，但**不置 `DELIVERED`**（那会说谎），改为**单列终态 `SUPPRESSED`** + `suppressed_reason`。⚠️ 原因**不复用** `outcome_code`（那是供应商响应码） |

**O-67 验证**：`Nexora_Requirement` **195 项** / 0 失败；前端 `requirement` **34 项** +
`degradation-impact-parity` **9 项**；`typecheck`/`eslint`/`prettier` 干净。
成对变异 2 次：① `IMPACT_TREE_TRUNCATED` 的值改成 `VISIBLE_SCOPE_TRUNCATED` → **2 条红**
（含「两个截断来源的 impact 必须不同」—— 正是防「两常量同值」假绿的那条）；
② 删掉前端 `TREE_TRUNCATED` 分支 → **2 条红**。

**O-50 验证**：`Nexora_Notification` **334 项**（基线 323，+11）/ 0 失败；
`NotificationPersistenceIntegrationTest` **50 项**（真实 PG + Flyway，`V2004` 已应用）/
0 失败，其中「真插一条」**26 项**（新增 ㉑–㉔）。
成对变异 3 次，全部按预期红并已还原（详见 `OPEN-DECISIONS` O-50 段）。
⚠️ 变异过程中踩到两个**假信号**，判据如下：
① `-Dtest=A+B` 不是 surefire 的分隔符，配 `failIfNoSpecifiedTests=false` 会让
「一条用例都没跑」也 `exit=0` —— **必须同时断言「跑了 N 项」**；
② `copy2` 还原保留原 mtime ⇒ Maven 增量编译认为 `.class` 还新，
「还原后」跑的是**变异后的字节码** —— **还原后必须 `clean` 复核**。

---

## 二、第二批：写明即可（零或极低代价，可一次全批）

### O-60　停用企业不影响其下项目

**现状（已核实，比登记描述更广）**：
- `OrganizationDisabledEvent` 全仓 **0 个订阅方**（同上）；
- ⚠️ **新发现**：**租户停用也没有任何拦截** —— 全后端**没有 `TENANT_DISABLED` 这个错误码**，
  `Nexora_Core` 里**没有一处**引用 `TenantStatus`，`Tenant.status` 只被
  `TenantQueryFacadeImpl` 读出来展示。⇒ **「停用」在两级都只是状态列，不影响任何请求。**

**推荐：② 改契约（写明是有意的）**

| 项 | 内容 |
|---|---|
| 改动 | `Nexora_Project/06-event-contract.md` §3 删掉 M06 的订阅承诺；`Nexora_Tenant/00-scope.md` 写明「停用 = 不再允许**新开通**，**不冻结存量数据**」 |
| 代价 | **零**（纯文档） |
| 风险 | 若产品要的是「停用即冻结」，则必须选①，且**要连租户级一起做**（否则两级语义不一致） |

**为什么选②**：① 要先定「不可用」的语义（只加状态列 / 拒绝写允许读 / 读写都拒），
是**三个不同产品行为**；而当前租户级也**完全没有**拦截 ⇒ 单给 M06 加冻结会造成
「企业停用比租户停用更严」的怪状态。② 先让文档与代码一致，把「要不要冻结」留成独立决策。

**拍板后我会做**：改两处文档 + 在 `PROGRESS` 记一条「停用语义 = 不冻结，已写明」。 ✅ **已执行（2026-10-31）**：M06 §4.1/§4.2.4 + M01 §6.3/§8.2；⚠️ 原建议写的 `Nexora_Tenant/00-scope.md` **不存在**，实际写在 `01-module-design.md` §8.2（那一节本来就在讲租户禁用）；⚠️ `PROGRESS` 未单记（本文件 §零之二 即记录），`organization_event_smoke.py` 的旧口径**待改写**。

---

### O-66　M10 上传白名单前缀配成根 `/` 时不匹配任何非根路径

**现状（已核实）**：`requireUploadable` 的匹配是 `equals(prefix) || startsWith(prefix + "/")`，
`normalizePrefix("/")` 仍是 `/`（不能削成空串——那会让 `startsWith("")` 放行一切，是安全事故）
⇒ 判定退化为 `equals("/") || startsWith("//")` ⇒ **任何非根路径都不匹配**。
测试已按现状钉住（`ServerFilePathPolicyTest#根前缀不匹配非根路径`）。

**推荐：① 保持现状 + 写明「白名单前缀不得为根」**

| 项 | 内容 |
|---|---|
| 改动 | `Nexora_Server/00-scope.md` 加一句；`04-api-contract.md` 的配置校验说明同步 |
| 代价 | **零** |
| 为什么不选 ③（拒绝配置根） | 多一处启动期校验 + 一条用例，收益只是「早报错」；而现状**方向是更严**（fail-closed），不会越权，且「配了根」本身就是异常配置 |

**拍板后我会做**：改两处文档；把「配根 = 全拒」作为已知行为写进 `09-test-plan` §九。 ✅ **已执行（2026-10-31）**：`00-scope.md` §3.8 D8 之后 + `09-test-plan.md` **§7.2**（不是 §九 —— 该文件 §九 是「待评审确认」）；`04-api-contract.md` 的配置校验说明**未改**（上传白名单的校验说明在 `00-scope` 的 D8 段，不在 04）。

---

### O-62　§42 的 `HTTP requests` / `Application traffic` 零实现

**现状（同上，已逐条核过）**：§42 九项采集 **7 项有落点**、**2 项零实现**；
两项性质是「新增能力」而非「接线漏了」，且 `http_requests_total` 与 M12 `00-scope` **D2「第一阶段不引入 Prometheus」直接冲突**。

**推荐：① 不做并写明**

| 项 | 内容 |
|---|---|
| 改动 | `TRAFFIC-CONTRACT-INVENTORY.md` §1.3 与 §42 对照表标「第一阶段不采集」+ 一句理由 |
| 代价 | **零** |
| 备选 | 若一定要做：**先定埋点协议**（谁上报、上报到哪个端点），并**先解 D2 冲突** |

**拍板后我会做**：改两处文档；§42 的 8 档展示**已全部实现**（不用动）。 ✅ **已执行（2026-10-31）**：`TRAFFIC-CONTRACT-INVENTORY.md` §1.1 + §1.3。

---

### O-61　「工作台」整段无人认领

**现状（同上）**：§34 共 15 段 / 87 项，**14 段有模块认领**，只有「工作台」跨模块；
7 项里 **4 项内容别处已有页面**、**3 项零落点**（`Dashboard` / `Todo` / `Recent Activity`）。
⚠️ 实测前置：**前端拿不到「当前用户的员工 id」**（`/auth/me` 不返回，M02 有门面但无 HTTP 端点）。

**推荐：② 不做并写明**

| 项 | 内容 |
|---|---|
| 改动 | §34 与 `UI-PAGE-INVENTORY.md` 写明「工作台不作为第一阶段交付」+ 理由 |
| 代价 | **零** |
| 若要做（①） | 必须**先定归属**（新增 Mxx 还是挂 M04/M06），且**要先加一个「当前用户 → 员工」读端点** |

**为什么选②**：① 不是「做一个页面」，而是「一个新端点 + 一个跨模块归属决策」；
而 `ui-page-inventory.test.ts` 已有 6 条守卫（红验证做过）⇒ **不会再静静缺失**，写明即可。

**拍板后我会做**：改两处文档 + 保留守卫。 ✅ **已执行（2026-10-31）**：`UI-PAGE-INVENTORY.md` §一 + §八 + 结论总览两处；守卫**未改动**。⚠️ **实施文档 §34 有意不改** —— 它是需求清单，「本期不做」是交付决策，记在本表与 `OPEN-DECISIONS`，混在一起会让下一个人以为「平台不需要工作台」。

---

### O-5　M04 的 `/system/i18n`、`/system/file-configs` 只有表没有 Controller

**现状（已核实）**：`Nexora_System` 的 `adapter/input/web/` 下 **11 个控制器**里
**没有** `I18nController` / `FileConfigController`（`grep i18n|file-config` 唯一命中是
`MenuController` 里的一个字段名）；契约 §9 却列了这 4 个端点。

**推荐：② 从契约删除并标「后续交付」**

| 项 | 内容 |
|---|---|
| 改动 | `Nexora_System/04-api-contract.md` §9 把 4 个端点移到「**未交付（后续阶段）**」小节 |
| 代价 | **低**（一处文档） |
| 为什么不选①（补齐） | 前端**零调用方**（当前没有页面用 i18n / file-config），补了也是死代码；且 i18n 会牵出「默认语言存哪、切换如何生效」一串新决策 |

**拍板后我会做**：改契约 §9；在 `09-test-plan` §九 登记「4 个端点未交付」。 ✅ **已执行（2026-10-31）**：契约 §9 拆出 **§9.2**、§11 两行加删除线；`09-test-plan.md` 登记在**新增的 §7.1**（§九 是「待评审确认」，不适合放未交付项）。

---

### O-7　部门移动/停用事件订阅未接线

**现状（已核实）**：`EffectivePermissionResolver` **没有任何缓存**（全 M03 无
`@Cacheable`/Caffeine）；O-7 原文的判断是「订阅了是空转」——
而 `organization_deep_smoke.py` 的 D3 段正是用来验「部门移动后数据范围**立即**生效」的。

**推荐：③ 明确「不做缓存，因此不需要订阅」并结案**

| 项 | 内容 |
|---|---|
| 改动 | `Nexora_IAM/06-event-contract.md` 写明「权限解析**实时查库、无缓存**，因此不订阅部门事件；若将来引入缓存，必须同时补订阅」 |
| 代价 | **零** |
| 为什么不选①（先做缓存再接订阅） | 加缓存是**性能优化**，不是正确性需求；在没有性能问题的前提下加缓存，等于**主动制造**「必须靠事件失效」的耦合，还多一条「漏订阅就错权」的风险 |

**拍板后我会做**：改一处文档 + 在 `09-test-plan` 记一条「无缓存 ⇒ 无需订阅」的判据。 ✅ **已执行（2026-10-31）**：§3.0 + §4 那一行（§3.0 与守卫在更早的 `74a5522` 已落地）；`09-test-plan` 的判据在同一次提交里（`09` §「缓存与部门事件订阅必须同向」）。

---

## 三、第三批：体验与卫生

### O-59　告警响了但开箱不通知任何人

**现状（同上）**：底层两个实现缺陷已修（`monitor_alert_smoke.py` **22/22**，配好就能真收到）；
`db/migration/notification/` 3 个迁移**全是纯 DDL、零 `INSERT`** ⇒ 预置需要新迁移。

**推荐：① 预置模板 + 工作流**

| 项 | 内容 |
|---|---|
| 改动 | 新迁移预置 `monitor.alert` 模板 + `fired`/`resolved` 两个工作流（渠道 `IN_APP`） |
| 收件人 | ⚠️ SQL 里拿不到「租户所有者 id」⇒ 推荐**启动初始化**（遍历租户，给没有工作流的租户补一份），而不是纯 SQL |
| 测试 | ① 新租户启动后有 1 个模板 + 2 个工作流；② 告警触发 → 收件箱出现 1 条 |
| 代价 | **中**（1 初始化器 + 1 用例组） |
| 风险 | 「收件人 = 租户所有者」是**产品假设**；预置项会出现在用户的配置列表里（要允许删除） |

**为什么选①**：②「空态引导」代价最低，但「告警响了没人收到」是**监控功能的存在意义**；
且 `monitor_alert_smoke` 已证明「配好就能用」，差的只是**默认没人配**。

**拍板后我会做**：启动初始化器 → 2 组用例 → 回写 `Nexora_Monitor/09-test-plan` 与 M20 契约。
✅ **已执行（2026-11-01）**：`NotificationBootstrapCatalog`（清单）+ `NotificationBootstrapInitializer`
（启动补齐）+ `NotificationTenantCreatedListener`（新租户）+ M01 的
`TenantQueryFacade#listActiveOwnerUserIds`；用例 **211–225**（15 条）落在
`NotificationBootstrapInitializerTest` / `NotificationTenantCreatedListenerTest` /
`NotificationBootstrapIntegrationTest` / `NotificationBootstrapContractTest`。
⚠️ **与原建议的三处偏差**（都是「照建议抄会抄错」）：
1. **不是随迁移预置**：`recipient_user_ids` 要账号 id，而「租户 → 所有者」是关联表且会变 ——
   迁移写不出来；另外模板正文全是 `${...}`，而**迁移文件里不得出现「美元符紧跟左花括号」**
   （Flyway 会当自己的占位符，解析阶段直接失败）。
2. **是<u>两个</u>模板，不是一个**：模板没有条件分支，共用一个的话恢复通知要么说
   「持续 0 分钟」（**假的** —— 未知 ≠ 0），要么把 `eventKind` 的英文枚举名 `RESOLVED` 给用户看。
3. **多了一条「新租户」路径**：原建议只有启动初始化，按那样做完「存量修好了、新租户照旧坏」，
   而两者症状完全一样（告警没人收到）—— 且在开发库上永远复现不了。
⚠️ 另外两条实施时才想清楚的：渠道只用 `IN_APP`（其它渠道需要先配 Provider，
预置它们等于「开箱就 409」）；收件人为空时**仍然建**工作流（`RECIPIENTS_MISSING`
是**可见的缺失**，不建的话用户界面上什么都没有）。

---

### O-50　「被偏好拦掉的渠道」要不要建投递行

**现状（同上）**：设计未定，倾向「**建**」（判据：投递日志要能回答「为什么没发」）；
**实现不建**，只在 `notification.suppressed_count` 计一个数。

**推荐：① 建投递行（`SUPPRESSED` 态）**

| 项 | 内容 |
|---|---|
| 改动 | 偏好拦截分支改成「落一条 `SUPPRESSED` 投递行（带 `reason=PREFERENCE_OFF`）」；`suppressed_count` 保留为聚合 |
| 测试 | ① 关掉某渠道 → 该渠道有 1 条 `SUPPRESSED` 行且 `reason` 明确；② 收件箱不出现该条 |
| 代价 | **低**（1 分支 + 1 枚举值 + 2 用例） |

**为什么选①**：不建行的话，「用户说没收到」在数据里**查不到原因**——这正是投递日志的用途。
这一条**不需要新增平台能力**，是纯代码。

**拍板后我会做**：改分支 + 枚举 + 2 用例 + 回写 M20 `09-test-plan` §九 第 4 条。
✅ **已执行（2026-10-31）**：新增 `DeliveryStatus.SUPPRESSED` + `NotificationDelivery.suppressed(...)`
+ 迁移 `V2004`；`resolveTarget` **剔除**被拦行（否则全被拦会变成 `FAILED`）；
`09-test-plan` §3.2.1 用例 **206–210**、§九 第 4 条结案、§3.3 用例 39/40 改写；
`02` §3.1/§3.2/§3.3/§3.4 与 `03` §3.1 同步。⚠️ **与原建议的偏差**：
原方案是「置 `DELIVERED` + 标记 suppressed」，那**说谎**（一行没发却记已送达），
因此改为单列终态 `SUPPRESSED`；原因也**不复用** `outcome_code`。

---

### O-67　M07 的两个「截断」来源共用一个 `impact`

**现状（同上，已逐条核过）**：`truncatedDegradation()` 有两个调用点——
① 需求树节点数超限（`RequirementHierarchyQueryService#treeDegradations`）；
② 可见项目过多（`RequirementAccessGuard#listVisibility`）。
而 `hint` 与前端文案都只说②「已收窄为『与我相关的需求』」⇒ 在①的场景下**说了没发生的事**。

**推荐：① 拆成两个 `impact`**

| 项 | 内容 |
|---|---|
| 改动 | 新增 `TREE_TRUNCATED`；`04-api-contract.md` 的 impact 清单 + 前端 `requirement/types.ts` 常量 + `requirement-format.ts` 文案分支；`degradation-impact-parity` 的条数快照 8 → **9** |
| 文案 | `TREE_TRUNCATED`：「需求树节点过多，只显示了前 N 层——用**项目筛选器**收窄」；`VISIBLE_SCOPE_TRUNCATED` 保持「已收窄为与我相关的需求」 |
| 测试 | 守卫快照 + 一条「两个 impact 文案不同」用例 |
| 代价 | **中低**（后端 1 常量 + 2 调用点 + 契约 + 前端 2 文件 + 守卫快照） |

**为什么选①**：两个来源对用户的**下一步动作完全不同**（前者「用筛选器」、后者「逐层展开」）；
② 改中性文案的代价是用户**仍然不知道该做什么** —— 而「对用户说一件没发生的事，比没有提示更糟」
是本仓已经用过的判据（第 153 轮 M09）。

**拍板后我会做**：后端常量 + 2 调用点 → 前端常量/文案 → 守卫快照 9 → 双向变异验证 → 回写契约。
✅ **已执行（2026-10-31）**：后端 `IMPACT_TREE_TRUNCATED` + `RequirementHierarchyQueryService#treeDegradations`
自己的 `impact`；前端 `DEGRADATION_IMPACTS.TREE_TRUNCATED` + `requirement-format.ts` 分支；
`degradation-impact-parity` 快照 8 → **9**、合计 36 → **37**；
`04-api-contract` §1.7 加行与 §1.7.5 重写；`09-test-plan` §5.5 用例 **323–326**。
⚠️ **与原建议的偏差**：原建议的文案是「用**项目筛选器**收窄」，而需求树页**已经在一个项目内** ——
「按项目筛选」在该页**没有指涉对象**，改为「请逐层展开查看，或用更深一层的子树接口按需加载」。
⚠️ 顺带删掉 `RequirementHierarchyQueryService` 对 `ProjectFacadeAdapter` 的**死依赖**
（拆开后零使用 —— 否则正是 O-37 那类「注入了但没人用」）。

---

### 附：e2e 资产归属

**✅ 已执行（2026-11-01）**：脚本已迁到 `scripts/e2e/` 并纳入版本控制；运行态与凭据
（`token.txt` / `login.json` / `fixtures.json` / …）在 `.workbuddy-ai/e2e-state/`。
详见 `docs/PROGRESS.md` 第一百六十二轮。

**原判断（保留）**：`.workbuddy-ai/` 被 `.gitignore` 忽略 ⇒ **零个文件被跟踪**，
而 `docs/` 引用它几十处、其中十几个脚本含明文口令回退值。这些脚本是目前**唯一**能证明
「前后端真的接上了」的资产（`HANDOFF` 逐字写着「O-17/18/20/21/23/24/25 **全部是联调发现的**」）。
留在被 ignore 的目录里，换台机器就全丢。②（`git add -f`）会把记忆/临时文件一起带进仓库，不可取。

**⚠️ 三个数字都要按实测改**（拍板时是估的）：

| 项 | 原估 | 执行时实测 | 差在哪 |
|---|---|---|---|
| 脚本数 | 24 | **33** | 19 `.py` + 6 `.mjs` + 8 `.sql`（估算只数了 `.py`/`.mjs`，漏了库层探针 `.sql`） |
| 明文口令回退值 | 16 处 | **13 处** | 13 个文件各 1 处；`grep -rln` 与 `grep -rc` 都核过 |
| `docs` 引用 | 61 处 | **65 行** | 其中 **54 行**是 `…/e2e/<脚本>`（已批量改）；**11 行**指向**没搬**的浏览器脚本 `e2e-mXX.mjs` 与 `e2e-credentials.md`，**不能改** |

⚠️ **批量替换必须先看清「带不带斜杠」**：`.workbuddy-ai/e2e/` 带斜杠才只命中目录内的脚本；
`.workbuddy-ai/e2e-m11.mjs` 与 `.workbuddy-ai/e2e-credentials.md` 都不带斜杠，天然被排除。
若图省事按 `.workbuddy-ai/e2e` 前缀替换，会把 11 处指向**仍在原地**的文件的引用改坏 ——
那类「替换完看起来都对了、其实一半指向不存在的文件」正是本项目记过的假绿形态。

**执行时多做的两件事**（原建议里没有）：

1. **运行态与凭据不进 `scripts/e2e/`**，单独放 `.workbuddy-ai/e2e-state/`。
   `.gitignore` 是**能被 `git add -f` 绕过**的守卫，目录在版本控制树之外则绕不过 ——
   这与「删明文口令」是同一个动机。
2. **8 个脚本补上绕代理**（`m15/m16/m18/m21/m22` + `cicd_*`）。它们原来直接调
   `urllib.request.urlopen`，而本机设了 `HTTP_PROXY` ⇒ `127.0.0.1` 也被送进代理，
   症状是**莫名的 502**（`upstream connect failed`）。其余 11 个脚本早就有这个 opener，
   这 8 个是漏的。


---

## 四、这批拍完之后，项目还剩什么

| 类别 | 剩余 |
|---|---|
| 代码/契约 | 本单里的第一、二、三批（按拍板结果执行） |
| 联调深度 | `HANDOFF` §二 的深度表**只到 M08**；M09–M18 的深度**没有汇总**（需逐模块补表） |
| 核心能力未证明 | **M15 真机 SSH**（唯一「核心能力从未被证明」项）、M21 真实支付渠道、M23 运行时装载插件 |
| 文档 | `PROGRESS` 的 M05–M08 章节与 M10–M23 章节仍未写（本次只补了总表） |
