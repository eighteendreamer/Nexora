package com.nexora.requirement.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.api.EmployeeSnapshot;
import com.nexora.requirement.application.command.AddRequirementCommentCommand;
import com.nexora.requirement.application.query.RequirementCommentView;
import com.nexora.requirement.domain.RequirementErrorCode;
import com.nexora.requirement.domain.event.RequirementCommentAddedEvent;
import com.nexora.requirement.domain.model.CommentContent;
import com.nexora.requirement.domain.model.ProjectRole;
import com.nexora.requirement.domain.model.Requirement;
import com.nexora.requirement.domain.model.RequirementActor;
import com.nexora.requirement.domain.model.RequirementComment;
import com.nexora.requirement.domain.repository.RequirementCommentRepository;
import com.nexora.requirement.infrastructure.OrganizationFacadeAdapter;
import com.nexora.requirement.infrastructure.RequirementSettings;
import java.time.Instant;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 需求评论写用例（添加 / 删除）。
 *
 * <p>对应 {@code 04-api-contract.md} §6.2 / §6.3，审计动作见
 * {@code 01-module-design.md} §10（{@code requirement.comment.add} / {@code .delete}，
 * 均为非高危）。
 *
 * <p><strong>终态需求仍可评论（决策 D66）</strong>：{@code DONE} / {@code CANCELLED}
 * 是<strong>状态</strong>而不是<strong>冻结</strong>。「这条需求取消了，但我们讨论一下
 * 为什么」是合理场景。评论与附件是<strong>协作痕迹</strong>，不属于需求本身的字段——
 * 受终态限制的是 {@code PATCH} / {@code move} / 状态流转 / 自定义字段。
 *
 * <p><strong>但项目归档仍然拦住评论</strong>：M06 的归档语义是「项目内容只读」，
 * 它与需求的终态是两件事。因此两个写入口都走
 * {@code requireWritableRequirement} / {@code requireProjectNotArchived}，
 * 归档项目下的评论与附件一并被拒（409 {@code REQUIREMENT_PROJECT_ARCHIVED}）。
 *
 * <p><strong>删除评论的权限是三选一</strong>（契约 §6.3）：评论作者本人、
 * 项目角色 {@code ≥ OWNER}、或治理者。因此这里<strong>不能</strong>用
 * {@code requireWritableRequirement(…, OWNER)}——那会把「作者删自己的评论」一并拒掉。
 * 判定顺序是先「读得到这条需求」（404 语义），再判归属（403 语义），
 * 与 {@code REQUIREMENT_NOT_FOUND} 同时表达「不存在」与「不可见」的取舍一致。
 */
@Service
public class RequirementCommentCommandService {

    /** 审计资源类型。 */
    private static final String RESOURCE_TYPE = "requirement";

    private final RequirementAccessGuard guard;
    private final RequirementCommentRepository commentRepository;
    private final OrganizationFacadeAdapter organizationAdapter;
    private final RequirementSettings settings;
    private final AuditEventPublisher auditPublisher;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 构造服务。
     *
     * @param guard               需求访问守卫
     * @param commentRepository   评论仓储
     * @param organizationAdapter M02 适配器（返回视图里的作者姓名）
     * @param settings            本模块配置（评论长度上限）
     * @param auditPublisher      审计发布器
     * @param eventPublisher      领域事件发布器
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public RequirementCommentCommandService(
            RequirementAccessGuard guard,
            RequirementCommentRepository commentRepository,
            OrganizationFacadeAdapter organizationAdapter,
            RequirementSettings settings,
            AuditEventPublisher auditPublisher,
            ApplicationEventPublisher eventPublisher) {
        this.guard = guard;
        this.commentRepository = commentRepository;
        this.organizationAdapter = organizationAdapter;
        this.settings = settings;
        this.auditPublisher = auditPublisher;
        this.eventPublisher = eventPublisher;
    }

