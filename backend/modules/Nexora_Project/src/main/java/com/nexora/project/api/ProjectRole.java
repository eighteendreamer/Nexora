package com.nexora.project.api;

/**
 * 项目角色（<strong>跨模块共享的契约类型</strong>）。
 *
 * <p><strong>为什么它在本包（M06 的 {@code api}）而不是 Core</strong>：
 * 「项目角色」是 <strong>M06 的业务概念</strong>——角色有哪几个、等级怎么排，
 * 只有 M06 说了算。把它放进 Core 会把一个业务概念伪装成平台机制
 * （与 {@code JsonbStringTypeHandler} 的情况<strong>相反</strong>：
 * 那个是纯技术机制，进 Core 是对的）。
 *
 * <p><strong>为什么需要共享</strong>：{@link ProjectQueryFacade#projectRoleOf} 返回的是
 * <strong>{@code String}</strong>（M06 的决策 D61：避免「加一个角色值就让大家编译失败」），
 * 因此每个消费模块都要自己把字符串转成可比较的东西。
 * 在本次上提之前，<strong>M06（{@code domain/model}）、M07、M08 各有一份</strong>
 * ——三份的等级顺序一旦漂移，
 * 表现是「在项目页能改、在需求页/任务页不能改」，而<strong>没有任何报错</strong>
 * （{@code 05-permission-matrix.md} §6.2 逐字警告过这一点）。
 *
 * <p>⚠️ <strong>本类是新加的共享版本；M06 的 {@code domain/model/ProjectRole}
 * 与 M07 / M08 的副本<u>尚未</u>迁移到它</strong>——
 * 那次迁移需要改 3 个模块并重跑它们的测试，已登记为跨模块待办。
 * <strong>本次刻意不改动那三处</strong>，以保证零回归风险。
 *
 * <p><strong>与 M06 内部那份的唯一差异</strong>：本类多一个 {@link #NONE}。
 * 内部那份只表达「成员的角色」（拿不到角色就是「没有记录」），
 * 而消费方需要表达「<strong>不是成员，或 M06 返回了我不认识的角色值</strong>」——
 * 这两种情况必须收敛到同一个值，且方向指向更严（见 {@link #fromContractValue}）。
 *
 * <p><strong>等级顺序</strong>：{@code NONE(0) < VIEWER(1) < MEMBER(2) < OWNER(3)}。
 * 与 M06 的 {@code ProjectMembershipPolicy}、M07 / M08 的副本<strong>必须逐字一致</strong>。
 */
public enum ProjectRole {

    /** 项目负责人。 */
    OWNER(3),

    /** 项目成员。 */
    MEMBER(2),

    /** 观察者（只读）。 */
    VIEWER(1),

    /** 不是项目成员，或 M06 返回了未知角色值（<strong>fail-closed 的落点</strong>）。 */
    NONE(0);

    private final int level;

    ProjectRole(int level) {
        this.level = level;
    }

    /**
     * 把 M06 契约里的角色名转成枚举（<strong>未知值 fail-closed</strong>）。
     *
     * <p><strong>这是「M06 的字符串契约 → 消费方的枚举」的唯一转换点</strong>，
     * 因此「未知值怎么办」这个问题只有一处答案。
     *
     * <p>未知值一律当作 {@link #NONE}：若 M06 将来加了 {@code GUEST}，
     * 把它当作 {@code MEMBER} 会<strong>越权</strong>；
     * 当作 {@code NONE} 只是「GUEST 不能操作」（过严，且会立刻被发现）。
     * <strong>失败方向必须指向更严。</strong>
     *
     * @param contractValue M06 返回的角色名，可为 {@code null}（非成员）
     * @return 对应角色；{@code null} 或未知值返回 {@link #NONE}
     */
    public static ProjectRole fromContractValue(String contractValue) {
        if (contractValue == null) {
            return NONE;
        }
        return switch (contractValue) {
            case "OWNER" -> OWNER;
            case "MEMBER" -> MEMBER;
            case "VIEWER" -> VIEWER;
            default -> NONE;
        };
    }

    /**
     * 等级比较（等级越高权限越大）。
     *
     * <p><strong>只有这一处实现</strong>：让「需要成员级别」写成 {@code atLeast(MEMBER)}，
     * 而不是散落各处的 {@code role == OWNER || role == MEMBER}——
     * 后者在新增角色时会漏改其中几处，而漏掉的那一处不会报错，
     * 只会表现为「某个入口忘了拦」。
     *
     * @param required 要求的最低角色
     * @return 本角色等级不低于要求时返回 {@code true}
     */
    public boolean atLeast(ProjectRole required) {
        return this.level >= required.level;
    }

    /**
     * 等级值（供需要显式比较或落库的调用方使用）。
     *
     * @return 等级，{@link #NONE} 为 0
     */
    public int level() {
        return level;
    }
}
