# Nexora_Plugin（M23）　01　模块设计

> 承接 `00-scope.md`。决策 **D2301–D2310**（与 `00` 的编号互相独立）。

---

## 一、架构分层

```
adapter/input/web        PluginRegistrationController / PluginExtensionPointController
application              PluginRegistrationCommandService / PluginQueryService / PluginValidator
domain/model             PluginRegistration / PluginExtensionPoint / PluginApiVersion / PluginPermission
domain/repository        PluginRegistrationStore / PluginExtensionPointStore
adapter/output/persistence  2 实体 + 2 Mapper + 2 仓储 + PluginJson（permissions/dependencies）
infrastructure           （无 —— 本模块没有配置键，见 D2310）
```

⚠️ **没有 `domain/port`**：本模块不调外部系统（不装载、不上传、不联网）。
⚠️ **没有 `api` 包**：不给别的模块提供任何东西（`00` §四：它是目录，不是装配器）。
⚠️ **没有 `events` 包**：0 事件（D2310）。

---

## 二、决策

### D2301　⚠️⚠️ v1 **不做运行时装载**（这是本模块最核心的一条）

- **是什么**：不上传 jar、不 `URLClassLoader`、不调用插件代码。
- **为什么**：JDK 21 没有可用的沙箱 —— JEP 411 已把 `SecurityManager` 废弃并在 JDK 17+ 默认禁用
  （`System.setSecurityManager` 抛 `UnsupportedOperationException`；`-Djava.security.manager=allow` 只是降级可用，且已列入移除）。
  → 加载外部 jar = 把平台 JVM 的**全部权限**交给那段代码（读主密钥、连库、出网）。
- **代价（如实写）**：§33 的「Upload → Verify Signature → Load」三步**没有实现**；
  插件的价值在 v1 是**治理**（可见、可审、可停），不是**运行**。
- **什么时候能做**：需要 ① 平台签名密钥对 + 谁能签的管理流程；② 独立进程/容器隔离（不是同 JVM）；
  ③ 代码审计流程。→ 三者都是独立工程，登记在 `09` §八。

### D2302　**不引入 PF4J**（v1）

- **是什么**：`pom.xml` **不**加 `org.pf4j:pf4j`。
- **为什么**：不装载 jar 就用不上它的任何能力（`PluginManager` 的全部职责就是「发现 + 装载 + 生命周期」）。
  引入一个只被「将来可能用」的依赖，等于给构建加一条无消费方的耦合（`MEMORY.md` 1.8④）。
- **License 已核实**（以备将来）：PF4J **Apache-2.0**，最新 `release-3.16.0`（2026-09-20）—— 见 `08`。

### D2303　§33 的 9 类收敛为 **7 个扩展点**

- **是什么**：`payment.provider` / `storage.provider` / `ai.provider` / `git.provider` /
  `test.provider` / `database.driver` / `notification.provider`。
- **为什么**：**SMS / Email 并入 `notification.provider`** —— 平台已有 M20，
  它的 `NotificationChannel` **实测含 `EMAIL` 与 `SMS`**，且已有 `SmtpChannelTransport` / `SmsChannelTransport`。
  拆成两个扩展点 = 同一件事两套入口。
- **⚠️ 这是一处对上游的主动收敛**，必须写进文档（否则下一个人以为漏了两个）。

### D2304　⚠️ `permissions` 是**声明式**的，不是运行时边界

- **是什么**：`plugin_registration.permissions`（jsonb 字符串数组）只用于**审核与展示**。
- **为什么**：D2301 —— JDK 21 上无法强制。
- **⚠️ 必须在 UI 与接口文档里写明**：否则它会给人**虚假的安全感**（
  「这个插件只声明了 `audit:log:view`，所以它只能读审计日志」——**假的**）。
  这类「看起来是边界其实不是」的字段，比没有字段更危险。

### D2305　校验只做**类存在性**，不实例化

- **是什么**：`validate` 用 `Class.forName(implementationClass, false, <本模块的类加载器>)`。
- **为什么**：
  1. **不实例化**：实例化会执行插件的静态初始化块与构造器 —— 那就已经是「装载」了（D2301 的反面）；
  2. **不用 `initialize=true`**：`Class.forName(name, true, cl)` 会触发静态初始化，同样会执行第三方代码。
- **⚠️ 局限（如实写）**：它只能证明「这个类**在 classpath 上**」，
  **不能**证明「它实现了那个扩展点」（那需要接口可见，而接口在别的模块里 —— `00` §二 #4）。

### D2306　依赖检查：**必须已登记且启用**，不自动安装

- **是什么**：`dependencies`（jsonb 字符串数组，元素是别的插件的 `pluginId`）；
  校验时逐个查：存在？启用？
- **为什么**：自动安装 + 版本求解是包管理器（含冲突、回滚、循环依赖），
  在一个「不装载」的 v1 里做它，只会得到一个能装但装了也没用的包管理器。
- **⚠️ 循环依赖**：`A 依赖 B、B 依赖 A` 会被接受（v1 不做拓扑排序）——
  如实登记为已知局限，不假装处理了。

### D2307　登记是**平台级**（`tenant_id = 0`）

- **为什么**：插件是平台资产（§33 的 9 类 Provider 都是平台给所有租户用的能力）。
  租户级插件会让「同一个插件 id 在不同租户指向不同实现」—— 那是另一套模型（多租户隔离的插件沙箱），
  与 D2301 的结论冲突（连沙箱都没有）。

### D2308　「启用」= **治理意义**，不影响运行时

- **是什么**：`enabled` 只决定「平台是否认这个登记」（能否被别的插件当依赖、能否在页面显示为可用）。
- **为什么**：D2301 —— 没有任何运行时装配在读它。
- **⚠️ UI 必须写明**，否则用户会问「我启用了为什么什么都没变」。

### D2309　`apiVersion` 白名单：只有 **`1`**

- **是什么**：`PluginApiVersion` 枚举只有 `V1`（对外字符串 `"1"`）。
- **为什么**：这是**契约版本**，不是插件的业务版本。加 `V2` 意味着「扩展点契约变了」，
  那时必须同时改 `02` / `04` / 本文与 `08`。→ 用枚举而不是字符串，加值时**编译期**就有提醒。

### D2310　**0 事件 / 0 调度 / 0 配置键**

- **0 事件**：没有订阅方（插件登记变化不影响任何模块的运行时 —— D2308）。
- **0 调度**：没有周期性动作（不扫描目录、不检查更新）。
- **0 配置键**：v1 没有可调上限。⚠️ 不登记「不打算接线」的键（`MEMORY.md` 7.2 的反面）。

---

## 三、三个「容易写成假的」地方

| # | 陷阱 | 正确做法 |
|---|---|---|
| 1 | 用 `Class.forName(name)`（默认 `initialize=true`）做「存在性检查」 | 显式传 `false`（D2305）—— 否则检查本身就执行了第三方代码 |
| 2 | 把 `permissions` 当边界，在文档里写「插件只能做 X」 | 写成「声明式，不强制」（D2304），并在 UI 里标注 |
| 3 | 校验失败仍把 `validatedAt` 置上 | 校验通过才置；失败要留 `validationMessage`（人能看懂） |

---

## 四、下一步

`02-domain-model.md`：2 聚合 / 1 状态机（`enabled` 是布尔不是状态机 —— 见 §一 的说明）/ 值对象 / 错误码。
