package com.nexora.cicd.application;

import java.util.List;

/**
 * 执行器读模型（{@code 04} §2.6 端点 24 —— M10 服务器的**投影视图**，本模块不落表）。
 *
 * @param serverId         服务器标识
 * @param name             服务器名
 * @param online           是否在线（{@code ServerSnapshot.isOnline()} 的口径）
 * @param usedByPipelines  引用它的流水线（空 = 未被任何流水线使用——**可行动的信息**）
 */
public record RunnerView(
        long serverId, String name, boolean online, List<UsedByPipeline> usedByPipelines) {

    /**
     * 引用关系（id + 名称——前端 badge 组）。
     *
     * @param id   流水线标识
     * @param name 流水线名称
     */
    public record UsedByPipeline(long id, String name) {
    }
}