    /**
     * 添加评论（权限 {@code requirement:comment}）。
     *
     * <p>父评论的三条校验缺一不可：
     *
     * <table border="1">
     *   <caption>父评论校验</caption>
     *   <tr><th>场景</th><th>错误</th><th>理由</th></tr>
     *   <tr><td>不存在</td><td>404 {@code REQUIREMENT_COMMENT_NOT_FOUND}</td>
     *       <td>与「不可见」同一取舍——返回 403 会确认「这个 id 存在」</td></tr>
     *   <tr><td>属于别的需求</td><td>404 {@code REQUIREMENT_COMMENT_NOT_FOUND}</td>
     *       <td>跨需求的父子关系会让「回复」出现在看不见的另一条需求下</td></tr>
     *   <tr><td>本身就是回复</td><td>400</td>
     *       <td>契约 §6.2：回复<strong>只能挂顶层评论</strong>（一级回复），
     *           否则会形成任意深度的对话树，前端渲染与通知都无法收口</td></tr>
     * </table>
     *
     * <p><strong>删除过的父评论不允许挂新回复</strong>：软删除的评论在列表里不展示，
     * 挂上去的回复会变成一条<strong>永远看不到的孤儿</strong>。
     *
     * @param requirementId 需求标识
     * @param command       添加评论命令
     * @return 新评论读模型（{@code replies} 为空）
     * @throws NexoraException 不可见（404）／已归档（409）／角色不足（403）／
     *                         内容非法（400）／父评论非法（400/404/409）／依赖不可用（503）
     */
    @Transactional
    public RequirementCommentView add(long requirementId, AddRequirementCommentCommand command) {
        long tenantId = guard.tenantId();
        String operator = guard.operator();
        if (command == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "评论请求不能为空");
        }
        RequirementAccessGuard.RequirementAccess access =
                guard.requireWritableRequirement(requirementId, ProjectRole.MEMBER);

        CommentContent content = new CommentContent(command.content());
        requireWithinConfiguredLength(tenantId, content);

        Long parentCommentId = command.parentCommentId();
        if (parentCommentId != null) {
            requireTopLevelParent(tenantId, requirementId, parentCommentId);
        }

        RequirementComment saved = commentRepository.insert(
                RequirementComment.create(
                        tenantId, requirementId, content, parentCommentId, operator));

