package com.nexora.task.domain.service;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.task.domain.TaskErrorCode;
import com.nexora.task.domain.model.TaskStatus;
import com.nexora.task.domain.model.TaskType;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 任务状态机（<strong>唯一实现</strong>）。
 *
 * <p>与 {@code 02-domain-model.md} §3.2 的流转表<strong>逐行对应</strong>：
 * 用<strong>平铺的 {@code Set<Transition>}</strong> 而不是
 * {@code Map<Status, Set<Status>>}——一张平铺的边集更容易与文档表格对照
 * （表格的每一行就是这里的一个元素）。
 *
 * <pre>
 *  #   from          to            action           要求
 *  1   TODO        → IN_PROGRESS   start            —
 *  2   IN_PROGRESS → REVIEW        submit-review    —
 *  3   REVIEW      → DONE          complete         —
 *  4   REVIEW      → IN_PROGRESS   request-changes  reason 必填
 *  5   TODO        → CANCELLED     cancel           reason 必填
 *  6   IN_PROGRESS → CANCELLED     cancel           reason 必填
 *  7   REVIEW      → CANCELLED     cancel           reason 必填
 *  8   DONE        → VERIFIED      verify           仅 Bug；四眼
 *  9   DONE        → REOPENED      reopen           仅 Bug；reason 必填
 * 10   REOPENED    → IN_PROGRESS   start            仅 Bug
 * 11   REOPENED    → CANCELLED     cancel           仅 Bug；reason 必填
 * </pre>
 *
 * <p><strong>「11 行 = 11 条边」</strong>（{@code 02-domain-model.md} §3.2 的说明）：
 * M07 的流转表第 11 行是一个 {@code from} 集合，展开后是 6 条边——
 * 那里的「11 行 ≠ 11 条边」。M08 的表<strong>已经是展开形态</strong>
 * （第 5–7 行与第 11 行是分开的行），因此这里<strong>恰好 11 条</strong>。
 * 这个差异必须写下来，否则编码时会把 5/6/7 行合并成一行（那是对的，
 * {@code cancel} 是一个动作），然后误以为「行数 ≠ 边数」而少测几条。
 *
 * <p><strong>非法组合 = 7×7 − 11 = 38 种</strong>（含自环，{@code 02-domain-model.md} §3.3）。
 *
 * <p><strong>与聚合的关系</strong>：{@link com.nexora.task.domain.model.Task}
 * 的每个流转方法<strong>先</strong>调用本类校验、<strong>再</strong>产生副作用
 * （{@code 02-domain-model.md} §3.4）。聚合内部持有一个静态实例，因为领域对象
 * 必须能在没有任何注入的情况下自校验——它是「新增的命令服务忘了调用 Policy」时的
 * 最后一道防线。本类无状态，因此两个实例的行为完全一致。
 */
public class TaskStatusPolicy {

    /**
     * 合法流转边集（<strong>唯一可信来源</strong>）。
     *
     * <p>{@code action} 是附带的说明，<strong>不参与相等性</strong>（见 {@link Transition}）。
     */
    private static final Set<Transition> ALLOWED = Set.of(
            new Transition(TaskStatus.TODO, TaskStatus.IN_PROGRESS, "start"),
            new Transition(TaskStatus.IN_PROGRESS, TaskStatus.REVIEW, "submit-review"),
            new Transition(TaskStatus.REVIEW, TaskStatus.DONE, "complete"),
            new Transition(TaskStatus.REVIEW, TaskStatus.IN_PROGRESS, "request-changes"),
            new Transition(TaskStatus.TODO, TaskStatus.CANCELLED, "cancel"),
            new Transition(TaskStatus.IN_PROGRESS, TaskStatus.CANCELLED, "cancel"),
            new Transition(TaskStatus.REVIEW, TaskStatus.CANCELLED, "cancel"),
            new Transition(TaskStatus.DONE, TaskStatus.VERIFIED, "verify"),
            new Transition(TaskStatus.DONE, TaskStatus.REOPENED, "reopen"),
            new Transition(TaskStatus.REOPENED, TaskStatus.IN_PROGRESS, "start"),
            new Transition(TaskStatus.REOPENED, TaskStatus.CANCELLED, "cancel"));

