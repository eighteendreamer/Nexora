package com.nexora.task.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 对象存储键（<strong>不是 URL</strong>，照抄 M07 的 {@code StorageKey}）。
 *
 * <p>约束：{@code ^[A-Za-z0-9][A-Za-z0-9/_.-]{0,510}$}，且<strong>不含 {@code ..} 段</strong>。
 * 库层有两条 CHECK 兜底（{@code ck_task_attachment_key_format} /
 * {@code _key_no_dotdot}）——拆两条是因为 PostgreSQL 的正则不支持 lookahead，
 * 无法在一条里表达「不含 {@code ..}」。
 *
 * <table border="1">
 *   <caption>字符集的两个取舍</caption>
 *   <tr><th>项</th><th>说明</th></tr>
 *   <tr><td>为什么禁止 {@code :}</td>
 *       <td>含 {@code :} 的字符串可能是 {@code https://...}（带签名）或
 *           {@code file://...}（本地路径）。前者是<strong>凭据持久化</strong>（§57），
 *           后者是<strong>路径穿越</strong></td></tr>
 *   <tr><td>为什么允许 {@code /}</td>
 *       <td>对象存储的键通常是分层路径（{@code tenant/12/task/45/uuid.pdf}）</td></tr>
 * </table>
 *
 * <p><strong>与 M06 的 {@code project_doc_link.url} 方向相反</strong>：
 * M06 用 CHECK <strong>要求</strong>它是 {@code https://} URL；M08 用字符集
 * <strong>禁止</strong>它是 URL。因为 M06 的链接<strong>是</strong>用户提供的
 * 可点击 URL，M08 的键<strong>是</strong>对象存储的内部标识（要拼接后使用）。
 * 「约束要跟着语义走，不能照抄」。
 *
 * @param value 对象键
 */
public record StorageKey(String value) {

    /**
     * 键最大长度，与库层 {@code ck_task_attachment_key_length}（{@code <= 511}）一致。
     *
     * <p><strong>不是 {@code varchar(512)} 的 512</strong>：库层另有
     * {@code length(storage_key) <= 511} 的 CHECK，值对象必须与它对齐——
     * 否则会出现「值对象放行、数据库拒绝」的不一致（与 {@code V404} 放宽
     * {@code ConfigKey} 时同一个理由）。
     */
    public static final int MAX_LENGTH = 511;

    /**
     * 字符集与首字符约束。
     *
     * <p><strong>用 {@code *} 而不是 {@code {0,510}}</strong>：长度上界由
     * {@link #MAX_LENGTH} 显式判断，不写进正则。理由是<strong>库层做不到</strong>——
     * PostgreSQL 正则引擎的重复次数上限是 255（源码 {@code RE_DUP_MAX}），
     * {@code {0,510}} 会让建表成功但<strong>每次写入都失败</strong>
     * （{@code invalid repetition count(s)}，见 {@code V801} 的注释）。
     * 值对象与库层因此都用「字符集 + 长度」两段表达，保持逐字一致。
     */
    private static final Pattern FORMAT = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9/_.-]*$");

    /**
     * 构造对象键并校验。
     *
     * @param value 对象键
     * @throws NexoraException 为空、格式非法、超长或含 {@code ..} 段
     */
    public StorageKey {
        Objects.requireNonNull(value, "对象存储键不可为空");
        if (value.length() > MAX_LENGTH || !FORMAT.matcher(value).matches()) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "对象存储键格式非法（不允许是 URL）：" + value);
        }
        if (value.contains("..")) {
            // 正则允许 '.' 出现，因此 a/../b 能通过字符集校验，必须单独拒绝
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "对象存储键不允许包含 .. 段：" + value);
        }
    }
}
