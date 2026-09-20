package com.nexora.project.domain.service;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.project.domain.ProjectErrorCode;
import com.nexora.project.domain.model.Project;
import com.nexora.project.domain.model.ProjectAccessContext;
import com.nexora.project.domain.model.ProjectMember;
import com.nexora.project.domain.model.ProjectRole;

/**
 * 项目成员策略。
 *
 * <p><strong>这是项目角色语义的唯一实现处</strong>：任何「什么角色能做什么」的判定
 * 都必须经过本类，禁止在应用服务或控制器里写 {@code role == OWNER} 这类判断。
 * 理由：项目角色的能力定义会随版本演进（例如将来允许 {@code MEMBER} 归档），
 * 散落各处的判断会只改到一部分，而漏掉的那一处<strong>不会报错</strong>，
 * 只会表现为「某个入口忘了拦」。
 *
 * <p><strong>它不产生也不映射任何权限点</strong>（决策 D4）：权限点回答「你能不能使用
 * 『修改项目』这个功能」（横向能力，M03 负责），项目角色回答「你在这个项目里是谁」
 * （纵向身份，本类负责）。两者的关系是 <strong>AND</strong>。
 *
 * <h2>各方法对应的动作</h2>
 *
 * <table border="1">
 *   <caption>角色阈值与动作</caption>
 *   <tr><th>阈值</th><th>动作</th></tr>
 *   <tr><td>{@code requireAtLeast(OWNER)}</td>
 *       <td>管理成员、改项目设置、归档、转移负责人、管理迭代 / 里程碑 / 标签 / 视图、
 *           维护文档链接</td></tr>
 *   <tr><td>{@code requireAtLeast(MEMBER)}</td>
 *       <td>更新自定义字段取值</td></tr>
 *   <tr><td>{@code requireAtLeast(VIEWER)}</td><td>读取项目内容</td></tr>
 * </table>
 *
 * <p><strong>「读」为什么也要过策略</strong>：因为「是不是成员」这件事不能只看数据范围——
 * 数据范围是<strong>收窄</strong>（决定能看见哪些项目），而「不是成员却能看到项目」
 * 在某些数据范围下是<strong>允许</strong>的（如 {@code ALL} 范围的租户管理员）。
 * 因此 {@code VIEWER} 级别只是「读」，不额外要求成员身份——
 * <strong>判定的入口统一，但阈值可以是「无要求」</strong>。
 */
public class ProjectMembershipPolicy {

    /**
     * 断言调用方在项目内至少具备指定角色。
     *
     * <p>治理者（数据范围为 {@code ALL}，决策 D78）视为在所有项目上拥有 {@code OWNER}，
     * 判定逻辑收在 {@link ProjectAccessContext#canActAs(ProjectRole)} 里，
     * 本方法只负责「不满足就抛」。
     *
     * @param context  访问上下文（实际角色 + 是否治理者）
     * @param required 要求的最低角色
     * @throws NexoraException 角色不足
     */
    public void requireAtLeast(ProjectAccessContext context, ProjectRole required) {
        if (!context.canActAs(required)) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_ROLE_INSUFFICIENT,
                    "需要项目角色至少为 " + required + "，当前身份："
                            + context.auditRoleName());
        }
    }

    /**
     * 断言「移除 / 降级后仍有负责人」。
     *
     * <p><strong>必须在事务内、带锁判定</strong>（{@code countActiveOwnersForUpdate}）：
     * 两个请求同时移除仅有的两个负责人时，「先查后写」会让两个请求都读到「当前 2 个」，
     * 于是各移除一个，结果是 0 个负责人且<strong>不报错</strong>。
     *
     * <p><strong>它只拦「通过项目成员操作把负责人减到 0」</strong>，不拦「负责人数量恒 ≥ 1」：
     * 员工离职是外部事件、不可拒绝，此时项目会真的失去最后一个负责人
     * （由订阅方记 WARN + 指标，再由治理者规则提供接管路径，决策 D35 / D78）。
     *
     * @param project          项目（用于错误信息）
     * @param target           被移除 / 被降级的成员，可为 {@code null}（不存在则无需判定）
     * @param activeOwnerCount 当前 {@code ACTIVE} 负责人数量（带锁读出）
     * @throws NexoraException 目标是最后一个 {@code ACTIVE} 负责人
     */
    public void requireNotLastOwner(Project project, ProjectMember target, long activeOwnerCount) {
        if (target == null || !target.isActiveOwner()) {
            // 目标不是「活跃的负责人」，移除 / 降级都不会让负责人数量减少
            return;
        }
        if (activeOwnerCount <= 1) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_LAST_OWNER_REMOVAL,
                    "项目 " + project.id() + " 只剩一个负责人，不能移除或降级；"
                            + "请先指定新的负责人（不做「自动转移给创建者」——"
                            + "那可能把项目交给一个已离职的人）");
        }
    }

    /**
     * 判定角色变更在<strong>结构层面</strong>是否合法。
     *
     * <p>返回 {@code false} 的两种情况：目标角色为空、或角色没有发生变化
     * （「变更」成一个相同的值会让审计里出现无意义的记录）。
     *
     * <p><strong>「最后一个负责人不能被降级」不在这里判定</strong>：它需要跨行统计，
     * 由 {@link #requireNotLastOwner} 在带锁的事务内完成。把「结构合法性」与
     * 「数量约束」分开，是因为前者的答案与数据无关（可以纯单测），
     * 后者必须读库——混在一起会让单测不得不引入仓储。
     *
     * @param from 原角色
     * @param to   目标角色
     * @return 合法返回 {@code true}
     */
    public boolean canChangeRole(ProjectRole from, ProjectRole to) {
        return to != null && from != to;
    }
}
