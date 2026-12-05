package com.nexora.project.infrastructure;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.Degradation;
import com.nexora.core.common.response.DegradationCollector;
import com.nexora.organization.api.DepartmentSnapshot;
import com.nexora.organization.api.EmployeeSnapshot;
import com.nexora.organization.api.OrganizationQueryFacade;
import com.nexora.organization.api.OrganizationSnapshot;
import com.nexora.project.domain.ProjectErrorCode;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

/**
 * M02 组织门面的适配器：<strong>可选依赖 + 分场景降级</strong>。
 *
 * <p>对应 {@code 01-module-design.md} §4.6.3。它把「对方不可用时怎么办」收在一处，
 * 而不是让每个命令服务各自 try-catch——那样必然出现「有的入口降级、有的直接 500」。
 *
 * <p><strong>两类方法，两个方向（这是本类唯一需要理解的规则）</strong>：
 *
 * <table border="1">
 *   <caption>写拒绝、读降级</caption>
 *   <tr><th>方法族</th><th>Facade 缺失时</th><th>理由</th></tr>
 *   <tr><td>{@code require*}</td>
 *       <td>抛 {@code PROJECT_ORGANIZATION_UNAVAILABLE}（503）</td>
 *       <td><strong>写需要真实校验</strong>：拿不到「企业存在 / 未停用 / 员工在职」就不能放行。
 *           放行等于把不可校验的数据写进库，而本模块不提供物理删除，脏数据没有清理路径</td></tr>
 *   <tr><td>{@code find*Quietly}</td>
 *       <td>返回空 + WARN 日志</td>
 *       <td><strong>读只是显示</strong>：企业名、员工名解析不出来时显示 {@code null}，
 *           而不是让「组织模块挂了」升级为「项目列表打不开」</td></tr>
 * </table>
 *
 * <p><strong>降级方向永远指向「更严 / 更少」</strong>：拿不到就不放行（写）、
 * 拿不到就不显示（读），绝不「当作全部」。
 *
 * <p><strong>「不可用」有两种（2026-10-29 补齐第二种）</strong>：
 *
 * <ol>
 *   <li>门面 Bean <strong>缺失</strong>——装配期事实，由 {@link #available()} 判定；</li>
 *   <li>门面存在但<strong>调用抛 {@code DataAccessException}</strong>——运行期事实。</li>
 * </ol>
 *
 * <p>此前只处理第一种。M02 的 {@code OrganizationQueryFacadeImpl} 只是
 * {@code employeeRepository.findByTenantAndId(...).map(...)}，<strong>不做异常翻译</strong>，
 * 读库失败时把 Spring 的数据访问异常原样抛出。于是「门面在、调用失败」会一路冒到
 * 全局处理器变成 <strong>500</strong>，而契约 §1.6 要求<strong>写拒绝 / 读降级</strong>。
 * 这与 M07 / M08 / M09 的同类适配器是同一形态（那三处已分别于第 95–97 轮补齐）。
 *
 * <p><strong>为什么不缓存</strong>：企业快照的缓存是 M02 自己的职责
 * （{@code 01-module-design.md} §8 提到的 {@code nexora:project:org:...} 键
 * 需要 M02 的事件失效链路配合）。本模块自行加一层缓存，会在 M02 未提供失效事件时
 * 让「企业停用后名字还显示旧值」，且没有失效入口。第一阶段先不缓存——
 * 一页 20 个项目通常只涉及 1–2 个企业，代价可接受。
 */
@Component
public class OrganizationFacadeAdapter {

    private static final Logger log = LoggerFactory.getLogger(OrganizationFacadeAdapter.class);

    /** 降级来源标识（机器可读，供前端按模块聚合提示）。 */
    private static final String DEPENDENCY = "organization";

    /** 降级影响标识（机器可读，取值稳定，供前端判定提示还是隐藏）。 */
    private static final String IMPACT_NAME_UNAVAILABLE = "ORGANIZATION_NAME_UNAVAILABLE";

