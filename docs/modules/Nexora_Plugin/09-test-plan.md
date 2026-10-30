# Nexora_Plugin（M23）　09　测试计划

> 用例编号 **2300–2330**。⚠️ 每条都要有**落点**；未覆盖的**如实登记**（§八）。

---

## 一、领域单测（2300–2307）

| # | 用例 | 断言要点 |
|---|---|---|
| 2300 | `PluginId` 合法/非法 | `stripe-adapter` ✅；`Stripe` / `a` / `a_b` ❌ |
| 2301 | `PluginVersion` 形状 | `1.0` / `1.2.0` / `2.0.0-rc.1` ✅；`v1.0` / `latest` / `1.0.0.0.0` ❌ |
| 2302 | `PluginApiVersion` 解析 | `"1"` ✅；`"2"` / `""` ❌（⚠️ 白名单只有 1） |
| 2303 | `ImplementationClass` 形状 | `com.a.B` ✅；`Foo`（无包名）/ `a..B` ❌ |
| 2304 | `PluginPermission` 形状 | `billing:payment` / `audit:log:view` ✅；`billing` / `Billing:Payment` ❌ |
| 2305 | ⚠️ `dependencies` / `permissions` 归一 | `null` → **空数组**（不是保留 null）；空数组保持空数组 |
| 2306 | `PluginRegistration.create` 默认 | 新建时 `enabled=false`、`validatedAt=null` |
| 2307 | ⚠️ 改元数据**清空校验** | `changeMetadata(...)` 后 `validatedAt=null` 且 `enabled=false`（`04` §3.2） |

---

## 二、架构守卫（2308–2315）

| # | 规则 |
|---|---|
| 2308 | 分析范围非空（`> 15` 类 + `PluginWriteSupport` 在内） |
| 2309 | 领域层不依赖 application / adapter / infrastructure；不用 Spring 容器注解 |
| 2310 | ⚠️ **9 条端点每条都有 `@RequiresPermission`**，且**扫到的条数 == 9** |
| 2311 | ⚠️ 写端点绑定**正确**的权限点（8 条全是 `plugin:manage`，3 条读是 `plugin:view`） |
| 2312 | ⚠️ 审计动作**恰好 5 个**（`06` §三） |
| 2313 | ⚠️ **没有 `api` 包 / 没有 `events` 包**（0 契约、0 事件） |
| 2314 | ⚠️ **`pom.xml` 不含 `pf4j`** —— 把「v1 不装载」钉在构建里（加了会红，逼人回来改 `01` D2301） |
| 2315 | ⚠️ **扩展点种子恰好 7 个**（读 `V2300` 的 `INSERT` 行数）—— 与 `00` §3.2 的 7 个对齐 |

⚠️ 2310 / 2312 / 2314 三条要做**红验证**。

---

## 三、MockMvc（2316–2325）

| # | 用例 | 断言 |
|---|---|---|
| 2316 | 登记缺 `confirmed` → 428 | `Nexora_App/src/test/java/com/nexora/plugin/PluginApiIntegrationTest.java` → `登记缺确认428()`（`AuthenticatedApiIntegrationTest` 基类，MockMvc） |
| 2317 | 登记 → 201，且 `enabled=false`、`validatedAt=null` | 同上 → `登记成功但不可用()` |
| 2318 | ⚠️ `apiVersion="2"` → 400 `AI_API_VERSION_UNSUPPORTED`（本模块码 `PLUGIN_…`） | 同上 → `不支持的契约版本()`；实际码 `PLUGIN_API_VERSION_UNSUPPORTED`（`PluginApiVersion:48`） |
| 2319 | ⚠️ 扩展点不存在 → 404 `PLUGIN_EXTENSION_POINT_NOT_FOUND` | 同上 → `扩展点不存在404()` |
| 2320 | ⚠️ 实现类不存在 → validate 返回 **200 + passed=false**（校验是动作，不是错误） | 同上 → `实现类不存在()` |
| 2321 | 校验通过 → 200 + passed=true，且库里 `validatedAt` 非空 | 同上 → `校验通过()` |
| 2322 | ⚠️ 未校验就 enable → **428 `PLUGIN_NOT_VALIDATED`** | 同上 → `未校验不能启用()` |
| 2323 | 校验后 enable → 200，`enabled=true` | 同上 → `校验后可启用()` |
| 2324 | ⚠️ 被**启用**的插件依赖 → disable/delete → 409 `PLUGIN_ILLEGAL_STATE`；被**停用**的依赖 → 允许（正反各一） | 同上 → `依赖检查正反两面()` |
| 2325 | ⚠️ `PATCH` 改实现类 → 200 且 `validatedAt=null`、`enabled=false` | 同上 → `改登记会作废校验()` |

