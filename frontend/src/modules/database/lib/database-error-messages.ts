/**
 * Nexora_Database 的展示层错误文案（**只补「然后我该做什么」**）。
 *
 * ## ⚠️⚠️ 它不是后端文案的副本
 *
 * 与 M06–M13 同一纪律（`ROADMAP` §5.2 自检第 4 条）：后端 `DatabaseErrorCode` 的
 * `message` 已经是一句可读中文，而**它回答不了「我该改哪里」**。
 * 例如「连接目标参数非法」—— 用户需要知道「**是 host / port / 库名哪一个、什么形状算合法**」。
 *
 * ⚠️ **没有映射的码回落到后端 `message`**（**设计内行为**，不是缺口）——
 * 见 {@link describeDatabaseError}。
 *
 * ⚠️ **每一条与后端默认文案不同的差异都登记在
 * `frontend/src/guard/error-message-parity.test.ts` 的 `KNOWN_DIFFERENCES`** ——
 * 两侧的快照都被钉住（O-33 要防的「后端改了、界面没改」）。
 */
import { errorCodeOf } from "@/lib/api-client";

/** 连接不存在 / 跨租户 / 已软删（404 —— **刻意不区分**）。 */
export const DATABASE_CONNECTION_NOT_FOUND = "DATABASE_CONNECTION_NOT_FOUND";

/** 租户内连接名重复（409）。 */
export const DATABASE_CONNECTION_NAME_DUPLICATE = "DATABASE_CONNECTION_NAME_DUPLICATE";

/** 对停用连接执行查询（409 —— 测试连接除外）。 */
export const DATABASE_CONNECTION_DISABLED = "DATABASE_CONNECTION_DISABLED";

/** 修改连接类型（400 —— 显式拒绝）。 */
export const DATABASE_CONNECTION_KIND_IMMUTABLE = "DATABASE_CONNECTION_KIND_IMMUTABLE";

/** host / port / 库名 / 参数形状非法（400）。 */
export const DATABASE_CONNECTION_TARGET_INVALID = "DATABASE_CONNECTION_TARGET_INVALID";

/** 新建未带凭据（400）。 */
export const DATABASE_CREDENTIAL_REQUIRED = "DATABASE_CREDENTIAL_REQUIRED";

/** 凭据形状非法 / 账号密码只给其一（400）。 */
export const DATABASE_CREDENTIAL_INVALID = "DATABASE_CREDENTIAL_INVALID";

/** serverId 不属于本租户（404）。 */
export const DATABASE_SERVER_NOT_FOUND = "DATABASE_SERVER_NOT_FOUND";

/** 检查器拒绝（400 —— message 带规则号）。 */
export const DATABASE_SQL_NOT_ALLOWED = "DATABASE_SQL_NOT_ALLOWED";

/** SQL 超 64 KB（400）。 */
export const DATABASE_SQL_TOO_LARGE = "DATABASE_SQL_TOO_LARGE";

/** 目标库拒绝凭据（502）。 */
export const DATABASE_AUTH_FAILED = "DATABASE_AUTH_FAILED";

/** 连不上（502）。 */
export const DATABASE_CONNECT_FAILED = "DATABASE_CONNECT_FAILED";

/** 元数据读取失败（502）。 */
export const DATABASE_METADATA_FAILED = "DATABASE_METADATA_FAILED";

/** 执行超时（504）。 */
export const DATABASE_QUERY_TIMEOUT = "DATABASE_QUERY_TIMEOUT";

/** 目标库执行报错（502 —— message 含原文）。 */
export const DATABASE_QUERY_FAILED = "DATABASE_QUERY_FAILED";

/** 乐观锁冲突（409）。 */
export const DATABASE_VERSION_CONFLICT = "DATABASE_VERSION_CONFLICT";

/**
 * 展示层文案（**16 个码逐一覆盖** —— 本模块的码少、每个都值得一句「怎么办」）。
 *
 * ⚠️ 键与 `DatabaseErrorCode` 的枚举名**逐字一致**；值与后端默认文案的差异逐条登记在守卫测试里。
 */
