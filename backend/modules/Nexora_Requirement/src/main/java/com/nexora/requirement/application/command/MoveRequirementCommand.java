package com.nexora.requirement.application.command;

/**
 * 移动需求的命令（<strong>高危</strong>，需二次确认）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.5。
 *
 * <p><strong>{@code newParentId} 必须区分「传 {@code null}」与「不传」</strong>：
 * 前者表示「提升为根」，后者是「调用方没说清楚目标」——
 * 而移动是一个<strong>高危且会连带改掉整棵子树</strong>的操作，
 * 把「没说清楚」当作「提升为根」会造成不可预期的批量副作用。
 * 因此 {@link #parentProvided} 显式携带这个维度，{@code false} 时命令服务返回 400。
 *
 * @param parentProvided 请求里是否出现了 {@code newParentId} 键
 * @param newParentId    新父需求标识，可为 {@code null}（提升为根）
 * @param version        乐观锁版本
 * @param confirmed      二次确认位
 */
public record MoveRequirementCommand(
        boolean parentProvided,
        Long newParentId,
        Long version,
        Boolean confirmed) {
}
