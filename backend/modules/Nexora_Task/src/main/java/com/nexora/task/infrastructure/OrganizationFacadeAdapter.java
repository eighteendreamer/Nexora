package com.nexora.task.infrastructure;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.Degradation;
import com.nexora.organization.api.EmployeeSnapshot;
import com.nexora.organization.api.OrganizationQueryFacade;
import com.nexora.task.api.TaskApiErrorCode;
import com.nexora.task.domain.TaskErrorCode;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * M02 组织门面的适配器：<strong>可选依赖 + 分场景降级</strong>。
 *
 * <p>对应 {@code 04-api-contract.md} §1.7 与 {@code 03-database-design.md} §9。
 *
 * <table border="1">
 *   <caption>写拒绝、读降级</caption>
 *   <tr><th>方法族</th><th>Facade 缺失时</th><th>理由</th></tr>
 *   <tr><td>{@code require*}</td>
 *       <td>抛 {@code TASK_API_DEPENDENCY_MISSING}（503）</td>
 *       <td><strong>写需要真实校验</strong>：拿不到「员工存在且在职」就不能把人
 *           指派成负责人，也不能代记工时</td></tr>
 *   <tr><td>{@code find*Quietly}</td>
 *       <td>返回空 + WARN 日志</td>
 *       <td><strong>读只是显示</strong>：负责人姓名解析不出来时显示 {@code #<员工id>}，
 *           而不是让「组织模块挂了」升级为「任务详情打不开」</td></tr>
 * </table>
 *
 * <p><strong>离职判定的字段名陷阱（已查证，M07 的 {@code 10-open-questions.md} §6 E2）</strong>：
 * M02 的 {@code EmployeeSnapshot.status} 取值是
 * {@code PENDING / ACTIVE / RESIGNED / DISABLED}——<strong>没有 {@code INACTIVE}</strong>，
 * 且<strong>没有 {@code resigned} 字段</strong>（只有 {@code resignedAt} 与 {@code active}）。
 * 写成 {@code "INACTIVE"} 会<strong>永远为 false</strong>，导致「离职员工仍可被指派」
 * 而<strong>没有任何报错</strong>；而 {@code status} 是 {@code String}，
 * <strong>编译器帮不上忙</strong>。因此该判定只在这里实现一次
 * （{@link #isResigned(EmployeeSnapshot)}），调用方不得自行拼字符串比较。
 */
@Component("taskOrganizationFacadeAdapter")
public class OrganizationFacadeAdapter {

    private static final Logger log = LoggerFactory.getLogger(OrganizationFacadeAdapter.class);

    /** 降级来源标识。 */
    private static final String DEPENDENCY = "organization";

    /** 降级影响标识：依赖整体不可用。 */
    private static final String IMPACT_UNAVAILABLE = "DEPENDENCY_UNAVAILABLE";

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
        if (available()) {
            return List.of();
        }
        return List.of(Degradation.of(
                DEPENDENCY,
                IMPACT_UNAVAILABLE,
                "组织模块当前不可用，负责人姓名与创建者姓名暂时无法解析"));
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
            throw unavailable();
        }
    }

    /**
     * 断言员工存在且在职（写路径的前置）。
     *
     * <p>「员工不存在」与「员工已离职」都用 {@code TASK_ASSIGNEE_NOT_FOUND}（404）表达：
     * 契约 §9.1 的表格把它登记为 {@code employeeId} 违反时的错误码。
     * 借用「依赖不可用」是错的——那是「模块挂了」，不是「这个人不能用」。
     *
     * @param tenantId   租户标识
     * @param employeeId 员工标识
     * @return 员工快照
     * @throws NexoraException 组织模块不可用（503）／员工不存在或已离职（404）
     */
    public EmployeeSnapshot requireActiveEmployee(long tenantId, long employeeId) {
        requireAvailable();
        EmployeeSnapshot employee = facade().findEmployee(tenantId, employeeId)
                .orElseThrow(() -> new NexoraException(
                        TaskErrorCode.TASK_ASSIGNEE_NOT_FOUND,
                        "员工不存在或不属于本租户：" + employeeId));
        if (!employee.active() || isResigned(employee)) {
            throw new NexoraException(
                    TaskErrorCode.TASK_ASSIGNEE_NOT_FOUND,
                    "员工已离职或已禁用，不能作为任务负责人或工时登记人：" + employeeId);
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
        return facade.findEmployee(tenantId, employeeId);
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
        return facade.findEmployeeByUserId(tenantId, userId);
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
            // 不可能再承担任务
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
            throw unavailable();
        }
        return facade;
    }

    /**
     * 构造「组织模块不可用」异常。
     *
     * @return 异常（503）
     */
    private static NexoraException unavailable() {
        return new NexoraException(
                TaskApiErrorCode.API_DEPENDENCY_MISSING,
                "组织模块不可用，无法校验员工状态，已拒绝该写操作");
    }
}
