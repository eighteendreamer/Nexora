package com.nexora.project.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.project.application.command.SaveProjectLabelCommand;
import com.nexora.project.domain.ProjectErrorCode;
import com.nexora.project.domain.event.ProjectLabelChangedEvent;
import com.nexora.project.domain.model.LabelCode;
import com.nexora.project.domain.model.LabelColor;
import com.nexora.project.domain.model.ProjectLabel;
import com.nexora.project.domain.model.ProjectRole;
import com.nexora.project.domain.repository.ProjectLabelRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 项目标签写用例（新建 / 更新 / 删除）。
 *
 * <p>对应 {@code 04-api-contract.md} §6.1，权限 {@code project:label:manage} +
 * 项目角色 {@code ≥ MEMBER}。
 *
 * <p><strong>标签是项目内私有的</strong>（决策 D29）：编码只在<strong>项目内</strong>唯一，
 * 「项目 A 的 {@code high}」与「项目 B 的 {@code high}」是两个不同的标签。
 * 强行共享会制造歧义——项目 A 的「紧急」是线上事故，项目 B 的「紧急」是客户投诉。
 *
 * <p><strong>编码创建后不可改</strong>：它会被 M08 引用，改名会断链
 * （与项目编码不可变更同一理由）。
 *
 * <p><strong>删除标签不检查 M08 是否引用</strong>：依赖方向禁止 M06 读 M08。
 * M08 应订阅 {@code ProjectLabelChangedEvent} 并自行告警——与 M04 的
 * {@code MenuCatalogChangedEvent} → M03 同一模式：
 * <strong>「我改了定义」由我通知，「你引用的东西没了」由你判断</strong>。
 */
@Service
public class ProjectLabelCommandService {

    /** 审计资源类型。 */
    private static final String RESOURCE_TYPE = "project";

    private final ProjectAccessGuard guard;
    private final ProjectLabelRepository labelRepository;
    private final AuditEventPublisher auditPublisher;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 构造服务。
     *
     * @param guard           项目访问守卫
     * @param labelRepository 标签仓储
     * @param auditPublisher  审计发布器
     * @param eventPublisher  领域事件发布器
     */
    public ProjectLabelCommandService(
            ProjectAccessGuard guard,
            ProjectLabelRepository labelRepository,
            AuditEventPublisher auditPublisher,
            ApplicationEventPublisher eventPublisher) {
        this.guard = guard;
        this.labelRepository = labelRepository;
        this.auditPublisher = auditPublisher;
        this.eventPublisher = eventPublisher;
    }

    /**
     * 新建标签。
     *
     * @param projectId 项目标识
     * @param command   保存命令
     * @return 新标签标识
     * @throws NexoraException 不可见 / 已归档 / 角色不足 / 编码重复 / 颜色非法
     */
    @Transactional
    public long create(long projectId, SaveProjectLabelCommand command) {
        ProjectAccessGuard.ProjectAccess access =
                guard.requireWritableProject(projectId, ProjectRole.MEMBER);
        long tenantId = tenantId();
        LabelCode code = new LabelCode(command.code());
        if (labelRepository.existsByCode(tenantId, projectId, code, null)) {
            // 库层 uk_project_label 是最终保证；这里先拦一次是为了给出可读的错误码
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_LABEL_CODE_DUPLICATE,
                    "标签编码在该项目内已存在：" + code.value());
        }
        ProjectLabel label = ProjectLabel.create(
                tenantId,
                projectId,
                code,
                command.name(),
                colorOf(command),
                sortOrderOf(command),
                guard.operator());
        ProjectLabel saved = labelRepository.save(label);
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, "project.label.save",
                String.valueOf(saved.id()), false,
                "projectId=" + projectId + ", code=" + code.value()
                        + ", asRole=" + access.auditRole());
        publish(projectId, saved.id(), "CREATED");
        return saved.id();
    }

    /**
     * 更新标签（名称 / 颜色 / 排序）。
     *
     * @param projectId 项目标识
     * @param labelId   标签标识
     * @param command   保存命令
     * @throws NexoraException 不可见 / 已归档 / 角色不足 / 标签不存在 / 颜色非法
     */
    @Transactional
    public void update(long projectId, long labelId, SaveProjectLabelCommand command) {
        ProjectAccessGuard.ProjectAccess access =
                guard.requireWritableProject(projectId, ProjectRole.MEMBER);
        ProjectLabel label = requireLabel(projectId, labelId);
        ProjectLabel updated = label.updateBasicInfo(
                command.name(),
                command.color() == null ? label.color() : colorOf(command),
                command.sortOrder() == null ? label.sortOrder() : command.sortOrder(),
                guard.operator());
        labelRepository.save(updated);
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, "project.label.save",
                String.valueOf(labelId), false,
                "projectId=" + projectId + ", code=" + label.code().value()
                        + ", asRole=" + access.auditRole());
        publish(projectId, labelId, "UPDATED");
    }

    /**
     * 删除标签。
     *
     * @param projectId 项目标识
     * @param labelId   标签标识
     * @throws NexoraException 不可见 / 已归档 / 角色不足 / 标签不存在
     */
    @Transactional
    public void delete(long projectId, long labelId) {
        ProjectAccessGuard.ProjectAccess access =
                guard.requireWritableProject(projectId, ProjectRole.MEMBER);
        ProjectLabel label = requireLabel(projectId, labelId);
        labelRepository.delete(tenantId(), projectId, labelId);
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, "project.label.delete",
                String.valueOf(labelId), false,
                "projectId=" + projectId + ", code=" + label.code().value()
                        + ", asRole=" + access.auditRole());
        publish(projectId, labelId, "DELETED");
    }

    /**
     * 按标识取标签。
     *
     * @param projectId 项目标识
     * @param labelId   标签标识
     * @return 标签
     * @throws NexoraException 标签不存在或不属于该项目
     */
    private ProjectLabel requireLabel(long projectId, long labelId) {
        return labelRepository.findById(tenantId(), projectId, labelId)
                .orElseThrow(() -> new NexoraException(
                        ProjectErrorCode.PROJECT_LABEL_NOT_FOUND, "标签不存在：" + labelId));
    }

    /**
     * 解析颜色（空字符串视为无颜色）。
     *
     * @param command 保存命令
     * @return 颜色值对象，可为 {@code null}
     */
    private LabelColor colorOf(SaveProjectLabelCommand command) {
        String color = command.color();
        return color == null || color.isBlank() ? null : new LabelColor(color);
    }

    /**
     * 取排序序号，缺省为 0。
     *
     * @param command 保存命令
     * @return 排序序号
     */
    private int sortOrderOf(SaveProjectLabelCommand command) {
        return command.sortOrder() == null ? 0 : command.sortOrder();
    }

    /**
     * 发布标签变更事件。
     *
     * @param projectId 项目标识
     * @param labelId   标签标识
     * @param action    变更动作（{@code CREATED} / {@code UPDATED} / {@code DELETED}）
     */
    private void publish(long projectId, long labelId, String action) {
        CommandSupport.publish(
                eventPublisher,
                List.of(new ProjectLabelChangedEvent(
                        tenantId(), projectId, labelId, action, Instant.now())));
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
