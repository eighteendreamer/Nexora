/**
 * Nexora_Deployment（M15）—— 部署模块。
 *
 * <h2>职责</h2>
 * <p>把「一次受控变更」做成可审计的流程：<strong>环境</strong>（分组 + 审批策略）→
 * <strong>部署目标</strong>（服务器 + 目录 + 五段命令 + 健康检查）→
 * <strong>发布单</strong>（八态状态机 + 审批 + 五段执行）→ <strong>部署历史</strong>（append-only）。
 *
 * <h2>分层</h2>
 * <ul>
 *   <li>{@code domain} —— 聚合 / 值对象 / 状态机 / 命令组装（纯 Java，无 Spring 容器）；</li>
 *   <li>{@code application} —— 用例编排（事务边界在这里）；</li>
 *   <li>{@code adapter.input.web} —— HTTP 端点；</li>
 *   <li>{@code adapter.output.persistence} —— MyBatis-Flex 持久化；</li>
 *   <li>{@code infrastructure} —— 配置读取与线程池。</li>
 * </ul>
 *
 * <h2>⚠️ 没有 {@code api} 包</h2>
 * <p>{@code 01} D213：v1 <strong>没有跨模块消费者</strong>。M16（制品）将来若需要
 * 「这次发布用了哪个制品」，它会是<strong>反向</strong>的（M16 记录、M15 引用）——
 * 而 M15 的 {@code artifactRef} 目前只被记录不解析（{@code 00} §1.3）。
 * 因此<strong>不预先声明</strong>一个没有调用方的对外契约
 * （{@code MEMORY.md} 2.18：零调用方的契约无法被边界测试验证）。
 *
 * <h2>⚠️ 本模块发 0 个领域事件</h2>
 * <p>{@code 06-event-contract.md} 逐条核过：候选（发布成功 / 失败）的订阅方
 * 要么不存在、要么走 M20 的 {@code sendByEvent}（通知）与 M05 的审计端口 ——
 * 「模型说这是事实」不等于「要发事件」（{@code MEMORY.md} 4.13）。
 */
@org.springframework.modulith.ApplicationModule
package com.nexora.deployment;
