package com.nexora.project.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.project.domain.ProjectErrorCode;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 标签颜色。
 *
 * <p>只接受十六进制形态 {@code #RRGGBB}（大小写均可，归一为大写）。
 *
 * <p><strong>为什么「预定义色名」在值对象这一层被拒绝</strong>：库层约束
 * {@code ck_project_label_color_format} 只允许 {@code ^#[0-9A-Fa-f]{6}$}
 * （{@code 03-database-design.md} §5.1）。若值对象接受 {@code red} 而库层拒绝，
 * 错误会以「违反数据库约束」的形式在**事务提交时**出现——那时调用方已经拿不到
 * 「是哪个字段错了」的上下文。因此这里与库层保持**同一口径**：
 * 色名必须在进入本模块之前（前端选色器 / 应用层）就归一为十六进制。
 *
 * <p>这类「值对象与库层约束必须同口径」是刻意的：两层校验只有在**判据相同**时
 * 才是互补的，判据不同就变成「一层能过、一层不能过」的随机故障。
 *
 * @param value 归一为大写的十六进制颜色，形如 {@code #1F6FEB}
 */
public record LabelColor(String value) {

    /** 颜色格式：{@code #} + 6 位十六进制。 */
    private static final Pattern FORMAT = Pattern.compile("^#[0-9A-Fa-f]{6}$");

    /**
     * 构造颜色并校验。
     *
     * @param value 颜色文本（大小写均可，会被归一为大写）
     * @throws NexoraException 不匹配 {@code ^#[0-9A-Fa-f]{6}$}
     */
    public LabelColor {
        if (value == null || !FORMAT.matcher(value).matches()) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_LABEL_COLOR_INVALID,
                    "标签颜色须匹配 " + FORMAT.pattern() + "，实际：" + value);
        }
        value = value.toUpperCase(Locale.ROOT);
    }
}
