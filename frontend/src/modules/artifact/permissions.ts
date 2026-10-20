/**
 * Nexora_Artifact 的权限点常量。
 *
 * 与后端 `@RequiresPermission` 的值**逐字一致**（`05-permission-matrix.md` §一），共 **4 个**。
 *
 * ## ⚠️⚠️ 三个写权限点都是高危，危险面各不相同
 *
 * | 权限点 | 危险在哪 |
 * |---|---|
 * | `artifact:manage` | ⚠️ **登记 = 让别人下载到「不是我们构建的东西」**；删仓库里的记录 = 抹掉溯源 |
 * | `artifact:download` | ⚠️ **外带字节** —— 与「看清单」是两个危险面（看清单只是元数据） |
 * | `artifact:purge` | ⚠️ **批量删历史，不可逆** |
 *
 * ## ⚠️ `TENANT_MEMBER` 只有 `artifact:view`
 *
 * 成员的默认权限集**不含** `download`（它还要 M19 的 `storage:download`，而成员没有）——
 * 因此成员看到的是「没有下载按钮」的详情页，而不是「点了就 403」的按钮。
 *
 * ## ⚠️ 前端守卫只是体验优化
 *
 * **真正的拦截在后端** —— 绕过前端直接调接口同样会被拒。
 */
export const ARTIFACT_PERMISSIONS = {
  /** 看仓库 / 制品列表 / 详情（含校验和与坐标）/ 限额。 */
  VIEW: "artifact:view",
  /** 建改仓库、登记、删除制品（⚠️ 高危）。 */
  MANAGE: "artifact:manage",
  /** 签发下载跳转（⚠️ 高危：外带字节）。 */
  DOWNLOAD: "artifact:download",
  /** 批量清理过期（⚠️ 高危：不可逆）。 */
  PURGE: "artifact:purge",
} as const;

export type ArtifactPermission = (typeof ARTIFACT_PERMISSIONS)[keyof typeof ARTIFACT_PERMISSIONS];