        CommandSupport.audit(
                auditPublisher,
                RESOURCE_TYPE,
                "requirement.comment.add",
                String.valueOf(requirementId),
                false,
                // 只记「评论了」这个事实与父子关系，**不含内容**：评论可能含敏感信息
                "commentId=" + saved.id() + ", parentCommentId=" + parentCommentId
                        + ", asRole=" + access.auditRole());
        // 提及（@）用户不在本轮范围内：契约 §6.2 没有提及解析，
        // 领域事件的 mentionedUserIds 传空列表而不是猜一组 id
        CommandSupport.publish(
                eventPublisher,
                List.of(new RequirementCommentAddedEvent(
                        tenantId,
                        requirementId,
                        saved.id(),
                        parentCommentId,
                        List.of(),
                        operator,
                        Instant.now())));
        return new RequirementCommentView(
                saved.id(),
                saved.content().value(),
                saved.parentCommentId(),
                saved.createdBy(),
                nameOfUser(tenantId, saved.createdBy()),
                saved.isDeleted(),
                saved.createdAt(),
                List.of());
    }

    /**
     * 删除评论（软删除，权限 {@code requirement:comment:delete}）。
     *
     * <p>允许的三类调用方：评论作者本人、项目角色 {@code ≥ OWNER}、治理者。
     * <strong>不需要二次确认</strong>（契约 §6.3）：它是软删除，运维可以从库里
     * 把 {@code deleted_at} 改回 {@code NULL}；而「项目 OWNER 能删他人评论」是
     * 清理不当内容（人身攻击、泄露的信息）的必要手段。
     *
     * <p><strong>重复删除返回 409</strong> 而不是「静默成功」：仓储的
     * {@code softDelete} 带 {@code deleted_at IS NULL} 条件，影响 0 行；
     * 把 0 行当成功会让「我以为删了但其实早就删了」与「我删了」无法区分。
     *
     * @param requirementId 需求标识
     * @param commentId     评论标识
     * @throws NexoraException 不可见（404）／已归档（409）／无删除权限（403）／
     *                         评论不存在或属于别的需求（404）／评论已删除（409）
     */
    @Transactional
    public void delete(long requirementId, long commentId) {
        long tenantId = guard.tenantId();
        String operator = guard.operator();
        Requirement requirement = guard.requireVisibleRequirement(requirementId);
        guard.requireProjectNotArchived(requirement);
        // 这是**授权**判定（「作者本人 或 ≥ OWNER 或治理者」），必须用写路径的严格解析：
        // 用 actorOf 会在 M02 故障时把「无法判定角色」静默读成 NONE，
        // 于是「OWNER 删别人的评论」被报成 403 而不是依赖不可用（503）。
        RequirementActor actor = guard.requireActorOf(requirement);

        RequirementComment comment = commentRepository.findById(tenantId, commentId)
                .filter(found -> found.requirementId() == requirementId)
                .orElseThrow(() -> new NexoraException(
                        RequirementErrorCode.REQUIREMENT_COMMENT_NOT_FOUND,
                        "评论不存在或不属于该需求：" + commentId));
        if (comment.isDeleted()) {
            throw deleted(commentId);
        }
        boolean isAuthor = operator != null && !operator.isBlank()
                && operator.equals(comment.createdBy());
        boolean privileged = actor.governor()
                || actor.projectRole().atLeast(ProjectRole.OWNER);
        if (!isAuthor && !privileged) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_PROJECT_ROLE_INSUFFICIENT,
                    "只有评论作者本人、项目负责人或治理者可以删除评论");
        }

        if (commentRepository.softDelete(tenantId, commentId, operator, Instant.now()) == 0) {
            throw deleted(commentId);
        }
        CommandSupport.audit(
                auditPublisher,
                RESOURCE_TYPE,
                "requirement.comment.delete",
                String.valueOf(requirementId),
                false,
                // 含被删评论的 id，**不含内容**（内容可能含敏感信息）
                "commentId=" + commentId + ", asRole=" + actor.auditRoleName());
    }

    /**
     * 校验父评论：必须存在、属于同一条需求、且是顶层评论。
     *
     * @param tenantId         租户标识
     * @param requirementId    需求标识
     * @param parentCommentId  父评论标识
     * @throws NexoraException 不存在或跨需求（404）／本身是回复（400）／已删除（409）
     */
    private void requireTopLevelParent(
            long tenantId, long requirementId, long parentCommentId) {
        RequirementComment parent = commentRepository.findById(tenantId, parentCommentId)
                .filter(found -> found.requirementId() == requirementId)
                .orElseThrow(() -> new NexoraException(
                        RequirementErrorCode.REQUIREMENT_COMMENT_NOT_FOUND,
                        "父评论不存在或不属于该需求：" + parentCommentId));
        if (parent.isDeleted()) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_COMMENT_DELETED,
                    "父评论已删除，不能在其下新增回复：" + parentCommentId);
        }
        if (!parent.isTopLevel()) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "只能回复顶层评论（本模块只支持一级回复）：" + parentCommentId);
        }
    }

    /**
     * 断言评论长度不超过租户配置的上限。
     *
     * <p>领域值对象的 {@code MAX_LENGTH} 是<strong>绝对上限</strong>
     * （库层 {@code varchar(4000)} 对应），配置只能把它调<strong>小</strong>。
     * 配置调大时以领域上限为准——否则会出现「校验通过但插入时被库层拒绝」。
     *
     * @param tenantId 租户标识
     * @param content  评论内容
     * @throws NexoraException 超过配置上限（400）
     */
    private void requireWithinConfiguredLength(long tenantId, CommentContent content) {
        int configured = settings.commentMaxLength(tenantId);
        int limit = configured > 0 ? Math.min(configured, CommentContent.MAX_LENGTH)
                : CommentContent.MAX_LENGTH;
        if (content.value().length() > limit) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "评论内容长度不能超过 " + limit + "，实际：" + content.value().length());
        }
    }

    /**
     * 按账号解析员工姓名（不可用时返回 {@code null}）。
     *
     * @param tenantId 租户标识
     * @param userId   账号标识，可为 {@code null}
     * @return 姓名；不可用或不存在时为 {@code null}
     */
    private String nameOfUser(long tenantId, String userId) {
        return organizationAdapter.findEmployeeByUserIdQuietly(tenantId, userId)
                .map(EmployeeSnapshot::name)
                .orElse(null);
    }

    /**
     * 构造「评论已删除」异常。
     *
     * @param commentId 评论标识
     * @return 异常
     */
    private NexoraException deleted(long commentId) {
        return new NexoraException(
                RequirementErrorCode.REQUIREMENT_COMMENT_DELETED,
                "评论已删除：" + commentId);
    }
}
