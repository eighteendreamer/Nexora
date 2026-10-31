package com.nexora.notification.domain;

import com.nexora.core.common.exception.NexoraError;
import org.springframework.http.HttpStatus;

/**
 * Nexora_Notification 的错误码（{@code 04-api-contract.md} §四）。
 *
 * <p>实现 {@link NexoraError} 而不是往 Core 的 {@code ErrorCode} 里堆 ——
 * 后者是<strong>平台级通用错误码</strong>，24 个模块的错误码堆进去会让 Core
 * 变成一个巨大的枚举垃圾桶（AGENTS.md：不把 Common 变成业务垃圾桶）。
 *
 * <p><strong>HTTP 状态的选取原则</strong>：
 * <ul>
 *   <li>{@code 400} —— 请求本身不合法（值对象校验失败、渠道不在四个之内）；</li>
 *   <li>{@code 404} —— 不存在<strong>或不属于本租户/本人</strong>（⚠️ <strong>刻意不区分</strong>）；</li>
 *   <li>{@code 409} —— 状态冲突（状态机不允许的转换 / 乐观锁 / 依赖的配置缺失）；</li>
 * </ul>
 *
 * <p>⚠️ <strong>不定义 {@code NOTIFICATION_CONFIRMATION_REQUIRED}</strong>：
 * 平台已有同义的 {@code CONFIRMATION_REQUIRED}（{@code CommandSupport.requireConfirmed}
 * 抛的就是它），<strong>复用</strong>而不是新造（{@code MEMORY.md} 4.7）。
 *
 * <p>⚠️ <strong>2026-10-09 补了 5 个码</strong>（实现领域层时发现契约漏了它们）：
 * {@link #NOTIFICATION_STATUS_INVALID} / {@link #NOTIFICATION_DELIVERY_STATUS_INVALID} /
 * {@link #NOTIFICATION_TEMPLATE_CODE_INVALID} / {@link #NOTIFICATION_CATEGORY_INVALID} /
 * {@link #NOTIFICATION_CONTENT_INVALID}。已回写 {@code 04-api-contract} §四
 * （{@code MEMORY.md} 4.6：回写要改正文）。⚠️ <strong>它们都是「请求形状」类</strong>，
 * 因此除状态机两条是 {@code 409} 外，其余都是 {@code 400}。
 */
public enum NotificationErrorCode implements NexoraError {

    // ── 通知 ──────────────────────────────────────────────────
    /**
     * 通知不存在（<strong>或不属于本人</strong>）。
     *
     * <p>⚠️ <strong>刻意不区分</strong>「不存在」与「是别人的」——
     * 区分会外泄「这条通知存在」（{@code 04-api-contract} §四）。
     */
    NOTIFICATION_NOT_FOUND("NOTIFICATION_NOT_FOUND", "通知不存在", HttpStatus.NOT_FOUND),
    /** 通知状态流转非法（{@code 02-domain-model} §3.3）。 */
    NOTIFICATION_STATUS_INVALID(
            "NOTIFICATION_STATUS_INVALID", "通知状态不允许该流转", HttpStatus.CONFLICT),
    /** 投递状态流转非法（{@code 02-domain-model} §3.3 的 10 条非法边）。 */
    NOTIFICATION_DELIVERY_STATUS_INVALID(
            "NOTIFICATION_DELIVERY_STATUS_INVALID", "投递状态不允许该流转", HttpStatus.CONFLICT),
    /** 乐观锁冲突。 */
    NOTIFICATION_VERSION_CONFLICT(
            "NOTIFICATION_VERSION_CONFLICT", "记录已被他人修改，请刷新后重试", HttpStatus.CONFLICT),

    // ── 内容 ──────────────────────────────────────────────────
    /** 标题或正文为空。 */
    NOTIFICATION_CONTENT_INVALID(
            "NOTIFICATION_CONTENT_INVALID", "标题与正文不可为空", HttpStatus.BAD_REQUEST),
    /** 渲染后的正文超过 4000 字符。 */
    NOTIFICATION_BODY_TOO_LONG(
            "NOTIFICATION_BODY_TOO_LONG", "通知正文不能超过 4000 个字符", HttpStatus.BAD_REQUEST),
    /**
     * 变量缺失，<strong>且渲染后仍残留 {@code ${</strong>。
     *
     * <p>⚠️ 渲染器<strong>不报错</strong>（保留未声明的占位符，{@code 01} D104），
     * 而<strong>聚合必须拦住</strong>它 —— 否则用户会收到「尊敬的 ${name}」。
     */
    NOTIFICATION_VARIABLE_MISSING(
            "NOTIFICATION_VARIABLE_MISSING", "模板变量缺失，渲染后仍有未替换的占位符", HttpStatus.BAD_REQUEST),