---

## 四、持久化集成（2326–2328，真库）

| # | 用例 | 断言 |
|---|---|---|
| 2326 | `pluginId` 唯一 | 第二次插入 → 409 翻译（不是 500） |
| 2327 | 乐观锁 | 旧 `lockVersion` 更新 → 空 → 409 |
| 2328 | ⚠️ jsonb 往返 | `dependencies` / `permissions` 读回来元素顺序与内容一致（⚠️ 不用字符串相等，`MEMORY.md` 2.11） |

---

## 五、前端（2329–2330）

| # | 用例 |
|---|---|
| 2329 | 路由装配：2 条都能解析 + 都包 `RequirePermission` + 菜单不指向 404；模块描述符 `artifact` 是 **`Nexora_Plugin_API`** |
| 2330 | `describePluginError` 覆盖 10 个码；`describeValidation` 三态；`describeDependencies([])` 返回「无」 |

---

## 六、DDL 探针（**17/17 已跑**，`03` §四）

`.workbuddy-ai/e2e/m23_probe.sql` —— 8 条闸门正反各验 + 断言 `mismatches = 0` / `total = 17`。

---

## 七、⚠️ 真实 HTTP 冒烟：**不做**（并说明为什么）

前 4 个模块都有冒烟脚本，本模块**没有** —— 理由：

1. 它的写路径**全部是「登记 + 校验 + 启停」**，没有跨模块调用、没有外部系统、没有真实数据流动；
   MockMvc 已经把整条链路走完（2316–2325）；
2. 冒烟相对 MockMvc 的**唯一增量**是「真 HTTP + 真库」，而本模块的库层约束已由 DDL 探针（17 例）覆盖；
3. ⚠️ **不为了「和别的模块一样」而写一个只证明「它能启动」的脚本** ——
   那种脚本会让人以为「核心能力验过了」。

---

## 八、⚠️ 未覆盖项（如实登记）

| # | 未覆盖 | 为什么 | 影响 |
|---|---|---|---|
| 1 | **运行时装载插件代码** | ⚠️ v1 刻意不做（JDK 21 无沙箱，`01` D2301） | 「插件真的能跑」**从未被验证**，因为功能不存在 |
| 2 | **签名验证** | 需要信任根（平台密钥对 + 签发流程），与 #1 同批 | 同上 |
| 3 | **`permissions` 的强制** | JDK 21 无法强制（D2304） | 字段只是**声明**，UI 已标注 |
| 4 | **「实现类真的实现了那个扩展点」** | 需要接口可见（在 M19/M20/M21/M22 里）→ 会让本模块依赖 4 个模块（`00` §二 #4） | 只验证「类在 classpath 上」（D2305） |
| 5 | **循环依赖检测** | v1 不做拓扑排序（D2306） | `A↔B` 互相依赖会被接受 |
| 6 | **前端 2 页** | ✅ **已实现**（2026-10-20）：`/plugins`（登记/校验/启停/删除）+ `/plugins/extension-points`；lib 三件 + 4 个测试文件；O-33 守卫纳入 `PLUGIN_` 前缀 11 条差异 | ✅ **视觉 e2e 已做**（`.workbuddy-ai/e2e/m23_ui_chain.mjs`，真实浏览器 **12/12**）：登记 → 未校验时「登记为可用」disabled → 校验 → 徽标「通过」→ 登记为可用 → 状态变「已登记为可用」→ 扩展点统计 +1 |
| 7 | **`O-55`（老租户拿不到 `plugin:*`）** | M03 的问题，不在本模块修 | 真实升级需手工授权 |

⚠️ **#1 是本节最重要的一条**：本模块交付的是**治理能力**，不是**运行能力**。
任何把它读成「平台支持运行时插件了」的说法都是错的。

---

## 九、下一步

实现顺序：领域层 → 持久化 + 探针 → 应用层 → Web + MockMvc → 前端。
