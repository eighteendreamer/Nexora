# Nexora_Plugin（M23）　06　事件契约

> 承接 `01` D2308/D2310。**0 领域事件 / 0 通知 / 5 个审计动作**。

---

## 一、0 领域事件

| 判据 | 本模块的情况 |
|---|---|
| 「有订阅方吗？」（`MEMORY.md` 4.13） | **没有**。`enabled` 只影响本模块自己的查询（D2308） |
| 「外部需要知道的结果是什么？」 | 插件登记**不改变任何模块的运行时** → 没有「结果」可广播 |

⚠️ 特别地：**不要**发 `PluginEnabledEvent` 之类的事件。
它会让别的模块**以为**「启用 = 可用」，而 v1 的启用只是治理标记（D2308）——
那是最坏的一种契约：**事件名在撒谎**。

→ 架构守卫断言 `com.nexora.plugin.events` 与 `.api` 包**零类**（`09` 2320）。

---

## 二、0 通知（不接 M20）

插件登记是**低频的管理动作**（一次部署做一次），没有「完成后通知谁」的场景。
→ 不注入 `ObjectProvider<NotificationFacade>`，连可选依赖都不加。

---

## 三、5 个审计动作（`PluginWriteSupport` 的常量）

| 动作 | 何时 | 高危 | 明细必须含 |
|---|---|---|---|
| `plugin.registration.save` | 登记 / 改登记 | ✅ | `pluginId`、`extensionPoint`、`implementationClass`、**改了什么**（字段名列表） |
| `plugin.registration.validate` | 校验 | ✅ | `pluginId`、`passed`、失败原因（截断到 200） |
| `plugin.registration.enable` | 启用 | ✅ | `pluginId`、`apiVersion` |
| `plugin.registration.disable` | 停用 | ✅ | `pluginId`、**是否有启用的依赖方**（有则不该成功，所以这里应写「无」） |
| `plugin.registration.delete` | 删除 | ✅ | `pluginId`、`extensionPoint` |

### 3.1 ⚠️ 为什么 `validate` 也要审计

它是**唯一**一个「会改变 `validatedAt` 从而解锁 enable」的动作。
若只审计 enable 而不审计 validate，就答不出「谁在什么时候让它变成可启用的」。

### 3.2 ⚠️ `implementationClass` 进审计（而不是只进库）

它指向的类**将来会被装配**（做运行时装载那天）。审计是唯一能回答
「这个类名是谁写进来的」的地方 —— 而库里的行会被改。

---

## 四、下一步

`07-ui-pages.md`：2 页；§34 **第 5 次**同型缺口的回写。
