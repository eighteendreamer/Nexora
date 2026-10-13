package com.nexora.cicd.domain.model;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import com.nexora.cicd.domain.CiErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.regex.Pattern;

/**
 * 定时表达式（{@code 02-domain-model.md} §3.1 —— 触发配置的 {@code schedule.cron}）。
 *
 * <h2>⚠️ 平台格式 = **5 段式**（分 时 日 月 周）—— 与 6 段解析器的边界在这里</h2>
 * <p>用户写 5 段（{@code 07} §4.4 的 UI 与文档逐字：{@code 0 2 * * *} = 每天 02:00）。
 * ⚠️ **实测（2026-10-13，探针）**：平台的 cron 求值器（{@code spring-context} 7.0.9 的
 * {@code CronExpression}）**只收 6 段**（「must consist of 6 fields」）——
 * 因此求值前统一<strong>前补秒位 {@code 0 }</strong>（{@link #sixFieldForm()} 是唯一转换处）。
 *
 * <h2>⚠️ 两层校验，两个家（不是两份实现）</h2>
 * <ul>
 *   <li><strong>本类型（domain）：形状</strong> —— 恰好 5 段、每段非空且只含数字与
 *       星号 / 斜杠 / 逗号 / 连字符四种符号（平台支持的<strong>数字子集</strong>，登记：不含
 *       JAN/MON 名称、{@code L}、{@code W}、{@code #}、{@code ?} 等扩展语法）；</li>
 *   <li><strong>应用层（save 路径）：全量语法</strong> —— 交给求值器的解析器（Spring 的实现，
 *       <strong>平台唯一一处</strong>）——范围 / 步长 / 列表的语义错误在那里报
 *       （域层不引 Spring 容器，architecture 规则——{@code 01} §一）。</li>
 * </ul>
 *
 * @param value 5 段的 cron 表达式（**规范形**：段间单空格——同一表达式只有一种存储形态，
 *              「两串相等 ⇔ 同一调度」成立；语义字符原样保留，不被重写）
 */
public record CronExpression(String value) {

    /** 段数（固定 5）。 */
    private static final int FIELDS = 5;

    /** 最长 64 字符（库层在 jsonb 里无独立列——这里只是形状上限）。 */
    private static final int MAX_LENGTH = 64;

    /** 平台支持的字符子集（数字最小集合——见类注释登记的取舍）。 */
    private static final Pattern ALLOWED = Pattern.compile("^[0-9*/,\\-]+$");

    public CronExpression {
        if (value == null || value.isBlank()) {
            throw new NexoraException(CiErrorCode.CI_DEFINITION_INVALID, "定时表达式不能为空");
        }
        String trimmed = value.trim();
        if (trimmed.length() > MAX_LENGTH) {
            throw new NexoraException(
                    CiErrorCode.CI_DEFINITION_INVALID, "定时表达式不能超过 " + MAX_LENGTH + " 个字符");
        }
        String[] fields = trimmed.split("\\s+", -1);
        if (fields.length != FIELDS) {
            throw new NexoraException(
                    CiErrorCode.CI_DEFINITION_INVALID,
                    "定时表达式必须是 5 段（分 时 日 月 周），实际 " + fields.length + " 段");
        }
        for (String field : fields) {
            if (!ALLOWED.matcher(field).matches()) {
                throw new NexoraException(
                        CiErrorCode.CI_DEFINITION_INVALID,
                        "定时表达式只支持数字与 * / , - 四种符号（第「" + field + "」段含非法字符）");
            }
        }
        // 规范形：段间单空格（见类注释的 @param——「两串相等 ⇔ 同一调度」）
        value = String.join(" ", fields);
    }

    /**
     * 6 段形态（前补秒位 {@code 0 }）——**唯一的段数转换处**（求值器只收 6 段）。
     *
     * @return 秒位为 0 的 6 段表达式
     */
    public String sixFieldForm() {
        return "0 " + value;
    }

    /**
     * ⚠️ **JSON 形状 = 裸字符串**（`MEMORY.md` 5.6：单值 record 默认序列化成
     * {@code {"value":...}} —— 进 JSON 的包装必须显式声明形状）。
     *
     * <p>{@code triggers} jsonb 的目标形状（{@code 04} §3.1）：
     * {@code {"schedule": {"cron": "0 2 * * *"}}} —— 裸字符串，不是对象。
     */
    @JsonValue
    @Override
    public String toString() {
        return value;
    }

    /**
     * ⚠️ 反序列化入口（与 {@link #toString()} 的 {@code @JsonValue} 配对）：
     * 从裸字符串构造（jsonb 读回 / 请求体映射）。
     *
     * @param value 5 段的 cron 表达式
     * @return 校验后的值对象
     */
    @JsonCreator
    public static CronExpression of(String value) {
        return new CronExpression(value);
    }
}
