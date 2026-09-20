package com.nexora.project.domain.model;

/**
 * 项目访问上下文：调用者在某个项目里的<strong>身份</strong>。
 *
 * <p>它把「实际项目角色」与「是否治理者」两件事合成一个入参，
 * 让 {@link com.nexora.project.domain.service.ProjectMembershipPolicy} 的判定只有一处实现。
 * 若把两者拆成两个参数，调用方就可能在某一处忘了传治理者标记——
 * 而那种漏传不会报错，只会表现为「租户管理员莫名其妙 403」。
 *
 * <p><strong>治理者规则（决策 D78）</strong>：数据范围为 {@code ALL} 的调用方视为在
 * <strong>所有</strong>项目上拥有 {@code OWNER}。它必须存在，否则会有两处死锁：
 *
 * <pre>
 * 死锁一：租户管理员看得见、改不了、也加不进自己
 *   不是成员 → requireAtLeast(OWNER) 拒绝
 *     → 想加自己为成员？加成员也要求 ≥ OWNER → 拒绝 → 无路可走
 *
 * 死锁二：唯一负责人离职后项目无人能管
 *   唯一 OWNER 离职 → 成员置 INACTIVE（离职不可拒绝）
 *     → 0 个 ACTIVE OWNER → 无人能改成员 / 归档 / 转移负责人 → 项目永久冻结
 * </pre>
 *
 * <p><strong>为什么用 {@code ALL} 而不是「有某个权限点」</strong>：权限点只回答
 * 「能不能用这个功能」。若用「有 {@code project:member:manage} 就是治理者」，
 * 那 {@code TENANT_ADMIN} 会在所有项目上成为 OWNER，包括他本不该介入的项目；
 * 而 {@code ALL} 数据范围的语义本身就是「本租户全部数据」，把可见性升级为身份是自然的。
 *
 * <p><strong>{@code ORGANIZATION} 数据范围不享受同样待遇</strong>：它只声明「某些企业的项目」，
 * 语义是<strong>收窄</strong>而非全权。给它隐式 OWNER 会让「企业项目管理员」
 * 变成「企业项目所有者」——权限放大。
 *
 * @param actualRole 实际项目角色；不是成员或成员已 {@code INACTIVE} 时为 {@code null}
 * @param governor   是否为治理者（数据范围为 {@code ALL}）
 */
public record ProjectAccessContext(ProjectRole actualRole, boolean governor) {

    /**
     * 由成员关系构造上下文。
     *
     * <p><strong>{@code INACTIVE} 成员一律视为非成员</strong>（领域不变式 4）：
     * 离职 / 被移除的人不应再有任何项目内身份。把这个判断收在这里，
     * 调用方就不需要（也无法）自己判断成员状态。
     *
     * @param member 成员记录，可为 {@code null}（表示不是成员）
     * @return 访问上下文
     */
    public static ProjectAccessContext of(ProjectMember member) {
        if (member == null || !member.isActive()) {
            return anonymous();
        }
        return new ProjectAccessContext(member.role(), false);
    }

    /**
     * 由「实际角色 + 治理者标记」构造。
     *
     * @param actualRole 实际项目角色，可为 {@code null}
     * @param governor   是否为治理者
     * @return 访问上下文
     */
    public static ProjectAccessContext of(ProjectRole actualRole, boolean governor) {
        return new ProjectAccessContext(actualRole, governor);
    }

    /**
     * 非成员（且非治理者）。
     *
     * @return 访问上下文
     */
    public static ProjectAccessContext anonymous() {
        return new ProjectAccessContext(null, false);
    }

    /**
     * 项目治理者（数据范围为 {@code ALL}）。
     *
     * <p>方法名<strong>不叫</strong> {@code governor()}：record 组件 {@code governor}
     * 已经占用了那个名字作为访问器，同名静态方法与访问器只能存在一个
     * （编译期直接报「存取方法返回类型必须与记录组件匹配」）。
     * 用 {@code asGovernor()} 也顺带把「这是一个构造入口」和「这是取值」区分开。
     *
     * @return 访问上下文
     */
    public static ProjectAccessContext asGovernor() {
        return new ProjectAccessContext(null, true);
    }

    /**
     * 是否具备指定级别。
     *
     * @param required 要求的最低角色
     * @return 治理者恒为 {@code true}；否则按实际角色比较等级
     */
    public boolean canActAs(ProjectRole required) {
        return governor || (actualRole != null && actualRole.atLeast(required));
    }

    /**
     * 审计用的身份名（决策 D79）。
     *
     * <p>审计里只有「谁做了什么」看不出「他凭什么能做」——排查时无法区分
     * 「他是项目 OWNER」与「他是租户管理员」。因此写操作必须把本值写进
     * {@code detail.asRole}。
     *
     * <p>用字符串而不是布尔：将来可能出现第三种身份（如「项目模板创建者」），
     * 字符串更好扩展；且 {@code asRole = true} 这种审计内容没人看得懂。
     *
     * @return {@code GOVERNOR} / {@code OWNER} / {@code MEMBER} / {@code VIEWER} / {@code NONE}
     */
    public String auditRoleName() {
        if (governor) {
            return "GOVERNOR";
        }
        return actualRole == null ? "NONE" : actualRole.name();
    }
}
