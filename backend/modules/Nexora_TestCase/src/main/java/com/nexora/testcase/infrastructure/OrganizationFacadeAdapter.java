package com.nexora.testcase.infrastructure;

import com.nexora.core.common.response.Degradation;
import com.nexora.organization.api.EmployeeSnapshot;
import com.nexora.organization.api.OrganizationQueryFacade;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * M02 组织门面的适配器：<strong>只用于姓名解析（纯读）</strong>。
 *
 * <p>⚠️ <strong>本适配器刻意没有 {@code require*} 方法</strong>——这是它与 M07 / M08
 * 的同类适配器<strong>最大的差异</strong>：
 *
 * <table border="1">
 *   <caption>为什么 M09 不需要 M02 的写校验</caption>
 *   <tr><th>模块</th><th>需要 M02 的写校验吗</th><th>为什么</th></tr>
 *   <tr><td>M07 需求</td><td>✅ 需要</td><td>有「负责人」，要校验员工存在且在职</td></tr>
 *   <tr><td>M08 任务</td><td>✅ 需要</td><td>有「负责人」与「工时登记人」</td></tr>
 *   <tr><td><strong>M09 用例</strong></td><td>🔴 <strong>不需要</strong></td>
 *       <td>{@code 02-domain-model.md} §2 的属性表里<strong>没有 {@code assignee}</strong>
 *           （§19 未列用例负责人）。M09 只有「创建人 / 更新人」，
 *           而那是<strong>账号标识</strong>（{@code varchar(64)}，来自
 *           {@code CurrentOperatorResolver}），<strong>不是员工标识</strong>——
 *           它连外键都不是，自然无需校验</td></tr>
 * </table>
 *
 * <p><strong>那为什么还需要本适配器</strong>：两个地方——
 * <ol>
 *   <li>「创建人 / 更新人姓名」的<strong>显示</strong>（账号标识 → 员工姓名）</li>
 *   <li>「当前用户对应的员工标识」——它是<strong>项目角色判定</strong>的输入
 *       （{@code ProjectQueryFacade.projectRoleOf} 收的是 {@code employeeId}）</li>
 * </ol>
 *
 * <p><strong>本适配器全是 {@code *Quietly} 与 {@code Optional}</strong>：
 * 组织模块不可用时，姓名显示为空、项目角色按「无角色」处理——
 * <strong>不让「组织模块挂了」升级为「用例打不开」</strong>。
 * 但注意：项目角色按「无角色」处理会让写操作被 403 拒绝，
 * 这是<strong>正确的失败方向</strong>（拿不到身份就不能证明有权写）。
 *
 * <p><strong>离职判定的字段名陷阱（已查证，M07 的 {@code 10-open-questions.md} §6 E2）</strong>：
 * M02 的 {@code EmployeeSnapshot.status} 取值是
 * {@code PENDING / ACTIVE / RESIGNED / DISABLED}——<strong>没有 {@code INACTIVE}</strong>，
 * 且<strong>没有 {@code resigned} 字段</strong>（只有 {@code resignedAt} 与 {@code active}）。
 * M09 只在显示路径上用它，因此本适配器<strong>不做离职判定</strong>——
 * 那是 M07 / M08 的写校验才需要的语义。
 */
@Component("testCaseOrganizationFacadeAdapter")
public class OrganizationFacadeAdapter {

    private static final Logger log =
            LoggerFactory.getLogger(OrganizationFacadeAdapter.class);

    /** 降级来源标识。 */
    private static final String DEPENDENCY = "organization";

    /** 降级影响标识：依赖整体不可用。 */
    private static final String IMPACT_UNAVAILABLE = "DEPENDENCY_UNAVAILABLE";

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
     * <p>它是「读降级」策略的另一半：{@code find*Quietly} 负责「拿不到就不显示」，
     * 本方法负责让调用方能把<strong>「模块挂了」与「本来就没有这个名字」</strong>区分开。
     *
     * @return 降级记录；组织模块可用时为空列表
     */
    public List<Degradation> degradations() {
        if (available()) {
            return List.of();
        }
        return List.of(Degradation.of(
                DEPENDENCY,
                IMPACT_UNAVAILABLE,
                "组织模块当前不可用，创建者与更新者姓名暂时无法解析"));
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
        return facade.findEmployee(tenantId, employeeId);
    }

    /**
     * 按账号查员工（读路径用）。
     *
     * <p>它服务于两处：① 解析「当前登录用户对应的员工标识」
     * （项目角色判定的输入）；② 变更记录里的操作人姓名。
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
        return facade.findEmployeeByUserId(tenantId, userId);
    }

    /**
     * 解析账号标识对应的员工姓名（显示用）。
     *
     * <p><strong>解析不到时返回 {@code null}</strong>，由调用方决定显示成什么
     * （M09 的约定是显示原始账号标识）——本适配器<strong>不替调用方编造文案</strong>。
     *
     * @param tenantId 租户标识
     * @param operator 操作人账号标识，可为 {@code null}
     * @return 员工姓名；不可用或解析不到时为 {@code null}
     */
    public String employeeNameOfOperator(long tenantId, String operator) {
        return findEmployeeByUserIdQuietly(tenantId, operator)
                .map(EmployeeSnapshot::name)
                .orElse(null);
    }
}
