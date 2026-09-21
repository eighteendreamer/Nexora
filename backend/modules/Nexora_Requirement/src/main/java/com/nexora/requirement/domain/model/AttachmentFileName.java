package com.nexora.requirement.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;

/**
 * 附件文件名。
 *
 * <p>约束：去首尾空白后非空、长度 ≤ 256、<strong>不含路径分隔符与 {@code ..}</strong>。
 * 库层有两条 CHECK 兜底（{@code ck_requirement_attachment_name_no_path} /
 * {@code _name_not_blank}）。
 *
 * <p><strong>为什么文件名也要防路径穿越</strong>：{@code file_name} 是
 * <strong>用户提供的</strong>（可能恶意）。若它被拼进对象存储的键或本地路径，
 * {@code ../../etc/passwd} 这类值会造成越界写。即使当前实现只把文件名当展示文本，
 * 「把恶意值挡在类型之外」比「记得在每个使用点转义」可靠。
 *
 * <p>与 {@link StorageKey} 的区别：本值是<strong>用户提供</strong>的，
 * {@code storage_key} 是<strong>后端生成</strong>的。两者都要拒绝 {@code ..}，
 * 但理由不同——前者防恶意输入，后者防「生成逻辑被改坏」。
 *
 * <p><strong>为什么用平台通用 400 而不是本模块错误码</strong>：{@code 04-api-contract.md}
 * §2.2 的清单里没有「文件名非法」这一项，借用 {@code REQUIREMENT_ATTACHMENT_NOT_FOUND}
 * 会把「文件名不合法」提示成「附件不存在」。M06 对「描述超长 / 起止日期颠倒」采用了
 * 同样的处理（用 {@code ErrorCode.BAD_REQUEST}，见 M06 的 {@code Project} 构造器）。
 *
 * @param value 去首尾空白后的文件名
 */
public record AttachmentFileName(String value) {

    /** 文件名最大长度，与库层 {@code requirement_attachment.file_name varchar(256)} 一致。 */
    public static final int MAX_LENGTH = 256;

    /**
     * 构造文件名并校验。
     *
     * @param value 原始文件名
     * @throws NexoraException 去空白后为空、超长、含路径分隔符或 {@code ..}
     */
    public AttachmentFileName {
        String trimmed = value == null ? null : value.trim();
        if (trimmed == null || trimmed.isEmpty()) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "附件文件名不能为空");
        }
        if (trimmed.length() > MAX_LENGTH) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "附件文件名长度不能超过 " + MAX_LENGTH + "，实际：" + trimmed.length());
        }
        if (trimmed.indexOf('/') >= 0 || trimmed.indexOf('\\') >= 0 || trimmed.contains("..")) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "附件文件名不允许包含路径分隔符或 ..：" + trimmed);
        }
        value = trimmed;
    }
}
