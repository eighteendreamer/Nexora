package com.nexora.requirement.infrastructure;

import com.nexora.core.application.FacadeSupport;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.requirement.api.RequirementApiErrorCode;
import com.nexora.requirement.api.RequirementQueryFacade;
import com.nexora.requirement.api.RequirementSnapshot;
import com.nexora.requirement.domain.model.Requirement;
import com.nexora.requirement.domain.model.RequirementQuery;
import com.nexora.requirement.domain.model.RequirementStatus;
import com.nexora.requirement.domain.model.RequirementVisibility;
import com.nexora.requirement.domain.repository.RequirementRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 需求查询对外接口实现。
 *
 * <p>放在 {@code infrastructure} 而不是 {@code application}（与 M05 的
 * {@code AuditQueryFacadeImpl}、M06 的 {@code ProjectQueryFacadeImpl} 同一取舍）：
 * 它是对外契约的适配器，与 HTTP 控制器同属「输入适配」层，只是调用方从 HTTP
 * 换成了另一个模块。这样 {@code application} 保持「只服务本模块的用例」，
 * 不必为跨模块调用者操心。
 *
 * <p><strong>本实现不做权限判定，也不做可见性过滤</strong>——这是
 * {@link RequirementQueryFacade} 的类注释已经声明的契约。原因：M08 / M09 的调用
 * 是内部调用而不是用户请求，它们的用户可能根本没有需求权限（例如他只是任务的执行人）。
 * 可见性是 HTTP 入口的职责。这里唯一强制的是<strong>租户隔离</strong>：
 * 租户由调用方显式给出，本类不读 {@code TenantContext}——
 * 读上下文会让「跨模块调用恰好发生在某个用户请求线程里」时静默使用那个用户的租户。
 *
 * <p>「不做可见性过滤」在仓储层的表达是 {@link RequirementVisibility#unrestricted}：
 * 它生成「不加项目过滤」的 SQL，与 M06 的 {@code ProjectVisibility.all()} 同一形态。
 * <strong>刻意不传 {@code selfUserId} / {@code selfEmployeeId}</strong>——
 * 那两个字段会引入「我提的 / 我负责的」两个额外分支，而本门面既不认识调用方的用户，
 * 也不应该认识。
 *
 * <p><strong>参数防御的方向是「立刻失败」</strong>：{@code tenantId} /
 * {@code requirementId} / {@code projectId} 非正数、{@code limit} 非正数、
 * 集合为空，一律抛 {@link RequirementApiErrorCode#API_DEPENDENCY_MISSING}。
 * 当作 0 或当作空结果会让调用方把「参数写错了」看成「这条需求没有子需求」，
 * 而这类问题不会有人报障。
 *
 * <p><strong>{@code findByProject} 的状态筛选是「未知值返回空列表」而不是抛错</strong>
 * （契约 §13）：调用方通常是按自己的配置传状态值，M07 新增状态后旧调用方
 * 传的值会变成未知——抛错会让「升级 M07」变成「M08 开始 500」。
 */
@Component("requirementQueryFacadeImpl")
public class RequirementQueryFacadeImpl implements RequirementQueryFacade {

    private final RequirementRepository requirementRepository;
    private final ProjectFacadeAdapter projectAdapter;

    /**
     * 构造门面实现。
     *
     * @param requirementRepository 需求仓储
     * @param projectAdapter        项目依赖适配器（判定项目是否归档）
     */
    public RequirementQueryFacadeImpl(
            RequirementRepository requirementRepository, ProjectFacadeAdapter projectAdapter) {
        this.requirementRepository = requirementRepository;
        this.projectAdapter = projectAdapter;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<RequirementSnapshot> findById(long tenantId, long requirementId) {
        FacadeSupport.requireNonNegative(tenantId, "tenantId", 本模块错误());
        FacadeSupport.requirePositive(requirementId, "requirementId", 本模块错误());
        return requirementRepository
                .findByIdVisible(tenantId, requirementId, visibilityAll())
                .map(RequirementQueryFacadeImpl::toSnapshot);
    }

    @Override
    @Transactional(readOnly = true)
    public List<RequirementSnapshot> findAllByIds(long tenantId, Collection<Long> requirementIds) {
        FacadeSupport.requireNonNegative(tenantId, "tenantId", 本模块错误());
        if (requirementIds == null || requirementIds.isEmpty()) {
            throw missing("requirementIds 不能为空");
        }
        for (Long requirementId : requirementIds) {
            if (requirementId == null || requirementId <= 0) {
                throw missing("requirementIds 含非法标识：" + requirementId);
            }
        }
        // 仓储已提供批量方法（与 M06 的逐个查不同）：需求列表一屏可能有几十条，
        // 逐个查会让 M08 的任务列表变成 N 次查询
        return requirementRepository.findAllByIds(tenantId, requirementIds).stream()
                .map(RequirementQueryFacadeImpl::toSnapshot)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<RequirementSnapshot> findByProject(
            long tenantId, long projectId, String status, int limit) {
        FacadeSupport.requireNonNegative(tenantId, "tenantId", 本模块错误());
        FacadeSupport.requirePositive(projectId, "projectId", 本模块错误());
        if (limit <= 0) {
            throw missing("limit 必须为正数：" + limit);
        }
        List<RequirementStatus> statuses = statusesOf(status);
        if (statuses != null && statuses.isEmpty()) {
            // 未知状态：返回空列表而不是抛错（契约 §13）
            return List.of();
        }

        // 每页条数固定为 min(仓储上限, limit)：分页的 offset 由 pageSize 推出
        // （RequirementQuery.offset），逐页改变 pageSize 会让 offset 错位、
        // 从而漏掉或重复记录
        int pageSize = Math.min(RequirementQuery.MAX_PAGE_SIZE, limit);
        List<Requirement> collected = new ArrayList<>();
        int pageNumber = 1;
        while (collected.size() < limit) {
            PageSlice<Requirement> slice = requirementRepository.listVisible(
                    tenantId, queryOf(projectId, statuses, pageNumber, pageSize), visibilityAll());
            if (slice.items().isEmpty()) {
                break;
            }
            collected.addAll(slice.items());
            if (collected.size() >= slice.total()) {
                break;
            }
            pageNumber++;
        }
        return collected.stream()
                .limit(limit)
                .map(RequirementQueryFacadeImpl::toSnapshot)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isRequirementWritable(long tenantId, long requirementId) {
        FacadeSupport.requireNonNegative(tenantId, "tenantId", 本模块错误());
        FacadeSupport.requirePositive(requirementId, "requirementId", 本模块错误());
        Optional<Requirement> found =
                requirementRepository.findByIdVisible(tenantId, requirementId, visibilityAll());
        if (found.isEmpty()) {
            // 需求不存在与「存在但不可写」返回同一个值：本方法只回答「能不能写」，
            // 区分二者会把门面变成可以用来枚举 id 空间的存在性探针
            return false;
        }
        Requirement requirement = found.get();
        if (requirement.isReadOnly()) {
            return false;
        }
        if (requirement.projectId() == null) {
            // DRAFT 且未选项目：它是创建者的私有草稿，与项目归档状态无关
            return true;
        }
        // 归档状态存在 M06 的表里，本模块不存跨模块快照（决策 D33）。
        // 适配器在依赖不可用时 fail-closed（返回 false）：
        // 放行会让归档项目下的内容被改写，而拒绝的代价只是「暂时不能写」
        return projectAdapter.isProjectWritable(tenantId, requirement.projectId());
    }

    /**
     * 构造项目内的查询条件。
     *
     * @param projectId  项目标识
     * @param statuses   状态筛选，可为 {@code null}（不筛选）
     * @param pageNumber 页码
     * @param pageSize   每页条数
     * @return 查询条件
     */
    private static RequirementQuery queryOf(
            long projectId, List<RequirementStatus> statuses, int pageNumber, int pageSize) {
        return new RequirementQuery(
                statuses == null ? List.of() : statuses,
                List.of(),
                List.of(),
                null,
                projectId,
                null,
                null,
                null,
                false,
                pageNumber,
                pageSize);
    }

    /**
     * 解析状态筛选。
     *
     * <p>返回值的三种含义必须能区分：{@code null} = 不筛选；空列表 = 传了未知状态
     * （调用方应返回空结果）；非空列表 = 按这些状态筛选。
     *
     * @param status 状态字符串，可为 {@code null} / 空白
     * @return 状态列表；入参为空白时返回 {@code null}
     */
    private static List<RequirementStatus> statusesOf(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        try {
            return List.of(RequirementStatus.valueOf(status.trim().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException ex) {
            return List.of();
        }
    }

    /**
     * 不过滤的可见性条件。
     *
     * <p>见类注释：门面刻意不做数据范围过滤，因此这里恒为「不受限」。
     *
     * @return 可见性条件
     */
    private static RequirementVisibility visibilityAll() {
        return RequirementVisibility.unrestricted(null, null);
    }

    /**
     * 把需求聚合转成对外快照。
     *
     * <p>只映射 {@link RequirementSnapshot} 声明的字段：正文、自定义字段、
     * 驳回 / 取消理由、物化路径与深度都<strong>刻意不带</strong>
     * （理由见该记录的类注释）。少映射一个字段是编译期可见的，
     * 而多映射一个字段需要改契约——因此这里不做「顺手多带一点」。
     *
     * @param requirement 需求聚合
     * @return 快照
     */
    private static RequirementSnapshot toSnapshot(Requirement requirement) {
        return new RequirementSnapshot(
                requirement.id(),
                requirement.tenantId(),
                requirement.projectId(),
                requirement.code().value(),
                requirement.title().value(),
                requirement.status().name(),
                requirement.requirementType().name(),
                requirement.parentId(),
                requirement.ownerEmployeeId(),
                RequirementSnapshot.iso(requirement.dueDate()),
                RequirementSnapshot.iso(requirement.createdAt()),
                RequirementSnapshot.iso(requirement.updatedAt()));
    }

    /**
     * 本模块的错误工厂，供 {@link FacadeSupport} 的参数校验回调使用。
     *
     * <p>把「怎么造异常」交给调用模块自己决定，{@code FacadeSupport} 只负责
     * 「什么算非法值」这一条规则——避免每个门面各抄一份校验逻辑。
     *
     * @return 错误工厂
     */
    private static FacadeSupport.NexoraErrorFactory 本模块错误() {
        return RequirementQueryFacadeImpl::missing;
    }

    /**
     * 构造「缺少必要参数」异常。
     *
     * @param detail 明细
     * @return 异常
     */
    private static NexoraException missing(String detail) {
        return new NexoraException(RequirementApiErrorCode.API_DEPENDENCY_MISSING, detail);
    }
}
