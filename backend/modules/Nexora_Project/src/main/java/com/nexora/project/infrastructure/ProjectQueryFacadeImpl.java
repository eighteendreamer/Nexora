package com.nexora.project.infrastructure;

import com.nexora.core.application.FacadeSupport;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.project.api.ProjectApiErrorCode;
import com.nexora.project.api.ProjectCycleSnapshot;
import com.nexora.project.api.ProjectLabelSnapshot;
import com.nexora.project.api.ProjectMemberSnapshot;
import com.nexora.project.api.ProjectQueryFacade;
import com.nexora.project.api.ProjectSnapshot;
import com.nexora.project.domain.model.MemberStatus;
import com.nexora.project.domain.model.Project;
import com.nexora.project.domain.model.ProjectCycle;
import com.nexora.project.domain.model.ProjectMember;
import com.nexora.project.domain.model.ProjectQuery;
import com.nexora.project.domain.model.ProjectRole;
import com.nexora.project.domain.model.ProjectStatus;
import com.nexora.project.domain.model.ProjectVisibility;
import com.nexora.project.domain.repository.ProjectCycleRepository;
import com.nexora.project.domain.repository.ProjectLabelRepository;
import com.nexora.project.domain.repository.ProjectMemberRepository;
import com.nexora.project.domain.repository.ProjectRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 项目查询对外接口实现。
 *
 * <p>放在 {@code infrastructure} 而不是 {@code application}（与 M05 的
 * {@code AuditQueryFacadeImpl} 同一取舍）：它是对外契约的适配器，与 HTTP 控制器同属
 * 「输入适配」层，只是调用方从 HTTP 换成了另一个模块。这样 {@code application}
 * 保持「只服务本模块的用例」，不必为跨模块调用者操心。
 *
 * <p><strong>本实现不做权限判定，也不做可见性过滤</strong>——这是
 * {@link ProjectQueryFacade} 的类注释已经声明的契约。原因：M07/M08 的调用
 * 是内部调用而不是用户请求，它们的用户可能根本没有项目权限（例如他只是需求的处理人）。
 * 可见性是 HTTP 入口的职责。这里唯一强制的是<strong>租户隔离</strong>：
 * 租户由调用方显式给出，本类不读 {@code TenantContext}——
 * 读上下文会让「跨模块调用恰好发生在某个用户请求线程里」时静默使用那个用户的租户。
 *
 * <p><strong>参数防御的方向是「立刻失败」</strong>：{@code tenantId} / {@code projectId}
 * 非正数、集合为空，一律抛 {@link ProjectApiErrorCode#API_DEPENDENCY_MISSING}。
 * 当作 0 或当作空结果会让调用方把「参数写错了」看成「这个项目没有成员」，
 * 而这类问题不会有人报障。
 *
 * <p><strong>{@code findAllByIds} 逐个查而不是批量 SQL</strong>：仓储的查询条件对象
 * （{@code ProjectQuery}）没有「标识集合」维度，而领域层本次不允许改动。
 * 调用方的批次是有界的（一屏任务对应的项目数），因此代价可接受；
 * 若将来调用方出现上百个标识的批次，需要在仓储层补一个批量方法。
 */
@Component
public class ProjectQueryFacadeImpl implements ProjectQueryFacade {

    private final ProjectRepository projectRepository;
    private final ProjectMemberRepository memberRepository;
    private final ProjectLabelRepository labelRepository;
    private final ProjectCycleRepository cycleRepository;

    /**
     * 构造门面实现。
     *
     * @param projectRepository 项目仓储
     * @param memberRepository  成员仓储
     * @param labelRepository   标签仓储
     * @param cycleRepository   迭代仓储
     */
    public ProjectQueryFacadeImpl(
            ProjectRepository projectRepository,
            ProjectMemberRepository memberRepository,
            ProjectLabelRepository labelRepository,
            ProjectCycleRepository cycleRepository) {
        this.projectRepository = projectRepository;
        this.memberRepository = memberRepository;
        this.labelRepository = labelRepository;
        this.cycleRepository = cycleRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ProjectSnapshot> findById(long tenantId, long projectId) {
        FacadeSupport.requirePositive(tenantId, "tenantId", 本模块错误());
        FacadeSupport.requirePositive(projectId, "projectId", 本模块错误());
        return projectRepository
                .findByIdVisible(tenantId, projectId, ProjectVisibility.all())
                .map(ProjectQueryFacadeImpl::toSnapshot);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProjectSnapshot> findAllByIds(long tenantId, Collection<Long> projectIds) {
        FacadeSupport.requirePositive(tenantId, "tenantId", 本模块错误());
        if (projectIds == null || projectIds.isEmpty()) {
            throw missing("projectIds 不能为空");
        }
        List<ProjectSnapshot> snapshots = new ArrayList<>(projectIds.size());
        for (Long projectId : projectIds) {
            if (projectId == null || projectId <= 0) {
                throw missing("projectIds 含非法标识：" + projectId);
            }
            projectRepository
                    .findByIdVisible(tenantId, projectId, ProjectVisibility.all())
                    .map(ProjectQueryFacadeImpl::toSnapshot)
                    .ifPresent(snapshots::add);
        }
        return snapshots;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProjectSnapshot> findAllByTenant(long tenantId, int limit) {
        FacadeSupport.requirePositive(tenantId, "tenantId", 本模块错误());
        if (limit <= 0) {
            throw missing("limit 必须为正数：" + limit);
        }
        // ⚠️ 夹到 MAX_PAGE_SIZE —— 底层是分页查询，超过它会**静默只返回前 100 条**
        //    （而「静默截断」比「报错」更坏：调用方会以为拿到了全部）
        int pageSize = Math.min(limit, ProjectQuery.MAX_PAGE_SIZE);
        return projectRepository
                // ⚠️ ProjectVisibility.all()：本方法**不做可见性过滤**（见接口 Javadoc）——
                //    调用方必须自己过滤
                .query(tenantId, new ProjectQuery(null, null, null, 1, pageSize),
                        ProjectVisibility.all())
                .stream()
                .map(ProjectQueryFacadeImpl::toSnapshot)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> projectRoleOf(long tenantId, long projectId, long employeeId) {
        FacadeSupport.requirePositive(tenantId, "tenantId", 本模块错误());
        FacadeSupport.requirePositive(projectId, "projectId", 本模块错误());
        FacadeSupport.requirePositive(employeeId, "employeeId", 本模块错误());
        return memberRepository
                .find(tenantId, projectId, employeeId)
                .filter(ProjectMember::isActive)
                .map(member -> member.role().name());
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isProjectWritable(long tenantId, long projectId) {
        FacadeSupport.requirePositive(tenantId, "tenantId", 本模块错误());
        FacadeSupport.requirePositive(projectId, "projectId", 本模块错误());
        // 项目不存在时返回 false（而不是抛异常）：调用方问的是「能不能写」，
        // 「项目不存在」与「项目已归档」对它的处理都是「不能写」
        return projectRepository
                .findByIdVisible(tenantId, projectId, ProjectVisibility.all())
                .map(project -> project.status() == ProjectStatus.ACTIVE)
                .orElse(false);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProjectMemberSnapshot> membersOf(long tenantId, long projectId) {
        FacadeSupport.requirePositive(tenantId, "tenantId", 本模块错误());
        FacadeSupport.requirePositive(projectId, "projectId", 本模块错误());
        return memberRepository.findByProject(tenantId, projectId, MemberStatus.ACTIVE).stream()
                .sorted(Comparator.comparingInt(
                                (ProjectMember member) -> roleRank(member.role()))
                        .thenComparing(ProjectMember::joinedAt)
                        .thenComparing(ProjectMember::id))
                .map(ProjectQueryFacadeImpl::toMemberSnapshot)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProjectLabelSnapshot> labelsOf(long tenantId, long projectId) {
        FacadeSupport.requirePositive(tenantId, "tenantId", 本模块错误());
        FacadeSupport.requirePositive(projectId, "projectId", 本模块错误());
        return labelRepository.findByProject(tenantId, projectId).stream()
                .map(label -> new ProjectLabelSnapshot(
                        label.id(),
                        label.projectId(),
                        label.code().value(),
                        label.name(),
                        label.color() == null ? null : label.color().value()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProjectCycleSnapshot> cyclesOf(long tenantId, long projectId) {
        FacadeSupport.requirePositive(tenantId, "tenantId", 本模块错误());
        FacadeSupport.requirePositive(projectId, "projectId", 本模块错误());
        return cycleRepository.findByProject(tenantId, projectId).stream()
                .sorted(Comparator.comparing(
                                (ProjectCycle cycle) -> cycle.dateRange().start(),
                                Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(ProjectCycle::id, Comparator.reverseOrder()))
                .map(cycle -> new ProjectCycleSnapshot(
                        cycle.id(),
                        cycle.projectId(),
                        cycle.name(),
                        cycle.status().name(),
                        ProjectCycleSnapshot.iso(cycle.dateRange().start()),
                        ProjectCycleSnapshot.iso(cycle.dateRange().end())))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public long countByOrganization(long tenantId, long organizationId, String status) {
        FacadeSupport.requirePositive(tenantId, "tenantId", 本模块错误());
        FacadeSupport.requirePositive(organizationId, "organizationId", 本模块错误());
        return projectRepository.countByOrganization(
                tenantId, organizationId, projectStatusOf(status));
    }

    /**
     * 把项目聚合转成对外快照。
     *
     * @param project 项目
     * @return 快照
     */
    private static ProjectSnapshot toSnapshot(Project project) {
        return new ProjectSnapshot(
                project.id(),
                project.tenantId(),
                project.organizationId(),
                project.code().value(),
                project.name().value(),
                project.status().name(),
                project.leadEmployeeId(),
                ProjectSnapshot.iso(project.startDate()),
                ProjectSnapshot.iso(project.targetDate()),
                ProjectSnapshot.iso(project.archivedAt()),
                ProjectSnapshot.iso(project.createdAt()),
                ProjectSnapshot.iso(project.updatedAt()));
    }

    /**
     * 把成员聚合转成对外快照。
     *
     * @param member 成员
     * @return 快照
     */
    private static ProjectMemberSnapshot toMemberSnapshot(ProjectMember member) {
        return new ProjectMemberSnapshot(
                member.id(),
                member.employeeId(),
                member.userId(),
                member.role().name(),
                member.department() == null ? null : member.department().departmentId(),
                ProjectMemberSnapshot.iso(member.joinedAt()));
    }

    /**
     * 项目角色的排序权重（负责人在前）。
     *
     * <p>只用于排序，不参与任何权限判定——把顺序写在这里而不是靠枚举的声明顺序：
     * 枚举的声明顺序会随重构变化，而「谁排在前面」是接口契约的一部分。
     *
     * @param role 项目角色
     * @return 权重，越小越靠前
     */
    private static int roleRank(ProjectRole role) {
        return switch (role) {
            case OWNER -> 0;
            case MEMBER -> 1;
            case VIEWER -> 2;
        };
    }

    /**
     * 解析状态筛选。
     *
     * @param status 状态字符串，可为 {@code null}（不过滤）
     * @return 状态枚举；{@code null} 表示不过滤
     * @throws NexoraException 状态值非法
     */
    private static ProjectStatus projectStatusOf(String status) {
        if (status == null || status.isBlank() || "ALL".equalsIgnoreCase(status)) {
            return null;
        }
        try {
            return ProjectStatus.valueOf(status.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new NexoraException(
                    ProjectApiErrorCode.API_DEPENDENCY_MISSING, "项目状态非法：" + status, ex);
        }
    }

    /**
     * 本模块的错误码工厂，供 {@link FacadeSupport} 构造入参错误。
     *
     * <p>校验逻辑上提到 Core 后，各模块只提供「用哪个错误码」——
     * 错误码按模块区分是刻意的：它要能回答「是哪个模块的门面拒绝了这次调用」。
     *
     * @return 本模块的错误码工厂
     */
    private static FacadeSupport.NexoraErrorFactory 本模块错误() {
        return ProjectQueryFacadeImpl::missing;
    }

    /**
     * 构造「缺少必要参数」异常。
     *
     * @param detail 明细
     * @return 异常
     */
    private static NexoraException missing(String detail) {
        return new NexoraException(ProjectApiErrorCode.API_DEPENDENCY_MISSING, detail);
    }
}
