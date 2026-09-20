package com.nexora.project.adapter.input.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.nexora.core.common.response.Degradation;
import com.nexora.core.common.response.Result;
import com.nexora.project.adapter.input.web.dto.ProjectListItemResponse;
import com.nexora.project.application.ProjectCommandService;
import com.nexora.project.application.ProjectQueryService;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 项目读接口的降级提示测试（契约 §1.6）。
 *
 * <p>断言的是「读接口把降级记录放进了<strong>响应体</strong>」这一条：
 * 降级描述的是整个响应「因某个依赖不可用而少了一部分数据」，与数据分不分页无关，
 * 因此承载位在 {@link Result} 而不是 {@code PageResult}。
 *
 * <p>用例同时覆盖「正常时不带」：把空列表也序列化出去会让前端不得不区分
 * {@code []} 与 {@code undefined} 两种「没有降级」。
 */
class ProjectControllerDegradationTest {

    private static final Degradation ORGANIZATION_DOWN = Degradation.of(
            "organization", "ORGANIZATION_NAME_UNAVAILABLE", "组织模块当前不可用");

    @Test
    @DisplayName("依赖不可用时读接口的响应携带降级记录，且仍为成功")
    void 依赖不可用时响应携带降级记录() {
        ProjectQueryService queryService = mock(ProjectQueryService.class);
        when(queryService.myProjects()).thenReturn(List.of());
        when(queryService.degradations()).thenReturn(List.of(ORGANIZATION_DOWN));
        ProjectController controller =
                new ProjectController(mock(ProjectCommandService.class), queryService);

        Result<List<ProjectListItemResponse>> result = controller.myProjects();

        // 降级不是失败：组织模块挂了不该让「我的项目」打不开
        assertThat(result.isSuccess()).isTrue();
        assertThat(result.degradations()).containsExactly(ORGANIZATION_DOWN);
    }

    @Test
    @DisplayName("依赖正常时读接口的响应不带降级记录")
    void 依赖正常时响应不带降级记录() {
        ProjectQueryService queryService = mock(ProjectQueryService.class);
        when(queryService.myProjects()).thenReturn(List.of());
        when(queryService.degradations()).thenReturn(List.of());
        ProjectController controller =
                new ProjectController(mock(ProjectCommandService.class), queryService);

        Result<List<ProjectListItemResponse>> result = controller.myProjects();

        assertThat(result.isSuccess()).isTrue();
        assertThat(result.degradations()).isEmpty();
    }
}
