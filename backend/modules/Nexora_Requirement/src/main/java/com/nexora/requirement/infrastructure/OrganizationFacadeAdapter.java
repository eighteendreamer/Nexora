package com.nexora.requirement.infrastructure;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.Degradation;
import com.nexora.core.common.response.DegradationCollector;
import com.nexora.organization.api.DepartmentSnapshot;
import com.nexora.organization.api.EmployeeSnapshot;
import com.nexora.organization.api.OrganizationQueryFacade;
import com.nexora.requirement.domain.RequirementErrorCode;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

/**
 * M02 组织门面的适配器：<strong>可选依赖 + 分场景降级</strong>。
 *
 * <p>对应 {@code 01-module-design.md} §4.6.3 与 {@code 04-api-contract.md} §1.7。
 *
 * <table border="1">
 *   <caption>写拒绝、读降级</caption>
 *   <tr><th>方法族</th><th>Facade 缺失时</th><th>理由</th></tr>
 *   <tr><td>{@code require*}</td>
 *       <td>抛 {@code REQUIREMENT_ORGANIZATION_UNAVAILABLE}（503）</td>
 *       <td><strong>写需要真实校验</strong>：拿不到「员工存在且在职」就不能把人指派成负责人</td></tr>
 *   <tr><td>{@code find*Quietly}</td>
 *       <td>返回空 + WARN 日志</td>
 *       <td><strong>读只是显示</strong>：负责人姓名解析不出来时显示 {@code #<员工id>}，
 *           而不是让「组织模块挂了」升级为「需求详情打不开」</td></tr>
 * </table>
 *
 * <p><strong>唯一例外（决策 D63）</strong>：<strong>更新需求基本信息</strong>时
 * M02 不可用<strong>放行</strong>——跳过「负责人在职校验」。
 * 理由：「M02 挂了」不该阻止「改需求标题」；在职校验是<strong>增强</strong>，不是核心。
 * 但 {@code ownerEmployeeId} <strong>本身</strong>的变更仍要求 M02 可用
 * （那是核心：不能把一个需求指派给一个无法验证是否在职的人）。
 *
 * <p><strong>离职判定的字段名陷阱（已查证，{@code 10-open-questions.md} §6 E2）</strong>：
 * M02 的 {@code EmployeeSnapshot.status} 取值是
 * {@code PENDING / ACTIVE / RESIGNED / DISABLED}——<strong>没有 {@code INACTIVE}</strong>，
 * 且<strong>没有 {@code resigned} 字段</strong>（只有 {@code resignedAt} 与 {@code active}）。
 * 写成 {@code "INACTIVE"} 会<strong>永远为 false</strong>，导致治理者代批的例外通道
 * 永不触发、需求被永久卡在评审环节且无任何报错；而 {@code status} 是 {@code String}，
 * <strong>编译器帮不上忙</strong>。因此该判定只在这里实现一次
 * （{@link #isResigned(EmployeeSnapshot)}），调用方不得自行拼字符串比较。
 */
@Component("requirementOrganizationFacadeAdapter")
public class OrganizationFacadeAdapter {

    private static final Logger log = LoggerFactory.getLogger(OrganizationFacadeAdapter.class);

    /** 降级来源标识。 */
    private static final String DEPENDENCY = "organization";

    /** 降级影响标识：依赖整体不可用。 */
    private static final String IMPACT_UNAVAILABLE = "DEPENDENCY_UNAVAILABLE";

    /**
     * 降级影响标识：本次解析员工姓名失败（运行期）。
     *
     * <p>部门查询只在<strong>写</strong>路径（自定义字段引用校验），失败即 503，
     * 不产生降级记录；因此这里只有一个运行期影响标识。
     * 若将来给部门加上读路径降级，必须再定义一个<strong>不同的</strong> impact——
     * 降级收集按 {@code dependency + impact} 去重，共用同一个会让两类失败互相吞并。
     */
    private static final String IMPACT_EMPLOYEE_READ_FAILED = "EMPLOYEE_READ_FAILED";


    /** M02 的员工状态取值：已离职（**不是** {@code INACTIVE}）。 */
    private static final String STATUS_RESIGNED = "RESIGNED";

    private final ObjectProvider<OrganizationQueryFacade> facadeProvider;

    /**
     * 构造适配器。
     *
     * @param facadeProvider M02 组织门面（可选依赖）
     */
    public OrganizationFacadeAdapter(ObjectProvider<OrganizationQueryFacade> facadeProvider) {
        this.facadeProvider = facadeProvider;
    }

    /**
     * 组织模块不可用造成的降级记录（可用时为空列表）。
     *
     * <p>它是本类「读降级」策略的另一半：{@code find*Quietly} 负责「拿不到就不显示」，
     * 本方法负责让调用方能把<strong>「模块挂了」与「本来就没有这个名字」</strong>区分开。
     *
     * @return 降级记录；组织模块可用时为空列表
     */
    public List<Degradation> degradations() {
        List<Degradation> declared = available()
                ? List.of()
                : List.of(Degradation.of(
                        DEPENDENCY,
                        IMPACT_UNAVAILABLE,
                        "组织模块当前不可用，负责人姓名与创建者姓名暂时无法解析"));
        // 合并运行期调用失败：门面在但某次读抛了数据访问异常时，读路径降级为空，
        // 只按 Bean 判断会让前端看到「#<员工id>」却不知道为什么。
        return DegradationCollector.merge(DEPENDENCY, declared);
    }

