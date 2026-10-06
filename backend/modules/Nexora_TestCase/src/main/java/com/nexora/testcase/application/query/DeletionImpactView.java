package com.nexora.testcase.application.query;

/**
 * 删除套件前的影响预览（读模型）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.6——<strong>本模块新增的一个接口</strong>。
 *
 * <p>⚠️ <strong>它存在的理由是一条纪律</strong>（{@code 01-module-design.md} §9）：
 * <strong>「不可逆操作的降级底线是不能在没有完整信息时执行」</strong>。
 * 删除套件会把其下用例退回「未分组」（不是删除，但用户的视角是「它们挪位置了」），
 * 且<strong>不可撤销</strong>。因此必须先让用户看到数字。
 *
 * <p>⚠️ <strong>若本接口失败，前端必须禁用确认按钮</strong>，
 * <strong>不降级为「直接确认」</strong>——对照 M06/M07/M08 里那些
 * 「降级显示空列表 + 提示条」的场景，<strong>它们的后果是可恢复的</strong>（列表不全），
 * 而删除<strong>不可逆</strong>。
 *
 * <p>⚠️ <strong>{@code caseCount} 与删除操作必须使用同一套「子树」定义</strong>
 * （都是带尾斜杠的前缀匹配）：两者若用了不同的定义，用户会看到
 * 「将删除 5 个用例」而实际影响 7 个。
 *
 * @param testSuiteId    套件标识
 * @param suiteName      套件名
 * @param subtreeSuiteCount  会被一并删除的<strong>子套件</strong>数（不含自身）
 * @param caseCount      会被退回「未分组」的用例数（**含子树下的**）
 * @param attachmentCount 这些用例的附件总数（让用户知道牵连面）
 */
public record DeletionImpactView(
        long testSuiteId,
        String suiteName,
        long subtreeSuiteCount,
        long caseCount,
        long attachmentCount) {
}