    // ── 模板 ──────────────────────────────────────────────────
    /** 模板不存在（或不属于本租户）。 */
    NOTIFICATION_TEMPLATE_NOT_FOUND(
            "NOTIFICATION_TEMPLATE_NOT_FOUND", "模板不存在", HttpStatus.NOT_FOUND),
    /** 模板码格式非法。 */
    NOTIFICATION_TEMPLATE_CODE_INVALID(
            "NOTIFICATION_TEMPLATE_CODE_INVALID", "模板码格式非法", HttpStatus.BAD_REQUEST),
    /** 模板码在租户内重复。 */
    NOTIFICATION_TEMPLATE_CODE_DUPLICATE(
            "NOTIFICATION_TEMPLATE_CODE_DUPLICATE", "模板码已存在", HttpStatus.CONFLICT),
    /** 模板已停用（不能用于发送）。 */
    NOTIFICATION_TEMPLATE_DISABLED(
            "NOTIFICATION_TEMPLATE_DISABLED", "模板已停用，不能用于发送", HttpStatus.CONFLICT),

    // ── 渠道与偏好 ────────────────────────────────────────────
    /** 渠道不在四个之内。 */
    NOTIFICATION_CHANNEL_UNSUPPORTED(
            "NOTIFICATION_CHANNEL_UNSUPPORTED", "不支持的通知渠道", HttpStatus.BAD_REQUEST),
    /** 偏好分类格式非法。 */
    NOTIFICATION_CATEGORY_INVALID(
            "NOTIFICATION_CATEGORY_INVALID", "偏好分类格式非法", HttpStatus.BAD_REQUEST),

    // ── Provider ──────────────────────────────────────────────
    /**
     * Provider 不存在（<strong>或不属于本租户</strong>）。
     *
     * <p>⚠️ <strong>2026-10-09 补</strong>：初稿的清单里没有它，而实现端点 14（更新 Provider）时
     * 必须区分「不存在」（404）与「渠道不支持」（400）—— 复用后者会让调用方
     * 拿着一个<strong>错误的码</strong>去排查。
     */
    NOTIFICATION_PROVIDER_NOT_FOUND(
            "NOTIFICATION_PROVIDER_NOT_FOUND", "Provider 不存在", HttpStatus.NOT_FOUND),
    /** 该渠道没有启用的 Provider。 */
    NOTIFICATION_PROVIDER_NOT_CONFIGURED(
            "NOTIFICATION_PROVIDER_NOT_CONFIGURED", "该渠道尚未配置可用的 Provider", HttpStatus.CONFLICT),
    /**
     * 请求体里出现了凭据字段。
     *
     * <p>⚠️ 凭据<strong>只能</strong>放在请求体的 {@code secret} 字段
     * （2026-10-31 O-49：加密存 {@code encrypted_secret}），
     * <strong>不能</strong>混进 {@code config} —— {@code config} 会原样回显给读接口，
     * 放进去等于把口令发给所有能看配置的人。
     */
    NOTIFICATION_PROVIDER_CREDENTIAL_REJECTED(
            "NOTIFICATION_PROVIDER_CREDENTIAL_REJECTED",
            "凭据请放在 secret 字段，config 里不能出现凭据",
            HttpStatus.BAD_REQUEST),

    // ── Webhook（**本模块最重的安全面**）──────────────────────
    /** 不是 {@code https://} / 带用户名密码 / 超长。 */
    NOTIFICATION_WEBHOOK_URL_INVALID(
            "NOTIFICATION_WEBHOOK_URL_INVALID", "Webhook 地址非法（必须为 https 且不含凭据）",
            HttpStatus.BAD_REQUEST),
    /**
     * 解析后的 IP 落在<strong>私网 / 回环 / 链路本地</strong>段。
     *
     * <p>⚠️ 这是 {@code 01-module-design} D105 的<strong>第 2 道闸</strong>，
     * 防的是 SSRF —— 尤其是 {@code 169.254.169.254}（云元数据端点）。
     * ⚠️ 校验的是<strong>解析后的 IP</strong>，不是主机名 —— 那一步同时防 DNS rebinding。
     */
    NOTIFICATION_WEBHOOK_TARGET_BLOCKED(
            "NOTIFICATION_WEBHOOK_TARGET_BLOCKED",
            "Webhook 目标解析到内网地址，已拒绝",
            HttpStatus.BAD_REQUEST);

    private final String code;
    private final String message;
    private final HttpStatus httpStatus;

    NotificationErrorCode(String code, String message, HttpStatus httpStatus) {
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
