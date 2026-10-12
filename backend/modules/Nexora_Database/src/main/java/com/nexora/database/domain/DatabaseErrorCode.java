package com.nexora.database.domain;

import com.nexora.core.common.exception.NexoraError;
import org.springframework.http.HttpStatus;

/**
 * Nexora_Database 的错误码（{@code 04-api-contract.md} §四，**恰好 16 个**）。
 *
 * <p>实现 {@link NexoraError} 而不是往 Core 的 {@code ErrorCode} 里堆 ——
 * 后者是平台级通用错误码（与 M12/M13 同一判据）。
 *
 * <h2>HTTP 状态的选取原则（{@code 04} §一「错误方向」）</h2>
 * <ul>
 *   <li>{@code 400} —— 配置/输入<strong>写错了</strong>（形状非法 / 只给一半凭据）；</li>
 *   <li>{@code 404} —— 不存在<strong>或不属于本租户</strong>（⚠️ <strong>刻意不区分</strong>）；</li>
 *   <li>{@code 409} —— 状态冲突（名称重复 / 停用连接 / 乐观锁）；</li>
 *   <li>{@code 502} —— <strong>世界的当前状态</strong>：目标库不可达 / 拒绝凭据 / 执行报错
 *       （请求本身没错——引导用户去查环境或改连接，而不是改请求）；</li>
 *   <li>{@code 504} —— <strong>等太久了</strong>（超时——引导用户收窄查询）。</li>
 * </ul>
 *
 * <h2>⚠️⚠️ 四类情形<u>刻意不做成错误码</u>（{@code 04} §4.1）</h2>
 * <ol>
 *   <li><strong>结果被截断</strong> —— 它是成功的一种（{@code status=TRUNCATED}）：
 *       §62 是「限制」不是「禁令」；</li>
 *   <li><strong>测试连接失败</strong> —— 测试<strong>正是为了知道这个</strong>：
 *       恒 {@code 200} 的结论信封（{@link #DATABASE_AUTH_FAILED} 只用于<u>执行</u>路径）；</li>
 *   <li><strong>账号具备写权限</strong>（{@code accountReadOnly=false}）—— 是<strong>提示</strong>不是错误；</li>
 *   <li><strong>表列表 {@code truncated=true}</strong> —— 同「截断」判据（列表状态位）。</li>
 * </ol>
 */
public enum DatabaseErrorCode implements NexoraError {

    // ── 连接与凭据 ────────────────────────────────────────────
    /** 连接不存在（或不属于本租户 / 已软删 —— **刻意不区分**）。 */
    DATABASE_CONNECTION_NOT_FOUND(
            "DATABASE_CONNECTION_NOT_FOUND", "数据库连接不存在", HttpStatus.NOT_FOUND),
    /** 租户内连接名重复（软删后名字释放 —— `03` 的部分唯一索引）。 */
    DATABASE_CONNECTION_NAME_DUPLICATE(
            "DATABASE_CONNECTION_NAME_DUPLICATE", "已存在同名数据库连接", HttpStatus.CONFLICT),
    /** 对**停用**的连接执行查询（⚠️ 测试连接**除外** —— `02` §3.4 的刻意例外）。 */
    DATABASE_CONNECTION_DISABLED(
            "DATABASE_CONNECTION_DISABLED", "该连接已停用（先启用再执行）", HttpStatus.CONFLICT),
    /**
     * ⚠️ 请求试图**修改连接类型**（{@code kind}）—— 显式拒绝，不是静默忽略。
     *
     * <p>照 M12 的「探测类型不可变」先例：「接线层收下但静默忽略」会让「为什么改不了」
     * 变成谜，且会用**旧 kind** 校验新参数、报出**指向错误方向**的消息。
     */
    DATABASE_CONNECTION_KIND_IMMUTABLE(
            "DATABASE_CONNECTION_KIND_IMMUTABLE", "连接类型不可修改（请新建连接）",
            HttpStatus.BAD_REQUEST),
    /** host / port / databaseName / params 的形状非法（message **指名哪个字段**）。 */
    DATABASE_CONNECTION_TARGET_INVALID(
            "DATABASE_CONNECTION_TARGET_INVALID", "连接目标参数非法", HttpStatus.BAD_REQUEST),
    /** 新建连接未带凭据（连接必须**同事务**建凭据 —— `03` §三）。 */
    DATABASE_CREDENTIAL_REQUIRED(
            "DATABASE_CREDENTIAL_REQUIRED", "新建连接必须提供数据库凭据", HttpStatus.BAD_REQUEST),
    /** 凭据形状非法，或 {@code username}/{@code password} **只给其一**（半对更新形状上拒绝）。 */
    DATABASE_CREDENTIAL_INVALID(
            "DATABASE_CREDENTIAL_INVALID", "数据库凭据非法（账号与密码需成对提供）",
            HttpStatus.BAD_REQUEST),
    /** {@code serverId} 不属于本租户（经 M10 校验）。 */
    DATABASE_SERVER_NOT_FOUND(
            "DATABASE_SERVER_NOT_FOUND", "服务器不存在", HttpStatus.NOT_FOUND),

