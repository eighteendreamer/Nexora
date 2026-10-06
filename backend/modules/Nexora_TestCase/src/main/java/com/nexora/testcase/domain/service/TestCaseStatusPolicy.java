package com.nexora.testcase.domain.service;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.testcase.domain.TestCaseErrorCode;
import com.nexora.testcase.domain.model.TestCaseStatus;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 用例状态机（<strong>唯一实现</strong>）。
 *
 * <p>与 {@code 02-domain-model.md} §3.2 的流转表<strong>逐行对应</strong>：
 * 用<strong>平铺的 {@code Set<Transition>}</strong> 而不是
 * {@code Map<Status, Set<Status>>}——一张平铺的边集更容易与文档表格对照
 * （表格的每一行就是这里的一个元素）。
 *
 * <pre>
 *  #   from          to            action             要求
 *  1   DRAFT       → ACTIVE        activate           至少 1 步且每步有预期结果
 *  2   DRAFT       → ARCHIVED      archive            —
 *  3   ACTIVE      → DEPRECATED    deprecate          —
 *  4   ACTIVE      → ARCHIVED      archive            —
 *  5   DEPRECATED  → ACTIVE        activate           至少 1 步且每步有预期结果
 *  6   DEPRECATED  → ARCHIVED      archive            —
 * </pre>
 *
 * <p><strong>「6 行 = 6 条边」</strong>：与 M07 不同（那里第 11 行是一个
 * {@code from} 集合，展开后是 6 条边，「11 行 ≠ 11 条边」），
 * M09 的流转表<strong>已经是展开形态</strong>，因此恰好 6 条。
 * 这个差异必须写下来，否则编码时会把第 2 / 4 / 6 行合并成「任意 → ARCHIVED」
 * 一行，然后误以为「6 行 ≠ 6 条边」而少测几条。
 *
 * <p><strong>非法组合 = 4×4 − 6 = 10 种</strong>（含自环，
 * {@code 02-domain-model.md} §3.3）。
 *
 * <p><strong>两条独立于边集的拒绝规则，且有优先级</strong>（§3.3 的说明）：
 * <ol>
 *   <li><strong>终态先判</strong>：{@code ARCHIVED → 任何}（含
 *       {@code ARCHIVED → ARCHIVED}）报 {@code STATUS_TERMINAL}。
 *       若先判「无变化」，那么「对已归档用例再点一次归档」会得到
 *       「状态未变化」这个<strong>看起来无害</strong>的消息，
 *       而它的真实含义是<strong>这个用例已经被封存了</strong>——消息必须指向真实原因。</li>
 *   <li><strong>再无变化</strong>：非终态的自环报
 *       {@code STATUS_NO_CHANGE}。</li>
 * </ol>
 * <strong>顺序不可调换。</strong>
 *
 * <p><strong>与聚合的关系</strong>：{@link com.nexora.testcase.domain.model.TestCase}
 * 的状态流转方法<strong>先</strong>调用本类校验、<strong>再</strong>产生副作用。
 * 聚合内部持有一个静态实例，因为领域对象必须能在没有任何注入的情况下自校验——
 * 它是「新增的命令服务忘了调用 Policy」时的最后一道防线。
 * 本类无状态，因此两个实例的行为完全一致。
 */
public class TestCaseStatusPolicy {

    /**
     * 合法流转边集（<strong>唯一可信来源</strong>）。
     *
     * <p>{@code action} 是附带的说明，<strong>不参与相等性</strong>
     * （见 {@link Transition}）。
     */
    private static final Set<Transition> ALLOWED = Set.of(
            new Transition(TestCaseStatus.DRAFT, TestCaseStatus.ACTIVE, "activate"),
            new Transition(TestCaseStatus.DRAFT, TestCaseStatus.ARCHIVED, "archive"),
            new Transition(TestCaseStatus.ACTIVE, TestCaseStatus.DEPRECATED, "deprecate"),
            new Transition(TestCaseStatus.ACTIVE, TestCaseStatus.ARCHIVED, "archive"),
            new Transition(TestCaseStatus.DEPRECATED, TestCaseStatus.ACTIVE, "activate"),
            new Transition(TestCaseStatus.DEPRECATED, TestCaseStatus.ARCHIVED, "archive"));