    /**
     * 降级影响标识：本次读取组织数据失败（运行期）。
     *
     * <p>必须与 {@link #IMPACT_NAME_UNAVAILABLE} <strong>不同</strong>：降级收集按
     * {@code dependency + impact} 去重，共用一个值会让「模块整体没装配上」与
     * 「这一次查库失败」互相吞并，最终留下哪条取决于调用顺序。
     */
    private static final String IMPACT_ORGANIZATION_READ_FAILED = "ORGANIZATION_READ_FAILED";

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
     * 缺了这一半，前端只能看到一堆 {@code null}，并把它读成「企业没填名字」。
     *
     * <p>降级描述<strong>只在这一处定义</strong>：多个读用例都要往响应里填同一条记录，
     * 各自拼一遍文案迟早会出现「同一件事在不同接口上说法不同」。
     *
     * @return 降级记录；组织模块可用时为空列表
     */
    public List<Degradation> degradations() {
        List<Degradation> declared = available()
                ? List.of()
                : List.of(Degradation.of(
                        DEPENDENCY,
                        IMPACT_NAME_UNAVAILABLE,
                        "组织模块当前不可用，企业名与成员姓名暂时无法解析"));
        // ⚠️ 必须按 dependency 过滤：本方法是逐个适配器拼接的，
        //    返回整个请求的记录会让同一条降级出现 N 次（2026-10-28 集成实测）。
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
     * @throws NexoraException 组织模块不可用
     */
    public void requireAvailable() {
        if (!available()) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_ORGANIZATION_UNAVAILABLE,
                    "组织模块不可用，无法校验企业归属与员工状态，已拒绝该写操作");
        }
    }

    /**
     * 查企业（写路径用，不可用时抛异常）。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @return 企业快照，不存在时为空
     * @throws NexoraException 组织模块不可用
     */
    public Optional<OrganizationSnapshot> requireOrganization(long tenantId, long organizationId) {
        requireAvailable();
        // 写路径：调用失败必须 503，不能降级为空被下一行翻成 404「归属企业不存在」
        return callStrict("查询归属企业", () -> facade().findOrganization(tenantId, organizationId));
    }

    /**
     * 查员工（写路径用，不可用时抛异常）。
     *
     * @param tenantId   租户标识
     * @param employeeId 员工标识
     * @return 员工快照，不存在时为空
     * @throws NexoraException 组织模块不可用
     */
    public Optional<EmployeeSnapshot> requireEmployee(long tenantId, long employeeId) {
        requireAvailable();
        // 写路径：失败若降级为空，会被 requireActiveEmployee 翻成 404「员工不存在」
        return callStrict("查询员工", () -> facade().findEmployee(tenantId, employeeId));
    }

    /**
     * 查企业（读路径用，不可用时返回空并记 WARN）。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @return 企业快照；不可用或不存在时为空
     */
    public Optional<OrganizationSnapshot> findOrganizationQuietly(long tenantId, long organizationId) {
        OrganizationQueryFacade facade = facadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("组织模块不可用，企业 {} 的名称无法解析（租户 {}）", organizationId, tenantId);
            return Optional.empty();
        }
        try {
            return facade.findOrganization(tenantId, organizationId);
        } catch (DataAccessException failure) {
            // 读路径降级：企业名显示为空，不让「查库失败一次」把项目列表打成 500。
            log.warn("查询企业失败，降级为空（租户 {}，企业 {}）", tenantId, organizationId, failure);
            recordReadFailure("组织模块本次查询企业失败，企业名暂时无法解析");
            return Optional.empty();
        }
    }

    /**
     * 批量解析企业名称（读路径用，消除项目列表 N+1；不可用时返回空映射并记降级）。
     *
     * @param tenantId        租户标识
     * @param organizationIds 企业标识集合
     * @return 企业标识 → 企业名称
     */
    public Map<Long, String> findOrganizationNamesQuietly(
            long tenantId, Collection<Long> organizationIds) {
        if (organizationIds == null || organizationIds.isEmpty()) {
            return Map.of();
        }
        OrganizationQueryFacade facade = facadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("组织模块不可用，{} 个企业的名称无法批量解析（租户 {}）",
                    organizationIds.size(), tenantId);
            return Map.of();
        }
        try {
            return facade.findOrganizationNamesByIds(tenantId, organizationIds);
        } catch (DataAccessException failure) {
            log.warn("批量查询企业名称失败，降级为空（租户 {}，数量 {}）",
                    tenantId, organizationIds.size(), failure);
            recordReadFailure("组织模块本次查询企业失败，企业名暂时无法解析");
            return Map.of();
        }
    }

    /**
     * 批量解析员工姓名（读路径用，消除项目列表 N+1；不可用时返回空映射并记降级）。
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
            recordReadFailure("组织模块本次查询员工失败，员工姓名暂时无法解析");
            return Map.of();
        }
    }

    /**
     * 查员工（读路径用，不可用时返回空并记 WARN）。
     *
     * @param tenantId   租户标识
     * @param employeeId 员工标识
     * @return 员工快照；不可用或不存在时为空
     */
    public Optional<EmployeeSnapshot> findEmployeeQuietly(long tenantId, long employeeId) {
        OrganizationQueryFacade facade = facadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("组织模块不可用，员工 {} 的姓名无法解析（租户 {}）", employeeId, tenantId);
            return Optional.empty();
        }
        try {
            return facade.findEmployee(tenantId, employeeId);
        } catch (DataAccessException failure) {
            log.warn("查询员工失败，降级为空（租户 {}，员工 {}）", tenantId, employeeId, failure);
            recordReadFailure("组织模块本次查询员工失败，员工姓名暂时无法解析");
            return Optional.empty();
        }
    }

    /**
     * 按账号查员工（读路径用）。
     *
     * <p>它服务于两处：① 「创建者自动成为 {@code OWNER} 成员」；② 「我的项目」的角色解析。
     * 两处都<strong>不需要</strong>在组织模块不可用时失败——创建者解析不到就按
     * 「平台管理员没有员工档案」处理（项目仍创建成功），读路径解析不到就显示 {@code null}。
     *
     * @param tenantId 租户标识
     * @param userId   账号标识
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
            // 读路径降级：账号 → 员工解析不到时，创建者不自动入组、姓名显示为空。
            // 创建项目本身仍会成功（契约 §2.1 的既定行为），因此这里不能抛。
            log.warn("按账号查询员工失败，降级为空（租户 {}，账号 {}）", tenantId, userId, failure);
            recordReadFailure("组织模块本次查询员工失败，创建者身份与成员姓名暂时无法解析");
            return Optional.empty();
        }
    }

    /**
     * 查企业的部门列表（读路径用）。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @return 部门快照列表；不可用时为空列表
     */
    public List<DepartmentSnapshot> listDepartmentsQuietly(long tenantId, long organizationId) {
        OrganizationQueryFacade facade = facadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("组织模块不可用，企业 {} 的部门列表无法解析（租户 {}）", organizationId, tenantId);
            return List.of();
        }
        try {
            return facade.listDepartments(tenantId, organizationId);
        } catch (DataAccessException failure) {
            // 读路径降级：部门名 / 部门筛选退化为空，不让项目详情整页 500。
            log.warn("查询部门列表失败，降级为空（租户 {}，企业 {}）", tenantId, organizationId, failure);
            recordReadFailure("组织模块本次查询部门列表失败，部门名称暂时无法解析");
            return List.of();
        }
    }

    /**
     * 查单个部门（读路径用，不可用时返回空并记 WARN）。
     *
     * <p>它服务于「数据范围里给的是部门 id，而过滤要用物化路径前缀」这一处：
     * 拿不到路径就退化为按直接部门 id 过滤（可见性收窄，不会越权），
     * 而不是让整个请求失败——可见性解析失败升级为 500 会让所有部门级用户
     * 连项目列表都打不开。
     *
     * @param tenantId     租户标识
     * @param departmentId 部门标识
     * @return 部门快照；不可用或不存在时为空
     */
    public Optional<DepartmentSnapshot> findDepartmentQuietly(long tenantId, long departmentId) {
        OrganizationQueryFacade facade = facadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("组织模块不可用，部门 {} 的物化路径无法解析（租户 {}）", departmentId, tenantId);
            return Optional.empty();
        }
        try {
            return facade.findDepartment(tenantId, departmentId);
        } catch (DataAccessException failure) {
            // 读路径降级：拿不到路径 → 解析器退化为按直接部门 id 过滤。
            // 方向仍是**可见性收窄**（不会越权），因此可以降级不能抛。
            log.warn("查询部门失败，降级为空（租户 {}，部门 {}）", tenantId, departmentId, failure);
            recordReadFailure("组织模块本次查询部门失败，数据范围的部门子树暂时无法展开");
            return Optional.empty();
        }
    }

    /**
     * 员工是否在职（写路径用，不可用时抛异常）。
     *
     * @param tenantId   租户标识
     * @param employeeId 员工标识
     * @return 在职返回 {@code true}
     * @throws NexoraException 组织模块不可用
     */
    public boolean requireActiveEmployee(long tenantId, long employeeId) {
        requireAvailable();
        // 写路径：失败降级为 false 会被报成「员工已离职」(409)，让用户去查一个没问题的员工
        return callStrict("查询员工在职状态", () -> facade().isActiveEmployee(tenantId, employeeId));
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
                    ProjectErrorCode.PROJECT_ORGANIZATION_UNAVAILABLE,
                    "组织模块不可用，无法校验企业归属与员工状态，已拒绝该写操作");
        }
        return facade;
    }

    /**
     * 执行一次<strong>写路径</strong>的门面调用，失败翻译成 503 并保留 {@code cause}。
     *
     * <p>为什么写路径不能像读路径那样降级：
     *
     * <table border="1">
     *   <caption>同一个失败，两个方向的后果</caption>
     *   <tr><th>方法</th><th>降级的后果</th></tr>
     *   <tr><td>{@code requireOrganization}</td>
     *       <td>空 → {@code PROJECT_ORGANIZATION_NOT_FOUND}（<strong>404</strong>），
     *           用户会去核对一个本来就正确的企业 id</td></tr>
     *   <tr><td>{@code requireEmployee}</td>
     *       <td>空 → {@code PROJECT_MEMBER_EMPLOYEE_NOT_FOUND}（<strong>404</strong>）</td></tr>
     *   <tr><td>{@code requireActiveEmployee}</td>
     *       <td>{@code false} → {@code PROJECT_MEMBER_EMPLOYEE_INACTIVE}（<strong>409</strong>
     *           「已离职或已禁用」），调用方会去查一个状态正常的员工</td></tr>
     * </table>
     *
     * <p>三者都是「看起来合理的 4xx」——比 500 更难排查，因为用户和排查者都会
     * 相信错误码给出的方向。<strong>判定入口不能降级</strong>（与 M08 的
     * {@code isTaskWritable}、M09 的 {@code isRequirementWritable} 同一条判据）。
     *
     * @param action 动作描述（进错误文案，便于定位是哪次调用失败）
     * @param call   门面调用
     * @param <T>    返回类型
     * @return 调用结果
     * @throws NexoraException 调用失败（503）
     */
    private <T> T callStrict(String action, Supplier<T> call) {
        try {
            return call.get();
        } catch (DataAccessException failure) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_ORGANIZATION_UNAVAILABLE,
                    "组织模块调用失败（" + action + "），无法完成校验，已拒绝该写操作",
                    failure);
        }
    }

    /**
     * 记录一条「本次读取组织数据失败」的降级。
     *
     * <p>与装配期那条（{@link #IMPACT_NAME_UNAVAILABLE}）分开：
     * 一个说「模块没装上」，一个说「这一次查库失败」，前端提示与排查方向都不同。
     *
     * @param hint 面向用户的提示文案
     */
    private static void recordReadFailure(String hint) {
        DegradationCollector.record(Degradation.of(
                DEPENDENCY, IMPACT_ORGANIZATION_READ_FAILED, hint));
    }
}
