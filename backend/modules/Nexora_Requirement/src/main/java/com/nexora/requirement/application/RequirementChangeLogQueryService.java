package com.nexora.requirement.application;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.common.response.Degradation;
import com.nexora.organization.api.EmployeeSnapshot;
import com.nexora.requirement.application.query.RequirementChangeLogView;
import com.nexora.requirement.domain.model.RequirementChangeLog;
import com.nexora.requirement.domain.repository.RequirementChangeLogRepository;
import com.nexora.requirement.infrastructure.OrganizationFacadeAdapter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 需求变更记录读用例。
 *
 * <p>对应 {@code 04-api-contract.md} §9。写入口在
 * {@link RequirementWriteSupport#appendChangeLog}——它是本模块唯一写变更记录的地方
 * （「同一规则只能有一个可信实现」）。
 *
 * <p><strong>受需求可见性约束</strong>（{@code 01-module-design.md} §4.6.1）：
 * 看不见需求 → 看不见它的变更记录。因此入口先走
 * {@code requireVisibleRequirement}（M06 不可用 → 503，不可见 → 404），
 * 而不是「查不到就返回空列表」——后者会让「这条需求不归你」与
 * 「这条需求没有任何变更」无法区分。
 *
 * <p><strong>{@code changeType} 筛选当前不支持</strong>：仓储的
 * {@code listByRequirement} 没有该维度，而<strong>在内存里过滤一页数据</strong>
 * 会让 {@code total} 与条目数不一致（{@code total} 是未过滤的总数）——
 * 「筛了但没筛干净」比「明确不支持」更难排查。因此提供该参数时显式拒绝（400），
 * 与 M06 对不支持的 {@code leadEmployeeId} 的处理同一取舍。
 *
 * <p><strong>{@code fieldName} 返回字段名而不是中文名</strong>（契约 §9）：
 * 中文名由前端映射。后端返回中文会让「字段名 ↔ 展示名」的映射有两处实现，
 * 而它们在字段改名后必然分叉。
 *
 * <p><strong>操作人姓名按员工标识去重解析</strong>：同一页里同一操作人的多条记录
 * 只查一次 M02（M02 未提供批量接口，这是把 N 降到「不同操作人数」的做法）。
 */
@Service
public class RequirementChangeLogQueryService {

    /** 每页条数上限（契约 §9）。 */
    private static final int MAX_PAGE_SIZE = 200;

    private final RequirementAccessGuard guard;
    private final RequirementChangeLogRepository changeLogRepository;
    private final OrganizationFacadeAdapter organizationAdapter;

    /**
     * 构造服务。
     *
     * @param guard               需求访问守卫
     * @param changeLogRepository 变更记录仓储
     * @param organizationAdapter M02 适配器（操作人姓名）
     */
    public RequirementChangeLogQueryService(
            RequirementAccessGuard guard,
            RequirementChangeLogRepository changeLogRepository,
            OrganizationFacadeAdapter organizationAdapter) {
        this.guard = guard;
        this.changeLogRepository = changeLogRepository;
        this.organizationAdapter = organizationAdapter;
    }

    /**
     * 变更记录分页（最新的在前）。
     *
     * <p>{@code oldValue} / {@code newValue} 可能是 {@code null}（新增、
     * 或 {@code description} 的变更），前端必须按可空处理。
     *
     * @param requirementId 需求标识
     * @param changeType    变更分类筛选（当前不支持），可为 {@code null}
     * @param pageNumber    页码，从 1 开始
     * @param pageSize      每页条数（上限 200）
     * @return 变更记录分页
     * @throws NexoraException 项目模块不可用（503）／需求不可见（404）／
     *                         {@code changeType} 不受支持或分页参数越界（400）
     */
    @Transactional(readOnly = true)
    public PageSlice<RequirementChangeLogView> changeLogs(
            long requirementId, String changeType, int pageNumber, int pageSize) {
        long tenantId = guard.tenantId();
        guard.requireVisibleRequirement(requirementId);
        if (changeType != null && !changeType.isBlank()) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "变更记录暂不支持按 changeType 筛选（仓储接口没有该维度），"
                            + "请拉取全部分页后在前端过滤");
        }
        requirePage(pageNumber, pageSize);
        PageSlice<RequirementChangeLog> slice =
                changeLogRepository.listByRequirement(tenantId, requirementId, pageNumber, pageSize);
        Map<Long, String> operatorNames = new HashMap<>();
        List<RequirementChangeLogView> views = new ArrayList<>(slice.items().size());
        for (RequirementChangeLog log : slice.items()) {
            views.add(new RequirementChangeLogView(
                    log.id(),
                    log.changeType().name(),
                    log.fieldName(),
                    log.oldValue(),
                    log.newValue(),
                    log.operatorId(),
                    log.operatorEmployeeId(),
                    nameOf(tenantId, log.operatorEmployeeId(), operatorNames),
                    log.asRole(),
                    log.changedAt()));
        }
        return new PageSlice<>(views, slice.total(), slice.pageNumber(), slice.pageSize());
    }

    /**
     * 按员工标识解析姓名（带请求内缓存）。
     *
     * @param tenantId      租户标识
     * @param employeeId    员工标识，可为 {@code null}
     * @param operatorNames 缓存（同一请求内复用）
     * @return 姓名；不可用或不存在时为 {@code null}
     */
    private String nameOf(long tenantId, Long employeeId, Map<Long, String> operatorNames) {
        if (employeeId == null) {
            return null;
        }
        return operatorNames.computeIfAbsent(employeeId, key -> organizationAdapter
                .findEmployeeQuietly(tenantId, key)
                .map(EmployeeSnapshot::name)
                .orElse(null));
    }

    /**
     * 校验分页参数。
     *
     * <p>越界即拒绝而不是静默钳制（与 {@code RequirementQuery} 同一取舍）：
     * 把 {@code pageSize = 100000} 悄悄改成上限会让调用方以为「拿到了全部」。
     *
     * @param pageNumber 页码
     * @param pageSize   每页条数
     * @throws NexoraException 页码或每页条数越界
     */
    private void requirePage(int pageNumber, int pageSize) {
        if (pageNumber < 1) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "页码必须从 1 开始：" + pageNumber);
        }
        if (pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "变更记录的每页条数必须在 1.." + MAX_PAGE_SIZE + " 之间：" + pageSize);
        }
    }

    /**
     * 本次读响应的降级记录（无降级时为空列表）。
     *
     * <p>与数据一起返回而不是只在日志里记：契约 §1.7 要求「前端必须展示降级提示」，
     * 而前端唯一的输入就是响应体。降级文案的定义在适配器里
     * （「同一规则只能有一个可信实现」），本方法只做转发。
     *
     * @return 降级记录
     */
    public List<Degradation> degradations() {
        return guard.degradations();
    }
}