    /**
     * 一条合法的状态流转。
     *
     * <p><strong>{@code equals} / {@code hashCode} 必须只按 {@code (from, to)} 实现</strong>
     * ——这是一个<strong>真实的实现陷阱</strong>（M07 踩过）：record 的默认相等性
     * <strong>包含</strong> {@code action}，因此
     * {@code ALLOWED.contains(new Transition(from, to, null))}
     * 会<strong>永远返回 {@code false}</strong>，于是
     * {@link #requireTransition(TestCaseStatus, TestCaseStatus)}
     * 会拒绝<strong>所有</strong>流转。失败方向指向更严（不会越权），
     * 但功能完全不可用，且错误信息是「不允许从 DRAFT 流转到 ACTIVE」，
     * 看起来像流转表配错了——<strong>这类缺陷的排查成本极高</strong>，因此必须显式重写。
     *
     * @param from   起始状态
     * @param to     目标状态
     * @param action 动作名（仅作说明，不参与相等性）
     */
    public record Transition(TestCaseStatus from, TestCaseStatus to, String action) {

        /**
         * 只按 {@code (from, to)} 比较——{@code action} 是附带的说明。
         *
         * @param other 比较对象
         * @return 起止状态都相同返回 {@code true}
         */
        @Override
        public boolean equals(Object other) {
            return other instanceof Transition that
                    && from == that.from && to == that.to;
        }

        /**
         * 与 {@link #equals(Object)} 保持一致（只取起止状态）。
         *
         * @return 哈希值
         */
        @Override
        public int hashCode() {
            return Objects.hash(from, to);
        }
    }

