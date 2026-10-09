package com.nexora.storage.domain;

import com.nexora.core.common.exception.NexoraError;
import org.springframework.http.HttpStatus;

/**
 * Nexora_Storage 的错误码（{@code 04-api-contract.md} §四）。
 *
 * <p>实现 {@link NexoraError} 而不是往 Core 的 {@code ErrorCode} 里堆 ——
 * 后者是<strong>平台级通用错误码</strong>，24 个模块的错误码堆进去会让 Core
 * 变成一个巨大的枚举垃圾桶（AGENTS.md：不把 Common 变成业务垃圾桶）。
 *
 * <p><strong>HTTP 状态的选取原则</strong>：
 * <ul>
 *   <li>{@code 400} —— 请求本身不合法（值对象校验失败、key 不是我们签发的）；</li>
 *   <li>{@code 404} —— 不存在<strong>或不属于本租户</strong>（⚠️ <strong>刻意不区分</strong>）；</li>
 *   <li>{@code 409} —— 状态冲突（状态机不允许的转换 / 乐观锁）；</li>
 *   <li>{@code 503} —— <strong>对象存储不可达</strong>。</li>
 * </ul>
 *
 * <p>⚠️ <strong>{@code 503} 是本模块独有的</strong>：M01–M09 的错误都在
 * 「平台自己」的范围内，而本模块有一整类错误来自<strong>外部系统</strong>
 * （对象存储）。用 {@code 500} 会让「平台出问题了」与「存储挂了」混在一起，
 * 而两者的处置完全不同 —— 且本模块的纪律是「<strong>读可降级、写必须失败</strong>」
 * （{@code 01-module-design} D9），写失败时要给出一个<strong>可重试</strong>的信号。
 *
 * <p>⚠️ <strong>不定义 {@code STORAGE_CONFIRMATION_REQUIRED}</strong>：
 * 平台已有同义的 {@code CONFIRMATION_REQUIRED}（{@code CommandSupport.requireConfirmed}
 * 抛的就是它），<strong>复用</strong>而不是新造（{@code MEMORY.md} 4.7）。
 */
public enum StorageErrorCode implements NexoraError {

    // ── 对象 ──────────────────────────────────────────────────
    /** 对象不存在（**或不属于本租户**）。 */
    STORAGE_OBJECT_NOT_FOUND("STORAGE_OBJECT_NOT_FOUND", "对象不存在", HttpStatus.NOT_FOUND),
    /** 对象已删除（终态）。 */
    STORAGE_OBJECT_DELETED("STORAGE_OBJECT_DELETED", "对象已删除", HttpStatus.CONFLICT),
    /** 当前状态不允许该操作（期望 PENDING）。 */
    STORAGE_OBJECT_NOT_PENDING("STORAGE_OBJECT_NOT_PENDING", "对象不在「已签发未核实」状态", HttpStatus.CONFLICT),

    /**
     * 该对象不是分片上传（没有 {@code uploadId}）。
     *
     * <p>⚠️ <strong>不能复用 {@link #STORAGE_OBJECT_NOT_PENDING}</strong>：
     * 一个单次 PUT 的对象**也是** {@code PENDING}，但它**没有分片会话** ——
     * 复用会让「状态不对」与「不是分片」两件事用同一个码，
     * 而调用方要做的处置完全不同（前者等状态，后者改用单次上传）。
     */
    STORAGE_OBJECT_NOT_MULTIPART("STORAGE_OBJECT_NOT_MULTIPART", "该对象不是分片上传", HttpStatus.CONFLICT),
    /** 当前状态不允许该操作（期望 READY）。 */
    STORAGE_OBJECT_NOT_READY("STORAGE_OBJECT_NOT_READY", "对象尚未核实通过", HttpStatus.CONFLICT),
    /** 乐观锁冲突。 */
    STORAGE_VERSION_CONFLICT("STORAGE_VERSION_CONFLICT", "对象已被他人修改，请刷新后重试", HttpStatus.CONFLICT),

    // ── 键（**本模块的安全地基**）──────────────────────────────
    /** 键形状非法。 */
    STORAGE_KEY_INVALID("STORAGE_KEY_INVALID", "对象键格式非法", HttpStatus.BAD_REQUEST),
    /** 键的租户前缀与当前租户不符。 */
    STORAGE_KEY_TENANT_MISMATCH("STORAGE_KEY_TENANT_MISMATCH", "对象键与租户不匹配", HttpStatus.BAD_REQUEST),
    /**
     * 键不是本模块签发的。
     *
     * <p>⚠️ 它是「把<strong>认可权</strong>也收回来」的那一半
     * （{@code 01-module-design} D3）：只挡住「客户端自选 key」是不够的，
     * 还要挡住「自选<strong>别人签发的</strong> key」。
     */
    STORAGE_KEY_NOT_ISSUED("STORAGE_KEY_NOT_ISSUED", "对象键不是本平台签发的", HttpStatus.BAD_REQUEST),

    // ── 参数 ──────────────────────────────────────────────────
    /** 预分配缺 `declaredSize`。 */
    STORAGE_DECLARED_SIZE_REQUIRED(
            "STORAGE_DECLARED_SIZE_REQUIRED", "预分配必须提供申报大小", HttpStatus.BAD_REQUEST),
    /** 大小超出范围。 */
    STORAGE_SIZE_OUT_OF_RANGE("STORAGE_SIZE_OUT_OF_RANGE", "对象大小超出允许范围", HttpStatus.BAD_REQUEST),
    /** MIME 类型过长。 */
    STORAGE_CONTENT_TYPE_TOO_LONG(
            "STORAGE_CONTENT_TYPE_TOO_LONG", "MIME 类型不能超过 255 个字符", HttpStatus.BAD_REQUEST),
    /** ETag 格式非法。 */
    STORAGE_ETAG_INVALID("STORAGE_ETAG_INVALID", "ETag 格式非法", HttpStatus.BAD_REQUEST),
    /** 建议文件名非法。 */
    STORAGE_DOWNLOAD_NAME_INVALID(
            "STORAGE_DOWNLOAD_NAME_INVALID", "建议文件名含非法字符", HttpStatus.BAD_REQUEST),

    // ── 外部系统 ──────────────────────────────────────────────
    /** 对象存储不可达。 */
    STORAGE_UNAVAILABLE("STORAGE_UNAVAILABLE", "对象存储暂时不可用，请稍后重试", HttpStatus.SERVICE_UNAVAILABLE),
    /** 核实失败：存储里没有字节。 */
    STORAGE_OBJECT_ABSENT("STORAGE_OBJECT_ABSENT", "对象存储中没有找到该对象的字节", HttpStatus.BAD_REQUEST);

    private final String code;
    private final String message;
    private final HttpStatus httpStatus;

    StorageErrorCode(String code, String message, HttpStatus httpStatus) {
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
