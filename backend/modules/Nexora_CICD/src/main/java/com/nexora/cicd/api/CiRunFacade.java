package com.nexora.cicd.api;

import java.util.Optional;

/**
 * CI/CD 运行门面（<strong>M15/M16 的将来接口</strong>——{@code 01} D112 的最小面）。
 *
 * <h2>⚠️ v1 零调用方（声明守卫钉住）</h2>
 * <p>M15（部署）/ M16（制品）交付时用它「触发一次 pipeline」；现在**没有任何调用方**——
 * 因此形状由**声明守卫**守住（{@code 09} 的 1302：{@code api} 声明面恰好 =
 * {本接口, {@link RunResultSnapshot}}，且守卫已验证会红——{@code MEMORY.md} 2.18）。
 *
 * <h2>⚠️ 复用 D101 整链（不开旁路）</h2>
 * <p>签名里**没有**「跳过闸门 / 跳过策略」的开关——提交走
 * {@code RunOrchestrationService.submit} 的完整链（鉴权由调用方在它自己的入口做，
 * 闸门 / 并发 / 审计全在链内）。
 */
public interface CiRunFacade {

    /**
     * 提交一次运行（**异步**——202 语义：立即返回 runId，执行在专用线程）。
     *
     * @param tenantId     租户（显式传入——异步线程没有请求上下文）
     * @param pipelineId   流水线
     * @param triggerSource 触发来源说明（如 {@code "m15:deploy"}——进 run 的 triggeredBy；
     *                      ⚠️ 调用方**声明来源**，不选择留痕项）
     * @param operator     操作者（进审计与 run 快照）
     * @return runId；流水线不存在（404）/ 已停用 / 已有活跃 run 时为空
     */
    Optional<Long> submit(long tenantId, long pipelineId, String triggerSource, String operator);

    /**
     * 查询一次运行的结果快照（自包含——只引 JDK 类型）。
     *
     * @param tenantId 租户
     * @param runId    运行
     * @return 快照；不存在（含跨租户）时为空
     */
    Optional<RunResultSnapshot> findResult(long tenantId, long runId);
}
