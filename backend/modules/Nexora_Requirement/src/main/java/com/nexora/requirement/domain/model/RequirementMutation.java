package com.nexora.requirement.domain.model;

/**
 * 一次聚合变更的结果：<strong>新状态的聚合 + 本次变更集</strong>。
 *
 * <p><strong>为什么需要这个载体</strong>：两个约束同时成立——
 * <ol>
 *   <li>聚合是 <strong>{@code record}（不可变）</strong>，与 M06 的 {@code Project} 一致：
 *       变更方法返回新实例，而不是原地改字段；</li>
 *   <li>{@code ChangeSet} <strong>由聚合自己产生</strong>（决策 D35），
 *       而不是命令服务对比新旧对象（后者需要再查一次旧值，两次读之间可能被改，
 *       且容易漏字段）。</li>
 * </ol>
 * 不可变的聚合方法只能返回<strong>一个</strong>值，因此把「新聚合 + 变更集」
 * 打包成一个值对象。命令服务的调用形态是：
 *
 * <pre>
 * RequirementMutation mutation = requirement.approve(actor.userId(), Instant.now());
 * requirementRepository.update(mutation.requirement());          // ⑤ 持久化
 * changeLogRepository.append(..., mutation.changeSet(), ...);    // ⑧ 写变更记录
 * </pre>
 *
 * <p><strong>{@code changeSet} 可能为空</strong>：{@link ChangeSet#isEmpty()} 为
 * {@code true} 时命令服务<strong>不写任何变更记录行</strong>，否则每次
 * 「打开详情页再保存」都会产生一堆空记录。
 *
 * @param requirement 变更后的聚合（{@code id} 与 {@code version} 不变）
 * @param changeSet   本次产生的字段级变更集
 */
public record RequirementMutation(Requirement requirement, ChangeSet changeSet) {
}
