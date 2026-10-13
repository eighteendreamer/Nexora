# Nexora_CICD（M14）　06　事件契约

> 承接 `01-module-design.md` D110（**重估后：0 事件**）与 M20 的 `NotificationFacade` 既有形态。
> 判据（全平台同款）：**「订阅方必须真实存在」**——发一个没人听的事件 = 固定一个没有需求的方向。

---

## 一、结论：**发布 0 个 / 订阅 0 个**（候选逐个核对）

### 1.1 六个候选事件的逐条核对

| # | 候选 | 提出理由 | 为什么不成立 |
|---|---|---|---|
| 1 | `RunFinishedEvent`（run 终态） | 「M20 构建失败通知」+ 「M15 将来自动部署」 | ⚠️ **M20 不用事件**（见 §二——既有形态是直接调 `sendByEvent`）；M15 **未交付**（「预期订阅方」不是真实订阅方——`04` 的「上游替下游做决定」教训）；→ **两个理由都不成立** |
| 2 | `StepFailedEvent` | 细粒度失败信号 | 比 #1 更细的同一件事——**run 详情 + 日志**已经承载；无第二用途 |
| 3 | `PipelineChangedEvent`（定义变更） | 「配置审计」 | 审计走 **M05 端口**（不进事件——M10/M13 同款判据：审计是合规要求，不能因订阅方被禁用而丢） |
| 4 | `SecretRotatedEvent` | 「安全告警」的候选 | M10 的 `ServerCredentialRotatedEvent` 有先例（订阅方「无，供 M05 检索」）——⚠️ 但那个先例的备注是「**无订阅方**」；M14 不发同款（审计已覆盖；真要告警时按 M20 的规则体系加） |
| 5 | `WebhookTriggeredEvent` | 「外部触发可听」 | run 列表 + `triggered_by` 已承载；无用途 |
| 6 | `RunnerUnavailableEvent` | 「目标机不可达」 | 这是**单步失败**的一种（落日志段）——run 层的信号已足够 |

### 1.2 ⚠️ 与 M10 的对照（「7 个事件也活得很好」——为什么 M14 一个都不发）

M10 的 7 个事件有**真实在册的预期订阅方**（M12/M13/M20——它们已交付/在交付序列中）；
M14 的 v1 **没有任何已交付或将交付的订阅方**（M20 不用、M15 未交付）。
**纪律不因「别人都在发」而放宽**——发空转事件会把「事件表」变成装饰。

### 1.3 ⚠️ 如实登记的后果

- M15（未交付）若需要「pipeline 完成后自动部署」**听不到**——届时按纪律**再评估**：
  要么 M15 改「主动调 M14 的 api」（D112 的 `CiRunFacade`——**更可能的形态**，
  照 M12/M13 的通知先例），要么真出现「多个订阅方」再加事件；
- **不预留 `events` 包**（与 M13 的 0 事件同款：断言「不存在」，而不是留空包）。

---

## 二、通知机制（**不是事件**——`sendByEvent` 直接调用）

⚠️ 与 M13 的 `NotificationAlertNotifier` **逐字同款**（`adapter/output/alert/`）：

```text
RunOrchestrationService（执行线程）
   ↓ run 落 FAILED（或 CANCELLED?——**只发 FAILED**，取消是用户动作不需要通知）
CiNotificationAdapter（adapter/output/alert/）
   ↓ notificationFacade.sendByEvent(tenantId, "ci.run.failed", variables)
M20（工作流驱动：收件人/模板/渠道——**零 M20 代码改动**）
```

| 决策点 | 结论 | 依据 |
|---|---|---|
| eventCode | **`ci.run.failed`**（一个码） | 与 M12/M13 的 `monitor.alert.*` / `log.alert.*` 同族命名 |
| variables | `pipelineName` / `repositoryName` / `runId` / `failedStepName` / `failedAt`——⚠️ **不含任何命令原文与日志内容**（§57） | 载荷禁令（照 M10 事件的三条禁令） |
| 失败面 | **不抛异常、不看返回值**（M20 的 `sendByEvent` 保证不抛；返回 `EventSendResult` 三种「没发」状态可查） | 通知失败**不能影响 run 的终态落库**（顺序：先落终态 → 再通知） |
| 降级 | M20 不可用（`ObjectProvider` 为空）→ **跳过 + WARN**（通知是增强，不是 run 的一部分） | 与 M12/M13 同款 |
| 频率 | **每次 FAILED 都发**（不做去重/静默）——重复失败发多条是诚实的 | M20 的渠道偏好与去重是 M20 的事（职责边界） |

⚠️ **「工作流未配置」的行为**（M20 的 `EventSendResult.Status`）：
「没有工作流」= 正常（租户没开这个通知）——**不 WARN**；「启用着但没配收件人」= 配置错误——**WARN**（照 M20 的三态区分）。

---

## 三、与 M05 的连接（审计走端口——不进事件）

- 本模块的审计动作（`ci.repository.*` / `ci.pipeline.*` / `ci.run.triggered` / `ci.secret.*` 等——
  `09` 会配「审计动作恰好 N 个」的守卫）全部经 `com.nexora.core.audit.AuditEventPublisher` 端口。
- ⚠️ **被拒步骤的审计**（`CI_STEP_DANGEROUS_COMMAND`）**永远写**（安全事件——照 M10 的 DENY 分级先例）。

## 四、⚠️ 对 `Nexora_Notification/00-scope.md` 的回写（两处「未核实」核销）

| 原文位置 | 原登记 | 核销为 |
|---|---|---|
| `Nexora_Notification/00-scope.md` §二 | 「M14 CI/CD → 构建失败通知 → 未开工 → ⏸ 未核实」 | ✅ **已核实（2026-10-13）**：M14 用 `sendByEvent("ci.run.failed", …)`（照 M12/M13 既有形态）——**无需订阅通道、无需 M20 代码改动**（工作流数据即开通） |
| 同文件 §（接入前重估） | 「M12/M14 接入前重新评估」 | ✅ M14 的结论同上；M12 已交付（其形态与 M14 相同——`sendByEvent`） |

（`06` 的 B→A 预测表**不适用**——本模块 0 事件。）

## 五、下一步

`07-ui-pages.md`（**8 页**的交互细化：YAML 编辑器 / 日志轮询 / 危险步骤的展示——⚠️ 含 `07`
新发现的第 8 页「仓库」）→ `08/09`。
