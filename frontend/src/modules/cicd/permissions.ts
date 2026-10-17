/**
 * Nexora_CICD 的权限点常量。
 *
 * 与后端 `@RequiresPermission` 的值**逐字一致**（`05-permission-matrix.md` §1.1），共 **5 个**。
 *
 * ## ⚠️⚠️ 四个写权限点都是**高危**，而它们的危险各不相同
 *
 * | 权限点 | 危险在哪 |
 * |---|---|
 * | `ci:repository:manage` | ⚠️ 决定**连哪个外部 Git + webhook token**（token 轮换 = 旧值立即失效） |
 * | `ci:pipeline:manage` | ⚠️ **写 YAML = 定义在目标机上跑什么** —— 所有模块里最重的配置权限 |
 * | `ci:run:trigger` | ⚠️ **触发 = 放出去**（内容已被管 pipeline 的人定义过，但执行本身改变目标机状态） |
 * | `ci:secret:manage` | ⚠️ 写入的是**注入到构建环境的凭据**（write-only，读不到但会被脚本读走） |
 *
 * ## ⚠️ 为什么 `ci:repository:manage` 与 `ci:pipeline:manage` **刻意分开**
 *
 * 两者的危险面不同（「连哪个 Git」vs「跑什么脚本」），`05` §1.1 拆开它们的唯一理由就是
 * 让租户能只给平台团队写脚本、只让应用团队配仓库 —— 并页/合并会把拆开的旋钮又粘回去。
 *
 * ## ⚠️ 变量与秘密用**同一个点**（`ci:secret:manage`）
 *
 * 变量（明文）与秘密（write-only）在**权限上不可分**：都能被脚本读走（`05` §1.1）。
 * 但它们在**二次确认**上刻意分开（变量不确认、秘密确认 —— `04` §一）：
 * 权限相同 ≠ 语义相同（`MEMORY.md` 1.8）。
 *
 * ## ⚠️ 前端守卫只是体验优化
 *
 * **真正的拦截在后端** —— 绕过前端直接调接口同样会被拒。
 */
export const CI_PERMISSIONS = {
  /** 看仓库 / pipeline / run / 日志（已脱敏）/ 变量与秘密的**键名列表** / runners / limits。 */
  VIEW: "ci:pipeline:view",
  /** 仓库增改删 + **webhook token 轮换**（⚠️ 高危）。 */
  REPOSITORY_MANAGE: "ci:repository:manage",
  /** pipeline 增改删（⚠️ 高危：写 YAML = 定义在目标机跑什么）。 */
  PIPELINE_MANAGE: "ci:pipeline:manage",
  /** **Manual 触发** / 取消 / 重试（⚠️ 高危：触发 = 放出去）。 */
  RUN_TRIGGER: "ci:run:trigger",
  /** 变量与秘密的写（新建 / 更新 / 删除）（⚠️ 高危：写的是注入到构建环境的凭据）。 */
  SECRET_MANAGE: "ci:secret:manage",
} as const;

export type CiPermission = (typeof CI_PERMISSIONS)[keyof typeof CI_PERMISSIONS];
