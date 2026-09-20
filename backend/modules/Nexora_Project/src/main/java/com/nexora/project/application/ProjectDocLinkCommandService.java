package com.nexora.project.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.project.application.command.SaveProjectDocLinkCommand;
import com.nexora.project.domain.ProjectErrorCode;
import com.nexora.project.domain.model.DocLinkUrl;
import com.nexora.project.domain.model.ProjectDocLink;
import com.nexora.project.domain.model.ProjectRole;
import com.nexora.project.domain.repository.ProjectDocLinkRepository;
import com.nexora.project.infrastructure.ProjectSettings;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 项目文档链接写用例（新建 / 更新 / 删除）。
 *
 * <p>对应 {@code 04-api-contract.md} §8，权限 {@code project:update} +
 * 项目角色 {@code ≥ MEMBER}（文档链接是项目的<strong>附属元数据</strong>，
 * 与「改项目描述」同级，因此复用 {@code project:update} 而不是单独立权限点）。
 *
 * <p><strong>本聚合刻意不发领域事件</strong>（决策 D94）：{@code url} 可能含预签名参数
 * （如对象存储的临时令牌），事件会被日志记录，<strong>写入即泄露</strong>；
 * 且 M07/M08 不需要知道项目的文档链接变了。若将来需要，事件只带 {@code docLinkId}，
 * 不带 {@code url}。
 *
 * <p><strong>协议白名单（{@code http} / {@code https}）由领域值对象
 * {@link DocLinkUrl} 在构造时强制</strong>，库层另有
 * {@code ck_project_doc_link_url_scheme} 兜底：{@code url} 是本模块<strong>唯一</strong>
 * 会输出成可点击链接的数据，把安全约定变成「构造即校验」比「渲染时过滤」可靠得多
 * ——渲染点会随界面增加而增加，而构造点只有一个。
 */
@Service
public class ProjectDocLinkCommandService {

    /** 审计资源类型。 */
    private static final String RESOURCE_TYPE = "project";

    private final ProjectAccessGuard guard;
    private final ProjectDocLinkRepository docLinkRepository;
    private final ProjectSettings settings;
    private final AuditEventPublisher auditPublisher;

    /**
     * 构造服务。
     *
     * @param guard             项目访问守卫
     * @param docLinkRepository 文档链接仓储
     * @param settings          本模块配置（链接上限）
     * @param auditPublisher    审计发布器
     */
    public ProjectDocLinkCommandService(
            ProjectAccessGuard guard,
            ProjectDocLinkRepository docLinkRepository,
            ProjectSettings settings,
            AuditEventPublisher auditPublisher) {
        this.guard = guard;
        this.docLinkRepository = docLinkRepository;
        this.settings = settings;
        this.auditPublisher = auditPublisher;
    }

    /**
     * 新建文档链接。
     *
     * @param projectId 项目标识
     * @param command   保存命令
     * @return 新链接标识
     * @throws NexoraException 不可见 / 已归档 / 角色不足 / 超上限 / URL 非法
     */
    @Transactional
    public long create(long projectId, SaveProjectDocLinkCommand command) {
        ProjectAccessGuard.ProjectAccess access =
                guard.requireWritableProject(projectId, ProjectRole.MEMBER);
        long tenantId = tenantId();
        int limit = settings.docLinkMaxCount(tenantId);
        long existing = docLinkRepository.countByProject(tenantId, projectId);
        if (existing >= limit) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_DOC_LINK_LIMIT_EXCEEDED,
                    "项目文档链接数已达上限 " + limit);
        }
        ProjectDocLink link = ProjectDocLink.create(
                tenantId,
                projectId,
                command.title(),
                new DocLinkUrl(command.url()),
                sortOrderOf(command),
                guard.operator());
        ProjectDocLink saved = docLinkRepository.save(link);
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, "project.doc-link.save",
                String.valueOf(saved.id()), false,
                "projectId=" + projectId + ", title=" + saved.title()
                        + ", asRole=" + access.auditRole());
        return saved.id();
    }

    /**
     * 更新文档链接（标题 / 地址 / 排序）。
     *
     * @param projectId 项目标识
     * @param linkId    链接标识
     * @param command   保存命令
     * @throws NexoraException 不可见 / 已归档 / 角色不足 / 链接不存在 / URL 非法
     */
    @Transactional
    public void update(long projectId, long linkId, SaveProjectDocLinkCommand command) {
        ProjectAccessGuard.ProjectAccess access =
                guard.requireWritableProject(projectId, ProjectRole.MEMBER);
        ProjectDocLink link = requireLink(projectId, linkId);
        ProjectDocLink updated = link.updateBasicInfo(
                command.title(),
                new DocLinkUrl(command.url()),
                command.sortOrder() == null ? link.sortOrder() : command.sortOrder(),
                guard.operator());
        docLinkRepository.save(updated);
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, "project.doc-link.save",
                String.valueOf(linkId), false,
                "projectId=" + projectId + ", title=" + updated.title()
                        + ", asRole=" + access.auditRole());
    }

    /**
     * 删除文档链接。
     *
     * @param projectId 项目标识
     * @param linkId    链接标识
     * @throws NexoraException 不可见 / 已归档 / 角色不足 / 链接不存在
     */
    @Transactional
    public void delete(long projectId, long linkId) {
        ProjectAccessGuard.ProjectAccess access =
                guard.requireWritableProject(projectId, ProjectRole.MEMBER);
        ProjectDocLink link = requireLink(projectId, linkId);
        docLinkRepository.delete(tenantId(), projectId, linkId);
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, "project.doc-link.delete",
                String.valueOf(linkId), false,
                "projectId=" + projectId + ", title=" + link.title()
                        + ", asRole=" + access.auditRole());
    }

    /**
     * 按标识取文档链接。
     *
     * @param projectId 项目标识
     * @param linkId    链接标识
     * @return 链接
     * @throws NexoraException 链接不存在或不属于该项目
     */
    private ProjectDocLink requireLink(long projectId, long linkId) {
        return docLinkRepository.findById(tenantId(), projectId, linkId)
                .orElseThrow(() -> new NexoraException(
                        ProjectErrorCode.PROJECT_DOC_LINK_NOT_FOUND,
                        "文档链接不存在：" + linkId));
    }

    /**
     * 取排序序号，缺省为 0。
     *
     * @param command 保存命令
     * @return 排序序号
     */
    private int sortOrderOf(SaveProjectDocLinkCommand command) {
        return command.sortOrder() == null ? 0 : command.sortOrder();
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