    /**
     * 校验流转合法，返回目标状态。
     *
     * <p><strong>本方法只做校验，不产生任何副作用</strong>——
     * 调用方必须在校验通过<strong>之后</strong>才改状态
     * （「先校验状态，再产生副作用」，{@code 02-domain-model.md} §3.4）。
     *
     * <p><strong>三个错误码的判定顺序</strong>（§3.3，<strong>不可调换</strong>）：
     * <ol>
     *   <li>终态 → {@code STATUS_TERMINAL}（含
     *       {@code ARCHIVED → ARCHIVED}，<strong>不是</strong>
     *       {@code STATUS_NO_CHANGE}）</li>
     *   <li>自环（非终态）→ {@code STATUS_NO_CHANGE}</li>
     *   <li>不在 6 条边里 → {@code STATUS_TRANSITION_INVALID}</li>
     * </ol>
     *
     * <p><strong>本方法不校验「至少 1 个步骤」</strong>：那是流转的
     * <strong>前置条件</strong>，需要读步骤数（本类不持有仓储）。
     * 它由调用方在 {@link #requireTransition} 通过之后单独校验，
     * 失败时返回 {@code TEST_CASE_STEPS_REQUIRED}。
     * <strong>两者刻意不合并</strong>（§3.4）：它们是两个不同的用户问题——
     * 「这条线走不通」vs「走之前你得先写步骤」。
     *
     * @param from 起始状态
     * @param to   目标状态
     * @return {@code to}
     * @throws NexoraException 终态 / 无变化 / 边不存在
     */
    public TestCaseStatus requireTransition(TestCaseStatus from, TestCaseStatus to) {
        Objects.requireNonNull(from, "起始状态不能为空");
        Objects.requireNonNull(to, "目标状态不能为空");

        // ① 终态先判：对已归档用例的任何操作（含再次归档）都报「已归档」
        if (from.isTerminal()) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_STATUS_TERMINAL,
                    "该用例已归档（" + from + "），归档后不能再改变状态。如需继续使用，请新建一条用例");
        }

        // ② 再无变化（此时 from 一定不是终态）
        if (from == to) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_STATUS_NO_CHANGE,
                    "用例已经是 " + from + " 状态，无需重复操作");
        }

        // ③ 最后判边是否存在
        if (!isEdge(from, to)) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_STATUS_TRANSITION_INVALID,
                    "不允许从 " + from + " 流转到 " + to);
        }

        return to;
    }

    /**
     * 流转是否合法（不抛异常的形态，<strong>不含前置条件</strong>）。
     *
     * <p><strong>本方法只回答「这条边存在吗」</strong>：
     * {@code ARCHIVED → ARCHIVED} 返回 {@code false}（终态），
     * {@code DRAFT → DRAFT} 也返回 {@code false}（自环不是边）。
     * 若调用方需要区分「终态」与「无变化」，应调
     * {@link #requireTransition} 并捕获对应错误码，
     * 而不是在这里再实现一遍判定——那会让规则出现两套实现。
     *
     * @param from 起始状态
     * @param to   目标状态
     * @return 合法返回 {@code true}
     */
    public boolean isAllowed(TestCaseStatus from, TestCaseStatus to) {
        return from != null && to != null && !from.isTerminal() && isEdge(from, to);
    }

    /**
     * 某状态下允许的动作清单（<strong>唯一的动作清单来源</strong>）。
     *
     * <p>供 {@code GET /api/v1/test-cases/{id}} 的响应带 {@code allowedActions}，
     * 前端直接用它渲染按钮、<strong>不判断状态</strong>。若前端自己维护一份流转表，
     * 就会与后端漂移（M06 已就「菜单与路由守卫必须同源」立过规矩；
     * {@code 00-scope.md} §5 坑 #9 是「界面挡住后端允许的操作」）。
     *
     * <p><strong>{@code activate} 的动作名清单里包含「需要步骤」这一前提</strong>：
     * 本方法<strong>不</strong>检查步骤数（它不持有仓储），
     * 因此 {@code DRAFT} 状态下即使没有步骤也会返回 {@code activate}。
     * 这是<strong>刻意的</strong>：前端的「提交生效」按钮应当**可点**，
     * 点了之后后端返回 {@code TEST_CASE_STEPS_REQUIRED} 并把焦点移到步骤区块
     * （{@code 07-ui-pages.md} §6.2）。若这里过滤掉它，
     * 用户会看到一个<strong>没有按钮、也没有解释</strong>的界面。
     *
     * @param status 当前状态
     * @return 允许的动作名集合（不可变，可能为空）
     */
    public Set<String> allowedActions(TestCaseStatus status) {
        if (status == null || status.isTerminal()) {
            return Set.of();
        }
        return ALLOWED.stream()
                .filter(t -> t.from() == status)
                .map(Transition::action)
                .collect(Collectors.toUnmodifiableSet());
    }

    /**
     * 合法边的条数（供一致性断言：{@code 02-domain-model.md} §3.2 规定 6 条）。
     *
     * @return 合法边条数
     */
    public int allowedEdgeCount() {
        return ALLOWED.size();
    }

    /**
     * 合法目标状态集合（供文档与测试对照）。
     *
     * @param from 起始状态
     * @return 目标状态集合（不可变，可能为空）
     */
    public Set<TestCaseStatus> allowedTargets(TestCaseStatus from) {
        if (from == null) {
            return Set.of();
        }
        return ALLOWED.stream()
                .filter(t -> t.from() == from)
                .map(Transition::to)
                .collect(Collectors.toUnmodifiableSet());
    }

    /**
     * 从一个动作名反推目标状态（供命令服务把 {@code action} 翻译成 {@code to}）。
     *
     * <p><strong>为什么按动作名查而不是让 API 直接收目标状态</strong>：
     * 契约（{@code 04-api-contract.md} §4.3）用的是
     * {@code POST /test-cases/{id}/transition} 带 {@code action} 字段，
     * 与 M07/M08 一致。动作名是<strong>用户意图</strong>，
     * 目标状态是<strong>领域事实</strong>——同一动作在不同起点可能落到不同状态
     * （本模块不存在这种情形，但 {@code archive} 从三个起点都到 {@code ARCHIVED}）。
     *
     * @param from   起始状态
     * @param action 动作名
     * @return 目标状态
     * @throws NexoraException 该状态下没有这个动作
     */
    public TestCaseStatus resolveTarget(TestCaseStatus from, String action) {
        Objects.requireNonNull(from, "起始状态不能为空");
        Objects.requireNonNull(action, "动作名不能为空");
        return ALLOWED.stream()
                .filter(t -> t.from() == from)
                .filter(t -> t.action().equals(action))
                .map(Transition::to)
                .findFirst()
                .orElseThrow(() -> new NexoraException(
                        TestCaseErrorCode.TEST_CASE_STATUS_TRANSITION_INVALID,
                        "当前状态 " + from + " 下不允许动作 " + action));
    }

    /** 边是否存在（**不含**终态与自环判定）。 */
    private static boolean isEdge(TestCaseStatus from, TestCaseStatus to) {
        return ALLOWED.contains(new Transition(from, to, null));
    }
}
