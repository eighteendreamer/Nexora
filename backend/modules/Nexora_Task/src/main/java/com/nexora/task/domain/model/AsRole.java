package com.nexora.task.domain.model;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 变更记录里的操作人身份名（5 值，与库层 {@code ck_task_change_log_as_role} 一致）。
 *
 * <p>{@code 02-domain-model.md} §13 把它列为值对象（{@code AsRole}）。
 * M07 的 {@code RequirementChangeLog} 把 {@code asRole} 存为 {@code String}——
 * 本模块改成枚举，理由是 {@code 09-test-plan.md} §3.5 要
 * <strong>逐行断言「枚举取值集合 == 库层 CHECK 的 IN 列表」</strong>：
 * 用枚举让这条断言可以直接写成 {@code values()} 的比对，
 * 而不是维护一份容易漂移的字符串常量集合。
 *
 * <p><strong>{@code GOVERNOR} 的含义</strong>（{@code 02-domain-model.md} §3.5）：
 * 数据范围为 {@code ALL} 的调用方在项目内被视作隐式 {@code OWNER}。
 * 审计里只有「谁做了什么」看不出「他凭什么能做」——因此必须记下
 * 「他是治理者」而不是「他是 OWNER」。
 *
 * <p><strong>刻意不含 {@code NONE}</strong>：{@link TaskActor#auditRoleName()} 对
 * 「非成员且非治理者」返回 {@code NONE}，而写路径要求 ≥ {@code MEMBER} 或治理者，
 * 因此 {@code NONE} 不应出现在变更记录里。若出现，说明某个写路径绕过了
 * {@link com.nexora.task.domain.service.TaskAccessPolicy}——{@link TaskChangeLog}
 * 会<strong>直接拒绝</strong>，让它以清晰的领域错误暴露，而不是撞上库层 CHECK。
 */
public enum AsRole {

    /** 项目负责人。 */
    OWNER,

    /** 项目成员。 */
    MEMBER,

    /** 观察者（只读）。 */
    VIEWER,

    /** 治理者（数据范围为 {@code ALL}）。 */
    GOVERNOR,

    /** 系统操作（无当前用户，如定时任务、事件处理）。 */
    SYSTEM;

    /**
     * 库层允许的全部取值名（供一致性断言使用）。
     *
     * @return 取值名集合
     */
    public static Set<String> names() {
        return Arrays.stream(values()).map(Enum::name).collect(Collectors.toUnmodifiableSet());
    }
}
