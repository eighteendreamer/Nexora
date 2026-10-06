package com.nexora.testcase.application.query;

import java.util.List;

/**
 * 套件树的节点（读模型）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.4 的树接口。
 *
 * <p><strong>{@code caseCount} 是「本节点直接挂的用例数」</strong>，
 * 不是「含子树的用例数」——后者会让父节点的数字随子树变化而变，
 * 而用户点开父节点时看到的是<strong>直接子项</strong>。
 * 需要子树总数时用删除前的 {@code deletion-impact}。
 *
 * <p><strong>{@code children} 恒非 {@code null}</strong>（叶子节点为空列表）：
 * 让前端不用判两种「没有子节点」的形态（{@code null} 与 {@code []}）。
 *
 * <p>⚠️ <strong>{@code version} 是本轮补上的</strong>（前端交付时发现）：
 * 套件的 PATCH / 移动 / 删除<strong>都要求 {@code version}</strong>，
 * 而<strong>没有「读单个套件」的端点</strong>——树是拿到它的唯一途径。
 * 契约 §3.4 的树响应字段里原本没有它，那意味着
 * <strong>前端无法完成一次合法的套件更新</strong>（只能瞎传一个值，
 * 而后端会以 409 拒绝，且用户看到的是「已被他人修改」——一个误导的提示）。
 * 这是「写操作的前置条件在**任何读接口里都读不到**」这一类缺口。
 *
 * @param id        套件标识
 * @param parentId  父套件，可为 {@code null}（根套件）
 * @param name      名称
 * @param sortOrder 同级排序值
 * @param depth     深度（0-based，根 = 0）
 * @param caseCount 本节点<strong>直接</strong>挂的用例数
 * @param version   乐观锁版本（<strong>客户端写请求必须回传</strong>）
 * @param children  子节点（恒非 {@code null}）
 */
public record TestSuiteTreeNodeView(
        long id,
        Long parentId,
        String name,
        int sortOrder,
        int depth,
        long caseCount,
        long version,
        List<TestSuiteTreeNodeView> children) {

    /**
     * 构造并归一化子节点列表。
     */
    public TestSuiteTreeNodeView {
        children = children == null ? List.of() : List.copyOf(children);
    }
}