    // ── 查询与检查器 ──────────────────────────────────────────
    /**
     * ⚠️ 检查器拒绝（message 带**规则号 R1–R6** 与一句人话）——
     * 本模块最重要的 400：用户输入的是**另一种语言**（SQL），拒绝必须解释原因。
     */
    DATABASE_SQL_NOT_ALLOWED(
            "DATABASE_SQL_NOT_ALLOWED", "该 SQL 不在只读白名单内", HttpStatus.BAD_REQUEST),
    /** SQL 超 64 KB（字节口径 —— 与应用层的 {@code SqlText} 同一把尺）。 */
    DATABASE_SQL_TOO_LARGE(
            "DATABASE_SQL_TOO_LARGE", "SQL 过长（上限 64 KB）", HttpStatus.BAD_REQUEST),

    // ── 目标库的世界状态（502 家族）───────────────────────────
    /** 目标库**拒绝凭据**（执行路径；测试路径走 200 结论信封）。 */
    DATABASE_AUTH_FAILED(
            "DATABASE_AUTH_FAILED", "目标库拒绝该凭据", HttpStatus.BAD_GATEWAY),
    /** 网络不通 / 库不存在 / 建连超时。 */
    DATABASE_CONNECT_FAILED(
            "DATABASE_CONNECT_FAILED", "无法连接到目标库", HttpStatus.BAD_GATEWAY),
    /** 元数据读取失败（库 / schema / 表 / 列四层浏览）。 */
    DATABASE_METADATA_FAILED(
            "DATABASE_METADATA_FAILED", "读取目标库结构失败", HttpStatus.BAD_GATEWAY),
    /** 执行超时（§62 的 timeout）——引导「加条件 / 收窄」。 */
    DATABASE_QUERY_TIMEOUT(
            "DATABASE_QUERY_TIMEOUT", "查询超时（已中止）", HttpStatus.GATEWAY_TIMEOUT),
    /** 目标库执行报错（**目标库原文进 message** —— 它是诊断信息不是秘密）。 */
    DATABASE_QUERY_FAILED(
            "DATABASE_QUERY_FAILED", "目标库执行失败", HttpStatus.BAD_GATEWAY),

    // ── 并发 ─────────────────────────────────────────────────
    /** 乐观锁冲突（照平台 PATCH/version 惯例）。 */
    DATABASE_VERSION_CONFLICT(
            "DATABASE_VERSION_CONFLICT", "连接已被他人修改，请刷新后重试", HttpStatus.CONFLICT);

    private final String code;
    private final String message;
    private final HttpStatus httpStatus;

    DatabaseErrorCode(String code, String message, HttpStatus httpStatus) {
        this.code = code;
        this.message = message;
        this.httpStatus = httpStatus;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }

    @Override
    public HttpStatus httpStatus() {
        return httpStatus;
    }
}
