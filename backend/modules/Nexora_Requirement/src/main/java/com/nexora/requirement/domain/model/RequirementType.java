package com.nexora.requirement.domain.model;

/**
 * 需求类型（三层：史诗 → 需求 → 子需求）。
 *
 * <p><strong>3 层是本项目的主动收缩，不是「跟随参考项目」</strong>
 * （决策 D115）：参考实现的工作项只有一条自引用机制、<strong>无深度限制</strong>，
 * 因此不能拿它作为层数的理由（10-open-questions.md §6 E1 已纠正该前提）。
 * 收缩的三条真实理由：无限层的树会被当成任务列表用 / 移动时子树更新代价 /
 * 3 层表达力已够。
 *
 * <p><strong>{@code expectedDepth} 是「期望」不是「强制」</strong>（决策 D24）：
 *
 * <table border="1">
 *   <caption>为什么类型与深度不绑定</caption>
 *   <tr><th>若强制「EPIC 必须 depth = 0」</th><th>后果</th></tr>
 *   <tr><td>用户想把一个 STORY 提升为 EPIC（不再有父）</td>
 *       <td>必须先改类型再移动，两步操作且中间态非法</td></tr>
 *   <tr><td>用户想把 SUBTASK 直接创建在根下（「先建个执行项，回头再挂父」）</td>
 *       <td>被拒绝，用户只能用 STORY 建然后改类型</td></tr>
 * </table>
 *
 * <p>类型是<strong>语义标签</strong>，深度是<strong>结构事实</strong>。把两者绑死会让
 * 「把一个子需求提升为独立需求」这个合法操作变成两步。因此 {@code expectedDepth}
 * 只作<strong>前端表单的默认值来源</strong>（选「史诗」时自动把层级设为顶层），
 * <strong>后端不拒绝</strong>类型与深度不一致的请求。
 */
public enum RequirementType {

    /** 史诗：通常在顶层（{@code depth = 0}）。 */
    EPIC(0),

    /** 需求：通常在第二层（{@code depth = 1}）。 */
    STORY(1),

    /** 子需求：通常在第三层（{@code depth = 2}）。 */
    SUBTASK(2);

    private final int expectedDepth;

    RequirementType(int expectedDepth) {
        this.expectedDepth = expectedDepth;
    }

    /**
     * 该类型期望的层级深度（<strong>仅作前端默认值提示，后端不强制</strong>）。
     *
     * @return 期望深度
     */
    public int expectedDepth() {
        return expectedDepth;
    }
}
