package com.nexora.system.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.system.domain.SystemErrorCode;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 主题编码值对象（小写短横线，如 {@code default}、{@code brand-dark}）。
 *
 * <p>编码由客户端在路径上给出（{@code PUT /themes/{themeCode}}），因此格式必须在
 * 值对象里收紧：否则任意字符串都会成为一次「查主题」的输入。
 *
 * <p>格式非法时抛 {@link SystemErrorCode#THEME_NOT_FOUND} 而不是新造一个
 * 「编码格式非法」错误码：格式非法的编码不可能对应任何已存在的主题，
 * 对外语义就是「该主题不存在」（404），与契约 §1.3 的错误码清单保持一致。
 *
 * @param value 编码
 */
public record ThemeCode(String value) {

    private static final Pattern PATTERN = Pattern.compile("^[a-z][a-z0-9-]{1,63}$");

    public ThemeCode {
        Objects.requireNonNull(value, "主题编码不能为空");
        String normalized = value.trim();
        if (!PATTERN.matcher(normalized).matches()) {
            throw new NexoraException(
                    SystemErrorCode.THEME_NOT_FOUND,
                    "主题编码必须小写字母开头、由小写字母数字与 - 组成，长度 2–64，实际：" + normalized);
        }
        value = normalized;
    }

    /**
     * 构造主题编码。
     *
     * @param value 编码
     * @return 编码值对象
     */
    public static ThemeCode of(String value) {
        return new ThemeCode(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
