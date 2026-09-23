package com.nexora.task.domain.model;

import java.util.Objects;

/**
 * 任务操作人上下文：调用者在某个项目上的<strong>身份</strong>
 * （照抄 M07 的 {@code RequirementActor}）。
 *
 * <p>它把「账号标识 / 员工标识 / 项目角色 / 是否治理者」四件事合成一个入参，
 * 让 {@link com.nexora.task.domain.service.TaskAccessPolicy} 与
 * {@link com.nexora.task.domain.service.TaskVerificationPolicy} 的判定
 * 只有一处实现。若把它们拆成四个参数，调用方就可能在某一处忘了传治理者标记——
 * 而那种漏传不会报错，只会表现为「租户管理员莫名其妙 403」。
 *
 * <p><strong>两个标识空间必须分开</strong>（{@code 02-domain-model.md} §2.1）：
 *
 * <table border="1">
 *   <caption>账号标识 vs 员工标识</caption>
 *   <tr><th>字段</th><th>用途</th><th>标识空间</th></tr>
 *   <tr><td>{@code userId}</td>
 *       <td>审计、变更记录的 {@code operator_id}</td>
 *       <td><strong>账号标识</strong>（IAM 用户数字主键的字符串）</td></tr>
 *   <tr><td>{@code employeeId}</td>
 *       <td><strong>四眼原则比对</strong>（与 {@code assigneeEmployeeId} /
 *           {@code verifiedByEmployeeId} 比）</td>
 *       <td><strong>员工标识</strong>（M02 的 {@code employee.id}）</td></tr>
 * </table>
 *
 * <p>两者<strong>不能互相推导</strong>（员工可能没有账号，账号可能不属于任何员工）。
 * 若拿 {@code userId} 与「当前操作人的员工 id」比对，<strong>会永不相等或错误相等</strong>，
 * 而这类错误不会报错，只表现为「四眼原则失效」。
 *
 * <p><strong>治理者规则继承自 M06</strong>（M06 的决策 D78）：数据范围为 {@code ALL}
 * 的调用方在项目内等同 {@code OWNER}。唯一例外是四眼原则——
 * 治理者<strong>不豁免</strong>内控规则（{@code 02-domain-model.md} §3.5）。
 *
 * @param userId      账号标识（IAM 用户主键的字符串形式），可为 {@code null}（未登录场景）
 * @param employeeId  员工标识，可为 {@code null}（没有员工档案，如平台管理员代建）
 * @param projectRole 在该项目内的角色
 * @param governor    是否为治理者（数据范围为 {@code ALL}）
 */
public record TaskActor(
        String userId,
        Long employeeId,
        ProjectRole projectRole,
        boolean governor) {

    /**
     * 构造操作人并归一。
     *
     * @throws NullPointerException 角色为空
     */
    public TaskActor {
        Objects.requireNonNull(projectRole, "项目角色不能为空（非成员请传 ProjectRole.NONE）");
    }

    /**
     * 非成员且非治理者。
     *
     * @param userId     账号标识，可为 {@code null}
     * @param employeeId 员工标识，可为 {@code null}
     * @return 操作人上下文
     */
    public static TaskActor anonymous(String userId, Long employeeId) {
        return new TaskActor(userId, employeeId, ProjectRole.NONE, false);
    }

    /**
     * 由「实际角色 + 治理者标记」构造。
     *
     * @param userId      账号标识，可为 {@code null}
     * @param employeeId  员工标识，可为 {@code null}
     * @param projectRole 实际项目角色
     * @param governor    是否为治理者
     * @return 操作人上下文
     */
    public static TaskActor of(
            String userId, Long employeeId, ProjectRole projectRole, boolean governor) {
        return new TaskActor(userId, employeeId, projectRole, governor);
    }

    /**
     * 系统操作人（无当前用户，如定时任务、事件处理）。
     *
     * <p>{@code auditRoleName()} 返回 {@code SYSTEM}，与库层
     * {@code ck_task_change_log_as_role} 允许的 {@code SYSTEM} 一致。
     *
     * @return 系统操作人
     */
    public static TaskActor system() {
        return new TaskActor("system", null, ProjectRole.NONE, false);
    }

    /**
     * 审计与变更记录里的身份名。
     *
     * <p>审计里只有「谁做了什么」看不出「他凭什么能做」——排查时无法区分
     * 「他是项目 OWNER」与「他是租户管理员」。因此写操作必须把本值写进
     * {@code detail.asRole}，与 {@code task_change_log.as_role} 同源。
     *
     * @return {@code SYSTEM} / {@code GOVERNOR} / {@code OWNER} / {@code MEMBER} /
     *         {@code VIEWER} / {@code NONE}
     */
    public String auditRoleName() {
        if ("system".equals(userId)) {
            return AsRole.SYSTEM.name();
        }
        return governor ? AsRole.GOVERNOR.name() : projectRole.name();
    }
}
