package com.nexora.task.domain.model;

/**
 * M08 视角下的项目角色（<strong>与 M06 的枚举刻意不是同一个类型</strong>，
 * 照抄 M07 的 {@code ProjectRole}）。
 *
 * <p>M06 的 {@code ProjectQueryFacade.projectRoleOf(...)} 返回
 * <strong>{@code String}</strong> 而不是枚举（M06 的决策 D61，理由：
 * 「M08 因为 M06 加了一个角色值而编译失败是不必要的耦合」）。
 * M08 尊重这个决定：自己定义枚举，并由
 * {@link #fromContractValue(String)} 做转换。
 *
 * <p><strong>未知值一律当作 {@link #NONE}</strong>（fail-closed）：
 * 若 M06 将来加了 {@code GUEST} 角色，把它当作 {@code MEMBER} 会<strong>越权</strong>；
 * 当作 {@code NONE} 只是「GUEST 不能操作任务」（过严，且会立刻被发现）。
 * <strong>失败方向必须指向更严。</strong>
 *
 * <p>{@code NONE} 表示「不是项目成员」（{@code projectRoleOf} 返回空）。
 * 它排在最末，等级 0——{@code atLeast(VIEWER)} 对它返回 {@code false}。
 */
public enum ProjectRole {

    /** 项目负责人。 */
    OWNER(3),

    /** 项目成员。 */
    MEMBER(2),

    /** 观察者（只读）。 */
    VIEWER(1),

    /** 不是项目成员（或 M06 返回了未知角色值）。 */
    NONE(0);

    private final int level;

    ProjectRole(int level) {
        this.level = level;
    }

    /**
     * 把 M06 契约里的角色名转成 M08 的枚举（<strong>未知值 fail-closed</strong>）。
     *
     * <p>这是「M06 的字符串契约 → M08 的枚举」的<strong>唯一</strong>转换点，
     * 因此「未知值怎么办」这个问题只有一处答案。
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
     * 而不是散落各处的 {@code role == OWNER || role == MEMBER}——后者在新增角色时
     * 会漏改其中几处，而漏掉的那一处不会报错，只会表现为「某个入口忘了拦」。
     *
     * @param required 要求的最低角色
     * @return 本角色等级不低于要求时返回 {@code true}
     */
    public boolean atLeast(ProjectRole required) {
        return this.level >= required.level;
    }
}
