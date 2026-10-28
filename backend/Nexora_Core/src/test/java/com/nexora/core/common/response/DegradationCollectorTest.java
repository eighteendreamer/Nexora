package com.nexora.core.common.response;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 请求级降级收集器的行为。
 *
 * <p>守的是三件容易出错的事：
 * <ol>
 *   <li><strong>请求之间不串</strong>：收集容器挂在请求属性上，而不是静态字段——
 *       否则 A 请求的失败会被报进 B 的响应；</li>
 *   <li><strong>非 HTTP 线程是空操作</strong>：定时任务/事件订阅者没有请求上下文，
 *       记录与读取都必须安静地什么也不做，不能抛 NPE；</li>
 *   <li><strong>合并去重</strong>：同一依赖多次失败只出现一条，
 *       且装配期那条（文案更完整）优先。</li>
 * </ol>
 */
class DegradationCollectorTest {

    private static final Degradation SYSTEM = Degradation.of(
            "system", "DEPENDENCY_UNAVAILABLE", "系统模块当前不可用");

    @AfterEach
    void clearRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    private static void bindNewRequest() {
        RequestContextHolder.setRequestAttributes(
                new ServletRequestAttributes(new MockHttpServletRequest()));
    }

    @Test
    void 非HTTP线程下记录与读取都是空操作() {
        RequestContextHolder.resetRequestAttributes();

        DegradationCollector.record(SYSTEM);

        assertThat(DegradationCollector.collected()).isEmpty();
        assertThat(DegradationCollector.merge(List.of(SYSTEM))).containsExactly(SYSTEM);
    }

    @Test
    void 同一请求内记录后可读取并按依赖与影响去重() {
        bindNewRequest();

        DegradationCollector.record(SYSTEM);
        DegradationCollector.record(Degradation.of(
                "system", "DEPENDENCY_UNAVAILABLE", "第二次同一键，文案不同"));

        assertThat(DegradationCollector.collected())
                .as("同一 dependency+impact 只记一条，且保留首次文案")
                .containsExactly(SYSTEM);
    }

    @Test
    void 不同依赖分别记录() {
        bindNewRequest();

        DegradationCollector.record(SYSTEM);
        DegradationCollector.record(Degradation.of("project", "VISIBLE_SCOPE_TRUNCATED", "可见范围收窄"));

        assertThat(DegradationCollector.collected())
                .extracting(Degradation::dependency)
                .containsExactly("system", "project");
    }

    @Test
    void 两个请求之间互不影响() {
        bindNewRequest();
        DegradationCollector.record(SYSTEM);
        assertThat(DegradationCollector.collected()).hasSize(1);

        // 模拟下一个请求：换一份 RequestAttributes
        bindNewRequest();
        assertThat(DegradationCollector.collected())
                .as("上一个请求的降级不能串到下一个请求")
                .isEmpty();
    }

    @Test
    void 合并时装配期记录优先且仍保留运行期新增项() {
        bindNewRequest();
        Degradation runtime = Degradation.of("organization", "DEPENDENCY_UNAVAILABLE", "运行期失败");
        DegradationCollector.record(runtime);

        List<Degradation> merged = DegradationCollector.merge(List.of(SYSTEM));

        assertThat(merged).containsExactly(SYSTEM, runtime);
    }

    @Test
    void 空入参与null元素被安全忽略() {
        bindNewRequest();
        DegradationCollector.record(null);

        assertThat(DegradationCollector.collected()).isEmpty();
        assertThat(DegradationCollector.merge(null)).isEmpty();
    }
}