export const DATABASE_ERROR_MESSAGES: Record<string, string> = {
  [DATABASE_CONNECTION_NOT_FOUND]:
    "这条连接不存在（可能已被删除，或不属于当前租户）—— 刷新列表看看；不要反复重试。",
  [DATABASE_CONNECTION_NAME_DUPLICATE]:
    "已有同名的连接 —— 到列表里找到它改，而不是新建第二条（软删的旧连接不占名字）。",
  [DATABASE_CONNECTION_DISABLED]:
    "这条连接处于停用状态 —— 在列表里「启用」它，或换一条连接执行。（测试连接不受停用影响）",
  [DATABASE_CONNECTION_KIND_IMMUTABLE]:
    "数据库类型不可修改：换类型 = 新建一条连接并停用旧的 —— 请「新建」而不是改这条。",
  [DATABASE_CONNECTION_TARGET_INVALID]:
    "连接目标不合法：主机名不能带 ? / 空格；端口 1–65535；库名不含引号；SSL 档位取下拉里的值。",
  [DATABASE_CREDENTIAL_REQUIRED]: "新建连接必须同时提供账号与密码（平台将用它对连接目标库）。",
  [DATABASE_CREDENTIAL_INVALID]:
    "账号与密码必须成对提供（轮换时也一样）—— 半对更新会产生「账号换了密码没换」，因此形状上拒绝。",
  [DATABASE_SERVER_NOT_FOUND]:
    "所选服务器不存在或不属于当前租户 —— 到「服务器」页确认后重选，或先留空（服务器只是标注）。",
  [DATABASE_SQL_NOT_ALLOWED]:
    "SQL 被只读检查器拒绝 —— 看消息里的规则号（R1–R6）对照下方说明修正；平台只允许单条只读语句。",
  [DATABASE_SQL_TOO_LARGE]: "SQL 超过 64 KB 上限 —— 去掉大段注释或不必要的内容再试。",
  [DATABASE_AUTH_FAILED]:
    "目标库拒绝了这个账号 —— 到连接编辑里核对账号与密码（也可能是目标库把该账号锁了）。",
  [DATABASE_CONNECT_FAILED]:
    "连不上目标库 —— 先在连接页「测试连接」定位：网络不通 / 端口错 / 库名不存在都会落在这里。",
  [DATABASE_METADATA_FAILED]:
    "读取目标库结构失败 —— 树是实时读的；先「测试连接」把连接测通，再回来浏览。",
  [DATABASE_QUERY_TIMEOUT]:
    "查询超过时限被服务器中止 —— 加 WHERE / LIMIT 收窄范围，或请管理员调整超时上限（见页面上的当前上限）。",
  [DATABASE_QUERY_FAILED]:
    "目标库执行报错 —— 消息里是目标库的原文，按它的提示改 SQL（表名 / 列名拼写最常见）。",
  [DATABASE_VERSION_CONFLICT]: "这条连接已被他人修改，你的操作尚未生效。请刷新后重试。",
};

/**
 * 检查器规则号 → 文案（六条 —— 与后端 `ReadOnlySqlValidator` 的 R1–R6 逐字一致）。
 *
 * ⚠️ 展示形态是「规则号 + 一句人话」，用于 `DATABASE_SQL_NOT_ALLOWED` 的补充说明。
 */
export const DATABASE_RULE_MESSAGES: Record<string, string> = {
  R1: "R1 可执行注释：MySQL 的 /*!…*/ 会被服务器当代码执行——只读检查器不接受这种写法。",
  R2: "R2 单语句：一次只能执行一条语句（分号分隔的多条会被拒绝）。",
  R3: "R3 语句类型：只允许 SELECT / WITH / EXPLAIN / VALUES 之外的都不行（含 DROP、DELETE、SHOW 等）。",
  R4: "R4 会改数据：语句带有写入特征（如 WITH 里嵌了 DELETE/UPDATE、FOR UPDATE 锁行）。",
  R5: "R5 锁定或写文件：SELECT … FOR UPDATE / INTO OUTFILE 一类会拿锁或写目标机文件。",
  R6: "R6 嵌套形状：EXPLAIN / WITH 里的子语句也必须是通过检查的只读形状。",
};

/**
 * 从错误里提取规则号（后端 message 形如「…（R4 会改数据：…）」）。
 *
 * @param error 错误
 * @returns 规则号（如 `R4`）；提取不到时 `null`
 */
export function violationRuleOf(error: unknown): string | null {
  if (!(error instanceof Error)) {
    return null;
  }
  const match = /R[1-6]/.exec(error.message);
  return match ? match[0] : null;
}

/**
 * 把错误转成可展示的文案。
 *
 * ⚠️ 优先用本模块维护的文案（{@link DATABASE_ERROR_MESSAGES}），
 * 没有映射时**回落到后端 `message`** —— 后端是事实来源，前端只补「怎么办」。
 *
 * @param error 错误
 * @returns 展示文案
 */
export function describeDatabaseError(error: unknown): string {
  const code = errorCodeOf(error);
  if (code !== null) {
    const mapped = DATABASE_ERROR_MESSAGES[code];
    if (mapped !== undefined) {
      return mapped;
    }
  }
  if (error instanceof Error) {
    return error.message;
  }
  return "请求未能完成，请稍后重试。";
}
