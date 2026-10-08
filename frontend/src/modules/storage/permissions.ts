/**
 * Nexora_Storage 权限点常量（4 个）。
 *
 * 与后端 `docs/modules/Nexora_Storage/05-permission-matrix.md` §二 一一对应。
 *
 * 前端只做**展示层显隐**，**真正的拦截在后端** ——
 * 隐藏按钮只是体验优化，不是安全边界。
 *
 * ## ⚠️ 只有 4 个，而契约表里一度有 5 个
 *
 * 初稿列过一个 `storage:lifecycle:manage`，而它**没有任何端点**
 * （保留期改用 M04 配置系统的键）—— 那是**死配置**：会被注册、出现在权限树里、
 * 可以勾选，而**勾了什么也不会发生**。
 *
 * ## ⚠️ 没有 `storage:bucket:*`
 *
 * 桶由**平台**管理（`00-scope` D2）—— 桶名全局唯一，租户建桶会互相阻塞。
 */
export const STORAGE_PERMISSIONS = {
  VIEW: "storage:view",
  UPLOAD: "storage:upload",
  DOWNLOAD: "storage:download",
  DELETE: "storage:delete",
} as const;

export type StoragePermission = (typeof STORAGE_PERMISSIONS)[keyof typeof STORAGE_PERMISSIONS];

/**
 * ⚠️ 两条权限是**配套**的（`07-ui-pages.md` §四）。
 *
 * 「给某人附件上传能力」需要同时给：
 * - 业务模块的 `*:attachment:*`（登记元数据）
 * - 本模块的 `storage:upload`（申请上传地址）
 *
 * ⚠️ 只给前者会表现为「**能建需求但传不了附件**」，且**不报错**（只是 403）。
 * 这一条要写进 M03 的**权限树说明文案** —— 因为「哪些业务权限与 storage 配套」
 * 是**开放集合**（未来 M13 日志归档、M18 报表导出也会用）。
 */
export const STORAGE_UPLOAD_PAIRING_HINT =
  "附件上传需要同时授予业务模块的附件权限与本模块的 storage:upload";
