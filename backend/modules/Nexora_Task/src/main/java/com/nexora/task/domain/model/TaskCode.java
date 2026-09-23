package com.nexora.task.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.task.domain.TaskErrorCode;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 任务编码（<strong>后端生成</strong>，格式 {@code TASK} + 至少 6 位数字）。
 *
 * <p>格式 {@code ^TASK[0-9]{6,12}$}，与库层 {@code ck_task_code_format}
 * <strong>逐字一致</strong>（{@code 09-test-plan.md} §3.5 会断言两者一致）。
 *
 * <p><strong>不带类型前缀</strong>（{@code 01-module-design.md} §4.1 D1b）：
 * {@code TASK000123}，缺陷也叫 {@code TASK000123}——
 * 「是不是 Issue」由 {@code taskType} 表达，不由编码前缀表达。
 * 若用 {@code BUG000123} / {@code TASK000123} 两套前缀，则「把 TASK 改成 BUG」
 * 就要改编码，而编码是<strong>被外部引用的不可变标识</strong>。
 *
 * <p><strong>{@code TASK} 之后至少 6 位</strong>：{@code 000123}；超过 999999 时
 * 自然变 7 位（<strong>不截断、不跳号</strong>）。
 *
 * <p><strong>本值对象不做归一</strong>（与 M06 的 {@code ProjectCode} 不同）：
 * 编码不由用户输入，没有「大小写 / 首尾空白」的输入形态需要归一。
 *
 * @param value 编码
 */
public record TaskCode(String value) {

    /** 编码格式：{@code TASK} + 6–12 位数字。 */
    private static final Pattern FORMAT = Pattern.compile("^TASK[0-9]{6,12}$");

    /** 编码最大长度，与库层 {@code task.code varchar(16)} 一致。 */
    public static final int MAX_LENGTH = 16;

    /**
     * 构造编码并校验格式。
     *
     * @param value 编码
     * @throws NexoraException 为空或不匹配 {@code ^TASK[0-9]{6,12}$}
     */
    public TaskCode {
        Objects.requireNonNull(value, "任务编码不可为空");
        if (!FORMAT.matcher(value).matches()) {
            throw new NexoraException(
                    TaskErrorCode.TASK_CODE_INVALID,
                    "任务编码格式非法：" + value + "（应为 TASK 加 6–12 位数字）");
        }
    }
}
