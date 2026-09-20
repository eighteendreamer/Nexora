package com.nexora.project.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.regex.Pattern;

/**
 * 标签编码。
 *
 * <p>格式 {@code ^[a-z][a-z0-9_-]{1,63}$}：小写字母开头、2–64 位。
 *
 * <p><strong>为什么与 {@link ProjectCode} 的大小写规则相反</strong>：项目编码面向外部系统
 * （分支名、CI 变量），必须大写；标签编码面向 URL 查询参数与前端本地键，
 * 必须小写（避免 {@code ?label=High} 与 {@code ?label=high} 被当成两个标签）。
 * <strong>两者都是「归一到一个唯一形态」，只是选择的形态不同</strong>——
 * 真正的错误是「不归一」而不是「选了哪个形态」。
 *
 * <p>唯一性范围是<strong>项目内</strong>（{@code uk_project_label (tenant_id, project_id, code)}），
 * 不同项目可以各有一个 {@code high-priority}（决策 D29：标签项目内私有）。
 *
 * @param value 标签编码
 */
public record LabelCode(String value) {

    /** 编码格式：小写字母开头，后跟 1–63 位小写字母 / 数字 / 下划线 / 连字符。 */
    private static final Pattern FORMAT = Pattern.compile("^[a-z][a-z0-9_-]{1,63}$");

    /**
     * 构造标签编码并校验。
     *
     * <p><strong>为什么用平台通用码 {@code BAD_REQUEST} 而不是本模块错误码</strong>：
     * {@code 04-api-contract.md} §1.3 的错误码清单里只有
     * {@code PROJECT_LABEL_CODE_DUPLICATE}（409，表示「编码重复」）与
     * {@code PROJECT_LABEL_COLOR_INVALID}（400，表示「颜色格式非法」），
     * <strong>没有</strong>「标签编码格式非法」这一项。用「重复」码表达「格式非法」
     * 会让前端把格式错误提示成「编码已被占用」——那是错误的引导。
     * 这里选择平台通用的 400，而不是自行新增一个契约上不存在的业务码
     * （新增错误码属于契约变更，应由评审决定）。
     *
     * @param value 标签编码
     * @throws NexoraException 不匹配 {@code ^[a-z][a-z0-9_-]{1,63}$}
     */
    public LabelCode {
        if (value == null || !FORMAT.matcher(value).matches()) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "标签编码须匹配 " + FORMAT.pattern() + "，实际：" + value);
        }
    }
}
