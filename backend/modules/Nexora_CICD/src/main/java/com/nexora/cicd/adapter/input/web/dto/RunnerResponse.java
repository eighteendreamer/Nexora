package com.nexora.cicd.adapter.input.web.dto;

import com.nexora.cicd.application.RunnerView;
import java.util.List;

/**
 * 执行器响应（{@code 04} §2.6 端点 24 —— M10 服务器的投影）。
 *
 * @param serverId         服务器标识
 * @param name             服务器名
 * @param online           是否在线
 * @param usedByPipelines  引用它的流水线（空 = 未被使用——可行动的信息）
 */
public record RunnerResponse(
        long serverId, String name, boolean online, List<UsedByPipelineResponse> usedByPipelines) {

    /**
     * 引用关系。
     *
     * @param id   流水线标识
     * @param name 流水线名称
     */
    public record UsedByPipelineResponse(long id, String name) {
    }

    /**
     * 由视图转换。
     *
     * @param view 视图
     * @return 响应
     */
    public static RunnerResponse from(RunnerView view) {
        return new RunnerResponse(
                view.serverId(),
                view.name(),
                view.online(),
                view.usedByPipelines().stream()
                        .map(used -> new UsedByPipelineResponse(used.id(), used.name()))
                        .toList());
    }
}
