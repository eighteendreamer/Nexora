package com.nexora.log.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.log.domain.LogErrorCode;
import java.util.regex.Pattern;

/**
 * systemd 单元名（{@code 02-domain-model.md} §3.3；{@code 01} D103 的落点）。
 *
 * <h2>⚠️ 它是注入面的<u>第一道</u>：字符集白名单</h2>
 * <p>单元名最终会进**目标机的 shell 命令**。本值对象保证「什么样的字符能成为单元名」——
 * ⚠️ 而「怎么把它放进命令」是 {@code LogCommandBuilder} 的事（单引号 + {@code '\''} 转义）：
 * <strong>两处不是重复实现</strong>（一个管「什么能进来」，一个管「进来后怎么放」）。
 *
 * <p>⚠️ 白名单**刻意不含 {@code :}**（极少数单元名用它——真遇到再放宽，**收窄是安全方向**）。
 *
 * @param value 单元名（{@code ^[A-Za-z0-9@_.\-]{1,128}$}）
 */
public record UnitName(String value) {

    /** 白名单（与库层 {@code ck_log_source_unit_charset} **逐条一致** —— 用例 587 钉住）。 */
    private static final Pattern PATTERN = Pattern.compile("^[A-Za-z0-9@_.\\-]{1,128}$");

    /**
     * 构造（校验字符集与长度）。
     *
     * @param value 单元名
     * @throws NexoraException 形状非法（400 {@code LOG_SOURCE_TARGET_INVALID}）
     */
    public UnitName {
        if (value == null || !PATTERN.matcher(value).matches()) {
            throw new NexoraException(
                    LogErrorCode.LOG_SOURCE_TARGET_INVALID,
                    "系统单元名非法（只允许字母、数字与 @ . _ -，最长 128）：" + value);
        }
    }
}
