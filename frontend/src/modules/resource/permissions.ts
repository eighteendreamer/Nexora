/**
 * Nexora_Resource 的权限点常量。
 *
 * 与后端 `@RequiresPermission` 的值**逐字一致**（`05-permission-matrix.md` §三），共 **11 个**。
 *
 * ## ⚠️ 11 个里只有 1 个是「读」
 *
 * `resource:view` 是唯一的读权限点；其余 10 个都是写或高危。
 * ⚠️ **`logs` / `inspect` 也是独立权限点** —— 它们看起来是「读」，
 * 但它们**从被管的机器上取原始数据**：
 *
 * | 端点 | 风险 |
 * |---|---|
 * | `logs` | 日志里**可能有密码、token**（那是用户自己服务的日志） |
 * | `inspect` | 它的 `Config.Env` **经常有密码** |
 *
 * 因此让「能看容器列表」与「能看容器日志」可以**分开授权**。
 *
 * ## ⚠️ 本模块**没有** `resource:container:terminal`
 *
 * 「打开终端」是**跳转到 M10 的终端页**，用的是 M10 的 `server:terminal` ——
 * 新造一个会让「打开同一个终端」有两个权限点，
 * 而用户配了一个、另一个没配时表现为「M10 的终端页能开、从容器页跳过去却是 403」，
 * **且不报错**。
 */
export const RESOURCE_PERMISSIONS = {
  /** 查看资源清单与详情（**唯一读权限点**）。 */
  VIEW: "resource:view",

  /** 触发一次发现。 */
  DISCOVER: "resource:discover",

  /** 确认 / 取消「应用 → 项目」的关联。 */
  LINK: "resource:link",

  /** 启动容器。 */
  CONTAINER_START: "resource:container:start",

  /** 停止容器（**会中断服务**）。 */
  CONTAINER_STOP: "resource:container:stop",

  /** 重启容器（**会中断服务**）。 */
  CONTAINER_RESTART: "resource:container:restart",

  /** 删除容器（**不可逆**）。 */
  CONTAINER_REMOVE: "resource:container:remove",

  /** 重建容器（**销毁并新建**，仅 Compose 容器）。 */
  CONTAINER_REBUILD: "resource:container:rebuild",

  /** 查看容器日志（**独立权限点**：日志可能含敏感信息）。 */
  CONTAINER_LOGS: "resource:container:logs",

  /** 查看容器详情（**独立权限点**：`Config.Env` 经常有密码）。 */
  CONTAINER_INSPECT: "resource:container:inspect",

  /** 清理（服务器级，**不可逆且影响面大**）。 */
  CLEAN: "resource:clean",
} as const;

/** 权限点值的联合类型。 */
export type ResourcePermission =
  (typeof RESOURCE_PERMISSIONS)[keyof typeof RESOURCE_PERMISSIONS];
