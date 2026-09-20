package com.nexora.core.common.response;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/**
 * 降级记录测试。
 *
 * <p>本类型的两个机器可读字段（{@code dependency} / {@code impact}）是前端
 * 「按模块聚合提示」与「提示还是隐藏」的判定依据。它们若为 {@code null}，
 * 前端只能退化成「有降级就显示一段兜底文案」，而那等于把
 * 「企业名解析失败」与「成员名解析失败」混成一句话。
 * 因此这里把「缺一不可」钉成断言。
 */
class DegradationTest {

    @Test
    void 缺少依赖标识时构造失败() {
        assertThatThrownBy(() -> Degradation.of(null, "ORGANIZATION_NAME_UNAVAILABLE", "提示"))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void 缺少影响标识时构造失败() {
        assertThatThrownBy(() -> Degradation.of("organization", null, "提示"))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void 提示文案可为空由前端自行生成() {
        // hint 面向用户，前端可以按 impact 生成文案，因此它不是必填
        Degradation degradation =
                Degradation.of("organization", "ORGANIZATION_NAME_UNAVAILABLE", null);

        assertThat(degradation.hint()).isNull();
        assertThat(degradation.dependency()).isEqualTo("organization");
        assertThat(degradation.impact()).isEqualTo("ORGANIZATION_NAME_UNAVAILABLE");
    }
}
