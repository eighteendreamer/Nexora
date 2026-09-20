package com.nexora.project.infrastructure;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.Degradation;
import com.nexora.organization.api.DepartmentSnapshot;
import com.nexora.organization.api.EmployeeSnapshot;
import com.nexora.organization.api.OrganizationQueryFacade;
import com.nexora.organization.api.OrganizationSnapshot;
import com.nexora.project.domain.ProjectErrorCode;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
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
        if (available()) {
            return List.of();
        }
        return List.of(Degradation.of(
                DEPENDENCY,
                IMPACT_NAME_UNAVAILABLE,
                "组织模块当前不可用，企业名与成员姓名暂时无法解析"));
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
        return facade().findOrganization(tenantId, organizationId);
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
        return facade().findEmployee(tenantId, employeeId);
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
        return facade.findOrganization(tenantId, organizationId);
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
        return facade.findEmployee(tenantId, employeeId);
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
        return facade.findEmployeeByUserId(tenantId, userId);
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
        return facade.listDepartments(tenantId, organizationId);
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
        return facade.findDepartment(tenantId, departmentId);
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
        return facade().isActiveEmployee(tenantId, employeeId);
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
}
