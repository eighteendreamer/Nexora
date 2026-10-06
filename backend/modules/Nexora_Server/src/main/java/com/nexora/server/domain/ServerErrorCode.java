package com.nexora.server.domain;

import com.nexora.core.common.exception.NexoraError;
import org.springframework.http.HttpStatus;

/**
 * Nexora_Server 的错误码（{@code 04-api-contract.md} §三）。
 *
 * <p>实现 {@link NexoraError} 而不是往 Core 的 {@code ErrorCode} 里堆 ——
 * 后者是<strong>平台级通用错误码</strong>，
 * 24 个模块的错误码堆进去会让 Core 变成一个巨大的枚举垃圾桶
 * （AGENTS.md：不把 Common 变成业务垃圾桶）。
 *
 * <p><strong>HTTP 状态的选取原则</strong>：
 * <ul>
 *   <li>{@code 400} —— 请求本身不合法（值对象的校验失败）；</li>
 *   <li>{@code 401} —— 票据无效（终端的一次性票据）；</li>
 *   <li>{@code 403} —— 有权限点但业务上拒绝（危险命令被拦）；</li>
 *   <li>{@code 404} —— 资源不存在；</li>
 *   <li>{@code 409} —— 状态冲突（重名 / 有引用 / 乐观锁 / <strong>主机密钥变更</strong>）；</li>
 *   <li>{@code 428} —— 需要二次确认（与 M08 / M09 一致，<strong>不新造状态码</strong>）；</li>
 *   <li>{@code 502} —— <strong>被管服务器</strong>的问题（不可达 / 认证失败 / 输出超限）；</li>
 *   <li>{@code 504} —— 命令超时。</li>
 * </ul>
 *
 * <p>⚠️ <strong>{@code 502} 是本模块独有的</strong>：M01–M09 的错误都在
 * 「平台自己」的范围内，而 M10 有一整类错误来自<strong>外部系统</strong>
 * （被管的服务器）。用 {@code 500} 会让「平台出问题了」与
 * 「那台机器有问题」混在一起，而两者的处置完全不同。
 */
public enum ServerErrorCode implements NexoraError {

    // ── 服务器 ────────────────────────────────────────────────
    /** 服务器不存在。 */
    SERVER_NOT_FOUND("SERVER_NOT_FOUND", "服务器不存在", HttpStatus.NOT_FOUND),
    /** 服务器名称为空。 */
    SERVER_NAME_REQUIRED("SERVER_NAME_REQUIRED", "服务器名称不能为空", HttpStatus.BAD_REQUEST),
    /** 服务器名称过长。 */
    SERVER_NAME_TOO_LONG("SERVER_NAME_TOO_LONG", "服务器名称不能超过 128 个字符", HttpStatus.BAD_REQUEST),
    /** 服务器名称重复。 */
    SERVER_NAME_DUPLICATED("SERVER_NAME_DUPLICATED", "同租户下已存在同名服务器", HttpStatus.CONFLICT),
    /** 服务器地址非法。 */
    SERVER_HOST_INVALID("SERVER_HOST_INVALID", "服务器地址不是合法的 IPv4 / IPv6 / 域名", HttpStatus.BAD_REQUEST),
    /** SSH 用户名非法。 */
    SERVER_SSH_USER_INVALID("SERVER_SSH_USER_INVALID", "SSH 用户名不合法（不得以 - 开头）", HttpStatus.BAD_REQUEST),
    /** SSH 端口非法。 */
    SERVER_PORT_INVALID("SERVER_PORT_INVALID", "SSH 端口必须在 1–65535 之间", HttpStatus.BAD_REQUEST),
    /** 服务器已被删除。 */
    SERVER_ALREADY_DELETED("SERVER_ALREADY_DELETED", "服务器已被删除", HttpStatus.CONFLICT),
    /** 乐观锁冲突。 */
    SERVER_VERSION_CONFLICT("SERVER_VERSION_CONFLICT", "服务器已被他人修改，请刷新后重试", HttpStatus.CONFLICT),
    /** 需要二次确认。 */

    // ── 分组 / 标签 ───────────────────────────────────────────
    /** 分组不存在。 */
    SERVER_GROUP_NOT_FOUND("SERVER_GROUP_NOT_FOUND", "服务器分组不存在", HttpStatus.BAD_REQUEST),
    /** 分组名称重复。 */
    SERVER_GROUP_NAME_DUPLICATED("SERVER_GROUP_NAME_DUPLICATED", "同租户下已存在同名分组", HttpStatus.CONFLICT),
    /** 分组内仍有服务器。 */
    SERVER_GROUP_NOT_EMPTY("SERVER_GROUP_NOT_EMPTY", "分组内仍有服务器，无法删除", HttpStatus.CONFLICT),
    /** 标签不存在。 */
    SERVER_TAG_NOT_FOUND("SERVER_TAG_NOT_FOUND", "服务器标签不存在", HttpStatus.BAD_REQUEST),
    /** 标签名称重复。 */
    SERVER_TAG_NAME_DUPLICATED("SERVER_TAG_NAME_DUPLICATED", "同租户下已存在同名标签", HttpStatus.CONFLICT),
    /** 标签颜色格式非法。 */
    SERVER_TAG_COLOR_INVALID("SERVER_TAG_COLOR_INVALID", "标签颜色必须是 #RGB 或 #RRGGBB", HttpStatus.BAD_REQUEST),

