# Nexora_Plugin（M23）　00　范围与边界

> 权威来源：实施文档 **§33 M23 Plugin**（1527–1575 行）+ **§4.3 热插拔**（200–215 行）
> + `AGENTS.md` 第 19/56/167 行 + §34（页面清单）。
> 模块短名 `plugin` / 对外名 **`Nexora_Plugin_API`**（`application.yml` 实测 —— ⚠️ 注意它不是 `Nexora_Plugin`）。

---

## 一、§33 逐条归位（**2 组 + 1 条流程**）

| # | §33 原文 | 归位 | 落点 |
|---|---|---|---|
| 1 | **9 类「适合插件化的对象」**（Payment / SMS / Email / Storage / AI / Git / Test / Database Driver / Notification Provider） | ✅ 做成**扩展点目录** | `platform.plugin_extension_point` 的 7 行内置种子（SMS/Email 合并为 `notification.provider`，见 §3.2） |
| 2 | **插件必须具备 7 个字段**（id / name / version / author / apiVersion / dependencies / permissions） | ✅ 全部落库 + 领域校验 | `plugin_registration` 的 7 个列（`dependencies` / `permissions` 用 jsonb） |
| 3 | **安装流程 6 步**（Upload → Verify Signature → Validate Metadata → Install → Load → Enable） | ⚠️ **只做第 3 / 4 / 6 步**（校验元数据 / 登记 / 启停） | `application/PluginRegistrationCommandService` |
| 4 | **PF4J 设计**（plugin-api → ExtensionPoint → Plugin → Provider） | ⚠️ **v1 不引入 PF4J**（理由见 §二 #1） | `08-reference-projects.md` 记录 License 与「为什么不用」 |

⚠️ **§33 的第 3 条是本节最重要的一句话**：我们把「6 步」拆开看，**第 1/2/5 步（上传 / 验签 / 装载）在 v1 里不做**，
而且这不是「来不及」，是**技术前提不成立**（§二 #1）。

---

## 二、⚠️⚠️ v1 不做的 6 件事（每条都有可核实的理由）

| # | 不做 | 理由 |
|---|---|---|
| 1 | **运行时装载上传的 jar**（Upload / Load） | ⚠️⚠️ **JDK 21 没有沙箱**：JEP 411 已把 `SecurityManager` 废弃并在 JDK 17+ **默认禁用**（`System.setSecurityManager` 抛 `UnsupportedOperationException`，需 `-Djava.security.manager=allow` 才降级可用，且**已列入移除**）。→ 一旦 `URLClassLoader` 加载外部 jar，那段代码就拥有**平台的完整权限**（读密钥、连库、发网络）。§33 要求插件带 `permissions`，而**这个字段在 JDK 21 上无法强制**。→ 真要做，需要「信任根 + 签名链 + 代码审计 + 独立进程/容器」的完整方案，**那是独立工程，不是一个模块的 v1** |
| 2 | **签名验证**（Verify Signature） | 没有「信任根」（平台签名密钥对 + 谁能签的管理流程）时，验签只是**仪式**：自己签给自己，或者干脆跳过。→ 与 #1 同批做（`04` 里预留 `signatureStatus` 字段但不填） |
| 3 | **插件的 `permissions` 强制** | 见 #1。v1 的 `permissions` 是**声明式**的：用于**审核与展示**（「这个插件声称要读审计日志」），**不是**运行时边界。⚠️ 这一点必须写进 UI 文案，否则它会给人虚假的安全感 |
| 4 | **自动发现实现类** | 「插件登记里写了一个类名，它真的实现那个扩展点吗？」—— 校验需要**实例化/反射到接口**，而接口在 M19/M20/M21/M22 各自模块里。让 M23 依赖那 4 个模块 = 把插件目录变成全平台汇聚点。→ v1 只做**类存在性检查**（`Class.forName`，**不实例化**） |
| 5 | **插件的依赖自动安装** | 声明 `dependencies` 后自动去装别的插件 —— 那是包管理器（含版本求解、冲突、回滚）。v1 只做**依赖必须已登记且启用**的检查 |
| 6 | **插件市场 / 远程仓库** | 需要信任模型与分发渠道（与 #2 同批） |

---

