/**
 * Nexora_Server 的权限点常量。
 *
 * 与后端 `@RequiresPermission` 的值**逐字一致**（`05-permission-matrix.md` §三），
 * 共 **23 个**。
 *
 * ## 为什么集中在这里而不是散落在页面里
 *
 * 与 M09 同源：后端已把它们登记进 `IamPermissionCatalog`，前端若各处写字符串字面量，
 * 一个拼写错误（`server:credential:assign` 写成 `server:credential:assgin`）
 * **不会报错** —— `can()` 只是返回 `false`，表现为「这个按钮永远不显示」，
 * 而排查会从「权限配置错了」开始，方向完全错。
 *
 * ## ⚠️ 23 个里只有 6 个是「读」
 *
 * 与 M09 的 18 个里只有 1 个读权限点不同 —— M10 的读面更宽：
 * `server:view`（服务器）/ `server:credential:view`（凭据元数据）/
 * `server:file:read`（文件）/ `server:test`（连接测试，**只读探测**）。
 * 其余都是写或高危。
 *
 * ## ⚠️ 命名受控：**最多三段**
 *
 * `PermissionCode` 的正则与 `ck_iam_permission_code_format` 都只允许 2–3 段。
 * 因此是 `server:command:execute` 而不是 `server:command:execute:any`。
 * 四段会在**应用启动注册权限点时**抛错（不是编译期）。
 *
 * ## ⚠️ §13 明列的三个**不能改名**
 *
 * `server:view` / `server:terminal` / `server:restart` —— 实施文档 §13 直接给了这三个，
 * 而 `server:terminal` **是两段**（不是 `server:terminal:connect`）。
 */
export const SERVER_PERMISSIONS = {
  /** 查看服务器列表与详情（**唯一读权限点**）。 */
  VIEW: "server:view",

  /** 登记服务器。 */
  CREATE: "server:create",

  /** 修改服务器（名称 / 地址 / 用户 / 环境 / 描述 / 分组）。 */
  UPDATE: "server:update",

  /** 删除服务器（**高危**）。 */
  DELETE: "server:delete",

  /** 连接测试（**只读探测，不执行命令**）。 */
  TEST: "server:test",

  /** 在线终端（§13，**两段**）。 */
  TERMINAL: "server:terminal",

  /** 重启服务器（§13，**两段**）。 */
  RESTART: "server:restart",

  /** 执行任意命令（**高危**）。 */
  COMMAND_EXECUTE: "server:command:execute",

  /** 列目录 / 读文件。 */
  FILE_READ: "server:file:read",

  /** 上传文件（**高危**，限白名单目录）。 */
  FILE_WRITE: "server:file:write",

  /** 查看凭据**元数据**（**不含密钥**）。 */
  CREDENTIAL_VIEW: "server:credential:view",

  /** 新建凭据（**高危**）。 */
  CREDENTIAL_CREATE: "server:credential:create",

  /** 轮换凭据（**高危**）。 */
  CREDENTIAL_ROTATE: "server:credential:rotate",

  /** 退役凭据（**高危，不可逆**）。 */
  CREDENTIAL_RETIRE: "server:credential:retire",

  /** 把凭据绑定到服务器。 */
  CREDENTIAL_ASSIGN: "server:credential:assign",

  /** 新建分组。 */
  GROUP_CREATE: "server:group:create",

  /** 修改分组。 */
  GROUP_UPDATE: "server:group:update",

  /** 删除分组（**高危**）。 */
  GROUP_DELETE: "server:group:delete",

  /** 新建标签。 */
  TAG_CREATE: "server:tag:create",

  /** 修改标签。 */
  TAG_UPDATE: "server:tag:update",

  /** 删除标签（**高危**）。 */
  TAG_DELETE: "server:tag:delete",

  /** 整体替换某服务器的标签。 */
  TAG_REPLACE: "server:tag:replace",

  /** 确认主机密钥变更（**高危，安全决策**）。 */
  HOSTKEY_CONFIRM: "server:hostkey:confirm",
} as const;

/** 权限点值的联合类型（供需要精确类型的入参使用）。 */
export type ServerPermission =
  (typeof SERVER_PERMISSIONS)[keyof typeof SERVER_PERMISSIONS];
