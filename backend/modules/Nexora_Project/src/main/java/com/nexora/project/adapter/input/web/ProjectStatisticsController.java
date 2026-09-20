package com.nexora.project.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.project.adapter.input.web.dto.ProjectStatisticsResponse;
import com.nexora.project.application.ProjectStatisticsQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 项目统计接口。
 *
 * <p>对应 {@code 04-api-contract.md} §9，权限点 {@code project:view}
 * （{@code 05-permission-matrix.md} §3.3 明确<strong>不</strong>单独立
 * {@code project:statistics:view}：统计只含 M06 自有数据，没有敏感度差异）。
 *
 * <p><strong>为什么从 {@link ProjectController} 拆出来</strong>：它有独立的语义边界——
 * <strong>只统计 M06 自有数据</strong>，响应形状刻意「看起来不完整」（决策 D68）。
 * 与项目列表放在同一个控制器里，会让人以为「统计是列表的一个视图」，
 * 从而期待出现 {@code taskCount} 之类的跨模块字段（那需要 M06 依赖 M07/M08，禁止）。
 * 拆成独立类还有一个附带好处：{@code *Controller.java} 有 300 行上限，
 * 而 {@code ProjectController} 已经承载了 8 个接口。
 *
 * <p><strong>不缓存</strong>（{@code 01-module-design.md} §8）：统计随成员与要素变化，
 * 缓存会让「刚加完成员但统计没变」变成一个需要解释的现象。
 */
@Tag(name = "项目统计", description = "项目自有数据的统计（不含跨模块指标）")
@RestController
@RequestMapping("/api/v1/projects")
public class ProjectStatisticsController {

    private final ProjectStatisticsQueryService statisticsQueryService;

    /**
     * 构造控制器。
     *
     * @param statisticsQueryService 统计读用例
     */
    public ProjectStatisticsController(ProjectStatisticsQueryService statisticsQueryService) {
        this.statisticsQueryService = statisticsQueryService;
    }

    /**
     * 项目统计。
     *
     * @param id 项目标识
     * @return 统计结果
     */
    @Operation(summary = "查询项目统计")
    @RequiresPermission("project:view")
    @GetMapping("/{id}/statistics")
    public Result<ProjectStatisticsResponse> statistics(@PathVariable long id) {
        return Result.success(
                ProjectStatisticsResponse.from(statisticsQueryService.statistics(id)));
    }
}