## 三、v1 到底做什么（3 件事）

### 3.1 扩展点目录（**7 个内置**）

`plugin_extension_point`：`code` / `name` / `description` / `builtin`。
⚠️ 内置种子来自 §33 的 9 类，**合并 SMS / Email → `notification.provider`**（§3.2）。

### 3.2 ⚠️ 为什么 9 类变成 7 个扩展点

| §33 原文 | 我们的扩展点 | 理由 |
|---|---|---|
| Payment Provider | `payment.provider` | 1:1 |
| Storage Provider | `storage.provider` | 1:1 |
| AI Provider | `ai.provider` | 1:1 |
| Git Provider | `git.provider` | 1:1 |
| Test Provider | `test.provider` | 1:1 |
| Database Driver | `database.driver` | 1:1 |
| Notification Provider | `notification.provider` | 1:1 |
| **SMS Provider** | ⚠️ 并入 `notification.provider` | 平台已有 **M20 通知**，它的渠道枚举里**已经包含 SMS / EMAIL**（实测）。拆成两个扩展点 = 同一件事两套入口（`MEMORY.md` 1.8①） |
| **Email Provider** | 同上 | 同上 |

⚠️ 这是**对 §33 的一处主动收敛**，理由必须写清（否则下一个人会以为是漏了）。

### 3.3 插件登记 + 校验 + 启停

- **登记**：7 个必填字段 + `extensionPoint` + `implementationClass` + `enabled`；
- **校验**（`POST /{id}/validate`）：`apiVersion` 受支持 / 扩展点存在 / `implementationClass` 可加载 / 依赖已登记且启用；
- **启停**：`enabled` 切换（⚠️ 只影响「平台是否认这个插件」，**不影响**任何运行时行为 —— 因为 v1 不装载它）。

⚠️ **这一条要写在页面上**：v1 的「启用」= **治理意义上的启用**（登记通过、可被引用），
**不是**「运行时开始生效」。否则会得到一个「启用了但什么都没发生」的困惑。

---

## 四、与其它模块的边界

| 事 | 谁做 |
|---|---|
| 支付渠道实现 | **M21**（`PaymentProvider` 端口 + `MANUAL`）—— M23 只**登记**「有个插件声称提供 payment.provider」 |
| 通知渠道实现 | **M20**（渠道枚举 + 发送器） |
| 存储实现 | **M19**（S3 客户端） |
| AI 模型实现 | **M22**（`ChatCompletionPort` + OpenAI 兼容客户端） |
| 租户 / 权限 | **M01 / M03**（本模块只存平台级登记，`tenant_id = 0`） |
| jar 的字节存储 | **M19**（v1 不用；将来上传插件包时用它） |

⚠️ **本模块不 import 任何业务模块**（连 api 包都不 import）—— 它是**目录**，不是**装配器**。

---

## 五、风险面

| # | 风险 | v1 的处置 |
|---|---|---|
| 1 | 「登记了但不存在」的实现类 | `validate` 用 `Class.forName` 检查（**不实例化**），失败给 400 + 原因 |
| 2 | 「permissions 被当成运行时边界」 | ⚠️ UI 与文档**都**写明它是**声明式**的（§二 #3） |
| 3 | 「启用后以为生效了」 | 文档 + UI 写明 v1 的启用是治理意义（§3.3） |
| 4 | `apiVersion` 漂移 | 只接受受支持集合（`1`），加版本要改代码 + 文档（`02` §五） |

---

## 六、§34 的缺口（**第 5 次同型**）

§34 已有段落：工作台 / 企业 / 项目 / 测试 / 运维 / CI/CD / 部署 / 数据 / 计费 / 智能（M22 补的）——
**没有「插件」段**。

⚠️ 前四次：M13 日志、M16 制品、M21 计费、M22 AI。**这是第 5 次**。
→ 本稿新增 **2 页** 并**回写 §34**（`07` §八）：

| 路由 | 页面 |
|---|---|
| `/plugins` | 插件登记（列表 / 登记 / 校验 / 启停） |
| `/plugins/extension-points` | 扩展点目录（7 个内置 + 各扩展点下的插件数） |

---

## 七、下一步

`01-module-design.md`：决策 **D2301–D2310**。
