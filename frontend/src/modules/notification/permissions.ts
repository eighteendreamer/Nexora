/**
 * Nexora_Notification 的权限点常量。
 *
 * 与后端 `@RequiresPermission` 的值**逐字一致**（`05-permission-matrix.md` §三），共 **5 个**。
 *
 * ## ⚠️⚠️ 收件箱**没有**权限点 —— 它是「登录用户的固有能力」
 *
 * 「看自己的通知」「标记自己的已读」**不需要任何权限点** ——
 * 它们由服务端按 `recipient_user_id` 过滤（`04` §1.1）。
 * 因此本文件里**没有** `notification:inbox` 这样的常量，
 * 铃铛在界面上**始终可见**（`07-ui-pages` §五）。
 *
 * ⚠️ **不要为了「统一」给它加一个权限点** —— 那会让**每个新用户**都要被授予它，
 * 而「看自己的收件箱」本来就不该是一件需要授权的事。
 *
 * ## ⚠️ 普通成员只持有 `PREFERENCE`
 *
 * `TENANT_MEMBER` **只**有 `notification:preference`（**不给前缀**）——
 * 给前缀会让普通成员默认获得 `PROVIDER_MANAGE`（**改投递目标**）。
 * 因此 `TEMPLATE_MANAGE` / `PROVIDER_MANAGE` / `VIEW` / `SEND`
 * 在普通成员那里**都是 false**，界面据此隐藏按钮。
 */
export const NOTIFICATION_PERMISSIONS = {
  /** 查看模板 / 工作流 / Provider 清单（**管理页的入口权限**）。 */
  VIEW: "notification:view",

  /** 手动发一条通知（运维 / 调试）。⚠️ **第一阶段不放界面**（`07-ui-pages` §五）。 */
  SEND: "notification:send",

  /** 模板与工作流的增删改。 */
  TEMPLATE_MANAGE: "notification:template:manage",

  /** 配置投递 Provider（**等于改投递目标**，高危）。 */
  PROVIDER_MANAGE: "notification:provider:manage",

  /** 修改**自己的**通知偏好。 */
  PREFERENCE: "notification:preference",
} as const;

/** 权限点值的联合类型。 */
export type NotificationPermission =
  (typeof NOTIFICATION_PERMISSIONS)[keyof typeof NOTIFICATION_PERMISSIONS];
