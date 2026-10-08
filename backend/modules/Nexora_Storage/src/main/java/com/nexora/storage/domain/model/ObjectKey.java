package com.nexora.storage.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.storage.domain.StorageErrorCode;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 对象键（{@code 02-domain-model.md} §4.1）。
 *
 * <p><strong>形状固定</strong>：{@code t{tenantId}/{yyyy}/{MM}/{26 位 ULID}}
 *
 * <pre>
 * t9920001/2026/10/01JQ8Z3K5M7N9P2R4T6V8X0Y2A
 * └───┬───┘└─┬─┘└┬┘└───────────┬────────────┘
 *  租户前缀  年   月         ULID
 * </pre>
 *
 * <p>库层同源：{@code ck_storage_object_key_shape} + {@code ck_storage_object_key_tenant}。
 *
 * <h2>⚠️ 为什么是「固定形状」而不是「宽松的路径样字符串」</h2>
 * <p>M07/M08/M09 现在的 {@code StorageKey} 用的是
 * {@code ^[A-Za-z0-9][A-Za-z0-9/_.-]{0,510}$} —— 它<strong>允许任何路径样字符串</strong>，
 * 而「客户端自选 key」正是靠它成立的。本模块把形状<strong>收紧到只有服务端能生成</strong>
 * （{@code 01-module-design} D2/D3）。
 *
 * <h2>⚠️ 刻意<u>不</u>包含原文件名</h2>
 * <p>文件名会带来三类问题：① 非法字符（中文 / 空格 / {@code ..}）；
 * ② 长度不可控；③ <strong>信息泄露</strong>（{@code 工资表-2026.xlsx} 会出现在键里）。
 * <p><strong>键是存储的事，文件名是展示的事</strong> —— 原名存在消费方的
 * {@code file_name} 列，下载时用 {@code Content-Disposition} 给回去。
 *
 * @param value 对象键
 */
public record ObjectKey(String value) {

    /**
     * 形状正则。
     *
     * <p>⚠️ <strong>必须与 {@code ck_storage_object_key_shape} 逐字一致</strong> ——
     * 库层与领域层是同一规则的两处落点，不一致会让「领域层放过、库层拒绝」
     * 表现为一个<strong>看不懂的 500</strong>。
     *
     * <p>⚠️ ULID 用 Crockford Base32：{@code [0-9A-HJKMNP-TV-Z]} ——
     * <strong>不含 {@code I} / {@code L} / {@code O} / {@code U}</strong>。
     */
    private static final Pattern FORMAT =
            Pattern.compile("^t([1-9][0-9]*)/([0-9]{4})/([0-9]{2})/([0-9A-HJKMNP-TV-Z]{26})$");

    /**
     * 构造并校验形状。
     *
     * @param value 对象键
     * @throws NexoraException 为空或形状非法
     */
    public ObjectKey {
        Objects.requireNonNull(value, "对象键不可为空");
        if (!FORMAT.matcher(value).matches()) {
            throw new NexoraException(
                    StorageErrorCode.STORAGE_KEY_INVALID, "对象键格式非法：" + value);
        }
    }

    /**
     * 键里嵌的租户标识。
     *
     * <p>⚠️ <strong>它是从字符串里<u>读出来</u>的，不是「键属于这个租户」的证明</strong> ——
     * 「前缀与当前租户一致」这件事由 {@code ObjectKeyPolicy.requireMatches} 判定。
     *
     * @return 租户标识
     */
    public long tenantId() {
        Matcher matcher = FORMAT.matcher(value);
        // 构造期已保证匹配，这里不可能失败
        if (!matcher.matches()) {
            throw new IllegalStateException("已通过构造校验的键无法解析：" + value);
        }
        return Long.parseLong(matcher.group(1));
    }

    /**
     * 键里的年份。
     *
     * @return 四位年份
     */
    public int year() {
        Matcher matcher = FORMAT.matcher(value);
        if (!matcher.matches()) {
            throw new IllegalStateException("已通过构造校验的键无法解析：" + value);
        }
        return Integer.parseInt(matcher.group(2));
    }

    /**
     * 键里的月份。
     *
     * @return 两位月份
     */
    public int month() {
        Matcher matcher = FORMAT.matcher(value);
        if (!matcher.matches()) {
            throw new IllegalStateException("已通过构造校验的键无法解析：" + value);
        }
        return Integer.parseInt(matcher.group(3));
    }

    @Override
    public String toString() {
        return value;
    }
}
