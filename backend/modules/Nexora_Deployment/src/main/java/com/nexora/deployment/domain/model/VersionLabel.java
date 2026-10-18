package com.nexora.deployment.domain.model;

import com.nexora.deployment.domain.DeployErrorCode;
import java.util.regex.Pattern;

/**
 * 版本号标签（值对象，{@code 02-domain-model.md} §六）。
 *
 * <p>规则：`^[A-Za-z0-9._+-]{1,64}$` —— 与库层
 * {@code ck_deploy_release_version_label} 逐字相同。
 *
 * <h2>⚠️ 为什么限这么死</h2>
 * <p>它会以 `NX_RELEASE_VERSION` 注入到目标机的 shell 里（{@code 04} §3.5）。
 * 允许空格 / 引号 / `;` / `$` 等字符，就等于允许「用版本号写命令」——
 * 虽然注入点已经做了 POSIX 转义（{@code CommandScript.quote}），
 * 但<strong>形状约束是第二道防线</strong>：转义正确性可以靠测试证明，
 * 而「版本号里为什么会有分号」是没人能回答的问题。
 *
 * @param value 版本号
 */
public record VersionLabel(String value) {

    /** 形状（与库层 CHECK 同源）。 */
    private static final Pattern SHAPE = Pattern.compile("^[A-Za-z0-9._+-]{1,64}$");

    /**
     * 构造（校验形状）。
     *
     * @param value 原始值
     */
    public VersionLabel {
        if (value == null || !SHAPE.matcher(value).matches()) {
            throw new com.nexora.core.common.exception.NexoraException(
                    DeployErrorCode.DEPLOY_VERSION_LABEL_INVALID,
                    "版本号只允许字母 / 数字 / `.` `_` `+` `-`，且不超过 64 个字符");
        }
    }

    /**
     * 从原始值构造。
     *
     * @param value 原始值
     * @return 值对象
     */
    public static VersionLabel of(String value) {
        return new VersionLabel(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