    /**
     * 一条合法的状态流转。
     *
     * <p><strong>{@code equals} / {@code hashCode} 必须只按 {@code (from, to)} 实现</strong>
     * ——这是一个<strong>真实的实现陷阱</strong>（M07 踩过）：record 的默认相等性
     * <strong>包含</strong> {@code action}，因此
     * {@code ALLOWED.contains(new Transition(from, to, null))}
     * 会<strong>永远返回 {@code false}</strong>，于是
     * {@link #requireTransition(TaskStatus, TaskStatus, TaskType)}
     * 会拒绝<strong>所有</strong>流转。失败方向指向更严（不会越权），但功能完全不可用，
     * 且错误信息是「不允许从 TODO 流转到 IN_PROGRESS」，看起来像流转表配错了
     * ——<strong>这类缺陷的排查成本极高</strong>，因此必须显式重写。
     *
     * @param from   起始状态
     * @param to     目标状态
     * @param action 动作名（仅作说明，不参与相等性）
     */
    public record Transition(TaskStatus from, TaskStatus to, String action) {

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
     * 校验流转合法（<strong>含类型约束</strong>），返回目标状态。
     *
     * <p><strong>本方法只做校验，不产生任何副作用</strong>——调用方必须在
     * 校验通过<strong>之后</strong>才改状态（「先校验状态，再产生副作用」）。
     *
     * <p><strong>三个错误码的分工</strong>（{@code 02-domain-model.md} §3.6）：
     * {@code (from, to)} 不在 11 条边里 → {@code TASK_STATUS_TRANSITION_INVALID}；
     * {@code to = VERIFIED} 但非 Bug → {@code TASK_VERIFY_ONLY_FOR_BUG}；
     * {@code to = REOPENED} 但非 Bug → {@code TASK_REOPEN_ONLY_FOR_BUG}。
     * <strong>后两者刻意不合并进前者</strong>——它们对用户的意义不同
     * （「这个任务类型没有验证环节」vs「当前状态不允许这么做」）。
     *
     * <p><strong>先判边、再判类型</strong>：这样「非 Bug 的 {@code TODO → VERIFIED}」
     * 返回的是 {@code TRANSITION_INVALID}（跳步更根本），而
     * 「非 Bug 的 {@code DONE → VERIFIED}」才返回 {@code VERIFY_ONLY_FOR_BUG}。
     *
     * @param from 起始状态
     * @param to   目标状态
     * @param type 任务类型
     * @return {@code to}
     * @throws NexoraException 流转不在 {@link #ALLOWED} 里，或类型不支持该目标状态
     */
    public TaskStatus requireTransition(TaskStatus from, TaskStatus to, TaskType type) {
        Objects.requireNonNull(to, "目标状态不能为空");
        Objects.requireNonNull(type, "任务类型不能为空");
        if (!isEdge(from, to)) {
            throw new NexoraException(
                    TaskErrorCode.TASK_STATUS_TRANSITION_INVALID,
                    "不允许从 " + from + " 流转到 " + to);
        }
        if (to == TaskStatus.VERIFIED && !type.supportsVerification()) {
            throw new NexoraException(
                    TaskErrorCode.TASK_VERIFY_ONLY_FOR_BUG,
                    "只有缺陷任务可以确认修复（当前类型：" + type + "）");
        }
        if (to == TaskStatus.REOPENED && !type.supportsVerification()) {
            throw new NexoraException(
                    TaskErrorCode.TASK_REOPEN_ONLY_FOR_BUG,
                    "只有缺陷任务可以重新打开（当前类型：" + type + "）");
        }
        return to;
    }

    /**
     * 流转是否合法（不抛异常的形态，<strong>不含类型约束</strong>）。
     *
     * @param from 起始状态
     * @param to   目标状态
     * @return 合法返回 {@code true}
     */
    public boolean isAllowed(TaskStatus from, TaskStatus to) {
        return from != null && to != null && ALLOWED.contains(new Transition(from, to, null));
    }

    /**
     * 流转是否合法（<strong>含类型约束</strong>）。
     *
     * @param from 起始状态
     * @param to   目标状态
     * @param type 任务类型
     * @return 合法返回 {@code true}
     */
    public boolean isAllowed(TaskStatus from, TaskStatus to, TaskType type) {
        if (type == null || !isAllowed(from, to)) {
            return false;
        }
        if (to == TaskStatus.VERIFIED || to == TaskStatus.REOPENED) {
            return type.supportsVerification();
        }
        return true;
    }

    /**
     * 某状态下允许的动作清单（<strong>唯一的动作清单来源</strong>）。
     *
     * <p>供 {@code GET /api/v1/tasks/{id}} 的响应带 {@code allowedActions}，
     * 前端直接用它渲染按钮、<strong>不判断状态</strong>。若前端自己维护一份流转表，
     * 就会与后端漂移（M06 已就「菜单与路由守卫必须同源」立过规矩）。
     *
     * @param status 当前状态
     * @param type   任务类型（决定 {@code verify} / {@code reopen} 是否可用）
     * @return 允许的动作名集合
     */
    public Set<String> allowedActions(TaskStatus status, TaskType type) {
        return ALLOWED.stream()
                .filter(t -> t.from() == status)
                .filter(t -> type != null && isAllowed(t.from(), t.to(), type))
                .map(Transition::action)
                .collect(Collectors.toUnmodifiableSet());
    }

    /**
     * 合法边的条数（供一致性断言：{@code 02-domain-model.md} §3.2 规定 11 条）。
     *
     * @return 合法边条数
     */
    public int allowedEdgeCount() {
        return ALLOWED.size();
    }

    /**
     * 合法目标状态集合（不含类型约束，供文档与测试对照）。
     *
     * @param from 起始状态
     * @return 目标状态集合
     */
    public Set<TaskStatus> allowedTargets(TaskStatus from) {
        return ALLOWED.stream()
                .filter(t -> t.from() == from)
                .map(Transition::to)
                .collect(Collectors.toUnmodifiableSet());
    }

    private static boolean isEdge(TaskStatus from, TaskStatus to) {
        return from != null && ALLOWED.contains(new Transition(from, to, null));
    }
}
