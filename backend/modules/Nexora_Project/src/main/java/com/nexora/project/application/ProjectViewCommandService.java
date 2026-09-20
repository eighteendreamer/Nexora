package com.nexora.project.application;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.project.application.command.SaveProjectViewCommand;
import com.nexora.project.domain.ProjectErrorCode;
import com.nexora.project.domain.event.ProjectViewChangedEvent;
import com.nexora.project.domain.model.ProjectRole;
import com.nexora.project.domain.model.ProjectView;
import com.nexora.project.domain.model.ViewFilter;
import com.nexora.project.domain.model.ViewLayout;
import com.nexora.project.domain.repository.ProjectViewRepository;
import com.nexora.project.infrastructure.ProjectSettings;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 项目视图写用例（新建 / 更新 / 删除）。
 *
 * <p>对应 {@code 04-api-contract.md} §6.2，权限 {@code project:view-config:manage}。
 *
 * <p><strong>视图的权限与其他子资源不同</strong>（§12 的注脚）：视图是<strong>个人的配置</strong>，
 * 它的读可见性由 {@code shared} 决定（私有视图只对 {@code ownerId} 可见），
 * 写由「{@code ownerId} 本人 <strong>或</strong> 项目 {@code OWNER}」决定，
 * <strong>不是</strong>单纯的 {@code ≥ MEMBER}。因此：
 *
 * <table border="1">
 *   <caption>三个动作的阈值</caption>
 *   <tr><th>动作</th><th>要求</th></tr>
 *   <tr><td>新建</td><td>{@code ≥ MEMBER}（任何人都可以建自己的视图）</td></tr>
 *   <tr><td>更新 / 删除</td><td>{@code ownerId} 本人，或项目 {@code OWNER}（含治理者）</td></tr>
 * </table>
 *
 * <p><strong>{@code filter} 只校验「是合法 JSON」+ 长度 ≤ 4096，不解析语义</strong>
 * （决策 D67）：M06 不了解 M08 的字段语义，解析会迫使 M06 依赖 M08。
 * 但<strong>必须校验</strong>——否则前端会拿到一个无法 {@code JSON.parse} 的字符串，
 * 而错误发生在渲染时（离写入很远）。在写入时拒绝，是「错误尽早暴露」的体现。
 *
 * <p><strong>视图上限 100/项目</strong>：超限返回 {@code PROJECT_VIEW_LIMIT_EXCEEDED}。
 */
@Service
public class ProjectViewCommandService {

    /** 审计资源类型。 */
    private static final String RESOURCE_TYPE = "project";

    /** 仅用于把请求里的筛选条件序列化成存储所需的 JSON 文本。 */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final ProjectAccessGuard guard;
    private final ProjectViewRepository viewRepository;
    private final ProjectSettings settings;
    private final AuditEventPublisher auditPublisher;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 构造服务。
     *
     * @param guard          项目访问守卫
     * @param viewRepository 视图仓储
     * @param settings       本模块配置（视图上限）
     * @param auditPublisher 审计发布器
     * @param eventPublisher 领域事件发布器
     */
    public ProjectViewCommandService(
            ProjectAccessGuard guard,
            ProjectViewRepository viewRepository,
            ProjectSettings settings,
            AuditEventPublisher auditPublisher,
            ApplicationEventPublisher eventPublisher) {
        this.guard = guard;
        this.viewRepository = viewRepository;
        this.settings = settings;
        this.auditPublisher = auditPublisher;
        this.eventPublisher = eventPublisher;
    }