    // ── 凭据 ──────────────────────────────────────────────────
    /** 凭据不存在。 */
    SERVER_CREDENTIAL_NOT_FOUND("SERVER_CREDENTIAL_NOT_FOUND", "凭据不存在", HttpStatus.BAD_REQUEST),
    /** 凭据名称重复。 */
    SERVER_CREDENTIAL_NAME_DUPLICATED("SERVER_CREDENTIAL_NAME_DUPLICATED", "同租户下已存在同名凭据", HttpStatus.CONFLICT),
    /** 凭据仍被引用（退役时）。 */
    SERVER_CREDENTIAL_IN_USE("SERVER_CREDENTIAL_IN_USE", "凭据仍被服务器引用，无法退役", HttpStatus.CONFLICT),
    /** 凭据已退役。 */
    SERVER_CREDENTIAL_RETIRED("SERVER_CREDENTIAL_RETIRED", "凭据已退役，不能再用于连接", HttpStatus.CONFLICT),
    /** 凭据内容非法。 */
    SERVER_CREDENTIAL_INVALID("SERVER_CREDENTIAL_INVALID", "凭据内容格式不合法", HttpStatus.BAD_REQUEST),
    /** 凭据加解密失败（**数据损坏**，不是业务拒绝）。 */
    SERVER_CREDENTIAL_DECRYPT_FAILED("SERVER_CREDENTIAL_DECRYPT_FAILED", "凭据解密失败", HttpStatus.INTERNAL_SERVER_ERROR),

    // ── 连接与执行（**502 家族：问题在被管服务器**）─────────────
    /** 服务器不可达。 */
    SERVER_UNREACHABLE("SERVER_UNREACHABLE", "服务器不可达", HttpStatus.BAD_GATEWAY),
    /** SSH 认证失败。 */
    SERVER_AUTH_FAILED("SERVER_AUTH_FAILED", "SSH 认证失败", HttpStatus.BAD_GATEWAY),
    /** 主机密钥变更（**安全事件**）。 */
    SERVER_HOST_KEY_CHANGED("SERVER_HOST_KEY_CHANGED", "服务器主机密钥已变更，连接被拒绝", HttpStatus.CONFLICT),
    /** 严格模式下未见过的主机。 */
    SERVER_HOST_KEY_UNKNOWN("SERVER_HOST_KEY_UNKNOWN", "未知的主机密钥（严格模式）", HttpStatus.CONFLICT),
    /** 危险命令被拦截。 */
    SERVER_COMMAND_DENIED("SERVER_COMMAND_DENIED", "命令命中危险规则，已拒绝执行", HttpStatus.FORBIDDEN),
    /** 命令超时。 */
    SERVER_COMMAND_TIMEOUT("SERVER_COMMAND_TIMEOUT", "命令执行超时", HttpStatus.GATEWAY_TIMEOUT),
    /** 命令输出超出上限。 */
    SERVER_COMMAND_OUTPUT_TOO_LARGE("SERVER_COMMAND_OUTPUT_TOO_LARGE", "命令输出超出上限，已截断", HttpStatus.BAD_GATEWAY),
    /** 命令文本非法。 */
    SERVER_COMMAND_INVALID("SERVER_COMMAND_INVALID", "命令文本不合法", HttpStatus.BAD_REQUEST),

    // ── 文件 ──────────────────────────────────────────────────
    /** 文件路径非法。 */
    SERVER_FILE_PATH_INVALID("SERVER_FILE_PATH_INVALID", "文件路径不合法", HttpStatus.BAD_REQUEST),
    /** 文件不存在。 */
    SERVER_FILE_NOT_FOUND("SERVER_FILE_NOT_FOUND", "文件不存在", HttpStatus.NOT_FOUND),
    /** 目标目录不在白名单。 */
    SERVER_FILE_PATH_FORBIDDEN("SERVER_FILE_PATH_FORBIDDEN", "目标目录不在允许上传的范围内", HttpStatus.FORBIDDEN),

    // ── 终端 ──────────────────────────────────────────────────
    /** 终端票据无效。 */
    SERVER_TERMINAL_TICKET_INVALID("SERVER_TERMINAL_TICKET_INVALID", "终端票据无效、已过期或已使用", HttpStatus.UNAUTHORIZED);

    /** 业务码。 */
    private final String code;

    /** 默认文案。 */
    private final String message;

    /** HTTP 状态。 */
    private final HttpStatus httpStatus;

    /**
     * 构造。
     *
     * @param code       业务码
     * @param message    默认文案
     * @param httpStatus HTTP 状态
     */
    ServerErrorCode(String code, String message, HttpStatus httpStatus) {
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
