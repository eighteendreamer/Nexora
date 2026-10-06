package com.nexora.testcase.api;

import java.util.List;

/**
 * 外部测试执行平台接入契约。
 *
 * <p><strong>第一阶段只定义接口，不实现</strong>（实施文档 §19）。
 * 本模块<strong>不采集任何测试结果</strong>。
 *
 * <p><strong>刻意用 {@code String} 作为运行标识</strong>：
 * 引入一个 {@code TestRunSnapshot} 类型的返回值，等于暗示 M09 要存运行数据，
 * 而 §19 明确不采集测试结果。{@code String} 让「本阶段不存储运行」
 * 成为一个<strong>结构性事实</strong>而不是一条约定。
 *
 * <p><strong>刻意没有实现类</strong>：见 {@code 09-test-plan.md} §4 的守卫测试
 * （断言 Spring 容器里<strong>不存在</strong>本类型的 bean）。
 *
 * <p>⚠️ <strong>本接口零实现、零调用方</strong>——与
 * {@code ROADMAP.md} §5.2.1 第 3 条（「零调用方的方法要么接线、要么删掉」）
 * <strong>表面冲突</strong>。处置见 {@code 01-module-design.md} §4.8 的三步：
 * <ol>
 *   <li>留在 {@code api} 包（它是对外契约，删掉会让将来的接入方<strong>没有契约可依</strong>）</li>
 *   <li>Javadoc 写明「故意无实现」（本段）</li>
 *   <li><strong>守卫测试断言容器里没有它的 bean</strong></li>
 * </ol>
 *
 * <p>⚠️ <strong>{@code tenantId} 是每个方法的第一个参数</strong>——
 * 与所有 Facade 同源：<strong>不提供不带租户的方法</strong>
 * （否则未来的实现者会写出跨租户的运行）。
 *
 * <p>⚠️ <strong>§19 原文的签名含 {@code ...}（不是可编译的 Java）</strong>——
 * 本接口的签名是<strong>解读</strong>，已登记为
 * {@code 01-module-design.md} §14 的 <strong>P3</strong>（待评审确认）。
 */
public interface TestProvider {

    /**
     * 触发一次测试运行。
     *
     * @param tenantId      租户标识，必须为正数
     * @param testProjectId 测试项目标识，必须为正数
     * @param testCaseIds   要运行的用例标识集合，不可为空
     * @return 运行标识（由实现方定义其格式）
     */
    String createRun(long tenantId, long testProjectId, List<Long> testCaseIds);

    /**
     * 查询一次运行的状态。
     *
     * @param tenantId      租户标识，必须为正数
     * @param testProjectId 测试项目标识，必须为正数
     * @param runId         运行标识，不可为空
     * @return 运行的当前状态描述（由实现方定义其格式）
     */
    String getRun(long tenantId, long testProjectId, String runId);

    /**
     * 取消一次运行。
     *
     * @param tenantId      租户标识，必须为正数
     * @param testProjectId 测试项目标识，必须为正数
     * @param runId         运行标识，不可为空
     */
    void cancelRun(long tenantId, long testProjectId, String runId);
}
