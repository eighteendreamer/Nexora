package com.nexora.task.infrastructure;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.Degradation;
import com.nexora.core.common.response.DegradationCollector;
import com.nexora.organization.api.EmployeeSnapshot;
import com.nexora.organization.api.OrganizationQueryFacade;
import com.nexora.task.api.TaskApiErrorCode;
import com.nexora.task.domain.TaskErrorCode;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

/**
 * M02 组织门面的适配器：<strong>可选依赖 + 分场景降级</strong>。
 *
 * <p>对应 {@code 04-api-contract.md} §1.7 与 {@code 03-database-design.md} §9。
 *
 * <table border="1">
 *   <caption>写拒绝、读降级</caption>
 *   <tr><th>方法族</th><th>Facade 缺失 / 调用失败时</th><th>理由</th></tr>
 *   <tr><td>{@code require*}</td>
 *       <td>抛 {@code TASK_API_DEPENDENCY_MISSING}（503）</td>
 *       <td><strong>写需要真实校验</strong>：拿不到「员工存在且在职」就不能把人
 *           指派成负责人，也不能代记工时</td></tr>
 *   <tr><td>{@code find*Quietly}</td>
 *       <td>返回空 + WARN 日志 + 降级记录</td>
 *       <td><strong>读只是显示</strong>：解析不出来时显示原始标识，
 *           而不是让「组织模块挂了」升级为「整页打不开」</td></tr>
 * </table>
 *
 * <p><strong>「不可用」有两种（2026-10-28 补齐第二种）</strong>：
 *
 * <ol>
 *   <li>门面 Bean <strong>缺失</strong>——装配期事实，由 {@link #available()} 判定；</li>
 *   <li>门面存在但<strong>调用抛 {@code DataAccessException}</strong>——运行期事实。</li>
 * </ol>
 *
 * <p>此前只处理第一种：M02 的 {@code OrganizationQueryFacadeImpl} 只是
 * {@code employeeRepository.findByTenantAndId(...).map(...)}，<strong>不做异常翻译</strong>，
 * 读库失败时把 Spring 的数据访问异常原样抛出。于是第二种失败会一路冒到全局处理器变成
 * <strong>500</strong>，而契约 §1.7 要求<strong>写 503 / 读降级</strong>。
 *
 * <p><strong>本轮同时修掉一处「读不到 ≠ 确实没有」</strong>：本类原有
 * {@code findEmployeeQuietly} 的<strong>唯一</strong>调用点是
 * {@code TaskWorkLogCommandService#add} 的 {@code .orElse(false)}——那是<strong>写</strong>路径，
 * 读失败被翻译成「工时登记人不存在」（404），用户会去改一个本来正确的
 * {@code employeeId}。该方法已删除，写路径改用 {@link #requireEmployee}（失败 503）。
 * 注意 M08 与 M07 的差别：契约 §3.3 只返回 {@code assigneeEmployeeId}，
 * <strong>不返回员工姓名</strong>，因此本模块<strong>没有</strong>员工姓名的读路径，
 * 也就不需要 {@code findEmployeeQuietly}——不要再加回来。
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

    /**
     * 降级影响标识：本次按账号解析员工失败（运行期）。
     *
     * <p>必须与 {@link #IMPACT_UNAVAILABLE} <strong>不同</strong>：降级收集按
     * {@code dependency + impact} 去重，共用一个值会让「模块整体缺席」与
     * 「这一次查询失败」互相吞并，最终留下哪条取决于调用顺序。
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
                        "组织模块当前不可用，当前用户的员工身份暂时无法解析"));
        // 合并运行期调用失败：门面在但某次读抛了数据访问异常时，读路径降级为空，
        // 只按 Bean 判断会让前端看到「角色不可判定」却不知道为什么。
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
        EmployeeSnapshot employee = requireEmployee(tenantId, employeeId)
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
     * 查员工（<strong>写路径用</strong>，组织模块不可用或调用失败时抛 503）。
     *
     * <p>它把「查不到答案」与「答案是空的」分开：
     * <ul>
     *   <li>门面<strong>抛</strong> {@code DataAccessException} → 503（不知道，就别写）；</li>
     *   <li>门面返回空 {@code Optional} → 空（确实没有这个员工，由调用方翻成 404）。</li>
     * </ul>
     *
     * <p>为什么 M08 <strong>没有</strong> {@code findEmployeeQuietly}：契约 §3.3 只返回
     * {@code assigneeEmployeeId}，不返回员工姓名，本模块不存在「读员工」的场景。
     * 曾经的 {@code findEmployeeQuietly} 唯一调用点是工时登记的写路径，
     * 用 {@code .orElse(false)} 把「读失败」翻译成「员工不存在」（404）——
     * 用户会去改一个本来正确的 {@code employeeId}。别把那个方法加回来。
     *
     * @param tenantId   租户标识
     * @param employeeId 员工标识
     * @return 员工快照；员工不存在时为空
     * @throws NexoraException 组织模块不可用或调用失败（503）
     */
    public Optional<EmployeeSnapshot> requireEmployee(long tenantId, long employeeId) {
        requireAvailable();
        try {
            return facade().findEmployee(tenantId, employeeId);
        } catch (DataAccessException failure) {
            throw new NexoraException(
                    TaskApiErrorCode.API_DEPENDENCY_MISSING,
                    "查询员工失败（租户 " + tenantId + "，员工 " + employeeId + "），"
                            + "无法校验员工状态，已拒绝该写操作",
                    failure);
        }
    }

    /**
     * 按账号查员工（读路径用）。
     *
     * <p>它服务于两处：① 解析「当前登录用户对应的员工标识」（四步见
     * {@code TaskAccessGuard#currentEmployeeId}：可见范围的自过滤 + 项目角色）；
     * ② 评论列表里的「账号 → 员工标识」映射。
     *
     * <p><strong>失败方向是「空」，这是已登记的待拍板项</strong>（契约 §1.7.1）：
     * 角色解析拿不到员工会退化成 {@code ProjectRole.NONE}，写路径最终报
     * <strong>403「项目角色不足」</strong>，而真相是「组织模块挂了」。
     * 三种候选（新增 503 码 / 维持 403 / 上提到 Core）尚未拍板，本轮
     * <strong>不</strong>改方向——但把<strong>运行期失败</strong>从「500」改成
     * 「与装配期一致的降级 + 403 + 降级记录」，因为契约 §1.7.1 描述的现状
     * 就是 403，此前实现与之不符。
     *
     * @param tenantId 租户标识
     * @param userId   账号标识，可为 {@code null}
     * @return 员工快照；不可用、账号为空、不存在或查询失败时为空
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
            // 读路径降级：拿不到员工 → 角色不可判定 / 评论人标识留空，
            // 不让「组织模块这一次查询失败」把整个列表或详情打成 500。
            log.warn("按账号查询员工失败，降级为空（租户 {}，账号 {}）", tenantId, userId, failure);
            DegradationCollector.record(Degradation.of(
                    DEPENDENCY,
                    IMPACT_EMPLOYEE_READ_FAILED,
                    "组织模块本次查询员工失败，当前用户的员工身份暂时无法解析"));
            return Optional.empty();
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
