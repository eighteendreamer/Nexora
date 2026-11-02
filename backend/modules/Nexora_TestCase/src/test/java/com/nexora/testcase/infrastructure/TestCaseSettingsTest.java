package com.nexora.testcase.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.nexora.core.config.ConfigOrigin;
import com.nexora.core.config.ResolvedConfig;
import com.nexora.system.api.SystemConfigFacade;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

/**
 * {@link TestCaseSettings#suiteMaxSubtreeSize} 的取值规则（`09-test-plan` 用例 45 的配置那一半）。
 *
 * ## 为什么这条要单独测
 *
 * 上限是**纯应用层参数**（库层表达不了「一次操作影响多少行」），
 * 所以它只能靠配置收紧/放宽。而配置读错时**系统不会报错** ——
 * 只表现为「配了上限还是旧值」或更糟的「所有移动都被拒」。
 *
 * ⚠️ **最危险的一条**：`readInt` **不校验值**（它只处理「Facade 不存在」与「键未定义」）。
 * 配成 `0` 时 `movingSubtreeSize > 0` 恒成立 ⇒ **所有移动都被拒**。
 * 那是「配置写错」变成「业务全挂」，必须在读取处兜住。
 */
class TestCaseSettingsTest {

    private static final long TENANT = 1L;

    /** 构造一个「M04 不可用」的 settings。 */
    private static TestCaseSettings withoutFacade() {
        @SuppressWarnings("unchecked")
        ObjectProvider<SystemConfigFacade> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(null);
        return new TestCaseSettings(provider);
    }

    /** 构造一个「M04 可用，且对该键返回 {@code value}」的 settings。 */
    private static TestCaseSettings withValue(int value) {
        SystemConfigFacade facade = mock(SystemConfigFacade.class);
        when(facade.findInt(anyLong(), anyString()))
                .thenReturn(Optional.of(new ResolvedConfig<>(value, ConfigOrigin.TENANT, TENANT)));
        @SuppressWarnings("unchecked")
        ObjectProvider<SystemConfigFacade> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(facade);
        return new TestCaseSettings(provider);
    }

    @Test
    @DisplayName("M04 不可用 → 回落默认 1000（读配置失败不能让移动整体不可用）")
    void 模块不可用时回落默认值() {
        assertThat(withoutFacade().suiteMaxSubtreeSize(TENANT))
                .isEqualTo(TestCaseConfigKeys.DEFAULT_SUITE_MAX_SUBTREE_SIZE)
                .isEqualTo(1000);
    }

    @Test
    @DisplayName("配置了合法值 → 用它（租户可以放宽，因为库层无约束）")
    void 合法配置生效() {
        assertThat(withValue(5000).suiteMaxSubtreeSize(TENANT)).isEqualTo(5000);
    }

    @Test
    @DisplayName("⚠️ 配置成 0 → 回落默认值（否则**所有移动都会被拒**）")
    void 配零回落而不是让所有移动失败() {
        assertThat(withValue(0).suiteMaxSubtreeSize(TENANT))
                .as("0 会让 `movingSubtreeSize > 0` 恒成立 —— 配置写错变成业务全挂")
                .isEqualTo(TestCaseConfigKeys.DEFAULT_SUITE_MAX_SUBTREE_SIZE);
    }

    @Test
    @DisplayName("⚠️ 配置成负数 → 同样回落默认值")
    void 配负数回落() {
        assertThat(withValue(-5).suiteMaxSubtreeSize(TENANT))
                .isEqualTo(TestCaseConfigKeys.DEFAULT_SUITE_MAX_SUBTREE_SIZE);
    }

    @Test
    @DisplayName("恰好 1 是合法的（允许到「只能移单个叶子」的极端收紧）")
    void 配一仍然生效() {
        assertThat(withValue(1).suiteMaxSubtreeSize(TENANT))
                .as("1 是合法的下限 —— 回落边界写成 `<= 1` 会让它失效")
                .isEqualTo(1);
    }

    @Test
    @DisplayName("键未定义 → 回落默认值（不是 0）")
    void 键未定义回落() {
        SystemConfigFacade facade = mock(SystemConfigFacade.class);
        when(facade.findInt(eq(TENANT), eq(TestCaseConfigKeys.SUITE_MAX_SUBTREE_SIZE)))
                .thenReturn(Optional.empty());
        @SuppressWarnings("unchecked")
        ObjectProvider<SystemConfigFacade> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(facade);

        assertThat(new TestCaseSettings(provider).suiteMaxSubtreeSize(TENANT))
                .isEqualTo(TestCaseConfigKeys.DEFAULT_SUITE_MAX_SUBTREE_SIZE);
    }
}
