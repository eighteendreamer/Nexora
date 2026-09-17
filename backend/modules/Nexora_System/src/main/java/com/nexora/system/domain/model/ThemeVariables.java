package com.nexora.system.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.system.domain.SystemErrorCode;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * 主题变量（**只允许白名单内的键**）。
 *
 * <p><strong>白名单是本类型的唯一不变式，也是最关键的一条约束。</strong>
 * 主题变量会被前端直接写进内联样式，若允许任意键就等于开放了任意 CSS 注入：
 * 攻击者可以借此覆盖页面任意元素的外观（钓鱼、隐藏告警、伪装按钮），
 * 而这类问题在代码评审里看不出来——它只在运行时以样式生效（决策 D7 / D42）。
 *
 * <p>因此校验放在构造器里而不是应用服务里：只要拿得到 {@code ThemeVariables}，
 * 就一定是白名单内的键，不存在「某条写入路径忘了校验」的可能。
 *
 * <p>取值只做「去空白 + 丢弃空值」的规范化：空值表示「沿用设计基线」，
 * 不该被落库成空串（空串会把 CSS 变量清空，而不是回落到默认值）。
 *
 * @param values 变量键值对
 */
public record ThemeVariables(Map<String, String> values) {

    /**
     * 允许的主题变量键。
     *
     * <p>取一组<strong>最小集合</strong>：主色、正文/次要文字颜色、边框颜色、圆角。
     * 字号档位等尚未在设计稿中定稿的变量刻意不开放——开放一个没有渲染实现的变量，
     * 管理员改了却看不到效果，比不提供更糟。
     *
     * <p><strong>必须与前端 {@code src/modules/system/types.ts} 的
     * {@code THEME_VARIABLE_KEYS} 完全一致</strong>：两边不一致时，界面能选、
     * 后端却拒，表现为「保存主题报 SYS_THEME_VARIABLE_NOT_ALLOWED」。
     */
    public static final Set<String> ALLOWED_KEYS = Collections.unmodifiableSet(new TreeSet<>(List.of(
            "primaryColor", "textColorBase", "textColor2", "borderColor", "borderRadius")));

    public ThemeVariables {
        Objects.requireNonNull(values, "主题变量不能为空");
        Map<String, String> normalized = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : values.entrySet()) {
            String key = entry.getKey() == null ? null : entry.getKey().trim();
            if (key == null || !ALLOWED_KEYS.contains(key)) {
                throw new NexoraException(
                        SystemErrorCode.THEME_VARIABLE_NOT_ALLOWED,
                        "主题变量不在白名单内：" + entry.getKey() + "；允许的键：" + ALLOWED_KEYS);
            }
            String value = entry.getValue() == null ? null : entry.getValue().trim();
            if (value == null || value.isEmpty()) {
                // 空值 = 未设置，回落到设计基线；落库成空串会把样式清空而不是回落
                continue;
            }
            normalized.put(key, value);
        }
        values = Collections.unmodifiableMap(normalized);
    }

    /**
     * 构造主题变量。
     *
     * @param values 变量键值对
     * @return 主题变量
     * @throws NexoraException 存在白名单之外的键
     */
    public static ThemeVariables of(Map<String, String> values) {
        return new ThemeVariables(values);
    }

    /** 空变量集合（全部回落到设计基线）。 */
    public static ThemeVariables empty() {
        return new ThemeVariables(Map.of());
    }
}
