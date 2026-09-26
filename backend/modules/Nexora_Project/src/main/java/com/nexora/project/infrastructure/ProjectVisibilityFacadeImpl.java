package com.nexora.project.infrastructure;

import com.nexora.core.application.FacadeSupport;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.project.api.ProjectApiErrorCode;
import com.nexora.project.api.ProjectVisibilityFacade;
import com.nexora.project.api.VisibleProjects;
import com.nexora.project.application.ProjectAccessGuard;
import com.nexora.project.domain.model.Project;
import com.nexora.project.domain.model.ProjectQuery;
import com.nexora.project.domain.model.ProjectVisibility;
import com.nexora.project.domain.repository.ProjectRepository;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 项目可见性对外接口实现。
 *
 * <p>放在 {@code infrastructure} 而不是 {@code application}（与
 * {@link ProjectQueryFacadeImpl} 同一取舍）：它是对外契约的适配器，与 HTTP 控制器同属
 * 「输入适配」层，只是调用方从 HTTP 换成了另一个模块。
 *
 * <p><strong>本实现不自己算可见性</strong>：它把「数据范围 → 项目可见性」整条链路
 * 委托给 {@link ProjectAccessGuard#visibilityOf(long, long)}，而后者复用
 * {@code ProjectVisibilityResolver} 与部门路径解析。因此本门面与 M06 项目列表
 * （走 {@code ProjectAccessGuard#visibility()}）产出<strong>同一个</strong>
 * {@link ProjectVisibility}，再交给<strong>同一组仓储方法</strong>
 * （{@code query} / {@code count} / {@code isVisible}）——两处结果不可能不一致。
 *
 * <p><strong>为什么不新增仓储方法</strong>：{@code Nexora_Requirement} 的设计文档
 * 假设存在 {@code ProjectRepository.listVisibleIds(tenantId, visibility, limit)}，
 * 但该模块的仓储接口刻意只提供 {@code query} / {@code count} / {@code isVisible}
 * （见其类注释）。本实现改用「{@code query} 分页取 id + {@code count} 判截断」，
 * 复用的正是项目列表所用的那两个方法——这比新增一条独立的取 id 路径更安全：
 * 后者一旦与 {@code query} 的条件拼装漂移，就会出现「列表与门面结果不同」且不报错。
 *
 * <p><strong>结果是状态无关的</strong>：可见性回答「能看见哪些项目」，与项目是否归档无关
 * （归档项目仍可读）。调用方需要「只看进行中」时自行叠加状态条件。
 *
 * <h2>租户 0 的处理（O-19 决议）</h2>
 *
 * <p>{@code tenantId = 0} 是<strong>合法入参</strong>，返回空集。
 * 该决议同时消除了本模块内部的一处不自洽：{@code ProjectController} 走
 * {@code TenantContext.requireId()}，它本就接受 0（只拒绝 null / 空白 / 非数字），
 * 而本门面此前用 {@code requirePositive} 拒绝 0——<strong>同一个模块对同一个输入
 * 给出两种行为</strong>，调用方无从预期。
 */
@Component
public class ProjectVisibilityFacadeImpl implements ProjectVisibilityFacade {

    /** 平台保留租户标识，与 {@code Role.PLATFORM_TENANT_ID} 一致。 */
    private static final long PLATFORM_TENANT_ID = 0L;


    private final ProjectAccessGuard guard;
    private final ProjectRepository projectRepository;

    /**
     * 构造门面实现。
     *
     * @param guard             项目访问守卫（可见性解析的唯一入口）
     * @param projectRepository 项目仓储（与项目列表共用同一组查询方法）
     */
    public ProjectVisibilityFacadeImpl(
            ProjectAccessGuard guard, ProjectRepository projectRepository) {
        this.guard = guard;
        this.projectRepository = projectRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public VisibleProjects visibleProjects(long tenantId, long userId, int limit) {
        // O-19：tenantId 允许为 0（平台保留租户）。平台管理员是归属租户 0 的真实账号，
        // 它持有 project: 前缀因此会真正走到这里；而「租户 0 下的项目集合」语义是
        // **空集**（项目必属于某个真实租户），不是一个错误——报 500 会把
        // 「本来就没有数据」伪装成「服务端故障」
        FacadeSupport.requireNonNegative(tenantId, "tenantId", 本模块错误());
        FacadeSupport.requirePositive(userId, "userId", 本模块错误());
        if (limit <= 0) {
            throw missing("limit 必须为正数：" + limit);
        }
        if (tenantId == PLATFORM_TENANT_ID) {
            // 平台保留租户下没有任何项目（项目行恒带真实租户 id），直接返回空集，
            // 不去查库——也就不会依赖「查询恰好返回空」这个巧合。
            //
            // 用 none()（unrestricted=false + 空 id 列表）而不是 all()：
            // all() 的语义是「不加项目过滤」，那会让调用方查出**全库**项目，
            // 是明确的越权形状。而 none() 按 VisibleProjects 的契约本身就是
            // 「正常结果、不是降级」（见该记录类 Javadoc），与这里要表达的
            // 「确实没有项目」一致。截断标记也不该置位——空集不是被截断的结果
            return VisibleProjects.none();
        }
        ProjectVisibility visibility = guard.visibilityOf(tenantId, userId);
        if (visibility.unrestricted()) {
            // 数据范围为 ALL：不加项目过滤，展开成 IN 列表既慢又无意义
            return VisibleProjects.all();
        }
        if (visibility.allowsNothing()) {
            // 数据范围为 NONE：这是「正常结果」（什么都看不见），不是降级
            return VisibleProjects.none();
        }
        List<Long> projectIds = collectVisibleIds(tenantId, visibility, limit);
        // 截断判定用 count：query 已被 limit 截断，只有总数能回答「集合是否完整」。
        // 与列表接口共用同一 visibility，因此这里的 total 就是「可见项目总数」
        boolean truncated =
                projectRepository.count(tenantId, ProjectQuery.defaults(), visibility) > projectIds.size();
        return new VisibleProjects(false, projectIds, truncated);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isProjectVisible(long tenantId, long userId, long projectId) {
        FacadeSupport.requireNonNegative(tenantId, "tenantId", 本模块错误());
        FacadeSupport.requirePositive(userId, "userId", 本模块错误());
        FacadeSupport.requirePositive(projectId, "projectId", 本模块错误());
        if (tenantId == PLATFORM_TENANT_ID) {
            // 与 visibleProjects 同一判断：租户 0 下不可能存在项目，
            // 因此任何 projectId 都不可见。两处必须一致，
            // 否则「列表空、详情却能打开」——一个静默的越权形状
            return false;
        }
        return projectRepository.isVisible(tenantId, projectId, guard.visibilityOf(tenantId, userId));
    }

    /**
     * 按可见性分页收集项目 id，最多 {@code limit} 个。
     *
     * <p>{@link ProjectQuery} 的单页上限是 {@value ProjectQuery#MAX_PAGE_SIZE}，
     * 而门面的 {@code limit} 可能更大，因此按最大页长翻页收集。
     * 排序由 {@code query} 固定（{@code updated_at DESC, id DESC}）且含 id 作为
     * 稳定次序，翻页不会重复或遗漏。
     *
     * @param tenantId   租户标识
     * @param visibility 可见性条件（与项目列表同源）
     * @param limit      最多收集的 id 数，必须为正数
     * @return 可见项目 id 列表（顺序即仓储排序）
     */
    private List<Long> collectVisibleIds(
            long tenantId, ProjectVisibility visibility, int limit) {
        int pageSize = Math.min(limit, ProjectQuery.MAX_PAGE_SIZE);
        List<Long> projectIds = new ArrayList<>(Math.min(limit, pageSize));
        int pageNumber = 1;
        while (projectIds.size() < limit) {
            ProjectQuery query = new ProjectQuery(null, null, null, pageNumber, pageSize);
            List<Project> page = projectRepository.query(tenantId, query, visibility);
            if (page.isEmpty()) {
                break;
            }
            for (Project project : page) {
                if (projectIds.size() >= limit) {
                    break;
                }
                projectIds.add(project.id());
            }
            if (page.size() < pageSize) {
                // 已经是最后一页，没有更多可见项目
                break;
            }
            pageNumber++;
        }
        return projectIds;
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
        return ProjectVisibilityFacadeImpl::missing;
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