    /**
     * 组织门面是否可用。
     *
     * @return 可用返回 {@code true}
     */
    public boolean available() {
        return facadeProvider.getIfAvailable() != null;
    }

    /**
     * 断言组织门面可用（写路径的前置）。
     *
     * @throws NexoraException 组织模块不可用（503）
     */
    public void requireAvailable() {
        if (!available()) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_ORGANIZATION_UNAVAILABLE,
                    "组织模块不可用，无法校验员工状态，已拒绝该写操作");
        }
    }

    /**
     * 查员工（写路径用，不可用时抛 503）。
     *
     * @param tenantId   租户标识
     * @param employeeId 员工标识
     * @return 员工快照，不存在时为空
     * @throws NexoraException 组织模块不可用
     */
    public Optional<EmployeeSnapshot> requireEmployee(long tenantId, long employeeId) {
        requireAvailable();
        try {
            return facade().findEmployee(tenantId, employeeId);
        } catch (DataAccessException failure) {
            // 契约 01 §4.5.4 / 04 §1.7.2：写路径调用失败 → 503。
            // 只有「抛出」才算失败：员工不存在时门面返回空 Optional，那是 400，
            // 由调用方翻译成「员工不存在」，不能在这里变成「服务不可用」。
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_ORGANIZATION_UNAVAILABLE,
                    "查询员工失败（租户 " + tenantId + "，员工 " + employeeId + "），"
                            + "无法校验负责人，已拒绝该写操作",
                    failure);
        }
    }

    /**
     * 断言员工存在且在职（写路径的前置）。
     *
     * <p>「员工不存在」与「员工已离职」都用 400 表达：契约 §3.4 只登记了
     * 「400（员工不存在）」，而本模块没有「员工已离职」的专用错误码。
     * 借用 {@code REQUIREMENT_ORGANIZATION_UNAVAILABLE}（503）是错的——
     * 那是「模块挂了」，不是「这个人不能当负责人」。
     *
     * @param tenantId   租户标识
     * @param employeeId 员工标识
     * @return 员工快照
     * @throws NexoraException 组织模块不可用（503）／员工不存在或已离职（400）
     */
    public EmployeeSnapshot requireActiveEmployee(long tenantId, long employeeId) {
        EmployeeSnapshot employee = requireEmployee(tenantId, employeeId)
                .orElseThrow(() -> new NexoraException(
                        ErrorCode.BAD_REQUEST,
                        "员工不存在或不属于本租户：" + employeeId));
        if (!employee.active() || isResigned(employee)) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "员工已离职或已禁用，不能作为需求负责人：" + employeeId);
        }
        return employee;
    }

    /**
     * 查员工（读路径用，不可用时返回空并记 WARN）。
     *
     * @param tenantId   租户标识
     * @param employeeId 员工标识，可为 {@code null}
     * @return 员工快照；不可用、入参为空或不存在时为空
     */
    public Optional<EmployeeSnapshot> findEmployeeQuietly(long tenantId, Long employeeId) {
        if (employeeId == null) {
            return Optional.empty();
        }
        OrganizationQueryFacade facade = facadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("组织模块不可用，员工 {} 的姓名无法解析（租户 {}）", employeeId, tenantId);
            return Optional.empty();
        }
        try {
            return facade.findEmployee(tenantId, employeeId);
        } catch (DataAccessException failure) {
            // 读路径降级：姓名解析不出来时显示 #<员工id>，不让详情整页 500。
            log.warn("查询员工失败，降级显示 #{}（租户 {}）", employeeId, tenantId, failure);
            DegradationCollector.record(Degradation.of(
                    DEPENDENCY,
                    IMPACT_EMPLOYEE_READ_FAILED,
                    "组织模块本次查询员工失败，员工姓名暂时无法解析（显示为 #<员工id>）"));
            return Optional.empty();
        }
    }

    /**
     * 批量解析员工姓名（读路径用，消除需求列表 N+1；不可用时返回空映射并记降级）。
     *
     * @param tenantId    租户标识
     * @param employeeIds 员工标识集合
     * @return 员工标识 → 员工姓名
     */
    public Map<Long, String> findEmployeeNamesQuietly(
            long tenantId, Collection<Long> employeeIds) {
        if (employeeIds == null || employeeIds.isEmpty()) {
            return Map.of();
        }
        OrganizationQueryFacade facade = facadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("组织模块不可用，{} 名员工的姓名无法批量解析（租户 {}）",
                    employeeIds.size(), tenantId);
            return Map.of();
        }
        try {
            return facade.findEmployeeNamesByIds(tenantId, employeeIds);
        } catch (DataAccessException failure) {
            log.warn("批量查询员工姓名失败，降级为空（租户 {}，数量 {}）",
                    tenantId, employeeIds.size(), failure);
            DegradationCollector.record(Degradation.of(
                    DEPENDENCY,
                    IMPACT_EMPLOYEE_READ_FAILED,
                    "组织模块本次查询员工失败，员工姓名暂时无法解析（显示为 #<员工id>）"));
            return Map.of();
        }
    }

    /**
     * 按账号查员工（读路径用）。
     *
     * <p>它服务于两处：① 解析「当前登录用户对应的员工标识」（四眼原则与项目角色）；
     * ② 评论 / 变更记录里的操作人姓名。
     *
     * @param tenantId 租户标识
     * @param userId   账号标识，可为 {@code null}
     * @return 员工快照；不可用、账号为空或不存在时为空
     */
    public Optional<EmployeeSnapshot> findEmployeeByUserIdQuietly(long tenantId, String userId) {
        if (userId == null || userId.isBlank()) {
            return Optional.empty();
        }
        OrganizationQueryFacade facade = facadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("组织模块不可用，账号 {} 对应的员工无法解析（租户 {}）", userId, tenantId);
            return Optional.empty();
        }
        try {
            return facade.findEmployeeByUserId(tenantId, userId);
        } catch (DataAccessException failure) {
            log.warn("按账号查询员工失败，降级为空（租户 {}，账号 {}）", tenantId, userId, failure);
            DegradationCollector.record(Degradation.of(
                    DEPENDENCY,
                    IMPACT_EMPLOYEE_READ_FAILED,
                    "组织模块本次查询员工失败，员工姓名暂时无法解析（显示为 #<员工id>）"));
            return Optional.empty();
        }
    }

    /**
     * 按账号查员工（<strong>写路径用</strong>，用于自定义字段的 {@code user} 引用校验）。
     *
     * <p>与 {@link #findEmployeeByUserIdQuietly} 的区别只有失败方向：
     * 校验「引用的用户是否存在」时，拿不到答案<strong>必须拒绝写入</strong>（503），
     * 不能降级成「查不到」——那会把「组织模块挂了」报成 400「用户不存在」。
     *
     * @param tenantId 租户标识
     * @param userId   账号标识
     * @return 员工快照，不存在时为空
     * @throws NexoraException 组织模块不可用（503）
     */
    public Optional<EmployeeSnapshot> requireEmployeeByUserId(long tenantId, String userId) {
        requireAvailable();
        try {
            return facade().findEmployeeByUserId(tenantId, userId);
        } catch (DataAccessException failure) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_ORGANIZATION_UNAVAILABLE,
                    "按账号查询员工失败（租户 " + tenantId + "，账号 " + userId + "），"
                            + "无法校验自定义字段引用，已拒绝该写操作",
                    failure);
        }
    }

    /**
     * 查部门（写路径用，用于自定义字段的 {@code department} 引用校验）。
     *
     * @param tenantId     租户标识
     * @param departmentId 部门标识
     * @return 部门快照；不存在时为空
     * @throws NexoraException 组织模块不可用
     */
    public Optional<DepartmentSnapshot> requireDepartment(
            long tenantId, long departmentId) {
        requireAvailable();
        try {
            return facade().findDepartment(tenantId, departmentId);
        } catch (DataAccessException failure) {
            // 写路径（自定义字段的 department 引用校验）：调用失败 → 503，
            // 不能退化成「部门不存在」的 400，那会让用户去改一个正确的输入。
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_ORGANIZATION_UNAVAILABLE,
                    "查询部门失败（租户 " + tenantId + "，部门 " + departmentId + "），"
                            + "无法校验引用，已拒绝该写操作",
                    failure);
        }
    }

    /**
     * 员工是否已离职。
     *
     * <p><strong>取值只认 {@code RESIGNED} 或 {@code !active}</strong>——
     * 字段名陷阱见类注释。它是本模块对 M02 状态取值的<strong>唯一</strong>解释点。
     *
     * @param employee 员工快照，可为 {@code null}
     * @return 已离职返回 {@code true}
     */
    public boolean isResigned(EmployeeSnapshot employee) {
        if (employee == null) {
            // 员工记录已不存在（被清理）时按「已离职」处理：一个不存在的员工
            // 不可能再评审任何需求，治理者代批的例外通道应当可用
            return true;
        }
        return STATUS_RESIGNED.equals(employee.status()) || !employee.active();
    }

    /**
     * 取门面，缺失时抛「依赖不可用」。
     *
     * @return 组织门面
     * @throws NexoraException 组织模块不可用
     */
    private OrganizationQueryFacade facade() {
        OrganizationQueryFacade facade = facadeProvider.getIfAvailable();
        if (facade == null) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_ORGANIZATION_UNAVAILABLE,
                    "组织模块不可用，无法校验员工状态，已拒绝该写操作");
        }
        return facade;
    }
}
