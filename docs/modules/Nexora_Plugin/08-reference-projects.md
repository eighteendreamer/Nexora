# Nexora_Plugin（M23）　08　参考项目

> 依据 §53（记录格式）+ §54（清单）。⚠️ **License 全部一手核实**（2026-10-20）。

---

## 一、核实结果（一手）

| 项目 | GitHub | License（实测） | 核实方式 |
|---|---|---|---|
| **PF4J** | `pf4j/pf4j` | **Apache-2.0** | `api.github.com/repos/pf4j/pf4j/license` → `license.spdx_id = Apache-2.0` |
| PF4J 最新版本 | 同上 | `release-3.16.0`，发布于 **2026-09-20** | `api.github.com/repos/pf4j/pf4j/releases?per_page=3`（`tag_name` / `published_at`） |
| **JEP 411**（SecurityManager 废弃） | — | 规范文档（引用，不复制） | Oracle JDK 21 `SecurityManager` API 文档 + JEP 411 |

⚠️ **PF4J 的 License 干净（Apache-2.0）**，但 v1 **仍然不引入** —— 理由不是 License，是下面 §三。

---

## 二、参考了什么

| 参考点 | 落点 | 不参考什么 |
|---|---|---|
| **插件元数据的 7 个字段**（id / name / version / author / apiVersion / dependencies / permissions）—— 来自 §33，PF4J 的 `PluginDescriptor` 也是这组字段 | `PluginRegistration` 的 7 列（`02` §4.2） | ❌ PF4J 的 `PluginDescriptorFinder`（它从 jar 里的 `plugin.properties` 读 —— 我们不读 jar） |
| **`apiVersion` 的语义**：它是**契约版本**，不是插件版本 | `PluginApiVersion` 枚举只有 `V1`（`01` D2309） | ❌ 语义化版本比较（v1 不比较大小，`02` §二） |
| **依赖声明的形状**：`dependencies` 是「别的插件的 id 列表」 | jsonb 数组 + 校验「已登记且启用」（D2306） | ❌ 版本求解 / 拓扑排序 / 自动安装 |
| **扩展点（ExtensionPoint）的概念**：一个接口 + 若干实现 | 7 个内置扩展点目录（`00` §3.2） | ❌ `@Extension` 注解 + 扩展索引（那需要装载） |

---

## 三、⚠️⚠️ 为什么 v1 **不**引入 PF4J（这不是 License 问题）

PF4J 的**全部价值**在 `PluginManager`：发现 jar → 建 `PluginClassLoader` → 读描述符 → 装载 → 生命周期。
而 v1 **不做装载**（`01` D2301）→ **用不到它的任何一行代码**。

而「为什么不做装载」是一条**技术事实**，不是保守：

| 事实 | 来源 | 后果 |
|---|---|---|
| `SecurityManager` 已废弃（JEP 411），JDK 17+ **默认禁用** | JEP 411 + JDK 21 `SecurityManager` 文档 | `System.setSecurityManager` 抛 `UnsupportedOperationException` |
| 即使 `-Djava.security.manager=allow`，也只是**降级可用**，且**已列入移除** | 同上 | 不能把「插件权限强制」建在一个正在消失的机制上 |
| 因此 `URLClassLoader` 加载的代码拥有**平台 JVM 的完整权限** | 推论（无需引用） | 读主密钥、连库、出网、`System.exit` —— 全都能做 |
| §33 要求插件带 `permissions` | §33 原文 | ⚠️ **这个字段在 JDK 21 上无法强制**（`01` D2304） |

→ **做「运行时插件」的正确形态不是 PF4J-in-same-JVM**，而是：
**独立进程 + 明确的 IPC 契约**（子进程崩了不影响平台；权限靠 OS/容器边界而不是 JVM）。
那是另一个模块的量级，已登记在 `09` §八。

⚠️ 结论：**PF4J 记在这里是为了「将来若要同 JVM 装载，License 已核过、版本已知」**，
不是「v1 差点用它」。

---

## 四、本模块的依赖变化：**0**

`pom.xml` 只加 `Nexora_Core`（平台基础）+ `Nexora_System`（配置门面 —— ⚠️ 实际上本模块**没有配置键**，
但 `AiSettings` 那种模式在本模块不需要，见下）+ `spring-boot-starter-test`。

⚠️ 更正（实现期）：本模块**不需要** `Nexora_System`（0 个配置键，`01` D2310）——
`pom.xml` 里**没有**它。这是与 M21/M22 的一个差别，别照抄。

---

## 五、下一步

`09-test-plan.md`：用例 **2300–2330**。