    /**
     * 新建视图（归属为当前用户）。
     *
     * @param projectId 项目标识
     * @param command   保存命令
     * @return 新视图标识
     * @throws NexoraException 不可见 / 已归档 / 角色不足 / 超上限 / 布局或筛选非法
     */
    @Transactional
    public long create(long projectId, SaveProjectViewCommand command) {
        ProjectAccessGuard.ProjectAccess access =
                guard.requireWritableProject(projectId, ProjectRole.MEMBER);
        long tenantId = tenantId();
        int limit = settings.viewMaxCount(tenantId);
        long existing = viewRepository.countByProject(tenantId, projectId);
        if (existing >= limit) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_VIEW_LIMIT_EXCEEDED,
                    "项目视图数已达上限 " + limit);
        }
        String ownerId = requireOwnerId();
        ProjectView view = ProjectView.create(
                tenantId,
                projectId,
                command.name(),
                requireLayout(command),
                toFilter(command.filter()),
                command.groupBy(),
                command.sortSpec(),
                Boolean.TRUE.equals(command.shared()),
                ownerId,
                guard.operator());
        ProjectView saved = viewRepository.save(view);
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, "project.view.save",
                String.valueOf(saved.id()), false,
                "projectId=" + projectId + ", name=" + saved.name()
                        + ", asRole=" + access.auditRole());
        publish(projectId, saved.id(), "CREATED");
        return saved.id();
    }

    /**
     * 更新视图（{@code ownerId} 本人或项目 {@code OWNER}）。
     *
     * <p>刻意<strong>不改 {@code ownerId}</strong>：视图归属一旦确定就不应转移——
     * 转移会让「私有视图只对创建者可见」这条规则变得难以解释
     * （原来的创建者会突然看不到自己建的视图）。
     *
     * @param projectId 项目标识
     * @param viewId    视图标识
     * @param command   保存命令
     * @throws NexoraException 不可见 / 已归档 / 角色不足 / 视图不存在 / 参数非法
     */
    @Transactional
    public void update(long projectId, long viewId, SaveProjectViewCommand command) {
        ProjectAccessGuard.ProjectAccess access =
                guard.requireWritableProject(projectId, ProjectRole.MEMBER);
        ProjectView view = requireView(projectId, viewId);
        requireOwnerOrProjectOwner(view, access);
        ProjectView updated = view.updateBasicInfo(
                command.name(),
                requireLayout(command),
                command.filter() == null ? view.filter() : toFilter(command.filter()),
                command.groupBy(),
                command.sortSpec(),
                guard.operator());
        if (command.shared() != null) {
            updated = updated.changeSharing(command.shared(), guard.operator());
        }
        viewRepository.save(updated);
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, "project.view.save",
                String.valueOf(viewId), false,
                "projectId=" + projectId + ", name=" + updated.name()
                        + ", asRole=" + access.auditRole());
        publish(projectId, viewId, "UPDATED");
    }

    /**
     * 删除视图（{@code ownerId} 本人或项目 {@code OWNER}）。
     *
     * @param projectId 项目标识
     * @param viewId    视图标识
     * @throws NexoraException 不可见 / 已归档 / 角色不足 / 视图不存在
     */
    @Transactional
    public void delete(long projectId, long viewId) {
        ProjectAccessGuard.ProjectAccess access =
                guard.requireWritableProject(projectId, ProjectRole.MEMBER);
        ProjectView view = requireView(projectId, viewId);
        requireOwnerOrProjectOwner(view, access);
        viewRepository.delete(tenantId(), projectId, viewId);
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, "project.view.delete",
                String.valueOf(viewId), false,
                "projectId=" + projectId + ", name=" + view.name()
                        + ", asRole=" + access.auditRole());
        publish(projectId, viewId, "DELETED");
    }

    /**
     * 断言调用方是视图创建者或项目 {@code OWNER}。
     *
     * @param view   视图
     * @param access 访问上下文
     * @throws NexoraException 两者都不是
     */
    private void requireOwnerOrProjectOwner(
            ProjectView view, ProjectAccessGuard.ProjectAccess access) {
        boolean owned = view.isOwnedBy(guard.currentUserIdValue().orElse(null));
        // 治理者也走 canActAs(OWNER)：治理者规则（决策 D78）在项目角色判定里只有一处实现
        boolean projectOwner = access.context().canActAs(ProjectRole.OWNER);
        if (!owned && !projectOwner) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_ROLE_INSUFFICIENT,
                    "只能修改或删除自己的视图，或由项目负责人操作");
        }
    }

    /**
     * 按标识取视图。
     *
     * <p>仓储的 {@code findById} <strong>不做可见性过滤</strong>（私有视图的判定需要
     * 「查看者是谁」），因此这里只做「存在性」判定；<strong>不可见与不存在返回同一个
     * 错误码</strong> {@code PROJECT_VIEW_NOT_FOUND}——不泄露存在性（§6.2）。
     *
     * @param projectId 项目标识
     * @param viewId    视图标识
     * @return 视图
     * @throws NexoraException 视图不存在或不属于该项目
     */
    private ProjectView requireView(long projectId, long viewId) {
        return viewRepository.findById(tenantId(), projectId, viewId)
                .orElseThrow(() -> new NexoraException(
                        ProjectErrorCode.PROJECT_VIEW_NOT_FOUND, "视图不存在：" + viewId));
    }

    /**
     * 取视图布局。
     *
     * @param command 保存命令
     * @return 布局
     * @throws NexoraException 布局为空或不在枚举内
     */
    private ViewLayout requireLayout(SaveProjectViewCommand command) {
        ViewLayout layout = command.layout();
        if (layout == null) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_VIEW_LAYOUT_INVALID, "视图布局不能为空");
        }
        return layout;
    }

    /**
     * 把筛选条件序列化成 JSON 文本。
     *
     * @param filter 筛选条件，可为 {@code null}
     * @return 值对象，入参为 {@code null} 时返回 {@code null}
     * @throws NexoraException 序列化失败（理论上不可达：入参已是合法对象图）
     */
    private ViewFilter toFilter(Map<String, Object> filter) {
        if (filter == null) {
            return null;
        }
        try {
            return new ViewFilter(MAPPER.writeValueAsString(filter));
        } catch (JsonProcessingException ex) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_VIEW_FILTER_INVALID,
                    "视图筛选条件无法序列化：" + ex.getOriginalMessage(),
                    ex);
        }
    }

    /**
     * 取当前用户标识作为视图归属。
     *
     * @return 账号标识
     * @throws NexoraException 无法确定当前用户（未登录或标识非法）
     */
    private String requireOwnerId() {
        return guard.currentUserIdValue().orElseThrow(() -> new NexoraException(
                ProjectErrorCode.PROJECT_VIEW_NOT_FOUND,
                "无法确定当前用户，不能创建视图"));
    }

    /**
     * 发布视图变更事件。
     *
     * @param projectId 项目标识
     * @param viewId    视图标识
     * @param action    变更动作
     */
    private void publish(long projectId, long viewId, String action) {
        CommandSupport.publish(
                eventPublisher,
                List.of(new ProjectViewChangedEvent(
                        tenantId(), projectId, viewId, action, Instant.now())));
    }

    /**
     * 当前租户标识。
     *
     * @return 租户标识
     */
    private long tenantId() {
        return guard.tenantId();
    }
}
