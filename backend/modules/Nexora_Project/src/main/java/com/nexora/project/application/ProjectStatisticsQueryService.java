package com.nexora.project.application;

import com.nexora.project.application.query.ProjectStatisticsView;
import com.nexora.project.domain.model.MemberStatus;
import com.nexora.project.domain.model.MilestoneStatus;
import com.nexora.project.domain.model.Project;
import com.nexora.project.domain.model.ProjectMember;
import com.nexora.project.domain.model.ProjectRole;
import com.nexora.project.domain.repository.ProjectCycleRepository;
import com.nexora.project.domain.repository.ProjectDocLinkRepository;
import com.nexora.project.domain.repository.ProjectMemberRepository;
import com.nexora.project.domain.repository.ProjectMilestoneRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 项目统计读用例。
 *
 * <p>对应 {@code 04-api-contract.md} §9 的 {@code GET /projects/{id}/statistics}。
 *
 * <p><strong>只统计 M06 自有数据</strong>（{@code 01-module-design.md} §4.6.4）：
 * 任务数、缺陷数、需求进度不在本接口——那需要 M06 依赖 M07/M08，而依赖方向禁止。
 * 响应形状因此刻意「看起来不完整」（决策 D68）：<strong>没有</strong> {@code taskCount}。
 * 给一个 {@code taskCount: 0} 会让人以为「任务数为 0」是真的；缺字段会让人来问。
 *
 * <p><strong>{@code lastActivityAt} 是项目自己的 {@code updated_at}</strong>，
 * 不是「任务最后更新时间」（那在 M08）。契约里必须写清，否则会被误解。
 *
 * <p><strong>不缓存</strong>（{@code 01-module-design.md} §8）：统计会随成员与要素变化，
 * 缓存会让「刚加完成员但统计没变」变成一个需要解释的现象。
 *
 * <p><strong>为什么不用 {@code countActiveOwnersForUpdate}</strong>：那是<strong>带行锁</strong>
 * 的计数，供「不能移除最后一个负责人」的并发判定使用。统计是只读场景，
 * 拿行锁既无必要，还会让一个看统计的请求去阻塞写操作。
 */
@Service
public class ProjectStatisticsQueryService {

    private final ProjectAccessGuard guard;
    private final ProjectMemberRepository memberRepository;
    private final ProjectCycleRepository cycleRepository;
    private final ProjectMilestoneRepository milestoneRepository;
    private final ProjectDocLinkRepository docLinkRepository;
    private final ProjectCustomFieldService customFieldService;

    /**
     * 构造服务。
     *
     * @param guard               项目访问守卫
     * @param memberRepository    成员仓储
     * @param cycleRepository     迭代仓储
     * @param milestoneRepository 里程碑仓储
     * @param docLinkRepository   文档链接仓储
     * @param customFieldService  自定义字段用例（必填项填写率）
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public ProjectStatisticsQueryService(
            ProjectAccessGuard guard,
            ProjectMemberRepository memberRepository,
            ProjectCycleRepository cycleRepository,
            ProjectMilestoneRepository milestoneRepository,
            ProjectDocLinkRepository docLinkRepository,
            ProjectCustomFieldService customFieldService) {
        this.guard = guard;
        this.memberRepository = memberRepository;
        this.cycleRepository = cycleRepository;
        this.milestoneRepository = milestoneRepository;
        this.docLinkRepository = docLinkRepository;
        this.customFieldService = customFieldService;
    }

    /**
     * 计算项目统计。
     *
     * @param projectId 项目标识
     * @return 统计读模型
     * @throws NexoraException 项目不可见
     */
    @Transactional(readOnly = true)
    public ProjectStatisticsView statistics(long projectId) {
        long tenantId = guard.tenantId();
        Project project = guard.requireReadableProject(projectId);

        // 成员总数含 INACTIVE（「历史成员」也是这个项目的一部分），
        // 而「当前有多少人」是另一个问题，因此两个计数都要给
        long memberCount = memberRepository.findByProject(tenantId, projectId, null).size();
        long activeMemberCount =
                memberRepository.countByProject(tenantId, projectId, MemberStatus.ACTIVE);
        long ownerCount = memberRepository.findByProject(
                        tenantId, projectId, MemberStatus.ACTIVE).stream()
                .filter(member -> member.role() == ProjectRole.OWNER)
                .count();

        var cycles = cycleRepository.findByProject(tenantId, projectId);
        var activeCycle = cycleRepository
                .findActive(tenantId, projectId)
                .map(cycle -> new ProjectStatisticsView.ActiveCycleView(
                        cycle.id(), cycle.name(), cycle.dateRange().end()))
                .orElse(null);

        var milestones = milestoneRepository.findByProject(tenantId, projectId);
        long milestoneTotal = milestones.size();
        long milestoneCompleted = milestones.stream()
                .filter(milestone -> milestone.status() == MilestoneStatus.COMPLETED)
                .count();
        // 无里程碑时返回 null 而不是 0：0 会被读成「一个都没完成」，
        // 而事实是「这个项目还没有里程碑」——两者对用户的含义完全不同
        Double completionRate = milestoneTotal == 0
                ? null
                : (double) milestoneCompleted / milestoneTotal;

        return new ProjectStatisticsView(
                memberCount,
                activeMemberCount,
                ownerCount,
                cycles.size(),
                activeCycle,
                milestoneTotal,
                milestoneCompleted,
                completionRate,
                docLinkRepository.countByProject(tenantId, projectId),
                customFieldService.requiredCompletionRate(projectId).orElse(null),
                project.updatedAt());
    }
}
