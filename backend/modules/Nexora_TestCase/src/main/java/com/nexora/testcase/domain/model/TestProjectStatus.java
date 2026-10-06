package com.nexora.testcase.domain.model;

/**
 * 测试项目状态（<strong>只有两态</strong>，与库层 {@code ck_test_project_status} 一致）。
 *
 * <p>依据 {@code 02-domain-model.md} §4.2。这是本模块<strong>第二处主动收缩</strong>
 * （第一处是 {@link TestCaseStatus} 的四态）。
 *
 * <table border="1">
 *   <caption>为什么不复用 {@link TestCaseStatus} 的四态</caption>
 *   <tr><th>被砍掉的状态</th><th>为什么对测试项目没有意义</th></tr>
 *   <tr><td>{@code DRAFT}</td>
 *       <td>测试项目是<strong>容器</strong>。一个还没准备好的容器里放不放进用例？
 *           若放，那「草稿」约束了什么？<strong>没有意义</strong></td></tr>
 *   <tr><td>{@code DEPRECATED}</td>
 *       <td>「过时的测试项目」——那它就是归档。
 *           <strong>两个词一个意思就不要两个状态</strong></td></tr>
 * </table>
 *
 * <p><strong>归档的语义</strong>（§4.3）：归档一个测试项目 ⇒ 其下所有套件与用例
 * 变为只读，<strong>但不改变它们的 {@code status}</strong>。
 * 「容器级只读」是<strong>读时判定</strong>（查一次本状态），
 * <strong>不做批量更新</strong>——批量改不可逆且会产生 N 条审计。
 */
public enum TestProjectStatus {

    /** 可用。 */
    ACTIVE,

    /** 已归档：只读，且从默认列表中消失。 */
    ARCHIVED;

    /**
     * 是否可写（{@code ACTIVE} 才可写）。
     *
     * <p><strong>本方法是「测试项目可写」的唯一判据</strong>：
     * 命令服务不得写 {@code status != ARCHIVED} 这类等价判断，
     * 否则两处判定会在将来加状态时分叉。
     *
     * @return 可写返回 {@code true}
     */
    public boolean isWritable() {
        return this == ACTIVE;
    }

    /**
     * 是否为终态。
     *
     * @return {@code ARCHIVED} 返回 {@code true}
     */
    public boolean isTerminal() {
        return this == ARCHIVED;
    }
}
